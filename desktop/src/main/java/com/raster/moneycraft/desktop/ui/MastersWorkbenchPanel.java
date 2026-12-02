package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.ContextEpochGuard;
import com.raster.moneycraft.desktop.client.DesktopApiClient;
import com.raster.moneycraft.desktop.client.DesktopSessionCoordinator;
import com.raster.moneycraft.desktop.client.VersionedResponse;
import com.raster.moneycraft.desktop.client.dto.CoaTreeDto;
import com.raster.moneycraft.desktop.client.dto.CoaTreeNodeDto;
import com.raster.moneycraft.desktop.client.dto.CreateLedgerCommand;
import com.raster.moneycraft.desktop.client.dto.LedgerDto;
import com.raster.moneycraft.desktop.client.dto.MasterDtos;
import com.raster.moneycraft.desktop.keyboard.StateTokenRole;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;

/**
 * Dedicated Accounting, Inventory, and Statutory Masters Workbench panel for the MoneyCraft
 * Java 25 Swing Desktop Client (Wave 2 Parity: GAP-W2-SWG-001 through GAP-W2-SWG-009).
 *
 * <p>Provides route-specific dynamic {@link CardLayout} domain forms for all 14 master domains,
 * strongly-typed {@link DesktopApiClient} CRUD ({@code GET}/{@code POST}/{@code PUT} with
 * {@code If-Match}/{@code DELETE} + {@code ?includeInactive}), real server UUID resolution via
 * {@link StrictMasterComboBox}, collapsible {@link CoaTreeExplorerPanel} ({@code H}, {@code Alt+F1},
 * {@code F10}), MCA Edit Log ({@code Alt+Q}) entity target resolution, and {@code editor.dirty}
 * unsaved-edit protection. Zero fabricated UUIDs, zero fake offline seed rows, and zero optimistic
 * table appends prior to HTTP 2xx confirmation.
 */
public final class MastersWorkbenchPanel extends JPanel {

    public enum WorkbenchMode {
        CREATE,
        ALTER,
        EXPLORE
    }

    public record MasterRowRecord(
        UUID id,
        String entityType,
        String displayName,
        long versionNo,
        String etag,
        boolean isSystem,
        Object dto
    ) {
        public String effectiveIfMatch() {
            if (etag != null && !etag.isBlank()) {
                return etag;
            }
            return "\"v" + Math.max(1L, versionNo) + "\"";
        }
    }

    public record EditLogTarget(
        String entityType,
        UUID entityId,
        String displayName
    ) {
    }

    public interface InlineMasterModalOpener {
        void openInlineMaster(
            SecondaryMasterModalPanel.MasterKind kind,
            boolean alterMode,
            UUID targetId,
            String seedName,
            Consumer<SecondaryMasterModalPanel.SavedMasterResult> onSaved
        );
    }

    public interface DeleteConfirmationHandler {
        void confirmDelete(String masterLabel, String displayName, Runnable onConfirmed);
    }

    private static final String CENTER_CARD_STANDARD = "STANDARD";
    private static final String CENTER_CARD_COA_TREE = "COA_TREE";

    private static final String FORM_GROUP = "MASTER:GROUP";
    private static final String FORM_LEDGER = "MASTER:LEDGER";
    private static final String FORM_CURRENCY = "MASTER:CURRENCY";
    private static final String FORM_FOREX = "MASTER:FOREX_RATES";
    private static final String FORM_COST_CATEGORY = "MASTER:COST_CATEGORY";
    private static final String FORM_COST_CENTRE = "MASTER:COST_CENTRE";
    private static final String FORM_VOUCHER_TYPE = "MASTER:VOUCHER_TYPE";
    private static final String FORM_UOM = "MASTER:UOM";
    private static final String FORM_GODOWN = "MASTER:GODOWN";
    private static final String FORM_STOCK_GROUP = "MASTER:STOCK_GROUP";
    private static final String FORM_STOCK_CATEGORY = "MASTER:STOCK_CATEGORY";
    private static final String FORM_STOCK_ITEM = "MASTER:STOCK_ITEM";
    private static final String FORM_PRICE_LIST = "MASTER:PRICE_LIST";
    private static final String FORM_BOM = "MASTER:BOM";
    private static final String FORM_GST_REG = "STATUTORY:GST_REGISTRATIONS";
    private static final String FORM_TDS_NATURE = "STATUTORY:TDS_NATURE";

    private final BrandSwingTheme theme;
    private final DefaultTableModel tableModel;
    private final JLabel activeMasterRouteLabel;
    private final JLabel statusBannerLabel;
    private final JLabel workbenchTitleLabel;
    private final JLabel errorBannerLabel;
    private final JLabel emptyStateLabel;
    private final JCheckBox showInactiveCheckBox;
    private final JButton saveMasterBtn;
    private final JButton deleteMasterBtn;
    private final JButton editLogBtn;
    private final JButton newMasterBtn;
    private final JTable mastersTable;

    private final CardLayout centerCardLayout = new CardLayout();
    private final JPanel centerCardPanel = new JPanel(centerCardLayout);
    private final CardLayout formCardLayout = new CardLayout();
    private final JPanel formCardPanel = new JPanel(formCardLayout);
    private final CoaTreeExplorerPanel coaTreeExplorerPanel;

    private final Supplier<DesktopSessionCoordinator> coordinatorSupplier;
    private final ContextEpochGuard epochGuard;

    private InlineMasterModalOpener inlineMasterModalOpener;
    private DeleteConfirmationHandler deleteConfirmationHandler;
    private Consumer<EditLogTarget> editLogModalOpener;
    private Consumer<StrictMasterComboBox.SpellingErrorEvent> spellingErrorHandler;
    private Runnable onMasterMutatedCallback;

    // -------------------------------------------------------------------------
    // Dynamic Domain Form Controls (All 14 Master Domains)
    // -------------------------------------------------------------------------

    // 1. Account Group
    private final JTextField groupNameField = new JTextField(18);
    private final JTextField groupAliasField = new JTextField(12);
    private final StrictMasterComboBox groupParentCombo;
    private final JComboBox<String> groupNatureCombo = new JComboBox<>(
        new String[]{"ASSETS", "LIABILITIES", "INCOME", "EXPENSES"}
    );
    private final JCheckBox groupAffectsGrossProfitBox = new JCheckBox("Affects Gross Profits");
    private final JCheckBox groupSubledgerBox = new JCheckBox("Behaves like Sub-Ledger");
    private final JCheckBox groupNetDrCrBox = new JCheckBox("Nett Dr/Cr for Reporting");
    private final JCheckBox groupUsedForCalcBox = new JCheckBox("Used for Calculation");
    private final JComboBox<String> groupAllocatePurchaseCombo = new JComboBox<>(
        new String[]{"NOT_APPLICABLE", "APPROPRIATE_BY_QTY", "APPROPRIATE_BY_VALUE"}
    );
    private final JTextField groupScheduleIiiField = new JTextField(10);
    private final JTextField groupDefaultHsnField = new JTextField(10);
    private final JTextField groupDefaultGstRateField = new JTextField(8);

    // 2. Ledger
    private final JTextField ledgerNameField = new JTextField(20);
    private final JTextField ledgerAliasField = new JTextField(12);
    private final StrictMasterComboBox ledgerGroupCombo;
    private final JTextField ledgerOpeningBalField = new JTextField("0.00", 12);
    private final JComboBox<String> ledgerOpeningSideCombo = new JComboBox<>(new String[]{"DR", "CR"});
    private final JComboBox<String> ledgerCurrencyCombo = new JComboBox<>(new String[]{"INR"});
    private final JCheckBox ledgerBillWiseBox = new JCheckBox("Bill-by-Bill");
    private final JTextField ledgerCreditDaysField = new JTextField(6);
    private final JCheckBox ledgerCheckCreditDaysBox = new JCheckBox("Check Credit Days");
    private final JTextField ledgerCreditLimitField = new JTextField(10);
    private final JCheckBox ledgerCostCentresBox = new JCheckBox("Cost Centres");
    private final JCheckBox ledgerInventoryAffectedBox = new JCheckBox("Inventory Affected");
    private final JComboBox<String> ledgerTaxTypeCombo = new JComboBox<>(
        new String[]{"NONE", "GST", "TDS", "TCS", "OTHERS"}
    );
    private final JComboBox<String> ledgerDutyHeadCombo = new JComboBox<>(
        new String[]{"", "CGST", "SGST_UTGST", "IGST", "CESS"}
    );
    private final JComboBox<String> ledgerGstAppCombo = new JComboBox<>(
        new String[]{"UNDEFINED", "APPLICABLE", "NOT_APPLICABLE"}
    );
    private final JComboBox<String> ledgerGstSupplyCombo = new JComboBox<>(
        new String[]{"GOODS", "SERVICES", "CAPITAL_GOODS"}
    );
    private final JTextField ledgerHsnField = new JTextField(10);
    private final JTextField ledgerGstRateField = new JTextField(6);
    private final JTextField ledgerCessRateField = new JTextField(6);
    private final JComboBox<String> ledgerAppropriationBasisCombo = new JComboBox<>(
        new String[]{"", "BY_VALUE", "BY_QTY"}
    );
    private final JComboBox<String> ledgerRoundingMethodCombo = new JComboBox<>(
        new String[]{"NONE", "NORMAL_HALF_UP", "UPWARD", "DOWNWARD"}
    );
    private final JTextField ledgerRoundingLimitField = new JTextField(6);
    private final JComboBox<String> ledgerPartyRegTypeCombo = new JComboBox<>(
        new String[]{"", "REGULAR", "COMPOSITION", "UNREGISTERED", "CONSUMER", "SEZ", "OVERSEAS"}
    );
    private final JComboBox<String> ledgerStateCombo = new JComboBox<>(IndianGstStates.displayOptions());
    private final JTextField ledgerPincodeField = new JTextField(8);
    private final JTextField ledgerMailingNameField = new JTextField(16);
    private final JTextField ledgerMailingAddressField = new JTextField(20);
    private final JTextField ledgerGstinField = new JTextField(16);
    private final JTextField ledgerPanField = new JTextField(12);
    private final JComboBox<String> ledgerMsmeTypeCombo = new JComboBox<>(
        new String[]{"", "MICRO", "SMALL", "MEDIUM", "NOT_APPLICABLE"}
    );
    private final JTextField ledgerMsmeUdyamField = new JTextField(16);
    private final JCheckBox ledgerTdsApplicableBox = new JCheckBox("TDS Applicable");
    private final StrictMasterComboBox ledgerTdsNatureCombo;
    private final JComboBox<String> ledgerTdsDeducteeCombo = new JComboBox<>(
        new String[]{"", "INDIVIDUAL_HUF", "COMPANY_RESIDENT", "PARTNERSHIP_FIRM", "NON_RESIDENT"}
    );
    private final JCheckBox ledgerLowerTdsBox = new JCheckBox("Lower TDS Cert");
    private final JTextField ledgerLowerTdsCertField = new JTextField(12);
    private final JTextField ledgerLowerTdsRateField = new JTextField(6);
    private final JTextField ledgerLowerTdsFromField = new JTextField(10);
    private final JTextField ledgerLowerTdsToField = new JTextField(10);
    private final JTextField ledgerBankHolderField = new JTextField(14);
    private final JTextField ledgerBankAccountField = new JTextField(16);
    private final JTextField ledgerBankIfscField = new JTextField(12);
    private final JTextField ledgerBankNameField = new JTextField(14);
    private final JTextField ledgerBankBranchField = new JTextField(12);
    private final JTextField ledgerBankUpiField = new JTextField(14);
    private final JCheckBox ledgerClearBankBox = new JCheckBox("Clear Stored Bank Details");
    private final JCheckBox ledgerActiveBox = new JCheckBox("Active", true);

    // 3. Currency
    private final JTextField currencyIsoField = new JTextField(6);
    private final JTextField currencySymbolField = new JTextField(6);
    private final JTextField currencyFormalNameField = new JTextField(18);
    private final JTextField currencyDecimalsField = new JTextField("2", 4);
    private final JTextField currencyDecimalSymbolField = new JTextField("Cents", 10);
    private final JCheckBox currencyMillionsBox = new JCheckBox("Show in Millions");
    private final JCheckBox currencySuffixBox = new JCheckBox("Suffix Symbol");
    private final JCheckBox currencySpaceBox = new JCheckBox("Space Between Symbol & Amount", true);

    // 4. Forex Rates
    private final StrictMasterComboBox forexCurrencyCombo;
    private final JTextField forexDateField = new JTextField(LocalDate.of(2026, 4, 1).toString(), 12);
    private final JTextField forexStdRateField = new JTextField(10);
    private final JTextField forexSellingRateField = new JTextField(10);
    private final JTextField forexBuyingRateField = new JTextField(10);

    // 5. Cost Category
    private final JTextField costCategoryNameField = new JTextField(20);
    private final JCheckBox costCatRevBox = new JCheckBox("Allocate Revenue Items", true);
    private final JCheckBox costCatNonRevBox = new JCheckBox("Allocate Non-Revenue Items", false);

    // 6. Cost Centre
    private final StrictMasterComboBox costCentreCategoryCombo;
    private final StrictMasterComboBox costCentreParentCombo;
    private final JTextField costCentreNameField = new JTextField(20);
    private final JTextField costCentreAliasField = new JTextField(12);

    // 7. Voucher Type & Number Series
    private final JTextField voucherTypeNameField = new JTextField(18);
    private final JTextField voucherTypeAbbrField = new JTextField(8);
    private final JComboBox<String> voucherTypeCategoryCombo = new JComboBox<>(new String[]{
        "CONTRA", "PAYMENT", "RECEIPT", "JOURNAL", "SALES", "PURCHASE", "CREDIT_NOTE", "DEBIT_NOTE",
        "SALES_ORDER", "PURCHASE_ORDER", "DELIVERY_NOTE", "RECEIPT_NOTE", "REJECTIONS_IN",
        "REJECTIONS_OUT", "STOCK_JOURNAL", "PHYSICAL_STOCK", "MATERIAL_IN", "MATERIAL_OUT",
        "JOB_WORK_IN_ORDER", "JOB_WORK_OUT_ORDER", "PAYROLL", "ATTENDANCE", "MEMORANDUM",
        "REVERSING_JOURNAL"
    });
    private final JComboBox<String> voucherTypeNumberingCombo = new JComboBox<>(new String[]{
        "AUTOMATIC_RETAIN_NUMBERS", "AUTOMATIC_RENUMBER", "AUTOMATIC_MANUAL_OVERRIDE",
        "MULTI_USER_AUTO", "MANUAL", "NONE"
    });
    private final JComboBox<String> voucherTypeEntryModeCombo = new JComboBox<>(new String[]{
        "ITEM_INVOICE", "ACCOUNTING_INVOICE", "AS_VOUCHER", "SINGLE_ENTRY", "DOUBLE_ENTRY"
    });
    private final JComboBox<String> voucherTypeApprovalCombo = new JComboBox<>(new String[]{
        "SINGLE_STEP", "FOUR_EYES"
    });
    private final JCheckBox vtPostsAccountingBox = new JCheckBox("Posts Accounting Entries", true);
    private final JCheckBox vtMovesInventoryBox = new JCheckBox("Moves Inventory", true);
    private final JCheckBox vtPreventDupBox = new JCheckBox("Prevent Duplicates", true);
    private final JCheckBox vtUseEffectiveDatesBox = new JCheckBox("Use Effective Dates");
    private final JCheckBox vtAllowZeroBox = new JCheckBox("Allow Zero-Valued");
    private final JCheckBox vtOptionalDefaultBox = new JCheckBox("Optional by Default");
    private final JCheckBox vtNarrationPerLedgerBox = new JCheckBox("Narration Per Ledger");
    private final JCheckBox vtPrintAfterSaveBox = new JCheckBox("Print After Save");
    private final JCheckBox vtMfgJournalBox = new JCheckBox("Manufacturing Journal");
    private volatile MasterDtos.VoucherTypeDto hydratedVoucherType;
    private final JTextField nsSeriesNameField = new JTextField("Default", 12);
    private final JTextField nsPrefixField = new JTextField("", 10);
    private final JTextField nsSuffixField = new JTextField("", 10);
    private final JTextField nsStartNumberField = new JTextField("1", 6);
    private final JTextField nsMinWidthField = new JTextField("4", 4);
    private final JCheckBox nsPrefillZeroBox = new JCheckBox("Prefill Zero", true);
    private final JComboBox<String> nsRestartCombo = new JComboBox<>(
        new String[]{"YEARLY", "MONTHLY", "DAILY", "NEVER"}
    );
    private final JLabel nsPreviewLabel = new JLabel("Preview: 0001");
    private final JButton saveNumberSeriesBtn;
    private volatile long activeNumberSeriesVersionNo = 1L;

    // 8. UOM
    private final JComboBox<String> uomTypeCombo = new JComboBox<>(new String[]{"SIMPLE", "COMPOUND"});
    private final JTextField uomSymbolField = new JTextField(10);
    private final JTextField uomFormalNameField = new JTextField(16);
    private final JTextField uomUqcField = new JTextField(12);
    private final JTextField uomDecimalsField = new JTextField("0", 4);
    private final StrictMasterComboBox uomFirstCombo;
    private final JTextField uomConversionField = new JTextField(8);
    private final StrictMasterComboBox uomSecondCombo;

    // 9. Godown
    private final JTextField godownNameField = new JTextField(18);
    private final JTextField godownAliasField = new JTextField(10);
    private final StrictMasterComboBox godownParentCombo;
    private final JTextField godownAddressField = new JTextField(22);
    private final JCheckBox godownAllowStorageBox = new JCheckBox("Allow Storage", true);
    private final JCheckBox godownOurWithThirdPartyBox = new JCheckBox("Our Stock w/ 3rd Party");
    private final JCheckBox godownThirdPartyWithUsBox = new JCheckBox("3rd Party Stock w/ Us");

    // 10. Stock Group
    private final JTextField stockGroupNameField = new JTextField(18);
    private final JTextField stockGroupAliasField = new JTextField(10);
    private final StrictMasterComboBox stockGroupParentCombo;
    private final JCheckBox stockGroupAddQtyBox = new JCheckBox("Add Quantities", true);
    private final JTextField stockGroupHsnField = new JTextField(10);
    private final JTextField stockGroupGstRateField = new JTextField(6);
    private final JTextField stockGroupCessRateField = new JTextField(6);

    // 11. Stock Category
    private final JTextField stockCatNameField = new JTextField(18);
    private final JTextField stockCatAliasField = new JTextField(10);
    private final StrictMasterComboBox stockCatParentCombo;

    // 12. Stock Item
    private final JTextField stockItemNameField = new JTextField(18);
    private final JTextField stockItemAliasField = new JTextField(10);
    private final JTextField stockItemPartNoField = new JTextField(12);
    private final JTextField stockItemDescField = new JTextField(18);
    private final StrictMasterComboBox stockItemGroupCombo;
    private final StrictMasterComboBox stockItemCategoryCombo;
    private final StrictMasterComboBox stockItemBaseUomCombo;
    private final StrictMasterComboBox stockItemAltUomCombo;
    private final JTextField stockItemConvNumField = new JTextField(6);
    private final JTextField stockItemConvDenField = new JTextField(6);
    private final JComboBox<String> stockItemCostingCombo = new JComboBox<>(new String[]{
        "AVG_COST", "AVG_COST_MONTHLY", "FIFO", "FIFO_ANNUAL", "FIFO_PERPETUAL",
        "LIFO", "LIFO_ANNUAL", "LIFO_PERPETUAL",
        "LAST_PURCHASE_COST", "STD_COST", "AT_ZERO_COST"
    });
    private final JComboBox<String> stockItemMarketValCombo = new JComboBox<>(new String[]{
        "AVG_PRICE", "LAST_SALE_PRICE", "STD_PRICE", "STD_SELLING_PRICE",
        "AT_ZERO_PRICE", "LOWER_OF_COST_OR_NRV", "MARK_TO_MARKET", "NONE"
    });
    private final JTextField stockItemStdCostField = new JTextField(8);
    private final JTextField stockItemStdPriceField = new JTextField(8);
    private final JTextField stockItemNrvUnitPriceField = new JTextField(8);
    private final JCheckBox stockItemBatchesBox = new JCheckBox("Maintain Batches");
    private final JCheckBox stockItemMfgDateBox = new JCheckBox("Track Mfg Date");
    private final JCheckBox stockItemExpiryBox = new JCheckBox("Use Expiry Dates");
    private final JComboBox<String> stockItemGstAppCombo = new JComboBox<>(
        new String[]{"APPLICABLE", "NOT_APPLICABLE", "EXEMPT", "NIL_RATED", "NON_GST"}
    );
    private final JComboBox<String> stockItemSupplyTypeCombo = new JComboBox<>(
        new String[]{"GOODS", "SERVICES", "CAPITAL_GOODS"}
    );
    private final JTextField stockItemHsnField = new JTextField(10);
    private final JTextField stockItemGstRateField = new JTextField(6);
    private final JTextField stockItemCessRateField = new JTextField(6);
    private final JCheckBox stockItemTobaccoMrpBox = new JCheckBox("Tobacco Deemed MRP");
    private final JTextField stockItemMrpField = new JTextField(8);
    private final JTextField stockItemOpenQtyField = new JTextField("0", 8);
    private final JTextField stockItemOpenRateField = new JTextField("0.00", 8);
    private final JTextField stockItemOpenValueField = new JTextField("0.00", 10);
    private final StrictMasterComboBox stockItemOpenGodownCombo;
    private final JTextField stockItemOpenBatchField = new JTextField(10);
    private final JTextField stockItemOpenMfgField = new JTextField(10);
    private final JTextField stockItemOpenExpiryField = new JTextField(10);

    // 13. Price List (Multi-Row Slab Table)
    private final JTextField priceListLevelField = new JTextField(14);
    private final JTextField priceListEffFromField = new JTextField(LocalDate.of(2026, 4, 1).toString(), 10);
    private final JTextField priceListCurrencyField = new JTextField("INR", 6);
    private final StrictMasterComboBox priceListSlabItemCombo;
    private final JTextField priceListSlabFromQtyField = new JTextField("0", 6);
    private final JTextField priceListSlabToQtyField = new JTextField("", 6);
    private final JTextField priceListSlabRateField = new JTextField("0.00", 8);
    private final JTextField priceListSlabDiscField = new JTextField("0.00", 6);
    private final DefaultTableModel priceListSlabsModel = new DefaultTableModel(
        new String[]{"Stock Item", "Stock Item ID", "From Qty", "Less Than Qty", "Rate (\u20B9)", "Discount %"}, 0
    );
    private final JTable priceListSlabsTable = new JTable(priceListSlabsModel);

    // 14. BOM (Multi-Row Component Table)
    private final StrictMasterComboBox bomFinishedItemCombo;
    private final JTextField bomNameField = new JTextField(18);
    private final JTextField bomOutputQtyField = new JTextField("1.000", 8);
    private final StrictMasterComboBox bomCompItemCombo;
    private final JComboBox<String> bomCompRoleCombo = new JComboBox<>(
        new String[]{"RAW_MATERIAL", "CO_PRODUCT", "BY_PRODUCT", "SCRAP"}
    );
    private final JTextField bomCompQtyField = new JTextField("1.000", 8);
    private final StrictMasterComboBox bomCompGodownCombo;
    private final JTextField bomCompCostAllocField = new JTextField("0.00", 6);
    private final DefaultTableModel bomComponentsModel = new DefaultTableModel(
        new String[]{"Component Item", "Component ID", "Role", "Quantity", "Godown", "Godown ID", "Cost Alloc %"}, 0
    );
    private final JTable bomComponentsTable = new JTable(bomComponentsModel);

    // 15. Multi-GSTIN Registration
    private final JTextField gstRegNameField = new JTextField(18);
    private final JTextField gstRegGstinField = new JTextField(16);
    private final JComboBox<String> gstRegStateCombo = new JComboBox<>(IndianGstStates.displayOptions());
    private final JComboBox<String> gstRegTypeCombo = new JComboBox<>(
        new String[]{"REGULAR", "COMPOSITION", "ISD", "SEZ"}
    );
    private final JComboBox<String> gstRegPeriodicityCombo = new JComboBox<>(
        new String[]{"MONTHLY", "QUARTERLY"}
    );
    private final JTextField gstRegEffFromField = new JTextField(LocalDate.of(2026, 4, 1).toString(), 10);
    private final JTextField gstRegEffToField = new JTextField("", 10);
    private final JCheckBox gstRegEinvBox = new JCheckBox("e-Invoice Applicable");
    private final JTextField gstRegEinvFromField = new JTextField("", 10);
    private final JCheckBox gstRegEwbBox = new JCheckBox("e-Way Bill Applicable", true);
    private final JTextField gstRegEwbThreshField = new JTextField("50000.00", 10);
    private final JTextField gstRegLutField = new JTextField("", 12);
    private final JTextField gstRegDefaultHsnField = new JTextField("", 10);
    private final JTextField gstRegDefaultRateField = new JTextField("", 6);
    private final JCheckBox gstRegDefaultBox = new JCheckBox("Primary / Default GSTIN");
    private final JCheckBox gstRegActiveBox = new JCheckBox("Active", true);

    // 16. TDS Nature of Payment
    private final JTextField tdsSectionField = new JTextField(8);
    private final JTextField tdsPaymentCodeField = new JTextField(8);
    private final JTextField tdsNameField = new JTextField(20);
    private final JTextField tdsDescField = new JTextField(22);
    private final JTextField tdsRateIndField = new JTextField("1.00", 6);
    private final JTextField tdsRateOtherField = new JTextField("2.00", 6);
    private final JTextField tdsRateNoPanField = new JTextField("20.00", 6);
    private final JTextField tdsSingleThreshField = new JTextField("30000.00", 10);
    private final JTextField tdsAnnualThreshField = new JTextField("100000.00", 10);
    private final JCheckBox tdsIsTcsBox = new JCheckBox("Is TCS Section");
    private final JTextField tdsEffFromField = new JTextField(LocalDate.of(2026, 4, 1).toString(), 10);
    private final JCheckBox tdsActiveBox = new JCheckBox("Active", true);

    // -------------------------------------------------------------------------
    // Cached Live Server Lists & Selection State
    // -------------------------------------------------------------------------
    private final List<MasterRowRecord> tableRecords = new ArrayList<>();
    private final List<MasterDtos.CostCentreDto> cachedCostCentres = new ArrayList<>();
    private final Map<UUID, BigDecimal[]> coaOpeningByGroupId = new LinkedHashMap<>();

    private String currentRoute = "MASTER:LEDGER";
    private WorkbenchMode activeMode = WorkbenchMode.EXPLORE;
    private MasterRowRecord selectedRecord;
    private boolean formDirty;
    private boolean hydratingForm;
    private boolean syncingGstinState;

