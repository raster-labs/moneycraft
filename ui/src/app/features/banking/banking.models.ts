import { ExactDecimal } from '../../core/money/exact-decimal';
import { BillAllocationDto, CostAllocationDto } from '../vouchers/vouchers.models';

/**
 * MoneyCraft 1.1.0 — Wave 7 Banking Auto-BRS, 7-Bucket Cheque Register, CTS-2010 Cheque Printing,
 * Cash & Cheque Deposit Slips, Post-Dated Summary, Docs-by-Ira OCR Staging, Payroll & Connected Banking Models.
 *
 * Every monetary balance, rate, and denomination total is transmitted as an exact decimal string
 * (`"125000.00"`) and computed strictly via `ExactDecimal` (`bigint`) — zero JS float math.
 */

export type BankStatementFormat = 'CSV' | 'MT940' | 'CAMT_053' | 'EXCEL';
export type BankingWorkbenchTab =
  | 'BRS'
  | 'CHEQUE_BOOKS'
  | 'CHEQUE_PRINTING'
  | 'DEPOSIT_SLIPS'
  | 'POST_DATED'
  | 'OCR_QUEUE'
  | 'PAYROLL';

export type ChequeLeafStatus =
  | 'AVAILABLE'
  | 'ISSUED'
  | 'BLANK'
  | 'CANCELLED'
  | 'BLANK_CANCELLED'
  | 'SPOILED'
  | 'POST_DATED';

export type ChequeRegisterBucket =
  | 'AVAILABLE'
  | 'UNRECONCILED'
  | 'RECONCILED'
  | 'BLANK'
  | 'CANCELLED'
  | 'POST_DATED'
  | 'OUT_OF_RANGE';

export type ChequePrintTemplateCode =
  | 'CTS_2010_STANDARD'
  | 'HDFC_CTS_2010'
  | 'ICICI_CTS_2010'
  | 'SBI_CTS_2010'
  | 'AXIS_CTS_2010'
  | 'CUSTOM';

export type DepositSlipType = 'CHEQUE' | 'CASH';
export type PostDatedStatusFilter = 'ALL' | 'DUE' | 'OVERDUE' | 'DUE_TODAY' | 'FUTURE';
export type OcrConversionMode = 'DRAFT' | 'POSTED';
export type OcrRejectTargetStatus = 'REJECTED' | 'REJECTED_DUPLICATE' | 'ARCHIVED';
export type OcrReviewStatus =
  | 'PENDING_REVIEW'
  | 'EXTRACTED_PENDING_REVIEW'
  | 'IN_REVIEW'
  | 'APPROVED_CONVERTED'
  | 'REJECTED'
  | 'REJECTED_DUPLICATE'
  | 'ARCHIVED'
  | 'FAILED';

export interface PayrollHeadDto {
  readonly id: string;
  readonly name: string;
  readonly headType: 'EARNINGS' | 'DEDUCTIONS' | 'EMPLOYER_CONTRIBUTION';
  readonly ledgerId?: string | null;
}

export interface EmployeeDto {
  readonly id: string;
  readonly employeeCode: string;
  readonly displayName: string;
  readonly designation?: string | null;
  readonly dateOfJoining?: string | null;
}

// ---------------------------------------------------------------------------
// 1. Cheque Books, 7-Bucket Cheque Register & CTS-2010 Cheque Printing
// ---------------------------------------------------------------------------

export interface ChequeBookDto {
  readonly id: string;
  readonly bankLedgerId: string;
  readonly bankLedgerName?: string | null;
  readonly bookName: string;
  readonly prefix?: string | null;
  readonly fromNumber?: number;
  readonly toNumber?: number;
  readonly fromLeafNo: string;
  readonly toLeafNo: string;
  readonly numberOfLeaves?: number;
  readonly totalLeaves: number;
  readonly availableLeaves: number;
  readonly active?: boolean;
  readonly versionNo?: number;
}

export interface CreateChequeBookRequest {
  readonly bankLedgerId: string;
  readonly bookName: string;
  readonly prefix?: string | null;
  readonly fromNumber?: number | null;
  readonly toNumber?: number | null;
  readonly fromLeafNo: string;
  readonly toLeafNo: string;
}

