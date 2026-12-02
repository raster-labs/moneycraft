package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.BillAllocationDto;
import com.raster.moneycraft.desktop.client.dto.OpenBillDto;
import com.raster.moneycraft.desktop.keyboard.StateTokenRole;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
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
 * Conditional Sub-Allocation Popover #1: Bill-Wise Details ({@code WF-VCH-008},
 * {@code GAP-W3-SWG-004}).
 *
 * <p>Supports {@code ADVANCE}, {@code AGST_REF} (wired to live {@code /ledgers/{id}/open-bills}),
 * {@code NEW_REF}, and {@code ON_ACCOUNT} with credit days / due date derivation and exact
 * {@link BigDecimal} zero-residual validation against the parent ledger line amount.
 */
public final class BillWiseAllocationDialog extends JPanel {

    public static final Set<String> VALID_ALLOCATION_TYPES = Set.of(
        "ADVANCE", "AGST_REF", "NEW_REF", "ON_ACCOUNT"
    );

    private static final String[] REF_TYPE_OPTIONS = {"NEW_REF", "AGST_REF", "ADVANCE", "ON_ACCOUNT"};
    private static final String[] SIDE_OPTIONS = {"DR", "CR"};

    private final String ledgerName;
    private final LocalDate voucherDate;
    private final String defaultBillRef;
    private final Integer defaultCreditDays;
    private final String parentSide;
    private final BigDecimal targetAmount;

    private final JLabel headerSummaryLabel;
    private final JLabel residualLabel;
    private final JLabel errorLabel;
    private final JComboBox<String> openBillPicker;
    private final DefaultTableModel tableModel;
    private final JTable allocationTable;

    private final List<OpenBillDto> openBills = new ArrayList<>();
    private boolean updatingModel;

