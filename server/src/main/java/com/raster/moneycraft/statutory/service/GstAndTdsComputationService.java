package com.raster.moneycraft.statutory.service;

import com.raster.moneycraft.accounting.dto.VoucherDtos;
import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.accounting.spi.VoucherStatutoryBridge;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.EditLogSnapshotService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.statutory.dto.StatutoryDtos;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 6-Tier GST Rate & HSN Inheritance Engine, {@code appropriate_for = 'GST'} Freight
 * Apportionment, Rel 7.2 Tobacco Deemed MRP Valuation, Reverse Charge, Uncertain Transaction
 * Detection & Conflict Acceptance, and Automatic TDS/TCS Deduction Persistence.
 */
@Service
public class GstAndTdsComputationService implements VoucherStatutoryBridge {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal TWO = new BigDecimal("2");
    private static final BigDecimal ONE_PAISA = new BigDecimal("0.01");
    private static final DateTimeFormatter FILING_PERIOD_FMT = DateTimeFormatter.ofPattern("MMyyyy");

    private static final Set<String> GST_VOUCHER_CATEGORIES = Set.of(
        "SALES", "PURCHASE", "CREDIT_NOTE", "DEBIT_NOTE"
    );

    private static final Set<String> CREDIT_TAX_SIDE_CATEGORIES = Set.of(
        "SALES", "DEBIT_NOTE"
    );

    private static final Set<String> REGISTERED_PARTY_TYPES = Set.of(
        "REGULAR", "SEZ", "COMPOSITION"
    );

    private static final Set<String> VALID_GST_DUTY_HEADS = Set.of(
        "CGST", "SGST_UTGST", "IGST", "CESS"
    );

    private static final Pattern MASKED_PAN_PATTERN = Pattern.compile("^[A-Z]{5}\\*{4}[A-Z]$");

    private final AuthorityGuard authorityGuard;
    private final RbacAuthorizationService rbacGuard;
    private final CompanyMasterSequenceHelper sequenceHelper;
    private final StatRulePackAndGstMasterService rulePackAndGstMasterService;
    private final AuditChainService auditChainService;
    private final EditLogSnapshotService editLogSnapshotService;
    private final JdbcTemplate businessJdbcTemplate;
    private final TransactionTemplate businessTxTemplate;

    public GstAndTdsComputationService(
        AuthorityGuard authorityGuard,
        RbacAuthorizationService rbacGuard,
        CompanyMasterSequenceHelper sequenceHelper,
        StatRulePackAndGstMasterService rulePackAndGstMasterService,
        AuditChainService auditChainService,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this(
            authorityGuard,
            rbacGuard,
            sequenceHelper,
            rulePackAndGstMasterService,
            auditChainService,
            null,
            businessJdbcTemplate,
            businessTransactionManager
        );
    }

    @Autowired
    public GstAndTdsComputationService(
        AuthorityGuard authorityGuard,
        RbacAuthorizationService rbacGuard,
        CompanyMasterSequenceHelper sequenceHelper,
        StatRulePackAndGstMasterService rulePackAndGstMasterService,
        AuditChainService auditChainService,
        EditLogSnapshotService editLogSnapshotService,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this.authorityGuard = authorityGuard;
        this.rbacGuard = rbacGuard;
        this.sequenceHelper = sequenceHelper;
        this.rulePackAndGstMasterService = rulePackAndGstMasterService;
        this.auditChainService = auditChainService;
        this.editLogSnapshotService = editLogSnapshotService;
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.businessTxTemplate = new TransactionTemplate(businessTransactionManager);
    }

    @Override
    public UUID resolveDefaultCompanyGstinId(UUID companyId, LocalDate effectiveDate) {
        return rulePackAndGstMasterService.resolveDefaultCompanyGstinId(companyId, effectiveDate);
    }

    @Override
    @Transactional(transactionManager = "transactionManager", propagation = Propagation.MANDATORY)
    public void clearJournalStatutoryAllocations(UUID companyId, UUID journalId) {
        businessJdbcTemplate.update(
            "DELETE FROM mc_tax_allocation WHERE company_id = ? AND journal_id = ?",
            companyId,
            journalId
        );
        businessJdbcTemplate.update(
            "DELETE FROM mc_tds_deduction WHERE company_id = ? AND journal_id = ?",
            companyId,
            journalId
        );
    }

    @Override
    @Transactional(transactionManager = "transactionManager", propagation = Propagation.MANDATORY)
    public void recomputeOpenPeriodStatutoryForLedger(UUID companyId, UUID ledgerId) {
        if (companyId == null || ledgerId == null) {
            return;
        }
        List<UUID> affectedJournalIds = businessJdbcTemplate.query(
            """
            SELECT DISTINCT j.id
              FROM mc_journal j
              JOIN mc_period p
                ON p.company_id = j.company_id AND p.id = j.period_id
             WHERE j.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND j.reversal_of_journal_id IS NULL
               AND p.state = 'OPEN'
               AND (
                   j.party_ledger_id = ?
                   OR j.accounting_ledger_id = ?
                   OR EXISTS (
                       SELECT 1
                         FROM mc_journal_line jl
                        WHERE jl.company_id = j.company_id
                          AND jl.journal_id = j.id
                          AND jl.ledger_id = ?
                   )
               )
               AND NOT EXISTS (
                   SELECT 1
                     FROM mc_tax_allocation ta
                    WHERE ta.company_id = j.company_id
                      AND ta.journal_id = j.id
                      AND ta.conflict_accepted_by IS NOT NULL
               )
             ORDER BY j.id ASC
            """,
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            companyId,
            ledgerId,
            ledgerId,
            ledgerId
        );
        for (UUID journalId : affectedJournalIds) {
            clearJournalStatutoryAllocations(companyId, journalId);
            computeAndPersistJournalStatutory(companyId, journalId);
        }
    }

    @Override
    @Transactional(transactionManager = "transactionManager", propagation = Propagation.MANDATORY)
    public void computeAndPersistJournalStatutory(UUID companyId, UUID journalId) {
        List<StoredJournalHeader> headers = businessJdbcTemplate.query(
            """
            SELECT j.id, j.voucher_date, j.effective_date, j.status, j.posting_nature,
                   j.is_post_dated,
                   j.party_ledger_id, j.accounting_ledger_id, j.place_of_supply_state,
                   j.company_gstin_id, j.party_gstin, j.party_state_code,
                   j.is_reverse_charge, j.export_type, j.shipping_bill_no, j.shipping_bill_date,
                   j.shipping_port_code, j.original_invoice_no, j.original_invoice_date,
                   j.cdn_reason_code, j.reversal_of_journal_id,
                   vt.base_category, c.currency_scale
              FROM mc_journal j
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              JOIN mc_company c
                ON c.id = j.company_id
             WHERE j.company_id = ? AND j.id = ?
            """,
            this::mapStoredHeader,
            companyId,
            journalId
        );
        if (headers.isEmpty()) {
            return;
        }
        StoredJournalHeader hdr = headers.getFirst();
        if (!"POSTED".equals(hdr.status())
            || !"NORMAL".equals(hdr.postingNature())
            || hdr.isPostDated()
            || hdr.reversalOfJournalId() != null) {
            return;
        }

        StatRulePackAndGstMasterService.RulePackConfig rulePack =
            rulePackAndGstMasterService.loadActiveRulePack(hdr.effectiveDate());
        StatRulePackAndGstMasterService.GstRegContext gstReg =
            rulePackAndGstMasterService.resolveRegistrationOrCompanyFallback(
                companyId,
                hdr.companyGstinId(),
                hdr.effectiveDate()
            );

        List<StoredJournalLine> lines = loadStoredJournalLines(companyId, journalId);
        List<StoredInvLine> invLines = loadStoredInvLines(companyId, journalId);

        Set<UUID> allLedgerIds = new LinkedHashSet<>();
        if (hdr.partyLedgerId() != null) {
            allLedgerIds.add(hdr.partyLedgerId());
        }
        if (hdr.accountingLedgerId() != null) {
            allLedgerIds.add(hdr.accountingLedgerId());
        }
        for (StoredJournalLine jl : lines) {
            allLedgerIds.add(jl.ledgerId());
        }
        Map<UUID, LedgerTaxMeta> ledgerMap = loadLedgerTaxMeta(companyId, allLedgerIds);

        UUID effectivePartyLedgerId = resolveEffectivePartyLedgerId(hdr.partyLedgerId(), lines, ledgerMap);
        LedgerTaxMeta partyMeta = effectivePartyLedgerId == null ? null : ledgerMap.get(effectivePartyLedgerId);

        String effectivePartyGstin = firstNonBlank(
            hdr.partyGstin(),
            partyMeta != null ? partyMeta.gstin() : null
        );
        String effectivePartyState = firstNonBlank(
            hdr.partyStateCode(),
            effectivePartyGstin != null && effectivePartyGstin.length() >= 2
                ? effectivePartyGstin.substring(0, 2)
                : null,
            partyMeta != null ? partyMeta.stateCode() : null
        );
        String companyState = firstNonBlank(gstReg.stateCode(), effectivePartyState, "33");
        boolean inwardSupply = isInwardGstVoucher(hdr.baseCategory(), hdr.isReverseCharge());
        String effectivePosState = inwardSupply
            ? firstNonBlank(hdr.placeOfSupplyState(), companyState)
            : firstNonBlank(hdr.placeOfSupplyState(), effectivePartyState, companyState);
        String supplierOriginState = inwardSupply
            ? firstNonBlank(effectivePartyState, companyState)
            : companyState;
        UUID resolvedCompanyGstinId = hdr.companyGstinId() != null ? hdr.companyGstinId() : gstReg.id();

        // Backfill missing party GSTIN / POS / default registration on mc_journal before snapshot
        if ((hdr.partyGstin() == null && effectivePartyGstin != null)
            || (hdr.partyStateCode() == null && effectivePartyState != null)
            || (hdr.placeOfSupplyState() == null && effectivePosState != null)
            || (hdr.companyGstinId() == null && resolvedCompanyGstinId != null)) {
            businessJdbcTemplate.update(
                """
                UPDATE mc_journal
                   SET party_gstin = COALESCE(party_gstin, ?),
                       party_state_code = COALESCE(party_state_code, ?),
                       place_of_supply_state = COALESCE(place_of_supply_state, ?),
                       company_gstin_id = COALESCE(company_gstin_id, ?)
                 WHERE company_id = ? AND id = ?
                """,
                effectivePartyGstin,
                effectivePartyState,
                effectivePosState,
                resolvedCompanyGstinId,
                companyId,
                journalId
            );
        }

        // 1. Persist TDS / TCS deductions if any TDS/TCS duty ledger is credited
        persistTdsDeductionsIfApplicable(
            companyId,
            journalId,
            hdr,
            lines,
            ledgerMap,
            effectivePartyLedgerId,
            rulePack
        );

        // 2. Persist 6-tier GST tax allocations if voucher is GST-relevant
        persistGstAllocationsIfApplicable(
            companyId,
            journalId,
            hdr,
            lines,
            invLines,
            ledgerMap,
            partyMeta,
            effectivePartyGstin,
            supplierOriginState,
            effectivePosState,
            resolvedCompanyGstinId,
            gstReg,
            rulePack
        );
    }

    // -------------------------------------------------------------------------
    // Live GST Compute Preview (`POST /gst/compute-preview`)
    // -------------------------------------------------------------------------

    public StatutoryDtos.GstComputePreviewResponse computePreview(
        MoneyCraftPrincipal principal,
        UUID companyId,
        VoucherDtos.UpsertVoucherRequest request
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        if (request == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TAX-REQ-REQUIRED",
                "Voucher Preview Payload Required",
                "UpsertVoucherRequest body is required."
            );
        }
        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
        LocalDate effectiveDate = request.effectiveDate() != null
            ? request.effectiveDate()
            : (request.voucherDate() != null ? request.voucherDate() : LocalDate.now());

        StatRulePackAndGstMasterService.RulePackConfig rulePack =
            rulePackAndGstMasterService.loadActiveRulePack(effectiveDate);
        StatRulePackAndGstMasterService.GstRegContext gstReg =
            rulePackAndGstMasterService.resolveRegistrationOrCompanyFallback(
                companyId,
                request.companyGstinId(),
                effectiveDate
            );

        String baseCategory = resolvePreviewBaseCategory(
            companyId,
            request.voucherTypeId(),
            request.voucherTypeName()
        );

        Set<UUID> ledgerIds = new LinkedHashSet<>();
        if (request.partyLedgerId() != null) {
            ledgerIds.add(request.partyLedgerId());
        }
        if (request.accountingLedgerId() != null) {
            ledgerIds.add(request.accountingLedgerId());
        }
        if (request.lines() != null) {
            for (VoucherDtos.VoucherLineRequest lr : request.lines()) {
                if (lr != null && lr.ledgerId() != null) {
                    ledgerIds.add(lr.ledgerId());
                }
            }
        }
        if (request.inventoryLines() != null) {
            for (VoucherDtos.VoucherInventoryLineDto il : request.inventoryLines()) {
                if (il != null && il.accountingLedgerId() != null) {
                    ledgerIds.add(il.accountingLedgerId());
                }
            }
        }
        Map<UUID, LedgerTaxMeta> ledgerMap = loadLedgerTaxMeta(companyId, ledgerIds);

        Set<UUID> itemIds = new LinkedHashSet<>();
        if (request.inventoryLines() != null) {
            for (VoucherDtos.VoucherInventoryLineDto il : request.inventoryLines()) {
                if (il != null && il.stockItemId() != null) {
                    itemIds.add(il.stockItemId());
                }
            }
        }
        Map<UUID, StockItemTaxMeta> itemMap = loadStockItemTaxMeta(companyId, itemIds);
        Map<UUID, GroupTaxMeta> accountGroupMap = loadAllAccountGroupTaxMeta(companyId);
        Map<UUID, StockGroupTaxMeta> stockGroupMap = loadAllStockGroupTaxMeta(companyId);

        LedgerTaxMeta partyMeta = request.partyLedgerId() == null ? null : ledgerMap.get(request.partyLedgerId());
        String partyGstin = firstNonBlank(
            request.partyGstin(),
            partyMeta != null ? partyMeta.gstin() : null
        );
        String partyState = firstNonBlank(
            request.partyStateCode(),
            partyGstin != null && partyGstin.length() >= 2 ? partyGstin.substring(0, 2) : null,
            partyMeta != null ? partyMeta.stateCode() : null
        );
        String companyState = firstNonBlank(gstReg.stateCode(), partyState, "33");
        boolean isRcm = Boolean.TRUE.equals(request.isReverseCharge());
        boolean inwardSupply = isInwardGstVoucher(baseCategory, isRcm);
        String posState = inwardSupply
            ? firstNonBlank(request.placeOfSupplyState(), companyState)
            : firstNonBlank(request.placeOfSupplyState(), partyState, companyState);
        String supplierOriginState = inwardSupply
            ? firstNonBlank(partyState, companyState)
            : companyState;
        String exportType = resolveEffectiveExportType(request.exportType(), partyMeta);

        List<CandidateTaxableUnit> rawUnits = buildPreviewTaxableUnits(
            request,
            scale,
            ledgerMap,
            itemMap,
            accountGroupMap,
            stockGroupMap,
            gstReg,
            rulePack,
            supplierOriginState,
            posState,
            isRcm,
            exportType
        );

        ComputedVoucherGstResult computed = apportionAndRoundSlabs(rawUnits, scale, rulePack);
        String detailedNature = computed.primaryDetailedSupplyNature(supplierOriginState, posState, isRcm, exportType);
        String uiSupplyNature = toUiSupplyNature(detailedNature);

        List<StatutoryDtos.GstLineBreakupDto> breakups = new ArrayList<>();
        for (ComputedTaxLine cl : computed.lines()) {
            BigDecimal lineTax = cl.cgstAmount()
                .add(cl.sgstAmount())
                .add(cl.igstAmount())
                .add(cl.cessAmount());
            String sgstWire = ExactMoneyValidator.formatExactScale(cl.sgstAmount(), scale);
            breakups.add(
                new StatutoryDtos.GstLineBreakupDto(
                    cl.lineNo(),
                    cl.description(),
                    cl.hsnSacCode(),
                    cl.uqcCode(),
                    ExactMoneyValidator.formatPlainDecimal(cl.billedQty()),
                    cl.rateSourceLevel(),
                    StatRulePackAndGstMasterService.formatRate2(cl.gstRatePct()),
                    StatRulePackAndGstMasterService.formatRate2(cl.cessRatePct()),
                    ExactMoneyValidator.formatExactScale(cl.commercialTaxableValue(), scale),
                    ExactMoneyValidator.formatExactScale(cl.apportionedExpenseValue(), scale),
                    cl.declaredMrp() == null
                        ? null
                        : ExactMoneyValidator.formatExactScale(cl.declaredMrp().setScale(scale, RoundingMode.HALF_UP), scale),
                    cl.deemedMrpTaxableValue() == null
                        ? null
                        : ExactMoneyValidator.formatExactScale(cl.deemedMrpTaxableValue(), scale),
                    cl.isDeemedMrpValuation(),
                    ExactMoneyValidator.formatExactScale(cl.assessableValue(), scale),
                    ExactMoneyValidator.formatExactScale(cl.cgstAmount(), scale),
                    sgstWire,
                    sgstWire,
                    ExactMoneyValidator.formatExactScale(cl.igstAmount(), scale),
                    ExactMoneyValidator.formatExactScale(cl.cessAmount(), scale),
                    ExactMoneyValidator.formatExactScale(lineTax, scale),
                    ExactMoneyValidator.formatExactScale(cl.cessPerUnit().setScale(scale, RoundingMode.HALF_UP), scale)
                )
            );
        }