export interface ChequeLeafDto {
  readonly id: string;
  readonly chequeBookId: string;
  readonly bankLedgerId?: string | null;
  readonly chequeNumber?: string | null;
  readonly leafNumber: string;
  readonly leafSeq?: number;
  readonly status: ChequeLeafStatus;
  readonly journalId?: string | null;
  readonly voucherId?: string | null;
  readonly voucherNumber?: string | null;
  readonly payeeName?: string | null;
  readonly chequeDate?: string | null;
  readonly amount?: string | null;
  readonly instrumentDate?: string | null;
  readonly remarks?: string | null;
  readonly versionNo?: number;
  readonly printedAt?: string | null;
  readonly cancelReason?: string | null;
  readonly cancelledAt?: string | null;
}

export interface ChequeRegisterBucketCountsDto {
  readonly availableCount: number;
  readonly unreconciledCount: number;
  readonly reconciledCount: number;
  readonly blankCount: number;
  readonly cancelledCount: number;
  readonly postDatedCount: number;
  readonly outOfRangeCount: number;
  readonly totalInRangeLeaves: number;
  readonly unreconciledAmount: string;
  readonly reconciledAmount: string;
  readonly postDatedAmount: string;
  readonly outOfRangeAmount: string;
}

export interface ChequeBookRegisterSummaryDto {
  readonly chequeBookId: string;
  readonly bookName: string;
  readonly bankLedgerId: string;
  readonly bankLedgerName: string;
  readonly prefix: string | null;
  readonly fromNumber: number;
  readonly toNumber: number;
  readonly totalLeaves: number;
  readonly availableCount: number;
  readonly unreconciledCount: number;
  readonly reconciledCount: number;
  readonly blankCount: number;
  readonly cancelledCount: number;
  readonly postDatedCount: number;
}

export interface ChequeRegisterEntryDto {
  readonly leafId: string | null;
  readonly chequeBookId: string | null;
  readonly bookName: string | null;
  readonly bankLedgerId: string;
  readonly bankLedgerName: string;
  readonly chequeNumber: string;
  readonly leafSeq: number | null;
  readonly registerBucket: ChequeRegisterBucket;
  readonly leafStatus: string;
  readonly journalId: string | null;
  readonly voucherNumber: string | null;
  readonly voucherDate: string | null;
  readonly payeeName: string | null;
  readonly chequeDate: string | null;
  readonly bankersDate: string | null;
  readonly amount: string | null;
  readonly printedAt: string | null;
  readonly cancelReason: string | null;
  readonly cancelledAt: string | null;
  readonly remarks: string | null;
  readonly versionNo: number;
}

export interface ChequeRegisterResponseDto {
  readonly bankLedgerId: string | null;
  readonly bankLedgerName: string | null;
  readonly buckets: ChequeRegisterBucketCountsDto;
  readonly chequeBooks: readonly ChequeBookRegisterSummaryDto[];
  readonly entries: readonly ChequeRegisterEntryDto[];
}

export interface ChequeRegisterQuery {
  readonly bankLedgerId?: string | null;
  readonly chequeBookId?: string | null;
  readonly statusBucket?: ChequeRegisterBucket | 'ALL' | null;
  readonly search?: string | null;
  readonly fromNumber?: string | null;
  readonly toNumber?: string | null;
  readonly minAmount?: string | null;
  readonly maxAmount?: string | null;
  readonly fromDate?: string | null;
  readonly toDate?: string | null;
}

export interface UpdateChequeLeafStatusRequest {
  readonly status: 'BLANK' | 'CANCELLED' | 'BLANK_CANCELLED' | 'SPOILED';
  readonly reason: string;
}

export interface ChequePrintConfigDto {
  readonly companyId?: string | null;
  readonly bankLedgerId?: string | null;
  readonly bankLedgerName?: string | null;
  readonly templateCode: ChequePrintTemplateCode | string;
  readonly widthMm: string;
  readonly heightMm: string;
  readonly crossAccountPayee: boolean;
  readonly crossText: string;
  readonly printCompanyName: boolean;
  readonly signatoryLabel: string;
  readonly payeeXMm: string;
  readonly payeeYMm: string;
  readonly dateXMm: string;
  readonly dateYMm: string;
  readonly dateBoxSpacingMm: string;
  readonly amountWordsXMm: string;
  readonly amountWordsYMm: string;
  readonly amountWordsLine2YMm: string;
  readonly amountFiguresXMm: string;
  readonly amountFiguresYMm: string;
  readonly fontSizePt: string;
  readonly versionNo?: number;
  readonly updatedAt?: string | null;
}

