package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Full client DTO for Trading &amp; Profit &amp; Loss A/c responses
 * ({@code /api/v1/companies/{id}/reports/profit-and-loss}, {@code GAP-W5-SWG-002}).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ProfitAndLossReportDto(
    LocalDate fromDate,
    LocalDate toDate,
    String format,
    String roundingScale,
    boolean includeOptional,
    boolean includePostDated,
    BigDecimal openingStockValue,
    BigDecimal closingStockValue,
    BigDecimal salesTotal,
    BigDecimal purchaseTotal,
    BigDecimal directExpensesTotal,
    BigDecimal directIncomesTotal,
    BigDecimal indirectExpensesTotal,
    BigDecimal indirectIncomesTotal,
    BigDecimal tradingTotal,
    BigDecimal grossProfit,
    BigDecimal grossLoss,
    BigDecimal pnlTotal,
    BigDecimal netProfit,
    BigDecimal netLoss,
    BigDecimal signedNetProfit,
    List<FinancialReportDtos.FinancialStatementLineDto> tradingDebitLines,
    List<FinancialReportDtos.FinancialStatementLineDto> tradingCreditLines,
    List<FinancialReportDtos.FinancialStatementLineDto> pnlDebitLines,
    List<FinancialReportDtos.FinancialStatementLineDto> pnlCreditLines
) {
    public ProfitAndLossReportDto {
        format = format == null || format.isBlank() ? "HORIZONTAL" : format;
        roundingScale = roundingScale == null || roundingScale.isBlank() ? "UNITS" : roundingScale;
        tradingDebitLines = tradingDebitLines == null ? List.of() : List.copyOf(tradingDebitLines);
        tradingCreditLines = tradingCreditLines == null ? List.of() : List.copyOf(tradingCreditLines);
        pnlDebitLines = pnlDebitLines == null ? List.of() : List.copyOf(pnlDebitLines);
        pnlCreditLines = pnlCreditLines == null ? List.of() : List.copyOf(pnlCreditLines);
    }
}
