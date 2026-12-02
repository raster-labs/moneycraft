package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.BatchAllocationDto;
import com.raster.moneycraft.desktop.client.dto.MasterDtos;
import com.raster.moneycraft.desktop.client.dto.StockBatchDto;
import com.raster.moneycraft.desktop.keyboard.StateTokenRole;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import javax.swing.BorderFactory;
import javax.swing.DefaultCellEditor;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.event.TableModelEvent;
import javax.swing.table.DefaultTableModel;

/**
 * Conditional Sub-Allocation Popover #2: Godown &amp; Batch/Expiry Allocations ({@code WF-VCH-009},
 * {@code GAP-W3-SWG-004}).
 *
 * <p>Enforces exact {@link BigDecimal} {@code SUM(actualQty) == line.actualQty}, rejects blank
 * batch names whenever {@code maintainInBatches == true} (never substituting {@code "Primary Batch"}),
 * enforces {@code expiryDate >= mfgDate}, and applies live available batches strictly to the
 * currently focused row.
 */
public final class GodownBatchAllocationDialog extends JPanel {

    private final String stockItemName;
    private final String movementDirection;
    private final boolean maintainInBatches;
    private final boolean trackDateOfMfg;
    private final boolean useExpiryDates;
    private final BigDecimal targetActualQty;
    private final BigDecimal defaultRate;
    private final LocalDate voucherDate;

    private final List<MasterDtos.GodownDto> godowns = new ArrayList<>();
    private final Map<String, UUID> godownIdByName = new LinkedHashMap<>();
    private final Map<String, MasterDtos.GodownDto> allGodownsByNameLower = new LinkedHashMap<>();
    private final List<StockBatchDto> availableBatches = new ArrayList<>();

    private final JLabel headerSummaryLabel;
    private final JLabel qtyResidualLabel;
    private final JLabel errorLabel;
    private final JComboBox<String> availableBatchPicker;
    private final JCheckBox allowExpiredBatchCheckBox;
    private final DefaultTableModel tableModel;
    private final JTable allocationTable;
    private boolean updatingModel;

