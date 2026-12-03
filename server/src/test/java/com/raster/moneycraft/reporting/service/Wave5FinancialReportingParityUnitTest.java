package com.raster.moneycraft.reporting.service;

import com.raster.moneycraft.accounting.service.VoucherService;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.inventory.service.ValuationService;
import com.raster.moneycraft.reporting.dto.ReportingDtos;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Pure JUnit 5 verification suite (zero Docker required) proving Wave 5 backend accounting,
 * analytical reporting, Schedule III Excel, Columnar Register, Cost Centres, Configurable Ageing,
 * and Statistics parity gaps (GAP-W5-SRV-001, 002, 004, 005, 006).
 */
class Wave5FinancialReportingParityUnitTest {

    // =========================================================================
    // GAP-W5-SRV-001: Directional Unadjusted Forex Sign & Balance Sheet Parity
    // =========================================================================

    @Test
    void voucherSettlementForexDeltaHasExactDirectionalSignForReceivablesAndPayables() {
        // Golden Vector A — Receivable Gain: $1,000 @ 84.50 booked, settled @ 85.20 (CR party receipt) => +700.00 (Gain Cr)
        BigDecimal recGain = VoucherService.computeSettlementForexDelta(
            "CR", new BigDecimal("85200.00"), new BigDecimal("84500.00")
        );
        Assertions.assertThat(recGain).isEqualByComparingTo("700.00");

        // Receivable Loss: $1,000 @ 85.20 booked, settled @ 84.50 (CR party receipt) => -700.00 (Loss Dr)
        BigDecimal recLoss = VoucherService.computeSettlementForexDelta(
            "CR", new BigDecimal("84500.00"), new BigDecimal("85200.00")
        );
        Assertions.assertThat(recLoss).isEqualByComparingTo("-700.00");

        // Payable Loss: $1,000 @ 84.50 booked, settled @ 85.20 (DR party payment) => -700.00 (Loss Dr)
        BigDecimal payLoss = VoucherService.computeSettlementForexDelta(
            "DR", new BigDecimal("85200.00"), new BigDecimal("84500.00")
        );
        Assertions.assertThat(payLoss).isEqualByComparingTo("-700.00");

        // Payable Gain: $1,000 @ 85.20 booked, settled @ 84.50 (DR party payment) => +700.00 (Gain Cr)
        BigDecimal payGain = VoucherService.computeSettlementForexDelta(
            "DR", new BigDecimal("84500.00"), new BigDecimal("85200.00")
        );
        Assertions.assertThat(payGain).isEqualByComparingTo("700.00");
    }

    @Test
    void goldenVectorAUnadjustedForexGain700CrSurfacesOnTbCreditAndBalanceSheetLiabilitiesBalanced() {
        CoaFixture coa = CoaFixture.standard();
        UUID bankId = UUID.randomUUID();
        UUID usdDebtorId = UUID.randomUUID();
        UUID salesId = UUID.randomUUID();

        List<FinancialStatementService.LedgerMasterRow> ledgers = List.of(
            ledger(bankId, "HDFC Bank", coa.bankAccounts, "0.00", "DR"),
            ledger(usdDebtorId, "GlobalTech USD", coa.sundryDebtors, "0.00", "DR"),
            ledger(salesId, "Export Sales", coa.salesAccounts, "0.00", "CR")
        );

        // Sale: DR GlobalTech 84500 / CR Export Sales 84500
        // Receipt: DR HDFC Bank 85200 / CR GlobalTech 85200 (AGST_REF forex gain = +700.00)
        Map<UUID, BigDecimal[]> movements = Map.of(
            bankId, period(new BigDecimal("85200.00"), BigDecimal.ZERO),
            usdDebtorId, period(new BigDecimal("84500.00"), new BigDecimal("85200.00")),
            salesId, period(BigDecimal.ZERO, new BigDecimal("84500.00"))
        );
        Map<UUID, BigDecimal[]> forex = Map.of(
            usdDebtorId, new BigDecimal[]{BigDecimal.ZERO, new BigDecimal("700.00")}
        );

        FinancialStatementService.LedgerComputationSnapshot snap = FinancialStatementService.buildLedgerSnapshot(
            coa.groups, coa.childrenByParent, ledgers, movements, forex
        );

        // Foreign debtor closing balance clears to 0.00 after forex reclassification
        FinancialStatementService.ComputedLedger debtorCl = snap.ledgers().stream()
            .filter(l -> l.id().equals(usdDebtorId)).findFirst().orElseThrow();
        Assertions.assertThat(debtorCl.closeDr()).isEqualByComparingTo("0.00");
        Assertions.assertThat(debtorCl.closeCr()).isEqualByComparingTo("0.00");

        LocalDate fyStart = LocalDate.of(2025, 4, 1);
        LocalDate fyEnd = LocalDate.of(2026, 3, 31);
        ReportingDtos.TrialBalanceReportDto tb = FinancialStatementService.assembleTrialBalance(
            fyStart, fyEnd, false, false, "UNITS", true, BigDecimal.ZERO, snap, BigDecimal.ONE, 2
        );
        Assertions.assertThat(tb.unadjustedForexCredit()).isEqualTo("700.00");
        Assertions.assertThat(tb.unadjustedForexDebit()).isEqualTo("0.00");
        Assertions.assertThat(tb.totalClosingDebit()).isEqualTo("85200.00");
        Assertions.assertThat(tb.totalClosingCredit()).isEqualTo("85200.00");
        Assertions.assertThat(tb.differenceAmount()).isEqualTo("0.00");
        Assertions.assertThat(tb.isBalanced()).isTrue();
        Assertions.assertThat(tb.groupRows())
            .anyMatch(r -> "Unadjusted Forex Gain/Loss".equals(r.name()) && "700.00".equals(r.closingCredit()));

        ReportingDtos.ProfitAndLossReportDto pnl = FinancialStatementService.assembleProfitAndLoss(
            fyStart, fyEnd, "HORIZONTAL", "UNITS", false, false, true,
            BigDecimal.ZERO, BigDecimal.ZERO, snap, BigDecimal.ONE, 2
        );
        ReportingDtos.BalanceSheetReportDto bs = FinancialStatementService.assembleBalanceSheet(
            fyEnd, "HORIZONTAL", "UNITS", false, false, true,
            BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal(pnl.signedNetProfit()), snap, BigDecimal.ONE, 2
        );
        Assertions.assertThat(bs.unadjustedForexCredit()).isEqualTo("700.00");
        Assertions.assertThat(bs.unadjustedForexDebit()).isEqualTo("0.00");
        Assertions.assertThat(bs.liabilityLines())
            .anyMatch(l -> "Unadjusted Forex Gain/Loss".equals(l.name()) && "700.00".equals(l.amount()));
        Assertions.assertThat(bs.totalLiabilities()).isEqualTo("85200.00");
        Assertions.assertThat(bs.totalAssets()).isEqualTo("85200.00");
        Assertions.assertThat(bs.differenceAmount()).isEqualTo("0.00");
        Assertions.assertThat(bs.isBalanced()).isTrue();
    }

