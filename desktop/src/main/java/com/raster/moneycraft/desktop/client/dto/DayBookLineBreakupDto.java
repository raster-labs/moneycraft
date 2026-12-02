package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;

/**
 * Detailed line breakup entry for Day Book detailed/exploded rows matching server
 * {@code VoucherDtos.DayBookLineBreakupDto}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DayBookLineBreakupDto(
    int lineNo,
    String ledgerName,
    String side,
    BigDecimal amount
) {
}
