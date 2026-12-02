package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.CostAllocationDto;
import com.raster.moneycraft.desktop.client.dto.MasterDtos;
import com.raster.moneycraft.desktop.keyboard.StateTokenRole;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import javax.swing.BorderFactory;
import javax.swing.DefaultCellEditor;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.event.TableModelEvent;
import javax.swing.table.DefaultTableModel;

/**
 * Conditional Sub-Allocation Popover #3: Multi-Category Cost Centre Allocations ({@code WF-VCH-010},
 * {@code GAP-W3-SWG-004}).
 *
 * <p>Supports parallel {@code Cost Category -> Cost Centre} allocations on the same ledger line,
 * enforcing exact {@link BigDecimal} 100% allocation per selected Cost Category
 * ({@code SUM(amount in category) == lineAmount} for every distinct category present).
 */
public final class CostCentreAllocationDialog extends JPanel {

    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    private final String ledgerName;
    private final String lineSide;
    private final BigDecimal targetAmount;
    private final List<MasterDtos.CostCategoryDto> categories = new ArrayList<>();
    private final List<MasterDtos.CostCentreDto> centres = new ArrayList<>();
    private final Map<String, MasterDtos.CostCategoryDto> categoryByName = new LinkedHashMap<>();
    private final Map<String, MasterDtos.CostCentreDto> centreByName = new LinkedHashMap<>();

    private final JLabel headerSummaryLabel;
    private final JLabel categoryStatusLabel;
    private final JLabel errorLabel;
    private final DefaultTableModel tableModel;
    private final JTable allocationTable;
    private boolean updatingModel;

