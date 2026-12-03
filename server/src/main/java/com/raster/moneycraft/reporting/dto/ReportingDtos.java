package com.raster.moneycraft.reporting.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Financial Statements, MCA Schedule III, Cash Flow, Funds Flow, Ratio Analysis,
 * Cost Centres, Bills Receivable/Payable Ageing, Account Books, Statistics, Exceptions,
 * Stock Query, and Global SmartFind wire contracts.
 * Every monetary balance, ratio, and percentage is serialized as an exact decimal String.
 */
public final class ReportingDtos {

    private ReportingDtos() {
    }

    public record TrialBalanceRowDto(
        UUID id,
        UUID groupId,
        String groupName,
        UUID ledgerId,
        String ledgerName,
        UUID parentGroupId,
        String code,
        String name,
        String nature,
        String rowType,
        int depthLevel,
        String openingDebit,
        String openingCredit,
        String periodDebit,
        String periodCredit,
        String closingDebit,
        String closingCredit,
        List<TrialBalanceRowDto> children
    ) {
    }

    public record TrialBalanceReportDto(
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale,
        List<TrialBalanceRowDto> groupRows,
        List<TrialBalanceRowDto> ledgerRows,
        String unadjustedForexDebit,
        String unadjustedForexCredit,
        String totalOpeningDebit,
        String totalOpeningCredit,
        String totalPeriodDebit,
        String totalPeriodCredit,
        String totalClosingDebit,
        String totalClosingCredit,
        String differenceAmount,
        boolean isBalanced
    ) {
        public TrialBalanceReportDto(
            LocalDate fromDate,
            LocalDate toDate,
            boolean includeOptional,
            List<TrialBalanceRowDto> groupRows,
            List<TrialBalanceRowDto> ledgerRows,
            String unadjustedForexDebit,
            String unadjustedForexCredit,
            String totalOpeningDebit,
            String totalOpeningCredit,
            String totalPeriodDebit,
            String totalPeriodCredit,
            String totalClosingDebit,
            String totalClosingCredit,
            String differenceAmount,
            boolean isBalanced
        ) {
            this(
                fromDate,
                toDate,
                includeOptional,
                false,
                "UNITS",
                groupRows,
                ledgerRows,
                unadjustedForexDebit,
                unadjustedForexCredit,
                totalOpeningDebit,
                totalOpeningCredit,
                totalPeriodDebit,
                totalPeriodCredit,
                totalClosingDebit,
                totalClosingCredit,
                differenceAmount,
                isBalanced
            );
        }
    }

    public record FinancialStatementLineDto(
        String id,
        String lineType,
        String code,
        String name,
        String amount,
        String comparativeAmount,
        UUID ledgerId,
        UUID groupId,
        List<FinancialStatementLineDto> children,
        String pctOfSales
    ) {
        public FinancialStatementLineDto(
            String id,
            String lineType,
            String code,
            String name,
            String amount,
            String comparativeAmount,
            UUID ledgerId,
            UUID groupId,
            List<FinancialStatementLineDto> children
        ) {
            this(id, lineType, code, name, amount, comparativeAmount, ledgerId, groupId, children, null);
        }
    }

    public record ProfitAndLossReportDto(
        LocalDate fromDate,
        LocalDate toDate,
        String format,
        String roundingScale,
        boolean includeOptional,
        boolean includePostDated,
        String openingStockValue,
        String closingStockValue,
        String salesTotal,
        String purchaseTotal,
        String directExpensesTotal,
        String directIncomesTotal,
        String indirectExpensesTotal,
        String indirectIncomesTotal,
        List<FinancialStatementLineDto> tradingDebitLines,
        List<FinancialStatementLineDto> tradingCreditLines,
        String tradingTotal,
        String grossProfit,
        String grossLoss,
        List<FinancialStatementLineDto> pnlDebitLines,
        List<FinancialStatementLineDto> pnlCreditLines,
        String pnlTotal,
        String netProfit,
        String netLoss,
        String signedNetProfit
    ) {
        public ProfitAndLossReportDto(
            LocalDate fromDate,
            LocalDate toDate,
            String openingStockValue,
            String closingStockValue,
            String salesTotal,
            String purchaseTotal,
            String directExpensesTotal,
            String directIncomesTotal,
            String indirectExpensesTotal,
            String indirectIncomesTotal,
            List<FinancialStatementLineDto> tradingDebitLines,
            List<FinancialStatementLineDto> tradingCreditLines,
            String tradingTotal,
            String grossProfit,
            String grossLoss,
            List<FinancialStatementLineDto> pnlDebitLines,
            List<FinancialStatementLineDto> pnlCreditLines,
            String pnlTotal,
            String netProfit,
            String netLoss,
            String signedNetProfit
        ) {
            this(
                fromDate,
                toDate,
                "HORIZONTAL",
                "UNITS",
                false,
                false,
                openingStockValue,
                closingStockValue,
                salesTotal,
                purchaseTotal,
                directExpensesTotal,
                directIncomesTotal,
                indirectExpensesTotal,
                indirectIncomesTotal,
                tradingDebitLines,
                tradingCreditLines,
                tradingTotal,
                grossProfit,
                grossLoss,
                pnlDebitLines,
                pnlCreditLines,
                pnlTotal,
                netProfit,
                netLoss,
                signedNetProfit
            );
        }
    }

