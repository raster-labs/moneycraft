package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Rejection payload matching server {@code VoucherDtos.RejectVoucherRequest}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RejectVoucherCommand(
    String reason
) {
}
