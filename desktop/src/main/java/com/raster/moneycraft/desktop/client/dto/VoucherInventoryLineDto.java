package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Inventory item allocation line matching server {@code VoucherDtos.VoucherInventoryLineDto}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VoucherInventoryLineDto(
    UUID id,
    Integer lineNo,
    UUID accountingLedgerId,
    UUID stockItemId,
    String stockItemName,
    String movementDirection,
    UUID uomId,
    String uomSymbol,
    BigDecimal actualQty,
    BigDecimal billedQty,
    BigDecimal rate,
    BigDecimal discountPct,
    BigDecimal discountAmount,
    BigDecimal amount,
    BigDecimal declaredMrp,
    @JsonAlias("orderReferenceNo") String orderRefNo,
    @JsonAlias("trackingNumber") String trackingNo,
    UUID linkedInwardAllocationId,
    Boolean allowExpiredBatch,
    List<BatchAllocationDto> batchAllocations,
    LocalDate dueOnDate,
    Boolean allowOverFulfillment,
    BigDecimal physicalCountedQty,
    BigDecimal bookQtyBefore,
    BigDecimal varianceQty
) {
    public VoucherInventoryLineDto {
        batchAllocations = batchAllocations == null ? List.of() : List.copyOf(batchAllocations);
    }

    /**
     * Backward-compatible 20-argument constructor preserved for Wave 3 callers and tests.
     */
    public VoucherInventoryLineDto(
        UUID id,
        Integer lineNo,
        UUID accountingLedgerId,
        UUID stockItemId,
        String stockItemName,
        String movementDirection,
        UUID uomId,
        String uomSymbol,
        BigDecimal actualQty,
        BigDecimal billedQty,
        BigDecimal rate,
        BigDecimal discountPct,
        BigDecimal discountAmount,
        BigDecimal amount,
        BigDecimal declaredMrp,
        String orderRefNo,
        String trackingNo,
        UUID linkedInwardAllocationId,
        Boolean allowExpiredBatch,
        List<BatchAllocationDto> batchAllocations
    ) {
        this(
            id, lineNo, accountingLedgerId, stockItemId, stockItemName, movementDirection,
            uomId, uomSymbol, actualQty, billedQty, rate, discountPct, discountAmount,
            amount, declaredMrp, orderRefNo, trackingNo, linkedInwardAllocationId,
            allowExpiredBatch, batchAllocations, null, null, null, null, null
        );
    }
}
