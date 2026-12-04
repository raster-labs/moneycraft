package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.Wave8MigrationExchangeDtos;
import com.raster.moneycraft.desktop.keyboard.StateTokenRole;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * Interactive Swing dialog body panels for Wave 8 Visual Extensions Workbench ({@code W8-SWG-004}):
 * Custom Fields CRUD, {@code MC-EXTENSION-PACKAGE-1} Package Authoring/JSON Upload, Pure-BigDecimal
 * FEEL &amp; Multi-Row DMN Decision Table Evaluator, Static {@code .tdl} Importer (Zero Runtime
 * Execution), and Read-Only ODBC Projection Query Runner.
 */
public final class Wave8ExtensionWorkbenchDialogs {

    private Wave8ExtensionWorkbenchDialogs() {
    }

    // =========================================================================
    // 1. Custom Field Create / Edit Dialog (`extension.workbench`)
    // =========================================================================

    public static final class CustomFieldEditorPanel extends JPanel {
        private final boolean editMode;
        private final JTextField namespaceField;
        private final JComboBox<String> ownerEntityCombo;
        private final JTextField fieldCodeField;
        private final JTextField labelField;
        private final JComboBox<String> dataTypeCombo;
        private final JComboBox<String> protectionClassCombo;
        private final JTextField uiAnchorField;
        private final JTextField defaultValueField;
        private final JTextField enumOptionsField;
        private final JCheckBox requiredCheck;
        private final JCheckBox activeCheck;

        public CustomFieldEditorPanel(
            BrandSwingTheme theme,
            Wave8MigrationExchangeDtos.CustomFieldDefDto existing
        ) {
            super(new GridLayout(0, 2, 8, 5));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(560, 320));
            this.editMode = existing != null;

            this.namespaceField = new JTextField(
                existing != null ? safe(existing.namespace()) : "com.raster.erp.custom", 24
            );
            this.namespaceField.setEnabled(!editMode);
            this.ownerEntityCombo = new JComboBox<>(new String[]{"LEDGER", "STOCK_ITEM", "VOUCHER"});
            if (existing != null && existing.ownerEntityType() != null) {
                ownerEntityCombo.setSelectedItem(existing.ownerEntityType());
            }
            this.ownerEntityCombo.setEnabled(!editMode);
            this.fieldCodeField = new JTextField(existing != null ? safe(existing.fieldCode()) : "po_ref_code", 20);
            this.fieldCodeField.setEnabled(!editMode);
            this.labelField = new JTextField(existing != null ? safe(existing.label()) : "PO Reference Code", 24);
            this.dataTypeCombo = new JComboBox<>(new String[]{"TEXT", "EXACT_DECIMAL", "DATE", "BOOLEAN", "ENUM"});
            if (existing != null && existing.dataType() != null) {
                dataTypeCombo.setSelectedItem(existing.dataType());
            }
            this.dataTypeCombo.setEnabled(!editMode);
            this.protectionClassCombo = new JComboBox<>(new String[]{"STANDARD", "SELECTED_PRIVATE"});
            if (existing != null && existing.protectionClass() != null) {
                protectionClassCombo.setSelectedItem(existing.protectionClass());
            }
            this.protectionClassCombo.setEnabled(!editMode);
            this.uiAnchorField = new JTextField(
                existing != null ? safe(existing.uiAnchor()) : "VOUCHER_HEADER_EXTRA", 22
            );
            this.defaultValueField = new JTextField(existing != null ? safe(existing.defaultValue()) : "", 20);
            this.enumOptionsField = new JTextField(
                existing != null && !existing.enumOptions().isEmpty()
                    ? String.join(", ", existing.enumOptions()) : "",
                22
            );
            this.requiredCheck = new JCheckBox("Required Field", existing != null && existing.requiredFlag());
            this.requiredCheck.setBackground(BrandSwingTheme.WHITE);
            this.activeCheck = new JCheckBox("Active", existing == null || existing.active());
            this.activeCheck.setBackground(BrandSwingTheme.WHITE);