export interface UpsertChequePrintConfigRequest {
  readonly templateCode: string;
  readonly widthMm: string;
  readonly heightMm: string;
  readonly crossAccountPayee: boolean;
  readonly crossText: string;
  readonly printCompanyName: boolean;
  readonly signatoryLabel: string;
  readonly payeeXMm: string;
  readonly payeeYMm: string;
  readonly dateXMm: string;
  readonly dateYMm: string;
  readonly dateBoxSpacingMm: string;
  readonly amountWordsXMm: string;
  readonly amountWordsYMm: string;
  readonly amountWordsLine2YMm: string;
  readonly amountFiguresXMm: string;
  readonly amountFiguresYMm: string;
  readonly fontSizePt: string;
}

export interface ChequePendingPrintDto {
  readonly journalId: string;
  readonly leafId: string | null;
  readonly bankLedgerId: string;
  readonly bankLedgerName: string;
  readonly voucherNumber: string;
  readonly voucherDate: string;
  readonly chequeNumber: string;
  readonly chequeDate: string | null;
  readonly payeeName: string;
  readonly amount: string;
  readonly amountInWords: string;
  readonly printed: boolean;
  readonly printedAt: string | null;
  readonly postDated: boolean;
  readonly reconciliationStatus: string;
}

export interface ChequePrintPdfRequest {
  readonly bankLedgerId: string;
  readonly journalIds?: readonly string[];
  readonly leafIds?: readonly string[];
  readonly omitDate?: boolean;
  readonly stampPrinted?: boolean;
  readonly overrideConfig?: UpsertChequePrintConfigRequest | null;
}

// ---------------------------------------------------------------------------
// 2. Bank Statement Import, Auto-BRS, Potential Matches & Create Voucher
// ---------------------------------------------------------------------------

export interface ImportBankStatementRequest {
  readonly bankLedgerId: string;
  readonly fileName: string;
  readonly sourceFormat: BankStatementFormat;
  readonly rawContent?: string | null;
  readonly base64Content?: string | null;
  readonly statementFromDate?: string | null;
  readonly statementToDate?: string | null;
  readonly openingBalance?: string | null;
  readonly closingBalance?: string | null;
}

export interface BankStatementImportResponse {
  readonly id?: string;
  readonly statementImportId: string;
  readonly bankLedgerId: string;
  readonly fileName: string;
  readonly sourceFormat: BankStatementFormat;
  readonly statementFromDate?: string | null;
  readonly statementToDate?: string | null;
  readonly openingBalance?: string | null;
  readonly closingBalance?: string | null;
  readonly totalLines?: number;
  readonly importedLinesCount: number;
  readonly matchedLines?: number;
  readonly duplicateDetected?: boolean;
  readonly existingImportId?: string | null;
  readonly runningBalanceMismatchCount?: number;
  readonly fileSha256Hex?: string | null;
}

export interface BankLedgerBrsOverviewDto {
  readonly bankLedgerId: string;
  readonly bankLedgerName: string;
  readonly groupName: string;
  readonly bankIfscCode: string | null;
  readonly bankName: string | null;
  readonly bankBranch: string | null;
  readonly asOfDate: string;
  readonly balanceAsPerCompanyBooks: string;
  readonly amountsNotReflectedInBankDr: string;
  readonly amountsNotReflectedInBankCr: string;
  readonly balanceAsPerBankComputed: string;
  readonly statementClosingBalance: string;
  readonly differenceAmount: string;
  readonly unreconciledBookCount: number;
  readonly unmatchedStatementLineCount: number;
  readonly suggestedMatchCount: number;
  readonly reconciledCount: number;
}

