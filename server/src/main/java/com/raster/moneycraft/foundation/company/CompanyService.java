package com.raster.moneycraft.foundation.company;

import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.EditLogSnapshotService;
import com.raster.moneycraft.foundation.auth.AuthService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.crypto.TinkCryptoService;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.events.SseBroadcasterService;
import com.raster.moneycraft.foundation.security.CompanyGrantInfo;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.foundation.security.SystemRole;
import com.raster.moneycraft.foundation.tenant.TenantContextHolder;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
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
 * Multi-company ERP master lifecycle, Tink AES256_SIV PAN protection, MCA Edit Log guard,
 * F11/F12 dynamic configuration engine, and optimistic concurrency control.
 */
@Service
public class CompanyService {

    private static final BigDecimal DEFAULT_EWAY_THRESHOLD = new BigDecimal("50000.00");
    private static final java.util.regex.Pattern TAN_PATTERN = java.util.regex.Pattern.compile("^[A-Z]{4}[0-9]{5}[A-Z]$");

    private static final Map<String, String> INDIAN_GST_STATE_NAMES = Map.ofEntries(
        Map.entry("01", "Jammu and Kashmir"),
        Map.entry("02", "Himachal Pradesh"),
        Map.entry("03", "Punjab"),
        Map.entry("04", "Chandigarh"),
        Map.entry("05", "Uttarakhand"),
        Map.entry("06", "Haryana"),
        Map.entry("07", "Delhi"),
        Map.entry("08", "Rajasthan"),
        Map.entry("09", "Uttar Pradesh"),
        Map.entry("10", "Bihar"),
        Map.entry("11", "Sikkim"),
        Map.entry("12", "Arunachal Pradesh"),
        Map.entry("13", "Nagaland"),
        Map.entry("14", "Manipur"),
        Map.entry("15", "Mizoram"),
        Map.entry("16", "Tripura"),
        Map.entry("17", "Meghalaya"),
        Map.entry("18", "Assam"),
        Map.entry("19", "West Bengal"),
        Map.entry("20", "Jharkhand"),
        Map.entry("21", "Odisha"),
        Map.entry("22", "Chhattisgarh"),
        Map.entry("23", "Madhya Pradesh"),
        Map.entry("24", "Gujarat"),
        Map.entry("25", "Daman and Diu"),
        Map.entry("26", "Dadra and Nagar Haveli and Daman and Diu"),
        Map.entry("27", "Maharashtra"),
        Map.entry("28", "Andhra Pradesh (Old)"),
        Map.entry("29", "Karnataka"),
        Map.entry("30", "Goa"),
        Map.entry("31", "Lakshadweep"),
        Map.entry("32", "Kerala"),
        Map.entry("33", "Tamil Nadu"),
        Map.entry("34", "Puducherry"),
        Map.entry("35", "Andaman and Nicobar Islands"),
        Map.entry("36", "Telangana"),
        Map.entry("37", "Andhra Pradesh"),
        Map.entry("38", "Ladakh"),
        Map.entry("96", "Foreign Country"),
        Map.entry("97", "Other Territory"),
        Map.entry("99", "Centre Jurisdiction")
    );

    private final AuthorityGuard authorityGuard;
    private final AuthService moneyCraftAuthService;
    private final RbacAuthorizationService rbacGuard;
    private final FiscalPeriodService fiscalPeriodService;
    private final TinkCryptoService tinkCryptoService;
    private final AuditChainService mcAuditChainService;
    private final EditLogSnapshotService editLogSnapshotService;
    private final SseBroadcasterService sseBroadcaster;
    private final JdbcTemplate businessJdbcTemplate;
    private final TransactionTemplate businessTxTemplate;
    private final ObjectMapper objectMapper;

    public CompanyService(
        AuthorityGuard authorityGuard,
        AuthService moneyCraftAuthService,
        RbacAuthorizationService rbacGuard,
        FiscalPeriodService fiscalPeriodService,
        TinkCryptoService tinkCryptoService,
        AuditChainService mcAuditChainService,
        EditLogSnapshotService editLogSnapshotService,
        SseBroadcasterService sseBroadcaster,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this(
            authorityGuard,
            moneyCraftAuthService,
            rbacGuard,
            fiscalPeriodService,
            tinkCryptoService,
            mcAuditChainService,
            editLogSnapshotService,
            sseBroadcaster,
            businessJdbcTemplate,
            businessTransactionManager,
            new ObjectMapper()
        );
    }

    @Autowired
    public CompanyService(
        AuthorityGuard authorityGuard,
        AuthService moneyCraftAuthService,
        RbacAuthorizationService rbacGuard,
        FiscalPeriodService fiscalPeriodService,
        TinkCryptoService tinkCryptoService,
        AuditChainService mcAuditChainService,
        EditLogSnapshotService editLogSnapshotService,
        SseBroadcasterService sseBroadcaster,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager,
        ObjectMapper objectMapper
    ) {
        this.authorityGuard = authorityGuard;
        this.moneyCraftAuthService = moneyCraftAuthService;
        this.rbacGuard = rbacGuard;
        this.fiscalPeriodService = fiscalPeriodService;
        this.tinkCryptoService = tinkCryptoService;
        this.mcAuditChainService = mcAuditChainService;
        this.editLogSnapshotService = editLogSnapshotService;
        this.sseBroadcaster = sseBroadcaster;
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.businessTxTemplate = new TransactionTemplate(businessTransactionManager);
        this.objectMapper = objectMapper;
    }

    public List<CompanyDtos.CompanySummaryDto> listAccessibleCompanies(MoneyCraftPrincipal principal) {
        if (principal.isServiceKeyAuthenticated() && !principal.serviceKeyCompanyAllowlist().isEmpty()) {
            List<UUID> scopedIds = principal.serviceKeyCompanyAllowlist();
            return TenantContextHolder.callWithSystemBypass("service-key-company-list", () ->
                fetchCompaniesByIdList(scopedIds)
            );
        }

        if (principal.hasSystemRole(SystemRole.INSTALLATION_OWNER)
            || principal.hasSystemRole(SystemRole.SECURITY_AUDITOR)) {
            return TenantContextHolder.callWithSystemBypass("owner-company-list", () ->
                businessJdbcTemplate.query(companySelectSql(null), this::mapCompanyRow)
            );
        }

        List<UUID> grantedIds = principal.companyGrants().stream()
            .map(CompanyGrantInfo::companyId)
            .distinct()
            .toList();
        if (grantedIds.isEmpty()) {
            return List.of();
        }
        return TenantContextHolder.callWithSystemBypass("principal-company-list", () ->
            fetchCompaniesByIdList(grantedIds)
        );
    }