    public record BalanceSheetReportDto(
        LocalDate asOfDate,
        String format,
        String roundingScale,
        boolean includeOptional,
        boolean includePostDated,
        List<FinancialStatementLineDto> liabilityLines,
        List<FinancialStatementLineDto> assetLines,
        String closingStockValue,
        String profitAndLossBalance,
        String unadjustedForexDebit,
        String unadjustedForexCredit,
        String openingBalanceDifference,
        String totalLiabilities,
        String totalAssets,
        String differenceAmount,
        boolean isBalanced
    ) {
        public BalanceSheetReportDto(
            LocalDate asOfDate,
            String format,
            List<FinancialStatementLineDto> liabilityLines,
            List<FinancialStatementLineDto> assetLines,
            String closingStockValue,
            String profitAndLossBalance,
            String openingBalanceDifference,
            String totalLiabilities,
            String totalAssets,
            String differenceAmount,
            boolean isBalanced
        ) {
            this(
                asOfDate,
                format,
                "UNITS",
                false,
                false,
                liabilityLines,
                assetLines,
                closingStockValue,
                profitAndLossBalance,
                "0.00",
                "0.00",
                openingBalanceDifference,
                totalLiabilities,
                totalAssets,
                differenceAmount,
                isBalanced
            );
        }
    }

    public record ScheduleIiiLineDto(
        String lineCode,
        String label,
        String particulars,
        String section,
        String noteNo,
        int indentLevel,
        boolean isSubtotal,
        String currentAmount,
        String comparativeAmount
    ) {
    }

    public record ScheduleIiiNoteItemDto(
        String id,
        String name,
        String currentAmount,
        String comparativeAmount,
        String entityType,
        UUID ledgerId,
        UUID groupId
    ) {
        public ScheduleIiiNoteItemDto(
            String id,
            String name,
            String currentAmount,
            String comparativeAmount
        ) {
            this(id, name, currentAmount, comparativeAmount, "LEDGER", null, null);
        }
    }

    public record ScheduleIiiNoteDto(
        String noteNo,
        String lineCode,
        String title,
        String totalAmount,
        String currentTotal,
        String comparativeTotal,
        List<ScheduleIiiNoteItemDto> items,
        List<UUID> ledgerIds
    ) {
        public ScheduleIiiNoteDto(
            String noteNo,
            String lineCode,
            String title,
            String totalAmount,
            String currentTotal,
            String comparativeTotal,
            List<ScheduleIiiNoteItemDto> items
        ) {
            this(noteNo, lineCode, title, totalAmount, currentTotal, comparativeTotal, items, List.of());
        }
    }

    public record ScheduleIiiUnmappedLedgerDto(
        UUID ledgerId,
        String ledgerName,
        UUID groupId,
        String groupName,
        String nature,
        String fallbackLineCode,
        String closingAmount,
        String closingSide
    ) {
    }