export interface BrsAllocationRowDto {
  readonly id?: string;
  readonly bankAllocationId: string;
  readonly voucherId?: string | null;
  readonly voucherNumber: string;
  readonly voucherTypeName: string;
  readonly voucherDate: string;
  readonly transactionType: string;
  readonly instrumentNo: string | null;
  readonly instrumentDate: string | null;
  readonly partyOrNarration: string;
  readonly side?: 'DR' | 'CR' | string;
  readonly amount?: string;
  readonly debitAmount: string;
  readonly creditAmount: string;
  readonly bankersDate: string | null;
  readonly reconciliationStatus?: string;
  readonly favouringName?: string | null;
  readonly bankName?: string | null;
  readonly remarks?: string | null;
  readonly transferModeRef?: string | null;
  readonly reconciled?: boolean;
}

export interface BrsStatementLineDto {
  readonly id: string;
  readonly lineNo?: number;
  readonly txnDate?: string | null;
  readonly valueDate: string;
  readonly description: string;
  readonly instrumentNo: string | null;
  readonly utrReference?: string | null;
  readonly debitAmount: string;
  readonly creditAmount: string;
  readonly withdrawalAmount?: string;
  readonly depositAmount?: string;
  readonly runningBalance?: string | null;
  readonly matchStatus?: string;
  readonly createdJournalId?: string | null;
  readonly ignoredReason?: string | null;
}

export interface BrsMatchRowDto {
  readonly id?: string;
  readonly bankAllocationId: string;
  readonly statementLineId: string;
  readonly voucherNumber: string;
  readonly instrumentNo: string | null;
  readonly amount: string;
  readonly bankersDate: string;
  readonly matchMethod?: string;
  readonly matchConfidence: string;
  readonly matchState?: string;
  readonly confidenceScore?: string;
  readonly rejectedReason?: string | null;
}

export interface BrsSummaryDto {
  readonly bankLedgerId: string;
  readonly bankLedgerName: string;
  readonly asOfDate?: string;
  readonly fromDate?: string | null;
  readonly toDate?: string | null;
  readonly balanceAsPerCompanyBooks: string;
  readonly amountsNotReflectedInBankDr: string;
  readonly amountsNotReflectedInBankCr: string;
  readonly balanceAsPerBankComputed: string;
  readonly statementClosingBalance: string;
  readonly differenceAmount?: string;
  readonly includeReconciled?: boolean;
  readonly showRemarks?: boolean;
  readonly showFavouringName?: boolean;
  readonly unreconciledAllocations: readonly BrsAllocationRowDto[];
  readonly reconciledAllocations?: readonly BrsAllocationRowDto[];
  readonly allocations?: readonly BrsAllocationRowDto[];
  readonly unmatchedStatementLines: readonly BrsStatementLineDto[];
  readonly matches: readonly BrsMatchRowDto[];
}

export interface BrsSummaryQueryOptions {
  readonly fromDate?: string | null;
  readonly toDate?: string | null;
  readonly includeReconciled?: boolean;
  readonly includeUnreconciled?: boolean;
  readonly showRemarks?: boolean;
  readonly showFavouringName?: boolean;
}

export interface AutoMatchBrsRequest {
  readonly bankLedgerId: string;
  readonly statementImportId?: string | null;
  readonly dateWindowDays: number;
  readonly dateToleranceDays?: number;
  readonly stageProbableAsSuggested?: boolean;
}

export interface AutoMatchBrsResponse {
  readonly matchedCount: number;
  readonly remainingUnreconciledCount: number;
  readonly summary?: BrsSummaryDto | null;
  readonly exactMatchedCount?: number;
  readonly probableSuggestedCount?: number;
}

export interface ManualReconcileRequest {
  readonly bankAllocationId: string;
  readonly bankersDate: string | null;
  readonly statementLineId?: string | null;
  readonly clearBankDate?: boolean;
  readonly asOfDate?: string | null;
  readonly includeReconciled?: boolean;
}

export interface BrsPotentialMatchItemDto {
  readonly matchId: string;
  readonly bankAllocationId: string;
  readonly statementLineId: string;
  readonly voucherId: string | null;
  readonly voucherNumber: string;
  readonly voucherTypeName: string;
  readonly voucherDate: string;
  readonly statementTxnDate: string;
  readonly bankersDate: string | null;
  readonly dayDelta: number;
  readonly bookInstrumentNo: string | null;
  readonly statementInstrumentNo: string | null;
  readonly utrReference: string | null;
  readonly partyOrNarration: string;
  readonly statementDescription: string;
  readonly side: string;
  readonly amount: string;
  readonly matchMethod: string;
  readonly matchState: string;
  readonly confidenceScore: string;
  readonly rejectedReason: string | null;
}