        List<StatutoryDtos.GstSlabTotalDto> slabDtos = new ArrayList<>();
        for (ComputedSlabSummary slab : computed.slabs()) {
            BigDecimal slabTax = slab.cgstAmount()
                .add(slab.sgstAmount())
                .add(slab.igstAmount())
                .add(slab.cessAmount());
            String sgstWire = ExactMoneyValidator.formatExactScale(slab.sgstAmount(), scale);
            slabDtos.add(
                new StatutoryDtos.GstSlabTotalDto(
                    StatRulePackAndGstMasterService.formatRate2(slab.gstRatePct()),
                    ExactMoneyValidator.formatExactScale(slab.assessableValue(), scale),
                    ExactMoneyValidator.formatExactScale(slab.cgstAmount(), scale),
                    sgstWire,
                    sgstWire,
                    ExactMoneyValidator.formatExactScale(slab.igstAmount(), scale),
                    ExactMoneyValidator.formatExactScale(slab.cessAmount(), scale),
                    ExactMoneyValidator.formatExactScale(slabTax, scale)
                )
            );
        }

        String taxLineSide = determineTaxSide(baseCategory, partyMeta);
        List<StatutoryDtos.GstSuggestedTaxLineDto> suggestedLines = buildSuggestedTaxLines(
            companyId,
            computed,
            taxLineSide,
            scale
        );

