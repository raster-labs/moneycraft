/**
 * MoneyCraft 1.0.0 — Wave 5 Financial Statements, Statutory Schedule III, Cash Flow, Funds Flow,
 * Ratio Analysis, Cost Centres, Bills Ageing, Account Books, Exceptions, Statistics, Stock Query
 * & Persistent Company Print Configuration Models.
 *
 * Every monetary balance, ratio, and percentage is serialized as an exact decimal string
 * (`"610949.71"`, `"49385.71"`) — zero IEEE-754 floating-point math.
 */

export type PrintableReportType =
  | 'trial-balance'
  | 'profit-and-loss'
  | 'balance-sheet'
  | 'schedule-iii'
  | 'cash-flow'
  | 'funds-flow'
  | 'ratios'
  | 'day-book'
  | 'ledger'
  | 'ledger-statement'
  | 'group-summary'
  | 'account-books'
  | 'account-book'
  | 'bills-receivable'
  | 'bills-payable'
  | 'ageing'
  | 'cost-centres'
  | 'statistics'
  | 'exceptions'
  | 'stock-summary'
  | 'stock-query'
  | 'godown-summary'
  | 'batch-ageing'
  | 'movement-analysis'
  | 'bills-pending'
  | 'gstr-1'
  | 'gstr-2b'
  | 'gstr-3b'
  | 'gstr-9'
  | 'ims'
  | 'einvoice-register'
  | 'eway-bill-register'
  | 'tds-26q'
  | 'tcs-27eq'
  | 'edit-log'
  | 'brs'
  | 'bank-reconciliation'
  | 'cheque-register'
  | 'cheque-print'
  | 'deposit-slip'
  | 'cash-deposit-slip'
  | 'cheque-deposit-slip'
  | 'post-dated-summary'
  | 'ocr-staging'
  | 'migration-reconciliation'
  | 'spreadsheet-reconciliation'
  | 'tdl-parity-matrix'
  | 'data-verification';

export type BalanceSheetFormat = 'HORIZONTAL' | 'VERTICAL';
export type ScheduleIiiEntityFormat = 'DIVISION_I' | 'NCE';
export type ScheduleIiiRoundingScale = 'ACTUAL' | 'HUNDREDS' | 'THOUSANDS' | 'LAKHS' | 'CRORES';
export type ReportRoundingScale = 'UNITS' | 'ACTUAL' | 'HUNDREDS' | 'THOUSANDS' | 'LAKHS' | 'CRORES';
export type BillsAgeingType = 'RECEIVABLES' | 'PAYABLES';
export type AgeingByMode = 'DUE_DATE' | 'BILL_DATE';
export type PrintPaperSize = 'A4' | 'A5' | 'LETTER' | 'LEGAL' | 'THERMAL_80MM' | 'THERMAL_58MM';
export type PrintOrientation = 'PORTRAIT' | 'LANDSCAPE';

// ---------------------------------------------------------------------------
// 0. Persistent Company Print Configuration (`GET/PUT /print-config`)
// ---------------------------------------------------------------------------

export interface PrintConfigDto {
  readonly companyId: string;
  readonly paperSize: PrintPaperSize;
  readonly orientation: PrintOrientation;
  readonly defaultCopies: number;
  readonly invoiceTitle: string;
  readonly purchaseOrderTitle: string;
  readonly accentColorHex: string;
  readonly watermarkText: string | null;
  readonly companyLogoDataUri: string | null;
  readonly showCompanyLogo: boolean;
  readonly showBankDetails: boolean;
  readonly showHsnSummary: boolean;
  readonly showAmountInWords: boolean;
  readonly showSignedQr: boolean;
  readonly showGstinPan: boolean;
  readonly showNarration: boolean;
  readonly bankDetailsOverride: string | null;
  readonly termsAndConditions: string | null;
  readonly declarationText: string | null;
  readonly authorizedSignatoryLabel: string;
  readonly footerNote: string | null;
  readonly versionNo: number;
  readonly updatedBy?: string | null;
  readonly updatedAt?: string | null;
}

