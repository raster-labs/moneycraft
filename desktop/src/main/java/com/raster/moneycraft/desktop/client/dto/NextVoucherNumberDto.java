package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.UUID;

/**
 * Next voucher number preview response matching server {@code VoucherDtos.NextVoucherNumberResponse}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record NextVoucherNumberDto(
    UUID voucherTypeId,
    String voucherTypeName,
    String numberingMethod,
    String nextVoucherNumber,
    String expectedVoucherNumber,
    Long nextSeqNo,
    boolean manualRequired,
    boolean automatic
) {
    public String effectivePreviewNumber() {
        if (nextVoucherNumber != null && !nextVoucherNumber.isBlank()) {
            return nextVoucherNumber;
        }
        return expectedVoucherNumber != null ? expectedVoucherNumber : "";
    }
}