    @Test
    void payableForexLoss700DrSurfacesOnTbDebitAndBalanceSheetAssetsBalanced() {
        CoaFixture coa = CoaFixture.standard();
        UUID bankId = UUID.randomUUID();
        UUID usdCreditorId = UUID.randomUUID();
        UUID purchId = UUID.randomUUID();

        List<FinancialStatementService.LedgerMasterRow> ledgers = List.of(
            ledger(bankId, "HDFC Bank", coa.bankAccounts, "100000.00", "DR"),
            ledger(UUID.randomUUID(), "Capital", coa.capitalAccount, "100000.00", "CR"),
            ledger(usdCreditorId, "EuroSupply USD", coa.sundryCreditors, "0.00", "CR"),
            ledger(purchId, "Import Purchases", coa.purchaseAccounts, "0.00", "DR")
        );
        Map<UUID, BigDecimal[]> movements = Map.of(
            purchId, period(new BigDecimal("84500.00"), BigDecimal.ZERO),
            usdCreditorId, period(new BigDecimal("85200.00"), new BigDecimal("84500.00")),
            bankId, period(BigDecimal.ZERO, new BigDecimal("85200.00"))
        );
        Map<UUID, BigDecimal[]> forex = Map.of(
            usdCreditorId, new BigDecimal[]{BigDecimal.ZERO, new BigDecimal("-700.00")}
        );

        FinancialStatementService.LedgerComputationSnapshot snap = FinancialStatementService.buildLedgerSnapshot(
            coa.groups, coa.childrenByParent, ledgers, movements, forex
        );

        LocalDate fyStart = LocalDate.of(2025, 4, 1);
        LocalDate fyEnd = LocalDate.of(2026, 3, 31);
        ReportingDtos.TrialBalanceReportDto tb = FinancialStatementService.assembleTrialBalance(
            fyStart, fyEnd, false, false, "UNITS", true, BigDecimal.ZERO, snap, BigDecimal.ONE, 2
        );
        Assertions.assertThat(tb.unadjustedForexDebit()).isEqualTo("700.00");
        Assertions.assertThat(tb.unadjustedForexCredit()).isEqualTo("0.00");
        Assertions.assertThat(tb.isBalanced()).isTrue();

        ReportingDtos.ProfitAndLossReportDto pnl = FinancialStatementService.assembleProfitAndLoss(
            fyStart, fyEnd, "HORIZONTAL", "UNITS", false, false, true,
            BigDecimal.ZERO, BigDecimal.ZERO, snap, BigDecimal.ONE, 2
        );
        ReportingDtos.BalanceSheetReportDto bs = FinancialStatementService.assembleBalanceSheet(
            fyEnd, "HORIZONTAL", "UNITS", false, false, true,
            BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal(pnl.signedNetProfit()), snap, BigDecimal.ONE, 2
        );
        Assertions.assertThat(bs.unadjustedForexDebit()).isEqualTo("700.00");
        Assertions.assertThat(bs.unadjustedForexCredit()).isEqualTo("0.00");
        Assertions.assertThat(bs.assetLines())
            .anyMatch(l -> "Unadjusted Forex Gain/Loss".equals(l.name()) && "700.00".equals(l.amount()));
        Assertions.assertThat(bs.totalLiabilities()).isEqualTo("100000.00");
        Assertions.assertThat(bs.totalAssets()).isEqualTo("100000.00");
        Assertions.assertThat(bs.isBalanced()).isTrue();
    }

    // =========================================================================
    // GAP-W5-SRV-002: Integrated Opening Stock, Non-Integrated Stock-in-Hand & Orphan P&L A/c
    // =========================================================================

    @Test
    void integratedOpeningStock500BalancesTbAndBsWithZeroOpeningDiff() {
        CoaFixture coa = CoaFixture.standard();
        List<FinancialStatementService.LedgerMasterRow> ledgers = List.of(
            ledger(UUID.randomUUID(), "Promoter Capital", coa.capitalAccount, "500.00", "CR")
        );
        FinancialStatementService.LedgerComputationSnapshot snap = FinancialStatementService.buildLedgerSnapshot(
            coa.groups, coa.childrenByParent, ledgers, Map.of(), Map.of()
        );

        LocalDate fyStart = LocalDate.of(2025, 4, 1);
        LocalDate fyEnd = LocalDate.of(2026, 3, 31);
        BigDecimal openingStock = new BigDecimal("500.00");
        BigDecimal closingStock = new BigDecimal("500.00");

        ReportingDtos.TrialBalanceReportDto tb = FinancialStatementService.assembleTrialBalance(
            fyStart, fyEnd, false, false, "UNITS", true, openingStock, snap, BigDecimal.ONE, 2
        );
        Assertions.assertThat(tb.totalClosingDebit()).isEqualTo("500.00");
        Assertions.assertThat(tb.totalClosingCredit()).isEqualTo("500.00");
        Assertions.assertThat(tb.isBalanced()).isTrue();
        Assertions.assertThat(tb.ledgerRows())
            .anyMatch(r -> "Opening Stock".equals(r.name()) && "500.00".equals(r.closingDebit()));

        ReportingDtos.BalanceSheetReportDto bs = FinancialStatementService.assembleBalanceSheet(
            fyEnd, "HORIZONTAL", "UNITS", false, false, true,
            openingStock, closingStock, BigDecimal.ZERO, snap, BigDecimal.ONE, 2
        );
        Assertions.assertThat(bs.openingBalanceDifference()).isEqualTo("0.00");
        Assertions.assertThat(bs.totalLiabilities()).isEqualTo("500.00");
        Assertions.assertThat(bs.totalAssets()).isEqualTo("500.00");
        Assertions.assertThat(bs.isBalanced()).isTrue();
        Assertions.assertThat(bs.liabilityLines()).noneMatch(l -> "OPENING_BALANCE_DIFF".equals(l.id()));
        Assertions.assertThat(bs.assetLines()).noneMatch(l -> "OPENING_BALANCE_DIFF".equals(l.id()));
    }