    public record ScheduleIiiReportDto(
        LocalDate asOfDate,
        LocalDate comparativeAsOfDate,
        String entityFormat,
        String roundingScale,
        boolean includeOptional,
        boolean includePostDated,
        List<ScheduleIiiLineDto> balanceSheetLines,
        List<ScheduleIiiLineDto> statementOfPnlLines,
        List<ScheduleIiiNoteDto> notes,
        List<ScheduleIiiUnmappedLedgerDto> unmappedLedgers,
        String totalEquityAndLiabilities,
        String totalAssets,
        String netProfitForPeriod,
        boolean isBalanced
    ) {
        public ScheduleIiiReportDto(
            LocalDate asOfDate,
            LocalDate comparativeAsOfDate,
            String entityFormat,
            String roundingScale,
            List<ScheduleIiiLineDto> balanceSheetLines,
            List<ScheduleIiiLineDto> statementOfPnlLines,
            List<ScheduleIiiNoteDto> notes,
            String totalEquityAndLiabilities,
            String totalAssets,
            String netProfitForPeriod,
            boolean isBalanced
        ) {
            this(
                asOfDate,
                comparativeAsOfDate,
                entityFormat,
                roundingScale,
                false,
                false,
                balanceSheetLines,
                statementOfPnlLines,
                notes,
                List.of(),
                totalEquityAndLiabilities,
                totalAssets,
                netProfitForPeriod,
                isBalanced
            );
        }
    }

    public record CashFlowMonthRowDto(
        String monthLabel,
        LocalDate fromDate,
        LocalDate toDate,
        String inflow,
        String outflow,
        String netFlow,
        String closingBalance
    ) {
    }

    public record CashFlowActivityRowDto(
        String category,
        String particulars,
        String inflow,
        String outflow,
        String netFlow,
        UUID groupId
    ) {
        public CashFlowActivityRowDto(
            String category,
            String particulars,
            String inflow,
            String outflow,
            String netFlow
        ) {
            this(category, particulars, inflow, outflow, netFlow, null);
        }
    }

    public record CashFlowReportDto(
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale,
        String openingCashAndBank,
        String operatingInflow,
        String operatingOutflow,
        String netOperatingCashFlow,
        String investingInflow,
        String investingOutflow,
        String netInvestingCashFlow,
        String investingCashFlow,
        String financingInflow,
        String financingOutflow,
        String netFinancingCashFlow,
        String financingCashFlow,
        String netCashMovement,
        String closingCashAndBank,
        boolean isReconciled,
        List<CashFlowActivityRowDto> operatingLines,
        List<CashFlowActivityRowDto> investingLines,
        List<CashFlowActivityRowDto> financingLines,
        List<CashFlowActivityRowDto> activities,
        List<CashFlowMonthRowDto> monthlySummary
    ) {
        public CashFlowReportDto(
            LocalDate fromDate,
            LocalDate toDate,
            String openingCashAndBank,
            String operatingInflow,
            String operatingOutflow,
            String netOperatingCashFlow,
            String investingInflow,
            String investingOutflow,
            String netInvestingCashFlow,
            String investingCashFlow,
            String financingInflow,
            String financingOutflow,
            String netFinancingCashFlow,
            String financingCashFlow,
            String netCashMovement,
            String closingCashAndBank,
            boolean isReconciled,
            List<CashFlowActivityRowDto> operatingLines,
            List<CashFlowActivityRowDto> investingLines,
            List<CashFlowActivityRowDto> financingLines,
            List<CashFlowActivityRowDto> activities,
            List<CashFlowMonthRowDto> monthlySummary
        ) {
            this(
                fromDate,
                toDate,
                false,
                false,
                "UNITS",
                openingCashAndBank,
                operatingInflow,
                operatingOutflow,
                netOperatingCashFlow,
                investingInflow,
                investingOutflow,
                netInvestingCashFlow,
                investingCashFlow,
                financingInflow,
                financingOutflow,
                netFinancingCashFlow,
                financingCashFlow,
                netCashMovement,
                closingCashAndBank,
                isReconciled,
                operatingLines,
                investingLines,
                financingLines,
                activities,
                monthlySummary
            );
        }
    }

    public record FundsFlowLineDto(
        String id,
        String side,
        String particulars,
        String amount,
        UUID groupId
    ) {
    }

    public record FundsFlowWorkingCapitalRowDto(
        UUID groupId,
        String section,
        String particulars,
        String openingAmount,
        String closingAmount,
        String changeAmount,
        String workingCapitalImpact
    ) {
    }

    public record FundsFlowMonthRowDto(
        String monthLabel,
        LocalDate fromDate,
        LocalDate toDate,
        String openingWorkingCapital,
        String closingWorkingCapital,
        String workingCapitalChange,
        String sourcesTotal,
        String applicationsTotal,
        String netFlow
    ) {
    }