export interface UpdatePrintConfigRequest {
  readonly paperSize: PrintPaperSize;
  readonly orientation: PrintOrientation;
  readonly defaultCopies: number;
  readonly invoiceTitle: string;
  readonly purchaseOrderTitle: string;
  readonly accentColorHex: string;
  readonly watermarkText: string | null;
  readonly companyLogoDataUri: string | null;
  readonly showCompanyLogo: boolean;
  readonly showBankDetails: boolean;
  readonly showHsnSummary: boolean;
  readonly showAmountInWords: boolean;
  readonly showSignedQr: boolean;
  readonly showGstinPan: boolean;
  readonly showNarration: boolean;
  readonly bankDetailsOverride: string | null;
  readonly termsAndConditions: string | null;
  readonly declarationText: string | null;
  readonly authorizedSignatoryLabel: string;
  readonly footerNote: string | null;
  readonly versionNo?: number;
}

export interface PrintConfigWithEtag {
  readonly config: PrintConfigDto;
  readonly etag: string;
}

export const DEFAULT_PRINT_CONFIG_REQUEST: UpdatePrintConfigRequest = Object.freeze({
  paperSize: 'A4',
  orientation: 'PORTRAIT',
  defaultCopies: 1,
  invoiceTitle: 'Tax Invoice',
  purchaseOrderTitle: 'Purchase Order',
  accentColorHex: '#008D87',
  watermarkText: null,
  companyLogoDataUri: null,
  showCompanyLogo: true,
  showBankDetails: true,
  showHsnSummary: true,
  showAmountInWords: true,
  showSignedQr: true,
  showGstinPan: true,
  showNarration: true,
  bankDetailsOverride: null,
  termsAndConditions: null,
  declarationText:
    'We declare that this invoice shows the actual price of the goods described and that all particulars are true and correct.',
  authorizedSignatoryLabel: 'Authorised Signatory',
  footerNote: 'This is a Computer Generated Document',
});

// ---------------------------------------------------------------------------
// 1. Trial Balance (`GET /reports/trial-balance`)
// ---------------------------------------------------------------------------

export interface TrialBalanceRowDto {
  readonly id: string;
  readonly groupId?: string | null;
  readonly ledgerId?: string | null;
  readonly ledgerName?: string | null;
  readonly parentGroupId?: string | null;
  readonly groupName?: string | null;
  readonly code?: string | null;
  readonly name: string;
  readonly nature?: string | null;
  readonly rowType: 'GROUP' | 'LEDGER';
  readonly depthLevel: number;
  readonly openingDebit: string;
  readonly openingCredit: string;
  readonly periodDebit: string;
  readonly periodCredit: string;
  readonly closingDebit: string;
  readonly closingCredit: string;
  readonly children: readonly TrialBalanceRowDto[];
}

export interface TrialBalanceReportDto {
  readonly fromDate: string;
  readonly toDate: string;
  readonly includeOptional: boolean;
  readonly includePostDated?: boolean;
  readonly roundingScale?: ReportRoundingScale;
  readonly groupRows: readonly TrialBalanceRowDto[];
  readonly ledgerRows: readonly TrialBalanceRowDto[];
  readonly unadjustedForexDebit: string;
  readonly unadjustedForexCredit: string;
  readonly totalOpeningDebit: string;
  readonly totalOpeningCredit: string;
  readonly totalPeriodDebit: string;
  readonly totalPeriodCredit: string;
  readonly totalClosingDebit: string;
  readonly totalClosingCredit: string;
  readonly differenceAmount: string;
  readonly isBalanced: boolean;
}

// ---------------------------------------------------------------------------
// 2. Profit & Loss A/c & Balance Sheet Shared Statement Lines
// ---------------------------------------------------------------------------

export type StatementLineKind =
  | 'GROUP'
  | 'LEDGER'
  | 'STOCK'
  | 'PROFIT_LOSS'
  | 'FOREX'
  | 'DIFF'
  | 'SUBTOTAL';

