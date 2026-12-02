package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Available batch/godown stock record matching server {@code InventoryMasterDtos.StockBatchDto}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record StockBatchDto(
    UUID id,
    UUID batchId,
    UUID stockItemId,
    UUID godownId,
    String godownName,
    String batchName,
    LocalDate mfgDate,
    LocalDate expiryDate,
    BigDecimal mrpPerUnit,
    BigDecimal openingQty,
    BigDecimal closingQty,
    BigDecimal rate,
    @JsonAlias("isExpired") boolean expired
) {
    public UUID effectiveBatchId() {
        return batchId != null ? batchId : id;
    }
}
