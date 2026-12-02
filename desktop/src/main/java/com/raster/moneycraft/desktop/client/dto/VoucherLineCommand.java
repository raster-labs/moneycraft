package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Accounting voucher line request matching server {@code VoucherDtos.VoucherLineRequest}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VoucherLineCommand(
    Integer lineNo,
    String lineRole,
    UUID ledgerId,
    String side,
    BigDecimal amount,
    String forexCurrencyCode,
    BigDecimal forexAmount,
    BigDecimal forexRate,
    BigDecimal ratePct,
    BigDecimal computedTaxAmount,
    Boolean isGstOverridden,
    String gstOverrideReason,
    String lineNarration,
    List<BillAllocationDto> billAllocations,
    List<CostAllocationDto> costAllocations,
    List<BankAllocationDto> bankAllocations
) {
    public VoucherLineCommand {
        Objects.requireNonNull(ledgerId, "ledgerId must not be null");
        Objects.requireNonNull(side, "side must not be null");
        Objects.requireNonNull(amount, "amount must not be null");
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Voucher line amount must be strictly positive");
        }
        billAllocations = billAllocations == null ? List.of() : List.copyOf(billAllocations);
        costAllocations = costAllocations == null ? List.of() : List.copyOf(costAllocations);
        bankAllocations = bankAllocations == null ? List.of() : List.copyOf(bankAllocations);
    }

    /**
     * Backward-compatible 4-argument constructor preserved for existing unit tests.
     */
    public VoucherLineCommand(
        UUID ledgerId,
        String side,
        BigDecimal amount,
        String lineNarration
    ) {
        this(
            null,
            "ACCOUNTING",
            ledgerId,
            side,
            amount,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            lineNarration,
            List.of(),
            List.of(),
            List.of()
        );
    }
}
