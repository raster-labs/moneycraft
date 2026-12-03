package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Strongly-typed Wave 5 Financial Statements, MCA Schedule III, Cash Flow, Funds Flow,
 * Ratio Analysis, Configurable Ageing/Outstandings, Cost Centres, and Persistent Company
 * Print Configuration DTOs matching the Spring Boot 4.1 {@code /api/v1} contracts.
 *
 * <p>All monetary amounts, ratios, and percentages use {@link BigDecimal} exclusively
 * (zero {@code float}/{@code double} arithmetic).
 */
public final class FinancialReportDtos {

    private FinancialReportDtos() {
    }

    // =========================================================================
    // Persistent Company Print Configuration (V015 — GET/PUT /print-config)
    // =========================================================================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PrintConfigDto(
        UUID companyId,
        String paperSize,
        String orientation,
        int defaultCopies,
        String invoiceTitle,
        String purchaseOrderTitle,
        String accentColorHex,
        String watermarkText,
        String companyLogoDataUri,
        boolean showCompanyLogo,
        boolean showBankDetails,
        boolean showHsnSummary,
        boolean showAmountInWords,
        boolean showSignedQr,
        boolean showGstinPan,
        boolean showNarration,
        String bankDetailsOverride,
        String termsAndConditions,
        String declarationText,
        String authorizedSignatoryLabel,
        String footerNote,
        long versionNo,
        UUID updatedBy,
        OffsetDateTime updatedAt
    ) {
        public static PrintConfigDto defaults(UUID companyId) {
            return new PrintConfigDto(
                companyId,
                "A4",
                "PORTRAIT",
                1,
                "TAX INVOICE",
                "PURCHASE ORDER",
                "#006D68",
                "",
                null,
                true,
                true,
                true,
                true,
                true,
                true,
                true,
                "",
                "Goods once sold will not be taken back or exchanged.",
                "We declare that this invoice shows the actual price of the goods described and that all particulars are true and correct.",
                "Authorised Signatory",
                "This is a Computer Generated Document",
                1L,
                null,
                null
            );
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpdatePrintConfigRequest(
        String paperSize,
        String orientation,
        Integer defaultCopies,
        String invoiceTitle,
        String purchaseOrderTitle,
        String accentColorHex,
        String watermarkText,
        String companyLogoDataUri,
        Boolean showCompanyLogo,
        Boolean showBankDetails,
        Boolean showHsnSummary,
        Boolean showAmountInWords,
        Boolean showSignedQr,
        Boolean showGstinPan,
        Boolean showNarration,
        String bankDetailsOverride,
        String termsAndConditions,
        String declarationText,
        String authorizedSignatoryLabel,
        String footerNote,
        Long versionNo
    ) {
    }

    // =========================================================================
    // Hierarchical Balance Sheet & Profit & Loss Lines
    // =========================================================================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FinancialStatementLineDto(
        String id,
        String lineType,
        String code,
        String name,
        BigDecimal amount,
        BigDecimal comparativeAmount,
        UUID ledgerId,
        UUID groupId,
        List<FinancialStatementLineDto> children,
        BigDecimal pctOfSales
    ) {
        public FinancialStatementLineDto {
            children = children == null ? List.of() : List.copyOf(children);
        }
    }

    // =========================================================================
    // MCA Schedule III (Division I / NCE)
    // =========================================================================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ScheduleIiiLineDto(
        String lineCode,
        String label,
        String particulars,
        String section,
        String noteNo,
        int indentLevel,
        boolean isSubtotal,
        BigDecimal currentAmount,
        BigDecimal comparativeAmount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ScheduleIiiNoteItemDto(
        String id,
        String name,
        BigDecimal currentAmount,
        BigDecimal comparativeAmount,
        String entityType,
        UUID ledgerId,
        UUID groupId
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ScheduleIiiNoteDto(
        String noteNo,
        String lineCode,
        String title,
        BigDecimal totalAmount,
        BigDecimal currentTotal,
        BigDecimal comparativeTotal,
        List<ScheduleIiiNoteItemDto> items,
        List<UUID> ledgerIds
    ) {
        public ScheduleIiiNoteDto {
            items = items == null ? List.of() : List.copyOf(items);
            ledgerIds = ledgerIds == null ? List.of() : List.copyOf(ledgerIds);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ScheduleIiiUnmappedLedgerDto(
        UUID ledgerId,
        String ledgerName,
        UUID groupId,
        String groupName,
        String nature,
        String fallbackLineCode,
        BigDecimal closingAmount,
        String closingSide
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        BigDecimal totalEquityAndLiabilities,
        BigDecimal totalAssets,
        BigDecimal netProfitForPeriod,
        boolean isBalanced
    ) {
        public ScheduleIiiReportDto {
            balanceSheetLines = balanceSheetLines == null ? List.of() : List.copyOf(balanceSheetLines);
            statementOfPnlLines = statementOfPnlLines == null ? List.of() : List.copyOf(statementOfPnlLines);
            notes = notes == null ? List.of() : List.copyOf(notes);
            unmappedLedgers = unmappedLedgers == null ? List.of() : List.copyOf(unmappedLedgers);
        }
    }

    // =========================================================================
    // Cash Flow Statement
    // =========================================================================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CashFlowMonthRowDto(
        String monthLabel,
        LocalDate fromDate,
        LocalDate toDate,
        BigDecimal inflow,
        BigDecimal outflow,
        BigDecimal netFlow,
        BigDecimal closingBalance
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CashFlowActivityRowDto(
        String category,
        String particulars,
        BigDecimal inflow,
        BigDecimal outflow,
        BigDecimal netFlow,
        UUID groupId
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CashFlowReportDto(
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale,
        BigDecimal openingCashAndBank,
        BigDecimal operatingInflow,
        BigDecimal operatingOutflow,
        BigDecimal netOperatingCashFlow,
        BigDecimal investingInflow,
        BigDecimal investingOutflow,
        BigDecimal netInvestingCashFlow,
        BigDecimal investingCashFlow,
        BigDecimal financingInflow,
        BigDecimal financingOutflow,
        BigDecimal netFinancingCashFlow,
        BigDecimal financingCashFlow,
        BigDecimal netCashMovement,
        BigDecimal closingCashAndBank,
        boolean isReconciled,
        List<CashFlowActivityRowDto> operatingLines,
        List<CashFlowActivityRowDto> investingLines,
        List<CashFlowActivityRowDto> financingLines,
        List<CashFlowActivityRowDto> activities,
        List<CashFlowMonthRowDto> monthlySummary
    ) {
        public CashFlowReportDto {
            operatingLines = operatingLines == null ? List.of() : List.copyOf(operatingLines);
            investingLines = investingLines == null ? List.of() : List.copyOf(investingLines);
            financingLines = financingLines == null ? List.of() : List.copyOf(financingLines);
            activities = activities == null ? List.of() : List.copyOf(activities);
            monthlySummary = monthlySummary == null ? List.of() : List.copyOf(monthlySummary);
        }
    }

    // =========================================================================
    // Funds Flow Statement
    // =========================================================================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FundsFlowLineDto(
        String id,
        String side,
        String particulars,
        BigDecimal amount,
        UUID groupId
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FundsFlowWorkingCapitalRowDto(
        UUID groupId,
        String section,
        String particulars,
        BigDecimal openingAmount,
        BigDecimal closingAmount,
        BigDecimal changeAmount,
        BigDecimal workingCapitalImpact
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FundsFlowMonthRowDto(
        String monthLabel,
        LocalDate fromDate,
        LocalDate toDate,
        BigDecimal openingWorkingCapital,
        BigDecimal closingWorkingCapital,
        BigDecimal workingCapitalChange,
        BigDecimal sourcesTotal,
        BigDecimal applicationsTotal,
        BigDecimal netFlow
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FundsFlowReportDto(
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale,
        BigDecimal openingCurrentAssets,
        BigDecimal closingCurrentAssets,
        BigDecimal openingCurrentLiabilities,
        BigDecimal closingCurrentLiabilities,
        BigDecimal openingWorkingCapital,
        BigDecimal closingWorkingCapital,
        BigDecimal workingCapitalChange,
        BigDecimal fundsFromOperations,
        BigDecimal totalSources,
        BigDecimal totalApplications,
        BigDecimal differenceAmount,
        boolean isBalanced,
        List<FundsFlowLineDto> sourcesOfFunds,
        List<FundsFlowLineDto> applicationOfFunds,
        List<FundsFlowWorkingCapitalRowDto> workingCapitalLines,
        List<FundsFlowMonthRowDto> monthlySummary
    ) {
        public FundsFlowReportDto {
            sourcesOfFunds = sourcesOfFunds == null ? List.of() : List.copyOf(sourcesOfFunds);
            applicationOfFunds = applicationOfFunds == null ? List.of() : List.copyOf(applicationOfFunds);
            workingCapitalLines = workingCapitalLines == null ? List.of() : List.copyOf(workingCapitalLines);
            monthlySummary = monthlySummary == null ? List.of() : List.copyOf(monthlySummary);
        }
    }

    // =========================================================================
    // Ratio Analysis
    // =========================================================================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RatioAnalysisItemDto(
        String code,
        String label,
        String side,
        BigDecimal value,
        String unit,
        UUID groupId,
        String route
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RatioAnalysisReportDto(
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale,
        BigDecimal workingCapital,
        BigDecimal cashInHand,
        BigDecimal bankAccounts,
        BigDecimal bankOdAc,
        BigDecimal sundryDebtors,
        BigDecimal debtorsDueTillToday,
        BigDecimal sundryCreditors,
        BigDecimal creditorsDueTillToday,
        BigDecimal salesAccounts,
        BigDecimal purchaseAccounts,
        BigDecimal stockInHand,
        BigDecimal netProfit,
        BigDecimal workingCapitalTurnover,
        BigDecimal inventoryTurnover,
        BigDecimal currentRatio,
        BigDecimal quickRatio,
        BigDecimal debtEquityRatio,
        BigDecimal grossProfitPct,
        BigDecimal netProfitPct,
        BigDecimal operatingCostPct,
        BigDecimal receivableTurnoverDays,
        BigDecimal returnOnInvestmentPct,
        BigDecimal returnOnWorkingCapitalPct,
        List<RatioAnalysisItemDto> items
    ) {
        public RatioAnalysisReportDto {
            items = items == null ? List.of() : List.copyOf(items);
        }
    }

    // =========================================================================
    // Bills Outstandings & Configurable Ageing Analysis
    // =========================================================================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AgeingBucketDefinitionDto(
        String code,
        String label,
        long minDays,
        Long maxDaysInclusive
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AgeingOnAccountRowDto(
        UUID ledgerId,
        String partyName,
        String partyGstin,
        BigDecimal onAccountAmount,
        String side
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AgeingPartySummaryDto(
        UUID ledgerId,
        String partyName,
        String partyGstin,
        int billCount,
        BigDecimal bucket0To30,
        BigDecimal bucket31To60,
        BigDecimal bucket61To90,
        BigDecimal bucketOver90,
        BigDecimal totalPending,
        BigDecimal onAccountAmount,
        Map<String, String> dynamicBucketAmounts
    ) {
        public AgeingPartySummaryDto {
            dynamicBucketAmounts = dynamicBucketAmounts == null ? Map.of() : Map.copyOf(dynamicBucketAmounts);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        BigDecimal originalAmount,
        BigDecimal pendingAmount,
        BigDecimal bucket0To30,
        BigDecimal bucket31To60,
        BigDecimal bucket61To90,
        BigDecimal bucketOver90,
        Map<String, String> dynamicBucketAmounts
    ) {
        public AgeingBillRowDto {
            dynamicBucketAmounts = dynamicBucketAmounts == null ? Map.of() : Map.copyOf(dynamicBucketAmounts);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AgeingBucketTotalsDto(
        BigDecimal bucket0To30,
        BigDecimal bucket31To60,
        BigDecimal bucket61To90,
        BigDecimal bucketOver90,
        BigDecimal totalPending
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        BigDecimal bucket0To30,
        BigDecimal bucket31To60,
        BigDecimal bucket61To90,
        BigDecimal bucketOver90,
        BigDecimal totalPendingAmount,
        BigDecimal totalOnAccountAmount,
        BigDecimal netPendingAfterOnAccount,
        AgeingBucketTotalsDto bucketTotals,
        List<AgeingBucketDefinitionDto> bucketDefinitions,
        Map<String, String> dynamicBucketTotals,
        List<AgeingPartySummaryDto> partySummaries,
        List<AgeingBillRowDto> bills,
        List<AgeingOnAccountRowDto> onAccountRows
    ) {
        public AgeingReportDto {
            bucketDefinitions = bucketDefinitions == null ? List.of() : List.copyOf(bucketDefinitions);
            dynamicBucketTotals = dynamicBucketTotals == null ? Map.of() : Map.copyOf(dynamicBucketTotals);
            partySummaries = partySummaries == null ? List.of() : List.copyOf(partySummaries);
            bills = bills == null ? List.of() : List.copyOf(bills);
            onAccountRows = onAccountRows == null ? List.of() : List.copyOf(onAccountRows);
        }
    }

    // =========================================================================
    // Cost Centres Analytical Reports
    // =========================================================================

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        BigDecimal debitTotal,
        BigDecimal creditTotal,
        BigDecimal closingBalance,
        String closingSide,
        List<CostCentreReportRowDto> children
    ) {
        public CostCentreReportRowDto {
            children = children == null ? List.of() : List.copyOf(children);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        BigDecimal amount,
        String narration
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        BigDecimal totalDebit,
        BigDecimal totalCredit,
        BigDecimal netBalance,
        String netSide,
        List<CostCentreReportRowDto> rows,
        List<CostCentreVoucherRowDto> voucherRows
    ) {
        public CostCentreReportDto {
            rows = rows == null ? List.of() : List.copyOf(rows);
            voucherRows = voucherRows == null ? List.of() : List.copyOf(voucherRows);
        }
    }
}