    public GodownBatchAllocationDialog(
        BrandSwingTheme theme,
        String stockItemName,
        String movementDirection,
        boolean maintainInBatches,
        boolean trackDateOfMfg,
        boolean useExpiryDates,
        BigDecimal targetActualQty,
        BigDecimal defaultRate,
        LocalDate voucherDate,
        List<MasterDtos.GodownDto> godowns,
        List<BatchAllocationDto> existingAllocations
    ) {
        super(new BorderLayout(8, 8));
        Objects.requireNonNull(theme, "theme must not be null");
        this.stockItemName = stockItemName == null ? "Stock Item" : stockItemName;
        this.movementDirection = "INWARD".equalsIgnoreCase(movementDirection) ? "INWARD" : "OUTWARD";
        this.maintainInBatches = maintainInBatches;
        this.trackDateOfMfg = trackDateOfMfg;
        this.useExpiryDates = useExpiryDates;
        this.targetActualQty = normalizeQty(targetActualQty == null ? BigDecimal.ONE : targetActualQty.abs());
        this.defaultRate = normalizeAmount(defaultRate == null ? BigDecimal.ZERO : defaultRate);
        this.voucherDate = voucherDate == null ? LocalDate.now() : voucherDate;

        if (godowns != null) {
            for (MasterDtos.GodownDto g : godowns) {
                if (g.name() != null) {
                    allGodownsByNameLower.put(g.name().trim().toLowerCase(java.util.Locale.ROOT), g);
                }
                if (!g.allowStorageOfMaterials()) {
                    continue;
                }
                this.godowns.add(g);
                if (g.name() != null && g.id() != null) {
                    godownIdByName.put(g.name(), g.id());
                }
            }
        }

        setBackground(BrandSwingTheme.WHITE);
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        setPreferredSize(new Dimension(840, 360));

        this.headerSummaryLabel = new JLabel(
            "Godown & Batch Allocations: " + this.stockItemName
                + " (" + this.movementDirection + ")"
                + " | Target Qty: " + this.targetActualQty.toPlainString()
                + (this.maintainInBatches ? " [Batch Required]" : "")
        );
        this.headerSummaryLabel.setFont(theme.headingFont(13));
        this.headerSummaryLabel.setForeground(BrandSwingTheme.INK);

        this.qtyResidualLabel = new JLabel();
        this.qtyResidualLabel.setFont(theme.amountFont(13));

        JPanel topRow = new JPanel(new BorderLayout(8, 0));
        topRow.setBackground(BrandSwingTheme.WHITE);
        topRow.add(headerSummaryLabel, BorderLayout.WEST);
        topRow.add(qtyResidualLabel, BorderLayout.EAST);

        this.availableBatchPicker = new JComboBox<>();
        this.availableBatchPicker.setFont(theme.bodyFont(12));
        this.availableBatchPicker.addItem("-- Pick Available Batch for Focused Row --");

        JButton applyBatchBtn = theme.createStyledActionButton("Apply to Row", StateTokenRole.ACTION_SECONDARY);
        applyBatchBtn.addActionListener(e -> applySelectedBatchToFocusedRow());

        this.allowExpiredBatchCheckBox = new JCheckBox("Allow Expired Batch", false);
        this.allowExpiredBatchCheckBox.setBackground(BrandSwingTheme.PAPER);

        JButton addRowBtn = theme.createStyledActionButton("+ Add Split", StateTokenRole.ACTION_SECONDARY);
        addRowBtn.addActionListener(e -> addSplitRowWithResidual());

        JButton removeRowBtn = theme.createStyledActionButton("Remove Row [Ctrl+D]", StateTokenRole.ACTION_DANGER);
        removeRowBtn.addActionListener(e -> deleteFocusedRow());

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        toolbar.setBackground(BrandSwingTheme.PAPER);
        toolbar.add(new JLabel("Available Batches:"));
        toolbar.add(availableBatchPicker);
        toolbar.add(applyBatchBtn);
        toolbar.add(allowExpiredBatchCheckBox);
        toolbar.add(addRowBtn);
        toolbar.add(removeRowBtn);

        JPanel north = new JPanel(new BorderLayout(4, 4));
        north.setBackground(BrandSwingTheme.WHITE);
        north.add(topRow, BorderLayout.NORTH);
        north.add(toolbar, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);

        this.tableModel = new DefaultTableModel(
            new Object[]{"Godown", "Batch / Lot No.", "Mfg Date", "Expiry Date", "Actual Qty", "Billed Qty", "Rate (\u20B9)", "Amount (\u20B9)"},
            0
        );
        this.allocationTable = new JTable(tableModel);
        this.allocationTable.setFont(theme.amountFont(13));
        this.allocationTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.allocationTable.setRowHeight(24);
        if (!godownIdByName.isEmpty()) {
            JComboBox<String> godownCombo = new JComboBox<>(godownIdByName.keySet().toArray(new String[0]));
            this.allocationTable.getColumnModel().getColumn(0).setCellEditor(new DefaultCellEditor(godownCombo));
        }
        this.tableModel.addTableModelListener(this::onTableChanged);
        add(new JScrollPane(allocationTable), BorderLayout.CENTER);

        this.errorLabel = new JLabel(" ");
        this.errorLabel.setFont(theme.bodyFont(12));
        this.errorLabel.setForeground(BrandSwingTheme.ERROR);
        add(errorLabel, BorderLayout.SOUTH);

        String defaultGodownName = this.godowns.isEmpty() ? "Main Location" : this.godowns.get(0).name();
        if (existingAllocations != null && !existingAllocations.isEmpty()) {
            for (BatchAllocationDto b : existingAllocations) {
                BigDecimal actQty = b.actualQty() != null ? normalizeQty(b.actualQty()) : BigDecimal.ZERO;
                BigDecimal bilQty = b.billedQty() != null ? normalizeQty(b.billedQty()) : actQty;
                BigDecimal rate = b.rate() != null ? normalizeAmount(b.rate()) : this.defaultRate;
                BigDecimal amt = b.amount() != null ? normalizeAmount(b.amount()) : normalizeAmount(bilQty.multiply(rate));
                tableModel.addRow(new Object[]{
                    b.godownName() != null ? b.godownName() : defaultGodownName,
                    b.batchName() != null ? b.batchName() : "",
                    b.mfgDate() != null ? b.mfgDate().toString() : "",
                    b.expiryDate() != null ? b.expiryDate().toString() : "",
                    actQty.toPlainString(),
                    bilQty.toPlainString(),
                    rate.toPlainString(),
                    amt.toPlainString()
                });
            }
        } else {
            BigDecimal initialAmt = normalizeAmount(this.targetActualQty.multiply(this.defaultRate));
            tableModel.addRow(new Object[]{
                defaultGodownName,
                "",
                "",
                "",
                this.targetActualQty.toPlainString(),
                this.targetActualQty.toPlainString(),
                this.defaultRate.toPlainString(),
                initialAmt.toPlainString()
            });
        }
        if (tableModel.getRowCount() > 0) {
            allocationTable.setRowSelectionInterval(0, 0);
        }
        recomputeResidualBanner();
    }

