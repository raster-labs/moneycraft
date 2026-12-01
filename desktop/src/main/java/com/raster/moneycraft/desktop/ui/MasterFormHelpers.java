package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.ApiProblemException;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.Insets;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletionException;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Shared exact-decimal parsing, date parsing, entity-type resolution, and GridBag layout helpers
 * for Swing Master workbenches and secondary master modals (GAP-W2-SWG-001, GAP-W2-SWG-003).
 */
final class MasterFormHelpers {

    private static final List<DateTimeFormatter> ACCEPTED_DATE_FORMATS = List.of(
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("d-M-yyyy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("d-MMM-yyyy", Locale.ENGLISH)
    );

    private MasterFormHelpers() {
    }

    static BigDecimal parseDecimalStrict(String raw, BigDecimal defaultIfBlank, String fieldLabel) {
        if (raw == null || raw.isBlank()) {
            return defaultIfBlank;
        }
        String cleaned = raw.replace(",", "").replace("\u20B9", "").trim();
        if (cleaned.isEmpty()) {
            return defaultIfBlank;
        }
        try {
            return new BigDecimal(cleaned);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid numeric value for " + fieldLabel + ": '" + raw.trim() + "'");
        }
    }

    static int parseIntStrict(String raw, int defaultIfBlank, int min, int max, String fieldLabel) {
        if (raw == null || raw.isBlank()) {
            return defaultIfBlank;
        }
        try {
            int val = Integer.parseInt(raw.trim());
            if (val < min || val > max) {
                throw new IllegalArgumentException(
                    fieldLabel + " must be between " + min + " and " + max + " (got " + val + ")"
                );
            }
            return val;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid integer value for " + fieldLabel + ": '" + raw.trim() + "'");
        }
    }

    static long parseLongStrict(String raw, long defaultIfBlank, long min, String fieldLabel) {
        if (raw == null || raw.isBlank()) {
            return defaultIfBlank;
        }
        try {
            long val = Long.parseLong(raw.trim());
            if (val < min) {
                throw new IllegalArgumentException(fieldLabel + " must be >= " + min);
            }
            return val;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid integer value for " + fieldLabel + ": '" + raw.trim() + "'");
        }
    }

    static LocalDate parseOptionalDate(String raw, LocalDate defaultIfBlank, String fieldLabel) {
        if (raw == null || raw.isBlank()) {
            return defaultIfBlank;
        }
        String trimmed = raw.trim();
        for (DateTimeFormatter fmt : ACCEPTED_DATE_FORMATS) {
            try {
                return LocalDate.parse(trimmed, fmt);
            } catch (DateTimeParseException ignored) {
                // Try next accepted date format
            }
        }
        throw new IllegalArgumentException(
            "Invalid date for " + fieldLabel + ": '" + trimmed + "' (use YYYY-MM-DD or DD-MM-YYYY)"
        );
    }

    static String blankToNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim();
    }

    static String nonNull(String raw) {
        return raw == null ? "" : raw;
    }

    static String decimalText(BigDecimal val) {
        return val == null ? "0.00" : val.toPlainString();
    }

    static String optionalDecimalText(BigDecimal val) {
        return val == null ? "" : val.toPlainString();
    }

    static String extractErrorMessage(Throwable err) {
        if (err == null) {
            return "Unexpected error";
        }
        Throwable cause = err instanceof CompletionException && err.getCause() != null ? err.getCause() : err;
        if (cause instanceof ApiProblemException prob) {
            String code = prob.errorCode() != null && !prob.errorCode().isBlank()
                ? prob.errorCode()
                : ("HTTP-" + prob.statusCode());
            String detail = prob.detail() != null && !prob.detail().isBlank() ? prob.detail() : prob.title();
            return code + " (" + prob.statusCode() + "): " + detail;
        }
        return cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
    }

