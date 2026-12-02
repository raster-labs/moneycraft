package com.raster.moneycraft.accounting.service;

import com.raster.moneycraft.accounting.dto.VoucherTypeDtos;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.EditLogSnapshotService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * TallyPrime 7.2 24 predefined + custom Voucher Type & Number Series master service.
 */
@Service
public class VoucherTypeService {

    private static final UUID ZERO_UUID = UUID.fromString("00000000-0000-0000-0000-000000000000");

    private static final Set<String> VALID_CATEGORIES = Set.of(
        "CONTRA", "PAYMENT", "RECEIPT", "JOURNAL", "SALES", "PURCHASE",
        "CREDIT_NOTE", "DEBIT_NOTE", "MEMORANDUM", "REVERSING_JOURNAL",
        "SALES_ORDER", "PURCHASE_ORDER", "JOB_WORK_OUT_ORDER", "JOB_WORK_IN_ORDER",
        "DELIVERY_NOTE", "RECEIPT_NOTE", "REJECTIONS_IN", "REJECTIONS_OUT",
        "STOCK_JOURNAL", "PHYSICAL_STOCK", "MATERIAL_IN", "MATERIAL_OUT",
        "ATTENDANCE", "PAYROLL"
    );

    private static final Set<String> VALID_ENTRY_MODES = Set.of(
        "SINGLE_ENTRY",
        "DOUBLE_ENTRY",
        "ITEM_INVOICE",
        "ACCOUNTING_INVOICE",
        "AS_VOUCHER",
        "STOCK_JOURNAL",
        "MANUFACTURING_JOURNAL"
    );

    private static final Set<String> VALID_NUMBERING_METHODS = Set.of(
        "AUTOMATIC_RETAIN_NUMBERS",
        "AUTOMATIC_RENUMBER",
        "AUTOMATIC_MANUAL_OVERRIDE",
        "MULTI_USER_AUTO",
        "MANUAL",
        "NONE"
    );

    private static final Set<String> VALID_RESTART_PERIODICITIES = Set.of(
        "DAILY", "WEEKLY", "MONTHLY", "YEARLY", "NEVER"
    );

    private static final Set<String> VALID_APPROVAL_POLICIES = Set.of(
        "SINGLE_STEP", "FOUR_EYES"
    );

    private final AuthorityGuard authorityGuard;
    private final RbacAuthorizationService rbacGuard;
    private final CompanyMasterSequenceHelper sequenceHelper;
    private final EditLogSnapshotService editLogSnapshotService;
    private final AuditChainService auditChainService;
    private final JdbcTemplate businessJdbcTemplate;
    private final TransactionTemplate businessTxTemplate;

    public VoucherTypeService(
        AuthorityGuard authorityGuard,
        RbacAuthorizationService rbacGuard,
        CompanyMasterSequenceHelper sequenceHelper,
        EditLogSnapshotService editLogSnapshotService,
        AuditChainService auditChainService,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this.authorityGuard = authorityGuard;
        this.rbacGuard = rbacGuard;
        this.sequenceHelper = sequenceHelper;
        this.editLogSnapshotService = editLogSnapshotService;
        this.auditChainService = auditChainService;
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.businessTxTemplate = new TransactionTemplate(businessTransactionManager);
    }

    public List<VoucherTypeDtos.VoucherTypeResponse> listVoucherTypes(
        MoneyCraftPrincipal principal,
        UUID companyId
    ) {
        return listVoucherTypes(principal, companyId, false);
    }

    public List<VoucherTypeDtos.VoucherTypeResponse> listVoucherTypes(
        MoneyCraftPrincipal principal,
        UUID companyId,
        boolean includeInactive
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        String where = includeInactive ? "vt.company_id = ?" : "vt.company_id = ? AND vt.active = true";
        return businessJdbcTemplate.query(
            voucherTypeSelectSql(where) + " ORDER BY vt.master_seq_id ASC, lower(vt.name) ASC",
            this::mapVoucherTypeRow,
            companyId
        );
    }

    public VoucherTypeDtos.VoucherTypeResponse getVoucherType(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID voucherTypeId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return requireVoucherTypeById(companyId, voucherTypeId);
    }

    public VoucherTypeDtos.VoucherTypeResponse createVoucherType(
        MoneyCraftPrincipal actor,
        UUID companyId,
        VoucherTypeDtos.CreateOrUpdateVoucherTypeRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);

