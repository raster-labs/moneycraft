package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Full voucher summary entry matching server {@code VoucherDtos.VoucherSummaryDto}
 * for Day Book, Registers, and Four-Eyes Approval Queue.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VoucherSummaryDto(
    UUID id,
    LocalDate voucherDate,
    LocalDate effectiveDate,
    UUID voucherTypeId,
    String voucherTypeName,
    String voucherTypeCategory,
    String voucherNumber,
    String status,
    String postingNature,
    String persistedView,
    String primaryParticulars,
    BigDecimal totalDebit,
    BigDecimal totalCredit,
    String narration,
    long versionNo,
    long alterId,
    List<DayBookLineBreakupDto> lineBreakups,
    UUID createdBy,
    String createdByName,
    UUID approvedBy,
    UUID postedBy,
    String approvalPolicy,
    UUID rejectedBy,
    Instant rejectedAt,
    String rejectionReason,
    boolean isPostDated
) {
    public VoucherSummaryDto {
        lineBreakups = lineBreakups == null ? List.of() : List.copyOf(lineBreakups);
    }

    /**
     * Backward-compatible 15-argument constructor preserved for existing unit tests.
     */
    public VoucherSummaryDto(
        UUID id,
        LocalDate voucherDate,
        LocalDate effectiveDate,
        UUID voucherTypeId,
        String voucherTypeName,
        String voucherTypeCategory,
        String voucherNumber,
        String status,
        String postingNature,
        String persistedView,
        String primaryParticulars,
        BigDecimal totalDebit,
        BigDecimal totalCredit,
        String narration,
        long versionNo
    ) {
        this(
            id,
            voucherDate,
            effectiveDate,
            voucherTypeId,
            voucherTypeName,
            voucherTypeCategory,
            voucherNumber,
            status,
            postingNature,
            persistedView,
            primaryParticulars,
            totalDebit,
            totalCredit,
            narration,
            versionNo,
            0L,
            List.of(),
            null,
            null,
            null,
            null,
            "SINGLE_STEP",
            null,
            null,
            null,
            false
        );
    }
}