    public record FundsFlowReportDto(
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale,
        String openingCurrentAssets,
        String closingCurrentAssets,
        String openingCurrentLiabilities,
        String closingCurrentLiabilities,
        String openingWorkingCapital,
        String closingWorkingCapital,
        String workingCapitalChange,
        String fundsFromOperations,
        String totalSources,
        String totalApplications,
        String differenceAmount,
        boolean isBalanced,
        List<FundsFlowLineDto> sourcesOfFunds,
        List<FundsFlowLineDto> applicationOfFunds,
        List<FundsFlowWorkingCapitalRowDto> workingCapitalLines,
        List<FundsFlowMonthRowDto> monthlySummary
    ) {
    }

    public record RatioAnalysisItemDto(
        String code,
        String label,
        String side,
        String value,
        String unit,
        UUID groupId,
        String route
    ) {
    }

    public record RatioAnalysisReportDto(
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale,
        String workingCapital,
        String cashInHand,
        String bankAccounts,
        String bankOdAc,
        String sundryDebtors,
        String debtorsDueTillToday,
        String sundryCreditors,
        String creditorsDueTillToday,
        String salesAccounts,
        String purchaseAccounts,
        String stockInHand,
        String netProfit,
        String workingCapitalTurnover,
        String inventoryTurnover,
        String currentRatio,
        String quickRatio,
        String debtEquityRatio,
        String grossProfitPct,
        String netProfitPct,
        String operatingCostPct,
        String receivableTurnoverDays,
        String returnOnInvestmentPct,
        String returnOnWorkingCapitalPct,
        List<RatioAnalysisItemDto> items
    ) {
        public RatioAnalysisReportDto(
            LocalDate fromDate,
            LocalDate toDate,
            String workingCapital,
            String cashInHand,
            String bankAccounts,
            String sundryDebtors,
            String sundryCreditors,
            String salesAccounts,
            String purchaseAccounts,
            String stockInHand,
            String netProfit,
            String currentRatio,
            String quickRatio,
            String debtEquityRatio,
            String grossProfitPct,
            String netProfitPct,
            String returnOnWorkingCapitalPct,
            String inventoryTurnover,
            String receivableTurnoverDays
        ) {
            this(
                fromDate,
                toDate,
                false,
                false,
                "UNITS",
                workingCapital,
                cashInHand,
                bankAccounts,
                "0.00",
                sundryDebtors,
                "0.00",
                sundryCreditors,
                "0.00",
                salesAccounts,
                purchaseAccounts,
                stockInHand,
                netProfit,
                "0.00",
                inventoryTurnover,
                currentRatio,
                quickRatio,
                debtEquityRatio,
                grossProfitPct,
                netProfitPct,
                "0.00",
                receivableTurnoverDays,
                "0.00",
                returnOnWorkingCapitalPct,
                List.of()
            );
        }
    }

    public record AgeingBucketDefinitionDto(
        String code,
        String label,
        long minDays,
        Long maxDaysInclusive
    ) {
    }

    public record AgeingOnAccountRowDto(
        UUID ledgerId,
        String partyName,
        String partyGstin,
        String onAccountAmount,
        String side
    ) {
    }

    public record AgeingPartySummaryDto(
        UUID ledgerId,
        String partyName,
        String partyGstin,
        int billCount,
        String bucket0To30,
        String bucket31To60,
        String bucket61To90,
        String bucketOver90,
        String totalPending,
        String onAccountAmount,
        Map<String, String> dynamicBucketAmounts
    ) {
        public AgeingPartySummaryDto(
            UUID ledgerId,
            String partyName,
            String partyGstin,
            int billCount,
            String bucket0To30,
            String bucket31To60,
            String bucket61To90,
            String bucketOver90,
            String totalPending
        ) {
            this(
                ledgerId,
                partyName,
                partyGstin,
                billCount,
                bucket0To30,
                bucket31To60,
                bucket61To90,
                bucketOver90,
                totalPending,
                "0.00",
                Map.of()
            );
        }
    }

