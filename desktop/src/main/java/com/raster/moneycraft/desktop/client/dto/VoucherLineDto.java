package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Full accounting voucher line detail matching server {@code VoucherDtos.VoucherLineDetailDto}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VoucherLineDto(
    UUID id,
    int lineNo,
    String lineRole,
    UUID ledgerId,
    String ledgerName,
    String side,
    BigDecimal amount,
    String forexCurrencyCode,
    BigDecimal forexAmount,
    BigDecimal forexRate,
    BigDecimal ratePct,
    BigDecimal computedTaxAmount,
    boolean isGstOverridden,
    String gstOverrideReason,
    String lineNarration,
    List<BillAllocationDto> billAllocations,
    List<CostAllocationDto> costAllocations,
    List<BankAllocationDto> bankAllocations
) {
    public VoucherLineDto {
        billAllocations = billAllocations == null ? List.of() : List.copyOf(billAllocations);
        costAllocations = costAllocations == null ? List.of() : List.copyOf(costAllocations);
        bankAllocations = bankAllocations == null ? List.of() : List.copyOf(bankAllocations);
    }

    /**
     * Backward-compatible 8-argument constructor preserved for existing unit tests.
     */
    public VoucherLineDto(
        UUID id,
        int lineNo,
        String lineRole,
        UUID ledgerId,
        String ledgerName,
        String side,
        BigDecimal amount,
        String lineNarration
    ) {
        this(
            id,
            lineNo,
            lineRole,
            ledgerId,
            ledgerName,
            side,
            amount,
            null,
            null,
            null,
            null,
            null,
            false,
            null,
            lineNarration,
            List.of(),
            List.of(),
            List.of()
        );
    }
}
