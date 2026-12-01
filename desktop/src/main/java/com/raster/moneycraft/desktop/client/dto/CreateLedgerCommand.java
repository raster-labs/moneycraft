package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Full canonical Create/Alter Ledger request DTO mirroring server
 * {@code LedgerDtos.CreateOrUpdateLedgerRequest} including all 11 Wave 2 persisted columns
 * and {@code clearBankDetails} masked-account preservation flag (GAP-W2-SWG-009).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CreateLedgerCommand(
    String name,
    String aliasCode,
    UUID groupId,
    BigDecimal openingBalance,
    String openingSide,
    String currencyCode,
    Boolean maintainBalancesBillByBill,
    Integer defaultCreditPeriodDays,
    Boolean checkCreditDaysDuringVoucher,
    BigDecimal creditLimit,
    Boolean inventoryValuesAffected,
    Boolean costCentresApplicable,
    String taxType,
    String dutyHead,
    String gstApplicability,
    String gstSupplyType,
    BigDecimal gstRatePct,
    BigDecimal cessRatePct,
    String hsnSacCode,
    String appropriateFor,
    String appropriationBasis,
    String roundingMethod,
    BigDecimal roundingLimit,
    String partyRegistrationType,
    String countryCode,
    String stateCode,
    String stateName,
    String pincode,
    String mailingName,
    String mailingAddress,
    String gstin,
    String pan,
    Boolean tdsApplicable,
    String tdsNatureCode,
    String tdsDeducteeType,
    Boolean lowerTdsApplicable,
    String lowerTdsCertificateNo,
    BigDecimal lowerTdsRatePct,
    LocalDate lowerTdsValidFrom,
    LocalDate lowerTdsValidTo,
    String msmeRegistrationType,
    String msmeUdyamNo,
    MasterDtos.BankDetailsDto bankDetails,
    Boolean clearBankDetails,
    Boolean active,
    Long versionNo
) {

    public CreateLedgerCommand {
        Objects.requireNonNull(name, "name must not be null");
        if (name.isBlank()) {
            throw new IllegalArgumentException("Ledger name must not be blank");
        }
        openingBalance = openingBalance == null ? BigDecimal.ZERO : openingBalance;
        openingSide = openingSide == null || openingSide.isBlank() ? "DR" : openingSide;
    }

    /**
     * Backward-compatible 7-argument constructor preserved for existing callers and unit tests.
     */
    public CreateLedgerCommand(
        String name,
        String aliasCode,
        UUID groupId,
        BigDecimal openingBalance,
        String openingSide,
        String currencyCode,
        String gstin
    ) {
        this(
            name,
            aliasCode,
            groupId,
            openingBalance,
            openingSide,
            currencyCode,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            "IN",
            null,
            null,
            null,
            null,
            null,
            gstin,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            Boolean.TRUE,
            null
        );
    }
}
