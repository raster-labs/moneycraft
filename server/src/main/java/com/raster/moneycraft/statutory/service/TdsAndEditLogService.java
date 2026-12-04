package com.raster.moneycraft.statutory.service;

import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.EditLogSnapshotService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.crypto.TinkCryptoService;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.statutory.dto.StatutoryDtos;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * TDS Form 26Q, Challan ITNS 281, Protean (NSDL) FVU 1.2 Export,
 * and Immutable MCA Rule 3(1) Edit Log Timeline Service.
 */
@Service
public class TdsAndEditLogService {

    private static final Pattern BSR_CODE_PATTERN = Pattern.compile("^[0-9]{7}$");
    private static final Pattern TAN_PATTERN = Pattern.compile("^[A-Z]{4}[0-9]{5}[A-Z]$");
    private static final DateTimeFormatter FVU_DATE_FMT = DateTimeFormatter.ofPattern("ddMMyyyy");

    private static final Set<CompanyRole> WRITE_ROLES = Set.of(
        CompanyRole.COMPANY_ADMIN,
        CompanyRole.AUDITOR_APPROVER,
        CompanyRole.SENIOR_ACCOUNTANT,
        CompanyRole.DATA_ENTRY_OPERATOR
    );

    private static final Set<String> VALID_QUARTERS = Set.of("Q1", "Q2", "Q3", "Q4");
    private static final Set<String> VALID_MINOR_HEADS = Set.of("200", "400");
    private static final Set<String> VALID_FORM_TYPES = Set.of("26Q", "27EQ");
    private static final Set<String> VALID_EDIT_LOG_OPERATIONS = Set.of(
        "CREATE", "ALTER", "CANCEL", "DELETE", "APPROVE", "REJECT", "MIGRATE_IN"
    );

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal DEFAULT_NO_PAN_RATE = new BigDecimal("20.00");

    private final AuthorityGuard authorityGuard;
    private final RbacAuthorizationService rbacGuard;
    private final CompanyMasterSequenceHelper sequenceHelper;
    private final StatRulePackAndGstMasterService gstMasterService;
    private final TinkCryptoService tinkCryptoService;
    private final EditLogSnapshotService editLogSnapshotService;
    private final AuditChainService auditChainService;
    private final ObjectMapper objectMapper;
    private final JdbcTemplate businessJdbcTemplate;
    private final TransactionTemplate businessTxTemplate;

    public TdsAndEditLogService(
        AuthorityGuard authorityGuard,
        RbacAuthorizationService rbacGuard,
        CompanyMasterSequenceHelper sequenceHelper,
        StatRulePackAndGstMasterService gstMasterService,
        TinkCryptoService tinkCryptoService,
        EditLogSnapshotService editLogSnapshotService,
        AuditChainService auditChainService,
        ObjectMapper objectMapper,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this.authorityGuard = authorityGuard;
        this.rbacGuard = rbacGuard;
        this.sequenceHelper = sequenceHelper;
        this.gstMasterService = gstMasterService;
        this.tinkCryptoService = tinkCryptoService;
        this.editLogSnapshotService = editLogSnapshotService;
        this.auditChainService = auditChainService;
        this.objectMapper = objectMapper;
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.businessTxTemplate = new TransactionTemplate(businessTransactionManager);
    }

    // -------------------------------------------------------------------------
    // 1. TDS Natures (`GET|POST|PUT|DELETE /tds/natures`)
    // -------------------------------------------------------------------------

    public List<StatutoryDtos.TdsNatureDto> listTdsNatures(
        MoneyCraftPrincipal principal,
        UUID companyId
    ) {
        return listTdsNatures(principal, companyId, false);
    }

    public List<StatutoryDtos.TdsNatureDto> listTdsNatures(
        MoneyCraftPrincipal principal,
        UUID companyId,
        boolean includeInactive
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(status -> {
            setTenantContext(companyId);
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            return gstMasterService.loadCompanyTdsNatureDtos(companyId, scale, includeInactive);
        });
    }

    public StatutoryDtos.TdsNatureDto getTdsNature(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID natureId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(status -> {
            setTenantContext(companyId);
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            return requireTdsNatureById(companyId, natureId, scale);
        });
    }

