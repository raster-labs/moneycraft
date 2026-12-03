package com.raster.moneycraft.reporting.service;

import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.inventory.service.ValuationService;
import com.raster.moneycraft.reporting.dto.ReportingDtos;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
 * Penny-exact Financial &amp; Ageing Statement Engine computing Trial Balance, Trading &amp; P&amp;L A/c,
 * Balance Sheet, MCA Schedule III (Division I &amp; NCE + Excel export), Cash Flow, Funds Flow,
 * Ratio Analysis, and Configurable Bills Outstandings &amp; Ageing.
 * Uses pure BigDecimal arithmetic with zero binary floating-point types.
 */
@Service
public class FinancialStatementService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal DAYS_IN_YEAR = new BigDecimal("365");
    private static final MathContext HIGH_PREC = MathContext.DECIMAL128;

    private static final Set<String> CASH_AND_BANK_GROUPS = Set.of(
        "cash-in-hand",
        "bank accounts",
        "bank od a/c",
        "bank occ a/c"
    );

    private static final Set<String> KNOWN_SCHEDULE_III_CODES = Set.of(
        "SCH3_SHARE_CAPITAL", "EQ_SHARE_CAPITAL",
        "SCH3_RESERVES_AND_SURPLUS", "EQ_RESERVES_SURPLUS",
        "SCH3_BORROWINGS", "SCH3_SECURED_LOANS", "SCH3_UNSECURED_LOANS", "NCL_LONG_TERM_BORROWINGS",
        "NCL_LONG_TERM_PROVISIONS",
        "SCH3_SHORT_TERM_BORROWINGS", "CL_SHORT_TERM_BORROWINGS",
        "SCH3_TRADE_PAYABLES", "CL_TRADE_PAYABLES",
        "SCH3_CURRENT_LIABILITIES", "SCH3_STATUTORY_DUES", "SCH3_INTER_BRANCH", "SCH3_SUSPENSE",
        "CL_OTHER_CURRENT_LIABILITIES",
        "SCH3_PROVISIONS", "CL_SHORT_TERM_PROVISIONS",
        "SCH3_PPE_FIXED_ASSETS", "NCA_PPE_TANGIBLE",
        "SCH3_INVESTMENTS", "NCA_NON_CURRENT_INVESTMENTS",
        "SCH3_SECURITY_DEPOSITS", "SCH3_OTHER_NON_CURRENT_ASSETS", "NCA_LONG_TERM_LOANS_ADVANCES",
        "SCH3_INVENTORIES", "CA_INVENTORIES",
        "SCH3_TRADE_RECEIVABLES", "CA_TRADE_RECEIVABLES",
        "SCH3_CASH_AND_CASH_EQUIVALENTS", "SCH3_BANK_BALANCES", "CA_CASH_AND_EQUIVALENTS",
        "SCH3_LOANS_AND_ADVANCES", "CA_SHORT_TERM_LOANS_ADVANCES",
        "SCH3_CURRENT_ASSETS", "CA_OTHER_CURRENT_ASSETS"
    );

    private final RbacAuthorizationService rbacGuard;
    private final ValuationService valuationService;
    private final JdbcTemplate businessJdbcTemplate;
    private final TransactionTemplate businessTxTemplate;

    public FinancialStatementService(
        RbacAuthorizationService rbacGuard,
        ValuationService valuationService,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this.rbacGuard = rbacGuard;
        this.valuationService = valuationService;
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.businessTxTemplate = new TransactionTemplate(businessTransactionManager);
    }

    // =========================================================================
    // 1. Trial Balance
    // =========================================================================

    public ReportingDtos.TrialBalanceReportDto getTrialBalance(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawFromDate,
        LocalDate rawToDate,
        boolean includeOptional
    ) {
        return getTrialBalance(principal, companyId, rawFromDate, rawToDate, includeOptional, false, "UNITS");
    }

    public ReportingDtos.TrialBalanceReportDto getTrialBalance(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawFromDate,
        LocalDate rawToDate,
        boolean includeOptional,
        boolean includePostDated
    ) {
        return getTrialBalance(principal, companyId, rawFromDate, rawToDate, includeOptional, includePostDated, "UNITS");
    }

    public ReportingDtos.TrialBalanceReportDto getTrialBalance(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawFromDate,
        LocalDate rawToDate,
        boolean includeOptional,
        boolean includePostDated,
        String rawRoundingScale
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(tx -> {
            CompanyMeta company = loadCompanyMeta(companyId);
            LocalDate fromDate = rawFromDate != null ? rawFromDate : company.financialYearFrom();
            LocalDate toDate = rawToDate != null ? rawToDate : defaultFyEnd(company.financialYearFrom());
            validateDateRange(fromDate, toDate);

            String roundingScale = normalizeRoundingScale(rawRoundingScale, "UNITS");
            BigDecimal divisor = roundingDivisor(roundingScale);
            int outScale = outputScale(roundingScale, company.currencyScale());

            LedgerComputationSnapshot snap = computeLedgers(
                companyId, fromDate, toDate, includeOptional, includePostDated
            );
            BigDecimal integratedOpeningStock = company.inventoryIntegrated()
                ? queryTotalStockItemOpeningValue(companyId)
                : BigDecimal.ZERO;

            return assembleTrialBalance(
                fromDate,
                toDate,
                includeOptional,
                includePostDated,
                roundingScale,
                company.inventoryIntegrated(),
                integratedOpeningStock,
                snap,
                divisor,
                outScale
            );
        });
    }

    static ReportingDtos.TrialBalanceReportDto assembleTrialBalance(
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale,
        boolean inventoryIntegrated,
        BigDecimal integratedOpeningStock,
        LedgerComputationSnapshot snap,
        BigDecimal divisor,
        int outScale
    ) {
        BigDecimal openingStockVal = inventoryIntegrated && integratedOpeningStock != null
            && integratedOpeningStock.signum() > 0
            ? integratedOpeningStock
            : BigDecimal.ZERO;

        List<ReportingDtos.TrialBalanceRowDto> ledgerRows = new ArrayList<>();
        BigDecimal totalOpenDr = BigDecimal.ZERO;
        BigDecimal totalOpenCr = BigDecimal.ZERO;
        BigDecimal totalPeriodDr = BigDecimal.ZERO;
        BigDecimal totalPeriodCr = BigDecimal.ZERO;
        BigDecimal totalCloseDr = BigDecimal.ZERO;
        BigDecimal totalCloseCr = BigDecimal.ZERO;

        for (ComputedLedger cl : snap.ledgers()) {
            if (inventoryIntegrated && isUnderNamedBranch(cl.groupId(), "Stock-in-Hand", snap.groupsById())) {
                continue;
            }
            boolean nonZero = cl.openDr().signum() != 0
                || cl.openCr().signum() != 0
                || cl.periodDr().signum() != 0
                || cl.periodCr().signum() != 0
                || cl.closeDr().signum() != 0
                || cl.closeCr().signum() != 0;
            if (!nonZero) {
                continue;
            }
            totalOpenDr = totalOpenDr.add(cl.openDr());
            totalOpenCr = totalOpenCr.add(cl.openCr());
            totalPeriodDr = totalPeriodDr.add(cl.periodDr());
            totalPeriodCr = totalPeriodCr.add(cl.periodCr());
            totalCloseDr = totalCloseDr.add(cl.closeDr());
            totalCloseCr = totalCloseCr.add(cl.closeCr());

            GroupRow grp = cl.groupId() != null ? snap.groupsById().get(cl.groupId()) : null;
            ledgerRows.add(new ReportingDtos.TrialBalanceRowDto(
                cl.id(),
                cl.groupId(),
                grp != null ? grp.name() : "Primary",
                cl.id(),
                cl.name(),
                cl.groupId(),
                cl.aliasCode(),
                cl.name(),
                grp != null ? grp.nature() : "LIABILITIES",
                cl.groupId() == null ? "PROFIT_LOSS" : "LEDGER",
                1,
                fmtScaled(cl.openDr(), divisor, outScale),
                fmtScaled(cl.openCr(), divisor, outScale),
                fmtScaled(cl.periodDr(), divisor, outScale),
                fmtScaled(cl.periodCr(), divisor, outScale),
                fmtScaled(cl.closeDr(), divisor, outScale),
                fmtScaled(cl.closeCr(), divisor, outScale),
                List.of()
            ));
        }

        // Integrated Inventory Opening Stock participates in TB under Current Assets -> Stock-in-Hand
        if (openingStockVal.signum() > 0) {
            totalOpenDr = totalOpenDr.add(openingStockVal);
            totalCloseDr = totalCloseDr.add(openingStockVal);
            GroupRow stockGroup = findGroupByName(snap.groupsById(), "Stock-in-Hand");
            GroupRow caGroup = findGroupByName(snap.groupsById(), "Current Assets");
            GroupRow hostGroup = stockGroup != null ? stockGroup : caGroup;
            ledgerRows.add(new ReportingDtos.TrialBalanceRowDto(
                null,
                hostGroup != null ? hostGroup.id() : null,
                hostGroup != null ? hostGroup.name() : "Stock-in-Hand",
                null,
                "Opening Stock",
                hostGroup != null ? hostGroup.id() : null,
                "OPENING_STOCK",
                "Opening Stock",
                "ASSETS",
                "STOCK",
                1,
                fmtScaled(openingStockVal, divisor, outScale),
                fmtScaled(BigDecimal.ZERO, divisor, outScale),
                fmtScaled(BigDecimal.ZERO, divisor, outScale),
                fmtScaled(BigDecimal.ZERO, divisor, outScale),
                fmtScaled(openingStockVal, divisor, outScale),
                fmtScaled(BigDecimal.ZERO, divisor, outScale),
                List.of()
            ));
        }

        // Unadjusted Forex Gain/Loss: positive = Gain (Credit), negative = Loss (Debit)
        BigDecimal preForex = snap.totalPreForexGainMinusLoss();
        BigDecimal closeForex = snap.totalClosingForexGainMinusLoss();
        BigDecimal openForexDr = preForex.signum() < 0 ? preForex.negate() : BigDecimal.ZERO;
        BigDecimal openForexCr = preForex.signum() > 0 ? preForex : BigDecimal.ZERO;
        BigDecimal unadjForexDr = closeForex.signum() < 0 ? closeForex.negate() : BigDecimal.ZERO;
        BigDecimal unadjForexCr = closeForex.signum() > 0 ? closeForex : BigDecimal.ZERO;

        if (preForex.signum() != 0 || closeForex.signum() != 0) {
            totalOpenDr = totalOpenDr.add(openForexDr);
            totalOpenCr = totalOpenCr.add(openForexCr);
            totalCloseDr = totalCloseDr.add(unadjForexDr);
            totalCloseCr = totalCloseCr.add(unadjForexCr);

            ledgerRows.add(new ReportingDtos.TrialBalanceRowDto(
                null,
                null,
                "Unadjusted Forex Gain/Loss",
                null,
                "Unadjusted Forex Gain/Loss",
                null,
                "UNADJUSTED_FOREX",
                "Unadjusted Forex Gain/Loss",
                closeForex.signum() >= 0 ? "LIABILITIES" : "ASSETS",
                "FOREX",
                0,
                fmtScaled(openForexDr, divisor, outScale),
                fmtScaled(openForexCr, divisor, outScale),
                fmtScaled(BigDecimal.ZERO, divisor, outScale),
                fmtScaled(BigDecimal.ZERO, divisor, outScale),
                fmtScaled(unadjForexDr, divisor, outScale),
                fmtScaled(unadjForexCr, divisor, outScale),
                List.of()
            ));
        }

        List<ReportingDtos.TrialBalanceRowDto> groupRows = buildTrialBalanceGroupTree(
            snap,
            inventoryIntegrated,
            openingStockVal,
            openForexDr,
            openForexCr,
            unadjForexDr,
            unadjForexCr,
            divisor,
            outScale
        );

        BigDecimal diff = totalCloseDr.subtract(totalCloseCr).abs();
        boolean balanced = diff.compareTo(BigDecimal.ZERO) == 0;

        return new ReportingDtos.TrialBalanceReportDto(
            fromDate,
            toDate,
            includeOptional,
            includePostDated,
            roundingScale,
            groupRows,
            ledgerRows,
            fmtScaled(unadjForexDr, divisor, outScale),
            fmtScaled(unadjForexCr, divisor, outScale),
            fmtScaled(totalOpenDr, divisor, outScale),
            fmtScaled(totalOpenCr, divisor, outScale),
            fmtScaled(totalPeriodDr, divisor, outScale),
            fmtScaled(totalPeriodCr, divisor, outScale),
            fmtScaled(totalCloseDr, divisor, outScale),
            fmtScaled(totalCloseCr, divisor, outScale),
            fmtScaled(diff, divisor, outScale),
            balanced
        );
    }

    // =========================================================================
    // 2. Trading & Profit and Loss Account
    // =========================================================================

    public ReportingDtos.ProfitAndLossReportDto getProfitAndLoss(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawFromDate,
        LocalDate rawToDate,
        boolean includeOptional
    ) {
        return getProfitAndLoss(
            principal, companyId, rawFromDate, rawToDate, includeOptional, false, "HORIZONTAL", "UNITS"
        );
    }

    public ReportingDtos.ProfitAndLossReportDto getProfitAndLoss(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawFromDate,
        LocalDate rawToDate,
        boolean includeOptional,
        boolean includePostDated
    ) {
        return getProfitAndLoss(
            principal, companyId, rawFromDate, rawToDate, includeOptional, includePostDated, "HORIZONTAL", "UNITS"
        );
    }

    public ReportingDtos.ProfitAndLossReportDto getProfitAndLoss(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawFromDate,
        LocalDate rawToDate,
        boolean includeOptional,
        boolean includePostDated,
        String rawFormat,
        String rawRoundingScale
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(tx -> {
            CompanyMeta company = loadCompanyMeta(companyId);
            LocalDate fromDate = rawFromDate != null ? rawFromDate : company.financialYearFrom();
            LocalDate toDate = rawToDate != null ? rawToDate : defaultFyEnd(company.financialYearFrom());
            validateDateRange(fromDate, toDate);
            String format = "VERTICAL".equalsIgnoreCase(rawFormat) ? "VERTICAL" : "HORIZONTAL";
            String roundingScale = normalizeRoundingScale(rawRoundingScale, "UNITS");
            return computeProfitAndLossInTx(
                principal, companyId, company, fromDate, toDate, includeOptional, includePostDated, format, roundingScale
            );
        });
    }

    // =========================================================================
    // 3. Balance Sheet
    // =========================================================================

    public ReportingDtos.BalanceSheetReportDto getBalanceSheet(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawAsOfDate,
        String rawFormat,
        boolean includeOptional
    ) {
        return getBalanceSheet(principal, companyId, rawAsOfDate, rawFormat, includeOptional, false, "UNITS");
    }

    public ReportingDtos.BalanceSheetReportDto getBalanceSheet(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawAsOfDate,
        String rawFormat,
        boolean includeOptional,
        boolean includePostDated
    ) {
        return getBalanceSheet(
            principal, companyId, rawAsOfDate, rawFormat, includeOptional, includePostDated, "UNITS"
        );
    }

    public ReportingDtos.BalanceSheetReportDto getBalanceSheet(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawAsOfDate,
        String rawFormat,
        boolean includeOptional,
        boolean includePostDated,
        String rawRoundingScale
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(tx -> {
            CompanyMeta company = loadCompanyMeta(companyId);
            LocalDate asOfDate = rawAsOfDate != null ? rawAsOfDate : defaultFyEnd(company.financialYearFrom());
            String format = "VERTICAL".equalsIgnoreCase(rawFormat) ? "VERTICAL" : "HORIZONTAL";
            String roundingScale = normalizeRoundingScale(rawRoundingScale, "UNITS");
            return computeBalanceSheetInTx(
                principal, companyId, company, asOfDate, format, includeOptional, includePostDated, roundingScale
            );
        });
    }

    // =========================================================================
    // 4. MCA Schedule III (Division I / NCE) & Apache POI Excel Export
    // =========================================================================

    public ReportingDtos.ScheduleIiiReportDto getScheduleIii(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawAsOfDate,
        LocalDate comparativeAsOfDate,
        String rawEntityFormat,
        String rawRoundingScale
    ) {
        return getScheduleIii(
            principal, companyId, rawAsOfDate, comparativeAsOfDate, rawEntityFormat, rawRoundingScale, false, false
        );
    }

    public ReportingDtos.ScheduleIiiReportDto getScheduleIii(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawAsOfDate,
        LocalDate comparativeAsOfDate,
        String rawEntityFormat,
        String rawRoundingScale,
        boolean includeOptional,
        boolean includePostDated
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(tx -> {
            CompanyMeta company = loadCompanyMeta(companyId);
            LocalDate asOfDate = rawAsOfDate != null ? rawAsOfDate : defaultFyEnd(company.financialYearFrom());
            String entityFormat = "NCE".equalsIgnoreCase(rawEntityFormat) ? "NCE" : "DIVISION_I";
            String roundingScale = normalizeRoundingScale(rawRoundingScale, "ACTUAL");

            ScheduleIiiRawBucket cur = computeScheduleIiiBucket(
                principal, companyId, company, asOfDate, includeOptional, includePostDated
            );
            ScheduleIiiRawBucket comp = comparativeAsOfDate != null
                ? computeScheduleIiiBucket(
                    principal, companyId, company, comparativeAsOfDate, includeOptional, includePostDated
                )
                : ScheduleIiiRawBucket.empty();

            return buildScheduleIiiReport(
                company,
                asOfDate,
                comparativeAsOfDate,
                entityFormat,
                roundingScale,
                includeOptional,
                includePostDated,
                cur,
                comp
            );
        });
    }

    public byte[] exportScheduleIiiExcel(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawFromDate,
        LocalDate rawToDate,
        LocalDate rawAsOfDate,
        LocalDate comparativeAsOfDate,
        String rawEntityFormat,
        String rawRoundingScale,
        boolean includeOptional,
        boolean includePostDated
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(tx -> {
            CompanyMeta company = loadCompanyMeta(companyId);
            LocalDate effectiveAsOf = rawAsOfDate != null
                ? rawAsOfDate
                : (rawToDate != null ? rawToDate : defaultFyEnd(company.financialYearFrom()));
            String entityFormat = "NCE".equalsIgnoreCase(rawEntityFormat) ? "NCE" : "DIVISION_I";
            String roundingScale = normalizeRoundingScale(rawRoundingScale, "ACTUAL");

            ScheduleIiiRawBucket cur = computeScheduleIiiBucket(
                principal, companyId, company, effectiveAsOf, includeOptional, includePostDated
            );
            ScheduleIiiRawBucket comp = comparativeAsOfDate != null
                ? computeScheduleIiiBucket(
                    principal, companyId, company, comparativeAsOfDate, includeOptional, includePostDated
                )
                : ScheduleIiiRawBucket.empty();

            ReportingDtos.ScheduleIiiReportDto report = buildScheduleIiiReport(
                company,
                effectiveAsOf,
                comparativeAsOfDate,
                entityFormat,
                roundingScale,
                includeOptional,
                includePostDated,
                cur,
                comp
            );
            return ScheduleIiiExcelExporter.exportWorkbook(company.legalName(), report);
        });
    }

    // =========================================================================
    // 5. Cash Flow Statement
    // =========================================================================

    public ReportingDtos.CashFlowReportDto getCashFlow(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawFromDate,
        LocalDate rawToDate
    ) {
        return getCashFlow(principal, companyId, rawFromDate, rawToDate, false, false, "UNITS");
    }

    public ReportingDtos.CashFlowReportDto getCashFlow(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawFromDate,
        LocalDate rawToDate,
        boolean includeOptional,
        boolean includePostDated,
        String rawRoundingScale
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(tx -> {
            CompanyMeta company = loadCompanyMeta(companyId);
            LocalDate fromDate = rawFromDate != null ? rawFromDate : company.financialYearFrom();
            LocalDate toDate = rawToDate != null ? rawToDate : defaultFyEnd(company.financialYearFrom());
            validateDateRange(fromDate, toDate);
            String roundingScale = normalizeRoundingScale(rawRoundingScale, "UNITS");
            return computeCashFlowInTx(
                companyId, company, fromDate, toDate, includeOptional, includePostDated, roundingScale
            );
        });
    }

    // =========================================================================
    // 6. Funds Flow Statement (Working Capital Changes + Sources & Applications)
    // =========================================================================

    public ReportingDtos.FundsFlowReportDto getFundsFlow(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawFromDate,
        LocalDate rawToDate,
        boolean includeOptional,
        boolean includePostDated,
        String rawRoundingScale
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(tx -> {
            CompanyMeta company = loadCompanyMeta(companyId);
            LocalDate fromDate = rawFromDate != null ? rawFromDate : company.financialYearFrom();
            LocalDate toDate = rawToDate != null ? rawToDate : defaultFyEnd(company.financialYearFrom());
            validateDateRange(fromDate, toDate);
            String roundingScale = normalizeRoundingScale(rawRoundingScale, "UNITS");
            return computeFundsFlowInTx(
                principal, companyId, company, fromDate, toDate, includeOptional, includePostDated, roundingScale
            );
        });
    }

    // =========================================================================
    // 7. Ratio Analysis (Full TallyPrime 7.2 Principal Groups & Ratios)
    // =========================================================================

    public ReportingDtos.RatioAnalysisReportDto getRatios(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawFromDate,
        LocalDate rawToDate
    ) {
        return getRatios(principal, companyId, rawFromDate, rawToDate, false, false, "UNITS");
    }

    public ReportingDtos.RatioAnalysisReportDto getRatios(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawFromDate,
        LocalDate rawToDate,
        boolean includeOptional,
        boolean includePostDated,
        String rawRoundingScale
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(tx -> {
            CompanyMeta company = loadCompanyMeta(companyId);
            LocalDate fromDate = rawFromDate != null ? rawFromDate : company.financialYearFrom();
            LocalDate toDate = rawToDate != null ? rawToDate : defaultFyEnd(company.financialYearFrom());
            validateDateRange(fromDate, toDate);

            String roundingScale = normalizeRoundingScale(rawRoundingScale, "UNITS");
            BigDecimal divisor = roundingDivisor(roundingScale);
            int outScale = outputScale(roundingScale, company.currencyScale());

            ReportingDtos.ProfitAndLossReportDto pnl = computeProfitAndLossInTx(
                principal, companyId, company, fromDate, toDate, includeOptional, includePostDated,
                "HORIZONTAL", "UNITS"
            );
            LedgerComputationSnapshot snap = computeLedgers(
                companyId, fromDate, toDate, includeOptional, includePostDated
            );
            DueTillTodayTotals dueTotals = computeDueTillDateTotals(
                companyId, toDate, snap.groupsById(), includePostDated
            );

            return assembleRatioAnalysis(
                fromDate,
                toDate,
                includeOptional,
                includePostDated,
                roundingScale,
                company.inventoryIntegrated(),
                pnl,
                snap,
                dueTotals.debtorsDueTillToday(),
                dueTotals.creditorsDueTillToday(),
                divisor,
                outScale
            );
        });
    }

    static ReportingDtos.RatioAnalysisReportDto assembleRatioAnalysis(
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale,
        boolean inventoryIntegrated,
        ReportingDtos.ProfitAndLossReportDto pnl,
        LedgerComputationSnapshot snap,
        BigDecimal debtorsDueTillToday,
        BigDecimal creditorsDueTillToday,
        BigDecimal divisor,
        int outScale
    ) {
        BigDecimal openingStock = new BigDecimal(pnl.openingStockValue());
        BigDecimal closingStock = inventoryIntegrated
            ? new BigDecimal(pnl.closingStockValue())
            : sumGroupNetDrMinusCr(snap, "Stock-in-Hand", false).max(BigDecimal.ZERO);

        BigDecimal cashInHand = sumGroupNetDrMinusCr(snap, "Cash-in-Hand", false);
        BigDecimal bankAccounts = sumGroupNetDrMinusCr(snap, "Bank Accounts", false);
        BigDecimal bankOdAc = sumGroupNetDrMinusCr(snap, "Bank OD A/c", false).negate()
            .add(sumGroupNetDrMinusCr(snap, "Bank OCC A/c", false).negate());
        BigDecimal sundryDebtors = sumGroupNetDrMinusCr(snap, "Sundry Debtors", false);
        BigDecimal sundryCreditors = sumGroupNetDrMinusCr(snap, "Sundry Creditors", false).negate();

        BigDecimal currentAssets = inventoryIntegrated
            ? sumGroupNetDrMinusCr(snap, "Current Assets", true).add(closingStock)
            : sumGroupNetDrMinusCr(snap, "Current Assets", false);
        BigDecimal currentLiabilities = sumGroupNetDrMinusCr(snap, "Current Liabilities", false).negate();
        BigDecimal loansLiability = sumGroupNetDrMinusCr(snap, "Loans (Liability)", false).negate();
        BigDecimal capitalAccount = sumGroupNetDrMinusCr(snap, "Capital Account", false).negate();
        BigDecimal pnlOrphanCr = BigDecimal.ZERO;
        for (ComputedLedger cl : snap.ledgers()) {
            if (cl.groupId() == null) {
                pnlOrphanCr = pnlOrphanCr.add(cl.closeCr().subtract(cl.closeDr()));
            }
        }
        BigDecimal netProfit = new BigDecimal(pnl.signedNetProfit());
        BigDecimal equity = capitalAccount.add(pnlOrphanCr).add(netProfit);

        BigDecimal workingCapital = currentAssets.subtract(currentLiabilities);
        BigDecimal quickAssets = currentAssets.subtract(closingStock);
        BigDecimal sales = new BigDecimal(pnl.salesTotal());
        BigDecimal purchases = new BigDecimal(pnl.purchaseTotal());
        BigDecimal directExpenses = new BigDecimal(pnl.directExpensesTotal());
        BigDecimal indirectExpenses = new BigDecimal(pnl.indirectExpensesTotal());
        BigDecimal grossProfit = new BigDecimal(pnl.grossProfit()).subtract(new BigDecimal(pnl.grossLoss()));
        BigDecimal cogs = openingStock.add(purchases).add(directExpenses).subtract(closingStock);
        BigDecimal operatingCost = cogs.add(indirectExpenses);
        BigDecimal avgInventory = openingStock.add(closingStock).divide(new BigDecimal("2"), HIGH_PREC);

        BigDecimal currentRatio = safeDivide(currentAssets, currentLiabilities, 2);
        BigDecimal quickRatio = safeDivide(quickAssets, currentLiabilities, 2);
        BigDecimal debtEquityRatio = safeDivide(loansLiability, equity, 2);
        BigDecimal grossProfitPct = safeDivide(grossProfit.multiply(HUNDRED), sales, 2);
        BigDecimal netProfitPct = safeDivide(netProfit.multiply(HUNDRED), sales, 2);
        BigDecimal operatingCostPct = safeDivide(operatingCost.multiply(HUNDRED), sales, 2);
        BigDecimal workingCapitalTurnover = safeDivide(sales, workingCapital, 2);
        BigDecimal returnOnInvestmentPct = safeDivide(netProfit.multiply(HUNDRED), equity, 2);
        BigDecimal returnOnWcPct = safeDivide(netProfit.multiply(HUNDRED), workingCapital, 2);
        BigDecimal invTurnover = safeDivide(cogs.max(BigDecimal.ZERO), avgInventory, 2);
        BigDecimal recvDays = safeDivide(sundryDebtors.multiply(DAYS_IN_YEAR), sales, 2);

        UUID caId = groupIdByName(snap.groupsById(), "Current Assets");
        UUID clId = groupIdByName(snap.groupsById(), "Current Liabilities");
        UUID cashId = groupIdByName(snap.groupsById(), "Cash-in-Hand");
        UUID bankId = groupIdByName(snap.groupsById(), "Bank Accounts");
        UUID bankOdId = groupIdByName(snap.groupsById(), "Bank OD A/c");
        UUID debtorsId = groupIdByName(snap.groupsById(), "Sundry Debtors");
        UUID creditorsId = groupIdByName(snap.groupsById(), "Sundry Creditors");
        UUID salesId = groupIdByName(snap.groupsById(), "Sales Accounts");
        UUID purchId = groupIdByName(snap.groupsById(), "Purchase Accounts");
        UUID stockId = groupIdByName(snap.groupsById(), "Stock-in-Hand");
        UUID loansId = groupIdByName(snap.groupsById(), "Loans (Liability)");
        UUID capitalId = groupIdByName(snap.groupsById(), "Capital Account");

        List<ReportingDtos.RatioAnalysisItemDto> items = List.of(
            new ReportingDtos.RatioAnalysisItemDto(
                "WORKING_CAPITAL", "Working Capital", "PRINCIPAL_GROUP",
                fmtScaled(workingCapital, divisor, outScale), "AMOUNT", caId, "/app/reports/balance-sheet"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "CASH_IN_HAND", "Cash-in-Hand", "PRINCIPAL_GROUP",
                fmtScaled(cashInHand, divisor, outScale), "AMOUNT", cashId, "/app/reports/trial-balance"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "BANK_ACCOUNTS", "Bank Accounts", "PRINCIPAL_GROUP",
                fmtScaled(bankAccounts, divisor, outScale), "AMOUNT", bankId, "/app/reports/trial-balance"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "BANK_OD_AC", "Bank OD A/c", "PRINCIPAL_GROUP",
                fmtScaled(bankOdAc, divisor, outScale), "AMOUNT", bankOdId, "/app/reports/trial-balance"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "SUNDRY_DEBTORS", "Sundry Debtors", "PRINCIPAL_GROUP",
                fmtScaled(sundryDebtors, divisor, outScale), "AMOUNT", debtorsId, "/app/reports/trial-balance"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "DEBTORS_DUE_TILL_TODAY", "Sundry Debtors (Due till today)", "PRINCIPAL_GROUP",
                fmtScaled(debtorsDueTillToday, divisor, outScale), "AMOUNT", debtorsId,
                "/app/reports/bills-receivable"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "SUNDRY_CREDITORS", "Sundry Creditors", "PRINCIPAL_GROUP",
                fmtScaled(sundryCreditors, divisor, outScale), "AMOUNT", creditorsId, "/app/reports/trial-balance"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "CREDITORS_DUE_TILL_TODAY", "Sundry Creditors (Due till today)", "PRINCIPAL_GROUP",
                fmtScaled(creditorsDueTillToday, divisor, outScale), "AMOUNT", creditorsId,
                "/app/reports/bills-payable"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "SALES_ACCOUNTS", "Sales Accounts", "PRINCIPAL_GROUP",
                fmtScaled(sales, divisor, outScale), "AMOUNT", salesId, "/app/reports/trial-balance"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "PURCHASE_ACCOUNTS", "Purchase Accounts", "PRINCIPAL_GROUP",
                fmtScaled(purchases, divisor, outScale), "AMOUNT", purchId, "/app/reports/trial-balance"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "STOCK_IN_HAND", "Stock-in-Hand", "PRINCIPAL_GROUP",
                fmtScaled(closingStock, divisor, outScale), "AMOUNT", stockId, "/app/reports/stock-summary"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "NET_PROFIT", "Nett Profit", "PRINCIPAL_GROUP",
                fmtScaled(netProfit, divisor, outScale), "AMOUNT", null, "/app/reports/profit-and-loss"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "WORKING_CAPITAL_TURNOVER", "Wkg. Capital Turnover", "PRINCIPAL_GROUP",
                fmt(workingCapitalTurnover, 2), "TIMES", caId, "/app/reports/balance-sheet"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "INVENTORY_TURNOVER", "Inventory Turnover", "PRINCIPAL_GROUP",
                fmt(invTurnover, 2), "TIMES", stockId, "/app/reports/stock-summary"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "CURRENT_RATIO", "Current Ratio", "PRINCIPAL_RATIO",
                fmt(currentRatio, 2), "RATIO", caId, "/app/reports/balance-sheet"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "QUICK_RATIO", "Quick Ratio", "PRINCIPAL_RATIO",
                fmt(quickRatio, 2), "RATIO", clId, "/app/reports/balance-sheet"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "DEBT_EQUITY_RATIO", "Debt/Equity Ratio", "PRINCIPAL_RATIO",
                fmt(debtEquityRatio, 2), "RATIO", loansId, "/app/reports/balance-sheet"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "GROSS_PROFIT_PCT", "Gross Profit %", "PRINCIPAL_RATIO",
                fmt(grossProfitPct, 2), "PERCENT", salesId, "/app/reports/profit-and-loss"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "NET_PROFIT_PCT", "Nett Profit %", "PRINCIPAL_RATIO",
                fmt(netProfitPct, 2), "PERCENT", null, "/app/reports/profit-and-loss"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "OPERATING_COST_PCT", "Operating Cost %", "PRINCIPAL_RATIO",
                fmt(operatingCostPct, 2), "PERCENT", purchId, "/app/reports/profit-and-loss"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "RECEIVABLE_TURNOVER_DAYS", "Recv. Turnover in days", "PRINCIPAL_RATIO",
                fmt(recvDays, 2), "DAYS", debtorsId, "/app/reports/bills-receivable"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "RETURN_ON_INVESTMENT_PCT", "Return on Investment %", "PRINCIPAL_RATIO",
                fmt(returnOnInvestmentPct, 2), "PERCENT", capitalId, "/app/reports/balance-sheet"
            ),
            new ReportingDtos.RatioAnalysisItemDto(
                "RETURN_ON_WORKING_CAPITAL_PCT", "Return on Wkg. Capital %", "PRINCIPAL_RATIO",
                fmt(returnOnWcPct, 2), "PERCENT", caId, "/app/reports/balance-sheet"
            )
        );

        return new ReportingDtos.RatioAnalysisReportDto(
            fromDate,
            toDate,
            includeOptional,
            includePostDated,
            roundingScale,
            fmtScaled(workingCapital, divisor, outScale),
            fmtScaled(cashInHand, divisor, outScale),
            fmtScaled(bankAccounts, divisor, outScale),
            fmtScaled(bankOdAc, divisor, outScale),
            fmtScaled(sundryDebtors, divisor, outScale),
            fmtScaled(debtorsDueTillToday, divisor, outScale),
            fmtScaled(sundryCreditors, divisor, outScale),
            fmtScaled(creditorsDueTillToday, divisor, outScale),
            fmtScaled(sales, divisor, outScale),
            fmtScaled(purchases, divisor, outScale),
            fmtScaled(closingStock, divisor, outScale),
            fmtScaled(netProfit, divisor, outScale),
            fmt(workingCapitalTurnover, 2),
            fmt(invTurnover, 2),
            fmt(currentRatio, 2),
            fmt(quickRatio, 2),
            fmt(debtEquityRatio, 2),
            fmt(grossProfitPct, 2),
            fmt(netProfitPct, 2),
            fmt(operatingCostPct, 2),
            fmt(recvDays, 2),
            fmt(returnOnInvestmentPct, 2),
            fmt(returnOnWcPct, 2),
            items
        );
    }

    // =========================================================================
    // 8. Configurable Bills Outstandings & Ageing (Bill-Date / Due-Date / Buckets / On-Account)
    // =========================================================================

    public ReportingDtos.AgeingReportDto getAgeing(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String rawType,
        LocalDate rawAsOfDate
    ) {
        return getAgeing(
            principal, companyId, rawType, rawAsOfDate, "DUE_DATE", null, null, null, false, false, "UNITS"
        );
    }

    public ReportingDtos.AgeingReportDto getAgeing(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String rawType,
        LocalDate rawAsOfDate,
        String rawAgeingBy,
        String rawBuckets,
        UUID ledgerId,
        UUID groupId,
        boolean includeOptional,
        boolean includePostDated,
        String rawRoundingScale
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(tx -> {
            CompanyMeta company = loadCompanyMeta(companyId);
            LocalDate asOfDate = rawAsOfDate != null ? rawAsOfDate : defaultFyEnd(company.financialYearFrom());
            String type = normalizeAgeingType(rawType);
            String ageingBy = "BILL_DATE".equalsIgnoreCase(rawAgeingBy) ? "BILL_DATE" : "DUE_DATE";
            String roundingScale = normalizeRoundingScale(rawRoundingScale, "UNITS");
            return computeAgeingInTx(
                companyId, company, type, asOfDate, ageingBy, rawBuckets, ledgerId, groupId,
                includeOptional, includePostDated, roundingScale
            );
        });
    }

    // =========================================================================
    // Internal Computation Engines
    // =========================================================================

    private ReportingDtos.ProfitAndLossReportDto computeProfitAndLossInTx(
        MoneyCraftPrincipal principal,
        UUID companyId,
        CompanyMeta company,
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String format,
        String roundingScale
    ) {
        BigDecimal divisor = roundingDivisor(roundingScale);
        int outScale = outputScale(roundingScale, company.currencyScale());
        LedgerComputationSnapshot snap = computeLedgers(
            companyId, fromDate, toDate, includeOptional, includePostDated
        );
        boolean includeRevenueOpening = !fromDate.isAfter(company.booksBeginningFrom());

        BigDecimal openingStock;
        BigDecimal closingStock;
        if (company.inventoryIntegrated()) {
            int stockItemCount = countActiveStockItems(companyId);
            if (stockItemCount > 0) {
                LocalDate valStart = earliestValuationStart(companyId, company);
                if (toDate.isBefore(valStart)) {
                    openingStock = BigDecimal.ZERO;
                    closingStock = BigDecimal.ZERO;
                } else {
                    if (!fromDate.isAfter(company.booksBeginningFrom()) || fromDate.minusDays(1).isBefore(valStart)) {
                        openingStock = queryTotalStockItemOpeningValue(companyId);
                    } else {
                        openingStock = new BigDecimal(
                            valuationService.getStockSummary(
                                principal, companyId, valStart, fromDate.minusDays(1), null, null
                            ).totalClosingValue()
                        );
                    }
                    closingStock = new BigDecimal(
                        valuationService.getStockSummary(
                            principal, companyId, valStart, toDate, null, null
                        ).totalClosingValue()
                    );
                }
            } else {
                openingStock = BigDecimal.ZERO;
                closingStock = BigDecimal.ZERO;
            }
        } else {
            BigDecimal stockLedgerOpening = BigDecimal.ZERO;
            for (ComputedLedger cl : snap.ledgers()) {
                if (isUnderNamedBranch(cl.groupId(), "Stock-in-Hand", snap.groupsById())) {
                    BigDecimal netOpen = cl.openDr().subtract(cl.openCr());
                    if (netOpen.signum() > 0) {
                        stockLedgerOpening = stockLedgerOpening.add(netOpen);
                    }
                }
            }
            openingStock = stockLedgerOpening;
            closingStock = stockLedgerOpening;
        }

        return assembleProfitAndLoss(
            fromDate,
            toDate,
            format,
            roundingScale,
            includeOptional,
            includePostDated,
            includeRevenueOpening,
            openingStock,
            closingStock,
            snap,
            divisor,
            outScale
        );
    }

    static ReportingDtos.ProfitAndLossReportDto assembleProfitAndLoss(
        LocalDate fromDate,
        LocalDate toDate,
        String format,
        String roundingScale,
        boolean includeOptional,
        boolean includePostDated,
        boolean includeRevenueOpening,
        BigDecimal openingStock,
        BigDecimal closingStock,
        LedgerComputationSnapshot snap,
        BigDecimal divisor,
        int outScale
    ) {
        List<GroupRow> pnlRootGroups = snap.groupsById().values().stream()
            .filter(g -> g.parentGroupId() == null && ("INCOME".equals(g.nature()) || "EXPENSES".equals(g.nature())))
            .sorted(Comparator.comparingInt(GroupRow::sortOrder).thenComparing(GroupRow::name))
            .toList();

        List<PnlGroupNode> salesNodes = new ArrayList<>();
        List<PnlGroupNode> directIncomeNodes = new ArrayList<>();
        List<PnlGroupNode> purchaseNodes = new ArrayList<>();
        List<PnlGroupNode> directExpenseNodes = new ArrayList<>();
        List<PnlGroupNode> indirectExpenseNodes = new ArrayList<>();
        List<PnlGroupNode> indirectIncomeNodes = new ArrayList<>();

        BigDecimal salesTotal = BigDecimal.ZERO;
        BigDecimal directIncomesTotal = BigDecimal.ZERO;
        BigDecimal purchaseTotal = BigDecimal.ZERO;
        BigDecimal directExpensesTotal = BigDecimal.ZERO;
        BigDecimal indirectExpensesTotal = BigDecimal.ZERO;
        BigDecimal indirectIncomesTotal = BigDecimal.ZERO;

        for (GroupRow root : pnlRootGroups) {
            boolean creditNature = "INCOME".equals(root.nature());
            PnlGroupNode node = buildPnlGroupNode(root, snap, includeRevenueOpening, creditNature);
            if (node.amount().signum() == 0 && node.children().isEmpty()) {
                continue;
            }
            if (creditNature && root.affectsGrossProfit()) {
                if ("Sales Accounts".equalsIgnoreCase(root.name())) {
                    salesTotal = salesTotal.add(node.amount());
                    salesNodes.add(node);
                } else {
                    directIncomesTotal = directIncomesTotal.add(node.amount());
                    directIncomeNodes.add(node);
                }
            } else if (!creditNature && root.affectsGrossProfit()) {
                if ("Purchase Accounts".equalsIgnoreCase(root.name())) {
                    purchaseTotal = purchaseTotal.add(node.amount());
                    purchaseNodes.add(node);
                } else {
                    directExpensesTotal = directExpensesTotal.add(node.amount());
                    directExpenseNodes.add(node);
                }
            } else if (creditNature) {
                indirectIncomesTotal = indirectIncomesTotal.add(node.amount());
                indirectIncomeNodes.add(node);
            } else {
                indirectExpensesTotal = indirectExpensesTotal.add(node.amount());
                indirectExpenseNodes.add(node);
            }
        }

        BigDecimal tradingSigned = salesTotal
            .add(directIncomesTotal)
            .add(closingStock)
            .subtract(openingStock)
            .subtract(purchaseTotal)
            .subtract(directExpensesTotal);
        BigDecimal grossProfit = tradingSigned.signum() > 0 ? tradingSigned : BigDecimal.ZERO;
        BigDecimal grossLoss = tradingSigned.signum() < 0 ? tradingSigned.negate() : BigDecimal.ZERO;

        BigDecimal signedNetProfit = tradingSigned.add(indirectIncomesTotal).subtract(indirectExpensesTotal);
        BigDecimal netProfit = signedNetProfit.signum() > 0 ? signedNetProfit : BigDecimal.ZERO;
        BigDecimal netLoss = signedNetProfit.signum() < 0 ? signedNetProfit.negate() : BigDecimal.ZERO;

        List<ReportingDtos.FinancialStatementLineDto> tradingDrLines = new ArrayList<>();
        if (openingStock.signum() != 0) {
            tradingDrLines.add(new ReportingDtos.FinancialStatementLineDto(
                "OPENING_STOCK", "STOCK", "OPENING_STOCK", "Opening Stock",
                fmtScaled(openingStock, divisor, outScale), null, null, null, List.of(),
                pctOfSales(openingStock, salesTotal)
            ));
        }
        for (PnlGroupNode node : purchaseNodes) {
            tradingDrLines.add(toPnlDto(node, "PURCHASES", salesTotal, divisor, outScale));
        }
        for (PnlGroupNode node : directExpenseNodes) {
            tradingDrLines.add(toPnlDto(node, "DIRECT_EXPENSES", salesTotal, divisor, outScale));
        }
        if (grossProfit.signum() > 0) {
            tradingDrLines.add(new ReportingDtos.FinancialStatementLineDto(
                "GROSS_PROFIT_CO", "PROFIT_LOSS", "GROSS_PROFIT", "Gross Profit c/o",
                fmtScaled(grossProfit, divisor, outScale), null, null, null, List.of(),
                pctOfSales(grossProfit, salesTotal)
            ));
        }

        List<ReportingDtos.FinancialStatementLineDto> tradingCrLines = new ArrayList<>();
        for (PnlGroupNode node : salesNodes) {
            tradingCrLines.add(toPnlDto(node, "SALES", salesTotal, divisor, outScale));
        }
        for (PnlGroupNode node : directIncomeNodes) {
            tradingCrLines.add(toPnlDto(node, "DIRECT_INCOMES", salesTotal, divisor, outScale));
        }
        if (closingStock.signum() != 0) {
            tradingCrLines.add(new ReportingDtos.FinancialStatementLineDto(
                "CLOSING_STOCK", "STOCK", "CLOSING_STOCK", "Closing Stock",
                fmtScaled(closingStock, divisor, outScale), null, null, null, List.of(),
                pctOfSales(closingStock, salesTotal)
            ));
        }
        if (grossLoss.signum() > 0) {
            tradingCrLines.add(new ReportingDtos.FinancialStatementLineDto(
                "GROSS_LOSS_CO", "PROFIT_LOSS", "GROSS_LOSS", "Gross Loss c/o",
                fmtScaled(grossLoss, divisor, outScale), null, null, null, List.of(),
                pctOfSales(grossLoss, salesTotal)
            ));
        }

        BigDecimal tradingTotal = openingStock
            .add(purchaseTotal)
            .add(directExpensesTotal)
            .add(grossProfit);

        List<ReportingDtos.FinancialStatementLineDto> pnlDrLines = new ArrayList<>();
        if (grossLoss.signum() > 0) {
            pnlDrLines.add(new ReportingDtos.FinancialStatementLineDto(
                "GROSS_LOSS_BF", "PROFIT_LOSS", "GROSS_LOSS_BF", "Gross Loss b/f",
                fmtScaled(grossLoss, divisor, outScale), null, null, null, List.of(),
                pctOfSales(grossLoss, salesTotal)
            ));
        }
        for (PnlGroupNode node : indirectExpenseNodes) {
            pnlDrLines.add(toPnlDto(node, "INDIRECT_EXPENSES", salesTotal, divisor, outScale));
        }
        if (netProfit.signum() > 0) {
            pnlDrLines.add(new ReportingDtos.FinancialStatementLineDto(
                "NET_PROFIT", "PROFIT_LOSS", "NET_PROFIT", "Net Profit",
                fmtScaled(netProfit, divisor, outScale), null, null, null, List.of(),
                pctOfSales(netProfit, salesTotal)
            ));
        }

        List<ReportingDtos.FinancialStatementLineDto> pnlCrLines = new ArrayList<>();
        if (grossProfit.signum() > 0) {
            pnlCrLines.add(new ReportingDtos.FinancialStatementLineDto(
                "GROSS_PROFIT_BF", "PROFIT_LOSS", "GROSS_PROFIT_BF", "Gross Profit b/f",
                fmtScaled(grossProfit, divisor, outScale), null, null, null, List.of(),
                pctOfSales(grossProfit, salesTotal)
            ));
        }
        for (PnlGroupNode node : indirectIncomeNodes) {
            pnlCrLines.add(toPnlDto(node, "INDIRECT_INCOMES", salesTotal, divisor, outScale));
        }
        if (netLoss.signum() > 0) {
            pnlCrLines.add(new ReportingDtos.FinancialStatementLineDto(
                "NET_LOSS", "PROFIT_LOSS", "NET_LOSS", "Net Loss",
                fmtScaled(netLoss, divisor, outScale), null, null, null, List.of(),
                pctOfSales(netLoss, salesTotal)
            ));
        }

        BigDecimal pnlTotal = grossLoss.add(indirectExpensesTotal).add(netProfit);

        return new ReportingDtos.ProfitAndLossReportDto(
            fromDate,
            toDate,
            format,
            roundingScale,
            includeOptional,
            includePostDated,
            fmtScaled(openingStock, divisor, outScale),
            fmtScaled(closingStock, divisor, outScale),
            fmtScaled(salesTotal, divisor, outScale),
            fmtScaled(purchaseTotal, divisor, outScale),
            fmtScaled(directExpensesTotal, divisor, outScale),
            fmtScaled(directIncomesTotal, divisor, outScale),
            fmtScaled(indirectExpensesTotal, divisor, outScale),
            fmtScaled(indirectIncomesTotal, divisor, outScale),
            tradingDrLines,
            tradingCrLines,
            fmtScaled(tradingTotal, divisor, outScale),
            fmtScaled(grossProfit, divisor, outScale),
            fmtScaled(grossLoss, divisor, outScale),
            pnlDrLines,
            pnlCrLines,
            fmtScaled(pnlTotal, divisor, outScale),
            fmtScaled(netProfit, divisor, outScale),
            fmtScaled(netLoss, divisor, outScale),
            fmtScaled(signedNetProfit, divisor, outScale)
        );
    }

    private static PnlGroupNode buildPnlGroupNode(
        GroupRow group,
        LedgerComputationSnapshot snap,
        boolean includeRevenueOpening,
        boolean creditNature
    ) {
        BigDecimal total = BigDecimal.ZERO;
        List<PnlGroupNode> children = new ArrayList<>();

        for (GroupRow sub : snap.childGroupsByParent().getOrDefault(group.id(), List.of())) {
            PnlGroupNode subNode = buildPnlGroupNode(sub, snap, includeRevenueOpening, creditNature);
            if (subNode.amount().signum() != 0 || !subNode.children().isEmpty()) {
                total = total.add(subNode.amount());
                children.add(subNode);
            }
        }

        for (ComputedLedger cl : snap.ledgersByGroup().getOrDefault(group.id(), List.of())) {
            BigDecimal dr = cl.periodDr().add(includeRevenueOpening ? cl.initOpenDr() : BigDecimal.ZERO);
            BigDecimal cr = cl.periodCr().add(includeRevenueOpening ? cl.initOpenCr() : BigDecimal.ZERO);
            if (dr.signum() == 0 && cr.signum() == 0) {
                continue;
            }
            BigDecimal amt = creditNature ? cr.subtract(dr) : dr.subtract(cr);
            total = total.add(amt);
            children.add(new PnlGroupNode(
                cl.id().toString(),
                "LEDGER",
                cl.aliasCode(),
                cl.name(),
                amt,
                cl.id(),
                group.id(),
                List.of()
            ));
        }

        return new PnlGroupNode(
            group.id().toString(),
            "GROUP",
            group.aliasCode(),
            group.name(),
            total,
            null,
            group.id(),
            children
        );
    }

    private static ReportingDtos.FinancialStatementLineDto toPnlDto(
        PnlGroupNode node,
        String fallbackCode,
        BigDecimal salesTotal,
        BigDecimal divisor,
        int outScale
    ) {
        List<ReportingDtos.FinancialStatementLineDto> childDtos = node.children().stream()
            .map(c -> toPnlDto(c, c.code() != null ? c.code() : c.lineType(), salesTotal, divisor, outScale))
            .toList();
        String code = node.code() != null && !node.code().isBlank() ? node.code() : fallbackCode;
        return new ReportingDtos.FinancialStatementLineDto(
            node.id(),
            node.lineType(),
            code,
            node.name(),
            fmtScaled(node.amount(), divisor, outScale),
            null,
            node.ledgerId(),
            node.groupId(),
            childDtos,
            pctOfSales(node.amount(), salesTotal)
        );
    }

    private ReportingDtos.BalanceSheetReportDto computeBalanceSheetInTx(
        MoneyCraftPrincipal principal,
        UUID companyId,
        CompanyMeta company,
        LocalDate asOfDate,
        String format,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale
    ) {
        BigDecimal divisor = roundingDivisor(roundingScale);
        int outScale = outputScale(roundingScale, company.currencyScale());

        LocalDate cumulativeStart = earliestValuationStart(companyId, company);
        if (asOfDate.isBefore(cumulativeStart)) {
            cumulativeStart = asOfDate;
        }
        ReportingDtos.ProfitAndLossReportDto cumPnl = computeProfitAndLossInTx(
            principal, companyId, company, cumulativeStart, asOfDate, includeOptional, includePostDated,
            "HORIZONTAL", "UNITS"
        );
        LedgerComputationSnapshot snap = computeLedgers(
            companyId, cumulativeStart, asOfDate, includeOptional, includePostDated
        );
        BigDecimal integratedOpeningStock = company.inventoryIntegrated()
            ? queryTotalStockItemOpeningValue(companyId)
            : BigDecimal.ZERO;
        BigDecimal closingStock = company.inventoryIntegrated()
            ? new BigDecimal(cumPnl.closingStockValue())
            : sumGroupNetDrMinusCr(snap, "Stock-in-Hand", false).max(BigDecimal.ZERO);

        return assembleBalanceSheet(
            asOfDate,
            format,
            roundingScale,
            includeOptional,
            includePostDated,
            company.inventoryIntegrated(),
            integratedOpeningStock,
            closingStock,
            new BigDecimal(cumPnl.signedNetProfit()),
            snap,
            divisor,
            outScale
        );
    }

    static ReportingDtos.BalanceSheetReportDto assembleBalanceSheet(
        LocalDate asOfDate,
        String format,
        String roundingScale,
        boolean includeOptional,
        boolean includePostDated,
        boolean inventoryIntegrated,
        BigDecimal integratedOpeningStock,
        BigDecimal closingStock,
        BigDecimal cumulativeSignedNetProfit,
        LedgerComputationSnapshot snap,
        BigDecimal divisor,
        int outScale
    ) {
        List<ReportingDtos.FinancialStatementLineDto> liabilityLines = new ArrayList<>();
        List<ReportingDtos.FinancialStatementLineDto> assetLines = new ArrayList<>();
        BigDecimal totalLiabilities = BigDecimal.ZERO;
        BigDecimal totalAssets = BigDecimal.ZERO;

        List<GroupRow> topGroups = snap.groupsById().values().stream()
            .filter(g -> g.parentGroupId() == null && ("LIABILITIES".equals(g.nature()) || "ASSETS".equals(g.nature())))
            .sorted(Comparator.comparingInt(GroupRow::sortOrder).thenComparing(GroupRow::name))
            .toList();

        for (GroupRow top : topGroups) {
            BigDecimal injectedStock = inventoryIntegrated && "Current Assets".equalsIgnoreCase(top.name())
                ? closingStock
                : BigDecimal.ZERO;
            BsNodeResult node = buildBalanceSheetGroupNode(
                top,
                snap,
                inventoryIntegrated,
                injectedStock,
                divisor,
                outScale
            );
            if (node.signedDrMinusCr().signum() == 0 && node.children().isEmpty()) {
                continue;
            }
            if (node.signedDrMinusCr().signum() < 0) {
                BigDecimal crAmt = node.signedDrMinusCr().negate();
                totalLiabilities = totalLiabilities.add(crAmt);
                liabilityLines.add(new ReportingDtos.FinancialStatementLineDto(
                    top.id().toString(),
                    "GROUP",
                    top.scheduleIiiLineCode(),
                    top.name(),
                    fmtScaled(crAmt, divisor, outScale),
                    null,
                    null,
                    top.id(),
                    node.children()
                ));
            } else if (node.signedDrMinusCr().signum() > 0) {
                BigDecimal drAmt = node.signedDrMinusCr();
                totalAssets = totalAssets.add(drAmt);
                assetLines.add(new ReportingDtos.FinancialStatementLineDto(
                    top.id().toString(),
                    "GROUP",
                    top.scheduleIiiLineCode(),
                    top.name(),
                    fmtScaled(drAmt, divisor, outScale),
                    null,
                    null,
                    top.id(),
                    node.children()
                ));
            }
        }

        // Unadjusted Forex Gain/Loss: positive = Gain (Credit -> Liabilities), negative = Loss (Debit -> Assets)
        BigDecimal closeForex = snap.totalClosingForexGainMinusLoss();
        BigDecimal unadjForexDr = closeForex.signum() < 0 ? closeForex.negate() : BigDecimal.ZERO;
        BigDecimal unadjForexCr = closeForex.signum() > 0 ? closeForex : BigDecimal.ZERO;
        if (unadjForexCr.signum() > 0) {
            totalLiabilities = totalLiabilities.add(unadjForexCr);
            liabilityLines.add(new ReportingDtos.FinancialStatementLineDto(
                "UNADJUSTED_FOREX",
                "FOREX",
                "UNADJUSTED_FOREX",
                "Unadjusted Forex Gain/Loss",
                fmtScaled(unadjForexCr, divisor, outScale),
                null,
                null,
                null,
                List.of()
            ));
        } else if (unadjForexDr.signum() > 0) {
            totalAssets = totalAssets.add(unadjForexDr);
            assetLines.add(new ReportingDtos.FinancialStatementLineDto(
                "UNADJUSTED_FOREX",
                "FOREX",
                "UNADJUSTED_FOREX",
                "Unadjusted Forex Gain/Loss",
                fmtScaled(unadjForexDr, divisor, outScale),
                null,
                null,
                null,
                List.of()
            ));
        }

        // Profit & Loss A/c ledger + cumulative Net Profit / Loss
        BigDecimal pnlLedgerCrMinusDr = BigDecimal.ZERO;
        for (ComputedLedger cl : snap.ledgers()) {
            if (cl.groupId() == null) {
                pnlLedgerCrMinusDr = pnlLedgerCrMinusDr.add(cl.closeCr().subtract(cl.closeDr()));
            }
        }
        BigDecimal cumulativeProfitCr = pnlLedgerCrMinusDr.add(cumulativeSignedNetProfit);
        if (cumulativeProfitCr.signum() > 0) {
            totalLiabilities = totalLiabilities.add(cumulativeProfitCr);
            liabilityLines.add(new ReportingDtos.FinancialStatementLineDto(
                "PROFIT_AND_LOSS_AC",
                "PROFIT_LOSS",
                "EQ_RESERVES_SURPLUS",
                "Profit & Loss A/c",
                fmtScaled(cumulativeProfitCr, divisor, outScale),
                null,
                null,
                null,
                List.of()
            ));
        } else if (cumulativeProfitCr.signum() < 0) {
            BigDecimal lossDr = cumulativeProfitCr.negate();
            totalAssets = totalAssets.add(lossDr);
            assetLines.add(new ReportingDtos.FinancialStatementLineDto(
                "PROFIT_AND_LOSS_AC",
                "PROFIT_LOSS",
                "EQ_RESERVES_SURPLUS",
                "Profit & Loss A/c",
                fmtScaled(lossDr, divisor, outScale),
                null,
                null,
                null,
                List.of()
            ));
        }

        // Difference in Opening Balances (accounting for integrated Opening Stock so balanced books never emit a false diff)
        BigDecimal initDrSum = inventoryIntegrated && integratedOpeningStock != null
            ? integratedOpeningStock
            : BigDecimal.ZERO;
        BigDecimal initCrSum = BigDecimal.ZERO;
        for (ComputedLedger cl : snap.ledgers()) {
            if (inventoryIntegrated && isUnderNamedBranch(cl.groupId(), "Stock-in-Hand", snap.groupsById())) {
                continue;
            }
            initDrSum = initDrSum.add(cl.initOpenDr());
            initCrSum = initCrSum.add(cl.initOpenCr());
        }
        BigDecimal openDiffDrMinusCr = initDrSum.subtract(initCrSum);
        if (openDiffDrMinusCr.signum() > 0) {
            totalLiabilities = totalLiabilities.add(openDiffDrMinusCr);
            liabilityLines.add(new ReportingDtos.FinancialStatementLineDto(
                "OPENING_BALANCE_DIFF",
                "DIFF",
                "DIFF_OPENING",
                "Difference in Opening Balances",
                fmtScaled(openDiffDrMinusCr, divisor, outScale),
                null,
                null,
                null,
                List.of()
            ));
        } else if (openDiffDrMinusCr.signum() < 0) {
            BigDecimal diffAsset = openDiffDrMinusCr.negate();
            totalAssets = totalAssets.add(diffAsset);
            assetLines.add(new ReportingDtos.FinancialStatementLineDto(
                "OPENING_BALANCE_DIFF",
                "DIFF",
                "DIFF_OPENING",
                "Difference in Opening Balances",
                fmtScaled(diffAsset, divisor, outScale),
                null,
                null,
                null,
                List.of()
            ));
        }

        BigDecimal diff = totalLiabilities.subtract(totalAssets).abs();
        boolean balanced = diff.compareTo(BigDecimal.ZERO) == 0;

        return new ReportingDtos.BalanceSheetReportDto(
            asOfDate,
            format,
            roundingScale,
            includeOptional,
            includePostDated,
            liabilityLines,
            assetLines,
            fmtScaled(closingStock, divisor, outScale),
            fmtScaled(cumulativeProfitCr, divisor, outScale),
            fmtScaled(unadjForexDr, divisor, outScale),
            fmtScaled(unadjForexCr, divisor, outScale),
            fmtScaled(openDiffDrMinusCr.abs(), divisor, outScale),
            fmtScaled(totalLiabilities, divisor, outScale),
            fmtScaled(totalAssets, divisor, outScale),
            fmtScaled(diff, divisor, outScale),
            balanced
        );
    }

    private static BsNodeResult buildBalanceSheetGroupNode(
        GroupRow group,
        LedgerComputationSnapshot snap,
        boolean inventoryIntegrated,
        BigDecimal injectedClosingStock,
        BigDecimal divisor,
        int outScale
    ) {
        BigDecimal signedDrMinusCr = BigDecimal.ZERO;
        List<ReportingDtos.FinancialStatementLineDto> children = new ArrayList<>();

        if (inventoryIntegrated && injectedClosingStock.signum() > 0) {
            signedDrMinusCr = signedDrMinusCr.add(injectedClosingStock);
            GroupRow stockGrp = findGroupByName(snap.groupsById(), "Stock-in-Hand");
            children.add(new ReportingDtos.FinancialStatementLineDto(
                "CLOSING_STOCK",
                "STOCK",
                "CA_INVENTORIES",
                "Closing Stock",
                fmtScaled(injectedClosingStock, divisor, outScale),
                null,
                null,
                stockGrp != null ? stockGrp.id() : null,
                List.of()
            ));
        }

        List<GroupRow> subGroups = snap.childGroupsByParent().getOrDefault(group.id(), List.of());
        for (GroupRow childGrp : subGroups) {
            if (inventoryIntegrated && "Stock-in-Hand".equalsIgnoreCase(childGrp.name())) {
                continue;
            }
            BsNodeResult childNode = buildBalanceSheetGroupNode(
                childGrp, snap, inventoryIntegrated, BigDecimal.ZERO, divisor, outScale
            );
            if (childNode.signedDrMinusCr().signum() != 0) {
                signedDrMinusCr = signedDrMinusCr.add(childNode.signedDrMinusCr());
                BigDecimal displayAmt = "LIABILITIES".equals(group.nature())
                    ? childNode.signedDrMinusCr().negate()
                    : childNode.signedDrMinusCr();
                children.add(new ReportingDtos.FinancialStatementLineDto(
                    childGrp.id().toString(),
                    "GROUP",
                    childGrp.scheduleIiiLineCode(),
                    childGrp.name(),
                    fmtScaled(displayAmt, divisor, outScale),
                    null,
                    null,
                    childGrp.id(),
                    childNode.children()
                ));
            }
        }

        if (!inventoryIntegrated || !"Stock-in-Hand".equalsIgnoreCase(group.name())) {
            List<ComputedLedger> directLedgers = snap.ledgersByGroup().getOrDefault(group.id(), List.of());
            for (ComputedLedger cl : directLedgers) {
                BigDecimal ledgerDrMinusCr = cl.closeDr().subtract(cl.closeCr());
                if (ledgerDrMinusCr.signum() == 0) {
                    continue;
                }
                signedDrMinusCr = signedDrMinusCr.add(ledgerDrMinusCr);
                BigDecimal displayAmt = "LIABILITIES".equals(group.nature())
                    ? ledgerDrMinusCr.negate()
                    : ledgerDrMinusCr;
                children.add(new ReportingDtos.FinancialStatementLineDto(
                    cl.id().toString(),
                    "LEDGER",
                    group.scheduleIiiLineCode(),
                    cl.name(),
                    fmtScaled(displayAmt, divisor, outScale),
                    null,
                    cl.id(),
                    group.id(),
                    List.of()
                ));
            }
        }

        return new BsNodeResult(signedDrMinusCr, children);
    }

    // =========================================================================
    // Schedule III Computation Helpers
    // =========================================================================

    private ScheduleIiiRawBucket computeScheduleIiiBucket(
        MoneyCraftPrincipal principal,
        UUID companyId,
        CompanyMeta company,
        LocalDate asOfDate,
        boolean includeOptional,
        boolean includePostDated
    ) {
        LocalDate start = earliestValuationStart(companyId, company);
        if (asOfDate.isBefore(start)) {
            start = asOfDate;
        }
        ReportingDtos.ProfitAndLossReportDto pnl = computeProfitAndLossInTx(
            principal, companyId, company, start, asOfDate, includeOptional, includePostDated,
            "HORIZONTAL", "UNITS"
        );
        LedgerComputationSnapshot snap = computeLedgers(
            companyId, start, asOfDate, includeOptional, includePostDated
        );
        BigDecimal integratedOpeningStock = company.inventoryIntegrated()
            ? queryTotalStockItemOpeningValue(companyId)
            : BigDecimal.ZERO;
        return assembleScheduleIiiBucket(
            company.inventoryIntegrated(),
            company.currencyScale(),
            integratedOpeningStock,
            !start.isAfter(company.booksBeginningFrom()),
            pnl,
            snap
        );
    }

    static ScheduleIiiRawBucket assembleScheduleIiiBucket(
        boolean inventoryIntegrated,
        int currencyScale,
        BigDecimal integratedOpeningStock,
        boolean includeRevenueOpening,
        ReportingDtos.ProfitAndLossReportDto pnl,
        LedgerComputationSnapshot snap
    ) {
        Map<String, BigDecimal> lineTotals = new LinkedHashMap<>();
        Map<String, List<NoteEntry>> lineItems = new LinkedHashMap<>();
        List<ReportingDtos.ScheduleIiiUnmappedLedgerDto> unmapped = new ArrayList<>();

        Map<String, BigDecimal> pnlTotals = new LinkedHashMap<>();
        Map<String, List<NoteEntry>> pnlItems = new LinkedHashMap<>();

        for (ComputedLedger cl : snap.ledgers()) {
            BigDecimal netDrMinusCr = cl.closeDr().subtract(cl.closeCr());
            if (cl.groupId() == null) {
                if (netDrMinusCr.signum() != 0) {
                    BigDecimal crAmt = netDrMinusCr.negate();
                    addScheduleBucket(
                        lineTotals, lineItems, "EQ_RESERVES_SURPLUS",
                        cl.id().toString(), cl.name(), crAmt, "LEDGER", cl.id(), null
                    );
                }
                continue;
            }
            GroupRow grp = snap.groupsById().get(cl.groupId());
            GroupRow top = resolveTopGroup(cl.groupId(), snap.groupsById());
            if (grp == null || top == null) {
                continue;
            }

            if ("INCOME".equals(top.nature()) || "EXPENSES".equals(top.nature())) {
                BigDecimal dr = cl.periodDr().add(includeRevenueOpening ? cl.initOpenDr() : BigDecimal.ZERO);
                BigDecimal cr = cl.periodCr().add(includeRevenueOpening ? cl.initOpenCr() : BigDecimal.ZERO);
                if (dr.signum() == 0 && cr.signum() == 0) {
                    continue;
                }
                if ("INCOME".equals(top.nature())) {
                    BigDecimal amt = cr.subtract(dr);
                    String code = top.affectsGrossProfit() ? "REV_FROM_OPERATIONS" : "OTHER_INCOME";
                    addScheduleBucket(pnlTotals, pnlItems, code, cl.id().toString(), cl.name(), amt, "LEDGER", cl.id(), grp.id());
                } else {
                    BigDecimal amt = dr.subtract(cr);
                    String code = classifyScheduleIiiExpenseCode(cl.name(), grp, top);
                    addScheduleBucket(pnlTotals, pnlItems, code, cl.id().toString(), cl.name(), amt, "LEDGER", cl.id(), grp.id());
                }
                continue;
            }

            if (netDrMinusCr.signum() == 0) {
                continue;
            }
            if (inventoryIntegrated && isUnderNamedBranch(cl.groupId(), "Stock-in-Hand", snap.groupsById())) {
                continue;
            }

            String rawCode = firstNonBlank(grp.scheduleIiiLineCode(), top.scheduleIiiLineCode());
            boolean explicitlyMapped = isKnownScheduleIiiCode(rawCode);
            String code = normalizeScheduleIiiCode(rawCode, top.nature());
            if (!explicitlyMapped) {
                unmapped.add(new ReportingDtos.ScheduleIiiUnmappedLedgerDto(
                    cl.id(),
                    cl.name(),
                    grp.id(),
                    grp.name(),
                    top.nature(),
                    code,
                    fmt(netDrMinusCr.abs(), currencyScale),
                    netDrMinusCr.signum() >= 0 ? "DR" : "CR"
                ));
            }
            if (code.startsWith("EQ_") || code.startsWith("NCL_") || code.startsWith("CL_")) {
                BigDecimal liabAmt = netDrMinusCr.negate();
                addScheduleBucket(lineTotals, lineItems, code, cl.id().toString(), cl.name(), liabAmt, "LEDGER", cl.id(), grp.id());
            } else {
                addScheduleBucket(lineTotals, lineItems, code, cl.id().toString(), cl.name(), netDrMinusCr, "LEDGER", cl.id(), grp.id());
            }
        }

        if (inventoryIntegrated) {
            BigDecimal closingStock = new BigDecimal(pnl.closingStockValue());
            if (closingStock.signum() != 0) {
                GroupRow stockGrp = findGroupByName(snap.groupsById(), "Stock-in-Hand");
                addScheduleBucket(
                    lineTotals, lineItems, "CA_INVENTORIES", "CLOSING_STOCK", "Closing Stock", closingStock,
                    "STOCK", null, stockGrp != null ? stockGrp.id() : null
                );
            }
        }

        // Unadjusted Forex Gain/Loss on Schedule III
        BigDecimal closeForex = snap.totalClosingForexGainMinusLoss();
        if (closeForex.signum() > 0) {
            addScheduleBucket(
                lineTotals, lineItems, "CL_OTHER_CURRENT_LIABILITIES", "UNADJUSTED_FOREX",
                "Unadjusted Forex Gain/Loss", closeForex, "FOREX", null, null
            );
        } else if (closeForex.signum() < 0) {
            addScheduleBucket(
                lineTotals, lineItems, "CA_OTHER_CURRENT_ASSETS", "UNADJUSTED_FOREX",
                "Unadjusted Forex Gain/Loss", closeForex.negate(), "FOREX", null, null
            );
        }

        BigDecimal signedNp = new BigDecimal(pnl.signedNetProfit());
        if (signedNp.signum() != 0) {
            addScheduleBucket(
                lineTotals, lineItems, "EQ_RESERVES_SURPLUS", "CURRENT_PERIOD_PROFIT",
                "Surplus / (Deficit) in Statement of Profit & Loss", signedNp, "PROFIT_LOSS", null, null
            );
        }

        // Opening balance diff if any (including integrated opening stock)
        BigDecimal initDr = inventoryIntegrated && integratedOpeningStock != null
            ? integratedOpeningStock
            : BigDecimal.ZERO;
        BigDecimal initCr = BigDecimal.ZERO;
        for (ComputedLedger cl : snap.ledgers()) {
            if (inventoryIntegrated && isUnderNamedBranch(cl.groupId(), "Stock-in-Hand", snap.groupsById())) {
                continue;
            }
            initDr = initDr.add(cl.initOpenDr());
            initCr = initCr.add(cl.initOpenCr());
        }
        BigDecimal openDiff = initDr.subtract(initCr);
        if (openDiff.signum() != 0) {
            addScheduleBucket(
                lineTotals, lineItems, "EQ_RESERVES_SURPLUS", "OPENING_BALANCE_DIFF",
                "Opening Balance Adjustment", openDiff, "DIFF", null, null
            );
        }

        // Changes in Inventories line for Statement of P&L
        BigDecimal invChange = new BigDecimal(pnl.openingStockValue()).subtract(new BigDecimal(pnl.closingStockValue()));
        if (invChange.signum() != 0) {
            GroupRow stockGrp = findGroupByName(snap.groupsById(), "Stock-in-Hand");
            addScheduleBucket(
                pnlTotals, pnlItems, "CHANGES_IN_INVENTORIES", "CHANGES_IN_INVENTORIES",
                "Opening Stock minus Closing Stock", invChange, "STOCK", null, stockGrp != null ? stockGrp.id() : null
            );
        }

        return new ScheduleIiiRawBucket(lineTotals, lineItems, pnlTotals, pnlItems, unmapped, pnl);
    }

    private static String classifyScheduleIiiExpenseCode(String ledgerName, GroupRow grp, GroupRow top) {
        String rawCode = firstNonBlank(grp.scheduleIiiLineCode(), top.scheduleIiiLineCode()).toUpperCase(Locale.ROOT);
        if (rawCode.contains("EMPLOYEE")) {
            return "EMPLOYEE_BENEFITS_EXPENSE";
        }
        if (rawCode.contains("FINANCE")) {
            return "FINANCE_COSTS";
        }
        if (rawCode.contains("DEPRECIATION")) {
            return "DEPRECIATION_AMORTISATION";
        }
        if (rawCode.contains("TAX_EXPENSE")) {
            return "TAX_EXPENSE";
        }
        if (rawCode.contains("MATERIAL")) {
            return "COST_OF_MATERIALS";
        }
        if ("Purchase Accounts".equalsIgnoreCase(top.name())) {
            return "PURCHASES_STOCK_IN_TRADE";
        }
        String combined = ((ledgerName == null ? "" : ledgerName) + " " + grp.name()).toLowerCase(Locale.ROOT);
        if (combined.contains("salary") || combined.contains("salaries") || combined.contains("wages")
            || combined.contains("employee") || combined.contains("payroll") || combined.contains("staff welfare")
            || combined.contains("provident fund") || combined.contains("gratuity")) {
            return "EMPLOYEE_BENEFITS_EXPENSE";
        }
        if (combined.contains("interest") || combined.contains("finance cost") || combined.contains("bank charge")) {
            return "FINANCE_COSTS";
        }
        if (combined.contains("depreciation") || combined.contains("amortisation") || combined.contains("amortization")) {
            return "DEPRECIATION_AMORTISATION";
        }
        if (combined.contains("income tax") || combined.contains("deferred tax") || combined.contains("provision for tax")) {
            return "TAX_EXPENSE";
        }
        if (combined.contains("raw material") || combined.contains("materials consumed")) {
            return "COST_OF_MATERIALS";
        }
        return "OTHER_EXPENSES";
    }

    private static boolean isKnownScheduleIiiCode(String rawCode) {
        return rawCode != null && !rawCode.isBlank()
            && KNOWN_SCHEDULE_III_CODES.contains(rawCode.trim().toUpperCase(Locale.ROOT));
    }

    private static String normalizeScheduleIiiCode(String rawCode, String topNature) {
        if (rawCode == null || rawCode.isBlank()) {
            return "LIABILITIES".equals(topNature) ? "CL_OTHER_CURRENT_LIABILITIES" : "CA_OTHER_CURRENT_ASSETS";
        }
        String norm = rawCode.trim().toUpperCase(Locale.ROOT);
        return switch (norm) {
            case "SCH3_SHARE_CAPITAL", "EQ_SHARE_CAPITAL" -> "EQ_SHARE_CAPITAL";
            case "SCH3_RESERVES_AND_SURPLUS", "EQ_RESERVES_SURPLUS" -> "EQ_RESERVES_SURPLUS";
            case "SCH3_BORROWINGS", "SCH3_SECURED_LOANS", "SCH3_UNSECURED_LOANS", "NCL_LONG_TERM_BORROWINGS" ->
                "NCL_LONG_TERM_BORROWINGS";
            case "NCL_LONG_TERM_PROVISIONS" -> "NCL_LONG_TERM_PROVISIONS";
            case "SCH3_SHORT_TERM_BORROWINGS", "CL_SHORT_TERM_BORROWINGS" -> "CL_SHORT_TERM_BORROWINGS";
            case "SCH3_TRADE_PAYABLES", "CL_TRADE_PAYABLES" -> "CL_TRADE_PAYABLES";
            case "SCH3_CURRENT_LIABILITIES", "SCH3_STATUTORY_DUES", "SCH3_INTER_BRANCH", "SCH3_SUSPENSE",
                 "CL_OTHER_CURRENT_LIABILITIES" -> "CL_OTHER_CURRENT_LIABILITIES";
            case "SCH3_PROVISIONS", "CL_SHORT_TERM_PROVISIONS" -> "CL_SHORT_TERM_PROVISIONS";
            case "SCH3_PPE_FIXED_ASSETS", "NCA_PPE_TANGIBLE" -> "NCA_PPE_TANGIBLE";
            case "SCH3_INVESTMENTS", "NCA_NON_CURRENT_INVESTMENTS" -> "NCA_NON_CURRENT_INVESTMENTS";
            case "SCH3_SECURITY_DEPOSITS", "SCH3_OTHER_NON_CURRENT_ASSETS", "NCA_LONG_TERM_LOANS_ADVANCES" ->
                "NCA_LONG_TERM_LOANS_ADVANCES";
            case "SCH3_INVENTORIES", "CA_INVENTORIES" -> "CA_INVENTORIES";
            case "SCH3_TRADE_RECEIVABLES", "CA_TRADE_RECEIVABLES" -> "CA_TRADE_RECEIVABLES";
            case "SCH3_CASH_AND_CASH_EQUIVALENTS", "SCH3_BANK_BALANCES", "CA_CASH_AND_EQUIVALENTS" ->
                "CA_CASH_AND_EQUIVALENTS";
            case "SCH3_LOANS_AND_ADVANCES", "CA_SHORT_TERM_LOANS_ADVANCES" -> "CA_SHORT_TERM_LOANS_ADVANCES";
            case "SCH3_CURRENT_ASSETS", "CA_OTHER_CURRENT_ASSETS" -> "CA_OTHER_CURRENT_ASSETS";
            default -> "LIABILITIES".equals(topNature) ? "CL_OTHER_CURRENT_LIABILITIES" : "CA_OTHER_CURRENT_ASSETS";
        };
    }

    static ReportingDtos.ScheduleIiiReportDto buildScheduleIiiReport(
        CompanyMeta company,
        LocalDate asOfDate,
        LocalDate comparativeAsOfDate,
        String entityFormat,
        String roundingScale,
        boolean includeOptional,
        boolean includePostDated,
        ScheduleIiiRawBucket cur,
        ScheduleIiiRawBucket comp
    ) {
        boolean nce = "NCE".equals(entityFormat);
        int outScale = outputScale(roundingScale, company.currencyScale());
        BigDecimal divisor = roundingDivisor(roundingScale);

        List<ScheduleLineSpec> bsSpecs = List.of(
            new ScheduleLineSpec("EQ_SHARE_CAPITAL",
                nce ? "Owners' Capital Account" : "Share Capital",
                nce ? "OWNERS_FUNDS" : "EQUITY"),
            new ScheduleLineSpec("EQ_RESERVES_SURPLUS", "Reserves and Surplus",
                nce ? "OWNERS_FUNDS" : "EQUITY"),
            new ScheduleLineSpec("NCL_LONG_TERM_BORROWINGS", "Long-Term Borrowings", "NON_CURRENT_LIABILITIES"),
            new ScheduleLineSpec("NCL_LONG_TERM_PROVISIONS", "Long-Term Provisions", "NON_CURRENT_LIABILITIES"),
            new ScheduleLineSpec("CL_SHORT_TERM_BORROWINGS", "Short-Term Borrowings", "CURRENT_LIABILITIES"),
            new ScheduleLineSpec("CL_TRADE_PAYABLES", "Trade Payables", "CURRENT_LIABILITIES"),
            new ScheduleLineSpec("CL_OTHER_CURRENT_LIABILITIES", "Other Current Liabilities", "CURRENT_LIABILITIES"),
            new ScheduleLineSpec("CL_SHORT_TERM_PROVISIONS", "Short-Term Provisions", "CURRENT_LIABILITIES"),
            new ScheduleLineSpec("NCA_PPE_TANGIBLE",
                "Property, Plant and Equipment", "NON_CURRENT_ASSETS"),
            new ScheduleLineSpec("NCA_NON_CURRENT_INVESTMENTS", "Non-Current Investments", "NON_CURRENT_ASSETS"),
            new ScheduleLineSpec("NCA_LONG_TERM_LOANS_ADVANCES",
                "Long-Term Loans and Advances", "NON_CURRENT_ASSETS"),
            new ScheduleLineSpec("CA_INVENTORIES", "Inventories", "CURRENT_ASSETS"),
            new ScheduleLineSpec("CA_TRADE_RECEIVABLES", "Trade Receivables", "CURRENT_ASSETS"),
            new ScheduleLineSpec("CA_CASH_AND_EQUIVALENTS", "Cash and Cash Equivalents", "CURRENT_ASSETS"),
            new ScheduleLineSpec("CA_SHORT_TERM_LOANS_ADVANCES",
                "Short-Term Loans and Advances", "CURRENT_ASSETS"),
            new ScheduleLineSpec("CA_OTHER_CURRENT_ASSETS", "Other Current Assets", "CURRENT_ASSETS")
        );

        Map<String, BigDecimal> scaledCur = new LinkedHashMap<>();
        Map<String, BigDecimal> scaledComp = new LinkedHashMap<>();
        BigDecimal eqLiabCur = BigDecimal.ZERO;
        BigDecimal assetsCur = BigDecimal.ZERO;

        for (ScheduleLineSpec spec : bsSpecs) {
            BigDecimal cVal = scaleDiv(cur.lineTotals().getOrDefault(spec.code(), BigDecimal.ZERO), divisor, outScale);
            BigDecimal pVal = scaleDiv(comp.lineTotals().getOrDefault(spec.code(), BigDecimal.ZERO), divisor, outScale);
            scaledCur.put(spec.code(), cVal);
            scaledComp.put(spec.code(), pVal);
            if (isAssetLineCode(spec.code())) {
                assetsCur = assetsCur.add(cVal);
            } else {
                eqLiabCur = eqLiabCur.add(cVal);
            }
        }

        // Preserve exact Schedule III BS equality under HUNDREDS/THOUSANDS/LAKHS/CRORES display rounding
        BigDecimal roundingResidual = assetsCur.subtract(eqLiabCur);
        if (BigDecimal.ONE.compareTo(divisor) != 0 && roundingResidual.signum() != 0) {
            scaledCur.put(
                "EQ_RESERVES_SURPLUS",
                scaledCur.get("EQ_RESERVES_SURPLUS").add(roundingResidual)
            );
            eqLiabCur = eqLiabCur.add(roundingResidual);
        }

        List<ReportingDtos.ScheduleIiiNoteDto> notes = new ArrayList<>();
        List<ReportingDtos.ScheduleIiiLineDto> bsLines = new ArrayList<>();
        int noteCounter = 1;

        for (ScheduleLineSpec spec : bsSpecs) {
            BigDecimal cVal = scaledCur.get(spec.code());
            BigDecimal pVal = scaledComp.get(spec.code());
            List<NoteEntry> curItems = cur.lineItems().getOrDefault(spec.code(), List.of());
            List<NoteEntry> compItems = comp.lineItems().getOrDefault(spec.code(), List.of());
            String noteNo = null;

            if (cVal.signum() != 0 || pVal.signum() != 0 || !curItems.isEmpty() || !compItems.isEmpty()) {
                noteNo = Integer.toString(noteCounter++);
                notes.add(buildScheduleNote(noteNo, spec.code(), spec.label(), cVal, pVal, curItems, compItems, divisor, outScale));
            }

            bsLines.add(new ReportingDtos.ScheduleIiiLineDto(
                spec.code(),
                spec.label(),
                spec.label(),
                spec.section(),
                noteNo,
                1,
                false,
                fmt(cVal, outScale),
                fmt(pVal, outScale)
            ));
        }

        List<ReportingDtos.ScheduleIiiLineDto> pnlLines = buildScheduleIiiPnlLines(
            cur,
            comp,
            notes,
            noteCounter,
            divisor,
            outScale
        );

        BigDecimal netProfitScaled = cur.pnl() != null
            ? scaleDiv(new BigDecimal(cur.pnl().signedNetProfit()), divisor, outScale)
            : BigDecimal.ZERO;

        boolean balanced = eqLiabCur.compareTo(assetsCur) == 0;

        return new ReportingDtos.ScheduleIiiReportDto(
            asOfDate,
            comparativeAsOfDate,
            entityFormat,
            roundingScale,
            includeOptional,
            includePostDated,
            bsLines,
            pnlLines,
            notes,
            cur.unmappedLedgers(),
            fmt(eqLiabCur, outScale),
            fmt(assetsCur, outScale),
            fmt(netProfitScaled, outScale),
            balanced
        );
    }

    private static ReportingDtos.ScheduleIiiNoteDto buildScheduleNote(
        String noteNo,
        String lineCode,
        String title,
        BigDecimal cVal,
        BigDecimal pVal,
        List<NoteEntry> curItems,
        List<NoteEntry> compItems,
        BigDecimal divisor,
        int outScale
    ) {
        Map<String, BigDecimal> compByName = new HashMap<>();
        for (NoteEntry ne : compItems) {
            compByName.merge(ne.name(), ne.amount(), BigDecimal::add);
        }
        List<ReportingDtos.ScheduleIiiNoteItemDto> noteItems = new ArrayList<>();
        Set<String> seenNames = new HashSet<>();
        List<UUID> ledgerIds = new ArrayList<>();

        for (NoteEntry ne : curItems) {
            seenNames.add(ne.name());
            if (ne.ledgerId() != null && !ledgerIds.contains(ne.ledgerId())) {
                ledgerIds.add(ne.ledgerId());
            }
            BigDecimal ic = scaleDiv(ne.amount(), divisor, outScale);
            BigDecimal ip = scaleDiv(compByName.getOrDefault(ne.name(), BigDecimal.ZERO), divisor, outScale);
            noteItems.add(new ReportingDtos.ScheduleIiiNoteItemDto(
                ne.id(), ne.name(), fmt(ic, outScale), fmt(ip, outScale),
                ne.entityType(), ne.ledgerId(), ne.groupId()
            ));
        }
        for (NoteEntry ne : compItems) {
            if (seenNames.add(ne.name())) {
                if (ne.ledgerId() != null && !ledgerIds.contains(ne.ledgerId())) {
                    ledgerIds.add(ne.ledgerId());
                }
                BigDecimal ip = scaleDiv(ne.amount(), divisor, outScale);
                noteItems.add(new ReportingDtos.ScheduleIiiNoteItemDto(
                    ne.id(), ne.name(), fmt(BigDecimal.ZERO, outScale), fmt(ip, outScale),
                    ne.entityType(), ne.ledgerId(), ne.groupId()
                ));
            }
        }
        String cTotStr = fmt(cVal, outScale);
        String pTotStr = fmt(pVal, outScale);
        return new ReportingDtos.ScheduleIiiNoteDto(
            noteNo, lineCode, title, cTotStr, cTotStr, pTotStr, noteItems, List.copyOf(ledgerIds)
        );
    }

    private static List<ReportingDtos.ScheduleIiiLineDto> buildScheduleIiiPnlLines(
        ScheduleIiiRawBucket cur,
        ScheduleIiiRawBucket comp,
        List<ReportingDtos.ScheduleIiiNoteDto> notes,
        int startingNoteCounter,
        BigDecimal divisor,
        int outScale
    ) {
        int noteCounter = startingNoteCounter;
        List<ReportingDtos.ScheduleIiiLineDto> lines = new ArrayList<>();

        BigDecimal cRev = cur.pnlTotals().getOrDefault("REV_FROM_OPERATIONS", BigDecimal.ZERO);
        BigDecimal pRev = comp.pnlTotals().getOrDefault("REV_FROM_OPERATIONS", BigDecimal.ZERO);
        BigDecimal cOtherInc = cur.pnlTotals().getOrDefault("OTHER_INCOME", BigDecimal.ZERO);
        BigDecimal pOtherInc = comp.pnlTotals().getOrDefault("OTHER_INCOME", BigDecimal.ZERO);
        BigDecimal cTotalRev = cRev.add(cOtherInc);
        BigDecimal pTotalRev = pRev.add(pOtherInc);

        String revNote = appendPnlNoteIfPresent(
            notes, noteCounter, "REV_FROM_OPERATIONS", "Revenue from Operations", cur, comp, divisor, outScale
        );
        if (revNote != null) {
            noteCounter++;
        }
        String otherIncNote = appendPnlNoteIfPresent(
            notes, noteCounter, "OTHER_INCOME", "Other Income", cur, comp, divisor, outScale
        );
        if (otherIncNote != null) {
            noteCounter++;
        }

        lines.add(pnlSchedLine("REV_FROM_OPERATIONS", "I. Revenue from Operations", "INCOME", revNote, false,
            scaleDiv(cRev, divisor, outScale), scaleDiv(pRev, divisor, outScale), outScale));
        lines.add(pnlSchedLine("OTHER_INCOME", "II. Other Income", "INCOME", otherIncNote, false,
            scaleDiv(cOtherInc, divisor, outScale), scaleDiv(pOtherInc, divisor, outScale), outScale));
        lines.add(pnlSchedLine("TOTAL_REVENUE", "III. Total Revenue (I + II)", "INCOME", null, true,
            scaleDiv(cTotalRev, divisor, outScale), scaleDiv(pTotalRev, divisor, outScale), outScale));

        List<ScheduleLineSpec> expenseSpecs = List.of(
            new ScheduleLineSpec("COST_OF_MATERIALS", "Cost of Materials Consumed", "EXPENSES"),
            new ScheduleLineSpec("PURCHASES_STOCK_IN_TRADE", "Purchases of Stock-in-Trade", "EXPENSES"),
            new ScheduleLineSpec("CHANGES_IN_INVENTORIES", "Changes in Inventories", "EXPENSES"),
            new ScheduleLineSpec("EMPLOYEE_BENEFITS_EXPENSE", "Employee Benefits Expense", "EXPENSES"),
            new ScheduleLineSpec("FINANCE_COSTS", "Finance Costs", "EXPENSES"),
            new ScheduleLineSpec("DEPRECIATION_AMORTISATION", "Depreciation and Amortisation Expense", "EXPENSES"),
            new ScheduleLineSpec("OTHER_EXPENSES", "Other Expenses", "EXPENSES")
        );

        BigDecimal cTotalExp = BigDecimal.ZERO;
        BigDecimal pTotalExp = BigDecimal.ZERO;
        for (ScheduleLineSpec expSpec : expenseSpecs) {
            BigDecimal cAmt = cur.pnlTotals().getOrDefault(expSpec.code(), BigDecimal.ZERO);
            BigDecimal pAmt = comp.pnlTotals().getOrDefault(expSpec.code(), BigDecimal.ZERO);
            cTotalExp = cTotalExp.add(cAmt);
            pTotalExp = pTotalExp.add(pAmt);

            String expNote = appendPnlNoteIfPresent(
                notes, noteCounter, expSpec.code(), expSpec.label(), cur, comp, divisor, outScale
            );
            if (expNote != null) {
                noteCounter++;
            }
            lines.add(pnlSchedLine(expSpec.code(), expSpec.label(), "EXPENSES", expNote, false,
                scaleDiv(cAmt, divisor, outScale), scaleDiv(pAmt, divisor, outScale), outScale));
        }

        lines.add(pnlSchedLine("TOTAL_EXPENSES", "IV. Total Expenses", "EXPENSES", null, true,
            scaleDiv(cTotalExp, divisor, outScale), scaleDiv(pTotalExp, divisor, outScale), outScale));

        BigDecimal cPbt = cTotalRev.subtract(cTotalExp);
        BigDecimal pPbt = pTotalRev.subtract(pTotalExp);
        lines.add(pnlSchedLine("PROFIT_BEFORE_TAX", "V. Profit Before Tax (III - IV)", "PROFIT", null, true,
            scaleDiv(cPbt, divisor, outScale), scaleDiv(pPbt, divisor, outScale), outScale));

        BigDecimal cTax = cur.pnlTotals().getOrDefault("TAX_EXPENSE", BigDecimal.ZERO);
        BigDecimal pTax = comp.pnlTotals().getOrDefault("TAX_EXPENSE", BigDecimal.ZERO);
        String taxNote = appendPnlNoteIfPresent(
            notes, noteCounter, "TAX_EXPENSE", "Tax Expense", cur, comp, divisor, outScale
        );
        lines.add(pnlSchedLine("TAX_EXPENSE", "VI. Tax Expense", "TAX", taxNote, false,
            scaleDiv(cTax, divisor, outScale), scaleDiv(pTax, divisor, outScale), outScale));

        BigDecimal cPat = cPbt.subtract(cTax);
        BigDecimal pPat = pPbt.subtract(pTax);
        lines.add(pnlSchedLine("PROFIT_FOR_THE_PERIOD", "VII. Profit / (Loss) for the Period (V - VI)", "PROFIT",
            null, true, scaleDiv(cPat, divisor, outScale), scaleDiv(pPat, divisor, outScale), outScale));

        return lines;
    }

    private static String appendPnlNoteIfPresent(
        List<ReportingDtos.ScheduleIiiNoteDto> notes,
        int noteCounter,
        String code,
        String title,
        ScheduleIiiRawBucket cur,
        ScheduleIiiRawBucket comp,
        BigDecimal divisor,
        int outScale
    ) {
        BigDecimal cVal = scaleDiv(cur.pnlTotals().getOrDefault(code, BigDecimal.ZERO), divisor, outScale);
        BigDecimal pVal = scaleDiv(comp.pnlTotals().getOrDefault(code, BigDecimal.ZERO), divisor, outScale);
        List<NoteEntry> curItems = cur.pnlItems().getOrDefault(code, List.of());
        List<NoteEntry> compItems = comp.pnlItems().getOrDefault(code, List.of());
        if (cVal.signum() == 0 && pVal.signum() == 0 && curItems.isEmpty() && compItems.isEmpty()) {
            return null;
        }
        String noteNo = Integer.toString(noteCounter);
        notes.add(buildScheduleNote(noteNo, code, title, cVal, pVal, curItems, compItems, divisor, outScale));
        return noteNo;
    }

    // =========================================================================
    // Cash Flow & Funds Flow Computation Helpers
    // =========================================================================

    private ReportingDtos.CashFlowReportDto computeCashFlowInTx(
        UUID companyId,
        CompanyMeta company,
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale
    ) {
        int scale = company.currencyScale();
        BigDecimal divisor = roundingDivisor(roundingScale);
        int outScale = outputScale(roundingScale, scale);

        LedgerComputationSnapshot snap = computeLedgers(
            companyId, fromDate, toDate, includeOptional, includePostDated
        );

        Set<UUID> cashLedgerIds = new HashSet<>();
        BigDecimal openingCashAndBank = BigDecimal.ZERO;
        BigDecimal closingCashAndBank = BigDecimal.ZERO;

        for (ComputedLedger cl : snap.ledgers()) {
            if (isCashOrBankLedger(cl.groupId(), snap.groupsById())) {
                cashLedgerIds.add(cl.id());
                openingCashAndBank = openingCashAndBank.add(cl.openDr().subtract(cl.openCr()));
                closingCashAndBank = closingCashAndBank.add(cl.closeDr().subtract(cl.closeCr()));
            }
        }

        List<ActiveJournalEntryRow> periodEntries = new ArrayList<>(businessJdbcTemplate.query(
            """
            SELECT e.journal_id, COALESCE(j.effective_date, j.voucher_date) AS eff_date,
                   e.ledger_id, e.side, e.amount
              FROM mc_entry e
              JOIN mc_journal j
                ON j.company_id = e.company_id
               AND j.id = e.journal_id
             WHERE j.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND e.posting_batch_no = j.current_posting_batch_no
               AND e.is_reversal = false
               AND COALESCE(j.effective_date, j.voucher_date) >= ?
               AND COALESCE(j.effective_date, j.voucher_date) <= ?
             ORDER BY eff_date ASC, e.journal_id ASC, e.id ASC
            """,
            (rs, rowNum) -> new ActiveJournalEntryRow(
                rs.getObject("journal_id", UUID.class),
                rs.getObject("eff_date", LocalDate.class),
                rs.getObject("ledger_id", UUID.class),
                rs.getString("side"),
                rs.getBigDecimal("amount")
            ),
            companyId,
            fromDate,
            toDate
        ));

        if (includeOptional) {
            periodEntries.addAll(businessJdbcTemplate.query(
                """
                SELECT jl.journal_id, COALESCE(j.effective_date, j.voucher_date) AS eff_date,
                       jl.ledger_id, jl.side, jl.amount
                  FROM mc_journal_line jl
                  JOIN mc_journal j
                    ON j.company_id = jl.company_id AND j.id = jl.journal_id
                 WHERE j.company_id = ?
                   AND j.posting_nature = 'OPTIONAL'
                   AND j.is_post_dated = false
                   AND j.status IN ('POSTED', 'DRAFT')
                   AND COALESCE(j.effective_date, j.voucher_date) >= ?
                   AND COALESCE(j.effective_date, j.voucher_date) <= ?
                 ORDER BY eff_date ASC, jl.journal_id ASC, jl.line_no ASC
                """,
                (rs, rowNum) -> new ActiveJournalEntryRow(
                    rs.getObject("journal_id", UUID.class),
                    rs.getObject("eff_date", LocalDate.class),
                    rs.getObject("ledger_id", UUID.class),
                    rs.getString("side"),
                    rs.getBigDecimal("amount")
                ),
                companyId,
                fromDate,
                toDate
            ));
        }

        if (includePostDated) {
            periodEntries.addAll(businessJdbcTemplate.query(
                """
                SELECT jl.journal_id, COALESCE(j.effective_date, j.voucher_date) AS eff_date,
                       jl.ledger_id, jl.side, jl.amount
                  FROM mc_journal_line jl
                  JOIN mc_journal j
                    ON j.company_id = jl.company_id AND j.id = jl.journal_id
                 WHERE j.company_id = ?
                   AND j.is_post_dated = true
                   AND j.posting_nature = 'NORMAL'
                   AND j.status IN ('POSTED', 'DRAFT', 'APPROVED')
                   AND COALESCE(j.effective_date, j.voucher_date) >= ?
                   AND COALESCE(j.effective_date, j.voucher_date) <= ?
                 ORDER BY eff_date ASC, jl.journal_id ASC, jl.line_no ASC
                """,
                (rs, rowNum) -> new ActiveJournalEntryRow(
                    rs.getObject("journal_id", UUID.class),
                    rs.getObject("eff_date", LocalDate.class),
                    rs.getObject("ledger_id", UUID.class),
                    rs.getString("side"),
                    rs.getBigDecimal("amount")
                ),
                companyId,
                fromDate,
                toDate
            ));
        }

        Map<UUID, List<ActiveJournalEntryRow>> byJournal = new LinkedHashMap<>();
        for (ActiveJournalEntryRow row : periodEntries) {
            byJournal.computeIfAbsent(row.journalId(), k -> new ArrayList<>()).add(row);
        }

        Map<String, CashFlowHeadAcc> activityMap = new LinkedHashMap<>();
        Map<YearMonth, CashFlowMonthAcc> monthMap = new LinkedHashMap<>();
        YearMonth ymCursor = YearMonth.from(fromDate);
        YearMonth ymEnd = YearMonth.from(toDate);
        while (!ymCursor.isAfter(ymEnd)) {
            monthMap.put(ymCursor, new CashFlowMonthAcc());
            ymCursor = ymCursor.plusMonths(1);
        }

        BigDecimal opIn = BigDecimal.ZERO;
        BigDecimal opOut = BigDecimal.ZERO;
        BigDecimal invIn = BigDecimal.ZERO;
        BigDecimal invOut = BigDecimal.ZERO;
        BigDecimal finIn = BigDecimal.ZERO;
        BigDecimal finOut = BigDecimal.ZERO;

        Map<UUID, ComputedLedger> ledgersById = new HashMap<>();
        for (ComputedLedger cl : snap.ledgers()) {
            ledgersById.put(cl.id(), cl);
        }

        for (List<ActiveJournalEntryRow> jEntries : byJournal.values()) {
            BigDecimal cashDr = BigDecimal.ZERO;
            BigDecimal cashCr = BigDecimal.ZERO;
            for (ActiveJournalEntryRow e : jEntries) {
                if (cashLedgerIds.contains(e.ledgerId())) {
                    if ("DR".equals(e.side())) {
                        cashDr = cashDr.add(e.amount());
                    } else {
                        cashCr = cashCr.add(e.amount());
                    }
                }
            }
            BigDecimal netCashDelta = cashDr.subtract(cashCr);
            if (netCashDelta.signum() == 0) {
                continue;
            }

            boolean isInflow = netCashDelta.signum() > 0;
            BigDecimal absCashMove = netCashDelta.abs();
            String counterSide = isInflow ? "CR" : "DR";

            List<ActiveJournalEntryRow> counterRows = jEntries.stream()
                .filter(e -> !cashLedgerIds.contains(e.ledgerId()) && counterSide.equals(e.side()))
                .toList();
            BigDecimal counterSum = counterRows.stream()
                .map(ActiveJournalEntryRow::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

            LocalDate effDate = jEntries.getFirst().effectiveDate();
            CashFlowMonthAcc monthAcc = monthMap.computeIfAbsent(
                YearMonth.from(effDate), k -> new CashFlowMonthAcc()
            );
            if (isInflow) {
                monthAcc.inflow = monthAcc.inflow.add(absCashMove);
            } else {
                monthAcc.outflow = monthAcc.outflow.add(absCashMove);
            }

            if (counterRows.isEmpty() || counterSum.signum() == 0) {
                if (isInflow) {
                    opIn = opIn.add(absCashMove);
                } else {
                    opOut = opOut.add(absCashMove);
                }
                recordCashActivity(activityMap, "OPERATING", "Operating Cash Movements", null, isInflow, absCashMove);
                continue;
            }

            BigDecimal allocatedSoFar = BigDecimal.ZERO;
            for (int i = 0; i < counterRows.size(); i++) {
                ActiveJournalEntryRow cRow = counterRows.get(i);
                BigDecimal share = (i == counterRows.size() - 1)
                    ? absCashMove.subtract(allocatedSoFar)
                    : absCashMove.multiply(cRow.amount(), HIGH_PREC)
                        .divide(counterSum, scale, RoundingMode.HALF_UP);
                allocatedSoFar = allocatedSoFar.add(share);

                ComputedLedger cl = ledgersById.get(cRow.ledgerId());
                String category = classifyCashFlowCategory(
                    cl != null ? cl.groupId() : null,
                    snap.groupsById()
                );
                GroupRow top = cl != null ? resolveTopGroup(cl.groupId(), snap.groupsById()) : null;
                String headName = top != null ? top.name() : (cl != null ? cl.name() : "Operating Activities");
                UUID headGroupId = top != null ? top.id() : (cl != null ? cl.groupId() : null);

                if ("INVESTING".equals(category)) {
                    if (isInflow) {
                        invIn = invIn.add(share);
                    } else {
                        invOut = invOut.add(share);
                    }
                } else if ("FINANCING".equals(category)) {
                    if (isInflow) {
                        finIn = finIn.add(share);
                    } else {
                        finOut = finOut.add(share);
                    }
                } else {
                    if (isInflow) {
                        opIn = opIn.add(share);
                    } else {
                        opOut = opOut.add(share);
                    }
                }
                recordCashActivity(activityMap, category, headName, headGroupId, isInflow, share);
            }
        }

        BigDecimal netOp = opIn.subtract(opOut);
        BigDecimal netInv = invIn.subtract(invOut);
        BigDecimal netFin = finIn.subtract(finOut);
        BigDecimal netMove = netOp.add(netInv).add(netFin);
        boolean reconciled = openingCashAndBank.add(netMove).compareTo(closingCashAndBank) == 0;

        List<ReportingDtos.CashFlowActivityRowDto> opLines = new ArrayList<>();
        List<ReportingDtos.CashFlowActivityRowDto> invLines = new ArrayList<>();
        List<ReportingDtos.CashFlowActivityRowDto> finLines = new ArrayList<>();
        List<ReportingDtos.CashFlowActivityRowDto> allActivities = new ArrayList<>();

        for (CashFlowHeadAcc acc : activityMap.values()) {
            BigDecimal net = acc.inflow.subtract(acc.outflow);
            ReportingDtos.CashFlowActivityRowDto dto = new ReportingDtos.CashFlowActivityRowDto(
                acc.category,
                acc.particulars,
                fmtScaled(acc.inflow, divisor, outScale),
                fmtScaled(acc.outflow, divisor, outScale),
                fmtScaled(net, divisor, outScale),
                acc.groupId
            );
            allActivities.add(dto);
            if ("INVESTING".equals(acc.category)) {
                invLines.add(dto);
            } else if ("FINANCING".equals(acc.category)) {
                finLines.add(dto);
            } else {
                opLines.add(dto);
            }
        }

        List<ReportingDtos.CashFlowMonthRowDto> monthlyRows = new ArrayList<>();
        BigDecimal runningCash = openingCashAndBank;
        for (Map.Entry<YearMonth, CashFlowMonthAcc> entry : monthMap.entrySet()) {
            YearMonth ym = entry.getKey();
            CashFlowMonthAcc mAcc = entry.getValue();
            BigDecimal net = mAcc.inflow.subtract(mAcc.outflow);
            runningCash = runningCash.add(net);
            LocalDate mStart = ym.atDay(1).isBefore(fromDate) ? fromDate : ym.atDay(1);
            LocalDate mEnd = ym.atEndOfMonth().isAfter(toDate) ? toDate : ym.atEndOfMonth();
            String label = ym.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + ym.getYear();
            monthlyRows.add(new ReportingDtos.CashFlowMonthRowDto(
                label,
                mStart,
                mEnd,
                fmtScaled(mAcc.inflow, divisor, outScale),
                fmtScaled(mAcc.outflow, divisor, outScale),
                fmtScaled(net, divisor, outScale),
                fmtScaled(runningCash, divisor, outScale)
            ));
        }

        return new ReportingDtos.CashFlowReportDto(
            fromDate,
            toDate,
            includeOptional,
            includePostDated,
            roundingScale,
            fmtScaled(openingCashAndBank, divisor, outScale),
            fmtScaled(opIn, divisor, outScale),
            fmtScaled(opOut, divisor, outScale),
            fmtScaled(netOp, divisor, outScale),
            fmtScaled(invIn, divisor, outScale),
            fmtScaled(invOut, divisor, outScale),
            fmtScaled(netInv, divisor, outScale),
            fmtScaled(netInv, divisor, outScale),
            fmtScaled(finIn, divisor, outScale),
            fmtScaled(finOut, divisor, outScale),
            fmtScaled(netFin, divisor, outScale),
            fmtScaled(netFin, divisor, outScale),
            fmtScaled(netMove, divisor, outScale),
            fmtScaled(closingCashAndBank, divisor, outScale),
            reconciled,
            opLines,
            invLines,
            finLines,
            allActivities,
            monthlyRows
        );
    }

    private ReportingDtos.FundsFlowReportDto computeFundsFlowInTx(
        MoneyCraftPrincipal principal,
        UUID companyId,
        CompanyMeta company,
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale
    ) {
        BigDecimal divisor = roundingDivisor(roundingScale);
        int outScale = outputScale(roundingScale, company.currencyScale());

        ReportingDtos.ProfitAndLossReportDto periodPnl = computeProfitAndLossInTx(
            principal, companyId, company, fromDate, toDate, includeOptional, includePostDated,
            "HORIZONTAL", "UNITS"
        );
        LedgerComputationSnapshot snap = computeLedgers(
            companyId, fromDate, toDate, includeOptional, includePostDated
        );
        BigDecimal openingStock = new BigDecimal(periodPnl.openingStockValue());
        BigDecimal closingStock = new BigDecimal(periodPnl.closingStockValue());
        BigDecimal fundsFromOperations = new BigDecimal(periodPnl.signedNetProfit());

        return assembleFundsFlow(
            fromDate,
            toDate,
            includeOptional,
            includePostDated,
            roundingScale,
            company.inventoryIntegrated(),
            openingStock,
            closingStock,
            fundsFromOperations,
            snap,
            divisor,
            outScale
        );
    }

    static ReportingDtos.FundsFlowReportDto assembleFundsFlow(
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale,
        boolean inventoryIntegrated,
        BigDecimal openingStock,
        BigDecimal closingStock,
        BigDecimal fundsFromOperations,
        LedgerComputationSnapshot snap,
        BigDecimal divisor,
        int outScale
    ) {
        List<ReportingDtos.FundsFlowWorkingCapitalRowDto> wcLines = new ArrayList<>();
        BigDecimal openCa = BigDecimal.ZERO;
        BigDecimal closeCa = BigDecimal.ZERO;
        BigDecimal openCl = BigDecimal.ZERO;
        BigDecimal closeCl = BigDecimal.ZERO;

        GroupRow currentAssetsGroup = findGroupByName(snap.groupsById(), "Current Assets");
        GroupRow currentLiabGroup = findGroupByName(snap.groupsById(), "Current Liabilities");

        if (currentAssetsGroup != null) {
            if (inventoryIntegrated && (openingStock.signum() != 0 || closingStock.signum() != 0)) {
                GroupRow stockGrp = findGroupByName(snap.groupsById(), "Stock-in-Hand");
                BigDecimal chg = closingStock.subtract(openingStock);
                openCa = openCa.add(openingStock);
                closeCa = closeCa.add(closingStock);
                wcLines.add(new ReportingDtos.FundsFlowWorkingCapitalRowDto(
                    stockGrp != null ? stockGrp.id() : currentAssetsGroup.id(),
                    "CURRENT_ASSETS",
                    "Stock-in-Hand",
                    fmtScaled(openingStock, divisor, outScale),
                    fmtScaled(closingStock, divisor, outScale),
                    fmtScaled(chg, divisor, outScale),
                    fmtScaled(chg, divisor, outScale)
                ));
            }
            for (GroupRow sub : snap.childGroupsByParent().getOrDefault(currentAssetsGroup.id(), List.of())) {
                if (inventoryIntegrated && "Stock-in-Hand".equalsIgnoreCase(sub.name())) {
                    continue;
                }
                BigDecimal subOpen = sumGroupOpeningDrMinusCr(snap, sub.id(), inventoryIntegrated);
                BigDecimal subClose = sumGroupClosingDrMinusCr(snap, sub.id(), inventoryIntegrated);
                if (subOpen.signum() == 0 && subClose.signum() == 0) {
                    continue;
                }
                BigDecimal chg = subClose.subtract(subOpen);
                openCa = openCa.add(subOpen);
                closeCa = closeCa.add(subClose);
                wcLines.add(new ReportingDtos.FundsFlowWorkingCapitalRowDto(
                    sub.id(),
                    "CURRENT_ASSETS",
                    sub.name(),
                    fmtScaled(subOpen, divisor, outScale),
                    fmtScaled(subClose, divisor, outScale),
                    fmtScaled(chg, divisor, outScale),
                    fmtScaled(chg, divisor, outScale)
                ));
            }
            BigDecimal directCaOpen = BigDecimal.ZERO;
            BigDecimal directCaClose = BigDecimal.ZERO;
            for (ComputedLedger cl : snap.ledgersByGroup().getOrDefault(currentAssetsGroup.id(), List.of())) {
                directCaOpen = directCaOpen.add(cl.openDr().subtract(cl.openCr()));
                directCaClose = directCaClose.add(cl.closeDr().subtract(cl.closeCr()));
            }
            if (directCaOpen.signum() != 0 || directCaClose.signum() != 0) {
                BigDecimal chg = directCaClose.subtract(directCaOpen);
                openCa = openCa.add(directCaOpen);
                closeCa = closeCa.add(directCaClose);
                wcLines.add(new ReportingDtos.FundsFlowWorkingCapitalRowDto(
                    currentAssetsGroup.id(),
                    "CURRENT_ASSETS",
                    "Other Current Assets",
                    fmtScaled(directCaOpen, divisor, outScale),
                    fmtScaled(directCaClose, divisor, outScale),
                    fmtScaled(chg, divisor, outScale),
                    fmtScaled(chg, divisor, outScale)
                ));
            }
        }

        if (currentLiabGroup != null) {
            for (GroupRow sub : snap.childGroupsByParent().getOrDefault(currentLiabGroup.id(), List.of())) {
                BigDecimal subOpen = sumGroupOpeningDrMinusCr(snap, sub.id(), false).negate();
                BigDecimal subClose = sumGroupClosingDrMinusCr(snap, sub.id(), false).negate();
                if (subOpen.signum() == 0 && subClose.signum() == 0) {
                    continue;
                }
                BigDecimal chg = subClose.subtract(subOpen);
                openCl = openCl.add(subOpen);
                closeCl = closeCl.add(subClose);
                wcLines.add(new ReportingDtos.FundsFlowWorkingCapitalRowDto(
                    sub.id(),
                    "CURRENT_LIABILITIES",
                    sub.name(),
                    fmtScaled(subOpen, divisor, outScale),
                    fmtScaled(subClose, divisor, outScale),
                    fmtScaled(chg, divisor, outScale),
                    fmtScaled(chg.negate(), divisor, outScale)
                ));
            }
            BigDecimal directClOpen = BigDecimal.ZERO;
            BigDecimal directClClose = BigDecimal.ZERO;
            for (ComputedLedger cl : snap.ledgersByGroup().getOrDefault(currentLiabGroup.id(), List.of())) {
                directClOpen = directClOpen.add(cl.openCr().subtract(cl.openDr()));
                directClClose = directClClose.add(cl.closeCr().subtract(cl.closeDr()));
            }
            if (directClOpen.signum() != 0 || directClClose.signum() != 0) {
                BigDecimal chg = directClClose.subtract(directClOpen);
                openCl = openCl.add(directClOpen);
                closeCl = closeCl.add(directClClose);
                wcLines.add(new ReportingDtos.FundsFlowWorkingCapitalRowDto(
                    currentLiabGroup.id(),
                    "CURRENT_LIABILITIES",
                    "Other Current Liabilities",
                    fmtScaled(directClOpen, divisor, outScale),
                    fmtScaled(directClClose, divisor, outScale),
                    fmtScaled(chg, divisor, outScale),
                    fmtScaled(chg.negate(), divisor, outScale)
                ));
            }
        }

        BigDecimal openWc = openCa.subtract(openCl);
        BigDecimal closeWc = closeCa.subtract(closeCl);
        BigDecimal wcChange = closeWc.subtract(openWc);

        // Sources & Applications of Funds from Non-Current Groups + Funds from Operations
        List<ReportingDtos.FundsFlowLineDto> sources = new ArrayList<>();
        List<ReportingDtos.FundsFlowLineDto> applications = new ArrayList<>();
        BigDecimal totalSources = BigDecimal.ZERO;
        BigDecimal totalApplications = BigDecimal.ZERO;

        List<GroupRow> nonCurrentRoots = snap.groupsById().values().stream()
            .filter(g -> g.parentGroupId() == null
                && ("LIABILITIES".equals(g.nature()) || "ASSETS".equals(g.nature()))
                && !"Current Assets".equalsIgnoreCase(g.name())
                && !"Current Liabilities".equalsIgnoreCase(g.name()))
            .sorted(Comparator.comparingInt(GroupRow::sortOrder).thenComparing(GroupRow::name))
            .toList();

        for (GroupRow root : nonCurrentRoots) {
            BigDecimal openDrMinusCr = sumGroupOpeningDrMinusCr(snap, root.id(), false);
            BigDecimal closeDrMinusCr = sumGroupClosingDrMinusCr(snap, root.id(), false);
            BigDecimal deltaCrMinusDr = openDrMinusCr.subtract(closeDrMinusCr);
            if (deltaCrMinusDr.signum() > 0) {
                totalSources = totalSources.add(deltaCrMinusDr);
                sources.add(new ReportingDtos.FundsFlowLineDto(
                    root.id().toString(),
                    "SOURCE",
                    root.name(),
                    fmtScaled(deltaCrMinusDr, divisor, outScale),
                    root.id()
                ));
            } else if (deltaCrMinusDr.signum() < 0) {
                BigDecimal appAmt = deltaCrMinusDr.negate();
                totalApplications = totalApplications.add(appAmt);
                applications.add(new ReportingDtos.FundsFlowLineDto(
                    root.id().toString(),
                    "APPLICATION",
                    root.name(),
                    fmtScaled(appAmt, divisor, outScale),
                    root.id()
                ));
            }
        }

        // Unadjusted Forex period change
        BigDecimal periodForexChange = snap.totalClosingForexGainMinusLoss()
            .subtract(snap.totalPreForexGainMinusLoss());
        if (periodForexChange.signum() > 0) {
            totalSources = totalSources.add(periodForexChange);
            sources.add(new ReportingDtos.FundsFlowLineDto(
                "UNADJUSTED_FOREX", "SOURCE", "Unadjusted Forex Gain",
                fmtScaled(periodForexChange, divisor, outScale), null
            ));
        } else if (periodForexChange.signum() < 0) {
            BigDecimal fxLoss = periodForexChange.negate();
            totalApplications = totalApplications.add(fxLoss);
            applications.add(new ReportingDtos.FundsFlowLineDto(
                "UNADJUSTED_FOREX", "APPLICATION", "Unadjusted Forex Loss",
                fmtScaled(fxLoss, divisor, outScale), null
            ));
        }

        // Orphan Profit & Loss A/c direct period postings (if any)
        BigDecimal orphanPnlDeltaCr = BigDecimal.ZERO;
        for (ComputedLedger cl : snap.ledgers()) {
            if (cl.groupId() == null) {
                orphanPnlDeltaCr = orphanPnlDeltaCr.add(cl.periodCr().subtract(cl.periodDr()));
            }
        }
        if (orphanPnlDeltaCr.signum() > 0) {
            totalSources = totalSources.add(orphanPnlDeltaCr);
            sources.add(new ReportingDtos.FundsFlowLineDto(
                "PROFIT_LOSS_ADJ", "SOURCE", "Profit & Loss A/c Adjustments",
                fmtScaled(orphanPnlDeltaCr, divisor, outScale), null
            ));
        } else if (orphanPnlDeltaCr.signum() < 0) {
            BigDecimal adjApp = orphanPnlDeltaCr.negate();
            totalApplications = totalApplications.add(adjApp);
            applications.add(new ReportingDtos.FundsFlowLineDto(
                "PROFIT_LOSS_ADJ", "APPLICATION", "Profit & Loss A/c Appropriations",
                fmtScaled(adjApp, divisor, outScale), null
            ));
        }

        if (fundsFromOperations.signum() > 0) {
            totalSources = totalSources.add(fundsFromOperations);
            sources.add(new ReportingDtos.FundsFlowLineDto(
                "FUNDS_FROM_OPERATIONS", "SOURCE", "Funds from Operations (Net Profit)",
                fmtScaled(fundsFromOperations, divisor, outScale), null
            ));
        } else if (fundsFromOperations.signum() < 0) {
            BigDecimal opLoss = fundsFromOperations.negate();
            totalApplications = totalApplications.add(opLoss);
            applications.add(new ReportingDtos.FundsFlowLineDto(
                "FUNDS_LOST_IN_OPERATIONS", "APPLICATION", "Funds Lost in Operations (Net Loss)",
                fmtScaled(opLoss, divisor, outScale), null
            ));
        }

        // Net Increase / Decrease in Working Capital balances Sources == Applications
        if (wcChange.signum() > 0) {
            totalApplications = totalApplications.add(wcChange);
            applications.add(new ReportingDtos.FundsFlowLineDto(
                "NET_WC_INCREASE", "APPLICATION", "Net Increase in Working Capital",
                fmtScaled(wcChange, divisor, outScale), currentAssetsGroup != null ? currentAssetsGroup.id() : null
            ));
        } else if (wcChange.signum() < 0) {
            BigDecimal wcDec = wcChange.negate();
            totalSources = totalSources.add(wcDec);
            sources.add(new ReportingDtos.FundsFlowLineDto(
                "NET_WC_DECREASE", "SOURCE", "Net Decrease in Working Capital",
                fmtScaled(wcDec, divisor, outScale), currentAssetsGroup != null ? currentAssetsGroup.id() : null
            ));
        }

        BigDecimal diff = totalSources.subtract(totalApplications).abs();
        boolean balanced = diff.compareTo(BigDecimal.ZERO) == 0;

        // Build clean monthly summary slots across [fromDate, toDate]
        List<ReportingDtos.FundsFlowMonthRowDto> monthly = new ArrayList<>();
        YearMonth ymCur = YearMonth.from(fromDate);
        YearMonth ymEnd = YearMonth.from(toDate);
        int guard = 0;
        while (!ymCur.isAfter(ymEnd) && guard++ < 60) {
            LocalDate mStart = ymCur.atDay(1).isBefore(fromDate) ? fromDate : ymCur.atDay(1);
            LocalDate mEnd = ymCur.atEndOfMonth().isAfter(toDate) ? toDate : ymCur.atEndOfMonth();
            String label = ymCur.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + ymCur.getYear();
            boolean isLast = ymCur.equals(ymEnd);
            monthly.add(new ReportingDtos.FundsFlowMonthRowDto(
                label,
                mStart,
                mEnd,
                fmtScaled(openWc, divisor, outScale),
                fmtScaled(isLast ? closeWc : openWc, divisor, outScale),
                fmtScaled(isLast ? wcChange : BigDecimal.ZERO, divisor, outScale),
                fmtScaled(isLast ? totalSources : BigDecimal.ZERO, divisor, outScale),
                fmtScaled(isLast ? totalApplications : BigDecimal.ZERO, divisor, outScale),
                fmtScaled(isLast ? wcChange : BigDecimal.ZERO, divisor, outScale)
            ));
            ymCur = ymCur.plusMonths(1);
        }

        return new ReportingDtos.FundsFlowReportDto(
            fromDate,
            toDate,
            includeOptional,
            includePostDated,
            roundingScale,
            fmtScaled(openCa, divisor, outScale),
            fmtScaled(closeCa, divisor, outScale),
            fmtScaled(openCl, divisor, outScale),
            fmtScaled(closeCl, divisor, outScale),
            fmtScaled(openWc, divisor, outScale),
            fmtScaled(closeWc, divisor, outScale),
            fmtScaled(wcChange, divisor, outScale),
            fmtScaled(fundsFromOperations, divisor, outScale),
            fmtScaled(totalSources, divisor, outScale),
            fmtScaled(totalApplications, divisor, outScale),
            fmtScaled(diff, divisor, outScale),
            balanced,
            sources,
            applications,
            wcLines,
            monthly
        );
    }

    // =========================================================================
    // Configurable Ageing Engine (DUE_DATE / BILL_DATE, Custom Buckets, Ledger/Group, ON_ACCOUNT)
    // =========================================================================

    private ReportingDtos.AgeingReportDto computeAgeingInTx(
        UUID companyId,
        CompanyMeta company,
        String type,
        LocalDate asOfDate,
        String ageingBy,
        String rawBuckets,
        UUID filterLedgerId,
        UUID filterGroupId,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale
    ) {
        int scale = company.currencyScale();
        BigDecimal divisor = roundingDivisor(roundingScale);
        int outScale = outputScale(roundingScale, scale);

        Map<UUID, GroupRow> groupsById = loadCompanyGroups(companyId);
        Set<UUID> allowedGroupIds = new HashSet<>();
        if (filterGroupId != null) {
            collectSubtreeGroups(filterGroupId, groupsById, allowedGroupIds);
        }

        List<RawBillAllocRow> rows = new ArrayList<>(businessJdbcTemplate.query(
            """
            SELECT ba.id, ba.journal_id, ba.ledger_id AS party_ledger_id, l.name AS party_name,
                   l.gstin AS party_gstin, l.group_id, ba.allocation_type, ba.bill_name,
                   COALESCE(j.effective_date, j.voucher_date) AS eff_date, ba.due_date, ba.side, ba.amount
              FROM mc_bill_allocation ba
              JOIN mc_journal j
                ON j.company_id = ba.company_id
               AND j.id = ba.journal_id
              JOIN mc_ledger l
                ON l.company_id = ba.company_id
               AND l.id = ba.ledger_id
             WHERE ba.company_id = ?
               AND (
                   (j.status = 'POSTED' AND j.posting_nature = 'NORMAL' AND j.is_post_dated = false)
                   OR (? AND j.posting_nature = 'OPTIONAL' AND j.is_post_dated = false AND j.status IN ('POSTED', 'DRAFT'))
                   OR (? AND j.is_post_dated = true AND j.posting_nature = 'NORMAL' AND j.status IN ('POSTED', 'DRAFT', 'APPROVED'))
               )
               AND COALESCE(j.effective_date, j.voucher_date) <= ?
               AND ba.allocation_type IN ('NEW_REF', 'ADVANCE', 'AGST_REF', 'ON_ACCOUNT')
             ORDER BY eff_date ASC, ba.created_at ASC, ba.id ASC
            """,
            (rs, rowNum) -> new RawBillAllocRow(
                rs.getObject("id", UUID.class),
                rs.getObject("journal_id", UUID.class),
                rs.getObject("party_ledger_id", UUID.class),
                rs.getString("party_name"),
                rs.getString("party_gstin"),
                rs.getObject("group_id", UUID.class),
                rs.getString("allocation_type"),
                rs.getString("bill_name"),
                rs.getObject("eff_date", LocalDate.class),
                rs.getObject("due_date", LocalDate.class),
                rs.getString("side"),
                rs.getBigDecimal("amount")
            ),
            companyId,
            includeOptional,
            includePostDated,
            asOfDate
        ));

        return assembleAgeingReport(
            type,
            asOfDate,
            ageingBy,
            rawBuckets,
            filterLedgerId,
            filterGroupId,
            includeOptional,
            includePostDated,
            roundingScale,
            allowedGroupIds,
            groupsById,
            rows,
            divisor,
            outScale
        );
    }

    static ReportingDtos.AgeingReportDto assembleAgeingReport(
        String type,
        LocalDate asOfDate,
        String ageingBy,
        String rawBuckets,
        UUID filterLedgerId,
        UUID filterGroupId,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale,
        Set<UUID> allowedGroupIds,
        Map<UUID, GroupRow> groupsById,
        List<RawBillAllocRow> rows,
        BigDecimal divisor,
        int outScale
    ) {
        boolean receivables = !"PAYABLES".equalsIgnoreCase(type);
        boolean includeBothSides = "ALL".equalsIgnoreCase(type);
        List<ReportingDtos.AgeingBucketDefinitionDto> bucketDefs = parseAgeingBuckets(rawBuckets);
        String normalizedBucketsSpec = bucketDefs.stream()
            .map(ReportingDtos.AgeingBucketDefinitionDto::label)
            .reduce((a, b) -> a + "," + b)
            .orElse("0-30,31-60,61-90,90+");

        Map<String, BillAcc> billMap = new LinkedHashMap<>();
        Map<UUID, OnAccountAcc> onAccountMap = new LinkedHashMap<>();

        for (RawBillAllocRow r : rows) {
            if (filterLedgerId != null && !filterLedgerId.equals(r.partyLedgerId())) {
                continue;
            }
            if (filterGroupId != null && (r.groupId() == null || !allowedGroupIds.contains(r.groupId()))) {
                continue;
            }
            if (!includeBothSides && filterLedgerId == null) {
                boolean isDebtorSide = isUnderNamedBranch(r.groupId(), "Sundry Debtors", groupsById);
                boolean isCreditorSide = isUnderNamedBranch(r.groupId(), "Sundry Creditors", groupsById);
                if (receivables && isCreditorSide && !isDebtorSide) {
                    continue;
                }
                if (!receivables && isDebtorSide && !isCreditorSide) {
                    continue;
                }
            }

            if ("ON_ACCOUNT".equals(r.allocationType())) {
                OnAccountAcc oa = onAccountMap.computeIfAbsent(
                    r.partyLedgerId(),
                    k -> new OnAccountAcc(r.partyLedgerId(), r.partyName(), r.partyGstin())
                );
                if ("DR".equals(r.side())) {
                    oa.drTotal = oa.drTotal.add(r.amount());
                } else {
                    oa.crTotal = oa.crTotal.add(r.amount());
                }
                continue;
            }

            if (r.billName() == null || r.billName().isBlank()) {
                continue;
            }
            String key = r.partyLedgerId() + "::" + r.billName().trim().toLowerCase(Locale.ROOT);
            BillAcc acc = billMap.computeIfAbsent(key, k -> new BillAcc(
                r.id(),
                r.journalId(),
                r.partyLedgerId(),
                r.partyName(),
                r.partyGstin(),
                r.billName().trim(),
                r.voucherDate(),
                r.dueDate()
            ));

            if ("NEW_REF".equals(r.allocationType()) || "ADVANCE".equals(r.allocationType())) {
                if (acc.originVoucherId == null || r.voucherDate().isBefore(acc.billDate)) {
                    acc.originId = r.id();
                    acc.originVoucherId = r.journalId();
                    acc.billDate = r.voucherDate();
                }
                if (r.dueDate() != null && (acc.dueDate == null || r.dueDate().isBefore(acc.dueDate))) {
                    acc.dueDate = r.dueDate();
                }
            }
            if ("DR".equals(r.side())) {
                acc.drTotal = acc.drTotal.add(r.amount());
            } else {
                acc.crTotal = acc.crTotal.add(r.amount());
            }
        }

        List<ReportingDtos.AgeingBillRowDto> billDtos = new ArrayList<>();
        Map<UUID, PartyAgeingAcc> partyMap = new LinkedHashMap<>();
        BigDecimal total0To30 = BigDecimal.ZERO;
        BigDecimal total31To60 = BigDecimal.ZERO;
        BigDecimal total61To90 = BigDecimal.ZERO;
        BigDecimal totalOver90 = BigDecimal.ZERO;
        Map<String, BigDecimal> dynamicTotals = new LinkedHashMap<>();
        for (ReportingDtos.AgeingBucketDefinitionDto def : bucketDefs) {
            dynamicTotals.put(def.code(), BigDecimal.ZERO);
        }

        for (BillAcc acc : billMap.values()) {
            BigDecimal pending;
            BigDecimal origAmt;
            if (includeBothSides) {
                BigDecimal drMinusCr = acc.drTotal.subtract(acc.crTotal);
                pending = drMinusCr.abs();
                origAmt = drMinusCr.signum() >= 0 ? acc.drTotal : acc.crTotal;
            } else {
                pending = receivables
                    ? acc.drTotal.subtract(acc.crTotal)
                    : acc.crTotal.subtract(acc.drTotal);
                origAmt = receivables ? acc.drTotal : acc.crTotal;
            }
            if (pending.signum() <= 0) {
                continue;
            }
            LocalDate effDueDate = acc.dueDate != null ? acc.dueDate : acc.billDate;
            long ageDays = Math.max(0L, ChronoUnit.DAYS.between(acc.billDate, asOfDate));
            long overdueDays = Math.max(0L, ChronoUnit.DAYS.between(effDueDate, asOfDate));
            long basisDays = "BILL_DATE".equals(ageingBy) ? ageDays : overdueDays;

            // Standard 4 legacy buckets for backward compatibility
            BigDecimal b0 = BigDecimal.ZERO;
            BigDecimal b31 = BigDecimal.ZERO;
            BigDecimal b61 = BigDecimal.ZERO;
            BigDecimal b90 = BigDecimal.ZERO;
            if (basisDays <= 30L) {
                b0 = pending;
                total0To30 = total0To30.add(pending);
            } else if (basisDays <= 60L) {
                b31 = pending;
                total31To60 = total31To60.add(pending);
            } else if (basisDays <= 90L) {
                b61 = pending;
                total61To90 = total61To90.add(pending);
            } else {
                b90 = pending;
                totalOver90 = totalOver90.add(pending);
            }

            // Dynamic configured buckets
            String matchedBucketCode = bucketDefs.getLast().code();
            Map<String, String> rowDynamicMap = new LinkedHashMap<>();
            for (ReportingDtos.AgeingBucketDefinitionDto def : bucketDefs) {
                boolean matches = basisDays >= def.minDays()
                    && (def.maxDaysInclusive() == null || basisDays <= def.maxDaysInclusive());
                if (matches) {
                    matchedBucketCode = def.code();
                    rowDynamicMap.put(def.code(), fmtScaled(pending, divisor, outScale));
                    dynamicTotals.merge(def.code(), pending, BigDecimal::add);
                } else {
                    rowDynamicMap.put(def.code(), fmtScaled(BigDecimal.ZERO, divisor, outScale));
                }
            }

            billDtos.add(new ReportingDtos.AgeingBillRowDto(
                acc.originId,
                acc.originVoucherId,
                acc.partyLedgerId,
                acc.partyName,
                acc.partyGstin,
                acc.billName,
                acc.billDate,
                effDueDate,
                ageDays,
                overdueDays,
                matchedBucketCode,
                fmtScaled(origAmt, divisor, outScale),
                fmtScaled(pending, divisor, outScale),
                fmtScaled(b0, divisor, outScale),
                fmtScaled(b31, divisor, outScale),
                fmtScaled(b61, divisor, outScale),
                fmtScaled(b90, divisor, outScale),
                rowDynamicMap
            ));

            PartyAgeingAcc pAcc = partyMap.computeIfAbsent(
                acc.partyLedgerId,
                k -> new PartyAgeingAcc(acc.partyLedgerId, acc.partyName, acc.partyGstin, bucketDefs)
            );
            pAcc.billCount++;
            pAcc.b0 = pAcc.b0.add(b0);
            pAcc.b31 = pAcc.b31.add(b31);
            pAcc.b61 = pAcc.b61.add(b61);
            pAcc.b90 = pAcc.b90.add(b90);
            pAcc.total = pAcc.total.add(pending);
            pAcc.dynamicBuckets.merge(matchedBucketCode, pending, BigDecimal::add);
        }

        // On-Account balance rows
        List<ReportingDtos.AgeingOnAccountRowDto> onAccountRows = new ArrayList<>();
        BigDecimal totalOnAccount = BigDecimal.ZERO;
        for (OnAccountAcc oa : onAccountMap.values()) {
            BigDecimal net = receivables
                ? oa.crTotal.subtract(oa.drTotal)
                : oa.drTotal.subtract(oa.crTotal);
            if (net.signum() == 0) {
                continue;
            }
            totalOnAccount = totalOnAccount.add(net);
            String side = oa.drTotal.compareTo(oa.crTotal) >= 0 ? "DR" : "CR";
            onAccountRows.add(new ReportingDtos.AgeingOnAccountRowDto(
                oa.ledgerId,
                oa.partyName,
                oa.partyGstin,
                fmtScaled(net.abs(), divisor, outScale),
                side
            ));
            PartyAgeingAcc pAcc = partyMap.computeIfAbsent(
                oa.ledgerId,
                k -> new PartyAgeingAcc(oa.ledgerId, oa.partyName, oa.partyGstin, bucketDefs)
            );
            pAcc.onAccount = pAcc.onAccount.add(net);
        }

        billDtos.sort(Comparator.comparing(ReportingDtos.AgeingBillRowDto::billDate)
            .thenComparing(ReportingDtos.AgeingBillRowDto::billName));

        List<ReportingDtos.AgeingPartySummaryDto> partySummaries = partyMap.values().stream()
            .map(p -> {
                Map<String, String> pDyn = new LinkedHashMap<>();
                for (ReportingDtos.AgeingBucketDefinitionDto def : bucketDefs) {
                    pDyn.put(def.code(), fmtScaled(p.dynamicBuckets.getOrDefault(def.code(), BigDecimal.ZERO), divisor, outScale));
                }
                return new ReportingDtos.AgeingPartySummaryDto(
                    p.ledgerId,
                    p.partyName,
                    p.partyGstin,
                    p.billCount,
                    fmtScaled(p.b0, divisor, outScale),
                    fmtScaled(p.b31, divisor, outScale),
                    fmtScaled(p.b61, divisor, outScale),
                    fmtScaled(p.b90, divisor, outScale),
                    fmtScaled(p.total, divisor, outScale),
                    fmtScaled(p.onAccount, divisor, outScale),
                    pDyn
                );
            })
            .toList();

        BigDecimal totalPending = total0To30.add(total31To60).add(total61To90).add(totalOver90);
        BigDecimal netAfterOnAccount = totalPending.subtract(totalOnAccount);

        ReportingDtos.AgeingBucketTotalsDto bucketTotals = new ReportingDtos.AgeingBucketTotalsDto(
            fmtScaled(total0To30, divisor, outScale),
            fmtScaled(total31To60, divisor, outScale),
            fmtScaled(total61To90, divisor, outScale),
            fmtScaled(totalOver90, divisor, outScale),
            fmtScaled(totalPending, divisor, outScale)
        );
        Map<String, String> dynamicBucketTotalsStr = new LinkedHashMap<>();
        for (ReportingDtos.AgeingBucketDefinitionDto def : bucketDefs) {
            dynamicBucketTotalsStr.put(
                def.code(),
                fmtScaled(dynamicTotals.getOrDefault(def.code(), BigDecimal.ZERO), divisor, outScale)
            );
        }

        return new ReportingDtos.AgeingReportDto(
            type,
            asOfDate,
            ageingBy,
            normalizedBucketsSpec,
            filterLedgerId,
            filterGroupId,
            includeOptional,
            includePostDated,
            roundingScale,
            fmtScaled(total0To30, divisor, outScale),
            fmtScaled(total31To60, divisor, outScale),
            fmtScaled(total61To90, divisor, outScale),
            fmtScaled(totalOver90, divisor, outScale),
            fmtScaled(totalPending, divisor, outScale),
            fmtScaled(totalOnAccount, divisor, outScale),
            fmtScaled(netAfterOnAccount, divisor, outScale),
            bucketTotals,
            bucketDefs,
            dynamicBucketTotalsStr,
            partySummaries,
            billDtos,
            onAccountRows
        );
    }

    /**
     * Parses custom ageing bucket specs supporting BOTH range syntax ("0-30,31-60,61-90,90+")
     * AND comma-separated numeric boundaries ("0,15,45,90" or "15,45,90").
     */
    public static List<ReportingDtos.AgeingBucketDefinitionDto> parseAgeingBuckets(String rawBuckets) {
        if (rawBuckets == null || rawBuckets.isBlank()) {
            return List.of(
                new ReportingDtos.AgeingBucketDefinitionDto("0_30", "0-30", 0L, 30L),
                new ReportingDtos.AgeingBucketDefinitionDto("31_60", "31-60", 31L, 60L),
                new ReportingDtos.AgeingBucketDefinitionDto("61_90", "61-90", 61L, 90L),
                new ReportingDtos.AgeingBucketDefinitionDto("GT_90", "90+", 91L, null)
            );
        }
        String[] parts = rawBuckets.split(",");
        boolean rangeMode = rawBuckets.contains("-") || rawBuckets.contains("+") || rawBuckets.contains(">");
        List<ReportingDtos.AgeingBucketDefinitionDto> defs = new ArrayList<>();

        if (rangeMode) {
            for (String rawPart : parts) {
                String p = rawPart.trim();
                if (p.isEmpty()) {
                    continue;
                }
                if (p.endsWith("+")) {
                    long base = parseNonNegLong(p.substring(0, p.length() - 1).trim(), rawBuckets);
                    defs.add(new ReportingDtos.AgeingBucketDefinitionDto("GT_" + base, base + "+", base + 1L, null));
                } else if (p.startsWith(">")) {
                    long base = parseNonNegLong(p.substring(1).trim(), rawBuckets);
                    defs.add(new ReportingDtos.AgeingBucketDefinitionDto("GT_" + base, ">" + base, base + 1L, null));
                } else if (p.contains("-")) {
                    String[] bounds = p.split("-", 2);
                    long min = parseNonNegLong(bounds[0].trim(), rawBuckets);
                    long max = parseNonNegLong(bounds[1].trim(), rawBuckets);
                    if (max < min) {
                        throw invalidBucketSpec(rawBuckets);
                    }
                    defs.add(new ReportingDtos.AgeingBucketDefinitionDto(min + "_" + max, min + "-" + max, min, max));
                } else {
                    throw invalidBucketSpec(rawBuckets);
                }
            }
            if (defs.isEmpty()) {
                throw invalidBucketSpec(rawBuckets);
            }
            return List.copyOf(defs);
        }

        List<Long> cuts = new ArrayList<>();
        for (String rawPart : parts) {
            String p = rawPart.trim();
            if (p.isEmpty()) {
                continue;
            }
            long v = parseNonNegLong(p, rawBuckets);
            if (v > 0L) {
                cuts.add(v);
            }
        }
        if (cuts.isEmpty()) {
            throw invalidBucketSpec(rawBuckets);
        }
        cuts.sort(Long::compareTo);
        long prevStart = 0L;
        for (Long cut : cuts) {
            if (cut < prevStart) {
                continue;
            }
            defs.add(new ReportingDtos.AgeingBucketDefinitionDto(
                prevStart + "_" + cut, prevStart + "-" + cut, prevStart, cut
            ));
            prevStart = cut + 1L;
        }
        long lastCut = cuts.getLast();
        defs.add(new ReportingDtos.AgeingBucketDefinitionDto("GT_" + lastCut, lastCut + "+", lastCut + 1L, null));
        return List.copyOf(defs);
    }

    private static long parseNonNegLong(String token, String rawSpec) {
        try {
            long val = Long.parseLong(token);
            if (val < 0L || val > 36500L) {
                throw invalidBucketSpec(rawSpec);
            }
            return val;
        } catch (NumberFormatException ex) {
            throw invalidBucketSpec(rawSpec);
        }
    }

    private static MoneyCraftException invalidBucketSpec(String rawSpec) {
        return new MoneyCraftException(
            HttpStatus.UNPROCESSABLE_ENTITY,
            "MC-RPT-INVALID-AGEING-BUCKETS",
            "Invalid Ageing Buckets Specification",
            "Could not parse ageing buckets '" + rawSpec + "'. Use e.g. '0-30,31-60,61-90,90+' or '0,15,45,90'."
        );
    }

    private DueTillTodayTotals computeDueTillDateTotals(
        UUID companyId,
        LocalDate asOfDate,
        Map<UUID, GroupRow> groupsById,
        boolean includePostDated
    ) {
        List<RawBillAllocRow> rows = businessJdbcTemplate.query(
            """
            SELECT ba.id, ba.journal_id, ba.ledger_id AS party_ledger_id, l.name AS party_name,
                   l.gstin AS party_gstin, l.group_id, ba.allocation_type, ba.bill_name,
                   COALESCE(j.effective_date, j.voucher_date) AS eff_date, ba.due_date, ba.side, ba.amount
              FROM mc_bill_allocation ba
              JOIN mc_journal j
                ON j.company_id = ba.company_id
               AND j.id = ba.journal_id
              JOIN mc_ledger l
                ON l.company_id = ba.company_id
               AND l.id = ba.ledger_id
             WHERE ba.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND (? OR j.is_post_dated = false)
               AND COALESCE(j.effective_date, j.voucher_date) <= ?
               AND ba.allocation_type IN ('NEW_REF', 'ADVANCE', 'AGST_REF')
             ORDER BY eff_date ASC, ba.created_at ASC, ba.id ASC
            """,
            (rs, rowNum) -> new RawBillAllocRow(
                rs.getObject("id", UUID.class),
                rs.getObject("journal_id", UUID.class),
                rs.getObject("party_ledger_id", UUID.class),
                rs.getString("party_name"),
                rs.getString("party_gstin"),
                rs.getObject("group_id", UUID.class),
                rs.getString("allocation_type"),
                rs.getString("bill_name"),
                rs.getObject("eff_date", LocalDate.class),
                rs.getObject("due_date", LocalDate.class),
                rs.getString("side"),
                rs.getBigDecimal("amount")
            ),
            companyId,
            includePostDated,
            asOfDate
        );

        Map<String, BillAcc> recMap = new LinkedHashMap<>();
        Map<String, BillAcc> payMap = new LinkedHashMap<>();
        for (RawBillAllocRow r : rows) {
            if (r.billName() == null || r.billName().isBlank()) {
                continue;
            }
            boolean isDebtor = isUnderNamedBranch(r.groupId(), "Sundry Debtors", groupsById);
            boolean isCreditor = isUnderNamedBranch(r.groupId(), "Sundry Creditors", groupsById);
            Map<String, BillAcc> target = isDebtor ? recMap : (isCreditor ? payMap : null);
            if (target == null) {
                continue;
            }
            String key = r.partyLedgerId() + "::" + r.billName().trim().toLowerCase(Locale.ROOT);
            BillAcc acc = target.computeIfAbsent(key, k -> new BillAcc(
                r.id(), r.journalId(), r.partyLedgerId(), r.partyName(), r.partyGstin(),
                r.billName().trim(), r.voucherDate(), r.dueDate()
            ));
            if ("NEW_REF".equals(r.allocationType()) || "ADVANCE".equals(r.allocationType())) {
                if (r.dueDate() != null && (acc.dueDate == null || r.dueDate().isBefore(acc.dueDate))) {
                    acc.dueDate = r.dueDate();
                }
            }
            if ("DR".equals(r.side())) {
                acc.drTotal = acc.drTotal.add(r.amount());
            } else {
                acc.crTotal = acc.crTotal.add(r.amount());
            }
        }

        BigDecimal debtorsDue = BigDecimal.ZERO;
        for (BillAcc acc : recMap.values()) {
            BigDecimal pending = acc.drTotal.subtract(acc.crTotal);
            LocalDate effDue = acc.dueDate != null ? acc.dueDate : acc.billDate;
            if (pending.signum() > 0 && !effDue.isAfter(asOfDate)) {
                debtorsDue = debtorsDue.add(pending);
            }
        }
        BigDecimal creditorsDue = BigDecimal.ZERO;
        for (BillAcc acc : payMap.values()) {
            BigDecimal pending = acc.crTotal.subtract(acc.drTotal);
            LocalDate effDue = acc.dueDate != null ? acc.dueDate : acc.billDate;
            if (pending.signum() > 0 && !effDue.isAfter(asOfDate)) {
                creditorsDue = creditorsDue.add(pending);
            }
        }
        return new DueTillTodayTotals(debtorsDue, creditorsDue);
    }

    // =========================================================================
    // Ledger Snapshot, Forex Reclassification & TB Group Tree
    // =========================================================================

    private LedgerComputationSnapshot computeLedgers(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated
    ) {
        Map<UUID, GroupRow> groupsById = loadCompanyGroups(companyId);
        Map<UUID, List<GroupRow>> childGroupsByParent = new LinkedHashMap<>();
        for (GroupRow g : groupsById.values()) {
            if (g.parentGroupId() != null) {
                childGroupsByParent.computeIfAbsent(g.parentGroupId(), k -> new ArrayList<>()).add(g);
            }
        }

        List<LedgerMasterRow> ledgerMasters = businessJdbcTemplate.query(
            """
            SELECT id, name, alias_code, group_id, opening_balance, opening_side
              FROM mc_ledger
             WHERE company_id = ?
               AND active = true
             ORDER BY name ASC
            """,
            (rs, rowNum) -> new LedgerMasterRow(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("alias_code"),
                rs.getObject("group_id", UUID.class),
                rs.getBigDecimal("opening_balance"),
                rs.getString("opening_side")
            ),
            companyId
        );

        Map<UUID, BigDecimal[]> movementMap = new HashMap<>();
        businessJdbcTemplate.query(
            """
            SELECT e.ledger_id,
                   COALESCE(SUM(CASE WHEN COALESCE(j.effective_date, j.voucher_date) < ? AND e.side = 'DR'
                                     THEN e.amount ELSE 0 END), 0) AS pre_dr,
                   COALESCE(SUM(CASE WHEN COALESCE(j.effective_date, j.voucher_date) < ? AND e.side = 'CR'
                                     THEN e.amount ELSE 0 END), 0) AS pre_cr,
                   COALESCE(SUM(CASE WHEN COALESCE(j.effective_date, j.voucher_date) >= ?
                                      AND COALESCE(j.effective_date, j.voucher_date) <= ? AND e.side = 'DR'
                                     THEN e.amount ELSE 0 END), 0) AS per_dr,
                   COALESCE(SUM(CASE WHEN COALESCE(j.effective_date, j.voucher_date) >= ?
                                      AND COALESCE(j.effective_date, j.voucher_date) <= ? AND e.side = 'CR'
                                     THEN e.amount ELSE 0 END), 0) AS per_cr
              FROM mc_entry e
              JOIN mc_journal j
                ON j.company_id = e.company_id
               AND j.id = e.journal_id
             WHERE j.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND e.posting_batch_no = j.current_posting_batch_no
               AND e.is_reversal = false
               AND COALESCE(j.effective_date, j.voucher_date) <= ?
             GROUP BY e.ledger_id
            """,
            rs -> {
                movementMap.put(
                    rs.getObject("ledger_id", UUID.class),
                    new BigDecimal[]{
                        rs.getBigDecimal("pre_dr"),
                        rs.getBigDecimal("pre_cr"),
                        rs.getBigDecimal("per_dr"),
                        rs.getBigDecimal("per_cr")
                    }
                );
            },
            fromDate,
            fromDate,
            fromDate,
            toDate,
            fromDate,
            toDate,
            companyId,
            toDate
        );

        if (includeOptional) {
            businessJdbcTemplate.query(
                """
                SELECT jl.ledger_id,
                       COALESCE(SUM(CASE WHEN COALESCE(j.effective_date, j.voucher_date) < ? AND jl.side = 'DR'
                                         THEN jl.amount ELSE 0 END), 0) AS pre_dr,
                       COALESCE(SUM(CASE WHEN COALESCE(j.effective_date, j.voucher_date) < ? AND jl.side = 'CR'
                                         THEN jl.amount ELSE 0 END), 0) AS pre_cr,
                       COALESCE(SUM(CASE WHEN COALESCE(j.effective_date, j.voucher_date) >= ?
                                          AND COALESCE(j.effective_date, j.voucher_date) <= ? AND jl.side = 'DR'
                                         THEN jl.amount ELSE 0 END), 0) AS per_dr,
                       COALESCE(SUM(CASE WHEN COALESCE(j.effective_date, j.voucher_date) >= ?
                                          AND COALESCE(j.effective_date, j.voucher_date) <= ? AND jl.side = 'CR'
                                         THEN jl.amount ELSE 0 END), 0) AS per_cr
                  FROM mc_journal_line jl
                  JOIN mc_journal j
                    ON j.company_id = jl.company_id
                   AND j.id = jl.journal_id
                 WHERE j.company_id = ?
                   AND j.posting_nature = 'OPTIONAL'
                   AND j.is_post_dated = false
                   AND j.status IN ('POSTED', 'DRAFT')
                   AND COALESCE(j.effective_date, j.voucher_date) <= ?
                 GROUP BY jl.ledger_id
                """,
                rs -> {
                    UUID lid = rs.getObject("ledger_id", UUID.class);
                    BigDecimal[] cur = movementMap.computeIfAbsent(
                        lid,
                        k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO}
                    );
                    cur[0] = cur[0].add(rs.getBigDecimal("pre_dr"));
                    cur[1] = cur[1].add(rs.getBigDecimal("pre_cr"));
                    cur[2] = cur[2].add(rs.getBigDecimal("per_dr"));
                    cur[3] = cur[3].add(rs.getBigDecimal("per_cr"));
                },
                fromDate,
                fromDate,
                fromDate,
                toDate,
                fromDate,
                toDate,
                companyId,
                toDate
            );
        }

        if (includePostDated) {
            businessJdbcTemplate.query(
                """
                SELECT jl.ledger_id,
                       COALESCE(SUM(CASE WHEN COALESCE(j.effective_date, j.voucher_date) < ? AND jl.side = 'DR'
                                         THEN jl.amount ELSE 0 END), 0) AS pre_dr,
                       COALESCE(SUM(CASE WHEN COALESCE(j.effective_date, j.voucher_date) < ? AND jl.side = 'CR'
                                         THEN jl.amount ELSE 0 END), 0) AS pre_cr,
                       COALESCE(SUM(CASE WHEN COALESCE(j.effective_date, j.voucher_date) >= ?
                                          AND COALESCE(j.effective_date, j.voucher_date) <= ? AND jl.side = 'DR'
                                         THEN jl.amount ELSE 0 END), 0) AS per_dr,
                       COALESCE(SUM(CASE WHEN COALESCE(j.effective_date, j.voucher_date) >= ?
                                          AND COALESCE(j.effective_date, j.voucher_date) <= ? AND jl.side = 'CR'
                                         THEN jl.amount ELSE 0 END), 0) AS per_cr
                  FROM mc_journal_line jl
                  JOIN mc_journal j
                    ON j.company_id = jl.company_id
                   AND j.id = jl.journal_id
                 WHERE j.company_id = ?
                   AND j.is_post_dated = true
                   AND j.posting_nature = 'NORMAL'
                   AND j.status IN ('POSTED', 'DRAFT', 'APPROVED')
                   AND COALESCE(j.effective_date, j.voucher_date) <= ?
                 GROUP BY jl.ledger_id
                """,
                rs -> {
                    UUID lid = rs.getObject("ledger_id", UUID.class);
                    BigDecimal[] cur = movementMap.computeIfAbsent(
                        lid,
                        k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO}
                    );
                    cur[0] = cur[0].add(rs.getBigDecimal("pre_dr"));
                    cur[1] = cur[1].add(rs.getBigDecimal("pre_cr"));
                    cur[2] = cur[2].add(rs.getBigDecimal("per_dr"));
                    cur[3] = cur[3].add(rs.getBigDecimal("per_cr"));
                },
                fromDate,
                fromDate,
                fromDate,
                toDate,
                fromDate,
                toDate,
                companyId,
                toDate
            );
        }

        // Per-ledger Unadjusted Forex deltas (positive = Gain Cr, negative = Loss Dr)
        Map<UUID, BigDecimal[]> forexMap = queryUnadjustedForexByLedger(companyId, fromDate, toDate, includePostDated);

        return buildLedgerSnapshot(groupsById, childGroupsByParent, ledgerMasters, movementMap, forexMap);
    }

    static LedgerComputationSnapshot buildLedgerSnapshot(
        Map<UUID, GroupRow> groupsById,
        Map<UUID, List<GroupRow>> childGroupsByParent,
        List<LedgerMasterRow> ledgerMasters,
        Map<UUID, BigDecimal[]> movementMap,
        Map<UUID, BigDecimal[]> forexMap
    ) {
        List<ComputedLedger> computed = new ArrayList<>(ledgerMasters.size());
        Map<UUID, List<ComputedLedger>> ledgersByGroup = new LinkedHashMap<>();
        BigDecimal totalPreForex = BigDecimal.ZERO;
        BigDecimal totalClosingForex = BigDecimal.ZERO;

        for (LedgerMasterRow lm : ledgerMasters) {
            BigDecimal initDr = "DR".equals(lm.openingSide()) ? lm.openingBalance() : BigDecimal.ZERO;
            BigDecimal initCr = "CR".equals(lm.openingSide()) ? lm.openingBalance() : BigDecimal.ZERO;
            BigDecimal[] mv = movementMap.get(lm.id());
            BigDecimal preDr = mv != null ? mv[0] : BigDecimal.ZERO;
            BigDecimal preCr = mv != null ? mv[1] : BigDecimal.ZERO;
            BigDecimal perDr = mv != null ? mv[2] : BigDecimal.ZERO;
            BigDecimal perCr = mv != null ? mv[3] : BigDecimal.ZERO;

            BigDecimal[] fx = forexMap != null ? forexMap.get(lm.id()) : null;
            BigDecimal preFx = fx != null ? fx[0] : BigDecimal.ZERO;
            BigDecimal perFx = fx != null ? fx[1] : BigDecimal.ZERO;
            BigDecimal closeFx = preFx.add(perFx);
            totalPreForex = totalPreForex.add(preFx);
            totalClosingForex = totalClosingForex.add(closeFx);

            // Reclassify unadjusted forex residual out of party ledger so cleared forex party shows 0.00
            BigDecimal openNetDrMinusCr = initDr.subtract(initCr).add(preDr).subtract(preCr).add(preFx);
            BigDecimal openDr = openNetDrMinusCr.signum() > 0 ? openNetDrMinusCr : BigDecimal.ZERO;
            BigDecimal openCr = openNetDrMinusCr.signum() < 0 ? openNetDrMinusCr.negate() : BigDecimal.ZERO;

            BigDecimal closeNetDrMinusCr = initDr.subtract(initCr).add(preDr).subtract(preCr)
                .add(perDr).subtract(perCr).add(closeFx);
            BigDecimal closeDr = closeNetDrMinusCr.signum() > 0 ? closeNetDrMinusCr : BigDecimal.ZERO;
            BigDecimal closeCr = closeNetDrMinusCr.signum() < 0 ? closeNetDrMinusCr.negate() : BigDecimal.ZERO;

            ComputedLedger cl = new ComputedLedger(
                lm.id(),
                lm.name(),
                lm.aliasCode(),
                lm.groupId(),
                initDr,
                initCr,
                openDr,
                openCr,
                perDr,
                perCr,
                closeDr,
                closeCr
            );
            computed.add(cl);
            if (lm.groupId() != null) {
                ledgersByGroup.computeIfAbsent(lm.groupId(), k -> new ArrayList<>()).add(cl);
            }
        }

        return new LedgerComputationSnapshot(
            groupsById,
            childGroupsByParent,
            computed,
            ledgersByGroup,
            totalPreForex,
            totalClosingForex
        );
    }

    private Map<UUID, BigDecimal[]> queryUnadjustedForexByLedger(
        UUID companyId,
        LocalDate fromDate,
        LocalDate toDate,
        boolean includePostDated
    ) {
        Map<UUID, BigDecimal[]> map = new HashMap<>();
        businessJdbcTemplate.query(
            """
            SELECT ba.ledger_id,
                   COALESCE(SUM(CASE WHEN COALESCE(j.effective_date, j.voucher_date) < ?
                                     THEN ba.unadjusted_forex_delta ELSE 0 END), 0) AS pre_fx,
                   COALESCE(SUM(CASE WHEN COALESCE(j.effective_date, j.voucher_date) >= ?
                                      AND COALESCE(j.effective_date, j.voucher_date) <= ?
                                     THEN ba.unadjusted_forex_delta ELSE 0 END), 0) AS per_fx
              FROM mc_bill_allocation ba
              JOIN mc_journal j
                ON j.company_id = ba.company_id
               AND j.id = ba.journal_id
             WHERE ba.company_id = ?
               AND ba.forex_swept_journal_id IS NULL
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND (? OR j.is_post_dated = false)
               AND COALESCE(j.effective_date, j.voucher_date) <= ?
             GROUP BY ba.ledger_id
            """,
            rs -> {
                map.put(
                    rs.getObject("ledger_id", UUID.class),
                    new BigDecimal[]{
                        rs.getBigDecimal("pre_fx"),
                        rs.getBigDecimal("per_fx")
                    }
                );
            },
            fromDate,
            fromDate,
            toDate,
            companyId,
            includePostDated,
            toDate
        );
        return map;
    }

    private static List<ReportingDtos.TrialBalanceRowDto> buildTrialBalanceGroupTree(
        LedgerComputationSnapshot snap,
        boolean inventoryIntegrated,
        BigDecimal openingStockVal,
        BigDecimal openForexDr,
        BigDecimal openForexCr,
        BigDecimal unadjForexDr,
        BigDecimal unadjForexCr,
        BigDecimal divisor,
        int outScale
    ) {
        List<GroupRow> roots = snap.groupsById().values().stream()
            .filter(g -> g.parentGroupId() == null)
            .sorted(Comparator.comparingInt(GroupRow::sortOrder).thenComparing(GroupRow::name))
            .toList();

        boolean hasStockInHandSubGroup = findGroupByName(snap.groupsById(), "Stock-in-Hand") != null;
        List<ReportingDtos.TrialBalanceRowDto> result = new ArrayList<>();
        for (GroupRow root : roots) {
            TbGroupBuild built = buildTbGroupNode(
                root,
                snap,
                0,
                inventoryIntegrated,
                openingStockVal,
                hasStockInHandSubGroup,
                divisor,
                outScale
            );
            if (built.nonZero()) {
                result.add(built.row());
            }
        }

        // Include orphan system ledgers (group_id IS NULL, e.g. Profit & Loss A/c opening balance)
        // so SUM(depth-0 groupRows) ALWAYS equals grand totals
        for (ComputedLedger cl : snap.ledgers()) {
            if (cl.groupId() != null) {
                continue;
            }
            boolean nz = cl.openDr().signum() != 0
                || cl.openCr().signum() != 0
                || cl.periodDr().signum() != 0
                || cl.periodCr().signum() != 0
                || cl.closeDr().signum() != 0
                || cl.closeCr().signum() != 0;
            if (!nz) {
                continue;
            }
            result.add(new ReportingDtos.TrialBalanceRowDto(
                cl.id(),
                null,
                "Primary",
                cl.id(),
                cl.name(),
                null,
                cl.aliasCode(),
                cl.name(),
                "LIABILITIES",
                "PROFIT_LOSS",
                0,
                fmtScaled(cl.openDr(), divisor, outScale),
                fmtScaled(cl.openCr(), divisor, outScale),
                fmtScaled(cl.periodDr(), divisor, outScale),
                fmtScaled(cl.periodCr(), divisor, outScale),
                fmtScaled(cl.closeDr(), divisor, outScale),
                fmtScaled(cl.closeCr(), divisor, outScale),
                List.of()
            ));
        }

        if (openForexDr.signum() != 0 || openForexCr.signum() != 0
            || unadjForexDr.signum() != 0 || unadjForexCr.signum() != 0) {
            result.add(new ReportingDtos.TrialBalanceRowDto(
                null,
                null,
                "Unadjusted Forex Gain/Loss",
                null,
                "Unadjusted Forex Gain/Loss",
                null,
                "UNADJUSTED_FOREX",
                "Unadjusted Forex Gain/Loss",
                unadjForexCr.signum() >= unadjForexDr.signum() ? "LIABILITIES" : "ASSETS",
                "FOREX",
                0,
                fmtScaled(openForexDr, divisor, outScale),
                fmtScaled(openForexCr, divisor, outScale),
                fmtScaled(BigDecimal.ZERO, divisor, outScale),
                fmtScaled(BigDecimal.ZERO, divisor, outScale),
                fmtScaled(unadjForexDr, divisor, outScale),
                fmtScaled(unadjForexCr, divisor, outScale),
                List.of()
            ));
        }

        return result;
    }

    private static TbGroupBuild buildTbGroupNode(
        GroupRow group,
        LedgerComputationSnapshot snap,
        int depth,
        boolean inventoryIntegrated,
        BigDecimal openingStockVal,
        boolean hasStockInHandSubGroup,
        BigDecimal divisor,
        int outScale
    ) {
        BigDecimal openDr = BigDecimal.ZERO;
        BigDecimal openCr = BigDecimal.ZERO;
        BigDecimal perDr = BigDecimal.ZERO;
        BigDecimal perCr = BigDecimal.ZERO;
        BigDecimal closeDr = BigDecimal.ZERO;
        BigDecimal closeCr = BigDecimal.ZERO;
        List<ReportingDtos.TrialBalanceRowDto> children = new ArrayList<>();

        for (GroupRow sub : snap.childGroupsByParent().getOrDefault(group.id(), List.of())) {
            TbGroupBuild childBuilt = buildTbGroupNode(
                sub, snap, depth + 1, inventoryIntegrated, openingStockVal, hasStockInHandSubGroup, divisor, outScale
            );
            if (childBuilt.nonZero()) {
                openDr = openDr.add(childBuilt.openDr());
                openCr = openCr.add(childBuilt.openCr());
                perDr = perDr.add(childBuilt.perDr());
                perCr = perCr.add(childBuilt.perCr());
                closeDr = closeDr.add(childBuilt.closeDr());
                closeCr = closeCr.add(childBuilt.closeCr());
                children.add(childBuilt.row());
            }
        }

        boolean injectOpeningStockHere = inventoryIntegrated
            && openingStockVal.signum() > 0
            && (("Stock-in-Hand".equalsIgnoreCase(group.name()))
                || (!hasStockInHandSubGroup && "Current Assets".equalsIgnoreCase(group.name())));
        if (injectOpeningStockHere) {
            openDr = openDr.add(openingStockVal);
            closeDr = closeDr.add(openingStockVal);
            children.add(new ReportingDtos.TrialBalanceRowDto(
                null,
                group.id(),
                group.name(),
                null,
                "Opening Stock",
                group.id(),
                "OPENING_STOCK",
                "Opening Stock",
                "ASSETS",
                "STOCK",
                depth + 1,
                fmtScaled(openingStockVal, divisor, outScale),
                fmtScaled(BigDecimal.ZERO, divisor, outScale),
                fmtScaled(BigDecimal.ZERO, divisor, outScale),
                fmtScaled(BigDecimal.ZERO, divisor, outScale),
                fmtScaled(openingStockVal, divisor, outScale),
                fmtScaled(BigDecimal.ZERO, divisor, outScale),
                List.of()
            ));
        }

        if (!inventoryIntegrated || !isUnderNamedBranch(group.id(), "Stock-in-Hand", snap.groupsById())) {
            for (ComputedLedger cl : snap.ledgersByGroup().getOrDefault(group.id(), List.of())) {
                boolean nz = cl.openDr().signum() != 0
                    || cl.openCr().signum() != 0
                    || cl.periodDr().signum() != 0
                    || cl.periodCr().signum() != 0
                    || cl.closeDr().signum() != 0
                    || cl.closeCr().signum() != 0;
                if (!nz) {
                    continue;
                }
                openDr = openDr.add(cl.openDr());
                openCr = openCr.add(cl.openCr());
                perDr = perDr.add(cl.periodDr());
                perCr = perCr.add(cl.periodCr());
                closeDr = closeDr.add(cl.closeDr());
                closeCr = closeCr.add(cl.closeCr());

                children.add(new ReportingDtos.TrialBalanceRowDto(
                    cl.id(),
                    group.id(),
                    group.name(),
                    cl.id(),
                    cl.name(),
                    group.id(),
                    cl.aliasCode(),
                    cl.name(),
                    group.nature(),
                    "LEDGER",
                    depth + 1,
                    fmtScaled(cl.openDr(), divisor, outScale),
                    fmtScaled(cl.openCr(), divisor, outScale),
                    fmtScaled(cl.periodDr(), divisor, outScale),
                    fmtScaled(cl.periodCr(), divisor, outScale),
                    fmtScaled(cl.closeDr(), divisor, outScale),
                    fmtScaled(cl.closeCr(), divisor, outScale),
                    List.of()
                ));
            }
        }

        boolean nonZero = openDr.signum() != 0
            || openCr.signum() != 0
            || perDr.signum() != 0
            || perCr.signum() != 0
            || closeDr.signum() != 0
            || closeCr.signum() != 0;

        ReportingDtos.TrialBalanceRowDto row = new ReportingDtos.TrialBalanceRowDto(
            group.id(),
            group.id(),
            group.name(),
            null,
            null,
            group.parentGroupId(),
            group.aliasCode(),
            group.name(),
            group.nature(),
            "GROUP",
            depth,
            fmtScaled(openDr, divisor, outScale),
            fmtScaled(openCr, divisor, outScale),
            fmtScaled(perDr, divisor, outScale),
            fmtScaled(perCr, divisor, outScale),
            fmtScaled(closeDr, divisor, outScale),
            fmtScaled(closeCr, divisor, outScale),
            children
        );

        return new TbGroupBuild(row, openDr, openCr, perDr, perCr, closeDr, closeCr, nonZero);
    }

    // =========================================================================
    // Metadata & Utility Helpers
    // =========================================================================

    private Map<UUID, GroupRow> loadCompanyGroups(UUID companyId) {
        Map<UUID, GroupRow> map = new LinkedHashMap<>();
        businessJdbcTemplate.query(
            """
            SELECT id, name, alias_code, parent_group_id, nature, affects_gross_profit,
                   schedule_iii_line_code, sort_order
              FROM mc_account_group
             WHERE company_id = ?
             ORDER BY sort_order ASC, name ASC
            """,
            rs -> {
                UUID id = rs.getObject("id", UUID.class);
                map.put(id, new GroupRow(
                    id,
                    rs.getString("name"),
                    rs.getString("alias_code"),
                    rs.getObject("parent_group_id", UUID.class),
                    rs.getString("nature"),
                    rs.getBoolean("affects_gross_profit"),
                    rs.getString("schedule_iii_line_code"),
                    rs.getInt("sort_order")
                ));
            },
            companyId
        );
        return map;
    }

    private CompanyMeta loadCompanyMeta(UUID companyId) {
        List<CompanyMeta> list = businessJdbcTemplate.query(
            """
            SELECT legal_name, financial_year_from, books_beginning_from, currency_scale, inventory_integrated
              FROM mc_company
             WHERE id = ?
            """,
            (rs, rowNum) -> new CompanyMeta(
                rs.getString("legal_name"),
                rs.getObject("financial_year_from", LocalDate.class),
                rs.getObject("books_beginning_from", LocalDate.class),
                rs.getInt("currency_scale"),
                rs.getBoolean("inventory_integrated")
            ),
            companyId
        );
        if (list.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-COMPANY-NOT-FOUND",
                "Company Not Found",
                "Company " + companyId + " does not exist."
            );
        }
        return list.getFirst();
    }

    private int countActiveStockItems(UUID companyId) {
        Integer cnt = businessJdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM mc_stock_item WHERE company_id = ? AND active = true",
            Integer.class,
            companyId
        );
        return cnt != null ? cnt : 0;
    }

    private BigDecimal queryTotalStockItemOpeningValue(UUID companyId) {
        BigDecimal sum = businessJdbcTemplate.queryForObject(
            "SELECT COALESCE(SUM(opening_value), 0) FROM mc_stock_item WHERE company_id = ? AND active = true",
            BigDecimal.class,
            companyId
        );
        return sum != null ? sum : BigDecimal.ZERO;
    }

    private LocalDate earliestValuationStart(UUID companyId, CompanyMeta company) {
        LocalDate minVchDate = businessJdbcTemplate.queryForObject(
            """
            SELECT MIN(COALESCE(effective_date, voucher_date))
              FROM mc_journal
             WHERE company_id = ?
               AND status = 'POSTED'
               AND posting_nature = 'NORMAL'
               AND is_post_dated = false
            """,
            LocalDate.class,
            companyId
        );
        LocalDate base = company.booksBeginningFrom().isBefore(company.financialYearFrom())
            ? company.booksBeginningFrom()
            : company.financialYearFrom();
        if (minVchDate != null && minVchDate.isBefore(base)) {
            return minVchDate;
        }
        return base;
    }

    private static BigDecimal sumGroupNetDrMinusCr(
        LedgerComputationSnapshot snap,
        String targetGroupName,
        boolean excludeStockInHand
    ) {
        BigDecimal sum = BigDecimal.ZERO;
        for (ComputedLedger cl : snap.ledgers()) {
            if (cl.groupId() == null) {
                continue;
            }
            if (excludeStockInHand && isUnderNamedBranch(cl.groupId(), "Stock-in-Hand", snap.groupsById())) {
                continue;
            }
            if (isUnderNamedBranch(cl.groupId(), targetGroupName, snap.groupsById())) {
                sum = sum.add(cl.closeDr().subtract(cl.closeCr()));
            }
        }
        return sum;
    }

    private static BigDecimal sumGroupOpeningDrMinusCr(
        LedgerComputationSnapshot snap,
        UUID rootGroupId,
        boolean excludeStockInHand
    ) {
        Set<UUID> subIds = new HashSet<>();
        collectSubtreeGroups(rootGroupId, snap.groupsById(), subIds);
        BigDecimal sum = BigDecimal.ZERO;
        for (ComputedLedger cl : snap.ledgers()) {
            if (cl.groupId() == null || !subIds.contains(cl.groupId())) {
                continue;
            }
            if (excludeStockInHand && isUnderNamedBranch(cl.groupId(), "Stock-in-Hand", snap.groupsById())) {
                continue;
            }
            sum = sum.add(cl.openDr().subtract(cl.openCr()));
        }
        return sum;
    }

    private static BigDecimal sumGroupClosingDrMinusCr(
        LedgerComputationSnapshot snap,
        UUID rootGroupId,
        boolean excludeStockInHand
    ) {
        Set<UUID> subIds = new HashSet<>();
        collectSubtreeGroups(rootGroupId, snap.groupsById(), subIds);
        BigDecimal sum = BigDecimal.ZERO;
        for (ComputedLedger cl : snap.ledgers()) {
            if (cl.groupId() == null || !subIds.contains(cl.groupId())) {
                continue;
            }
            if (excludeStockInHand && isUnderNamedBranch(cl.groupId(), "Stock-in-Hand", snap.groupsById())) {
                continue;
            }
            sum = sum.add(cl.closeDr().subtract(cl.closeCr()));
        }
        return sum;
    }

    private static void collectSubtreeGroups(UUID rootGroupId, Map<UUID, GroupRow> groupsById, Set<UUID> out) {
        if (rootGroupId == null || !out.add(rootGroupId)) {
            return;
        }
        for (GroupRow g : groupsById.values()) {
            if (rootGroupId.equals(g.parentGroupId())) {
                collectSubtreeGroups(g.id(), groupsById, out);
            }
        }
    }

    private static GroupRow findGroupByName(Map<UUID, GroupRow> groupsById, String name) {
        for (GroupRow g : groupsById.values()) {
            if (name.equalsIgnoreCase(g.name())) {
                return g;
            }
        }
        return null;
    }

    private static UUID groupIdByName(Map<UUID, GroupRow> groupsById, String name) {
        GroupRow g = findGroupByName(groupsById, name);
        return g != null ? g.id() : null;
    }

    private static GroupRow resolveTopGroup(UUID groupId, Map<UUID, GroupRow> groupsById) {
        if (groupId == null) {
            return null;
        }
        GroupRow cur = groupsById.get(groupId);
        int guard = 0;
        while (cur != null && cur.parentGroupId() != null && guard < 32) {
            GroupRow parent = groupsById.get(cur.parentGroupId());
            if (parent == null) {
                break;
            }
            cur = parent;
            guard++;
        }
        return cur;
    }

    private static boolean isUnderNamedBranch(
        UUID groupId,
        String targetName,
        Map<UUID, GroupRow> groupsById
    ) {
        GroupRow cur = groupId != null ? groupsById.get(groupId) : null;
        int guard = 0;
        while (cur != null && guard < 32) {
            if (targetName.equalsIgnoreCase(cur.name())) {
                return true;
            }
            cur = cur.parentGroupId() != null ? groupsById.get(cur.parentGroupId()) : null;
            guard++;
        }
        return false;
    }

    private static boolean isCashOrBankLedger(UUID groupId, Map<UUID, GroupRow> groupsById) {
        GroupRow cur = groupId != null ? groupsById.get(groupId) : null;
        int guard = 0;
        while (cur != null && guard < 32) {
            if (CASH_AND_BANK_GROUPS.contains(cur.name().toLowerCase(Locale.ROOT))) {
                return true;
            }
            cur = cur.parentGroupId() != null ? groupsById.get(cur.parentGroupId()) : null;
            guard++;
        }
        return false;
    }

    private static String classifyCashFlowCategory(UUID groupId, Map<UUID, GroupRow> groupsById) {
        GroupRow top = resolveTopGroup(groupId, groupsById);
        if (top == null) {
            return "OPERATING";
        }
        if ("Fixed Assets".equalsIgnoreCase(top.name()) || "Investments".equalsIgnoreCase(top.name())) {
            return "INVESTING";
        }
        if ("Capital Account".equalsIgnoreCase(top.name()) || "Loans (Liability)".equalsIgnoreCase(top.name())) {
            return "FINANCING";
        }
        return "OPERATING";
    }

    private static void recordCashActivity(
        Map<String, CashFlowHeadAcc> map,
        String category,
        String particulars,
        UUID groupId,
        boolean isInflow,
        BigDecimal amount
    ) {
        String key = category + "::" + particulars;
        CashFlowHeadAcc acc = map.computeIfAbsent(key, k -> new CashFlowHeadAcc(category, particulars, groupId));
        if (isInflow) {
            acc.inflow = acc.inflow.add(amount);
        } else {
            acc.outflow = acc.outflow.add(amount);
        }
    }

    private static void addScheduleBucket(
        Map<String, BigDecimal> totals,
        Map<String, List<NoteEntry>> items,
        String code,
        String id,
        String name,
        BigDecimal amount,
        String entityType,
        UUID ledgerId,
        UUID groupId
    ) {
        totals.merge(code, amount, BigDecimal::add);
        items.computeIfAbsent(code, k -> new ArrayList<>())
            .add(new NoteEntry(id, name, amount, entityType, ledgerId, groupId));
    }

    private static boolean isAssetLineCode(String code) {
        return code.startsWith("NCA_") || code.startsWith("CA_");
    }

    private static String normalizeAgeingType(String rawType) {
        if ("PAYABLES".equalsIgnoreCase(rawType)) {
            return "PAYABLES";
        }
        if ("ALL".equalsIgnoreCase(rawType)) {
            return "ALL";
        }
        return "RECEIVABLES";
    }

    public static String normalizeRoundingScale(String raw, String defaultScale) {
        if (raw == null || raw.isBlank()) {
            return defaultScale;
        }
        String up = raw.trim().toUpperCase(Locale.ROOT);
        if (Set.of("UNITS", "ACTUAL", "HUNDREDS", "THOUSANDS", "LAKHS", "CRORES").contains(up)) {
            return up;
        }
        return defaultScale;
    }

    public static BigDecimal roundingDivisor(String scale) {
        if (scale == null) {
            return BigDecimal.ONE;
        }
        return switch (scale.toUpperCase(Locale.ROOT)) {
            case "HUNDREDS" -> new BigDecimal("100");
            case "THOUSANDS" -> new BigDecimal("1000");
            case "LAKHS" -> new BigDecimal("100000");
            case "CRORES" -> new BigDecimal("10000000");
            default -> BigDecimal.ONE;
        };
    }

    public static int outputScale(String roundingScale, int currencyScale) {
        return ("UNITS".equalsIgnoreCase(roundingScale) || "ACTUAL".equalsIgnoreCase(roundingScale))
            ? currencyScale
            : 2;
    }

    public static BigDecimal scaleDiv(BigDecimal val, BigDecimal divisor, int outScale) {
        if (val == null || val.signum() == 0) {
            return BigDecimal.ZERO.setScale(outScale, RoundingMode.HALF_UP);
        }
        if (BigDecimal.ONE.compareTo(divisor) == 0) {
            return val.setScale(outScale, RoundingMode.HALF_UP);
        }
        return val.divide(divisor, outScale, RoundingMode.HALF_UP);
    }

    private static String fmtScaled(BigDecimal val, BigDecimal divisor, int outScale) {
        return fmt(scaleDiv(val == null ? BigDecimal.ZERO : val, divisor, outScale), outScale);
    }

    private static String pctOfSales(BigDecimal amount, BigDecimal salesTotal) {
        return fmt(safeDivide((amount == null ? BigDecimal.ZERO : amount).multiply(HUNDRED), salesTotal, 2), 2);
    }

    private static ReportingDtos.ScheduleIiiLineDto pnlSchedLine(
        String code,
        String label,
        String section,
        String noteNo,
        boolean subtotal,
        BigDecimal curAmt,
        BigDecimal compAmt,
        int outScale
    ) {
        return new ReportingDtos.ScheduleIiiLineDto(
            code,
            label,
            label,
            section,
            noteNo,
            subtotal ? 0 : 1,
            subtotal,
            fmt(curAmt, outScale),
            fmt(compAmt, outScale)
        );
    }

    private static BigDecimal safeDivide(BigDecimal num, BigDecimal den, int scale) {
        if (num == null || den == null || den.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP);
        }
        return num.divide(den, scale, RoundingMode.HALF_UP);
    }

    private static LocalDate defaultFyEnd(LocalDate fyStart) {
        return fyStart.plusYears(1).minusDays(1);
    }

    private static void validateDateRange(LocalDate fromDate, LocalDate toDate) {
        if (toDate.isBefore(fromDate)) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-RPT-INVALID-DATE-RANGE",
                "Invalid Report Date Range",
                "toDate (" + toDate + ") must be on or after fromDate (" + fromDate + ")."
            );
        }
    }

    private static String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) {
                return c;
            }
        }
        return "";
    }

    private static String fmt(BigDecimal val, int scale) {
        return ExactMoneyValidator.formatExactScale(val == null ? BigDecimal.ZERO : val, scale);
    }

    // =========================================================================
    // Package-Visible Pure Calculation Records (for deterministic unit testing)
    // =========================================================================

    record CompanyMeta(
        String legalName,
        LocalDate financialYearFrom,
        LocalDate booksBeginningFrom,
        int currencyScale,
        boolean inventoryIntegrated
    ) {
    }

    record GroupRow(
        UUID id,
        String name,
        String aliasCode,
        UUID parentGroupId,
        String nature,
        boolean affectsGrossProfit,
        String scheduleIiiLineCode,
        int sortOrder
    ) {
    }

    record LedgerMasterRow(
        UUID id,
        String name,
        String aliasCode,
        UUID groupId,
        BigDecimal openingBalance,
        String openingSide
    ) {
    }

    record ComputedLedger(
        UUID id,
        String name,
        String aliasCode,
        UUID groupId,
        BigDecimal initOpenDr,
        BigDecimal initOpenCr,
        BigDecimal openDr,
        BigDecimal openCr,
        BigDecimal periodDr,
        BigDecimal periodCr,
        BigDecimal closeDr,
        BigDecimal closeCr
    ) {
    }

    record LedgerComputationSnapshot(
        Map<UUID, GroupRow> groupsById,
        Map<UUID, List<GroupRow>> childGroupsByParent,
        List<ComputedLedger> ledgers,
        Map<UUID, List<ComputedLedger>> ledgersByGroup,
        BigDecimal totalPreForexGainMinusLoss,
        BigDecimal totalClosingForexGainMinusLoss
    ) {
    }

    private record TbGroupBuild(
        ReportingDtos.TrialBalanceRowDto row,
        BigDecimal openDr,
        BigDecimal openCr,
        BigDecimal perDr,
        BigDecimal perCr,
        BigDecimal closeDr,
        BigDecimal closeCr,
        boolean nonZero
    ) {
    }

    private record PnlGroupNode(
        String id,
        String lineType,
        String code,
        String name,
        BigDecimal amount,
        UUID ledgerId,
        UUID groupId,
        List<PnlGroupNode> children
    ) {
    }

    private record BsNodeResult(
        BigDecimal signedDrMinusCr,
        List<ReportingDtos.FinancialStatementLineDto> children
    ) {
    }

    record NoteEntry(
        String id,
        String name,
        BigDecimal amount,
        String entityType,
        UUID ledgerId,
        UUID groupId
    ) {
    }

    private record ScheduleLineSpec(String code, String label, String section) {
    }

    record ScheduleIiiRawBucket(
        Map<String, BigDecimal> lineTotals,
        Map<String, List<NoteEntry>> lineItems,
        Map<String, BigDecimal> pnlTotals,
        Map<String, List<NoteEntry>> pnlItems,
        List<ReportingDtos.ScheduleIiiUnmappedLedgerDto> unmappedLedgers,
        ReportingDtos.ProfitAndLossReportDto pnl
    ) {
        static ScheduleIiiRawBucket empty() {
            return new ScheduleIiiRawBucket(Map.of(), Map.of(), Map.of(), Map.of(), List.of(), null);
        }
    }

    private record ActiveJournalEntryRow(
        UUID journalId,
        LocalDate effectiveDate,
        UUID ledgerId,
        String side,
        BigDecimal amount
    ) {
    }

    private static final class CashFlowHeadAcc {
        private final String category;
        private final String particulars;
        private final UUID groupId;
        private BigDecimal inflow = BigDecimal.ZERO;
        private BigDecimal outflow = BigDecimal.ZERO;

        CashFlowHeadAcc(String category, String particulars, UUID groupId) {
            this.category = category;
            this.particulars = particulars;
            this.groupId = groupId;
        }
    }

    private static final class CashFlowMonthAcc {
        private BigDecimal inflow = BigDecimal.ZERO;
        private BigDecimal outflow = BigDecimal.ZERO;
    }

    private record DueTillTodayTotals(BigDecimal debtorsDueTillToday, BigDecimal creditorsDueTillToday) {
    }

    record RawBillAllocRow(
        UUID id,
        UUID journalId,
        UUID partyLedgerId,
        String partyName,
        String partyGstin,
        UUID groupId,
        String allocationType,
        String billName,
        LocalDate voucherDate,
        LocalDate dueDate,
        String side,
        BigDecimal amount
    ) {
    }

    private static final class BillAcc {
        private UUID originId;
        private UUID originVoucherId;
        private final UUID partyLedgerId;
        private final String partyName;
        private final String partyGstin;
        private final String billName;
        private LocalDate billDate;
        private LocalDate dueDate;
        private BigDecimal drTotal = BigDecimal.ZERO;
        private BigDecimal crTotal = BigDecimal.ZERO;

        BillAcc(
            UUID originId,
            UUID originVoucherId,
            UUID partyLedgerId,
            String partyName,
            String partyGstin,
            String billName,
            LocalDate billDate,
            LocalDate dueDate
        ) {
            this.originId = originId;
            this.originVoucherId = originVoucherId;
            this.partyLedgerId = partyLedgerId;
            this.partyName = partyName;
            this.partyGstin = partyGstin;
            this.billName = billName;
            this.billDate = billDate;
            this.dueDate = dueDate;
        }
    }

    private static final class OnAccountAcc {
        private final UUID ledgerId;
        private final String partyName;
        private final String partyGstin;
        private BigDecimal drTotal = BigDecimal.ZERO;
        private BigDecimal crTotal = BigDecimal.ZERO;

        OnAccountAcc(UUID ledgerId, String partyName, String partyGstin) {
            this.ledgerId = ledgerId;
            this.partyName = partyName;
            this.partyGstin = partyGstin;
        }
    }

    private static final class PartyAgeingAcc {
        private final UUID ledgerId;
        private final String partyName;
        private final String partyGstin;
        private int billCount;
        private BigDecimal b0 = BigDecimal.ZERO;
        private BigDecimal b31 = BigDecimal.ZERO;
        private BigDecimal b61 = BigDecimal.ZERO;
        private BigDecimal b90 = BigDecimal.ZERO;
        private BigDecimal total = BigDecimal.ZERO;
        private BigDecimal onAccount = BigDecimal.ZERO;
        private final Map<String, BigDecimal> dynamicBuckets = new LinkedHashMap<>();

        PartyAgeingAcc(
            UUID ledgerId,
            String partyName,
            String partyGstin,
            List<ReportingDtos.AgeingBucketDefinitionDto> bucketDefs
        ) {
            this.ledgerId = ledgerId;
            this.partyName = partyName;
            this.partyGstin = partyGstin;
            for (ReportingDtos.AgeingBucketDefinitionDto def : bucketDefs) {
                this.dynamicBuckets.put(def.code(), BigDecimal.ZERO);
            }
        }
    }
}
