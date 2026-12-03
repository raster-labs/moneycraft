package com.raster.moneycraft.desktop.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/**
 * Configurable Ageing Methods &amp; Custom Buckets dialog ({@code ageing.buckets}, {@code F6} on
 * Outstandings / Ageing Analysis, {@code GAP-W5-SWG-002}, {@code GAP-W5-SWG-005}).
 */
public final class AgeingBucketsDialog extends JPanel {

    public static final String[] AGEING_BY_OPTIONS = new String[]{"DUE_DATE", "BILL_DATE"};
    public static final String DEFAULT_BUCKETS = "0,30,60,90";

    public record AgeingConfig(
        String ageingBy,
        String buckets
    ) {
        public static AgeingConfig defaults() {
            return new AgeingConfig("DUE_DATE", DEFAULT_BUCKETS);
        }
    }

    private final JComboBox<String> ageingByCombo;
    private final JTextField bucketsField;
    private final JLabel errorLabel;

    public AgeingBucketsDialog(BrandSwingTheme theme, AgeingConfig current) {
        super(new BorderLayout(8, 8));
        Objects.requireNonNull(theme, "theme must not be null");
        AgeingConfig cfg = current == null ? AgeingConfig.defaults() : current;

        setBackground(BrandSwingTheme.WHITE);
        setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        setPreferredSize(new Dimension(480, 190));

        this.ageingByCombo = new JComboBox<>(AGEING_BY_OPTIONS);
        this.ageingByCombo.setFont(theme.bodyFont(13));
        this.ageingByCombo.setSelectedItem(cfg.ageingBy() == null ? "DUE_DATE" : cfg.ageingBy());

        this.bucketsField = new JTextField(
            cfg.buckets() == null || cfg.buckets().isBlank() ? DEFAULT_BUCKETS : cfg.buckets(),
            20
        );
        this.bucketsField.setFont(theme.identifierMonoFont(13));

        JPanel grid = new JPanel(new GridLayout(3, 2, 8, 6));
        grid.setBackground(BrandSwingTheme.WHITE);
        grid.add(new JLabel("Ageing Basis:"));
        grid.add(ageingByCombo);
        grid.add(new JLabel("Day Boundaries (comma-separated):"));
        grid.add(bucketsField);
        grid.add(new JLabel("Example:"));
        grid.add(new JLabel("0,15,45,90  (creates 0-15, 16-45, 46-90, >90)"));
        add(grid, BorderLayout.CENTER);

        this.errorLabel = new JLabel(" ");
        this.errorLabel.setFont(theme.bodyFont(12));
        this.errorLabel.setForeground(BrandSwingTheme.ERROR);
        add(errorLabel, BorderLayout.SOUTH);
    }

    public void resetToDefaults() {
        ageingByCombo.setSelectedItem("DUE_DATE");
        bucketsField.setText(DEFAULT_BUCKETS);
        errorLabel.setText(" ");
    }

    public AgeingConfig validateAndBuild() {
        errorLabel.setText(" ");
        String raw = bucketsField.getText() == null ? "" : bucketsField.getText().trim();
        if (raw.isEmpty()) {
            errorLabel.setText("Enter at least two ascending non-negative integer boundaries (e.g. 0,30,60,90).");
            return null;
        }
        String[] parts = raw.split(",");
        if (parts.length < 2) {
            errorLabel.setText("Enter at least two ascending boundaries (e.g. 0,15,45,90).");
            return null;
        }
        long prev = -1L;
        StringBuilder normalized = new StringBuilder();
        for (String part : parts) {
            String token = part.trim();
            long val;
            try {
                val = Long.parseLong(token);
            } catch (NumberFormatException ex) {
                errorLabel.setText("Invalid boundary integer: '" + token + "'.");
                return null;
            }
            if (val < 0L || val <= prev) {
                errorLabel.setText("Boundaries must be strictly ascending non-negative integers.");
                return null;
            }
            if (!normalized.isEmpty()) {
                normalized.append(',');
            }
            normalized.append(val);
            prev = val;
        }
        return new AgeingConfig(String.valueOf(ageingByCombo.getSelectedItem()), normalized.toString());
    }

    public JComboBox<String> ageingByCombo() {
        return ageingByCombo;
    }

    public JTextField bucketsField() {
        return bucketsField;
    }
}
