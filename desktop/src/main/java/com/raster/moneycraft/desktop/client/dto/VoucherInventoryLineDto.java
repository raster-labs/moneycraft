package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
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
    List<BatchAllocationDto> batchAllocations
) {
    public VoucherInventoryLineDto {
        batchAllocations = batchAllocations == null ? List.of() : List.copyOf(batchAllocations);
    }
}
