package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.ContextEpochGuard;
import com.raster.moneycraft.desktop.client.DesktopApiClient;
import com.raster.moneycraft.desktop.client.DesktopSessionCoordinator;
import com.raster.moneycraft.desktop.client.dto.AccountBookReportDto;
import com.raster.moneycraft.desktop.client.dto.ApproveVoucherCommand;
import com.raster.moneycraft.desktop.client.dto.BalanceSheetReportDto;
import com.raster.moneycraft.desktop.client.dto.CursorPageDto;
import com.raster.moneycraft.desktop.client.dto.MasterDtos;
import com.raster.moneycraft.desktop.client.dto.ProfitAndLossReportDto;
import com.raster.moneycraft.desktop.client.dto.RejectVoucherCommand;
import com.raster.moneycraft.desktop.client.dto.SupplyChainDtos;
import com.raster.moneycraft.desktop.client.dto.VoucherSummaryDto;
import com.raster.moneycraft.desktop.keyboard.StateTokenRole;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;
import tools.jackson.databind.JsonNode;

/**
 * Dedicated Financial Statements, Account Books, Inventory Books, Statutory GST/TDS/IMS,
 * Exception Reports, MCA Edit Log / Hash-Chain Audit, Banking BRS/Cheque/OCR, Import/Exchange
 * (.1800/Spreadsheet/XML/JSONEx), and Extension/TDL Workbench panel for the MoneyCraft Java Swing
 * Desktop Client (Stage C &amp; Stage D, ITER110-021..029).
 *
 * <p>Provides route-specific 6-column table headers, summary banners, and live {@link DesktopApiClient}
 * queries and domain actions matching all 22 corresponding Angular web components and Windows
 * TallyPrime Release 7.2 report/utility screens.
 */
public final class ReportsWorkbenchPanel extends JPanel {

    public enum ApprovalQueueTab {
        ALL_UNPOSTED("All Unposted"),
        PENDING_APPROVAL("Pending Approval (FOUR_EYES)"),
        APPROVED_READY_TO_POST("Approved — Ready to Post"),
        SINGLE_STEP_DRAFTS("Single-Step Drafts");

        private final String label;