export interface FinancialStatementLineDto {
  readonly id: string;
  readonly lineType: StatementLineKind;
  readonly code?: string | null;
  readonly name: string;
  readonly amount: string;
  readonly comparativeAmount?: string | null;
  readonly ledgerId?: string | null;
  readonly groupId?: string | null;
  readonly pctOfSales?: string | null;
  readonly children: readonly FinancialStatementLineDto[];
}

export interface ProfitAndLossReportDto {
  readonly fromDate: string;
  readonly toDate: string;
  readonly format?: BalanceSheetFormat;
  readonly roundingScale?: ReportRoundingScale;
  readonly includeOptional?: boolean;
  readonly includePostDated?: boolean;
  readonly openingStockValue: string;
  readonly closingStockValue: string;
  readonly salesTotal: string;
  readonly purchaseTotal: string;
  readonly directExpensesTotal: string;
  readonly directIncomesTotal: string;
  readonly indirectExpensesTotal: string;
  readonly indirectIncomesTotal: string;
  readonly tradingDebitLines: readonly FinancialStatementLineDto[];
  readonly tradingCreditLines: readonly FinancialStatementLineDto[];
  readonly tradingTotal: string;
  readonly grossProfit: string;
  readonly grossLoss: string;
  readonly pnlDebitLines: readonly FinancialStatementLineDto[];
  readonly pnlCreditLines: readonly FinancialStatementLineDto[];
  readonly pnlTotal: string;
  readonly netProfit: string;
  readonly netLoss: string;
  readonly signedNetProfit: string;
}

export interface BalanceSheetReportDto {
  readonly asOfDate: string;
  readonly format: BalanceSheetFormat;
  readonly roundingScale?: ReportRoundingScale;
  readonly includeOptional?: boolean;
  readonly includePostDated?: boolean;
  readonly liabilityLines: readonly FinancialStatementLineDto[];
  readonly assetLines: readonly FinancialStatementLineDto[];
  readonly closingStockValue: string;
  readonly profitAndLossBalance: string;
  readonly unadjustedForexDebit?: string;
  readonly unadjustedForexCredit?: string;
  readonly openingBalanceDifference: string;
  readonly totalLiabilities: string;
  readonly totalAssets: string;
  readonly differenceAmount: string;
  readonly isBalanced: boolean;
}

// ---------------------------------------------------------------------------
// 3. MCA Schedule III (`GET /reports/schedule-iii`, `/schedule-iii/export-excel`)
// ---------------------------------------------------------------------------

export interface ScheduleIiiLineDto {
  readonly lineCode: string;
  readonly particulars: string;
  readonly noteNo: string | null;
  readonly section?: string | null;
  readonly indentLevel: number;
  readonly isSubtotal: boolean;
  readonly currentAmount: string;
  readonly comparativeAmount: string;
}

export interface ScheduleIiiNoteItemDto {
  readonly id: string;
  readonly name: string;
  readonly currentAmount: string;
  readonly comparativeAmount: string;
  readonly entityType?: string | null;
  readonly ledgerId?: string | null;
  readonly groupId?: string | null;
}

export interface ScheduleIiiNoteDto {
  readonly noteNo: string;
  readonly lineCode: string;
  readonly title: string;
  readonly totalAmount?: string;
  readonly currentTotal: string;
  readonly comparativeTotal: string;
  readonly items: readonly ScheduleIiiNoteItemDto[];
  readonly ledgerIds?: readonly string[];
}

export interface ScheduleIiiUnmappedLedgerDto {
  readonly ledgerId: string;
  readonly ledgerName: string;
  readonly groupId: string | null;
  readonly groupName: string;
  readonly nature: string;
  readonly fallbackLineCode: string;
  readonly closingAmount: string;
  readonly closingSide: string;
}