    public BillWiseAllocationDialog(
        BrandSwingTheme theme,
        String ledgerName,
        LocalDate voucherDate,
        String defaultBillRef,
        Integer defaultCreditDays,
        String parentSide,
        BigDecimal targetAmount,
        List<BillAllocationDto> existingAllocations
    ) {
        super(new BorderLayout(8, 8));
        Objects.requireNonNull(theme, "theme must not be null");
        this.ledgerName = ledgerName == null ? "Party Ledger" : ledgerName;
        this.voucherDate = voucherDate == null ? LocalDate.now() : voucherDate;
        this.defaultBillRef = defaultBillRef == null ? "" : defaultBillRef.trim();
        this.defaultCreditDays = defaultCreditDays;
        this.parentSide = "CR".equalsIgnoreCase(parentSide) ? "CR" : "DR";
        this.targetAmount = normalizeScale(targetAmount == null ? BigDecimal.ZERO : targetAmount.abs());

        setBackground(BrandSwingTheme.WHITE);
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        setPreferredSize(new Dimension(760, 340));

        this.headerSummaryLabel = new JLabel(
            "Bill-Wise Details for " + this.ledgerName
                + " | Target: \u20B9 " + this.targetAmount.toPlainString() + " " + this.parentSide
        );
        this.headerSummaryLabel.setFont(theme.headingFont(13));
        this.headerSummaryLabel.setForeground(BrandSwingTheme.INK);

        this.residualLabel = new JLabel();
        this.residualLabel.setFont(theme.amountFont(13));
        this.residualLabel.setForeground(BrandSwingTheme.FOLD);

        JPanel topRow = new JPanel(new BorderLayout(8, 0));
        topRow.setBackground(BrandSwingTheme.WHITE);
        topRow.add(headerSummaryLabel, BorderLayout.WEST);
        topRow.add(residualLabel, BorderLayout.EAST);

        this.openBillPicker = new JComboBox<>();
        this.openBillPicker.setFont(theme.bodyFont(12));
        this.openBillPicker.addItem("-- Select Open Bill for Agst Ref --");

        JButton applyOpenBillBtn = theme.createStyledActionButton("Apply Agst Ref", StateTokenRole.ACTION_SECONDARY);
        applyOpenBillBtn.addActionListener(e -> applySelectedOpenBillToFocusedRow());

        JButton addRowBtn = theme.createStyledActionButton("+ Add Row", StateTokenRole.ACTION_SECONDARY);
        addRowBtn.addActionListener(e -> addAllocationRowWithResidual());

        JButton removeRowBtn = theme.createStyledActionButton("Remove Row [Ctrl+D]", StateTokenRole.ACTION_DANGER);
        removeRowBtn.addActionListener(e -> deleteFocusedRow());

        JPanel openBillBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        openBillBar.setBackground(BrandSwingTheme.PAPER);
        openBillBar.add(new JLabel("Open Bills:"));
        openBillBar.add(openBillPicker);
        openBillBar.add(applyOpenBillBtn);
        openBillBar.add(addRowBtn);
        openBillBar.add(removeRowBtn);

        JPanel north = new JPanel(new BorderLayout(4, 4));
        north.setBackground(BrandSwingTheme.WHITE);
        north.add(topRow, BorderLayout.NORTH);
        north.add(openBillBar, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);

        this.tableModel = new DefaultTableModel(
            new Object[]{"Type of Ref", "Bill Name", "Credit Days", "Due Date", "Side", "Amount (\u20B9)"},
            0
        );
        this.allocationTable = new JTable(tableModel);
        this.allocationTable.setFont(theme.amountFont(13));
        this.allocationTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.allocationTable.setRowHeight(24);
        this.allocationTable.getColumnModel().getColumn(0).setCellEditor(
            new DefaultCellEditor(new JComboBox<>(REF_TYPE_OPTIONS))
        );
        this.allocationTable.getColumnModel().getColumn(4).setCellEditor(
            new DefaultCellEditor(new JComboBox<>(SIDE_OPTIONS))
        );
        this.tableModel.addTableModelListener(this::onTableChanged);
        add(new JScrollPane(allocationTable), BorderLayout.CENTER);

        this.errorLabel = new JLabel(" ");
        this.errorLabel.setFont(theme.bodyFont(12));
        this.errorLabel.setForeground(BrandSwingTheme.ERROR);
        add(errorLabel, BorderLayout.SOUTH);

        if (existingAllocations != null && !existingAllocations.isEmpty()) {
            for (BillAllocationDto existing : existingAllocations) {
                String dueStr = existing.dueDate() != null ? existing.dueDate().toString() : "";
                String daysStr = existing.creditPeriodDays() != null ? existing.creditPeriodDays().toString() : "";
                tableModel.addRow(new Object[]{
                    existing.allocationType() != null ? existing.allocationType() : "NEW_REF",
                    existing.billName() != null ? existing.billName() : "",
                    daysStr,
                    dueStr,
                    existing.side() != null ? existing.side() : this.parentSide,
                    existing.amount() != null ? normalizeScale(existing.amount()).toPlainString() : "0.00"
                });
            }
        } else {
            addDefaultInitialRow();
        }
        if (tableModel.getRowCount() > 0) {
            allocationTable.setRowSelectionInterval(0, 0);
        }
        recomputeResidualBanner();
    }

    private void addDefaultInitialRow() {
        String daysText = defaultCreditDays != null && defaultCreditDays > 0 ? defaultCreditDays.toString() : "";
        String dueText = defaultCreditDays != null && defaultCreditDays > 0
            ? voucherDate.plusDays(defaultCreditDays).toString()
            : voucherDate.toString();
        tableModel.addRow(new Object[]{
            "NEW_REF",
            defaultBillRef,
            daysText,
            dueText,
            parentSide,
            targetAmount.toPlainString()
        });
    }

    public void setOpenBills(List<OpenBillDto> bills) {
        openBills.clear();
        openBillPicker.removeAllItems();
        openBillPicker.addItem("-- Select Open Bill for Agst Ref --");
        if (bills != null) {
            for (OpenBillDto bill : bills) {
                openBills.add(bill);
                String pending = bill.pendingAmount() != null ? normalizeScale(bill.pendingAmount()).toPlainString() : "0.00";
                String label = bill.billName()
                    + " | " + (bill.billDate() != null ? bill.billDate() : "")
                    + " | Pending: \u20B9 " + pending + " " + (bill.pendingSide() != null ? bill.pendingSide() : "");
                openBillPicker.addItem(label);
            }
        }
    }

    public List<OpenBillDto> openBills() {
        return List.copyOf(openBills);
    }