    @Test
    void nonIntegratedStockInHandLedgerPreservedOnBalanceSheetWithoutSuppression() {
        CoaFixture coa = CoaFixture.standard();
        List<FinancialStatementService.LedgerMasterRow> ledgers = List.of(
            ledger(UUID.randomUUID(), "Capital Account", coa.capitalAccount, "25000.00", "CR"),
            ledger(UUID.randomUUID(), "Manual Closing Stock", coa.stockInHand, "25000.00", "DR")
        );
        FinancialStatementService.LedgerComputationSnapshot snap = FinancialStatementService.buildLedgerSnapshot(
            coa.groups, coa.childrenByParent, ledgers, Map.of(), Map.of()
        );

        LocalDate fyEnd = LocalDate.of(2026, 3, 31);
        ReportingDtos.BalanceSheetReportDto bs = FinancialStatementService.assembleBalanceSheet(
            fyEnd, "HORIZONTAL", "UNITS", false, false, false,
            BigDecimal.ZERO, new BigDecimal("25000.00"), BigDecimal.ZERO, snap, BigDecimal.ONE, 2
        );
        Assertions.assertThat(bs.isBalanced()).isTrue();
        Assertions.assertThat(bs.totalLiabilities()).isEqualTo("25000.00");
        Assertions.assertThat(bs.totalAssets()).isEqualTo("25000.00");
        Assertions.assertThat(bs.closingStockValue()).isEqualTo("25000.00");
        Assertions.assertThat(bs.assetLines()).anyMatch(ca -> "Current Assets".equals(ca.name())
            && ca.children().stream().anyMatch(ch -> "Stock-in-Hand".equals(ch.name()) && "25000.00".equals(ch.amount())));
    }