    public CostCentreAllocationDialog(
        BrandSwingTheme theme,
        String ledgerName,
        String lineSide,
        BigDecimal targetAmount,
        List<MasterDtos.CostCategoryDto> categories,
        List<MasterDtos.CostCentreDto> centres,
        List<CostAllocationDto> existingAllocations
    ) {
        super(new BorderLayout(8, 8));
        Objects.requireNonNull(theme, "theme must not be null");
        this.ledgerName = ledgerName == null ? "Ledger" : ledgerName;
        this.lineSide = "CR".equalsIgnoreCase(lineSide) ? "CR" : "DR";
        this.targetAmount = normalizeAmount(targetAmount == null ? BigDecimal.ZERO : targetAmount.abs());

        if (categories != null) {
            for (MasterDtos.CostCategoryDto c : categories) {
                this.categories.add(c);
                if (c.name() != null) {
                    categoryByName.put(c.name(), c);
                }
            }
        }
        if (centres != null) {
            for (MasterDtos.CostCentreDto cc : centres) {
                this.centres.add(cc);
                if (cc.name() != null) {
                    centreByName.put(cc.name(), cc);
                }
            }
        }

        setBackground(BrandSwingTheme.WHITE);
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        setPreferredSize(new Dimension(760, 340));

        this.headerSummaryLabel = new JLabel(
            "Cost Centre Allocations: " + this.ledgerName
                + " | Line Amount: \u20B9 " + this.targetAmount.toPlainString() + " " + this.lineSide
                + " (100% required per Cost Category)"
        );
        this.headerSummaryLabel.setFont(theme.headingFont(13));
        this.headerSummaryLabel.setForeground(BrandSwingTheme.INK);

        this.categoryStatusLabel = new JLabel();
        this.categoryStatusLabel.setFont(theme.amountFont(12));

        JButton addRowBtn = theme.createStyledActionButton("+ Add Row", StateTokenRole.ACTION_SECONDARY);
        addRowBtn.addActionListener(e -> addRowWithCategoryResidual(null));

        JButton removeRowBtn = theme.createStyledActionButton("Remove Row [Ctrl+D]", StateTokenRole.ACTION_DANGER);
        removeRowBtn.addActionListener(e -> deleteFocusedRow());

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        toolbar.setBackground(BrandSwingTheme.PAPER);
        toolbar.add(addRowBtn);
        toolbar.add(removeRowBtn);
        toolbar.add(categoryStatusLabel);

        JPanel north = new JPanel(new BorderLayout(4, 4));
        north.setBackground(BrandSwingTheme.WHITE);
        north.add(headerSummaryLabel, BorderLayout.NORTH);
        north.add(toolbar, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);

        this.tableModel = new DefaultTableModel(
            new Object[]{"Cost Category", "Cost Centre", "Share (%)", "Amount (\u20B9)"},
            0
        );
        this.allocationTable = new JTable(tableModel);
        this.allocationTable.setFont(theme.amountFont(13));
        this.allocationTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.allocationTable.setRowHeight(24);
        if (!categoryByName.isEmpty()) {
            JComboBox<String> catCombo = new JComboBox<>(categoryByName.keySet().toArray(new String[0]));
            this.allocationTable.getColumnModel().getColumn(0).setCellEditor(new DefaultCellEditor(catCombo));
        }
        if (!centreByName.isEmpty()) {
            JComboBox<String> centreCombo = new JComboBox<>(centreByName.keySet().toArray(new String[0]));
            this.allocationTable.getColumnModel().getColumn(1).setCellEditor(new DefaultCellEditor(centreCombo));
        }
        this.tableModel.addTableModelListener(this::onTableChanged);
        add(new JScrollPane(allocationTable), BorderLayout.CENTER);

        this.errorLabel = new JLabel(" ");
        this.errorLabel.setFont(theme.bodyFont(12));
        this.errorLabel.setForeground(BrandSwingTheme.ERROR);
        add(errorLabel, BorderLayout.SOUTH);

        if (existingAllocations != null && !existingAllocations.isEmpty()) {
            for (CostAllocationDto existing : existingAllocations) {
                BigDecimal amt = existing.amount() != null ? normalizeAmount(existing.amount()) : BigDecimal.ZERO;
                BigDecimal pct = this.targetAmount.signum() > 0
                    ? amt.multiply(ONE_HUNDRED).divide(this.targetAmount, 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
                tableModel.addRow(new Object[]{
                    existing.costCategoryName() != null ? existing.costCategoryName() : defaultCategoryName(),
                    existing.costCentreName() != null ? existing.costCentreName() : defaultCentreNameFor(defaultCategoryName()),
                    pct.toPlainString(),
                    amt.toPlainString()
                });
            }
        } else {
            String catName = defaultCategoryName();
            String centreName = defaultCentreNameFor(catName);
            tableModel.addRow(new Object[]{
                catName,
                centreName,
                "100.00",
                this.targetAmount.toPlainString()
            });
        }
        if (tableModel.getRowCount() > 0) {
            allocationTable.setRowSelectionInterval(0, 0);
        }
        recomputeCategoryStatus();
    }

    public void addRowWithCategoryResidual(String explicitCategoryName) {
        stopEditing();
        String catName = explicitCategoryName != null && !explicitCategoryName.isBlank()
            ? explicitCategoryName
            : defaultCategoryName();
        BigDecimal residual = computeResidualForCategory(catName).max(BigDecimal.ZERO);
        BigDecimal pct = targetAmount.signum() > 0
            ? residual.multiply(ONE_HUNDRED).divide(targetAmount, 2, RoundingMode.HALF_UP)
            : BigDecimal.ZERO;
        tableModel.addRow(new Object[]{
            catName,
            defaultCentreNameFor(catName),
            pct.toPlainString(),
            normalizeAmount(residual).toPlainString()
        });
        int last = tableModel.getRowCount() - 1;
        allocationTable.setRowSelectionInterval(last, last);
        recomputeCategoryStatus();
    }

    public void deleteFocusedRow() {
        stopEditing();
        int row = allocationTable.getSelectedRow();
        if (row >= 0 && row < tableModel.getRowCount()) {
            tableModel.removeRow(row);
            if (tableModel.getRowCount() > 0) {
                int next = Math.min(row, tableModel.getRowCount() - 1);
                allocationTable.setRowSelectionInterval(next, next);
            }
            recomputeCategoryStatus();
        }
    }

    public Map<String, BigDecimal> computeResidualsByCategory() {
        Map<String, BigDecimal> sums = new LinkedHashMap<>();
        for (int r = 0; r < tableModel.getRowCount(); r++) {
            String cat = String.valueOf(tableModel.getValueAt(r, 0)).trim();
            BigDecimal amt = parseDecimal(String.valueOf(tableModel.getValueAt(r, 3)));
            sums.merge(cat, amt, BigDecimal::add);
        }
        Map<String, BigDecimal> residuals = new LinkedHashMap<>();
        for (Map.Entry<String, BigDecimal> entry : sums.entrySet()) {
            residuals.put(entry.getKey(), normalizeAmount(targetAmount.subtract(entry.getValue())));
        }
        return residuals;
    }

    private BigDecimal computeResidualForCategory(String categoryName) {
        Map<String, BigDecimal> residuals = computeResidualsByCategory();
        return residuals.getOrDefault(categoryName, targetAmount);
    }

    private void onTableChanged(TableModelEvent event) {
        if (updatingModel) {
            return;
        }
        if (event.getType() == TableModelEvent.UPDATE && event.getFirstRow() >= 0) {
            int row = event.getFirstRow();
            int col = event.getColumn();
            if (col == 2 && targetAmount.signum() > 0) {
                BigDecimal pct = parseDecimal(String.valueOf(tableModel.getValueAt(row, 2)));
                BigDecimal amt = normalizeAmount(targetAmount.multiply(pct).divide(ONE_HUNDRED, 6, RoundingMode.HALF_UP));
                updatingModel = true;
                try {
                    tableModel.setValueAt(amt.toPlainString(), row, 3);
                } finally {
                    updatingModel = false;
                }
            } else if (col == 3 && targetAmount.signum() > 0) {
                BigDecimal amt = parseDecimal(String.valueOf(tableModel.getValueAt(row, 3)));
                BigDecimal pct = amt.multiply(ONE_HUNDRED).divide(targetAmount, 2, RoundingMode.HALF_UP);
                updatingModel = true;
                try {
                    tableModel.setValueAt(pct.toPlainString(), row, 2);
                } finally {
                    updatingModel = false;
                }
            }
        }
        recomputeCategoryStatus();
    }

    private void recomputeCategoryStatus() {
        Map<String, BigDecimal> residuals = computeResidualsByCategory();
        if (residuals.isEmpty()) {
            categoryStatusLabel.setText("No allocations");
            categoryStatusLabel.setForeground(BrandSwingTheme.ERROR);
            return;
        }
        boolean allZero = true;
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, BigDecimal> e : residuals.entrySet()) {
            if (!sb.isEmpty()) {
                sb.append(" | ");
            }
            sb.append(e.getKey()).append(" rem: \u20B9 ").append(e.getValue().toPlainString());
            if (e.getValue().compareTo(BigDecimal.ZERO) != 0) {
                allZero = false;
            }
        }
        categoryStatusLabel.setText(sb.toString());
        categoryStatusLabel.setForeground(allZero ? BrandSwingTheme.FOLD : BrandSwingTheme.ERROR);
    }