    public void selectOpenBillForRow(int rowIndex, OpenBillDto bill) {
        if (bill == null) {
            return;
        }
        if (rowIndex < 0 || rowIndex >= tableModel.getRowCount()) {
            addAllocationRowWithResidual();
            rowIndex = tableModel.getRowCount() - 1;
        }
        BigDecimal currentRowSigned = computeSignedRowAmount(rowIndex);
        BigDecimal residualExcludingRow = computeResidual().add(currentRowSigned);
        BigDecimal pending = bill.pendingAmount() != null ? normalizeScale(bill.pendingAmount()).abs() : BigDecimal.ZERO;
        BigDecimal fillAmt = residualExcludingRow.abs().compareTo(BigDecimal.ZERO) > 0 && pending.compareTo(BigDecimal.ZERO) > 0
            ? residualExcludingRow.abs().min(pending)
            : (pending.compareTo(BigDecimal.ZERO) > 0 ? pending : targetAmount);

        updatingModel = true;
        try {
            tableModel.setValueAt("AGST_REF", rowIndex, 0);
            tableModel.setValueAt(bill.billName() != null ? bill.billName() : "", rowIndex, 1);
            tableModel.setValueAt("", rowIndex, 2);
            tableModel.setValueAt(bill.dueDate() != null ? bill.dueDate().toString() : "", rowIndex, 3);
            tableModel.setValueAt(parentSide, rowIndex, 4);
            tableModel.setValueAt(normalizeScale(fillAmt).toPlainString(), rowIndex, 5);
        } finally {
            updatingModel = false;
        }
        recomputeResidualBanner();
    }

    private void applySelectedOpenBillToFocusedRow() {
        int pickerIdx = openBillPicker.getSelectedIndex();
        if (pickerIdx <= 0 || pickerIdx - 1 >= openBills.size()) {
            return;
        }
        int row = allocationTable.getSelectedRow();
        if (row < 0) {
            row = 0;
        }
        selectOpenBillForRow(row, openBills.get(pickerIdx - 1));
    }