    public record AgeingBillRowDto(
        UUID id,
        UUID voucherId,
        UUID ledgerId,
        String partyName,
        String partyGstin,
        String billName,
        LocalDate billDate,
        LocalDate dueDate,
        long ageDays,
        long overdueDays,
        String bucket,
        String originalAmount,
        String pendingAmount,
        String bucket0To30,
        String bucket31To60,
        String bucket61To90,
        String bucketOver90,
        Map<String, String> dynamicBucketAmounts
    ) {
        public AgeingBillRowDto(
            UUID id,
            UUID voucherId,
            UUID ledgerId,
            String partyName,
            String partyGstin,
            String billName,
            LocalDate billDate,
            LocalDate dueDate,
            long ageDays,
            long overdueDays,
            String bucket,
            String originalAmount,
            String pendingAmount,
            String bucket0To30,
            String bucket31To60,
            String bucket61To90,
            String bucketOver90
        ) {
            this(
                id,
                voucherId,
                ledgerId,
                partyName,
                partyGstin,
                billName,
                billDate,
                dueDate,
                ageDays,
                overdueDays,
                bucket,
                originalAmount,
                pendingAmount,
                bucket0To30,
                bucket31To60,
                bucket61To90,
                bucketOver90,
                Map.of()
            );
        }
    }

    public record AgeingBucketTotalsDto(
        String bucket0To30,
        String bucket31To60,
        String bucket61To90,
        String bucketOver90,
        String totalPending
    ) {
    }

    public record AgeingReportDto(
        String type,
        LocalDate asOfDate,
        String ageingBy,
        String bucketsSpec,
        UUID ledgerId,
        UUID groupId,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale,
        String bucket0To30,
        String bucket31To60,
        String bucket61To90,
        String bucketOver90,
        String totalPendingAmount,
        String totalOnAccountAmount,
        String netPendingAfterOnAccount,
        AgeingBucketTotalsDto bucketTotals,
        List<AgeingBucketDefinitionDto> bucketDefinitions,
        Map<String, String> dynamicBucketTotals,
        List<AgeingPartySummaryDto> partySummaries,
        List<AgeingBillRowDto> bills,
        List<AgeingOnAccountRowDto> onAccountRows
    ) {
        public AgeingReportDto(
            String type,
            LocalDate asOfDate,
            String bucket0To30,
            String bucket31To60,
            String bucket61To90,
            String bucketOver90,
            String totalPendingAmount,
            AgeingBucketTotalsDto bucketTotals,
            List<AgeingPartySummaryDto> partySummaries,
            List<AgeingBillRowDto> bills
        ) {
            this(
                type,
                asOfDate,
                "DUE_DATE",
                "0-30,31-60,61-90,90+",
                null,
                null,
                false,
                false,
                "UNITS",
                bucket0To30,
                bucket31To60,
                bucket61To90,
                bucketOver90,
                totalPendingAmount,
                "0.00",
                totalPendingAmount,
                bucketTotals,
                List.of(),
                Map.of(),
                partySummaries,
                bills,
                List.of()
            );
        }
    }

    public record CostCentreReportRowDto(
        UUID entityId,
        String rowType,
        String name,
        UUID categoryId,
        String categoryName,
        UUID costCentreId,
        String costCentreName,
        UUID parentEntityId,
        UUID ledgerId,
        UUID groupId,
        int depthLevel,
        long voucherCount,
        String debitTotal,
        String creditTotal,
        String closingBalance,
        String closingSide,
        List<CostCentreReportRowDto> children
    ) {
    }

    public record CostCentreVoucherRowDto(
        UUID voucherId,
        LocalDate voucherDate,
        String voucherTypeName,
        String voucherNumber,
        UUID ledgerId,
        String ledgerName,
        UUID costCategoryId,
        String costCategoryName,
        UUID costCentreId,
        String costCentreName,
        String side,
        String amount,
        String narration
    ) {
    }

    public record CostCentreReportDto(
        String view,
        String title,
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale,
        UUID categoryId,
        UUID costCentreId,
        UUID ledgerId,
        UUID groupId,
        String totalDebit,
        String totalCredit,
        String netBalance,
        String netSide,
        List<CostCentreReportRowDto> rows,
        List<CostCentreVoucherRowDto> voucherRows
    ) {
    }

    public record SmartFindHitDto(
        String id,
        UUID companyId,
        String companyName,
        String category,
        String entityType,
        String title,
        String subtitle,
        String matchedField,
        String matchedSnippet,
        String amount,
        String route
    ) {
    }