    @Test
    void orphanProfitAndLossAccountGroupIdNullIncludedInDepth0TbGroupRows() {
        CoaFixture coa = CoaFixture.standard();
        List<FinancialStatementService.LedgerMasterRow> ledgers = List.of(
            ledger(UUID.randomUUID(), "Cash", coa.cashInHand, "15000.00", "DR"),
            ledger(UUID.randomUUID(), "Profit & Loss A/c", null, "15000.00", "CR")
        );
        FinancialStatementService.LedgerComputationSnapshot snap = FinancialStatementService.buildLedgerSnapshot(
            coa.groups, coa.childrenByParent, ledgers, Map.of(), Map.of()
        );

        ReportingDtos.TrialBalanceReportDto tb = FinancialStatementService.assembleTrialBalance(
            LocalDate.of(2025, 4, 1), LocalDate.of(2026, 3, 31),
            false, false, "UNITS", true, BigDecimal.ZERO, snap, BigDecimal.ONE, 2
        );
        Assertions.assertThat(tb.isBalanced()).isTrue();
        BigDecimal depth0Dr = tb.groupRows().stream()
            .map(r -> new BigDecimal(r.closingDebit())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal depth0Cr = tb.groupRows().stream()
            .map(r -> new BigDecimal(r.closingCredit())).reduce(BigDecimal.ZERO, BigDecimal::add);
        Assertions.assertThat(depth0Dr).isEqualByComparingTo(new BigDecimal(tb.totalClosingDebit()));
        Assertions.assertThat(depth0Cr).isEqualByComparingTo(new BigDecimal(tb.totalClosingCredit()));
        Assertions.assertThat(tb.groupRows())
            .anyMatch(r -> "Profit & Loss A/c".equals(r.name()) && "15000.00".equals(r.closingCredit()));
    }

    // =========================================================================
    // GAP-W5-SRV-005 & ORACLE-FIN-001: ABC & Co Exact TB/P&L/BS/Ratios + P&L GroupIds + Schedule III
    // =========================================================================

    @Test
    void abcAndCoOracleMatchesTbPnlBsRatiosPnlGroupIdsAndRoundingScale() {
        CoaFixture coa = CoaFixture.standard();
        UUID debtorsId = UUID.randomUUID();
        UUID bankId = UUID.randomUUID();
        UUID inputGstId = UUID.randomUUID();
        UUID outputGstId = UUID.randomUUID();
        UUID creditorsId = UUID.randomUUID();
        UUID salesId = UUID.randomUUID();
        UUID purchId = UUID.randomUUID();
        UUID roundOffId = UUID.randomUUID();

        List<FinancialStatementService.LedgerMasterRow> ledgers = List.of(
            ledger(debtorsId, "Customer A", coa.sundryDebtors, "0.00", "DR"),
            ledger(bankId, "State Bank", coa.bankAccounts, "0.00", "DR"),
            ledger(inputGstId, "Input CGST/SGST", coa.dutiesAndTaxes, "0.00", "DR"),
            ledger(outputGstId, "Output CGST/SGST", coa.dutiesAndTaxes, "0.00", "CR"),
            ledger(creditorsId, "Vendor A", coa.sundryCreditors, "0.00", "CR"),
            ledger(salesId, "Sales GST", coa.salesAccounts, "0.00", "CR"),
            ledger(purchId, "Purchase GST", coa.purchaseAccounts, "0.00", "DR"),
            ledger(roundOffId, "Rounded Off", coa.indirectExpenses, "0.00", "DR")
        );

        Map<UUID, BigDecimal[]> movements = new HashMap<>();
        movements.put(debtorsId, period(new BigDecimal("209895.00"), BigDecimal.ZERO));
        movements.put(bankId, period(BigDecimal.ZERO, new BigDecimal("26796.00")));
        movements.put(inputGstId, period(new BigDecimal("8940.06"), BigDecimal.ZERO));
        movements.put(outputGstId, period(BigDecimal.ZERO, new BigDecimal("9994.65")));
        movements.put(creditorsId, period(BigDecimal.ZERO, new BigDecimal("101889.00")));
        movements.put(salesId, period(BigDecimal.ZERO, new BigDecimal("199900.35")));
        movements.put(purchId, period(new BigDecimal("119744.65"), BigDecimal.ZERO));
        movements.put(roundOffId, period(new BigDecimal("0.29"), BigDecimal.ZERO));

        FinancialStatementService.LedgerComputationSnapshot snap = FinancialStatementService.buildLedgerSnapshot(
            coa.groups, coa.childrenByParent, ledgers, movements, Map.of()
        );
        LocalDate fyStart = LocalDate.of(2025, 4, 1);
        LocalDate fyEnd = LocalDate.of(2026, 3, 31);

        ReportingDtos.TrialBalanceReportDto tb = FinancialStatementService.assembleTrialBalance(
            fyStart, fyEnd, false, false, "UNITS", true, BigDecimal.ZERO, snap, BigDecimal.ONE, 2
        );
        Assertions.assertThat(tb.totalClosingDebit()).isEqualTo("338580.00");
        Assertions.assertThat(tb.totalClosingCredit()).isEqualTo("338580.00");
        Assertions.assertThat(tb.isBalanced()).isTrue();

        // Check exact roundingScale = LAKHS
        ReportingDtos.TrialBalanceReportDto tbLakhs = FinancialStatementService.assembleTrialBalance(
            fyStart, fyEnd, false, false, "LAKHS", true, BigDecimal.ZERO, snap,
            FinancialStatementService.roundingDivisor("LAKHS"), 2
        );
        Assertions.assertThat(tbLakhs.totalClosingDebit()).isEqualTo("3.39");
        Assertions.assertThat(tbLakhs.roundingScale()).isEqualTo("LAKHS");

        ReportingDtos.ProfitAndLossReportDto pnl = FinancialStatementService.assembleProfitAndLoss(
            fyStart, fyEnd, "HORIZONTAL", "UNITS", false, false, true,
            BigDecimal.ZERO, BigDecimal.ZERO, snap, BigDecimal.ONE, 2
        );
        Assertions.assertThat(pnl.grossProfit()).isEqualTo("80155.70");
        Assertions.assertThat(pnl.netProfit()).isEqualTo("80155.41");
        // Verify P&L group rows carry real non-null groupId for progressive drill-down!
        Assertions.assertThat(pnl.tradingCreditLines())
            .anyMatch(l -> "Sales Accounts".equals(l.name()) && coa.salesAccounts.equals(l.groupId())
                && "100.00".equals(l.pctOfSales()));
        Assertions.assertThat(pnl.tradingDebitLines())
            .anyMatch(l -> "Purchase Accounts".equals(l.name()) && coa.purchaseAccounts.equals(l.groupId()));
        Assertions.assertThat(pnl.pnlDebitLines())
            .anyMatch(l -> "Indirect Expenses".equals(l.name()) && coa.indirectExpenses.equals(l.groupId()));

        ReportingDtos.BalanceSheetReportDto bs = FinancialStatementService.assembleBalanceSheet(
            fyEnd, "HORIZONTAL", "UNITS", false, false, true,
            BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal(pnl.signedNetProfit()), snap, BigDecimal.ONE, 2
        );
        Assertions.assertThat(bs.totalLiabilities()).isEqualTo("183099.00");
        Assertions.assertThat(bs.totalAssets()).isEqualTo("183099.00");
        Assertions.assertThat(bs.isBalanced()).isTrue();

        // Verify ALL TallyPrime 7.2 Ratio Analysis metrics on ABC & Co!
        ReportingDtos.RatioAnalysisReportDto ratios = FinancialStatementService.assembleRatioAnalysis(
            fyStart, fyEnd, false, false, "UNITS", true, pnl, snap,
            new BigDecimal("209895.00"), new BigDecimal("101889.00"), BigDecimal.ONE, 2
        );
        Assertions.assertThat(ratios.workingCapital()).isEqualTo("80155.41");
        Assertions.assertThat(ratios.currentRatio()).isEqualTo("1.78");
        Assertions.assertThat(ratios.quickRatio()).isEqualTo("1.78");
        Assertions.assertThat(ratios.grossProfitPct()).isEqualTo("40.10");
        Assertions.assertThat(ratios.netProfitPct()).isEqualTo("40.10");
        Assertions.assertThat(ratios.workingCapitalTurnover()).isEqualTo("2.49");
        Assertions.assertThat(ratios.operatingCostPct()).isEqualTo("59.90");
        Assertions.assertThat(ratios.returnOnInvestmentPct()).isEqualTo("100.00");
        Assertions.assertThat(ratios.returnOnWorkingCapitalPct()).isEqualTo("100.00");
        Assertions.assertThat(ratios.debtorsDueTillToday()).isEqualTo("209895.00");
        Assertions.assertThat(ratios.creditorsDueTillToday()).isEqualTo("101889.00");
        Assertions.assertThat(ratios.items())
            .anyMatch(i -> "SUNDRY_DEBTORS".equals(i.code()) && coa.sundryDebtors.equals(i.groupId()));

        // DEFECT-W5-003: Verify every Ratio Analysis drill-down route is a canonical mounted /app/... path
        Set<String> allowedRatioRoutes = Set.of(
            "/app/reports/balance-sheet",
            "/app/reports/trial-balance",
            "/app/reports/profit-and-loss",
            "/app/reports/stock-summary",
            "/app/reports/bills-receivable",
            "/app/reports/bills-payable"
        );
        Assertions.assertThat(ratios.items())
            .allSatisfy(item -> Assertions.assertThat(allowedRatioRoutes).contains(item.route()));
        Assertions.assertThat(ratios.items())
            .anyMatch(i -> "STOCK_IN_HAND".equals(i.code()) && "/app/reports/stock-summary".equals(i.route()))
            .anyMatch(i -> "INVENTORY_TURNOVER".equals(i.code()) && "/app/reports/stock-summary".equals(i.route()))
            .anyMatch(i -> "DEBTORS_DUE_TILL_TODAY".equals(i.code()) && "/app/reports/bills-receivable".equals(i.route()))
            .anyMatch(i -> "RECEIVABLE_TURNOVER_DAYS".equals(i.code()) && "/app/reports/bills-receivable".equals(i.route()))
            .anyMatch(i -> "CREDITORS_DUE_TILL_TODAY".equals(i.code()) && "/app/reports/bills-payable".equals(i.route()));
    }

    // =========================================================================
    // GAP-W5-SRV-004 & 005: Funds Flow, Schedule III Unmapped Warnings & Apache POI Excel Export
    // =========================================================================

    @Test
    void fundsFlowReconcilesSourcesApplicationsAndWorkingCapitalChangeToZeroVariance() {
        CoaFixture coa = CoaFixture.standard();
        UUID capitalId = UUID.randomUUID();
        UUID bankId = UUID.randomUUID();
        UUID salesId = UUID.randomUUID();
        UUID rentId = UUID.randomUUID();

        List<FinancialStatementService.LedgerMasterRow> ledgers = List.of(
            ledger(capitalId, "Promoter Capital", coa.capitalAccount, "0.00", "CR"),
            ledger(bankId, "HDFC Bank", coa.bankAccounts, "0.00", "DR"),
            ledger(salesId, "Sales GST", coa.salesAccounts, "0.00", "CR"),
            ledger(rentId, "Office Rent", coa.indirectExpenses, "0.00", "DR")
        );
        Map<UUID, BigDecimal[]> movements = Map.of(
            capitalId, period(BigDecimal.ZERO, new BigDecimal("500000.00")),
            bankId, period(new BigDecimal("540000.00"), new BigDecimal("10000.00")),
            salesId, period(BigDecimal.ZERO, new BigDecimal("40000.00")),
            rentId, period(new BigDecimal("10000.00"), BigDecimal.ZERO)
        );
        FinancialStatementService.LedgerComputationSnapshot snap = FinancialStatementService.buildLedgerSnapshot(
            coa.groups, coa.childrenByParent, ledgers, movements, Map.of()
        );

        ReportingDtos.FundsFlowReportDto ff = FinancialStatementService.assembleFundsFlow(
            LocalDate.of(2025, 4, 1), LocalDate.of(2026, 3, 31),
            false, false, "UNITS", true, BigDecimal.ZERO, BigDecimal.ZERO,
            new BigDecimal("30000.00"), snap, BigDecimal.ONE, 2
        );
        Assertions.assertThat(ff.isBalanced()).isTrue();
        Assertions.assertThat(ff.differenceAmount()).isEqualTo("0.00");
        Assertions.assertThat(ff.closingWorkingCapital()).isEqualTo("530000.00");
        Assertions.assertThat(ff.workingCapitalChange()).isEqualTo("530000.00");
        Assertions.assertThat(ff.totalSources()).isEqualTo("530000.00");
        Assertions.assertThat(ff.totalApplications()).isEqualTo("530000.00");
        Assertions.assertThat(ff.sourcesOfFunds()).anyMatch(s -> coa.capitalAccount.equals(s.groupId()));
        Assertions.assertThat(ff.workingCapitalLines()).anyMatch(w -> coa.bankAccounts.equals(w.groupId()));
    }

    @Test
    void scheduleIiiSurfacesUnmappedWarningsCompleteDivIPnlAndValidPoiExcelWorkbook() throws Exception {
        CoaFixture coa = CoaFixture.standard();
        UUID unmappedGrpId = UUID.randomUUID();
        coa.groups.put(unmappedGrpId, new FinancialStatementService.GroupRow(
            unmappedGrpId, "Misc Unmapped Deposits", null, null, "ASSETS", false, null, 99
        ));
        UUID unmappedLedgerId = UUID.randomUUID();
        UUID capitalId = UUID.randomUUID();
        UUID salesId = UUID.randomUUID();
        UUID salaryId = UUID.randomUUID();
        UUID interestId = UUID.randomUUID();

        List<FinancialStatementService.LedgerMasterRow> ledgers = List.of(
            ledger(capitalId, "Share Capital", coa.capitalAccount, "100000.00", "CR"),
            ledger(unmappedLedgerId, "Custom Security Escrow", unmappedGrpId, "100000.00", "DR"),
            ledger(salesId, "Sales Revenue", coa.salesAccounts, "0.00", "CR"),
            ledger(salaryId, "Staff Salaries", coa.indirectExpenses, "0.00", "DR"),
            ledger(interestId, "Term Loan Interest", coa.indirectExpenses, "0.00", "DR")
        );
        Map<UUID, BigDecimal[]> movements = Map.of(
            salesId, period(BigDecimal.ZERO, new BigDecimal("50000.00")),
            salaryId, period(new BigDecimal("12000.00"), BigDecimal.ZERO),
            interestId, period(new BigDecimal("3000.00"), BigDecimal.ZERO),
            unmappedLedgerId, period(new BigDecimal("35000.00"), BigDecimal.ZERO)
        );
        FinancialStatementService.LedgerComputationSnapshot snap = FinancialStatementService.buildLedgerSnapshot(
            coa.groups, coa.childrenByParent, ledgers, movements, Map.of()
        );
        LocalDate fyStart = LocalDate.of(2025, 4, 1);
        LocalDate fyEnd = LocalDate.of(2026, 3, 31);
        ReportingDtos.ProfitAndLossReportDto pnl = FinancialStatementService.assembleProfitAndLoss(
            fyStart, fyEnd, "HORIZONTAL", "UNITS", false, false, true,
            BigDecimal.ZERO, BigDecimal.ZERO, snap, BigDecimal.ONE, 2
        );
        FinancialStatementService.ScheduleIiiRawBucket bucket = FinancialStatementService.assembleScheduleIiiBucket(
            true, 2, BigDecimal.ZERO, true, pnl, snap
        );
        FinancialStatementService.CompanyMeta meta = new FinancialStatementService.CompanyMeta(
            "MoneyCraft Schedule III Co", fyStart, fyStart, 2, true
        );
        ReportingDtos.ScheduleIiiReportDto report = FinancialStatementService.buildScheduleIiiReport(
            meta, fyEnd, null, "DIVISION_I", "ACTUAL", false, false,
            bucket, FinancialStatementService.ScheduleIiiRawBucket.empty()
        );

        Assertions.assertThat(report.isBalanced()).isTrue();
        Assertions.assertThat(report.unmappedLedgers())
            .hasSize(1)
            .first()
            .satisfies(u -> {
                Assertions.assertThat(u.ledgerId()).isEqualTo(unmappedLedgerId);
                Assertions.assertThat(u.ledgerName()).isEqualTo("Custom Security Escrow");
            });
        Assertions.assertThat(report.statementOfPnlLines())
            .extracting(ReportingDtos.ScheduleIiiLineDto::lineCode)
            .contains("REV_FROM_OPERATIONS", "TOTAL_REVENUE", "EMPLOYEE_BENEFITS_EXPENSE",
                "FINANCE_COSTS", "DEPRECIATION_AMORTISATION", "TOTAL_EXPENSES", "PROFIT_BEFORE_TAX",
                "TAX_EXPENSE", "PROFIT_FOR_THE_PERIOD");
        Assertions.assertThat(report.notes())
            .anyMatch(n -> n.ledgerIds().contains(capitalId)
                && n.items().stream().anyMatch(i -> "LEDGER".equals(i.entityType()) && capitalId.equals(i.ledgerId())));

        // Verify authentic Apache POI .xlsx export has all 4 sheets and exact values
        byte[] xlsx = ScheduleIiiExcelExporter.exportWorkbook("MoneyCraft Schedule III Co", report);
        Assertions.assertThat(xlsx).isNotEmpty();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            Assertions.assertThat(wb.getNumberOfSheets()).isEqualTo(4);
            Sheet bsSheet = wb.getSheet("Balance Sheet");
            Sheet pnlSheet = wb.getSheet("Statement of P&L");
            Sheet notesSheet = wb.getSheet("Notes to Accounts");
            Sheet unmappedSheet = wb.getSheet("Unmapped Ledgers");
            Assertions.assertThat(bsSheet).isNotNull();
            Assertions.assertThat(pnlSheet).isNotNull();
            Assertions.assertThat(notesSheet).isNotNull();
            Assertions.assertThat(unmappedSheet).isNotNull();
            Assertions.assertThat(unmappedSheet.getRow(3).getCell(1).getStringCellValue())
                .isEqualTo("Custom Security Escrow");
        }
    }

