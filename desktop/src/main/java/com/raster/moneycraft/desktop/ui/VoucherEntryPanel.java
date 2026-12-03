package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.BankAllocationDto;
import com.raster.moneycraft.desktop.client.dto.BatchAllocationDto;
import com.raster.moneycraft.desktop.client.dto.BillAllocationDto;
import com.raster.moneycraft.desktop.client.dto.CostAllocationDto;
import com.raster.moneycraft.desktop.client.dto.GstComputePreviewDto;
import com.raster.moneycraft.desktop.client.dto.LedgerDto;
import com.raster.moneycraft.desktop.client.dto.MasterDtos;
import com.raster.moneycraft.desktop.client.dto.NextVoucherNumberDto;
import com.raster.moneycraft.desktop.client.dto.SupplyChainDtos;
import com.raster.moneycraft.desktop.client.dto.UpsertVoucherCommand;
import com.raster.moneycraft.desktop.client.dto.VoucherDto;
import com.raster.moneycraft.desktop.client.dto.VoucherInventoryLineDto;
import com.raster.moneycraft.desktop.client.dto.VoucherLineCommand;
import com.raster.moneycraft.desktop.client.dto.VoucherLineDto;
import com.raster.moneycraft.desktop.keyboard.StateTokenRole;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.DefaultCellEditor;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.TableModelEvent;
import javax.swing.table.DefaultTableModel;

/**
 * Complete, modular, keyboard-first Java 25 Swing Voucher Entry canvas covering all 24 predefined
 * and custom voucher types, dynamic mode canvases ({@code SINGLE_ENTRY}, {@code DOUBLE_ENTRY},
 * {@code ITEM_INVOICE}, {@code ACCOUNTING_INVOICE}, {@code AS_VOUCHER}, {@code STOCK_JOURNAL},
 * {@code MANUFACTURING_JOURNAL}), all 4 conditional sub-allocation attachments, live GST Tax
 * Analysis / Autofill, and exact {@link BigDecimal} arithmetic ({@code GAP-W3-SWG-001..005},
 * {@code GAP-W3-SWG-010}).
 */
public final class VoucherEntryPanel extends JPanel {

    public static final String MODE_SINGLE_ENTRY = "SINGLE_ENTRY";
    public static final String MODE_DOUBLE_ENTRY = "DOUBLE_ENTRY";
    public static final String MODE_ITEM_INVOICE = "ITEM_INVOICE";
    public static final String MODE_ACCOUNTING_INVOICE = "ACCOUNTING_INVOICE";
    public static final String MODE_AS_VOUCHER = "AS_VOUCHER";
    public static final String MODE_STOCK_JOURNAL = "STOCK_JOURNAL";
    public static final String MODE_MANUFACTURING_JOURNAL = "MANUFACTURING_JOURNAL";
    public static final String MODE_PHYSICAL_STOCK = "PHYSICAL_STOCK";

    public static final Set<String> OUTWARD_STOCK_CATEGORIES = Set.of(
        "SALES", "DEBIT_NOTE", "DELIVERY_NOTE", "REJECTION_OUT", "REJECTIONS_OUT",
        "MATERIAL_OUT", "SALES_ORDER", "JOB_WORK_OUT_ORDER"
    );
    public static final Set<String> INWARD_STOCK_CATEGORIES = Set.of(
        "PURCHASE", "CREDIT_NOTE", "RECEIPT_NOTE", "REJECTION_IN", "REJECTIONS_IN",
        "MATERIAL_IN", "PURCHASE_ORDER", "JOB_WORK_IN_ORDER"
    );

    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final String CARD_SINGLE = "SINGLE_ENTRY";
    private static final String CARD_DOUBLE = "DOUBLE_ENTRY";
    private static final String CARD_ITEM = "ITEM_INVOICE";
    private static final String CARD_ACCOUNTING = "ACCOUNTING_INVOICE";
    private static final String CARD_STOCK = "STOCK_JOURNAL";
    private static final String CARD_PHYSICAL_STOCK = "PHYSICAL_STOCK";

    public enum FocusedGrid {
        SINGLE_PARTICULARS,
        DOUBLE_LINES,
        ITEM_LINES,
        ADDITIONAL_TAX_LINES,
        ACCOUNTING_SERVICE_LINES,
        STOCK_SOURCE,
        STOCK_DEST,
        MFG_CO_PRODUCTS,
        MFG_ADDITIONAL_COSTS,
        PHYSICAL_STOCK_LINES
    }

    public record VoucherTypeSpec(
        String name,
        String category,
        String groupLabel,
        String defaultMode,
        List<String> allowedModes,
        String defaultPostingNature,
        boolean invoiceHeader,
        boolean supplierInvoiceHeader
    ) {
    }

    private static final Map<String, VoucherTypeSpec> PREDEFINED_SPECS = buildPredefinedSpecs();

    private final BrandSwingTheme theme;
    private final JLabel activeVoucherTypeLabel;
    private final JLabel activeVoucherModeLabel;
    private final JLabel optionalBadgeLabel;
    private final JLabel postDatedBadgeLabel;
    private final JLabel insertBeforeBadgeLabel;
    private final JLabel approvalPolicyBadgeLabel;
    private final JLabel totalsFooterLabel;
    private final JLabel singleAccountBalanceLabel;
    private final JLabel partyBalanceLabel;

    // Shared / legacy-compatible fields exposed to MoneyCraftDesktopFrame & tests
    private final JTextField voucherDateField;
    private final JTextField voucherNumberField;
    private final StrictMasterComboBox voucherLedgerCombo;
    private final JTextField voucherLedgerField;
    private final JTextField voucherDebitField;
    private final JTextField voucherCreditField;
    private final JTextField voucherNarrationField;
    private final JTextField barcodeCaptureField;
    private final JLabel scaleWeightStatusLabel;
    private final DefaultTableModel legacyVoucherLinesTableModel;

    // Commercial / GST / Party / Account / Manufacturing Header fields
    private final JPanel commercialHeaderPanel;
    private final StrictMasterComboBox partyLedgerCombo;
    private final StrictMasterComboBox salesPurchaseLedgerCombo;
    private final JTextField supplierInvoiceNoField;
    private final JTextField supplierInvoiceDateField;
    private final JComboBox<String> companyGstinCombo;
    private final JTextField placeOfSupplyField;
    private final JCheckBox reverseChargeCheckBox;
    private final JCheckBox overrideCreditLimitCheckBox;
    private final JComboBox<String> priceLevelCombo;

    // Mode canvases
    private final CardLayout modeCardLayout = new CardLayout();
    private final JPanel modeCardHost = new JPanel(modeCardLayout);

    // 1. SINGLE_ENTRY canvas
    private final StrictMasterComboBox singleAccountCombo;
    private final DefaultTableModel singleEntryTableModel;
    private final JTable singleEntryTable;

    // 2. DOUBLE_ENTRY / AS_VOUCHER canvas
    private final DefaultTableModel doubleEntryTableModel;
    private final JTable doubleEntryTable;

    // 3. ITEM_INVOICE canvas (Item grid + Additional/Tax ledger grid + O2C/P2P Order/Tracking linkage)
    private final DefaultTableModel itemGridTableModel;
    private final JTable itemGridTable;
    private final JCheckBox allowOverFulfillmentCheckBox;
    private final DefaultTableModel additionalTaxTableModel;
    private final JTable additionalTaxTable;

    // 4. ACCOUNTING_INVOICE canvas
    private final DefaultTableModel accountingServiceTableModel;
    private final JTable accountingServiceTable;

    // 5. STOCK_JOURNAL / MANUFACTURING_JOURNAL canvas
    private final JPanel manufacturingHeaderPanel;
    private final StrictMasterComboBox finishedProductCombo;
    private final JComboBox<String> bomCombo;
    private final JComboBox<String> targetGodownCombo;
    private final JTextField mfgQtyField;
    private final JLabel mfgCostSummaryLabel;
    private final DefaultTableModel stockSourceTableModel;
    private final JTable stockSourceTable;
    private final DefaultTableModel stockDestTableModel;
    private final JTable stockDestTable;
    private final DefaultTableModel mfgCoProductsTableModel;
    private final JTable mfgCoProductsTable;
    private final DefaultTableModel mfgAdditionalCostsTableModel;
    private final JTable mfgAdditionalCostsTable;
    private final JPanel mfgSubTablesPanel;
    private final List<MasterDtos.BomDto> filteredBoms = new ArrayList<>();
    private final List<MasterDtos.GodownDto> storageGodownChoices = new ArrayList<>();

    // 6. PHYSICAL_STOCK verification canvas (Ctrl+F7, GAP-W4-SWG-004)
    private final DefaultTableModel physicalStockTableModel;
    private final JTable physicalStockTable;
    private final JLabel physicalStockSummaryLabel;

    // Master caches hydrated from server
    private final List<MasterDtos.VoucherTypeDto> loadedVoucherTypes = new ArrayList<>();
    private final List<LedgerDto> loadedLedgers = new ArrayList<>();
    private final Map<UUID, LedgerDto> ledgerById = new LinkedHashMap<>();
    private final Map<String, LedgerDto> ledgerByNameLower = new LinkedHashMap<>();
    private final List<MasterDtos.StockItemDto> loadedStockItems = new ArrayList<>();
    private final Map<UUID, MasterDtos.StockItemDto> stockItemById = new LinkedHashMap<>();
    private final Map<String, MasterDtos.StockItemDto> stockItemByNameLower = new LinkedHashMap<>();
    private final List<MasterDtos.GodownDto> loadedGodowns = new ArrayList<>();
    private final List<MasterDtos.CostCategoryDto> loadedCostCategories = new ArrayList<>();
    private final List<MasterDtos.CostCentreDto> loadedCostCentres = new ArrayList<>();
    private final List<MasterDtos.GstRegistrationDto> loadedGstRegistrations = new ArrayList<>();
    private final List<MasterDtos.PriceListDto> loadedPriceLists = new ArrayList<>();
    private final List<MasterDtos.BomDto> loadedBoms = new ArrayList<>();

    // Per-row sub-allocation & supply-chain linkage storage
    private final Map<Integer, List<BillAllocationDto>> billAllocationsByRow = new LinkedHashMap<>();
    private final Map<Integer, List<CostAllocationDto>> costAllocationsByRow = new LinkedHashMap<>();
    private final Map<Integer, List<BankAllocationDto>> bankAllocationsByRow = new LinkedHashMap<>();
    private final Map<Integer, List<BatchAllocationDto>> batchAllocationsByItemRow = new LinkedHashMap<>();
    private final Map<Integer, UUID> linkedInwardAllocIdByItemRow = new LinkedHashMap<>();
    private final Map<Integer, Boolean> allowOverFulfillmentByItemRow = new LinkedHashMap<>();
    private List<BankAllocationDto> singleHeaderBankAllocations = List.of();
    private List<BillAllocationDto> partyBillAllocations = List.of();

    // Active voucher state
    private MasterDtos.VoucherTypeDto activeVoucherTypeDto;
    private String activeVoucherTypeName = "Sales";
    private String activeVoucherCategory = "SALES";
    private String activeMode = MODE_ITEM_INVOICE;
    private boolean optionalFlag;
    private boolean postDatedFlag;
    private UUID loadedVoucherId;
    private Long loadedVersionNo;
    private String loadedEtag;
    private UUID insertBeforeVoucherId;
    private FocusedGrid activeFocusedGrid = FocusedGrid.DOUBLE_LINES;
    private boolean updatingGrid;
    private Runnable onDirtyCallback;

    // Action callbacks wired by MoneyCraftDesktopFrame
    private Runnable onSaveDraftAction;
    private Runnable onAcceptPostAction;
    private Runnable onApproveAction;
    private Runnable onTaxAnalysisAction;
    private Runnable onAutofillAction;
    private Runnable onLookupLedgerAction;
    private Runnable onRequestOpenOrderPicker;
    private Runnable onRequestBomPreview;
    private Runnable onRequestPhysicalStockPreview;
    private Consumer<Integer> onRequestBillWiseDialog;
    private Consumer<Integer> onRequestCostCentreDialog;
    private Consumer<Integer> onRequestBankAllocDialog;
    private Consumer<Integer> onRequestGodownBatchDialog;

