package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Full Trial Balance report DTO with hierarchical groups, flat ledgers, unadjusted forex,
 * rounding scale, and optional/post-dated basis flags ({@code GAP-W5-SWG-003}).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TrialBalanceReportDto(
    LocalDate fromDate,
    LocalDate toDate,
    boolean includeOptional,
    boolean includePostDated,
    String roundingScale,
    List<TrialBalanceRowDto> groupRows,
    List<TrialBalanceRowDto> ledgerRows,
    BigDecimal unadjustedForexDebit,
    BigDecimal unadjustedForexCredit,
    BigDecimal totalOpeningDebit,
    BigDecimal totalOpeningCredit,
    BigDecimal totalPeriodDebit,
    BigDecimal totalPeriodCredit,
    BigDecimal totalClosingDebit,
    BigDecimal totalClosingCredit,
    BigDecimal differenceAmount,
    boolean isBalanced
) {
    public TrialBalanceReportDto {
        groupRows = groupRows == null ? List.of() : List.copyOf(groupRows);
        ledgerRows = ledgerRows == null ? List.of() : List.copyOf(ledgerRows);
        roundingScale = roundingScale == null || roundingScale.isBlank() ? "UNITS" : roundingScale;
        unadjustedForexDebit = unadjustedForexDebit == null ? BigDecimal.ZERO : unadjustedForexDebit;
        unadjustedForexCredit = unadjustedForexCredit == null ? BigDecimal.ZERO : unadjustedForexCredit;
    }

    public TrialBalanceReportDto(
        LocalDate fromDate,
        LocalDate toDate,
        boolean includeOptional,
        List<TrialBalanceRowDto> groupRows,
        List<TrialBalanceRowDto> ledgerRows,
        BigDecimal totalOpeningDebit,
        BigDecimal totalOpeningCredit,
        BigDecimal totalPeriodDebit,
        BigDecimal totalPeriodCredit,
        BigDecimal totalClosingDebit,
        BigDecimal totalClosingCredit,
        BigDecimal differenceAmount,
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
            BigDecimal.ZERO,
            BigDecimal.ZERO,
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
