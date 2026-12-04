package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.Wave8MigrationExchangeDtos;
import com.raster.moneycraft.desktop.keyboard.StateTokenRole;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableModel;

/**
 * Interactive Swing dialog body panels for Wave 8 Native {@code .1800} Migration, 7-Step Guided
 * Spreadsheet Wizard, Canonical XML/{@code JSONEx}/Excel Import &amp; Export, Import Exception
 * Resolution, and Branch Synchronization Rules ({@code W8-SWG-002}, {@code W8-SWG-003}).
 */
public final class Wave8MigrationExchangeDialogs {

    private Wave8MigrationExchangeDialogs() {
    }

    // =========================================================================
    // 1. Native .1800 Stage Snapshot Dialog (`migration.stage1800`)
    // =========================================================================

    public static final class StageLegacy1800Panel extends JPanel {
        private final JComboBox<String> sourceModeCombo;
        private final JTextField serverPathField;
        private final JTextField companionXmlPathField;
        private final JTextField labelField;
        private final JTextField zipFileNameField;
        private final JLabel zipStatusLabel;
        private byte[] loadedZipBytes;

        public StageLegacy1800Panel(BrandSwingTheme theme) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(620, 240));

            this.sourceModeCombo = new JComboBox<>(new String[]{"SERVER_PATH", "ZIP_UPLOAD"});
            this.serverPathField = new JTextField("", 30);
            this.companionXmlPathField = new JTextField("", 30);
            this.labelField = new JTextField("Legacy .1800 Migration Snapshot", 28);
            this.zipFileNameField = new JTextField("snapshot-100000.zip", 24);
            this.zipStatusLabel = new JLabel("No .zip selected (read-only staging, .lic files rejected)");
            this.zipStatusLabel.setFont(theme.bodyFont(12));

            JButton browseZipBtn = theme.createStyledActionButton("Browse .zip...", StateTokenRole.ACTION_SECONDARY);
            browseZipBtn.addActionListener(e -> chooseZipFile());

            JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("Source Mode:"));
            form.add(sourceModeCombo);
            form.add(new JLabel("Allowlisted Server Directory Path:"));
            form.add(serverPathField);
            form.add(new JLabel("Companion XML Directory (Optional):"));
            form.add(companionXmlPathField);
            form.add(new JLabel("Snapshot Label:"));
            form.add(labelField);
            form.add(new JLabel("Uploaded .zip Archive:"));
            JPanel zipRow = new JPanel(new BorderLayout(4, 0));
            zipRow.setBackground(BrandSwingTheme.WHITE);
            zipRow.add(zipFileNameField, BorderLayout.CENTER);
            zipRow.add(browseZipBtn, BorderLayout.EAST);
            form.add(zipRow);
            form.add(new JLabel("Safety Guard:"));
            form.add(zipStatusLabel);

            add(form, BorderLayout.CENTER);
        }

        private void chooseZipFile() {
            if (GraphicsEnvironment.isHeadless()) {
                return;
            }
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter("Legacy .1800 ZIP Archive (*.zip)", "zip"));
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
                try {
                    Path p = chooser.getSelectedFile().toPath();
                    setLoadedZipPayload(p.getFileName().toString(), Files.readAllBytes(p));
                    sourceModeCombo.setSelectedItem("ZIP_UPLOAD");
                } catch (IOException ex) {
                    zipStatusLabel.setText("Failed reading .zip: " + ex.getMessage());
                }
            }
        }

        public void setLoadedZipPayload(String fileName, byte[] bytes) {
            this.zipFileNameField.setText(fileName == null ? "snapshot.zip" : fileName);
            this.loadedZipBytes = bytes == null ? null : bytes.clone();
            this.zipStatusLabel.setText("Loaded " + (bytes == null ? 0 : bytes.length) + " bytes from " + fileName);
        }

        public JComboBox<String> sourceModeCombo() {
            return sourceModeCombo;
        }

        public JTextField serverPathField() {
            return serverPathField;
        }

        public JTextField companionXmlPathField() {
            return companionXmlPathField;
        }

        public JTextField labelField() {
            return labelField;
        }

        public boolean isZipUploadMode() {
            return "ZIP_UPLOAD".equals(sourceModeCombo.getSelectedItem());
        }

        public String zipFileName() {
            return zipFileNameField.getText().trim();
        }

        public byte[] zipBytes() {
            if (loadedZipBytes == null || loadedZipBytes.length == 0) {
                throw new IllegalArgumentException("Select a non-empty .zip archive containing .1800 files.");
            }
            return loadedZipBytes.clone();
        }

        public Wave8MigrationExchangeDtos.StageLegacy1800Request buildServerPathRequest() {
            String dir = serverPathField.getText().trim();
            if (dir.isBlank()) {
                throw new IllegalArgumentException("Allowlisted snapshotDirectoryPath is required.");
            }
            String comp = companionXmlPathField.getText().trim();
            String lbl = labelField.getText().trim();
            return new Wave8MigrationExchangeDtos.StageLegacy1800Request(
                dir, comp.isBlank() ? null : comp, lbl.isBlank() ? null : lbl
            );
        }
    }

    // =========================================================================
    // 2. 7-Step Guided Spreadsheet Wizard Dialog (`spreadsheet.wizard`)
    // =========================================================================

    public static final class GuidedSpreadsheetWizardPanel extends JPanel {
        private final JLabel stepHeaderLabel;
        private final JTextField fileNameField;
        private final JComboBox<String> targetTypeCombo;
        private final JComboBox<String> sheetCombo;
        private final JTextField headerRowField;
        private final JComboBox<String> templateCombo;
        private final JTextField saveTemplateNameField;
        private final JTextField ledgerNameColField;
        private final JTextField groupNameColField;
        private final JTextField openingBalColField;
        private final JTextField debitLedgerColField;
        private final JTextField creditLedgerColField;
        private final JTextField amountColField;
        private final JTextField dateColField;
        private final JComboBox<String> voucherActionCombo;
        private final JCheckBox cachedFormulaConsentCheck;
        private final JCheckBox allowValidUnitsOnlyCheck;
        private final JTextArea csvPreviewArea;
        private final JLabel validationBannerLabel;
        private final DefaultTableModel errorPreviewModel;
        private final List<Wave8MigrationExchangeDtos.SpreadsheetTemplateDto> templates;
        private byte[] uploadedFileBytes;
        private Wave8MigrationExchangeDtos.SpreadsheetBatchDto currentBatch;

        public GuidedSpreadsheetWizardPanel(
            BrandSwingTheme theme,
            List<Wave8MigrationExchangeDtos.SpreadsheetTemplateDto> existingTemplates,
            Wave8MigrationExchangeDtos.SpreadsheetBatchDto initialBatch,
            Runnable onPrepare,
            Runnable onRemap,
            Runnable onSaveTemplate,
            Consumer<UUID> onDeleteTemplate,
            Runnable onDownloadErrorsCsv,
            Runnable onDownloadReconCsv
        ) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(780, 520));
            this.templates = existingTemplates == null ? List.of() : List.copyOf(existingTemplates);
            this.currentBatch = initialBatch;

            this.stepHeaderLabel = new JLabel(
                "Step 1 Upload -> 2 Sheet/Header -> 3 Map/Templates -> 4 Dry-Run/Consent -> 5 Execute -> 6 Errors CSV -> 7 Recon CSV"
            );
            this.stepHeaderLabel.setFont(theme.headingFont(12));
            this.stepHeaderLabel.setForeground(BrandSwingTheme.FOLD);

            this.fileNameField = new JTextField(
                initialBatch != null ? safe(initialBatch.sourceFileName()) : "ledgers.csv", 22
            );
            this.targetTypeCombo = new JComboBox<>(new String[]{"VOUCHERS", "LEDGERS"});
            if (initialBatch != null && initialBatch.targetType() != null) {
                String norm = initialBatch.targetType().trim().toUpperCase(java.util.Locale.ROOT);
                if ("LEDGERS".equals(norm) || "LEDGER".equals(norm)) {
                    targetTypeCombo.setSelectedItem("LEDGERS");
                } else {
                    targetTypeCombo.setSelectedItem("VOUCHERS");
                }
            }
            this.sheetCombo = new JComboBox<>();
            if (initialBatch != null && !initialBatch.availableSheets().isEmpty()) {
                for (String s : initialBatch.availableSheets()) {
                    sheetCombo.addItem(s);
                }
                if (initialBatch.sheetName() != null) {
                    sheetCombo.setSelectedItem(initialBatch.sheetName());
                }
            } else {
                sheetCombo.addItem("Sheet1");
            }
            this.headerRowField = new JTextField(
                initialBatch != null ? String.valueOf(Math.max(1, initialBatch.headerRowIndex())) : "1", 5
            );
            this.templateCombo = new JComboBox<>();
            templateCombo.addItem("-- None (Custom Mapping) --");
            for (Wave8MigrationExchangeDtos.SpreadsheetTemplateDto t : this.templates) {
                templateCombo.addItem(t.name() + " [" + t.targetType() + "]");
            }
            this.saveTemplateNameField = new JTextField("Standard Ledger Template", 20);
            this.ledgerNameColField = new JTextField("LedgerName", 14);
            this.groupNameColField = new JTextField("GroupName", 14);
            this.openingBalColField = new JTextField("OpeningBalance", 14);
            this.debitLedgerColField = new JTextField("DebitLedger", 14);
            this.creditLedgerColField = new JTextField("CreditLedger", 14);
            this.amountColField = new JTextField("Amount", 14);
            this.dateColField = new JTextField("Date", 14);
            this.voucherActionCombo = new JComboBox<>(new String[]{"POST", "SAVE_DRAFT", "SUBMIT_FOR_APPROVAL"});
            this.cachedFormulaConsentCheck = new JCheckBox(
                "Use cached formula values (formulas/macros are never executed)",
                initialBatch != null && initialBatch.cachedFormulaPolicyAccepted()
            );
            this.cachedFormulaConsentCheck.setBackground(BrandSwingTheme.WHITE);
            this.allowValidUnitsOnlyCheck = new JCheckBox("Allow partial commit (valid rows only)", false);
            this.allowValidUnitsOnlyCheck.setBackground(BrandSwingTheme.WHITE);
            this.csvPreviewArea = new JTextArea(4, 48);
            this.csvPreviewArea.setFont(theme.identifierMonoFont(12));
            this.validationBannerLabel = new JLabel("Upload .xlsx / .xls / .xlsm / .ods / .csv and click Prepare Batch");
            this.validationBannerLabel.setFont(theme.bodyFont(12));
            this.errorPreviewModel = new DefaultTableModel(
                new String[]{"Row / Cell", "Error Code", "Column", "Message"}, 0
            ) {
                @Override
                public boolean isCellEditable(int r, int c) {
                    return false;
                }
            };

            JButton browseBtn = theme.createStyledActionButton("Browse File...", StateTokenRole.ACTION_SECONDARY);
            browseBtn.addActionListener(e -> chooseSpreadsheetFile());
            JButton prepareBtn = theme.createStyledActionButton("1-2. Prepare (/prepare)", StateTokenRole.ACTION_PRIMARY);
            prepareBtn.addActionListener(e -> {
                if (onPrepare != null) {
                    onPrepare.run();
                }
            });
            JButton remapBtn = theme.createStyledActionButton("3-4. Remap Preview", StateTokenRole.ACTION_SECONDARY);
            remapBtn.addActionListener(e -> {
                if (onRemap != null) {
                    onRemap.run();
                }
            });
            JButton saveTmplBtn = theme.createStyledActionButton("Save Template", StateTokenRole.ACTION_SECONDARY);
            saveTmplBtn.addActionListener(e -> {
                if (onSaveTemplate != null) {
                    onSaveTemplate.run();
                }
            });
            JButton delTmplBtn = theme.createStyledActionButton("Delete Template", StateTokenRole.ACTION_DANGER);
            delTmplBtn.addActionListener(e -> {
                UUID tid = selectedTemplateId();
                if (tid != null && onDeleteTemplate != null) {
                    onDeleteTemplate.accept(tid);
                }
            });
            JButton errCsvBtn = theme.createStyledActionButton("6. Errors CSV", StateTokenRole.ACTION_SECONDARY);
            errCsvBtn.addActionListener(e -> {
                if (onDownloadErrorsCsv != null) {
                    onDownloadErrorsCsv.run();
                }
            });
            JButton reconCsvBtn = theme.createStyledActionButton("7. Recon CSV", StateTokenRole.ACTION_SECONDARY);
            reconCsvBtn.addActionListener(e -> {
                if (onDownloadReconCsv != null) {
                    onDownloadReconCsv.run();
                }
            });

            JPanel north = new JPanel(new BorderLayout(4, 4));
            north.setBackground(BrandSwingTheme.WHITE);
            north.add(stepHeaderLabel, BorderLayout.NORTH);
            north.add(validationBannerLabel, BorderLayout.SOUTH);
            add(north, BorderLayout.NORTH);

            JPanel form = new JPanel(new GridLayout(0, 4, 6, 4));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("File (.xlsx/.ods/.csv):"));
            JPanel fileRow = new JPanel(new BorderLayout(4, 0));
            fileRow.setBackground(BrandSwingTheme.WHITE);
            fileRow.add(fileNameField, BorderLayout.CENTER);
            fileRow.add(browseBtn, BorderLayout.EAST);
            form.add(fileRow);
            form.add(new JLabel("Target Entity Type:"));
            form.add(targetTypeCombo);

            form.add(new JLabel("Sheet Name:"));
            form.add(sheetCombo);
            form.add(new JLabel("Header Row Index:"));
            form.add(headerRowField);

            form.add(new JLabel("Saved Template:"));
            form.add(templateCombo);
            form.add(new JLabel("Save As Template:"));
            form.add(saveTemplateNameField);

            form.add(new JLabel("Ledger Name Col:"));
            form.add(ledgerNameColField);
            form.add(new JLabel("Group Name Col:"));
            form.add(groupNameColField);

            form.add(new JLabel("Opening Bal / Date Col:"));
            form.add(openingBalColField);
            form.add(new JLabel("Voucher Date Col:"));
            form.add(dateColField);

            form.add(new JLabel("Debit Ledger Col:"));
            form.add(debitLedgerColField);
            form.add(new JLabel("Credit Ledger Col:"));
            form.add(creditLedgerColField);

            form.add(new JLabel("Amount Col:"));
            form.add(amountColField);
            form.add(new JLabel("Formula Policy:"));
            form.add(cachedFormulaConsentCheck);

            JPanel centerStack = new JPanel(new BorderLayout(6, 6));
            centerStack.setBackground(BrandSwingTheme.WHITE);
            centerStack.add(form, BorderLayout.NORTH);

            JPanel midSplit = new JPanel(new GridLayout(2, 1, 4, 4));
            midSplit.setBackground(BrandSwingTheme.WHITE);
            JScrollPane csvScroll = new JScrollPane(csvPreviewArea);
            csvScroll.setBorder(BorderFactory.createTitledBorder("Inline CSV Content (Optional when no binary workbook chosen)"));
            midSplit.add(csvScroll);

            JTable errTable = new JTable(errorPreviewModel);
            JScrollPane errScroll = new JScrollPane(errTable);
            errScroll.setBorder(BorderFactory.createTitledBorder("Dry-Run Validation Errors (1900-02-29 / Formula / Balance)"));
            midSplit.add(errScroll);
            centerStack.add(midSplit, BorderLayout.CENTER);

            JPanel stepButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 3));
            stepButtons.setBackground(BrandSwingTheme.PAPER);
            stepButtons.add(new JLabel("Action:"));
            stepButtons.add(voucherActionCombo);
            stepButtons.add(allowValidUnitsOnlyCheck);
            stepButtons.add(prepareBtn);
            stepButtons.add(remapBtn);
            stepButtons.add(saveTmplBtn);
            stepButtons.add(delTmplBtn);
            stepButtons.add(errCsvBtn);
            stepButtons.add(reconCsvBtn);
            centerStack.add(stepButtons, BorderLayout.SOUTH);

            add(centerStack, BorderLayout.CENTER);
            if (initialBatch != null) {
                applyBatchState(initialBatch);
            }
        }

        private void chooseSpreadsheetFile() {
            if (GraphicsEnvironment.isHeadless()) {
                return;
            }
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter(
                "Spreadsheets (*.xlsx, *.xls, *.xlsm, *.ods, *.csv)", "xlsx", "xls", "xlsm", "ods", "csv"
            ));
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
                try {
                    Path p = chooser.getSelectedFile().toPath();
                    setUploadedFile(p.getFileName().toString(), Files.readAllBytes(p));
                } catch (IOException ex) {
                    validationBannerLabel.setText("Failed reading spreadsheet file: " + ex.getMessage());
                }
            }
        }

        public void setUploadedFile(String fileName, byte[] bytes) {
            this.fileNameField.setText(fileName == null ? "upload.xlsx" : fileName);
            this.uploadedFileBytes = bytes == null ? null : bytes.clone();
            this.validationBannerLabel.setText(
                "Loaded file '" + fileName + "' (" + (bytes == null ? 0 : bytes.length) + " bytes) — click Prepare"
            );
        }

        public void applyBatchState(Wave8MigrationExchangeDtos.SpreadsheetBatchDto batch) {
            this.currentBatch = batch;
            if (batch == null) {
                return;
            }
            sheetCombo.removeAllItems();
            if (batch.availableSheets().isEmpty()) {
                sheetCombo.addItem(batch.sheetName() != null ? batch.sheetName() : "Sheet1");
            } else {
                for (String s : batch.availableSheets()) {
                    sheetCombo.addItem(s);
                }
                if (batch.sheetName() != null) {
                    sheetCombo.setSelectedItem(batch.sheetName());
                }
            }
            headerRowField.setText(String.valueOf(Math.max(1, batch.headerRowIndex())));
            if (batch.cachedFormulaPolicyAccepted()) {
                cachedFormulaConsentCheck.setSelected(true);
            }
            errorPreviewModel.setRowCount(0);
            boolean saw1900Leap = false;
            for (Wave8MigrationExchangeDtos.SpreadsheetUnitDto unit : batch.units()) {
                for (Wave8MigrationExchangeDtos.CellValidationErrorDto err : unit.validationErrors()) {
                    if ("MC-SPR-INVALID-DATE-1900-LEAP".equalsIgnoreCase(err.code())
                        || (err.message() != null && err.message().contains("1900-02-29"))) {
                        saw1900Leap = true;
                    }
                    errorPreviewModel.addRow(new Object[]{
                        "R" + err.rowNumber() + " " + safe(err.cellRef()),
                        safe(err.code()),
                        safe(err.columnHeader()),
                        safe(err.message())
                    });
                }
            }
            StringBuilder banner = new StringBuilder();
            banner.append("Batch ").append(batch.id() != null ? batch.id().toString().substring(0, 8) : "-")
                .append(" [").append(safe(batch.status())).append("] | Valid ")
                .append(batch.validUnits()).append('/').append(batch.totalUnits())
                .append(" | Invalid ").append(batch.invalidUnits());
            if (batch.formulaCellsDetected() && !batch.cachedFormulaPolicyAccepted()) {
                banner.append(" | FORMULA CELLS DETECTED — Check cachedFormulaConsent!");
            }
            if (saw1900Leap) {
                banner.append(" | BLOCKING 1900-02-29 LEAP-DATE ERROR DETECTED!");
            }
            validationBannerLabel.setText(banner.toString());
        }

        public Wave8MigrationExchangeDtos.SpreadsheetBatchDto currentBatch() {
            return currentBatch;
        }

        public JTextField fileNameField() {
            return fileNameField;
        }

        public JComboBox<String> targetTypeCombo() {
            return targetTypeCombo;
        }

        public JComboBox<String> sheetCombo() {
            return sheetCombo;
        }

        public JTextField headerRowField() {
            return headerRowField;
        }

        public JTextField saveTemplateNameField() {
            return saveTemplateNameField;
        }

        public JCheckBox cachedFormulaConsentCheck() {
            return cachedFormulaConsentCheck;
        }

        public JCheckBox allowValidUnitsOnlyCheck() {
            return allowValidUnitsOnlyCheck;
        }

        public JComboBox<String> voucherActionCombo() {
            return voucherActionCombo;
        }

        public JTextArea csvPreviewArea() {
            return csvPreviewArea;
        }

        public JLabel validationBannerLabel() {
            return validationBannerLabel;
        }

        public DefaultTableModel errorPreviewModel() {
            return errorPreviewModel;
        }

        public UUID selectedTemplateId() {
            int idx = templateCombo.getSelectedIndex() - 1;
            return idx >= 0 && idx < templates.size() ? templates.get(idx).id() : null;
        }

        public Wave8MigrationExchangeDtos.SpreadsheetMappingSpecDto buildMappingSpec() {
            String target = String.valueOf(targetTypeCombo.getSelectedItem());
            String action = String.valueOf(voucherActionCombo.getSelectedItem());
            return new Wave8MigrationExchangeDtos.SpreadsheetMappingSpecDto(
                target, action, "Journal",
                dateColField.getText().trim(), "VoucherType", "VoucherNumber", "RefNo", "Narration", "GroupKey",
                "PartyLedger", "PartyAmount", "DR",
                debitLedgerColField.getText().trim(), creditLedgerColField.getText().trim(), amountColField.getText().trim(),
                List.of(),
                ledgerNameColField.getText().trim(), "Alias", groupNameColField.getText().trim(),
                openingBalColField.getText().trim(), "OpeningSide",
                "GSTIN", "StateCode", "StateName", "BillWise",
                "AUTO", "REJECT"
            );
        }

        public Wave8MigrationExchangeDtos.PrepareSpreadsheetBatchRequest buildPrepareRequest() {
            String fn = fileNameField.getText().trim();
            if (fn.isBlank()) {
                throw new IllegalArgumentException("Spreadsheet fileName is required.");
            }
            String csv = csvPreviewArea.getText();
            String base64 = uploadedFileBytes != null && uploadedFileBytes.length > 0
                ? Base64.getEncoder().encodeToString(uploadedFileBytes)
                : null;
            if (base64 == null && (csv == null || csv.isBlank())) {
                throw new IllegalArgumentException("Upload a spreadsheet file or provide inline CSV rows.");
            }
            int hdrRow = parseIntOr(headerRowField.getText(), 1);
            String sheet = sheetCombo.getSelectedItem() == null ? null : String.valueOf(sheetCombo.getSelectedItem());
            return new Wave8MigrationExchangeDtos.PrepareSpreadsheetBatchRequest(
                fn, null, base64, base64 == null ? csv : null,
                sheet, hdrRow, ",",
                cachedFormulaConsentCheck.isSelected(),
                false,
                selectedTemplateId(),
                buildMappingSpec()
            );
        }

        public Wave8MigrationExchangeDtos.RemapSpreadsheetBatchRequest buildRemapRequest() {
            int hdrRow = parseIntOr(headerRowField.getText(), 1);
            String sheet = sheetCombo.getSelectedItem() == null ? null : String.valueOf(sheetCombo.getSelectedItem());
            return new Wave8MigrationExchangeDtos.RemapSpreadsheetBatchRequest(
                sheet, hdrRow, ",", cachedFormulaConsentCheck.isSelected(), selectedTemplateId(), buildMappingSpec()
            );
        }

        public Wave8MigrationExchangeDtos.SaveSpreadsheetTemplateRequest buildSaveTemplateRequest() {
            String name = saveTemplateNameField.getText().trim();
            if (name.isBlank()) {
                throw new IllegalArgumentException("Template name is required.");
            }
            String sheet = sheetCombo.getSelectedItem() == null ? "Sheet1" : String.valueOf(sheetCombo.getSelectedItem());
            return new Wave8MigrationExchangeDtos.SaveSpreadsheetTemplateRequest(
                selectedTemplateId(),
                name,
                String.valueOf(targetTypeCombo.getSelectedItem()),
                sheet,
                parseIntOr(headerRowField.getText(), 1),
                buildMappingSpec(),
                "REJECT"
            );
        }

        public Wave8MigrationExchangeDtos.ExecuteSpreadsheetBatchRequest buildExecuteRequest(boolean resume) {
            if (currentBatch != null && currentBatch.formulaCellsDetected() && !cachedFormulaConsentCheck.isSelected()) {
                throw new IllegalArgumentException(
                    "MC-SPR-FORMULA-CONSENT-REQUIRED: Check cachedFormulaConsent before executing formula workbooks."
                );
            }
            String action = String.valueOf(voucherActionCombo.getSelectedItem());
            if (!"POST".equals(action) && !"SAVE_DRAFT".equals(action) && !"SUBMIT_FOR_APPROVAL".equals(action)) {
                action = "POST";
            }
            return new Wave8MigrationExchangeDtos.ExecuteSpreadsheetBatchRequest(
                action,
                allowValidUnitsOnlyCheck.isSelected(),
                null
            );
        }
    }

    // =========================================================================
    // 3. Canonical XML / JSONEx / Excel Import & Export Dialog (`exchange.importExport`)
    // =========================================================================

    public static final class XmlJsonExExchangePanel extends JPanel {
        private final JComboBox<String> directionCombo;
        private final JComboBox<String> formatCombo;
        private final JComboBox<String> scopeCombo;
        private final JComboBox<String> duplicateRuleCombo;
        private final JTextField fromDateField;
        private final JTextField toDateField;
        private final JTextField fileNameField;
        private final JCheckBox dryRunCheck;
        private final JCheckBox cachedFormulaConsentCheck;
        private final JTextArea payloadArea;
        private byte[] uploadedBinaryBytes;

        public XmlJsonExExchangePanel(
            BrandSwingTheme theme,
            String initialDirection,
            String initialFormat,
            String initialScope,
            LocalDate from,
            LocalDate to
        ) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(660, 380));

            this.directionCombo = new JComboBox<>(new String[]{"EXPORT", "IMPORT"});
            if (initialDirection != null) {
                directionCombo.setSelectedItem(initialDirection);
            }
            this.formatCombo = new JComboBox<>(new String[]{"XML", "JSONEX", "EXCEL", "SAMPLE_EXCEL"});
            if (initialFormat != null) {
                formatCombo.setSelectedItem(initialFormat);
            }
            this.scopeCombo = new JComboBox<>(new String[]{"ALL", "MASTERS", "VOUCHERS"});
            if (initialScope != null) {
                scopeCombo.setSelectedItem(initialScope);
            }
            this.duplicateRuleCombo = new JComboBox<>(new String[]{
                "MODIFY_WITH_NEW_DATA", "IGNORE_DUPLICATES", "COMBINE_OPENING_BALANCES"
            });
            this.fromDateField = new JTextField(from != null ? from.toString() : "2026-04-01", 12);
            this.toDateField = new JTextField(to != null ? to.toString() : "2027-03-31", 12);
            this.fileNameField = new JTextField("moneycraft-exchange.xml", 24);
            this.dryRunCheck = new JCheckBox("Dry-Run Validation Only", false);
            this.dryRunCheck.setBackground(BrandSwingTheme.WHITE);
            this.cachedFormulaConsentCheck = new JCheckBox("Accept cached formula values (Excel)", false);
            this.cachedFormulaConsentCheck.setBackground(BrandSwingTheme.WHITE);
            this.payloadArea = new JTextArea(8, 52);
            this.payloadArea.setFont(theme.identifierMonoFont(12));

            JButton browseBtn = theme.createStyledActionButton("Load File...", StateTokenRole.ACTION_SECONDARY);
            browseBtn.addActionListener(e -> chooseImportFile());

            JPanel form = new JPanel(new GridLayout(0, 4, 6, 4));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("Direction:"));
            form.add(directionCombo);
            form.add(new JLabel("Format:"));
            form.add(formatCombo);
            form.add(new JLabel("Entity Scope:"));
            form.add(scopeCombo);
            form.add(new JLabel("Duplicate Rule:"));
            form.add(duplicateRuleCombo);
            form.add(new JLabel("From Date:"));
            form.add(fromDateField);
            form.add(new JLabel("To Date:"));
            form.add(toDateField);
            form.add(new JLabel("Import File:"));
            JPanel fRow = new JPanel(new BorderLayout(4, 0));
            fRow.setBackground(BrandSwingTheme.WHITE);
            fRow.add(fileNameField, BorderLayout.CENTER);
            fRow.add(browseBtn, BorderLayout.EAST);
            form.add(fRow);
            form.add(dryRunCheck);
            form.add(cachedFormulaConsentCheck);

            add(form, BorderLayout.NORTH);
            JScrollPane scroll = new JScrollPane(payloadArea);
            scroll.setBorder(BorderFactory.createTitledBorder(
                "Import Content (XML <ENVELOPE> / JSONEx v1 — loaded via File Picker or pasted)"
            ));
            add(scroll, BorderLayout.CENTER);
        }

        private void chooseImportFile() {
            if (GraphicsEnvironment.isHeadless()) {
                return;
            }
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter(
                "XML / JSON / Excel (*.xml, *.json, *.xlsx)", "xml", "json", "xlsx"
            ));
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
                try {
                    Path p = chooser.getSelectedFile().toPath();
                    byte[] bytes = Files.readAllBytes(p);
                    setLoadedImportFile(p.getFileName().toString(), bytes);
                } catch (IOException ex) {
                    payloadArea.setText("Failed reading file: " + ex.getMessage());
                }
            }
        }

        public void setLoadedImportFile(String fileName, byte[] bytes) {
            this.fileNameField.setText(fileName == null ? "import.xml" : fileName);
            this.uploadedBinaryBytes = bytes == null ? null : bytes.clone();
            if (fileName != null && (fileName.endsWith(".xml") || fileName.endsWith(".json")) && bytes != null) {
                this.payloadArea.setText(new String(bytes, StandardCharsets.UTF_8));
            }
        }

        public JComboBox<String> directionCombo() {
            return directionCombo;
        }

        public JComboBox<String> formatCombo() {
            return formatCombo;
        }

        public JComboBox<String> scopeCombo() {
            return scopeCombo;
        }

        public JTextField fileNameField() {
            return fileNameField;
        }

        public JTextArea payloadArea() {
            return payloadArea;
        }

        public JCheckBox cachedFormulaConsentCheck() {
            return cachedFormulaConsentCheck;
        }

        public String direction() {
            return String.valueOf(directionCombo.getSelectedItem());
        }

        public String format() {
            return String.valueOf(formatCombo.getSelectedItem());
        }

        public String scope() {
            return String.valueOf(scopeCombo.getSelectedItem());
        }

        public Wave8MigrationExchangeDtos.ExportDataRequest buildExportRequest() {
            return new Wave8MigrationExchangeDtos.ExportDataRequest(
                scope(),
                LocalDate.parse(fromDateField.getText().trim()),
                LocalDate.parse(toDateField.getText().trim()),
                true, null, true, true, true, null
            );
        }

        public Wave8MigrationExchangeDtos.ImportDataRequest buildImportRequest() {
            String fmt = format();
            String text = payloadArea.getText();
            String dupRule = String.valueOf(duplicateRuleCombo.getSelectedItem());
            if ("XML".equals(fmt)) {
                if (text == null || text.isBlank()) {
                    throw new IllegalArgumentException("Load or enter canonical <ENVELOPE> XML content.");
                }
                return new Wave8MigrationExchangeDtos.ImportDataRequest(
                    fileNameField.getText().trim(), text, text, null, null, null,
                    null, scope(), dryRunCheck.isSelected(), dupRule, false, "CONTINUE_AND_LOG", false
                );
            }
            if ("JSONEX".equals(fmt)) {
                if (text == null || text.isBlank()) {
                    throw new IllegalArgumentException("Load or enter Release 7.2 JSONEx JSON content.");
                }
                return new Wave8MigrationExchangeDtos.ImportDataRequest(
                    fileNameField.getText().trim(), text, null, text, null, null,
                    null, scope(), dryRunCheck.isSelected(), dupRule, false, "CONTINUE_AND_LOG", false
                );
            }
            String b64 = uploadedBinaryBytes != null && uploadedBinaryBytes.length > 0
                ? Base64.getEncoder().encodeToString(uploadedBinaryBytes)
                : (text != null && !text.isBlank() ? text.trim() : null);
            if (b64 == null) {
                throw new IllegalArgumentException("Load an .xlsx workbook before importing Excel.");
            }
            return new Wave8MigrationExchangeDtos.ImportDataRequest(
                fileNameField.getText().trim(), null, null, null, b64, b64,
                null, scope(), dryRunCheck.isSelected(), dupRule, false, "CONTINUE_AND_LOG",
                cachedFormulaConsentCheck.isSelected()
            );
        }
    }

    // =========================================================================
    // 4. Resolve Import Exception & Sync Rule Panels
    // =========================================================================

    public static final class ResolveExceptionPanel extends JPanel {
        private final JTextField voucherTypeField;
        private final JTextField voucherDateField;
        private final JTextField debitLedgerField;
        private final JTextField creditLedgerField;
        private final JTextField amountField;
        private final JTextField narrationField;

        public ResolveExceptionPanel(BrandSwingTheme theme, Wave8MigrationExchangeDtos.ImportExceptionItemDto ex) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(520, 240));

            this.voucherTypeField = new JTextField("Journal", 18);
            this.voucherDateField = new JTextField("2026-04-15", 12);
            this.debitLedgerField = new JTextField("Cash", 22);
            this.creditLedgerField = new JTextField("Sales Account", 22);
            this.amountField = new JTextField("1000.00", 14);
            this.amountField.setFont(theme.amountFont(13));
            this.narrationField = new JTextField("Resolved import exception " + safe(ex.exceptionId()), 26);

            add(new JLabel("Exception ID / Code:"));
            add(new JLabel(safe(ex.exceptionId()) + " (" + safe(ex.errorCode()) + ")"));
            add(new JLabel("Voucher Type:"));
            add(voucherTypeField);
            add(new JLabel("Voucher Date (YYYY-MM-DD):"));
            add(voucherDateField);
            add(new JLabel("Debit Ledger Name:"));
            add(debitLedgerField);
            add(new JLabel("Credit Ledger Name:"));
            add(creditLedgerField);
            add(new JLabel("Exact Amount (\u20B9):"));
            add(amountField);
            add(new JLabel("Narration:"));
            add(narrationField);
        }

        public JTextField debitLedgerField() {
            return debitLedgerField;
        }

        public JTextField creditLedgerField() {
            return creditLedgerField;
        }

        public JTextField amountField() {
            return amountField;
        }

        public Wave8MigrationExchangeDtos.ResolveImportExceptionRequest buildRequest() {
            BigDecimal amt = Wave8WorkbenchRenderer.parseDec(amountField.getText());
            if (amt.signum() <= 0) {
                throw new IllegalArgumentException("Positive exact BigDecimal amount is required.");
            }
            return new Wave8MigrationExchangeDtos.ResolveImportExceptionRequest(
                voucherTypeField.getText().trim(),
                LocalDate.parse(voucherDateField.getText().trim()),
                debitLedgerField.getText().trim(),
                creditLedgerField.getText().trim(),
                amt.toPlainString(),
                narrationField.getText().trim()
            );
        }
    }

    public static final class CreateSyncRulePanel extends JPanel {
        private final JTextField ruleNameField;
        private final JComboBox<String> ruleTypeCombo;
        private final JComboBox<String> directionCombo;
        private final JTextField targetCompanyGuidField;
        private final JTextField targetCompanyNameField;
        private final JTextField serverUrlField;
        private final JComboBox<String> duplicateRuleCombo;

        public CreateSyncRulePanel(BrandSwingTheme theme) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(540, 250));
            this.ruleNameField = new JTextField("HO-Branch Nightly Sync", 24);
            this.ruleTypeCombo = new JComboBox<>(new String[]{"CLIENT", "SERVER"});
            this.directionCombo = new JComboBox<>(new String[]{"SEND_AND_RECEIVE", "SEND_ONLY", "RECEIVE_ONLY"});
            this.targetCompanyGuidField = new JTextField("", 30);
            this.targetCompanyNameField = new JTextField("Branch Company", 22);
            this.serverUrlField = new JTextField("https://localhost:8443", 24);
            this.duplicateRuleCombo = new JComboBox<>(new String[]{
                "MODIFY_WITH_NEW_DATA", "IGNORE_DUPLICATES", "COMBINE_OPENING_BALANCES"
            });

            add(new JLabel("Sync Rule Name:"));
            add(ruleNameField);
            add(new JLabel("Rule Type:"));
            add(ruleTypeCombo);
            add(new JLabel("Direction:"));
            add(directionCombo);
            add(new JLabel("Target Company GUID / UUID (distinct):"));
            add(targetCompanyGuidField);
            add(new JLabel("Target Company Name:"));
            add(targetCompanyNameField);
            add(new JLabel("Peer Server URL:"));
            add(serverUrlField);
            add(new JLabel("Master Duplicate Rule:"));
            add(duplicateRuleCombo);
        }

        public JTextField ruleNameField() {
            return ruleNameField;
        }

        public JTextField targetCompanyGuidField() {
            return targetCompanyGuidField;
        }

        public Wave8MigrationExchangeDtos.SyncRuleRequest buildRequest(UUID activeCompanyId) {
            if (ruleNameField.getText().isBlank()) {
                throw new IllegalArgumentException("Sync rule name is required.");
            }
            String targetGuid = targetCompanyGuidField.getText().trim();
            if (targetGuid.isBlank()) {
                throw new IllegalArgumentException("Target Company GUID / UUID is required for synchronization.");
            }
            if (activeCompanyId != null && activeCompanyId.toString().equalsIgnoreCase(targetGuid)) {
                throw new IllegalArgumentException(
                    "MC-SYNC-SELF-TARGET: Target Company GUID must be distinct from the active company."
                );
            }
            UUID parsedTargetId = null;
            try {
                parsedTargetId = UUID.fromString(targetGuid);
            } catch (IllegalArgumentException ignored) {
                parsedTargetId = null;
            }
            return new Wave8MigrationExchangeDtos.SyncRuleRequest(
                ruleNameField.getText().trim(),
                String.valueOf(ruleTypeCombo.getSelectedItem()),
                String.valueOf(directionCombo.getSelectedItem()),
                parsedTargetId,
                targetGuid,
                targetCompanyNameField.getText().trim(),
                serverUrlField.getText().trim(),
                String.valueOf(duplicateRuleCombo.getSelectedItem()),
                false
            );
        }
    }

    private static String safe(String v) {
        return v == null ? "" : v;
    }

    private static int parseIntOr(String raw, int fallback) {
        try {
            return Integer.parseInt(raw == null ? "" : raw.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