    public StatutoryDtos.TdsNatureDto createTdsNature(
        MoneyCraftPrincipal actor,
        UUID companyId,
        StatutoryDtos.UpsertTdsNatureRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        NormalizedTdsNatureSpec spec = validateAndNormalizeTdsNature(request);

        return businessTxTemplate.execute(status -> {
            setTenantContext(companyId);
            CompanyMasterSequenceHelper.AllocatedMasterSeq seq =
                sequenceHelper.allocateForCreate(companyId, false);

            Long dupCount = businessJdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM mc_tds_nature
                 WHERE company_id = ?
                   AND upper(section_code) = upper(?)
                   AND upper(payment_code) = upper(?)
                   AND effective_from = ?
                """,
                Long.class,
                companyId,
                spec.sectionCode(),
                spec.paymentCode(),
                spec.effectiveFrom()
            );
            if (dupCount != null && dupCount > 0L) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-TDS-NATURE-DUPLICATE",
                    "Duplicate TDS Nature of Payment",
                    "TDS nature for section '" + spec.sectionCode() + "' / payment code '" + spec.paymentCode()
                        + "' effective " + spec.effectiveFrom() + " already exists."
                );
            }

            UUID natureId = UUID.randomUUID();
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_tds_nature (
                    id, company_id, section_code, payment_code, name, description,
                    rate_individual_huf_pct, rate_other_pct, no_pan_rate_pct,
                    single_bill_threshold, annual_aggregate_threshold, is_tcs,
                    effective_from, active, master_seq_id, alter_id, version_no
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1)
                """,
                natureId,
                companyId,
                spec.sectionCode(),
                spec.paymentCode(),
                spec.name(),
                spec.description(),
                spec.rateIndividualHufPct(),
                spec.rateOtherPct(),
                spec.noPanRatePct(),
                spec.singleBillThreshold(),
                spec.annualAggregateThreshold(),
                spec.isTcs(),
                spec.effectiveFrom(),
                spec.active(),
                seq.masterSeqId(),
                seq.alterId()
            );

            StatutoryDtos.TdsNatureDto created =
                requireTdsNatureById(companyId, natureId, seq.currencyScale());

            editLogSnapshotService.recordVersion(
                companyId,
                "TDS_NATURE",
                natureId,
                created.masterSeqId(),
                created.alterId(),
                created.versionNo(),
                "CREATE",
                actor.principalId(),
                actor.username(),
                created.sectionCode(),
                created.effectiveFrom(),
                null,
                created
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "TDS_NATURE_CREATE",
                "TDS_NATURE",
                natureId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "sectionCode", created.sectionCode(),
                    "paymentCode", created.paymentCode(),
                    "name", created.name(),
                    "versionNo", created.versionNo()
                )
            );
            return created;
        });
    }

    public StatutoryDtos.TdsNatureDto updateTdsNature(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID natureId,
        String ifMatchHeader,
        StatutoryDtos.UpsertTdsNatureRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        long expectedVersion = CompanyMasterSequenceHelper.requireIfMatchVersion(
            ifMatchHeader,
            request == null ? null : request.versionNo()
        );
        NormalizedTdsNatureSpec spec = validateAndNormalizeTdsNature(request);

        return businessTxTemplate.execute(status -> {
            setTenantContext(companyId);
            CompanyMasterSequenceHelper.AllocatedMasterSeq seq =
                sequenceHelper.allocateForAlterOrDelete(companyId, false);

            List<Long> verRows = businessJdbcTemplate.query(
                "SELECT version_no FROM mc_tds_nature WHERE company_id = ? AND id = ? FOR UPDATE",
                (rs, rowNum) -> rs.getLong("version_no"),
                companyId,
                natureId
            );
            if (verRows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-TDS-NATURE-NOT-FOUND",
                    "TDS Nature of Payment Not Found",
                    "TDS nature " + natureId + " does not exist."
                );
            }
            CompanyMasterSequenceHelper.assertExpectedVersion(expectedVersion, verRows.getFirst(), "tds_nature");

            StatutoryDtos.TdsNatureDto before =
                requireTdsNatureById(companyId, natureId, seq.currencyScale());

            Long dupCount = businessJdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM mc_tds_nature
                 WHERE company_id = ?
                   AND upper(section_code) = upper(?)
                   AND upper(payment_code) = upper(?)
                   AND effective_from = ?
                   AND id <> ?
                """,
                Long.class,
                companyId,
                spec.sectionCode(),
                spec.paymentCode(),
                spec.effectiveFrom(),
                natureId
            );
            if (dupCount != null && dupCount > 0L) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-TDS-NATURE-DUPLICATE",
                    "Duplicate TDS Nature of Payment",
                    "TDS nature for section '" + spec.sectionCode() + "' / payment code '" + spec.paymentCode()
                        + "' effective " + spec.effectiveFrom() + " already exists."
                );
            }

            long nextVersion = before.versionNo() + 1L;
            businessJdbcTemplate.update(
                """
                UPDATE mc_tds_nature
                   SET section_code = ?,
                       payment_code = ?,
                       name = ?,
                       description = ?,
                       rate_individual_huf_pct = ?,
                       rate_other_pct = ?,
                       no_pan_rate_pct = ?,
                       single_bill_threshold = ?,
                       annual_aggregate_threshold = ?,
                       is_tcs = ?,
                       effective_from = ?,
                       active = ?,
                       alter_id = ?,
                       version_no = ?,
                       updated_at = CURRENT_TIMESTAMP
                 WHERE company_id = ? AND id = ?
                """,
                spec.sectionCode(),
                spec.paymentCode(),
                spec.name(),
                spec.description(),
                spec.rateIndividualHufPct(),
                spec.rateOtherPct(),
                spec.noPanRatePct(),
                spec.singleBillThreshold(),
                spec.annualAggregateThreshold(),
                spec.isTcs(),
                spec.effectiveFrom(),
                spec.active(),
                seq.alterId(),
                nextVersion,
                companyId,
                natureId
            );

            StatutoryDtos.TdsNatureDto after =
                requireTdsNatureById(companyId, natureId, seq.currencyScale());

            editLogSnapshotService.recordVersion(
                companyId,
                "TDS_NATURE",
                natureId,
                after.masterSeqId(),
                after.alterId(),
                after.versionNo(),
                "ALTER",
                actor.principalId(),
                actor.username(),
                after.sectionCode(),
                after.effectiveFrom(),
                before,
                after
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "TDS_NATURE_ALTER",
                "TDS_NATURE",
                natureId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "sectionCode", after.sectionCode(),
                    "name", after.name(),
                    "versionNo", after.versionNo()
                )
            );
            return after;
        });
    }

    public void deleteTdsNature(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID natureId
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);

        businessTxTemplate.executeWithoutResult(status -> {
            setTenantContext(companyId);
            CompanyMasterSequenceHelper.AllocatedMasterSeq seq =
                sequenceHelper.allocateForAlterOrDelete(companyId, false);

            List<UUID> locked = businessJdbcTemplate.query(
                "SELECT id FROM mc_tds_nature WHERE company_id = ? AND id = ? FOR UPDATE",
                (rs, rowNum) -> rs.getObject("id", UUID.class),
                companyId,
                natureId
            );
            if (locked.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-TDS-NATURE-NOT-FOUND",
                    "TDS Nature of Payment Not Found",
                    "TDS nature " + natureId + " does not exist."
                );
            }

            StatutoryDtos.TdsNatureDto before =
                requireTdsNatureById(companyId, natureId, seq.currencyScale());

            Long refCount = businessJdbcTemplate.queryForObject(
                """
                SELECT (
                    (SELECT COUNT(*) FROM mc_tds_deduction WHERE company_id = ? AND tds_nature_id = ?)
                    + (SELECT COUNT(*) FROM mc_ledger
                        WHERE company_id = ?
                          AND (upper(COALESCE(tds_nature_code, '')) = upper(?)
                               OR upper(COALESCE(tds_nature_code, '')) = upper(?)))
                    + (SELECT COUNT(*) FROM mc_tds_challan WHERE company_id = ? AND upper(section_code) = upper(?))
                )
                """,
                Long.class,
                companyId, natureId,
                companyId, before.sectionCode(), before.paymentCode(),
                companyId, before.sectionCode()
            );
            if (refCount != null && refCount > 0L) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-TDS-NATURE-IN-USE",
                    "TDS Nature of Payment In Use",
                    "TDS nature '" + before.sectionCode() + " - " + before.name()
                        + "' cannot be deleted because ledgers, TDS deductions, or challans reference it."
                );
            }

            businessJdbcTemplate.update(
                "DELETE FROM mc_tds_nature WHERE company_id = ? AND id = ?",
                companyId,
                natureId
            );

            long deleteVersion = before.versionNo() + 1L;
            editLogSnapshotService.recordVersion(
                companyId,
                "TDS_NATURE",
                natureId,
                before.masterSeqId(),
                seq.alterId(),
                deleteVersion,
                "DELETE",
                actor.principalId(),
                actor.username(),
                before.sectionCode(),
                before.effectiveFrom(),
                before,
                before
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "TDS_NATURE_DELETE",
                "TDS_NATURE",
                natureId.toString(),
                "SUCCESS",
                null,
                Map.of("sectionCode", before.sectionCode(), "deletedVersionNo", deleteVersion)
            );
        });
    }

    private StatutoryDtos.TdsNatureDto requireTdsNatureById(UUID companyId, UUID natureId, int scale) {
        List<StatutoryDtos.TdsNatureDto> rows = businessJdbcTemplate.query(
            """
            SELECT id, section_code, payment_code, name, description, rate_individual_huf_pct,
                   rate_other_pct, no_pan_rate_pct, single_bill_threshold,
                   annual_aggregate_threshold, is_tcs, effective_from, active,
                   master_seq_id, alter_id, version_no
              FROM mc_tds_nature
             WHERE company_id = ? AND id = ?
            """,
            (rs, rowNum) -> {
                String name = rs.getString("name");
                String desc = rs.getString("description");
                return new StatutoryDtos.TdsNatureDto(
                    rs.getObject("id", UUID.class),
                    rs.getString("section_code"),
                    rs.getString("payment_code"),
                    name,
                    desc == null || desc.isBlank() ? name : desc,
                    ExactMoneyValidator.formatExactScale(
                        rs.getBigDecimal("single_bill_threshold").setScale(scale, RoundingMode.HALF_UP),
                        scale
                    ),
                    ExactMoneyValidator.formatExactScale(
                        rs.getBigDecimal("annual_aggregate_threshold").setScale(scale, RoundingMode.HALF_UP),
                        scale
                    ),
                    StatRulePackAndGstMasterService.formatRate2(rs.getBigDecimal("rate_individual_huf_pct")),
                    StatRulePackAndGstMasterService.formatRate2(rs.getBigDecimal("rate_other_pct")),
                    StatRulePackAndGstMasterService.formatRate2(rs.getBigDecimal("no_pan_rate_pct")),
                    rs.getBoolean("is_tcs"),
                    rs.getObject("effective_from", LocalDate.class),
                    rs.getBoolean("active"),
                    rs.getLong("master_seq_id"),
                    rs.getLong("alter_id"),
                    rs.getLong("version_no")
                );
            },
            companyId,
            natureId
        );
        if (rows.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-TDS-NATURE-NOT-FOUND",
                "TDS Nature of Payment Not Found",
                "TDS nature " + natureId + " does not exist."
            );
        }
        return rows.getFirst();
    }

    static NormalizedTdsNatureSpec validateAndNormalizeTdsNature(
        StatutoryDtos.UpsertTdsNatureRequest req
    ) {
        if (req == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TDS-NATURE-PAYLOAD-REQUIRED",
                "TDS Nature Payload Required",
                "Request body is required."
            );
        }
        if (req.sectionCode() == null || req.sectionCode().isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TDS-SECTION-REQUIRED",
                "TDS Section Code Required",
                "sectionCode (for example 194C, 194J, 194IA) is required."
            );
        }
        String sectionCode = req.sectionCode().trim().toUpperCase(Locale.ROOT);
        if (sectionCode.length() > 16) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TDS-SECTION-TOO-LONG",
                "Section Code Too Long",
                "sectionCode must not exceed 16 characters."
            );
        }

        if (req.paymentCode() == null || req.paymentCode().isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TDS-PAYMENT-CODE-REQUIRED",
                "TDS Payment Code Required",
                "paymentCode (Protean FVU code, for example 94C or 94J) is required."
            );
        }
        String paymentCode = req.paymentCode().trim().toUpperCase(Locale.ROOT);
        if (paymentCode.length() > 8) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TDS-PAYMENT-CODE-TOO-LONG",
                "Payment Code Too Long",
                "paymentCode must not exceed 8 characters."
            );
        }

        if (req.name() == null || req.name().isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TDS-NAME-REQUIRED",
                "TDS Nature Name Required",
                "name is required."
            );
        }
        String name = req.name().trim();
        if (name.length() > 160) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TDS-NAME-TOO-LONG",
                "TDS Nature Name Too Long",
                "name must not exceed 160 characters."
            );
        }

        String description = req.description() == null || req.description().isBlank()
            ? null
            : req.description().trim();
        if (description != null && description.length() > 255) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TDS-DESC-TOO-LONG",
                "TDS Nature Description Too Long",
                "description must not exceed 255 characters."
            );
        }

        BigDecimal rateInd = ExactMoneyValidator.parseAndValidateBoundedDecimal(
            req.rateIndividualHufPct(),
            6,
            BigDecimal.ZERO,
            HUNDRED,
            false,
            "rateIndividualHufPct"
        );
        BigDecimal rateOther = (req.rateOtherDeducteePct() == null || req.rateOtherDeducteePct().isBlank())
            ? rateInd
            : ExactMoneyValidator.parseAndValidateBoundedDecimal(
                req.rateOtherDeducteePct(),
                6,
                BigDecimal.ZERO,
                HUNDRED,
                false,
                "rateOtherDeducteePct"
            );
        BigDecimal noPanRate = (req.noPanHigherRatePct() == null || req.noPanHigherRatePct().isBlank())
            ? DEFAULT_NO_PAN_RATE
            : ExactMoneyValidator.parseAndValidateBoundedDecimal(
                req.noPanHigherRatePct(),
                6,
                BigDecimal.ZERO,
                HUNDRED,
                false,
                "noPanHigherRatePct"
            );

        BigDecimal singleThreshold = (req.singleBillThreshold() == null || req.singleBillThreshold().isBlank())
            ? BigDecimal.ZERO
            : ExactMoneyValidator.parseAndValidateBoundedDecimal(
                req.singleBillThreshold(),
                6,
                BigDecimal.ZERO,
                null,
                false,
                "singleBillThreshold"
            );
        BigDecimal annualThreshold = (req.annualAggregateThreshold() == null
            || req.annualAggregateThreshold().isBlank())
            ? BigDecimal.ZERO
            : ExactMoneyValidator.parseAndValidateBoundedDecimal(
                req.annualAggregateThreshold(),
                6,
                BigDecimal.ZERO,
                null,
                false,
                "annualAggregateThreshold"
            );

        LocalDate effectiveFrom = req.effectiveFrom() != null
            ? req.effectiveFrom()
            : LocalDate.of(2025, 4, 1);

        return new NormalizedTdsNatureSpec(
            sectionCode,
            paymentCode,
            name,
            description,
            rateInd,
            rateOther,
            noPanRate,
            singleThreshold,
            annualThreshold,
            Boolean.TRUE.equals(req.isTcs()),
            effectiveFrom,
            req.active() == null || req.active()
        );
    }

    record NormalizedTdsNatureSpec(
        String sectionCode,
        String paymentCode,
        String name,
        String description,
        BigDecimal rateIndividualHufPct,
        BigDecimal rateOtherPct,
        BigDecimal noPanRatePct,
        BigDecimal singleBillThreshold,
        BigDecimal annualAggregateThreshold,
        boolean isTcs,
        LocalDate effectiveFrom,
        boolean active
    ) {
    }

    // -------------------------------------------------------------------------
    // 2. Challan ITNS 281 (`POST /tds/challans`)
    // -------------------------------------------------------------------------

    public StatutoryDtos.TdsChallanDto createTdsChallan(
        MoneyCraftPrincipal actor,
        UUID companyId,
        StatutoryDtos.CreateTdsChallanRequest request
    ) {
        authorityGuard.assertWritable();
        rbacGuard.requireCompanyRole(actor, companyId, WRITE_ROLES);
        if (request == null) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-TDS-CHALLAN-INVALID",
                "Invalid TDS Challan Request",
                "Challan payload is required."
            );
        }

        String quarter = normalizeQuarter(request.quarter());
        if (request.sectionCode() == null || request.sectionCode().isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TDS-SECTION-REQUIRED",
                "TDS Section Code Required",
                "sectionCode (for example 194J or 194C) is required."
            );
        }
        String sectionCode = request.sectionCode().trim().toUpperCase(Locale.ROOT);

        if (request.bsrCode() == null || !BSR_CODE_PATTERN.matcher(request.bsrCode().trim()).matches()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TDS-BSR-INVALID",
                "Invalid BSR Code",
                "bsrCode must be a 7-digit numeric bank branch code."
            );
        }
        String bsrCode = request.bsrCode().trim();

        if (request.challanSerialNo() == null || request.challanSerialNo().isBlank()
            || request.challanSerialNo().trim().length() > 10) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TDS-SERIAL-INVALID",
                "Invalid Challan Serial Number",
                "challanSerialNo is required and must be at most 10 characters."
            );
        }
        String challanSerialNo = request.challanSerialNo().trim();

        LocalDate tenderDate = request.depositDate();
        if (tenderDate == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TDS-DATE-REQUIRED",
                "Challan Deposit Date Required",
                "depositDate (or tenderDate) is required."
            );
        }

        String minorHead = request.minorHeadCode() == null || request.minorHeadCode().isBlank()
            ? "200"
            : request.minorHeadCode().trim();
        if (!VALID_MINOR_HEADS.contains(minorHead)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TDS-MINOR-HEAD-INVALID",
                "Invalid Challan Minor Head",
                "minorHeadCode must be '200' (Taxpayer) or '400' (Regular Assessment)."
            );
        }

        return businessTxTemplate.execute(status -> {
            setTenantContext(companyId);
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();

            BigDecimal tdsAmount = parseMoneyOrZero(request.tdsAmount(), scale, "tdsAmount");
            BigDecimal surcharge = parseMoneyOrZero(request.surchargeAmount(), scale, "surchargeAmount");
            BigDecimal cess = parseMoneyOrZero(request.cessAmount(), scale, "cessAmount");
            BigDecimal interest = parseMoneyOrZero(request.interestAmount(), scale, "interestAmount");
            BigDecimal fee234e = parseMoneyOrZero(request.feeSec234eAmount(), scale, "feeSec234eAmount");
            BigDecimal otherPenalty = parseMoneyOrZero(request.otherPenaltyAmount(), scale, "otherPenaltyAmount");

            BigDecimal totalAmount = tdsAmount
                .add(surcharge)
                .add(cess)
                .add(interest)
                .add(fee234e)
                .add(otherPenalty);
            if (totalAmount.compareTo(BigDecimal.ZERO) <= 0) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-TDS-AMOUNT-ZERO",
                    "Challan Amount Must Be Positive",
                    "Total ITNS 281 challan deposit amount must be greater than zero."
                );
            }

            FiscalYearWindow fyWindow = resolveFiscalYearWindow(companyId, request.fiscalYearId(), tenderDate);
            String assessmentYear = request.assessmentYear() != null && !request.assessmentYear().isBlank()
                ? request.assessmentYear().trim()
                : fyWindow.assessmentYear();

            Long dupCount = businessJdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                  FROM mc_tds_challan
                 WHERE company_id = ? AND bsr_code = ? AND tender_date = ? AND challan_serial_no = ?
                """,
                Long.class,
                companyId,
                bsrCode,
                tenderDate,
                challanSerialNo
            );
            if (dupCount != null && dupCount > 0) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-TDS-CHALLAN-DUPLICATE",
                    "Duplicate ITNS 281 Challan",
                    "Challan with BSR " + bsrCode + " and serial " + challanSerialNo + " already exists."
                );
            }

            UUID challanId = UUID.randomUUID();
            String chequeUtr = request.chequeDdUtrNo() == null || request.chequeDdUtrNo().isBlank()
                ? null
                : request.chequeDdUtrNo().trim();

            businessJdbcTemplate.update(
                """
                INSERT INTO mc_tds_challan (
                    id, company_id, payment_journal_id, bank_ledger_id, section_code,
                    quarter, assessment_year, bsr_code, challan_serial_no, tender_date,
                    cheque_dd_utr_no, tds_amount, surcharge_amount, cess_amount,
                    interest_amount, fee_234e_amount, other_penalty_amount,
                    total_challan_amount, minor_head_code
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                challanId,
                companyId,
                request.paymentJournalId(),
                request.bankLedgerId(),
                sectionCode,
                quarter,
                assessmentYear,
                bsrCode,
                challanSerialNo,
                tenderDate,
                chequeUtr,
                tdsAmount,
                surcharge,
                cess,
                interest,
                fee234e,
                otherPenalty,
                totalAmount,
                minorHead
            );

            int linkedCount = linkDeductionsToChallan(
                companyId,
                challanId,
                sectionCode,
                quarter,
                fyWindow,
                tdsAmount.add(surcharge).add(cess),
                request.deductionIds()
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "TDS_CHALLAN_CREATE",
                "TDS_CHALLAN",
                challanId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "quarter", quarter,
                    "sectionCode", sectionCode,
                    "bsrCode", bsrCode,
                    "challanSerialNo", challanSerialNo,
                    "totalAmount", formatScaled(totalAmount, scale),
                    "linkedDeductions", linkedCount
                )
            );

            return loadSingleChallanDto(companyId, challanId, scale);
        });
    }

    public List<StatutoryDtos.TdsChallanDto> listTdsChallans(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID fiscalYearId,
        String rawQuarter,
        String rawSectionCode
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(status -> {
            setTenantContext(companyId);
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            FiscalYearWindow fy = fiscalYearId != null
                ? resolveFiscalYearWindow(companyId, fiscalYearId, null)
                : null;
            List<Object> params = new ArrayList<>();
            params.add(companyId);
            StringBuilder where = new StringBuilder("c.company_id = ?");
            if (fy != null) {
                where.append(" AND c.assessment_year = ?");
                params.add(fy.assessmentYear());
            }
            if (rawQuarter != null && !rawQuarter.isBlank() && !"ALL".equalsIgnoreCase(rawQuarter.trim())) {
                where.append(" AND c.quarter = ?");
                params.add(normalizeQuarter(rawQuarter));
            }
            if (rawSectionCode != null && !rawSectionCode.isBlank()) {
                where.append(" AND upper(c.section_code) = upper(?)");
                params.add(rawSectionCode.trim());
            }
            return queryChallansWithBalances(where.toString(), params.toArray(), scale);
        });
    }

    public List<StatutoryDtos.TdsDeductionRowDto> listTdsDeductions(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID fiscalYearId,
        String rawQuarter,
        String rawSectionCode,
        String rawStatus,
        Boolean isTcsFilter
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(status -> {
            setTenantContext(companyId);
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            FiscalYearWindow fy = resolveFiscalYearWindow(companyId, fiscalYearId, null);
            LocalDate fromDate = fy.startDate();
            LocalDate toDate = fy.endDate();
            if (rawQuarter != null && !rawQuarter.isBlank() && !"ALL".equalsIgnoreCase(rawQuarter.trim())) {
                QuarterDates qd = computeQuarterDates(fy.startDate(), normalizeQuarter(rawQuarter));
                fromDate = qd.fromDate();
                toDate = qd.toDate();
            }

            List<Object> params = new ArrayList<>();
            params.add(companyId);
            params.add(fromDate);
            params.add(toDate);
            StringBuilder extra = new StringBuilder();
            if (isTcsFilter != null) {
                extra.append(" AND n.is_tcs = ?");
                params.add(isTcsFilter);
            }
            if (rawSectionCode != null && !rawSectionCode.isBlank()) {
                extra.append(" AND upper(n.section_code) = upper(?)");
                params.add(rawSectionCode.trim());
            }
            if (rawStatus != null && !rawStatus.isBlank() && !"ALL".equalsIgnoreCase(rawStatus.trim())) {
                String st = rawStatus.trim().toUpperCase(Locale.ROOT);
                if ("UNMAPPED".equals(st) || "UNPAID".equals(st)) {
                    extra.append(" AND d.challan_id IS NULL");
                } else if ("MAPPED".equals(st) || "PAID".equals(st)) {
                    extra.append(" AND d.challan_id IS NOT NULL");
                } else {
                    throw new MoneyCraftException(
                        HttpStatus.BAD_REQUEST,
                        "MC-TDS-STATUS-INVALID",
                        "Invalid Deduction Status Filter",
                        "status must be UNMAPPED, MAPPED, UNPAID, PAID, or ALL."
                    );
                }
            }
            return queryDeductions(companyId, extra.toString(), params.toArray(), scale);
        });
    }

    public StatutoryDtos.TdsChallanDto mapDeductionsToChallan(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID challanId,
        StatutoryDtos.MapChallanDeductionsRequest request
    ) {
        authorityGuard.assertWritable();
        rbacGuard.requireCompanyRole(actor, companyId, WRITE_ROLES);
        if (request == null || request.deductionIds() == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TDS-MAP-PAYLOAD-REQUIRED",
                "Deduction IDs Required",
                "Provide deductionIds list to map against challan " + challanId + "."
            );
        }

        return businessTxTemplate.execute(status -> {
            setTenantContext(companyId);
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();

            List<Map<String, Object>> challans = businessJdbcTemplate.queryForList(
                """
                SELECT id, tds_amount, surcharge_amount, cess_amount, section_code
                  FROM mc_tds_challan
                 WHERE company_id = ? AND id = ?
                 FOR UPDATE
                """,
                companyId,
                challanId
            );
            if (challans.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-TDS-CHALLAN-NOT-FOUND",
                    "ITNS 281 Challan Not Found",
                    "Challan " + challanId + " does not exist."
                );
            }
            Map<String, Object> ch = challans.getFirst();
            BigDecimal challanTaxPool = ((BigDecimal) ch.get("tds_amount"))
                .add((BigDecimal) ch.get("surcharge_amount"))
                .add((BigDecimal) ch.get("cess_amount"));

            if (Boolean.TRUE.equals(request.replaceExisting())) {
                businessJdbcTemplate.update(
                    "UPDATE mc_tds_deduction SET challan_id = NULL WHERE company_id = ? AND challan_id = ?",
                    companyId,
                    challanId
                );
            }

            BigDecimal existingAllocated = businessJdbcTemplate.queryForObject(
                """
                SELECT COALESCE(SUM(total_tax_deducted), 0::numeric)
                  FROM mc_tds_deduction
                 WHERE company_id = ? AND challan_id = ?
                """,
                BigDecimal.class,
                companyId,
                challanId
            );
            BigDecimal runningTotal = existingAllocated == null ? BigDecimal.ZERO : existingAllocated;

            List<UUID> dedIds = request.deductionIds().stream().filter(id -> id != null).distinct().toList();
            List<UUID> toLink = new ArrayList<>();
            for (UUID dId : dedIds) {
                List<Map<String, Object>> dRows = businessJdbcTemplate.queryForList(
                    """
                    SELECT id, total_tax_deducted, challan_id
                      FROM mc_tds_deduction
                     WHERE company_id = ? AND id = ?
                     FOR UPDATE
                    """,
                    companyId,
                    dId
                );
                if (dRows.isEmpty()) {
                    throw new MoneyCraftException(
                        HttpStatus.NOT_FOUND,
                        "MC-TDS-DEDUCTION-NOT-FOUND",
                        "TDS Deduction Not Found",
                        "TDS deduction " + dId + " does not exist."
                    );
                }
                Map<String, Object> dr = dRows.getFirst();
                UUID currentChallan = (UUID) dr.get("challan_id");
                if (challanId.equals(currentChallan)) {
                    continue;
                }
                BigDecimal amt = (BigDecimal) dr.get("total_tax_deducted");
                runningTotal = runningTotal.add(amt);
                toLink.add(dId);
            }

            if (runningTotal.compareTo(challanTaxPool) > 0) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-TDS-CHALLAN-OVERALLOCATED",
                    "Challan Amount Over-Allocated",
                    "Mapped deduction total (" + formatScaled(runningTotal, scale)
                        + ") exceeds ITNS 281 challan tax pool (" + formatScaled(challanTaxPool, scale) + ")."
                );
            }

            for (UUID dId : toLink) {
                businessJdbcTemplate.update(
                    "UPDATE mc_tds_deduction SET challan_id = ? WHERE company_id = ? AND id = ?",
                    challanId,
                    companyId,
                    dId
                );
            }

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "TDS_CHALLAN_MAP",
                "TDS_CHALLAN",
                challanId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "linkedCount", toLink.size(),
                    "allocatedTotal", formatScaled(runningTotal, scale)
                )
            );

            return loadSingleChallanDto(companyId, challanId, scale);
        });
    }

    // -------------------------------------------------------------------------
    // 3. Form 26Q (TDS) & Form 27EQ (TCS) Quarterly Returns
    // -------------------------------------------------------------------------

    public StatutoryDtos.TdsForm26qReportDto getForm26q(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String rawQuarter,
        UUID fiscalYearId
    ) {
        return buildQuarterlyTdsOrTcsReturn(principal, companyId, rawQuarter, fiscalYearId, false);
    }

    public StatutoryDtos.TdsForm26qReportDto getForm27eq(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String rawQuarter,
        UUID fiscalYearId
    ) {
        return buildQuarterlyTdsOrTcsReturn(principal, companyId, rawQuarter, fiscalYearId, true);
    }

    private StatutoryDtos.TdsForm26qReportDto buildQuarterlyTdsOrTcsReturn(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String rawQuarter,
        UUID fiscalYearId,
        boolean tcsOnly
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        String quarter = normalizeQuarter(rawQuarter == null || rawQuarter.isBlank() ? "Q1" : rawQuarter);

        return businessTxTemplate.execute(status -> {
            setTenantContext(companyId);
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            FiscalYearWindow fy = resolveFiscalYearWindow(companyId, fiscalYearId, null);
            QuarterDates qDates = computeQuarterDates(fy.startDate(), quarter);

            List<StatutoryDtos.TdsDeductionRowDto> deductions =
                loadQuarterDeductions(companyId, qDates.fromDate(), qDates.toDate(), tcsOnly, scale);
            List<StatutoryDtos.TdsChallanDto> challans =
                loadQuarterChallans(companyId, quarter, fy.assessmentYear(), deductions, tcsOnly, scale);

            BigDecimal totalGross = BigDecimal.ZERO;
            BigDecimal totalDeducted = BigDecimal.ZERO;
            for (StatutoryDtos.TdsDeductionRowDto row : deductions) {
                totalGross = totalGross.add(new BigDecimal(row.grossAmount()));
                totalDeducted = totalDeducted.add(new BigDecimal(row.tdsAmount()));
            }

            BigDecimal totalDeposited = BigDecimal.ZERO;
            for (StatutoryDtos.TdsChallanDto ch : challans) {
                BigDecimal chTax = new BigDecimal(ch.tdsAmount())
                    .add(new BigDecimal(ch.surchargeAmount()))
                    .add(new BigDecimal(ch.cessAmount()));
                totalDeposited = totalDeposited.add(chTax);
            }

            BigDecimal unpaid = totalDeducted.subtract(totalDeposited).max(BigDecimal.ZERO);

            return new StatutoryDtos.TdsForm26qReportDto(
                quarter,
                fy.id(),
                fy.assessmentYear(),
                deductions,
                challans,
                formatScaled(totalGross, scale),
                formatScaled(totalDeducted, scale),
                formatScaled(totalDeposited, scale),
                formatScaled(unpaid, scale)
            );
        });
    }

    // -------------------------------------------------------------------------
    // 4. Protean (NSDL) FVU 1.2 Pre-Validation & Export (`validate-fvu` & `export-fvu`)
    // -------------------------------------------------------------------------

    public StatutoryDtos.TdsFvuValidationResponseDto validateFvu(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String rawQuarter,
        UUID fiscalYearId,
        String rawFormType
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        String quarter = normalizeQuarter(rawQuarter == null || rawQuarter.isBlank() ? "Q1" : rawQuarter);
        String formType = normalizeFormType(rawFormType);
        boolean tcsOnly = "27EQ".equals(formType);

        return businessTxTemplate.execute(status -> {
            setTenantContext(companyId);
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            FiscalYearWindow fy = resolveFiscalYearWindow(companyId, fiscalYearId, null);
            QuarterDates qDates = computeQuarterDates(fy.startDate(), quarter);
            CompanyFvuHeader header = loadCompanyFvuHeader(companyId);
            List<StatutoryDtos.TdsDeductionRowDto> deductions =
                loadQuarterDeductions(companyId, qDates.fromDate(), qDates.toDate(), tcsOnly, scale);
            List<StatutoryDtos.TdsChallanDto> challans =
                loadQuarterChallans(companyId, quarter, fy.assessmentYear(), deductions, tcsOnly, scale);

            return validateFvuData(header.tan(), formType, quarter, deductions, challans);
        });
    }

    /**
     * Pure Protean FVU 1.2 diagnostic validator — NEVER tolerates missing/fabricated TAN or
     * unlinked deductions without a real persisted ITNS 281 challan.
     */
    public static StatutoryDtos.TdsFvuValidationResponseDto validateFvuData(
        String companyTan,
        String formType,
        String quarter,
        List<StatutoryDtos.TdsDeductionRowDto> deductions,
        List<StatutoryDtos.TdsChallanDto> challans
    ) {
        List<StatutoryDtos.TdsFvuValidationErrorDto> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        if (companyTan == null || companyTan.isBlank()) {
            errors.add(
                new StatutoryDtos.TdsFvuValidationErrorDto(
                    "MC-TDS-TAN-MISSING",
                    "company.tan",
                    null,
                    null,
                    "Company TAN (Tax Deduction and Collection Account Number) is missing. "
                        + "Configure a valid 10-character TAN (e.g. CHEN12345F) on Company Profile before FVU 1.2 export."
                )
            );
        } else if (!TAN_PATTERN.matcher(companyTan.trim().toUpperCase(Locale.ROOT)).matches()) {
            errors.add(
                new StatutoryDtos.TdsFvuValidationErrorDto(
                    "MC-TDS-TAN-INVALID",
                    "company.tan",
                    null,
                    null,
                    "Company TAN '" + companyTan + "' does not match Protean regex ^[A-Z]{4}[0-9]{5}[A-Z]$."
                )
            );
        }

        Map<UUID, StatutoryDtos.TdsChallanDto> challanMap = new LinkedHashMap<>();
        for (StatutoryDtos.TdsChallanDto ch : challans) {
            if (ch.id() != null) {
                challanMap.put(ch.id(), ch);
            }
            if (ch.bsrCode() == null || !BSR_CODE_PATTERN.matcher(ch.bsrCode()).matches()
                || "0000000".equals(ch.bsrCode())) {
                errors.add(
                    new StatutoryDtos.TdsFvuValidationErrorDto(
                        "MC-TDS-BSR-INVALID",
                        "challan.bsrCode",
                        null,
                        null,
                        "ITNS 281 challan serial '" + ch.challanSerialNo()
                            + "' has missing or placeholder BSR code '" + ch.bsrCode() + "'."
                    )
                );
            }
            if (ch.challanSerialNo() == null || ch.challanSerialNo().isBlank()
                || "00000".equals(ch.challanSerialNo())) {
                errors.add(
                    new StatutoryDtos.TdsFvuValidationErrorDto(
                        "MC-TDS-SERIAL-INVALID",
                        "challan.challanSerialNo",
                        null,
                        null,
                        "ITNS 281 challan has missing or placeholder serial number."
                    )
                );
            }
        }

        Map<UUID, BigDecimal> mappedByChallan = new LinkedHashMap<>();
        int mappedCount = 0;
        int unmappedCount = 0;
        for (StatutoryDtos.TdsDeductionRowDto dd : deductions) {
            if (dd.challanId() == null || !challanMap.containsKey(dd.challanId())) {
                unmappedCount++;
                errors.add(
                    new StatutoryDtos.TdsFvuValidationErrorDto(
                        "MC-TDS-UNLINKED-DEDUCTIONS",
                        "deduction.challanId",
                        dd.voucherId(),
                        dd.voucherNumber(),
                        "Deduction on voucher '" + dd.voucherNumber() + "' (" + dd.deducteeName()
                            + ", ₹ " + dd.tdsAmount() + ") is not mapped to any ITNS 281 challan."
                    )
                );
            } else {
                mappedCount++;
                mappedByChallan.merge(dd.challanId(), new BigDecimal(dd.totalTaxDeducted()), BigDecimal::add);
            }
            if (!dd.hasValidPan()) {
                warnings.add(
                    "MC-TDS-WARN-NO-PAN: Deductee '" + dd.deducteeName()
                        + "' (voucher " + dd.voucherNumber() + ") lacks a valid PAN; reported as PANNOTAVBL u/s 206AA."
                );
            }
        }

        for (Map.Entry<UUID, BigDecimal> me : mappedByChallan.entrySet()) {
            StatutoryDtos.TdsChallanDto ch = challanMap.get(me.getKey());
            BigDecimal pool = new BigDecimal(ch.tdsAmount())
                .add(new BigDecimal(ch.surchargeAmount()))
                .add(new BigDecimal(ch.cessAmount()));
            if (me.getValue().compareTo(pool) > 0) {
                errors.add(
                    new StatutoryDtos.TdsFvuValidationErrorDto(
                        "MC-TDS-CHALLAN-OVERALLOCATED",
                        "challan.tdsAmount",
                        null,
                        null,
                        "Challan " + ch.challanSerialNo() + " allocated deductions (" + me.getValue().toPlainString()
                            + ") exceed deposited tax (" + pool.toPlainString() + ")."
                    )
                );
            }
        }

        if (deductions.isEmpty()) {
            warnings.add("MC-TDS-WARN-EMPTY-RETURN: No " + formType + " deductions recorded in " + quarter + " (NIL return).");
        }

        boolean valid = errors.isEmpty();
        return new StatutoryDtos.TdsFvuValidationResponseDto(
            valid,
            errors.size(),
            List.copyOf(errors),
            List.copyOf(warnings),
            "1.2",
            formType,
            quarter,
            companyTan,
            deductions.size(),
            mappedCount,
            unmappedCount,
            valid
        );
    }

    public byte[] exportForm26qFvu(
        MoneyCraftPrincipal actor,
        UUID companyId,
        String rawQuarter,
        UUID fiscalYearId
    ) {
        return exportFormFvu(actor, companyId, rawQuarter, fiscalYearId, "26Q", "FVU");
    }

    public byte[] exportFormFvu(
        MoneyCraftPrincipal actor,
        UUID companyId,
        String rawQuarter,
        UUID fiscalYearId,
        String rawFormType,
        String rawFileFormat
    ) {
        rbacGuard.requireCompanyAccess(actor, companyId);
        String quarter = normalizeQuarter(rawQuarter == null || rawQuarter.isBlank() ? "Q1" : rawQuarter);
        String formType = normalizeFormType(rawFormType);
        String fileFormat = (rawFileFormat == null || rawFileFormat.isBlank())
            ? "FVU"
            : rawFileFormat.trim().toUpperCase(Locale.ROOT);
        if (!"FVU".equals(fileFormat) && !"TXT".equals(fileFormat)) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-TDS-FORMAT-INVALID",
                "Unsupported FVU Export Format",
                "fileFormat must be FVU or TXT."
            );
        }
        boolean tcsOnly = "27EQ".equals(formType);

        return businessTxTemplate.execute(status -> {
            setTenantContext(companyId);
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            FiscalYearWindow fy = resolveFiscalYearWindow(companyId, fiscalYearId, null);
            QuarterDates qDates = computeQuarterDates(fy.startDate(), quarter);

            CompanyFvuHeader companyHeader = loadCompanyFvuHeader(companyId);
            StatRulePackAndGstMasterService.RulePackConfig rulePack =
                gstMasterService.loadActiveRulePack(qDates.toDate());
            String fvuSchemaVer = rulePack.fvuSchemaVersion();

            List<StatutoryDtos.TdsDeductionRowDto> deductions =
                loadQuarterDeductions(companyId, qDates.fromDate(), qDates.toDate(), tcsOnly, scale);
            List<StatutoryDtos.TdsChallanDto> challans =
                loadQuarterChallans(companyId, quarter, fy.assessmentYear(), deductions, tcsOnly, scale);

            // STRICT Protean FVU 1.2 validation — ZERO fabricated TANs or fake "0000000" challans!
            StatutoryDtos.TdsFvuValidationResponseDto validation =
                validateFvuData(companyHeader.tan(), formType, quarter, deductions, challans);
            if (!validation.valid()) {
                Map<String, String> fieldErrors = new LinkedHashMap<>();
                String primaryCode = "MC-TDS-FVU-VALIDATION-FAILED";
                int idx = 1;
                for (StatutoryDtos.TdsFvuValidationErrorDto err : validation.errors()) {
                    if ("MC-TDS-FVU-VALIDATION-FAILED".equals(primaryCode)) {
                        primaryCode = err.code();
                    }
                    fieldErrors.put(err.field() + "[" + (idx++) + "]", err.code() + ": " + err.message());
                }
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    primaryCode,
                    "Protean FVU 1.2 Pre-Validation Failed",
                    "Cannot export " + formType + " FVU 1.2 (" + validation.errorCount()
                        + " validation error(s)). Resolve TAN and ITNS 281 challan mappings first.",
                    fieldErrors
                );
            }

            Map<UUID, List<StatutoryDtos.TdsDeductionRowDto>> byChallan = new LinkedHashMap<>();
            for (StatutoryDtos.TdsChallanDto ch : challans) {
                byChallan.put(ch.id(), new ArrayList<>());
            }
            for (StatutoryDtos.TdsDeductionRowDto dd : deductions) {
                byChallan.get(dd.challanId()).add(dd);
            }

            List<ChallanBucket> buckets = new ArrayList<>();
            for (StatutoryDtos.TdsChallanDto ch : challans) {
                List<StatutoryDtos.TdsDeductionRowDto> linked = byChallan.getOrDefault(ch.id(), List.of());
                if (!linked.isEmpty() || deductions.isEmpty()) {
                    buckets.add(new ChallanBucket(ch, linked));
                }
            }

            BigDecimal totalChallanDeposit = BigDecimal.ZERO;
            BigDecimal totalDeducteeTax = BigDecimal.ZERO;
            for (ChallanBucket bucket : buckets) {
                totalChallanDeposit = totalChallanDeposit.add(new BigDecimal(bucket.challan().totalAmount()));
                for (StatutoryDtos.TdsDeductionRowDto dd : bucket.deductions()) {
                    totalDeducteeTax = totalDeducteeTax.add(new BigDecimal(dd.totalTaxDeducted()));
                }
            }

            String prepDate = FVU_DATE_FMT.format(qDates.toDate());
            String fyCompact = formatCompactFy(fy.startDate().getYear());
            String ayCompact = formatCompactFy(fy.startDate().getYear() + 1);
            String normalizedTan = companyHeader.tan().trim().toUpperCase(Locale.ROOT);

            StringBuilder fvu = new StringBuilder(2048);
            fvu.append("FH^NS1^R^")
                .append(prepDate)
                .append("^1^D^")
                .append(normalizedTan)
                .append("^1^MoneyCraft 1.0.0^FVU ")
                .append(fvuSchemaVer)
                .append('\n');

            fvu.append("BH^1^")
                .append(buckets.size())
                .append('^')
                .append(formType)
                .append("^N^^^")
                .append(normalizedTan)
                .append("^^")
                .append(companyHeader.pan())
                .append('^')
                .append(fyCompact)
                .append('^')
                .append(ayCompact)
                .append('^')
                .append(quarter)
                .append('^')
                .append(sanitizeCaret(companyHeader.legalName()))
                .append('^')
                .append(companyHeader.stateCode())
                .append('^')
                .append(companyHeader.pincode())
                .append('^')
                .append(formatScaled(totalChallanDeposit, scale))
                .append('^')
                .append(formatScaled(totalDeducteeTax, scale))
                .append('\n');

            int challanRecNo = 1;
            for (ChallanBucket bucket : buckets) {
                StatutoryDtos.TdsChallanDto ch = bucket.challan();
                List<StatutoryDtos.TdsDeductionRowDto> dds = bucket.deductions();
                BigDecimal otherAmt = new BigDecimal(ch.feeSec234eAmount())
                    .add(new BigDecimal(ch.otherPenaltyAmount()));

                fvu.append("CD^1^")
                    .append(challanRecNo)
                    .append('^')
                    .append(dds.size())
                    .append("^N^")
                    .append(ch.tdsAmount())
                    .append('^')
                    .append(ch.surchargeAmount())
                    .append('^')
                    .append(ch.cessAmount())
                    .append('^')
                    .append(ch.interestAmount())
                    .append('^')
                    .append(formatScaled(otherAmt, scale))
                    .append('^')
                    .append(ch.totalAmount())
                    .append('^')
                    .append(ch.bsrCode())
                    .append('^')
                    .append(FVU_DATE_FMT.format(ch.depositDate()))
                    .append('^')
                    .append(sanitizeCaret(ch.challanSerialNo()))
                    .append('^')
                    .append(ch.minorHeadCode())
                    .append('^')
                    .append(sanitizeCaret(ch.sectionCode()))
                    .append('\n');

                int ddRecNo = 1;
                for (StatutoryDtos.TdsDeductionRowDto dd : dds) {
                    String panField = dd.hasValidPan() && dd.deducteePan() != null
                        ? dd.deducteePan()
                        : "PANNOTAVBL";
                    String deducteeCode = isCompanyPan(panField) ? "01" : "02";
                    String remarksFlag = dd.deductionReasonCode() != null && !dd.deductionReasonCode().isBlank()
                        ? dd.deductionReasonCode()
                        : (dd.isNoPanHigherRate() ? "C"
                            : (dd.lowerCertNumber() != null && !dd.lowerCertNumber().isBlank() ? "A" : ""));
                    String zeroFmt = formatScaled(BigDecimal.ZERO, scale);
                    String dedDateStr = FVU_DATE_FMT.format(dd.deductionDate());

                    fvu.append("DD^1^")
                        .append(challanRecNo)
                        .append('^')
                        .append(ddRecNo)
                        .append("^O^")
                        .append(deducteeCode)
                        .append('^')
                        .append(panField)
                        .append('^')
                        .append(sanitizeCaret(dd.deducteeName()))
                        .append('^')
                        .append(dd.tdsAmount())
                        .append('^')
                        .append(zeroFmt)
                        .append('^')
                        .append(zeroFmt)
                        .append('^')
                        .append(dd.totalTaxDeducted())
                        .append('^')
                        .append(dd.grossCreditedAmount())
                        .append('^')
                        .append(dedDateStr)
                        .append('^')
                        .append(dedDateStr)
                        .append('^')
                        .append(sanitizeCaret(dd.paymentCode() != null ? dd.paymentCode() : dd.sectionCode()))
                        .append('^')
                        .append(dd.appliedRatePct())
                        .append('^')
                        .append(remarksFlag)
                        .append('^')
                        .append(dd.lowerCertNumber() == null ? "" : sanitizeCaret(dd.lowerCertNumber()))
                        .append('\n');
                    ddRecNo++;
                }
                challanRecNo++;
            }

            if (authorityGuard.isLeaseHealthy()) {
                auditChainService.appendCompanyEvent(
                    companyId,
                    actor.principalId(),
                    actor.kind(),
                    "TDS_FVU_EXPORT",
                    "TDS_FORM_" + formType,
                    quarter + ":" + fy.assessmentYear(),
                    "SUCCESS",
                    null,
                    Map.of(
                        "formType", formType,
                        "fileFormat", fileFormat,
                        "tan", normalizedTan,
                        "quarter", quarter,
                        "assessmentYear", fy.assessmentYear(),
                        "challanCount", buckets.size(),
                        "deductionCount", deductions.size(),
                        "fvuSchemaVersion", fvuSchemaVer
                    )
                );
            }

            return fvu.toString().getBytes(StandardCharsets.UTF_8);
        });
    }

    // -------------------------------------------------------------------------
    // 5. Immutable MCA Rule 3(1) Edit Log Versions & Complete 18-Entity Explorer
    // -------------------------------------------------------------------------

    public StatutoryDtos.EditLogExplorerResponseDto exploreEditLog(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String rawEntityType,
        String rawOperation,
        UUID actorPrincipalId,
        LocalDate fromDate,
        LocalDate toDate,
        String search,
        String cursor,
        Integer rawLimit
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        String entityTypeFilter = (rawEntityType == null || rawEntityType.isBlank()
            || "ALL".equalsIgnoreCase(rawEntityType.trim()))
            ? null
            : normalizeEditLogEntityType(rawEntityType);
        String opFilter = normalizeEditLogOperationFilter(rawOperation);
        int limit = rawLimit == null ? 50 : Math.max(1, Math.min(rawLimit, 200));
        int offset = parseExplorerCursorOffset(cursor);

        String finalEntityType = entityTypeFilter;
        String finalOp = opFilter;
        return businessTxTemplate.execute(status -> {
            setTenantContext(companyId);

            List<Object> innerParams = new ArrayList<>();
            innerParams.add(companyId);
            StringBuilder innerWhere = new StringBuilder("v.company_id = ?");
            if (finalEntityType != null) {
                innerWhere.append(" AND v.entity_type = ?");
                innerParams.add(finalEntityType);
            }

            List<Object> outerParams = new ArrayList<>(innerParams);
            StringBuilder outerWhere = new StringBuilder("WHERE 1 = 1");
            if (finalOp != null) {
                outerWhere.append(" AND latest_operation = ?");
                outerParams.add(finalOp);
            }
            if (actorPrincipalId != null) {
                outerWhere.append(" AND last_actor_principal_id = ?");
                outerParams.add(actorPrincipalId);
            }
            if (fromDate != null) {
                outerWhere.append(" AND last_occurred_at >= ?");
                outerParams.add(Timestamp.from(fromDate.atStartOfDay(ZoneOffset.UTC).toInstant()));
            }
            if (toDate != null) {
                outerWhere.append(" AND last_occurred_at < ?");
                outerParams.add(Timestamp.from(toDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant()));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                outerWhere.append(
                    " AND (lower(COALESCE(display_label, '')) LIKE ? "
                        + "OR lower(COALESCE(voucher_number_snapshot, '')) LIKE ? "
                        + "OR lower(COALESCE(last_actor_username, '')) LIKE ? "
                        + "OR lower(entity_type) LIKE ?)"
                );
                outerParams.add(pattern);
                outerParams.add(pattern);
                outerParams.add(pattern);
                outerParams.add(pattern);
            }

            String cte =
                """
                WITH ranked AS (
                    SELECT v.entity_type,
                           v.entity_id,
                           v.master_id,
                           v.alter_id AS latest_alter_id,
                           v.version_no AS latest_version_no,
                           v.operation AS latest_operation,
                           v.actor_principal_id AS last_actor_principal_id,
                           v.actor_username AS last_actor_username,
                           v.occurred_at AS last_occurred_at,
                           v.voucher_number_snapshot,
                           v.voucher_date_snapshot,
                           COALESCE(
                               CASE WHEN jsonb_typeof(v.changed_fields) = 'array'
                                    THEN jsonb_array_length(v.changed_fields)
                                    ELSE 0 END,
                               0
                           ) AS latest_changed_field_count,
                           COALESCE(
                               NULLIF(v.voucher_number_snapshot, ''),
                               NULLIF(v.canonical_snapshot->>'name', ''),
                               NULLIF(v.canonical_snapshot->>'legalName', ''),
                               NULLIF(v.canonical_snapshot->>'registrationName', ''),
                               NULLIF(v.canonical_snapshot->>'sectionCode', ''),
                               NULLIF(v.canonical_snapshot->>'symbol', ''),
                               NULLIF(v.canonical_snapshot->>'code', ''),
                               v.entity_id::text
                           ) AS display_label,
                           COUNT(*) OVER (PARTITION BY v.entity_type, v.entity_id) AS version_count,
                           ROW_NUMBER() OVER (
                               PARTITION BY v.entity_type, v.entity_id
                               ORDER BY v.version_no DESC, v.occurred_at DESC
                           ) AS rn
                      FROM mc_edit_log_version v
                     WHERE
                """ + innerWhere + "\n" + """
                ),
                latest AS (
                    SELECT * FROM ranked WHERE rn = 1
                )
                """;

            List<Object> pageParams = new ArrayList<>(outerParams);
            pageParams.add(limit + 1);
            pageParams.add(offset);

            List<StatutoryDtos.EditLogExplorerItemDto> fetched = businessJdbcTemplate.query(
                cte + """
                    SELECT entity_type, entity_id, display_label, voucher_number_snapshot,
                           voucher_date_snapshot, version_count, latest_version_no, master_id,
                           latest_alter_id, latest_operation, last_actor_principal_id,
                           last_actor_username, last_occurred_at, latest_changed_field_count
                      FROM latest
                    """ + " " + outerWhere
                    + " ORDER BY last_occurred_at DESC, entity_type ASC, entity_id ASC LIMIT ? OFFSET ?",
                (rs, rowNum) -> {
                    String latestOp = rs.getString("latest_operation");
                    Timestamp ts = rs.getTimestamp("last_occurred_at");
                    return new StatutoryDtos.EditLogExplorerItemDto(
                        rs.getString("entity_type"),
                        rs.getObject("entity_id", UUID.class),
                        rs.getString("display_label"),
                        rs.getString("voucher_number_snapshot"),
                        rs.getObject("voucher_date_snapshot", LocalDate.class),
                        rs.getLong("version_count"),
                        rs.getLong("latest_version_no"),
                        rs.getLong("master_id"),
                        rs.getLong("latest_alter_id"),
                        latestOp,
                        rs.getObject("last_actor_principal_id", UUID.class),
                        rs.getString("last_actor_username"),
                        ts == null ? Instant.now() : ts.toInstant(),
                        "DELETE".equals(latestOp),
                        "CANCEL".equals(latestOp),
                        rs.getInt("latest_changed_field_count")
                    );
                },
                pageParams.toArray()
            );

            boolean hasMore = fetched.size() > limit;
            List<StatutoryDtos.EditLogExplorerItemDto> page = hasMore
                ? fetched.subList(0, limit)
                : fetched;
            String nextCursor = hasMore ? "offset:" + (offset + limit) : null;
            return new StatutoryDtos.EditLogExplorerResponseDto(
                companyId,
                page.size(),
                hasMore,
                nextCursor,
                List.copyOf(page)
            );
        });
    }

    public List<StatutoryDtos.EditLogVersionDto> listEditLogVersions(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String rawEntityType,
        UUID entityId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        if (rawEntityType == null || rawEntityType.isBlank() || entityId == null) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-EDITLOG-QUERY-INVALID",
                "Invalid Edit Log Query",
                "Both entityType and entityId are required."
            );
        }
        String normalizedType = normalizeEditLogEntityType(rawEntityType);

        return businessTxTemplate.execute(status -> {
            setTenantContext(companyId);
            return businessJdbcTemplate.query(
                """
                SELECT id, entity_type, entity_id, version_no, master_id, alter_id,
                       operation, actor_principal_id, actor_username, occurred_at,
                       voucher_number_snapshot, voucher_date_snapshot,
                       canonical_snapshot::text AS canonical_json,
                       changed_fields::text AS changed_fields_json,
                       snapshot_sha256
                  FROM mc_edit_log_version
                 WHERE company_id = ?
                   AND entity_type = ?
                   AND entity_id = ?
                 ORDER BY version_no ASC
                """,
                (rs, rowNum) -> {
                    Timestamp ts = rs.getTimestamp("occurred_at");
                    Instant occurredAt = ts == null ? Instant.now() : ts.toInstant();
                    byte[] shaBytes = rs.getBytes("snapshot_sha256");
                    String shaHex = shaBytes == null ? "" : HexFormat.of().formatHex(shaBytes);
                    Object canonicalObj = parseJsonObjectOrRaw(rs.getString("canonical_json"));
                    List<StatutoryDtos.EditLogChangedFieldDto> diffs =
                        parseChangedFields(rs.getString("changed_fields_json"));

                    return new StatutoryDtos.EditLogVersionDto(
                        rs.getObject("id", UUID.class),
                        rs.getString("entity_type"),
                        rs.getObject("entity_id", UUID.class),
                        rs.getLong("version_no"),
                        rs.getLong("master_id"),
                        rs.getLong("alter_id"),
                        rs.getString("operation"),
                        rs.getObject("actor_principal_id", UUID.class),
                        rs.getString("actor_username"),
                        occurredAt,
                        rs.getString("voucher_number_snapshot"),
                        rs.getObject("voucher_date_snapshot", LocalDate.class),
                        canonicalObj,
                        diffs,
                        shaHex
                    );
                },
                companyId,
                normalizedType,
                entityId
            );
        });
    }

    // -------------------------------------------------------------------------
    // Internal Helpers
    // -------------------------------------------------------------------------

    private void setTenantContext(UUID companyId) {
        businessJdbcTemplate.queryForObject(
            "SELECT set_config('app.current_company_id', ?, true)",
            String.class,
            companyId.toString()
        );
    }

    private BigDecimal parseMoneyOrZero(String raw, int scale, String fieldName) {
        if (raw == null || raw.isBlank()) {
            return BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY);
        }
        return ExactMoneyValidator.parseAndValidateExactScale(raw, scale, fieldName);
    }

    private String formatScaled(BigDecimal value, int scale) {
        BigDecimal safe = value == null ? BigDecimal.ZERO : value.stripTrailingZeros();
        if (safe.scale() <= scale) {
            return ExactMoneyValidator.formatExactScale(safe, scale);
        }
        return safe.setScale(scale, RoundingMode.HALF_UP).toPlainString();
    }

    private String normalizeQuarter(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TDS-QUARTER-INVALID",
                "Invalid TDS Quarter",
                "quarter must be one of Q1, Q2, Q3, or Q4."
            );
        }
        String q = raw.trim().toUpperCase(Locale.ROOT);
        if (!VALID_QUARTERS.contains(q)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TDS-QUARTER-INVALID",
                "Invalid TDS Quarter",
                "quarter '" + raw + "' must be one of Q1, Q2, Q3, or Q4."
            );
        }
        return q;
    }

    private record FiscalYearWindow(
        UUID id,
        LocalDate startDate,
        LocalDate endDate,
        String assessmentYear
    ) {
    }

    private record QuarterDates(LocalDate fromDate, LocalDate toDate) {
    }

    private record CompanyFvuHeader(
        String tan,
        String pan,
        String legalName,
        String stateCode,
        String pincode
    ) {
    }

    private record ChallanBucket(
        StatutoryDtos.TdsChallanDto challan,
        List<StatutoryDtos.TdsDeductionRowDto> deductions
    ) {
    }

    private FiscalYearWindow resolveFiscalYearWindow(
        UUID companyId,
        UUID fiscalYearId,
        LocalDate fallbackDate
    ) {
        if (fiscalYearId != null) {
            List<FiscalYearWindow> rows = businessJdbcTemplate.query(
                "SELECT id, start_date, end_date FROM mc_fiscal_year WHERE company_id = ? AND id = ?",
                (rs, rowNum) -> {
                    LocalDate start = rs.getObject("start_date", LocalDate.class);
                    LocalDate end = rs.getObject("end_date", LocalDate.class);
                    return new FiscalYearWindow(
                        rs.getObject("id", UUID.class),
                        start,
                        end,
                        computeAssessmentYear(start)
                    );
                },
                companyId,
                fiscalYearId
            );
            if (rows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-ACC-FY-NOT-FOUND",
                    "Fiscal Year Not Found",
                    "Fiscal year " + fiscalYearId + " does not exist."
                );
            }
            return rows.getFirst();
        }

        if (fallbackDate != null) {
            List<FiscalYearWindow> matching = businessJdbcTemplate.query(
                """
                SELECT id, start_date, end_date
                  FROM mc_fiscal_year
                 WHERE company_id = ?
                   AND ? BETWEEN start_date AND end_date
                 LIMIT 1
                """,
                (rs, rowNum) -> {
                    LocalDate start = rs.getObject("start_date", LocalDate.class);
                    LocalDate end = rs.getObject("end_date", LocalDate.class);
                    return new FiscalYearWindow(
                        rs.getObject("id", UUID.class),
                        start,
                        end,
                        computeAssessmentYear(start)
                    );
                },
                companyId,
                fallbackDate
            );
            if (!matching.isEmpty()) {
                return matching.getFirst();
            }
        }

        List<FiscalYearWindow> latest = businessJdbcTemplate.query(
            """
            SELECT id, start_date, end_date
              FROM mc_fiscal_year
             WHERE company_id = ?
             ORDER BY is_closed ASC, start_date DESC
             LIMIT 1
            """,
            (rs, rowNum) -> {
                LocalDate start = rs.getObject("start_date", LocalDate.class);
                LocalDate end = rs.getObject("end_date", LocalDate.class);
                return new FiscalYearWindow(
                    rs.getObject("id", UUID.class),
                    start,
                    end,
                    computeAssessmentYear(start)
                );
            },
            companyId
        );
        if (!latest.isEmpty()) {
            return latest.getFirst();
        }

        LocalDate ref = fallbackDate == null ? LocalDate.now(ZoneOffset.UTC) : fallbackDate;
        int startYear = ref.getMonthValue() >= 4 ? ref.getYear() : ref.getYear() - 1;
        LocalDate start = LocalDate.of(startYear, 4, 1);
        LocalDate end = LocalDate.of(startYear + 1, 3, 31);
        return new FiscalYearWindow(null, start, end, computeAssessmentYear(start));
    }

    private String computeAssessmentYear(LocalDate fyStart) {
        int ayStart = fyStart.getYear() + 1;
        int ayEndShort = (ayStart + 1) % 100;
        return String.format(Locale.ROOT, "%04d-%02d", ayStart, ayEndShort);
    }

    private String formatCompactFy(int startYear) {
        int endShort = (startYear + 1) % 100;
        return String.format(Locale.ROOT, "%04d%02d", startYear, endShort);
    }

    private QuarterDates computeQuarterDates(LocalDate fyStart, String quarter) {
        int startYear = fyStart.getYear();
        return switch (quarter) {
            case "Q1" -> new QuarterDates(
                LocalDate.of(startYear, 4, 1),
                LocalDate.of(startYear, 6, 30)
            );
            case "Q2" -> new QuarterDates(
                LocalDate.of(startYear, 7, 1),
                LocalDate.of(startYear, 9, 30)
            );
            case "Q3" -> new QuarterDates(
                LocalDate.of(startYear, 10, 1),
                LocalDate.of(startYear, 12, 31)
            );
            case "Q4" -> new QuarterDates(
                LocalDate.of(startYear + 1, 1, 1),
                LocalDate.of(startYear + 1, 3, 31)
            );
            default -> throw new IllegalStateException("Unexpected quarter: " + quarter);
        };
    }

    private int linkDeductionsToChallan(
        UUID companyId,
        UUID challanId,
        String sectionCode,
        String quarter,
        FiscalYearWindow fyWindow,
        BigDecimal availableTaxPool,
        List<UUID> explicitDeductionIds
    ) {
        if (explicitDeductionIds != null && !explicitDeductionIds.isEmpty()) {
            int updated = 0;
            for (UUID deductionId : explicitDeductionIds) {
                if (deductionId != null) {
                    updated += businessJdbcTemplate.update(
                        """
                        UPDATE mc_tds_deduction
                           SET challan_id = ?
                         WHERE company_id = ? AND id = ?
                        """,
                        challanId,
                        companyId,
                        deductionId
                    );
                }
            }
            return updated;
        }

        QuarterDates qDates = computeQuarterDates(fyWindow.startDate(), quarter);
        List<OpenDeductionCandidate> candidates = businessJdbcTemplate.query(
            """
            SELECT d.id, d.total_tax_deducted
              FROM mc_tds_deduction d
              JOIN mc_tds_nature n
                ON n.company_id = d.company_id AND n.id = d.tds_nature_id
              JOIN mc_journal j
                ON j.company_id = d.company_id AND j.id = d.journal_id
             WHERE d.company_id = ?
               AND d.challan_id IS NULL
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND upper(n.section_code) = ?
               AND d.deduction_date BETWEEN ? AND ?
             ORDER BY d.deduction_date ASC, d.created_at ASC, d.id ASC
               FOR UPDATE OF d
            """,
            (rs, rowNum) -> new OpenDeductionCandidate(
                rs.getObject("id", UUID.class),
                rs.getBigDecimal("total_tax_deducted")
            ),
            companyId,
            sectionCode,
            qDates.fromDate(),
            qDates.toDate()
        );

        BigDecimal remaining = availableTaxPool;
        int count = 0;
        for (OpenDeductionCandidate candidate : candidates) {
            if (remaining.compareTo(candidate.taxAmount()) < 0) {
                continue;
            }
            int rows = businessJdbcTemplate.update(
                "UPDATE mc_tds_deduction SET challan_id = ? WHERE company_id = ? AND id = ?",
                challanId,
                companyId,
                candidate.id()
            );
            if (rows > 0) {
                remaining = remaining.subtract(candidate.taxAmount());
                count += rows;
            }
        }
        return count;
    }

    private record OpenDeductionCandidate(UUID id, BigDecimal taxAmount) {
    }

    private List<StatutoryDtos.TdsDeductionRowDto> loadQuarterDeductions(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        boolean tcsOnly,
        int scale
    ) {
        return queryDeductions(
            companyId,
            " AND n.is_tcs = ?",
            new Object[] {companyId, fromDate, toDate, tcsOnly},
            scale
        );
    }

    private List<StatutoryDtos.TdsDeductionRowDto> queryDeductions(
        UUID companyId,
        String extraWhere,
        Object[] params,
        int scale
    ) {
        return businessJdbcTemplate.query(
            """
            SELECT d.id, d.journal_id, COALESCE(j.voucher_number, '') AS voucher_number,
                   d.deduction_date, n.section_code, n.payment_code, n.is_tcs,
                   d.party_ledger_id, pl.name AS party_name,
                   pl.pan_siv, pl.pan_plain_masked,
                   d.is_no_pan_higher_rate, d.lower_deduction_cert_no, d.deduction_reason_code,
                   d.gross_credited_amount, d.applied_rate_pct,
                   d.tds_amount, d.total_tax_deducted,
                   d.challan_id, c.challan_serial_no
              FROM mc_tds_deduction d
              JOIN mc_journal j
                ON j.company_id = d.company_id AND j.id = d.journal_id
              JOIN mc_tds_nature n
                ON n.company_id = d.company_id AND n.id = d.tds_nature_id
              JOIN mc_ledger pl
                ON pl.company_id = d.company_id AND pl.id = d.party_ledger_id
              LEFT JOIN mc_tds_challan c
                ON c.company_id = d.company_id AND c.id = d.challan_id
             WHERE d.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND d.deduction_date BETWEEN ? AND ?
            """ + extraWhere + " ORDER BY d.deduction_date ASC, j.voucher_number ASC, d.id ASC",
            (rs, rowNum) -> {
                byte[] panSiv = rs.getBytes("pan_siv");
                String panPlain = decryptPanOrFallback(companyId, panSiv);
                boolean hasValidPan = panPlain != null && !panPlain.isBlank()
                    && !"PANNOTAVBL".equalsIgnoreCase(panPlain);
                String wirePan = hasValidPan ? panPlain : "PANNOTAVBL";
                String masked = rs.getString("pan_plain_masked");
                if ((masked == null || masked.isBlank()) && hasValidPan && panPlain.length() == 10) {
                    masked = panPlain.substring(0, 5) + "****" + panPlain.substring(9);
                }

                boolean noPanRate = rs.getBoolean("is_no_pan_higher_rate");
                String grossFmt = formatScaled(rs.getBigDecimal("gross_credited_amount"), scale);
                String rateFmt = formatScaled(rs.getBigDecimal("applied_rate_pct"), 2);
                String tdsFmt = formatScaled(rs.getBigDecimal("tds_amount"), scale);
                String totalTaxFmt = formatScaled(rs.getBigDecimal("total_tax_deducted"), scale);

                return new StatutoryDtos.TdsDeductionRowDto(
                    rs.getObject("id", UUID.class),
                    rs.getObject("journal_id", UUID.class),
                    rs.getString("voucher_number"),
                    rs.getObject("deduction_date", LocalDate.class),
                    rs.getString("section_code"),
                    rs.getString("payment_code"),
                    rs.getObject("party_ledger_id", UUID.class),
                    rs.getString("party_name"),
                    wirePan,
                    masked,
                    hasValidPan,
                    noPanRate,
                    noPanRate,
                    rs.getString("lower_deduction_cert_no"),
                    grossFmt,
                    grossFmt,
                    rateFmt,
                    rateFmt,
                    tdsFmt,
                    totalTaxFmt,
                    rs.getObject("challan_id", UUID.class),
                    rs.getString("challan_serial_no"),
                    rs.getString("deduction_reason_code"),
                    rs.getBoolean("is_tcs")
                );
            },
            params
        );
    }

    private StatutoryDtos.TdsChallanDto loadSingleChallanDto(UUID companyId, UUID challanId, int scale) {
        List<StatutoryDtos.TdsChallanDto> list = queryChallansWithBalances(
            "c.company_id = ? AND c.id = ?",
            new Object[] {companyId, challanId},
            scale
        );
        if (list.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-TDS-CHALLAN-NOT-FOUND",
                "ITNS 281 Challan Not Found",
                "Challan " + challanId + " does not exist."
            );
        }
        return list.getFirst();
    }

    private List<StatutoryDtos.TdsChallanDto> loadQuarterChallans(
        UUID companyId,
        String quarter,
        String assessmentYear,
        List<StatutoryDtos.TdsDeductionRowDto> deductions,
        boolean tcsOnly,
        int scale
    ) {
        String tcsClause = tcsOnly
            ? " AND (upper(c.section_code) LIKE '206C%' OR EXISTS ("
                + "SELECT 1 FROM mc_tds_deduction td JOIN mc_tds_nature tn "
                + "ON tn.company_id = td.company_id AND tn.id = td.tds_nature_id "
                + "WHERE td.company_id = c.company_id AND td.challan_id = c.id AND tn.is_tcs = true))"
            : " AND upper(c.section_code) NOT LIKE '206C%'";
        return queryChallansWithBalances(
            "c.company_id = ? AND c.quarter = ? AND c.assessment_year = ?" + tcsClause,
            new Object[] {companyId, quarter, assessmentYear},
            scale
        );
    }

    private List<StatutoryDtos.TdsChallanDto> queryChallansWithBalances(
        String whereClause,
        Object[] params,
        int scale
    ) {
        return businessJdbcTemplate.query(
            """
            SELECT c.id, c.quarter, c.assessment_year, c.section_code, c.bsr_code,
                   c.challan_serial_no, c.tender_date, c.tds_amount, c.surcharge_amount,
                   c.cess_amount, c.interest_amount, c.fee_234e_amount, c.other_penalty_amount,
                   c.total_challan_amount, c.minor_head_code,
                   (SELECT COUNT(*) FROM mc_tds_deduction d
                     WHERE d.company_id = c.company_id AND d.challan_id = c.id) AS linked_cnt,
                   COALESCE((SELECT SUM(d.total_tax_deducted) FROM mc_tds_deduction d
                     WHERE d.company_id = c.company_id AND d.challan_id = c.id), 0::numeric) AS allocated_amt
              FROM mc_tds_challan c
             WHERE
            """ + whereClause + " ORDER BY c.tender_date ASC, c.challan_serial_no ASC, c.id ASC",
            (rs, rowNum) -> {
                UUID id = rs.getObject("id", UUID.class);
                LocalDate tenderDate = rs.getObject("tender_date", LocalDate.class);
                BigDecimal tdsAmt = rs.getBigDecimal("tds_amount");
                BigDecimal surAmt = rs.getBigDecimal("surcharge_amount");
                BigDecimal cessAmt = rs.getBigDecimal("cess_amount");
                BigDecimal allocated = rs.getBigDecimal("allocated_amt");
                BigDecimal unallocated = tdsAmt.add(surAmt).add(cessAmt).subtract(allocated).max(BigDecimal.ZERO);
                return new StatutoryDtos.TdsChallanDto(
                    id,
                    rs.getString("quarter"),
                    rs.getString("assessment_year"),
                    rs.getString("section_code"),
                    rs.getString("bsr_code"),
                    rs.getString("challan_serial_no"),
                    tenderDate,
                    tenderDate,
                    formatScaled(tdsAmt, scale),
                    formatScaled(surAmt, scale),
                    formatScaled(cessAmt, scale),
                    formatScaled(rs.getBigDecimal("interest_amount"), scale),
                    formatScaled(rs.getBigDecimal("fee_234e_amount"), scale),
                    formatScaled(rs.getBigDecimal("other_penalty_amount"), scale),
                    formatScaled(rs.getBigDecimal("total_challan_amount"), scale),
                    rs.getString("minor_head_code"),
                    rs.getInt("linked_cnt"),
                    formatScaled(allocated, scale),
                    formatScaled(unallocated, scale)
                );
            },
            params
        );
    }

    private CompanyFvuHeader loadCompanyFvuHeader(UUID companyId) {
        return businessJdbcTemplate.queryForObject(
            """
            SELECT code, legal_name, state_code, COALESCE(pincode, '600001') AS pincode, pan_siv, tan
              FROM mc_company
             WHERE id = ?
            """,
            (rs, rowNum) -> {
                byte[] panSiv = rs.getBytes("pan_siv");
                String pan = "PANNOTAVBL";
                if (panSiv != null && panSiv.length > 0) {
                    try {
                        pan = tinkCryptoService.decryptDeterministicSiv(
                            companyId, "mc_company", "pan_siv", panSiv);
                    } catch (RuntimeException ignored) {
                        pan = "PANNOTAVBL";
                    }
                }
                if ("PANNOTAVBL".equals(pan)) {
                    List<String> regGstins = businessJdbcTemplate.query(
                        """
                        SELECT gstin FROM mc_gst_registration
                         WHERE company_id = ? AND active = true
                         ORDER BY is_default DESC, created_at ASC LIMIT 1
                        """,
                        (r2, n2) -> r2.getString("gstin"),
                        companyId
                    );
                    if (!regGstins.isEmpty() && regGstins.getFirst() != null
                        && regGstins.getFirst().length() == 15) {
                        pan = regGstins.getFirst().substring(2, 12);
                    }
                }
                // Read real persisted mc_company.tan — NEVER fabricate a fake TAN!
                String realTan = rs.getString("tan");
                return new CompanyFvuHeader(
                    realTan,
                    pan,
                    rs.getString("legal_name"),
                    rs.getString("state_code"),
                    rs.getString("pincode")
                );
            },
            companyId
        );
    }

    private static String normalizeFormType(String raw) {
        if (raw == null || raw.isBlank()) {
            return "26Q";
        }
        String up = raw.trim().toUpperCase(Locale.ROOT);
        if (!VALID_FORM_TYPES.contains(up)) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-TDS-FORM-TYPE-INVALID",
                "Unsupported TDS/TCS Form Type",
                "formType must be 26Q or 27EQ."
            );
        }
        return up;
    }

    private static int parseExplorerCursorOffset(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return 0;
        }
        String c = cursor.trim();
        if (c.startsWith("offset:")) {
            try {
                return Math.max(0, Integer.parseInt(c.substring("offset:".length())));
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        try {
            return Math.max(0, Integer.parseInt(c));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private String decryptPanOrFallback(UUID companyId, byte[] panSiv) {
        if (panSiv == null || panSiv.length == 0) {
            return null;
        }
        try {
            return tinkCryptoService.decryptDeterministicSiv(companyId, "mc_ledger", "pan_siv", panSiv);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private boolean isCompanyPan(String pan) {
        return pan != null && pan.length() == 10 && Character.toUpperCase(pan.charAt(3)) == 'C';
    }

    private String sanitizeCaret(String input) {
        if (input == null) {
            return "";
        }
        return input.replace('^', ' ').replace('\r', ' ').replace('\n', ' ').trim();
    }

    /**
     * Normalizes & validates {@code GET /edit-log/explorer} {@code operation} filter values against
     * {@code V012} {@code chk_mc_edit_log_operation} ({@code CREATE}, {@code ALTER}, {@code CANCEL},
     * {@code DELETE}, {@code APPROVE}, {@code REJECT}, {@code MIGRATE_IN}), gracefully normalizing
     * legacy alias {@code UPDATE} to {@code ALTER}.
     */
    public static String normalizeEditLogOperationFilter(String rawOperation) {
        if (rawOperation == null || rawOperation.isBlank() || "ALL".equalsIgnoreCase(rawOperation.trim())) {
            return null;
        }
        String candidate = rawOperation.trim().toUpperCase(Locale.ROOT);
        if ("UPDATE".equals(candidate)) {
            candidate = "ALTER";
        }
        if (!VALID_EDIT_LOG_OPERATIONS.contains(candidate)) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-EDITLOG-OP-INVALID",
                "Invalid Edit Log Operation Filter",
                "operation must be one of " + VALID_EDIT_LOG_OPERATIONS + " or ALL."
            );
        }
        return candidate;
    }

    static String normalizeEditLogEntityType(String raw) {
        String candidate = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        return switch (candidate) {
            case "VOUCHER", "VOUCHERS", "JOURNAL" -> "VOUCHER";
            case "LEDGER", "LEDGERS" -> "LEDGER";
            case "ACCOUNT_GROUP", "ACCOUNT_GROUPS", "GROUP" -> "ACCOUNT_GROUP";
            case "STOCK_ITEM", "STOCK_ITEMS" -> "STOCK_ITEM";
            case "STOCK_GROUP", "STOCK_GROUPS" -> "STOCK_GROUP";
            case "STOCK_CATEGORY", "STOCK_CATEGORIES" -> "STOCK_CATEGORY";
            case "GODOWN", "GODOWNS" -> "GODOWN";
            case "UOM", "UOMS" -> "UOM";
            case "VOUCHER_TYPE", "VOUCHER_TYPES" -> "VOUCHER_TYPE";
            case "COST_CENTRE", "COST_CENTRES" -> "COST_CENTRE";
            case "COST_CATEGORY", "COST_CATEGORIES" -> "COST_CATEGORY";
            case "CURRENCY", "CURRENCIES" -> "CURRENCY";
            case "PRICE_LIST", "PRICE_LISTS" -> "PRICE_LIST";
            case "BOM", "BOMS" -> "BOM";
            case "TDS_NATURE", "TDS_NATURES" -> "TDS_NATURE";
            case "GST_REGISTRATION", "GST_REGISTRATIONS" -> "GST_REGISTRATION";
            case "COMPANY", "COMPANIES" -> "COMPANY";
            case "EMPLOYEE", "EMPLOYEES" -> "EMPLOYEE";
            default -> throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-AUDIT-ENTITY-TYPE-INVALID",
                "Invalid Edit Log Entity Type",
                "Unsupported MCA Edit Log entity type '" + raw + "'."
            );
        };
    }

    private Object parseJsonObjectOrRaw(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, Object.class);
        } catch (JacksonException ex) {
            return json;
        }
    }

    private List<StatutoryDtos.EditLogChangedFieldDto> parseChangedFields(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            if (!root.isArray()) {
                return List.of();
            }
            List<StatutoryDtos.EditLogChangedFieldDto> list = new ArrayList<>();
            for (JsonNode item : root) {
                if (item.isObject()) {
                    String path = textOrNull(item, "fieldPath");
                    if (path == null) {
                        path = textOrNull(item, "field");
                    }
                    Object beforeVal = extractJsonValue(
                        item.has("beforeValue") ? item.get("beforeValue") : item.get("oldValue")
                    );
                    Object afterVal = extractJsonValue(
                        item.has("afterValue") ? item.get("afterValue") : item.get("newValue")
                    );
                    if (path != null) {
                        list.add(new StatutoryDtos.EditLogChangedFieldDto(path, beforeVal, afterVal));
                    }
                }
            }
            return List.copyOf(list);
        } catch (JacksonException ex) {
            return List.of();
        }
    }

    private String textOrNull(JsonNode node, String prop) {
        JsonNode child = node.get(prop);
        return child == null || child.isNull() ? null : child.asString();
    }

    private Object extractJsonValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isString()) {
            String raw = node.asString();
            if (raw.length() >= 2 && raw.startsWith("\"") && raw.endsWith("\"")) {
                try {
                    return objectMapper.readValue(raw, String.class);
                } catch (JacksonException ignored) {
                    return raw;
                }
            }
            return raw;
        }
        try {
            return objectMapper.treeToValue(node, Object.class);
        } catch (JacksonException ex) {
            return node.toString();
        }
    }
}
