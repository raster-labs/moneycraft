package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Bank instrument allocation line matching server {@code VoucherDtos.BankAllocationDto}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BankAllocationDto(
    UUID id,
    UUID bankLedgerId,
    String transactionType,
    String instrumentNo,
    LocalDate instrumentDate,
    LocalDate bankersDate,
    String favouringName,
    String bankName,
    String transferModeRef,
    String side,
    BigDecimal amount,
    String reconciliationStatus
) {
}
