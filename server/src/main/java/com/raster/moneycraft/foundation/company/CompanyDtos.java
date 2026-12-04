package com.raster.moneycraft.foundation.company;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * MoneyCraft multi-company master, F11 statutory feature flags, and fiscal period DTOs.
 */
public final class CompanyDtos {

    private CompanyDtos() {
    }

    public record CompanyFeaturesDto(
        Boolean maintainAccounts,
        Boolean billWiseEnabled,
        Boolean costCentresEnabled,
        Boolean interestCalculationEnabled,
        Boolean maintainInventory,
        Boolean inventoryIntegrated,
        Boolean multiplePriceLevelsEnabled,
        Boolean batchesEnabled,
        Boolean expiryDateForBatchesEnabled,
        Boolean jobOrderProcessingEnabled,
        Boolean costTrackingEnabled,
        Boolean jobCostingEnabled,
        Boolean useDiscountColumnInInvoices,
        Boolean useSeparateActualAndBilledQty,
        Boolean gstEnabled,
        Boolean multiGstinEnabled,
        String gstRegistrationType,
        String gstin,
        String gstr1Periodicity,
        LocalDate gstEffectiveFrom,
        Boolean eInvoiceApplicable,
        Boolean eWayBillApplicable,
        String eWayBillThresholdLimit,
        Boolean tdsEnabled,
        Boolean tcsEnabled,
        Boolean vatEnabled,
        Boolean exciseEnabled,
        Boolean serviceTaxEnabled,
        Boolean payrollEnabled,
        Boolean payrollStatutoryEnabled,
        Boolean multipleAddressesEnabled,
        Boolean markModifiedVouchers,
        Boolean mcaEditLogEnforced
    ) {
        public CompanyFeaturesDto(
            Boolean maintainAccounts,
            Boolean billWiseEnabled,
            Boolean costCentresEnabled,
            Boolean maintainInventory,
            Boolean inventoryIntegrated,
            Boolean gstEnabled,
            Boolean multiGstinEnabled,
            String gstRegistrationType,
            String gstin,
            String gstr1Periodicity,
            LocalDate gstEffectiveFrom,
            Boolean tdsEnabled,
            Boolean mcaEditLogEnforced
        ) {
            this(
                maintainAccounts,
                billWiseEnabled,
                costCentresEnabled,
                false,
                maintainInventory,
                inventoryIntegrated,
                false,
                true,
                true,
                false,
                false,
                false,
                true,
                true,
                gstEnabled,
                multiGstinEnabled,
                gstRegistrationType,
                gstin,
                gstr1Periodicity,
                gstEffectiveFrom,
                false,
                true,
                "50000.00",
                tdsEnabled,
                false,
                false,
                false,
                false,
                false,
                false,
                false,
                false,
                mcaEditLogEnforced
            );
        }
    }