        return new StatutoryDtos.GstComputePreviewResponse(
            uiSupplyNature,
            detailedNature,
            companyState,
            posState,
            List.copyOf(breakups),
            List.copyOf(slabDtos),
            ExactMoneyValidator.formatExactScale(computed.totalAssessable(), scale),
            ExactMoneyValidator.formatExactScale(computed.totalCgst(), scale),
            ExactMoneyValidator.formatExactScale(computed.totalSgst(), scale),
            ExactMoneyValidator.formatExactScale(computed.totalIgst(), scale),
            ExactMoneyValidator.formatExactScale(computed.totalCess(), scale),
            ExactMoneyValidator.formatExactScale(computed.totalTax(), scale),
            suggestedLines
        );
    }

    // -------------------------------------------------------------------------
    // Uncertain Transactions Workbench (`GET`, `POST resolve`, `POST accept-conflict`)
    // -------------------------------------------------------------------------

    public List<StatutoryDtos.UncertainTransactionDto> listUncertainTransactions(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        return listUncertainTransactions(principal, companyId, fromDate, toDate, null);
    }

    public List<StatutoryDtos.UncertainTransactionDto> listUncertainTransactions(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        UUID gstRegistrationId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();

        List<Object> params = new ArrayList<>();
        params.add(companyId);
        StringBuilder dateFilter = new StringBuilder();
        if (fromDate != null) {
            dateFilter.append(" AND uv.voucher_date >= ?");
            params.add(fromDate);
        }
        if (toDate != null) {
            dateFilter.append(" AND uv.voucher_date <= ?");
            params.add(toDate);
        }
        if (gstRegistrationId != null) {
            dateFilter.append(" AND uv.company_gstin_id = ?");
            params.add(gstRegistrationId);
        }

        String sql =
            """
            SELECT uv.journal_id, uv.voucher_date, vt.name AS voucher_type_name,
                   COALESCE(uv.voucher_number, '') AS voucher_number,
                   COALESCE(pl.name, '') AS party_name,
                   uv.party_gstin,
                   uv.uncertain_category,
                   (
                       SELECT ta.uncertain_reason_code
                         FROM mc_tax_allocation ta
                        WHERE ta.company_id = uv.company_id
                          AND ta.journal_id = uv.journal_id
                          AND ta.is_uncertain_transaction = true
                        ORDER BY ta.created_at ASC
                        LIMIT 1
                   ) AS alloc_reason_code,
                   COALESCE((
                       SELECT SUM(ta.assessable_value)
                         FROM mc_tax_allocation ta
                        WHERE ta.company_id = uv.company_id
                          AND ta.journal_id = uv.journal_id
                   ), 0::numeric) AS computed_taxable,
                   COALESCE((
                       SELECT SUM(ta.cgst_amount + ta.sgst_utgst_amount + ta.igst_amount + ta.cess_amount)
                         FROM mc_tax_allocation ta
                        WHERE ta.company_id = uv.company_id
                          AND ta.journal_id = uv.journal_id
                   ), 0::numeric) AS computed_tax,
                   COALESCE((
                       SELECT SUM(jl.amount)
                         FROM mc_journal_line jl
                         JOIN mc_ledger l
                           ON l.company_id = jl.company_id AND l.id = jl.ledger_id
                         LEFT JOIN mc_account_group g
                           ON g.company_id = l.company_id AND g.id = l.group_id
                        WHERE jl.company_id = uv.company_id
                          AND jl.journal_id = uv.journal_id
                          AND (l.tax_type = 'GST' OR lower(COALESCE(g.name, '')) = 'duties & taxes')
                   ), 0::numeric) AS booked_tax
              FROM vw_mc_gstr_uncertain_vouchers uv
              JOIN mc_voucher_type vt
                ON vt.company_id = uv.company_id AND vt.id = uv.voucher_type_id
              LEFT JOIN mc_ledger pl
                ON pl.company_id = uv.company_id AND pl.id = uv.party_ledger_id
             WHERE uv.company_id = ?
               AND NOT (
                   uv.uncertain_category = 'UNCLASSIFIED_DUTY_LEDGER_POSTING'
                   AND (
                       EXISTS (
                           SELECT 1 FROM mc_tax_allocation acc
                            WHERE acc.company_id = uv.company_id
                              AND acc.journal_id = uv.journal_id
                              AND acc.conflict_accepted_by IS NOT NULL
                       )
                       OR EXISTS (
                           SELECT 1 FROM mc_audit_event ae
                            WHERE ae.company_id = uv.company_id
                              AND ae.entity_type = 'VOUCHER'
                              AND ae.entity_id = uv.journal_id::text
                              AND ae.operation IN ('GST_CONFLICT_ACCEPT', 'GST_UNCERTAIN_RESOLVE')
                              AND ae.outcome = 'SUCCESS'
                       )
                   )
               )
            """ + dateFilter + " ORDER BY uv.voucher_date ASC, uv.voucher_number ASC, uv.journal_id ASC";

        return businessJdbcTemplate.query(
            sql,
            (rs, rowNum) -> {
                String allocCode = rs.getString("alloc_reason_code");
                String viewCat = rs.getString("uncertain_category");
                String code = (allocCode != null && !allocCode.isBlank()) ? allocCode : viewCat;
                String humanReason = describeUncertainCode(code);
                BigDecimal taxable = rs.getBigDecimal("computed_taxable").setScale(scale, RoundingMode.HALF_UP);
                BigDecimal compTax = rs.getBigDecimal("computed_tax").setScale(scale, RoundingMode.HALF_UP);
                BigDecimal bookTax = rs.getBigDecimal("booked_tax").setScale(scale, RoundingMode.HALF_UP);
                BigDecimal diff = bookTax.subtract(compTax).abs();

                return new StatutoryDtos.UncertainTransactionDto(
                    rs.getObject("journal_id", UUID.class),
                    rs.getObject("voucher_date", LocalDate.class),
                    rs.getString("voucher_type_name"),
                    rs.getString("voucher_number"),
                    rs.getString("party_name"),
                    rs.getString("party_gstin"),
                    code,
                    code,
                    humanReason,
                    ExactMoneyValidator.formatExactScale(taxable, scale),
                    ExactMoneyValidator.formatExactScale(compTax, scale),
                    ExactMoneyValidator.formatExactScale(bookTax, scale),
                    ExactMoneyValidator.formatExactScale(diff, scale),
                    false,
                    null,
                    null
                );
            },
            params.toArray()
        );
    }

    /**
     * Inline GST Uncertain Transaction resolution ({@code POST /gst/uncertain-transactions/{voucherId}/resolve}).
     * Applies corrected GSTIN, POS, HSN/SAC, rate overrides, export/CDN metadata, and/or duty ledger
     * tax heads, recomputes {@code mc_tax_allocation} atomically, records an MCA Edit Log version,
     * and returns real non-zero recomputed amounts.
     */
    public StatutoryDtos.UncertainTransactionDto resolveUncertainTransaction(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID voucherId,
        StatutoryDtos.ResolveGstUncertainRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (request == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TAX-RESOLVE-PAYLOAD-REQUIRED",
                "Resolution Payload Required",
                "Provide at least one corrective GST attribute (partyGstin, placeOfSupplyState, hsnSacCode, "
                    + "gstRatePct, dutyLedgerTaxHeads, export/CDN info, or resolutionRemarks)."
            );
        }

        return businessTxTemplate.execute(tx -> {
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            List<Map<String, Object>> jRows = businessJdbcTemplate.queryForList(
                """
                SELECT j.id, j.voucher_date, j.effective_date, COALESCE(j.voucher_number, '') AS voucher_number,
                       j.party_ledger_id, j.party_gstin, j.party_state_code, j.place_of_supply_state,
                       j.company_gstin_id, j.export_type, j.shipping_bill_no, j.shipping_bill_date,
                       j.shipping_port_code, j.original_invoice_no, j.original_invoice_date,
                       j.cdn_reason_code, j.master_seq_id, j.alter_id, j.version_no,
                       vt.name AS voucher_type_name, COALESCE(pl.name, '') AS party_name
                  FROM mc_journal j
                  JOIN mc_voucher_type vt
                    ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
                  LEFT JOIN mc_ledger pl
                    ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
                 WHERE j.company_id = ? AND j.id = ?
                 FOR UPDATE OF j
                """,
                companyId,
                voucherId
            );
            if (jRows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-ACC-VOUCHER-NOT-FOUND",
                    "Voucher Not Found",
                    "Voucher " + voucherId + " does not exist."
                );
            }
            Map<String, Object> beforeRow = jRows.getFirst();
            ensurePrincipalProjected(actor);

            LocalDate vDate = LocalDate.parse(beforeRow.get("voucher_date").toString());
            StatRulePackAndGstMasterService.RulePackConfig rulePack =
                rulePackAndGstMasterService.loadActiveRulePack(vDate);

            String validatedGstin = (String) beforeRow.get("party_gstin");
            String updatedPartyState = (String) beforeRow.get("party_state_code");
            if (request.partyGstin() != null) {
                String trimmedGstin = request.partyGstin().trim().toUpperCase(Locale.ROOT);
                if (trimmedGstin.isEmpty()) {
                    validatedGstin = null;
                } else {
                    validatedGstin = ExactMoneyValidator.validatePartyGstin(trimmedGstin, null);
                    updatedPartyState = validatedGstin.substring(0, 2);
                }
            }

            String updatedPos = notBlank(request.placeOfSupplyState())
                ? request.placeOfSupplyState().trim()
                : (String) beforeRow.get("place_of_supply_state");
            String updatedExportType = notBlank(request.exportType())
                ? request.exportType().trim().toUpperCase(Locale.ROOT)
                : (String) beforeRow.get("export_type");
            String updatedShipNo = notBlank(request.shippingBillNo())
                ? request.shippingBillNo().trim()
                : (String) beforeRow.get("shipping_bill_no");
            LocalDate updatedShipDate = request.shippingBillDate() != null
                ? request.shippingBillDate()
                : (beforeRow.get("shipping_bill_date") == null
                    ? null
                    : LocalDate.parse(beforeRow.get("shipping_bill_date").toString()));
            String updatedShipPort = notBlank(request.shippingPortCode())
                ? request.shippingPortCode().trim().toUpperCase(Locale.ROOT)
                : (String) beforeRow.get("shipping_port_code");
            String updatedOrigInvNo = notBlank(request.originalInvoiceNo())
                ? request.originalInvoiceNo().trim()
                : (String) beforeRow.get("original_invoice_no");
            LocalDate updatedOrigInvDate = request.originalInvoiceDate() != null
                ? request.originalInvoiceDate()
                : (beforeRow.get("original_invoice_date") == null
                    ? null
                    : LocalDate.parse(beforeRow.get("original_invoice_date").toString()));
            String updatedCdnReason = notBlank(request.cdnReasonCode())
                ? request.cdnReasonCode().trim()
                : (String) beforeRow.get("cdn_reason_code");

            String validatedHsn = null;
            if (notBlank(request.hsnSacCode())) {
                String candidateHsn = request.hsnSacCode().trim();
                if (!isValidHsnCode(candidateHsn, rulePack.validHsnDigitLengths())) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-TAX-INVALID-HSN",
                        "Invalid HSN/SAC Code",
                        "HSN/SAC code '" + candidateHsn + "' must contain 4, 6, or 8 digits."
                    );
                }
                validatedHsn = candidateHsn;
            }

            BigDecimal resolvedGstRate = null;
            if (notBlank(request.gstRatePct())) {
                resolvedGstRate = ExactMoneyValidator.parseAndValidateBoundedDecimal(
                    request.gstRatePct(),
                    6,
                    BigDecimal.ZERO,
                    HUNDRED,
                    false,
                    "gstRatePct"
                );
            }
            BigDecimal resolvedCessRate = null;
            if (notBlank(request.cessRatePct())) {
                resolvedCessRate = ExactMoneyValidator.parseAndValidateBoundedDecimal(
                    request.cessRatePct(),
                    6,
                    BigDecimal.ZERO,
                    new BigDecimal("500"),
                    false,
                    "cessRatePct"
                );
            }

            // 1. Update unclassified Duties & Taxes ledgers when dutyLedgerTaxHeads supplied
            if (request.dutyLedgerTaxHeads() != null && !request.dutyLedgerTaxHeads().isEmpty()) {
                for (Map.Entry<UUID, String> e : request.dutyLedgerTaxHeads().entrySet()) {
                    if (e.getKey() == null || !notBlank(e.getValue())) {
                        continue;
                    }
                    String head = e.getValue().trim().toUpperCase(Locale.ROOT);
                    if ("SGST".equals(head) || "UTGST".equals(head)) {
                        head = "SGST_UTGST";
                    }
                    if (!VALID_GST_DUTY_HEADS.contains(head)) {
                        throw new MoneyCraftException(
                            HttpStatus.UNPROCESSABLE_ENTITY,
                            "MC-TAX-INVALID-DUTY-HEAD",
                            "Invalid GST Duty Head",
                            "Duty head must be one of CGST, SGST_UTGST, IGST, or CESS."
                        );
                    }
                    businessJdbcTemplate.update(
                        """
                        UPDATE mc_ledger
                           SET tax_type = 'GST',
                               duty_head = ?,
                               version_no = version_no + 1,
                               updated_at = clock_timestamp()
                         WHERE company_id = ? AND id = ?
                        """,
                        head,
                        companyId,
                        e.getKey()
                    );
                }
            }

            // 2. Optionally propagate corrected GSTIN to party ledger master
            UUID partyLedgerId = (UUID) beforeRow.get("party_ledger_id");
            if (Boolean.TRUE.equals(request.updatePartyMaster()) && partyLedgerId != null && validatedGstin != null) {
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_ledger
                       SET gstin = ?,
                           state_code = COALESCE(?, state_code),
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE company_id = ? AND id = ?
                    """,
                    validatedGstin,
                    updatedPartyState,
                    companyId,
                    partyLedgerId
                );
            }

            // 3. Persist corrected statutory header metadata on mc_journal & bump version
            long priorVersion = ((Number) beforeRow.get("version_no")).longValue();
            long nextVersion = priorVersion + 1L;
            long masterSeqId = beforeRow.get("master_seq_id") == null
                ? 1L
                : ((Number) beforeRow.get("master_seq_id")).longValue();
            long nextAlterId = (beforeRow.get("alter_id") == null
                ? 1L
                : ((Number) beforeRow.get("alter_id")).longValue()) + 1L;

            businessJdbcTemplate.update(
                """
                UPDATE mc_journal
                   SET party_gstin = ?,
                       party_state_code = ?,
                       place_of_supply_state = ?,
                       export_type = ?,
                       shipping_bill_no = ?,
                       shipping_bill_date = ?,
                       shipping_port_code = ?,
                       original_invoice_no = ?,
                       original_invoice_date = ?,
                       cdn_reason_code = ?,
                       alter_id = ?,
                       version_no = ?,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                validatedGstin,
                updatedPartyState,
                updatedPos,
                updatedExportType,
                updatedShipNo,
                updatedShipDate,
                updatedShipPort,
                updatedOrigInvNo,
                updatedOrigInvDate,
                updatedCdnReason,
                nextAlterId,
                nextVersion,
                companyId,
                voucherId
            );

            String remarks = notBlank(request.resolutionRemarks())
                ? request.resolutionRemarks().trim()
                : "Inline GST uncertain transaction resolved";
            if (remarks.length() > 255) {
                remarks = remarks.substring(0, 255);
            }

            // Clear override flag on mc_journal_line; apply resolved rate override if explicitly provided
            if (resolvedGstRate != null) {
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_journal_line
                       SET rate_pct = ?,
                           is_gst_overridden = false,
                           gst_override_reason = ?
                     WHERE company_id = ? AND journal_id = ?
                       AND upper(COALESCE(line_role, '')) NOT IN ('PARTY', 'TAX', 'ROUND_OFF')
                    """,
                    resolvedGstRate,
                    remarks,
                    companyId,
                    voucherId
                );
            } else {
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_journal_line
                       SET is_gst_overridden = false,
                           gst_override_reason = ?
                     WHERE company_id = ? AND journal_id = ? AND is_gst_overridden = true
                    """,
                    remarks,
                    companyId,
                    voucherId
                );
            }

            // 4. Cleanly recompute mc_tax_allocation (preserving mc_tds_deduction)
            businessJdbcTemplate.update(
                "DELETE FROM mc_tax_allocation WHERE company_id = ? AND journal_id = ?",
                companyId,
                voucherId
            );
            recomputeGstAllocationsOnly(companyId, voucherId);

            // Apply explicit HSN/cess resolution on freshly computed mc_tax_allocation rows & clear uncertain flags
            if (validatedHsn != null) {
                String resolvedUqc = resolveUqcForPersistence(validatedHsn, null, rulePack);
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_tax_allocation
                       SET hsn_sac_code = ?,
                           gst_uqc_code = CASE WHEN ? = 'NA' THEN 'NA' ELSE gst_uqc_code END
                     WHERE company_id = ? AND journal_id = ?
                    """,
                    validatedHsn,
                    resolvedUqc,
                    companyId,
                    voucherId
                );
            }
            if (resolvedCessRate != null) {
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_tax_allocation
                       SET cess_rate_pct = ?,
                           cess_amount = round(assessable_value * ? / 100.0, ?)
                                       + round(billed_qty * cess_per_unit, ?)
                     WHERE company_id = ? AND journal_id = ?
                    """,
                    resolvedCessRate,
                    resolvedCessRate,
                    scale,
                    scale,
                    companyId,
                    voucherId
                );
            }

            businessJdbcTemplate.update(
                """
                UPDATE mc_tax_allocation
                   SET is_uncertain_transaction = false,
                       uncertain_reason_code = NULL,
                       conflict_accepted_by = ?,
                       conflict_accepted_at = clock_timestamp(),
                       conflict_accepted_reason = ?
                 WHERE company_id = ? AND journal_id = ?
                """,
                actor.principalId(),
                remarks,
                companyId,
                voucherId
            );

            VoucherTaxAmounts amounts = loadVoucherTaxAmounts(companyId, voucherId, scale);

            if (editLogSnapshotService != null) {
                Map<String, Object> beforeSnap = new LinkedHashMap<>();
                beforeSnap.put("partyGstin", beforeRow.get("party_gstin"));
                beforeSnap.put("placeOfSupplyState", beforeRow.get("place_of_supply_state"));
                beforeSnap.put("exportType", beforeRow.get("export_type"));
                beforeSnap.put("shippingBillNo", beforeRow.get("shipping_bill_no"));
                beforeSnap.put("shippingPortCode", beforeRow.get("shipping_port_code"));
                beforeSnap.put("originalInvoiceNo", beforeRow.get("original_invoice_no"));
                beforeSnap.put("cdnReasonCode", beforeRow.get("cdn_reason_code"));

                Map<String, Object> afterSnap = new LinkedHashMap<>();
                afterSnap.put("partyGstin", validatedGstin);
                afterSnap.put("placeOfSupplyState", updatedPos);
                afterSnap.put("exportType", updatedExportType);
                afterSnap.put("shippingBillNo", updatedShipNo);
                afterSnap.put("shippingPortCode", updatedShipPort);
                afterSnap.put("originalInvoiceNo", updatedOrigInvNo);
                afterSnap.put("cdnReasonCode", updatedCdnReason);
                afterSnap.put("resolvedHsnSacCode", validatedHsn);
                afterSnap.put("resolvedGstRatePct", resolvedGstRate == null ? null : resolvedGstRate.toPlainString());
                afterSnap.put("taxableAmount", ExactMoneyValidator.formatExactScale(amounts.taxable(), scale));
                afterSnap.put("computedTaxAmount", ExactMoneyValidator.formatExactScale(amounts.computedTax(), scale));

                editLogSnapshotService.recordVersion(
                    companyId,
                    "VOUCHER",
                    voucherId,
                    masterSeqId,
                    nextAlterId,
                    nextVersion,
                    "ALTER",
                    actor.principalId(),
                    actor.username(),
                    (String) beforeRow.get("voucher_number"),
                    vDate,
                    beforeSnap,
                    afterSnap
                );
            }

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "GST_UNCERTAIN_RESOLVE",
                "VOUCHER",
                voucherId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "remarks", remarks,
                    "taxableAmount", ExactMoneyValidator.formatExactScale(amounts.taxable(), scale),
                    "computedTaxAmount", ExactMoneyValidator.formatExactScale(amounts.computedTax(), scale)
                )
            );

            return new StatutoryDtos.UncertainTransactionDto(
                voucherId,
                vDate,
                (String) beforeRow.get("voucher_type_name"),
                (String) beforeRow.get("voucher_number"),
                (String) beforeRow.get("party_name"),
                validatedGstin,
                "RESOLVED",
                "RESOLVED",
                remarks,
                ExactMoneyValidator.formatExactScale(amounts.taxable(), scale),
                ExactMoneyValidator.formatExactScale(amounts.computedTax(), scale),
                ExactMoneyValidator.formatExactScale(amounts.bookedTax(), scale),
                ExactMoneyValidator.formatExactScale(amounts.difference(), scale),
                true,
                actor.principalId(),
                remarks
            );
        });
    }

    public StatutoryDtos.UncertainTransactionDto acceptUncertainConflict(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID voucherId,
        StatutoryDtos.AcceptGstConflictRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        String reason = request == null || request.reason() == null ? "" : request.reason().trim();
        if (reason.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-TAX-CONFLICT-REASON-REQUIRED",
                "Conflict Acceptance Reason Required",
                "A non-empty reason is required to accept a GST conflict."
            );
        }
        String trimmedReason = reason.length() <= 255 ? reason : reason.substring(0, 255);

        return businessTxTemplate.execute(tx -> {
            int scale = sequenceHelper.readCompanyCurrencyMeta(companyId).currencyScale();
            List<Map<String, Object>> jRows = businessJdbcTemplate.queryForList(
                """
                SELECT j.voucher_date, COALESCE(j.voucher_number, '') AS voucher_number,
                       j.party_gstin, j.company_gstin_id, vt.name AS voucher_type_name,
                       COALESCE(pl.name, '') AS party_name
                  FROM mc_journal j
                  JOIN mc_voucher_type vt
                    ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
                  LEFT JOIN mc_ledger pl
                    ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
                 WHERE j.company_id = ? AND j.id = ?
                 FOR UPDATE OF j
                """,
                companyId,
                voucherId
            );
            if (jRows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-ACC-VOUCHER-NOT-FOUND",
                    "Voucher Not Found",
                    "Voucher " + voucherId + " does not exist."
                );
            }
            Map<String, Object> jRow = jRows.getFirst();
            String partyGstin = (String) jRow.get("party_gstin");
            if (notBlank(partyGstin) && !isValidGstinWithMod36(partyGstin)) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-TAX-INVALID-GSTIN",
                    "Portal-Fatal GSTIN Checksum Cannot Be Accepted As-Is",
                    "Party GSTIN '" + partyGstin + "' fails ISO-7064 Mod-36 checksum validation. "
                        + "Use inline Resolve to correct the GSTIN or clear it for B2C filing."
                );
            }

            ensurePrincipalProjected(actor);

            // Cleanly update existing mc_tax_allocation rows with conflict_accepted_at;
            // NEVER insert synthetic 0.00 mc_tax_allocation rows!
            businessJdbcTemplate.update(
                """
                UPDATE mc_tax_allocation
                   SET is_uncertain_transaction = false,
                       conflict_accepted_by = ?,
                       conflict_accepted_at = clock_timestamp(),
                       conflict_accepted_reason = ?
                 WHERE company_id = ? AND journal_id = ?
                """,
                actor.principalId(),
                trimmedReason,
                companyId,
                voucherId
            );

            businessJdbcTemplate.update(
                """
                UPDATE mc_journal_line
                   SET is_gst_overridden = false,
                       gst_override_reason = ?
                 WHERE company_id = ? AND journal_id = ? AND is_gst_overridden = true
                """,
                trimmedReason,
                companyId,
                voucherId
            );

            LocalDate vDate = LocalDate.parse(jRow.get("voucher_date").toString());

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "GST_CONFLICT_ACCEPT",
                "VOUCHER",
                voucherId.toString(),
                "SUCCESS",
                null,
                Map.of("reason", trimmedReason)
            );

            VoucherTaxAmounts amounts = loadVoucherTaxAmounts(companyId, voucherId, scale);
            return new StatutoryDtos.UncertainTransactionDto(
                voucherId,
                vDate,
                (String) jRow.get("voucher_type_name"),
                (String) jRow.get("voucher_number"),
                (String) jRow.get("party_name"),
                partyGstin,
                "ACCEPTED",
                "ACCEPTED",
                trimmedReason,
                ExactMoneyValidator.formatExactScale(amounts.taxable(), scale),
                ExactMoneyValidator.formatExactScale(amounts.computedTax(), scale),
                ExactMoneyValidator.formatExactScale(amounts.bookedTax(), scale),
                ExactMoneyValidator.formatExactScale(amounts.difference(), scale),
                true,
                actor.principalId(),
                trimmedReason
            );
        });
    }

    private void recomputeGstAllocationsOnly(UUID companyId, UUID journalId) {
        List<StoredJournalHeader> headers = businessJdbcTemplate.query(
            """
            SELECT j.id, j.voucher_date, j.effective_date, j.status, j.posting_nature,
                   j.is_post_dated,
                   j.party_ledger_id, j.accounting_ledger_id, j.place_of_supply_state,
                   j.company_gstin_id, j.party_gstin, j.party_state_code,
                   j.is_reverse_charge, j.export_type, j.shipping_bill_no, j.shipping_bill_date,
                   j.shipping_port_code, j.original_invoice_no, j.original_invoice_date,
                   j.cdn_reason_code, j.reversal_of_journal_id,
                   vt.base_category, c.currency_scale
              FROM mc_journal j
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              JOIN mc_company c
                ON c.id = j.company_id
             WHERE j.company_id = ? AND j.id = ?
            """,
            this::mapStoredHeader,
            companyId,
            journalId
        );
        if (headers.isEmpty()) {
            return;
        }
        StoredJournalHeader hdr = headers.getFirst();
        if (!"POSTED".equals(hdr.status())
            || !"NORMAL".equals(hdr.postingNature())
            || hdr.isPostDated()
            || hdr.reversalOfJournalId() != null) {
            return;
        }
        StatRulePackAndGstMasterService.RulePackConfig rulePack =
            rulePackAndGstMasterService.loadActiveRulePack(hdr.effectiveDate());
        StatRulePackAndGstMasterService.GstRegContext gstReg =
            rulePackAndGstMasterService.resolveRegistrationOrCompanyFallback(
                companyId,
                hdr.companyGstinId(),
                hdr.effectiveDate()
            );
        List<StoredJournalLine> lines = loadStoredJournalLines(companyId, journalId);
        List<StoredInvLine> invLines = loadStoredInvLines(companyId, journalId);

        Set<UUID> allLedgerIds = new LinkedHashSet<>();
        if (hdr.partyLedgerId() != null) {
            allLedgerIds.add(hdr.partyLedgerId());
        }
        if (hdr.accountingLedgerId() != null) {
            allLedgerIds.add(hdr.accountingLedgerId());
        }
        for (StoredJournalLine jl : lines) {
            allLedgerIds.add(jl.ledgerId());
        }
        Map<UUID, LedgerTaxMeta> ledgerMap = loadLedgerTaxMeta(companyId, allLedgerIds);
        UUID effectivePartyLedgerId = resolveEffectivePartyLedgerId(hdr.partyLedgerId(), lines, ledgerMap);
        LedgerTaxMeta partyMeta = effectivePartyLedgerId == null ? null : ledgerMap.get(effectivePartyLedgerId);

        String effectivePartyGstin = firstNonBlank(
            hdr.partyGstin(),
            partyMeta != null ? partyMeta.gstin() : null
        );
        String effectivePartyState = firstNonBlank(
            hdr.partyStateCode(),
            effectivePartyGstin != null && effectivePartyGstin.length() >= 2
                ? effectivePartyGstin.substring(0, 2)
                : null,
            partyMeta != null ? partyMeta.stateCode() : null
        );
        String companyState = firstNonBlank(gstReg.stateCode(), effectivePartyState, "33");
        boolean inwardSupply = isInwardGstVoucher(hdr.baseCategory(), hdr.isReverseCharge());
        String effectivePosState = inwardSupply
            ? firstNonBlank(hdr.placeOfSupplyState(), companyState)
            : firstNonBlank(hdr.placeOfSupplyState(), effectivePartyState, companyState);
        String supplierOriginState = inwardSupply
            ? firstNonBlank(effectivePartyState, companyState)
            : companyState;
        UUID resolvedCompanyGstinId = hdr.companyGstinId() != null ? hdr.companyGstinId() : gstReg.id();

        persistGstAllocationsIfApplicable(
            companyId,
            journalId,
            hdr,
            lines,
            invLines,
            ledgerMap,
            partyMeta,
            effectivePartyGstin,
            supplierOriginState,
            effectivePosState,
            resolvedCompanyGstinId,
            gstReg,
            rulePack
        );
    }

    private VoucherTaxAmounts loadVoucherTaxAmounts(UUID companyId, UUID voucherId, int scale) {
        List<VoucherTaxAmounts> rows = businessJdbcTemplate.query(
            """
            SELECT COALESCE((
                       SELECT SUM(ta.assessable_value)
                         FROM mc_tax_allocation ta
                        WHERE ta.company_id = j.company_id AND ta.journal_id = j.id
                   ), 0::numeric) AS computed_taxable,
                   COALESCE((
                       SELECT SUM(ta.cgst_amount + ta.sgst_utgst_amount + ta.igst_amount + ta.cess_amount)
                         FROM mc_tax_allocation ta
                        WHERE ta.company_id = j.company_id AND ta.journal_id = j.id
                   ), 0::numeric) AS computed_tax,
                   COALESCE((
                       SELECT SUM(jl.amount)
                         FROM mc_journal_line jl
                         JOIN mc_ledger l
                           ON l.company_id = jl.company_id AND l.id = jl.ledger_id
                         LEFT JOIN mc_account_group g
                           ON g.company_id = l.company_id AND g.id = l.group_id
                        WHERE jl.company_id = j.company_id
                          AND jl.journal_id = j.id
                          AND (l.tax_type = 'GST' OR lower(COALESCE(g.name, '')) = 'duties & taxes')
                   ), 0::numeric) AS booked_tax
              FROM mc_journal j
             WHERE j.company_id = ? AND j.id = ?
            """,
            (rs, rowNum) -> {
                BigDecimal taxable = rs.getBigDecimal("computed_taxable").setScale(scale, RoundingMode.HALF_UP);
                BigDecimal compTax = rs.getBigDecimal("computed_tax").setScale(scale, RoundingMode.HALF_UP);
                BigDecimal bookTax = rs.getBigDecimal("booked_tax").setScale(scale, RoundingMode.HALF_UP);
                return new VoucherTaxAmounts(taxable, compTax, bookTax, bookTax.subtract(compTax).abs());
            },
            companyId,
            voucherId
        );
        if (rows.isEmpty()) {
            BigDecimal z = BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY);
            return new VoucherTaxAmounts(z, z, z, z);
        }
        return rows.getFirst();
    }

    private record VoucherTaxAmounts(
        BigDecimal taxable,
        BigDecimal computedTax,
        BigDecimal bookedTax,
        BigDecimal difference
    ) {
    }

    // -------------------------------------------------------------------------
    // Core 6-Tier GST Inheritance, Tobacco MRP & Slab Rounding Implementation
    // -------------------------------------------------------------------------

    private void persistGstAllocationsIfApplicable(
        UUID companyId,
        UUID journalId,
        StoredJournalHeader hdr,
        List<StoredJournalLine> lines,
        List<StoredInvLine> invLines,
        Map<UUID, LedgerTaxMeta> ledgerMap,
        LedgerTaxMeta partyMeta,
        String effectivePartyGstin,
        String companyState,
        String posState,
        UUID resolvedCompanyGstinId,
        StatRulePackAndGstMasterService.GstRegContext gstReg,
        StatRulePackAndGstMasterService.RulePackConfig rulePack
    ) {
        boolean isPrimaryGstVoucher = GST_VOUCHER_CATEGORIES.contains(hdr.baseCategory());
        boolean hasBookedGstDutyLine = lines.stream().anyMatch(jl -> {
            LedgerTaxMeta lm = ledgerMap.get(jl.ledgerId());
            return lm != null && "GST".equals(lm.taxType());
        });
        if (!isPrimaryGstVoucher && !hdr.isReverseCharge() && !hasBookedGstDutyLine) {
            return;
        }

        Set<UUID> itemIds = new LinkedHashSet<>();
        for (StoredInvLine il : invLines) {
            itemIds.add(il.stockItemId());
        }
        Map<UUID, StockItemTaxMeta> itemMap = loadStockItemTaxMeta(companyId, itemIds);
        Map<UUID, GroupTaxMeta> accountGroupMap = loadAllAccountGroupTaxMeta(companyId);
        Map<UUID, StockGroupTaxMeta> stockGroupMap = loadAllStockGroupTaxMeta(companyId);

        String exportType = resolveEffectiveExportType(hdr.exportType(), partyMeta);

        List<CandidateTaxableUnit> units = buildStoredTaxableUnits(
            hdr,
            lines,
            invLines,
            ledgerMap,
            itemMap,
            accountGroupMap,
            stockGroupMap,
            gstReg,
            rulePack,
            companyState,
            posState,
            exportType
        );
        if (units.isEmpty()) {
            return;
        }

        ComputedVoucherGstResult computed = apportionAndRoundSlabs(units, hdr.currencyScale(), rulePack);

        // Sum booked GST duty lines on voucher
        BigDecimal bookedCgst = BigDecimal.ZERO;
        BigDecimal bookedSgst = BigDecimal.ZERO;
        BigDecimal bookedIgst = BigDecimal.ZERO;
        BigDecimal bookedCess = BigDecimal.ZERO;
        boolean explicitLineOverride = false;
        for (StoredJournalLine jl : lines) {
            if (jl.isGstOverridden()) {
                explicitLineOverride = true;
            }
            LedgerTaxMeta lm = ledgerMap.get(jl.ledgerId());
            if (lm != null && "GST".equals(lm.taxType())) {
                String dh = lm.dutyHead() == null ? "" : lm.dutyHead();
                switch (dh) {
                    case "CGST" -> bookedCgst = bookedCgst.add(jl.amount());
                    case "SGST_UTGST" -> bookedSgst = bookedSgst.add(jl.amount());
                    case "IGST" -> bookedIgst = bookedIgst.add(jl.amount());
                    case "CESS" -> bookedCess = bookedCess.add(jl.amount());
                    default -> {
                    }
                }
            }
        }
        BigDecimal bookedTotalTax = bookedCgst.add(bookedSgst).add(bookedIgst).add(bookedCess);

        boolean hasExemptOrZeroTaxUnit = isPrimaryGstVoucher
            && gstReg.gstin() != null
            && !gstReg.gstin().isBlank()
            && computed.lines().stream().anyMatch(cl -> isZeroTaxSupply(cl.supplyNature()));

        boolean hasAnyGstActivity = computed.totalTax().signum() > 0
            || bookedTotalTax.signum() > 0
            || explicitLineOverride
            || hdr.isReverseCharge()
            || hasExemptOrZeroTaxUnit
            || (gstReg.gstin() != null && !gstReg.gstin().isBlank() && effectivePartyGstin != null);

        if (!hasAnyGstActivity) {
            return;
        }

        // Evaluate uncertain transaction flags (priority: Mod-36 GSTIN -> Missing GSTIN -> POS -> Tax Mismatch/Override)
        String voucherLevelUncertainCode = null;
        if (notBlank(effectivePartyGstin) && !isValidGstinWithMod36(effectivePartyGstin)) {
            voucherLevelUncertainCode = "INVALID_GSTIN_CHECKSUM";
        }
        if (voucherLevelUncertainCode == null
            && partyMeta != null
            && REGISTERED_PARTY_TYPES.contains(partyMeta.partyRegistrationType())
            && !notBlank(effectivePartyGstin)) {
            voucherLevelUncertainCode = "MISSING_PARTY_GSTIN";
        }
        if (voucherLevelUncertainCode == null
            && !hdr.isReverseCharge()
            && notBlank(companyState)
            && notBlank(posState)) {
            boolean isIntra = companyState.equals(posState);
            boolean bookedIntraOnly = (bookedCgst.signum() > 0 || bookedSgst.signum() > 0)
                && bookedIgst.signum() == 0;
            boolean bookedInterOnly = bookedIgst.signum() > 0
                && bookedCgst.signum() == 0
                && bookedSgst.signum() == 0;
            if ((isIntra && bookedInterOnly) || (!isIntra && bookedIntraOnly)) {
                voucherLevelUncertainCode = "POS_MISMATCH";
            }
        }
        if (voucherLevelUncertainCode == null && !hdr.isReverseCharge()) {
            boolean headMismatch = bookedCgst.subtract(computed.totalCgst()).abs().compareTo(ONE_PAISA) >= 0
                || bookedSgst.subtract(computed.totalSgst()).abs().compareTo(ONE_PAISA) >= 0
                || bookedIgst.subtract(computed.totalIgst()).abs().compareTo(ONE_PAISA) >= 0
                || bookedCess.subtract(computed.totalCess()).abs().compareTo(ONE_PAISA) >= 0;
            if (headMismatch) {
                voucherLevelUncertainCode = "TAX_AMOUNT_MISMATCH";
            } else if (explicitLineOverride) {
                voucherLevelUncertainCode = "VOUCHER_LINE_OVERRIDE";
            }
        }

        boolean isInwardForItc = isVoucherInwardForItc(hdr.baseCategory(), hdr.isReverseCharge(), lines, ledgerMap);
        String filingPeriod = FILING_PERIOD_FMT.format(hdr.effectiveDate());

        for (ComputedTaxLine cl : computed.lines()) {
            String lineReason = voucherLevelUncertainCode;
            if (lineReason == null && "VOUCHER_LINE_OVERRIDE".equals(cl.rateSourceLevel()) && explicitLineOverride) {
                lineReason = "VOUCHER_LINE_OVERRIDE";
            }
            if (lineReason == null && cl.gstRatePct().signum() > 0) {
                if (!isValidHsnCode(cl.hsnSacCode(), rulePack.validHsnDigitLengths())) {
                    lineReason = "INVALID_HSN_LENGTH";
                }
            }
            boolean isUncertain = lineReason != null;
            String itcEligibility = resolveItcEligibility(isInwardForItc, cl, ledgerMap, accountGroupMap);

            BigDecimal halfRate = cl.gstRatePct().divide(TWO, 6, RoundingMode.HALF_UP);
            BigDecimal cgstRate = cl.cgstAmount().signum() > 0 || isIntraSupply(cl.supplyNature(), companyState, posState)
                ? (isZeroTaxSupply(cl.supplyNature()) ? BigDecimal.ZERO : halfRate)
                : BigDecimal.ZERO;
            BigDecimal sgstRate = cgstRate;
            BigDecimal igstRate = (cgstRate.signum() == 0 && !isZeroTaxSupply(cl.supplyNature()))
                ? cl.gstRatePct()
                : BigDecimal.ZERO;

            String uqcToPersist = resolveUqcForPersistence(cl.hsnSacCode(), cl.uqcCode(), rulePack);

            businessJdbcTemplate.update(
                """
                INSERT INTO mc_tax_allocation (
                    id, company_id, journal_id, journal_line_id, inventory_allocation_id,
                    gst_registration_id, stat_rule_pack_id, rate_source_level, supply_nature,
                    hsn_sac_code, gst_uqc_code, billed_qty,
                    commercial_taxable_value, apportioned_expense_value, deemed_mrp_taxable_value,
                    assessable_value,
                    cgst_rate_pct, cgst_amount, sgst_utgst_rate_pct, sgst_utgst_amount,
                    igst_rate_pct, igst_amount, cess_rate_pct, cess_per_unit, cess_amount,
                    is_rcm, itc_eligibility, is_uncertain_transaction, uncertain_reason_code,
                    effective_filing_period
                ) VALUES (
                    ?, ?, ?, NULL, NULL,
                    ?, ?, ?, ?,
                    ?, ?, ?,
                    ?, ?, ?,
                    ?,
                    ?, ?, ?, ?,
                    ?, ?, ?, ?, ?,
                    ?, ?, ?, ?,
                    ?
                )
                """,
                UUID.randomUUID(),
                companyId,
                journalId,
                resolvedCompanyGstinId,
                rulePack.id(),
                cl.rateSourceLevel(),
                normalizeDbSupplyNature(cl.supplyNature()),
                cl.hsnSacCode(),
                uqcToPersist,
                cl.billedQty(),
                cl.commercialTaxableValue(),
                cl.apportionedExpenseValue(),
                cl.deemedMrpTaxableValue(),
                cl.assessableValue(),
                cgstRate,
                cl.cgstAmount(),
                sgstRate,
                cl.sgstAmount(),
                igstRate,
                cl.igstAmount(),
                cl.cessRatePct(),
                cl.cessPerUnit(),
                cl.cessAmount(),
                hdr.isReverseCharge(),
                itcEligibility,
                isUncertain,
                lineReason,
                filingPeriod
            );
        }
    }

    private void persistTdsDeductionsIfApplicable(
        UUID companyId,
        UUID journalId,
        StoredJournalHeader hdr,
        List<StoredJournalLine> lines,
        Map<UUID, LedgerTaxMeta> ledgerMap,
        UUID effectivePartyLedgerId,
        StatRulePackAndGstMasterService.RulePackConfig rulePack
    ) {
        List<StoredJournalLine> tdsLines = lines.stream()
            .filter(jl -> "CR".equals(jl.side()))
            .filter(jl -> {
                LedgerTaxMeta lm = ledgerMap.get(jl.ledgerId());
                return lm != null && ("TDS".equals(lm.taxType()) || "TCS".equals(lm.taxType())
                    || "TDS_SEC".equals(lm.dutyHead()) || "TCS_SEC".equals(lm.dutyHead()));
            })
            .toList();
        if (tdsLines.isEmpty() || effectivePartyLedgerId == null) {
            return;
        }

        LedgerTaxMeta partyMeta = ledgerMap.get(effectivePartyLedgerId);
        List<TdsNatureRow> companyNatures = loadTdsNatureRows(companyId);
        if (companyNatures.isEmpty()) {
            return;
        }

        BigDecimal grossDrExpense = BigDecimal.ZERO;
        BigDecimal grossCrSalesTaxable = BigDecimal.ZERO;
        String commercialTdsCode = null;
        for (StoredJournalLine jl : lines) {
            LedgerTaxMeta lm = ledgerMap.get(jl.ledgerId());
            if (lm == null) {
                continue;
            }
            boolean isTaxLedger = "GST".equals(lm.taxType())
                || "TDS".equals(lm.taxType())
                || "TCS".equals(lm.taxType())
                || "TDS_SEC".equals(lm.dutyHead())
                || "TCS_SEC".equals(lm.dutyHead())
                || "TAX".equalsIgnoreCase(jl.lineRole());
            boolean isPartyOrRoundOff = jl.ledgerId().equals(effectivePartyLedgerId)
                || "PARTY".equalsIgnoreCase(jl.lineRole())
                || "ROUND_OFF".equalsIgnoreCase(jl.lineRole());
            if (!isTaxLedger && !isPartyOrRoundOff) {
                if ("DR".equals(jl.side())) {
                    grossDrExpense = grossDrExpense.add(jl.amount());
                } else if ("CR".equals(jl.side())) {
                    grossCrSalesTaxable = grossCrSalesTaxable.add(jl.amount());
                }
                if (commercialTdsCode == null && notBlank(lm.tdsNatureCode())) {
                    commercialTdsCode = lm.tdsNatureCode();
                }
            }
        }

        boolean hasValidPan = partyMeta != null
            && partyMeta.hasPanSiv()
            && (partyMeta.panPlainMasked() == null
                || partyMeta.panPlainMasked().isBlank()
                || MASKED_PAN_PATTERN.matcher(partyMeta.panPlainMasked().trim().toUpperCase(Locale.ROOT)).matches());
        String activeLowerCert = resolveActiveLowerCert(partyMeta, hdr.effectiveDate());
        BigDecimal activeLowerRatePct = activeLowerCert != null && partyMeta != null
            ? partyMeta.lowerTdsRatePct()
            : null;
        boolean isIndividualOrHuf = partyMeta != null
            && partyMeta.tdsDeducteeType() != null
            && (partyMeta.tdsDeducteeType().toUpperCase(Locale.ROOT).contains("INDIVIDUAL")
                || partyMeta.tdsDeducteeType().toUpperCase(Locale.ROOT).contains("HUF"));

        for (StoredJournalLine tdsLine : tdsLines) {
            LedgerTaxMeta tdsLedgerMeta = ledgerMap.get(tdsLine.ledgerId());
            boolean lineIsTcsLedger = tdsLedgerMeta != null
                && ("TCS".equals(tdsLedgerMeta.taxType()) || "TCS_SEC".equals(tdsLedgerMeta.dutyHead()));
            String desiredSection = firstNonBlank(
                tdsLedgerMeta != null ? tdsLedgerMeta.tdsNatureCode() : null,
                partyMeta != null ? partyMeta.tdsNatureCode() : null,
                commercialTdsCode,
                inferSectionFromName(tdsLedgerMeta != null ? tdsLedgerMeta.name() : "")
            );
            TdsNatureRow nature = matchTdsNature(companyNatures, desiredSection);
            boolean isTcs = nature.isTcs() || lineIsTcsLedger;

            // TCS base is qualifying taxable sales consideration (CR commercial lines excluding GST/TCS/Party),
            // never DR Sundry Debtor gross inclusive of GST + TCS.
            BigDecimal grossBase = isTcs
                ? (grossCrSalesTaxable.signum() > 0 ? grossCrSalesTaxable : grossDrExpense)
                : grossDrExpense;
            if (grossBase.signum() <= 0) {
                continue;
            }

            BigDecimal priorFyGross = queryPriorFyPartyNatureGross(
                companyId,
                effectivePartyLedgerId,
                nature.id(),
                hdr.effectiveDate(),
                journalId
            );
            BigDecimal normalRate = isIndividualOrHuf
                ? nature.rateIndividualHufPct()
                : nature.rateOtherPct();
            BigDecimal noPanRate = nature.noPanRatePct() != null && nature.noPanRatePct().signum() > 0
                ? nature.noPanRatePct()
                : rulePack.defaultNoPanRatePct();

            TdsEvaluation eval = evaluateTdsDeduction(
                grossBase,
                priorFyGross,
                nature.singleBillThreshold(),
                nature.annualAggregateThreshold(),
                normalRate,
                noPanRate,
                hasValidPan,
                activeLowerCert,
                activeLowerRatePct,
                tdsLine.amount(),
                tdsLine.ratePct(),
                isTcs,
                hdr.currencyScale()
            );

            // If below threshold AND user booked 0 tax on the TDS line, skip deduction row (no tax applicable)
            if (!eval.thresholdExceeded() && tdsLine.amount().signum() == 0) {
                continue;
            }

            BigDecimal persistedTaxAmount = tdsLine.amount().signum() > 0
                ? tdsLine.amount()
                : eval.computedTaxAmount();

            businessJdbcTemplate.update(
                """
                INSERT INTO mc_tds_deduction (
                    id, company_id, journal_id, journal_line_id,
                    party_ledger_id, tds_ledger_id, tds_nature_id, challan_id,
                    deduction_date, gross_credited_amount, applied_rate_pct,
                    is_no_pan_higher_rate, lower_deduction_cert_no, deduction_reason_code,
                    tds_amount, surcharge_amount, cess_amount, total_tax_deducted
                ) VALUES (
                    ?, ?, ?, NULL,
                    ?, ?, ?, NULL,
                    ?, ?, ?,
                    ?, ?, ?,
                    ?, 0, 0, ?
                )
                """,
                UUID.randomUUID(),
                companyId,
                journalId,
                effectivePartyLedgerId,
                tdsLine.ledgerId(),
                nature.id(),
                hdr.effectiveDate(),
                grossBase,
                eval.appliedRatePct(),
                eval.isNoPanHigherRate(),
                activeLowerCert,
                eval.deductionReasonCode(),
                persistedTaxAmount,
                persistedTaxAmount
            );
        }
    }

    /**
     * Pure exact-decimal TDS/TCS threshold, Sec 197 lower/NIL deduction, and Sec 206AA evaluator.
     */
    public static TdsEvaluation evaluateTdsDeduction(
        BigDecimal grossAmount,
        BigDecimal priorFyCumulativeGross,
        BigDecimal singleBillThreshold,
        BigDecimal annualAggregateThreshold,
        BigDecimal normalRatePct,
        BigDecimal noPanRatePct,
        boolean hasValidPan,
        String activeLowerCertNo,
        BigDecimal activeLowerRatePct,
        BigDecimal bookedTaxAmount,
        BigDecimal explicitLineRatePct,
        boolean isTcs,
        int scale
    ) {
        BigDecimal gross = grossAmount == null ? BigDecimal.ZERO : grossAmount;
        BigDecimal prior = priorFyCumulativeGross == null ? BigDecimal.ZERO : priorFyCumulativeGross;
        BigDecimal singleThr = singleBillThreshold == null ? BigDecimal.ZERO : singleBillThreshold;
        BigDecimal annualThr = annualAggregateThreshold == null ? BigDecimal.ZERO : annualAggregateThreshold;
        BigDecimal normRate = normalRatePct == null ? BigDecimal.ZERO : normalRatePct;
        BigDecimal floor206aa = (noPanRatePct == null || noPanRatePct.signum() <= 0)
            ? new BigDecimal("20.00")
            : noPanRatePct;

        BigDecimal cumulative = prior.add(gross);
        boolean hasSingle = singleThr.signum() > 0;
        boolean hasAnnual = annualThr.signum() > 0;
        boolean thresholdExceeded;
        if (!hasSingle && !hasAnnual) {
            thresholdExceeded = true;
        } else {
            boolean singleCrossed = hasSingle && gross.compareTo(singleThr) > 0;
            boolean annualCrossed = hasAnnual && cumulative.compareTo(annualThr) > 0;
            thresholdExceeded = singleCrossed || annualCrossed;
        }

        boolean hasLowerCert = notBlank(activeLowerCertNo) && activeLowerRatePct != null;
        if (!thresholdExceeded && (bookedTaxAmount == null || bookedTaxAmount.signum() == 0)) {
            return new TdsEvaluation(
                false,
                BigDecimal.ZERO.setScale(4, RoundingMode.UNNECESSARY),
                BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY),
                false,
                "Y",
                gross,
                cumulative
            );
        }

        BigDecimal appliedRate;
        boolean isNoPanHigherRate = false;
        String reasonCode = null;

        if (hasLowerCert) {
            appliedRate = activeLowerRatePct.setScale(4, RoundingMode.HALF_UP);
            reasonCode = activeLowerRatePct.signum() == 0 ? "B" : "A";
        } else if (!hasValidPan) {
            BigDecimal candidate = explicitLineRatePct != null
                ? explicitLineRatePct
                : (bookedTaxAmount != null && bookedTaxAmount.signum() > 0 && gross.signum() > 0
                    ? bookedTaxAmount.multiply(HUNDRED).divide(gross, 4, RoundingMode.HALF_UP)
                    : normRate);
            appliedRate = candidate.max(floor206aa).setScale(4, RoundingMode.HALF_UP);
            isNoPanHigherRate = true;
            reasonCode = "C";
        } else {
            if (explicitLineRatePct != null) {
                appliedRate = explicitLineRatePct.setScale(4, RoundingMode.HALF_UP);
            } else if (bookedTaxAmount != null && bookedTaxAmount.signum() > 0 && gross.signum() > 0) {
                appliedRate = bookedTaxAmount.multiply(HUNDRED).divide(gross, 4, RoundingMode.HALF_UP);
            } else {
                appliedRate = normRate.setScale(4, RoundingMode.HALF_UP);
            }
            if (!thresholdExceeded) {
                reasonCode = "Y";
            }
        }

        BigDecimal computedTax = gross.multiply(appliedRate).divide(HUNDRED, scale, RoundingMode.HALF_UP);
        return new TdsEvaluation(
            thresholdExceeded,
            appliedRate,
            computedTax,
            isNoPanHigherRate,
            reasonCode,
            gross,
            cumulative
        );
    }

    public record TdsEvaluation(
        boolean thresholdExceeded,
        BigDecimal appliedRatePct,
        BigDecimal computedTaxAmount,
        boolean isNoPanHigherRate,
        String deductionReasonCode,
        BigDecimal grossAmount,
        BigDecimal cumulativeFyGross
    ) {
    }

    private BigDecimal queryPriorFyPartyNatureGross(
        UUID companyId,
        UUID partyLedgerId,
        UUID tdsNatureId,
        LocalDate effectiveDate,
        UUID excludeJournalId
    ) {
        LocalDate fyStart = effectiveDate.getMonthValue() >= 4
            ? LocalDate.of(effectiveDate.getYear(), 4, 1)
            : LocalDate.of(effectiveDate.getYear() - 1, 4, 1);
        LocalDate fyEnd = fyStart.plusYears(1).minusDays(1);

        List<Map<String, Object>> fyRows = businessJdbcTemplate.queryForList(
            """
            SELECT start_date, end_date
              FROM mc_fiscal_year
             WHERE company_id = ? AND start_date <= ? AND end_date >= ?
             ORDER BY start_date DESC
             LIMIT 1
            """,
            companyId,
            effectiveDate,
            effectiveDate
        );
        if (!fyRows.isEmpty()) {
            fyStart = LocalDate.parse(fyRows.getFirst().get("start_date").toString());
            fyEnd = LocalDate.parse(fyRows.getFirst().get("end_date").toString());
        }

        BigDecimal sum = businessJdbcTemplate.queryForObject(
            """
            SELECT COALESCE(SUM(td.gross_credited_amount), 0::numeric)
              FROM mc_tds_deduction td
              JOIN mc_journal j
                ON j.company_id = td.company_id AND j.id = td.journal_id
             WHERE td.company_id = ?
               AND td.party_ledger_id = ?
               AND td.tds_nature_id = ?
               AND td.journal_id <> ?
               AND td.deduction_date BETWEEN ? AND ?
               AND j.status = 'POSTED'
            """,
            BigDecimal.class,
            companyId,
            partyLedgerId,
            tdsNatureId,
            excludeJournalId,
            fyStart,
            fyEnd
        );
        return sum == null ? BigDecimal.ZERO : sum;
    }

    private List<CandidateTaxableUnit> buildPreviewTaxableUnits(
        VoucherDtos.UpsertVoucherRequest req,
        int scale,
        Map<UUID, LedgerTaxMeta> ledgerMap,
        Map<UUID, StockItemTaxMeta> itemMap,
        Map<UUID, GroupTaxMeta> accountGroupMap,
        Map<UUID, StockGroupTaxMeta> stockGroupMap,
        StatRulePackAndGstMasterService.GstRegContext gstReg,
        StatRulePackAndGstMasterService.RulePackConfig rulePack,
        String companyState,
        String posState,
        boolean isRcm,
        String exportType
    ) {
        List<ApportionExpenseEntry> gstExpenses = new ArrayList<>();
        Map<Integer, BigDecimal> lineRateOverrides = new HashMap<>();
        if (req.lines() != null) {
            int idx = 1;
            for (VoucherDtos.VoucherLineRequest lr : req.lines()) {
                int ln = lr.lineNo() != null ? lr.lineNo() : idx;
                if (lr.ratePct() != null && !lr.ratePct().isBlank()
                    && !"TAX".equalsIgnoreCase(lr.lineRole() == null ? "" : lr.lineRole())) {
                    lineRateOverrides.put(ln, new BigDecimal(lr.ratePct().trim()));
                }
                LedgerTaxMeta lm = lr.ledgerId() == null ? null : ledgerMap.get(lr.ledgerId());
                if (lm != null && isGstAppropriateLedger(lm) && lr.amount() != null && !lr.amount().isBlank()) {
                    BigDecimal expAmt = ExactMoneyValidator.parseAndValidateExactScale(lr.amount(), scale, "amount");
                    gstExpenses.add(new ApportionExpenseEntry(expAmt, lm.appropriationBasis()));
                }
                idx++;
            }
        }

        List<CandidateTaxableUnit> units = new ArrayList<>();
        boolean hasInv = req.inventoryLines() != null && !req.inventoryLines().isEmpty();
        if (hasInv) {
            int idx = 1;
            for (VoucherDtos.VoucherInventoryLineDto il : req.inventoryLines()) {
                int ln = il.lineNo() != null ? il.lineNo() : idx;
                StockItemTaxMeta item = itemMap.get(il.stockItemId());
                UUID acctLedgerId = il.accountingLedgerId() != null ? il.accountingLedgerId() : req.accountingLedgerId();
                LedgerTaxMeta acctLedger = acctLedgerId == null ? null : ledgerMap.get(acctLedgerId);
                BigDecimal qty = (il.billedQty() != null && !il.billedQty().isBlank())
                    ? new BigDecimal(il.billedQty().trim())
                    : ((il.actualQty() != null && !il.actualQty().isBlank())
                        ? new BigDecimal(il.actualQty().trim())
                        : BigDecimal.ONE);
                BigDecimal commAmt;
                if (il.amount() != null && !il.amount().isBlank()) {
                    commAmt = ExactMoneyValidator.parseAndValidateExactScale(
                        il.amount(),
                        scale,
                        "inventoryLines.amount"
                    );
                } else {
                    BigDecimal rate = (il.rate() == null || il.rate().isBlank())
                        ? BigDecimal.ZERO
                        : new BigDecimal(il.rate().trim());
                    BigDecimal discPct = (il.discountPct() == null || il.discountPct().isBlank())
                        ? BigDecimal.ZERO
                        : new BigDecimal(il.discountPct().trim());
                    BigDecimal discAmt = (il.discountAmount() == null || il.discountAmount().isBlank())
                        ? BigDecimal.ZERO
                        : new BigDecimal(il.discountAmount().trim());
                    BigDecimal gross = qty.multiply(rate, MathContext.DECIMAL128);
                    BigDecimal pctFactor = HUNDRED.subtract(discPct).divide(HUNDRED, MathContext.DECIMAL128);
                    BigDecimal net = gross.multiply(pctFactor, MathContext.DECIMAL128).subtract(discAmt);
                    if (net.signum() < 0) {
                        throw new MoneyCraftException(
                            HttpStatus.UNPROCESSABLE_ENTITY,
                            "MC-INV-DISCOUNT-EXCEEDS-AMOUNT",
                            "Discount Exceeds Line Amount",
                            "inventoryLines[" + (idx - 1) + "] dual discount exceeds gross amount."
                        );
                    }
                    commAmt = net.setScale(scale, RoundingMode.HALF_UP);
                }
                BigDecimal reqMrp = (il.declaredMrp() == null || il.declaredMrp().isBlank())
                    ? null
                    : new BigDecimal(il.declaredMrp().trim());

                units.add(
                    resolveSixTierUnit(
                        ln,
                        item != null ? item.name() : (il.stockItemName() != null ? il.stockItemName() : "Item"),
                        qty,
                        commAmt,
                        reqMrp,
                        lineRateOverrides.get(ln),
                        acctLedger,
                        item,
                        accountGroupMap,
                        stockGroupMap,
                        gstReg,
                        rulePack,
                        companyState,
                        posState,
                        isRcm,
                        exportType,
                        scale
                    )
                );
                idx++;
            }
            attachExpensesToUnits(units, gstExpenses, scale);
            return units;
        }

        // Pure Accounting Invoice / Expense GST lines
        if (req.lines() != null) {
            int idx = 1;
            for (VoucherDtos.VoucherLineRequest lr : req.lines()) {
                int ln = lr.lineNo() != null ? lr.lineNo() : idx;
                LedgerTaxMeta lm = lr.ledgerId() == null ? null : ledgerMap.get(lr.ledgerId());
                if (lm != null && isCommercialAccountLine(lr.ledgerId(), req.partyLedgerId(), lr.lineRole(), lm)) {
                    BigDecimal amt = ExactMoneyValidator.parseAndValidateExactScale(lr.amount(), scale, "lines.amount");
                    BigDecimal overridePct = (lr.ratePct() != null && !lr.ratePct().isBlank())
                        ? new BigDecimal(lr.ratePct().trim())
                        : null;
                    units.add(
                        resolveSixTierUnit(
                            ln,
                            lm.name(),
                            BigDecimal.ZERO,
                            amt,
                            null,
                            overridePct,
                            lm,
                            null,
                            accountGroupMap,
                            stockGroupMap,
                            gstReg,
                            rulePack,
                            companyState,
                            posState,
                            isRcm,
                            exportType,
                            scale
                        )
                    );
                }
                idx++;
            }
        }
        return units;
    }

    private List<CandidateTaxableUnit> buildStoredTaxableUnits(
        StoredJournalHeader hdr,
        List<StoredJournalLine> lines,
        List<StoredInvLine> invLines,
        Map<UUID, LedgerTaxMeta> ledgerMap,
        Map<UUID, StockItemTaxMeta> itemMap,
        Map<UUID, GroupTaxMeta> accountGroupMap,
        Map<UUID, StockGroupTaxMeta> stockGroupMap,
        StatRulePackAndGstMasterService.GstRegContext gstReg,
        StatRulePackAndGstMasterService.RulePackConfig rulePack,
        String companyState,
        String posState,
        String exportType
    ) {
        int scale = hdr.currencyScale();
        if (!invLines.isEmpty()) {
            List<ApportionExpenseEntry> gstExpenses = new ArrayList<>();
            Map<Integer, BigDecimal> lineRateOverrides = new HashMap<>();
            BigDecimal singleItemAccountingRateOverride = null;
            LedgerTaxMeta fallbackItemAcctLedger = hdr.accountingLedgerId() == null
                ? null
                : ledgerMap.get(hdr.accountingLedgerId());
            for (StoredJournalLine jl : lines) {
                LedgerTaxMeta lm = ledgerMap.get(jl.ledgerId());
                if (jl.ratePct() != null
                    && !"TAX".equalsIgnoreCase(jl.lineRole() == null ? "" : jl.lineRole())
                    && !"PARTY".equalsIgnoreCase(jl.lineRole() == null ? "" : jl.lineRole())
                    && !"ROUND_OFF".equalsIgnoreCase(jl.lineRole() == null ? "" : jl.lineRole())) {
                    lineRateOverrides.put(jl.lineNo(), jl.ratePct());
                    if ("ITEM_ACCOUNTING".equals(jl.lineRole()) && singleItemAccountingRateOverride == null) {
                        singleItemAccountingRateOverride = jl.ratePct();
                    }
                }
                if (lm != null && "ITEM_ACCOUNTING".equals(jl.lineRole()) && fallbackItemAcctLedger == null) {
                    fallbackItemAcctLedger = lm;
                }
                if (lm != null && isGstAppropriateLedger(lm) && !"ITEM_ACCOUNTING".equals(jl.lineRole())) {
                    gstExpenses.add(new ApportionExpenseEntry(jl.amount(), lm.appropriationBasis()));
                }
            }

            List<CandidateTaxableUnit> units = new ArrayList<>();
            for (StoredInvLine il : invLines) {
                StockItemTaxMeta item = itemMap.get(il.stockItemId());
                UUID itemAcctId = findItemDefaultLedgerId(hdr.baseCategory(), item);
                LedgerTaxMeta effectiveLedger = itemAcctId != null && ledgerMap.containsKey(itemAcctId)
                    ? ledgerMap.get(itemAcctId)
                    : fallbackItemAcctLedger;
                BigDecimal persistedLineRateOverride = lineRateOverrides.get(il.lineNo());
                if (persistedLineRateOverride == null && invLines.size() == 1) {
                    persistedLineRateOverride = singleItemAccountingRateOverride;
                }

                units.add(
                    resolveSixTierUnit(
                        il.lineNo(),
                        item != null ? item.name() : "Item",
                        il.billedQty(),
                        il.amount(),
                        il.declaredMrp(),
                        persistedLineRateOverride,
                        effectiveLedger,
                        item,
                        accountGroupMap,
                        stockGroupMap,
                        gstReg,
                        rulePack,
                        companyState,
                        posState,
                        hdr.isReverseCharge(),
                        exportType,
                        scale
                    )
                );
            }
            attachExpensesToUnits(units, gstExpenses, scale);
            return units;
        }

        List<CandidateTaxableUnit> units = new ArrayList<>();
        UUID effectivePartyId = resolveEffectivePartyLedgerId(hdr.partyLedgerId(), lines, ledgerMap);
        for (StoredJournalLine jl : lines) {
            LedgerTaxMeta lm = ledgerMap.get(jl.ledgerId());
            if (lm != null && isCommercialAccountLine(jl.ledgerId(), effectivePartyId, jl.lineRole(), lm)) {
                units.add(
                    resolveSixTierUnit(
                        jl.lineNo(),
                        lm.name(),
                        BigDecimal.ZERO,
                        jl.amount(),
                        null,
                        jl.ratePct(),
                        lm,
                        null,
                        accountGroupMap,
                        stockGroupMap,
                        gstReg,
                        rulePack,
                        companyState,
                        posState,
                        hdr.isReverseCharge(),
                        exportType,
                        scale
                    )
                );
            }
        }
        return units;
    }

    private CandidateTaxableUnit resolveSixTierUnit(
        int lineNo,
        String description,
        BigDecimal billedQty,
        BigDecimal commercialAmount,
        BigDecimal explicitMrp,
        BigDecimal lineRateOverride,
        LedgerTaxMeta accountingLedger,
        StockItemTaxMeta stockItem,
        Map<UUID, GroupTaxMeta> accountGroupMap,
        Map<UUID, StockGroupTaxMeta> stockGroupMap,
        StatRulePackAndGstMasterService.GstRegContext gstReg,
        StatRulePackAndGstMasterService.RulePackConfig rulePack,
        String companyState,
        String posState,
        boolean isRcm,
        String exportType,
        int scale
    ) {
        BigDecimal resolvedRate = null;
        String resolvedSource = "COMPANY_GST_REGISTRATION";
        BigDecimal resolvedCess = BigDecimal.ZERO;
        String resolvedHsn = null;

        for (String tier : rulePack.inheritanceHierarchy()) {
            switch (tier) {
                case "VOUCHER_LINE_OVERRIDE" -> {
                    if (resolvedRate == null && lineRateOverride != null) {
                        resolvedRate = lineRateOverride;
                        resolvedSource = "VOUCHER_LINE_OVERRIDE";
                    }
                }
                case "ACCOUNTING_LEDGER" -> {
                    if (accountingLedger != null) {
                        if (resolvedRate == null && accountingLedger.gstRatePct() != null) {
                            resolvedRate = accountingLedger.gstRatePct();
                            resolvedSource = "ACCOUNTING_LEDGER";
                            if (accountingLedger.cessRatePct() != null) {
                                resolvedCess = accountingLedger.cessRatePct();
                            }
                        }
                        if (resolvedHsn == null && notBlank(accountingLedger.hsnSacCode())) {
                            resolvedHsn = accountingLedger.hsnSacCode();
                        }
                    }
                }
                case "STOCK_ITEM" -> {
                    if (stockItem != null) {
                        if (resolvedRate == null && stockItem.gstRatePct() != null) {
                            resolvedRate = stockItem.gstRatePct();
                            resolvedSource = "STOCK_ITEM";
                            if (stockItem.cessRatePct() != null) {
                                resolvedCess = stockItem.cessRatePct();
                            }
                        }
                        if (resolvedHsn == null && notBlank(stockItem.hsnSacCode())) {
                            resolvedHsn = stockItem.hsnSacCode();
                        }
                    }
                }
                case "STOCK_GROUP" -> {
                    if (stockItem != null && stockItem.stockGroupId() != null) {
                        StockGroupTaxMeta sg = findNearestStockGroupWithGst(stockItem.stockGroupId(), stockGroupMap);
                        if (sg != null) {
                            if (resolvedRate == null && sg.gstRatePct() != null) {
                                resolvedRate = sg.gstRatePct();
                                resolvedSource = "STOCK_GROUP";
                                if (sg.cessRatePct() != null) {
                                    resolvedCess = sg.cessRatePct();
                                }
                            }
                            if (resolvedHsn == null) {
                                String sgHsn = findNearestStockGroupHsn(stockItem.stockGroupId(), stockGroupMap);
                                if (notBlank(sgHsn)) {
                                    resolvedHsn = sgHsn;
                                }
                            }
                        } else if (resolvedHsn == null) {
                            String sgHsn = findNearestStockGroupHsn(stockItem.stockGroupId(), stockGroupMap);
                            if (notBlank(sgHsn)) {
                                resolvedHsn = sgHsn;
                            }
                        }
                    }
                }
                case "ACCOUNT_GROUP" -> {
                    if (accountingLedger != null && accountingLedger.groupId() != null) {
                        GroupTaxMeta ag = findNearestAccountGroupWithGst(accountingLedger.groupId(), accountGroupMap);
                        if (ag != null && resolvedRate == null && ag.gstRatePct() != null) {
                            resolvedRate = ag.gstRatePct();
                            resolvedSource = "ACCOUNT_GROUP";
                        }
                        if (resolvedHsn == null) {
                            String agHsn = findNearestAccountGroupHsn(accountingLedger.groupId(), accountGroupMap);
                            if (notBlank(agHsn)) {
                                resolvedHsn = agHsn;
                            }
                        }
                    }
                }
                case "COMPANY_GST_REGISTRATION" -> {
                    if (gstReg != null) {
                        if (resolvedRate == null && gstReg.defaultGstRatePct() != null) {
                            resolvedRate = gstReg.defaultGstRatePct();
                            resolvedSource = "COMPANY_GST_REGISTRATION";
                        }
                        if (resolvedHsn == null && notBlank(gstReg.defaultHsnSacCode())) {
                            resolvedHsn = gstReg.defaultHsnSacCode();
                        }
                    }
                }
                default -> {
                }
            }
        }

        if (resolvedRate == null) {
            resolvedRate = BigDecimal.ZERO;
            if (stockItem != null) {
                resolvedSource = "STOCK_ITEM";
            } else if (accountingLedger != null) {
                resolvedSource = "ACCOUNTING_LEDGER";
            }
        }
        BigDecimal resolvedCessPerUnit = stockItem != null && stockItem.cessPerUnit() != null
            ? stockItem.cessPerUnit()
            : BigDecimal.ZERO;

        String applicability = firstNonBlank(
            stockItem != null ? stockItem.gstApplicability() : null,
            accountingLedger != null ? accountingLedger.gstApplicability() : null,
            "APPLICABLE"
        );
        String supplyNature = resolveDetailedSupplyNature(
            applicability,
            companyState,
            posState,
            isRcm,
            exportType
        );
        if (isZeroTaxSupply(supplyNature) && !"EXPORT_WPAY".equals(supplyNature) && !"SEZ_WPAY".equals(supplyNature)) {
            resolvedRate = BigDecimal.ZERO;
            resolvedCess = BigDecimal.ZERO;
            resolvedCessPerUnit = BigDecimal.ZERO;
        }

        boolean isDeemedMrp = false;
        BigDecimal effectiveMrp = null;
        BigDecimal deemedMrpTaxable = null;
        if (stockItem != null && stockItem.isTobaccoMrpItem() && rulePack.tobaccoDeemedMrpEnabled()) {
            effectiveMrp = explicitMrp != null && explicitMrp.signum() > 0
                ? explicitMrp
                : stockItem.mrpPerUnit();
            if (effectiveMrp == null || effectiveMrp.signum() <= 0) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    rulePack.missingMrpErrorCode(),
                    "Declared Retail Sale Price (MRP) Mandatory",
                    "Rel 7.2 Tobacco / Pan Masala item '" + stockItem.name()
                        + "' requires a positive declaredMrp or stock item mrpPerUnit."
                );
            }
            isDeemedMrp = true;
            deemedMrpTaxable = computeTobaccoDeemedMrpTaxable(
                effectiveMrp,
                billedQty,
                resolvedRate,
                resolvedCess,
                scale,
                rulePack.slabRoundingMode()
            );
        }

        String uqc = stockItem != null && notBlank(stockItem.uqcCode()) ? stockItem.uqcCode() : "NOS";
        String typeOfSupply = stockItem != null ? stockItem.gstTypeOfSupply() : "SERVICES";
        UUID ledgerId = accountingLedger != null ? accountingLedger.id() : null;

        return new CandidateTaxableUnit(
            lineNo,
            description,
            ledgerId,
            resolvedHsn,
            uqc,
            typeOfSupply,
            billedQty,
            commercialAmount,
            BigDecimal.ZERO,
            effectiveMrp,
            deemedMrpTaxable,
            isDeemedMrp,
            resolvedSource,
            supplyNature,
            resolvedRate,
            resolvedCess,
            resolvedCessPerUnit
        );
    }

    /**
     * Exact Rel 7.2 Tobacco / Pan Masala Deemed MRP Taxable Value formula:
     * {@code (MRP * Qty * 100) / (100 + gstRatePct + adValoremCessRatePct)}.
     */
    public static BigDecimal computeTobaccoDeemedMrpTaxable(
        BigDecimal mrpPerUnit,
        BigDecimal billedQty,
        BigDecimal gstRatePct,
        BigDecimal cessRatePct,
        int scale,
        RoundingMode roundingMode
    ) {
        BigDecimal gst = gstRatePct == null ? BigDecimal.ZERO : gstRatePct;
        BigDecimal cess = cessRatePct == null ? BigDecimal.ZERO : cessRatePct;
        BigDecimal divisor = HUNDRED.add(gst).add(cess);
        return mrpPerUnit
            .multiply(billedQty)
            .multiply(HUNDRED)
            .divide(divisor, scale, roundingMode);
    }

    /**
     * Exact total GST Compensation Cess (ad-valorem % on assessable value + specific cess per unit * qty).
     */
    public static BigDecimal computeTotalLineCess(
        BigDecimal assessableValue,
        BigDecimal billedQty,
        BigDecimal cessRatePct,
        BigDecimal cessPerUnit,
        int scale,
        RoundingMode roundingMode
    ) {
        BigDecimal adValorem = (cessRatePct == null || cessRatePct.signum() <= 0)
            ? BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY)
            : assessableValue.multiply(cessRatePct).divide(HUNDRED, scale, roundingMode);
        BigDecimal specific = (cessPerUnit == null || cessPerUnit.signum() <= 0
            || billedQty == null || billedQty.signum() <= 0)
            ? BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY)
            : billedQty.multiply(cessPerUnit).setScale(scale, roundingMode);
        return adValorem.add(specific).setScale(scale, RoundingMode.UNNECESSARY);
    }

    private static void attachExpensesToUnits(
        List<CandidateTaxableUnit> units,
        List<ApportionExpenseEntry> expenses,
        int scale
    ) {
        if (units.isEmpty() || expenses.isEmpty()) {
            return;
        }
        BigDecimal totalValue = BigDecimal.ZERO;
        BigDecimal totalQty = BigDecimal.ZERO;
        for (CandidateTaxableUnit u : units) {
            totalValue = totalValue.add(u.commercialTaxableValue());
            totalQty = totalQty.add(u.billedQty());
        }

        BigDecimal[] apportioned = new BigDecimal[units.size()];
        for (int i = 0; i < units.size(); i++) {
            apportioned[i] = BigDecimal.ZERO;
        }

        for (ApportionExpenseEntry exp : expenses) {
            boolean byQty = "BY_QTY".equalsIgnoreCase(exp.basis()) && totalQty.signum() > 0;
            BigDecimal denom = byQty ? totalQty : totalValue;
            if (denom.signum() <= 0) {
                apportioned[0] = apportioned[0].add(exp.amount());
                continue;
            }
            BigDecimal allocatedSoFar = BigDecimal.ZERO;
            for (int i = 0; i < units.size(); i++) {
                if (i == units.size() - 1) {
                    apportioned[i] = apportioned[i].add(exp.amount().subtract(allocatedSoFar));
                } else {
                    BigDecimal weight = byQty ? units.get(i).billedQty() : units.get(i).commercialTaxableValue();
                    BigDecimal share = exp.amount().multiply(weight).divide(denom, scale, RoundingMode.HALF_UP);
                    apportioned[i] = apportioned[i].add(share);
                    allocatedSoFar = allocatedSoFar.add(share);
                }
            }
        }

        for (int i = 0; i < units.size(); i++) {
            CandidateTaxableUnit u = units.get(i);
            units.set(
                i,
                new CandidateTaxableUnit(
                    u.lineNo(),
                    u.description(),
                    u.ledgerId(),
                    u.hsnSacCode(),
                    u.uqcCode(),
                    u.typeOfSupply(),
                    u.billedQty(),
                    u.commercialTaxableValue(),
                    apportioned[i],
                    u.declaredMrp(),
                    u.deemedMrpTaxableValue(),
                    u.isDeemedMrpValuation(),
                    u.rateSourceLevel(),
                    u.supplyNature(),
                    u.gstRatePct(),
                    u.cessRatePct(),
                    u.cessPerUnit()
                )
            );
        }
    }

    private ComputedVoucherGstResult apportionAndRoundSlabs(
        List<CandidateTaxableUnit> units,
        int scale,
        StatRulePackAndGstMasterService.RulePackConfig rulePack
    ) {
        RoundingMode rm = rulePack.slabRoundingMode();
        Map<SlabKey, List<Integer>> slabUnitIndices = new LinkedHashMap<>();
        BigDecimal[] assessables = new BigDecimal[units.size()];

        for (int i = 0; i < units.size(); i++) {
            CandidateTaxableUnit u = units.get(i);
            BigDecimal baseTaxable = u.isDeemedMrpValuation() && u.deemedMrpTaxableValue() != null
                ? u.deemedMrpTaxableValue()
                : u.commercialTaxableValue();
            assessables[i] = baseTaxable.add(u.apportionedExpenseValue());
            SlabKey key = new SlabKey(
                u.gstRatePct().stripTrailingZeros(),
                u.cessRatePct().stripTrailingZeros(),
                u.supplyNature()
            );
            slabUnitIndices.computeIfAbsent(key, k -> new ArrayList<>()).add(i);
        }

        BigDecimal[] lineCgst = new BigDecimal[units.size()];
        BigDecimal[] lineSgst = new BigDecimal[units.size()];
        BigDecimal[] lineIgst = new BigDecimal[units.size()];
        BigDecimal[] lineCess = new BigDecimal[units.size()];

        List<ComputedSlabSummary> slabSummaries = new ArrayList<>();

        for (Map.Entry<SlabKey, List<Integer>> entry : slabUnitIndices.entrySet()) {
            SlabKey key = entry.getKey();
            List<Integer> idxs = entry.getValue();
            BigDecimal slabAssessable = BigDecimal.ZERO;
            for (int idx : idxs) {
                slabAssessable = slabAssessable.add(assessables[idx]);
            }

            BigDecimal slabCgst = BigDecimal.ZERO;
            BigDecimal slabSgst = BigDecimal.ZERO;
            BigDecimal slabIgst = BigDecimal.ZERO;
            BigDecimal slabAdValoremCess = BigDecimal.ZERO;

            if (!isZeroTaxSupply(key.supplyNature()) && key.gstRatePct().signum() > 0) {
                if ("INTRA_STATE_TAXABLE".equals(key.supplyNature())
                    || ("REVERSE_CHARGE_INWARD".equals(key.supplyNature()) && isCurrentIntraFlag(units.get(idxs.getFirst())))) {
                    BigDecimal halfRate = key.gstRatePct().divide(TWO, 6, RoundingMode.HALF_UP);
                    slabCgst = slabAssessable.multiply(halfRate).divide(HUNDRED, scale, rm);
                    slabSgst = slabAssessable.multiply(halfRate).divide(HUNDRED, scale, rm);
                } else {
                    slabIgst = slabAssessable.multiply(key.gstRatePct()).divide(HUNDRED, scale, rm);
                }
            }
            if (!isZeroTaxSupply(key.supplyNature()) && key.cessRatePct().signum() > 0) {
                slabAdValoremCess = slabAssessable.multiply(key.cessRatePct()).divide(HUNDRED, scale, rm);
            }

            distributeSlabTaxAcrossLines(idxs, assessables, slabAssessable, slabCgst, lineCgst, scale, rm);
            distributeSlabTaxAcrossLines(idxs, assessables, slabAssessable, slabSgst, lineSgst, scale, rm);
            distributeSlabTaxAcrossLines(idxs, assessables, slabAssessable, slabIgst, lineIgst, scale, rm);
            distributeSlabTaxAcrossLines(idxs, assessables, slabAssessable, slabAdValoremCess, lineCess, scale, rm);

            // Add specific per-unit cess (qty * cess_per_unit) for each line in slab
            BigDecimal slabSpecificCess = BigDecimal.ZERO;
            if (!isZeroTaxSupply(key.supplyNature())) {
                for (int idx : idxs) {
                    CandidateTaxableUnit u = units.get(idx);
                    if (u.cessPerUnit() != null && u.cessPerUnit().signum() > 0
                        && u.billedQty() != null && u.billedQty().signum() > 0) {
                        BigDecimal specific = u.billedQty().multiply(u.cessPerUnit()).setScale(scale, rm);
                        lineCess[idx] = lineCess[idx].add(specific);
                        slabSpecificCess = slabSpecificCess.add(specific);
                    }
                }
            }
            BigDecimal slabCess = slabAdValoremCess.add(slabSpecificCess);

            slabSummaries.add(
                new ComputedSlabSummary(
                    key.gstRatePct(),
                    slabAssessable,
                    slabCgst,
                    slabSgst,
                    slabIgst,
                    slabCess
                )
            );
        }

        List<ComputedTaxLine> outLines = new ArrayList<>(units.size());
        BigDecimal totalAssessable = BigDecimal.ZERO;
        BigDecimal totalCgst = BigDecimal.ZERO;
        BigDecimal totalSgst = BigDecimal.ZERO;
        BigDecimal totalIgst = BigDecimal.ZERO;
        BigDecimal totalCess = BigDecimal.ZERO;

        for (int i = 0; i < units.size(); i++) {
            CandidateTaxableUnit u = units.get(i);
            totalAssessable = totalAssessable.add(assessables[i]);
            totalCgst = totalCgst.add(lineCgst[i]);
            totalSgst = totalSgst.add(lineSgst[i]);
            totalIgst = totalIgst.add(lineIgst[i]);
            totalCess = totalCess.add(lineCess[i]);

            outLines.add(
                new ComputedTaxLine(
                    u.lineNo(),
                    u.description(),
                    u.ledgerId(),
                    u.hsnSacCode(),
                    u.uqcCode(),
                    u.typeOfSupply(),
                    u.billedQty(),
                    u.commercialTaxableValue(),
                    u.apportionedExpenseValue(),
                    u.declaredMrp(),
                    u.deemedMrpTaxableValue(),
                    u.isDeemedMrpValuation(),
                    assessables[i],
                    u.rateSourceLevel(),
                    u.supplyNature(),
                    u.gstRatePct(),
                    u.cessRatePct(),
                    u.cessPerUnit(),
                    lineCgst[i],
                    lineSgst[i],
                    lineIgst[i],
                    lineCess[i]
                )
            );
        }

        slabSummaries.sort(Comparator.comparing(ComputedSlabSummary::gstRatePct));
        BigDecimal totalTax = totalCgst.add(totalSgst).add(totalIgst).add(totalCess);
        return new ComputedVoucherGstResult(
            outLines,
            slabSummaries,
            totalAssessable,
            totalCgst,
            totalSgst,
            totalIgst,
            totalCess,
            totalTax
        );
    }

    private static void distributeSlabTaxAcrossLines(
        List<Integer> idxs,
        BigDecimal[] assessables,
        BigDecimal slabAssessable,
        BigDecimal slabTaxTotal,
        BigDecimal[] target,
        int scale,
        RoundingMode rm
    ) {
        if (slabTaxTotal.signum() == 0 || slabAssessable.signum() == 0) {
            for (int idx : idxs) {
                target[idx] = BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY);
            }
            return;
        }
        BigDecimal allocated = BigDecimal.ZERO;
        for (int pos = 0; pos < idxs.size(); pos++) {
            int idx = idxs.get(pos);
            if (pos == idxs.size() - 1) {
                target[idx] = slabTaxTotal.subtract(allocated).setScale(scale, RoundingMode.UNNECESSARY);
            } else {
                BigDecimal share = slabTaxTotal.multiply(assessables[idx]).divide(slabAssessable, scale, rm);
                target[idx] = share;
                allocated = allocated.add(share);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Database Metadata Lookup Helpers
    // -------------------------------------------------------------------------

    private record StoredJournalHeader(
        UUID id,
        LocalDate voucherDate,
        LocalDate effectiveDate,
        String status,
        String postingNature,
        boolean isPostDated,
        UUID partyLedgerId,
        UUID accountingLedgerId,
        String placeOfSupplyState,
        UUID companyGstinId,
        String partyGstin,
        String partyStateCode,
        boolean isReverseCharge,
        String exportType,
        String shippingBillNo,
        LocalDate shippingBillDate,
        String shippingPortCode,
        String originalInvoiceNo,
        LocalDate originalInvoiceDate,
        String cdnReasonCode,
        UUID reversalOfJournalId,
        String baseCategory,
        int currencyScale
    ) {
    }

    private record StoredJournalLine(
        UUID id,
        int lineNo,
        String lineRole,
        UUID ledgerId,
        String side,
        BigDecimal amount,
        BigDecimal ratePct,
        boolean isGstOverridden
    ) {
    }

    private record StoredInvLine(
        UUID id,
        int lineNo,
        UUID stockItemId,
        BigDecimal billedQty,
        BigDecimal amount,
        BigDecimal declaredMrp
    ) {
    }

    private record LedgerTaxMeta(
        UUID id,
        String name,
        UUID groupId,
        String groupName,
        String groupNature,
        String taxType,
        String dutyHead,
        String gstApplicability,
        String hsnSacCode,
        BigDecimal gstRatePct,
        BigDecimal cessRatePct,
        String appropriateFor,
        String appropriationBasis,
        String partyRegistrationType,
        String gstin,
        String stateCode,
        boolean hasPanSiv,
        String panPlainMasked,
        boolean tdsApplicable,
        String tdsNatureCode,
        String tdsDeducteeType,
        String lowerTdsCertNo,
        BigDecimal lowerTdsRatePct,
        LocalDate lowerTdsValidFrom,
        LocalDate lowerTdsValidTo
    ) {
    }

    private record StockItemTaxMeta(
        UUID id,
        String name,
        UUID stockGroupId,
        String uqcCode,
        String gstApplicability,
        String hsnSacCode,
        BigDecimal gstRatePct,
        BigDecimal cessRatePct,
        BigDecimal cessPerUnit,
        String gstTypeOfSupply,
        boolean isTobaccoMrpItem,
        BigDecimal mrpPerUnit,
        UUID defaultSalesLedgerId,
        UUID defaultPurchaseLedgerId
    ) {
    }

    private record GroupTaxMeta(
        UUID id,
        String name,
        UUID parentGroupId,
        String hsnSacCode,
        BigDecimal gstRatePct
    ) {
    }

    private record StockGroupTaxMeta(
        UUID id,
        UUID parentStockGroupId,
        String hsnSacCode,
        BigDecimal gstRatePct,
        BigDecimal cessRatePct
    ) {
    }

    private record TdsNatureRow(
        UUID id,
        String sectionCode,
        BigDecimal rateIndividualHufPct,
        BigDecimal rateOtherPct,
        BigDecimal noPanRatePct,
        BigDecimal singleBillThreshold,
        BigDecimal annualAggregateThreshold,
        boolean isTcs
    ) {
    }

    private record ApportionExpenseEntry(
        BigDecimal amount,
        String basis
    ) {
    }

    private record CandidateTaxableUnit(
        int lineNo,
        String description,
        UUID ledgerId,
        String hsnSacCode,
        String uqcCode,
        String typeOfSupply,
        BigDecimal billedQty,
        BigDecimal commercialTaxableValue,
        BigDecimal apportionedExpenseValue,
        BigDecimal declaredMrp,
        BigDecimal deemedMrpTaxableValue,
        boolean isDeemedMrpValuation,
        String rateSourceLevel,
        String supplyNature,
        BigDecimal gstRatePct,
        BigDecimal cessRatePct,
        BigDecimal cessPerUnit
    ) {
    }

    private record SlabKey(
        BigDecimal gstRatePct,
        BigDecimal cessRatePct,
        String supplyNature
    ) {
    }

    private record ComputedTaxLine(
        int lineNo,
        String description,
        UUID ledgerId,
        String hsnSacCode,
        String uqcCode,
        String typeOfSupply,
        BigDecimal billedQty,
        BigDecimal commercialTaxableValue,
        BigDecimal apportionedExpenseValue,
        BigDecimal declaredMrp,
        BigDecimal deemedMrpTaxableValue,
        boolean isDeemedMrpValuation,
        BigDecimal assessableValue,
        String rateSourceLevel,
        String supplyNature,
        BigDecimal gstRatePct,
        BigDecimal cessRatePct,
        BigDecimal cessPerUnit,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal igstAmount,
        BigDecimal cessAmount
    ) {
    }

    private record ComputedSlabSummary(
        BigDecimal gstRatePct,
        BigDecimal assessableValue,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal igstAmount,
        BigDecimal cessAmount
    ) {
    }

    private record ComputedVoucherGstResult(
        List<ComputedTaxLine> lines,
        List<ComputedSlabSummary> slabs,
        BigDecimal totalAssessable,
        BigDecimal totalCgst,
        BigDecimal totalSgst,
        BigDecimal totalIgst,
        BigDecimal totalCess,
        BigDecimal totalTax
    ) {
        String primaryDetailedSupplyNature(
            String companyState,
            String posState,
            boolean isRcm,
            String exportType
        ) {
            if (!lines.isEmpty()) {
                String sn = lines.getFirst().supplyNature();
                return sn.startsWith("REVERSE_CHARGE_INWARD") ? "REVERSE_CHARGE_INWARD" : sn;
            }
            return resolveDetailedSupplyNature("APPLICABLE", companyState, posState, isRcm, exportType);
        }
    }

    private StoredJournalHeader mapStoredHeader(ResultSet rs, int rowNum) throws SQLException {
        return new StoredJournalHeader(
            rs.getObject("id", UUID.class),
            rs.getObject("voucher_date", LocalDate.class),
            rs.getObject("effective_date", LocalDate.class),
            rs.getString("status"),
            rs.getString("posting_nature"),
            rs.getBoolean("is_post_dated"),
            rs.getObject("party_ledger_id", UUID.class),
            rs.getObject("accounting_ledger_id", UUID.class),
            rs.getString("place_of_supply_state"),
            rs.getObject("company_gstin_id", UUID.class),
            rs.getString("party_gstin"),
            rs.getString("party_state_code"),
            rs.getBoolean("is_reverse_charge"),
            rs.getString("export_type"),
            rs.getString("shipping_bill_no"),
            rs.getObject("shipping_bill_date", LocalDate.class),
            rs.getString("shipping_port_code"),
            rs.getString("original_invoice_no"),
            rs.getObject("original_invoice_date", LocalDate.class),
            rs.getString("cdn_reason_code"),
            rs.getObject("reversal_of_journal_id", UUID.class),
            rs.getString("base_category"),
            rs.getShort("currency_scale")
        );
    }

    private List<StoredJournalLine> loadStoredJournalLines(UUID companyId, UUID journalId) {
        return businessJdbcTemplate.query(
            """
            SELECT id, line_no, line_role, ledger_id, side, amount, rate_pct, is_gst_overridden
              FROM mc_journal_line
             WHERE company_id = ? AND journal_id = ?
             ORDER BY line_no ASC
            """,
            (rs, rowNum) -> new StoredJournalLine(
                rs.getObject("id", UUID.class),
                rs.getInt("line_no"),
                rs.getString("line_role"),
                rs.getObject("ledger_id", UUID.class),
                rs.getString("side"),
                rs.getBigDecimal("amount"),
                rs.getBigDecimal("rate_pct"),
                rs.getBoolean("is_gst_overridden")
            ),
            companyId,
            journalId
        );
    }

    private List<StoredInvLine> loadStoredInvLines(UUID companyId, UUID journalId) {
        return businessJdbcTemplate.query(
            """
            SELECT id, line_no, stock_item_id, billed_qty, amount, declared_mrp
              FROM mc_inventory_allocation
             WHERE company_id = ? AND journal_id = ?
             ORDER BY line_no ASC
            """,
            (rs, rowNum) -> new StoredInvLine(
                rs.getObject("id", UUID.class),
                rs.getInt("line_no"),
                rs.getObject("stock_item_id", UUID.class),
                rs.getBigDecimal("billed_qty"),
                rs.getBigDecimal("amount"),
                rs.getBigDecimal("declared_mrp")
            ),
            companyId,
            journalId
        );
    }

    private Map<UUID, LedgerTaxMeta> loadLedgerTaxMeta(UUID companyId, Set<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, LedgerTaxMeta> map = new HashMap<>();
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        StringBuilder inSql = new StringBuilder();
        for (UUID id : ids) {
            if (!inSql.isEmpty()) {
                inSql.append(", ");
            }
            inSql.append("?");
            params.add(id);
        }
        String sql =
            """
            SELECT l.id, l.name, l.group_id, COALESCE(g.name, '') AS group_name,
                   COALESCE(g.nature, '') AS group_nature, l.tax_type, l.duty_head,
                   l.gst_applicability, l.hsn_sac_code, l.gst_rate_pct, l.cess_rate_pct,
                   l.appropriate_for, l.appropriation_basis, l.party_registration_type,
                   l.gstin, l.state_code, (l.pan_siv IS NOT NULL) AS has_pan_siv,
                   l.pan_plain_masked,
                   l.tds_applicable, l.tds_nature_code, l.tds_deductee_type,
                   l.lower_tds_cert_no, l.lower_tds_rate_pct, l.lower_tds_valid_from, l.lower_tds_valid_to
              FROM mc_ledger l
              LEFT JOIN mc_account_group g
                ON g.company_id = l.company_id AND g.id = l.group_id
             WHERE l.company_id = ? AND l.id IN (""" + inSql + ")";

        businessJdbcTemplate.query(
            sql,
            rs -> {
                UUID id = rs.getObject("id", UUID.class);
                map.put(
                    id,
                    new LedgerTaxMeta(
                        id,
                        rs.getString("name"),
                        rs.getObject("group_id", UUID.class),
                        rs.getString("group_name"),
                        rs.getString("group_nature"),
                        rs.getString("tax_type"),
                        rs.getString("duty_head"),
                        rs.getString("gst_applicability"),
                        rs.getString("hsn_sac_code"),
                        rs.getBigDecimal("gst_rate_pct"),
                        rs.getBigDecimal("cess_rate_pct"),
                        rs.getString("appropriate_for"),
                        rs.getString("appropriation_basis"),
                        rs.getString("party_registration_type"),
                        rs.getString("gstin"),
                        rs.getString("state_code"),
                        rs.getBoolean("has_pan_siv"),
                        rs.getString("pan_plain_masked"),
                        rs.getBoolean("tds_applicable"),
                        rs.getString("tds_nature_code"),
                        rs.getString("tds_deductee_type"),
                        rs.getString("lower_tds_cert_no"),
                        rs.getBigDecimal("lower_tds_rate_pct"),
                        rs.getObject("lower_tds_valid_from", LocalDate.class),
                        rs.getObject("lower_tds_valid_to", LocalDate.class)
                    )
                );
            },
            params.toArray()
        );
        return map;
    }

    private Map<UUID, StockItemTaxMeta> loadStockItemTaxMeta(UUID companyId, Set<UUID> itemIds) {
        if (itemIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, StockItemTaxMeta> map = new HashMap<>();
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        StringBuilder inSql = new StringBuilder();
        for (UUID id : itemIds) {
            if (!inSql.isEmpty()) {
                inSql.append(", ");
            }
            inSql.append("?");
            params.add(id);
        }
        String sql =
            """
            SELECT si.id, si.name, si.stock_group_id, u.gst_uqc_code, u.symbol,
                   si.gst_applicability, si.hsn_sac_code, si.gst_rate_pct, si.cess_rate_pct,
                   si.cess_per_unit,
                   si.gst_supply_type, si.is_tobacco_mrp_item, si.mrp_per_unit,
                   si.default_sales_ledger_id, si.default_purchase_ledger_id
              FROM mc_stock_item si
              JOIN mc_uom u
                ON u.company_id = si.company_id AND u.id = si.base_uom_id
             WHERE si.company_id = ? AND si.id IN (""" + inSql + ")";

        businessJdbcTemplate.query(
            sql,
            rs -> {
                UUID id = rs.getObject("id", UUID.class);
                String uqc = firstNonBlank(rs.getString("gst_uqc_code"), rs.getString("symbol"), "NOS");
                map.put(
                    id,
                    new StockItemTaxMeta(
                        id,
                        rs.getString("name"),
                        rs.getObject("stock_group_id", UUID.class),
                        uqc,
                        rs.getString("gst_applicability"),
                        rs.getString("hsn_sac_code"),
                        rs.getBigDecimal("gst_rate_pct"),
                        rs.getBigDecimal("cess_rate_pct"),
                        rs.getBigDecimal("cess_per_unit"),
                        rs.getString("gst_supply_type"),
                        rs.getBoolean("is_tobacco_mrp_item"),
                        rs.getBigDecimal("mrp_per_unit"),
                        rs.getObject("default_sales_ledger_id", UUID.class),
                        rs.getObject("default_purchase_ledger_id", UUID.class)
                    )
                );
            },
            params.toArray()
        );
        return map;
    }

    private Map<UUID, GroupTaxMeta> loadAllAccountGroupTaxMeta(UUID companyId) {
        Map<UUID, GroupTaxMeta> map = new HashMap<>();
        businessJdbcTemplate.query(
            """
            SELECT id, name, parent_group_id, default_hsn_sac_code, default_gst_rate_pct
              FROM mc_account_group
             WHERE company_id = ?
            """,
            rs -> {
                UUID id = rs.getObject("id", UUID.class);
                map.put(
                    id,
                    new GroupTaxMeta(
                        id,
                        rs.getString("name"),
                        rs.getObject("parent_group_id", UUID.class),
                        rs.getString("default_hsn_sac_code"),
                        rs.getBigDecimal("default_gst_rate_pct")
                    )
                );
            },
            companyId
        );
        return map;
    }

    private Map<UUID, StockGroupTaxMeta> loadAllStockGroupTaxMeta(UUID companyId) {
        Map<UUID, StockGroupTaxMeta> map = new HashMap<>();
        businessJdbcTemplate.query(
            """
            SELECT id, parent_stock_group_id, hsn_sac_code, gst_rate_pct, cess_rate_pct
              FROM mc_stock_group
             WHERE company_id = ?
            """,
            rs -> {
                UUID id = rs.getObject("id", UUID.class);
                map.put(
                    id,
                    new StockGroupTaxMeta(
                        id,
                        rs.getObject("parent_stock_group_id", UUID.class),
                        rs.getString("hsn_sac_code"),
                        rs.getBigDecimal("gst_rate_pct"),
                        rs.getBigDecimal("cess_rate_pct")
                    )
                );
            },
            companyId
        );
        return map;
    }

    private List<TdsNatureRow> loadTdsNatureRows(UUID companyId) {
        return businessJdbcTemplate.query(
            """
            SELECT id, section_code, rate_individual_huf_pct, rate_other_pct, no_pan_rate_pct,
                   single_bill_threshold, annual_aggregate_threshold, is_tcs
              FROM mc_tds_nature
             WHERE company_id = ? AND active = true
             ORDER BY section_code ASC
            """,
            (rs, rowNum) -> new TdsNatureRow(
                rs.getObject("id", UUID.class),
                rs.getString("section_code"),
                rs.getBigDecimal("rate_individual_huf_pct"),
                rs.getBigDecimal("rate_other_pct"),
                rs.getBigDecimal("no_pan_rate_pct"),
                rs.getBigDecimal("single_bill_threshold"),
                rs.getBigDecimal("annual_aggregate_threshold"),
                rs.getBoolean("is_tcs")
            ),
            companyId
        );
    }

    private String resolvePreviewBaseCategory(UUID companyId, UUID voucherTypeId, String voucherTypeName) {
        if (voucherTypeId != null) {
            List<String> cats = businessJdbcTemplate.query(
                "SELECT base_category FROM mc_voucher_type WHERE company_id = ? AND id = ?",
                (rs, rowNum) -> rs.getString("base_category"),
                companyId,
                voucherTypeId
            );
            if (!cats.isEmpty()) {
                return cats.getFirst();
            }
        }
        if (voucherTypeName != null && !voucherTypeName.isBlank()) {
            List<String> cats = businessJdbcTemplate.query(
                "SELECT base_category FROM mc_voucher_type WHERE company_id = ? AND lower(name) = lower(?)",
                (rs, rowNum) -> rs.getString("base_category"),
                companyId,
                voucherTypeName.trim()
            );
            if (!cats.isEmpty()) {
                return cats.getFirst();
            }
        }
        return "SALES";
    }

    private List<StatutoryDtos.GstSuggestedTaxLineDto> buildSuggestedTaxLines(
        UUID companyId,
        ComputedVoucherGstResult computed,
        String side,
        int scale
    ) {
        Map<String, Map.Entry<UUID, String>> dutyLedgers = new HashMap<>();
        businessJdbcTemplate.query(
            """
            SELECT id, name, duty_head
              FROM mc_ledger
             WHERE company_id = ? AND tax_type = 'GST' AND active = true
             ORDER BY name ASC
            """,
            rs -> {
                String dh = rs.getString("duty_head");
                if (dh != null && !dutyLedgers.containsKey(dh)) {
                    dutyLedgers.put(dh, Map.entry(rs.getObject("id", UUID.class), rs.getString("name")));
                }
            },
            companyId
        );

        List<StatutoryDtos.GstSuggestedTaxLineDto> list = new ArrayList<>();
        BigDecimal primaryRate = computed.slabs().size() == 1
            ? computed.slabs().getFirst().gstRatePct()
            : BigDecimal.ZERO;

        if (computed.totalCgst().signum() > 0) {
            Map.Entry<UUID, String> l = dutyLedgers.get("CGST");
            BigDecimal half = primaryRate.divide(TWO, 6, RoundingMode.HALF_UP);
            list.add(
                new StatutoryDtos.GstSuggestedTaxLineDto(
                    "CGST",
                    l != null ? l.getKey() : null,
                    l != null ? l.getValue() : "CGST",
                    side,
                    StatRulePackAndGstMasterService.formatRate2(half),
                    ExactMoneyValidator.formatExactScale(computed.totalCgst(), scale)
                )
            );
        }
        if (computed.totalSgst().signum() > 0) {
            Map.Entry<UUID, String> l = dutyLedgers.get("SGST_UTGST");
            BigDecimal half = primaryRate.divide(TWO, 6, RoundingMode.HALF_UP);
            list.add(
                new StatutoryDtos.GstSuggestedTaxLineDto(
                    "SGST_UTGST",
                    l != null ? l.getKey() : null,
                    l != null ? l.getValue() : "SGST",
                    side,
                    StatRulePackAndGstMasterService.formatRate2(half),
                    ExactMoneyValidator.formatExactScale(computed.totalSgst(), scale)
                )
            );
        }
        if (computed.totalIgst().signum() > 0) {
            Map.Entry<UUID, String> l = dutyLedgers.get("IGST");
            list.add(
                new StatutoryDtos.GstSuggestedTaxLineDto(
                    "IGST",
                    l != null ? l.getKey() : null,
                    l != null ? l.getValue() : "IGST",
                    side,
                    StatRulePackAndGstMasterService.formatRate2(primaryRate),
                    ExactMoneyValidator.formatExactScale(computed.totalIgst(), scale)
                )
            );
        }
        if (computed.totalCess().signum() > 0) {
            Map.Entry<UUID, String> l = dutyLedgers.get("CESS");
            list.add(
                new StatutoryDtos.GstSuggestedTaxLineDto(
                    "CESS",
                    l != null ? l.getKey() : null,
                    l != null ? l.getValue() : "GST Cess",
                    side,
                    "0.00",
                    ExactMoneyValidator.formatExactScale(computed.totalCess(), scale)
                )
            );
        }
        return List.copyOf(list);
    }

    private void ensurePrincipalProjected(MoneyCraftPrincipal actor) {
        if (actor == null || actor.principalId() == null) {
            return;
        }
        String kind = "SERVICE".equalsIgnoreCase(actor.kind()) ? "SERVICE" : "PERSON";
        businessJdbcTemplate.update(
            """
            INSERT INTO mc_principal_projection (
                principal_id, kind, username, display_name, enabled, version_no
            ) VALUES (?, ?, ?, ?, true, 1)
            ON CONFLICT (principal_id) DO NOTHING
            """,
            actor.principalId(),
            kind,
            actor.username() == null ? "system" : actor.username(),
            actor.username() == null ? "System" : actor.username()
        );
    }

    // -------------------------------------------------------------------------
    // Pure Statutory Classification & Hierarchy Walk Utilities
    // -------------------------------------------------------------------------

    private static StockGroupTaxMeta findNearestStockGroupWithGst(
        UUID startId,
        Map<UUID, StockGroupTaxMeta> groups
    ) {
        UUID cur = startId;
        int guard = 0;
        while (cur != null && guard++ < 64) {
            StockGroupTaxMeta sg = groups.get(cur);
            if (sg == null) {
                return null;
            }
            if (sg.gstRatePct() != null) {
                return sg;
            }
            cur = sg.parentStockGroupId();
        }
        return null;
    }

    private static String findNearestStockGroupHsn(UUID startId, Map<UUID, StockGroupTaxMeta> groups) {
        UUID cur = startId;
        int guard = 0;
        while (cur != null && guard++ < 64) {
            StockGroupTaxMeta sg = groups.get(cur);
            if (sg == null) {
                return null;
            }
            if (notBlank(sg.hsnSacCode())) {
                return sg.hsnSacCode();
            }
            cur = sg.parentStockGroupId();
        }
        return null;
    }

    private static GroupTaxMeta findNearestAccountGroupWithGst(UUID startId, Map<UUID, GroupTaxMeta> groups) {
        UUID cur = startId;
        int guard = 0;
        while (cur != null && guard++ < 64) {
            GroupTaxMeta ag = groups.get(cur);
            if (ag == null) {
                return null;
            }
            if (ag.gstRatePct() != null) {
                return ag;
            }
            cur = ag.parentGroupId();
        }
        return null;
    }

    private static String findNearestAccountGroupHsn(UUID startId, Map<UUID, GroupTaxMeta> groups) {
        UUID cur = startId;
        int guard = 0;
        while (cur != null && guard++ < 64) {
            GroupTaxMeta ag = groups.get(cur);
            if (ag == null) {
                return null;
            }
            if (notBlank(ag.hsnSacCode())) {
                return ag.hsnSacCode();
            }
            cur = ag.parentGroupId();
        }
        return null;
    }

    private static String resolveDetailedSupplyNature(
        String applicability,
        String companyState,
        String posState,
        boolean isRcm,
        String exportType
    ) {
        if (isRcm) {
            boolean intra = companyState != null && companyState.equals(posState);
            return intra ? "REVERSE_CHARGE_INWARD" : "REVERSE_CHARGE_INWARD_INTER";
        }
        if ("WPAY".equals(exportType)) {
            return "EXPORT_WPAY";
        }
        if ("WOPAY".equals(exportType)) {
            return "EXPORT_WOPAY";
        }
        if ("SEZ_WPAY".equals(exportType)) {
            return "SEZ_WPAY";
        }
        if ("SEZ_WOPAY".equals(exportType)) {
            return "SEZ_WOPAY";
        }
        if ("DEEMED_EXPORT".equals(exportType)) {
            return "DEEMED_EXPORT";
        }
        if ("EXEMPT".equals(applicability)) {
            return "EXEMPT";
        }
        if ("NIL_RATED".equals(applicability)) {
            return "NIL_RATED";
        }
        if ("NON_GST".equals(applicability)) {
            return "NON_GST";
        }
        if (companyState != null && companyState.equals(posState)) {
            return "INTRA_STATE_TAXABLE";
        }
        return "INTER_STATE_TAXABLE";
    }

    private static boolean isCurrentIntraFlag(CandidateTaxableUnit unit) {
        return "REVERSE_CHARGE_INWARD".equals(unit.supplyNature());
    }

    private static String normalizeDbSupplyNature(String internalNature) {
        if ("REVERSE_CHARGE_INWARD_INTER".equals(internalNature)) {
            return "REVERSE_CHARGE_INWARD";
        }
        return internalNature;
    }

    private static boolean isInwardGstVoucher(String baseCategory, boolean isRcm) {
        if (isRcm) {
            return true;
        }
        return "PURCHASE".equals(baseCategory)
            || "DEBIT_NOTE".equals(baseCategory)
            || "RECEIPT_NOTE".equals(baseCategory)
            || "REJECTION_OUT".equals(baseCategory)
            || "PURCHASE_ORDER".equals(baseCategory);
    }

    private static boolean isIntraSupply(String supplyNature, String companyState, String posState) {
        if ("INTRA_STATE_TAXABLE".equals(supplyNature) || "REVERSE_CHARGE_INWARD".equals(supplyNature)) {
            return true;
        }
        if ("REVERSE_CHARGE_INWARD_INTER".equals(supplyNature)) {
            return false;
        }
        if (supplyNature.startsWith("REVERSE_CHARGE_INWARD")) {
            return companyState != null && companyState.equals(posState);
        }
        return false;
    }

    private static boolean isZeroTaxSupply(String supplyNature) {
        return "EXPORT_WOPAY".equals(supplyNature)
            || "SEZ_WOPAY".equals(supplyNature)
            || "EXEMPT".equals(supplyNature)
            || "NIL_RATED".equals(supplyNature)
            || "NON_GST".equals(supplyNature);
    }

    private static String toUiSupplyNature(String detailedNature) {
        return switch (detailedNature) {
            case "INTRA_STATE_TAXABLE", "REVERSE_CHARGE_INWARD" -> "INTRA_STATE";
            case "INTER_STATE_TAXABLE", "REVERSE_CHARGE_INWARD_INTER", "DEEMED_EXPORT" -> "INTER_STATE";
            case "SEZ_WPAY", "SEZ_WOPAY" -> "SEZ";
            case "EXPORT_WPAY", "EXPORT_WOPAY" -> "EXPORT";
            default -> "EXEMPT";
        };
    }

    private static String resolveEffectiveExportType(String rawExportType, LedgerTaxMeta partyMeta) {
        if (notBlank(rawExportType)) {
            return rawExportType.trim().toUpperCase(Locale.ROOT);
        }
        if (partyMeta != null) {
            if ("OVERSEAS".equals(partyMeta.partyRegistrationType())) {
                return "WOPAY";
            }
            if ("SEZ".equals(partyMeta.partyRegistrationType())) {
                return "SEZ_WOPAY";
            }
        }
        return null;
    }

    private static boolean isGstAppropriateLedger(LedgerTaxMeta lm) {
        String af = lm.appropriateFor() == null ? "NONE" : lm.appropriateFor();
        return "GST".equals(af) || "BOTH_QTY".equals(af) || "BOTH_VALUE".equals(af);
    }

    private static boolean isCommercialAccountLine(
        UUID lineLedgerId,
        UUID partyLedgerId,
        String lineRole,
        LedgerTaxMeta lm
    ) {
        if (lineLedgerId == null || lineLedgerId.equals(partyLedgerId)) {
            return false;
        }
        String role = lineRole == null ? "" : lineRole.toUpperCase(Locale.ROOT);
        if ("PARTY".equals(role) || "TAX".equals(role) || "ROUND_OFF".equals(role)) {
            return false;
        }
        String tt = lm.taxType() == null ? "NONE" : lm.taxType();
        if (!"NONE".equals(tt)) {
            return false;
        }
        String gn = lm.groupName() == null ? "" : lm.groupName().toLowerCase(Locale.ROOT);
        return !"duties & taxes".equals(gn)
            && !"sundry debtors".equals(gn)
            && !"sundry creditors".equals(gn)
            && !"bank accounts".equals(gn)
            && !"cash-in-hand".equals(gn);
    }

    private static UUID resolveEffectivePartyLedgerId(
        UUID headerPartyId,
        List<StoredJournalLine> lines,
        Map<UUID, LedgerTaxMeta> ledgerMap
    ) {
        if (headerPartyId != null) {
            return headerPartyId;
        }
        for (StoredJournalLine jl : lines) {
            if ("PARTY".equals(jl.lineRole())) {
                return jl.ledgerId();
            }
        }
        for (StoredJournalLine jl : lines) {
            LedgerTaxMeta lm = ledgerMap.get(jl.ledgerId());
            if (lm != null) {
                String gn = lm.groupName() == null ? "" : lm.groupName().toLowerCase(Locale.ROOT);
                if ("sundry creditors".equals(gn) || "sundry debtors".equals(gn)) {
                    return jl.ledgerId();
                }
            }
        }
        for (StoredJournalLine jl : lines) {
            LedgerTaxMeta lm = ledgerMap.get(jl.ledgerId());
            if (lm != null) {
                String gn = lm.groupName() == null ? "" : lm.groupName().toLowerCase(Locale.ROOT);
                String nature = lm.groupNature() == null ? "" : lm.groupNature().toUpperCase(Locale.ROOT);
                boolean isTaxOrPnl = !"NONE".equals(lm.taxType() == null ? "NONE" : lm.taxType())
                    || "duties & taxes".equals(gn)
                    || "EXPENSES".equals(nature)
                    || "INCOME".equals(nature);
                if (!isTaxOrPnl && (lm.tdsDeducteeType() != null || lm.hasPanSiv())) {
                    return jl.ledgerId();
                }
            }
        }
        return null;
    }

    private static UUID findItemDefaultLedgerId(String baseCategory, StockItemTaxMeta item) {
        if (item == null) {
            return null;
        }
        if ("PURCHASE".equals(baseCategory) || "DEBIT_NOTE".equals(baseCategory)) {
            return item.defaultPurchaseLedgerId();
        }
        return item.defaultSalesLedgerId();
    }

    private static boolean isVoucherInwardForItc(
        String baseCategory,
        boolean isRcm,
        List<StoredJournalLine> lines,
        Map<UUID, LedgerTaxMeta> ledgerMap
    ) {
        if ("PURCHASE".equals(baseCategory) || isRcm) {
            return true;
        }
        if ("SALES".equals(baseCategory) || "CREDIT_NOTE".equals(baseCategory)) {
            return false;
        }
        if ("DEBIT_NOTE".equals(baseCategory)) {
            for (StoredJournalLine jl : lines) {
                LedgerTaxMeta lm = ledgerMap.get(jl.ledgerId());
                if (lm != null && "purchase accounts".equalsIgnoreCase(lm.groupName())) {
                    return true;
                }
            }
            return false;
        }
        return true;
    }

    private static String resolveItcEligibility(
        boolean isInward,
        ComputedTaxLine cl,
        Map<UUID, LedgerTaxMeta> ledgerMap,
        Map<UUID, GroupTaxMeta> accountGroupMap
    ) {
        if (!isInward) {
            return "NOT_APPLICABLE";
        }
        if ("SERVICES".equals(cl.typeOfSupply())
            || (cl.hsnSacCode() != null && cl.hsnSacCode().startsWith("99"))) {
            return "ELIGIBLE_INPUT_SERVICES";
        }
        if ("CAPITAL_GOODS".equals(cl.typeOfSupply())) {
            return "ELIGIBLE_CAPITAL_GOODS";
        }
        if (cl.ledgerId() != null) {
            LedgerTaxMeta lm = ledgerMap.get(cl.ledgerId());
            if (lm != null && isUnderFixedAssets(lm.groupId(), accountGroupMap)) {
                return "ELIGIBLE_CAPITAL_GOODS";
            }
        }
        return "ELIGIBLE_INPUTS";
    }

    private static boolean isUnderFixedAssets(UUID groupId, Map<UUID, GroupTaxMeta> groups) {
        UUID cur = groupId;
        int guard = 0;
        while (cur != null && guard++ < 64) {
            GroupTaxMeta g = groups.get(cur);
            if (g == null) {
                return false;
            }
            if ("fixed assets".equalsIgnoreCase(g.name())) {
                return true;
            }
            cur = g.parentGroupId();
        }
        return false;
    }

    private static String resolveUqcForPersistence(
        String hsnSacCode,
        String rawUqc,
        StatRulePackAndGstMasterService.RulePackConfig rulePack
    ) {
        if (rulePack.omitUqcForPureSac()
            && hsnSacCode != null
            && hsnSacCode.startsWith(rulePack.sacPrefix())) {
            return "NA";
        }
        return notBlank(rawUqc) ? rawUqc : "NOS";
    }

    private static boolean isValidHsnCode(String hsn, Set<Integer> validLengths) {
        if (hsn == null || hsn.isBlank()) {
            return false;
        }
        String trimmed = hsn.trim();
        for (int i = 0; i < trimmed.length(); i++) {
            if (!Character.isDigit(trimmed.charAt(i))) {
                return false;
            }
        }
        return validLengths.contains(trimmed.length());
    }

    static String determineTaxSide(String baseCategory) {
        if (baseCategory != null && CREDIT_TAX_SIDE_CATEGORIES.contains(baseCategory)) {
            return "CR";
        }
        return "DR";
    }

    private static String determineTaxSide(String baseCategory, LedgerTaxMeta partyMeta) {
        return determineTaxSide(baseCategory);
    }

    private static TdsNatureRow matchTdsNature(List<TdsNatureRow> rows, String desiredSection) {
        if (notBlank(desiredSection)) {
            for (TdsNatureRow r : rows) {
                if (r.sectionCode().equalsIgnoreCase(desiredSection.trim())) {
                    return r;
                }
            }
        }
        return rows.getFirst();
    }

    private static String inferSectionFromName(String ledgerName) {
        if (ledgerName == null) {
            return null;
        }
        String up = ledgerName.toUpperCase(Locale.ROOT);
        for (String sec : List.of("194C", "194J", "194H", "194I", "194Q", "206C")) {
            if (up.contains(sec)) {
                return sec;
            }
        }
        return null;
    }

    private static String resolveActiveLowerCert(LedgerTaxMeta party, LocalDate effectiveDate) {
        if (party == null || !notBlank(party.lowerTdsCertNo())) {
            return null;
        }
        if (party.lowerTdsValidFrom() != null && effectiveDate.isBefore(party.lowerTdsValidFrom())) {
            return null;
        }
        if (party.lowerTdsValidTo() != null && effectiveDate.isAfter(party.lowerTdsValidTo())) {
            return null;
        }
        return party.lowerTdsCertNo().trim();
    }

    public static boolean isValidGstinWithMod36(String gstin) {
        if (gstin == null || gstin.isBlank()) {
            return false;
        }
        try {
            ExactMoneyValidator.validatePartyGstin(gstin, null);
            return true;
        } catch (MoneyCraftException ex) {
            return false;
        }
    }

    private static String describeUncertainCode(String code) {
        if (code == null) {
            return "GST statutory validation conflict";
        }
        return switch (code) {
            case "TAX_AMOUNT_MISMATCH", "MANUAL_TAX_OVERRIDE_MISMATCH" ->
                "Booked GST duty amount differs from slab-computed tax (manual override or rounding conflict).";
            case "VOUCHER_LINE_OVERRIDE" ->
                "Voucher line explicitly overrides the inherited 6-tier GST tax rate.";
            case "INVALID_GSTIN_CHECKSUM" ->
                "Party GSTIN fails 15-character structure or ISO-7064 Mod-36 checksum validation (portal-fatal).";
            case "MISSING_PARTY_GSTIN" ->
                "Registered party ledger is missing a valid 15-character GSTIN.";
            case "POS_MISMATCH" ->
                "Booked CGST/SGST vs IGST duty head conflicts with Place of Supply state vs supplier state.";
            case "INVALID_HSN_LENGTH" ->
                "HSN/SAC code is missing or does not satisfy Phase III 4/6/8-digit length requirements.";
            case "UNCLASSIFIED_DUTY_LEDGER_POSTING" ->
                "Voucher posts to a Duties & Taxes ledger with unclassified tax_type (NONE/OTHERS).";
            case "INCOMPLETE_EXPORT_OR_CDN_INFO" ->
                "Export or Credit/Debit Note voucher is missing mandatory shipping bill, port code, or original invoice metadata.";
            default -> "Statutory GST conflict (" + code + ").";
        };
    }

    private static String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) {
                return c.trim();
            }
        }
        return null;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
