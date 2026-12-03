package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 31-field + Wave 7 {@code bankingBrs} TallyPrime-equivalent F12 Screen Configuration DTO mirroring
 * {@code /api/v1/companies/{companyId}/f12-config} (WF-SHL-009, GAP-W1-SWG-005, W7-SRV-012).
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
    String sortingMethod,
    @JsonAlias("BANKING_BRS") BankingBrsF12ConfigDto bankingBrs
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BankingBrsF12ConfigDto(
        boolean includeReconciled,
        boolean showRemarks,
        boolean showFavouringName,
        int defaultDateToleranceDays,
        boolean autoStageProbableMatches
    ) {
        public BankingBrsF12ConfigDto {
            defaultDateToleranceDays = Math.max(0, Math.min(30, defaultDateToleranceDays));
        }

        public static BankingBrsF12ConfigDto defaults() {
            return new BankingBrsF12ConfigDto(false, true, true, 5, true);
        }
    }

    public CompanyF12ConfigDto {
        reportFormat = (reportFormat == null || reportFormat.isBlank()) ? "CONDENSED" : reportFormat;
        scaleFactor = (scaleFactor == null || scaleFactor.isBlank()) ? "DEFAULT" : scaleFactor;
        sortingMethod = (sortingMethod == null || sortingMethod.isBlank()) ? "DEFAULT" : sortingMethod;
        bankingBrs = bankingBrs == null ? BankingBrsF12ConfigDto.defaults() : bankingBrs;
    }

    public CompanyF12ConfigDto(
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
        this(
            useCrDrInsteadOfToBy, provideReferenceNoAndDate, provideDispatchOrderExportDetails,
            warnOnNegativeCash, warnOnNegativeStock, preallocateBills, showBillWiseList,
            showBillFinalBalances, useSingleEntryForPaymentReceiptContra, showLedgerCurrentBalance,
            showBalancesAsOnVoucherDate, provideLineNarration, provideCommonNarration,
            consolidateStockItemsWithSameRate, allowGstRateOverride, provideAliases,
            billWiseForNonTradingAccounts, provideCreditLimits, provideLedgerAddresses,
            provideLedgerBankDetails, providePartNumbers, provideAlternateUnits,
            provideStandardRates, showOpeningBalances, showTransactions, showNettTransactionsOnly,
            showClosingBalances, showPercentages, reportFormat, scaleFactor, sortingMethod,
            BankingBrsF12ConfigDto.defaults()
        );
    }

    public CompanyF12ConfigDto withBankingBrs(BankingBrsF12ConfigDto updated) {
        return new CompanyF12ConfigDto(
            useCrDrInsteadOfToBy, provideReferenceNoAndDate, provideDispatchOrderExportDetails,
            warnOnNegativeCash, warnOnNegativeStock, preallocateBills, showBillWiseList,
            showBillFinalBalances, useSingleEntryForPaymentReceiptContra, showLedgerCurrentBalance,
            showBalancesAsOnVoucherDate, provideLineNarration, provideCommonNarration,
            consolidateStockItemsWithSameRate, allowGstRateOverride, provideAliases,
            billWiseForNonTradingAccounts, provideCreditLimits, provideLedgerAddresses,
            provideLedgerBankDetails, providePartNumbers, provideAlternateUnits,
            provideStandardRates, showOpeningBalances, showTransactions, showNettTransactionsOnly,
            showClosingBalances, showPercentages, reportFormat, scaleFactor, sortingMethod,
            updated == null ? BankingBrsF12ConfigDto.defaults() : updated
        );
    }

    public static CompanyF12ConfigDto defaults() {
        return new CompanyF12ConfigDto(
            true, true, true, true, true, true, true, true, true, true,
            true, false, true, false, true,
            true, false, true, true, true, true, true, true,
            false, false, false, true, false,
            "CONDENSED", "DEFAULT", "DEFAULT",
            BankingBrsF12ConfigDto.defaults()
        );
    }
}
