package com.raster.moneycraft.print.service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

/**
 * Exact BigDecimal / BigInteger Indian Numbering System converter (Crores, Lakhs, Thousands,
 * Hundreds, Paise) for statutory Tax Invoices, Purchase Orders, and Accounting Vouchers.
 * Zero binary floating-point types.
 */
public final class IndianAmountInWords {

    private static final String[] BELOW_TWENTY = {
        "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
        "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
        "Seventeen", "Eighteen", "Nineteen"
    };

    private static final String[] TENS = {
        "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"
    };

    private static final BigInteger CRORE = BigInteger.valueOf(10_000_000L);
    private static final BigInteger LAKH = BigInteger.valueOf(100_000L);
    private static final BigInteger THOUSAND = BigInteger.valueOf(1_000L);
    private static final BigInteger HUNDRED = BigInteger.valueOf(100L);

    private IndianAmountInWords() {
    }

    public static String toIndianRupees(String rawAmount) {
        if (rawAmount == null || rawAmount.isBlank()) {
            return "INR Zero Only";
        }
        return toWords(new BigDecimal(rawAmount.trim()), "INR", "Paise");
    }

    public static String toWords(BigDecimal amount, String currencyPrefix, String subUnitName) {
        BigDecimal safe = amount == null ? BigDecimal.ZERO : amount.abs().setScale(2, RoundingMode.HALF_UP);
        BigInteger rupees = safe.toBigInteger();
        int paise = safe.remainder(BigDecimal.ONE).movePointRight(2).intValueExact();

        String prefix = currencyPrefix == null || currencyPrefix.isBlank() ? "INR" : currencyPrefix.trim();
        String subUnit = subUnitName == null || subUnitName.isBlank() ? "Paise" : subUnitName.trim();

        String rupeeWords = rupees.signum() == 0 ? "Zero" : convertIntegerIndian(rupees);
        if (paise == 0) {
            return prefix + " " + rupeeWords + " Only";
        }
        return prefix + " " + rupeeWords + " and " + convertBelowThousand(paise) + " " + subUnit + " Only";
    }

    private static String convertIntegerIndian(BigInteger n) {
        StringBuilder sb = new StringBuilder();
        BigInteger rem = n;

        BigInteger[] croreDiv = rem.divideAndRemainder(CRORE);
        if (croreDiv[0].signum() > 0) {
            sb.append(convertIntegerIndian(croreDiv[0])).append(" Crore");
            rem = croreDiv[1];
        }

        BigInteger[] lakhDiv = rem.divideAndRemainder(LAKH);
        if (lakhDiv[0].signum() > 0) {
            appendSpace(sb).append(convertBelowThousand(lakhDiv[0].intValueExact())).append(" Lakh");
            rem = lakhDiv[1];
        }

        BigInteger[] thousandDiv = rem.divideAndRemainder(THOUSAND);
        if (thousandDiv[0].signum() > 0) {
            appendSpace(sb).append(convertBelowThousand(thousandDiv[0].intValueExact())).append(" Thousand");
            rem = thousandDiv[1];
        }

        if (rem.signum() > 0) {
            appendSpace(sb).append(convertBelowThousand(rem.intValueExact()));
        }
        return sb.toString();
    }

    private static String convertBelowThousand(int n) {
        StringBuilder sb = new StringBuilder();
        int rem = n;
        if (rem >= 100) {
            sb.append(BELOW_TWENTY[rem / 100]).append(" Hundred");
            rem = rem % 100;
        }
        if (rem > 0) {
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            if (rem < 20) {
                sb.append(BELOW_TWENTY[rem]);
            } else {
                sb.append(TENS[rem / 10]);
                if (rem % 10 > 0) {
                    sb.append('-').append(BELOW_TWENTY[rem % 10]);
                }
            }
        }
        return sb.toString();
    }

    private static StringBuilder appendSpace(StringBuilder sb) {
        if (!sb.isEmpty()) {
            sb.append(' ');
        }
        return sb;
    }
}
