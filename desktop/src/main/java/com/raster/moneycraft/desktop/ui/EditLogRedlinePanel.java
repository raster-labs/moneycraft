package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.MasterDtos;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/**
 * Immutable MCA Rule 3(1) Proviso Edit Log Redline Viewer panel for {@code Alt+Q} (WF-MST-018,
 * KEY-MST-008, KEY-MST-009, GAP-W2-SWG-008, GAP-W6-SWG-011).
 *
 * <p>Supports all 18 MCA Edit Log entity types, defaults to {@code Show Altered Values Only = true},
 * binds real physical {@code VK_F12} inside {@link JComponent#WHEN_IN_FOCUSED_WINDOW}, recursively
 * flattens nested JSON objects and arrays ({@code lines[0].amount}, {@code bankDetails.ifscCode}),
 * and supports selecting any baseline version to diff against.
 */
public final class EditLogRedlinePanel extends JPanel {

    public static final Set<String> SUPPORTED_ENTITY_TYPES = Set.of(
        "VOUCHER", "LEDGER", "ACCOUNT_GROUP", "STOCK_ITEM", "STOCK_GROUP", "STOCK_CATEGORY",
        "GODOWN", "UOM", "VOUCHER_TYPE", "COST_CENTRE", "GST_REGISTRATION", "COMPANY",
        "CURRENCY", "COST_CATEGORY", "PRICE_LIST", "BOM", "TDS_NATURE"
    );

    public static final List<String> ALL_18_EXPLORER_ENTITY_TYPES = List.of(
        "VOUCHER", "COMPANY", "ACCOUNT_GROUP", "LEDGER", "VOUCHER_TYPE", "COST_CATEGORY",
        "COST_CENTRE", "CURRENCY", "STOCK_GROUP", "STOCK_CATEGORY", "STOCK_ITEM", "UOM",
        "GODOWN", "PRICE_LIST", "BOM", "TDS_NATURE", "GST_REGISTRATION", "EMPLOYEE"
    );

    private static final Color DIFF_ADDED_BG = new Color(0xE8, 0xF5, 0xE9);
    private static final Color DIFF_CHANGED_BG = new Color(0xFF, 0xF4, 0xE5);
    private static final Color DIFF_REMOVED_BG = new Color(0xFD, 0xEC, 0xEA);

    private final String entityType;
    private final UUID entityId;
    private final JLabel headerSummaryLabel;
    private final JLabel statusLabel;
    private final JCheckBox alteredOnlyCheckBox;
    private final JComboBox<String> baselineVersionCombo;
    private final DefaultTableModel versionsTableModel;
    private final DefaultTableModel diffTableModel;
    private final JTable versionsTable;
    private final JTable diffTable;

    private List<MasterDtos.EditLogVersionDto> loadedVersions = List.of();
    private boolean showAlteredOnly = true;
    private boolean syncingBaselineCombo;

