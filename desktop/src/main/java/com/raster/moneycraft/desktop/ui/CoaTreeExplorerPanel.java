package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.CoaTreeDto;
import com.raster.moneycraft.desktop.client.dto.CoaTreeNodeDto;
import com.raster.moneycraft.desktop.client.dto.MasterDtos;
import com.raster.moneycraft.desktop.keyboard.StateTokenRole;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;

/**
 * Hierarchical collapsible Chart of Accounts ({@code H}) Explorer with real {@code Alt+F1}
 * Detailed/Condensed expand/collapse, live search matching leaf ledgers even when collapsed,
 * {@code F10} switcher across all 10 TallyPrime CoA master views, and direct {@code Enter}/
 * {@code Ctrl+Enter}/{@code Alt+D}/{@code Alt+Q} actions (WF-MST-014, KEY-MST-010..012,
 * GAP-W2-SWG-007).
 */
public final class CoaTreeExplorerPanel extends JPanel {

    public enum CoaMasterView {
        GROUPS_AND_LEDGERS("Groups & Ledgers", "MASTER:COA_TREE"),
        VOUCHER_TYPES("Voucher Types", "MASTER:VOUCHER_TYPE"),
        CURRENCIES("Currencies", "MASTER:CURRENCY"),
        COST_CATEGORIES("Cost Categories", "MASTER:COST_CATEGORY"),
        COST_CENTRES("Cost Centres", "MASTER:COST_CENTRE"),
        STOCK_GROUPS("Stock Groups", "MASTER:STOCK_GROUP"),
        STOCK_CATEGORIES("Stock Categories", "MASTER:STOCK_CATEGORY"),
        STOCK_ITEMS("Stock Items", "MASTER:STOCK_ITEM"),
        UNITS("Units (UOM)", "MASTER:UOM"),
        GODOWNS("Godowns / Locations", "MASTER:GODOWN");

        private final String displayName;
        private final String route;

        CoaMasterView(String displayName, String route) {
            this.displayName = displayName;
            this.route = route;
        }

        public String displayName() {
            return displayName;
        }

        public String route() {
            return route;
        }

        @Override
        public String toString() {
            return displayName;
        }
    }

    public record CoaEntryNode(
        UUID id,
        String entityType,
        String name,
        String aliasOrCode,
        String badge,
        String openingDebit,
        String openingCredit,
        boolean isSystem,
        boolean isBranch,
        List<CoaEntryNode> children
    ) {
        public CoaEntryNode {
            children = children == null ? List.of() : List.copyOf(children);
        }

        public String renderLabel() {
            StringBuilder sb = new StringBuilder(name);
            if (aliasOrCode != null && !aliasOrCode.isBlank()) {
                sb.append(" [").append(aliasOrCode).append(']');
            }
            if (badge != null && !badge.isBlank()) {
                sb.append(" \u2022 ").append(badge);
            }
            if (isSystem) {
                sb.append(" (System)");
            }
            boolean hasDr = openingDebit != null && !openingDebit.isBlank() && !"0.00".equals(openingDebit)
                && !"0".equals(openingDebit);
            boolean hasCr = openingCredit != null && !openingCredit.isBlank() && !"0.00".equals(openingCredit)
                && !"0".equals(openingCredit);
            if (hasDr || hasCr) {
                sb.append("  |  Dr: \u20B9 ").append(openingDebit != null ? openingDebit : "0.00")
                    .append(" / Cr: \u20B9 ").append(openingCredit != null ? openingCredit : "0.00");
            }
            return sb.toString();
        }
    }

    private final JComboBox<CoaMasterView> masterViewSwitcher;
    private final JTextField searchField;
    private final JLabel summaryLabel;
    private final JLabel emptyStateLabel;
    private final JButton expandToggleButton;
    private final DefaultMutableTreeNode rootTreeNode;
    private final DefaultTreeModel treeModel;
    private final JTree tree;

    private CoaMasterView activeMasterView = CoaMasterView.GROUPS_AND_LEDGERS;
    private List<CoaEntryNode> rawTopLevelEntries = List.of();
    private boolean detailedExpanded;
    private boolean suppressSwitcherEvent;

    private Consumer<CoaMasterView> onMasterViewChanged;
    private Consumer<CoaEntryNode> onAlterRequested;
    private Consumer<CoaEntryNode> onDeleteRequested;
    private Consumer<CoaEntryNode> onEditLogRequested;

