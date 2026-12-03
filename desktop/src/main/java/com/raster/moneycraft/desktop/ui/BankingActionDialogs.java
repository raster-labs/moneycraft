package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.BankingDtos;
import com.raster.moneycraft.desktop.client.dto.BillAllocationDto;
import com.raster.moneycraft.desktop.client.dto.CompanyF12ConfigDto;
import com.raster.moneycraft.desktop.client.dto.LedgerDto;
import com.raster.moneycraft.desktop.keyboard.StateTokenRole;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;

/**
 * Clean modular Swing dialog panels for all Wave 7 Banking, Auto-BRS, Cheque Book/Register/Print,
 * Cash Deposit Slip Denominations, Post-Dated Regularization, and Offline-First OCR Staging modals
 * ({@code W7-SWG-003}..{@code W7-SWG-008}).
 *
 * <p>Uses {@link BigDecimal} exclusively for all monetary, denomination, GST, and millimetre math.
 */
public final class BankingActionDialogs {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private BankingActionDialogs() {
    }

    // =========================================================================
    // 1. Bank Statement Import Dialog (`banking.statementImport`)
    // =========================================================================

    public static final class StatementImportPanel extends JPanel {
        private final JComboBox<String> formatCombo;
        private final JTextField fileNameField;
        private final JTextField fromDateField;
        private final JTextField toDateField;
        private final JTextField openingBalanceField;
        private final JTextField closingBalanceField;
        private final JTextArea rawContentArea;
        private final JLabel fileStatusLabel;
        private String loadedBase64Content;

        public StatementImportPanel(
            BrandSwingTheme theme,
            String bankLedgerName,
            LocalDate defaultFrom,
            LocalDate defaultTo
        ) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(660, 420));

            JLabel hdr = new JLabel("Import Bank Statement — " + safeStr(bankLedgerName, "Bank Account"));
            hdr.setFont(theme.headingFont(13));
            add(hdr, BorderLayout.NORTH);

            this.formatCombo = new JComboBox<>(new String[]{"CSV", "MT940", "CAMT_053", "EXCEL"});
            this.formatCombo.setFont(theme.bodyFont(12));
            this.fileNameField = new JTextField("bank-statement.csv", 24);
            this.fromDateField = new JTextField(defaultFrom != null ? defaultFrom.toString() : "2026-04-01", 12);
            this.toDateField = new JTextField(defaultTo != null ? defaultTo.toString() : "2026-04-30", 12);
            this.openingBalanceField = new JTextField("", 12);
            this.openingBalanceField.setFont(theme.amountFont(12));
            this.closingBalanceField = new JTextField("", 12);
            this.closingBalanceField.setFont(theme.amountFont(12));
            this.rawContentArea = new JTextArea(
                "Date,Value Date,Description,Instrument No,Withdrawal,Deposit,Balance\n", 8, 52
            );
            this.rawContentArea.setFont(theme.identifierMonoFont(12));
            this.fileStatusLabel = new JLabel("Paste statement rows or choose CSV / MT940 / CAMT.053 / .xlsx file");
            this.fileStatusLabel.setFont(theme.bodyFont(11));

            JButton chooseFileBtn = theme.createStyledActionButton("Choose File...", StateTokenRole.ACTION_SECONDARY);
            chooseFileBtn.addActionListener(e -> chooseStatementFile());

