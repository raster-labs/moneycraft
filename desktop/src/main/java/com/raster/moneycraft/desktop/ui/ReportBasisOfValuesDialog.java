package com.raster.moneycraft.desktop.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/**
 * Inventory Report Basis of Values modal ({@code report.basisOfValues}, {@code Ctrl+B},
 * {@code GAP-W4-SWG-005}, {@code KEY-INV-022}).
 *
 * <p>Supports dynamic valuation method overrides (all 9 costing methods plus NRV/Market overrides),
 * {@code includeOptional}, {@code includeZero}, {@code showProfit}, {@code groupBy}, order status
 * filter, and batch expiry threshold days.
 */
public final class ReportBasisOfValuesDialog extends JPanel {

    public static final String[] VALUATION_METHODS = new String[]{
        "DEFAULT",
        "AVG_COST",
        "AVG_COST_MONTHLY",
        "FIFO",
        "FIFO_PERPETUAL",
        "LIFO_ANNUAL",
        "LIFO_PERPETUAL",
        "LAST_PURCHASE_COST",
        "STD_COST",
        "AT_ZERO_COST",
        "LOWER_OF_COST_OR_NRV",
        "MARK_TO_MARKET"
    };

    public static final String[] GROUP_BY_OPTIONS = new String[]{"GROUP", "ITEM", "CATEGORY"};
    public static final String[] ORDER_STATUS_OPTIONS = new String[]{"OPEN", "ALL", "OVERDUE", "PRECLOSED", "FULFILLED"};
    public static final String[] ROUNDING_SCALE_OPTIONS = new String[]{
        "UNITS", "ACTUAL", "HUNDREDS", "THOUSANDS", "LAKHS", "CRORES"
    };
    public static final String[] STATEMENT_FORMAT_OPTIONS = new String[]{"HORIZONTAL", "VERTICAL"};

    public record BasisConfig(
        String valuationMethodOverride,
        boolean includeOptional,
        boolean includeZero,
        boolean showProfit,
        String groupBy,
        String orderStatusFilter,
        int expiryThresholdDays,
        boolean includePostDated,
        String roundingScale,
        String statementFormat,
        boolean showOpeningBalances,
        boolean showTransactions,
        boolean showPercentages
    ) {
        public BasisConfig {
            roundingScale = roundingScale == null || roundingScale.isBlank() ? "UNITS" : roundingScale;
            statementFormat = statementFormat == null || statementFormat.isBlank() ? "HORIZONTAL" : statementFormat;
        }

        public BasisConfig(
            String valuationMethodOverride,
            boolean includeOptional,
            boolean includeZero,
            boolean showProfit,
            String groupBy,
            String orderStatusFilter,
            int expiryThresholdDays
        ) {
            this(
                valuationMethodOverride,
                includeOptional,
                includeZero,
                showProfit,
                groupBy,
                orderStatusFilter,
                expiryThresholdDays,
                false,
                "UNITS",
                "HORIZONTAL",
                true,
                true,
                false
            );
        }

        public static BasisConfig defaults() {
            return new BasisConfig(
                null, false, true, false, "GROUP", "OPEN", 30,
                false, "UNITS", "HORIZONTAL", true, true, false
            );
        }

        public BasisConfig withStatementFormat(String nextFormat) {
            return new BasisConfig(
                valuationMethodOverride, includeOptional, includeZero, showProfit, groupBy,
                orderStatusFilter, expiryThresholdDays, includePostDated, roundingScale,
                nextFormat, showOpeningBalances, showTransactions, showPercentages
            );
        }

        public BasisConfig withShowPercentages(boolean nextShowPercentages) {
            return new BasisConfig(
                valuationMethodOverride, includeOptional, includeZero, showProfit, groupBy,
                orderStatusFilter, expiryThresholdDays, includePostDated, roundingScale,
                statementFormat, showOpeningBalances, showTransactions, nextShowPercentages
            );
        }

        public BasisConfig withShowProfit(boolean nextShowProfit) {
            return new BasisConfig(
                valuationMethodOverride, includeOptional, includeZero, nextShowProfit, groupBy,
                orderStatusFilter, expiryThresholdDays, includePostDated, roundingScale,
                statementFormat, showOpeningBalances, showTransactions, showPercentages
            );
        }

        public BasisConfig withGroupBy(String nextGroupBy) {
            return new BasisConfig(
                valuationMethodOverride, includeOptional, includeZero, showProfit, nextGroupBy,
                orderStatusFilter, expiryThresholdDays, includePostDated, roundingScale,
                statementFormat, showOpeningBalances, showTransactions, showPercentages
            );
        }

        public BasisConfig withOrderStatusFilter(String nextStatus) {
            return new BasisConfig(
                valuationMethodOverride, includeOptional, includeZero, showProfit, groupBy,
                nextStatus, expiryThresholdDays, includePostDated, roundingScale,
                statementFormat, showOpeningBalances, showTransactions, showPercentages
            );
        }
    }