    public EditLogRedlinePanel(
        BrandSwingTheme theme,
        String entityType,
        UUID entityId,
        String displayName
    ) {
        super(new BorderLayout(8, 8));
        Objects.requireNonNull(theme, "theme must not be null");
        this.entityType = Objects.requireNonNull(entityType, "entityType must not be null");
        this.entityId = Objects.requireNonNull(entityId, "entityId must not be null");

        setBackground(BrandSwingTheme.WHITE);
        setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        setPreferredSize(new Dimension(820, 480));

        JPanel top = new JPanel(new BorderLayout(8, 4));
        top.setBackground(BrandSwingTheme.PAPER);
        top.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));

        String titleLabel = (displayName != null && !displayName.isBlank()) ? displayName : entityId.toString();
        this.headerSummaryLabel = new JLabel(
            "Entity: " + entityType + " \u2022 " + titleLabel + " [" + entityId + "]"
        );
        this.headerSummaryLabel.setFont(theme.identifierMonoFont(12));
        this.headerSummaryLabel.setForeground(BrandSwingTheme.INK);

        this.baselineVersionCombo = new JComboBox<>(new String[]{"Compare: Previous Version"});
        this.baselineVersionCombo.setFont(theme.bodyFont(12));
        this.baselineVersionCombo.addActionListener(e -> {
            if (!syncingBaselineCombo) {
                refreshDiffForSelectedVersion();
            }
        });

        this.alteredOnlyCheckBox = new JCheckBox("Show Altered Values Only [F12]", true);
        this.alteredOnlyCheckBox.setFont(theme.bodyFont(12));
        this.alteredOnlyCheckBox.setBackground(BrandSwingTheme.PAPER);
        this.alteredOnlyCheckBox.setForeground(BrandSwingTheme.INK);
        this.alteredOnlyCheckBox.addActionListener(e -> setShowAlteredOnly(alteredOnlyCheckBox.isSelected()));

        JPanel topRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        topRight.setOpaque(false);
        topRight.add(baselineVersionCombo);
        topRight.add(alteredOnlyCheckBox);
        top.add(headerSummaryLabel, BorderLayout.WEST);
        top.add(topRight, BorderLayout.EAST);

        this.statusLabel = new JLabel("Loading MCA Edit Log versions...");
        this.statusLabel.setFont(theme.bodyFont(12));
        this.statusLabel.setForeground(BrandSwingTheme.INK);
        top.add(statusLabel, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        this.versionsTableModel = new DefaultTableModel(
            new String[]{"Version", "Master / Alter ID", "Operation", "Actor", "Occurred At (UTC)", "SHA-256"},
            0
        ) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        this.versionsTable = new JTable(versionsTableModel);
        this.versionsTable.setFont(theme.bodyFont(12));
        this.versionsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.versionsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                refreshDiffForSelectedVersion();
            }
        });

        this.diffTableModel = new DefaultTableModel(
            new String[]{"Field Path", "Before Value", "After Value", "Diff Status"},
            0
        ) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        this.diffTable = new JTable(diffTableModel);
        this.diffTable.setFont(theme.bodyFont(12));
        this.diffTable.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(
                JTable table,
                Object value,
                boolean isSelected,
                boolean hasFocus,
                int row,
                int column
            ) {
                Component comp = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                if (!isSelected && row >= 0 && row < diffTableModel.getRowCount()) {
                    String status = String.valueOf(diffTableModel.getValueAt(row, 3));
                    if ("ALTERED".equals(status)) {
                        comp.setBackground(column == 1 ? DIFF_REMOVED_BG : (column == 2 ? DIFF_ADDED_BG : DIFF_CHANGED_BG));
                    } else {
                        comp.setBackground(BrandSwingTheme.WHITE);
                    }
                    comp.setForeground(BrandSwingTheme.INK);
                }
                return comp;
            }
        });

        JSplitPane split = new JSplitPane(
            JSplitPane.VERTICAL_SPLIT,
            new JScrollPane(versionsTable),
            new JScrollPane(diffTable)
        );
        split.setDividerLocation(160);
        split.setResizeWeight(0.38);
        add(split, BorderLayout.CENTER);

        // GAP-W6-SWG-011: Bind real physical VK_F12 directly inside EditLogRedlinePanel
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(
            KeyStroke.getKeyStroke(KeyEvent.VK_F12, 0),
            "audit.toggleAlteredOnly"
        );
        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(
            KeyStroke.getKeyStroke(KeyEvent.VK_F12, 0),
            "audit.toggleAlteredOnly"
        );
        getActionMap().put("audit.toggleAlteredOnly", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                toggleShowAlteredOnly();
            }
        });
    }

    public String entityType() {
        return entityType;
    }

    public UUID entityId() {
        return entityId;
    }

    public boolean isShowAlteredOnly() {
        return showAlteredOnly;
    }

    public void setShowAlteredOnly(boolean alteredOnly) {
        this.showAlteredOnly = alteredOnly;
        if (alteredOnlyCheckBox.isSelected() != alteredOnly) {
            alteredOnlyCheckBox.setSelected(alteredOnly);
        }
        refreshDiffForSelectedVersion();
    }

    public void toggleShowAlteredOnly() {
        setShowAlteredOnly(!showAlteredOnly);
    }

    public JCheckBox alteredOnlyCheckBox() {
        return alteredOnlyCheckBox;
    }

    public JComboBox<String> baselineVersionCombo() {
        return baselineVersionCombo;
    }

    public JLabel statusLabel() {
        return statusLabel;
    }

    public DefaultTableModel versionsTableModel() {
        return versionsTableModel;
    }

    public DefaultTableModel diffTableModel() {
        return diffTableModel;
    }

    public JTable versionsTable() {
        return versionsTable;
    }

    public JTable diffTable() {
        return diffTable;
    }

    public void setErrorText(String message) {
        statusLabel.setForeground(BrandSwingTheme.ERROR);
        statusLabel.setText(message == null ? "Failed loading MCA Edit Log." : message);
    }

    public void populateVersions(List<MasterDtos.EditLogVersionDto> versions) {
        this.loadedVersions = versions == null ? List.of() : List.copyOf(versions);
        versionsTableModel.setRowCount(0);
        diffTableModel.setRowCount(0);
        syncingBaselineCombo = true;
        try {
            baselineVersionCombo.removeAllItems();
            baselineVersionCombo.addItem("Compare: Previous Version");
            for (MasterDtos.EditLogVersionDto v : loadedVersions) {
                baselineVersionCombo.addItem("Compare vs v" + v.versionNo() + " (" + nonNull(v.operation()) + ")");
            }
            baselineVersionCombo.setSelectedIndex(0);
        } finally {
            syncingBaselineCombo = false;
        }
        if (loadedVersions.isEmpty()) {
            statusLabel.setForeground(BrandSwingTheme.INK);
            statusLabel.setText("No matching records — no MCA Edit Log versions recorded yet for " + entityType);
            return;
        }
        for (MasterDtos.EditLogVersionDto v : loadedVersions) {
            String sha = v.snapshotSha256Hex() != null && v.snapshotSha256Hex().length() > 16
                ? v.snapshotSha256Hex().substring(0, 16) + "\u2026"
                : nonNull(v.snapshotSha256Hex());
            String opText = nonNull(v.operation());
            if ("CANCEL".equalsIgnoreCase(opText) && v.voucherNumberSnapshot() != null
                && !v.voucherNumberSnapshot().isBlank()) {
                opText = opText + " (No. " + v.voucherNumberSnapshot() + " Retained)";
            }
            versionsTableModel.addRow(new Object[]{
                "v" + v.versionNo(),
                "M:" + v.masterId() + " / A:" + v.alterId(),
                opText,
                v.actorUsername() != null ? v.actorUsername() : "system",
                v.occurredAt() != null ? v.occurredAt().toString() : "",
                sha
            });
        }
        int selectIdx = loadedVersions.size() - 1;
        versionsTable.setRowSelectionInterval(selectIdx, selectIdx);
        refreshDiffForSelectedVersion();
        statusLabel.setForeground(BrandSwingTheme.INK);
        statusLabel.setText(
            "Loaded " + loadedVersions.size() + " MCA Edit Log version(s) ("
                + (showAlteredOnly ? "Show Altered Values Only" : "All Snapshot Fields") + ")"
        );
    }

    public void refreshDiffForSelectedVersion() {
        diffTableModel.setRowCount(0);
        if (loadedVersions.isEmpty()) {
            return;
        }
        int row = versionsTable.getSelectedRow();
        if (row < 0 || row >= loadedVersions.size()) {
            row = loadedVersions.size() - 1;
        }
        MasterDtos.EditLogVersionDto current = loadedVersions.get(row);
        int selectedBaselineIdx = baselineVersionCombo.getSelectedIndex();
        boolean customBaseline = selectedBaselineIdx > 0 && (selectedBaselineIdx - 1) < loadedVersions.size();
        MasterDtos.EditLogVersionDto previous = customBaseline
            ? loadedVersions.get(selectedBaselineIdx - 1)
            : (row > 0 ? loadedVersions.get(row - 1) : null);

        Map<String, Object> curSnap = extractRecursiveFlatMap(current.canonicalSnapshot());
        Map<String, Object> prevSnap = previous != null ? extractRecursiveFlatMap(previous.canonicalSnapshot()) : Map.of();

        Map<String, MasterDtos.EditLogChangedFieldDto> changedByPath = new LinkedHashMap<>();
        if (!customBaseline) {
            for (MasterDtos.EditLogChangedFieldDto cf : current.changedFields()) {
                if (cf != null && cf.fieldPath() != null) {
                    if (isNestedComposite(cf.beforeValue()) || isNestedComposite(cf.afterValue())) {
                        Map<String, Object> beforeFlat = new LinkedHashMap<>();
                        Map<String, Object> afterFlat = new LinkedHashMap<>();
                        flattenRecursive(cf.fieldPath(), cf.beforeValue(), beforeFlat);
                        flattenRecursive(cf.fieldPath(), cf.afterValue(), afterFlat);
                        Set<String> leafKeys = new LinkedHashSet<>();
                        leafKeys.addAll(beforeFlat.keySet());
                        leafKeys.addAll(afterFlat.keySet());
                        for (String leafKey : leafKeys) {
                            Object b = beforeFlat.get(leafKey);
                            Object a = afterFlat.get(leafKey);
                            if (!Objects.equals(stringifyValue(b), stringifyValue(a))) {
                                changedByPath.put(leafKey, new MasterDtos.EditLogChangedFieldDto(leafKey, b, a));
                            }
                        }
                    } else {
                        changedByPath.put(cf.fieldPath(), cf);
                    }
                }
            }
        }

        if (changedByPath.isEmpty() && (!curSnap.isEmpty() || !prevSnap.isEmpty())) {
            Set<String> keys = new LinkedHashSet<>();
            keys.addAll(prevSnap.keySet());
            keys.addAll(curSnap.keySet());
            for (String key : keys) {
                Object before = prevSnap.get(key);
                Object after = curSnap.get(key);
                if (!Objects.equals(stringifyValue(before), stringifyValue(after))) {
                    changedByPath.put(key, new MasterDtos.EditLogChangedFieldDto(key, before, after));
                }
            }
        }

        if (showAlteredOnly) {
            for (MasterDtos.EditLogChangedFieldDto cf : changedByPath.values()) {
                diffTableModel.addRow(new Object[]{
                    cf.fieldPath(),
                    stringifyValue(cf.beforeValue()),
                    stringifyValue(cf.afterValue()),
                    "ALTERED"
                });
            }
        } else {
            Set<String> allKeys = new LinkedHashSet<>();
            allKeys.addAll(changedByPath.keySet());
            allKeys.addAll(curSnap.keySet());
            allKeys.addAll(prevSnap.keySet());
            for (String key : allKeys) {
                MasterDtos.EditLogChangedFieldDto changed = changedByPath.get(key);
                if (changed != null) {
                    diffTableModel.addRow(new Object[]{
                        key,
                        stringifyValue(changed.beforeValue()),
                        stringifyValue(changed.afterValue()),
                        "ALTERED"
                    });
                } else {
                    String val = stringifyValue(curSnap.containsKey(key) ? curSnap.get(key) : prevSnap.get(key));
                    diffTableModel.addRow(new Object[]{
                        key,
                        val,
                        val,
                        "UNCHANGED"
                    });
                }
            }
        }

        String baselineTag = previous == null ? "initial" : ("v" + previous.versionNo());
        statusLabel.setText(
            "Version v" + current.versionNo() + " vs " + baselineTag + " (" + nonNull(current.operation()) + ") \u2014 "
                + diffTableModel.getRowCount() + " field(s) shown ["
                + (showAlteredOnly ? "Show Altered Values Only" : "All Snapshot Fields") + "]"
        );
    }

    /**
     * Recursively flattens nested JSON maps and lists into dotted/indexed leaf paths
     * (e.g., {@code lines[0].amount}, {@code bankDetails.ifscCode}) ({@code GAP-W6-SWG-011}).
     */
    public static Map<String, Object> extractRecursiveFlatMap(Object snapshot) {
        if (snapshot == null) {
            return Map.of();
        }
        Map<String, Object> flat = new LinkedHashMap<>();
        flattenRecursive("", snapshot, flat);
        return flat;
    }

    private static void flattenRecursive(String prefix, Object node, Map<String, Object> out) {
        if (node instanceof Map<?, ?> rawMap) {
            if (rawMap.isEmpty() && !prefix.isEmpty()) {
                out.put(prefix, "{}");
                return;
            }
            List<Map.Entry<?, ?>> entries = new ArrayList<>(rawMap.entrySet());
            for (Map.Entry<?, ?> entry : entries) {
                if (entry.getKey() == null) {
                    continue;
                }
                String key = String.valueOf(entry.getKey());
                String nextPrefix = prefix.isEmpty() ? key : prefix + "." + key;
                flattenRecursive(nextPrefix, entry.getValue(), out);
            }
            return;
        }
        if (node instanceof List<?> rawList) {
            if (rawList.isEmpty() && !prefix.isEmpty()) {
                out.put(prefix, "[]");
                return;
            }
            for (int i = 0; i < rawList.size(); i++) {
                String nextPrefix = prefix + "[" + i + "]";
                flattenRecursive(nextPrefix, rawList.get(i), out);
            }
            return;
        }
        if (!prefix.isEmpty()) {
            out.put(prefix, node);
        }
    }

    private static boolean isNestedComposite(Object value) {
        return value instanceof Map<?, ?> || value instanceof List<?>;
    }

    private static String stringifyValue(Object value) {
        return value == null ? "\u2014" : String.valueOf(value);
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
