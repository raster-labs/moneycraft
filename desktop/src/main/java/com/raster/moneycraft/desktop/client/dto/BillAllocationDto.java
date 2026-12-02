package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Bill-wise allocation line matching server {@code VoucherDtos.BillAllocationDto}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BillAllocationDto(
    UUID id,
    String allocationType,
    String billName,
    Integer creditPeriodDays,
    LocalDate dueDate,
    String side,
    BigDecimal amount,
    String forexCurrencyCode,
    BigDecimal forexAmount,
    BigDecimal forexRate,
    BigDecimal unadjustedForexDelta,
    Boolean allowOverSettlement
) {
}