    // =========================================================================
    // GAP-W5-SRV-004 & 006: Cost Centres, F8 Columnar Register, Cash/Bank De-Dup, Ageing & Statistics
    // =========================================================================

    @Test
    void costCentresReportAggregatesAllFourAnalyticalViewsAccurately() {
        UUID catDept = UUID.randomUUID();
        UUID ccSales = UUID.randomUUID();
        UUID ccSupport = UUID.randomUUID();
        UUID grpExp = UUID.randomUUID();
        UUID ldgTravel = UUID.randomUUID();
        UUID vch1 = UUID.randomUUID();
        UUID vch2 = UUID.randomUUID();

        List<TallyLevel3ReportingService.RawCostAllocRow> rows = List.of(
            new TallyLevel3ReportingService.RawCostAllocRow(
                vch1, LocalDate.of(2025, 5, 10), "Payment", "PAY-1", "Sales travel",
                ldgTravel, "Travel Expenses", grpExp, "Indirect Expenses",
                catDept, "Departments", ccSales, "Sales Team", null, "DR", new BigDecimal("12000.00")
            ),
            new TallyLevel3ReportingService.RawCostAllocRow(
                vch2, LocalDate.of(2025, 5, 12), "Payment", "PAY-2", "Support travel",
                ldgTravel, "Travel Expenses", grpExp, "Indirect Expenses",
                catDept, "Departments", ccSupport, "Support Team", null, "DR", new BigDecimal("8000.00")
            )
        );

        LocalDate from = LocalDate.of(2025, 4, 1);
        LocalDate to = LocalDate.of(2026, 3, 31);

        ReportingDtos.CostCentreReportDto catSummary = TallyLevel3ReportingService.assembleCostCentreReport(
            "CATEGORY_SUMMARY", null, null, null, null, Set.of(),
            from, to, false, false, "UNITS", rows, BigDecimal.ONE, 2
        );
        Assertions.assertThat(catSummary.totalDebit()).isEqualTo("20000.00");
        Assertions.assertThat(catSummary.rows()).hasSize(1);
        Assertions.assertThat(catSummary.rows().getFirst().children()).hasSize(2);

        ReportingDtos.CostCentreReportDto ccBreakup = TallyLevel3ReportingService.assembleCostCentreReport(
            "COST_CENTRE_BREAKUP", null, ccSales, null, null, Set.of(),
            from, to, false, false, "UNITS", rows, BigDecimal.ONE, 2
        );
        Assertions.assertThat(ccBreakup.totalDebit()).isEqualTo("12000.00");
        Assertions.assertThat(ccBreakup.rows()).hasSize(1);
        Assertions.assertThat(ccBreakup.rows().getFirst().children().getFirst().name()).isEqualTo("Travel Expenses");

        ReportingDtos.CostCentreReportDto ledgerBreakup = TallyLevel3ReportingService.assembleCostCentreReport(
            "LEDGER_BREAKUP", null, null, ldgTravel, null, Set.of(),
            from, to, false, false, "UNITS", rows, BigDecimal.ONE, 2
        );
        Assertions.assertThat(ledgerBreakup.totalDebit()).isEqualTo("20000.00");

        ReportingDtos.CostCentreReportDto groupBreakup = TallyLevel3ReportingService.assembleCostCentreReport(
            "GROUP_BREAKUP", null, null, null, grpExp, Set.of(grpExp),
            from, to, false, false, "UNITS", rows, BigDecimal.ONE, 2
        );
        Assertions.assertThat(groupBreakup.totalDebit()).isEqualTo("20000.00");
    }

