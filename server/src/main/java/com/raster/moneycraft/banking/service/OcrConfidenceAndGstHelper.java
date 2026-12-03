package com.raster.moneycraft.banking.service;

import com.raster.moneycraft.banking.dto.BankingDtos;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;

/**
 * Deterministic local OCR confidence scoring, GSTIN Mod-36 checksum verification,
 * and exact BigDecimal tax/taxable/total reconciliation helper (W7-SRV-010).
 */
public final class OcrConfidenceAndGstHelper {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    private OcrConfidenceAndGstHelper() {
    }

    public static boolean isGstinChecksumValid(String rawGstin) {
        if (rawGstin == null || rawGstin.isBlank()) {
            return true;
        }
        try {
            ExactMoneyValidator.validateGstin(rawGstin.trim().toUpperCase(Locale.ROOT), null);
            return true;
        } catch (MoneyCraftException ex) {
            return false;
        }
    }

    public static BigDecimal computeDeterministicConfidence(
        String supplierName,
        String supplierGstin,
        String invoiceNo,
        LocalDate invoiceDate,
        BigDecimal totalAmount,
        BigDecimal taxAmount,
        BigDecimal taxableAmount,
        List<BankingDtos.OcrLineItemDto> lineItems,
        String explicitConfidencePct
    ) {
        if (explicitConfidencePct != null && !explicitConfidencePct.isBlank()) {
            BigDecimal parsed = ExactMoneyValidator.parseAndValidateBoundedDecimal(
                explicitConfidencePct, 2, BigDecimal.ZERO, HUNDRED, false, "confidencePct"
            );
            return parsed.setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal score = new BigDecimal("20.00");
        if (supplierName != null && !supplierName.isBlank()) {
            score = score.add(new BigDecimal("18.00"));
        }
        if (supplierGstin != null && !supplierGstin.isBlank()) {
            score = score.add(isGstinChecksumValid(supplierGstin)
                ? new BigDecimal("16.00")
                : new BigDecimal("4.00"));
        }
        if (invoiceNo != null && !invoiceNo.isBlank()) {
            score = score.add(new BigDecimal("16.00"));
        }
        if (invoiceDate != null) {
            score = score.add(new BigDecimal("10.00"));
        }
        if (totalAmount != null && totalAmount.signum() > 0) {
            score = score.add(new BigDecimal("10.00"));
        }
        if (totalAmount != null && taxableAmount != null && taxAmount != null
            && taxableAmount.add(taxAmount).compareTo(totalAmount) == 0 && totalAmount.signum() > 0) {
            score = score.add(new BigDecimal("5.00"));
        }
        if (lineItems != null && !lineItems.isEmpty()) {
            score = score.add(new BigDecimal("5.00"));
        }
        if (score.compareTo(HUNDRED) > 0) {
            score = HUNDRED;
        }
        return score.setScale(2, RoundingMode.HALF_UP);
    }

    public static ResolvedOcrAmounts validateAndResolveAmounts(
        String rawTaxable,
        String rawTax,
        String rawCgst,
        String rawSgst,
        String rawIgst,
        String rawCess,
        String rawTotal,
        int scale
    ) {
        BigDecimal cgst = parseNonNegativeOptional(rawCgst, scale, "cgstAmount");
        BigDecimal sgst = parseNonNegativeOptional(rawSgst, scale, "sgstAmount");
        BigDecimal igst = parseNonNegativeOptional(rawIgst, scale, "igstAmount");
        BigDecimal cess = parseNonNegativeOptional(rawCess, scale, "cessAmount");
        BigDecimal gstHeadSum = cgst.add(sgst).add(igst).add(cess);

        boolean hasTax = rawTax != null && !rawTax.isBlank();
        boolean hasTaxable = rawTaxable != null && !rawTaxable.isBlank();
        boolean hasTotal = rawTotal != null && !rawTotal.isBlank();

        BigDecimal tax = hasTax
            ? ExactMoneyValidator.parseAndValidateExactScale(rawTax, scale, "taxAmount")
            : gstHeadSum;
        if (tax.signum() < 0) {
            throw amountMismatch("taxAmount must be >= 0.");
        }
        if (gstHeadSum.signum() > 0 && hasTax && tax.compareTo(gstHeadSum) != 0) {
            throw amountMismatch(
                "taxAmount (" + ExactMoneyValidator.formatExactScale(tax, scale)
                    + ") does not equal CGST+SGST+IGST+Cess ("
                    + ExactMoneyValidator.formatExactScale(gstHeadSum, scale) + ")."
            );
        }

        BigDecimal total = hasTotal
            ? ExactMoneyValidator.parseAndValidateExactScale(rawTotal, scale, "totalAmount")
            : BigDecimal.ZERO;
        BigDecimal taxable = hasTaxable
            ? ExactMoneyValidator.parseAndValidateExactScale(rawTaxable, scale, "taxableAmount")
            : total.subtract(tax).max(BigDecimal.ZERO);

        if (!hasTotal && hasTaxable) {
            total = taxable.add(tax);
        }
        if (hasTaxable && hasTotal && taxable.add(tax).compareTo(total) != 0) {
            throw amountMismatch(
                "taxableAmount (" + ExactMoneyValidator.formatExactScale(taxable, scale)
                    + ") + taxAmount (" + ExactMoneyValidator.formatExactScale(tax, scale)
                    + ") does not equal totalAmount ("
                    + ExactMoneyValidator.formatExactScale(total, scale) + ")."
            );
        }
        if (total.signum() < 0 || taxable.signum() < 0) {
            throw amountMismatch("OCR monetary amounts must be >= 0.");
        }

        return new ResolvedOcrAmounts(taxable, tax, cgst, sgst, igst, cess, total);
    }

    public static List<BankingDtos.OcrLineItemDto> sanitizeLineItems(
        List<BankingDtos.OcrLineItemDto> items,
        int scale
    ) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        List<BankingDtos.OcrLineItemDto> out = new ArrayList<>(items.size());
        for (BankingDtos.OcrLineItemDto item : items) {
            if (item == null) {
                continue;
            }
            String desc = item.description() != null ? item.description().trim() : "";
            String hsn = item.hsnSacCode() != null ? item.hsnSacCode().trim() : null;
            String qty = formatOptionalNonNeg(item.quantity(), 6, "lineItems.quantity");
            String rate = formatOptionalNonNeg(item.rate(), scale, "lineItems.rate");
            String taxable = formatOptionalNonNeg(item.taxableValue(), scale, "lineItems.taxableValue");
            String gstRate = formatOptionalNonNeg(item.gstRatePct(), 2, "lineItems.gstRatePct");
            String taxAmt = formatOptionalNonNeg(item.taxAmount(), scale, "lineItems.taxAmount");
            out.add(new BankingDtos.OcrLineItemDto(desc, hsn, qty, rate, taxable, gstRate, taxAmt));
        }
        return List.copyOf(out);
    }

    private static BigDecimal parseNonNegativeOptional(String raw, int scale, String field) {
        if (raw == null || raw.isBlank()) {
            return BigDecimal.ZERO;
        }
        BigDecimal v = ExactMoneyValidator.parseAndValidateExactScale(raw, scale, field);
        if (v.signum() < 0) {
            throw amountMismatch(field + " must be >= 0.");
        }
        return v;
    }

    private static String formatOptionalNonNeg(String raw, int scale, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        BigDecimal v = ExactMoneyValidator.parseAndValidateBoundedDecimal(
            raw, scale, BigDecimal.ZERO, null, false, field
        );
        return ExactMoneyValidator.formatPlainDecimal(v);
    }

    private static MoneyCraftException amountMismatch(String detail) {
        return new MoneyCraftException(
            HttpStatus.UNPROCESSABLE_ENTITY,
            "MC-OCR-AMOUNT-MISMATCH",
            "OCR Invoice Amount Reconciliation Mismatch",
            detail
        );
    }

    public record ResolvedOcrAmounts(
        BigDecimal taxableAmount,
        BigDecimal taxAmount,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal igstAmount,
        BigDecimal cessAmount,
        BigDecimal totalAmount
    ) {
    }
}
