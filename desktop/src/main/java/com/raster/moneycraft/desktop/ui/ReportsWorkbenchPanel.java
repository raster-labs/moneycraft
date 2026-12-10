package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.ApiProblemException;
import com.raster.moneycraft.desktop.client.ContextEpochGuard;
import com.raster.moneycraft.desktop.client.DesktopApiClient;
import com.raster.moneycraft.desktop.client.DesktopSessionCoordinator;
import com.raster.moneycraft.desktop.client.dto.AccountBookReportDto;
import com.raster.moneycraft.desktop.client.dto.ApproveVoucherCommand;
import com.raster.moneycraft.desktop.client.dto.BalanceSheetReportDto;
import com.raster.moneycraft.desktop.client.dto.BankingDtos;
import com.raster.moneycraft.desktop.client.dto.CompanyF12ConfigDto;
import com.raster.moneycraft.desktop.client.dto.CursorPageDto;
import com.raster.moneycraft.desktop.client.dto.FinancialReportDtos;
import com.raster.moneycraft.desktop.client.dto.GovernmentVaultDtos;
import com.raster.moneycraft.desktop.client.dto.LedgerDto;
import com.raster.moneycraft.desktop.client.dto.MasterDtos;
import com.raster.moneycraft.desktop.client.dto.ProfitAndLossReportDto;
import com.raster.moneycraft.desktop.client.dto.RejectVoucherCommand;
import com.raster.moneycraft.desktop.client.dto.StatutoryDtos;
import com.raster.moneycraft.desktop.client.dto.SupplyChainDtos;
import com.raster.moneycraft.desktop.client.dto.VoucherSummaryDto;
import com.raster.moneycraft.desktop.client.dto.Wave8AdminDataOpsDtos;
import com.raster.moneycraft.desktop.client.dto.Wave8MigrationExchangeDtos;
import com.raster.moneycraft.desktop.keyboard.StateTokenRole;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.lang.reflect.InvocationTargetException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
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
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.table.DefaultTableCellRenderer;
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

    // Wave 5 Financial Statements, Progressive Drill-Down & Analytical Controls state (GAP-W5-SWG-002..005)
    private final JPanel financialToolbar;
    private final JLabel financialDrillBreadcrumbLabel;
    private final JComboBox<String> scheduleIiiSectionCombo;
    private final JComboBox<String> costCentreViewCombo;
    private final JButton scheduleIiiExcelButton;
    private boolean syncingFinancialPickers;

    private final Deque<FinancialReportRenderer.FinancialDrillFrame> financialDrillStack = new ArrayDeque<>();
    private final List<FinancialReportRenderer.FinancialRow> fullFinancialRows = new ArrayList<>();
    private final List<FinancialReportRenderer.FinancialRow> visibleFinancialRows = new ArrayList<>();
    private final Set<String> explodedRowKeys = new LinkedHashSet<>();
    private final Map<Integer, BalanceSheetReportDto> comparativeBalanceSheets = new LinkedHashMap<>();
    private final Map<Integer, ProfitAndLossReportDto> comparativeProfitAndLosses = new LinkedHashMap<>();

    private String[] activeFinancialHeaders = new String[0];
    private boolean activeFinancialHasFooter;
    private String activeFinancialTotalStrategy = "NONE";
    private boolean financialDetailedMode;
    private boolean financialMonthlyMode;
    private boolean financialColumnarMode;
    private boolean financialLedgerWiseMode;
    private AgeingBucketsDialog.AgeingConfig ageingConfig = AgeingBucketsDialog.AgeingConfig.defaults();
    private UUID scopedAccountGroupId;
    private UUID scopedLedgerId;
    private UUID scopedCostCategoryId;
    private UUID scopedCostCentreId;
    private String activeCostCentreView = "CATEGORY_SUMMARY";
    private String activeScheduleIiiSection = "ALL";
    private int pendingRestoredRowIndex = -1;

    private BalanceSheetReportDto lastBalanceSheet;
    private ProfitAndLossReportDto lastProfitAndLoss;
    private FinancialReportDtos.ScheduleIiiReportDto lastScheduleIii;
    private FinancialReportDtos.CashFlowReportDto lastCashFlow;
    private FinancialReportDtos.FundsFlowReportDto lastFundsFlow;
    private FinancialReportDtos.RatioAnalysisReportDto lastRatioAnalysis;
    private FinancialReportDtos.AgeingReportDto lastAgeingReport;
    private FinancialReportDtos.CostCentreReportDto lastCostCentreReport;
    private AccountBookReportDto lastAccountBook;
    private AccountBookReportDto.StatisticsReportDto lastStatistics;
    private AccountBookReportDto.ExceptionReportDto lastExceptionReport;

    @FunctionalInterface
    public interface EntityEditLogHandler {
        void open(String entityType, UUID entityId, String label);
    }

    @FunctionalInterface
    public interface ExportSaveHandler {
        void save(String suggestedFileName, byte[] payload, String successSummary);
    }

    // Wave 6 Statutory Compliance & Cryptographic Audit Workbench state (GAP-W6-SWG-001..010)
    private final JPanel statutoryToolbar;
    private final JComboBox<String> gstRegistrationCombo;
    private final JComboBox<String> fiscalYearCombo;
    private final JComboBox<String> quarterCombo;
    private final JTextField returnPeriodField;
    private final JComboBox<String> gstr1SectionCombo;
    private final JComboBox<String> gstr2bStatusCombo;
    private final JTextField gstr2bToleranceField;
    private final JComboBox<String> gstr9SectionsCombo;
    private final JComboBox<String> gstr9FormatCombo;
    private final JComboBox<String> imsViewCombo;
    private final JComboBox<String> imsSectionCombo;
    private final JComboBox<String> tdsFvuFormatCombo;
    private final JComboBox<String> editLogEntityTypeCombo;
    private final JComboBox<String> editLogOperationCombo;
    private final JTextField editLogSearchField;
    private final JButton statUncertainBtn;
    private final JButton statResolveBtn;
    private final JButton statImportBtn;
    private final JButton statManualMatchBtn;
    private final JButton statImsSetActionBtn;
    private final JButton statImsRemarksBtn;
    private final JButton statGstinLookupBtn;
    private final JButton statGenerateBtn;
    private final JButton statCancelNicBtn;
    private final JButton statPartBBtn;
    private final JButton statExtendBtn;
    private final JButton statChallanBtn;
    private final JButton statValidateFvuBtn;
    private final JButton statVerifyChainBtn;
    private final JButton statEnterQuarantineBtn;
    private final JButton statRecoverQuarantineBtn;
    private final JButton statExportBtn;

    private boolean syncingStatutoryPickers;
    private boolean systemQuarantined;
    private final List<MasterDtos.GstRegistrationDto> cachedGstRegistrations = new ArrayList<>();
    private final List<StatutoryDtos.FiscalYearDto> cachedFiscalYears = new ArrayList<>();
    private final List<StatutoryReportRenderer.StatutoryRow> visibleStatutoryRows = new ArrayList<>();
    private StatutoryDtos.Gstr1ReportDto lastGstr1Report;
    private List<StatutoryDtos.UncertainTransactionDto> lastGstUncertain = List.of();
    private StatutoryDtos.Gstr2bReconciliationResponseDto lastGstr2bRecon;
    private List<StatutoryDtos.ImsInvoiceDto> lastImsInvoices = List.of();
    private List<StatutoryDtos.ImsBooksViewRowDto> lastImsBooksView = List.of();
    private StatutoryDtos.Gstr3bReportDto lastGstr3bReport;
    private StatutoryDtos.Gstr9ReportDto lastGstr9Report;
    private List<StatutoryDtos.EinvoiceRegisterRowDto> lastEinvoiceRows = List.of();
    private List<StatutoryDtos.EwayBillRegisterRowDto> lastEwayBillRows = List.of();
    private StatutoryDtos.TdsForm26qReportDto lastTdsFormReport;
    private List<StatutoryDtos.TdsDeductionRowDto> lastTdsDeductions = List.of();
    private List<StatutoryDtos.TdsChallanDto> lastTdsChallans = List.of();
    private StatutoryDtos.EditLogExplorerResponseDto lastEditLogExplorer;
    private StatutoryDtos.AuditChainVerifyDto lastAuditVerify;
    private StatutoryDtos.AuditForensicEventsResponseDto lastAuditForensics;
    private String imsViewMode = "DEFAULT";

    // Wave 7 Banking, Auto-BRS, Cheques, Deposit Slips, PDC, OCR & SUPER_ADMIN Vault state (W7-SWG-001..011)
    private final JPanel bankingVaultToolbar;
    private final JComboBox<String> bankingLedgerCombo;
    private final JComboBox<String> brsBucketCombo;
    private final JComboBox<String> chequeBucketCombo;
    private final JTextField chequeSearchField;
    private final JComboBox<String> depositSlipTypeCombo;
    private final JComboBox<String> pdcStatusCombo;
    private final JComboBox<String> vaultTabCombo;
    private final JLabel stepUpCountdownLabel;
    private final JButton bnkImportStmtBtn;
    private final JButton bnkAutoMatchBtn;
    private final JButton bnkBrsConfigBtn;
    private final JButton bnkAcceptMatchBtn;
    private final JButton bnkRejectMatchBtn;
    private final JButton bnkUnmatchBtn;
    private final JButton bnkCreateVchBtn;
    private final JButton bnkManualRecBtn;
    private final JButton bnkCreateChqBookBtn;
    private final JButton bnkChqCancelBtn;
    private final JButton bnkChqBlankBtn;
    private final JButton bnkChqPrintCfgBtn;
    private final JButton bnkChqPrintPdfBtn;
    private final JButton bnkCashDenomBtn;
    private final JButton bnkPdcRegularizeBtn;
    private final JButton bnkOcrStageBtn;
    private final JButton bnkOcrReviewBtn;
    private final JButton bnkOcrRejectBtn;
    private final JButton vaultCreateProfileBtn;
    private final JButton vaultStageCredBtn;
    private final JButton vaultRotateCredBtn;
    private final JButton vaultValidateBtn;
    private final JButton vaultActivateBtn;
    private final JButton vaultDisableBtn;
    private final JButton vaultPullStmtBtn;
    private final JButton vaultStagePayoutBtn;
    private final Timer stepUpCountdownTimer;

    private boolean syncingBankingPickers;
    private final AtomicLong approvalQueueReloadEpoch = new AtomicLong(0L);
    private final AtomicLong bankingRouteLoadSeq = new AtomicLong(0L);
    private final AtomicLong routeLoadSeq = new AtomicLong(0L);
    private final List<BankingDtos.BankLedgerBrsOverviewDto> cachedBankOverviews = new ArrayList<>();
    private final List<LedgerDto> cachedBankLedgers = new ArrayList<>();
    private final List<LedgerDto> cachedAllCompanyLedgers = new ArrayList<>();
    private final List<BankingReportRenderer.BankingRow> visibleBankingRows = new ArrayList<>();
    private UUID selectedBankLedgerId;
    private CompanyF12ConfigDto.BankingBrsF12ConfigDto brsF12Config = CompanyF12ConfigDto.BankingBrsF12ConfigDto.defaults();
    private BankingDtos.BrsSummaryDto lastBrsSummary;
    private BankingDtos.BrsPotentialMatchesSummaryDto lastBrsPotentialMatches;
    private List<BankingDtos.ChequeBookDto> lastChequeBooks = List.of();
    private BankingDtos.ChequeRegisterResponseDto lastChequeRegister;
    private BankingDtos.ChequePrintConfigDto lastChequePrintConfig;
    private List<BankingDtos.ChequePendingPrintDto> lastPendingPrintCheques = List.of();
    private BankingDtos.DepositSlipListResponseDto lastDepositSlips;
    private BankingDtos.PostDatedSummaryDto lastPostDatedSummary;
    private List<BankingDtos.OcrStagedDocumentDto> lastOcrDocuments = List.of();
    private List<GovernmentVaultDtos.GovernmentIntegrationProfileDto> lastVaultProfiles = List.of();
    private GovernmentVaultDtos.GovernmentInterfaceInventoryResponse lastVaultInventory;
    private GovernmentVaultDtos.OutboundConnectorStatusResponse lastSpiStatus;
    private List<GovernmentVaultDtos.ProfileAuditEntryDto> lastVaultAudit = List.of();
    private List<BankingDtos.ConnectedBankStagingDto> lastConnectedBankStaging = List.of();
    private OffsetDateTime activeStepUpExpiresAt;

    private Runnable onRequestBankStatementImportModal;
    private Runnable onRequestBrsConfigureModal;
    private Consumer<BankingDtos.BrsAllocationRowDto> onRequestManualReconcileModal;
    private Consumer<BankingDtos.BrsPotentialMatchItemDto> onRequestRejectBrsMatchModal;
    private Consumer<List<BankingDtos.BrsStatementLineDto>> onRequestCreateBankVoucherModal;
    private Runnable onRequestChequeBookCreateModal;
    private BiConsumer<BankingDtos.ChequeRegisterEntryDto, String> onRequestChequeStatusModal;
    private Runnable onRequestChequePrintConfigModal;
    private Runnable onRequestChequePrintPdfDispatch;
    private Consumer<BankingDtos.CashDepositSlipDto> onRequestCashDenominationModal;
    private Consumer<BankingDtos.PostDatedVoucherRowDto> onRequestPdcRegularizeModal;
    private Consumer<BankingDtos.PostDatedVoucherRowDto> onRequestPdcCancelModal;
    private Runnable onRequestOcrStageModal;
    private Consumer<BankingDtos.OcrStagedDocumentDto> onRequestOcrReviewModal;
    private Consumer<BankingDtos.OcrStagedDocumentDto> onRequestOcrRejectModal;
    private Consumer<GovernmentVaultDtos.GovernmentIntegrationProfileDto> onRequestVaultProfileEditorModal;
    private BiConsumer<GovernmentVaultDtos.GovernmentIntegrationProfileDto, Boolean> onRequestVaultCredentialModal;
    private Consumer<GovernmentVaultDtos.GovernmentIntegrationProfileDto> onRequestVaultValidateAction;
    private Consumer<GovernmentVaultDtos.GovernmentIntegrationProfileDto> onRequestVaultActivateAction;
    private Consumer<GovernmentVaultDtos.GovernmentIntegrationProfileDto> onRequestVaultDisableModal;
    private Consumer<GovernmentVaultDtos.GovernmentIntegrationProfileDto> onRequestConnectedBankPullModal;
    private Consumer<GovernmentVaultDtos.GovernmentIntegrationProfileDto> onRequestConnectedBankPayoutModal;

    // Wave 8 Native .1800 Migration, 7-Step Spreadsheet, Exchange, Extensions/TDL, Admin & Alt+Y Data Ops state
    private final JPanel wave8Toolbar;
    private final JComboBox<String> w8MigrationEntityFilterCombo;
    private final JButton w8MigStageBtn;
    private final JButton w8MigInspectBtn;
    private final JButton w8MigCommitBtn;
    private final JButton w8MigCancelBtn;
    private final JButton w8SheetWizardBtn;
    private final JButton w8SheetResumeBtn;
    private final JButton w8SheetCancelBtn;
    private final JButton w8SheetErrorsCsvBtn;
    private final JButton w8SheetReconCsvBtn;
    private final JButton w8ExgXmlJsonBtn;
    private final JButton w8ExgResolveExcBtn;
    private final JButton w8ExgCreateSyncBtn;
    private final JButton w8ExgExecSyncBtn;
    private final JComboBox<String> w8ExtTabCombo;
    private final JButton w8ExtCreateFieldBtn;
    private final JButton w8ExtEditFieldBtn;
    private final JButton w8ExtDeleteFieldBtn;
    private final JButton w8ExtCreatePkgBtn;
    private final JButton w8ExtValidatePkgBtn;
    private final JButton w8ExtActivatePkgBtn;
    private final JButton w8ExtSuspendPkgBtn;
    private final JButton w8ExtRetirePkgBtn;
    private final JButton w8ExtSandboxBtn;
    private final JButton w8ExtAnalyzeTdlBtn;
    private final JButton w8ExtExportTdlJsonBtn;
    private final JButton w8ExtExportTdlCsvBtn;
    private final JButton w8ExtOdbcBtn;
    private final JComboBox<String> w8AdminTabCombo;
    private final JButton w8AdminCreateUserBtn;
    private final JButton w8AdminStatusBtn;
    private final JButton w8AdminResetPwdBtn;
    private final JButton w8AdminGrantsBtn;
    private final JButton w8AdminIssueKeyBtn;
    private final JButton w8AdminRevokeKeyBtn;
    private final JButton w8AdminRevokePasskeyBtn;
    private final JButton w8AdminToggleOidcBtn;
    private final JButton w8AdminTotpBtn;
    private final JButton w8LockPeriodBtn;
    private final JButton w8LockFyBtn;
    private final JButton w8DataBackupBtn;
    private final JButton w8DataDownloadBackupBtn;
    private final JButton w8DataRestoreBtn;
    private final JButton w8DataSplitBtn;
    private final JButton w8DataVerifyBtn;
    private final JButton w8DataRepairBtn;

    private boolean syncingWave8Pickers;
    private final List<Wave8WorkbenchRenderer.Wave8Row> visibleWave8Rows = new ArrayList<>();
    private List<Wave8MigrationExchangeDtos.ImportJobSummaryDto> lastMigrationJobs = List.of();
    private Wave8MigrationExchangeDtos.ImportJobProofDto activeMigrationProof;
    private Wave8MigrationExchangeDtos.ImportStagingRecordsPageDto activeMigrationRecordsPage;
    private List<Wave8MigrationExchangeDtos.SpreadsheetBatchDto> lastSpreadsheetBatches = List.of();
    private Wave8MigrationExchangeDtos.SpreadsheetBatchDto activeSpreadsheetBatch;
    private List<Wave8MigrationExchangeDtos.SpreadsheetTemplateDto> lastSpreadsheetTemplates = List.of();
    private List<Wave8MigrationExchangeDtos.ImportExceptionItemDto> lastImportExceptions = List.of();
    private List<Wave8MigrationExchangeDtos.SyncRuleDto> lastSyncRules = List.of();
    private String lastExchangeSummary;
    private List<Wave8MigrationExchangeDtos.CustomFieldDefDto> lastCustomFields = List.of();
    private List<Wave8MigrationExchangeDtos.ExtensionPackageDto> lastExtensionPackages = List.of();
    private List<Wave8MigrationExchangeDtos.TdlImportProjectDto> lastTdlProjects = List.of();
    private Wave8MigrationExchangeDtos.TdlImportProjectDto activeTdlProject;
    private Wave8MigrationExchangeDtos.OdbcProjectionQueryResponse lastOdbcResponse;
    private Wave8MigrationExchangeDtos.EvaluatePreviewResponse lastFeelDmnResponse;
    private List<Wave8AdminDataOpsDtos.AdminPrincipalRecordDto> lastAdminPrincipals = List.of();
    private List<Wave8AdminDataOpsDtos.ServiceKeySummaryDto> lastServiceKeys = List.of();
    private List<Wave8AdminDataOpsDtos.PasskeySummaryDto> lastPasskeys = List.of();
    private List<Wave8AdminDataOpsDtos.OidcIssuerDto> lastOidcIssuers = List.of();
    private List<Wave8AdminDataOpsDtos.OidcLinkDto> lastOidcLinks = List.of();
    private Wave8AdminDataOpsDtos.TotpStatusDto lastTotpStatus;
    private List<Wave8AdminDataOpsDtos.FiscalYearLockDto> lastFiscalYearLocks = List.of();
    private List<Wave8AdminDataOpsDtos.AccountingPeriodDto> lastFiscalPeriods = List.of();
    private List<Wave8AdminDataOpsDtos.BackupSnapshotDto> lastCompanyBackups = List.of();
    private Wave8AdminDataOpsDtos.RestoreCompanyResultDto lastRestoreResult;
    private List<Wave8AdminDataOpsDtos.SplitJobDto> lastSplitJobs = List.of();
    private Wave8AdminDataOpsDtos.SplitJobDto lastSplitPreview;
    private Wave8MigrationExchangeDtos.DataVerificationReportDto lastVerificationReport;
    private List<Wave8AdminDataOpsDtos.DataRepairRunDto> lastRepairRuns = List.of();

    private Runnable onRequestStageLegacy1800Modal;
    private Runnable onRequestGuidedSpreadsheetModal;
    private Runnable onRequestXmlJsonExModal;
    private Consumer<Wave8MigrationExchangeDtos.ImportExceptionItemDto> onRequestResolveExceptionModal;
    private Runnable onRequestCreateSyncRuleModal;
    private Consumer<Wave8MigrationExchangeDtos.CustomFieldDefDto> onRequestCustomFieldModal;
    private Runnable onRequestExtensionPackageModal;
    private Runnable onRequestFeelDmnSandboxModal;
    private Runnable onRequestAnalyzeTdlModal;
    private Runnable onRequestOdbcQueryModal;
    private Runnable onRequestCreatePrincipalModal;
    private BiConsumer<Wave8AdminDataOpsDtos.AdminPrincipalRecordDto, Boolean> onRequestPrincipalStatusOrResetModal;
    private Consumer<Wave8AdminDataOpsDtos.AdminPrincipalRecordDto> onRequestPrincipalGrantsModal;
    private Runnable onRequestIssueServiceKeyModal;
    private Consumer<Wave8AdminDataOpsDtos.ServiceKeySummaryDto> onRequestRevokeServiceKeyAction;
    private Runnable onRequestTotpMfaModal;
    private Consumer<Wave8AdminDataOpsDtos.AccountingPeriodDto> onRequestLockPeriodModal;
    private Consumer<Wave8AdminDataOpsDtos.FiscalYearLockDto> onRequestLockFiscalYearModal;
    private Runnable onRequestCompanyBackupModal;
    private Consumer<Wave8AdminDataOpsDtos.BackupSnapshotDto> onRequestCompanyRestoreModal;
    private Runnable onRequestSplitFiscalYearModal;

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
    private Consumer<String> onOpenMasterRoute;
    private Runnable onOpenDayBook;
    private Runnable onRequestAgeingBucketsModal;
    private Runnable onRequestSwitchTargetModal;
    private Runnable onRequestScheduleIiiExcelExport;
    private Runnable onRequestAutoColumnModal;
    private Runnable onReturnToOriginatingView;
    private Consumer<StatutoryDtos.UncertainTransactionDto> onRequestUncertainResolveModal;
    private Runnable onRequestGstr2bImportModal;
    private Consumer<StatutoryDtos.Gstr2bReconciliationRowDto> onRequestGstr2bManualMatchModal;
    private BiConsumer<List<UUID>, StatutoryDtos.ImsInvoiceDto> onRequestImsActionModal;
    private Runnable onRequestImsImportModal;
    private BiConsumer<List<UUID>, StatutoryDtos.ImsInvoiceDto> onRequestImsRemarksModal;
    private Consumer<String> onRequestGstinLookupModal;
    private BiConsumer<Boolean, StatutoryReportRenderer.StatutoryRow> onRequestNicCancelModal;
    private Consumer<Boolean> onRequestNicOfflineImportModal;
    private BiConsumer<Boolean, StatutoryReportRenderer.StatutoryRow> onRequestEwbPartBModal;
    private Consumer<StatutoryReportRenderer.StatutoryRow> onRequestEwbExtendModal;
    private Runnable onRequestTdsChallanModal;
    private Runnable onRequestEnterQuarantineModal;
    private Runnable onRequestRecoverQuarantineModal;
    private Consumer<StatutoryDtos.AuditChainVerifyDto> onAuditChainVerified;
    private EntityEditLogHandler onOpenEntityEditLog;
    private ExportSaveHandler onSaveExportedBytes;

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

        this.financialDrillBreadcrumbLabel = new JLabel("");
        this.financialDrillBreadcrumbLabel.setFont(theme.bodyFont(12));
        this.financialDrillBreadcrumbLabel.setForeground(BrandSwingTheme.INK);

        this.scheduleIiiSectionCombo = new JComboBox<>(new String[]{"ALL", "BALANCE_SHEET", "PNL", "NOTES"});
        this.scheduleIiiSectionCombo.setFont(theme.bodyFont(12));
        this.scheduleIiiSectionCombo.addActionListener(e -> {
            if (!syncingFinancialPickers && "REPORT:SCHEDULE_III".equals(currentRoute)) {
                this.activeScheduleIiiSection = String.valueOf(scheduleIiiSectionCombo.getSelectedItem());
                rerenderCachedFinancialReport();
            }
        });

        this.costCentreViewCombo = new JComboBox<>(new String[]{
            "CATEGORY_SUMMARY", "COST_CENTRE_BREAKUP", "LEDGER_BREAKUP", "GROUP_BREAKUP"
        });
        this.costCentreViewCombo.setFont(theme.bodyFont(12));
        this.costCentreViewCombo.addActionListener(e -> {
            if (!syncingFinancialPickers && "STATEMENT:COST_CENTRES".equals(currentRoute)) {
                this.activeCostCentreView = String.valueOf(costCentreViewCombo.getSelectedItem());
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        JButton finBasisBtn = theme.createStyledActionButton("Basis [Ctrl+B]", StateTokenRole.ACTION_SECONDARY);
        finBasisBtn.addActionListener(e -> {
            if (onRequestBasisOfValuesModal != null) {
                onRequestBasisOfValuesModal.run();
            }
        });
        JButton finFormatBtn = theme.createStyledActionButton("Format [Ctrl+H]", StateTokenRole.ACTION_SECONDARY);
        finFormatBtn.addActionListener(e -> toggleHorizontalVerticalFormat());
        JButton finSwitchBtn = theme.createStyledActionButton("Switch [F4]", StateTokenRole.ACTION_SECONDARY);
        finSwitchBtn.addActionListener(e -> triggerFinancialF4Switch());
        JButton finF5Btn = theme.createStyledActionButton("Ledger-Wise [F5]", StateTokenRole.ACTION_SECONDARY);
        finF5Btn.addActionListener(e -> triggerFinancialF5LedgerWise());
        JButton finF6Btn = theme.createStyledActionButton("Monthly/Age [F6]", StateTokenRole.ACTION_SECONDARY);
        finF6Btn.addActionListener(e -> triggerFinancialF6MonthlyOrAgeing());
        JButton finF7Btn = theme.createStyledActionButton("% [F7]", StateTokenRole.ACTION_SECONDARY);
        finF7Btn.addActionListener(e -> triggerFinancialF7Percentages());
        JButton finF8Btn = theme.createStyledActionButton("Columnar [F8]", StateTokenRole.ACTION_SECONDARY);
        finF8Btn.addActionListener(e -> triggerFinancialF8Columnar());
        JButton finAddColBtn = theme.createStyledActionButton("+ Col [Alt+C]", StateTokenRole.ACTION_SECONDARY);
        finAddColBtn.addActionListener(e -> {
            if (onRequestAddColumnModal != null) {
                onRequestAddColumnModal.run();
            }
        });
        JButton finAutoColBtn = theme.createStyledActionButton("Auto Col [Alt+N]", StateTokenRole.ACTION_SECONDARY);
        finAutoColBtn.addActionListener(e -> {
            if (onRequestAutoColumnModal != null) {
                onRequestAutoColumnModal.run();
            } else {
                generateAutoQuarterlyColumns();
            }
        });
        this.scheduleIiiExcelButton = theme.createStyledActionButton("Excel [Alt+E]", StateTokenRole.ACTION_PRIMARY);
        this.scheduleIiiExcelButton.addActionListener(e -> {
            if (onRequestScheduleIiiExcelExport != null) {
                onRequestScheduleIiiExcelExport.run();
            }
        });
        JButton finBackBtn = theme.createStyledActionButton("Back [Esc]", StateTokenRole.ACTION_SECONDARY);
        finBackBtn.addActionListener(e -> stepUpDrillDown());

        this.financialToolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 3));
        this.financialToolbar.setBackground(BrandSwingTheme.PAPER);
        this.financialToolbar.add(financialDrillBreadcrumbLabel);
        this.financialToolbar.add(scheduleIiiSectionCombo);
        this.financialToolbar.add(costCentreViewCombo);
        this.financialToolbar.add(finBasisBtn);
        this.financialToolbar.add(finFormatBtn);
        this.financialToolbar.add(finSwitchBtn);
        this.financialToolbar.add(finF5Btn);
        this.financialToolbar.add(finF6Btn);
        this.financialToolbar.add(finF7Btn);
        this.financialToolbar.add(finF8Btn);
        this.financialToolbar.add(finAddColBtn);
        this.financialToolbar.add(finAutoColBtn);
        this.financialToolbar.add(scheduleIiiExcelButton);
        this.financialToolbar.add(finBackBtn);
        this.financialToolbar.setVisible(false);

        this.gstRegistrationCombo = new JComboBox<>(new String[]{"All GSTINs"});
        this.gstRegistrationCombo.setFont(theme.identifierMonoFont(12));
        this.gstRegistrationCombo.addActionListener(e -> {
            if (!syncingStatutoryPickers && isStatutoryOrAuditRouteActive()) {
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        this.fiscalYearCombo = new JComboBox<>(new String[]{"Active FY"});
        this.fiscalYearCombo.setFont(theme.bodyFont(12));
        this.fiscalYearCombo.addActionListener(e -> {
            if (!syncingStatutoryPickers && isStatutoryOrAuditRouteActive()) {
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        this.quarterCombo = new JComboBox<>(new String[]{"Q1", "Q2", "Q3", "Q4"});
        this.quarterCombo.setFont(theme.bodyFont(12));
        this.quarterCombo.addActionListener(e -> {
            if (!syncingStatutoryPickers && isTdsOrTcsRoute(currentRoute)) {
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        this.returnPeriodField = new JTextField("042026", 7);
        this.returnPeriodField.setFont(theme.identifierMonoFont(12));
        this.returnPeriodField.addActionListener(e -> {
            if (isStatutoryOrAuditRouteActive()) {
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        this.gstr1SectionCombo = new JComboBox<>(new String[]{
            "ALL", "B2B", "B2CL", "B2CS", "CDNR", "CDNUR", "EXP", "AT", "ATADJ", "EXEMPT", "HSN", "HSN_B2B", "HSN_B2C", "DOC_SUMMARY"
        });
        this.gstr1SectionCombo.setFont(theme.bodyFont(12));
        this.gstr1SectionCombo.addActionListener(e -> {
            if (!syncingStatutoryPickers && lastGstr1Report != null
                && ("STAT_REPORT:GSTR_1".equals(currentRoute) || "STAT_REPORT:HSN_SUMMARY".equals(currentRoute))) {
                applyStatutoryTable(StatutoryReportRenderer.renderGstr1(lastGstr1Report, activeGstr1Section()));
            }
        });

        this.gstr2bStatusCombo = new JComboBox<>(new String[]{
            "ALL", "MATCHED", "MISMATCHED", "AVAILABLE_ONLY_IN_2B", "AVAILABLE_ONLY_IN_BOOKS"
        });
        this.gstr2bStatusCombo.setFont(theme.bodyFont(12));
        this.gstr2bStatusCombo.addActionListener(e -> {
            if (!syncingStatutoryPickers && "STAT_REPORT:GSTR_2B".equals(currentRoute)) {
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        this.gstr2bToleranceField = new JTextField("1.00", 5);
        this.gstr2bToleranceField.setFont(theme.amountFont(12));
        this.gstr2bToleranceField.addActionListener(e -> {
            if ("STAT_REPORT:GSTR_2B".equals(currentRoute)) {
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        this.gstr9SectionsCombo = new JComboBox<>(new String[]{"ALL_SECTIONS", "HSN_ONLY"});
        this.gstr9SectionsCombo.setFont(theme.bodyFont(12));
        this.gstr9SectionsCombo.addActionListener(e -> {
            if (!syncingStatutoryPickers && "STAT_REPORT:GSTR_9".equals(currentRoute)) {
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        this.gstr9FormatCombo = new JComboBox<>(new String[]{"XLSX", "JSON"});
        this.gstr9FormatCombo.setFont(theme.bodyFont(12));

        this.imsViewCombo = new JComboBox<>(new String[]{"DEFAULT", "RECON", "ACTION", "BOOKS"});
        this.imsViewCombo.setFont(theme.bodyFont(12));
        this.imsViewCombo.addActionListener(e -> {
            if (!syncingStatutoryPickers && "STAT_REPORT:IMS".equals(currentRoute)) {
                setImsViewMode(String.valueOf(imsViewCombo.getSelectedItem()));
            }
        });

        this.imsSectionCombo = new JComboBox<>(new String[]{
            "ALL", "B2B", "B2BA", "B2BCN", "B2BDN", "CDNRA", "B2BDNA", "IMPGA", "IMPGSEZA"
        });
        this.imsSectionCombo.setFont(theme.bodyFont(12));
        this.imsSectionCombo.addActionListener(e -> {
            if (!syncingStatutoryPickers && "STAT_REPORT:IMS".equals(currentRoute)) {
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        this.tdsFvuFormatCombo = new JComboBox<>(new String[]{"FVU", "TXT"});
        this.tdsFvuFormatCombo.setFont(theme.bodyFont(12));

        List<String> entityChoices = new ArrayList<>();
        entityChoices.add("ALL");
        entityChoices.addAll(EditLogRedlinePanel.ALL_18_EXPLORER_ENTITY_TYPES);
        this.editLogEntityTypeCombo = new JComboBox<>(entityChoices.toArray(String[]::new));
        this.editLogEntityTypeCombo.setFont(theme.bodyFont(12));
        this.editLogEntityTypeCombo.addActionListener(e -> {
            if (!syncingStatutoryPickers && "AUDIT:EDIT_LOG".equals(currentRoute)) {
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        this.editLogOperationCombo = new JComboBox<>(new String[]{
            "ALL", "CREATE", "ALTER", "CANCEL", "DELETE", "APPROVE", "REJECT", "MIGRATE_IN"
        });
        this.editLogOperationCombo.setFont(theme.bodyFont(12));
        this.editLogOperationCombo.addActionListener(e -> {
            if (!syncingStatutoryPickers && "AUDIT:EDIT_LOG".equals(currentRoute)) {
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        this.editLogSearchField = new JTextField("", 14);
        this.editLogSearchField.setFont(theme.bodyFont(12));
        this.editLogSearchField.addActionListener(e -> {
            if ("AUDIT:EDIT_LOG".equals(currentRoute)) {
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        this.statUncertainBtn = theme.createStyledActionButton("Uncertain [Ctrl+J]", StateTokenRole.ACTION_SECONDARY);
        this.statUncertainBtn.addActionListener(e -> activateRoute("STAT_REPORT:GST_UNCERTAIN", null));

        this.statResolveBtn = theme.createStyledActionButton("Resolve [Alt+S]", StateTokenRole.ACTION_PRIMARY);
        this.statResolveBtn.addActionListener(e -> triggerStatutoryResolveOrMatch());

        this.statImportBtn = theme.createStyledActionButton("Import JSON [Alt+O]", StateTokenRole.ACTION_SECONDARY);
        this.statImportBtn.addActionListener(e -> triggerStatutoryImport());

        this.statManualMatchBtn = theme.createStyledActionButton("Manual Match [Alt+S]", StateTokenRole.ACTION_PRIMARY);
        this.statManualMatchBtn.addActionListener(e -> triggerStatutoryResolveOrMatch());

        this.statImsSetActionBtn = theme.createStyledActionButton("Set Action [F10]", StateTokenRole.ACTION_PRIMARY);
        this.statImsSetActionBtn.addActionListener(e -> triggerImsSetAction());

        this.statImsRemarksBtn = theme.createStyledActionButton("Remarks [Alt+W]", StateTokenRole.ACTION_SECONDARY);
        this.statImsRemarksBtn.addActionListener(e -> triggerImsRemarks());

        this.statGstinLookupBtn = theme.createStyledActionButton("GSTIN Lookup [Shift+F9]", StateTokenRole.ACTION_SECONDARY);
        this.statGstinLookupBtn.addActionListener(e -> triggerGstinLookup());

        this.statGenerateBtn = theme.createStyledActionButton("Generate [F8]", StateTokenRole.ACTION_PRIMARY);
        this.statGenerateBtn.addActionListener(e -> triggerNicGenerate());

        this.statCancelNicBtn = theme.createStyledActionButton("Cancel [Alt+X]", StateTokenRole.ACTION_DANGER);
        this.statCancelNicBtn.addActionListener(e -> triggerNicCancel());

        this.statPartBBtn = theme.createStyledActionButton("Part-B [Alt+B]", StateTokenRole.ACTION_SECONDARY);
        this.statPartBBtn.addActionListener(e -> triggerEwbPartB());

        this.statExtendBtn = theme.createStyledActionButton("Extend [Alt+V]", StateTokenRole.ACTION_SECONDARY);
        this.statExtendBtn.addActionListener(e -> triggerEwbExtend());

        this.statChallanBtn = theme.createStyledActionButton("Challan/Map [Alt+C]", StateTokenRole.ACTION_PRIMARY);
        this.statChallanBtn.addActionListener(e -> triggerTdsChallanModal());

        this.statValidateFvuBtn = theme.createStyledActionButton("Validate FVU [Alt+V]", StateTokenRole.ACTION_SECONDARY);
        this.statValidateFvuBtn.addActionListener(e -> triggerValidateTdsFvu());

        this.statVerifyChainBtn = theme.createStyledActionButton("Verify Chain [F5]", StateTokenRole.ACTION_PRIMARY);
        this.statVerifyChainBtn.addActionListener(e -> loadRouteFromServerIfConnected(currentRoute, null));

        this.statEnterQuarantineBtn = theme.createStyledActionButton("Enter Quarantine", StateTokenRole.ACTION_DANGER);
        this.statEnterQuarantineBtn.addActionListener(e -> {
            if (onRequestEnterQuarantineModal != null) {
                onRequestEnterQuarantineModal.run();
            }
        });

        this.statRecoverQuarantineBtn = theme.createStyledActionButton("Recover Quarantine", StateTokenRole.ACTION_PRIMARY);
        this.statRecoverQuarantineBtn.addActionListener(e -> {
            if (onRequestRecoverQuarantineModal != null) {
                onRequestRecoverQuarantineModal.run();
            }
        });

        this.statExportBtn = theme.createStyledActionButton("Export [Alt+E]", StateTokenRole.ACTION_PRIMARY);
        this.statExportBtn.addActionListener(e -> triggerExportActiveStatutory());

        this.statutoryToolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 3));
        this.statutoryToolbar.setBackground(BrandSwingTheme.PAPER);
        this.statutoryToolbar.add(gstRegistrationCombo);
        this.statutoryToolbar.add(fiscalYearCombo);
        this.statutoryToolbar.add(quarterCombo);
        this.statutoryToolbar.add(returnPeriodField);
        this.statutoryToolbar.add(gstr1SectionCombo);
        this.statutoryToolbar.add(gstr2bStatusCombo);
        this.statutoryToolbar.add(gstr2bToleranceField);
        this.statutoryToolbar.add(gstr9SectionsCombo);
        this.statutoryToolbar.add(gstr9FormatCombo);
        this.statutoryToolbar.add(imsViewCombo);
        this.statutoryToolbar.add(imsSectionCombo);
        this.statutoryToolbar.add(tdsFvuFormatCombo);
        this.statutoryToolbar.add(editLogEntityTypeCombo);
        this.statutoryToolbar.add(editLogOperationCombo);
        this.statutoryToolbar.add(editLogSearchField);
        this.statutoryToolbar.add(statUncertainBtn);
        this.statutoryToolbar.add(statResolveBtn);
        this.statutoryToolbar.add(statImportBtn);
        this.statutoryToolbar.add(statManualMatchBtn);
        this.statutoryToolbar.add(statImsSetActionBtn);
        this.statutoryToolbar.add(statImsRemarksBtn);
        this.statutoryToolbar.add(statGstinLookupBtn);
        this.statutoryToolbar.add(statGenerateBtn);
        this.statutoryToolbar.add(statCancelNicBtn);
        this.statutoryToolbar.add(statPartBBtn);
        this.statutoryToolbar.add(statExtendBtn);
        this.statutoryToolbar.add(statChallanBtn);
        this.statutoryToolbar.add(statValidateFvuBtn);
        this.statutoryToolbar.add(statVerifyChainBtn);
        this.statutoryToolbar.add(statEnterQuarantineBtn);
        this.statutoryToolbar.add(statRecoverQuarantineBtn);
        this.statutoryToolbar.add(statExportBtn);
        this.statutoryToolbar.setVisible(false);

        // Wave 7 Banking, Auto-BRS, Cheques, Deposit Slips, PDC, OCR & SUPER_ADMIN Vault toolbar
        this.bankingLedgerCombo = new JComboBox<>(new String[]{"-- Select Bank Ledger [F4] --"});
        this.bankingLedgerCombo.setFont(theme.bodyFont(12));
        this.bankingLedgerCombo.addActionListener(e -> {
            if (!syncingBankingPickers) {
                int idx = bankingLedgerCombo.getSelectedIndex();
                this.selectedBankLedgerId = resolveBankLedgerIdAtComboIndex(idx);
                if (isBankingRoute(currentRoute)) {
                    loadRouteFromServerIfConnected(currentRoute, null);
                }
            }
        });

        this.brsBucketCombo = new JComboBox<>(new String[]{
            "ALL_BOOKS", "EXACT", "PROBABLE", "UNMATCHED_BANK", "UNMATCHED_BOOKS"
        });
        this.brsBucketCombo.setFont(theme.bodyFont(12));
        this.brsBucketCombo.addActionListener(e -> {
            if (!syncingBankingPickers && "BANKING:BRS".equals(currentRoute) && lastBrsSummary != null) {
                applyBankingTable(BankingReportRenderer.renderBrsDetail(
                    lastBrsSummary, lastBrsPotentialMatches, activeBrsBucket(), selectedRowKeys
                ));
            }
        });

        this.chequeBucketCombo = new JComboBox<>(new String[]{
            "ALL", "AVAILABLE", "UNRECONCILED", "RECONCILED", "BLANK", "CANCELLED", "POST_DATED", "OUT_OF_RANGE"
        });
        this.chequeBucketCombo.setFont(theme.bodyFont(12));
        this.chequeBucketCombo.addActionListener(e -> {
            if (!syncingBankingPickers && "BANKING:CHEQUE_REGISTER".equals(currentRoute)) {
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        this.chequeSearchField = new JTextField("", 14);
        this.chequeSearchField.setFont(theme.bodyFont(12));
        this.chequeSearchField.addActionListener(e -> {
            if ("BANKING:CHEQUE_REGISTER".equals(currentRoute)) {
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        this.depositSlipTypeCombo = new JComboBox<>(new String[]{"CHEQUE", "CASH"});
        this.depositSlipTypeCombo.setFont(theme.bodyFont(12));
        this.depositSlipTypeCombo.addActionListener(e -> {
            if (!syncingBankingPickers && "BANKING:DEPOSIT_SLIP".equals(currentRoute)) {
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        this.pdcStatusCombo = new JComboBox<>(new String[]{"ALL", "DUE", "FUTURE"});
        this.pdcStatusCombo.setFont(theme.bodyFont(12));
        this.pdcStatusCombo.addActionListener(e -> {
            if (!syncingBankingPickers && "BANKING:POST_DATED".equals(currentRoute)) {
                loadRouteFromServerIfConnected(currentRoute, null);
            }
        });

        this.vaultTabCombo = new JComboBox<>(new String[]{"PROFILES", "INVENTORY", "AUDIT", "CONNECTED_STAGING"});
        this.vaultTabCombo.setFont(theme.bodyFont(12));
        this.vaultTabCombo.addActionListener(e -> {
            if (!syncingBankingPickers && "AUDIT:GOV_INTEGRATIONS".equals(currentRoute)) {
                onVaultTabChanged();
            }
        });

        this.stepUpCountdownLabel = new JLabel("Step-Up: Not Verified");
        this.stepUpCountdownLabel.setFont(theme.identifierMonoFont(12));
        this.stepUpCountdownLabel.setForeground(BrandSwingTheme.FOLD);
        this.stepUpCountdownTimer = new Timer(1000, e -> refreshStepUpCountdownDisplay());

        this.bnkImportStmtBtn = theme.createStyledActionButton("Import Stmt [Alt+O]", StateTokenRole.ACTION_PRIMARY);
        this.bnkImportStmtBtn.addActionListener(e -> triggerBankStatementImport());
        this.bnkAutoMatchBtn = theme.createStyledActionButton("Auto-Match [Alt+M]", StateTokenRole.ACTION_PRIMARY);
        this.bnkAutoMatchBtn.addActionListener(e -> triggerAutoMatchBrs());
        this.bnkBrsConfigBtn = theme.createStyledActionButton("BRS Config [F12]", StateTokenRole.ACTION_SECONDARY);
        this.bnkBrsConfigBtn.addActionListener(e -> triggerBrsConfigure());
        this.bnkManualRecBtn = theme.createStyledActionButton("Set/Clear Bank Date", StateTokenRole.ACTION_SECONDARY);
        this.bnkManualRecBtn.addActionListener(e -> triggerManualReconcileHighlighted());
        this.bnkAcceptMatchBtn = theme.createStyledActionButton("Accept [Alt+A]", StateTokenRole.ACTION_PRIMARY);
        this.bnkAcceptMatchBtn.addActionListener(e -> triggerAcceptProbableMatch());
        this.bnkRejectMatchBtn = theme.createStyledActionButton("Reject [Alt+R]", StateTokenRole.ACTION_DANGER);
        this.bnkRejectMatchBtn.addActionListener(e -> triggerRejectProbableMatch());
        this.bnkUnmatchBtn = theme.createStyledActionButton("Unmatch [Alt+U]", StateTokenRole.ACTION_DANGER);
        this.bnkUnmatchBtn.addActionListener(e -> triggerUnmatchConfirmedMatch());
        this.bnkCreateVchBtn = theme.createStyledActionButton("Create Vch [Alt+C/V]", StateTokenRole.ACTION_PRIMARY);
        this.bnkCreateVchBtn.addActionListener(e -> triggerCreateVoucherFromSelectedBankLines());
        this.bnkCreateChqBookBtn = theme.createStyledActionButton("+ Cheque Book [Alt+Shift+N]", StateTokenRole.ACTION_PRIMARY);
        this.bnkCreateChqBookBtn.addActionListener(e -> triggerCreateChequeBook());
        this.bnkChqCancelBtn = theme.createStyledActionButton("Cancel Leaf [Alt+X]", StateTokenRole.ACTION_DANGER);
        this.bnkChqCancelBtn.addActionListener(e -> triggerChequeLeafStatusModal("CANCELLED"));
        this.bnkChqBlankBtn = theme.createStyledActionButton("Mark Blank [Alt+B]", StateTokenRole.ACTION_SECONDARY);
        this.bnkChqBlankBtn.addActionListener(e -> triggerChequeLeafStatusModal("BLANK"));
        this.bnkChqPrintCfgBtn = theme.createStyledActionButton("CTS-2010 Dims [F12]", StateTokenRole.ACTION_SECONDARY);
        this.bnkChqPrintCfgBtn.addActionListener(e -> triggerChequePrintConfig());
        this.bnkChqPrintPdfBtn = theme.createStyledActionButton("Print Cheque PDF [Ctrl+P]", StateTokenRole.ACTION_PRIMARY);
        this.bnkChqPrintPdfBtn.addActionListener(e -> triggerChequePrintPdf());
        this.bnkCashDenomBtn = theme.createStyledActionButton("Cash Denom [Enter]", StateTokenRole.ACTION_PRIMARY);
        this.bnkCashDenomBtn.addActionListener(e -> triggerCashDenominationModal());
        this.bnkPdcRegularizeBtn = theme.createStyledActionButton("Regularize PDC [Alt+R]", StateTokenRole.ACTION_PRIMARY);
        this.bnkPdcRegularizeBtn.addActionListener(e -> triggerPdcRegularize());
        this.bnkOcrStageBtn = theme.createStyledActionButton("Stage OCR [Alt+A]", StateTokenRole.ACTION_PRIMARY);
        this.bnkOcrStageBtn.addActionListener(e -> triggerOcrStage());
        this.bnkOcrReviewBtn = theme.createStyledActionButton("Review/Convert [Enter]", StateTokenRole.ACTION_PRIMARY);
        this.bnkOcrReviewBtn.addActionListener(e -> triggerOcrReviewOrConvert());
        this.bnkOcrRejectBtn = theme.createStyledActionButton("Reject OCR [Alt+X]", StateTokenRole.ACTION_DANGER);
        this.bnkOcrRejectBtn.addActionListener(e -> triggerOcrReject());

        this.vaultCreateProfileBtn = theme.createStyledActionButton("+ Profile [Alt+A]", StateTokenRole.ACTION_PRIMARY);
        this.vaultCreateProfileBtn.addActionListener(e -> triggerVaultProfileEditor(false));
        this.vaultStageCredBtn = theme.createStyledActionButton("Stage Creds [Alt+S]", StateTokenRole.ACTION_PRIMARY);
        this.vaultStageCredBtn.addActionListener(e -> triggerVaultCredentialStage(false));
        this.vaultRotateCredBtn = theme.createStyledActionButton("Rotate Creds [Alt+R]", StateTokenRole.ACTION_SECONDARY);
        this.vaultRotateCredBtn.addActionListener(e -> triggerVaultCredentialStage(true));
        this.vaultValidateBtn = theme.createStyledActionButton("Probe 202 [Alt+V]", StateTokenRole.ACTION_SECONDARY);
        this.vaultValidateBtn.addActionListener(e -> triggerVaultValidate());
        this.vaultActivateBtn = theme.createStyledActionButton("Activate [Ctrl+Shift+A]", StateTokenRole.ACTION_PRIMARY);
        this.vaultActivateBtn.addActionListener(e -> triggerVaultActivate());
        this.vaultDisableBtn = theme.createStyledActionButton("Disable [Alt+X]", StateTokenRole.ACTION_DANGER);
        this.vaultDisableBtn.addActionListener(e -> triggerVaultDisable());
        this.vaultPullStmtBtn = theme.createStyledActionButton("Pull Stmt [F8]", StateTokenRole.ACTION_PRIMARY);
        this.vaultPullStmtBtn.addActionListener(e -> triggerConnectedBankPull());
        this.vaultStagePayoutBtn = theme.createStyledActionButton("Stage Payout [F9]", StateTokenRole.ACTION_SECONDARY);
        this.vaultStagePayoutBtn.addActionListener(e -> triggerConnectedBankPayout());

        this.bankingVaultToolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 3));
        this.bankingVaultToolbar.setBackground(BrandSwingTheme.PAPER);
        this.bankingVaultToolbar.add(bankingLedgerCombo);
        this.bankingVaultToolbar.add(brsBucketCombo);
        this.bankingVaultToolbar.add(chequeBucketCombo);
        this.bankingVaultToolbar.add(chequeSearchField);
        this.bankingVaultToolbar.add(depositSlipTypeCombo);
        this.bankingVaultToolbar.add(pdcStatusCombo);
        this.bankingVaultToolbar.add(vaultTabCombo);
        this.bankingVaultToolbar.add(stepUpCountdownLabel);
        this.bankingVaultToolbar.add(bnkImportStmtBtn);
        this.bankingVaultToolbar.add(bnkAutoMatchBtn);
        this.bankingVaultToolbar.add(bnkBrsConfigBtn);
        this.bankingVaultToolbar.add(bnkManualRecBtn);
        this.bankingVaultToolbar.add(bnkAcceptMatchBtn);
        this.bankingVaultToolbar.add(bnkRejectMatchBtn);
        this.bankingVaultToolbar.add(bnkUnmatchBtn);
        this.bankingVaultToolbar.add(bnkCreateVchBtn);
        this.bankingVaultToolbar.add(bnkCreateChqBookBtn);
        this.bankingVaultToolbar.add(bnkChqCancelBtn);
        this.bankingVaultToolbar.add(bnkChqBlankBtn);
        this.bankingVaultToolbar.add(bnkChqPrintCfgBtn);
        this.bankingVaultToolbar.add(bnkChqPrintPdfBtn);
        this.bankingVaultToolbar.add(bnkCashDenomBtn);
        this.bankingVaultToolbar.add(bnkPdcRegularizeBtn);
        this.bankingVaultToolbar.add(bnkOcrStageBtn);
        this.bankingVaultToolbar.add(bnkOcrReviewBtn);
        this.bankingVaultToolbar.add(bnkOcrRejectBtn);
        this.bankingVaultToolbar.add(vaultCreateProfileBtn);
        this.bankingVaultToolbar.add(vaultStageCredBtn);
        this.bankingVaultToolbar.add(vaultRotateCredBtn);
        this.bankingVaultToolbar.add(vaultValidateBtn);
        this.bankingVaultToolbar.add(vaultActivateBtn);
        this.bankingVaultToolbar.add(vaultDisableBtn);
        this.bankingVaultToolbar.add(vaultPullStmtBtn);
        this.bankingVaultToolbar.add(vaultStagePayoutBtn);
        this.bankingVaultToolbar.setVisible(false);

        // Wave 8 Native .1800 Migration, 7-Step Spreadsheet, Exchange, Extensions/TDL, Admin & Alt+Y Data Ops toolbar
        this.w8MigrationEntityFilterCombo = new JComboBox<>(new String[]{
            "ALL", "GROUP", "LEDGER", "UOM", "GODOWN", "STOCK_GROUP", "STOCK_ITEM", "VOUCHER"
        });
        this.w8MigrationEntityFilterCombo.setFont(theme.bodyFont(12));
        this.w8MigrationEntityFilterCombo.addActionListener(e -> {
            if (!syncingWave8Pickers && "EXCHANGE:LEGACY_1800".equals(currentRoute) && activeMigrationProof != null) {
                loadMigrationProofAndRecords(activeMigrationProof.effectiveJobId());
            }
        });
        this.w8MigStageBtn = theme.createStyledActionButton("Stage .1800 [Alt+Shift+S]", StateTokenRole.ACTION_PRIMARY);
        this.w8MigStageBtn.addActionListener(e -> triggerStageLegacy1800());
        this.w8MigInspectBtn = theme.createStyledActionButton("Inspect Proof & Records", StateTokenRole.ACTION_SECONDARY);
        this.w8MigInspectBtn.addActionListener(e -> triggerInspectSelectedMigrationJob());
        this.w8MigCommitBtn = theme.createStyledActionButton("Atomic Commit (0.00 Gate)", StateTokenRole.ACTION_PRIMARY);
        this.w8MigCommitBtn.setEnabled(false);
        this.w8MigCommitBtn.addActionListener(e -> triggerCommitSelectedMigrationJob());
        this.w8MigCancelBtn = theme.createStyledActionButton("Cancel Staged Batch", StateTokenRole.ACTION_DANGER);
        this.w8MigCancelBtn.addActionListener(e -> triggerCancelSelectedMigrationJob());

        this.w8SheetWizardBtn = theme.createStyledActionButton("7-Step Wizard [Alt+Shift+U]", StateTokenRole.ACTION_PRIMARY);
        this.w8SheetWizardBtn.addActionListener(e -> triggerOpenGuidedSpreadsheetWizard());
        this.w8SheetResumeBtn = theme.createStyledActionButton("Resume Batch", StateTokenRole.ACTION_PRIMARY);
        this.w8SheetResumeBtn.addActionListener(e -> triggerResumeSelectedSpreadsheetBatch());
        this.w8SheetCancelBtn = theme.createStyledActionButton("Cancel Batch", StateTokenRole.ACTION_DANGER);
        this.w8SheetCancelBtn.addActionListener(e -> triggerCancelSelectedSpreadsheetBatch());
        this.w8SheetErrorsCsvBtn = theme.createStyledActionButton("Errors CSV", StateTokenRole.ACTION_SECONDARY);
        this.w8SheetErrorsCsvBtn.addActionListener(e -> triggerDownloadSelectedSpreadsheetCsv(false));
        this.w8SheetReconCsvBtn = theme.createStyledActionButton("Reconciliation CSV", StateTokenRole.ACTION_SECONDARY);
        this.w8SheetReconCsvBtn.addActionListener(e -> triggerDownloadSelectedSpreadsheetCsv(true));

        this.w8ExgXmlJsonBtn = theme.createStyledActionButton("XML / JSONEx / Excel", StateTokenRole.ACTION_PRIMARY);
        this.w8ExgXmlJsonBtn.addActionListener(e -> triggerOpenXmlJsonExModal());
        this.w8ExgResolveExcBtn = theme.createStyledActionButton("Resolve Exception [Alt+R]", StateTokenRole.ACTION_PRIMARY);
        this.w8ExgResolveExcBtn.addActionListener(e -> triggerResolveHighlightedException());
        this.w8ExgCreateSyncBtn = theme.createStyledActionButton("+ Sync Rule", StateTokenRole.ACTION_SECONDARY);
        this.w8ExgCreateSyncBtn.addActionListener(e -> triggerCreateSyncRule());
        this.w8ExgExecSyncBtn = theme.createStyledActionButton("Execute Sync Rule", StateTokenRole.ACTION_PRIMARY);
        this.w8ExgExecSyncBtn.addActionListener(e -> triggerExecuteSelectedSyncRule());

        this.w8ExtTabCombo = new JComboBox<>(new String[]{"PACKAGES", "CUSTOM_FIELDS", "TDL_IMPORTER", "ODBC"});
        this.w8ExtTabCombo.setFont(theme.bodyFont(12));
        this.w8ExtTabCombo.addActionListener(e -> {
            if (!syncingWave8Pickers && currentRoute.startsWith("EXTENSION:")) {
                loadExtensionTabFromServer();
            }
        });
        this.w8ExtCreateFieldBtn = theme.createStyledActionButton("+ Custom Field", StateTokenRole.ACTION_PRIMARY);
        this.w8ExtCreateFieldBtn.addActionListener(e -> triggerCustomFieldModal(false));
        this.w8ExtEditFieldBtn = theme.createStyledActionButton("Edit Field", StateTokenRole.ACTION_SECONDARY);
        this.w8ExtEditFieldBtn.addActionListener(e -> triggerCustomFieldModal(true));
        this.w8ExtDeleteFieldBtn = theme.createStyledActionButton("Deactivate Field", StateTokenRole.ACTION_DANGER);
        this.w8ExtDeleteFieldBtn.addActionListener(e -> triggerDeleteHighlightedCustomField());
        this.w8ExtCreatePkgBtn = theme.createStyledActionButton("+ Package", StateTokenRole.ACTION_PRIMARY);
        this.w8ExtCreatePkgBtn.addActionListener(e -> triggerCreateExtensionPackage());
        this.w8ExtValidatePkgBtn = theme.createStyledActionButton("Validate", StateTokenRole.ACTION_SECONDARY);
        this.w8ExtValidatePkgBtn.addActionListener(e -> triggerExtensionPackageLifecycle("VALIDATE"));
        this.w8ExtActivatePkgBtn = theme.createStyledActionButton("Activate", StateTokenRole.ACTION_PRIMARY);
        this.w8ExtActivatePkgBtn.addActionListener(e -> triggerExtensionPackageLifecycle("ACTIVATE"));
        this.w8ExtSuspendPkgBtn = theme.createStyledActionButton("Suspend", StateTokenRole.ACTION_SECONDARY);
        this.w8ExtSuspendPkgBtn.addActionListener(e -> triggerExtensionPackageLifecycle("SUSPEND"));
        this.w8ExtRetirePkgBtn = theme.createStyledActionButton("Retire", StateTokenRole.ACTION_DANGER);
        this.w8ExtRetirePkgBtn.addActionListener(e -> triggerExtensionPackageLifecycle("RETIRE"));
        this.w8ExtSandboxBtn = theme.createStyledActionButton("FEEL / DMN Sandbox", StateTokenRole.ACTION_PRIMARY);
        this.w8ExtSandboxBtn.addActionListener(e -> triggerFeelDmnSandbox());
        this.w8ExtAnalyzeTdlBtn = theme.createStyledActionButton("Analyze .tdl", StateTokenRole.ACTION_PRIMARY);
        this.w8ExtAnalyzeTdlBtn.addActionListener(e -> triggerAnalyzeTdl());
        this.w8ExtExportTdlJsonBtn = theme.createStyledActionButton("Export Matrix JSON", StateTokenRole.ACTION_SECONDARY);
        this.w8ExtExportTdlJsonBtn.addActionListener(e -> triggerExportTdlMatrix("JSON"));
        this.w8ExtExportTdlCsvBtn = theme.createStyledActionButton("Export Matrix CSV", StateTokenRole.ACTION_SECONDARY);
        this.w8ExtExportTdlCsvBtn.addActionListener(e -> triggerExportTdlMatrix("CSV"));
        this.w8ExtOdbcBtn = theme.createStyledActionButton("Run ODBC Projection", StateTokenRole.ACTION_PRIMARY);
        this.w8ExtOdbcBtn.addActionListener(e -> triggerOdbcQueryModal());

        this.w8AdminTabCombo = new JComboBox<>(new String[]{"USERS_GRANTS", "SERVICE_KEYS", "PASSKEYS_OIDC_TOTP"});
        this.w8AdminTabCombo.setFont(theme.bodyFont(12));
        this.w8AdminTabCombo.addActionListener(e -> {
            if (!syncingWave8Pickers && isAdminConsoleRoute(currentRoute)) {
                loadAdminConsoleFromServer();
            }
        });
        this.w8AdminCreateUserBtn = theme.createStyledActionButton("+ Principal", StateTokenRole.ACTION_PRIMARY);
        this.w8AdminCreateUserBtn.addActionListener(e -> triggerCreatePrincipal());
        this.w8AdminStatusBtn = theme.createStyledActionButton("Status (Suspend/Unlock)", StateTokenRole.ACTION_SECONDARY);
        this.w8AdminStatusBtn.addActionListener(e -> triggerPrincipalStatusOrReset(false));
        this.w8AdminResetPwdBtn = theme.createStyledActionButton("Reset Password", StateTokenRole.ACTION_DANGER);
        this.w8AdminResetPwdBtn.addActionListener(e -> triggerPrincipalStatusOrReset(true));
        this.w8AdminGrantsBtn = theme.createStyledActionButton("RBAC Grants / SuperAdmin", StateTokenRole.ACTION_PRIMARY);
        this.w8AdminGrantsBtn.addActionListener(e -> triggerPrincipalGrants());
        this.w8AdminIssueKeyBtn = theme.createStyledActionButton("+ Issue Service Key", StateTokenRole.ACTION_PRIMARY);
        this.w8AdminIssueKeyBtn.addActionListener(e -> triggerIssueServiceKey());
        this.w8AdminRevokeKeyBtn = theme.createStyledActionButton("Revoke Key", StateTokenRole.ACTION_DANGER);
        this.w8AdminRevokeKeyBtn.addActionListener(e -> triggerRevokeSelectedServiceKey());
        this.w8AdminRevokePasskeyBtn = theme.createStyledActionButton("Revoke Passkey", StateTokenRole.ACTION_DANGER);
        this.w8AdminRevokePasskeyBtn.addActionListener(e -> triggerRevokeSelectedPasskey());
        this.w8AdminToggleOidcBtn = theme.createStyledActionButton("Toggle OIDC / Del Link", StateTokenRole.ACTION_SECONDARY);
        this.w8AdminToggleOidcBtn.addActionListener(e -> triggerToggleOidcOrDeleteLink());
        this.w8AdminTotpBtn = theme.createStyledActionButton("TOTP MFA Setup", StateTokenRole.ACTION_PRIMARY);
        this.w8AdminTotpBtn.addActionListener(e -> triggerTotpMfaModal());

        this.w8LockPeriodBtn = theme.createStyledActionButton("Lock/Reopen Period (If-Match)", StateTokenRole.ACTION_PRIMARY);
        this.w8LockPeriodBtn.addActionListener(e -> triggerLockSelectedPeriod());
        this.w8LockFyBtn = theme.createStyledActionButton("Lock/Reopen Fiscal Year", StateTokenRole.ACTION_DANGER);
        this.w8LockFyBtn.addActionListener(e -> triggerLockSelectedFiscalYear());

        this.w8DataBackupBtn = theme.createStyledActionButton("Create Backup [B]", StateTokenRole.ACTION_PRIMARY);
        this.w8DataBackupBtn.addActionListener(e -> triggerCreateBackup());
        this.w8DataDownloadBackupBtn = theme.createStyledActionButton("Download .mcbak.zip", StateTokenRole.ACTION_SECONDARY);
        this.w8DataDownloadBackupBtn.addActionListener(e -> triggerDownloadSelectedBackup());
        this.w8DataRestoreBtn = theme.createStyledActionButton("Restore (Step-Up) [R]", StateTokenRole.ACTION_DANGER);
        this.w8DataRestoreBtn.addActionListener(e -> triggerRestoreBackup());
        this.w8DataSplitBtn = theme.createStyledActionButton("Split FY (Step-Up) [S]", StateTokenRole.ACTION_PRIMARY);
        this.w8DataSplitBtn.addActionListener(e -> triggerSplitFiscalYear());
        this.w8DataVerifyBtn = theme.createStyledActionButton("Verify Data [V]", StateTokenRole.ACTION_PRIMARY);
        this.w8DataVerifyBtn.addActionListener(e -> triggerRunDataVerification());
        this.w8DataRepairBtn = theme.createStyledActionButton("Repair Data [D]", StateTokenRole.ACTION_SECONDARY);
        this.w8DataRepairBtn.addActionListener(e -> triggerRunDataRepair());

        this.wave8Toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 3));
        this.wave8Toolbar.setBackground(BrandSwingTheme.PAPER);
        for (Component c : List.of(
            w8MigrationEntityFilterCombo, w8MigStageBtn, w8MigInspectBtn, w8MigCommitBtn, w8MigCancelBtn,
            w8SheetWizardBtn, w8SheetResumeBtn, w8SheetCancelBtn, w8SheetErrorsCsvBtn, w8SheetReconCsvBtn,
            w8ExgXmlJsonBtn, w8ExgResolveExcBtn, w8ExgCreateSyncBtn, w8ExgExecSyncBtn,
            w8ExtTabCombo, w8ExtCreateFieldBtn, w8ExtEditFieldBtn, w8ExtDeleteFieldBtn,
            w8ExtCreatePkgBtn, w8ExtValidatePkgBtn, w8ExtActivatePkgBtn, w8ExtSuspendPkgBtn, w8ExtRetirePkgBtn,
            w8ExtSandboxBtn, w8ExtAnalyzeTdlBtn, w8ExtExportTdlJsonBtn, w8ExtExportTdlCsvBtn, w8ExtOdbcBtn,
            w8AdminTabCombo, w8AdminCreateUserBtn, w8AdminStatusBtn, w8AdminResetPwdBtn, w8AdminGrantsBtn,
            w8AdminIssueKeyBtn, w8AdminRevokeKeyBtn, w8AdminRevokePasskeyBtn, w8AdminToggleOidcBtn, w8AdminTotpBtn,
            w8LockPeriodBtn, w8LockFyBtn,
            w8DataBackupBtn, w8DataDownloadBackupBtn, w8DataRestoreBtn, w8DataSplitBtn, w8DataVerifyBtn, w8DataRepairBtn
        )) {
            this.wave8Toolbar.add(c);
        }
        this.wave8Toolbar.setVisible(false);

        JPanel toolbarsStack = new JPanel();
        toolbarsStack.setLayout(new BoxLayout(toolbarsStack, BoxLayout.Y_AXIS));
        toolbarsStack.setBackground(BrandSwingTheme.WHITE);
        toolbarsStack.add(approvalQueueToolbar);
        toolbarsStack.add(inventoryToolbar);
        toolbarsStack.add(financialToolbar);
        toolbarsStack.add(statutoryToolbar);
        toolbarsStack.add(bankingVaultToolbar);
        toolbarsStack.add(wave8Toolbar);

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
        this.reportTable.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            private final Color alertBg = new Color(0xFE, 0xE2, 0xE2);

            @Override
            public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column
            ) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                if (!isSelected && isStatutoryOrAuditRoute(currentRoute) && row >= 0 && row < visibleStatutoryRows.size()) {
                    StatutoryReportRenderer.StatutoryRow meta = visibleStatutoryRows.get(row);
                    if (meta.alertHighlight() || meta.kind() == StatutoryReportRenderer.RowKind.ALERT) {
                        c.setBackground(alertBg);
                        c.setForeground(BrandSwingTheme.ERROR);
                        c.setFont(c.getFont().deriveFont(Font.BOLD));
                    } else if (meta.kind() == StatutoryReportRenderer.RowKind.SECTION_HEADER
                        || meta.kind() == StatutoryReportRenderer.RowKind.TOTAL) {
                        c.setBackground(BrandSwingTheme.PAPER);
                        c.setForeground(BrandSwingTheme.INK);
                        c.setFont(c.getFont().deriveFont(Font.BOLD));
                    } else {
                        c.setBackground(BrandSwingTheme.WHITE);
                        c.setForeground(BrandSwingTheme.INK);
                        c.setFont(theme.amountFont(13));
                    }
                } else if (!isSelected && isBankingOrVaultRoute(currentRoute) && row >= 0 && row < visibleBankingRows.size()) {
                    BankingReportRenderer.BankingRow meta = visibleBankingRows.get(row);
                    if (meta.alertHighlight() || meta.kind() == BankingReportRenderer.RowKind.ALERT) {
                        c.setBackground(alertBg);
                        c.setForeground(BrandSwingTheme.ERROR);
                        c.setFont(c.getFont().deriveFont(Font.BOLD));
                    } else if (meta.kind() == BankingReportRenderer.RowKind.SECTION_HEADER
                        || meta.kind() == BankingReportRenderer.RowKind.TOTAL
                        || meta.kind() == BankingReportRenderer.RowKind.SUBTOTAL) {
                        c.setBackground(BrandSwingTheme.PAPER);
                        c.setForeground(BrandSwingTheme.INK);
                        c.setFont(c.getFont().deriveFont(Font.BOLD));
                    } else {
                        c.setBackground(BrandSwingTheme.WHITE);
                        c.setForeground(BrandSwingTheme.INK);
                        c.setFont(theme.amountFont(13));
                    }
                } else if (!isSelected && isWave8Route(currentRoute) && row >= 0 && row < visibleWave8Rows.size()) {
                    Wave8WorkbenchRenderer.Wave8Row meta = visibleWave8Rows.get(row);
                    if (meta.alertHighlight() || meta.kind() == Wave8WorkbenchRenderer.RowKind.ALERT) {
                        c.setBackground(alertBg);
                        c.setForeground(BrandSwingTheme.ERROR);
                        c.setFont(c.getFont().deriveFont(Font.BOLD));
                    } else if (meta.kind() == Wave8WorkbenchRenderer.RowKind.SECTION_HEADER
                        || meta.kind() == Wave8WorkbenchRenderer.RowKind.TOTAL
                        || meta.kind() == Wave8WorkbenchRenderer.RowKind.SUBTOTAL) {
                        c.setBackground(BrandSwingTheme.PAPER);
                        c.setForeground(BrandSwingTheme.INK);
                        c.setFont(c.getFont().deriveFont(Font.BOLD));
                    } else {
                        c.setBackground(BrandSwingTheme.WHITE);
                        c.setForeground(BrandSwingTheme.INK);
                        c.setFont(theme.amountFont(13));
                    }
                } else if (!isSelected) {
                    c.setBackground(BrandSwingTheme.WHITE);
                    c.setForeground(BrandSwingTheme.INK);
                }
                return c;
            }
        });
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

    public void setOnOpenMasterRoute(Consumer<String> handler) {
        this.onOpenMasterRoute = handler;
    }

    public void setOnOpenDayBook(Runnable handler) {
        this.onOpenDayBook = handler;
    }

    public void setOnRequestAgeingBucketsModal(Runnable handler) {
        this.onRequestAgeingBucketsModal = handler;
    }

    public void setOnRequestSwitchTargetModal(Runnable handler) {
        this.onRequestSwitchTargetModal = handler;
    }

    public void setOnRequestScheduleIiiExcelExport(Runnable handler) {
        this.onRequestScheduleIiiExcelExport = handler;
    }

    public void setOnRequestAutoColumnModal(Runnable handler) {
        this.onRequestAutoColumnModal = handler;
    }

    public void setOnReturnToOriginatingView(Runnable handler) {
        this.onReturnToOriginatingView = handler;
    }

    public void setOnRequestUncertainResolveModal(Consumer<StatutoryDtos.UncertainTransactionDto> handler) {
        this.onRequestUncertainResolveModal = handler;
    }

    public void setOnRequestGstr2bImportModal(Runnable handler) {
        this.onRequestGstr2bImportModal = handler;
    }

    public void setOnRequestGstr2bManualMatchModal(Consumer<StatutoryDtos.Gstr2bReconciliationRowDto> handler) {
        this.onRequestGstr2bManualMatchModal = handler;
    }

    public void setOnRequestImsActionModal(BiConsumer<List<UUID>, StatutoryDtos.ImsInvoiceDto> handler) {
        this.onRequestImsActionModal = handler;
    }

    public void setOnRequestImsImportModal(Runnable handler) {
        this.onRequestImsImportModal = handler;
    }

    public void setOnRequestImsRemarksModal(BiConsumer<List<UUID>, StatutoryDtos.ImsInvoiceDto> handler) {
        this.onRequestImsRemarksModal = handler;
    }

    public void setOnRequestGstinLookupModal(Consumer<String> handler) {
        this.onRequestGstinLookupModal = handler;
    }

    public void setOnRequestNicCancelModal(BiConsumer<Boolean, StatutoryReportRenderer.StatutoryRow> handler) {
        this.onRequestNicCancelModal = handler;
    }

    public void setOnRequestNicOfflineImportModal(Consumer<Boolean> handler) {
        this.onRequestNicOfflineImportModal = handler;
    }

    public void setOnRequestEwbPartBModal(BiConsumer<Boolean, StatutoryReportRenderer.StatutoryRow> handler) {
        this.onRequestEwbPartBModal = handler;
    }

    public void setOnRequestEwbExtendModal(Consumer<StatutoryReportRenderer.StatutoryRow> handler) {
        this.onRequestEwbExtendModal = handler;
    }

    public void setOnRequestTdsChallanModal(Runnable handler) {
        this.onRequestTdsChallanModal = handler;
    }

    public void setOnRequestEnterQuarantineModal(Runnable handler) {
        this.onRequestEnterQuarantineModal = handler;
    }

    public void setOnRequestRecoverQuarantineModal(Runnable handler) {
        this.onRequestRecoverQuarantineModal = handler;
    }

    public void setOnAuditChainVerified(Consumer<StatutoryDtos.AuditChainVerifyDto> handler) {
        this.onAuditChainVerified = handler;
    }

    public void setOnOpenEntityEditLog(EntityEditLogHandler handler) {
        this.onOpenEntityEditLog = handler;
    }

    public void setOnSaveExportedBytes(ExportSaveHandler handler) {
        this.onSaveExportedBytes = handler;
    }

    public void setOnRequestBankStatementImportModal(Runnable handler) {
        this.onRequestBankStatementImportModal = handler;
    }

    public void setOnRequestBrsConfigureModal(Runnable handler) {
        this.onRequestBrsConfigureModal = handler;
    }

    public void setOnRequestManualReconcileModal(Consumer<BankingDtos.BrsAllocationRowDto> handler) {
        this.onRequestManualReconcileModal = handler;
    }

    public void setOnRequestRejectBrsMatchModal(Consumer<BankingDtos.BrsPotentialMatchItemDto> handler) {
        this.onRequestRejectBrsMatchModal = handler;
    }

    public void setOnRequestCreateBankVoucherModal(Consumer<List<BankingDtos.BrsStatementLineDto>> handler) {
        this.onRequestCreateBankVoucherModal = handler;
    }

    public void setOnRequestChequeBookCreateModal(Runnable handler) {
        this.onRequestChequeBookCreateModal = handler;
    }

    public void setOnRequestChequeStatusModal(BiConsumer<BankingDtos.ChequeRegisterEntryDto, String> handler) {
        this.onRequestChequeStatusModal = handler;
    }

    public void setOnRequestChequePrintConfigModal(Runnable handler) {
        this.onRequestChequePrintConfigModal = handler;
    }

    public void setOnRequestChequePrintPdfDispatch(Runnable handler) {
        this.onRequestChequePrintPdfDispatch = handler;
    }

    public void setOnRequestCashDenominationModal(Consumer<BankingDtos.CashDepositSlipDto> handler) {
        this.onRequestCashDenominationModal = handler;
    }

    public void setOnRequestPdcRegularizeModal(Consumer<BankingDtos.PostDatedVoucherRowDto> handler) {
        this.onRequestPdcRegularizeModal = handler;
    }

    public void setOnRequestPdcCancelModal(Consumer<BankingDtos.PostDatedVoucherRowDto> handler) {
        this.onRequestPdcCancelModal = handler;
    }

    public void setOnRequestOcrStageModal(Runnable handler) {
        this.onRequestOcrStageModal = handler;
    }

    public void setOnRequestOcrReviewModal(Consumer<BankingDtos.OcrStagedDocumentDto> handler) {
        this.onRequestOcrReviewModal = handler;
    }

    public void setOnRequestOcrRejectModal(Consumer<BankingDtos.OcrStagedDocumentDto> handler) {
        this.onRequestOcrRejectModal = handler;
    }

    public void setOnRequestVaultProfileEditorModal(Consumer<GovernmentVaultDtos.GovernmentIntegrationProfileDto> handler) {
        this.onRequestVaultProfileEditorModal = handler;
    }

    public void setOnRequestVaultCredentialModal(
        BiConsumer<GovernmentVaultDtos.GovernmentIntegrationProfileDto, Boolean> handler
    ) {
        this.onRequestVaultCredentialModal = handler;
    }

    public void setOnRequestVaultValidateAction(Consumer<GovernmentVaultDtos.GovernmentIntegrationProfileDto> handler) {
        this.onRequestVaultValidateAction = handler;
    }

    public void setOnRequestVaultActivateAction(Consumer<GovernmentVaultDtos.GovernmentIntegrationProfileDto> handler) {
        this.onRequestVaultActivateAction = handler;
    }

    public void setOnRequestVaultDisableModal(Consumer<GovernmentVaultDtos.GovernmentIntegrationProfileDto> handler) {
        this.onRequestVaultDisableModal = handler;
    }

    public void setOnRequestConnectedBankPullModal(Consumer<GovernmentVaultDtos.GovernmentIntegrationProfileDto> handler) {
        this.onRequestConnectedBankPullModal = handler;
    }

    public void setOnRequestConnectedBankPayoutModal(Consumer<GovernmentVaultDtos.GovernmentIntegrationProfileDto> handler) {
        this.onRequestConnectedBankPayoutModal = handler;
    }

    public void setOnRequestStageLegacy1800Modal(Runnable handler) {
        this.onRequestStageLegacy1800Modal = handler;
    }

    public void setOnRequestGuidedSpreadsheetModal(Runnable handler) {
        this.onRequestGuidedSpreadsheetModal = handler;
    }

    public void setOnRequestXmlJsonExModal(Runnable handler) {
        this.onRequestXmlJsonExModal = handler;
    }

    public void setOnRequestResolveExceptionModal(Consumer<Wave8MigrationExchangeDtos.ImportExceptionItemDto> handler) {
        this.onRequestResolveExceptionModal = handler;
    }

    public void setOnRequestCreateSyncRuleModal(Runnable handler) {
        this.onRequestCreateSyncRuleModal = handler;
    }

    public void setOnRequestCustomFieldModal(Consumer<Wave8MigrationExchangeDtos.CustomFieldDefDto> handler) {
        this.onRequestCustomFieldModal = handler;
    }

    public void setOnRequestExtensionPackageModal(Runnable handler) {
        this.onRequestExtensionPackageModal = handler;
    }

    public void setOnRequestFeelDmnSandboxModal(Runnable handler) {
        this.onRequestFeelDmnSandboxModal = handler;
    }

    public void setOnRequestAnalyzeTdlModal(Runnable handler) {
        this.onRequestAnalyzeTdlModal = handler;
    }

    public void setOnRequestOdbcQueryModal(Runnable handler) {
        this.onRequestOdbcQueryModal = handler;
    }

    public void setOnRequestCreatePrincipalModal(Runnable handler) {
        this.onRequestCreatePrincipalModal = handler;
    }

    public void setOnRequestPrincipalStatusOrResetModal(
        BiConsumer<Wave8AdminDataOpsDtos.AdminPrincipalRecordDto, Boolean> handler
    ) {
        this.onRequestPrincipalStatusOrResetModal = handler;
    }

    public void setOnRequestPrincipalGrantsModal(Consumer<Wave8AdminDataOpsDtos.AdminPrincipalRecordDto> handler) {
        this.onRequestPrincipalGrantsModal = handler;
    }

    public void setOnRequestIssueServiceKeyModal(Runnable handler) {
        this.onRequestIssueServiceKeyModal = handler;
    }

    public void setOnRequestRevokeServiceKeyAction(Consumer<Wave8AdminDataOpsDtos.ServiceKeySummaryDto> handler) {
        this.onRequestRevokeServiceKeyAction = handler;
    }

    public void setOnRequestTotpMfaModal(Runnable handler) {
        this.onRequestTotpMfaModal = handler;
    }

    public void setOnRequestLockPeriodModal(Consumer<Wave8AdminDataOpsDtos.AccountingPeriodDto> handler) {
        this.onRequestLockPeriodModal = handler;
    }

    public void setOnRequestLockFiscalYearModal(Consumer<Wave8AdminDataOpsDtos.FiscalYearLockDto> handler) {
        this.onRequestLockFiscalYearModal = handler;
    }

    public void setOnRequestCompanyBackupModal(Runnable handler) {
        this.onRequestCompanyBackupModal = handler;
    }

    public void setOnRequestCompanyRestoreModal(Consumer<Wave8AdminDataOpsDtos.BackupSnapshotDto> handler) {
        this.onRequestCompanyRestoreModal = handler;
    }

    public void setOnRequestSplitFiscalYearModal(Runnable handler) {
        this.onRequestSplitFiscalYearModal = handler;
    }

    public void setSystemQuarantined(boolean quarantined) {
        this.systemQuarantined = quarantined;
        updateQuarantineWriteControls();
    }

    private void updateQuarantineWriteControls() {
        boolean writeAllowed = !systemQuarantined;
        statResolveBtn.setEnabled(writeAllowed);
        statImportBtn.setEnabled(writeAllowed);
        statManualMatchBtn.setEnabled(writeAllowed);
        statImsSetActionBtn.setEnabled(writeAllowed);
        statImsRemarksBtn.setEnabled(writeAllowed);
        statGenerateBtn.setEnabled(writeAllowed);
        statCancelNicBtn.setEnabled(writeAllowed);
        statPartBBtn.setEnabled(writeAllowed);
        statExtendBtn.setEnabled(writeAllowed);
        statChallanBtn.setEnabled(writeAllowed);
        statEnterQuarantineBtn.setEnabled(writeAllowed);
        statRecoverQuarantineBtn.setEnabled(true);
        updateMigrationCommitGate();
    }

    public void setCachedGstRegistrations(List<MasterDtos.GstRegistrationDto> registrations) {
        UUID prev = selectedGstRegistrationId();
        cachedGstRegistrations.clear();
        syncingStatutoryPickers = true;
        try {
            gstRegistrationCombo.removeAllItems();
            gstRegistrationCombo.addItem("All GSTINs");
            int selectIdx = 0;
            if (registrations != null) {
                for (int i = 0; i < registrations.size(); i++) {
                    MasterDtos.GstRegistrationDto reg = registrations.get(i);
                    cachedGstRegistrations.add(reg);
                    String label = (reg.gstin() != null ? reg.gstin() : "GSTIN")
                        + (reg.registrationName() != null && !reg.registrationName().isBlank()
                            ? " — " + reg.registrationName() : "")
                        + (reg.isDefault() ? " [Primary]" : "");
                    gstRegistrationCombo.addItem(label);
                    if (prev != null && prev.equals(reg.id())) {
                        selectIdx = i + 1;
                    }
                }
            }
            gstRegistrationCombo.setSelectedIndex(selectIdx);
        } finally {
            syncingStatutoryPickers = false;
        }
    }

    public void setCachedFiscalYears(List<StatutoryDtos.FiscalYearDto> years) {
        UUID prev = selectedFiscalYearId();
        cachedFiscalYears.clear();
        syncingStatutoryPickers = true;
        try {
            fiscalYearCombo.removeAllItems();
            int selectIdx = 0;
            if (years == null || years.isEmpty()) {
                fiscalYearCombo.addItem("Active FY");
            } else {
                for (int i = 0; i < years.size(); i++) {
                    StatutoryDtos.FiscalYearDto fy = years.get(i);
                    cachedFiscalYears.add(fy);
                    boolean activeFy = !fy.closed() && !"CLOSED".equalsIgnoreCase(fy.state());
                    String label = fy.label() + (activeFy ? " [Active]" : "");
                    fiscalYearCombo.addItem(label);
                    if (prev != null && prev.equals(fy.resolvedId())) {
                        selectIdx = i;
                    } else if (prev == null && activeFy) {
                        selectIdx = i;
                    }
                }
            }
            fiscalYearCombo.setSelectedIndex(selectIdx);
        } finally {
            syncingStatutoryPickers = false;
        }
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

    public static boolean isFinancialReportRoute(String route) {
        if (route == null || isInventoryRoute(route) || "EXCEPTION:APPROVAL_QUEUE".equals(route)) {
            return false;
        }
        return route.startsWith("REPORT:")
            || route.startsWith("BOOK:")
            || route.startsWith("STATEMENT:")
            || route.startsWith("EXCEPTION:");
    }

    public static boolean isStatutoryOrAuditRoute(String route) {
        if (route == null) {
            return false;
        }
        return route.startsWith("STAT_REPORT:")
            || "AUDIT:EDIT_LOG".equals(route)
            || "AUDIT:HASH_CHAIN".equals(route)
            || "AUDIT:QUARANTINE".equals(route);
    }

    public static boolean isGstReturnRoute(String route) {
        if (route == null) {
            return false;
        }
        return route.startsWith("STAT_REPORT:GST")
            || "STAT_REPORT:IMS".equals(route)
            || "STAT_REPORT:HSN_SUMMARY".equals(route)
            || "STAT_REPORT:EINVOICE".equals(route)
            || "STAT_REPORT:EWAY_BILL".equals(route);
    }

    public static boolean isTdsOrTcsRoute(String route) {
        if (route == null) {
            return false;
        }
        return route.startsWith("STAT_REPORT:TDS_") || "STAT_REPORT:TCS_27EQ".equals(route);
    }

    public static boolean isBankingRoute(String route) {
        return route != null && route.startsWith("BANKING:");
    }

    public static boolean isBankingOrVaultRoute(String route) {
        return isBankingRoute(route) || "AUDIT:GOV_INTEGRATIONS".equals(route);
    }

    public boolean isBankingRouteActive() {
        return isBankingRoute(currentRoute);
    }

    public boolean isBankingOrVaultRouteActive() {
        return isBankingOrVaultRoute(currentRoute);
    }

    public boolean isInventoryRouteActive() {
        return isInventoryRoute(currentRoute);
    }

    public boolean isFinancialReportRouteActive() {
        return isFinancialReportRoute(currentRoute);
    }

    public boolean isStatutoryOrAuditRouteActive() {
        return isStatutoryOrAuditRoute(currentRoute);
    }

    public boolean isGstReturnRouteActive() {
        return isGstReturnRoute(currentRoute);
    }

    public boolean isAnalyticalReportRouteActive() {
        return isInventoryRouteActive() || isFinancialReportRouteActive();
    }

    public UUID selectedGstRegistrationId() {
        int idx = gstRegistrationCombo.getSelectedIndex();
        if (idx > 0 && idx - 1 < cachedGstRegistrations.size()) {
            return cachedGstRegistrations.get(idx - 1).id();
        }
        return null;
    }

    public UUID selectedFiscalYearId() {
        int idx = fiscalYearCombo.getSelectedIndex();
        if (idx >= 0 && idx < cachedFiscalYears.size()) {
            return cachedFiscalYears.get(idx).resolvedId();
        }
        return cachedFiscalYears.isEmpty() ? null : cachedFiscalYears.get(0).resolvedId();
    }

    public String activeFiscalYearCode() {
        int idx = fiscalYearCombo.getSelectedIndex();
        if (idx >= 0 && idx < cachedFiscalYears.size()) {
            String code = cachedFiscalYears.get(idx).code();
            if (code != null && !code.isBlank()) {
                return code;
            }
            return cachedFiscalYears.get(idx).label();
        }
        return "2026-27";
    }

    public String selectedQuarter() {
        Object sel = quarterCombo.getSelectedItem();
        return sel == null ? "Q1" : String.valueOf(sel);
    }

    public String activeReturnPeriod() {
        String txt = returnPeriodField.getText();
        return txt == null || txt.isBlank() ? "042026" : txt.trim();
    }

    public String activeGstr1Section() {
        Object sel = gstr1SectionCombo.getSelectedItem();
        return sel == null ? "ALL" : String.valueOf(sel);
    }

    public String activeGstr2bStatus() {
        Object sel = gstr2bStatusCombo.getSelectedItem();
        return sel == null ? "ALL" : String.valueOf(sel);
    }

    public String activeGstr2bTolerance() {
        String txt = gstr2bToleranceField.getText();
        return txt == null || txt.isBlank() ? "1.00" : txt.trim();
    }

    public String activeGstr9Sections() {
        Object sel = gstr9SectionsCombo.getSelectedItem();
        return sel == null ? "ALL_SECTIONS" : String.valueOf(sel);
    }

    public String activeGstr9Format() {
        Object sel = gstr9FormatCombo.getSelectedItem();
        return sel == null ? "XLSX" : String.valueOf(sel);
    }

    public String activeImsSection() {
        Object sel = imsSectionCombo.getSelectedItem();
        return sel == null ? "ALL" : String.valueOf(sel);
    }

    public String activeTdsFvuFormat() {
        Object sel = tdsFvuFormatCombo.getSelectedItem();
        return sel == null ? "FVU" : String.valueOf(sel);
    }

    public String activeTdsFormType() {
        return "STAT_REPORT:TCS_27EQ".equals(currentRoute) ? "27EQ" : "26Q";
    }

    public String selectedEditLogEntityType() {
        Object sel = editLogEntityTypeCombo.getSelectedItem();
        String val = sel == null ? "ALL" : String.valueOf(sel);
        return "ALL".equalsIgnoreCase(val) ? null : val;
    }

    public String selectedEditLogOperation() {
        Object sel = editLogOperationCombo.getSelectedItem();
        String val = sel == null ? "ALL" : String.valueOf(sel);
        return "ALL".equalsIgnoreCase(val) ? null : val;
    }

    public String editLogSearchText() {
        String txt = editLogSearchField.getText();
        return txt == null || txt.isBlank() ? null : txt.trim();
    }

    public String imsViewMode() {
        return imsViewMode;
    }

    public void setImsViewMode(String mode) {
        String resolved = mode == null || mode.isBlank() ? "DEFAULT" : mode.trim().toUpperCase(Locale.ROOT);
        this.imsViewMode = resolved;
        syncingStatutoryPickers = true;
        try {
            imsViewCombo.setSelectedItem(resolved);
        } finally {
            syncingStatutoryPickers = false;
        }
        if ("STAT_REPORT:IMS".equals(currentRoute)) {
            if ("BOOKS".equals(resolved)) {
                loadRouteFromServerIfConnected("STAT_REPORT:IMS", null);
            } else if (!lastImsInvoices.isEmpty()) {
                applyStatutoryTable(StatutoryReportRenderer.renderImsInvoices(
                    lastImsInvoices, imsViewMode, activeImsSection(), selectedRowKeys
                ));
            } else {
                loadRouteFromServerIfConnected("STAT_REPORT:IMS", null);
            }
            statusBannerLabel.setText("IMS View Mode: " + resolved);
        }
    }

    public List<StatutoryReportRenderer.StatutoryRow> visibleStatutoryRows() {
        return List.copyOf(visibleStatutoryRows);
    }

    public Optional<StatutoryReportRenderer.StatutoryRow> highlightedStatutoryRow() {
        int row = reportTable.getSelectedRow();
        if (row < 0 && !visibleStatutoryRows.isEmpty()) {
            row = 0;
        }
        if (row >= 0 && row < visibleStatutoryRows.size()) {
            return Optional.of(visibleStatutoryRows.get(row));
        }
        return Optional.empty();
    }

    public List<UUID> selectedOrHighlightedImsInvoiceIds() {
        List<UUID> ids = new ArrayList<>();
        for (StatutoryReportRenderer.StatutoryRow row : visibleStatutoryRows) {
            if (row.imsInvoiceId() != null && selectedRowKeys.contains(row.rowKey())) {
                ids.add(row.imsInvoiceId());
            }
        }
        if (ids.isEmpty()) {
            highlightedStatutoryRow()
                .map(StatutoryReportRenderer.StatutoryRow::imsInvoiceId)
                .ifPresent(ids::add);
        }
        return ids;
    }

    public List<UUID> selectedOrHighlightedStatutoryVoucherIds() {
        List<UUID> ids = new ArrayList<>();
        for (StatutoryReportRenderer.StatutoryRow row : visibleStatutoryRows) {
            if (row.voucherId() != null && selectedRowKeys.contains(row.rowKey())) {
                ids.add(row.voucherId());
            }
        }
        if (ids.isEmpty()) {
            highlightedStatutoryRow()
                .map(StatutoryReportRenderer.StatutoryRow::voucherId)
                .ifPresent(ids::add);
        }
        return ids;
    }

    public List<UUID> selectedOrHighlightedTdsDeductionIds() {
        List<UUID> ids = new ArrayList<>();
        for (StatutoryReportRenderer.StatutoryRow row : visibleStatutoryRows) {
            if (row.tdsDeductionId() != null && selectedRowKeys.contains(row.rowKey())) {
                ids.add(row.tdsDeductionId());
            }
        }
        if (ids.isEmpty()) {
            highlightedStatutoryRow()
                .map(StatutoryReportRenderer.StatutoryRow::tdsDeductionId)
                .ifPresent(ids::add);
        }
        return ids;
    }

    public StatutoryDtos.AuditChainVerifyDto lastAuditVerify() {
        return lastAuditVerify;
    }

    public StatutoryDtos.AuditForensicEventsResponseDto lastAuditForensics() {
        return lastAuditForensics;
    }

    public JComboBox<String> gstRegistrationCombo() {
        return gstRegistrationCombo;
    }

    public JComboBox<String> fiscalYearCombo() {
        return fiscalYearCombo;
    }

    public JComboBox<String> quarterCombo() {
        return quarterCombo;
    }

    public JTextField returnPeriodField() {
        return returnPeriodField;
    }

    public JComboBox<String> gstr1SectionCombo() {
        return gstr1SectionCombo;
    }

    public JComboBox<String> gstr2bStatusCombo() {
        return gstr2bStatusCombo;
    }

    public JTextField gstr2bToleranceField() {
        return gstr2bToleranceField;
    }

    public JComboBox<String> gstr9SectionsCombo() {
        return gstr9SectionsCombo;
    }

    public JComboBox<String> gstr9FormatCombo() {
        return gstr9FormatCombo;
    }

    public JComboBox<String> imsViewCombo() {
        return imsViewCombo;
    }

    public JComboBox<String> imsSectionCombo() {
        return imsSectionCombo;
    }

    public JComboBox<String> tdsFvuFormatCombo() {
        return tdsFvuFormatCombo;
    }

    public JComboBox<String> editLogEntityTypeCombo() {
        return editLogEntityTypeCombo;
    }

    public JComboBox<String> editLogOperationCombo() {
        return editLogOperationCombo;
    }

    public JTextField editLogSearchField() {
        return editLogSearchField;
    }

    public List<StatutoryDtos.TdsChallanDto> lastTdsChallans() {
        return List.copyOf(lastTdsChallans);
    }

    public List<StatutoryDtos.TdsDeductionRowDto> lastTdsDeductions() {
        return List.copyOf(lastTdsDeductions);
    }

    public ReportBasisOfValuesDialog.BasisConfig basisConfig() {
        return basisConfig;
    }

    public AgeingBucketsDialog.AgeingConfig ageingConfig() {
        return ageingConfig;
    }

    public boolean isInventoryDetailedMode() {
        return inventoryDetailedMode;
    }

    public boolean isFinancialDetailedMode() {
        return financialDetailedMode;
    }

    public boolean isFinancialMonthlyMode() {
        return financialMonthlyMode;
    }

    public boolean isFinancialColumnarMode() {
        return financialColumnarMode;
    }

    public boolean isFinancialLedgerWiseMode() {
        return financialLedgerWiseMode;
    }

    public String activeStatementFormat() {
        return basisConfig.statementFormat();
    }

    public String activeCostCentreView() {
        return activeCostCentreView;
    }

    public String activeScheduleIiiSection() {
        return activeScheduleIiiSection;
    }

    public UUID scopedAccountGroupId() {
        return scopedAccountGroupId;
    }

    public UUID scopedLedgerId() {
        return scopedLedgerId;
    }

    public UUID scopedCostCategoryId() {
        return scopedCostCategoryId;
    }

    public UUID scopedCostCentreId() {
        return scopedCostCentreId;
    }

    public Set<String> explodedRowKeys() {
        return Set.copyOf(explodedRowKeys);
    }

    public boolean isInventoryItemWiseMode() {
        return inventoryItemWiseMode;
    }

    public boolean isOrderAgeWiseMode() {
        return orderAgeWiseMode;
    }

    public int drillStackDepth() {
        return isInventoryRouteActive() ? drillStack.size() : financialDrillStack.size();
    }

    public int financialDrillStackDepth() {
        return financialDrillStack.size();
    }

    public List<ComparativeColumnDialog.ColumnSpec> comparativeColumns() {
        return List.copyOf(comparativeColumns);
    }

    public JComboBox<String> scheduleIiiSectionCombo() {
        return scheduleIiiSectionCombo;
    }

    public JComboBox<String> costCentreViewCombo() {
        return costCentreViewCombo;
    }

    public Optional<FinancialReportRenderer.FinancialRow> highlightedFinancialRow() {
        int row = reportTable.getSelectedRow();
        if (row < 0 && !visibleFinancialRows.isEmpty()) {
            row = 0;
        }
        if (row >= 0 && row < visibleFinancialRows.size()) {
            return Optional.of(visibleFinancialRows.get(row));
        }
        return Optional.empty();
    }

    public List<FinancialReportRenderer.FinancialRow> visibleFinancialRows() {
        return List.copyOf(visibleFinancialRows);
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
        if (isStatutoryOrAuditRoute(currentRoute) && row >= 0 && row < visibleStatutoryRows.size()) {
            StatutoryReportRenderer.StatutoryRow meta = visibleStatutoryRows.get(row);
            if ("AUDIT:EDIT_LOG".equals(currentRoute) && meta.entityId() != null && onOpenEntityEditLog != null) {
                onOpenEntityEditLog.open(meta.entityType(), meta.entityId(), meta.entityLabel());
                return true;
            }
            if ("STAT_REPORT:GST_UNCERTAIN".equals(currentRoute) && meta.uncertainRef() != null
                && onRequestUncertainResolveModal != null) {
                onRequestUncertainResolveModal.accept(meta.uncertainRef());
                return true;
            }
            if ("STAT_REPORT:GSTR_2B".equals(currentRoute) && meta.gstr2bRef() != null) {
                if (meta.voucherId() != null && onOpenVoucherForAlter != null) {
                    onOpenVoucherForAlter.accept(meta.voucherId());
                    return true;
                }
                if (onRequestGstr2bManualMatchModal != null) {
                    onRequestGstr2bManualMatchModal.accept(meta.gstr2bRef());
                    return true;
                }
            }
            if ("STAT_REPORT:IMS".equals(currentRoute) && meta.imsRef() != null) {
                if (meta.voucherId() != null && onOpenVoucherForAlter != null) {
                    onOpenVoucherForAlter.accept(meta.voucherId());
                    return true;
                }
                triggerImsSetAction();
                return true;
            }
            if (meta.voucherId() != null && onOpenVoucherForAlter != null) {
                onOpenVoucherForAlter.accept(meta.voucherId());
                return true;
            }
            return false;
        }
        if (isBankingOrVaultRoute(currentRoute) && row >= 0 && row < visibleBankingRows.size()) {
            return drillIntoBankingOrVaultRow(visibleBankingRows.get(row));
        }
        if (isFinancialReportRoute(currentRoute) && row >= 0 && row < visibleFinancialRows.size()) {
            return drillIntoFinancialRow(row, visibleFinancialRows.get(row));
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

    private boolean drillIntoFinancialRow(int rowIndex, FinancialReportRenderer.FinancialRow meta) {
        if (meta == null || meta.kind() == FinancialReportRenderer.RowKind.SECTION_HEADER
            || meta.kind() == FinancialReportRenderer.RowKind.TOTAL) {
            return false;
        }
        int selectedCol = reportTable.getSelectedColumn();
        boolean preferSecondarySide = (selectedCol == 1 || selectedCol == 4)
            && (meta.secondaryGroupId() != null || meta.secondaryLedgerId() != null);
        UUID effectiveGroupId = preferSecondarySide && meta.secondaryGroupId() != null
            ? meta.secondaryGroupId()
            : meta.groupId();
        UUID effectiveLedgerId = preferSecondarySide && meta.secondaryLedgerId() != null
            ? meta.secondaryLedgerId()
            : meta.ledgerId();

        // 1. Direct Voucher Alteration drill-down
        if (meta.voucherId() != null && onOpenVoucherForAlter != null) {
            onOpenVoucherForAlter.accept(meta.voucherId());
            return true;
        }

        // 2. Statistics Master rows -> Masters / CoA workbench; Voucher Types -> Register / Day Book
        if ("STATEMENT:STATISTICS".equals(currentRoute)) {
            if ("MASTER_STAT".equals(meta.drillEntityType()) && meta.targetRoute() != null && onOpenMasterRoute != null) {
                onOpenMasterRoute.accept(meta.targetRoute());
                statusBannerLabel.setText("Drilled from Statistics into " + meta.targetRoute());
                return true;
            }
            if ("VOUCHER_TYPE".equals(meta.drillEntityType()) && meta.targetRoute() != null) {
                if (MoneyCraftDesktopFrame.VIEW_DAY_BOOK.equals(meta.targetRoute()) && onOpenDayBook != null) {
                    onOpenDayBook.run();
                    return true;
                }
                pushFinancialDrillFrame(rowIndex, meta.rowKey());
                this.currentRoute = meta.targetRoute();
                this.financialMonthlyMode = meta.targetRoute().startsWith("BOOK:");
                this.financialColumnarMode = false;
                this.scopedAccountGroupId = null;
                this.scopedLedgerId = null;
                this.activeReportRouteLabel.setText("Report: " + currentRoute);
                updateToolbarsForRoute();
                loadRouteFromServerIfConnected(currentRoute, null);
                statusBannerLabel.setText("Drilled from Statistics into " + currentRoute);
                return true;
            }
            return false;
        }

        // 3. Exception Reports entity-aware drill-down (BILL -> Outstandings, LEDGER -> Ledger Vouchers, STOCK_ITEM -> Stock Query)
        if (currentRoute.startsWith("EXCEPTION:")) {
            if ("STOCK_ITEM".equalsIgnoreCase(meta.drillEntityType()) && meta.stockItemId() != null) {
                if (onRequestStockQueryJump != null) {
                    onRequestStockQueryJump.accept(meta.stockItemId());
                } else {
                    openStockQueryForItem(meta.stockItemId());
                }
                return true;
            }
            if ("LEDGER".equalsIgnoreCase(meta.drillEntityType()) && meta.ledgerId() != null) {
                drillToFinancialRoute(rowIndex, meta.rowKey(), "BOOK:LEDGER_VOUCHERS", null, meta.ledgerId(), true, null, null);
                return true;
            }
            if ("BILL".equalsIgnoreCase(meta.drillEntityType()) && meta.targetRoute() != null) {
                drillToFinancialRoute(rowIndex, meta.rowKey(), meta.targetRoute(), null, meta.ledgerId(), false, null, null);
                return true;
            }
            return false;
        }

        // 4. Cost Centres 4-level drill-down (Category -> Cost Centre Break-up -> Ledger Break-up -> Vouchers)
        if ("STATEMENT:COST_CENTRES".equals(currentRoute)) {
            String rt = meta.drillEntityType() == null ? "" : meta.drillEntityType().toUpperCase(Locale.ROOT);
            if ("CATEGORY".equals(rt) && meta.costCategoryId() != null) {
                pushFinancialDrillFrame(rowIndex, meta.rowKey());
                this.scopedCostCategoryId = meta.costCategoryId();
                this.activeCostCentreView = "COST_CENTRE_BREAKUP";
                syncCostCentreComboSelection();
                updateToolbarsForRoute();
                loadRouteFromServerIfConnected(currentRoute, null);
                return true;
            }
            if ("COST_CENTRE".equals(rt) && meta.costCentreId() != null) {
                pushFinancialDrillFrame(rowIndex, meta.rowKey());
                this.scopedCostCentreId = meta.costCentreId();
                this.activeCostCentreView = "LEDGER_BREAKUP";
                syncCostCentreComboSelection();
                updateToolbarsForRoute();
                loadRouteFromServerIfConnected(currentRoute, null);
                return true;
            }
            if ("LEDGER".equals(rt) && meta.ledgerId() != null) {
                drillToFinancialRoute(rowIndex, meta.rowKey(), "BOOK:LEDGER_VOUCHERS", null, meta.ledgerId(), false, null, null);
                return true;
            }
            return false;
        }

        // 5. Schedule III BS/P&L Line -> expand Note / jump to Note; Note Item -> Ledger/Group
        if ("REPORT:SCHEDULE_III".equals(currentRoute)) {
            if ("SCHEDULE_III_LINE".equals(meta.drillEntityType()) && meta.drillCode() != null && !meta.drillCode().isBlank()) {
                if (meta.expandable()) {
                    toggleExplodeRowKey(meta.rowKey());
                    return true;
                }
                pushFinancialDrillFrame(rowIndex, meta.rowKey());
                this.activeScheduleIiiSection = "NOTES";
                syncScheduleIiiComboSelection();
                rerenderCachedFinancialReport();
                return true;
            }
            if (effectiveLedgerId != null) {
                drillToFinancialRoute(rowIndex, meta.rowKey(), "BOOK:LEDGER_VOUCHERS", effectiveGroupId, effectiveLedgerId, true, null, null);
                return true;
            }
            if (effectiveGroupId != null) {
                drillToFinancialRoute(rowIndex, meta.rowKey(), "BOOK:GROUP_SUMMARY", effectiveGroupId, null, false, null, null);
                return true;
            }
            return false;
        }

        // 6. Month row -> Voucher Register for that exact month [drillFromDate .. drillToDate]
        if (meta.kind() == FinancialReportRenderer.RowKind.MONTH && meta.drillFromDate() != null && meta.drillToDate() != null) {
            String targetBook = meta.targetRoute() != null && meta.targetRoute().startsWith("BOOK:")
                ? meta.targetRoute()
                : (currentRoute.startsWith("BOOK:") ? currentRoute : "BOOK:CASH_BANK_SUMMARY");
            drillToFinancialRoute(
                rowIndex, meta.rowKey(), targetBook,
                effectiveGroupId != null ? effectiveGroupId : scopedAccountGroupId,
                effectiveLedgerId != null ? effectiveLedgerId : scopedLedgerId,
                false, meta.drillFromDate(), meta.drillToDate()
            );
            return true;
        }

        // 7. Special Statement Targets (Stock Summary / Profit & Loss / Outstandings)
        if ("REPORT:STOCK_SUMMARY".equals(meta.targetRoute())
            || "REPORT:PROFIT_AND_LOSS".equals(meta.targetRoute())
            || "REPORT:BALANCE_SHEET".equals(meta.targetRoute())
            || "STATEMENT:BILLS_RECEIVABLE".equals(meta.targetRoute())
            || "STATEMENT:BILLS_PAYABLE".equals(meta.targetRoute())
            || "STATEMENT:LEDGER_OUTSTANDINGS".equals(meta.targetRoute())) {
            drillToFinancialRoute(
                rowIndex, meta.rowKey(), meta.targetRoute(),
                effectiveGroupId, effectiveLedgerId, false, null, null
            );
            return true;
        }

        // 8. Progressive Ledger -> Ledger Monthly Summary
        if (effectiveLedgerId != null) {
            drillToFinancialRoute(
                rowIndex, meta.rowKey(), "BOOK:LEDGER_VOUCHERS",
                effectiveGroupId, effectiveLedgerId, true, null, null
            );
            return true;
        }

        // 9. Progressive Group -> Group Summary scoped to groupId
        if (effectiveGroupId != null) {
            drillToFinancialRoute(
                rowIndex, meta.rowKey(), "BOOK:GROUP_SUMMARY",
                effectiveGroupId, null, false, null, null
            );
            return true;
        }

        return false;
    }

    private void drillToFinancialRoute(
        int rowIndex,
        String rowKey,
        String nextRoute,
        UUID nextGroupId,
        UUID nextLedgerId,
        boolean nextMonthlyMode,
        LocalDate nextFrom,
        LocalDate nextTo
    ) {
        pushFinancialDrillFrame(rowIndex, rowKey);
        this.currentRoute = nextRoute;
        this.scopedAccountGroupId = nextGroupId;
        this.scopedLedgerId = nextLedgerId;
        this.financialMonthlyMode = nextMonthlyMode;
        this.financialColumnarMode = false;
        this.drillPeriodFrom = nextFrom;
        this.drillPeriodTo = nextTo;
        this.explodedRowKeys.clear();
        this.selectedRowKeys.clear();
        this.hiddenRowBatches.clear();
        this.activeReportRouteLabel.setText(
            nextFrom != null && nextTo != null
                ? "Report: " + nextRoute + " (" + nextFrom + " .. " + nextTo + ")"
                : "Report: " + nextRoute
        );
        updateToolbarsForRoute();
        loadRouteFromServerIfConnected(nextRoute, null);
    }

    /**
     * Launches a financial drill-down directly from an external view (such as {@code VIEW_TRIAL_BALANCE})
     * so {@code Esc} cleanly steps back into that originating view.
     */
    public void openScopedFinancialDrillFromExternal(
        String targetRoute,
        UUID groupId,
        UUID ledgerId,
        boolean monthlyMode,
        Runnable returnCallback
    ) {
        Objects.requireNonNull(targetRoute, "targetRoute must not be null");
        runOnEdtNow(() -> {
            this.onReturnToOriginatingView = returnCallback;
            this.currentRoute = targetRoute;
            this.epochGuard.onViewChanged(targetRoute);
            this.scopedAccountGroupId = groupId;
            this.scopedLedgerId = ledgerId;
            this.financialMonthlyMode = monthlyMode;
            this.financialColumnarMode = false;
            this.drillPeriodFrom = null;
            this.drillPeriodTo = null;
            this.financialDrillStack.clear();
            this.explodedRowKeys.clear();
            this.selectedRowKeys.clear();
            this.hiddenRowBatches.clear();
            this.activeReportRouteLabel.setText("Report: " + targetRoute);
            this.tableModel.setColumnIdentifiers(columnHeadersForRoute(targetRoute));
            updateToolbarsForRoute();
            loadRouteFromServerIfConnected(targetRoute, null);
        });
    }

    public boolean stepUpDrillDown() {
        if (!drillStack.isEmpty()) {
            InventoryReportRenderer.DrillFrame frame = drillStack.pop();
            this.currentRoute = frame.route();
            this.scopedStockGroupId = frame.stockGroupId();
            this.scopedStockItemId = frame.stockItemId();
            this.scopedGodownId = frame.godownId();
            this.drillPeriodFrom = frame.fromDate();
            this.drillPeriodTo = frame.toDate();
            this.pendingRestoredRowIndex = frame.selectedRowIndex();
            this.activeReportRouteLabel.setText("Report: " + currentRoute);
            updateToolbarsForRoute();
            loadRouteFromServerIfConnected(currentRoute, null);
            restorePendingRowSelection();
            statusBannerLabel.setText("Stepped up to " + currentRoute + " (depth " + drillStack.size() + ")");
            return true;
        }
        if (!financialDrillStack.isEmpty()) {
            FinancialReportRenderer.FinancialDrillFrame frame = financialDrillStack.pop();
            this.currentRoute = frame.route();
            this.scopedAccountGroupId = frame.groupId();
            this.scopedLedgerId = frame.ledgerId();
            this.scopedCostCategoryId = frame.costCategoryId();
            this.scopedCostCentreId = frame.costCentreId();
            this.activeCostCentreView = frame.costCentreView() != null ? frame.costCentreView() : "CATEGORY_SUMMARY";
            this.drillPeriodFrom = frame.fromDate();
            this.drillPeriodTo = frame.toDate();
            this.financialMonthlyMode = frame.monthlyMode();
            this.financialColumnarMode = frame.columnarMode();
            this.financialLedgerWiseMode = frame.ledgerWiseMode();
            this.pendingRestoredRowIndex = frame.selectedRowIndex();
            this.activeReportRouteLabel.setText("Report: " + currentRoute);
            syncCostCentreComboSelection();
            updateToolbarsForRoute();
            loadRouteFromServerIfConnected(currentRoute, null);
            restorePendingRowSelection();
            statusBannerLabel.setText("Stepped up to " + currentRoute + " (depth " + financialDrillStack.size() + ")");
            return true;
        }
        if (onReturnToOriginatingView != null) {
            Runnable ret = this.onReturnToOriginatingView;
            this.onReturnToOriginatingView = null;
            ret.run();
            return true;
        }
        return false;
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

    private void pushFinancialDrillFrame(int selectedRow, String selectedRowKey) {
        financialDrillStack.push(new FinancialReportRenderer.FinancialDrillFrame(
            MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER,
            currentRoute,
            scopedAccountGroupId,
            scopedLedgerId,
            scopedCostCategoryId,
            scopedCostCentreId,
            activeCostCentreView,
            drillPeriodFrom,
            drillPeriodTo,
            financialMonthlyMode,
            financialColumnarMode,
            financialLedgerWiseMode,
            selectedRow,
            selectedRowKey
        ));
    }

    private void restorePendingRowSelection() {
        if (pendingRestoredRowIndex >= 0 && pendingRestoredRowIndex < tableModel.getRowCount()) {
            reportTable.setRowSelectionInterval(pendingRestoredRowIndex, pendingRestoredRowIndex);
            pendingRestoredRowIndex = -1;
        }
    }

    private void syncCostCentreComboSelection() {
        syncingFinancialPickers = true;
        try {
            costCentreViewCombo.setSelectedItem(activeCostCentreView);
        } finally {
            syncingFinancialPickers = false;
        }
    }

    private void syncScheduleIiiComboSelection() {
        syncingFinancialPickers = true;
        try {
            scheduleIiiSectionCombo.setSelectedItem(activeScheduleIiiSection);
        } finally {
            syncingFinancialPickers = false;
        }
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
        if (isInventoryRouteActive()) {
            this.inventoryDetailedMode = !this.inventoryDetailedMode;
            rerenderCachedInventoryReport();
            statusBannerLabel.setText(
                inventoryDetailedMode ? "Inventory Report: Detailed [Alt+F1]" : "Inventory Report: Condensed [Alt+F1]"
            );
            return inventoryDetailedMode;
        }
        this.financialDetailedMode = !this.financialDetailedMode;
        rerenderCachedFinancialReport();
        statusBannerLabel.setText(
            financialDetailedMode ? "Financial Report: Detailed [Alt+F1]" : "Financial Report: Condensed [Alt+F1]"
        );
        return financialDetailedMode;
    }

    /**
     * Explodes or collapses ONLY the single currently highlighted group/note row in-place
     * without toggling global {@code detailedMode} ({@code Shift+Enter}, {@code KEY-RPT-009}).
     */
    public boolean toggleExplodeHighlightedRow() {
        if (isInventoryRouteActive()) {
            return toggleDetailedMode();
        }
        int row = reportTable.getSelectedRow();
        if (row < 0 && !visibleFinancialRows.isEmpty()) {
            row = 0;
        }
        if (row < 0 || row >= visibleFinancialRows.size()) {
            return false;
        }
        FinancialReportRenderer.FinancialRow meta = visibleFinancialRows.get(row);
        int col = reportTable.getSelectedColumn();
        String keyToExplode = ((col == 1 || col == 4) && meta.drillCode() != null && meta.drillCode().contains(":"))
            ? meta.drillCode()
            : meta.rowKey();
        boolean expanded = toggleExplodeRowKey(keyToExplode);
        if (row < tableModel.getRowCount()) {
            reportTable.setRowSelectionInterval(row, row);
        }
        statusBannerLabel.setText(
            expanded ? "Exploded row in-place [Shift+Enter]" : "Collapsed exploded row [Shift+Enter]"
        );
        return expanded;
    }

    private boolean toggleExplodeRowKey(String rowKey) {
        if (rowKey == null || rowKey.isBlank()) {
            return false;
        }
        boolean expanded;
        if (explodedRowKeys.contains(rowKey)) {
            explodedRowKeys.remove(rowKey);
            expanded = false;
        } else {
            explodedRowKeys.add(rowKey);
            expanded = true;
        }
        rerenderCachedFinancialReport();
        return expanded;
    }

    /**
     * Toggles Horizontal T-Format vs. Vertical statement format ({@code Ctrl+H}, {@code KEY-RPT-020})
     * on Balance Sheet / P&amp;L, cycles Part I / Part II / Notes on Schedule III, or cycles Cost Centre views.
     */
    public String toggleHorizontalVerticalFormat() {
        if ("REPORT:SCHEDULE_III".equals(currentRoute)) {
            int nextIdx = (scheduleIiiSectionCombo.getSelectedIndex() + 1) % scheduleIiiSectionCombo.getItemCount();
            scheduleIiiSectionCombo.setSelectedIndex(nextIdx);
            statusBannerLabel.setText("Schedule III Section [Ctrl+H]: " + activeScheduleIiiSection);
            return activeScheduleIiiSection;
        }
        if ("STATEMENT:COST_CENTRES".equals(currentRoute)) {
            int nextIdx = (costCentreViewCombo.getSelectedIndex() + 1) % costCentreViewCombo.getItemCount();
            costCentreViewCombo.setSelectedIndex(nextIdx);
            statusBannerLabel.setText("Cost Centres View [Ctrl+H]: " + activeCostCentreView);
            return activeCostCentreView;
        }
        String nextFormat = "VERTICAL".equalsIgnoreCase(basisConfig.statementFormat()) ? "HORIZONTAL" : "VERTICAL";
        this.basisConfig = basisConfig.withStatementFormat(nextFormat);
        rerenderCachedFinancialReport();
        loadRouteFromServerIfConnected(currentRoute, null);
        statusBannerLabel.setText("Statement Format [Ctrl+H]: " + nextFormat);
        return nextFormat;
    }

    public void triggerFinancialF4Switch() {
        if ("STATEMENT:COST_CENTRES".equals(currentRoute)) {
            int nextIdx = (costCentreViewCombo.getSelectedIndex() + 1) % costCentreViewCombo.getItemCount();
            costCentreViewCombo.setSelectedIndex(nextIdx);
            statusBannerLabel.setText("Cost Centres View [F4]: " + activeCostCentreView);
            return;
        }
        if (onRequestSwitchTargetModal != null) {
            onRequestSwitchTargetModal.run();
        } else {
            statusBannerLabel.setText("Switch Ledger / Group [F4] active on " + currentRoute);
        }
    }

    public void applySwitchedTarget(UUID id, String label, boolean isGroupTarget) {
        if (isGroupTarget) {
            this.scopedAccountGroupId = id;
            this.scopedLedgerId = null;
        } else {
            this.scopedLedgerId = id;
            if ("STATEMENT:LEDGER_OUTSTANDINGS".equals(currentRoute) || "BOOK:LEDGER_VOUCHERS".equals(currentRoute)) {
                this.scopedAccountGroupId = null;
            }
        }
        this.explodedRowKeys.clear();
        loadRouteFromServerIfConnected(currentRoute, null);
        statusBannerLabel.setText("Switched target [F4]: " + (label != null ? label : "All"));
    }

    public boolean triggerFinancialF5LedgerWise() {
        if ("BOOK:GROUP_SUMMARY".equals(currentRoute)
            || "STATEMENT:BILLS_RECEIVABLE".equals(currentRoute)
            || "STATEMENT:BILLS_PAYABLE".equals(currentRoute)
            || "STATEMENT:LEDGER_OUTSTANDINGS".equals(currentRoute)
            || "STATEMENT:GROUP_OUTSTANDINGS".equals(currentRoute)
            || "STATEMENT:AGEING".equals(currentRoute)) {
            this.financialLedgerWiseMode = !this.financialLedgerWiseMode;
            rerenderCachedFinancialReport();
            statusBannerLabel.setText(
                financialLedgerWiseMode ? "View: Party / Ledger-Wise Summary [F5]" : "View: Detailed / Group Hierarchy [F5]"
            );
            return financialLedgerWiseMode;
        }
        loadRouteFromServerIfConnected(currentRoute, null);
        statusBannerLabel.setText("Refreshed financial statement [F5]");
        return financialLedgerWiseMode;
    }

    public void triggerFinancialF6MonthlyOrAgeing() {
        if ("STATEMENT:BILLS_RECEIVABLE".equals(currentRoute)
            || "STATEMENT:BILLS_PAYABLE".equals(currentRoute)
            || "STATEMENT:LEDGER_OUTSTANDINGS".equals(currentRoute)
            || "STATEMENT:GROUP_OUTSTANDINGS".equals(currentRoute)
            || "STATEMENT:AGEING".equals(currentRoute)) {
            if (onRequestAgeingBucketsModal != null) {
                onRequestAgeingBucketsModal.run();
            } else {
                statusBannerLabel.setText("Ageing Methods & Buckets [F6]");
            }
            return;
        }
        if (currentRoute.startsWith("BOOK:")
            || "REPORT:CASH_FLOW".equals(currentRoute)
            || "REPORT:FUNDS_FLOW".equals(currentRoute)) {
            this.financialMonthlyMode = !this.financialMonthlyMode;
            if (financialMonthlyMode) {
                this.financialColumnarMode = false;
            }
            rerenderCachedFinancialReport();
            statusBannerLabel.setText(
                financialMonthlyMode ? "Monthly Summary ON [F6]" : "Voucher / Activity Detail [F6]"
            );
            return;
        }
        statusBannerLabel.setText("Monthly / Ageing view [F6] not applicable to " + currentRoute);
    }

    public void applyAgeingBuckets(AgeingBucketsDialog.AgeingConfig nextConfig) {
        this.ageingConfig = nextConfig == null ? AgeingBucketsDialog.AgeingConfig.defaults() : nextConfig;
        loadRouteFromServerIfConnected(currentRoute, null);
        statusBannerLabel.setText(
            "Ageing Methods applied [F6]: " + ageingConfig.ageingBy() + " | Buckets: " + ageingConfig.buckets()
        );
    }

    public boolean triggerFinancialF7Percentages() {
        boolean next = !basisConfig.showPercentages();
        this.basisConfig = basisConfig.withShowPercentages(next);
        rerenderCachedFinancialReport();
        statusBannerLabel.setText(next ? "Show % of Net Sales ON [F7]" : "Show % of Net Sales OFF [F7]");
        return next;
    }

    public boolean triggerFinancialF8Columnar() {
        if (currentRoute.startsWith("BOOK:")) {
            this.financialColumnarMode = !this.financialColumnarMode;
            if (financialColumnarMode) {
                this.financialMonthlyMode = false;
            }
            loadRouteFromServerIfConnected(currentRoute, null);
            statusBannerLabel.setText(
                financialColumnarMode ? "Columnar Register ON [F8]" : "Standard Register [F8]"
            );
            return financialColumnarMode;
        }
        statusBannerLabel.setText("Columnar Register [F8] is active on Account Books / Voucher Registers");
        return financialColumnarMode;
    }

    public boolean toggleItemWiseMode() {
        if (!isInventoryRouteActive()) {
            return triggerFinancialF5LedgerWise();
        }
        this.inventoryItemWiseMode = !this.inventoryItemWiseMode;
        this.basisConfig = basisConfig.withGroupBy(inventoryItemWiseMode ? "ITEM" : "GROUP");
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
        if (!isInventoryRouteActive()) {
            triggerFinancialF6MonthlyOrAgeing();
            return;
        }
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
            updateToolbarsForRoute();
            loadRouteFromServerIfConnected(currentRoute, null);
            statusBannerLabel.setText("Opened 12-Month Stock Item Summary [F6]");
        }
    }

    public boolean toggleShowProfit() {
        if (!isInventoryRouteActive()) {
            return triggerFinancialF7Percentages();
        }
        boolean next = !basisConfig.showProfit();
        this.basisConfig = basisConfig.withShowProfit(next);
        if (lastStockSummary != null) {
            rerenderCachedInventoryReport();
        }
        loadRouteFromServerIfConnected(currentRoute, null);
        statusBannerLabel.setText(next ? "Show Profit (COGS / GP %) ON [F7]" : "Show Profit OFF [F7]");
        return next;
    }

    public String toggleAllOrdersMode() {
        if (!isInventoryRouteActive()) {
            triggerFinancialF8Columnar();
            return financialColumnarMode ? "COLUMNAR" : "STANDARD";
        }
        String nextStatus = "ALL".equalsIgnoreCase(basisConfig.orderStatusFilter()) ? "OPEN" : "ALL";
        this.basisConfig = basisConfig.withOrderStatusFilter(nextStatus);
        loadRouteFromServerIfConnected(currentRoute, null);
        statusBannerLabel.setText("Order Outstandings [F8]: " + nextStatus);
        return nextStatus;
    }

    public void cycleSwitchGroupOrItem() {
        if (!isInventoryRouteActive()) {
            triggerFinancialF4Switch();
            return;
        }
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
            "Applied Basis of Values [Ctrl+B]: Scale=" + basisConfig.roundingScale()
                + " | Format=" + basisConfig.statementFormat()
                + " | Optional=" + basisConfig.includeOptional()
                + " | PostDated=" + basisConfig.includePostDated()
        );
    }

    public void addComparativeColumn(ComparativeColumnDialog.ColumnSpec spec) {
        if (spec == null) {
            return;
        }
        int colIdx = comparativeColumns.size();
        comparativeColumns.add(spec);
        if (isInventoryRouteActive()) {
            fetchComparativeStockSummaryColumn(colIdx, spec);
            rerenderCachedInventoryReport();
        } else {
            fetchComparativeFinancialColumn(colIdx, spec);
            rerenderCachedFinancialReport();
        }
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
        if (isInventoryRouteActive()) {
            fetchComparativeStockSummaryColumn(idx, spec);
            rerenderCachedInventoryReport();
        } else {
            fetchComparativeFinancialColumn(idx, spec);
            rerenderCachedFinancialReport();
        }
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

    public void generateAutoQuarterlyColumns() {
        generateAutoColumnsByPeriodicity("QUARTERLY");
    }

    public void generateAutoColumnsByPeriodicity(String periodicity) {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        LocalDate from = coordinator != null ? coordinator.activePeriodFrom() : LocalDate.of(2026, 4, 1);
        LocalDate to = coordinator != null ? coordinator.activePeriodTo() : LocalDate.of(2027, 3, 31);
        List<ComparativeColumnDialog.ColumnSpec> specs = buildAutoColumnSpecs(
            periodicity, from, to, basisConfig.includeOptional(), basisConfig.includePostDated(), basisConfig.roundingScale()
        );
        for (ComparativeColumnDialog.ColumnSpec spec : specs) {
            int idx = comparativeColumns.size();
            comparativeColumns.add(spec);
            fetchComparativeFinancialColumn(idx, spec);
        }
        rerenderCachedFinancialReport();
        statusBannerLabel.setText("Auto-Columns (" + periodicity + ") added [Alt+N]: " + comparativeColumns.size() + " column(s)");
    }

    public static List<ComparativeColumnDialog.ColumnSpec> buildAutoColumnSpecs(
        String periodicity,
        LocalDate from,
        LocalDate to,
        boolean includeOptional,
        boolean includePostDated,
        String roundingScale
    ) {
        String mode = periodicity == null ? "QUARTERLY" : periodicity.toUpperCase(Locale.ROOT);
        List<ComparativeColumnDialog.ColumnSpec> specs = new ArrayList<>();
        if ("MONTHLY".equals(mode)) {
            LocalDate cursor = from.withDayOfMonth(1);
            for (int m = 0; m < 12 && !cursor.isAfter(to); m++) {
                LocalDate end = cursor.plusMonths(1).minusDays(1);
                if (end.isAfter(to)) {
                    end = to;
                }
                specs.add(new ComparativeColumnDialog.ColumnSpec(
                    cursor.getMonth().name().substring(0, 3) + " " + cursor.getYear(),
                    cursor, end, null, includeOptional, includePostDated, roundingScale
                ));
                cursor = cursor.plusMonths(1);
            }
            return specs;
        }
        if ("HALF_YEARLY".equals(mode)) {
            LocalDate mid = from.plusMonths(6).minusDays(1);
            specs.add(new ComparativeColumnDialog.ColumnSpec("H1", from, mid, null, includeOptional, includePostDated, roundingScale));
            specs.add(new ComparativeColumnDialog.ColumnSpec("H2", mid.plusDays(1), to, null, includeOptional, includePostDated, roundingScale));
            return specs;
        }
        if ("YEARLY".equals(mode) || "PREVIOUS_FY".equals(mode)) {
            specs.add(new ComparativeColumnDialog.ColumnSpec(
                "Previous FY", from.minusYears(1), to.minusYears(1), null, includeOptional, includePostDated, roundingScale
            ));
            return specs;
        }
        // Default: QUARTERLY (Q1..Q4)
        for (int q = 0; q < 4; q++) {
            LocalDate qStart = from.plusMonths(q * 3L);
            LocalDate qEnd = qStart.plusMonths(3).minusDays(1);
            if (qEnd.isAfter(to)) {
                qEnd = to;
            }
            specs.add(new ComparativeColumnDialog.ColumnSpec(
                "Q" + (q + 1), qStart, qEnd, null, includeOptional, includePostDated, roundingScale
            ));
        }
        return specs;
    }

    public boolean deleteLastComparativeColumn() {
        if (comparativeColumns.isEmpty()) {
            return false;
        }
        int removedIdx = comparativeColumns.size() - 1;
        ComparativeColumnDialog.ColumnSpec removed = comparativeColumns.remove(removedIdx);
        comparativeStockSummaries.remove(removedIdx);
        comparativeBalanceSheets.remove(removedIdx);
        comparativeProfitAndLosses.remove(removedIdx);
        if (isInventoryRouteActive()) {
            rerenderCachedInventoryReport();
        } else {
            rerenderCachedFinancialReport();
        }
        statusBannerLabel.setText("Deleted comparative column [Alt+D]: " + removed.label());
        return true;
    }

    // -------------------------------------------------------------------------
    // Row Selection, Hide & LIFO Restore with Exact BigDecimal Subtotal Recalc
    // -------------------------------------------------------------------------

    public boolean toggleSelectHighlightedRow() {
        if (isBankingOrVaultRouteActive()) {
            int row = reportTable.getSelectedRow();
            if (row < 0 || row >= visibleBankingRows.size()) {
                return false;
            }
            BankingReportRenderer.BankingRow meta = visibleBankingRows.get(row);
            if (!meta.selectable()) {
                return false;
            }
            if (selectedRowKeys.contains(meta.rowKey())) {
                selectedRowKeys.remove(meta.rowKey());
            } else {
                selectedRowKeys.add(meta.rowKey());
            }
            rerenderCachedBankingView();
            int nextCursor = Math.min(row + 1, Math.max(0, visibleBankingRows.size() - 1));
            if (nextCursor < tableModel.getRowCount()) {
                reportTable.setRowSelectionInterval(nextCursor, nextCursor);
            }
            statusBannerLabel.setText("Selected " + selectedRowKeys.size() + " banking row(s) [Space]");
            return true;
        }
        if (isStatutoryOrAuditRouteActive()) {
            int row = reportTable.getSelectedRow();
            if (row < 0 || row >= visibleStatutoryRows.size()) {
                return false;
            }
            StatutoryReportRenderer.StatutoryRow meta = visibleStatutoryRows.get(row);
            if (!meta.selectable()) {
                return false;
            }
            if (selectedRowKeys.contains(meta.rowKey())) {
                selectedRowKeys.remove(meta.rowKey());
            } else {
                selectedRowKeys.add(meta.rowKey());
            }
            rerenderCachedStatutoryReport();
            int nextCursor = Math.min(row + 1, Math.max(0, visibleStatutoryRows.size() - 1));
            if (nextCursor < tableModel.getRowCount()) {
                reportTable.setRowSelectionInterval(nextCursor, nextCursor);
            }
            statusBannerLabel.setText("Selected " + selectedRowKeys.size() + " statutory row(s) [Space]");
            return true;
        }
        if (isInventoryRouteActive()) {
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
        int row = reportTable.getSelectedRow();
        if (row < 0 || row >= visibleFinancialRows.size()) {
            return false;
        }
        FinancialReportRenderer.FinancialRow meta = visibleFinancialRows.get(row);
        if (!meta.isDataOrGroup()) {
            return false;
        }
        if (selectedRowKeys.contains(meta.rowKey())) {
            selectedRowKeys.remove(meta.rowKey());
        } else {
            selectedRowKeys.add(meta.rowKey());
        }
        rebuildVisibleFinancialTableRows();
        int nextCursor = Math.min(row + 1, Math.max(0, visibleFinancialRows.size() - 1));
        if (nextCursor < tableModel.getRowCount()) {
            reportTable.setRowSelectionInterval(nextCursor, nextCursor);
        }
        BigDecimal selSum = FinancialReportRenderer.computeSelectedRowsTotal(visibleFinancialRows, selectedRowKeys);
        statusBannerLabel.setText(
            "Selected " + selectedRowKeys.size() + " row(s) [Space] | Sum: \u20B9 " + FinancialReportRenderer.fmt(selSum)
        );
        return true;
    }

    public int toggleSelectAllVisibleRows() {
        if (isBankingOrVaultRouteActive()) {
            List<String> selectableKeys = visibleBankingRows.stream()
                .filter(BankingReportRenderer.BankingRow::selectable)
                .map(BankingReportRenderer.BankingRow::rowKey)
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
            rerenderCachedBankingView();
            statusBannerLabel.setText("Selected " + selectedRowKeys.size() + " banking row(s) [Ctrl+Space]");
            return selectedRowKeys.size();
        }
        if (isStatutoryOrAuditRouteActive()) {
            List<String> selectableKeys = visibleStatutoryRows.stream()
                .filter(StatutoryReportRenderer.StatutoryRow::selectable)
                .map(StatutoryReportRenderer.StatutoryRow::rowKey)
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
            rerenderCachedStatutoryReport();
            statusBannerLabel.setText("Selected " + selectedRowKeys.size() + " statutory row(s) [Ctrl+Space]");
            return selectedRowKeys.size();
        }
        if (isInventoryRouteActive()) {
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
        List<String> selectableKeys = visibleFinancialRows.stream()
            .filter(FinancialReportRenderer.FinancialRow::isDataOrGroup)
            .map(FinancialReportRenderer.FinancialRow::rowKey)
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
        rebuildVisibleFinancialTableRows();
        BigDecimal selSum = FinancialReportRenderer.computeSelectedRowsTotal(visibleFinancialRows, selectedRowKeys);
        statusBannerLabel.setText(
            "Selected " + selectedRowKeys.size() + " row(s) [Ctrl+Space] | Sum: \u20B9 " + FinancialReportRenderer.fmt(selSum)
        );
        return selectedRowKeys.size();
    }

    public int hideSelectedOrFocusedRows() {
        Set<String> toHide = new LinkedHashSet<>();
        if (!selectedRowKeys.isEmpty()) {
            toHide.addAll(selectedRowKeys);
            selectedRowKeys.clear();
        } else {
            int row = reportTable.getSelectedRow();
            if (isInventoryRouteActive() && row >= 0 && row < visibleRenderedRows.size()) {
                InventoryReportRenderer.RenderedRow meta = visibleRenderedRows.get(row);
                if (meta.kind() != InventoryReportRenderer.RowKind.TOTAL) {
                    toHide.add(meta.rowKey());
                }
            } else if (!isInventoryRouteActive() && row >= 0 && row < visibleFinancialRows.size()) {
                FinancialReportRenderer.FinancialRow meta = visibleFinancialRows.get(row);
                if (meta.isDataOrGroup()) {
                    toHide.add(meta.rowKey());
                }
            }
        }
        if (toHide.isEmpty()) {
            return 0;
        }
        hiddenRowBatches.push(toHide);
        if (isInventoryRouteActive()) {
            rebuildVisibleTableRowsFromRendered();
        } else {
            rebuildVisibleFinancialTableRows();
        }
        statusBannerLabel.setText("Hidden " + toHide.size() + " row(s) [Alt+R]; visible totals recalculated");
        return toHide.size();
    }

    public int restoreLastHiddenBatch() {
        if (hiddenRowBatches.isEmpty()) {
            return 0;
        }
        Set<String> restored = hiddenRowBatches.pop();
        if (isInventoryRouteActive()) {
            rebuildVisibleTableRowsFromRendered();
        } else {
            rebuildVisibleFinancialTableRows();
        }
        statusBannerLabel.setText("Restored " + restored.size() + " hidden row(s) [Alt+U]");
        return restored.size();
    }

    public int restoreAllHiddenRows() {
        int count = hiddenRowCount();
        hiddenRowBatches.clear();
        if (isInventoryRouteActive()) {
            rebuildVisibleTableRowsFromRendered();
        } else {
            rebuildVisibleFinancialTableRows();
        }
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

    private void fetchComparativeFinancialColumn(int colIdx, ComparativeColumnDialog.ColumnSpec spec) {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        if ("REPORT:BALANCE_SHEET".equals(currentRoute)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                coordinator.apiClient().getBalanceSheet(
                    companyId, spec.toDate(), basisConfig.statementFormat(),
                    spec.includeOptional(), spec.includePostDated(), spec.roundingScale()
                ),
                compBs -> {
                    if (colIdx < comparativeColumns.size() && "REPORT:BALANCE_SHEET".equals(currentRoute)) {
                        comparativeBalanceSheets.put(colIdx, compBs);
                        rerenderCachedFinancialReport();
                    }
                },
                err -> statusBannerLabel.setText("Comparative BS fetch error: " + err.getMessage()),
                null
            );
        } else if ("REPORT:PROFIT_AND_LOSS".equals(currentRoute)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                coordinator.apiClient().getProfitAndLoss(
                    companyId, spec.fromDate(), spec.toDate(), basisConfig.statementFormat(),
                    spec.includeOptional(), spec.includePostDated(), spec.roundingScale()
                ),
                compPnl -> {
                    if (colIdx < comparativeColumns.size() && "REPORT:PROFIT_AND_LOSS".equals(currentRoute)) {
                        comparativeProfitAndLosses.put(colIdx, compPnl);
                        rerenderCachedFinancialReport();
                    }
                },
                err -> statusBannerLabel.setText("Comparative P&L fetch error: " + err.getMessage()),
                null
            );
        }
    }

    private void updateToolbarsForRoute() {
        updateInventoryToolbarVisibility();
        updateStatutoryToolbarVisibility();
        updateBankingVaultToolbarVisibility();
        updateWave8ToolbarVisibility();
        boolean fin = isFinancialReportRoute(currentRoute);
        financialToolbar.setVisible(fin);
        if (fin) {
            scheduleIiiSectionCombo.setVisible("REPORT:SCHEDULE_III".equals(currentRoute));
            scheduleIiiExcelButton.setVisible("REPORT:SCHEDULE_III".equals(currentRoute));
            costCentreViewCombo.setVisible("STATEMENT:COST_CENTRES".equals(currentRoute));
            financialDrillBreadcrumbLabel.setText(
                financialDrillStack.isEmpty()
                    ? currentRoute
                    : ("Drill L" + (financialDrillStack.size() + 1) + ": " + currentRoute)
            );
        }
    }

    private void updateStatutoryToolbarVisibility() {
        boolean stat = isStatutoryOrAuditRoute(currentRoute);
        statutoryToolbar.setVisible(stat);
        if (!stat) {
            return;
        }
        boolean isGstr1 = "STAT_REPORT:GSTR_1".equals(currentRoute) || "STAT_REPORT:HSN_SUMMARY".equals(currentRoute);
        boolean isUncertain = "STAT_REPORT:GST_UNCERTAIN".equals(currentRoute);
        boolean isGstr2b = "STAT_REPORT:GSTR_2B".equals(currentRoute);
        boolean isIms = "STAT_REPORT:IMS".equals(currentRoute);
        boolean isGstr3b = "STAT_REPORT:GSTR_3B".equals(currentRoute);
        boolean isGstr9 = "STAT_REPORT:GSTR_9".equals(currentRoute);
        boolean isEinvoice = "STAT_REPORT:EINVOICE".equals(currentRoute);
        boolean isEwb = "STAT_REPORT:EWAY_BILL".equals(currentRoute);
        boolean isTds = isTdsOrTcsRoute(currentRoute);
        boolean isEditLog = "AUDIT:EDIT_LOG".equals(currentRoute);
        boolean isAuditChain = "AUDIT:HASH_CHAIN".equals(currentRoute) || "AUDIT:QUARANTINE".equals(currentRoute);

        gstRegistrationCombo.setVisible(isGstReturnRoute(currentRoute) || isGstr9);
        fiscalYearCombo.setVisible(isGstr9 || isTds);
        quarterCombo.setVisible(isTds);
        returnPeriodField.setVisible(isGstr2b || isIms || isGstr3b);
        gstr1SectionCombo.setVisible(isGstr1);
        gstr2bStatusCombo.setVisible(isGstr2b);
        gstr2bToleranceField.setVisible(isGstr2b);
        gstr9SectionsCombo.setVisible(isGstr9);
        gstr9FormatCombo.setVisible(isGstr9);
        imsViewCombo.setVisible(isIms);
        imsSectionCombo.setVisible(isIms);
        tdsFvuFormatCombo.setVisible(isTds);
        editLogEntityTypeCombo.setVisible(isEditLog);
        editLogOperationCombo.setVisible(isEditLog);
        editLogSearchField.setVisible(isEditLog);

        statUncertainBtn.setVisible(isGstr1 || isGstr3b);
        statResolveBtn.setVisible(isUncertain);
        statImportBtn.setVisible(isGstr2b || isIms || isEinvoice || isEwb);
        statManualMatchBtn.setVisible(isGstr2b);
        statImsSetActionBtn.setVisible(isIms);
        statImsRemarksBtn.setVisible(isIms);
        statGstinLookupBtn.setVisible(isIms || isGstr1 || isGstr2b);
        statGenerateBtn.setVisible(isEinvoice || isEwb);
        statCancelNicBtn.setVisible(isEinvoice || isEwb);
        statPartBBtn.setVisible(isEwb);
        statExtendBtn.setVisible(isEwb);
        statChallanBtn.setVisible(isTds);
        statValidateFvuBtn.setVisible(isTds);
        statVerifyChainBtn.setVisible(isAuditChain);
        statEnterQuarantineBtn.setVisible(isAuditChain);
        statRecoverQuarantineBtn.setVisible(isAuditChain);
        statExportBtn.setVisible(isGstr1 || isIms || isGstr3b || isGstr9 || isEinvoice || isEwb || isTds);
        updateQuarantineWriteControls();
    }

    private void applyStatutoryTable(StatutoryReportRenderer.StatutoryTable rendered) {
        runOnEdtNow(() -> {
            visibleStatutoryRows.clear();
            rowVoucherIds.clear();
            if (rendered.headers() != null && rendered.headers().length > 0
                && headersChanged(tableModel, rendered.headers())) {
                tableModel.setColumnIdentifiers(rendered.headers());
            }
            tableModel.setRowCount(0);
            for (StatutoryReportRenderer.StatutoryRow r : rendered.rows()) {
                visibleStatutoryRows.add(r);
                rowVoucherIds.add(r.voucherId());
                tableModel.addRow(r.cells());
            }
            this.summaryMetricsLabel.setText(rendered.summaryText());
            if (rendered.hasAlert() && rendered.alertBannerText() != null && !rendered.alertBannerText().isBlank()) {
                this.statusBannerLabel.setText(rendered.alertBannerText());
            }
            if (tableModel.getRowCount() > 0 && reportTable.getSelectedRow() < 0) {
                reportTable.setRowSelectionInterval(0, 0);
            }
        });
    }

    private void rerenderCachedStatutoryReport() {
        if ("STAT_REPORT:IMS".equals(currentRoute) && !"BOOKS".equalsIgnoreCase(imsViewMode)) {
            applyStatutoryTable(StatutoryReportRenderer.renderImsInvoices(
                lastImsInvoices, imsViewMode, activeImsSection(), selectedRowKeys
            ));
        } else if ("STAT_REPORT:EINVOICE".equals(currentRoute)) {
            applyStatutoryTable(StatutoryReportRenderer.renderEinvoiceRegister(lastEinvoiceRows, selectedRowKeys));
        } else if ("STAT_REPORT:EWAY_BILL".equals(currentRoute)) {
            applyStatutoryTable(StatutoryReportRenderer.renderEwayBillRegister(lastEwayBillRows, selectedRowKeys));
        } else if (isTdsOrTcsRoute(currentRoute)) {
            applyStatutoryTable(StatutoryReportRenderer.renderTdsFormReport(
                lastTdsFormReport, currentRoute,
                lastTdsDeductions.isEmpty() ? null : lastTdsDeductions,
                lastTdsChallans.isEmpty() ? null : lastTdsChallans,
                selectedRowKeys
            ));
        }
    }

    public void triggerStatutoryResolveOrMatch() {
        if ("STAT_REPORT:GST_UNCERTAIN".equals(currentRoute)) {
            Optional<StatutoryReportRenderer.StatutoryRow> rowOpt = highlightedStatutoryRow();
            StatutoryDtos.UncertainTransactionDto ref = rowOpt.map(StatutoryReportRenderer.StatutoryRow::uncertainRef).orElse(null);
            if (ref == null && !lastGstUncertain.isEmpty()) {
                ref = lastGstUncertain.get(0);
            }
            if (ref == null) {
                statusBannerLabel.setText("No GST uncertain transactions to resolve.");
                return;
            }
            if (onRequestUncertainResolveModal != null) {
                onRequestUncertainResolveModal.accept(ref);
            }
            return;
        }
        if ("STAT_REPORT:GSTR_2B".equals(currentRoute)) {
            Optional<StatutoryReportRenderer.StatutoryRow> rowOpt = highlightedStatutoryRow();
            StatutoryDtos.Gstr2bReconciliationRowDto ref = rowOpt.map(StatutoryReportRenderer.StatutoryRow::gstr2bRef).orElse(null);
            if (ref == null) {
                statusBannerLabel.setText("Highlight a GSTR-2B reconciliation row to match.");
                return;
            }
            if (onRequestGstr2bManualMatchModal != null) {
                onRequestGstr2bManualMatchModal.accept(ref);
            }
        }
    }

    public void triggerStatutoryImport() {
        if ("STAT_REPORT:GSTR_2B".equals(currentRoute) && onRequestGstr2bImportModal != null) {
            onRequestGstr2bImportModal.run();
        } else if ("STAT_REPORT:IMS".equals(currentRoute) && onRequestImsImportModal != null) {
            onRequestImsImportModal.run();
        } else if ("STAT_REPORT:EINVOICE".equals(currentRoute) && onRequestNicOfflineImportModal != null) {
            onRequestNicOfflineImportModal.accept(false);
        } else if ("STAT_REPORT:EWAY_BILL".equals(currentRoute) && onRequestNicOfflineImportModal != null) {
            onRequestNicOfflineImportModal.accept(true);
        }
    }

    public void triggerImsSetAction() {
        List<UUID> ids = selectedOrHighlightedImsInvoiceIds();
        StatutoryDtos.ImsInvoiceDto sample = highlightedStatutoryRow()
            .map(StatutoryReportRenderer.StatutoryRow::imsRef)
            .orElse(lastImsInvoices.isEmpty() ? null : lastImsInvoices.get(0));
        if (ids.isEmpty() && sample != null && sample.id() != null) {
            ids = List.of(sample.id());
        }
        if (ids.isEmpty()) {
            statusBannerLabel.setText("IMS Workbench: select or highlight at least one supplier invoice first [Space].");
            return;
        }
        if (onRequestImsActionModal != null) {
            onRequestImsActionModal.accept(ids, sample);
        }
    }

    public void triggerImsRemarks() {
        List<UUID> ids = selectedOrHighlightedImsInvoiceIds();
        StatutoryDtos.ImsInvoiceDto sample = highlightedStatutoryRow()
            .map(StatutoryReportRenderer.StatutoryRow::imsRef)
            .orElse(lastImsInvoices.isEmpty() ? null : lastImsInvoices.get(0));
        if (ids.isEmpty() && sample != null && sample.id() != null) {
            ids = List.of(sample.id());
        }
        if (ids.isEmpty()) {
            statusBannerLabel.setText("IMS Remarks: highlight an IMS invoice row first.");
            return;
        }
        if (onRequestImsRemarksModal != null) {
            onRequestImsRemarksModal.accept(ids, sample);
        }
    }

    public void triggerGstinLookup() {
        String prefill = highlightedStatutoryRow()
            .map(r -> {
                if (r.imsRef() != null && r.imsRef().supplierGstin() != null) {
                    return r.imsRef().supplierGstin();
                }
                if (r.gstr2bRef() != null && r.gstr2bRef().supplierGstin() != null) {
                    return r.gstr2bRef().supplierGstin();
                }
                return "";
            })
            .orElse("");
        if (onRequestGstinLookupModal != null) {
            onRequestGstinLookupModal.accept(prefill);
        }
    }

    public void triggerNicGenerate() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            return;
        }
        Optional<StatutoryReportRenderer.StatutoryRow> rowOpt = highlightedStatutoryRow();
        if ("STAT_REPORT:EWAY_BILL".equals(currentRoute)) {
            if (rowOpt.isPresent() && rowOpt.get().voucherId() != null && onRequestEwbPartBModal != null) {
                onRequestEwbPartBModal.accept(true, rowOpt.get());
            } else {
                statusBannerLabel.setText("e-Way Bill Generate [F8]: highlight a voucher row first.");
            }
            return;
        }
        if (!"STAT_REPORT:EINVOICE".equals(currentRoute)) {
            return;
        }
        UUID voucherId = rowOpt.map(StatutoryReportRenderer.StatutoryRow::voucherId).orElse(null);
        if (voucherId == null) {
            statusBannerLabel.setText("e-Invoice Generate [F8]: highlight a voucher row first.");
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            coordinator.apiClient().generateEinvoice(companyId, voucherId, true, UUID.randomUUID()),
            resp -> {
                StatutoryDtos.EinvoiceGenerateResponse body = resp.body();
                statusBannerLabel.setText(
                    "Generated e-Invoice IRN " + (body != null && body.irn() != null ? body.irn() : "")
                        + " | Ack #" + (body != null && body.ackNo() != null ? body.ackNo() : "-")
                );
                loadRouteFromServerIfConnected("STAT_REPORT:EINVOICE", null);
            },
            err -> statusBannerLabel.setText("e-Invoice Generate blocked: " + formatProblemMessage(err)),
            null
        );
    }

    public void triggerNicCancel() {
        boolean isEwb = "STAT_REPORT:EWAY_BILL".equals(currentRoute);
        if (!isEwb && !"STAT_REPORT:EINVOICE".equals(currentRoute)) {
            return;
        }
        Optional<StatutoryReportRenderer.StatutoryRow> rowOpt = highlightedStatutoryRow();
        if (rowOpt.isEmpty() || rowOpt.get().voucherId() == null) {
            statusBannerLabel.setText("Cancel [Alt+X]: highlight a generated IRN / e-Way Bill row first.");
            return;
        }
        if (onRequestNicCancelModal != null) {
            onRequestNicCancelModal.accept(isEwb, rowOpt.get());
        }
    }

    public void triggerEwbPartB() {
        if (!"STAT_REPORT:EWAY_BILL".equals(currentRoute)) {
            return;
        }
        Optional<StatutoryReportRenderer.StatutoryRow> rowOpt = highlightedStatutoryRow();
        if (rowOpt.isEmpty() || rowOpt.get().voucherId() == null) {
            statusBannerLabel.setText("Part-B Update [Alt+B]: highlight an e-Way Bill row first.");
            return;
        }
        if (onRequestEwbPartBModal != null) {
            onRequestEwbPartBModal.accept(false, rowOpt.get());
        }
    }

    public void triggerEwbExtend() {
        if (!"STAT_REPORT:EWAY_BILL".equals(currentRoute)) {
            return;
        }
        Optional<StatutoryReportRenderer.StatutoryRow> rowOpt = highlightedStatutoryRow();
        if (rowOpt.isEmpty() || rowOpt.get().voucherId() == null) {
            statusBannerLabel.setText("Extend e-Way Bill [Alt+V]: highlight an active e-Way Bill row first.");
            return;
        }
        if (onRequestEwbExtendModal != null) {
            onRequestEwbExtendModal.accept(rowOpt.get());
        }
    }

    public void triggerTdsChallanModal() {
        if (onRequestTdsChallanModal != null) {
            onRequestTdsChallanModal.run();
        }
    }

    public void triggerValidateTdsFvu() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null || !isTdsOrTcsRoute(currentRoute)) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        String formType = activeTdsFormType();
        String quarter = selectedQuarter();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            coordinator.apiClient().validateTdsFvu(companyId, selectedFiscalYearId(), quarter, formType, UUID.randomUUID()),
            resp -> {
                StatutoryDtos.TdsFvuValidationResponseDto v = resp.body();
                if (v != null && v.valid()) {
                    statusBannerLabel.setText(
                        "Protean FVU 1.2 Validation PASSED for Form " + formType + " " + quarter
                            + " (0 errors, " + (v.warnings() != null ? v.warnings().size() : 0) + " warnings)"
                    );
                } else {
                    int errCount = v != null && v.errors() != null ? v.errors().size() : 1;
                    String firstMsg = v != null && v.errors() != null && !v.errors().isEmpty()
                        ? v.errors().get(0).code() + ": " + v.errors().get(0).message()
                        : "Validation defects detected";
                    statusBannerLabel.setText(
                        "Protean FVU 1.2 Validation FAILED (" + errCount + " error(s)): " + firstMsg
                    );
                }
            },
            err -> statusBannerLabel.setText("FVU validation error: " + formatProblemMessage(err)),
            null
        );
    }

    public void triggerExportActiveStatutory() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        LocalDate from = drillPeriodFrom != null ? drillPeriodFrom : coordinator.activePeriodFrom();
        LocalDate to = drillPeriodTo != null ? drillPeriodTo : coordinator.activePeriodTo();
        UUID intentionId = UUID.randomUUID();

        if ("STAT_REPORT:GSTR_1".equals(currentRoute) || "STAT_REPORT:HSN_SUMMARY".equals(currentRoute)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                api.exportGstr1Bytes(companyId, from, to, selectedGstRegistrationId(), intentionId),
                bytes -> saveExportBytes("gstr1-" + from + "-" + to + ".json", bytes, "Exported GSTR-1 portal JSON"),
                err -> statusBannerLabel.setText("GSTR-1 export error: " + formatProblemMessage(err)),
                null
            );
        } else if ("STAT_REPORT:GSTR_3B".equals(currentRoute)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                api.exportGstr3bBytes(companyId, from, to, activeReturnPeriod(), selectedGstRegistrationId(), intentionId),
                bytes -> saveExportBytes("gstr3b-" + activeReturnPeriod() + ".json", bytes, "Exported GSTR-3B portal JSON"),
                err -> statusBannerLabel.setText("GSTR-3B export error: " + formatProblemMessage(err)),
                null
            );
        } else if ("STAT_REPORT:GSTR_9".equals(currentRoute)) {
            String fmt = activeGstr9Format();
            String ext = "JSON".equalsIgnoreCase(fmt) ? ".json" : ".xlsx";
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                api.exportGstr9(companyId, selectedFiscalYearId(), selectedGstRegistrationId(), activeGstr9Sections(), fmt, intentionId),
                bytes -> saveExportBytes("gstr9-" + activeFiscalYearCode() + ext, bytes, "Exported One-Click GSTR-9 (" + fmt + ")"),
                err -> statusBannerLabel.setText("GSTR-9 export error: " + formatProblemMessage(err)),
                null
            );
        } else if ("STAT_REPORT:IMS".equals(currentRoute)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                api.exportImsOfflineJsonBytes(companyId, activeReturnPeriod(), selectedGstRegistrationId(), intentionId),
                bytes -> saveExportBytes("ims-actions-" + activeReturnPeriod() + ".json", bytes, "Exported Offline IMS Actions JSON"),
                err -> statusBannerLabel.setText("IMS export error: " + formatProblemMessage(err)),
                null
            );
        } else if ("STAT_REPORT:EINVOICE".equals(currentRoute)) {
            List<UUID> voucherIds = selectedOrHighlightedStatutoryVoucherIds();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                api.exportEinvoiceOfflineJsonBytes(companyId, voucherIds, intentionId),
                bytes -> saveExportBytes("einvoice-offline.json", bytes, "Exported NIC e-Invoice Offline JSON"),
                err -> statusBannerLabel.setText("e-Invoice offline export error: " + formatProblemMessage(err)),
                null
            );
        } else if ("STAT_REPORT:EWAY_BILL".equals(currentRoute)) {
            List<UUID> voucherIds = selectedOrHighlightedStatutoryVoucherIds();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                api.exportEwayBillOfflineJsonBytes(companyId, voucherIds, intentionId),
                bytes -> saveExportBytes("eway-bill-offline.json", bytes, "Exported NIC e-Way Bill Offline JSON"),
                err -> statusBannerLabel.setText("e-Way Bill offline export error: " + formatProblemMessage(err)),
                null
            );
        } else if (isTdsOrTcsRoute(currentRoute)) {
            String formType = activeTdsFormType();
            String quarter = selectedQuarter();
            String fmt = activeTdsFvuFormat();
            String ext = "TXT".equalsIgnoreCase(fmt) ? ".txt" : ".fvu";
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                api.exportTdsFvu(companyId, selectedFiscalYearId(), quarter, formType, fmt, intentionId),
                bytes -> saveExportBytes(
                    "form-" + formType.toLowerCase(Locale.ROOT) + "-" + quarter + ext,
                    bytes,
                    "Exported Protean FVU 1.2 Form " + formType + " (" + quarter + ")"
                ),
                err -> statusBannerLabel.setText("FVU export error: " + formatProblemMessage(err)),
                null
            );
        }
    }

    private void saveExportBytes(String fileName, byte[] payload, String summary) {
        if (onSaveExportedBytes != null) {
            onSaveExportedBytes.save(fileName, payload, summary);
        } else {
            statusBannerLabel.setText(summary + " (" + (payload != null ? payload.length : 0) + " bytes)");
        }
    }

    private static String formatProblemMessage(Throwable err) {
        if (err == null) {
            return "Unknown error";
        }
        Throwable cause = err.getCause() != null && err.getCause() instanceof ApiProblemException ? err.getCause() : err;
        if (cause instanceof ApiProblemException ape) {
            if (ape.isConnectorDisabled()) {
                return "Offline / Air-Gapped Mode (503 MC-CONNECTOR-DISABLED): " + ape.detail();
            }
            if (ape.isQuarantined()) {
                return "SYSTEM QUARANTINED (503 MC-SYSTEM-QUARANTINED): " + ape.detail();
            }
            return ape.errorCode() + ": " + ape.detail();
        }
        return err.getMessage() != null ? err.getMessage() : err.toString();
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

    private void applyFinancialTable(FinancialReportRenderer.FinancialTable rendered) {
        runOnEdtNow(() -> {
            this.activeFinancialHeaders = rendered.headers();
            this.activeFinancialHasFooter = rendered.hasGrandTotalFooter();
            this.activeFinancialTotalStrategy = rendered.totalStrategy();
            this.fullFinancialRows.clear();
            this.fullFinancialRows.addAll(rendered.rows());
            this.selectedRowKeys.clear();
            this.hiddenRowBatches.clear();
            this.summaryMetricsLabel.setText(rendered.summaryText());
            rebuildVisibleFinancialTableRows();
            restorePendingRowSelection();
        });
    }

    private void rebuildVisibleFinancialTableRows() {
        runOnEdtNow(() -> {
            Set<String> hidden = allHiddenRowKeys();
            visibleFinancialRows.clear();
            rowVoucherIds.clear();
            if (activeFinancialHeaders != null && activeFinancialHeaders.length > 0
                && headersChanged(tableModel, activeFinancialHeaders)) {
                tableModel.setColumnIdentifiers(activeFinancialHeaders);
            }
            tableModel.setRowCount(0);

            for (FinancialReportRenderer.FinancialRow r : fullFinancialRows) {
                if (hidden.contains(r.rowKey())) {
                    continue;
                }
                visibleFinancialRows.add(r);
                rowVoucherIds.add(r.voucherId());
                Object[] displayCells = r.cells().clone();
                if (displayCells.length > 0 && selectedRowKeys.contains(r.rowKey())) {
                    displayCells[0] = "[\u2713] " + displayCells[0];
                }
                tableModel.addRow(displayCells);
            }

            if (activeFinancialHasFooter && !visibleFinancialRows.isEmpty() && activeFinancialHeaders.length > 0) {
                Object[] footer = FinancialReportRenderer.buildGrandTotalRowForVisible(
                    activeFinancialHeaders, visibleFinancialRows, activeFinancialTotalStrategy
                );
                rowVoucherIds.add(null);
                tableModel.addRow(footer);
            }
            if (tableModel.getRowCount() > 0 && reportTable.getSelectedRow() < 0) {
                reportTable.setRowSelectionInterval(0, 0);
            }
        });
    }

    private void rerenderCachedFinancialReport() {
        if ("REPORT:BALANCE_SHEET".equals(currentRoute) && lastBalanceSheet != null) {
            applyFinancialTable(FinancialReportRenderer.renderBalanceSheet(
                lastBalanceSheet, financialDetailedMode, basisConfig.statementFormat(),
                explodedRowKeys, comparativeColumns, comparativeBalanceSheets
            ));
        } else if ("REPORT:PROFIT_AND_LOSS".equals(currentRoute) && lastProfitAndLoss != null) {
            applyFinancialTable(FinancialReportRenderer.renderProfitAndLoss(
                lastProfitAndLoss, financialDetailedMode, basisConfig.statementFormat(),
                basisConfig.showPercentages(), explodedRowKeys, comparativeColumns, comparativeProfitAndLosses
            ));
        } else if ("REPORT:SCHEDULE_III".equals(currentRoute) && lastScheduleIii != null) {
            applyFinancialTable(FinancialReportRenderer.renderScheduleIii(
                lastScheduleIii, activeScheduleIiiSection, financialDetailedMode, explodedRowKeys
            ));
        } else if ("REPORT:CASH_FLOW".equals(currentRoute) && lastCashFlow != null) {
            applyFinancialTable(FinancialReportRenderer.renderCashFlow(lastCashFlow, financialMonthlyMode));
        } else if ("REPORT:FUNDS_FLOW".equals(currentRoute) && lastFundsFlow != null) {
            applyFinancialTable(FinancialReportRenderer.renderFundsFlow(lastFundsFlow, financialMonthlyMode));
        } else if ("REPORT:RATIO_ANALYSIS".equals(currentRoute) && lastRatioAnalysis != null) {
            applyFinancialTable(FinancialReportRenderer.renderRatioAnalysis(lastRatioAnalysis));
        } else if ("STATEMENT:COST_CENTRES".equals(currentRoute) && lastCostCentreReport != null) {
            applyFinancialTable(FinancialReportRenderer.renderCostCentres(
                lastCostCentreReport, financialDetailedMode, explodedRowKeys
            ));
        } else if ("STATEMENT:STATISTICS".equals(currentRoute) && lastStatistics != null) {
            applyFinancialTable(FinancialReportRenderer.renderStatistics(lastStatistics));
        } else if (currentRoute.startsWith("STATEMENT:") && lastAgeingReport != null) {
            boolean customBuckets = "STATEMENT:AGEING".equals(currentRoute)
                || !AgeingBucketsDialog.DEFAULT_BUCKETS.equals(ageingConfig.buckets());
            applyFinancialTable(FinancialReportRenderer.renderAgeing(
                lastAgeingReport, currentRoute, financialLedgerWiseMode, customBuckets
            ));
        } else if (currentRoute.startsWith("BOOK:") && lastAccountBook != null) {
            applyFinancialTable(FinancialReportRenderer.renderAccountBook(
                lastAccountBook, financialDetailedMode, financialMonthlyMode, financialColumnarMode, explodedRowKeys
            ));
        } else if (currentRoute.startsWith("EXCEPTION:") && lastExceptionReport != null) {
            applyFinancialTable(FinancialReportRenderer.renderExceptionReport(currentRoute, lastExceptionReport));
        }
    }

    private void applyRenderedTable(InventoryReportRenderer.RenderedTable rendered) {
        runOnEdtNow(() -> {
            this.activeRenderedHeaders = rendered.headers();
            this.activeHasGrandTotalFooter = rendered.hasGrandTotalFooter();
            this.fullRenderedRows.clear();
            this.fullRenderedRows.addAll(rendered.rows());
            this.selectedRowKeys.clear();
            this.hiddenRowBatches.clear();
            this.summaryMetricsLabel.setText(rendered.summaryText());
            rebuildVisibleTableRowsFromRendered();
        });
    }

    private void rebuildVisibleTableRowsFromRendered() {
        runOnEdtNow(() -> {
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
        });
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
        if ("AUDIT:EDIT_LOG".equals(currentRoute)) {
            Optional<StatutoryReportRenderer.StatutoryRow> rowOpt = highlightedStatutoryRow();
            if (rowOpt.isPresent() && rowOpt.get().entityId() != null && onOpenEntityEditLog != null) {
                StatutoryReportRenderer.StatutoryRow r = rowOpt.get();
                onOpenEntityEditLog.open(r.entityType(), r.entityId(), r.entityLabel());
                return true;
            }
            return false;
        }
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
        runOnEdtNow(() -> {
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
            approvalQueueReloadEpoch.incrementAndGet();
        });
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

    public long approvalQueueReloadEpoch() {
        return approvalQueueReloadEpoch.get();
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
        if ("REPORT:FUNDS_FLOW".equals(route)) {
            return new String[]{
                "Funds Flow / Working Capital Head", "Section / Side", "Period",
                "Opening / Sources (\u20B9)", "Closing / Applications (\u20B9)", "Net Change / Impact (\u20B9)"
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
        if ("STATEMENT:COST_CENTRES".equals(route)) {
            return new String[]{
                "Cost Category / Centre / Ledger", "View / Type", "Period / Vch Date",
                "Debit (\u20B9)", "Credit (\u20B9)", "Closing Balance (\u20B9)"
            };
        }
        if (route.startsWith("STATEMENT:")) {
            return new String[]{
                "Party Ledger / Cost Centre", "Bill Ref No.", "Bill / Due Date",
                "Pending Amount (\u20B9)", "Ageing Bucket (Days)", "Overdue Balance (\u20B9)"
            };
        }
        if ("STAT_REPORT:GSTR_1".equals(route) || "STAT_REPORT:HSN_SUMMARY".equals(route)) {
            return new String[]{
                "GSTR-1 Table / Section", "Recipient GSTIN / HSN", "Return Period",
                "Taxable Value (\u20B9)", "IGST + CGST + SGST (\u20B9)", "Invoice Total (\u20B9)"
            };
        }
        if ("STAT_REPORT:GST_UNCERTAIN".equals(route)) {
            return new String[]{
                "Voucher No / Party", "Party GSTIN", "Voucher Date",
                "Exception Code", "Diagnostic Reason", "Taxable Value (\u20B9)"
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
        if (isTdsOrTcsRoute(route)) {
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
            return Wave8WorkbenchRenderer.EXTENSION_HEADERS;
        }
        if ("ADMIN:PERIOD_LOCKS".equals(route)) {
            return Wave8WorkbenchRenderer.PERIOD_LOCK_HEADERS;
        }
        if (route.startsWith("ADMIN:") || "AUDIT:SECURITY_ROLES".equals(route)) {
            return Wave8WorkbenchRenderer.ADMIN_HEADERS;
        }
        if (route.startsWith("DATA:")) {
            return Wave8WorkbenchRenderer.DATA_OPS_HEADERS;
        }
        return new String[]{
            "Particulars", "Reference / Code", "Date / Period",
            "Debit / Inward (\u20B9)", "Credit / Outward (\u20B9)", "Closing / Net (\u20B9)"
        };
    }

    public void activateRoute(String route, Runnable reloadTrialBalanceCallback) {
        Objects.requireNonNull(route, "route must not be null");
        runOnEdtNow(() -> {
            this.currentRoute = route;
            this.epochGuard.onViewChanged(route);
            this.activeReportRouteLabel.setText("Report: " + route);
            this.tableModel.setColumnIdentifiers(columnHeadersForRoute(route));
            this.primaryDomainActionButton.setText(domainActionButtonLabel(route));
            this.approvalQueueToolbar.setVisible("EXCEPTION:APPROVAL_QUEUE".equals(route));
            this.rowVoucherIds.clear();
            this.drillStack.clear();
            this.financialDrillStack.clear();
            this.onReturnToOriginatingView = null;
            this.drillPeriodFrom = null;
            this.drillPeriodTo = null;
            this.orderAgeWiseMode = false;
            this.financialMonthlyMode = false;
            this.financialColumnarMode = false;
            this.financialLedgerWiseMode = false;
            this.scopedAccountGroupId = null;
            this.scopedLedgerId = null;
            this.scopedCostCategoryId = null;
            this.scopedCostCentreId = null;
            this.activeCostCentreView = "CATEGORY_SUMMARY";
            this.activeScheduleIiiSection = "ALL";
            this.pendingRestoredRowIndex = -1;
            this.explodedRowKeys.clear();
            this.fullRenderedRows.clear();
            this.visibleRenderedRows.clear();
            this.fullFinancialRows.clear();
            this.visibleFinancialRows.clear();
            this.visibleStatutoryRows.clear();
            this.visibleBankingRows.clear();
            this.visibleWave8Rows.clear();
            this.selectedRowKeys.clear();
            this.hiddenRowBatches.clear();
            if ("STAT_REPORT:HSN_SUMMARY".equals(route)) {
                syncingStatutoryPickers = true;
                try {
                    gstr1SectionCombo.setSelectedItem("HSN");
                } finally {
                    syncingStatutoryPickers = false;
                }
            } else if ("STAT_REPORT:GSTR_1".equals(route)) {
                syncingStatutoryPickers = true;
                try {
                    gstr1SectionCombo.setSelectedItem("ALL");
                } finally {
                    syncingStatutoryPickers = false;
                }
            }
            if (!"REPORT:STOCK_SUMMARY".equals(route) && !"INV_BOOK:GROUP_SUMMARY".equals(route)
                && !"REPORT:BALANCE_SHEET".equals(route) && !"REPORT:PROFIT_AND_LOSS".equals(route)) {
                this.comparativeColumns.clear();
                this.comparativeStockSummaries.clear();
                this.comparativeBalanceSheets.clear();
                this.comparativeProfitAndLosses.clear();
            } else if (isFinancialReportRoute(route)) {
                this.comparativeColumns.clear();
                this.comparativeBalanceSheets.clear();
                this.comparativeProfitAndLosses.clear();
            }
            syncCostCentreComboSelection();
            syncScheduleIiiComboSelection();
            syncWave8TabForRoute(route);
            updateToolbarsForRoute();
            if ("EXCEPTION:APPROVAL_QUEUE".equals(route)) {
                this.approvalQueueAllVouchers.clear();
                this.approvalQueueVisibleVouchers.clear();
                this.tableModel.setRowCount(0);
                updateApprovalButtonsForSelection();
            } else if (isInventoryRoute(route)) {
                this.tableModel.setRowCount(0);
                this.summaryMetricsLabel.setText("Loading " + route + "...");
                ensureInventoryMastersCachedForRoute();
            } else if (isStatutoryOrAuditRoute(route)) {
                this.tableModel.setRowCount(0);
                this.summaryMetricsLabel.setText("Loading " + route + "...");
                ensureStatutoryMastersCachedForRoute();
            } else if (isBankingOrVaultRoute(route)) {
                this.tableModel.setRowCount(0);
                this.summaryMetricsLabel.setText("Loading " + route + "...");
                ensureBankingMastersCachedForRoute();
            } else {
                seedOfflineDefaultsForRoute(route);
            }
            loadRouteFromServerIfConnected(route, reloadTrialBalanceCallback);
        });
    }

    private void ensureStatutoryMastersCachedForRoute() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        if (cachedGstRegistrations.isEmpty()) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listGstRegistrationsTyped(companyId, false),
                this::setCachedGstRegistrations, err -> { }, null
            );
        }
        if (cachedFiscalYears.isEmpty()) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listFiscalYearsTyped(companyId),
                this::setCachedFiscalYears, err -> { }, null
            );
        }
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
        if ("STAT_REPORT:GSTR_1".equals(route) || "STAT_REPORT:HSN_SUMMARY".equals(route)) {
            return "Export GSTR-1 JSON [Alt+E]";
        }
        if ("STAT_REPORT:GST_UNCERTAIN".equals(route)) {
            return "Resolve Transaction [Alt+S]";
        }
        if ("STAT_REPORT:GSTR_2B".equals(route)) {
            return "Import GSTR-2B JSON [Alt+O]";
        }
        if ("STAT_REPORT:IMS".equals(route)) {
            return "Set IMS Action [F10]";
        }
        if ("STAT_REPORT:GSTR_3B".equals(route)) {
            return "Export GSTR-3B JSON [Alt+E]";
        }
        if ("STAT_REPORT:GSTR_9".equals(route)) {
            return "Export One-Click GSTR-9 [Alt+E]";
        }
        if ("STAT_REPORT:EINVOICE".equals(route)) {
            return "Generate e-Invoice [F8]";
        }
        if ("STAT_REPORT:EWAY_BILL".equals(route)) {
            return "Generate e-Way Bill [F8]";
        }
        if ("STAT_REPORT:TCS_27EQ".equals(route)) {
            return "Export Form 27EQ FVU [Alt+E]";
        }
        if (route.startsWith("STAT_REPORT:TDS_")) {
            return "Export Protean FVU 1.2 [Alt+E]";
        }
        if ("EXCEPTION:APPROVAL_QUEUE".equals(route)) {
            return "Approve Voucher [Ctrl+A]";
        }
        if ("AUDIT:GOV_INTEGRATIONS".equals(route)) {
            return "New Vault Profile [Alt+A]";
        }
        if ("BANKING:CHEQUE_PRINT".equals(route)) {
            return "Print CTS-2010 Cheque PDF [Ctrl+P]";
        }
        if ("BANKING:CHEQUE_REGISTER".equals(route)) {
            return "Create Cheque Book [Alt+Shift+N]";
        }
        if ("BANKING:DEPOSIT_SLIP".equals(route)) {
            return "Cash Denominations / Print Slip";
        }
        if ("BANKING:POST_DATED".equals(route)) {
            return "Regularize PDC [Alt+R]";
        }
        if ("BANKING:OCR_STAGING".equals(route)) {
            return "Stage OCR Document [Alt+A]";
        }
        if (route.startsWith("BANKING:")) {
            return "Auto-Match BRS [Alt+M]";
        }
        if ("EXCHANGE:LEGACY_1800".equals(route)) {
            return "Stage .1800 Snapshot [Alt+Shift+S]";
        }
        if ("EXCHANGE:SPREADSHEET".equals(route)) {
            return "Open 7-Step Spreadsheet Wizard [Alt+Shift+U]";
        }
        if ("EXCHANGE:EXCEPTIONS".equals(route)) {
            return "Resolve Import Exception [Alt+R]";
        }
        if ("EXCHANGE:SYNC_RULES".equals(route)) {
            return "Execute Branch Sync Rule";
        }
        if (route.startsWith("EXCHANGE:")) {
            return "XML / JSONEx / Excel Exchange [Alt+E/O]";
        }
        if ("EXTENSION:TDL_IMPORTER".equals(route)) {
            return "Analyze Static .tdl & Parity Matrix [Alt+Shift+T]";
        }
        if ("EXTENSION:ODBC".equals(route)) {
            return "Run Read-Only ODBC Projection";
        }
        if (route.startsWith("EXTENSION:")) {
            return "FEEL / DMN Sandbox & Package Workbench";
        }
        if ("ADMIN:PERIOD_LOCKS".equals(route)) {
            return "Lock / Reopen Fiscal Period [Alt+L]";
        }
        if ("ADMIN:SECURITY_KEYS".equals(route)) {
            return "Issue Scoped Service API Key [Alt+Shift+K]";
        }
        if ("ADMIN:CONSOLE".equals(route) || "AUDIT:SECURITY_ROLES".equals(route)) {
            return "Create Operator Principal [Alt+Shift+N]";
        }
        if ("DATA:BACKUP".equals(route)) {
            return "Create Company Backup [B]";
        }
        if ("DATA:RESTORE".equals(route)) {
            return "Restore Company Backup (Step-Up) [R]";
        }
        if ("DATA:SPLIT".equals(route)) {
            return "Split Financial Year (Step-Up) [S]";
        }
        if ("DATA:VERIFY".equals(route)) {
            return "Run Data Integrity Verification [V]";
        }
        if ("DATA:REPAIR".equals(route)) {
            return "Run Safe Data Repair [D]";
        }
        if ("AUDIT:EDIT_LOG".equals(route)) {
            return "Inspect MCA Edit Log Redline [Enter/Alt+Q]";
        }
        if (route.startsWith("AUDIT:")) {
            return "Verify MC-AUDIT-2 Hash Chain [F5]";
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

        if ("STAT_REPORT:GSTR_1".equals(currentRoute) || "STAT_REPORT:HSN_SUMMARY".equals(currentRoute)
            || "STAT_REPORT:GSTR_3B".equals(currentRoute) || "STAT_REPORT:GSTR_9".equals(currentRoute)
            || isTdsOrTcsRoute(currentRoute)) {
            triggerExportActiveStatutory();
        } else if ("STAT_REPORT:GST_UNCERTAIN".equals(currentRoute)) {
            triggerStatutoryResolveOrMatch();
        } else if ("STAT_REPORT:GSTR_2B".equals(currentRoute)) {
            triggerStatutoryImport();
        } else if ("STAT_REPORT:IMS".equals(currentRoute)) {
            triggerImsSetAction();
        } else if ("STAT_REPORT:EINVOICE".equals(currentRoute) || "STAT_REPORT:EWAY_BILL".equals(currentRoute)) {
            triggerNicGenerate();
        } else if ("AUDIT:EDIT_LOG".equals(currentRoute)) {
            if (!openEditLogForHighlightedRow()) {
                statusBannerLabel.setText("Highlight an entity in the MCA Edit Log Explorer first [Enter / Alt+Q]");
            }
        } else if ("AUDIT:HASH_CHAIN".equals(currentRoute) || "AUDIT:QUARANTINE".equals(currentRoute)) {
            loadAuditChainAndForensics(api, companyId, snap);
        } else if ("EXCEPTION:APPROVAL_QUEUE".equals(currentRoute)) {
            triggerApprovalAction(true);
        } else if ("AUDIT:GOV_INTEGRATIONS".equals(currentRoute)) {
            if (!coordinator.isSuperAdmin()) {
                applyBankingTable(BankingReportRenderer.renderSuperAdminDenied());
                return;
            }
            loadGovernmentVault(api, companyId, snap);
        } else if ("BANKING:CHEQUE_PRINT".equals(currentRoute)) {
            triggerChequePrintPdf();
        } else if ("BANKING:CHEQUE_REGISTER".equals(currentRoute)) {
            triggerCreateChequeBook();
        } else if ("BANKING:DEPOSIT_SLIP".equals(currentRoute)) {
            if ("CASH".equalsIgnoreCase(activeDepositSlipType())) {
                triggerCashDenominationModal();
            } else {
                loadDepositSlips(api, companyId, snap);
            }
        } else if ("BANKING:POST_DATED".equals(currentRoute)) {
            triggerPdcRegularize();
        } else if ("BANKING:OCR_STAGING".equals(currentRoute)) {
            triggerOcrStage();
        } else if (currentRoute.startsWith("BANKING:")) {
            triggerAutoMatchBrs();
        } else if ("EXCHANGE:LEGACY_1800".equals(currentRoute)) {
            triggerStageLegacy1800();
        } else if ("EXCHANGE:SPREADSHEET".equals(currentRoute)) {
            triggerOpenGuidedSpreadsheetWizard();
        } else if ("EXCHANGE:EXCEPTIONS".equals(currentRoute)) {
            triggerResolveHighlightedException();
        } else if ("EXCHANGE:SYNC_RULES".equals(currentRoute)) {
            triggerExecuteSelectedSyncRule();
        } else if (currentRoute.startsWith("EXCHANGE:")) {
            triggerOpenXmlJsonExModal();
        } else if ("EXTENSION:TDL_IMPORTER".equals(currentRoute)) {
            triggerAnalyzeTdl();
        } else if ("EXTENSION:ODBC".equals(currentRoute)) {
            triggerOdbcQueryModal();
        } else if (currentRoute.startsWith("EXTENSION:")) {
            triggerFeelDmnSandbox();
        } else if ("ADMIN:PERIOD_LOCKS".equals(currentRoute)) {
            triggerLockSelectedPeriod();
        } else if ("ADMIN:SECURITY_KEYS".equals(currentRoute)) {
            triggerIssueServiceKey();
        } else if (isAdminConsoleRoute(currentRoute)) {
            triggerCreatePrincipal();
        } else if ("DATA:BACKUP".equals(currentRoute)) {
            triggerCreateBackup();
        } else if ("DATA:RESTORE".equals(currentRoute)) {
            triggerRestoreBackup();
        } else if ("DATA:SPLIT".equals(currentRoute)) {
            triggerSplitFiscalYear();
        } else if ("DATA:VERIFY".equals(currentRoute)) {
            triggerRunDataVerification();
        } else if ("DATA:REPAIR".equals(currentRoute)) {
            triggerRunDataRepair();
        } else {
            loadRouteFromServerIfConnected(currentRoute, null);
        }
    }

    private boolean isCurrentRouteLoad(long loadSeq, String route) {
        return routeLoadSeq.get() == loadSeq && Objects.equals(this.currentRoute, route);
    }

    public void loadRouteFromServerIfConnected(String route, Runnable reloadTrialBalanceCallback) {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            return;
        }
        final long loadSeq = routeLoadSeq.incrementAndGet();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        LocalDate from = drillPeriodFrom != null ? drillPeriodFrom : coordinator.activePeriodFrom();
        LocalDate to = drillPeriodTo != null ? drillPeriodTo : coordinator.activePeriodTo();

        if ("REPORT:BALANCE_SHEET".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getBalanceSheet(
                    companyId, to, basisConfig.statementFormat(),
                    basisConfig.includeOptional(), basisConfig.includePostDated(), basisConfig.roundingScale()
                ),
                this::populateBalanceSheet,
                err -> statusBannerLabel.setText("Failed loading Balance Sheet: " + err.getMessage()),
                null
            );
            for (int i = 0; i < comparativeColumns.size(); i++) {
                fetchComparativeFinancialColumn(i, comparativeColumns.get(i));
            }
        } else if ("REPORT:PROFIT_AND_LOSS".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getProfitAndLoss(
                    companyId, from, to, basisConfig.statementFormat(),
                    basisConfig.includeOptional(), basisConfig.includePostDated(), basisConfig.roundingScale()
                ),
                this::populateProfitAndLoss,
                err -> statusBannerLabel.setText("Failed loading Profit & Loss: " + err.getMessage()),
                null
            );
            for (int i = 0; i < comparativeColumns.size(); i++) {
                fetchComparativeFinancialColumn(i, comparativeColumns.get(i));
            }
        } else if ("INV_BOOK:MOVEMENT_ANALYSIS".equals(route)) {
            String pivot = String.valueOf(movementPivotCombo.getSelectedItem());
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getMovementAnalysisTyped(
                    companyId, pivot, scopedStockItemId, scopedStockGroupId, null, from, to
                ),
                dto -> {
                    if (isCurrentRouteLoad(loadSeq, route)) {
                        applyRenderedTable(InventoryReportRenderer.renderMovementAnalysis(
                            dto, columnHeadersForRoute(route)
                        ));
                    }
                },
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
                dto -> {
                    if (isCurrentRouteLoad(loadSeq, route)) {
                        applyRenderedTable(InventoryReportRenderer.renderMovementAnalysis(
                            dto, columnHeadersForRoute("INV_BOOK:MOVEMENT_ANALYSIS")
                        ));
                    }
                },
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
                        if (!isCurrentRouteLoad(loadSeq, route)) {
                            return;
                        }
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
                dto -> {
                    if (isCurrentRouteLoad(loadSeq, route)) {
                        applyRenderedTable(InventoryReportRenderer.renderStockItemMonthly(dto));
                    }
                },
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
                    if (!isCurrentRouteLoad(loadSeq, route)) {
                        return;
                    }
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
                api.getRatioAnalysisTyped(
                    companyId, from, to,
                    basisConfig.includeOptional(), basisConfig.includePostDated(), basisConfig.roundingScale()
                ),
                this::populateRatioAnalysis,
                err -> statusBannerLabel.setText("Failed loading Ratio Analysis: " + err.getMessage()),
                null
            );
        } else if ("REPORT:CASH_FLOW".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getCashFlowTyped(
                    companyId, from, to,
                    basisConfig.includeOptional(), basisConfig.includePostDated(), basisConfig.roundingScale()
                ),
                this::populateCashFlow,
                err -> statusBannerLabel.setText("Failed loading Cash Flow: " + err.getMessage()),
                null
            );
        } else if ("REPORT:FUNDS_FLOW".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getFundsFlowTyped(
                    companyId, from, to,
                    basisConfig.includeOptional(), basisConfig.includePostDated(), basisConfig.roundingScale()
                ),
                this::populateFundsFlow,
                err -> statusBannerLabel.setText("Failed loading Funds Flow: " + err.getMessage()),
                null
            );
        } else if ("REPORT:SCHEDULE_III".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getScheduleIiiTyped(
                    companyId, to, from.minusDays(1), "DIVISION_I",
                    "UNITS".equalsIgnoreCase(basisConfig.roundingScale()) ? "ACTUAL" : basisConfig.roundingScale(),
                    basisConfig.includeOptional(), basisConfig.includePostDated()
                ),
                this::populateScheduleIii,
                err -> statusBannerLabel.setText("Failed loading Schedule III: " + err.getMessage()),
                null
            );
        } else if (route.startsWith("BOOK:")) {
            String bookType = route.substring("BOOK:".length());
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getAccountBookReport(
                    companyId, bookType, scopedAccountGroupId, scopedLedgerId, from, to,
                    financialColumnarMode, basisConfig.includeOptional(), basisConfig.includePostDated(),
                    basisConfig.roundingScale()
                ),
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
                api.getExceptionReport(companyId, excType, from, to, to),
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
        } else if ("STATEMENT:COST_CENTRES".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getCostCentresTyped(
                    companyId, activeCostCentreView, scopedCostCategoryId, scopedCostCentreId,
                    scopedLedgerId, scopedAccountGroupId, from, to,
                    basisConfig.includeOptional(), basisConfig.includePostDated(), basisConfig.roundingScale()
                ),
                this::populateCostCentres,
                err -> statusBannerLabel.setText("Failed loading Cost Centres: " + err.getMessage()),
                null
            );
        } else if (route.startsWith("STATEMENT:")) {
            String type = "STATEMENT:BILLS_PAYABLE".equals(route) ? "PAYABLES" : "RECEIVABLES";
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getAgeingTyped(
                    companyId, type, to, ageingConfig.ageingBy(), ageingConfig.buckets(),
                    scopedLedgerId, scopedAccountGroupId,
                    basisConfig.includeOptional(), basisConfig.includePostDated(), basisConfig.roundingScale()
                ),
                this::populateAgeing,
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
        } else if ("STAT_REPORT:GSTR_1".equals(route) || "STAT_REPORT:HSN_SUMMARY".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getGstr1ReportTyped(companyId, from, to, selectedGstRegistrationId()),
                dto -> {
                    this.lastGstr1Report = dto;
                    applyStatutoryTable(StatutoryReportRenderer.renderGstr1(dto, activeGstr1Section()));
                    statusBannerLabel.setText("Loaded " + route + " (" + visibleStatutoryRows.size() + " rows)");
                },
                err -> handleStatutoryLoadError("GSTR-1", route, err),
                null
            );
        } else if ("STAT_REPORT:GST_UNCERTAIN".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.listGstUncertainTransactionsTyped(companyId, from, to, selectedGstRegistrationId()),
                items -> {
                    this.lastGstUncertain = items == null ? List.of() : List.copyOf(items);
                    applyStatutoryTable(StatutoryReportRenderer.renderGstUncertain(lastGstUncertain, from, to));
                    statusBannerLabel.setText("Loaded GST Uncertain Transactions (" + lastGstUncertain.size() + " open)");
                },
                err -> handleStatutoryLoadError("GST Uncertain Transactions", route, err),
                null
            );
        } else if ("STAT_REPORT:GSTR_2B".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getGstr2bReconciliation(
                    companyId, selectedGstRegistrationId(), activeReturnPeriod(), activeGstr2bStatus(), activeGstr2bTolerance()
                ),
                recon -> {
                    this.lastGstr2bRecon = recon;
                    applyStatutoryTable(StatutoryReportRenderer.renderGstr2b(recon, activeGstr2bStatus()));
                    statusBannerLabel.setText("Loaded GSTR-2B Reconciliation (" + visibleStatutoryRows.size() + " rows)");
                },
                err -> handleStatutoryLoadError("GSTR-2B Reconciliation", route, err),
                null
            );
        } else if ("STAT_REPORT:IMS".equals(route)) {
            if ("BOOKS".equalsIgnoreCase(imsViewMode)) {
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard,
                    snap,
                    api.listImsBooksView(companyId, selectedGstRegistrationId(), activeReturnPeriod()),
                    rows -> {
                        this.lastImsBooksView = rows == null ? List.of() : List.copyOf(rows);
                        applyStatutoryTable(StatutoryReportRenderer.renderImsBooksView(lastImsBooksView));
                        statusBannerLabel.setText("Loaded IMS Books View (" + lastImsBooksView.size() + " rows)");
                    },
                    err -> handleStatutoryLoadError("IMS Books View", route, err),
                    null
                );
            } else {
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard,
                    snap,
                    api.listImsInvoicesTyped(
                        companyId, activeReturnPeriod(), selectedGstRegistrationId(), null, activeImsSection()
                    ),
                    rows -> {
                        this.lastImsInvoices = rows == null ? List.of() : List.copyOf(rows);
                        applyStatutoryTable(StatutoryReportRenderer.renderImsInvoices(
                            lastImsInvoices, imsViewMode, activeImsSection(), selectedRowKeys
                        ));
                        statusBannerLabel.setText("Loaded Rel 7.2 IMS Workbench (" + lastImsInvoices.size() + " invoices)");
                    },
                    err -> handleStatutoryLoadError("IMS Workbench", route, err),
                    null
                );
            }
        } else if ("STAT_REPORT:GSTR_3B".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getGstr3bReportTyped(companyId, from, to, activeReturnPeriod(), selectedGstRegistrationId()),
                dto -> {
                    this.lastGstr3bReport = dto;
                    applyStatutoryTable(StatutoryReportRenderer.renderGstr3b(dto));
                    statusBannerLabel.setText("Loaded Form GSTR-3B (" + visibleStatutoryRows.size() + " rows)");
                },
                err -> handleStatutoryLoadError("GSTR-3B", route, err),
                null
            );
        } else if ("STAT_REPORT:GSTR_9".equals(route)) {
            withFiscalYearIdResolved(api, companyId, snap, fyId -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getGstr9ReportTyped(companyId, fyId, selectedGstRegistrationId(), activeGstr9Sections()),
                dto -> {
                    this.lastGstr9Report = dto;
                    applyStatutoryTable(StatutoryReportRenderer.renderGstr9(dto, activeGstr9Sections()));
                    statusBannerLabel.setText("Loaded One-Click GSTR-9 (" + visibleStatutoryRows.size() + " rows)");
                },
                err -> handleStatutoryLoadError("GSTR-9", route, err),
                null
            ));
        } else if ("STAT_REPORT:EINVOICE".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.listEinvoiceRegister(companyId, from, to, null, selectedGstRegistrationId()),
                rows -> {
                    this.lastEinvoiceRows = rows == null ? List.of() : List.copyOf(rows);
                    applyStatutoryTable(StatutoryReportRenderer.renderEinvoiceRegister(lastEinvoiceRows, selectedRowKeys));
                    statusBannerLabel.setText("Loaded e-Invoice Register (" + lastEinvoiceRows.size() + " vouchers)");
                },
                err -> handleStatutoryLoadError("e-Invoice Register", route, err),
                null
            );
        } else if ("STAT_REPORT:EWAY_BILL".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.listEwayBillRegister(companyId, from, to, null, selectedGstRegistrationId()),
                rows -> {
                    this.lastEwayBillRows = rows == null ? List.of() : List.copyOf(rows);
                    applyStatutoryTable(StatutoryReportRenderer.renderEwayBillRegister(lastEwayBillRows, selectedRowKeys));
                    statusBannerLabel.setText("Loaded e-Way Bill Register (" + lastEwayBillRows.size() + " vouchers)");
                },
                err -> handleStatutoryLoadError("e-Way Bill Register", route, err),
                null
            );
        } else if ("STAT_REPORT:TDS_26Q".equals(route)) {
            withFiscalYearIdResolved(api, companyId, snap, fyId -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getForm26qTyped(companyId, fyId, selectedQuarter()),
                dto -> {
                    this.lastTdsFormReport = dto;
                    this.lastTdsDeductions = dto != null && dto.deductions() != null ? dto.deductions() : List.of();
                    this.lastTdsChallans = dto != null && dto.challans() != null ? dto.challans() : List.of();
                    applyStatutoryTable(StatutoryReportRenderer.renderTdsFormReport(
                        dto, route, null, null, selectedRowKeys
                    ));
                    statusBannerLabel.setText("Loaded TDS Form 26Q (" + selectedQuarter() + ")");
                },
                err -> handleStatutoryLoadError("TDS Form 26Q", route, err),
                null
            ));
        } else if ("STAT_REPORT:TCS_27EQ".equals(route)) {
            withFiscalYearIdResolved(api, companyId, snap, fyId -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getForm27eqTyped(companyId, fyId, selectedQuarter()),
                dto -> {
                    this.lastTdsFormReport = dto;
                    this.lastTdsDeductions = dto != null && dto.deductions() != null ? dto.deductions() : List.of();
                    this.lastTdsChallans = dto != null && dto.challans() != null ? dto.challans() : List.of();
                    applyStatutoryTable(StatutoryReportRenderer.renderTdsFormReport(
                        dto, route, null, null, selectedRowKeys
                    ));
                    statusBannerLabel.setText("Loaded TCS Form 27EQ (" + selectedQuarter() + ")");
                },
                err -> handleStatutoryLoadError("TCS Form 27EQ", route, err),
                null
            ));
        } else if ("STAT_REPORT:TDS_CHALLAN".equals(route)) {
            withFiscalYearIdResolved(api, companyId, snap, fyId -> {
                CompletableFuture<List<StatutoryDtos.TdsChallanDto>> chFuture =
                    api.listTdsChallans(companyId, fyId, selectedQuarter(), null);
                CompletableFuture<List<StatutoryDtos.TdsDeductionRowDto>> dedFuture =
                    api.listTdsDeductions(companyId, fyId, selectedQuarter(), null, null, false)
                        .exceptionally(ex -> List.of());
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard,
                    snap,
                    chFuture.thenCombine(dedFuture, Map::entry),
                    pair -> {
                        this.lastTdsChallans = pair.getKey() == null ? List.of() : List.copyOf(pair.getKey());
                        this.lastTdsDeductions = pair.getValue() == null ? List.of() : List.copyOf(pair.getValue());
                        applyStatutoryTable(StatutoryReportRenderer.renderTdsFormReport(
                            null, route, lastTdsDeductions, lastTdsChallans, selectedRowKeys
                        ));
                        statusBannerLabel.setText("Loaded TDS Challans ITNS 281 (" + lastTdsChallans.size() + " challan(s))");
                    },
                    err -> handleStatutoryLoadError("TDS Challans", route, err),
                    null
                );
            });
        } else if ("STAT_REPORT:TDS_OUTSTANDINGS".equals(route)) {
            withFiscalYearIdResolved(api, companyId, snap, fyId -> DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.listTdsDeductions(companyId, fyId, selectedQuarter(), null, "UNPAID", false),
                rows -> {
                    this.lastTdsDeductions = rows == null ? List.of() : List.copyOf(rows);
                    applyStatutoryTable(StatutoryReportRenderer.renderTdsFormReport(
                        null, route, lastTdsDeductions, List.of(), selectedRowKeys
                    ));
                    statusBannerLabel.setText("Loaded TDS Outstandings (" + lastTdsDeductions.size() + " unpaid)");
                },
                err -> handleStatutoryLoadError("TDS Outstandings", route, err),
                null
            ));
        } else if ("AUDIT:EDIT_LOG".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.exploreEditLog(
                    companyId,
                    selectedEditLogEntityType(),
                    selectedEditLogOperation(),
                    null,
                    from,
                    to,
                    editLogSearchText(),
                    null,
                    100
                ),
                resp -> {
                    this.lastEditLogExplorer = resp;
                    applyStatutoryTable(StatutoryReportRenderer.renderEditLogExplorer(resp));
                    statusBannerLabel.setText(
                        "Loaded 18-Entity MCA Edit Log Explorer (" + (resp != null ? resp.items().size() : 0) + " entities)"
                    );
                },
                err -> handleStatutoryLoadError("MCA Edit Log Explorer", route, err),
                null
            );
        } else if ("AUDIT:HASH_CHAIN".equals(route) || "AUDIT:QUARANTINE".equals(route)) {
            loadAuditChainAndForensics(api, companyId, snap);
        } else if ("AUDIT:GOV_INTEGRATIONS".equals(route)) {
            if (!coordinator.isSuperAdmin()) {
                applyBankingTable(BankingReportRenderer.renderSuperAdminDenied());
                return;
            }
            loadGovernmentVault(api, companyId, snap);
        } else if ("AUDIT:SECURITY_ROLES".equals(route) || isAdminConsoleRoute(route)) {
            loadAdminConsoleFromServer();
        } else if ("ADMIN:PERIOD_LOCKS".equals(route)) {
            loadPeriodLocksFromServer(api, companyId, snap);
        } else if (route.startsWith("DATA:")) {
            loadDataOpsRouteFromServer(route, api, companyId, snap);
        } else if (route.startsWith("AUDIT:")) {
            if (reloadTrialBalanceCallback != null) {
                reloadTrialBalanceCallback.run();
            }
        } else if ("BANKING:CHEQUE_REGISTER".equals(route)) {
            loadChequeRegisterAndBooks(api, companyId, from, to, snap);
        } else if ("BANKING:CHEQUE_PRINT".equals(route)) {
            loadChequePrintingQueue(api, companyId, from, to, snap);
        } else if ("BANKING:DEPOSIT_SLIP".equals(route)) {
            loadDepositSlips(api, companyId, snap);
        } else if ("BANKING:POST_DATED".equals(route)) {
            loadPostDatedSummary(api, companyId, from, to, snap);
        } else if ("BANKING:OCR_STAGING".equals(route)) {
            loadOcrStagingQueue(api, companyId, snap);
        } else if ("BANKING:BRS_SUMMARY".equals(route)) {
            loadAllBanksBrsOverview(api, companyId, to, snap, false);
        } else if ("BANKING:PAYROLL".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.listEmployees(companyId),
                node -> populateGenericReportJson(route, from + " .. " + to, node),
                err -> statusBannerLabel.setText("Failed loading Payroll: " + err.getMessage()),
                null
            );
        } else if (route.startsWith("BANKING:")) {
            loadBrsWorkbench(api, companyId, from, to, snap);
        } else if ("EXCHANGE:LEGACY_1800".equals(route)) {
            loadLegacy1800Workbench(api, companyId, snap);
        } else if ("EXCHANGE:SPREADSHEET".equals(route)) {
            loadSpreadsheetWorkbench(api, companyId, snap, false);
        } else if ("EXCHANGE:TEMPLATES".equals(route)) {
            loadSpreadsheetWorkbench(api, companyId, snap, true);
        } else if (route.startsWith("EXCHANGE:")) {
            loadExchangeExceptionsAndSync(route, api, companyId, snap);
        } else if (route.startsWith("EXTENSION:")) {
            loadExtensionTabFromServer();
        }
    }

    public void populateBalanceSheet(BalanceSheetReportDto bs) {
        if (bs == null) {
            return;
        }
        this.lastBalanceSheet = bs;
        applyFinancialTable(FinancialReportRenderer.renderBalanceSheet(
            bs, financialDetailedMode, basisConfig.statementFormat(),
            explodedRowKeys, comparativeColumns, comparativeBalanceSheets
        ));
    }

    public void populateProfitAndLoss(ProfitAndLossReportDto pnl) {
        if (pnl == null) {
            return;
        }
        this.lastProfitAndLoss = pnl;
        applyFinancialTable(FinancialReportRenderer.renderProfitAndLoss(
            pnl, financialDetailedMode, basisConfig.statementFormat(),
            basisConfig.showPercentages(), explodedRowKeys, comparativeColumns, comparativeProfitAndLosses
        ));
    }

    public void populateScheduleIii(FinancialReportDtos.ScheduleIiiReportDto report) {
        if (report == null) {
            return;
        }
        this.lastScheduleIii = report;
        applyFinancialTable(FinancialReportRenderer.renderScheduleIii(
            report, activeScheduleIiiSection, financialDetailedMode, explodedRowKeys
        ));
    }

    public void populateCashFlow(FinancialReportDtos.CashFlowReportDto report) {
        if (report == null) {
            return;
        }
        this.lastCashFlow = report;
        applyFinancialTable(FinancialReportRenderer.renderCashFlow(report, financialMonthlyMode));
    }

    public void populateFundsFlow(FinancialReportDtos.FundsFlowReportDto report) {
        if (report == null) {
            return;
        }
        this.lastFundsFlow = report;
        applyFinancialTable(FinancialReportRenderer.renderFundsFlow(report, financialMonthlyMode));
    }

    public void populateRatioAnalysis(FinancialReportDtos.RatioAnalysisReportDto report) {
        if (report == null) {
            return;
        }
        this.lastRatioAnalysis = report;
        applyFinancialTable(FinancialReportRenderer.renderRatioAnalysis(report));
    }

    public void populateAgeing(FinancialReportDtos.AgeingReportDto report) {
        if (report == null) {
            return;
        }
        this.lastAgeingReport = report;
        boolean customBuckets = "STATEMENT:AGEING".equals(currentRoute)
            || !AgeingBucketsDialog.DEFAULT_BUCKETS.equals(ageingConfig.buckets());
        applyFinancialTable(FinancialReportRenderer.renderAgeing(
            report, currentRoute, financialLedgerWiseMode, customBuckets
        ));
    }

    public void populateCostCentres(FinancialReportDtos.CostCentreReportDto report) {
        if (report == null) {
            return;
        }
        this.lastCostCentreReport = report;
        applyFinancialTable(FinancialReportRenderer.renderCostCentres(
            report, financialDetailedMode, explodedRowKeys
        ));
    }

    public void populateAccountBook(AccountBookReportDto book) {
        if (book == null) {
            return;
        }
        this.lastAccountBook = book;
        applyFinancialTable(FinancialReportRenderer.renderAccountBook(
            book, financialDetailedMode, financialMonthlyMode, financialColumnarMode, explodedRowKeys
        ));
    }

    public void populateExceptionReport(AccountBookReportDto.ExceptionReportDto exc) {
        populateExceptionReportForRoute(exc != null ? "EXCEPTION:" + exc.type() : "EXCEPTION:NEGATIVE_STOCK", exc);
    }

    public void populateExceptionReportForRoute(String route, AccountBookReportDto.ExceptionReportDto exc) {
        if (exc == null) {
            return;
        }
        this.lastExceptionReport = exc;
        String effectiveRoute = route != null ? route : "EXCEPTION:" + exc.type();
        applyFinancialTable(FinancialReportRenderer.renderExceptionReport(effectiveRoute, exc));
    }

    public void populateStatistics(AccountBookReportDto.StatisticsReportDto stats) {
        if (stats == null) {
            return;
        }
        this.lastStatistics = stats;
        applyFinancialTable(FinancialReportRenderer.renderStatistics(stats));
    }

    private void handleInventoryLoadError(String label, String route, Throwable err) {
        runOnEdtNow(() -> {
            tableModel.setColumnIdentifiers(columnHeadersForRoute(route));
            tableModel.setRowCount(0);
            summaryMetricsLabel.setText("No matching records");
            statusBannerLabel.setText("Failed loading " + label + ": " + (err != null ? err.getMessage() : "Unknown error"));
        });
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
        runOnEdtNow(() -> {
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
        runOnEdtNow(() -> {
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
                        v.path("operation").asString("ALTER"),
                        previousAmount,
                        currAmount,
                        cancelled ? "CANCELLED (Number Retained)" : v.path("narration").asString("Active")
                    });
                    previousAmount = currAmount;
                }
            }
            statusBannerLabel.setText("Loaded MCA Edit Log trajectory (" + tableModel.getRowCount() + " versions)");
        });
    }

    private void withFiscalYearIdResolved(
        DesktopApiClient api,
        UUID companyId,
        ContextEpochGuard.EpochSnapshot snap,
        Consumer<UUID> action
    ) {
        UUID existing = selectedFiscalYearId();
        if (existing != null) {
            action.accept(existing);
            return;
        }
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.listFiscalYearsTyped(companyId),
            years -> {
                setCachedFiscalYears(years);
                action.accept(selectedFiscalYearId());
            },
            err -> action.accept(null),
            null
        );
    }

    private void loadAuditChainAndForensics(
        DesktopApiClient api,
        UUID companyId,
        ContextEpochGuard.EpochSnapshot snap
    ) {
        CompletableFuture<StatutoryDtos.AuditChainVerifyDto> verifyFuture = api.verifyAuditHashChainTyped();
        CompletableFuture<Map.Entry<StatutoryDtos.AuditChainVerifyDto, StatutoryDtos.AuditForensicEventsResponseDto>>
            combined = verifyFuture.thenCompose(verify -> {
                Long aroundSeq = verify != null ? verify.failureSequenceNo() : null;
                return api.listForensicAuditEvents(companyId, null, null, null, aroundSeq, 100)
                    .exceptionally(ex -> null)
                    .thenApply(forensics -> Map.entry(verify, forensics));
            });
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            combined,
            pair -> {
                StatutoryDtos.AuditChainVerifyDto verify = pair.getKey();
                StatutoryDtos.AuditForensicEventsResponseDto forensics = pair.getValue();
                this.lastAuditVerify = verify;
                this.lastAuditForensics = forensics;
                applyStatutoryTable(StatutoryReportRenderer.renderAuditHashChainAndForensics(verify, forensics));
                if (verify != null) {
                    boolean brokenOrQuarantined = !verify.verified() || verify.quarantined();
                    setSystemQuarantined(brokenOrQuarantined);
                    if (onAuditChainVerified != null) {
                        onAuditChainVerified.accept(verify);
                    }
                    if (!verify.verified()) {
                        statusBannerLabel.setText(
                            "TAMPER ALERT: MC-AUDIT-2 Hash Chain BROKEN at seq #"
                                + (verify.failureSequenceNo() != null ? verify.failureSequenceNo() : "?")
                                + (verify.failureDetail() != null ? " — " + verify.failureDetail() : "")
                        );
                    } else if (verify.quarantined()) {
                        statusBannerLabel.setText(
                            "SYSTEM QUARANTINED (Read-Only Forensic Mode): "
                                + (verify.quarantineReason() != null ? verify.quarantineReason() : "Quarantine active")
                        );
                    } else {
                        statusBannerLabel.setText(
                            "MC-AUDIT-2 Cryptographic Hash Chain VERIFIED INTACT ("
                                + verify.checkedEventCount() + " events checked)"
                        );
                    }
                }
            },
            err -> handleStatutoryLoadError("MC-AUDIT-2 Hash Chain", currentRoute, err),
            null
        );
    }

    private void handleStatutoryLoadError(String label, String route, Throwable err) {
        runOnEdtNow(() -> {
            tableModel.setColumnIdentifiers(columnHeadersForRoute(route));
            tableModel.setRowCount(0);
            visibleStatutoryRows.clear();
            summaryMetricsLabel.setText("Error loading " + label);
            statusBannerLabel.setText("Failed loading " + label + ": " + formatProblemMessage(err));
        });
    }

    public void populateGenericReportJson(String route, String periodText, JsonNode node) {
        if (node == null) {
            return;
        }
        runOnEdtNow(() -> {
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
                String fallbackStatus = node.has("verified")
                    ? (node.path("verified").asBoolean(false) ? "VERIFIED INTACT" : "TAMPERED / BROKEN")
                    : "OK";
                tableModel.addRow(new Object[]{
                    route,
                    node.path("status").asString(fallbackStatus),
                    periodText,
                    node.path("totalDebit").asString(node.path("taxableValue").asString("0.00")),
                    node.path("totalCredit").asString(node.path("totalTax").asString("0.00")),
                    node.path("closingValue").asString(node.path("netAmount").asString("0.00"))
                });
            }
            statusBannerLabel.setText("Loaded " + route);
        });
    }

    private void seedOfflineDefaultsForRoute(String route) {
        runOnEdtNow(() -> {
            tableModel.setRowCount(0);
            if ("REPORT:BALANCE_SHEET".equals(route)) {
                tableModel.addRow(new Object[]{"Capital & Liabilities", "BS-LIAB", "2026-09-01", "183099.00", "0.00", "183099.00"});
                tableModel.addRow(new Object[]{"Current & Fixed Assets", "BS-ASSET", "2026-09-01", "0.00", "183099.00", "183099.00"});
            } else if ("REPORT:PROFIT_AND_LOSS".equals(route)) {
                tableModel.addRow(new Object[]{"Sales Accounts", "PNL-SALES", "2026-04-01 .. 2026-09-01", "0.00", "199900.35", "199900.35"});
                tableModel.addRow(new Object[]{"Purchase Accounts", "PNL-PURCH", "2026-04-01 .. 2026-09-01", "119744.65", "0.00", "119744.65"});
                tableModel.addRow(new Object[]{"Net Profit", "PNL-NET", "2026-04-01 .. 2026-09-01", "0.00", "80155.41", "80155.41"});
            } else if (!isStatutoryOrAuditRoute(route) && !isBankingOrVaultRoute(route)) {
                tableModel.addRow(new Object[]{route, "READY", "2026-04-01 .. 2027-03-31", "0.00", "0.00", "0.00"});
            }
        });
    }

    // =========================================================================
    // Wave 7 Banking, Auto-BRS, Cheques, Deposit Slips, PDC, OCR & SUPER_ADMIN Vault
    // =========================================================================

    public UUID selectedBankLedgerId() {
        return selectedBankLedgerId;
    }

    public String selectedBankLedgerName() {
        if (selectedBankLedgerId != null) {
            for (BankingDtos.BankLedgerBrsOverviewDto ov : cachedBankOverviews) {
                if (selectedBankLedgerId.equals(ov.bankLedgerId())) {
                    return ov.bankLedgerName();
                }
            }
            for (LedgerDto l : cachedBankLedgers) {
                if (selectedBankLedgerId.equals(l.id())) {
                    return l.name();
                }
            }
        }
        return "Bank Account";
    }

    public void setSelectedBankLedgerId(UUID bankLedgerId) {
        this.selectedBankLedgerId = bankLedgerId;
        rebuildBankLedgerCombo();
    }

    public List<LedgerDto> cachedBankLedgers() {
        return List.copyOf(cachedBankLedgers);
    }

    public List<LedgerDto> cachedAllCompanyLedgers() {
        return List.copyOf(cachedAllCompanyLedgers);
    }

    public JComboBox<String> bankingLedgerCombo() {
        return bankingLedgerCombo;
    }

    public JComboBox<String> brsBucketCombo() {
        return brsBucketCombo;
    }

    public JComboBox<String> chequeBucketCombo() {
        return chequeBucketCombo;
    }

    public JTextField chequeSearchField() {
        return chequeSearchField;
    }

    public JComboBox<String> depositSlipTypeCombo() {
        return depositSlipTypeCombo;
    }

    public JComboBox<String> pdcStatusCombo() {
        return pdcStatusCombo;
    }

    public JComboBox<String> vaultTabCombo() {
        return vaultTabCombo;
    }

    public JLabel stepUpCountdownLabel() {
        return stepUpCountdownLabel;
    }

    public String activeBrsBucket() {
        Object sel = brsBucketCombo.getSelectedItem();
        return sel == null ? "ALL_BOOKS" : String.valueOf(sel);
    }

    public void setActiveBrsBucket(String bucket) {
        syncingBankingPickers = true;
        try {
            brsBucketCombo.setSelectedItem(bucket == null ? "ALL_BOOKS" : bucket.toUpperCase(Locale.ROOT));
        } finally {
            syncingBankingPickers = false;
        }
        if ("BANKING:BRS".equals(currentRoute) && lastBrsSummary != null) {
            applyBankingTable(BankingReportRenderer.renderBrsDetail(
                lastBrsSummary, lastBrsPotentialMatches, activeBrsBucket(), selectedRowKeys
            ));
        }
    }

    public String activeDepositSlipType() {
        Object sel = depositSlipTypeCombo.getSelectedItem();
        return sel == null ? "CHEQUE" : String.valueOf(sel);
    }

    public void setDepositSlipType(String type) {
        String normalized = "CASH".equalsIgnoreCase(type) ? "CASH" : "CHEQUE";
        syncingBankingPickers = true;
        try {
            depositSlipTypeCombo.setSelectedItem(normalized);
        } finally {
            syncingBankingPickers = false;
        }
        if ("BANKING:DEPOSIT_SLIP".equals(currentRoute)) {
            loadRouteFromServerIfConnected(currentRoute, null);
        }
    }

    public String activeVaultTab() {
        Object sel = vaultTabCombo.getSelectedItem();
        return sel == null ? "PROFILES" : String.valueOf(sel);
    }

    public void setActiveVaultTab(String tab) {
        String normalized = tab == null || tab.isBlank() ? "PROFILES" : tab.trim().toUpperCase(Locale.ROOT);
        syncingBankingPickers = true;
        try {
            vaultTabCombo.setSelectedItem(normalized);
        } finally {
            syncingBankingPickers = false;
        }
        if ("AUDIT:GOV_INTEGRATIONS".equals(currentRoute)) {
            onVaultTabChanged();
        }
    }

    public CompanyF12ConfigDto.BankingBrsF12ConfigDto brsF12Config() {
        return brsF12Config;
    }

    public void setBrsF12Config(CompanyF12ConfigDto.BankingBrsF12ConfigDto cfg) {
        this.brsF12Config = cfg == null ? CompanyF12ConfigDto.BankingBrsF12ConfigDto.defaults() : cfg;
    }

    public BankingDtos.ChequePrintConfigDto lastChequePrintConfig() {
        return lastChequePrintConfig;
    }

    public List<BankingDtos.ChequePendingPrintDto> lastPendingPrintCheques() {
        return List.copyOf(lastPendingPrintCheques);
    }

    public List<GovernmentVaultDtos.AdmittedProviderSchemaDto> cachedVaultProviders() {
        return lastVaultInventory != null ? lastVaultInventory.providers() : List.of();
    }

    public List<GovernmentVaultDtos.GovernmentIntegrationProfileDto> lastVaultProfiles() {
        return List.copyOf(lastVaultProfiles);
    }

    public GovernmentVaultDtos.OutboundConnectorStatusResponse lastSpiStatus() {
        return lastSpiStatus;
    }

    public List<BankingReportRenderer.BankingRow> visibleBankingRows() {
        return List.copyOf(visibleBankingRows);
    }

    public Optional<BankingReportRenderer.BankingRow> highlightedBankingRow() {
        int row = reportTable.getSelectedRow();
        if (row >= 0 && row < visibleBankingRows.size()) {
            return Optional.of(visibleBankingRows.get(row));
        }
        for (BankingReportRenderer.BankingRow r : visibleBankingRows) {
            if (r.kind() == BankingReportRenderer.RowKind.DATA) {
                return Optional.of(r);
            }
        }
        return Optional.empty();
    }

    public List<BankingDtos.BrsStatementLineDto> selectedOrHighlightedBankStatementLines() {
        List<BankingDtos.BrsStatementLineDto> lines = new ArrayList<>();
        for (BankingReportRenderer.BankingRow r : visibleBankingRows) {
            if (r.statementLineRef() != null && selectedRowKeys.contains(r.rowKey())) {
                lines.add(r.statementLineRef());
            }
        }
        if (lines.isEmpty()) {
            highlightedBankingRow()
                .map(BankingReportRenderer.BankingRow::statementLineRef)
                .ifPresent(lines::add);
        }
        return lines;
    }

    public List<UUID> selectedOrHighlightedBankingJournalIds() {
        List<UUID> ids = new ArrayList<>();
        for (BankingReportRenderer.BankingRow r : visibleBankingRows) {
            if (r.journalId() != null && selectedRowKeys.contains(r.rowKey())) {
                ids.add(r.journalId());
            }
        }
        if (ids.isEmpty()) {
            highlightedBankingRow()
                .map(BankingReportRenderer.BankingRow::journalId)
                .ifPresent(ids::add);
        }
        return ids;
    }

    public List<UUID> selectedOrHighlightedChequeLeafIds() {
        List<UUID> ids = new ArrayList<>();
        for (BankingReportRenderer.BankingRow r : visibleBankingRows) {
            if (r.chequeLeafId() != null && selectedRowKeys.contains(r.rowKey())) {
                ids.add(r.chequeLeafId());
            }
        }
        if (ids.isEmpty()) {
            highlightedBankingRow()
                .map(BankingReportRenderer.BankingRow::chequeLeafId)
                .ifPresent(ids::add);
        }
        return ids;
    }

    public Optional<GovernmentVaultDtos.GovernmentIntegrationProfileDto> highlightedVaultProfile() {
        int row = reportTable.getSelectedRow();
        if (row >= 0 && row < visibleBankingRows.size() && visibleBankingRows.get(row).govProfileRef() != null) {
            return Optional.of(visibleBankingRows.get(row).govProfileRef());
        }
        if (!lastVaultProfiles.isEmpty()) {
            return Optional.of(lastVaultProfiles.get(0));
        }
        return Optional.empty();
    }

    public void updateActiveStepUpExpiry(OffsetDateTime expiresAt) {
        this.activeStepUpExpiresAt = expiresAt;
        refreshStepUpCountdownDisplay();
        if (expiresAt != null && !stepUpCountdownTimer.isRunning()) {
            stepUpCountdownTimer.start();
        } else if (expiresAt == null && stepUpCountdownTimer.isRunning()) {
            stepUpCountdownTimer.stop();
        }
    }

    public String currentStepUpCountdownText() {
        if (activeStepUpExpiresAt == null) {
            return "Step-Up: Not Verified";
        }
        long secs = Duration.between(OffsetDateTime.now(), activeStepUpExpiresAt).getSeconds();
        if (secs <= 0L) {
            return "Step-Up Expired — Re-Verify Required";
        }
        long mins = secs / 60L;
        long rem = secs % 60L;
        return String.format("Step-Up Verified: %02d:%02d", mins, rem);
    }

    private void refreshStepUpCountdownDisplay() {
        String text = currentStepUpCountdownText();
        stepUpCountdownLabel.setText(text);
        if (activeStepUpExpiresAt == null) {
            stepUpCountdownLabel.setForeground(BrandSwingTheme.FOLD);
        } else {
            long secs = Duration.between(OffsetDateTime.now(), activeStepUpExpiresAt).getSeconds();
            if (secs <= 0L) {
                stepUpCountdownLabel.setForeground(BrandSwingTheme.ERROR);
                stepUpCountdownTimer.stop();
            } else if (secs < 60L) {
                stepUpCountdownLabel.setForeground(BrandSwingTheme.ERROR);
            } else {
                stepUpCountdownLabel.setForeground(BrandSwingTheme.FOLD);
            }
        }
    }

    public void cycleSelectedBankLedger() {
        if (bankingLedgerCombo.getItemCount() <= 1) {
            return;
        }
        int next = bankingLedgerCombo.getSelectedIndex() + 1;
        if (next >= bankingLedgerCombo.getItemCount()) {
            next = 1;
        }
        bankingLedgerCombo.setSelectedIndex(next);
    }

    private UUID resolveBankLedgerIdAtComboIndex(int idx) {
        if (idx <= 0) {
            return null;
        }
        int pos = idx - 1;
        if (pos < cachedBankOverviews.size()) {
            return cachedBankOverviews.get(pos).bankLedgerId();
        }
        if (pos < cachedBankLedgers.size()) {
            return cachedBankLedgers.get(pos).id();
        }
        return null;
    }

    private void rebuildBankLedgerCombo() {
        syncingBankingPickers = true;
        try {
            bankingLedgerCombo.removeAllItems();
            bankingLedgerCombo.addItem("-- All / Select Bank Ledger [F4] --");
            int targetIdx = 0;
            if (!cachedBankOverviews.isEmpty()) {
                for (int i = 0; i < cachedBankOverviews.size(); i++) {
                    BankingDtos.BankLedgerBrsOverviewDto ov = cachedBankOverviews.get(i);
                    bankingLedgerCombo.addItem(ov.bankLedgerName());
                    if (selectedBankLedgerId != null && selectedBankLedgerId.equals(ov.bankLedgerId())) {
                        targetIdx = i + 1;
                    }
                }
            } else {
                for (int i = 0; i < cachedBankLedgers.size(); i++) {
                    LedgerDto l = cachedBankLedgers.get(i);
                    bankingLedgerCombo.addItem(l.name());
                    if (selectedBankLedgerId != null && selectedBankLedgerId.equals(l.id())) {
                        targetIdx = i + 1;
                    }
                }
            }
            if (targetIdx == 0 && bankingLedgerCombo.getItemCount() > 1) {
                targetIdx = 1;
                this.selectedBankLedgerId = resolveBankLedgerIdAtComboIndex(1);
            }
            bankingLedgerCombo.setSelectedIndex(targetIdx);
        } finally {
            syncingBankingPickers = false;
        }
    }

    private void ensureBankingMastersCachedForRoute() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        if (cachedAllCompanyLedgers.isEmpty()) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, api.listLedgers(companyId, null, null, 200),
                page -> {
                    if (page != null && page.items() != null) {
                        cachedAllCompanyLedgers.clear();
                        cachedAllCompanyLedgers.addAll(page.items());
                        cachedBankLedgers.clear();
                        for (LedgerDto l : page.items()) {
                            String g = l.groupName() == null ? "" : l.groupName().toLowerCase(Locale.ROOT);
                            if (g.contains("bank")) {
                                cachedBankLedgers.add(l);
                            }
                        }
                        if (selectedBankLedgerId == null && !cachedBankLedgers.isEmpty()) {
                            selectedBankLedgerId = cachedBankLedgers.get(0).id();
                        }
                        rebuildBankLedgerCombo();
                    }
                },
                err -> { },
                null
            );
        }
    }

    private void updateBankingVaultToolbarVisibility() {
        boolean visible = isBankingOrVaultRoute(currentRoute);
        bankingVaultToolbar.setVisible(visible);
        if (!visible) {
            return;
        }
        boolean isBrs = "BANKING:BRS".equals(currentRoute) || "BANKING:BRS_SUMMARY".equals(currentRoute);
        boolean isChqReg = "BANKING:CHEQUE_REGISTER".equals(currentRoute);
        boolean isChqPrint = "BANKING:CHEQUE_PRINT".equals(currentRoute);
        boolean isDeposit = "BANKING:DEPOSIT_SLIP".equals(currentRoute);
        boolean isPdc = "BANKING:POST_DATED".equals(currentRoute);
        boolean isOcr = "BANKING:OCR_STAGING".equals(currentRoute);
        boolean isVault = "AUDIT:GOV_INTEGRATIONS".equals(currentRoute);

        bankingLedgerCombo.setVisible(isBrs || isChqReg || isChqPrint || isDeposit || isPdc);
        brsBucketCombo.setVisible("BANKING:BRS".equals(currentRoute));
        chequeBucketCombo.setVisible(isChqReg);
        chequeSearchField.setVisible(isChqReg);
        depositSlipTypeCombo.setVisible(isDeposit);
        pdcStatusCombo.setVisible(isPdc);
        vaultTabCombo.setVisible(isVault);
        stepUpCountdownLabel.setVisible(isVault);

        bnkImportStmtBtn.setVisible("BANKING:BRS".equals(currentRoute));
        bnkAutoMatchBtn.setVisible("BANKING:BRS".equals(currentRoute));
        bnkBrsConfigBtn.setVisible("BANKING:BRS".equals(currentRoute));
        bnkManualRecBtn.setVisible("BANKING:BRS".equals(currentRoute));
        bnkAcceptMatchBtn.setVisible("BANKING:BRS".equals(currentRoute));
        bnkRejectMatchBtn.setVisible("BANKING:BRS".equals(currentRoute));
        bnkUnmatchBtn.setVisible("BANKING:BRS".equals(currentRoute));
        bnkCreateVchBtn.setVisible("BANKING:BRS".equals(currentRoute));

        bnkCreateChqBookBtn.setVisible(isChqReg);
        bnkChqCancelBtn.setVisible(isChqReg);
        bnkChqBlankBtn.setVisible(isChqReg);
        bnkChqPrintCfgBtn.setVisible(isChqPrint || isChqReg);
        bnkChqPrintPdfBtn.setVisible(isChqPrint);
        bnkCashDenomBtn.setVisible(isDeposit);
        bnkPdcRegularizeBtn.setVisible(isPdc);
        bnkOcrStageBtn.setVisible(isOcr);
        bnkOcrReviewBtn.setVisible(isOcr);
        bnkOcrRejectBtn.setVisible(isOcr);

        DesktopSessionCoordinator coord = coordinatorSupplier.get();
        boolean sa = isVault && coord != null && coord.isSuperAdmin();
        vaultCreateProfileBtn.setVisible(sa);
        vaultStageCredBtn.setVisible(sa);
        vaultRotateCredBtn.setVisible(sa);
        vaultValidateBtn.setVisible(sa);
        vaultActivateBtn.setVisible(sa);
        vaultDisableBtn.setVisible(sa);
        vaultPullStmtBtn.setVisible(sa);
        vaultStagePayoutBtn.setVisible(sa);
    }

    private void loadAllBanksBrsOverview(
        DesktopApiClient api,
        UUID companyId,
        LocalDate asOfDate,
        ContextEpochGuard.EpochSnapshot snap,
        boolean thenLoadDetail
    ) {
        long loadSeq = bankingRouteLoadSeq.incrementAndGet();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.listAllBanksBrsSummary(companyId, asOfDate),
            list -> {
                if (loadSeq != bankingRouteLoadSeq.get()) {
                    return;
                }
                cachedBankOverviews.clear();
                if (list != null) {
                    cachedBankOverviews.addAll(list);
                }
                if (selectedBankLedgerId == null && !cachedBankOverviews.isEmpty()) {
                    selectedBankLedgerId = cachedBankOverviews.get(0).bankLedgerId();
                }
                rebuildBankLedgerCombo();
                if (thenLoadDetail && selectedBankLedgerId != null) {
                    DesktopSessionCoordinator coord = coordinatorSupplier.get();
                    LocalDate from = drillPeriodFrom != null
                        ? drillPeriodFrom : (coord != null ? coord.activePeriodFrom() : asOfDate);
                    LocalDate to = drillPeriodTo != null
                        ? drillPeriodTo : (coord != null ? coord.activePeriodTo() : asOfDate);
                    loadBrsDetailForBankWithSeq(api, companyId, selectedBankLedgerId, from, to, snap, loadSeq);
                } else {
                    applyBankingTable(BankingReportRenderer.renderBrsOverview(cachedBankOverviews));
                }
            },
            err -> {
                if (loadSeq != bankingRouteLoadSeq.get()) {
                    return;
                }
                if (thenLoadDetail && selectedBankLedgerId != null) {
                    DesktopSessionCoordinator coord = coordinatorSupplier.get();
                    LocalDate from = drillPeriodFrom != null
                        ? drillPeriodFrom : (coord != null ? coord.activePeriodFrom() : asOfDate);
                    LocalDate to = drillPeriodTo != null
                        ? drillPeriodTo : (coord != null ? coord.activePeriodTo() : asOfDate);
                    loadBrsDetailForBankWithSeq(api, companyId, selectedBankLedgerId, from, to, snap, loadSeq);
                } else {
                    statusBannerLabel.setText("Failed loading BRS summary: " + err.getMessage());
                }
            },
            null
        );
    }

    private void loadBrsWorkbench(
        DesktopApiClient api,
        UUID companyId,
        LocalDate from,
        LocalDate to,
        ContextEpochGuard.EpochSnapshot snap
    ) {
        if (selectedBankLedgerId == null) {
            loadAllBanksBrsOverview(api, companyId, to, snap, true);
        } else {
            loadBrsDetailForBank(api, companyId, selectedBankLedgerId, from, to, snap);
        }
    }

    private void loadBrsDetailForBank(
        DesktopApiClient api,
        UUID companyId,
        UUID bankLedgerId,
        LocalDate from,
        LocalDate to,
        ContextEpochGuard.EpochSnapshot snap
    ) {
        loadBrsDetailForBankWithSeq(
            api, companyId, bankLedgerId, from, to, snap, bankingRouteLoadSeq.incrementAndGet()
        );
    }

    private void loadBrsDetailForBankWithSeq(
        DesktopApiClient api,
        UUID companyId,
        UUID bankLedgerId,
        LocalDate from,
        LocalDate to,
        ContextEpochGuard.EpochSnapshot snap,
        long loadSeq
    ) {
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.getBrsSummaryTyped(
                companyId, bankLedgerId, to, from, to,
                brsF12Config.includeReconciled(),
                brsF12Config.showRemarks(),
                brsF12Config.showFavouringName()
            ),
            summary -> {
                if (loadSeq != bankingRouteLoadSeq.get() || !currentRoute.startsWith("BANKING:")) {
                    return;
                }
                this.lastBrsSummary = summary;
                applyBankingTable(BankingReportRenderer.renderBrsDetail(
                    lastBrsSummary, lastBrsPotentialMatches, activeBrsBucket(), selectedRowKeys
                ));
                DesktopApiClient.deliverOnEdtIfCurrent(
                    epochGuard,
                    snap,
                    api.getBrsPotentialMatches(companyId, bankLedgerId, to),
                    pot -> {
                        if (loadSeq != bankingRouteLoadSeq.get() || !currentRoute.startsWith("BANKING:")) {
                            return;
                        }
                        this.lastBrsPotentialMatches = pot;
                        applyBankingTable(BankingReportRenderer.renderBrsDetail(
                            lastBrsSummary, lastBrsPotentialMatches, activeBrsBucket(), selectedRowKeys
                        ));
                    },
                    err -> { },
                    null
                );
            },
            err -> statusBannerLabel.setText("Failed loading BRS: " + err.getMessage()),
            null
        );
    }

    private void loadChequeRegisterAndBooks(
        DesktopApiClient api,
        UUID companyId,
        LocalDate from,
        LocalDate to,
        ContextEpochGuard.EpochSnapshot snap
    ) {
        long loadSeq = bankingRouteLoadSeq.incrementAndGet();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.listChequeBooksTyped(companyId),
            books -> {
                if (loadSeq != bankingRouteLoadSeq.get() || !"BANKING:CHEQUE_REGISTER".equals(currentRoute)) {
                    return;
                }
                this.lastChequeBooks = books == null ? List.of() : List.copyOf(books);
                if (lastChequeRegister == null) {
                    applyBankingTable(BankingReportRenderer.renderChequeRegister(
                        null, lastChequeBooks, String.valueOf(chequeBucketCombo.getSelectedItem())
                    ));
                }
            },
            err -> { },
            null
        );
        String bucket = String.valueOf(chequeBucketCombo.getSelectedItem());
        String search = chequeSearchField.getText() == null ? null : chequeSearchField.getText().trim();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.getChequeRegister(
                companyId, selectedBankLedgerId, null, bucket, search,
                null, null, null, null, from, to
            ),
            reg -> {
                if (loadSeq != bankingRouteLoadSeq.get() || !"BANKING:CHEQUE_REGISTER".equals(currentRoute)) {
                    return;
                }
                this.lastChequeRegister = reg;
                applyBankingTable(BankingReportRenderer.renderChequeRegister(reg, lastChequeBooks, bucket));
            },
            err -> statusBannerLabel.setText("Failed loading Cheque Register: " + err.getMessage()),
            null
        );
    }

    private void loadChequePrintingQueue(
        DesktopApiClient api,
        UUID companyId,
        LocalDate from,
        LocalDate to,
        ContextEpochGuard.EpochSnapshot snap
    ) {
        long loadSeq = bankingRouteLoadSeq.incrementAndGet();
        if (selectedBankLedgerId != null) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard,
                snap,
                api.getChequePrintConfig(companyId, selectedBankLedgerId),
                cfg -> {
                    if (loadSeq != bankingRouteLoadSeq.get() || !"BANKING:CHEQUE_PRINT".equals(currentRoute)) {
                        return;
                    }
                    this.lastChequePrintConfig = cfg;
                    applyBankingTable(BankingReportRenderer.renderChequePendingPrint(
                        lastPendingPrintCheques, lastChequePrintConfig, selectedRowKeys
                    ));
                },
                err -> { },
                null
            );
        }
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.listPendingPrintCheques(companyId, selectedBankLedgerId, "ALL", from, to),
            list -> {
                if (loadSeq != bankingRouteLoadSeq.get() || !"BANKING:CHEQUE_PRINT".equals(currentRoute)) {
                    return;
                }
                this.lastPendingPrintCheques = list == null ? List.of() : List.copyOf(list);
                applyBankingTable(BankingReportRenderer.renderChequePendingPrint(
                    lastPendingPrintCheques, lastChequePrintConfig, selectedRowKeys
                ));
            },
            err -> statusBannerLabel.setText("Failed loading Pending Cheque Print Queue: " + err.getMessage()),
            null
        );
    }

    private void loadDepositSlips(
        DesktopApiClient api,
        UUID companyId,
        ContextEpochGuard.EpochSnapshot snap
    ) {
        long loadSeq = bankingRouteLoadSeq.incrementAndGet();
        DesktopSessionCoordinator coord = coordinatorSupplier.get();
        LocalDate from = drillPeriodFrom != null ? drillPeriodFrom : (coord != null ? coord.activePeriodFrom() : null);
        LocalDate to = drillPeriodTo != null ? drillPeriodTo : (coord != null ? coord.activePeriodTo() : null);
        String type = activeDepositSlipType();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.listDepositSlips(companyId, type, selectedBankLedgerId, from, to),
            slips -> {
                if (loadSeq != bankingRouteLoadSeq.get() || !"BANKING:DEPOSIT_SLIP".equals(currentRoute)) {
                    return;
                }
                this.lastDepositSlips = slips;
                applyBankingTable(BankingReportRenderer.renderDepositSlips(slips, selectedRowKeys));
            },
            err -> statusBannerLabel.setText("Failed loading Deposit Slips: " + err.getMessage()),
            null
        );
    }

    private void loadPostDatedSummary(
        DesktopApiClient api,
        UUID companyId,
        LocalDate from,
        LocalDate to,
        ContextEpochGuard.EpochSnapshot snap
    ) {
        long loadSeq = bankingRouteLoadSeq.incrementAndGet();
        String status = String.valueOf(pdcStatusCombo.getSelectedItem());
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.getPostDatedSummary(companyId, selectedBankLedgerId, from, to, to, status),
            pdc -> {
                if (loadSeq != bankingRouteLoadSeq.get() || !"BANKING:POST_DATED".equals(currentRoute)) {
                    return;
                }
                this.lastPostDatedSummary = pdc;
                applyBankingTable(BankingReportRenderer.renderPostDatedSummary(pdc));
            },
            err -> statusBannerLabel.setText("Failed loading Post-Dated Summary: " + err.getMessage()),
            null
        );
    }

    private void loadOcrStagingQueue(
        DesktopApiClient api,
        UUID companyId,
        ContextEpochGuard.EpochSnapshot snap
    ) {
        long loadSeq = bankingRouteLoadSeq.incrementAndGet();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            api.listOcrDocumentsTyped(companyId),
            docs -> {
                if (loadSeq != bankingRouteLoadSeq.get() || !"BANKING:OCR_STAGING".equals(currentRoute)) {
                    return;
                }
                this.lastOcrDocuments = docs == null ? List.of() : List.copyOf(docs);
                applyBankingTable(BankingReportRenderer.renderOcrStagingQueue(lastOcrDocuments));
            },
            err -> statusBannerLabel.setText("Failed loading OCR Staging Queue: " + err.getMessage()),
            null
        );
    }

    private void loadGovernmentVault(
        DesktopApiClient api,
        UUID companyId,
        ContextEpochGuard.EpochSnapshot snap
    ) {
        DesktopSessionCoordinator coord = coordinatorSupplier.get();
        if (coord == null || !coord.isSuperAdmin()) {
            applyBankingTable(BankingReportRenderer.renderSuperAdminDenied());
            return;
        }
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap, api.getOutboundConnectorsStatus(),
            spi -> {
                this.lastSpiStatus = spi;
                rerenderCachedBankingView();
            },
            err -> { },
            null
        );
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap, api.getGovernmentInterfaceInventoryTyped(),
            inv -> {
                this.lastVaultInventory = inv;
                rerenderCachedBankingView();
            },
            err -> statusBannerLabel.setText("Failed loading Gov Inventory: " + err.getMessage()),
            null
        );
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap, api.listGovernmentIntegrationProfilesTyped(),
            profiles -> {
                this.lastVaultProfiles = profiles == null ? List.of() : List.copyOf(profiles);
                rerenderCachedBankingView();
            },
            err -> statusBannerLabel.setText("Failed loading Vault Profiles: " + err.getMessage()),
            null
        );
    }

    private void onVaultTabChanged() {
        DesktopSessionCoordinator coord = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coord == null || !coord.isSuperAdmin()) {
            applyBankingTable(BankingReportRenderer.renderSuperAdminDenied());
            return;
        }
        String tab = activeVaultTab();
        if ("AUDIT".equals(tab) && highlightedVaultProfile().isPresent()) {
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            UUID profileId = highlightedVaultProfile().get().id();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, coord.apiClient().getGovernmentProfileAudit(profileId, 50),
                entries -> {
                    this.lastVaultAudit = entries == null ? List.of() : List.copyOf(entries);
                    rerenderCachedBankingView();
                },
                err -> statusBannerLabel.setText("Audit load error: " + err.getMessage()),
                null
            );
            return;
        }
        if ("CONNECTED_STAGING".equals(tab) && companyId != null && highlightedVaultProfile().isPresent()) {
            ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
            UUID profileId = highlightedVaultProfile().get().id();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap, coord.apiClient().listConnectedBankStaging(companyId, profileId),
                items -> {
                    this.lastConnectedBankStaging = items == null ? List.of() : List.copyOf(items);
                    rerenderCachedBankingView();
                },
                err -> statusBannerLabel.setText("Connected staging load error: " + err.getMessage()),
                null
            );
            return;
        }
        rerenderCachedBankingView();
    }

    public void triggerBankStatementImport() {
        if (onRequestBankStatementImportModal != null) {
            onRequestBankStatementImportModal.run();
        }
    }

    public void triggerBrsConfigure() {
        if (onRequestBrsConfigureModal != null) {
            onRequestBrsConfigureModal.run();
        }
    }

    public void triggerAutoMatchBrs() {
        DesktopSessionCoordinator coord = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coord == null || companyId == null) {
            return;
        }
        UUID bankId = selectedBankLedgerId;
        if (bankId == null && !cachedBankOverviews.isEmpty()) {
            bankId = cachedBankOverviews.get(0).bankLedgerId();
        }
        if (bankId == null && !cachedBankLedgers.isEmpty()) {
            bankId = cachedBankLedgers.get(0).id();
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        BankingDtos.AutoMatchBrsRequest req = new BankingDtos.AutoMatchBrsRequest(
            bankId,
            null,
            brsF12Config.defaultDateToleranceDays(),
            brsF12Config.defaultDateToleranceDays(),
            brsF12Config.autoStageProbableMatches()
        );
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard,
            snap,
            coord.apiClient().autoMatchBrsTyped(companyId, req, UUID.randomUUID()),
            resp -> {
                BankingDtos.AutoMatchBrsResponse body = resp != null ? resp.body() : null;
                if (body != null && body.summary() != null) {
                    this.lastBrsSummary = body.summary();
                }
                statusBannerLabel.setText(
                    body != null
                        ? ("Auto-BRS matched: Exact=" + body.exactMatchedCount()
                            + ", Probable=" + body.probableSuggestedCount()
                            + ", Remaining=" + body.remainingUnreconciledCount())
                        : "Completed Auto-BRS matching"
                );
                loadRouteFromServerIfConnected("BANKING:BRS", null);
            },
            err -> statusBannerLabel.setText("Auto-BRS error: " + err.getMessage()),
            null
        );
    }

    public void triggerManualReconcileHighlighted() {
        highlightedBankingRow()
            .map(BankingReportRenderer.BankingRow::allocationRef)
            .ifPresentOrElse(
                alloc -> {
                    if (onRequestManualReconcileModal != null) {
                        onRequestManualReconcileModal.accept(alloc);
                    }
                },
                () -> statusBannerLabel.setText("Highlight a book entry row to set or clear Bank Date")
            );
    }

    public void triggerAcceptProbableMatch() {
        DesktopSessionCoordinator coord = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coord == null || companyId == null) {
            return;
        }
        UUID matchId = highlightedBankingRow().map(BankingReportRenderer.BankingRow::matchId).orElse(null);
        if (matchId == null && lastBrsPotentialMatches != null && !lastBrsPotentialMatches.probableMatches().isEmpty()) {
            matchId = lastBrsPotentialMatches.probableMatches().get(0).matchId();
        }
        if (matchId == null) {
            statusBannerLabel.setText("No Probable BRS match selected to accept [Alt+A]");
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            coord.apiClient().acceptBrsMatch(companyId, matchId, UUID.randomUUID()),
            resp -> {
                if (resp != null && resp.body() != null) {
                    this.lastBrsSummary = resp.body();
                }
                statusBannerLabel.setText("Accepted probable BRS match");
                loadRouteFromServerIfConnected("BANKING:BRS", null);
            },
            err -> statusBannerLabel.setText("Accept match error: " + err.getMessage()),
            null
        );
    }

    public void triggerRejectProbableMatch() {
        BankingDtos.BrsPotentialMatchItemDto match = highlightedBankingRow()
            .map(BankingReportRenderer.BankingRow::matchRef)
            .orElseGet(() -> lastBrsPotentialMatches != null && !lastBrsPotentialMatches.probableMatches().isEmpty()
                ? lastBrsPotentialMatches.probableMatches().get(0) : null);
        if (match == null) {
            statusBannerLabel.setText("No Probable BRS match selected to reject [Alt+R]");
            return;
        }
        if (onRequestRejectBrsMatchModal != null) {
            onRequestRejectBrsMatchModal.accept(match);
        }
    }

    public void triggerUnmatchConfirmedMatch() {
        DesktopSessionCoordinator coord = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coord == null || companyId == null) {
            return;
        }
        UUID matchId = highlightedBankingRow().map(BankingReportRenderer.BankingRow::matchId).orElse(null);
        if (matchId == null && lastBrsPotentialMatches != null && !lastBrsPotentialMatches.exactMatches().isEmpty()) {
            matchId = lastBrsPotentialMatches.exactMatches().get(0).matchId();
        }
        if (matchId == null) {
            statusBannerLabel.setText("No Confirmed BRS match selected to unmatch [Alt+U]");
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            coord.apiClient().unmatchBrsMatch(companyId, matchId, UUID.randomUUID()),
            resp -> {
                if (resp != null && resp.body() != null) {
                    this.lastBrsSummary = resp.body();
                }
                statusBannerLabel.setText("Unmatched BRS pair and cleared Bank Date");
                loadRouteFromServerIfConnected("BANKING:BRS", null);
            },
            err -> statusBannerLabel.setText("Unmatch error: " + err.getMessage()),
            null
        );
    }

    public void triggerCreateVoucherFromSelectedBankLines() {
        List<BankingDtos.BrsStatementLineDto> lines = selectedOrHighlightedBankStatementLines();
        if (lines.isEmpty() && lastBrsSummary != null && !lastBrsSummary.unmatchedStatementLines().isEmpty()) {
            lines = List.of(lastBrsSummary.unmatchedStatementLines().get(0));
        }
        if (lines.isEmpty()) {
            statusBannerLabel.setText("Select 1 or more Unmatched Bank Statement Lines first [Space / Alt+C / Alt+V]");
            return;
        }
        if (onRequestCreateBankVoucherModal != null) {
            onRequestCreateBankVoucherModal.accept(lines);
        }
    }

    public void triggerCreateChequeBook() {
        if (onRequestChequeBookCreateModal != null) {
            onRequestChequeBookCreateModal.run();
        }
    }

    public void triggerChequeLeafStatusModal(String targetStatus) {
        BankingDtos.ChequeRegisterEntryDto entry = highlightedBankingRow()
            .map(BankingReportRenderer.BankingRow::chequeEntryRef)
            .orElseGet(() -> lastChequeRegister != null && !lastChequeRegister.entries().isEmpty()
                ? lastChequeRegister.entries().get(0) : null);
        if (entry == null || entry.leafId() == null) {
            statusBannerLabel.setText("Highlight an in-range Cheque Leaf to mark " + targetStatus);
            return;
        }
        if (onRequestChequeStatusModal != null) {
            onRequestChequeStatusModal.accept(entry, targetStatus);
        }
    }

    public void triggerChequePrintConfig() {
        if (onRequestChequePrintConfigModal != null) {
            onRequestChequePrintConfigModal.run();
        }
    }

    public void triggerChequePrintPdf() {
        if (onRequestChequePrintPdfDispatch != null) {
            onRequestChequePrintPdfDispatch.run();
        }
    }

    public void triggerCashDenominationModal() {
        BankingDtos.CashDepositSlipDto slip = highlightedBankingRow()
            .map(BankingReportRenderer.BankingRow::cashSlipRef)
            .orElseGet(() -> lastDepositSlips != null && !lastDepositSlips.cashItems().isEmpty()
                ? lastDepositSlips.cashItems().get(0) : null);
        if (slip == null) {
            statusBannerLabel.setText("Switch to Cash Deposit Slip [F7] and highlight a cash deposit row");
            return;
        }
        if (onRequestCashDenominationModal != null) {
            onRequestCashDenominationModal.accept(slip);
        }
    }

    public void triggerPdcRegularize() {
        BankingDtos.PostDatedVoucherRowDto pdc = highlightedBankingRow()
            .map(BankingReportRenderer.BankingRow::pdcRowRef)
            .orElseGet(() -> lastPostDatedSummary != null && !lastPostDatedSummary.vouchers().isEmpty()
                ? lastPostDatedSummary.vouchers().get(0) : null);
        if (pdc == null) {
            statusBannerLabel.setText("Highlight a Post-Dated Voucher to regularize [Alt+R]");
            return;
        }
        if (onRequestPdcRegularizeModal != null) {
            onRequestPdcRegularizeModal.accept(pdc);
        }
    }

    public void triggerPdcCancel() {
        BankingDtos.PostDatedVoucherRowDto pdc = highlightedBankingRow()
            .map(BankingReportRenderer.BankingRow::pdcRowRef)
            .orElse(null);
        if (pdc == null) {
            statusBannerLabel.setText("Highlight a Post-Dated Voucher to cancel [Alt+X]");
            return;
        }
        if (onRequestPdcCancelModal != null) {
            onRequestPdcCancelModal.accept(pdc);
        }
    }

    public void triggerOcrStage() {
        if (onRequestOcrStageModal != null) {
            onRequestOcrStageModal.run();
        }
    }

    public void triggerOcrReviewOrConvert() {
        BankingDtos.OcrStagedDocumentDto doc = highlightedBankingRow()
            .map(BankingReportRenderer.BankingRow::ocrDocRef)
            .orElseGet(() -> !lastOcrDocuments.isEmpty() ? lastOcrDocuments.get(0) : null);
        if (doc == null) {
            statusBannerLabel.setText("Highlight an OCR Staged Document to review or convert [Enter / Alt+V]");
            return;
        }
        if (onRequestOcrReviewModal != null) {
            onRequestOcrReviewModal.accept(doc);
        }
    }

    public void triggerOcrReject() {
        BankingDtos.OcrStagedDocumentDto doc = highlightedBankingRow()
            .map(BankingReportRenderer.BankingRow::ocrDocRef)
            .orElseGet(() -> !lastOcrDocuments.isEmpty() ? lastOcrDocuments.get(0) : null);
        if (doc == null) {
            statusBannerLabel.setText("Highlight an OCR Staged Document to reject [Alt+X]");
            return;
        }
        if (onRequestOcrRejectModal != null) {
            onRequestOcrRejectModal.accept(doc);
        }
    }

    public void triggerVaultProfileEditor(boolean editSelected) {
        GovernmentVaultDtos.GovernmentIntegrationProfileDto existing = editSelected
            ? highlightedVaultProfile().orElse(null) : null;
        if (onRequestVaultProfileEditorModal != null) {
            onRequestVaultProfileEditorModal.accept(existing);
        }
    }

    public void triggerVaultCredentialStage(boolean rotateMode) {
        Optional<GovernmentVaultDtos.GovernmentIntegrationProfileDto> prof = highlightedVaultProfile();
        if (prof.isEmpty()) {
            statusBannerLabel.setText("Select a Vault Integration Profile first");
            return;
        }
        if (onRequestVaultCredentialModal != null) {
            onRequestVaultCredentialModal.accept(prof.get(), rotateMode);
        }
    }

    public void triggerVaultValidate() {
        highlightedVaultProfile().ifPresentOrElse(
            p -> {
                if (onRequestVaultValidateAction != null) {
                    onRequestVaultValidateAction.accept(p);
                }
            },
            () -> statusBannerLabel.setText("Select a Vault Profile to run Safe 202 Probe [Alt+V]")
        );
    }

    public void triggerVaultActivate() {
        highlightedVaultProfile().ifPresentOrElse(
            p -> {
                if (onRequestVaultActivateAction != null) {
                    onRequestVaultActivateAction.accept(p);
                }
            },
            () -> statusBannerLabel.setText("Select a VALIDATED Vault Profile to activate [Ctrl+Shift+A]")
        );
    }

    public void triggerVaultDisable() {
        highlightedVaultProfile().ifPresentOrElse(
            p -> {
                if (onRequestVaultDisableModal != null) {
                    onRequestVaultDisableModal.accept(p);
                }
            },
            () -> statusBannerLabel.setText("Select a Vault Profile to disable [Alt+X]")
        );
    }

    public void triggerConnectedBankPull() {
        highlightedVaultProfile().ifPresentOrElse(
            p -> {
                if (onRequestConnectedBankPullModal != null) {
                    onRequestConnectedBankPullModal.accept(p);
                }
            },
            () -> statusBannerLabel.setText("Select an active Connected Banking Profile to pull statement [F8]")
        );
    }

    public void triggerConnectedBankPayout() {
        highlightedVaultProfile().ifPresentOrElse(
            p -> {
                if (onRequestConnectedBankPayoutModal != null) {
                    onRequestConnectedBankPayoutModal.accept(p);
                }
            },
            () -> statusBannerLabel.setText("Select an active Connected Banking Profile to stage payout [F9]")
        );
    }

    private boolean drillIntoBankingOrVaultRow(BankingReportRenderer.BankingRow meta) {
        if ("BANKING:BRS_SUMMARY".equals(currentRoute) && meta.bankLedgerId() != null) {
            setSelectedBankLedgerId(meta.bankLedgerId());
            activateRoute("BANKING:BRS", null);
            return true;
        }
        if ("BANKING:BRS".equals(currentRoute)) {
            if (meta.statementLineRef() != null && onRequestCreateBankVoucherModal != null) {
                onRequestCreateBankVoucherModal.accept(List.of(meta.statementLineRef()));
                return true;
            }
            if (meta.allocationRef() != null && onRequestManualReconcileModal != null) {
                onRequestManualReconcileModal.accept(meta.allocationRef());
                return true;
            }
        }
        if ("BANKING:DEPOSIT_SLIP".equals(currentRoute) && meta.cashSlipRef() != null
            && onRequestCashDenominationModal != null) {
            onRequestCashDenominationModal.accept(meta.cashSlipRef());
            return true;
        }
        if ("BANKING:POST_DATED".equals(currentRoute) && meta.voucherId() != null && onOpenVoucherForAlter != null) {
            onOpenVoucherForAlter.accept(meta.voucherId());
            return true;
        }
        if ("BANKING:OCR_STAGING".equals(currentRoute) && meta.ocrDocRef() != null && onRequestOcrReviewModal != null) {
            onRequestOcrReviewModal.accept(meta.ocrDocRef());
            return true;
        }
        if ("AUDIT:GOV_INTEGRATIONS".equals(currentRoute) && meta.govProfileRef() != null
            && onRequestVaultProfileEditorModal != null) {
            onRequestVaultProfileEditorModal.accept(meta.govProfileRef());
            return true;
        }
        if (meta.voucherId() != null && onOpenVoucherForAlter != null) {
            onOpenVoucherForAlter.accept(meta.voucherId());
            return true;
        }
        return false;
    }

    private void applyBankingTable(BankingReportRenderer.BankingTable rendered) {
        runOnEdtNow(() -> {
            visibleBankingRows.clear();
            rowVoucherIds.clear();
            if (rendered.headers() != null && rendered.headers().length > 0
                && headersChanged(tableModel, rendered.headers())) {
                tableModel.setColumnIdentifiers(rendered.headers());
            }
            tableModel.setRowCount(0);
            for (BankingReportRenderer.BankingRow r : rendered.rows()) {
                visibleBankingRows.add(r);
                rowVoucherIds.add(r.voucherId());
                tableModel.addRow(r.cells());
            }
            this.summaryMetricsLabel.setText(rendered.summaryText());
            this.statusBannerLabel.setText(rendered.statusText());
        });
    }

    private void rerenderCachedBankingView() {
        if ("BANKING:BRS".equals(currentRoute) && lastBrsSummary != null) {
            applyBankingTable(BankingReportRenderer.renderBrsDetail(
                lastBrsSummary, lastBrsPotentialMatches, activeBrsBucket(), selectedRowKeys
            ));
        } else if ("BANKING:CHEQUE_PRINT".equals(currentRoute)) {
            applyBankingTable(BankingReportRenderer.renderChequePendingPrint(
                lastPendingPrintCheques, lastChequePrintConfig, selectedRowKeys
            ));
        } else if ("BANKING:DEPOSIT_SLIP".equals(currentRoute) && lastDepositSlips != null) {
            applyBankingTable(BankingReportRenderer.renderDepositSlips(lastDepositSlips, selectedRowKeys));
        } else if ("AUDIT:GOV_INTEGRATIONS".equals(currentRoute)) {
            DesktopSessionCoordinator coord = coordinatorSupplier.get();
            if (coord == null || !coord.isSuperAdmin()) {
                applyBankingTable(BankingReportRenderer.renderSuperAdminDenied());
                return;
            }
            applyBankingTable(BankingReportRenderer.renderGovernmentVault(
                lastVaultProfiles, lastVaultInventory, lastSpiStatus,
                activeVaultTab(), currentStepUpCountdownText(),
                lastVaultAudit, lastConnectedBankStaging
            ));
        }
    }

    private static String safeAmountText(BigDecimal val) {
        return val == null ? "0.00" : val.toPlainString();
    }

    // =========================================================================
    // Wave 8: Native .1800 Migration, 7-Step Spreadsheet, Exchange, Extensions/TDL,
    //         Admin Console, Fiscal Period Locks & Alt+Y Data Ops Support
    // =========================================================================

    public static boolean isAdminConsoleRoute(String route) {
        return "ADMIN:CONSOLE".equals(route)
            || "ADMIN:SECURITY_KEYS".equals(route)
            || "AUDIT:SECURITY_ROLES".equals(route);
    }

    public static boolean isWave8Route(String route) {
        return route != null && (route.startsWith("EXCHANGE:")
            || route.startsWith("EXTENSION:")
            || route.startsWith("ADMIN:")
            || route.startsWith("DATA:")
            || "AUDIT:SECURITY_ROLES".equals(route));
    }

    public boolean isWave8RouteActive() {
        return isWave8Route(currentRoute);
    }

    public JButton wave8MigCommitButton() {
        return w8MigCommitBtn;
    }

    public JComboBox<String> wave8ExtTabCombo() {
        return w8ExtTabCombo;
    }

    public JComboBox<String> wave8AdminTabCombo() {
        return w8AdminTabCombo;
    }

    public List<Wave8WorkbenchRenderer.Wave8Row> visibleWave8Rows() {
        return List.copyOf(visibleWave8Rows);
    }

    public List<Wave8MigrationExchangeDtos.SpreadsheetTemplateDto> cachedSpreadsheetTemplates() {
        return lastSpreadsheetTemplates;
    }

    public Wave8MigrationExchangeDtos.SpreadsheetBatchDto activeSpreadsheetBatch() {
        return activeSpreadsheetBatch;
    }

    public UUID activeMigrationJobId() {
        if (activeMigrationProof != null && activeMigrationProof.effectiveJobId() != null) {
            return activeMigrationProof.effectiveJobId();
        }
        return highlightedWave8Row()
            .map(Wave8WorkbenchRenderer.Wave8Row::migrationJobRef)
            .map(Wave8MigrationExchangeDtos.ImportJobSummaryDto::effectiveJobId)
            .orElse(!lastMigrationJobs.isEmpty() ? lastMigrationJobs.get(0).effectiveJobId() : null);
    }

    public UUID activeSpreadsheetBatchId() {
        if (activeSpreadsheetBatch != null && activeSpreadsheetBatch.id() != null) {
            return activeSpreadsheetBatch.id();
        }
        return highlightedWave8Row()
            .map(Wave8WorkbenchRenderer.Wave8Row::spreadsheetBatchRef)
            .map(Wave8MigrationExchangeDtos.SpreadsheetBatchDto::id)
            .orElse(!lastSpreadsheetBatches.isEmpty() ? lastSpreadsheetBatches.get(0).id() : null);
    }

    public UUID activeTdlProjectId() {
        if (activeTdlProject != null && activeTdlProject.id() != null) {
            return activeTdlProject.id();
        }
        return highlightedWave8Row()
            .map(Wave8WorkbenchRenderer.Wave8Row::tdlProjectRef)
            .map(Wave8MigrationExchangeDtos.TdlImportProjectDto::id)
            .orElse(!lastTdlProjects.isEmpty() ? lastTdlProjects.get(0).id() : null);
    }

    public void setActiveMigrationProof(Wave8MigrationExchangeDtos.ImportJobProofDto proof) {
        this.activeMigrationProof = proof;
        updateMigrationCommitGate();
        applyWave8Table(Wave8WorkbenchRenderer.renderLegacy1800Workbench(
            lastMigrationJobs, activeMigrationProof, activeMigrationRecordsPage,
            String.valueOf(w8MigrationEntityFilterCombo.getSelectedItem())
        ));
    }

    public void setActiveSpreadsheetBatch(Wave8MigrationExchangeDtos.SpreadsheetBatchDto batch) {
        this.activeSpreadsheetBatch = batch;
        applyWave8Table(Wave8WorkbenchRenderer.renderSpreadsheetWorkbench(
            lastSpreadsheetBatches, activeSpreadsheetBatch, lastSpreadsheetTemplates, false
        ));
    }

    public void setLastExchangeSummary(String summary) {
        this.lastExchangeSummary = summary;
        if (currentRoute.startsWith("EXCHANGE:") && !"EXCHANGE:LEGACY_1800".equals(currentRoute)
            && !"EXCHANGE:SPREADSHEET".equals(currentRoute) && !"EXCHANGE:TEMPLATES".equals(currentRoute)) {
            applyWave8Table(Wave8WorkbenchRenderer.renderExchangeExceptionsAndSync(
                currentRoute, lastImportExceptions, lastSyncRules, lastExchangeSummary
            ));
        }
    }

    public void setLastFeelDmnResponse(Wave8MigrationExchangeDtos.EvaluatePreviewResponse resp) {
        this.lastFeelDmnResponse = resp;
        if (currentRoute.startsWith("EXTENSION:")) {
            applyWave8Table(Wave8WorkbenchRenderer.renderExtensionWorkbench(
                String.valueOf(w8ExtTabCombo.getSelectedItem()),
                lastExtensionPackages, lastCustomFields, lastTdlProjects,
                activeTdlProject, lastOdbcResponse, lastFeelDmnResponse
            ));
        }
    }

    public void setActiveTdlProject(Wave8MigrationExchangeDtos.TdlImportProjectDto project) {
        this.activeTdlProject = project;
        syncingWave8Pickers = true;
        try {
            w8ExtTabCombo.setSelectedItem("TDL_IMPORTER");
        } finally {
            syncingWave8Pickers = false;
        }
        updateWave8ToolbarVisibility();
        applyWave8Table(Wave8WorkbenchRenderer.renderExtensionWorkbench(
            "TDL_IMPORTER", lastExtensionPackages, lastCustomFields,
            lastTdlProjects, activeTdlProject, lastOdbcResponse, lastFeelDmnResponse
        ));
    }

    public void setLastOdbcResponse(Wave8MigrationExchangeDtos.OdbcProjectionQueryResponse resp) {
        this.lastOdbcResponse = resp;
        syncingWave8Pickers = true;
        try {
            w8ExtTabCombo.setSelectedItem("ODBC");
        } finally {
            syncingWave8Pickers = false;
        }
        updateWave8ToolbarVisibility();
        applyWave8Table(Wave8WorkbenchRenderer.renderExtensionWorkbench(
            "ODBC", lastExtensionPackages, lastCustomFields,
            lastTdlProjects, activeTdlProject, lastOdbcResponse, lastFeelDmnResponse
        ));
    }

    public void setLastRestoreResult(Wave8AdminDataOpsDtos.RestoreCompanyResultDto result) {
        this.lastRestoreResult = result;
        if ("DATA:BACKUP".equals(currentRoute) || "DATA:RESTORE".equals(currentRoute)) {
            applyWave8Table(Wave8WorkbenchRenderer.renderBackupAndRestore(lastCompanyBackups, lastRestoreResult));
        }
    }

    public void setLastSplitPreview(Wave8AdminDataOpsDtos.SplitJobDto preview) {
        this.lastSplitPreview = preview;
        if ("DATA:SPLIT".equals(currentRoute)) {
            applyWave8Table(Wave8WorkbenchRenderer.renderSplitFiscalYear(lastSplitJobs, lastSplitPreview));
        }
    }

    public Wave8AdminDataOpsDtos.TotpStatusDto cachedTotpStatus() {
        return lastTotpStatus;
    }

    public JButton w8MigrationCommitButton() {
        return w8MigCommitBtn;
    }

    public JComboBox<String> w8MigrationEntityFilterCombo() {
        return w8MigrationEntityFilterCombo;
    }

    public JComboBox<String> w8ExtensionTabCombo() {
        return w8ExtTabCombo;
    }

    public JComboBox<String> w8AdminTabCombo() {
        return w8AdminTabCombo;
    }

    public Wave8MigrationExchangeDtos.ImportJobProofDto activeMigrationProof() {
        return activeMigrationProof;
    }

    public Wave8MigrationExchangeDtos.TdlImportProjectDto activeTdlProject() {
        return activeTdlProject;
    }

    private void syncWave8TabForRoute(String route) {
        syncingWave8Pickers = true;
        try {
            if ("EXTENSION:TDL_IMPORTER".equals(route)) {
                w8ExtTabCombo.setSelectedItem("TDL_IMPORTER");
            } else if ("EXTENSION:ODBC".equals(route)) {
                w8ExtTabCombo.setSelectedItem("ODBC");
            } else if ("EXTENSION:WORKBENCH".equals(route)) {
                w8ExtTabCombo.setSelectedItem("PACKAGES");
            }
            if ("ADMIN:SECURITY_KEYS".equals(route)) {
                w8AdminTabCombo.setSelectedItem("SERVICE_KEYS");
            } else if ("ADMIN:CONSOLE".equals(route) || "AUDIT:SECURITY_ROLES".equals(route)) {
                w8AdminTabCombo.setSelectedItem("USERS_GRANTS");
            }
        } finally {
            syncingWave8Pickers = false;
        }
    }

    private void updateWave8ToolbarVisibility() {
        boolean w8 = isWave8Route(currentRoute);
        wave8Toolbar.setVisible(w8);
        if (!w8) {
            return;
        }
        boolean isMig = "EXCHANGE:LEGACY_1800".equals(currentRoute);
        boolean isSheet = "EXCHANGE:SPREADSHEET".equals(currentRoute) || "EXCHANGE:TEMPLATES".equals(currentRoute);
        boolean isExg = currentRoute.startsWith("EXCHANGE:") && !isMig && !isSheet;
        boolean isExt = currentRoute.startsWith("EXTENSION:");
        boolean isAdmin = isAdminConsoleRoute(currentRoute);
        boolean isPeriodLocks = "ADMIN:PERIOD_LOCKS".equals(currentRoute);
        boolean isDataBackup = "DATA:BACKUP".equals(currentRoute) || "DATA:RESTORE".equals(currentRoute);
        boolean isDataSplit = "DATA:SPLIT".equals(currentRoute);
        boolean isDataVerify = "DATA:VERIFY".equals(currentRoute) || "DATA:REPAIR".equals(currentRoute);

        String extTab = String.valueOf(w8ExtTabCombo.getSelectedItem());
        String adminTab = String.valueOf(w8AdminTabCombo.getSelectedItem());

        w8MigrationEntityFilterCombo.setVisible(isMig);
        w8MigStageBtn.setVisible(isMig);
        w8MigInspectBtn.setVisible(isMig);
        w8MigCommitBtn.setVisible(isMig);
        w8MigCancelBtn.setVisible(isMig);
        updateMigrationCommitGate();

        w8SheetWizardBtn.setVisible(isSheet);
        w8SheetResumeBtn.setVisible("EXCHANGE:SPREADSHEET".equals(currentRoute));
        w8SheetCancelBtn.setVisible("EXCHANGE:SPREADSHEET".equals(currentRoute));
        w8SheetErrorsCsvBtn.setVisible("EXCHANGE:SPREADSHEET".equals(currentRoute));
        w8SheetReconCsvBtn.setVisible("EXCHANGE:SPREADSHEET".equals(currentRoute));

        w8ExgXmlJsonBtn.setVisible(isExg);
        w8ExgResolveExcBtn.setVisible(isExg);
        w8ExgCreateSyncBtn.setVisible(isExg);
        w8ExgExecSyncBtn.setVisible(isExg);

        w8ExtTabCombo.setVisible(isExt);
        w8ExtCreateFieldBtn.setVisible(isExt && "CUSTOM_FIELDS".equals(extTab));
        w8ExtEditFieldBtn.setVisible(isExt && "CUSTOM_FIELDS".equals(extTab));
        w8ExtDeleteFieldBtn.setVisible(isExt && "CUSTOM_FIELDS".equals(extTab));
        w8ExtCreatePkgBtn.setVisible(isExt && "PACKAGES".equals(extTab));
        w8ExtValidatePkgBtn.setVisible(isExt && "PACKAGES".equals(extTab));
        w8ExtActivatePkgBtn.setVisible(isExt && "PACKAGES".equals(extTab));
        w8ExtSuspendPkgBtn.setVisible(isExt && "PACKAGES".equals(extTab));
        w8ExtRetirePkgBtn.setVisible(isExt && "PACKAGES".equals(extTab));
        w8ExtSandboxBtn.setVisible(isExt && ("PACKAGES".equals(extTab) || "CUSTOM_FIELDS".equals(extTab)));
        w8ExtAnalyzeTdlBtn.setVisible(isExt && "TDL_IMPORTER".equals(extTab));
        w8ExtExportTdlJsonBtn.setVisible(isExt && "TDL_IMPORTER".equals(extTab));
        w8ExtExportTdlCsvBtn.setVisible(isExt && "TDL_IMPORTER".equals(extTab));
        w8ExtOdbcBtn.setVisible(isExt && "ODBC".equals(extTab));

        w8AdminTabCombo.setVisible(isAdmin);
        w8AdminCreateUserBtn.setVisible(isAdmin && "USERS_GRANTS".equals(adminTab));
        w8AdminStatusBtn.setVisible(isAdmin && "USERS_GRANTS".equals(adminTab));
        w8AdminResetPwdBtn.setVisible(isAdmin && "USERS_GRANTS".equals(adminTab));
        w8AdminGrantsBtn.setVisible(isAdmin && "USERS_GRANTS".equals(adminTab));
        w8AdminIssueKeyBtn.setVisible(isAdmin && "SERVICE_KEYS".equals(adminTab));
        w8AdminRevokeKeyBtn.setVisible(isAdmin && "SERVICE_KEYS".equals(adminTab));
        w8AdminRevokePasskeyBtn.setVisible(isAdmin && "PASSKEYS_OIDC_TOTP".equals(adminTab));
        w8AdminToggleOidcBtn.setVisible(isAdmin && "PASSKEYS_OIDC_TOTP".equals(adminTab));
        w8AdminTotpBtn.setVisible(isAdmin && "PASSKEYS_OIDC_TOTP".equals(adminTab));

        w8LockPeriodBtn.setVisible(isPeriodLocks);
        w8LockFyBtn.setVisible(isPeriodLocks);

        w8DataBackupBtn.setVisible(isDataBackup);
        w8DataDownloadBackupBtn.setVisible(isDataBackup);
        w8DataRestoreBtn.setVisible(isDataBackup);
        w8DataSplitBtn.setVisible(isDataSplit);
        w8DataVerifyBtn.setVisible(isDataVerify);
        w8DataRepairBtn.setVisible(isDataVerify);
    }

    private void updateMigrationCommitGate() {
        boolean canCommit = !systemQuarantined && activeMigrationProof != null
            && activeMigrationProof.isZeroVariance()
            && Wave8WorkbenchRenderer.parseDec(activeMigrationProof.varianceAmount()).compareTo(BigDecimal.ZERO) == 0
            && !"COMMITTED".equalsIgnoreCase(activeMigrationProof.status())
            && !"CANCELLED".equalsIgnoreCase(activeMigrationProof.status());
        w8MigCommitBtn.setEnabled(canCommit);
    }

    private void applyWave8Table(Wave8WorkbenchRenderer.Wave8Table rendered) {
        runOnEdtNow(() -> {
            visibleWave8Rows.clear();
            rowVoucherIds.clear();
            if (rendered.headers() != null && rendered.headers().length > 0
                && headersChanged(tableModel, rendered.headers())) {
                tableModel.setColumnIdentifiers(rendered.headers());
            }
            tableModel.setRowCount(0);
            for (Wave8WorkbenchRenderer.Wave8Row r : rendered.rows()) {
                visibleWave8Rows.add(r);
                rowVoucherIds.add(null);
                tableModel.addRow(r.cells());
            }
            this.summaryMetricsLabel.setText(rendered.summaryText());
            this.statusBannerLabel.setText(rendered.statusText());
        });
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

    private Optional<Wave8WorkbenchRenderer.Wave8Row> highlightedWave8Row() {
        int row = reportTable.getSelectedRow();
        if (row >= 0 && row < visibleWave8Rows.size()) {
            return Optional.of(visibleWave8Rows.get(row));
        }
        return Optional.empty();
    }

    private void loadLegacy1800Workbench(
        DesktopApiClient api,
        UUID companyId,
        ContextEpochGuard.EpochSnapshot snap
    ) {
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            api.listImportJobs(companyId),
            jobs -> {
                this.lastMigrationJobs = jobs == null ? List.of() : List.copyOf(jobs);
                applyWave8Table(Wave8WorkbenchRenderer.renderLegacy1800Workbench(
                    lastMigrationJobs, activeMigrationProof, activeMigrationRecordsPage,
                    String.valueOf(w8MigrationEntityFilterCombo.getSelectedItem())
                ));
                if (!lastMigrationJobs.isEmpty() && activeMigrationProof == null) {
                    UUID firstId = lastMigrationJobs.get(0).effectiveJobId();
                    if (firstId != null) {
                        loadMigrationProofAndRecords(firstId);
                    }
                }
            },
            err -> statusBannerLabel.setText("Failed loading .1800 migration jobs: " + err.getMessage()),
            null
        );
    }

    public void loadMigrationProofAndRecords(UUID jobId) {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null || jobId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        String entityFilter = String.valueOf(w8MigrationEntityFilterCombo.getSelectedItem());
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            api.getImportJobProof(companyId, jobId),
            proof -> {
                this.activeMigrationProof = proof;
                updateMigrationCommitGate();
                applyWave8Table(Wave8WorkbenchRenderer.renderLegacy1800Workbench(
                    lastMigrationJobs, activeMigrationProof, activeMigrationRecordsPage, entityFilter
                ));
            },
            err -> statusBannerLabel.setText("Failed loading migration proof: " + err.getMessage()),
            null
        );
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            api.listImportStagingRecords(companyId, jobId, entityFilter, null, 100, 0),
            page -> {
                this.activeMigrationRecordsPage = page;
                applyWave8Table(Wave8WorkbenchRenderer.renderLegacy1800Workbench(
                    lastMigrationJobs, activeMigrationProof, activeMigrationRecordsPage, entityFilter
                ));
            },
            err -> statusBannerLabel.setText("Failed loading staged records: " + err.getMessage()),
            null
        );
    }

    private void loadSpreadsheetWorkbench(
        DesktopApiClient api,
        UUID companyId,
        ContextEpochGuard.EpochSnapshot snap,
        boolean templatesView
    ) {
        if (templatesView) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                api.listSpreadsheetTemplatesTyped(companyId),
                tmpls -> {
                    this.lastSpreadsheetTemplates = tmpls == null ? List.of() : List.copyOf(tmpls);
                    applyWave8Table(Wave8WorkbenchRenderer.renderSpreadsheetWorkbench(
                        lastSpreadsheetBatches, activeSpreadsheetBatch, lastSpreadsheetTemplates, true
                    ));
                },
                err -> statusBannerLabel.setText("Failed loading spreadsheet templates: " + err.getMessage()),
                null
            );
            return;
        }
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            api.listSpreadsheetBatchesTyped(companyId),
            batches -> {
                this.lastSpreadsheetBatches = batches == null ? List.of() : List.copyOf(batches);
                if (!lastSpreadsheetBatches.isEmpty() && activeSpreadsheetBatch == null) {
                    this.activeSpreadsheetBatch = lastSpreadsheetBatches.get(0);
                }
                applyWave8Table(Wave8WorkbenchRenderer.renderSpreadsheetWorkbench(
                    lastSpreadsheetBatches, activeSpreadsheetBatch, lastSpreadsheetTemplates, false
                ));
            },
            err -> statusBannerLabel.setText("Failed loading spreadsheet batches: " + err.getMessage()),
            null
        );
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            api.listSpreadsheetTemplatesTyped(companyId),
            tmpls -> this.lastSpreadsheetTemplates = tmpls == null ? List.of() : List.copyOf(tmpls),
            ignored -> { },
            null
        );
    }

    private void loadExchangeExceptionsAndSync(
        String route,
        DesktopApiClient api,
        UUID companyId,
        ContextEpochGuard.EpochSnapshot snap
    ) {
        var excFut = api.listImportExceptions(companyId);
        var syncFut = api.listSyncRules(companyId);
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            excFut.thenCombine(syncFut, Map::entry),
            pair -> {
                this.lastImportExceptions = pair.getKey() == null ? List.of() : List.copyOf(pair.getKey());
                this.lastSyncRules = pair.getValue() == null ? List.of() : List.copyOf(pair.getValue());
                applyWave8Table(Wave8WorkbenchRenderer.renderExchangeExceptionsAndSync(
                    route, lastImportExceptions, lastSyncRules, lastExchangeSummary
                ));
            },
            err -> statusBannerLabel.setText("Failed loading exchange exceptions/sync rules: " + err.getMessage()),
            null
        );
    }

    public void loadExtensionTabFromServer() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            return;
        }
        updateWave8ToolbarVisibility();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        String tab = String.valueOf(w8ExtTabCombo.getSelectedItem());
        if ("CUSTOM_FIELDS".equals(tab)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                api.listCustomFieldsTyped(companyId, null),
                fields -> {
                    this.lastCustomFields = fields == null ? List.of() : List.copyOf(fields);
                    applyWave8Table(Wave8WorkbenchRenderer.renderExtensionWorkbench(
                        tab, lastExtensionPackages, lastCustomFields, lastTdlProjects,
                        activeTdlProject, lastOdbcResponse, lastFeelDmnResponse
                    ));
                },
                err -> statusBannerLabel.setText("Failed loading custom fields: " + err.getMessage()),
                null
            );
        } else if ("TDL_IMPORTER".equals(tab)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                api.listTdlImportsTyped(companyId),
                projs -> {
                    this.lastTdlProjects = projs == null ? List.of() : List.copyOf(projs);
                    if (!lastTdlProjects.isEmpty() && activeTdlProject == null) {
                        this.activeTdlProject = lastTdlProjects.get(0);
                    }
                    applyWave8Table(Wave8WorkbenchRenderer.renderExtensionWorkbench(
                        tab, lastExtensionPackages, lastCustomFields, lastTdlProjects,
                        activeTdlProject, lastOdbcResponse, lastFeelDmnResponse
                    ));
                },
                err -> statusBannerLabel.setText("Failed loading static .tdl imports: " + err.getMessage()),
                null
            );
        } else if ("ODBC".equals(tab)) {
            applyWave8Table(Wave8WorkbenchRenderer.renderExtensionWorkbench(
                tab, lastExtensionPackages, lastCustomFields, lastTdlProjects,
                activeTdlProject, lastOdbcResponse, lastFeelDmnResponse
            ));
        } else {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                api.listExtensionPackagesTyped(companyId),
                pkgs -> {
                    this.lastExtensionPackages = pkgs == null ? List.of() : List.copyOf(pkgs);
                    applyWave8Table(Wave8WorkbenchRenderer.renderExtensionWorkbench(
                        tab, lastExtensionPackages, lastCustomFields, lastTdlProjects,
                        activeTdlProject, lastOdbcResponse, lastFeelDmnResponse
                    ));
                },
                err -> statusBannerLabel.setText("Failed loading extension packages: " + err.getMessage()),
                null
            );
        }
    }

    public void loadAdminConsoleFromServer() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        if (coordinator == null) {
            return;
        }
        updateWave8ToolbarVisibility();
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        String tab = String.valueOf(w8AdminTabCombo.getSelectedItem());
        if ("SERVICE_KEYS".equals(tab)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                api.listServiceKeys(),
                keys -> {
                    this.lastServiceKeys = keys == null ? List.of() : List.copyOf(keys);
                    applyWave8Table(Wave8WorkbenchRenderer.renderAdminConsole(
                        tab, lastAdminPrincipals, lastServiceKeys, lastPasskeys,
                        lastOidcIssuers, lastOidcLinks, lastTotpStatus
                    ));
                },
                err -> statusBannerLabel.setText("Failed loading service API keys: " + err.getMessage()),
                null
            );
        } else if ("PASSKEYS_OIDC_TOTP".equals(tab)) {
            CompletableFuture<List<Wave8AdminDataOpsDtos.PasskeySummaryDto>> pkFut = api.listPasskeys()
                .exceptionally(ex -> List.of());
            CompletableFuture<List<Wave8AdminDataOpsDtos.OidcIssuerDto>> issFut = api.listOidcIssuers(true)
                .exceptionally(ex -> List.of());
            CompletableFuture<List<Wave8AdminDataOpsDtos.OidcLinkDto>> linkFut = api.listOidcLinks()
                .exceptionally(ex -> List.of());
            CompletableFuture<Wave8AdminDataOpsDtos.TotpStatusDto> totpFut = api.getTotpStatus()
                .exceptionally(ex -> null);
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                CompletableFuture.allOf(pkFut, issFut, linkFut, totpFut),
                ignored -> {
                    this.lastPasskeys = pkFut.join();
                    this.lastOidcIssuers = issFut.join();
                    this.lastOidcLinks = linkFut.join();
                    this.lastTotpStatus = totpFut.join();
                    applyWave8Table(Wave8WorkbenchRenderer.renderAdminConsole(
                        tab, lastAdminPrincipals, lastServiceKeys, lastPasskeys,
                        lastOidcIssuers, lastOidcLinks, lastTotpStatus
                    ));
                },
                err -> statusBannerLabel.setText("Failed loading Passkeys/OIDC/TOTP: " + err.getMessage()),
                null
            );
        } else {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                api.listAdminPrincipals(),
                users -> {
                    this.lastAdminPrincipals = users == null ? List.of() : List.copyOf(users);
                    applyWave8Table(Wave8WorkbenchRenderer.renderAdminConsole(
                        tab, lastAdminPrincipals, lastServiceKeys, lastPasskeys,
                        lastOidcIssuers, lastOidcLinks, lastTotpStatus
                    ));
                },
                err -> statusBannerLabel.setText("Failed loading admin principals: " + err.getMessage()),
                null
            );
        }
    }

    private void loadPeriodLocksFromServer(
        DesktopApiClient api,
        UUID companyId,
        ContextEpochGuard.EpochSnapshot snap
    ) {
        var fyFut = api.listFiscalYearsForLocks(companyId);
        var perFut = api.listFiscalPeriods(companyId);
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            fyFut.thenCombine(perFut, Map::entry),
            pair -> {
                this.lastFiscalYearLocks = pair.getKey() == null ? List.of() : List.copyOf(pair.getKey());
                this.lastFiscalPeriods = pair.getValue() == null ? List.of() : List.copyOf(pair.getValue());
                applyWave8Table(Wave8WorkbenchRenderer.renderPeriodLocks(lastFiscalYearLocks, lastFiscalPeriods));
            },
            err -> statusBannerLabel.setText("Failed loading fiscal period locks: " + err.getMessage()),
            null
        );
    }

    private void loadDataOpsRouteFromServer(
        String route,
        DesktopApiClient api,
        UUID companyId,
        ContextEpochGuard.EpochSnapshot snap
    ) {
        if ("DATA:BACKUP".equals(route) || "DATA:RESTORE".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                api.listCompanyBackups(companyId),
                backups -> {
                    this.lastCompanyBackups = backups == null ? List.of() : List.copyOf(backups);
                    applyWave8Table(Wave8WorkbenchRenderer.renderBackupAndRestore(lastCompanyBackups, lastRestoreResult));
                },
                err -> statusBannerLabel.setText("Failed loading company backups: " + err.getMessage()),
                null
            );
        } else if ("DATA:SPLIT".equals(route)) {
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                api.listSplitJobs(companyId),
                jobs -> {
                    this.lastSplitJobs = jobs == null ? List.of() : List.copyOf(jobs);
                    applyWave8Table(Wave8WorkbenchRenderer.renderSplitFiscalYear(lastSplitJobs, lastSplitPreview));
                },
                err -> statusBannerLabel.setText("Failed loading split FY jobs: " + err.getMessage()),
                null
            );
        } else {
            var verFut = api.verifyCompanyData(companyId, UUID.randomUUID());
            var repFut = api.listDataRepairRuns(companyId).exceptionally(ex -> List.of());
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                verFut.thenCombine(repFut, Map::entry),
                pair -> {
                    this.lastVerificationReport = pair.getKey() != null ? pair.getKey().body() : null;
                    this.lastRepairRuns = pair.getValue() == null ? List.of() : List.copyOf(pair.getValue());
                    applyWave8Table(Wave8WorkbenchRenderer.renderVerifyAndRepair(lastVerificationReport, lastRepairRuns));
                },
                err -> statusBannerLabel.setText("Failed running data verification: " + err.getMessage()),
                null
            );
        }
    }

    // --- Wave 8 Action Triggers ---

    public void triggerStageLegacy1800() {
        if (onRequestStageLegacy1800Modal != null) {
            onRequestStageLegacy1800Modal.run();
        }
    }

    public void triggerInspectSelectedMigrationJob() {
        UUID jid = activeMigrationJobId();
        if (jid == null) {
            statusBannerLabel.setText("Stage or highlight a .1800 migration job first");
            return;
        }
        loadMigrationProofAndRecords(jid);
    }

    public void triggerCommitSelectedMigrationJob() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        UUID jobId = activeMigrationJobId();
        if (coordinator == null || companyId == null || jobId == null) {
            return;
        }
        if (activeMigrationProof == null || !activeMigrationProof.isZeroVariance()) {
            statusBannerLabel.setText("COMMIT BLOCKED — Variance must equal exact \u20B9 0.00 before atomic commit");
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            coordinator.apiClient().commitImportJob(companyId, jobId, UUID.randomUUID()),
            resp -> {
                if (resp != null && resp.body() != null) {
                    setActiveMigrationProof(resp.body());
                }
                statusBannerLabel.setText("Committed .1800 migration batch with MIGRATE_IN Edit Log v1");
                loadLegacy1800Workbench(coordinator.apiClient(), companyId, snap);
            },
            err -> statusBannerLabel.setText("Migration commit failed: " + err.getMessage()),
            null
        );
    }

    public void triggerCancelSelectedMigrationJob() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        UUID jobId = activeMigrationJobId();
        if (coordinator == null || companyId == null || jobId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            coordinator.apiClient().cancelImportJob(companyId, jobId, "Cancelled by operator", UUID.randomUUID()),
            resp -> {
                if (resp != null && resp.body() != null) {
                    setActiveMigrationProof(resp.body());
                }
                statusBannerLabel.setText("Cancelled staged .1800 migration batch");
                loadLegacy1800Workbench(coordinator.apiClient(), companyId, snap);
            },
            err -> statusBannerLabel.setText("Cancel migration job failed: " + err.getMessage()),
            null
        );
    }

    public void triggerOpenGuidedSpreadsheetWizard() {
        if (onRequestGuidedSpreadsheetModal != null) {
            onRequestGuidedSpreadsheetModal.run();
        }
    }

    public void triggerResumeSelectedSpreadsheetBatch() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        UUID batchId = activeSpreadsheetBatchId();
        if (coordinator == null || companyId == null || batchId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            coordinator.apiClient().resumeSpreadsheetBatch(
                companyId, batchId,
                new Wave8MigrationExchangeDtos.ExecuteSpreadsheetBatchRequest("POST", true, null),
                UUID.randomUUID()
            ),
            resp -> {
                if (resp != null && resp.body() != null) {
                    setActiveSpreadsheetBatch(resp.body());
                }
                statusBannerLabel.setText("Resumed spreadsheet import batch " + batchId.toString().substring(0, 8));
            },
            err -> statusBannerLabel.setText("Resume spreadsheet batch failed: " + err.getMessage()),
            null
        );
    }

    public void triggerCancelSelectedSpreadsheetBatch() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        UUID batchId = activeSpreadsheetBatchId();
        if (coordinator == null || companyId == null || batchId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            coordinator.apiClient().cancelSpreadsheetBatch(companyId, batchId, UUID.randomUUID()),
            resp -> {
                if (resp != null && resp.body() != null) {
                    setActiveSpreadsheetBatch(resp.body());
                }
                statusBannerLabel.setText("Cancelled spreadsheet import batch " + batchId.toString().substring(0, 8));
            },
            err -> statusBannerLabel.setText("Cancel spreadsheet batch failed: " + err.getMessage()),
            null
        );
    }

    public void triggerDownloadSelectedSpreadsheetCsv(boolean reconciliation) {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        UUID batchId = activeSpreadsheetBatchId();
        if (coordinator == null || companyId == null || batchId == null) {
            statusBannerLabel.setText("Select a spreadsheet batch first");
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        var fut = reconciliation
            ? coordinator.apiClient().downloadSpreadsheetReconciliationCsv(companyId, batchId)
            : coordinator.apiClient().downloadSpreadsheetErrorsCsv(companyId, batchId);
        String fname = (reconciliation ? "spreadsheet-reconciliation-" : "spreadsheet-errors-")
            + batchId.toString().substring(0, 8) + ".csv";
        String label = reconciliation ? "Reconciliation CSV" : "Errors CSV";
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap, fut,
            bytes -> {
                if (onSaveExportedBytes != null) {
                    onSaveExportedBytes.save(fname, bytes, label);
                } else {
                    statusBannerLabel.setText("Downloaded " + label + " (" + bytes.length + " bytes)");
                }
            },
            err -> statusBannerLabel.setText("Download " + label + " failed: " + err.getMessage()),
            null
        );
    }

    public void triggerOpenXmlJsonExModal() {
        if (onRequestXmlJsonExModal != null) {
            onRequestXmlJsonExModal.run();
        }
    }

    public void triggerResolveHighlightedException() {
        Wave8MigrationExchangeDtos.ImportExceptionItemDto ex = highlightedWave8Row()
            .map(Wave8WorkbenchRenderer.Wave8Row::exceptionRef)
            .orElse(!lastImportExceptions.isEmpty() ? lastImportExceptions.get(0) : null);
        if (ex == null) {
            statusBannerLabel.setText("No pending import exceptions to resolve");
            return;
        }
        if (onRequestResolveExceptionModal != null) {
            onRequestResolveExceptionModal.accept(ex);
        }
    }

    public void triggerCreateSyncRule() {
        if (onRequestCreateSyncRuleModal != null) {
            onRequestCreateSyncRuleModal.run();
        }
    }

    public void triggerExecuteSelectedSyncRule() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        Wave8MigrationExchangeDtos.SyncRuleDto rule = highlightedWave8Row()
            .map(Wave8WorkbenchRenderer.Wave8Row::syncRuleRef)
            .orElse(!lastSyncRules.isEmpty() ? lastSyncRules.get(0) : null);
        if (coordinator == null || companyId == null || rule == null) {
            statusBannerLabel.setText("Select or create a Sync Rule first");
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            coordinator.apiClient().executeSyncRule(companyId, rule.id(), UUID.randomUUID()),
            resp -> {
                Wave8MigrationExchangeDtos.SyncSessionResultDto res = resp.body();
                setLastExchangeSummary("Sync '" + rule.ruleName() + "' "
                    + (res != null ? res.status() + " (Masters=" + res.mastersSynced()
                    + ", Vouchers=" + res.vouchersSynced() + ")" : "OK"));
                statusBannerLabel.setText("Executed sync rule '" + rule.ruleName() + "'");
            },
            err -> statusBannerLabel.setText("Sync rule execution failed: " + err.getMessage()),
            null
        );
    }

    public void triggerCustomFieldModal(boolean editSelected) {
        Wave8MigrationExchangeDtos.CustomFieldDefDto existing = editSelected
            ? highlightedWave8Row().map(Wave8WorkbenchRenderer.Wave8Row::customFieldRef)
                .orElse(!lastCustomFields.isEmpty() ? lastCustomFields.get(0) : null)
            : null;
        if (onRequestCustomFieldModal != null) {
            onRequestCustomFieldModal.accept(existing);
        }
    }

    public void triggerDeleteHighlightedCustomField() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        Wave8MigrationExchangeDtos.CustomFieldDefDto cf = highlightedWave8Row()
            .map(Wave8WorkbenchRenderer.Wave8Row::customFieldRef)
            .orElse(!lastCustomFields.isEmpty() ? lastCustomFields.get(0) : null);
        if (coordinator == null || companyId == null || cf == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            coordinator.apiClient().deleteCustomField(companyId, cf.id()),
            ignored -> {
                statusBannerLabel.setText("Deactivated custom field '" + cf.fieldCode() + "'");
                loadExtensionTabFromServer();
            },
            err -> statusBannerLabel.setText("Deactivate custom field failed: " + err.getMessage()),
            null
        );
    }

    public void triggerCreateExtensionPackage() {
        if (onRequestExtensionPackageModal != null) {
            onRequestExtensionPackageModal.run();
        }
    }

    public void triggerExtensionPackageLifecycle(String op) {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        Wave8MigrationExchangeDtos.ExtensionPackageDto pkg = highlightedWave8Row()
            .map(Wave8WorkbenchRenderer.Wave8Row::extensionPackageRef)
            .orElse(!lastExtensionPackages.isEmpty() ? lastExtensionPackages.get(0) : null);
        if (coordinator == null || companyId == null || pkg == null) {
            statusBannerLabel.setText("Select an extension package first");
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient api = coordinator.apiClient();
        String etag = pkg.resolvedIfMatchEtag();
        CompletableFuture<?> fut = switch (op) {
            case "VALIDATE" -> api.validateExtensionPackage(companyId, pkg.id(), UUID.randomUUID());
            case "ACTIVATE" -> api.activateExtensionPackage(companyId, pkg.id(), etag, UUID.randomUUID());
            case "SUSPEND" -> api.suspendExtensionPackage(companyId, pkg.id(), etag, UUID.randomUUID());
            default -> api.retireExtensionPackage(companyId, pkg.id(), etag, UUID.randomUUID());
        };
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap, fut,
            resp -> {
                statusBannerLabel.setText("Extension package '" + pkg.displayName() + "' -> " + op);
                loadExtensionTabFromServer();
            },
            err -> statusBannerLabel.setText("Package " + op + " failed: " + err.getMessage()),
            null
        );
    }

    public void triggerFeelDmnSandbox() {
        if (onRequestFeelDmnSandboxModal != null) {
            onRequestFeelDmnSandboxModal.run();
        }
    }

    public void triggerAnalyzeTdl() {
        if (onRequestAnalyzeTdlModal != null) {
            onRequestAnalyzeTdlModal.run();
        }
    }

    public void triggerExportTdlMatrix(String format) {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        UUID projectId = activeTdlProjectId();
        if (coordinator == null || companyId == null || projectId == null) {
            statusBannerLabel.setText("Analyze or select a static .tdl project first");
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        String ext = "JSON".equalsIgnoreCase(format) ? "json" : "csv";
        String fname = "tdl-parity-matrix-" + projectId.toString().substring(0, 8) + "." + ext;
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            coordinator.apiClient().exportTdlParityMatrix(companyId, projectId, format),
            bytes -> {
                if (onSaveExportedBytes != null) {
                    onSaveExportedBytes.save(fname, bytes, "TDL Parity Matrix " + format);
                } else {
                    statusBannerLabel.setText("Exported TDL Parity Matrix " + format + " (" + bytes.length + " bytes)");
                }
            },
            err -> statusBannerLabel.setText("TDL matrix export failed: " + err.getMessage()),
            null
        );
    }

    public void triggerOdbcQueryModal() {
        if (onRequestOdbcQueryModal != null) {
            onRequestOdbcQueryModal.run();
        }
    }

    public void triggerCreatePrincipal() {
        if (onRequestCreatePrincipalModal != null) {
            onRequestCreatePrincipalModal.run();
        }
    }

    public void triggerPrincipalStatusOrReset(boolean resetPassword) {
        Wave8AdminDataOpsDtos.AdminPrincipalRecordDto p = highlightedWave8Row()
            .map(Wave8WorkbenchRenderer.Wave8Row::principalRef)
            .orElse(!lastAdminPrincipals.isEmpty() ? lastAdminPrincipals.get(0) : null);
        if (p == null) {
            statusBannerLabel.setText("Highlight a principal first");
            return;
        }
        if (onRequestPrincipalStatusOrResetModal != null) {
            onRequestPrincipalStatusOrResetModal.accept(p, resetPassword);
        }
    }

    public void triggerPrincipalGrants() {
        Wave8AdminDataOpsDtos.AdminPrincipalRecordDto p = highlightedWave8Row()
            .map(Wave8WorkbenchRenderer.Wave8Row::principalRef)
            .orElse(!lastAdminPrincipals.isEmpty() ? lastAdminPrincipals.get(0) : null);
        if (p == null) {
            statusBannerLabel.setText("Highlight a principal to manage RBAC grants");
            return;
        }
        if (onRequestPrincipalGrantsModal != null) {
            onRequestPrincipalGrantsModal.accept(p);
        }
    }

    public void triggerIssueServiceKey() {
        if (onRequestIssueServiceKeyModal != null) {
            onRequestIssueServiceKeyModal.run();
        }
    }

    public void triggerRevokeSelectedServiceKey() {
        Wave8AdminDataOpsDtos.ServiceKeySummaryDto key = highlightedWave8Row()
            .map(Wave8WorkbenchRenderer.Wave8Row::serviceKeyRef)
            .orElse(!lastServiceKeys.isEmpty() ? lastServiceKeys.get(0) : null);
        if (key == null) {
            statusBannerLabel.setText("Highlight an active Service API Key to revoke");
            return;
        }
        if (onRequestRevokeServiceKeyAction != null) {
            onRequestRevokeServiceKeyAction.accept(key);
        }
    }

    public void triggerRevokeSelectedPasskey() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        Wave8AdminDataOpsDtos.PasskeySummaryDto pk = highlightedWave8Row()
            .map(Wave8WorkbenchRenderer.Wave8Row::passkeyRef)
            .orElse(!lastPasskeys.isEmpty() ? lastPasskeys.get(0) : null);
        if (coordinator == null || pk == null) {
            statusBannerLabel.setText("Highlight a WebAuthn Passkey to revoke");
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            coordinator.apiClient().revokePasskey(pk.id()),
            ignored -> {
                statusBannerLabel.setText("Revoked passkey '" + pk.label() + "'");
                loadAdminConsoleFromServer();
            },
            err -> statusBannerLabel.setText("Revoke passkey failed: " + err.getMessage()),
            null
        );
    }

    public void triggerToggleOidcOrDeleteLink() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        if (coordinator == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        Optional<Wave8WorkbenchRenderer.Wave8Row> rowOpt = highlightedWave8Row();
        if (rowOpt.isPresent() && rowOpt.get().oidcLinkRef() != null) {
            Wave8AdminDataOpsDtos.OidcLinkDto link = rowOpt.get().oidcLinkRef();
            DesktopApiClient.deliverOnEdtIfCurrent(
                epochGuard, snap,
                coordinator.apiClient().deleteOidcLink(link.id()),
                ignored -> {
                    statusBannerLabel.setText("Revoked OIDC link for " + link.username());
                    loadAdminConsoleFromServer();
                },
                err -> statusBannerLabel.setText("Revoke OIDC link failed: " + err.getMessage()),
                null
            );
            return;
        }
        Wave8AdminDataOpsDtos.OidcIssuerDto iss = rowOpt.map(Wave8WorkbenchRenderer.Wave8Row::oidcIssuerRef)
            .orElse(!lastOidcIssuers.isEmpty() ? lastOidcIssuers.get(0) : null);
        if (iss == null) {
            statusBannerLabel.setText("Highlight an OIDC Issuer or OIDC Link row");
            return;
        }
        String nextState = "ENABLED".equalsIgnoreCase(iss.state()) ? "DISABLED" : "ENABLED";
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            coordinator.apiClient().updateOidcIssuer(
                iss.issuerId(),
                new Wave8AdminDataOpsDtos.UpdateOidcIssuerRequest(nextState, iss.displayName(), null),
                UUID.randomUUID()
            ),
            resp -> {
                statusBannerLabel.setText("OIDC Issuer '" + iss.displayName() + "' -> " + nextState);
                loadAdminConsoleFromServer();
            },
            err -> statusBannerLabel.setText("Update OIDC issuer failed: " + err.getMessage()),
            null
        );
    }

    public void triggerTotpMfaModal() {
        if (onRequestTotpMfaModal != null) {
            onRequestTotpMfaModal.run();
        }
    }

    public void triggerLockSelectedPeriod() {
        Wave8AdminDataOpsDtos.AccountingPeriodDto per = highlightedWave8Row()
            .map(Wave8WorkbenchRenderer.Wave8Row::periodRef)
            .orElse(!lastFiscalPeriods.isEmpty() ? lastFiscalPeriods.get(0) : null);
        if (per == null) {
            statusBannerLabel.setText("Highlight an accounting period to lock or reopen");
            return;
        }
        if (onRequestLockPeriodModal != null) {
            onRequestLockPeriodModal.accept(per);
        }
    }

    public void triggerLockSelectedFiscalYear() {
        Wave8AdminDataOpsDtos.FiscalYearLockDto fy = highlightedWave8Row()
            .map(Wave8WorkbenchRenderer.Wave8Row::fiscalYearRef)
            .orElse(!lastFiscalYearLocks.isEmpty() ? lastFiscalYearLocks.get(0) : null);
        if (fy == null) {
            statusBannerLabel.setText("Highlight a fiscal year to lock or reopen");
            return;
        }
        if (onRequestLockFiscalYearModal != null) {
            onRequestLockFiscalYearModal.accept(fy);
        }
    }

    public void triggerCreateBackup() {
        if (onRequestCompanyBackupModal != null) {
            onRequestCompanyBackupModal.run();
        }
    }

    public void triggerDownloadSelectedBackup() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        Wave8AdminDataOpsDtos.BackupSnapshotDto bak = highlightedWave8Row()
            .map(Wave8WorkbenchRenderer.Wave8Row::backupRef)
            .orElse(!lastCompanyBackups.isEmpty() ? lastCompanyBackups.get(0) : null);
        if (coordinator == null || companyId == null || bak == null) {
            statusBannerLabel.setText("Create or highlight a company backup first");
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        String fname = "moneycraft-backup-" + bak.id().toString().substring(0, 8) + ".mcbak.zip";
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            coordinator.apiClient().downloadCompanyBackup(companyId, bak.id()),
            bytes -> {
                if (onSaveExportedBytes != null) {
                    onSaveExportedBytes.save(fname, bytes, "Company Backup .mcbak.zip");
                } else {
                    statusBannerLabel.setText("Downloaded company backup (" + bytes.length + " bytes)");
                }
            },
            err -> statusBannerLabel.setText("Backup download failed: " + err.getMessage()),
            null
        );
    }

    public void triggerRestoreBackup() {
        Wave8AdminDataOpsDtos.BackupSnapshotDto bak = highlightedWave8Row()
            .map(Wave8WorkbenchRenderer.Wave8Row::backupRef)
            .orElse(!lastCompanyBackups.isEmpty() ? lastCompanyBackups.get(0) : null);
        if (onRequestCompanyRestoreModal != null) {
            onRequestCompanyRestoreModal.accept(bak);
        }
    }

    public void triggerSplitFiscalYear() {
        if (onRequestSplitFiscalYearModal != null) {
            onRequestSplitFiscalYearModal.run();
        }
    }

    public void triggerRunDataVerification() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            return;
        }
        loadDataOpsRouteFromServer("DATA:VERIFY", coordinator.apiClient(), companyId, epochGuard.captureSnapshot());
    }

    public void triggerRunDataRepair() {
        DesktopSessionCoordinator coordinator = coordinatorSupplier.get();
        UUID companyId = epochGuard.activeCompanyId();
        if (coordinator == null || companyId == null) {
            return;
        }
        ContextEpochGuard.EpochSnapshot snap = epochGuard.captureSnapshot();
        DesktopApiClient.deliverOnEdtIfCurrent(
            epochGuard, snap,
            coordinator.apiClient().runDataRepair(
                companyId, new Wave8AdminDataOpsDtos.DataRepairRequest("SAFE_REPAIR"), UUID.randomUUID()
            ),
            resp -> {
                Wave8AdminDataOpsDtos.DataRepairRunDto run = resp.body();
                statusBannerLabel.setText("Data Repair completed: " + (run != null ? run.status() : "OK"));
                loadDataOpsRouteFromServer("DATA:REPAIR", coordinator.apiClient(), companyId, snap);
            },
            err -> statusBannerLabel.setText("Data Repair failed: " + err.getMessage()),
            null
        );
    }
}
