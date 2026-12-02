package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Godown and Batch/Expiry allocation line matching server {@code VoucherDtos.BatchAllocationDto}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BatchAllocationDto(
    UUID id,
    UUID godownId,
    String godownName,
    UUID stockBatchId,
    String batchName,
    BigDecimal actualQty,
    BigDecimal billedQty,
    BigDecimal rate,
    BigDecimal amount,
    LocalDate mfgDate,
    LocalDate expiryDate,
    Boolean allowExpiredBatch
) {
}