    public CompanyDtos.CompanySummaryDto getCompany(MoneyCraftPrincipal principal, UUID companyId) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        List<CompanyDtos.CompanySummaryDto> rows = businessJdbcTemplate.query(
            companySelectSql("c.id = ?"),
            this::mapCompanyRow,
            companyId
        );
        if (rows.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-COMPANY-NOT-FOUND",
                "Company Not Found",
                "Company " + companyId + " does not exist."
            );
        }
        return rows.getFirst();
    }

    public CompanyDtos.CompanySummaryDto createCompany(
        MoneyCraftPrincipal actor,
        CompanyDtos.CreateOrUpdateCompanyRequest request
    ) {
        authorityGuard.assertWritable();
        NormalizedCompanySpec spec = validateAndNormalize(request, null);

        UUID installationId = moneyCraftAuthService.requireActiveInstallationId();
        UUID companyId = UUID.randomUUID();

        byte[] sivPanBytes = null;
        String maskedPan = null;
        if (spec.panPlain() != null && !spec.panPlain().isBlank()) {
            sivPanBytes = tinkCryptoService.encryptDeterministicSiv(
                companyId,
                "mc_company",
                "pan_siv",
                spec.panPlain()
            );
            maskedPan = maskPanValue(spec.panPlain());
        }
        final byte[] storedPanSiv = sivPanBytes;
        final String storedPanMask = maskedPan;

        CompanyDtos.CompanySummaryDto created = TenantContextHolder.callWithSystemBypass("company-create", () ->
            businessTxTemplate.execute(tx -> {
                Integer codeTaken = businessJdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM mc_company WHERE code = ?",
                    Integer.class,
                    spec.code()
                );
                if (codeTaken != null && codeTaken > 0) {
                    throw new MoneyCraftException(
                        HttpStatus.CONFLICT,
                        "MC-COMPANY-DUPLICATE-CODE",
                        "Duplicate Company Code",
                        "Company code '" + spec.code() + "' is already registered."
                    );
                }

                // PostgreSQL 18 triggers on mc_company seed 28 groups, Cash + Profit & Loss A/c,
                // 24 voucher types, base currency, Primary Cost Category, Main Location, and 6 TDS natures.
                businessJdbcTemplate.update(
                    """
                    INSERT INTO mc_company (
                        id, code, legal_name, mailing_name, address_lines,
                        country_code, state_code, state_name, pincode,
                        telephone, email, website,
                        pan_siv, pan_plain_masked, cin, tan,
                        base_currency_code, base_currency_symbol, currency_scale,
                        books_beginning_from, financial_year_from,
                        maintain_accounts, bill_wise_enabled, cost_centres_enabled, interest_calculation_enabled,
                        maintain_inventory, inventory_integrated, multiple_price_levels_enabled,
                        batches_enabled, expiry_date_for_batches_enabled, job_order_processing_enabled,
                        cost_tracking_enabled, job_costing_enabled, use_discount_column_in_invoices,
                        use_separate_actual_and_billed_qty, gst_enabled, multi_gstin_enabled,
                        einvoice_applicable, eway_bill_applicable, eway_bill_threshold_limit,
                        tds_enabled, tcs_enabled, vat_enabled, excise_enabled, service_tax_enabled,
                        payroll_enabled, payroll_statutory_enabled, multiple_addresses_enabled,
                        mark_modified_vouchers, mca_edit_log_enforced,
                        visibility, created_by
                    ) VALUES (
                        ?, ?, ?, ?, ?,
                        ?, ?, ?, ?,
                        ?, ?, ?,
                        ?, ?, ?, ?,
                        ?, ?, ?,
                        ?, ?,
                        ?, ?, ?, ?,
                        ?, ?, ?,
                        ?, ?, ?,
                        ?, ?, ?,
                        ?, ?, ?,
                        ?, ?, ?,
                        ?, ?, ?, ?, ?,
                        ?, ?, ?,
                        ?, ?,
                        'ACTIVE', ?
                    )
                    """,
                    companyId,
                    spec.code(),
                    spec.legalName(),
                    spec.mailingName(),
                    spec.addressLines(),
                    spec.countryCode(),
                    spec.stateCode(),
                    spec.stateName(),
                    spec.pinCode(),
                    spec.telephone(),
                    spec.email(),
                    spec.website(),
                    storedPanSiv,
                    storedPanMask,
                    spec.cin(),
                    spec.tan(),
                    spec.baseCurrencyCode(),
                    spec.currencySymbol(),
                    (short) spec.currencyScale(),
                    spec.booksBeginningFrom(),
                    spec.financialYearFrom(),
                    spec.maintainAccounts(),
                    spec.billWiseEnabled(),
                    spec.costCentresEnabled(),
                    spec.interestCalculationEnabled(),
                    spec.maintainInventory(),
                    spec.inventoryIntegrated(),
                    spec.multiplePriceLevelsEnabled(),
                    spec.batchesEnabled(),
                    spec.expiryDateForBatchesEnabled(),
                    spec.jobOrderProcessingEnabled(),
                    spec.costTrackingEnabled(),
                    spec.jobCostingEnabled(),
                    spec.useDiscountColumnInInvoices(),
                    spec.useSeparateActualAndBilledQty(),
                    spec.gstEnabled(),
                    spec.multiGstinEnabled(),
                    spec.eInvoiceApplicable(),
                    spec.eWayBillApplicable(),
                    spec.eWayBillThresholdLimit(),
                    spec.tdsEnabled(),
                    spec.tcsEnabled(),
                    spec.vatEnabled(),
                    spec.exciseEnabled(),
                    spec.serviceTaxEnabled(),
                    spec.payrollEnabled(),
                    spec.payrollStatutoryEnabled(),
                    spec.multipleAddressesEnabled(),
                    spec.markModifiedVouchers(),
                    spec.mcaEditLogEnforced(),
                    actor.principalId()
                );

                LocalDate fyEnd = spec.financialYearFrom().plusYears(1).minusDays(1);
                String fyCode = "FY" + spec.financialYearFrom().getYear() + "-"
                    + String.format("%02d", fyEnd.getYear() % 100);
                fiscalPeriodService.seedFiscalYearWithMonthlyPeriodsInCurrentTx(
                    companyId,
                    actor.principalId(),
                    fyCode,
                    "FY " + spec.financialYearFrom().getYear() + "-" + String.format("%02d", fyEnd.getYear() % 100),
                    spec.financialYearFrom(),
                    fyEnd
                );

                if (spec.gstEnabled() && !spec.gstin().isEmpty()) {
                    syncPrimaryGstRegistration(companyId, spec);
                }

                moneyCraftAuthService.grantCompanyCreatorAdminWithinCurrentTx(
                    installationId,
                    companyId,
                    actor
                );

                CompanyDtos.CompanySummaryDto initialSummary = toSummaryDto(
                    companyId,
                    spec,
                    storedPanMask,
                    null,
                    1L
                );

                editLogSnapshotService.recordVersion(
                    companyId,
                    "COMPANY",
                    companyId,
                    1L,
                    1L,
                    1L,
                    "CREATE",
                    actor.principalId(),
                    actor.username(),
                    null,
                    null,
                    null,
                    initialSummary
                );

                mcAuditChainService.appendCompanyEvent(
                    companyId,
                    actor.principalId(),
                    actor.kind(),
                    "COMPANY_CREATE",
                    "COMPANY",
                    companyId.toString(),
                    "SUCCESS",
                    null,
                    Map.of(
                        "code", spec.code(),
                        "legalName", spec.legalName(),
                        "stateCode", spec.stateCode(),
                        "financialYearFrom", spec.financialYearFrom().toString(),
                        "mcaEditLogEnforced", spec.mcaEditLogEnforced()
                    )
                );

                return initialSummary;
            })
        );

        sseBroadcaster.broadcast(
            "COMPANY_CREATED",
            companyId,
            Map.of("companyId", companyId.toString(), "code", created.code())
        );
        return created;
    }

    public CompanyDtos.CompanySummaryDto updateCompany(
        MoneyCraftPrincipal actor,
        UUID companyId,
        String ifMatchHeader,
        CompanyDtos.CreateOrUpdateCompanyRequest request
    ) {
        authorityGuard.assertWritable();
        rbacGuard.requireCompanyRole(actor, companyId, Set.of(CompanyRole.COMPANY_ADMIN));

        if (request == null) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-COMPANY-INVALID",
                "Missing Company Update Payload",
                "Request body is required to alter a company."
            );
        }

        long expectedVersion = parseExpectedVersion(ifMatchHeader, request.versionNo());

        CompanyDtos.CompanySummaryDto altered = businessTxTemplate.execute(tx -> {
            List<LockedCompanyState> lockedRows = businessJdbcTemplate.query(
                """
                SELECT version_no, next_alter_id, mca_edit_log_enforced, pan_plain_masked
                  FROM mc_company
                 WHERE id = ?
                   FOR UPDATE
                """,
                (rs, rowNum) -> new LockedCompanyState(
                    rs.getLong("version_no"),
                    rs.getLong("next_alter_id"),
                    rs.getBoolean("mca_edit_log_enforced"),
                    rs.getString("pan_plain_masked")
                ),
                companyId
            );

            if (lockedRows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-COMPANY-NOT-FOUND",
                    "Company Not Found",
                    "Company " + companyId + " does not exist."
                );
            }

            LockedCompanyState locked = lockedRows.getFirst();
            if (locked.versionNo() != expectedVersion) {
                throw new MoneyCraftException(
                    HttpStatus.PRECONDITION_FAILED,
                    "MC-CONCURRENCY-STALE-VERSION",
                    "Stale Resource Version (ETag Mismatch)",
                    "Expected company version v" + expectedVersion + " but current version is v" + locked.versionNo() + ".",
                    Map.of(),
                    Map.of("currentVersionNo", locked.versionNo()),
                    "\"v" + locked.versionNo() + "\""
                );
            }

            CompanyDtos.CompanySummaryDto beforeDto = getCompany(actor, companyId);
            NormalizedCompanySpec spec = validateAndNormalize(request, beforeDto);

            if (locked.mcaEditLogEnforced() && !spec.mcaEditLogEnforced()) {
                throw new MoneyCraftException(
                    HttpStatus.FORBIDDEN,
                    "MC-EDITLOG-MANDATORY",
                    "MCA Edit Log Cannot Be Disabled",
                    "Once MCA Audit Trail (mcaEditLogEnforced) is enabled, disabling it is prohibited."
                );
            }

            byte[] updatedPanSiv = null;
            String updatedPanMask = locked.panMasked();
            if (spec.panPlain() != null && !spec.panPlain().isBlank()) {
                updatedPanSiv = tinkCryptoService.encryptDeterministicSiv(
                    companyId,
                    "mc_company",
                    "pan_siv",
                    spec.panPlain()
                );
                updatedPanMask = maskPanValue(spec.panPlain());
            }

            long nextVersion = locked.versionNo() + 1L;
            long alterSeq = locked.nextAlterId();

            businessJdbcTemplate.update(
                """
                UPDATE mc_company
                   SET code = ?,
                       legal_name = ?,
                       mailing_name = ?,
                       address_lines = ?,
                       country_code = ?,
                       state_code = ?,
                       state_name = ?,
                       pincode = ?,
                       telephone = ?,
                       email = ?,
                       website = ?,
                       pan_siv = COALESCE(?, pan_siv),
                       pan_plain_masked = COALESCE(?, pan_plain_masked),
                       cin = ?,
                       tan = ?,
                       base_currency_code = ?,
                       base_currency_symbol = ?,
                       currency_scale = ?,
                       books_beginning_from = ?,
                       financial_year_from = ?,
                       maintain_accounts = ?,
                       bill_wise_enabled = ?,
                       cost_centres_enabled = ?,
                       interest_calculation_enabled = ?,
                       maintain_inventory = ?,
                       inventory_integrated = ?,
                       multiple_price_levels_enabled = ?,
                       batches_enabled = ?,
                       expiry_date_for_batches_enabled = ?,
                       job_order_processing_enabled = ?,
                       cost_tracking_enabled = ?,
                       job_costing_enabled = ?,
                       use_discount_column_in_invoices = ?,
                       use_separate_actual_and_billed_qty = ?,
                       gst_enabled = ?,
                       multi_gstin_enabled = ?,
                       einvoice_applicable = ?,
                       eway_bill_applicable = ?,
                       eway_bill_threshold_limit = ?,
                       tds_enabled = ?,
                       tcs_enabled = ?,
                       vat_enabled = ?,
                       excise_enabled = ?,
                       service_tax_enabled = ?,
                       payroll_enabled = ?,
                       payroll_statutory_enabled = ?,
                       multiple_addresses_enabled = ?,
                       mark_modified_vouchers = ?,
                       mca_edit_log_enforced = ?,
                       next_alter_id = next_alter_id + 1,
                       version_no = ?,
                       updated_at = clock_timestamp()
                 WHERE id = ?
                """,
                spec.code(),
                spec.legalName(),
                spec.mailingName(),
                spec.addressLines(),
                spec.countryCode(),
                spec.stateCode(),
                spec.stateName(),
                spec.pinCode(),
                spec.telephone(),
                spec.email(),
                spec.website(),
                updatedPanSiv,
                updatedPanMask,
                spec.cin(),
                spec.tan(),
                spec.baseCurrencyCode(),
                spec.currencySymbol(),
                (short) spec.currencyScale(),
                spec.booksBeginningFrom(),
                spec.financialYearFrom(),
                spec.maintainAccounts(),
                spec.billWiseEnabled(),
                spec.costCentresEnabled(),
                spec.interestCalculationEnabled(),
                spec.maintainInventory(),
                spec.inventoryIntegrated(),
                spec.multiplePriceLevelsEnabled(),
                spec.batchesEnabled(),
                spec.expiryDateForBatchesEnabled(),
                spec.jobOrderProcessingEnabled(),
                spec.costTrackingEnabled(),
                spec.jobCostingEnabled(),
                spec.useDiscountColumnInInvoices(),
                spec.useSeparateActualAndBilledQty(),
                spec.gstEnabled(),
                spec.multiGstinEnabled(),
                spec.eInvoiceApplicable(),
                spec.eWayBillApplicable(),
                spec.eWayBillThresholdLimit(),
                spec.tdsEnabled(),
                spec.tcsEnabled(),
                spec.vatEnabled(),
                spec.exciseEnabled(),
                spec.serviceTaxEnabled(),
                spec.payrollEnabled(),
                spec.payrollStatutoryEnabled(),
                spec.multipleAddressesEnabled(),
                spec.markModifiedVouchers(),
                spec.mcaEditLogEnforced(),
                nextVersion,
                companyId
            );

            if (spec.gstEnabled() && !spec.gstin().isEmpty()) {
                syncPrimaryGstRegistration(companyId, spec);
            }

            CompanyDtos.CompanySummaryDto afterDto = toSummaryDto(
                companyId,
                spec,
                updatedPanMask,
                beforeDto.lastEntryDate(),
                nextVersion
            );

            editLogSnapshotService.recordVersion(
                companyId,
                "COMPANY",
                companyId,
                1L,
                alterSeq,
                nextVersion,
                "ALTER",
                actor.principalId(),
                actor.username(),
                null,
                null,
                beforeDto,
                afterDto
            );

            mcAuditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "COMPANY_ALTER",
                "COMPANY",
                companyId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "code", spec.code(),
                    "legalName", spec.legalName(),
                    "versionNo", nextVersion,
                    "mcaEditLogEnforced", spec.mcaEditLogEnforced()
                )
            );

            return afterDto;
        });

        sseBroadcaster.broadcast(
            "COMPANY_UPDATED",
            companyId,
            Map.of("companyId", companyId.toString(), "versionNo", altered.versionNo())
        );
        return altered;
    }

    public CompanyDtos.CompanyF12ConfigDto getF12Config(MoneyCraftPrincipal principal, UUID companyId) {
        return getF12ConfigVersioned(principal, companyId).config();
    }

    public VersionedF12Config getF12ConfigVersioned(MoneyCraftPrincipal principal, UUID companyId) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        List<F12ConfigRow> rows = businessJdbcTemplate.query(
            "SELECT f12_config::text AS f12_json, version_no FROM mc_company WHERE id = ?",
            (rs, rowNum) -> new F12ConfigRow(rs.getString("f12_json"), rs.getLong("version_no")),
            companyId
        );
        if (rows.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-COMPANY-NOT-FOUND",
                "Company Not Found",
                "Company " + companyId + " does not exist."
            );
        }
        F12ConfigRow row = rows.getFirst();
        return new VersionedF12Config(parseF12ConfigJson(row.f12Json()), row.versionNo());
    }

    public CompanyDtos.CompanyF12ConfigDto updateF12Config(
        MoneyCraftPrincipal actor,
        UUID companyId,
        CompanyDtos.CompanyF12ConfigDto request
    ) {
        return updateF12ConfigVersioned(actor, companyId, null, request).config();
    }

    public VersionedF12Config updateF12ConfigVersioned(
        MoneyCraftPrincipal actor,
        UUID companyId,
        String ifMatchHeader,
        CompanyDtos.CompanyF12ConfigDto request
    ) {
        authorityGuard.assertWritable();
        rbacGuard.requireCompanyRole(actor, companyId, Set.of(CompanyRole.COMPANY_ADMIN));

        Long expectedVersion = (ifMatchHeader != null && !ifMatchHeader.isBlank())
            ? parseExpectedVersion(ifMatchHeader, null)
            : null;

        CompanyDtos.CompanyF12ConfigDto normalized = normalizeF12Config(request);
        String jsonPayload;
        try {
            jsonPayload = objectMapper.writeValueAsString(normalized);
        } catch (JacksonException ex) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-COMPANY-F12-INVALID",
                "Invalid F12 Configuration Payload",
                "Unable to serialize F12 configuration payload."
            );
        }

        VersionedF12Config saved = businessTxTemplate.execute(tx -> {
            List<Long> lockedVersions = businessJdbcTemplate.query(
                "SELECT version_no FROM mc_company WHERE id = ? FOR UPDATE",
                (rs, rowNum) -> rs.getLong("version_no"),
                companyId
            );
            if (lockedVersions.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-COMPANY-NOT-FOUND",
                    "Company Not Found",
                    "Company " + companyId + " does not exist."
                );
            }

            long currentVersion = lockedVersions.getFirst();
            if (expectedVersion != null && currentVersion != expectedVersion) {
                throw new MoneyCraftException(
                    HttpStatus.PRECONDITION_FAILED,
                    "MC-CONCURRENCY-STALE-VERSION",
                    "Stale F12 Configuration Version (ETag Mismatch)",
                    "Expected company version v" + expectedVersion + " but current version is v" + currentVersion + ".",
                    Map.of(),
                    Map.of("currentVersionNo", currentVersion),
                    "\"v" + currentVersion + "\""
                );
            }

            long nextVersion = currentVersion + 1L;

            businessJdbcTemplate.update(
                """
                UPDATE mc_company
                   SET f12_config = ?::jsonb,
                       version_no = ?,
                       updated_at = clock_timestamp()
                 WHERE id = ?
                """,
                jsonPayload,
                nextVersion,
                companyId
            );

            mcAuditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "COMPANY_F12_CONFIG_UPDATE",
                "COMPANY",
                companyId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "versionNo", nextVersion,
                    "reportFormat", normalized.reportFormat(),
                    "scaleFactor", normalized.scaleFactor(),
                    "sortingMethod", normalized.sortingMethod(),
                    "useCrDrInsteadOfToBy", normalized.useCrDrInsteadOfToBy()
                )
            );
            return new VersionedF12Config(normalized, nextVersion);
        });

        sseBroadcaster.broadcast(
            "COMPANY_F12_UPDATED",
            companyId,
            Map.of(
                "companyId", companyId.toString(),
                "versionNo", saved.versionNo(),
                "reportFormat", saved.config().reportFormat()
            )
        );
        return saved;
    }

    public String decryptCompanyPan(MoneyCraftPrincipal actor, UUID companyId) {
        rbacGuard.requireCompanyRole(actor, companyId, Set.of(CompanyRole.COMPANY_ADMIN));
        List<byte[]> rows = businessJdbcTemplate.query(
            "SELECT pan_siv FROM mc_company WHERE id = ?",
            (rs, rowNum) -> rs.getBytes("pan_siv"),
            companyId
        );
        if (rows.isEmpty() || rows.getFirst() == null) {
            return null;
        }
        return tinkCryptoService.decryptDeterministicSiv(
            companyId,
            "mc_company",
            "pan_siv",
            rows.getFirst()
        );
    }

    public static long parseExpectedVersion(String ifMatchHeader, Long bodyVersionNo) {
        if (ifMatchHeader != null && !ifMatchHeader.isBlank()) {
            String raw = ifMatchHeader.trim();
            if (raw.startsWith("W/")) {
                raw = raw.substring(2).trim();
            }
            if (raw.startsWith("\"") && raw.endsWith("\"") && raw.length() >= 2) {
                raw = raw.substring(1, raw.length() - 1).trim();
            }
            if (raw.startsWith("v") || raw.startsWith("V")) {
                raw = raw.substring(1).trim();
            }
            try {
                long parsed = Long.parseLong(raw);
                if (parsed >= 1L) {
                    return parsed;
                }
            } catch (NumberFormatException ignored) {
                // Handled below
            }
            throw new MoneyCraftException(
                HttpStatus.PRECONDITION_FAILED,
                "MC-CONCURRENCY-STALE-VERSION",
                "Invalid If-Match ETag",
                "Supplied If-Match header '" + ifMatchHeader + "' is not a valid resource version."
            );
        }
        if (bodyVersionNo != null && bodyVersionNo >= 1L) {
            return bodyVersionNo;
        }
        throw new MoneyCraftException(
            HttpStatus.PRECONDITION_REQUIRED,
            "MC-IF-MATCH-REQUIRED",
            "If-Match Header Required",
            "Mutating PUT requests must specify If-Match matching the current ETag (for example \"v1\")."
        );
    }

    private void syncPrimaryGstRegistration(UUID companyId, NormalizedCompanySpec spec) {
        String dbPeriodicity = "QUARTERLY".equalsIgnoreCase(spec.gstr1Periodicity())
            || "QUARTERLY_QRMP".equalsIgnoreCase(spec.gstr1Periodicity())
            ? "QUARTERLY_QRMP"
            : "MONTHLY";

        List<UUID> currentDefault = businessJdbcTemplate.query(
            "SELECT id FROM mc_gst_registration WHERE company_id = ? AND is_default = true",
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            companyId
        );

        if (currentDefault.isEmpty()) {
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_gst_registration (
                    id, company_id, registration_name, state_code, state_name,
                    registration_type, gstin, effective_from, periodicity,
                    is_default, active
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, true, true)
                """,
                UUID.randomUUID(),
                companyId,
                spec.stateName() + " Primary GST",
                spec.stateCode(),
                spec.stateName(),
                spec.gstRegistrationType(),
                spec.gstin(),
                spec.gstEffectiveFrom(),
                dbPeriodicity
            );
        } else {
            businessJdbcTemplate.update(
                """
                UPDATE mc_gst_registration
                   SET state_code = ?,
                       state_name = ?,
                       registration_type = ?,
                       gstin = ?,
                       effective_from = ?,
                       periodicity = ?,
                       alter_id = alter_id + 1,
                       version_no = version_no + 1,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                spec.stateCode(),
                spec.stateName(),
                spec.gstRegistrationType(),
                spec.gstin(),
                spec.gstEffectiveFrom(),
                dbPeriodicity,
                companyId,
                currentDefault.getFirst()
            );
        }
    }

    private List<CompanyDtos.CompanySummaryDto> fetchCompaniesByIdList(List<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        String inPlaceholders = String.join(",", ids.stream().map(u -> "?").toList());
        return businessJdbcTemplate.query(
            companySelectSql("c.visibility = 'ACTIVE' AND c.id IN (" + inPlaceholders + ")"),
            this::mapCompanyRow,
            ids.toArray()
        );
    }

    private static String companySelectSql(String customWhereClause) {
        String predicate = customWhereClause == null ? "c.visibility = 'ACTIVE'" : customWhereClause;
        return """
            SELECT c.id, c.code, c.legal_name, c.mailing_name, c.address_lines,
                   c.country_code, c.state_code, c.state_name, c.pincode,
                   c.telephone, c.email::text AS email, c.website,
                   c.pan_plain_masked, c.cin, c.tan,
                   c.base_currency_code, c.base_currency_symbol,
                   c.currency_scale, c.financial_year_from, c.books_beginning_from,
                   c.maintain_accounts, c.bill_wise_enabled, c.cost_centres_enabled,
                   c.interest_calculation_enabled, c.maintain_inventory, c.inventory_integrated,
                   c.multiple_price_levels_enabled, c.batches_enabled, c.expiry_date_for_batches_enabled,
                   c.job_order_processing_enabled, c.cost_tracking_enabled, c.job_costing_enabled,
                   c.use_discount_column_in_invoices, c.use_separate_actual_and_billed_qty,
                   c.gst_enabled, c.multi_gstin_enabled,
                   c.einvoice_applicable, c.eway_bill_applicable, c.eway_bill_threshold_limit,
                   c.tds_enabled, c.tcs_enabled, c.vat_enabled, c.excise_enabled, c.service_tax_enabled,
                   c.payroll_enabled, c.payroll_statutory_enabled,
                   c.multiple_addresses_enabled, c.mark_modified_vouchers,
                   c.mca_edit_log_enforced, c.version_no,
                   g.registration_type, g.gstin, g.periodicity, g.effective_from,
                   (SELECT MAX(j.voucher_date)
                      FROM mc_journal j
                     WHERE j.company_id = c.id
                       AND j.status = 'POSTED'
                       AND j.posting_nature = 'NORMAL') AS last_voucher_date
              FROM mc_company c
              LEFT JOIN mc_gst_registration g
                ON g.company_id = c.id AND g.is_default = true AND g.active = true
             WHERE %s
             ORDER BY c.code ASC
            """.formatted(predicate);
    }

    private CompanyDtos.CompanySummaryDto mapCompanyRow(java.sql.ResultSet rs, int rowNum)
        throws java.sql.SQLException {
        String dbPer = rs.getString("periodicity");
        String uiPer = "QUARTERLY_QRMP".equals(dbPer) ? "QUARTERLY" : "MONTHLY";
        LocalDate fyStart = rs.getObject("financial_year_from", LocalDate.class);
        LocalDate gstEff = rs.getObject("effective_from", LocalDate.class);
        int ccyScale = rs.getShort("currency_scale");
        BigDecimal ewayThreshold = rs.getBigDecimal("eway_bill_threshold_limit");
        String stateCode = rs.getString("state_code");
        String persistedStateName = rs.getString("state_name");
        String resolvedStateName = resolvePersistedStateName(stateCode, persistedStateName);
        boolean tcsEnabled = rs.getBoolean("tcs_enabled");
        boolean payrollEnabled = rs.getBoolean("payroll_enabled");

        CompanyDtos.CompanyFeaturesDto features = new CompanyDtos.CompanyFeaturesDto(
            rs.getBoolean("maintain_accounts"),
            rs.getBoolean("bill_wise_enabled"),
            rs.getBoolean("cost_centres_enabled"),
            rs.getBoolean("interest_calculation_enabled"),
            rs.getBoolean("maintain_inventory"),
            rs.getBoolean("inventory_integrated"),
            rs.getBoolean("multiple_price_levels_enabled"),
            rs.getBoolean("batches_enabled"),
            rs.getBoolean("expiry_date_for_batches_enabled"),
            rs.getBoolean("job_order_processing_enabled"),
            rs.getBoolean("cost_tracking_enabled"),
            rs.getBoolean("job_costing_enabled"),
            rs.getBoolean("use_discount_column_in_invoices"),
            rs.getBoolean("use_separate_actual_and_billed_qty"),
            rs.getBoolean("gst_enabled"),
            rs.getBoolean("multi_gstin_enabled"),
            rs.getString("registration_type") == null ? "REGULAR" : rs.getString("registration_type"),
            rs.getString("gstin") == null ? "" : rs.getString("gstin"),
            uiPer,
            gstEff == null ? fyStart : gstEff,
            rs.getBoolean("einvoice_applicable"),
            rs.getBoolean("eway_bill_applicable"),
            formatThresholdLimit(ewayThreshold, ccyScale),
            rs.getBoolean("tds_enabled"),
            tcsEnabled,
            rs.getBoolean("vat_enabled"),
            rs.getBoolean("excise_enabled"),
            rs.getBoolean("service_tax_enabled"),
            payrollEnabled,
            rs.getBoolean("payroll_statutory_enabled"),
            rs.getBoolean("multiple_addresses_enabled"),
            rs.getBoolean("mark_modified_vouchers"),
            rs.getBoolean("mca_edit_log_enforced")
        );

        return new CompanyDtos.CompanySummaryDto(
            rs.getObject("id", UUID.class),
            rs.getString("code"),
            rs.getString("legal_name"),
            rs.getString("mailing_name"),
            rs.getString("address_lines") == null ? "" : rs.getString("address_lines"),
            rs.getString("country_code"),
            stateCode,
            resolvedStateName,
            rs.getString("pincode") == null ? "" : rs.getString("pincode"),
            rs.getString("telephone"),
            rs.getString("email"),
            rs.getString("website"),
            rs.getString("pan_plain_masked"),
            rs.getString("cin"),
            rs.getString("base_currency_code"),
            rs.getString("base_currency_symbol"),
            ccyScale,
            fyStart,
            rs.getObject("books_beginning_from", LocalDate.class),
            rs.getObject("last_voucher_date", LocalDate.class),
            rs.getLong("version_no"),
            tcsEnabled,
            payrollEnabled,
            features,
            rs.getString("tan")
        );
    }

    private static CompanyDtos.CompanySummaryDto toSummaryDto(
        UUID companyId,
        NormalizedCompanySpec spec,
        String panMasked,
        LocalDate lastEntryDate,
        long versionNo
    ) {
        CompanyDtos.CompanyFeaturesDto features = new CompanyDtos.CompanyFeaturesDto(
            spec.maintainAccounts(),
            spec.billWiseEnabled(),
            spec.costCentresEnabled(),
            spec.interestCalculationEnabled(),
            spec.maintainInventory(),
            spec.inventoryIntegrated(),
            spec.multiplePriceLevelsEnabled(),
            spec.batchesEnabled(),
            spec.expiryDateForBatchesEnabled(),
            spec.jobOrderProcessingEnabled(),
            spec.costTrackingEnabled(),
            spec.jobCostingEnabled(),
            spec.useDiscountColumnInInvoices(),
            spec.useSeparateActualAndBilledQty(),
            spec.gstEnabled(),
            spec.multiGstinEnabled(),
            spec.gstRegistrationType(),
            spec.gstin(),
            spec.gstr1Periodicity(),
            spec.gstEffectiveFrom(),
            spec.eInvoiceApplicable(),
            spec.eWayBillApplicable(),
            formatThresholdLimit(spec.eWayBillThresholdLimit(), spec.currencyScale()),
            spec.tdsEnabled(),
            spec.tcsEnabled(),
            spec.vatEnabled(),
            spec.exciseEnabled(),
            spec.serviceTaxEnabled(),
            spec.payrollEnabled(),
            spec.payrollStatutoryEnabled(),
            spec.multipleAddressesEnabled(),
            spec.markModifiedVouchers(),
            spec.mcaEditLogEnforced()
        );
        return new CompanyDtos.CompanySummaryDto(
            companyId,
            spec.code(),
            spec.legalName(),
            spec.mailingName(),
            spec.addressLines(),
            spec.countryCode(),
            spec.stateCode(),
            spec.stateName(),
            spec.pinCode(),
            spec.telephone(),
            spec.email(),
            spec.website(),
            panMasked,
            spec.cin(),
            spec.baseCurrencyCode(),
            spec.currencySymbol(),
            spec.currencyScale(),
            spec.financialYearFrom(),
            spec.booksBeginningFrom(),
            lastEntryDate,
            versionNo,
            spec.tcsEnabled(),
            spec.payrollEnabled(),
            features,
            spec.tan()
        );
    }

    static NormalizedCompanySpec validateAndNormalize(
        CompanyDtos.CreateOrUpdateCompanyRequest req,
        CompanyDtos.CompanySummaryDto existing
    ) {
        if (req == null) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-COMPANY-INVALID",
                "Missing Required Company Fields",
                "code and legalName are required."
            );
        }

        String rawCode = req.code() != null ? req.code() : (existing != null ? existing.code() : null);
        String rawLegalName = req.legalName() != null ? req.legalName() : (existing != null ? existing.legalName() : null);
        if (rawCode == null || rawCode.isBlank() || rawLegalName == null || rawLegalName.isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-COMPANY-INVALID",
                "Missing Required Company Fields",
                "code and legalName are required."
            );
        }

        String code = rawCode.trim().toUpperCase(Locale.ROOT);
        if (!code.matches("^[A-Za-z0-9_-]{1,24}$")) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-COMPANY-CODE-INVALID",
                "Invalid Company Code",
                "Company code must contain 1 to 24 alphanumeric, underscore, or hyphen characters."
            );
        }

        String legalName = rawLegalName.trim();
        String mailingName;
        if (req.mailingName() != null) {
            mailingName = req.mailingName().isBlank() ? legalName : req.mailingName().trim();
        } else if (existing != null && existing.mailingName() != null && !existing.mailingName().isBlank()) {
            mailingName = existing.mailingName();
        } else {
            mailingName = legalName;
        }

        String addressLines;
        if (req.addressLines() != null) {
            addressLines = req.addressLines().trim();
        } else if (existing != null && existing.addressLines() != null) {
            addressLines = existing.addressLines();
        } else {
            addressLines = "";
        }

        String countryCode;
        if (req.countryCode() != null && !req.countryCode().isBlank()) {
            countryCode = req.countryCode().trim().toUpperCase(Locale.ROOT);
        } else if (existing != null && existing.countryCode() != null && !existing.countryCode().isBlank()) {
            countryCode = existing.countryCode().trim().toUpperCase(Locale.ROOT);
        } else {
            countryCode = "IN";
        }

        String stateCode;
        if (req.stateCode() != null && !req.stateCode().isBlank()) {
            stateCode = normalizeStateCode(req.stateCode());
        } else if (existing != null && existing.stateCode() != null && !existing.stateCode().isBlank()) {
            stateCode = normalizeStateCode(existing.stateCode());
        } else {
            stateCode = "33";
        }

        boolean stateCodeChanged = existing != null
            && existing.stateCode() != null
            && !normalizeStateCode(existing.stateCode()).equals(stateCode);
        String stateName;
        if (req.stateName() != null && !req.stateName().isBlank()) {
            stateName = req.stateName().trim();
        } else if (existing != null && !stateCodeChanged) {
            stateName = resolvePersistedStateName(stateCode, existing.stateName());
        } else {
            stateName = resolveDefaultStateName(stateCode);
        }

        String pinCode;
        if (req.pinCode() != null) {
            pinCode = req.pinCode().trim();
        } else if (existing != null && existing.pinCode() != null) {
            pinCode = existing.pinCode();
        } else {
            pinCode = "";
        }
        if (pinCode.length() > 16) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-COMPANY-PINCODE-INVALID",
                "Invalid Pincode Length",
                "pinCode cannot exceed 16 characters."
            );
        }

        String telephone = resolveOptionalNullableField(
            req.telephone(),
            existing == null ? null : existing.telephone(),
            40,
            "telephone"
        );
        String email = resolveOptionalNullableField(
            req.email(),
            existing == null ? null : existing.email(),
            255,
            "email"
        );
        String website = resolveOptionalNullableField(
            req.website(),
            existing == null ? null : existing.website(),
            255,
            "website"
        );
        String cinRaw = resolveOptionalNullableField(
            req.cin(),
            existing == null ? null : existing.cin(),
            25,
            "cin"
        );
        String cin = cinRaw == null ? null : cinRaw.toUpperCase(Locale.ROOT);

        String tanRaw = resolveOptionalNullableField(
            req.tan(),
            existing == null ? null : existing.tan(),
            10,
            "tan"
        );
        String tan = tanRaw == null ? null : tanRaw.toUpperCase(Locale.ROOT);
        if (tan != null && !TAN_PATTERN.matcher(tan).matches()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-COMPANY-TAN-INVALID",
                "Invalid Company TAN Format",
                "Company TAN must be 10 characters matching ^[A-Z]{4}[0-9]{5}[A-Z]$ (for example CHEN01234F).",
                Map.of("tan", "Must match 10-character TAN format AAAA99999A")
            );
        }

        String baseCurrency;
        if (req.baseCurrencyCode() != null && !req.baseCurrencyCode().isBlank()) {
            baseCurrency = req.baseCurrencyCode().trim().toUpperCase(Locale.ROOT);
        } else if (existing != null && existing.baseCurrencyCode() != null && !existing.baseCurrencyCode().isBlank()) {
            baseCurrency = existing.baseCurrencyCode().trim().toUpperCase(Locale.ROOT);
        } else {
            baseCurrency = "INR";
        }

        String currencySymbol;
        if (req.currencySymbol() != null && !req.currencySymbol().isBlank()) {
            currencySymbol = req.currencySymbol().trim();
        } else if (existing != null && existing.currencySymbol() != null && !existing.currencySymbol().isBlank()) {
            currencySymbol = existing.currencySymbol();
        } else {
            currencySymbol = "INR".equals(baseCurrency) ? "\u20B9" : baseCurrency;
        }

        int scale = req.currencyScale() != null
            ? req.currencyScale()
            : (existing != null ? existing.currencyScale() : 2);
        if (scale < 0 || scale > 6) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-COMPANY-SCALE-INVALID",
                "Invalid Currency Scale",
                "currencyScale must be between 0 and 6."
            );
        }

        LocalDate fyFrom = req.financialYearFrom() != null
            ? req.financialYearFrom()
            : (existing != null && existing.financialYearFrom() != null
                ? existing.financialYearFrom()
                : LocalDate.of(2025, 4, 1));
        LocalDate booksFrom = req.booksBeginningFrom() != null
            ? req.booksBeginningFrom()
            : (existing != null && existing.booksBeginningFrom() != null
                ? existing.booksBeginningFrom()
                : fyFrom);
        if (booksFrom.isBefore(fyFrom)) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-COMPANY-BOOKS-DATE-INVALID",
                "Invalid Books Beginning Date",
                "booksBeginningFrom must be on or after financialYearFrom."
            );
        }

        CompanyDtos.CompanyFeaturesDto f = req.features();
        CompanyDtos.CompanyFeaturesDto ef = existing == null ? null : existing.features();

        boolean maintainAccounts = resolveFeatureFlag(
            f == null ? null : f.maintainAccounts(),
            ef == null ? null : ef.maintainAccounts(),
            true
        );
        boolean billWise = resolveFeatureFlag(
            f == null ? null : f.billWiseEnabled(),
            ef == null ? null : ef.billWiseEnabled(),
            true
        );
        boolean costCentres = resolveFeatureFlag(
            f == null ? null : f.costCentresEnabled(),
            ef == null ? null : ef.costCentresEnabled(),
            false
        );
        boolean interestCalc = resolveFeatureFlag(
            f == null ? null : f.interestCalculationEnabled(),
            ef == null ? null : ef.interestCalculationEnabled(),
            false
        );
        boolean maintainInv = resolveFeatureFlag(
            f == null ? null : f.maintainInventory(),
            ef == null ? null : ef.maintainInventory(),
            true
        );
        boolean invIntegrated = resolveFeatureFlag(
            f == null ? null : f.inventoryIntegrated(),
            ef == null ? null : ef.inventoryIntegrated(),
            true
        );
        boolean multiplePriceLevels = resolveFeatureFlag(
            f == null ? null : f.multiplePriceLevelsEnabled(),
            ef == null ? null : ef.multiplePriceLevelsEnabled(),
            false
        );
        boolean batches = resolveFeatureFlag(
            f == null ? null : f.batchesEnabled(),
            ef == null ? null : ef.batchesEnabled(),
            true
        );
        boolean expiryBatches = resolveFeatureFlag(
            f == null ? null : f.expiryDateForBatchesEnabled(),
            ef == null ? null : ef.expiryDateForBatchesEnabled(),
            true
        );
        boolean jobOrderProcessing = resolveFeatureFlag(
            f == null ? null : f.jobOrderProcessingEnabled(),
            ef == null ? null : ef.jobOrderProcessingEnabled(),
            false
        );
        boolean costTracking = resolveFeatureFlag(
            f == null ? null : f.costTrackingEnabled(),
            ef == null ? null : ef.costTrackingEnabled(),
            false
        );
        boolean jobCosting = resolveFeatureFlag(
            f == null ? null : f.jobCostingEnabled(),
            ef == null ? null : ef.jobCostingEnabled(),
            false
        );
        boolean useDiscountCol = resolveFeatureFlag(
            f == null ? null : f.useDiscountColumnInInvoices(),
            ef == null ? null : ef.useDiscountColumnInInvoices(),
            true
        );
        boolean useSeparateActualBilled = resolveFeatureFlag(
            f == null ? null : f.useSeparateActualAndBilledQty(),
            ef == null ? null : ef.useSeparateActualAndBilledQty(),
            true
        );
        boolean gstEnabled = resolveFeatureFlag(
            f == null ? null : f.gstEnabled(),
            ef == null ? null : ef.gstEnabled(),
            true
        );
        boolean multiGstin = resolveFeatureFlag(
            f == null ? null : f.multiGstinEnabled(),
            ef == null ? null : ef.multiGstinEnabled(),
            false
        );
        boolean eInvoiceApp = resolveFeatureFlag(
            f == null ? null : f.eInvoiceApplicable(),
            ef == null ? null : ef.eInvoiceApplicable(),
            false
        );
        boolean eWayBillApp = resolveFeatureFlag(
            f == null ? null : f.eWayBillApplicable(),
            ef == null ? null : ef.eWayBillApplicable(),
            true
        );
        boolean tdsEnabled = resolveFeatureFlag(
            f == null ? null : f.tdsEnabled(),
            ef == null ? null : ef.tdsEnabled(),
            false
        );
        Boolean requestedTcs = (f != null && f.tcsEnabled() != null) ? f.tcsEnabled() : req.tcsEnabled();
        boolean tcsEnabled = resolveFeatureFlag(
            requestedTcs,
            ef == null ? (existing == null ? null : existing.tcsEnabled()) : ef.tcsEnabled(),
            false
        );
        boolean vatEnabled = resolveFeatureFlag(
            f == null ? null : f.vatEnabled(),
            ef == null ? null : ef.vatEnabled(),
            false
        );
        boolean exciseEnabled = resolveFeatureFlag(
            f == null ? null : f.exciseEnabled(),
            ef == null ? null : ef.exciseEnabled(),
            false
        );
        boolean serviceTaxEnabled = resolveFeatureFlag(
            f == null ? null : f.serviceTaxEnabled(),
            ef == null ? null : ef.serviceTaxEnabled(),
            false
        );
        Boolean requestedPayroll = (f != null && f.payrollEnabled() != null)
            ? f.payrollEnabled()
            : req.payrollEnabled();
        boolean payrollEnabled = resolveFeatureFlag(
            requestedPayroll,
            ef == null ? (existing == null ? null : existing.payrollEnabled()) : ef.payrollEnabled(),
            false
        );
        boolean payrollStatEnabled = resolveFeatureFlag(
            f == null ? null : f.payrollStatutoryEnabled(),
            ef == null ? null : ef.payrollStatutoryEnabled(),
            false
        );
        boolean multipleAddresses = resolveFeatureFlag(
            f == null ? null : f.multipleAddressesEnabled(),
            ef == null ? null : ef.multipleAddressesEnabled(),
            false
        );
        boolean markModifiedVouchers = resolveFeatureFlag(
            f == null ? null : f.markModifiedVouchers(),
            ef == null ? null : ef.markModifiedVouchers(),
            false
        );
        boolean mcaEditLog = resolveFeatureFlag(
            f == null ? null : f.mcaEditLogEnforced(),
            ef == null ? null : ef.mcaEditLogEnforced(),
            false
        );

        // Enforce TallyPrime 7.2 dependent feature invariants
        if (!maintainAccounts) {
            billWise = false;
            invIntegrated = false;
        }
        if (!maintainInv) {
            invIntegrated = false;
            multiplePriceLevels = false;
            batches = false;
            expiryBatches = false;
            jobOrderProcessing = false;
            costTracking = false;
        }
        if (!batches) {
            expiryBatches = false;
        }
        if (!costCentres) {
            jobCosting = false;
        }
        if (!payrollEnabled) {
            payrollStatEnabled = false;
        }

        BigDecimal eWayBillThreshold = DEFAULT_EWAY_THRESHOLD;
        if (f != null && f.eWayBillThresholdLimit() != null && !f.eWayBillThresholdLimit().isBlank()) {
            eWayBillThreshold = ExactMoneyValidator.parseAndValidateBoundedDecimal(
                f.eWayBillThresholdLimit(),
                6,
                BigDecimal.ZERO,
                null,
                false,
                "eWayBillThresholdLimit"
            );
        } else if (ef != null && ef.eWayBillThresholdLimit() != null && !ef.eWayBillThresholdLimit().isBlank()) {
            eWayBillThreshold = ExactMoneyValidator.parseAndValidateBoundedDecimal(
                ef.eWayBillThresholdLimit(),
                6,
                BigDecimal.ZERO,
                null,
                false,
                "eWayBillThresholdLimit"
            );
        }

        String gstRegType;
        if (f != null && f.gstRegistrationType() != null && !f.gstRegistrationType().isBlank()) {
            gstRegType = f.gstRegistrationType().trim().toUpperCase(Locale.ROOT);
        } else if (ef != null && ef.gstRegistrationType() != null && !ef.gstRegistrationType().isBlank()) {
            gstRegType = ef.gstRegistrationType().trim().toUpperCase(Locale.ROOT);
        } else {
            gstRegType = "REGULAR";
        }

        String periodicity;
        if (f != null && f.gstr1Periodicity() != null && !f.gstr1Periodicity().isBlank()) {
            periodicity = f.gstr1Periodicity().trim().toUpperCase(Locale.ROOT);
        } else if (ef != null && ef.gstr1Periodicity() != null && !ef.gstr1Periodicity().isBlank()) {
            periodicity = ef.gstr1Periodicity().trim().toUpperCase(Locale.ROOT);
        } else {
            periodicity = "MONTHLY";
        }

        LocalDate gstEff = (f != null && f.gstEffectiveFrom() != null)
            ? f.gstEffectiveFrom()
            : (ef != null && ef.gstEffectiveFrom() != null ? ef.gstEffectiveFrom() : fyFrom);

        String gstin;
        if (f != null && f.gstin() != null) {
            gstin = f.gstin().trim().toUpperCase(Locale.ROOT);
        } else if (ef != null && ef.gstin() != null) {
            gstin = ef.gstin().trim().toUpperCase(Locale.ROOT);
        } else {
            gstin = "";
        }

        // Masked round-trip values (containing '*') preserve the existing encrypted PAN rather than overwriting it.
        String panPlain = null;
        if (req.pan() != null && !req.pan().isBlank() && !req.pan().contains("*")) {
            panPlain = req.pan().trim().toUpperCase(Locale.ROOT);
        }
        if (gstEnabled && !gstin.isEmpty()) {
            gstin = ExactMoneyValidator.validateGstin(
                gstin,
                "IN".equals(countryCode) ? stateCode : null
            );
            if ((panPlain == null || panPlain.isEmpty()) && (existing == null || existing.panMasked() == null)) {
                panPlain = gstin.substring(2, 12);
            }
        }

        return new NormalizedCompanySpec(
            code,
            legalName,
            mailingName,
            addressLines,
            countryCode,
            stateCode,
            stateName,
            pinCode,
            telephone,
            email,
            website,
            panPlain,
            cin,
            tan,
            baseCurrency,
            currencySymbol,
            scale,
            fyFrom,
            booksFrom,
            maintainAccounts,
            billWise,
            costCentres,
            interestCalc,
            maintainInv,
            invIntegrated,
            multiplePriceLevels,
            batches,
            expiryBatches,
            jobOrderProcessing,
            costTracking,
            jobCosting,
            useDiscountCol,
            useSeparateActualBilled,
            gstEnabled,
            multiGstin,
            gstRegType,
            gstin,
            periodicity,
            gstEff,
            eInvoiceApp,
            eWayBillApp,
            eWayBillThreshold,
            tdsEnabled,
            tcsEnabled,
            vatEnabled,
            exciseEnabled,
            serviceTaxEnabled,
            payrollEnabled,
            payrollStatEnabled,
            multipleAddresses,
            markModifiedVouchers,
            mcaEditLog
        );
    }

    private static boolean resolveFeatureFlag(Boolean requested, Boolean existing, boolean defaultValue) {
        if (requested != null) {
            return requested;
        }
        if (existing != null) {
            return existing;
        }
        return defaultValue;
    }

    private static String resolveOptionalNullableField(
        String requested,
        String existing,
        int maxLength,
        String fieldName
    ) {
        String value;
        if (requested != null) {
            String trimmed = requested.trim();
            value = trimmed.isEmpty() ? null : trimmed;
        } else {
            value = existing;
        }
        if (value != null && value.length() > maxLength) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-COMPANY-FIELD-TOO-LONG",
                "Company Field Exceeds Maximum Length",
                "Field '" + fieldName + "' cannot exceed " + maxLength + " characters.",
                Map.of(fieldName, "Maximum length is " + maxLength)
            );
        }
        return value;
    }

    private static String normalizeStateCode(String rawStateCode) {
        String trimmed = rawStateCode.trim();
        if (trimmed.length() == 1 && Character.isDigit(trimmed.charAt(0))) {
            return "0" + trimmed;
        }
        return trimmed;
    }

    private static String resolvePersistedStateName(String stateCode, String persistedStateName) {
        if (persistedStateName != null && !persistedStateName.isBlank()
            && !persistedStateName.startsWith("State-")) {
            return persistedStateName.trim();
        }
        return resolveDefaultStateName(stateCode);
    }

    public static String resolveDefaultStateName(String stateCode) {
        if (stateCode == null || stateCode.isBlank()) {
            return "";
        }
        String normalized = normalizeStateCode(stateCode);
        return INDIAN_GST_STATE_NAMES.getOrDefault(normalized, "State-" + normalized);
    }

    private CompanyDtos.CompanyF12ConfigDto parseF12ConfigJson(String rawJson) {
        CompanyDtos.CompanyF12ConfigDto d = CompanyDtos.CompanyF12ConfigDto.defaults();
        if (rawJson == null || rawJson.isBlank() || "{}".equals(rawJson.trim())) {
            return d;
        }
        try {
            JsonNode node = objectMapper.readTree(rawJson);
            if (node == null || !node.isObject() || node.isEmpty()) {
                return d;
            }
            JsonNode brsNode = node.has("bankingBrs")
                ? node.get("bankingBrs")
                : node.get("BANKING_BRS");
            CompanyDtos.BankingBrsF12ConfigDto brsCfg = parseBankingBrsF12Node(brsNode);
            return new CompanyDtos.CompanyF12ConfigDto(
                boolOr(node, "useCrDrInsteadOfToBy", d.useCrDrInsteadOfToBy()),
                boolOr(node, "provideReferenceNoAndDate", d.provideReferenceNoAndDate()),
                boolOr(node, "provideDispatchOrderExportDetails", d.provideDispatchOrderExportDetails()),
                boolOr(node, "warnOnNegativeCash", d.warnOnNegativeCash()),
                boolOr(node, "warnOnNegativeStock", d.warnOnNegativeStock()),
                boolOr(node, "preallocateBills", d.preallocateBills()),
                boolOr(node, "showBillWiseList", d.showBillWiseList()),
                boolOr(node, "showBillFinalBalances", d.showBillFinalBalances()),
                boolOr(node, "useSingleEntryForPaymentReceiptContra", d.useSingleEntryForPaymentReceiptContra()),
                boolOr(node, "showLedgerCurrentBalance", d.showLedgerCurrentBalance()),
                boolOr(node, "showBalancesAsOnVoucherDate", d.showBalancesAsOnVoucherDate()),
                boolOr(node, "provideLineNarration", d.provideLineNarration()),
                boolOr(node, "provideCommonNarration", d.provideCommonNarration()),
                boolOr(node, "consolidateStockItemsWithSameRate", d.consolidateStockItemsWithSameRate()),
                boolOr(node, "allowGstRateOverride", d.allowGstRateOverride()),
                boolOr(node, "provideAliases", d.provideAliases()),
                boolOr(node, "billWiseForNonTradingAccounts", d.billWiseForNonTradingAccounts()),
                boolOr(node, "provideCreditLimits", d.provideCreditLimits()),
                boolOr(node, "provideLedgerAddresses", d.provideLedgerAddresses()),
                boolOr(node, "provideLedgerBankDetails", d.provideLedgerBankDetails()),
                boolOr(node, "providePartNumbers", d.providePartNumbers()),
                boolOr(node, "provideAlternateUnits", d.provideAlternateUnits()),
                boolOr(node, "provideStandardRates", d.provideStandardRates()),
                boolOr(node, "showOpeningBalances", d.showOpeningBalances()),
                boolOr(node, "showTransactions", d.showTransactions()),
                boolOr(node, "showNettTransactionsOnly", d.showNettTransactionsOnly()),
                boolOr(node, "showClosingBalances", d.showClosingBalances()),
                boolOr(node, "showPercentages", d.showPercentages()),
                strOr(node, "reportFormat", d.reportFormat()),
                strOr(node, "scaleFactor", d.scaleFactor()),
                strOr(node, "sortingMethod", d.sortingMethod()),
                brsCfg
            );
        } catch (JacksonException ex) {
            return d;
        }
    }

    private static CompanyDtos.BankingBrsF12ConfigDto parseBankingBrsF12Node(JsonNode brsNode) {
        CompanyDtos.BankingBrsF12ConfigDto bd = CompanyDtos.BankingBrsF12ConfigDto.defaults();
        if (brsNode == null || !brsNode.isObject()) {
            return bd;
        }
        int tol = brsNode.hasNonNull("defaultDateToleranceDays")
            ? brsNode.get("defaultDateToleranceDays").asInt(bd.defaultDateToleranceDays())
            : bd.defaultDateToleranceDays();
        return new CompanyDtos.BankingBrsF12ConfigDto(
            boolOr(brsNode, "includeReconciled", bd.includeReconciled()),
            boolOr(brsNode, "showRemarks", bd.showRemarks()),
            boolOr(brsNode, "showFavouringName", bd.showFavouringName()),
            Math.max(0, Math.min(30, tol)),
            boolOr(brsNode, "autoStageProbableMatches", bd.autoStageProbableMatches())
        );
    }

    private static CompanyDtos.CompanyF12ConfigDto normalizeF12Config(CompanyDtos.CompanyF12ConfigDto req) {
        CompanyDtos.CompanyF12ConfigDto d = CompanyDtos.CompanyF12ConfigDto.defaults();
        if (req == null) {
            return d;
        }
        String fmt = req.reportFormat() == null || req.reportFormat().isBlank()
            ? d.reportFormat()
            : req.reportFormat().trim().toUpperCase(Locale.ROOT);
        String scale = req.scaleFactor() == null || req.scaleFactor().isBlank()
            ? d.scaleFactor()
            : req.scaleFactor().trim().toUpperCase(Locale.ROOT);
        String sort = req.sortingMethod() == null || req.sortingMethod().isBlank()
            ? d.sortingMethod()
            : req.sortingMethod().trim().toUpperCase(Locale.ROOT);
        CompanyDtos.BankingBrsF12ConfigDto rawBrs = req.bankingBrs();
        CompanyDtos.BankingBrsF12ConfigDto normalizedBrs = rawBrs == null
            ? CompanyDtos.BankingBrsF12ConfigDto.defaults()
            : new CompanyDtos.BankingBrsF12ConfigDto(
                rawBrs.includeReconciled(),
                rawBrs.showRemarks(),
                rawBrs.showFavouringName(),
                Math.max(0, Math.min(30, rawBrs.defaultDateToleranceDays())),
                rawBrs.autoStageProbableMatches()
            );
        return new CompanyDtos.CompanyF12ConfigDto(
            req.useCrDrInsteadOfToBy(),
            req.provideReferenceNoAndDate(),
            req.provideDispatchOrderExportDetails(),
            req.warnOnNegativeCash(),
            req.warnOnNegativeStock(),
            req.preallocateBills(),
            req.showBillWiseList(),
            req.showBillFinalBalances(),
            req.useSingleEntryForPaymentReceiptContra(),
            req.showLedgerCurrentBalance(),
            req.showBalancesAsOnVoucherDate(),
            req.provideLineNarration(),
            req.provideCommonNarration(),
            req.consolidateStockItemsWithSameRate(),
            req.allowGstRateOverride(),
            req.provideAliases(),
            req.billWiseForNonTradingAccounts(),
            req.provideCreditLimits(),
            req.provideLedgerAddresses(),
            req.provideLedgerBankDetails(),
            req.providePartNumbers(),
            req.provideAlternateUnits(),
            req.provideStandardRates(),
            req.showOpeningBalances(),
            req.showTransactions(),
            req.showNettTransactionsOnly(),
            req.showClosingBalances(),
            req.showPercentages(),
            fmt,
            scale,
            sort,
            normalizedBrs
        );
    }

    private static boolean boolOr(JsonNode node, String field, boolean fallback) {
        JsonNode child = node.get(field);
        return child != null && !child.isNull() ? child.asBoolean(fallback) : fallback;
    }

    private static String strOr(JsonNode node, String field, String fallback) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) {
            return fallback;
        }
        String text = child.asString();
        return text == null || text.isBlank() ? fallback : text.trim().toUpperCase(Locale.ROOT);
    }

    private static String formatThresholdLimit(BigDecimal raw, int companyScale) {
        BigDecimal safe = raw == null ? DEFAULT_EWAY_THRESHOLD : raw;
        int minScale = Math.max(2, companyScale);
        int targetScale = Math.max(minScale, Math.max(0, safe.stripTrailingZeros().scale()));
        return safe.setScale(targetScale, RoundingMode.UNNECESSARY).toPlainString();
    }

    private static String maskPanValue(String pan) {
        if (pan == null || pan.length() < 10) {
            return pan;
        }
        return pan.substring(0, 5) + "****" + pan.substring(9);
    }

    public record VersionedF12Config(
        CompanyDtos.CompanyF12ConfigDto config,
        long versionNo
    ) {
    }

    private record F12ConfigRow(
        String f12Json,
        long versionNo
    ) {
    }

    private record LockedCompanyState(
        long versionNo,
        long nextAlterId,
        boolean mcaEditLogEnforced,
        String panMasked
    ) {
    }

    record NormalizedCompanySpec(
        String code,
        String legalName,
        String mailingName,
        String addressLines,
        String countryCode,
        String stateCode,
        String stateName,
        String pinCode,
        String telephone,
        String email,
        String website,
        String panPlain,
        String cin,
        String tan,
        String baseCurrencyCode,
        String currencySymbol,
        int currencyScale,
        LocalDate financialYearFrom,
        LocalDate booksBeginningFrom,
        boolean maintainAccounts,
        boolean billWiseEnabled,
        boolean costCentresEnabled,
        boolean interestCalculationEnabled,
        boolean maintainInventory,
        boolean inventoryIntegrated,
        boolean multiplePriceLevelsEnabled,
        boolean batchesEnabled,
        boolean expiryDateForBatchesEnabled,
        boolean jobOrderProcessingEnabled,
        boolean costTrackingEnabled,
        boolean jobCostingEnabled,
        boolean useDiscountColumnInInvoices,
        boolean useSeparateActualAndBilledQty,
        boolean gstEnabled,
        boolean multiGstinEnabled,
        String gstRegistrationType,
        String gstin,
        String gstr1Periodicity,
        LocalDate gstEffectiveFrom,
        boolean eInvoiceApplicable,
        boolean eWayBillApplicable,
        BigDecimal eWayBillThresholdLimit,
        boolean tdsEnabled,
        boolean tcsEnabled,
        boolean vatEnabled,
        boolean exciseEnabled,
        boolean serviceTaxEnabled,
        boolean payrollEnabled,
        boolean payrollStatutoryEnabled,
        boolean multipleAddressesEnabled,
        boolean markModifiedVouchers,
        boolean mcaEditLogEnforced
    ) {
    }
}
