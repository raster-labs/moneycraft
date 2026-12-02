package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.BankAllocationDto;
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
import javax.swing.table.DefaultTableModel;

/**
 * Conditional Sub-Allocation Popover #4: Bank Allocations ({@code WF-VCH-011},
 * {@code GAP-W3-SWG-004}).
 *
 * <p>Supports multi-row split instruments across canonical server transaction types (including
 * {@code E_FUND_TRANSFER}), capturing {@code instrumentNo}, {@code instrumentDate}, counterparty
 * {@code bankName}, {@code favouringName}, and distinct {@code transferModeRef} with exact
 * {@link BigDecimal} zero-residual validation against the bank ledger line amount.
 */
public final class BankAllocationDialog extends JPanel {

    public static final Set<String> VALID_TRANSACTION_TYPES = Set.of(
        "CHEQUE", "E_FUND_TRANSFER", "NEFT", "RTGS", "IMPS", "UPI", "DD",
        "CASH_DEPOSIT", "CASH", "CARD", "ECS_NACH", "ECS", "ATM", "BANK_CHARGES", "OTHERS"
    );

    private static final String[] TXN_TYPE_OPTIONS = {
        "CHEQUE", "E_FUND_TRANSFER", "NEFT", "RTGS", "IMPS", "UPI", "DD",
        "CASH_DEPOSIT", "CASH", "CARD", "ECS_NACH", "ECS", "ATM", "BANK_CHARGES", "OTHERS"
    };

    private final UUID bankLedgerId;
    private final String bankLedgerName;
    private final LocalDate voucherDate;
    private final String defaultFavouringName;
    private final String lineSide;
    private final BigDecimal targetAmount;

    private final JLabel headerSummaryLabel;
    private final JLabel residualLabel;
    private final JLabel errorLabel;
    private final DefaultTableModel tableModel;
    private final JTable allocationTable;

    public BankAllocationDialog(
        BrandSwingTheme theme,
        UUID bankLedgerId,
        String bankLedgerName,
        LocalDate voucherDate,
        String defaultFavouringName,
        String lineSide,
        BigDecimal targetAmount,
        List<BankAllocationDto> existingAllocations
    ) {
        super(new BorderLayout(8, 8));
        Objects.requireNonNull(theme, "theme must not be null");
        this.bankLedgerId = bankLedgerId;
        this.bankLedgerName = bankLedgerName == null ? "Bank Account" : bankLedgerName;
        this.voucherDate = voucherDate == null ? LocalDate.now() : voucherDate;
        this.defaultFavouringName = defaultFavouringName == null ? "" : defaultFavouringName.trim();
        this.lineSide = "CR".equalsIgnoreCase(lineSide) ? "CR" : "DR";
        this.targetAmount = normalizeAmount(targetAmount == null ? BigDecimal.ZERO : targetAmount.abs());

        setBackground(BrandSwingTheme.WHITE);
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        setPreferredSize(new Dimension(860, 340));

        this.headerSummaryLabel = new JLabel(
            "Bank Allocations for " + this.bankLedgerName
                + " | Target: \u20B9 " + this.targetAmount.toPlainString() + " " + this.lineSide
        );
        this.headerSummaryLabel.setFont(theme.headingFont(13));
        this.headerSummaryLabel.setForeground(BrandSwingTheme.INK);

        this.residualLabel = new JLabel();
        this.residualLabel.setFont(theme.amountFont(13));

        JPanel topRow = new JPanel(new BorderLayout(8, 0));
        topRow.setBackground(BrandSwingTheme.WHITE);
        topRow.add(headerSummaryLabel, BorderLayout.WEST);
        topRow.add(residualLabel, BorderLayout.EAST);

        JButton addRowBtn = theme.createStyledActionButton("+ Add Instrument", StateTokenRole.ACTION_SECONDARY);
        addRowBtn.addActionListener(e -> addInstrumentRowWithResidual());

        JButton removeRowBtn = theme.createStyledActionButton("Remove Row [Ctrl+D]", StateTokenRole.ACTION_DANGER);
        removeRowBtn.addActionListener(e -> deleteFocusedRow());

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        toolbar.setBackground(BrandSwingTheme.PAPER);
        toolbar.add(addRowBtn);
        toolbar.add(removeRowBtn);

        JPanel north = new JPanel(new BorderLayout(4, 4));
        north.setBackground(BrandSwingTheme.WHITE);
        north.add(topRow, BorderLayout.NORTH);
        north.add(toolbar, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);

        this.tableModel = new DefaultTableModel(
            new Object[]{
                "Transaction Type", "Instrument No.", "Instrument Date",
                "Bank Name", "Favouring Name", "Transfer Mode / Ref", "Amount (\u20B9)"
            },
            0
        );
        this.allocationTable = new JTable(tableModel);
        this.allocationTable.setFont(theme.amountFont(13));
        this.allocationTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.allocationTable.setRowHeight(24);
        this.allocationTable.getColumnModel().getColumn(0).setCellEditor(
            new DefaultCellEditor(new JComboBox<>(TXN_TYPE_OPTIONS))
        );
        this.tableModel.addTableModelListener(e -> recomputeResidualBanner());
        add(new JScrollPane(allocationTable), BorderLayout.CENTER);

        this.errorLabel = new JLabel(" ");
        this.errorLabel.setFont(theme.bodyFont(12));
        this.errorLabel.setForeground(BrandSwingTheme.ERROR);
        add(errorLabel, BorderLayout.SOUTH);

        if (existingAllocations != null && !existingAllocations.isEmpty()) {
            for (BankAllocationDto existing : existingAllocations) {
                tableModel.addRow(new Object[]{
                    existing.transactionType() != null ? existing.transactionType() : "CHEQUE",
                    existing.instrumentNo() != null ? existing.instrumentNo() : "",
                    existing.instrumentDate() != null ? existing.instrumentDate().toString() : this.voucherDate.toString(),
                    existing.bankName() != null ? existing.bankName() : "",
                    existing.favouringName() != null ? existing.favouringName() : this.defaultFavouringName,
                    existing.transferModeRef() != null ? existing.transferModeRef() : "",
                    existing.amount() != null ? normalizeAmount(existing.amount()).toPlainString() : "0.00"
                });
            }
        } else {
            tableModel.addRow(new Object[]{
                "E_FUND_TRANSFER",
                "",
                this.voucherDate.toString(),
                "",
                this.defaultFavouringName,
                "",
                this.targetAmount.toPlainString()
            });
        }
        if (tableModel.getRowCount() > 0) {
            allocationTable.setRowSelectionInterval(0, 0);
        }
        recomputeResidualBanner();
    }