export interface ScheduleIiiReportDto {
  readonly asOfDate: string;
  readonly comparativeAsOfDate: string | null;
  readonly entityFormat: ScheduleIiiEntityFormat;
  readonly roundingScale: ScheduleIiiRoundingScale;
  readonly includeOptional?: boolean;
  readonly includePostDated?: boolean;
  readonly balanceSheetLines: readonly ScheduleIiiLineDto[];
  readonly statementOfPnlLines: readonly ScheduleIiiLineDto[];
  readonly notes: readonly ScheduleIiiNoteDto[];
  readonly unmappedLedgers?: readonly ScheduleIiiUnmappedLedgerDto[];
  readonly totalEquityAndLiabilities: string;
  readonly totalAssets: string;
  readonly netProfitForPeriod: string;
  readonly isBalanced: boolean;
}

// ---------------------------------------------------------------------------
// 4. Cash Flow, Funds Flow & Ratio Analysis
// ---------------------------------------------------------------------------

export interface CashFlowMonthRowDto {
  readonly monthLabel: string;
  readonly fromDate: string;
  readonly toDate: string;
  readonly inflow: string;
  readonly outflow: string;
  readonly netFlow: string;
  readonly closingBalance: string;
}

export interface CashFlowActivityRowDto {
  readonly category: 'OPERATING' | 'INVESTING' | 'FINANCING';
  readonly particulars: string;
  readonly inflow: string;
  readonly outflow: string;
  readonly netFlow: string;
  readonly groupId?: string | null;
}

export interface CashFlowReportDto {
  readonly fromDate?: string;
  readonly toDate?: string;
  readonly includeOptional?: boolean;
  readonly includePostDated?: boolean;
  readonly roundingScale?: ReportRoundingScale;
  readonly openingCashAndBank: string;
  readonly operatingInflow: string;
  readonly operatingOutflow: string;
  readonly netOperatingCashFlow: string;
  readonly investingCashFlow: string;
  readonly financingCashFlow: string;
  readonly netCashMovement: string;
  readonly closingCashAndBank: string;
  readonly isReconciled?: boolean;
  readonly monthlySummary: readonly CashFlowMonthRowDto[];
  readonly activities: readonly CashFlowActivityRowDto[];
}

export interface FundsFlowLineDto {
  readonly id: string;
  readonly side: string;
  readonly particulars: string;
  readonly amount: string;
  readonly groupId?: string | null;
}

export interface FundsFlowWorkingCapitalRowDto {
  readonly groupId?: string | null;
  readonly section: string;
  readonly particulars: string;
  readonly openingAmount: string;
  readonly closingAmount: string;
  readonly changeAmount: string;
  readonly workingCapitalImpact: string;
}

export interface FundsFlowMonthRowDto {
  readonly monthLabel: string;
  readonly fromDate: string;
  readonly toDate: string;
  readonly openingWorkingCapital: string;
  readonly closingWorkingCapital: string;
  readonly workingCapitalChange: string;
  readonly sourcesTotal: string;
  readonly applicationsTotal: string;
  readonly netFlow: string;
}

export interface FundsFlowReportDto {
  readonly fromDate: string;
  readonly toDate: string;
  readonly includeOptional: boolean;
  readonly includePostDated: boolean;
  readonly roundingScale: ReportRoundingScale;
  readonly openingCurrentAssets: string;
  readonly closingCurrentAssets: string;
  readonly openingCurrentLiabilities: string;
  readonly closingCurrentLiabilities: string;
  readonly openingWorkingCapital: string;
  readonly closingWorkingCapital: string;
  readonly workingCapitalChange: string;
  readonly fundsFromOperations: string;
  readonly totalSources: string;
  readonly totalApplications: string;
  readonly differenceAmount: string;
  readonly isBalanced: boolean;
  readonly sourcesOfFunds: readonly FundsFlowLineDto[];
  readonly applicationOfFunds: readonly FundsFlowLineDto[];
  readonly workingCapitalLines: readonly FundsFlowWorkingCapitalRowDto[];
  readonly monthlySummary: readonly FundsFlowMonthRowDto[];
}

export interface RatioAnalysisItemDto {
  readonly code: string;
  readonly label: string;
  readonly side: string;
  readonly value: string;
  readonly unit: string;
  readonly groupId?: string | null;
  readonly route?: string | null;
}