    public CoaTreeExplorerPanel(BrandSwingTheme theme) {
        super(new BorderLayout(6, 6));
        Objects.requireNonNull(theme, "theme must not be null");
        setBackground(BrandSwingTheme.WHITE);

        JPanel controlsBar = new JPanel(new BorderLayout(8, 4));
        controlsBar.setBackground(BrandSwingTheme.PAPER);
        controlsBar.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));

        JPanel leftControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        leftControls.setOpaque(false);
        JLabel viewLbl = new JLabel("Master View [F10]:");
        viewLbl.setFont(theme.bodyFont(12));
        this.masterViewSwitcher = new JComboBox<>(CoaMasterView.values());
        this.masterViewSwitcher.setFont(theme.bodyFont(12));
        this.masterViewSwitcher.addActionListener(e -> {
            if (suppressSwitcherEvent) {
                return;
            }
            CoaMasterView chosen = (CoaMasterView) masterViewSwitcher.getSelectedItem();
            if (chosen != null) {
                this.activeMasterView = chosen;
                if (onMasterViewChanged != null) {
                    onMasterViewChanged.accept(chosen);
                }
            }
        });

        JLabel searchLbl = new JLabel("Filter:");
        searchLbl.setFont(theme.bodyFont(12));
        this.searchField = new JTextField(20);
        this.searchField.setFont(theme.bodyFont(12));
        this.searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                rebuildTreeForCurrentFilter();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                rebuildTreeForCurrentFilter();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                rebuildTreeForCurrentFilter();
            }
        });

        leftControls.add(viewLbl);
        leftControls.add(masterViewSwitcher);
        leftControls.add(searchLbl);
        leftControls.add(searchField);

        JPanel rightControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightControls.setOpaque(false);
        this.expandToggleButton = theme.createStyledActionButton("Expand All [Alt+F1]", StateTokenRole.ACTION_SECONDARY);
        this.expandToggleButton.addActionListener(e -> toggleDetailedExpanded());
        JButton alterBtn = theme.createStyledActionButton("Alter [Ctrl+Enter]", StateTokenRole.ACTION_SECONDARY);
        alterBtn.addActionListener(e -> selectedEntry().ifPresent(node -> {
            if (onAlterRequested != null) {
                onAlterRequested.accept(node);
            }
        }));
        JButton editLogBtn = theme.createStyledActionButton("Edit Log [Alt+Q]", StateTokenRole.ACTION_SECONDARY);
        editLogBtn.addActionListener(e -> selectedEntry().ifPresent(node -> {
            if (onEditLogRequested != null) {
                onEditLogRequested.accept(node);
            }
        }));
        JButton deleteBtn = theme.createStyledActionButton("Delete [Alt+D]", StateTokenRole.ACTION_DANGER);
        deleteBtn.addActionListener(e -> selectedEntry().ifPresent(node -> {
            if (onDeleteRequested != null) {
                onDeleteRequested.accept(node);
            }
        }));
        rightControls.add(expandToggleButton);
        rightControls.add(alterBtn);
        rightControls.add(editLogBtn);
        rightControls.add(deleteBtn);

        this.summaryLabel = new JLabel("Chart of Accounts (H) — Condensed View");
        this.summaryLabel.setFont(theme.bodyFont(12));
        this.summaryLabel.setForeground(BrandSwingTheme.FOLD);

        controlsBar.add(leftControls, BorderLayout.WEST);
        controlsBar.add(rightControls, BorderLayout.EAST);
        controlsBar.add(summaryLabel, BorderLayout.SOUTH);
        add(controlsBar, BorderLayout.NORTH);

        this.rootTreeNode = new DefaultMutableTreeNode("Chart of Accounts");
        this.treeModel = new DefaultTreeModel(rootTreeNode);
        this.tree = new JTree(treeModel);
        this.tree.setRootVisible(false);
        this.tree.setShowsRootHandles(true);
        this.tree.setFont(theme.bodyFont(13));
        this.tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        this.tree.setCellRenderer(new DefaultTreeCellRenderer() {
            @Override
            public Component getTreeCellRendererComponent(
                JTree t,
                Object value,
                boolean sel,
                boolean expanded,
                boolean leaf,
                int row,
                boolean hasFocus
            ) {
                super.getTreeCellRendererComponent(t, value, sel, expanded, leaf, row, hasFocus);
                if (value instanceof DefaultMutableTreeNode dmtn && dmtn.getUserObject() instanceof CoaEntryNode entry) {
                    setText(entry.renderLabel());
                    setFont(entry.isBranch() ? theme.headingFont(13) : theme.bodyFont(13));
                }
                return this;
            }
        });
        this.tree.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER && !e.isShiftDown() && !e.isAltDown()) {
                    selectedEntry().ifPresent(node -> {
                        if (onAlterRequested != null) {
                            onAlterRequested.accept(node);
                        }
                    });
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ENTER && e.isShiftDown()) {
                    toggleSelectedNodeExpanded();
                    e.consume();
                }
            }
        });

        this.emptyStateLabel = new JLabel("No matching records");
        this.emptyStateLabel.setIcon(null);
        this.emptyStateLabel.setFont(theme.bodyFont(13));
        this.emptyStateLabel.setForeground(BrandSwingTheme.INK);
        this.emptyStateLabel.setVisible(false);

        JPanel center = new JPanel(new BorderLayout());
        center.setBackground(BrandSwingTheme.WHITE);
        center.add(emptyStateLabel, BorderLayout.NORTH);
        center.add(new JScrollPane(tree), BorderLayout.CENTER);
        add(center, BorderLayout.CENTER);
    }

    public JTree tree() {
        return tree;
    }

    public JTextField searchField() {
        return searchField;
    }

    public JComboBox<CoaMasterView> masterViewSwitcher() {
        return masterViewSwitcher;
    }

    public JLabel summaryLabel() {
        return summaryLabel;
    }

    public JLabel emptyStateLabel() {
        return emptyStateLabel;
    }

    public CoaMasterView activeMasterView() {
        return activeMasterView;
    }

    public boolean isDetailedExpanded() {
        return detailedExpanded;
    }

    public int visibleRowCount() {
        return tree.getRowCount();
    }

    public void selectMasterView(CoaMasterView view, boolean triggerCallback) {
        if (view == null) {
            return;
        }
        this.activeMasterView = view;
        suppressSwitcherEvent = true;
        try {
            masterViewSwitcher.setSelectedItem(view);
        } finally {
            suppressSwitcherEvent = false;
        }
        if (triggerCallback && onMasterViewChanged != null) {
            onMasterViewChanged.accept(view);
        }
    }

    public void cycleNextMasterView() {
        CoaMasterView[] values = CoaMasterView.values();
        int nextIdx = (activeMasterView.ordinal() + 1) % values.length;
        selectMasterView(values[nextIdx], true);
    }

    public void toggleDetailedExpanded() {
        setDetailedExpanded(!detailedExpanded);
    }

    public void setDetailedExpanded(boolean expanded) {
        this.detailedExpanded = expanded;
        this.expandToggleButton.setText(expanded ? "Collapse All [Alt+F1]" : "Expand All [Alt+F1]");
        if (expanded) {
            expandAllPaths();
        } else {
            collapseToTopLevel();
        }
        updateSummaryStatus();
    }

    public void toggleSelectedNodeExpanded() {
        TreePath path = tree.getSelectionPath();
        if (path == null) {
            return;
        }
        if (tree.isExpanded(path)) {
            tree.collapsePath(path);
        } else {
            tree.expandPath(path);
        }
    }

    public Optional<CoaEntryNode> selectedEntry() {
        TreePath path = tree.getSelectionPath();
        if (path == null) {
            return Optional.empty();
        }
        Object last = path.getLastPathComponent();
        if (last instanceof DefaultMutableTreeNode dmtn && dmtn.getUserObject() instanceof CoaEntryNode entry) {
            return Optional.of(entry);
        }
        return Optional.empty();
    }

    public void selectRowByName(String name) {
        if (name == null) {
            return;
        }
        for (int row = 0; row < tree.getRowCount(); row++) {
            TreePath path = tree.getPathForRow(row);
            if (path != null && path.getLastPathComponent() instanceof DefaultMutableTreeNode dmtn
                && dmtn.getUserObject() instanceof CoaEntryNode entry
                && entry.name().equalsIgnoreCase(name)) {
                tree.setSelectionRow(row);
                return;
            }
        }
    }

    public void populateCoaTree(CoaTreeDto coa) {
        List<CoaEntryNode> converted = new ArrayList<>();
        if (coa != null) {
            for (CoaTreeNodeDto node : coa.nodes()) {
                converted.add(convertCoaNode(node));
            }
        }
        this.rawTopLevelEntries = List.copyOf(converted);
        rebuildTreeForCurrentFilter();
        if (coa != null) {
            summaryLabel.setText(
                "Groups & Ledgers: " + coa.totalGroups() + " groups, " + coa.totalLedgers() + " ledgers | "
                    + "Opening Dr: \u20B9 " + safeAmount(coa.totalOpeningDebit())
                    + " | Opening Cr: \u20B9 " + safeAmount(coa.totalOpeningCredit())
                    + " | Diff: \u20B9 " + safeAmount(coa.openingDifference())
                    + " [" + (detailedExpanded ? "Detailed" : "Condensed") + "]"
            );
        }
    }

    public void populateVoucherTypes(List<MasterDtos.VoucherTypeDto> items) {
        Map<String, List<CoaEntryNode>> byCat = new LinkedHashMap<>();
        if (items != null) {
            for (MasterDtos.VoucherTypeDto vt : items) {
                String cat = vt.category() != null ? vt.category() : "OTHER";
                byCat.computeIfAbsent(cat, k -> new ArrayList<>()).add(new CoaEntryNode(
                    vt.id(), "VOUCHER_TYPE", vt.name(), vt.abbreviation(),
                    vt.numberingMethod() + " / " + vt.defaultEntryMode(),
                    null, null, vt.isSystemType(), false, List.of()
                ));
            }
        }
        this.rawTopLevelEntries = buildCategoryGroups(byCat, "VOUCHER_TYPE");
        rebuildTreeForCurrentFilter();
        updateSummaryStatus();
    }

    public void populateCurrencies(List<MasterDtos.CurrencyDto> items) {
        List<CoaEntryNode> list = new ArrayList<>();
        if (items != null) {
            for (MasterDtos.CurrencyDto c : items) {
                list.add(new CoaEntryNode(
                    c.id(), "CURRENCY", c.isoCode() + " (" + c.symbol() + ")", c.formalName(),
                    "Decimals: " + c.decimalPlaces(), null, null, c.isBaseCurrency(), false, List.of()
                ));
            }
        }
        this.rawTopLevelEntries = List.copyOf(list);
        rebuildTreeForCurrentFilter();
        updateSummaryStatus();
    }

    public void populateCostCategories(List<MasterDtos.CostCategoryDto> items) {
        List<CoaEntryNode> list = new ArrayList<>();
        if (items != null) {
            for (MasterDtos.CostCategoryDto c : items) {
                list.add(new CoaEntryNode(
                    c.id(), "COST_CATEGORY", c.name(), null,
                    "Rev=" + c.allocateRevenueItems() + ", NonRev=" + c.allocateNonRevenueItems(),
                    null, null, c.isPrimaryCategory(), false, List.of()
                ));
            }
        }
        this.rawTopLevelEntries = List.copyOf(list);
        rebuildTreeForCurrentFilter();
        updateSummaryStatus();
    }

    public void populateCostCentres(List<MasterDtos.CostCentreDto> items) {
        Map<String, List<CoaEntryNode>> byCat = new LinkedHashMap<>();
        if (items != null) {
            for (MasterDtos.CostCentreDto cc : items) {
                String cat = cc.categoryName() != null ? cc.categoryName() : "Primary Cost Category";
                byCat.computeIfAbsent(cat, k -> new ArrayList<>()).add(new CoaEntryNode(
                    cc.id(), "COST_CENTRE", cc.name(), cc.aliasCode(),
                    cc.parentCostCentreName() != null ? "Under " + cc.parentCostCentreName() : "Primary",
                    null, null, false, false, List.of()
                ));
            }
        }
        this.rawTopLevelEntries = buildCategoryGroups(byCat, "COST_CENTRE");
        rebuildTreeForCurrentFilter();
        updateSummaryStatus();
    }

    public void populateStockGroups(List<MasterDtos.StockGroupDto> items) {
        List<CoaEntryNode> list = new ArrayList<>();
        if (items != null) {
            for (MasterDtos.StockGroupDto sg : items) {
                String badge = (sg.hsnSacCode() != null ? "HSN " + sg.hsnSacCode() : "")
                    + (sg.gstRatePct() != null ? " " + sg.gstRatePct().toPlainString() + "%" : "");
                list.add(new CoaEntryNode(
                    sg.id(), "STOCK_GROUP", sg.name(), sg.aliasCode(), badge.trim(),
                    null, null, false, true, List.of()
                ));
            }
        }
        this.rawTopLevelEntries = List.copyOf(list);
        rebuildTreeForCurrentFilter();
        updateSummaryStatus();
    }

    public void populateStockCategories(List<MasterDtos.StockCategoryDto> items) {
        List<CoaEntryNode> list = new ArrayList<>();
        if (items != null) {
            for (MasterDtos.StockCategoryDto sc : items) {
                list.add(new CoaEntryNode(
                    sc.id(), "STOCK_CATEGORY", sc.name(), sc.aliasCode(),
                    sc.parentStockCategoryName() != null ? "Under " + sc.parentStockCategoryName() : "Primary",
                    null, null, false, false, List.of()
                ));
            }
        }
        this.rawTopLevelEntries = List.copyOf(list);
        rebuildTreeForCurrentFilter();
        updateSummaryStatus();
    }

    public void populateStockItems(List<MasterDtos.StockItemDto> items) {
        Map<String, List<CoaEntryNode>> byGrp = new LinkedHashMap<>();
        if (items != null) {
            for (MasterDtos.StockItemDto si : items) {
                String grp = si.stockGroupName() != null ? si.stockGroupName() : "Primary";
                String badge = (si.baseUomSymbol() != null ? si.baseUomSymbol() : "")
                    + " / " + (si.costingMethod() != null ? si.costingMethod() : "AVG_COST");
                byGrp.computeIfAbsent(grp, k -> new ArrayList<>()).add(new CoaEntryNode(
                    si.id(), "STOCK_ITEM", si.name(), si.partNo() != null ? si.partNo() : si.aliasCode(),
                    badge.trim(), safeAmount(si.openingValue()), "0.00", false, false, List.of()
                ));
            }
        }
        this.rawTopLevelEntries = buildCategoryGroups(byGrp, "STOCK_ITEM");
        rebuildTreeForCurrentFilter();
        updateSummaryStatus();
    }

    public void populateUoms(List<MasterDtos.UomDto> items) {
        List<CoaEntryNode> list = new ArrayList<>();
        if (items != null) {
            for (MasterDtos.UomDto u : items) {
                list.add(new CoaEntryNode(
                    u.id(), "UOM", u.symbol(), u.formalName(),
                    u.uomType() + (u.gstUqcCode() != null ? " / UQC " + u.gstUqcCode() : ""),
                    null, null, false, false, List.of()
                ));
            }
        }
        this.rawTopLevelEntries = List.copyOf(list);
        rebuildTreeForCurrentFilter();
        updateSummaryStatus();
    }

    public void populateGodowns(List<MasterDtos.GodownDto> items) {
        List<CoaEntryNode> list = new ArrayList<>();
        if (items != null) {
            for (MasterDtos.GodownDto g : items) {
                list.add(new CoaEntryNode(
                    g.id(), "GODOWN", g.name(), g.aliasCode(),
                    g.parentGodownName() != null ? "Under " + g.parentGodownName() : "Primary",
                    null, null, g.isSystemGodown(), false, List.of()
                ));
            }
        }
        this.rawTopLevelEntries = List.copyOf(list);
        rebuildTreeForCurrentFilter();
        updateSummaryStatus();
    }

    private static List<CoaEntryNode> buildCategoryGroups(Map<String, List<CoaEntryNode>> grouped, String entityType) {
        List<CoaEntryNode> roots = new ArrayList<>();
        for (Map.Entry<String, List<CoaEntryNode>> e : grouped.entrySet()) {
            roots.add(new CoaEntryNode(
                null, entityType, e.getKey(), null, e.getValue().size() + " item(s)",
                null, null, false, true, e.getValue()
            ));
        }
        return List.copyOf(roots);
    }

    private static CoaEntryNode convertCoaNode(CoaTreeNodeDto dto) {
        boolean isGroup = !"LEDGER".equalsIgnoreCase(dto.nodeType());
        String entityType = isGroup ? "ACCOUNT_GROUP" : "LEDGER";
        List<CoaEntryNode> kids = new ArrayList<>();
        for (CoaTreeNodeDto child : dto.children()) {
            kids.add(convertCoaNode(child));
        }
        return new CoaEntryNode(
            dto.id(),
            entityType,
            dto.name() != null ? dto.name() : "(Unnamed)",
            dto.aliasCode(),
            (dto.nodeType() != null ? dto.nodeType() : "GROUP")
                + (dto.nature() != null ? " \u2022 " + dto.nature() : ""),
            safeAmount(dto.openingDebit()),
            safeAmount(dto.openingCredit()),
            dto.isSystem(),
            isGroup,
            kids
        );
    }

    public void rebuildTreeForCurrentFilter() {
        String needle = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        rootTreeNode.removeAllChildren();
        for (CoaEntryNode entry : rawTopLevelEntries) {
            DefaultMutableTreeNode filtered = buildFilteredTreeNode(entry, needle);
            if (filtered != null) {
                rootTreeNode.add(filtered);
            }
        }
        treeModel.reload();
        boolean hasEntries = rootTreeNode.getChildCount() > 0;
        emptyStateLabel.setVisible(!hasEntries);
        if (!needle.isEmpty() || detailedExpanded) {
            // Non-empty search MUST auto-expand matching ancestor branches so leaf ledgers are visible even in Condensed mode!
            expandAllPaths();
        } else {
            collapseToTopLevel();
        }
        if (tree.getRowCount() > 0) {
            tree.setSelectionRow(0);
        }
    }

    private DefaultMutableTreeNode buildFilteredTreeNode(CoaEntryNode entry, String needle) {
        boolean selfMatches = needle.isEmpty()
            || entry.name().toLowerCase(Locale.ROOT).contains(needle)
            || (entry.aliasOrCode() != null && entry.aliasOrCode().toLowerCase(Locale.ROOT).contains(needle))
            || (entry.badge() != null && entry.badge().toLowerCase(Locale.ROOT).contains(needle));

        List<DefaultMutableTreeNode> matchedChildren = new ArrayList<>();
        for (CoaEntryNode child : entry.children()) {
            // If parent itself matches, still filter or include all descendants when needle matches parent
            DefaultMutableTreeNode childNode = selfMatches
                ? buildFilteredTreeNode(child, "")
                : buildFilteredTreeNode(child, needle);
            if (childNode != null) {
                matchedChildren.add(childNode);
            }
        }

        if (!selfMatches && matchedChildren.isEmpty()) {
            return null;
        }
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(entry);
        for (DefaultMutableTreeNode childNode : matchedChildren) {
            node.add(childNode);
        }
        return node;
    }

    private void expandAllPaths() {
        tree.expandPath(new TreePath(rootTreeNode));
        for (int i = 0; i < tree.getRowCount(); i++) {
            tree.expandRow(i);
        }
    }

    private void collapseToTopLevel() {
        tree.expandPath(new TreePath(rootTreeNode));
        for (int i = tree.getRowCount() - 1; i >= 0; i--) {
            TreePath path = tree.getPathForRow(i);
            if (path != null && path.getPathCount() >= 2) {
                tree.collapsePath(path);
            }
        }
    }

    private void updateSummaryStatus() {
        summaryLabel.setText(
            "Chart of Accounts (" + activeMasterView.displayName() + ") \u2014 "
                + tree.getRowCount() + " visible row(s) ["
                + (detailedExpanded ? "Detailed" : "Condensed") + "]"
        );
    }

    private static String safeAmount(BigDecimal val) {
        return val == null ? "0.00" : val.toPlainString();
    }

    public void setOnMasterViewChanged(Consumer<CoaMasterView> onMasterViewChanged) {
        this.onMasterViewChanged = onMasterViewChanged;
    }

    public void setOnAlterRequested(Consumer<CoaEntryNode> onAlterRequested) {
        this.onAlterRequested = onAlterRequested;
    }

    public void setOnDeleteRequested(Consumer<CoaEntryNode> onDeleteRequested) {
        this.onDeleteRequested = onDeleteRequested;
    }

    public void setOnEditLogRequested(Consumer<CoaEntryNode> onEditLogRequested) {
        this.onEditLogRequested = onEditLogRequested;
    }
}