export interface BrsPotentialMatchesSummaryDto {
  readonly bankLedgerId: string;
  readonly bankLedgerName: string;
  readonly asOfDate: string;
  readonly exactCount: number;
  readonly exactTotalAmount: string;
  readonly exactMatches: readonly BrsPotentialMatchItemDto[];
  readonly probableCount: number;
  readonly probableTotalAmount: string;
  readonly probableMatches: readonly BrsPotentialMatchItemDto[];
  readonly unmatchedBankCount: number;
  readonly unmatchedBankWithdrawalTotal: string;
  readonly unmatchedBankDepositTotal: string;
  readonly unmatchedInBank: readonly BrsStatementLineDto[];
  readonly unmatchedBooksCount: number;
  readonly unmatchedBooksDrTotal: string;
  readonly unmatchedBooksCrTotal: string;
  readonly unmatchedInBooks: readonly BrsAllocationRowDto[];
}

export interface BrsCounterpartyAllocationInput {
  readonly ledgerId: string;
  readonly amount: string;
  readonly lineNarration?: string | null;
  readonly billAllocations?: readonly BillAllocationDto[];
  readonly costAllocations?: readonly CostAllocationDto[];
}

export interface CreateVoucherFromBankLinesRequest {
  readonly bankLedgerId: string;
  readonly statementLineIds: readonly string[];
  readonly voucherTypeName: 'Payment' | 'Receipt' | 'Contra';
  readonly voucherDate?: string | null;
  readonly narration?: string | null;
  readonly allocations: readonly BrsCounterpartyAllocationInput[];
}

export interface CreateVoucherFromBankLinesResponse {
  readonly voucherId: string;
  readonly voucherNumber: string;
  readonly voucherTypeName: string;
  readonly voucherDate: string;
  readonly stampedBankersDate: string;
  readonly consolidatedAmount: string;
  readonly reconciledLineCount: number;
  readonly status: string;
  readonly brsSummary: BrsSummaryDto | null;
}

// ---------------------------------------------------------------------------
// 3. Cash & Cheque Deposit Slips (`GET /deposit-slips`, `PUT .../denominations`)
// ---------------------------------------------------------------------------

export interface ChequeDepositSlipItemDto {
  readonly bankAllocationId: string;
  readonly journalId: string;
  readonly voucherNumber: string;
  readonly voucherDate: string;
  readonly bankLedgerId: string;
  readonly bankLedgerName: string;
  readonly partyName: string;
  readonly counterpartyBankName: string | null;
  readonly instrumentNo: string | null;
  readonly instrumentDate: string | null;
  readonly transactionType: string;
  readonly amount: string;
  readonly reconciliationStatus: string;
  readonly bankersDate: string | null;
}

export interface CashDenominationCounts {
  readonly denom2000: number;
  readonly denom500: number;
  readonly denom200: number;
  readonly denom100: number;
  readonly denom50: number;
  readonly denom20: number;
  readonly denom10: number;
  readonly denom5: number;
  readonly denom2: number;
  readonly denom1: number;
  readonly coinsAmount: string;
}

export interface CashDepositSlipDto extends CashDenominationCounts {
  readonly id: string | null;
  readonly journalId: string;
  readonly voucherNumber: string;
  readonly voucherDate: string;
  readonly bankLedgerId: string;
  readonly bankLedgerName: string;
  readonly depositDate: string | null;
  readonly bankBranch: string | null;
  readonly voucherCashAmount: string;
  readonly totalAmount: string;
  readonly varianceAmount: string;
  readonly denominationsReconciled: boolean;
  readonly remarks: string | null;
  readonly versionNo: number;
}

export interface UpsertCashDepositSlipRequest extends CashDenominationCounts {
  readonly bankLedgerId?: string | null;
  readonly depositDate?: string | null;
  readonly bankBranch?: string | null;
  readonly remarks?: string | null;
}

export interface DepositSlipListResponseDto {
  readonly type: DepositSlipType;
  readonly bankLedgerId: string | null;
  readonly bankLedgerName: string | null;
  readonly fromDate: string | null;
  readonly toDate: string | null;
  readonly totalAmount: string;
  readonly totalCount: number;
  readonly chequeItems: readonly ChequeDepositSlipItemDto[];
  readonly cashItems: readonly CashDepositSlipDto[];
}