export interface RatioAnalysisReportDto {
  readonly fromDate?: string;
  readonly toDate?: string;
  readonly includeOptional?: boolean;
  readonly includePostDated?: boolean;
  readonly roundingScale?: ReportRoundingScale;
  readonly workingCapital: string;
  readonly cashInHand: string;
  readonly bankAccounts: string;
  readonly bankOdAc?: string;
  readonly sundryDebtors: string;
  readonly debtorsDueTillToday?: string;
  readonly sundryCreditors: string;
  readonly creditorsDueTillToday?: string;
  readonly salesAccounts: string;
  readonly purchaseAccounts: string;
  readonly stockInHand: string;
  readonly netProfit: string;
  readonly workingCapitalTurnover?: string;
  readonly currentRatio: string;
  readonly quickRatio: string;
  readonly debtEquityRatio: string;
  readonly grossProfitPct: string;
  readonly netProfitPct: string;
  readonly operatingCostPct?: string;
  readonly returnOnInvestmentPct?: string;
  readonly returnOnWorkingCapitalPct: string;
  readonly inventoryTurnover: string;
  readonly receivableTurnoverDays: string;
  readonly items?: readonly RatioAnalysisItemDto[];
}

// ---------------------------------------------------------------------------
// 5. Bills Receivable / Payable & Dynamic Ageing (`GET /reports/ageing`)
// ---------------------------------------------------------------------------

export interface AgeingBucketDefinitionDto {
  readonly code: string;
  readonly label: string;
  readonly minDays: number;
  readonly maxDaysInclusive: number | null;
}

export interface AgeingOnAccountRowDto {
  readonly ledgerId: string;
  readonly partyName: string;
  readonly partyGstin?: string | null;
  readonly onAccountAmount: string;
  readonly side: string;
}

export interface AgeingPartySummaryDto {
  readonly ledgerId: string;
  readonly partyName: string;
  readonly partyGstin?: string | null;
  readonly billCount: number;
  readonly bucket0To30: string;
  readonly bucket31To60: string;
  readonly bucket61To90: string;
  readonly bucketOver90: string;
  readonly totalPending: string;
  readonly onAccountAmount: string;
  readonly dynamicBucketAmounts: Readonly<Record<string, string>>;
}

export interface AgeingBillRowDto {
  readonly id: string;
  readonly voucherId?: string | null;
  readonly ledgerId: string;
  readonly partyName: string;
  readonly partyGstin?: string | null;
  readonly billName: string;
  readonly billDate: string;
  readonly dueDate: string;
  readonly ageDays: number;
  readonly overdueDays: number;
  readonly bucket: '0_30' | '31_60' | '61_90' | 'GT_90' | string;
  readonly originalAmount: string;
  readonly pendingAmount: string;
  readonly bucket0To30: string;
  readonly bucket31To60: string;
  readonly bucket61To90: string;
  readonly bucketOver90: string;
  readonly dynamicBucketAmounts?: Readonly<Record<string, string>>;
}

export interface AgeingBucketTotalsDto {
  readonly bucket0To30: string;
  readonly bucket31To60: string;
  readonly bucket61To90: string;
  readonly bucketOver90: string;
  readonly totalPending: string;
}

export interface BillsAgeingReportDto {
  readonly type: BillsAgeingType;
  readonly asOfDate: string;
  readonly ageingBy?: AgeingByMode;
  readonly bucketsSpec?: string;
  readonly ledgerId?: string | null;
  readonly groupId?: string | null;
  readonly includeOptional?: boolean;
  readonly includePostDated?: boolean;
  readonly roundingScale?: ReportRoundingScale;
  readonly bills: readonly AgeingBillRowDto[];
  readonly bucketTotals: AgeingBucketTotalsDto;
  readonly totalPendingAmount: string;
  readonly totalOnAccountAmount?: string;
  readonly netPendingAfterOnAccount?: string;
  readonly bucketDefinitions?: readonly AgeingBucketDefinitionDto[];
  readonly dynamicBucketTotals?: Readonly<Record<string, string>>;
  readonly partySummaries?: readonly AgeingPartySummaryDto[];
  readonly onAccountRows?: readonly AgeingOnAccountRowDto[];
}