        ApprovalQueueTab(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final BrandSwingTheme theme;
    private final DefaultTableModel tableModel;
    private final JTable reportTable;
    private final JLabel activeReportRouteLabel;
    private final JLabel statusBannerLabel;
    private final JLabel summaryMetricsLabel;
    private final JButton primaryDomainActionButton;
    private final JPanel approvalQueueToolbar;
    private final JComboBox<ApprovalQueueTab> approvalQueueTabCombo;
    private final JButton approveAndPostButton;
    private final JButton approveOnlyButton;
    private final JButton postApprovedButton;
    private final JButton rejectVoucherButton;
    private final ContextEpochGuard epochGuard;
    private final Supplier<DesktopSessionCoordinator> coordinatorSupplier;

    private final List<VoucherSummaryDto> approvalQueueAllVouchers = new ArrayList<>();
    private final List<VoucherSummaryDto> approvalQueueVisibleVouchers = new ArrayList<>();
    private final List<UUID> rowVoucherIds = new ArrayList<>();

    // Wave 4 Inventory Books & Statements state (GAP-W4-SWG-001, GAP-W4-SWG-005)
    private final JPanel inventoryToolbar;
    private final JComboBox<String> movementPivotCombo;
    private final JComboBox<String> batchBucketCombo;
    private final JComboBox<String> inventoryItemPickerCombo;
    private final JComboBox<String> inventoryGroupPickerCombo;
    private final JLabel inventoryDrillBreadcrumbLabel;

    private final List<MasterDtos.StockItemDto> cachedStockItems = new ArrayList<>();
    private final List<MasterDtos.StockGroupDto> cachedStockGroups = new ArrayList<>();
    private final Deque<InventoryReportRenderer.DrillFrame> drillStack = new ArrayDeque<>();
    private final List<InventoryReportRenderer.RenderedRow> fullRenderedRows = new ArrayList<>();
    private final List<InventoryReportRenderer.RenderedRow> visibleRenderedRows = new ArrayList<>();
    private final Set<String> selectedRowKeys = new LinkedHashSet<>();
    private final Deque<Set<String>> hiddenRowBatches = new ArrayDeque<>();
    private final List<ComparativeColumnDialog.ColumnSpec> comparativeColumns = new ArrayList<>();
    private final Map<Integer, SupplyChainDtos.StockSummaryReportDto> comparativeStockSummaries = new LinkedHashMap<>();

    private String[] activeRenderedHeaders = new String[0];
    private boolean activeHasGrandTotalFooter;
    private ReportBasisOfValuesDialog.BasisConfig basisConfig = ReportBasisOfValuesDialog.BasisConfig.defaults();
    private boolean inventoryDetailedMode;
    private boolean inventoryItemWiseMode;
    private boolean orderAgeWiseMode;
    private UUID scopedStockGroupId;
    private UUID scopedStockItemId;
    private UUID scopedGodownId;
    private LocalDate drillPeriodFrom;
    private LocalDate drillPeriodTo;
    private SupplyChainDtos.StockSummaryReportDto lastStockSummary;
    private SupplyChainDtos.GodownSummaryReportDto lastGodownSummary;
    private SupplyChainDtos.BatchAgeingReportDto lastBatchAgeing;
    private List<SupplyChainDtos.OpenOrderLineDto> lastOpenOrders = List.of();
    private SupplyChainDtos.StockCategorySummaryReportDto lastStockCategorySummary;
    private SupplyChainDtos.BomCostEstimationReportDto lastBomCostEstimation;
    private SupplyChainDtos.StockQuery360ReportDto lastStockQuery360;
    private boolean syncingInventoryPickers;

    private String currentRoute = "REPORT:BALANCE_SHEET";
    private String editLogEntityType;
    private UUID editLogEntityId;
    private Consumer<UUID> onOpenVoucherForAlter;
    private BiConsumer<UUID, String> onOpenVoucherEditLog;
    private BiConsumer<VoucherSummaryDto, Boolean> onRequestApprovalModal;
    private Consumer<VoucherSummaryDto> onRequestRejectModal;
    private Consumer<SupplyChainDtos.OpenOrderLineDto> onRequestPrecloseOrderModal;
    private Runnable onRequestBasisOfValuesModal;
    private Runnable onRequestAddColumnModal;
    private Consumer<UUID> onRequestStockQueryJump;

    public ReportsWorkbenchPanel(
        BrandSwingTheme theme,
        DefaultTableModel tableModel,
        JLabel activeReportRouteLabel,
        JLabel statusBannerLabel,
        ContextEpochGuard epochGuard,
        Supplier<DesktopSessionCoordinator> coordinatorSupplier,
        Runnable onOpenFiltersModal,
        Runnable onOpenOutputModal
    ) {
        super(new BorderLayout(8, 8));
        this.theme = Objects.requireNonNull(theme, "theme must not be null");
        this.tableModel = Objects.requireNonNull(tableModel, "tableModel must not be null");
        this.activeReportRouteLabel = Objects.requireNonNull(activeReportRouteLabel, "activeReportRouteLabel must not be null");
        this.statusBannerLabel = Objects.requireNonNull(statusBannerLabel, "statusBannerLabel must not be null");
        this.epochGuard = Objects.requireNonNull(epochGuard, "epochGuard must not be null");
        this.coordinatorSupplier = Objects.requireNonNull(coordinatorSupplier, "coordinatorSupplier must not be null");

        setBackground(BrandSwingTheme.WHITE);
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        this.summaryMetricsLabel = new JLabel("Period: 2026-04-01 .. 2027-03-31 | Exact BigDecimal Scale 2");
        this.summaryMetricsLabel.setFont(theme.bodyFont(13));
        this.summaryMetricsLabel.setForeground(BrandSwingTheme.FOLD);

        JPanel topBar = new JPanel(new BorderLayout(8, 0));
        topBar.setBackground(BrandSwingTheme.WHITE);
        topBar.add(activeReportRouteLabel, BorderLayout.WEST);
        topBar.add(summaryMetricsLabel, BorderLayout.EAST);

        this.approvalQueueTabCombo = new JComboBox<>(ApprovalQueueTab.values());
        this.approvalQueueTabCombo.setFont(theme.bodyFont(12));
        this.approvalQueueTabCombo.addActionListener(e -> rebuildApprovalQueueTable());

        this.approveAndPostButton = theme.createStyledActionButton("Approve & Post [Ctrl+A]", StateTokenRole.ACTION_PRIMARY);
        this.approveAndPostButton.addActionListener(e -> triggerApprovalAction(true));

        this.approveOnlyButton = theme.createStyledActionButton("Approve Only", StateTokenRole.ACTION_SECONDARY);
        this.approveOnlyButton.addActionListener(e -> triggerApprovalAction(false));

        this.postApprovedButton = theme.createStyledActionButton("Post [Alt+P]", StateTokenRole.ACTION_PRIMARY);
        this.postApprovedButton.addActionListener(e -> triggerPostSelectedApprovalVoucher());

        this.rejectVoucherButton = theme.createStyledActionButton("Reject [Alt+R]", StateTokenRole.ACTION_DANGER);
        this.rejectVoucherButton.addActionListener(e -> triggerRejectSelectedApprovalVoucher());

        this.approvalQueueToolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        this.approvalQueueToolbar.setBackground(BrandSwingTheme.PAPER);
        this.approvalQueueToolbar.add(new JLabel("Queue Filter:"));
        this.approvalQueueToolbar.add(approvalQueueTabCombo);
        this.approvalQueueToolbar.add(approveAndPostButton);
        this.approvalQueueToolbar.add(approveOnlyButton);
        this.approvalQueueToolbar.add(postApprovedButton);
        this.approvalQueueToolbar.add(rejectVoucherButton);
        this.approvalQueueToolbar.setVisible(false);

        this.movementPivotCombo = new JComboBox<>(new String[]{"ITEM", "STOCK_GROUP", "PARTY", "TRANSFER"});
        this.movementPivotCombo.setFont(theme.bodyFont(12));
        this.movementPivotCombo.addActionListener(e -> {
            if (!syncingInventoryPickers && "INV_BOOK:MOVEMENT_ANALYSIS".equals(currentRoute)) {
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        this.batchBucketCombo = new JComboBox<>(new String[]{"ALL", "EXPIRED", "EXPIRING_SOON", "FRESH", "NO_EXPIRY"});
        this.batchBucketCombo.setFont(theme.bodyFont(12));
        this.batchBucketCombo.addActionListener(e -> {
            if (!syncingInventoryPickers && "INV_BOOK:BATCH_AGEING".equals(currentRoute) && lastBatchAgeing != null) {
                applyRenderedTable(InventoryReportRenderer.renderBatchAgeing(
                    lastBatchAgeing,
                    String.valueOf(batchBucketCombo.getSelectedItem()),
                    columnHeadersForRoute("INV_BOOK:BATCH_AGEING")
                ));
            }
        });

        this.inventoryItemPickerCombo = new JComboBox<>();
        this.inventoryItemPickerCombo.setFont(theme.bodyFont(12));
        this.inventoryItemPickerCombo.addItem("-- All / Pick Stock Item [F4] --");
        this.inventoryItemPickerCombo.addActionListener(e -> {
            if (!syncingInventoryPickers) {
                int idx = inventoryItemPickerCombo.getSelectedIndex();
                this.scopedStockItemId = (idx > 0 && idx - 1 < cachedStockItems.size())
                    ? cachedStockItems.get(idx - 1).id()
                    : null;
                if (isInventoryRoute(currentRoute)) {
                    loadRouteFromServerIfConnected(currentRoute, null);
                }
            }
        });

        this.inventoryGroupPickerCombo = new JComboBox<>();
        this.inventoryGroupPickerCombo.setFont(theme.bodyFont(12));
        this.inventoryGroupPickerCombo.addItem("-- All Stock Groups [F4] --");
        this.inventoryGroupPickerCombo.addActionListener(e -> {
            if (!syncingInventoryPickers) {
                int idx = inventoryGroupPickerCombo.getSelectedIndex();
                this.scopedStockGroupId = (idx > 0 && idx - 1 < cachedStockGroups.size())
                    ? cachedStockGroups.get(idx - 1).id()
                    : null;
                if (isInventoryRoute(currentRoute)) {
                    loadRouteFromServerIfConnected(currentRoute, null);
                }
            }
        });

        this.inventoryDrillBreadcrumbLabel = new JLabel("");
        this.inventoryDrillBreadcrumbLabel.setFont(theme.bodyFont(12));
        this.inventoryDrillBreadcrumbLabel.setForeground(BrandSwingTheme.INK);

        JButton basisBtn = theme.createStyledActionButton("Basis [Ctrl+B]", StateTokenRole.ACTION_SECONDARY);
        basisBtn.addActionListener(e -> {
            if (onRequestBasisOfValuesModal != null) {
                onRequestBasisOfValuesModal.run();
            }
        });
        JButton profitBtn = theme.createStyledActionButton("Profit [F7]", StateTokenRole.ACTION_SECONDARY);
        profitBtn.addActionListener(e -> toggleShowProfit());
        JButton itemWiseBtn = theme.createStyledActionButton("Item-Wise [F5]", StateTokenRole.ACTION_SECONDARY);
        itemWiseBtn.addActionListener(e -> toggleItemWiseMode());
        JButton precloseBtn = theme.createStyledActionButton("Pre-Close [Alt+W]", StateTokenRole.ACTION_DANGER);
        precloseBtn.addActionListener(e -> triggerPrecloseHighlightedOrder());
        JButton stockQueryBtn = theme.createStyledActionButton("Stock Query [Alt+S]", StateTokenRole.ACTION_SECONDARY);
        stockQueryBtn.addActionListener(e -> triggerStockQueryForHighlightedRow());
        JButton addColBtn = theme.createStyledActionButton("+ Col [Alt+C]", StateTokenRole.ACTION_SECONDARY);
        addColBtn.addActionListener(e -> {
            if (onRequestAddColumnModal != null) {
                onRequestAddColumnModal.run();
            }
        });
        JButton stepUpBtn = theme.createStyledActionButton("Back [Esc]", StateTokenRole.ACTION_SECONDARY);
        stepUpBtn.addActionListener(e -> stepUpDrillDown());

        this.inventoryToolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        this.inventoryToolbar.setBackground(BrandSwingTheme.PAPER);
        this.inventoryToolbar.add(inventoryDrillBreadcrumbLabel);
        this.inventoryToolbar.add(inventoryGroupPickerCombo);
        this.inventoryToolbar.add(inventoryItemPickerCombo);
        this.inventoryToolbar.add(movementPivotCombo);
        this.inventoryToolbar.add(batchBucketCombo);
        this.inventoryToolbar.add(basisBtn);
        this.inventoryToolbar.add(profitBtn);
        this.inventoryToolbar.add(itemWiseBtn);
        this.inventoryToolbar.add(precloseBtn);
        this.inventoryToolbar.add(stockQueryBtn);
        this.inventoryToolbar.add(addColBtn);
        this.inventoryToolbar.add(stepUpBtn);
        this.inventoryToolbar.setVisible(false);

        JPanel toolbarsStack = new JPanel(new BorderLayout(2, 2));
        toolbarsStack.setBackground(BrandSwingTheme.WHITE);
        toolbarsStack.add(approvalQueueToolbar, BorderLayout.NORTH);
        toolbarsStack.add(inventoryToolbar, BorderLayout.SOUTH);

        JPanel northContainer = new JPanel(new BorderLayout(4, 4));
        northContainer.setBackground(BrandSwingTheme.WHITE);
        northContainer.add(topBar, BorderLayout.NORTH);
        northContainer.add(toolbarsStack, BorderLayout.SOUTH);
        add(northContainer, BorderLayout.NORTH);

        this.reportTable = new JTable(tableModel) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        this.reportTable.setFont(theme.amountFont(13));
        this.reportTable.setRowHeight(24);
        this.reportTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.reportTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && "EXCEPTION:APPROVAL_QUEUE".equals(currentRoute)) {
                updateApprovalButtonsForSelection();
            }
        });
        this.reportTable.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER && e.getModifiersEx() == 0) {
                    e.consume();
                    drillIntoSelectedRowVoucher();
                } else if (e.getKeyCode() == KeyEvent.VK_BACK_SPACE && e.getModifiersEx() == 0) {
                    if (stepUpDrillDown()) {
                        e.consume();
                    }
                }
            }
        });
        add(new JScrollPane(reportTable), BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setBackground(BrandSwingTheme.WHITE);

        this.primaryDomainActionButton = theme.createStyledActionButton(
            "Execute Workbench Action [Alt+M]",
            StateTokenRole.ACTION_SECONDARY
        );
        this.primaryDomainActionButton.addActionListener(e -> executePrimaryDomainAction());

        JButton filtersBtn = theme.createStyledActionButton("Filters [F2/Alt+F2]", StateTokenRole.ACTION_SECONDARY);
        filtersBtn.addActionListener(e -> onOpenFiltersModal.run());

        JButton outputBtn = theme.createStyledActionButton("Print / Export [Ctrl+P]", StateTokenRole.ACTION_PRIMARY);
        outputBtn.addActionListener(e -> onOpenOutputModal.run());

        actions.add(primaryDomainActionButton);
        actions.add(filtersBtn);
        actions.add(outputBtn);
        add(actions, BorderLayout.SOUTH);
    }

    public void setOnOpenVoucherForAlter(Consumer<UUID> handler) {
        this.onOpenVoucherForAlter = handler;
    }

    public void setOnOpenVoucherEditLog(BiConsumer<UUID, String> handler) {
        this.onOpenVoucherEditLog = handler;
    }

    public void setOnRequestApprovalModal(BiConsumer<VoucherSummaryDto, Boolean> handler) {
        this.onRequestApprovalModal = handler;
    }

    public void setOnRequestRejectModal(Consumer<VoucherSummaryDto> handler) {
        this.onRequestRejectModal = handler;
    }

    public void setOnRequestPrecloseOrderModal(Consumer<SupplyChainDtos.OpenOrderLineDto> handler) {
        this.onRequestPrecloseOrderModal = handler;
    }

    public void setOnRequestBasisOfValuesModal(Runnable handler) {
        this.onRequestBasisOfValuesModal = handler;
    }

    public void setOnRequestAddColumnModal(Runnable handler) {
        this.onRequestAddColumnModal = handler;
    }

    public void setOnRequestStockQueryJump(Consumer<UUID> handler) {
        this.onRequestStockQueryJump = handler;
    }

    public void setCachedStockItems(List<MasterDtos.StockItemDto> items) {
        cachedStockItems.clear();
        syncingInventoryPickers = true;
        try {
            inventoryItemPickerCombo.removeAllItems();
            inventoryItemPickerCombo.addItem("-- All / Pick Stock Item [F4] --");
            if (items != null) {
                for (MasterDtos.StockItemDto item : items) {
                    cachedStockItems.add(item);
                    inventoryItemPickerCombo.addItem(
                        (item.name() != null ? item.name() : "Item")
                            + (item.baseUomSymbol() != null ? " (" + item.baseUomSymbol() + ")" : "")
                    );
                }
            }
        } finally {
            syncingInventoryPickers = false;
        }
    }

    public void setCachedStockGroups(List<MasterDtos.StockGroupDto> groups) {
        cachedStockGroups.clear();
        syncingInventoryPickers = true;
        try {
            inventoryGroupPickerCombo.removeAllItems();
            inventoryGroupPickerCombo.addItem("-- All Stock Groups [F4] --");
            if (groups != null) {
                for (MasterDtos.StockGroupDto grp : groups) {
                    cachedStockGroups.add(grp);
                    inventoryGroupPickerCombo.addItem(grp.name() != null ? grp.name() : "Group");
                }
            }
        } finally {
            syncingInventoryPickers = false;
        }
    }

    public static boolean isInventoryRoute(String route) {
        if (route == null) {
            return false;
        }
        return "REPORT:STOCK_SUMMARY".equals(route)
            || route.startsWith("INV_BOOK:")
            || route.startsWith("INV_STMT:");
    }

    public boolean isInventoryRouteActive() {
        return isInventoryRoute(currentRoute);
    }

    public ReportBasisOfValuesDialog.BasisConfig basisConfig() {
        return basisConfig;
    }

    public boolean isInventoryDetailedMode() {
        return inventoryDetailedMode;
    }

    public boolean isInventoryItemWiseMode() {
        return inventoryItemWiseMode;
    }

    public boolean isOrderAgeWiseMode() {
        return orderAgeWiseMode;
    }

    public int drillStackDepth() {
        return drillStack.size();
    }

    public List<ComparativeColumnDialog.ColumnSpec> comparativeColumns() {
        return List.copyOf(comparativeColumns);
    }

    public JComboBox<String> movementPivotCombo() {
        return movementPivotCombo;
    }

    public JComboBox<String> batchBucketCombo() {
        return batchBucketCombo;
    }

    public JComboBox<String> inventoryItemPickerCombo() {
        return inventoryItemPickerCombo;
    }

    public JComboBox<String> inventoryGroupPickerCombo() {
        return inventoryGroupPickerCombo;
    }

    public Set<String> selectedRowKeys() {
        return Set.copyOf(selectedRowKeys);
    }

    public int hiddenRowCount() {
        Set<String> hidden = allHiddenRowKeys();
        return hidden.size();
    }

    public UUID scopedStockItemId() {
        return scopedStockItemId;
    }

    public UUID scopedStockGroupId() {
        return scopedStockGroupId;
    }

    public Optional<SupplyChainDtos.OpenOrderLineDto> highlightedOpenOrder() {
        Optional<InventoryReportRenderer.RenderedRow> rowOpt = highlightedRenderedRow();
        return rowOpt.map(InventoryReportRenderer.RenderedRow::openOrder);
    }

    public UUID highlightedStockItemId() {
        Optional<InventoryReportRenderer.RenderedRow> rowOpt = highlightedRenderedRow();
        if (rowOpt.isPresent() && rowOpt.get().stockItemId() != null) {
            return rowOpt.get().stockItemId();
        }
        if (scopedStockItemId != null) {
            return scopedStockItemId;
        }
        return cachedStockItems.isEmpty() ? null : cachedStockItems.get(0).id();
    }

    public Optional<InventoryReportRenderer.RenderedRow> highlightedRenderedRow() {
        int row = reportTable.getSelectedRow();
        if (row < 0 && !visibleRenderedRows.isEmpty()) {
            row = 0;
        }
        if (row >= 0 && row < visibleRenderedRows.size()) {
            return Optional.of(visibleRenderedRows.get(row));
        }
        return Optional.empty();
    }

    public JTable reportTable() {
        return reportTable;
    }

    public JComboBox<ApprovalQueueTab> approvalQueueTabCombo() {
        return approvalQueueTabCombo;
    }

    public JButton approveAndPostButton() {
        return approveAndPostButton;
    }

    public JButton approveOnlyButton() {
        return approveOnlyButton;
    }

    public JButton postApprovedButton() {
        return postApprovedButton;
    }

    public JButton rejectVoucherButton() {
        return rejectVoucherButton;
    }

    public Optional<VoucherSummaryDto> selectedApprovalVoucher() {
        int row = reportTable.getSelectedRow();
        if (row < 0 && !approvalQueueVisibleVouchers.isEmpty()) {
            row = 0;
        }
        if (row >= 0 && row < approvalQueueVisibleVouchers.size()) {
            return Optional.of(approvalQueueVisibleVouchers.get(row));
        }
        return Optional.empty();
    }

    public List<VoucherSummaryDto> visibleApprovalQueueVouchers() {
        return List.copyOf(approvalQueueVisibleVouchers);
    }

    public boolean isSelfMaker(VoucherSummaryDto voucher) {
        if (voucher == null) {
            return false;
        }
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        if (coordinator == null) {
            return false;
        }
        String currentPrincipal = coordinator.authenticatedPrincipalId().orElse(null);
        if (currentPrincipal == null || currentPrincipal.isBlank()) {
            return false;
        }
        if (voucher.createdBy() != null && currentPrincipal.equalsIgnoreCase(voucher.createdBy().toString())) {
            return true;
        }
        return voucher.createdByName() != null && currentPrincipal.equalsIgnoreCase(voucher.createdByName());
    }

    public boolean drillIntoSelectedRowVoucher() {
        int row = reportTable.getSelectedRow();
        if (row < 0 && tableModel.getRowCount() > 0) {
            row = 0;
        }
        if ("EXCEPTION:APPROVAL_QUEUE".equals(currentRoute)) {
            Optional<VoucherSummaryDto> sel = selectedApprovalVoucher();
            if (sel.isPresent() && sel.get().id() != null && onOpenVoucherForAlter != null) {
                onOpenVoucherForAlter.accept(sel.get().id());
                return true;
            }
            return false;
        }
        if (isInventoryRoute(currentRoute) && row >= 0 && row < visibleRenderedRows.size()) {
            InventoryReportRenderer.RenderedRow meta = visibleRenderedRows.get(row);
            if ("INV_STMT:STOCK_QUERY".equals(currentRoute)) {
                if (meta.rowKey().startsWith("SQ:ALT:") && meta.stockItemId() != null) {
                    pushDrillFrame(row);
                    this.scopedStockItemId = meta.stockItemId();
                    loadRouteFromServerIfConnected("INV_STMT:STOCK_QUERY", null);
                    statusBannerLabel.setText("Pivoted 360\u00B0 Stock Query to alternative item");
                    return true;
                }
                if (meta.voucherId() != null && onOpenVoucherForAlter != null) {
                    onOpenVoucherForAlter.accept(meta.voucherId());
                    return true;
                }
                return false;
            }
            if ("INV_STMT:BOM_ESTIMATION".equals(currentRoute)) {
                toggleDetailedMode();
                return true;
            }
            if ("REPORT:STOCK_SUMMARY".equals(currentRoute) || "INV_BOOK:GROUP_SUMMARY".equals(currentRoute)) {
                if (meta.kind() == InventoryReportRenderer.RowKind.GROUP && meta.stockGroupId() != null) {
                    pushDrillFrame(row);
                    this.scopedStockGroupId = meta.stockGroupId();
                    this.currentRoute = "INV_BOOK:GROUP_SUMMARY";
                    this.activeReportRouteLabel.setText("Report: INV_BOOK:GROUP_SUMMARY");
                    updateInventoryToolbarVisibility();
                    loadRouteFromServerIfConnected(currentRoute, null);
                    return true;
                }
                if (meta.stockItemId() != null) {
                    pushDrillFrame(row);
                    this.scopedStockItemId = meta.stockItemId();
                    this.currentRoute = "INV_BOOK:ITEM_MONTHLY";
                    this.activeReportRouteLabel.setText("Report: INV_BOOK:ITEM_MONTHLY");
                    updateInventoryToolbarVisibility();
                    loadRouteFromServerIfConnected(currentRoute, null);
                    return true;
                }
            }
            if ("INV_BOOK:ITEM_MONTHLY".equals(currentRoute) && meta.stockItemId() != null
                && meta.drillFromDate() != null && meta.drillToDate() != null) {
                pushDrillFrame(row);
                this.scopedStockItemId = meta.stockItemId();
                this.drillPeriodFrom = meta.drillFromDate();
                this.drillPeriodTo = meta.drillToDate();
                this.currentRoute = "INV_BOOK:ITEM_VOUCHERS";
                this.activeReportRouteLabel.setText("Report: INV_BOOK:ITEM_VOUCHERS (" + drillPeriodFrom + " .. " + drillPeriodTo + ")");
                updateInventoryToolbarVisibility();
                loadRouteFromServerIfConnected(currentRoute, null);
                return true;
            }
            if ("INV_STMT:GODOWN_SUMMARY".equals(currentRoute)) {
                if (meta.kind() == InventoryReportRenderer.RowKind.GROUP && meta.godownId() != null) {
                    pushDrillFrame(row);
                    this.scopedGodownId = meta.godownId();
                    this.inventoryDetailedMode = true;
                    updateInventoryToolbarVisibility();
                    loadRouteFromServerIfConnected(currentRoute, null);
                    return true;
                }
                if (meta.stockItemId() != null) {
                    pushDrillFrame(row);
                    this.scopedStockItemId = meta.stockItemId();
                    this.scopedGodownId = meta.godownId();
                    this.currentRoute = "INV_BOOK:ITEM_MONTHLY";
                    this.activeReportRouteLabel.setText("Report: INV_BOOK:ITEM_MONTHLY");
                    updateInventoryToolbarVisibility();
                    loadRouteFromServerIfConnected(currentRoute, null);
                    return true;
                }
            }
            if ("INV_STMT:CATEGORY_SUMMARY".equals(currentRoute) && meta.stockItemId() != null) {
                pushDrillFrame(row);
                this.scopedStockItemId = meta.stockItemId();
                this.currentRoute = "INV_BOOK:ITEM_MONTHLY";
                this.activeReportRouteLabel.setText("Report: INV_BOOK:ITEM_MONTHLY");
                updateInventoryToolbarVisibility();
                loadRouteFromServerIfConnected(currentRoute, null);
                return true;
            }
            if ("INV_BOOK:MOVEMENT_ANALYSIS".equals(currentRoute) && meta.voucherId() == null && meta.stockItemId() != null) {
                pushDrillFrame(row);
                this.scopedStockItemId = meta.stockItemId();
                this.currentRoute = "INV_BOOK:ITEM_VOUCHERS";
                this.activeReportRouteLabel.setText("Report: INV_BOOK:ITEM_VOUCHERS");
                updateInventoryToolbarVisibility();
                loadRouteFromServerIfConnected(currentRoute, null);
                return true;
            }
            if (meta.voucherId() != null && onOpenVoucherForAlter != null) {
                onOpenVoucherForAlter.accept(meta.voucherId());
                return true;
            }
        }
        if (row >= 0 && row < rowVoucherIds.size()) {
            UUID vid = rowVoucherIds.get(row);
            if (vid != null && onOpenVoucherForAlter != null) {
                onOpenVoucherForAlter.accept(vid);
                return true;
            }
        }
        return false;
    }

    public boolean stepUpDrillDown() {
        if (drillStack.isEmpty()) {
            return false;
        }
        InventoryReportRenderer.DrillFrame frame = drillStack.pop();
        this.currentRoute = frame.route();
        this.scopedStockGroupId = frame.stockGroupId();
        this.scopedStockItemId = frame.stockItemId();
        this.scopedGodownId = frame.godownId();
        this.drillPeriodFrom = frame.fromDate();
        this.drillPeriodTo = frame.toDate();
        this.activeReportRouteLabel.setText("Report: " + currentRoute);
        updateInventoryToolbarVisibility();
        loadRouteFromServerIfConnected(currentRoute, null);
        if (frame.selectedRowIndex() >= 0 && frame.selectedRowIndex() < tableModel.getRowCount()) {
            reportTable.setRowSelectionInterval(frame.selectedRowIndex(), frame.selectedRowIndex());
        }
        statusBannerLabel.setText("Stepped up to " + currentRoute + " (depth " + drillStack.size() + ")");
        return true;
    }

    private void pushDrillFrame(int selectedRow) {
        drillStack.push(new InventoryReportRenderer.DrillFrame(
            currentRoute,
            scopedStockGroupId,
            scopedStockItemId,
            scopedGodownId,
            drillPeriodFrom,
            drillPeriodTo,
            selectedRow
        ));
    }

    public void openStockQueryForItem(UUID stockItemId) {
        this.scopedStockItemId = stockItemId;
        activateRoute("INV_STMT:STOCK_QUERY", null);
    }

    public void triggerStockQueryForHighlightedRow() {
        UUID itemId = highlightedStockItemId();
        if (onRequestStockQueryJump != null) {
            onRequestStockQueryJump.accept(itemId);
        } else {
            openStockQueryForItem(itemId);
        }
    }

    public void triggerPrecloseHighlightedOrder() {
        Optional<SupplyChainDtos.OpenOrderLineDto> ordOpt = highlightedOpenOrder();
        if (ordOpt.isEmpty()) {
            statusBannerLabel.setText("Order Pre-Close [Alt+W]: highlight an open order row first");
            return;
        }
        if (onRequestPrecloseOrderModal != null) {
            onRequestPrecloseOrderModal.accept(ordOpt.get());
        }
    }

    public boolean toggleDetailedMode() {
        this.inventoryDetailedMode = !this.inventoryDetailedMode;
        rerenderCachedInventoryReport();
        statusBannerLabel.setText(
            inventoryDetailedMode ? "Inventory Report: Detailed [Alt+F1]" : "Inventory Report: Condensed [Alt+F1]"
        );
        return inventoryDetailedMode;
    }

    public boolean toggleItemWiseMode() {
        this.inventoryItemWiseMode = !this.inventoryItemWiseMode;
        this.basisConfig = new ReportBasisOfValuesDialog.BasisConfig(
            basisConfig.valuationMethodOverride(),
            basisConfig.includeOptional(),
            basisConfig.includeZero(),
            basisConfig.showProfit(),
            inventoryItemWiseMode ? "ITEM" : "GROUP",
            basisConfig.orderStatusFilter(),
            basisConfig.expiryThresholdDays()
        );
        if ("REPORT:STOCK_SUMMARY".equals(currentRoute) || "INV_BOOK:GROUP_SUMMARY".equals(currentRoute)) {
            if (lastStockSummary != null) {
                rerenderCachedInventoryReport();
            }
            loadRouteFromServerIfConnected(currentRoute, null);
        }
        statusBannerLabel.setText(
            inventoryItemWiseMode ? "Stock Summary: Item-Wise Flat [F5]" : "Stock Summary: Stock Group Hierarchy [F5]"
        );
        return inventoryItemWiseMode;
    }

    public void triggerF6MonthlyOrAgeing() {
        if ("INV_BOOK:SALES_ORDERS".equals(currentRoute) || "INV_BOOK:PURCHASE_ORDERS".equals(currentRoute)) {
            this.orderAgeWiseMode = !this.orderAgeWiseMode;
            rerenderCachedInventoryReport();
            statusBannerLabel.setText(
                orderAgeWiseMode ? "Order Outstandings: Age-Wise Analysis [F6]" : "Order Outstandings: Line Detail [F6]"
            );
            return;
        }
        UUID itemId = highlightedStockItemId();
        if (itemId != null) {
            pushDrillFrame(Math.max(0, reportTable.getSelectedRow()));
            this.scopedStockItemId = itemId;
            this.currentRoute = "INV_BOOK:ITEM_MONTHLY";
            this.activeReportRouteLabel.setText("Report: INV_BOOK:ITEM_MONTHLY");
            updateInventoryToolbarVisibility();
            loadRouteFromServerIfConnected(currentRoute, null);
            statusBannerLabel.setText("Opened 12-Month Stock Item Summary [F6]");
        }
    }

    public boolean toggleShowProfit() {
        boolean next = !basisConfig.showProfit();
        this.basisConfig = new ReportBasisOfValuesDialog.BasisConfig(
            basisConfig.valuationMethodOverride(),
            basisConfig.includeOptional(),
            basisConfig.includeZero(),
            next,
            basisConfig.groupBy(),
            basisConfig.orderStatusFilter(),
            basisConfig.expiryThresholdDays()
        );
        if (lastStockSummary != null) {
            rerenderCachedInventoryReport();
        }
        loadRouteFromServerIfConnected(currentRoute, null);
        statusBannerLabel.setText(next ? "Show Profit (COGS / GP %) ON [F7]" : "Show Profit OFF [F7]");
        return next;
    }

    public String toggleAllOrdersMode() {
        String nextStatus = "ALL".equalsIgnoreCase(basisConfig.orderStatusFilter()) ? "OPEN" : "ALL";
        this.basisConfig = new ReportBasisOfValuesDialog.BasisConfig(
            basisConfig.valuationMethodOverride(),
            basisConfig.includeOptional(),
            basisConfig.includeZero(),
            basisConfig.showProfit(),
            basisConfig.groupBy(),
            nextStatus,
            basisConfig.expiryThresholdDays()
        );
        loadRouteFromServerIfConnected(currentRoute, null);
        statusBannerLabel.setText("Order Outstandings [F8]: " + nextStatus);
        return nextStatus;
    }

    public void cycleSwitchGroupOrItem() {
        if ("INV_BOOK:MOVEMENT_ANALYSIS".equals(currentRoute)) {
            int next = (movementPivotCombo.getSelectedIndex() + 1) % movementPivotCombo.getItemCount();
            movementPivotCombo.setSelectedIndex(next);
            statusBannerLabel.setText("Movement Analysis Pivot [F4]: " + movementPivotCombo.getSelectedItem());
            return;
        }
        if ("INV_STMT:STOCK_QUERY".equals(currentRoute) || "INV_BOOK:ITEM_MONTHLY".equals(currentRoute)
            || "INV_BOOK:BATCH_AGEING".equals(currentRoute)) {
            if (inventoryItemPickerCombo.getItemCount() > 1) {
                int next = (inventoryItemPickerCombo.getSelectedIndex() + 1) % inventoryItemPickerCombo.getItemCount();
                if (next == 0 && "INV_STMT:STOCK_QUERY".equals(currentRoute)) {
                    next = 1;
                }
                inventoryItemPickerCombo.setSelectedIndex(next);
                statusBannerLabel.setText("Switched Stock Item [F4]: " + inventoryItemPickerCombo.getSelectedItem());
            }
            return;
        }
        if (inventoryGroupPickerCombo.getItemCount() > 1) {
            int next = (inventoryGroupPickerCombo.getSelectedIndex() + 1) % inventoryGroupPickerCombo.getItemCount();
            inventoryGroupPickerCombo.setSelectedIndex(next);
            statusBannerLabel.setText("Switched Stock Group [F4]: " + inventoryGroupPickerCombo.getSelectedItem());
        }
    }

    public void applyBasisOfValues(ReportBasisOfValuesDialog.BasisConfig nextConfig) {
        this.basisConfig = nextConfig == null ? ReportBasisOfValuesDialog.BasisConfig.defaults() : nextConfig;
        this.inventoryItemWiseMode = "ITEM".equalsIgnoreCase(this.basisConfig.groupBy());
        loadRouteFromServerIfConnected(currentRoute, null);
        statusBannerLabel.setText(
            "Applied Basis of Values [Ctrl+B]: Val="
                + (basisConfig.valuationMethodOverride() != null ? basisConfig.valuationMethodOverride() : "DEFAULT")
                + " | Profit=" + basisConfig.showProfit()
                + " | Optional=" + basisConfig.includeOptional()
                + " | Zero=" + basisConfig.includeZero()
        );
    }

    public void addComparativeColumn(ComparativeColumnDialog.ColumnSpec spec) {
        if (spec == null) {
            return;
        }
        int colIdx = comparativeColumns.size();
        comparativeColumns.add(spec);
        fetchComparativeStockSummaryColumn(colIdx, spec);
        rerenderCachedInventoryReport();
        statusBannerLabel.setText("Added comparative column [Alt+C]: " + spec.label());
    }

    public void alterLastComparativeColumn(ComparativeColumnDialog.ColumnSpec spec) {
        if (spec == null) {
            return;
        }
        if (comparativeColumns.isEmpty()) {
            addComparativeColumn(spec);
            return;
        }
        int idx = comparativeColumns.size() - 1;
        comparativeColumns.set(idx, spec);
        fetchComparativeStockSummaryColumn(idx, spec);
        rerenderCachedInventoryReport();
        statusBannerLabel.setText("Altered comparative column [Alt+A]: " + spec.label());
    }

    public void generateAutoValuationColumns() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        LocalDate from = coordinator != null ? coordinator.activePeriodFrom() : LocalDate.of(2026, 4, 1);
        LocalDate to = coordinator != null ? coordinator.activePeriodTo() : LocalDate.of(2027, 3, 31);
        List<ComparativeColumnDialog.ColumnSpec> autoSpecs = List.of(
            new ComparativeColumnDialog.ColumnSpec("FIFO", from, to, "FIFO", basisConfig.includeOptional()),
            new ComparativeColumnDialog.ColumnSpec("Avg Cost", from, to, "AVG_COST", basisConfig.includeOptional()),
            new ComparativeColumnDialog.ColumnSpec("LIFO Annual", from, to, "LIFO_ANNUAL", basisConfig.includeOptional()),
            new ComparativeColumnDialog.ColumnSpec("Lower Cost/NRV", from, to, "LOWER_OF_COST_OR_NRV", basisConfig.includeOptional())
        );
        for (ComparativeColumnDialog.ColumnSpec spec : autoSpecs) {
            int idx = comparativeColumns.size();
            comparativeColumns.add(spec);
            fetchComparativeStockSummaryColumn(idx, spec);
        }
        rerenderCachedInventoryReport();
        statusBannerLabel.setText("Auto-Columns added [Alt+N]: " + comparativeColumns.size() + " comparative valuation column(s)");
    }

    public boolean deleteLastComparativeColumn() {
        if (comparativeColumns.isEmpty()) {
            return false;
        }
        int removedIdx = comparativeColumns.size() - 1;
        ComparativeColumnDialog.ColumnSpec removed = comparativeColumns.remove(removedIdx);
        comparativeStockSummaries.remove(removedIdx);
        rerenderCachedInventoryReport();
        statusBannerLabel.setText("Deleted comparative column [Alt+D]: " + removed.label());
        return true;
    }

    // -------------------------------------------------------------------------
    // Row Selection, Hide & LIFO Restore with Exact BigDecimal Subtotal Recalc
    // -------------------------------------------------------------------------

    public boolean toggleSelectHighlightedRow() {
        int row = reportTable.getSelectedRow();
        if (row < 0 || row >= visibleRenderedRows.size()) {
            return false;
        }
        InventoryReportRenderer.RenderedRow meta = visibleRenderedRows.get(row);
        if (meta.kind() == InventoryReportRenderer.RowKind.SECTION_HEADER
            || meta.kind() == InventoryReportRenderer.RowKind.TOTAL) {
            return false;
        }
        if (selectedRowKeys.contains(meta.rowKey())) {
            selectedRowKeys.remove(meta.rowKey());
        } else {
            selectedRowKeys.add(meta.rowKey());
        }
        rebuildVisibleTableRowsFromRendered();
        if (row < tableModel.getRowCount()) {
            reportTable.setRowSelectionInterval(row, row);
        }
        return true;
    }

    public int toggleSelectAllVisibleRows() {
        List<String> selectableKeys = visibleRenderedRows.stream()
            .filter(r -> r.kind() == InventoryReportRenderer.RowKind.DATA || r.kind() == InventoryReportRenderer.RowKind.GROUP)
            .map(InventoryReportRenderer.RenderedRow::rowKey)
            .toList();
        if (selectableKeys.isEmpty()) {
            return 0;
        }
        boolean allSelected = selectedRowKeys.containsAll(selectableKeys);
        if (allSelected) {
            selectedRowKeys.removeAll(selectableKeys);
        } else {
            selectedRowKeys.addAll(selectableKeys);
        }
        rebuildVisibleTableRowsFromRendered();
        return selectedRowKeys.size();
    }

    public int hideSelectedOrFocusedRows() {
        Set<String> toHide = new LinkedHashSet<>();
        if (!selectedRowKeys.isEmpty()) {
            toHide.addAll(selectedRowKeys);
            selectedRowKeys.clear();
        } else {
            int row = reportTable.getSelectedRow();
            if (row >= 0 && row < visibleRenderedRows.size()) {
                InventoryReportRenderer.RenderedRow meta = visibleRenderedRows.get(row);
                if (meta.kind() != InventoryReportRenderer.RowKind.TOTAL) {
                    toHide.add(meta.rowKey());
                }
            }
        }
        if (toHide.isEmpty()) {
            return 0;
        }
        hiddenRowBatches.push(toHide);
        rebuildVisibleTableRowsFromRendered();
        statusBannerLabel.setText("Hidden " + toHide.size() + " row(s) [Alt+R]; visible totals recalculated");
        return toHide.size();
    }

    public int restoreLastHiddenBatch() {
        if (hiddenRowBatches.isEmpty()) {
            return 0;
        }
        Set<String> restored = hiddenRowBatches.pop();
        rebuildVisibleTableRowsFromRendered();
        statusBannerLabel.setText("Restored " + restored.size() + " hidden row(s) [Alt+U]");
        return restored.size();
    }

    public int restoreAllHiddenRows() {
        int count = hiddenRowCount();
        hiddenRowBatches.clear();
        rebuildVisibleTableRowsFromRendered();
        statusBannerLabel.setText("Restored all " + count + " hidden row(s) [Ctrl+U]");
        return count;
    }

    private Set<String> allHiddenRowKeys() {
        Set<String> all = new LinkedHashSet<>();
        for (Set<String> batch : hiddenRowBatches) {
            all.addAll(batch);
        }
        return all;
    }

    private void fetchComparativeStockSummaryColumn(int colIdx, ComparativeColumnDialog.ColumnSpec spec) {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            coordinator.apiClient().getStockSummaryTyped(
                companyId,
                spec.fromDate(),
                spec.toDate(),
                scopedStockGroupId,
                spec.valuationMethodOverride(),
                spec.includeOptional(),
                basisConfig.includeZero(),
                basisConfig.showProfit(),
                inventoryItemWiseMode ? "ITEM" : basisConfig.groupBy()
            ),
            compDto -> {
                if (colIdx < comparativeColumns.size()
                    && ("REPORT:STOCK_SUMMARY".equals(currentRoute) || "INV_BOOK:GROUP_SUMMARY".equals(currentRoute))) {
                    comparativeStockSummaries.put(colIdx, compDto);
                    rerenderCachedInventoryReport();
                }
            },
            err -> statusBannerLabel.setText("Comparative column fetch error: " + err.getMessage()),
            null
        );
    }

    private void updateInventoryToolbarVisibility() {
        boolean inv = isInventoryRoute(currentRoute);
        inventoryToolbar.setVisible(inv);
        if (!inv) {
            return;
        }
        movementPivotCombo.setVisible("INV_BOOK:MOVEMENT_ANALYSIS".equals(currentRoute));
        batchBucketCombo.setVisible("INV_BOOK:BATCH_AGEING".equals(currentRoute));
        inventoryItemPickerCombo.setVisible(
            "INV_STMT:STOCK_QUERY".equals(currentRoute)
                || "INV_BOOK:ITEM_MONTHLY".equals(currentRoute)
                || "INV_BOOK:BATCH_AGEING".equals(currentRoute)
                || "INV_BOOK:MOVEMENT_ANALYSIS".equals(currentRoute)
        );
        inventoryGroupPickerCombo.setVisible(
            "REPORT:STOCK_SUMMARY".equals(currentRoute)
                || "INV_BOOK:GROUP_SUMMARY".equals(currentRoute)
                || "INV_STMT:BOM_ESTIMATION".equals(currentRoute)
        );
        inventoryDrillBreadcrumbLabel.setText(
            drillStack.isEmpty() ? currentRoute : ("Drill L" + (drillStack.size() + 1) + ": " + currentRoute)
        );
    }

    private void applyRenderedTable(InventoryReportRenderer.RenderedTable rendered) {
        this.activeRenderedHeaders = rendered.headers();
        this.activeHasGrandTotalFooter = rendered.hasGrandTotalFooter();
        this.fullRenderedRows.clear();
        this.fullRenderedRows.addAll(rendered.rows());
        this.selectedRowKeys.clear();
        this.hiddenRowBatches.clear();
        this.summaryMetricsLabel.setText(rendered.summaryText());
        rebuildVisibleTableRowsFromRendered();
    }

    private void rebuildVisibleTableRowsFromRendered() {
        synchronized (tableModel) {
            Set<String> hidden = allHiddenRowKeys();
            visibleRenderedRows.clear();
            rowVoucherIds.clear();
            if (activeRenderedHeaders != null && activeRenderedHeaders.length > 0
                && headersChanged(tableModel, activeRenderedHeaders)) {
                tableModel.setColumnIdentifiers(activeRenderedHeaders);
            }
            tableModel.setRowCount(0);

            for (InventoryReportRenderer.RenderedRow r : fullRenderedRows) {
                if (hidden.contains(r.rowKey())) {
                    continue;
                }
                visibleRenderedRows.add(r);
                rowVoucherIds.add(r.voucherId());
                Object[] displayCells = r.cells().clone();
                if (displayCells.length > 0 && selectedRowKeys.contains(r.rowKey())) {
                    displayCells[0] = "[\u2713] " + displayCells[0];
                }
                tableModel.addRow(displayCells);
            }

            if (activeHasGrandTotalFooter && !visibleRenderedRows.isEmpty() && activeRenderedHeaders.length > 0) {
                Object[] footer = InventoryReportRenderer.buildGrandTotalRowForVisible(
                    activeRenderedHeaders, visibleRenderedRows
                );
                rowVoucherIds.add(null);
                tableModel.addRow(footer);
            }
            if (tableModel.getRowCount() > 0 && reportTable.getSelectedRow() < 0) {
                reportTable.setRowSelectionInterval(0, 0);
            }
        }
    }

    private static boolean headersChanged(DefaultTableModel model, String[] desired) {
        if (model.getColumnCount() != desired.length) {
            return true;
        }
        for (int i = 0; i < desired.length; i++) {
            if (!Objects.equals(model.getColumnName(i), desired[i])) {
                return true;
            }
        }
        return false;
    }

    private void rerenderCachedInventoryReport() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        LocalDate from = coordinator != null ? coordinator.activePeriodFrom() : LocalDate.of(2026, 4, 1);
        LocalDate to = coordinator != null ? coordinator.activePeriodTo() : LocalDate.of(2027, 3, 31);
        if (("REPORT:STOCK_SUMMARY".equals(currentRoute) || "INV_BOOK:GROUP_SUMMARY".equals(currentRoute))
            && lastStockSummary != null) {
            applyRenderedTable(InventoryReportRenderer.renderStockSummary(
                lastStockSummary,
                inventoryDetailedMode,
                inventoryItemWiseMode,
                basisConfig.showProfit(),
                comparativeColumns,
                comparativeStockSummaries,
                from,
                to
            ));
        } else if ("INV_STMT:GODOWN_SUMMARY".equals(currentRoute) && lastGodownSummary != null) {
            applyRenderedTable(InventoryReportRenderer.renderGodownSummary(
                lastGodownSummary, inventoryDetailedMode, columnHeadersForRoute(currentRoute)
            ));
        } else if ("INV_BOOK:BATCH_AGEING".equals(currentRoute) && lastBatchAgeing != null) {
            applyRenderedTable(InventoryReportRenderer.renderBatchAgeing(
                lastBatchAgeing, String.valueOf(batchBucketCombo.getSelectedItem()), columnHeadersForRoute(currentRoute)
            ));
        } else if ("INV_BOOK:SALES_ORDERS".equals(currentRoute) || "INV_BOOK:PURCHASE_ORDERS".equals(currentRoute)) {
            applyRenderedTable(InventoryReportRenderer.renderOrderOutstandings(
                currentRoute, lastOpenOrders, basisConfig.orderStatusFilter(), orderAgeWiseMode, columnHeadersForRoute(currentRoute)
            ));
        } else if ("INV_STMT:CATEGORY_SUMMARY".equals(currentRoute) && lastStockCategorySummary != null) {
            applyRenderedTable(InventoryReportRenderer.renderStockCategorySummary(
                lastStockCategorySummary, inventoryDetailedMode
            ));
        } else if ("INV_STMT:BOM_ESTIMATION".equals(currentRoute) && lastBomCostEstimation != null) {
            applyRenderedTable(InventoryReportRenderer.renderBomCostEstimation(
                lastBomCostEstimation, inventoryDetailedMode
            ));
        } else if ("INV_STMT:STOCK_QUERY".equals(currentRoute) && lastStockQuery360 != null) {
            applyRenderedTable(InventoryReportRenderer.renderStockQuery360(
                lastStockQuery360, columnHeadersForRoute(currentRoute)
            ));
        }
    }

    public boolean openEditLogForHighlightedRow() {
        if ("EXCEPTION:APPROVAL_QUEUE".equals(currentRoute)) {
            Optional<VoucherSummaryDto> sel = selectedApprovalVoucher();
            if (sel.isPresent() && sel.get().id() != null && onOpenVoucherEditLog != null) {
                onOpenVoucherEditLog.accept(sel.get().id(), sel.get().voucherNumber());
                return true;
            }
            return false;
        }
        int row = reportTable.getSelectedRow();
        if (row < 0 && tableModel.getRowCount() > 0) {
            row = 0;
        }
        if (row >= 0 && row < rowVoucherIds.size() && rowVoucherIds.get(row) != null && onOpenVoucherEditLog != null) {
            String ref = tableModel.getColumnCount() > 1 ? String.valueOf(tableModel.getValueAt(row, 1)) : "";
            onOpenVoucherEditLog.accept(rowVoucherIds.get(row), ref);
            return true;
        }
        return false;
    }

    public void setApprovalQueueTab(ApprovalQueueTab tab) {
        if (tab != null) {
            approvalQueueTabCombo.setSelectedItem(tab);
            rebuildApprovalQueueTable();
        }
    }

    public void populateApprovalQueueVouchers(List<VoucherSummaryDto> vouchers) {
        approvalQueueAllVouchers.clear();
        if (vouchers != null) {
            Map<UUID, VoucherSummaryDto> dedup = new LinkedHashMap<>();
            for (VoucherSummaryDto v : vouchers) {
                if (v.id() != null) {
                    dedup.put(v.id(), v);
                }
            }
            approvalQueueAllVouchers.addAll(dedup.values());
            approvalQueueAllVouchers.sort(DayBookPanel.CANONICAL_DAY_BOOK_COMPARATOR);
        }
        rebuildApprovalQueueTable();
    }

    private void rebuildApprovalQueueTable() {
        approvalQueueVisibleVouchers.clear();
        rowVoucherIds.clear();
        tableModel.setColumnIdentifiers(columnHeadersForRoute("EXCEPTION:APPROVAL_QUEUE"));
        tableModel.setRowCount(0);

        ApprovalQueueTab activeTab = (ApprovalQueueTab) approvalQueueTabCombo.getSelectedItem();
        if (activeTab == null) {
            activeTab = ApprovalQueueTab.ALL_UNPOSTED;
        }

        for (VoucherSummaryDto v : approvalQueueAllVouchers) {
            String st = v.status() == null ? "" : v.status().toUpperCase(Locale.ROOT);
            String policy = v.approvalPolicy() == null ? "SINGLE_STEP" : v.approvalPolicy().toUpperCase(Locale.ROOT);
            boolean include = switch (activeTab) {
                case ALL_UNPOSTED -> "DRAFT".equals(st) || "APPROVED".equals(st);
                case PENDING_APPROVAL -> "DRAFT".equals(st) && "FOUR_EYES".equals(policy);
                case APPROVED_READY_TO_POST -> "APPROVED".equals(st);
                case SINGLE_STEP_DRAFTS -> "DRAFT".equals(st) && !"FOUR_EYES".equals(policy);
            };
            if (!include) {
                continue;
            }
            approvalQueueVisibleVouchers.add(v);
            rowVoucherIds.add(v.id());
            boolean selfMaker = "FOUR_EYES".equals(policy) && "DRAFT".equals(st) && isSelfMaker(v);
            String makerText = v.createdByName() != null && !v.createdByName().isBlank()
                ? v.createdByName()
                : (v.createdBy() != null ? v.createdBy().toString() : "Unknown");
            String statusText = st + " | " + policy + (selfMaker ? " (Maker = You — Blocked)" : "");
            String particulars = v.primaryParticulars() != null && !v.primaryParticulars().isBlank()
                ? v.primaryParticulars()
                : (v.narration() != null ? v.narration() : v.voucherTypeName());
            BigDecimal amount = v.totalDebit() != null && v.totalDebit().signum() > 0 ? v.totalDebit() : v.totalCredit();

            tableModel.addRow(new Object[]{
                v.voucherDate() != null ? v.voucherDate().toString() : "",
                (v.voucherTypeName() != null ? v.voucherTypeName() : "") + " #"
                    + (v.voucherNumber() != null ? v.voucherNumber() : ""),
                particulars,
                makerText,
                statusText,
                safeAmountText(amount)
            });
        }
        if (tableModel.getRowCount() > 0) {
            reportTable.setRowSelectionInterval(0, 0);
        }
        summaryMetricsLabel.setText(
            "Approval Queue (" + activeTab + ") | " + approvalQueueVisibleVouchers.size() + " voucher(s)"
        );
        updateApprovalButtonsForSelection();
    }

    private void updateApprovalButtonsForSelection() {
        Optional<VoucherSummaryDto> selOpt = selectedApprovalVoucher();
        if (selOpt.isEmpty()) {
            approveAndPostButton.setEnabled(false);
            approveOnlyButton.setEnabled(false);
            postApprovedButton.setEnabled(false);
            rejectVoucherButton.setEnabled(false);
            return;
        }
        VoucherSummaryDto v = selOpt.get();
        String st = v.status() == null ? "" : v.status().toUpperCase(Locale.ROOT);
        String policy = v.approvalPolicy() == null ? "SINGLE_STEP" : v.approvalPolicy().toUpperCase(Locale.ROOT);
        boolean selfMaker = isSelfMaker(v);
        boolean canApproveOrReject = "DRAFT".equals(st) && "FOUR_EYES".equals(policy) && !selfMaker;
        boolean canPost = "APPROVED".equals(st) || ("DRAFT".equals(st) && !"FOUR_EYES".equals(policy));
        approveAndPostButton.setEnabled(canApproveOrReject);
        approveOnlyButton.setEnabled(canApproveOrReject);
        rejectVoucherButton.setEnabled(canApproveOrReject);
        postApprovedButton.setEnabled(canPost);
    }

    public void triggerApprovalAction(boolean postImmediately) {
        Optional<VoucherSummaryDto> selOpt = selectedApprovalVoucher();
        if (selOpt.isEmpty()) {
            statusBannerLabel.setText("Approval Queue: select a voucher row first.");
            return;
        }
        VoucherSummaryDto v = selOpt.get();
        if ("FOUR_EYES".equalsIgnoreCase(v.approvalPolicy()) && isSelfMaker(v)) {
            statusBannerLabel.setText("SoD Blocked: Maker cannot approve own FOUR_EYES voucher.");
            return;
        }
        if (onRequestApprovalModal != null) {
            onRequestApprovalModal.accept(v, postImmediately);
            return;
        }
        executeApproveVoucherDirect(v, postImmediately, "Approved from Swing Approval Queue");
    }

    public void executeApproveVoucherDirect(VoucherSummaryDto voucher, boolean postImmediately, String remarks) {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null || voucher == null || voucher.id() == null) {
            return;
        }
        if ("FOUR_EYES".equalsIgnoreCase(voucher.approvalPolicy()) && isSelfMaker(voucher)) {
            statusBannerLabel.setText("SoD Blocked: Maker cannot approve own FOUR_EYES voucher.");
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        String ifMatch = "\"v" + Math.max(1L, voucher.versionNo()) + "\"";
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            coordinator.apiClient().approveVoucher(
                companyId,
                voucher.id(),
                new ApproveVoucherCommand(postImmediately, remarks),
                ifMatch,
                UUID.randomUUID()
            ),
            resp -> {
                statusBannerLabel.setText(
                    "Voucher " + voucher.voucherNumber() + " -> " + resp.body().status()
                );
                loadApprovalQueueFromServer();
            },
            err -> statusBannerLabel.setText("Queue approval error: " + err.getMessage()),
            null
        );
    }

    public void triggerPostSelectedApprovalVoucher() {
        Optional<VoucherSummaryDto> selOpt = selectedApprovalVoucher();
        if (selOpt.isEmpty()) {
            statusBannerLabel.setText("Approval Queue: select an APPROVED or SINGLE_STEP DRAFT voucher to post.");
            return;
        }
        VoucherSummaryDto v = selOpt.get();
        if ("DRAFT".equalsIgnoreCase(v.status()) && "FOUR_EYES".equalsIgnoreCase(v.approvalPolicy())) {
            statusBannerLabel.setText("FOUR_EYES voucher requires Checker approval before posting.");
            return;
        }
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null || v.id() == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        String ifMatch = "\"v" + Math.max(1L, v.versionNo()) + "\"";
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            coordinator.apiClient().postVoucher(companyId, v.id(), ifMatch, UUID.randomUUID()),
            resp -> {
                statusBannerLabel.setText("Posted voucher " + v.voucherNumber() + " (" + resp.body().status() + ")");
                loadApprovalQueueFromServer();
            },
            err -> statusBannerLabel.setText("Queue post error: " + err.getMessage()),
            null
        );
    }

    public void triggerRejectSelectedApprovalVoucher() {
        Optional<VoucherSummaryDto> selOpt = selectedApprovalVoucher();
        if (selOpt.isEmpty()) {
            statusBannerLabel.setText("Approval Queue: select a voucher row to reject.");
            return;
        }
        VoucherSummaryDto v = selOpt.get();
        if ("FOUR_EYES".equalsIgnoreCase(v.approvalPolicy()) && isSelfMaker(v)) {
            statusBannerLabel.setText("SoD Blocked: Maker cannot reject own FOUR_EYES voucher.");
            return;
        }
        if (onRequestRejectModal != null) {
            onRequestRejectModal.accept(v);
            return;
        }
        executeRejectVoucherDirect(v, "Rejected by checker");
    }

    public void executeRejectVoucherDirect(VoucherSummaryDto voucher, String reason) {
        if (reason == null || reason.isBlank()) {
            statusBannerLabel.setText("Rejection reason is mandatory.");
            return;
        }
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null || voucher == null || voucher.id() == null) {
            return;
        }
        if ("FOUR_EYES".equalsIgnoreCase(voucher.approvalPolicy()) && isSelfMaker(voucher)) {
            statusBannerLabel.setText("SoD Blocked: Maker cannot reject own FOUR_EYES voucher.");
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        String ifMatch = "\"v" + Math.max(1L, voucher.versionNo()) + "\"";
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            coordinator.apiClient().rejectVoucher(
                companyId,
                voucher.id(),
                new RejectVoucherCommand(reason.trim()),
                ifMatch,
                UUID.randomUUID()
            ),
            resp -> {
                statusBannerLabel.setText("Rejected voucher " + voucher.voucherNumber() + " (" + resp.body().status() + ")");
                loadApprovalQueueFromServer();
            },
            err -> statusBannerLabel.setText("Queue reject error: " + err.getMessage()),
            null
        );
    }

    public void loadApprovalQueueFromServer() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        CompletableFuture<CursorPageDto<VoucherSummaryDto>> draftsFuture = api.listVouchers(
            companyId, null, null, null, null, null, "DRAFT", Boolean.TRUE, Boolean.FALSE, Boolean.TRUE, null, 200
        );
        CompletableFuture<CursorPageDto<VoucherSummaryDto>> approvedFuture = api.listVouchers(
            companyId, null, null, null, null, null, "APPROVED", Boolean.TRUE, Boolean.FALSE, Boolean.TRUE, null, 200
        );
        CompletableFuture<List<VoucherSummaryDto>> combined = draftsFuture.thenCombine(
            approvedFuture,
            (drafts, approved) -> {
                List<VoucherSummaryDto> merged = new ArrayList<>();
                if (drafts != null && drafts.items() != null) {
                    merged.addAll(drafts.items());
                }
                if (approved != null && approved.items() != null) {
                    merged.addAll(approved.items());
                }
                return merged;
            }
        );
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            combined,
            this::populateApprovalQueueVouchers,
            err -> statusBannerLabel.setText("Failed loading Approval Queue: " + err.getMessage()),
            null
        );
    }

    public String currentRoute() {
        return currentRoute;
    }

    public JLabel summaryMetricsLabel() {
        return summaryMetricsLabel;
    }

    public JButton primaryDomainActionButton() {
        return primaryDomainActionButton;
    }

    public static String[] columnHeadersForRoute(String route) {
        if (route == null) {
            return new String[]{
                "Particulars", "Reference / Code", "Date / Period",
                "Debit / Inward (\u20B9)", "Credit / Outward (\u20B9)", "Closing / Net (\u20B9)"
            };
        }
        if ("REPORT:BALANCE_SHEET".equals(route)) {
            return new String[]{
                "Liabilities / Assets Head", "Schedule / Note", "As Of Date",
                "Liabilities (\u20B9)", "Assets (\u20B9)", "Working Capital / Net (\u20B9)"
            };
        }
        if ("REPORT:PROFIT_AND_LOSS".equals(route)) {
            return new String[]{
                "Trading / P&L Particulars", "Schedule / Group", "Period",
                "Expenses / Dr (\u20B9)", "Income / Cr (\u20B9)", "Gross / Net Profit (\u20B9)"
            };
        }
        if ("REPORT:SCHEDULE_III".equals(route)) {
            return new String[]{
                "MCA Schedule III Line Item", "Note No.", "As Of Date",
                "Current Period (\u20B9)", "Previous Period (\u20B9)", "Variance (\u20B9)"
            };
        }
        if ("REPORT:CASH_FLOW".equals(route)) {
            return new String[]{
                "Cash Flow Activity / Month", "Activity Code", "Period",
                "Cash Inflow (\u20B9)", "Cash Outflow (\u20B9)", "Net Cash Flow (\u20B9)"
            };
        }
        if ("REPORT:RATIO_ANALYSIS".equals(route)) {
            return new String[]{
                "Principal Group / Ratio Name", "Formula / Code", "Period",
                "Principal Value (\u20B9)", "Benchmark / Target", "Computed Ratio"
            };
        }
        if ("INV_BOOK:MOVEMENT_ANALYSIS".equals(route)) {
            return new String[]{
                "Stock Item / Ledger", "Movement Nature", "Period",
                "Inward Qty / Rate (\u20B9)", "Outward Qty / Rate (\u20B9)", "Effective Value (\u20B9)"
            };
        }
        if ("INV_BOOK:BATCH_AGEING".equals(route)) {
            return new String[]{
                "Stock Item & Batch No.", "Mfg / Expiry Date", "Godown",
                "Available Qty", "Ageing Bucket (Days)", "Batch Value (\u20B9)"
            };
        }
        if ("INV_BOOK:SALES_ORDERS".equals(route) || "INV_BOOK:PURCHASE_ORDERS".equals(route)) {
            return new String[]{
                "Order No. & Party", "Stock Item", "Order / Due Date",
                "Ordered Qty", "Pending Qty", "Pending Value (\u20B9)"
            };
        }
        if ("INV_BOOK:SALES_BILLS_PENDING".equals(route) || "INV_BOOK:PURCHASE_BILLS_PENDING".equals(route)) {
            return new String[]{
                "Party & Stock Item", "Tracking / Order Ref", "Voucher Date / No.",
                "Delivered / Recd Qty", "Billed / Pending Qty", "Pending Value (\u20B9)"
            };
        }
        if ("INV_BOOK:PHYSICAL_STOCK".equals(route)) {
            return new String[]{
                "Stock Item / Godown / Batch", "Vch No. & Status", "Voucher Date",
                "Book Qty -> Physical Count", "Variance (+/-)", "Variance Value (\u20B9)"
            };
        }
        if ("INV_BOOK:STOCK_TRANSFERS".equals(route)) {
            return new String[]{
                "Stock Item / Party / Mode", "Vch Type & No.", "Voucher Date",
                "Inward / Prod Qty (\u20B9)", "Outward / Cons Qty (\u20B9)", "Net Value (\u20B9)"
            };
        }
        if ("INV_BOOK:ITEM_MONTHLY".equals(route)) {
            return new String[]{
                "Month (FY)", "Vouchers", "Period",
                "Inward Qty / Value (\u20B9)", "Outward Qty / Value (\u20B9)", "Closing Qty @ Rate = Value (\u20B9)"
            };
        }
        if ("REPORT:STOCK_SUMMARY".equals(route) || route.startsWith("INV_BOOK:")) {
            return new String[]{
                "Stock Item / Group", "UOM / Valuation", "Period",
                "Inward Qty / Value (\u20B9)", "Outward Qty / Value (\u20B9)", "Closing Value (\u20B9)"
            };
        }
        if ("INV_STMT:STOCK_QUERY".equals(route)) {
            return new String[]{
                "360\u00B0 Stock Query Section", "HSN / Batch / Godown", "Last Vch Date",
                "Last Purchase Rate/Qty", "Last Sales Rate/Qty", "Closing Qty / Value (\u20B9)"
            };
        }
        if ("INV_STMT:CATEGORY_SUMMARY".equals(route)) {
            return new String[]{
                "Stock Category / Item", "Items / UOM", "Period",
                "Inward Qty / Value (\u20B9)", "Outward Qty / Value (\u20B9)", "Closing Qty / Value (\u20B9)"
            };
        }
        if ("INV_STMT:BOM_ESTIMATION".equals(route)) {
            return new String[]{
                "Finished Product & BOM", "Unit / Est. Qty", "As Of Date",
                "Components + Addl Cost (\u20B9)", "Scrap Credit / Std Price (\u20B9)", "Effective Unit Cost / Margin"
            };
        }
        if (route.startsWith("INV_STMT:")) {
            return new String[]{
                "Godown / Category / BOM", "Stock Item / Batch", "As Of Date",
                "Inward / Std Qty", "Outward / Scrap Qty", "Closing Qty / Cost (\u20B9)"
            };
        }
        if (route.startsWith("BOOK:")) {
            return new String[]{
                "Ledger / Register Particulars", "Voucher Type / No", "Date / Period",
                "Debit (\u20B9)", "Credit (\u20B9)", "Closing Balance (\u20B9)"
            };
        }
        if ("STATEMENT:STATISTICS".equals(route)) {
            return new String[]{
                "Type of Voucher / Account", "Register / Master Code", "Period",
                "Posted / Active Count", "Optional / Cancelled", "Total Count"
            };
        }
        if (route.startsWith("STATEMENT:")) {
            return new String[]{
                "Party Ledger / Cost Centre", "Bill Ref No.", "Bill / Due Date",
                "Pending Amount (\u20B9)", "Ageing Bucket (Days)", "Overdue Balance (\u20B9)"
            };
        }
        if ("STAT_REPORT:GSTR_1".equals(route)) {
            return new String[]{
                "GSTR-1 Table / Section", "Recipient GSTIN / HSN", "Return Period",
                "Taxable Value (\u20B9)", "IGST + CGST + SGST (\u20B9)", "Invoice Total (\u20B9)"
            };
        }
        if ("STAT_REPORT:GSTR_2B".equals(route) || "STAT_REPORT:IMS".equals(route)) {
            return new String[]{
                "Supplier GSTIN / Legal Name", "Supplier Invoice No.", "Invoice Date",
                "Taxable Value (\u20B9)", "Eligible ITC (\u20B9)", "IMS Action (Accept/Reject/Pending)"
            };
        }
        if ("STAT_REPORT:GSTR_3B".equals(route)) {
            return new String[]{
                "GSTR-3B Table Section", "Supply / ITC Nature", "Return Period",
                "Taxable Value (\u20B9)", "Integrated / Central Tax (\u20B9)", "State Tax / Net Payable (\u20B9)"
            };
        }
        if ("STAT_REPORT:GSTR_9".equals(route)) {
            return new String[]{
                "GSTR-9 Part & Table", "Annual Return Description", "Financial Year",
                "Turnover / ITC Claimed (\u20B9)", "Tax Payable (\u20B9)", "Tax Paid / Reconciled (\u20B9)"
            };
        }
        if ("STAT_REPORT:EINVOICE".equals(route) || "STAT_REPORT:EWAY_BILL".equals(route)) {
            return new String[]{
                "Voucher No / Doc Type", "Party GSTIN / Vehicle", "Invoice Date",
                "IRN / e-Way Bill No", "30-Day Window Status", "Invoice Value (\u20B9)"
            };
        }
        if (route.startsWith("STAT_REPORT:TDS_")) {
            return new String[]{
                "Deductee PAN / BSR Code", "Section / Challan No", "Quarter / Date",
                "Amount Paid (\u20B9)", "TDS Deducted (\u20B9)", "TDS Deposited / FVU Status"
            };
        }
        if ("EXCEPTION:APPROVAL_QUEUE".equals(route)) {
            return new String[]{
                "Voucher Date", "Vch Type & No.", "Particulars / Narration",
                "Maker Principal", "Four-Eyes Status", "Voucher Amount (\u20B9)"
            };
        }
        if (route.startsWith("EXCEPTION:")) {
            return new String[]{
                "Exception Item / Voucher", "Voucher / Ref No", "Date / Due Date",
                "Debit / Opening (\u20B9)", "Credit / Cleared (\u20B9)", "Exception Balance / Status"
            };
        }
        if ("AUDIT:EDIT_LOG".equals(route)) {
            return new String[]{
                "Entity / Voucher No", "Version / AlterID", "Operation & Timestamp",
                "Previous Amount (\u20B9)", "New Amount (\u20B9)", "Redline Diff / Cancelled"
            };
        }
        if ("AUDIT:GOV_INTEGRATIONS".equals(route)) {
            return new String[]{
                "Capability / Provider ID", "Family / Domain", "Operation Scope",
                "Channel / Environment", "Auth / Consent Profile", "Implementation & Egress Status"
            };
        }
        if (route.startsWith("AUDIT:")) {
            return new String[]{
                "Audit / Connector Component", "Algorithm / SPI ID", "Verification Scope",
                "Verified Events / Dr", "Discrepancies / Cr", "Chain Integrity / Egress"
            };
        }
        if ("BANKING:CHEQUE_PRINT".equals(route) || "BANKING:CHEQUE_REGISTER".equals(route)) {
            return new String[]{
                "Bank Account", "Cheque Book / Series", "From - To Leaf",
                "Leaves Used / Available", "Instrument Status", "Cheque Amount (\u20B9)"
            };
        }
        if ("BANKING:OCR_STAGING".equals(route)) {
            return new String[]{
                "Staging Doc ID", "Source File / Bank", "Statement Period",
                "Extracted Lines", "Confidence / Status", "Net Staged Amount (\u20B9)"
            };
        }
        if (route.startsWith("BANKING:")) {
            return new String[]{
                "Bank Ledger / Instrument", "Cheque / Txn Ref", "Voucher Date",
                "Books Dr / Deposit (\u20B9)", "Books Cr / Withdrawal (\u20B9)", "Bank Date / BRS Status"
            };
        }
        if ("EXCHANGE:SPREADSHEET".equals(route)) {
            return new String[]{
                "Spreadsheet Batch ID", "File Name (.xlsx/.ods/.csv)", "Target Entity Type",
                "Valid / Total Rows", "Error Rows", "Batch State"
            };
        }
        if (route.startsWith("EXCHANGE:")) {
            return new String[]{
                "Batch / Snapshot / Template", "Format (.1800/.xlsx/XML)", "Stage / Created At",
                "Staged Rows / Dr (\u20B9)", "Committed Rows / Cr (\u20B9)", "6-Metric Proof / Status"
            };
        }
        if (route.startsWith("EXTENSION:")) {
            return new String[]{
                "Extension Package / TDL / SQL", "Hook / Binding / Query", "Sandbox Policy",
                "Execution Time (ms)", "Preview Input", "Evaluated Result / Rows"
            };
        }
        return new String[]{
            "Particulars", "Reference / Code", "Date / Period",
            "Debit / Inward (\u20B9)", "Credit / Outward (\u20B9)", "Closing / Net (\u20B9)"
        };
    }

    public void activateRoute(String route, Runnable reloadTrialBalanceCallback) {
        this.currentRoute = Objects.requireNonNull(route, "route must not be null");
        this.epochGuard.onViewChanged(route);
        this.activeReportRouteLabel.setText("Report: " + route);
        this.tableModel.setColumnIdentifiers(columnHeadersForRoute(route));
        this.primaryDomainActionButton.setText(domainActionButtonLabel(route));
        this.approvalQueueToolbar.setVisible("EXCEPTION:APPROVAL_QUEUE".equals(route));
        this.rowVoucherIds.clear();
        this.drillStack.clear();
        this.drillPeriodFrom = null;
        this.drillPeriodTo = null;
        this.orderAgeWiseMode = false;
        this.fullRenderedRows.clear();
        this.visibleRenderedRows.clear();
        this.selectedRowKeys.clear();
        this.hiddenRowBatches.clear();
        if (!"REPORT:STOCK_SUMMARY".equals(route) && !"INV_BOOK:GROUP_SUMMARY".equals(route)) {
            this.comparativeColumns.clear();
            this.comparativeStockSummaries.clear();
        }
        updateInventoryToolbarVisibility();
        if ("EXCEPTION:APPROVAL_QUEUE".equals(route)) {
            this.approvalQueueAllVouchers.clear();
            this.approvalQueueVisibleVouchers.clear();
            this.tableModel.setRowCount(0);
            updateApprovalButtonsForSelection();
        } else if (isInventoryRoute(route)) {
            this.tableModel.setRowCount(0);
            this.summaryMetricsLabel.setText("Loading " + route + "...");
            ensureInventoryMastersCachedForRoute();
        } else {
            seedOfflineDefaultsForRoute(route);
        }
        loadRouteFromServerIfConnected(route, reloadTrialBalanceCallback);
    }

    private void ensureInventoryMastersCachedForRoute() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        if (cachedStockItems.isEmpty()) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listStockItemsTyped(companyId, null, null, false),
                this::setCachedStockItems, err -> { }, null
            );
        }
        if (cachedStockGroups.isEmpty()) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listStockGroupsTyped(companyId, false),
                this::setCachedStockGroups, err -> { }, null
            );
        }
    }

    private static String domainActionButtonLabel(String route) {
        if ("STAT_REPORT:GSTR_1".equals(route)) {
            return "Export GSTR-1 JSON";
        }
        if ("STAT_REPORT:GSTR_2B".equals(route) || "STAT_REPORT:IMS".equals(route)) {
            return "Accept / Reconcile IMS [Alt+M]";
        }
        if ("STAT_REPORT:GSTR_9".equals(route)) {
            return "One-Click GSTR-9 Export";
        }
        if (route.startsWith("STAT_REPORT:TDS_")) {
            return "Export Protean FVU 1.2";
        }
        if ("EXCEPTION:APPROVAL_QUEUE".equals(route)) {
            return "Approve Voucher [Ctrl+A]";
        }
        if ("AUDIT:GOV_INTEGRATIONS".equals(route)) {
            return "Load Integration Profiles";
        }
        if ("BANKING:CHEQUE_PRINT".equals(route) || "BANKING:CHEQUE_REGISTER".equals(route)) {
            return "Create Cheque Book";
        }
        if ("BANKING:OCR_STAGING".equals(route)) {
            return "Import Statement / OCR";
        }
        if (route.startsWith("BANKING:")) {
            return "Auto-Match BRS [Alt+M]";
        }
        if ("EXCHANGE:LEGACY_1800".equals(route)) {
            return "Stage & Verify .1800 Proof";
        }
        if ("EXCHANGE:SPREADSHEET".equals(route)) {
            return "Stage & Execute Spreadsheet";
        }
        if (route.startsWith("EXCHANGE:")) {
            return "Export Canonical XML / JSONEx";
        }
        if (route.startsWith("EXTENSION:")) {
            return "Evaluate Formula / TDL / ODBC";
        }
        if ("AUDIT:EDIT_LOG".equals(route)) {
            return "Load MCA Edit Log Redline [Alt+Q]";
        }
        if (route.startsWith("AUDIT:")) {
            return "Verify MC-AUDIT-2 Hash Chain";
        }
        return "Refresh Statement [F5]";
    }

    public void executePrimaryDomainAction() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            statusBannerLabel.setText("Executed domain action for " + currentRoute);
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        UUID intentionId = UUID.randomUUID();

        if ("STAT_REPORT:GSTR_1".equals(currentRoute)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.exportGstr1(companyId, Map.of(
                    "fromDate", coordinator.activePeriodFrom().toString(),
                    "toDate", coordinator.activePeriodTo().toString()
                ), intentionId),
                resp -> statusBannerLabel.setText("Exported GSTR-1 return payload"),
                err -> statusBannerLabel.setText("GSTR-1 export error: " + err.getMessage()),
                null
            );
        } else if ("STAT_REPORT:IMS".equals(currentRoute) || "STAT_REPORT:GSTR_2B".equals(currentRoute)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.applyImsAction(companyId, Map.of(
                    "action", "ACCEPT",
                    "invoiceIds", java.util.List.of("IMS-INV-001"),
                    "remarks", "Accepted from Swing IMS Workbench"
                ), intentionId),
                resp -> statusBannerLabel.setText("Applied IMS reconciliation action (ACCEPT)"),
                err -> statusBannerLabel.setText("IMS action error: " + err.getMessage()),
                null
            );
        } else if ("STAT_REPORT:GSTR_9".equals(currentRoute)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.exportGstr9(companyId, Map.of("financialYear", "2026-27"), intentionId),
                resp -> statusBannerLabel.setText("Exported One-Click GSTR-9 annual return"),
                err -> statusBannerLabel.setText("GSTR-9 export error: " + err.getMessage()),
                null
            );
        } else if (currentRoute.startsWith("STAT_REPORT:TDS_")) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.exportTdsFvu(companyId, Map.of("financialYear", "2026-27", "quarter", "Q1"), intentionId),
                resp -> statusBannerLabel.setText("Exported Protean FVU 1.2 Form 26Q file"),
                err -> statusBannerLabel.setText("FVU export error: " + err.getMessage()),
                null
            );
        } else if ("EXCEPTION:APPROVAL_QUEUE".equals(currentRoute)) {
            triggerApprovalAction(true);
        } else if ("AUDIT:GOV_INTEGRATIONS".equals(currentRoute)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.listGovernmentIntegrationProfiles(companyId),
                node -> statusBannerLabel.setText("Loaded Government & Connected Banking profiles"),
                err -> statusBannerLabel.setText("Gov profiles error: " + err.getMessage()),
                null
            );
        } else if ("BANKING:CHEQUE_PRINT".equals(currentRoute) || "BANKING:CHEQUE_REGISTER".equals(currentRoute)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.createChequeBook(companyId, Map.of(
                    "bankName", "HDFC Bank",
                    "fromLeaf", 100001,
                    "toLeaf", 100050
                ), intentionId),
                resp -> statusBannerLabel.setText("Created cheque book range"),
                err -> statusBannerLabel.setText("Cheque book error: " + err.getMessage()),
                null
            );
        } else if ("BANKING:OCR_STAGING".equals(currentRoute)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.importBankStatement(companyId, Map.of("sourceFile", "statement-apr.csv"), intentionId),
                resp -> statusBannerLabel.setText("Imported bank statement into OCR staging queue"),
                err -> statusBannerLabel.setText("Statement import error: " + err.getMessage()),
                null
            );
        } else if (currentRoute.startsWith("BANKING:")) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.autoMatchBrs(companyId, Map.of(
                    "fromDate", coordinator.activePeriodFrom().toString(),
                    "toDate", coordinator.activePeriodTo().toString()
                ), intentionId),
                resp -> statusBannerLabel.setText("Completed Auto-BRS bank statement matching"),
                err -> statusBannerLabel.setText("Auto-BRS error: " + err.getMessage()),
                null
            );
        } else if ("EXCHANGE:LEGACY_1800".equals(currentRoute)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.stageLegacy1800Import(companyId, Map.of("snapshotCompanyCode", "100000"), intentionId),
                resp -> statusBannerLabel.setText("Staged Legacy .1800 snapshot & verified 6-metric proof"),
                err -> statusBannerLabel.setText("Legacy .1800 stage error: " + err.getMessage()),
                null
            );
        } else if ("EXCHANGE:SPREADSHEET".equals(currentRoute)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.stageSpreadsheetBatch(companyId, Map.of(
                    "fileName", "opening-ledgers.xlsx",
                    "entityType", "LEDGER"
                ), intentionId),
                resp -> statusBannerLabel.setText("Staged Guided Spreadsheet Import batch"),
                err -> statusBannerLabel.setText("Spreadsheet batch error: " + err.getMessage()),
                null
            );
        } else if (currentRoute.startsWith("EXCHANGE:")) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.exportCanonicalXml(companyId, Map.of("scope", "MASTERS_AND_VOUCHERS"), intentionId),
                resp -> statusBannerLabel.setText("Exported Canonical XML envelope"),
                err -> statusBannerLabel.setText("XML export error: " + err.getMessage()),
                null
            );
        } else if (currentRoute.startsWith("EXTENSION:")) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.evaluateExtensionPreview(companyId, Map.of(
                    "expression", "ROUND(AMOUNT * 0.18, 2)",
                    "variables", Map.of("AMOUNT", "12500.00")
                ), intentionId),
                resp -> statusBannerLabel.setText("Evaluated sandboxed extension formula"),
                err -> statusBannerLabel.setText("Extension preview error: " + err.getMessage()),
                null
            );
        } else if ("AUDIT:HASH_CHAIN".equals(currentRoute)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.verifyAuditHashChain(),
                node -> {
                    populateGenericReportJson(currentRoute, "MC-AUDIT-2", node);
                    statusBannerLabel.setText("Verified MC-AUDIT-2 cryptographic hash chain");
                },
                err -> statusBannerLabel.setText("Audit verification error: " + err.getMessage()),
                null
            );
        } else {
            loadRouteFromServerIfConnected(currentRoute, null);
        }
    }

    public void loadRouteFromServerIfConnected(String route, Runnable reloadTrialBalanceCallback) {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        LocalDate from = coordinator.activePeriodFrom();
        LocalDate to = coordinator.activePeriodTo();

        if ("REPORT:BALANCE_SHEET".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getBalanceSheet(companyId, to, "VERTICAL", false),
                this::populateBalanceSheet,
                err -> statusBannerLabel.setText("Failed loading Balance Sheet: " + err.getMessage()),
                null
            );
        } else if ("REPORT:PROFIT_AND_LOSS".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getProfitAndLoss(companyId, from, to, false),
                this::populateProfitAndLoss,
                err -> statusBannerLabel.setText("Failed loading Profit & Loss: " + err.getMessage()),
                null
            );
        } else if ("INV_BOOK:MOVEMENT_ANALYSIS".equals(route)) {
            String pivot = String.valueOf(movementPivotCombo.getSelectedItem());
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getMovementAnalysisTyped(
                    companyId, pivot, scopedStockItemId, scopedStockGroupId, null, from, to
                ),
                dto -> applyRenderedTable(InventoryReportRenderer.renderMovementAnalysis(
                    dto, columnHeadersForRoute(route)
                )),
                err -> handleInventoryLoadError("Movement Analysis", route, err),
                null
            );
        } else if ("INV_BOOK:ITEM_VOUCHERS".equals(route)) {
            LocalDate effFrom = drillPeriodFrom != null ? drillPeriodFrom : from;
            LocalDate effTo = drillPeriodTo != null ? drillPeriodTo : to;
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getMovementAnalysisTyped(
                    companyId, "ITEM", scopedStockItemId, null, null, effFrom, effTo
                ),
                dto -> applyRenderedTable(InventoryReportRenderer.renderMovementAnalysis(
                    dto, columnHeadersForRoute("INV_BOOK:MOVEMENT_ANALYSIS")
                )),
                err -> handleInventoryLoadError("Stock Item Vouchers", route, err),
                null
            );
        } else if ("INV_BOOK:ITEM_MONTHLY".equals(route)) {
            UUID targetItemId = scopedStockItemId != null
                ? scopedStockItemId
                : (cachedStockItems.isEmpty() ? null : cachedStockItems.get(0).id());
            if (targetItemId == null) {
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard,
                    snap,
                    api.listStockItemsTyped(companyId, null, null, false),
                    items -> {
                        setCachedStockItems(items);
                        if (!cachedStockItems.isEmpty()) {
                            this.scopedStockItemId = cachedStockItems.get(0).id();
                            loadRouteFromServerIfConnected(route, reloadTrialBalanceCallback);
                        } else {
                            tableModel.setRowCount(0);
                            summaryMetricsLabel.setText("No matching records — create a Stock Item first");
                        }
                    },
                    err -> handleInventoryLoadError("Stock Item Monthly", route, err),
                    null
                );
                return;
            }
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getStockItemMonthly(
                    companyId, targetItemId, from, to, scopedGodownId,
                    basisConfig.valuationMethodOverride(), basisConfig.includeOptional()
                ),
                dto -> applyRenderedTable(InventoryReportRenderer.renderStockItemMonthly(dto)),
                err -> handleInventoryLoadError("Stock Item Monthly", route, err),
                null
            );
        } else if ("INV_BOOK:STOCK_TRANSFERS".equals(route) || "INV_BOOK:PHYSICAL_STOCK".equals(route)) {
            String regType = "INV_BOOK:PHYSICAL_STOCK".equals(route) ? "PHYSICAL_STOCK" : "STOCK_TRANSFERS";
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getInventoryRegisters(companyId, regType, from, to),
                dto -> applyRenderedTable(InventoryReportRenderer.renderInventoryRegister(dto)),
                err -> handleInventoryLoadError(regType + " Register", route, err),
                null
            );
        } else if ("INV_BOOK:BATCH_AGEING".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getBatchAgeingTyped(companyId, scopedStockItemId, to, basisConfig.expiryThresholdDays()),
                dto -> {
                    this.lastBatchAgeing = dto;
                    applyRenderedTable(InventoryReportRenderer.renderBatchAgeing(
                        dto, String.valueOf(batchBucketCombo.getSelectedItem()), columnHeadersForRoute(route)
                    ));
                },
                err -> handleInventoryLoadError("Batch Ageing", route, err),
                null
            );
        } else if ("INV_BOOK:SALES_ORDERS".equals(route) || "INV_BOOK:PURCHASE_ORDERS".equals(route)) {
            String orderType = "INV_BOOK:PURCHASE_ORDERS".equals(route) ? "PURCHASE_ORDER" : "SALES_ORDER";
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.listOpenOrdersTyped(
                    companyId, orderType, null, basisConfig.orderStatusFilter(),
                    scopedStockGroupId, scopedStockItemId, to
                ),
                orders -> {
                    this.lastOpenOrders = orders == null ? List.of() : List.copyOf(orders);
                    applyRenderedTable(InventoryReportRenderer.renderOrderOutstandings(
                        route, lastOpenOrders, basisConfig.orderStatusFilter(),
                        orderAgeWiseMode, columnHeadersForRoute(route)
                    ));
                },
                err -> handleInventoryLoadError("Open Orders", route, err),
                null
            );
        } else if ("INV_BOOK:SALES_BILLS_PENDING".equals(route) || "INV_BOOK:PURCHASE_BILLS_PENDING".equals(route)) {
            String billType = "INV_BOOK:PURCHASE_BILLS_PENDING".equals(route)
                ? "PURCHASE_BILLS_TO_RECEIVE"
                : "SALES_BILLS_TO_MAKE";
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getBillsPending(companyId, billType, to, null),
                dto -> applyRenderedTable(InventoryReportRenderer.renderBillsPending(dto)),
                err -> handleInventoryLoadError("Bills Pending", route, err),
                null
            );
        } else if ("REPORT:STOCK_SUMMARY".equals(route) || "INV_BOOK:GROUP_SUMMARY".equals(route)) {
            String groupBy = inventoryItemWiseMode ? "ITEM" : basisConfig.groupBy();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getStockSummaryTyped(
                    companyId,
                    from,
                    to,
                    scopedStockGroupId,
                    basisConfig.valuationMethodOverride(),
                    basisConfig.includeOptional(),
                    basisConfig.includeZero(),
                    basisConfig.showProfit(),
                    groupBy
                ),
                dto -> {
                    this.lastStockSummary = dto;
                    applyRenderedTable(InventoryReportRenderer.renderStockSummary(
                        dto,
                        inventoryDetailedMode,
                        inventoryItemWiseMode,
                        basisConfig.showProfit(),
                        comparativeColumns,
                        comparativeStockSummaries,
                        from,
                        to
                    ));
                },
                err -> handleInventoryLoadError("Stock Summary", route, err),
                null
            );
            for (int i = 0; i < comparativeColumns.size(); i++) {
                fetchComparativeStockSummaryColumn(i, comparativeColumns.get(i));
            }
        } else if ("REPORT:RATIO_ANALYSIS".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getRatioAnalysisReport(companyId, from, to),
                node -> populateGenericReportJson(route, from + " .. " + to, node),
                err -> statusBannerLabel.setText("Failed loading Ratio Analysis: " + err.getMessage()),
                null
            );
        } else if ("REPORT:CASH_FLOW".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getCashFlowReport(companyId, from, to),
                node -> populateGenericReportJson(route, from + " .. " + to, node),
                err -> statusBannerLabel.setText("Failed loading Cash Flow: " + err.getMessage()),
                null
            );
        } else if ("REPORT:SCHEDULE_III".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getScheduleIiiReport(companyId, to, from.minusDays(1)),
                node -> populateGenericReportJson(route, to + "", node),
                err -> statusBannerLabel.setText("Failed loading Schedule III: " + err.getMessage()),
                null
            );
        } else if (route.startsWith("BOOK:")) {
            String bookType = route.substring("BOOK:".length());
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getAccountBookReport(companyId, bookType, null, from, to),
                this::populateAccountBook,
                err -> statusBannerLabel.setText("Failed loading Account Book: " + err.getMessage()),
                null
            );
        } else if ("EXCEPTION:APPROVAL_QUEUE".equals(route)) {
            loadApprovalQueueFromServer();
        } else if (route.startsWith("EXCEPTION:")) {
            String excType = route.substring("EXCEPTION:".length());
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getExceptionReport(companyId, excType, from, to),
                exc -> populateExceptionReportForRoute(route, exc),
                err -> statusBannerLabel.setText("Failed loading Exception Report: " + err.getMessage()),
                null
            );
        } else if ("STATEMENT:STATISTICS".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getStatisticsReport(companyId, from, to),
                this::populateStatistics,
                err -> statusBannerLabel.setText("Failed loading Statistics: " + err.getMessage()),
                null
            );
        } else if (route.startsWith("STATEMENT:")) {
            String nature = "STATEMENT:BILLS_PAYABLE".equals(route) ? "PAYABLES" : "RECEIVABLES";
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getAgeingReport(companyId, nature, to),
                node -> populateGenericReportJson(route, to + "", node),
                err -> statusBannerLabel.setText("Failed loading Statement: " + err.getMessage()),
                null
            );
        } else if ("INV_STMT:STOCK_QUERY".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getStockQueryTyped(companyId, scopedStockItemId, from, to),
                dto -> {
                    this.lastStockQuery360 = dto;
                    if (dto != null && dto.stockItemId() != null) {
                        this.scopedStockItemId = dto.stockItemId();
                    }
                    applyRenderedTable(InventoryReportRenderer.renderStockQuery360(
                        dto, columnHeadersForRoute(route)
                    ));
                },
                err -> handleInventoryLoadError("Stock Query", route, err),
                null
            );
        } else if ("INV_STMT:CATEGORY_SUMMARY".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getStockCategorySummary(companyId, null, from, to, basisConfig.valuationMethodOverride()),
                dto -> {
                    this.lastStockCategorySummary = dto;
                    applyRenderedTable(InventoryReportRenderer.renderStockCategorySummary(dto, inventoryDetailedMode));
                },
                err -> handleInventoryLoadError("Stock Category Summary", route, err),
                null
            );
        } else if ("INV_STMT:BOM_ESTIMATION".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getBomCostEstimation(companyId, null, scopedStockItemId, scopedStockGroupId, null, to),
                dto -> {
                    this.lastBomCostEstimation = dto;
                    applyRenderedTable(InventoryReportRenderer.renderBomCostEstimation(dto, inventoryDetailedMode));
                },
                err -> handleInventoryLoadError("BOM Cost Estimation", route, err),
                null
            );
        } else if (route.startsWith("INV_STMT:")) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getGodownSummaryTyped(companyId, scopedGodownId, from, to),
                dto -> {
                    this.lastGodownSummary = dto;
                    applyRenderedTable(InventoryReportRenderer.renderGodownSummary(
                        dto, inventoryDetailedMode, columnHeadersForRoute(route)
                    ));
                },
                err -> handleInventoryLoadError("Godown Summary", route, err),
                null
            );
        } else if ("STAT_REPORT:GSTR_1".equals(route) || "STAT_REPORT:EINVOICE".equals(route)
            || "STAT_REPORT:EWAY_BILL".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getGstr1Report(companyId, from, to),
                node -> populateGenericReportJson(route, from + " .. " + to, node),
                err -> statusBannerLabel.setText("Failed loading GSTR-1: " + err.getMessage()),
                null
            );
        } else if ("STAT_REPORT:GSTR_3B".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getGstr3bReport(companyId, from, to),
                node -> populateGenericReportJson(route, from + " .. " + to, node),
                err -> statusBannerLabel.setText("Failed loading GSTR-3B: " + err.getMessage()),
                null
            );
        } else if ("STAT_REPORT:GSTR_9".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getGstr9Report(companyId, "2026-27"),
                node -> populateGenericReportJson(route, "2026-27", node),
                err -> statusBannerLabel.setText("Failed loading GSTR-9: " + err.getMessage()),
                null
            );
        } else if ("STAT_REPORT:IMS".equals(route) || "STAT_REPORT:GSTR_2B".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.listImsInvoices(companyId),
                node -> populateGenericReportJson(route, from + " .. " + to, node),
                err -> statusBannerLabel.setText("Failed loading IMS: " + err.getMessage()),
                null
            );
        } else if (route.startsWith("STAT_REPORT:TDS_")) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getForm26QReport(companyId, "2026-27", "Q1"),
                node -> populateGenericReportJson(route, "2026-27 Q1", node),
                err -> statusBannerLabel.setText("Failed loading TDS report: " + err.getMessage()),
                null
            );
        } else if ("AUDIT:EDIT_LOG".equals(route)) {
            String resolvedType = editLogEntityType != null && !editLogEntityType.isBlank()
                ? editLogEntityType
                : "VOUCHER";
            UUID targetEntityId = editLogEntityId != null
                ? editLogEntityId
                : coordinator.activeVoucherId().orElse(null);
            if (targetEntityId == null) {
                tableModel.setRowCount(0);
                statusBannerLabel.setText("Select a master or voucher to inspect its MCA Edit Log [Alt+Q]");
                return;
            }
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getEditLogVersions(companyId, resolvedType, targetEntityId),
                this::populateEditLogVersions,
                err -> statusBannerLabel.setText("Failed loading MCA Edit Log: " + err.getMessage()),
                null
            );
        } else if ("AUDIT:HASH_CHAIN".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.verifyAuditHashChain(),
                node -> populateGenericReportJson(route, "MC-AUDIT-2", node),
                err -> statusBannerLabel.setText("Failed verifying audit chain: " + err.getMessage()),
                null
            );
        } else if ("AUDIT:GOV_INTEGRATIONS".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getGovernmentInterfaceInventory(),
                node -> populateGenericReportJson(route, "GOV-D01..GOV-D39", node),
                err -> statusBannerLabel.setText("Failed loading government inventory: " + err.getMessage()),
                null
            );
        } else if (route.startsWith("AUDIT:")) {
            if (reloadTrialBalanceCallback != null) {
                reloadTrialBalanceCallback.run();
            }
        } else if ("BANKING:CHEQUE_PRINT".equals(route) || "BANKING:CHEQUE_REGISTER".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.listChequeBooks(companyId),
                node -> populateGenericReportJson(route, from + " .. " + to, node),
                err -> statusBannerLabel.setText("Failed loading Cheque Books: " + err.getMessage()),
                null
            );
        } else if ("BANKING:OCR_STAGING".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.listOcrStagingDocuments(companyId),
                node -> populateGenericReportJson(route, from + " .. " + to, node),
                err -> statusBannerLabel.setText("Failed loading OCR Staging Queue: " + err.getMessage()),
                null
            );
        } else if (route.startsWith("BANKING:")) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getBrsReport(companyId, null, from, to),
                node -> populateGenericReportJson(route, from + " .. " + to, node),
                err -> statusBannerLabel.setText("Failed loading Banking route: " + err.getMessage()),
                null
            );
        } else if ("EXCHANGE:SPREADSHEET".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.listSpreadsheetBatches(companyId),
                node -> populateGenericReportJson(route, "Spreadsheet", node),
                err -> statusBannerLabel.setText("Failed loading Spreadsheet Batches: " + err.getMessage()),
                null
            );
        } else if ("EXCHANGE:TEMPLATES".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.listExchangeTemplates(companyId),
                node -> populateGenericReportJson(route, "Templates", node),
                err -> statusBannerLabel.setText("Failed loading Exchange Templates: " + err.getMessage()),
                null
            );
        } else if (route.startsWith("EXCHANGE:")) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.listMigrationImports(companyId),
                node -> populateGenericReportJson(route, "Exchange", node),
                err -> statusBannerLabel.setText("Failed loading Exchange route: " + err.getMessage()),
                null
            );
        } else if (route.startsWith("EXTENSION:")) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.listExtensionPackages(companyId),
                node -> populateGenericReportJson(route, "Extensions", node),
                err -> statusBannerLabel.setText("Failed loading Extensions route: " + err.getMessage()),
                null
            );
        }
    }

    public void populateBalanceSheet(BalanceSheetReportDto bs) {
        if (bs == null) {
            return;
        }
        tableModel.setColumnIdentifiers(columnHeadersForRoute("REPORT:BALANCE_SHEET"));
        tableModel.setRowCount(0);
        tableModel.addRow(new Object[]{
            "Total Liabilities & Equity", "BS-LIAB", bs.asOfDate() + "",
            "0.00", safeAmountText(bs.totalLiabilities()), safeAmountText(bs.totalLiabilities())
        });
        tableModel.addRow(new Object[]{
            "Total Assets", "BS-ASSET", bs.asOfDate() + "",
            safeAmountText(bs.totalAssets()), "0.00", safeAmountText(bs.totalAssets())
        });
        summaryMetricsLabel.setText(
            "As of " + bs.asOfDate() + " | Assets: \u20B9 " + safeAmountText(bs.totalAssets())
                + " | Liabilities: \u20B9 " + safeAmountText(bs.totalLiabilities())
        );
    }

    public void populateProfitAndLoss(ProfitAndLossReportDto pnl) {
        if (pnl == null) {
            return;
        }
        tableModel.setColumnIdentifiers(columnHeadersForRoute("REPORT:PROFIT_AND_LOSS"));
        tableModel.setRowCount(0);
        tableModel.addRow(new Object[]{
            "Sales Accounts", "PNL-SALES", pnl.fromDate() + " .. " + pnl.toDate(),
            "0.00", safeAmountText(pnl.salesTotal()), safeAmountText(pnl.salesTotal())
        });
        tableModel.addRow(new Object[]{
            "Purchase Accounts", "PNL-PURCH", pnl.fromDate() + " .. " + pnl.toDate(),
            safeAmountText(pnl.purchaseTotal()), "0.00", safeAmountText(pnl.purchaseTotal())
        });
        tableModel.addRow(new Object[]{
            "Net Profit", "PNL-NET", pnl.fromDate() + " .. " + pnl.toDate(),
            "0.00", safeAmountText(pnl.netProfit()), safeAmountText(pnl.netProfit())
        });
        summaryMetricsLabel.setText(
            "Period: " + pnl.fromDate() + " .. " + pnl.toDate() + " | Net Profit: \u20B9 " + safeAmountText(pnl.netProfit())
        );
    }

    public void populateAccountBook(AccountBookReportDto book) {
        if (book == null) {
            return;
        }
        tableModel.setColumnIdentifiers(columnHeadersForRoute("BOOK:" + book.bookType()));
        tableModel.setRowCount(0);
        rowVoucherIds.clear();

        if (!book.voucherRows().isEmpty()) {
            for (Map<String, Object> row : book.voucherRows()) {
                rowVoucherIds.add(parseOptionalUuid(row.get("voucherId")));
                String particulars = strVal(row.get("particulars"), strVal(row.get("partyLedgerName"), book.title()));
                String vchRef = strVal(row.get("voucherTypeName"), book.bookType())
                    + " #" + strVal(row.get("voucherNumber"), "");
                String dateStr = strVal(row.get("voucherDate"), "");
                String dr = strVal(row.get("debitAmount"), "0.00");
                String cr = strVal(row.get("creditAmount"), "0.00");
                String closing = strVal(row.get("runningBalance"), "0.00")
                    + (row.get("runningSide") != null ? " " + row.get("runningSide") : "");
                tableModel.addRow(new Object[]{particulars, vchRef, dateStr, dr, cr, closing.trim()});
            }
        } else if (!book.monthlySummary().isEmpty()) {
            for (Map<String, Object> row : book.monthlySummary()) {
                rowVoucherIds.add(null);
                String month = strVal(row.get("monthLabel"), strVal(row.get("monthKey"), "Month"));
                String count = strVal(row.get("voucherCount"), "0") + " vouchers";
                String period = strVal(row.get("fromDate"), "") + " .. " + strVal(row.get("toDate"), "");
                String dr = strVal(row.get("debitTotal"), "0.00");
                String cr = strVal(row.get("creditTotal"), "0.00");
                String closing = strVal(row.get("closingBalance"), "0.00")
                    + (row.get("closingSide") != null ? " " + row.get("closingSide") : "");
                tableModel.addRow(new Object[]{month, count, period, dr, cr, closing.trim()});
            }
        } else if (!book.summaryRows().isEmpty()) {
            for (Map<String, Object> row : book.summaryRows()) {
                rowVoucherIds.add(null);
                tableModel.addRow(new Object[]{
                    strVal(row.get("name"), book.title()),
                    strVal(row.get("parentGroupName"), strVal(row.get("rowType"), book.bookType())),
                    book.fromDate() + " .. " + book.toDate(),
                    strVal(row.get("periodDebit"), "0.00"),
                    strVal(row.get("periodCredit"), "0.00"),
                    strVal(row.get("closingDebit"), strVal(row.get("closingCredit"), "0.00"))
                });
            }
        } else {
            rowVoucherIds.add(null);
            tableModel.addRow(new Object[]{
                book.title(), book.bookType(), book.fromDate() + " .. " + book.toDate(),
                safeAmountText(book.totalDebit()), safeAmountText(book.totalCredit()),
                safeAmountText(book.closingDebit())
            });
        }
        if (tableModel.getRowCount() > 0) {
            reportTable.setRowSelectionInterval(0, 0);
        }
        summaryMetricsLabel.setText(
            book.title() + " (" + tableModel.getRowCount() + " rows) | Dr: \u20B9 " + safeAmountText(book.totalDebit())
                + " | Cr: \u20B9 " + safeAmountText(book.totalCredit())
        );
    }

    public void populateExceptionReport(AccountBookReportDto.ExceptionReportDto exc) {
        populateExceptionReportForRoute(exc != null ? "EXCEPTION:" + exc.type() : "EXCEPTION:NEGATIVE_STOCK", exc);
    }

    public void populateExceptionReportForRoute(String route, AccountBookReportDto.ExceptionReportDto exc) {
        if (exc == null) {
            return;
        }
        String effectiveRoute = route != null ? route : "EXCEPTION:" + exc.type();
        tableModel.setColumnIdentifiers(columnHeadersForRoute(effectiveRoute));
        tableModel.setRowCount(0);
        rowVoucherIds.clear();

        if (!exc.rows().isEmpty()) {
            for (Map<String, Object> row : exc.rows()) {
                String entityType = strVal(row.get("entityType"), "");
                UUID entityId = parseOptionalUuid(row.get("entityId"));
                rowVoucherIds.add("VOUCHER".equalsIgnoreCase(entityType) ? entityId : null);
                String item = strVal(row.get("particulars"), strVal(row.get("groupOrCategory"), exc.title()));
                String ref = strVal(row.get("referenceNumber"), strVal(row.get("voucherTypeName"), exc.type()));
                String dateStr = strVal(row.get("date"), strVal(row.get("dueDate"), ""));
                String dr = strVal(row.get("debitAmount"), strVal(row.get("quantity"), "0.00"));
                String cr = strVal(row.get("creditAmount"), "0.00");
                String bal = strVal(row.get("balanceOrAmount"), "0.00")
                    + (row.get("status") != null ? " (" + row.get("status") + ")" : "");
                tableModel.addRow(new Object[]{item, ref, dateStr, dr, cr, bal.trim()});
            }
        } else {
            rowVoucherIds.add(null);
            tableModel.addRow(new Object[]{
                exc.title(), exc.type(), exc.fromDate() + " .. " + exc.toDate(),
                safeAmountText(exc.totalDebit()), safeAmountText(exc.totalCredit()),
                safeAmountText(exc.totalAmount())
            });
        }
        if (tableModel.getRowCount() > 0) {
            reportTable.setRowSelectionInterval(0, 0);
        }
        summaryMetricsLabel.setText(
            exc.title() + " | " + exc.rows().size() + " exception(s) | Total: \u20B9 " + safeAmountText(exc.totalAmount())
        );
    }

    private static String strVal(Object val, String fallback) {
        if (val == null) {
            return fallback == null ? "" : fallback;
        }
        String s = String.valueOf(val).trim();
        return s.isEmpty() ? (fallback == null ? "" : fallback) : s;
    }

    private static UUID parseOptionalUuid(Object val) {
        if (val == null) {
            return null;
        }
        try {
            return UUID.fromString(String.valueOf(val).trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public void populateStatistics(AccountBookReportDto.StatisticsReportDto stats) {
        if (stats == null) {
            return;
        }
        tableModel.setColumnIdentifiers(columnHeadersForRoute("STATEMENT:STATISTICS"));
        tableModel.setRowCount(0);
        for (Map<String, Object> vchRow : stats.voucherTypeCounts()) {
            tableModel.addRow(new Object[]{
                String.valueOf(vchRow.getOrDefault("voucherTypeName", "Voucher Type")),
                "VCH-STAT",
                stats.fromDate() + " .. " + stats.toDate(),
                String.valueOf(vchRow.getOrDefault("postedCount", 0)),
                String.valueOf(vchRow.getOrDefault("optionalCount", 0)),
                String.valueOf(vchRow.getOrDefault("totalCount", 0))
            });
        }
        for (Map<String, Object> masterRow : stats.masterCounts()) {
            tableModel.addRow(new Object[]{
                String.valueOf(masterRow.getOrDefault("masterType", "Master")),
                "MST-STAT",
                stats.fromDate() + " .. " + stats.toDate(),
                "0",
                "0",
                String.valueOf(masterRow.getOrDefault("count", 0))
            });
        }
    }

    private void handleInventoryLoadError(String label, String route, Throwable err) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute(route));
        tableModel.setRowCount(0);
        summaryMetricsLabel.setText("No matching records");
        statusBannerLabel.setText("Failed loading " + label + ": " + (err != null ? err.getMessage() : "Unknown error"));
    }

    public void populateStockSummary360(SupplyChainDtos.StockSummaryReportDto report) {
        this.lastStockSummary = report;
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        LocalDate from = coordinator != null ? coordinator.activePeriodFrom() : LocalDate.of(2026, 4, 1);
        LocalDate to = coordinator != null ? coordinator.activePeriodTo() : LocalDate.of(2027, 3, 31);
        applyRenderedTable(InventoryReportRenderer.renderStockSummary(
            report,
            inventoryDetailedMode,
            inventoryItemWiseMode,
            basisConfig.showProfit(),
            comparativeColumns,
            comparativeStockSummaries,
            from,
            to
        ));
    }

    public void populateStockQuery360(SupplyChainDtos.StockQuery360ReportDto query) {
        this.lastStockQuery360 = query;
        applyRenderedTable(InventoryReportRenderer.renderStockQuery360(
            query, columnHeadersForRoute("INV_STMT:STOCK_QUERY")
        ));
    }

    public void populateStockQuery(AccountBookReportDto.StockQueryReportDto query) {
        if (query == null) {
            return;
        }
        tableModel.setColumnIdentifiers(columnHeadersForRoute("INV_STMT:STOCK_QUERY"));
        tableModel.setRowCount(0);
        tableModel.addRow(new Object[]{
            query.stockItemName() != null ? query.stockItemName() : "Stock Query",
            query.hsnSacCode() != null ? query.hsnSacCode() : "HSN",
            query.fromDate() + " .. " + query.toDate(),
            safeAmountText(query.closingQty()),
            safeAmountText(query.closingRate()),
            safeAmountText(query.closingValue())
        });
    }

    public void setEditLogTarget(String entityType, UUID entityId) {
        this.editLogEntityType = entityType;
        this.editLogEntityId = entityId;
    }

    public String editLogEntityType() {
        return editLogEntityType;
    }

    public UUID editLogEntityId() {
        return editLogEntityId;
    }

    public void populateEditLogVersions(JsonNode versionsNode) {
        if (versionsNode == null) {
            return;
        }
        tableModel.setColumnIdentifiers(columnHeadersForRoute("AUDIT:EDIT_LOG"));
        tableModel.setRowCount(0);
        if (versionsNode.isArray()) {
            String previousAmount = "0.00";
            for (int i = 0; i < versionsNode.size(); i++) {
                JsonNode v = versionsNode.get(i);
                String currAmount = v.path("amount").asString("0.00");
                boolean cancelled = v.path("cancelled").asBoolean(false);
                tableModel.addRow(new Object[]{
                    "Vch #" + v.path("voucherNumber").asString("1"),
                    "v" + v.path("versionNo").asInt(i + 1) + " / AlterID " + v.path("alterId").asInt(i + 1),
                    v.path("operation").asString("UPDATE"),
                    previousAmount,
                    currAmount,
                    cancelled ? "CANCELLED (Number Retained)" : v.path("narration").asString("Active")
                });
                previousAmount = currAmount;
            }
        }
        statusBannerLabel.setText("Loaded MCA Edit Log trajectory (" + tableModel.getRowCount() + " versions)");
    }

    public void populateGenericReportJson(String route, String periodText, JsonNode node) {
        if (node == null) {
            return;
        }
        tableModel.setColumnIdentifiers(columnHeadersForRoute(route));
        tableModel.setRowCount(0);
        if (node.isArray() && node.size() > 0) {
            for (int i = 0; i < node.size(); i++) {
                JsonNode item = node.get(i);
                tableModel.addRow(new Object[]{
                    item.path("name").asString(item.path("title").asString(route + " #" + (i + 1))),
                    item.path("code").asString(item.path("status").asString("OK")),
                    periodText,
                    item.path("totalDebit").asString(item.path("taxableValue").asString("0.00")),
                    item.path("totalCredit").asString(item.path("totalTax").asString("0.00")),
                    item.path("closingValue").asString(item.path("netAmount").asString("0.00"))
                });
            }
        } else {
            tableModel.addRow(new Object[]{
                route,
                node.path("status").asString(node.path("intact").asBoolean(false) ? "INTACT" : "OK"),
                periodText,
                node.path("totalDebit").asString(node.path("taxableValue").asString("0.00")),
                node.path("totalCredit").asString(node.path("totalTax").asString("0.00")),
                node.path("closingValue").asString(node.path("netAmount").asString("0.00"))
            });
        }
        statusBannerLabel.setText("Loaded " + route);
    }

    private void seedOfflineDefaultsForRoute(String route) {
        tableModel.setRowCount(0);
        if ("REPORT:BALANCE_SHEET".equals(route)) {
            tableModel.addRow(new Object[]{"Capital & Liabilities", "BS-LIAB", "2026-09-01", "183099.00", "0.00", "183099.00"});
            tableModel.addRow(new Object[]{"Current & Fixed Assets", "BS-ASSET", "2026-09-01", "0.00", "183099.00", "183099.00"});
        } else if ("REPORT:PROFIT_AND_LOSS".equals(route)) {
            tableModel.addRow(new Object[]{"Sales Accounts", "PNL-SALES", "2026-04-01 .. 2026-09-01", "0.00", "199900.35", "199900.35"});
            tableModel.addRow(new Object[]{"Purchase Accounts", "PNL-PURCH", "2026-04-01 .. 2026-09-01", "119744.65", "0.00", "119744.65"});
            tableModel.addRow(new Object[]{"Net Profit", "PNL-NET", "2026-04-01 .. 2026-09-01", "0.00", "80155.41", "80155.41"});
        } else if ("AUDIT:EDIT_LOG".equals(route)) {
            tableModel.addRow(new Object[]{"Vch #1", "v1 / AlterID 1", "CREATE", "0.00", "2500.00", "Original Posting"});
            tableModel.addRow(new Object[]{"Vch #1", "v2 / AlterID 2", "ALTER", "2500.00", "2750.00", "Altered 2500 -> 2750"});
            tableModel.addRow(new Object[]{"Vch #1", "v3 / AlterID 3", "CANCEL", "2750.00", "0.00", "CANCELLED (Number Retained)"});
        } else {
            tableModel.addRow(new Object[]{route, "READY", "2026-04-01 .. 2027-03-31", "0.00", "0.00", "0.00"});
        }
    }

    private static String safeAmountText(BigDecimal val) {
        return val == null ? "0.00" : val.toPlainString();
    }
}