    public void addAllocationRowWithResidual() {
        stopEditing();
        BigDecimal residual = computeResidual();
        String side = residual.signum() < 0 ? oppositeSide(parentSide) : parentSide;
        BigDecimal amt = residual.abs();
        tableModel.addRow(new Object[]{
            "NEW_REF",
            defaultBillRef,
            defaultCreditDays != null ? defaultCreditDays.toString() : "",
            defaultCreditDays != null ? voucherDate.plusDays(defaultCreditDays).toString() : voucherDate.toString(),
            side,
            normalizeScale(amt).toPlainString()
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

    public BigDecimal computeResidual() {
        BigDecimal allocated = BigDecimal.ZERO;
        for (int r = 0; r < tableModel.getRowCount(); r++) {
            allocated = allocated.add(computeSignedRowAmount(r));
        }
        return normalizeScale(targetAmount.subtract(allocated));
    }

    private BigDecimal computeSignedRowAmount(int row) {
        if (row < 0 || row >= tableModel.getRowCount()) {
            return BigDecimal.ZERO;
        }
        BigDecimal amt = parseDecimal(String.valueOf(tableModel.getValueAt(row, 5)));
        String side = String.valueOf(tableModel.getValueAt(row, 4)).trim().toUpperCase(Locale.ROOT);
        return side.equals(parentSide) ? amt : amt.negate();
    }

    private void onTableChanged(TableModelEvent event) {
        if (updatingModel) {
            return;
        }
        if (event.getType() == TableModelEvent.UPDATE && event.getFirstRow() >= 0) {
            int row = event.getFirstRow();
            int col = event.getColumn();
            if (col == 2) {
                String daysRaw = String.valueOf(tableModel.getValueAt(row, 2)).trim();
                if (!daysRaw.isEmpty()) {
                    try {
                        int days = Integer.parseInt(daysRaw);
                        updatingModel = true;
                        tableModel.setValueAt(voucherDate.plusDays(days).toString(), row, 3);
                    } catch (NumberFormatException ignored) {
                        // Keep existing due date if user entered non-integer text
                    } finally {
                        updatingModel = false;
                    }
                }
            }
        }
        recomputeResidualBanner();
    }

    private void recomputeResidualBanner() {
        BigDecimal residual = computeResidual();
        residualLabel.setText("Residual: \u20B9 " + residual.toPlainString());
        residualLabel.setForeground(residual.compareTo(BigDecimal.ZERO) == 0 ? BrandSwingTheme.FOLD : BrandSwingTheme.ERROR);
    }

    public List<BillAllocationDto> validateAndBuild() {
        stopEditing();
        errorLabel.setText(" ");
        if (tableModel.getRowCount() == 0) {
            errorLabel.setText("At least one bill-wise allocation row is required.");
            return null;
        }
        List<BillAllocationDto> result = new ArrayList<>();
        for (int r = 0; r < tableModel.getRowCount(); r++) {
            String type = String.valueOf(tableModel.getValueAt(r, 0)).trim().toUpperCase(Locale.ROOT);
            if (!VALID_ALLOCATION_TYPES.contains(type)) {
                errorLabel.setText("Row " + (r + 1) + ": invalid Type of Ref '" + type + "'.");
                return null;
            }
            String billName = String.valueOf(tableModel.getValueAt(r, 1)).trim();
            if (!"ON_ACCOUNT".equals(type) && billName.isEmpty()) {
                errorLabel.setText("Row " + (r + 1) + ": Bill Name is required for " + type + ".");
                return null;
            }
            Integer creditDays = null;
            String daysText = String.valueOf(tableModel.getValueAt(r, 2)).trim();
            if (!daysText.isEmpty()) {
                try {
                    creditDays = Integer.parseInt(daysText);
                } catch (NumberFormatException ex) {
                    errorLabel.setText("Row " + (r + 1) + ": invalid Credit Days '" + daysText + "'.");
                    return null;
                }
            }
            LocalDate dueDate = null;
            String dueText = String.valueOf(tableModel.getValueAt(r, 3)).trim();
            if (!dueText.isEmpty()) {
                try {
                    dueDate = LocalDate.parse(dueText);
                } catch (DateTimeParseException ex) {
                    errorLabel.setText("Row " + (r + 1) + ": invalid Due Date (use YYYY-MM-DD).");
                    return null;
                }
            } else if (creditDays != null) {
                dueDate = voucherDate.plusDays(creditDays);
            }
            String side = String.valueOf(tableModel.getValueAt(r, 4)).trim().toUpperCase(Locale.ROOT);
            if (!"DR".equals(side) && !"CR".equals(side)) {
                side = parentSide;
            }
            BigDecimal amount = parseDecimal(String.valueOf(tableModel.getValueAt(r, 5)));
            if (amount.signum() <= 0) {
                errorLabel.setText("Row " + (r + 1) + ": Amount must be strictly positive.");
                return null;
            }
            result.add(new BillAllocationDto(
                null,
                type,
                "ON_ACCOUNT".equals(type) ? null : billName,
                creditDays,
                dueDate,
                side,
                normalizeScale(amount),
                null,
                null,
                null,
                null,
                Boolean.FALSE
            ));
        }
        BigDecimal residual = computeResidual();
        if (residual.compareTo(BigDecimal.ZERO) != 0) {
            errorLabel.setText(
                "Bill-wise total mismatch: residual \u20B9 " + residual.toPlainString()
                    + " must equal 0.00 before accepting."
            );
            return null;
        }
        return List.copyOf(result);
    }

    public DefaultTableModel tableModel() {
        return tableModel;
    }

    public JTable allocationTable() {
        return allocationTable;
    }

    public JComboBox<String> openBillPicker() {
        return openBillPicker;
    }

    public JLabel errorLabel() {
        return errorLabel;
    }

    public JLabel residualLabel() {
        return residualLabel;
    }

    private void stopEditing() {
        if (allocationTable.isEditing() && allocationTable.getCellEditor() != null) {
            allocationTable.getCellEditor().stopCellEditing();
        }
    }

    private static String oppositeSide(String side) {
        return "DR".equals(side) ? "CR" : "DR";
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

    private static BigDecimal normalizeScale(BigDecimal val) {
        return val.setScale(2, RoundingMode.HALF_UP);
    }
}
