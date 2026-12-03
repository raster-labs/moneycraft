package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Full multi-company summary DTO mirroring server {@code CompanySummaryDto} including address,
 * stateName, pincode, contact, PAN/CIN, statutory flags, and nested F11 features (GAP-W1-SWG-017).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CompanyDto(
    UUID id,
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
    @JsonAlias("pan") String panMasked,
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
    CreateCompanyCommand.Features features,
    String tan
) {

    /**
     * Backward-compatible 24-argument constructor preserving existing callers without TAN.
     */
    public CompanyDto(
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
        CreateCompanyCommand.Features features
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

    /**
     * Backward-compatible 12-argument constructor preserved for existing tests and offline fixtures.
     */
    public CompanyDto(
        UUID id,
        String code,
        String legalName,
        String mailingName,
        String countryCode,
        String stateCode,
        String baseCurrencyCode,
        String currencySymbol,
        int currencyScale,
        LocalDate financialYearFrom,
        LocalDate booksBeginningFrom,
        long versionNo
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
            "",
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
            null,
            versionNo,
            false,
            false,
            CreateCompanyCommand.Features.defaults(),
            null
        );
    }

    public String pincode() {
        return pinCode;
    }

    public String pan() {
        return panMasked;
    }
}