            add(new JLabel("Reverse-DNS Namespace:"));
            add(namespaceField);
            add(new JLabel("Owner Entity Type:"));
            add(ownerEntityCombo);
            add(new JLabel("Field Code (snake_case):"));
            add(fieldCodeField);
            add(new JLabel("Display Label:"));
            add(labelField);
            add(new JLabel("Data Type:"));
            add(dataTypeCombo);
            add(new JLabel("Protection Class:"));
            add(protectionClassCombo);
            add(new JLabel("Semantic UI Anchor:"));
            add(uiAnchorField);
            add(new JLabel("Default Value:"));
            add(defaultValueField);
            add(new JLabel("Enum Options (comma-separated):"));
            add(enumOptionsField);
            add(requiredCheck);
            add(activeCheck);
        }

        public JTextField namespaceField() {
            return namespaceField;
        }

        public JComboBox<String> ownerEntityCombo() {
            return ownerEntityCombo;
        }

        public JTextField fieldCodeField() {
            return fieldCodeField;
        }

        public JTextField labelField() {
            return labelField;
        }

        public JComboBox<String> protectionClassCombo() {
            return protectionClassCombo;
        }

        public JCheckBox requiredCheck() {
            return requiredCheck;
        }

        public Wave8MigrationExchangeDtos.UpsertCustomFieldDefRequest buildCreateRequest() {
            if (fieldCodeField.getText().isBlank() || labelField.getText().isBlank()) {
                throw new IllegalArgumentException("Field code and display label are required.");
            }
            List<String> enums = parseCommaList(enumOptionsField.getText());
            String dt = String.valueOf(dataTypeCombo.getSelectedItem());
            return new Wave8MigrationExchangeDtos.UpsertCustomFieldDefRequest(
                namespaceField.getText().trim(),
                null,
                String.valueOf(ownerEntityCombo.getSelectedItem()),
                fieldCodeField.getText().trim(),
                labelField.getText().trim(),
                dt,
                "EXACT_DECIMAL".equals(dt) ? 2 : null,
                enums.isEmpty() ? null : enums,
                emptyToNull(defaultValueField.getText()),
                String.valueOf(protectionClassCombo.getSelectedItem()),
                uiAnchorField.getText().trim(),
                requiredCheck.isSelected()
            );
        }

