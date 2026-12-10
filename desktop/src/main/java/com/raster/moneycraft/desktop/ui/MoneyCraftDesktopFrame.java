package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.MoneyCraftDesktopMain;
import com.raster.moneycraft.desktop.client.ApiProblemException;
import com.raster.moneycraft.desktop.client.ContextEpochGuard;
import com.raster.moneycraft.desktop.client.DesktopApiClient;
import com.raster.moneycraft.desktop.client.DesktopClientConfig;
import com.raster.moneycraft.desktop.client.DesktopSessionCoordinator;
import com.raster.moneycraft.desktop.client.UncertainTransportException;
import com.raster.moneycraft.desktop.client.VersionedResponse;
import com.raster.moneycraft.desktop.client.dto.AccountBookReportDto;
import com.raster.moneycraft.desktop.client.dto.ApproveVoucherCommand;
import com.raster.moneycraft.desktop.client.dto.BalanceSheetReportDto;
import com.raster.moneycraft.desktop.client.dto.BankAllocationDto;
import com.raster.moneycraft.desktop.client.dto.BankingDtos;
import com.raster.moneycraft.desktop.client.dto.BatchAllocationDto;
import com.raster.moneycraft.desktop.client.dto.BillAllocationDto;
import com.raster.moneycraft.desktop.client.dto.CoaTreeDto;
import com.raster.moneycraft.desktop.client.dto.CompanyDto;
import com.raster.moneycraft.desktop.client.dto.CompanyF12ConfigDto;
import com.raster.moneycraft.desktop.client.dto.CostAllocationDto;
import com.raster.moneycraft.desktop.client.dto.CreateCompanyCommand;
import com.raster.moneycraft.desktop.client.dto.FinancialReportDtos;
import com.raster.moneycraft.desktop.client.dto.GovernmentVaultDtos;
import com.raster.moneycraft.desktop.client.dto.GstComputePreviewDto;
import com.raster.moneycraft.desktop.client.dto.LedgerDto;
import com.raster.moneycraft.desktop.client.dto.MasterDtos;
import com.raster.moneycraft.desktop.client.dto.ProfitAndLossReportDto;
import com.raster.moneycraft.desktop.client.dto.StatutoryDtos;
import com.raster.moneycraft.desktop.client.dto.SupplyChainDtos;
import com.raster.moneycraft.desktop.client.dto.SystemStatusDto;
import com.raster.moneycraft.desktop.client.dto.TrialBalanceReportDto;
import com.raster.moneycraft.desktop.client.dto.TrialBalanceRowDto;
import com.raster.moneycraft.desktop.client.dto.UnusedVoucherNumberDto;
import com.raster.moneycraft.desktop.client.dto.UpsertVoucherCommand;
import com.raster.moneycraft.desktop.client.dto.VoucherDto;
import com.raster.moneycraft.desktop.client.dto.VoucherSummaryDto;
import com.raster.moneycraft.desktop.client.dto.Wave8AdminDataOpsDtos;
import com.raster.moneycraft.desktop.client.dto.Wave8MigrationExchangeDtos;
import com.raster.moneycraft.desktop.device.DeviceAuthorityContext;
import com.raster.moneycraft.desktop.device.DeviceProfile;
import com.raster.moneycraft.desktop.device.PrintAttemptLedger;
import com.raster.moneycraft.desktop.device.PrintAttemptRecord;
import com.raster.moneycraft.desktop.device.PrintAttemptState;
import com.raster.moneycraft.desktop.device.PrintableDocumentModel;
import com.raster.moneycraft.desktop.device.PrintableLineItem;
import com.raster.moneycraft.desktop.device.ScaleAndBarcodeCaptureManager;
import com.raster.moneycraft.desktop.device.ScaleReadingResult;
import com.raster.moneycraft.desktop.device.WeighingScaleProfile;
import com.raster.moneycraft.desktop.help.ContextualHelpCatalog;
import com.raster.moneycraft.desktop.keyboard.DesktopCommandRegistry;
import com.raster.moneycraft.desktop.keyboard.KeyboardPreferenceState;
import com.raster.moneycraft.desktop.keyboard.ModalActionSpec;
import com.raster.moneycraft.desktop.keyboard.ShortcutMode;
import com.raster.moneycraft.desktop.keyboard.StateTokenRole;
import com.raster.moneycraft.desktop.platform.NativeDesktopPlatformAdapter;
import com.raster.moneycraft.desktop.preferences.AppearanceMode;
import com.raster.moneycraft.desktop.preferences.DesktopPreferencesManager;
import com.raster.moneycraft.desktop.preferences.UiPreferencesEnvelopeDto;
import com.raster.moneycraft.desktop.preferences.UiPreferencesV2Dto;
import com.raster.moneycraft.desktop.security.EnrolledHostTrustManager;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.MenuSelectionManager;
import javax.swing.RowFilter;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import javax.swing.text.JTextComponent;
import tools.jackson.databind.JsonNode;

/**
 * Headless-testable MoneyCraft Native Desktop Swing workspace shell (SWG-001/002, KEY-002,
 * VIS-001, ITER110-021..029, UM-110-01..05).
 *
 * <p>Delivers:
 * <ul>
 *   <li>Classic Windows-style Startup {@code Select Company -> Create Company -> automatic F11 Features} flow</li>
 *   <li>3-Level Cascading {@code Gateway of MoneyCraft} ({@link GatewayCascadeTree}) with live breadcrumbs and Esc step-back</li>
 *   <li>Top Menu Bar ({@code Alt+K/Y/Z/G/O/E/M/P/F1}) + Right-Hand {@code F2..F12} Function Rail</li>
 *   <li>Non-destructive {@code Alt+G Go To} stack preserving dirty voucher drafts and exact amounts</li>
 *   <li>All 24 voucher types, comma-safe {@link BigDecimal} parsing, pre-submit cell flush on {@code Ctrl+A},
 *       Day Book row selection &amp; hide/restore ({@code Space/Ctrl+Space/Alt+R/Alt+U/Ctrl+U}), and Level 3 reports</li>
 *   <li>{@code Light/Dark/System} + {@code 75%..200%} scaling + {@code HELP-110-001..026} Escape-first help overlay</li>
 *   <li>Strictly zero {@code JPasswordField} controls (external-browser PKCE login exclusively)</li>
 * </ul>
 */
public final class MoneyCraftDesktopFrame {

    public static final String VIEW_GATEWAY = "GATEWAY";
    public static final String VIEW_COMPANY_SELECTOR = "COMPANY_SELECTOR";
    public static final String VIEW_COMPANY_CREATE = "COMPANY_CREATE";
    public static final String VIEW_COMPANY_ALTER = "COMPANY_ALTER";
    public static final String VIEW_MASTERS = "MASTERS";
    public static final String VIEW_VOUCHER_ENTRY = "VOUCHER_ENTRY";
    public static final String VIEW_DAY_BOOK = "DAY_BOOK";
    public static final String VIEW_TRIAL_BALANCE = "TRIAL_BALANCE";
    public static final String VIEW_REPORTS_EXPLORER = "REPORTS_EXPLORER";
    public static final String VIEW_PREFERENCES_AND_HELP = "PREFERENCES_AND_HELP";
    public static final String VIEW_DEVICE_CONSOLE = "DEVICE_CONSOLE";
    public static final int MAX_GOTO_STACK_DEPTH = 8;

    private static final DateTimeFormatter[] FLEXIBLE_DATE_FORMATS = new DateTimeFormatter[]{
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("d-M-yyyy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("d/M/yyyy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("d-MMM-yyyy", Locale.ENGLISH)
    };

    public static final List<String> ALL_24_VOUCHER_TYPES = List.of(
        "Contra", "Payment", "Receipt", "Journal", "Sales", "Purchase",
        "Debit Note", "Credit Note", "Stock Journal", "Delivery Note", "Receipt Note",
        "Rejections Out", "Rejections In", "Physical Stock", "Sales Order", "Purchase Order",
        "Memorandum", "Reversing Journal", "Material In", "Material Out",
        "Job Work In Order", "Job Work Out Order", "Payroll", "Attendance"
    );

    private final BrandSwingTheme theme;
    private final DesktopCommandRegistry commandRegistry;
    private final PrintAttemptLedger printAttemptLedger;
    private final DesktopPrintCoordinator printCoordinator;
    private final ScaleAndBarcodeCaptureManager captureManager;
    private final DesktopPreferencesManager preferencesManager;
    private final ContextualHelpCatalog helpCatalog;
    private final ContextEpochGuard epochGuard;
    private final NativeDesktopPlatformAdapter platformAdapter;
    private final GatewayCascadeTree gatewayTree = new GatewayCascadeTree();

    private final JRootPane rootPane;
    private final JMenuBar topMenuBar;
    private final Map<String, JMenu> topMenusByKey = new LinkedHashMap<>();
    private final JPanel shellContentPanel;
    private final CardLayout cardLayout;
    private final JPanel cardHost;
    private final JLabel activeViewBadge;
    private final JLabel gatewayBreadcrumbLabel;
    private final JLabel statusBannerLabel;

    private final JPanel gatewayPanel;
    private final JPanel gatewayItemsPanel;
    private final JPanel companySelectorPanel;
    private final JPanel companyCreatePanel;
    private final MastersWorkbenchPanel mastersPanel;
    private final VoucherEntryPanel voucherEntryPanel;
    private final DayBookPanel dayBookPanel;
    private final JPanel trialBalancePanel;
    private final ReportsWorkbenchPanel reportsExplorerPanel;
    private final JPanel preferencesPanel;
    private final JPanel deviceConsolePanel;
    private final JPanel modalOverlayPanel;
    private final JPanel helpOverlayPanel;
    private final JLabel helpOverlayTitleLabel;
    private final JLabel helpOverlayBodyLabel;

    private final JTextField companySearchField;
    private final DefaultTableModel companyTableModel;
    private final JTable companyTable;
    private final TableRowSorter<DefaultTableModel> companyTableSorter;
    private final List<CompanyDto> loadedCompanies = new ArrayList<>();
    private final Set<UUID> openCompanyIds = new LinkedHashSet<>();

    private final JLabel companyFormHeadingLabel;
    private final JLabel companyFormErrorLabel;
    private final JButton companyFormAcceptButton;
    private final JTextField createCompanyCodeField;
    private final JTextField createCompanyNameField;
    private final JTextField createCompanyMailingNameField;
    private final JTextField createCompanyAddressField;
    private final JTextField createCompanyCountryField;
    private final JTextField createCompanyStateField;
    private final JComboBox<String> createCompanyStateComboBox;
    private final JTextField createCompanyPincodeField;
    private final JTextField createCompanyTelephoneField;
    private final JTextField createCompanyEmailField;
    private final JTextField createCompanyWebsiteField;
    private final JTextField createCompanyPanField;
    private final JTextField createCompanyTanField;
    private final JTextField createCompanyCinField;
    private final JTextField createCompanyFyFromField;
    private final JTextField createCompanyBooksFromField;
    private boolean companyFormAlterMode;
    private CompanyDto companyBeingAltered;

    private final JPanel quarantineBannerPanel;
    private final JLabel quarantineBannerLabel;
    private boolean systemQuarantined;

    private final JCheckBox f11MaintainAccountsCheckBox = new JCheckBox("Maintain Accounts", true);
    private final JCheckBox f11BillWiseCheckBox = new JCheckBox("Enable Bill-wise Entry", true);
    private final JCheckBox f11CostCentresCheckBox = new JCheckBox("Enable Cost Centres", true);
    private final JCheckBox f11MaintainInventoryCheckBox = new JCheckBox("Maintain Inventory", true);
    private final JCheckBox f11InventoryIntegratedCheckBox = new JCheckBox("Integrate Accounts with Inventory", true);
    private final JCheckBox f11MultiplePriceLevelsCheckBox = new JCheckBox("Enable Multiple Price Levels", false);
    private final JCheckBox f11BatchesCheckBox = new JCheckBox("Enable Batches & Expiry", true);
    private final JCheckBox f11GstEnabledCheckBox = new JCheckBox("Enable Goods & Services Tax (GST)", true);
    private final JCheckBox f11MultiGstinCheckBox = new JCheckBox("Enable Multi-GSTIN", false);
    private final JComboBox<String> f11GstRegTypeComboBox = new JComboBox<>(
        new String[]{"REGULAR", "COMPOSITION", "SEZ", "ISD"}
    );
    private final JTextField f11GstinField = new JTextField(16);
    private final JComboBox<String> f11Gstr1PeriodicityComboBox = new JComboBox<>(new String[]{"MONTHLY", "QUARTERLY"});
    private final JTextField f11EWayBillThresholdField = new JTextField("50000.00", 12);
    private final JCheckBox f11TdsEnabledCheckBox = new JCheckBox("Enable TDS", true);
    private final JCheckBox f11TcsEnabledCheckBox = new JCheckBox("Enable TCS", false);
    private final JCheckBox f11PayrollEnabledCheckBox = new JCheckBox("Enable Payroll", false);
    private final JCheckBox f11McaEditLogCheckBox = new JCheckBox("Enforce MCA Edit Log (Audit Trail)", true);
    private final JLabel f11ErrorLabel = new JLabel(" ");

    private CompanyF12ConfigDto activeF12Config = CompanyF12ConfigDto.defaults();
    private String activeF12ConfigEtag;
    private boolean hydratingF12Controls;
    private boolean f12UserEditedInOpenModal;
    private boolean f12ComboListenersAttached;
    private final Map<String, JCheckBox> f12CheckBoxes = new LinkedHashMap<>();
    private final JComboBox<String> f12ReportFormatBox = new JComboBox<>(new String[]{"CONDENSED", "DETAILED"});
    private final JComboBox<String> f12ScaleFactorBox = new JComboBox<>(
        new String[]{"DEFAULT", "HUNDREDS", "THOUSANDS", "LAKHS", "MILLIONS", "CRORES"}
    );
    private final JComboBox<String> f12SortingMethodBox = new JComboBox<>(
        new String[]{"DEFAULT", "ALPHABETICAL", "AMOUNT_DESC"}
    );
    private final JLabel f12ErrorLabel = new JLabel(" ");

    private JTextField contextDateInputField;
    private JLabel contextDateErrorLabel;
    private JTextField reportFromDateInputField;
    private JTextField reportToDateInputField;
    private JLabel reportPeriodErrorLabel;

    private JTextField goToSearchField;
    private JList<String> goToResultsList;
    private DefaultListModel<String> goToResultsModel;
    private List<GoToDestination> goToFilteredDestinations = List.of();
    private boolean goToLauncherSwitchMode;
    private Component goToOriginFocusComponent;
    private Component lastRestoredFocusComponent;
    private Runnable pendingDirtyProceedAction;

    private JTextField smartFindSearchField;
    private JList<String> smartFindResultsList;
    private DefaultListModel<String> smartFindResultsModel;
    private List<SmartFindHit> smartFindHits = List.of();
    private String smartFindScope = "ACTIVE";
    private JLabel smartFindScopeLabel;

    private JTextField commandsMenuSearchField;
    private JList<String> commandsMenuResultsList;
    private DefaultListModel<String> commandsMenuResultsModel;
    private List<CommandPaletteEntry> commandsMenuFiltered = List.of();

    private JComboBox<ShortcutMode> keyboardModeComboBox;
    private JComboBox<String> keyboardProfileComboBox;
    private JComboBox<String> keyboardOverrideCommandBox;
    private JTextField keyboardOverrideChordField;
    private JCheckBox keyboardModalWedgeCheckBox;
    private JLabel keyboardSettingsErrorLabel;

    private JComboBox<AppearanceMode> preferencesAppearanceBox;
    private JComboBox<String> preferencesScaleBox;
    private JLabel preferencesMaskingStatusLabel;
    private JLabel preferencesStatusLabel;

    private KeyEventDispatcher activeKeyEventDispatcher;
    private Component modalReturnFocusComponent;
    private Component helpReturnFocusComponent;
    private Runnable activeModalAcceptHandler;
    private boolean topMenuDropdownOpen;
    private boolean syncingStateCombo;

    private String printPaperSize = "A4";
    private String printOrientation = "PORTRAIT";
    private int printCopies = 1;
    private boolean printIncludeGstQr = true;
    private boolean printIncludeBankDetails = true;
    private FinancialReportDtos.PrintConfigDto cachedPrintConfig = FinancialReportDtos.PrintConfigDto.defaults(null);
    private String cachedPrintConfigEtag = "\"v1\"";
    private volatile boolean printConfigLoadedFromServer;
    private JComboBox<String> printConfigPaperBox;
    private JComboBox<String> printConfigOrientBox;
    private JTextField printConfigCopiesField;
    private JTextField printConfigInvoiceTitleField;
    private JTextField printConfigPoTitleField;
    private JTextField printConfigAccentField;
    private JTextField printConfigWatermarkField;
    private JTextField printConfigLogoField;
    private JTextField printConfigBankOverrideField;
    private JTextField printConfigTermsField;
    private JTextField printConfigDeclarationField;
    private JTextField printConfigSignatoryField;
    private JTextField printConfigFooterField;
    private JCheckBox printConfigLogoBox;
    private JCheckBox printConfigBankBox;
    private JCheckBox printConfigHsnBox;
    private JCheckBox printConfigWordsBox;
    private JCheckBox printConfigQrBox;
    private JCheckBox printConfigGstinPanBox;
    private JCheckBox printConfigNarrationBox;

    private JComboBox<DesktopPrintCoordinator.OutputProfileKind> deviceProfileComboBox;
    private JComboBox<String> devicePrinterComboBox;
    private JTable devicePrintLedgerTable;

    private JTable trialBalanceTable;
    private final JLabel trialBalanceSummaryLabel;
    private final JLabel trialBalanceDrillLabel;
    private TrialBalanceReportDto lastTrialBalanceReport;
    private final List<FinancialReportRenderer.FinancialRow> fullTrialBalanceRows = new ArrayList<>();
    private final List<FinancialReportRenderer.FinancialRow> visibleTrialBalanceRows = new ArrayList<>();
    private final Set<String> tbSelectedRowKeys = new LinkedHashSet<>();
    private final Deque<Set<String>> tbHiddenRowBatches = new ArrayDeque<>();
    private final Set<String> tbExplodedRowKeys = new LinkedHashSet<>();
    private final Deque<FinancialReportRenderer.FinancialDrillFrame> tbDrillStack = new ArrayDeque<>();
    private UUID tbScopedGroupId;
    private final List<ComparativeColumnDialog.ColumnSpec> trialBalanceComparativeColumns = new ArrayList<>();
    private final Map<Integer, TrialBalanceReportDto> trialBalanceComparativeData = new LinkedHashMap<>();
    private ReportBasisOfValuesDialog.BasisConfig trialBalanceBasisConfig = ReportBasisOfValuesDialog.BasisConfig.defaults();
    private String[] trialBalanceRenderedHeaders = new String[]{
        "Account", "Opening Dr", "Opening Cr", "Closing Dr", "Closing Cr"
    };
    private boolean trialBalanceHasGrandTotalFooter;

    private final JLabel activeVoucherTypeLabel;
    private final JLabel activeVoucherModeLabel;
    private final JTextField voucherNumberField;
    private final StrictMasterComboBox voucherLedgerCombo;
    private final JTextField voucherLedgerField;
    private final JTextField voucherDebitField;
    private final JTextField voucherCreditField;
    private final JTextField voucherNarrationField;
    private final JTextField barcodeCaptureField;
    private final JLabel scaleWeightStatusLabel;

    private final DefaultTableModel dayBookTableModel;

    private final DefaultTableModel trialBalanceTableModel;
    private final JLabel trialBalanceEmptyStateLabel;
    private final JLabel reportDetailModeBadge;
    private final JLabel activeReportRouteLabel;
    private final JLabel activeMasterRouteLabel;
    private final DefaultTableModel mastersTableModel;
    private final DefaultTableModel reportsExplorerTableModel;
    private final DefaultTableModel voucherLinesTableModel;
    private final DefaultTableModel printLedgerTableModel;
    private final JCheckBox wedgeScannerToggle;
    private final JComboBox<String> backendApiSchemeBox;
    private final JTextField backendApiHostField;
    private final JTextField backendApiPortField;
    private final JLabel backendApiEndpointBadge;

    private final Deque<SavedGoToFrameState> goToStack = new ArrayDeque<>();
    private final Deque<ModalUiSnapshot> modalUiStack = new ArrayDeque<>();
    private final List<JButton> currentModalButtons = new ArrayList<>();
    private SecondaryMasterModalPanel activeSecondaryMasterPanel;
    private EditLogRedlinePanel activeEditLogRedlinePanel;
    private JPanel activeStatutoryDialogPanel;
    private JPanel activeBankingDialogPanel;
    private JPanel activeVaultDialogPanel;
    private JPanel activeWave8DialogPanel;
    private JMenuItem companyVaultMenuItem;
    private JMenuItem exchangeVaultMenuItem;
    private StrictMasterComboBox.SpellingErrorEvent activeSpellingErrorEvent;
    private VoucherEntryPanel.OtherVouchersPickerWidget activeOtherVouchersPickerWidget;
    private BillWiseAllocationDialog activeBillWiseDialog;
    private GodownBatchAllocationDialog activeGodownBatchDialog;
    private CostCentreAllocationDialog activeCostCentreDialog;
    private BankAllocationDialog activeBankAllocationDialog;
    private OpenOrderPickerDialog activeOpenOrderPickerDialog;
    private OrderPrecloseDialog activeOrderPrecloseDialog;
    private ReportBasisOfValuesDialog activeBasisOfValuesDialog;
    private ComparativeColumnDialog activeComparativeColumnDialog;
    private AgeingBucketsDialog activeAgeingBucketsDialog;
    private ReportSwitchTargetDialog activeSwitchTargetDialog;
    private GstComputePreviewDto lastGstPreviewDto;
    private JButton lastInitialFocusedModalButton;
    private JTextField activeReasonInputField;
    private JCheckBox activePostImmediatelyCheckBox;

    private DesktopSessionCoordinator sessionCoordinator;
    private UUID loadedVoucherMastersCompanyId;
    private URI configuredBackendHostOrigin = URI.create("https://localhost:8443");
    private Path workstationConfigFile;
    private Function<URI, DesktopSessionCoordinator> sessionCoordinatorFactory;
    private String activeViewName = VIEW_GATEWAY;
    private String activeMasterRoute = "MASTER:LEDGER";
    private String activeVoucherType = "Journal";
    private boolean voucherDraftDirty;
    private boolean reportDetailedMode;
    private boolean trialBalanceLedgerWiseMode;
    private String lastOpenedTopMenu;
    private String lastCommittedNarration = "";
    private String lastCalculatorResult = "0.00";
    private String lastDiagnosticMessage = "Diagnostic trace ready (zero secrets exposed)";
    private LocalDate activeContextDate = LocalDate.of(2026, 4, 15);
    private LocalDate activeReportFromDate = LocalDate.of(2026, 4, 1);
    private LocalDate activeReportToDate = LocalDate.of(2027, 3, 31);
    private boolean f11GstEnabled = true;
    private boolean f11InventoryIntegrated = true;
    private boolean f11BillWiseEnabled = true;
    private JFrame nativeWindow;

    public MoneyCraftDesktopFrame(
        BrandSwingTheme theme,
        DesktopCommandRegistry commandRegistry,
        PrintAttemptLedger printAttemptLedger,
        ScaleAndBarcodeCaptureManager captureManager
    ) {
        this(
            theme,
            commandRegistry,
            printAttemptLedger,
            captureManager,
            new DesktopPreferencesManager(
                URI.create("https://localhost:8443"),
                Path.of(System.getProperty("java.io.tmpdir"), "mc-desktop-prefs-default"),
                "mc-swing-default-en-gb",
                commandRegistry,
                () -> false
            ),
            new ContextualHelpCatalog(),
            new ContextEpochGuard(),
            null
        );
    }

    public MoneyCraftDesktopFrame(
        BrandSwingTheme theme,
        DesktopCommandRegistry commandRegistry,
        PrintAttemptLedger printAttemptLedger,
        ScaleAndBarcodeCaptureManager captureManager,
        DesktopPreferencesManager preferencesManager,
        ContextualHelpCatalog helpCatalog,
        ContextEpochGuard epochGuard,
        NativeDesktopPlatformAdapter platformAdapter
    ) {
        this.theme = Objects.requireNonNull(theme, "theme must not be null");
        this.commandRegistry = Objects.requireNonNull(commandRegistry, "commandRegistry must not be null");
        this.printAttemptLedger = Objects.requireNonNull(printAttemptLedger, "printAttemptLedger must not be null");
        this.printCoordinator = new DesktopPrintCoordinator(this.printAttemptLedger);
        this.captureManager = Objects.requireNonNull(captureManager, "captureManager must not be null");
        this.preferencesManager = Objects.requireNonNull(preferencesManager, "preferencesManager must not be null");
        this.helpCatalog = Objects.requireNonNull(helpCatalog, "helpCatalog must not be null");
        this.epochGuard = Objects.requireNonNull(epochGuard, "epochGuard must not be null");
        this.platformAdapter = platformAdapter != null
            ? platformAdapter
            : new NativeDesktopPlatformAdapter(
                () -> openHelpForContext("nativeSignIn", "About MoneyCraft"),
                () -> showView(VIEW_PREFERENCES_AND_HELP),
                this::handleWindowReopen,
                () -> !isCurrentEditorDirty()
                    && commandRegistry.inFlightMutationCommandId().isEmpty()
                    && !"request.uncertain".equals(commandRegistry.activeModalContextId().orElse(null))
            );

        theme.applyGlobalDefaults(
            preferencesManager.isEffectiveDarkTheme(),
            preferencesManager.effectiveTextScalePercent()
        );

        this.rootPane = new JRootPane();
        this.cardLayout = new CardLayout();
        this.cardHost = new JPanel(cardLayout);
        this.cardHost.setBackground(BrandSwingTheme.PAPER);

        this.activeViewBadge = new JLabel("Gateway of MoneyCraft");
        this.activeViewBadge.setFont(theme.headingFont(16));
        this.activeViewBadge.setForeground(BrandSwingTheme.INK);

        this.gatewayBreadcrumbLabel = new JLabel(gatewayTree.breadcrumbPath());
        this.gatewayBreadcrumbLabel.setFont(theme.headingFont(14));
        this.gatewayBreadcrumbLabel.setForeground(BrandSwingTheme.FOLD);

        this.statusBannerLabel = new JLabel("Ready");
        this.statusBannerLabel.setFont(theme.bodyFont(13));
        this.statusBannerLabel.setForeground(BrandSwingTheme.INK);

        this.companySearchField = new JTextField(24);
        this.companyTableModel = new DefaultTableModel(
            new String[]{"Code", "Legal Name", "Period", "Last Entry Date", "Currency"},
            0
        ) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        this.companyTable = new JTable(companyTableModel);
        this.companyTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.companyTableSorter = new TableRowSorter<>(companyTableModel);
        this.companyTable.setRowSorter(companyTableSorter);

        this.companyFormHeadingLabel = new JLabel("Create Company — MoneyCraft Master Setup");
        this.companyFormHeadingLabel.setFont(theme.headingFont(15));
        this.companyFormHeadingLabel.setForeground(BrandSwingTheme.INK);
        this.companyFormErrorLabel = new JLabel(" ");
        this.companyFormErrorLabel.setForeground(BrandSwingTheme.ERROR);
        this.companyFormAcceptButton = theme.createStyledActionButton("Accept [Ctrl+A]", StateTokenRole.ACTION_PRIMARY);
        this.createCompanyCodeField = new JTextField("100001", 12);
        this.createCompanyNameField = new JTextField("Raster Enterprise Pvt. Ltd.", 28);
        this.createCompanyMailingNameField = new JTextField("Raster Enterprise Pvt. Ltd.", 28);
        this.createCompanyAddressField = new JTextField("Corporate Office", 32);
        this.createCompanyCountryField = new JTextField("IN", 8);
        this.createCompanyStateField = new JTextField("29-Karnataka", 18);
        this.createCompanyStateComboBox = new JComboBox<>(IndianGstStates.displayOptions());
        this.createCompanyStateComboBox.setSelectedItem(IndianGstStates.displayOptionForCode("29"));
        this.createCompanyStateComboBox.addActionListener(e -> {
            if (!syncingStateCombo) {
                Object sel = createCompanyStateComboBox.getSelectedItem();
                if (sel != null) {
                    syncingStateCombo = true;
                    createCompanyStateField.setText(sel.toString());
                    syncingStateCombo = false;
                }
            }
        });
        this.createCompanyPincodeField = new JTextField("560001", 10);
        this.createCompanyTelephoneField = new JTextField("", 16);
        this.createCompanyEmailField = new JTextField("", 24);
        this.createCompanyWebsiteField = new JTextField("", 24);
        this.createCompanyPanField = new JTextField("", 14);
        this.createCompanyTanField = new JTextField("", 12);
        this.createCompanyTanField.setFont(theme.identifierMonoFont(12));
        this.createCompanyCinField = new JTextField("", 22);
        this.createCompanyFyFromField = new JTextField("2026-04-01", 12);
        this.createCompanyBooksFromField = new JTextField("2026-04-01", 12);
        this.f11ErrorLabel.setForeground(BrandSwingTheme.ERROR);
        this.f12ErrorLabel.setForeground(BrandSwingTheme.ERROR);
        this.f11GstinField.setFont(theme.identifierMonoFont(12));
        this.f11EWayBillThresholdField.setFont(theme.amountFont(13));

        this.activeVoucherTypeLabel = new JLabel("Journal [F7]");
        this.activeVoucherTypeLabel.setFont(theme.headingFont(15));
        this.activeVoucherModeLabel = new JLabel("Mode: ITEM_INVOICE");

        this.voucherNumberField = new JTextField("VCH-0001", 14);
        this.voucherNumberField.setFont(theme.identifierMonoFont(13));
        this.voucherLedgerCombo = new StrictMasterComboBox(theme, "Ledger Accounts", true);
        this.voucherLedgerCombo.setAllowBlankWhenUnpopulated(true);
        this.voucherLedgerCombo.setOnInlineCreateRequested(seed -> openInlineMasterModal(
            SecondaryMasterModalPanel.MasterKind.LEDGER,
            false,
            null,
            seed == null || seed.isBlank() ? "Inline Secondary Ledger" : seed,
            saved -> voucherLedgerCombo.addOrUpdateAndSelect(saved.toOption())
        ));
        this.voucherLedgerCombo.setOnInlineAlterRequested(opt -> openInlineMasterModal(
            SecondaryMasterModalPanel.MasterKind.LEDGER,
            true,
            opt.id(),
            opt.name(),
            saved -> voucherLedgerCombo.updateOptionInPlace(saved.id(), saved.name(), saved.aliasOrCode(), saved.badge())
        ));
        this.voucherLedgerCombo.setOnSpellingError(this::openSpellingErrorModal);
        this.voucherLedgerField = this.voucherLedgerCombo.editorField();
        this.voucherDebitField = new JTextField("0.00", 12);
        this.voucherDebitField.setFont(theme.amountFont(14));
        this.voucherCreditField = new JTextField("0.00", 12);
        this.voucherCreditField.setFont(theme.amountFont(14));
        this.voucherNarrationField = new JTextField(28);
        this.barcodeCaptureField = new JTextField(18);
        this.barcodeCaptureField.setFont(theme.identifierMonoFont(13));
        this.barcodeCaptureField.putClientProperty(DesktopCommandRegistry.DESIGNATED_CAPTURE_CLIENT_PROP, Boolean.TRUE);
        this.scaleWeightStatusLabel = new JLabel("Scale: No reading captured");

        this.dayBookTableModel = new DefaultTableModel(
            new String[]{"Date", "Particulars", "Vch Type", "Vch No", "Debit", "Credit", "Status"},
            0
        );

        this.trialBalanceTableModel = new DefaultTableModel(
            new String[]{"Account", "Opening Dr", "Opening Cr", "Closing Dr", "Closing Cr"},
            0
        );
        this.trialBalanceEmptyStateLabel = new JLabel("No matching records");
        this.trialBalanceEmptyStateLabel.setIcon(null);
        this.trialBalanceEmptyStateLabel.setFont(theme.bodyFont(14));
        this.trialBalanceEmptyStateLabel.setForeground(BrandSwingTheme.INK);
        this.trialBalanceSummaryLabel = new JLabel("Trial Balance | Opening / Transactions / Closing | Exact BigDecimal");
        this.trialBalanceSummaryLabel.setFont(theme.bodyFont(12));
        this.trialBalanceSummaryLabel.setForeground(BrandSwingTheme.FOLD);
        this.trialBalanceDrillLabel = new JLabel("Path: Trial Balance (Root)");
        this.trialBalanceDrillLabel.setFont(theme.bodyFont(12));
        this.trialBalanceDrillLabel.setForeground(BrandSwingTheme.INK);
        this.reportDetailModeBadge = new JLabel("Condensed");
        this.activeReportRouteLabel = new JLabel("Report: Trial Balance");
        this.activeMasterRouteLabel = new JLabel("Master: MASTER:LEDGER");
        this.mastersTableModel = new DefaultTableModel(
            new String[]{"Code / Symbol", "Name", "Parent / Group", "Opening / Rate", "Statutory / HSN / GSTIN"},
            0
        );
        this.reportsExplorerTableModel = new DefaultTableModel(
            new String[]{"Particulars", "Reference / Code", "Date / Period", "Debit / Inward (\u20B9)", "Credit / Outward (\u20B9)", "Closing / Net (\u20B9)"},
            0
        );
        this.voucherLinesTableModel = new DefaultTableModel(
            new String[]{"Side / Mode", "Ledger / Stock Item", "Godown / Batch", "Qty", "Rate (\u20B9)", "Debit (\u20B9)", "Credit (\u20B9)"},
            0
        );
        seedDefaultMastersAndVoucherLines();

        this.printLedgerTableModel = new DefaultTableModel(
            new String[]{"Attempt ID", "Document", "Profile", "State", "Evidence", "Reprint"},
            0
        );
        this.wedgeScannerToggle = new JCheckBox("Unframed Keyboard-Wedge Scanner Active (Suppress Action Letters)");
        this.wedgeScannerToggle.setBackground(BrandSwingTheme.PAPER);
        this.wedgeScannerToggle.setForeground(BrandSwingTheme.INK);
        this.wedgeScannerToggle.setFont(theme.bodyFont(13));
        this.wedgeScannerToggle.addActionListener(e ->
            commandRegistry.setUnframedWedgeScannerActive(wedgeScannerToggle.isSelected())
        );

        this.backendApiSchemeBox = new JComboBox<>(new String[]{"https", "http"});
        this.backendApiSchemeBox.setSelectedItem("https");
        this.backendApiHostField = new JTextField("localhost", 18);
        this.backendApiHostField.setFont(theme.identifierMonoFont(13));
        this.backendApiPortField = new JTextField("8443", 8);
        this.backendApiPortField.setFont(theme.identifierMonoFont(13));
        this.backendApiEndpointBadge = new JLabel("API: https://localhost:8443/api/v1");
        this.backendApiEndpointBadge.setFont(theme.identifierMonoFont(12));
        this.backendApiEndpointBadge.setForeground(BrandSwingTheme.FOLD);

        this.gatewayItemsPanel = new JPanel(new GridLayout(0, 1, 6, 6));
        this.gatewayItemsPanel.setBackground(BrandSwingTheme.WHITE);
        this.gatewayPanel = buildGatewayPanel();
        this.companySelectorPanel = buildCompanySelectorPanel();
        this.companyCreatePanel = buildCompanyCreatePanel();
        this.mastersPanel = buildMastersPanel();
        this.voucherEntryPanel = buildVoucherEntryPanel();
        this.dayBookPanel = buildDayBookPanel();
        this.trialBalancePanel = buildTrialBalancePanel();
        this.reportsExplorerPanel = buildReportsExplorerPanel();
        this.preferencesPanel = buildPreferencesAndHelpPanel();
        this.deviceConsolePanel = buildDeviceConsolePanel();

        this.modalOverlayPanel = new JPanel(new BorderLayout());
        this.modalOverlayPanel.setVisible(false);
        this.modalOverlayPanel.setBackground(BrandSwingTheme.WHITE);
        this.modalOverlayPanel.setBorder(BorderFactory.createLineBorder(BrandSwingTheme.INK, 2));

        this.helpOverlayTitleLabel = new JLabel();
        this.helpOverlayTitleLabel.setFont(theme.headingFont(14));
        this.helpOverlayBodyLabel = new JLabel();
        this.helpOverlayBodyLabel.setFont(theme.bodyFont(13));
        this.helpOverlayPanel = buildHelpOverlayPanel();

        cardHost.add(gatewayPanel, VIEW_GATEWAY);
        cardHost.add(companySelectorPanel, VIEW_COMPANY_SELECTOR);
        cardHost.add(companyCreatePanel, VIEW_COMPANY_CREATE);
        cardHost.add(mastersPanel, VIEW_MASTERS);
        cardHost.add(voucherEntryPanel, VIEW_VOUCHER_ENTRY);
        cardHost.add(dayBookPanel, VIEW_DAY_BOOK);
        cardHost.add(trialBalancePanel, VIEW_TRIAL_BALANCE);
        cardHost.add(reportsExplorerPanel, VIEW_REPORTS_EXPLORER);
        cardHost.add(preferencesPanel, VIEW_PREFERENCES_AND_HELP);
        cardHost.add(deviceConsolePanel, VIEW_DEVICE_CONSOLE);

        this.topMenuBar = buildTopMenuBar();
        rootPane.setJMenuBar(topMenuBar);

        this.quarantineBannerLabel = new JLabel(
            "SYSTEM QUARANTINED — Write Operations Disabled (Read-Only Forensic Audit Active)"
        );
        this.quarantineBannerLabel.setFont(theme.headingFont(13));
        this.quarantineBannerLabel.setForeground(Color.WHITE);
        JButton quarantineInspectBtn = theme.createStyledActionButton(
            "Inspect Forensic Audit & Recover",
            StateTokenRole.ACTION_SECONDARY
        );
        quarantineInspectBtn.addActionListener(e -> {
            reportsExplorerPanel.activateRoute("AUDIT:HASH_CHAIN", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
        });
        this.quarantineBannerPanel = new JPanel(new BorderLayout(8, 0));
        this.quarantineBannerPanel.setBackground(BrandSwingTheme.ERROR);
        this.quarantineBannerPanel.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        this.quarantineBannerPanel.add(quarantineBannerLabel, BorderLayout.CENTER);
        this.quarantineBannerPanel.add(quarantineInspectBtn, BorderLayout.EAST);
        this.quarantineBannerPanel.setVisible(false);

        JPanel northHeaderStack = new JPanel();
        northHeaderStack.setLayout(new BoxLayout(northHeaderStack, BoxLayout.Y_AXIS));
        northHeaderStack.setBackground(BrandSwingTheme.PAPER);
        northHeaderStack.add(buildTopHeader());
        northHeaderStack.add(quarantineBannerPanel);

        this.shellContentPanel = new JPanel(new BorderLayout(8, 8));
        shellContentPanel.setBackground(BrandSwingTheme.PAPER);
        shellContentPanel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        shellContentPanel.add(northHeaderStack, BorderLayout.NORTH);
        shellContentPanel.add(cardHost, BorderLayout.CENTER);
        shellContentPanel.add(buildRightFunctionRail(), BorderLayout.EAST);
        shellContentPanel.add(buildStatusFooter(), BorderLayout.SOUTH);

        JPanel rightOverlays = new JPanel(new BorderLayout(4, 4));
        rightOverlays.setOpaque(false);
        rightOverlays.add(helpOverlayPanel, BorderLayout.NORTH);
        rightOverlays.add(modalOverlayPanel, BorderLayout.CENTER);

        rootPane.getContentPane().setLayout(new BorderLayout());
        rootPane.getContentPane().add(shellContentPanel, BorderLayout.CENTER);
        rootPane.getContentPane().add(rightOverlays, BorderLayout.EAST);

        rebuildGatewayMenuButtons();
        bindAllShellAndWorkflowShortcuts(shellContentPanel);
        refreshThemeAndScale();
        showView(VIEW_GATEWAY);
    }

    public JRootPane rootPane() {
        return rootPane;
    }

    public DesktopCommandRegistry commandRegistry() {
        return commandRegistry;
    }

    public JMenuBar topMenuBar() {
        return topMenuBar;
    }

    public String activeViewName() {
        return activeViewName;
    }

    public GatewayCascadeTree gatewayTree() {
        return gatewayTree;
    }

    public String gatewayBreadcrumbText() {
        return gatewayBreadcrumbLabel.getText();
    }

    public ContextEpochGuard epochGuard() {
        return epochGuard;
    }

    public DesktopPreferencesManager preferencesManager() {
        return preferencesManager;
    }

    public ContextualHelpCatalog helpCatalog() {
        return helpCatalog;
    }

    public NativeDesktopPlatformAdapter platformAdapter() {
        return platformAdapter;
    }

    public JPanel gatewayPanel() {
        return gatewayPanel;
    }

    public JPanel companySelectorPanel() {
        return companySelectorPanel;
    }

    public VoucherEntryPanel voucherEntryPanel() {
        return voucherEntryPanel;
    }

    public DayBookPanel dayBookPanel() {
        return dayBookPanel;
    }

    public VoucherEntryPanel.OtherVouchersPickerWidget activeOtherVouchersPickerWidget() {
        return activeOtherVouchersPickerWidget;
    }

    public BillWiseAllocationDialog activeBillWiseDialog() {
        return activeBillWiseDialog;
    }

    public GodownBatchAllocationDialog activeGodownBatchDialog() {
        return activeGodownBatchDialog;
    }

    public CostCentreAllocationDialog activeCostCentreDialog() {
        return activeCostCentreDialog;
    }

    public BankAllocationDialog activeBankAllocationDialog() {
        return activeBankAllocationDialog;
    }

    public GstComputePreviewDto lastGstPreviewDto() {
        return lastGstPreviewDto;
    }

    public JButton lastInitialFocusedModalButton() {
        return lastInitialFocusedModalButton;
    }

    public JTextField activeReasonInputField() {
        return activeReasonInputField;
    }

    public JCheckBox activePostImmediatelyCheckBox() {
        return activePostImmediatelyCheckBox;
    }

    public JPanel trialBalancePanel() {
        return trialBalancePanel;
    }

    public JPanel deviceConsolePanel() {
        return deviceConsolePanel;
    }

    public MastersWorkbenchPanel mastersWorkbenchPanel() {
        return mastersPanel;
    }

    public ReportsWorkbenchPanel reportsWorkbenchPanel() {
        return reportsExplorerPanel;
    }

    public JTextField companySearchField() {
        return companySearchField;
    }

    public JTextField voucherNumberField() {
        return voucherNumberField;
    }

    public JTextField voucherLedgerField() {
        return voucherLedgerField;
    }

    public StrictMasterComboBox voucherLedgerComboBox() {
        return voucherLedgerCombo;
    }

    public SecondaryMasterModalPanel activeSecondaryMasterPanel() {
        return activeSecondaryMasterPanel;
    }

    public EditLogRedlinePanel activeEditLogRedlinePanel() {
        return activeEditLogRedlinePanel;
    }

    public boolean isCurrentEditorDirty() {
        return (voucherDraftDirty && VIEW_VOUCHER_ENTRY.equals(activeViewName))
            || (VIEW_MASTERS.equals(activeViewName) && mastersPanel != null && mastersPanel.isFormDirty());
    }

    public JTextField voucherDebitField() {
        return voucherDebitField;
    }

    public JTextField voucherCreditField() {
        return voucherCreditField;
    }

    public JTextField voucherNarrationField() {
        return voucherNarrationField;
    }

    public JTextField barcodeCaptureField() {
        return barcodeCaptureField;
    }

    public JLabel trialBalanceEmptyStateLabel() {
        return trialBalanceEmptyStateLabel;
    }

    public JLabel statusBannerLabel() {
        return statusBannerLabel;
    }

    public String activeVoucherType() {
        return voucherEntryPanel != null ? voucherEntryPanel.activeVoucherTypeName() : activeVoucherType;
    }

    public String activeVoucherMode() {
        return voucherEntryPanel != null ? voucherEntryPanel.activeMode() : VoucherEntryPanel.MODE_ITEM_INVOICE;
    }

    public boolean isOptionalVoucherFlag() {
        return voucherEntryPanel != null && voucherEntryPanel.isOptionalFlag();
    }

    public boolean isPostDatedVoucherFlag() {
        return voucherEntryPanel != null && voucherEntryPanel.isPostDatedFlag();
    }

    public boolean isVoucherDraftDirty() {
        return voucherDraftDirty;
    }

    public void setVoucherDraftDirty(boolean dirty) {
        this.voucherDraftDirty = dirty;
    }

    public boolean isReportDetailedMode() {
        return reportDetailedMode;
    }

    public int comparativeColumnCount() {
        if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
            return 1 + trialBalanceComparativeColumns.size();
        }
        if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && reportsExplorerPanel != null
            && reportsExplorerPanel.isAnalyticalReportRouteActive()) {
            return 1 + reportsExplorerPanel.comparativeColumns().size();
        }
        return 1;
    }

    public DesktopPrintCoordinator printCoordinator() {
        return printCoordinator;
    }

    public JTable trialBalanceTable() {
        return trialBalanceTable;
    }

    public JLabel trialBalanceSummaryLabel() {
        return trialBalanceSummaryLabel;
    }

    public JLabel trialBalanceDrillLabel() {
        return trialBalanceDrillLabel;
    }

    public ReportBasisOfValuesDialog.BasisConfig trialBalanceBasisConfig() {
        return trialBalanceBasisConfig;
    }

    public List<ComparativeColumnDialog.ColumnSpec> trialBalanceComparativeColumns() {
        return List.copyOf(trialBalanceComparativeColumns);
    }

    public Set<String> trialBalanceExplodedRowKeys() {
        return Set.copyOf(tbExplodedRowKeys);
    }

    public Set<String> trialBalanceSelectedRowKeys() {
        return Set.copyOf(tbSelectedRowKeys);
    }

    public int trialBalanceHiddenRowCount() {
        int count = 0;
        for (Set<String> batch : tbHiddenRowBatches) {
            count += batch.size();
        }
        return count;
    }

    public int trialBalanceDrillStackDepth() {
        return tbDrillStack.size();
    }

    public AgeingBucketsDialog activeAgeingBucketsDialog() {
        return activeAgeingBucketsDialog;
    }

    public ReportSwitchTargetDialog activeSwitchTargetDialog() {
        return activeSwitchTargetDialog;
    }

    public FinancialReportDtos.PrintConfigDto cachedPrintConfig() {
        return cachedPrintConfig;
    }

    public String cachedPrintConfigEtag() {
        return cachedPrintConfigEtag;
    }

    public JComboBox<String> printConfigPaperBox() {
        return printConfigPaperBox;
    }

    public JComboBox<String> printConfigOrientBox() {
        return printConfigOrientBox;
    }

    public JTextField printConfigCopiesField() {
        return printConfigCopiesField;
    }

    public JTextField printConfigInvoiceTitleField() {
        return printConfigInvoiceTitleField;
    }

    public JTextField printConfigPoTitleField() {
        return printConfigPoTitleField;
    }

    public JTextField printConfigAccentField() {
        return printConfigAccentField;
    }

    public JTextField printConfigWatermarkField() {
        return printConfigWatermarkField;
    }

    public JTextField printConfigLogoField() {
        return printConfigLogoField;
    }

    public JTextField printConfigBankOverrideField() {
        return printConfigBankOverrideField;
    }

    public JTextField printConfigTermsField() {
        return printConfigTermsField;
    }

    public JTextField printConfigFooterField() {
        return printConfigFooterField;
    }

    public boolean isPrintConfigLoadedFromServer() {
        return printConfigLoadedFromServer;
    }

    public JComboBox<DesktopPrintCoordinator.OutputProfileKind> deviceProfileComboBox() {
        return deviceProfileComboBox;
    }

    public JComboBox<String> devicePrinterComboBox() {
        return devicePrinterComboBox;
    }

    public JTable devicePrintLedgerTable() {
        return devicePrintLedgerTable;
    }

    public OpenOrderPickerDialog activeOpenOrderPickerDialog() {
        return activeOpenOrderPickerDialog;
    }

    public OrderPrecloseDialog activeOrderPrecloseDialog() {
        return activeOrderPrecloseDialog;
    }

    public ReportBasisOfValuesDialog activeBasisOfValuesDialog() {
        return activeBasisOfValuesDialog;
    }

    public ComparativeColumnDialog activeComparativeColumnDialog() {
        return activeComparativeColumnDialog;
    }

    public String lastOpenedTopMenu() {
        return lastOpenedTopMenu;
    }

    public String activeReportRoute() {
        return activeReportRouteLabel.getText();
    }

    public int dayBookVisibleRowCount() {
        return dayBookTableModel.getRowCount();
    }

    public String dayBookRowStatus(int row) {
        return String.valueOf(dayBookTableModel.getValueAt(row, 6));
    }

    public Set<Integer> selectedDayBookRowIndices() {
        return dayBookPanel != null ? dayBookPanel.selectedRowIndices() : Set.of();
    }

    public boolean isF11GstEnabled() {
        return f11GstEnabled;
    }

    public List<JButton> currentModalButtons() {
        return List.copyOf(currentModalButtons);
    }

    public ScaleAndBarcodeCaptureManager captureManager() {
        return captureManager;
    }

    public Optional<DesktopSessionCoordinator> sessionCoordinator() {
        return Optional.ofNullable(sessionCoordinator);
    }

    public void attachSessionCoordinator(DesktopSessionCoordinator coordinator) {
        this.sessionCoordinator = coordinator;
        invalidateVoucherMastersCache();
        if (coordinator != null) {
            coordinator.setSuperAdminListener(isSa -> {
                if (SwingUtilities.isEventDispatchThread()) {
                    applySuperAdminUiVisibility(Boolean.TRUE.equals(isSa));
                } else {
                    SwingUtilities.invokeLater(() -> applySuperAdminUiVisibility(Boolean.TRUE.equals(isSa)));
                }
            });
            applySuperAdminUiVisibility(coordinator.isSuperAdmin());
        } else {
            applySuperAdminUiVisibility(false);
        }
        if (coordinator != null && coordinator.apiClient() != null) {
            DesktopApiClient api = coordinator.apiClient();
            syncBackendApiFieldsFromOrigin(api.config().baseApiUri());
            api.setQuarantineListener(ex -> updateSystemQuarantineState(
                true,
                ex != null && ex.detail() != null ? ex.detail() : "503 MC-SYSTEM-QUARANTINED",
                null
            ));
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getSystemStatus(),
                (SystemStatusDto status) -> {
                    if (status != null && "QUARANTINED".equalsIgnoreCase(status.securityState())) {
                        updateSystemQuarantineState(
                            true,
                            status.quarantineReason() != null ? status.quarantineReason() : "Authority securityState=QUARANTINED",
                            null
                        );
                    }
                },
                err -> { },
                null
            );
        }
    }

    public void updateSystemQuarantineState(boolean quarantined, String reason, Long failureSequenceNo) {
        this.systemQuarantined = quarantined;
        if (quarantined) {
            String seqSuffix = failureSequenceNo != null ? " (Failure at seq #" + failureSequenceNo + ")" : "";
            String reasonSuffix = reason != null && !reason.isBlank() ? " — " + reason : "";
            quarantineBannerLabel.setText(
                "\u26A0 SYSTEM QUARANTINED — Read-Only Forensic Mode" + seqSuffix + reasonSuffix
            );
            quarantineBannerPanel.setVisible(true);
            companyFormAcceptButton.setEnabled(false);
        } else {
            quarantineBannerPanel.setVisible(false);
            companyFormAcceptButton.setEnabled(true);
        }
        if (reportsExplorerPanel != null) {
            reportsExplorerPanel.setSystemQuarantined(quarantined);
        }
        quarantineBannerPanel.revalidate();
        quarantineBannerPanel.repaint();
    }

    public boolean isSystemQuarantined() {
        return systemQuarantined;
    }

    public JPanel quarantineBannerPanel() {
        return quarantineBannerPanel;
    }

    public JLabel quarantineBannerLabel() {
        return quarantineBannerLabel;
    }

    public void invalidateVoucherMastersCache() {
        this.loadedVoucherMastersCompanyId = null;
    }

    public URI configuredBackendHostOrigin() {
        return configuredBackendHostOrigin;
    }

    public URI configuredBackendApiBaseUri() {
        String base = configuredBackendHostOrigin.toString();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return URI.create(base + "/api/v1");
    }

    public JComboBox<String> backendApiSchemeBox() {
        return backendApiSchemeBox;
    }

    public JTextField backendApiHostField() {
        return backendApiHostField;
    }

    public JTextField backendApiPortField() {
        return backendApiPortField;
    }

    public JLabel backendApiEndpointBadge() {
        return backendApiEndpointBadge;
    }

    public void bindWorkstationHostConfiguration(
        URI initialHostOrigin,
        Path propertiesFile,
        Function<URI, DesktopSessionCoordinator> coordinatorFactory
    ) {
        this.workstationConfigFile = propertiesFile;
        this.sessionCoordinatorFactory = coordinatorFactory;
        if (initialHostOrigin != null) {
            syncBackendApiFieldsFromOrigin(initialHostOrigin);
        }
    }

    public URI applyBackendApiHostAndPort(String schemeRaw, String hostOrIp, int port) {
        URI newOrigin = MoneyCraftDesktopMain.composeHostOriginUri(
            schemeRaw,
            hostOrIp,
            String.valueOf(port)
        );
        boolean isLoopbackHttp = "http".equalsIgnoreCase(newOrigin.getScheme());
        // Validate against DesktopClientConfig SWG-001 & SWG-002 transport rules
        if (isLoopbackHttp) {
            DesktopClientConfig.loopbackTestConfig(newOrigin);
        } else {
            DesktopClientConfig.httpsDefault(newOrigin);
        }

        syncBackendApiFieldsFromOrigin(newOrigin);

        if (workstationConfigFile != null) {
            Properties existing = MoneyCraftDesktopMain.loadWorkstationProperties(workstationConfigFile);
            MoneyCraftDesktopMain.saveWorkstationHostProperties(workstationConfigFile, newOrigin, existing);
        }

        if (sessionCoordinatorFactory != null) {
            DesktopSessionCoordinator previous = this.sessionCoordinator;
            this.sessionCoordinator = sessionCoordinatorFactory.apply(newOrigin);
            if (previous != null) {
                previous.close();
            }
        } else if (this.sessionCoordinator != null) {
            DesktopSessionCoordinator previous = this.sessionCoordinator;
            this.sessionCoordinator = MoneyCraftDesktopMain.rebuildSessionCoordinatorForHost(
                newOrigin,
                workstationConfigFile != null
                    ? MoneyCraftDesktopMain.loadWorkstationProperties(workstationConfigFile)
                    : new Properties(),
                preferencesManager,
                commandRegistry,
                epochGuard
            );
            previous.close();
        }

        statusBannerLabel.setText("Backend API configured: " + configuredBackendApiBaseUri());
        return configuredBackendApiBaseUri();
    }

    public URI applyBackendApiFromFields() {
        String selectedScheme = String.valueOf(backendApiSchemeBox.getSelectedItem());
        String hostText = backendApiHostField.getText();
        String portText = backendApiPortField.getText() == null ? "" : backendApiPortField.getText().trim();
        int port;
        try {
            port = Integer.parseInt(portText);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Backend API port must be a valid integer between 1 and 65535: " + portText, ex);
        }
        return applyBackendApiHostAndPort(selectedScheme, hostText, port);
    }

    private void syncBackendApiFieldsFromOrigin(URI origin) {
        if (origin == null) {
            return;
        }
        URI normalized = EnrolledHostTrustManager.normalizeBaseUriPreservingContextPath(origin);
        String scheme = normalized.getScheme() != null ? normalized.getScheme().toLowerCase(Locale.ROOT) : "https";
        String host = normalized.getHost() != null ? normalized.getHost().replace("[", "").replace("]", "") : "localhost";
        int port = normalized.getPort() > 0 ? normalized.getPort() : ("http".equals(scheme) ? 80 : 443);
        String formattedHost = host.contains(":") ? "[" + host + "]" : host;
        String contextPath = normalized.getPath() == null ? "" : normalized.getPath();
        if (contextPath.endsWith("/api/v1")) {
            contextPath = contextPath.substring(0, contextPath.length() - "/api/v1".length());
        }
        while (contextPath.endsWith("/")) {
            contextPath = contextPath.substring(0, contextPath.length() - 1);
        }
        this.configuredBackendHostOrigin = URI.create(scheme + "://" + formattedHost + ":" + port + contextPath);
        this.backendApiSchemeBox.setSelectedItem(scheme);
        this.backendApiHostField.setText(host);
        this.backendApiPortField.setText(String.valueOf(port));
        this.backendApiEndpointBadge.setText("API: " + configuredBackendApiBaseUri());
    }

    public String activeMasterRoute() {
        return activeMasterRoute;
    }

    public DefaultTableModel mastersTableModel() {
        return mastersTableModel;
    }

    public DefaultTableModel reportsExplorerTableModel() {
        return reportsExplorerTableModel;
    }

    public DefaultTableModel voucherLinesTableModel() {
        return voucherLinesTableModel;
    }

    public DefaultTableModel trialBalanceTableModel() {
        return trialBalanceTableModel;
    }

    public DefaultTableModel dayBookTableModel() {
        return dayBookTableModel;
    }

    public DefaultTableModel companyTableModel() {
        return companyTableModel;
    }

    public boolean isTrialBalanceLedgerWiseMode() {
        return trialBalanceLedgerWiseMode;
    }

    public void toggleTrialBalanceLedgerWiseView() {
        this.trialBalanceLedgerWiseMode = !trialBalanceLedgerWiseMode;
        statusBannerLabel.setText(
            trialBalanceLedgerWiseMode ? "Trial Balance: Ledger-wise [F5]" : "Trial Balance: Group-wise [F5]"
        );
    }

    public String lastCalculatorResult() {
        return lastCalculatorResult;
    }

    public LocalDate activeContextDate() {
        return activeContextDate;
    }

    public LocalDate activeReportFromDate() {
        return activeReportFromDate;
    }

    public LocalDate activeReportToDate() {
        return activeReportToDate;
    }

    /**
     * Evaluates a commercial calculator expression (including multi-operator precedence {@code *},
     * {@code /}, {@code +}, {@code -} and nested parentheses {@code (...)}) using exact
     * {@link BigDecimal} arithmetic (zero IEEE-754 float/double math).
     */
    public BigDecimal evaluateCalculatorExpression(String expression) {
        if (expression == null || expression.isBlank()) {
            this.lastCalculatorResult = "0.00";
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        String cleaned = expression.replace(",", "").replace("\u20B9", "").trim();
        BigDecimal result = new ExactDecimalExpressionParser(cleaned).parse();
        BigDecimal scaled = result.setScale(2, RoundingMode.HALF_UP);
        this.lastCalculatorResult = scaled.toPlainString();
        statusBannerLabel.setText("Calculator [Alt+N]: " + expression + " = \u20B9 " + lastCalculatorResult);
        return scaled;
    }

    /**
     * Handles OS window close and Dock reopen lifecycle under locked or unlocked secret vaults
     * (S-02, S-06, AT-ITER110-023/025).
     */
    public boolean handleWindowCloseRequest() {
        if (isCurrentEditorDirty()) {
            openEditorDirtyModalWithAction(() -> {
                if (platformAdapter.requestWindowClose()) {
                    finalizePermittedWindowClose();
                }
            });
            return false;
        }
        boolean closed = platformAdapter.requestWindowClose();
        if (closed) {
            finalizePermittedWindowClose();
        }
        return closed;
    }

    private void finalizePermittedWindowClose() {
        if (sessionCoordinator != null) {
            sessionCoordinator.onWindowClosed(platformAdapter.isApplicationTerminated());
        }
        if (platformAdapter.isApplicationTerminated()) {
            unregisterPhysicalKeyboardDispatcher();
            if (nativeWindow != null) {
                nativeWindow.dispose();
            }
            showView(VIEW_COMPANY_SELECTOR);
        } else if (nativeWindow != null) {
            nativeWindow.setVisible(false);
        }
    }

    public void handleWindowReopen() {
        if (sessionCoordinator != null && !sessionCoordinator.onWindowReopened()) {
            invalidateVoucherMastersCache();
            statusBannerLabel.setText("Session expired (OS vault locked — interactive browser sign-in required)");
            showView(VIEW_COMPANY_SELECTOR);
            if (nativeWindow != null) {
                nativeWindow.setVisible(true);
                nativeWindow.toFront();
            }
            return;
        }
        showView(activeViewName);
        if (nativeWindow != null) {
            nativeWindow.setVisible(true);
            nativeWindow.toFront();
        }
    }

    public void refreshThemeAndScale() {
        boolean dark = preferencesManager.isEffectiveDarkTheme();
        BigDecimal scale = preferencesManager.effectiveTextScalePercent();
        theme.applyThemeRecursively(rootPane, dark, scale);
        if (nativeWindow != null) {
            theme.applyThemeRecursively(nativeWindow, dark, scale);
        }
        commandRegistry.refreshAfterLookAndFeelChange();
        syncPreferencesPanelWidgets();
    }

    private void syncPreferencesPanelWidgets() {
        if (preferencesAppearanceBox != null) {
            AppearanceMode eff = preferencesManager.effectiveAppearanceChoice();
            if (!Objects.equals(preferencesAppearanceBox.getSelectedItem(), eff)) {
                preferencesAppearanceBox.setSelectedItem(eff);
            }
        }
        if (preferencesScaleBox != null) {
            String effScale = preferencesManager.effectiveTextScalePercent().stripTrailingZeros().toPlainString();
            if (!Objects.equals(preferencesScaleBox.getSelectedItem(), effScale)) {
                preferencesScaleBox.setSelectedItem(effScale);
            }
        }
        if (preferencesMaskingStatusLabel != null) {
            preferencesMaskingStatusLabel.setText(
                preferencesManager.isLocalAppearanceMaskingAccount()
                    ? "This desktop overrides My account"
                    : "Following My account defaults"
            );
        }
        if (preferencesStatusLabel != null) {
            preferencesStatusLabel.setText(preferencesManager.statusBanner());
        }
    }

    /**
     * Enters Windows-style startup flow: opens directly on Select Company when no company is open (UM-110-03).
     */
    public void enterWindowsStartupFlow() {
        if (epochGuard.activeCompanyId() == null) {
            showView(VIEW_COMPANY_SELECTOR);
        } else {
            showView(VIEW_GATEWAY);
        }
    }

    public void openCreateCompanyView() {
        this.companyFormAlterMode = false;
        this.companyBeingAltered = null;
        this.companyFormHeadingLabel.setText("Create Company — MoneyCraft Master Setup");
        this.companyFormAcceptButton.setText("Accept [Ctrl+A]");
        this.companyFormErrorLabel.setText(" ");
        this.createCompanyTanField.setText("");
        showView(VIEW_COMPANY_CREATE);
    }

    public void openAlterCompanyView() {
        CompanyDto target = resolveSelectedOrActiveCompany().orElse(null);
        if (target == null) {
            statusBannerLabel.setText("Select a company first before altering.");
            showView(VIEW_COMPANY_SELECTOR);
            return;
        }
        openAlterCompanyView(target);
    }

    public void openAlterCompanyView(CompanyDto target) {
        Objects.requireNonNull(target, "target company must not be null");
        this.companyFormAlterMode = true;
        this.companyBeingAltered = target;
        this.companyFormHeadingLabel.setText("Alter Company — " + target.legalName() + " [" + target.code() + "]");
        this.companyFormAcceptButton.setText("Save Alteration [Ctrl+A]");
        this.companyFormErrorLabel.setText(" ");
        hydrateCompanyFormFields(target);
        showView(VIEW_COMPANY_ALTER);
        if (sessionCoordinator != null && target.id() != null) {
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                sessionCoordinator.apiClient().getCompany(target.id()),
                resp -> {
                    if (resp != null && resp.body() != null) {
                        this.companyBeingAltered = resp.body();
                        hydrateCompanyFormFields(resp.body());
                        if (target.id().equals(epochGuard.activeCompanyId())) {
                            sessionCoordinator.selectCompany(resp.body(), resp.etag());
                        }
                    }
                },
                err -> companyFormErrorLabel.setText("Failed loading latest company record: " + extractErrorMessage(err)),
                null
            );
        }
    }

    private void hydrateCompanyFormFields(CompanyDto dto) {
        createCompanyCodeField.setText(nonNull(dto.code()));
        createCompanyNameField.setText(nonNull(dto.legalName()));
        createCompanyMailingNameField.setText(
            dto.mailingName() != null && !dto.mailingName().isBlank() ? dto.mailingName() : nonNull(dto.legalName())
        );
        createCompanyAddressField.setText(nonNull(dto.addressLines()));
        createCompanyCountryField.setText(
            dto.countryCode() != null && !dto.countryCode().isBlank() ? dto.countryCode() : "IN"
        );
        String stateOpt = IndianGstStates.displayOptionForCode(dto.stateCode());
        syncingStateCombo = true;
        createCompanyStateField.setText(stateOpt);
        createCompanyStateComboBox.setSelectedItem(stateOpt);
        syncingStateCombo = false;
        createCompanyPincodeField.setText(nonNull(dto.pinCode()));
        createCompanyTelephoneField.setText(nonNull(dto.telephone()));
        createCompanyEmailField.setText(nonNull(dto.email()));
        createCompanyWebsiteField.setText(nonNull(dto.website()));
        createCompanyPanField.setText(nonNull(dto.panMasked()));
        createCompanyTanField.setText(nonNull(dto.tan()));
        createCompanyCinField.setText(nonNull(dto.cin()));
        createCompanyFyFromField.setText(
            dto.financialYearFrom() != null ? dto.financialYearFrom().toString() : "2026-04-01"
        );
        createCompanyBooksFromField.setText(
            dto.booksBeginningFrom() != null ? dto.booksBeginningFrom().toString() : "2026-04-01"
        );
    }

    public void triggerShutActiveCompany() {
        if (isCurrentEditorDirty()) {
            openEditorDirtyModalWithAction(this::performShutActiveCompany);
            return;
        }
        performShutActiveCompany();
    }

    private void performShutActiveCompany() {
        invalidateVoucherMastersCache();
        UUID currentId = epochGuard.activeCompanyId();
        if (currentId != null) {
            openCompanyIds.remove(currentId);
        }
        goToStack.clear();
        if (!openCompanyIds.isEmpty()) {
            UUID nextOpenId = openCompanyIds.iterator().next();
            Optional<CompanyDto> nextComp = loadedCompanies.stream()
                .filter(c -> nextOpenId.equals(c.id()))
                .findFirst();
            if (nextComp.isPresent()) {
                activateSelectedCompany(nextComp.get());
                statusBannerLabel.setText("Shut prior company; switched to " + nextComp.get().legalName());
                return;
            }
        }
        epochGuard.onCompanySwitched(null);
        if (sessionCoordinator != null) {
            sessionCoordinator.selectCompany(null, null);
        }
        statusBannerLabel.setText("Company shut — select or create a company");
        showView(VIEW_COMPANY_SELECTOR);
    }

    private CreateCompanyCommand buildCompanyCommandFromForm(
        Long versionNoOrNull,
        CreateCompanyCommand.Features features
    ) {
        String code = createCompanyCodeField.getText().trim();
        String legalName = createCompanyNameField.getText().trim();
        if (code.isEmpty() || legalName.isEmpty()) {
            throw new IllegalArgumentException("Company code and legal name are required.");
        }
        String mailingName = createCompanyMailingNameField.getText().trim();
        if (mailingName.isEmpty()) {
            mailingName = legalName;
        }
        String address = createCompanyAddressField.getText().trim();
        String country = createCompanyCountryField.getText().trim();
        if (country.isEmpty()) {
            country = "IN";
        }
        String stateRaw = createCompanyStateField.getText().trim();
        if (stateRaw.isEmpty() && createCompanyStateComboBox.getSelectedItem() != null) {
            stateRaw = String.valueOf(createCompanyStateComboBox.getSelectedItem());
        }
        String stateCode = IndianGstStates.extractCode(stateRaw);
        String stateName = IndianGstStates.nameForCode(stateCode);
        String pincode = createCompanyPincodeField.getText().trim();
        String telephone = blankToNull(createCompanyTelephoneField.getText());
        String email = blankToNull(createCompanyEmailField.getText());
        String website = blankToNull(createCompanyWebsiteField.getText());
        String pan = blankToNull(createCompanyPanField.getText());
        String tan = blankToNull(createCompanyTanField.getText());
        if (tan != null) {
            tan = tan.toUpperCase(Locale.ROOT);
            if (!tan.matches("^[A-Z]{4}[0-9]{5}[A-Z]$")) {
                throw new IllegalArgumentException(
                    "Invalid TAN format '" + tan + "'. Expected 10-character NSDL TAN (e.g. BLRM12345A)."
                );
            }
        }
        String cin = blankToNull(createCompanyCinField.getText());

        LocalDate fyFrom = parseFlexibleLocalDate(createCompanyFyFromField.getText());
        LocalDate booksFrom = parseFlexibleLocalDate(createCompanyBooksFromField.getText());
        if (booksFrom.isBefore(fyFrom)) {
            throw new IllegalArgumentException("Books Beginning From cannot precede Financial Year From.");
        }
        CreateCompanyCommand.Features effectiveFeatures = features != null
            ? features
            : CreateCompanyCommand.Features.defaults();

        return new CreateCompanyCommand(
            code,
            legalName,
            mailingName,
            address,
            country,
            stateCode,
            stateName,
            pincode,
            telephone,
            email,
            website,
            pan,
            cin,
            "INR",
            "\u20B9",
            2,
            fyFrom,
            booksFrom,
            versionNoOrNull,
            effectiveFeatures.tcsEnabled(),
            effectiveFeatures.payrollEnabled(),
            effectiveFeatures,
            tan
        );
    }

    /**
     * Submits the classic Create Company (or Alter Company) form, awaiting authoritative server
     * confirmation before updating table/epoch state, surfacing errors cleanly, and opening
     * the automatic post-create {@code F11: Company Features} modal on create (UM-110-03, GAP-W1-SWG-003).
     */
    public long submitCreateCompanyAndOpenF11Features(UUID assignedCompanyId) {
        if (companyFormAlterMode && companyBeingAltered != null) {
            submitAlterCompany();
            return commandRegistry.currentGeneration();
        }
        companyFormErrorLabel.setText(" ");
        CreateCompanyCommand cmd;
        try {
            cmd = buildCompanyCommandFromForm(1L, CreateCompanyCommand.Features.defaults());
        } catch (IllegalArgumentException ex) {
            companyFormErrorLabel.setText(ex.getMessage());
            statusBannerLabel.setText("Company validation error: " + ex.getMessage());
            return -1L;
        }

        if (sessionCoordinator != null) {
            if (SwingUtilities.isEventDispatchThread()) {
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard,
                    snap,
                    sessionCoordinator.apiClient().createCompany(cmd, UUID.randomUUID()),
                    resp -> applyConfirmedCreatedCompany(resp.body(), resp.etag()),
                    err -> handleCompanyFormServerError("Create company failed", err),
                    null
                );
                return commandRegistry.currentGeneration();
            }
            try {
                VersionedResponse<CompanyDto> resp = sessionCoordinator.apiClient()
                    .createCompany(cmd, UUID.randomUUID())
                    .join();
                return applyConfirmedCreatedCompany(resp.body(), resp.etag());
            } catch (RuntimeException ex) {
                Throwable cause = ex instanceof CompletionException && ex.getCause() != null ? ex.getCause() : ex;
                handleCompanyFormServerError("Create company failed", cause);
                return -1L;
            }
        }

        UUID companyId = assignedCompanyId == null ? UUID.randomUUID() : assignedCompanyId;
        CompanyDto offlineDto = new CompanyDto(
            companyId,
            cmd.code(),
            cmd.legalName(),
            cmd.mailingName(),
            cmd.addressLines(),
            cmd.countryCode(),
            cmd.stateCode(),
            cmd.stateName(),
            cmd.pinCode(),
            cmd.telephone(),
            cmd.email(),
            cmd.website(),
            cmd.pan(),
            cmd.cin(),
            cmd.baseCurrencyCode(),
            cmd.currencySymbol(),
            cmd.currencyScale(),
            cmd.financialYearFrom(),
            cmd.booksBeginningFrom(),
            null,
            1L,
            Boolean.TRUE.equals(cmd.tcsEnabled()),
            Boolean.TRUE.equals(cmd.payrollEnabled()),
            cmd.features(),
            cmd.tan()
        );
        return applyConfirmedCreatedCompany(offlineDto, "\"v1\"");
    }

    public boolean submitAlterCompany() {
        CompanyDto existing = companyBeingAltered != null
            ? companyBeingAltered
            : resolveSelectedOrActiveCompany().orElse(null);
        if (existing == null) {
            companyFormErrorLabel.setText("No company selected for alteration.");
            return false;
        }
        companyFormErrorLabel.setText(" ");
        CreateCompanyCommand cmd;
        try {
            cmd = buildCompanyCommandFromForm(
                existing.versionNo(),
                existing.features() != null ? existing.features() : CreateCompanyCommand.Features.defaults()
            );
        } catch (IllegalArgumentException ex) {
            companyFormErrorLabel.setText(ex.getMessage());
            statusBannerLabel.setText("Company validation error: " + ex.getMessage());
            return false;
        }

        if (sessionCoordinator != null && existing.id() != null) {
            String etag = sessionCoordinator.activeCompanyEtag()
                .filter(e -> !e.isBlank())
                .orElse("\"v" + existing.versionNo() + "\"");
            if (SwingUtilities.isEventDispatchThread()) {
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard,
                    snap,
                    sessionCoordinator.apiClient().updateCompanyFeatures(existing.id(), cmd, etag, UUID.randomUUID()),
                    resp -> applyConfirmedAlteredCompany(resp.body(), resp.etag()),
                    err -> handleCompanyFormServerError("Alter company failed", err),
                    null
                );
                return true;
            }
            try {
                VersionedResponse<CompanyDto> resp = sessionCoordinator.apiClient()
                    .updateCompanyFeatures(existing.id(), cmd, etag, UUID.randomUUID())
                    .join();
                applyConfirmedAlteredCompany(resp.body(), resp.etag());
                return true;
            } catch (RuntimeException ex) {
                Throwable cause = ex instanceof CompletionException && ex.getCause() != null ? ex.getCause() : ex;
                handleCompanyFormServerError("Alter company failed", cause);
                return false;
            }
        }

        CompanyDto alteredOffline = new CompanyDto(
            existing.id(),
            cmd.code(),
            cmd.legalName(),
            cmd.mailingName(),
            cmd.addressLines(),
            cmd.countryCode(),
            cmd.stateCode(),
            cmd.stateName(),
            cmd.pinCode(),
            cmd.telephone(),
            cmd.email(),
            cmd.website(),
            cmd.pan(),
            cmd.cin(),
            cmd.baseCurrencyCode(),
            cmd.currencySymbol(),
            cmd.currencyScale(),
            cmd.financialYearFrom(),
            cmd.booksBeginningFrom(),
            existing.lastEntryDate(),
            existing.versionNo() + 1L,
            Boolean.TRUE.equals(cmd.tcsEnabled()),
            Boolean.TRUE.equals(cmd.payrollEnabled()),
            cmd.features(),
            cmd.tan()
        );
        applyConfirmedAlteredCompany(alteredOffline, "\"v" + alteredOffline.versionNo() + "\"");
        return true;
    }

    private long applyConfirmedCreatedCompany(CompanyDto created, String etag) {
        invalidateVoucherMastersCache();
        upsertLoadedCompany(created);
        openCompanyIds.add(created.id());
        if (sessionCoordinator != null) {
            sessionCoordinator.selectCompany(created, etag != null ? etag : "\"v" + created.versionNo() + "\"");
        } else {
            epochGuard.onCompanySwitched(created.id());
        }
        hydrateF11ControlsFromCompany(created);
        loadCompanyF12ConfigIfConnected(created.id());
        showView(VIEW_GATEWAY);
        statusBannerLabel.setText("Company created successfully — Configure F11 Features");
        return openF11CompanyFeaturesModal();
    }

    private void applyConfirmedAlteredCompany(CompanyDto altered, String etag) {
        this.companyBeingAltered = altered;
        this.companyFormAlterMode = false;
        upsertLoadedCompany(altered);
        if (sessionCoordinator != null && altered.id() != null && altered.id().equals(epochGuard.activeCompanyId())) {
            invalidateVoucherMastersCache();
            sessionCoordinator.selectCompany(altered, etag != null ? etag : "\"v" + altered.versionNo() + "\"");
        }
        hydrateF11ControlsFromCompany(altered);
        statusBannerLabel.setText("Company altered: " + altered.legalName());
        showView(VIEW_GATEWAY);
    }

    private void handleCompanyFormServerError(String prefix, Throwable err) {
        String msg = extractErrorMessage(err);
        companyFormErrorLabel.setText(prefix + ": " + msg);
        statusBannerLabel.setText(prefix + ": " + msg);
        openErrorRecoverableModal(prefix + " — " + msg, false, null);
    }

    private void upsertLoadedCompany(CompanyDto dto) {
        if (dto == null) {
            return;
        }
        int existingIdx = -1;
        for (int i = 0; i < loadedCompanies.size(); i++) {
            if (Objects.equals(loadedCompanies.get(i).id(), dto.id())) {
                existingIdx = i;
                break;
            }
        }
        if (existingIdx >= 0) {
            loadedCompanies.set(existingIdx, dto);
        } else {
            loadedCompanies.add(dto);
        }
        rebuildCompanyTableFromLoadedList();
    }

    private void rebuildCompanyTableFromLoadedList() {
        companyTableModel.setRowCount(0);
        for (CompanyDto dto : loadedCompanies) {
            LocalDate fyFrom = dto.financialYearFrom() != null ? dto.financialYearFrom() : LocalDate.of(2026, 4, 1);
            String periodLabel = fyFrom + " to " + fyFrom.plusYears(1).minusDays(1);
            String lastEntry = dto.lastEntryDate() != null ? dto.lastEntryDate().toString() : "Active";
            String sym = dto.currencySymbol() != null ? dto.currencySymbol() : "\u20B9";
            String curr = dto.baseCurrencyCode() != null ? dto.baseCurrencyCode() : "INR";
            companyTableModel.addRow(new Object[]{
                dto.code(),
                dto.legalName(),
                periodLabel,
                lastEntry,
                curr + " (" + sym + ")"
            });
        }
        if (companyTable.getRowCount() > 0 && companyTable.getSelectedRow() < 0) {
            companyTable.setRowSelectionInterval(0, 0);
        }
    }

    private void hydrateF11ControlsFromCompany(CompanyDto company) {
        CreateCompanyCommand.Features f = company != null && company.features() != null
            ? company.features()
            : CreateCompanyCommand.Features.defaults();
        f11MaintainAccountsCheckBox.setSelected(f.maintainAccounts());
        f11BillWiseCheckBox.setSelected(f.billWiseEnabled());
        f11CostCentresCheckBox.setSelected(f.costCentresEnabled());
        f11MaintainInventoryCheckBox.setSelected(f.maintainInventory());
        f11InventoryIntegratedCheckBox.setSelected(f.inventoryIntegrated());
        f11MultiplePriceLevelsCheckBox.setSelected(f.multiplePriceLevelsEnabled());
        f11BatchesCheckBox.setSelected(f.batchesEnabled());
        f11GstEnabledCheckBox.setSelected(f.gstEnabled());
        f11MultiGstinCheckBox.setSelected(f.multiGstinEnabled());
        f11GstRegTypeComboBox.setSelectedItem(
            f.gstRegistrationType() != null && !f.gstRegistrationType().isBlank()
                ? f.gstRegistrationType()
                : "REGULAR"
        );
        f11GstinField.setText(f.gstin() != null ? f.gstin() : "");
        f11Gstr1PeriodicityComboBox.setSelectedItem(
            f.gstr1Periodicity() != null && !f.gstr1Periodicity().isBlank()
                ? f.gstr1Periodicity()
                : "MONTHLY"
        );
        f11EWayBillThresholdField.setText(
            f.eWayBillThresholdLimit() != null && !f.eWayBillThresholdLimit().isBlank()
                ? f.eWayBillThresholdLimit()
                : "50000.00"
        );
        f11TdsEnabledCheckBox.setSelected(f.tdsEnabled());
        f11TcsEnabledCheckBox.setSelected(f.tcsEnabled() || (company != null && company.tcsEnabled()));
        f11PayrollEnabledCheckBox.setSelected(f.payrollEnabled() || (company != null && company.payrollEnabled()));
        f11McaEditLogCheckBox.setSelected(f.mcaEditLogEnforced());
        f11GstEnabled = f.gstEnabled();
        f11InventoryIntegrated = f.inventoryIntegrated();
        f11BillWiseEnabled = f.billWiseEnabled();
    }

    public long openF11CompanyFeaturesModal() {
        CompanyDto active = resolveActiveCompanyDto().orElse(null);
        if (active != null) {
            hydrateF11ControlsFromCompany(active);
        }
        f11ErrorLabel.setText(" ");

        JPanel f11Body = new JPanel(new GridLayout(0, 2, 8, 4));
        f11Body.setBackground(BrandSwingTheme.WHITE);
        f11Body.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        f11Body.add(f11MaintainAccountsCheckBox);
        f11Body.add(f11BillWiseCheckBox);
        f11Body.add(f11CostCentresCheckBox);
        f11Body.add(f11MaintainInventoryCheckBox);
        f11Body.add(f11InventoryIntegratedCheckBox);
        f11Body.add(f11MultiplePriceLevelsCheckBox);
        f11Body.add(f11BatchesCheckBox);
        f11Body.add(f11GstEnabledCheckBox);
        f11Body.add(f11MultiGstinCheckBox);
        f11Body.add(f11McaEditLogCheckBox);
        f11Body.add(new JLabel("GST Registration Type:"));
        f11Body.add(f11GstRegTypeComboBox);
        f11Body.add(new JLabel("Company GSTIN (Mod-36):"));
        f11Body.add(f11GstinField);
        f11Body.add(new JLabel("GSTR-1 Periodicity:"));
        f11Body.add(f11Gstr1PeriodicityComboBox);
        f11Body.add(new JLabel("e-Way Bill Threshold (\u20B9):"));
        f11Body.add(f11EWayBillThresholdField);
        f11Body.add(f11TdsEnabledCheckBox);
        f11Body.add(f11TcsEnabledCheckBox);
        f11Body.add(f11PayrollEnabledCheckBox);
        f11Body.add(f11ErrorLabel);

        Runnable applyAction = this::applyF11FeaturesFromModalControls;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "f11.companyFeatures",
                "en-GB",
                "company.features",
                "Apply Features",
                'a',
                'A',
                KeyStroke.getKeyStroke("ctrl shift A"),
                StateTokenRole.ACTION_PRIMARY,
                "mc.icon.confirmed",
                "company.manage",
                () -> true,
                applyAction
            ),
            new ModalActionSpec(
                "f11.companyFeatures",
                "en-GB",
                "editor.close",
                "Close",
                'c',
                'C',
                KeyStroke.getKeyStroke("ctrl shift C"),
                StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close",
                "authenticated",
                () -> true,
                () -> closeModal("f11.companyFeatures")
            )
        );
        this.activeModalAcceptHandler = applyAction;
        return openModal(
            "f11.companyFeatures",
            "F11: Company Features (Accounting, Inventory, GST/TDS/TCS/Payroll, MCA Edit Log)",
            new JScrollPane(f11Body),
            specs
        );
    }

    private void applyF11FeaturesFromModalControls() {
        f11ErrorLabel.setText(" ");
        BigDecimal ewayThreshold;
        try {
            ewayThreshold = parseFormattedDecimal(f11EWayBillThresholdField.getText());
            if (ewayThreshold.signum() < 0) {
                throw new IllegalArgumentException("e-Way Bill threshold must be >= 0.00");
            }
            ewayThreshold = ewayThreshold.setScale(2, RoundingMode.HALF_UP);
        } catch (IllegalArgumentException ex) {
            f11ErrorLabel.setText("Invalid e-Way Bill threshold: " + ex.getMessage());
            statusBannerLabel.setText("F11 validation error: invalid e-Way Bill threshold");
            return;
        }

        CompanyDto existing = resolveActiveCompanyDto().orElse(null);
        CreateCompanyCommand.Features prevFeatures = existing != null && existing.features() != null
            ? existing.features()
            : CreateCompanyCommand.Features.defaults();

        String gstinVal = blankToNull(f11GstinField.getText());
        String regType = String.valueOf(f11GstRegTypeComboBox.getSelectedItem());
        String periodicity = String.valueOf(f11Gstr1PeriodicityComboBox.getSelectedItem());
        LocalDate fyFrom = existing != null && existing.financialYearFrom() != null
            ? existing.financialYearFrom()
            : LocalDate.of(2026, 4, 1);
        LocalDate booksFrom = existing != null && existing.booksBeginningFrom() != null
            ? existing.booksBeginningFrom()
            : fyFrom;

        CreateCompanyCommand.Features updatedFeatures = new CreateCompanyCommand.Features(
            f11MaintainAccountsCheckBox.isSelected(),
            f11BillWiseCheckBox.isSelected(),
            f11CostCentresCheckBox.isSelected(),
            prevFeatures.interestCalculationEnabled(),
            f11MaintainInventoryCheckBox.isSelected(),
            f11InventoryIntegratedCheckBox.isSelected(),
            f11MultiplePriceLevelsCheckBox.isSelected(),
            f11BatchesCheckBox.isSelected(),
            f11BatchesCheckBox.isSelected(),
            f11GstEnabledCheckBox.isSelected(),
            f11MultiGstinCheckBox.isSelected(),
            regType,
            gstinVal,
            periodicity,
            prevFeatures.gstEffectiveFrom() != null ? prevFeatures.gstEffectiveFrom() : fyFrom,
            prevFeatures.eInvoiceApplicable(),
            prevFeatures.eWayBillApplicable(),
            ewayThreshold.toPlainString(),
            f11TdsEnabledCheckBox.isSelected(),
            f11TcsEnabledCheckBox.isSelected(),
            f11PayrollEnabledCheckBox.isSelected(),
            f11McaEditLogCheckBox.isSelected()
        );

        this.f11GstEnabled = updatedFeatures.gstEnabled();
        this.f11InventoryIntegrated = updatedFeatures.inventoryIntegrated();
        this.f11BillWiseEnabled = updatedFeatures.billWiseEnabled();

        if (sessionCoordinator != null && epochGuard.activeCompanyId() != null) {
            UUID cid = epochGuard.activeCompanyId();
            long versionNo = existing != null ? existing.versionNo() : 1L;
            String etag = sessionCoordinator.activeCompanyEtag()
                .filter(e -> !e.isBlank())
                .orElse("\"v" + versionNo + "\"");
            String code = existing != null && existing.code() != null && !existing.code().isBlank()
                ? existing.code()
                : (createCompanyCodeField.getText().trim().isEmpty() ? "100000" : createCompanyCodeField.getText().trim());
            String legalName = existing != null && existing.legalName() != null && !existing.legalName().isBlank()
                ? existing.legalName()
                : (createCompanyNameField.getText().trim().isEmpty() ? "ABC & Co" : createCompanyNameField.getText().trim());
            String mailingName = existing != null && existing.mailingName() != null && !existing.mailingName().isBlank()
                ? existing.mailingName()
                : legalName;
            String addressLines = existing != null && existing.addressLines() != null
                ? existing.addressLines()
                : createCompanyAddressField.getText().trim();
            String countryCode = existing != null && existing.countryCode() != null && !existing.countryCode().isBlank()
                ? existing.countryCode()
                : "IN";
            String stateCode = existing != null && existing.stateCode() != null && !existing.stateCode().isBlank()
                ? existing.stateCode()
                : IndianGstStates.extractCode(createCompanyStateField.getText());
            String stateName = existing != null && existing.stateName() != null && !existing.stateName().isBlank()
                ? existing.stateName()
                : IndianGstStates.nameForCode(stateCode);
            String pinCode = existing != null && existing.pinCode() != null
                ? existing.pinCode()
                : createCompanyPincodeField.getText().trim();
            String baseCurrency = existing != null && existing.baseCurrencyCode() != null
                ? existing.baseCurrencyCode()
                : "INR";
            String currencySymbol = existing != null && existing.currencySymbol() != null
                ? existing.currencySymbol()
                : "\u20B9";
            int currencyScale = existing != null && existing.currencyScale() > 0 ? existing.currencyScale() : 2;

            CreateCompanyCommand cmd = new CreateCompanyCommand(
                code,
                legalName,
                mailingName,
                addressLines,
                countryCode,
                stateCode,
                stateName,
                pinCode,
                existing != null ? existing.telephone() : null,
                existing != null ? existing.email() : null,
                existing != null ? existing.website() : null,
                existing != null ? existing.panMasked() : null,
                existing != null ? existing.cin() : null,
                baseCurrency,
                currencySymbol,
                currencyScale,
                fyFrom,
                booksFrom,
                versionNo,
                updatedFeatures.tcsEnabled(),
                updatedFeatures.payrollEnabled(),
                updatedFeatures
            );
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                sessionCoordinator.apiClient().updateCompanyFeatures(cid, cmd, etag, UUID.randomUUID()),
                resp -> {
                    sessionCoordinator.selectCompany(resp.body(), resp.etag());
                    upsertLoadedCompany(resp.body());
                    statusBannerLabel.setText("F11 Company Features saved");
                    closeModal("f11.companyFeatures");
                    showView(VIEW_GATEWAY);
                },
                err -> {
                    String msg = extractErrorMessage(err);
                    f11ErrorLabel.setText("F11 save error: " + msg);
                    statusBannerLabel.setText("F11 save failed: " + msg);
                },
                null
            );
            return;
        }
        statusBannerLabel.setText("F11 Company Features saved");
        closeModal("f11.companyFeatures");
        showView(VIEW_GATEWAY);
    }

    /**
     * Opens the context-sensitive 31-field F12 Screen Configuration modal backed by
     * {@code GET/PUT /api/v1/companies/{companyId}/f12-config} (WF-SHL-009, GAP-W1-SWG-005).
     */
    public long openF12ConfigureModal() {
        if (VIEW_REPORTS_EXPLORER.equals(activeViewName) && reportsExplorerPanel != null) {
            String rt = reportsExplorerPanel.currentRoute();
            if ("BANKING:BRS".equals(rt)) {
                return openBrsConfigureModal();
            }
            if ("BANKING:CHEQUE_PRINT".equals(rt) || "BANKING:CHEQUE_REGISTER".equals(rt)) {
                return openChequePrintConfigModal();
            }
        }
        f12ErrorLabel.setText(" ");
        this.f12UserEditedInOpenModal = false;
        hydrateF12ControlsFromConfig(activeF12Config);
        if (sessionCoordinator != null && epochGuard.activeCompanyId() != null) {
            loadCompanyF12ConfigIfConnected(epochGuard.activeCompanyId());
        }

        JPanel f12Body = new JPanel(new GridLayout(0, 2, 6, 4));
        f12Body.setBackground(BrandSwingTheme.WHITE);
        f12Body.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        for (JCheckBox cb : f12CheckBoxes.values()) {
            f12Body.add(cb);
        }
        f12Body.add(new JLabel("Report Format (CONDENSED/DETAILED):"));
        f12Body.add(f12ReportFormatBox);
        f12Body.add(new JLabel("Scale Factor:"));
        f12Body.add(f12ScaleFactorBox);
        f12Body.add(new JLabel("Sorting Method:"));
        f12Body.add(f12SortingMethodBox);
        f12Body.add(new JLabel("Status:"));
        f12Body.add(f12ErrorLabel);

        Runnable applyF12 = this::applyF12ConfigFromModalControls;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "company.configure",
                "en-GB",
                "company.configure",
                "Apply",
                'a',
                'A',
                KeyStroke.getKeyStroke("ctrl shift F12"),
                StateTokenRole.ACTION_PRIMARY,
                "mc.icon.confirmed",
                "company.manage",
                () -> true,
                applyF12
            ),
            new ModalActionSpec(
                "company.configure",
                "en-GB",
                "editor.close",
                "Close",
                'c',
                'C',
                KeyStroke.getKeyStroke("ctrl shift C"),
                StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close",
                "authenticated",
                () -> true,
                () -> closeModal("company.configure")
            )
        );
        this.activeModalAcceptHandler = applyF12;
        return openModal(
            "company.configure",
            "F12: Configure — Voucher, Master & Report Display Options (31 Server Settings)",
            new JScrollPane(f12Body),
            specs
        );
    }

    private void hydrateF12ControlsFromConfig(CompanyF12ConfigDto cfg) {
        CompanyF12ConfigDto c = cfg != null ? cfg : CompanyF12ConfigDto.defaults();
        ensureF12CheckBoxesInitialized();
        this.hydratingF12Controls = true;
        try {
            f12CheckBoxes.get("useCrDrInsteadOfToBy").setSelected(c.useCrDrInsteadOfToBy());
        f12CheckBoxes.get("provideReferenceNoAndDate").setSelected(c.provideReferenceNoAndDate());
        f12CheckBoxes.get("provideDispatchOrderExportDetails").setSelected(c.provideDispatchOrderExportDetails());
        f12CheckBoxes.get("warnOnNegativeCash").setSelected(c.warnOnNegativeCash());
        f12CheckBoxes.get("warnOnNegativeStock").setSelected(c.warnOnNegativeStock());
        f12CheckBoxes.get("preallocateBills").setSelected(c.preallocateBills());
        f12CheckBoxes.get("showBillWiseList").setSelected(c.showBillWiseList());
        f12CheckBoxes.get("showBillFinalBalances").setSelected(c.showBillFinalBalances());
        f12CheckBoxes.get("useSingleEntryForPaymentReceiptContra").setSelected(c.useSingleEntryForPaymentReceiptContra());
        f12CheckBoxes.get("showLedgerCurrentBalance").setSelected(c.showLedgerCurrentBalance());
        f12CheckBoxes.get("showBalancesAsOnVoucherDate").setSelected(c.showBalancesAsOnVoucherDate());
        f12CheckBoxes.get("provideLineNarration").setSelected(c.provideLineNarration());
        f12CheckBoxes.get("provideCommonNarration").setSelected(c.provideCommonNarration());
        f12CheckBoxes.get("consolidateStockItemsWithSameRate").setSelected(c.consolidateStockItemsWithSameRate());
        f12CheckBoxes.get("allowGstRateOverride").setSelected(c.allowGstRateOverride());
        f12CheckBoxes.get("provideAliases").setSelected(c.provideAliases());
        f12CheckBoxes.get("billWiseForNonTradingAccounts").setSelected(c.billWiseForNonTradingAccounts());
        f12CheckBoxes.get("provideCreditLimits").setSelected(c.provideCreditLimits());
        f12CheckBoxes.get("provideLedgerAddresses").setSelected(c.provideLedgerAddresses());
        f12CheckBoxes.get("provideLedgerBankDetails").setSelected(c.provideLedgerBankDetails());
        f12CheckBoxes.get("providePartNumbers").setSelected(c.providePartNumbers());
        f12CheckBoxes.get("provideAlternateUnits").setSelected(c.provideAlternateUnits());
        f12CheckBoxes.get("provideStandardRates").setSelected(c.provideStandardRates());
        f12CheckBoxes.get("showOpeningBalances").setSelected(c.showOpeningBalances());
        f12CheckBoxes.get("showTransactions").setSelected(c.showTransactions());
        f12CheckBoxes.get("showNettTransactionsOnly").setSelected(c.showNettTransactionsOnly());
        f12CheckBoxes.get("showClosingBalances").setSelected(c.showClosingBalances());
        f12CheckBoxes.get("showPercentages").setSelected(c.showPercentages());
            f12ReportFormatBox.setSelectedItem(c.reportFormat());
            f12ScaleFactorBox.setSelectedItem(c.scaleFactor());
            f12SortingMethodBox.setSelectedItem(c.sortingMethod());
        } finally {
            this.hydratingF12Controls = false;
        }
    }

    private void ensureF12CheckBoxesInitialized() {
        if (!f12ComboListenersAttached) {
            this.f12ComboListenersAttached = true;
            java.awt.event.ItemListener editTracker = ev -> {
                if (!hydratingF12Controls) {
                    this.f12UserEditedInOpenModal = true;
                }
            };
            f12ReportFormatBox.addItemListener(editTracker);
            f12ScaleFactorBox.addItemListener(editTracker);
            f12SortingMethodBox.addItemListener(editTracker);
        }
        if (!f12CheckBoxes.isEmpty()) {
            return;
        }
        registerF12Box("useCrDrInsteadOfToBy", "Use Cr/Dr instead of To/By");
        registerF12Box("provideReferenceNoAndDate", "Provide Reference No. & Date");
        registerF12Box("provideDispatchOrderExportDetails", "Provide Dispatch / Order / Export Details");
        registerF12Box("warnOnNegativeCash", "Warn on Negative Cash Balance");
        registerF12Box("warnOnNegativeStock", "Warn on Negative Stock Balance");
        registerF12Box("preallocateBills", "Pre-allocate Bills for Payment/Receipt");
        registerF12Box("showBillWiseList", "Show List of Pending Bills");
        registerF12Box("showBillFinalBalances", "Show Final Balances of Bills");
        registerF12Box("useSingleEntryForPaymentReceiptContra", "Single Entry Mode for Payment/Receipt/Contra");
        registerF12Box("showLedgerCurrentBalance", "Show Current Balance of Ledgers");
        registerF12Box("showBalancesAsOnVoucherDate", "Show Balances as on Voucher Date");
        registerF12Box("provideLineNarration", "Provide Narration for Each Ledger");
        registerF12Box("provideCommonNarration", "Provide Common Narration");
        registerF12Box("consolidateStockItemsWithSameRate", "Consolidate Stock Items with Same Rate");
        registerF12Box("allowGstRateOverride", "Allow GST Rate/HSN Override");
        registerF12Box("provideAliases", "Provide Aliases Along with Name");
        registerF12Box("billWiseForNonTradingAccounts", "Bill-wise Details for Non-Trading Accounts");
        registerF12Box("provideCreditLimits", "Provide Credit Limits on Ledgers");
        registerF12Box("provideLedgerAddresses", "Provide Mailing / Address Details");
        registerF12Box("provideLedgerBankDetails", "Provide Bank Details on Ledgers");
        registerF12Box("providePartNumbers", "Provide Part Numbers on Stock Items");
        registerF12Box("provideAlternateUnits", "Provide Alternate Units on Stock Items");
        registerF12Box("provideStandardRates", "Provide Standard Buying/Selling Rates");
        registerF12Box("showOpeningBalances", "Show Opening Balances in Reports");
        registerF12Box("showTransactions", "Show Period Transactions in Reports");
        registerF12Box("showNettTransactionsOnly", "Show Nett Transactions Only");
        registerF12Box("showClosingBalances", "Show Closing Balances in Reports");
        registerF12Box("showPercentages", "Show Percentages in Statements");
    }

    private void registerF12Box(String key, String label) {
        JCheckBox box = new JCheckBox(label);
        box.setBackground(BrandSwingTheme.WHITE);
        box.addItemListener(ev -> {
            if (!hydratingF12Controls) {
                this.f12UserEditedInOpenModal = true;
            }
        });
        f12CheckBoxes.put(key, box);
    }

    private CompanyF12ConfigDto collectF12ConfigFromControls() {
        ensureF12CheckBoxesInitialized();
        return new CompanyF12ConfigDto(
            f12CheckBoxes.get("useCrDrInsteadOfToBy").isSelected(),
            f12CheckBoxes.get("provideReferenceNoAndDate").isSelected(),
            f12CheckBoxes.get("provideDispatchOrderExportDetails").isSelected(),
            f12CheckBoxes.get("warnOnNegativeCash").isSelected(),
            f12CheckBoxes.get("warnOnNegativeStock").isSelected(),
            f12CheckBoxes.get("preallocateBills").isSelected(),
            f12CheckBoxes.get("showBillWiseList").isSelected(),
            f12CheckBoxes.get("showBillFinalBalances").isSelected(),
            f12CheckBoxes.get("useSingleEntryForPaymentReceiptContra").isSelected(),
            f12CheckBoxes.get("showLedgerCurrentBalance").isSelected(),
            f12CheckBoxes.get("showBalancesAsOnVoucherDate").isSelected(),
            f12CheckBoxes.get("provideLineNarration").isSelected(),
            f12CheckBoxes.get("provideCommonNarration").isSelected(),
            f12CheckBoxes.get("consolidateStockItemsWithSameRate").isSelected(),
            f12CheckBoxes.get("allowGstRateOverride").isSelected(),
            f12CheckBoxes.get("provideAliases").isSelected(),
            f12CheckBoxes.get("billWiseForNonTradingAccounts").isSelected(),
            f12CheckBoxes.get("provideCreditLimits").isSelected(),
            f12CheckBoxes.get("provideLedgerAddresses").isSelected(),
            f12CheckBoxes.get("provideLedgerBankDetails").isSelected(),
            f12CheckBoxes.get("providePartNumbers").isSelected(),
            f12CheckBoxes.get("provideAlternateUnits").isSelected(),
            f12CheckBoxes.get("provideStandardRates").isSelected(),
            f12CheckBoxes.get("showOpeningBalances").isSelected(),
            f12CheckBoxes.get("showTransactions").isSelected(),
            f12CheckBoxes.get("showNettTransactionsOnly").isSelected(),
            f12CheckBoxes.get("showClosingBalances").isSelected(),
            f12CheckBoxes.get("showPercentages").isSelected(),
            String.valueOf(f12ReportFormatBox.getSelectedItem()),
            String.valueOf(f12ScaleFactorBox.getSelectedItem()),
            String.valueOf(f12SortingMethodBox.getSelectedItem())
        );
    }

    private void applyF12ConfigFromModalControls() {
        f12ErrorLabel.setText(" ");
        CompanyF12ConfigDto updated = collectF12ConfigFromControls();
        if (sessionCoordinator != null && epochGuard.activeCompanyId() != null) {
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                sessionCoordinator.apiClient().updateF12Config(cid, updated, activeF12ConfigEtag, UUID.randomUUID()),
                resp -> {
                    this.activeF12Config = resp.body();
                    this.activeF12ConfigEtag = resp.etag();
                    if (reportsExplorerPanel != null && resp.body().bankingBrs() != null) {
                        reportsExplorerPanel.setBrsF12Config(resp.body().bankingBrs());
                    }
                    applyF12EffectsToActiveScreen(resp.body());
                    statusBannerLabel.setText("F12 Configuration saved");
                    closeModal("company.configure");
                },
                err -> {
                    String msg = extractErrorMessage(err);
                    f12ErrorLabel.setText("F12 save error: " + msg);
                    statusBannerLabel.setText("F12 save failed: " + msg);
                },
                null
            );
            return;
        }
        this.activeF12Config = updated;
        applyF12EffectsToActiveScreen(updated);
        statusBannerLabel.setText("F12 Configuration applied");
        closeModal("company.configure");
    }

    private void applyF12EffectsToActiveScreen(CompanyF12ConfigDto cfg) {
        if (cfg == null) {
            return;
        }
        this.reportDetailedMode = "DETAILED".equalsIgnoreCase(cfg.reportFormat());
        this.reportDetailModeBadge.setText(reportDetailedMode ? "Detailed" : "Condensed");
    }

    private void loadCompanyF12ConfigIfConnected(UUID companyId) {
        if (sessionCoordinator == null || companyId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            sessionCoordinator.apiClient().getF12Config(companyId),
            resp -> {
                if (resp != null && resp.body() != null) {
                    this.activeF12Config = resp.body();
                    this.activeF12ConfigEtag = resp.etag();
                    if (reportsExplorerPanel != null && resp.body().bankingBrs() != null) {
                        reportsExplorerPanel.setBrsF12Config(resp.body().bankingBrs());
                    }
                    applyF12EffectsToActiveScreen(resp.body());
                    if ("company.configure".equals(commandRegistry.activeModalContextId().orElse(null))
                        && !f12UserEditedInOpenModal) {
                        hydrateF12ControlsFromConfig(resp.body());
                    }
                }
            },
            err -> { },
            null
        );
    }

    /**
     * Drills into the 3-level Gateway menu using a single-letter mnemonic or Enter (UM-110-01).
     */
    public GatewayCascadeTree.DrillOutcome triggerGatewayMnemonic(char mnemonic) {
        GatewayCascadeTree.DrillOutcome outcome = gatewayTree.activateByMnemonic(mnemonic);
        applyGatewayDrillOutcome(outcome);
        return outcome;
    }

    public GatewayCascadeTree.DrillOutcome triggerGatewayEnter() {
        GatewayCascadeTree.DrillOutcome outcome = gatewayTree.activateSelected();
        applyGatewayDrillOutcome(outcome);
        return outcome;
    }

    /**
     * Opens the fuzzy-searchable {@code Alt+G Go To} or {@code Ctrl+G Switch To} launcher listing
     * all Reports, Masters, Vouchers, Banking, Statutory &amp; Utilities (WF-SHL-012/013, GAP-W1-SWG-006).
     */
    public long openGoToLauncherModal(boolean switchToMode) {
        this.goToLauncherSwitchMode = switchToMode;
        this.goToOriginFocusComponent = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        String ctxId = "nav.goTo";
        String title = switchToMode
            ? "Switch To [Ctrl+G] — Replace Active Workspace (Dirty Guarded)"
            : "Go To [Alt+G] — Non-Destructive Stack (" + goToStack.size() + "/" + MAX_GOTO_STACK_DEPTH + ")";

        this.goToSearchField = new JTextField(28);
        this.goToResultsModel = new DefaultListModel<>();
        this.goToResultsList = new JList<>(goToResultsModel);
        this.goToResultsList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.goToResultsList.setVisibleRowCount(10);
        refreshGoToFilteredList("");

        this.goToSearchField.getDocument().addDocumentListener(new SimpleDocumentListener(
            () -> refreshGoToFilteredList(goToSearchField.getText())
        ));
        this.goToSearchField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_DOWN) {
                    moveListSelection(goToResultsList, 1);
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_UP) {
                    moveListSelection(goToResultsList, -1);
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    executeSelectedGoToDestination();
                    e.consume();
                }
            }
        });
        this.goToResultsList.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    executeSelectedGoToDestination();
                    e.consume();
                }
            }
        });

        JPanel body = new JPanel(new BorderLayout(6, 6));
        body.setBackground(BrandSwingTheme.WHITE);
        body.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        JPanel topSearch = new JPanel(new BorderLayout(6, 0));
        topSearch.setBackground(BrandSwingTheme.WHITE);
        topSearch.add(new JLabel("Search Destination:"), BorderLayout.WEST);
        topSearch.add(goToSearchField, BorderLayout.CENTER);
        body.add(topSearch, BorderLayout.NORTH);
        body.add(new JScrollPane(goToResultsList), BorderLayout.CENTER);

        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                ctxId, "en-GB", "report.open", "Open", 'o', 'O',
                KeyStroke.getKeyStroke("alt shift G"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.search", "authenticated", () -> !goToFilteredDestinations.isEmpty(),
                this::executeSelectedGoToDestination
            ),
            new ModalActionSpec(
                ctxId, "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModal(ctxId)
            )
        );
        this.activeModalAcceptHandler = this::executeSelectedGoToDestination;
        long gen = openModal(ctxId, title, body, specs);
        goToSearchField.requestFocusInWindow();
        return gen;
    }

    public boolean activateGoToDestinationByQuery(String query) {
        if (goToSearchField != null) {
            goToSearchField.setText(query == null ? "" : query);
        } else {
            refreshGoToFilteredList(query == null ? "" : query);
        }
        return executeSelectedGoToDestination();
    }

    private void refreshGoToFilteredList(String rawQuery) {
        String needle = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);
        List<GoToDestination> all = buildAllGoToDestinations();
        List<GoToDestination> matched = new ArrayList<>();
        for (GoToDestination dest : all) {
            if (needle.isEmpty() || fuzzyMatches(dest.searchText(), needle)) {
                matched.add(dest);
            }
        }
        this.goToFilteredDestinations = List.copyOf(matched);
        if (goToResultsModel != null) {
            goToResultsModel.clear();
            for (GoToDestination dest : matched) {
                goToResultsModel.addElement("[" + dest.category() + "] " + dest.label());
            }
            if (!matched.isEmpty() && goToResultsList != null) {
                goToResultsList.setSelectedIndex(0);
            }
        }
    }

    private boolean executeSelectedGoToDestination() {
        if (goToFilteredDestinations.isEmpty()) {
            return false;
        }
        int idx = goToResultsList != null && goToResultsList.getSelectedIndex() >= 0
            ? goToResultsList.getSelectedIndex()
            : 0;
        if (idx >= goToFilteredDestinations.size()) {
            idx = 0;
        }
        GoToDestination chosen = goToFilteredDestinations.get(idx);
        closeModal("nav.goTo");
        if (goToLauncherSwitchMode) {
            if (isCurrentEditorDirty()) {
                openEditorDirtyModalWithAction(() -> {
                    goToStack.clear();
                    chosen.activator().run();
                });
                return true;
            }
            goToStack.clear();
            chosen.activator().run();
            statusBannerLabel.setText("Switched To -> " + chosen.label());
            return true;
        }
        if (goToStack.size() >= MAX_GOTO_STACK_DEPTH) {
            statusBannerLabel.setText(
                "Go To stack limit reached (" + MAX_GOTO_STACK_DEPTH + "/" + MAX_GOTO_STACK_DEPTH + "). Press Esc to unwind."
            );
            return false;
        }
        pushCurrentFrameOntoGoToStack(goToOriginFocusComponent);
        chosen.activator().run();
        statusBannerLabel.setText(
            "Go To -> " + chosen.label() + " (stack " + goToStack.size() + "/" + MAX_GOTO_STACK_DEPTH + ", Esc returns)"
        );
        return true;
    }

    private List<GoToDestination> buildAllGoToDestinations() {
        List<GoToDestination> destinations = new ArrayList<>(List.of(
            new GoToDestination("trial-balance", "Report", "Trial Balance", "tb accounting", () -> {
                showView(VIEW_TRIAL_BALANCE);
                loadTrialBalanceFromServerIfConnected();
            }),
            new GoToDestination("balance-sheet", "Report", "Balance Sheet", "bs assets liabilities", () -> {
                reportsExplorerPanel.activateRoute("REPORT:BALANCE_SHEET", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("profit-loss", "Report", "Profit & Loss A/c", "pnl trading income expense", () -> {
                reportsExplorerPanel.activateRoute("REPORT:PROFIT_AND_LOSS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("day-book", "Report", "Day Book", "vouchers register", () -> {
                showView(VIEW_DAY_BOOK);
                loadDayBookFromServerIfConnected();
            }),
            new GoToDestination("stock-summary", "Inventory", "Stock Summary", "inventory closing valuation fifo avg", () -> {
                reportsExplorerPanel.activateRoute("REPORT:STOCK_SUMMARY", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("ratio-analysis", "Report", "Ratio Analysis", "ratios liquidity", () -> {
                reportsExplorerPanel.activateRoute("REPORT:RATIO_ANALYSIS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("cash-flow", "Report", "Cash Flow", "inflow outflow", () -> {
                reportsExplorerPanel.activateRoute("REPORT:CASH_FLOW", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("funds-flow", "Report", "Funds Flow", "working capital sources applications", () -> {
                reportsExplorerPanel.activateRoute("REPORT:FUNDS_FLOW", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("schedule-iii", "Report", "MCA Schedule III (Div I / NCE)", "mca statutory balance sheet notes", () -> {
                reportsExplorerPanel.activateRoute("REPORT:SCHEDULE_III", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("group-summary", "Account Book", "Group Summary", "group balances account book", () -> {
                reportsExplorerPanel.activateRoute("BOOK:GROUP_SUMMARY", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("ledger-vouchers", "Account Book", "Ledger Vouchers", "ledger statement account book", () -> {
                reportsExplorerPanel.activateRoute("BOOK:LEDGER_VOUCHERS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("sales-register", "Account Book", "Sales Register", "sales monthly columnar", () -> {
                reportsExplorerPanel.activateRoute("BOOK:SALES_REGISTER", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("purchase-register", "Account Book", "Purchase Register", "purchase monthly columnar", () -> {
                reportsExplorerPanel.activateRoute("BOOK:PURCHASE_REGISTER", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("cash-bank", "Account Book", "Cash/Bank Book(s)", "cash bank summary", () -> {
                reportsExplorerPanel.activateRoute("BOOK:CASH_BANK_SUMMARY", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("bills-receivable", "Outstandings", "Bills Receivable", "debtors ageing", () -> {
                reportsExplorerPanel.activateRoute("STATEMENT:BILLS_RECEIVABLE", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("bills-payable", "Outstandings", "Bills Payable", "creditors ageing", () -> {
                reportsExplorerPanel.activateRoute("STATEMENT:BILLS_PAYABLE", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("ledger-outstandings", "Outstandings", "Ledger Outstandings", "party bills pending", () -> {
                reportsExplorerPanel.activateRoute("STATEMENT:LEDGER_OUTSTANDINGS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("group-outstandings", "Outstandings", "Group Outstandings", "group bills pending", () -> {
                reportsExplorerPanel.activateRoute("STATEMENT:GROUP_OUTSTANDINGS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("ageing-analysis", "Outstandings", "Ageing Analysis", "overdue buckets bills", () -> {
                reportsExplorerPanel.activateRoute("STATEMENT:AGEING", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("cost-centres-report", "Statement", "Cost Centres Summary", "category breakup ledger group cost", () -> {
                reportsExplorerPanel.activateRoute("STATEMENT:COST_CENTRES", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("statistics", "Statement", "Statistics", "voucher counts masters post-dated", () -> {
                reportsExplorerPanel.activateRoute("STATEMENT:STATISTICS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("stock-query", "Inventory", "Stock Query", "360 item hsn batch atp", () -> {
                reportsExplorerPanel.activateRoute("INV_STMT:STOCK_QUERY", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("godown-summary", "Inventory", "Godown / Location Summary", "warehouse location godown", () -> {
                reportsExplorerPanel.activateRoute("INV_STMT:GODOWN_SUMMARY", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("stock-category-summary", "Inventory", "Stock Category Summary", "category inventory", () -> {
                reportsExplorerPanel.activateRoute("INV_STMT:CATEGORY_SUMMARY", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("bom-cost-estimation", "Inventory", "BOM Cost Estimation", "bom manufacturing cost margin", () -> {
                reportsExplorerPanel.activateRoute("INV_STMT:BOM_ESTIMATION", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("movement-analysis", "Inventory", "Movement Analysis", "movement group party transfer", () -> {
                reportsExplorerPanel.activateRoute("INV_BOOK:MOVEMENT_ANALYSIS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("batch-ageing", "Inventory", "Batch & Expiry Ageing", "batch expiry expired soon fresh", () -> {
                reportsExplorerPanel.activateRoute("INV_BOOK:BATCH_AGEING", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("sales-order-outstandings", "Inventory", "Sales Order Outstandings", "sales orders pending preclose", () -> {
                reportsExplorerPanel.activateRoute("INV_BOOK:SALES_ORDERS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("purchase-order-outstandings", "Inventory", "Purchase Order Outstandings", "purchase orders pending preclose", () -> {
                reportsExplorerPanel.activateRoute("INV_BOOK:PURCHASE_ORDERS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("sales-bills-pending", "Inventory", "Sales Bills Pending", "delivery note unbilled tracking", () -> {
                reportsExplorerPanel.activateRoute("INV_BOOK:SALES_BILLS_PENDING", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("purchase-bills-pending", "Inventory", "Purchase Bills Pending", "receipt note grn unbilled tracking", () -> {
                reportsExplorerPanel.activateRoute("INV_BOOK:PURCHASE_BILLS_PENDING", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("stock-transfers-register", "Inventory", "Stock Transfers Register", "stock journal manufacturing register", () -> {
                reportsExplorerPanel.activateRoute("INV_BOOK:STOCK_TRANSFERS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("physical-stock-register", "Inventory", "Physical Stock Register", "physical count variance register", () -> {
                reportsExplorerPanel.activateRoute("INV_BOOK:PHYSICAL_STOCK", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("gstr-1", "Statutory", "GSTR-1 Outward Supplies", "gst return b2b", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:GSTR_1", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("gst-uncertain", "Statutory", "GST Uncertain Transactions", "gst uncertain conflict resolve", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:GST_UNCERTAIN", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("hsn-summary", "Statutory", "HSN / SAC Summary (Phase III)", "gst hsn sac b2b b2c", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:HSN_SUMMARY", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("gstr-2b", "Statutory", "GSTR-2B Reconciliation", "gst inward itc", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:GSTR_2B", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("ims", "Statutory", "IMS Inward Workbench", "gst ims accept reject", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:IMS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("gstr-3b", "Statutory", "GSTR-3B Monthly Summary", "gst summary tax", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:GSTR_3B", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("gstr-9", "Statutory", "One-Click GSTR-9 Annual", "gst annual return", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:GSTR_9", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("einvoice", "Statutory", "e-Invoice Register (30-Day NIC)", "irn nic einvoice", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:EINVOICE", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("eway-bill", "Statutory", "e-Way Bill Register & Part-B", "ewb eway bill vehicle part-b", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:EWAY_BILL", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("tds-26q", "Statutory", "TDS Form 26Q Quarterly", "tds fvu protean 26q", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:TDS_26Q", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("tds-challan", "Statutory", "TDS Challan ITNS 281 & Mapping", "tds challan itns 281 bsr", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:TDS_CHALLAN", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("tds-outstandings", "Statutory", "TDS Outstandings (Unpaid)", "tds payable unpaid outstandings", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:TDS_OUTSTANDINGS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("tcs-27eq", "Statutory", "TCS Form 27EQ Quarterly", "tcs 27eq fvu protean", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:TCS_27EQ", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("negative-stock", "Exception", "Exception Reports (Negative Stock)", "exceptions overdue optional", () -> {
                reportsExplorerPanel.activateRoute("EXCEPTION:NEGATIVE_STOCK", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("post-dated-vouchers", "Exception", "Post-Dated Vouchers Register", "post dated future exceptions", () -> {
                reportsExplorerPanel.activateRoute("EXCEPTION:POST_DATED_VOUCHERS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("edit-log", "Audit", "MCA Edit Log Explorer (18 Entities)", "audit redline versions mca", () -> {
                reportsExplorerPanel.activateRoute("AUDIT:EDIT_LOG", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("audit-hash-chain", "Audit", "MC-AUDIT-2 Cryptographic Hash-Chain & Quarantine Console", "audit hash chain tamper quarantine forensic", () -> {
                reportsExplorerPanel.activateRoute("AUDIT:HASH_CHAIN", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("brs", "Banking", "Bank Reconciliation (Auto / Manual BRS)", "banking brs cheque statement", () -> {
                reportsExplorerPanel.activateRoute("BANKING:BRS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("brs-summary", "Banking", "Bank Reconciliation Summary (All Banks)", "banking brs summary all banks", () -> {
                reportsExplorerPanel.activateRoute("BANKING:BRS_SUMMARY", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("cheque-register", "Banking", "Cheque Register (7 Status Buckets)", "cheque register books leaves cancelled blank", () -> {
                reportsExplorerPanel.activateRoute("BANKING:CHEQUE_REGISTER", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("cheque-printing", "Banking", "Cheque Printing (CTS-2010 A/c Payee PDF)", "cheque print cts2010 dimensions payee", () -> {
                reportsExplorerPanel.activateRoute("BANKING:CHEQUE_PRINT", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("deposit-slips", "Banking", "Deposit Slips (Cash & Cheque)", "deposit slip cash denominations cheque pay-in", () -> {
                reportsExplorerPanel.activateRoute("BANKING:DEPOSIT_SLIP", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("post-dated-summary", "Banking", "Post-Dated Summary (Projected Bank Balance)", "pdc post dated projected regularize", () -> {
                reportsExplorerPanel.activateRoute("BANKING:POST_DATED", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("ocr-queue", "Banking", "OCR Document Staging Queue", "ocr document invoice staging review", () -> {
                reportsExplorerPanel.activateRoute("BANKING:OCR_STAGING", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            new GoToDestination("create-voucher", "Action", "Create Voucher", "journal sales payment receipt", () ->
                showView(VIEW_VOUCHER_ENTRY)
            ),
            new GoToDestination("create-ledger", "Master", "Create Ledger", "master account create", () -> {
                mastersPanel.activateRoute("MASTER_CREATE:LEDGER");
                showView(VIEW_MASTERS);
            }),
            new GoToDestination("alter-ledger", "Master", "Alter Ledger", "master account edit", () -> {
                mastersPanel.activateRoute("MASTER_ALTER:LEDGER");
                showView(VIEW_MASTERS);
            }),
            new GoToDestination("coa-tree", "Master", "Chart of Accounts Tree", "groups 28 ledgers", () -> {
                mastersPanel.activateRoute("MASTER:COA_TREE");
                showView(VIEW_MASTERS);
            }),
            new GoToDestination("create-stock-item", "Master", "Create Stock Item", "inventory master item", () -> {
                mastersPanel.activateRoute("MASTER_CREATE:STOCK_ITEM");
                showView(VIEW_MASTERS);
            }),
            new GoToDestination("f11-features", "Company", "F11: Company Features", "gst tds inventory billwise", this::openF11CompanyFeaturesModal),
            new GoToDestination("f12-configure", "Company", "F12: Screen Configuration", "configure display options", this::openF12ConfigureModal),
            new GoToDestination("preferences", "Utility", "Appearance, Scaling & Keyboard Preferences", "theme dark scale", () ->
                showView(VIEW_PREFERENCES_AND_HELP)
            ),
            new GoToDestination("devices", "Utility", "Local Print & Device Console", "printer scale barcode spooler", () ->
                showView(VIEW_DEVICE_CONSOLE)
            ),
            // Wave 8 Alt+G Go To Destinations (SHORTCUT_SPEC §4, W8-SWG-006)
            new GoToDestination("goto.migration.1800", "Data Exchange", "Native .1800 Company Migration",
                "1800 migrate legacy proof zero variance", () -> {
                    reportsExplorerPanel.activateRoute("EXCHANGE:LEGACY_1800", this::loadTrialBalanceFromServerIfConnected);
                    showView(VIEW_REPORTS_EXPLORER);
                }),
            new GoToDestination("goto.exchange.spreadsheet", "Data Exchange", "7-Step Guided Spreadsheet Importer",
                "excel xlsx csv ods template map", () -> {
                    reportsExplorerPanel.activateRoute("EXCHANGE:SPREADSHEET", this::loadTrialBalanceFromServerIfConnected);
                    showView(VIEW_REPORTS_EXPLORER);
                }),
            new GoToDestination("goto.exchange.xmlJson", "Data Exchange", "XML <ENVELOPE> & JSONEx Exchange",
                "xml jsonex envelope export import", () -> {
                    reportsExplorerPanel.activateRoute("EXCHANGE:XML_JSON", this::loadTrialBalanceFromServerIfConnected);
                    showView(VIEW_REPORTS_EXPLORER);
                }),
            new GoToDestination("goto.exchange.exceptions", "Data Exchange", "Import Exceptions & Sync Rules",
                "exception sync retry resolve", () -> {
                    reportsExplorerPanel.activateRoute("EXCHANGE:EXCEPTIONS", this::loadTrialBalanceFromServerIfConnected);
                    showView(VIEW_REPORTS_EXPLORER);
                }),
            new GoToDestination("goto.extension.workbench", "Extensions", "Extensions & FEEL / DMN Workbench",
                "custom field dmn feel package odbc", () -> {
                    reportsExplorerPanel.activateRoute("EXTENSION:WORKBENCH", this::loadTrialBalanceFromServerIfConnected);
                    showView(VIEW_REPORTS_EXPLORER);
                }),
            new GoToDestination("goto.extension.tdl", "Extensions", "Static .tdl Importer & Parity Matrix",
                "tdl parity matrix static analyze", () -> {
                    reportsExplorerPanel.activateRoute("EXTENSION:TDL_IMPORTER", this::loadTrialBalanceFromServerIfConnected);
                    showView(VIEW_REPORTS_EXPLORER);
                }),
            new GoToDestination("goto.admin.users", "Admin & Security", "Users, Roles & Security Console",
                "principal rbac grant user password", () -> {
                    reportsExplorerPanel.activateRoute("ADMIN:CONSOLE", this::loadTrialBalanceFromServerIfConnected);
                    showView(VIEW_REPORTS_EXPLORER);
                }),
            new GoToDestination("goto.admin.serviceKeys", "Admin & Security", "Service API Keys, Passkeys & OIDC",
                "api key passkey webauthn oidc totp mfa", () -> {
                    reportsExplorerPanel.activateRoute("ADMIN:SECURITY_KEYS", this::loadTrialBalanceFromServerIfConnected);
                    showView(VIEW_REPORTS_EXPLORER);
                }),
            new GoToDestination("goto.admin.periodLocks", "Admin & Security", "Fiscal Years & Period Locks",
                "lock period soft closed fy reopen", () -> {
                    reportsExplorerPanel.activateRoute("ADMIN:PERIOD_LOCKS", this::loadTrialBalanceFromServerIfConnected);
                    showView(VIEW_REPORTS_EXPLORER);
                }),
            new GoToDestination("goto.data.backup", "Data Operations", "Company Backup & Restore",
                "backup restore mcbak sha256", () -> {
                    reportsExplorerPanel.activateRoute("DATA:BACKUP", this::loadTrialBalanceFromServerIfConnected);
                    showView(VIEW_REPORTS_EXPLORER);
                }),
            new GoToDestination("goto.data.split", "Data Operations", "Split Financial Year",
                "split fy carry forward opening", () -> {
                    reportsExplorerPanel.activateRoute("DATA:SPLIT", this::loadTrialBalanceFromServerIfConnected);
                    showView(VIEW_REPORTS_EXPLORER);
                }),
            new GoToDestination("goto.data.verify", "Data Operations", "Verify & Repair Company Data",
                "verify repair rewrite integrity audit", () -> {
                    reportsExplorerPanel.activateRoute("DATA:VERIFY", this::loadTrialBalanceFromServerIfConnected);
                    showView(VIEW_REPORTS_EXPLORER);
                })
        ));
        if (isSessionSuperAdmin()) {
            destinations.add(new GoToDestination(
                "gov-vault",
                "Vault",
                "Connected Portals & Banking Vault (SUPER_ADMIN)",
                "government vault connected banking icici hdfc axis sbi step-up tink",
                this::openGovernmentVaultIfSuperAdmin
            ));
        }
        return List.copyOf(destinations);
    }

    private void pushCurrentFrameOntoGoToStack(Component focusOwnerOrNull) {
        pushCurrentFrameOntoGoToStack(focusOwnerOrNull, false, -1);
    }

    private void pushCurrentFrameOntoGoToStack(
        Component focusOwnerOrNull,
        boolean preserveReportState,
        int restoredReportRow
    ) {
        goToStack.push(new SavedGoToFrameState(
            activeViewName,
            activeMasterRoute,
            reportsExplorerPanel.currentRoute(),
            voucherLedgerField.getText(),
            voucherDebitField.getText(),
            voucherCreditField.getText(),
            voucherNarrationField.getText(),
            voucherDraftDirty,
            activeVoucherType,
            focusOwnerOrNull,
            preserveReportState,
            restoredReportRow
        ));
    }

    /**
     * Non-destructive {@code Alt+G Go To} navigation: pushes current view, focus component, and
     * dirty voucher draft onto the bounded depth-8 stack so {@code Esc} restores exact state!
     */
    public void triggerGoToOverlay(String targetViewName) {
        triggerGoToOverlay(targetViewName, KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner());
    }

    public void triggerGoToOverlay(String targetViewName, Component originatingFocusComponent) {
        if (goToStack.size() >= MAX_GOTO_STACK_DEPTH) {
            statusBannerLabel.setText(
                "Go To stack limit reached (" + MAX_GOTO_STACK_DEPTH + "/" + MAX_GOTO_STACK_DEPTH + "). Press Esc to unwind."
            );
            return;
        }
        pushCurrentFrameOntoGoToStack(originatingFocusComponent);
        showView(targetViewName);
        if (VIEW_TRIAL_BALANCE.equals(targetViewName)) {
            loadTrialBalanceFromServerIfConnected();
        } else if (VIEW_DAY_BOOK.equals(targetViewName)) {
            loadDayBookFromServerIfConnected();
        }
        statusBannerLabel.setText(
            "Go To -> " + targetViewName + " (stack " + goToStack.size() + "/" + MAX_GOTO_STACK_DEPTH + ", Esc returns)"
        );
    }

    /**
     * Direct {@code Ctrl+G Switch To} navigation: invokes the 3-way {@code editor.dirty} modal
     * ({@code Save draft S/s}, {@code Discard D/d}, {@code Stay T/t}) when leaving a dirty editor!
     */
    public void triggerSwitchTo(String targetViewName) {
        if (isCurrentEditorDirty()) {
            openEditorDirtyModal(targetViewName);
            return;
        }
        goToStack.clear();
        showView(targetViewName);
    }

    public long openEditorDirtyModal(String destinationView) {
        return openEditorDirtyModalWithAction(() -> showView(destinationView));
    }

    public long openEditorDirtyModalWithAction(Runnable proceedAfterSaveOrDiscard) {
        this.pendingDirtyProceedAction = proceedAfterSaveOrDiscard;
        boolean masterFormDirty = VIEW_MASTERS.equals(activeViewName) && mastersPanel.isFormDirty();
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "editor.dirty", "en-GB", "journal.saveDraft", "Save draft", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "voucher.create", () -> true,
                () -> {
                    if (masterFormDirty) {
                        mastersPanel.submitActiveMasterCreateOrAlter(() -> {
                            Runnable next = pendingDirtyProceedAction;
                            pendingDirtyProceedAction = null;
                            commandRegistry.markMutationCompleted("journal.saveDraft");
                            if ("editor.dirty".equals(commandRegistry.activeModalContextId().orElse(null))) {
                                closeModal("editor.dirty");
                            }
                            if (next != null) {
                                next.run();
                            }
                        });
                    } else {
                        submitVoucherSaveOrAccept(null, "editor.dirty", "journal.saveDraft");
                    }
                }
            ),
            new ModalActionSpec(
                "editor.dirty", "en-GB", "editor.discard", "Discard", 'd', 'D',
                KeyStroke.getKeyStroke("ctrl shift D"), StateTokenRole.ACTION_DANGER,
                "mc.icon.discard-draft", "authenticated", () -> true,
                () -> {
                    if (masterFormDirty) {
                        mastersPanel.clearDirtyAndReset();
                    } else {
                        voucherDraftDirty = false;
                        voucherDebitField.setText("0.00");
                        voucherCreditField.setText("0.00");
                    }
                    Runnable next = pendingDirtyProceedAction;
                    pendingDirtyProceedAction = null;
                    closeModal("editor.dirty");
                    if (next != null) {
                        next.run();
                    }
                }
            ),
            new ModalActionSpec(
                "editor.dirty", "en-GB", "editor.stay", "Stay", 't', 'T',
                KeyStroke.getKeyStroke("ctrl shift T"), StateTokenRole.ACTION_SECONDARY,
                null, "authenticated", () -> true,
                () -> {
                    pendingDirtyProceedAction = null;
                    closeModal("editor.dirty");
                }
            )
        );
        return openModal(
            "editor.dirty",
            masterFormDirty ? "Unsaved Master Changes" : "Unsaved Voucher Changes",
            specs
        );
    }

    public void submitVoucherSaveOrAccept(
        String destinationViewAfterSaveOrNull,
        String modalToCloseOnSuccessOrNull,
        String mutationCommandId
    ) {
        if (!voucherLedgerCombo.options().isEmpty()
            && !voucherLedgerField.getText().isBlank()
            && !voucherLedgerCombo.validateStrictBeforeSubmit()) {
            statusBannerLabel.setText(voucherLedgerCombo.lastSpellingErrorMessage());
            commandRegistry.markMutationCompleted(mutationCommandId);
            return;
        }
        String action = "voucher.accept".equals(mutationCommandId) || "journal.post".equals(mutationCommandId)
            ? "POST"
            : "SAVE_DRAFT";
        if (!voucherDebitField.getText().isBlank() || !voucherCreditField.getText().isBlank()) {
            BigDecimal dr = parseFormattedDecimal(voucherDebitField.getText());
            BigDecimal cr = parseFormattedDecimal(voucherCreditField.getText());
            voucherDebitField.setText(dr.toPlainString());
            voucherCreditField.setText(cr.toPlainString());
        }
        if (!voucherNarrationField.getText().isBlank()) {
            lastCommittedNarration = voucherNarrationField.getText().trim();
        }
        if (sessionCoordinator != null && epochGuard.activeCompanyId() != null) {
            UUID companyId = epochGuard.activeCompanyId();
            UUID existingVoucherId = voucherEntryPanel.loadedVoucherId() != null
                ? voucherEntryPanel.loadedVoucherId()
                : sessionCoordinator.activeVoucherId().orElse(null);
            UpsertVoucherCommand cmd;
            try {
                cmd = voucherEntryPanel.buildUpsertVoucherCommand(
                    action, sessionCoordinator.activeVoucherDate(), existingVoucherId != null
                );
            } catch (IllegalArgumentException ex) {
                commandRegistry.markMutationCompleted(mutationCommandId);
                if (modalToCloseOnSuccessOrNull != null
                    && modalToCloseOnSuccessOrNull.equals(commandRegistry.activeModalContextId().orElse(null))) {
                    closeModal(modalToCloseOnSuccessOrNull);
                }
                statusBannerLabel.setText("Validation error: " + ex.getMessage());
                openErrorRecoverableModal(ex.getMessage(), false, null);
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            java.util.concurrent.CompletableFuture<VersionedResponse<VoucherDto>> call;
            if (existingVoucherId != null) {
                String ifMatch = voucherEntryPanel.loadedEtag() != null && !voucherEntryPanel.loadedEtag().isBlank()
                    ? voucherEntryPanel.loadedEtag()
                    : sessionCoordinator.activeVoucherEtag().orElse("\"1\"");
                call = sessionCoordinator.apiClient().updateVoucher(
                    companyId, existingVoucherId, cmd, ifMatch, UUID.randomUUID()
                );
            } else {
                call = sessionCoordinator.apiClient().createVoucher(
                    companyId, cmd, UUID.randomUUID()
                );
            }
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                call,
                resp -> {
                    VoucherDto saved = resp.body();
                    String nextEtag = resp.etag() != null && !resp.etag().isBlank()
                        ? resp.etag()
                        : "\"v" + saved.versionNo() + "\"";
                    sessionCoordinator.setActiveVoucherContext(saved.id(), nextEtag);
                    voucherEntryPanel.setLoadedVoucherMeta(saved.id(), saved.versionNo(), nextEtag);
                    if (saved.voucherNumber() != null && !saved.voucherNumber().isBlank()) {
                        voucherNumberField.setText(saved.voucherNumber());
                    }
                    voucherDraftDirty = false;
                    commandRegistry.markMutationCompleted(mutationCommandId);
                    statusBannerLabel.setText(
                        "POST".equals(action)
                            ? "Voucher saved (" + saved.status() + ") — #" + saved.voucherNumber()
                            : "Draft saved (" + saved.status() + ") — #" + saved.voucherNumber()
                    );
                    if (modalToCloseOnSuccessOrNull != null
                        && modalToCloseOnSuccessOrNull.equals(commandRegistry.activeModalContextId().orElse(null))) {
                        closeModal(modalToCloseOnSuccessOrNull);
                    }
                    if (destinationViewAfterSaveOrNull != null) {
                        pendingDirtyProceedAction = null;
                        showView(destinationViewAfterSaveOrNull);
                    } else if ("editor.dirty".equals(modalToCloseOnSuccessOrNull) && pendingDirtyProceedAction != null) {
                        Runnable next = pendingDirtyProceedAction;
                        pendingDirtyProceedAction = null;
                        next.run();
                    }
                },
                err -> handleVoucherMutationFailure(err, modalToCloseOnSuccessOrNull, mutationCommandId),
                null
            );
            return;
        }
        // Offline headless validation path (no connected server)
        flushAndValidateVoucherAmounts();
        voucherDraftDirty = false;
        commandRegistry.markMutationCompleted(mutationCommandId);
        statusBannerLabel.setText("voucher.accept".equals(mutationCommandId) ? "Voucher accepted" : "Draft saved");
        if (modalToCloseOnSuccessOrNull != null
            && modalToCloseOnSuccessOrNull.equals(commandRegistry.activeModalContextId().orElse(null))) {
            closeModal(modalToCloseOnSuccessOrNull);
        }
        if (destinationViewAfterSaveOrNull != null) {
            pendingDirtyProceedAction = null;
            showView(destinationViewAfterSaveOrNull);
        } else if ("editor.dirty".equals(modalToCloseOnSuccessOrNull) && pendingDirtyProceedAction != null) {
            Runnable next = pendingDirtyProceedAction;
            pendingDirtyProceedAction = null;
            next.run();
        }
    }

    private void handleVoucherMutationFailure(
        Throwable err,
        String activeModalToDismissOrNull,
        String mutationCommandId
    ) {
        this.voucherDraftDirty = true;
        if (activeModalToDismissOrNull != null
            && activeModalToDismissOrNull.equals(commandRegistry.activeModalContextId().orElse(null))) {
            closeModal(activeModalToDismissOrNull);
        }
        if (err instanceof UncertainTransportException uncertain) {
            if (sessionCoordinator != null) {
                sessionCoordinator.recordUncertainIntention(uncertain.intention());
            }
            openRequestUncertainModal(
                () -> sessionCoordinator != null && sessionCoordinator.isUncertainStatusChecked(),
                () -> {
                    if (sessionCoordinator != null) {
                        sessionCoordinator.markUncertainStatusChecked();
                        if (epochGuard.activeCompanyId() != null && sessionCoordinator.activeVoucherId().isPresent()) {
                            UUID cid = epochGuard.activeCompanyId();
                            UUID vid = sessionCoordinator.activeVoucherId().get();
                            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                            DesktopApiClient.deliverOnEdtIfCurrent(
                                epochGuard,
                                snap,
                                sessionCoordinator.apiClient().getVoucher(cid, vid),
                                resp -> sessionCoordinator.setActiveVoucherContext(resp.body().id(), resp.etag()),
                                e -> { },
                                null
                            );
                        }
                    }
                    if (currentModalButtons.size() > 1) {
                        currentModalButtons.get(1).setEnabled(true);
                    }
                    statusBannerLabel.setText("Status checked for " + uncertain.intention().idempotencyKey());
                },
                () -> {
                    if (sessionCoordinator != null) {
                        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                        DesktopApiClient.deliverOnEdtIfCurrent(
                            epochGuard,
                            snap,
                            sessionCoordinator.apiClient().retryUncertainMutation(uncertain.intention(), VoucherDto.class),
                            resp -> {
                                sessionCoordinator.setActiveVoucherContext(resp.body().id(), resp.etag());
                                sessionCoordinator.clearUncertainIntention();
                                voucherDraftDirty = false;
                                if (mutationCommandId != null) {
                                    commandRegistry.markMutationCompleted(mutationCommandId);
                                }
                                statusBannerLabel.setText("Retried original intention " + uncertain.intention().idempotencyKey());
                            },
                            retryErr -> statusBannerLabel.setText("Retry failed: " + retryErr.getMessage()),
                            null
                        );
                        return;
                    }
                    if (mutationCommandId != null) {
                        commandRegistry.markMutationCompleted(mutationCommandId);
                    }
                    statusBannerLabel.setText("Retried original intention " + uncertain.intention().idempotencyKey());
                }
            );
            return;
        }
        if (mutationCommandId != null) {
            commandRegistry.markMutationCompleted(mutationCommandId);
        }
        if (err instanceof ApiProblemException prob) {
            boolean retryable = !prob.isStaleOptimisticLock() && prob.statusCode() >= 500;
            statusBannerLabel.setText("Error: " + prob.errorCode());
            openErrorRecoverableModal(
                prob.errorCode() + " (" + prob.statusCode() + "): " + prob.title(),
                retryable,
                null
            );
            return;
        }
        openErrorRecoverableModal(err.getMessage(), false, null);
    }

    /**
     * Parses Indian/standard grouped amounts (e.g. {@code "12,500.00"}) into exact {@link BigDecimal}
     * and flushes active text inputs before {@code Ctrl+A} voucher submission (UM-110-02).
     */
    public static BigDecimal parseFormattedDecimal(String rawInput) {
        if (rawInput == null || rawInput.isBlank()) {
            return BigDecimal.ZERO.setScale(2);
        }
        String sanitized = rawInput.replace("\u20B9", "").replace(",", "").trim();
        return new BigDecimal(sanitized);
    }

    public BigDecimal flushAndValidateVoucherAmounts() {
        BigDecimal dr = parseFormattedDecimal(voucherDebitField.getText());
        BigDecimal cr = parseFormattedDecimal(voucherCreditField.getText());
        voucherDebitField.setText(dr.toPlainString());
        voucherCreditField.setText(cr.toPlainString());
        if (dr.signum() <= 0 || dr.compareTo(cr) != 0) {
            throw new IllegalArgumentException(
                "Double-entry voucher requires positive balanced Debit (" + dr.toPlainString()
                    + ") and Credit (" + cr.toPlainString() + ")."
            );
        }
        if (!voucherNarrationField.getText().isBlank()) {
            lastCommittedNarration = voucherNarrationField.getText().trim();
        }
        return dr;
    }

    public String resolveContextualHelpIdForCurrentState() {
        Optional<String> activeModal = commandRegistry.activeModalContextId();
        if (activeModal.isPresent()) {
            return switch (activeModal.get()) {
                case "request.uncertain" -> "HELP-110-014";
                case "journal.approveConfirm" -> "HELP-110-012";
                case "journal.postConfirm" -> "HELP-110-013";
                case "editor.dirty" -> "HELP-110-011";
                case "context.dateDialog" -> "HELP-110-009";
                case "report.filters" -> "HELP-110-016";
                case "report.output", "print.configure" -> "HELP-110-017";
                case "keyboard.settings" -> "HELP-110-006";
                case "preferences.conflict" -> "HELP-110-004";
                case "company.initial", "company.pick", "company.features", "f11.companyFeatures", "company.configure" -> "HELP-110-007";
                case "ledger.lookup", "ledger.create" -> "HELP-110-008";
                case "error.recoverable", "message.details" -> "HELP-110-015";
                case "banking.brs", "banking.statementImport", "banking.brsConfigure", "banking.brsCreateVoucher",
                    "banking.chequeRegister", "banking.chequeBookCreate", "banking.chequeStatus",
                    "banking.chequePrintConfig", "banking.depositSlip", "banking.postDated", "banking.pdcRegularize",
                    "banking.ocrStaging", "banking.ocrReview", "banking.ocrReject",
                    "government.vault", "government.stepUp", "government.profileEditor", "government.credentialStage",
                    "government.disableConfirm", "government.bankLedgerLink" -> "HELP-110-018";
                case "migration.stage1800" -> "HELP-W8-001";
                case "spreadsheet.wizard" -> "HELP-W8-002";
                case "exchange.importExport" -> "HELP-W8-003";
                case "extension.workbench", "extension.tdlImport" -> "HELP-W8-004";
                case "admin.principals", "admin.serviceKeys", "admin.periodLocks",
                    "data.backupRestore", "data.splitVerifyRepair" -> "HELP-W8-005";
                default -> "HELP-110-026";
            };
        }
        if (VIEW_REPORTS_EXPLORER.equals(activeViewName)) {
            String route = reportsExplorerPanel.currentRoute();
            if ("EXCHANGE:LEGACY_1800".equals(route)) {
                return "HELP-W8-001";
            }
            if ("EXCHANGE:SPREADSHEET".equals(route) || "EXCHANGE:TEMPLATES".equals(route)) {
                return "HELP-W8-002";
            }
            if (route.startsWith("EXCHANGE:")) {
                return "HELP-W8-003";
            }
            if (route.startsWith("EXTENSION:")) {
                return "HELP-W8-004";
            }
            if (route.startsWith("ADMIN:") || route.startsWith("DATA:") || "AUDIT:SECURITY_ROLES".equals(route)) {
                return "HELP-W8-005";
            }
        }
        if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && reportsExplorerPanel.currentRoute().startsWith("STAT_REPORT:")) {
            return "HELP-110-022";
        }
        if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && (reportsExplorerPanel.currentRoute().startsWith("BANKING:")
                || "AUDIT:GOV_INTEGRATIONS".equals(reportsExplorerPanel.currentRoute()))) {
            return "HELP-110-018";
        }
        return switch (activeViewName) {
            case VIEW_COMPANY_SELECTOR, VIEW_COMPANY_CREATE, VIEW_COMPANY_ALTER -> "HELP-110-007";
            case VIEW_MASTERS -> "HELP-110-008";
            case VIEW_VOUCHER_ENTRY -> "HELP-110-010";
            case VIEW_DAY_BOOK, VIEW_TRIAL_BALANCE, VIEW_REPORTS_EXPLORER -> "HELP-110-016";
            case VIEW_PREFERENCES_AND_HELP -> "HELP-110-001";
            case VIEW_DEVICE_CONSOLE -> "HELP-110-027";
            default -> "HELP-110-026";
        };
    }

    public ContextualHelpCatalog.HelpEntry openContextualHelpForCurrentScreen() {
        String resolvedId = resolveContextualHelpIdForCurrentState();
        String controlLabel = commandRegistry.activeModalContextId().orElse(activeViewName);
        return openHelpForContext(resolvedId, controlLabel);
    }

    public ContextualHelpCatalog.HelpEntry openHelpForContext(String helpIdOrKey, String controlLabel) {
        if (helpReturnFocusComponent == null) {
            helpReturnFocusComponent = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        }
        ContextualHelpCatalog.HelpEntry entry = helpCatalog.openHelpOverlay(helpIdOrKey, controlLabel);
        helpOverlayTitleLabel.setText(entry.helpId() + " — " + entry.title());
        helpOverlayBodyLabel.setText(entry.shortText() + " " + entry.instructions());
        helpOverlayPanel.setVisible(true);
        helpOverlayPanel.revalidate();
        return entry;
    }

    /**
     * Handles {@code Escape} following exact 6-layer unwind priority (Doc 59, GAP-W1-SWG-009):
     * 1. Contextual Help Overlay (HELP-A: restores focus; never cancels underlying modal or draft)
     * 2. Open Dropdown / Top Menu / JComboBox popup
     * 3. Topmost Modal Dialog ({@code request.uncertain} STRICT NO-OP; {@code company.initial}
     *    non-dismissing when no active company; {@code editor.dirty} treats Esc as Stay)
     * 4. Active {@code Alt+G Go To} return stack (restores view, route, dirty draft, and focus)
     * 5. Gateway cascading sub-menu step-back ({@code Level 3 -> Level 2 -> Level 1})
     * 6. Dirty voucher form guard or return to Gateway
     */
    public void handleEscapeKey() {
        // Layer 1: Contextual Help overlay
        if (helpCatalog.dismissTopmostHelpOnEscape()) {
            helpOverlayPanel.setVisible(false);
            if (helpReturnFocusComponent != null) {
                helpReturnFocusComponent.requestFocusInWindow();
                lastRestoredFocusComponent = helpReturnFocusComponent;
                helpReturnFocusComponent = null;
            }
            statusBannerLabel.setText("Help closed");
            return;
        }

        // Layer 2: Open JMenu / popup / JComboBox dropdown
        if (dismissOpenDropdownOrMenuPopup()) {
            statusBannerLabel.setText("Closed open dropdown");
            return;
        }

        // Layer 3: Topmost Modal dialog
        Optional<String> activeModalOpt = commandRegistry.activeModalContextId();
        if (activeModalOpt.isPresent()) {
            String activeModal = activeModalOpt.get();
            if ("request.uncertain".equals(activeModal)) {
                statusBannerLabel.setText("Reconcile uncertain outcome before dismissing");
                return;
            }
            if ("company.initial".equals(activeModal) && epochGuard.activeCompanyId() == null) {
                statusBannerLabel.setText("Select an active company to continue");
                return;
            }
            if ("editor.dirty".equals(activeModal)) {
                pendingDirtyProceedAction = null;
                closeModal("editor.dirty");
                statusBannerLabel.setText("Stayed in voucher editor");
                return;
            }
            closeModal(activeModal);
            return;
        }

        // Layer 4: Report drill-down unwind (Level 4 -> 3 -> 2 -> 1) OR Alt+G Go To stack
        if (VIEW_TRIAL_BALANCE.equals(activeViewName) && stepUpTrialBalanceDrillDown()) {
            return;
        }
        if (VIEW_REPORTS_EXPLORER.equals(activeViewName) && reportsExplorerPanel.stepUpDrillDown()) {
            return;
        }
        if (!goToStack.isEmpty()) {
            SavedGoToFrameState restored = goToStack.pop();
            this.activeMasterRoute = restored.masterRoute();
            this.activeVoucherType = restored.voucherType();
            this.activeVoucherTypeLabel.setText(restored.voucherType());
            if (VIEW_REPORTS_EXPLORER.equals(restored.viewName())
                && !restored.preserveReportState()
                && restored.reportRoute() != null && !restored.reportRoute().isBlank()) {
                reportsExplorerPanel.activateRoute(restored.reportRoute(), this::loadTrialBalanceFromServerIfConnected);
            }
            showView(restored.viewName());
            if (VIEW_REPORTS_EXPLORER.equals(restored.viewName())
                && restored.preserveReportState()
                && restored.restoredReportRow() >= 0
                && restored.restoredReportRow() < reportsExplorerPanel.reportTable().getRowCount()) {
                reportsExplorerPanel.reportTable().setRowSelectionInterval(
                    restored.restoredReportRow(),
                    restored.restoredReportRow()
                );
            }
            this.voucherLedgerField.setText(restored.ledgerText());
            this.voucherDebitField.setText(restored.debitText());
            this.voucherCreditField.setText(restored.creditText());
            this.voucherNarrationField.setText(restored.narrationText());
            this.voucherDraftDirty = restored.dirty();
            if (restored.focusedComponent() != null) {
                restored.focusedComponent().requestFocusInWindow();
                this.lastRestoredFocusComponent = restored.focusedComponent();
            }
            statusBannerLabel.setText("Restored draft from Go To stack");
            return;
        }

        // Layer 5: Gateway cascading sub-menu step-back (Level 3 -> Level 2 -> Level 1)
        if (VIEW_GATEWAY.equals(activeViewName) && gatewayTree.stepBackOnEscape()) {
            gatewayBreadcrumbLabel.setText(gatewayTree.breadcrumbPath());
            rebuildGatewayMenuButtons();
            return;
        }

        // Layer 6: Dirty Form Guard or return to Gateway
        if (isCurrentEditorDirty()) {
            openEditorDirtyModal(VIEW_GATEWAY);
            return;
        }
        if (!VIEW_GATEWAY.equals(activeViewName)) {
            showView(VIEW_GATEWAY);
        }
    }

    private boolean dismissOpenDropdownOrMenuPopup() {
        boolean dismissed = false;
        if (MenuSelectionManager.defaultManager().getSelectedPath().length > 0) {
            MenuSelectionManager.defaultManager().clearSelectedPath();
            dismissed = true;
        }
        if (topMenuDropdownOpen) {
            topMenuDropdownOpen = false;
            dismissed = true;
        }
        Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        StrictMasterComboBox strictOwner = StrictMasterComboBox.findOwner(focusOwner);
        if (strictOwner != null && strictOwner.isDropdownPopupVisible()) {
            strictOwner.hideDropdownPopup();
            dismissed = true;
        }
        if (voucherLedgerCombo.isDropdownPopupVisible()) {
            voucherLedgerCombo.hideDropdownPopup();
            dismissed = true;
        }
        for (StrictMasterComboBox comboBox : List.of(
            voucherEntryPanel.singleAccountCombo(),
            voucherEntryPanel.partyLedgerCombo(),
            voucherEntryPanel.salesPurchaseLedgerCombo()
        )) {
            if (comboBox.isDropdownPopupVisible()) {
                comboBox.hideDropdownPopup();
                dismissed = true;
            }
        }
        JComboBox<?> combo = findAncestorComboBox(focusOwner);
        if (combo != null && combo.isPopupVisible()) {
            combo.hidePopup();
            dismissed = true;
        }
        return dismissed;
    }

    private static JComboBox<?> findAncestorComboBox(Component component) {
        Component cursor = component;
        while (cursor != null) {
            if (cursor instanceof JComboBox<?> cb) {
                return cb;
            }
            cursor = cursor.getParent();
        }
        return null;
    }

    public void showView(String viewName) {
        Objects.requireNonNull(viewName, "viewName must not be null");
        String cardKey = VIEW_COMPANY_ALTER.equals(viewName) ? VIEW_COMPANY_CREATE : viewName;
        cardLayout.show(cardHost, cardKey);
        this.activeViewName = viewName;
        this.topMenuDropdownOpen = false;
        String effectiveEpochViewId = switch (viewName) {
            case VIEW_MASTERS -> mastersPanel.currentRoute();
            case VIEW_REPORTS_EXPLORER -> reportsExplorerPanel.currentRoute();
            default -> viewName;
        };
        if (!effectiveEpochViewId.equals(epochGuard.activeViewId())) {
            epochGuard.onViewChanged(effectiveEpochViewId);
        }
        if (VIEW_COMPANY_SELECTOR.equals(viewName)) {
            loadCompaniesFromServerIfConnected();
        } else if (VIEW_VOUCHER_ENTRY.equals(viewName)) {
            loadVoucherLedgersIfConnected();
        } else if (VIEW_DAY_BOOK.equals(viewName)) {
            loadDayBookFromServerIfConnected();
        }
        this.activeViewBadge.setText(switch (viewName) {
            case VIEW_GATEWAY -> "Gateway of MoneyCraft";
            case VIEW_COMPANY_SELECTOR -> "Select Company";
            case VIEW_COMPANY_CREATE -> "Create Company";
            case VIEW_COMPANY_ALTER -> "Alter Company";
            case VIEW_MASTERS -> "Accounting & Inventory Masters";
            case VIEW_VOUCHER_ENTRY -> "Voucher Entry (" + activeVoucherType() + ")";
            case VIEW_DAY_BOOK -> "Day Book";
            case VIEW_TRIAL_BALANCE -> "Trial Balance";
            case VIEW_REPORTS_EXPLORER -> activeReportRouteLabel.getText();
            case VIEW_PREFERENCES_AND_HELP -> "Appearance, Scaling & Keyboard Preferences";
            case VIEW_DEVICE_CONSOLE -> "Local Print & Device Console";
            default -> viewName;
        });
    }

    public void selectVoucherType(String voucherTypeName) {
        selectVoucherType(voucherTypeName, null);
    }

    public void selectVoucherType(String voucherTypeName, MasterDtos.VoucherTypeDto explicitDtoOrNull) {
        if (explicitDtoOrNull == null && !voucherEntryPanel.supportsVoucherTypeName(voucherTypeName)) {
            throw new IllegalArgumentException("Unknown voucher type: " + voucherTypeName);
        }
        if (VIEW_VOUCHER_ENTRY.equals(activeViewName)
            && voucherDraftDirty
            && !voucherTypeName.equalsIgnoreCase(voucherEntryPanel.activeVoucherTypeName())) {
            openEditorDirtyModalWithAction(() -> applyVoucherTypeImmediate(voucherTypeName, explicitDtoOrNull));
            return;
        }
        applyVoucherTypeImmediate(voucherTypeName, explicitDtoOrNull);
    }

    private void applyVoucherTypeImmediate(String voucherTypeName, MasterDtos.VoucherTypeDto explicitDtoOrNull) {
        if (voucherEntryPanel.loadedVoucherId() != null && sessionCoordinator != null) {
            sessionCoordinator.clearActiveVoucherContext();
        }
        voucherEntryPanel.applyVoucherType(voucherTypeName, explicitDtoOrNull);
        this.activeVoucherType = voucherEntryPanel.activeVoucherTypeName();
        showView(VIEW_VOUCHER_ENTRY);
        fetchNextVoucherNumberPreviewIfConnected();
    }

    private void fetchNextVoucherNumberPreviewIfConnected() {
        if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            return;
        }
        if (voucherEntryPanel.loadedVoucherId() != null) {
            return;
        }
        UUID cid = epochGuard.activeCompanyId();
        MasterDtos.VoucherTypeDto vt = voucherEntryPanel.activeVoucherTypeDto();
        UUID vtId = vt != null ? vt.id() : null;
        String vtName = voucherEntryPanel.activeVoucherTypeName();
        LocalDate vchDate = parseFlexibleLocalDate(voucherEntryPanel.voucherDateField().getText());
        if (vchDate == null) {
            vchDate = sessionCoordinator.activeVoucherDate();
        }
        UUID gstRegId = voucherEntryPanel.selectedCompanyGstinId();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            sessionCoordinator.apiClient().getNextVoucherNumberTyped(cid, vtId, vtName, vchDate, gstRegId),
            voucherEntryPanel::applyNextNumberPreview,
            err -> { },
            null
        );
    }

    public void populateCompanies(List<CompanyDto> companies) {
        loadedCompanies.clear();
        if (companies != null) {
            loadedCompanies.addAll(companies);
        }
        rebuildCompanyTableFromLoadedList();
    }

    public void populateTrialBalanceRows(List<TrialBalanceRowDto> rows) {
        runOnEdtNow(() -> {
            this.trialBalanceRenderedHeaders = new String[]{"Account", "Opening Dr", "Opening Cr", "Closing Dr", "Closing Cr"};
            trialBalanceTableModel.setColumnIdentifiers(trialBalanceRenderedHeaders);
            trialBalanceTableModel.setRowCount(0);
            fullTrialBalanceRows.clear();
            visibleTrialBalanceRows.clear();
            trialBalanceHasGrandTotalFooter = false;
            int idx = 0;
            for (TrialBalanceRowDto row : rows) {
                Object[] cells = new Object[]{
                    row.displayName(),
                    safeAmountText(row.openingDebit()),
                    safeAmountText(row.openingCredit()),
                    safeAmountText(row.closingDebit()),
                    safeAmountText(row.closingCredit())
                };
                trialBalanceTableModel.addRow(cells);
                UUID grpId = row.effectiveGroupId();
                UUID ldgId = row.effectiveLedgerId();
                String key = (ldgId != null ? "LDG:" + ldgId : (grpId != null ? "GRP:" + grpId : "ROW:" + idx));
                FinancialReportRenderer.FinancialRow finRow = new FinancialReportRenderer.FinancialRow(
                    key,
                    ldgId != null ? FinancialReportRenderer.RowKind.LEDGER : FinancialReportRenderer.RowKind.GROUP,
                    row.depthLevel(),
                    null,
                    cells,
                    grpId,
                    ldgId,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    ldgId != null ? "LEDGER" : "GROUP",
                    row.code(),
                    null,
                    null,
                    false,
                    FinancialReportRenderer.safe(row.openingDebit()),
                    FinancialReportRenderer.safe(row.openingCredit()),
                    FinancialReportRenderer.safe(row.periodDebit()),
                    FinancialReportRenderer.safe(row.periodCredit()),
                    FinancialReportRenderer.safe(row.closingDebit()),
                    FinancialReportRenderer.safe(row.closingCredit()),
                    List.of()
                );
                fullTrialBalanceRows.add(finRow);
                visibleTrialBalanceRows.add(finRow);
                idx++;
            }
            trialBalanceEmptyStateLabel.setVisible(rows.isEmpty());
        });
    }

    /**
     * Renders a full Wave 5 {@link TrialBalanceReportDto} with hierarchical groups, Opening /
     * Transactions Dr &amp; Cr / Closing columns, Unadjusted Forex Gain/Loss, Difference in Opening
     * Balances, comparative columns, and exact {@link BigDecimal} Grand Totals ({@code GAP-W5-SWG-003}).
     */
    public void populateTrialBalanceReport(TrialBalanceReportDto tb) {
        runOnEdtNow(() -> {
            this.lastTrialBalanceReport = tb;
            if (tb == null) {
                trialBalanceTableModel.setRowCount(0);
                fullTrialBalanceRows.clear();
                visibleTrialBalanceRows.clear();
                trialBalanceEmptyStateLabel.setVisible(true);
                return;
            }
            FinancialReportRenderer.FinancialTable rendered = FinancialReportRenderer.renderTrialBalance(
                tb,
                reportDetailedMode,
                trialBalanceLedgerWiseMode,
                trialBalanceBasisConfig.showOpeningBalances(),
                trialBalanceBasisConfig.showTransactions(),
                tbScopedGroupId,
                tbExplodedRowKeys,
                trialBalanceComparativeColumns,
                trialBalanceComparativeData
            );
            this.trialBalanceRenderedHeaders = rendered.headers();
            trialBalanceTableModel.setColumnIdentifiers(rendered.headers());
            fullTrialBalanceRows.clear();
            fullTrialBalanceRows.addAll(rendered.rows());
            trialBalanceHasGrandTotalFooter = rendered.hasGrandTotalFooter();
            trialBalanceSummaryLabel.setText(rendered.summaryText());
            updateTrialBalanceDrillBreadcrumb();
            rebuildVisibleTrialBalanceRows();
        });
    }

    private void rebuildVisibleTrialBalanceRows() {
        runOnEdtNow(() -> {
            Set<String> hidden = new LinkedHashSet<>();
            for (Set<String> batch : tbHiddenRowBatches) {
                hidden.addAll(batch);
            }
            visibleTrialBalanceRows.clear();
            trialBalanceTableModel.setRowCount(0);
            for (FinancialReportRenderer.FinancialRow row : fullTrialBalanceRows) {
                if (row.kind() == FinancialReportRenderer.RowKind.TOTAL) {
                    continue;
                }
                if (!hidden.contains(row.rowKey())) {
                    visibleTrialBalanceRows.add(row);
                    Object[] cells = row.cells().clone();
                    if (cells.length > 0 && tbSelectedRowKeys.contains(row.rowKey())) {
                        cells[0] = "[*] " + cells[0];
                    }
                    trialBalanceTableModel.addRow(cells);
                }
            }
            if (trialBalanceHasGrandTotalFooter && !visibleTrialBalanceRows.isEmpty()) {
                Object[] grandTotal = FinancialReportRenderer.buildGrandTotalRowForVisible(
                    trialBalanceRenderedHeaders,
                    visibleTrialBalanceRows,
                    "TRIAL_BALANCE"
                );
                if (hidden.isEmpty()) {
                    grandTotal[0] = "Grand Total";
                }
                trialBalanceTableModel.addRow(grandTotal);
            }
            trialBalanceEmptyStateLabel.setVisible(visibleTrialBalanceRows.isEmpty());
            if (trialBalanceTable != null && trialBalanceTableModel.getRowCount() > 0 && trialBalanceTable.getSelectedRow() < 0) {
                trialBalanceTable.setRowSelectionInterval(0, 0);
            }
            if (!tbSelectedRowKeys.isEmpty()) {
                BigDecimal selTotal = FinancialReportRenderer.computeSelectedRowsTotal(visibleTrialBalanceRows, tbSelectedRowKeys);
                statusBannerLabel.setText(
                    "Selected " + tbSelectedRowKeys.size() + " TB row(s) | Total: \u20B9 "
                        + FinancialReportRenderer.fmt(selTotal)
                );
            }
        });
    }

    private void updateTrialBalanceDrillBreadcrumb() {
        if (tbDrillStack.isEmpty()) {
            trialBalanceDrillLabel.setText(
                "Path: Trial Balance (" + (trialBalanceLedgerWiseMode ? "Ledger-wise" : "Group-wise") + ")"
            );
            return;
        }
        StringBuilder sb = new StringBuilder("Path: Trial Balance");
        List<FinancialReportRenderer.FinancialDrillFrame> list = new ArrayList<>(tbDrillStack);
        Collections.reverse(list);
        for (FinancialReportRenderer.FinancialDrillFrame f : list) {
            sb.append(" \u2192 ").append(f.selectedRowKey() != null ? f.selectedRowKey() : f.route());
        }
        trialBalanceDrillLabel.setText(sb.toString());
    }

    public Optional<FinancialReportRenderer.FinancialRow> highlightedTrialBalanceRow() {
        if (trialBalanceTable == null || visibleTrialBalanceRows.isEmpty()) {
            return Optional.empty();
        }
        int row = trialBalanceTable.getSelectedRow();
        if (row < 0) {
            row = 0;
        }
        if (row >= visibleTrialBalanceRows.size()) {
            return Optional.empty();
        }
        return Optional.of(visibleTrialBalanceRows.get(row));
    }

    private static String rowDisplayLabel(FinancialReportRenderer.FinancialRow row) {
        if (row == null || row.cells() == null || row.cells().length == 0 || row.cells()[0] == null) {
            return "";
        }
        return String.valueOf(row.cells()[0]).replace("[*] ", "").replace("[+] ", "").replace("[-] ", "").trim();
    }

    /**
     * Progressive {@code Enter} drill-down from Trial Balance ({@code GAP-W5-SWG-003}):
     * <ul>
     *   <li>Group with child sub-groups in TB -&gt; scopes TB in-place (Level 1 -&gt; Level 2)</li>
     *   <li>Leaf Group -&gt; opens {@code BOOK:GROUP_SUMMARY} in {@link ReportsWorkbenchPanel} with return callback to TB</li>
     *   <li>Ledger -&gt; opens {@code BOOK:LEDGER_VOUCHERS} in Monthly Summary mode with return callback to TB</li>
     * </ul>
     */
    public boolean drillIntoTrialBalanceHighlightedRow() {
        Optional<FinancialReportRenderer.FinancialRow> selOpt = highlightedTrialBalanceRow();
        if (selOpt.isEmpty()) {
            return false;
        }
        FinancialReportRenderer.FinancialRow row = selOpt.get();
        String rowLabel = rowDisplayLabel(row);
        int selectedIdx = trialBalanceTable != null ? Math.max(0, trialBalanceTable.getSelectedRow()) : 0;
        if ("LEDGER".equals(row.drillEntityType()) && row.ledgerId() != null) {
            final int returnRowIdx = selectedIdx;
            reportsExplorerPanel.openScopedFinancialDrillFromExternal(
                "BOOK:LEDGER_VOUCHERS",
                null,
                row.ledgerId(),
                true,
                () -> {
                    showView(VIEW_TRIAL_BALANCE);
                    if (trialBalanceTable != null && returnRowIdx < trialBalanceTableModel.getRowCount()) {
                        trialBalanceTable.setRowSelectionInterval(returnRowIdx, returnRowIdx);
                    }
                    statusBannerLabel.setText("Returned to Trial Balance [Esc]");
                }
            );
            showView(VIEW_REPORTS_EXPLORER);
            return true;
        }
        if ("GROUP".equals(row.drillEntityType()) && row.groupId() != null) {
            UUID targetGroupId = row.groupId();
            boolean hasNestedChildGroups = false;
            if (lastTrialBalanceReport != null && lastTrialBalanceReport.groupRows() != null) {
                TrialBalanceRowDto matchedNode = FinancialReportRenderer.findTrialBalanceNodeRecursive(
                    lastTrialBalanceReport.groupRows(),
                    targetGroupId
                );
                if (matchedNode != null && !matchedNode.children().isEmpty()) {
                    hasNestedChildGroups = true;
                } else {
                    for (TrialBalanceRowDto g : lastTrialBalanceReport.groupRows()) {
                        if (targetGroupId.equals(g.parentGroupId())) {
                            hasNestedChildGroups = true;
                            break;
                        }
                    }
                }
            }
            if (hasNestedChildGroups && !targetGroupId.equals(tbScopedGroupId)) {
                tbDrillStack.push(new FinancialReportRenderer.FinancialDrillFrame(
                    VIEW_TRIAL_BALANCE,
                    VIEW_TRIAL_BALANCE,
                    tbScopedGroupId,
                    null,
                    null,
                    null,
                    null,
                    activeReportFromDate,
                    activeReportToDate,
                    false,
                    false,
                    trialBalanceLedgerWiseMode,
                    selectedIdx,
                    rowLabel
                ));
                tbScopedGroupId = targetGroupId;
                populateTrialBalanceReport(lastTrialBalanceReport);
                if (trialBalanceTable != null && trialBalanceTableModel.getRowCount() > 0) {
                    trialBalanceTable.setRowSelectionInterval(0, 0);
                }
                statusBannerLabel.setText("Drilled into Trial Balance Group: " + rowLabel + " [Enter]");
                return true;
            }
            final int returnRowIdx = selectedIdx;
            reportsExplorerPanel.openScopedFinancialDrillFromExternal(
                "BOOK:GROUP_SUMMARY",
                targetGroupId,
                null,
                false,
                () -> {
                    showView(VIEW_TRIAL_BALANCE);
                    if (trialBalanceTable != null && returnRowIdx < trialBalanceTableModel.getRowCount()) {
                        trialBalanceTable.setRowSelectionInterval(returnRowIdx, returnRowIdx);
                    }
                    statusBannerLabel.setText("Returned to Trial Balance [Esc]");
                }
            );
            showView(VIEW_REPORTS_EXPLORER);
            return true;
        }
        return false;
    }

    public boolean stepUpTrialBalanceDrillDown() {
        if (tbDrillStack.isEmpty()) {
            return false;
        }
        FinancialReportRenderer.FinancialDrillFrame prev = tbDrillStack.pop();
        tbScopedGroupId = prev.groupId();
        if (lastTrialBalanceReport != null) {
            populateTrialBalanceReport(lastTrialBalanceReport);
        }
        if (trialBalanceTable != null && prev.selectedRowIndex() >= 0
            && prev.selectedRowIndex() < trialBalanceTableModel.getRowCount()) {
            trialBalanceTable.setRowSelectionInterval(prev.selectedRowIndex(), prev.selectedRowIndex());
        }
        statusBannerLabel.setText("Stepped up Trial Balance drill-down [Esc]");
        return true;
    }

    public boolean toggleTrialBalanceExplodeHighlightedRow() {
        Optional<FinancialReportRenderer.FinancialRow> selOpt = highlightedTrialBalanceRow();
        if (selOpt.isEmpty()) {
            return false;
        }
        String key = selOpt.get().rowKey();
        boolean expanded;
        if (tbExplodedRowKeys.contains(key)) {
            tbExplodedRowKeys.remove(key);
            expanded = false;
        } else {
            tbExplodedRowKeys.add(key);
            expanded = true;
        }
        if (lastTrialBalanceReport != null) {
            populateTrialBalanceReport(lastTrialBalanceReport);
        }
        statusBannerLabel.setText(
            (expanded ? "Exploded TB row: " : "Collapsed TB row: ") + rowDisplayLabel(selOpt.get()) + " [Shift+Enter]"
        );
        return expanded;
    }

    public boolean toggleTrialBalanceSelectHighlightedRow() {
        Optional<FinancialReportRenderer.FinancialRow> selOpt = highlightedTrialBalanceRow();
        if (selOpt.isEmpty()) {
            return false;
        }
        String key = selOpt.get().rowKey();
        boolean nowSelected;
        if (tbSelectedRowKeys.contains(key)) {
            tbSelectedRowKeys.remove(key);
            nowSelected = false;
        } else {
            tbSelectedRowKeys.add(key);
            nowSelected = true;
        }
        int cur = trialBalanceTable != null ? trialBalanceTable.getSelectedRow() : 0;
        rebuildVisibleTrialBalanceRows();
        if (trialBalanceTable != null && cur + 1 < visibleTrialBalanceRows.size()) {
            trialBalanceTable.setRowSelectionInterval(cur + 1, cur + 1);
        } else if (trialBalanceTable != null && cur >= 0 && cur < trialBalanceTableModel.getRowCount()) {
            trialBalanceTable.setRowSelectionInterval(cur, cur);
        }
        return nowSelected;
    }

    public int toggleTrialBalanceSelectAllRows() {
        if (tbSelectedRowKeys.size() >= visibleTrialBalanceRows.size() && !visibleTrialBalanceRows.isEmpty()) {
            tbSelectedRowKeys.clear();
            rebuildVisibleTrialBalanceRows();
            statusBannerLabel.setText("Cleared Trial Balance row selection [Ctrl+Space]");
            return 0;
        }
        tbSelectedRowKeys.clear();
        for (FinancialReportRenderer.FinancialRow row : visibleTrialBalanceRows) {
            tbSelectedRowKeys.add(row.rowKey());
        }
        rebuildVisibleTrialBalanceRows();
        return tbSelectedRowKeys.size();
    }

    public int hideTrialBalanceSelectedOrFocusedRows() {
        Set<String> batch = new LinkedHashSet<>();
        if (!tbSelectedRowKeys.isEmpty()) {
            batch.addAll(tbSelectedRowKeys);
            tbSelectedRowKeys.clear();
        } else {
            highlightedTrialBalanceRow().ifPresent(r -> batch.add(r.rowKey()));
        }
        if (batch.isEmpty()) {
            return 0;
        }
        tbHiddenRowBatches.push(batch);
        rebuildVisibleTrialBalanceRows();
        statusBannerLabel.setText("Removed " + batch.size() + " Trial Balance line(s) [Alt+R] — Grand Total recalculated");
        return batch.size();
    }

    public int restoreTrialBalanceLastHiddenBatch() {
        if (tbHiddenRowBatches.isEmpty()) {
            statusBannerLabel.setText("No removed Trial Balance lines to restore [Alt+U]");
            return 0;
        }
        Set<String> restored = tbHiddenRowBatches.pop();
        rebuildVisibleTrialBalanceRows();
        statusBannerLabel.setText("Restored " + restored.size() + " Trial Balance line(s) [Alt+U]");
        return restored.size();
    }

    public int restoreTrialBalanceAllHiddenRows() {
        int total = trialBalanceHiddenRowCount();
        tbHiddenRowBatches.clear();
        rebuildVisibleTrialBalanceRows();
        statusBannerLabel.setText("Restored all " + total + " removed Trial Balance line(s) [Ctrl+U]");
        return total;
    }

    public void applyTrialBalanceBasisOfValues(ReportBasisOfValuesDialog.BasisConfig cfg) {
        if (cfg == null) {
            return;
        }
        this.trialBalanceBasisConfig = cfg;
        statusBannerLabel.setText(
            "TB Basis applied: Scale=" + cfg.roundingScale()
                + ", Opt=" + cfg.includeOptional()
                + ", PostDated=" + cfg.includePostDated()
        );
        if (sessionCoordinator != null && epochGuard.activeCompanyId() != null) {
            loadTrialBalanceFromServerIfConnected();
        } else if (lastTrialBalanceReport != null) {
            populateTrialBalanceReport(lastTrialBalanceReport);
        }
    }

    public void addTrialBalanceComparativeColumn(ComparativeColumnDialog.ColumnSpec spec) {
        if (spec == null) {
            return;
        }
        int idx = trialBalanceComparativeColumns.size();
        trialBalanceComparativeColumns.add(spec);
        statusBannerLabel.setText(
            "Added TB Comparative Column '" + spec.label() + "' (total " + comparativeColumnCount() + ")"
        );
        loadTrialBalanceComparativeColumnAsync(idx, spec);
        if (lastTrialBalanceReport != null) {
            populateTrialBalanceReport(lastTrialBalanceReport);
        }
    }

    public void alterTrialBalanceLastComparativeColumn(ComparativeColumnDialog.ColumnSpec spec) {
        if (spec == null) {
            return;
        }
        if (trialBalanceComparativeColumns.isEmpty()) {
            addTrialBalanceComparativeColumn(spec);
            return;
        }
        int lastIdx = trialBalanceComparativeColumns.size() - 1;
        trialBalanceComparativeColumns.set(lastIdx, spec);
        statusBannerLabel.setText("Altered TB Comparative Column '" + spec.label() + "' [Alt+A]");
        loadTrialBalanceComparativeColumnAsync(lastIdx, spec);
        if (lastTrialBalanceReport != null) {
            populateTrialBalanceReport(lastTrialBalanceReport);
        }
    }

    public boolean deleteTrialBalanceLastComparativeColumn() {
        if (trialBalanceComparativeColumns.isEmpty()) {
            statusBannerLabel.setText("No comparative columns to delete [Alt+D]");
            return false;
        }
        int lastIdx = trialBalanceComparativeColumns.size() - 1;
        ComparativeColumnDialog.ColumnSpec removed = trialBalanceComparativeColumns.remove(lastIdx);
        trialBalanceComparativeData.remove(lastIdx);
        if (lastTrialBalanceReport != null) {
            populateTrialBalanceReport(lastTrialBalanceReport);
        }
        statusBannerLabel.setText("Deleted TB Comparative Column '" + removed.label() + "' [Alt+D]");
        return true;
    }

    public void generateTrialBalanceAutoColumns(String periodicity) {
        LocalDate fyStart = sessionCoordinator != null ? sessionCoordinator.activePeriodFrom() : activeReportFromDate;
        LocalDate fyEnd = sessionCoordinator != null ? sessionCoordinator.activePeriodTo() : activeReportToDate;
        List<ComparativeColumnDialog.ColumnSpec> specs = ReportsWorkbenchPanel.buildAutoColumnSpecs(
            periodicity,
            fyStart,
            fyEnd,
            trialBalanceBasisConfig.includeOptional(),
            trialBalanceBasisConfig.includePostDated(),
            trialBalanceBasisConfig.roundingScale()
        );
        for (ComparativeColumnDialog.ColumnSpec spec : specs) {
            int idx = trialBalanceComparativeColumns.size();
            trialBalanceComparativeColumns.add(spec);
            loadTrialBalanceComparativeColumnAsync(idx, spec);
        }
        if (lastTrialBalanceReport != null) {
            populateTrialBalanceReport(lastTrialBalanceReport);
        }
        statusBannerLabel.setText(
            "Auto-Column " + periodicity + " (" + specs.size() + " columns; total " + comparativeColumnCount() + ") [Alt+N]"
        );
    }

    private void loadTrialBalanceComparativeColumnAsync(int colIdx, ComparativeColumnDialog.ColumnSpec spec) {
        if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            return;
        }
        UUID cid = epochGuard.activeCompanyId();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            sessionCoordinator.apiClient().getTrialBalance(
                cid,
                spec.fromDate(),
                spec.toDate(),
                spec.includeOptional(),
                spec.includePostDated(),
                spec.roundingScale()
            ),
            tb -> {
                trialBalanceComparativeData.put(colIdx, tb);
                if (lastTrialBalanceReport != null) {
                    populateTrialBalanceReport(lastTrialBalanceReport);
                }
            },
            err -> statusBannerLabel.setText("TB comparative column error: " + err.getMessage()),
            null
        );
    }

    public void refreshPrintAttempts(UUID companyId) {
        printLedgerTableModel.setRowCount(0);
        for (PrintAttemptRecord rec : printAttemptLedger.listAttemptsForCompany(companyId)) {
            printLedgerTableModel.addRow(new Object[]{
                rec.attemptId().toString().substring(0, 8),
                rec.documentId().toString().substring(0, 8) + " v" + rec.documentVersion(),
                rec.profileId(),
                rec.state().name(),
                rec.evidenceSource().name(),
                rec.reprint() ? "DUPLICATE / REPRINT" : "ORIGINAL"
            });
        }
    }

    public long openModal(String contextId, String title, List<ModalActionSpec> actions) {
        return openModal(contextId, title, null, actions);
    }

    public long openModal(
        String contextId,
        String title,
        Component bodyOrNull,
        List<ModalActionSpec> actions,
        Runnable acceptHandler
    ) {
        this.activeModalAcceptHandler = acceptHandler;
        return openModal(contextId, title, bodyOrNull, actions);
    }

    public long openModal(String contextId, String title, Component bodyOrNull, List<ModalActionSpec> actions) {
        if (commandRegistry.activeModalContextId().isEmpty()) {
            this.modalReturnFocusComponent = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        }
        long generation = commandRegistry.pushModalContext(contextId, "en-GB", actions);
        Runnable acceptForThisModal = this.activeModalAcceptHandler;
        if (!modalUiStack.isEmpty() && modalUiStack.peek().acceptHandler() == acceptForThisModal) {
            acceptForThisModal = null;
        }
        SecondaryMasterModalPanel secPanel = bodyOrNull instanceof SecondaryMasterModalPanel sm ? sm : null;
        EditLogRedlinePanel editPanel = bodyOrNull instanceof EditLogRedlinePanel el ? el : null;
        StrictMasterComboBox.SpellingErrorEvent spellEvt = this.activeSpellingErrorEvent;
        if (!modalUiStack.isEmpty() && modalUiStack.peek().spellingErrorEvent() == spellEvt) {
            spellEvt = null;
        }
        ModalUiSnapshot snapshot = new ModalUiSnapshot(
            generation,
            contextId,
            title,
            bodyOrNull,
            List.copyOf(actions),
            acceptForThisModal,
            secPanel,
            editPanel,
            spellEvt
        );
        modalUiStack.push(snapshot);
        renderModalSnapshot(snapshot);
        return generation;
    }

    private void renderModalSnapshot(ModalUiSnapshot snapshot) {
        this.activeModalAcceptHandler = snapshot.acceptHandler();
        this.activeSecondaryMasterPanel = snapshot.secondaryPanel();
        this.activeEditLogRedlinePanel = snapshot.editLogPanel();
        this.activeSpellingErrorEvent = snapshot.spellingErrorEvent();

        modalOverlayPanel.removeAll();
        currentModalButtons.clear();

        JLabel heading = new JLabel(snapshot.title());
        heading.setFont(theme.headingFont(15));
        heading.setForeground(BrandSwingTheme.INK);
        heading.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        modalOverlayPanel.add(heading, BorderLayout.NORTH);

        JPanel buttonRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        buttonRow.setBackground(BrandSwingTheme.WHITE);
        for (ModalActionSpec spec : snapshot.actions()) {
            String fullText = spec.label() + " " + commandRegistry.formatActionHint(spec);
            JButton btn = theme.createStyledActionButton(fullText, spec.stateTokenRole());
            btn.setEnabled(spec.enabledPredicate().getAsBoolean());
            btn.getAccessibleContext().setAccessibleName(fullText);
            btn.addActionListener(e -> {
                if (spec.enabledPredicate().getAsBoolean()) {
                    spec.actionHandler().run();
                }
            });
            currentModalButtons.add(btn);
            buttonRow.add(btn);
        }
        if (snapshot.bodyOrNull() != null) {
            modalOverlayPanel.add(snapshot.bodyOrNull(), BorderLayout.CENTER);
            modalOverlayPanel.add(buttonRow, BorderLayout.SOUTH);
        } else {
            modalOverlayPanel.add(buttonRow, BorderLayout.CENTER);
        }
        modalOverlayPanel.setVisible(true);
        modalOverlayPanel.revalidate();
        modalOverlayPanel.repaint();
        applySafeDefaultModalFocus(snapshot.contextId(), snapshot.actions());
    }

    private void applySafeDefaultModalFocus(String contextId, List<ModalActionSpec> actions) {
        this.lastInitialFocusedModalButton = null;
        if (currentModalButtons.isEmpty()) {
            return;
        }
        // Doc 59 §4: Destructive / Finalization modals MUST focus safe Return/Stay/Close button first!
        int safeIndex = -1;
        for (int i = 0; i < actions.size() && i < currentModalButtons.size(); i++) {
            String cmdId = actions.get(i).commandId();
            if ("editor.stay".equals(cmdId) || "editor.close".equals(cmdId)) {
                safeIndex = i;
            }
        }
        if (safeIndex >= 0
            && ("journal.postConfirm".equals(contextId)
                || "journal.approveConfirm".equals(contextId)
                || "editor.dirty".equals(contextId)
                || "audit.quarantineConfirm".equals(contextId)
                || "gst.einvoiceCancel".equals(contextId)
                || "government.disableConfirm".equals(contextId)
                || "banking.ocrReject".equals(contextId)
                || "banking.chequeStatus".equals(contextId))) {
            JButton safeBtn = currentModalButtons.get(safeIndex);
            this.lastInitialFocusedModalButton = safeBtn;
            safeBtn.requestFocusInWindow();
        } else {
            this.lastInitialFocusedModalButton = currentModalButtons.get(0);
        }
    }

    public void closeModalIfGeneration(String contextId, long expectedGeneration) {
        if (commandRegistry.activeModalGeneration() == expectedGeneration
            && contextId.equals(commandRegistry.activeModalContextId().orElse(null))) {
            closeModal(contextId);
        }
    }

    public void closeModal(String contextId) {
        wipeActiveSensitiveModalBuffers();
        commandRegistry.popModalContext(contextId);
        if (!modalUiStack.isEmpty() && modalUiStack.peek().contextId().equals(contextId)) {
            modalUiStack.pop();
        } else {
            modalUiStack.removeIf(s -> s.contextId().equals(contextId));
        }
        if (!modalUiStack.isEmpty() && commandRegistry.activeModalContextId().isPresent()) {
            renderModalSnapshot(modalUiStack.peek());
            return;
        }
        activeModalAcceptHandler = null;
        activeSecondaryMasterPanel = null;
        activeEditLogRedlinePanel = null;
        activeStatutoryDialogPanel = null;
        activeBankingDialogPanel = null;
        activeVaultDialogPanel = null;
        activeWave8DialogPanel = null;
        activeSpellingErrorEvent = null;
        activeOtherVouchersPickerWidget = null;
        activeBillWiseDialog = null;
        activeGodownBatchDialog = null;
        activeCostCentreDialog = null;
        activeBankAllocationDialog = null;
        currentModalButtons.clear();
        modalOverlayPanel.removeAll();
        modalOverlayPanel.setVisible(false);
        modalOverlayPanel.revalidate();
        modalOverlayPanel.repaint();
        if (commandRegistry.activeModalContextId().isEmpty() && modalReturnFocusComponent != null) {
            modalReturnFocusComponent.requestFocusInWindow();
            lastRestoredFocusComponent = modalReturnFocusComponent;
            modalReturnFocusComponent = null;
        }
    }

    public boolean dispatchKeyToActiveModal(
        KeyEvent event,
        Component focusOwner,
        boolean imeComposing,
        long generation
    ) {
        if (event.getID() == KeyEvent.KEY_PRESSED && event.getKeyCode() == KeyEvent.VK_ESCAPE) {
            if (helpCatalog.dismissTopmostHelpOnEscape()) {
                helpOverlayPanel.setVisible(false);
                if (helpReturnFocusComponent != null) {
                    helpReturnFocusComponent.requestFocusInWindow();
                    lastRestoredFocusComponent = helpReturnFocusComponent;
                    helpReturnFocusComponent = null;
                }
                event.consume();
                return true;
            }
            handleEscapeKey();
            event.consume();
            return true;
        }
        return commandRegistry.processModalKeyEvent(event, focusOwner, imeComposing, generation);
    }

    /**
     * Installs a window-scoped {@link KeyEventDispatcher} so live physical keyboard events reach
     * active modals, 6-layer {@code Escape}, {@code F1} contextual help, Gateway cascading tree
     * navigation, and shell chords cleanly without swallowing text-field typing (GAP-W1-SWG-001).
     */
    public void installPhysicalKeyboardDispatcher() {
        if (activeKeyEventDispatcher != null) {
            return;
        }
        activeKeyEventDispatcher = event -> {
            if (nativeWindow != null && !nativeWindow.isActive()) {
                return false;
            }
            return dispatchPhysicalKeyEvent(event);
        };
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(activeKeyEventDispatcher);
    }

    public void unregisterPhysicalKeyboardDispatcher() {
        if (activeKeyEventDispatcher != null) {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(activeKeyEventDispatcher);
            activeKeyEventDispatcher = null;
        }
    }

    public boolean dispatchPhysicalKeyEvent(KeyEvent event) {
        if (event == null) {
            return false;
        }
        Component focusOwner = event.getComponent() != null
            ? event.getComponent()
            : KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        return dispatchPhysicalKeyEvent(event, focusOwner, false);
    }

    public boolean dispatchPhysicalKeyEvent(KeyEvent event, Component focusOwner, boolean imeComposing) {
        if (event == null || event.isConsumed()) {
            return false;
        }
        Optional<String> activeModalOpt = commandRegistry.activeModalContextId();
        if (activeModalOpt.isPresent()) {
            if (event.getID() == KeyEvent.KEY_RELEASED) {
                return commandRegistry.processModalKeyEvent(
                    event,
                    focusOwner,
                    imeComposing,
                    commandRegistry.activeModalGeneration()
                );
            }
            if (event.getID() != KeyEvent.KEY_PRESSED) {
                return false;
            }
            if (event.getKeyCode() == KeyEvent.VK_ESCAPE && event.getModifiersEx() == 0) {
                handleEscapeKey();
                event.consume();
                return true;
            }
            if (event.getKeyCode() == KeyEvent.VK_F1 && event.getModifiersEx() == 0) {
                openContextualHelpForCurrentScreen();
                event.consume();
                return true;
            }
            if (event.getKeyCode() == KeyEvent.VK_A
                && (event.isControlDown() || isPlatformMenuShortcutDown(event))
                && !event.isAltDown()
                && !event.isShiftDown()
                && activeModalAcceptHandler != null) {
                activeModalAcceptHandler.run();
                event.consume();
                return true;
            }
            if ("search.smartFind".equals(activeModalOpt.get())
                && event.getKeyCode() == KeyEvent.VK_S
                && event.isAltDown()
                && !event.isControlDown()) {
                toggleSmartFindScope();
                event.consume();
                return true;
            }
            if (activeEditLogRedlinePanel != null
                && event.getKeyCode() == KeyEvent.VK_F12
                && event.getModifiersEx() == 0) {
                activeEditLogRedlinePanel.toggleShowAlteredOnly();
                statusBannerLabel.setText(
                    activeEditLogRedlinePanel.isShowAlteredOnly()
                        ? "MCA Edit Log [F12]: Show Altered Values Only"
                        : "MCA Edit Log [F12]: Showing All Snapshot Fields"
                );
                event.consume();
                return true;
            }
            if (activeSpellingErrorEvent != null
                && event.getKeyCode() == KeyEvent.VK_C
                && event.isAltDown()
                && !event.isControlDown()) {
                StrictMasterComboBox src = activeSpellingErrorEvent.source();
                closeModal("error.recoverable");
                if (src != null) {
                    src.triggerInlineCreate();
                }
                event.consume();
                return true;
            }
            if (activeSecondaryMasterPanel != null) {
                StrictMasterComboBox nestedCombo = StrictMasterComboBox.findOwner(focusOwner);
                if (nestedCombo != null) {
                    if (event.getKeyCode() == KeyEvent.VK_C && event.isAltDown() && !event.isControlDown()) {
                        nestedCombo.triggerInlineCreate();
                        event.consume();
                        return true;
                    }
                    if (event.getKeyCode() == KeyEvent.VK_ENTER && event.isControlDown() && !event.isAltDown()) {
                        nestedCombo.triggerInlineAlter();
                        event.consume();
                        return true;
                    }
                }
            }
            return dispatchKeyToActiveModal(event, focusOwner, imeComposing, commandRegistry.activeModalGeneration());
        }

        if (event.getID() != KeyEvent.KEY_PRESSED) {
            return false;
        }
        if (event.getKeyCode() == KeyEvent.VK_ESCAPE && event.getModifiersEx() == 0) {
            handleEscapeKey();
            event.consume();
            return true;
        }
        if (event.getKeyCode() == KeyEvent.VK_F1 && event.getModifiersEx() == 0) {
            openContextualHelpForCurrentScreen();
            event.consume();
            return true;
        }

        boolean inTextInput = isTextInputFocused(focusOwner);
        if (VIEW_GATEWAY.equals(activeViewName)
            && !inTextInput
            && !imeComposing
            && !topMenuDropdownOpen
            && MenuSelectionManager.defaultManager().getSelectedPath().length == 0
            && !event.isControlDown()
            && !event.isAltDown()
            && !event.isMetaDown()) {
            if (event.getKeyCode() == KeyEvent.VK_DOWN) {
                gatewayTree.moveSelection(1);
                rebuildGatewayMenuButtons();
                event.consume();
                return true;
            }
            if (event.getKeyCode() == KeyEvent.VK_UP) {
                gatewayTree.moveSelection(-1);
                rebuildGatewayMenuButtons();
                event.consume();
                return true;
            }
            if (event.getKeyCode() == KeyEvent.VK_ENTER) {
                triggerGatewayEnter();
                event.consume();
                return true;
            }
            char typed = event.getKeyChar();
            if (Character.isLetter(typed) && hasGatewayMnemonic(typed)) {
                triggerGatewayMnemonic(typed);
                event.consume();
                return true;
            }
        }

        if (!inTextInput || hasShortcutModifierOrFunctionKey(event)) {
            KeyStroke ks = KeyStroke.getKeyStrokeForEvent(event);
            Object actionKey = shellContentPanel.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(ks);
            if (actionKey == null) {
                actionKey = shellContentPanel.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(ks);
            }
            if (actionKey != null) {
                javax.swing.Action action = shellContentPanel.getActionMap().get(actionKey);
                if (action != null && action.isEnabled()) {
                    action.actionPerformed(new ActionEvent(shellContentPanel, ActionEvent.ACTION_PERFORMED, String.valueOf(actionKey)));
                    event.consume();
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasGatewayMnemonic(char ch) {
        char upper = Character.toUpperCase(ch);
        for (GatewayCascadeTree.MenuNode node : gatewayTree.currentItems()) {
            if (Character.toUpperCase(node.mnemonic()) == upper) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTextInputFocused(Component focusOwner) {
        if (focusOwner instanceof JTextComponent) {
            return true;
        }
        if (focusOwner instanceof JTable table && table.isEditing()) {
            return true;
        }
        return focusOwner instanceof JComboBox<?> cb && cb.isEditable();
    }

    private static boolean isPlatformMenuShortcutDown(KeyEvent event) {
        int mask = DesktopCommandRegistry.resolvePlatformMenuShortcutMask();
        return (event.getModifiersEx() & mask) != 0;
    }

    private static boolean hasShortcutModifierOrFunctionKey(KeyEvent event) {
        if (event.isControlDown() || event.isAltDown() || event.isMetaDown()) {
            return true;
        }
        int kc = event.getKeyCode();
        return (kc >= KeyEvent.VK_F1 && kc <= KeyEvent.VK_F12)
            || kc == KeyEvent.VK_PAGE_UP
            || kc == KeyEvent.VK_PAGE_DOWN;
    }

    public BufferedImage renderSnapshotImage(int width, int height) {
        rootPane.setSize(new Dimension(width, height));
        layoutRecursively(rootPane);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = image.createGraphics();
        try {
            rootPane.paint(g2);
        } finally {
            g2.dispose();
        }
        return image;
    }

    public JFrame showInNativeWindow() {
        if (GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException("Cannot open heavyweight JFrame when java.awt.headless=true.");
        }
        if (nativeWindow == null) {
            nativeWindow = new JFrame("MoneyCraft 1.0.0 — Personal Desktop Client");
            nativeWindow.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
            nativeWindow.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosing(WindowEvent e) {
                    handleWindowCloseRequest();
                }

                @Override
                public void windowClosed(WindowEvent e) {
                    unregisterPhysicalKeyboardDispatcher();
                }
            });
            nativeWindow.setJMenuBar(topMenuBar);
            nativeWindow.setContentPane(rootPane.getContentPane());
            nativeWindow.setSize(1366, 840);
            nativeWindow.setLocationRelativeTo(null);
            installPhysicalKeyboardDispatcher();
        }
        nativeWindow.setVisible(true);
        return nativeWindow;
    }

    private void applyGatewayDrillOutcome(GatewayCascadeTree.DrillOutcome outcome) {
        gatewayBreadcrumbLabel.setText(outcome.breadcrumb());
        if (outcome.drilledIntoSubmenu()) {
            rebuildGatewayMenuButtons();
            return;
        }
        String target = outcome.leafTargetActionId();
        if (target == null) {
            return;
        }
        if ("GATEWAY_TOGGLE:SHOW_MORE".equals(target)) {
            boolean enabled = gatewayTree.toggleShowMoreMasters();
            rebuildGatewayMenuButtons();
            statusBannerLabel.setText(enabled ? "Gateway Masters: Show More ON" : "Gateway Masters: Show More OFF");
            return;
        }
        if ("GATEWAY_TOGGLE:SHOW_INACTIVE".equals(target)) {
            boolean enabled = gatewayTree.toggleShowInactiveMasters();
            mastersPanel.showInactiveCheckBox().setSelected(enabled);
            rebuildGatewayMenuButtons();
            statusBannerLabel.setText(enabled ? "Gateway Masters: Show Inactive ON" : "Gateway Masters: Show Inactive OFF");
            return;
        }
        if (target.startsWith("MASTER_CREATE:")
            || target.startsWith("MASTER_ALTER:")
            || target.startsWith("MASTER:")
            || target.startsWith("STATUTORY_CREATE:")
            || target.startsWith("STATUTORY_ALTER:")
            || target.startsWith("STATUTORY:")) {
            this.activeMasterRoute = target;
            this.mastersPanel.activateRoute(target);
            showView(VIEW_MASTERS);
            statusBannerLabel.setText("Opened " + target + " (" + mastersPanel.activeMode() + ")");
        } else if ("AUDIT:GOV_INTEGRATIONS".equals(target)) {
            openGovernmentVaultIfSuperAdmin();
        } else if (target.startsWith("BOOK:") || target.startsWith("STATEMENT:")
            || target.startsWith("INV_") || target.startsWith("STAT_REPORT:")
            || target.startsWith("EXCEPTION:") || target.startsWith("REPORT:")
            || target.startsWith("AUDIT:") || target.startsWith("BANKING:")
            || target.startsWith("EXCHANGE:") || target.startsWith("EXTENSION:")
            || target.startsWith("ADMIN:") || target.startsWith("DATA:")) {
            this.reportsExplorerPanel.activateRoute(target, this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
            statusBannerLabel.setText("Loaded " + target);
        } else if (VIEW_VOUCHER_ENTRY.equals(target)
            || VIEW_DAY_BOOK.equals(target)
            || VIEW_TRIAL_BALANCE.equals(target)) {
            showView(target);
            if (VIEW_TRIAL_BALANCE.equals(target)) {
                loadTrialBalanceFromServerIfConnected();
            } else if (VIEW_DAY_BOOK.equals(target)) {
                loadDayBookFromServerIfConnected();
            }
        } else {
            statusBannerLabel.setText("Opened " + target);
        }
    }

    public void openTopMenuDropdown(String menuKey) {
        if (menuKey == null || menuKey.isBlank()) {
            return;
        }
        String normalized = menuKey.trim().toUpperCase(Locale.ROOT);
        this.lastOpenedTopMenu = normalized;
        this.topMenuDropdownOpen = true;
        JMenu menu = topMenusByKey.get(normalized);
        if (menu != null && menu.isShowing()) {
            menu.doClick();
        }
        statusBannerLabel.setText("Opened Top Menu: " + normalized);
    }

    public long openPrintConfigurationModal() {
        FinancialReportDtos.PrintConfigDto cfg = cachedPrintConfig != null
            ? cachedPrintConfig
            : FinancialReportDtos.PrintConfigDto.defaults(epochGuard.activeCompanyId());

        this.printConfigPaperBox = new JComboBox<>(
            new String[]{"A4", "A5", "LETTER", "LEGAL", "THERMAL_80MM", "THERMAL_58MM"}
        );
        this.printConfigPaperBox.setSelectedItem(cfg.paperSize() != null ? cfg.paperSize() : printPaperSize);
        this.printConfigOrientBox = new JComboBox<>(new String[]{"PORTRAIT", "LANDSCAPE"});
        this.printConfigOrientBox.setSelectedItem(cfg.orientation() != null ? cfg.orientation() : printOrientation);
        this.printConfigCopiesField = new JTextField(String.valueOf(Math.max(1, cfg.defaultCopies())), 6);
        this.printConfigInvoiceTitleField = new JTextField(
            cfg.invoiceTitle() != null ? cfg.invoiceTitle() : "TAX INVOICE", 20
        );
        this.printConfigPoTitleField = new JTextField(
            cfg.purchaseOrderTitle() != null ? cfg.purchaseOrderTitle() : "PURCHASE ORDER", 20
        );
        this.printConfigAccentField = new JTextField(
            cfg.accentColorHex() != null ? cfg.accentColorHex() : "#006D68", 10
        );
        this.printConfigAccentField.setFont(theme.identifierMonoFont(12));
        this.printConfigWatermarkField = new JTextField(
            cfg.watermarkText() != null ? cfg.watermarkText() : "", 20
        );
        this.printConfigLogoField = new JTextField(
            cfg.companyLogoDataUri() != null ? cfg.companyLogoDataUri() : "", 20
        );
        this.printConfigBankOverrideField = new JTextField(
            cfg.bankDetailsOverride() != null ? cfg.bankDetailsOverride() : "", 24
        );
        this.printConfigTermsField = new JTextField(
            cfg.termsAndConditions() != null ? cfg.termsAndConditions() : "", 24
        );
        this.printConfigDeclarationField = new JTextField(
            cfg.declarationText() != null ? cfg.declarationText() : "", 24
        );
        this.printConfigSignatoryField = new JTextField(
            cfg.authorizedSignatoryLabel() != null ? cfg.authorizedSignatoryLabel() : "Authorized Signatory", 20
        );
        this.printConfigFooterField = new JTextField(
            cfg.footerNote() != null ? cfg.footerNote() : "", 24
        );

        this.printConfigLogoBox = new JCheckBox("Show Company Logo", cfg.showCompanyLogo());
        this.printConfigBankBox = new JCheckBox("Show Bank Details", cfg.showBankDetails());
        this.printConfigHsnBox = new JCheckBox("Show HSN Summary", cfg.showHsnSummary());
        this.printConfigWordsBox = new JCheckBox("Show Amount in Words", cfg.showAmountInWords());
        this.printConfigQrBox = new JCheckBox("Show Signed e-Invoice / UPI QR", cfg.showSignedQr());
        this.printConfigGstinPanBox = new JCheckBox("Show GSTIN & PAN", cfg.showGstinPan());
        this.printConfigNarrationBox = new JCheckBox("Show Voucher Narration", cfg.showNarration());
        for (JCheckBox cb : List.of(
            printConfigLogoBox, printConfigBankBox, printConfigHsnBox, printConfigWordsBox,
            printConfigQrBox, printConfigGstinPanBox, printConfigNarrationBox
        )) {
            cb.setBackground(BrandSwingTheme.WHITE);
        }

        JPanel fieldsGrid = new JPanel(new GridLayout(0, 2, 8, 5));
        fieldsGrid.setBackground(BrandSwingTheme.WHITE);
        fieldsGrid.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        fieldsGrid.add(new JLabel("Paper Size:"));
        fieldsGrid.add(printConfigPaperBox);
        fieldsGrid.add(new JLabel("Orientation:"));
        fieldsGrid.add(printConfigOrientBox);
        fieldsGrid.add(new JLabel("Default Copies (1-20):"));
        fieldsGrid.add(printConfigCopiesField);
        fieldsGrid.add(new JLabel("Invoice Title:"));
        fieldsGrid.add(printConfigInvoiceTitleField);
        fieldsGrid.add(new JLabel("Purchase Order Title:"));
        fieldsGrid.add(printConfigPoTitleField);
        fieldsGrid.add(new JLabel("Accent Colour (#RGB / #RRGGBB):"));
        fieldsGrid.add(printConfigAccentField);
        fieldsGrid.add(new JLabel("Watermark Text:"));
        fieldsGrid.add(printConfigWatermarkField);
        fieldsGrid.add(new JLabel("Company Logo Data URI:"));
        fieldsGrid.add(printConfigLogoField);
        fieldsGrid.add(new JLabel("Bank Details Override:"));
        fieldsGrid.add(printConfigBankOverrideField);
        fieldsGrid.add(new JLabel("Terms & Conditions:"));
        fieldsGrid.add(printConfigTermsField);
        fieldsGrid.add(new JLabel("Declaration Text:"));
        fieldsGrid.add(printConfigDeclarationField);
        fieldsGrid.add(new JLabel("Authorized Signatory:"));
        fieldsGrid.add(printConfigSignatoryField);
        fieldsGrid.add(new JLabel("Footer Note:"));
        fieldsGrid.add(printConfigFooterField);
        fieldsGrid.add(printConfigLogoBox);
        fieldsGrid.add(printConfigBankBox);
        fieldsGrid.add(printConfigHsnBox);
        fieldsGrid.add(printConfigWordsBox);
        fieldsGrid.add(printConfigQrBox);
        fieldsGrid.add(printConfigGstinPanBox);
        fieldsGrid.add(printConfigNarrationBox);
        fieldsGrid.add(new JLabel("Audited via PrintAttemptLedger"));

        JScrollPane bodyScroll = new JScrollPane(fieldsGrid);
        bodyScroll.setPreferredSize(new Dimension(560, 420));

        this.printConfigLoadedFromServer = false;
        // Live GET /api/v1/companies/{cid}/print-config hydration when connected
        if (sessionCoordinator != null && epochGuard.activeCompanyId() != null) {
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                sessionCoordinator.apiClient().getPrintConfig(cid),
                resp -> {
                    hydratePrintConfigModalFromResponse(resp);
                    this.printConfigLoadedFromServer = true;
                },
                err -> this.printConfigLoadedFromServer = true,
                null
            );
        } else {
            this.printConfigLoadedFromServer = true;
        }

        Runnable resetPrint = () -> hydratePrintConfigWidgets(
            FinancialReportDtos.PrintConfigDto.defaults(epochGuard.activeCompanyId())
        );

        Runnable applyPrint = () -> {
            String paper = String.valueOf(printConfigPaperBox.getSelectedItem());
            String orient = String.valueOf(printConfigOrientBox.getSelectedItem());
            int copies = 1;
            try {
                copies = Math.max(1, Math.min(20, Integer.parseInt(printConfigCopiesField.getText().trim())));
            } catch (NumberFormatException ignored) {
                copies = 1;
            }
            this.printPaperSize = paper;
            this.printOrientation = orient;
            this.printCopies = copies;
            this.printIncludeGstQr = printConfigQrBox.isSelected();
            this.printIncludeBankDetails = printConfigBankBox.isSelected();

            String accent = printConfigAccentField.getText().trim();
            if (!accent.matches("^#([0-9A-Fa-f]{3}|[0-9A-Fa-f]{6})$")) {
                accent = "#006D68";
            }
            long currentVersion = cachedPrintConfig != null ? Math.max(1L, cachedPrintConfig.versionNo()) : 1L;
            FinancialReportDtos.UpdatePrintConfigRequest req = new FinancialReportDtos.UpdatePrintConfigRequest(
                paper,
                orient,
                copies,
                nonBlankOr(printConfigInvoiceTitleField.getText(), "TAX INVOICE"),
                nonBlankOr(printConfigPoTitleField.getText(), "PURCHASE ORDER"),
                accent,
                trimmedOrEmpty(printConfigWatermarkField.getText()),
                trimmedOrEmpty(printConfigLogoField.getText()),
                printConfigLogoBox.isSelected(),
                printConfigBankBox.isSelected(),
                printConfigHsnBox.isSelected(),
                printConfigWordsBox.isSelected(),
                printConfigQrBox.isSelected(),
                printConfigGstinPanBox.isSelected(),
                printConfigNarrationBox.isSelected(),
                trimmedOrEmpty(printConfigBankOverrideField.getText()),
                trimmedOrEmpty(printConfigTermsField.getText()),
                trimmedOrEmpty(printConfigDeclarationField.getText()),
                nonBlankOr(printConfigSignatoryField.getText(), "Authorized Signatory"),
                trimmedOrEmpty(printConfigFooterField.getText()),
                currentVersion
            );

            this.cachedPrintConfig = new FinancialReportDtos.PrintConfigDto(
                epochGuard.activeCompanyId(),
                req.paperSize(), req.orientation(), req.defaultCopies(),
                req.invoiceTitle(), req.purchaseOrderTitle(), req.accentColorHex(),
                emptyToNull(req.watermarkText()), emptyToNull(req.companyLogoDataUri()),
                req.showCompanyLogo(), req.showBankDetails(), req.showHsnSummary(),
                req.showAmountInWords(), req.showSignedQr(), req.showGstinPan(), req.showNarration(),
                emptyToNull(req.bankDetailsOverride()), emptyToNull(req.termsAndConditions()),
                emptyToNull(req.declarationText()),
                req.authorizedSignatoryLabel(), emptyToNull(req.footerNote()),
                currentVersion,
                cachedPrintConfig != null ? cachedPrintConfig.updatedBy() : null,
                cachedPrintConfig != null ? cachedPrintConfig.updatedAt() : null
            );

            if (sessionCoordinator != null && epochGuard.activeCompanyId() != null) {
                UUID cid = epochGuard.activeCompanyId();
                String etag = cachedPrintConfigEtag != null && !cachedPrintConfigEtag.isBlank()
                    ? cachedPrintConfigEtag
                    : "\"v" + Math.max(1L, cachedPrintConfig.versionNo()) + "\"";
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard,
                    snap,
                    sessionCoordinator.apiClient().updatePrintConfig(cid, req, etag, UUID.randomUUID()),
                    resp -> {
                        if (resp.body() != null) {
                            this.cachedPrintConfig = resp.body();
                        }
                        if (resp.etag() != null && !resp.etag().isBlank()) {
                            this.cachedPrintConfigEtag = resp.etag();
                        }
                        statusBannerLabel.setText(
                            "Print Configuration saved (ETag " + cachedPrintConfigEtag + "): "
                                + printPaperSize + " " + printOrientation + " x" + printCopies
                        );
                    },
                    err -> statusBannerLabel.setText("Print Configuration save error: " + extractErrorMessage(err)),
                    null
                );
            }
            statusBannerLabel.setText(
                "Print Configuration saved: " + printPaperSize + " " + printOrientation + " x" + printCopies
            );
            closeModal("print.configure");
        };

        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "print.configure", "en-GB", "print.configure", "Apply", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.print", "export", () -> true,
                applyPrint
            ),
            new ModalActionSpec(
                "print.configure", "en-GB", "report.clearFilters", "Reset", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift R"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.clear-filter", "export", () -> true,
                resetPrint
            ),
            new ModalActionSpec(
                "print.configure", "en-GB", "report.print", "Preview", 'v', 'V',
                KeyStroke.getKeyStroke("ctrl shift V"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.print", "export", () -> true,
                () -> {
                    closeModal("print.configure");
                    executeDefaultPrintDispatch();
                }
            ),
            new ModalActionSpec(
                "print.configure", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModal("print.configure")
            )
        );
        this.activeModalAcceptHandler = applyPrint;
        return openModal("print.configure", "Print Configuration (Alt+P -> Configuration)", bodyScroll, specs);
    }

    private void hydratePrintConfigModalFromResponse(VersionedResponse<FinancialReportDtos.PrintConfigDto> resp) {
        if (resp == null || resp.body() == null) {
            return;
        }
        this.cachedPrintConfig = resp.body();
        if (resp.etag() != null && !resp.etag().isBlank()) {
            this.cachedPrintConfigEtag = resp.etag();
        } else {
            this.cachedPrintConfigEtag = "\"v" + Math.max(1L, resp.body().versionNo()) + "\"";
        }
        this.printPaperSize = resp.body().paperSize() != null ? resp.body().paperSize() : "A4";
        this.printOrientation = resp.body().orientation() != null ? resp.body().orientation() : "PORTRAIT";
        this.printCopies = Math.max(1, resp.body().defaultCopies());
        this.printIncludeGstQr = resp.body().showSignedQr();
        this.printIncludeBankDetails = resp.body().showBankDetails();
        hydratePrintConfigWidgets(resp.body());
    }

    private void hydratePrintConfigWidgets(FinancialReportDtos.PrintConfigDto cfg) {
        if (cfg == null || printConfigPaperBox == null) {
            return;
        }
        printConfigPaperBox.setSelectedItem(cfg.paperSize() != null ? cfg.paperSize() : "A4");
        printConfigOrientBox.setSelectedItem(cfg.orientation() != null ? cfg.orientation() : "PORTRAIT");
        printConfigCopiesField.setText(String.valueOf(Math.max(1, cfg.defaultCopies())));
        printConfigInvoiceTitleField.setText(cfg.invoiceTitle() != null ? cfg.invoiceTitle() : "TAX INVOICE");
        printConfigPoTitleField.setText(cfg.purchaseOrderTitle() != null ? cfg.purchaseOrderTitle() : "PURCHASE ORDER");
        printConfigAccentField.setText(cfg.accentColorHex() != null ? cfg.accentColorHex() : "#006D68");
        printConfigWatermarkField.setText(cfg.watermarkText() != null ? cfg.watermarkText() : "");
        printConfigLogoField.setText(cfg.companyLogoDataUri() != null ? cfg.companyLogoDataUri() : "");
        printConfigBankOverrideField.setText(cfg.bankDetailsOverride() != null ? cfg.bankDetailsOverride() : "");
        printConfigTermsField.setText(cfg.termsAndConditions() != null ? cfg.termsAndConditions() : "");
        printConfigDeclarationField.setText(cfg.declarationText() != null ? cfg.declarationText() : "");
        printConfigSignatoryField.setText(cfg.authorizedSignatoryLabel() != null ? cfg.authorizedSignatoryLabel() : "Authorized Signatory");
        printConfigFooterField.setText(cfg.footerNote() != null ? cfg.footerNote() : "");
        printConfigLogoBox.setSelected(cfg.showCompanyLogo());
        printConfigBankBox.setSelected(cfg.showBankDetails());
        printConfigHsnBox.setSelected(cfg.showHsnSummary());
        printConfigWordsBox.setSelected(cfg.showAmountInWords());
        printConfigQrBox.setSelected(cfg.showSignedQr());
        printConfigGstinPanBox.setSelected(cfg.showGstinPan());
        printConfigNarrationBox.setSelected(cfg.showNarration());
    }

    private static String nonBlankOr(String raw, String fallback) {
        return raw == null || raw.isBlank() ? fallback : raw.trim();
    }

    private static String emptyToNull(String raw) {
        return raw == null || raw.isBlank() ? null : raw.trim();
    }

    private static String trimmedOrEmpty(String raw) {
        return raw == null ? "" : raw.trim();
    }

    private JMenuBar buildTopMenuBar() {
        JMenuBar bar = new JMenuBar();
        topMenusByKey.clear();

        this.companyVaultMenuItem = menuItemWithMnemonic(
            "Connected Portals & Banking Vault (SUPER_ADMIN) [V]",
            KeyEvent.VK_V,
            this::openGovernmentVaultIfSuperAdmin
        );
        List<JMenuItem> companyItems = new ArrayList<>(List.of(
            menuItemWithMnemonic("Create Company [C]", KeyEvent.VK_C, this::openCreateCompanyView),
            menuItemWithMnemonic("Alter Company [A]", KeyEvent.VK_A, this::openAlterCompanyView),
            menuItemWithMnemonic("Change Company [F3] [G]", KeyEvent.VK_G, () -> showView(VIEW_COMPANY_SELECTOR)),
            menuItemWithMnemonic("Select Company [Alt+F3] [S]", KeyEvent.VK_S, () -> showView(VIEW_COMPANY_SELECTOR)),
            menuItemWithMnemonic("Shut Company [Ctrl+F3] [H]", KeyEvent.VK_H, this::triggerShutActiveCompany),
            menuItemWithMnemonic("Features [F11] [F]", KeyEvent.VK_F, this::openF11CompanyFeaturesModal),
            menuItemWithMnemonic("Fiscal Years & Period Locks [P]", KeyEvent.VK_P, () -> {
                reportsExplorerPanel.activateRoute("ADMIN:PERIOD_LOCKS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItemWithMnemonic("Users, Roles & Security Console [U]", KeyEvent.VK_U, () -> {
                reportsExplorerPanel.activateRoute("ADMIN:CONSOLE", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItemWithMnemonic("Service API Keys, Passkeys & OIDC [K]", KeyEvent.VK_K, () -> {
                reportsExplorerPanel.activateRoute("ADMIN:SECURITY_KEYS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItem("Configure [F12]", this::openF12ConfigureModal),
            menuItem("MCA Edit Log [Alt+Q]", () -> {
                reportsExplorerPanel.activateRoute("AUDIT:EDIT_LOG", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItem("Backend API Server (IP & Port)", () -> showView(VIEW_PREFERENCES_AND_HELP)),
            menuItem("Sign In via External Browser (PKCE S256)", this::triggerExternalBrowserSignIn),
            menuItem("Sign Out", this::triggerSignOut)
        ));
        if (isSessionSuperAdmin()) {
            companyItems.add(companyVaultMenuItem);
        }
        bar.add(registerTopMenu("COMPANY", "K: Company", KeyEvent.VK_K, companyItems));

        bar.add(registerTopMenu("DATA", "Y: Data", KeyEvent.VK_Y, List.of(
            menuItemWithMnemonic("Backup Company Data [B]", KeyEvent.VK_B, () -> {
                reportsExplorerPanel.activateRoute("DATA:BACKUP", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItemWithMnemonic("Restore Company Data [R]", KeyEvent.VK_R, () -> {
                reportsExplorerPanel.activateRoute("DATA:RESTORE", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItemWithMnemonic("Split Financial Year [S]", KeyEvent.VK_S, () -> {
                reportsExplorerPanel.activateRoute("DATA:SPLIT", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItemWithMnemonic("Verify Company Data [V]", KeyEvent.VK_V, () -> {
                reportsExplorerPanel.activateRoute("DATA:VERIFY", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItemWithMnemonic("Repair / Rewrite Company Data [D]", KeyEvent.VK_D, () -> {
                reportsExplorerPanel.activateRoute("DATA:REPAIR", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItemWithMnemonic("Fiscal Period Locks [L]", KeyEvent.VK_L, () -> {
                reportsExplorerPanel.activateRoute("ADMIN:PERIOD_LOCKS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItemWithMnemonic("MC-AUDIT-2 Cryptographic Hash-Chain & Quarantine Console [Q]", KeyEvent.VK_Q, () -> {
                reportsExplorerPanel.activateRoute("AUDIT:HASH_CHAIN", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            })
        )));

        this.exchangeVaultMenuItem = menuItemWithMnemonic(
            "Connected Portals & Banking Vault (SUPER_ADMIN) [V]",
            KeyEvent.VK_V,
            this::openGovernmentVaultIfSuperAdmin
        );
        List<JMenuItem> exchangeItems = new ArrayList<>(List.of(
            menuItemWithMnemonic("Synchronization Rules & Offline Sync Log [S]", KeyEvent.VK_S, () -> {
                reportsExplorerPanel.activateRoute("EXCHANGE:SYNC_RULES", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItemWithMnemonic("Import Exceptions Queue [X]", KeyEvent.VK_X, () -> {
                reportsExplorerPanel.activateRoute("EXCHANGE:EXCEPTIONS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItemWithMnemonic("Extension Workbench (MC-EXTENSION-PACKAGE-1 / FEEL / DMN) [E]", KeyEvent.VK_E, () -> {
                reportsExplorerPanel.activateRoute("EXTENSION:WORKBENCH", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItemWithMnemonic("Read-Only ODBC Projection Query [O]", KeyEvent.VK_O, () -> {
                reportsExplorerPanel.activateRoute("EXTENSION:ODBC", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItem("Bank Reconciliation / Connected Statement Sync", () -> {
                reportsExplorerPanel.activateRoute("BANKING:BRS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItem("Send for e-Invoice / e-Way Bill (NIC Console)", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:EINVOICE", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItem("Rel 7.2 IMS Inward Workbench", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:IMS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItem("GSTIN Lookup (Sandbox / Air-Gap Safe) [Shift+F9]", () -> openGstinLookupModal(""))
        ));
        if (isSessionSuperAdmin()) {
            exchangeItems.add(0, exchangeVaultMenuItem);
        }
        bar.add(registerTopMenu("EXCHANGE", "Z: Exchange", KeyEvent.VK_Z, exchangeItems));

        bar.add(registerTopMenu("GOTO", "G: Go To", KeyEvent.VK_G, List.of(
            menuItem("Go To... [Alt+G]", () -> openGoToLauncherModal(false)),
            menuItem("Switch To... [Ctrl+G]", () -> openGoToLauncherModal(true)),
            menuItem("SmartFind Global Search [Alt+F / Ctrl+F]", this::openSmartFindModal),
            menuItemWithAccel(
                "Command Palette",
                platformAdapter.platformMenuKeyStroke(KeyEvent.VK_K, 0),
                this::openCommandsMenuModal
            )
        )));

        bar.add(registerTopMenu("IMPORT", "O: Import", KeyEvent.VK_O, List.of(
            menuItemWithMnemonic("Import Masters (XML / JSONEx) [M]", KeyEvent.VK_M, () -> {
                reportsExplorerPanel.activateRoute("EXCHANGE:XML_JSON", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
                openXmlJsonExModal("IMPORT", "XML", "MASTERS");
            }),
            menuItemWithMnemonic("Import Transactions (XML / JSONEx) [T]", KeyEvent.VK_T, () -> {
                reportsExplorerPanel.activateRoute("EXCHANGE:XML_JSON", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
                openXmlJsonExModal("IMPORT", "XML", "VOUCHERS");
            }),
            menuItemWithMnemonic("7-Step Guided Spreadsheet Importer (.xlsx/.ods/.csv) [S]", KeyEvent.VK_S, () -> {
                reportsExplorerPanel.activateRoute("EXCHANGE:SPREADSHEET", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItemWithMnemonic("Native .1800 Company Migration [N]", KeyEvent.VK_N, () -> {
                reportsExplorerPanel.activateRoute("EXCHANGE:LEGACY_1800", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItemWithMnemonic("Import Bank Statement (CSV / MT940 / CAMT.053 / Excel) [B]", KeyEvent.VK_B, () -> {
                reportsExplorerPanel.activateRoute("BANKING:BRS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
                openBankStatementImportModal();
            }),
            menuItemWithMnemonic("Import GSTR-2B Portal JSON [G]", KeyEvent.VK_G, () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:GSTR_2B", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
                openGstr2bImportModal();
            }),
            menuItemWithMnemonic("Static .tdl Importer & Parity Matrix [L]", KeyEvent.VK_L, () -> {
                reportsExplorerPanel.activateRoute("EXTENSION:TDL_IMPORTER", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItemWithMnemonic("Manage Mapping Templates [E]", KeyEvent.VK_E, () -> {
                reportsExplorerPanel.activateRoute("EXCHANGE:TEMPLATES", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItem("Import Rel 7.2 IMS Portal JSON", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:IMS", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
                openImsImportModal();
            }),
            menuItem("Import Offline NIC e-Invoice / e-Way Bill JSON", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:EINVOICE", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
                openNicOfflineImportModal(false);
            }),
            menuItem("Stage Document for OCR Review", () -> {
                reportsExplorerPanel.activateRoute("BANKING:OCR_STAGING", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
                openOcrStageDocumentModal();
            }),
            menuItem("Import Configuration", this::openF12ConfigureModal)
        )));

        bar.add(registerTopMenu("EXPORT", "E: Export", KeyEvent.VK_E, List.of(
            menuItemWithMnemonic("Export Current Report / Statement PDF [C]", KeyEvent.VK_C, () -> openReportOutputModal(
                this::executeDefaultPrintDispatch,
                this::executeDefaultPdfExportDispatch
            )),
            menuItemWithMnemonic("Export Masters (XML / JSONEx) [M]", KeyEvent.VK_M, () -> {
                reportsExplorerPanel.activateRoute("EXCHANGE:XML_JSON", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
                openXmlJsonExModal("EXPORT", "XML", "MASTERS");
            }),
            menuItemWithMnemonic("Export Transactions (XML / JSONEx) [T]", KeyEvent.VK_T, () -> {
                reportsExplorerPanel.activateRoute("EXCHANGE:XML_JSON", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
                openXmlJsonExModal("EXPORT", "XML", "VOUCHERS");
            }),
            menuItemWithMnemonic("Export Spreadsheet (.xlsx / CSV / HTML) [X]", KeyEvent.VK_X, () -> {
                reportsExplorerPanel.activateRoute("EXCHANGE:XML_JSON", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
                openXmlJsonExModal("EXPORT", "EXCEL", "ALL");
            }),
            menuItem("Export Schedule III Excel (.xlsx)", this::executeScheduleIiiExcelExport),
            menuItemWithMnemonic("Export Statutory Return (GSTR-1 / 3B / 9) [R]", KeyEvent.VK_R, () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:GSTR_1", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItem("Export TDS 26Q / TCS 27EQ Protean FVU 1.2", () -> {
                reportsExplorerPanel.activateRoute("STAT_REPORT:TDS_26Q", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItem("Export Configuration", this::openF12ConfigureModal)
        )));

        bar.add(registerTopMenu("SHARE", "M: Share", KeyEvent.VK_M, List.of(
            menuItem("Email / Share Current Document", () -> openReportOutputModal(
                this::executeDefaultPrintDispatch,
                this::executeDefaultPdfExportDispatch
            )),
            menuItem("Print / Share Dispatch Status", () -> showView(VIEW_DEVICE_CONSOLE)),
            menuItem("Outbound Connector Configuration", () -> showView(VIEW_PREFERENCES_AND_HELP))
        )));

        bar.add(registerTopMenu("PRINT", "P: Print", KeyEvent.VK_P, List.of(
            menuItemWithAccel(
                "Print Current Document",
                platformAdapter.platformMenuKeyStroke(KeyEvent.VK_P, 0),
                () -> openReportOutputModal(
                    this::executeDefaultPrintDispatch,
                    this::executeDefaultPdfExportDispatch
                )
            ),
            menuItem("Print Others (Multi-Voucher / Ledger)", () -> openReportOutputModal(
                this::executeDefaultPrintDispatch,
                this::executeDefaultPdfExportDispatch
            )),
            menuItem("Cheque Printing (CTS-2010 A/c Payee PDF)", () -> {
                reportsExplorerPanel.activateRoute("BANKING:CHEQUE_PRINT", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
            }),
            menuItem("Print Configuration", this::openPrintConfigurationModal),
            menuItem("Local Printer & Peripheral Profiles", () -> showView(VIEW_DEVICE_CONSOLE))
        )));

        bar.add(registerTopMenu("HELP", "F1: Help", KeyEvent.VK_H, List.of(
            menuItem("Contextual Help [F1]", this::openContextualHelpForCurrentScreen),
            menuItem("Keyboard Shortcuts Reference", () -> openHelpForContext("HELP-110-026", "Help Menu")),
            menuItemWithAccel(
                "Appearance, Scaling & Keyboard Preferences",
                platformAdapter.platformMenuKeyStroke(KeyEvent.VK_COMMA, 0),
                () -> showView(VIEW_PREFERENCES_AND_HELP)
            ),
            menuItem("Local Printers & Devices Help", () -> openHelpForContext("HELP-110-027", "Help Menu")),
            menuItem("Troubleshooting & Diagnostics", () -> openMessageDetailsModal(lastDiagnosticMessage)),
            menuItem("About MoneyCraft Desktop", platformAdapter::triggerAbout)
        )));
        return bar;
    }

    private JMenu registerTopMenu(String key, String title, int mnemonicVk, List<JMenuItem> items) {
        JMenu menu = new JMenu(title);
        menu.setMnemonic(mnemonicVk);
        for (JMenuItem item : items) {
            menu.add(item);
        }
        topMenusByKey.put(key, menu);
        return menu;
    }

    private static JMenuItem menuItem(String label, Runnable action) {
        JMenuItem item = new JMenuItem(label);
        item.addActionListener(e -> action.run());
        return item;
    }

    private static JMenuItem menuItemWithMnemonic(String label, int mnemonicVk, Runnable action) {
        JMenuItem item = new JMenuItem(label);
        item.setMnemonic(mnemonicVk);
        item.addActionListener(e -> action.run());
        return item;
    }

    private static JMenuItem menuItemWithAccel(String label, KeyStroke accelerator, Runnable action) {
        JMenuItem item = new JMenuItem(label);
        if (accelerator != null) {
            item.setAccelerator(accelerator);
        }
        item.addActionListener(e -> action.run());
        return item;
    }

    private JPanel buildTopHeader() {
        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setBackground(BrandSwingTheme.WHITE);
        header.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BrandSwingTheme.INK, 1),
            BorderFactory.createEmptyBorder(8, 12, 8, 12)
        ));

        JLabel brandTitle = new JLabel("MoneyCraft 1.0.0");
        brandTitle.setFont(theme.headingFont(18));
        brandTitle.setForeground(BrandSwingTheme.INK);

        JPanel navButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        navButtons.setBackground(BrandSwingTheme.WHITE);
        navButtons.add(createNavButton("Gateway", VIEW_GATEWAY, StateTokenRole.ACTION_SECONDARY));
        navButtons.add(createNavButton("Companies [F3]", VIEW_COMPANY_SELECTOR, StateTokenRole.ACTION_SECONDARY));
        navButtons.add(createNavButton("Voucher Entry", VIEW_VOUCHER_ENTRY, StateTokenRole.ACTION_PRIMARY));
        navButtons.add(createNavButton("Day Book", VIEW_DAY_BOOK, StateTokenRole.ACTION_SECONDARY));
        navButtons.add(createNavButton("Trial Balance", VIEW_TRIAL_BALANCE, StateTokenRole.ACTION_SECONDARY));
        navButtons.add(createNavButton("Settings", VIEW_PREFERENCES_AND_HELP, StateTokenRole.ACTION_SECONDARY));
        navButtons.add(createNavButton("Print & Devices", VIEW_DEVICE_CONSOLE, StateTokenRole.ACTION_SECONDARY));

        JButton helpTrigger = theme.createStyledActionButton("Help [F1]", StateTokenRole.ACTION_SECONDARY);
        helpTrigger.setPreferredSize(new Dimension(100, 32));
        helpTrigger.getAccessibleContext().setAccessibleName("Help with current screen");
        helpTrigger.addActionListener(e -> openContextualHelpForCurrentScreen());
        navButtons.add(helpTrigger);

        header.add(brandTitle, BorderLayout.WEST);
        header.add(activeViewBadge, BorderLayout.CENTER);
        header.add(navButtons, BorderLayout.EAST);
        return header;
    }

    private JPanel buildRightFunctionRail() {
        JPanel rail = new JPanel(new GridLayout(11, 1, 4, 4));
        rail.setBackground(BrandSwingTheme.PAPER);
        rail.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 0));

        rail.add(createActionBtn("F2: Date", () -> openContextDateDialogModal(activeContextDate)));
        rail.add(createActionBtn("F3: Company", () -> showView(VIEW_COMPANY_SELECTOR)));
        rail.add(createActionBtn("F4: Contra", () -> selectVoucherType("Contra")));
        rail.add(createActionBtn("F5: Payment", () -> selectVoucherType("Payment")));
        rail.add(createActionBtn("F6: Receipt", () -> selectVoucherType("Receipt")));
        rail.add(createActionBtn("F7: Journal", () -> selectVoucherType("Journal")));
        rail.add(createActionBtn("F8: Sales", () -> selectVoucherType("Sales")));
        rail.add(createActionBtn("F9: Purchase", () -> selectVoucherType("Purchase")));
        rail.add(createActionBtn("F10: Other Vch", this::openOtherVouchersPickerModal));
        rail.add(createActionBtn("F11: Features", this::openF11CompanyFeaturesModal));
        rail.add(createActionBtn("F12: Configure", this::openF12ConfigureModal));
        return rail;
    }

    private JButton createActionBtn(String label, Runnable r) {
        JButton btn = theme.createStyledActionButton(label, StateTokenRole.ACTION_SECONDARY);
        btn.addActionListener(e -> r.run());
        return btn;
    }

    private JPanel buildStatusFooter() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(BrandSwingTheme.PAPER);
        footer.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        footer.add(statusBannerLabel, BorderLayout.WEST);
        footer.add(wedgeScannerToggle, BorderLayout.EAST);
        return footer;
    }

    private JPanel buildGatewayPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBackground(BrandSwingTheme.WHITE);
        panel.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        panel.add(gatewayBreadcrumbLabel, BorderLayout.NORTH);
        panel.add(new JScrollPane(gatewayItemsPanel), BorderLayout.CENTER);
        return panel;
    }

    private void rebuildGatewayMenuButtons() {
        gatewayItemsPanel.removeAll();
        List<GatewayCascadeTree.MenuNode> nodes = gatewayTree.currentItems();
        for (int i = 0; i < nodes.size(); i++) {
            int idx = i;
            GatewayCascadeTree.MenuNode node = nodes.get(i);
            String suffix = node.children().isEmpty() ? "" : "  >";
            JButton itemBtn = theme.createStyledActionButton(
                "[" + node.mnemonic() + "] " + node.label() + suffix,
                i == gatewayTree.selectedIndex() ? StateTokenRole.ACTION_PRIMARY : StateTokenRole.ACTION_SECONDARY
            );
            itemBtn.addActionListener(e -> {
                gatewayTree.setSelectedIndex(idx);
                triggerGatewayEnter();
            });
            gatewayItemsPanel.add(itemBtn);
        }
        gatewayItemsPanel.revalidate();
    }

    private JPanel buildCompanySelectorPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBackground(BrandSwingTheme.WHITE);
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        companySearchField.getDocument().addDocumentListener(new SimpleDocumentListener(this::applyCompanySearchFilter));
        companySearchField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_DOWN) {
                    moveCompanyTableSelection(1);
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_UP) {
                    moveCompanyTableSelection(-1);
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    openSelectedCompanyFromTable();
                    e.consume();
                }
            }
        });
        companyTable.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    openSelectedCompanyFromTable();
                    e.consume();
                }
            }
        });

        JPanel topRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        topRow.setBackground(BrandSwingTheme.WHITE);
        topRow.add(new JLabel("Search Company:"));
        topRow.add(companySearchField);
        JButton createCompanyBtn = theme.createStyledActionButton("Create Company", StateTokenRole.ACTION_PRIMARY);
        createCompanyBtn.addActionListener(e -> openCreateCompanyView());
        topRow.add(createCompanyBtn);
        JButton alterCompanyBtn = theme.createStyledActionButton("Alter Company", StateTokenRole.ACTION_SECONDARY);
        alterCompanyBtn.addActionListener(e -> openAlterCompanyView());
        topRow.add(alterCompanyBtn);
        JButton migrateBtn = theme.createStyledActionButton("Migrate .1800", StateTokenRole.ACTION_SECONDARY);
        migrateBtn.addActionListener(e -> {
            reportsExplorerPanel.activateRoute("EXCHANGE:LEGACY_1800", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
        });
        topRow.add(migrateBtn);
        JButton serverConfigBtn = theme.createStyledActionButton("Server IP & Port", StateTokenRole.ACTION_SECONDARY);
        serverConfigBtn.addActionListener(e -> showView(VIEW_PREFERENCES_AND_HELP));
        topRow.add(serverConfigBtn);
        topRow.add(backendApiEndpointBadge);
        panel.add(topRow, BorderLayout.NORTH);

        panel.add(new JScrollPane(companyTable), BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setBackground(BrandSwingTheme.WHITE);
        JButton shutBtn = theme.createStyledActionButton("Shut Company [Ctrl+F3]", StateTokenRole.ACTION_SECONDARY);
        shutBtn.addActionListener(e -> triggerShutActiveCompany());
        JButton openBtn = theme.createStyledActionButton("Open [O/o]", StateTokenRole.ACTION_PRIMARY);
        openBtn.addActionListener(e -> openSelectedCompanyFromTable());
        JButton closeBtn = theme.createStyledActionButton("Close [C/c]", StateTokenRole.ACTION_SECONDARY);
        closeBtn.addActionListener(e -> showView(VIEW_GATEWAY));
        actions.add(shutBtn);
        actions.add(openBtn);
        actions.add(closeBtn);
        panel.add(actions, BorderLayout.SOUTH);
        return panel;
    }

    private void applyCompanySearchFilter() {
        String raw = companySearchField.getText();
        String needle = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (needle.isEmpty()) {
            companyTableSorter.setRowFilter(null);
        } else {
            companyTableSorter.setRowFilter(new RowFilter<DefaultTableModel, Integer>() {
                @Override
                public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> entry) {
                    for (int col = 0; col < entry.getValueCount(); col++) {
                        String val = entry.getStringValue(col);
                        if (val != null && val.toLowerCase(Locale.ROOT).contains(needle)) {
                            return true;
                        }
                    }
                    return false;
                }
            });
        }
        if (companyTable.getRowCount() > 0 && companyTable.getSelectedRow() < 0) {
            companyTable.setRowSelectionInterval(0, 0);
        }
    }

    private void moveCompanyTableSelection(int delta) {
        int count = companyTable.getRowCount();
        if (count <= 0) {
            return;
        }
        int current = companyTable.getSelectedRow();
        int next = current < 0 ? 0 : Math.max(0, Math.min(count - 1, current + delta));
        companyTable.setRowSelectionInterval(next, next);
    }

    public void openSelectedCompanyFromTable() {
        Optional<CompanyDto> chosenOpt = resolveSelectedCompanyFromTable();
        if (chosenOpt.isPresent()) {
            activateSelectedCompany(chosenOpt.get());
            showView(VIEW_GATEWAY);
            return;
        }
        if (sessionCoordinator != null && sessionCoordinator.activeCompany().isPresent()) {
            activateSelectedCompany(sessionCoordinator.activeCompany().get());
            showView(VIEW_GATEWAY);
            return;
        }
        statusBannerLabel.setText("No company selected");
    }

    private Optional<CompanyDto> resolveSelectedCompanyFromTable() {
        int viewRow = companyTable.getSelectedRow();
        if (viewRow < 0 && companyTable.getRowCount() > 0) {
            viewRow = 0;
        }
        if (viewRow >= 0 && viewRow < companyTable.getRowCount()) {
            int modelRow = companyTable.convertRowIndexToModel(viewRow);
            if (modelRow >= 0 && modelRow < loadedCompanies.size()) {
                return Optional.of(loadedCompanies.get(modelRow));
            }
        }
        return Optional.empty();
    }

    private Optional<CompanyDto> resolveSelectedOrActiveCompany() {
        if (VIEW_COMPANY_SELECTOR.equals(activeViewName)) {
            Optional<CompanyDto> fromTable = resolveSelectedCompanyFromTable();
            if (fromTable.isPresent()) {
                return fromTable;
            }
            return resolveActiveCompanyDto();
        }
        Optional<CompanyDto> active = resolveActiveCompanyDto();
        if (active.isPresent()) {
            return active;
        }
        return resolveSelectedCompanyFromTable();
    }

    private Optional<CompanyDto> resolveActiveCompanyDto() {
        if (sessionCoordinator != null && sessionCoordinator.activeCompany().isPresent()) {
            return sessionCoordinator.activeCompany();
        }
        UUID activeId = epochGuard.activeCompanyId();
        if (activeId != null) {
            return loadedCompanies.stream().filter(c -> activeId.equals(c.id())).findFirst();
        }
        return loadedCompanies.isEmpty() ? Optional.empty() : Optional.of(loadedCompanies.get(0));
    }

    public void activateSelectedCompany(CompanyDto company) {
        Objects.requireNonNull(company, "company must not be null");
        if (company.id() != null) {
            openCompanyIds.add(company.id());
        }
        if (sessionCoordinator != null) {
            String etag = company.versionNo() > 0L
                ? "\"v" + company.versionNo() + "\""
                : sessionCoordinator.activeCompanyEtag().orElse("\"1\"");
            sessionCoordinator.selectCompany(company, etag);
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            if (company.id() != null) {
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard,
                    snap,
                    sessionCoordinator.apiClient().listPeriods(company.id()),
                    periods -> {
                        if (periods != null && !periods.isEmpty()) {
                            Map<String, Object> first = periods.get(0);
                            LocalDate start = parseFlexibleLocalDate(
                                first.get("startDate") == null ? null : String.valueOf(first.get("startDate"))
                            );
                            LocalDate end = parseFlexibleLocalDate(
                                first.get("endDate") == null ? null : String.valueOf(first.get("endDate"))
                            );
                            if (start != null && end != null) {
                                this.activeReportFromDate = start;
                                this.activeReportToDate = end;
                                sessionCoordinator.setActivePeriod(activeReportFromDate, activeReportToDate);
                            }
                        }
                    },
                    err -> statusBannerLabel.setText("Warning: failed loading periods: " + extractErrorMessage(err)),
                    null
                );
                loadCompanyF12ConfigIfConnected(company.id());
                invalidateVoucherMastersCache();
                loadVoucherLedgersIfConnected(true);
            }
        } else if (company.id() != null) {
            invalidateVoucherMastersCache();
            epochGuard.onCompanySwitched(company.id());
        }
        hydrateF11ControlsFromCompany(company);
        statusBannerLabel.setText("Company selected: " + company.legalName() + " (" + company.code() + ")");
    }

    public void triggerSignOut() {
        invalidateVoucherMastersCache();
        if (sessionCoordinator != null) {
            sessionCoordinator.signOut();
        }
        epochGuard.onCompanySwitched(null);
        statusBannerLabel.setText("Signed out");
        showView(VIEW_COMPANY_SELECTOR);
    }

    public void triggerExternalBrowserSignIn() {
        statusBannerLabel.setText("Launching system browser PKCE");
        if (sessionCoordinator != null) {
            sessionCoordinator.signInAndDeliverOnEdt(
                Duration.ofSeconds(30),
                companies -> {
                    populateCompanies(companies);
                    statusBannerLabel.setText("Signed in via external browser PKCE (" + companies.size() + " companies)");
                },
                err -> openErrorRecoverableModal(err.getMessage(), false, null)
            );
        }
    }

    private JPanel buildCompanyCreatePanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBackground(BrandSwingTheme.WHITE);
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel header = new JPanel(new BorderLayout(4, 4));
        header.setBackground(BrandSwingTheme.WHITE);
        header.add(companyFormHeadingLabel, BorderLayout.NORTH);
        header.add(companyFormErrorLabel, BorderLayout.SOUTH);
        panel.add(header, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridLayout(16, 2, 8, 6));
        form.setBackground(BrandSwingTheme.WHITE);
        form.add(new JLabel("Company Data Code:"));
        form.add(createCompanyCodeField);
        form.add(new JLabel("Company Legal Name:"));
        form.add(createCompanyNameField);
        form.add(new JLabel("Mailing Name:"));
        form.add(createCompanyMailingNameField);
        form.add(new JLabel("Address:"));
        form.add(createCompanyAddressField);
        form.add(new JLabel("Country Code:"));
        form.add(createCompanyCountryField);
        form.add(new JLabel("State / GST Jurisdiction (38 Codes):"));
        form.add(createCompanyStateComboBox);
        form.add(new JLabel("Pincode:"));
        form.add(createCompanyPincodeField);
        form.add(new JLabel("Telephone:"));
        form.add(createCompanyTelephoneField);
        form.add(new JLabel("Email:"));
        form.add(createCompanyEmailField);
        form.add(new JLabel("Website:"));
        form.add(createCompanyWebsiteField);
        form.add(new JLabel("PAN:"));
        form.add(createCompanyPanField);
        form.add(new JLabel("TAN (10-char NSDL):"));
        form.add(createCompanyTanField);
        form.add(new JLabel("CIN:"));
        form.add(createCompanyCinField);
        form.add(new JLabel("Financial Year Begins From (YYYY-MM-DD):"));
        form.add(createCompanyFyFromField);
        form.add(new JLabel("Books Beginning From (YYYY-MM-DD):"));
        form.add(createCompanyBooksFromField);
        form.add(new JLabel("Base Currency:"));
        form.add(new JLabel("\u20B9 (INR — Indian Rupee, exact BigDecimal scale 2)"));
        panel.add(new JScrollPane(form), BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setBackground(BrandSwingTheme.WHITE);
        JButton cancelBtn = theme.createStyledActionButton("Cancel [Esc]", StateTokenRole.ACTION_SECONDARY);
        cancelBtn.addActionListener(e -> showView(VIEW_COMPANY_SELECTOR));
        companyFormAcceptButton.addActionListener(e -> {
            if (companyFormAlterMode) {
                submitAlterCompany();
            } else {
                submitCreateCompanyAndOpenF11Features(null);
            }
        });
        actions.add(cancelBtn);
        actions.add(companyFormAcceptButton);
        panel.add(actions, BorderLayout.SOUTH);
        return panel;
    }

    private MastersWorkbenchPanel buildMastersPanel() {
        MastersWorkbenchPanel panel = new MastersWorkbenchPanel(
            theme,
            mastersTableModel,
            activeMasterRouteLabel,
            statusBannerLabel,
            epochGuard,
            () -> sessionCoordinator,
            callback -> openInlineLedgerCreateModal("New Master Account", callback)
        );
        panel.setInlineMasterModalOpener(this::openInlineMasterModal);
        panel.setDeleteConfirmationHandler(this::openMasterDeleteConfirmModal);
        panel.setEditLogModalOpener(target ->
            openEditLogRedlineModal(target.entityType(), target.entityId(), target.displayName())
        );
        panel.setSpellingErrorHandler(this::openSpellingErrorModal);
        panel.setOnMasterMutatedCallback(this::invalidateVoucherMastersCache);
        return panel;
    }

    private VoucherEntryPanel buildVoucherEntryPanel() {
        VoucherEntryPanel panel = new VoucherEntryPanel(
            theme,
            activeVoucherTypeLabel,
            activeVoucherModeLabel,
            voucherNumberField,
            voucherLedgerCombo,
            voucherDebitField,
            voucherCreditField,
            voucherNarrationField,
            barcodeCaptureField,
            scaleWeightStatusLabel,
            voucherLinesTableModel
        );
        panel.setOnDirtyCallback(() -> this.voucherDraftDirty = true);
        panel.setOnLookupLedgerAction(() -> openLedgerLookupModal(
            selected -> voucherLedgerField.setText(selected),
            () -> openInlineLedgerCreateModal("Inline Ledger", selected -> voucherLedgerField.setText(selected))
        ));
        panel.setOnSaveDraftAction(() -> submitVoucherSaveOrAccept(null, null, "journal.saveDraft"));
        panel.setOnAcceptPostAction(() -> submitVoucherSaveOrAccept(null, null, "voucher.accept"));
        panel.setOnApproveAction(() -> openApproveConfirmationModal(() -> statusBannerLabel.setText("Approved")));
        panel.setOnTaxAnalysisAction(this::openGstTaxAnalysisModal);
        panel.setOnAutofillAction(this::executeGstAutofill);
        panel.setOnRequestBillWiseDialog(this::openBillWiseAllocationModal);
        panel.setOnRequestGodownBatchDialog(this::openGodownBatchAllocationModal);
        panel.setOnRequestCostCentreDialog(this::openCostCentreAllocationModal);
        panel.setOnRequestBankAllocDialog(this::openBankAllocationModal);
        panel.setOnRequestOpenOrderPicker(this::openOpenOrderPickerModal);
        panel.setOnRequestBomPreview(this::executeManufacturingBomPreview);
        panel.setOnRequestPhysicalStockPreview(this::executePhysicalStockPreview);
        return panel;
    }

    private DayBookPanel buildDayBookPanel() {
        DayBookPanel panel = new DayBookPanel(theme, dayBookTableModel);
        panel.setOnAlterVoucher(v -> openVoucherByIdForAlter(v.id(), false));
        panel.setOnAddVoucher(v -> openBlankVoucherSeededFromDayBook(v, false));
        panel.setOnInsertVoucher(v -> openBlankVoucherSeededFromDayBook(v, true));
        panel.setOnDuplicateVoucher(v -> openVoucherByIdForAlter(v.id(), true));
        panel.setOnCancelVoucher(this::openCancelVoucherConfirmModal);
        panel.setOnDeleteVoucher(this::openDeleteVoucherConfirmModal);
        panel.setOnEditLogVoucher(v -> openEditLogRedlineModal("VOUCHER", v.id(), v.voucherNumber()));
        panel.setOnFilterVoucherTypeRequested(this::openDayBookVoucherTypeFilterModal);
        panel.setOnReloadRequested(this::loadDayBookFromServerIfConnected);
        return panel;
    }

    private JPanel buildTrialBalancePanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBackground(BrandSwingTheme.WHITE);
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel top = new JPanel(new BorderLayout(6, 4));
        top.setBackground(BrandSwingTheme.WHITE);
        JPanel headerRow = new JPanel(new BorderLayout(8, 0));
        headerRow.setBackground(BrandSwingTheme.WHITE);
        headerRow.add(trialBalanceEmptyStateLabel, BorderLayout.WEST);
        headerRow.add(trialBalanceSummaryLabel, BorderLayout.CENTER);
        headerRow.add(reportDetailModeBadge, BorderLayout.EAST);
        top.add(headerRow, BorderLayout.NORTH);

        JPanel tbToolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        tbToolbar.setBackground(BrandSwingTheme.PAPER);
        tbToolbar.add(trialBalanceDrillLabel);
        JButton detailedBtn = theme.createStyledActionButton("Detailed [Alt+F1]", StateTokenRole.ACTION_SECONDARY);
        detailedBtn.addActionListener(e -> {
            reportDetailedMode = !reportDetailedMode;
            reportDetailModeBadge.setText(reportDetailedMode ? "Detailed" : "Condensed");
            if (lastTrialBalanceReport != null) {
                populateTrialBalanceReport(lastTrialBalanceReport);
            }
        });
        JButton ledgerWiseBtn = theme.createStyledActionButton("Ledger-wise [F5]", StateTokenRole.ACTION_SECONDARY);
        ledgerWiseBtn.addActionListener(e -> {
            toggleTrialBalanceLedgerWiseView();
            if (lastTrialBalanceReport != null) {
                populateTrialBalanceReport(lastTrialBalanceReport);
            }
            loadTrialBalanceFromServerIfConnected();
        });
        JButton basisBtn = theme.createStyledActionButton("Basis [Ctrl+B]", StateTokenRole.ACTION_SECONDARY);
        basisBtn.addActionListener(e -> openInventoryBasisOfValuesModal());
        JButton addColBtn = theme.createStyledActionButton("+Col [Alt+C]", StateTokenRole.ACTION_SECONDARY);
        addColBtn.addActionListener(e -> openComparativeColumnModal(false));
        JButton autoColBtn = theme.createStyledActionButton("Auto Col [Alt+N]", StateTokenRole.ACTION_SECONDARY);
        autoColBtn.addActionListener(e -> openAutoColumnModal());
        tbToolbar.add(detailedBtn);
        tbToolbar.add(ledgerWiseBtn);
        tbToolbar.add(basisBtn);
        tbToolbar.add(addColBtn);
        tbToolbar.add(autoColBtn);
        top.add(tbToolbar, BorderLayout.SOUTH);
        panel.add(top, BorderLayout.NORTH);

        this.trialBalanceTable = new JTable(trialBalanceTableModel);
        this.trialBalanceTable.setFont(theme.amountFont(13));
        this.trialBalanceTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.trialBalanceTable.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER && !e.isShiftDown() && !e.isControlDown() && !e.isAltDown()) {
                    if (drillIntoTrialBalanceHighlightedRow()) {
                        e.consume();
                    }
                } else if (e.getKeyCode() == KeyEvent.VK_BACK_SPACE && !e.isControlDown() && !e.isAltDown()) {
                    if (stepUpTrialBalanceDrillDown()) {
                        e.consume();
                    }
                }
            }
        });
        panel.add(new JScrollPane(trialBalanceTable), BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setBackground(BrandSwingTheme.WHITE);
        JButton outputBtn = theme.createStyledActionButton("Print / Export [Ctrl+P]", StateTokenRole.ACTION_PRIMARY);
        outputBtn.addActionListener(e -> openReportOutputModal(
            this::executeDefaultPrintDispatch,
            this::executeDefaultPdfExportDispatch
        ));
        actions.add(outputBtn);
        panel.add(actions, BorderLayout.SOUTH);
        return panel;
    }

    private ReportsWorkbenchPanel buildReportsExplorerPanel() {
        ReportsWorkbenchPanel panel = new ReportsWorkbenchPanel(
            theme,
            reportsExplorerTableModel,
            activeReportRouteLabel,
            statusBannerLabel,
            epochGuard,
            () -> sessionCoordinator,
            () -> openReportFiltersModal(
                activeReportFromDate,
                activeReportToDate,
                () -> statusBannerLabel.setText("Applied report filters: " + activeReportFromDate + " .. " + activeReportToDate)
            ),
            () -> openReportOutputModal(
                this::executeDefaultPrintDispatch,
                this::executeDefaultPdfExportDispatch
            )
        );
        panel.setOnOpenVoucherForAlter(voucherId -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName) && goToStack.size() < MAX_GOTO_STACK_DEPTH) {
                int selRow = Math.max(0, panel.reportTable().getSelectedRow());
                pushCurrentFrameOntoGoToStack(panel.reportTable(), true, selRow);
            }
            openVoucherByIdForAlter(voucherId, false);
        });
        panel.setOnOpenVoucherEditLog((voucherId, ref) -> openEditLogRedlineModal("VOUCHER", voucherId, ref));
        panel.setOnRequestApprovalModal(this::openApprovalQueueApproveModal);
        panel.setOnRequestRejectModal(this::openApprovalQueueRejectModal);
        panel.setOnRequestPrecloseOrderModal(this::openOrderPrecloseModal);
        panel.setOnRequestBasisOfValuesModal(this::openInventoryBasisOfValuesModal);
        panel.setOnRequestAddColumnModal(() -> openComparativeColumnModal(false));
        panel.setOnRequestStockQueryJump(this::openStockQueryOverlayForItem);
        panel.setOnOpenMasterRoute(route -> {
            this.activeMasterRoute = route;
            this.mastersPanel.activateRoute(route);
            showView(VIEW_MASTERS);
            statusBannerLabel.setText("Drilled to Master: " + route);
        });
        panel.setOnOpenDayBook(() -> {
            showView(VIEW_DAY_BOOK);
            loadDayBookFromServerIfConnected();
        });
        panel.setOnRequestAgeingBucketsModal(this::openAgeingBucketsModal);
        panel.setOnRequestSwitchTargetModal(this::openReportSwitchTargetModal);
        panel.setOnRequestScheduleIiiExcelExport(this::executeScheduleIiiExcelExport);
        panel.setOnRequestAutoColumnModal(this::openAutoColumnModal);
        panel.setOnRequestUncertainResolveModal(this::openGstUncertainResolveModal);
        panel.setOnRequestGstr2bImportModal(this::openGstr2bImportModal);
        panel.setOnRequestGstr2bManualMatchModal(this::openGstr2bManualMatchModal);
        panel.setOnRequestImsActionModal(this::openImsActionModal);
        panel.setOnRequestImsImportModal(this::openImsImportModal);
        panel.setOnRequestImsRemarksModal(this::openImsRemarksModal);
        panel.setOnRequestGstinLookupModal(this::openGstinLookupModal);
        panel.setOnRequestNicCancelModal(this::openNicCancelModal);
        panel.setOnRequestNicOfflineImportModal(this::openNicOfflineImportModal);
        panel.setOnRequestEwbPartBModal(this::openEwbPartBModal);
        panel.setOnRequestEwbExtendModal(this::openEwbExtendModal);
        panel.setOnRequestTdsChallanModal(this::openTdsChallanModal);
        panel.setOnRequestEnterQuarantineModal(this::openQuarantineEnterModal);
        panel.setOnRequestRecoverQuarantineModal(this::openQuarantineRecoverModal);
        panel.setOnAuditChainVerified(verify -> {
            if (verify != null) {
                boolean brokenOrQuarantined = !verify.verified() || verify.quarantined();
                String reason = !verify.verified()
                    ? (verify.failureDetail() != null ? verify.failureDetail() : "Hash-chain mismatch detected")
                    : verify.quarantineReason();
                updateSystemQuarantineState(brokenOrQuarantined, reason, verify.failureSequenceNo());
            }
        });
        panel.setOnOpenEntityEditLog(this::openEditLogRedlineModal);
        panel.setOnSaveExportedBytes((fileName, bytes, summary) ->
            saveExportedBytesAndNotify(fileName, bytes, fileName != null && fileName.endsWith(".xlsx"), summary)
        );
        // Wave 7 Banking, Auto-BRS, Cheques, Deposit Slips, PDC, OCR & SUPER_ADMIN Vault callbacks
        panel.setOnRequestBankStatementImportModal(this::openBankStatementImportModal);
        panel.setOnRequestBrsConfigureModal(this::openBrsConfigureModal);
        panel.setOnRequestManualReconcileModal(this::openManualReconcileModal);
        panel.setOnRequestRejectBrsMatchModal(this::openRejectBrsMatchModal);
        panel.setOnRequestCreateBankVoucherModal(this::openCreateVoucherFromBankLinesModal);
        panel.setOnRequestChequeBookCreateModal(this::openChequeBookCreateModal);
        panel.setOnRequestChequeStatusModal(this::openChequeStatusModal);
        panel.setOnRequestChequePrintConfigModal(this::openChequePrintConfigModal);
        panel.setOnRequestChequePrintPdfDispatch(this::dispatchChequePrintPdf);
        panel.setOnRequestCashDenominationModal(this::openCashDenominationModal);
        panel.setOnRequestPdcRegularizeModal(this::openPdcRegularizeModal);
        panel.setOnRequestPdcCancelModal(this::openPdcCancelModal);
        panel.setOnRequestOcrStageModal(this::openOcrStageDocumentModal);
        panel.setOnRequestOcrReviewModal(this::openOcrReviewAndConvertModal);
        panel.setOnRequestOcrRejectModal(this::openOcrRejectModal);
        panel.setOnRequestVaultProfileEditorModal(this::openVaultProfileEditorModal);
        panel.setOnRequestVaultCredentialModal(this::openVaultCredentialModal);
        panel.setOnRequestVaultValidateAction(this::triggerVaultValidateWithStepUp);
        panel.setOnRequestVaultActivateAction(this::triggerVaultActivateWithStepUp);
        panel.setOnRequestVaultDisableModal(this::openVaultDisableModal);
        panel.setOnRequestConnectedBankPullModal(this::openConnectedBankPullModal);
        panel.setOnRequestConnectedBankPayoutModal(this::openConnectedBankPayoutModal);
        // Wave 8 Native .1800 Migration, 7-Step Spreadsheet, Exchange, Extensions/TDL, Admin & Alt+Y Data Ops callbacks
        panel.setOnRequestStageLegacy1800Modal(this::openStageLegacy1800Modal);
        panel.setOnRequestGuidedSpreadsheetModal(this::openGuidedSpreadsheetWizardModal);
        panel.setOnRequestXmlJsonExModal(() -> openXmlJsonExModal("EXPORT", "XML", "ALL"));
        panel.setOnRequestResolveExceptionModal(this::openResolveExceptionModal);
        panel.setOnRequestCreateSyncRuleModal(this::openCreateSyncRuleModal);
        panel.setOnRequestCustomFieldModal(this::openCustomFieldModal);
        panel.setOnRequestExtensionPackageModal(this::openExtensionPackageModal);
        panel.setOnRequestFeelDmnSandboxModal(this::openFeelDmnSandboxModal);
        panel.setOnRequestAnalyzeTdlModal(this::openAnalyzeTdlModal);
        panel.setOnRequestOdbcQueryModal(this::openOdbcQueryModal);
        panel.setOnRequestCreatePrincipalModal(this::openCreatePrincipalModal);
        panel.setOnRequestPrincipalStatusOrResetModal(this::openPrincipalStatusOrResetModal);
        panel.setOnRequestPrincipalGrantsModal(this::openPrincipalGrantsModal);
        panel.setOnRequestIssueServiceKeyModal(this::openIssueServiceKeyModal);
        panel.setOnRequestRevokeServiceKeyAction(this::triggerRevokeServiceKeyWithStepUp);
        panel.setOnRequestTotpMfaModal(this::openTotpMfaModal);
        panel.setOnRequestLockPeriodModal(this::openLockPeriodModal);
        panel.setOnRequestLockFiscalYearModal(this::openLockFiscalYearModal);
        panel.setOnRequestCompanyBackupModal(this::openCompanyBackupModal);
        panel.setOnRequestCompanyRestoreModal(this::openCompanyRestoreModal);
        panel.setOnRequestSplitFiscalYearModal(this::openSplitFiscalYearModal);
        return panel;
    }

    private JPanel buildPreferencesAndHelpPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBackground(BrandSwingTheme.WHITE);
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel grid = new JPanel(new GridLayout(9, 2, 8, 8));
        grid.setBackground(BrandSwingTheme.WHITE);
        this.preferencesAppearanceBox = new JComboBox<>(AppearanceMode.values());
        this.preferencesAppearanceBox.setSelectedItem(preferencesManager.effectiveAppearanceChoice());
        this.preferencesAppearanceBox.addActionListener(e -> {
            AppearanceMode chosen = (AppearanceMode) preferencesAppearanceBox.getSelectedItem();
            if (chosen != null && chosen != preferencesManager.effectiveAppearanceChoice()) {
                preferencesManager.saveLocalDesktopOverride(
                    chosen,
                    preferencesManager.effectiveTextScalePercent(),
                    null
                );
                refreshThemeAndScale();
            }
        });

        this.preferencesScaleBox = new JComboBox<>(
            new String[]{"75", "87.5", "100", "112.5", "125", "150", "175", "200"}
        );
        this.preferencesScaleBox.setSelectedItem(
            preferencesManager.effectiveTextScalePercent().stripTrailingZeros().toPlainString()
        );
        this.preferencesScaleBox.addActionListener(e -> {
            String raw = (String) preferencesScaleBox.getSelectedItem();
            if (raw != null) {
                BigDecimal chosenScale = new BigDecimal(raw);
                if (chosenScale.compareTo(preferencesManager.effectiveTextScalePercent()) != 0) {
                    preferencesManager.saveLocalDesktopOverride(
                        preferencesManager.effectiveAppearanceChoice(),
                        chosenScale,
                        null
                    );
                    refreshThemeAndScale();
                }
            }
        });

        this.preferencesMaskingStatusLabel = new JLabel(
            preferencesManager.isLocalAppearanceMaskingAccount()
                ? "This desktop overrides My account"
                : "Following My account defaults"
        );
        this.preferencesStatusLabel = new JLabel(preferencesManager.statusBanner());

        grid.add(new JLabel("Backend API Protocol (HTTPS / Loopback HTTP):"));
        grid.add(backendApiSchemeBox);
        grid.add(new JLabel("Backend API Server IP / Hostname:"));
        grid.add(backendApiHostField);
        grid.add(new JLabel("Backend API Server Port:"));
        grid.add(backendApiPortField);
        grid.add(new JLabel("Effective Backend API Endpoint:"));
        grid.add(backendApiEndpointBadge);
        grid.add(new JLabel("Appearance (System / Light / Dark):"));
        grid.add(preferencesAppearanceBox);
        grid.add(new JLabel("Interface Text Size (%):"));
        grid.add(preferencesScaleBox);
        grid.add(new JLabel("Preference Scope Guidance:"));
        grid.add(new JLabel("My account follows you when you sign in. This desktop overrides locally."));
        grid.add(new JLabel("Local Override Masking Status:"));
        grid.add(preferencesMaskingStatusLabel);
        grid.add(new JLabel("Preferences Sync Status:"));
        grid.add(preferencesStatusLabel);
        panel.add(grid, BorderLayout.NORTH);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setBackground(BrandSwingTheme.WHITE);
        JButton applyBackendApiBtn = theme.createStyledActionButton(
            "Apply Backend API IP & Port",
            StateTokenRole.ACTION_PRIMARY
        );
        applyBackendApiBtn.addActionListener(e -> {
            try {
                applyBackendApiFromFields();
            } catch (IllegalArgumentException ex) {
                openErrorRecoverableModal(ex.getMessage(), false, null);
            }
        });
        JButton useAccountBtn = theme.createStyledActionButton(
            "Use account settings on this desktop",
            StateTokenRole.ACTION_SECONDARY
        );
        useAccountBtn.addActionListener(e -> {
            preferencesManager.clearSelectedLocalOverrides(true, true, true);
            refreshThemeAndScale();
            statusBannerLabel.setText("Cleared local overrides — using My account settings");
        });
        JButton saveAccountBtn = theme.createStyledActionButton(
            "Save to My Account",
            StateTokenRole.ACTION_PRIMARY
        );
        saveAccountBtn.addActionListener(e -> savePreferencesToAccountAsync());
        JButton keyboardBtn = theme.createStyledActionButton(
            "Keyboard Settings [Ctrl+,]",
            StateTokenRole.ACTION_SECONDARY
        );
        keyboardBtn.addActionListener(e -> openKeyboardSettingsModal());
        actions.add(applyBackendApiBtn);
        actions.add(useAccountBtn);
        actions.add(saveAccountBtn);
        actions.add(keyboardBtn);
        panel.add(actions, BorderLayout.SOUTH);
        return panel;
    }

    public void savePreferencesToAccountAsync() {
        if (sessionCoordinator == null) {
            statusBannerLabel.setText("Saved preferences locally (offline mode)");
            return;
        }
        UiPreferencesEnvelopeDto.PatchChanges changes = new UiPreferencesEnvelopeDto.PatchChanges(
            preferencesManager.effectiveAppearanceChoice(),
            preferencesManager.effectiveTextScalePercent(),
            preferencesManager.effectiveKeyboardWireValue()
        );
        statusBannerLabel.setText("Saving preferences to My account...");
        preferencesManager.patchAccountPreferencesAsync(
            sessionCoordinator.apiClient(),
            changes,
            UUID.randomUUID(),
            () -> {
                Optional<DesktopPreferencesManager.ConflictDetails> conflict = preferencesManager.lastConflict();
                if (conflict.isPresent()) {
                    openPreferencesConflictModal(conflict.get());
                } else {
                    refreshThemeAndScale();
                    statusBannerLabel.setText(preferencesManager.statusBanner());
                }
            }
        );
    }

    public long openPreferencesConflictModal(DesktopPreferencesManager.ConflictDetails conflict) {
        String fieldsText = conflict.conflictingFields().isEmpty()
            ? "appearance / scale / keyboard"
            : String.join(", ", conflict.conflictingFields());
        JPanel body = new JPanel(new GridLayout(3, 1, 6, 4));
        body.setBackground(BrandSwingTheme.WHITE);
        body.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        body.add(new JLabel("Another session updated your account preferences (HTTP 412)."));
        body.add(new JLabel("Conflicting fields: " + fieldsText + " (Server revision: " + conflict.serverRevision() + ")"));
        body.add(new JLabel("Choose Reload latest [R] to accept server values or Re-apply my changes [A]."));

        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "preferences.conflict", "en-GB", "preferences.reloadLatest", "Reload latest", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift R"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.refresh", "authenticated", () -> true,
                () -> {
                    preferencesManager.reloadLatestFromConflict();
                    refreshThemeAndScale();
                    statusBannerLabel.setText("Reloaded latest account preferences");
                    closeModal("preferences.conflict");
                }
            ),
            new ModalActionSpec(
                "preferences.conflict", "en-GB", "preferences.reapplyMine", "Re-apply mine", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.save-document", "authenticated", () -> sessionCoordinator != null,
                () -> {
                    if (sessionCoordinator != null) {
                        preferencesManager.reapplyProposedChangesAfterConflictAsync(
                            sessionCoordinator.apiClient(),
                            () -> {
                                refreshThemeAndScale();
                                statusBannerLabel.setText(preferencesManager.statusBanner());
                                closeModal("preferences.conflict");
                            }
                        );
                    } else {
                        closeModal("preferences.conflict");
                    }
                }
            ),
            new ModalActionSpec(
                "preferences.conflict", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModal("preferences.conflict")
            )
        );
        return openModal("preferences.conflict", "Account Preferences Conflict (412)", body, specs);
    }

    private JPanel buildDeviceConsolePanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBackground(BrandSwingTheme.WHITE);
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel top = new JPanel(new BorderLayout(6, 6));
        top.setBackground(BrandSwingTheme.WHITE);

        JLabel warningNote = new JLabel(
            "Spooler transfer does not guarantee physical paper completion; reconcile OUTCOME_UNKNOWN before reprint."
        );
        warningNote.setFont(theme.bodyFont(13));
        warningNote.setForeground(BrandSwingTheme.WARNING);
        top.add(warningNote, BorderLayout.NORTH);

        JPanel devicePickerBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        devicePickerBar.setBackground(BrandSwingTheme.PAPER);

        this.deviceProfileComboBox = new JComboBox<>(DesktopPrintCoordinator.OutputProfileKind.values());
        this.deviceProfileComboBox.setFont(theme.bodyFont(12));
        this.deviceProfileComboBox.setSelectedItem(printCoordinator.selectedProfileKind());
        this.deviceProfileComboBox.addActionListener(e -> {
            DesktopPrintCoordinator.OutputProfileKind chosen =
                (DesktopPrintCoordinator.OutputProfileKind) deviceProfileComboBox.getSelectedItem();
            if (chosen != null) {
                printCoordinator.setSelectedProfileKind(chosen);
                statusBannerLabel.setText("Print output profile selected: " + chosen.name());
            }
        });

        this.devicePrinterComboBox = new JComboBox<>();
        this.devicePrinterComboBox.setFont(theme.identifierMonoFont(12));
        refreshDiscoveredOsPrintersIntoCombo();
        this.devicePrinterComboBox.addActionListener(e -> {
            Object sel = devicePrinterComboBox.getSelectedItem();
            if (sel != null && !sel.toString().isBlank()) {
                printCoordinator.setSelectedPrinterDestination(sel.toString());
            }
        });

        JButton refreshPrintersBtn = theme.createStyledActionButton("Refresh OS Printers", StateTokenRole.ACTION_SECONDARY);
        refreshPrintersBtn.addActionListener(e -> {
            int count = refreshDiscoveredOsPrintersIntoCombo();
            statusBannerLabel.setText("Discovered " + count + " OS print service(s) via PrintServiceLookup");
        });
        JButton testPrintBtn = theme.createStyledActionButton("Test Print", StateTokenRole.ACTION_SECONDARY);
        testPrintBtn.addActionListener(e -> executeDefaultPrintDispatch());

        devicePickerBar.add(new JLabel("Output Profile:"));
        devicePickerBar.add(deviceProfileComboBox);
        devicePickerBar.add(new JLabel("OS Printer:"));
        devicePickerBar.add(devicePrinterComboBox);
        devicePickerBar.add(refreshPrintersBtn);
        devicePickerBar.add(testPrintBtn);
        top.add(devicePickerBar, BorderLayout.SOUTH);
        panel.add(top, BorderLayout.NORTH);

        this.devicePrintLedgerTable = new JTable(printLedgerTableModel);
        this.devicePrintLedgerTable.setFont(theme.identifierMonoFont(12));
        this.devicePrintLedgerTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        panel.add(new JScrollPane(devicePrintLedgerTable), BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setBackground(BrandSwingTheme.WHITE);
        JButton printConfigBtn = theme.createStyledActionButton("Print Config [Alt+P]", StateTokenRole.ACTION_SECONDARY);
        printConfigBtn.addActionListener(e -> openPrintConfigurationModal());
        JButton reconcileBtn = theme.createStyledActionButton("Reconcile Unknown", StateTokenRole.ACTION_SECONDARY);
        reconcileBtn.addActionListener(e -> executeReconcileUnknownPrintAttempts("Operator confirmed paper output from Device Console"));
        JButton reprintBtn = theme.createStyledActionButton("Audited Reprint", StateTokenRole.ACTION_PRIMARY);
        reprintBtn.addActionListener(e -> executeAuditedReprint("Operator requested audited duplicate reprint"));
        actions.add(printConfigBtn);
        actions.add(reconcileBtn);
        actions.add(reprintBtn);
        panel.add(actions, BorderLayout.SOUTH);
        return panel;
    }

    public int refreshDiscoveredOsPrintersIntoCombo() {
        List<String> discovered = printCoordinator.discoverOsPrintServices();
        devicePrinterComboBox.removeAllItems();
        if (discovered.isEmpty()) {
            devicePrinterComboBox.addItem(printCoordinator.selectedPrinterDestination());
        } else {
            for (String svc : discovered) {
                devicePrinterComboBox.addItem(svc);
            }
            printCoordinator.setSelectedPrinterDestination(discovered.get(0));
            devicePrinterComboBox.setSelectedIndex(0);
        }
        return discovered.size();
    }

    private JPanel buildHelpOverlayPanel() {
        JPanel overlay = new JPanel(new BorderLayout(6, 6));
        overlay.setVisible(false);
        overlay.setBackground(BrandSwingTheme.PAPER);
        overlay.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BrandSwingTheme.FOLD, 2),
            BorderFactory.createEmptyBorder(8, 10, 8, 10)
        ));
        overlay.add(helpOverlayTitleLabel, BorderLayout.NORTH);
        overlay.add(helpOverlayBodyLabel, BorderLayout.CENTER);
        JButton closeHelpBtn = theme.createStyledActionButton("Close Help [Esc]", StateTokenRole.ACTION_SECONDARY);
        closeHelpBtn.setPreferredSize(new Dimension(140, 28));
        closeHelpBtn.addActionListener(e -> handleEscapeKey());
        overlay.add(closeHelpBtn, BorderLayout.SOUTH);
        return overlay;
    }

    public long openPostConfirmationModal(Runnable onConfirmPost) {
        Objects.requireNonNull(onConfirmPost, "onConfirmPost must not be null");
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "journal.postConfirm",
                "en-GB",
                "journal.post",
                "Post",
                'p',
                'P',
                KeyStroke.getKeyStroke("ctrl shift P"),
                StateTokenRole.ACTION_PRIMARY,
                "mc.icon.post-ledger",
                "voucher.post",
                () -> true,
                () -> {
                    if (sessionCoordinator != null
                        && epochGuard.activeCompanyId() != null
                        && sessionCoordinator.activeVoucherId().isPresent()) {
                        UUID companyId = epochGuard.activeCompanyId();
                        UUID voucherId = sessionCoordinator.activeVoucherId().get();
                        String ifMatch = sessionCoordinator.activeVoucherEtag().orElse("\"1\"");
                        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                        DesktopApiClient.deliverOnEdtIfCurrent(
                            epochGuard,
                            snap,
                            sessionCoordinator.apiClient().postVoucher(companyId, voucherId, ifMatch, UUID.randomUUID()),
                            resp -> {
                                sessionCoordinator.setActiveVoucherContext(resp.body().id(), resp.etag());
                                voucherDraftDirty = false;
                                onConfirmPost.run();
                                commandRegistry.markMutationCompleted("journal.post");
                                closeModal("journal.postConfirm");
                            },
                            err -> handleVoucherMutationFailure(err, "journal.postConfirm", "journal.post"),
                            null
                        );
                        return;
                    }
                    onConfirmPost.run();
                    commandRegistry.markMutationCompleted("journal.post");
                    closeModal("journal.postConfirm");
                }
            ),
            new ModalActionSpec(
                "journal.postConfirm",
                "en-GB",
                "editor.close",
                "Return",
                'r',
                'R',
                KeyStroke.getKeyStroke("ctrl shift C"),
                StateTokenRole.ACTION_SECONDARY,
                "mc.icon.back",
                "authenticated",
                () -> true,
                () -> closeModal("journal.postConfirm")
            )
        );
        return openModal("journal.postConfirm", "Confirm Voucher Posting", specs);
    }

    public long openApproveConfirmationModal(Runnable onConfirmApprove) {
        Objects.requireNonNull(onConfirmApprove, "onConfirmApprove must not be null");
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "journal.approveConfirm", "en-GB", "journal.approve", "Approve", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.approve-shield", "voucher.approve", () -> true,
                () -> {
                    if (sessionCoordinator != null
                        && epochGuard.activeCompanyId() != null
                        && sessionCoordinator.activeVoucherId().isPresent()) {
                        UUID companyId = epochGuard.activeCompanyId();
                        UUID voucherId = sessionCoordinator.activeVoucherId().get();
                        String ifMatch = sessionCoordinator.activeVoucherEtag().orElse("\"1\"");
                        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                        DesktopApiClient.deliverOnEdtIfCurrent(
                            epochGuard,
                            snap,
                            sessionCoordinator.apiClient().approveVoucher(
                                companyId,
                                voucherId,
                                new ApproveVoucherCommand(Boolean.FALSE, "Approved from Swing"),
                                ifMatch,
                                UUID.randomUUID()
                            ),
                            resp -> {
                                sessionCoordinator.setActiveVoucherContext(resp.body().id(), resp.etag());
                                onConfirmApprove.run();
                                commandRegistry.markMutationCompleted("journal.approve");
                                closeModal("journal.approveConfirm");
                            },
                            err -> handleVoucherMutationFailure(err, "journal.approveConfirm", "journal.approve"),
                            null
                        );
                        return;
                    }
                    onConfirmApprove.run();
                    commandRegistry.markMutationCompleted("journal.approve");
                    closeModal("journal.approveConfirm");
                }
            ),
            new ModalActionSpec(
                "journal.approveConfirm", "en-GB", "editor.close", "Return", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.back", "authenticated", () -> true,
                () -> closeModal("journal.approveConfirm")
            )
        );
        return openModal("journal.approveConfirm", "Confirm Voucher Approval (FOUR_EYES)", specs);
    }

    public long openCompanyInitialModal(Runnable onOpenSelected) {
        Objects.requireNonNull(onOpenSelected, "onOpenSelected must not be null");
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "company.initial", "en-GB", "company.open", "Open", 'o', 'O',
                KeyStroke.getKeyStroke("ctrl shift O"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.company", "company.read", () -> true,
                () -> {
                    onOpenSelected.run();
                    closeModal("company.initial");
                }
            )
        );
        return openModal("company.initial", "Select Initial Company", specs);
    }

    public long openCompanyPickModal(Runnable onOpenSelected) {
        Objects.requireNonNull(onOpenSelected, "onOpenSelected must not be null");
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "company.pick", "en-GB", "company.open", "Open", 'o', 'O',
                KeyStroke.getKeyStroke("ctrl shift O"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.company", "company.read", () -> true,
                () -> {
                    onOpenSelected.run();
                    closeModal("company.pick");
                }
            ),
            new ModalActionSpec(
                "company.pick", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModal("company.pick")
            )
        );
        return openModal("company.pick", "Change Active Company", specs);
    }

    public long openLedgerLookupModal(Consumer<String> onSelectLedger, Runnable onOpenCreateLedger) {
        Objects.requireNonNull(onSelectLedger, "onSelectLedger must not be null");
        Objects.requireNonNull(onOpenCreateLedger, "onOpenCreateLedger must not be null");
        if (sessionCoordinator != null && epochGuard.activeCompanyId() != null) {
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                sessionCoordinator.apiClient().typeaheadLedgers(cid, voucherLedgerField.getText().trim(), 20),
                ledgers -> {
                    if (!ledgers.isEmpty() && voucherLedgerField.getText().isBlank()) {
                        voucherLedgerField.setText(ledgers.get(0).name());
                    }
                },
                err -> { },
                null
            );
        }
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "ledger.lookup", "en-GB", "ledger.select", "Select", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift L"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.ledger", "master.read", () -> true,
                () -> {
                    String current = voucherLedgerField.getText().isBlank()
                        ? "Sales Account"
                        : voucherLedgerField.getText().trim();
                    onSelectLedger.accept(current);
                    closeModal("ledger.lookup");
                }
            ),
            new ModalActionSpec(
                "ledger.lookup", "en-GB", "ledger.create", "Create ledger", 'n', 'N',
                KeyStroke.getKeyStroke("ctrl shift N"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.ledger", "master.create", () -> true,
                () -> {
                    closeModal("ledger.lookup");
                    onOpenCreateLedger.run();
                }
            ),
            new ModalActionSpec(
                "ledger.lookup", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModal("ledger.lookup")
            )
        );
        return openModal("ledger.lookup", "Lookup Ledger Account", specs);
    }

    public long openInlineLedgerCreateModal(String candidateName, Consumer<String> onSavedLedger) {
        Objects.requireNonNull(onSavedLedger, "onSavedLedger must not be null");
        String resolvedName = (candidateName == null || candidateName.isBlank())
            ? "Inline Secondary Ledger"
            : candidateName.trim();
        return openInlineMasterModal(
            SecondaryMasterModalPanel.MasterKind.LEDGER,
            false,
            null,
            resolvedName,
            saved -> onSavedLedger.accept(saved.name())
        );
    }

    /**
     * Opens the real interactive Secondary Master Create ({@code Alt+C}) or Alter ({@code Ctrl+Enter})
     * modal backed by live server API persistence and real parent UUID resolution (GAP-W2-SWG-004).
     */
    public long openInlineMasterModal(
        SecondaryMasterModalPanel.MasterKind kind,
        boolean alterMode,
        UUID targetId,
        String seedName,
        Consumer<SecondaryMasterModalPanel.SavedMasterResult> onSaved
    ) {
        Objects.requireNonNull(kind, "kind must not be null");
        SecondaryMasterModalPanel panel = new SecondaryMasterModalPanel(
            theme,
            kind,
            alterMode,
            targetId,
            seedName,
            (nestedKind, nestedCallback) -> openInlineMasterModal(
                nestedKind,
                false,
                null,
                "",
                nestedCallback
            )
        );
        panel.primaryParentCombo().setOnSpellingError(this::openSpellingErrorModal);
        panel.secondaryCombo().setOnSpellingError(this::openSpellingErrorModal);
        panel.tertiaryCombo().setOnSpellingError(this::openSpellingErrorModal);
        panel.hydrateFromServerAsync(sessionCoordinator, epochGuard);

        Runnable submitAction = () -> panel.submitAsync(
            sessionCoordinator,
            epochGuard,
            saved -> {
                invalidateVoucherMastersCache();
                if (onSaved != null) {
                    onSaved.accept(saved);
                }
                commandRegistry.markMutationCompleted("ledger.save");
                statusBannerLabel.setText(
                    (alterMode ? "Altered " : "Secondary ")
                        + kind.displayName()
                        + (alterMode ? ": " : " created: ")
                        + saved.name()
                );
            },
            () -> closeModal("ledger.create"),
            () -> commandRegistry.markMutationCompleted("ledger.save")
        );

        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "ledger.create", "en-GB", "ledger.save", alterMode ? "Save Alteration" : "Save", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "master.create", () -> true,
                submitAction
            ),
            new ModalActionSpec(
                "ledger.create", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModal("ledger.create")
            )
        );
        this.activeModalAcceptHandler = submitAction;
        String title = alterMode
            ? "Alter " + kind.displayName() + " (Ctrl+Enter)"
            : "Secondary " + kind.displayName() + " Creation (Alt+C)";
        return openModal("ledger.create", title, panel, specs);
    }

    public long openMasterDeleteConfirmModal(
        String masterLabel,
        String displayName,
        Runnable onConfirmed
    ) {
        JLabel body = new JLabel(
            "Delete " + masterLabel + " '" + displayName
                + "'? System-protected or referenced masters will be rejected by the server."
        );
        body.setFont(theme.bodyFont(13));
        body.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "error.recoverable", "en-GB", "daybook.delete", "Delete", 'y', 'Y',
                KeyStroke.getKeyStroke("ctrl shift Y"), StateTokenRole.ACTION_DANGER,
                "mc.icon.discard-draft", "master.delete", () -> true,
                () -> {
                    closeModal("error.recoverable");
                    if (onConfirmed != null) {
                        onConfirmed.run();
                    }
                    commandRegistry.markMutationCompleted("daybook.delete");
                }
            ),
            new ModalActionSpec(
                "error.recoverable", "en-GB", "editor.close", "Cancel", 'n', 'N',
                KeyStroke.getKeyStroke("ctrl shift N"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModal("error.recoverable")
            )
        );
        return openModal("error.recoverable", "Confirm Delete — " + masterLabel, body, specs);
    }

    public long openEditLogRedlineModal(String entityType, UUID entityId, String displayName) {
        Objects.requireNonNull(entityType, "entityType must not be null");
        Objects.requireNonNull(entityId, "entityId must not be null");
        EditLogRedlinePanel panel = new EditLogRedlinePanel(theme, entityType, entityId, displayName);
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "message.details", "en-GB", "audit.toggleAlteredOnly", "Show Altered Only [F12]", 'f', 'F',
                KeyStroke.getKeyStroke(KeyEvent.VK_F12, 0), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.details", "authenticated", () -> true,
                () -> {
                    panel.toggleShowAlteredOnly();
                    statusBannerLabel.setText(
                        panel.isShowAlteredOnly()
                            ? "MCA Edit Log [F12]: Show Altered Values Only"
                            : "MCA Edit Log [F12]: Showing All Snapshot Fields"
                    );
                }
            ),
            new ModalActionSpec(
                "message.details", "en-GB", "report.print", "Print PDF", 'p', 'P',
                KeyStroke.getKeyStroke("ctrl P"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.print", "authenticated", () -> true,
                () -> {
                    reportsExplorerPanel.setEditLogTarget(entityType, entityId);
                    executeDefaultPdfExportDispatch();
                }
            ),
            new ModalActionSpec(
                "message.details", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModal("message.details")
            )
        );
        long gen = openModal("message.details", "MCA Edit Log [Alt+Q] — " + entityType, panel, specs);
        statusBannerLabel.setText("MCA Edit Log [Alt+Q]: " + entityType + " " + entityId);
        if (sessionCoordinator != null && epochGuard.activeCompanyId() != null) {
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                sessionCoordinator.apiClient().getEditLogVersionsTyped(cid, entityType, entityId),
                panel::populateVersions,
                err -> panel.setErrorText("Failed loading MCA Edit Log: " + extractErrorMessage(err)),
                null
            );
        } else {
            panel.populateVersions(List.of());
        }
        return gen;
    }

    public JPanel activeStatutoryDialogPanel() {
        return activeStatutoryDialogPanel;
    }

    // =========================================================================
    // Wave 6 Statutory Compliance & Cryptographic Audit Interactive Modals
    // (GAP-W6-SWG-002..010) — Strictly Admitted UiPreferencesService IDs Only!
    // =========================================================================

    public long openGstUncertainResolveModal(StatutoryDtos.UncertainTransactionDto item) {
        Objects.requireNonNull(item, "item must not be null");
        StatutoryActionDialogs.UncertainResolvePanel panel =
            new StatutoryActionDialogs.UncertainResolvePanel(theme, item);
        this.activeStatutoryDialogPanel = panel;
        Runnable doResolve = () -> {
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModal("gst.uncertainResolve");
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().resolveGstUncertainTransaction(
                    cid, item.voucherId(), panel.buildResolveRequest(), UUID.randomUUID()
                ),
                resp -> {
                    closeModal("gst.uncertainResolve");
                    statusBannerLabel.setText("Resolved GST Uncertain Transaction #" + item.voucherNumber());
                    reportsExplorerPanel.loadRouteFromServerIfConnected(
                        reportsExplorerPanel.currentRoute(), this::loadTrialBalanceFromServerIfConnected
                    );
                },
                err -> statusBannerLabel.setText("Resolve failed: " + extractErrorMessage(err)),
                null
            );
        };
        Runnable doAcceptConflict = () -> {
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModal("gst.uncertainResolve");
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().acceptGstConflictTyped(
                    cid, item.voucherId(), panel.acceptReason(), UUID.randomUUID()
                ),
                resp -> {
                    closeModal("gst.uncertainResolve");
                    statusBannerLabel.setText("Accepted GST conflict as-is for #" + item.voucherNumber());
                    reportsExplorerPanel.loadRouteFromServerIfConnected(
                        reportsExplorerPanel.currentRoute(), this::loadTrialBalanceFromServerIfConnected
                    );
                },
                err -> statusBannerLabel.setText("Accept conflict failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "gst.uncertainResolve", "en-GB", "gst.resolveUncertain", "Save & Resolve", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "statutory.write", () -> !systemQuarantined, doResolve
            ),
            new ModalActionSpec(
                "gst.uncertainResolve", "en-GB", "gst.acceptConflict", "Accept As-Is", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.post-ledger", "statutory.write", () -> !systemQuarantined, doAcceptConflict
            ),
            new ModalActionSpec(
                "gst.uncertainResolve", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("gst.uncertainResolve")
            )
        );
        return openModal("gst.uncertainResolve", "Resolve GST Uncertain Transaction", panel, specs, doResolve);
    }

    public long openGstr2bImportModal() {
        StatutoryActionDialogs.Gstr2bImportPanel panel = new StatutoryActionDialogs.Gstr2bImportPanel(
            theme, reportsExplorerPanel.activeReturnPeriod(), reportsExplorerPanel.activeGstr2bTolerance()
        );
        this.activeStatutoryDialogPanel = panel;
        Runnable doImport = () -> {
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModal("gst.gstr2bImport");
                return;
            }
            StatutoryDtos.Gstr2bImportRequest req;
            try {
                req = panel.buildRequest(reportsExplorerPanel.selectedGstRegistrationId(), null);
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText("GSTR-2B import error: " + ex.getMessage());
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().importGstr2b(cid, req, UUID.randomUUID()),
                resp -> {
                    closeModal("gst.gstr2bImport");
                    reportsExplorerPanel.returnPeriodField().setText(req.returnPeriod());
                    statusBannerLabel.setText("Imported GSTR-2B JSON for period " + req.returnPeriod());
                    reportsExplorerPanel.loadRouteFromServerIfConnected("STAT_REPORT:GSTR_2B", null);
                },
                err -> statusBannerLabel.setText("GSTR-2B import failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "gst.gstr2bImport", "en-GB", "gst.importJson", "Import GSTR-2B JSON", 'i', 'I',
                KeyStroke.getKeyStroke("ctrl shift I"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.import", "statutory.write", () -> !systemQuarantined, doImport
            ),
            new ModalActionSpec(
                "gst.gstr2bImport", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("gst.gstr2bImport")
            )
        );
        return openModal("gst.gstr2bImport", "Import GSTR-2B Portal JSON", panel, specs, doImport);
    }

    public long openGstr2bManualMatchModal(StatutoryDtos.Gstr2bReconciliationRowDto row) {
        Objects.requireNonNull(row, "row must not be null");
        StatutoryActionDialogs.Gstr2bManualMatchPanel panel =
            new StatutoryActionDialogs.Gstr2bManualMatchPanel(theme, row);
        this.activeStatutoryDialogPanel = panel;
        Runnable doMatch = () -> {
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModal("statutory.gstr2b");
                return;
            }
            StatutoryDtos.Gstr2bMatchRequest req;
            try {
                req = panel.buildRequest(row.id());
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText("GSTR-2B match error: " + ex.getMessage());
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().matchGstr2bEntry(cid, row.id(), req, UUID.randomUUID()),
                resp -> {
                    closeModal("statutory.gstr2b");
                    statusBannerLabel.setText("Updated GSTR-2B manual match for " + row.invoiceNumber());
                    reportsExplorerPanel.loadRouteFromServerIfConnected("STAT_REPORT:GSTR_2B", null);
                },
                err -> statusBannerLabel.setText("GSTR-2B match failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "statutory.gstr2b", "en-GB", "gst.gstr2bManualMatch", "Match Voucher", 'm', 'M',
                KeyStroke.getKeyStroke("ctrl shift M"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.post-ledger", "statutory.write", () -> !systemQuarantined, doMatch
            ),
            new ModalActionSpec(
                "statutory.gstr2b", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("statutory.gstr2b")
            )
        );
        return openModal("statutory.gstr2b", "Manual Match GSTR-2B Entry", panel, specs, doMatch);
    }

    public long openImsActionModal(List<UUID> imsInvoiceIds, StatutoryDtos.ImsInvoiceDto sample) {
        List<UUID> targets = imsInvoiceIds == null ? List.of() : List.copyOf(imsInvoiceIds);
        StatutoryActionDialogs.ImsActionPanel panel =
            new StatutoryActionDialogs.ImsActionPanel(theme, targets.size(), sample);
        this.activeStatutoryDialogPanel = panel;
        Runnable doSubmit = () -> {
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null || targets.isEmpty()) {
                closeModal("ims.setAction");
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            if (targets.size() == 1) {
                StatutoryDtos.ImsActionRequest req;
                try {
                    req = panel.buildSingleRequest(targets.get(0));
                } catch (IllegalArgumentException ex) {
                    statusBannerLabel.setText("IMS action error: " + ex.getMessage());
                    return;
                }
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().applyImsActionTyped(cid, req, UUID.randomUUID()),
                    resp -> {
                        closeModal("ims.setAction");
                        statusBannerLabel.setText("Applied IMS action " + req.action() + " to 1 invoice");
                        reportsExplorerPanel.loadRouteFromServerIfConnected("STAT_REPORT:IMS", null);
                    },
                    err -> statusBannerLabel.setText("IMS action failed: " + extractErrorMessage(err)),
                    null
                );
            } else {
                StatutoryDtos.ImsBatchActionRequest req;
                try {
                    req = panel.buildBatchRequest(targets);
                } catch (IllegalArgumentException ex) {
                    statusBannerLabel.setText("IMS batch error: " + ex.getMessage());
                    return;
                }
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().applyImsBatchAction(cid, req, UUID.randomUUID()),
                    resp -> {
                        closeModal("ims.setAction");
                        int count = resp.body() != null ? resp.body().processedCount() : targets.size();
                        statusBannerLabel.setText("Applied IMS batch action " + req.action() + " to " + count + " invoice(s)");
                        reportsExplorerPanel.loadRouteFromServerIfConnected("STAT_REPORT:IMS", null);
                    },
                    err -> statusBannerLabel.setText("IMS batch action failed: " + extractErrorMessage(err)),
                    null
                );
            }
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "ims.setAction", "en-GB", "ims.accept", "Accept", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.post-ledger", "statutory.write", () -> !systemQuarantined,
                () -> {
                    panel.selectAction("ACCEPT");
                    doSubmit.run();
                }
            ),
            new ModalActionSpec(
                "ims.setAction", "en-GB", "ims.reject", "Reject", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift R"), StateTokenRole.ACTION_DANGER,
                "mc.icon.close", "statutory.write", () -> !systemQuarantined,
                () -> {
                    panel.selectAction("REJECT");
                    doSubmit.run();
                }
            ),
            new ModalActionSpec(
                "ims.setAction", "en-GB", "ims.pending", "Pending", 'p', 'P',
                KeyStroke.getKeyStroke("ctrl shift P"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.filter", "statutory.write", () -> !systemQuarantined,
                () -> {
                    panel.selectAction("PENDING");
                    doSubmit.run();
                }
            ),
            new ModalActionSpec(
                "ims.setAction", "en-GB", "ims.noAction", "No Action", 'n', 'N',
                KeyStroke.getKeyStroke("ctrl shift N"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.refresh", "statutory.write", () -> !systemQuarantined,
                () -> {
                    panel.selectAction("NO_ACTION");
                    doSubmit.run();
                }
            ),
            new ModalActionSpec(
                "ims.setAction", "en-GB", "ims.batchAction", "Save Selected Action", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "statutory.write", () -> !systemQuarantined, doSubmit
            ),
            new ModalActionSpec(
                "ims.setAction", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("ims.setAction")
            )
        );
        return openModal(
            "ims.setAction",
            "Rel 7.2 IMS Action (" + targets.size() + " invoice(s))",
            panel, specs, doSubmit
        );
    }

    public long openImsRemarksModal(List<UUID> imsInvoiceIds, StatutoryDtos.ImsInvoiceDto sample) {
        List<UUID> targets = imsInvoiceIds == null ? List.of() : List.copyOf(imsInvoiceIds);
        StatutoryActionDialogs.ImsActionPanel panel =
            new StatutoryActionDialogs.ImsActionPanel(theme, targets.size(), sample);
        this.activeStatutoryDialogPanel = panel;
        Runnable doSave = () -> {
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null || targets.isEmpty()) {
                closeModal("ims.remarks");
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                targets.size() == 1
                    ? sessionCoordinator.apiClient().applyImsActionTyped(cid, panel.buildSingleRequest(targets.get(0)), UUID.randomUUID())
                        .thenApply(r -> 1)
                    : sessionCoordinator.apiClient().applyImsBatchAction(cid, panel.buildBatchRequest(targets), UUID.randomUUID())
                        .thenApply(r -> r.body() != null ? r.body().processedCount() : targets.size()),
                cnt -> {
                    closeModal("ims.remarks");
                    statusBannerLabel.setText("Saved IMS Remarks & ITC Reduction for " + cnt + " invoice(s)");
                    reportsExplorerPanel.loadRouteFromServerIfConnected("STAT_REPORT:IMS", null);
                },
                err -> statusBannerLabel.setText("IMS remarks save failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "ims.remarks", "en-GB", "ims.remarks", "Save Remarks", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "statutory.write", () -> !systemQuarantined, doSave
            ),
            new ModalActionSpec(
                "ims.remarks", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("ims.remarks")
            )
        );
        return openModal("ims.remarks", "IMS Remarks & ITC Reduction [Alt+W]", panel, specs, doSave);
    }

    public long openImsImportModal() {
        StatutoryActionDialogs.ImsImportPanel panel =
            new StatutoryActionDialogs.ImsImportPanel(theme, reportsExplorerPanel.activeReturnPeriod());
        this.activeStatutoryDialogPanel = panel;
        Runnable doImport = () -> {
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModal("statutory.ims");
                return;
            }
            StatutoryDtos.ImsImportRequest req;
            try {
                req = panel.buildRequest(reportsExplorerPanel.selectedGstRegistrationId());
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText("IMS import error: " + ex.getMessage());
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().importImsJsonTyped(cid, req, UUID.randomUUID()),
                resp -> {
                    closeModal("statutory.ims");
                    statusBannerLabel.setText("Imported IMS JSON (" + (resp.body() != null ? resp.body().size() : 0) + " invoices)");
                    reportsExplorerPanel.loadRouteFromServerIfConnected("STAT_REPORT:IMS", null);
                },
                err -> statusBannerLabel.setText("IMS import failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "statutory.ims", "en-GB", "gst.importJson", "Import IMS JSON", 'i', 'I',
                KeyStroke.getKeyStroke("ctrl shift I"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.import", "statutory.write", () -> !systemQuarantined, doImport
            ),
            new ModalActionSpec(
                "statutory.ims", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("statutory.ims")
            )
        );
        return openModal("statutory.ims", "Import Rel 7.2 IMS JSON", panel, specs, doImport);
    }

    public long openGstinLookupModal(String initialGstin) {
        StatutoryActionDialogs.GstinLookupPanel panel =
            new StatutoryActionDialogs.GstinLookupPanel(theme, initialGstin);
        this.activeStatutoryDialogPanel = panel;
        Runnable doLookup = () -> {
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                panel.showError("Connect to MoneyCraft server for GSTIN Lookup.");
                return;
            }
            StatutoryDtos.GstinLookupRequest req;
            try {
                req = panel.buildRequest();
            } catch (IllegalArgumentException ex) {
                panel.showError(ex.getMessage());
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().lookupGstin(cid, req, UUID.randomUUID()),
                resp -> {
                    panel.showLookupResult(resp.body());
                    statusBannerLabel.setText("GSTIN Lookup complete for " + req.gstin());
                },
                err -> {
                    Throwable cause = err.getCause() instanceof ApiProblemException ? err.getCause() : err;
                    if (cause instanceof ApiProblemException ape && ape.isConnectorDisabled()) {
                        String msg = "Air-Gapped / Offline Mode (503 MC-CONNECTOR-DISABLED): " + ape.detail();
                        panel.showError(msg);
                        statusBannerLabel.setText(msg);
                    } else {
                        String msg = "GSTIN Lookup error: " + extractErrorMessage(err);
                        panel.showError(msg);
                        statusBannerLabel.setText(msg);
                    }
                },
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "statutory.ims", "en-GB", "ims.gstinLookup", "Lookup GSTIN", 'l', 'L',
                KeyStroke.getKeyStroke("ctrl shift L"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.search", "statutory.read", () -> true, doLookup
            ),
            new ModalActionSpec(
                "statutory.ims", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("statutory.ims")
            )
        );
        return openModal("statutory.ims", "GSTIN Master Verification Lookup [Shift+F9]", panel, specs, doLookup);
    }

    public long openNicCancelModal(boolean isEwayBill, StatutoryReportRenderer.StatutoryRow row) {
        Objects.requireNonNull(row, "row must not be null");
        String targetLabel = (isEwayBill ? "e-Way Bill" : "e-Invoice IRN") + " for " + row.cells()[0];
        StatutoryActionDialogs.CancelReasonPanel panel =
            new StatutoryActionDialogs.CancelReasonPanel(theme, targetLabel);
        this.activeStatutoryDialogPanel = panel;
        Runnable doCancel = () -> {
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null || row.voucherId() == null) {
                closeModal("gst.einvoiceCancel");
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            if (isEwayBill) {
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().cancelEwayBill(
                        cid, row.voucherId(), panel.buildEwayBillCancelRequest(), UUID.randomUUID()
                    ),
                    resp -> {
                        closeModal("gst.einvoiceCancel");
                        statusBannerLabel.setText("Cancelled e-Way Bill for " + row.cells()[0]);
                        reportsExplorerPanel.loadRouteFromServerIfConnected("STAT_REPORT:EWAY_BILL", null);
                    },
                    err -> statusBannerLabel.setText("e-Way Bill cancel blocked: " + extractErrorMessage(err)),
                    null
                );
            } else {
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().cancelEinvoice(
                        cid, row.voucherId(), panel.buildEinvoiceCancelRequest(), UUID.randomUUID()
                    ),
                    resp -> {
                        closeModal("gst.einvoiceCancel");
                        statusBannerLabel.setText("Cancelled e-Invoice IRN for " + row.cells()[0]);
                        reportsExplorerPanel.loadRouteFromServerIfConnected("STAT_REPORT:EINVOICE", null);
                    },
                    err -> statusBannerLabel.setText("e-Invoice cancel blocked: " + extractErrorMessage(err)),
                    null
                );
            }
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "gst.einvoiceCancel", "en-GB", isEwayBill ? "gst.ewbCancel" : "gst.einvoiceCancel",
                "Confirm Cancel", 'x', 'X',
                KeyStroke.getKeyStroke("ctrl shift X"), StateTokenRole.ACTION_DANGER,
                "mc.icon.delete", "statutory.write", () -> !systemQuarantined, doCancel
            ),
            new ModalActionSpec(
                "gst.einvoiceCancel", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("gst.einvoiceCancel")
            )
        );
        return openModal("gst.einvoiceCancel", "Cancel " + targetLabel, panel, specs, doCancel);
    }

    public long openNicOfflineImportModal(boolean isEwayBill) {
        UUID selectedVoucherId = reportsExplorerPanel.highlightedStatutoryRow()
            .map(StatutoryReportRenderer.StatutoryRow::voucherId).orElse(null);
        String vchNo = reportsExplorerPanel.highlightedStatutoryRow()
            .map(r -> r.einvoiceRef() != null ? r.einvoiceRef().voucherNumber()
                : (r.ewayBillRef() != null ? r.ewayBillRef().voucherNumber() : ""))
            .orElse("");
        StatutoryActionDialogs.OfflineNicImportPanel panel =
            new StatutoryActionDialogs.OfflineNicImportPanel(theme, isEwayBill, vchNo);
        this.activeStatutoryDialogPanel = panel;
        Runnable doImport = () -> {
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModal("statutory.einvoice");
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            if (isEwayBill) {
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().importEwayBillOffline(
                        cid, panel.buildEwayBillRequest(selectedVoucherId), UUID.randomUUID()
                    ),
                    resp -> {
                        closeModal("statutory.einvoice");
                        statusBannerLabel.setText("Imported NIC Offline e-Way Bill Response");
                        reportsExplorerPanel.loadRouteFromServerIfConnected("STAT_REPORT:EWAY_BILL", null);
                    },
                    err -> statusBannerLabel.setText("Offline EWB import failed: " + extractErrorMessage(err)),
                    null
                );
            } else {
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().importEinvoiceOffline(
                        cid, panel.buildEinvoiceRequest(selectedVoucherId), UUID.randomUUID()
                    ),
                    resp -> {
                        closeModal("statutory.einvoice");
                        statusBannerLabel.setText("Imported NIC Offline e-Invoice IRN Response");
                        reportsExplorerPanel.loadRouteFromServerIfConnected("STAT_REPORT:EINVOICE", null);
                    },
                    err -> statusBannerLabel.setText("Offline e-Invoice import failed: " + extractErrorMessage(err)),
                    null
                );
            }
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "statutory.einvoice", "en-GB", "gst.einvoiceImportOffline", "Import NIC Response", 'i', 'I',
                KeyStroke.getKeyStroke("ctrl shift I"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.import", "statutory.write", () -> !systemQuarantined, doImport
            ),
            new ModalActionSpec(
                "statutory.einvoice", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("statutory.einvoice")
            )
        );
        return openModal(
            "statutory.einvoice",
            isEwayBill ? "Import Offline NIC e-Way Bill JSON" : "Import Offline NIC e-Invoice IRN JSON",
            panel, specs, doImport
        );
    }

    public long openEwbPartBModal(boolean isGenerate, StatutoryReportRenderer.StatutoryRow row) {
        Objects.requireNonNull(row, "row must not be null");
        StatutoryActionDialogs.EwayBillPartBPanel panel =
            new StatutoryActionDialogs.EwayBillPartBPanel(theme, row.ewayBillRef());
        this.activeStatutoryDialogPanel = panel;
        Runnable doSubmit = () -> {
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null || row.voucherId() == null) {
                closeModal("gst.ewbPartB");
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            if (isGenerate) {
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().generateEwayBill(
                        cid, row.voucherId(), panel.buildGenerateRequest(), UUID.randomUUID()
                    ),
                    resp -> {
                        closeModal("gst.ewbPartB");
                        statusBannerLabel.setText(
                            "Generated e-Way Bill #" + (resp.body() != null ? resp.body().ewbNo() : "")
                        );
                        reportsExplorerPanel.loadRouteFromServerIfConnected("STAT_REPORT:EWAY_BILL", null);
                    },
                    err -> statusBannerLabel.setText("e-Way Bill generate blocked: " + extractErrorMessage(err)),
                    null
                );
            } else {
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().updateEwayBillPartB(
                        cid, row.voucherId(), panel.buildPartBUpdateRequest(), UUID.randomUUID()
                    ),
                    resp -> {
                        closeModal("gst.ewbPartB");
                        statusBannerLabel.setText("Updated e-Way Bill Part-B vehicle details");
                        reportsExplorerPanel.loadRouteFromServerIfConnected("STAT_REPORT:EWAY_BILL", null);
                    },
                    err -> statusBannerLabel.setText("Part-B update failed: " + extractErrorMessage(err)),
                    null
                );
            }
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "gst.ewbPartB", "en-GB", "gst.ewbPartB",
                isGenerate ? "Generate e-Way Bill" : "Update Part-B", 'b', 'B',
                KeyStroke.getKeyStroke("ctrl shift B"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "statutory.write", () -> !systemQuarantined, doSubmit
            ),
            new ModalActionSpec(
                "gst.ewbPartB", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("gst.ewbPartB")
            )
        );
        return openModal(
            "gst.ewbPartB",
            isGenerate ? "Generate e-Way Bill (Part-A & Part-B)" : "Update e-Way Bill Part-B [Alt+B]",
            panel, specs, doSubmit
        );
    }

    public long openEwbExtendModal(StatutoryReportRenderer.StatutoryRow row) {
        Objects.requireNonNull(row, "row must not be null");
        StatutoryActionDialogs.EwayBillExtendPanel panel =
            new StatutoryActionDialogs.EwayBillExtendPanel(theme, row.ewayBillRef());
        this.activeStatutoryDialogPanel = panel;
        Runnable doExtend = () -> {
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null || row.voucherId() == null) {
                closeModal("gst.ewbExtend");
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().extendEwayBill(
                    cid, row.voucherId(), panel.buildRequest(), UUID.randomUUID()
                ),
                resp -> {
                    closeModal("gst.ewbExtend");
                    statusBannerLabel.setText("Extended e-Way Bill validity");
                    reportsExplorerPanel.loadRouteFromServerIfConnected("STAT_REPORT:EWAY_BILL", null);
                },
                err -> statusBannerLabel.setText("e-Way Bill extend failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "gst.ewbExtend", "en-GB", "gst.ewbExtend", "Extend Validity", 'e', 'E',
                KeyStroke.getKeyStroke("ctrl shift E"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "statutory.write", () -> !systemQuarantined, doExtend
            ),
            new ModalActionSpec(
                "gst.ewbExtend", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("gst.ewbExtend")
            )
        );
        return openModal("gst.ewbExtend", "Extend e-Way Bill Validity [Alt+V]", panel, specs, doExtend);
    }

    public long openTdsChallanModal() {
        List<UUID> preselected = reportsExplorerPanel.selectedOrHighlightedTdsDeductionIds();
        StatutoryActionDialogs.TdsChallanPanel panel = new StatutoryActionDialogs.TdsChallanPanel(
            theme,
            reportsExplorerPanel.selectedQuarter(),
            reportsExplorerPanel.lastTdsDeductions(),
            preselected
        );
        this.activeStatutoryDialogPanel = panel;
        UUID highlightedChallanId = reportsExplorerPanel.highlightedStatutoryRow()
            .map(StatutoryReportRenderer.StatutoryRow::tdsChallanId)
            .orElse(null);

        Runnable doRecordAndMap = () -> {
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModal("tds.challanMap");
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            StatutoryDtos.CreateTdsChallanRequest req;
            try {
                req = panel.buildCreateRequest(reportsExplorerPanel.selectedFiscalYearId());
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText("Challan validation error: " + ex.getMessage());
                return;
            }
            List<UUID> dedIds = panel.selectedDeductionIds();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().recordTdsChallanTyped(cid, req, UUID.randomUUID()),
                resp -> {
                    StatutoryDtos.TdsChallanDto created = resp.body();
                    if (created != null && created.id() != null && !dedIds.isEmpty()) {
                        DesktopApiClient.deliverOnEdtIfCurrent(
                            epochGuard, snap,
                            sessionCoordinator.apiClient().mapTdsChallanDeductions(
                                cid, created.id(), new StatutoryDtos.MapChallanDeductionsRequest(dedIds, false), UUID.randomUUID()
                            ),
                            mapResp -> {
                                closeModal("tds.challanMap");
                                statusBannerLabel.setText(
                                    "Recorded Challan ITNS 281 #" + created.challanSerialNo()
                                        + " & mapped " + dedIds.size() + " deduction(s)"
                                );
                                reportsExplorerPanel.loadRouteFromServerIfConnected(reportsExplorerPanel.currentRoute(), null);
                            },
                            err -> statusBannerLabel.setText("Challan recorded but map failed: " + extractErrorMessage(err)),
                            null
                        );
                    } else {
                        closeModal("tds.challanMap");
                        statusBannerLabel.setText("Recorded TDS Challan ITNS 281 #" + req.challanSerialNo());
                        reportsExplorerPanel.loadRouteFromServerIfConnected(reportsExplorerPanel.currentRoute(), null);
                    }
                },
                err -> statusBannerLabel.setText("Challan record failed: " + extractErrorMessage(err)),
                null
            );
        };

        Runnable doMapExisting = () -> {
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null || highlightedChallanId == null) {
                statusBannerLabel.setText("Highlight an existing Challan row to map deductions directly.");
                return;
            }
            List<UUID> dedIds = panel.selectedDeductionIds();
            if (dedIds.isEmpty()) {
                statusBannerLabel.setText("Check at least one unmapped TDS deduction to map.");
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().mapTdsChallanDeductions(
                    cid, highlightedChallanId, new StatutoryDtos.MapChallanDeductionsRequest(dedIds, false), UUID.randomUUID()
                ),
                resp -> {
                    closeModal("tds.challanMap");
                    statusBannerLabel.setText("Mapped " + dedIds.size() + " deduction(s) to existing Challan");
                    reportsExplorerPanel.loadRouteFromServerIfConnected(reportsExplorerPanel.currentRoute(), null);
                },
                err -> statusBannerLabel.setText("Challan mapping failed: " + extractErrorMessage(err)),
                null
            );
        };

        List<ModalActionSpec> specs = new ArrayList<>();
        specs.add(new ModalActionSpec(
            "tds.challanMap", "en-GB", "tds.recordChallan", "Record Challan & Map", 's', 'S',
            KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
            "mc.icon.save-document", "statutory.write", () -> !systemQuarantined, doRecordAndMap
        ));
        if (highlightedChallanId != null) {
            specs.add(new ModalActionSpec(
                "tds.challanMap", "en-GB", "tds.mapChallan", "Map to Highlighted Challan", 'm', 'M',
                KeyStroke.getKeyStroke("ctrl shift M"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.post-ledger", "statutory.write", () -> !systemQuarantined, doMapExisting
            ));
        }
        specs.add(new ModalActionSpec(
            "tds.challanMap", "en-GB", "editor.close", "Cancel", 'c', 'C',
            KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
            "mc.icon.close", "authenticated", () -> true, () -> closeModal("tds.challanMap")
        ));
        return openModal("tds.challanMap", "TDS Challan ITNS 281 & Deduction Mapping [Alt+C]", panel, specs, doRecordAndMap);
    }

    public long openQuarantineEnterModal() {
        StatutoryActionDialogs.QuarantineActionPanel panel =
            new StatutoryActionDialogs.QuarantineActionPanel(theme, false, null);
        this.activeStatutoryDialogPanel = panel;
        Runnable doEnter = () -> {
            String reason;
            try {
                reason = panel.validatedText();
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            if (sessionCoordinator == null) {
                closeModal("audit.quarantineConfirm");
                updateSystemQuarantineState(true, reason, null);
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().enterQuarantine(reason, UUID.randomUUID()),
                resp -> {
                    closeModal("audit.quarantineConfirm");
                    updateSystemQuarantineState(true, reason, null);
                    statusBannerLabel.setText("System entered QUARANTINE mode (read-only forensic audit active)");
                    reportsExplorerPanel.loadRouteFromServerIfConnected("AUDIT:HASH_CHAIN", null);
                },
                err -> statusBannerLabel.setText("Enter Quarantine failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "audit.quarantineConfirm", "en-GB", "audit.quarantineEnter", "Enter Quarantine", 'q', 'Q',
                KeyStroke.getKeyStroke("ctrl shift Q"), StateTokenRole.ACTION_DANGER,
                "mc.icon.warning", "admin.quarantine", () -> !systemQuarantined, doEnter
            ),
            new ModalActionSpec(
                "audit.quarantineConfirm", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("audit.quarantineConfirm")
            )
        );
        return openModal("audit.quarantineConfirm", "Confirm System Quarantine (MC-AUDIT-2)", panel, specs, doEnter);
    }

    public long openQuarantineRecoverModal() {
        String existingReason = reportsExplorerPanel.lastAuditVerify() != null
            ? reportsExplorerPanel.lastAuditVerify().quarantineReason()
            : null;
        StatutoryActionDialogs.QuarantineActionPanel panel =
            new StatutoryActionDialogs.QuarantineActionPanel(theme, true, existingReason);
        this.activeStatutoryDialogPanel = panel;
        Runnable doRecover = () -> {
            String receipt;
            try {
                receipt = panel.validatedText();
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            if (sessionCoordinator == null) {
                closeModal("admin.quarantineRecover");
                updateSystemQuarantineState(false, null, null);
                return;
            }
            closeModal("admin.quarantineRecover");
            openWave8StepUpAndRun(
                "QUARANTINE_RECOVER",
                "INSTALLATION",
                "Recover System From Quarantine (" + receipt + ")",
                stepUpProof -> {
                    ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                    DesktopApiClient.deliverOnEdtIfCurrent(
                        epochGuard, snap,
                        sessionCoordinator.apiClient().recoverQuarantineWithStepUp(
                            receipt, stepUpProof, UUID.randomUUID()
                        ),
                        resp -> {
                            updateSystemQuarantineState(false, null, null);
                            statusBannerLabel.setText("System recovered from QUARANTINE via receipt " + receipt);
                            reportsExplorerPanel.loadRouteFromServerIfConnected("AUDIT:HASH_CHAIN", null);
                        },
                        err -> statusBannerLabel.setText("Quarantine recovery failed: " + extractErrorMessage(err)),
                        null
                    );
                }
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "admin.quarantineRecover", "en-GB", "audit.quarantineRecover", "Recover System", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift R"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.post-ledger", "admin.quarantine", () -> true, doRecover
            ),
            new ModalActionSpec(
                "admin.quarantineRecover", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("admin.quarantineRecover")
            )
        );
        return openModal("admin.quarantineRecover", "Recover From Quarantine (Admin Receipt)", panel, specs, doRecover);
    }

    // =========================================================================
    // Wave 7: SUPER_ADMIN RBAC Visibility, Banking, Auto-BRS, Cheques,
    // Deposit Slips, PDC, OCR Staging & Connected Portals / Banking Vault
    // =========================================================================

    public boolean isSessionSuperAdmin() {
        return sessionCoordinator != null && sessionCoordinator.isSuperAdmin();
    }

    public void applySuperAdminUiVisibility(boolean isSuperAdmin) {
        gatewayTree.setSuperAdmin(isSuperAdmin);
        gatewayBreadcrumbLabel.setText(gatewayTree.breadcrumbPath());
        rebuildGatewayMenuButtons();

        JMenu companyMenu = topMenusByKey.get("COMPANY");
        if (companyMenu != null && companyVaultMenuItem != null) {
            boolean present = isMenuItemPresent(companyMenu, companyVaultMenuItem);
            if (isSuperAdmin && !present) {
                companyMenu.add(companyVaultMenuItem);
            } else if (!isSuperAdmin && present) {
                companyMenu.remove(companyVaultMenuItem);
            }
            companyMenu.revalidate();
        }
        JMenu exchangeMenu = topMenusByKey.get("EXCHANGE");
        if (exchangeMenu != null && exchangeVaultMenuItem != null) {
            boolean present = isMenuItemPresent(exchangeMenu, exchangeVaultMenuItem);
            if (isSuperAdmin && !present) {
                exchangeMenu.insert(exchangeVaultMenuItem, 0);
            } else if (!isSuperAdmin && present) {
                exchangeMenu.remove(exchangeVaultMenuItem);
            }
            exchangeMenu.revalidate();
        }
        if (!isSuperAdmin
            && VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && reportsExplorerPanel != null
            && "AUDIT:GOV_INTEGRATIONS".equals(reportsExplorerPanel.currentRoute())) {
            showView(VIEW_GATEWAY);
            statusBannerLabel.setText("Closed SUPER_ADMIN Vault — active session is not SUPER_ADMIN.");
        }
    }

    private static boolean isMenuItemPresent(JMenu menu, JMenuItem target) {
        for (int i = 0; i < menu.getItemCount(); i++) {
            if (menu.getItem(i) == target) {
                return true;
            }
        }
        return false;
    }

    private void wipeActiveSensitiveModalBuffers() {
        if (activeVaultDialogPanel instanceof GovernmentVaultDialog.StepUpAuthPanel stepUpPanel) {
            stepUpPanel.wipeSecrets();
        } else if (activeVaultDialogPanel instanceof GovernmentVaultDialog.CredentialStagePanel credPanel) {
            credPanel.wipeSecrets();
        } else if (activeVaultDialogPanel instanceof GovernmentVaultDialog.ConnectedBankPayoutPanel payoutPanel) {
            payoutPanel.wipeSecrets();
        }
        if (activeWave8DialogPanel instanceof Wave8AdminDataOpsDialogs.Wave8StepUpAuthPanel w8StepUp) {
            w8StepUp.wipeSecrets();
        } else if (activeWave8DialogPanel instanceof Wave8AdminDataOpsDialogs.OneTimeSecretRevealPanel reveal) {
            reveal.clearSecretDisplay();
        }
    }

    public JPanel activeWave8DialogPanel() {
        return activeWave8DialogPanel;
    }

    public JLabel companyFormHeadingLabel() {
        return companyFormHeadingLabel;
    }

    public JPanel activeBankingDialogPanel() {
        return activeBankingDialogPanel;
    }

    public JPanel activeVaultDialogPanel() {
        return activeVaultDialogPanel;
    }

    public void openGovernmentVaultIfSuperAdmin() {
        if (!isSessionSuperAdmin()) {
            statusBannerLabel.setText(
                "Access denied: Connected Portals & Banking Vault requires SUPER_ADMIN role."
            );
            return;
        }
        reportsExplorerPanel.activateRoute("AUDIT:GOV_INTEGRATIONS", this::loadTrialBalanceFromServerIfConnected);
        showView(VIEW_REPORTS_EXPLORER);
    }

    public long openBankStatementImportModal() {
        BankingActionDialogs.StatementImportPanel panel = new BankingActionDialogs.StatementImportPanel(
            theme,
            reportsExplorerPanel.selectedBankLedgerName(),
            activeReportFromDate,
            activeReportToDate
        );
        this.activeBankingDialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doImport = () -> {
            UUID bankLedgerId = reportsExplorerPanel.selectedBankLedgerId();
            BankingDtos.ImportBankStatementRequest req;
            try {
                req = panel.buildRequest(bankLedgerId);
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText("Statement import validation: " + ex.getMessage());
                return;
            }
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModalIfGeneration("banking.statementImport", modalGenHolder[0]);
                statusBannerLabel.setText("Connect to MoneyCraft server to import bank statement.");
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().importBankStatementTyped(cid, req, UUID.randomUUID()),
                resp -> {
                    closeModalIfGeneration("banking.statementImport", modalGenHolder[0]);
                    BankingDtos.BankStatementImportResponse body = resp.body();
                    if (body != null && body.duplicateDetected()) {
                        statusBannerLabel.setText(
                            "Duplicate bank statement detected (SHA-256 "
                                + nonNull(body.fileSha256Hex()) + ") — existing import retained"
                        );
                    } else {
                        statusBannerLabel.setText(
                            "Imported bank statement (" + (body != null ? body.importedLinesCount() : 0)
                                + " lines, format " + req.sourceFormat() + ")"
                        );
                        reportsExplorerPanel.loadRouteFromServerIfConnected("BANKING:BRS", null);
                    }
                },
                err -> statusBannerLabel.setText("Bank statement import failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "banking.statementImport", "en-GB", "banking.importStatement", "Import Statement", 'i', 'I',
                KeyStroke.getKeyStroke("ctrl shift I"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.import", "banking.write", () -> !systemQuarantined, doImport
            ),
            new ModalActionSpec(
                "banking.statementImport", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("banking.statementImport")
            )
        );
        modalGenHolder[0] = openModal(
            "banking.statementImport", "Import Bank Statement [Alt+O]", panel, specs, doImport
        );
        return modalGenHolder[0];
    }

    public long openBrsConfigureModal() {
        BankingActionDialogs.BrsConfigurePanel panel = new BankingActionDialogs.BrsConfigurePanel(
            theme, reportsExplorerPanel.brsF12Config()
        );
        this.activeBankingDialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doSave = () -> {
            CompanyF12ConfigDto.BankingBrsF12ConfigDto cfg = panel.buildConfig();
            reportsExplorerPanel.setBrsF12Config(cfg);
            CompanyF12ConfigDto base = activeF12Config != null ? activeF12Config : CompanyF12ConfigDto.defaults();
            CompanyF12ConfigDto updated = base.withBankingBrs(cfg);
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                this.activeF12Config = updated;
                closeModalIfGeneration("banking.brsConfigure", modalGenHolder[0]);
                statusBannerLabel.setText(
                    "BRS F12 applied: includeReconciled=" + cfg.includeReconciled()
                        + ", tolerance=" + cfg.defaultDateToleranceDays() + "d"
                );
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().updateF12Config(cid, updated, activeF12ConfigEtag, UUID.randomUUID()),
                resp -> {
                    if (resp != null && resp.body() != null) {
                        this.activeF12Config = resp.body();
                        this.activeF12ConfigEtag = resp.etag();
                        if (resp.body().bankingBrs() != null) {
                            reportsExplorerPanel.setBrsF12Config(resp.body().bankingBrs());
                        }
                    }
                    closeModalIfGeneration("banking.brsConfigure", modalGenHolder[0]);
                    statusBannerLabel.setText(
                        "Saved BRS F12 configuration (includeReconciled=" + cfg.includeReconciled()
                            + ", tolerance=" + cfg.defaultDateToleranceDays() + " days)"
                    );
                    reportsExplorerPanel.loadRouteFromServerIfConnected("BANKING:BRS", null);
                },
                err -> statusBannerLabel.setText("BRS F12 save failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "banking.brsConfigure", "en-GB", "banking.brsConfigure", "Apply BRS Config", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.confirmed", "banking.write", () -> true, doSave
            ),
            new ModalActionSpec(
                "banking.brsConfigure", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("banking.brsConfigure")
            )
        );
        modalGenHolder[0] = openModal(
            "banking.brsConfigure", "F12: Configure Bank Reconciliation (BRS)", panel, specs, doSave
        );
        return modalGenHolder[0];
    }

    public long openManualReconcileModal(BankingDtos.BrsAllocationRowDto row) {
        Objects.requireNonNull(row, "row must not be null");
        BankingActionDialogs.ManualReconcilePanel panel = new BankingActionDialogs.ManualReconcilePanel(theme, row);
        this.activeBankingDialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doReconcile = () -> {
            BankingDtos.ManualReconcileBrsRequest req;
            try {
                req = panel.buildRequest(
                    row.bankAllocationId(),
                    activeReportToDate,
                    reportsExplorerPanel.brsF12Config().includeReconciled()
                );
            } catch (RuntimeException ex) {
                statusBannerLabel.setText("Manual BRS validation: " + ex.getMessage());
                return;
            }
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModalIfGeneration("banking.brs", modalGenHolder[0]);
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().manualReconcileBrsTyped(cid, req, UUID.randomUUID()),
                resp -> {
                    closeModalIfGeneration("banking.brs", modalGenHolder[0]);
                    statusBannerLabel.setText(
                        Boolean.TRUE.equals(req.clearBankDate())
                            ? "Cleared bank date for #" + nonNull(row.voucherNumber())
                            : "Set bank date " + req.bankersDate() + " for #" + nonNull(row.voucherNumber())
                    );
                    reportsExplorerPanel.loadRouteFromServerIfConnected("BANKING:BRS", null);
                },
                err -> statusBannerLabel.setText("Manual BRS update failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "banking.brs", "en-GB", "banking.brsAcceptMatch", "Save Bank Date", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "banking.write", () -> !systemQuarantined, doReconcile
            ),
            new ModalActionSpec(
                "banking.brs", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("banking.brs")
            )
        );
        modalGenHolder[0] = openModal("banking.brs", "Manual Bank Reconciliation Date", panel, specs, doReconcile);
        return modalGenHolder[0];
    }

    public long openRejectBrsMatchModal(BankingDtos.BrsPotentialMatchItemDto item) {
        Objects.requireNonNull(item, "item must not be null");
        BankingActionDialogs.StatusReasonPanel panel = new BankingActionDialogs.StatusReasonPanel(
            theme, "Reject Suggested Match:", new String[]{"REJECTED"}, "REJECTED", 3
        );
        this.activeBankingDialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doReject = () -> {
            String reason;
            try {
                reason = panel.validatedReason();
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModalIfGeneration("banking.brs", modalGenHolder[0]);
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().rejectBrsMatch(cid, item.matchId(), reason, UUID.randomUUID()),
                resp -> {
                    closeModalIfGeneration("banking.brs", modalGenHolder[0]);
                    statusBannerLabel.setText("Rejected probable BRS match (" + reason + ")");
                    reportsExplorerPanel.loadRouteFromServerIfConnected("BANKING:BRS", null);
                },
                err -> statusBannerLabel.setText("Reject BRS match failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "banking.brs", "en-GB", "banking.brsRejectMatch", "Reject Match", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift R"), StateTokenRole.ACTION_DANGER,
                "mc.icon.close", "banking.write", () -> !systemQuarantined, doReject
            ),
            new ModalActionSpec(
                "banking.brs", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.back", "authenticated", () -> true, () -> closeModal("banking.brs")
            )
        );
        modalGenHolder[0] = openModal(
            "banking.brs", "Reject Probable BRS Match [Alt+R]", panel, specs, doReject
        );
        return modalGenHolder[0];
    }

    public long openCreateVoucherFromBankLinesModal(List<BankingDtos.BrsStatementLineDto> lines) {
        Objects.requireNonNull(lines, "lines must not be null");
        BankingActionDialogs.CreateVoucherFromBankLinesPanel panel =
            new BankingActionDialogs.CreateVoucherFromBankLinesPanel(
                theme, lines, reportsExplorerPanel.cachedAllCompanyLedgers()
            );
        this.activeBankingDialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        String cmdId = lines.size() > 1 ? "banking.brsConsolidateVoucher" : "banking.brsCreateVoucher";
        Runnable doCreate = () -> {
            BankingDtos.CreateVoucherFromBankLinesRequest req;
            try {
                req = panel.buildRequest(reportsExplorerPanel.selectedBankLedgerId());
            } catch (RuntimeException ex) {
                statusBannerLabel.setText("Create Bank Voucher validation: " + ex.getMessage());
                return;
            }
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModalIfGeneration("banking.brsCreateVoucher", modalGenHolder[0]);
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().createVoucherFromBankLines(cid, req, UUID.randomUUID()),
                resp -> {
                    closeModalIfGeneration("banking.brsCreateVoucher", modalGenHolder[0]);
                    BankingDtos.CreateVoucherFromBankLinesResponse body = resp.body();
                    statusBannerLabel.setText(
                        "Created & reconciled " + req.voucherTypeName() + " #"
                            + (body != null ? nonNull(body.voucherNumber()) : "-")
                            + " (" + (body != null ? body.reconciledLineCount() : lines.size()) + " bank line(s))"
                    );
                    reportsExplorerPanel.loadRouteFromServerIfConnected("BANKING:BRS", null);
                },
                err -> statusBannerLabel.setText("Create Bank Voucher failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "banking.brsCreateVoucher", "en-GB", cmdId, "Create & Reconcile", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "voucher.create", () -> !systemQuarantined, doCreate
            ),
            new ModalActionSpec(
                "banking.brsCreateVoucher", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("banking.brsCreateVoucher")
            )
        );
        String title = lines.size() > 1
            ? "Create Consolidated Multi-Entry Bank Voucher (" + lines.size() + " lines) [Alt+J]"
            : "Create Bank Voucher from Unreconciled Statement Line [Alt+J]";
        modalGenHolder[0] = openModal("banking.brsCreateVoucher", title, panel, specs, doCreate);
        return modalGenHolder[0];
    }

    public long openChequeBookCreateModal() {
        BankingActionDialogs.ChequeBookCreatePanel panel = new BankingActionDialogs.ChequeBookCreatePanel(
            theme,
            reportsExplorerPanel.cachedBankLedgers(),
            reportsExplorerPanel.selectedBankLedgerId()
        );
        this.activeBankingDialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doCreate = () -> {
            BankingDtos.CreateChequeBookRequest req;
            try {
                req = panel.buildRequest();
            } catch (RuntimeException ex) {
                statusBannerLabel.setText("Cheque Book validation: " + ex.getMessage());
                return;
            }
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModalIfGeneration("banking.chequeBookCreate", modalGenHolder[0]);
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().createChequeBookTyped(cid, req, UUID.randomUUID()),
                resp -> {
                    closeModalIfGeneration("banking.chequeBookCreate", modalGenHolder[0]);
                    BankingDtos.ChequeBookDto created = resp.body();
                    statusBannerLabel.setText(
                        "Created Cheque Book '" + (created != null ? nonNull(created.bookName()) : req.bookName())
                            + "' (" + req.fromNumber() + ".." + req.toNumber() + ")"
                    );
                    reportsExplorerPanel.loadRouteFromServerIfConnected(reportsExplorerPanel.currentRoute(), null);
                },
                err -> statusBannerLabel.setText("Create Cheque Book failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "banking.chequeBookCreate", "en-GB", "banking.chequeBookCreate", "Create Book", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "banking.write", () -> !systemQuarantined, doCreate
            ),
            new ModalActionSpec(
                "banking.chequeBookCreate", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("banking.chequeBookCreate")
            )
        );
        modalGenHolder[0] = openModal(
            "banking.chequeBookCreate", "Create Cheque Book Range [Alt+C]", panel, specs, doCreate
        );
        return modalGenHolder[0];
    }

    public long openChequeStatusModal(BankingDtos.ChequeRegisterEntryDto entry, String targetStatus) {
        Objects.requireNonNull(entry, "entry must not be null");
        String initial = "BLANK".equalsIgnoreCase(targetStatus) ? "BLANK" : "CANCELLED";
        BankingActionDialogs.StatusReasonPanel panel = new BankingActionDialogs.StatusReasonPanel(
            theme,
            "Cheque #" + nonNull(entry.chequeNumber()) + " Status:",
            new String[]{"CANCELLED", "BLANK"},
            initial,
            3
        );
        this.activeBankingDialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        String cmdId = "BLANK".equals(initial) ? "banking.chequeMarkBlank" : "banking.chequeMarkCancelled";
        Runnable doUpdate = () -> {
            String reason;
            try {
                reason = panel.validatedReason();
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            String chosenStatus = panel.selectedStatus();
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModalIfGeneration("banking.chequeStatus", modalGenHolder[0]);
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().updateChequeLeafStatus(
                    cid, entry.leafId(),
                    new BankingDtos.UpdateChequeLeafStatusRequest(chosenStatus, reason),
                    UUID.randomUUID()
                ),
                resp -> {
                    closeModalIfGeneration("banking.chequeStatus", modalGenHolder[0]);
                    statusBannerLabel.setText(
                        "Marked Cheque #" + nonNull(entry.chequeNumber()) + " as " + chosenStatus
                    );
                    reportsExplorerPanel.loadRouteFromServerIfConnected("BANKING:CHEQUE_REGISTER", null);
                },
                err -> statusBannerLabel.setText("Cheque status update failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "banking.chequeStatus", "en-GB", cmdId, "Update Leaf", 'u', 'U',
                KeyStroke.getKeyStroke("ctrl shift U"), StateTokenRole.ACTION_DANGER,
                "mc.icon.warning", "banking.write", () -> !systemQuarantined, doUpdate
            ),
            new ModalActionSpec(
                "banking.chequeStatus", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("banking.chequeStatus")
            )
        );
        modalGenHolder[0] = openModal(
            "banking.chequeStatus",
            "Mark Cheque #" + nonNull(entry.chequeNumber()) + " as " + initial,
            panel, specs, doUpdate
        );
        return modalGenHolder[0];
    }

    public long openChequePrintConfigModal() {
        BankingActionDialogs.ChequePrintConfigPanel panel = new BankingActionDialogs.ChequePrintConfigPanel(
            theme, reportsExplorerPanel.lastChequePrintConfig()
        );
        this.activeBankingDialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doSave = () -> saveChequePrintConfig(panel, false, modalGenHolder[0]);
        Runnable doSaveAndPrint = () -> saveChequePrintConfig(panel, true, modalGenHolder[0]);
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "banking.chequePrintConfig", "en-GB", "banking.chequePrintConfig", "Save Config", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "banking.write", () -> !systemQuarantined, doSave
            ),
            new ModalActionSpec(
                "banking.chequePrintConfig", "en-GB", "banking.chequePrint", "Save & Print PDF", 'p', 'P',
                KeyStroke.getKeyStroke("ctrl shift P"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.print", "banking.write", () -> !systemQuarantined, doSaveAndPrint
            ),
            new ModalActionSpec(
                "banking.chequePrintConfig", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("banking.chequePrintConfig")
            )
        );
        modalGenHolder[0] = openModal(
            "banking.chequePrintConfig",
            "CTS-2010 Cheque Printing Dimensions [F12]",
            panel, specs, doSave
        );
        return modalGenHolder[0];
    }

    private void saveChequePrintConfig(
        BankingActionDialogs.ChequePrintConfigPanel panel,
        boolean printAfterSave,
        long expectedModalGeneration
    ) {
        UUID bankId = reportsExplorerPanel.selectedBankLedgerId();
        if (bankId == null) {
            statusBannerLabel.setText("Select a valid Bank Ledger before configuring CTS-2010 cheque dimensions.");
            return;
        }
        BankingDtos.UpsertChequePrintConfigRequest req;
        try {
            req = panel.buildRequest();
        } catch (RuntimeException ex) {
            statusBannerLabel.setText("CTS-2010 config validation: " + ex.getMessage());
            return;
        }
        if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            closeModalIfGeneration("banking.chequePrintConfig", expectedModalGeneration);
            return;
        }
        UUID cid = epochGuard.activeCompanyId();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            sessionCoordinator.apiClient().upsertChequePrintConfig(cid, bankId, req, UUID.randomUUID()),
            resp -> {
                boolean omitDate = panel.omitDateCheck().isSelected();
                boolean stampPrinted = panel.stampPrintedCheck().isSelected();
                closeModalIfGeneration("banking.chequePrintConfig", expectedModalGeneration);
                statusBannerLabel.setText(
                    "Saved CTS-2010 cheque config (" + req.templateCode() + ", "
                        + req.widthMm() + "x" + req.heightMm() + " mm)"
                );
                reportsExplorerPanel.loadRouteFromServerIfConnected(reportsExplorerPanel.currentRoute(), null);
                if (printAfterSave) {
                    dispatchChequePrintPdf(omitDate, stampPrinted);
                }
            },
            err -> statusBannerLabel.setText("Save CTS-2010 config failed: " + extractErrorMessage(err)),
            null
        );
    }

    public void dispatchChequePrintPdf() {
        dispatchChequePrintPdf(false, true);
    }

    public void dispatchChequePrintPdf(boolean omitDate, boolean stampPrinted) {
        if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            statusBannerLabel.setText("Connect to MoneyCraft server to print CTS-2010 cheques.");
            return;
        }
        UUID cid = epochGuard.activeCompanyId();
        UUID bankId = reportsExplorerPanel.selectedBankLedgerId();
        if (bankId == null) {
            statusBannerLabel.setText("Select a valid Bank Ledger before printing cheques.");
            return;
        }
        List<UUID> journalIds = reportsExplorerPanel.selectedOrHighlightedBankingJournalIds();
        List<UUID> leafIds = reportsExplorerPanel.selectedOrHighlightedChequeLeafIds();
        BankingDtos.ChequePrintPdfRequest req = new BankingDtos.ChequePrintPdfRequest(
            bankId, journalIds, leafIds, omitDate, stampPrinted, null
        );
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DeviceAuthorityContext auth = DesktopPrintCoordinator.interactiveAuthority(cid, "operator");
        UUID docId = UUID.nameUUIDFromBytes((cid + ":cheque-print:" + bankId).getBytes(StandardCharsets.UTF_8));
        Map<String, Object> filterBody = buildActiveReportPdfFilterBody("cheque-print", "BANKING:CHEQUE_PRINT", false);
        PrintableDocumentModel printableModel = buildActivePrintableModel(
            cid, docId, 1L, "cheque-print", DesktopPrintCoordinator.OutputProfileKind.OS_PAGE_PDF
        );
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            sessionCoordinator.apiClient().streamChequePrintPdf(cid, req, UUID.randomUUID()),
            pdfBytes -> {
                PrintAttemptRecord rec = printCoordinator.dispatchServerPdf(
                    auth, docId, 1L, pdfBytes, false, null, "cheque-print", filterBody, printableModel
                );
                refreshPrintAttempts(cid);
                statusBannerLabel.setText(
                    "Dispatched CTS-2010 cheque PDF (" + pdfBytes.length + " bytes, " + rec.state() + ")"
                );
                reportsExplorerPanel.loadRouteFromServerIfConnected("BANKING:CHEQUE_PRINT", null);
            },
            err -> statusBannerLabel.setText("CTS-2010 cheque print failed: " + extractErrorMessage(err)),
            null
        );
    }

    public long openCashDenominationModal(BankingDtos.CashDepositSlipDto slip) {
        Objects.requireNonNull(slip, "slip must not be null");
        BankingActionDialogs.CashDenominationPanel panel =
            new BankingActionDialogs.CashDenominationPanel(theme, slip);
        this.activeBankingDialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doSave = () -> {
            BankingDtos.UpsertCashDepositSlipRequest req;
            try {
                UUID bankId = slip.bankLedgerId() != null
                    ? slip.bankLedgerId()
                    : reportsExplorerPanel.selectedBankLedgerId();
                req = panel.buildRequest(bankId);
            } catch (RuntimeException ex) {
                statusBannerLabel.setText("Cash Denomination validation: " + ex.getMessage());
                return;
            }
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModalIfGeneration("banking.depositSlip", modalGenHolder[0]);
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().upsertCashDepositSlip(cid, slip.journalId(), req, UUID.randomUUID()),
                resp -> {
                    closeModalIfGeneration("banking.depositSlip", modalGenHolder[0]);
                    statusBannerLabel.setText(
                        "Saved cash denominations for #" + nonNull(slip.voucherNumber())
                            + " (Total \u20B9 " + panel.computedDenominationTotal().toPlainString() + ")"
                    );
                    reportsExplorerPanel.loadRouteFromServerIfConnected("BANKING:DEPOSIT_SLIP", null);
                },
                err -> statusBannerLabel.setText("Save cash denominations failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "banking.depositSlip", "en-GB", "banking.depositSlipSaveDenom", "Save Denominations", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "banking.write", () -> !systemQuarantined, doSave
            ),
            new ModalActionSpec(
                "banking.depositSlip", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("banking.depositSlip")
            )
        );
        modalGenHolder[0] = openModal(
            "banking.depositSlip",
            "Cash Deposit Slip Denomination Breakdown (\u20B9 2000..1) [Alt+S]",
            panel, specs, doSave
        );
        return modalGenHolder[0];
    }

    public long openPdcRegularizeModal(BankingDtos.PostDatedVoucherRowDto pdc) {
        Objects.requireNonNull(pdc, "pdc must not be null");
        BankingActionDialogs.RegularizePdcPanel panel = new BankingActionDialogs.RegularizePdcPanel(theme, pdc);
        this.activeBankingDialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doRegularize = () -> {
            BankingDtos.RegularizePdcRequest req;
            try {
                req = panel.buildRequest();
            } catch (RuntimeException ex) {
                statusBannerLabel.setText("Regularize PDC validation: " + ex.getMessage());
                return;
            }
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModalIfGeneration("banking.pdcRegularize", modalGenHolder[0]);
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().regularizePostDatedVoucher(cid, pdc.voucherId(), req, UUID.randomUUID()),
                resp -> {
                    closeModalIfGeneration("banking.pdcRegularize", modalGenHolder[0]);
                    BankingDtos.RegularizePdcResponse body = resp.body();
                    statusBannerLabel.setText(
                        "Regularized PDC #" + (body != null ? nonNull(body.voucherNumber()) : nonNull(pdc.voucherNumber()))
                            + " -> " + (body != null ? nonNull(body.status()) : "POSTED")
                            + " (Effective " + req.effectivePostingDate() + ")"
                    );
                    reportsExplorerPanel.loadRouteFromServerIfConnected("BANKING:POST_DATED", null);
                },
                err -> statusBannerLabel.setText("Regularize PDC failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "banking.pdcRegularize", "en-GB", "banking.pdcRegularize", "Regularize PDC", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift R"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.post-ledger", "voucher.post", () -> !systemQuarantined, doRegularize
            ),
            new ModalActionSpec(
                "banking.pdcRegularize", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("banking.pdcRegularize")
            )
        );
        modalGenHolder[0] = openModal(
            "banking.pdcRegularize", "Regularize Post-Dated Voucher [Alt+R]", panel, specs, doRegularize
        );
        return modalGenHolder[0];
    }

    public long openPdcCancelModal(BankingDtos.PostDatedVoucherRowDto pdc) {
        Objects.requireNonNull(pdc, "pdc must not be null");
        BankingActionDialogs.StatusReasonPanel panel = new BankingActionDialogs.StatusReasonPanel(
            theme,
            "Cancel Post-Dated Voucher #" + nonNull(pdc.voucherNumber()) + ":",
            new String[]{"CANCELLED"},
            "CANCELLED",
            3
        );
        this.activeBankingDialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doCancel = () -> {
            String reason;
            try {
                reason = panel.validatedReason();
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModalIfGeneration("banking.postDated", modalGenHolder[0]);
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().cancelVoucher(cid, pdc.voucherId(), reason, null, UUID.randomUUID()),
                resp -> {
                    closeModalIfGeneration("banking.postDated", modalGenHolder[0]);
                    statusBannerLabel.setText("Cancelled Post-Dated Voucher #" + nonNull(pdc.voucherNumber()));
                    reportsExplorerPanel.loadRouteFromServerIfConnected("BANKING:POST_DATED", null);
                },
                err -> statusBannerLabel.setText("Cancel PDC failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "banking.postDated", "en-GB", "banking.pdcCancel", "Cancel PDC", 'x', 'X',
                KeyStroke.getKeyStroke("ctrl shift X"), StateTokenRole.ACTION_DANGER,
                "mc.icon.delete", "voucher.cancel", () -> !systemQuarantined, doCancel
            ),
            new ModalActionSpec(
                "banking.postDated", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("banking.postDated")
            )
        );
        modalGenHolder[0] = openModal(
            "banking.postDated", "Cancel Post-Dated Voucher [Alt+X]", panel, specs, doCancel
        );
        return modalGenHolder[0];
    }

    public long openOcrStageDocumentModal() {
        BankingActionDialogs.OcrStageDocumentPanel panel = new BankingActionDialogs.OcrStageDocumentPanel(theme);
        this.activeBankingDialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doStage = () -> {
            BankingDtos.CreateOcrStagedDocRequest req;
            try {
                req = panel.buildRequest();
            } catch (RuntimeException ex) {
                statusBannerLabel.setText("OCR Stage validation: " + ex.getMessage());
                return;
            }
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModalIfGeneration("banking.ocrStaging", modalGenHolder[0]);
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().stageOcrDocument(cid, req, UUID.randomUUID()),
                resp -> {
                    closeModalIfGeneration("banking.ocrStaging", modalGenHolder[0]);
                    BankingDtos.OcrStagedDocumentDto staged = resp.body();
                    String dupWarn = staged != null && staged.duplicateWarning() ? " [DUPLICATE WARNING!]" : "";
                    statusBannerLabel.setText(
                        "Staged OCR document '" + req.fileName() + "' (Confidence "
                            + (staged != null ? nonNull(staged.confidencePct()) : req.confidencePct())
                            + "%)" + dupWarn
                    );
                    reportsExplorerPanel.loadRouteFromServerIfConnected("BANKING:OCR_STAGING", null);
                },
                err -> statusBannerLabel.setText("OCR stage failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "banking.ocrStaging", "en-GB", "banking.ocrStageDocument", "Stage Document", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.import", "banking.write", () -> !systemQuarantined, doStage
            ),
            new ModalActionSpec(
                "banking.ocrStaging", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("banking.ocrStaging")
            )
        );
        modalGenHolder[0] = openModal(
            "banking.ocrStaging", "Stage Invoice / Receipt for OCR Review [Alt+O]", panel, specs, doStage
        );
        return modalGenHolder[0];
    }

    public long openOcrReviewAndConvertModal(BankingDtos.OcrStagedDocumentDto doc) {
        Objects.requireNonNull(doc, "doc must not be null");
        BankingActionDialogs.OcrReviewAndConvertPanel panel = new BankingActionDialogs.OcrReviewAndConvertPanel(
            theme, doc, reportsExplorerPanel.cachedAllCompanyLedgers()
        );
        this.activeBankingDialogPanel = panel;
        final long[] modalGenHolder = new long[1];

        Runnable doSaveOverrides = () -> {
            BankingDtos.UpdateOcrStagedDocRequest req;
            try {
                req = panel.buildUpdateRequest();
            } catch (RuntimeException ex) {
                statusBannerLabel.setText("OCR Edit validation: " + ex.getMessage());
                return;
            }
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModalIfGeneration("banking.ocrReview", modalGenHolder[0]);
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().updateOcrDocument(cid, doc.id(), req, UUID.randomUUID()),
                resp -> {
                    closeModalIfGeneration("banking.ocrReview", modalGenHolder[0]);
                    BankingDtos.OcrStagedDocumentDto updated = resp.body();
                    statusBannerLabel.setText(
                        "Saved OCR field overrides (Confidence "
                            + (updated != null ? nonNull(updated.confidencePct()) : nonNull(doc.confidencePct())) + "%)"
                    );
                    reportsExplorerPanel.loadRouteFromServerIfConnected("BANKING:OCR_STAGING", null);
                },
                err -> statusBannerLabel.setText("OCR edit failed: " + extractErrorMessage(err)),
                null
            );
        };

        Runnable doApproveConvert = () -> {
            BankingDtos.ApproveConvertOcrRequest req;
            try {
                req = panel.buildConvertRequest();
            } catch (RuntimeException ex) {
                statusBannerLabel.setText("OCR Convert validation: " + ex.getMessage());
                return;
            }
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModalIfGeneration("banking.ocrReview", modalGenHolder[0]);
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().approveConvertOcrDocument(cid, doc.id(), req, UUID.randomUUID()),
                resp -> {
                    closeModalIfGeneration("banking.ocrReview", modalGenHolder[0]);
                    BankingDtos.ApproveConvertOcrResponse body = resp.body();
                    statusBannerLabel.setText(
                        "Converted OCR document to " + req.voucherTypeName() + " #"
                            + (body != null ? nonNull(body.voucherNumber()) : "-")
                            + " [" + (body != null ? nonNull(body.voucherStatus()) : req.conversionMode()) + "]"
                    );
                    reportsExplorerPanel.loadRouteFromServerIfConnected("BANKING:OCR_STAGING", null);
                },
                err -> statusBannerLabel.setText("OCR convert failed: " + extractErrorMessage(err)),
                null
            );
        };

        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "banking.ocrReview", "en-GB", "banking.ocrEditFields", "Save Overrides", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.save-document", "banking.write", () -> !systemQuarantined, doSaveOverrides
            ),
            new ModalActionSpec(
                "banking.ocrReview", "en-GB", "banking.ocrConvertVoucher", "Approve & Convert", 'v', 'V',
                KeyStroke.getKeyStroke("ctrl shift V"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.post-ledger", "voucher.create", () -> !systemQuarantined, doApproveConvert
            ),
            new ModalActionSpec(
                "banking.ocrReview", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("banking.ocrReview")
            )
        );
        modalGenHolder[0] = openModal(
            "banking.ocrReview",
            "Review & Convert OCR Document (DRAFT / POSTED) [Alt+V]",
            panel, specs, doApproveConvert
        );
        return modalGenHolder[0];
    }

    public long openOcrRejectModal(BankingDtos.OcrStagedDocumentDto doc) {
        Objects.requireNonNull(doc, "doc must not be null");
        BankingActionDialogs.StatusReasonPanel panel = new BankingActionDialogs.StatusReasonPanel(
            theme,
            "Reject OCR Document '" + nonNull(doc.fileName()) + "':",
            new String[]{"REJECTED"},
            "REJECTED",
            5
        );
        this.activeBankingDialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doReject = () -> {
            String reason;
            try {
                reason = panel.validatedReason();
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModalIfGeneration("banking.ocrReject", modalGenHolder[0]);
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().rejectOcrDocument(
                    cid, doc.id(), new BankingDtos.RejectOcrDocumentRequest("REJECTED", reason), UUID.randomUUID()
                ),
                resp -> {
                    closeModalIfGeneration("banking.ocrReject", modalGenHolder[0]);
                    statusBannerLabel.setText("Rejected OCR document '" + nonNull(doc.fileName()) + "'");
                    reportsExplorerPanel.loadRouteFromServerIfConnected("BANKING:OCR_STAGING", null);
                },
                err -> statusBannerLabel.setText("OCR reject failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "banking.ocrReject", "en-GB", "banking.ocrRejectDocument", "Reject Document", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift R"), StateTokenRole.ACTION_DANGER,
                "mc.icon.delete", "banking.write", () -> !systemQuarantined, doReject
            ),
            new ModalActionSpec(
                "banking.ocrReject", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("banking.ocrReject")
            )
        );
        modalGenHolder[0] = openModal("banking.ocrReject", "Reject OCR Document [Alt+R]", panel, specs, doReject);
        return modalGenHolder[0];
    }

    public long openVaultStepUpAndRun(
        String action,
        UUID targetProfileId,
        Long expectedRevision,
        String summaryDescription,
        Consumer<String> onStepUpProof
    ) {
        if (!isSessionSuperAdmin()) {
            statusBannerLabel.setText("SUPER_ADMIN role required for Vault Step-Up verification.");
            return -1L;
        }
        GovernmentVaultDialog.StepUpAuthPanel panel = new GovernmentVaultDialog.StepUpAuthPanel(
            theme, action, targetProfileId, expectedRevision, summaryDescription
        );
        this.activeVaultDialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doVerify = () -> {
            GovernmentVaultDtos.PasswordStepUpRequest req;
            try {
                req = panel.consumeAndBuildRequest();
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            if (sessionCoordinator == null) {
                closeModalIfGeneration("government.stepUp", modalGenHolder[0]);
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().createPasswordStepUpIntent(req),
                resp -> {
                    GovernmentVaultDtos.PasswordStepUpResponse body = resp.body();
                    closeModalIfGeneration("government.stepUp", modalGenHolder[0]);
                    if (body == null || body.stepUpIntentId() == null) {
                        statusBannerLabel.setText("Step-Up verification returned no proof token.");
                        return;
                    }
                    reportsExplorerPanel.updateActiveStepUpExpiry(body.expiresAt());
                    statusBannerLabel.setText("Step-Up verified for " + action + " (5-min single-use proof)");
                    if (onStepUpProof != null) {
                        onStepUpProof.accept(body.stepUpIntentId().toString());
                    }
                },
                err -> statusBannerLabel.setText("Step-Up auth failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "government.stepUp", "en-GB", "government.openVault", "Verify Step-Up", 'v', 'V',
                KeyStroke.getKeyStroke("ctrl shift V"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.confirmed", "super_admin", () -> true, doVerify
            ),
            new ModalActionSpec(
                "government.stepUp", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("government.stepUp")
            )
        );
        modalGenHolder[0] = openModal(
            "government.stepUp",
            "SUPER_ADMIN Step-Up Verification (5-Min Proof) — " + action,
            panel, specs, doVerify
        );
        return modalGenHolder[0];
    }

    public long openVaultProfileEditorModal(GovernmentVaultDtos.GovernmentIntegrationProfileDto existing) {
        if (!isSessionSuperAdmin()) {
            statusBannerLabel.setText("SUPER_ADMIN role required to manage Connected Portals & Banking profiles.");
            return -1L;
        }
        String ctxId = (existing != null && "CONNECTED_BANKING".equalsIgnoreCase(existing.domainCategory()))
            ? "government.bankLedgerLink"
            : "government.profileEditor";
        GovernmentVaultDialog.ProfileEditorPanel panel = new GovernmentVaultDialog.ProfileEditorPanel(
            theme,
            reportsExplorerPanel.cachedVaultProviders(),
            reportsExplorerPanel.cachedBankLedgers(),
            existing
        );
        this.activeVaultDialogPanel = panel;
        Runnable doSave = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (cid == null) {
                statusBannerLabel.setText("Select an active company before creating or updating a Vault profile.");
                return;
            }
            Map<String, Object> payload;
            try {
                payload = panel.buildClosedUpsertPayload(cid);
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText("Vault profile validation: " + ex.getMessage());
                return;
            }
            closeModal(ctxId);
            String action = existing == null ? "CREATE" : "UPDATE";
            UUID targetId = existing == null ? null : existing.id();
            Long expectedRev = existing == null ? null : existing.numericRevision();
            String label = String.valueOf(payload.getOrDefault("profileCode", "Profile"));
            openVaultStepUpAndRun(action, targetId, expectedRev, label, stepUpProof -> {
                if (sessionCoordinator == null) {
                    return;
                }
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                var future = existing == null
                    ? sessionCoordinator.apiClient().createGovernmentIntegrationProfile(
                        payload, stepUpProof, UUID.randomUUID()
                    )
                    : sessionCoordinator.apiClient().updateGovernmentIntegrationProfile(
                        existing.id(), payload, existing.resolvedIfMatchEtag(), stepUpProof, UUID.randomUUID()
                    );
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    future,
                    resp -> {
                        GovernmentVaultDtos.GovernmentIntegrationProfileDto saved = resp.body();
                        statusBannerLabel.setText(
                            (existing == null ? "Created" : "Updated") + " Vault profile "
                                + (saved != null ? nonNull(saved.profileCode()) : label)
                        );
                        reportsExplorerPanel.loadRouteFromServerIfConnected("AUDIT:GOV_INTEGRATIONS", null);
                    },
                    err -> statusBannerLabel.setText("Save Vault profile failed: " + extractErrorMessage(err)),
                    null
                );
            });
        };
        String cmdId = existing == null ? "government.createProfile" : "government.linkBankLedger";
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                ctxId, "en-GB", cmdId, existing == null ? "Save & Step-Up" : "Update & Step-Up", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "super_admin", () -> !systemQuarantined, doSave
            ),
            new ModalActionSpec(
                ctxId, "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal(ctxId)
            )
        );
        String title = existing == null
            ? "New Connected Portal / Banking Profile [Alt+C]"
            : "Alter Profile & Bank Ledger Link — " + nonNull(existing.profileCode());
        return openModal(ctxId, title, panel, specs, doSave);
    }

    public long openVaultCredentialModal(
        GovernmentVaultDtos.GovernmentIntegrationProfileDto profile,
        boolean rotateMode
    ) {
        Objects.requireNonNull(profile, "profile must not be null");
        if (!isSessionSuperAdmin()) {
            statusBannerLabel.setText("SUPER_ADMIN role required for write-only Tink AEAD credential custody.");
            return -1L;
        }
        GovernmentVaultDtos.AdmittedProviderSchemaDto schema = reportsExplorerPanel.cachedVaultProviders().stream()
            .filter(p -> p.providerCode().equalsIgnoreCase(profile.providerCode()))
            .findFirst()
            .orElse(null);
        GovernmentVaultDialog.CredentialStagePanel panel = new GovernmentVaultDialog.CredentialStagePanel(
            theme, profile, schema, List.of(), rotateMode
        );
        this.activeVaultDialogPanel = panel;
        if (sessionCoordinator != null && profile.id() != null) {
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().listGovernmentCredentialVersions(profile.id()),
                versions -> {
                    panel.historyModel().setRowCount(0);
                    if (versions != null) {
                        for (GovernmentVaultDtos.CredentialVersionHistoryDto v : versions) {
                            panel.historyModel().addRow(new Object[]{
                                nonNull(v.credentialRevision()),
                                nonNull(v.state()),
                                v.slotCount() + " (" + String.join(", ", v.slotKeys()) + ")",
                                nonNull(v.stagedBy()),
                                v.stagedAt() != null ? v.stagedAt().toString() : "-"
                            });
                        }
                    }
                },
                ignored -> {
                },
                null
            );
        }
        Runnable doStage = () -> {
            Map<String, Object> payload;
            try {
                payload = panel.consumeAndBuildPayload(profile.numericRevision());
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            closeModal("government.credentialStage");
            String action = rotateMode ? "ROTATE" : "STAGE_CREDENTIAL";
            openVaultStepUpAndRun(action, profile.id(), profile.numericRevision(), profile.profileCode(), stepUpProof -> {
                if (sessionCoordinator == null) {
                    return;
                }
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().stageGovernmentCredentials(
                        profile.id(), payload, profile.resolvedIfMatchEtag(), stepUpProof, UUID.randomUUID()
                    ),
                    resp -> {
                        GovernmentVaultDtos.StagedCredentialVersionResponse body = resp.body();
                        statusBannerLabel.setText(
                            (rotateMode ? "Rotated" : "Staged") + " write-only Tink AEAD credentials ("
                                + (body != null ? nonNull(body.credentialRevision()) : "staged") + ")"
                        );
                        reportsExplorerPanel.loadRouteFromServerIfConnected("AUDIT:GOV_INTEGRATIONS", null);
                    },
                    err -> statusBannerLabel.setText("Credential staging failed: " + extractErrorMessage(err)),
                    null
                );
            });
        };
        String cmdId = rotateMode ? "government.rotateCredentials" : "government.stageCredentials";
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "government.credentialStage", "en-GB", cmdId,
                rotateMode ? "Rotate & Step-Up" : "Stage & Step-Up", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "super_admin", () -> !systemQuarantined, doStage
            ),
            new ModalActionSpec(
                "government.credentialStage", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("government.credentialStage")
            )
        );
        return openModal(
            "government.credentialStage",
            (rotateMode ? "Rotate" : "Stage") + " Write-Only Tink AEAD Credentials — " + nonNull(profile.profileCode()),
            panel, specs, doStage
        );
    }

    public void triggerVaultValidateWithStepUp(GovernmentVaultDtos.GovernmentIntegrationProfileDto profile) {
        Objects.requireNonNull(profile, "profile must not be null");
        if (!isSessionSuperAdmin()) {
            statusBannerLabel.setText("SUPER_ADMIN role required to validate portal / bank connection.");
            return;
        }
        openVaultStepUpAndRun("VALIDATE", profile.id(), profile.numericRevision(), profile.profileCode(), stepUpProof -> {
            if (sessionCoordinator == null) {
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            Map<String, Object> body = Map.of("expectedRevision", profile.numericRevision());
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().startGovernmentValidation(
                    profile.id(), body, profile.resolvedIfMatchEtag(), stepUpProof, UUID.randomUUID()
                ),
                resp -> {
                    GovernmentVaultDtos.ValidationOutcomeDto started = resp.body();
                    if (started != null && started.validationId() != null) {
                        DesktopApiClient.deliverOnEdtIfCurrent(
                            epochGuard, snap,
                            sessionCoordinator.apiClient().getGovernmentValidation(profile.id(), started.validationId()),
                            polled -> {
                                statusBannerLabel.setText(
                                    "Validation probe " + nonNull(polled.status()) + " — "
                                        + nonNull(polled.summaryMessage())
                                );
                                reportsExplorerPanel.loadRouteFromServerIfConnected("AUDIT:GOV_INTEGRATIONS", null);
                            },
                            err -> statusBannerLabel.setText("Poll validation failed: " + extractErrorMessage(err)),
                            null
                        );
                    } else {
                        statusBannerLabel.setText("Triggered safe async validation probe (202)");
                        reportsExplorerPanel.loadRouteFromServerIfConnected("AUDIT:GOV_INTEGRATIONS", null);
                    }
                },
                err -> statusBannerLabel.setText("Start validation probe failed: " + extractErrorMessage(err)),
                null
            );
        });
    }

    public void triggerVaultActivateWithStepUp(GovernmentVaultDtos.GovernmentIntegrationProfileDto profile) {
        Objects.requireNonNull(profile, "profile must not be null");
        if (!isSessionSuperAdmin()) {
            statusBannerLabel.setText("SUPER_ADMIN role required to activate portal / bank profile.");
            return;
        }
        openVaultStepUpAndRun("ACTIVATE", profile.id(), profile.numericRevision(), profile.profileCode(), stepUpProof -> {
            if (sessionCoordinator == null) {
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("expectedRevision", profile.numericRevision());
            if (profile.lastValidation() != null && profile.lastValidation().validationId() != null) {
                body.put("validationId", profile.lastValidation().validationId().toString());
            }
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().activateGovernmentProfile(
                    profile.id(), body, profile.resolvedIfMatchEtag(), stepUpProof, UUID.randomUUID()
                ),
                resp -> {
                    statusBannerLabel.setText("Activated Vault profile " + nonNull(profile.profileCode()));
                    reportsExplorerPanel.loadRouteFromServerIfConnected("AUDIT:GOV_INTEGRATIONS", null);
                },
                err -> statusBannerLabel.setText("Activate profile failed: " + extractErrorMessage(err)),
                null
            );
        });
    }

    public long openVaultDisableModal(GovernmentVaultDtos.GovernmentIntegrationProfileDto profile) {
        Objects.requireNonNull(profile, "profile must not be null");
        if (!isSessionSuperAdmin()) {
            statusBannerLabel.setText("SUPER_ADMIN role required to disable Vault profile.");
            return -1L;
        }
        GovernmentVaultDialog.DisableProfilePanel panel = new GovernmentVaultDialog.DisableProfilePanel(theme, profile);
        this.activeVaultDialogPanel = panel;
        Runnable doDisable = () -> {
            Map<String, Object> payload = panel.buildPayload(profile.numericRevision());
            closeModal("government.disableConfirm");
            openVaultStepUpAndRun("DISABLE", profile.id(), profile.numericRevision(), profile.profileCode(), stepUpProof -> {
                if (sessionCoordinator == null) {
                    return;
                }
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().disableGovernmentProfile(
                        profile.id(), payload, profile.resolvedIfMatchEtag(), stepUpProof, UUID.randomUUID()
                    ),
                    resp -> {
                        statusBannerLabel.setText("Disabled Vault profile " + nonNull(profile.profileCode()));
                        reportsExplorerPanel.loadRouteFromServerIfConnected("AUDIT:GOV_INTEGRATIONS", null);
                    },
                    err -> statusBannerLabel.setText("Disable profile failed: " + extractErrorMessage(err)),
                    null
                );
            });
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "government.disableConfirm", "en-GB", "government.disable", "Disable & Step-Up", 'd', 'D',
                KeyStroke.getKeyStroke("ctrl shift D"), StateTokenRole.ACTION_DANGER,
                "mc.icon.warning", "super_admin", () -> !systemQuarantined, doDisable
            ),
            new ModalActionSpec(
                "government.disableConfirm", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("government.disableConfirm")
            )
        );
        return openModal(
            "government.disableConfirm",
            "Disable Connected Integration Profile — " + nonNull(profile.profileCode()),
            panel, specs, doDisable
        );
    }

    public long openConnectedBankPullModal(GovernmentVaultDtos.GovernmentIntegrationProfileDto profile) {
        Objects.requireNonNull(profile, "profile must not be null");
        if (!isSessionSuperAdmin()) {
            statusBannerLabel.setText("SUPER_ADMIN role required for Connected Banking statement pull.");
            return -1L;
        }
        GovernmentVaultDialog.ConnectedBankStatementPullPanel panel =
            new GovernmentVaultDialog.ConnectedBankStatementPullPanel(
                theme, profile, activeReportFromDate, activeReportToDate
            );
        this.activeVaultDialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doPull = () -> {
            BankingDtos.ConnectedBankStatementPullRequest req;
            try {
                req = panel.buildRequest();
            } catch (RuntimeException ex) {
                statusBannerLabel.setText("Connected statement pull validation: " + ex.getMessage());
                return;
            }
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModalIfGeneration("government.vault", modalGenHolder[0]);
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().pullConnectedBankStatement(cid, profile.id(), req, UUID.randomUUID()),
                resp -> {
                    closeModalIfGeneration("government.vault", modalGenHolder[0]);
                    BankingDtos.ConnectedBankStatementPullResponse body = resp.body();
                    int pulledCount = body != null && body.statementImport() != null
                        ? body.statementImport().importedLinesCount() : 0;
                    statusBannerLabel.setText(
                        "Connected Bank Pull (" + (body != null ? nonNull(body.status()) : "OK") + "): "
                            + pulledCount + " line(s) — "
                            + (body != null ? nonNull(body.sanitisedNote()) : "")
                    );
                    reportsExplorerPanel.loadRouteFromServerIfConnected("AUDIT:GOV_INTEGRATIONS", null);
                },
                err -> statusBannerLabel.setText("Connected Bank statement pull failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "government.vault", "en-GB", "government.pullBankStatement", "Pull Statement", 'p', 'P',
                KeyStroke.getKeyStroke("ctrl shift P"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.import", "super_admin", () -> !systemQuarantined, doPull
            ),
            new ModalActionSpec(
                "government.vault", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("government.vault")
            )
        );
        modalGenHolder[0] = openModal(
            "government.vault",
            "Connected Banking Statement Pull [F8] — " + nonNull(profile.providerCode()),
            panel, specs, doPull
        );
        return modalGenHolder[0];
    }

    public long openConnectedBankPayoutModal(GovernmentVaultDtos.GovernmentIntegrationProfileDto profile) {
        Objects.requireNonNull(profile, "profile must not be null");
        if (!isSessionSuperAdmin()) {
            statusBannerLabel.setText("SUPER_ADMIN role required for Connected Banking payout staging.");
            return -1L;
        }
        GovernmentVaultDialog.ConnectedBankPayoutPanel panel =
            new GovernmentVaultDialog.ConnectedBankPayoutPanel(theme, profile);
        this.activeVaultDialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doStagePayout = () -> {
            BankingDtos.StageConnectedBankPayoutRequest req;
            try {
                req = panel.consumeAndBuildRequest();
            } catch (RuntimeException ex) {
                statusBannerLabel.setText("Connected payout validation: " + ex.getMessage());
                return;
            }
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                closeModalIfGeneration("government.vault", modalGenHolder[0]);
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().stageConnectedBankPayout(cid, profile.id(), req, UUID.randomUUID()),
                resp -> {
                    closeModalIfGeneration("government.vault", modalGenHolder[0]);
                    BankingDtos.ConnectedBankStagingDto staged = resp.body();
                    statusBannerLabel.setText(
                        "Staged Connected Bank Payout (" + (staged != null ? nonNull(staged.status()) : "STAGED")
                            + ") for " + req.beneficiaryName() + " \u20B9 " + req.amount()
                    );
                    reportsExplorerPanel.loadRouteFromServerIfConnected("AUDIT:GOV_INTEGRATIONS", null);
                },
                err -> statusBannerLabel.setText("Connected payout staging failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "government.vault", "en-GB", "government.stagePayoutInstruction", "Stage Payout", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.post-ledger", "super_admin", () -> !systemQuarantined, doStagePayout
            ),
            new ModalActionSpec(
                "government.vault", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("government.vault")
            )
        );
        modalGenHolder[0] = openModal(
            "government.vault",
            "Stage Connected Banking Payout Instruction [F9] — " + nonNull(profile.providerCode()),
            panel, specs, doStagePayout
        );
        return modalGenHolder[0];
    }

    // =========================================================================
    // Wave 8: Native .1800 Migration, 7-Step Spreadsheet Wizard, XML/JSONEx/Excel,
    //         Extensions/TDL/FEEL/DMN/ODBC, Admin/RBAC/ServiceKeys/Passkeys/OIDC/TOTP,
    //         Fiscal Period Locks & Alt+Y Company Data Ops Modals
    // =========================================================================

    private String resolveAuthenticatedPrincipalUuidOrNull() {
        if (sessionCoordinator == null) {
            return null;
        }
        String raw = sessionCoordinator.authenticatedPrincipalId().orElse(null);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim()).toString();
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public long openWave8StepUpAndRun(
        String action,
        String targetResourceRef,
        String summaryDescription,
        Consumer<String> onStepUpProof
    ) {
        Wave8AdminDataOpsDialogs.Wave8StepUpAuthPanel panel = new Wave8AdminDataOpsDialogs.Wave8StepUpAuthPanel(
            theme, action, targetResourceRef, summaryDescription
        );
        this.activeWave8DialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doVerify = () -> {
            Wave8AdminDataOpsDtos.Wave8StepUpRequest req;
            try {
                req = panel.consumeAndBuildRequest();
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            if (sessionCoordinator == null) {
                closeModalIfGeneration("government.stepUp", modalGenHolder[0]);
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().issueStepUpProof(req),
                resp -> {
                    Wave8AdminDataOpsDtos.Wave8StepUpResponse body = resp.body();
                    closeModalIfGeneration("government.stepUp", modalGenHolder[0]);
                    if (body == null || body.stepUpIntentId() == null) {
                        statusBannerLabel.setText("Step-Up verification returned no proof token.");
                        return;
                    }
                    reportsExplorerPanel.updateActiveStepUpExpiry(body.expiresAt());
                    statusBannerLabel.setText("Step-Up verified for " + action + " (5-min single-use proof)");
                    if (onStepUpProof != null) {
                        onStepUpProof.accept(body.stepUpIntentId().toString());
                    }
                },
                err -> statusBannerLabel.setText("Step-Up auth failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "government.stepUp", "en-GB", "stepUp.verify", "Verify Step-Up", 'v', 'V',
                KeyStroke.getKeyStroke("ctrl shift V"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.confirmed", "authenticated", () -> true, doVerify
            ),
            new ModalActionSpec(
                "government.stepUp", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("government.stepUp")
            )
        );
        modalGenHolder[0] = openModal(
            "government.stepUp",
            "Password Step-Up Verification (5-Min Proof) — " + action,
            panel, specs, doVerify
        );
        return modalGenHolder[0];
    }

    public long openStageLegacy1800Modal() {
        Wave8MigrationExchangeDialogs.StageLegacy1800Panel panel =
            new Wave8MigrationExchangeDialogs.StageLegacy1800Panel(theme);
        this.activeWave8DialogPanel = panel;
        final long[] stageModalGenHolder = new long[1];
        Runnable doStage = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null) {
                closeModalIfGeneration("migration.stage1800", stageModalGenHolder[0]);
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient api = sessionCoordinator.apiClient();
            try {
                var fut = panel.isZipUploadMode()
                    ? api.stageLegacy1800ZipUpload(
                        cid, panel.zipFileName(), panel.zipBytes(),
                        blankToNull(panel.labelField().getText()), UUID.randomUUID()
                    )
                    : api.stageLegacy1800Path(cid, panel.buildServerPathRequest(), UUID.randomUUID());
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, fut,
                    resp -> {
                        closeModalIfGeneration("migration.stage1800", stageModalGenHolder[0]);
                        if (resp != null && resp.body() != null) {
                            reportsExplorerPanel.setActiveMigrationProof(resp.body());
                            reportsExplorerPanel.loadMigrationProofAndRecords(resp.body().effectiveJobId());
                        }
                        reportsExplorerPanel.loadRouteFromServerIfConnected("EXCHANGE:LEGACY_1800", null);
                        statusBannerLabel.setText("Staged Legacy .1800 snapshot & loaded 6-metric proof");
                    },
                    err -> statusBannerLabel.setText("Stage .1800 failed: " + extractErrorMessage(err)),
                    null
                );
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
            }
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "migration.stage1800", "en-GB", "migration.stage1800", "Stage .1800", 's', 'S',
                KeyStroke.getKeyStroke("alt shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.import", "company.admin", () -> !systemQuarantined, doStage
            ),
            new ModalActionSpec(
                "migration.stage1800", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModalIfGeneration("migration.stage1800", stageModalGenHolder[0])
            )
        );
        stageModalGenHolder[0] = openModal(
            "migration.stage1800",
            "Stage Legacy .1800 Company Snapshot (Read-Only)",
            panel,
            specs,
            doStage
        );
        return stageModalGenHolder[0];
    }

    public long openGuidedSpreadsheetWizardModal() {
        final Wave8MigrationExchangeDialogs.GuidedSpreadsheetWizardPanel[] holder =
            new Wave8MigrationExchangeDialogs.GuidedSpreadsheetWizardPanel[1];
        Runnable onPrepare = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null || holder[0] == null) {
                return;
            }
            Wave8MigrationExchangeDtos.PrepareSpreadsheetBatchRequest req;
            try {
                req = holder[0].buildPrepareRequest();
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().prepareSpreadsheetBatch(cid, req, UUID.randomUUID()),
                resp -> {
                    if (resp != null && resp.body() != null) {
                        holder[0].applyBatchState(resp.body());
                        reportsExplorerPanel.setActiveSpreadsheetBatch(resp.body());
                    }
                    statusBannerLabel.setText("Prepared spreadsheet batch via /spreadsheet-imports/prepare");
                },
                err -> statusBannerLabel.setText("Prepare spreadsheet failed: " + extractErrorMessage(err)),
                null
            );
        };
        Runnable onRemap = () -> {
            UUID cid = epochGuard.activeCompanyId();
            Wave8MigrationExchangeDtos.SpreadsheetBatchDto batch = holder[0] != null ? holder[0].currentBatch() : null;
            if (sessionCoordinator == null || cid == null || batch == null || batch.id() == null) {
                statusBannerLabel.setText("Prepare a spreadsheet batch before remapping");
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().remapSpreadsheetBatch(
                    cid, batch.id(), holder[0].buildRemapRequest(), UUID.randomUUID()
                ),
                resp -> {
                    if (resp != null && resp.body() != null) {
                        holder[0].applyBatchState(resp.body());
                        reportsExplorerPanel.setActiveSpreadsheetBatch(resp.body());
                    }
                    statusBannerLabel.setText("Remapped spreadsheet sheet/header/columns & refreshed preview");
                },
                err -> statusBannerLabel.setText("Remap spreadsheet failed: " + extractErrorMessage(err)),
                null
            );
        };
        Runnable onSaveTemplate = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null || holder[0] == null) {
                return;
            }
            try {
                Wave8MigrationExchangeDtos.SaveSpreadsheetTemplateRequest req = holder[0].buildSaveTemplateRequest();
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().saveSpreadsheetTemplate(cid, req, UUID.randomUUID()),
                    resp -> statusBannerLabel.setText("Saved spreadsheet mapping template '" + req.name() + "'"),
                    err -> statusBannerLabel.setText("Save template failed: " + extractErrorMessage(err)),
                    null
                );
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
            }
        };
        Consumer<UUID> onDeleteTemplate = tid -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null || tid == null) {
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().deleteSpreadsheetTemplate(cid, tid),
                ignored -> statusBannerLabel.setText("Deleted spreadsheet mapping template"),
                err -> statusBannerLabel.setText("Delete template failed: " + extractErrorMessage(err)),
                null
            );
        };
        Runnable onErrCsv = () -> reportsExplorerPanel.triggerDownloadSelectedSpreadsheetCsv(false);
        Runnable onReconCsv = () -> reportsExplorerPanel.triggerDownloadSelectedSpreadsheetCsv(true);

        Wave8MigrationExchangeDialogs.GuidedSpreadsheetWizardPanel panel =
            new Wave8MigrationExchangeDialogs.GuidedSpreadsheetWizardPanel(
                theme,
                reportsExplorerPanel.cachedSpreadsheetTemplates(),
                reportsExplorerPanel.activeSpreadsheetBatch(),
                onPrepare, onRemap, onSaveTemplate, onDeleteTemplate, onErrCsv, onReconCsv
            );
        holder[0] = panel;
        this.activeWave8DialogPanel = panel;

        Runnable doExecute = () -> {
            UUID cid = epochGuard.activeCompanyId();
            Wave8MigrationExchangeDtos.SpreadsheetBatchDto batch = panel.currentBatch();
            if (sessionCoordinator == null || cid == null || batch == null || batch.id() == null) {
                statusBannerLabel.setText("Click Prepare (/prepare) first before executing batch");
                return;
            }
            Wave8MigrationExchangeDtos.ExecuteSpreadsheetBatchRequest req;
            try {
                req = panel.buildExecuteRequest(false);
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().executeSpreadsheetBatchTyped(cid, batch.id(), req, UUID.randomUUID()),
                resp -> {
                    if (resp != null && resp.body() != null) {
                        panel.applyBatchState(resp.body());
                        reportsExplorerPanel.setActiveSpreadsheetBatch(resp.body());
                    }
                    closeModal("spreadsheet.wizard");
                    reportsExplorerPanel.loadRouteFromServerIfConnected("EXCHANGE:SPREADSHEET", null);
                    statusBannerLabel.setText("Executed 7-Step Guided Spreadsheet Import batch");
                },
                err -> statusBannerLabel.setText("Execute spreadsheet batch failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "spreadsheet.wizard", "en-GB", "spreadsheet.prepare", "Prepare", 'u', 'U',
                KeyStroke.getKeyStroke("alt shift U"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.import", "voucher.create", () -> !systemQuarantined, onPrepare
            ),
            new ModalActionSpec(
                "spreadsheet.wizard", "en-GB", "spreadsheet.execute", "Execute", 'x', 'X',
                KeyStroke.getKeyStroke("ctrl shift E"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.post-ledger", "voucher.create", () -> !systemQuarantined, doExecute
            ),
            new ModalActionSpec(
                "spreadsheet.wizard", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("spreadsheet.wizard")
            )
        );
        return openModal("spreadsheet.wizard", "7-Step Guided Spreadsheet Importer (.xlsx / .ods / .csv)", panel, specs, doExecute);
    }

    public long openXmlJsonExModal(String initialDirection, String initialFormat, String initialScope) {
        LocalDate from = sessionCoordinator != null ? sessionCoordinator.activePeriodFrom() : activeReportFromDate;
        LocalDate to = sessionCoordinator != null ? sessionCoordinator.activePeriodTo() : activeReportToDate;
        Wave8MigrationExchangeDialogs.XmlJsonExExchangePanel panel =
            new Wave8MigrationExchangeDialogs.XmlJsonExExchangePanel(
                theme, initialDirection, initialFormat, initialScope, from, to
            );
        this.activeWave8DialogPanel = panel;
        Runnable doRun = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null) {
                closeModal("exchange.importExport");
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient api = sessionCoordinator.apiClient();
            String dir = panel.direction();
            String fmt = panel.format();
            try {
                if ("EXPORT".equals(dir)) {
                    if ("SAMPLE_EXCEL".equals(fmt)) {
                        DesktopApiClient.deliverOnEdtIfCurrent(
                            epochGuard, snap,
                            api.downloadSampleExcel(cid, panel.scope()),
                            bytes -> {
                                closeModal("exchange.importExport");
                                saveExportedBytesAndNotify("moneycraft-sample.xlsx", bytes, true, "Sample Excel");
                            },
                            err -> statusBannerLabel.setText("Sample Excel download failed: " + extractErrorMessage(err)),
                            null
                        );
                    } else if ("EXCEL".equals(fmt)) {
                        DesktopApiClient.deliverOnEdtIfCurrent(
                            epochGuard, snap,
                            api.exportExcel(cid, panel.buildExportRequest(), UUID.randomUUID()),
                            bytes -> {
                                closeModal("exchange.importExport");
                                saveExportedBytesAndNotify("moneycraft-export.xlsx", bytes, true, "Excel Workbook");
                            },
                            err -> statusBannerLabel.setText("Excel export failed: " + extractErrorMessage(err)),
                            null
                        );
                    } else if ("JSONEX".equals(fmt)) {
                        DesktopApiClient.deliverOnEdtIfCurrent(
                            epochGuard, snap,
                            api.exportJsonExTyped(cid, panel.buildExportRequest(), UUID.randomUUID()),
                            resp -> {
                                closeModal("exchange.importExport");
                                Wave8MigrationExchangeDtos.JsonExExportResponseDto dto = resp.body();
                                String content = dto != null && dto.content() != null ? dto.content() : "{}";
                                String fname = dto != null && dto.fileName() != null ? dto.fileName() : "moneycraft-jsonex.json";
                                saveExportedBytesAndNotify(fname, content.getBytes(StandardCharsets.UTF_8), false, "JSONEx");
                                reportsExplorerPanel.setLastExchangeSummary("Exported JSONEx (" + (dto != null ? dto.recordCount() : 0) + " records)");
                            },
                            err -> statusBannerLabel.setText("JSONEx export failed: " + extractErrorMessage(err)),
                            null
                        );
                    } else {
                        DesktopApiClient.deliverOnEdtIfCurrent(
                            epochGuard, snap,
                            api.exportXml(cid, panel.buildExportRequest(), UUID.randomUUID()),
                            resp -> {
                                closeModal("exchange.importExport");
                                Wave8MigrationExchangeDtos.ExportDataResultDto dto = resp.body();
                                String xml = dto != null ? dto.effectivePayload() : "";
                                String fname = dto != null && dto.fileName() != null ? dto.fileName() : "moneycraft-export.xml";
                                saveExportedBytesAndNotify(fname, xml.getBytes(StandardCharsets.UTF_8), false, "Canonical XML");
                                reportsExplorerPanel.setLastExchangeSummary("Exported Canonical XML (" + (dto != null ? dto.recordCount() : 0) + " records)");
                            },
                            err -> statusBannerLabel.setText("XML export failed: " + extractErrorMessage(err)),
                            null
                        );
                    }
                } else {
                    Wave8MigrationExchangeDtos.ImportDataRequest req = panel.buildImportRequest();
                    var fut = "JSONEX".equals(fmt)
                        ? api.importJsonExTyped(cid, req, UUID.randomUUID())
                        : ("EXCEL".equals(fmt)
                            ? api.importExcel(cid, req, UUID.randomUUID())
                            : api.importXml(cid, req, UUID.randomUUID()));
                    DesktopApiClient.deliverOnEdtIfCurrent(
                        epochGuard, snap, fut,
                        resp -> {
                            closeModal("exchange.importExport");
                            Wave8MigrationExchangeDtos.ImportDataResultDto res = resp.body();
                            String msg = res != null
                                ? "Imported " + fmt + ": Ledgers=" + res.ledgersImported()
                                    + ", Vouchers=" + res.vouchersImported() + ", Exceptions=" + res.exceptionsRecorded()
                                : "Import completed";
                            reportsExplorerPanel.setLastExchangeSummary(msg);
                            statusBannerLabel.setText(msg);
                            reportsExplorerPanel.loadRouteFromServerIfConnected("EXCHANGE:EXCEPTIONS", null);
                        },
                        err -> statusBannerLabel.setText("Import " + fmt + " failed: " + extractErrorMessage(err)),
                        null
                    );
                }
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
            }
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "exchange.importExport", "en-GB", "exchange.exportXmlJson", "Run Exchange", 'e', 'E',
                KeyStroke.getKeyStroke("ctrl shift E"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.export", "authenticated", () -> !systemQuarantined || "EXPORT".equals(panel.direction()), doRun
            ),
            new ModalActionSpec(
                "exchange.importExport", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("exchange.importExport")
            )
        );
        return openModal("exchange.importExport", "Canonical XML <ENVELOPE>, JSONEx v1 & Excel Exchange", panel, specs, doRun);
    }

    public long openResolveExceptionModal(Wave8MigrationExchangeDtos.ImportExceptionItemDto exItem) {
        Wave8MigrationExchangeDialogs.ResolveExceptionPanel panel =
            new Wave8MigrationExchangeDialogs.ResolveExceptionPanel(theme, exItem);
        this.activeWave8DialogPanel = panel;
        Runnable doResolve = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null) {
                closeModal("exchange.importExport");
                return;
            }
            try {
                Wave8MigrationExchangeDtos.ResolveImportExceptionRequest req = panel.buildRequest();
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().resolveImportException(
                        cid, exItem.exceptionId(), req, UUID.randomUUID()
                    ),
                    resp -> {
                        closeModal("exchange.importExport");
                        statusBannerLabel.setText("Resolved import exception " + exItem.exceptionId());
                        reportsExplorerPanel.loadRouteFromServerIfConnected("EXCHANGE:EXCEPTIONS", null);
                    },
                    err -> statusBannerLabel.setText("Resolve exception failed: " + extractErrorMessage(err)),
                    null
                );
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
            }
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "exchange.importExport", "en-GB", "exchange.resolveException", "Resolve", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift R"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.post-ledger", "voucher.create", () -> !systemQuarantined, doResolve
            ),
            new ModalActionSpec(
                "exchange.importExport", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("exchange.importExport")
            )
        );
        return openModal("exchange.importExport", "Resolve Import Exception — " + nonNull(exItem.exceptionId()), panel, specs, doResolve);
    }

    public long openCreateSyncRuleModal() {
        Wave8MigrationExchangeDialogs.CreateSyncRulePanel panel =
            new Wave8MigrationExchangeDialogs.CreateSyncRulePanel(theme);
        this.activeWave8DialogPanel = panel;
        Runnable doSave = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null) {
                closeModal("exchange.importExport");
                return;
            }
            try {
                Wave8MigrationExchangeDtos.SyncRuleRequest req = panel.buildRequest(cid);
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().createSyncRule(cid, req, UUID.randomUUID()),
                    resp -> {
                        closeModal("exchange.importExport");
                        statusBannerLabel.setText("Created sync rule '" + req.ruleName() + "'");
                        reportsExplorerPanel.loadRouteFromServerIfConnected("EXCHANGE:SYNC_RULES", null);
                    },
                    err -> statusBannerLabel.setText("Create sync rule failed: " + extractErrorMessage(err)),
                    null
                );
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
            }
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "exchange.importExport", "en-GB", "exchange.resolveException", "Save Rule", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "company.admin", () -> !systemQuarantined, doSave
            ),
            new ModalActionSpec(
                "exchange.importExport", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("exchange.importExport")
            )
        );
        return openModal("exchange.importExport", "Create Branch Synchronization Rule", panel, specs, doSave);
    }

    public long openCustomFieldModal(Wave8MigrationExchangeDtos.CustomFieldDefDto existing) {
        Wave8ExtensionWorkbenchDialogs.CustomFieldEditorPanel panel =
            new Wave8ExtensionWorkbenchDialogs.CustomFieldEditorPanel(theme, existing);
        this.activeWave8DialogPanel = panel;
        Runnable doSave = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null) {
                closeModal("extension.workbench");
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            try {
                var fut = existing == null
                    ? sessionCoordinator.apiClient().createCustomField(cid, panel.buildCreateRequest(), UUID.randomUUID())
                    : sessionCoordinator.apiClient().updateCustomField(
                        cid, existing.id(), panel.buildUpdateRequest(), existing.resolvedIfMatchEtag(), UUID.randomUUID()
                    );
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap, fut,
                    resp -> {
                        closeModal("extension.workbench");
                        statusBannerLabel.setText(existing == null ? "Created custom field" : "Updated custom field");
                        reportsExplorerPanel.loadExtensionTabFromServer();
                    },
                    err -> statusBannerLabel.setText("Save custom field failed: " + extractErrorMessage(err)),
                    null
                );
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
            }
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "extension.workbench", "en-GB", "extension.createField", "Save Field", 'f', 'F',
                KeyStroke.getKeyStroke("alt shift F"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "company.admin", () -> !systemQuarantined, doSave
            ),
            new ModalActionSpec(
                "extension.workbench", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("extension.workbench")
            )
        );
        return openModal(
            "extension.workbench",
            existing == null ? "Create Custom Field Definition" : "Edit Custom Field — " + nonNull(existing.fieldCode()),
            panel, specs, doSave
        );
    }

    public long openExtensionPackageModal() {
        Wave8ExtensionWorkbenchDialogs.ExtensionPackageEditorPanel panel =
            new Wave8ExtensionWorkbenchDialogs.ExtensionPackageEditorPanel(theme);
        this.activeWave8DialogPanel = panel;
        Runnable doSave = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null) {
                closeModal("extension.workbench");
                return;
            }
            try {
                Wave8MigrationExchangeDtos.CreateExtensionPackageRequest req = panel.buildRequest();
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().createExtensionPackage(cid, req, UUID.randomUUID()),
                    resp -> {
                        closeModal("extension.workbench");
                        statusBannerLabel.setText("Created MC-EXTENSION-PACKAGE-1 draft '" + req.displayName() + "'");
                        reportsExplorerPanel.loadExtensionTabFromServer();
                    },
                    err -> statusBannerLabel.setText("Create extension package failed: " + extractErrorMessage(err)),
                    null
                );
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
            }
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "extension.workbench", "en-GB", "extension.createPackage", "Create Package", 'n', 'N',
                KeyStroke.getKeyStroke("alt shift N"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "company.admin", () -> !systemQuarantined, doSave
            ),
            new ModalActionSpec(
                "extension.workbench", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("extension.workbench")
            )
        );
        return openModal("extension.workbench", "Create / Upload MC-EXTENSION-PACKAGE-1", panel, specs, doSave);
    }

    public long openFeelDmnSandboxModal() {
        Wave8ExtensionWorkbenchDialogs.FeelDmnSandboxPanel panel =
            new Wave8ExtensionWorkbenchDialogs.FeelDmnSandboxPanel(theme);
        this.activeWave8DialogPanel = panel;
        Runnable doEval = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null) {
                return;
            }
            try {
                Wave8MigrationExchangeDtos.EvaluatePreviewRequest req = panel.buildRequest();
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().evaluateExtensionPreviewTyped(cid, req, UUID.randomUUID()),
                    resp -> {
                        if (resp != null && resp.body() != null) {
                            panel.showEvaluationResult(resp.body());
                            reportsExplorerPanel.setLastFeelDmnResponse(resp.body());
                            statusBannerLabel.setText(
                                "FEEL/DMN evaluated: " + nonNull(resp.body().resultValue())
                                    + " (" + nonNull(resp.body().outcome()) + ")"
                            );
                        }
                    },
                    err -> statusBannerLabel.setText("FEEL/DMN evaluation failed: " + extractErrorMessage(err)),
                    null
                );
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
            }
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "extension.workbench", "en-GB", "extension.evaluateFeelDmn", "Evaluate", 'v', 'V',
                KeyStroke.getKeyStroke("alt shift V"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.search", "report.read", () -> true, doEval
            ),
            new ModalActionSpec(
                "extension.workbench", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("extension.workbench")
            )
        );
        return openModal("extension.workbench", "Pure-BigDecimal FEEL & Multi-Row DMN Sandbox", panel, specs, doEval);
    }

    public long openAnalyzeTdlModal() {
        Wave8ExtensionWorkbenchDialogs.TdlStaticImporterPanel panel =
            new Wave8ExtensionWorkbenchDialogs.TdlStaticImporterPanel(theme);
        this.activeWave8DialogPanel = panel;
        Runnable doAnalyze = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null) {
                closeModal("extension.tdlImport");
                return;
            }
            try {
                Wave8MigrationExchangeDtos.ImportTdlProjectRequest req = panel.buildRequest();
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().analyzeTdlImport(cid, req, UUID.randomUUID()),
                    resp -> {
                        closeModal("extension.tdlImport");
                        if (resp != null && resp.body() != null) {
                            reportsExplorerPanel.setActiveTdlProject(resp.body());
                        }
                        reportsExplorerPanel.loadExtensionTabFromServer();
                        statusBannerLabel.setText("Analyzed static .tdl -> generated 5-Disposition Parity Matrix");
                    },
                    err -> statusBannerLabel.setText("Static .tdl analysis failed: " + extractErrorMessage(err)),
                    null
                );
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
            }
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "extension.tdlImport", "en-GB", "extension.importTdl", "Analyze .tdl", 't', 'T',
                KeyStroke.getKeyStroke("alt shift T"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.import", "company.admin", () -> !systemQuarantined, doAnalyze
            ),
            new ModalActionSpec(
                "extension.tdlImport", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("extension.tdlImport")
            )
        );
        return openModal("extension.tdlImport", "Static .tdl Importer & 5-Disposition Parity Matrix", panel, specs, doAnalyze);
    }

    public long openOdbcQueryModal() {
        LocalDate from = sessionCoordinator != null ? sessionCoordinator.activePeriodFrom() : activeReportFromDate;
        LocalDate to = sessionCoordinator != null ? sessionCoordinator.activePeriodTo() : activeReportToDate;
        Wave8ExtensionWorkbenchDialogs.OdbcProjectionQueryPanel panel =
            new Wave8ExtensionWorkbenchDialogs.OdbcProjectionQueryPanel(theme, from, to);
        this.activeWave8DialogPanel = panel;
        Runnable doQuery = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null) {
                closeModal("extension.workbench");
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().runOdbcProjectionQuery(cid, panel.buildRequest(), UUID.randomUUID()),
                resp -> {
                    closeModal("extension.workbench");
                    if (resp != null && resp.body() != null) {
                        reportsExplorerPanel.setLastOdbcResponse(resp.body());
                        statusBannerLabel.setText(
                            "ODBC projection '" + resp.body().projection() + "' returned " + resp.body().rowCount() + " rows"
                        );
                    }
                },
                err -> statusBannerLabel.setText("ODBC projection query failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "extension.workbench", "en-GB", "extension.evaluateFeelDmn", "Run Query", 'v', 'V',
                KeyStroke.getKeyStroke("alt shift V"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.search", "report.read", () -> true, doQuery
            ),
            new ModalActionSpec(
                "extension.workbench", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("extension.workbench")
            )
        );
        return openModal("extension.workbench", "Read-Only ODBC Projection Query Runner", panel, specs, doQuery);
    }

    public long openCreatePrincipalModal() {
        Wave8AdminDataOpsDialogs.CreatePrincipalPanel panel = new Wave8AdminDataOpsDialogs.CreatePrincipalPanel(theme);
        this.activeWave8DialogPanel = panel;
        Runnable doCreate = () -> {
            if (sessionCoordinator == null) {
                closeModal("admin.principals");
                return;
            }
            Wave8AdminDataOpsDtos.CreatePrincipalRequest req;
            try {
                req = panel.consumeAndBuildRequest();
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().createAdminPrincipal(req, UUID.randomUUID()),
                resp -> {
                    closeModal("admin.principals");
                    statusBannerLabel.setText("Created operator principal '" + req.username() + "'");
                    reportsExplorerPanel.loadAdminConsoleFromServer();
                },
                err -> statusBannerLabel.setText("Create principal failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "admin.principals", "en-GB", "admin.createPrincipal", "Create", 'n', 'N',
                KeyStroke.getKeyStroke("alt shift N"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "admin.owner", () -> !systemQuarantined, doCreate
            ),
            new ModalActionSpec(
                "admin.principals", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("admin.principals")
            )
        );
        return openModal("admin.principals", "Create Operator Principal (Protected Authority DB)", panel, specs, doCreate);
    }

    public long openPrincipalStatusOrResetModal(
        Wave8AdminDataOpsDtos.AdminPrincipalRecordDto target,
        boolean resetPasswordMode
    ) {
        Wave8AdminDataOpsDialogs.PrincipalStatusAndResetPanel panel =
            new Wave8AdminDataOpsDialogs.PrincipalStatusAndResetPanel(theme, target, resetPasswordMode);
        this.activeWave8DialogPanel = panel;
        Runnable doApply = () -> {
            if (sessionCoordinator == null || target == null) {
                closeModal("admin.principals");
                return;
            }
            try {
                if (resetPasswordMode) {
                    Wave8AdminDataOpsDtos.ResetPrincipalPasswordRequest req = panel.consumeAndBuildResetRequest();
                    closeModal("admin.principals");
                    String targetPrincipalUuid = target.id() != null ? target.id().toString() : null;
                    openWave8StepUpAndRun(
                        "PRINCIPAL_PASSWORD_RESET",
                        targetPrincipalUuid,
                        "Reset password for " + target.username(),
                        stepUpProof -> {
                            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                            DesktopApiClient.deliverOnEdtIfCurrent(
                                epochGuard, snap,
                                sessionCoordinator.apiClient().resetPrincipalPassword(
                                    target.username(), req, stepUpProof, UUID.randomUUID()
                                ),
                                resp -> {
                                    statusBannerLabel.setText("Reset password & revoked sessions for " + target.username());
                                    reportsExplorerPanel.loadAdminConsoleFromServer();
                                },
                                err -> statusBannerLabel.setText("Reset password failed: " + extractErrorMessage(err)),
                                null
                            );
                        }
                    );
                } else {
                    Wave8AdminDataOpsDtos.UpdatePrincipalStatusRequest req = panel.buildStatusRequest();
                    closeModal("admin.principals");
                    boolean needsStepUp = !"ENABLED".equalsIgnoreCase(req.status());
                    Consumer<String> exec = proof -> {
                        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                        DesktopApiClient.deliverOnEdtIfCurrent(
                            epochGuard, snap,
                            sessionCoordinator.apiClient().updatePrincipalStatus(
                                target.username(), req, proof, UUID.randomUUID()
                            ),
                            resp -> {
                                statusBannerLabel.setText("Updated principal " + target.username() + " -> " + req.status());
                                reportsExplorerPanel.loadAdminConsoleFromServer();
                            },
                            err -> statusBannerLabel.setText("Status update failed: " + extractErrorMessage(err)),
                            null
                        );
                    };
                    if (needsStepUp) {
                        String targetPrincipalUuid = target.id() != null ? target.id().toString() : null;
                        openWave8StepUpAndRun("PRINCIPAL_SUSPEND", targetPrincipalUuid,
                            "Set status " + req.status() + " for " + target.username(), exec);
                    } else {
                        exec.accept(null);
                    }
                }
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
            }
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "admin.principals", "en-GB", "admin.manageGrants", resetPasswordMode ? "Reset & Step-Up" : "Apply Status", 'g', 'G',
                KeyStroke.getKeyStroke("alt shift G"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "admin.owner", () -> !systemQuarantined, doApply
            ),
            new ModalActionSpec(
                "admin.principals", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("admin.principals")
            )
        );
        return openModal(
            "admin.principals",
            (resetPasswordMode ? "Reset Principal Password" : "Update Principal Status") + " — " + target.username(),
            panel, specs, doApply
        );
    }

    public long openPrincipalGrantsModal(Wave8AdminDataOpsDtos.AdminPrincipalRecordDto target) {
        UUID cid = epochGuard.activeCompanyId();
        Wave8AdminDataOpsDialogs.ManagePrincipalGrantsPanel panel =
            new Wave8AdminDataOpsDialogs.ManagePrincipalGrantsPanel(theme, target, cid);
        this.activeWave8DialogPanel = panel;
        Runnable doSaveGrant = () -> {
            if (sessionCoordinator == null || cid == null || target == null) {
                closeModal("admin.principals");
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient api = sessionCoordinator.apiClient();
            Wave8AdminDataOpsDtos.AssignCompanyGrantRequest req = panel.buildGrantRequest(cid);
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                api.upsertPrincipalGrant(target.username(), req, UUID.randomUUID()),
                resp -> {
                    if (panel.superAdminCheck().isSelected() != target.superAdmin() && target.id() != null) {
                        var saFut = panel.superAdminCheck().isSelected()
                            ? api.designateSuperAdmin(target.id(), panel.reasonText(), UUID.randomUUID())
                            : api.revokeSuperAdmin(target.id(), panel.reasonText(), UUID.randomUUID());
                        DesktopApiClient.deliverOnEdtIfCurrent(
                            epochGuard, snap, saFut,
                            saResp -> reportsExplorerPanel.loadAdminConsoleFromServer(),
                            err -> statusBannerLabel.setText("SUPER_ADMIN update failed: " + extractErrorMessage(err)),
                            null
                        );
                    }
                    closeModal("admin.principals");
                    statusBannerLabel.setText("Assigned " + req.roleCode() + " grant to " + target.username());
                    reportsExplorerPanel.loadAdminConsoleFromServer();
                },
                err -> statusBannerLabel.setText("Assign RBAC grant failed: " + extractErrorMessage(err)),
                null
            );
        };
        Runnable doRevokeGrant = () -> {
            if (sessionCoordinator == null || cid == null || target == null) {
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().revokePrincipalGrant(target.username(), cid),
                ignored -> {
                    closeModal("admin.principals");
                    statusBannerLabel.setText("Revoked company RBAC grant for " + target.username());
                    reportsExplorerPanel.loadAdminConsoleFromServer();
                },
                err -> statusBannerLabel.setText("Revoke RBAC grant failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "admin.principals", "en-GB", "admin.manageGrants", "Assign Grant", 'g', 'G',
                KeyStroke.getKeyStroke("alt shift G"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "admin.owner", () -> !systemQuarantined, doSaveGrant
            ),
            new ModalActionSpec(
                "admin.principals", "en-GB", "editor.discard", "Revoke Grant", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift R"), StateTokenRole.ACTION_DANGER,
                "mc.icon.delete", "admin.owner", () -> !systemQuarantined, doRevokeGrant
            ),
            new ModalActionSpec(
                "admin.principals", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("admin.principals")
            )
        );
        return openModal("admin.principals", "Company RBAC Grants & SUPER_ADMIN — " + target.username(), panel, specs, doSaveGrant);
    }

    public long openIssueServiceKeyModal() {
        Wave8AdminDataOpsDialogs.IssueServiceKeyPanel panel = new Wave8AdminDataOpsDialogs.IssueServiceKeyPanel(theme);
        this.activeWave8DialogPanel = panel;
        Runnable doIssue = () -> {
            if (sessionCoordinator == null) {
                closeModal("admin.serviceKeys");
                return;
            }
            Wave8AdminDataOpsDtos.CreateServiceKeyRequest req;
            try {
                req = panel.buildRequest(epochGuard.activeCompanyId());
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            closeModal("admin.serviceKeys");
            openWave8StepUpAndRun("SERVICE_KEY_ISSUE", req.label(), "Issue Scoped Service API Key", stepUpProof -> {
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().issueServiceKey(req, stepUpProof, UUID.randomUUID()),
                    resp -> {
                        if (resp != null && resp.body() != null) {
                            openOneTimeServiceKeyRevealModal(resp.body());
                        }
                        reportsExplorerPanel.loadAdminConsoleFromServer();
                    },
                    err -> statusBannerLabel.setText("Issue service key failed: " + extractErrorMessage(err)),
                    null
                );
            });
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "admin.serviceKeys", "en-GB", "admin.issueServiceKey", "Issue & Step-Up", 'k', 'K',
                KeyStroke.getKeyStroke("alt shift K"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "admin.owner", () -> !systemQuarantined, doIssue
            ),
            new ModalActionSpec(
                "admin.serviceKeys", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("admin.serviceKeys")
            )
        );
        return openModal("admin.serviceKeys", "Issue Scoped Service API Key (Step-Up Guarded)", panel, specs, doIssue);
    }

    public long openOneTimeServiceKeyRevealModal(Wave8AdminDataOpsDtos.CreatedServiceKeyResponse created) {
        Wave8AdminDataOpsDialogs.OneTimeSecretRevealPanel panel =
            new Wave8AdminDataOpsDialogs.OneTimeSecretRevealPanel(theme, created);
        this.activeWave8DialogPanel = panel;
        Runnable doClose = () -> {
            panel.clearSecretDisplay();
            closeModal("admin.serviceKeys");
            statusBannerLabel.setText("Service API Key issued — plaintext cleared from display (masked in directory)");
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "admin.serviceKeys", "en-GB", "editor.close", "I Copied Key — Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.confirmed", "authenticated", () -> true, doClose
            )
        );
        return openModal("admin.serviceKeys", "One-Time Service API Key Reveal (Shown Once)", panel, specs, doClose);
    }

    public void triggerRevokeServiceKeyWithStepUp(Wave8AdminDataOpsDtos.ServiceKeySummaryDto key) {
        if (sessionCoordinator == null || key == null) {
            return;
        }
        openWave8StepUpAndRun(
            "SERVICE_KEY_REVOKE",
            key.keyId().toString(),
            "Revoke Service Key " + key.effectiveMaskedPrefix(),
            stepUpProof -> {
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().revokeServiceKey(key.keyId(), stepUpProof, UUID.randomUUID()),
                    resp -> {
                        statusBannerLabel.setText("Revoked Service API Key " + key.effectiveMaskedPrefix());
                        reportsExplorerPanel.loadAdminConsoleFromServer();
                    },
                    err -> statusBannerLabel.setText("Revoke service key failed: " + extractErrorMessage(err)),
                    null
                );
            }
        );
    }

    public long openTotpMfaModal() {
        final Wave8AdminDataOpsDialogs.TotpMfaPanel[] holder = new Wave8AdminDataOpsDialogs.TotpMfaPanel[1];
        Runnable onEnroll = () -> {
            if (sessionCoordinator == null || holder[0] == null) {
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().enrollTotp(holder[0].labelText(), UUID.randomUUID()),
                resp -> {
                    if (resp != null && resp.body() != null) {
                        holder[0].applyEnrollment(resp.body());
                        statusBannerLabel.setText("Enrolled TOTP MFA — verify 6-digit code to activate");
                    }
                },
                err -> statusBannerLabel.setText("TOTP enroll failed: " + extractErrorMessage(err)),
                null
            );
        };
        Runnable onVerify = () -> {
            if (sessionCoordinator == null || holder[0] == null) {
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().verifyTotp(
                    holder[0].pendingFactorId(), holder[0].totpCodeText(), UUID.randomUUID()
                ),
                resp -> {
                    statusBannerLabel.setText("Verified and activated TOTP MFA");
                    reportsExplorerPanel.loadAdminConsoleFromServer();
                },
                err -> statusBannerLabel.setText("TOTP verify failed: " + extractErrorMessage(err)),
                null
            );
        };
        Runnable onDisable = () -> {
            if (sessionCoordinator == null) {
                return;
            }
            closeModal("admin.serviceKeys");
            String actorUuidRef = resolveAuthenticatedPrincipalUuidOrNull();
            openWave8StepUpAndRun("TOTP_DISABLE", actorUuidRef, "Disable TOTP MFA", stepUpProof -> {
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().disableTotp(null, stepUpProof, UUID.randomUUID()),
                    ignored -> {
                        statusBannerLabel.setText("Disabled TOTP MFA factor");
                        reportsExplorerPanel.loadAdminConsoleFromServer();
                    },
                    err -> statusBannerLabel.setText("Disable TOTP failed: " + extractErrorMessage(err)),
                    null
                );
            });
        };
        Wave8AdminDataOpsDialogs.TotpMfaPanel panel = new Wave8AdminDataOpsDialogs.TotpMfaPanel(
            theme, reportsExplorerPanel.cachedTotpStatus(), onEnroll, onVerify, onDisable
        );
        holder[0] = panel;
        this.activeWave8DialogPanel = panel;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "admin.serviceKeys", "en-GB", "admin.managePasskeys", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("admin.serviceKeys")
            )
        );
        return openModal("admin.serviceKeys", "TOTP MFA Management (Tink AEAD)", panel, specs);
    }

    public long openLockPeriodModal(Wave8AdminDataOpsDtos.AccountingPeriodDto period) {
        Wave8AdminDataOpsDialogs.PeriodLockActionPanel panel = new Wave8AdminDataOpsDialogs.PeriodLockActionPanel(
            theme, period.effectiveCode() + " (" + nonNull(period.name()) + ")",
            period.state(), period.resolvedIfMatchEtag(), false
        );
        this.activeWave8DialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doLock = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null) {
                closeModalIfGeneration("admin.periodLocks", modalGenHolder[0]);
                return;
            }
            Wave8AdminDataOpsDtos.PatchPeriodStateRequest req;
            try {
                req = panel.buildPeriodRequest();
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().lockFiscalPeriod(
                    cid, period.id(), req, panel.ifMatchEtag(), UUID.randomUUID()
                ),
                resp -> {
                    closeModalIfGeneration("admin.periodLocks", modalGenHolder[0]);
                    statusBannerLabel.setText("Period " + period.effectiveCode() + " transitioned -> " + req.state());
                    reportsExplorerPanel.loadRouteFromServerIfConnected("ADMIN:PERIOD_LOCKS", null);
                },
                err -> statusBannerLabel.setText("Period lock failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "admin.periodLocks", "en-GB", "admin.lockPeriod", "Apply Lock", 'l', 'L',
                KeyStroke.getKeyStroke("alt shift L"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "company.admin", () -> !systemQuarantined, doLock
            ),
            new ModalActionSpec(
                "admin.periodLocks", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("admin.periodLocks")
            )
        );
        modalGenHolder[0] = openModal(
            "admin.periodLocks", "Lock / Soft-Lock / Reopen Period — " + period.effectiveCode(), panel, specs, doLock
        );
        return modalGenHolder[0];
    }

    public long openLockFiscalYearModal(Wave8AdminDataOpsDtos.FiscalYearLockDto fy) {
        Wave8AdminDataOpsDialogs.PeriodLockActionPanel panel = new Wave8AdminDataOpsDialogs.PeriodLockActionPanel(
            theme, nonNull(fy.displayLabel()) + " [" + nonNull(fy.code()) + "]",
            fy.closed() ? "CLOSED" : fy.state(), fy.resolvedIfMatchEtag(), true
        );
        this.activeWave8DialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doLock = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null) {
                closeModalIfGeneration("admin.periodLocks", modalGenHolder[0]);
                return;
            }
            Wave8AdminDataOpsDtos.LockFiscalYearRequest req;
            try {
                req = panel.buildFiscalYearRequest();
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().lockFiscalYear(
                    cid, fy.effectiveId(), req, panel.ifMatchEtag(), UUID.randomUUID()
                ),
                resp -> {
                    closeModalIfGeneration("admin.periodLocks", modalGenHolder[0]);
                    statusBannerLabel.setText("Fiscal Year " + nonNull(fy.code()) + " -> " + req.state());
                    reportsExplorerPanel.loadRouteFromServerIfConnected("ADMIN:PERIOD_LOCKS", null);
                },
                err -> statusBannerLabel.setText("Fiscal Year lock failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "admin.periodLocks", "en-GB", "admin.lockPeriod", "Apply FY Lock", 'l', 'L',
                KeyStroke.getKeyStroke("alt shift L"), StateTokenRole.ACTION_DANGER,
                "mc.icon.save-document", "company.admin", () -> !systemQuarantined, doLock
            ),
            new ModalActionSpec(
                "admin.periodLocks", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("admin.periodLocks")
            )
        );
        modalGenHolder[0] = openModal(
            "admin.periodLocks", "Lock / Reopen Fiscal Year — " + nonNull(fy.code()), panel, specs, doLock
        );
        return modalGenHolder[0];
    }

    public long openCompanyBackupModal() {
        Wave8AdminDataOpsDialogs.CompanyBackupPanel panel = new Wave8AdminDataOpsDialogs.CompanyBackupPanel(theme);
        this.activeWave8DialogPanel = panel;
        final long[] modalGenHolder = new long[1];
        Runnable doBackup = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null) {
                closeModalIfGeneration("data.backupRestore", modalGenHolder[0]);
                return;
            }
            Wave8AdminDataOpsDtos.CreateBackupRequest req;
            try {
                req = panel.consumeAndBuildRequest();
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().createCompanyBackup(cid, req, UUID.randomUUID()),
                resp -> {
                    closeModalIfGeneration("data.backupRestore", modalGenHolder[0]);
                    statusBannerLabel.setText("Created verified company backup snapshot '" + req.label() + "'");
                    reportsExplorerPanel.loadRouteFromServerIfConnected("DATA:BACKUP", null);
                },
                err -> statusBannerLabel.setText("Create company backup failed: " + extractErrorMessage(err)),
                null
            );
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "data.backupRestore", "en-GB", "data.backup", "Create Backup", 'b', 'B',
                KeyStroke.getKeyStroke("alt shift B"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "company.admin", () -> !systemQuarantined, doBackup
            ),
            new ModalActionSpec(
                "data.backupRestore", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("data.backupRestore")
            )
        );
        modalGenHolder[0] = openModal(
            "data.backupRestore", "Create Air-Gapped Company Backup (.mcbak.zip)", panel, specs, doBackup
        );
        return modalGenHolder[0];
    }

    public long openCompanyRestoreModal(Wave8AdminDataOpsDtos.BackupSnapshotDto selectedBackup) {
        Wave8AdminDataOpsDialogs.CompanyRestorePanel panel =
            new Wave8AdminDataOpsDialogs.CompanyRestorePanel(theme, selectedBackup);
        this.activeWave8DialogPanel = panel;
        Runnable doRestore = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null) {
                closeModal("data.backupRestore");
                return;
            }
            Wave8AdminDataOpsDtos.RestoreCompanyRequest req;
            try {
                req = panel.consumeAndBuildRequest();
            } catch (IllegalArgumentException ex) {
                statusBannerLabel.setText(ex.getMessage());
                return;
            }
            closeModal("data.backupRestore");
            openWave8StepUpAndRun("DATA_RESTORE", cid.toString(), "Restore Company (" + req.mode() + ")", stepUpProof -> {
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().restoreCompanyBackup(cid, req, stepUpProof, UUID.randomUUID()),
                    resp -> {
                        if (resp != null && resp.body() != null) {
                            reportsExplorerPanel.setLastRestoreResult(resp.body());
                            statusBannerLabel.setText(
                                "Restored company '" + nonNull(resp.body().restoredCompanyCode())
                                    + "' (TB Diff \u20B9 " + Wave8WorkbenchRenderer.fmt(resp.body().trialBalanceDifference()) + ")"
                            );
                        }
                        reportsExplorerPanel.loadRouteFromServerIfConnected("DATA:BACKUP", null);
                    },
                    err -> statusBannerLabel.setText("Restore company failed: " + extractErrorMessage(err)),
                    null
                );
            });
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "data.backupRestore", "en-GB", "data.restore", "Restore & Step-Up", 'r', 'R',
                KeyStroke.getKeyStroke("alt shift R"), StateTokenRole.ACTION_DANGER,
                "mc.icon.import", "company.admin", () -> !systemQuarantined, doRestore
            ),
            new ModalActionSpec(
                "data.backupRestore", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("data.backupRestore")
            )
        );
        return openModal("data.backupRestore", "Restore Company Backup (Checksum + Step-Up Guarded)", panel, specs, doRestore);
    }

    public long openSplitFiscalYearModal() {
        final Wave8AdminDataOpsDialogs.SplitFiscalYearPanel[] holder =
            new Wave8AdminDataOpsDialogs.SplitFiscalYearPanel[1];
        Runnable onPreview = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null || holder[0] == null) {
                return;
            }
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                sessionCoordinator.apiClient().previewSplitFiscalYear(
                    cid, holder[0].buildPreviewRequest(), UUID.randomUUID()
                ),
                resp -> {
                    if (resp != null && resp.body() != null) {
                        holder[0].applyPreviewResult(resp.body());
                        reportsExplorerPanel.setLastSplitPreview(resp.body());
                        statusBannerLabel.setText("Split Financial Year preview ready (Var \u20B9 "
                            + Wave8WorkbenchRenderer.fmt(resp.body().varianceAmount()) + ")");
                    }
                },
                err -> statusBannerLabel.setText("Split preview failed: " + extractErrorMessage(err)),
                null
            );
        };
        Wave8AdminDataOpsDialogs.SplitFiscalYearPanel panel =
            new Wave8AdminDataOpsDialogs.SplitFiscalYearPanel(theme, onPreview);
        holder[0] = panel;
        this.activeWave8DialogPanel = panel;
        Runnable doExecute = () -> {
            UUID cid = epochGuard.activeCompanyId();
            if (sessionCoordinator == null || cid == null) {
                closeModal("data.splitVerifyRepair");
                return;
            }
            Wave8AdminDataOpsDtos.SplitExecuteRequest req = panel.buildExecuteRequest();
            closeModal("data.splitVerifyRepair");
            openWave8StepUpAndRun("DATA_SPLIT", cid.toString(), "Split Financial Year " + req.splitDate(), stepUpProof -> {
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard, snap,
                    sessionCoordinator.apiClient().executeSplitFiscalYear(cid, req, stepUpProof, UUID.randomUUID()),
                    resp -> {
                        if (resp != null && resp.body() != null) {
                            reportsExplorerPanel.setLastSplitPreview(resp.body());
                        }
                        statusBannerLabel.setText("Executed Financial Year Split (" + req.period1CompanyCode()
                            + " / " + req.period2CompanyCode() + ")");
                        reportsExplorerPanel.loadRouteFromServerIfConnected("DATA:SPLIT", null);
                    },
                    err -> statusBannerLabel.setText("Split FY execution failed: " + extractErrorMessage(err)),
                    null
                );
            });
        };
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "data.splitVerifyRepair", "en-GB", "data.verifyCompany", "Preview", 'p', 'P',
                KeyStroke.getKeyStroke("alt shift P"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.search", "company.admin", () -> !systemQuarantined, onPreview
            ),
            new ModalActionSpec(
                "data.splitVerifyRepair", "en-GB", "data.splitFiscalYear", "Split & Step-Up", 's', 'S',
                KeyStroke.getKeyStroke("alt shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.post-ledger", "company.admin", () -> !systemQuarantined, doExecute
            ),
            new ModalActionSpec(
                "data.splitVerifyRepair", "en-GB", "editor.close", "Cancel", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true, () -> closeModal("data.splitVerifyRepair")
            )
        );
        return openModal("data.splitVerifyRepair", "Split Financial Year (Preview + Step-Up Execute)", panel, specs, doExecute);
    }

    public long openSpellingErrorModal(StrictMasterComboBox.SpellingErrorEvent event) {
        Objects.requireNonNull(event, "event must not be null");
        this.activeSpellingErrorEvent = event;
        JLabel body = new JLabel(
            "Spelling Error! '" + event.invalidText() + "' does not exist in List of "
                + event.masterLabel() + ". Press Alt+C to create or Esc / [R] to re-enter."
        );
        body.setFont(theme.bodyFont(13));
        body.setForeground(BrandSwingTheme.ERROR);
        body.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "error.recoverable", "en-GB", "ledger.create", "Create [Alt+C]", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.ledger", "master.create", () -> true,
                () -> {
                    closeModal("error.recoverable");
                    event.source().triggerInlineCreate();
                }
            ),
            new ModalActionSpec(
                "error.recoverable", "en-GB", "editor.close", "Re-enter", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift R"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.back", "authenticated", () -> true,
                () -> {
                    closeModal("error.recoverable");
                    event.source().editorField().requestFocusInWindow();
                }
            )
        );
        statusBannerLabel.setText(
            "Spelling Error: '" + event.invalidText() + "' not found in " + event.masterLabel()
        );
        return openModal("error.recoverable", "Spelling Error! — " + event.masterLabel(), body, specs);
    }

    private void loadVoucherLedgersIfConnected() {
        loadVoucherLedgersIfConnected(false);
    }

    private void loadVoucherLedgersIfConnected(boolean forceRefresh) {
        if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            return;
        }
        UUID cid = epochGuard.activeCompanyId();
        if (!forceRefresh && cid.equals(loadedVoucherMastersCompanyId)) {
            return;
        }
        this.loadedVoucherMastersCompanyId = cid;
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = sessionCoordinator.apiClient();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.listLedgers(cid, null, null, 500, false),
            page -> {
                if (page != null && page.items() != null) {
                    voucherEntryPanel.setLoadedLedgers(page.items());
                }
            },
            err -> { },
            null
        );
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.listVoucherTypesTyped(cid, true),
            types -> {
                if (types != null) {
                    voucherEntryPanel.setLoadedVoucherTypes(types);
                }
            },
            err -> { },
            null
        );
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.listStockItemsTyped(cid, null, null, false),
            items -> {
                if (items != null) {
                    voucherEntryPanel.setLoadedStockItems(items);
                }
            },
            err -> { },
            null
        );
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.listGodownsTyped(cid, false),
            godowns -> {
                if (godowns != null) {
                    voucherEntryPanel.setLoadedGodowns(godowns);
                }
            },
            err -> { },
            null
        );
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.listCostCategoriesTyped(cid, false)
                .thenCombine(api.listCostCentresTyped(cid, null, false), Map::entry),
            pair -> voucherEntryPanel.setLoadedCostCategoriesAndCentres(pair.getKey(), pair.getValue()),
            err -> { },
            null
        );
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.listGstRegistrationsTyped(cid, false),
            regs -> {
                if (regs != null) {
                    voucherEntryPanel.setLoadedGstRegistrations(regs);
                }
            },
            err -> { },
            null
        );
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.listPriceListsTyped(cid, false),
            lists -> {
                if (lists != null) {
                    voucherEntryPanel.setLoadedPriceLists(lists);
                }
            },
            err -> { },
            null
        );
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.listBomsTyped(cid, null, false),
            boms -> {
                if (boms != null) {
                    voucherEntryPanel.setLoadedBoms(boms);
                }
            },
            err -> { },
            null
        );
    }

    // -------------------------------------------------------------------------
    // Wave 3 Voucher, Sub-Allocation, Day Book & Approval Queue Modals
    // -------------------------------------------------------------------------

    public long openOtherVouchersPickerModal() {
        VoucherEntryPanel.OtherVouchersPickerWidget widget = voucherEntryPanel.buildOtherVouchersPickerWidget(selected -> {
            closeModal("commands.menu");
            activeOtherVouchersPickerWidget = null;
            selectVoucherType(selected.name(), selected);
            statusBannerLabel.setText("Selected voucher type [F10]: " + selected.name());
        });
        this.activeOtherVouchersPickerWidget = widget;
        this.activeModalAcceptHandler = widget.confirmSelection();
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "commands.menu", "en-GB", "screen.accept", "Select", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.search", "voucher.create", () -> true,
                widget.confirmSelection()
            ),
            new ModalActionSpec(
                "commands.menu", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> {
                    activeOtherVouchersPickerWidget = null;
                    closeModal("commands.menu");
                }
            )
        );
        return openModal("commands.menu", "F10: Other Vouchers (All 24 Predefined + Custom)", widget.rootPanel(), specs);
    }

    public long openBillWiseAllocationModal(int rowIndex) {
        int safeRow = Math.max(0, rowIndex);
        UUID ledgerId = null;
        String ledgerName = "Party Ledger";
        String side = "DR";
        BigDecimal targetAmt = BigDecimal.ZERO;
        Integer defaultCreditDays = null;

        if (VoucherEntryPanel.MODE_ITEM_INVOICE.equals(voucherEntryPanel.activeMode())
            || VoucherEntryPanel.MODE_ACCOUNTING_INVOICE.equals(voucherEntryPanel.activeMode())) {
            ledgerId = voucherEntryPanel.partyLedgerCombo().selectedId();
            LedgerDto party = ledgerId != null
                ? voucherEntryPanel.findLedgerById(ledgerId)
                : voucherEntryPanel.findLedgerByName(voucherEntryPanel.partyLedgerCombo().editorField().getText());
            if (party != null) {
                ledgerId = party.id();
                ledgerName = party.name();
                defaultCreditDays = party.defaultCreditPeriodDays();
            }
            side = "CR".equals(VoucherEntryPanel.canonicalGstDutySide(voucherEntryPanel.activeVoucherCategory())) ? "DR" : "CR";
            UpsertVoucherCommand previewCmd = null;
            try {
                previewCmd = voucherEntryPanel.buildUpsertVoucherCommand("SAVE_DRAFT", activeContextDate);
            } catch (IllegalArgumentException ignored) {
                // Fall back to debit/credit field
            }
            if (previewCmd != null && !previewCmd.lines().isEmpty()) {
                targetAmt = previewCmd.lines().get(0).amount();
            } else {
                targetAmt = parseFormattedDecimal(voucherDebitField.getText());
            }
        } else if (VoucherEntryPanel.MODE_SINGLE_ENTRY.equals(voucherEntryPanel.activeMode())
            && safeRow < voucherEntryPanel.singleEntryTableModel().getRowCount()) {
            ledgerName = String.valueOf(voucherEntryPanel.singleEntryTableModel().getValueAt(safeRow, 0)).trim();
            targetAmt = parseFormattedDecimal(String.valueOf(voucherEntryPanel.singleEntryTableModel().getValueAt(safeRow, 1)));
            side = "PAYMENT".equals(voucherEntryPanel.activeVoucherCategory()) ? "DR" : "CR";
            LedgerDto l = voucherEntryPanel.findLedgerByName(ledgerName);
            if (l != null) {
                ledgerId = l.id();
                defaultCreditDays = l.defaultCreditPeriodDays();
            }
        } else if (safeRow < voucherEntryPanel.doubleEntryTableModel().getRowCount()) {
            side = String.valueOf(voucherEntryPanel.doubleEntryTableModel().getValueAt(safeRow, 0)).trim();
            ledgerName = String.valueOf(voucherEntryPanel.doubleEntryTableModel().getValueAt(safeRow, 1)).trim();
            String amtRaw = "CR".equalsIgnoreCase(side)
                ? String.valueOf(voucherEntryPanel.doubleEntryTableModel().getValueAt(safeRow, 3))
                : String.valueOf(voucherEntryPanel.doubleEntryTableModel().getValueAt(safeRow, 2));
            targetAmt = parseFormattedDecimal(amtRaw);
            LedgerDto l = voucherEntryPanel.findLedgerByName(ledgerName);
            if (l != null) {
                ledgerId = l.id();
                defaultCreditDays = l.defaultCreditPeriodDays();
            }
        }
        if (targetAmt.signum() <= 0) {
            targetAmt = parseFormattedDecimal(voucherDebitField.getText());
        }
        LocalDate vchDate = parseFlexibleLocalDate(voucherEntryPanel.voucherDateField().getText());
        if (vchDate == null) {
            vchDate = activeContextDate;
        }
        BillWiseAllocationDialog dialog = new BillWiseAllocationDialog(
            theme,
            ledgerName,
            vchDate,
            voucherNumberField.getText().trim(),
            defaultCreditDays,
            side,
            targetAmt,
            voucherEntryPanel.billAllocationsForRow(safeRow)
        );
        this.activeBillWiseDialog = dialog;
        if (sessionCoordinator != null && epochGuard.activeCompanyId() != null && ledgerId != null) {
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                sessionCoordinator.apiClient().listOpenBillsTyped(cid, ledgerId, voucherEntryPanel.loadedVoucherId()),
                dialog::setOpenBills,
                err -> { },
                null
            );
        }
        Runnable accept = () -> {
            List<BillAllocationDto> built = dialog.validateAndBuild();
            if (built != null) {
                voucherEntryPanel.attachBillAllocations(safeRow, built);
                activeBillWiseDialog = null;
                closeModal("report.filters");
                statusBannerLabel.setText("Applied " + built.size() + " bill-wise allocation(s)");
            }
        };
        this.activeModalAcceptHandler = accept;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "report.filters", "en-GB", "report.applyFilters", "Apply", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "voucher.create", () -> true, accept
            ),
            new ModalActionSpec(
                "report.filters", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> {
                    activeBillWiseDialog = null;
                    closeModal("report.filters");
                }
            )
        );
        return openModal("report.filters", "Bill-Wise Details", dialog, specs);
    }

    public long openGodownBatchAllocationModal(int itemRowIndex) {
        int safeRow = Math.max(0, itemRowIndex);
        String itemName = safeRow < voucherEntryPanel.itemGridTableModel().getRowCount()
            ? String.valueOf(voucherEntryPanel.itemGridTableModel().getValueAt(safeRow, 0)).trim()
            : "";
        BigDecimal qty = safeRow < voucherEntryPanel.itemGridTableModel().getRowCount()
            ? parseFormattedDecimal(String.valueOf(voucherEntryPanel.itemGridTableModel().getValueAt(safeRow, 2)))
            : BigDecimal.ONE;
        BigDecimal rate = safeRow < voucherEntryPanel.itemGridTableModel().getRowCount()
            ? parseFormattedDecimal(String.valueOf(voucherEntryPanel.itemGridTableModel().getValueAt(safeRow, 3)))
            : BigDecimal.ZERO;
        MasterDtos.StockItemDto item = voucherEntryPanel.findStockItemByName(itemName);
        String direction = VoucherEntryPanel.canonicalStockMovementDirection(voucherEntryPanel.activeVoucherCategory());
        LocalDate vchDate = parseFlexibleLocalDate(voucherEntryPanel.voucherDateField().getText());
        if (vchDate == null) {
            vchDate = activeContextDate;
        }
        GodownBatchAllocationDialog dialog = new GodownBatchAllocationDialog(
            theme,
            item != null ? item.name() : (itemName.isBlank() ? "Stock Item" : itemName),
            direction,
            item != null && item.maintainInBatches(),
            item != null && item.trackDateOfMfg(),
            item != null && item.useExpiryDates(),
            qty,
            rate,
            vchDate,
            voucherEntryPanel.loadedGodowns(),
            voucherEntryPanel.batchAllocationsForItemRow(safeRow)
        );
        this.activeGodownBatchDialog = dialog;
        if (sessionCoordinator != null && epochGuard.activeCompanyId() != null && item != null && item.id() != null) {
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                sessionCoordinator.apiClient().listStockItemBatchesTyped(cid, item.id(), null, vchDate),
                dialog::setAvailableBatches,
                err -> { },
                null
            );
        }
        Runnable accept = () -> {
            List<BatchAllocationDto> built = dialog.validateAndBuild();
            if (built != null) {
                voucherEntryPanel.attachBatchAllocations(safeRow, built);
                activeGodownBatchDialog = null;
                closeModal("report.filters");
                statusBannerLabel.setText("Applied " + built.size() + " godown/batch allocation(s)");
            }
        };
        this.activeModalAcceptHandler = accept;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "report.filters", "en-GB", "report.applyFilters", "Apply", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "voucher.create", () -> true, accept
            ),
            new ModalActionSpec(
                "report.filters", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> {
                    activeGodownBatchDialog = null;
                    closeModal("report.filters");
                }
            )
        );
        return openModal("report.filters", "Godown & Batch/Expiry Allocations", dialog, specs);
    }

    public long openCostCentreAllocationModal(int rowIndex) {
        int safeRow = Math.max(0, rowIndex);
        String ledgerName = "Ledger";
        String side = "DR";
        BigDecimal targetAmt = BigDecimal.ZERO;
        if (VoucherEntryPanel.MODE_SINGLE_ENTRY.equals(voucherEntryPanel.activeMode())
            && safeRow < voucherEntryPanel.singleEntryTableModel().getRowCount()) {
            ledgerName = String.valueOf(voucherEntryPanel.singleEntryTableModel().getValueAt(safeRow, 0)).trim();
            targetAmt = parseFormattedDecimal(String.valueOf(voucherEntryPanel.singleEntryTableModel().getValueAt(safeRow, 1)));
            side = "PAYMENT".equals(voucherEntryPanel.activeVoucherCategory()) ? "DR" : "CR";
        } else if (VoucherEntryPanel.MODE_ACCOUNTING_INVOICE.equals(voucherEntryPanel.activeMode())
            && safeRow < voucherEntryPanel.accountingServiceTableModel().getRowCount()) {
            ledgerName = String.valueOf(voucherEntryPanel.accountingServiceTableModel().getValueAt(safeRow, 0)).trim();
            targetAmt = parseFormattedDecimal(String.valueOf(voucherEntryPanel.accountingServiceTableModel().getValueAt(safeRow, 3)));
            side = VoucherEntryPanel.canonicalGstDutySide(voucherEntryPanel.activeVoucherCategory());
        } else if (safeRow < voucherEntryPanel.doubleEntryTableModel().getRowCount()) {
            side = String.valueOf(voucherEntryPanel.doubleEntryTableModel().getValueAt(safeRow, 0)).trim();
            ledgerName = String.valueOf(voucherEntryPanel.doubleEntryTableModel().getValueAt(safeRow, 1)).trim();
            String amtRaw = "CR".equalsIgnoreCase(side)
                ? String.valueOf(voucherEntryPanel.doubleEntryTableModel().getValueAt(safeRow, 3))
                : String.valueOf(voucherEntryPanel.doubleEntryTableModel().getValueAt(safeRow, 2));
            targetAmt = parseFormattedDecimal(amtRaw);
        }
        if (targetAmt.signum() <= 0) {
            targetAmt = parseFormattedDecimal(voucherDebitField.getText());
        }
        CostCentreAllocationDialog dialog = new CostCentreAllocationDialog(
            theme,
            ledgerName,
            side,
            targetAmt,
            voucherEntryPanel.loadedCostCategories(),
            voucherEntryPanel.loadedCostCentres(),
            voucherEntryPanel.costAllocationsForRow(safeRow)
        );
        this.activeCostCentreDialog = dialog;
        Runnable accept = () -> {
            List<CostAllocationDto> built = dialog.validateAndBuild();
            if (built != null) {
                voucherEntryPanel.attachCostAllocations(safeRow, built);
                activeCostCentreDialog = null;
                closeModal("report.filters");
                statusBannerLabel.setText("Applied " + built.size() + " cost centre allocation(s)");
            }
        };
        this.activeModalAcceptHandler = accept;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "report.filters", "en-GB", "report.applyFilters", "Apply", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "voucher.create", () -> true, accept
            ),
            new ModalActionSpec(
                "report.filters", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> {
                    activeCostCentreDialog = null;
                    closeModal("report.filters");
                }
            )
        );
        return openModal("report.filters", "Cost Centre Allocations", dialog, specs);
    }

    public long openBankAllocationModal(int rowIndex) {
        UUID bankLedgerId = null;
        String bankLedgerName = "Bank Account";
        String side = "CR";
        BigDecimal targetAmt = BigDecimal.ZERO;
        String favouring = "";
        int effectiveRow = rowIndex;

        if (VoucherEntryPanel.MODE_SINGLE_ENTRY.equals(voucherEntryPanel.activeMode())) {
            effectiveRow = -1;
            bankLedgerId = voucherEntryPanel.singleAccountCombo().selectedId();
            bankLedgerName = voucherEntryPanel.singleAccountCombo().editorField().getText().trim();
            side = "PAYMENT".equals(voucherEntryPanel.activeVoucherCategory()) ? "CR" : "DR";
            for (int r = 0; r < voucherEntryPanel.singleEntryTableModel().getRowCount(); r++) {
                targetAmt = targetAmt.add(
                    parseFormattedDecimal(String.valueOf(voucherEntryPanel.singleEntryTableModel().getValueAt(r, 1)))
                );
                if (favouring.isEmpty()) {
                    favouring = String.valueOf(voucherEntryPanel.singleEntryTableModel().getValueAt(r, 0)).trim();
                }
            }
        } else if (rowIndex >= 0 && rowIndex < voucherEntryPanel.doubleEntryTableModel().getRowCount()) {
            side = String.valueOf(voucherEntryPanel.doubleEntryTableModel().getValueAt(rowIndex, 0)).trim();
            bankLedgerName = String.valueOf(voucherEntryPanel.doubleEntryTableModel().getValueAt(rowIndex, 1)).trim();
            String amtRaw = "CR".equalsIgnoreCase(side)
                ? String.valueOf(voucherEntryPanel.doubleEntryTableModel().getValueAt(rowIndex, 3))
                : String.valueOf(voucherEntryPanel.doubleEntryTableModel().getValueAt(rowIndex, 2));
            targetAmt = parseFormattedDecimal(amtRaw);
            LedgerDto l = voucherEntryPanel.findLedgerByName(bankLedgerName);
            if (l != null) {
                bankLedgerId = l.id();
            }
        }
        if (targetAmt.signum() <= 0) {
            targetAmt = parseFormattedDecimal(voucherDebitField.getText());
        }
        LocalDate vchDate = parseFlexibleLocalDate(voucherEntryPanel.voucherDateField().getText());
        if (vchDate == null) {
            vchDate = activeContextDate;
        }
        final int targetRow = effectiveRow;
        BankAllocationDialog dialog = new BankAllocationDialog(
            theme,
            bankLedgerId,
            bankLedgerName,
            vchDate,
            favouring,
            side,
            targetAmt,
            voucherEntryPanel.bankAllocationsForRow(targetRow)
        );
        this.activeBankAllocationDialog = dialog;
        Runnable accept = () -> {
            List<BankAllocationDto> built = dialog.validateAndBuild();
            if (built != null) {
                voucherEntryPanel.attachBankAllocations(targetRow, built);
                activeBankAllocationDialog = null;
                closeModal("report.filters");
                statusBannerLabel.setText("Applied " + built.size() + " bank instrument allocation(s)");
            }
        };
        this.activeModalAcceptHandler = accept;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "report.filters", "en-GB", "report.applyFilters", "Apply", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "voucher.create", () -> true, accept
            ),
            new ModalActionSpec(
                "report.filters", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> {
                    activeBankAllocationDialog = null;
                    closeModal("report.filters");
                }
            )
        );
        return openModal("report.filters", "Bank Allocations", dialog, specs);
    }

    // -------------------------------------------------------------------------
    // Wave 4 Supply Chain, BOM Manufacturing, Physical Stock & Report Modals
    // -------------------------------------------------------------------------

    public long openOpenOrderPickerModal() {
        String initialOrderType = voucherEntryPanel.defaultOrderTypeForActiveCategory();
        OpenOrderPickerDialog dialog = new OpenOrderPickerDialog(theme, initialOrderType);
        this.activeOpenOrderPickerDialog = dialog;

        java.util.function.Consumer<String> loadOrders = orderType -> {
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
                dialog.setOrders(List.of());
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            UUID partyId = voucherEntryPanel.partyLedgerCombo().selectedId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                sessionCoordinator.apiClient().listOpenOrdersTyped(
                    cid, orderType, partyId, "OPEN", null, null, activeContextDate
                ),
                dialog::setOrders,
                err -> dialog.setStatusText("Failed loading open orders: " + extractErrorMessage(err)),
                null
            );
        };

        Runnable applySelected = () -> {
            List<SupplyChainDtos.OpenOrderLineDto> chosen = dialog.resolveSelectedOrders();
            if (chosen.isEmpty()) {
                dialog.setStatusText("Select at least one open order or pending tracking line.");
                return;
            }
            int imported = voucherEntryPanel.importOpenOrderLines(chosen);
            activeOpenOrderPickerDialog = null;
            closeModal("voucher.openOrderPicker");
            statusBannerLabel.setText("Linked " + imported + " open order / tracking line(s)");
        };

        dialog.setOnOrderTypeChanged(loadOrders);
        dialog.setOnApplyRequested(applySelected);
        dialog.setOnPrecloseRequested(ord -> {
            activeOpenOrderPickerDialog = null;
            closeModal("voucher.openOrderPicker");
            openOrderPrecloseModal(ord);
        });

        this.activeModalAcceptHandler = applySelected;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "voucher.openOrderPicker", "en-GB", "voucher.linkOpenOrder", "Apply Selected", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.save-document", "voucher.create", () -> true, applySelected
            ),
            new ModalActionSpec(
                "voucher.openOrderPicker", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> {
                    activeOpenOrderPickerDialog = null;
                    closeModal("voucher.openOrderPicker");
                }
            )
        );
        long gen = openModal("voucher.openOrderPicker", "Link Open Order / Pending Tracking [Alt+Shift+O]", dialog, specs);
        loadOrders.accept(initialOrderType);
        dialog.ordersTable().requestFocusInWindow();
        return gen;
    }

    public long openOrderPrecloseModal(SupplyChainDtos.OpenOrderLineDto targetOrder) {
        Objects.requireNonNull(targetOrder, "targetOrder must not be null");
        OrderPrecloseDialog dialog = new OrderPrecloseDialog(theme, targetOrder, activeContextDate);
        this.activeOrderPrecloseDialog = dialog;

        Runnable submitPreclose = () -> {
            SupplyChainDtos.PrecloseOrderRequest req = dialog.validateAndBuild();
            if (req == null) {
                commandRegistry.markMutationCompleted("order.precloseConfirm");
                return;
            }
            if (sessionCoordinator == null || epochGuard.activeCompanyId() == null || targetOrder.orderAllocationId() == null) {
                activeOrderPrecloseDialog = null;
                closeModal("order.preclose");
                commandRegistry.markMutationCompleted("order.precloseConfirm");
                statusBannerLabel.setText("Pre-Close validated for order #" + targetOrder.orderNo());
                return;
            }
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            long ver = targetOrder.versionNo() != null ? targetOrder.versionNo() : 1L;
            String ifMatch = "\"v" + ver + "\"";
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                sessionCoordinator.apiClient().precloseOrder(
                    cid, targetOrder.orderAllocationId(), req, ifMatch, UUID.randomUUID()
                ),
                resp -> {
                    commandRegistry.markMutationCompleted("order.precloseConfirm");
                    activeOrderPrecloseDialog = null;
                    closeModal("order.preclose");
                    statusBannerLabel.setText(
                        "Pre-closed Order #" + targetOrder.orderNo() + " -> "
                            + (resp.body() != null ? resp.body().status() : "PRECLOSED")
                    );
                    if (VIEW_REPORTS_EXPLORER.equals(activeViewName)) {
                        reportsExplorerPanel.loadRouteFromServerIfConnected(reportsExplorerPanel.currentRoute(), null);
                    }
                },
                err -> {
                    commandRegistry.markMutationCompleted("order.precloseConfirm");
                    dialog.errorLabel().setText("Pre-Close error: " + extractErrorMessage(err));
                    statusBannerLabel.setText("Order Pre-Close failed: " + extractErrorMessage(err));
                },
                null
            );
        };

        this.activeModalAcceptHandler = submitPreclose;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "order.preclose", "en-GB", "order.precloseConfirm", "Pre-Close", 'p', 'P',
                KeyStroke.getKeyStroke("ctrl alt shift W"), StateTokenRole.ACTION_DANGER,
                "mc.icon.delete", "voucher.create", () -> true, submitPreclose
            ),
            new ModalActionSpec(
                "order.preclose", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> {
                    activeOrderPrecloseDialog = null;
                    closeModal("order.preclose");
                }
            )
        );
        long gen = openModal("order.preclose", "Pre-Close Open Order [Alt+W]", dialog, specs);
        dialog.precloseQtyField().requestFocusInWindow();
        return gen;
    }

    public void executeManufacturingBomPreview() {
        if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            statusBannerLabel.setText("BOM Preview [Alt+B]: connect to server to run live BOM explosion");
            return;
        }
        SupplyChainDtos.ManufacturingPreviewRequest req;
        try {
            req = voucherEntryPanel.buildManufacturingPreviewRequest(activeContextDate);
        } catch (IllegalArgumentException ex) {
            statusBannerLabel.setText("BOM Preview error: " + ex.getMessage());
            return;
        }
        UUID cid = epochGuard.activeCompanyId();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            sessionCoordinator.apiClient().previewManufacturingBomTyped(cid, req, UUID.randomUUID()),
            resp -> {
                voucherEntryPanel.applyManufacturingPreview(resp.body());
                statusBannerLabel.setText(
                    "Expanded BOM preview: Effective Unit Cost \u20B9 "
                        + resp.body().resolvedEffectiveUnitRate().toPlainString()
                );
            },
            err -> statusBannerLabel.setText("BOM Preview failed: " + extractErrorMessage(err)),
            null
        );
    }

    public void executePhysicalStockPreview() {
        if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            statusBannerLabel.setText("Physical Stock Preview: connect to server to compute live book stock variance");
            return;
        }
        SupplyChainDtos.PhysicalStockPreviewRequest req;
        try {
            req = voucherEntryPanel.buildPhysicalStockPreviewRequest(activeContextDate);
        } catch (IllegalArgumentException ex) {
            statusBannerLabel.setText("Physical Stock Preview error: " + ex.getMessage());
            return;
        }
        if (req.lines().isEmpty()) {
            statusBannerLabel.setText("Add at least one stock item row before previewing physical stock variance");
            return;
        }
        UUID cid = epochGuard.activeCompanyId();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            sessionCoordinator.apiClient().previewPhysicalStock(cid, req, UUID.randomUUID()),
            resp -> {
                voucherEntryPanel.applyPhysicalStockPreview(resp.body());
                statusBannerLabel.setText(
                    "Physical Stock variance previewed: Net Qty "
                        + (resp.body().totalVarianceQty() != null ? resp.body().totalVarianceQty().toPlainString() : "0.000")
                );
            },
            err -> statusBannerLabel.setText("Physical Stock Preview failed: " + extractErrorMessage(err)),
            null
        );
    }

    public long openInventoryBasisOfValuesModal() {
        boolean onTrialBalance = VIEW_TRIAL_BALANCE.equals(activeViewName);
        ReportBasisOfValuesDialog.BasisConfig currentCfg = onTrialBalance
            ? trialBalanceBasisConfig
            : reportsExplorerPanel.basisConfig();
        ReportBasisOfValuesDialog dialog = new ReportBasisOfValuesDialog(theme, currentCfg);
        this.activeBasisOfValuesDialog = dialog;

        Runnable apply = () -> {
            ReportBasisOfValuesDialog.BasisConfig cfg = dialog.validateAndBuild();
            if (cfg != null) {
                activeBasisOfValuesDialog = null;
                closeModal("report.basisOfValues");
                if (onTrialBalance) {
                    applyTrialBalanceBasisOfValues(cfg);
                } else {
                    reportsExplorerPanel.applyBasisOfValues(cfg);
                }
            }
        };
        this.activeModalAcceptHandler = apply;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "report.basisOfValues", "en-GB", "report.applyFilters", "Apply", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.filter", "report.read", () -> true, apply
            ),
            new ModalActionSpec(
                "report.basisOfValues", "en-GB", "report.clearFilters", "Reset", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift R"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.clear-filter", "report.read", () -> true, dialog::resetToDefaults
            ),
            new ModalActionSpec(
                "report.basisOfValues", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> {
                    activeBasisOfValuesDialog = null;
                    closeModal("report.basisOfValues");
                }
            )
        );
        long gen = openModal("report.basisOfValues", "Basis of Values [Ctrl+B]", dialog, specs);
        dialog.valuationMethodCombo().requestFocusInWindow();
        return gen;
    }

    public long openComparativeColumnModal(boolean alterExisting) {
        boolean onTrialBalance = VIEW_TRIAL_BALANCE.equals(activeViewName);
        List<ComparativeColumnDialog.ColumnSpec> existing = onTrialBalance
            ? trialBalanceComparativeColumns
            : reportsExplorerPanel.comparativeColumns();
        boolean isInventory = !onTrialBalance && reportsExplorerPanel.isInventoryRouteActive();
        LocalDate fyFrom = sessionCoordinator != null ? sessionCoordinator.activePeriodFrom() : activeReportFromDate;
        LocalDate fyTo = sessionCoordinator != null ? sessionCoordinator.activePeriodTo() : activeReportToDate;
        ComparativeColumnDialog.ColumnSpec seed = alterExisting && !existing.isEmpty()
            ? existing.get(existing.size() - 1)
            : (isInventory
                ? new ComparativeColumnDialog.ColumnSpec(
                    "FIFO Comparison", fyFrom, fyTo, "FIFO", false, false, "UNITS"
                )
                : new ComparativeColumnDialog.ColumnSpec(
                    "Prior Period", fyFrom.minusYears(1), fyTo.minusYears(1), "DEFAULT", false, false,
                    onTrialBalance ? trialBalanceBasisConfig.roundingScale() : reportsExplorerPanel.basisConfig().roundingScale()
                ));
        ComparativeColumnDialog dialog = new ComparativeColumnDialog(theme, seed);
        this.activeComparativeColumnDialog = dialog;

        Runnable apply = () -> {
            ComparativeColumnDialog.ColumnSpec spec = dialog.validateAndBuild();
            if (spec != null) {
                activeComparativeColumnDialog = null;
                closeModal("report.addColumn");
                if (onTrialBalance) {
                    if (alterExisting) {
                        alterTrialBalanceLastComparativeColumn(spec);
                    } else {
                        addTrialBalanceComparativeColumn(spec);
                    }
                } else if (alterExisting) {
                    reportsExplorerPanel.alterLastComparativeColumn(spec);
                } else {
                    reportsExplorerPanel.addComparativeColumn(spec);
                }
            }
        };
        this.activeModalAcceptHandler = apply;
        String cmdId = alterExisting ? "report.alterColumn" : "report.addColumn";
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "report.addColumn", "en-GB", cmdId, alterExisting ? "Apply" : "Add", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.filter", "report.read", () -> true, apply
            ),
            new ModalActionSpec(
                "report.addColumn", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> {
                    activeComparativeColumnDialog = null;
                    closeModal("report.addColumn");
                }
            )
        );
        long gen = openModal(
            "report.addColumn",
            alterExisting ? "Alter Comparative Column [Alt+A]" : "New Comparative Column [Alt+C]",
            dialog,
            specs
        );
        dialog.labelField().requestFocusInWindow();
        return gen;
    }

    public long openAgeingBucketsModal() {
        AgeingBucketsDialog dialog = new AgeingBucketsDialog(theme, reportsExplorerPanel.ageingConfig());
        this.activeAgeingBucketsDialog = dialog;

        Runnable apply = () -> {
            AgeingBucketsDialog.AgeingConfig cfg = dialog.validateAndBuild();
            if (cfg != null) {
                activeAgeingBucketsDialog = null;
                closeModal("ageing.buckets");
                reportsExplorerPanel.applyAgeingBuckets(cfg);
            }
        };
        this.activeModalAcceptHandler = apply;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "ageing.buckets", "en-GB", "report.ageingBuckets", "Apply", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.filter", "report.read", () -> true, apply
            ),
            new ModalActionSpec(
                "ageing.buckets", "en-GB", "report.clearFilters", "Reset", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift R"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.clear-filter", "report.read", () -> true, dialog::resetToDefaults
            ),
            new ModalActionSpec(
                "ageing.buckets", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> {
                    activeAgeingBucketsDialog = null;
                    closeModal("ageing.buckets");
                }
            )
        );
        long gen = openModal("ageing.buckets", "Ageing Methods & Custom Buckets [F6]", dialog, specs);
        dialog.bucketsField().requestFocusInWindow();
        return gen;
    }

    public long openReportSwitchTargetModal() {
        String route = reportsExplorerPanel.currentRoute();
        boolean groupMode = "BOOK:GROUP_SUMMARY".equals(route) || "STATEMENT:GROUP_OUTSTANDINGS".equals(route);
        boolean costCentreMode = "STATEMENT:COST_CENTRES".equals(route);
        String prompt = costCentreMode
            ? "Switch Cost Centre View / Scope [F4]:"
            : (groupMode ? "Switch Account Group [F4]:" : "Switch Ledger / Account Target [F4]:");

        List<ReportSwitchTargetDialog.TargetOption> options = buildSwitchTargetOptions(groupMode, costCentreMode);
        ReportSwitchTargetDialog dialog = new ReportSwitchTargetDialog(theme, prompt, options);
        this.activeSwitchTargetDialog = dialog;

        Runnable apply = () -> {
            ReportSwitchTargetDialog.TargetOption chosen = dialog.selectedOption();
            activeSwitchTargetDialog = null;
            closeModal("report.switchTarget");
            if (chosen != null) {
                if (costCentreMode) {
                    reportsExplorerPanel.costCentreViewCombo().setSelectedItem(chosen.name());
                } else {
                    reportsExplorerPanel.applySwitchedTarget(chosen.id(), chosen.name(), groupMode);
                }
            }
        };
        dialog.setOnEnterConfirm(apply);
        this.activeModalAcceptHandler = apply;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "report.switchTarget", "en-GB", "report.switchLedgerOrGroup", "Select", 's', 'S',
                KeyStroke.getKeyStroke("ctrl shift S"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.filter", "report.read", () -> true, apply
            ),
            new ModalActionSpec(
                "report.switchTarget", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> {
                    activeSwitchTargetDialog = null;
                    closeModal("report.switchTarget");
                }
            )
        );
        long gen = openModal("report.switchTarget", "Switch Report Target [F4]", dialog, specs);
        dialog.searchField().requestFocusInWindow();
        return gen;
    }

    private List<ReportSwitchTargetDialog.TargetOption> buildSwitchTargetOptions(boolean groupMode, boolean costCentreMode) {
        List<ReportSwitchTargetDialog.TargetOption> opts = new ArrayList<>();
        if (costCentreMode) {
            opts.add(new ReportSwitchTargetDialog.TargetOption(null, "CATEGORY_SUMMARY", "Cost Category Summary"));
            opts.add(new ReportSwitchTargetDialog.TargetOption(null, "COST_CENTRE_BREAKUP", "Cost Centre Breakup"));
            opts.add(new ReportSwitchTargetDialog.TargetOption(null, "LEDGER_BREAKUP", "Ledger Breakup"));
            opts.add(new ReportSwitchTargetDialog.TargetOption(null, "GROUP_BREAKUP", "Group Breakup"));
            return opts;
        }
        Set<UUID> seenIds = new LinkedHashSet<>();
        for (FinancialReportRenderer.FinancialRow row : reportsExplorerPanel.visibleFinancialRows()) {
            UUID id = groupMode ? row.groupId() : row.ledgerId();
            if (id != null && seenIds.add(id)) {
                opts.add(new ReportSwitchTargetDialog.TargetOption(id, rowDisplayLabel(row), row.drillEntityType()));
            }
        }
        if (lastTrialBalanceReport != null) {
            if (groupMode) {
                collectTbGroupOptionsRecursive(lastTrialBalanceReport.groupRows(), seenIds, opts);
            } else if (lastTrialBalanceReport.ledgerRows() != null) {
                for (TrialBalanceRowDto r : lastTrialBalanceReport.ledgerRows()) {
                    UUID id = r.effectiveLedgerId();
                    if (id != null && seenIds.add(id)) {
                        opts.add(new ReportSwitchTargetDialog.TargetOption(id, r.displayName(), "Ledger Account"));
                    }
                }
            }
        }
        if (!groupMode) {
            for (StrictMasterComboBox.MasterOption opt : voucherLedgerCombo.options()) {
                if (opt.id() != null && seenIds.add(opt.id())) {
                    opts.add(new ReportSwitchTargetDialog.TargetOption(opt.id(), opt.name(), opt.badge()));
                }
            }
        }
        if (opts.isEmpty()) {
            opts.add(new ReportSwitchTargetDialog.TargetOption(
                null,
                groupMode ? "All Primary Groups" : "All Ledgers (Unscoped)",
                "Default"
            ));
        }
        return opts;
    }

    private static void collectTbGroupOptionsRecursive(
        List<TrialBalanceRowDto> rows,
        Set<UUID> seenIds,
        List<ReportSwitchTargetDialog.TargetOption> out
    ) {
        if (rows == null) {
            return;
        }
        for (TrialBalanceRowDto r : rows) {
            UUID id = r.effectiveGroupId();
            if (id != null && seenIds.add(id)) {
                out.add(new ReportSwitchTargetDialog.TargetOption(id, r.displayName(), "Account Group"));
            }
            if (r.children() != null && !r.children().isEmpty()) {
                collectTbGroupOptionsRecursive(r.children(), seenIds, out);
            }
        }
    }

    public long openAutoColumnModal() {
        boolean onTrialBalance = VIEW_TRIAL_BALANCE.equals(activeViewName);
        JComboBox<String> periodicityBox = new JComboBox<>(
            new String[]{"QUARTERLY", "MONTHLY", "HALF_YEARLY", "YEARLY", "PREVIOUS_FY"}
        );
        periodicityBox.setFont(theme.bodyFont(13));
        JPanel body = new JPanel(new GridLayout(2, 2, 8, 6));
        body.setBackground(BrandSwingTheme.WHITE);
        body.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        body.add(new JLabel("Auto-Column Periodicity:"));
        body.add(periodicityBox);
        body.add(new JLabel("Scope:"));
        body.add(new JLabel(onTrialBalance ? "Trial Balance" : reportsExplorerPanel.currentRoute()));

        Runnable apply = () -> {
            String periodicity = String.valueOf(periodicityBox.getSelectedItem());
            closeModal("report.autoColumn");
            if (onTrialBalance) {
                generateTrialBalanceAutoColumns(periodicity);
            } else {
                reportsExplorerPanel.generateAutoColumnsByPeriodicity(periodicity);
            }
        };
        this.activeModalAcceptHandler = apply;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "report.autoColumn", "en-GB", "report.autoColumn", "Apply", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.filter", "report.read", () -> true, apply
            ),
            new ModalActionSpec(
                "report.autoColumn", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModal("report.autoColumn")
            )
        );
        long gen = openModal("report.autoColumn", "Auto-Repeat Columns [Alt+N]", body, specs);
        periodicityBox.requestFocusInWindow();
        return gen;
    }

    public void openStockQueryOverlayForItem(UUID stockItemId) {
        if (goToStack.size() < MAX_GOTO_STACK_DEPTH) {
            Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            pushCurrentFrameOntoGoToStack(focusOwner);
        }
        reportsExplorerPanel.openStockQueryForItem(stockItemId);
        showView(VIEW_REPORTS_EXPLORER);
        statusBannerLabel.setText("360\u00B0 Stock Query [Alt+S] (Esc returns)");
    }

    public void triggerStockQueryForActiveContext() {
        UUID itemId = null;
        if (VIEW_VOUCHER_ENTRY.equals(activeViewName)) {
            itemId = voucherEntryPanel.focusedStockItemId();
        } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)) {
            itemId = reportsExplorerPanel.highlightedStockItemId();
        }
        openStockQueryOverlayForItem(itemId);
    }

    public void openGstTaxAnalysisModal() {
        if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            statusBannerLabel.setText("GST Tax Analysis [Ctrl+I]: connect to server to compute live GST slabs");
            return;
        }
        UpsertVoucherCommand cmd;
        try {
            cmd = voucherEntryPanel.buildUpsertVoucherCommand("SAVE_DRAFT", activeContextDate);
        } catch (IllegalArgumentException ex) {
            statusBannerLabel.setText("GST Tax Analysis error: " + ex.getMessage());
            return;
        }
        UUID cid = epochGuard.activeCompanyId();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            sessionCoordinator.apiClient().computeGstPreview(cid, cmd, UUID.randomUUID()),
            resp -> {
                GstComputePreviewDto preview = resp.body();
                this.lastGstPreviewDto = preview;
                JPanel body = voucherEntryPanel.buildGstTaxAnalysisPanel(preview);
                Runnable applyTaxLines = () -> {
                    int applied = voucherEntryPanel.applySuggestedGstTaxLines(preview);
                    closeModal("message.details");
                    statusBannerLabel.setText("Applied " + applied + " suggested GST tax line(s)");
                };
                this.activeModalAcceptHandler = applyTaxLines;
                List<ModalActionSpec> specs = List.of(
                    new ModalActionSpec(
                        "message.details", "en-GB", "screen.accept", "Apply Suggested Tax Lines", 'a', 'A',
                        KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                        "mc.icon.save-document", "voucher.create",
                        () -> !preview.suggestedTaxLines().isEmpty(), applyTaxLines
                    ),
                    new ModalActionSpec(
                        "message.details", "en-GB", "editor.close", "Close", 'c', 'C',
                        KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                        "mc.icon.close", "authenticated", () -> true,
                        () -> closeModal("message.details")
                    )
                );
                openModal("message.details", "GST Tax Analysis & More Details [Ctrl+I]", body, specs);
                statusBannerLabel.setText(
                    "GST Tax Analysis computed — Total Tax: \u20B9 "
                        + safeAmountText(preview.totalTax())
                );
            },
            err -> {
                statusBannerLabel.setText("GST Tax Analysis failed: " + extractErrorMessage(err));
                openErrorRecoverableModal(extractErrorMessage(err), false, null);
            },
            null
        );
    }

    public void executeGstAutofill() {
        if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            statusBannerLabel.setText("Voucher Autofill [Ctrl+Alt+F]: connect to server for live GST/Statutory autofill");
            return;
        }
        UpsertVoucherCommand cmd;
        try {
            cmd = voucherEntryPanel.buildUpsertVoucherCommand("SAVE_DRAFT", activeContextDate);
        } catch (IllegalArgumentException ex) {
            statusBannerLabel.setText("Autofill error: " + ex.getMessage());
            return;
        }
        UUID cid = epochGuard.activeCompanyId();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            sessionCoordinator.apiClient().computeGstPreview(cid, cmd, UUID.randomUUID()),
            resp -> {
                GstComputePreviewDto preview = resp.body();
                this.lastGstPreviewDto = preview;
                int inserted = voucherEntryPanel.applySuggestedGstTaxLines(preview);
                statusBannerLabel.setText(
                    "GST Autofill [Ctrl+Alt+F]: inserted " + inserted + " tax duty line(s) (Total Tax: \u20B9 "
                        + safeAmountText(preview.totalTax()) + ")"
                );
            },
            err -> {
                statusBannerLabel.setText("GST Autofill failed: " + extractErrorMessage(err));
                openErrorRecoverableModal(extractErrorMessage(err), false, null);
            },
            null
        );
    }

    public void openUnusedVoucherNumbersModal() {
        if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            statusBannerLabel.setText("Unused Voucher Numbers [Ctrl+Alt+U]: connect to server first");
            return;
        }
        UUID cid = epochGuard.activeCompanyId();
        MasterDtos.VoucherTypeDto vt = voucherEntryPanel.activeVoucherTypeDto();
        UUID vtId = vt != null ? vt.id() : null;
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            sessionCoordinator.apiClient().listUnusedVoucherNumbers(cid, vtId, voucherEntryPanel.activeVoucherTypeName()),
            unusedList -> {
                DefaultListModel<String> lm = new DefaultListModel<>();
                List<UnusedVoucherNumberDto> items = unusedList == null ? List.of() : unusedList;
                for (UnusedVoucherNumberDto u : items) {
                    lm.addElement(
                        nonNull(u.voucherNumber()) + " | " + nonNull(u.status())
                            + (u.releasedReason() != null ? " (" + u.releasedReason() + ")" : "")
                    );
                }
                JList<String> list = new JList<>(lm);
                if (!items.isEmpty()) {
                    list.setSelectedIndex(0);
                }
                JPanel body = new JPanel(new BorderLayout(6, 6));
                body.setPreferredSize(new Dimension(480, 220));
                body.add(
                    new JLabel(items.isEmpty() ? "No unused voucher numbers available." : "Select an unused number to reuse:"),
                    BorderLayout.NORTH
                );
                body.add(new JScrollPane(list), BorderLayout.CENTER);
                Runnable applyUnused = () -> {
                    int idx = list.getSelectedIndex();
                    if (idx >= 0 && idx < items.size()) {
                        voucherNumberField.setText(items.get(idx).voucherNumber());
                        statusBannerLabel.setText("Reused unused voucher number: " + items.get(idx).voucherNumber());
                    }
                    closeModal("message.details");
                };
                this.activeModalAcceptHandler = applyUnused;
                List<ModalActionSpec> specs = List.of(
                    new ModalActionSpec(
                        "message.details", "en-GB", "screen.accept", "Use Number", 'u', 'U',
                        KeyStroke.getKeyStroke("ctrl shift U"), StateTokenRole.ACTION_PRIMARY,
                        null, "voucher.create", () -> !items.isEmpty(), applyUnused
                    ),
                    new ModalActionSpec(
                        "message.details", "en-GB", "editor.close", "Close", 'c', 'C',
                        KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                        "mc.icon.close", "authenticated", () -> true,
                        () -> closeModal("message.details")
                    )
                );
                openModal("message.details", "Unused Voucher Numbers [Ctrl+Alt+U]", body, specs);
            },
            err -> statusBannerLabel.setText("Failed loading unused numbers: " + extractErrorMessage(err)),
            null
        );
    }

    public void openVoucherByIdForAlter(UUID voucherId, boolean asDuplicateClone) {
        if (voucherId == null || sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            return;
        }
        UUID cid = epochGuard.activeCompanyId();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            sessionCoordinator.apiClient().getVoucher(cid, voucherId),
            resp -> {
                VoucherDto vch = resp.body();
                String etag = resp.etag() != null && !resp.etag().isBlank()
                    ? resp.etag()
                    : "\"v" + vch.versionNo() + "\"";
                if (asDuplicateClone) {
                    sessionCoordinator.clearActiveVoucherContext();
                } else {
                    sessionCoordinator.setActiveVoucherContext(vch.id(), etag);
                }
                voucherEntryPanel.hydrateFromVoucher(vch, etag, asDuplicateClone);
                this.activeVoucherType = voucherEntryPanel.activeVoucherTypeName();
                this.voucherDraftDirty = asDuplicateClone;
                showView(VIEW_VOUCHER_ENTRY);
                if (asDuplicateClone) {
                    fetchNextVoucherNumberPreviewIfConnected();
                    statusBannerLabel.setText("Duplicated voucher into new draft — next number assigned");
                } else {
                    statusBannerLabel.setText("Loaded voucher #" + vch.voucherNumber() + " for Alteration");
                }
            },
            err -> statusBannerLabel.setText("Failed loading voucher: " + extractErrorMessage(err)),
            null
        );
    }

    private void openBlankVoucherSeededFromDayBook(VoucherSummaryDto ref, boolean isInsert) {
        if (sessionCoordinator != null) {
            sessionCoordinator.clearActiveVoucherContext();
        }
        LocalDate seedDate = ref != null && ref.voucherDate() != null ? ref.voucherDate() : activeContextDate;
        String seedType = ref != null && ref.voucherTypeName() != null ? ref.voucherTypeName() : activeVoucherType();
        UUID insertBefore = isInsert && ref != null ? ref.id() : null;
        voucherEntryPanel.prepareNewBlankVoucher(seedDate, seedType, insertBefore);
        this.activeVoucherType = voucherEntryPanel.activeVoucherTypeName();
        this.voucherDraftDirty = false;
        showView(VIEW_VOUCHER_ENTRY);
        fetchNextVoucherNumberPreviewIfConnected();
        statusBannerLabel.setText(
            isInsert
                ? "Insert Voucher [Alt+I]: seeded " + seedType + " on " + seedDate
                : "Add Voucher [Alt+A]: seeded " + seedType + " on " + seedDate
        );
    }

    public long openCancelVoucherConfirmModal(VoucherSummaryDto target) {
        commandRegistry.markMutationCompleted("daybook.cancel");
        if (target == null || target.id() == null) {
            statusBannerLabel.setText("Select a voucher to cancel [Alt+X]");
            return commandRegistry.currentGeneration();
        }
        JTextField reasonField = new JTextField("Cancelled by operator", 26);
        this.activeReasonInputField = reasonField;
        JPanel body = new JPanel(new BorderLayout(6, 6));
        body.setBackground(BrandSwingTheme.WHITE);
        body.add(
            new JLabel("Cancel voucher " + nonNull(target.voucherTypeName()) + " #" + nonNull(target.voucherNumber())
                + "? Number will be retained with \u20B9 0.00 GL impact."),
            BorderLayout.NORTH
        );
        JPanel rRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        rRow.setBackground(BrandSwingTheme.WHITE);
        rRow.add(new JLabel("Cancel Reason:"));
        rRow.add(reasonField);
        body.add(rRow, BorderLayout.CENTER);

        Runnable confirmCancel = () -> {
            String reason = reasonField.getText().trim();
            if (sessionCoordinator != null && epochGuard.activeCompanyId() != null) {
                UUID cid = epochGuard.activeCompanyId();
                String ifMatch = "\"v" + Math.max(1L, target.versionNo()) + "\"";
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard,
                    snap,
                    sessionCoordinator.apiClient().cancelVoucher(cid, target.id(), reason, ifMatch, UUID.randomUUID()),
                    resp -> {
                        dayBookPanel.markVoucherCancelledInPlace(target.id(), resp.body().versionNo());
                        closeModal("journal.postConfirm");
                        commandRegistry.markMutationCompleted("journal.post");
                        commandRegistry.markMutationCompleted("daybook.cancel");
                        statusBannerLabel.setText("Voucher #" + target.voucherNumber() + " cancelled (number retained)");
                    },
                    err -> {
                        closeModal("journal.postConfirm");
                        commandRegistry.markMutationCompleted("journal.post");
                        commandRegistry.markMutationCompleted("daybook.cancel");
                        statusBannerLabel.setText("Cancel failed: " + extractErrorMessage(err));
                        openErrorRecoverableModal(extractErrorMessage(err), false, null);
                    },
                    null
                );
                return;
            }
            dayBookPanel.markVoucherCancelledInPlace(target.id(), target.versionNo() + 1);
            closeModal("journal.postConfirm");
            commandRegistry.markMutationCompleted("journal.post");
            commandRegistry.markMutationCompleted("daybook.cancel");
            statusBannerLabel.setText("Voucher #" + target.voucherNumber() + " cancelled (number retained)");
        };
        this.activeModalAcceptHandler = confirmCancel;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "journal.postConfirm", "en-GB", "journal.post", "Cancel Voucher", 'y', 'Y',
                KeyStroke.getKeyStroke("ctrl shift X"), StateTokenRole.ACTION_DANGER,
                "mc.icon.delete", "voucher.post", () -> true, confirmCancel
            ),
            new ModalActionSpec(
                "journal.postConfirm", "en-GB", "editor.close", "Return", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.back", "authenticated", () -> true,
                () -> {
                    commandRegistry.markMutationCompleted("journal.post");
                    commandRegistry.markMutationCompleted("daybook.cancel");
                    closeModal("journal.postConfirm");
                }
            )
        );
        return openModal("journal.postConfirm", "Cancel Voucher? [Alt+X]", body, specs);
    }

    public long openDeleteVoucherConfirmModal(VoucherSummaryDto target) {
        commandRegistry.markMutationCompleted("daybook.delete");
        if (target == null || target.id() == null) {
            statusBannerLabel.setText("Select a voucher to delete [Alt+D]");
            return commandRegistry.currentGeneration();
        }
        JPanel body = new JPanel(new BorderLayout(6, 6));
        body.setBackground(BrandSwingTheme.WHITE);
        body.add(
            new JLabel("Permanently delete voucher " + nonNull(target.voucherTypeName())
                + " #" + nonNull(target.voucherNumber()) + " (" + nonNull(target.status()) + ")?"),
            BorderLayout.CENTER
        );

        Runnable confirmDelete = () -> {
            if (sessionCoordinator != null && epochGuard.activeCompanyId() != null) {
                UUID cid = epochGuard.activeCompanyId();
                String ifMatch = "\"v" + Math.max(1L, target.versionNo()) + "\"";
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard,
                    snap,
                    sessionCoordinator.apiClient().deleteVoucher(cid, target.id(), ifMatch, UUID.randomUUID()),
                    ignored -> {
                        dayBookPanel.removeDeletedVoucherInPlace(target.id());
                        if (target.id().equals(voucherEntryPanel.loadedVoucherId())) {
                            voucherEntryPanel.prepareNewBlankVoucher(activeContextDate, activeVoucherType(), null);
                            sessionCoordinator.clearActiveVoucherContext();
                            voucherDraftDirty = false;
                        }
                        closeModal("journal.postConfirm");
                        commandRegistry.markMutationCompleted("daybook.delete");
                        statusBannerLabel.setText("Deleted voucher #" + target.voucherNumber());
                    },
                    err -> {
                        closeModal("journal.postConfirm");
                        commandRegistry.markMutationCompleted("daybook.delete");
                        String msg = extractErrorMessage(err);
                        statusBannerLabel.setText("Delete blocked: " + msg);
                        openErrorRecoverableModal(msg, false, null);
                    },
                    null
                );
                return;
            }
            dayBookPanel.removeDeletedVoucherInPlace(target.id());
            closeModal("journal.postConfirm");
            commandRegistry.markMutationCompleted("daybook.delete");
            statusBannerLabel.setText("Deleted voucher #" + target.voucherNumber());
        };
        this.activeModalAcceptHandler = confirmDelete;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "journal.postConfirm", "en-GB", "editor.discard", "Delete", 'd', 'D',
                KeyStroke.getKeyStroke("ctrl shift D"), StateTokenRole.ACTION_DANGER,
                "mc.icon.delete", "voucher.create", () -> true, confirmDelete
            ),
            new ModalActionSpec(
                "journal.postConfirm", "en-GB", "editor.close", "Return", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.back", "authenticated", () -> true,
                () -> {
                    commandRegistry.markMutationCompleted("daybook.delete");
                    closeModal("journal.postConfirm");
                }
            )
        );
        return openModal("journal.postConfirm", "Delete Voucher? [Alt+D]", body, specs);
    }

    public long openApprovalQueueApproveModal(VoucherSummaryDto voucher, boolean defaultPostImmediately) {
        JTextField remarksField = new JTextField("Approved by checker", 26);
        JCheckBox postImmediatelyBox = new JCheckBox("Post immediately (atomic Approve & Post)", defaultPostImmediately);
        postImmediatelyBox.setBackground(BrandSwingTheme.WHITE);
        this.activeReasonInputField = remarksField;
        this.activePostImmediatelyCheckBox = postImmediatelyBox;

        JPanel body = new JPanel(new GridLayout(3, 1, 4, 4));
        body.setBackground(BrandSwingTheme.WHITE);
        body.add(new JLabel("Approve " + nonNull(voucher.voucherTypeName()) + " #" + nonNull(voucher.voucherNumber())
            + " | Maker: " + nonNull(voucher.createdByName())));
        JPanel rRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        rRow.setBackground(BrandSwingTheme.WHITE);
        rRow.add(new JLabel("Approval Remarks:"));
        rRow.add(remarksField);
        body.add(rRow);
        body.add(postImmediatelyBox);

        Runnable confirmApprove = () -> {
            closeModal("journal.approveConfirm");
            commandRegistry.markMutationCompleted("journal.approve");
            reportsExplorerPanel.executeApproveVoucherDirect(
                voucher,
                postImmediatelyBox.isSelected(),
                remarksField.getText().trim()
            );
        };
        this.activeModalAcceptHandler = confirmApprove;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "journal.approveConfirm", "en-GB", "journal.approve", "Approve", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.approve-shield", "voucher.approve", () -> true, confirmApprove
            ),
            new ModalActionSpec(
                "journal.approveConfirm", "en-GB", "editor.close", "Return", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.back", "authenticated", () -> true,
                () -> closeModal("journal.approveConfirm")
            )
        );
        return openModal("journal.approveConfirm", "Approve Four-Eyes Voucher", body, specs);
    }

    public long openApprovalQueueRejectModal(VoucherSummaryDto voucher) {
        JTextField reasonField = new JTextField("", 28);
        JLabel errLabel = new JLabel(" ");
        errLabel.setForeground(BrandSwingTheme.ERROR);
        this.activeReasonInputField = reasonField;

        JPanel body = new JPanel(new GridLayout(3, 1, 4, 4));
        body.setBackground(BrandSwingTheme.WHITE);
        body.add(new JLabel("Reject " + nonNull(voucher.voucherTypeName()) + " #" + nonNull(voucher.voucherNumber())
            + " (Reason is mandatory):"));
        JPanel rRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        rRow.setBackground(BrandSwingTheme.WHITE);
        rRow.add(new JLabel("Rejection Reason:"));
        rRow.add(reasonField);
        body.add(rRow);
        body.add(errLabel);

        Runnable confirmReject = () -> {
            String reason = reasonField.getText().trim();
            if (reason.isEmpty()) {
                errLabel.setText("Rejection reason is required.");
                statusBannerLabel.setText("Rejection reason is mandatory.");
                return;
            }
            closeModal("journal.approveConfirm");
            reportsExplorerPanel.executeRejectVoucherDirect(voucher, reason);
        };
        this.activeModalAcceptHandler = confirmReject;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "journal.approveConfirm", "en-GB", "editor.discard", "Reject", 'x', 'X',
                KeyStroke.getKeyStroke("ctrl shift X"), StateTokenRole.ACTION_DANGER,
                "mc.icon.close", "voucher.approve", () -> true, confirmReject
            ),
            new ModalActionSpec(
                "journal.approveConfirm", "en-GB", "editor.close", "Return", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.back", "authenticated", () -> true,
                () -> closeModal("journal.approveConfirm")
            )
        );
        return openModal("journal.approveConfirm", "Reject Voucher [Alt+R]", body, specs);
    }

    public long openDayBookVoucherTypeFilterModal() {
        List<MasterDtos.VoucherTypeDto> types = voucherEntryPanel.loadedVoucherTypes();
        DefaultListModel<String> model = new DefaultListModel<>();
        model.addElement("All Voucher Types");
        for (MasterDtos.VoucherTypeDto vt : types) {
            model.addElement(vt.name());
        }
        JList<String> list = new JList<>(model);
        list.setSelectedIndex(0);
        JPanel body = new JPanel(new BorderLayout(6, 6));
        body.setPreferredSize(new Dimension(420, 220));
        body.add(new JLabel("Filter Day Book by Voucher Type [F4]:"), BorderLayout.NORTH);
        body.add(new JScrollPane(list), BorderLayout.CENTER);
        Runnable apply = () -> {
            int idx = list.getSelectedIndex();
            if (idx <= 0 || idx - 1 >= types.size()) {
                dayBookPanel.setVoucherTypeFilter(null, null);
            } else {
                MasterDtos.VoucherTypeDto chosen = types.get(idx - 1);
                dayBookPanel.setVoucherTypeFilter(chosen.id(), chosen.name());
            }
            closeModal("report.filters");
            loadDayBookFromServerIfConnected();
        };
        this.activeModalAcceptHandler = apply;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "report.filters", "en-GB", "report.applyFilters", "Apply", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.filter", "voucher.read", () -> true, apply
            ),
            new ModalActionSpec(
                "report.filters", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModal("report.filters")
            )
        );
        return openModal("report.filters", "Day Book Voucher Type Filter [F4]", body, specs);
    }

    private void navigateAdjacentVoucher(String direction) {
        if (VIEW_VOUCHER_ENTRY.equals(activeViewName) && voucherDraftDirty) {
            openEditorDirtyModalWithAction(() -> executeAdjacentVoucherFetch(direction));
            return;
        }
        executeAdjacentVoucherFetch(direction);
    }

    private void executeAdjacentVoucherFetch(String direction) {
        if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            statusBannerLabel.setText("Adjacent voucher [" + direction + "]: connect to server to browse saved vouchers");
            return;
        }
        UUID cid = epochGuard.activeCompanyId();
        UUID currentId = voucherEntryPanel.loadedVoucherId() != null
            ? voucherEntryPanel.loadedVoucherId()
            : sessionCoordinator.activeVoucherId().orElse(null);
        MasterDtos.VoucherTypeDto vt = voucherEntryPanel.activeVoucherTypeDto();
        UUID vtId = vt != null ? vt.id() : null;
        String canonicalCategory = voucherEntryPanel.activeVoucherCategory();
        LocalDate vchDate = parseFlexibleLocalDate(voucherEntryPanel.voucherDateField().getText());
        if (vchDate == null) {
            vchDate = activeContextDate;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            sessionCoordinator.apiClient().getAdjacentVoucher(
                cid, currentId, vtId, canonicalCategory, vchDate, direction
            ),
            adj -> {
                if (adj != null && adj.found() && adj.voucher() != null) {
                    VoucherDto v = adj.voucher();
                    String etag = "\"v" + Math.max(1L, v.versionNo()) + "\"";
                    sessionCoordinator.setActiveVoucherContext(v.id(), etag);
                    voucherEntryPanel.hydrateFromVoucher(v, etag, false);
                    this.activeVoucherType = voucherEntryPanel.activeVoucherTypeName();
                    this.voucherDraftDirty = false;
                    statusBannerLabel.setText(
                        "Loaded " + direction + " voucher: " + nonNull(v.voucherTypeName())
                            + " #" + nonNull(v.voucherNumber())
                    );
                } else {
                    statusBannerLabel.setText("No " + direction.toLowerCase(Locale.ROOT) + " voucher found");
                }
            },
            err -> statusBannerLabel.setText("Adjacent voucher lookup failed: " + extractErrorMessage(err)),
            null
        );
    }

    private void executeRepeatNarration() {
        if (sessionCoordinator != null && epochGuard.activeCompanyId() != null) {
            UUID cid = epochGuard.activeCompanyId();
            MasterDtos.VoucherTypeDto vt = voucherEntryPanel.activeVoucherTypeDto();
            UUID vtId = vt != null ? vt.id() : null;
            String canonicalCategory = voucherEntryPanel.activeVoucherCategory();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                sessionCoordinator.apiClient().getLastNarration(cid, vtId, canonicalCategory, null),
                dto -> {
                    if (dto != null && dto.found() && dto.narration() != null && !dto.narration().isBlank()) {
                        voucherNarrationField.setText(dto.narration());
                        statusBannerLabel.setText("Repeated last narration (" + canonicalCategory + ")");
                    } else if (lastCommittedNarration != null && !lastCommittedNarration.isBlank()) {
                        voucherNarrationField.setText(lastCommittedNarration);
                    } else {
                        statusBannerLabel.setText("No previous narration found for " + canonicalCategory);
                    }
                },
                err -> statusBannerLabel.setText("Repeat narration failed: " + extractErrorMessage(err)),
                null
            );
            return;
        }
        if (lastCommittedNarration != null && !lastCommittedNarration.isBlank()) {
            voucherNarrationField.setText(lastCommittedNarration);
            statusBannerLabel.setText("Repeated last committed narration");
        }
    }

    public long openContextDateDialogModal(LocalDate dateToApply) {
        LocalDate initial = dateToApply == null ? activeContextDate : dateToApply;
        this.contextDateInputField = new JTextField(initial.toString(), 16);
        this.contextDateErrorLabel = new JLabel(" ");
        this.contextDateErrorLabel.setForeground(BrandSwingTheme.ERROR);

        Runnable applyDate = () -> {
            LocalDate parsed = parseFlexibleLocalDate(contextDateInputField.getText());
            if (parsed == null) {
                contextDateErrorLabel.setText("Invalid date. Use YYYY-MM-DD, DD-MM-YYYY, or DD-MMM-YYYY.");
                statusBannerLabel.setText("Invalid date format: " + contextDateInputField.getText());
                return;
            }
            this.activeContextDate = parsed;
            if (sessionCoordinator != null) {
                sessionCoordinator.setActiveVoucherDate(parsed);
            }
            contextDateErrorLabel.setText(" ");
            statusBannerLabel.setText("Date applied: " + parsed);
            closeModal("context.dateDialog");
            refreshActiveViewAfterDateOrPeriodChange();
        };

        this.contextDateInputField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    applyDate.run();
                    e.consume();
                }
            }
        });

        JPanel body = new JPanel(new GridLayout(3, 2, 8, 6));
        body.setBackground(BrandSwingTheme.WHITE);
        body.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        body.add(new JLabel("Current Working Date (F2):"));
        body.add(contextDateInputField);
        body.add(new JLabel("Accepted Formats:"));
        body.add(new JLabel("YYYY-MM-DD, DD-MM-YYYY, DD/MM/YYYY, DD-MMM-YYYY"));
        body.add(new JLabel("Validation:"));
        body.add(contextDateErrorLabel);

        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "context.dateDialog", "en-GB", "context.applyDate", "Apply", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.calendar", "company.read", () -> true,
                applyDate
            ),
            new ModalActionSpec(
                "context.dateDialog", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModal("context.dateDialog")
            )
        );
        this.activeModalAcceptHandler = applyDate;
        long gen = openModal("context.dateDialog", "Change Accounting Date [F2]", body, specs);
        contextDateInputField.requestFocusInWindow();
        return gen;
    }

    public long openReportFiltersModal(LocalDate fromDate, LocalDate toDate, Runnable onApply) {
        LocalDate initialFrom = fromDate == null ? activeReportFromDate : fromDate;
        LocalDate initialTo = toDate == null ? activeReportToDate : toDate;
        this.reportFromDateInputField = new JTextField(initialFrom.toString(), 14);
        this.reportToDateInputField = new JTextField(initialTo.toString(), 14);
        this.reportPeriodErrorLabel = new JLabel(" ");
        this.reportPeriodErrorLabel.setForeground(BrandSwingTheme.ERROR);

        Runnable applyPeriod = () -> {
            LocalDate parsedFrom = parseFlexibleLocalDate(reportFromDateInputField.getText());
            LocalDate parsedTo = parseFlexibleLocalDate(reportToDateInputField.getText());
            if (parsedFrom == null || parsedTo == null) {
                reportPeriodErrorLabel.setText("Invalid From or To date. Use YYYY-MM-DD or DD-MM-YYYY.");
                statusBannerLabel.setText("Invalid period date input");
                return;
            }
            if (parsedTo.isBefore(parsedFrom)) {
                reportPeriodErrorLabel.setText("Period To date (" + parsedTo + ") cannot precede From date (" + parsedFrom + ").");
                statusBannerLabel.setText("Invalid period: To date is before From date");
                return;
            }
            this.activeReportFromDate = parsedFrom;
            this.activeReportToDate = parsedTo;
            if (sessionCoordinator != null) {
                sessionCoordinator.setActivePeriod(parsedFrom, parsedTo);
            }
            reportPeriodErrorLabel.setText(" ");
            if (onApply != null) {
                onApply.run();
            }
            statusBannerLabel.setText("Period applied: " + parsedFrom + " .. " + parsedTo);
            closeModal("report.filters");
            refreshActiveViewAfterDateOrPeriodChange();
        };

        KeyAdapter enterApplies = new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    applyPeriod.run();
                    e.consume();
                }
            }
        };
        this.reportFromDateInputField.addKeyListener(enterApplies);
        this.reportToDateInputField.addKeyListener(enterApplies);

        JPanel body = new JPanel(new GridLayout(3, 2, 8, 6));
        body.setBackground(BrandSwingTheme.WHITE);
        body.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        body.add(new JLabel("Period From [Alt+F2]:"));
        body.add(reportFromDateInputField);
        body.add(new JLabel("Period To:"));
        body.add(reportToDateInputField);
        body.add(new JLabel("Validation:"));
        body.add(reportPeriodErrorLabel);

        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "report.filters", "en-GB", "report.applyFilters", "Apply", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift F"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.filter", "report.read", () -> true,
                applyPeriod
            ),
            new ModalActionSpec(
                "report.filters", "en-GB", "report.clearFilters", "Clear", 'l', 'L',
                KeyStroke.getKeyStroke("alt shift L"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.clear-filter", "report.read", () -> true,
                () -> {
                    this.activeReportFromDate = LocalDate.of(2026, 4, 1);
                    this.activeReportToDate = LocalDate.of(2027, 3, 31);
                    this.reportFromDateInputField.setText("2026-04-01");
                    this.reportToDateInputField.setText("2027-03-31");
                    this.reportPeriodErrorLabel.setText(" ");
                    if (sessionCoordinator != null) {
                        sessionCoordinator.setActivePeriod(activeReportFromDate, activeReportToDate);
                    }
                    statusBannerLabel.setText("Report filters reset to period bounds");
                }
            ),
            new ModalActionSpec(
                "report.filters", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModal("report.filters")
            )
        );
        this.activeModalAcceptHandler = applyPeriod;
        long gen = openModal("report.filters", "Change Period & Report Filter Bounds [Alt+F2]", body, specs);
        reportFromDateInputField.requestFocusInWindow();
        return gen;
    }

    private void refreshActiveViewAfterDateOrPeriodChange() {
        if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
            loadTrialBalanceFromServerIfConnected();
        } else if (VIEW_DAY_BOOK.equals(activeViewName)) {
            loadDayBookFromServerIfConnected();
        } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)) {
            reportsExplorerPanel.loadRouteFromServerIfConnected(
                reportsExplorerPanel.currentRoute(),
                this::loadTrialBalanceFromServerIfConnected
            );
        }
    }

    public long openReportOutputModal(Runnable onPrint, Runnable onExportPdf) {
        Objects.requireNonNull(onPrint, "onPrint must not be null");
        Objects.requireNonNull(onExportPdf, "onExportPdf must not be null");
        List<ModalActionSpec> specs = new ArrayList<>();
        specs.add(new ModalActionSpec(
            "report.output", "en-GB", "report.print", "Print", 'p', 'P',
            KeyStroke.getKeyStroke("ctrl shift P"), StateTokenRole.ACTION_PRIMARY,
            "mc.icon.print", "export", () -> true,
            () -> {
                onPrint.run();
                closeModal("report.output");
            }
        ));
        specs.add(new ModalActionSpec(
            "report.output", "en-GB", "report.export", "Export PDF", 'e', 'E',
            KeyStroke.getKeyStroke("ctrl shift E"), StateTokenRole.ACTION_SECONDARY,
            "mc.icon.export", "export", () -> true,
            () -> {
                onExportPdf.run();
                closeModal("report.output");
            }
        ));
        if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && "REPORT:SCHEDULE_III".equals(reportsExplorerPanel.currentRoute())) {
            specs.add(new ModalActionSpec(
                "report.output", "en-GB", "print.exportExcel", "Export Excel (.xlsx)", 'x', 'X',
                KeyStroke.getKeyStroke("ctrl shift X"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.export", "export", () -> true,
                () -> {
                    executeScheduleIiiExcelExport();
                    closeModal("report.output");
                }
            ));
        }
        specs.add(new ModalActionSpec(
            "report.output", "en-GB", "print.configure", "Configure", 'g', 'G',
            KeyStroke.getKeyStroke("ctrl shift G"), StateTokenRole.ACTION_SECONDARY,
            "mc.icon.configure", "export", () -> true,
            () -> {
                closeModal("report.output");
                openPrintConfigurationModal();
            }
        ));
        specs.add(new ModalActionSpec(
            "report.output", "en-GB", "editor.close", "Close", 'c', 'C',
            KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
            "mc.icon.close", "authenticated", () -> true,
            () -> closeModal("report.output")
        ));
        return openModal("report.output", "Statement Print & PDF Output", List.copyOf(specs));
    }

    public long openRequestUncertainModal(
        boolean statusChecked,
        Runnable onCheckStatus,
        Runnable onRetryOriginal
    ) {
        return openRequestUncertainModal(() -> statusChecked, onCheckStatus, onRetryOriginal);
    }

    public long openRequestUncertainModal(
        BooleanSupplier statusCheckedSupplier,
        Runnable onCheckStatus,
        Runnable onRetryOriginal
    ) {
        Objects.requireNonNull(statusCheckedSupplier, "statusCheckedSupplier must not be null");
        Objects.requireNonNull(onCheckStatus, "onCheckStatus must not be null");
        Objects.requireNonNull(onRetryOriginal, "onRetryOriginal must not be null");
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "request.uncertain", "en-GB", "request.check", "Check status", 'k', 'K',
                KeyStroke.getKeyStroke("ctrl shift K"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.refresh", "authenticated", () -> true,
                onCheckStatus
            ),
            new ModalActionSpec(
                "request.uncertain", "en-GB", "request.retryOriginal", "Retry original", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift R"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.refresh", "authenticated", statusCheckedSupplier,
                () -> {
                    onRetryOriginal.run();
                    commandRegistry.markMutationCompleted("request.retryOriginal");
                    closeModal("request.uncertain");
                }
            ),
            new ModalActionSpec(
                "request.uncertain", "en-GB", "request.details", "Details", 'd', 'D',
                KeyStroke.getKeyStroke("ctrl shift I"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.details", "authenticated", () -> true,
                () -> openMessageDetailsModal(lastDiagnosticMessage)
            ),
            new ModalActionSpec(
                "request.uncertain", "en-GB", "keyboard.open", "Keyboard settings", 'b', 'B',
                KeyStroke.getKeyStroke("ctrl COMMA"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.keyboard", "public", () -> true,
                this::openKeyboardSettingsModal
            )
        );
        return openModal("request.uncertain", "Uncertain Mutation Outcome — Reconcile Before Retry", specs);
    }

    public long openErrorRecoverableModal(String summary, boolean retryable, Runnable onRetry) {
        this.lastDiagnosticMessage = summary == null ? "Recoverable error" : summary;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "error.recoverable", "en-GB", "request.retryOriginal", "Retry", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift R"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.refresh", "authenticated", () -> retryable,
                () -> {
                    if (onRetry != null) {
                        onRetry.run();
                    }
                    commandRegistry.markMutationCompleted("request.retryOriginal");
                    closeModal("error.recoverable");
                }
            ),
            new ModalActionSpec(
                "error.recoverable", "en-GB", "editor.close", "Return", 'u', 'U',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.back", "authenticated", () -> true,
                () -> closeModal("error.recoverable")
            ),
            new ModalActionSpec(
                "error.recoverable", "en-GB", "request.details", "Details", 'd', 'D',
                KeyStroke.getKeyStroke("ctrl shift I"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.details", "authenticated", () -> true,
                () -> openMessageDetailsModal(lastDiagnosticMessage)
            )
        );
        return openModal("error.recoverable", "Operation Error — " + lastDiagnosticMessage, specs);
    }

    public long openMessageDetailsModal(String diagnosticText) {
        this.lastDiagnosticMessage = diagnosticText == null ? "No additional details" : diagnosticText;
        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "message.details", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModal("message.details")
            )
        );
        return openModal("message.details", "Diagnostic Details: " + lastDiagnosticMessage, specs);
    }

    public long openKeyboardSettingsModal() {
        KeyboardPreferenceState current = commandRegistry.preferenceState();
        this.keyboardModeComboBox = new JComboBox<>(ShortcutMode.values());
        this.keyboardModeComboBox.setSelectedItem(current.mode());
        this.keyboardProfileComboBox = new JComboBox<>(new String[]{
            "mc-swing-default-en-gb"
        });
        this.keyboardProfileComboBox.setSelectedItem(
            current.qualifiedProfileId() != null ? current.qualifiedProfileId() : "mc-swing-default-en-gb"
        );
        this.keyboardOverrideCommandBox = new JComboBox<>(new String[]{
            "editor.dirty::journal.saveDraft",
            "journal.approveConfirm::journal.approve",
            "journal.postConfirm::journal.post",
            "editor.dirty::editor.discard",
            "company.pick::company.open",
            "ledger.lookup::ledger.create",
            "ledger.create::ledger.save",
            "company.configure::company.configure",
            "f11.companyFeatures::company.features",
            "search.smartFind::smartFind.toggleScope"
        });
        this.keyboardOverrideChordField = new JTextField(16);
        this.keyboardModalWedgeCheckBox = new JCheckBox(
            "Suppress character-only modal shortcuts during unframed barcode wedge workflow",
            commandRegistry.isUnframedWedgeScannerActive()
        );
        this.keyboardModalWedgeCheckBox.setBackground(BrandSwingTheme.WHITE);
        this.keyboardSettingsErrorLabel = new JLabel(" ");
        this.keyboardSettingsErrorLabel.setForeground(BrandSwingTheme.ERROR);

        Runnable applyKeyboardSettings = () -> {
            ShortcutMode chosenMode = (ShortcutMode) keyboardModeComboBox.getSelectedItem();
            if (chosenMode == null) {
                chosenMode = ShortcutMode.CHARACTER;
            }
            String chosenProfile = String.valueOf(keyboardProfileComboBox.getSelectedItem());
            boolean wedgeActive = keyboardModalWedgeCheckBox.isSelected();
            Map<String, KeyStroke> overrides = new LinkedHashMap<>(commandRegistry.preferenceState().modifierOverrides());
            String customChord = keyboardOverrideChordField.getText() == null
                ? ""
                : keyboardOverrideChordField.getText().trim();
            if (!customChord.isEmpty()) {
                KeyStroke parsedStroke = KeyStroke.getKeyStroke(customChord);
                if (parsedStroke == null) {
                    keyboardSettingsErrorLabel.setText("Invalid Swing KeyStroke syntax: " + customChord);
                    return;
                }
                try {
                    DesktopPreferencesManager.formatCanonicalSwingChord(parsedStroke);
                } catch (IllegalArgumentException ex) {
                    keyboardSettingsErrorLabel.setText(ex.getMessage());
                    return;
                }
                String selectedTarget = String.valueOf(keyboardOverrideCommandBox.getSelectedItem());
                String[] targetParts = selectedTarget.split("::", 2);
                String targetContext = targetParts.length == 2
                    ? targetParts[0]
                    : canonicalContextForOverrideCommand(selectedTarget);
                String targetCommand = targetParts.length == 2 ? targetParts[1] : selectedTarget;
                overrides.put(KeyboardPreferenceState.overrideKey(targetContext, targetCommand), parsedStroke);
            }
            String effectiveProfileId = chosenMode == ShortcutMode.MODIFIER ? chosenProfile : null;
            KeyboardPreferenceState updated = new KeyboardPreferenceState(
                1,
                commandRegistry.preferenceState().ownerPrincipalId(),
                chosenMode,
                "en-GB",
                effectiveProfileId,
                Map.copyOf(overrides)
            );
            try {
                commandRegistry.applyPreferences(updated);
            } catch (RuntimeException ex) {
                keyboardSettingsErrorLabel.setText(extractErrorMessage(ex));
                return;
            }
            commandRegistry.setUnframedWedgeScannerActive(wedgeActive);
            wedgeScannerToggle.setSelected(wedgeActive);
            List<UiPreferencesV2Dto.KeyboardOverrideEntry> wireOverrides = new ArrayList<>();
            for (Map.Entry<String, KeyStroke> entry : overrides.entrySet()) {
                String[] parts = entry.getKey().split("::", 2);
                String cmd = parts.length == 2 ? parts[1] : entry.getKey();
                String ctx = parts.length == 2 && !"modal".equals(parts[0])
                    ? parts[0]
                    : canonicalContextForOverrideCommand(cmd);
                String canonicalChord = DesktopPreferencesManager.formatCanonicalSwingChord(entry.getValue());
                wireOverrides.add(new UiPreferencesV2Dto.KeyboardOverrideEntry(ctx, cmd, canonicalChord));
            }
            UiPreferencesV2Dto.KeyboardWireValue wireKeyboard = new UiPreferencesV2Dto.KeyboardWireValue(
                1,
                chosenMode,
                "en-GB",
                effectiveProfileId,
                wireOverrides
            );
            preferencesManager.saveLocalDesktopOverride(
                preferencesManager.effectiveAppearanceChoice(),
                preferencesManager.effectiveTextScalePercent(),
                wireKeyboard
            );
            keyboardSettingsErrorLabel.setText(" ");
            statusBannerLabel.setText(
                "Keyboard settings applied (" + chosenMode + ", profile=" + effectiveProfileId + ", wedge=" + wedgeActive + ")"
            );
            closeModal("keyboard.settings");
        };

        JPanel body = new JPanel(new GridLayout(6, 2, 8, 6));
        body.setBackground(BrandSwingTheme.WHITE);
        body.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        body.add(new JLabel("Modal Shortcut Mode (CHARACTER / MODIFIER / OFF):"));
        body.add(keyboardModeComboBox);
        body.add(new JLabel("Shortcut Profile:"));
        body.add(keyboardProfileComboBox);
        body.add(new JLabel("Override Command:"));
        body.add(keyboardOverrideCommandBox);
        body.add(new JLabel("Custom KeyStroke (optional, e.g. 'ctrl shift S'):"));
        body.add(keyboardOverrideChordField);
        body.add(new JLabel("Barcode Wedge Safety:"));
        body.add(keyboardModalWedgeCheckBox);
        body.add(new JLabel("Validation:"));
        body.add(keyboardSettingsErrorLabel);

        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "keyboard.settings", "en-GB", "keyboard.apply", "Apply", 'a', 'A',
                KeyStroke.getKeyStroke("ctrl shift A"), StateTokenRole.ACTION_PRIMARY,
                null, "public", () -> true,
                applyKeyboardSettings
            ),
            new ModalActionSpec(
                "keyboard.settings", "en-GB", "keyboard.defaults", "Reset defaults", 'd', 'D',
                KeyStroke.getKeyStroke("ctrl shift D"), StateTokenRole.ACTION_SECONDARY,
                null, "public", () -> true,
                () -> {
                    KeyboardPreferenceState defaults = KeyboardPreferenceState.defaults(
                        commandRegistry.preferenceState().ownerPrincipalId()
                    );
                    commandRegistry.applyPreferences(defaults);
                    commandRegistry.setUnframedWedgeScannerActive(false);
                    keyboardModeComboBox.setSelectedItem(defaults.mode());
                    keyboardProfileComboBox.setSelectedItem("mc-swing-default-en-gb");
                    keyboardOverrideChordField.setText("");
                    keyboardModalWedgeCheckBox.setSelected(false);
                    wedgeScannerToggle.setSelected(false);
                    keyboardSettingsErrorLabel.setText(" ");
                    statusBannerLabel.setText("Keyboard preferences reset to defaults");
                }
            ),
            new ModalActionSpec(
                "keyboard.settings", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModal("keyboard.settings")
            )
        );
        this.activeModalAcceptHandler = applyKeyboardSettings;
        return openModal("keyboard.settings", "Keyboard Mode & Shortcut Remapping", body, specs);
    }

    public long openSmartFindModal() {
        this.smartFindSearchField = new JTextField(28);
        this.smartFindResultsModel = new DefaultListModel<>();
        this.smartFindResultsList = new JList<>(smartFindResultsModel);
        this.smartFindResultsList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.smartFindResultsList.setVisibleRowCount(9);
        this.smartFindScopeLabel = new JLabel(formatSmartFindScopeLabel());
        this.smartFindScopeLabel.setForeground(BrandSwingTheme.FOLD);

        this.smartFindSearchField.getDocument().addDocumentListener(new SimpleDocumentListener(
            () -> executeSmartFindQuery(smartFindSearchField.getText())
        ));
        this.smartFindSearchField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_DOWN) {
                    moveListSelection(smartFindResultsList, 1);
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_UP) {
                    moveListSelection(smartFindResultsList, -1);
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    activateSelectedSmartFindHit();
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_S && e.isAltDown()) {
                    toggleSmartFindScope();
                    e.consume();
                }
            }
        });
        this.smartFindResultsList.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    activateSelectedSmartFindHit();
                    e.consume();
                }
            }
        });

        JPanel body = new JPanel(new BorderLayout(6, 6));
        body.setBackground(BrandSwingTheme.WHITE);
        body.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        JPanel top = new JPanel(new BorderLayout(6, 4));
        top.setBackground(BrandSwingTheme.WHITE);
        top.add(new JLabel("SmartFind:"), BorderLayout.WEST);
        top.add(smartFindSearchField, BorderLayout.CENTER);
        top.add(smartFindScopeLabel, BorderLayout.SOUTH);
        body.add(top, BorderLayout.NORTH);
        body.add(new JScrollPane(smartFindResultsList), BorderLayout.CENTER);

        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "search.smartFind", "en-GB", "screen.accept", "Open", 'o', 'O',
                KeyStroke.getKeyStroke("ctrl shift O"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.search", "authenticated", () -> !smartFindHits.isEmpty(),
                this::activateSelectedSmartFindHit
            ),
            new ModalActionSpec(
                "search.smartFind", "en-GB", "smartFind.toggleScope", "Toggle Scope [Alt+S]", 's', 'S',
                KeyStroke.getKeyStroke("alt shift S"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.filter", "authenticated", () -> true,
                this::toggleSmartFindScope
            ),
            new ModalActionSpec(
                "search.smartFind", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModal("search.smartFind")
            )
        );
        this.activeModalAcceptHandler = this::activateSelectedSmartFindHit;
        long gen = openModal("search.smartFind", "SmartFind Global Search [Alt+F / Ctrl+F]", body, specs);
        executeSmartFindQuery("");
        smartFindSearchField.requestFocusInWindow();
        return gen;
    }

    public void toggleSmartFindScope() {
        this.smartFindScope = "ACTIVE".equals(smartFindScope) ? "ALL_OPEN_COMPANIES" : "ACTIVE";
        if (smartFindScopeLabel != null) {
            smartFindScopeLabel.setText(formatSmartFindScopeLabel());
        }
        String query = smartFindSearchField != null ? smartFindSearchField.getText() : "";
        executeSmartFindQuery(query);
        statusBannerLabel.setText("SmartFind scope: " + smartFindScope);
    }

    private String formatSmartFindScopeLabel() {
        return "ACTIVE".equals(smartFindScope)
            ? "Scope: Active Company [Press Alt+S for All Open Companies]"
            : "Scope: All Open Companies [Press Alt+S for Active Company]";
    }

    public void executeSmartFindQuery(String rawQuery) {
        String query = rawQuery == null ? "" : rawQuery.trim();
        if (sessionCoordinator != null && epochGuard.activeCompanyId() != null) {
            UUID cid = epochGuard.activeCompanyId();
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                sessionCoordinator.apiClient().smartFind(cid, query, smartFindScope, 20),
                node -> {
                    List<SmartFindHit> parsed = parseSmartFindHits(node);
                    populateSmartFindResults(parsed);
                    statusBannerLabel.setText("SmartFind returned " + parsed.size() + " results (" + smartFindScope + ")");
                },
                err -> {
                    populateSmartFindResults(buildOfflineSmartFindHits(query));
                    statusBannerLabel.setText("SmartFind fallback (" + extractErrorMessage(err) + ")");
                },
                null
            );
            return;
        }
        populateSmartFindResults(buildOfflineSmartFindHits(query));
    }

    private List<SmartFindHit> parseSmartFindHits(JsonNode root) {
        List<SmartFindHit> hits = new ArrayList<>();
        if (root == null || root.isMissingNode() || root.isNull()) {
            return hits;
        }
        JsonNode array = root.isArray() ? root : root.path("items");
        if (!array.isArray()) {
            array = root.path("results");
        }
        if (array.isArray()) {
            for (JsonNode item : array) {
                String entityType = item.path("entityType").asText(item.path("type").asText("RESULT"));
                String title = item.path("name").asText(item.path("title").asText(item.path("label").asText("")));
                String subtitle = item.path("subtitle").asText(item.path("code").asText(""));
                String route = item.path("route").asText(item.path("deepLink").asText(""));
                UUID companyId = null;
                String companyIdRaw = item.path("companyId").asText("");
                if (!companyIdRaw.isBlank()) {
                    try {
                        companyId = UUID.fromString(companyIdRaw);
                    } catch (IllegalArgumentException ignored) {
                        companyId = null;
                    }
                }
                if (!title.isBlank()) {
                    hits.add(new SmartFindHit(entityType, title, subtitle, route, companyId));
                }
            }
        }
        return hits;
    }

    private List<SmartFindHit> buildOfflineSmartFindHits(String query) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<SmartFindHit> all = new ArrayList<>();
        all.add(new SmartFindHit("REPORT", "Trial Balance", "Accounting Report", "/app/reports/trial-balance", epochGuard.activeCompanyId()));
        all.add(new SmartFindHit("REPORT", "Balance Sheet", "Financial Statement", "/app/reports/balance-sheet", epochGuard.activeCompanyId()));
        all.add(new SmartFindHit("REPORT", "Day Book", "Voucher Register", "/app/daybook", epochGuard.activeCompanyId()));
        all.add(new SmartFindHit("LEDGER", "Sales Account", "Direct Incomes", "/app/masters/ledgers", epochGuard.activeCompanyId()));
        all.add(new SmartFindHit("LEDGER", "Cash", "Cash-in-Hand", "/app/masters/ledgers", epochGuard.activeCompanyId()));
        all.add(new SmartFindHit("STATUTORY", "GSTR-1 Outward Supplies", "GST Return", "/app/gst/gstr-1", epochGuard.activeCompanyId()));
        for (CompanyDto comp : loadedCompanies) {
            all.add(new SmartFindHit("COMPANY", comp.legalName(), comp.code(), "/app/companies", comp.id()));
        }
        List<SmartFindHit> filtered = new ArrayList<>();
        for (SmartFindHit hit : all) {
            if (needle.isEmpty() || fuzzyMatches(hit.entityType() + " " + hit.title() + " " + hit.subtitle() + " " + hit.route(), needle)) {
                filtered.add(hit);
            }
        }
        return filtered;
    }

    private void populateSmartFindResults(List<SmartFindHit> hits) {
        this.smartFindHits = List.copyOf(hits);
        if (smartFindResultsModel != null) {
            smartFindResultsModel.clear();
            for (SmartFindHit hit : smartFindHits) {
                String line = "[" + hit.entityType() + "] " + hit.title()
                    + (hit.subtitle() != null && !hit.subtitle().isBlank() ? " — " + hit.subtitle() : "");
                smartFindResultsModel.addElement(line);
            }
            if (!smartFindHits.isEmpty() && smartFindResultsList != null) {
                smartFindResultsList.setSelectedIndex(0);
            }
        }
    }

    public boolean activateSelectedSmartFindHit() {
        if (smartFindHits.isEmpty()) {
            return false;
        }
        int idx = smartFindResultsList != null && smartFindResultsList.getSelectedIndex() >= 0
            ? smartFindResultsList.getSelectedIndex()
            : 0;
        if (idx >= smartFindHits.size()) {
            idx = 0;
        }
        SmartFindHit hit = smartFindHits.get(idx);
        closeModal("search.smartFind");
        navigateToSmartFindHit(hit);
        return true;
    }

    private void navigateToSmartFindHit(SmartFindHit hit) {
        if (hit.companyId() != null && !hit.companyId().equals(epochGuard.activeCompanyId())) {
            loadedCompanies.stream()
                .filter(c -> hit.companyId().equals(c.id()))
                .findFirst()
                .ifPresent(this::activateSelectedCompany);
        }
        String route = hit.route() == null ? "" : hit.route().toLowerCase(Locale.ROOT);
        String type = hit.entityType() == null ? "" : hit.entityType().toUpperCase(Locale.ROOT);
        if (route.contains("trial-balance")) {
            showView(VIEW_TRIAL_BALANCE);
            loadTrialBalanceFromServerIfConnected();
        } else if (route.contains("balance-sheet")) {
            reportsExplorerPanel.activateRoute("REPORT:BALANCE_SHEET", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
        } else if (route.contains("daybook") || route.contains("day-book")) {
            showView(VIEW_DAY_BOOK);
            loadDayBookFromServerIfConnected();
        } else if ("GST_REGISTRATION".equals(type) || route.contains("gst-registration")) {
            mastersPanel.activateRoute("STATUTORY_ALTER:GST_REGISTRATIONS");
            showView(VIEW_MASTERS);
        } else if ("TDS_NATURE".equals(type) || route.contains("tds-nature")) {
            mastersPanel.activateRoute("STATUTORY_ALTER:TDS_NATURE");
            showView(VIEW_MASTERS);
        } else if (route.contains("voucher") || "VOUCHER".equals(type)) {
            showView(VIEW_VOUCHER_ENTRY);
        } else if (route.contains("gstr-2b") || route.contains("gstr2b")) {
            reportsExplorerPanel.activateRoute("STAT_REPORT:GSTR_2B", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
        } else if (route.contains("gstr-3b") || route.contains("gstr3b")) {
            reportsExplorerPanel.activateRoute("STAT_REPORT:GSTR_3B", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
        } else if (route.contains("gstr-9") || route.contains("gstr9")) {
            reportsExplorerPanel.activateRoute("STAT_REPORT:GSTR_9", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
        } else if (route.contains("/ims") || route.contains("ims")) {
            reportsExplorerPanel.activateRoute("STAT_REPORT:IMS", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
        } else if (route.contains("eway") || route.contains("e-way")) {
            reportsExplorerPanel.activateRoute("STAT_REPORT:EWAY_BILL", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
        } else if (route.contains("einvoice") || route.contains("e-invoice")) {
            reportsExplorerPanel.activateRoute("STAT_REPORT:EINVOICE", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
        } else if (route.contains("uncertain")) {
            reportsExplorerPanel.activateRoute("STAT_REPORT:GST_UNCERTAIN", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
        } else if (route.contains("hsn")) {
            reportsExplorerPanel.activateRoute("STAT_REPORT:HSN_SUMMARY", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
        } else if (route.contains("27eq") || route.contains("tcs")) {
            reportsExplorerPanel.activateRoute("STAT_REPORT:TCS_27EQ", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
        } else if (route.contains("26q") || route.contains("tds")) {
            reportsExplorerPanel.activateRoute("STAT_REPORT:TDS_26Q", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
        } else if (route.contains("edit-log") || route.contains("editlog")) {
            reportsExplorerPanel.activateRoute("AUDIT:EDIT_LOG", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
        } else if (route.contains("quarantine") || route.contains("hash-chain") || route.contains("audit")) {
            reportsExplorerPanel.activateRoute("AUDIT:HASH_CHAIN", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
        } else if (route.contains("gst") || "STATUTORY".equals(type)) {
            reportsExplorerPanel.activateRoute("STAT_REPORT:GSTR_1", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
        } else if (route.contains("stock") || "STOCK_ITEM".equals(type)) {
            mastersPanel.activateRoute("MASTER_ALTER:STOCK_ITEM");
            showView(VIEW_MASTERS);
        } else if (route.contains("group") || "GROUP".equals(type)) {
            mastersPanel.activateRoute("MASTER_ALTER:GROUP");
            showView(VIEW_MASTERS);
        } else if (route.contains("ledger") || "LEDGER".equals(type)) {
            mastersPanel.activateRoute("MASTER_ALTER:LEDGER");
            showView(VIEW_MASTERS);
        } else if (route.contains("compan") || "COMPANY".equals(type)) {
            showView(VIEW_COMPANY_SELECTOR);
        } else {
            showView(VIEW_GATEWAY);
        }
        statusBannerLabel.setText("SmartFind navigated to " + hit.title() + " (" + hit.route() + ")");
    }

    public long openCommandsMenuModal() {
        this.commandsMenuSearchField = new JTextField(28);
        this.commandsMenuResultsModel = new DefaultListModel<>();
        this.commandsMenuResultsList = new JList<>(commandsMenuResultsModel);
        this.commandsMenuResultsList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.commandsMenuResultsList.setVisibleRowCount(10);
        refreshCommandsMenuList("");

        this.commandsMenuSearchField.getDocument().addDocumentListener(new SimpleDocumentListener(
            () -> refreshCommandsMenuList(commandsMenuSearchField.getText())
        ));
        this.commandsMenuSearchField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_DOWN) {
                    moveListSelection(commandsMenuResultsList, 1);
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_UP) {
                    moveListSelection(commandsMenuResultsList, -1);
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    executeSelectedCommandPaletteEntry();
                    e.consume();
                }
            }
        });
        this.commandsMenuResultsList.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    executeSelectedCommandPaletteEntry();
                    e.consume();
                }
            }
        });

        JPanel body = new JPanel(new BorderLayout(6, 6));
        body.setBackground(BrandSwingTheme.WHITE);
        body.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        JPanel top = new JPanel(new BorderLayout(6, 0));
        top.setBackground(BrandSwingTheme.WHITE);
        top.add(new JLabel("Command:"), BorderLayout.WEST);
        top.add(commandsMenuSearchField, BorderLayout.CENTER);
        body.add(top, BorderLayout.NORTH);
        body.add(new JScrollPane(commandsMenuResultsList), BorderLayout.CENTER);

        List<ModalActionSpec> specs = List.of(
            new ModalActionSpec(
                "commands.menu", "en-GB", "screen.accept", "Run", 'r', 'R',
                KeyStroke.getKeyStroke("ctrl shift R"), StateTokenRole.ACTION_PRIMARY,
                "mc.icon.search", "authenticated", () -> !commandsMenuFiltered.isEmpty(),
                this::executeSelectedCommandPaletteEntry
            ),
            new ModalActionSpec(
                "commands.menu", "en-GB", "editor.close", "Close", 'c', 'C',
                KeyStroke.getKeyStroke("ctrl shift C"), StateTokenRole.ACTION_SECONDARY,
                "mc.icon.close", "authenticated", () -> true,
                () -> closeModal("commands.menu")
            )
        );
        this.activeModalAcceptHandler = this::executeSelectedCommandPaletteEntry;
        long gen = openModal("commands.menu", "Commands Menu — 13 Canonical Actions [Ctrl+K]", body, specs);
        commandsMenuSearchField.requestFocusInWindow();
        return gen;
    }

    private List<CommandPaletteEntry> buildCanonicalCommandsMenuEntries() {
        boolean hasCompany = epochGuard.activeCompanyId() != null;
        boolean inVoucher = VIEW_VOUCHER_ENTRY.equals(activeViewName);
        return List.of(
            new CommandPaletteEntry("nav.goTo", "Go To... [Alt+G]", () -> true, () -> openGoToLauncherModal(false)),
            new CommandPaletteEntry("nav.switchTo", "Switch To... [Ctrl+G]", () -> true, () -> openGoToLauncherModal(true)),
            new CommandPaletteEntry("search.smartFind", "SmartFind Global Search [Alt+F / Ctrl+F]", () -> true, this::openSmartFindModal),
            new CommandPaletteEntry("context.date", "Change Working Date [F2]", () -> true, () -> openContextDateDialogModal(activeContextDate)),
            new CommandPaletteEntry("context.period", "Change Accounting Period [Alt+F2]", () -> true, () -> openReportFiltersModal(activeReportFromDate, activeReportToDate, null)),
            new CommandPaletteEntry("company.features", "F11: Company Features", () -> hasCompany || !loadedCompanies.isEmpty(), this::openF11CompanyFeaturesModal),
            new CommandPaletteEntry("company.configure", "F12: Screen Configuration", () -> hasCompany || !loadedCompanies.isEmpty(), this::openF12ConfigureModal),
            new CommandPaletteEntry("journal.saveDraft", "Save Voucher Draft [Ctrl+S]", () -> inVoucher, () -> submitVoucherSaveOrAccept(null, null, "journal.saveDraft")),
            new CommandPaletteEntry("journal.approve", "Approve Voucher (Four-Eyes)", () -> inVoucher, () -> openApproveConfirmationModal(() -> statusBannerLabel.setText("Approved"))),
            new CommandPaletteEntry("journal.post", "Post Voucher to Ledger", () -> inVoucher, () -> openPostConfirmationModal(() -> statusBannerLabel.setText("Posted"))),
            new CommandPaletteEntry("report.output", "Print / Export Statement [Ctrl+P]", () -> true, () -> openReportOutputModal(this::executeDefaultPrintDispatch, this::executeDefaultPdfExportDispatch)),
            new CommandPaletteEntry("keyboard.open", "Keyboard Settings & Remapping [Ctrl+,]", () -> true, this::openKeyboardSettingsModal),
            new CommandPaletteEntry("company.shut", "Shut Active Company [Ctrl+F3]", () -> hasCompany, this::triggerShutActiveCompany)
        );
    }

    private void refreshCommandsMenuList(String rawQuery) {
        String needle = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);
        List<CommandPaletteEntry> matched = new ArrayList<>();
        for (CommandPaletteEntry entry : buildCanonicalCommandsMenuEntries()) {
            if (needle.isEmpty() || fuzzyMatches(entry.commandId() + " " + entry.label(), needle)) {
                matched.add(entry);
            }
        }
        this.commandsMenuFiltered = List.copyOf(matched);
        if (commandsMenuResultsModel != null) {
            commandsMenuResultsModel.clear();
            for (CommandPaletteEntry entry : matched) {
                String suffix = entry.enabledPredicate().getAsBoolean() ? "" : " (unavailable)";
                commandsMenuResultsModel.addElement(entry.label() + suffix);
            }
            if (!matched.isEmpty() && commandsMenuResultsList != null) {
                commandsMenuResultsList.setSelectedIndex(0);
            }
        }
    }

    public boolean executeSelectedCommandPaletteEntry() {
        if (commandsMenuFiltered.isEmpty()) {
            return false;
        }
        int idx = commandsMenuResultsList != null && commandsMenuResultsList.getSelectedIndex() >= 0
            ? commandsMenuResultsList.getSelectedIndex()
            : 0;
        if (idx >= commandsMenuFiltered.size()) {
            idx = 0;
        }
        CommandPaletteEntry entry = commandsMenuFiltered.get(idx);
        if (!entry.enabledPredicate().getAsBoolean()) {
            statusBannerLabel.setText("Command unavailable in current context: " + entry.label());
            return false;
        }
        closeModal("commands.menu");
        entry.handler().run();
        return true;
    }

    private JButton createNavButton(String text, String targetView, StateTokenRole role) {
        JButton btn = theme.createStyledActionButton(text, role);
        btn.addActionListener(e -> showView(targetView));
        return btn;
    }

    private void bindAllShellAndWorkflowShortcuts(JPanel shellContent) {
        Map<String, Runnable> h = new LinkedHashMap<>();
        h.put("help.open", this::openContextualHelpForCurrentScreen);
        h.put("report.toggleDetailed", () -> {
            reportDetailedMode = !reportDetailedMode;
            reportDetailModeBadge.setText(reportDetailedMode ? "Detailed" : "Condensed");
            if (VIEW_MASTERS.equals(activeViewName)) {
                mastersPanel.toggleCoaDetailedExpanded();
            } else if (VIEW_DAY_BOOK.equals(activeViewName)) {
                dayBookPanel.setDetailedMode(reportDetailedMode);
            } else if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
                if (lastTrialBalanceReport != null) {
                    populateTrialBalanceReport(lastTrialBalanceReport);
                }
                statusBannerLabel.setText(
                    reportDetailedMode ? "Trial Balance: Detailed [Alt+F1]" : "Trial Balance: Condensed [Alt+F1]"
                );
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && reportsExplorerPanel.isAnalyticalReportRouteActive()) {
                reportsExplorerPanel.toggleDetailedMode();
            }
        });
        h.put("context.date", () -> {
            statusBannerLabel.setText("Change Date [F2]");
            openContextDateDialogModal(activeContextDate);
        });
        h.put("context.period", () -> {
            statusBannerLabel.setText("Change Period [Alt+F2]");
            openReportFiltersModal(activeReportFromDate, activeReportToDate, null);
        });
        h.put("company.open", () -> showView(VIEW_COMPANY_SELECTOR));
        h.put("company.select", () -> showView(VIEW_COMPANY_SELECTOR));
        h.put("company.shut", this::triggerShutActiveCompany);
        h.put("company.features", this::openF11CompanyFeaturesModal);
        h.put("company.configure", this::openF12ConfigureModal);
        h.put("nav.goTo", () -> openGoToLauncherModal(false));
        h.put("nav.switchTo", () -> openGoToLauncherModal(true));
        h.put("search.smartFind", this::openSmartFindModal);
        h.put("commands.menu", this::openCommandsMenuModal);
        h.put("shell.calculator", () -> statusBannerLabel.setText(
            "Calculator [Ctrl+N / Alt+N] ready — last result: \u20B9 " + lastCalculatorResult
        ));
        h.put("editor.close", this::handleEscapeKey);
        h.put("app.quitOrBack", this::handleEscapeKey);

        // Top Bar Alt+K/Y/Z/O/E/M/P dropdown triggers
        h.put("menu.company", () -> openTopMenuDropdown("COMPANY"));
        h.put("menu.data", () -> openTopMenuDropdown("DATA"));
        h.put("menu.exchange", () -> openTopMenuDropdown("EXCHANGE"));
        h.put("menu.import", () -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)) {
                String route = reportsExplorerPanel.currentRoute();
                if ("STAT_REPORT:GSTR_2B".equals(route) || "STAT_REPORT:IMS".equals(route)
                    || "STAT_REPORT:EINVOICE".equals(route) || "STAT_REPORT:EWAY_BILL".equals(route)) {
                    reportsExplorerPanel.triggerStatutoryImport();
                    return;
                }
                if ("BANKING:BRS".equals(route)) {
                    openBankStatementImportModal();
                    return;
                }
                if ("BANKING:OCR_STAGING".equals(route)) {
                    openOcrStageDocumentModal();
                    return;
                }
            }
            openTopMenuDropdown("IMPORT");
        });
        h.put("menu.export", () -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && reportsExplorerPanel.currentRoute().startsWith("STAT_REPORT:")
                && !"STAT_REPORT:GST_UNCERTAIN".equals(reportsExplorerPanel.currentRoute())
                && !"STAT_REPORT:GSTR_2B".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerExportActiveStatutory();
                return;
            }
            openTopMenuDropdown("EXPORT");
        });
        h.put("menu.share", () -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "BANKING:BRS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerAutoMatchBrs();
                return;
            }
            openTopMenuDropdown("SHARE");
        });
        h.put("menu.print", () -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "EXCEPTION:APPROVAL_QUEUE".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerPostSelectedApprovalVoucher();
                return;
            }
            openTopMenuDropdown("PRINT");
        });

        // All voucher type & entry shortcuts (F4..F10, Alt+F5..F9, Ctrl+F5..F9, Ctrl+H/L/T/I/R/A/D, PageUp/Down)
        // Report-first context guard (GAP-W5-SWG-004): F4..F8 pivot active Financial/Inventory reports instead of hijacking to Voucher Entry!
        h.put("voucher.contra", () -> {
            if (VIEW_DAY_BOOK.equals(activeViewName)) {
                openDayBookVoucherTypeFilterModal();
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && reportsExplorerPanel.isBankingRouteActive()) {
                reportsExplorerPanel.cycleSelectedBankLedger();
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && reportsExplorerPanel.isAnalyticalReportRouteActive()) {
                reportsExplorerPanel.cycleSwitchGroupOrItem();
            } else if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
                statusBannerLabel.setText("Trial Balance Group/Ledger scope [F4] — press Enter to drill down");
            } else {
                selectVoucherType("Contra");
            }
        });
        h.put("voucher.payment", this::handleF5ShortcutOrPayment);
        h.put("report.refresh", this::handleF5ShortcutOrPayment);
        h.put("voucher.receipt", () -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "BANKING:CHEQUE_REGISTER".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.activateRoute("BANKING:CHEQUE_PRINT", this::loadTrialBalanceFromServerIfConnected);
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "BANKING:CHEQUE_PRINT".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.activateRoute("BANKING:CHEQUE_REGISTER", this::loadTrialBalanceFromServerIfConnected);
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "BANKING:DEPOSIT_SLIP".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.setDepositSlipType("CHEQUE");
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "AUDIT:GOV_INTEGRATIONS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.setActiveVaultTab("PROFILES");
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "STAT_REPORT:IMS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.setImsViewMode("DEFAULT");
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && reportsExplorerPanel.isAnalyticalReportRouteActive()) {
                reportsExplorerPanel.triggerF6MonthlyOrAgeing();
            } else if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
                statusBannerLabel.setText("Trial Balance Monthly Summary [F6] — select a ledger and press Enter");
            } else {
                selectVoucherType("Receipt");
            }
        });
        h.put("voucher.journal", () -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "BANKING:DEPOSIT_SLIP".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.setDepositSlipType("CASH");
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "AUDIT:GOV_INTEGRATIONS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.setActiveVaultTab("INVENTORY");
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "STAT_REPORT:IMS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.setImsViewMode("RECON");
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && reportsExplorerPanel.isAnalyticalReportRouteActive()) {
                reportsExplorerPanel.toggleShowProfit();
            } else if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
                statusBannerLabel.setText("Trial Balance Profit / Percentage pivot [F7]");
            } else {
                selectVoucherType("Journal");
            }
        });
        h.put("voucher.sales", () -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "AUDIT:GOV_INTEGRATIONS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerConnectedBankPull();
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "STAT_REPORT:IMS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.setImsViewMode("ACTION");
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && ("STAT_REPORT:EINVOICE".equals(reportsExplorerPanel.currentRoute())
                    || "STAT_REPORT:EWAY_BILL".equals(reportsExplorerPanel.currentRoute()))) {
                reportsExplorerPanel.triggerNicGenerate();
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && ("INV_BOOK:SALES_ORDERS".equals(reportsExplorerPanel.currentRoute())
                    || "INV_BOOK:PURCHASE_ORDERS".equals(reportsExplorerPanel.currentRoute()))) {
                reportsExplorerPanel.toggleAllOrdersMode();
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && reportsExplorerPanel.isFinancialReportRouteActive()) {
                reportsExplorerPanel.triggerFinancialF8Columnar();
            } else if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
                statusBannerLabel.setText("Trial Balance Columnar view [F8]");
            } else {
                selectVoucherType("Sales");
            }
        });
        h.put("voucher.purchase", () -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "AUDIT:GOV_INTEGRATIONS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerConnectedBankPayout();
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "STAT_REPORT:IMS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.setImsViewMode("BOOKS");
            } else {
                selectVoucherType("Purchase");
            }
        });
        h.put("voucher.other", () -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "STAT_REPORT:IMS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerImsSetAction();
            } else if (VIEW_MASTERS.equals(activeViewName) && "MASTER:COA_TREE".equals(mastersPanel.currentRoute())) {
                mastersPanel.cycleCoaMasterViewOnF10();
            } else {
                openOtherVouchersPickerModal();
            }
        });
        h.put("voucher.debitNote", () -> selectVoucherType("Debit Note"));
        h.put("voucher.creditNote", () -> selectVoucherType("Credit Note"));
        h.put("voucher.stockJournal", () -> selectVoucherType("Stock Journal"));
        h.put("voucher.deliveryNote", () -> selectVoucherType("Delivery Note"));
        h.put("voucher.receiptNote", () -> selectVoucherType("Receipt Note"));
        h.put("voucher.rejectionsOut", () -> selectVoucherType("Rejections Out"));
        h.put("voucher.rejectionsIn", () -> selectVoucherType("Rejections In"));
        h.put("voucher.physicalStock", () -> selectVoucherType("Physical Stock"));
        h.put("voucher.salesOrder", () -> selectVoucherType("Sales Order"));
        h.put("voucher.purchaseOrder", () -> selectVoucherType("Purchase Order"));
        h.put("voucher.changeMode", () -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && reportsExplorerPanel.isFinancialReportRouteActive()) {
                reportsExplorerPanel.toggleHorizontalVerticalFormat();
                return;
            }
            if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
                boolean nextTx = !trialBalanceBasisConfig.showTransactions();
                applyTrialBalanceBasisOfValues(new ReportBasisOfValuesDialog.BasisConfig(
                    trialBalanceBasisConfig.valuationMethodOverride(),
                    trialBalanceBasisConfig.includeOptional(),
                    trialBalanceBasisConfig.includeZero(),
                    trialBalanceBasisConfig.showProfit(),
                    trialBalanceBasisConfig.groupBy(),
                    trialBalanceBasisConfig.orderStatusFilter(),
                    trialBalanceBasisConfig.expiryThresholdDays(),
                    trialBalanceBasisConfig.includePostDated(),
                    trialBalanceBasisConfig.roundingScale(),
                    trialBalanceBasisConfig.statementFormat(),
                    trialBalanceBasisConfig.showOpeningBalances(),
                    nextTx,
                    trialBalanceBasisConfig.showPercentages()
                ));
                statusBannerLabel.setText(
                    nextTx ? "Trial Balance Change View [Ctrl+H]: Transactions Dr/Cr shown"
                        : "Trial Balance Change View [Ctrl+H]: Closing Balances only"
                );
                return;
            }
            String nextMode = voucherEntryPanel.cycleEntryMode();
            statusBannerLabel.setText("Entry mode changed: " + nextMode);
        });
        h.put("voucher.toggleOptional", () -> {
            boolean next = !voucherEntryPanel.isOptionalFlag();
            voucherEntryPanel.setOptionalFlag(next);
            voucherDraftDirty = true;
            statusBannerLabel.setText(next ? "Voucher marked OPTIONAL" : "Voucher marked NORMAL");
        });
        h.put("voucher.togglePostDated", () -> {
            boolean next = !voucherEntryPanel.isPostDatedFlag();
            voucherEntryPanel.setPostDatedFlag(next);
            voucherDraftDirty = true;
            statusBannerLabel.setText(next ? "Post-Dated active" : "Post-Dated cleared");
        });
        h.put("voucher.moreDetails", this::openGstTaxAnalysisModal);
        h.put("voucher.autofill", this::executeGstAutofill);
        h.put("voucher.unusedNumbers", this::openUnusedVoucherNumbersModal);
        h.put("ledger.create", () -> {
            Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            StrictMasterComboBox focusedCombo = StrictMasterComboBox.findOwner(focusOwner);
            if (focusedCombo != null) {
                focusedCombo.triggerInlineCreate();
                return;
            }
            if (VIEW_MASTERS.equals(activeViewName)) {
                mastersPanel.handleInlineCreateShortcut();
            } else if (VIEW_VOUCHER_ENTRY.equals(activeViewName)) {
                String seed = voucherLedgerField.getText().isBlank()
                    ? "Inline Secondary Ledger"
                    : voucherLedgerField.getText().trim();
                openInlineMasterModal(
                    SecondaryMasterModalPanel.MasterKind.LEDGER,
                    false,
                    null,
                    seed,
                    saved -> voucherLedgerCombo.addOrUpdateAndSelect(saved.toOption())
                );
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "BANKING:BRS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerCreateVoucherFromSelectedBankLines();
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && reportsExplorerPanel.isAnalyticalReportRouteActive()) {
                openComparativeColumnModal(false);
            } else if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
                if (sessionCoordinator != null && epochGuard.activeCompanyId() != null) {
                    openComparativeColumnModal(false);
                } else {
                    LocalDate from = activeReportFromDate.minusYears(1);
                    LocalDate to = activeReportToDate.minusYears(1);
                    addTrialBalanceComparativeColumn(new ComparativeColumnDialog.ColumnSpec(
                        "Prior Period #" + (trialBalanceComparativeColumns.size() + 1),
                        from,
                        to,
                        "DEFAULT",
                        trialBalanceBasisConfig.includeOptional(),
                        trialBalanceBasisConfig.includePostDated(),
                        trialBalanceBasisConfig.roundingScale()
                    ));
                }
            } else {
                statusBannerLabel.setText("Comparative columns require an active report view");
            }
        });
        h.put("voucher.stockQuery", this::triggerStockQueryForActiveContext);
        h.put("voucher.linkOpenOrder", () -> {
            if (VIEW_VOUCHER_ENTRY.equals(activeViewName)) {
                openOpenOrderPickerModal();
            }
        });
        h.put("voucher.expandBomPreview", () -> {
            if (VIEW_VOUCHER_ENTRY.equals(activeViewName)) {
                executeManufacturingBomPreview();
            }
        });
        h.put("inventory.physicalStockPreview", () -> {
            if (VIEW_VOUCHER_ENTRY.equals(activeViewName)) {
                executePhysicalStockPreview();
            }
        });
        h.put("order.preclose", () -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)) {
                reportsExplorerPanel.triggerPrecloseHighlightedOrder();
            }
        });
        h.put("ledger.select", () -> openLedgerLookupModal(
            selected -> voucherLedgerField.setText(selected),
            () -> openInlineLedgerCreateModal("Inline Ledger", selected -> voucherLedgerField.setText(selected))
        ));
        h.put("voucher.inlineAlter", () -> {
            Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            StrictMasterComboBox focusedCombo = StrictMasterComboBox.findOwner(focusOwner);
            if (focusedCombo != null && focusedCombo.resolveCurrentTargetForAlter().isPresent()) {
                focusedCombo.triggerInlineAlter();
                return;
            }
            if (VIEW_MASTERS.equals(activeViewName)) {
                mastersPanel.handleInlineAlterShortcut();
                return;
            }
            if (VIEW_VOUCHER_ENTRY.equals(activeViewName)
                && voucherLedgerCombo.resolveCurrentTargetForAlter().isPresent()) {
                voucherLedgerCombo.triggerInlineAlter();
                return;
            }
            openLedgerLookupModal(
                selected -> voucherLedgerField.setText(selected),
                () -> openInlineLedgerCreateModal("Inline Ledger", selected -> voucherLedgerField.setText(selected))
            );
        });
        h.put("voucher.repeatNarration", this::executeRepeatNarration);
        h.put("voucher.prev", () -> navigateAdjacentVoucher("PREV"));
        h.put("voucher.next", () -> navigateAdjacentVoucher("NEXT"));
        h.put("voucher.deleteLine", () -> {
            if (activeBillWiseDialog != null) {
                activeBillWiseDialog.deleteFocusedRow();
                return;
            }
            if (activeGodownBatchDialog != null) {
                activeGodownBatchDialog.deleteFocusedRow();
                return;
            }
            if (activeCostCentreDialog != null) {
                activeCostCentreDialog.deleteFocusedRow();
                return;
            }
            if (activeBankAllocationDialog != null) {
                activeBankAllocationDialog.deleteFocusedRow();
                return;
            }
            if (!voucherEntryPanel.deleteFocusedGridRow()) {
                voucherDebitField.setText("0.00");
                voucherCreditField.setText("0.00");
            }
        });
        h.put("journal.saveDraft", () -> submitVoucherSaveOrAccept(null, null, "journal.saveDraft"));
        h.put("voucher.accept", this::handleCtrlAAcceptActiveScreen);
        h.put("device.captureScale", this::captureScaleReadingIntoVoucherLine);
        h.put("report.output", () -> openReportOutputModal(
            this::executeDefaultPrintDispatch,
            this::executeDefaultPdfExportDispatch
        ));
        h.put("report.export", this::executeDefaultPdfExportDispatch);
        h.put("keyboard.open", this::openKeyboardSettingsModal);
        h.put("device.reconcilePrint", () -> {
            executeReconcileUnknownPrintAttempts("Operator confirmed paper output via Ctrl+Shift+Q");
            commandRegistry.markMutationCompleted("device.reconcilePrint");
        });
        h.put("device.reprintDuplicate", () -> {
            executeAuditedReprint("Operator requested audited duplicate reprint via Ctrl+Shift+M");
            commandRegistry.markMutationCompleted("device.reprintDuplicate");
        });

        // Day Book & Report row actions (Alt+A, Alt+2, Alt+I, Alt+D, Alt+X, Space, Ctrl+Space, Alt+R, Alt+U, Ctrl+U, Shift+Enter, Alt+N, Alt+Q, Ctrl+O, Ctrl+B, Ctrl+J, Ctrl+Alt+M)
        h.put("daybook.add", () -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "BANKING:BRS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerAcceptProbableMatch();
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "BANKING:OCR_STAGING".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerOcrStage();
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "AUDIT:GOV_INTEGRATIONS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerVaultProfileEditor(false);
            } else if (VIEW_TRIAL_BALANCE.equals(activeViewName)
                || (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                    && reportsExplorerPanel.isAnalyticalReportRouteActive())) {
                openComparativeColumnModal(true);
            } else {
                dayBookPanel.triggerAddAtHighlighted();
            }
        });
        h.put("daybook.duplicate", () -> dayBookPanel.triggerDuplicateHighlighted());
        h.put("daybook.insert", () -> dayBookPanel.triggerInsertAtHighlighted());
        h.put("daybook.delete", () -> {
            if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
                deleteTrialBalanceLastComparativeColumn();
                commandRegistry.markMutationCompleted("daybook.delete");
                return;
            }
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && reportsExplorerPanel.isAnalyticalReportRouteActive()) {
                reportsExplorerPanel.deleteLastComparativeColumn();
                commandRegistry.markMutationCompleted("daybook.delete");
                return;
            }
            if (VIEW_MASTERS.equals(activeViewName)) {
                mastersPanel.requestDeleteSelectedMaster();
                commandRegistry.markMutationCompleted("daybook.delete");
                return;
            }
            if (VIEW_DAY_BOOK.equals(activeViewName)) {
                if (dayBookPanel.highlightedVoucher().isPresent()) {
                    openDeleteVoucherConfirmModal(dayBookPanel.highlightedVoucher().get());
                } else {
                    commandRegistry.markMutationCompleted("daybook.delete");
                    statusBannerLabel.setText("No highlighted voucher to delete [Alt+D]");
                }
                return;
            }
            if (VIEW_VOUCHER_ENTRY.equals(activeViewName) && voucherEntryPanel.loadedVoucherId() != null) {
                VoucherSummaryDto current = new VoucherSummaryDto(
                    voucherEntryPanel.loadedVoucherId(),
                    activeContextDate,
                    null,
                    voucherEntryPanel.activeVoucherTypeDto() != null ? voucherEntryPanel.activeVoucherTypeDto().id() : null,
                    voucherEntryPanel.activeVoucherTypeName(),
                    voucherEntryPanel.activeVoucherCategory(),
                    voucherNumberField.getText().trim(),
                    "DRAFT",
                    voucherEntryPanel.isOptionalFlag() ? "OPTIONAL" : "NORMAL",
                    voucherEntryPanel.activeMode(),
                    "",
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    voucherNarrationField.getText().trim(),
                    voucherEntryPanel.loadedVersionNo() != null ? voucherEntryPanel.loadedVersionNo() : 1L
                );
                openDeleteVoucherConfirmModal(current);
                return;
            }
            commandRegistry.markMutationCompleted("daybook.delete");
        });
        h.put("daybook.cancel", () -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)) {
                String rt = reportsExplorerPanel.currentRoute();
                if ("BANKING:CHEQUE_REGISTER".equals(rt)) {
                    reportsExplorerPanel.triggerChequeLeafStatusModal("CANCELLED");
                    commandRegistry.markMutationCompleted("daybook.cancel");
                    return;
                }
                if ("BANKING:POST_DATED".equals(rt)) {
                    reportsExplorerPanel.triggerPdcCancel();
                    commandRegistry.markMutationCompleted("daybook.cancel");
                    return;
                }
                if ("BANKING:OCR_STAGING".equals(rt)) {
                    reportsExplorerPanel.triggerOcrReject();
                    commandRegistry.markMutationCompleted("daybook.cancel");
                    return;
                }
                if ("AUDIT:GOV_INTEGRATIONS".equals(rt)) {
                    reportsExplorerPanel.triggerVaultDisable();
                    commandRegistry.markMutationCompleted("daybook.cancel");
                    return;
                }
            }
            if (VIEW_DAY_BOOK.equals(activeViewName) && dayBookPanel.highlightedVoucher().isPresent()) {
                openCancelVoucherConfirmModal(dayBookPanel.highlightedVoucher().get());
                return;
            }
            if (VIEW_VOUCHER_ENTRY.equals(activeViewName) && voucherEntryPanel.loadedVoucherId() != null) {
                VoucherSummaryDto current = new VoucherSummaryDto(
                    voucherEntryPanel.loadedVoucherId(),
                    activeContextDate,
                    null,
                    voucherEntryPanel.activeVoucherTypeDto() != null ? voucherEntryPanel.activeVoucherTypeDto().id() : null,
                    voucherEntryPanel.activeVoucherTypeName(),
                    voucherEntryPanel.activeVoucherCategory(),
                    voucherNumberField.getText().trim(),
                    "POSTED",
                    voucherEntryPanel.isOptionalFlag() ? "OPTIONAL" : "NORMAL",
                    voucherEntryPanel.activeMode(),
                    "",
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    voucherNarrationField.getText().trim(),
                    voucherEntryPanel.loadedVersionNo() != null ? voucherEntryPanel.loadedVersionNo() : 1L
                );
                openCancelVoucherConfirmModal(current);
                return;
            }
            commandRegistry.markMutationCompleted("daybook.cancel");
            statusBannerLabel.setText("Select or load a saved voucher to cancel [Alt+X]");
        });
        h.put("grid.selectRow", () -> {
            if (VIEW_DAY_BOOK.equals(activeViewName)) {
                dayBookPanel.toggleSelectHighlightedRow();
            } else if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
                toggleTrialBalanceSelectHighlightedRow();
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && (reportsExplorerPanel.isAnalyticalReportRouteActive()
                    || reportsExplorerPanel.isBankingOrVaultRouteActive())) {
                reportsExplorerPanel.toggleSelectHighlightedRow();
            }
        });
        h.put("grid.selectAll", () -> {
            if (VIEW_DAY_BOOK.equals(activeViewName)) {
                dayBookPanel.toggleSelectAllVisibleRows();
            } else if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
                toggleTrialBalanceSelectAllRows();
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && (reportsExplorerPanel.isAnalyticalReportRouteActive()
                    || reportsExplorerPanel.isBankingOrVaultRouteActive())) {
                reportsExplorerPanel.toggleSelectAllVisibleRows();
            }
        });
        h.put("grid.removeLine", () -> {
            if (VIEW_VOUCHER_ENTRY.equals(activeViewName)) {
                executeRepeatNarration();
                return;
            }
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "BANKING:BRS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerRejectProbableMatch();
                return;
            }
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "BANKING:POST_DATED".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerPdcRegularize();
                return;
            }
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "AUDIT:GOV_INTEGRATIONS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerVaultCredentialStage(true);
                return;
            }
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "EXCEPTION:APPROVAL_QUEUE".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerRejectSelectedApprovalVoucher();
                return;
            }
            if (VIEW_DAY_BOOK.equals(activeViewName)) {
                dayBookPanel.hideSelectedOrFocusedRows();
            } else if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
                hideTrialBalanceSelectedOrFocusedRows();
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && reportsExplorerPanel.isAnalyticalReportRouteActive()) {
                reportsExplorerPanel.hideSelectedOrFocusedRows();
            }
        });
        h.put("grid.restoreLine", () -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "BANKING:BRS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerUnmatchConfirmedMatch();
                return;
            }
            if (VIEW_DAY_BOOK.equals(activeViewName)) {
                dayBookPanel.restoreLastHiddenBatch();
            } else if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
                restoreTrialBalanceLastHiddenBatch();
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && reportsExplorerPanel.isAnalyticalReportRouteActive()) {
                reportsExplorerPanel.restoreLastHiddenBatch();
            }
        });
        h.put("grid.restoreAllLines", () -> {
            if (VIEW_DAY_BOOK.equals(activeViewName)) {
                dayBookPanel.restoreAllHiddenRows();
            } else if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
                restoreTrialBalanceAllHiddenRows();
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && reportsExplorerPanel.isAnalyticalReportRouteActive()) {
                reportsExplorerPanel.restoreAllHiddenRows();
            }
        });
        h.put("report.explodeRow", () -> {
            if (VIEW_MASTERS.equals(activeViewName) && "MASTER:COA_TREE".equals(mastersPanel.currentRoute())) {
                mastersPanel.coaTreeExplorerPanel().toggleSelectedNodeExpanded();
                statusBannerLabel.setText("Toggled CoA branch [Shift+Enter]");
            } else if (VIEW_DAY_BOOK.equals(activeViewName)) {
                boolean expanded = dayBookPanel.toggleExplodeHighlightedRow();
                statusBannerLabel.setText(expanded ? "Exploded highlighted row [Shift+Enter]" : "Collapsed highlighted row [Shift+Enter]");
            } else if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
                toggleTrialBalanceExplodeHighlightedRow();
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && reportsExplorerPanel.isFinancialReportRouteActive()) {
                reportsExplorerPanel.toggleExplodeHighlightedRow();
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && reportsExplorerPanel.isInventoryRouteActive()) {
                reportsExplorerPanel.toggleDetailedMode();
            } else {
                statusBannerLabel.setText("Row exploded [Shift+Enter]");
            }
        });
        h.put("report.autoColumn", () -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName) && reportsExplorerPanel.isInventoryRouteActive()) {
                reportsExplorerPanel.generateAutoValuationColumns();
            } else if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
                generateTrialBalanceAutoColumns("QUARTERLY");
            } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && reportsExplorerPanel.isFinancialReportRouteActive()) {
                reportsExplorerPanel.generateAutoQuarterlyColumns();
            } else {
                statusBannerLabel.setText(
                    "Calculator [Ctrl+N / Alt+N] ready — last result: \u20B9 " + lastCalculatorResult
                );
            }
        });
        h.put("report.basisOfValues", () -> {
            if (VIEW_TRIAL_BALANCE.equals(activeViewName)
                || (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                    && reportsExplorerPanel.isAnalyticalReportRouteActive())) {
                openInventoryBasisOfValuesModal();
            } else {
                openReportFiltersModal(activeReportFromDate, activeReportToDate, null);
            }
        });
        h.put("report.exceptions", () -> {
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName) && reportsExplorerPanel.isGstReturnRouteActive()) {
                reportsExplorerPanel.activateRoute("STAT_REPORT:GST_UNCERTAIN", this::loadTrialBalanceFromServerIfConnected);
                showView(VIEW_REPORTS_EXPLORER);
                statusBannerLabel.setText("Opened GST Uncertain Transactions [Ctrl+J]");
                return;
            }
            reportsExplorerPanel.activateRoute("EXCEPTION:NEGATIVE_STOCK", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
            statusBannerLabel.setText("Opened Exception Reports [Ctrl+J]");
        });
        h.put("banking.autoMatch", () -> {
            reportsExplorerPanel.activateRoute("BANKING:BRS", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
            reportsExplorerPanel.executePrimaryDomainAction();
            commandRegistry.markMutationCompleted("banking.autoMatch");
        });
        h.put("audit.editLog", () -> {
            if (VIEW_COMPANY_SELECTOR.equals(activeViewName)
                || VIEW_COMPANY_CREATE.equals(activeViewName)
                || VIEW_COMPANY_ALTER.equals(activeViewName)) {
                CompanyDto target = companyBeingAltered != null
                    ? companyBeingAltered
                    : resolveSelectedOrActiveCompany().orElse(null);
                if (target != null && target.id() != null) {
                    openEditLogRedlineModal("COMPANY", target.id(), target.legalName());
                } else {
                    statusBannerLabel.setText("MCA Edit Log [Alt+Q]: select a company first");
                }
                return;
            }
            if (VIEW_MASTERS.equals(activeViewName)) {
                mastersPanel.openEditLogForSelectedMaster();
                return;
            }
            if (VIEW_DAY_BOOK.equals(activeViewName)) {
                Optional<VoucherSummaryDto> sel = dayBookPanel.highlightedVoucher();
                if (sel.isPresent() && sel.get().id() != null) {
                    openEditLogRedlineModal("VOUCHER", sel.get().id(), sel.get().voucherNumber());
                } else {
                    statusBannerLabel.setText("MCA Edit Log [Alt+Q / Ctrl+O]: highlight a Day Book voucher first");
                }
                return;
            }
            if (VIEW_VOUCHER_ENTRY.equals(activeViewName)) {
                UUID activeVoucherId = voucherEntryPanel.loadedVoucherId() != null
                    ? voucherEntryPanel.loadedVoucherId()
                    : (sessionCoordinator != null ? sessionCoordinator.activeVoucherId().orElse(null) : null);
                if (activeVoucherId != null) {
                    openEditLogRedlineModal("VOUCHER", activeVoucherId, voucherNumberField.getText().trim());
                } else {
                    statusBannerLabel.setText("MCA Edit Log [Alt+Q / Ctrl+O]: save or load a voucher first");
                }
                return;
            }
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && ("EXCEPTION:APPROVAL_QUEUE".equals(reportsExplorerPanel.currentRoute())
                    || "AUDIT:EDIT_LOG".equals(reportsExplorerPanel.currentRoute()))
                && reportsExplorerPanel.openEditLogForHighlightedRow()) {
                return;
            }
            reportsExplorerPanel.activateRoute("AUDIT:EDIT_LOG", this::loadTrialBalanceFromServerIfConnected);
            showView(VIEW_REPORTS_EXPLORER);
            statusBannerLabel.setText("18-Entity MCA Edit Log Explorer [Alt+Q / Ctrl+O]");
        });

        Runnable dayBookFilterHandler = () -> {
            if (VIEW_DAY_BOOK.equals(activeViewName)) {
                openDayBookVoucherTypeFilterModal();
            }
        };
        Runnable approvalRejectHandler = () -> {
            commandRegistry.markMutationCompleted("approval.reject");
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "EXCEPTION:APPROVAL_QUEUE".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerRejectSelectedApprovalVoucher();
            }
        };
        Runnable approvalPostHandler = () -> {
            commandRegistry.markMutationCompleted("approval.post");
            if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
                && "EXCEPTION:APPROVAL_QUEUE".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerPostSelectedApprovalVoucher();
            }
        };
        h.put("daybook.filterType", dayBookFilterHandler);
        h.put("approval.reject", approvalRejectHandler);
        h.put("approval.post", approvalPostHandler);

        commandRegistry.bindScopedCommands(shellContent, h, Map.of());
        commandRegistry.bindScopedCommands(
            dayBookPanel,
            Map.of("daybook.filterType", dayBookFilterHandler),
            Map.of("daybook.filterType", () -> VIEW_DAY_BOOK.equals(activeViewName))
        );
        Map<String, Runnable> reportPanelHandlers = new LinkedHashMap<>();
        reportPanelHandlers.put("approval.reject", approvalRejectHandler);
        reportPanelHandlers.put("approval.post", approvalPostHandler);
        reportPanelHandlers.put("report.addColumn", () -> {
            if (ReportsWorkbenchPanel.isTdsOrTcsRoute(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerTdsChallanModal();
            } else {
                openComparativeColumnModal(false);
            }
        });
        reportPanelHandlers.put("report.alterColumn", () -> openComparativeColumnModal(true));
        reportPanelHandlers.put("report.deleteColumn", () -> reportsExplorerPanel.deleteLastComparativeColumn());
        reportPanelHandlers.put("report.switchGroup", () -> reportsExplorerPanel.cycleSwitchGroupOrItem());
        reportPanelHandlers.put("report.toggleItemWise", () -> {
            if (reportsExplorerPanel.isStatutoryOrAuditRouteActive()) {
                reportsExplorerPanel.loadRouteFromServerIfConnected(
                    reportsExplorerPanel.currentRoute(), this::loadTrialBalanceFromServerIfConnected
                );
            } else {
                reportsExplorerPanel.toggleItemWiseMode();
            }
        });
        reportPanelHandlers.put("report.monthlySummary", () -> {
            if ("STAT_REPORT:IMS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.setImsViewMode("DEFAULT");
            } else {
                reportsExplorerPanel.triggerF6MonthlyOrAgeing();
            }
        });
        reportPanelHandlers.put("report.toggleProfit", () -> {
            if ("STAT_REPORT:IMS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.setImsViewMode("RECON");
            } else {
                reportsExplorerPanel.toggleShowProfit();
            }
        });
        reportPanelHandlers.put("order.toggleAllOrders", () -> {
            String rt = reportsExplorerPanel.currentRoute();
            if ("STAT_REPORT:IMS".equals(rt)) {
                reportsExplorerPanel.setImsViewMode("ACTION");
            } else if ("STAT_REPORT:EINVOICE".equals(rt) || "STAT_REPORT:EWAY_BILL".equals(rt)) {
                reportsExplorerPanel.triggerNicGenerate();
            } else {
                reportsExplorerPanel.toggleAllOrdersMode();
            }
        });
        reportPanelHandlers.put("order.preclose", () -> {
            if ("STAT_REPORT:IMS".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerImsRemarks();
            } else {
                reportsExplorerPanel.triggerPrecloseHighlightedOrder();
            }
        });
        reportPanelHandlers.put("inventory.stockQuery", () -> {
            String rt = reportsExplorerPanel.currentRoute();
            if ("AUDIT:GOV_INTEGRATIONS".equals(rt)) {
                reportsExplorerPanel.triggerVaultCredentialStage(false);
            } else if ("STAT_REPORT:GST_UNCERTAIN".equals(rt) || "STAT_REPORT:GSTR_2B".equals(rt)) {
                reportsExplorerPanel.triggerStatutoryResolveOrMatch();
            } else {
                reportsExplorerPanel.triggerStockQueryForHighlightedRow();
            }
        });
        reportPanelHandlers.put("report.drillDown", () -> reportsExplorerPanel.drillIntoSelectedRowVoucher());
        reportPanelHandlers.put("report.stepUp", () -> reportsExplorerPanel.stepUpDrillDown());
        reportPanelHandlers.put("ims.booksView", () -> reportsExplorerPanel.setImsViewMode("BOOKS"));
        reportPanelHandlers.put("ims.gstinLookup", () -> reportsExplorerPanel.triggerGstinLookup());
        reportPanelHandlers.put("ims.setAction", () -> reportsExplorerPanel.triggerImsSetAction());
        reportPanelHandlers.put("gst.einvoiceGenerate", () -> reportsExplorerPanel.triggerNicGenerate());
        reportPanelHandlers.put("gst.einvoiceCancel", () -> reportsExplorerPanel.triggerNicCancel());
        reportPanelHandlers.put("gst.ewbPartB", () -> {
            if ("BANKING:CHEQUE_REGISTER".equals(reportsExplorerPanel.currentRoute())) {
                reportsExplorerPanel.triggerChequeLeafStatusModal("BLANK");
            } else {
                reportsExplorerPanel.triggerEwbPartB();
            }
        });
        reportPanelHandlers.put("tds.validateFvu", () -> {
            String rt = reportsExplorerPanel.currentRoute();
            if ("BANKING:BRS".equals(rt)) {
                reportsExplorerPanel.triggerCreateVoucherFromSelectedBankLines();
            } else if ("BANKING:OCR_STAGING".equals(rt)) {
                reportsExplorerPanel.triggerOcrReviewOrConvert();
            } else if ("AUDIT:GOV_INTEGRATIONS".equals(rt)) {
                reportsExplorerPanel.triggerVaultValidate();
            } else if ("STAT_REPORT:EWAY_BILL".equals(rt)) {
                reportsExplorerPanel.triggerEwbExtend();
            } else {
                reportsExplorerPanel.triggerValidateTdsFvu();
            }
        });
        reportPanelHandlers.put("banking.chequeBookCreate", () -> reportsExplorerPanel.triggerCreateChequeBook());
        reportPanelHandlers.put("government.activateProfile", () -> {
            String rt = reportsExplorerPanel.currentRoute();
            if ("BANKING:OCR_STAGING".equals(rt)) {
                reportsExplorerPanel.triggerOcrReviewOrConvert();
            } else if ("AUDIT:GOV_INTEGRATIONS".equals(rt)) {
                reportsExplorerPanel.triggerVaultActivate();
            }
        });

        Map<String, java.util.function.BooleanSupplier> reportPanelPredicates = new LinkedHashMap<>();
        reportPanelPredicates.put("approval.reject", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && "EXCEPTION:APPROVAL_QUEUE".equals(reportsExplorerPanel.currentRoute()));
        reportPanelPredicates.put("approval.post", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && "EXCEPTION:APPROVAL_QUEUE".equals(reportsExplorerPanel.currentRoute()));
        reportPanelPredicates.put("report.addColumn", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && (reportsExplorerPanel.isAnalyticalReportRouteActive()
                || ReportsWorkbenchPanel.isTdsOrTcsRoute(reportsExplorerPanel.currentRoute())));
        reportPanelPredicates.put("report.alterColumn", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && reportsExplorerPanel.isAnalyticalReportRouteActive());
        reportPanelPredicates.put("report.deleteColumn", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && !reportsExplorerPanel.comparativeColumns().isEmpty());
        reportPanelPredicates.put("report.switchGroup", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && reportsExplorerPanel.isAnalyticalReportRouteActive());
        reportPanelPredicates.put("report.toggleItemWise", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && (reportsExplorerPanel.isAnalyticalReportRouteActive()
                || reportsExplorerPanel.isStatutoryOrAuditRouteActive()));
        reportPanelPredicates.put("report.monthlySummary", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && (reportsExplorerPanel.isAnalyticalReportRouteActive()
                || "STAT_REPORT:IMS".equals(reportsExplorerPanel.currentRoute())));
        reportPanelPredicates.put("report.toggleProfit", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && (reportsExplorerPanel.isAnalyticalReportRouteActive()
                || "STAT_REPORT:IMS".equals(reportsExplorerPanel.currentRoute())));
        reportPanelPredicates.put("order.toggleAllOrders", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && ("INV_BOOK:SALES_ORDERS".equals(reportsExplorerPanel.currentRoute())
                || "INV_BOOK:PURCHASE_ORDERS".equals(reportsExplorerPanel.currentRoute())
                || reportsExplorerPanel.isFinancialReportRouteActive()
                || "STAT_REPORT:IMS".equals(reportsExplorerPanel.currentRoute())
                || "STAT_REPORT:EINVOICE".equals(reportsExplorerPanel.currentRoute())
                || "STAT_REPORT:EWAY_BILL".equals(reportsExplorerPanel.currentRoute())));
        reportPanelPredicates.put("order.preclose", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && ("INV_BOOK:SALES_ORDERS".equals(reportsExplorerPanel.currentRoute())
                || "INV_BOOK:PURCHASE_ORDERS".equals(reportsExplorerPanel.currentRoute())
                || "STAT_REPORT:IMS".equals(reportsExplorerPanel.currentRoute())));
        reportPanelPredicates.put("inventory.stockQuery", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && (reportsExplorerPanel.isInventoryRouteActive()
                || "STAT_REPORT:GST_UNCERTAIN".equals(reportsExplorerPanel.currentRoute())
                || "STAT_REPORT:GSTR_2B".equals(reportsExplorerPanel.currentRoute())
                || "AUDIT:GOV_INTEGRATIONS".equals(reportsExplorerPanel.currentRoute())));
        reportPanelPredicates.put("report.drillDown", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName));
        reportPanelPredicates.put("report.stepUp", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && (reportsExplorerPanel.drillStackDepth() > 0 || reportsExplorerPanel.financialDrillStackDepth() > 0));
        reportPanelPredicates.put("ims.booksView", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && "STAT_REPORT:IMS".equals(reportsExplorerPanel.currentRoute()));
        reportPanelPredicates.put("ims.gstinLookup", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && reportsExplorerPanel.isGstReturnRouteActive());
        reportPanelPredicates.put("ims.setAction", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && "STAT_REPORT:IMS".equals(reportsExplorerPanel.currentRoute()));
        reportPanelPredicates.put("gst.einvoiceGenerate", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && ("STAT_REPORT:EINVOICE".equals(reportsExplorerPanel.currentRoute())
                || "STAT_REPORT:EWAY_BILL".equals(reportsExplorerPanel.currentRoute())));
        reportPanelPredicates.put("gst.einvoiceCancel", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && ("STAT_REPORT:EINVOICE".equals(reportsExplorerPanel.currentRoute())
                || "STAT_REPORT:EWAY_BILL".equals(reportsExplorerPanel.currentRoute())));
        reportPanelPredicates.put("gst.ewbPartB", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && ("STAT_REPORT:EWAY_BILL".equals(reportsExplorerPanel.currentRoute())
                || "BANKING:CHEQUE_REGISTER".equals(reportsExplorerPanel.currentRoute())));
        reportPanelPredicates.put("tds.validateFvu", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && (ReportsWorkbenchPanel.isTdsOrTcsRoute(reportsExplorerPanel.currentRoute())
                || "STAT_REPORT:EWAY_BILL".equals(reportsExplorerPanel.currentRoute())
                || "BANKING:BRS".equals(reportsExplorerPanel.currentRoute())
                || "BANKING:OCR_STAGING".equals(reportsExplorerPanel.currentRoute())
                || "AUDIT:GOV_INTEGRATIONS".equals(reportsExplorerPanel.currentRoute())));
        reportPanelPredicates.put("banking.chequeBookCreate", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && ("BANKING:CHEQUE_REGISTER".equals(reportsExplorerPanel.currentRoute())
                || "BANKING:CHEQUE_PRINT".equals(reportsExplorerPanel.currentRoute())));
        reportPanelPredicates.put("government.activateProfile", () -> VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && ("AUDIT:GOV_INTEGRATIONS".equals(reportsExplorerPanel.currentRoute())
                || "BANKING:OCR_STAGING".equals(reportsExplorerPanel.currentRoute())));

        commandRegistry.bindScopedCommands(reportsExplorerPanel, reportPanelHandlers, reportPanelPredicates);
    }

    private void seedDefaultMastersAndVoucherLines() {
        voucherLinesTableModel.addRow(new Object[]{"DR", "Sundry Debtors", "Main Location", "1.000", "0.00", "0.00", "0.00"});
        voucherLinesTableModel.addRow(new Object[]{"CR", "Sales Account", "Main Location", "1.000", "0.00", "0.00", "0.00"});

        reportsExplorerTableModel.addRow(new Object[]{
            "Trial Balance Summary", "TB-01", "2026-04-01 .. 2027-03-31", "0.00", "0.00", "0.00"
        });
    }

    private void handleF5ShortcutOrPayment() {
        if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
            toggleTrialBalanceLedgerWiseView();
            if (lastTrialBalanceReport != null) {
                populateTrialBalanceReport(lastTrialBalanceReport);
            }
            loadTrialBalanceFromServerIfConnected();
        } else if (VIEW_MASTERS.equals(activeViewName)) {
            mastersPanel.loadRouteFromServerOrSeed(mastersPanel.currentRoute());
        } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)) {
            String activeRoute = reportsExplorerPanel.currentRoute();
            if ("REPORT:STOCK_SUMMARY".equals(activeRoute) || "INV_BOOK:GROUP_SUMMARY".equals(activeRoute)) {
                reportsExplorerPanel.toggleItemWiseMode();
            } else if (reportsExplorerPanel.isFinancialReportRouteActive()) {
                reportsExplorerPanel.triggerFinancialF5LedgerWise();
            } else {
                reportsExplorerPanel.loadRouteFromServerIfConnected(
                    activeRoute,
                    this::loadTrialBalanceFromServerIfConnected
                );
            }
        } else {
            selectVoucherType("Payment");
        }
    }

    private void handleCtrlAAcceptActiveScreen() {
        if (commandRegistry.activeModalContextId().isPresent()) {
            if (activeModalAcceptHandler != null) {
                activeModalAcceptHandler.run();
            }
            commandRegistry.markMutationCompleted("voucher.accept");
            return;
        }
        if (VIEW_COMPANY_CREATE.equals(activeViewName)) {
            submitCreateCompanyAndOpenF11Features(null);
            commandRegistry.markMutationCompleted("voucher.accept");
        } else if (VIEW_COMPANY_ALTER.equals(activeViewName)) {
            submitAlterCompany();
            commandRegistry.markMutationCompleted("voucher.accept");
        } else if (VIEW_MASTERS.equals(activeViewName)) {
            mastersPanel.submitActiveMasterCreateOrAlter();
            commandRegistry.markMutationCompleted("voucher.accept");
        } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName)
            && "EXCEPTION:APPROVAL_QUEUE".equals(reportsExplorerPanel.currentRoute())) {
            reportsExplorerPanel.executePrimaryDomainAction();
            commandRegistry.markMutationCompleted("voucher.accept");
        } else {
            submitVoucherSaveOrAccept(null, null, "voucher.accept");
        }
    }

    private void captureScaleReadingIntoVoucherLine() {
        UUID cid = epochGuard.activeCompanyId() != null
            ? epochGuard.activeCompanyId()
            : UUID.fromString("5eeb242a-976c-44e3-898e-0423c32b464c");
        DeviceAuthorityContext auth = new DeviceAuthorityContext(
            DeviceAuthorityContext.ActorKind.INTERACTIVE_PERSON,
            UUID.nameUUIDFromBytes("operator".getBytes(java.nio.charset.StandardCharsets.UTF_8)),
            cid,
            true,
            Set.of("company.read", "voucher.create", "device.scaleCapture")
        );
        WeighingScaleProfile scaleProfile = new WeighingScaleProfile(
            "METTLER-TOLEDO-IND231-KG",
            true,
            "Mettler Toledo",
            "IND231",
            9600,
            8,
            "NONE",
            1,
            "\r\n",
            Duration.ofSeconds(5),
            "KG",
            3,
            new BigDecimal("0.010"),
            new BigDecimal("500.000")
        );
        Instant now = Instant.now();
        ScaleReadingResult reading = captureManager.captureScaleFrame(
            scaleProfile,
            auth,
            true,
            "ST,GS,12.500,0.500,12.000,KG\r\n",
            now,
            now
        );
        if (reading.accepted() && reading.netWeight() != null) {
            if (voucherLinesTableModel.getRowCount() > 0) {
                voucherLinesTableModel.setValueAt(reading.netWeight().toPlainString(), 0, 3);
            }
            scaleWeightStatusLabel.setText(
                "Scale: " + reading.netWeight().toPlainString() + " " + reading.unit() + " [Ctrl+Shift+W]"
            );
            statusBannerLabel.setText("Captured scale weight reading: " + reading.netWeight().toPlainString() + " KG");
        }
    }

    public void executeDefaultPrintDispatch() {
        UUID cid = epochGuard.activeCompanyId() != null
            ? epochGuard.activeCompanyId()
            : UUID.fromString("5eeb242a-976c-44e3-898e-0423c32b464c");
        DeviceAuthorityContext auth = DesktopPrintCoordinator.interactiveAuthority(cid, "operator");
        DesktopPrintCoordinator.OutputProfileKind profileKind = printCoordinator.selectedProfileKind();
        String activeRoute = reportsExplorerPanel != null ? reportsExplorerPanel.currentRoute() : "";
        String slipType = reportsExplorerPanel != null ? reportsExplorerPanel.activeDepositSlipType() : null;
        String slug = DesktopPrintCoordinator.resolveReportPdfSlug(activeViewName, activeRoute, slipType);
        UUID activeVoucherId = resolveActiveVoucherIdForPrint();
        boolean isVoucherDoc = VIEW_VOUCHER_ENTRY.equals(activeViewName) && activeVoucherId != null;
        UUID docId = isVoucherDoc ? activeVoucherId : UUID.nameUUIDFromBytes((cid + ":" + slug).getBytes(StandardCharsets.UTF_8));
        long docVersion = isVoucherDoc && voucherEntryPanel.loadedVersionNo() != null
            ? Math.max(1L, voucherEntryPanel.loadedVersionNo())
            : 1L;
        Map<String, Object> filterBody = buildActiveReportPdfFilterBody(slug, activeRoute, false);
        PrintableDocumentModel printableModel = buildActivePrintableModel(cid, docId, docVersion, slug, profileKind);

        // Path B: Direct raw ESC/POS / ESC/P / TSPL compilation via RawDevicePrintCompiler + PrintAttemptLedger
        if (profileKind != DesktopPrintCoordinator.OutputProfileKind.OS_PAGE_PDF) {
            PrintAttemptRecord rec = printCoordinator.dispatchRawDocument(
                auth,
                printableModel,
                profileKind,
                isVoucherDoc,
                activeVoucherId,
                slug,
                filterBody
            );
            refreshPrintAttempts(cid);
            statusBannerLabel.setText(
                "Dispatched " + profileKind.name() + " raw print (" + rec.state() + ", "
                    + rec.attemptId().toString().substring(0, 8) + ")"
            );
            return;
        }

        // Path A: Stream canonical server-rendered PDF and dispatch via PagePrintAdapter + PrintAttemptLedger
        if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            statusBannerLabel.setText(
                "PagePrintAdapter requires an active server session to stream signed PDF (or select a Raw ESC/POS/ESC/P profile)."
            );
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        if (isVoucherDoc) {
            Map<String, Object> opts = new LinkedHashMap<>();
            opts.put("paperSize", printPaperSize);
            opts.put("orientation", printOrientation);
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                sessionCoordinator.apiClient().streamVoucherPdf(cid, activeVoucherId, opts, UUID.randomUUID()),
                pdfBytes -> {
                    PrintAttemptRecord rec = printCoordinator.dispatchServerPdf(
                        auth,
                        docId,
                        docVersion,
                        pdfBytes,
                        true,
                        activeVoucherId,
                        slug,
                        opts,
                        printableModel
                    );
                    refreshPrintAttempts(cid);
                    statusBannerLabel.setText(
                        "Dispatched voucher PDF (" + pdfBytes.length + " bytes) to PagePrintAdapter ("
                            + rec.state() + ", " + rec.attemptId().toString().substring(0, 8) + ")"
                    );
                },
                err -> statusBannerLabel.setText("Voucher print PDF error: " + extractErrorMessage(err)),
                null
            );
            return;
        }

        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            sessionCoordinator.apiClient().streamReportPdf(cid, slug, filterBody, UUID.randomUUID()),
            pdfBytes -> {
                PrintAttemptRecord rec = printCoordinator.dispatchServerPdf(
                    auth,
                    docId,
                    docVersion,
                    pdfBytes,
                    false,
                    null,
                    slug,
                    filterBody,
                    printableModel
                );
                refreshPrintAttempts(cid);
                statusBannerLabel.setText(
                    "Dispatched " + slug + " PDF (" + pdfBytes.length + " bytes) to PagePrintAdapter ("
                        + rec.state() + ", " + rec.attemptId().toString().substring(0, 8) + ")"
                );
            },
            err -> statusBannerLabel.setText("Report print PDF error: " + extractErrorMessage(err)),
            null
        );
    }

    public void executeDefaultPdfExportDispatch() {
        if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            statusBannerLabel.setText("Connect to MoneyCraft server to export signed PDF");
            return;
        }
        UUID cid = epochGuard.activeCompanyId();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        UUID activeVoucherId = resolveActiveVoucherIdForPrint();
        if (VIEW_VOUCHER_ENTRY.equals(activeViewName) && activeVoucherId != null) {
            Map<String, Object> opts = Map.of("paperSize", printPaperSize, "orientation", printOrientation);
            String suggested = "voucher-" + DesktopPrintCoordinator.truncateClean(voucherNumberField.getText(), 24) + ".pdf";
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                sessionCoordinator.apiClient().streamVoucherPdf(cid, activeVoucherId, opts, UUID.randomUUID()),
                bytes -> saveExportedBytesAndNotify(suggested, bytes, false, "voucher PDF"),
                err -> statusBannerLabel.setText("PDF export error: " + extractErrorMessage(err)),
                null
            );
            return;
        }
        String activeRoute = reportsExplorerPanel != null ? reportsExplorerPanel.currentRoute() : "";
        String slipType = reportsExplorerPanel != null ? reportsExplorerPanel.activeDepositSlipType() : null;
        String slug = DesktopPrintCoordinator.resolveReportPdfSlug(activeViewName, activeRoute, slipType);
        Map<String, Object> filterBody = buildActiveReportPdfFilterBody(slug, activeRoute, false);
        String suggested = slug + "-" + activeReportToDate + ".pdf";
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            sessionCoordinator.apiClient().streamReportPdf(cid, slug, filterBody, UUID.randomUUID()),
            bytes -> saveExportedBytesAndNotify(suggested, bytes, false, slug + " PDF"),
            err -> statusBannerLabel.setText("PDF export error: " + extractErrorMessage(err)),
            null
        );
    }

    public void executeScheduleIiiExcelExport() {
        if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            statusBannerLabel.setText("Connect to MoneyCraft server to export Schedule III Excel (.xlsx)");
            return;
        }
        UUID cid = epochGuard.activeCompanyId();
        LocalDate from = sessionCoordinator.activePeriodFrom();
        LocalDate to = sessionCoordinator.activePeriodTo();
        String scale = reportsExplorerPanel != null ? reportsExplorerPanel.basisConfig().roundingScale() : "UNITS";
        boolean incOpt = reportsExplorerPanel != null && reportsExplorerPanel.basisConfig().includeOptional();
        boolean incPd = reportsExplorerPanel != null && reportsExplorerPanel.basisConfig().includePostDated();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        String suggested = "schedule-iii-" + to + ".xlsx";
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            sessionCoordinator.apiClient().exportScheduleIiiExcel(
                cid, from, to, to, from.minusDays(1), "DIVISION_I", scale, incOpt, incPd
            ),
            bytes -> saveExportedBytesAndNotify(suggested, bytes, true, "Schedule III Excel"),
            err -> statusBannerLabel.setText("Schedule III Excel export error: " + extractErrorMessage(err)),
            null
        );
    }

    private void saveExportedBytesAndNotify(String suggestedName, byte[] bytes, boolean isExcel, String label) {
        try {
            Path saved = printCoordinator.saveExportedFile(shellContentPanel, suggestedName, bytes, isExcel);
            if (saved == null) {
                statusBannerLabel.setText("Cancelled " + label + " export");
            } else {
                statusBannerLabel.setText(
                    "Exported " + label + " (" + bytes.length + " bytes) -> " + saved.getFileName()
                );
            }
        } catch (IOException ex) {
            statusBannerLabel.setText("Failed saving " + label + ": " + ex.getMessage());
        }
    }

    public void executeReconcileUnknownPrintAttempts(String reason) {
        UUID cid = epochGuard.activeCompanyId();
        if (cid != null) {
            DeviceAuthorityContext auth = DesktopPrintCoordinator.interactiveAuthority(cid, "operator");
            for (PrintAttemptRecord rec : printAttemptLedger.listAttemptsForCompany(cid)) {
                if (rec.state() == PrintAttemptState.OUTCOME_UNKNOWN && !rec.unknownReconciled()) {
                    printAttemptLedger.reconcileUnknownAttempt(
                        rec.attemptId(),
                        auth,
                        true,
                        reason == null || reason.isBlank() ? "Operator confirmed paper output" : reason
                    );
                }
            }
            refreshPrintAttempts(cid);
        }
        statusBannerLabel.setText("Reconciled unknown print attempts");
    }

    public void executeAuditedReprint(String reason) {
        UUID cid = epochGuard.activeCompanyId();
        if (cid == null) {
            statusBannerLabel.setText("Select an active company before audited reprint");
            return;
        }
        List<PrintAttemptRecord> attempts = printAttemptLedger.listAttemptsForCompany(cid);
        if (attempts.isEmpty()) {
            statusBannerLabel.setText("No prior print attempts found for audited reprint");
            return;
        }
        int selectedRow = devicePrintLedgerTable != null ? devicePrintLedgerTable.getSelectedRow() : -1;
        PrintAttemptRecord target = selectedRow >= 0 && selectedRow < attempts.size()
            ? attempts.get(selectedRow)
            : attempts.get(attempts.size() - 1);
        DeviceAuthorityContext auth = DesktopPrintCoordinator.interactiveAuthority(cid, "operator");
        String effectiveReason = reason == null || reason.isBlank()
            ? "Operator requested audited duplicate reprint"
            : reason;

        Optional<DesktopPrintCoordinator.PrintAttemptMetadata> metaOpt =
            printCoordinator.metadataForAttempt(target.attemptId());
        if (metaOpt.isPresent()) {
            DesktopPrintCoordinator.PrintAttemptMetadata meta = metaOpt.get();
            if (meta.profileKind() != DesktopPrintCoordinator.OutputProfileKind.OS_PAGE_PDF
                && meta.printableModel() != null) {
                PrintableDocumentModel duplicateModel = meta.printableModel().asDuplicateReprint();
                DeviceProfile rawProfile = printCoordinator.buildProfileForKind(meta.profileKind());
                byte[] compiledDuplicate = printCoordinator.rawDevicePrintCompiler()
                    .compile(duplicateModel, rawProfile, auth);
                PrintAttemptRecord rec = printCoordinator.dispatchAuditedReprintWithRealBytes(
                    target, auth, effectiveReason, compiledDuplicate, meta.profileKind()
                );
                refreshPrintAttempts(cid);
                statusBannerLabel.setText(
                    "Created audited DUPLICATE raw reprint (" + rec.state() + ", "
                        + rec.attemptId().toString().substring(0, 8) + ")"
                );
                return;
            }
            if (sessionCoordinator != null) {
                ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
                if (meta.voucherDocument() && meta.voucherId() != null) {
                    Map<String, Object> dupOpts = new LinkedHashMap<>(meta.filterBody());
                    dupOpts.put("duplicateWatermark", true);
                    DesktopApiClient.deliverOnEdtIfCurrent(
                        epochGuard,
                        snap,
                        sessionCoordinator.apiClient().streamVoucherPdf(cid, meta.voucherId(), dupOpts, UUID.randomUUID()),
                        dupPdfBytes -> {
                            PrintAttemptRecord rec = printCoordinator.dispatchAuditedReprintWithRealBytes(
                                target, auth, effectiveReason, dupPdfBytes, DesktopPrintCoordinator.OutputProfileKind.OS_PAGE_PDF
                            );
                            refreshPrintAttempts(cid);
                            statusBannerLabel.setText(
                                "Created audited DUPLICATE voucher PDF reprint (" + dupPdfBytes.length + " bytes, "
                                    + rec.state() + ")"
                            );
                        },
                        err -> statusBannerLabel.setText("Audited reprint error: " + extractErrorMessage(err)),
                        null
                    );
                    return;
                }
                Map<String, Object> dupFilter = new LinkedHashMap<>(meta.filterBody());
                dupFilter.put("duplicateWatermark", true);
                String slug = meta.reportSlug() != null && !meta.reportSlug().isBlank()
                    ? meta.reportSlug()
                    : "trial-balance";
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard,
                    snap,
                    sessionCoordinator.apiClient().streamReportPdf(cid, slug, dupFilter, UUID.randomUUID()),
                    dupPdfBytes -> {
                        PrintAttemptRecord rec = printCoordinator.dispatchAuditedReprintWithRealBytes(
                            target, auth, effectiveReason, dupPdfBytes, DesktopPrintCoordinator.OutputProfileKind.OS_PAGE_PDF
                        );
                        refreshPrintAttempts(cid);
                        statusBannerLabel.setText(
                            "Created audited DUPLICATE " + slug + " PDF reprint (" + dupPdfBytes.length + " bytes, "
                                + rec.state() + ")"
                        );
                    },
                    err -> statusBannerLabel.setText("Audited reprint error: " + extractErrorMessage(err)),
                    null
                );
                return;
            }
        }

        // Fallback when reprinting an externally recorded ledger attempt with no metadata cache:
        // stream real duplicate PDF from server if connected, or compile real duplicate raw document.
        String activeRoute = reportsExplorerPanel != null ? reportsExplorerPanel.currentRoute() : "";
        String slipType = reportsExplorerPanel != null ? reportsExplorerPanel.activeDepositSlipType() : null;
        String slug = DesktopPrintCoordinator.resolveReportPdfSlug(activeViewName, activeRoute, slipType);
        if (sessionCoordinator != null) {
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            Map<String, Object> dupFilter = buildActiveReportPdfFilterBody(slug, activeRoute, true);
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                sessionCoordinator.apiClient().streamReportPdf(cid, slug, dupFilter, UUID.randomUUID()),
                dupPdfBytes -> {
                    PrintAttemptRecord rec = printCoordinator.dispatchAuditedReprintWithRealBytes(
                        target, auth, effectiveReason, dupPdfBytes, DesktopPrintCoordinator.OutputProfileKind.OS_PAGE_PDF
                    );
                    refreshPrintAttempts(cid);
                    statusBannerLabel.setText(
                        "Created audited DUPLICATE PDF reprint (" + dupPdfBytes.length + " bytes, " + rec.state() + ")"
                    );
                },
                err -> statusBannerLabel.setText("Audited reprint error: " + extractErrorMessage(err)),
                null
            );
            return;
        }
        PrintableDocumentModel dupRaw = buildActivePrintableModel(
            cid, target.documentId(), target.documentVersion(), slug,
            DesktopPrintCoordinator.OutputProfileKind.EPSON_ESC_POS
        ).asDuplicateReprint();
        DeviceProfile rawProfile = printCoordinator.buildProfileForKind(
            DesktopPrintCoordinator.OutputProfileKind.EPSON_ESC_POS
        );
        byte[] rawDupBytes = printCoordinator.rawDevicePrintCompiler().compile(dupRaw, rawProfile, auth);
        printCoordinator.dispatchAuditedReprintWithRealBytes(
            target, auth, effectiveReason, rawDupBytes, DesktopPrintCoordinator.OutputProfileKind.EPSON_ESC_POS
        );
        refreshPrintAttempts(cid);
        statusBannerLabel.setText("Created audited DUPLICATE reprint");
    }

    private UUID resolveActiveVoucherIdForPrint() {
        if (voucherEntryPanel != null && voucherEntryPanel.loadedVoucherId() != null) {
            return voucherEntryPanel.loadedVoucherId();
        }
        return sessionCoordinator != null ? sessionCoordinator.activeVoucherId().orElse(null) : null;
    }

    private Map<String, Object> buildActiveReportPdfFilterBody(
        String slug,
        String activeRoute,
        boolean duplicateWatermark
    ) {
        LocalDate from = sessionCoordinator != null ? sessionCoordinator.activePeriodFrom() : activeReportFromDate;
        LocalDate to = sessionCoordinator != null ? sessionCoordinator.activePeriodTo() : activeReportToDate;
        boolean onTb = VIEW_TRIAL_BALANCE.equals(activeViewName);
        ReportBasisOfValuesDialog.BasisConfig basis = onTb
            ? trialBalanceBasisConfig
            : (reportsExplorerPanel != null ? reportsExplorerPanel.basisConfig() : ReportBasisOfValuesDialog.BasisConfig.defaults());
        AgeingBucketsDialog.AgeingConfig ageing = reportsExplorerPanel != null
            ? reportsExplorerPanel.ageingConfig()
            : AgeingBucketsDialog.AgeingConfig.defaults();
        Map<String, Object> body = new LinkedHashMap<>(DesktopPrintCoordinator.buildStandardReportFilterBody(
            slug,
            activeRoute,
            from,
            to,
            basis,
            ageing,
            onTb ? tbScopedGroupId : (reportsExplorerPanel != null ? reportsExplorerPanel.scopedAccountGroupId() : null),
            onTb ? null : (reportsExplorerPanel != null ? reportsExplorerPanel.scopedLedgerId() : null),
            reportsExplorerPanel != null ? reportsExplorerPanel.scopedCostCategoryId() : null,
            reportsExplorerPanel != null ? reportsExplorerPanel.scopedCostCentreId() : null,
            reportsExplorerPanel != null ? reportsExplorerPanel.activeCostCentreView() : null,
            reportsExplorerPanel != null ? reportsExplorerPanel.scopedStockItemId() : null,
            reportsExplorerPanel != null ? reportsExplorerPanel.scopedStockGroupId() : null,
            reportsExplorerPanel != null && reportsExplorerPanel.isFinancialColumnarMode(),
            duplicateWatermark,
            printPaperSize,
            printOrientation
        ));
        if (reportsExplorerPanel != null && reportsExplorerPanel.isStatutoryOrAuditRouteActive()) {
            if (reportsExplorerPanel.selectedGstRegistrationId() != null) {
                body.put("gstRegistrationId", reportsExplorerPanel.selectedGstRegistrationId().toString());
            }
            if (reportsExplorerPanel.selectedFiscalYearId() != null) {
                body.put("fiscalYearId", reportsExplorerPanel.selectedFiscalYearId().toString());
            }
            body.put("quarter", reportsExplorerPanel.selectedQuarter());
            body.put("returnPeriod", reportsExplorerPanel.activeReturnPeriod());
            body.put("sections", reportsExplorerPanel.activeGstr9Sections());
            if ("edit-log".equals(slug) && reportsExplorerPanel.editLogEntityId() != null) {
                body.put("entityType", reportsExplorerPanel.editLogEntityType());
                body.put("entityId", reportsExplorerPanel.editLogEntityId().toString());
            }
        }
        if (reportsExplorerPanel != null && reportsExplorerPanel.isBankingRouteActive()) {
            UUID bankId = reportsExplorerPanel.selectedBankLedgerId();
            if (bankId != null) {
                body.put("bankLedgerId", bankId.toString());
                body.put("ledgerId", bankId.toString());
            }
            if ("brs".equals(slug)) {
                body.put("includeReconciled", reportsExplorerPanel.brsF12Config().includeReconciled());
            }
            if ("deposit-slip".equals(slug) || "cash-deposit-slip".equals(slug) || "cheque-deposit-slip".equals(slug)) {
                body.put("slipType", reportsExplorerPanel.activeDepositSlipType());
                body.put("type", reportsExplorerPanel.activeDepositSlipType());
            }
            if ("cheque-print".equals(slug)) {
                List<UUID> jIds = reportsExplorerPanel.selectedOrHighlightedBankingJournalIds();
                if (!jIds.isEmpty()) {
                    body.put("journalIds", jIds.stream().map(UUID::toString).toList());
                }
                List<UUID> lIds = reportsExplorerPanel.selectedOrHighlightedChequeLeafIds();
                if (!lIds.isEmpty()) {
                    body.put("leafIds", lIds.stream().map(UUID::toString).toList());
                }
            }
        }
        if (reportsExplorerPanel != null && reportsExplorerPanel.isWave8RouteActive()) {
            if ("migration-reconciliation".equals(slug) && reportsExplorerPanel.activeMigrationJobId() != null) {
                body.put("jobId", reportsExplorerPanel.activeMigrationJobId().toString());
            }
            if ("spreadsheet-reconciliation".equals(slug) && reportsExplorerPanel.activeSpreadsheetBatchId() != null) {
                body.put("batchId", reportsExplorerPanel.activeSpreadsheetBatchId().toString());
            }
            if ("tdl-parity-matrix".equals(slug) && reportsExplorerPanel.activeTdlProjectId() != null) {
                body.put("projectId", reportsExplorerPanel.activeTdlProjectId().toString());
            }
        }
        return body;
    }

    private PrintableDocumentModel buildActivePrintableModel(
        UUID companyId,
        UUID documentId,
        long documentVersion,
        String slug,
        DesktopPrintCoordinator.OutputProfileKind profileKind
    ) {
        String companyName = "MoneyCraft Enterprise";
        for (CompanyDto c : loadedCompanies) {
            if (companyId.equals(c.id())) {
                companyName = c.legalName();
                break;
            }
        }
        List<PrintableLineItem> items = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        String docNum = VIEW_VOUCHER_ENTRY.equals(activeViewName)
            ? voucherNumberField.getText().trim()
            : slug.toUpperCase(Locale.ROOT);
        String party = VIEW_VOUCHER_ENTRY.equals(activeViewName)
            ? voucherLedgerField.getText().trim()
            : activeReportRouteLabel.getText();
        String narration = VIEW_VOUCHER_ENTRY.equals(activeViewName)
            ? voucherNarrationField.getText().trim()
            : ("Period " + activeReportFromDate + " to " + activeReportToDate);

        if (VIEW_VOUCHER_ENTRY.equals(activeViewName)) {
            for (int r = 0; r < Math.min(voucherLinesTableModel.getRowCount(), 20); r++) {
                String desc = String.valueOf(voucherLinesTableModel.getValueAt(r, 1));
                BigDecimal qty = parseSafeBigDecimal(String.valueOf(voucherLinesTableModel.getValueAt(r, 3)), BigDecimal.ONE);
                BigDecimal rate = parseSafeBigDecimal(String.valueOf(voucherLinesTableModel.getValueAt(r, 4)), BigDecimal.ZERO);
                BigDecimal dr = parseSafeBigDecimal(String.valueOf(voucherLinesTableModel.getValueAt(r, 5)), BigDecimal.ZERO);
                BigDecimal cr = parseSafeBigDecimal(String.valueOf(voucherLinesTableModel.getValueAt(r, 6)), BigDecimal.ZERO);
                BigDecimal amt = dr.compareTo(BigDecimal.ZERO) > 0 ? dr : cr;
                if (amt.compareTo(BigDecimal.ZERO) == 0 && rate.compareTo(BigDecimal.ZERO) > 0) {
                    amt = qty.multiply(rate).setScale(2, RoundingMode.HALF_UP);
                }
                items.add(new PrintableLineItem(desc, qty.compareTo(BigDecimal.ZERO) > 0 ? qty : BigDecimal.ONE, "NOS", rate, amt));
                total = total.add(dr);
            }
            if (total.compareTo(BigDecimal.ZERO) == 0) {
                total = parseSafeBigDecimal(voucherDebitField.getText(), BigDecimal.ZERO);
            }
        } else if (VIEW_TRIAL_BALANCE.equals(activeViewName)) {
            for (int i = 0; i < Math.min(visibleTrialBalanceRows.size(), 20); i++) {
                FinancialReportRenderer.FinancialRow row = visibleTrialBalanceRows.get(i);
                BigDecimal dr = FinancialReportRenderer.safe(row.numE());
                BigDecimal cr = FinancialReportRenderer.safe(row.numF());
                BigDecimal amt = dr.compareTo(BigDecimal.ZERO) > 0 ? dr : cr;
                items.add(new PrintableLineItem(rowDisplayLabel(row), BigDecimal.ONE, "AC", amt, amt));
                if (row.depthLevel() == 0) {
                    total = total.add(dr);
                }
            }
        } else if (VIEW_REPORTS_EXPLORER.equals(activeViewName) && reportsExplorerPanel != null) {
            List<FinancialReportRenderer.FinancialRow> rows = reportsExplorerPanel.visibleFinancialRows();
            for (int i = 0; i < Math.min(rows.size(), 20); i++) {
                FinancialReportRenderer.FinancialRow row = rows.get(i);
                BigDecimal a = FinancialReportRenderer.safe(row.numA());
                BigDecimal b = FinancialReportRenderer.safe(row.numB());
                BigDecimal amt = a.compareTo(BigDecimal.ZERO) > 0 ? a : b;
                items.add(new PrintableLineItem(rowDisplayLabel(row), BigDecimal.ONE, "LN", amt, amt));
                total = total.add(amt);
            }
        }

        return DesktopPrintCoordinator.buildPrintableModel(
            companyId,
            companyName,
            documentId,
            documentVersion,
            docNum,
            activeContextDate,
            party,
            narration,
            items,
            total.setScale(2, RoundingMode.HALF_UP),
            profileKind
        );
    }

    private static BigDecimal parseSafeBigDecimal(String raw, BigDecimal fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return new BigDecimal(raw.replace(",", "").replace("\u20B9", "").trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private void loadCompaniesFromServerIfConnected() {
        if (sessionCoordinator == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            sessionCoordinator.apiClient().listCompanies(),
            this::populateCompanies,
            err -> { },
            null
        );
    }

    private void loadTrialBalanceFromServerIfConnected() {
        if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            return;
        }
        UUID companyId = epochGuard.activeCompanyId();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            sessionCoordinator.apiClient().getTrialBalance(
                companyId,
                sessionCoordinator.activePeriodFrom(),
                sessionCoordinator.activePeriodTo(),
                trialBalanceBasisConfig.includeOptional(),
                trialBalanceBasisConfig.includePostDated(),
                trialBalanceBasisConfig.roundingScale()
            ),
            this::populateTrialBalanceReport,
            err -> statusBannerLabel.setText("Failed loading Trial Balance: " + err.getMessage()),
            null
        );
    }

    private void loadDayBookFromServerIfConnected() {
        if (sessionCoordinator == null || epochGuard.activeCompanyId() == null) {
            return;
        }
        UUID companyId = epochGuard.activeCompanyId();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            sessionCoordinator.apiClient().listVouchers(
                companyId,
                sessionCoordinator.activePeriodFrom(),
                sessionCoordinator.activePeriodTo(),
                dayBookPanel.filterVoucherTypeId(),
                null,
                null,
                null,
                dayBookPanel.isIncludeOptional(),
                dayBookPanel.isIncludeCancelled(),
                dayBookPanel.isIncludePostDated(),
                null,
                200
            ),
            page -> populateDayBookRows(page.items()),
            err -> statusBannerLabel.setText("Failed loading Day Book: " + err.getMessage()),
            null
        );
    }

    public void populateMastersFromCoaTree(CoaTreeDto coa) {
        mastersPanel.populateFromCoaTree(coa);
    }

    public void populateMastersFromLedgers(List<LedgerDto> ledgers) {
        mastersPanel.populateFromLedgers(ledgers);
    }

    public void populateDayBookRows(List<VoucherSummaryDto> vouchers) {
        dayBookPanel.populateVouchers(vouchers);
    }

    public void populateBalanceSheetInExplorer(BalanceSheetReportDto bs) {
        reportsExplorerPanel.populateBalanceSheet(bs);
    }

    public void populateProfitAndLossInExplorer(ProfitAndLossReportDto pnl) {
        reportsExplorerPanel.populateProfitAndLoss(pnl);
    }

    public void populateAccountBookInExplorer(AccountBookReportDto book) {
        reportsExplorerPanel.populateAccountBook(book);
    }

    public void populateExceptionReportInExplorer(AccountBookReportDto.ExceptionReportDto exc) {
        reportsExplorerPanel.populateExceptionReport(exc);
    }

    public void populateStatisticsInExplorer(AccountBookReportDto.StatisticsReportDto stats) {
        reportsExplorerPanel.populateStatistics(stats);
    }

    public JTable companyTable() {
        return companyTable;
    }

    public JTextField createCompanyCodeField() {
        return createCompanyCodeField;
    }

    public JTextField createCompanyNameField() {
        return createCompanyNameField;
    }

    public JTextField createCompanyAddressField() {
        return createCompanyAddressField;
    }

    public JComboBox<String> createCompanyStateComboBox() {
        return createCompanyStateComboBox;
    }

    public JTextField createCompanyPincodeField() {
        return createCompanyPincodeField;
    }

    public JTextField createCompanyTelephoneField() {
        return createCompanyTelephoneField;
    }

    public JTextField createCompanyEmailField() {
        return createCompanyEmailField;
    }

    public JTextField createCompanyPanField() {
        return createCompanyPanField;
    }

    public JTextField createCompanyTanField() {
        return createCompanyTanField;
    }

    public JTextField createCompanyCinField() {
        return createCompanyCinField;
    }

    public JTextField createCompanyFyFromField() {
        return createCompanyFyFromField;
    }

    public JTextField createCompanyBooksFromField() {
        return createCompanyBooksFromField;
    }

    public JLabel companyFormErrorLabel() {
        return companyFormErrorLabel;
    }

    public JCheckBox f11MaintainAccountsCheckBox() {
        return f11MaintainAccountsCheckBox;
    }

    public JCheckBox f11BillWiseCheckBox() {
        return f11BillWiseCheckBox;
    }

    public JCheckBox f11CostCentresCheckBox() {
        return f11CostCentresCheckBox;
    }

    public JCheckBox f11MaintainInventoryCheckBox() {
        return f11MaintainInventoryCheckBox;
    }

    public JCheckBox f11InventoryIntegratedCheckBox() {
        return f11InventoryIntegratedCheckBox;
    }

    public JCheckBox f11MultiplePriceLevelsCheckBox() {
        return f11MultiplePriceLevelsCheckBox;
    }

    public JCheckBox f11BatchesCheckBox() {
        return f11BatchesCheckBox;
    }

    public JCheckBox f11GstEnabledCheckBox() {
        return f11GstEnabledCheckBox;
    }

    public JTextField f11GstinField() {
        return f11GstinField;
    }

    public JTextField f11EWayBillThresholdField() {
        return f11EWayBillThresholdField;
    }

    public JCheckBox f11TdsEnabledCheckBox() {
        return f11TdsEnabledCheckBox;
    }

    public JCheckBox f11TcsEnabledCheckBox() {
        return f11TcsEnabledCheckBox;
    }

    public JCheckBox f11PayrollEnabledCheckBox() {
        return f11PayrollEnabledCheckBox;
    }

    public JCheckBox f11McaEditLogCheckBox() {
        return f11McaEditLogCheckBox;
    }

    public JLabel f11ErrorLabel() {
        return f11ErrorLabel;
    }

    public CompanyF12ConfigDto activeF12Config() {
        return activeF12Config;
    }

    public String activeF12ConfigEtag() {
        return activeF12ConfigEtag;
    }

    public Map<String, JCheckBox> f12CheckBoxes() {
        return Collections.unmodifiableMap(f12CheckBoxes);
    }

    public JComboBox<String> f12ReportFormatBox() {
        return f12ReportFormatBox;
    }

    public JComboBox<String> f12ScaleFactorBox() {
        return f12ScaleFactorBox;
    }

    public JLabel f12ErrorLabel() {
        return f12ErrorLabel;
    }

    public JTextField contextDateInputField() {
        return contextDateInputField;
    }

    public JLabel contextDateErrorLabel() {
        return contextDateErrorLabel;
    }

    public JTextField reportFromDateInputField() {
        return reportFromDateInputField;
    }

    public JTextField reportToDateInputField() {
        return reportToDateInputField;
    }

    public JLabel reportPeriodErrorLabel() {
        return reportPeriodErrorLabel;
    }

    public int goToStackDepth() {
        return goToStack.size();
    }

    public Component lastRestoredFocusComponent() {
        return lastRestoredFocusComponent;
    }

    public JTextField goToSearchField() {
        return goToSearchField;
    }

    public JList<String> goToResultsList() {
        return goToResultsList;
    }

    public JTextField smartFindSearchField() {
        return smartFindSearchField;
    }

    public JList<String> smartFindResultsList() {
        return smartFindResultsList;
    }

    public String smartFindScope() {
        return smartFindScope;
    }

    public JTextField commandsMenuSearchField() {
        return commandsMenuSearchField;
    }

    public JList<String> commandsMenuResultsList() {
        return commandsMenuResultsList;
    }

    public List<String> commandsMenuEntries() {
        return commandsMenuFiltered.stream().map(CommandPaletteEntry::commandId).toList();
    }

    public JComboBox<ShortcutMode> keyboardModeComboBox() {
        return keyboardModeComboBox;
    }

    public JComboBox<String> keyboardProfileComboBox() {
        return keyboardProfileComboBox;
    }

    public JComboBox<String> keyboardOverrideCommandBox() {
        return keyboardOverrideCommandBox;
    }

    public JTextField keyboardOverrideChordField() {
        return keyboardOverrideChordField;
    }

    public JLabel keyboardSettingsErrorLabel() {
        return keyboardSettingsErrorLabel;
    }

    public JCheckBox keyboardModalWedgeCheckBox() {
        return keyboardModalWedgeCheckBox;
    }

    public boolean isGoToLauncherSwitchMode() {
        return goToLauncherSwitchMode;
    }

    private static String canonicalContextForOverrideCommand(String commandId) {
        if (commandId == null) {
            return "keyboard.settings";
        }
        return switch (commandId) {
            case "journal.saveDraft", "editor.discard", "editor.stay" -> "editor.dirty";
            case "journal.approve" -> "journal.approveConfirm";
            case "journal.post" -> "journal.postConfirm";
            case "company.open" -> "company.pick";
            case "company.features" -> "f11.companyFeatures";
            case "company.configure" -> "company.configure";
            case "ledger.create", "ledger.select" -> "ledger.lookup";
            case "ledger.save" -> "ledger.create";
            case "smartFind.toggleScope" -> "search.smartFind";
            case "preferences.reloadLatest", "preferences.reapplyMine" -> "preferences.conflict";
            case "print.configure" -> "print.configure";
            default -> "keyboard.settings";
        };
    }

    public JMenu topMenuByKey(String key) {
        return key == null ? null : topMenusByKey.get(key.toUpperCase(Locale.ROOT));
    }

    public boolean isTopMenuDropdownOpen() {
        return topMenuDropdownOpen;
    }

    public JPanel shellContentPanel() {
        return shellContentPanel;
    }

    public MastersWorkbenchPanel mastersPanel() {
        return mastersPanel;
    }

    private static LocalDate parseFlexibleLocalDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        for (DateTimeFormatter fmt : FLEXIBLE_DATE_FORMATS) {
            try {
                return LocalDate.parse(trimmed, fmt);
            } catch (DateTimeParseException ignored) {
                // Try next accepted Tally/ISO date pattern
            }
        }
        return null;
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String extractErrorMessage(Throwable err) {
        if (err == null) {
            return "Unexpected error";
        }
        Throwable cause = err instanceof java.util.concurrent.CompletionException && err.getCause() != null
            ? err.getCause()
            : err;
        if (cause instanceof ApiProblemException prob) {
            return prob.errorCode() + " (" + prob.statusCode() + "): " + prob.title();
        }
        return cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
    }

    private static boolean fuzzyMatches(String haystack, String needle) {
        if (needle == null || needle.isEmpty()) {
            return true;
        }
        String lowerHaystack = haystack == null ? "" : haystack.toLowerCase(Locale.ROOT);
        if (lowerHaystack.contains(needle)) {
            return true;
        }
        String[] tokens = needle.split("\\s+");
        for (String token : tokens) {
            if (!token.isEmpty() && !lowerHaystack.contains(token)) {
                return false;
            }
        }
        return true;
    }

    private static void moveListSelection(JList<?> list, int delta) {
        if (list == null) {
            return;
        }
        int size = list.getModel().getSize();
        if (size <= 0) {
            return;
        }
        int current = list.getSelectedIndex();
        int next = current < 0 ? 0 : Math.max(0, Math.min(size - 1, current + delta));
        list.setSelectedIndex(next);
        list.ensureIndexIsVisible(next);
    }

    private static String safeAmountText(BigDecimal val) {
        return val == null ? "0.00" : val.toPlainString();
    }

    private static void layoutRecursively(Component component) {
        component.doLayout();
        if (component instanceof java.awt.Container container) {
            for (Component child : container.getComponents()) {
                layoutRecursively(child);
            }
        }
    }

    private record SavedGoToFrameState(
        String viewName,
        String masterRoute,
        String reportRoute,
        String ledgerText,
        String debitText,
        String creditText,
        String narrationText,
        boolean dirty,
        String voucherType,
        Component focusedComponent,
        boolean preserveReportState,
        int restoredReportRow
    ) {
    }

    private record GoToDestination(
        String id,
        String category,
        String label,
        String keywords,
        Runnable activator
    ) {
        String searchText() {
            return category + " " + label + " " + keywords;
        }
    }

    private record SmartFindHit(
        String entityType,
        String title,
        String subtitle,
        String route,
        UUID companyId
    ) {
    }

    private record CommandPaletteEntry(
        String commandId,
        String label,
        BooleanSupplier enabledPredicate,
        Runnable handler
    ) {
    }

    private static final class SimpleDocumentListener implements DocumentListener {
        private final Runnable onChange;

        private SimpleDocumentListener(Runnable onChange) {
            this.onChange = onChange;
        }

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
    }

    /**
     * Recursive-descent exact {@link BigDecimal} expression evaluator for commercial calculator
     * inputs ({@code +}, {@code -}, {@code *}, {@code /}, unary {@code +}/{@code -}, and nested
     * parentheses {@code (...)}) with zero IEEE-754 floating-point math.
     */
    private static final class ExactDecimalExpressionParser {
        private final String input;
        private int pos;

        private ExactDecimalExpressionParser(String input) {
            this.input = input;
        }

        private BigDecimal parse() {
            BigDecimal value = parseExpression();
            skipWhitespace();
            if (pos < input.length()) {
                throw new IllegalArgumentException(
                    "Unexpected token at index " + pos + " in calculator expression: " + input
                );
            }
            return value;
        }

        private BigDecimal parseExpression() {
            BigDecimal left = parseTerm();
            while (true) {
                skipWhitespace();
                if (pos < input.length() && input.charAt(pos) == '+') {
                    pos++;
                    left = left.add(parseTerm());
                } else if (pos < input.length() && input.charAt(pos) == '-') {
                    pos++;
                    left = left.subtract(parseTerm());
                } else {
                    return left;
                }
            }
        }

        private BigDecimal parseTerm() {
            BigDecimal left = parseFactor();
            while (true) {
                skipWhitespace();
                if (pos < input.length() && input.charAt(pos) == '*') {
                    pos++;
                    left = left.multiply(parseFactor());
                } else if (pos < input.length() && input.charAt(pos) == '/') {
                    pos++;
                    BigDecimal divisor = parseFactor();
                    left = left.divide(divisor, 10, RoundingMode.HALF_UP);
                } else {
                    return left;
                }
            }
        }

        private BigDecimal parseFactor() {
            skipWhitespace();
            if (pos < input.length() && input.charAt(pos) == '+') {
                pos++;
                return parseFactor();
            }
            if (pos < input.length() && input.charAt(pos) == '-') {
                pos++;
                return parseFactor().negate();
            }
            if (pos < input.length() && input.charAt(pos) == '(') {
                pos++;
                BigDecimal inner = parseExpression();
                skipWhitespace();
                if (pos >= input.length() || input.charAt(pos) != ')') {
                    throw new IllegalArgumentException("Missing closing parenthesis in calculator expression: " + input);
                }
                pos++;
                return inner;
            }
            int start = pos;
            while (pos < input.length()) {
                char c = input.charAt(pos);
                if (Character.isDigit(c) || c == '.') {
                    pos++;
                } else {
                    break;
                }
            }
            if (start == pos) {
                throw new IllegalArgumentException("Expected numeric literal at index " + pos + " in: " + input);
            }
            return new BigDecimal(input.substring(start, pos));
        }

        private void skipWhitespace() {
            while (pos < input.length() && Character.isWhitespace(input.charAt(pos))) {
                pos++;
            }
        }
    }

    private static void runOnEdtNow(Runnable task) {
        if (SwingUtilities.isEventDispatchThread()) {
            task.run();
            return;
        }
        try {
            SwingUtilities.invokeAndWait(task);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted waiting for Swing EDT", ex);
        } catch (InvocationTargetException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException rt) {
                throw rt;
            }
            throw new IllegalStateException("Swing EDT task failed", cause);
        }
    }

    private record ModalUiSnapshot(
        long generation,
        String contextId,
        String title,
        Component bodyOrNull,
        List<ModalActionSpec> actions,
        Runnable acceptHandler,
        SecondaryMasterModalPanel secondaryPanel,
        EditLogRedlinePanel editLogPanel,
        StrictMasterComboBox.SpellingErrorEvent spellingErrorEvent
    ) {
    }
}