    @Test
    void columnarSalesRegisterComputesDynamicLedgerColumnsAndExactColumnTotals() {
        UUID vchId = UUID.randomUUID();
        UUID partyId = UUID.randomUUID();
        TallyLevel3ReportingService.RegisterVoucherHeader header = new TallyLevel3ReportingService.RegisterVoucherHeader(
            vchId, LocalDate.of(2025, 5, 2), "Sales", "SALES", "SAL-001", "Salem Care Hospital",
            partyId, "Salem Care Hospital", "33AABCS9012H1Z1", null,
            new BigDecimal("11799.80"), new BigDecimal("11799.80"), "POSTED", "GST invoice"
        );
        List<TallyLevel3ReportingService.ColumnarEntryLine> lines = List.of(
            new TallyLevel3ReportingService.ColumnarEntryLine(
                partyId, "Salem Care Hospital", "Sundry Debtors", "NONE", "DR", new BigDecimal("11799.80")
            ),
            new TallyLevel3ReportingService.ColumnarEntryLine(
                UUID.randomUUID(), "Sales @ 18%", "Sales Accounts", "NONE", "CR", new BigDecimal("10000.00")
            ),
            new TallyLevel3ReportingService.ColumnarEntryLine(
                UUID.randomUUID(), "Output CGST", "Duties & Taxes", "GST", "CR", new BigDecimal("900.00")
            ),
            new TallyLevel3ReportingService.ColumnarEntryLine(
                UUID.randomUUID(), "Output SGST", "Duties & Taxes", "GST", "CR", new BigDecimal("900.00")
            ),
            new TallyLevel3ReportingService.ColumnarEntryLine(
                UUID.randomUUID(), "Rounded Off", "Indirect Expenses", "NONE", "DR", new BigDecimal("0.20")
            )
        );

        TallyLevel3ReportingService.ColumnarProjection proj = TallyLevel3ReportingService.buildColumnarProjection(
            List.of(header), Map.of(vchId, lines), true, BigDecimal.ONE, 2
        );
        Assertions.assertThat(proj.columnHeaders())
            .containsExactly("Sales @ 18%", "Output CGST", "Output SGST", "Rounded Off");
        Map<String, String> vCols = proj.perVoucherAmounts().get(vchId);
        BigDecimal sum = vCols.values().stream().map(BigDecimal::new).reduce(BigDecimal.ZERO, BigDecimal::add);
        Assertions.assertThat(sum).isEqualByComparingTo("11799.80");
        Assertions.assertThat(proj.columnTotals().get("Rounded Off")).isEqualTo("-0.20");
    }