    public record SmartFindResponseDto(
        String query,
        String scope,
        long tookMs,
        int totalMatches,
        List<SmartFindHitDto> results
    ) {
    }

    // =========================================================================
    // Level 2 / Level 3 Tally Reports: Statistics, Exceptions, Account Books & Stock Query
    // =========================================================================

    public record StatisticsVoucherTypeRowDto(
        UUID voucherTypeId,
        String name,
        String abbreviation,
        String baseCategory,
        String shortcutKey,
        long postedCount,
        long optionalCount,
        long cancelledCount,
        long draftCount,
        long postDatedCount,
        long activeCount,
        long totalCount
    ) {
        public StatisticsVoucherTypeRowDto(
            UUID voucherTypeId,
            String name,
            String abbreviation,
            String baseCategory,
            String shortcutKey,
            long postedCount,
            long optionalCount,
            long cancelledCount,
            long draftCount,
            long activeCount,
            long totalCount
        ) {
            this(
                voucherTypeId,
                name,
                abbreviation,
                baseCategory,
                shortcutKey,
                postedCount,
                optionalCount,
                cancelledCount,
                draftCount,
                0L,
                activeCount,
                totalCount
            );
        }
    }

    public record StatisticsMasterCountRowDto(
        String code,
        String name,
        long count,
        String route
    ) {
    }

    public record StatisticsReportDto(
        LocalDate fromDate,
        LocalDate toDate,
        List<StatisticsVoucherTypeRowDto> voucherTypeCounts,
        List<StatisticsMasterCountRowDto> masterCounts,
        long totalPostedVouchers,
        long totalOptionalVouchers,
        long totalCancelledVouchers,
        long totalDraftVouchers,
        long totalPostDatedVouchers,
        long totalActiveVouchers,
        long totalVouchers,
        long totalMasterTypes
    ) {
        public StatisticsReportDto(
            LocalDate fromDate,
            LocalDate toDate,
            List<StatisticsVoucherTypeRowDto> voucherTypeCounts,
            List<StatisticsMasterCountRowDto> masterCounts,
            long totalPostedVouchers,
            long totalOptionalVouchers,
            long totalCancelledVouchers,
            long totalDraftVouchers,
            long totalActiveVouchers,
            long totalVouchers,
            long totalMasterTypes
        ) {
            this(
                fromDate,
                toDate,
                voucherTypeCounts,
                masterCounts,
                totalPostedVouchers,
                totalOptionalVouchers,
                totalCancelledVouchers,
                totalDraftVouchers,
                0L,
                totalActiveVouchers,
                totalVouchers,
                totalMasterTypes
            );
        }
    }

    public record ExceptionReportRowDto(
        UUID entityId,
        String entityType,
        LocalDate date,
        LocalDate dueDate,
        String referenceNumber,
        String voucherTypeName,
        String groupOrCategory,
        String particulars,
        String uomSymbol,
        String quantity,
        String rate,
        String debitAmount,
        String creditAmount,
        String balanceOrAmount,
        String normalSide,
        String actualSide,
        Long overdueDays,
        String status,
        String narration
    ) {
    }

    public record ExceptionReportDto(
        String type,
        String title,
        LocalDate fromDate,
        LocalDate toDate,
        LocalDate asOfDate,
        int rowCount,
        String totalQuantity,
        String totalDebit,
        String totalCredit,
        String totalAmount,
        List<ExceptionReportRowDto> rows
    ) {
    }

    public record AccountBookSummaryRowDto(
        UUID entityId,
        String rowType,
        String name,
        String parentGroupName,
        UUID parentGroupId,
        String openingDebit,
        String openingCredit,
        String periodDebit,
        String periodCredit,
        String closingDebit,
        String closingCredit,
        List<AccountBookSummaryRowDto> children
    ) {
        public AccountBookSummaryRowDto(
            UUID entityId,
            String rowType,
            String name,
            String parentGroupName,
            String openingDebit,
            String openingCredit,
            String periodDebit,
            String periodCredit,
            String closingDebit,
            String closingCredit
        ) {
            this(
                entityId,
                rowType,
                name,
                parentGroupName,
                null,
                openingDebit,
                openingCredit,
                periodDebit,
                periodCredit,
                closingDebit,
                closingCredit,
                List.of()
            );
        }
    }

