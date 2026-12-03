package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Full Balance Sheet DTO with hierarchical Liabilities/Assets sections, Closing Stock,
 * Profit &amp; Loss A/c, Unadjusted Forex Gain/Loss, and Opening Difference ({@code GAP-W5-SWG-002}).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BalanceSheetReportDto(
    LocalDate asOfDate,
    String format,
    String roundingScale,
    boolean includeOptional,
    boolean includePostDated,
    List<FinancialReportDtos.FinancialStatementLineDto> liabilityLines,
    List<FinancialReportDtos.FinancialStatementLineDto> assetLines,
    BigDecimal closingStockValue,
    BigDecimal profitAndLossBalance,
    BigDecimal unadjustedForexDebit,
    BigDecimal unadjustedForexCredit,
    BigDecimal openingBalanceDifference,
    BigDecimal totalLiabilities,
    BigDecimal totalAssets,
    BigDecimal differenceAmount,
    boolean isBalanced
) {
    public BalanceSheetReportDto {
        format = format == null || format.isBlank() ? "HORIZONTAL" : format;
        roundingScale = roundingScale == null || roundingScale.isBlank() ? "UNITS" : roundingScale;
        liabilityLines = liabilityLines == null ? List.of() : List.copyOf(liabilityLines);
        assetLines = assetLines == null ? List.of() : List.copyOf(assetLines);
    }

    public BalanceSheetReportDto(
        LocalDate asOfDate,
        String format,
        BigDecimal totalLiabilities,
        BigDecimal totalAssets,
        BigDecimal differenceAmount,
        boolean isBalanced
    ) {
        this(
            asOfDate,
            format,
            "UNITS",
            false,
            false,
            List.of(),
            List.of(),
            null,
            null,
            null,
            null,
            null,
            totalLiabilities,
            totalAssets,
            differenceAmount,
            isBalanced
        );
    }
}