        return businessTxTemplate.execute(tx -> {
            CompanyMasterSequenceHelper.AllocatedMasterSeq seq =
                sequenceHelper.allocateForCreate(companyId, false);

            VoucherTypeDtos.VoucherTypeResponse parent = resolveParentVoucherType(companyId, request);
            NormalizedVoucherTypeSpec spec = validateAndNormalize(
                request,
                parent,
                seq.defaultApprovalPolicy()
            );
            assertUniqueVoucherTypeName(companyId, spec.name(), null);

            UUID voucherTypeId = UUID.randomUUID();
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_voucher_type (
                    id, company_id, name, abbreviation, base_category, parent_voucher_type_id,
                    posts_accounting_entries, moves_inventory, default_entry_mode,
                    numbering_method, prevent_duplicate_numbers, use_effective_dates,
                    allow_zero_valued_transactions, make_optional_by_default,
                    allow_narration_per_ledger, print_after_save, is_manufacturing_journal,
                    approval_policy, shortcut_key,
                    is_system_voucher_type, active, master_seq_id, alter_id, version_no
                ) VALUES (
                    ?, ?, ?, ?, ?, ?,
                    ?, ?, ?,
                    ?, ?, ?,
                    ?, ?,
                    ?, ?, ?,
                    ?, ?,
                    false, ?, ?, ?, 1
                )
                """,
                voucherTypeId,
                companyId,
                spec.name(),
                spec.abbreviation(),
                spec.category(),
                parent == null ? null : parent.id(),
                spec.postsAccountingEntries(),
                spec.movesInventory(),
                spec.defaultEntryMode(),
                spec.numberingMethod(),
                spec.preventDuplicates(),
                spec.useEffectiveDates(),
                spec.allowZeroValued(),
                spec.isOptionalByDefault(),
                spec.allowNarrationPerLedger(),
                spec.printAfterSave(),
                spec.isManufacturingJournal(),
                spec.approvalPolicy(),
                spec.shortcutKey(),
                spec.active(),
                seq.masterSeqId(),
                seq.alterId()
            );

            VoucherTypeDtos.VoucherTypeResponse created = requireVoucherTypeById(companyId, voucherTypeId);
            editLogSnapshotService.recordVersion(
                companyId,
                "VOUCHER_TYPE",
                voucherTypeId,
                created.masterSeqId(),
                created.alterId(),
                created.versionNo(),
                "CREATE",
                actor.principalId(),
                actor.username(),
                null,
                null,
                null,
                created
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "VOUCHER_TYPE_CREATE",
                "VOUCHER_TYPE",
                voucherTypeId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "name", created.name(),
                    "category", created.category(),
                    "versionNo", created.versionNo()
                )
            );
            return created;
        });
    }

    public VoucherTypeDtos.VoucherTypeResponse updateVoucherType(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID voucherTypeId,
        String ifMatchHeader,
        VoucherTypeDtos.CreateOrUpdateVoucherTypeRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        long expectedVersion = CompanyMasterSequenceHelper.requireIfMatchVersion(
            ifMatchHeader,
            request == null ? null : request.versionNo()
        );

        return businessTxTemplate.execute(tx -> {
            CompanyMasterSequenceHelper.AllocatedMasterSeq seq =
                sequenceHelper.allocateForAlterOrDelete(companyId, false);

            VoucherTypeDtos.VoucherTypeResponse before = lockVoucherTypeById(companyId, voucherTypeId);
            CompanyMasterSequenceHelper.assertExpectedVersion(
                expectedVersion,
                before.versionNo(),
                "voucher type"
            );

            VoucherTypeDtos.VoucherTypeResponse parent = resolveParentVoucherType(companyId, request);
            NormalizedVoucherTypeSpec spec = validateAndNormalize(
                request,
                parent != null ? parent : before,
                seq.defaultApprovalPolicy()
            );

            if (before.isSystemType() && !before.name().equalsIgnoreCase(spec.name())) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-ACC-SYSTEM-VCHTYPE-PROTECTED",
                    "Predefined Voucher Type Protected",
                    "Predefined voucher type '" + before.name() + "' cannot be renamed."
                );
            }
            assertUniqueVoucherTypeName(companyId, spec.name(), voucherTypeId);

            UUID parentId = before.isSystemType()
                ? null
                : (parent != null ? parent.id() : before.parentVoucherTypeId());
            long nextVersion = before.versionNo() + 1L;

            businessJdbcTemplate.update(
                """
                UPDATE mc_voucher_type
                   SET name = ?,
                       abbreviation = ?,
                       base_category = ?,
                       parent_voucher_type_id = ?,
                       posts_accounting_entries = ?,
                       moves_inventory = ?,
                       default_entry_mode = ?,
                       numbering_method = ?,
                       prevent_duplicate_numbers = ?,
                       use_effective_dates = ?,
                       allow_zero_valued_transactions = ?,
                       make_optional_by_default = ?,
                       allow_narration_per_ledger = ?,
                       print_after_save = ?,
                       is_manufacturing_journal = ?,
                       approval_policy = ?,
                       shortcut_key = ?,
                       active = ?,
                       alter_id = ?,
                       version_no = ?,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                spec.name(),
                spec.abbreviation(),
                before.isSystemType() ? before.category() : spec.category(),
                parentId,
                spec.postsAccountingEntries(),
                spec.movesInventory(),
                spec.defaultEntryMode(),
                spec.numberingMethod(),
                spec.preventDuplicates(),
                spec.useEffectiveDates(),
                spec.allowZeroValued(),
                spec.isOptionalByDefault(),
                spec.allowNarrationPerLedger(),
                spec.printAfterSave(),
                spec.isManufacturingJournal(),
                spec.approvalPolicy(),
                spec.shortcutKey(),
                before.isSystemType() || spec.active(),
                seq.alterId(),
                nextVersion,
                companyId,
                voucherTypeId
            );

            VoucherTypeDtos.VoucherTypeResponse after = requireVoucherTypeById(companyId, voucherTypeId);
            editLogSnapshotService.recordVersion(
                companyId,
                "VOUCHER_TYPE",
                voucherTypeId,
                after.masterSeqId(),
                after.alterId(),
                after.versionNo(),
                "ALTER",
                actor.principalId(),
                actor.username(),
                null,
                null,
                before,
                after
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "VOUCHER_TYPE_ALTER",
                "VOUCHER_TYPE",
                voucherTypeId.toString(),
                "SUCCESS",
                null,
                Map.of("name", after.name(), "versionNo", after.versionNo())
            );
            return after;
        });
    }

    public void deleteVoucherType(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID voucherTypeId
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);

        businessTxTemplate.executeWithoutResult(tx -> {
            CompanyMasterSequenceHelper.AllocatedMasterSeq seq =
                sequenceHelper.allocateForAlterOrDelete(companyId, false);

            VoucherTypeDtos.VoucherTypeResponse before = lockVoucherTypeById(companyId, voucherTypeId);
            if (before.isSystemType()) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-ACC-SYSTEM-VCHTYPE-PROTECTED",
                    "Predefined System Voucher Type Protected",
                    "Predefined system voucher type '" + before.name() + "' cannot be deleted."
                );
            }

            Long refCount = businessJdbcTemplate.queryForObject(
                """
                SELECT (
                    (SELECT COUNT(*) FROM mc_journal WHERE company_id = ? AND voucher_type_id = ?)
                    + (SELECT COUNT(*) FROM mc_voucher_type WHERE company_id = ? AND parent_voucher_type_id = ?)
                    + (SELECT COUNT(*) FROM mc_voucher_class WHERE company_id = ? AND voucher_type_id = ?)
                    + (SELECT COUNT(*) FROM mc_unused_voucher_number WHERE company_id = ? AND voucher_type_id = ?)
                )
                """,
                Long.class,
                companyId, voucherTypeId,
                companyId, voucherTypeId,
                companyId, voucherTypeId,
                companyId, voucherTypeId
            );
            if (refCount != null && refCount > 0L) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-ACC-VOUCHER-TYPE-IN-USE",
                    "Voucher Type Referenced by Vouchers or Sub-Types",
                    "Voucher type '" + before.name()
                        + "' cannot be deleted because vouchers, sub-types, or classes reference it."
                );
            }

            businessJdbcTemplate.update(
                "DELETE FROM mc_number_series WHERE company_id = ? AND voucher_type_id = ?",
                companyId,
                voucherTypeId
            );
            businessJdbcTemplate.update(
                "DELETE FROM mc_voucher_type WHERE company_id = ? AND id = ?",
                companyId,
                voucherTypeId
            );

            long deleteVersion = before.versionNo() + 1L;
            editLogSnapshotService.recordVersion(
                companyId,
                "VOUCHER_TYPE",
                voucherTypeId,
                before.masterSeqId(),
                seq.alterId(),
                deleteVersion,
                "DELETE",
                actor.principalId(),
                actor.username(),
                before.name(),
                null,
                before,
                before
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "VOUCHER_TYPE_DELETE",
                "VOUCHER_TYPE",
                voucherTypeId.toString(),
                "SUCCESS",
                null,
                Map.of("name", before.name(), "deletedVersionNo", deleteVersion)
            );
        });
    }

    public List<VoucherTypeDtos.NumberSeriesResponse> listNumberSeries(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID voucherTypeId,
        UUID fiscalYearId,
        UUID gstRegistrationId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        requireVoucherTypeById(companyId, voucherTypeId);

        StringBuilder sql = new StringBuilder(
            """
            SELECT id, company_id, voucher_type_id, fiscal_year_id, gst_registration_id,
                   series_name, prefix, suffix, starting_number, next_number,
                   min_width, prefill_with_zero, restart_periodicity, version_no
              FROM mc_number_series
             WHERE company_id = ? AND voucher_type_id = ?
            """
        );
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(voucherTypeId);

        if (fiscalYearId != null) {
            sql.append(" AND fiscal_year_id = ?");
            params.add(fiscalYearId);
        }
        if (gstRegistrationId != null) {
            sql.append(" AND gst_registration_id = ?");
            params.add(gstRegistrationId);
        }
        sql.append(
            " ORDER BY (lower(series_name) = 'default') DESC, fiscal_year_id NULLS FIRST,"
                + " gst_registration_id NULLS FIRST, lower(series_name) ASC"
        );

        return businessJdbcTemplate.query(
            sql.toString(),
            this::mapNumberSeriesRow,
            params.toArray()
        );
    }

    public VoucherTypeDtos.NumberSeriesResponse upsertNumberSeries(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID voucherTypeId,
        String ifMatchHeader,
        VoucherTypeDtos.UpsertNumberSeriesRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        NormalizedNumberSeriesSpec spec = validateAndNormalizeNumberSeries(request);

        return businessTxTemplate.execute(tx -> {
            sequenceHelper.allocateForAlterOrDelete(companyId, false);
            requireVoucherTypeById(companyId, voucherTypeId);
            validateNumberSeriesReferences(companyId, spec.fiscalYearId(), spec.gstRegistrationId());

            List<VoucherTypeDtos.NumberSeriesResponse> existingRows = businessJdbcTemplate.query(
                """
                SELECT id, company_id, voucher_type_id, fiscal_year_id, gst_registration_id,
                       series_name, prefix, suffix, starting_number, next_number,
                       min_width, prefill_with_zero, restart_periodicity, version_no
                  FROM mc_number_series
                 WHERE company_id = ?
                   AND voucher_type_id = ?
                   AND COALESCE(fiscal_year_id, ?::uuid) = COALESCE(?::uuid, ?::uuid)
                   AND COALESCE(gst_registration_id, ?::uuid) = COALESCE(?::uuid, ?::uuid)
                   AND lower(series_name) = lower(?)
                   FOR UPDATE
                """,
                this::mapNumberSeriesRow,
                companyId,
                voucherTypeId,
                ZERO_UUID,
                spec.fiscalYearId(),
                ZERO_UUID,
                ZERO_UUID,
                spec.gstRegistrationId(),
                ZERO_UUID,
                spec.seriesName()
            );

            UUID seriesId;
            if (existingRows.isEmpty()) {
                seriesId = UUID.randomUUID();
                businessJdbcTemplate.update(
                    """
                    INSERT INTO mc_number_series (
                        id, company_id, voucher_type_id, fiscal_year_id, gst_registration_id,
                        series_name, prefix, suffix, starting_number, next_number,
                        min_width, prefill_with_zero, restart_periodicity, version_no
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1)
                    """,
                    seriesId,
                    companyId,
                    voucherTypeId,
                    spec.fiscalYearId(),
                    spec.gstRegistrationId(),
                    spec.seriesName(),
                    spec.prefix(),
                    spec.suffix(),
                    spec.startingNumber(),
                    spec.startingNumber(),
                    (short) spec.minWidth(),
                    spec.prefillWithZero(),
                    spec.restartPeriodicity()
                );
            } else {
                VoucherTypeDtos.NumberSeriesResponse existing = existingRows.getFirst();
                seriesId = existing.id();
                if ((ifMatchHeader != null && !ifMatchHeader.isBlank()) || request.versionNo() != null) {
                    long expectedVer = CompanyMasterSequenceHelper.requireIfMatchVersion(
                        ifMatchHeader,
                        request.versionNo()
                    );
                    CompanyMasterSequenceHelper.assertExpectedVersion(
                        expectedVer,
                        existing.versionNo(),
                        "number series"
                    );
                }

                Long issuedCount = businessJdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM mc_journal WHERE company_id = ? AND number_series_id = ?",
                    Long.class,
                    companyId,
                    seriesId
                );
                long resolvedNext = (issuedCount == null || issuedCount == 0L)
                    ? spec.startingNumber()
                    : Math.max(existing.nextNumber(), spec.startingNumber());

                businessJdbcTemplate.update(
                    """
                    UPDATE mc_number_series
                       SET series_name = ?,
                           prefix = ?,
                           suffix = ?,
                           starting_number = ?,
                           next_number = ?,
                           min_width = ?,
                           prefill_with_zero = ?,
                           restart_periodicity = ?,
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE company_id = ? AND id = ?
                    """,
                    spec.seriesName(),
                    spec.prefix(),
                    spec.suffix(),
                    spec.startingNumber(),
                    resolvedNext,
                    (short) spec.minWidth(),
                    spec.prefillWithZero(),
                    spec.restartPeriodicity(),
                    companyId,
                    seriesId
                );
            }

            List<VoucherTypeDtos.NumberSeriesResponse> savedRows = businessJdbcTemplate.query(
                """
                SELECT id, company_id, voucher_type_id, fiscal_year_id, gst_registration_id,
                       series_name, prefix, suffix, starting_number, next_number,
                       min_width, prefill_with_zero, restart_periodicity, version_no
                  FROM mc_number_series
                 WHERE company_id = ? AND id = ?
                """,
                this::mapNumberSeriesRow,
                companyId,
                seriesId
            );
            VoucherTypeDtos.NumberSeriesResponse saved = savedRows.getFirst();

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "VOUCHER_NUMBER_SERIES_UPSERT",
                "NUMBER_SERIES",
                seriesId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "voucherTypeId", voucherTypeId.toString(),
                    "seriesName", saved.seriesName(),
                    "prefix", saved.prefix(),
                    "suffix", saved.suffix(),
                    "restartPeriodicity", saved.restartPeriodicity(),
                    "versionNo", saved.versionNo()
                )
            );
            return saved;
        });
    }

    private VoucherTypeDtos.VoucherTypeResponse resolveParentVoucherType(
        UUID companyId,
        VoucherTypeDtos.CreateOrUpdateVoucherTypeRequest req
    ) {
        if (req == null) {
            return null;
        }
        if (req.parentVoucherTypeId() != null) {
            return requireVoucherTypeById(companyId, req.parentVoucherTypeId());
        }
        if (req.parentVoucherType() != null && !req.parentVoucherType().isBlank()) {
            String rawParent = req.parentVoucherType().trim();
            List<VoucherTypeDtos.VoucherTypeResponse> byName = businessJdbcTemplate.query(
                voucherTypeSelectSql("vt.company_id = ? AND lower(vt.name) = lower(?)"),
                this::mapVoucherTypeRow,
                companyId,
                rawParent
            );
            if (byName.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-ACC-VOUCHER-TYPE-PARENT-MISSING",
                    "Parent Voucher Type Not Found",
                    "Parent voucher type '" + rawParent + "' does not exist in company."
                );
            }
            return byName.getFirst();
        }
        return null;
    }

    private void assertUniqueVoucherTypeName(UUID companyId, String name, UUID excludeId) {
        Integer dup = excludeId == null
            ? businessJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM mc_voucher_type WHERE company_id = ? AND lower(name) = lower(?)",
                Integer.class,
                companyId,
                name
            )
            : businessJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM mc_voucher_type WHERE company_id = ? AND lower(name) = lower(?) AND id <> ?",
                Integer.class,
                companyId,
                name,
                excludeId
            );
        if (dup != null && dup > 0) {
            throw new MoneyCraftException(
                HttpStatus.CONFLICT,
                "MC-ACC-VOUCHER-TYPE-DUPLICATE",
                "Duplicate Voucher Type Name",
                "Voucher type '" + name + "' already exists in this company."
            );
        }
    }

    private VoucherTypeDtos.VoucherTypeResponse requireVoucherTypeById(UUID companyId, UUID voucherTypeId) {
        List<VoucherTypeDtos.VoucherTypeResponse> rows = businessJdbcTemplate.query(
            voucherTypeSelectSql("vt.company_id = ? AND vt.id = ?"),
            this::mapVoucherTypeRow,
            companyId,
            voucherTypeId
        );
        if (rows.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-ACC-VOUCHER-TYPE-NOT-FOUND",
                "Voucher Type Not Found",
                "Voucher type " + voucherTypeId + " does not exist."
            );
        }
        return rows.getFirst();
    }

    private VoucherTypeDtos.VoucherTypeResponse lockVoucherTypeById(UUID companyId, UUID voucherTypeId) {
        List<UUID> locked = businessJdbcTemplate.query(
            "SELECT id FROM mc_voucher_type WHERE company_id = ? AND id = ? FOR UPDATE",
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            companyId,
            voucherTypeId
        );
        if (locked.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-ACC-VOUCHER-TYPE-NOT-FOUND",
                "Voucher Type Not Found",
                "Voucher type " + voucherTypeId + " does not exist."
            );
        }
        return requireVoucherTypeById(companyId, voucherTypeId);
    }

    private static String voucherTypeSelectSql(String whereClause) {
        return """
            SELECT vt.id, vt.company_id, vt.name, vt.abbreviation,
                   vt.parent_voucher_type_id, pvt.name AS parent_voucher_type_name,
                   vt.base_category, vt.posts_accounting_entries, vt.moves_inventory,
                   vt.default_entry_mode, vt.numbering_method, vt.approval_policy,
                   vt.prevent_duplicate_numbers, vt.use_effective_dates,
                   vt.allow_zero_valued_transactions, vt.make_optional_by_default,
                   vt.allow_narration_per_ledger, vt.print_after_save,
                   vt.is_manufacturing_journal,
                   vt.shortcut_key, vt.is_system_voucher_type, vt.active,
                   vt.master_seq_id, vt.alter_id, vt.version_no
              FROM mc_voucher_type vt
              LEFT JOIN mc_voucher_type pvt
                ON pvt.company_id = vt.company_id AND pvt.id = vt.parent_voucher_type_id
             WHERE %s
            """.formatted(whereClause);
    }

    private VoucherTypeDtos.VoucherTypeResponse mapVoucherTypeRow(ResultSet rs, int rowNum) throws SQLException {
        return new VoucherTypeDtos.VoucherTypeResponse(
            rs.getObject("id", UUID.class),
            rs.getObject("company_id", UUID.class),
            rs.getString("name"),
            rs.getString("abbreviation"),
            rs.getObject("parent_voucher_type_id", UUID.class),
            rs.getString("parent_voucher_type_name"),
            rs.getString("base_category"),
            rs.getBoolean("posts_accounting_entries"),
            rs.getBoolean("moves_inventory"),
            rs.getString("default_entry_mode"),
            rs.getString("numbering_method"),
            rs.getString("approval_policy"),
            rs.getBoolean("prevent_duplicate_numbers"),
            rs.getBoolean("use_effective_dates"),
            rs.getBoolean("allow_zero_valued_transactions"),
            rs.getBoolean("make_optional_by_default"),
            rs.getBoolean("allow_narration_per_ledger"),
            rs.getBoolean("print_after_save"),
            rs.getBoolean("is_manufacturing_journal"),
            rs.getString("shortcut_key"),
            rs.getBoolean("is_system_voucher_type"),
            rs.getBoolean("active"),
            rs.getLong("master_seq_id"),
            rs.getLong("alter_id"),
            rs.getLong("version_no")
        );
    }

    private VoucherTypeDtos.NumberSeriesResponse mapNumberSeriesRow(ResultSet rs, int rowNum) throws SQLException {
        String prefix = rs.getString("prefix");
        String suffix = rs.getString("suffix");
        long nextNumber = rs.getLong("next_number");
        int minWidth = rs.getShort("min_width");
        boolean prefill = rs.getBoolean("prefill_with_zero");
        String preview = VoucherNumberingService.formatSeriesNumber(prefix, nextNumber, minWidth, prefill, suffix);
        return new VoucherTypeDtos.NumberSeriesResponse(
            rs.getObject("id", UUID.class),
            rs.getObject("company_id", UUID.class),
            rs.getObject("voucher_type_id", UUID.class),
            rs.getObject("fiscal_year_id", UUID.class),
            rs.getObject("gst_registration_id", UUID.class),
            rs.getString("series_name"),
            prefix,
            suffix,
            rs.getLong("starting_number"),
            nextNumber,
            minWidth,
            prefill,
            rs.getString("restart_periodicity"),
            preview,
            rs.getLong("version_no")
        );
    }

    private void validateNumberSeriesReferences(UUID companyId, UUID fiscalYearId, UUID gstRegistrationId) {
        if (fiscalYearId != null) {
            Integer fyCount = businessJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM mc_fiscal_year WHERE company_id = ? AND id = ?",
                Integer.class,
                companyId,
                fiscalYearId
            );
            if (fyCount == null || fyCount == 0) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-ACC-FY-NOT-FOUND",
                    "Fiscal Year Not Found",
                    "Fiscal year " + fiscalYearId + " does not exist in company."
                );
            }
        }
        if (gstRegistrationId != null) {
            Integer gstCount = businessJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM mc_gst_registration WHERE company_id = ? AND id = ?",
                Integer.class,
                companyId,
                gstRegistrationId
            );
            if (gstCount == null || gstCount == 0) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-STAT-GST-REG-NOT-FOUND",
                    "GST Registration Not Found",
                    "GST registration " + gstRegistrationId + " does not exist in company."
                );
            }
        }
    }

    static NormalizedNumberSeriesSpec validateAndNormalizeNumberSeries(
        VoucherTypeDtos.UpsertNumberSeriesRequest req
    ) {
        if (req == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-ACC-NUMBER-SERIES-INVALID",
                "Number Series Payload Required",
                "Request body is required."
            );
        }
        String seriesName = req.seriesName() == null || req.seriesName().isBlank()
            ? "Default"
            : req.seriesName().trim();
        if (seriesName.length() > 80) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-ACC-NUMBER-SERIES-NAME-TOO-LONG",
                "Series Name Too Long",
                "seriesName must not exceed 80 characters."
            );
        }
        String prefix = req.prefix() == null ? "" : req.prefix().trim();
        if (prefix.length() > 16) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-ACC-NUMBER-SERIES-PREFIX-TOO-LONG",
                "Prefix Too Long",
                "prefix must not exceed 16 characters."
            );
        }
        String suffix = req.suffix() == null ? "" : req.suffix().trim();
        if (suffix.length() > 16) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-ACC-NUMBER-SERIES-SUFFIX-TOO-LONG",
                "Suffix Too Long",
                "suffix must not exceed 16 characters."
            );
        }
        long startingNumber = req.startingNumber() == null ? 1L : req.startingNumber();
        if (startingNumber < 1L || startingNumber > 1_000_000_000_000L) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-ACC-NUMBER-SERIES-START-INVALID",
                "Invalid Starting Number",
                "startingNumber must be between 1 and 1000000000000."
            );
        }
        int minWidth = req.minWidth() == null ? 1 : req.minWidth();
        if (minWidth < 1 || minWidth > 16) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-ACC-NUMBER-SERIES-WIDTH-INVALID",
                "Invalid Number Width",
                "minWidth must be between 1 and 16."
            );
        }
        boolean prefill = Boolean.TRUE.equals(req.prefillWithZero());
        String periodicity = req.restartPeriodicity() == null || req.restartPeriodicity().isBlank()
            ? "YEARLY"
            : req.restartPeriodicity().trim().toUpperCase(Locale.ROOT);
        if (!VALID_RESTART_PERIODICITIES.contains(periodicity)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-ACC-NUMBER-SERIES-PERIODICITY-INVALID",
                "Invalid Restart Periodicity",
                "restartPeriodicity must be one of " + VALID_RESTART_PERIODICITIES + "."
            );
        }
        return new NormalizedNumberSeriesSpec(
            req.fiscalYearId(),
            req.gstRegistrationId(),
            seriesName,
            prefix,
            suffix,
            startingNumber,
            minWidth,
            prefill,
            periodicity
        );
    }

    static NormalizedVoucherTypeSpec validateAndNormalize(
        VoucherTypeDtos.CreateOrUpdateVoucherTypeRequest req,
        VoucherTypeDtos.VoucherTypeResponse fallbackTemplate,
        String companyDefaultApprovalPolicy
    ) {
        if (req == null || req.name() == null || req.name().isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-ACC-VOUCHER-TYPE-NAME-REQUIRED",
                "Voucher Type Name Required",
                "Voucher type 'name' must be non-empty."
            );
        }
        String name = req.name().trim();
        String abbrev = req.abbreviation() == null || req.abbreviation().isBlank()
            ? (fallbackTemplate != null
                ? fallbackTemplate.abbreviation()
                : name.substring(0, Math.min(8, name.length())))
            : req.abbreviation().trim();

        String category = req.category() == null || req.category().isBlank()
            ? (fallbackTemplate == null ? null : fallbackTemplate.category())
            : req.category().trim().toUpperCase(Locale.ROOT);
        if (category == null || !VALID_CATEGORIES.contains(category)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-ACC-VOUCHER-TYPE-CATEGORY-INVALID",
                "Invalid Voucher Base Category",
                "category must be one of the 24 canonical MoneyCraft voucher categories."
            );
        }

        String entryMode = req.defaultEntryMode() == null || req.defaultEntryMode().isBlank()
            ? (fallbackTemplate == null ? "AS_VOUCHER" : fallbackTemplate.defaultEntryMode())
            : req.defaultEntryMode().trim().toUpperCase(Locale.ROOT);
        if (!VALID_ENTRY_MODES.contains(entryMode)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-ACC-VOUCHER-TYPE-MODE-INVALID",
                "Invalid Default Entry Mode",
                "defaultEntryMode must be one of " + VALID_ENTRY_MODES + "."
            );
        }

        String numbering = req.numberingMethod() == null || req.numberingMethod().isBlank()
            ? (fallbackTemplate == null ? "AUTOMATIC_RETAIN_NUMBERS" : fallbackTemplate.numberingMethod())
            : req.numberingMethod().trim().toUpperCase(Locale.ROOT);
        if (!VALID_NUMBERING_METHODS.contains(numbering)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-ACC-VOUCHER-TYPE-NUMBERING-INVALID",
                "Invalid Numbering Method",
                "numberingMethod must be one of " + VALID_NUMBERING_METHODS + "."
            );
        }

        String approval = req.approvalPolicy() == null || req.approvalPolicy().isBlank()
            ? (fallbackTemplate == null ? companyDefaultApprovalPolicy : fallbackTemplate.approvalPolicy())
            : req.approvalPolicy().trim().toUpperCase(Locale.ROOT);
        if (!VALID_APPROVAL_POLICIES.contains(approval)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-ACC-VOUCHER-TYPE-APPROVAL-INVALID",
                "Invalid Approval Policy",
                "approvalPolicy must be SINGLE_STEP or FOUR_EYES."
            );
        }

        boolean postsGl = req.postsAccountingEntries() != null
            ? req.postsAccountingEntries()
            : (fallbackTemplate == null || fallbackTemplate.postsAccountingEntries());
        boolean movesInv = req.movesInventory() != null
            ? req.movesInventory()
            : (fallbackTemplate != null && fallbackTemplate.movesInventory());
        boolean preventDup = req.preventDuplicates() != null
            ? req.preventDuplicates()
            : (fallbackTemplate == null || fallbackTemplate.preventDuplicates());
        boolean useEffDates = req.useEffectiveDates() != null
            ? req.useEffectiveDates()
            : (fallbackTemplate != null && fallbackTemplate.useEffectiveDates());
        boolean allowZero = req.allowZeroValued() != null
            ? req.allowZeroValued()
            : (fallbackTemplate != null && fallbackTemplate.allowZeroValued());
        boolean optDefault = req.isOptionalByDefault() != null
            ? req.isOptionalByDefault()
            : (fallbackTemplate != null && fallbackTemplate.isOptionalByDefault());
        boolean narrationPerLedger = req.allowNarrationPerLedger() != null
            ? req.allowNarrationPerLedger()
            : (fallbackTemplate != null && fallbackTemplate.allowNarrationPerLedger());
        boolean printSave = req.printAfterSave() != null
            ? req.printAfterSave()
            : (fallbackTemplate != null && fallbackTemplate.printAfterSave());
        boolean mfgJournal = req.isManufacturingJournal() != null
            ? req.isManufacturingJournal()
            : (fallbackTemplate != null && fallbackTemplate.isManufacturingJournal());

        String shortcut = req.shortcutKey() == null || req.shortcutKey().isBlank()
            ? null
            : req.shortcutKey().trim();

        return new NormalizedVoucherTypeSpec(
            name,
            abbrev,
            category,
            postsGl,
            movesInv,
            entryMode,
            numbering,
            approval,
            preventDup,
            useEffDates,
            allowZero,
            optDefault,
            narrationPerLedger,
            printSave,
            mfgJournal,
            shortcut,
            req.active() == null || req.active()
        );
    }

    record NormalizedNumberSeriesSpec(
        UUID fiscalYearId,
        UUID gstRegistrationId,
        String seriesName,
        String prefix,
        String suffix,
        long startingNumber,
        int minWidth,
        boolean prefillWithZero,
        String restartPeriodicity
    ) {
    }

    record NormalizedVoucherTypeSpec(
        String name,
        String abbreviation,
        String category,
        boolean postsAccountingEntries,
        boolean movesInventory,
        String defaultEntryMode,
        String numberingMethod,
        String approvalPolicy,
        boolean preventDuplicates,
        boolean useEffectiveDates,
        boolean allowZeroValued,
        boolean isOptionalByDefault,
        boolean allowNarrationPerLedger,
        boolean printAfterSave,
        boolean isManufacturingJournal,
        String shortcutKey,
        boolean active
    ) {
    }
}