    public record AccountBookMonthRowDto(
        String monthKey,
        String monthLabel,
        LocalDate fromDate,
        LocalDate toDate,
        long voucherCount,
        String debitTotal,
        String creditTotal,
        String netAmount,
        String closingBalance,
        String closingSide
    ) {
    }

    public record AccountBookVoucherRowDto(
        UUID voucherId,
        LocalDate voucherDate,
        String voucherTypeName,
        String voucherTypeCategory,
        String voucherNumber,
        String particulars,
        String partyLedgerName,
        String partyGstin,
        String supplierInvoiceNo,
        String debitAmount,
        String creditAmount,
        String runningBalance,
        String runningSide,
        String status,
        String narration,
        Map<String, String> columnAmounts
    ) {
        public AccountBookVoucherRowDto(
            UUID voucherId,
            LocalDate voucherDate,
            String voucherTypeName,
            String voucherTypeCategory,
            String voucherNumber,
            String particulars,
            String partyLedgerName,
            String partyGstin,
            String supplierInvoiceNo,
            String debitAmount,
            String creditAmount,
            String runningBalance,
            String runningSide,
            String status,
            String narration
        ) {
            this(
                voucherId,
                voucherDate,
                voucherTypeName,
                voucherTypeCategory,
                voucherNumber,
                particulars,
                partyLedgerName,
                partyGstin,
                supplierInvoiceNo,
                debitAmount,
                creditAmount,
                runningBalance,
                runningSide,
                status,
                narration,
                Map.of()
            );
        }
    }

    public record AccountBookReportDto(
        String bookType,
        String title,
        UUID groupId,
        String groupName,
        UUID ledgerId,
        String ledgerName,
        LocalDate fromDate,
        LocalDate toDate,
        boolean columnar,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale,
        long voucherCount,
        String openingDebit,
        String openingCredit,
        String totalDebit,
        String totalCredit,
        String closingDebit,
        String closingCredit,
        List<String> columnHeaders,
        Map<String, String> columnTotals,
        List<AccountBookSummaryRowDto> summaryRows,
        List<AccountBookMonthRowDto> monthlySummary,
        List<AccountBookVoucherRowDto> voucherRows
    ) {
        public AccountBookReportDto(
            String bookType,
            String title,
            UUID groupId,
            String groupName,
            UUID ledgerId,
            String ledgerName,
            LocalDate fromDate,
            LocalDate toDate,
            long voucherCount,
            String openingDebit,
            String openingCredit,
            String totalDebit,
            String totalCredit,
            String closingDebit,
            String closingCredit,
            List<AccountBookSummaryRowDto> summaryRows,
            List<AccountBookMonthRowDto> monthlySummary,
            List<AccountBookVoucherRowDto> voucherRows
        ) {
            this(
                bookType,
                title,
                groupId,
                groupName,
                ledgerId,
                ledgerName,
                fromDate,
                toDate,
                false,
                false,
                false,
                "UNITS",
                voucherCount,
                openingDebit,
                openingCredit,
                totalDebit,
                totalCredit,
                closingDebit,
                closingCredit,
                List.of(),
                Map.of(),
                summaryRows,
                monthlySummary,
                voucherRows
            );
        }
    }

    public record StockQueryLastPartyTxDto(
        UUID voucherId,
        LocalDate voucherDate,
        String voucherTypeName,
        String voucherNumber,
        UUID partyLedgerId,
        String partyName,
        String quantity,
        String uomSymbol,
        String rate,
        String discountPct,
        String amount
    ) {
    }

    public record StockQueryGodownBatchRowDto(
        UUID godownId,
        String godownName,
        UUID batchId,
        String batchName,
        LocalDate mfgDate,
        LocalDate expiryDate,
        boolean expired,
        String closingQty,
        String closingRate,
        String closingValue
    ) {
    }

    public record StockQueryMovementRowDto(
        UUID voucherId,
        LocalDate voucherDate,
        String voucherTypeName,
        String voucherNumber,
        String particulars,
        String movementDirection,
        String quantity,
        String rate,
        String value
    ) {
    }

    public record StockQueryPendingOrderRowDto(
        UUID orderVoucherId,
        UUID orderAllocationId,
        String orderNo,
        LocalDate orderDate,
        LocalDate dueDate,
        String orderType,
        UUID partyLedgerId,
        String partyName,
        String orderedQty,
        String pendingQty,
        String rate,
        String pendingValue,
        String status
    ) {
    }