// ---------------------------------------------------------------------------
// 5b. Cost Centres Analytical Report (`GET /reports/cost-centres`)
// ---------------------------------------------------------------------------

export type CostCentreViewMode =
  | 'CATEGORY_SUMMARY'
  | 'COST_CENTRE_BREAKUP'
  | 'LEDGER_BREAKUP'
  | 'GROUP_BREAKUP';

export interface CostCentreReportRowDto {
  readonly entityId: string;
  readonly rowType: string;
  readonly name: string;
  readonly categoryId?: string | null;
  readonly categoryName?: string | null;
  readonly costCentreId?: string | null;
  readonly costCentreName?: string | null;
  readonly parentEntityId?: string | null;
  readonly ledgerId?: string | null;
  readonly groupId?: string | null;
  readonly depthLevel: number;
  readonly voucherCount: number;
  readonly debitTotal: string;
  readonly creditTotal: string;
  readonly closingBalance: string;
  readonly closingSide: string;
  readonly children: readonly CostCentreReportRowDto[];
}

export interface CostCentreVoucherRowDto {
  readonly voucherId: string;
  readonly voucherDate: string;
  readonly voucherTypeName: string;
  readonly voucherNumber: string;
  readonly ledgerId?: string | null;
  readonly ledgerName: string;
  readonly costCategoryId?: string | null;
  readonly costCategoryName?: string | null;
  readonly costCentreId?: string | null;
  readonly costCentreName?: string | null;
  readonly side: string;
  readonly amount: string;
  readonly narration?: string | null;
}

export interface CostCentreReportDto {
  readonly view: CostCentreViewMode;
  readonly title: string;
  readonly fromDate: string;
  readonly toDate: string;
  readonly includeOptional: boolean;
  readonly includePostDated: boolean;
  readonly roundingScale: ReportRoundingScale;
  readonly categoryId?: string | null;
  readonly costCentreId?: string | null;
  readonly ledgerId?: string | null;
  readonly groupId?: string | null;
  readonly totalDebit: string;
  readonly totalCredit: string;
  readonly netBalance: string;
  readonly netSide: string;
  readonly rows: readonly CostCentreReportRowDto[];
  readonly voucherRows: readonly CostCentreVoucherRowDto[];
}

// ---------------------------------------------------------------------------
// 6. UM-110-01 Level 2 / Level 3 Account Books, Exceptions, Statistics & Stock Query
// ---------------------------------------------------------------------------

export type AccountBookType =
  | 'CASH_BANK_SUMMARY'
  | 'GROUP_SUMMARY'
  | 'GROUP_VOUCHERS'
  | 'LEDGER_VOUCHERS'
  | 'SALES_REGISTER'
  | 'PURCHASE_REGISTER'
  | 'JOURNAL_REGISTER'
  | 'CONTRA_REGISTER'
  | 'PAYMENT_REGISTER'
  | 'RECEIPT_REGISTER'
  | 'DEBIT_NOTE_REGISTER'
  | 'CREDIT_NOTE_REGISTER';

export type ExceptionReportType =
  | 'NEGATIVE_STOCK'
  | 'NEGATIVE_LEDGERS'
  | 'OVERDUE_RECEIVABLES'
  | 'OVERDUE_PAYABLES'
  | 'OPTIONAL_VOUCHERS'
  | 'CANCELLED_VOUCHERS'
  | 'POST_DATED_VOUCHERS'
  | 'MEMORANDUM_VOUCHERS'
  | 'REVERSING_JOURNALS'
  | 'APPROVAL_QUEUE';

export type TallyLevel3WorkbenchMode =
  | 'ACCOUNT_BOOKS'
  | 'EXCEPTIONS'
  | 'STATISTICS'
  | 'STOCK_QUERY';

export interface AccountBookMonthlySummaryDto {
  readonly monthKey?: string;
  readonly monthLabel: string;
  readonly fromDate: string;
  readonly toDate: string;
  readonly voucherCount: number;
  readonly debitAmount: string;
  readonly creditAmount: string;
  readonly closingBalance: string;
  readonly closingSide?: string;
}