    public MastersWorkbenchPanel(
        BrandSwingTheme theme,
        DefaultTableModel tableModel,
        JLabel activeMasterRouteLabel,
        JLabel statusBannerLabel,
        ContextEpochGuard epochGuard,
        Supplier<DesktopSessionCoordinator> coordinatorSupplier,
        Consumer<Consumer<String>> onOpenInlineLedgerModal
    ) {
        super(new BorderLayout(8, 8));
        this.theme = Objects.requireNonNull(theme, "theme must not be null");
        this.tableModel = Objects.requireNonNull(tableModel, "tableModel must not be null");
        this.activeMasterRouteLabel = Objects.requireNonNull(activeMasterRouteLabel, "activeMasterRouteLabel must not be null");
        this.statusBannerLabel = Objects.requireNonNull(statusBannerLabel, "statusBannerLabel must not be null");
        this.epochGuard = Objects.requireNonNull(epochGuard, "epochGuard must not be null");
        this.coordinatorSupplier = Objects.requireNonNull(coordinatorSupplier, "coordinatorSupplier must not be null");

        this.groupParentCombo = createStrictCombo("Account Groups", true, SecondaryMasterModalPanel.MasterKind.ACCOUNT_GROUP);
        this.ledgerGroupCombo = createStrictCombo("Account Groups", false, SecondaryMasterModalPanel.MasterKind.ACCOUNT_GROUP);
        this.ledgerTdsNatureCombo = createStrictCombo("TDS Natures", true, null);
        this.forexCurrencyCombo = createStrictCombo("Foreign Currencies", false, SecondaryMasterModalPanel.MasterKind.CURRENCY);
        this.costCentreCategoryCombo = createStrictCombo("Cost Categories", false, SecondaryMasterModalPanel.MasterKind.COST_CATEGORY);
        this.costCentreParentCombo = createStrictCombo("Cost Centres", true, SecondaryMasterModalPanel.MasterKind.COST_CENTRE);
        this.uomFirstCombo = createStrictCombo("Simple UOMs", true, SecondaryMasterModalPanel.MasterKind.UOM);
        this.uomSecondCombo = createStrictCombo("Simple UOMs", true, SecondaryMasterModalPanel.MasterKind.UOM);
        this.godownParentCombo = createStrictCombo("Godowns", true, SecondaryMasterModalPanel.MasterKind.GODOWN);
        this.stockGroupParentCombo = createStrictCombo("Stock Groups", true, SecondaryMasterModalPanel.MasterKind.STOCK_GROUP);
        this.stockCatParentCombo = createStrictCombo("Stock Categories", true, SecondaryMasterModalPanel.MasterKind.STOCK_CATEGORY);
        this.stockItemGroupCombo = createStrictCombo("Stock Groups", true, SecondaryMasterModalPanel.MasterKind.STOCK_GROUP);
        this.stockItemCategoryCombo = createStrictCombo("Stock Categories", true, SecondaryMasterModalPanel.MasterKind.STOCK_CATEGORY);
        this.stockItemBaseUomCombo = createStrictCombo("Units of Measure", false, SecondaryMasterModalPanel.MasterKind.UOM);
        this.stockItemAltUomCombo = createStrictCombo("Alternate UOMs", true, SecondaryMasterModalPanel.MasterKind.UOM);
        this.stockItemOpenGodownCombo = createStrictCombo("Godowns", true, SecondaryMasterModalPanel.MasterKind.GODOWN);
        this.priceListSlabItemCombo = createStrictCombo("Stock Items", true, SecondaryMasterModalPanel.MasterKind.STOCK_ITEM);
        this.bomFinishedItemCombo = createStrictCombo("Finished Stock Items", false, SecondaryMasterModalPanel.MasterKind.STOCK_ITEM);
        this.bomCompItemCombo = createStrictCombo("Component Stock Items", true, SecondaryMasterModalPanel.MasterKind.STOCK_ITEM);
        this.bomCompGodownCombo = createStrictCombo("Godowns", true, SecondaryMasterModalPanel.MasterKind.GODOWN);

        this.saveNumberSeriesBtn = theme.createStyledActionButton("Save Number Series", StateTokenRole.ACTION_SECONDARY);
        this.saveNumberSeriesBtn.addActionListener(e -> submitNumberSeriesOnly());

        setBackground(BrandSwingTheme.WHITE);
        setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        this.workbenchTitleLabel = new JLabel(
            "Masters Workbench — Accounting, Inventory & Statutory Masters"
        );
        this.workbenchTitleLabel.setFont(theme.headingFont(14));
        this.workbenchTitleLabel.setForeground(BrandSwingTheme.INK);

        this.showInactiveCheckBox = new JCheckBox("Show Inactive", false);
        this.showInactiveCheckBox.setOpaque(false);
        this.showInactiveCheckBox.setFont(theme.bodyFont(12));
        this.showInactiveCheckBox.addActionListener(e -> loadRouteFromServerOrSeed(currentRoute));

        this.errorBannerLabel = new JLabel(" ");
        this.errorBannerLabel.setFont(theme.bodyFont(12));
        this.errorBannerLabel.setForeground(BrandSwingTheme.ERROR);

        JPanel topRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        topRight.setOpaque(false);
        topRight.add(showInactiveCheckBox);
        topRight.add(activeMasterRouteLabel);

        JPanel top = new JPanel(new BorderLayout(8, 2));
        top.setBackground(BrandSwingTheme.WHITE);
        top.add(workbenchTitleLabel, BorderLayout.WEST);
        top.add(topRight, BorderLayout.EAST);
        top.add(errorBannerLabel, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        buildAllDynamicRouteForms();

        this.emptyStateLabel = new JLabel("No matching records");
        this.emptyStateLabel.setIcon(null);
        this.emptyStateLabel.setFont(theme.bodyFont(13));
        this.emptyStateLabel.setForeground(BrandSwingTheme.INK);
        this.emptyStateLabel.setVisible(false);

        this.mastersTable = new JTable(tableModel);
        this.mastersTable.setFont(theme.bodyFont(13));
        this.mastersTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.mastersTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                onMasterTableRowSelected();
            }
        });

        JPanel standardPanel = new JPanel(new BorderLayout(6, 6));
        standardPanel.setBackground(BrandSwingTheme.WHITE);
        JScrollPane formScroll = new JScrollPane(formCardPanel);
        formScroll.setBorder(BorderFactory.createLineBorder(BrandSwingTheme.PAPER, 1));
        formScroll.setPreferredSize(new Dimension(920, 220));
        standardPanel.add(formScroll, BorderLayout.NORTH);

        JPanel tableWrapper = new JPanel(new BorderLayout(0, 4));
        tableWrapper.setBackground(BrandSwingTheme.WHITE);
        tableWrapper.add(emptyStateLabel, BorderLayout.NORTH);
        tableWrapper.add(new JScrollPane(mastersTable), BorderLayout.CENTER);
        standardPanel.add(tableWrapper, BorderLayout.CENTER);

        this.coaTreeExplorerPanel = new CoaTreeExplorerPanel(theme);
        this.coaTreeExplorerPanel.setOnMasterViewChanged(this::loadCoaExplorerMasterView);
        this.coaTreeExplorerPanel.setOnAlterRequested(this::handleCoaAlterRequest);
        this.coaTreeExplorerPanel.setOnDeleteRequested(this::handleCoaDeleteRequest);
        this.coaTreeExplorerPanel.setOnEditLogRequested(this::handleCoaEditLogRequest);

        centerCardPanel.setBackground(BrandSwingTheme.WHITE);
        centerCardPanel.add(standardPanel, CENTER_CARD_STANDARD);
        centerCardPanel.add(coaTreeExplorerPanel, CENTER_CARD_COA_TREE);
        add(centerCardPanel, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setBackground(BrandSwingTheme.WHITE);

        this.newMasterBtn = theme.createStyledActionButton("+ New [Create]", StateTokenRole.ACTION_SECONDARY);
        this.newMasterBtn.addActionListener(e -> resetCurrentFormToCreateMode());

        this.editLogBtn = theme.createStyledActionButton("Edit Log [Alt+Q]", StateTokenRole.ACTION_SECONDARY);
        this.editLogBtn.addActionListener(e -> openEditLogForSelectedMaster());

        this.deleteMasterBtn = theme.createStyledActionButton("Delete [Alt+D]", StateTokenRole.ACTION_DANGER);
        this.deleteMasterBtn.addActionListener(e -> requestDeleteSelectedMaster());

        JButton refreshBtn = theme.createStyledActionButton("Refresh [F5]", StateTokenRole.ACTION_SECONDARY);
        refreshBtn.addActionListener(e -> loadRouteFromServerOrSeed(currentRoute));

        this.saveMasterBtn = theme.createStyledActionButton("Save Master [Ctrl+A]", StateTokenRole.ACTION_PRIMARY);
        this.saveMasterBtn.addActionListener(e -> submitActiveMasterCreateOrAlter());

        JButton createLedgerBtn = theme.createStyledActionButton("Inline Master [Alt+C]", StateTokenRole.ACTION_SECONDARY);
        createLedgerBtn.addActionListener(e -> {
            if (inlineMasterModalOpener != null) {
                handleInlineCreateShortcut();
            } else if (onOpenInlineLedgerModal != null) {
                onOpenInlineLedgerModal.accept(created -> statusBannerLabel.setText("Created master: " + created));
            }
        });

        actions.add(newMasterBtn);
        actions.add(editLogBtn);
        actions.add(deleteMasterBtn);
        actions.add(refreshBtn);
        actions.add(createLedgerBtn);
        actions.add(saveMasterBtn);
        add(actions, BorderLayout.SOUTH);

        installDynamicFieldBehaviours();
    }

    private StrictMasterComboBox createStrictCombo(
        String label,
        boolean allowPrimaryOrBlank,
        SecondaryMasterModalPanel.MasterKind kindForInline
    ) {
        StrictMasterComboBox box = new StrictMasterComboBox(theme, label, allowPrimaryOrBlank);
        box.setAllowBlankWhenUnpopulated(true);
        box.setOnDirtyChange(this::markDirty);
        box.setOnSpellingError(evt -> {
            errorBannerLabel.setText(evt.source().lastSpellingErrorMessage());
            statusBannerLabel.setText("Spelling Error: " + evt.invalidText());
            if (spellingErrorHandler != null) {
                spellingErrorHandler.accept(evt);
            }
        });
        if (kindForInline != null) {
            box.setOnInlineCreateRequested(seed -> {
                if (inlineMasterModalOpener != null) {
                    inlineMasterModalOpener.openInlineMaster(
                        kindForInline,
                        false,
                        null,
                        seed,
                        saved -> {
                            box.addOrUpdateAndSelect(saved.toOption());
                            refreshSupportingLookupsForRoute(currentRoute);
                        }
                    );
                }
            });
            box.setOnInlineAlterRequested(opt -> {
                if (inlineMasterModalOpener != null && opt != null && opt.id() != null) {
                    inlineMasterModalOpener.openInlineMaster(
                        kindForInline,
                        true,
                        opt.id(),
                        opt.name(),
                        saved -> {
                            box.updateOptionInPlace(saved.id(), saved.name(), saved.aliasOrCode(), saved.badge());
                            refreshSupportingLookupsForRoute(currentRoute);
                        }
                    );
                }
            });
        }
        return box;
    }

    private void buildAllDynamicRouteForms() {
        formCardPanel.setBackground(BrandSwingTheme.PAPER);

        // 1. Account Group Form
        JPanel grp = formPanel();
        MasterFormHelpers.addPair(grp, 0, 0, "Group Name*:", groupNameField);
        MasterFormHelpers.addPair(grp, 0, 1, "Alias / Code:", groupAliasField);
        MasterFormHelpers.addPair(grp, 0, 2, "Under (Parent Group):", groupParentCombo);
        MasterFormHelpers.addPair(grp, 1, 0, "Nature of Group:", groupNatureCombo);
        MasterFormHelpers.addPair(grp, 1, 1, "Allocate in Purchase:", groupAllocatePurchaseCombo);
        MasterFormHelpers.addPair(grp, 1, 2, "Schedule III Line:", groupScheduleIiiField);
        MasterFormHelpers.addPair(grp, 2, 0, "Default HSN/SAC:", groupDefaultHsnField);
        MasterFormHelpers.addPair(grp, 2, 1, "Default GST Rate %:", groupDefaultGstRateField);
        MasterFormHelpers.addPair(grp, 3, 0, "Behaviour Flags:", MasterFormHelpers.rowFlow(
            groupSubledgerBox, groupNetDrCrBox, groupAffectsGrossProfitBox, groupUsedForCalcBox
        ));
        formCardPanel.add(grp, FORM_GROUP);

        // 2. Ledger Form (Full Wave 2 field set including all 11 persisted fields + masked bank details)
        JPanel led = formPanel();
        ledgerOpeningBalField.setFont(theme.amountFont(13));
        ledgerGstinField.setFont(theme.identifierMonoFont(12));
        ledgerPanField.setFont(theme.identifierMonoFont(12));
        MasterFormHelpers.addPair(led, 0, 0, "Ledger Name*:", ledgerNameField);
        MasterFormHelpers.addPair(led, 0, 1, "Alias:", ledgerAliasField);
        MasterFormHelpers.addPair(led, 0, 2, "Under Group* [Alt+C]:", ledgerGroupCombo);
        MasterFormHelpers.addPair(led, 1, 0, "Opening Balance (\u20B9):", ledgerOpeningBalField);
        MasterFormHelpers.addPair(led, 1, 1, "Dr / Cr:", ledgerOpeningSideCombo);
        MasterFormHelpers.addPair(led, 1, 2, "Currency:", ledgerCurrencyCombo);
        MasterFormHelpers.addPair(led, 2, 0, "Party / Sub-Ledger:", MasterFormHelpers.rowFlow(
            ledgerBillWiseBox, ledgerCheckCreditDaysBox, ledgerCostCentresBox, ledgerInventoryAffectedBox
        ));
        MasterFormHelpers.addPair(led, 2, 1, "Credit Days:", ledgerCreditDaysField);
        MasterFormHelpers.addPair(led, 2, 2, "Credit Limit (\u20B9):", ledgerCreditLimitField);
        MasterFormHelpers.addPair(led, 3, 0, "Tax / Duty Type:", MasterFormHelpers.rowFlow(ledgerTaxTypeCombo, ledgerDutyHeadCombo));
        MasterFormHelpers.addPair(led, 3, 1, "GST App / Supply:", MasterFormHelpers.rowFlow(ledgerGstAppCombo, ledgerGstSupplyCombo));
        MasterFormHelpers.addPair(led, 3, 2, "HSN / GST% / Cess%:", MasterFormHelpers.rowFlow(
            ledgerHsnField, ledgerGstRateField, ledgerCessRateField
        ));
        MasterFormHelpers.addPair(led, 4, 0, "Reg Type / GSTIN:", MasterFormHelpers.rowFlow(ledgerPartyRegTypeCombo, ledgerGstinField));
        MasterFormHelpers.addPair(led, 4, 1, "State / Pincode:", MasterFormHelpers.rowFlow(ledgerStateCombo, ledgerPincodeField));
        MasterFormHelpers.addPair(led, 4, 2, "PAN / MSME / UDYAM:", MasterFormHelpers.rowFlow(
            ledgerPanField, ledgerMsmeTypeCombo, ledgerMsmeUdyamField
        ));
        MasterFormHelpers.addPair(led, 5, 0, "Mailing Name:", ledgerMailingNameField);
        MasterFormHelpers.addPair(led, 5, 1, "Mailing Address:", ledgerMailingAddressField);
        MasterFormHelpers.addPair(led, 5, 2, "Approp / Rounding:", MasterFormHelpers.rowFlow(
            ledgerAppropriationBasisCombo, ledgerRoundingMethodCombo, ledgerRoundingLimitField
        ));
        MasterFormHelpers.addPair(led, 6, 0, "TDS Setup:", MasterFormHelpers.rowFlow(ledgerTdsApplicableBox, ledgerTdsDeducteeCombo));
        MasterFormHelpers.addPair(led, 6, 1, "TDS Nature (/tds/natures):", ledgerTdsNatureCombo);
        MasterFormHelpers.addPair(led, 6, 2, "Lower TDS Cert/Rate:", MasterFormHelpers.rowFlow(
            ledgerLowerTdsBox, ledgerLowerTdsCertField, ledgerLowerTdsRateField, ledgerLowerTdsFromField, ledgerLowerTdsToField
        ));
        MasterFormHelpers.addPair(led, 7, 0, "Bank Holder / A/c No:", MasterFormHelpers.rowFlow(
            ledgerBankHolderField, ledgerBankAccountField, ledgerClearBankBox
        ));
        MasterFormHelpers.addPair(led, 7, 1, "IFSC / Bank / Branch:", MasterFormHelpers.rowFlow(
            ledgerBankIfscField, ledgerBankNameField, ledgerBankBranchField
        ));
        MasterFormHelpers.addPair(led, 7, 2, "UPI ID / Status:", MasterFormHelpers.rowFlow(ledgerBankUpiField, ledgerActiveBox));
        formCardPanel.add(led, FORM_LEDGER);

        // 3. Currency Form
        JPanel cur = formPanel();
        currencyIsoField.setFont(theme.identifierMonoFont(12));
        MasterFormHelpers.addPair(cur, 0, 0, "ISO Code* (3-letter):", currencyIsoField);
        MasterFormHelpers.addPair(cur, 0, 1, "Symbol*:", currencySymbolField);
        MasterFormHelpers.addPair(cur, 0, 2, "Formal Name*:", currencyFormalNameField);
        MasterFormHelpers.addPair(cur, 1, 0, "Decimal Places (0..4):", currencyDecimalsField);
        MasterFormHelpers.addPair(cur, 1, 1, "Decimal Symbol:", currencyDecimalSymbolField);
        MasterFormHelpers.addPair(cur, 1, 2, "Formatting:", MasterFormHelpers.rowFlow(
            currencyMillionsBox, currencySuffixBox, currencySpaceBox
        ));
        formCardPanel.add(cur, FORM_CURRENCY);

        // 4. Forex Rates Form
        JPanel fx = formPanel();
        forexStdRateField.setFont(theme.amountFont(13));
        forexSellingRateField.setFont(theme.amountFont(13));
        forexBuyingRateField.setFont(theme.amountFont(13));
        MasterFormHelpers.addPair(fx, 0, 0, "Foreign Currency* [Alt+C]:", forexCurrencyCombo);
        MasterFormHelpers.addPair(fx, 0, 1, "Effective Date*:", forexDateField);
        MasterFormHelpers.addPair(fx, 1, 0, "Standard Rate* (\u20B9):", forexStdRateField);
        MasterFormHelpers.addPair(fx, 1, 1, "Selling Rate (\u20B9):", forexSellingRateField);
        MasterFormHelpers.addPair(fx, 1, 2, "Buying Rate (\u20B9):", forexBuyingRateField);
        formCardPanel.add(fx, FORM_FOREX);

        // 5. Cost Category Form
        JPanel ccat = formPanel();
        MasterFormHelpers.addPair(ccat, 0, 0, "Cost Category Name*:", costCategoryNameField);
        MasterFormHelpers.addPair(ccat, 0, 1, "Allocation Rules:", MasterFormHelpers.rowFlow(costCatRevBox, costCatNonRevBox));
        formCardPanel.add(ccat, FORM_COST_CATEGORY);

        // 6. Cost Centre Form
        JPanel cc = formPanel();
        MasterFormHelpers.addPair(cc, 0, 0, "Cost Category* [Alt+C]:", costCentreCategoryCombo);
        MasterFormHelpers.addPair(cc, 0, 1, "Parent Cost Centre:", costCentreParentCombo);
        MasterFormHelpers.addPair(cc, 1, 0, "Cost Centre Name*:", costCentreNameField);
        MasterFormHelpers.addPair(cc, 1, 1, "Alias / Code:", costCentreAliasField);
        formCardPanel.add(cc, FORM_COST_CENTRE);

        // 7. Voucher Type & Number Series Form
        JPanel vt = formPanel();
        nsPreviewLabel.setFont(theme.identifierMonoFont(12));
        nsPreviewLabel.setForeground(BrandSwingTheme.FOLD);
        MasterFormHelpers.addPair(vt, 0, 0, "Voucher Type Name*:", voucherTypeNameField);
        MasterFormHelpers.addPair(vt, 0, 1, "Abbreviation:", voucherTypeAbbrField);
        MasterFormHelpers.addPair(vt, 0, 2, "Base Category:", voucherTypeCategoryCombo);
        MasterFormHelpers.addPair(vt, 1, 0, "Numbering Method:", voucherTypeNumberingCombo);
        MasterFormHelpers.addPair(vt, 1, 1, "Default Entry Mode:", voucherTypeEntryModeCombo);
        MasterFormHelpers.addPair(vt, 1, 2, "Approval Policy:", voucherTypeApprovalCombo);
        MasterFormHelpers.addPair(vt, 2, 0, "Core Flags:", MasterFormHelpers.rowFlow(
            vtPostsAccountingBox, vtMovesInventoryBox, vtPreventDupBox, vtUseEffectiveDatesBox
        ));
        MasterFormHelpers.addPair(vt, 2, 1, "Additional Flags:", MasterFormHelpers.rowFlow(
            vtNarrationPerLedgerBox, vtAllowZeroBox, vtOptionalDefaultBox, vtPrintAfterSaveBox, vtMfgJournalBox
        ));
        voucherTypeCategoryCombo.addActionListener(e -> {
            if (!hydratingForm && activeMode == WorkbenchMode.CREATE) {
                String cat = String.valueOf(voucherTypeCategoryCombo.getSelectedItem());
                vtPostsAccountingBox.setSelected(defaultPostsAccountingForCategory(cat));
                vtMovesInventoryBox.setSelected(defaultMovesInventoryForCategory(cat));
            }
        });
        vtPostsAccountingBox.addActionListener(e -> markDirty());
        vtMovesInventoryBox.addActionListener(e -> markDirty());
        MasterFormHelpers.addPair(vt, 3, 0, "Number Series (Prefix/Suffix):", MasterFormHelpers.rowFlow(
            nsSeriesNameField, nsPrefixField, nsSuffixField
        ));
        MasterFormHelpers.addPair(vt, 3, 1, "Start / Width / Pad:", MasterFormHelpers.rowFlow(
            nsStartNumberField, nsMinWidthField, nsPrefillZeroBox, nsRestartCombo
        ));
        MasterFormHelpers.addPair(vt, 3, 2, "Numbering Preview:", MasterFormHelpers.rowFlow(
            nsPreviewLabel, saveNumberSeriesBtn
        ));
        formCardPanel.add(vt, FORM_VOUCHER_TYPE);

        // 8. Units of Measure (Simple & Compound) Form
        JPanel uom = formPanel();
        uomSymbolField.setFont(theme.identifierMonoFont(12));
        MasterFormHelpers.addPair(uom, 0, 0, "UOM Type:", uomTypeCombo);
        MasterFormHelpers.addPair(uom, 0, 1, "Symbol*:", uomSymbolField);
        MasterFormHelpers.addPair(uom, 0, 2, "Formal Name:", uomFormalNameField);
        MasterFormHelpers.addPair(uom, 1, 0, "GST UQC Code:", uomUqcField);
        MasterFormHelpers.addPair(uom, 1, 1, "Decimal Places (0..6):", uomDecimalsField);
        MasterFormHelpers.addPair(uom, 2, 0, "First Unit (Compound):", uomFirstCombo);
        MasterFormHelpers.addPair(uom, 2, 1, "Conversion Factor:", uomConversionField);
        MasterFormHelpers.addPair(uom, 2, 2, "Second Unit (Compound):", uomSecondCombo);
        formCardPanel.add(uom, FORM_UOM);

        // 9. Godown Form
        JPanel gdn = formPanel();
        MasterFormHelpers.addPair(gdn, 0, 0, "Godown Name*:", godownNameField);
        MasterFormHelpers.addPair(gdn, 0, 1, "Alias / Code:", godownAliasField);
        MasterFormHelpers.addPair(gdn, 0, 2, "Parent Godown:", godownParentCombo);
        MasterFormHelpers.addPair(gdn, 1, 0, "Address:", godownAddressField);
        MasterFormHelpers.addPair(gdn, 1, 1, "Storage Rules:", MasterFormHelpers.rowFlow(
            godownAllowStorageBox, godownOurWithThirdPartyBox, godownThirdPartyWithUsBox
        ));
        formCardPanel.add(gdn, FORM_GODOWN);

        // 10. Stock Group Form
        JPanel sg = formPanel();
        MasterFormHelpers.addPair(sg, 0, 0, "Stock Group Name*:", stockGroupNameField);
        MasterFormHelpers.addPair(sg, 0, 1, "Alias / Code:", stockGroupAliasField);
        MasterFormHelpers.addPair(sg, 0, 2, "Parent Stock Group:", stockGroupParentCombo);
        MasterFormHelpers.addPair(sg, 1, 0, "Default HSN/SAC:", stockGroupHsnField);
        MasterFormHelpers.addPair(sg, 1, 1, "Default GST % / Cess %:", MasterFormHelpers.rowFlow(
            stockGroupGstRateField, stockGroupCessRateField
        ));
        MasterFormHelpers.addPair(sg, 1, 2, "Options:", stockGroupAddQtyBox);
        formCardPanel.add(sg, FORM_STOCK_GROUP);

        // 11. Stock Category Form
        JPanel sc = formPanel();
        MasterFormHelpers.addPair(sc, 0, 0, "Stock Category Name*:", stockCatNameField);
        MasterFormHelpers.addPair(sc, 0, 1, "Alias / Code:", stockCatAliasField);
        MasterFormHelpers.addPair(sc, 0, 2, "Parent Category:", stockCatParentCombo);
        formCardPanel.add(sc, FORM_STOCK_CATEGORY);

        // 12. Stock Item Form
        JPanel si = formPanel();
        stockItemOpenQtyField.setFont(theme.amountFont(12));
        stockItemOpenRateField.setFont(theme.amountFont(12));
        stockItemOpenValueField.setFont(theme.amountFont(12));
        stockItemNrvUnitPriceField.setFont(theme.amountFont(12));
        MasterFormHelpers.addPair(si, 0, 0, "Stock Item Name*:", stockItemNameField);
        MasterFormHelpers.addPair(si, 0, 1, "Part No / Alias:", MasterFormHelpers.rowFlow(stockItemPartNoField, stockItemAliasField));
        MasterFormHelpers.addPair(si, 0, 2, "Description:", stockItemDescField);
        MasterFormHelpers.addPair(si, 1, 0, "Stock Group [Alt+C]:", stockItemGroupCombo);
        MasterFormHelpers.addPair(si, 1, 1, "Stock Category [Alt+C]:", stockItemCategoryCombo);
        MasterFormHelpers.addPair(si, 1, 2, "Base UOM* [Alt+C]:", stockItemBaseUomCombo);
        MasterFormHelpers.addPair(si, 2, 0, "Alternate UOM:", stockItemAltUomCombo);
        MasterFormHelpers.addPair(si, 2, 1, "Alt Ratio (Num / Den):", MasterFormHelpers.rowFlow(
            stockItemConvNumField, stockItemConvDenField
        ));
        MasterFormHelpers.addPair(si, 2, 2, "Costing / Market Val:", MasterFormHelpers.rowFlow(
            stockItemCostingCombo, stockItemMarketValCombo
        ));
        MasterFormHelpers.addPair(si, 3, 0, "GST / Supply:", MasterFormHelpers.rowFlow(
            stockItemGstAppCombo, stockItemSupplyTypeCombo
        ));
        MasterFormHelpers.addPair(si, 3, 1, "HSN / GST% / Cess%:", MasterFormHelpers.rowFlow(
            stockItemHsnField, stockItemGstRateField, stockItemCessRateField
        ));
        MasterFormHelpers.addPair(si, 3, 2, "Tobacco MRP (\u20B9 > 0):", MasterFormHelpers.rowFlow(
            stockItemTobaccoMrpBox, stockItemMrpField
        ));
        MasterFormHelpers.addPair(si, 4, 0, "Batch Tracking:", MasterFormHelpers.rowFlow(
            stockItemBatchesBox, stockItemMfgDateBox, stockItemExpiryBox
        ));
        MasterFormHelpers.addPair(si, 4, 1, "Std Cost / Std Price / NRV:", MasterFormHelpers.rowFlow(
            stockItemStdCostField, stockItemStdPriceField, stockItemNrvUnitPriceField
        ));
        MasterFormHelpers.addPair(si, 4, 2, "Opening Godown:", stockItemOpenGodownCombo);
        MasterFormHelpers.addPair(si, 5, 0, "Open Qty / Rate / Value:", MasterFormHelpers.rowFlow(
            stockItemOpenQtyField, stockItemOpenRateField, stockItemOpenValueField
        ));
        MasterFormHelpers.addPair(si, 5, 1, "Open Batch / Mfg / Exp:", MasterFormHelpers.rowFlow(
            stockItemOpenBatchField, stockItemOpenMfgField, stockItemOpenExpiryField
        ));
        formCardPanel.add(si, FORM_STOCK_ITEM);

        // 13. Price List Form (Multi-Row Slabs)
        JPanel pl = new JPanel(new BorderLayout(4, 4));
        pl.setBackground(BrandSwingTheme.PAPER);
        pl.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        JPanel plTop = formPanel();
        MasterFormHelpers.addPair(plTop, 0, 0, "Price Level Name*:", priceListLevelField);
        MasterFormHelpers.addPair(plTop, 0, 1, "Effective From*:", priceListEffFromField);
        MasterFormHelpers.addPair(plTop, 0, 2, "Currency:", priceListCurrencyField);
        JButton addSlabBtn = theme.createStyledActionButton("+ Add Slab", StateTokenRole.ACTION_SECONDARY);
        addSlabBtn.addActionListener(e -> addPriceListSlabFromInputs());
        JButton removeSlabBtn = theme.createStyledActionButton("- Remove Slab", StateTokenRole.ACTION_SECONDARY);
        removeSlabBtn.addActionListener(e -> {
            int r = priceListSlabsTable.getSelectedRow();
            if (r >= 0) {
                priceListSlabsModel.removeRow(r);
                markDirty();
            }
        });
        MasterFormHelpers.addPair(plTop, 1, 0, "Slab Stock Item*:", priceListSlabItemCombo);
        MasterFormHelpers.addPair(plTop, 1, 1, "From / LessThan Qty:", MasterFormHelpers.rowFlow(
            priceListSlabFromQtyField, priceListSlabToQtyField
        ));
        MasterFormHelpers.addPair(plTop, 1, 2, "Rate / Disc %:", MasterFormHelpers.rowFlow(
            priceListSlabRateField, priceListSlabDiscField, addSlabBtn, removeSlabBtn
        ));
        pl.add(plTop, BorderLayout.NORTH);
        JScrollPane plScroll = new JScrollPane(priceListSlabsTable);
        plScroll.setPreferredSize(new Dimension(880, 90));
        pl.add(plScroll, BorderLayout.CENTER);
        formCardPanel.add(pl, FORM_PRICE_LIST);

        // 14. BOM Form (Multi-Row Components)
        JPanel bom = new JPanel(new BorderLayout(4, 4));
        bom.setBackground(BrandSwingTheme.PAPER);
        bom.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        JPanel bomTop = formPanel();
        MasterFormHelpers.addPair(bomTop, 0, 0, "Finished Stock Item*:", bomFinishedItemCombo);
        MasterFormHelpers.addPair(bomTop, 0, 1, "BOM Name*:", bomNameField);
        MasterFormHelpers.addPair(bomTop, 0, 2, "Unit of Manufacture*:", bomOutputQtyField);
        JButton addCompBtn = theme.createStyledActionButton("+ Add Component", StateTokenRole.ACTION_SECONDARY);
        addCompBtn.addActionListener(e -> addBomComponentFromInputs());
        JButton removeCompBtn = theme.createStyledActionButton("- Remove", StateTokenRole.ACTION_SECONDARY);
        removeCompBtn.addActionListener(e -> {
            int r = bomComponentsTable.getSelectedRow();
            if (r >= 0) {
                bomComponentsModel.removeRow(r);
                markDirty();
            }
        });
        MasterFormHelpers.addPair(bomTop, 1, 0, "Component Item*:", bomCompItemCombo);
        MasterFormHelpers.addPair(bomTop, 1, 1, "Role / Qty / Cost%:", MasterFormHelpers.rowFlow(
            bomCompRoleCombo, bomCompQtyField, bomCompCostAllocField
        ));
        MasterFormHelpers.addPair(bomTop, 1, 2, "Godown:", MasterFormHelpers.rowFlow(
            bomCompGodownCombo, addCompBtn, removeCompBtn
        ));
        bom.add(bomTop, BorderLayout.NORTH);
        JScrollPane bomScroll = new JScrollPane(bomComponentsTable);
        bomScroll.setPreferredSize(new Dimension(880, 90));
        bom.add(bomScroll, BorderLayout.CENTER);
        formCardPanel.add(bom, FORM_BOM);

        // 15. Multi-GSTIN Form
        JPanel gst = formPanel();
        gstRegGstinField.setFont(theme.identifierMonoFont(12));
        gstRegEwbThreshField.setFont(theme.amountFont(12));
        MasterFormHelpers.addPair(gst, 0, 0, "Registration Name*:", gstRegNameField);
        MasterFormHelpers.addPair(gst, 0, 1, "GSTIN* (15-char):", gstRegGstinField);
        MasterFormHelpers.addPair(gst, 0, 2, "State / UT*:", gstRegStateCombo);
        MasterFormHelpers.addPair(gst, 1, 0, "Registration Type:", gstRegTypeCombo);
        MasterFormHelpers.addPair(gst, 1, 1, "GSTR-1 Periodicity:", gstRegPeriodicityCombo);
        MasterFormHelpers.addPair(gst, 1, 2, "Effective From / To:", MasterFormHelpers.rowFlow(
            gstRegEffFromField, gstRegEffToField
        ));
        MasterFormHelpers.addPair(gst, 2, 0, "e-Invoice / From:", MasterFormHelpers.rowFlow(gstRegEinvBox, gstRegEinvFromField));
        MasterFormHelpers.addPair(gst, 2, 1, "e-Way Bill / Threshold:", MasterFormHelpers.rowFlow(gstRegEwbBox, gstRegEwbThreshField));
        MasterFormHelpers.addPair(gst, 2, 2, "LUT / Default HSN / Rate:", MasterFormHelpers.rowFlow(
            gstRegLutField, gstRegDefaultHsnField, gstRegDefaultRateField
        ));
        MasterFormHelpers.addPair(gst, 3, 0, "Flags:", MasterFormHelpers.rowFlow(gstRegDefaultBox, gstRegActiveBox));
        formCardPanel.add(gst, FORM_GST_REG);

        // 16. TDS Nature of Payment Form
        JPanel tds = formPanel();
        tdsSectionField.setFont(theme.identifierMonoFont(12));
        tdsPaymentCodeField.setFont(theme.identifierMonoFont(12));
        MasterFormHelpers.addPair(tds, 0, 0, "Section Code* (e.g. 194J):", tdsSectionField);
        MasterFormHelpers.addPair(tds, 0, 1, "Payment Code* (e.g. 94J):", tdsPaymentCodeField);
        MasterFormHelpers.addPair(tds, 0, 2, "Nature Name*:", tdsNameField);
        MasterFormHelpers.addPair(tds, 1, 0, "Description:", tdsDescField);
        MasterFormHelpers.addPair(tds, 1, 1, "Ind/HUF % / Other % / No-PAN %:", MasterFormHelpers.rowFlow(
            tdsRateIndField, tdsRateOtherField, tdsRateNoPanField
        ));
        MasterFormHelpers.addPair(tds, 1, 2, "Single / Annual Threshold (\u20B9):", MasterFormHelpers.rowFlow(
            tdsSingleThreshField, tdsAnnualThreshField
        ));
        MasterFormHelpers.addPair(tds, 2, 0, "Effective From:", tdsEffFromField);
        MasterFormHelpers.addPair(tds, 2, 1, "Flags:", MasterFormHelpers.rowFlow(tdsIsTcsBox, tdsActiveBox));
        formCardPanel.add(tds, FORM_TDS_NATURE);
    }

    private static JPanel formPanel() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBackground(BrandSwingTheme.PAPER);
        p.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        return p;
    }

    private void installDynamicFieldBehaviours() {
        // Auto-sync state dropdown from 2-digit GSTIN prefix
        gstRegGstinField.getDocument().addDocumentListener(simpleDocListener(() -> {
            markDirty();
            if (syncingGstinState) {
                return;
            }
            String txt = gstRegGstinField.getText().trim();
            if (txt.length() >= 2 && Character.isDigit(txt.charAt(0)) && Character.isDigit(txt.charAt(1))) {
                String code = txt.substring(0, 2);
                if (IndianGstStates.allStates().containsKey(code)) {
                    syncingGstinState = true;
                    try {
                        gstRegStateCombo.setSelectedItem(IndianGstStates.displayOptionForCode(code));
                    } finally {
                        syncingGstinState = false;
                    }
                }
            }
        }));

        // Auto-compute exact BigDecimal Opening Value = Qty * Rate on Stock Item
        Runnable recomputeStockOpeningValue = () -> {
            markDirty();
            if (hydratingForm) {
                return;
            }
            try {
                BigDecimal qty = MasterFormHelpers.parseDecimalStrict(stockItemOpenQtyField.getText(), BigDecimal.ZERO, "Opening Qty");
                BigDecimal rate = MasterFormHelpers.parseDecimalStrict(stockItemOpenRateField.getText(), BigDecimal.ZERO, "Opening Rate");
                BigDecimal val = qty.multiply(rate).setScale(2, RoundingMode.HALF_UP);
                hydratingForm = true;
                try {
                    stockItemOpenValueField.setText(val.toPlainString());
                } finally {
                    hydratingForm = false;
                }
            } catch (IllegalArgumentException ignored) {
                // Keep partial input untouched while user finishes typing
            }
        };
        stockItemOpenQtyField.getDocument().addDocumentListener(simpleDocListener(recomputeStockOpeningValue));
        stockItemOpenRateField.getDocument().addDocumentListener(simpleDocListener(recomputeStockOpeningValue));

        // Toggle compound UOM constituent selectors cleanly
        uomTypeCombo.addActionListener(e -> {
            markDirty();
            boolean compound = "COMPOUND".equalsIgnoreCase(String.valueOf(uomTypeCombo.getSelectedItem()));
            uomFirstCombo.setEnabled(compound);
            uomConversionField.setEnabled(compound);
            uomSecondCombo.setEnabled(compound);
        });
        uomFirstCombo.setEnabled(false);
        uomConversionField.setEnabled(false);
        uomSecondCombo.setEnabled(false);

        // Reload Forex Rates when foreign currency changes
        forexCurrencyCombo.setOnSelectionChanged(opt -> {
            if (!hydratingForm && "MASTER:FOREX_RATES".equals(currentRoute) && opt != null && opt.id() != null) {
                loadForexRatesForCurrency(opt.id());
            }
        });

        // Filter Cost Centre parents strictly by selected Cost Category
        costCentreCategoryCombo.setOnSelectionChanged(opt -> refreshCostCentreParentOptionsForCategory(
            opt != null ? opt.id() : null,
            selectedRecord != null ? selectedRecord.id() : null
        ));

        // Live local Number Series preview when typing prefix/suffix/startingNumber/width
        Runnable updateLocalNsPreview = () -> {
            markDirty();
            String prefix = nsPrefixField.getText();
            String suffix = nsSuffixField.getText();
            long start = 1L;
            int width = 4;
            try {
                start = MasterFormHelpers.parseLongStrict(nsStartNumberField.getText(), 1L, 1L, "Starting Number");
                width = MasterFormHelpers.parseIntStrict(nsMinWidthField.getText(), 4, 1, 12, "Width");
            } catch (IllegalArgumentException ignored) {
                // Show raw preview while typing
            }
            String numStr = nsPrefillZeroBox.isSelected()
                ? String.format("%0" + width + "d", start)
                : Long.toString(start);
            nsPreviewLabel.setText("Preview: " + prefix + numStr + suffix);
        };
        nsPrefixField.getDocument().addDocumentListener(simpleDocListener(updateLocalNsPreview));
        nsSuffixField.getDocument().addDocumentListener(simpleDocListener(updateLocalNsPreview));
        nsStartNumberField.getDocument().addDocumentListener(simpleDocListener(updateLocalNsPreview));
        nsMinWidthField.getDocument().addDocumentListener(simpleDocListener(updateLocalNsPreview));
        nsPrefillZeroBox.addActionListener(e -> updateLocalNsPreview.run());

        // Attach dirty listeners to all key form inputs
        List<JTextField> trackedTextFields = List.of(
            groupNameField, groupAliasField, groupScheduleIiiField, groupDefaultHsnField, groupDefaultGstRateField,
            ledgerNameField, ledgerAliasField, ledgerOpeningBalField, ledgerCreditDaysField, ledgerCreditLimitField,
            ledgerHsnField, ledgerGstRateField, ledgerCessRateField, ledgerRoundingLimitField, ledgerPincodeField,
            ledgerMailingNameField, ledgerMailingAddressField, ledgerGstinField, ledgerPanField, ledgerMsmeUdyamField,
            ledgerLowerTdsCertField, ledgerLowerTdsRateField, ledgerBankHolderField, ledgerBankAccountField,
            ledgerBankIfscField, ledgerBankNameField, ledgerBankBranchField, ledgerBankUpiField,
            currencyIsoField, currencySymbolField, currencyFormalNameField, currencyDecimalsField, currencyDecimalSymbolField,
            forexDateField, forexStdRateField, forexSellingRateField, forexBuyingRateField,
            costCategoryNameField, costCentreNameField, costCentreAliasField,
            voucherTypeNameField, voucherTypeAbbrField,
            uomSymbolField, uomFormalNameField, uomUqcField, uomDecimalsField, uomConversionField,
            godownNameField, godownAliasField, godownAddressField,
            stockGroupNameField, stockGroupAliasField, stockGroupHsnField, stockGroupGstRateField, stockGroupCessRateField,
            stockCatNameField, stockCatAliasField,
            stockItemNameField, stockItemAliasField, stockItemPartNoField, stockItemDescField,
            stockItemStdCostField, stockItemStdPriceField, stockItemNrvUnitPriceField,
            stockItemHsnField, stockItemGstRateField, stockItemMrpField,
            priceListLevelField, priceListEffFromField, bomNameField, bomOutputQtyField,
            gstRegNameField, gstRegEffFromField, gstRegEffToField, gstRegEwbThreshField,
            tdsSectionField, tdsPaymentCodeField, tdsNameField, tdsDescField, tdsRateIndField,
            tdsRateOtherField, tdsRateNoPanField, tdsSingleThreshField, tdsAnnualThreshField
        );
        DocumentListener dirtyDoc = simpleDocListener(this::markDirty);
        for (JTextField tf : trackedTextFields) {
            tf.getDocument().addDocumentListener(dirtyDoc);
        }

        List<JCheckBox> trackedCheckBoxes = List.of(
            groupAffectsGrossProfitBox, groupSubledgerBox, groupNetDrCrBox, groupUsedForCalcBox,
            ledgerBillWiseBox, ledgerCheckCreditDaysBox, ledgerCostCentresBox, ledgerInventoryAffectedBox,
            ledgerTdsApplicableBox, ledgerLowerTdsBox, ledgerClearBankBox, ledgerActiveBox,
            currencyMillionsBox, currencySuffixBox, currencySpaceBox,
            costCatRevBox, costCatNonRevBox,
            vtPreventDupBox, vtUseEffectiveDatesBox, vtAllowZeroBox, vtOptionalDefaultBox,
            vtNarrationPerLedgerBox, vtPrintAfterSaveBox, vtMfgJournalBox,
            godownAllowStorageBox, godownOurWithThirdPartyBox, godownThirdPartyWithUsBox,
            stockGroupAddQtyBox, stockItemBatchesBox, stockItemMfgDateBox, stockItemExpiryBox, stockItemTobaccoMrpBox,
            gstRegEinvBox, gstRegEwbBox, gstRegDefaultBox, gstRegActiveBox,
            tdsIsTcsBox, tdsActiveBox
        );
        for (JCheckBox cb : trackedCheckBoxes) {
            cb.addActionListener(e -> markDirty());
        }
    }

    private void markDirty() {
        if (!hydratingForm) {
            this.formDirty = true;
        }
    }

    public boolean isFormDirty() {
        return formDirty;
    }

    public void clearDirtyFlag() {
        this.formDirty = false;
    }

    public void clearDirtyAndReset() {
        this.formDirty = false;
        this.errorBannerLabel.setText(" ");
        resetFormFieldsForRoute(currentRoute);
    }

    public void setInlineMasterModalOpener(InlineMasterModalOpener opener) {
        this.inlineMasterModalOpener = opener;
    }

    public void setDeleteConfirmationHandler(DeleteConfirmationHandler handler) {
        this.deleteConfirmationHandler = handler;
    }

    public void setEditLogModalOpener(Consumer<EditLogTarget> opener) {
        this.editLogModalOpener = opener;
    }

    public void setSpellingErrorHandler(Consumer<StrictMasterComboBox.SpellingErrorEvent> handler) {
        this.spellingErrorHandler = handler;
    }

    public void setOnMasterMutatedCallback(Runnable callback) {
        this.onMasterMutatedCallback = callback;
    }

    public String currentRoute() {
        return currentRoute;
    }

    public WorkbenchMode activeMode() {
        return activeMode;
    }

    public JButton saveMasterButton() {
        return saveMasterBtn;
    }

    public JButton deleteMasterButton() {
        return deleteMasterBtn;
    }

    public JButton editLogButton() {
        return editLogBtn;
    }

    public JCheckBox showInactiveCheckBox() {
        return showInactiveCheckBox;
    }

    public JLabel errorBannerLabel() {
        return errorBannerLabel;
    }

    public JLabel emptyStateLabel() {
        return emptyStateLabel;
    }

    public JTable mastersTable() {
        return mastersTable;
    }

    public CoaTreeExplorerPanel coaTreeExplorerPanel() {
        return coaTreeExplorerPanel;
    }

    public Optional<MasterRowRecord> selectedRecord() {
        return Optional.ofNullable(selectedRecord);
    }

    public List<MasterRowRecord> loadedRecords() {
        return Collections.unmodifiableList(tableRecords);
    }

    // Legacy compatibility field accessors delegating cleanly to active route's real controls
    public JTextField codeOrSymbolField() {
        return switch (currentRoute) {
            case "MASTER:GROUP" -> groupAliasField;
            case "MASTER:LEDGER" -> ledgerAliasField;
            case "MASTER:CURRENCY" -> currencyIsoField;
            case "MASTER:FOREX_RATES" -> forexDateField;
            case "MASTER:COST_CENTRE" -> costCentreAliasField;
            case "MASTER:VOUCHER_TYPE" -> voucherTypeAbbrField;
            case "MASTER:UOM" -> uomSymbolField;
            case "MASTER:GODOWN" -> godownAliasField;
            case "MASTER:STOCK_GROUP" -> stockGroupAliasField;
            case "MASTER:STOCK_CATEGORY" -> stockCatAliasField;
            case "MASTER:STOCK_ITEM" -> stockItemPartNoField;
            case "MASTER:PRICE_LIST" -> priceListLevelField;
            case "MASTER:BOM" -> bomNameField;
            case "STATUTORY:GST_REGISTRATIONS", "STATUTORY:GST_DETAILS", "STATUTORY:COMPANY_PAN_CIN" -> gstRegGstinField;
            case "STATUTORY:TDS_NATURE" -> tdsSectionField;
            default -> ledgerAliasField;
        };
    }

    public JTextField nameField() {
        return switch (currentRoute) {
            case "MASTER:GROUP" -> groupNameField;
            case "MASTER:LEDGER" -> ledgerNameField;
            case "MASTER:CURRENCY" -> currencyFormalNameField;
            case "MASTER:FOREX_RATES" -> forexCurrencyCombo.editorField();
            case "MASTER:COST_CATEGORY" -> costCategoryNameField;
            case "MASTER:COST_CENTRE" -> costCentreNameField;
            case "MASTER:VOUCHER_TYPE" -> voucherTypeNameField;
            case "MASTER:UOM" -> uomFormalNameField;
            case "MASTER:GODOWN" -> godownNameField;
            case "MASTER:STOCK_GROUP" -> stockGroupNameField;
            case "MASTER:STOCK_CATEGORY" -> stockCatNameField;
            case "MASTER:STOCK_ITEM" -> stockItemNameField;
            case "MASTER:PRICE_LIST" -> priceListLevelField;
            case "MASTER:BOM" -> bomNameField;
            case "STATUTORY:GST_REGISTRATIONS", "STATUTORY:GST_DETAILS", "STATUTORY:COMPANY_PAN_CIN" -> gstRegNameField;
            case "STATUTORY:TDS_NATURE" -> tdsNameField;
            default -> ledgerNameField;
        };
    }

    public JTextField parentOrGroupField() {
        return switch (currentRoute) {
            case "MASTER:GROUP" -> groupParentCombo.editorField();
            case "MASTER:LEDGER" -> ledgerGroupCombo.editorField();
            case "MASTER:FOREX_RATES" -> forexCurrencyCombo.editorField();
            case "MASTER:COST_CENTRE" -> costCentreCategoryCombo.editorField();
            case "MASTER:GODOWN" -> godownParentCombo.editorField();
            case "MASTER:STOCK_GROUP" -> stockGroupParentCombo.editorField();
            case "MASTER:STOCK_CATEGORY" -> stockCatParentCombo.editorField();
            case "MASTER:STOCK_ITEM" -> stockItemGroupCombo.editorField();
            case "MASTER:BOM" -> bomFinishedItemCombo.editorField();
            default -> ledgerGroupCombo.editorField();
        };
    }

    public JTextField amountOrRateField() {
        return switch (currentRoute) {
            case "MASTER:GROUP" -> groupDefaultGstRateField;
            case "MASTER:LEDGER" -> ledgerOpeningBalField;
            case "MASTER:CURRENCY" -> currencyDecimalsField;
            case "MASTER:FOREX_RATES" -> forexStdRateField;
            case "MASTER:UOM" -> uomDecimalsField;
            case "MASTER:STOCK_GROUP" -> stockGroupGstRateField;
            case "MASTER:STOCK_ITEM" -> stockItemGstRateField;
            case "MASTER:PRICE_LIST" -> priceListSlabRateField;
            case "MASTER:BOM" -> bomOutputQtyField;
            case "STATUTORY:GST_REGISTRATIONS", "STATUTORY:GST_DETAILS", "STATUTORY:COMPANY_PAN_CIN" -> gstRegEwbThreshField;
            case "STATUTORY:TDS_NATURE" -> tdsRateIndField;
            default -> ledgerOpeningBalField;
        };
    }

    public JTextField statutoryOrHsnField() {
        return switch (currentRoute) {
            case "MASTER:GROUP" -> groupDefaultHsnField;
            case "MASTER:LEDGER" -> ledgerGstinField;
            case "MASTER:CURRENCY" -> currencySymbolField;
            case "MASTER:UOM" -> uomUqcField;
            case "MASTER:GODOWN" -> godownAddressField;
            case "MASTER:STOCK_GROUP" -> stockGroupHsnField;
            case "MASTER:STOCK_ITEM" -> stockItemHsnField;
            case "STATUTORY:GST_REGISTRATIONS", "STATUTORY:GST_DETAILS", "STATUTORY:COMPANY_PAN_CIN" -> gstRegGstinField;
            case "STATUTORY:TDS_NATURE" -> tdsPaymentCodeField;
            default -> ledgerGstinField;
        };
    }

    public static String[] columnHeadersForRoute(String route) {
        return switch (route) {
            case "MASTER:COA_TREE" -> new String[]{
                "Particulars (Account Group / Ledger)", "Type & Nature", "Alias / GSTIN", "Opening Debit (\u20B9)", "Opening Credit (\u20B9)"
            };
            case "MASTER:GROUP" -> new String[]{
                "Group Code", "Group Name", "Parent Group", "Opening Dr (\u20B9)", "Opening Cr (\u20B9)"
            };
            case "MASTER:LEDGER" -> new String[]{
                "Alias / Code", "Ledger Name", "Under Group", "Opening Balance (\u20B9)", "GSTIN / Currency"
            };
            case "MASTER:CURRENCY" -> new String[]{
                "ISO Code", "Symbol", "Formal Name", "Decimal Places", "Show in Millions"
            };
            case "MASTER:FOREX_RATES" -> new String[]{
                "Currency Code", "Effective Date", "Standard Rate (\u20B9)", "Selling Rate (\u20B9)", "Buying Rate (\u20B9)"
            };
            case "MASTER:COST_CATEGORY" -> new String[]{
                "Category Code", "Category Name", "Allocate Revenue", "Allocate Non-Revenue", "Status"
            };
            case "MASTER:COST_CENTRE" -> new String[]{
                "Cost Centre Code", "Cost Centre Name", "Cost Category", "Parent Cost Centre", "Status"
            };
            case "MASTER:VOUCHER_TYPE" -> new String[]{
                "Voucher Type", "Base Category", "Numbering Method", "Prevent Duplicates", "Default Mode"
            };
            case "MASTER:STOCK_GROUP" -> new String[]{
                "Group Code", "Stock Group Name", "Parent Stock Group", "Add Quantities", "Default HSN / GST %"
            };
            case "MASTER:STOCK_CATEGORY" -> new String[]{
                "Category Code", "Stock Category Name", "Parent Category", "Item Count", "Status"
            };
            case "MASTER:STOCK_ITEM" -> new String[]{
                "SKU / Code", "Stock Item Name", "Stock Group / UOM", "Valuation Method", "HSN / GST Rate %"
            };
            case "MASTER:UOM" -> new String[]{
                "UOM Symbol", "Formal Name", "GST UQC Code", "Decimal Places", "Simple / Compound"
            };
            case "MASTER:GODOWN" -> new String[]{
                "Godown Code", "Godown / Location Name", "Parent Location", "Storage Allowed", "Address / State"
            };
            case "MASTER:PRICE_LIST" -> new String[]{
                "Price Level", "Stock Item", "Effective From", "Rate (\u20B9)", "Discount % / Slab"
            };
            case "MASTER:BOM" -> new String[]{
                "BOM Code", "BOM Name", "Finished Stock Item", "Standard Batch Qty", "Components Count"
            };
            case "STATUTORY:GST_REGISTRATIONS", "STATUTORY:GST_DETAILS", "STATUTORY:COMPANY_PAN_CIN" -> new String[]{
                "State Code", "GSTIN / PAN", "Registration Type", "Periodicity / e-Invoice", "e-Way Bill Threshold (\u20B9)"
            };
            case "STATUTORY:TDS_NATURE" -> new String[]{
                "TDS Section", "Nature of Payment", "Payment Code", "Rate Ind/Co (%)", "Threshold Limit (\u20B9)"
            };
            default -> new String[]{
                "Code / Symbol", "Name", "Parent / Group", "Opening / Rate", "Statutory / HSN / GSTIN"
            };
        };
    }

    public void activateRoute(String route) {
        Objects.requireNonNull(route, "route must not be null");
        String canonicalRoute;
        if (route.startsWith("MASTER_CREATE:")) {
            this.activeMode = WorkbenchMode.CREATE;
            canonicalRoute = "MASTER:" + route.substring("MASTER_CREATE:".length());
        } else if (route.startsWith("STATUTORY_CREATE:")) {
            this.activeMode = WorkbenchMode.CREATE;
            canonicalRoute = "STATUTORY:" + route.substring("STATUTORY_CREATE:".length());
        } else if (route.startsWith("MASTER_ALTER:")) {
            this.activeMode = WorkbenchMode.ALTER;
            canonicalRoute = "MASTER:" + route.substring("MASTER_ALTER:".length());
        } else if (route.startsWith("STATUTORY_ALTER:")) {
            this.activeMode = WorkbenchMode.ALTER;
            canonicalRoute = "STATUTORY:" + route.substring("STATUTORY_ALTER:".length());
        } else {
            this.activeMode = WorkbenchMode.EXPLORE;
            canonicalRoute = route;
        }
        this.currentRoute = canonicalRoute;
        this.selectedRecord = null;
        this.formDirty = false;
        this.errorBannerLabel.setText(" ");
        this.epochGuard.onViewChanged(canonicalRoute);

        String modeTag = activeMode == WorkbenchMode.EXPLORE ? "" : " [" + activeMode.name() + "]";
        this.activeMasterRouteLabel.setText("Master: " + canonicalRoute + modeTag);
        this.tableModel.setColumnIdentifiers(columnHeadersForRoute(canonicalRoute));
        this.tableModel.setRowCount(0);
        this.tableRecords.clear();
        this.emptyStateLabel.setVisible(false);
        this.workbenchTitleLabel.setText("Masters Workbench" + modeTag + " \u2014 " + canonicalRoute);
        this.saveMasterBtn.setText(switch (activeMode) {
            case CREATE -> "Create Master [Ctrl+A]";
            case ALTER -> "Alter Master [Ctrl+A]";
            case EXPLORE -> "Save Master [Ctrl+A]";
        });

        if ("MASTER:COA_TREE".equals(canonicalRoute)) {
            centerCardLayout.show(centerCardPanel, CENTER_CARD_COA_TREE);
            coaTreeExplorerPanel.selectMasterView(CoaTreeExplorerPanel.CoaMasterView.GROUPS_AND_LEDGERS, false);
        } else {
            centerCardLayout.show(centerCardPanel, CENTER_CARD_STANDARD);
            formCardLayout.show(formCardPanel, formCardKeyForRoute(canonicalRoute));
            resetFormFieldsForRoute(canonicalRoute);
        }
        updateActionButtonsEnabledState();
        loadRouteFromServerOrSeed(canonicalRoute);
    }

    private static String formCardKeyForRoute(String canonicalRoute) {
        return switch (canonicalRoute) {
            case "STATUTORY:GST_REGISTRATIONS", "STATUTORY:GST_DETAILS", "STATUTORY:COMPANY_PAN_CIN" -> FORM_GST_REG;
            case "MASTER:COA_TREE" -> FORM_GROUP;
            default -> canonicalRoute;
        };
    }

    public void resetCurrentFormToCreateMode() {
        this.activeMode = WorkbenchMode.CREATE;
        this.selectedRecord = null;
        this.mastersTable.clearSelection();
        this.saveMasterBtn.setText("Create Master [Ctrl+A]");
        this.errorBannerLabel.setText(" ");
        resetFormFieldsForRoute(currentRoute);
        this.formDirty = false;
        updateActionButtonsEnabledState();
    }

    private void resetFormFieldsForRoute(String route) {
        hydratingForm = true;
        try {
            switch (route) {
                case "MASTER:GROUP" -> {
                    groupNameField.setText("");
                    groupNameField.setEditable(true);
                    groupAliasField.setText("");
                    groupParentCombo.clearSelectionSilently();
                    groupParentCombo.setEnabled(true);
                    groupNatureCombo.setSelectedItem("ASSETS");
                    groupNatureCombo.setEnabled(true);
                    groupAffectsGrossProfitBox.setSelected(false);
                    groupAffectsGrossProfitBox.setEnabled(true);
                    groupSubledgerBox.setSelected(false);
                    groupNetDrCrBox.setSelected(false);
                    groupUsedForCalcBox.setSelected(false);
                    groupAllocatePurchaseCombo.setSelectedItem("NOT_APPLICABLE");
                    groupScheduleIiiField.setText("");
                    groupDefaultHsnField.setText("");
                    groupDefaultGstRateField.setText("");
                }
                case "MASTER:LEDGER" -> {
                    ledgerNameField.setText("");
                    ledgerNameField.setEditable(true);
                    ledgerAliasField.setText("");
                    ledgerGroupCombo.clearSelectionSilently();
                    ledgerGroupCombo.setEnabled(true);
                    ledgerOpeningBalField.setText("0.00");
                    ledgerOpeningSideCombo.setSelectedItem("DR");
                    ledgerCurrencyCombo.setSelectedItem("INR");
                    ledgerBillWiseBox.setSelected(false);
                    ledgerCreditDaysField.setText("");
                    ledgerCheckCreditDaysBox.setSelected(false);
                    ledgerCreditLimitField.setText("");
                    ledgerCostCentresBox.setSelected(false);
                    ledgerInventoryAffectedBox.setSelected(false);
                    ledgerTaxTypeCombo.setSelectedItem("NONE");
                    ledgerDutyHeadCombo.setSelectedItem("");
                    ledgerGstAppCombo.setSelectedItem("UNDEFINED");
                    ledgerGstSupplyCombo.setSelectedItem("GOODS");
                    ledgerHsnField.setText("");
                    ledgerGstRateField.setText("");
                    ledgerCessRateField.setText("");
                    ledgerAppropriationBasisCombo.setSelectedItem("");
                    ledgerRoundingMethodCombo.setSelectedItem("NONE");
                    ledgerRoundingLimitField.setText("");
                    ledgerPartyRegTypeCombo.setSelectedItem("");
                    ledgerStateCombo.setSelectedItem(IndianGstStates.displayOptionForCode("33"));
                    ledgerPincodeField.setText("");
                    ledgerMailingNameField.setText("");
                    ledgerMailingAddressField.setText("");
                    ledgerGstinField.setText("");
                    ledgerPanField.setText("");
                    ledgerMsmeTypeCombo.setSelectedItem("");
                    ledgerMsmeUdyamField.setText("");
                    ledgerTdsApplicableBox.setSelected(false);
                    ledgerTdsNatureCombo.clearSelectionSilently();
                    ledgerTdsDeducteeCombo.setSelectedItem("");
                    ledgerLowerTdsBox.setSelected(false);
                    ledgerLowerTdsCertField.setText("");
                    ledgerLowerTdsRateField.setText("");
                    ledgerLowerTdsFromField.setText("");
                    ledgerLowerTdsToField.setText("");
                    ledgerBankHolderField.setText("");
                    ledgerBankAccountField.setText("");
                    ledgerBankIfscField.setText("");
                    ledgerBankNameField.setText("");
                    ledgerBankBranchField.setText("");
                    ledgerBankUpiField.setText("");
                    ledgerClearBankBox.setSelected(false);
                    ledgerActiveBox.setSelected(true);
                }
                case "MASTER:CURRENCY" -> {
                    currencyIsoField.setText("");
                    currencyIsoField.setEditable(true);
                    currencySymbolField.setText("");
                    currencyFormalNameField.setText("");
                    currencyDecimalsField.setText("2");
                    currencyDecimalSymbolField.setText("Cents");
                    currencyMillionsBox.setSelected(false);
                    currencySuffixBox.setSelected(false);
                    currencySpaceBox.setSelected(true);
                }
                case "MASTER:FOREX_RATES" -> {
                    forexDateField.setText(LocalDate.of(2026, 4, 1).toString());
                    forexStdRateField.setText("");
                    forexSellingRateField.setText("");
                    forexBuyingRateField.setText("");
                }
                case "MASTER:COST_CATEGORY" -> {
                    costCategoryNameField.setText("");
                    costCategoryNameField.setEditable(true);
                    costCatRevBox.setSelected(true);
                    costCatNonRevBox.setSelected(false);
                }
                case "MASTER:COST_CENTRE" -> {
                    costCentreNameField.setText("");
                    costCentreAliasField.setText("");
                    costCentreParentCombo.clearSelectionSilently();
                }
                case "MASTER:VOUCHER_TYPE" -> {
                    hydratedVoucherType = null;
                    voucherTypeNameField.setText("");
                    voucherTypeNameField.setEditable(true);
                    voucherTypeAbbrField.setText("");
                    voucherTypeCategoryCombo.setSelectedItem("SALES");
                    voucherTypeCategoryCombo.setEnabled(true);
                    voucherTypeNumberingCombo.setSelectedItem("AUTOMATIC_RETAIN_NUMBERS");
                    voucherTypeEntryModeCombo.setSelectedItem("ITEM_INVOICE");
                    voucherTypeApprovalCombo.setSelectedItem("SINGLE_STEP");
                    vtPostsAccountingBox.setSelected(true);
                    vtMovesInventoryBox.setSelected(true);
                    vtPreventDupBox.setSelected(true);
                    vtUseEffectiveDatesBox.setSelected(false);
                    vtAllowZeroBox.setSelected(false);
                    vtOptionalDefaultBox.setSelected(false);
                    vtNarrationPerLedgerBox.setSelected(false);
                    vtPrintAfterSaveBox.setSelected(false);
                    vtMfgJournalBox.setSelected(false);
                    nsSeriesNameField.setText("Default");
                    nsPrefixField.setText("");
                    nsSuffixField.setText("");
                    nsStartNumberField.setText("1");
                    nsMinWidthField.setText("4");
                    nsPrefillZeroBox.setSelected(true);
                    nsRestartCombo.setSelectedItem("YEARLY");
                    nsPreviewLabel.setText("Preview: 0001");
                    activeNumberSeriesVersionNo = 1L;
                }
                case "MASTER:UOM" -> {
                    uomTypeCombo.setSelectedItem("SIMPLE");
                    uomSymbolField.setText("");
                    uomFormalNameField.setText("");
                    uomUqcField.setText("");
                    uomDecimalsField.setText("0");
                    uomFirstCombo.clearSelectionSilently();
                    uomConversionField.setText("");
                    uomSecondCombo.clearSelectionSilently();
                }
                case "MASTER:GODOWN" -> {
                    godownNameField.setText("");
                    godownNameField.setEditable(true);
                    godownAliasField.setText("");
                    godownParentCombo.clearSelectionSilently();
                    godownAddressField.setText("");
                    godownAllowStorageBox.setSelected(true);
                    godownOurWithThirdPartyBox.setSelected(false);
                    godownThirdPartyWithUsBox.setSelected(false);
                }
                case "MASTER:STOCK_GROUP" -> {
                    stockGroupNameField.setText("");
                    stockGroupAliasField.setText("");
                    stockGroupParentCombo.clearSelectionSilently();
                    stockGroupAddQtyBox.setSelected(true);
                    stockGroupHsnField.setText("");
                    stockGroupGstRateField.setText("");
                    stockGroupCessRateField.setText("");
                }
                case "MASTER:STOCK_CATEGORY" -> {
                    stockCatNameField.setText("");
                    stockCatAliasField.setText("");
                    stockCatParentCombo.clearSelectionSilently();
                }
                case "MASTER:STOCK_ITEM" -> {
                    stockItemNameField.setText("");
                    stockItemAliasField.setText("");
                    stockItemPartNoField.setText("");
                    stockItemDescField.setText("");
                    stockItemGroupCombo.clearSelectionSilently();
                    stockItemCategoryCombo.clearSelectionSilently();
                    stockItemBaseUomCombo.clearSelectionSilently();
                    stockItemAltUomCombo.clearSelectionSilently();
                    stockItemConvNumField.setText("");
                    stockItemConvDenField.setText("");
                    stockItemCostingCombo.setSelectedItem("AVG_COST");
                    stockItemMarketValCombo.setSelectedItem("AVG_PRICE");
                    stockItemStdCostField.setText("");
                    stockItemStdPriceField.setText("");
                    stockItemNrvUnitPriceField.setText("");
                    stockItemBatchesBox.setSelected(false);
                    stockItemMfgDateBox.setSelected(false);
                    stockItemExpiryBox.setSelected(false);
                    stockItemGstAppCombo.setSelectedItem("APPLICABLE");
                    stockItemSupplyTypeCombo.setSelectedItem("GOODS");
                    stockItemHsnField.setText("");
                    stockItemGstRateField.setText("");
                    stockItemCessRateField.setText("");
                    stockItemTobaccoMrpBox.setSelected(false);
                    stockItemMrpField.setText("");
                    stockItemOpenQtyField.setText("0");
                    stockItemOpenRateField.setText("0.00");
                    stockItemOpenValueField.setText("0.00");
                    stockItemOpenGodownCombo.clearSelectionSilently();
                    stockItemOpenBatchField.setText("");
                    stockItemOpenMfgField.setText("");
                    stockItemOpenExpiryField.setText("");
                }
                case "MASTER:PRICE_LIST" -> {
                    priceListLevelField.setText("");
                    priceListEffFromField.setText(LocalDate.of(2026, 4, 1).toString());
                    priceListCurrencyField.setText("INR");
                    priceListSlabItemCombo.clearSelectionSilently();
                    priceListSlabFromQtyField.setText("0");
                    priceListSlabToQtyField.setText("");
                    priceListSlabRateField.setText("0.00");
                    priceListSlabDiscField.setText("0.00");
                    priceListSlabsModel.setRowCount(0);
                }
                case "MASTER:BOM" -> {
                    bomFinishedItemCombo.clearSelectionSilently();
                    bomNameField.setText("");
                    bomOutputQtyField.setText("1.000");
                    bomCompItemCombo.clearSelectionSilently();
                    bomCompRoleCombo.setSelectedItem("COMPONENT");
                    bomCompQtyField.setText("1.000");
                    bomCompGodownCombo.clearSelectionSilently();
                    bomCompCostAllocField.setText("0.00");
                    bomComponentsModel.setRowCount(0);
                }
                case "STATUTORY:GST_REGISTRATIONS", "STATUTORY:GST_DETAILS", "STATUTORY:COMPANY_PAN_CIN" -> {
                    gstRegNameField.setText("");
                    gstRegGstinField.setText("");
                    gstRegStateCombo.setSelectedItem(IndianGstStates.displayOptionForCode("33"));
                    gstRegTypeCombo.setSelectedItem("REGULAR");
                    gstRegPeriodicityCombo.setSelectedItem("MONTHLY");
                    gstRegEffFromField.setText(LocalDate.of(2026, 4, 1).toString());
                    gstRegEffToField.setText("");
                    gstRegEinvBox.setSelected(false);
                    gstRegEinvFromField.setText("");
                    gstRegEwbBox.setSelected(true);
                    gstRegEwbThreshField.setText("50000.00");
                    gstRegLutField.setText("");
                    gstRegDefaultHsnField.setText("");
                    gstRegDefaultRateField.setText("");
                    gstRegDefaultBox.setSelected(false);
                    gstRegActiveBox.setSelected(true);
                }
                case "STATUTORY:TDS_NATURE" -> {
                    tdsSectionField.setText("");
                    tdsPaymentCodeField.setText("");
                    tdsNameField.setText("");
                    tdsDescField.setText("");
                    tdsRateIndField.setText("1.00");
                    tdsRateOtherField.setText("2.00");
                    tdsRateNoPanField.setText("20.00");
                    tdsSingleThreshField.setText("30000.00");
                    tdsAnnualThreshField.setText("100000.00");
                    tdsIsTcsBox.setSelected(false);
                    tdsEffFromField.setText(LocalDate.of(2026, 4, 1).toString());
                    tdsActiveBox.setSelected(true);
                }
                default -> {
                }
            }
        } finally {
            hydratingForm = false;
        }
    }

    private void onMasterTableRowSelected() {
        int row = mastersTable.getSelectedRow();
        if (row < 0 || row >= tableRecords.size()) {
            this.selectedRecord = null;
            updateActionButtonsEnabledState();
            return;
        }
        MasterRowRecord rec = tableRecords.get(row);
        this.selectedRecord = rec;
        if (activeMode == WorkbenchMode.ALTER || activeMode == WorkbenchMode.EXPLORE) {
            this.activeMode = WorkbenchMode.ALTER;
            this.saveMasterBtn.setText("Alter Master [Ctrl+A]");
            hydrateFormFromRecord(rec);
        }
        updateActionButtonsEnabledState();
    }

    public void selectRowForAlter(int rowIndex) {
        if (rowIndex >= 0 && rowIndex < tableRecords.size()) {
            this.activeMode = WorkbenchMode.ALTER;
            this.mastersTable.setRowSelectionInterval(rowIndex, rowIndex);
            onMasterTableRowSelected();
        }
    }

    private void hydrateFormFromRecord(MasterRowRecord rec) {
        if (rec == null || rec.dto() == null) {
            return;
        }
        hydratingForm = true;
        try {
            Object dto = rec.dto();
            if (dto instanceof MasterDtos.AccountGroupDto g) {
                groupNameField.setText(MasterFormHelpers.nonNull(g.name()));
                groupNameField.setEditable(!g.isSystemGroup());
                groupAliasField.setText(MasterFormHelpers.nonNull(g.aliasCode()));
                if (g.parentGroupId() != null) {
                    groupParentCombo.addOrUpdateAndSelect(new StrictMasterComboBox.MasterOption(
                        g.parentGroupId(), MasterFormHelpers.nonNull(g.parentGroupName()), null, g.nature()
                    ));
                } else {
                    groupParentCombo.clearSelectionSilently();
                }
                groupParentCombo.setEnabled(!g.isSystemGroup());
                groupNatureCombo.setSelectedItem(g.nature() != null ? g.nature() : "ASSETS");
                groupNatureCombo.setEnabled(!g.isSystemGroup());
                groupAffectsGrossProfitBox.setSelected(g.affectsGrossProfit());
                groupAffectsGrossProfitBox.setEnabled(!g.isSystemGroup());
                groupSubledgerBox.setSelected(g.behavesLikeSubledger());
                groupNetDrCrBox.setSelected(g.netDebitCreditForReporting());
                groupUsedForCalcBox.setSelected(g.usedForCalculation());
                if (g.methodToAllocatePurchase() != null) {
                    groupAllocatePurchaseCombo.setSelectedItem(g.methodToAllocatePurchase());
                }
                groupScheduleIiiField.setText(MasterFormHelpers.nonNull(g.scheduleIiiLineCode()));
                groupDefaultHsnField.setText(MasterFormHelpers.nonNull(g.defaultHsnSacCode()));
                groupDefaultGstRateField.setText(MasterFormHelpers.optionalDecimalText(g.defaultGstRatePct()));
            } else if (dto instanceof LedgerDto l) {
                ledgerNameField.setText(MasterFormHelpers.nonNull(l.name()));
                ledgerNameField.setEditable(!l.isSystemLedger());
                ledgerAliasField.setText(MasterFormHelpers.nonNull(l.aliasCode()));
                if (l.groupId() != null) {
                    ledgerGroupCombo.addOrUpdateAndSelect(new StrictMasterComboBox.MasterOption(
                        l.groupId(), MasterFormHelpers.nonNull(l.groupName()), null, l.nature()
                    ));
                }
                ledgerGroupCombo.setEnabled(!l.isSystemLedger());
                ledgerOpeningBalField.setText(MasterFormHelpers.decimalText(l.openingBalance()));
                ledgerOpeningSideCombo.setSelectedItem(l.openingSide() != null ? l.openingSide() : "DR");
                if (l.currencyCode() != null) {
                    ensureComboItem(ledgerCurrencyCombo, l.currencyCode());
                    ledgerCurrencyCombo.setSelectedItem(l.currencyCode());
                }
                ledgerBillWiseBox.setSelected(l.maintainBalancesBillByBill());
                ledgerCreditDaysField.setText(l.defaultCreditPeriodDays() != null ? l.defaultCreditPeriodDays().toString() : "");
                ledgerCheckCreditDaysBox.setSelected(l.checkCreditDaysDuringVoucher());
                ledgerCreditLimitField.setText(MasterFormHelpers.optionalDecimalText(l.creditLimit()));
                ledgerCostCentresBox.setSelected(l.costCentresApplicable());
                ledgerInventoryAffectedBox.setSelected(l.inventoryValuesAffected());
                if (l.taxType() != null) {
                    ledgerTaxTypeCombo.setSelectedItem(l.taxType());
                }
                ledgerDutyHeadCombo.setSelectedItem(MasterFormHelpers.nonNull(l.dutyHead()));
                if (l.gstApplicability() != null) {
                    ledgerGstAppCombo.setSelectedItem(l.gstApplicability());
                }
                if (l.gstSupplyType() != null) {
                    ledgerGstSupplyCombo.setSelectedItem(l.gstSupplyType());
                }
                ledgerHsnField.setText(MasterFormHelpers.nonNull(l.hsnSacCode()));
                ledgerGstRateField.setText(MasterFormHelpers.optionalDecimalText(l.gstRatePct()));
                ledgerCessRateField.setText(MasterFormHelpers.optionalDecimalText(l.cessRatePct()));
                String approp = MasterFormHelpers.nonNull(l.appropriationBasis());
                ledgerAppropriationBasisCombo.setSelectedItem(
                    ("BY_VALUE".equals(approp) || "BY_QTY".equals(approp)) ? approp : ""
                );
                String rm = MasterFormHelpers.nonNull(l.roundingMethod());
                if ("NORMAL".equalsIgnoreCase(rm)) {
                    rm = "NORMAL_HALF_UP";
                }
                ledgerRoundingMethodCombo.setSelectedItem(rm.isBlank() ? "NONE" : rm);
                ledgerRoundingLimitField.setText(MasterFormHelpers.optionalDecimalText(l.roundingLimit()));
                ledgerPartyRegTypeCombo.setSelectedItem(MasterFormHelpers.nonNull(l.partyRegistrationType()));
                if (l.stateCode() != null && !l.stateCode().isBlank()) {
                    ledgerStateCombo.setSelectedItem(IndianGstStates.displayOptionForCode(l.stateCode()));
                }
                ledgerPincodeField.setText(MasterFormHelpers.nonNull(l.pincode()));
                ledgerMailingNameField.setText(MasterFormHelpers.nonNull(l.mailingName()));
                ledgerMailingAddressField.setText(MasterFormHelpers.nonNull(l.mailingAddress()));
                ledgerGstinField.setText(MasterFormHelpers.nonNull(l.gstin()));
                ledgerPanField.setText(MasterFormHelpers.nonNull(l.panMasked()));
                ledgerMsmeTypeCombo.setSelectedItem(MasterFormHelpers.nonNull(l.msmeRegistrationType()));
                ledgerMsmeUdyamField.setText(MasterFormHelpers.nonNull(l.msmeUdyamNo()));
                ledgerTdsApplicableBox.setSelected(l.tdsApplicable());
                if (l.tdsNatureCode() != null && !l.tdsNatureCode().isBlank()) {
                    ledgerTdsNatureCombo.setSelectedByName(l.tdsNatureCode());
                } else {
                    ledgerTdsNatureCombo.clearSelectionSilently();
                }
                ledgerTdsDeducteeCombo.setSelectedItem(MasterFormHelpers.nonNull(l.tdsDeducteeType()));
                ledgerLowerTdsBox.setSelected(l.lowerTdsApplicable());
                ledgerLowerTdsCertField.setText(MasterFormHelpers.nonNull(l.lowerTdsCertificateNo()));
                ledgerLowerTdsRateField.setText(MasterFormHelpers.optionalDecimalText(l.lowerTdsRatePct()));
                ledgerLowerTdsFromField.setText(l.lowerTdsValidFrom() != null ? l.lowerTdsValidFrom().toString() : "");
                ledgerLowerTdsToField.setText(l.lowerTdsValidTo() != null ? l.lowerTdsValidTo().toString() : "");
                if (l.bankDetails() != null) {
                    ledgerBankHolderField.setText(MasterFormHelpers.nonNull(l.bankDetails().accountHolder()));
                    ledgerBankAccountField.setText(MasterFormHelpers.nonNull(l.bankDetails().accountNumber()));
                    ledgerBankIfscField.setText(MasterFormHelpers.nonNull(l.bankDetails().ifscCode()));
                    ledgerBankNameField.setText(MasterFormHelpers.nonNull(l.bankDetails().bankName()));
                    ledgerBankBranchField.setText(MasterFormHelpers.nonNull(l.bankDetails().branch()));
                    ledgerBankUpiField.setText(MasterFormHelpers.nonNull(l.bankDetails().upiId()));
                } else {
                    ledgerBankHolderField.setText("");
                    ledgerBankAccountField.setText("");
                    ledgerBankIfscField.setText("");
                    ledgerBankNameField.setText("");
                    ledgerBankBranchField.setText("");
                    ledgerBankUpiField.setText("");
                }
                ledgerClearBankBox.setSelected(false);
                ledgerActiveBox.setSelected(l.active());
            } else if (dto instanceof MasterDtos.CurrencyDto c) {
                currencyIsoField.setText(MasterFormHelpers.nonNull(c.isoCode()));
                currencyIsoField.setEditable(!c.isBaseCurrency());
                currencySymbolField.setText(MasterFormHelpers.nonNull(c.symbol()));
                currencyFormalNameField.setText(MasterFormHelpers.nonNull(c.formalName()));
                currencyDecimalsField.setText(String.valueOf(c.decimalPlaces()));
                currencyDecimalSymbolField.setText(MasterFormHelpers.nonNull(c.decimalSymbol()));
                currencyMillionsBox.setSelected(c.showAmountInMillions());
                currencySuffixBox.setSelected(c.suffixSymbolToAmount());
                currencySpaceBox.setSelected(c.addSpaceBetweenAmountAndSymbol());
            } else if (dto instanceof MasterDtos.ForexRateDto fx) {
                if (fx.currencyId() != null) {
                    forexCurrencyCombo.setSelectedById(fx.currencyId());
                }
                forexDateField.setText(fx.effectiveDate() != null ? fx.effectiveDate().toString() : "");
                forexStdRateField.setText(MasterFormHelpers.optionalDecimalText(fx.standardRate()));
                forexSellingRateField.setText(MasterFormHelpers.optionalDecimalText(fx.sellingRate()));
                forexBuyingRateField.setText(MasterFormHelpers.optionalDecimalText(fx.buyingRate()));
            } else if (dto instanceof MasterDtos.CostCategoryDto cc) {
                costCategoryNameField.setText(MasterFormHelpers.nonNull(cc.name()));
                costCategoryNameField.setEditable(!cc.isPrimaryCategory());
                costCatRevBox.setSelected(cc.allocateRevenueItems());
                costCatNonRevBox.setSelected(cc.allocateNonRevenueItems());
            } else if (dto instanceof MasterDtos.CostCentreDto cc) {
                if (cc.categoryId() != null) {
                    costCentreCategoryCombo.addOrUpdateAndSelect(new StrictMasterComboBox.MasterOption(
                        cc.categoryId(), MasterFormHelpers.nonNull(cc.categoryName()), null, null
                    ));
                    refreshCostCentreParentOptionsForCategory(cc.categoryId(), cc.id());
                }
                if (cc.parentCostCentreId() != null) {
                    costCentreParentCombo.setSelectedById(cc.parentCostCentreId());
                } else {
                    costCentreParentCombo.clearSelectionSilently();
                }
                costCentreNameField.setText(MasterFormHelpers.nonNull(cc.name()));
                costCentreAliasField.setText(MasterFormHelpers.nonNull(cc.aliasCode()));
            } else if (dto instanceof MasterDtos.VoucherTypeDto vt) {
                this.hydratedVoucherType = vt;
                voucherTypeNameField.setText(MasterFormHelpers.nonNull(vt.name()));
                voucherTypeNameField.setEditable(!vt.isSystemType());
                voucherTypeAbbrField.setText(MasterFormHelpers.nonNull(vt.abbreviation()));
                if (vt.category() != null) {
                    ensureComboItem(voucherTypeCategoryCombo, vt.category());
                    voucherTypeCategoryCombo.setSelectedItem(vt.category());
                }
                voucherTypeCategoryCombo.setEnabled(!vt.isSystemType());
                if (vt.numberingMethod() != null) {
                    String numMethod = "AUTOMATIC".equalsIgnoreCase(vt.numberingMethod())
                        ? "AUTOMATIC_RETAIN_NUMBERS"
                        : vt.numberingMethod();
                    ensureComboItem(voucherTypeNumberingCombo, numMethod);
                    voucherTypeNumberingCombo.setSelectedItem(numMethod);
                }
                if (vt.defaultEntryMode() != null) {
                    ensureComboItem(voucherTypeEntryModeCombo, vt.defaultEntryMode());
                    voucherTypeEntryModeCombo.setSelectedItem(vt.defaultEntryMode());
                }
                if (vt.approvalPolicy() != null) {
                    String policy = ("SINGLE_STEP".equals(vt.approvalPolicy()) || "FOUR_EYES".equals(vt.approvalPolicy()))
                        ? vt.approvalPolicy()
                        : "SINGLE_STEP";
                    voucherTypeApprovalCombo.setSelectedItem(policy);
                }
                vtPostsAccountingBox.setSelected(vt.postsAccountingEntries());
                vtMovesInventoryBox.setSelected(vt.movesInventory());
                vtPreventDupBox.setSelected(vt.preventDuplicates());
                vtUseEffectiveDatesBox.setSelected(vt.useEffectiveDates());
                vtAllowZeroBox.setSelected(vt.allowZeroValued());
                vtOptionalDefaultBox.setSelected(vt.isOptionalByDefault());
                vtNarrationPerLedgerBox.setSelected(vt.allowNarrationPerLedger());
                vtPrintAfterSaveBox.setSelected(vt.printAfterSave());
                vtMfgJournalBox.setSelected(vt.isManufacturingJournal());
                if (vt.id() != null) {
                    loadNumberSeriesForVoucherType(vt.id());
                }
            } else if (dto instanceof MasterDtos.UomDto u) {
                String type = u.uomType() != null ? u.uomType() : "SIMPLE";
                uomTypeCombo.setSelectedItem(type);
                uomSymbolField.setText(MasterFormHelpers.nonNull(u.symbol()));
                uomFormalNameField.setText(MasterFormHelpers.nonNull(u.formalName()));
                uomUqcField.setText(MasterFormHelpers.nonNull(u.gstUqcCode()));
                uomDecimalsField.setText(String.valueOf(u.decimalPlaces()));
                boolean compound = "COMPOUND".equalsIgnoreCase(type);
                uomFirstCombo.setEnabled(compound);
                uomConversionField.setEnabled(compound);
                uomSecondCombo.setEnabled(compound);
                if (u.firstUomId() != null) {
                    uomFirstCombo.addOrUpdateAndSelect(new StrictMasterComboBox.MasterOption(
                        u.firstUomId(), MasterFormHelpers.nonNull(u.firstUomSymbol()), null, "SIMPLE"
                    ));
                }
                uomConversionField.setText(MasterFormHelpers.optionalDecimalText(u.conversionFactor()));
                if (u.secondUomId() != null) {
                    uomSecondCombo.addOrUpdateAndSelect(new StrictMasterComboBox.MasterOption(
                        u.secondUomId(), MasterFormHelpers.nonNull(u.secondUomSymbol()), null, "SIMPLE"
                    ));
                }
            } else if (dto instanceof MasterDtos.GodownDto g) {
                godownNameField.setText(MasterFormHelpers.nonNull(g.name()));
                godownNameField.setEditable(!g.isSystemGodown());
                godownAliasField.setText(MasterFormHelpers.nonNull(g.aliasCode()));
                if (g.parentGodownId() != null) {
                    godownParentCombo.addOrUpdateAndSelect(new StrictMasterComboBox.MasterOption(
                        g.parentGodownId(), MasterFormHelpers.nonNull(g.parentGodownName()), null, null
                    ));
                } else {
                    godownParentCombo.clearSelectionSilently();
                }
                godownAddressField.setText(MasterFormHelpers.nonNull(g.address()));
                godownAllowStorageBox.setSelected(g.allowStorageOfMaterials());
                godownOurWithThirdPartyBox.setSelected(g.ourStockWithThirdParty());
                godownThirdPartyWithUsBox.setSelected(g.thirdPartyStockWithUs());
            } else if (dto instanceof MasterDtos.StockGroupDto sg) {
                stockGroupNameField.setText(MasterFormHelpers.nonNull(sg.name()));
                stockGroupAliasField.setText(MasterFormHelpers.nonNull(sg.aliasCode()));
                if (sg.parentStockGroupId() != null) {
                    stockGroupParentCombo.addOrUpdateAndSelect(new StrictMasterComboBox.MasterOption(
                        sg.parentStockGroupId(), MasterFormHelpers.nonNull(sg.parentStockGroupName()), null, null
                    ));
                } else {
                    stockGroupParentCombo.clearSelectionSilently();
                }
                stockGroupAddQtyBox.setSelected(sg.shouldQuantitiesOfItemsBeAdded());
                stockGroupHsnField.setText(MasterFormHelpers.nonNull(sg.hsnSacCode()));
                stockGroupGstRateField.setText(MasterFormHelpers.optionalDecimalText(sg.gstRatePct()));
                stockGroupCessRateField.setText(MasterFormHelpers.optionalDecimalText(sg.cessRatePct()));
            } else if (dto instanceof MasterDtos.StockCategoryDto sc) {
                stockCatNameField.setText(MasterFormHelpers.nonNull(sc.name()));
                stockCatAliasField.setText(MasterFormHelpers.nonNull(sc.aliasCode()));
                if (sc.parentStockCategoryId() != null) {
                    stockCatParentCombo.addOrUpdateAndSelect(new StrictMasterComboBox.MasterOption(
                        sc.parentStockCategoryId(), MasterFormHelpers.nonNull(sc.parentStockCategoryName()), null, null
                    ));
                } else {
                    stockCatParentCombo.clearSelectionSilently();
                }
            } else if (dto instanceof MasterDtos.StockItemDto si) {
                stockItemNameField.setText(MasterFormHelpers.nonNull(si.name()));
                stockItemAliasField.setText(MasterFormHelpers.nonNull(si.aliasCode()));
                stockItemPartNoField.setText(MasterFormHelpers.nonNull(si.partNo()));
                stockItemDescField.setText(MasterFormHelpers.nonNull(si.description()));
                if (si.stockGroupId() != null) {
                    stockItemGroupCombo.addOrUpdateAndSelect(new StrictMasterComboBox.MasterOption(
                        si.stockGroupId(), MasterFormHelpers.nonNull(si.stockGroupName()), null, null
                    ));
                } else {
                    stockItemGroupCombo.clearSelectionSilently();
                }
                if (si.stockCategoryId() != null) {
                    stockItemCategoryCombo.addOrUpdateAndSelect(new StrictMasterComboBox.MasterOption(
                        si.stockCategoryId(), MasterFormHelpers.nonNull(si.stockCategoryName()), null, null
                    ));
                } else {
                    stockItemCategoryCombo.clearSelectionSilently();
                }
                if (si.baseUomId() != null) {
                    stockItemBaseUomCombo.addOrUpdateAndSelect(new StrictMasterComboBox.MasterOption(
                        si.baseUomId(), MasterFormHelpers.nonNull(si.baseUomSymbol()), null, null
                    ));
                }
                if (si.alternateUomId() != null) {
                    stockItemAltUomCombo.addOrUpdateAndSelect(new StrictMasterComboBox.MasterOption(
                        si.alternateUomId(), MasterFormHelpers.nonNull(si.alternateUomSymbol()), null, null
                    ));
                } else {
                    stockItemAltUomCombo.clearSelectionSilently();
                }
                stockItemConvNumField.setText(MasterFormHelpers.optionalDecimalText(si.conversionNumerator()));
                stockItemConvDenField.setText(MasterFormHelpers.optionalDecimalText(si.conversionDenominator()));
                if (si.costingMethod() != null && !si.costingMethod().isBlank()) {
                    ensureComboItem(stockItemCostingCombo, si.costingMethod());
                    stockItemCostingCombo.setSelectedItem(si.costingMethod());
                }
                if (si.marketValuationMethod() != null && !si.marketValuationMethod().isBlank()) {
                    ensureComboItem(stockItemMarketValCombo, si.marketValuationMethod());
                    stockItemMarketValCombo.setSelectedItem(si.marketValuationMethod());
                }
                stockItemStdCostField.setText(MasterFormHelpers.optionalDecimalText(si.standardCost()));
                stockItemStdPriceField.setText(MasterFormHelpers.optionalDecimalText(si.standardSellingPrice()));
                stockItemNrvUnitPriceField.setText(MasterFormHelpers.optionalDecimalText(si.nrvUnitPrice()));
                stockItemBatchesBox.setSelected(si.maintainInBatches());
                stockItemMfgDateBox.setSelected(si.trackDateOfMfg());
                stockItemExpiryBox.setSelected(si.useExpiryDates());
                if (si.gstApplicability() != null) {
                    String gstApp = "UNDEFINED".equalsIgnoreCase(si.gstApplicability())
                        ? "APPLICABLE"
                        : si.gstApplicability();
                    stockItemGstAppCombo.setSelectedItem(gstApp);
                }
                if (si.gstSupplyType() != null) {
                    stockItemSupplyTypeCombo.setSelectedItem(si.gstSupplyType());
                }
                stockItemHsnField.setText(MasterFormHelpers.nonNull(si.hsnSacCode()));
                stockItemGstRateField.setText(MasterFormHelpers.optionalDecimalText(si.gstRatePct()));
                stockItemCessRateField.setText(MasterFormHelpers.optionalDecimalText(si.cessRatePct()));
                stockItemTobaccoMrpBox.setSelected(si.isTobaccoMrpItem());
                stockItemMrpField.setText(MasterFormHelpers.optionalDecimalText(si.mrpPerUnit()));
                stockItemOpenQtyField.setText(MasterFormHelpers.decimalText(si.openingQty()));
                stockItemOpenRateField.setText(MasterFormHelpers.decimalText(si.openingRate()));
                stockItemOpenValueField.setText(MasterFormHelpers.decimalText(si.openingValue()));
                if (si.openingGodownId() != null) {
                    stockItemOpenGodownCombo.setSelectedById(si.openingGodownId());
                } else {
                    stockItemOpenGodownCombo.clearSelectionSilently();
                }
                stockItemOpenBatchField.setText(MasterFormHelpers.nonNull(si.openingBatchName()));
                stockItemOpenMfgField.setText(si.openingMfgDate() != null ? si.openingMfgDate().toString() : "");
                stockItemOpenExpiryField.setText(si.openingExpiryDate() != null ? si.openingExpiryDate().toString() : "");
            } else if (dto instanceof MasterDtos.PriceListDto pl) {
                priceListLevelField.setText(MasterFormHelpers.nonNull(pl.priceLevelName()));
                priceListEffFromField.setText(pl.effectiveFrom() != null ? pl.effectiveFrom().toString() : "");
                priceListCurrencyField.setText(pl.currencyCode() != null ? pl.currencyCode() : "INR");
                priceListSlabsModel.setRowCount(0);
                for (MasterDtos.PriceTierDto t : pl.tiers()) {
                    priceListSlabsModel.addRow(new Object[]{
                        MasterFormHelpers.nonNull(t.stockItemName()),
                        t.stockItemId() != null ? t.stockItemId().toString() : "",
                        MasterFormHelpers.decimalText(t.fromQty()),
                        MasterFormHelpers.optionalDecimalText(t.lessThanQty()),
                        MasterFormHelpers.decimalText(t.rate()),
                        MasterFormHelpers.decimalText(t.discountPct())
                    });
                }
            } else if (dto instanceof MasterDtos.BomDto b) {
                if (b.stockItemId() != null) {
                    bomFinishedItemCombo.addOrUpdateAndSelect(new StrictMasterComboBox.MasterOption(
                        b.stockItemId(), MasterFormHelpers.nonNull(b.stockItemName()), null, null
                    ));
                }
                bomNameField.setText(MasterFormHelpers.nonNull(b.bomName()));
                bomOutputQtyField.setText(MasterFormHelpers.decimalText(b.unitOfManufacture()));
                bomComponentsModel.setRowCount(0);
                for (MasterDtos.BomComponentDto c : b.components()) {
                    UUID compId = c.componentItemId() != null ? c.componentItemId() : c.stockItemId();
                    String compName = c.componentItemName() != null ? c.componentItemName() : MasterFormHelpers.nonNull(c.stockItemName());
                    bomComponentsModel.addRow(new Object[]{
                        compName,
                        compId != null ? compId.toString() : "",
                        normalizeBomRole(c.componentType()),
                        MasterFormHelpers.decimalText(c.quantity()),
                        "",
                        c.godownId() != null ? c.godownId().toString() : "",
                        MasterFormHelpers.decimalText(c.costAllocationPct())
                    });
                }
            } else if (dto instanceof MasterDtos.GstRegistrationDto gr) {
                gstRegNameField.setText(MasterFormHelpers.nonNull(gr.registrationName()));
                syncingGstinState = true;
                try {
                    gstRegGstinField.setText(MasterFormHelpers.nonNull(gr.gstin()));
                    if (gr.stateCode() != null && !gr.stateCode().isBlank()) {
                        gstRegStateCombo.setSelectedItem(IndianGstStates.displayOptionForCode(gr.stateCode()));
                    }
                } finally {
                    syncingGstinState = false;
                }
                if (gr.registrationType() != null) {
                    gstRegTypeCombo.setSelectedItem(gr.registrationType());
                }
                if (gr.periodicity() != null) {
                    gstRegPeriodicityCombo.setSelectedItem(gr.periodicity());
                }
                gstRegEffFromField.setText(gr.effectiveFrom() != null ? gr.effectiveFrom().toString() : "");
                gstRegEffToField.setText(gr.effectiveTo() != null ? gr.effectiveTo().toString() : "");
                gstRegEinvBox.setSelected(gr.einvoiceApplicable());
                gstRegEinvFromField.setText(gr.einvoiceApplicableFrom() != null ? gr.einvoiceApplicableFrom().toString() : "");
                gstRegEwbBox.setSelected(gr.ewayBillApplicable());
                gstRegEwbThreshField.setText(MasterFormHelpers.optionalDecimalText(gr.ewayBillThresholdOverride()));
                gstRegLutField.setText(MasterFormHelpers.nonNull(gr.lutBondNo()));
                gstRegDefaultHsnField.setText(MasterFormHelpers.nonNull(gr.defaultHsnSacCode()));
                gstRegDefaultRateField.setText(MasterFormHelpers.optionalDecimalText(gr.defaultGstRatePct()));
                gstRegDefaultBox.setSelected(gr.isDefault());
                gstRegActiveBox.setSelected(gr.active());
            } else if (dto instanceof MasterDtos.TdsNatureDto tn) {
                tdsSectionField.setText(MasterFormHelpers.nonNull(tn.sectionCode()));
                tdsPaymentCodeField.setText(MasterFormHelpers.nonNull(tn.paymentCode()));
                tdsNameField.setText(MasterFormHelpers.nonNull(tn.name()));
                tdsDescField.setText(MasterFormHelpers.nonNull(tn.description()));
                tdsRateIndField.setText(MasterFormHelpers.decimalText(tn.rateIndividualHufPct()));
                tdsRateOtherField.setText(MasterFormHelpers.decimalText(tn.rateOtherDeducteePct()));
                tdsRateNoPanField.setText(MasterFormHelpers.decimalText(tn.noPanHigherRatePct()));
                tdsSingleThreshField.setText(MasterFormHelpers.decimalText(tn.singleBillThreshold()));
                tdsAnnualThreshField.setText(MasterFormHelpers.decimalText(tn.annualAggregateThreshold()));
                tdsIsTcsBox.setSelected(tn.isTcs());
                tdsEffFromField.setText(tn.effectiveFrom() != null ? tn.effectiveFrom().toString() : "");
                tdsActiveBox.setSelected(tn.active());
            }
            this.formDirty = false;
        } finally {
            hydratingForm = false;
        }
    }

    public void addPriceListSlabFromInputs() {
        errorBannerLabel.setText(" ");
        if (!priceListSlabItemCombo.options().isEmpty() && !priceListSlabItemCombo.validateStrictBeforeSubmit()) {
            errorBannerLabel.setText(priceListSlabItemCombo.lastSpellingErrorMessage());
            return;
        }
        UUID itemId = priceListSlabItemCombo.selectedId();
        String itemName = priceListSlabItemCombo.selectedName();
        if (itemId == null) {
            errorBannerLabel.setText("Select a valid Stock Item for the Price List slab.");
            return;
        }
        try {
            BigDecimal fromQty = MasterFormHelpers.parseDecimalStrict(priceListSlabFromQtyField.getText(), BigDecimal.ZERO, "From Qty");
            BigDecimal toQty = MasterFormHelpers.parseDecimalStrict(priceListSlabToQtyField.getText(), null, "Less Than Qty");
            BigDecimal rate = MasterFormHelpers.parseDecimalStrict(priceListSlabRateField.getText(), BigDecimal.ZERO, "Rate");
            BigDecimal disc = MasterFormHelpers.parseDecimalStrict(priceListSlabDiscField.getText(), BigDecimal.ZERO, "Discount %");
            if (toQty != null && toQty.compareTo(fromQty) <= 0) {
                errorBannerLabel.setText("Less Than Qty must be greater than From Qty.");
                return;
            }
            priceListSlabsModel.addRow(new Object[]{
                itemName,
                itemId.toString(),
                fromQty.toPlainString(),
                toQty != null ? toQty.toPlainString() : "",
                rate.toPlainString(),
                disc.toPlainString()
            });
            markDirty();
        } catch (IllegalArgumentException ex) {
            errorBannerLabel.setText(ex.getMessage());
        }
    }

    public void addBomComponentFromInputs() {
        errorBannerLabel.setText(" ");
        if (!bomCompItemCombo.options().isEmpty() && !bomCompItemCombo.validateStrictBeforeSubmit()) {
            errorBannerLabel.setText(bomCompItemCombo.lastSpellingErrorMessage());
            return;
        }
        UUID compId = bomCompItemCombo.selectedId();
        if (compId == null) {
            errorBannerLabel.setText("Select a valid Component Stock Item.");
            return;
        }
        if (compId.equals(bomFinishedItemCombo.selectedId())) {
            errorBannerLabel.setText("BOM finished item cannot reference itself as a component.");
            return;
        }
        try {
            BigDecimal qty = MasterFormHelpers.parseDecimalStrict(bomCompQtyField.getText(), BigDecimal.ONE, "Component Qty");
            if (qty.signum() <= 0) {
                errorBannerLabel.setText("Component quantity must be > 0.");
                return;
            }
            BigDecimal allocPct = MasterFormHelpers.parseDecimalStrict(bomCompCostAllocField.getText(), BigDecimal.ZERO, "Cost Allocation %");
            bomComponentsModel.addRow(new Object[]{
                bomCompItemCombo.selectedName(),
                compId.toString(),
                String.valueOf(bomCompRoleCombo.getSelectedItem()),
                qty.toPlainString(),
                bomCompGodownCombo.selectedName(),
                bomCompGodownCombo.selectedId() != null ? bomCompGodownCombo.selectedId().toString() : "",
                allocPct.toPlainString()
            });
            markDirty();
        } catch (IllegalArgumentException ex) {
            errorBannerLabel.setText(ex.getMessage());
        }
    }

    public void submitActiveMasterCreateOrAlter() {
        submitActiveMasterCreateOrAlter(null);
    }

    /**
     * Validates inputs, sends canonical server {@code POST} (Create) or {@code PUT} + {@code If-Match}
     * (Alter) via {@link DesktopApiClient}, and ONLY updates the table / clears dirty state AFTER
     * HTTP 2xx confirmation (GAP-W2-SWG-001, GAP-W2-SWG-002).
     */
    public void submitActiveMasterCreateOrAlter(Runnable onServerConfirmedSuccess) {
        errorBannerLabel.setText(" ");
        if ("MASTER:COA_TREE".equals(currentRoute)) {
            statusBannerLabel.setText("Chart of Accounts Explorer: press Ctrl+Enter to alter or Alt+D to delete selected master");
            return;
        }

        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            errorBannerLabel.setText("Connect to the MoneyCraft server and select a company before saving masters.");
            statusBannerLabel.setText("No active server session for master save");
            return;
        }

        boolean isAlter = activeMode == WorkbenchMode.ALTER && selectedRecord != null && selectedRecord.id() != null;
        UUID targetId = isAlter ? selectedRecord.id() : null;
        String ifMatch = isAlter ? selectedRecord.effectiveIfMatch() : null;
        Long versionNo = isAlter ? selectedRecord.versionNo() : null;

        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        UUID intentionId = UUID.randomUUID();

        CompletableFuture<?> mutationFuture;
        try {
            mutationFuture = buildAndDispatchCanonicalMutation(
                api, companyId, isAlter, targetId, ifMatch, versionNo, intentionId
            );
        } catch (IllegalArgumentException ex) {
            errorBannerLabel.setText(ex.getMessage());
            statusBannerLabel.setText("Validation failed: " + ex.getMessage());
            return;
        }

        if (mutationFuture == null) {
            return;
        }

        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            mutationFuture,
            result -> {
                this.formDirty = false;
                this.errorBannerLabel.setText(" ");
                String verb = isAlter ? "Altered" : "Created";
                statusBannerLabel.setText(verb + " " + currentRoute + " on server");
                if ("MASTER:FOREX_RATES".equals(currentRoute) && forexCurrencyCombo.selectedId() != null) {
                    loadForexRatesForCurrency(forexCurrencyCombo.selectedId());
                } else {
                    loadRouteFromServerOrSeed(currentRoute);
                }
                if (!isAlter) {
                    resetFormFieldsForRoute(currentRoute);
                }
                if (onMasterMutatedCallback != null) {
                    onMasterMutatedCallback.run();
                }
                if (onServerConfirmedSuccess != null) {
                    onServerConfirmedSuccess.run();
                }
            },
            err -> {
                String msg = MasterFormHelpers.extractErrorMessage(err);
                errorBannerLabel.setText("Save failed: " + msg);
                statusBannerLabel.setText(currentRoute + " save error: " + msg);
            },
            null
        );
    }

    private CompletableFuture<?> buildAndDispatchCanonicalMutation(
        DesktopApiClient api,
        UUID companyId,
        boolean isAlter,
        UUID targetId,
        String ifMatch,
        Long versionNo,
        UUID intentionId
    ) {
        return switch (currentRoute) {
            case "MASTER:GROUP" -> {
                String name = requireNonBlank(groupNameField.getText(), "Group Name");
                if (!groupParentCombo.options().isEmpty() && !groupParentCombo.validateStrictBeforeSubmit()) {
                    throw new IllegalArgumentException(groupParentCombo.lastSpellingErrorMessage());
                }
                BigDecimal gstRate = MasterFormHelpers.parseDecimalStrict(groupDefaultGstRateField.getText(), null, "Default GST Rate %");
                MasterDtos.UpsertAccountGroupCommand cmd = new MasterDtos.UpsertAccountGroupCommand(
                    name,
                    MasterFormHelpers.blankToNull(groupAliasField.getText()),
                    groupParentCombo.selectedId(),
                    String.valueOf(groupNatureCombo.getSelectedItem()),
                    groupAffectsGrossProfitBox.isSelected(),
                    groupSubledgerBox.isSelected(),
                    groupNetDrCrBox.isSelected(),
                    groupUsedForCalcBox.isSelected(),
                    String.valueOf(groupAllocatePurchaseCombo.getSelectedItem()),
                    MasterFormHelpers.blankToNull(groupScheduleIiiField.getText()),
                    gstRate,
                    MasterFormHelpers.blankToNull(groupDefaultHsnField.getText()),
                    null,
                    versionNo
                );
                yield isAlter
                    ? api.updateAccountGroup(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createAccountGroup(companyId, cmd, intentionId);
            }
            case "MASTER:LEDGER" -> {
                String name = requireNonBlank(ledgerNameField.getText(), "Ledger Name");
                if (!ledgerGroupCombo.options().isEmpty() && !ledgerGroupCombo.validateStrictBeforeSubmit()) {
                    throw new IllegalArgumentException(ledgerGroupCombo.lastSpellingErrorMessage());
                }
                if (ledgerGroupCombo.selectedId() == null) {
                    throw new IllegalArgumentException("Select a valid Under Account Group for the ledger.");
                }
                BigDecimal openBal = MasterFormHelpers.parseDecimalStrict(ledgerOpeningBalField.getText(), BigDecimal.ZERO, "Opening Balance");
                Integer creditDays = ledgerCreditDaysField.getText().isBlank()
                    ? null
                    : MasterFormHelpers.parseIntStrict(ledgerCreditDaysField.getText(), 0, 0, 3650, "Default Credit Days");
                BigDecimal creditLimit = MasterFormHelpers.parseDecimalStrict(ledgerCreditLimitField.getText(), null, "Credit Limit");
                BigDecimal gstRate = MasterFormHelpers.parseDecimalStrict(ledgerGstRateField.getText(), null, "GST Rate %");
                BigDecimal cessRate = MasterFormHelpers.parseDecimalStrict(ledgerCessRateField.getText(), null, "Cess Rate %");
                BigDecimal roundingLimit = MasterFormHelpers.parseDecimalStrict(ledgerRoundingLimitField.getText(), null, "Rounding Limit");
                BigDecimal lowerTdsRate = MasterFormHelpers.parseDecimalStrict(ledgerLowerTdsRateField.getText(), null, "Lower TDS Rate %");
                LocalDate lowerFrom = MasterFormHelpers.parseOptionalDate(ledgerLowerTdsFromField.getText(), null, "Lower TDS Valid From");
                LocalDate lowerTo = MasterFormHelpers.parseOptionalDate(ledgerLowerTdsToField.getText(), null, "Lower TDS Valid To");

                String stateOpt = ledgerStateCombo.getSelectedItem() != null ? ledgerStateCombo.getSelectedItem().toString() : null;
                String stateCode = stateOpt != null ? IndianGstStates.extractCode(stateOpt) : null;
                String stateName = stateCode != null ? IndianGstStates.nameForCode(stateCode) : null;
                String pan = MasterFormHelpers.blankToNull(ledgerPanField.getText());
                if (pan != null && pan.contains("*")) {
                    pan = null;
                }

                // Preserve existing encrypted bank_account_siv when account number is masked ('*' / 'XXXX')
                // while still transmitting edited accountHolder / ifscCode / bankName / branch / upiId
                MasterDtos.BankDetailsDto bankDto = null;
                boolean clearBank = ledgerClearBankBox.isSelected();
                if (!clearBank) {
                    String holder = MasterFormHelpers.blankToNull(ledgerBankHolderField.getText());
                    String acct = MasterFormHelpers.blankToNull(ledgerBankAccountField.getText());
                    String ifsc = MasterFormHelpers.blankToNull(ledgerBankIfscField.getText());
                    String bankName = MasterFormHelpers.blankToNull(ledgerBankNameField.getText());
                    String branch = MasterFormHelpers.blankToNull(ledgerBankBranchField.getText());
                    String upi = MasterFormHelpers.blankToNull(ledgerBankUpiField.getText());
                    boolean maskedAccount = acct != null
                        && (acct.contains("*") || acct.toUpperCase(Locale.ROOT).startsWith("XXXX"));
                    String acctToSend = maskedAccount ? null : acct;
                    if (holder != null || acctToSend != null || ifsc != null
                        || bankName != null || branch != null || upi != null) {
                        bankDto = new MasterDtos.BankDetailsDto(holder, acctToSend, ifsc, bankName, branch, upi);
                    }
                }

                String tdsNatureCode = ledgerTdsNatureCombo.selectedOption() != null
                    ? (ledgerTdsNatureCombo.selectedOption().aliasOrCode() != null
                        ? ledgerTdsNatureCombo.selectedOption().aliasOrCode()
                        : ledgerTdsNatureCombo.selectedOption().name())
                    : MasterFormHelpers.blankToNull(ledgerTdsNatureCombo.text());

                CreateLedgerCommand cmd = new CreateLedgerCommand(
                    name,
                    MasterFormHelpers.blankToNull(ledgerAliasField.getText()),
                    ledgerGroupCombo.selectedId(),
                    openBal,
                    String.valueOf(ledgerOpeningSideCombo.getSelectedItem()),
                    String.valueOf(ledgerCurrencyCombo.getSelectedItem()),
                    ledgerBillWiseBox.isSelected(),
                    creditDays,
                    ledgerCheckCreditDaysBox.isSelected(),
                    creditLimit,
                    ledgerInventoryAffectedBox.isSelected(),
                    ledgerCostCentresBox.isSelected(),
                    String.valueOf(ledgerTaxTypeCombo.getSelectedItem()),
                    MasterFormHelpers.blankToNull(String.valueOf(ledgerDutyHeadCombo.getSelectedItem())),
                    String.valueOf(ledgerGstAppCombo.getSelectedItem()),
                    String.valueOf(ledgerGstSupplyCombo.getSelectedItem()),
                    gstRate,
                    cessRate,
                    MasterFormHelpers.blankToNull(ledgerHsnField.getText()),
                    null,
                    MasterFormHelpers.blankToNull(String.valueOf(ledgerAppropriationBasisCombo.getSelectedItem())),
                    MasterFormHelpers.blankToNull(String.valueOf(ledgerRoundingMethodCombo.getSelectedItem())),
                    roundingLimit,
                    MasterFormHelpers.blankToNull(String.valueOf(ledgerPartyRegTypeCombo.getSelectedItem())),
                    "IN",
                    stateCode,
                    stateName,
                    MasterFormHelpers.blankToNull(ledgerPincodeField.getText()),
                    MasterFormHelpers.blankToNull(ledgerMailingNameField.getText()),
                    MasterFormHelpers.blankToNull(ledgerMailingAddressField.getText()),
                    MasterFormHelpers.blankToNull(ledgerGstinField.getText()),
                    pan,
                    ledgerTdsApplicableBox.isSelected(),
                    tdsNatureCode,
                    MasterFormHelpers.blankToNull(String.valueOf(ledgerTdsDeducteeCombo.getSelectedItem())),
                    ledgerLowerTdsBox.isSelected(),
                    MasterFormHelpers.blankToNull(ledgerLowerTdsCertField.getText()),
                    lowerTdsRate,
                    lowerFrom,
                    lowerTo,
                    MasterFormHelpers.blankToNull(String.valueOf(ledgerMsmeTypeCombo.getSelectedItem())),
                    MasterFormHelpers.blankToNull(ledgerMsmeUdyamField.getText()),
                    bankDto,
                    clearBank,
                    ledgerActiveBox.isSelected(),
                    versionNo
                );
                yield isAlter
                    ? api.updateLedger(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createLedger(companyId, cmd, intentionId);
            }
            case "MASTER:CURRENCY" -> {
                String iso = requireNonBlank(currencyIsoField.getText(), "ISO Code").toUpperCase(Locale.ROOT);
                String symbol = requireNonBlank(currencySymbolField.getText(), "Currency Symbol");
                String formal = requireNonBlank(currencyFormalNameField.getText(), "Formal Name");
                int decimals = MasterFormHelpers.parseIntStrict(currencyDecimalsField.getText(), 2, 0, 4, "Decimal Places");
                MasterDtos.UpsertCurrencyCommand cmd = new MasterDtos.UpsertCurrencyCommand(
                    iso,
                    symbol,
                    formal,
                    decimals,
                    MasterFormHelpers.blankToNull(currencyDecimalSymbolField.getText()),
                    currencyMillionsBox.isSelected(),
                    currencySuffixBox.isSelected(),
                    currencySpaceBox.isSelected(),
                    Boolean.TRUE,
                    versionNo
                );
                yield isAlter
                    ? api.updateCurrency(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createCurrency(companyId, cmd, intentionId);
            }
            case "MASTER:FOREX_RATES" -> {
                if (!forexCurrencyCombo.options().isEmpty() && !forexCurrencyCombo.validateStrictBeforeSubmit()) {
                    throw new IllegalArgumentException(forexCurrencyCombo.lastSpellingErrorMessage());
                }
                UUID currencyId = forexCurrencyCombo.selectedId();
                if (currencyId == null) {
                    throw new IllegalArgumentException("Select a foreign currency before saving a forex rate.");
                }
                LocalDate effDate = MasterFormHelpers.parseOptionalDate(forexDateField.getText(), LocalDate.now(), "Effective Date");
                BigDecimal stdRate = MasterFormHelpers.parseDecimalStrict(forexStdRateField.getText(), null, "Standard Rate");
                if (stdRate == null || stdRate.signum() <= 0) {
                    throw new IllegalArgumentException("Standard Forex Rate must be > 0.");
                }
                BigDecimal sellRate = MasterFormHelpers.parseDecimalStrict(forexSellingRateField.getText(), null, "Selling Rate");
                BigDecimal buyRate = MasterFormHelpers.parseDecimalStrict(forexBuyingRateField.getText(), null, "Buying Rate");
                MasterDtos.UpsertForexRateCommand cmd = new MasterDtos.UpsertForexRateCommand(
                    effDate, stdRate, sellRate, buyRate
                );
                yield api.upsertForexRate(companyId, currencyId, cmd, intentionId);
            }
            case "MASTER:COST_CATEGORY" -> {
                String name = requireNonBlank(costCategoryNameField.getText(), "Cost Category Name");
                MasterDtos.UpsertCostCategoryCommand cmd = new MasterDtos.UpsertCostCategoryCommand(
                    name,
                    costCatRevBox.isSelected(),
                    costCatNonRevBox.isSelected(),
                    Boolean.TRUE,
                    versionNo
                );
                yield isAlter
                    ? api.updateCostCategory(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createCostCategory(companyId, cmd, intentionId);
            }
            case "MASTER:COST_CENTRE" -> {
                String name = requireNonBlank(costCentreNameField.getText(), "Cost Centre Name");
                if (!costCentreCategoryCombo.options().isEmpty() && !costCentreCategoryCombo.validateStrictBeforeSubmit()) {
                    throw new IllegalArgumentException(costCentreCategoryCombo.lastSpellingErrorMessage());
                }
                UUID catId = costCentreCategoryCombo.selectedId();
                if (catId == null) {
                    throw new IllegalArgumentException("Select a valid Cost Category.");
                }
                if (!costCentreParentCombo.options().isEmpty() && !costCentreParentCombo.validateStrictBeforeSubmit()) {
                    throw new IllegalArgumentException(costCentreParentCombo.lastSpellingErrorMessage());
                }
                MasterDtos.UpsertCostCentreCommand cmd = new MasterDtos.UpsertCostCentreCommand(
                    catId,
                    costCentreParentCombo.selectedId(),
                    name,
                    MasterFormHelpers.blankToNull(costCentreAliasField.getText()),
                    Boolean.TRUE,
                    versionNo
                );
                yield isAlter
                    ? api.updateCostCentre(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createCostCentre(companyId, cmd, intentionId);
            }
            case "MASTER:VOUCHER_TYPE" -> {
                String name = requireNonBlank(voucherTypeNameField.getText(), "Voucher Type Name");
                MasterDtos.VoucherTypeDto existingVt = isAlter ? hydratedVoucherType : null;
                MasterDtos.UpsertVoucherTypeCommand cmd = new MasterDtos.UpsertVoucherTypeCommand(
                    name,
                    MasterFormHelpers.blankToNull(voucherTypeAbbrField.getText()),
                    existingVt != null ? existingVt.parentVoucherTypeId() : null,
                    existingVt != null ? existingVt.parentVoucherType() : null,
                    String.valueOf(voucherTypeCategoryCombo.getSelectedItem()),
                    vtPostsAccountingBox.isSelected(),
                    vtMovesInventoryBox.isSelected(),
                    String.valueOf(voucherTypeEntryModeCombo.getSelectedItem()),
                    String.valueOf(voucherTypeNumberingCombo.getSelectedItem()),
                    String.valueOf(voucherTypeApprovalCombo.getSelectedItem()),
                    vtPreventDupBox.isSelected(),
                    vtUseEffectiveDatesBox.isSelected(),
                    vtAllowZeroBox.isSelected(),
                    vtOptionalDefaultBox.isSelected(),
                    vtNarrationPerLedgerBox.isSelected(),
                    vtPrintAfterSaveBox.isSelected(),
                    vtMfgJournalBox.isSelected(),
                    existingVt != null ? existingVt.shortcutKey() : null,
                    existingVt != null ? existingVt.active() : Boolean.TRUE,
                    versionNo
                );
                CompletableFuture<VersionedResponse<MasterDtos.VoucherTypeDto>> vtFuture = isAlter
                    ? api.updateVoucherType(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createVoucherType(companyId, cmd, intentionId);
                boolean hasNumberSeriesConfig = !nsPrefixField.getText().isBlank()
                    || !nsSuffixField.getText().isBlank()
                    || !"1".equals(nsStartNumberField.getText().trim());
                if (hasNumberSeriesConfig) {
                    MasterDtos.UpsertNumberSeriesCommand nsCmd = buildNumberSeriesCommand();
                    yield vtFuture.thenCompose(vtResp -> api.upsertVoucherTypeNumberSeries(
                        companyId,
                        vtResp.body().id(),
                        nsCmd,
                        "\"v" + activeNumberSeriesVersionNo + "\"",
                        UUID.randomUUID()
                    ).thenApply(nsResp -> {
                        if (nsResp != null && nsResp.body() != null) {
                            activeNumberSeriesVersionNo = nsResp.body().versionNo();
                            if (nsResp.body().previewExample() != null) {
                                javax.swing.SwingUtilities.invokeLater(() ->
                                    nsPreviewLabel.setText("Preview: " + nsResp.body().previewExample())
                                );
                            }
                        }
                        return vtResp;
                    }));
                }
                yield vtFuture;
            }
            case "MASTER:UOM" -> {
                String uomType = String.valueOf(uomTypeCombo.getSelectedItem());
                String symbol = requireNonBlank(uomSymbolField.getText(), "UOM Symbol");
                int decimals = MasterFormHelpers.parseIntStrict(uomDecimalsField.getText(), 0, 0, 6, "Decimal Places");
                UUID firstId = null;
                UUID secondId = null;
                BigDecimal conv = null;
                if ("COMPOUND".equalsIgnoreCase(uomType)) {
                    firstId = uomFirstCombo.selectedId();
                    secondId = uomSecondCombo.selectedId();
                    if (firstId == null || secondId == null) {
                        throw new IllegalArgumentException("Compound UOM requires both First Unit and Second Unit.");
                    }
                    if (firstId.equals(secondId)) {
                        throw new IllegalArgumentException("First Unit and Second Unit must be distinct.");
                    }
                    conv = MasterFormHelpers.parseDecimalStrict(uomConversionField.getText(), null, "Conversion Factor");
                    if (conv == null || conv.signum() <= 0) {
                        throw new IllegalArgumentException("Compound UOM conversion factor must be > 0.");
                    }
                }
                MasterDtos.UpsertUomCommand cmd = new MasterDtos.UpsertUomCommand(
                    uomType,
                    symbol,
                    MasterFormHelpers.blankToNull(uomFormalNameField.getText()),
                    MasterFormHelpers.blankToNull(uomUqcField.getText()),
                    decimals,
                    firstId,
                    conv,
                    secondId,
                    Boolean.TRUE,
                    versionNo
                );
                yield isAlter
                    ? api.updateUom(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createUom(companyId, cmd, intentionId);
            }
            case "MASTER:GODOWN" -> {
                String name = requireNonBlank(godownNameField.getText(), "Godown Name");
                if (!godownParentCombo.options().isEmpty() && !godownParentCombo.validateStrictBeforeSubmit()) {
                    throw new IllegalArgumentException(godownParentCombo.lastSpellingErrorMessage());
                }
                if (isAlter && targetId != null && targetId.equals(godownParentCombo.selectedId())) {
                    throw new IllegalArgumentException("Godown cannot be its own parent.");
                }
                MasterDtos.UpsertGodownCommand cmd = new MasterDtos.UpsertGodownCommand(
                    name,
                    MasterFormHelpers.blankToNull(godownAliasField.getText()),
                    godownParentCombo.selectedId(),
                    MasterFormHelpers.blankToNull(godownAddressField.getText()),
                    godownAllowStorageBox.isSelected(),
                    godownOurWithThirdPartyBox.isSelected(),
                    godownThirdPartyWithUsBox.isSelected(),
                    Boolean.TRUE,
                    versionNo
                );
                yield isAlter
                    ? api.updateGodown(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createGodown(companyId, cmd, intentionId);
            }
            case "MASTER:STOCK_GROUP" -> {
                String name = requireNonBlank(stockGroupNameField.getText(), "Stock Group Name");
                if (!stockGroupParentCombo.options().isEmpty() && !stockGroupParentCombo.validateStrictBeforeSubmit()) {
                    throw new IllegalArgumentException(stockGroupParentCombo.lastSpellingErrorMessage());
                }
                if (isAlter && targetId != null && targetId.equals(stockGroupParentCombo.selectedId())) {
                    throw new IllegalArgumentException("Stock Group cannot be its own parent.");
                }
                MasterDtos.UpsertStockGroupCommand cmd = new MasterDtos.UpsertStockGroupCommand(
                    name,
                    MasterFormHelpers.blankToNull(stockGroupAliasField.getText()),
                    stockGroupParentCombo.selectedId(),
                    stockGroupAddQtyBox.isSelected(),
                    MasterFormHelpers.blankToNull(stockGroupHsnField.getText()),
                    MasterFormHelpers.parseDecimalStrict(stockGroupGstRateField.getText(), null, "GST Rate %"),
                    MasterFormHelpers.parseDecimalStrict(stockGroupCessRateField.getText(), null, "Cess Rate %"),
                    Boolean.TRUE,
                    versionNo
                );
                yield isAlter
                    ? api.updateStockGroup(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createStockGroup(companyId, cmd, intentionId);
            }
            case "MASTER:STOCK_CATEGORY" -> {
                String name = requireNonBlank(stockCatNameField.getText(), "Stock Category Name");
                if (!stockCatParentCombo.options().isEmpty() && !stockCatParentCombo.validateStrictBeforeSubmit()) {
                    throw new IllegalArgumentException(stockCatParentCombo.lastSpellingErrorMessage());
                }
                if (isAlter && targetId != null && targetId.equals(stockCatParentCombo.selectedId())) {
                    throw new IllegalArgumentException("Stock Category cannot be its own parent.");
                }
                MasterDtos.UpsertStockCategoryCommand cmd = new MasterDtos.UpsertStockCategoryCommand(
                    name,
                    MasterFormHelpers.blankToNull(stockCatAliasField.getText()),
                    stockCatParentCombo.selectedId(),
                    Boolean.TRUE,
                    versionNo
                );
                yield isAlter
                    ? api.updateStockCategory(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createStockCategory(companyId, cmd, intentionId);
            }
            case "MASTER:STOCK_ITEM" -> {
                String name = requireNonBlank(stockItemNameField.getText(), "Stock Item Name");
                if (!stockItemBaseUomCombo.options().isEmpty() && !stockItemBaseUomCombo.validateStrictBeforeSubmit()) {
                    throw new IllegalArgumentException(stockItemBaseUomCombo.lastSpellingErrorMessage());
                }
                if (stockItemBaseUomCombo.selectedId() == null) {
                    throw new IllegalArgumentException("Select a valid Base UOM for the Stock Item.");
                }
                if (!stockItemGroupCombo.options().isEmpty() && !stockItemGroupCombo.validateStrictBeforeSubmit()) {
                    throw new IllegalArgumentException(stockItemGroupCombo.lastSpellingErrorMessage());
                }
                BigDecimal mrp = MasterFormHelpers.parseDecimalStrict(stockItemMrpField.getText(), null, "MRP / Unit");
                if (stockItemTobaccoMrpBox.isSelected() && (mrp == null || mrp.signum() <= 0)) {
                    throw new IllegalArgumentException("Tobacco Deemed MRP items require MRP / Unit > 0.");
                }
                BigDecimal nrvUnitPrice = MasterFormHelpers.parseDecimalStrict(
                    stockItemNrvUnitPriceField.getText(), null, "NRV Unit Price"
                );
                if (nrvUnitPrice != null && nrvUnitPrice.signum() < 0) {
                    throw new IllegalArgumentException("NRV Unit Price cannot be negative.");
                }
                MasterDtos.StockItemDto origItem = isAlter && selectedRecord != null
                    && selectedRecord.dto() instanceof MasterDtos.StockItemDto siDto
                    ? siDto
                    : null;
                MasterDtos.UpsertStockItemCommand cmd = new MasterDtos.UpsertStockItemCommand(
                    name,
                    MasterFormHelpers.blankToNull(stockItemAliasField.getText()),
                    MasterFormHelpers.blankToNull(stockItemPartNoField.getText()),
                    MasterFormHelpers.blankToNull(stockItemDescField.getText()),
                    stockItemGroupCombo.selectedId(),
                    stockItemCategoryCombo.selectedId(),
                    stockItemBaseUomCombo.selectedId(),
                    stockItemAltUomCombo.selectedId(),
                    MasterFormHelpers.parseDecimalStrict(stockItemConvNumField.getText(), null, "Conversion Numerator"),
                    MasterFormHelpers.parseDecimalStrict(stockItemConvDenField.getText(), null, "Conversion Denominator"),
                    stockItemBatchesBox.isSelected(),
                    stockItemMfgDateBox.isSelected(),
                    stockItemExpiryBox.isSelected(),
                    String.valueOf(stockItemCostingCombo.getSelectedItem()),
                    String.valueOf(stockItemMarketValCombo.getSelectedItem()),
                    MasterFormHelpers.parseDecimalStrict(stockItemStdCostField.getText(), null, "Std. Cost"),
                    MasterFormHelpers.parseDecimalStrict(stockItemStdPriceField.getText(), null, "Std. Selling Price"),
                    MasterFormHelpers.parseDecimalStrict(stockItemOpenQtyField.getText(), BigDecimal.ZERO, "Opening Qty"),
                    MasterFormHelpers.parseDecimalStrict(stockItemOpenRateField.getText(), BigDecimal.ZERO, "Opening Rate"),
                    MasterFormHelpers.parseDecimalStrict(stockItemOpenValueField.getText(), BigDecimal.ZERO, "Opening Value"),
                    stockItemOpenGodownCombo.selectedId(),
                    MasterFormHelpers.blankToNull(stockItemOpenBatchField.getText()),
                    MasterFormHelpers.parseOptionalDate(stockItemOpenMfgField.getText(), null, "Opening Mfg Date"),
                    MasterFormHelpers.parseOptionalDate(stockItemOpenExpiryField.getText(), null, "Opening Expiry Date"),
                    String.valueOf(stockItemGstAppCombo.getSelectedItem()),
                    String.valueOf(stockItemSupplyTypeCombo.getSelectedItem()),
                    MasterFormHelpers.blankToNull(stockItemHsnField.getText()),
                    MasterFormHelpers.parseDecimalStrict(stockItemGstRateField.getText(), null, "GST Rate %"),
                    MasterFormHelpers.parseDecimalStrict(stockItemCessRateField.getText(), null, "Cess Rate %"),
                    origItem != null ? origItem.cessPerUnit() : null,
                    stockItemTobaccoMrpBox.isSelected(),
                    mrp,
                    origItem != null ? origItem.defaultSalesLedgerId() : null,
                    origItem != null ? origItem.defaultPurchaseLedgerId() : null,
                    Boolean.TRUE,
                    versionNo,
                    nrvUnitPrice
                );
                yield isAlter
                    ? api.updateStockItem(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createStockItem(companyId, cmd, intentionId);
            }
            case "MASTER:PRICE_LIST" -> {
                String levelName = requireNonBlank(priceListLevelField.getText(), "Price Level Name");
                LocalDate effFrom = MasterFormHelpers.parseOptionalDate(priceListEffFromField.getText(), LocalDate.now(), "Effective From");
                List<MasterDtos.PriceTierDto> tiers = new ArrayList<>();
                for (int r = 0; r < priceListSlabsModel.getRowCount(); r++) {
                    String itemIdRaw = String.valueOf(priceListSlabsModel.getValueAt(r, 1));
                    if (itemIdRaw == null || itemIdRaw.isBlank()) {
                        continue;
                    }
                    tiers.add(new MasterDtos.PriceTierDto(
                        null,
                        UUID.fromString(itemIdRaw),
                        String.valueOf(priceListSlabsModel.getValueAt(r, 0)),
                        MasterFormHelpers.parseDecimalStrict(String.valueOf(priceListSlabsModel.getValueAt(r, 2)), BigDecimal.ZERO, "From Qty"),
                        MasterFormHelpers.parseDecimalStrict(String.valueOf(priceListSlabsModel.getValueAt(r, 3)), null, "Less Than Qty"),
                        MasterFormHelpers.parseDecimalStrict(String.valueOf(priceListSlabsModel.getValueAt(r, 4)), BigDecimal.ZERO, "Rate"),
                        MasterFormHelpers.parseDecimalStrict(String.valueOf(priceListSlabsModel.getValueAt(r, 5)), BigDecimal.ZERO, "Discount %")
                    ));
                }
                if (tiers.isEmpty()) {
                    throw new IllegalArgumentException("Add at least one Price List quantity slab row before saving.");
                }
                MasterDtos.UpsertPriceListCommand cmd = new MasterDtos.UpsertPriceListCommand(
                    levelName,
                    effFrom,
                    priceListCurrencyField.getText().isBlank() ? "INR" : priceListCurrencyField.getText().trim().toUpperCase(Locale.ROOT),
                    tiers,
                    Boolean.TRUE,
                    versionNo
                );
                yield isAlter
                    ? api.updatePriceList(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createPriceList(companyId, cmd, intentionId);
            }
            case "MASTER:BOM" -> {
                if (!bomFinishedItemCombo.options().isEmpty() && !bomFinishedItemCombo.validateStrictBeforeSubmit()) {
                    throw new IllegalArgumentException(bomFinishedItemCombo.lastSpellingErrorMessage());
                }
                UUID finishedId = bomFinishedItemCombo.selectedId();
                if (finishedId == null) {
                    throw new IllegalArgumentException("Select a valid Finished Stock Item for the BOM.");
                }
                String bomName = requireNonBlank(bomNameField.getText(), "BOM Name");
                BigDecimal outputQty = MasterFormHelpers.parseDecimalStrict(bomOutputQtyField.getText(), BigDecimal.ONE, "Unit of Manufacture");
                if (outputQty.signum() <= 0) {
                    throw new IllegalArgumentException("Unit of Manufacture must be > 0.");
                }
                List<MasterDtos.BomComponentDto> comps = new ArrayList<>();
                for (int r = 0; r < bomComponentsModel.getRowCount(); r++) {
                    String compIdRaw = String.valueOf(bomComponentsModel.getValueAt(r, 1));
                    if (compIdRaw == null || compIdRaw.isBlank()) {
                        continue;
                    }
                    UUID compId = UUID.fromString(compIdRaw);
                    String godownIdRaw = String.valueOf(bomComponentsModel.getValueAt(r, 5));
                    UUID gdnId = godownIdRaw != null && !godownIdRaw.isBlank() ? UUID.fromString(godownIdRaw) : null;
                    comps.add(new MasterDtos.BomComponentDto(
                        r + 1,
                        compId,
                        compId,
                        String.valueOf(bomComponentsModel.getValueAt(r, 0)),
                        String.valueOf(bomComponentsModel.getValueAt(r, 0)),
                        String.valueOf(bomComponentsModel.getValueAt(r, 2)),
                        gdnId,
                        null,
                        MasterFormHelpers.parseDecimalStrict(String.valueOf(bomComponentsModel.getValueAt(r, 3)), BigDecimal.ONE, "Component Qty"),
                        MasterFormHelpers.parseDecimalStrict(String.valueOf(bomComponentsModel.getValueAt(r, 6)), BigDecimal.ZERO, "Cost Alloc %")
                    ));
                }
                if (comps.isEmpty()) {
                    throw new IllegalArgumentException("Add at least one BOM component row before saving.");
                }
                MasterDtos.UpsertBomCommand cmd = new MasterDtos.UpsertBomCommand(
                    finishedId,
                    bomName,
                    outputQty,
                    List.of(),
                    comps,
                    Boolean.TRUE,
                    versionNo
                );
                yield isAlter
                    ? api.updateBom(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createBom(companyId, cmd, intentionId);
            }
            case "STATUTORY:GST_REGISTRATIONS", "STATUTORY:GST_DETAILS", "STATUTORY:COMPANY_PAN_CIN" -> {
                String regName = requireNonBlank(gstRegNameField.getText(), "Registration Name");
                String gstin = requireNonBlank(gstRegGstinField.getText(), "GSTIN").toUpperCase(Locale.ROOT);
                String stateOpt = String.valueOf(gstRegStateCombo.getSelectedItem());
                String stateCode = IndianGstStates.extractCode(stateOpt);
                String stateName = IndianGstStates.nameForCode(stateCode);
                LocalDate effFrom = MasterFormHelpers.parseOptionalDate(gstRegEffFromField.getText(), LocalDate.now(), "Effective From");
                LocalDate effTo = MasterFormHelpers.parseOptionalDate(gstRegEffToField.getText(), null, "Effective To");
                if (effTo != null && effTo.isBefore(effFrom)) {
                    throw new IllegalArgumentException("Effective To cannot precede Effective From.");
                }
                MasterDtos.UpsertGstRegistrationCommand cmd = new MasterDtos.UpsertGstRegistrationCommand(
                    regName,
                    stateCode,
                    stateName,
                    String.valueOf(gstRegTypeCombo.getSelectedItem()),
                    gstin,
                    effFrom,
                    effTo,
                    String.valueOf(gstRegPeriodicityCombo.getSelectedItem()),
                    gstRegEinvBox.isSelected(),
                    MasterFormHelpers.parseOptionalDate(gstRegEinvFromField.getText(), null, "e-Invoice Effective From"),
                    null,
                    gstRegEwbBox.isSelected(),
                    null,
                    MasterFormHelpers.parseDecimalStrict(gstRegEwbThreshField.getText(), new BigDecimal("50000.00"), "e-Way Bill Threshold"),
                    MasterFormHelpers.parseDecimalStrict(gstRegDefaultRateField.getText(), null, "Default GST Rate %"),
                    MasterFormHelpers.blankToNull(gstRegDefaultHsnField.getText()),
                    MasterFormHelpers.blankToNull(gstRegLutField.getText()),
                    null,
                    null,
                    gstRegDefaultBox.isSelected(),
                    gstRegActiveBox.isSelected(),
                    versionNo
                );
                yield isAlter
                    ? api.updateGstRegistration(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createGstRegistration(companyId, cmd, intentionId);
            }
            case "STATUTORY:TDS_NATURE" -> {
                String section = requireNonBlank(tdsSectionField.getText(), "Section Code").toUpperCase(Locale.ROOT);
                String payCode = requireNonBlank(tdsPaymentCodeField.getText(), "Payment Code").toUpperCase(Locale.ROOT);
                String name = requireNonBlank(tdsNameField.getText(), "Nature of Payment Name");
                MasterDtos.UpsertTdsNatureCommand cmd = new MasterDtos.UpsertTdsNatureCommand(
                    section,
                    payCode,
                    name,
                    MasterFormHelpers.blankToNull(tdsDescField.getText()),
                    MasterFormHelpers.parseDecimalStrict(tdsRateIndField.getText(), BigDecimal.ZERO, "Individual/HUF Rate %"),
                    MasterFormHelpers.parseDecimalStrict(tdsRateOtherField.getText(), BigDecimal.ZERO, "Other Deductee Rate %"),
                    MasterFormHelpers.parseDecimalStrict(tdsRateNoPanField.getText(), new BigDecimal("20.00"), "No-PAN Higher Rate %"),
                    MasterFormHelpers.parseDecimalStrict(tdsSingleThreshField.getText(), BigDecimal.ZERO, "Single Bill Threshold"),
                    MasterFormHelpers.parseDecimalStrict(tdsAnnualThreshField.getText(), BigDecimal.ZERO, "Annual Aggregate Threshold"),
                    tdsIsTcsBox.isSelected(),
                    MasterFormHelpers.parseOptionalDate(tdsEffFromField.getText(), LocalDate.of(2026, 4, 1), "Effective From"),
                    tdsActiveBox.isSelected(),
                    versionNo
                );
                yield isAlter
                    ? api.updateTdsNature(companyId, targetId, cmd, ifMatch, intentionId)
                    : api.createTdsNature(companyId, cmd, intentionId);
            }
            default -> null;
        };
    }

    private MasterDtos.UpsertNumberSeriesCommand buildNumberSeriesCommand() {
        long start = MasterFormHelpers.parseLongStrict(nsStartNumberField.getText(), 1L, 1L, "Starting Number");
        int width = MasterFormHelpers.parseIntStrict(nsMinWidthField.getText(), 4, 1, 12, "Min Width");
        return new MasterDtos.UpsertNumberSeriesCommand(
            null,
            null,
            nsSeriesNameField.getText().isBlank() ? "Default" : nsSeriesNameField.getText().trim(),
            nsPrefixField.getText(),
            nsSuffixField.getText(),
            start,
            width,
            nsPrefillZeroBox.isSelected(),
            String.valueOf(nsRestartCombo.getSelectedItem()),
            activeNumberSeriesVersionNo
        );
    }

    public void submitNumberSeriesOnly() {
        errorBannerLabel.setText(" ");
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null || selectedRecord == null || selectedRecord.id() == null) {
            errorBannerLabel.setText("Select an existing Voucher Type before saving its Number Series.");
            return;
        }
        MasterDtos.UpsertNumberSeriesCommand cmd;
        try {
            cmd = buildNumberSeriesCommand();
        } catch (IllegalArgumentException ex) {
            errorBannerLabel.setText(ex.getMessage());
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            coordinator.apiClient().upsertVoucherTypeNumberSeries(
                companyId,
                selectedRecord.id(),
                cmd,
                "\"v" + activeNumberSeriesVersionNo + "\"",
                UUID.randomUUID()
            ),
            resp -> {
                if (resp != null && resp.body() != null) {
                    activeNumberSeriesVersionNo = resp.body().versionNo();
                    nsPreviewLabel.setText("Preview: " + MasterFormHelpers.nonNull(resp.body().previewExample()));
                    statusBannerLabel.setText("Saved Number Series: " + resp.body().previewExample());
                }
            },
            err -> {
                String msg = MasterFormHelpers.extractErrorMessage(err);
                errorBannerLabel.setText("Number Series save failed: " + msg);
                statusBannerLabel.setText("Number Series error: " + msg);
            },
            null
        );
    }

    private void loadNumberSeriesForVoucherType(UUID voucherTypeId) {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null || voucherTypeId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            coordinator.apiClient().listVoucherTypeNumberSeries(companyId, voucherTypeId, null, null),
            list -> {
                if (list != null && !list.isEmpty()) {
                    MasterDtos.NumberSeriesDto ns = list.get(0);
                    hydratingForm = true;
                    try {
                        activeNumberSeriesVersionNo = ns.versionNo() > 0 ? ns.versionNo() : 1L;
                        nsSeriesNameField.setText(MasterFormHelpers.nonNull(ns.seriesName()));
                        nsPrefixField.setText(MasterFormHelpers.nonNull(ns.prefix()));
                        nsSuffixField.setText(MasterFormHelpers.nonNull(ns.suffix()));
                        nsStartNumberField.setText(String.valueOf(ns.startingNumber()));
                        nsMinWidthField.setText(String.valueOf(ns.minWidth()));
                        nsPrefillZeroBox.setSelected(ns.prefillWithZero());
                        if (ns.restartPeriodicity() != null) {
                            nsRestartCombo.setSelectedItem(ns.restartPeriodicity());
                        }
                        nsPreviewLabel.setText("Preview: " + MasterFormHelpers.nonNull(ns.previewExample()));
                    } finally {
                        hydratingForm = false;
                    }
                }
            },
            err -> { },
            null
        );
    }

    // -------------------------------------------------------------------------
    // Delete (Alt+D) Lifecycle
    // -------------------------------------------------------------------------

    public void requestDeleteSelectedMaster() {
        errorBannerLabel.setText(" ");
        if ("MASTER:COA_TREE".equals(currentRoute)) {
            coaTreeExplorerPanel.selectedEntry().ifPresent(this::handleCoaDeleteRequest);
            return;
        }
        if (selectedRecord == null || selectedRecord.id() == null) {
            errorBannerLabel.setText("Select an existing master row before pressing Alt+D to delete.");
            statusBannerLabel.setText("No master selected for deletion");
            return;
        }
        if (selectedRecord.isSystem()) {
            String msg = "System/predefined master '" + selectedRecord.displayName() + "' cannot be deleted.";
            errorBannerLabel.setText(msg);
            statusBannerLabel.setText(msg);
            return;
        }
        MasterRowRecord toDelete = selectedRecord;
        Runnable execute = () -> executeDeleteOnServer(toDelete.entityType(), toDelete.id(), toDelete.displayName(), toDelete.dto());
        if (deleteConfirmationHandler != null) {
            deleteConfirmationHandler.confirmDelete(toDelete.entityType(), toDelete.displayName(), execute);
        } else {
            execute.run();
        }
    }

    public void executeDeleteOnServer(String entityType, UUID entityId, String displayName, Object dtoOrNull) {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null || entityId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        CompletableFuture<Void> deleteFuture = switch (entityType) {
            case "ACCOUNT_GROUP" -> api.deleteAccountGroup(companyId, entityId);
            case "LEDGER" -> api.deleteLedger(companyId, entityId);
            case "CURRENCY" -> {
                if (dtoOrNull instanceof MasterDtos.ForexRateDto fx && fx.currencyId() != null) {
                    yield api.deleteForexRate(companyId, fx.currencyId(), entityId);
                }
                yield api.deleteCurrency(companyId, entityId);
            }
            case "FOREX_RATE" -> {
                UUID currId = dtoOrNull instanceof MasterDtos.ForexRateDto fx
                    ? fx.currencyId()
                    : forexCurrencyCombo.selectedId();
                yield currId != null ? api.deleteForexRate(companyId, currId, entityId) : CompletableFuture.completedFuture(null);
            }
            case "COST_CATEGORY" -> api.deleteCostCategory(companyId, entityId);
            case "COST_CENTRE" -> api.deleteCostCentre(companyId, entityId);
            case "VOUCHER_TYPE" -> api.deleteVoucherType(companyId, entityId);
            case "UOM" -> api.deleteUom(companyId, entityId);
            case "GODOWN" -> api.deleteGodown(companyId, entityId);
            case "STOCK_GROUP" -> api.deleteStockGroup(companyId, entityId);
            case "STOCK_CATEGORY" -> api.deleteStockCategory(companyId, entityId);
            case "STOCK_ITEM" -> api.deleteStockItem(companyId, entityId);
            case "PRICE_LIST" -> api.deletePriceList(companyId, entityId);
            case "BOM" -> api.deleteBom(companyId, entityId);
            case "GST_REGISTRATION" -> api.deleteGstRegistration(companyId, entityId);
            case "TDS_NATURE" -> api.deleteTdsNature(companyId, entityId);
            default -> CompletableFuture.failedFuture(new IllegalArgumentException("Unsupported delete type: " + entityType));
        };

        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            deleteFuture,
            ignored -> {
                this.selectedRecord = null;
                this.formDirty = false;
                this.errorBannerLabel.setText(" ");
                statusBannerLabel.setText("Deleted " + entityType + ": " + displayName);
                if ("MASTER:FOREX_RATES".equals(currentRoute) && forexCurrencyCombo.selectedId() != null) {
                    loadForexRatesForCurrency(forexCurrencyCombo.selectedId());
                } else {
                    loadRouteFromServerOrSeed(currentRoute);
                }
                resetCurrentFormToCreateMode();
                if (onMasterMutatedCallback != null) {
                    onMasterMutatedCallback.run();
                }
            },
            err -> {
                String msg = MasterFormHelpers.extractErrorMessage(err);
                errorBannerLabel.setText("Delete blocked: " + msg);
                statusBannerLabel.setText("Delete failed (" + displayName + "): " + msg);
            },
            null
        );
    }

    // -------------------------------------------------------------------------
    // MCA Edit Log (Alt+Q) & Inline Shortcuts (Alt+C / Ctrl+Enter)
    // -------------------------------------------------------------------------

    public Optional<EditLogTarget> resolveSelectedEditLogTarget() {
        if ("MASTER:COA_TREE".equals(currentRoute)) {
            return coaTreeExplorerPanel.selectedEntry()
                .filter(e -> e.id() != null)
                .map(e -> new EditLogTarget(e.entityType(), e.id(), e.name()));
        }
        if (selectedRecord != null && selectedRecord.id() != null) {
            String entityType = "FOREX_RATE".equals(selectedRecord.entityType())
                ? "CURRENCY"
                : selectedRecord.entityType();
            UUID entityId = selectedRecord.dto() instanceof MasterDtos.ForexRateDto fx && fx.currencyId() != null
                ? fx.currencyId()
                : selectedRecord.id();
            return Optional.of(new EditLogTarget(entityType, entityId, selectedRecord.displayName()));
        }
        if (!tableRecords.isEmpty() && tableRecords.get(0).id() != null) {
            MasterRowRecord first = tableRecords.get(0);
            String entityType = "FOREX_RATE".equals(first.entityType()) ? "CURRENCY" : first.entityType();
            UUID entityId = first.dto() instanceof MasterDtos.ForexRateDto fx && fx.currencyId() != null
                ? fx.currencyId()
                : first.id();
            return Optional.of(new EditLogTarget(entityType, entityId, first.displayName()));
        }
        return Optional.empty();
    }

    public void openEditLogForSelectedMaster() {
        Optional<EditLogTarget> targetOpt = resolveSelectedEditLogTarget();
        if (targetOpt.isEmpty()) {
            errorBannerLabel.setText("Select an existing master to inspect its MCA Edit Log [Alt+Q].");
            return;
        }
        if (editLogModalOpener != null) {
            editLogModalOpener.accept(targetOpt.get());
        }
    }

    public void handleInlineCreateShortcut() {
        if (inlineMasterModalOpener == null) {
            return;
        }
        SecondaryMasterModalPanel.MasterKind kind = MasterFormHelpers.masterKindForRoute(currentRoute);
        inlineMasterModalOpener.openInlineMaster(
            kind,
            false,
            null,
            "",
            saved -> {
                statusBannerLabel.setText("Created inline " + kind.displayName() + ": " + saved.name());
                loadRouteFromServerOrSeed(currentRoute);
            }
        );
    }

    public void handleInlineAlterShortcut() {
        if ("MASTER:COA_TREE".equals(currentRoute)) {
            coaTreeExplorerPanel.selectedEntry().ifPresent(this::handleCoaAlterRequest);
            return;
        }
        if (inlineMasterModalOpener == null || selectedRecord == null || selectedRecord.id() == null) {
            return;
        }
        SecondaryMasterModalPanel.MasterKind kind = MasterFormHelpers.masterKindForRoute(currentRoute);
        inlineMasterModalOpener.openInlineMaster(
            kind,
            true,
            selectedRecord.id(),
            selectedRecord.displayName(),
            saved -> {
                statusBannerLabel.setText("Altered inline " + kind.displayName() + ": " + saved.name());
                loadRouteFromServerOrSeed(currentRoute);
            }
        );
    }

    // -------------------------------------------------------------------------
    // CoA Explorer (H) Actions: Alt+F1, F10, Ctrl+Enter, Alt+D, Alt+Q
    // -------------------------------------------------------------------------

    public void toggleCoaDetailedExpanded() {
        if ("MASTER:COA_TREE".equals(currentRoute)) {
            coaTreeExplorerPanel.toggleDetailedExpanded();
            statusBannerLabel.setText(
                coaTreeExplorerPanel.isDetailedExpanded()
                    ? "Chart of Accounts: Expanded All (Detailed)"
                    : "Chart of Accounts: Collapsed (Condensed)"
            );
        }
    }

    public void cycleCoaMasterViewOnF10() {
        if ("MASTER:COA_TREE".equals(currentRoute)) {
            coaTreeExplorerPanel.cycleNextMasterView();
        }
    }

    public void selectCoaMasterView(CoaTreeExplorerPanel.CoaMasterView view) {
        if ("MASTER:COA_TREE".equals(currentRoute)) {
            coaTreeExplorerPanel.selectMasterView(view, true);
        }
    }

    private void loadCoaExplorerMasterView(CoaTreeExplorerPanel.CoaMasterView view) {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        boolean inc = showInactiveCheckBox.isSelected();
        switch (view) {
            case GROUPS_AND_LEDGERS -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.getChartOfAccountsTree(companyId),
                coa -> populateFromCoaTreeForRoute("MASTER:COA_TREE", coa),
                err -> errorBannerLabel.setText("CoA load failed: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case VOUCHER_TYPES -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listVoucherTypesTyped(companyId, inc),
                coaTreeExplorerPanel::populateVoucherTypes,
                err -> errorBannerLabel.setText("CoA load failed: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case CURRENCIES -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listCurrenciesTyped(companyId, inc),
                coaTreeExplorerPanel::populateCurrencies,
                err -> errorBannerLabel.setText("CoA load failed: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case COST_CATEGORIES -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listCostCategoriesTyped(companyId, inc),
                coaTreeExplorerPanel::populateCostCategories,
                err -> errorBannerLabel.setText("CoA load failed: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case COST_CENTRES -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listCostCentresTyped(companyId, null, inc),
                coaTreeExplorerPanel::populateCostCentres,
                err -> errorBannerLabel.setText("CoA load failed: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case STOCK_GROUPS -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listStockGroupsTyped(companyId, inc),
                coaTreeExplorerPanel::populateStockGroups,
                err -> errorBannerLabel.setText("CoA load failed: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case STOCK_CATEGORIES -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listStockCategoriesTyped(companyId, inc),
                coaTreeExplorerPanel::populateStockCategories,
                err -> errorBannerLabel.setText("CoA load failed: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case STOCK_ITEMS -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listStockItemsTyped(companyId, null, null, inc),
                coaTreeExplorerPanel::populateStockItems,
                err -> errorBannerLabel.setText("CoA load failed: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case UNITS -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listUomsTyped(companyId, inc),
                coaTreeExplorerPanel::populateUoms,
                err -> errorBannerLabel.setText("CoA load failed: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case GODOWNS -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listGodownsTyped(companyId, inc),
                coaTreeExplorerPanel::populateGodowns,
                err -> errorBannerLabel.setText("CoA load failed: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
        }
    }

    private void handleCoaAlterRequest(CoaTreeExplorerPanel.CoaEntryNode entry) {
        if (entry == null || entry.id() == null || inlineMasterModalOpener == null) {
            return;
        }
        SecondaryMasterModalPanel.MasterKind kind = masterKindForEntityType(entry.entityType());
        if (kind == null) {
            return;
        }
        inlineMasterModalOpener.openInlineMaster(
            kind,
            true,
            entry.id(),
            entry.name(),
            saved -> loadCoaExplorerMasterView(coaTreeExplorerPanel.activeMasterView())
        );
    }

    private void handleCoaDeleteRequest(CoaTreeExplorerPanel.CoaEntryNode entry) {
        if (entry == null || entry.id() == null) {
            return;
        }
        if (entry.isSystem()) {
            String msg = "System master '" + entry.name() + "' cannot be deleted.";
            errorBannerLabel.setText(msg);
            statusBannerLabel.setText(msg);
            return;
        }
        Runnable exec = () -> executeDeleteOnServer(entry.entityType(), entry.id(), entry.name(), null);
        if (deleteConfirmationHandler != null) {
            deleteConfirmationHandler.confirmDelete(entry.entityType(), entry.name(), exec);
        } else {
            exec.run();
        }
    }

    private void handleCoaEditLogRequest(CoaTreeExplorerPanel.CoaEntryNode entry) {
        if (entry == null || entry.id() == null || editLogModalOpener == null) {
            return;
        }
        editLogModalOpener.accept(new EditLogTarget(entry.entityType(), entry.id(), entry.name()));
    }

    // -------------------------------------------------------------------------
    // Server Data Loading & Canonical DTO Table Population (Zero Fake Seed Rows)
    // -------------------------------------------------------------------------

    public void loadRouteFromServerOrSeed(String route) {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            updateEmptyState();
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        boolean inc = showInactiveCheckBox.isSelected();

        refreshSupportingLookupsForRoute(route);

        switch (route) {
            case "MASTER:COA_TREE" -> loadCoaExplorerMasterView(coaTreeExplorerPanel.activeMasterView());
            case "MASTER:GROUP" -> {
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.getChartOfAccountsTree(companyId),
                    coa -> {
                        coaOpeningByGroupId.clear();
                        collectGroupOpenings(coa);
                        if (tableRecords.isEmpty()) {
                            populateFromCoaTreeForRoute("MASTER:GROUP", coa);
                        }
                    },
                    err -> { },
                    null
                );
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.listAccountGroupsTyped(companyId, null, 200),
                    page -> populateAccountGroups(page != null ? page.items() : List.of()),
                    err -> errorBannerLabel.setText("Failed loading account groups: " + MasterFormHelpers.extractErrorMessage(err)),
                    null
                );
            }
            case "MASTER:LEDGER" -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listLedgers(companyId, null, null, 200, inc),
                page -> populateFromLedgers(page != null ? page.items() : List.of()),
                err -> errorBannerLabel.setText("Failed loading ledgers: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case "MASTER:CURRENCY" -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listCurrenciesTyped(companyId, inc),
                this::populateCurrencies,
                err -> errorBannerLabel.setText("Failed loading currencies: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case "MASTER:FOREX_RATES" -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listCurrenciesTyped(companyId, false),
                currencies -> {
                    List<StrictMasterComboBox.MasterOption> foreign = new ArrayList<>();
                    if (currencies != null) {
                        for (MasterDtos.CurrencyDto c : currencies) {
                            if (c != null && !c.isBaseCurrency() && c.isoCode() != null) {
                                foreign.add(new StrictMasterComboBox.MasterOption(c.id(), c.isoCode(), c.symbol(), c.formalName()));
                            }
                        }
                    }
                    forexCurrencyCombo.setOptions(foreign);
                    if (forexCurrencyCombo.selectedId() == null && !foreign.isEmpty()) {
                        hydratingForm = true;
                        try {
                            forexCurrencyCombo.addOrUpdateAndSelect(foreign.get(0));
                        } finally {
                            hydratingForm = false;
                        }
                    }
                    UUID targetCurrId = forexCurrencyCombo.selectedId();
                    if (targetCurrId != null) {
                        loadForexRatesForCurrency(targetCurrId);
                    } else {
                        populateForexRates(List.of());
                    }
                },
                err -> errorBannerLabel.setText("Failed loading currencies for forex: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case "MASTER:COST_CATEGORY" -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listCostCategoriesTyped(companyId, inc),
                this::populateCostCategories,
                err -> errorBannerLabel.setText("Failed loading cost categories: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case "MASTER:COST_CENTRE" -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listCostCentresTyped(companyId, null, inc),
                this::populateCostCentres,
                err -> errorBannerLabel.setText("Failed loading cost centres: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case "MASTER:VOUCHER_TYPE" -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listVoucherTypesTyped(companyId, inc),
                this::populateVoucherTypes,
                err -> errorBannerLabel.setText("Failed loading voucher types: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case "MASTER:STOCK_GROUP" -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listStockGroupsTyped(companyId, inc),
                this::populateStockGroups,
                err -> errorBannerLabel.setText("Failed loading stock groups: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case "MASTER:STOCK_CATEGORY" -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listStockCategoriesTyped(companyId, inc),
                this::populateStockCategories,
                err -> errorBannerLabel.setText("Failed loading stock categories: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case "MASTER:STOCK_ITEM" -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listStockItemsTyped(companyId, null, null, inc),
                this::populateStockItems,
                err -> errorBannerLabel.setText("Failed loading stock items: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case "MASTER:UOM" -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listUomsTyped(companyId, inc),
                this::populateUoms,
                err -> errorBannerLabel.setText("Failed loading UOMs: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case "MASTER:GODOWN" -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listGodownsTyped(companyId, inc),
                this::populateGodowns,
                err -> errorBannerLabel.setText("Failed loading godowns: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case "MASTER:PRICE_LIST" -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listPriceListsTyped(companyId, inc),
                this::populatePriceLists,
                err -> errorBannerLabel.setText("Failed loading price lists: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case "MASTER:BOM" -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listBomsTyped(companyId, null, inc),
                this::populateBoms,
                err -> errorBannerLabel.setText("Failed loading BOMs: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            case "STATUTORY:GST_REGISTRATIONS", "STATUTORY:GST_DETAILS", "STATUTORY:COMPANY_PAN_CIN" ->
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.listGstRegistrationsTyped(companyId, inc),
                    this::populateGstRegistrations,
                    err -> errorBannerLabel.setText("Failed loading GST registrations: " + MasterFormHelpers.extractErrorMessage(err)),
                    null
                );
            case "STATUTORY:TDS_NATURE" -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listTdsNaturesTyped(companyId, inc),
                this::populateTdsNatures,
                err -> errorBannerLabel.setText("Failed loading TDS natures: " + MasterFormHelpers.extractErrorMessage(err)),
                null
            );
            default -> {
            }
        }
    }

    private void loadForexRatesForCurrency(UUID currencyId) {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null || currencyId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            coordinator.apiClient().listForexRatesTyped(companyId, currencyId),
            this::populateForexRates,
            err -> errorBannerLabel.setText("Failed loading forex rates: " + MasterFormHelpers.extractErrorMessage(err)),
            null
        );
    }

    private void refreshSupportingLookupsForRoute(String route) {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        switch (route) {
            case "MASTER:LEDGER" -> {
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.listAccountGroupsTyped(companyId, null, 200),
                    page -> {
                        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                        if (page != null && page.items() != null) {
                            for (MasterDtos.AccountGroupDto g : page.items()) {
                                opts.add(new StrictMasterComboBox.MasterOption(g.id(), g.name(), g.aliasCode(), g.nature()));
                            }
                        }
                        ledgerGroupCombo.setOptions(opts);
                    },
                    err -> { },
                    null
                );
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.listCurrenciesTyped(companyId, false),
                    currencies -> {
                        if (currencies != null && !currencies.isEmpty()) {
                            hydratingForm = true;
                            try {
                                Object prev = ledgerCurrencyCombo.getSelectedItem();
                                ledgerCurrencyCombo.removeAllItems();
                                for (MasterDtos.CurrencyDto c : currencies) {
                                    ledgerCurrencyCombo.addItem(c.isoCode());
                                }
                                if (prev != null) {
                                    ledgerCurrencyCombo.setSelectedItem(prev);
                                }
                            } finally {
                                hydratingForm = false;
                            }
                        }
                    },
                    err -> { },
                    null
                );
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.listTdsNaturesTyped(companyId, false),
                    natures -> {
                        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                        if (natures != null) {
                            for (MasterDtos.TdsNatureDto tn : natures) {
                                opts.add(new StrictMasterComboBox.MasterOption(
                                    tn.id(), tn.name(), tn.sectionCode(), tn.paymentCode()
                                ));
                            }
                        }
                        ledgerTdsNatureCombo.setOptions(opts);
                    },
                    err -> { },
                    null
                );
            }
            case "MASTER:COST_CENTRE" -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listCostCategoriesTyped(companyId, false),
                cats -> {
                    List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                    if (cats != null) {
                        for (MasterDtos.CostCategoryDto c : cats) {
                            opts.add(new StrictMasterComboBox.MasterOption(c.id(), c.name(), null, null));
                        }
                    }
                    costCentreCategoryCombo.setOptions(opts);
                },
                err -> { },
                null
            );
            case "MASTER:STOCK_ITEM" -> {
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.listStockGroupsTyped(companyId, false),
                    groups -> {
                        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                        if (groups != null) {
                            for (MasterDtos.StockGroupDto g : groups) {
                                opts.add(new StrictMasterComboBox.MasterOption(g.id(), g.name(), g.aliasCode(), g.hsnSacCode()));
                            }
                        }
                        stockItemGroupCombo.setOptions(opts);
                    },
                    err -> { },
                    null
                );
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.listStockCategoriesTyped(companyId, false),
                    cats -> {
                        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                        if (cats != null) {
                            for (MasterDtos.StockCategoryDto c : cats) {
                                opts.add(new StrictMasterComboBox.MasterOption(c.id(), c.name(), c.aliasCode(), null));
                            }
                        }
                        stockItemCategoryCombo.setOptions(opts);
                    },
                    err -> { },
                    null
                );
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.listUomsTyped(companyId, false),
                    uoms -> {
                        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                        if (uoms != null) {
                            for (MasterDtos.UomDto u : uoms) {
                                opts.add(new StrictMasterComboBox.MasterOption(u.id(), u.symbol(), u.formalName(), u.uomType()));
                            }
                        }
                        stockItemBaseUomCombo.setOptions(opts);
                        stockItemAltUomCombo.setOptions(opts);
                    },
                    err -> { },
                    null
                );
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.listGodownsTyped(companyId, false),
                    godowns -> {
                        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                        if (godowns != null) {
                            for (MasterDtos.GodownDto g : godowns) {
                                opts.add(new StrictMasterComboBox.MasterOption(g.id(), g.name(), g.aliasCode(), null));
                            }
                        }
                        stockItemOpenGodownCombo.setOptions(opts);
                    },
                    err -> { },
                    null
                );
            }
            case "MASTER:PRICE_LIST" -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listStockItemsTyped(companyId, null, null, false),
                items -> {
                    List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                    if (items != null) {
                        for (MasterDtos.StockItemDto si : items) {
                            opts.add(new StrictMasterComboBox.MasterOption(si.id(), si.name(), si.partNo(), si.baseUomSymbol()));
                        }
                    }
                    priceListSlabItemCombo.setOptions(opts);
                },
                err -> { },
                null
            );
            case "MASTER:BOM" -> {
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.listStockItemsTyped(companyId, null, null, false),
                    items -> {
                        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                        if (items != null) {
                            for (MasterDtos.StockItemDto si : items) {
                                opts.add(new StrictMasterComboBox.MasterOption(si.id(), si.name(), si.partNo(), si.baseUomSymbol()));
                            }
                        }
                        bomFinishedItemCombo.setOptions(opts);
                        bomCompItemCombo.setOptions(opts);
                    },
                    err -> { },
                    null
                );
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, api.listGodownsTyped(companyId, false),
                    godowns -> {
                        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
                        if (godowns != null) {
                            for (MasterDtos.GodownDto g : godowns) {
                                opts.add(new StrictMasterComboBox.MasterOption(g.id(), g.name(), g.aliasCode(), null));
                            }
                        }
                        bomCompGodownCombo.setOptions(opts);
                    },
                    err -> { },
                    null
                );
            }
            default -> {
            }
        }
    }

    public void populateFromCoaTree(CoaTreeDto coa) {
        populateFromCoaTreeForRoute("MASTER:GROUP", coa);
    }

    public void populateFromCoaTreeForRoute(String route, CoaTreeDto coa) {
        if (coa == null) {
            return;
        }
        String effectiveRoute = "MASTER:COA_TREE".equals(route) ? "MASTER:COA_TREE" : "MASTER:GROUP";
        tableModel.setColumnIdentifiers(columnHeadersForRoute(effectiveRoute));
        tableModel.setRowCount(0);
        tableRecords.clear();
        for (CoaTreeNodeDto node : coa.nodes()) {
            appendCoaNodeRecursive(effectiveRoute, node, "Primary");
        }
        if ("MASTER:COA_TREE".equals(effectiveRoute)) {
            coaTreeExplorerPanel.populateCoaTree(coa);
        }
        updateEmptyState();
        statusBannerLabel.setText(
            "Loaded Chart of Accounts: " + coa.totalGroups() + " groups, " + coa.totalLedgers() + " ledgers"
        );
    }

    private void appendCoaNodeRecursive(String route, CoaTreeNodeDto node, String parentName) {
        String entityType = "LEDGER".equalsIgnoreCase(node.nodeType()) ? "LEDGER" : "ACCOUNT_GROUP";
        tableRecords.add(new MasterRowRecord(
            node.id(), entityType, MasterFormHelpers.nonNull(node.name()),
            node.versionNo(), null, node.isSystem(), node
        ));
        if ("MASTER:COA_TREE".equals(route)) {
            tableModel.addRow(new Object[]{
                node.name(),
                (node.nodeType() != null ? node.nodeType() : "GROUP") + " \u2022 " + MasterFormHelpers.nonNull(node.nature()),
                parentName,
                MasterFormHelpers.decimalText(node.openingDebit()),
                MasterFormHelpers.decimalText(node.openingCredit())
            });
        } else {
            tableModel.addRow(new Object[]{
                node.aliasCode() != null && !node.aliasCode().isBlank() ? node.aliasCode() : MasterFormHelpers.nonNull(node.nodeType()),
                node.name(),
                parentName,
                MasterFormHelpers.decimalText(node.openingDebit()),
                MasterFormHelpers.decimalText(node.openingCredit())
            });
        }
        for (CoaTreeNodeDto child : node.children()) {
            appendCoaNodeRecursive(route, child, node.name());
        }
    }

    private void collectGroupOpenings(CoaTreeDto coa) {
        if (coa == null) {
            return;
        }
        for (CoaTreeNodeDto node : coa.nodes()) {
            collectGroupOpeningsRecursive(node);
        }
    }

    private void collectGroupOpeningsRecursive(CoaTreeNodeDto node) {
        if (node.id() != null) {
            coaOpeningByGroupId.put(node.id(), new BigDecimal[]{node.openingDebit(), node.openingCredit()});
        }
        for (CoaTreeNodeDto child : node.children()) {
            collectGroupOpeningsRecursive(child);
        }
    }

    public void populateAccountGroups(List<MasterDtos.AccountGroupDto> groups) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute("MASTER:GROUP"));
        tableModel.setRowCount(0);
        tableRecords.clear();
        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
        if (groups != null) {
            for (MasterDtos.AccountGroupDto g : groups) {
                BigDecimal[] opening = coaOpeningByGroupId.get(g.id());
                tableRecords.add(new MasterRowRecord(
                    g.id(), "ACCOUNT_GROUP", g.name(), g.versionNo(), "\"v" + g.versionNo() + "\"", g.isSystemGroup(), g
                ));
                tableModel.addRow(new Object[]{
                    g.aliasCode() != null && !g.aliasCode().isBlank() ? g.aliasCode() : g.nature(),
                    g.name(),
                    g.parentGroupName() != null ? g.parentGroupName() : "Primary",
                    opening != null ? MasterFormHelpers.decimalText(opening[0]) : "0.00",
                    opening != null ? MasterFormHelpers.decimalText(opening[1]) : "0.00"
                });
                opts.add(new StrictMasterComboBox.MasterOption(g.id(), g.name(), g.aliasCode(), g.nature()));
            }
        }
        groupParentCombo.setOptions(opts);
        selectFirstRowIfAlterMode();
        updateEmptyState();
        statusBannerLabel.setText("Loaded " + tableRecords.size() + " account groups");
    }

    public void populateFromLedgers(List<LedgerDto> ledgers) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute("MASTER:LEDGER"));
        tableModel.setRowCount(0);
        tableRecords.clear();
        if (ledgers != null) {
            for (LedgerDto led : ledgers) {
                tableRecords.add(new MasterRowRecord(
                    led.id(), "LEDGER", led.name(), led.versionNo(), "\"v" + led.versionNo() + "\"", led.isSystemLedger(), led
                ));
                tableModel.addRow(new Object[]{
                    led.aliasCode() != null ? led.aliasCode() : "",
                    led.name(),
                    MasterFormHelpers.nonNull(led.groupName()),
                    MasterFormHelpers.decimalText(led.openingBalance()) + " " + MasterFormHelpers.nonNull(led.openingSide()),
                    led.gstin() != null && !led.gstin().isBlank() ? led.gstin() : MasterFormHelpers.nonNull(led.currencyCode())
                });
            }
        }
        selectFirstRowIfAlterMode();
        updateEmptyState();
        statusBannerLabel.setText("Loaded " + tableRecords.size() + " ledgers");
    }

    public void populateCurrencies(List<MasterDtos.CurrencyDto> currencies) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute("MASTER:CURRENCY"));
        tableModel.setRowCount(0);
        tableRecords.clear();
        if (currencies != null) {
            for (MasterDtos.CurrencyDto c : currencies) {
                tableRecords.add(new MasterRowRecord(
                    c.id(), "CURRENCY", c.isoCode(), c.versionNo(), "\"v" + c.versionNo() + "\"", c.isBaseCurrency(), c
                ));
                tableModel.addRow(new Object[]{
                    MasterFormHelpers.nonNull(c.isoCode()),
                    MasterFormHelpers.nonNull(c.symbol()),
                    MasterFormHelpers.nonNull(c.formalName()),
                    String.valueOf(c.decimalPlaces()),
                    Boolean.toString(c.showAmountInMillions())
                });
            }
        }
        selectFirstRowIfAlterMode();
        updateEmptyState();
        statusBannerLabel.setText("Loaded " + tableRecords.size() + " currencies");
    }

    public void populateForexRates(List<MasterDtos.ForexRateDto> rates) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute("MASTER:FOREX_RATES"));
        tableModel.setRowCount(0);
        tableRecords.clear();
        if (rates != null) {
            for (MasterDtos.ForexRateDto fx : rates) {
                String label = MasterFormHelpers.nonNull(fx.isoCode()) + " @ " + fx.effectiveDate();
                tableRecords.add(new MasterRowRecord(
                    fx.id(), "FOREX_RATE", label, fx.versionNo(), "\"v" + fx.versionNo() + "\"", false, fx
                ));
                tableModel.addRow(new Object[]{
                    MasterFormHelpers.nonNull(fx.isoCode()),
                    fx.effectiveDate() != null ? fx.effectiveDate().toString() : "",
                    MasterFormHelpers.decimalText(fx.standardRate()),
                    MasterFormHelpers.optionalDecimalText(fx.sellingRate()),
                    MasterFormHelpers.optionalDecimalText(fx.buyingRate())
                });
            }
        }
        selectFirstRowIfAlterMode();
        updateEmptyState();
        statusBannerLabel.setText("Loaded " + tableRecords.size() + " forex rates");
    }

    public void populateCostCategories(List<MasterDtos.CostCategoryDto> categories) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute("MASTER:COST_CATEGORY"));
        tableModel.setRowCount(0);
        tableRecords.clear();
        if (categories != null) {
            for (MasterDtos.CostCategoryDto c : categories) {
                tableRecords.add(new MasterRowRecord(
                    c.id(), "COST_CATEGORY", c.name(), c.versionNo(), "\"v" + c.versionNo() + "\"", c.isPrimaryCategory(), c
                ));
                tableModel.addRow(new Object[]{
                    c.isPrimaryCategory() ? "PRIMARY" : "CAT",
                    MasterFormHelpers.nonNull(c.name()),
                    Boolean.toString(c.allocateRevenueItems()),
                    Boolean.toString(c.allocateNonRevenueItems()),
                    c.active() ? "ACTIVE" : "INACTIVE"
                });
            }
        }
        selectFirstRowIfAlterMode();
        updateEmptyState();
        statusBannerLabel.setText("Loaded " + tableRecords.size() + " cost categories");
    }

    public void populateCostCentres(List<MasterDtos.CostCentreDto> centres) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute("MASTER:COST_CENTRE"));
        tableModel.setRowCount(0);
        tableRecords.clear();
        cachedCostCentres.clear();
        if (centres != null) {
            cachedCostCentres.addAll(centres);
            for (MasterDtos.CostCentreDto c : centres) {
                tableRecords.add(new MasterRowRecord(
                    c.id(), "COST_CENTRE", c.name(), c.versionNo(), "\"v" + c.versionNo() + "\"", false, c
                ));
                tableModel.addRow(new Object[]{
                    MasterFormHelpers.nonNull(c.aliasCode()),
                    MasterFormHelpers.nonNull(c.name()),
                    MasterFormHelpers.nonNull(c.categoryName()),
                    c.parentCostCentreName() != null ? c.parentCostCentreName() : "Primary",
                    c.active() ? "ACTIVE" : "INACTIVE"
                });
            }
        }
        refreshCostCentreParentOptionsForCategory(
            costCentreCategoryCombo.selectedId(),
            selectedRecord != null ? selectedRecord.id() : null
        );
        selectFirstRowIfAlterMode();
        updateEmptyState();
        statusBannerLabel.setText("Loaded " + tableRecords.size() + " cost centres");
    }

    private void refreshCostCentreParentOptionsForCategory(UUID categoryId, UUID excludeSelfId) {
        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
        for (MasterDtos.CostCentreDto cc : cachedCostCentres) {
            if (excludeSelfId != null && excludeSelfId.equals(cc.id())) {
                continue;
            }
            if (categoryId == null || categoryId.equals(cc.categoryId())) {
                opts.add(new StrictMasterComboBox.MasterOption(cc.id(), cc.name(), cc.aliasCode(), cc.categoryName()));
            }
        }
        costCentreParentCombo.setOptions(opts);
    }

    public void populateVoucherTypes(List<MasterDtos.VoucherTypeDto> types) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute("MASTER:VOUCHER_TYPE"));
        tableModel.setRowCount(0);
        tableRecords.clear();
        if (types != null) {
            for (MasterDtos.VoucherTypeDto vt : types) {
                tableRecords.add(new MasterRowRecord(
                    vt.id(), "VOUCHER_TYPE", vt.name(), vt.versionNo(), "\"v" + vt.versionNo() + "\"", vt.isSystemType(), vt
                ));
                tableModel.addRow(new Object[]{
                    MasterFormHelpers.nonNull(vt.name()),
                    MasterFormHelpers.nonNull(vt.category()),
                    MasterFormHelpers.nonNull(vt.numberingMethod()),
                    Boolean.toString(vt.preventDuplicates()),
                    MasterFormHelpers.nonNull(vt.defaultEntryMode())
                });
            }
        }
        selectFirstRowIfAlterMode();
        updateEmptyState();
        statusBannerLabel.setText("Loaded " + tableRecords.size() + " voucher types");
    }

    public void populateUoms(List<MasterDtos.UomDto> uoms) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute("MASTER:UOM"));
        tableModel.setRowCount(0);
        tableRecords.clear();
        List<StrictMasterComboBox.MasterOption> simpleOpts = new ArrayList<>();
        if (uoms != null) {
            for (MasterDtos.UomDto u : uoms) {
                tableRecords.add(new MasterRowRecord(
                    u.id(), "UOM", u.symbol(), u.versionNo(), "\"v" + u.versionNo() + "\"", false, u
                ));
                tableModel.addRow(new Object[]{
                    MasterFormHelpers.nonNull(u.symbol()),
                    MasterFormHelpers.nonNull(u.formalName()),
                    MasterFormHelpers.nonNull(u.gstUqcCode()),
                    String.valueOf(u.decimalPlaces()),
                    MasterFormHelpers.nonNull(u.uomType())
                });
                if ("SIMPLE".equalsIgnoreCase(u.uomType())) {
                    simpleOpts.add(new StrictMasterComboBox.MasterOption(u.id(), u.symbol(), u.formalName(), "SIMPLE"));
                }
            }
        }
        uomFirstCombo.setOptions(simpleOpts);
        uomSecondCombo.setOptions(simpleOpts);
        selectFirstRowIfAlterMode();
        updateEmptyState();
        statusBannerLabel.setText("Loaded " + tableRecords.size() + " units of measure");
    }

    public void populateGodowns(List<MasterDtos.GodownDto> godowns) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute("MASTER:GODOWN"));
        tableModel.setRowCount(0);
        tableRecords.clear();
        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
        if (godowns != null) {
            for (MasterDtos.GodownDto g : godowns) {
                tableRecords.add(new MasterRowRecord(
                    g.id(), "GODOWN", g.name(), g.versionNo(), "\"v" + g.versionNo() + "\"", g.isSystemGodown(), g
                ));
                tableModel.addRow(new Object[]{
                    MasterFormHelpers.nonNull(g.aliasCode()),
                    MasterFormHelpers.nonNull(g.name()),
                    g.parentGodownName() != null ? g.parentGodownName() : "Primary",
                    Boolean.toString(g.allowStorageOfMaterials()),
                    MasterFormHelpers.nonNull(g.address())
                });
                opts.add(new StrictMasterComboBox.MasterOption(g.id(), g.name(), g.aliasCode(), null));
            }
        }
        godownParentCombo.setOptions(opts);
        selectFirstRowIfAlterMode();
        updateEmptyState();
        statusBannerLabel.setText("Loaded " + tableRecords.size() + " godowns");
    }

    public void populateStockGroups(List<MasterDtos.StockGroupDto> groups) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute("MASTER:STOCK_GROUP"));
        tableModel.setRowCount(0);
        tableRecords.clear();
        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
        if (groups != null) {
            for (MasterDtos.StockGroupDto g : groups) {
                tableRecords.add(new MasterRowRecord(
                    g.id(), "STOCK_GROUP", g.name(), g.versionNo(), "\"v" + g.versionNo() + "\"", false, g
                ));
                String hsnGst = MasterFormHelpers.nonNull(g.hsnSacCode())
                    + (g.gstRatePct() != null ? " / " + g.gstRatePct().toPlainString() + "%" : "");
                tableModel.addRow(new Object[]{
                    MasterFormHelpers.nonNull(g.aliasCode()),
                    MasterFormHelpers.nonNull(g.name()),
                    g.parentStockGroupName() != null ? g.parentStockGroupName() : "Primary",
                    Boolean.toString(g.shouldQuantitiesOfItemsBeAdded()),
                    hsnGst.trim()
                });
                opts.add(new StrictMasterComboBox.MasterOption(g.id(), g.name(), g.aliasCode(), g.hsnSacCode()));
            }
        }
        stockGroupParentCombo.setOptions(opts);
        selectFirstRowIfAlterMode();
        updateEmptyState();
        statusBannerLabel.setText("Loaded " + tableRecords.size() + " stock groups");
    }

    public void populateStockCategories(List<MasterDtos.StockCategoryDto> categories) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute("MASTER:STOCK_CATEGORY"));
        tableModel.setRowCount(0);
        tableRecords.clear();
        List<StrictMasterComboBox.MasterOption> opts = new ArrayList<>();
        if (categories != null) {
            for (MasterDtos.StockCategoryDto c : categories) {
                tableRecords.add(new MasterRowRecord(
                    c.id(), "STOCK_CATEGORY", c.name(), c.versionNo(), "\"v" + c.versionNo() + "\"", false, c
                ));
                tableModel.addRow(new Object[]{
                    MasterFormHelpers.nonNull(c.aliasCode()),
                    MasterFormHelpers.nonNull(c.name()),
                    c.parentStockCategoryName() != null ? c.parentStockCategoryName() : "Primary",
                    String.valueOf(c.depthLevel()),
                    c.active() ? "ACTIVE" : "INACTIVE"
                });
                opts.add(new StrictMasterComboBox.MasterOption(c.id(), c.name(), c.aliasCode(), null));
            }
        }
        stockCatParentCombo.setOptions(opts);
        selectFirstRowIfAlterMode();
        updateEmptyState();
        statusBannerLabel.setText("Loaded " + tableRecords.size() + " stock categories");
    }

    public void populateStockItems(List<MasterDtos.StockItemDto> items) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute("MASTER:STOCK_ITEM"));
        tableModel.setRowCount(0);
        tableRecords.clear();
        if (items != null) {
            for (MasterDtos.StockItemDto si : items) {
                tableRecords.add(new MasterRowRecord(
                    si.id(), "STOCK_ITEM", si.name(), si.versionNo(), "\"v" + si.versionNo() + "\"", false, si
                ));
                String grpUom = (si.stockGroupName() != null ? si.stockGroupName() : "Primary")
                    + " / " + MasterFormHelpers.nonNull(si.baseUomSymbol());
                String hsnGst = MasterFormHelpers.nonNull(si.hsnSacCode())
                    + (si.gstRatePct() != null ? " / " + si.gstRatePct().toPlainString() + "%" : "");
                tableModel.addRow(new Object[]{
                    si.partNo() != null && !si.partNo().isBlank() ? si.partNo() : MasterFormHelpers.nonNull(si.aliasCode()),
                    MasterFormHelpers.nonNull(si.name()),
                    grpUom.trim(),
                    MasterFormHelpers.nonNull(si.costingMethod()),
                    hsnGst.trim()
                });
            }
        }
        selectFirstRowIfAlterMode();
        updateEmptyState();
        statusBannerLabel.setText("Loaded " + tableRecords.size() + " stock items");
    }

    public void populatePriceLists(List<MasterDtos.PriceListDto> lists) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute("MASTER:PRICE_LIST"));
        tableModel.setRowCount(0);
        tableRecords.clear();
        if (lists != null) {
            for (MasterDtos.PriceListDto pl : lists) {
                tableRecords.add(new MasterRowRecord(
                    pl.id(), "PRICE_LIST", pl.priceLevelName(), pl.versionNo(), "\"v" + pl.versionNo() + "\"", false, pl
                ));
                MasterDtos.PriceTierDto firstTier = pl.tiers().isEmpty() ? null : pl.tiers().get(0);
                tableModel.addRow(new Object[]{
                    MasterFormHelpers.nonNull(pl.priceLevelName()),
                    firstTier != null ? MasterFormHelpers.nonNull(firstTier.stockItemName()) : "",
                    pl.effectiveFrom() != null ? pl.effectiveFrom().toString() : "",
                    firstTier != null ? MasterFormHelpers.decimalText(firstTier.rate()) : "",
                    firstTier != null
                        ? MasterFormHelpers.decimalText(firstTier.discountPct()) + "% (" + pl.tiers().size() + " slab(s))"
                        : "0 slabs"
                });
            }
        }
        selectFirstRowIfAlterMode();
        updateEmptyState();
        statusBannerLabel.setText("Loaded " + tableRecords.size() + " price lists");
    }

    public void populateBoms(List<MasterDtos.BomDto> boms) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute("MASTER:BOM"));
        tableModel.setRowCount(0);
        tableRecords.clear();
        if (boms != null) {
            for (MasterDtos.BomDto b : boms) {
                tableRecords.add(new MasterRowRecord(
                    b.id(), "BOM", b.bomName(), b.versionNo(), "\"v" + b.versionNo() + "\"", false, b
                ));
                tableModel.addRow(new Object[]{
                    b.masterSeqId() > 0 ? "BOM-" + b.masterSeqId() : "BOM",
                    MasterFormHelpers.nonNull(b.bomName()),
                    MasterFormHelpers.nonNull(b.stockItemName()),
                    MasterFormHelpers.decimalText(b.unitOfManufacture()),
                    String.valueOf(b.components().size())
                });
            }
        }
        selectFirstRowIfAlterMode();
        updateEmptyState();
        statusBannerLabel.setText("Loaded " + tableRecords.size() + " BOMs");
    }

    public void populateGstRegistrations(List<MasterDtos.GstRegistrationDto> regs) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute("STATUTORY:GST_REGISTRATIONS"));
        tableModel.setRowCount(0);
        tableRecords.clear();
        if (regs != null) {
            for (MasterDtos.GstRegistrationDto r : regs) {
                tableRecords.add(new MasterRowRecord(
                    r.id(), "GST_REGISTRATION", r.registrationName() != null ? r.registrationName() : r.gstin(),
                    r.versionNo(), "\"v" + r.versionNo() + "\"", false, r
                ));
                String stateDisplay = MasterFormHelpers.nonNull(r.stateCode())
                    + (r.stateName() != null && !r.stateName().isBlank() ? "-" + r.stateName() : "");
                String periodEinv = MasterFormHelpers.nonNull(r.periodicity())
                    + (r.einvoiceApplicable() ? " / e-Inv ON" : " / e-Inv OFF");
                tableModel.addRow(new Object[]{
                    stateDisplay,
                    MasterFormHelpers.nonNull(r.gstin()),
                    MasterFormHelpers.nonNull(r.registrationType()),
                    periodEinv,
                    MasterFormHelpers.optionalDecimalText(r.ewayBillThresholdOverride())
                });
            }
        }
        selectFirstRowIfAlterMode();
        updateEmptyState();
        statusBannerLabel.setText("Loaded " + tableRecords.size() + " GST registrations");
    }

    public void populateTdsNatures(List<MasterDtos.TdsNatureDto> natures) {
        tableModel.setColumnIdentifiers(columnHeadersForRoute("STATUTORY:TDS_NATURE"));
        tableModel.setRowCount(0);
        tableRecords.clear();
        if (natures != null) {
            for (MasterDtos.TdsNatureDto t : natures) {
                tableRecords.add(new MasterRowRecord(
                    t.id(), "TDS_NATURE", t.sectionCode() + " - " + t.name(),
                    t.versionNo(), "\"v" + t.versionNo() + "\"", false, t
                ));
                String rates = MasterFormHelpers.decimalText(t.rateIndividualHufPct()) + "% / "
                    + MasterFormHelpers.decimalText(t.rateOtherDeducteePct()) + "%";
                tableModel.addRow(new Object[]{
                    MasterFormHelpers.nonNull(t.sectionCode()),
                    MasterFormHelpers.nonNull(t.name()),
                    MasterFormHelpers.nonNull(t.paymentCode()),
                    rates,
                    MasterFormHelpers.decimalText(t.singleBillThreshold())
                });
            }
        }
        selectFirstRowIfAlterMode();
        updateEmptyState();
        statusBannerLabel.setText("Loaded " + tableRecords.size() + " TDS natures of payment");
    }

    private void selectFirstRowIfAlterMode() {
        if (activeMode == WorkbenchMode.ALTER && !tableRecords.isEmpty()) {
            mastersTable.setRowSelectionInterval(0, 0);
            onMasterTableRowSelected();
        }
    }

    private void updateEmptyState() {
        boolean empty = tableModel.getRowCount() == 0;
        emptyStateLabel.setVisible(empty);
        updateActionButtonsEnabledState();
    }

    private void updateActionButtonsEnabledState() {
        boolean hasSelected = selectedRecord != null && selectedRecord.id() != null;
        deleteMasterBtn.setEnabled(hasSelected && !selectedRecord.isSystem());
        editLogBtn.setEnabled(hasSelected || "MASTER:COA_TREE".equals(currentRoute));
    }

    // -------------------------------------------------------------------------
    // Domain Form Control Getters (for Deterministic Testing & Focus Routing)
    // -------------------------------------------------------------------------

    public JTextField groupNameField() {
        return groupNameField;
    }

    public JTextField groupAliasField() {
        return groupAliasField;
    }

    public StrictMasterComboBox groupParentCombo() {
        return groupParentCombo;
    }

    public JComboBox<String> groupNatureCombo() {
        return groupNatureCombo;
    }

    public JCheckBox groupSubledgerBox() {
        return groupSubledgerBox;
    }

    public JCheckBox groupNetDrCrBox() {
        return groupNetDrCrBox;
    }

    public JCheckBox groupAffectsGrossProfitBox() {
        return groupAffectsGrossProfitBox;
    }

    public JTextField ledgerNameField() {
        return ledgerNameField;
    }

    public JTextField ledgerAliasField() {
        return ledgerAliasField;
    }

    public StrictMasterComboBox ledgerGroupCombo() {
        return ledgerGroupCombo;
    }

    public JTextField ledgerOpeningBalField() {
        return ledgerOpeningBalField;
    }

    public JComboBox<String> ledgerOpeningSideCombo() {
        return ledgerOpeningSideCombo;
    }

    public JCheckBox ledgerBillWiseBox() {
        return ledgerBillWiseBox;
    }

    public JTextField ledgerCreditDaysField() {
        return ledgerCreditDaysField;
    }

    public JTextField ledgerGstinField() {
        return ledgerGstinField;
    }

    public JTextField ledgerMailingNameField() {
        return ledgerMailingNameField;
    }

    public JTextField ledgerMailingAddressField() {
        return ledgerMailingAddressField;
    }

    public JTextField ledgerCessRateField() {
        return ledgerCessRateField;
    }

    public JTextField ledgerBankAccountField() {
        return ledgerBankAccountField;
    }

    public JTextField ledgerBankIfscField() {
        return ledgerBankIfscField;
    }

    public JCheckBox ledgerClearBankBox() {
        return ledgerClearBankBox;
    }

    public StrictMasterComboBox ledgerTdsNatureCombo() {
        return ledgerTdsNatureCombo;
    }

    public JTextField currencyIsoField() {
        return currencyIsoField;
    }

    public JTextField currencySymbolField() {
        return currencySymbolField;
    }

    public JTextField currencyFormalNameField() {
        return currencyFormalNameField;
    }

    public JTextField currencyDecimalsField() {
        return currencyDecimalsField;
    }

    public StrictMasterComboBox forexCurrencyCombo() {
        return forexCurrencyCombo;
    }

    public JTextField forexDateField() {
        return forexDateField;
    }

    public JTextField forexStdRateField() {
        return forexStdRateField;
    }

    public JTextField forexSellingRateField() {
        return forexSellingRateField;
    }

    public JTextField forexBuyingRateField() {
        return forexBuyingRateField;
    }

    public JTextField costCategoryNameField() {
        return costCategoryNameField;
    }

    public JCheckBox costCatRevBox() {
        return costCatRevBox;
    }

    public JCheckBox costCatNonRevBox() {
        return costCatNonRevBox;
    }

    public StrictMasterComboBox costCentreCategoryCombo() {
        return costCentreCategoryCombo;
    }

    public StrictMasterComboBox costCentreParentCombo() {
        return costCentreParentCombo;
    }

    public JTextField costCentreNameField() {
        return costCentreNameField;
    }

    public JTextField costCentreAliasField() {
        return costCentreAliasField;
    }

    public JTextField voucherTypeNameField() {
        return voucherTypeNameField;
    }

    public JTextField voucherTypeAbbrField() {
        return voucherTypeAbbrField;
    }

    public JComboBox<String> voucherTypeCategoryCombo() {
        return voucherTypeCategoryCombo;
    }

    public JComboBox<String> voucherTypeNumberingCombo() {
        return voucherTypeNumberingCombo;
    }

    public JCheckBox vtUseEffectiveDatesBox() {
        return vtUseEffectiveDatesBox;
    }

    public JCheckBox vtNarrationPerLedgerBox() {
        return vtNarrationPerLedgerBox;
    }

    public JCheckBox vtMfgJournalBox() {
        return vtMfgJournalBox;
    }

    public JTextField nsPrefixField() {
        return nsPrefixField;
    }

    public JTextField nsSuffixField() {
        return nsSuffixField;
    }

    public JTextField nsStartNumberField() {
        return nsStartNumberField;
    }

    public JTextField nsMinWidthField() {
        return nsMinWidthField;
    }

    public JCheckBox nsPrefillZeroBox() {
        return nsPrefillZeroBox;
    }

    public JComboBox<String> nsRestartCombo() {
        return nsRestartCombo;
    }

    public JLabel nsPreviewLabel() {
        return nsPreviewLabel;
    }

    public JComboBox<String> uomTypeCombo() {
        return uomTypeCombo;
    }

    public JTextField uomSymbolField() {
        return uomSymbolField;
    }

    public JTextField uomFormalNameField() {
        return uomFormalNameField;
    }

    public JTextField uomUqcField() {
        return uomUqcField;
    }

    public JTextField uomDecimalsField() {
        return uomDecimalsField;
    }

    public StrictMasterComboBox uomFirstCombo() {
        return uomFirstCombo;
    }

    public JTextField uomConversionField() {
        return uomConversionField;
    }

    public StrictMasterComboBox uomSecondCombo() {
        return uomSecondCombo;
    }

    public JTextField godownNameField() {
        return godownNameField;
    }

    public JTextField godownAliasField() {
        return godownAliasField;
    }

    public StrictMasterComboBox godownParentCombo() {
        return godownParentCombo;
    }

    public JTextField godownAddressField() {
        return godownAddressField;
    }

    public JTextField stockGroupNameField() {
        return stockGroupNameField;
    }

    public JTextField stockGroupAliasField() {
        return stockGroupAliasField;
    }

    public StrictMasterComboBox stockGroupParentCombo() {
        return stockGroupParentCombo;
    }

    public JTextField stockGroupHsnField() {
        return stockGroupHsnField;
    }

    public JTextField stockGroupGstRateField() {
        return stockGroupGstRateField;
    }

    public JTextField stockCatNameField() {
        return stockCatNameField;
    }

    public JTextField stockCatAliasField() {
        return stockCatAliasField;
    }

    public StrictMasterComboBox stockCatParentCombo() {
        return stockCatParentCombo;
    }

    public JTextField stockItemNameField() {
        return stockItemNameField;
    }

    public JTextField stockItemPartNoField() {
        return stockItemPartNoField;
    }

    public StrictMasterComboBox stockItemGroupCombo() {
        return stockItemGroupCombo;
    }

    public StrictMasterComboBox stockItemCategoryCombo() {
        return stockItemCategoryCombo;
    }

    public StrictMasterComboBox stockItemBaseUomCombo() {
        return stockItemBaseUomCombo;
    }

    public JComboBox<String> stockItemCostingCombo() {
        return stockItemCostingCombo;
    }

    public JComboBox<String> stockItemMarketValCombo() {
        return stockItemMarketValCombo;
    }

    public JTextField stockItemNrvUnitPriceField() {
        return stockItemNrvUnitPriceField;
    }

    public JTextField stockItemHsnField() {
        return stockItemHsnField;
    }

    public JTextField stockItemGstRateField() {
        return stockItemGstRateField;
    }

    public JCheckBox stockItemTobaccoMrpBox() {
        return stockItemTobaccoMrpBox;
    }

    public JTextField stockItemMrpField() {
        return stockItemMrpField;
    }

    public JTextField stockItemOpenQtyField() {
        return stockItemOpenQtyField;
    }

    public JTextField stockItemOpenRateField() {
        return stockItemOpenRateField;
    }

    public JTextField stockItemOpenValueField() {
        return stockItemOpenValueField;
    }

    public JTextField priceListLevelField() {
        return priceListLevelField;
    }

    public JTextField priceListEffFromField() {
        return priceListEffFromField;
    }

    public StrictMasterComboBox priceListSlabItemCombo() {
        return priceListSlabItemCombo;
    }

    public JTextField priceListSlabFromQtyField() {
        return priceListSlabFromQtyField;
    }

    public JTextField priceListSlabToQtyField() {
        return priceListSlabToQtyField;
    }

    public JTextField priceListSlabRateField() {
        return priceListSlabRateField;
    }

    public JTextField priceListSlabDiscField() {
        return priceListSlabDiscField;
    }

    public DefaultTableModel priceListSlabsModel() {
        return priceListSlabsModel;
    }

    public StrictMasterComboBox bomFinishedItemCombo() {
        return bomFinishedItemCombo;
    }

    public JTextField bomNameField() {
        return bomNameField;
    }

    public JTextField bomOutputQtyField() {
        return bomOutputQtyField;
    }

    public StrictMasterComboBox bomCompItemCombo() {
        return bomCompItemCombo;
    }

    public JTextField bomCompQtyField() {
        return bomCompQtyField;
    }

    public DefaultTableModel bomComponentsModel() {
        return bomComponentsModel;
    }

    public JTextField gstRegNameField() {
        return gstRegNameField;
    }

    public JTextField gstRegGstinField() {
        return gstRegGstinField;
    }

    public JComboBox<String> gstRegStateCombo() {
        return gstRegStateCombo;
    }

    public JTextField gstRegEffFromField() {
        return gstRegEffFromField;
    }

    public JTextField gstRegEffToField() {
        return gstRegEffToField;
    }

    public JCheckBox gstRegDefaultBox() {
        return gstRegDefaultBox;
    }

    public JTextField tdsSectionField() {
        return tdsSectionField;
    }

    public JTextField tdsPaymentCodeField() {
        return tdsPaymentCodeField;
    }

    public JTextField tdsNameField() {
        return tdsNameField;
    }

    public JTextField tdsRateIndField() {
        return tdsRateIndField;
    }

    public JTextField tdsRateOtherField() {
        return tdsRateOtherField;
    }

    public JTextField tdsRateNoPanField() {
        return tdsRateNoPanField;
    }

    public JTextField tdsSingleThreshField() {
        return tdsSingleThreshField;
    }

    public JComboBox<String> voucherTypeApprovalCombo() {
        return voucherTypeApprovalCombo;
    }

    public JCheckBox vtPostsAccountingBox() {
        return vtPostsAccountingBox;
    }

    public JCheckBox vtMovesInventoryBox() {
        return vtMovesInventoryBox;
    }

    public JComboBox<String> ledgerAppropriationBasisCombo() {
        return ledgerAppropriationBasisCombo;
    }

    public JComboBox<String> ledgerRoundingMethodCombo() {
        return ledgerRoundingMethodCombo;
    }

    public JTextField ledgerBankHolderField() {
        return ledgerBankHolderField;
    }

    public JTextField ledgerBankNameField() {
        return ledgerBankNameField;
    }

    public JTextField ledgerBankBranchField() {
        return ledgerBankBranchField;
    }

    public JTextField ledgerBankUpiField() {
        return ledgerBankUpiField;
    }

    public JComboBox<String> stockItemGstAppCombo() {
        return stockItemGstAppCombo;
    }

    public JComboBox<String> bomCompRoleCombo() {
        return bomCompRoleCombo;
    }

    public JTextField tdsAnnualThreshField() {
        return tdsAnnualThreshField;
    }

    private static boolean defaultPostsAccountingForCategory(String category) {
        if (category == null) {
            return true;
        }
        return switch (category.trim().toUpperCase(Locale.ROOT)) {
            case "MEMORANDUM", "SALES_ORDER", "PURCHASE_ORDER",
                 "JOB_WORK_OUT_ORDER", "JOB_WORK_IN_ORDER",
                 "DELIVERY_NOTE", "RECEIPT_NOTE", "REJECTIONS_IN", "REJECTIONS_OUT",
                 "STOCK_JOURNAL", "PHYSICAL_STOCK", "MATERIAL_IN", "MATERIAL_OUT",
                 "ATTENDANCE" -> false;
            default -> true;
        };
    }

    private static boolean defaultMovesInventoryForCategory(String category) {
        if (category == null) {
            return false;
        }
        return switch (category.trim().toUpperCase(Locale.ROOT)) {
            case "SALES", "PURCHASE", "CREDIT_NOTE", "DEBIT_NOTE",
                 "DELIVERY_NOTE", "RECEIPT_NOTE", "REJECTIONS_IN", "REJECTIONS_OUT",
                 "STOCK_JOURNAL", "PHYSICAL_STOCK", "MATERIAL_IN", "MATERIAL_OUT" -> true;
            default -> false;
        };
    }

    private static String normalizeBomRole(String role) {
        if (role == null || role.isBlank() || "COMPONENT".equalsIgnoreCase(role.trim())) {
            return "RAW_MATERIAL";
        }
        return role.trim().toUpperCase(Locale.ROOT);
    }

    private static String requireNonBlank(String raw, String fieldName) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException(fieldName + " is required.");
        }
        return raw.trim();
    }

    private static void ensureComboItem(JComboBox<String> combo, String value) {
        for (int i = 0; i < combo.getItemCount(); i++) {
            if (value.equals(combo.getItemAt(i))) {
                return;
            }
        }
        combo.addItem(value);
    }

    private static SecondaryMasterModalPanel.MasterKind masterKindForEntityType(String entityType) {
        if (entityType == null) {
            return null;
        }
        return switch (entityType) {
            case "ACCOUNT_GROUP" -> SecondaryMasterModalPanel.MasterKind.ACCOUNT_GROUP;
            case "LEDGER" -> SecondaryMasterModalPanel.MasterKind.LEDGER;
            case "CURRENCY" -> SecondaryMasterModalPanel.MasterKind.CURRENCY;
            case "COST_CATEGORY" -> SecondaryMasterModalPanel.MasterKind.COST_CATEGORY;
            case "COST_CENTRE" -> SecondaryMasterModalPanel.MasterKind.COST_CENTRE;
            case "VOUCHER_TYPE" -> SecondaryMasterModalPanel.MasterKind.VOUCHER_TYPE;
            case "UOM" -> SecondaryMasterModalPanel.MasterKind.UOM;
            case "GODOWN" -> SecondaryMasterModalPanel.MasterKind.GODOWN;
            case "STOCK_GROUP" -> SecondaryMasterModalPanel.MasterKind.STOCK_GROUP;
            case "STOCK_CATEGORY" -> SecondaryMasterModalPanel.MasterKind.STOCK_CATEGORY;
            case "STOCK_ITEM" -> SecondaryMasterModalPanel.MasterKind.STOCK_ITEM;
            default -> null;
        };
    }

    private static DocumentListener simpleDocListener(Runnable action) {
        return new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                action.run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                action.run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                action.run();
            }
        };
    }
}