    public record StockQueryAlternativeItemDto(
        UUID stockItemId,
        String stockItemName,
        String aliasCode,
        String partNo,
        String uomSymbol,
        String closingQty,
        String closingRate,
        String closingValue,
        String standardSellingPrice
    ) {
    }

    public record StockQueryReportDto(
        UUID stockItemId,
        String stockItemName,
        String aliasCode,
        String partNo,
        UUID stockGroupId,
        String stockGroupName,
        UUID stockCategoryId,
        String stockCategoryName,
        String uomSymbol,
        String costingMethod,
        String hsnSacCode,
        String gstRatePct,
        String standardCost,
        String standardSellingPrice,
        LocalDate fromDate,
        LocalDate toDate,
        String openingQty,
        String openingRate,
        String openingValue,
        String inwardQty,
        String inwardValue,
        String outwardQty,
        String outwardValue,
        String closingQty,
        String closingRate,
        String closingValue,
        LocalDate lastPurchaseDate,
        String lastPurchaseParty,
        String lastPurchaseQty,
        String lastPurchaseRate,
        LocalDate lastSalesDate,
        String lastSalesParty,
        String lastSalesQty,
        String lastSalesRate,
        StockQueryLastPartyTxDto lastPurchase,
        StockQueryLastPartyTxDto lastSale,
        List<StockQueryGodownBatchRowDto> godownBatchBreakup,
        List<StockQueryMovementRowDto> movements,
        String marketValuationMethod,
        String nrvUnitPrice,
        LocalDate lastSaleDate,
        String lastSaleParty,
        String lastSaleQty,
        String lastSaleRate,
        String pendingSalesOrderQty,
        String pendingPurchaseOrderQty,
        String availableToPromiseQty,
        List<StockQueryPendingOrderRowDto> pendingSalesOrders,
        List<StockQueryPendingOrderRowDto> pendingPurchaseOrders,
        List<StockQueryAlternativeItemDto> sameCategoryAlternatives,
        List<StockQueryGodownBatchRowDto> godownBreakup,
        List<StockQueryGodownBatchRowDto> batchBreakup
    ) {
        public StockQueryReportDto(
            UUID stockItemId,
            String stockItemName,
            String aliasCode,
            String partNo,
            UUID stockGroupId,
            String stockGroupName,
            UUID stockCategoryId,
            String stockCategoryName,
            String uomSymbol,
            String costingMethod,
            String hsnSacCode,
            String gstRatePct,
            String standardCost,
            String standardSellingPrice,
            LocalDate fromDate,
            LocalDate toDate,
            String openingQty,
            String openingRate,
            String openingValue,
            String inwardQty,
            String inwardValue,
            String outwardQty,
            String outwardValue,
            String closingQty,
            String closingRate,
            String closingValue,
            LocalDate lastPurchaseDate,
            String lastPurchaseParty,
            String lastPurchaseQty,
            String lastPurchaseRate,
            LocalDate lastSalesDate,
            String lastSalesParty,
            String lastSalesQty,
            String lastSalesRate,
            StockQueryLastPartyTxDto lastPurchase,
            StockQueryLastPartyTxDto lastSale,
            List<StockQueryGodownBatchRowDto> godownBatchBreakup,
            List<StockQueryMovementRowDto> movements
        ) {
            this(
                stockItemId, stockItemName, aliasCode, partNo, stockGroupId, stockGroupName,
                stockCategoryId, stockCategoryName, uomSymbol, costingMethod, hsnSacCode, gstRatePct,
                standardCost, standardSellingPrice, fromDate, toDate, openingQty, openingRate,
                openingValue, inwardQty, inwardValue, outwardQty, outwardValue, closingQty,
                closingRate, closingValue, lastPurchaseDate, lastPurchaseParty, lastPurchaseQty,
                lastPurchaseRate, lastSalesDate, lastSalesParty, lastSalesQty, lastSalesRate,
                lastPurchase, lastSale, godownBatchBreakup, movements,
                "AVG_PRICE", null, lastSalesDate, lastSalesParty, lastSalesQty, lastSalesRate,
                "0", "0", closingQty, List.of(), List.of(), List.of(),
                godownBatchBreakup, godownBatchBreakup
            );
        }
    }
}
