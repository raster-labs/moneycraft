package com.raster.moneycraft.banking.service;

import com.raster.moneycraft.banking.dto.BankingDtos;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import java.math.BigDecimal;
import org.springframework.http.HttpStatus;

/**
 * Exact integer currency denomination + BigDecimal coins calculator for Indian Cash Deposit Slips
 * matching V017 mc_cash_deposit_slip CHECK constraints (W7-SRV-007).
 */
public final class CashDepositDenominationCalculator {

    private static final BigDecimal D2000 = new BigDecimal("2000");
    private static final BigDecimal D500 = new BigDecimal("500");
    private static final BigDecimal D200 = new BigDecimal("200");
    private static final BigDecimal D100 = new BigDecimal("100");
    private static final BigDecimal D50 = new BigDecimal("50");
    private static final BigDecimal D20 = new BigDecimal("20");
    private static final BigDecimal D10 = new BigDecimal("10");
    private static final BigDecimal D5 = new BigDecimal("5");
    private static final BigDecimal D2 = new BigDecimal("2");

    private CashDepositDenominationCalculator() {
    }

    public static ValidatedDenominations validateAndSum(
        BankingDtos.UpsertCashDepositSlipRequest req,
        int currencyScale
    ) {
        if (req == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-DENOM-REQUIRED",
                "Denomination Breakdown Required",
                "Cash deposit slip denomination payload is required."
            );
        }
        int d2000 = requireNonNegative(req.denom2000(), "denom2000");
        int d500 = requireNonNegative(req.denom500(), "denom500");
        int d200 = requireNonNegative(req.denom200(), "denom200");
        int d100 = requireNonNegative(req.denom100(), "denom100");
        int d50 = requireNonNegative(req.denom50(), "denom50");
        int d20 = requireNonNegative(req.denom20(), "denom20");
        int d10 = requireNonNegative(req.denom10(), "denom10");
        int d5 = requireNonNegative(req.denom5(), "denom5");
        int d2 = requireNonNegative(req.denom2(), "denom2");
        int d1 = requireNonNegative(req.denom1(), "denom1");

        BigDecimal coins = BigDecimal.ZERO;
        if (req.coinsAmount() != null && !req.coinsAmount().isBlank()) {
            coins = ExactMoneyValidator.parseAndValidateExactScale(
                req.coinsAmount(), currencyScale, "coinsAmount"
            );
            if (coins.signum() < 0) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-BNK-DENOM-NEGATIVE",
                    "Negative Coins Amount Forbidden",
                    "Field 'coinsAmount' must be >= 0."
                );
            }
        }

        BigDecimal total = computeExactTotal(d2000, d500, d200, d100, d50, d20, d10, d5, d2, d1, coins);
        return new ValidatedDenominations(d2000, d500, d200, d100, d50, d20, d10, d5, d2, d1, coins, total);
    }

    public static BigDecimal computeExactTotal(
        int d2000,
        int d500,
        int d200,
        int d100,
        int d50,
        int d20,
        int d10,
        int d5,
        int d2,
        int d1,
        BigDecimal coinsAmount
    ) {
        BigDecimal coins = coinsAmount != null ? coinsAmount : BigDecimal.ZERO;
        return D2000.multiply(BigDecimal.valueOf(d2000))
            .add(D500.multiply(BigDecimal.valueOf(d500)))
            .add(D200.multiply(BigDecimal.valueOf(d200)))
            .add(D100.multiply(BigDecimal.valueOf(d100)))
            .add(D50.multiply(BigDecimal.valueOf(d50)))
            .add(D20.multiply(BigDecimal.valueOf(d20)))
            .add(D10.multiply(BigDecimal.valueOf(d10)))
            .add(D5.multiply(BigDecimal.valueOf(d5)))
            .add(D2.multiply(BigDecimal.valueOf(d2)))
            .add(BigDecimal.valueOf(d1))
            .add(coins);
    }

    public static void assertMatchesVoucherCashAmount(
        BigDecimal denominationTotal,
        BigDecimal voucherCashAmount,
        int currencyScale
    ) {
        if (denominationTotal.compareTo(voucherCashAmount) != 0) {
            BigDecimal variance = voucherCashAmount.subtract(denominationTotal);
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-DENOM-TOTAL-MISMATCH",
                "Cash Denomination Total Mismatch",
                "Denomination total \u20B9 "
                    + ExactMoneyValidator.formatExactScale(denominationTotal, currencyScale)
                    + " does not match cash deposit voucher amount \u20B9 "
                    + ExactMoneyValidator.formatExactScale(voucherCashAmount, currencyScale)
                    + " (variance \u20B9 "
                    + ExactMoneyValidator.formatExactScale(variance, currencyScale) + ")."
            );
        }
    }

    private static int requireNonNegative(Integer value, String fieldName) {
        if (value == null) {
            return 0;
        }
        if (value < 0) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-DENOM-NEGATIVE",
                "Negative Denomination Count Forbidden",
                "Denomination field '" + fieldName + "' must be >= 0 (got " + value + ")."
            );
        }
        return value;
    }

    public record ValidatedDenominations(
        int denom2000,
        int denom500,
        int denom200,
        int denom100,
        int denom50,
        int denom20,
        int denom10,
        int denom5,
        int denom2,
        int denom1,
        BigDecimal coinsAmount,
        BigDecimal totalAmount
    ) {
    }
}