    private final JComboBox<String> valuationMethodCombo;
    private final JComboBox<String> groupByCombo;
    private final JComboBox<String> orderStatusCombo;
    private final JComboBox<String> roundingScaleCombo;
    private final JComboBox<String> statementFormatCombo;
    private final JCheckBox includeOptionalCheckBox;
    private final JCheckBox includePostDatedCheckBox;
    private final JCheckBox includeZeroCheckBox;
    private final JCheckBox showProfitCheckBox;
    private final JCheckBox showOpeningBalancesCheckBox;
    private final JCheckBox showTransactionsCheckBox;
    private final JCheckBox showPercentagesCheckBox;
    private final JTextField expiryThresholdField;
    private final JLabel errorLabel;

    public ReportBasisOfValuesDialog(BrandSwingTheme theme, BasisConfig current) {
        super(new BorderLayout(8, 8));
        Objects.requireNonNull(theme, "theme must not be null");
        BasisConfig cfg = current == null ? BasisConfig.defaults() : current;

        setBackground(BrandSwingTheme.WHITE);
        setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        setPreferredSize(new Dimension(580, 440));

        this.valuationMethodCombo = new JComboBox<>(VALUATION_METHODS);
        this.valuationMethodCombo.setFont(theme.bodyFont(13));
        this.valuationMethodCombo.setSelectedItem(
            cfg.valuationMethodOverride() == null || cfg.valuationMethodOverride().isBlank()
                ? "DEFAULT"
                : cfg.valuationMethodOverride()
        );

        this.groupByCombo = new JComboBox<>(GROUP_BY_OPTIONS);
        this.groupByCombo.setFont(theme.bodyFont(13));
        this.groupByCombo.setSelectedItem(cfg.groupBy() == null ? "GROUP" : cfg.groupBy());

        this.orderStatusCombo = new JComboBox<>(ORDER_STATUS_OPTIONS);
        this.orderStatusCombo.setFont(theme.bodyFont(13));
        this.orderStatusCombo.setSelectedItem(cfg.orderStatusFilter() == null ? "OPEN" : cfg.orderStatusFilter());

        this.roundingScaleCombo = new JComboBox<>(ROUNDING_SCALE_OPTIONS);
        this.roundingScaleCombo.setFont(theme.bodyFont(13));
        this.roundingScaleCombo.setSelectedItem(cfg.roundingScale() == null ? "UNITS" : cfg.roundingScale());

        this.statementFormatCombo = new JComboBox<>(STATEMENT_FORMAT_OPTIONS);
        this.statementFormatCombo.setFont(theme.bodyFont(13));
        this.statementFormatCombo.setSelectedItem(cfg.statementFormat() == null ? "HORIZONTAL" : cfg.statementFormat());

        this.includeOptionalCheckBox = new JCheckBox("Include Optional Vouchers", cfg.includeOptional());
        this.includeOptionalCheckBox.setBackground(BrandSwingTheme.WHITE);

        this.includePostDatedCheckBox = new JCheckBox("Include Post-Dated Vouchers", cfg.includePostDated());
        this.includePostDatedCheckBox.setBackground(BrandSwingTheme.WHITE);

        this.includeZeroCheckBox = new JCheckBox("Include Zero-Balance Items", cfg.includeZero());
        this.includeZeroCheckBox.setBackground(BrandSwingTheme.WHITE);

        this.showProfitCheckBox = new JCheckBox("Show Gross Profit (COGS / GP %)", cfg.showProfit());
        this.showProfitCheckBox.setBackground(BrandSwingTheme.WHITE);

        this.showOpeningBalancesCheckBox = new JCheckBox("Show Opening Balances (Dr / Cr)", cfg.showOpeningBalances());
        this.showOpeningBalancesCheckBox.setBackground(BrandSwingTheme.WHITE);

        this.showTransactionsCheckBox = new JCheckBox("Show Period Transactions (Dr / Cr)", cfg.showTransactions());
        this.showTransactionsCheckBox.setBackground(BrandSwingTheme.WHITE);

        this.showPercentagesCheckBox = new JCheckBox("Show % of Net Sales [F7]", cfg.showPercentages());
        this.showPercentagesCheckBox.setBackground(BrandSwingTheme.WHITE);

        this.expiryThresholdField = new JTextField(String.valueOf(Math.max(1, cfg.expiryThresholdDays())), 8);
        this.expiryThresholdField.setFont(theme.amountFont(13));

        JPanel grid = new JPanel(new GridLayout(13, 2, 8, 5));
        grid.setBackground(BrandSwingTheme.WHITE);
        grid.add(new JLabel("Rounding Scale Factor:"));
        grid.add(roundingScaleCombo);
        grid.add(new JLabel("Statement Layout Format [Ctrl+H]:"));
        grid.add(statementFormatCombo);
        grid.add(new JLabel("Optional Vouchers:"));
        grid.add(includeOptionalCheckBox);
        grid.add(new JLabel("Post-Dated Vouchers:"));
        grid.add(includePostDatedCheckBox);
        grid.add(new JLabel("Trial Balance Opening Columns:"));
        grid.add(showOpeningBalancesCheckBox);
        grid.add(new JLabel("Trial Balance Transactions Columns:"));
        grid.add(showTransactionsCheckBox);
        grid.add(new JLabel("P&L Percentages [F7]:"));
        grid.add(showPercentagesCheckBox);
        grid.add(new JLabel("Stock Valuation Method Override:"));
        grid.add(valuationMethodCombo);
        grid.add(new JLabel("Stock Summary Group By:"));
        grid.add(groupByCombo);
        grid.add(new JLabel("Order Outstandings Status Filter:"));
        grid.add(orderStatusCombo);
        grid.add(new JLabel("Batch Expiring Soon Threshold (Days):"));
        grid.add(expiryThresholdField);
        grid.add(new JLabel("Zero Balances:"));
        grid.add(includeZeroCheckBox);
        grid.add(new JLabel("Inventory Profitability Columns [F7]:"));
        grid.add(showProfitCheckBox);
        add(grid, BorderLayout.CENTER);

        this.errorLabel = new JLabel(" ");
        this.errorLabel.setFont(theme.bodyFont(12));
        this.errorLabel.setForeground(BrandSwingTheme.ERROR);
        add(errorLabel, BorderLayout.SOUTH);
    }