    public void addInstrumentRowWithResidual() {
        stopEditing();
        BigDecimal residual = computeResidual().max(BigDecimal.ZERO);
        tableModel.addRow(new Object[]{
            "CHEQUE",
            "",
            voucherDate.toString(),
            "",
            defaultFavouringName,
            "",
            normalizeAmount(residual).toPlainString()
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
        BigDecimal sum = BigDecimal.ZERO;
        for (int r = 0; r < tableModel.getRowCount(); r++) {
            sum = sum.add(parseDecimal(String.valueOf(tableModel.getValueAt(r, 6))));
        }
        return normalizeAmount(targetAmount.subtract(sum));
    }

    private void recomputeResidualBanner() {
        BigDecimal residual = computeResidual();
        residualLabel.setText("Residual: \u20B9 " + residual.toPlainString());
        residualLabel.setForeground(residual.compareTo(BigDecimal.ZERO) == 0 ? BrandSwingTheme.FOLD : BrandSwingTheme.ERROR);
    }

    public List<BankAllocationDto> validateAndBuild() {
        stopEditing();
        errorLabel.setText(" ");
        if (tableModel.getRowCount() == 0) {
            errorLabel.setText("At least one bank instrument row is required.");
            return null;
        }
        List<BankAllocationDto> result = new ArrayList<>();
        BigDecimal sum = BigDecimal.ZERO;

        for (int r = 0; r < tableModel.getRowCount(); r++) {
            String txnType = String.valueOf(tableModel.getValueAt(r, 0)).trim().toUpperCase(Locale.ROOT);
            if (!VALID_TRANSACTION_TYPES.contains(txnType)) {
                errorLabel.setText("Row " + (r + 1) + ": invalid Transaction Type '" + txnType + "'.");
                return null;
            }
            String instrumentNo = blankToNull(String.valueOf(tableModel.getValueAt(r, 1)));
            String dateText = String.valueOf(tableModel.getValueAt(r, 2)).trim();
            LocalDate instDate = voucherDate;
            if (!dateText.isEmpty()) {
                try {
                    instDate = LocalDate.parse(dateText);
                } catch (DateTimeParseException ex) {
                    errorLabel.setText("Row " + (r + 1) + ": invalid Instrument Date (use YYYY-MM-DD).");
                    return null;
                }
            }
            String bankName = blankToNull(String.valueOf(tableModel.getValueAt(r, 3)));
            String favouringName = blankToNull(String.valueOf(tableModel.getValueAt(r, 4)));
            String transferModeRef = blankToNull(String.valueOf(tableModel.getValueAt(r, 5)));
            BigDecimal amount = normalizeAmount(parseDecimal(String.valueOf(tableModel.getValueAt(r, 6))));
            if (amount.signum() <= 0) {
                errorLabel.setText("Row " + (r + 1) + ": Instrument amount must be strictly positive.");
                return null;
            }
            sum = sum.add(amount);
            result.add(new BankAllocationDto(
                null,
                bankLedgerId,
                txnType,
                instrumentNo,
                instDate,
                null,
                favouringName,
                bankName,
                transferModeRef,
                lineSide,
                amount,
                "UNRECONCILED"
            ));
        }

        if (sum.compareTo(targetAmount) != 0) {
            errorLabel.setText(
                "Bank allocation total \u20B9 " + sum.toPlainString()
                    + " must equal line amount \u20B9 " + targetAmount.toPlainString() + "."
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

    public JLabel errorLabel() {
        return errorLabel;
    }

    private void stopEditing() {
        if (allocationTable.isEditing() && allocationTable.getCellEditor() != null) {
            allocationTable.getCellEditor().stopCellEditing();
        }
    }

    private static String blankToNull(String raw) {
        if (raw == null || raw.isBlank() || "null".equals(raw)) {
            return null;
        }
        return raw.trim();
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