export const CASH_DENOMINATION_SPECS: readonly {
  readonly key: Exclude<keyof CashDenominationCounts, 'coinsAmount'>;
  readonly faceValue: bigint;
  readonly label: string;
}[] = Object.freeze([
  { key: 'denom2000', faceValue: 2000n, label: '₹ 2,000' },
  { key: 'denom500', faceValue: 500n, label: '₹ 500' },
  { key: 'denom200', faceValue: 200n, label: '₹ 200' },
  { key: 'denom100', faceValue: 100n, label: '₹ 100' },
  { key: 'denom50', faceValue: 50n, label: '₹ 50' },
  { key: 'denom20', faceValue: 20n, label: '₹ 20' },
  { key: 'denom10', faceValue: 10n, label: '₹ 10' },
  { key: 'denom5', faceValue: 5n, label: '₹ 5' },
  { key: 'denom2', faceValue: 2n, label: '₹ 2' },
  { key: 'denom1', faceValue: 1n, label: '₹ 1' },
]);

/**
 * Pure `ExactDecimal` (`bigint`) Cash Denomination total & variance computation (`MCJ1-DATA-01`).
 * Never uses IEEE-754 floating-point arithmetic.
 */
export function computeCashDenominationSubtotal(faceValue: bigint, count: number): string {
  const safeCount = Number.isFinite(count) && count > 0 ? BigInt(Math.trunc(count)) : 0n;
  return ExactDecimal.fromInt(faceValue * safeCount, 2).toWireString(2);
}

export function computeCashDenominationTotal(counts: CashDenominationCounts): string {
  let noteSum = ExactDecimal.zero(2);
  for (const spec of CASH_DENOMINATION_SPECS) {
    const rawCount = counts[spec.key];
    const safeCount = Number.isFinite(rawCount) && rawCount > 0 ? BigInt(Math.trunc(rawCount)) : 0n;
    if (safeCount > 0n) {
      noteSum = noteSum.add(ExactDecimal.fromInt(spec.faceValue * safeCount, 2), 2);
    }
  }
  const coins = ExactDecimal.tryParse(counts.coinsAmount || '0.00', 2, 'HALF_UP') ?? ExactDecimal.zero(2);
  const nonNegCoins = coins.unscaled < 0n ? ExactDecimal.zero(2) : coins;
  return noteSum.add(nonNegCoins, 2).toWireString(2);
}