    public record BankingBrsF12ConfigDto(
        boolean includeReconciled,
        boolean showRemarks,
        boolean showFavouringName,
        int defaultDateToleranceDays,
        boolean autoStageProbableMatches
    ) {
        public static BankingBrsF12ConfigDto defaults() {
            return new BankingBrsF12ConfigDto(false, true, true, 5, true);
        }
    }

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
                useCrDrInsteadOfToBy,
                provideReferenceNoAndDate,
                provideDispatchOrderExportDetails,
                warnOnNegativeCash,
                warnOnNegativeStock,
                preallocateBills,
                showBillWiseList,
                showBillFinalBalances,
                useSingleEntryForPaymentReceiptContra,
                showLedgerCurrentBalance,
                showBalancesAsOnVoucherDate,
                provideLineNarration,
                provideCommonNarration,
                consolidateStockItemsWithSameRate,
                allowGstRateOverride,
                provideAliases,
                billWiseForNonTradingAccounts,
                provideCreditLimits,
                provideLedgerAddresses,
                provideLedgerBankDetails,
                providePartNumbers,
                provideAlternateUnits,
                provideStandardRates,
                showOpeningBalances,
                showTransactions,
                showNettTransactionsOnly,
                showClosingBalances,
                showPercentages,
                reportFormat,
                scaleFactor,
                sortingMethod,
                BankingBrsF12ConfigDto.defaults()
            );
        }

        public static CompanyF12ConfigDto defaults() {
            return new CompanyF12ConfigDto(
                true, true, true, true, true, true, true, true, true, true,
                true, false, true, false, true,
                true, false, true, true, true, true, true, true,
                false, false, false, true, false, "CONDENSED", "DEFAULT", "DEFAULT",
                BankingBrsF12ConfigDto.defaults()
            );
        }
    }

    public record CreateOrUpdateCompanyRequest(
        String code,
        String legalName,
        String mailingName,
        String addressLines,
        String countryCode,
        String stateCode,
        String stateName,
        @JsonAlias("pincode") String pinCode,
        String telephone,
        String email,
        String website,
        String pan,
        String cin,
        String baseCurrencyCode,
        String currencySymbol,
        Integer currencyScale,
        LocalDate financialYearFrom,
        LocalDate booksBeginningFrom,
        Long versionNo,
        Boolean tcsEnabled,
        Boolean payrollEnabled,
        CompanyFeaturesDto features,
        String tan
    ) {
        public CreateOrUpdateCompanyRequest(
            String code,
            String legalName,
            String mailingName,
            String addressLines,
            String countryCode,
            String stateCode,
            String stateName,
            String pinCode,
            String telephone,
            String email,
            String website,
            String pan,
            String cin,
            String baseCurrencyCode,
            String currencySymbol,
            Integer currencyScale,
            LocalDate financialYearFrom,
            LocalDate booksBeginningFrom,
            Long versionNo,
            Boolean tcsEnabled,
            Boolean payrollEnabled,
            CompanyFeaturesDto features
        ) {
            this(
                code,
                legalName,
                mailingName,
                addressLines,
                countryCode,
                stateCode,
                stateName,
                pinCode,
                telephone,
                email,
                website,
                pan,
                cin,
                baseCurrencyCode,
                currencySymbol,
                currencyScale,
                financialYearFrom,
                booksBeginningFrom,
                versionNo,
                tcsEnabled,
                payrollEnabled,
                features,
                null
            );
        }

        public CreateOrUpdateCompanyRequest(
            String code,
            String legalName,
            String mailingName,
            String addressLines,
            String countryCode,
            String stateCode,
            String stateName,
            String pinCode,
            String pan,
            String baseCurrencyCode,
            String currencySymbol,
            Integer currencyScale,
            LocalDate financialYearFrom,
            LocalDate booksBeginningFrom,
            Long versionNo,
            CompanyFeaturesDto features
        ) {
            this(
                code,
                legalName,
                mailingName,
                addressLines,
                countryCode,
                stateCode,
                stateName,
                pinCode,
                null,
                null,
                null,
                pan,
                null,
                baseCurrencyCode,
                currencySymbol,
                currencyScale,
                financialYearFrom,
                booksBeginningFrom,
                versionNo,
                null,
                null,
                features,
                null
            );
        }
    }

    public record CompanySummaryDto(
        UUID id,
        String code,
        String legalName,
        String mailingName,
        String addressLines,
        String countryCode,
        String stateCode,
        String stateName,
        String pinCode,
        String telephone,
        String email,
        String website,
        String panMasked,
        String cin,
        String baseCurrencyCode,
        String currencySymbol,
        int currencyScale,
        LocalDate financialYearFrom,
        LocalDate booksBeginningFrom,
        LocalDate lastEntryDate,
        long versionNo,
        boolean tcsEnabled,
        boolean payrollEnabled,
        CompanyFeaturesDto features,
        String tan
    ) {
        public CompanySummaryDto(
            UUID id,
            String code,
            String legalName,
            String mailingName,
            String addressLines,
            String countryCode,
            String stateCode,
            String stateName,
            String pinCode,
            String telephone,
            String email,
            String website,
            String panMasked,
            String cin,
            String baseCurrencyCode,
            String currencySymbol,
            int currencyScale,
            LocalDate financialYearFrom,
            LocalDate booksBeginningFrom,
            LocalDate lastEntryDate,
            long versionNo,
            boolean tcsEnabled,
            boolean payrollEnabled,
            CompanyFeaturesDto features
        ) {
            this(
                id,
                code,
                legalName,
                mailingName,
                addressLines,
                countryCode,
                stateCode,
                stateName,
                pinCode,
                telephone,
                email,
                website,
                panMasked,
                cin,
                baseCurrencyCode,
                currencySymbol,
                currencyScale,
                financialYearFrom,
                booksBeginningFrom,
                lastEntryDate,
                versionNo,
                tcsEnabled,
                payrollEnabled,
                features,
                null
            );
        }

        public CompanySummaryDto(
            UUID id,
            String code,
            String legalName,
            String mailingName,
            String countryCode,
            String stateCode,
            String pinCode,
            String panMasked,
            String baseCurrencyCode,
            String currencySymbol,
            int currencyScale,
            LocalDate financialYearFrom,
            LocalDate booksBeginningFrom,
            LocalDate lastEntryDate,
            long versionNo,
            CompanyFeaturesDto features
        ) {
            this(
                id,
                code,
                legalName,
                mailingName,
                "",
                countryCode,
                stateCode,
                "",
                pinCode,
                null,
                null,
                null,
                panMasked,
                null,
                baseCurrencyCode,
                currencySymbol,
                currencyScale,
                financialYearFrom,
                booksBeginningFrom,
                lastEntryDate,
                versionNo,
                features != null && Boolean.TRUE.equals(features.tcsEnabled()),
                features != null && Boolean.TRUE.equals(features.payrollEnabled()),
                features,
                null
            );
        }

        @JsonProperty("pincode")
        public String pincode() {
            return pinCode;
        }

        @JsonProperty("pan")
        public String pan() {
            return panMasked;
        }
    }

    public record AccountingPeriodDto(
        UUID id,
        UUID fiscalYearId,
        int periodNo,
        String code,
        String periodCode,
        String name,
        LocalDate startDate,
        LocalDate endDate,
        String state,
        String lockedReason,
        long versionNo
    ) {
    }

    public record FiscalYearDto(
        UUID id,
        UUID fiscalYearId,
        String code,
        String periodCode,
        String displayLabel,
        LocalDate startDate,
        LocalDate endDate,
        boolean closed,
        String state,
        long versionNo,
        List<AccountingPeriodDto> periods
    ) {
    }

    public record CreateFiscalYearRequest(
        String code,
        String displayLabel,
        LocalDate startDate,
        LocalDate endDate
    ) {
    }

    public record PatchPeriodStateRequest(
        String state,
        String reason
    ) {
    }

    public record LockFiscalYearRequest(
        Boolean closed,
        String state,
        String reason
    ) {
    }
}
