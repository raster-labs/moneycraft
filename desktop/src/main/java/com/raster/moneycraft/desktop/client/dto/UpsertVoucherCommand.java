package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Full canonical voucher create/alter request payload matching server
 * {@code VoucherDtos.UpsertVoucherRequest}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UpsertVoucherCommand(
    UUID voucherTypeId,
    String voucherTypeName,
    UUID voucherClassId,
    String voucherNumber,
    LocalDate voucherDate,
    LocalDate effectiveDate,
    LocalDate reversingApplicableUpto,
    String persistedView,
    String postingNature,
    String action,
    String supplierInvoiceNo,
    LocalDate supplierInvoiceDate,
    UUID partyLedgerId,
    UUID accountingLedgerId,
    String placeOfSupplyState,
    UUID companyGstinId,
    String partyGstin,
    String partyMailingName,
    String partyStateCode,
    Boolean isReverseCharge,
    String exportType,
    String currencyCode,
    BigDecimal exchangeRate,
    String narration,
    String sourceGuid,
    Long versionNo,
    List<VoucherLineCommand> lines,
    List<VoucherInventoryLineDto> inventoryLines,
    Boolean isPostDated,
    Boolean overrideCreditLimit,
    UUID bomId,
    List<SupplyChainDtos.ManufacturingAdditionalCostDto> manufacturingAdditionalCosts
) {
    public UpsertVoucherCommand {
        Objects.requireNonNull(voucherDate, "voucherDate must not be null");
        lines = lines == null ? List.of() : List.copyOf(lines);
        inventoryLines = inventoryLines == null ? List.of() : List.copyOf(inventoryLines);
        manufacturingAdditionalCosts = manufacturingAdditionalCosts == null
            ? List.of()
            : List.copyOf(manufacturingAdditionalCosts);
    }

    /**
     * Backward-compatible 30-argument constructor preserved for Wave 3 callers and tests.
     */
    public UpsertVoucherCommand(
        UUID voucherTypeId,
        String voucherTypeName,
        UUID voucherClassId,
        String voucherNumber,
        LocalDate voucherDate,
        LocalDate effectiveDate,
        LocalDate reversingApplicableUpto,
        String persistedView,
        String postingNature,
        String action,
        String supplierInvoiceNo,
        LocalDate supplierInvoiceDate,
        UUID partyLedgerId,
        UUID accountingLedgerId,
        String placeOfSupplyState,
        UUID companyGstinId,
        String partyGstin,
        String partyMailingName,
        String partyStateCode,
        Boolean isReverseCharge,
        String exportType,
        String currencyCode,
        BigDecimal exchangeRate,
        String narration,
        String sourceGuid,
        Long versionNo,
        List<VoucherLineCommand> lines,
        List<VoucherInventoryLineDto> inventoryLines,
        Boolean isPostDated,
        Boolean overrideCreditLimit
    ) {
        this(
            voucherTypeId, voucherTypeName, voucherClassId, voucherNumber, voucherDate,
            effectiveDate, reversingApplicableUpto, persistedView, postingNature, action,
            supplierInvoiceNo, supplierInvoiceDate, partyLedgerId, accountingLedgerId,
            placeOfSupplyState, companyGstinId, partyGstin, partyMailingName, partyStateCode,
            isReverseCharge, exportType, currencyCode, exchangeRate, narration, sourceGuid,
            versionNo, lines, inventoryLines, isPostDated, overrideCreditLimit, null, List.of()
        );
    }

    /**
     * Backward-compatible 12-argument constructor preserved for existing unit tests.
     */
    public UpsertVoucherCommand(
        UUID voucherTypeId,
        String voucherTypeName,
        String voucherNumber,
        LocalDate voucherDate,
        String persistedView,
        String postingNature,
        String action,
        String currencyCode,
        BigDecimal exchangeRate,
        String narration,
        Long versionNo,
        List<VoucherLineCommand> lines
    ) {
        this(
            voucherTypeId,
            voucherTypeName,
            null,
            voucherNumber,
            voucherDate,
            null,
            null,
            persistedView,
            postingNature,
            action,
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
            currencyCode,
            exchangeRate,
            narration,
            null,
            versionNo,
            lines,
            List.of(),
            Boolean.FALSE,
            Boolean.FALSE
        );
    }
}