    static String editLogEntityTypeForRoute(String canonicalRoute) {
        if (canonicalRoute == null) {
            return "LEDGER";
        }
        return switch (canonicalRoute) {
            case "MASTER:GROUP" -> "ACCOUNT_GROUP";
            case "MASTER:LEDGER" -> "LEDGER";
            case "MASTER:CURRENCY", "MASTER:FOREX_RATES" -> "CURRENCY";
            case "MASTER:COST_CATEGORY" -> "COST_CATEGORY";
            case "MASTER:COST_CENTRE" -> "COST_CENTRE";
            case "MASTER:VOUCHER_TYPE" -> "VOUCHER_TYPE";
            case "MASTER:STOCK_GROUP" -> "STOCK_GROUP";
            case "MASTER:STOCK_CATEGORY" -> "STOCK_CATEGORY";
            case "MASTER:STOCK_ITEM" -> "STOCK_ITEM";
            case "MASTER:UOM" -> "UOM";
            case "MASTER:GODOWN" -> "GODOWN";
            case "MASTER:PRICE_LIST" -> "PRICE_LIST";
            case "MASTER:BOM" -> "BOM";
            case "STATUTORY:GST_REGISTRATIONS", "STATUTORY:GST_DETAILS", "STATUTORY:COMPANY_PAN_CIN" ->
                "GST_REGISTRATION";
            case "STATUTORY:TDS_NATURE" -> "TDS_NATURE";
            default -> "LEDGER";
        };
    }

    static SecondaryMasterModalPanel.MasterKind masterKindForRoute(String canonicalRoute) {
        if (canonicalRoute == null) {
            return SecondaryMasterModalPanel.MasterKind.LEDGER;
        }
        return switch (canonicalRoute) {
            case "MASTER:GROUP" -> SecondaryMasterModalPanel.MasterKind.ACCOUNT_GROUP;
            case "MASTER:LEDGER" -> SecondaryMasterModalPanel.MasterKind.LEDGER;
            case "MASTER:CURRENCY", "MASTER:FOREX_RATES" -> SecondaryMasterModalPanel.MasterKind.CURRENCY;
            case "MASTER:COST_CATEGORY" -> SecondaryMasterModalPanel.MasterKind.COST_CATEGORY;
            case "MASTER:COST_CENTRE" -> SecondaryMasterModalPanel.MasterKind.COST_CENTRE;
            case "MASTER:VOUCHER_TYPE" -> SecondaryMasterModalPanel.MasterKind.VOUCHER_TYPE;
            case "MASTER:STOCK_GROUP" -> SecondaryMasterModalPanel.MasterKind.STOCK_GROUP;
            case "MASTER:STOCK_CATEGORY" -> SecondaryMasterModalPanel.MasterKind.STOCK_CATEGORY;
            case "MASTER:STOCK_ITEM" -> SecondaryMasterModalPanel.MasterKind.STOCK_ITEM;
            case "MASTER:UOM" -> SecondaryMasterModalPanel.MasterKind.UOM;
            case "MASTER:GODOWN" -> SecondaryMasterModalPanel.MasterKind.GODOWN;
            default -> SecondaryMasterModalPanel.MasterKind.LEDGER;
        };
    }

    static void addPair(JPanel panel, int row, int colPair, String label, JComponent field) {
        GridBagConstraints lc = new GridBagConstraints();
        lc.gridx = colPair * 2;
        lc.gridy = row;
        lc.anchor = GridBagConstraints.WEST;
        lc.insets = new Insets(2, 4, 2, 4);
        panel.add(new JLabel(label), lc);

        GridBagConstraints fc = new GridBagConstraints();
        fc.gridx = colPair * 2 + 1;
        fc.gridy = row;
        fc.weightx = 1.0;
        fc.fill = GridBagConstraints.HORIZONTAL;
        fc.insets = new Insets(2, 0, 2, 8);
        panel.add(field, fc);
    }

    static JPanel rowFlow(JComponent... components) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        p.setOpaque(false);
        for (JComponent c : components) {
            p.add(c);
        }
        return p;
    }
}