    public VoucherEntryPanel(
        BrandSwingTheme theme,
        JLabel activeVoucherTypeLabel,
        JLabel activeVoucherModeLabel,
        JTextField voucherNumberField,
        StrictMasterComboBox voucherLedgerCombo,
        JTextField voucherDebitField,
        JTextField voucherCreditField,
        JTextField voucherNarrationField,
        JTextField barcodeCaptureField,
        JLabel scaleWeightStatusLabel,
        DefaultTableModel legacyVoucherLinesTableModel
    ) {
        super(new BorderLayout(8, 8));
        this.theme = Objects.requireNonNull(theme, "theme must not be null");
        this.activeVoucherTypeLabel = Objects.requireNonNull(activeVoucherTypeLabel);
        this.activeVoucherModeLabel = Objects.requireNonNull(activeVoucherModeLabel);
        this.voucherNumberField = Objects.requireNonNull(voucherNumberField);
        this.voucherLedgerCombo = Objects.requireNonNull(voucherLedgerCombo);
        this.voucherLedgerField = voucherLedgerCombo.editorField();
        this.voucherDebitField = Objects.requireNonNull(voucherDebitField);
        this.voucherCreditField = Objects.requireNonNull(voucherCreditField);
        this.voucherNarrationField = Objects.requireNonNull(voucherNarrationField);
        this.barcodeCaptureField = Objects.requireNonNull(barcodeCaptureField);
        this.scaleWeightStatusLabel = Objects.requireNonNull(scaleWeightStatusLabel);
        this.legacyVoucherLinesTableModel = Objects.requireNonNull(legacyVoucherLinesTableModel);

        setBackground(BrandSwingTheme.WHITE);
        setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

        this.voucherDateField = new JTextField(LocalDate.of(2026, 4, 15).toString(), 10);
        this.voucherDateField.setFont(theme.identifierMonoFont(13));

        this.optionalBadgeLabel = createFlagBadge("OPTIONAL", BrandSwingTheme.WARNING);
        this.optionalBadgeLabel.setVisible(false);
        this.postDatedBadgeLabel = createFlagBadge("POST-DATED", BrandSwingTheme.WARNING);
        this.postDatedBadgeLabel.setVisible(false);
        this.insertBeforeBadgeLabel = createFlagBadge("INSERT MODE", BrandSwingTheme.FOLD);
        this.insertBeforeBadgeLabel.setVisible(false);
        this.approvalPolicyBadgeLabel = createFlagBadge("SINGLE_STEP", BrandSwingTheme.INK);

        this.totalsFooterLabel = new JLabel("Dr: \u20B9 0.00 | Cr: \u20B9 0.00 | Diff: \u20B9 0.00");
        this.totalsFooterLabel.setFont(theme.amountFont(13));
        this.totalsFooterLabel.setForeground(BrandSwingTheme.INK);

        this.singleAccountBalanceLabel = new JLabel("Cur Bal: \u20B9 0.00 Dr");
        this.singleAccountBalanceLabel.setFont(theme.amountFont(12));
        this.singleAccountBalanceLabel.setForeground(BrandSwingTheme.FOLD);

        this.partyBalanceLabel = new JLabel("Cur Bal: \u20B9 0.00 Dr");
        this.partyBalanceLabel.setFont(theme.amountFont(12));
        this.partyBalanceLabel.setForeground(BrandSwingTheme.FOLD);

        // Build top header
        JPanel headerTop = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        headerTop.setBackground(BrandSwingTheme.WHITE);
        headerTop.add(activeVoucherTypeLabel);
        headerTop.add(activeVoucherModeLabel);
        headerTop.add(new JLabel("Date [F2]:"));
        headerTop.add(voucherDateField);
        headerTop.add(new JLabel("No.:"));
        headerTop.add(voucherNumberField);
        headerTop.add(approvalPolicyBadgeLabel);
        headerTop.add(optionalBadgeLabel);
        headerTop.add(postDatedBadgeLabel);
        headerTop.add(insertBeforeBadgeLabel);

        // Commercial / Party / GST Header
        this.partyLedgerCombo = new StrictMasterComboBox(theme, "Party Ledger", true);
        this.partyLedgerCombo.setAllowBlankWhenUnpopulated(true);
        this.partyLedgerCombo.setOnSelectionChanged(opt -> onPartyLedgerSelected(opt));

        this.salesPurchaseLedgerCombo = new StrictMasterComboBox(theme, "Sales/Purchase Ledger", true);
        this.salesPurchaseLedgerCombo.setAllowBlankWhenUnpopulated(true);

        this.supplierInvoiceNoField = new JTextField(12);
        this.supplierInvoiceNoField.setFont(theme.identifierMonoFont(12));
        this.supplierInvoiceDateField = new JTextField(10);
        this.supplierInvoiceDateField.setFont(theme.identifierMonoFont(12));

        this.companyGstinCombo = new JComboBox<>();
        this.companyGstinCombo.addItem("-- Default GSTIN --");
        this.placeOfSupplyField = new JTextField("33", 4);
        this.reverseChargeCheckBox = new JCheckBox("RCM", false);
        this.reverseChargeCheckBox.setBackground(BrandSwingTheme.PAPER);
        this.overrideCreditLimitCheckBox = new JCheckBox("Override Credit Limit", false);
        this.overrideCreditLimitCheckBox.setBackground(BrandSwingTheme.PAPER);
        this.priceLevelCombo = new JComboBox<>();
        this.priceLevelCombo.addItem("-- Standard Rate --");

        this.commercialHeaderPanel = new JPanel(new GridLayout(2, 6, 6, 4));
        this.commercialHeaderPanel.setBackground(BrandSwingTheme.PAPER);
        this.commercialHeaderPanel.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        commercialHeaderPanel.add(new JLabel("Party A/c Name:"));
        commercialHeaderPanel.add(partyLedgerCombo);
        commercialHeaderPanel.add(partyBalanceLabel);
        commercialHeaderPanel.add(new JLabel("Sales/Purchase A/c:"));
        commercialHeaderPanel.add(salesPurchaseLedgerCombo);
        commercialHeaderPanel.add(priceLevelCombo);
        commercialHeaderPanel.add(new JLabel("Supplier Inv No./Date:"));
        JPanel supPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        supPanel.setOpaque(false);
        supPanel.add(supplierInvoiceNoField);
        supPanel.add(supplierInvoiceDateField);
        commercialHeaderPanel.add(supPanel);
        commercialHeaderPanel.add(new JLabel("POS State / GSTIN:"));
        JPanel gstPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        gstPanel.setOpaque(false);
        gstPanel.add(placeOfSupplyField);
        gstPanel.add(companyGstinCombo);
        commercialHeaderPanel.add(gstPanel);
        commercialHeaderPanel.add(reverseChargeCheckBox);
        commercialHeaderPanel.add(overrideCreditLimitCheckBox);

        // Quick-entry / barcode / scale compat bar (preserves Wave 1/2 direct field accessors!)
        JPanel quickCompatStrip = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        quickCompatStrip.setBackground(BrandSwingTheme.WHITE);
        quickCompatStrip.add(new JLabel("Primary Ledger:"));
        quickCompatStrip.add(voucherLedgerCombo);
        quickCompatStrip.add(new JLabel("Dr (\u20B9):"));
        quickCompatStrip.add(voucherDebitField);
        quickCompatStrip.add(new JLabel("Cr (\u20B9):"));
        quickCompatStrip.add(voucherCreditField);
        quickCompatStrip.add(new JLabel("Barcode:"));
        quickCompatStrip.add(barcodeCaptureField);
        quickCompatStrip.add(scaleWeightStatusLabel);

        JPanel northComposite = new JPanel(new BorderLayout(4, 4));
        northComposite.setBackground(BrandSwingTheme.WHITE);
        northComposite.add(headerTop, BorderLayout.NORTH);
        northComposite.add(commercialHeaderPanel, BorderLayout.CENTER);
        northComposite.add(quickCompatStrip, BorderLayout.SOUTH);
        add(northComposite, BorderLayout.NORTH);

        // Build all 5 Mode Cards
        // Card 1: SINGLE_ENTRY
        this.singleAccountCombo = new StrictMasterComboBox(theme, "Cash / Bank Account", true);
        this.singleAccountCombo.setAllowBlankWhenUnpopulated(true);
        this.singleAccountCombo.setOnSelectionChanged(opt -> onSingleAccountSelected(opt));
        this.singleEntryTableModel = new DefaultTableModel(
            new Object[]{"Particulars", "Amount (\u20B9)", "Cur Bal", "Allocations", "Line Narration"},
            0
        );
        this.singleEntryTable = createGridTable(singleEntryTableModel, FocusedGrid.SINGLE_PARTICULARS);
        this.singleEntryTableModel.addTableModelListener(this::onSingleEntryTableChanged);
        modeCardHost.add(buildSingleEntryCard(), CARD_SINGLE);

        // Card 2: DOUBLE_ENTRY / AS_VOUCHER
        this.doubleEntryTableModel = new DefaultTableModel(
            new Object[]{"Dr/Cr", "Particulars", "Debit (\u20B9)", "Credit (\u20B9)", "Allocations", "Line Narration"},
            0
        );
        this.doubleEntryTable = createGridTable(doubleEntryTableModel, FocusedGrid.DOUBLE_LINES);
        this.doubleEntryTable.getColumnModel().getColumn(0).setCellEditor(
            new DefaultCellEditor(new JComboBox<>(new String[]{"DR", "CR"}))
        );
        this.doubleEntryTableModel.addTableModelListener(this::onDoubleEntryTableChanged);
        modeCardHost.add(buildDoubleEntryCard(), CARD_DOUBLE);

        // Card 3: ITEM_INVOICE (Item Grid + O2C/P2P Order/Tracking/Due On + Additional/Tax Ledgers)
        this.allowOverFulfillmentCheckBox = new JCheckBox("Allow Over-Fulfillment", false);
        this.allowOverFulfillmentCheckBox.setBackground(BrandSwingTheme.PAPER);
        this.itemGridTableModel = new DefaultTableModel(
            new Object[]{
                "Name of Item", "Godown / Batch", "Qty", "Rate (\u20B9)",
                "per (UOM)", "Disc %", "Disc Amt (\u20B9)", "Amount (\u20B9)", "HSN/SAC", "GST %",
                "Order No.", "Tracking No.", "Due On", "Declared MRP (\u20B9)"
            },
            0
        ) {
            @Override
            public boolean isCellEditable(int row, int column) {
                if (column == 4 && shouldSkipUomCellForItemRow(row)) {
                    return false;
                }
                return super.isCellEditable(row, column);
            }
        };
        this.itemGridTable = createItemInvoiceTable(itemGridTableModel);
        this.itemGridTableModel.addTableModelListener(this::onItemGridTableChanged);

        this.additionalTaxTableModel = new DefaultTableModel(
            new Object[]{"Additional / Tax Ledger", "Rate (%)", "Amount (\u20B9)", "Side", "GST Overridden"},
            0
        );
        this.additionalTaxTable = createGridTable(additionalTaxTableModel, FocusedGrid.ADDITIONAL_TAX_LINES);
        this.additionalTaxTable.getColumnModel().getColumn(3).setCellEditor(
            new DefaultCellEditor(new JComboBox<>(new String[]{"CR", "DR"}))
        );
        this.additionalTaxTableModel.addTableModelListener(this::onAdditionalTaxTableChanged);
        modeCardHost.add(buildItemInvoiceCard(), CARD_ITEM);

        // Card 4: ACCOUNTING_INVOICE
        this.accountingServiceTableModel = new DefaultTableModel(
            new Object[]{"Service / Accounting Ledger", "HSN/SAC", "Rate (%)", "Amount (\u20B9)", "Allocations"},
            0
        );
        this.accountingServiceTable = createGridTable(accountingServiceTableModel, FocusedGrid.ACCOUNTING_SERVICE_LINES);
        this.accountingServiceTableModel.addTableModelListener(e -> {
            if (!updatingGrid) {
                markDirty();
                recomputeRunningTotals();
            }
        });
        modeCardHost.add(buildAccountingInvoiceCard(), CARD_ACCOUNTING);

        // Card 5: STOCK_JOURNAL / MANUFACTURING_JOURNAL (GAP-W4-SWG-003)
        this.finishedProductCombo = new StrictMasterComboBox(theme, "Finished Product", true);
        this.finishedProductCombo.setAllowBlankWhenUnpopulated(true);
        this.finishedProductCombo.setOnSelectionChanged(opt -> onFinishedProductSelected(opt));
        this.bomCombo = new JComboBox<>();
        this.bomCombo.addItem("-- Select BOM --");
        this.targetGodownCombo = new JComboBox<>();
        this.targetGodownCombo.addItem("-- Target Storage Godown --");
        this.mfgQtyField = new JTextField("1.000", 8);
        this.mfgQtyField.setFont(theme.amountFont(13));
        this.mfgQtyField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    e.consume();
                    triggerBomPreview();
                }
            }
        });
        this.mfgCostSummaryLabel = new JLabel(
            "BOM Cost: Components \u20B9 0.00 | Addl \u20B9 0.00 | Scrap Credit \u20B9 0.00 | Effective Total \u20B9 0.00 | Unit Rate \u20B9 0.00"
        );
        this.mfgCostSummaryLabel.setFont(theme.amountFont(12));
        this.mfgCostSummaryLabel.setForeground(BrandSwingTheme.FOLD);
        this.manufacturingHeaderPanel = buildManufacturingHeader();
        this.stockSourceTableModel = new DefaultTableModel(
            new Object[]{"Source Item (Outward)", "Godown", "Batch", "Qty", "Rate (\u20B9)", "Amount (\u20B9)"},
            0
        );
        this.stockSourceTable = createGridTable(stockSourceTableModel, FocusedGrid.STOCK_SOURCE);
        this.stockSourceTableModel.addTableModelListener(this::onStockSourceChanged);
        this.stockDestTableModel = new DefaultTableModel(
            new Object[]{"Dest Item (Inward)", "Godown", "Batch", "Qty", "Rate (\u20B9)", "Amount (\u20B9)"},
            0
        );
        this.stockDestTable = createGridTable(stockDestTableModel, FocusedGrid.STOCK_DEST);
        this.stockDestTableModel.addTableModelListener(this::onStockDestChanged);
        this.mfgCoProductsTableModel = new DefaultTableModel(
            new Object[]{"Co-Product / By-Product / Scrap", "Type", "Godown", "Cost Alloc %", "Qty", "Rate (\u20B9)", "Amount (\u20B9)"},
            0
        );
        this.mfgCoProductsTable = createGridTable(mfgCoProductsTableModel, FocusedGrid.MFG_CO_PRODUCTS);
        this.mfgCoProductsTable.getColumnModel().getColumn(1).setCellEditor(
            new DefaultCellEditor(new JComboBox<>(new String[]{"CO_PRODUCT", "BY_PRODUCT", "SCRAP"}))
        );
        this.mfgCoProductsTableModel.addTableModelListener(this::onMfgCoProductsChanged);
        this.mfgAdditionalCostsTableModel = new DefaultTableModel(
            new Object[]{"Expense Ledger", "Description", "Basis", "Rate / Amount", "Computed (\u20B9)"},
            0
        );
        this.mfgAdditionalCostsTable = createGridTable(mfgAdditionalCostsTableModel, FocusedGrid.MFG_ADDITIONAL_COSTS);
        this.mfgAdditionalCostsTable.getColumnModel().getColumn(2).setCellEditor(
            new DefaultCellEditor(new JComboBox<>(new String[]{"PERCENTAGE", "FIXED_AMOUNT"}))
        );
        this.mfgAdditionalCostsTableModel.addTableModelListener(e -> {
            if (!updatingGrid) {
                markDirty();
                recomputeRunningTotals();
            }
        });
        this.mfgSubTablesPanel = buildManufacturingSubTablesPanel();
        this.mfgSubTablesPanel.setVisible(false);
        modeCardHost.add(buildStockJournalCard(), CARD_STOCK);

        // Card 6: PHYSICAL_STOCK verification canvas (Ctrl+F7, GAP-W4-SWG-004)
        this.physicalStockSummaryLabel = new JLabel(
            "Physical Stock Variance: Total Variance Qty 0.000 | Est. Variance Value \u20B9 0.00"
        );
        this.physicalStockSummaryLabel.setFont(theme.amountFont(12));
        this.physicalStockSummaryLabel.setForeground(BrandSwingTheme.FOLD);
        this.physicalStockTableModel = new DefaultTableModel(
            new Object[]{
                "Stock Item", "Godown", "Batch / Lot", "Book Qty (System)",
                "Physical Count (>= 0)", "Variance (+/-)", "Direction",
                "Val Rate (\u20B9)", "Variance Value (\u20B9)"
            },
            0
        ) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return column == 0 || column == 1 || column == 2 || column == 4;
            }
        };
        this.physicalStockTable = createGridTable(physicalStockTableModel, FocusedGrid.PHYSICAL_STOCK_LINES);
        this.physicalStockTableModel.addTableModelListener(this::onPhysicalStockTableChanged);
        modeCardHost.add(buildPhysicalStockCard(), CARD_PHYSICAL_STOCK);

        add(modeCardHost, BorderLayout.CENTER);

        // South: Narration + Totals + Actions + Sub-Allocation triggers
        JPanel southPanel = new JPanel(new BorderLayout(6, 4));
        southPanel.setBackground(BrandSwingTheme.WHITE);

        JPanel narrationRow = new JPanel(new BorderLayout(6, 0));
        narrationRow.setBackground(BrandSwingTheme.WHITE);
        narrationRow.add(new JLabel("Narration [Ctrl+R / Alt+R repeat]:"), BorderLayout.WEST);
        narrationRow.add(voucherNarrationField, BorderLayout.CENTER);
        narrationRow.add(totalsFooterLabel, BorderLayout.EAST);

        JPanel subAllocRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        subAllocRow.setBackground(BrandSwingTheme.PAPER);
        JButton billWiseBtn = theme.createStyledActionButton("Bill-Wise Details", StateTokenRole.ACTION_SECONDARY);
        billWiseBtn.addActionListener(e -> requestSubAllocation(onRequestBillWiseDialog));
        JButton batchBtn = theme.createStyledActionButton("Godown / Batch", StateTokenRole.ACTION_SECONDARY);
        batchBtn.addActionListener(e -> requestSubAllocation(onRequestGodownBatchDialog));
        JButton costBtn = theme.createStyledActionButton("Cost Centres", StateTokenRole.ACTION_SECONDARY);
        costBtn.addActionListener(e -> requestSubAllocation(onRequestCostCentreDialog));
        JButton bankBtn = theme.createStyledActionButton("Bank Allocations", StateTokenRole.ACTION_SECONDARY);
        bankBtn.addActionListener(e -> requestSubAllocation(onRequestBankAllocDialog));
        JButton delRowBtn = theme.createStyledActionButton("Delete Row [Ctrl+D]", StateTokenRole.ACTION_DANGER);
        delRowBtn.addActionListener(e -> deleteFocusedGridRow());
        subAllocRow.add(billWiseBtn);
        subAllocRow.add(batchBtn);
        subAllocRow.add(costBtn);
        subAllocRow.add(bankBtn);
        subAllocRow.add(delRowBtn);

        JPanel actionRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        actionRow.setBackground(BrandSwingTheme.WHITE);
        JButton lookupBtn = theme.createStyledActionButton("Lookup Ledger [Ctrl+Enter]", StateTokenRole.ACTION_SECONDARY);
        lookupBtn.addActionListener(e -> {
            if (onLookupLedgerAction != null) {
                onLookupLedgerAction.run();
            }
        });
        JButton taxAnalysisBtn = theme.createStyledActionButton("Tax Analysis [Ctrl+I]", StateTokenRole.ACTION_SECONDARY);
        taxAnalysisBtn.addActionListener(e -> {
            if (onTaxAnalysisAction != null) {
                onTaxAnalysisAction.run();
            }
        });
        JButton autofillBtn = theme.createStyledActionButton("GST Autofill [Ctrl+Alt+F]", StateTokenRole.ACTION_SECONDARY);
        autofillBtn.addActionListener(e -> {
            if (onAutofillAction != null) {
                onAutofillAction.run();
            }
        });
        JButton saveDraftBtn = theme.createStyledActionButton("Save Draft [Ctrl+S]", StateTokenRole.ACTION_SECONDARY);
        saveDraftBtn.addActionListener(e -> {
            if (onSaveDraftAction != null) {
                onSaveDraftAction.run();
            }
        });
        JButton approveBtn = theme.createStyledActionButton("Approve", StateTokenRole.ACTION_SECONDARY);
        approveBtn.addActionListener(e -> {
            if (onApproveAction != null) {
                onApproveAction.run();
            }
        });
        JButton acceptPostBtn = theme.createStyledActionButton("Accept / Post [Ctrl+A]", StateTokenRole.ACTION_PRIMARY);
        acceptPostBtn.addActionListener(e -> {
            if (onAcceptPostAction != null) {
                onAcceptPostAction.run();
            }
        });
        actionRow.add(lookupBtn);
        actionRow.add(taxAnalysisBtn);
        actionRow.add(autofillBtn);
        actionRow.add(saveDraftBtn);
        actionRow.add(approveBtn);
        actionRow.add(acceptPostBtn);

        JPanel bottomBar = new JPanel(new BorderLayout(4, 2));
        bottomBar.setBackground(BrandSwingTheme.WHITE);
        bottomBar.add(subAllocRow, BorderLayout.WEST);
        bottomBar.add(actionRow, BorderLayout.EAST);

        southPanel.add(narrationRow, BorderLayout.NORTH);
        southPanel.add(bottomBar, BorderLayout.SOUTH);
        add(southPanel, BorderLayout.SOUTH);

        switchCanvasForMode(MODE_ITEM_INVOICE);
    }

    // -------------------------------------------------------------------------
    // Callback wiring
    // -------------------------------------------------------------------------

    public void setOnDirtyCallback(Runnable cb) {
        this.onDirtyCallback = cb;
    }

    public void setOnSaveDraftAction(Runnable action) {
        this.onSaveDraftAction = action;
    }

    public void setOnAcceptPostAction(Runnable action) {
        this.onAcceptPostAction = action;
    }

    public void setOnApproveAction(Runnable action) {
        this.onApproveAction = action;
    }

    public void setOnTaxAnalysisAction(Runnable action) {
        this.onTaxAnalysisAction = action;
    }

    public void setOnAutofillAction(Runnable action) {
        this.onAutofillAction = action;
    }

    public void setOnLookupLedgerAction(Runnable action) {
        this.onLookupLedgerAction = action;
    }

    public void setOnRequestBillWiseDialog(Consumer<Integer> handler) {
        this.onRequestBillWiseDialog = handler;
    }

    public void setOnRequestCostCentreDialog(Consumer<Integer> handler) {
        this.onRequestCostCentreDialog = handler;
    }

    public void setOnRequestBankAllocDialog(Consumer<Integer> handler) {
        this.onRequestBankAllocDialog = handler;
    }

    public void setOnRequestGodownBatchDialog(Consumer<Integer> handler) {
        this.onRequestGodownBatchDialog = handler;
    }

    public void setOnRequestOpenOrderPicker(Runnable handler) {
        this.onRequestOpenOrderPicker = handler;
    }

    public void setOnRequestBomPreview(Runnable handler) {
        this.onRequestBomPreview = handler;
    }

    public void setOnRequestPhysicalStockPreview(Runnable handler) {
        this.onRequestPhysicalStockPreview = handler;
    }

    // -------------------------------------------------------------------------
    // Live Master Cache Hydration (GAP-W3-SWG-001, GAP-W3-SWG-010)
    // -------------------------------------------------------------------------

    public void setLoadedVoucherTypes(List<MasterDtos.VoucherTypeDto> types) {
        loadedVoucherTypes.clear();
        if (types != null) {
            loadedVoucherTypes.addAll(types);
        }
        resolveVoucherTypeDto(activeVoucherTypeName).ifPresent(dto -> {
            this.activeVoucherTypeDto = dto;
            applyVoucherTypePolicyUi(dto);
        });
    }

    public List<MasterDtos.VoucherTypeDto> loadedVoucherTypes() {
        return List.copyOf(loadedVoucherTypes);
    }

    public void setLoadedLedgers(List<LedgerDto> ledgers) {
        loadedLedgers.clear();
        ledgerById.clear();
        ledgerByNameLower.clear();
        List<StrictMasterComboBox.MasterOption> allOpts = new ArrayList<>();
        List<StrictMasterComboBox.MasterOption> cashBankOpts = new ArrayList<>();
        List<StrictMasterComboBox.MasterOption> salesPurchaseOpts = new ArrayList<>();
        if (ledgers != null) {
            for (LedgerDto l : ledgers) {
                loadedLedgers.add(l);
                if (l.id() != null) {
                    ledgerById.put(l.id(), l);
                }
                if (l.name() != null) {
                    ledgerByNameLower.put(l.name().trim().toLowerCase(Locale.ROOT), l);
                }
                StrictMasterComboBox.MasterOption opt = new StrictMasterComboBox.MasterOption(
                    l.id(),
                    l.name() != null ? l.name() : "",
                    l.aliasCode(),
                    l.groupName()
                );
                allOpts.add(opt);
                if (isCashOrBankLedger(l)) {
                    cashBankOpts.add(opt);
                }
                if (isSalesOrPurchaseLedger(l)) {
                    salesPurchaseOpts.add(opt);
                }
            }
        }
        voucherLedgerCombo.setOptions(allOpts);
        partyLedgerCombo.setOptions(allOpts);
        singleAccountCombo.setOptions(cashBankOpts.isEmpty() ? allOpts : cashBankOpts);
        salesPurchaseLedgerCombo.setOptions(salesPurchaseOpts.isEmpty() ? allOpts : salesPurchaseOpts);
    }

    public List<LedgerDto> loadedLedgers() {
        return List.copyOf(loadedLedgers);
    }

    public void setLoadedStockItems(List<MasterDtos.StockItemDto> items) {
        loadedStockItems.clear();
        stockItemById.clear();
        stockItemByNameLower.clear();
        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
        if (items != null) {
            for (MasterDtos.StockItemDto item : items) {
                loadedStockItems.add(item);
                if (item.id() != null) {
                    stockItemById.put(item.id(), item);
                }
                if (item.name() != null) {
                    stockItemByNameLower.put(item.name().trim().toLowerCase(Locale.ROOT), item);
                }
                opts.add(new StrictMasterComboBox.MasterOption(
                    item.id(),
                    item.name() != null ? item.name() : "",
                    item.aliasCode(),
                    item.baseUomSymbol()
                ));
            }
        }
        finishedProductCombo.setOptions(opts);
    }

    public List<MasterDtos.StockItemDto> loadedStockItems() {
        return List.copyOf(loadedStockItems);
    }

    public void setLoadedGodowns(List<MasterDtos.GodownDto> godowns) {
        loadedGodowns.clear();
        storageGodownChoices.clear();
        targetGodownCombo.removeAllItems();
        targetGodownCombo.addItem("-- Target Storage Godown --");
        if (godowns != null) {
            for (MasterDtos.GodownDto g : godowns) {
                loadedGodowns.add(g);
                if (g.allowStorageOfMaterials()) {
                    storageGodownChoices.add(g);
                    if (g.name() != null) {
                        targetGodownCombo.addItem(g.name());
                    }
                }
            }
            if (!storageGodownChoices.isEmpty()) {
                targetGodownCombo.setSelectedIndex(1);
            }
        }
        String[] storageNames = storageGodownChoices.stream()
            .map(MasterDtos.GodownDto::name)
            .filter(Objects::nonNull)
            .toArray(String[]::new);
        if (storageNames.length > 0) {
            stockSourceTable.getColumnModel().getColumn(1).setCellEditor(new DefaultCellEditor(new JComboBox<>(storageNames)));
            stockDestTable.getColumnModel().getColumn(1).setCellEditor(new DefaultCellEditor(new JComboBox<>(storageNames)));
            mfgCoProductsTable.getColumnModel().getColumn(2).setCellEditor(new DefaultCellEditor(new JComboBox<>(storageNames)));
            physicalStockTable.getColumnModel().getColumn(1).setCellEditor(new DefaultCellEditor(new JComboBox<>(storageNames)));
        }
    }

    public List<MasterDtos.GodownDto> loadedGodowns() {
        return List.copyOf(loadedGodowns);
    }

    public List<MasterDtos.GodownDto> storageGodowns() {
        return List.copyOf(storageGodownChoices);
    }

    public void setLoadedCostCategoriesAndCentres(
        List<MasterDtos.CostCategoryDto> categories,
        List<MasterDtos.CostCentreDto> centres
    ) {
        loadedCostCategories.clear();
        loadedCostCentres.clear();
        if (categories != null) {
            loadedCostCategories.addAll(categories);
        }
        if (centres != null) {
            loadedCostCentres.addAll(centres);
        }
    }

    public List<MasterDtos.CostCategoryDto> loadedCostCategories() {
        return List.copyOf(loadedCostCategories);
    }

    public List<MasterDtos.CostCentreDto> loadedCostCentres() {
        return List.copyOf(loadedCostCentres);
    }

    public void setLoadedGstRegistrations(List<MasterDtos.GstRegistrationDto> regs) {
        loadedGstRegistrations.clear();
        companyGstinCombo.removeAllItems();
        companyGstinCombo.addItem("-- Default GSTIN --");
        if (regs != null) {
            for (MasterDtos.GstRegistrationDto reg : regs) {
                loadedGstRegistrations.add(reg);
                companyGstinCombo.addItem(
                    (reg.stateCode() != null ? reg.stateCode() : "")
                        + " - " + (reg.gstin() != null ? reg.gstin() : reg.registrationName())
                );
            }
            if (!loadedGstRegistrations.isEmpty()) {
                companyGstinCombo.setSelectedIndex(1);
            }
        }
    }

    public List<MasterDtos.GstRegistrationDto> loadedGstRegistrations() {
        return List.copyOf(loadedGstRegistrations);
    }

    public void setLoadedPriceLists(List<MasterDtos.PriceListDto> lists) {
        loadedPriceLists.clear();
        priceLevelCombo.removeAllItems();
        priceLevelCombo.addItem("-- Standard Rate --");
        if (lists != null) {
            for (MasterDtos.PriceListDto pl : lists) {
                loadedPriceLists.add(pl);
                if (pl.priceLevelName() != null) {
                    priceLevelCombo.addItem(pl.priceLevelName());
                }
            }
        }
    }

    public void setLoadedBoms(List<MasterDtos.BomDto> boms) {
        loadedBoms.clear();
        if (boms != null) {
            loadedBoms.addAll(boms);
        }
        refreshBomComboForSelectedFinishedProduct();
    }

    public List<MasterDtos.BomDto> loadedBoms() {
        return List.copyOf(loadedBoms);
    }

    private void onFinishedProductSelected(StrictMasterComboBox.MasterOption opt) {
        refreshBomComboForSelectedFinishedProduct();
    }

    private void refreshBomComboForSelectedFinishedProduct() {
        UUID selectedFinishedId = finishedProductCombo.selectedId();
        filteredBoms.clear();
        bomCombo.removeAllItems();
        bomCombo.addItem("-- Select BOM --");
        for (MasterDtos.BomDto bom : loadedBoms) {
            if (!bom.active()) {
                continue;
            }
            if (selectedFinishedId != null && bom.stockItemId() != null && !selectedFinishedId.equals(bom.stockItemId())) {
                continue;
            }
            filteredBoms.add(bom);
            bomCombo.addItem(bom.bomName() + " (" + nonNull(bom.stockItemName()) + ")");
        }
        if (selectedFinishedId != null && !filteredBoms.isEmpty()) {
            bomCombo.setSelectedIndex(1);
        }
    }

    public Optional<MasterDtos.BomDto> selectedManufacturingBom() {
        int idx = bomCombo.getSelectedIndex();
        if (idx > 0 && idx - 1 < filteredBoms.size()) {
            return Optional.of(filteredBoms.get(idx - 1));
        }
        UUID finishedId = finishedProductCombo.selectedId();
        if (finishedId != null) {
            for (MasterDtos.BomDto bom : loadedBoms) {
                if (bom.active() && finishedId.equals(bom.stockItemId())) {
                    selectBomById(bom.id());
                    return Optional.of(bom);
                }
            }
        }
        return Optional.empty();
    }

    public UUID selectedTargetStorageGodownId() {
        int idx = targetGodownCombo.getSelectedIndex();
        if (idx > 0 && idx - 1 < storageGodownChoices.size()) {
            return storageGodownChoices.get(idx - 1).id();
        }
        return storageGodownChoices.isEmpty() ? null : storageGodownChoices.get(0).id();
    }

    public String selectedTargetStorageGodownName() {
        int idx = targetGodownCombo.getSelectedIndex();
        if (idx > 0 && idx - 1 < storageGodownChoices.size()) {
            return nonNull(storageGodownChoices.get(idx - 1).name());
        }
        return storageGodownChoices.isEmpty() ? "Main Location" : nonNull(storageGodownChoices.get(0).name());
    }

    public void triggerBomPreview() {
        if (onRequestBomPreview != null) {
            onRequestBomPreview.run();
        }
    }

    public void triggerPhysicalStockPreview() {
        if (onRequestPhysicalStockPreview != null) {
            onRequestPhysicalStockPreview.run();
        }
    }

    public void triggerOpenOrderPicker() {
        if (onRequestOpenOrderPicker != null) {
            onRequestOpenOrderPicker.run();
        }
    }

    // -------------------------------------------------------------------------
    // Voucher Type Selection, Mode Switching & Reset (GAP-W3-SWG-002, 003, 010)
    // -------------------------------------------------------------------------

    public boolean supportsVoucherTypeName(String voucherTypeName) {
        if (voucherTypeName == null || voucherTypeName.isBlank()) {
            return false;
        }
        return PREDEFINED_SPECS.containsKey(voucherTypeName.trim().toLowerCase(Locale.ROOT))
            || resolveVoucherTypeDto(voucherTypeName).isPresent();
    }

    public void applyVoucherType(String voucherTypeName, MasterDtos.VoucherTypeDto explicitDtoOrNull) {
        MasterDtos.VoucherTypeDto resolved = explicitDtoOrNull != null
            ? explicitDtoOrNull
            : resolveVoucherTypeDto(voucherTypeName).orElse(null);
        VoucherTypeSpec spec = resolveSpecFor(voucherTypeName, resolved);
        if (spec == null && resolved == null) {
            throw new IllegalArgumentException("Unknown voucher type: " + voucherTypeName);
        }
        this.activeVoucherTypeDto = resolved;
        this.activeVoucherTypeName = resolved != null && resolved.name() != null
            ? resolved.name()
            : (spec != null ? spec.name() : voucherTypeName);
        this.activeVoucherCategory = resolved != null && resolved.category() != null && !resolved.category().isBlank()
            ? resolved.category().trim().toUpperCase(Locale.ROOT)
            : (spec != null ? spec.category() : "JOURNAL");

        this.activeVoucherTypeLabel.setText(activeVoucherTypeName);
        if (resolved != null) {
            applyVoucherTypePolicyUi(resolved);
        } else {
            this.approvalPolicyBadgeLabel.setText("SINGLE_STEP");
            this.voucherNumberField.setEditable(true);
        }

        // Reset default entry mode & posting nature for newly selected type
        String defaultMode = resolveDefaultModeForActiveType(resolved, spec);
        switchCanvasForMode(defaultMode);
        this.optionalFlag = resolved != null && resolved.isOptionalByDefault();
        updateFlagBadges();
    }

    public void applyNextNumberPreview(NextVoucherNumberDto preview) {
        if (preview == null) {
            return;
        }
        String previewNo = preview.effectivePreviewNumber();
        if (!previewNo.isBlank() && loadedVoucherId == null) {
            voucherNumberField.setText(previewNo);
        }
        String method = preview.numberingMethod() == null ? "" : preview.numberingMethod().toUpperCase(Locale.ROOT);
        boolean editable = preview.manualRequired()
            || "MANUAL".equals(method)
            || "AUTOMATIC_MANUAL_OVERRIDE".equals(method)
            || "MULTI_USER_AUTO".equals(method);
        voucherNumberField.setEditable(editable);
    }

    public List<String> allowedModesForActiveType() {
        VoucherTypeSpec spec = resolveSpecFor(activeVoucherTypeName, activeVoucherTypeDto);
        if (spec != null && !spec.allowedModes().isEmpty()) {
            return spec.allowedModes();
        }
        return switch (activeVoucherCategory) {
            case "CONTRA", "PAYMENT", "RECEIPT" -> List.of(MODE_SINGLE_ENTRY, MODE_DOUBLE_ENTRY);
            case "SALES", "PURCHASE", "DEBIT_NOTE", "CREDIT_NOTE" ->
                List.of(MODE_ITEM_INVOICE, MODE_ACCOUNTING_INVOICE, MODE_AS_VOUCHER);
            case "STOCK_JOURNAL" -> List.of(MODE_STOCK_JOURNAL, MODE_MANUFACTURING_JOURNAL);
            case "PHYSICAL_STOCK" -> List.of(MODE_PHYSICAL_STOCK);
            case "JOURNAL" -> List.of(MODE_DOUBLE_ENTRY);
            default -> List.of(MODE_AS_VOUCHER);
        };
    }

    public String cycleEntryMode() {
        List<String> allowed = allowedModesForActiveType();
        if (allowed.isEmpty()) {
            return activeMode;
        }
        int idx = allowed.indexOf(activeMode);
        String next = allowed.get((idx + 1) % allowed.size());
        switchCanvasForMode(next);
        return next;
    }

    public void setEntryMode(String mode) {
        if (mode == null || mode.isBlank()) {
            return;
        }
        String normalized = mode.trim().toUpperCase(Locale.ROOT);
        if ("AS_VOUCHER".equals(normalized) && isCashBankType(activeVoucherCategory)) {
            normalized = MODE_DOUBLE_ENTRY;
        }
        switchCanvasForMode(normalized);
    }

    private void switchCanvasForMode(String mode) {
        String previousMode = this.activeMode;
        this.activeMode = mode;
        this.activeVoucherModeLabel.setText("Mode: " + mode);

        boolean showCommercial = (MODE_ITEM_INVOICE.equals(mode)
            || MODE_ACCOUNTING_INVOICE.equals(mode)
            || isInvoiceOrOrderCategory(activeVoucherCategory))
            && !MODE_PHYSICAL_STOCK.equals(mode);
        this.commercialHeaderPanel.setVisible(showCommercial);

        if (MODE_SINGLE_ENTRY.equals(mode)) {
            convertDoubleToSingleIfPopulated(previousMode);
            modeCardLayout.show(modeCardHost, CARD_SINGLE);
            this.activeFocusedGrid = FocusedGrid.SINGLE_PARTICULARS;
        } else if (MODE_PHYSICAL_STOCK.equals(mode)) {
            modeCardLayout.show(modeCardHost, CARD_PHYSICAL_STOCK);
            this.activeFocusedGrid = FocusedGrid.PHYSICAL_STOCK_LINES;
        } else if (MODE_ITEM_INVOICE.equals(mode)) {
            modeCardLayout.show(modeCardHost, CARD_ITEM);
            this.activeFocusedGrid = FocusedGrid.ITEM_LINES;
        } else if (MODE_ACCOUNTING_INVOICE.equals(mode)) {
            modeCardLayout.show(modeCardHost, CARD_ACCOUNTING);
            this.activeFocusedGrid = FocusedGrid.ACCOUNTING_SERVICE_LINES;
        } else if (MODE_STOCK_JOURNAL.equals(mode) || MODE_MANUFACTURING_JOURNAL.equals(mode)) {
            boolean isMfg = MODE_MANUFACTURING_JOURNAL.equals(mode);
            this.manufacturingHeaderPanel.setVisible(isMfg);
            this.mfgSubTablesPanel.setVisible(isMfg);
            modeCardLayout.show(modeCardHost, CARD_STOCK);
            this.activeFocusedGrid = FocusedGrid.STOCK_SOURCE;
        } else {
            convertSingleToDoubleIfPopulated(previousMode);
            modeCardLayout.show(modeCardHost, CARD_DOUBLE);
            this.activeFocusedGrid = FocusedGrid.DOUBLE_LINES;
        }
        recomputeRunningTotals();
        revalidate();
        repaint();
    }

    private void convertSingleToDoubleIfPopulated(String previousMode) {
        if (!MODE_SINGLE_ENTRY.equals(previousMode) || singleEntryTableModel.getRowCount() == 0) {
            return;
        }
        if (doubleEntryTableModel.getRowCount() > 0) {
            return;
        }
        String headerAcc = singleAccountCombo.editorField().getText().trim();
        String partSide = "PAYMENT".equals(activeVoucherCategory) ? "DR" : "CR";
        String hdrSide = "DR".equals(partSide) ? "CR" : "DR";
        BigDecimal total = BigDecimal.ZERO;
        updatingGrid = true;
        try {
            for (int r = 0; r < singleEntryTableModel.getRowCount(); r++) {
                String ledgerName = strAt(singleEntryTableModel, r, 0);
                BigDecimal amt = parseDecimal(strAt(singleEntryTableModel, r, 1));
                if (ledgerName.isBlank() || amt.signum() <= 0) {
                    continue;
                }
                total = total.add(amt);
                doubleEntryTableModel.addRow(new Object[]{
                    partSide,
                    ledgerName,
                    "DR".equals(partSide) ? fmtAmt(amt) : "0.00",
                    "CR".equals(partSide) ? fmtAmt(amt) : "0.00",
                    strAt(singleEntryTableModel, r, 3),
                    strAt(singleEntryTableModel, r, 4)
                });
            }
            if (!headerAcc.isBlank() && total.signum() > 0) {
                doubleEntryTableModel.addRow(new Object[]{
                    hdrSide,
                    headerAcc,
                    "DR".equals(hdrSide) ? fmtAmt(total) : "0.00",
                    "CR".equals(hdrSide) ? fmtAmt(total) : "0.00",
                    "",
                    ""
                });
            }
        } finally {
            updatingGrid = false;
        }
    }

    private void convertDoubleToSingleIfPopulated(String previousMode) {
        if (!MODE_DOUBLE_ENTRY.equals(previousMode) || doubleEntryTableModel.getRowCount() == 0) {
            return;
        }
        if (singleEntryTableModel.getRowCount() > 0) {
            return;
        }
        String hdrSide = "PAYMENT".equals(activeVoucherCategory) ? "CR" : "DR";
        updatingGrid = true;
        try {
            for (int r = 0; r < doubleEntryTableModel.getRowCount(); r++) {
                String side = strAt(doubleEntryTableModel, r, 0).toUpperCase(Locale.ROOT);
                String name = strAt(doubleEntryTableModel, r, 1);
                BigDecimal amt = "DR".equals(side)
                    ? parseDecimal(strAt(doubleEntryTableModel, r, 2))
                    : parseDecimal(strAt(doubleEntryTableModel, r, 3));
                if (name.isBlank() || amt.signum() <= 0) {
                    continue;
                }
                if (side.equals(hdrSide) && singleAccountCombo.editorField().getText().isBlank()) {
                    singleAccountCombo.setSelectedByName(name);
                } else {
                    singleEntryTableModel.addRow(new Object[]{
                        name, fmtAmt(amt), "", strAt(doubleEntryTableModel, r, 4), strAt(doubleEntryTableModel, r, 5)
                    });
                }
            }
        } finally {
            updatingGrid = false;
        }
    }

    // -------------------------------------------------------------------------
    // Reset / New Voucher / Hydrate Existing / Clone Duplicate
    // -------------------------------------------------------------------------

    public void prepareNewBlankVoucher(LocalDate date, String voucherTypeName, UUID insertBeforeId) {
        this.loadedVoucherId = null;
        this.loadedVersionNo = null;
        this.loadedEtag = null;
        this.insertBeforeVoucherId = insertBeforeId;
        if (date != null) {
            this.voucherDateField.setText(date.toString());
        }
        clearAllGridData();
        this.optionalFlag = false;
        this.postDatedFlag = false;
        this.reverseChargeCheckBox.setSelected(false);
        this.overrideCreditLimitCheckBox.setSelected(false);
        this.supplierInvoiceNoField.setText("");
        this.supplierInvoiceDateField.setText("");
        this.voucherNarrationField.setText("");
        this.voucherDebitField.setText("0.00");
        this.voucherCreditField.setText("0.00");
        if (voucherTypeName != null && !voucherTypeName.isBlank()) {
            applyVoucherType(voucherTypeName, null);
        }
        updateFlagBadges();
    }

    public void hydrateFromVoucher(VoucherDto voucher, String etag, boolean asDuplicateClone) {
        Objects.requireNonNull(voucher, "voucher must not be null");
        clearAllGridData();
        if (asDuplicateClone) {
            this.loadedVoucherId = null;
            this.loadedVersionNo = null;
            this.loadedEtag = null;
        } else {
            this.loadedVoucherId = voucher.id();
            this.loadedVersionNo = voucher.versionNo();
            this.loadedEtag = etag != null && !etag.isBlank() ? etag : "\"v" + voucher.versionNo() + "\"";
        }
        this.insertBeforeVoucherId = null;

        String vchTypeName = voucher.voucherTypeName() != null ? voucher.voucherTypeName() : activeVoucherTypeName;
        MasterDtos.VoucherTypeDto matchedType = findVoucherTypeById(voucher.voucherTypeId())
            .orElseGet(() -> resolveVoucherTypeDto(vchTypeName).orElse(null));
        applyVoucherType(vchTypeName, matchedType);
        if (voucher.voucherTypeCategory() != null && !voucher.voucherTypeCategory().isBlank()) {
            this.activeVoucherCategory = voucher.voucherTypeCategory().trim().toUpperCase(Locale.ROOT);
        }

        if (voucher.voucherDate() != null) {
            voucherDateField.setText(voucher.voucherDate().toString());
        }
        if (!asDuplicateClone && voucher.voucherNumber() != null) {
            voucherNumberField.setText(voucher.voucherNumber());
        }
        this.optionalFlag = "OPTIONAL".equalsIgnoreCase(voucher.postingNature());
        this.postDatedFlag = voucher.isPostDated();
        this.reverseChargeCheckBox.setSelected(voucher.isReverseCharge());
        this.supplierInvoiceNoField.setText(voucher.supplierInvoiceNo() != null ? voucher.supplierInvoiceNo() : "");
        this.supplierInvoiceDateField.setText(
            voucher.supplierInvoiceDate() != null ? voucher.supplierInvoiceDate().toString() : ""
        );
        if (voucher.placeOfSupplyState() != null && !voucher.placeOfSupplyState().isBlank()) {
            this.placeOfSupplyField.setText(voucher.placeOfSupplyState());
        }
        if (voucher.partyLedgerId() != null) {
            selectLedgerInCombo(partyLedgerCombo, voucher.partyLedgerId(), voucher.partyLedgerName());
        } else if (voucher.partyLedgerName() != null) {
            partyLedgerCombo.editorField().setText(voucher.partyLedgerName());
        }
        if (voucher.accountingLedgerId() != null) {
            selectLedgerInCombo(salesPurchaseLedgerCombo, voucher.accountingLedgerId(), voucher.accountingLedgerName());
        } else if (voucher.accountingLedgerName() != null) {
            salesPurchaseLedgerCombo.editorField().setText(voucher.accountingLedgerName());
        }
        voucherNarrationField.setText(voucher.narration() != null ? voucher.narration() : "");
        voucherDebitField.setText(fmtAmt(voucher.totalDebit()));
        voucherCreditField.setText(fmtAmt(voucher.totalCredit()));

        String view = voucher.persistedView() != null ? voucher.persistedView().toUpperCase(Locale.ROOT) : activeMode;
        if ("AS_VOUCHER".equals(view) && isCashBankType(activeVoucherCategory)) {
            view = MODE_DOUBLE_ENTRY;
        } else if ("AS_VOUCHER".equals(view) && "JOURNAL".equals(activeVoucherCategory)) {
            view = MODE_DOUBLE_ENTRY;
        }
        if ("PHYSICAL_STOCK".equals(activeVoucherCategory)) {
            view = MODE_PHYSICAL_STOCK;
        } else if ("STOCK_JOURNAL".equals(activeVoucherCategory)) {
            if ("MANUFACTURING_JOURNAL".equals(view) || voucher.bomId() != null
                || (voucher.manufacturingAdditionalCosts() != null && !voucher.manufacturingAdditionalCosts().isEmpty())) {
                view = MODE_MANUFACTURING_JOURNAL;
            } else {
                view = MODE_STOCK_JOURNAL;
            }
        }
        switchCanvasForMode(view);

        updatingGrid = true;
        try {
            if (MODE_PHYSICAL_STOCK.equals(view)) {
                BigDecimal totalVarQty = BigDecimal.ZERO;
                BigDecimal totalVarVal = BigDecimal.ZERO;
                for (VoucherInventoryLineDto inv : voucher.inventoryLines()) {
                    String godownName = inv.batchAllocations().isEmpty() ? "" : nonNull(inv.batchAllocations().get(0).godownName());
                    String batchName = inv.batchAllocations().isEmpty() ? "" : nonNull(inv.batchAllocations().get(0).batchName());
                    BigDecimal book = inv.bookQtyBefore() != null ? inv.bookQtyBefore() : BigDecimal.ZERO;
                    BigDecimal counted = inv.physicalCountedQty() != null
                        ? inv.physicalCountedQty()
                        : (inv.actualQty() != null ? inv.actualQty() : BigDecimal.ZERO);
                    BigDecimal variance = inv.varianceQty() != null ? inv.varianceQty() : counted.subtract(book);
                    String dir = variance.signum() == 0 ? "MATCH" : (variance.signum() > 0 ? "SURPLUS (INWARD)" : "SHORTAGE (OUTWARD)");
                    BigDecimal rate = inv.rate() != null ? inv.rate() : BigDecimal.ZERO;
                    BigDecimal varVal = inv.amount() != null ? inv.amount() : variance.multiply(rate);
                    totalVarQty = totalVarQty.add(variance);
                    totalVarVal = totalVarVal.add(varVal);
                    physicalStockTableModel.addRow(new Object[]{
                        nonNull(inv.stockItemName()),
                        godownName,
                        batchName,
                        fmtQty(book),
                        fmtQty(counted),
                        fmtQty(variance),
                        dir,
                        fmtAmt(rate),
                        fmtAmt(varVal)
                    });
                }
                physicalStockSummaryLabel.setText(
                    "Physical Stock Variance: Total Variance Qty " + fmtQty(totalVarQty)
                        + " | Est. Variance Value \u20B9 " + fmtAmt(totalVarVal)
                );
            } else if (MODE_STOCK_JOURNAL.equals(view) || MODE_MANUFACTURING_JOURNAL.equals(view)) {
                boolean firstInwardAdded = false;
                for (VoucherInventoryLineDto inv : voucher.inventoryLines()) {
                    String godownName = inv.batchAllocations().isEmpty() ? "" : nonNull(inv.batchAllocations().get(0).godownName());
                    String batchName = inv.batchAllocations().isEmpty() ? "" : nonNull(inv.batchAllocations().get(0).batchName());
                    if ("OUTWARD".equalsIgnoreCase(inv.movementDirection())) {
                        stockSourceTableModel.addRow(new Object[]{
                            nonNull(inv.stockItemName()),
                            godownName,
                            batchName,
                            fmtQty(inv.actualQty()),
                            fmtAmt(inv.rate()),
                            fmtAmt(inv.amount())
                        });
                    } else if (MODE_MANUFACTURING_JOURNAL.equals(view) && firstInwardAdded) {
                        mfgCoProductsTableModel.addRow(new Object[]{
                            nonNull(inv.stockItemName()),
                            "CO_PRODUCT",
                            godownName,
                            "0.00",
                            fmtQty(inv.actualQty()),
                            fmtAmt(inv.rate()),
                            fmtAmt(inv.amount())
                        });
                    } else {
                        stockDestTableModel.addRow(new Object[]{
                            nonNull(inv.stockItemName()),
                            godownName,
                            batchName,
                            fmtQty(inv.actualQty()),
                            fmtAmt(inv.rate()),
                            fmtAmt(inv.amount())
                        });
                        if (MODE_MANUFACTURING_JOURNAL.equals(view)) {
                            firstInwardAdded = true;
                            if (inv.stockItemId() != null) {
                                finishedProductCombo.setSelectedById(inv.stockItemId());
                            } else if (inv.stockItemName() != null) {
                                finishedProductCombo.setSelectedByName(inv.stockItemName());
                            }
                            if (inv.actualQty() != null) {
                                mfgQtyField.setText(fmtQty(inv.actualQty()));
                            }
                        }
                    }
                }
                if (MODE_MANUFACTURING_JOURNAL.equals(view)) {
                    selectBomById(voucher.bomId());
                    for (SupplyChainDtos.ManufacturingAdditionalCostDto cost : voucher.manufacturingAdditionalCosts()) {
                        mfgAdditionalCostsTableModel.addRow(new Object[]{
                            nonNull(cost.ledgerName()),
                            nonNull(cost.description()),
                            cost.calculationBasis() != null && !cost.calculationBasis().isBlank()
                                ? cost.calculationBasis()
                                : "FIXED_AMOUNT",
                            fmtAmt(cost.rateOrAmount()),
                            fmtAmt(cost.amount())
                        });
                    }
                }
            } else if (MODE_ITEM_INVOICE.equals(view)) {
                int idx = 0;
                for (VoucherInventoryLineDto inv : voucher.inventoryLines()) {
                    MasterDtos.StockItemDto item = inv.stockItemId() != null ? stockItemById.get(inv.stockItemId()) : null;
                    String hsn = item != null ? nonNull(item.hsnSacCode()) : "";
                    String gst = item != null && item.gstRatePct() != null ? item.gstRatePct().toPlainString() : "";
                    String gbLabel = summarizeBatches(inv.batchAllocations());
                    itemGridTableModel.addRow(new Object[]{
                        nonNull(inv.stockItemName()),
                        gbLabel,
                        fmtQty(inv.actualQty()),
                        fmtAmt(inv.rate()),
                        nonNull(inv.uomSymbol()),
                        inv.discountPct() != null ? inv.discountPct().toPlainString() : "0.00",
                        fmtAmt(inv.discountAmount()),
                        fmtAmt(inv.amount()),
                        hsn,
                        gst,
                        nonNull(inv.orderRefNo()),
                        nonNull(inv.trackingNo()),
                        inv.dueOnDate() != null ? inv.dueOnDate().toString() : "",
                        inv.declaredMrp() != null ? fmtAmt(inv.declaredMrp()) : ""
                    });
                    if (!inv.batchAllocations().isEmpty()) {
                        batchAllocationsByItemRow.put(idx, List.copyOf(inv.batchAllocations()));
                    }
                    if (inv.linkedInwardAllocationId() != null) {
                        linkedInwardAllocIdByItemRow.put(idx, inv.linkedInwardAllocationId());
                    }
                    if (Boolean.TRUE.equals(inv.allowOverFulfillment())) {
                        allowOverFulfillmentByItemRow.put(idx, Boolean.TRUE);
                    }
                    idx++;
                }
                for (VoucherLineDto line : voucher.lines()) {
                    if ("PARTY".equalsIgnoreCase(line.lineRole())) {
                        if (!line.billAllocations().isEmpty()) {
                            partyBillAllocations = List.copyOf(line.billAllocations());
                        }
                        continue;
                    }
                    if ("ITEM_ACCOUNTING".equalsIgnoreCase(line.lineRole())) {
                        continue;
                    }
                    additionalTaxTableModel.addRow(new Object[]{
                        nonNull(line.ledgerName()),
                        line.ratePct() != null ? line.ratePct().toPlainString() : "",
                        fmtAmt(line.amount()),
                        nonNull(line.side()),
                        line.isGstOverridden() ? "YES" : "NO"
                    });
                }
            } else if (MODE_ACCOUNTING_INVOICE.equals(view)) {
                int svcRow = 0;
                for (VoucherLineDto line : voucher.lines()) {
                    if ("PARTY".equalsIgnoreCase(line.lineRole())) {
                        if (!line.billAllocations().isEmpty()) {
                            partyBillAllocations = List.copyOf(line.billAllocations());
                        }
                        continue;
                    }
                    if ("TAX".equalsIgnoreCase(line.lineRole())
                        || "DISCOUNT".equalsIgnoreCase(line.lineRole())
                        || "ADDITIONAL_CHARGE".equalsIgnoreCase(line.lineRole())
                        || "ROUND_OFF".equalsIgnoreCase(line.lineRole())) {
                        additionalTaxTableModel.addRow(new Object[]{
                            nonNull(line.ledgerName()),
                            line.ratePct() != null ? line.ratePct().toPlainString() : "",
                            fmtAmt(line.amount()),
                            nonNull(line.side()),
                            line.isGstOverridden() ? "YES" : "NO"
                        });
                    } else {
                        accountingServiceTableModel.addRow(new Object[]{
                            nonNull(line.ledgerName()),
                            "",
                            line.ratePct() != null ? line.ratePct().toPlainString() : "",
                            fmtAmt(line.amount()),
                            formatAllocationBadges(line.billAllocations(), line.costAllocations(), line.bankAllocations())
                        });
                        storeLineSubAllocations(svcRow, line);
                        svcRow++;
                    }
                }
            } else if (MODE_SINGLE_ENTRY.equals(view)) {
                String hdrSide = "PAYMENT".equals(activeVoucherCategory) ? "CR" : "DR";
                int rowIdx = 0;
                for (VoucherLineDto line : voucher.lines()) {
                    if (hdrSide.equalsIgnoreCase(line.side()) && singleAccountCombo.editorField().getText().isBlank()) {
                        selectLedgerInCombo(singleAccountCombo, line.ledgerId(), line.ledgerName());
                        if (!line.bankAllocations().isEmpty()) {
                            singleHeaderBankAllocations = List.copyOf(line.bankAllocations());
                        }
                    } else {
                        singleEntryTableModel.addRow(new Object[]{
                            nonNull(line.ledgerName()),
                            fmtAmt(line.amount()),
                            "",
                            formatAllocationBadges(line.billAllocations(), line.costAllocations(), line.bankAllocations()),
                            nonNull(line.lineNarration())
                        });
                        storeLineSubAllocations(rowIdx, line);
                        rowIdx++;
                    }
                }
            } else {
                int rowIdx = 0;
                for (VoucherLineDto line : voucher.lines()) {
                    String side = "CR".equalsIgnoreCase(line.side()) ? "CR" : "DR";
                    doubleEntryTableModel.addRow(new Object[]{
                        side,
                        nonNull(line.ledgerName()),
                        "DR".equals(side) ? fmtAmt(line.amount()) : "0.00",
                        "CR".equals(side) ? fmtAmt(line.amount()) : "0.00",
                        formatAllocationBadges(line.billAllocations(), line.costAllocations(), line.bankAllocations()),
                        nonNull(line.lineNarration())
                    });
                    storeLineSubAllocations(rowIdx, line);
                    rowIdx++;
                }
            }
        } finally {
            updatingGrid = false;
        }
        updateFlagBadges();
        recomputeRunningTotals();
    }

    // -------------------------------------------------------------------------
    // Row Operations & Grid Math (GAP-W3-SWG-002, GAP-W3-SWG-005)
    // -------------------------------------------------------------------------

    public int addDoubleEntryRow(String side, String ledgerName, BigDecimal debit, BigDecimal credit, String narration) {
        stopAllGridEditors();
        String resolvedSide = side;
        BigDecimal dr = debit == null ? BigDecimal.ZERO : debit;
        BigDecimal cr = credit == null ? BigDecimal.ZERO : credit;
        if (resolvedSide == null || resolvedSide.isBlank()) {
            BigDecimal[] sums = computeDoubleEntrySums();
            BigDecimal diff = sums[0].subtract(sums[1]);
            if (doubleEntryTableModel.getRowCount() == 0) {
                resolvedSide = "RECEIPT".equals(activeVoucherCategory) || "CONTRA".equals(activeVoucherCategory) ? "CR" : "DR";
            } else if (diff.signum() > 0) {
                resolvedSide = "CR";
                if (cr.signum() == 0) {
                    cr = diff;
                }
            } else if (diff.signum() < 0) {
                resolvedSide = "DR";
                if (dr.signum() == 0) {
                    dr = diff.abs();
                }
            } else {
                resolvedSide = "DR";
            }
        }
        updatingGrid = true;
        try {
            doubleEntryTableModel.addRow(new Object[]{
                resolvedSide.toUpperCase(Locale.ROOT),
                nonNull(ledgerName),
                fmtAmt(dr),
                fmtAmt(cr),
                "",
                nonNull(narration)
            });
        } finally {
            updatingGrid = false;
        }
        int row = doubleEntryTableModel.getRowCount() - 1;
        doubleEntryTable.setRowSelectionInterval(row, row);
        activeFocusedGrid = FocusedGrid.DOUBLE_LINES;
        markDirty();
        recomputeRunningTotals();
        return row;
    }

    public int addDoubleEntryRowWithResidual(String ledgerName) {
        return addDoubleEntryRow(null, ledgerName, BigDecimal.ZERO, BigDecimal.ZERO, "");
    }

    public int addSingleEntryRow(String ledgerName, BigDecimal amount, String narration) {
        stopAllGridEditors();
        LedgerDto ledger = findLedgerByName(ledgerName);
        String balText = ledger != null ? formatLedgerBalance(ledger) : "";
        updatingGrid = true;
        try {
            singleEntryTableModel.addRow(new Object[]{
                nonNull(ledgerName),
                fmtAmt(amount),
                balText,
                "",
                nonNull(narration)
            });
        } finally {
            updatingGrid = false;
        }
        int row = singleEntryTableModel.getRowCount() - 1;
        singleEntryTable.setRowSelectionInterval(row, row);
        activeFocusedGrid = FocusedGrid.SINGLE_PARTICULARS;
        markDirty();
        recomputeRunningTotals();
        return row;
    }

    public int addItemInvoiceRow(
        String stockItemName,
        BigDecimal qty,
        BigDecimal rate,
        BigDecimal discPct,
        BigDecimal discAmt
    ) {
        return addItemInvoiceRow(stockItemName, qty, rate, discPct, discAmt, null, null, null);
    }

    public int addItemInvoiceRow(
        String stockItemName,
        BigDecimal qty,
        BigDecimal rate,
        BigDecimal discPct,
        BigDecimal discAmt,
        String orderRefNo,
        String trackingNo,
        LocalDate dueOnDate
    ) {
        stopAllGridEditors();
        MasterDtos.StockItemDto item = findStockItemByName(stockItemName);
        BigDecimal q = qty == null ? BigDecimal.ONE : qty;
        BigDecimal r = rate != null ? rate : (item != null && item.standardSellingPrice() != null ? item.standardSellingPrice() : BigDecimal.ZERO);
        BigDecimal dp = discPct == null ? BigDecimal.ZERO : discPct;
        BigDecimal da = discAmt == null ? BigDecimal.ZERO : discAmt;
        BigDecimal amount = computeItemLineAmount(q, r, dp, da);
        String uom = item != null && item.baseUomSymbol() != null ? item.baseUomSymbol() : "NOS";
        String hsn = item != null ? nonNull(item.hsnSacCode()) : "";
        String gst = item != null && item.gstRatePct() != null ? item.gstRatePct().toPlainString() : "";
        String defaultGodown = !storageGodownChoices.isEmpty()
            ? nonNull(storageGodownChoices.get(0).name())
            : (loadedGodowns.isEmpty() ? "Main Location" : nonNull(loadedGodowns.get(0).name()));

        updatingGrid = true;
        try {
            String defaultMrp = (item != null && item.isTobaccoMrpItem() && item.mrpPerUnit() != null)
                ? fmtAmt(item.mrpPerUnit())
                : "";
            itemGridTableModel.addRow(new Object[]{
                item != null ? item.name() : nonNull(stockItemName),
                defaultGodown,
                fmtQty(q),
                fmtAmt(r),
                uom,
                dp.setScale(2, RoundingMode.HALF_UP).toPlainString(),
                fmtAmt(da),
                fmtAmt(amount),
                hsn,
                gst,
                nonNull(orderRefNo),
                nonNull(trackingNo),
                dueOnDate != null ? dueOnDate.toString() : "",
                defaultMrp
            });
        } finally {
            updatingGrid = false;
        }
        int row = itemGridTableModel.getRowCount() - 1;
        itemGridTable.setRowSelectionInterval(row, row);
        activeFocusedGrid = FocusedGrid.ITEM_LINES;
        markDirty();
        recomputeRunningTotals();
        return row;
    }

    /**
     * Imports one or more selected open orders / pending tracking notes from the Open Order Picker
     * onto the active Item Invoice grid, preserving {@code orderRefNo}, {@code trackingNo},
     * {@code dueOnDate}, pending quantity, rate, and discount ({@code GAP-W4-SWG-002}).
     */
    public int importOpenOrderLines(List<SupplyChainDtos.OpenOrderLineDto> orders) {
        if (orders == null || orders.isEmpty()) {
            return 0;
        }
        int imported = 0;
        for (SupplyChainDtos.OpenOrderLineDto ord : orders) {
            if (partyLedgerCombo.selectedId() == null && ord.partyLedgerId() != null) {
                selectLedgerInCombo(partyLedgerCombo, ord.partyLedgerId(), ord.partyLedgerName());
            }
            BigDecimal qty = ord.pendingQty() != null && ord.pendingQty().signum() > 0
                ? ord.pendingQty()
                : (ord.orderedQty() != null ? ord.orderedQty() : BigDecimal.ONE);
            BigDecimal rate = ord.rate() != null ? ord.rate() : BigDecimal.ZERO;
            BigDecimal discPct = ord.discountPct() != null ? ord.discountPct() : BigDecimal.ZERO;
            addItemInvoiceRow(
                nonNull(ord.stockItemName()),
                qty,
                rate,
                discPct,
                BigDecimal.ZERO,
                ord.orderNo(),
                ord.trackingNo(),
                ord.dueDate()
            );
            imported++;
        }
        return imported;
    }

    public void setLinkedInwardAllocationForItemRow(int rowIndex, UUID linkedInwardAllocationId) {
        if (rowIndex < 0) {
            return;
        }
        if (linkedInwardAllocationId == null) {
            linkedInwardAllocIdByItemRow.remove(rowIndex);
        } else {
            linkedInwardAllocIdByItemRow.put(rowIndex, linkedInwardAllocationId);
        }
        markDirty();
    }

    public UUID linkedInwardAllocationForItemRow(int rowIndex) {
        return linkedInwardAllocIdByItemRow.get(rowIndex);
    }

    public void setAllowOverFulfillmentForItemRow(int rowIndex, boolean allow) {
        if (rowIndex >= 0) {
            allowOverFulfillmentByItemRow.put(rowIndex, allow);
            markDirty();
        }
    }

    public int addPhysicalStockRow(
        String stockItemName,
        String godownName,
        String batchName,
        BigDecimal physicalCountedQty
    ) {
        stopAllGridEditors();
        BigDecimal counted = physicalCountedQty == null ? BigDecimal.ZERO : physicalCountedQty;
        String resolvedGodown = godownName != null && !godownName.isBlank()
            ? godownName
            : (!storageGodownChoices.isEmpty() ? nonNull(storageGodownChoices.get(0).name()) : "Main Location");
        updatingGrid = true;
        try {
            physicalStockTableModel.addRow(new Object[]{
                nonNull(stockItemName),
                resolvedGodown,
                nonNull(batchName),
                "0.000",
                fmtQty(counted),
                fmtQty(counted),
                counted.signum() == 0 ? "MATCH" : "SURPLUS (INWARD)",
                "0.00",
                "0.00"
            });
        } finally {
            updatingGrid = false;
        }
        int row = physicalStockTableModel.getRowCount() - 1;
        physicalStockTable.setRowSelectionInterval(row, row);
        activeFocusedGrid = FocusedGrid.PHYSICAL_STOCK_LINES;
        markDirty();
        recomputeRunningTotals();
        return row;
    }

    public SupplyChainDtos.PhysicalStockPreviewRequest buildPhysicalStockPreviewRequest(LocalDate fallbackDate) {
        stopAllGridEditors();
        LocalDate asOf = parseOptionalDate(voucherDateField.getText());
        if (asOf == null) {
            asOf = fallbackDate != null ? fallbackDate : LocalDate.now();
        }
        List<SupplyChainDtos.PhysicalStockPreviewLineInput> inputs = new ArrayList<>();
        for (int r = 0; r < physicalStockTableModel.getRowCount(); r++) {
            String itemName = strAt(physicalStockTableModel, r, 0);
            if (itemName.isBlank()) {
                continue;
            }
            MasterDtos.StockItemDto item = findStockItemByName(itemName);
            if (item == null || item.id() == null) {
                continue;
            }
            String godownName = strAt(physicalStockTableModel, r, 1);
            UUID godownId = resolveStorageGodownIdByName(godownName);
            String batchName = blankToNull(strAt(physicalStockTableModel, r, 2));
            BigDecimal counted = parseDecimal(strAt(physicalStockTableModel, r, 4));
            if (counted.signum() < 0) {
                throw new IllegalArgumentException("Physical counted quantity on row " + (r + 1) + " cannot be negative.");
            }
            inputs.add(new SupplyChainDtos.PhysicalStockPreviewLineInput(
                item.id(), godownId, batchName, counted.setScale(3, RoundingMode.HALF_UP)
            ));
        }
        return new SupplyChainDtos.PhysicalStockPreviewRequest(asOf, inputs);
    }

    public void applyPhysicalStockPreview(SupplyChainDtos.PhysicalStockPreviewResponse response) {
        if (response == null) {
            return;
        }
        updatingGrid = true;
        try {
            physicalStockTableModel.setRowCount(0);
            for (SupplyChainDtos.PhysicalStockPreviewLineDto line : response.lines()) {
                BigDecimal book = line.bookQtyBefore() != null ? line.bookQtyBefore() : BigDecimal.ZERO;
                BigDecimal counted = line.physicalCountedQty() != null ? line.physicalCountedQty() : BigDecimal.ZERO;
                BigDecimal variance = line.varianceQty() != null ? line.varianceQty() : counted.subtract(book);
                String dir = line.resolvedDirection();
                String dirDisplay = switch (dir.toUpperCase(Locale.ROOT)) {
                    case "INWARD", "SURPLUS" -> "SURPLUS (INWARD)";
                    case "OUTWARD", "SHORTAGE" -> "SHORTAGE (OUTWARD)";
                    default -> "MATCH";
                };
                physicalStockTableModel.addRow(new Object[]{
                    nonNull(line.stockItemName()),
                    nonNull(line.godownName()),
                    nonNull(line.batchName()),
                    fmtQty(book),
                    fmtQty(counted),
                    fmtQty(variance),
                    dirDisplay,
                    fmtAmt(line.resolvedRate()),
                    fmtAmt(line.varianceValue())
                });
            }
            physicalStockSummaryLabel.setText(
                "Physical Stock Variance (" + response.asOfDate() + "): Total Variance Qty "
                    + fmtQty(response.totalVarianceQty())
                    + " | Est. Variance Value \u20B9 " + fmtAmt(response.totalVarianceValue())
            );
        } finally {
            updatingGrid = false;
        }
        if (physicalStockTableModel.getRowCount() > 0) {
            physicalStockTable.setRowSelectionInterval(0, 0);
        }
        recomputeRunningTotals();
    }

    public SupplyChainDtos.ManufacturingPreviewRequest buildManufacturingPreviewRequest(LocalDate fallbackDate) {
        stopAllGridEditors();
        LocalDate asOf = parseOptionalDate(voucherDateField.getText());
        if (asOf == null) {
            asOf = fallbackDate != null ? fallbackDate : LocalDate.now();
        }
        MasterDtos.BomDto bom = selectedManufacturingBom().orElse(null);
        UUID finishedItemId = finishedProductCombo.selectedId();
        if (finishedItemId == null && bom != null) {
            finishedItemId = bom.stockItemId();
        }
        BigDecimal finishedQty = parseDecimal(mfgQtyField.getText());
        if (finishedQty.signum() <= 0) {
            throw new IllegalArgumentException("Quantity to Manufacture must be strictly positive.");
        }
        List<SupplyChainDtos.ManufacturingAdditionalCostInput> additionalCosts = new ArrayList<>();
        for (int r = 0; r < mfgAdditionalCostsTableModel.getRowCount(); r++) {
            String ledgerName = strAt(mfgAdditionalCostsTableModel, r, 0);
            String desc = strAt(mfgAdditionalCostsTableModel, r, 1);
            String basis = strAt(mfgAdditionalCostsTableModel, r, 2).toUpperCase(Locale.ROOT);
            BigDecimal rateOrAmt = parseDecimal(strAt(mfgAdditionalCostsTableModel, r, 3));
            if (ledgerName.isBlank() && desc.isBlank() && rateOrAmt.signum() <= 0) {
                continue;
            }
            LedgerDto ledger = findLedgerByName(ledgerName);
            boolean isPct = "PERCENTAGE".equals(basis) || "%".equals(basis);
            additionalCosts.add(new SupplyChainDtos.ManufacturingAdditionalCostInput(
                ledger != null ? ledger.id() : null,
                desc.isBlank() ? ledgerName : desc,
                isPct ? "PERCENTAGE" : "FIXED_AMOUNT",
                rateOrAmt.setScale(2, RoundingMode.HALF_UP),
                isPct ? rateOrAmt.setScale(2, RoundingMode.HALF_UP) : null,
                isPct ? null : rateOrAmt.setScale(2, RoundingMode.HALF_UP)
            ));
        }
        return new SupplyChainDtos.ManufacturingPreviewRequest(
            bom != null ? bom.id() : null,
            finishedItemId,
            finishedQty.setScale(3, RoundingMode.HALF_UP),
            selectedTargetStorageGodownId(),
            asOf,
            additionalCosts
        );
    }

    public void applyManufacturingPreview(SupplyChainDtos.ManufacturingPreviewResponse response) {
        if (response == null) {
            return;
        }
        if (response.bomId() != null) {
            selectBomById(response.bomId());
        }
        String targetGodownName = selectedTargetStorageGodownName();
        updatingGrid = true;
        try {
            stockSourceTableModel.setRowCount(0);
            for (SupplyChainDtos.ManufacturingPreviewLineDto comp : response.components()) {
                String gName = resolveGodownNameById(comp.godownId(), targetGodownName);
                stockSourceTableModel.addRow(new Object[]{
                    nonNull(comp.stockItemName()),
                    gName,
                    "",
                    fmtQty(comp.resolvedQuantity()),
                    fmtAmt(comp.resolvedRate()),
                    fmtAmt(comp.amount())
                });
            }
            stockDestTableModel.setRowCount(0);
            stockDestTableModel.addRow(new Object[]{
                nonNull(response.finishedStockItemName()),
                targetGodownName,
                "",
                fmtQty(response.resolvedFinishedQty()),
                fmtAmt(response.resolvedEffectiveUnitRate()),
                fmtAmt(response.resolvedFinishedTotalCost())
            });
            mfgCoProductsTableModel.setRowCount(0);
            for (SupplyChainDtos.ManufacturingPreviewLineDto co : response.coProductsAndScrap()) {
                String gName = resolveGodownNameById(co.godownId(), targetGodownName);
                mfgCoProductsTableModel.addRow(new Object[]{
                    nonNull(co.stockItemName()),
                    co.componentType() != null && !co.componentType().isBlank() ? co.componentType() : "BY_PRODUCT",
                    gName,
                    fmtAmt(co.costAllocationPct()),
                    fmtQty(co.resolvedQuantity()),
                    fmtAmt(co.resolvedRate()),
                    fmtAmt(co.amount())
                });
            }
            if (!response.additionalCostLines().isEmpty()) {
                mfgAdditionalCostsTableModel.setRowCount(0);
                for (SupplyChainDtos.ManufacturingAdditionalCostLineDto cost : response.additionalCostLines()) {
                    mfgAdditionalCostsTableModel.addRow(new Object[]{
                        nonNull(cost.ledgerName()),
                        nonNull(cost.description()),
                        cost.resolvedBasis(),
                        fmtAmt(cost.rateOrAmount()),
                        fmtAmt(cost.resolvedComputedAmount())
                    });
                }
            }
            mfgCostSummaryLabel.setText(
                "BOM Cost: Components \u20B9 " + fmtAmt(response.componentTotalCost())
                    + " | Addl \u20B9 " + fmtAmt(response.additionalCostTotal())
                    + " | Scrap Credit \u20B9 " + fmtAmt(response.scrapDeductionTotal())
                    + " | Effective Total \u20B9 " + fmtAmt(response.resolvedFinishedTotalCost())
                    + " | Unit Rate \u20B9 " + fmtAmt(response.resolvedEffectiveUnitRate())
            );
        } finally {
            updatingGrid = false;
        }
        markDirty();
        recomputeRunningTotals();
    }

    public int addManufacturingAdditionalCostRow(
        String ledgerName,
        String description,
        String calculationBasis,
        BigDecimal rateOrAmount,
        BigDecimal computedAmount
    ) {
        stopAllGridEditors();
        updatingGrid = true;
        try {
            mfgAdditionalCostsTableModel.addRow(new Object[]{
                nonNull(ledgerName),
                nonNull(description),
                calculationBasis != null && !calculationBasis.isBlank() ? calculationBasis : "FIXED_AMOUNT",
                fmtAmt(rateOrAmount),
                fmtAmt(computedAmount)
            });
        } finally {
            updatingGrid = false;
        }
        int row = mfgAdditionalCostsTableModel.getRowCount() - 1;
        mfgAdditionalCostsTable.setRowSelectionInterval(row, row);
        activeFocusedGrid = FocusedGrid.MFG_ADDITIONAL_COSTS;
        markDirty();
        recomputeRunningTotals();
        return row;
    }

    public String defaultOrderTypeForActiveCategory() {
        return switch (activeVoucherCategory) {
            case "RECEIPT_NOTE", "PURCHASE", "DEBIT_NOTE", "REJECTIONS_OUT", "REJECTION_OUT", "PURCHASE_ORDER" ->
                "PURCHASE_ORDER";
            case "JOB_WORK_OUT_ORDER", "MATERIAL_OUT" -> "JOB_WORK_OUT_ORDER";
            case "JOB_WORK_IN_ORDER", "MATERIAL_IN" -> "JOB_WORK_IN_ORDER";
            default -> "SALES_ORDER";
        };
    }

    public UUID focusedStockItemId() {
        if (MODE_PHYSICAL_STOCK.equals(activeMode)) {
            int row = physicalStockTable.getSelectedRow();
            if (row < 0 && physicalStockTableModel.getRowCount() > 0) {
                row = 0;
            }
            if (row >= 0 && row < physicalStockTableModel.getRowCount()) {
                MasterDtos.StockItemDto item = findStockItemByName(strAt(physicalStockTableModel, row, 0));
                if (item != null) {
                    return item.id();
                }
            }
        }
        if (MODE_ITEM_INVOICE.equals(activeMode)) {
            int row = itemGridTable.getSelectedRow();
            if (row < 0 && itemGridTableModel.getRowCount() > 0) {
                row = 0;
            }
            if (row >= 0 && row < itemGridTableModel.getRowCount()) {
                MasterDtos.StockItemDto item = findStockItemByName(strAt(itemGridTableModel, row, 0));
                if (item != null) {
                    return item.id();
                }
            }
        }
        if (MODE_STOCK_JOURNAL.equals(activeMode) || MODE_MANUFACTURING_JOURNAL.equals(activeMode)) {
            if (activeFocusedGrid == FocusedGrid.STOCK_DEST && stockDestTableModel.getRowCount() > 0) {
                int row = Math.max(0, stockDestTable.getSelectedRow());
                MasterDtos.StockItemDto item = findStockItemByName(strAt(stockDestTableModel, row, 0));
                if (item != null) {
                    return item.id();
                }
            }
            if (stockSourceTableModel.getRowCount() > 0) {
                int row = Math.max(0, stockSourceTable.getSelectedRow());
                MasterDtos.StockItemDto item = findStockItemByName(strAt(stockSourceTableModel, row, 0));
                if (item != null) {
                    return item.id();
                }
            }
            if (finishedProductCombo.selectedId() != null) {
                return finishedProductCombo.selectedId();
            }
        }
        return loadedStockItems.isEmpty() ? null : loadedStockItems.get(0).id();
    }

    public int addAdditionalOrTaxLedgerRow(
        String ledgerName,
        BigDecimal ratePct,
        BigDecimal amount,
        String side,
        boolean overridden
    ) {
        stopAllGridEditors();
        String resolvedSide = side != null && !side.isBlank()
            ? side.toUpperCase(Locale.ROOT)
            : canonicalGstDutySide(activeVoucherCategory);
        updatingGrid = true;
        try {
            additionalTaxTableModel.addRow(new Object[]{
                nonNull(ledgerName),
                ratePct != null ? ratePct.setScale(2, RoundingMode.HALF_UP).toPlainString() : "",
                fmtAmt(amount),
                resolvedSide,
                overridden ? "YES" : "NO"
            });
        } finally {
            updatingGrid = false;
        }
        int row = additionalTaxTableModel.getRowCount() - 1;
        additionalTaxTable.setRowSelectionInterval(row, row);
        activeFocusedGrid = FocusedGrid.ADDITIONAL_TAX_LINES;
        markDirty();
        recomputeRunningTotals();
        return row;
    }

    public int addAccountingServiceRow(String ledgerName, String hsnSac, BigDecimal ratePct, BigDecimal amount) {
        stopAllGridEditors();
        updatingGrid = true;
        try {
            accountingServiceTableModel.addRow(new Object[]{
                nonNull(ledgerName),
                nonNull(hsnSac),
                ratePct != null ? ratePct.setScale(2, RoundingMode.HALF_UP).toPlainString() : "",
                fmtAmt(amount),
                ""
            });
        } finally {
            updatingGrid = false;
        }
        int row = accountingServiceTableModel.getRowCount() - 1;
        accountingServiceTable.setRowSelectionInterval(row, row);
        activeFocusedGrid = FocusedGrid.ACCOUNTING_SERVICE_LINES;
        markDirty();
        recomputeRunningTotals();
        return row;
    }

    public int addStockSourceRow(String stockItemName, String godownName, String batchName, BigDecimal qty, BigDecimal rate) {
        stopAllGridEditors();
        BigDecimal q = qty == null ? BigDecimal.ONE : qty;
        BigDecimal r = rate == null ? BigDecimal.ZERO : rate;
        updatingGrid = true;
        try {
            stockSourceTableModel.addRow(new Object[]{
                nonNull(stockItemName),
                nonNull(godownName),
                nonNull(batchName),
                fmtQty(q),
                fmtAmt(r),
                fmtAmt(q.multiply(r))
            });
        } finally {
            updatingGrid = false;
        }
        int row = stockSourceTableModel.getRowCount() - 1;
        stockSourceTable.setRowSelectionInterval(row, row);
        activeFocusedGrid = FocusedGrid.STOCK_SOURCE;
        markDirty();
        recomputeRunningTotals();
        return row;
    }

    public int addStockDestRow(String stockItemName, String godownName, String batchName, BigDecimal qty, BigDecimal rate) {
        stopAllGridEditors();
        BigDecimal q = qty == null ? BigDecimal.ONE : qty;
        BigDecimal r = rate == null ? BigDecimal.ZERO : rate;
        updatingGrid = true;
        try {
            stockDestTableModel.addRow(new Object[]{
                nonNull(stockItemName),
                nonNull(godownName),
                nonNull(batchName),
                fmtQty(q),
                fmtAmt(r),
                fmtAmt(q.multiply(r))
            });
        } finally {
            updatingGrid = false;
        }
        int row = stockDestTableModel.getRowCount() - 1;
        stockDestTable.setRowSelectionInterval(row, row);
        activeFocusedGrid = FocusedGrid.STOCK_DEST;
        markDirty();
        recomputeRunningTotals();
        return row;
    }

    /**
     * Deletes the **currently focused row** from whichever grid is active ({@code Ctrl+D},
     * {@code GAP-W3-SWG-005}) and recomputes running Dr/Cr/GST totals.
     */
    public boolean deleteFocusedGridRow() {
        stopAllGridEditors();
        JTable targetTable = tableForFocusedGrid();
        DefaultTableModel model = modelForFocusedGrid();
        if (targetTable == null || model == null || model.getRowCount() == 0) {
            return false;
        }
        int row = targetTable.getSelectedRow();
        if (row < 0 || row >= model.getRowCount()) {
            row = model.getRowCount() - 1;
        }
        model.removeRow(row);
        if (activeFocusedGrid == FocusedGrid.ITEM_LINES) {
            reindexRowMapAfterRemoval(batchAllocationsByItemRow, row);
            reindexRowMapAfterRemoval(linkedInwardAllocIdByItemRow, row);
            reindexRowMapAfterRemoval(allowOverFulfillmentByItemRow, row);
        } else if (activeFocusedGrid == FocusedGrid.DOUBLE_LINES
            || activeFocusedGrid == FocusedGrid.SINGLE_PARTICULARS
            || activeFocusedGrid == FocusedGrid.ACCOUNTING_SERVICE_LINES) {
            reindexRowMapAfterRemoval(billAllocationsByRow, row);
            reindexRowMapAfterRemoval(costAllocationsByRow, row);
            reindexRowMapAfterRemoval(bankAllocationsByRow, row);
        }
        if (model.getRowCount() > 0) {
            int next = Math.min(row, model.getRowCount() - 1);
            targetTable.setRowSelectionInterval(next, next);
        }
        markDirty();
        recomputeRunningTotals();
        return true;
    }

    /**
     * Evaluates whether the {@code per (UOM)} cell should be auto-skipped on {@code Enter}/{@code Tab}
     * ({@code WF-VCH-004}: skipped whenever {@code stockItem.alternateUomId == null}).
     */
    public boolean shouldSkipUomCellForItemRow(int rowIndex) {
        if (rowIndex < 0 || rowIndex >= itemGridTableModel.getRowCount()) {
            return true;
        }
        MasterDtos.StockItemDto item = findStockItemByName(strAt(itemGridTableModel, rowIndex, 0));
        return item == null || item.alternateUomId() == null;
    }

    /**
     * Attaches validated sub-allocations from modal dialogs onto the specified row.
     */
    public void attachBillAllocations(int rowIndex, List<BillAllocationDto> allocations) {
        if (MODE_ITEM_INVOICE.equals(activeMode) || MODE_ACCOUNTING_INVOICE.equals(activeMode)) {
            this.partyBillAllocations = allocations == null ? List.of() : List.copyOf(allocations);
        } else {
            billAllocationsByRow.put(rowIndex, allocations == null ? List.of() : List.copyOf(allocations));
            refreshAllocationBadgeForRow(rowIndex);
        }
        markDirty();
    }

    public void attachCostAllocations(int rowIndex, List<CostAllocationDto> allocations) {
        costAllocationsByRow.put(rowIndex, allocations == null ? List.of() : List.copyOf(allocations));
        refreshAllocationBadgeForRow(rowIndex);
        markDirty();
    }

    public void attachBankAllocations(int rowIndex, List<BankAllocationDto> allocations) {
        if (MODE_SINGLE_ENTRY.equals(activeMode) && rowIndex < 0) {
            this.singleHeaderBankAllocations = allocations == null ? List.of() : List.copyOf(allocations);
        } else {
            bankAllocationsByRow.put(rowIndex, allocations == null ? List.of() : List.copyOf(allocations));
            refreshAllocationBadgeForRow(rowIndex);
        }
        markDirty();
    }

    public void attachBatchAllocations(int itemRowIndex, List<BatchAllocationDto> allocations) {
        List<BatchAllocationDto> copy = allocations == null ? List.of() : List.copyOf(allocations);
        batchAllocationsByItemRow.put(itemRowIndex, copy);
        if (itemRowIndex >= 0 && itemRowIndex < itemGridTableModel.getRowCount()) {
            updatingGrid = true;
            try {
                itemGridTableModel.setValueAt(summarizeBatches(copy), itemRowIndex, 1);
            } finally {
                updatingGrid = false;
            }
        }
        markDirty();
    }

    /**
     * Auto-inserts or updates canonical GST duty ledger lines from a live server
     * {@code POST /gst/compute-preview} response ({@code Ctrl+Alt+F} &amp; Tax Analysis Apply).
     */
    public int applySuggestedGstTaxLines(GstComputePreviewDto preview) {
        if (preview == null || preview.suggestedTaxLines().isEmpty()) {
            return 0;
        }
        String canonicalSide = canonicalGstDutySide(activeVoucherCategory);
        int applied = 0;
        for (GstComputePreviewDto.SuggestedTaxLine tax : preview.suggestedTaxLines()) {
            if (tax.amount() == null || tax.amount().signum() <= 0) {
                continue;
            }
            String side = tax.side() != null && !tax.side().isBlank()
                ? tax.side().trim().toUpperCase(Locale.ROOT)
                : canonicalSide;
            String ledgerName = tax.ledgerName() != null && !tax.ledgerName().isBlank()
                ? tax.ledgerName()
                : resolveDutyLedgerName(tax.dutyHead());
            if (MODE_ITEM_INVOICE.equals(activeMode) || MODE_ACCOUNTING_INVOICE.equals(activeMode)) {
                int existingRow = findAdditionalRowByName(ledgerName);
                if (existingRow >= 0) {
                    updatingGrid = true;
                    try {
                        additionalTaxTableModel.setValueAt(
                            tax.ratePct() != null ? tax.ratePct().setScale(2, RoundingMode.HALF_UP).toPlainString() : "",
                            existingRow, 1
                        );
                        additionalTaxTableModel.setValueAt(fmtAmt(tax.amount()), existingRow, 2);
                        additionalTaxTableModel.setValueAt(side, existingRow, 3);
                        additionalTaxTableModel.setValueAt("NO", existingRow, 4);
                    } finally {
                        updatingGrid = false;
                    }
                } else {
                    addAdditionalOrTaxLedgerRow(ledgerName, tax.ratePct(), tax.amount(), side, false);
                }
            } else {
                addDoubleEntryRow(
                    side,
                    ledgerName,
                    "DR".equals(side) ? tax.amount() : BigDecimal.ZERO,
                    "CR".equals(side) ? tax.amount() : BigDecimal.ZERO,
                    "GST " + nonNull(tax.dutyHead())
                );
            }
            applied++;
        }
        markDirty();
        recomputeRunningTotals();
        return applied;
    }

    // -------------------------------------------------------------------------
    // Build Exact Canonical UpsertVoucherCommand (GAP-W3-SWG-001, 004, 005)
    // -------------------------------------------------------------------------

    public UpsertVoucherCommand buildUpsertVoucherCommand(String action, LocalDate fallbackDate) {
        return buildUpsertVoucherCommand(action, fallbackDate, false);
    }

    public UpsertVoucherCommand buildUpsertVoucherCommand(
        String action,
        LocalDate fallbackDate,
        boolean existingVoucherUpdate
    ) {
        stopAllGridEditors();
        String canonicalAction = "POST".equalsIgnoreCase(action) ? "POST" : "SAVE_DRAFT";
        LocalDate vchDate = parseOptionalDate(voucherDateField.getText());
        if (vchDate == null) {
            vchDate = fallbackDate != null ? fallbackDate : LocalDate.now();
        }
        String postingNature = resolveCanonicalPostingNature();
        String wirePersistedView = toWirePersistedView(activeMode);
        UUID voucherTypeId = activeVoucherTypeDto != null ? activeVoucherTypeDto.id() : null;
        String voucherNumber = blankToNull(voucherNumberField.getText());
        String narration = nonNull(voucherNarrationField.getText()).trim();
        UUID gstRegId = selectedCompanyGstinId();
        String posState = blankToNull(placeOfSupplyField.getText());
        String supInvNo = blankToNull(supplierInvoiceNoField.getText());
        LocalDate supInvDate = parseOptionalDate(supplierInvoiceDateField.getText());

        UUID partyLedgerId = partyLedgerCombo.selectedId();
        LedgerDto partyDto = partyLedgerId != null ? ledgerById.get(partyLedgerId) : findLedgerByName(partyLedgerCombo.editorField().getText());
        if (partyLedgerId == null && partyDto != null) {
            partyLedgerId = partyDto.id();
        }
        UUID accountingLedgerId = salesPurchaseLedgerCombo.selectedId();
        if (accountingLedgerId == null) {
            LedgerDto acctDto = findLedgerByName(salesPurchaseLedgerCombo.editorField().getText());
            if (acctDto != null) {
                accountingLedgerId = acctDto.id();
            }
        }

        List<VoucherLineCommand> lines = new ArrayList<>();
        List<VoucherInventoryLineDto> inventoryLines = new ArrayList<>();
        UUID bomId = null;
        List<SupplyChainDtos.ManufacturingAdditionalCostDto> mfgAdditionalCosts = new ArrayList<>();

        if (MODE_PHYSICAL_STOCK.equals(activeMode) || "PHYSICAL_STOCK".equals(activeVoucherCategory)) {
            buildPhysicalStockLines(inventoryLines);
        } else if (MODE_STOCK_JOURNAL.equals(activeMode) || MODE_MANUFACTURING_JOURNAL.equals(activeMode)) {
            int lineNo = 1;
            for (int r = 0; r < stockSourceTableModel.getRowCount(); r++) {
                VoucherInventoryLineDto inv = buildStockJournalRow(stockSourceTableModel, r, lineNo, "OUTWARD");
                if (inv != null) {
                    inventoryLines.add(inv);
                    lineNo++;
                }
            }
            for (int r = 0; r < stockDestTableModel.getRowCount(); r++) {
                VoucherInventoryLineDto inv = buildStockJournalRow(stockDestTableModel, r, lineNo, "INWARD");
                if (inv != null) {
                    inventoryLines.add(inv);
                    lineNo++;
                }
            }
            if (MODE_MANUFACTURING_JOURNAL.equals(activeMode)) {
                bomId = selectedManufacturingBom().map(MasterDtos.BomDto::id).orElse(null);
                for (int r = 0; r < mfgCoProductsTableModel.getRowCount(); r++) {
                    VoucherInventoryLineDto coInv = buildManufacturingCoProductRow(r, lineNo);
                    if (coInv != null) {
                        inventoryLines.add(coInv);
                        lineNo++;
                    }
                }
                for (int r = 0; r < mfgAdditionalCostsTableModel.getRowCount(); r++) {
                    String ledgerName = strAt(mfgAdditionalCostsTableModel, r, 0);
                    String desc = strAt(mfgAdditionalCostsTableModel, r, 1);
                    String basis = strAt(mfgAdditionalCostsTableModel, r, 2);
                    BigDecimal rateOrAmt = parseDecimal(strAt(mfgAdditionalCostsTableModel, r, 3));
                    BigDecimal computedAmt = parseDecimal(strAt(mfgAdditionalCostsTableModel, r, 4));
                    if (ledgerName.isBlank() && desc.isBlank() && computedAmt.signum() <= 0 && rateOrAmt.signum() <= 0) {
                        continue;
                    }
                    LedgerDto l = findLedgerByName(ledgerName);
                    mfgAdditionalCosts.add(new SupplyChainDtos.ManufacturingAdditionalCostDto(
                        l != null ? l.id() : null,
                        ledgerName.isBlank() ? null : ledgerName,
                        desc.isBlank() ? ledgerName : desc,
                        basis.isBlank() ? "FIXED_AMOUNT" : basis.toUpperCase(Locale.ROOT),
                        rateOrAmt.setScale(2, RoundingMode.HALF_UP),
                        (computedAmt.signum() > 0 ? computedAmt : rateOrAmt).setScale(2, RoundingMode.HALF_UP)
                    ));
                }
            }
        } else if (MODE_ITEM_INVOICE.equals(activeMode) && itemGridTableModel.getRowCount() > 0) {
            buildItemInvoiceLines(lines, inventoryLines, partyLedgerId, accountingLedgerId);
        } else if (MODE_ACCOUNTING_INVOICE.equals(activeMode) && accountingServiceTableModel.getRowCount() > 0) {
            buildAccountingInvoiceLines(lines, partyLedgerId);
        } else if (MODE_SINGLE_ENTRY.equals(activeMode) && singleEntryTableModel.getRowCount() > 0) {
            buildSingleEntryLines(lines);
        } else if (doubleEntryTableModel.getRowCount() > 0) {
            buildDoubleEntryLines(lines);
        }

        // Legacy/quick-form fallback ONLY when structured grids are empty (preserves Wave 1/2 tests)
        if (lines.isEmpty() && inventoryLines.isEmpty()) {
            buildQuickFallbackBalancedLines(lines, narration, existingVoucherUpdate);
        }

        return new UpsertVoucherCommand(
            voucherTypeId,
            activeVoucherTypeName,
            null,
            voucherNumber,
            vchDate,
            null,
            null,
            wirePersistedView,
            postingNature,
            canonicalAction,
            supInvNo,
            supInvDate,
            partyLedgerId,
            accountingLedgerId,
            posState,
            gstRegId,
            partyDto != null ? partyDto.gstin() : null,
            partyDto != null ? partyDto.mailingName() : null,
            partyDto != null ? partyDto.stateCode() : null,
            reverseChargeCheckBox.isSelected(),
            null,
            "INR",
            BigDecimal.ONE,
            narration,
            null,
            loadedVoucherId != null ? loadedVersionNo : null,
            lines,
            inventoryLines,
            postDatedFlag,
            overrideCreditLimitCheckBox.isSelected(),
            bomId,
            mfgAdditionalCosts
        );
    }

    private void buildSingleEntryLines(List<VoucherLineCommand> outLines) {
        String partSide = "PAYMENT".equals(activeVoucherCategory) ? "DR" : "CR";
        String headerSide = "DR".equals(partSide) ? "CR" : "DR";
        BigDecimal total = BigDecimal.ZERO;
        int lineNo = 1;
        for (int r = 0; r < singleEntryTableModel.getRowCount(); r++) {
            String name = strAt(singleEntryTableModel, r, 0);
            BigDecimal amt = parseDecimal(strAt(singleEntryTableModel, r, 1));
            if (name.isBlank() || amt.signum() <= 0) {
                continue;
            }
            LedgerDto ledger = findLedgerByName(name);
            if (ledger == null || ledger.id() == null) {
                throw new IllegalArgumentException("Unknown ledger on row " + (r + 1) + ": " + name);
            }
            total = total.add(amt);
            outLines.add(new VoucherLineCommand(
                lineNo++,
                "LEDGER",
                ledger.id(),
                partSide,
                amt.setScale(2, RoundingMode.HALF_UP),
                null,
                null,
                null,
                null,
                null,
                Boolean.FALSE,
                null,
                blankToNull(strAt(singleEntryTableModel, r, 4)),
                billAllocationsByRow.getOrDefault(r, List.of()),
                costAllocationsByRow.getOrDefault(r, List.of()),
                bankAllocationsByRow.getOrDefault(r, List.of())
            ));
        }
        if (total.signum() > 0) {
            UUID headerLedgerId = singleAccountCombo.selectedId();
            if (headerLedgerId == null) {
                LedgerDto hdr = findLedgerByName(singleAccountCombo.editorField().getText());
                headerLedgerId = hdr != null ? hdr.id() : null;
            }
            if (headerLedgerId == null) {
                throw new IllegalArgumentException("Cash/Bank Account header ledger is required in Single Entry mode.");
            }
            outLines.add(new VoucherLineCommand(
                lineNo,
                "ACCOUNTING",
                headerLedgerId,
                headerSide,
                total.setScale(2, RoundingMode.HALF_UP),
                null,
                null,
                null,
                null,
                null,
                Boolean.FALSE,
                null,
                null,
                List.of(),
                List.of(),
                singleHeaderBankAllocations
            ));
        }
    }

    private void buildDoubleEntryLines(List<VoucherLineCommand> outLines) {
        int lineNo = 1;
        for (int r = 0; r < doubleEntryTableModel.getRowCount(); r++) {
            String side = strAt(doubleEntryTableModel, r, 0).toUpperCase(Locale.ROOT);
            String name = strAt(doubleEntryTableModel, r, 1);
            BigDecimal amt = "CR".equals(side)
                ? parseDecimal(strAt(doubleEntryTableModel, r, 3))
                : parseDecimal(strAt(doubleEntryTableModel, r, 2));
            if (name.isBlank() || amt.signum() <= 0) {
                continue;
            }
            LedgerDto ledger = findLedgerByName(name);
            if (ledger == null || ledger.id() == null) {
                throw new IllegalArgumentException("Unknown ledger on row " + (r + 1) + ": " + name);
            }
            outLines.add(new VoucherLineCommand(
                lineNo++,
                "ACCOUNTING",
                ledger.id(),
                "CR".equals(side) ? "CR" : "DR",
                amt.setScale(2, RoundingMode.HALF_UP),
                null,
                null,
                null,
                null,
                null,
                Boolean.FALSE,
                null,
                blankToNull(strAt(doubleEntryTableModel, r, 5)),
                billAllocationsByRow.getOrDefault(r, List.of()),
                costAllocationsByRow.getOrDefault(r, List.of()),
                bankAllocationsByRow.getOrDefault(r, List.of())
            ));
        }
    }

    private void buildItemInvoiceLines(
        List<VoucherLineCommand> outLines,
        List<VoucherInventoryLineDto> outInv,
        UUID partyLedgerId,
        UUID accountingLedgerId
    ) {
        String movementDirection = canonicalStockMovementDirection(activeVoucherCategory);
        String revSide = canonicalGstDutySide(activeVoucherCategory);
        String partySide = "CR".equals(revSide) ? "DR" : "CR";

        BigDecimal itemSubtotal = BigDecimal.ZERO;
        int invNo = 1;
        for (int r = 0; r < itemGridTableModel.getRowCount(); r++) {
            String itemName = strAt(itemGridTableModel, r, 0);
            BigDecimal qty = parseDecimal(strAt(itemGridTableModel, r, 2));
            BigDecimal rate = parseDecimal(strAt(itemGridTableModel, r, 3));
            BigDecimal discPct = parseDecimal(strAt(itemGridTableModel, r, 5));
            BigDecimal discAmt = parseDecimal(strAt(itemGridTableModel, r, 6));
            BigDecimal amount = parseDecimal(strAt(itemGridTableModel, r, 7));
            if (itemName.isBlank() || qty.signum() <= 0) {
                continue;
            }
            if (amount.signum() <= 0 && rate.signum() > 0) {
                amount = computeItemLineAmount(qty, rate, discPct, discAmt);
            }
            MasterDtos.StockItemDto item = findStockItemByName(itemName);
            if (item == null || item.id() == null) {
                throw new IllegalArgumentException("Unknown stock item on row " + (r + 1) + ": " + itemName);
            }
            UUID lineAcctLedgerId = accountingLedgerId != null
                ? accountingLedgerId
                : (isSalesSideCommercialCategory(activeVoucherCategory)
                    ? item.defaultSalesLedgerId()
                    : item.defaultPurchaseLedgerId());
            List<BatchAllocationDto> batches = batchAllocationsByItemRow.getOrDefault(r, List.of());
            String orderRefNo = itemGridTableModel.getColumnCount() > 10 ? blankToNull(strAt(itemGridTableModel, r, 10)) : null;
            String trackingNo = itemGridTableModel.getColumnCount() > 11 ? blankToNull(strAt(itemGridTableModel, r, 11)) : null;
            LocalDate dueOnDate = itemGridTableModel.getColumnCount() > 12 ? parseOptionalDate(strAt(itemGridTableModel, r, 12)) : null;
            BigDecimal rowDeclaredMrp = itemGridTableModel.getColumnCount() > 13
                ? parseNullableDecimal(strAt(itemGridTableModel, r, 13))
                : null;
            BigDecimal effectiveDeclaredMrp = (rowDeclaredMrp != null && rowDeclaredMrp.signum() > 0)
                ? rowDeclaredMrp.setScale(2, RoundingMode.HALF_UP)
                : (item.isTobaccoMrpItem() ? item.mrpPerUnit() : null);
            UUID linkedInwardAllocId = linkedInwardAllocIdByItemRow.get(r);
            Boolean allowOverFulfill = allowOverFulfillmentByItemRow.getOrDefault(
                r, allowOverFulfillmentCheckBox.isSelected()
            );
            outInv.add(new VoucherInventoryLineDto(
                null,
                invNo++,
                lineAcctLedgerId,
                item.id(),
                item.name(),
                movementDirection,
                item.baseUomId(),
                item.baseUomSymbol(),
                qty.setScale(3, RoundingMode.HALF_UP),
                qty.setScale(3, RoundingMode.HALF_UP),
                rate.setScale(2, RoundingMode.HALF_UP),
                discPct.setScale(2, RoundingMode.HALF_UP),
                discAmt.setScale(2, RoundingMode.HALF_UP),
                amount.setScale(2, RoundingMode.HALF_UP),
                effectiveDeclaredMrp,
                orderRefNo,
                trackingNo,
                linkedInwardAllocId,
                Boolean.FALSE,
                batches,
                dueOnDate,
                allowOverFulfill,
                null,
                null,
                null
            ));
            itemSubtotal = itemSubtotal.add(amount);
        }

        // Only emit GL lines for accounting-posting commercial types (Sales/Purchase/DN/CN)
        if (!isAccountingInvoiceType(activeVoucherCategory)) {
            return;
        }
        int lineNo = 1;
        BigDecimal grandTotal = itemSubtotal;
        List<VoucherLineCommand> additionalLines = new ArrayList<>();
        for (int r = 0; r < additionalTaxTableModel.getRowCount(); r++) {
            String ledgerName = strAt(additionalTaxTableModel, r, 0);
            BigDecimal ratePct = parseNullableDecimal(strAt(additionalTaxTableModel, r, 1));
            BigDecimal amt = parseDecimal(strAt(additionalTaxTableModel, r, 2));
            String side = strAt(additionalTaxTableModel, r, 3).toUpperCase(Locale.ROOT);
            if (!"DR".equals(side) && !"CR".equals(side)) {
                side = revSide;
            }
            boolean overridden = "YES".equalsIgnoreCase(strAt(additionalTaxTableModel, r, 4));
            if (ledgerName.isBlank() || amt.signum() <= 0) {
                continue;
            }
            LedgerDto ledger = findLedgerByName(ledgerName);
            if (ledger == null || ledger.id() == null) {
                throw new IllegalArgumentException("Unknown additional/tax ledger: " + ledgerName);
            }
            String role = isGstDutyLedger(ledger) ? "TAX" : "ADDITIONAL_CHARGE";
            if (side.equals(revSide)) {
                grandTotal = grandTotal.add(amt);
            } else {
                grandTotal = grandTotal.subtract(amt);
            }
            additionalLines.add(new VoucherLineCommand(
                0,
                role,
                ledger.id(),
                side,
                amt.setScale(2, RoundingMode.HALF_UP),
                null,
                null,
                null,
                ratePct,
                null,
                overridden,
                overridden ? "Manual override in Swing" : null,
                null,
                List.of(),
                List.of(),
                List.of()
            ));
        }

        if (partyLedgerId != null && grandTotal.signum() > 0) {
            outLines.add(new VoucherLineCommand(
                lineNo++,
                "PARTY",
                partyLedgerId,
                partySide,
                grandTotal.setScale(2, RoundingMode.HALF_UP),
                null,
                null,
                null,
                null,
                null,
                Boolean.FALSE,
                null,
                null,
                partyBillAllocations,
                List.of(),
                List.of()
            ));
        }
        if (accountingLedgerId != null && itemSubtotal.signum() > 0) {
            outLines.add(new VoucherLineCommand(
                lineNo++,
                "ITEM_ACCOUNTING",
                accountingLedgerId,
                revSide,
                itemSubtotal.setScale(2, RoundingMode.HALF_UP),
                null,
                null,
                null,
                null,
                null,
                Boolean.FALSE,
                null,
                null,
                List.of(),
                List.of(),
                List.of()
            ));
        }
        for (VoucherLineCommand addLine : additionalLines) {
            outLines.add(new VoucherLineCommand(
                lineNo++,
                addLine.lineRole(),
                addLine.ledgerId(),
                addLine.side(),
                addLine.amount(),
                null,
                null,
                null,
                addLine.ratePct(),
                addLine.computedTaxAmount(),
                addLine.isGstOverridden(),
                addLine.gstOverrideReason(),
                addLine.lineNarration(),
                addLine.billAllocations(),
                addLine.costAllocations(),
                addLine.bankAllocations()
            ));
        }
    }

    private void buildAccountingInvoiceLines(List<VoucherLineCommand> outLines, UUID partyLedgerId) {
        String revSide = canonicalGstDutySide(activeVoucherCategory);
        String partySide = "CR".equals(revSide) ? "DR" : "CR";
        int lineNo = 1;
        BigDecimal total = BigDecimal.ZERO;
        List<VoucherLineCommand> bodyLines = new ArrayList<>();

        for (int r = 0; r < accountingServiceTableModel.getRowCount(); r++) {
            String ledgerName = strAt(accountingServiceTableModel, r, 0);
            BigDecimal ratePct = parseNullableDecimal(strAt(accountingServiceTableModel, r, 2));
            BigDecimal amt = parseDecimal(strAt(accountingServiceTableModel, r, 3));
            if (ledgerName.isBlank() || amt.signum() <= 0) {
                continue;
            }
            LedgerDto ledger = findLedgerByName(ledgerName);
            if (ledger == null || ledger.id() == null) {
                throw new IllegalArgumentException("Unknown service ledger: " + ledgerName);
            }
            total = total.add(amt);
            bodyLines.add(new VoucherLineCommand(
                0,
                "ACCOUNTING",
                ledger.id(),
                revSide,
                amt.setScale(2, RoundingMode.HALF_UP),
                null,
                null,
                null,
                ratePct,
                null,
                Boolean.FALSE,
                null,
                null,
                billAllocationsByRow.getOrDefault(r, List.of()),
                costAllocationsByRow.getOrDefault(r, List.of()),
                bankAllocationsByRow.getOrDefault(r, List.of())
            ));
        }
        for (int r = 0; r < additionalTaxTableModel.getRowCount(); r++) {
            String ledgerName = strAt(additionalTaxTableModel, r, 0);
            BigDecimal ratePct = parseNullableDecimal(strAt(additionalTaxTableModel, r, 1));
            BigDecimal amt = parseDecimal(strAt(additionalTaxTableModel, r, 2));
            String side = strAt(additionalTaxTableModel, r, 3).toUpperCase(Locale.ROOT);
            if (!"DR".equals(side) && !"CR".equals(side)) {
                side = revSide;
            }
            boolean overridden = "YES".equalsIgnoreCase(strAt(additionalTaxTableModel, r, 4));
            if (ledgerName.isBlank() || amt.signum() <= 0) {
                continue;
            }
            LedgerDto ledger = findLedgerByName(ledgerName);
            if (ledger == null || ledger.id() == null) {
                continue;
            }
            total = side.equals(revSide) ? total.add(amt) : total.subtract(amt);
            bodyLines.add(new VoucherLineCommand(
                0,
                isGstDutyLedger(ledger) ? "TAX" : "ADDITIONAL_CHARGE",
                ledger.id(),
                side,
                amt.setScale(2, RoundingMode.HALF_UP),
                null,
                null,
                null,
                ratePct,
                null,
                overridden,
                overridden ? "Manual override in Swing" : null,
                null,
                List.of(),
                List.of(),
                List.of()
            ));
        }
        if (partyLedgerId != null && total.signum() > 0) {
            outLines.add(new VoucherLineCommand(
                lineNo++,
                "PARTY",
                partyLedgerId,
                partySide,
                total.setScale(2, RoundingMode.HALF_UP),
                null,
                null,
                null,
                null,
                null,
                Boolean.FALSE,
                null,
                null,
                partyBillAllocations,
                List.of(),
                List.of()
            ));
        }
        for (VoucherLineCommand bl : bodyLines) {
            outLines.add(new VoucherLineCommand(
                lineNo++,
                bl.lineRole(),
                bl.ledgerId(),
                bl.side(),
                bl.amount(),
                null,
                null,
                null,
                bl.ratePct(),
                bl.computedTaxAmount(),
                bl.isGstOverridden(),
                bl.gstOverrideReason(),
                bl.lineNarration(),
                bl.billAllocations(),
                bl.costAllocations(),
                bl.bankAllocations()
            ));
        }
    }

    private VoucherInventoryLineDto buildStockJournalRow(
        DefaultTableModel model,
        int r,
        int lineNo,
        String direction
    ) {
        String itemName = strAt(model, r, 0);
        String godownName = strAt(model, r, 1);
        String batchName = strAt(model, r, 2);
        BigDecimal qty = parseDecimal(strAt(model, r, 3));
        BigDecimal rate = parseDecimal(strAt(model, r, 4));
        BigDecimal amt = parseDecimal(strAt(model, r, 5));
        if (itemName.isBlank() || qty.signum() <= 0) {
            return null;
        }
        MasterDtos.StockItemDto item = findStockItemByName(itemName);
        if (item == null || item.id() == null) {
            throw new IllegalArgumentException("Unknown stock item in Stock Journal: " + itemName);
        }
        UUID godownId = resolveStorageGodownIdByName(godownName);
        List<BatchAllocationDto> batches = godownId != null || !batchName.isBlank()
            ? List.of(new BatchAllocationDto(
                null, godownId, godownName, null, blankToNull(batchName),
                qty.setScale(3, RoundingMode.HALF_UP), qty.setScale(3, RoundingMode.HALF_UP),
                rate.setScale(2, RoundingMode.HALF_UP), amt.setScale(2, RoundingMode.HALF_UP),
                null, null, Boolean.FALSE
            ))
            : List.of();
        return new VoucherInventoryLineDto(
            null,
            lineNo,
            null,
            item.id(),
            item.name(),
            direction,
            item.baseUomId(),
            item.baseUomSymbol(),
            qty.setScale(3, RoundingMode.HALF_UP),
            qty.setScale(3, RoundingMode.HALF_UP),
            rate.setScale(2, RoundingMode.HALF_UP),
            BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
            BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
            amt.setScale(2, RoundingMode.HALF_UP),
            null,
            null,
            null,
            null,
            Boolean.FALSE,
            batches
        );
    }

    private VoucherInventoryLineDto buildManufacturingCoProductRow(int r, int lineNo) {
        String itemName = strAt(mfgCoProductsTableModel, r, 0);
        String godownName = strAt(mfgCoProductsTableModel, r, 2);
        BigDecimal qty = parseDecimal(strAt(mfgCoProductsTableModel, r, 4));
        BigDecimal rate = parseDecimal(strAt(mfgCoProductsTableModel, r, 5));
        BigDecimal amt = parseDecimal(strAt(mfgCoProductsTableModel, r, 6));
        if (itemName.isBlank() || qty.signum() <= 0) {
            return null;
        }
        MasterDtos.StockItemDto item = findStockItemByName(itemName);
        if (item == null || item.id() == null) {
            throw new IllegalArgumentException("Unknown co-product/scrap stock item: " + itemName);
        }
        UUID godownId = resolveStorageGodownIdByName(godownName);
        List<BatchAllocationDto> batches = godownId != null
            ? List.of(new BatchAllocationDto(
                null, godownId, godownName, null, null,
                qty.setScale(3, RoundingMode.HALF_UP), qty.setScale(3, RoundingMode.HALF_UP),
                rate.setScale(2, RoundingMode.HALF_UP), amt.setScale(2, RoundingMode.HALF_UP),
                null, null, Boolean.FALSE
            ))
            : List.of();
        return new VoucherInventoryLineDto(
            null,
            lineNo,
            null,
            item.id(),
            item.name(),
            "INWARD",
            item.baseUomId(),
            item.baseUomSymbol(),
            qty.setScale(3, RoundingMode.HALF_UP),
            qty.setScale(3, RoundingMode.HALF_UP),
            rate.setScale(2, RoundingMode.HALF_UP),
            BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
            BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
            amt.setScale(2, RoundingMode.HALF_UP),
            null,
            null,
            null,
            null,
            Boolean.FALSE,
            batches
        );
    }

    private void buildPhysicalStockLines(List<VoucherInventoryLineDto> outInv) {
        int lineNo = 1;
        for (int r = 0; r < physicalStockTableModel.getRowCount(); r++) {
            String itemName = strAt(physicalStockTableModel, r, 0);
            if (itemName.isBlank()) {
                continue;
            }
            MasterDtos.StockItemDto item = findStockItemByName(itemName);
            if (item == null || item.id() == null) {
                throw new IllegalArgumentException("Unknown stock item on Physical Stock row " + (r + 1) + ": " + itemName);
            }
            String godownName = strAt(physicalStockTableModel, r, 1);
            String batchName = blankToNull(strAt(physicalStockTableModel, r, 2));
            BigDecimal bookQty = parseDecimal(strAt(physicalStockTableModel, r, 3)).setScale(3, RoundingMode.HALF_UP);
            BigDecimal physicalCount = parseDecimal(strAt(physicalStockTableModel, r, 4)).setScale(3, RoundingMode.HALF_UP);
            if (physicalCount.signum() < 0) {
                throw new IllegalArgumentException("Physical count on row " + (r + 1) + " cannot be negative.");
            }
            BigDecimal variance = physicalCount.subtract(bookQty).setScale(3, RoundingMode.HALF_UP);
            String direction = variance.signum() >= 0 ? "INWARD" : "OUTWARD";
            BigDecimal absVariance = variance.abs().setScale(3, RoundingMode.HALF_UP);
            BigDecimal rate = parseDecimal(strAt(physicalStockTableModel, r, 7)).setScale(2, RoundingMode.HALF_UP);
            BigDecimal varVal = parseDecimal(strAt(physicalStockTableModel, r, 8)).abs().setScale(2, RoundingMode.HALF_UP);
            if (varVal.signum() == 0 && rate.signum() > 0 && absVariance.signum() > 0) {
                varVal = absVariance.multiply(rate).setScale(2, RoundingMode.HALF_UP);
            }
            UUID godownId = resolveStorageGodownIdByName(godownName);
            List<BatchAllocationDto> batches = godownId != null || batchName != null
                ? List.of(new BatchAllocationDto(
                    null, godownId, godownName, null, batchName,
                    physicalCount, physicalCount, rate, varVal, null, null, Boolean.FALSE
                ))
                : List.of();
            outInv.add(new VoucherInventoryLineDto(
                null,
                lineNo++,
                null,
                item.id(),
                item.name(),
                direction,
                item.baseUomId(),
                item.baseUomSymbol(),
                physicalCount,
                physicalCount,
                rate,
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                varVal,
                null,
                null,
                null,
                null,
                Boolean.FALSE,
                batches,
                null,
                Boolean.FALSE,
                physicalCount,
                bookQty,
                variance
            ));
        }
    }

    private void buildQuickFallbackBalancedLines(
        List<VoucherLineCommand> outLines,
        String narration,
        boolean existingVoucherUpdate
    ) {
        BigDecimal dr = parseDecimal(voucherDebitField.getText());
        BigDecimal cr = parseDecimal(voucherCreditField.getText());
        BigDecimal amount = dr.signum() > 0 ? dr : cr;
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Enter at least one voucher line with a positive amount.");
        }
        UUID drLedgerId = voucherLedgerCombo.selectedId();
        if (drLedgerId == null) {
            LedgerDto found = findLedgerByName(voucherLedgerField.getText());
            drLedgerId = found != null ? found.id() : null;
        }
        if (drLedgerId == null && !loadedLedgers.isEmpty()) {
            drLedgerId = loadedLedgers.get(0).id();
        }
        UUID crLedgerId = null;
        for (LedgerDto candidate : loadedLedgers) {
            if (candidate.id() != null && !candidate.id().equals(drLedgerId)) {
                crLedgerId = candidate.id();
                break;
            }
        }
        if (crLedgerId == null) {
            crLedgerId = salesPurchaseLedgerCombo.selectedId() != null
                ? salesPurchaseLedgerCombo.selectedId()
                : drLedgerId;
        }
        if (drLedgerId == null || crLedgerId == null) {
            if (existingVoucherUpdate) {
                return;
            }
            throw new IllegalArgumentException("Load or select real company ledgers before saving a voucher.");
        }
        outLines.add(new VoucherLineCommand(1, "ACCOUNTING", drLedgerId, "DR", amount.setScale(2, RoundingMode.HALF_UP),
            null, null, null, null, null, Boolean.FALSE, null, blankToNull(narration), List.of(), List.of(), List.of()));
        outLines.add(new VoucherLineCommand(2, "ACCOUNTING", crLedgerId, "CR", amount.setScale(2, RoundingMode.HALF_UP),
            null, null, null, null, null, Boolean.FALSE, null, blankToNull(narration), List.of(), List.of(), List.of()));
    }

    // -------------------------------------------------------------------------
    // F10 Searchable Other Vouchers Picker Panel (GAP-W3-SWG-003)
    // -------------------------------------------------------------------------

    public record OtherVouchersPickerWidget(
        JPanel rootPanel,
        JTextField searchField,
        JCheckBox showInactiveCheckBox,
        JList<String> listWidget,
        List<MasterDtos.VoucherTypeDto> filteredEntries,
        Runnable confirmSelection
    ) {
    }

    public OtherVouchersPickerWidget buildOtherVouchersPickerWidget(
        Consumer<MasterDtos.VoucherTypeDto> onSelected
    ) {
        List<MasterDtos.VoucherTypeDto> catalog = buildUnifiedVoucherTypeCatalog();
        List<MasterDtos.VoucherTypeDto> filtered = new ArrayList<>();
        DefaultListModel<String> listModel = new DefaultListModel<>();

        JTextField searchField = new JTextField(26);
        searchField.setFont(theme.bodyFont(13));
        JCheckBox showInactive = new JCheckBox("Show Inactive", false);
        showInactive.setBackground(BrandSwingTheme.WHITE);

        JList<String> list = new JList<>(listModel);
        list.setFont(theme.bodyFont(13));
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        Runnable rebuild = () -> {
            String q = searchField.getText().trim().toLowerCase(Locale.ROOT);
            boolean includeInactive = showInactive.isSelected();
            filtered.clear();
            listModel.clear();
            for (MasterDtos.VoucherTypeDto vt : catalog) {
                if (!includeInactive && !vt.active()) {
                    continue;
                }
                String group = groupLabelForCategory(vt.category());
                String display = "[" + group + "] " + vt.name()
                    + (vt.shortcutKey() != null && !vt.shortcutKey().isBlank() ? " (" + vt.shortcutKey() + ")" : "")
                    + (!vt.active() ? " [INACTIVE]" : "");
                String hay = (vt.name() + " " + nonNull(vt.category()) + " " + group + " " + nonNull(vt.shortcutKey()))
                    .toLowerCase(Locale.ROOT);
                if (q.isEmpty() || hay.contains(q)) {
                    filtered.add(vt);
                    listModel.addElement(display);
                }
            }
            if (!filtered.isEmpty()) {
                list.setSelectedIndex(0);
            }
        };

        Runnable confirm = () -> {
            int idx = list.getSelectedIndex();
            if (idx >= 0 && idx < filtered.size() && onSelected != null) {
                onSelected.accept(filtered.get(idx));
            }
        };

        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                rebuild.run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                rebuild.run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                rebuild.run();
            }
        });
        showInactive.addActionListener(e -> rebuild.run());
        searchField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_DOWN && !filtered.isEmpty()) {
                    int next = Math.min(filtered.size() - 1, Math.max(0, list.getSelectedIndex() + 1));
                    list.setSelectedIndex(next);
                    list.ensureIndexIsVisible(next);
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_UP && !filtered.isEmpty()) {
                    int prev = Math.max(0, list.getSelectedIndex() - 1);
                    list.setSelectedIndex(prev);
                    list.ensureIndexIsVisible(prev);
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    e.consume();
                    confirm.run();
                }
            }
        });
        list.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    e.consume();
                    confirm.run();
                }
            }
        });

        rebuild.run();

        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBackground(BrandSwingTheme.WHITE);
        panel.setPreferredSize(new Dimension(560, 320));
        JPanel top = new JPanel(new BorderLayout(6, 0));
        top.setBackground(BrandSwingTheme.WHITE);
        top.add(new JLabel("Search Voucher Type:"), BorderLayout.WEST);
        top.add(searchField, BorderLayout.CENTER);
        top.add(showInactive, BorderLayout.EAST);
        panel.add(top, BorderLayout.NORTH);
        panel.add(new JScrollPane(list), BorderLayout.CENTER);

        return new OtherVouchersPickerWidget(panel, searchField, showInactive, list, filtered, confirm);
    }

    // -------------------------------------------------------------------------
    // Ctrl+I Tax Analysis & Rel 7.2 Tobacco Deemed MRP Preview (GAP-W3-SWG-005, GAP-W6-SWG-012)
    // -------------------------------------------------------------------------

    public record TobaccoMrpPreview(
        BigDecimal grossMrp,
        BigDecimal divisor,
        BigDecimal deemedAssessableValue,
        BigDecimal gstTaxAmount,
        BigDecimal cessAmount,
        BigDecimal totalTaxAmount
    ) {
    }

    /**
     * Computes exact Rel 7.2 Tobacco / Pan Masala Deemed MRP Valuation using {@link BigDecimal}
     * exclusively: {@code divisor = 100 + gstRatePct + cessRatePct},
     * {@code assessableValue = ROUND_HALF_UP(qty * declaredMrp * 100 / divisor, scale)},
     * {@code cess = ROUND_HALF_UP(assessableValue * cessRatePct / 100, scale) + ROUND_HALF_UP(qty * cessPerUnit, scale)}
     * ({@code ORACLE-STAT-003}, {@code GAP-W6-SWG-012}).
     */
    public static TobaccoMrpPreview computeTobaccoDeemedMrpPreview(
        BigDecimal qty,
        BigDecimal declaredMrp,
        BigDecimal gstRatePct,
        BigDecimal cessRatePct,
        BigDecimal cessPerUnit,
        int scale
    ) {
        BigDecimal safeQty = qty == null ? BigDecimal.ZERO : qty;
        BigDecimal safeMrp = declaredMrp == null ? BigDecimal.ZERO : declaredMrp;
        BigDecimal safeGst = gstRatePct == null ? BigDecimal.ZERO : gstRatePct;
        BigDecimal safeCessPct = cessRatePct == null ? BigDecimal.ZERO : cessRatePct;
        BigDecimal safeCessPerUnit = cessPerUnit == null ? BigDecimal.ZERO : cessPerUnit;
        BigDecimal hundred = new BigDecimal("100");
        BigDecimal grossMrp = safeQty.multiply(safeMrp).setScale(scale, RoundingMode.HALF_UP);
        BigDecimal divisor = hundred.add(safeGst).add(safeCessPct);
        BigDecimal assessable = divisor.signum() > 0
            ? grossMrp.multiply(hundred).divide(divisor, scale, RoundingMode.HALF_UP)
            : BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP);
        BigDecimal gstTax = assessable.multiply(safeGst).divide(hundred, scale, RoundingMode.HALF_UP);
        BigDecimal adValoremCess = assessable.multiply(safeCessPct).divide(hundred, scale, RoundingMode.HALF_UP);
        BigDecimal specificCess = safeQty.multiply(safeCessPerUnit).setScale(scale, RoundingMode.HALF_UP);
        BigDecimal totalCess = adValoremCess.add(specificCess).setScale(scale, RoundingMode.HALF_UP);
        BigDecimal totalTax = gstTax.add(totalCess).setScale(scale, RoundingMode.HALF_UP);
        return new TobaccoMrpPreview(grossMrp, divisor, assessable, gstTax, totalCess, totalTax);
    }

    public JPanel buildGstTaxAnalysisPanel(GstComputePreviewDto preview) {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBackground(BrandSwingTheme.WHITE);
        panel.setPreferredSize(new Dimension(840, 380));

        String header = "Supply Nature: " + nonNull(preview.supplyNature())
            + " (" + nonNull(preview.detailedSupplyNature()) + ")"
            + " | Origin: " + nonNull(preview.companyStateCode())
            + " -> POS: " + nonNull(preview.placeOfSupplyState());
        JLabel hdrLabel = new JLabel(header);
        hdrLabel.setFont(theme.headingFont(13));
        hdrLabel.setForeground(BrandSwingTheme.INK);
        panel.add(hdrLabel, BorderLayout.NORTH);

        DefaultTableModel breakupModel = new DefaultTableModel(
            new Object[]{"Line / Description", "HSN/SAC", "Rate Source", "GST / Cess %", "Assessable (\u20B9)", "CGST (\u20B9)", "SGST (\u20B9)", "IGST (\u20B9)", "Cess (\u20B9)", "Total Tax (\u20B9)"},
            0
        );
        for (GstComputePreviewDto.LineBreakup b : preview.lineBreakups()) {
            BigDecimal sgst = b.sgstUtgstAmount() != null ? b.sgstUtgstAmount() : b.sgstAmount();
            String desc = nonNull(b.description());
            if (b.isDeemedMrpValuation() && b.declaredMrp() != null) {
                desc = desc + " [MRP \u20B9 " + fmtAmt(b.declaredMrp()) + "]";
            }
            String rateCol = (b.gstRatePct() != null ? b.gstRatePct().toPlainString() + "%" : "0%")
                + (b.cessRatePct() != null && b.cessRatePct().signum() > 0
                    ? " +" + b.cessRatePct().toPlainString() + "%C" : "");
            breakupModel.addRow(new Object[]{
                desc,
                nonNull(b.hsnSacCode()),
                nonNull(b.rateSourceLevel()),
                rateCol,
                fmtAmt(b.assessableValue()),
                fmtAmt(b.cgstAmount()),
                fmtAmt(sgst),
                fmtAmt(b.igstAmount()),
                fmtAmt(b.cessAmount()),
                fmtAmt(b.totalTaxAmount())
            });
        }
        if (breakupModel.getRowCount() == 0) {
            for (GstComputePreviewDto.SlabTotal slab : preview.slabTotals()) {
                BigDecimal sgst = slab.sgstUtgstAmount() != null ? slab.sgstUtgstAmount() : slab.sgstAmount();
                breakupModel.addRow(new Object[]{
                    "Slab " + (slab.gstRatePct() != null ? slab.gstRatePct().toPlainString() + "%" : ""),
                    "-",
                    "SLAB_TOTAL",
                    slab.gstRatePct() != null ? slab.gstRatePct().toPlainString() + "%" : "0%",
                    fmtAmt(slab.assessableValue()),
                    fmtAmt(slab.cgstAmount()),
                    fmtAmt(sgst),
                    fmtAmt(slab.igstAmount()),
                    fmtAmt(slab.cessAmount()),
                    fmtAmt(slab.totalTaxAmount())
                });
            }
        }
        JTable table = new JTable(breakupModel);
        table.setFont(theme.amountFont(12));
        table.setRowHeight(22);
        panel.add(new JScrollPane(table), BorderLayout.CENTER);

        JLabel footer = new JLabel(
            "Assessable: \u20B9 " + fmtAmt(preview.totalAssessableValue())
                + " | CGST: \u20B9 " + fmtAmt(preview.totalCgst())
                + " | SGST: \u20B9 " + fmtAmt(preview.totalSgst())
                + " | IGST: \u20B9 " + fmtAmt(preview.totalIgst())
                + " | Cess: \u20B9 " + fmtAmt(preview.totalCess())
                + " | Total Tax: \u20B9 " + fmtAmt(preview.totalTax())
        );
        footer.setFont(theme.amountFont(13));
        footer.setForeground(BrandSwingTheme.FOLD);
        panel.add(footer, BorderLayout.SOUTH);
        return panel;
    }

    // -------------------------------------------------------------------------
    // Public State Accessors & Helpers
    // -------------------------------------------------------------------------

    public String activeVoucherTypeName() {
        return activeVoucherTypeName;
    }

    public String activeVoucherCategory() {
        return activeVoucherCategory;
    }

    public MasterDtos.VoucherTypeDto activeVoucherTypeDto() {
        return activeVoucherTypeDto;
    }

    public String activeMode() {
        return activeMode;
    }

    public boolean isOptionalFlag() {
        return optionalFlag;
    }

    public void setOptionalFlag(boolean optional) {
        this.optionalFlag = optional;
        updateFlagBadges();
    }

    public boolean isPostDatedFlag() {
        return postDatedFlag;
    }

    public void setPostDatedFlag(boolean postDated) {
        this.postDatedFlag = postDated;
        updateFlagBadges();
    }

    public UUID loadedVoucherId() {
        return loadedVoucherId;
    }

    public Long loadedVersionNo() {
        return loadedVersionNo;
    }

    public String loadedEtag() {
        return loadedEtag;
    }

    public void setLoadedVoucherMeta(UUID id, Long versionNo, String etag) {
        this.loadedVoucherId = id;
        this.loadedVersionNo = versionNo;
        this.loadedEtag = etag;
    }

    public UUID insertBeforeVoucherId() {
        return insertBeforeVoucherId;
    }

    public JTextField voucherDateField() {
        return voucherDateField;
    }

    public JLabel optionalBadgeLabel() {
        return optionalBadgeLabel;
    }

    public JLabel postDatedBadgeLabel() {
        return postDatedBadgeLabel;
    }

    public JLabel totalsFooterLabel() {
        return totalsFooterLabel;
    }

    public JLabel singleAccountBalanceLabel() {
        return singleAccountBalanceLabel;
    }

    public JLabel partyBalanceLabel() {
        return partyBalanceLabel;
    }

    public StrictMasterComboBox singleAccountCombo() {
        return singleAccountCombo;
    }

    public StrictMasterComboBox partyLedgerCombo() {
        return partyLedgerCombo;
    }

    public StrictMasterComboBox salesPurchaseLedgerCombo() {
        return salesPurchaseLedgerCombo;
    }

    public JTextField supplierInvoiceNoField() {
        return supplierInvoiceNoField;
    }

    public JTextField supplierInvoiceDateField() {
        return supplierInvoiceDateField;
    }

    public JTextField placeOfSupplyField() {
        return placeOfSupplyField;
    }

    public JCheckBox reverseChargeCheckBox() {
        return reverseChargeCheckBox;
    }

    public JCheckBox overrideCreditLimitCheckBox() {
        return overrideCreditLimitCheckBox;
    }

    public DefaultTableModel singleEntryTableModel() {
        return singleEntryTableModel;
    }

    public JTable singleEntryTable() {
        return singleEntryTable;
    }

    public DefaultTableModel doubleEntryTableModel() {
        return doubleEntryTableModel;
    }

    public JTable doubleEntryTable() {
        return doubleEntryTable;
    }

    public DefaultTableModel itemGridTableModel() {
        return itemGridTableModel;
    }

    public JTable itemGridTable() {
        return itemGridTable;
    }

    public DefaultTableModel additionalTaxTableModel() {
        return additionalTaxTableModel;
    }

    public JTable additionalTaxTable() {
        return additionalTaxTable;
    }

    public DefaultTableModel accountingServiceTableModel() {
        return accountingServiceTableModel;
    }

    public JTable accountingServiceTable() {
        return accountingServiceTable;
    }

    public DefaultTableModel stockSourceTableModel() {
        return stockSourceTableModel;
    }

    public JTable stockSourceTable() {
        return stockSourceTable;
    }

    public DefaultTableModel stockDestTableModel() {
        return stockDestTableModel;
    }

    public JTable stockDestTable() {
        return stockDestTable;
    }

    public FocusedGrid activeFocusedGrid() {
        return activeFocusedGrid;
    }

    public void setActiveFocusedGrid(FocusedGrid grid) {
        this.activeFocusedGrid = Objects.requireNonNull(grid);
    }

    public JPanel manufacturingHeaderPanel() {
        return manufacturingHeaderPanel;
    }

    public StrictMasterComboBox finishedProductCombo() {
        return finishedProductCombo;
    }

    public JComboBox<String> bomCombo() {
        return bomCombo;
    }

    public JComboBox<String> targetGodownCombo() {
        return targetGodownCombo;
    }

    public JTextField mfgQtyField() {
        return mfgQtyField;
    }

    public JLabel mfgCostSummaryLabel() {
        return mfgCostSummaryLabel;
    }

    public DefaultTableModel mfgCoProductsTableModel() {
        return mfgCoProductsTableModel;
    }

    public JTable mfgCoProductsTable() {
        return mfgCoProductsTable;
    }

    public DefaultTableModel mfgAdditionalCostsTableModel() {
        return mfgAdditionalCostsTableModel;
    }

    public JTable mfgAdditionalCostsTable() {
        return mfgAdditionalCostsTable;
    }

    public DefaultTableModel physicalStockTableModel() {
        return physicalStockTableModel;
    }

    public JTable physicalStockTable() {
        return physicalStockTable;
    }

    public JLabel physicalStockSummaryLabel() {
        return physicalStockSummaryLabel;
    }

    public JCheckBox allowOverFulfillmentCheckBox() {
        return allowOverFulfillmentCheckBox;
    }

    public List<BillAllocationDto> billAllocationsForRow(int row) {
        if (MODE_ITEM_INVOICE.equals(activeMode) || MODE_ACCOUNTING_INVOICE.equals(activeMode)) {
            return List.copyOf(partyBillAllocations);
        }
        return billAllocationsByRow.getOrDefault(row, List.of());
    }

    public List<CostAllocationDto> costAllocationsForRow(int row) {
        return costAllocationsByRow.getOrDefault(row, List.of());
    }

    public List<BankAllocationDto> bankAllocationsForRow(int row) {
        if (MODE_SINGLE_ENTRY.equals(activeMode) && row < 0) {
            return List.copyOf(singleHeaderBankAllocations);
        }
        return bankAllocationsByRow.getOrDefault(row, List.of());
    }

    public List<BatchAllocationDto> batchAllocationsForItemRow(int row) {
        return batchAllocationsByItemRow.getOrDefault(row, List.of());
    }

    public LedgerDto findLedgerByName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return ledgerByNameLower.get(name.trim().toLowerCase(Locale.ROOT));
    }

    public LedgerDto findLedgerById(UUID id) {
        return id == null ? null : ledgerById.get(id);
    }

    public MasterDtos.StockItemDto findStockItemByName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return stockItemByNameLower.get(name.trim().toLowerCase(Locale.ROOT));
    }

    public UUID selectedCompanyGstinId() {
        int idx = companyGstinCombo.getSelectedIndex();
        if (idx > 0 && idx - 1 < loadedGstRegistrations.size()) {
            return loadedGstRegistrations.get(idx - 1).id();
        }
        return null;
    }

    public static String canonicalStockMovementDirection(String category) {
        if (category == null) {
            return "OUTWARD";
        }
        String norm = category.trim().toUpperCase(Locale.ROOT);
        if (INWARD_STOCK_CATEGORIES.contains(norm)) {
            return "INWARD";
        }
        return "OUTWARD";
    }

    /**
     * Returns whether the voucher category belongs to the commercial sales side
     * (matching Web {@code isSalesSideInvoice()}): {@code SALES}, {@code CREDIT_NOTE} (Sales Return),
     * {@code SALES_ORDER}, {@code DELIVERY_NOTE}, {@code REJECTIONS_IN} fall back to
     * {@code defaultSalesLedgerId}, whereas {@code PURCHASE}, {@code DEBIT_NOTE} (Purchase Return),
     * {@code PURCHASE_ORDER}, {@code RECEIPT_NOTE}, {@code REJECTIONS_OUT} fall back to
     * {@code defaultPurchaseLedgerId} ({@code DEFECT-W3-003}).
     */
    public static boolean isSalesSideCommercialCategory(String category) {
        if (category == null) {
            return true;
        }
        return switch (category.trim().toUpperCase(Locale.ROOT)) {
            case "SALES", "CREDIT_NOTE", "SALES_ORDER", "DELIVERY_NOTE", "REJECTIONS_IN", "REJECTION_IN" -> true;
            default -> false;
        };
    }

    public static String canonicalGstDutySide(String category) {
        if (category == null) {
            return "CR";
        }
        return switch (category.trim().toUpperCase(Locale.ROOT)) {
            case "PURCHASE", "CREDIT_NOTE" -> "DR";
            case "SALES", "DEBIT_NOTE" -> "CR";
            default -> "CR";
        };
    }

    public static BigDecimal computeItemLineAmount(
        BigDecimal qty,
        BigDecimal rate,
        BigDecimal discPct,
        BigDecimal discAmt
    ) {
        BigDecimal q = qty == null ? BigDecimal.ZERO : qty;
        BigDecimal r = rate == null ? BigDecimal.ZERO : rate;
        BigDecimal dp = discPct == null ? BigDecimal.ZERO : discPct;
        BigDecimal da = discAmt == null ? BigDecimal.ZERO : discAmt;
        BigDecimal gross = q.multiply(r);
        BigDecimal pctDiscount = gross.multiply(dp).divide(ONE_HUNDRED, 6, RoundingMode.HALF_UP);
        BigDecimal net = gross.subtract(pctDiscount).subtract(da);
        return net.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Exact {@link BigDecimal} two-way back-calculation of {@code Rate} when user directly edits
     * {@code Amount} on an Item Invoice row ({@code WF-VCH-004}, {@code GAP-W3-SWG-002}).
     */
    public static BigDecimal backCalculateItemRate(
        BigDecimal amount,
        BigDecimal qty,
        BigDecimal discPct,
        BigDecimal discAmt
    ) {
        if (qty == null || qty.signum() <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal a = amount == null ? BigDecimal.ZERO : amount;
        BigDecimal da = discAmt == null ? BigDecimal.ZERO : discAmt;
        BigDecimal dp = discPct == null ? BigDecimal.ZERO : discPct;
        BigDecimal factor = BigDecimal.ONE.subtract(dp.divide(ONE_HUNDRED, 10, RoundingMode.HALF_UP));
        if (factor.signum() <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal denom = qty.multiply(factor);
        return a.add(da).divide(denom, 2, RoundingMode.HALF_UP);
    }

    // -------------------------------------------------------------------------
    // Private UI Builders & Grid Listeners
    // -------------------------------------------------------------------------

    private JPanel buildSingleEntryCard() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.setBackground(BrandSwingTheme.WHITE);
        JPanel acctBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        acctBar.setBackground(BrandSwingTheme.PAPER);
        acctBar.add(new JLabel("Account (Cash / Bank):"));
        acctBar.add(singleAccountCombo);
        acctBar.add(singleAccountBalanceLabel);
        JButton addRowBtn = theme.createStyledActionButton("+ Add Particulars", StateTokenRole.ACTION_SECONDARY);
        addRowBtn.addActionListener(e -> addSingleEntryRow("", BigDecimal.ZERO, ""));
        acctBar.add(addRowBtn);
        p.add(acctBar, BorderLayout.NORTH);
        p.add(new JScrollPane(singleEntryTable), BorderLayout.CENTER);
        return p;
    }

    private JPanel buildDoubleEntryCard() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.setBackground(BrandSwingTheme.WHITE);
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        bar.setBackground(BrandSwingTheme.PAPER);
        JButton addRowBtn = theme.createStyledActionButton("+ Add Line (Auto Residual)", StateTokenRole.ACTION_SECONDARY);
        addRowBtn.addActionListener(e -> addDoubleEntryRowWithResidual(""));
        bar.add(addRowBtn);
        p.add(bar, BorderLayout.NORTH);
        p.add(new JScrollPane(doubleEntryTable), BorderLayout.CENTER);
        return p;
    }

    private JPanel buildItemInvoiceCard() {
        JPanel itemPane = new JPanel(new BorderLayout(4, 4));
        itemPane.setBackground(BrandSwingTheme.WHITE);
        JPanel itemBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        itemBar.setBackground(BrandSwingTheme.PAPER);
        itemBar.add(new JLabel("Item Grid (per/UOM auto-skips; Order/Tracking/Due On):"));
        JButton addItemBtn = theme.createStyledActionButton("+ Add Item", StateTokenRole.ACTION_SECONDARY);
        addItemBtn.addActionListener(e -> addItemInvoiceRow("", BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
        JButton linkOrderBtn = theme.createStyledActionButton("Link Open Order [Alt+Shift+O]", StateTokenRole.ACTION_SECONDARY);
        linkOrderBtn.addActionListener(e -> triggerOpenOrderPicker());
        itemBar.add(addItemBtn);
        itemBar.add(linkOrderBtn);
        itemBar.add(allowOverFulfillmentCheckBox);
        itemPane.add(itemBar, BorderLayout.NORTH);
        itemPane.add(new JScrollPane(itemGridTable), BorderLayout.CENTER);

        JPanel taxPane = new JPanel(new BorderLayout(4, 4));
        taxPane.setBackground(BrandSwingTheme.WHITE);
        JPanel taxBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        taxBar.setBackground(BrandSwingTheme.PAPER);
        taxBar.add(new JLabel("Additional & GST Tax Ledgers:"));
        JButton addTaxBtn = theme.createStyledActionButton("+ Add Tax/Ledger", StateTokenRole.ACTION_SECONDARY);
        addTaxBtn.addActionListener(e -> addAdditionalOrTaxLedgerRow("", null, BigDecimal.ZERO, canonicalGstDutySide(activeVoucherCategory), false));
        taxBar.add(addTaxBtn);
        taxPane.add(taxBar, BorderLayout.NORTH);
        taxPane.add(new JScrollPane(additionalTaxTable), BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, itemPane, taxPane);
        split.setResizeWeight(0.65);
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.add(split, BorderLayout.CENTER);
        return wrapper;
    }

    private JPanel buildAccountingInvoiceCard() {
        JPanel svcPane = new JPanel(new BorderLayout(4, 4));
        svcPane.setBackground(BrandSwingTheme.WHITE);
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        bar.setBackground(BrandSwingTheme.PAPER);
        bar.add(new JLabel("Accounting / Service Invoice Lines:"));
        JButton addSvcBtn = theme.createStyledActionButton("+ Add Service Line", StateTokenRole.ACTION_SECONDARY);
        addSvcBtn.addActionListener(e -> addAccountingServiceRow("", "", null, BigDecimal.ZERO));
        bar.add(addSvcBtn);
        svcPane.add(bar, BorderLayout.NORTH);
        svcPane.add(new JScrollPane(accountingServiceTable), BorderLayout.CENTER);
        return svcPane;
    }

    private JPanel buildManufacturingHeader() {
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        controls.setBackground(BrandSwingTheme.PAPER);
        controls.add(new JLabel("Finished Product:"));
        controls.add(finishedProductCombo);
        controls.add(new JLabel("BOM:"));
        controls.add(bomCombo);
        controls.add(new JLabel("Target Godown:"));
        controls.add(targetGodownCombo);
        controls.add(new JLabel("Qty to Mfg:"));
        controls.add(mfgQtyField);
        JButton expandBomBtn = theme.createStyledActionButton("Expand BOM Preview [Alt+B]", StateTokenRole.ACTION_PRIMARY);
        expandBomBtn.addActionListener(e -> triggerBomPreview());
        controls.add(expandBomBtn);

        JPanel wrapper = new JPanel(new BorderLayout(4, 2));
        wrapper.setBackground(BrandSwingTheme.PAPER);
        wrapper.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        wrapper.add(controls, BorderLayout.NORTH);
        wrapper.add(mfgCostSummaryLabel, BorderLayout.SOUTH);
        wrapper.setVisible(false);
        return wrapper;
    }

    private JPanel buildManufacturingSubTablesPanel() {
        JPanel coProdPane = new JPanel(new BorderLayout(4, 2));
        coProdPane.setBackground(BrandSwingTheme.WHITE);
        JPanel coBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        coBar.setBackground(BrandSwingTheme.PAPER);
        coBar.add(new JLabel("Co-Products / By-Products / Scrap (INWARD):"));
        JButton addCoBtn = theme.createStyledActionButton("+ Add Co-Product/Scrap", StateTokenRole.ACTION_SECONDARY);
        addCoBtn.addActionListener(e -> {
            mfgCoProductsTableModel.addRow(new Object[]{
                "", "BY_PRODUCT", selectedTargetStorageGodownName(), "0.00", "1.000", "0.00", "0.00"
            });
            markDirty();
        });
        coBar.add(addCoBtn);
        coProdPane.add(coBar, BorderLayout.NORTH);
        coProdPane.add(new JScrollPane(mfgCoProductsTable), BorderLayout.CENTER);

        JPanel addlPane = new JPanel(new BorderLayout(4, 2));
        addlPane.setBackground(BrandSwingTheme.WHITE);
        JPanel addlBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        addlBar.setBackground(BrandSwingTheme.PAPER);
        addlBar.add(new JLabel("Additional Manufacturing Costs:"));
        JButton addCostBtn = theme.createStyledActionButton("+ Add Cost", StateTokenRole.ACTION_SECONDARY);
        addCostBtn.addActionListener(e -> addManufacturingAdditionalCostRow("", "Overhead", "FIXED_AMOUNT", BigDecimal.ZERO, BigDecimal.ZERO));
        JButton recalcBtn = theme.createStyledActionButton("Re-Preview [Alt+B]", StateTokenRole.ACTION_SECONDARY);
        recalcBtn.addActionListener(e -> triggerBomPreview());
        addlBar.add(addCostBtn);
        addlBar.add(recalcBtn);
        addlPane.add(addlBar, BorderLayout.NORTH);
        addlPane.add(new JScrollPane(mfgAdditionalCostsTable), BorderLayout.CENTER);

        JSplitPane subSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, coProdPane, addlPane);
        subSplit.setResizeWeight(0.5);
        subSplit.setPreferredSize(new Dimension(900, 150));

        JPanel container = new JPanel(new BorderLayout());
        container.add(subSplit, BorderLayout.CENTER);
        return container;
    }

    private JPanel buildStockJournalCard() {
        JPanel srcPane = new JPanel(new BorderLayout(4, 4));
        srcPane.setBackground(BrandSwingTheme.WHITE);
        JPanel srcBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        srcBar.setBackground(BrandSwingTheme.PAPER);
        srcBar.add(new JLabel("Source (Consumption - OUTWARD)"));
        JButton addSrc = theme.createStyledActionButton("+ Add Source", StateTokenRole.ACTION_SECONDARY);
        addSrc.addActionListener(e -> addStockSourceRow("", selectedTargetStorageGodownName(), "", BigDecimal.ONE, BigDecimal.ZERO));
        srcBar.add(addSrc);
        srcPane.add(srcBar, BorderLayout.NORTH);
        srcPane.add(new JScrollPane(stockSourceTable), BorderLayout.CENTER);

        JPanel dstPane = new JPanel(new BorderLayout(4, 4));
        dstPane.setBackground(BrandSwingTheme.WHITE);
        JPanel dstBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        dstBar.setBackground(BrandSwingTheme.PAPER);
        dstBar.add(new JLabel("Destination (Production - INWARD)"));
        JButton addDst = theme.createStyledActionButton("+ Add Dest", StateTokenRole.ACTION_SECONDARY);
        addDst.addActionListener(e -> addStockDestRow("", selectedTargetStorageGodownName(), "", BigDecimal.ONE, BigDecimal.ZERO));
        dstBar.add(addDst);
        dstPane.add(dstBar, BorderLayout.NORTH);
        dstPane.add(new JScrollPane(stockDestTable), BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, srcPane, dstPane);
        split.setResizeWeight(0.5);

        JPanel wrapper = new JPanel(new BorderLayout(4, 4));
        wrapper.setBackground(BrandSwingTheme.WHITE);
        wrapper.add(manufacturingHeaderPanel, BorderLayout.NORTH);
        wrapper.add(split, BorderLayout.CENTER);
        wrapper.add(mfgSubTablesPanel, BorderLayout.SOUTH);
        return wrapper;
    }

    private JPanel buildPhysicalStockCard() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.setBackground(BrandSwingTheme.WHITE);

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        bar.setBackground(BrandSwingTheme.PAPER);
        bar.add(new JLabel("Physical Stock Verification [Ctrl+F7] — Enter Actual Count (>= 0, incl. 0):"));
        JButton addRowBtn = theme.createStyledActionButton("+ Add Stock Count", StateTokenRole.ACTION_SECONDARY);
        addRowBtn.addActionListener(e -> addPhysicalStockRow("", selectedTargetStorageGodownName(), "", BigDecimal.ZERO));
        JButton previewBtn = theme.createStyledActionButton("Preview Variance [Ctrl+Alt+V]", StateTokenRole.ACTION_PRIMARY);
        previewBtn.addActionListener(e -> triggerPhysicalStockPreview());
        bar.add(addRowBtn);
        bar.add(previewBtn);

        JPanel north = new JPanel(new BorderLayout(4, 2));
        north.setBackground(BrandSwingTheme.PAPER);
        north.add(bar, BorderLayout.NORTH);
        north.add(physicalStockSummaryLabel, BorderLayout.SOUTH);

        p.add(north, BorderLayout.NORTH);
        p.add(new JScrollPane(physicalStockTable), BorderLayout.CENTER);
        return p;
    }

    private JTable createGridTable(DefaultTableModel model, FocusedGrid gridKind) {
        JTable table = new JTable(model);
        table.setFont(theme.amountFont(13));
        table.setRowHeight(24);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                this.activeFocusedGrid = gridKind;
            }
        });
        return table;
    }

    private JTable createItemInvoiceTable(DefaultTableModel model) {
        JTable table = createGridTable(model, FocusedGrid.ITEM_LINES);
        table.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER || e.getKeyCode() == KeyEvent.VK_TAB) {
                    int row = table.getSelectedRow();
                    int col = table.getSelectedColumn();
                    // Auto-skip col 4 (per / UOM) when stock item has no alternate UOM
                    if (col == 3 && row >= 0 && shouldSkipUomCellForItemRow(row)) {
                        e.consume();
                        table.changeSelection(row, 5, false, false);
                    }
                }
            }
        });
        return table;
    }

    private void onSingleEntryTableChanged(TableModelEvent event) {
        if (updatingGrid || event.getType() != TableModelEvent.UPDATE) {
            return;
        }
        int row = event.getFirstRow();
        if (row >= 0 && event.getColumn() == 0) {
            LedgerDto l = findLedgerByName(strAt(singleEntryTableModel, row, 0));
            if (l != null) {
                updatingGrid = true;
                try {
                    singleEntryTableModel.setValueAt(formatLedgerBalance(l), row, 2);
                } finally {
                    updatingGrid = false;
                }
            }
        }
        markDirty();
        recomputeRunningTotals();
    }

    private void onDoubleEntryTableChanged(TableModelEvent event) {
        if (updatingGrid || event.getType() != TableModelEvent.UPDATE) {
            return;
        }
        int row = event.getFirstRow();
        int col = event.getColumn();
        if (row >= 0 && (col == 2 || col == 3)) {
            updatingGrid = true;
            try {
                if (col == 2) {
                    BigDecimal dr = parseDecimal(strAt(doubleEntryTableModel, row, 2));
                    if (dr.signum() > 0) {
                        doubleEntryTableModel.setValueAt("DR", row, 0);
                        doubleEntryTableModel.setValueAt("0.00", row, 3);
                    }
                } else {
                    BigDecimal cr = parseDecimal(strAt(doubleEntryTableModel, row, 3));
                    if (cr.signum() > 0) {
                        doubleEntryTableModel.setValueAt("CR", row, 0);
                        doubleEntryTableModel.setValueAt("0.00", row, 2);
                    }
                }
            } finally {
                updatingGrid = false;
            }
        }
        markDirty();
        recomputeRunningTotals();
    }

    private void onItemGridTableChanged(TableModelEvent event) {
        if (updatingGrid || event.getType() != TableModelEvent.UPDATE || event.getFirstRow() < 0) {
            return;
        }
        int row = event.getFirstRow();
        int col = event.getColumn();
        updatingGrid = true;
        try {
            if (col == 0) {
                MasterDtos.StockItemDto item = findStockItemByName(strAt(itemGridTableModel, row, 0));
                if (item != null) {
                    itemGridTableModel.setValueAt(nonNull(item.baseUomSymbol()), row, 4);
                    itemGridTableModel.setValueAt(nonNull(item.hsnSacCode()), row, 8);
                    itemGridTableModel.setValueAt(
                        item.gstRatePct() != null ? item.gstRatePct().toPlainString() : "", row, 9
                    );
                    if (parseDecimal(strAt(itemGridTableModel, row, 3)).signum() == 0
                        && item.standardSellingPrice() != null) {
                        itemGridTableModel.setValueAt(fmtAmt(item.standardSellingPrice()), row, 3);
                    }
                    if (itemGridTableModel.getColumnCount() > 13
                        && item.isTobaccoMrpItem()
                        && item.mrpPerUnit() != null
                        && parseDecimal(strAt(itemGridTableModel, row, 13)).signum() == 0) {
                        itemGridTableModel.setValueAt(fmtAmt(item.mrpPerUnit()), row, 13);
                    }
                }
            }
            BigDecimal qty = parseDecimal(strAt(itemGridTableModel, row, 2));
            BigDecimal rate = parseDecimal(strAt(itemGridTableModel, row, 3));
            BigDecimal discPct = parseDecimal(strAt(itemGridTableModel, row, 5));
            BigDecimal discAmt = parseDecimal(strAt(itemGridTableModel, row, 6));
            if (col == 7) {
                // Two-way Amount -> Rate back-calculation!
                BigDecimal editedAmt = parseDecimal(strAt(itemGridTableModel, row, 7));
                BigDecimal backRate = backCalculateItemRate(editedAmt, qty, discPct, discAmt);
                itemGridTableModel.setValueAt(fmtAmt(backRate), row, 3);
            } else if (col == 0 || col == 2 || col == 3 || col == 5 || col == 6) {
                BigDecimal computed = computeItemLineAmount(qty, rate, discPct, discAmt);
                itemGridTableModel.setValueAt(fmtAmt(computed), row, 7);
            }
        } finally {
            updatingGrid = false;
        }
        markDirty();
        recomputeRunningTotals();
    }

    private void onAdditionalTaxTableChanged(TableModelEvent event) {
        if (updatingGrid || event.getType() != TableModelEvent.UPDATE || event.getFirstRow() < 0) {
            return;
        }
        int row = event.getFirstRow();
        int col = event.getColumn();
        if (col == 2) {
            LedgerDto ledger = findLedgerByName(strAt(additionalTaxTableModel, row, 0));
            if (ledger != null && isGstDutyLedger(ledger)) {
                updatingGrid = true;
                try {
                    additionalTaxTableModel.setValueAt("YES", row, 4);
                } finally {
                    updatingGrid = false;
                }
            }
        }
        markDirty();
        recomputeRunningTotals();
    }

    private void onStockSourceChanged(TableModelEvent event) {
        if (updatingGrid || event.getType() != TableModelEvent.UPDATE || event.getFirstRow() < 0) {
            return;
        }
        recomputeStockRowAmount(stockSourceTableModel, event.getFirstRow(), event.getColumn());
        markDirty();
        recomputeRunningTotals();
    }

    private void onStockDestChanged(TableModelEvent event) {
        if (updatingGrid || event.getType() != TableModelEvent.UPDATE || event.getFirstRow() < 0) {
            return;
        }
        recomputeStockRowAmount(stockDestTableModel, event.getFirstRow(), event.getColumn());
        markDirty();
        recomputeRunningTotals();
    }

    private void onMfgCoProductsChanged(TableModelEvent event) {
        if (updatingGrid || event.getType() != TableModelEvent.UPDATE || event.getFirstRow() < 0) {
            return;
        }
        int row = event.getFirstRow();
        int col = event.getColumn();
        if (col == 4 || col == 5) {
            updatingGrid = true;
            try {
                BigDecimal qty = parseDecimal(strAt(mfgCoProductsTableModel, row, 4));
                BigDecimal rate = parseDecimal(strAt(mfgCoProductsTableModel, row, 5));
                mfgCoProductsTableModel.setValueAt(fmtAmt(qty.multiply(rate)), row, 6);
            } finally {
                updatingGrid = false;
            }
        }
        markDirty();
        recomputeRunningTotals();
    }

    private void onPhysicalStockTableChanged(TableModelEvent event) {
        if (updatingGrid || event.getType() != TableModelEvent.UPDATE || event.getFirstRow() < 0) {
            return;
        }
        int row = event.getFirstRow();
        int col = event.getColumn();
        if (col == 4) {
            updatingGrid = true;
            try {
                BigDecimal book = parseDecimal(strAt(physicalStockTableModel, row, 3));
                BigDecimal counted = parseDecimal(strAt(physicalStockTableModel, row, 4));
                BigDecimal variance = counted.subtract(book);
                String dir = variance.signum() == 0
                    ? "MATCH"
                    : (variance.signum() > 0 ? "SURPLUS (INWARD)" : "SHORTAGE (OUTWARD)");
                BigDecimal rate = parseDecimal(strAt(physicalStockTableModel, row, 7));
                physicalStockTableModel.setValueAt(fmtQty(variance), row, 5);
                physicalStockTableModel.setValueAt(dir, row, 6);
                physicalStockTableModel.setValueAt(fmtAmt(variance.multiply(rate)), row, 8);
            } finally {
                updatingGrid = false;
            }
        }
        markDirty();
        recomputeRunningTotals();
    }

    private void recomputeStockRowAmount(DefaultTableModel model, int row, int col) {
        if (col == 3 || col == 4) {
            updatingGrid = true;
            try {
                BigDecimal qty = parseDecimal(strAt(model, row, 3));
                BigDecimal rate = parseDecimal(strAt(model, row, 4));
                model.setValueAt(fmtAmt(qty.multiply(rate)), row, 5);
            } finally {
                updatingGrid = false;
            }
        }
    }

    private void onSingleAccountSelected(StrictMasterComboBox.MasterOption opt) {
        if (opt == null || opt.id() == null) {
            singleAccountBalanceLabel.setText("Cur Bal: \u20B9 0.00 Dr");
            return;
        }
        LedgerDto l = ledgerById.get(opt.id());
        singleAccountBalanceLabel.setText(l != null ? "Cur Bal: " + formatLedgerBalance(l) : "Cur Bal: \u20B9 0.00 Dr");
    }

    private void onPartyLedgerSelected(StrictMasterComboBox.MasterOption opt) {
        if (opt == null || opt.id() == null) {
            partyBalanceLabel.setText("Cur Bal: \u20B9 0.00 Dr");
            return;
        }
        LedgerDto l = ledgerById.get(opt.id());
        if (l != null) {
            partyBalanceLabel.setText("Cur Bal: " + formatLedgerBalance(l));
            if (l.stateCode() != null && !l.stateCode().isBlank()) {
                placeOfSupplyField.setText(l.stateCode());
            }
        }
    }

    public void recomputeRunningTotals() {
        BigDecimal totalDr = BigDecimal.ZERO;
        BigDecimal totalCr = BigDecimal.ZERO;

        if (MODE_SINGLE_ENTRY.equals(activeMode)) {
            BigDecimal sum = BigDecimal.ZERO;
            for (int r = 0; r < singleEntryTableModel.getRowCount(); r++) {
                sum = sum.add(parseDecimal(strAt(singleEntryTableModel, r, 1)));
            }
            totalDr = sum;
            totalCr = sum;
        } else if (MODE_ITEM_INVOICE.equals(activeMode)) {
            BigDecimal itemsTotal = BigDecimal.ZERO;
            for (int r = 0; r < itemGridTableModel.getRowCount(); r++) {
                itemsTotal = itemsTotal.add(parseDecimal(strAt(itemGridTableModel, r, 7)));
            }
            String revSide = canonicalGstDutySide(activeVoucherCategory);
            BigDecimal grand = itemsTotal;
            for (int r = 0; r < additionalTaxTableModel.getRowCount(); r++) {
                BigDecimal amt = parseDecimal(strAt(additionalTaxTableModel, r, 2));
                String side = strAt(additionalTaxTableModel, r, 3).toUpperCase(Locale.ROOT);
                grand = side.equals(revSide) ? grand.add(amt) : grand.subtract(amt);
            }
            totalDr = grand.max(BigDecimal.ZERO);
            totalCr = totalDr;
        } else if (MODE_ACCOUNTING_INVOICE.equals(activeMode)) {
            BigDecimal sum = BigDecimal.ZERO;
            for (int r = 0; r < accountingServiceTableModel.getRowCount(); r++) {
                sum = sum.add(parseDecimal(strAt(accountingServiceTableModel, r, 3)));
            }
            String revSide = canonicalGstDutySide(activeVoucherCategory);
            for (int r = 0; r < additionalTaxTableModel.getRowCount(); r++) {
                BigDecimal amt = parseDecimal(strAt(additionalTaxTableModel, r, 2));
                String side = strAt(additionalTaxTableModel, r, 3).toUpperCase(Locale.ROOT);
                sum = side.equals(revSide) ? sum.add(amt) : sum.subtract(amt);
            }
            totalDr = sum.max(BigDecimal.ZERO);
            totalCr = totalDr;
        } else if (MODE_PHYSICAL_STOCK.equals(activeMode)) {
            BigDecimal totalVarQty = BigDecimal.ZERO;
            BigDecimal totalVarVal = BigDecimal.ZERO;
            for (int r = 0; r < physicalStockTableModel.getRowCount(); r++) {
                BigDecimal variance = parseDecimal(strAt(physicalStockTableModel, r, 5));
                BigDecimal varVal = parseDecimal(strAt(physicalStockTableModel, r, 8));
                totalVarQty = totalVarQty.add(variance);
                totalVarVal = totalVarVal.add(varVal);
                if (varVal.signum() >= 0) {
                    totalDr = totalDr.add(varVal);
                } else {
                    totalCr = totalCr.add(varVal.abs());
                }
            }
            totalsFooterLabel.setText(
                "Physical Stock Net Variance Qty: " + fmtQty(totalVarQty)
                    + " | Net Variance Value: \u20B9 " + fmtAmt(totalVarVal)
            );
            totalsFooterLabel.setForeground(BrandSwingTheme.FOLD);
            return;
        } else if (MODE_STOCK_JOURNAL.equals(activeMode) || MODE_MANUFACTURING_JOURNAL.equals(activeMode)) {
            for (int r = 0; r < stockSourceTableModel.getRowCount(); r++) {
                totalCr = totalCr.add(parseDecimal(strAt(stockSourceTableModel, r, 5)));
            }
            for (int r = 0; r < stockDestTableModel.getRowCount(); r++) {
                totalDr = totalDr.add(parseDecimal(strAt(stockDestTableModel, r, 5)));
            }
            if (MODE_MANUFACTURING_JOURNAL.equals(activeMode)) {
                for (int r = 0; r < mfgCoProductsTableModel.getRowCount(); r++) {
                    totalDr = totalDr.add(parseDecimal(strAt(mfgCoProductsTableModel, r, 6)));
                }
            }
        } else {
            BigDecimal[] sums = computeDoubleEntrySums();
            totalDr = sums[0];
            totalCr = sums[1];
        }

        BigDecimal diff = totalDr.subtract(totalCr).abs();
        totalsFooterLabel.setText(
            "Dr: \u20B9 " + fmtAmt(totalDr)
                + " | Cr: \u20B9 " + fmtAmt(totalCr)
                + " | Diff: \u20B9 " + fmtAmt(diff)
        );
        totalsFooterLabel.setForeground(diff.compareTo(BigDecimal.ZERO) == 0 ? BrandSwingTheme.FOLD : BrandSwingTheme.ERROR);
    }

    private BigDecimal[] computeDoubleEntrySums() {
        BigDecimal dr = BigDecimal.ZERO;
        BigDecimal cr = BigDecimal.ZERO;
        for (int r = 0; r < doubleEntryTableModel.getRowCount(); r++) {
            dr = dr.add(parseDecimal(strAt(doubleEntryTableModel, r, 2)));
            cr = cr.add(parseDecimal(strAt(doubleEntryTableModel, r, 3)));
        }
        return new BigDecimal[]{dr, cr};
    }

    private void clearAllGridData() {
        updatingGrid = true;
        try {
            singleEntryTableModel.setRowCount(0);
            doubleEntryTableModel.setRowCount(0);
            itemGridTableModel.setRowCount(0);
            additionalTaxTableModel.setRowCount(0);
            accountingServiceTableModel.setRowCount(0);
            stockSourceTableModel.setRowCount(0);
            stockDestTableModel.setRowCount(0);
            mfgCoProductsTableModel.setRowCount(0);
            mfgAdditionalCostsTableModel.setRowCount(0);
            physicalStockTableModel.setRowCount(0);
            billAllocationsByRow.clear();
            costAllocationsByRow.clear();
            bankAllocationsByRow.clear();
            batchAllocationsByItemRow.clear();
            linkedInwardAllocIdByItemRow.clear();
            allowOverFulfillmentByItemRow.clear();
            allowOverFulfillmentCheckBox.setSelected(false);
            singleHeaderBankAllocations = List.of();
            partyBillAllocations = List.of();
        } finally {
            updatingGrid = false;
        }
    }

    private void updateFlagBadges() {
        optionalBadgeLabel.setVisible(optionalFlag);
        postDatedBadgeLabel.setVisible(postDatedFlag);
        insertBeforeBadgeLabel.setVisible(insertBeforeVoucherId != null);
    }

    private void applyVoucherTypePolicyUi(MasterDtos.VoucherTypeDto dto) {
        String policy = dto.approvalPolicy() != null && !dto.approvalPolicy().isBlank()
            ? dto.approvalPolicy()
            : "SINGLE_STEP";
        approvalPolicyBadgeLabel.setText(policy);
        String method = dto.numberingMethod() == null ? "" : dto.numberingMethod().toUpperCase(Locale.ROOT);
        boolean editable = "MANUAL".equals(method) || "AUTOMATIC_MANUAL_OVERRIDE".equals(method) || method.isEmpty();
        voucherNumberField.setEditable(editable);
    }

    private String resolveCanonicalPostingNature() {
        if ("MEMORANDUM".equals(activeVoucherCategory)) {
            return "MEMORANDUM";
        }
        if ("REVERSING_JOURNAL".equals(activeVoucherCategory)) {
            return "REVERSING_JOURNAL";
        }
        return optionalFlag ? "OPTIONAL" : "NORMAL";
    }

    private static String toWirePersistedView(String mode) {
        if (mode == null || mode.isBlank()) {
            return "AS_VOUCHER";
        }
        return switch (mode.toUpperCase(Locale.ROOT)) {
            case MODE_SINGLE_ENTRY -> "SINGLE_ENTRY";
            case MODE_STOCK_JOURNAL -> "STOCK_JOURNAL";
            case MODE_MANUFACTURING_JOURNAL -> "MANUFACTURING_JOURNAL";
            case MODE_ITEM_INVOICE, MODE_PHYSICAL_STOCK -> "ITEM_INVOICE";
            case MODE_ACCOUNTING_INVOICE -> "ACCOUNTING_INVOICE";
            default -> "AS_VOUCHER";
        };
    }

    private UUID resolveStorageGodownIdByName(String godownName) {
        if (godownName != null && !godownName.isBlank()) {
            for (MasterDtos.GodownDto g : storageGodownChoices) {
                if (g.name() != null && g.name().equalsIgnoreCase(godownName.trim())) {
                    return g.id();
                }
            }
            for (MasterDtos.GodownDto g : loadedGodowns) {
                if (g.name() != null && g.name().equalsIgnoreCase(godownName.trim())) {
                    if (!g.allowStorageOfMaterials()) {
                        throw new IllegalArgumentException(
                            "Godown '" + g.name() + "' does not allow storage of materials."
                        );
                    }
                    return g.id();
                }
            }
        }
        return storageGodownChoices.isEmpty() ? null : storageGodownChoices.get(0).id();
    }

    private String resolveGodownNameById(UUID godownId, String fallback) {
        if (godownId != null) {
            for (MasterDtos.GodownDto g : loadedGodowns) {
                if (godownId.equals(g.id()) && g.name() != null) {
                    return g.name();
                }
            }
        }
        return fallback == null ? "" : fallback;
    }

    private void selectBomById(UUID bomId) {
        if (bomId == null) {
            return;
        }
        for (int i = 0; i < filteredBoms.size(); i++) {
            if (bomId.equals(filteredBoms.get(i).id())) {
                bomCombo.setSelectedIndex(i + 1);
                return;
            }
        }
        for (MasterDtos.BomDto bom : loadedBoms) {
            if (bomId.equals(bom.id())) {
                filteredBoms.clear();
                bomCombo.removeAllItems();
                bomCombo.addItem("-- Select BOM --");
                filteredBoms.add(bom);
                bomCombo.addItem(bom.bomName() + " (" + nonNull(bom.stockItemName()) + ")");
                bomCombo.setSelectedIndex(1);
                return;
            }
        }
    }

    private void requestSubAllocation(Consumer<Integer> handler) {
        if (handler == null) {
            return;
        }
        JTable table = tableForFocusedGrid();
        int row = table != null ? table.getSelectedRow() : -1;
        handler.accept(row);
    }

    private void refreshAllocationBadgeForRow(int rowIndex) {
        String badge = formatAllocationBadges(
            billAllocationsByRow.getOrDefault(rowIndex, List.of()),
            costAllocationsByRow.getOrDefault(rowIndex, List.of()),
            bankAllocationsByRow.getOrDefault(rowIndex, List.of())
        );
        updatingGrid = true;
        try {
            if (MODE_SINGLE_ENTRY.equals(activeMode) && rowIndex >= 0 && rowIndex < singleEntryTableModel.getRowCount()) {
                singleEntryTableModel.setValueAt(badge, rowIndex, 3);
            } else if ((MODE_DOUBLE_ENTRY.equals(activeMode) || MODE_AS_VOUCHER.equals(activeMode))
                && rowIndex >= 0 && rowIndex < doubleEntryTableModel.getRowCount()) {
                doubleEntryTableModel.setValueAt(badge, rowIndex, 4);
            } else if (MODE_ACCOUNTING_INVOICE.equals(activeMode)
                && rowIndex >= 0 && rowIndex < accountingServiceTableModel.getRowCount()) {
                accountingServiceTableModel.setValueAt(badge, rowIndex, 4);
            }
        } finally {
            updatingGrid = false;
        }
    }

    private void storeLineSubAllocations(int rowIdx, VoucherLineDto line) {
        if (!line.billAllocations().isEmpty()) {
            billAllocationsByRow.put(rowIdx, List.copyOf(line.billAllocations()));
        }
        if (!line.costAllocations().isEmpty()) {
            costAllocationsByRow.put(rowIdx, List.copyOf(line.costAllocations()));
        }
        if (!line.bankAllocations().isEmpty()) {
            bankAllocationsByRow.put(rowIdx, List.copyOf(line.bankAllocations()));
        }
    }

    private int findAdditionalRowByName(String ledgerName) {
        for (int r = 0; r < additionalTaxTableModel.getRowCount(); r++) {
            if (strAt(additionalTaxTableModel, r, 0).equalsIgnoreCase(ledgerName)) {
                return r;
            }
        }
        return -1;
    }

    private String resolveDutyLedgerName(String dutyHead) {
        if (dutyHead != null) {
            for (LedgerDto l : loadedLedgers) {
                if (l.dutyHead() != null && l.dutyHead().equalsIgnoreCase(dutyHead)) {
                    return l.name();
                }
            }
            for (LedgerDto l : loadedLedgers) {
                if (l.name() != null && l.name().toUpperCase(Locale.ROOT).contains(dutyHead.toUpperCase(Locale.ROOT))) {
                    return l.name();
                }
            }
        }
        return dutyHead != null ? dutyHead : "GST";
    }

    private List<MasterDtos.VoucherTypeDto> buildUnifiedVoucherTypeCatalog() {
        List<MasterDtos.VoucherTypeDto> merged = new ArrayList<>();
        java.util.Set<String> seenNames = new java.util.LinkedHashSet<>();
        for (MasterDtos.VoucherTypeDto vt : loadedVoucherTypes) {
            merged.add(vt);
            if (vt.name() != null) {
                seenNames.add(vt.name().trim().toLowerCase(Locale.ROOT));
            }
        }
        for (VoucherTypeSpec spec : PREDEFINED_SPECS.values()) {
            if (!seenNames.contains(spec.name().toLowerCase(Locale.ROOT))) {
                merged.add(new MasterDtos.VoucherTypeDto(
                    null, null, spec.name(), spec.name(), null, null, spec.category(),
                    true, false, spec.defaultMode(), "AUTOMATIC", "SINGLE_STEP",
                    true, false, false, false, false, false, false, null, true, true, 0L, 0L, 1L
                ));
            }
        }
        return merged;
    }

    private Optional<MasterDtos.VoucherTypeDto> resolveVoucherTypeDto(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        String needle = name.trim().toLowerCase(Locale.ROOT);
        for (MasterDtos.VoucherTypeDto vt : loadedVoucherTypes) {
            if (vt.name() != null && vt.name().trim().toLowerCase(Locale.ROOT).equals(needle)) {
                return Optional.of(vt);
            }
        }
        for (MasterDtos.VoucherTypeDto vt : loadedVoucherTypes) {
            if (vt.category() != null && vt.category().trim().toLowerCase(Locale.ROOT).equals(needle)) {
                return Optional.of(vt);
            }
        }
        return Optional.empty();
    }

    private Optional<MasterDtos.VoucherTypeDto> findVoucherTypeById(UUID id) {
        if (id == null) {
            return Optional.empty();
        }
        return loadedVoucherTypes.stream().filter(vt -> id.equals(vt.id())).findFirst();
    }

    private static VoucherTypeSpec resolveSpecFor(String name, MasterDtos.VoucherTypeDto dto) {
        if (name != null) {
            VoucherTypeSpec direct = PREDEFINED_SPECS.get(name.trim().toLowerCase(Locale.ROOT));
            if (direct != null) {
                return direct;
            }
        }
        if (dto != null && dto.category() != null) {
            String cat = dto.category().trim().toUpperCase(Locale.ROOT);
            for (VoucherTypeSpec spec : PREDEFINED_SPECS.values()) {
                if (spec.category().equals(cat)) {
                    return spec;
                }
            }
        }
        return null;
    }

    private static String resolveDefaultModeForActiveType(MasterDtos.VoucherTypeDto dto, VoucherTypeSpec spec) {
        if (dto != null && dto.isManufacturingJournal()) {
            return MODE_MANUFACTURING_JOURNAL;
        }
        if (spec != null) {
            return spec.defaultMode();
        }
        if (dto != null && dto.defaultEntryMode() != null && !dto.defaultEntryMode().isBlank()) {
            return dto.defaultEntryMode().trim().toUpperCase(Locale.ROOT);
        }
        return MODE_DOUBLE_ENTRY;
    }

    private JTable tableForFocusedGrid() {
        return switch (activeFocusedGrid) {
            case SINGLE_PARTICULARS -> singleEntryTable;
            case DOUBLE_LINES -> doubleEntryTable;
            case ITEM_LINES -> itemGridTable;
            case ADDITIONAL_TAX_LINES -> additionalTaxTable;
            case ACCOUNTING_SERVICE_LINES -> accountingServiceTable;
            case STOCK_SOURCE -> stockSourceTable;
            case STOCK_DEST -> stockDestTable;
            case MFG_CO_PRODUCTS -> mfgCoProductsTable;
            case MFG_ADDITIONAL_COSTS -> mfgAdditionalCostsTable;
            case PHYSICAL_STOCK_LINES -> physicalStockTable;
        };
    }

    private DefaultTableModel modelForFocusedGrid() {
        return switch (activeFocusedGrid) {
            case SINGLE_PARTICULARS -> singleEntryTableModel;
            case DOUBLE_LINES -> doubleEntryTableModel;
            case ITEM_LINES -> itemGridTableModel;
            case ADDITIONAL_TAX_LINES -> additionalTaxTableModel;
            case ACCOUNTING_SERVICE_LINES -> accountingServiceTableModel;
            case STOCK_SOURCE -> stockSourceTableModel;
            case STOCK_DEST -> stockDestTableModel;
            case MFG_CO_PRODUCTS -> mfgCoProductsTableModel;
            case MFG_ADDITIONAL_COSTS -> mfgAdditionalCostsTableModel;
            case PHYSICAL_STOCK_LINES -> physicalStockTableModel;
        };
    }

    private void stopAllGridEditors() {
        for (JTable t : List.of(
            singleEntryTable, doubleEntryTable, itemGridTable, additionalTaxTable,
            accountingServiceTable, stockSourceTable, stockDestTable,
            mfgCoProductsTable, mfgAdditionalCostsTable, physicalStockTable
        )) {
            if (t.isEditing() && t.getCellEditor() != null) {
                t.getCellEditor().stopCellEditing();
            }
        }
    }

    private void selectLedgerInCombo(StrictMasterComboBox combo, UUID ledgerId, String fallbackName) {
        if (ledgerId != null) {
            combo.setSelectedById(ledgerId);
            if (combo.selectedId() != null) {
                return;
            }
        }
        if (fallbackName != null && !fallbackName.isBlank()) {
            combo.setSelectedByName(fallbackName);
        }
    }

    private void markDirty() {
        if (onDirtyCallback != null) {
            onDirtyCallback.run();
        }
    }

    private static <T> void reindexRowMapAfterRemoval(Map<Integer, T> map, int removedRow) {
        Map<Integer, T> updated = new LinkedHashMap<>();
        for (Map.Entry<Integer, T> e : map.entrySet()) {
            if (e.getKey() < removedRow) {
                updated.put(e.getKey(), e.getValue());
            } else if (e.getKey() > removedRow) {
                updated.put(e.getKey() - 1, e.getValue());
            }
        }
        map.clear();
        map.putAll(updated);
    }

    private JLabel createFlagBadge(String text, java.awt.Color bg) {
        JLabel badge = new JLabel(" " + text + " ");
        badge.setOpaque(true);
        badge.setBackground(bg);
        badge.setForeground(BrandSwingTheme.WHITE);
        badge.setFont(theme.bodyFont(11));
        return badge;
    }

    public static boolean isCashOrBankLedger(LedgerDto ledger) {
        if (ledger == null || ledger.groupName() == null) {
            return false;
        }
        String g = ledger.groupName().trim().toLowerCase(Locale.ROOT);
        return g.contains("cash") || g.contains("bank");
    }

    public static boolean isBankLedger(LedgerDto ledger) {
        if (ledger == null || ledger.groupName() == null) {
            return false;
        }
        return ledger.groupName().trim().toLowerCase(Locale.ROOT).contains("bank");
    }

    private static boolean isSalesOrPurchaseLedger(LedgerDto ledger) {
        if (ledger == null || ledger.groupName() == null) {
            return false;
        }
        String g = ledger.groupName().trim().toLowerCase(Locale.ROOT);
        return g.contains("sales") || g.contains("purchase");
    }

    private static boolean isGstDutyLedger(LedgerDto ledger) {
        if (ledger == null) {
            return false;
        }
        if ("GST".equalsIgnoreCase(ledger.taxType())) {
            return true;
        }
        String dh = ledger.dutyHead() == null ? "" : ledger.dutyHead().toUpperCase(Locale.ROOT);
        return dh.contains("CGST") || dh.contains("SGST") || dh.contains("IGST") || dh.contains("CESS");
    }

    private static boolean isCashBankType(String category) {
        return "CONTRA".equals(category) || "PAYMENT".equals(category) || "RECEIPT".equals(category);
    }

    private static boolean isAccountingInvoiceType(String category) {
        return "SALES".equals(category) || "PURCHASE".equals(category)
            || "DEBIT_NOTE".equals(category) || "CREDIT_NOTE".equals(category);
    }

    private static boolean isInvoiceOrOrderCategory(String category) {
        return isAccountingInvoiceType(category)
            || "DELIVERY_NOTE".equals(category) || "RECEIPT_NOTE".equals(category)
            || "SALES_ORDER".equals(category) || "PURCHASE_ORDER".equals(category)
            || "JOB_WORK_OUT_ORDER".equals(category) || "JOB_WORK_IN_ORDER".equals(category)
            || "REJECTIONS_OUT".equals(category) || "REJECTIONS_IN".equals(category)
            || "REJECTION_OUT".equals(category) || "REJECTION_IN".equals(category)
            || "MATERIAL_IN".equals(category) || "MATERIAL_OUT".equals(category);
    }

    private static String groupLabelForCategory(String category) {
        if (category == null) {
            return "Accounting";
        }
        return switch (category.toUpperCase(Locale.ROOT)) {
            case "CONTRA", "PAYMENT", "RECEIPT", "JOURNAL", "SALES", "PURCHASE", "DEBIT_NOTE", "CREDIT_NOTE" -> "Accounting";
            case "STOCK_JOURNAL", "DELIVERY_NOTE", "RECEIPT_NOTE", "REJECTIONS_OUT", "REJECTIONS_IN",
                "REJECTION_OUT", "REJECTION_IN",
                "PHYSICAL_STOCK", "MATERIAL_IN", "MATERIAL_OUT" -> "Inventory";
            case "SALES_ORDER", "PURCHASE_ORDER", "JOB_WORK_OUT_ORDER", "JOB_WORK_IN_ORDER" -> "Orders";
            case "MEMORANDUM", "REVERSING_JOURNAL" -> "Non-Posting";
            case "PAYROLL", "ATTENDANCE" -> "Payroll";
            default -> "Custom";
        };
    }

    private static String formatLedgerBalance(LedgerDto l) {
        BigDecimal bal = l.openingBalance() != null ? l.openingBalance() : BigDecimal.ZERO;
        String side = l.openingSide() != null && !l.openingSide().isBlank() ? l.openingSide() : "DR";
        return "\u20B9 " + fmtAmt(bal) + " " + side;
    }

    private static String summarizeBatches(List<BatchAllocationDto> batches) {
        if (batches == null || batches.isEmpty()) {
            return "";
        }
        if (batches.size() == 1) {
            BatchAllocationDto b = batches.get(0);
            String g = nonNull(b.godownName());
            String bn = nonNull(b.batchName());
            return bn.isEmpty() ? g : g + " / " + bn;
        }
        return batches.size() + " batches";
    }

    private static String formatAllocationBadges(
        List<BillAllocationDto> bills,
        List<CostAllocationDto> costs,
        List<BankAllocationDto> banks
    ) {
        List<String> parts = new ArrayList<>();
        if (bills != null && !bills.isEmpty()) {
            parts.add("Bill(" + bills.size() + ")");
        }
        if (costs != null && !costs.isEmpty()) {
            parts.add("Cost(" + costs.size() + ")");
        }
        if (banks != null && !banks.isEmpty()) {
            parts.add("Bank(" + banks.size() + ")");
        }
        return String.join(" ", parts);
    }

    private static String strAt(DefaultTableModel m, int r, int c) {
        Object val = m.getValueAt(r, c);
        return val == null ? "" : String.valueOf(val).trim();
    }

    private static String nonNull(String s) {
        return s == null ? "" : s;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static LocalDate parseOptionalDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException ex) {
            return null;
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

    private static BigDecimal parseNullableDecimal(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(raw.replace(",", "").trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String fmtAmt(BigDecimal val) {
        return (val == null ? BigDecimal.ZERO : val).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String fmtQty(BigDecimal val) {
        return (val == null ? BigDecimal.ZERO : val).setScale(3, RoundingMode.HALF_UP).toPlainString();
    }

    private static Map<String, VoucherTypeSpec> buildPredefinedSpecs() {
        List<VoucherTypeSpec> specs = List.of(
            new VoucherTypeSpec("Contra", "CONTRA", "Accounting", MODE_SINGLE_ENTRY, List.of(MODE_SINGLE_ENTRY, MODE_DOUBLE_ENTRY), "NORMAL", false, false),
            new VoucherTypeSpec("Payment", "PAYMENT", "Accounting", MODE_SINGLE_ENTRY, List.of(MODE_SINGLE_ENTRY, MODE_DOUBLE_ENTRY), "NORMAL", false, false),
            new VoucherTypeSpec("Receipt", "RECEIPT", "Accounting", MODE_SINGLE_ENTRY, List.of(MODE_SINGLE_ENTRY, MODE_DOUBLE_ENTRY), "NORMAL", false, false),
            new VoucherTypeSpec("Journal", "JOURNAL", "Accounting", MODE_DOUBLE_ENTRY, List.of(MODE_DOUBLE_ENTRY), "NORMAL", false, false),
            new VoucherTypeSpec("Sales", "SALES", "Accounting", MODE_ITEM_INVOICE, List.of(MODE_ITEM_INVOICE, MODE_ACCOUNTING_INVOICE, MODE_AS_VOUCHER), "NORMAL", true, false),
            new VoucherTypeSpec("Purchase", "PURCHASE", "Accounting", MODE_ITEM_INVOICE, List.of(MODE_ITEM_INVOICE, MODE_ACCOUNTING_INVOICE, MODE_AS_VOUCHER), "NORMAL", true, true),
            new VoucherTypeSpec("Debit Note", "DEBIT_NOTE", "Accounting", MODE_ITEM_INVOICE, List.of(MODE_ITEM_INVOICE, MODE_ACCOUNTING_INVOICE, MODE_AS_VOUCHER), "NORMAL", true, true),
            new VoucherTypeSpec("Credit Note", "CREDIT_NOTE", "Accounting", MODE_ITEM_INVOICE, List.of(MODE_ITEM_INVOICE, MODE_ACCOUNTING_INVOICE, MODE_AS_VOUCHER), "NORMAL", true, true),
            new VoucherTypeSpec("Stock Journal", "STOCK_JOURNAL", "Inventory", MODE_STOCK_JOURNAL, List.of(MODE_STOCK_JOURNAL, MODE_MANUFACTURING_JOURNAL), "NORMAL", false, false),
            new VoucherTypeSpec("Delivery Note", "DELIVERY_NOTE", "Inventory", MODE_ITEM_INVOICE, List.of(MODE_ITEM_INVOICE, MODE_AS_VOUCHER), "NORMAL", true, false),
            new VoucherTypeSpec("Receipt Note", "RECEIPT_NOTE", "Inventory", MODE_ITEM_INVOICE, List.of(MODE_ITEM_INVOICE, MODE_AS_VOUCHER), "NORMAL", true, true),
            new VoucherTypeSpec("Rejections Out", "REJECTIONS_OUT", "Inventory", MODE_ITEM_INVOICE, List.of(MODE_ITEM_INVOICE), "NORMAL", true, false),
            new VoucherTypeSpec("Rejections In", "REJECTIONS_IN", "Inventory", MODE_ITEM_INVOICE, List.of(MODE_ITEM_INVOICE), "NORMAL", true, false),
            new VoucherTypeSpec("Physical Stock", "PHYSICAL_STOCK", "Inventory", MODE_PHYSICAL_STOCK, List.of(MODE_PHYSICAL_STOCK), "NORMAL", false, false),
            new VoucherTypeSpec("Sales Order", "SALES_ORDER", "Orders", MODE_ITEM_INVOICE, List.of(MODE_ITEM_INVOICE), "NORMAL", true, false),
            new VoucherTypeSpec("Purchase Order", "PURCHASE_ORDER", "Orders", MODE_ITEM_INVOICE, List.of(MODE_ITEM_INVOICE), "NORMAL", true, true),
            new VoucherTypeSpec("Memorandum", "MEMORANDUM", "Non-Posting", MODE_AS_VOUCHER, List.of(MODE_AS_VOUCHER), "MEMORANDUM", false, false),
            new VoucherTypeSpec("Reversing Journal", "REVERSING_JOURNAL", "Non-Posting", MODE_AS_VOUCHER, List.of(MODE_AS_VOUCHER), "REVERSING_JOURNAL", false, false),
            new VoucherTypeSpec("Material In", "MATERIAL_IN", "Inventory", MODE_ITEM_INVOICE, List.of(MODE_ITEM_INVOICE), "NORMAL", true, false),
            new VoucherTypeSpec("Material Out", "MATERIAL_OUT", "Inventory", MODE_ITEM_INVOICE, List.of(MODE_ITEM_INVOICE), "NORMAL", true, false),
            new VoucherTypeSpec("Job Work In Order", "JOB_WORK_IN_ORDER", "Orders", MODE_ITEM_INVOICE, List.of(MODE_ITEM_INVOICE), "NORMAL", true, false),
            new VoucherTypeSpec("Job Work Out Order", "JOB_WORK_OUT_ORDER", "Orders", MODE_ITEM_INVOICE, List.of(MODE_ITEM_INVOICE), "NORMAL", true, false),
            new VoucherTypeSpec("Payroll", "PAYROLL", "Payroll", MODE_AS_VOUCHER, List.of(MODE_AS_VOUCHER), "NORMAL", false, false),
            new VoucherTypeSpec("Attendance", "ATTENDANCE", "Payroll", MODE_AS_VOUCHER, List.of(MODE_AS_VOUCHER), "NORMAL", false, false)
        );
        Map<String, VoucherTypeSpec> map = new LinkedHashMap<>();
        for (VoucherTypeSpec s : specs) {
            map.put(s.name().toLowerCase(Locale.ROOT), s);
        }
        return Collections.unmodifiableMap(map);
    }
}
