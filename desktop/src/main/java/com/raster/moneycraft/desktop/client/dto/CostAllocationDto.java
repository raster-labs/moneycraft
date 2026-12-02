package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Multi-category Cost Centre allocation line matching server {@code VoucherDtos.CostAllocationDto}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CostAllocationDto(
    UUID id,
    UUID costCategoryId,
    String costCategoryName,
    UUID costCentreId,
    String costCentreName,
    String side,
    BigDecimal amount
) {
}