    public void setAvailableBatches(List<StockBatchDto> batches) {
        availableBatches.clear();
        availableBatchPicker.removeAllItems();
        availableBatchPicker.addItem("-- Pick Available Batch for Focused Row --");
        if (batches != null) {
            for (StockBatchDto b : batches) {
                availableBatches.add(b);
                String qtyText = b.closingQty() != null ? normalizeQty(b.closingQty()).toPlainString() : "0.000";
                String expText = b.expiryDate() != null ? " | Exp: " + b.expiryDate() : "";
                availableBatchPicker.addItem(
                    (b.batchName() != null ? b.batchName() : "")
                        + " | " + (b.godownName() != null ? b.godownName() : "")
                        + " | Avail: " + qtyText + expText
                );
            }
        }
    }

    public List<StockBatchDto> availableBatches() {
        return List.copyOf(availableBatches);
    }

    public List<MasterDtos.GodownDto> storageGodowns() {
        return List.copyOf(godowns);
    }

    public void applyBatchToRow(int rowIndex, StockBatchDto batch) {
        if (batch == null) {
            return;
        }
        if (rowIndex < 0 || rowIndex >= tableModel.getRowCount()) {
            addSplitRowWithResidual();
            rowIndex = tableModel.getRowCount() - 1;
        }
        updatingModel = true;
        try {
            if (batch.godownName() != null && !batch.godownName().isBlank()) {
                tableModel.setValueAt(batch.godownName(), rowIndex, 0);
            }
            tableModel.setValueAt(batch.batchName() != null ? batch.batchName() : "", rowIndex, 1);
            tableModel.setValueAt(batch.mfgDate() != null ? batch.mfgDate().toString() : "", rowIndex, 2);
            tableModel.setValueAt(batch.expiryDate() != null ? batch.expiryDate().toString() : "", rowIndex, 3);
            if (batch.rate() != null && batch.rate().signum() > 0) {
                tableModel.setValueAt(normalizeAmount(batch.rate()).toPlainString(), rowIndex, 6);
                BigDecimal billed = parseDecimal(String.valueOf(tableModel.getValueAt(rowIndex, 5)));
                tableModel.setValueAt(normalizeAmount(billed.multiply(batch.rate())).toPlainString(), rowIndex, 7);
            }
        } finally {
            updatingModel = false;
        }
        recomputeResidualBanner();
    }

    private void applySelectedBatchToFocusedRow() {
        int idx = availableBatchPicker.getSelectedIndex();
        if (idx <= 0 || idx - 1 >= availableBatches.size()) {
            return;
        }
        int focusedRow = allocationTable.getSelectedRow();
        if (focusedRow < 0) {
            focusedRow = 0;
        }
        applyBatchToRow(focusedRow, availableBatches.get(idx - 1));
    }