export interface AccountBookRowDto {
  readonly id: string;
  readonly entityId?: string | null;
  readonly rowType?: string | null;
  readonly parentGroupId?: string | null;
  readonly voucherId?: string | null;
  readonly rowDate: string;
  readonly particulars: string;
  readonly voucherTypeName: string;
  readonly voucherNumber: string;
  readonly partyGstin?: string | null;
  readonly supplierInvoiceNo?: string | null;
  readonly debitAmount: string;
  readonly creditAmount: string;
  readonly closingBalance: string;
  readonly runningSide?: string | null;
  readonly children?: readonly AccountBookRowDto[];
  readonly columnAmounts?: Readonly<Record<string, string>>;
}

export interface AccountBookReportDto {
  readonly bookType: AccountBookType;
  readonly title?: string;
  readonly groupId?: string | null;
  readonly groupName?: string | null;
  readonly ledgerId?: string | null;
  readonly ledgerName?: string | null;
  readonly fromDate: string;
  readonly toDate: string;
  readonly columnar?: boolean;
  readonly includeOptional?: boolean;
  readonly includePostDated?: boolean;
  readonly roundingScale?: ReportRoundingScale;
  readonly voucherCount?: number;
  readonly openingDebit?: string;
  readonly openingCredit?: string;
  readonly closingDebit?: string;
  readonly closingCredit?: string;
  readonly columnHeaders?: readonly string[];
  readonly columnTotals?: Readonly<Record<string, string>>;
  readonly monthlySummary: readonly AccountBookMonthlySummaryDto[];
  readonly rows: readonly AccountBookRowDto[];
  readonly totalDebit: string;
  readonly totalCredit: string;
  readonly closingBalance: string;
}

export interface ExceptionReportRowDto {
  readonly id: string;
  readonly entityId: string;
  readonly entityType?: string;
  readonly voucherId?: string | null;
  readonly code: string;
  readonly name: string;
  readonly secondaryLabel: string;
  readonly rowDate: string;
  readonly dueDate?: string | null;
  readonly overdueDays?: number | null;
  readonly quantity: string;
  readonly amount: string;
  readonly status: string;
  readonly narration?: string | null;
}

export interface ExceptionReportDto {
  readonly exceptionType: ExceptionReportType;
  readonly fromDate: string;
  readonly toDate: string;
  readonly rows: readonly ExceptionReportRowDto[];
  readonly totalCount: number;
  readonly totalAmount: string;
}

export interface StatisticsVoucherTypeRowDto {
  readonly voucherTypeId?: string | null;
  readonly voucherTypeName: string;
  readonly abbreviation?: string | null;
  readonly category: string;
  readonly shortcutKey?: string | null;
  readonly postedCount: number;
  readonly optionalCount: number;
  readonly cancelledCount: number;
  readonly draftCount?: number;
  readonly postDatedCount?: number;
  readonly activeCount?: number;
  readonly totalCount: number;
}

export interface StatisticsMasterRowDto {
  readonly code?: string;
  readonly masterType: string;
  readonly count: number;
  readonly route?: string | null;
}

export interface StatisticsReportDto {
  readonly fromDate: string;
  readonly toDate: string;
  readonly voucherTypeCounts: readonly StatisticsVoucherTypeRowDto[];
  readonly masterCounts: readonly StatisticsMasterRowDto[];
  readonly totalPostedVouchers?: number;
  readonly totalOptionalVouchers?: number;
  readonly totalCancelledVouchers?: number;
  readonly totalDraftVouchers?: number;
  readonly totalPostDatedVouchers?: number;
  readonly totalVouchers: number;
  readonly totalMasters: number;
}

export interface StockQueryGodownRowDto {
  readonly godownId?: string | null;
  readonly godownName: string;
  readonly batchId?: string | null;
  readonly batchName: string;
  readonly mfgDate?: string | null;
  readonly expiryDate?: string | null;
  readonly expired?: boolean;
  readonly closingQty: string;
  readonly closingRate?: string;
  readonly closingValue: string;
}