export function computeCashDenominationVariance(
  voucherCashAmount: string,
  counts: CashDenominationCounts,
): {
  readonly totalAmount: string;
  readonly varianceAmount: string;
  readonly isReconciled: boolean;
  readonly hasNegativeCount: boolean;
} {
  let hasNegativeCount = false;
  for (const spec of CASH_DENOMINATION_SPECS) {
    if (counts[spec.key] < 0) {
      hasNegativeCount = true;
    }
  }
  const parsedCoins = ExactDecimal.tryParse(counts.coinsAmount || '0.00', 2, 'HALF_UP');
  if (parsedCoins && parsedCoins.unscaled < 0n) {
    hasNegativeCount = true;
  }
  const totalAmount = computeCashDenominationTotal(counts);
  const vch = ExactDecimal.tryParse(voucherCashAmount || '0.00', 2, 'HALF_UP') ?? ExactDecimal.zero(2);
  const tot = ExactDecimal.tryParse(totalAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
  const diff = vch.sub(tot, 2);
  return {
    totalAmount,
    varianceAmount: diff.toWireString(2),
    isReconciled: !hasNegativeCount && diff.unscaled === 0n,
    hasNegativeCount,
  };
}

// ---------------------------------------------------------------------------
// 4. Post-Dated Summary & Regularize PDC (`GET /post-dated-summary`, `POST .../regularize`)
// ---------------------------------------------------------------------------

export interface PostDatedLedgerBalanceDto {
  readonly ledgerId: string;
  readonly ledgerName: string;
  readonly groupName: string;
  readonly currentBookBalance: string;
  readonly pendingPdcDr: string;
  readonly pendingPdcCr: string;
  readonly projectedBalance: string;
  readonly pdcCount: number;
}

export interface PostDatedVoucherRowDto {
  readonly voucherId: string;
  readonly voucherNumber: string;
  readonly voucherTypeName: string;
  readonly voucherDate: string;
  readonly effectiveDate: string | null;
  readonly bankOrCashLedgerId: string | null;
  readonly bankOrCashLedgerName: string;
  readonly partyLedgerId: string | null;
  readonly partyLedgerName: string;
  readonly instrumentNo: string | null;
  readonly debitAmount: string;
  readonly creditAmount: string;
  readonly runningProjectedBalance: string;
  readonly maturityStatus: string;
  readonly narration: string | null;
}

export interface PostDatedSummaryDto {
  readonly ledgerId: string | null;
  readonly ledgerName: string | null;
  readonly asOfDate: string;
  readonly fromDate: string | null;
  readonly toDate: string | null;
  readonly statusFilter: PostDatedStatusFilter | string;
  readonly currentBookBalance: string;
  readonly pendingPdcDr: string;
  readonly pendingPdcCr: string;
  readonly projectedBalance: string;
  readonly totalPdcCount: number;
  readonly perLedgerSummaries: readonly PostDatedLedgerBalanceDto[];
  readonly vouchers: readonly PostDatedVoucherRowDto[];
}

export interface RegularizePdcRequest {
  readonly effectivePostingDate?: string | null;
  readonly narration?: string | null;
}

export interface RegularizePdcResponse {
  readonly voucherId: string;
  readonly voucherNumber: string;
  readonly voucherTypeName: string;
  readonly effectivePostingDate: string;
  readonly status: string;
  readonly isPostDated: boolean;
  readonly updatedChequeLeafCount: number;
  readonly totalDebit: string;
  readonly totalCredit: string;
}

// ---------------------------------------------------------------------------
// 5. Docs-by-Ira OCR Document Staging (`GET|POST|PUT /banking/ocr-staging/documents`)
// ---------------------------------------------------------------------------

export interface OcrLineItemDto {
  readonly description: string;
  readonly hsnSacCode: string;
  readonly quantity: string;
  readonly rate: string;
  readonly taxableValue: string;
  readonly gstRatePct: string;
  readonly taxAmount: string;
}

export interface OcrStagedDocumentDto {
  readonly id: string;
  readonly fileName: string;
  readonly contentType?: string | null;
  readonly documentType: 'PURCHASE_INVOICE' | 'EXPENSE_RECEIPT' | 'SALES_INVOICE';
  readonly targetVoucherCategory?: string | null;
  readonly supplierName: string;
  readonly supplierGstin: string | null;
  readonly invoiceNumber: string;
  readonly invoiceDate: string;
  readonly taxableAmount: string;
  readonly taxAmount: string;
  readonly cgstAmount?: string;
  readonly sgstAmount?: string;
  readonly igstAmount?: string;
  readonly cessAmount?: string;
  readonly totalAmount: string;
  readonly confidencePct: string;
  readonly reviewStatus: OcrReviewStatus;
  readonly mappedPartyLedgerId?: string | null;
  readonly convertedVoucherId?: string | null;
  readonly promotedJournalId?: string | null;
  readonly versionNo?: number;
  readonly ocrProvider?: string | null;
  readonly lineItems?: readonly OcrLineItemDto[];
  readonly gstinValid?: boolean;
  readonly duplicateWarning?: boolean;
  readonly duplicateOfJournalId?: string | null;
  readonly duplicateOfDocId?: string | null;
  readonly rejectionReason?: string | null;
  readonly conversionMode?: OcrConversionMode | string;
  readonly fileSha256Hex?: string | null;
  readonly externalOcrConnectorEnabled?: boolean;
}

export interface CreateOcrStagedDocRequest {
  readonly fileName: string;
  readonly contentType?: string | null;
  readonly documentType: 'PURCHASE_INVOICE' | 'EXPENSE_RECEIPT' | 'SALES_INVOICE';
  readonly targetVoucherCategory?: string | null;
  readonly supplierName: string;
  readonly supplierGstin?: string | null;
  readonly invoiceNumber: string;
  readonly invoiceDate: string;
  readonly taxableAmount: string;
  readonly taxAmount: string;
  readonly cgstAmount?: string | null;
  readonly sgstAmount?: string | null;
  readonly igstAmount?: string | null;
  readonly cessAmount?: string | null;
  readonly totalAmount: string;
  readonly rawExtractedJson?: string;
  readonly base64Blob?: string | null;
  readonly mappedPartyLedgerId?: string | null;
  readonly useExternalOcrConnector?: boolean;
  readonly lineItems?: readonly OcrLineItemDto[];
}

export interface UpdateOcrStagedDocRequest {
  readonly targetVoucherCategory?: string | null;
  readonly supplierName: string;
  readonly supplierGstin?: string | null;
  readonly invoiceNumber: string;
  readonly invoiceDate: string;
  readonly taxableAmount: string;
  readonly taxAmount: string;
  readonly cgstAmount?: string | null;
  readonly sgstAmount?: string | null;
  readonly igstAmount?: string | null;
  readonly cessAmount?: string | null;
  readonly totalAmount: string;
  readonly mappedPartyLedgerId?: string | null;
  readonly extractedText?: string | null;
  readonly confidencePct?: string | null;
  readonly lineItems?: readonly OcrLineItemDto[];
  readonly versionNo?: number | null;
}

export interface RejectOcrDocumentRequest {
  readonly targetStatus: OcrRejectTargetStatus;
  readonly reason: string;
}

export interface ApproveConvertOcrRequest {
  readonly voucherTypeName?: string;
  readonly partyLedgerId?: string | null;
  readonly expenseOrPurchaseLedgerId?: string | null;
  readonly verifiedTotalAmount: string;
  readonly voucherDate?: string | null;
  readonly narration?: string;
  readonly conversionMode?: OcrConversionMode;
  readonly cgstLedgerId?: string | null;
  readonly sgstLedgerId?: string | null;
  readonly igstLedgerId?: string | null;
  readonly cessLedgerId?: string | null;
  readonly allowDuplicateOverride?: boolean;
  readonly billAllocations?: readonly BillAllocationDto[];
}

export interface ApproveConvertOcrResponse {
  readonly documentId?: string;
  readonly convertedVoucherId: string;
  readonly voucherNumber?: string | null;
  readonly status: string;
  readonly conversionMode?: OcrConversionMode | string;
  readonly voucherStatus?: string;
  readonly ocrDocumentId?: string | null;
}

// ---------------------------------------------------------------------------
// 6. Connected Banking Statement Pull & Payout Instruction Staging (`SUPER_ADMIN`)
// ---------------------------------------------------------------------------

export interface ConnectedBankStatementPullRequest {
  readonly fromDate?: string | null;
  readonly toDate?: string | null;
}

export interface ConnectedBankStatementPullResponse {
  readonly stagingId: string;
  readonly profileId: string;
  readonly providerCode: string;
  readonly environment: string;
  readonly bankLedgerId: string;
  readonly bankLedgerName: string;
  readonly status: string;
  readonly externalReference: string | null;
  readonly sanitisedNote: string | null;
  readonly statementImport: BankStatementImportResponse | null;
}

export interface StageConnectedBankPayoutRequest {
  readonly journalId?: string | null;
  readonly beneficiaryName: string;
  readonly beneficiaryAccountNo: string;
  readonly beneficiaryIfsc: string;
  readonly transferMode: 'NEFT' | 'RTGS' | 'IMPS' | 'UPI';
  readonly amount: string;
  readonly remarks?: string | null;
  readonly dispatchLive?: boolean;
}

export interface ConnectedBankStagingDto {
  readonly id: string;
  readonly companyId: string;
  readonly bankLedgerId: string;
  readonly bankLedgerName: string;
  readonly govProfileId: string;
  readonly providerCode: string;
  readonly operationType: 'STATEMENT_PULL' | 'PAYMENT_INSTRUCTION' | 'BALANCE_INQUIRY' | string;
  readonly journalId: string | null;
  readonly beneficiaryName: string | null;
  readonly beneficiaryAccountMasked: string | null;
  readonly beneficiaryIfsc: string | null;
  readonly transferMode: string | null;
  readonly amount: string | null;
  readonly status: string;
  readonly externalReference: string | null;
  readonly sanitisedNote: string | null;
  readonly createdAt: string | null;
  readonly updatedAt: string | null;
}
