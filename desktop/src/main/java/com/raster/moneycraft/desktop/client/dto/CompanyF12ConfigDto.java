package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 31-field TallyPrime-equivalent F12 Screen Configuration DTO mirroring
 * {@code /api/v1/companies/{companyId}/f12-config} (WF-SHL-009, GAP-W1-SWG-005).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CompanyF12ConfigDto(
    boolean useCrDrInsteadOfToBy,
    boolean provideReferenceNoAndDate,
    boolean provideDispatchOrderExportDetails,
    boolean warnOnNegativeCash,
    boolean warnOnNegativeStock,
    boolean preallocateBills,
    boolean showBillWiseList,
    boolean showBillFinalBalances,
    boolean useSingleEntryForPaymentReceiptContra,
    boolean showLedgerCurrentBalance,
    boolean showBalancesAsOnVoucherDate,
    boolean provideLineNarration,
    boolean provideCommonNarration,
    boolean consolidateStockItemsWithSameRate,
    boolean allowGstRateOverride,
    boolean provideAliases,
    boolean billWiseForNonTradingAccounts,
    boolean provideCreditLimits,
    boolean provideLedgerAddresses,
    boolean provideLedgerBankDetails,
    boolean providePartNumbers,
    boolean provideAlternateUnits,
    boolean provideStandardRates,
    boolean showOpeningBalances,
    boolean showTransactions,
    boolean showNettTransactionsOnly,
    boolean showClosingBalances,
    boolean showPercentages,
    String reportFormat,
    String scaleFactor,
    String sortingMethod
) {

    public CompanyF12ConfigDto {
        reportFormat = (reportFormat == null || reportFormat.isBlank()) ? "CONDENSED" : reportFormat;
        scaleFactor = (scaleFactor == null || scaleFactor.isBlank()) ? "DEFAULT" : scaleFactor;
        sortingMethod = (sortingMethod == null || sortingMethod.isBlank()) ? "DEFAULT" : sortingMethod;
    }

    public static CompanyF12ConfigDto defaults() {
        return new CompanyF12ConfigDto(
            true, true, true, true, true, true, true, true, true, true,
            true, false, true, false, true,
            true, false, true, true, true, true, true, true,
            false, false, false, true, false,
            "CONDENSED", "DEFAULT", "DEFAULT"
        );
    }
}
