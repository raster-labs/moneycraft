package com.raster.moneycraft.desktop.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/**
 * Side-by-side Comparative Column modal ({@code report.addColumn}, {@code Alt+C} / {@code Alt+A},
 * {@code GAP-W4-SWG-005}, {@code KEY-INV-023..024}).
 */
public final class ComparativeColumnDialog extends JPanel {

    public record ColumnSpec(
        String label,
        LocalDate fromDate,
        LocalDate toDate,
        String valuationMethodOverride,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale
    ) {
        public ColumnSpec {
            roundingScale = roundingScale == null || roundingScale.isBlank() ? "UNITS" : roundingScale;
        }

        public ColumnSpec(
            String label,
            LocalDate fromDate,
            LocalDate toDate,
            String valuationMethodOverride,
            boolean includeOptional
        ) {
            this(label, fromDate, toDate, valuationMethodOverride, includeOptional, false, "UNITS");
        }
    }

    private final JTextField labelField;
    private final JTextField fromDateField;
    private final JTextField toDateField;
    private final JComboBox<String> valuationCombo;
    private final JCheckBox includeOptionalCheckBox;
    private final JCheckBox includePostDatedCheckBox;
    private final JComboBox<String> roundingScaleCombo;
    private final JLabel errorLabel;

    public ComparativeColumnDialog(BrandSwingTheme theme, ColumnSpec seed) {
        super(new BorderLayout(8, 8));
        Objects.requireNonNull(theme, "theme must not be null");
        LocalDate defFrom = seed != null && seed.fromDate() != null ? seed.fromDate() : LocalDate.of(2026, 4, 1);
        LocalDate defTo = seed != null && seed.toDate() != null ? seed.toDate() : LocalDate.of(2026, 6, 30);
        String defLabel = seed != null && seed.label() != null && !seed.label().isBlank()
            ? seed.label()
            : "Comparative Period";

        setBackground(BrandSwingTheme.WHITE);
        setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        setPreferredSize(new Dimension(520, 300));

        this.labelField = new JTextField(defLabel, 20);
        this.labelField.setFont(theme.bodyFont(13));

        this.fromDateField = new JTextField(defFrom.toString(), 12);
        this.fromDateField.setFont(theme.identifierMonoFont(13));

        this.toDateField = new JTextField(defTo.toString(), 12);
        this.toDateField.setFont(theme.identifierMonoFont(13));

        this.valuationCombo = new JComboBox<>(ReportBasisOfValuesDialog.VALUATION_METHODS);
        this.valuationCombo.setFont(theme.bodyFont(13));
        if (seed != null && seed.valuationMethodOverride() != null && !seed.valuationMethodOverride().isBlank()) {
            this.valuationCombo.setSelectedItem(seed.valuationMethodOverride());
        } else {
            this.valuationCombo.setSelectedItem("DEFAULT");
        }

        this.includeOptionalCheckBox = new JCheckBox(
            "Include Optional Vouchers",
            seed != null && seed.includeOptional()
        );
        this.includeOptionalCheckBox.setBackground(BrandSwingTheme.WHITE);

        this.includePostDatedCheckBox = new JCheckBox(
            "Include Post-Dated Vouchers",
            seed != null && seed.includePostDated()
        );
        this.includePostDatedCheckBox.setBackground(BrandSwingTheme.WHITE);

        this.roundingScaleCombo = new JComboBox<>(ReportBasisOfValuesDialog.ROUNDING_SCALE_OPTIONS);
        this.roundingScaleCombo.setFont(theme.bodyFont(13));
        this.roundingScaleCombo.setSelectedItem(
            seed != null && seed.roundingScale() != null ? seed.roundingScale() : "UNITS"
        );

        JPanel grid = new JPanel(new GridLayout(7, 2, 8, 6));
        grid.setBackground(BrandSwingTheme.WHITE);
        grid.add(new JLabel("Column Title:"));
        grid.add(labelField);
        grid.add(new JLabel("From Date (YYYY-MM-DD):"));
        grid.add(fromDateField);
        grid.add(new JLabel("To Date (YYYY-MM-DD):"));
        grid.add(toDateField);
        grid.add(new JLabel("Rounding Scale:"));
        grid.add(roundingScaleCombo);
        grid.add(new JLabel("Valuation Override (Inventory):"));
        grid.add(valuationCombo);
        grid.add(new JLabel("Optional Vouchers:"));
        grid.add(includeOptionalCheckBox);
        grid.add(new JLabel("Post-Dated Vouchers:"));
        grid.add(includePostDatedCheckBox);
        add(grid, BorderLayout.CENTER);

        this.errorLabel = new JLabel(" ");
        this.errorLabel.setFont(theme.bodyFont(12));
        this.errorLabel.setForeground(BrandSwingTheme.ERROR);
        add(errorLabel, BorderLayout.SOUTH);
    }

    public ColumnSpec validateAndBuild() {
        errorLabel.setText(" ");
        LocalDate from;
        LocalDate to;
        try {
            from = LocalDate.parse(fromDateField.getText().trim());
            to = LocalDate.parse(toDateField.getText().trim());
        } catch (DateTimeParseException ex) {
            errorLabel.setText("Invalid From/To date (use YYYY-MM-DD).");
            return null;
        }
        if (to.isBefore(from)) {
            errorLabel.setText("To Date cannot precede From Date.");
            return null;
        }
        String rawVal = String.valueOf(valuationCombo.getSelectedItem());
        String valOverride = "DEFAULT".equals(rawVal) ? null : rawVal;
        String title = labelField.getText() == null ? "" : labelField.getText().trim();
        if (title.isEmpty()) {
            title = valOverride != null ? valOverride : (from + ".." + to);
        }
        return new ColumnSpec(
            title,
            from,
            to,
            valOverride,
            includeOptionalCheckBox.isSelected(),
            includePostDatedCheckBox.isSelected(),
            String.valueOf(roundingScaleCombo.getSelectedItem())
        );
    }

    public JTextField labelField() {
        return labelField;
    }

    public JTextField fromDateField() {
        return fromDateField;
    }

    public JTextField toDateField() {
        return toDateField;
    }

    public JComboBox<String> valuationCombo() {
        return valuationCombo;
    }

    public JCheckBox includeOptionalCheckBox() {
        return includeOptionalCheckBox;
    }

    public JCheckBox includePostDatedCheckBox() {
        return includePostDatedCheckBox;
    }

    public JComboBox<String> roundingScaleCombo() {
        return roundingScaleCombo;
    }
}