    @Test
    void cashBankSummaryNestsChildLedgersInsideParentGroupsWithoutDoubleCounting() {
        UUID cashGrp = UUID.randomUUID();
        UUID bankGrp = UUID.randomUUID();
        UUID cashLdg = UUID.randomUUID();
        UUID hdfcLdg = UUID.randomUUID();

        Map<UUID, TallyLevel3ReportingService.GroupNode> groups = Map.of(
            cashGrp, new TallyLevel3ReportingService.GroupNode(cashGrp, "Cash-in-Hand", null, "ASSETS"),
            bankGrp, new TallyLevel3ReportingService.GroupNode(bankGrp, "Bank Accounts", null, "ASSETS")
        );
        List<TallyLevel3ReportingService.LedgerMeta> ledgers = List.of(
            new TallyLevel3ReportingService.LedgerMeta(cashLdg, "Cash", cashGrp, new BigDecimal("10000.00"), "DR"),
            new TallyLevel3ReportingService.LedgerMeta(hdfcLdg, "HDFC Bank", bankGrp, new BigDecimal("50000.00"), "DR")
        );
        List<ReportingDtos.AccountBookSummaryRowDto> rows = TallyLevel3ReportingService.buildGroupAndLedgerSummaryRows(
            "CASH_BANK_SUMMARY", null, groups, Map.of(), ledgers,
            Set.of(cashGrp, bankGrp), Set.of(cashLdg, hdfcLdg), Map.of(), BigDecimal.ONE, 2
        );
        // Only 2 top-level groups (Cash-in-Hand & Bank Accounts), child ledgers nested inside children[]!
        Assertions.assertThat(rows).hasSize(2);
        BigDecimal topLevelTotal = rows.stream()
            .map(r -> new BigDecimal(r.closingDebit())).reduce(BigDecimal.ZERO, BigDecimal::add);
        Assertions.assertThat(topLevelTotal).isEqualByComparingTo("60000.00");
        Assertions.assertThat(rows).allSatisfy(g -> {
            Assertions.assertThat(g.rowType()).isEqualTo("GROUP");
            Assertions.assertThat(g.children()).hasSize(1);
        });
    }

    @Test
    void configurableAgeingSupportsBillDateVsDueDateCustomBucketsLedgerFilterAndOnAccount() {
        List<ReportingDtos.AgeingBucketDefinitionDto> customDefs = FinancialStatementService.parseAgeingBuckets("0,15,45,90");
        Assertions.assertThat(customDefs).extracting(ReportingDtos.AgeingBucketDefinitionDto::label)
            .containsExactly("0-15", "16-45", "46-90", "90+");

        CoaFixture coa = CoaFixture.standard();
        UUID party1 = UUID.randomUUID();
        UUID party2 = UUID.randomUUID();
        LocalDate asOf = LocalDate.of(2025, 6, 30);

        // Bill dated 2025-05-01 (60 days old by BILL_DATE), due 2025-06-20 (10 days overdue by DUE_DATE)
        List<FinancialStatementService.RawBillAllocRow> raw = List.of(
            new FinancialStatementService.RawBillAllocRow(
                UUID.randomUUID(), UUID.randomUUID(), party1, "Customer One", "33AAA", coa.sundryDebtors,
                "NEW_REF", "INV-1", LocalDate.of(2025, 5, 1), LocalDate.of(2025, 6, 20), "DR", new BigDecimal("10000.00")
            ),
            new FinancialStatementService.RawBillAllocRow(
                UUID.randomUUID(), UUID.randomUUID(), party1, "Customer One", "33AAA", coa.sundryDebtors,
                "ON_ACCOUNT", "ON-ACC", LocalDate.of(2025, 6, 25), null, "CR", new BigDecimal("2500.00")
            ),
            new FinancialStatementService.RawBillAllocRow(
                UUID.randomUUID(), UUID.randomUUID(), party2, "Customer Two", "33BBB", coa.sundryDebtors,
                "NEW_REF", "INV-2", LocalDate.of(2025, 5, 1), LocalDate.of(2025, 5, 15), "DR", new BigDecimal("5000.00")
            )
        );

        // 1. DUE_DATE ageing scoped strictly to party1 with custom buckets 0,15,45,90
        ReportingDtos.AgeingReportDto byDue = FinancialStatementService.assembleAgeingReport(
            "RECEIVABLES", asOf, "DUE_DATE", "0,15,45,90", party1, null,
            false, false, "UNITS", Set.of(), coa.groups, raw, BigDecimal.ONE, 2
        );
        Assertions.assertThat(byDue.bills()).hasSize(1);
        Assertions.assertThat(byDue.bills().getFirst().bucket()).isEqualTo("0_15");
        Assertions.assertThat(byDue.totalPendingAmount()).isEqualTo("10000.00");
        Assertions.assertThat(byDue.totalOnAccountAmount()).isEqualTo("2500.00");
        Assertions.assertThat(byDue.netPendingAfterOnAccount()).isEqualTo("7500.00");
        Assertions.assertThat(byDue.onAccountRows()).hasSize(1);

        // 2. BILL_DATE ageing puts same 60-day-old bill into 46_90 bucket!
        ReportingDtos.AgeingReportDto byBill = FinancialStatementService.assembleAgeingReport(
            "RECEIVABLES", asOf, "BILL_DATE", "0,15,45,90", party1, null,
            false, false, "UNITS", Set.of(), coa.groups, raw, BigDecimal.ONE, 2
        );
        Assertions.assertThat(byBill.bills().getFirst().bucket()).isEqualTo("46_90");
        Assertions.assertThat(byBill.dynamicBucketTotals().get("46_90")).isEqualTo("10000.00");
    }

