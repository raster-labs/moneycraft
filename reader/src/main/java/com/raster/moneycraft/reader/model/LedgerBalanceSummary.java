package com.raster.moneycraft.reader.model;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Immutable per-ledger Trial Balance breakdown capturing opening, period turnover, and closing Dr/Cr totals.
 */
public record LedgerBalanceSummary(
        String ledgerName,
        String groupName,
        BigDecimal openingDebit,
        BigDecimal openingCredit,
        BigDecimal periodDebit,
        BigDecimal periodCredit,
        BigDecimal closingDebit,
        BigDecimal closingCredit
) {
    public LedgerBalanceSummary {
        Objects.requireNonNull(ledgerName, "ledgerName must not be null");
        Objects.requireNonNull(groupName, "groupName must not be null");
        Objects.requireNonNull(openingDebit, "openingDebit must not be null");
        Objects.requireNonNull(openingCredit, "openingCredit must not be null");
        Objects.requireNonNull(periodDebit, "periodDebit must not be null");
        Objects.requireNonNull(periodCredit, "periodCredit must not be null");
        Objects.requireNonNull(closingDebit, "closingDebit must not be null");
        Objects.requireNonNull(closingCredit, "closingCredit must not be null");
    }
}