        public Wave8MigrationExchangeDtos.UpdateCustomFieldDefRequest buildUpdateRequest() {
            if (labelField.getText().isBlank()) {
                throw new IllegalArgumentException("Display label is required.");
            }
            List<String> enums = parseCommaList(enumOptionsField.getText());
            return new Wave8MigrationExchangeDtos.UpdateCustomFieldDefRequest(
                labelField.getText().trim(),
                requiredCheck.isSelected(),
                emptyToNull(defaultValueField.getText()),
                uiAnchorField.getText().trim(),
                enums.isEmpty() ? null : enums,
                activeCheck.isSelected()
            );
        }
    }

    // =========================================================================
    // 2. MC-EXTENSION-PACKAGE-1 Create / JSON Upload Dialog
    // =========================================================================

    public static final class ExtensionPackageEditorPanel extends JPanel {
        private final JTextField namespaceField;
        private final JTextField displayNameField;
        private final JTextArea rawJsonArea;

        public ExtensionPackageEditorPanel(BrandSwingTheme theme) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(640, 360));

            this.namespaceField = new JTextField("com.raster.erp.gst.guard", 26);
            this.displayNameField = new JTextField("High-Value Invoice Guard Pack", 26);
            this.rawJsonArea = new JTextArea(10, 54);
            this.rawJsonArea.setFont(theme.identifierMonoFont(12));

            JButton loadJsonBtn = theme.createStyledActionButton("Load Package JSON...", StateTokenRole.ACTION_SECONDARY);
            loadJsonBtn.addActionListener(e -> choosePackageJson());

            JPanel form = new JPanel(new GridLayout(0, 2, 8, 5));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("Reverse-DNS Namespace:"));
            form.add(namespaceField);
            form.add(new JLabel("Package Display Name:"));
            form.add(displayNameField);
            form.add(new JLabel("Import JSON Schema 2020-12 Package:"));
            form.add(loadJsonBtn);
            add(form, BorderLayout.NORTH);

            JScrollPane scroll = new JScrollPane(rawJsonArea);
            scroll.setBorder(BorderFactory.createTitledBorder(
                "Optional Raw MC-EXTENSION-PACKAGE-1 JSON (leave blank for structured starter package)"
            ));
            add(scroll, BorderLayout.CENTER);
        }

        private void choosePackageJson() {
            if (GraphicsEnvironment.isHeadless()) {
                return;
            }
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter("Extension Package JSON (*.json)", "json"));
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
                try {
                    rawJsonArea.setText(Files.readString(chooser.getSelectedFile().toPath(), StandardCharsets.UTF_8));
                } catch (IOException ex) {
                    rawJsonArea.setText("Failed reading JSON: " + ex.getMessage());
                }
            }
        }

        public JTextField namespaceField() {
            return namespaceField;
        }

        public JTextField displayNameField() {
            return displayNameField;
        }

        public JTextArea rawJsonArea() {
            return rawJsonArea;
        }

        public Wave8MigrationExchangeDtos.CreateExtensionPackageRequest buildRequest() {
            if (namespaceField.getText().isBlank() || displayNameField.getText().isBlank()) {
                throw new IllegalArgumentException("Namespace and package display name are required.");
            }
            String raw = rawJsonArea.getText().trim();
            return new Wave8MigrationExchangeDtos.CreateExtensionPackageRequest(
                namespaceField.getText().trim(),
                null,
                displayNameField.getText().trim(),
                "https://json-schema.org/draft/2020-12/schema",
                List.of("DEFAULT"),
                List.of(),
                List.of(),
                List.of(new Wave8MigrationExchangeDtos.FeelRuleSpecDto(
                    "RULE_POS_AMOUNT", "Positive Voucher Check", "VOUCHER", "WARN",
                    "amount > 0", "Amount must be positive", 1
                )),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                raw.isBlank() ? null : raw
            );
        }
    }

    // =========================================================================
    // 3. Interactive Pure-BigDecimal FEEL & Multi-Row DMN Sandbox Dialog
    // =========================================================================

    public static final class FeelDmnSandboxPanel extends JPanel {
        private final JComboBox<String> modeCombo;
        private final JTextField feelExpressionField;
        private final JTextField dmnTableCodeField;
        private final JComboBox<String> dmnHitPolicyCombo;
        private final JTextField dmnInputExprsField;
        private final DefaultTableModel dmnRulesModel;
        private final JTable dmnRulesTable;
        private final JTextField inputsKvField;
        private final JLabel resultBannerLabel;

        public FeelDmnSandboxPanel(BrandSwingTheme theme) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(720, 440));

            this.modeCombo = new JComboBox<>(new String[]{"FEEL_EXPRESSION", "DMN_DECISION_TABLE"});
            this.feelExpressionField = new JTextField("ROUND(amount * 0.18, 2)", 32);
            this.feelExpressionField.setFont(theme.identifierMonoFont(12));
            this.dmnTableCodeField = new JTextField("APPROVAL_TIER_TABLE", 20);
            this.dmnHitPolicyCombo = new JComboBox<>(new String[]{"FIRST", "UNIQUE", "COLLECT"});
            this.dmnInputExprsField = new JTextField("amount", 20);
            this.inputsKvField = new JTextField("amount=750000.00, stateCode=33", 36);
            this.inputsKvField.setFont(theme.identifierMonoFont(12));
            this.resultBannerLabel = new JLabel(
                "Pure-BigDecimal sandbox (AST depth <= 32, steps <= 500, zero float/double)"
            );
            this.resultBannerLabel.setFont(theme.bodyFont(12));

            this.dmnRulesModel = new DefaultTableModel(
                new String[]{"Rule ID", "Input Entries (comma-sep)", "Outcome", "Message"}, 0
            );
            dmnRulesModel.addRow(new Object[]{"R1", "> 500000", "REQUIRE_CFO_APPROVAL", "Exceeds Rs 5 Lakh threshold"});
            dmnRulesModel.addRow(new Object[]{"R2", "> 100000", "REQUIRE_MANAGER_APPROVAL", "Exceeds Rs 1 Lakh threshold"});
            dmnRulesModel.addRow(new Object[]{"R3", "-", "AUTO_APPROVE", "Within standard threshold"});
            this.dmnRulesTable = new JTable(dmnRulesModel);

            JButton addRuleBtn = theme.createStyledActionButton("+ Add DMN Rule", StateTokenRole.ACTION_SECONDARY);
            addRuleBtn.addActionListener(e -> dmnRulesModel.addRow(new Object[]{
                "R" + (dmnRulesModel.getRowCount() + 1), "-", "ALLOW", "Custom rule"
            }));
            JButton removeRuleBtn = theme.createStyledActionButton("- Remove Rule", StateTokenRole.ACTION_DANGER);
            removeRuleBtn.addActionListener(e -> {
                int sel = dmnRulesTable.getSelectedRow();
                if (sel >= 0) {
                    dmnRulesModel.removeRow(sel);
                }
            });

            JPanel topForm = new JPanel(new GridLayout(0, 2, 8, 5));
            topForm.setBackground(BrandSwingTheme.WHITE);
            topForm.add(new JLabel("Evaluation Mode:"));
            topForm.add(modeCombo);
            topForm.add(new JLabel("FEEL Expression (Pure BigDecimal):"));
            topForm.add(feelExpressionField);
            topForm.add(new JLabel("DMN Table Code / Hit Policy:"));
            JPanel dmnHdr = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
            dmnHdr.setBackground(BrandSwingTheme.WHITE);
            dmnHdr.add(dmnTableCodeField);
            dmnHdr.add(dmnHitPolicyCombo);
            topForm.add(dmnHdr);
            topForm.add(new JLabel("DMN Input Expressions (comma-sep):"));
            topForm.add(dmnInputExprsField);
            topForm.add(new JLabel("Inputs (key=value, comma-sep):"));
            topForm.add(inputsKvField);

            add(topForm, BorderLayout.NORTH);

            JPanel rulesPanel = new JPanel(new BorderLayout(4, 4));
            rulesPanel.setBackground(BrandSwingTheme.WHITE);
            rulesPanel.setBorder(BorderFactory.createTitledBorder("Multi-Row DMN Decision Table Rules"));
            rulesPanel.add(new JScrollPane(dmnRulesTable), BorderLayout.CENTER);
            JPanel ruleBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
            ruleBtns.setBackground(BrandSwingTheme.PAPER);
            ruleBtns.add(addRuleBtn);
            ruleBtns.add(removeRuleBtn);
            rulesPanel.add(ruleBtns, BorderLayout.SOUTH);
            add(rulesPanel, BorderLayout.CENTER);
            add(resultBannerLabel, BorderLayout.SOUTH);
        }

        public JComboBox<String> modeCombo() {
            return modeCombo;
        }

        public JTextField feelExpressionField() {
            return feelExpressionField;
        }

        public JComboBox<String> dmnHitPolicyCombo() {
            return dmnHitPolicyCombo;
        }

        public DefaultTableModel dmnRulesModel() {
            return dmnRulesModel;
        }

        public JTextField inputsKvField() {
            return inputsKvField;
        }

        public JLabel resultBannerLabel() {
            return resultBannerLabel;
        }

        public void showEvaluationResult(Wave8MigrationExchangeDtos.EvaluatePreviewResponse resp) {
            if (resp == null) {
                return;
            }
            resultBannerLabel.setText(
                (resp.valid() ? "VALID" : "INVALID")
                    + " | Type=" + safe(resp.resultType())
                    + " | Value=" + safe(resp.resultValue())
                    + " | Outcome=" + safe(resp.outcome())
                    + " | Matched=" + String.join(",", resp.matchedRuleIds())
                    + " | AST=" + resp.astDepth() + " Steps=" + resp.stepsConsumed()
            );
        }

        public Wave8MigrationExchangeDtos.EvaluatePreviewRequest buildRequest() {
            if (dmnRulesTable.isEditing() && dmnRulesTable.getCellEditor() != null) {
                dmnRulesTable.getCellEditor().stopCellEditing();
            }
            Map<String, Object> inputs = parseKeyValues(inputsKvField.getText());
            if ("DMN_DECISION_TABLE".equals(modeCombo.getSelectedItem())) {
                List<String> inputExprs = parseCommaList(dmnInputExprsField.getText());
                List<Wave8MigrationExchangeDtos.DmnDecisionRuleRowDto> rules = new ArrayList<>();
                for (int r = 0; r < dmnRulesModel.getRowCount(); r++) {
                    String rid = String.valueOf(dmnRulesModel.getValueAt(r, 0)).trim();
                    List<String> entries = parseCommaList(String.valueOf(dmnRulesModel.getValueAt(r, 1)));
                    String outcome = String.valueOf(dmnRulesModel.getValueAt(r, 2)).trim();
                    String msg = String.valueOf(dmnRulesModel.getValueAt(r, 3)).trim();
                    rules.add(new Wave8MigrationExchangeDtos.DmnDecisionRuleRowDto(rid, entries, outcome, msg));
                }
                Wave8MigrationExchangeDtos.DmnDecisionTableDto table =
                    new Wave8MigrationExchangeDtos.DmnDecisionTableDto(
                        dmnTableCodeField.getText().trim(),
                        "Interactive DMN Preview",
                        "VOUCHER",
                        String.valueOf(dmnHitPolicyCombo.getSelectedItem()),
                        inputExprs,
                        rules
                    );
                return new Wave8MigrationExchangeDtos.EvaluatePreviewRequest(null, table, inputs);
            }
            String expr = feelExpressionField.getText().trim();
            if (expr.isBlank()) {
                throw new IllegalArgumentException("FEEL expression is required.");
            }
            return new Wave8MigrationExchangeDtos.EvaluatePreviewRequest(expr, null, inputs);
        }
    }

    // =========================================================================
    // 4. Static .tdl Importer Dialog (`extension.tdlImport`)
    // =========================================================================

    public static final class TdlStaticImporterPanel extends JPanel {
        private final JTextField projectNameField;
        private final JTextField fileNameField;
        private final JTextField sourceVersionField;
        private final JTextArea tdlSourceArea;
        private byte[] uploadedTdlBytes;

        public TdlStaticImporterPanel(BrandSwingTheme theme) {
            super(new BorderLayout(8, 8));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(660, 380));

            this.projectNameField = new JTextField("Custom Invoice UDF Migration", 26);
            this.fileNameField = new JTextField("invoice-udf.tdl", 22);
            this.sourceVersionField = new JTextField("7.2", 10);
            this.tdlSourceArea = new JTextArea(
                "[System: UDF]\n    MyPoNumber : String : 1001\n\n[#Part: EI BaseInfo]\n    Add : Line : MyPoLine\n",
                10, 52
            );
            this.tdlSourceArea.setFont(theme.identifierMonoFont(12));

            JButton browseBtn = theme.createStyledActionButton("Load .tdl / .txt...", StateTokenRole.ACTION_SECONDARY);
            browseBtn.addActionListener(e -> chooseTdlFile());

            JPanel form = new JPanel(new GridLayout(0, 2, 8, 5));
            form.setBackground(BrandSwingTheme.WHITE);
            form.add(new JLabel("Project Name:"));
            form.add(projectNameField);
            form.add(new JLabel("TDL File Name:"));
            JPanel fRow = new JPanel(new BorderLayout(4, 0));
            fRow.setBackground(BrandSwingTheme.WHITE);
            fRow.add(fileNameField, BorderLayout.CENTER);
            fRow.add(browseBtn, BorderLayout.EAST);
            form.add(fRow);
            form.add(new JLabel("Source Version Claim:"));
            form.add(sourceVersionField);
            add(form, BorderLayout.NORTH);

            JScrollPane scroll = new JScrollPane(tdlSourceArea);
            scroll.setBorder(BorderFactory.createTitledBorder(
                "Static .tdl Source (Strictly lexical analysis — ZERO runtime execution)"
            ));
            add(scroll, BorderLayout.CENTER);
        }

        private void chooseTdlFile() {
            if (GraphicsEnvironment.isHeadless()) {
                return;
            }
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter("Static TDL Source (*.tdl, *.txt)", "tdl", "txt"));
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
                try {
                    Path p = chooser.getSelectedFile().toPath();
                    setLoadedTdlFile(p.getFileName().toString(), Files.readAllBytes(p));
                } catch (IOException ex) {
                    tdlSourceArea.setText("Failed reading .tdl file: " + ex.getMessage());
                }
            }
        }

        public void setLoadedTdlFile(String fileName, byte[] bytes) {
            this.fileNameField.setText(fileName == null ? "project.tdl" : fileName);
            this.uploadedTdlBytes = bytes == null ? null : bytes.clone();
            if (bytes != null) {
                this.tdlSourceArea.setText(new String(bytes, StandardCharsets.UTF_8));
            }
        }

        public JTextField projectNameField() {
            return projectNameField;
        }

        public JTextArea tdlSourceArea() {
            return tdlSourceArea;
        }

        public Wave8MigrationExchangeDtos.ImportTdlProjectRequest buildRequest() {
            String text = tdlSourceArea.getText();
            if ((text == null || text.isBlank()) && (uploadedTdlBytes == null || uploadedTdlBytes.length == 0)) {
                throw new IllegalArgumentException("Load a .tdl file or enter static TDL text to analyze.");
            }
            return new Wave8MigrationExchangeDtos.ImportTdlProjectRequest(
                projectNameField.getText().trim(),
                fileNameField.getText().trim(),
                sourceVersionField.getText().trim(),
                text,
                uploadedTdlBytes != null ? Base64.getEncoder().encodeToString(uploadedTdlBytes) : null,
                Map.of()
            );
        }
    }

    // =========================================================================
    // 5. Read-Only ODBC Projection Query Dialog
    // =========================================================================

    public static final class OdbcProjectionQueryPanel extends JPanel {
        private final JComboBox<String> projectionCombo;
        private final JTextField fromDateField;
        private final JTextField toDateField;
        private final JTextField limitField;
        private final JCheckBox includeOptionalCheck;

        public OdbcProjectionQueryPanel(BrandSwingTheme theme, LocalDate from, LocalDate to) {
            super(new GridLayout(0, 2, 8, 6));
            setBackground(BrandSwingTheme.WHITE);
            setPreferredSize(new Dimension(500, 210));

            this.projectionCombo = new JComboBox<>(new String[]{
                "TRIAL_BALANCE", "LEDGERS", "VOUCHER_REGISTER", "STOCK_SUMMARY"
            });
            this.fromDateField = new JTextField(from != null ? from.toString() : "2026-04-01", 12);
            this.toDateField = new JTextField(to != null ? to.toString() : "2027-03-31", 12);
            this.limitField = new JTextField("100", 8);
            this.includeOptionalCheck = new JCheckBox("Include Optional Vouchers", false);
            this.includeOptionalCheck.setBackground(BrandSwingTheme.WHITE);

            add(new JLabel("Read-Only Projection:"));
            add(projectionCombo);
            add(new JLabel("From Date (YYYY-MM-DD):"));
            add(fromDateField);
            add(new JLabel("To Date (YYYY-MM-DD):"));
            add(toDateField);
            add(new JLabel("Row Limit (1..1000):"));
            add(limitField);
            add(new JLabel("Options:"));
            add(includeOptionalCheck);
        }

        public JComboBox<String> projectionCombo() {
            return projectionCombo;
        }

        public Wave8MigrationExchangeDtos.OdbcProjectionQueryRequest buildRequest() {
            int limit = 100;
            try {
                limit = Math.max(1, Math.min(1000, Integer.parseInt(limitField.getText().trim())));
            } catch (NumberFormatException ignored) {
                limit = 100;
            }
            return new Wave8MigrationExchangeDtos.OdbcProjectionQueryRequest(
                String.valueOf(projectionCombo.getSelectedItem()),
                LocalDate.parse(fromDateField.getText().trim()),
                LocalDate.parse(toDateField.getText().trim()),
                includeOptionalCheck.isSelected(),
                limit,
                null
            );
        }
    }

    private static String safe(String v) {
        return v == null ? "" : v;
    }

    private static String emptyToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static List<String> parseCommaList(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .toList();
    }

    private static Map<String, Object> parseKeyValues(String raw) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) {
            return map;
        }
        for (String pair : raw.split(",")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String k = pair.substring(0, eq).trim();
            String v = pair.substring(eq + 1).trim();
            if (!k.isEmpty()) {
                map.put(k, v);
            }
        }
        return map;
    }
}