    @Test
    void statisticsReportIncludesPostDatedVoucherCounts() {
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        FinancialStatementService finSvc = Mockito.mock(FinancialStatementService.class);
        ValuationService valSvc = Mockito.mock(ValuationService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        PlatformTransactionManager txMgr = new NoOpTransactionManager();

        TallyLevel3ReportingService svc = new TallyLevel3ReportingService(rbac, finSvc, valSvc, jdbc, txMgr);
        UUID companyId = UUID.randomUUID();
        MoneyCraftPrincipal principal = Mockito.mock(MoneyCraftPrincipal.class);

        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_company"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            java.sql.ResultSet rs = Mockito.mock(java.sql.ResultSet.class);
            Mockito.when(rs.getString("base_currency_code")).thenReturn("INR");
            Mockito.when(rs.getInt("currency_scale")).thenReturn(2);
            Mockito.when(rs.getObject("books_beginning_from", LocalDate.class)).thenReturn(LocalDate.of(2025, 4, 1));
            Mockito.when(rs.getObject("financial_year_from", LocalDate.class)).thenReturn(LocalDate.of(2025, 4, 1));
            return List.of(mapper.mapRow(rs, 0));
        });

        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("post_dated_cnt"),
            ArgumentMatchers.<RowMapper<ReportingDtos.StatisticsVoucherTypeRowDto>>any(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any(),
            ArgumentMatchers.eq(companyId)
        )).thenAnswer(inv -> {
            RowMapper<ReportingDtos.StatisticsVoucherTypeRowDto> mapper = inv.getArgument(1);
            java.sql.ResultSet rs = Mockito.mock(java.sql.ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(UUID.randomUUID());
            Mockito.when(rs.getString("name")).thenReturn("Payment");
            Mockito.when(rs.getString("abbreviation")).thenReturn("Pymt");
            Mockito.when(rs.getString("base_category")).thenReturn("PAYMENT");
            Mockito.when(rs.getString("shortcut_key")).thenReturn("F5");
            Mockito.when(rs.getLong("posted_cnt")).thenReturn(4L);
            Mockito.when(rs.getLong("optional_cnt")).thenReturn(1L);
            Mockito.when(rs.getLong("cancelled_cnt")).thenReturn(1L);
            Mockito.when(rs.getLong("draft_cnt")).thenReturn(0L);
            Mockito.when(rs.getLong("post_dated_cnt")).thenReturn(2L);
            return List.of(mapper.mapRow(rs, 0));
        });

        Mockito.when(jdbc.queryForObject(ArgumentMatchers.anyString(), ArgumentMatchers.eq(Long.class), ArgumentMatchers.any()))
            .thenReturn(1L);
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.anyString(), ArgumentMatchers.eq(Long.class), ArgumentMatchers.any(), ArgumentMatchers.any()
        )).thenReturn(0L);

        ReportingDtos.StatisticsReportDto stats = svc.getStatistics(
            principal, companyId, LocalDate.of(2025, 4, 1), LocalDate.of(2026, 3, 31)
        );
        Assertions.assertThat(stats.totalPostedVouchers()).isEqualTo(4L);
        Assertions.assertThat(stats.totalPostDatedVouchers()).isEqualTo(2L);
        Assertions.assertThat(stats.totalVouchers()).isEqualTo(8L);
        Assertions.assertThat(stats.voucherTypeCounts().getFirst().postDatedCount()).isEqualTo(2L);

        // DEFECT-W5-003: Verify every Statistics master drill-down route is a canonical mounted /app/... path
        Set<String> allowedMasterRoutes = Set.of(
            "/app/masters/groups",
            "/app/masters/ledgers",
            "/app/inventory/stock-groups",
            "/app/inventory/stock-groups?tab=categories",
            "/app/inventory/stock-items",
            "/app/inventory/uoms",
            "/app/inventory/godowns",
            "/app/masters/cost-centres?tab=categories",
            "/app/masters/cost-centres",
            "/app/masters/currencies",
            "/app/masters/voucher-types"
        );
        Assertions.assertThat(stats.masterCounts())
            .hasSize(11)
            .allSatisfy(row -> Assertions.assertThat(allowedMasterRoutes).contains(row.route()));
        Assertions.assertThat(stats.masterCounts())
            .anyMatch(m -> "STOCK_CATEGORIES".equals(m.code())
                && "/app/inventory/stock-groups?tab=categories".equals(m.route()))
            .anyMatch(m -> "COST_CATEGORIES".equals(m.code())
                && "/app/masters/cost-centres?tab=categories".equals(m.route()));
    }

    // =========================================================================
    // Test Fixtures
    // =========================================================================

    private static FinancialStatementService.LedgerMasterRow ledger(
        UUID id, String name, UUID groupId, String openBal, String side
    ) {
        return new FinancialStatementService.LedgerMasterRow(
            id, name, null, groupId, new BigDecimal(openBal), side
        );
    }

    private static BigDecimal[] period(BigDecimal perDr, BigDecimal perCr) {
        return new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, perDr, perCr};
    }

    private static final class CoaFixture {
        final Map<UUID, FinancialStatementService.GroupRow> groups = new LinkedHashMap<>();
        final Map<UUID, List<FinancialStatementService.GroupRow>> childrenByParent = new LinkedHashMap<>();

        final UUID capitalAccount = addGroup("Capital Account", null, "LIABILITIES", false, "SCH3_SHARE_CAPITAL", 1);
        final UUID loansLiability = addGroup("Loans (Liability)", null, "LIABILITIES", false, "SCH3_BORROWINGS", 2);
        final UUID currentLiabilities = addGroup("Current Liabilities", null, "LIABILITIES", false, "SCH3_CURRENT_LIABILITIES", 3);
        final UUID sundryCreditors = addGroup("Sundry Creditors", currentLiabilities, "LIABILITIES", false, "SCH3_TRADE_PAYABLES", 4);
        final UUID dutiesAndTaxes = addGroup("Duties & Taxes", currentLiabilities, "LIABILITIES", false, "SCH3_STATUTORY_DUES", 5);
        final UUID currentAssets = addGroup("Current Assets", null, "ASSETS", false, "SCH3_CURRENT_ASSETS", 6);
        final UUID stockInHand = addGroup("Stock-in-Hand", currentAssets, "ASSETS", false, "SCH3_INVENTORIES", 7);
        final UUID sundryDebtors = addGroup("Sundry Debtors", currentAssets, "ASSETS", false, "SCH3_TRADE_RECEIVABLES", 8);
        final UUID cashInHand = addGroup("Cash-in-Hand", currentAssets, "ASSETS", false, "SCH3_CASH_AND_CASH_EQUIVALENTS", 9);
        final UUID bankAccounts = addGroup("Bank Accounts", currentAssets, "ASSETS", false, "SCH3_BANK_BALANCES", 10);
        final UUID salesAccounts = addGroup("Sales Accounts", null, "INCOME", true, null, 11);
        final UUID purchaseAccounts = addGroup("Purchase Accounts", null, "EXPENSES", true, null, 12);
        final UUID directExpenses = addGroup("Direct Expenses", null, "EXPENSES", true, null, 13);
        final UUID indirectExpenses = addGroup("Indirect Expenses", null, "EXPENSES", false, null, 14);
        final UUID indirectIncomes = addGroup("Indirect Incomes", null, "INCOME", false, null, 15);

        static CoaFixture standard() {
            return new CoaFixture();
        }

        private UUID addGroup(
            String name, UUID parentId, String nature, boolean affectsGp, String sch3Code, int sort
        ) {
            UUID id = UUID.randomUUID();
            FinancialStatementService.GroupRow row = new FinancialStatementService.GroupRow(
                id, name, null, parentId, nature, affectsGp, sch3Code, sort
            );
            groups.put(id, row);
            if (parentId != null) {
                childrenByParent.computeIfAbsent(parentId, k -> new ArrayList<>()).add(row);
            }
            return id;
        }
    }

    private static final class NoOpTransactionManager implements PlatformTransactionManager {
        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            // No-op for pure unit test
        }

        @Override
        public void rollback(TransactionStatus status) {
            // No-op for pure unit test
        }
    }
}