    public void addSplitRowWithResidual() {
        stopEditing();
        BigDecimal residual = computeQtyResidual().max(BigDecimal.ZERO);
        String defaultGodownName = godowns.isEmpty() ? "Main Location" : godowns.get(0).name();
        BigDecimal amt = normalizeAmount(residual.multiply(defaultRate));
        tableModel.addRow(new Object[]{
            defaultGodownName,
            "",
            "",
            "",
            normalizeQty(residual).toPlainString(),
            normalizeQty(residual).toPlainString(),
            defaultRate.toPlainString(),
            amt.toPlainString()
        });
        int last = tableModel.getRowCount() - 1;
        allocationTable.setRowSelectionInterval(last, last);
        recomputeResidualBanner();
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
            recomputeResidualBanner();
        }
    }

    public BigDecimal computeQtyResidual() {
        BigDecimal sum = BigDecimal.ZERO;
        for (int r = 0; r < tableModel.getRowCount(); r++) {
            sum = sum.add(parseDecimal(String.valueOf(tableModel.getValueAt(r, 4))));
        }
        return normalizeQty(targetActualQty.subtract(sum));
    }

    private void onTableChanged(TableModelEvent event) {
        if (updatingModel) {
            return;
        }
        if (event.getType() == TableModelEvent.UPDATE && event.getFirstRow() >= 0) {
            int row = event.getFirstRow();
            int col = event.getColumn();
            if (col == 4 || col == 5 || col == 6) {
                updatingModel = true;
                try {
                    BigDecimal actual = parseDecimal(String.valueOf(tableModel.getValueAt(row, 4)));
                    BigDecimal billed = col == 4
                        ? actual
                        : parseDecimal(String.valueOf(tableModel.getValueAt(row, 5)));
                    if (col == 4) {
                        tableModel.setValueAt(normalizeQty(actual).toPlainString(), row, 5);
                    }
                    BigDecimal rate = parseDecimal(String.valueOf(tableModel.getValueAt(row, 6)));
                    tableModel.setValueAt(normalizeAmount(billed.multiply(rate)).toPlainString(), row, 7);
                } finally {
                    updatingModel = false;
                }
            }
        }
        recomputeResidualBanner();
    }

    private void recomputeResidualBanner() {
        BigDecimal residual = computeQtyResidual();
        qtyResidualLabel.setText("Qty Residual: " + residual.toPlainString());
        qtyResidualLabel.setForeground(residual.compareTo(BigDecimal.ZERO) == 0 ? BrandSwingTheme.FOLD : BrandSwingTheme.ERROR);
    }

    public List<BatchAllocationDto> validateAndBuild() {
        stopEditing();
        errorLabel.setText(" ");
        if (tableModel.getRowCount() == 0) {
            errorLabel.setText("At least one godown/batch allocation row is required.");
            return null;
        }
        List<BatchAllocationDto> result = new ArrayList<>();
        BigDecimal totalActual = BigDecimal.ZERO;

        for (int r = 0; r < tableModel.getRowCount(); r++) {
            String godownName = String.valueOf(tableModel.getValueAt(r, 0)).trim();
            MasterDtos.GodownDto matchedAny = allGodownsByNameLower.get(godownName.toLowerCase(java.util.Locale.ROOT));
            if (matchedAny != null && !matchedAny.allowStorageOfMaterials()) {
                errorLabel.setText(
                    "Row " + (r + 1) + ": Godown '" + godownName + "' does not allow storage of materials."
                );
                return null;
            }
            UUID godownId = godownIdByName.get(godownName);
            if (godownId == null && !godowns.isEmpty()) {
                godownId = godowns.get(0).id();
                godownName = godowns.get(0).name();
            }
            String batchName = String.valueOf(tableModel.getValueAt(r, 1)).trim();
            if (maintainInBatches && batchName.isEmpty()) {
                errorLabel.setText("Row " + (r + 1) + ": Batch / Lot Name is mandatory for batch-tracked stock items.");
                return null;
            }
            LocalDate mfgDate = parseOptionalDate(String.valueOf(tableModel.getValueAt(r, 2)), "Mfg Date", r + 1);
            if (mfgDate == null && !String.valueOf(tableModel.getValueAt(r, 2)).trim().isEmpty()) {
                return null;
            }
            LocalDate expiryDate = parseOptionalDate(String.valueOf(tableModel.getValueAt(r, 3)), "Expiry Date", r + 1);
            if (expiryDate == null && !String.valueOf(tableModel.getValueAt(r, 3)).trim().isEmpty()) {
                return null;
            }
            if (trackDateOfMfg && maintainInBatches && "INWARD".equals(movementDirection) && mfgDate == null) {
                errorLabel.setText("Row " + (r + 1) + ": Manufacturing Date is required.");
                return null;
            }
            if (useExpiryDates && maintainInBatches && "INWARD".equals(movementDirection) && expiryDate == null) {
                errorLabel.setText("Row " + (r + 1) + ": Expiry Date is required.");
                return null;
            }
            if (mfgDate != null && expiryDate != null && expiryDate.isBefore(mfgDate)) {
                errorLabel.setText("Row " + (r + 1) + ": Expiry Date cannot precede Manufacturing Date.");
                return null;
            }
            if ("OUTWARD".equals(movementDirection)
                && expiryDate != null
                && expiryDate.isBefore(voucherDate)
                && !allowExpiredBatchCheckBox.isSelected()) {
                errorLabel.setText("Row " + (r + 1) + ": Batch '" + batchName + "' expired on " + expiryDate + ".");
                return null;
            }

            BigDecimal actualQty = normalizeQty(parseDecimal(String.valueOf(tableModel.getValueAt(r, 4))));
            BigDecimal billedQty = normalizeQty(parseDecimal(String.valueOf(tableModel.getValueAt(r, 5))));
            if (actualQty.signum() <= 0) {
                errorLabel.setText("Row " + (r + 1) + ": Actual Qty must be strictly positive.");
                return null;
            }
            BigDecimal rate = normalizeAmount(parseDecimal(String.valueOf(tableModel.getValueAt(r, 6))));
            BigDecimal amount = normalizeAmount(parseDecimal(String.valueOf(tableModel.getValueAt(r, 7))));
            if (amount.signum() == 0 && rate.signum() > 0) {
                amount = normalizeAmount(billedQty.multiply(rate));
            }
            totalActual = totalActual.add(actualQty);

            UUID matchedBatchId = null;
            for (StockBatchDto avail : availableBatches) {
                if (Objects.equals(avail.batchName(), batchName)
                    && (godownId == null || Objects.equals(avail.godownId(), godownId))) {
                    matchedBatchId = avail.effectiveBatchId();
                    break;
                }
            }
            result.add(new BatchAllocationDto(
                null,
                godownId,
                godownName,
                matchedBatchId,
                batchName.isEmpty() ? null : batchName,
                actualQty,
                billedQty.signum() > 0 ? billedQty : actualQty,
                rate,
                amount,
                mfgDate,
                expiryDate,
                allowExpiredBatchCheckBox.isSelected()
            ));
        }

        if (totalActual.compareTo(targetActualQty) != 0) {
            errorLabel.setText(
                "Batch quantity sum (" + totalActual.toPlainString()
                    + ") must exactly equal line Actual Qty (" + targetActualQty.toPlainString() + ")."
            );
            return null;
        }
        return List.copyOf(result);
    }

    private LocalDate parseOptionalDate(String raw, String fieldName, int rowNum) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(trimmed);
        } catch (DateTimeParseException ex) {
            errorLabel.setText("Row " + rowNum + ": invalid " + fieldName + " (use YYYY-MM-DD).");
            return null;
        }
    }

    public DefaultTableModel tableModel() {
        return tableModel;
    }

    public JTable allocationTable() {
        return allocationTable;
    }

    public JComboBox<String> availableBatchPicker() {
        return availableBatchPicker;
    }

    public JCheckBox allowExpiredBatchCheckBox() {
        return allowExpiredBatchCheckBox;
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

    private static BigDecimal normalizeQty(BigDecimal val) {
        return val.setScale(3, RoundingMode.HALF_UP);
    }

    private static BigDecimal normalizeAmount(BigDecimal val) {
        return val.setScale(2, RoundingMode.HALF_UP);
    }
}