    public void resetToDefaults() {
        valuationMethodCombo.setSelectedItem("DEFAULT");
        groupByCombo.setSelectedItem("GROUP");
        orderStatusCombo.setSelectedItem("OPEN");
        roundingScaleCombo.setSelectedItem("UNITS");
        statementFormatCombo.setSelectedItem("HORIZONTAL");
        includeOptionalCheckBox.setSelected(false);
        includePostDatedCheckBox.setSelected(false);
        includeZeroCheckBox.setSelected(true);
        showProfitCheckBox.setSelected(false);
        showOpeningBalancesCheckBox.setSelected(true);
        showTransactionsCheckBox.setSelected(true);
        showPercentagesCheckBox.setSelected(false);
        expiryThresholdField.setText("30");
        errorLabel.setText(" ");
    }

    public BasisConfig validateAndBuild() {
        errorLabel.setText(" ");
        int threshold;
        try {
            threshold = Integer.parseInt(expiryThresholdField.getText().trim());
            if (threshold <= 0 || threshold > 3650) {
                errorLabel.setText("Expiry threshold days must be between 1 and 3650.");
                return null;
            }
        } catch (NumberFormatException ex) {
            errorLabel.setText("Expiry threshold days must be a valid integer.");
            return null;
        }
        String rawVal = String.valueOf(valuationMethodCombo.getSelectedItem());
        String valOverride = "DEFAULT".equals(rawVal) ? null : rawVal;
        return new BasisConfig(
            valOverride,
            includeOptionalCheckBox.isSelected(),
            includeZeroCheckBox.isSelected(),
            showProfitCheckBox.isSelected(),
            String.valueOf(groupByCombo.getSelectedItem()),
            String.valueOf(orderStatusCombo.getSelectedItem()),
            threshold,
            includePostDatedCheckBox.isSelected(),
            String.valueOf(roundingScaleCombo.getSelectedItem()),
            String.valueOf(statementFormatCombo.getSelectedItem()),
            showOpeningBalancesCheckBox.isSelected(),
            showTransactionsCheckBox.isSelected(),
            showPercentagesCheckBox.isSelected()
        );
    }

    public JComboBox<String> valuationMethodCombo() {
        return valuationMethodCombo;
    }

    public JComboBox<String> groupByCombo() {
        return groupByCombo;
    }

    public JComboBox<String> orderStatusCombo() {
        return orderStatusCombo;
    }

    public JComboBox<String> roundingScaleCombo() {
        return roundingScaleCombo;
    }

    public JComboBox<String> statementFormatCombo() {
        return statementFormatCombo;
    }

    public JCheckBox includeOptionalCheckBox() {
        return includeOptionalCheckBox;
    }

    public JCheckBox includePostDatedCheckBox() {
        return includePostDatedCheckBox;
    }

    public JCheckBox includeZeroCheckBox() {
        return includeZeroCheckBox;
    }

    public JCheckBox showProfitCheckBox() {
        return showProfitCheckBox;
    }

    public JCheckBox showOpeningBalancesCheckBox() {
        return showOpeningBalancesCheckBox;
    }

    public JCheckBox showTransactionsCheckBox() {
        return showTransactionsCheckBox;
    }

    public JCheckBox showPercentagesCheckBox() {
        return showPercentagesCheckBox;
    }

    public JTextField expiryThresholdField() {
        return expiryThresholdField;
    }
}
