package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.UUID;

/**
 * Unused voucher number entry matching server {@code VoucherDtos.UnusedVoucherNumberDto}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UnusedVoucherNumberDto(
    UUID id,
    UUID voucherTypeId,
    String voucherNumber,
    Long numericSeq,
    String status,
    String releasedReason
) {
}
