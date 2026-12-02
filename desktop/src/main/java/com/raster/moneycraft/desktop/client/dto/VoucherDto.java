package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Full voucher detail response matching server {@code VoucherDtos.VoucherDetailDto}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VoucherDto(
    UUID id,
    UUID companyId,
    UUID periodId,
    UUID fiscalYearId,
    UUID voucherTypeId,
    String voucherTypeName,
    String voucherTypeCategory,
    UUID voucherClassId,
    String status,
    String postingNature,
    String persistedView,
    String approvalPolicy,
    boolean isPostDated,
    String voucherNumber,
    Long voucherSeqNo,
    LocalDate voucherDate,
    LocalDate effectiveDate,
    LocalDate reversingApplicableUpto,
    String supplierInvoiceNo,
    LocalDate supplierInvoiceDate,
    UUID partyLedgerId,
    String partyLedgerName,
    UUID accountingLedgerId,
    String accountingLedgerName,
    String placeOfSupplyState,
    UUID companyGstinId,
    String partyGstin,
    String partyMailingName,
    String partyStateCode,
    boolean isReverseCharge,
    String exportType,
    String currencyCode,
    BigDecimal exchangeRate,
    BigDecimal totalDebit,
    BigDecimal totalCredit,
    String narration,
    UUID reversalOfJournalId,
    long masterSeqId,
    long alterId,
    int currentPostingBatchNo,
    long versionNo,
    UUID createdBy,
    String createdByName,
    UUID approvedBy,
    UUID postedBy,
    UUID cancelledBy,
    UUID rejectedBy,
    Instant createdAt,
    Instant updatedAt,
    Instant approvedAt,
    Instant postedAt,
    Instant cancelledAt,
    Instant rejectedAt,
    String rejectionReason,
    List<VoucherLineDto> lines,
    List<VoucherInventoryLineDto> inventoryLines
) {
    public VoucherDto {
        lines = lines == null ? List.of() : List.copyOf(lines);
        inventoryLines = inventoryLines == null ? List.of() : List.copyOf(inventoryLines);
    }

    /**
     * Backward-compatible 21-argument constructor preserved for existing unit tests.
     */
    public VoucherDto(
        UUID id,
        UUID companyId,
        UUID periodId,
        UUID fiscalYearId,
        UUID voucherTypeId,
        String voucherTypeName,
        String voucherTypeCategory,
        String status,
        String postingNature,
        String persistedView,
        String approvalPolicy,
        String voucherNumber,
        LocalDate voucherDate,
        LocalDate effectiveDate,
        String currencyCode,
        BigDecimal exchangeRate,
        BigDecimal totalDebit,
        BigDecimal totalCredit,
        String narration,
        long versionNo,
        List<VoucherLineDto> lines
    ) {
        this(
            id,
            companyId,
            periodId,
            fiscalYearId,
            voucherTypeId,
            voucherTypeName,
            voucherTypeCategory,
            null,
            status,
            postingNature,
            persistedView,
            approvalPolicy,
            false,
            voucherNumber,
            null,
            voucherDate,
            effectiveDate,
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
            false,
            null,
            currencyCode,
            exchangeRate,
            totalDebit,
            totalCredit,
            narration,
            null,
            0L,
            0L,
            0,
            versionNo,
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
            lines,
            List.of()
        );
    }
}