    public List<CostAllocationDto> validateAndBuild() {
        stopEditing();
        errorLabel.setText(" ");
        if (tableModel.getRowCount() == 0) {
            errorLabel.setText("At least one Cost Centre allocation row is required.");
            return null;
        }
        List<CostAllocationDto> result = new ArrayList<>();
        Map<String, BigDecimal> totalsByCategory = new LinkedHashMap<>();

        for (int r = 0; r < tableModel.getRowCount(); r++) {
            String catName = String.valueOf(tableModel.getValueAt(r, 0)).trim();
            String centreName = String.valueOf(tableModel.getValueAt(r, 1)).trim();
            if (catName.isEmpty() || centreName.isEmpty()) {
                errorLabel.setText("Row " + (r + 1) + ": Cost Category and Cost Centre are mandatory.");
                return null;
            }
            MasterDtos.CostCategoryDto catDto = categoryByName.get(catName);
            MasterDtos.CostCentreDto centreDto = findCentre(catDto != null ? catDto.id() : null, centreName);
            if (catDto == null) {
                errorLabel.setText("Row " + (r + 1) + ": Unknown Cost Category '" + catName + "'.");
                return null;
            }
            if (centreDto == null) {
                errorLabel.setText("Row " + (r + 1) + ": Cost Centre '" + centreName + "' does not belong to '" + catName + "'.");
                return null;
            }
            BigDecimal amount = normalizeAmount(parseDecimal(String.valueOf(tableModel.getValueAt(r, 3))));
            if (amount.signum() <= 0) {
                errorLabel.setText("Row " + (r + 1) + ": Allocation amount must be strictly positive.");
                return null;
            }
            totalsByCategory.merge(catName, amount, BigDecimal::add);
            result.add(new CostAllocationDto(
                null,
                catDto.id(),
                catDto.name(),
                centreDto.id(),
                centreDto.name(),
                lineSide,
                amount
            ));
        }

        for (Map.Entry<String, BigDecimal> entry : totalsByCategory.entrySet()) {
            if (entry.getValue().compareTo(targetAmount) != 0) {
                errorLabel.setText(
                    "Cost Category '" + entry.getKey() + "' total \u20B9 " + entry.getValue().toPlainString()
                        + " must equal 100% of line amount (\u20B9 " + targetAmount.toPlainString() + ")."
                );
                return null;
            }
        }
        return List.copyOf(result);
    }

    private MasterDtos.CostCentreDto findCentre(UUID categoryId, String centreName) {
        for (MasterDtos.CostCentreDto cc : centres) {
            if (Objects.equals(cc.name(), centreName)) {
                if (categoryId == null || cc.categoryId() == null || Objects.equals(cc.categoryId(), categoryId)) {
                    return cc;
                }
            }
        }
        return null;
    }

    private String defaultCategoryName() {
        return categories.isEmpty() ? "Primary Cost Category" : categories.get(0).name();
    }

    private String defaultCentreNameFor(String categoryName) {
        MasterDtos.CostCategoryDto cat = categoryByName.get(categoryName);
        if (cat != null) {
            for (MasterDtos.CostCentreDto cc : centres) {
                if (Objects.equals(cc.categoryId(), cat.id())) {
                    return cc.name();
                }
            }
        }
        return centres.isEmpty() ? "" : centres.get(0).name();
    }

    public DefaultTableModel tableModel() {
        return tableModel;
    }

    public JTable allocationTable() {
        return allocationTable;
    }

    public JLabel errorLabel() {
        return errorLabel;
    }

    private void stopEditing() {
        if (allocationTable.isEditing() && allocationTable.getCellEditor() != null) {
            allocationTable.getCellEditor().stopCellEditing();
        }
    }

    private static BigDecimal parseDecimal(String raw) {
        if (raw == null || raw.isBlank()) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(raw.replace(",", "").trim());
        } catch (NumberFormatException ex) {
            return BigDecimal.ZERO;
        }
    }

    private static BigDecimal normalizeAmount(BigDecimal val) {
        return val.setScale(2, RoundingMode.HALF_UP);
    }
}
