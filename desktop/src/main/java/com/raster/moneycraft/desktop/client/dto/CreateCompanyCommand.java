package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Request DTO for creating or altering a company and its F11 Company Features (UM-110-03, GAP-W1-SWG-002/003/017).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CreateCompanyCommand(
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
    int currencyScale,
    LocalDate financialYearFrom,
    LocalDate booksBeginningFrom,
    Long versionNo,
    Boolean tcsEnabled,
    Boolean payrollEnabled,
    Features features,
    String tan
) {

    public CreateCompanyCommand {
        Objects.requireNonNull(code, "code must not be null");
        Objects.requireNonNull(legalName, "legalName must not be null");
        if (code.isBlank() || legalName.isBlank()) {
            throw new IllegalArgumentException("Company code and legalName must not be blank.");
        }
    }

    /**
     * Backward-compatible 22-argument constructor preserving callers without TAN.
     */
    public CreateCompanyCommand(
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
        int currencyScale,
        LocalDate financialYearFrom,
        LocalDate booksBeginningFrom,
        Long versionNo,
        Boolean tcsEnabled,
        Boolean payrollEnabled,
        Features features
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

    /**
     * Backward-compatible 15-argument constructor.
     */
    public CreateCompanyCommand(
        String code,
        String legalName,
        String mailingName,
        String addressLines,
        String countryCode,
        String stateCode,
        String stateName,
        String pinCode,
        String baseCurrencyCode,
        String currencySymbol,
        int currencyScale,
        LocalDate financialYearFrom,
        LocalDate booksBeginningFrom,
        Long versionNo,
        Features features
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
            null,
            null,
            baseCurrencyCode,
            currencySymbol,
            currencyScale,
            financialYearFrom,
            booksBeginningFrom,
            versionNo,
            features != null ? features.tcsEnabled() : Boolean.FALSE,
            features != null ? features.payrollEnabled() : Boolean.FALSE,
            features,
            null
        );
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Features(
        boolean maintainAccounts,
        boolean billWiseEnabled,
        boolean costCentresEnabled,
        boolean interestCalculationEnabled,
        boolean maintainInventory,
        boolean inventoryIntegrated,
        boolean multiplePriceLevelsEnabled,
        boolean batchesEnabled,
        boolean expiryDateForBatchesEnabled,
        boolean gstEnabled,
        boolean multiGstinEnabled,
        String gstRegistrationType,
        String gstin,
        String gstr1Periodicity,
        LocalDate gstEffectiveFrom,
        boolean eInvoiceApplicable,
        boolean eWayBillApplicable,
        String eWayBillThresholdLimit,
        boolean tdsEnabled,
        boolean tcsEnabled,
        boolean payrollEnabled,
        boolean mcaEditLogEnforced
    ) {
        /**
         * Backward-compatible 13-argument constructor.
         */
        public Features(
            boolean maintainAccounts,
            boolean billWiseEnabled,
            boolean costCentresEnabled,
            boolean maintainInventory,
            boolean inventoryIntegrated,
            boolean gstEnabled,
            boolean multiGstinEnabled,
            String gstRegistrationType,
            String gstin,
            String gstr1Periodicity,
            LocalDate gstEffectiveFrom,
            boolean tdsEnabled,
            boolean mcaEditLogEnforced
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
                mcaEditLogEnforced
            );
        }

        public static Features defaults() {
            return new Features(
                true, true, true, false, true, true, false, true, true,
                true, false, "REGULAR", null, "MONTHLY", LocalDate.of(2026, 4, 1),
                false, true, "50000.00", true, false, false, true
            );
        }
    }
}
