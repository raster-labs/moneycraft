package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Open bill entry matching server {@code VoucherDtos.OpenBillDto}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenBillDto(
    String billName,
    LocalDate billDate,
    LocalDate dueDate,
    BigDecimal totalDr,
    BigDecimal totalCr,
    BigDecimal pendingAmount,
    String pendingSide,
    BigDecimal unadjustedForexDelta
) {
}