export interface StockQueryLastPartyTxDto {
  readonly voucherId?: string | null;
  readonly voucherDate?: string | null;
  readonly voucherTypeName?: string | null;
  readonly voucherNumber?: string | null;
  readonly partyLedgerId?: string | null;
  readonly partyName: string;
  readonly quantity: string;
  readonly uomSymbol?: string | null;
  readonly rate: string;
  readonly discountPct?: string | null;
  readonly amount: string;
}

export interface StockQueryMovementRowDto {
  readonly voucherId: string;
  readonly voucherDate: string;
  readonly voucherTypeName: string;
  readonly voucherNumber: string;
  readonly particulars: string;
  readonly movementDirection: 'INWARD' | 'OUTWARD' | string;
  readonly quantity: string;
  readonly rate: string;
  readonly value: string;
}

export interface StockQueryPendingOrderRowDto {
  readonly orderVoucherId?: string | null;
  readonly orderAllocationId?: string | null;
  readonly orderNo: string;
  readonly orderDate: string;
  readonly dueDate?: string | null;
  readonly orderType: string;
  readonly partyLedgerId?: string | null;
  readonly partyName: string;
  readonly orderedQty: string;
  readonly pendingQty: string;
  readonly rate: string;
  readonly pendingValue: string;
  readonly status: string;
}

export interface StockQueryAlternativeItemDto {
  readonly stockItemId: string;
  readonly stockItemName: string;
  readonly aliasCode?: string | null;
  readonly partNo?: string | null;
  readonly uomSymbol: string;
  readonly closingQty: string;
  readonly closingRate: string;
  readonly closingValue: string;
  readonly standardSellingPrice?: string | null;
}

export interface StockQueryReportDto {
  readonly stockItemId: string;
  readonly stockItemName: string;
  readonly aliasCode?: string | null;
  readonly partNo?: string | null;
  readonly stockGroupId?: string | null;
  readonly stockGroupName?: string | null;
  readonly stockCategoryId?: string | null;
  readonly stockCategoryName?: string | null;
  readonly uomSymbol: string;
  readonly costingMethod: string;
  readonly marketValuationMethod?: string | null;
  readonly nrvUnitPrice?: string | null;
  readonly hsnSacCode?: string | null;
  readonly gstRatePct?: string | null;
  readonly standardCost?: string | null;
  readonly standardSellingPrice?: string | null;
  readonly fromDate?: string;
  readonly toDate?: string;
  readonly openingQty: string;
  readonly openingRate?: string;
  readonly openingValue: string;
  readonly inwardQty: string;
  readonly inwardValue: string;
  readonly outwardQty: string;
  readonly outwardValue: string;
  readonly closingQty: string;
  readonly closingRate?: string;
  readonly closingValue: string;
  readonly lastPurchaseDate?: string | null;
  readonly lastPurchaseParty: string;
  readonly lastPurchaseQty?: string | null;
  readonly lastPurchaseRate: string;
  readonly lastSalesDate?: string | null;
  readonly lastSalesParty: string;
  readonly lastSalesQty?: string | null;
  readonly lastSalesRate: string;
  readonly lastSaleDate?: string | null;
  readonly lastSaleParty?: string;
  readonly lastSaleQty?: string | null;
  readonly lastSaleRate?: string;
  readonly lastPurchase?: StockQueryLastPartyTxDto | null;
  readonly lastSale?: StockQueryLastPartyTxDto | null;
  readonly pendingSalesOrderQty?: string;
  readonly pendingPurchaseOrderQty?: string;
  readonly availableToPromiseQty?: string;
  readonly pendingSalesOrders?: readonly StockQueryPendingOrderRowDto[];
  readonly pendingPurchaseOrders?: readonly StockQueryPendingOrderRowDto[];
  readonly sameCategoryAlternatives?: readonly StockQueryAlternativeItemDto[];
  readonly godownBreakup: readonly StockQueryGodownRowDto[];
  readonly batchBreakup?: readonly StockQueryGodownRowDto[];
  readonly movements?: readonly StockQueryMovementRowDto[];
}
