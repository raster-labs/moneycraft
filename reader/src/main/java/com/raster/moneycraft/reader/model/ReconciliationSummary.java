package com.raster.moneycraft.reader.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Deterministic pre-commit reconciliation proof computed across extracted masters and vouchers.
 */
public record ReconciliationSummary(
        int groupCount,
        int ledgerCount,
        int voucherTypeCount,
        int postedVoucherCount,
        int deletedVoucherCount,
        int cancelledVoucherCount,
        int optionalVoucherCount,
        BigDecimal grossDebitTurnover,
        BigDecimal grossCreditTurnover,
        BigDecimal netTrialBalanceDebit,
        BigDecimal netTrialBalanceCredit,
        BigDecimal topGroupTrialBalanceDebit,
        BigDecimal topGroupTrialBalanceCredit,
        BigDecimal closingStockValue,
        BigDecimal grossProfit,
        BigDecimal netProfit,
        boolean shadowCommitVerified,
        boolean voucherDoubleEntryBalanced,
        boolean trialBalanceReconciled,
        List<TrialBalanceLine> trialBalanceLines,
        Map<String, LedgerBalanceSummary> ledgerBalances
) {
    private static final BigDecimal ZERO_2DP = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);

    public ReconciliationSummary {
        Objects.requireNonNull(grossDebitTurnover, "grossDebitTurnover must not be null");
        Objects.requireNonNull(grossCreditTurnover, "grossCreditTurnover must not be null");
        Objects.requireNonNull(netTrialBalanceDebit, "netTrialBalanceDebit must not be null");
        Objects.requireNonNull(netTrialBalanceCredit, "netTrialBalanceCredit must not be null");
        Objects.requireNonNull(topGroupTrialBalanceDebit, "topGroupTrialBalanceDebit must not be null");
        Objects.requireNonNull(topGroupTrialBalanceCredit, "topGroupTrialBalanceCredit must not be null");
        Objects.requireNonNull(closingStockValue, "closingStockValue must not be null");
        Objects.requireNonNull(grossProfit, "grossProfit must not be null");
        Objects.requireNonNull(netProfit, "netProfit must not be null");
        trialBalanceLines = trialBalanceLines == null ? List.of() : List.copyOf(trialBalanceLines);
        if (ledgerBalances == null) {
            ledgerBalances = deriveLedgerBalances(trialBalanceLines);
        } else {
            Map<String, LedgerBalanceSummary> orderedCopy = new LinkedHashMap<>();
            for (Map.Entry<String, LedgerBalanceSummary> entry : ledgerBalances.entrySet()) {
                String key = Objects.requireNonNull(entry.getKey(), "ledgerBalances key must not be null");
                LedgerBalanceSummary val = Objects.requireNonNull(
                        entry.getValue(), "ledgerBalances value must not be null");
                orderedCopy.put(key, val);
            }
            ledgerBalances = Collections.unmodifiableMap(orderedCopy);
        }
    }

    /**
     * Backward-compatible 20-argument constructor preserving prior signature and automatically deriving
     * {@link #ledgerBalances()} from {@code trialBalanceLines}.
     */
    public ReconciliationSummary(
            int groupCount,
            int ledgerCount,
            int voucherTypeCount,
            int postedVoucherCount,
            int deletedVoucherCount,
            int cancelledVoucherCount,
            int optionalVoucherCount,
            BigDecimal grossDebitTurnover,
            BigDecimal grossCreditTurnover,
            BigDecimal netTrialBalanceDebit,
            BigDecimal netTrialBalanceCredit,
            BigDecimal topGroupTrialBalanceDebit,
            BigDecimal topGroupTrialBalanceCredit,
            BigDecimal closingStockValue,
            BigDecimal grossProfit,
            BigDecimal netProfit,
            boolean shadowCommitVerified,
            boolean voucherDoubleEntryBalanced,
            boolean trialBalanceReconciled,
            List<TrialBalanceLine> trialBalanceLines) {
        this(
                groupCount,
                ledgerCount,
                voucherTypeCount,
                postedVoucherCount,
                deletedVoucherCount,
                cancelledVoucherCount,
                optionalVoucherCount,
                grossDebitTurnover,
                grossCreditTurnover,
                netTrialBalanceDebit,
                netTrialBalanceCredit,
                topGroupTrialBalanceDebit,
                topGroupTrialBalanceCredit,
                closingStockValue,
                grossProfit,
                netProfit,
                shadowCommitVerified,
                voucherDoubleEntryBalanced,
                trialBalanceReconciled,
                trialBalanceLines,
                deriveLedgerBalances(trialBalanceLines));
    }

    private static Map<String, LedgerBalanceSummary> deriveLedgerBalances(List<TrialBalanceLine> lines) {
        if (lines == null || lines.isEmpty()) {
            return Map.of();
        }
        Map<String, LedgerBalanceSummary> derived = new LinkedHashMap<>();
        for (TrialBalanceLine line : lines) {
            BigDecimal openingSigned = line.openingBalanceSigned();
            BigDecimal openingDebit = openingSigned.signum() < 0 ? openingSigned.negate() : ZERO_2DP;
            BigDecimal openingCredit = openingSigned.signum() > 0 ? openingSigned : ZERO_2DP;
            derived.put(
                    line.ledgerName(),
                    new LedgerBalanceSummary(
                            line.ledgerName(),
                            line.parentGroupName(),
                            openingDebit,
                            openingCredit,
                            line.debitTurnover(),
                            line.creditTurnover(),
                            line.closingDebit(),
                            line.closingCredit()));
        }
        return Collections.unmodifiableMap(derived);
    }
}