            JPanel form = new JPanel(new GridLayout(0, 2, 8, 4));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("Source Format:"));
            form.add(formatCombo);
            form.add(new JLabel("File Name:"));
            JPanel fileRow = new JPanel(new BorderLayout(4, 0));
            fileRow.setBackground(BrandSwingTheme.WHITE);
            fileRow.add(fileNameField, BorderLayout.CENTER);
            fileRow.add(chooseFileBtn, BorderLayout.EAST);
            form.add(fileRow);
            form.add(new JLabel("Statement From Date (YYYY-MM-DD):"));
            form.add(fromDateField);
            form.add(new JLabel("Statement To Date (YYYY-MM-DD):"));
            form.add(toDateField);
            form.add(new JLabel("Opening Balance (optional \u20B9):"));
            form.add(openingBalanceField);
            form.add(new JLabel("Closing Balance (optional \u20B9):"));
            form.add(closingBalanceField);

            JPanel center = new JPanel(new BorderLayout(6, 6));
            center.setBackground(BrandSwingTheme.WHITE);
            center.add(form, BorderLayout.NORTH);
            center.add(new JScrollPane(rawContentArea), BorderLayout.CENTER);
            center.add(fileStatusLabel, BorderLayout.SOUTH);
            add(center, BorderLayout.CENTER);
        }

        private void chooseStatementFile() {
            JFileChooser chooser = new JFileChooser();
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
                try {
                    byte[] bytes = Files.readAllBytes(chooser.getSelectedFile().toPath());
                    String name = chooser.getSelectedFile().getName();
                    fileNameField.setText(name);
                    String lower = name.toLowerCase(java.util.Locale.ROOT);
                    if (lower.endsWith(".xlsx") || lower.endsWith(".xls")) {
                        formatCombo.setSelectedItem("EXCEL");
                        loadedBase64Content = Base64.getEncoder().encodeToString(bytes);
                        rawContentArea.setText("");
                        fileStatusLabel.setText("Loaded Excel workbook (" + bytes.length + " bytes, Base64 encoded)");
                    } else {
                        if (lower.endsWith(".xml")) {
                            formatCombo.setSelectedItem("CAMT_053");
                        } else if (lower.endsWith(".mt940") || lower.endsWith(".sta")) {
                            formatCombo.setSelectedItem("MT940");
                        } else {
                            formatCombo.setSelectedItem("CSV");
                        }
                        loadedBase64Content = Base64.getEncoder().encodeToString(bytes);
                        rawContentArea.setText(new String(bytes, StandardCharsets.UTF_8));
                        fileStatusLabel.setText("Loaded file '" + name + "' (" + bytes.length + " bytes)");
                    }
                } catch (IOException ex) {
                    fileStatusLabel.setText("Failed reading file: " + ex.getMessage());
                }
            }
        }

        public JComboBox<String> formatCombo() {
            return formatCombo;
        }

        public JTextField fileNameField() {
            return fileNameField;
        }

        public JTextArea rawContentArea() {
            return rawContentArea;
        }

        public void setBase64Content(String base64) {
            this.loadedBase64Content = base64;
        }

        public BankingDtos.ImportBankStatementRequest buildRequest(UUID bankLedgerId) {
            if (bankLedgerId == null) {
                throw new IllegalArgumentException("Select a valid Bank Ledger before importing a statement.");
            }
            String fmt = String.valueOf(formatCombo.getSelectedItem());
            String raw = rawContentArea.getText();
            String base64 = loadedBase64Content;
            if ((raw == null || raw.isBlank()) && (base64 == null || base64.isBlank())) {
                throw new IllegalArgumentException("Statement content or uploaded file is required.");
            }
            if (base64 == null && raw != null && !raw.isBlank()) {
                base64 = Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
            }
            return new BankingDtos.ImportBankStatementRequest(
                bankLedgerId,
                safeStr(fileNameField.getText(), "statement.csv"),
                fmt,
                fmt,
                raw != null && !raw.isBlank() ? raw : null,
                raw != null && !raw.isBlank() ? raw : null,
                parseOptionalDate(fromDateField.getText()),
                parseOptionalDate(toDateField.getText()),
                parseOptionalDecimalString(openingBalanceField.getText()),
                parseOptionalDecimalString(closingBalanceField.getText()),
                null,
                base64
            );
        }
    }

    // =========================================================================
    // 2. BRS F12 Configure Dialog (`banking.brsConfigure`)
    // =========================================================================

    public static final class BrsConfigurePanel extends JPanel {
        private final JCheckBox includeReconciledCheck;
        private final JCheckBox showRemarksCheck;
        private final JCheckBox showFavouringNameCheck;
        private final JSpinner dateToleranceSpinner;
        private final JCheckBox autoStageProbableCheck;

        public BrsConfigurePanel(BrandSwingTheme theme, CompanyF12ConfigDto.BankingBrsF12ConfigDto current) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(520, 220));

            CompanyF12ConfigDto.BankingBrsF12ConfigDto cfg = current != null
                ? current : CompanyF12ConfigDto.BankingBrsF12ConfigDto.defaults();
            this.includeReconciledCheck = new JCheckBox("Include Reconciled Transactions", cfg.includeReconciled());
            this.includeReconciledCheck.setBackground(BrandSwingTheme.WHITE);
            this.showRemarksCheck = new JCheckBox("Show Remarks / Narration", cfg.showRemarks());
            this.showRemarksCheck.setBackground(BrandSwingTheme.WHITE);
            this.showFavouringNameCheck = new JCheckBox("Show Favouring Name & Bank", cfg.showFavouringName());
            this.showFavouringNameCheck.setBackground(BrandSwingTheme.WHITE);
            this.dateToleranceSpinner = new JSpinner(new SpinnerNumberModel(cfg.defaultDateToleranceDays(), 0, 30, 1));
            this.autoStageProbableCheck = new JCheckBox(
                "Stage Probable Matches as SUGGESTED", cfg.autoStageProbableMatches()
            );
            this.autoStageProbableCheck.setBackground(BrandSwingTheme.WHITE);

            add(new JLabel("Reconciled Rows:"));
            add(includeReconciledCheck);
            add(new JLabel("Narration & Remarks:"));
            add(showRemarksCheck);
            add(new JLabel("Favouring Name:"));
            add(showFavouringNameCheck);
            add(new JLabel("Auto-Match Date Tolerance (0..30 days):"));
            add(dateToleranceSpinner);
            add(new JLabel("Potential Matches Staging:"));
            add(autoStageProbableCheck);
        }

        public JCheckBox includeReconciledCheck() {
            return includeReconciledCheck;
        }

        public JCheckBox showRemarksCheck() {
            return showRemarksCheck;
        }

        public JCheckBox showFavouringNameCheck() {
            return showFavouringNameCheck;
        }

        public JSpinner dateToleranceSpinner() {
            return dateToleranceSpinner;
        }

        public CompanyF12ConfigDto.BankingBrsF12ConfigDto buildConfig() {
            return new CompanyF12ConfigDto.BankingBrsF12ConfigDto(
                includeReconciledCheck.isSelected(),
                showRemarksCheck.isSelected(),
                showFavouringNameCheck.isSelected(),
                ((Number) dateToleranceSpinner.getValue()).intValue(),
                autoStageProbableCheck.isSelected()
            );
        }
    }

    // =========================================================================
    // 3. Manual BRS Bank Date Set / Clear Dialog (`banking.brs`)
    // =========================================================================

    public static final class ManualReconcilePanel extends JPanel {
        private final JTextField bankDateField;
        private final JCheckBox clearBankDateCheck;

        public ManualReconcilePanel(BrandSwingTheme theme, BankingDtos.BrsAllocationRowDto row) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(480, 160));

            String initialDate = row != null && row.bankersDate() != null
                ? row.bankersDate().toString()
                : (row != null && row.voucherDate() != null ? row.voucherDate().toString() : LocalDate.now().toString());
            this.bankDateField = new JTextField(initialDate, 14);
            this.clearBankDateCheck = new JCheckBox("Clear Bank Date (Unreconcile)", false);
            this.clearBankDateCheck.setBackground(BrandSwingTheme.WHITE);

            add(new JLabel("Voucher / Instrument:"));
            add(new JLabel(row != null ? safeStr(row.voucherNumber(), "-") + " | \u20B9 " + safeStr(row.amount(), "0.00") : "-"));
            add(new JLabel("Bank Date (YYYY-MM-DD):"));
            add(bankDateField);
            add(new JLabel("Unreconcile Option:"));
            add(clearBankDateCheck);
        }

        public JTextField bankDateField() {
            return bankDateField;
        }

        public JCheckBox clearBankDateCheck() {
            return clearBankDateCheck;
        }

        public BankingDtos.ManualReconcileBrsRequest buildRequest(
            UUID bankAllocationId,
            LocalDate asOfDate,
            boolean includeReconciled
        ) {
            boolean clear = clearBankDateCheck.isSelected();
            LocalDate parsed = clear ? null : parseRequiredDate(bankDateField.getText(), "Bank Date");
            return new BankingDtos.ManualReconcileBrsRequest(
                bankAllocationId, parsed, null, clear, asOfDate, includeReconciled
            );
        }
    }

    // =========================================================================
    // 4. Create Single / Consolidated Multi-Entry Bank Voucher Dialog (`banking.brsCreateVoucher`)
    // =========================================================================

    public static final class CreateVoucherFromBankLinesPanel extends JPanel {
        private final List<BankingDtos.BrsStatementLineDto> selectedLines;
        private final List<LedgerDto> partyLedgers;
        private final BigDecimal targetTotal;
        private final JComboBox<String> voucherTypeCombo;
        private final JTextField voucherDateField;
        private final JTextField narrationField;
        private final DefaultTableModel allocModel;
        private final JTable allocTable;
        private final JLabel balanceStatusLabel;
        private final JComboBox<String> ledgerPickerCombo;
        private final JTextField allocAmountField;
        private final JComboBox<String> billRefTypeCombo;
        private final JTextField billRefNameField;
        private final List<UUID> rowLedgerIds = new ArrayList<>();
        private final Map<Integer, List<BillAllocationDto>> rowBillAllocations = new LinkedHashMap<>();

        public CreateVoucherFromBankLinesPanel(
            BrandSwingTheme theme,
            List<BankingDtos.BrsStatementLineDto> selectedLines,
            List<LedgerDto> partyLedgers
        ) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(760, 440));
            this.selectedLines = List.copyOf(selectedLines);
            this.partyLedgers = partyLedgers == null ? List.of() : List.copyOf(partyLedgers);

            BigDecimal sumW = ZERO;
            BigDecimal sumD = ZERO;
            LocalDate latestDate = LocalDate.now();
            StringBuilder nar = new StringBuilder();
            for (BankingDtos.BrsStatementLineDto l : this.selectedLines) {
                sumW = sumW.add(BankingReportRenderer.parseDec(l.withdrawalAmount()));
                sumD = sumD.add(BankingReportRenderer.parseDec(l.depositAmount()));
                LocalDate d = l.valueDate() != null ? l.valueDate() : l.txnDate();
                if (d != null) {
                    latestDate = d;
                }
                if (nar.length() > 0) {
                    nar.append(" ; ");
                }
                nar.append(safeStr(l.description(), "Bank line #" + l.lineNo()));
            }
            boolean isWithdrawal = sumW.compareTo(sumD) >= 0;
            this.targetTotal = isWithdrawal ? sumW : sumD;

            JLabel hdr = new JLabel(
                "Create " + (this.selectedLines.size() > 1 ? "Consolidated (" + this.selectedLines.size() + " lines) " : "")
                    + "Bank Voucher — Target: \u20B9 " + targetTotal.toPlainString()
            );
            hdr.setFont(theme.headingFont(13));
            add(hdr, BorderLayout.NORTH);

            this.voucherTypeCombo = new JComboBox<>(new String[]{"Payment", "Receipt", "Contra"});
            this.voucherTypeCombo.setSelectedItem(isWithdrawal ? "Payment" : "Receipt");
            this.voucherDateField = new JTextField(latestDate.toString(), 12);
            this.narrationField = new JTextField(nar.toString(), 40);

            JPanel topForm = new JPanel(new GridLayout(0, 2, 8, 4));
            topForm.setBackground(BrandSwingTheme.WHITE);
            topForm.add(new JLabel("Voucher Type:"));
            topForm.add(voucherTypeCombo);
            topForm.add(new JLabel("Voucher Date (YYYY-MM-DD):"));
            topForm.add(voucherDateField);
            topForm.add(new JLabel("Narration:"));
            topForm.add(narrationField);

            this.allocModel = new DefaultTableModel(
                new String[]{"Counterparty / Expense Ledger", "Amount (\u20B9)", "Bill Ref Type", "Bill Ref Name"},
                0
            );
            this.allocTable = new JTable(allocModel);
            this.allocTable.setFont(theme.amountFont(12));
            this.allocTable.setRowHeight(22);

            this.ledgerPickerCombo = new JComboBox<>();
            for (LedgerDto l : this.partyLedgers) {
                ledgerPickerCombo.addItem(l.name() + (l.groupName() != null ? " [" + l.groupName() + "]" : ""));
            }
            this.allocAmountField = new JTextField(targetTotal.toPlainString(), 10);
            this.allocAmountField.setFont(theme.amountFont(12));
            this.billRefTypeCombo = new JComboBox<>(new String[]{"NONE", "AGST_REF", "NEW_REF", "ADVANCE", "ON_ACCOUNT"});
            this.billRefNameField = new JTextField("", 14);

            JButton addRowBtn = theme.createStyledActionButton("+ Add Allocation", StateTokenRole.ACTION_SECONDARY);
            addRowBtn.addActionListener(e -> addCurrentAllocationRow());
            JButton removeRowBtn = theme.createStyledActionButton("Remove Row", StateTokenRole.ACTION_DANGER);
            removeRowBtn.addActionListener(e -> removeSelectedAllocationRow());

            JPanel addBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4));
            addBar.setBackground(BrandSwingTheme.PAPER);
            addBar.add(ledgerPickerCombo);
            addBar.add(new JLabel("\u20B9"));
            addBar.add(allocAmountField);
            addBar.add(billRefTypeCombo);
            addBar.add(billRefNameField);
            addBar.add(addRowBtn);
            addBar.add(removeRowBtn);

            this.balanceStatusLabel = new JLabel();
            this.balanceStatusLabel.setFont(theme.amountFont(12));

            JPanel center = new JPanel(new BorderLayout(6, 6));
            center.setBackground(BrandSwingTheme.WHITE);
            center.add(topForm, BorderLayout.NORTH);
            JPanel mid = new JPanel(new BorderLayout(4, 4));
            mid.setBackground(BrandSwingTheme.WHITE);
            mid.add(addBar, BorderLayout.NORTH);
            mid.add(new JScrollPane(allocTable), BorderLayout.CENTER);
            mid.add(balanceStatusLabel, BorderLayout.SOUTH);
            center.add(mid, BorderLayout.CENTER);
            add(center, BorderLayout.CENTER);

            if (!this.partyLedgers.isEmpty()) {
                addAllocationRow(this.partyLedgers.get(0).id(), this.partyLedgers.get(0).name(),
                    targetTotal, "NONE", "");
            } else {
                refreshBalanceStatus();
            }
        }

        public void addAllocationRow(
            UUID ledgerId,
            String ledgerName,
            BigDecimal amount,
            String billRefType,
            String billRefName
        ) {
            BigDecimal normalized = amount == null ? ZERO : amount.setScale(2, RoundingMode.HALF_UP);
            int idx = allocModel.getRowCount();
            rowLedgerIds.add(ledgerId);
            allocModel.addRow(new Object[]{
                ledgerName,
                normalized.toPlainString(),
                billRefType == null ? "NONE" : billRefType,
                billRefName == null ? "" : billRefName
            });
            if (billRefType != null && !"NONE".equalsIgnoreCase(billRefType)) {
                String side = "Payment".equalsIgnoreCase(String.valueOf(voucherTypeCombo.getSelectedItem())) ? "DR" : "CR";
                rowBillAllocations.put(idx, List.of(new BillAllocationDto(
                    null,
                    billRefType.toUpperCase(java.util.Locale.ROOT),
                    safeStr(billRefName, "BANK-REF-" + (idx + 1)),
                    null, null,
                    side,
                    normalized,
                    null, null, null, null, false
                )));
            }
            refreshBalanceStatus();
        }

        public void clearAllocationRows() {
            allocModel.setRowCount(0);
            rowLedgerIds.clear();
            rowBillAllocations.clear();
            refreshBalanceStatus();
        }

        private void addCurrentAllocationRow() {
            int selIdx = ledgerPickerCombo.getSelectedIndex();
            if (selIdx < 0 || selIdx >= partyLedgers.size()) {
                return;
            }
            LedgerDto ledger = partyLedgers.get(selIdx);
            BigDecimal amt = BankingReportRenderer.parseDec(allocAmountField.getText());
            if (amt.compareTo(BigDecimal.ZERO) <= 0) {
                return;
            }
            addAllocationRow(
                ledger.id(), ledger.name(), amt,
                String.valueOf(billRefTypeCombo.getSelectedItem()),
                billRefNameField.getText().trim()
            );
        }

        private void removeSelectedAllocationRow() {
            int row = allocTable.getSelectedRow();
            if (row >= 0 && row < allocModel.getRowCount()) {
                allocModel.removeRow(row);
                rowLedgerIds.remove(row);
                rowBillAllocations.remove(row);
                refreshBalanceStatus();
            }
        }

        private void refreshBalanceStatus() {
            BigDecimal allocated = ZERO;
            for (int r = 0; r < allocModel.getRowCount(); r++) {
                allocated = allocated.add(BankingReportRenderer.parseDec(String.valueOf(allocModel.getValueAt(r, 1))));
            }
            BigDecimal diff = targetTotal.subtract(allocated).setScale(2, RoundingMode.HALF_UP);
            balanceStatusLabel.setText(
                "Target: \u20B9 " + targetTotal.toPlainString()
                    + " | Allocated: \u20B9 " + allocated.toPlainString()
                    + " | Variance: \u20B9 " + diff.toPlainString()
            );
            balanceStatusLabel.setForeground(
                diff.compareTo(BigDecimal.ZERO) == 0 ? BrandSwingTheme.FOLD : BrandSwingTheme.ERROR
            );
        }

        public JComboBox<String> voucherTypeCombo() {
            return voucherTypeCombo;
        }

        public JTextField narrationField() {
            return narrationField;
        }

        public BankingDtos.CreateVoucherFromBankLinesRequest buildRequest(UUID bankLedgerId) {
            if (bankLedgerId == null) {
                throw new IllegalArgumentException("Bank ledger is required.");
            }
            List<UUID> lineIds = selectedLines.stream().map(BankingDtos.BrsStatementLineDto::id).toList();
            List<BankingDtos.BrsCounterpartyAllocationInput> inputs = new ArrayList<>();
            BigDecimal sum = ZERO;
            String vchType = String.valueOf(voucherTypeCombo.getSelectedItem());
            String billSide = "Payment".equalsIgnoreCase(vchType) ? "DR" : "CR";
            for (int r = 0; r < allocModel.getRowCount(); r++) {
                UUID lid = rowLedgerIds.get(r);
                BigDecimal amt = BankingReportRenderer.parseDec(String.valueOf(allocModel.getValueAt(r, 1)));
                sum = sum.add(amt);
                List<BillAllocationDto> bills = rowBillAllocations.getOrDefault(r, List.of());
                if (bills.isEmpty()) {
                    String refType = String.valueOf(allocModel.getValueAt(r, 2));
                    String refName = String.valueOf(allocModel.getValueAt(r, 3));
                    if (refType != null && !"NONE".equalsIgnoreCase(refType)) {
                        bills = List.of(new BillAllocationDto(
                            null,
                            refType.toUpperCase(java.util.Locale.ROOT),
                            safeStr(refName, "BANK-BILL-" + (r + 1)),
                            null, null, billSide, amt,
                            null, null, null, null, false
                        ));
                    }
                }
                inputs.add(new BankingDtos.BrsCounterpartyAllocationInput(
                    lid, amt.toPlainString(), narrationField.getText().trim(), bills, List.of()
                ));
            }
            if (inputs.isEmpty() || sum.compareTo(targetTotal) != 0) {
                throw new IllegalArgumentException(
                    "Counterparty allocations (\u20B9 " + sum.toPlainString()
                        + ") must equal consolidated bank total (\u20B9 " + targetTotal.toPlainString() + ")."
                );
            }
            return new BankingDtos.CreateVoucherFromBankLinesRequest(
                bankLedgerId,
                lineIds,
                lineIds.size() == 1 ? lineIds.get(0) : null,
                vchType,
                parseRequiredDate(voucherDateField.getText(), "Voucher Date"),
                narrationField.getText().trim(),
                inputs
            );
        }
    }

    // =========================================================================
    // 5. Create Cheque Book Dialog (`banking.chequeBookCreate`)
    // =========================================================================

    public static final class ChequeBookCreatePanel extends JPanel {
        private final List<LedgerDto> bankLedgers;
        private final JComboBox<String> bankLedgerCombo;
        private final JTextField bookNameField;
        private final JTextField prefixField;
        private final JTextField fromNumberField;
        private final JTextField toNumberField;
        private final JLabel leafCountLabel;

        public ChequeBookCreatePanel(BrandSwingTheme theme, List<LedgerDto> bankLedgers, UUID preselectedBankId) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(520, 240));
            this.bankLedgers = bankLedgers == null ? List.of() : List.copyOf(bankLedgers);

            this.bankLedgerCombo = new JComboBox<>();
            int selectedIdx = 0;
            for (int i = 0; i < this.bankLedgers.size(); i++) {
                LedgerDto l = this.bankLedgers.get(i);
                bankLedgerCombo.addItem(l.name());
                if (preselectedBankId != null && preselectedBankId.equals(l.id())) {
                    selectedIdx = i;
                }
            }
            if (bankLedgerCombo.getItemCount() > 0) {
                bankLedgerCombo.setSelectedIndex(selectedIdx);
            }
            this.bookNameField = new JTextField("Main Cheque Book", 20);
            this.prefixField = new JTextField("", 8);
            this.fromNumberField = new JTextField("100001", 12);
            this.toNumberField = new JTextField("100050", 12);
            this.leafCountLabel = new JLabel("50 leaves");
            this.leafCountLabel.setFont(theme.amountFont(12));

            DocumentListener calcListener = simpleDocListener(this::updateLeafCount);
            fromNumberField.getDocument().addDocumentListener(calcListener);
            toNumberField.getDocument().addDocumentListener(calcListener);

            add(new JLabel("Bank Account Ledger:"));
            add(bankLedgerCombo);
            add(new JLabel("Cheque Book Name:"));
            add(bookNameField);
            add(new JLabel("Cheque Prefix (optional):"));
            add(prefixField);
            add(new JLabel("From Number (numeric):"));
            add(fromNumberField);
            add(new JLabel("To Number (numeric):"));
            add(toNumberField);
            add(new JLabel("Total Leaves:"));
            add(leafCountLabel);
            updateLeafCount();
        }

        private void updateLeafCount() {
            try {
                long from = Long.parseLong(fromNumberField.getText().trim());
                long to = Long.parseLong(toNumberField.getText().trim());
                long count = to - from + 1L;
                leafCountLabel.setText(count > 0 ? count + " leaves" : "Invalid range");
            } catch (NumberFormatException ex) {
                leafCountLabel.setText("Enter valid numbers");
            }
        }

        public JComboBox<String> bankLedgerCombo() {
            return bankLedgerCombo;
        }

        public JTextField bookNameField() {
            return bookNameField;
        }

        public JTextField prefixField() {
            return prefixField;
        }

        public JTextField fromNumberField() {
            return fromNumberField;
        }

        public JTextField toNumberField() {
            return toNumberField;
        }

        public BankingDtos.CreateChequeBookRequest buildRequest() {
            int idx = bankLedgerCombo.getSelectedIndex();
            if (idx < 0 || idx >= bankLedgers.size()) {
                throw new IllegalArgumentException("Select a valid Bank Ledger.");
            }
            long from = Long.parseLong(fromNumberField.getText().trim());
            long to = Long.parseLong(toNumberField.getText().trim());
            if (to < from || (to - from + 1L) > 10_000L) {
                throw new IllegalArgumentException("Cheque range must contain 1..10,000 leaves.");
            }
            String pref = prefixField.getText().trim();
            return new BankingDtos.CreateChequeBookRequest(
                bankLedgers.get(idx).id(),
                safeStr(bookNameField.getText(), "Cheque Book"),
                pref.isEmpty() ? null : pref,
                from,
                to
            );
        }
    }

    // =========================================================================
    // 6. Cheque Status / Reject Reason Dialog (`banking.chequeStatus` / `banking.ocrReject`)
    // =========================================================================

    public static final class StatusReasonPanel extends JPanel {
        private final JComboBox<String> statusCombo;
        private final JTextField reasonField;
        private final int minReasonLen;

        public StatusReasonPanel(
            BrandSwingTheme theme,
            String promptTitle,
            String[] statusOptions,
            String initialStatus,
            int minReasonLen
        ) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(500, 150));
            this.minReasonLen = minReasonLen;

            this.statusCombo = new JComboBox<>(statusOptions);
            if (initialStatus != null) {
                statusCombo.setSelectedItem(initialStatus);
            }
            this.reasonField = new JTextField("", 30);

            add(new JLabel(promptTitle));
            add(statusCombo);
            add(new JLabel("Mandatory Reason (min " + minReasonLen + " chars):"));
            add(reasonField);
        }

        public JComboBox<String> statusCombo() {
            return statusCombo;
        }

        public JTextField reasonField() {
            return reasonField;
        }

        public String selectedStatus() {
            return String.valueOf(statusCombo.getSelectedItem());
        }

        public String validatedReason() {
            String r = reasonField.getText() == null ? "" : reasonField.getText().trim();
            if (r.length() < minReasonLen) {
                throw new IllegalArgumentException("Reason must be at least " + minReasonLen + " characters.");
            }
            return r;
        }
    }

    // =========================================================================
    // 7. CTS-2010 Cheque Printing Dimensions Dialog (`banking.chequePrintConfig`)
    // =========================================================================

    public static final class ChequePrintConfigPanel extends JPanel {
        private final JComboBox<String> presetCombo;
        private final JTextField widthMmField;
        private final JTextField heightMmField;
        private final JCheckBox crossAccountPayeeCheck;
        private final JTextField crossTextField;
        private final JCheckBox printCompanyNameCheck;
        private final JTextField signatoryField;
        private final JTextField payeeXField;
        private final JTextField payeeYField;
        private final JTextField dateXField;
        private final JTextField dateYField;
        private final JTextField dateSpacingField;
        private final JTextField amtWordsXField;
        private final JTextField amtWordsYField;
        private final JTextField amtWordsLine2YField;
        private final JTextField amtFigXField;
        private final JTextField amtFigYField;
        private final JTextField fontSizeField;
        private final JCheckBox omitDateCheck;
        private final JCheckBox stampPrintedCheck;

        public ChequePrintConfigPanel(BrandSwingTheme theme, BankingDtos.ChequePrintConfigDto cfg) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(620, 420));

            BankingDtos.ChequePrintConfigDto c = cfg != null
                ? cfg : BankingDtos.ChequePrintConfigDto.cts2010Defaults(null, null, "Bank");
            this.presetCombo = new JComboBox<>(new String[]{
                "CTS_2010_STANDARD", "HDFC_CTS_2010", "ICICI_CTS_2010", "SBI_CTS_2010", "AXIS_CTS_2010", "CUSTOM"
            });
            this.presetCombo.setSelectedItem(safeStr(c.templateCode(), "CTS_2010_STANDARD"));
            this.widthMmField = new JTextField(safeStr(c.widthMm(), "203.00"), 8);
            this.heightMmField = new JTextField(safeStr(c.heightMm(), "93.00"), 8);
            this.crossAccountPayeeCheck = new JCheckBox("Print Diagonal A/C PAYEE Crossing", c.crossAccountPayee());
            this.crossAccountPayeeCheck.setBackground(BrandSwingTheme.WHITE);
            this.crossTextField = new JTextField(safeStr(c.crossText(), "A/C PAYEE ONLY"), 18);
            this.printCompanyNameCheck = new JCheckBox("Print Company & Signatory Block", c.printCompanyName());
            this.printCompanyNameCheck.setBackground(BrandSwingTheme.WHITE);
            this.signatoryField = new JTextField(safeStr(c.signatoryLabel(), "For Company — Authorised Signatory"), 24);
            this.payeeXField = new JTextField(safeStr(c.payeeXMm(), "25.00"), 8);
            this.payeeYField = new JTextField(safeStr(c.payeeYMm(), "24.00"), 8);
            this.dateXField = new JTextField(safeStr(c.dateXMm(), "156.00"), 8);
            this.dateYField = new JTextField(safeStr(c.dateYMm(), "10.00"), 8);
            this.dateSpacingField = new JTextField(safeStr(c.dateBoxSpacingMm(), "5.50"), 8);
            this.amtWordsXField = new JTextField(safeStr(c.amountWordsXMm(), "32.00"), 8);
            this.amtWordsYField = new JTextField(safeStr(c.amountWordsYMm(), "35.00"), 8);
            this.amtWordsLine2YField = new JTextField(safeStr(c.amountWordsLine2YMm(), "43.00"), 8);
            this.amtFigXField = new JTextField(safeStr(c.amountFiguresXMm(), "155.00"), 8);
            this.amtFigYField = new JTextField(safeStr(c.amountFiguresYMm(), "38.00"), 8);
            this.fontSizeField = new JTextField(safeStr(c.fontSizePt(), "10.00"), 8);
            this.omitDateCheck = new JCheckBox("Omit Date on Printed Cheque", false);
            this.omitDateCheck.setBackground(BrandSwingTheme.WHITE);
            this.stampPrintedCheck = new JCheckBox("Stamp Printed Timestamp on Cheque Leaf", true);
            this.stampPrintedCheck.setBackground(BrandSwingTheme.WHITE);

            JPanel form = new JPanel(new GridLayout(0, 4, 6, 4));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("CTS-2010 Preset:"));
            form.add(presetCombo);
            form.add(new JLabel("Font Size (pt):"));
            form.add(fontSizeField);
            form.add(new JLabel("Width (mm):"));
            form.add(widthMmField);
            form.add(new JLabel("Height (mm):"));
            form.add(heightMmField);
            form.add(new JLabel("Payee X (mm):"));
            form.add(payeeXField);
            form.add(new JLabel("Payee Y (mm):"));
            form.add(payeeYField);
            form.add(new JLabel("Date X (mm):"));
            form.add(dateXField);
            form.add(new JLabel("Date Y (mm):"));
            form.add(dateYField);
            form.add(new JLabel("Date Box Spacing (mm):"));
            form.add(dateSpacingField);
            form.add(new JLabel("Crossing Text:"));
            form.add(crossTextField);
            form.add(new JLabel("Amt Words X (mm):"));
            form.add(amtWordsXField);
            form.add(new JLabel("Amt Words Y1 (mm):"));
            form.add(amtWordsYField);
            form.add(new JLabel("Amt Words Y2 (mm):"));
            form.add(amtWordsLine2YField);
            form.add(new JLabel("Signatory Label:"));
            form.add(signatoryField);
            form.add(new JLabel("Amt Figures X (mm):"));
            form.add(amtFigXField);
            form.add(new JLabel("Amt Figures Y (mm):"));
            form.add(amtFigYField);
            form.add(crossAccountPayeeCheck);
            form.add(printCompanyNameCheck);
            form.add(omitDateCheck);
            form.add(stampPrintedCheck);
            add(new JScrollPane(form), BorderLayout.CENTER);
        }

        public JComboBox<String> presetCombo() {
            return presetCombo;
        }

        public JTextField widthMmField() {
            return widthMmField;
        }

        public JTextField heightMmField() {
            return heightMmField;
        }

        public JCheckBox omitDateCheck() {
            return omitDateCheck;
        }

        public JCheckBox stampPrintedCheck() {
            return stampPrintedCheck;
        }

        public BankingDtos.UpsertChequePrintConfigRequest buildRequest() {
            BigDecimal w = parsePositiveDecimal(widthMmField.getText(), "Width (mm)");
            BigDecimal h = parsePositiveDecimal(heightMmField.getText(), "Height (mm)");
            return new BankingDtos.UpsertChequePrintConfigRequest(
                String.valueOf(presetCombo.getSelectedItem()),
                w.toPlainString(),
                h.toPlainString(),
                crossAccountPayeeCheck.isSelected(),
                safeStr(crossTextField.getText(), "A/C PAYEE ONLY"),
                printCompanyNameCheck.isSelected(),
                signatoryField.getText().trim(),
                parsePositiveDecimal(payeeXField.getText(), "Payee X").toPlainString(),
                parsePositiveDecimal(payeeYField.getText(), "Payee Y").toPlainString(),
                parsePositiveDecimal(dateXField.getText(), "Date X").toPlainString(),
                parsePositiveDecimal(dateYField.getText(), "Date Y").toPlainString(),
                parsePositiveDecimal(dateSpacingField.getText(), "Date Box Spacing").toPlainString(),
                parsePositiveDecimal(amtWordsXField.getText(), "Amount Words X").toPlainString(),
                parsePositiveDecimal(amtWordsYField.getText(), "Amount Words Y").toPlainString(),
                parsePositiveDecimal(amtWordsLine2YField.getText(), "Amount Words Y2").toPlainString(),
                parsePositiveDecimal(amtFigXField.getText(), "Amount Figures X").toPlainString(),
                parsePositiveDecimal(amtFigYField.getText(), "Amount Figures Y").toPlainString(),
                parsePositiveDecimal(fontSizeField.getText(), "Font Size").toPlainString()
            );
        }
    }

    // =========================================================================
    // 8. Cash Deposit Slip Denomination Breakdown Dialog (`banking.depositSlip`)
    // =========================================================================

    public static final class CashDenominationPanel extends JPanel {
        private static final int[] DENOMS = {2000, 500, 200, 100, 50, 20, 10, 5, 2, 1};
        private final BigDecimal targetVoucherAmount;
        private final JTextField depositDateField;
        private final JTextField bankBranchField;
        private final JTextField remarksField;
        private final Map<Integer, JTextField> denomFields = new LinkedHashMap<>();
        private final Map<Integer, JLabel> subtotalLabels = new LinkedHashMap<>();
        private final JTextField coinsAmountField;
        private final JLabel totalAndVarianceLabel;

        public CashDenominationPanel(BrandSwingTheme theme, BankingDtos.CashDepositSlipDto slip) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(560, 440));
            this.targetVoucherAmount = slip != null
                ? BankingReportRenderer.parseDec(slip.voucherCashAmount()) : ZERO;

            JLabel hdr = new JLabel(
                "Cash Deposit Slip Denominations — Voucher #"
                    + (slip != null ? safeStr(slip.voucherNumber(), "-") : "-")
                    + " | Target: \u20B9 " + targetVoucherAmount.toPlainString()
            );
            hdr.setFont(theme.headingFont(13));
            add(hdr, BorderLayout.NORTH);

            this.depositDateField = new JTextField(
                slip != null && slip.depositDate() != null ? slip.depositDate().toString() : LocalDate.now().toString(), 12
            );
            this.bankBranchField = new JTextField(slip != null ? safeStr(slip.bankBranch(), "") : "", 18);
            this.remarksField = new JTextField(slip != null ? safeStr(slip.remarks(), "") : "", 20);
            this.coinsAmountField = new JTextField(
                slip != null && slip.coinsAmount() != null ? BankingReportRenderer.fmt(slip.coinsAmount()) : "0.00", 10
            );
            this.coinsAmountField.setFont(theme.amountFont(12));
            this.totalAndVarianceLabel = new JLabel();
            this.totalAndVarianceLabel.setFont(theme.amountFont(13));

            DocumentListener recalc = simpleDocListener(this::recalculateTotals);
            coinsAmountField.getDocument().addDocumentListener(recalc);

            JPanel grid = new JPanel(new GridLayout(0, 3, 8, 4));
            grid.setBackground(BrandSwingTheme.WHITE);
            grid.add(new JLabel("Deposit Date:"));
            grid.add(depositDateField);
            grid.add(new JLabel("Branch: "));
            grid.add(new JLabel("Bank Branch:"));
            grid.add(bankBranchField);
            grid.add(remarksField);

            for (int face : DENOMS) {
                int initialCount = slip == null ? 0 : switch (face) {
                    case 2000 -> slip.denom2000();
                    case 500 -> slip.denom500();
                    case 200 -> slip.denom200();
                    case 100 -> slip.denom100();
                    case 50 -> slip.denom50();
                    case 20 -> slip.denom20();
                    case 10 -> slip.denom10();
                    case 5 -> slip.denom5();
                    case 2 -> slip.denom2();
                    case 1 -> slip.denom1();
                    default -> 0;
                };
                JTextField countField = new JTextField(Integer.toString(initialCount), 8);
                countField.setFont(theme.amountFont(12));
                countField.getDocument().addDocumentListener(recalc);
                JLabel sub = new JLabel("\u20B9 0.00");
                sub.setFont(theme.amountFont(12));
                denomFields.put(face, countField);
                subtotalLabels.put(face, sub);
                grid.add(new JLabel("\u20B9 " + face + " x"));
                grid.add(countField);
                grid.add(sub);
            }
            grid.add(new JLabel("Loose Coins (\u20B9):"));
            grid.add(coinsAmountField);
            grid.add(new JLabel("Exact BigDecimal"));

            add(new JScrollPane(grid), BorderLayout.CENTER);
            add(totalAndVarianceLabel, BorderLayout.SOUTH);
            recalculateTotals();
        }

        public JTextField denomField(int denomination) {
            return denomFields.get(denomination);
        }

        public JTextField coinsAmountField() {
            return coinsAmountField;
        }

        public BigDecimal computedDenominationTotal() {
            BigDecimal sum = ZERO;
            for (int face : DENOMS) {
                int count = parseNonNegativeInt(denomFields.get(face).getText());
                BigDecimal sub = BigDecimal.valueOf(face).multiply(BigDecimal.valueOf(count))
                    .setScale(2, RoundingMode.HALF_UP);
                sum = sum.add(sub);
            }
            BigDecimal coins = BankingReportRenderer.parseDec(coinsAmountField.getText());
            return sum.add(coins).setScale(2, RoundingMode.HALF_UP);
        }

        public BigDecimal computedVariance() {
            return targetVoucherAmount.subtract(computedDenominationTotal()).setScale(2, RoundingMode.HALF_UP);
        }

        private void recalculateTotals() {
            BigDecimal sum = ZERO;
            for (int face : DENOMS) {
                int count = parseNonNegativeInt(denomFields.get(face).getText());
                BigDecimal sub = BigDecimal.valueOf(face).multiply(BigDecimal.valueOf(count))
                    .setScale(2, RoundingMode.HALF_UP);
                subtotalLabels.get(face).setText("\u20B9 " + sub.toPlainString());
                sum = sum.add(sub);
            }
            BigDecimal coins = BankingReportRenderer.parseDec(coinsAmountField.getText());
            sum = sum.add(coins).setScale(2, RoundingMode.HALF_UP);
            BigDecimal variance = targetVoucherAmount.subtract(sum).setScale(2, RoundingMode.HALF_UP);
            totalAndVarianceLabel.setText(
                "Denomination Total: \u20B9 " + sum.toPlainString()
                    + " | Voucher Cash: \u20B9 " + targetVoucherAmount.toPlainString()
                    + " | Variance: \u20B9 " + variance.toPlainString()
            );
            totalAndVarianceLabel.setForeground(
                variance.compareTo(BigDecimal.ZERO) == 0 ? BrandSwingTheme.FOLD : BrandSwingTheme.ERROR
            );
        }

        public BankingDtos.UpsertCashDepositSlipRequest buildRequest(UUID bankLedgerId) {
            for (int face : DENOMS) {
                String raw = denomFields.get(face).getText().trim();
                int cnt = Integer.parseInt(raw.isEmpty() ? "0" : raw);
                if (cnt < 0) {
                    throw new IllegalArgumentException("Denomination count for \u20B9 " + face + " cannot be negative.");
                }
            }
            BigDecimal total = computedDenominationTotal();
            BigDecimal variance = targetVoucherAmount.subtract(total).setScale(2, RoundingMode.HALF_UP);
            if (targetVoucherAmount.compareTo(BigDecimal.ZERO) > 0 && variance.compareTo(BigDecimal.ZERO) != 0) {
                throw new IllegalArgumentException(
                    "Denomination total (\u20B9 " + total.toPlainString()
                        + ") must match voucher cash amount (\u20B9 " + targetVoucherAmount.toPlainString()
                        + "), variance \u20B9 " + variance.toPlainString()
                );
            }
            return new BankingDtos.UpsertCashDepositSlipRequest(
                bankLedgerId,
                parseOptionalDate(depositDateField.getText()),
                bankBranchField.getText().trim(),
                parseNonNegativeInt(denomFields.get(2000).getText()),
                parseNonNegativeInt(denomFields.get(500).getText()),
                parseNonNegativeInt(denomFields.get(200).getText()),
                parseNonNegativeInt(denomFields.get(100).getText()),
                parseNonNegativeInt(denomFields.get(50).getText()),
                parseNonNegativeInt(denomFields.get(20).getText()),
                parseNonNegativeInt(denomFields.get(10).getText()),
                parseNonNegativeInt(denomFields.get(5).getText()),
                parseNonNegativeInt(denomFields.get(2).getText()),
                parseNonNegativeInt(denomFields.get(1).getText()),
                BankingReportRenderer.parseDec(coinsAmountField.getText()).toPlainString(),
                remarksField.getText().trim()
            );
        }
    }

    // =========================================================================
    // 9. Regularize Post-Dated Voucher Dialog (`banking.pdcRegularize`)
    // =========================================================================

    public static final class RegularizePdcPanel extends JPanel {
        private final JTextField effectiveDateField;
        private final JTextField narrationField;

        public RegularizePdcPanel(BrandSwingTheme theme, BankingDtos.PostDatedVoucherRowDto pdc) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(520, 180));

            String defaultDate = pdc != null && pdc.effectiveDate() != null
                ? pdc.effectiveDate().toString()
                : (pdc != null && pdc.voucherDate() != null ? pdc.voucherDate().toString() : LocalDate.now().toString());
            this.effectiveDateField = new JTextField(defaultDate, 14);
            this.narrationField = new JTextField(pdc != null ? safeStr(pdc.narration(), "") : "", 28);

            add(new JLabel("Post-Dated Voucher:"));
            add(new JLabel(pdc != null
                ? safeStr(pdc.voucherTypeName(), "PDC") + " #" + safeStr(pdc.voucherNumber(), "-")
                    + " (" + safeStr(pdc.partyLedgerName(), "-") + ")" : "-"));
            add(new JLabel("Effective Posting Date (YYYY-MM-DD):"));
            add(effectiveDateField);
            add(new JLabel("Updated Narration (optional):"));
            add(narrationField);
            add(new JLabel("Accounting Impact:"));
            add(new JLabel("Posts balanced mc_entry & transitions cheque leaf to ISSUED"));
        }

        public JTextField effectiveDateField() {
            return effectiveDateField;
        }

        public JTextField narrationField() {
            return narrationField;
        }

        public BankingDtos.RegularizePdcRequest buildRequest() {
            LocalDate eff = parseRequiredDate(effectiveDateField.getText(), "Effective Posting Date");
            String nar = narrationField.getText().trim();
            return new BankingDtos.RegularizePdcRequest(eff, nar.isEmpty() ? null : nar);
        }
    }

    // =========================================================================
    // 10. OCR Stage New Document Dialog (`banking.ocrStaging`)
    // =========================================================================

    public static final class OcrStageDocumentPanel extends JPanel {
        private final JTextField fileNameField;
        private final JComboBox<String> categoryCombo;
        private final JTextField supplierNameField;
        private final JTextField supplierGstinField;
        private final JTextField invoiceNumberField;
        private final JTextField invoiceDateField;
        private final JTextField taxableField;
        private final JTextField cgstField;
        private final JTextField sgstField;
        private final JTextField igstField;
        private final JTextField cessField;
        private final JTextField totalField;
        private final JTextField confidenceField;
        private final JCheckBox useExternalConnectorCheck;
        private String base64Blob;

        public OcrStageDocumentPanel(BrandSwingTheme theme) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(600, 390));

            this.fileNameField = new JTextField("supplier-invoice.pdf", 22);
            this.categoryCombo = new JComboBox<>(new String[]{
                "PURCHASE", "EXPENSE_PAYMENT", "SALES", "CREDIT_NOTE", "DEBIT_NOTE"
            });
            this.supplierNameField = new JTextField("", 22);
            this.supplierGstinField = new JTextField("", 16);
            this.supplierGstinField.setFont(theme.identifierMonoFont(12));
            this.invoiceNumberField = new JTextField("", 18);
            this.invoiceDateField = new JTextField(LocalDate.now().toString(), 12);
            this.taxableField = new JTextField("0.00", 12);
            this.cgstField = new JTextField("0.00", 12);
            this.sgstField = new JTextField("0.00", 12);
            this.igstField = new JTextField("0.00", 12);
            this.cessField = new JTextField("0.00", 12);
            this.totalField = new JTextField("0.00", 12);
            this.confidenceField = new JTextField("92.50", 8);
            this.useExternalConnectorCheck = new JCheckBox(
                "Request External OCR Connector (Air-Gap Fail-Closed by Default)", false
            );
            this.useExternalConnectorCheck.setBackground(BrandSwingTheme.WHITE);

            JButton pickFileBtn = theme.createStyledActionButton("Attach PDF/Image...", StateTokenRole.ACTION_SECONDARY);
            pickFileBtn.addActionListener(e -> {
                JFileChooser chooser = new JFileChooser();
                if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
                    try {
                        byte[] bytes = Files.readAllBytes(chooser.getSelectedFile().toPath());
                        base64Blob = Base64.getEncoder().encodeToString(bytes);
                        fileNameField.setText(chooser.getSelectedFile().getName());
                    } catch (IOException ignored) {
                        // File error handled on submit if missing.
                    }
                }
            });

            JPanel form = new JPanel(new GridLayout(0, 2, 8, 4));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("Source File Name:"));
            JPanel fileRow = new JPanel(new BorderLayout(4, 0));
            fileRow.setBackground(BrandSwingTheme.WHITE);
            fileRow.add(fileNameField, BorderLayout.CENTER);
            fileRow.add(pickFileBtn, BorderLayout.EAST);
            form.add(fileRow);
            form.add(new JLabel("Target Voucher Category:"));
            form.add(categoryCombo);
            form.add(new JLabel("Supplier / Party Name:"));
            form.add(supplierNameField);
            form.add(new JLabel("Supplier GSTIN (15-char):"));
            form.add(supplierGstinField);
            form.add(new JLabel("Invoice Number:"));
            form.add(invoiceNumberField);
            form.add(new JLabel("Invoice Date (YYYY-MM-DD):"));
            form.add(invoiceDateField);
            form.add(new JLabel("Taxable Amount (\u20B9):"));
            form.add(taxableField);
            form.add(new JLabel("CGST (\u20B9) / SGST (\u20B9):"));
            JPanel csRow = new JPanel(new GridLayout(1, 2, 4, 0));
            csRow.setBackground(BrandSwingTheme.WHITE);
            csRow.add(cgstField);
            csRow.add(sgstField);
            form.add(csRow);
            form.add(new JLabel("IGST (\u20B9) / Cess (\u20B9):"));
            JPanel icRow = new JPanel(new GridLayout(1, 2, 4, 0));
            icRow.setBackground(BrandSwingTheme.WHITE);
            icRow.add(igstField);
            icRow.add(cessField);
            form.add(icRow);
            form.add(new JLabel("Total Invoice Amount (\u20B9):"));
            form.add(totalField);
            form.add(new JLabel("Extracted Confidence (%):"));
            form.add(confidenceField);
            form.add(new JLabel("Connector Mode:"));
            form.add(useExternalConnectorCheck);
            add(new JScrollPane(form), BorderLayout.CENTER);
        }

        public JTextField fileNameField() {
            return fileNameField;
        }

        public JTextField supplierNameField() {
            return supplierNameField;
        }

        public JTextField supplierGstinField() {
            return supplierGstinField;
        }

        public JTextField invoiceNumberField() {
            return invoiceNumberField;
        }

        public JTextField taxableField() {
            return taxableField;
        }

        public JTextField cgstField() {
            return cgstField;
        }

        public JTextField sgstField() {
            return sgstField;
        }

        public JTextField igstField() {
            return igstField;
        }

        public JTextField totalField() {
            return totalField;
        }

        public JTextField confidenceField() {
            return confidenceField;
        }

        public BankingDtos.CreateOcrStagedDocRequest buildRequest() {
            BigDecimal taxable = BankingReportRenderer.parseDec(taxableField.getText());
            BigDecimal cgst = BankingReportRenderer.parseDec(cgstField.getText());
            BigDecimal sgst = BankingReportRenderer.parseDec(sgstField.getText());
            BigDecimal igst = BankingReportRenderer.parseDec(igstField.getText());
            BigDecimal cess = BankingReportRenderer.parseDec(cessField.getText());
            BigDecimal tax = cgst.add(sgst).add(igst).add(cess).setScale(2, RoundingMode.HALF_UP);
            BigDecimal total = BankingReportRenderer.parseDec(totalField.getText());
            if (total.compareTo(BigDecimal.ZERO) == 0 && taxable.compareTo(BigDecimal.ZERO) > 0) {
                total = taxable.add(tax).setScale(2, RoundingMode.HALF_UP);
            }
            return new BankingDtos.CreateOcrStagedDocRequest(
                safeStr(fileNameField.getText(), "invoice.pdf"),
                "application/pdf",
                "INVOICE",
                String.valueOf(categoryCombo.getSelectedItem()),
                supplierNameField.getText().trim(),
                supplierGstinField.getText().trim().toUpperCase(java.util.Locale.ROOT),
                invoiceNumberField.getText().trim(),
                parseOptionalDate(invoiceDateField.getText()),
                taxable.toPlainString(),
                tax.toPlainString(),
                total.toPlainString(),
                null,
                null,
                base64Blob,
                null,
                useExternalConnectorCheck.isSelected(),
                useExternalConnectorCheck.isSelected() ? "EXTERNAL_OCR_SPI" : "LOCAL_MANUAL",
                cgst.toPlainString(),
                sgst.toPlainString(),
                igst.toPlainString(),
                cess.toPlainString(),
                BankingReportRenderer.parseDec(confidenceField.getText()).toPlainString(),
                List.of()
            );
        }
    }

    // =========================================================================
    // 11. OCR Review, Edit Overrides & Approve-Convert (DRAFT vs POSTED) Dialog (`banking.ocrReview`)
    // =========================================================================

    public static final class OcrReviewAndConvertPanel extends JPanel {
        private final BankingDtos.OcrStagedDocumentDto doc;
        private final List<LedgerDto> allLedgers;
        private final JTextField supplierNameField;
        private final JTextField supplierGstinField;
        private final JTextField invoiceNumberField;
        private final JTextField invoiceDateField;
        private final JTextField taxableField;
        private final JTextField cgstField;
        private final JTextField sgstField;
        private final JTextField igstField;
        private final JTextField cessField;
        private final JTextField totalField;
        private final JComboBox<String> conversionModeCombo;
        private final JComboBox<String> voucherTypeCombo;
        private final JComboBox<String> partyLedgerCombo;
        private final JComboBox<String> counterLedgerCombo;
        private final JCheckBox allowDuplicateOverrideCheck;
        private final JTextField narrationField;

        public OcrReviewAndConvertPanel(
            BrandSwingTheme theme,
            BankingDtos.OcrStagedDocumentDto doc,
            List<LedgerDto> allLedgers
        ) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(680, 480));
            this.doc = doc;
            this.allLedgers = allLedgers == null ? List.of() : List.copyOf(allLedgers);

            String bannerText = "OCR Review: " + safeStr(doc.fileName(), "Document")
                + " | Confidence: " + safeStr(doc.confidencePct(), "0.00") + "%"
                + " | Provider: " + safeStr(doc.ocrProvider(), "LOCAL_MANUAL")
                + (doc.duplicateWarning() ? " | \u26A0 DUPLICATE INVOICE WARNING!" : "");
            JLabel hdr = new JLabel(bannerText);
            hdr.setFont(theme.headingFont(13));
            hdr.setForeground(doc.duplicateWarning() ? BrandSwingTheme.ERROR : BrandSwingTheme.INK);
            add(hdr, BorderLayout.NORTH);

            this.supplierNameField = new JTextField(safeStr(doc.supplierName(), ""), 22);
            this.supplierGstinField = new JTextField(safeStr(doc.supplierGstin(), ""), 16);
            this.supplierGstinField.setFont(theme.identifierMonoFont(12));
            this.invoiceNumberField = new JTextField(safeStr(doc.invoiceNumber(), ""), 16);
            this.invoiceDateField = new JTextField(
                doc.invoiceDate() != null ? doc.invoiceDate().toString() : LocalDate.now().toString(), 12
            );
            this.taxableField = new JTextField(BankingReportRenderer.fmt(doc.taxableAmount()), 10);
            this.cgstField = new JTextField(BankingReportRenderer.fmt(doc.cgstAmount()), 10);
            this.sgstField = new JTextField(BankingReportRenderer.fmt(doc.sgstAmount()), 10);
            this.igstField = new JTextField(BankingReportRenderer.fmt(doc.igstAmount()), 10);
            this.cessField = new JTextField(BankingReportRenderer.fmt(doc.cessAmount()), 10);
            this.totalField = new JTextField(BankingReportRenderer.fmt(doc.totalAmount()), 10);
            this.conversionModeCombo = new JComboBox<>(new String[]{"DRAFT", "POSTED"});
            this.conversionModeCombo.setSelectedItem(
                "DRAFT".equalsIgnoreCase(doc.conversionMode()) ? "DRAFT" : "POSTED"
            );
            this.voucherTypeCombo = new JComboBox<>(new String[]{
                "Purchase", "Payment", "Sales", "Credit Note", "Debit Note"
            });
            this.partyLedgerCombo = new JComboBox<>();
            this.counterLedgerCombo = new JComboBox<>();
            int partyIdx = 0;
            for (int i = 0; i < this.allLedgers.size(); i++) {
                LedgerDto l = this.allLedgers.get(i);
                String label = l.name() + (l.groupName() != null ? " [" + l.groupName() + "]" : "");
                partyLedgerCombo.addItem(label);
                counterLedgerCombo.addItem(label);
                if (doc.mappedPartyLedgerId() != null && doc.mappedPartyLedgerId().equals(l.id())) {
                    partyIdx = i;
                }
            }
            if (partyLedgerCombo.getItemCount() > 0) {
                partyLedgerCombo.setSelectedIndex(partyIdx);
                counterLedgerCombo.setSelectedIndex(Math.min(1, counterLedgerCombo.getItemCount() - 1));
            }
            this.allowDuplicateOverrideCheck = new JCheckBox(
                "Override Duplicate Supplier Invoice Warning", false
            );
            this.allowDuplicateOverrideCheck.setBackground(BrandSwingTheme.WHITE);
            this.narrationField = new JTextField(
                "OCR " + safeStr(doc.invoiceNumber(), doc.fileName()), 28
            );

            JPanel form = new JPanel(new GridLayout(0, 2, 8, 4));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("Supplier Name:"));
            form.add(supplierNameField);
            form.add(new JLabel("Supplier GSTIN:"));
            form.add(supplierGstinField);
            form.add(new JLabel("Invoice No / Date:"));
            JPanel invRow = new JPanel(new GridLayout(1, 2, 4, 0));
            invRow.setBackground(BrandSwingTheme.WHITE);
            invRow.add(invoiceNumberField);
            invRow.add(invoiceDateField);
            form.add(invRow);
            form.add(new JLabel("Taxable (\u20B9) / Total (\u20B9):"));
            JPanel amtRow = new JPanel(new GridLayout(1, 2, 4, 0));
            amtRow.setBackground(BrandSwingTheme.WHITE);
            amtRow.add(taxableField);
            amtRow.add(totalField);
            form.add(amtRow);
            form.add(new JLabel("CGST (\u20B9) / SGST (\u20B9):"));
            JPanel csRow = new JPanel(new GridLayout(1, 2, 4, 0));
            csRow.setBackground(BrandSwingTheme.WHITE);
            csRow.add(cgstField);
            csRow.add(sgstField);
            form.add(csRow);
            form.add(new JLabel("IGST (\u20B9) / Cess (\u20B9):"));
            JPanel icRow = new JPanel(new GridLayout(1, 2, 4, 0));
            icRow.setBackground(BrandSwingTheme.WHITE);
            icRow.add(igstField);
            icRow.add(cessField);
            form.add(icRow);
            form.add(new JLabel("Conversion Mode (DRAFT vs POSTED):"));
            form.add(conversionModeCombo);
            form.add(new JLabel("Target Voucher Type:"));
            form.add(voucherTypeCombo);
            form.add(new JLabel("Party Ledger:"));
            form.add(partyLedgerCombo);
            form.add(new JLabel("Purchase / Expense Ledger:"));
            form.add(counterLedgerCombo);
            form.add(new JLabel("Narration:"));
            form.add(narrationField);
            form.add(new JLabel("Duplicate Guard:"));
            form.add(allowDuplicateOverrideCheck);
            add(new JScrollPane(form), BorderLayout.CENTER);
        }

        public JTextField supplierNameField() {
            return supplierNameField;
        }

        public JTextField invoiceNumberField() {
            return invoiceNumberField;
        }

        public JTextField taxableField() {
            return taxableField;
        }

        public JTextField cgstField() {
            return cgstField;
        }

        public JTextField sgstField() {
            return sgstField;
        }

        public JTextField igstField() {
            return igstField;
        }

        public JTextField totalField() {
            return totalField;
        }

        public JComboBox<String> conversionModeCombo() {
            return conversionModeCombo;
        }

        public JCheckBox allowDuplicateOverrideCheck() {
            return allowDuplicateOverrideCheck;
        }

        public BankingDtos.UpdateOcrStagedDocRequest buildUpdateRequest() {
            BigDecimal taxable = BankingReportRenderer.parseDec(taxableField.getText());
            BigDecimal cgst = BankingReportRenderer.parseDec(cgstField.getText());
            BigDecimal sgst = BankingReportRenderer.parseDec(sgstField.getText());
            BigDecimal igst = BankingReportRenderer.parseDec(igstField.getText());
            BigDecimal cess = BankingReportRenderer.parseDec(cessField.getText());
            BigDecimal tax = cgst.add(sgst).add(igst).add(cess).setScale(2, RoundingMode.HALF_UP);
            BigDecimal total = BankingReportRenderer.parseDec(totalField.getText());
            UUID partyId = selectedLedgerId(partyLedgerCombo);
            return new BankingDtos.UpdateOcrStagedDocRequest(
                doc.targetVoucherCategory(),
                supplierNameField.getText().trim(),
                supplierGstinField.getText().trim().toUpperCase(java.util.Locale.ROOT),
                invoiceNumberField.getText().trim(),
                parseOptionalDate(invoiceDateField.getText()),
                taxable.toPlainString(),
                tax.toPlainString(),
                cgst.toPlainString(),
                sgst.toPlainString(),
                igst.toPlainString(),
                cess.toPlainString(),
                total.toPlainString(),
                partyId,
                null,
                doc.confidencePct(),
                doc.lineItems(),
                doc.versionNo()
            );
        }

        public BankingDtos.ApproveConvertOcrRequest buildConvertRequest() {
            UUID partyId = selectedLedgerId(partyLedgerCombo);
            UUID counterId = selectedLedgerId(counterLedgerCombo);
            if (partyId == null || counterId == null) {
                throw new IllegalArgumentException("Select both Party Ledger and Purchase/Expense Ledger.");
            }
            BigDecimal total = BankingReportRenderer.parseDec(totalField.getText());
            return new BankingDtos.ApproveConvertOcrRequest(
                String.valueOf(voucherTypeCombo.getSelectedItem()),
                partyId,
                counterId,
                total.toPlainString(),
                parseOptionalDate(invoiceDateField.getText()),
                narrationField.getText().trim(),
                String.valueOf(conversionModeCombo.getSelectedItem()),
                null, null, null, null,
                allowDuplicateOverrideCheck.isSelected(),
                List.of()
            );
        }

        private UUID selectedLedgerId(JComboBox<String> combo) {
            int idx = combo.getSelectedIndex();
            return (idx >= 0 && idx < allLedgers.size()) ? allLedgers.get(idx).id() : null;
        }
    }

    private static DocumentListener simpleDocListener(Runnable onChange) {
        return new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                onChange.run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                onChange.run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                onChange.run();
            }
        };
    }

    private static String safeStr(String raw, String fallback) {
        return raw == null || raw.isBlank() ? fallback : raw.trim();
    }

    private static LocalDate parseOptionalDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return LocalDate.parse(raw.trim());
    }

    private static LocalDate parseRequiredDate(String raw, String fieldName) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException(fieldName + " is required (YYYY-MM-DD).");
        }
        return LocalDate.parse(raw.trim());
    }

    private static String parseOptionalDecimalString(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return BankingReportRenderer.parseDec(raw).toPlainString();
    }

    private static BigDecimal parsePositiveDecimal(String raw, String fieldName) {
        BigDecimal d = BankingReportRenderer.parseDec(raw);
        if (d.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(fieldName + " must be > 0.");
        }
        return d;
    }

    private static int parseNonNegativeInt(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        try {
            return Math.max(0, Integer.parseInt(raw.trim()));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}
