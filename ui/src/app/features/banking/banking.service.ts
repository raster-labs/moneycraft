import { HttpClient, HttpHeaders, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { RuntimeConfigService } from '../../core/http/runtime-config.service';
import { ExactDecimal } from '../../core/money/exact-decimal';
import { CursorPage } from '../masters/masters.models';
import {
  ApproveConvertOcrRequest,
  ApproveConvertOcrResponse,
  AutoMatchBrsRequest,
  AutoMatchBrsResponse,
  BankLedgerBrsOverviewDto,
  BankStatementImportResponse,
  BrsAllocationRowDto,
  BrsMatchRowDto,
  BrsPotentialMatchItemDto,
  BrsPotentialMatchesSummaryDto,
  BrsStatementLineDto,
  BrsSummaryDto,
  BrsSummaryQueryOptions,
  CashDepositSlipDto,
  ChequeBookDto,
  ChequeBookRegisterSummaryDto,
  ChequeDepositSlipItemDto,
  ChequeLeafDto,
  ChequeLeafStatus,
  ChequePendingPrintDto,
  ChequePrintConfigDto,
  ChequePrintPdfRequest,
  ChequeRegisterBucket,
  ChequeRegisterEntryDto,
  ChequeRegisterQuery,
  ChequeRegisterResponseDto,
  ConnectedBankStagingDto,
  ConnectedBankStatementPullRequest,
  ConnectedBankStatementPullResponse,
  CreateChequeBookRequest,
  CreateOcrStagedDocRequest,
  CreateVoucherFromBankLinesRequest,
  CreateVoucherFromBankLinesResponse,
  DepositSlipListResponseDto,
  DepositSlipType,
  EmployeeDto,
  ImportBankStatementRequest,
  ManualReconcileRequest,
  OcrLineItemDto,
  OcrReviewStatus,
  OcrStagedDocumentDto,
  PayrollHeadDto,
  PostDatedLedgerBalanceDto,
  PostDatedStatusFilter,
  PostDatedSummaryDto,
  PostDatedVoucherRowDto,
  RegularizePdcRequest,
  RegularizePdcResponse,
  RejectOcrDocumentRequest,
  StageConnectedBankPayoutRequest,
  UpdateChequeLeafStatusRequest,
  UpdateOcrStagedDocRequest,
  UpsertCashDepositSlipRequest,
  UpsertChequePrintConfigRequest,
} from './banking.models';

function unwrapList<T>(raw: CursorPage<T> | readonly T[] | null | undefined): readonly T[] {
  if (!raw) return [];
  if (Array.isArray(raw)) return raw;
  const page = raw as CursorPage<T>;
  return Array.isArray(page.items) ? page.items : [];
}

function generateIdempotencyKey(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `mc-bnk-${Date.now()}-${Math.floor(Math.random() * 1_000_000)}`;
}

function safeWire(val: unknown): string {
  if (typeof val === 'string' && val.trim().length > 0) {
    const parsed = ExactDecimal.tryParse(val, 6, 'HALF_UP');
    return parsed ? parsed.rescale(2, 'HALF_UP').toWireString(2) : val.trim();
  }
  if (typeof val === 'number' && Number.isFinite(val)) {
    const parsed = ExactDecimal.tryParse(String(val), 6, 'HALF_UP');
    return parsed ? parsed.rescale(2, 'HALF_UP').toWireString(2) : '0.00';
  }
  return '0.00';
}

function safeInt(val: unknown): number {
  const n = typeof val === 'number' ? val : Number.parseInt(String(val ?? 0), 10);
  return Number.isFinite(n) ? Math.trunc(n) : 0;
}

function normalizeAllocationRow(u: Record<string, unknown>, i: number): BrsAllocationRowDto {
  return {
    id: u['id'] ? String(u['id']) : String(u['bankAllocationId'] ?? `alloc-${i}`),
    bankAllocationId: String(u['bankAllocationId'] ?? u['id'] ?? `alloc-${i}`),
    voucherId: u['voucherId'] ? String(u['voucherId']) : null,
    voucherNumber: String(u['voucherNumber'] ?? '1'),
    voucherTypeName: String(u['voucherTypeName'] ?? 'Payment'),
    voucherDate: String(u['voucherDate'] ?? ''),
    transactionType: String(u['transactionType'] ?? 'CHEQUE'),
    instrumentNo: u['instrumentNo'] ? String(u['instrumentNo']) : null,
    instrumentDate: u['instrumentDate'] ? String(u['instrumentDate']) : null,
    partyOrNarration: String(u['partyOrNarration'] ?? u['partyName'] ?? u['narration'] ?? ''),
    side: u['side'] ? String(u['side']) : undefined,
    amount: u['amount'] !== undefined ? safeWire(u['amount']) : undefined,
    debitAmount: safeWire(u['debitAmount']),
    creditAmount: safeWire(u['creditAmount']),
    bankersDate: u['bankersDate'] ? String(u['bankersDate']) : null,
    reconciliationStatus: u['reconciliationStatus'] ? String(u['reconciliationStatus']) : undefined,
    favouringName: u['favouringName'] ? String(u['favouringName']) : null,
    bankName: u['bankName'] ? String(u['bankName']) : null,
    remarks: u['remarks'] ? String(u['remarks']) : null,
    transferModeRef: u['transferModeRef'] ? String(u['transferModeRef']) : null,
    reconciled: u['reconciled'] !== undefined ? Boolean(u['reconciled']) : Boolean(u['bankersDate']),
  };
}

function normalizeStatementLine(s: Record<string, unknown>, i: number): BrsStatementLineDto {
  const debit = safeWire(s['debitAmount'] ?? s['withdrawalAmount']);
  const credit = safeWire(s['creditAmount'] ?? s['depositAmount']);
  return {
    id: String(s['id'] ?? s['statementLineId'] ?? `stmt-${i}`),
    lineNo: s['lineNo'] !== undefined ? safeInt(s['lineNo']) : i + 1,
    txnDate: s['txnDate'] ? String(s['txnDate']) : null,
    valueDate: String(s['valueDate'] ?? s['txnDate'] ?? s['transactionDate'] ?? ''),
    description: String(s['description'] ?? s['narration'] ?? ''),
    instrumentNo: s['instrumentNo'] ? String(s['instrumentNo']) : null,
    utrReference: s['utrReference'] ? String(s['utrReference']) : null,
    debitAmount: debit,
    creditAmount: credit,
    withdrawalAmount: s['withdrawalAmount'] !== undefined ? safeWire(s['withdrawalAmount']) : debit,
    depositAmount: s['depositAmount'] !== undefined ? safeWire(s['depositAmount']) : credit,
    runningBalance:
      s['runningBalance'] !== undefined && s['runningBalance'] !== null
        ? safeWire(s['runningBalance'])
        : null,
    matchStatus: s['matchStatus'] ? String(s['matchStatus']) : 'UNMATCHED',
    createdJournalId: s['createdJournalId'] ? String(s['createdJournalId']) : null,
    ignoredReason: s['ignoredReason'] ? String(s['ignoredReason']) : null,
  };
}

function normalizeBrsSummary(raw: Record<string, unknown>, fallbackBankLedgerId: string): BrsSummaryDto {
  const unrec: BrsAllocationRowDto[] = (
    Array.isArray(raw['unreconciledAllocations'])
      ? (raw['unreconciledAllocations'] as Record<string, unknown>[])
      : []
  ).map(normalizeAllocationRow);

  const rec: BrsAllocationRowDto[] = (
    Array.isArray(raw['reconciledAllocations'])
      ? (raw['reconciledAllocations'] as Record<string, unknown>[])
      : []
  ).map(normalizeAllocationRow);

  const allocs: BrsAllocationRowDto[] = Array.isArray(raw['allocations'])
    ? (raw['allocations'] as Record<string, unknown>[]).map(normalizeAllocationRow)
    : [...unrec, ...rec];

  const unmatched: BrsStatementLineDto[] = (
    Array.isArray(raw['unmatchedStatementLines'])
      ? (raw['unmatchedStatementLines'] as Record<string, unknown>[])
      : []
  ).map(normalizeStatementLine);

  const matches: BrsMatchRowDto[] = (
    Array.isArray(raw['matches']) ? (raw['matches'] as Record<string, unknown>[]) : []
  ).map((m) => ({
    id: m['id'] ? String(m['id']) : undefined,
    bankAllocationId: String(m['bankAllocationId'] ?? ''),
    statementLineId: String(m['statementLineId'] ?? ''),
    voucherNumber: String(m['voucherNumber'] ?? ''),
    instrumentNo: m['instrumentNo'] ? String(m['instrumentNo']) : null,
    amount: safeWire(m['amount']),
    bankersDate: String(m['bankersDate'] ?? ''),
    matchMethod: m['matchMethod'] ? String(m['matchMethod']) : undefined,
    matchConfidence: String(m['matchConfidence'] ?? 'EXACT'),
    matchState: m['matchState'] ? String(m['matchState']) : 'CONFIRMED',
    confidenceScore:
      m['confidenceScore'] !== undefined ? safeWire(m['confidenceScore']) : undefined,
    rejectedReason: m['rejectedReason'] ? String(m['rejectedReason']) : null,
  }));

  const comp = safeWire(raw['balanceAsPerBankComputed']);
  const stmt = safeWire(raw['statementClosingBalance']);
  const computedDiff = (ExactDecimal.tryParse(comp, 2) ?? ExactDecimal.zero(2))
    .sub(ExactDecimal.tryParse(stmt, 2) ?? ExactDecimal.zero(2), 2)
    .abs()
    .toWireString(2);

  return {
    bankLedgerId: String(raw['bankLedgerId'] ?? fallbackBankLedgerId),
    bankLedgerName: String(raw['bankLedgerName'] ?? 'Bank Account'),
    asOfDate: raw['asOfDate'] ? String(raw['asOfDate']) : undefined,
    fromDate: raw['fromDate'] ? String(raw['fromDate']) : null,
    toDate: raw['toDate'] ? String(raw['toDate']) : null,
    balanceAsPerCompanyBooks: safeWire(raw['balanceAsPerCompanyBooks']),
    amountsNotReflectedInBankDr: safeWire(raw['amountsNotReflectedInBankDr']),
    amountsNotReflectedInBankCr: safeWire(raw['amountsNotReflectedInBankCr']),
    balanceAsPerBankComputed: comp,
    statementClosingBalance: stmt,
    differenceAmount:
      raw['differenceAmount'] !== undefined && raw['differenceAmount'] !== null
        ? safeWire(raw['differenceAmount'])
        : computedDiff,
    includeReconciled:
      raw['includeReconciled'] !== undefined ? Boolean(raw['includeReconciled']) : false,
    showRemarks: raw['showRemarks'] !== undefined ? Boolean(raw['showRemarks']) : true,
    showFavouringName:
      raw['showFavouringName'] !== undefined ? Boolean(raw['showFavouringName']) : true,
    unreconciledAllocations: unrec,
    reconciledAllocations: rec,
    allocations: allocs,
    unmatchedStatementLines: unmatched,
    matches,
  };
}

function normalizePotentialMatchItem(raw: Record<string, unknown>): BrsPotentialMatchItemDto {
  return {
    matchId: String(raw['matchId'] ?? raw['id'] ?? ''),
    bankAllocationId: String(raw['bankAllocationId'] ?? ''),
    statementLineId: String(raw['statementLineId'] ?? ''),
    voucherId: raw['voucherId'] ? String(raw['voucherId']) : null,
    voucherNumber: String(raw['voucherNumber'] ?? ''),
    voucherTypeName: String(raw['voucherTypeName'] ?? ''),
    voucherDate: String(raw['voucherDate'] ?? ''),
    statementTxnDate: String(raw['statementTxnDate'] ?? ''),
    bankersDate: raw['bankersDate'] ? String(raw['bankersDate']) : null,
    dayDelta: safeInt(raw['dayDelta']),
    bookInstrumentNo: raw['bookInstrumentNo'] ? String(raw['bookInstrumentNo']) : null,
    statementInstrumentNo: raw['statementInstrumentNo'] ? String(raw['statementInstrumentNo']) : null,
    utrReference: raw['utrReference'] ? String(raw['utrReference']) : null,
    partyOrNarration: String(raw['partyOrNarration'] ?? ''),
    statementDescription: String(raw['statementDescription'] ?? ''),
    side: String(raw['side'] ?? 'CR'),
    amount: safeWire(raw['amount']),
    matchMethod: String(raw['matchMethod'] ?? 'AUTO_EXACT'),
    matchState: String(raw['matchState'] ?? 'CONFIRMED'),
    confidenceScore: safeWire(raw['confidenceScore'] ?? '100.00'),
    rejectedReason: raw['rejectedReason'] ? String(raw['rejectedReason']) : null,
  };
}

function normalizeOcrDoc(raw: Record<string, unknown>, idx: number): OcrStagedDocumentDto {
  const statusRaw = String(raw['reviewStatus'] ?? raw['status'] ?? 'PENDING_REVIEW').toUpperCase();
  const validStatuses: readonly OcrReviewStatus[] = [
    'PENDING_REVIEW',
    'EXTRACTED_PENDING_REVIEW',
    'IN_REVIEW',
    'APPROVED_CONVERTED',
    'REJECTED',
    'REJECTED_DUPLICATE',
    'ARCHIVED',
    'FAILED',
  ];
  const reviewStatus: OcrReviewStatus =
    statusRaw === 'CONVERTED'
      ? 'APPROVED_CONVERTED'
      : (validStatuses as readonly string[]).includes(statusRaw)
        ? (statusRaw as OcrReviewStatus)
        : 'PENDING_REVIEW';

  const docTypeRaw = String(raw['documentType'] ?? 'PURCHASE_INVOICE');
  const documentType: OcrStagedDocumentDto['documentType'] =
    docTypeRaw === 'EXPENSE_RECEIPT' || docTypeRaw === 'SALES_INVOICE'
      ? docTypeRaw
      : 'PURCHASE_INVOICE';

  const lineItems: OcrLineItemDto[] = Array.isArray(raw['lineItems'])
    ? (raw['lineItems'] as Record<string, unknown>[]).map((li) => ({
        description: String(li['description'] ?? ''),
        hsnSacCode: String(li['hsnSacCode'] ?? ''),
        quantity: safeWire(li['quantity'] ?? '1.00'),
        rate: safeWire(li['rate']),
        taxableValue: safeWire(li['taxableValue']),
        gstRatePct: safeWire(li['gstRatePct']),
        taxAmount: safeWire(li['taxAmount']),
      }))
    : [];

  return {
    id: String(raw['id'] ?? `ocr-${idx}`),
    fileName: String(raw['fileName'] ?? 'invoice.pdf'),
    contentType: raw['contentType'] ? String(raw['contentType']) : null,
    documentType,
    targetVoucherCategory: raw['targetVoucherCategory']
      ? String(raw['targetVoucherCategory'])
      : 'PURCHASE',
    supplierName: String(raw['supplierName'] ?? raw['partyName'] ?? ''),
    supplierGstin: raw['supplierGstin'] ? String(raw['supplierGstin']) : null,
    invoiceNumber: String(raw['invoiceNumber'] ?? ''),
    invoiceDate: String(raw['invoiceDate'] ?? ''),
    taxableAmount: safeWire(raw['taxableAmount']),
    taxAmount: safeWire(raw['taxAmount']),
    cgstAmount: safeWire(raw['cgstAmount']),
    sgstAmount: safeWire(raw['sgstAmount']),
    igstAmount: safeWire(raw['igstAmount']),
    cessAmount: safeWire(raw['cessAmount']),
    totalAmount: safeWire(raw['totalAmount']),
    confidencePct: safeWire(raw['confidencePct'] ?? '95.00'),
    reviewStatus,
    mappedPartyLedgerId: raw['mappedPartyLedgerId'] ? String(raw['mappedPartyLedgerId']) : null,
    convertedVoucherId: raw['convertedVoucherId']
      ? String(raw['convertedVoucherId'])
      : raw['promotedJournalId']
        ? String(raw['promotedJournalId'])
        : null,
    promotedJournalId: raw['promotedJournalId'] ? String(raw['promotedJournalId']) : null,
    versionNo: raw['versionNo'] !== undefined ? safeInt(raw['versionNo']) : 1,
    ocrProvider: raw['ocrProvider'] ? String(raw['ocrProvider']) : 'LOCAL_MANUAL',
    lineItems,
    gstinValid: raw['gstinValid'] !== undefined ? Boolean(raw['gstinValid']) : true,
    duplicateWarning: Boolean(raw['duplicateWarning']),
    duplicateOfJournalId: raw['duplicateOfJournalId'] ? String(raw['duplicateOfJournalId']) : null,
    duplicateOfDocId: raw['duplicateOfDocId'] ? String(raw['duplicateOfDocId']) : null,
    rejectionReason: raw['rejectionReason'] ? String(raw['rejectionReason']) : null,
    conversionMode: raw['conversionMode'] ? String(raw['conversionMode']) : 'POSTED',
    fileSha256Hex: raw['fileSha256Hex'] ? String(raw['fileSha256Hex']) : null,
    externalOcrConnectorEnabled: Boolean(raw['externalOcrConnectorEnabled']),
  };
}

function normalizeCashDepositSlip(raw: Record<string, unknown>): CashDepositSlipDto {
  return {
    id: raw['id'] ? String(raw['id']) : null,
    journalId: String(raw['journalId'] ?? ''),
    voucherNumber: String(raw['voucherNumber'] ?? ''),
    voucherDate: String(raw['voucherDate'] ?? ''),
    bankLedgerId: String(raw['bankLedgerId'] ?? ''),
    bankLedgerName: String(raw['bankLedgerName'] ?? 'Bank Account'),
    depositDate: raw['depositDate'] ? String(raw['depositDate']) : null,
    bankBranch: raw['bankBranch'] ? String(raw['bankBranch']) : null,
    voucherCashAmount: safeWire(raw['voucherCashAmount']),
    denom2000: safeInt(raw['denom2000']),
    denom500: safeInt(raw['denom500']),
    denom200: safeInt(raw['denom200']),
    denom100: safeInt(raw['denom100']),
    denom50: safeInt(raw['denom50']),
    denom20: safeInt(raw['denom20']),
    denom10: safeInt(raw['denom10']),
    denom5: safeInt(raw['denom5']),
    denom2: safeInt(raw['denom2']),
    denom1: safeInt(raw['denom1']),
    coinsAmount: safeWire(raw['coinsAmount']),
    totalAmount: safeWire(raw['totalAmount']),
    varianceAmount: safeWire(raw['varianceAmount']),
    denominationsReconciled: Boolean(raw['denominationsReconciled']),
    remarks: raw['remarks'] ? String(raw['remarks']) : null,
    versionNo: safeInt(raw['versionNo']),
  };
}

@Injectable({ providedIn: 'root' })
export class BankingService {
  private readonly http = inject(HttpClient);
  private readonly runtimeConfig = inject(RuntimeConfigService);

  private companyUrl(companyId: string, suffix: string): string {
    return this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}${suffix}`);
  }

  private idempotentHeaders(): HttpHeaders {
    return new HttpHeaders({ 'Idempotency-Key': generateIdempotencyKey() });
  }

  // -------------------------------------------------------------------------
  // Cheque Books, 7-Bucket Cheque Register & CTS-2010 Cheque Printing
  // -------------------------------------------------------------------------

  async listChequeBooks(companyId: string): Promise<readonly ChequeBookDto[]> {
    const body = await firstValueFrom(
      this.http.get<CursorPage<ChequeBookDto> | readonly ChequeBookDto[]>(
        this.companyUrl(companyId, '/banking/cheque-books'),
        { withCredentials: true },
      ),
    );
    return unwrapList(body);
  }

  async createChequeBook(
    companyId: string,
    payload: CreateChequeBookRequest,
  ): Promise<ChequeBookDto> {
    return firstValueFrom(
      this.http.post<ChequeBookDto>(this.companyUrl(companyId, '/banking/cheque-books'), payload, {
        withCredentials: true,
      }),
    );
  }

  async listChequeLeaves(companyId: string, bookId: string): Promise<readonly ChequeLeafDto[]> {
    const body = await firstValueFrom(
      this.http.get<CursorPage<ChequeLeafDto> | readonly ChequeLeafDto[]>(
        this.companyUrl(companyId, `/banking/cheque-books/${encodeURIComponent(bookId)}/leaves`),
        { withCredentials: true },
      ),
    );
    return unwrapList(body);
  }

  async getChequeRegister(
    companyId: string,
    query: ChequeRegisterQuery = {},
  ): Promise<ChequeRegisterResponseDto> {
    let params = new HttpParams();
    if (query.bankLedgerId) params = params.set('bankLedgerId', query.bankLedgerId);
    if (query.chequeBookId) params = params.set('chequeBookId', query.chequeBookId);
    if (query.statusBucket && query.statusBucket !== 'ALL') {
      params = params.set('statusBucket', query.statusBucket);
    }
    if (query.search?.trim()) params = params.set('search', query.search.trim());
    if (query.fromNumber?.trim()) params = params.set('fromNumber', query.fromNumber.trim());
    if (query.toNumber?.trim()) params = params.set('toNumber', query.toNumber.trim());
    if (query.minAmount?.trim()) params = params.set('minAmount', query.minAmount.trim());
    if (query.maxAmount?.trim()) params = params.set('maxAmount', query.maxAmount.trim());
    if (query.fromDate) params = params.set('fromDate', query.fromDate);
    if (query.toDate) params = params.set('toDate', query.toDate);

    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(
        this.companyUrl(companyId, '/banking/cheques/register'),
        { params, withCredentials: true },
      ),
    );
    const b = (raw['buckets'] ?? {}) as Record<string, unknown>;
    const chequeBooks: ChequeBookRegisterSummaryDto[] = Array.isArray(raw['chequeBooks'])
      ? (raw['chequeBooks'] as Record<string, unknown>[]).map((cb) => ({
          chequeBookId: String(cb['chequeBookId'] ?? ''),
          bookName: String(cb['bookName'] ?? ''),
          bankLedgerId: String(cb['bankLedgerId'] ?? ''),
          bankLedgerName: String(cb['bankLedgerName'] ?? ''),
          prefix: cb['prefix'] ? String(cb['prefix']) : null,
          fromNumber: safeInt(cb['fromNumber']),
          toNumber: safeInt(cb['toNumber']),
          totalLeaves: safeInt(cb['totalLeaves']),
          availableCount: safeInt(cb['availableCount']),
          unreconciledCount: safeInt(cb['unreconciledCount']),
          reconciledCount: safeInt(cb['reconciledCount']),
          blankCount: safeInt(cb['blankCount']),
          cancelledCount: safeInt(cb['cancelledCount']),
          postDatedCount: safeInt(cb['postDatedCount']),
        }))
      : [];
    const entries: ChequeRegisterEntryDto[] = Array.isArray(raw['entries'])
      ? (raw['entries'] as Record<string, unknown>[]).map((e) => ({
          leafId: e['leafId'] ? String(e['leafId']) : null,
          chequeBookId: e['chequeBookId'] ? String(e['chequeBookId']) : null,
          bookName: e['bookName'] ? String(e['bookName']) : null,
          bankLedgerId: String(e['bankLedgerId'] ?? ''),
          bankLedgerName: String(e['bankLedgerName'] ?? ''),
          chequeNumber: String(e['chequeNumber'] ?? ''),
          leafSeq: e['leafSeq'] !== null && e['leafSeq'] !== undefined ? safeInt(e['leafSeq']) : null,
          registerBucket: String(e['registerBucket'] ?? 'AVAILABLE') as ChequeRegisterBucket,
          leafStatus: String(e['leafStatus'] ?? 'AVAILABLE'),
          journalId: e['journalId'] ? String(e['journalId']) : null,
          voucherNumber: e['voucherNumber'] ? String(e['voucherNumber']) : null,
          voucherDate: e['voucherDate'] ? String(e['voucherDate']) : null,
          payeeName: e['payeeName'] ? String(e['payeeName']) : null,
          chequeDate: e['chequeDate'] ? String(e['chequeDate']) : null,
          bankersDate: e['bankersDate'] ? String(e['bankersDate']) : null,
          amount: e['amount'] !== null && e['amount'] !== undefined ? safeWire(e['amount']) : null,
          printedAt: e['printedAt'] ? String(e['printedAt']) : null,
          cancelReason: e['cancelReason'] ? String(e['cancelReason']) : null,
          cancelledAt: e['cancelledAt'] ? String(e['cancelledAt']) : null,
          remarks: e['remarks'] ? String(e['remarks']) : null,
          versionNo: safeInt(e['versionNo']),
        }))
      : [];

    return {
      bankLedgerId: raw['bankLedgerId'] ? String(raw['bankLedgerId']) : null,
      bankLedgerName: raw['bankLedgerName'] ? String(raw['bankLedgerName']) : null,
      buckets: {
        availableCount: safeInt(b['availableCount']),
        unreconciledCount: safeInt(b['unreconciledCount']),
        reconciledCount: safeInt(b['reconciledCount']),
        blankCount: safeInt(b['blankCount']),
        cancelledCount: safeInt(b['cancelledCount']),
        postDatedCount: safeInt(b['postDatedCount']),
        outOfRangeCount: safeInt(b['outOfRangeCount']),
        totalInRangeLeaves: safeInt(b['totalInRangeLeaves']),
        unreconciledAmount: safeWire(b['unreconciledAmount']),
        reconciledAmount: safeWire(b['reconciledAmount']),
        postDatedAmount: safeWire(b['postDatedAmount']),
        outOfRangeAmount: safeWire(b['outOfRangeAmount']),
      },
      chequeBooks,
      entries,
    };
  }

  async updateChequeLeafStatus(
    companyId: string,
    leafId: string,
    payload: UpdateChequeLeafStatusRequest,
  ): Promise<ChequeLeafDto> {
    const raw = await firstValueFrom(
      this.http.put<Record<string, unknown>>(
        this.companyUrl(companyId, `/banking/cheques/leaves/${encodeURIComponent(leafId)}/status`),
        payload,
        { withCredentials: true },
      ),
    );
    return {
      id: String(raw['id'] ?? leafId),
      chequeBookId: String(raw['chequeBookId'] ?? ''),
      bankLedgerId: raw['bankLedgerId'] ? String(raw['bankLedgerId']) : null,
      chequeNumber: raw['chequeNumber'] ? String(raw['chequeNumber']) : null,
      leafNumber: String(raw['leafNumber'] ?? raw['chequeNumber'] ?? ''),
      status: String(raw['status'] ?? payload.status) as ChequeLeafStatus,
      cancelReason: raw['cancelReason'] ? String(raw['cancelReason']) : payload.reason,
      cancelledAt: raw['cancelledAt'] ? String(raw['cancelledAt']) : null,
      versionNo: safeInt(raw['versionNo']),
    };
  }

  async listChequePrintPresets(companyId: string): Promise<readonly ChequePrintConfigDto[]> {
    const body = await firstValueFrom(
      this.http.get<readonly ChequePrintConfigDto[]>(
        this.companyUrl(companyId, '/banking/cheques/print-config/presets'),
        { withCredentials: true },
      ),
    );
    return Array.isArray(body) ? body : [];
  }

  async getChequePrintConfig(
    companyId: string,
    bankLedgerId: string,
  ): Promise<ChequePrintConfigDto> {
    return firstValueFrom(
      this.http.get<ChequePrintConfigDto>(
        this.companyUrl(
          companyId,
          `/banking/cheques/print-config/${encodeURIComponent(bankLedgerId)}`,
        ),
        { withCredentials: true },
      ),
    );
  }

  async upsertChequePrintConfig(
    companyId: string,
    bankLedgerId: string,
    payload: UpsertChequePrintConfigRequest,
  ): Promise<ChequePrintConfigDto> {
    return firstValueFrom(
      this.http.put<ChequePrintConfigDto>(
        this.companyUrl(
          companyId,
          `/banking/cheques/print-config/${encodeURIComponent(bankLedgerId)}`,
        ),
        payload,
        { withCredentials: true },
      ),
    );
  }

  async listPendingPrintCheques(
    companyId: string,
    query: {
      readonly bankLedgerId?: string | null;
      readonly printStatus?: 'PENDING' | 'PRINTED' | 'ALL';
      readonly fromDate?: string | null;
      readonly toDate?: string | null;
    } = {},
  ): Promise<readonly ChequePendingPrintDto[]> {
    let params = new HttpParams();
    if (query.bankLedgerId) params = params.set('bankLedgerId', query.bankLedgerId);
    if (query.printStatus) {
      params = params.set('printStatus', query.printStatus);
    }
    if (query.fromDate) params = params.set('fromDate', query.fromDate);
    if (query.toDate) params = params.set('toDate', query.toDate);
    const body = await firstValueFrom(
      this.http.get<readonly ChequePendingPrintDto[]>(
        this.companyUrl(companyId, '/banking/cheques/pending-print'),
        { params, withCredentials: true },
      ),
    );
    return Array.isArray(body) ? body : [];
  }

  async printChequePdf(companyId: string, payload: ChequePrintPdfRequest): Promise<Blob> {
    return firstValueFrom(
      this.http.post(this.companyUrl(companyId, '/banking/cheques/print-pdf'), payload, {
        responseType: 'blob',
        withCredentials: true,
      }),
    );
  }

  // -------------------------------------------------------------------------
  // Auto-BRS Statement Import, All-Banks Summary, Potential Matches & Create Voucher
  // -------------------------------------------------------------------------

  async importBankStatement(
    companyId: string,
    payload: ImportBankStatementRequest,
  ): Promise<BankStatementImportResponse> {
    const raw = await firstValueFrom(
      this.http.post<Record<string, unknown>>(
        this.companyUrl(companyId, '/banking/statements/import'),
        payload,
        { headers: this.idempotentHeaders(), withCredentials: true },
      ),
    );
    return {
      id: raw['id'] ? String(raw['id']) : undefined,
      statementImportId: String(raw['statementImportId'] ?? raw['id'] ?? ''),
      bankLedgerId: String(raw['bankLedgerId'] ?? payload.bankLedgerId),
      fileName: String(raw['fileName'] ?? payload.fileName),
      sourceFormat: (raw['sourceFormat'] as BankStatementImportResponse['sourceFormat']) ?? payload.sourceFormat,
      statementFromDate: raw['statementFromDate'] ? String(raw['statementFromDate']) : null,
      statementToDate: raw['statementToDate'] ? String(raw['statementToDate']) : null,
      openingBalance:
        raw['openingBalance'] !== undefined && raw['openingBalance'] !== null
          ? safeWire(raw['openingBalance'])
          : null,
      closingBalance:
        raw['closingBalance'] !== undefined && raw['closingBalance'] !== null
          ? safeWire(raw['closingBalance'])
          : null,
      totalLines: raw['totalLines'] !== undefined ? safeInt(raw['totalLines']) : undefined,
      importedLinesCount: Number(raw['importedLinesCount'] ?? raw['totalLines'] ?? raw['lineCount'] ?? 0),
      matchedLines: raw['matchedLines'] !== undefined ? safeInt(raw['matchedLines']) : undefined,
      duplicateDetected: Boolean(raw['duplicateDetected']),
      existingImportId: raw['existingImportId'] ? String(raw['existingImportId']) : null,
      runningBalanceMismatchCount: safeInt(raw['runningBalanceMismatchCount']),
      fileSha256Hex: raw['fileSha256Hex'] ? String(raw['fileSha256Hex']) : null,
    };
  }

  async listAllBanksBrsSummary(
    companyId: string,
    asOfDate?: string | null,
  ): Promise<readonly BankLedgerBrsOverviewDto[]> {
    let params = new HttpParams();
    if (asOfDate) params = params.set('asOfDate', asOfDate);
    const body = await firstValueFrom(
      this.http.get<readonly Record<string, unknown>[]>(
        this.companyUrl(companyId, '/banking/brs/summary'),
        { params, withCredentials: true },
      ),
    );
    return (Array.isArray(body) ? body : []).map((row) => ({
      bankLedgerId: String(row['bankLedgerId'] ?? ''),
      bankLedgerName: String(row['bankLedgerName'] ?? ''),
      groupName: String(row['groupName'] ?? 'Bank Accounts'),
      bankIfscCode: row['bankIfscCode'] ? String(row['bankIfscCode']) : null,
      bankName: row['bankName'] ? String(row['bankName']) : null,
      bankBranch: row['bankBranch'] ? String(row['bankBranch']) : null,
      asOfDate: String(row['asOfDate'] ?? asOfDate ?? ''),
      balanceAsPerCompanyBooks: safeWire(row['balanceAsPerCompanyBooks']),
      amountsNotReflectedInBankDr: safeWire(row['amountsNotReflectedInBankDr']),
      amountsNotReflectedInBankCr: safeWire(row['amountsNotReflectedInBankCr']),
      balanceAsPerBankComputed: safeWire(row['balanceAsPerBankComputed']),
      statementClosingBalance: safeWire(row['statementClosingBalance']),
      differenceAmount: safeWire(row['differenceAmount']),
      unreconciledBookCount: safeInt(row['unreconciledBookCount']),
      unmatchedStatementLineCount: safeInt(row['unmatchedStatementLineCount']),
      suggestedMatchCount: safeInt(row['suggestedMatchCount']),
      reconciledCount: safeInt(row['reconciledCount']),
    }));
  }

  async getBrsSummary(
    companyId: string,
    bankLedgerId: string,
    asOfDate: string,
    options?: BrsSummaryQueryOptions,
  ): Promise<BrsSummaryDto> {
    let params = new HttpParams().set('bankLedgerId', bankLedgerId).set('asOfDate', asOfDate);
    if (options?.fromDate) params = params.set('fromDate', options.fromDate);
    if (options?.toDate) params = params.set('toDate', options.toDate);
    if (options?.includeReconciled !== undefined) {
      params = params.set('includeReconciled', String(options.includeReconciled));
    }
    if (options?.includeUnreconciled !== undefined) {
      params = params.set('includeUnreconciled', String(options.includeUnreconciled));
    }
    if (options?.showRemarks !== undefined) {
      params = params.set('showRemarks', String(options.showRemarks));
    }
    if (options?.showFavouringName !== undefined) {
      params = params.set('showFavouringName', String(options.showFavouringName));
    }
    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(this.companyUrl(companyId, '/banking/brs'), {
        params,
        withCredentials: true,
      }),
    );
    return normalizeBrsSummary(raw, bankLedgerId);
  }

  async autoMatchBrs(
    companyId: string,
    payload: AutoMatchBrsRequest,
  ): Promise<AutoMatchBrsResponse> {
    const raw = await firstValueFrom(
      this.http.post<Record<string, unknown>>(
        this.companyUrl(companyId, '/banking/brs/auto-match'),
        payload,
        { withCredentials: true },
      ),
    );
    return {
      matchedCount: Number(raw['matchedCount'] ?? 0),
      remainingUnreconciledCount: Number(raw['remainingUnreconciledCount'] ?? 0),
      exactMatchedCount:
        raw['exactMatchedCount'] !== undefined ? safeInt(raw['exactMatchedCount']) : undefined,
      probableSuggestedCount:
        raw['probableSuggestedCount'] !== undefined
          ? safeInt(raw['probableSuggestedCount'])
          : undefined,
      summary: raw['summary']
        ? normalizeBrsSummary(raw['summary'] as Record<string, unknown>, payload.bankLedgerId)
        : null,
    };
  }

  async reconcileAllocation(
    companyId: string,
    payload: ManualReconcileRequest,
    fallbackBankLedgerId = '',
  ): Promise<{ readonly summary: BrsSummaryDto | null; readonly raw: Record<string, unknown> }> {
    const raw = await firstValueFrom(
      this.http.put<Record<string, unknown>>(
        this.companyUrl(companyId, '/banking/brs/reconcile'),
        payload,
        { withCredentials: true },
      ),
    );
    const hasSummaryPayload =
      raw &&
      typeof raw === 'object' &&
      ('balanceAsPerCompanyBooks' in raw || 'unreconciledAllocations' in raw);
    return {
      summary: hasSummaryPayload ? normalizeBrsSummary(raw, fallbackBankLedgerId) : null,
      raw: raw ?? {},
    };
  }

  async getPotentialMatches(
    companyId: string,
    bankLedgerId: string,
    asOfDate?: string | null,
  ): Promise<BrsPotentialMatchesSummaryDto> {
    let params = new HttpParams().set('bankLedgerId', bankLedgerId);
    if (asOfDate) params = params.set('asOfDate', asOfDate);
    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(
        this.companyUrl(companyId, '/banking/brs/potential-matches'),
        { params, withCredentials: true },
      ),
    );
    return {
      bankLedgerId: String(raw['bankLedgerId'] ?? bankLedgerId),
      bankLedgerName: String(raw['bankLedgerName'] ?? 'Bank Account'),
      asOfDate: String(raw['asOfDate'] ?? asOfDate ?? ''),
      exactCount: safeInt(raw['exactCount']),
      exactTotalAmount: safeWire(raw['exactTotalAmount']),
      exactMatches: Array.isArray(raw['exactMatches'])
        ? (raw['exactMatches'] as Record<string, unknown>[]).map(normalizePotentialMatchItem)
        : [],
      probableCount: safeInt(raw['probableCount']),
      probableTotalAmount: safeWire(raw['probableTotalAmount']),
      probableMatches: Array.isArray(raw['probableMatches'])
        ? (raw['probableMatches'] as Record<string, unknown>[]).map(normalizePotentialMatchItem)
        : [],
      unmatchedBankCount: safeInt(raw['unmatchedBankCount']),
      unmatchedBankWithdrawalTotal: safeWire(raw['unmatchedBankWithdrawalTotal']),
      unmatchedBankDepositTotal: safeWire(raw['unmatchedBankDepositTotal']),
      unmatchedInBank: Array.isArray(raw['unmatchedInBank'])
        ? (raw['unmatchedInBank'] as Record<string, unknown>[]).map(normalizeStatementLine)
        : [],
      unmatchedBooksCount: safeInt(raw['unmatchedBooksCount']),
      unmatchedBooksDrTotal: safeWire(raw['unmatchedBooksDrTotal']),
      unmatchedBooksCrTotal: safeWire(raw['unmatchedBooksCrTotal']),
      unmatchedInBooks: Array.isArray(raw['unmatchedInBooks'])
        ? (raw['unmatchedInBooks'] as Record<string, unknown>[]).map(normalizeAllocationRow)
        : [],
    };
  }

  async acceptBrsMatch(
    companyId: string,
    matchId: string,
    fallbackBankLedgerId = '',
  ): Promise<BrsSummaryDto> {
    const raw = await firstValueFrom(
      this.http.post<Record<string, unknown>>(
        this.companyUrl(companyId, `/banking/brs/matches/${encodeURIComponent(matchId)}/accept`),
        {},
        { withCredentials: true },
      ),
    );
    return normalizeBrsSummary(raw, fallbackBankLedgerId);
  }

  async rejectBrsMatch(
    companyId: string,
    matchId: string,
    reason: string,
    fallbackBankLedgerId = '',
  ): Promise<BrsSummaryDto> {
    const raw = await firstValueFrom(
      this.http.post<Record<string, unknown>>(
        this.companyUrl(companyId, `/banking/brs/matches/${encodeURIComponent(matchId)}/reject`),
        { reason },
        { withCredentials: true },
      ),
    );
    return normalizeBrsSummary(raw, fallbackBankLedgerId);
  }

  async unmatchBrsMatch(
    companyId: string,
    matchId: string,
    fallbackBankLedgerId = '',
  ): Promise<BrsSummaryDto> {
    const raw = await firstValueFrom(
      this.http.delete<Record<string, unknown>>(
        this.companyUrl(companyId, `/banking/brs/matches/${encodeURIComponent(matchId)}`),
        { withCredentials: true },
      ),
    );
    return normalizeBrsSummary(raw, fallbackBankLedgerId);
  }

  async createVoucherFromBankLines(
    companyId: string,
    payload: CreateVoucherFromBankLinesRequest,
  ): Promise<CreateVoucherFromBankLinesResponse> {
    const raw = await firstValueFrom(
      this.http.post<Record<string, unknown>>(
        this.companyUrl(companyId, '/banking/brs/create-voucher'),
        payload,
        { headers: this.idempotentHeaders(), withCredentials: true },
      ),
    );
    return {
      voucherId: String(raw['voucherId'] ?? ''),
      voucherNumber: String(raw['voucherNumber'] ?? ''),
      voucherTypeName: String(raw['voucherTypeName'] ?? payload.voucherTypeName),
      voucherDate: String(raw['voucherDate'] ?? payload.voucherDate ?? ''),
      stampedBankersDate: String(raw['stampedBankersDate'] ?? ''),
      consolidatedAmount: safeWire(raw['consolidatedAmount']),
      reconciledLineCount: safeInt(raw['reconciledLineCount']),
      status: String(raw['status'] ?? 'POSTED'),
      brsSummary: raw['brsSummary']
        ? normalizeBrsSummary(raw['brsSummary'] as Record<string, unknown>, payload.bankLedgerId)
        : null,
    };
  }

  // -------------------------------------------------------------------------
  // Deposit Slips (Cheque & Cash Denomination Breakdown)
  // -------------------------------------------------------------------------

  async listDepositSlips(
    companyId: string,
    query: {
      readonly type: DepositSlipType;
      readonly bankLedgerId?: string | null;
      readonly fromDate?: string | null;
      readonly toDate?: string | null;
    },
  ): Promise<DepositSlipListResponseDto> {
    let params = new HttpParams().set('type', query.type);
    if (query.bankLedgerId) params = params.set('bankLedgerId', query.bankLedgerId);
    if (query.fromDate) params = params.set('fromDate', query.fromDate);
    if (query.toDate) params = params.set('toDate', query.toDate);
    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(this.companyUrl(companyId, '/banking/deposit-slips'), {
        params,
        withCredentials: true,
      }),
    );
    const chequeItems: ChequeDepositSlipItemDto[] = Array.isArray(raw['chequeItems'])
      ? (raw['chequeItems'] as Record<string, unknown>[]).map((c) => ({
          bankAllocationId: String(c['bankAllocationId'] ?? ''),
          journalId: String(c['journalId'] ?? ''),
          voucherNumber: String(c['voucherNumber'] ?? ''),
          voucherDate: String(c['voucherDate'] ?? ''),
          bankLedgerId: String(c['bankLedgerId'] ?? ''),
          bankLedgerName: String(c['bankLedgerName'] ?? ''),
          partyName: String(c['partyName'] ?? ''),
          counterpartyBankName: c['counterpartyBankName'] ? String(c['counterpartyBankName']) : null,
          instrumentNo: c['instrumentNo'] ? String(c['instrumentNo']) : null,
          instrumentDate: c['instrumentDate'] ? String(c['instrumentDate']) : null,
          transactionType: String(c['transactionType'] ?? 'CHEQUE'),
          amount: safeWire(c['amount']),
          reconciliationStatus: String(c['reconciliationStatus'] ?? 'UNRECONCILED'),
          bankersDate: c['bankersDate'] ? String(c['bankersDate']) : null,
        }))
      : [];
    const cashItems: CashDepositSlipDto[] = Array.isArray(raw['cashItems'])
      ? (raw['cashItems'] as Record<string, unknown>[]).map(normalizeCashDepositSlip)
      : [];
    return {
      type: String(raw['type'] ?? query.type).toUpperCase() === 'CASH' ? 'CASH' : 'CHEQUE',
      bankLedgerId: raw['bankLedgerId'] ? String(raw['bankLedgerId']) : null,
      bankLedgerName: raw['bankLedgerName'] ? String(raw['bankLedgerName']) : null,
      fromDate: raw['fromDate'] ? String(raw['fromDate']) : null,
      toDate: raw['toDate'] ? String(raw['toDate']) : null,
      totalAmount: safeWire(raw['totalAmount']),
      totalCount: safeInt(raw['totalCount']),
      chequeItems,
      cashItems,
    };
  }

  async getCashDepositSlip(companyId: string, journalId: string): Promise<CashDepositSlipDto> {
    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(
        this.companyUrl(
          companyId,
          `/banking/deposit-slips/cash/${encodeURIComponent(journalId)}/denominations`,
        ),
        { withCredentials: true },
      ),
    );
    return normalizeCashDepositSlip(raw);
  }

  async upsertCashDepositSlip(
    companyId: string,
    journalId: string,
    payload: UpsertCashDepositSlipRequest,
  ): Promise<CashDepositSlipDto> {
    const raw = await firstValueFrom(
      this.http.put<Record<string, unknown>>(
        this.companyUrl(
          companyId,
          `/banking/deposit-slips/cash/${encodeURIComponent(journalId)}/denominations`,
        ),
        payload,
        { headers: this.idempotentHeaders(), withCredentials: true },
      ),
    );
    return normalizeCashDepositSlip(raw);
  }

  // -------------------------------------------------------------------------
  // Post-Dated Summary & Regularize PDC
  // -------------------------------------------------------------------------

  async getPostDatedSummary(
    companyId: string,
    query: {
      readonly ledgerId?: string | null;
      readonly fromDate?: string | null;
      readonly toDate?: string | null;
      readonly asOfDate?: string | null;
      readonly status?: PostDatedStatusFilter;
    } = {},
  ): Promise<PostDatedSummaryDto> {
    let params = new HttpParams();
    if (query.ledgerId) params = params.set('ledgerId', query.ledgerId);
    if (query.fromDate) params = params.set('fromDate', query.fromDate);
    if (query.toDate) params = params.set('toDate', query.toDate);
    if (query.asOfDate) params = params.set('asOfDate', query.asOfDate);
    if (query.status && query.status !== 'ALL') params = params.set('status', query.status);

    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(
        this.companyUrl(companyId, '/banking/post-dated-summary'),
        { params, withCredentials: true },
      ),
    );
    const perLedgerSummaries: PostDatedLedgerBalanceDto[] = Array.isArray(raw['perLedgerSummaries'])
      ? (raw['perLedgerSummaries'] as Record<string, unknown>[]).map((pl) => ({
          ledgerId: String(pl['ledgerId'] ?? ''),
          ledgerName: String(pl['ledgerName'] ?? ''),
          groupName: String(pl['groupName'] ?? ''),
          currentBookBalance: safeWire(pl['currentBookBalance']),
          pendingPdcDr: safeWire(pl['pendingPdcDr']),
          pendingPdcCr: safeWire(pl['pendingPdcCr']),
          projectedBalance: safeWire(pl['projectedBalance']),
          pdcCount: safeInt(pl['pdcCount']),
        }))
      : [];
    const vouchers: PostDatedVoucherRowDto[] = Array.isArray(raw['vouchers'])
      ? (raw['vouchers'] as Record<string, unknown>[]).map((v) => ({
          voucherId: String(v['voucherId'] ?? ''),
          voucherNumber: String(v['voucherNumber'] ?? ''),
          voucherTypeName: String(v['voucherTypeName'] ?? ''),
          voucherDate: String(v['voucherDate'] ?? ''),
          effectiveDate: v['effectiveDate'] ? String(v['effectiveDate']) : null,
          bankOrCashLedgerId: v['bankOrCashLedgerId'] ? String(v['bankOrCashLedgerId']) : null,
          bankOrCashLedgerName: String(v['bankOrCashLedgerName'] ?? ''),
          partyLedgerId: v['partyLedgerId'] ? String(v['partyLedgerId']) : null,
          partyLedgerName: String(v['partyLedgerName'] ?? ''),
          instrumentNo: v['instrumentNo'] ? String(v['instrumentNo']) : null,
          debitAmount: safeWire(v['debitAmount']),
          creditAmount: safeWire(v['creditAmount']),
          runningProjectedBalance: safeWire(v['runningProjectedBalance']),
          maturityStatus: String(v['maturityStatus'] ?? 'FUTURE'),
          narration: v['narration'] ? String(v['narration']) : null,
        }))
      : [];

    return {
      ledgerId: raw['ledgerId'] ? String(raw['ledgerId']) : null,
      ledgerName: raw['ledgerName'] ? String(raw['ledgerName']) : null,
      asOfDate: String(raw['asOfDate'] ?? query.asOfDate ?? ''),
      fromDate: raw['fromDate'] ? String(raw['fromDate']) : null,
      toDate: raw['toDate'] ? String(raw['toDate']) : null,
      statusFilter: String(raw['statusFilter'] ?? query.status ?? 'ALL'),
      currentBookBalance: safeWire(raw['currentBookBalance']),
      pendingPdcDr: safeWire(raw['pendingPdcDr']),
      pendingPdcCr: safeWire(raw['pendingPdcCr']),
      projectedBalance: safeWire(raw['projectedBalance']),
      totalPdcCount: safeInt(raw['totalPdcCount']),
      perLedgerSummaries,
      vouchers,
    };
  }

  async regularizePostDatedVoucher(
    companyId: string,
    voucherId: string,
    payload: RegularizePdcRequest = {},
  ): Promise<RegularizePdcResponse> {
    const raw = await firstValueFrom(
      this.http.post<Record<string, unknown>>(
        this.companyUrl(companyId, `/banking/post-dated/${encodeURIComponent(voucherId)}/regularize`),
        payload,
        { headers: this.idempotentHeaders(), withCredentials: true },
      ),
    );
    return {
      voucherId: String(raw['voucherId'] ?? voucherId),
      voucherNumber: String(raw['voucherNumber'] ?? ''),
      voucherTypeName: String(raw['voucherTypeName'] ?? ''),
      effectivePostingDate: String(raw['effectivePostingDate'] ?? payload.effectivePostingDate ?? ''),
      status: String(raw['status'] ?? 'POSTED'),
      isPostDated: Boolean(raw['isPostDated']),
      updatedChequeLeafCount: safeInt(raw['updatedChequeLeafCount']),
      totalDebit: safeWire(raw['totalDebit']),
      totalCredit: safeWire(raw['totalCredit']),
    };
  }

  async cancelVoucher(companyId: string, voucherId: string, reason = 'Cancelled from Post-Dated Summary'): Promise<void> {
    await firstValueFrom(
      this.http.post<unknown>(
        this.companyUrl(companyId, `/vouchers/${encodeURIComponent(voucherId)}/cancel`),
        { reason },
        { headers: this.idempotentHeaders(), withCredentials: true },
      ),
    );
  }

  // -------------------------------------------------------------------------
  // Docs-by-Ira OCR Document Staging
  // -------------------------------------------------------------------------

  async listOcrDocuments(companyId: string): Promise<readonly OcrStagedDocumentDto[]> {
    const body = await firstValueFrom(
      this.http.get<CursorPage<Record<string, unknown>> | readonly Record<string, unknown>[]>(
        this.companyUrl(companyId, '/banking/ocr-staging/documents'),
        { withCredentials: true },
      ),
    );
    return unwrapList(body).map(normalizeOcrDoc);
  }

  async createOcrDocument(
    companyId: string,
    payload: CreateOcrStagedDocRequest,
  ): Promise<OcrStagedDocumentDto> {
    const raw = await firstValueFrom(
      this.http.post<Record<string, unknown>>(
        this.companyUrl(companyId, '/banking/ocr-staging/documents'),
        payload,
        { withCredentials: true },
      ),
    );
    return normalizeOcrDoc(raw, 0);
  }

  async updateOcrDocument(
    companyId: string,
    docId: string,
    payload: UpdateOcrStagedDocRequest,
  ): Promise<OcrStagedDocumentDto> {
    const raw = await firstValueFrom(
      this.http.put<Record<string, unknown>>(
        this.companyUrl(companyId, `/banking/ocr-staging/documents/${encodeURIComponent(docId)}`),
        payload,
        { withCredentials: true },
      ),
    );
    return normalizeOcrDoc(raw, 0);
  }

  async rejectOcrDocument(
    companyId: string,
    docId: string,
    payload: RejectOcrDocumentRequest,
  ): Promise<OcrStagedDocumentDto> {
    const raw = await firstValueFrom(
      this.http.post<Record<string, unknown>>(
        this.companyUrl(
          companyId,
          `/banking/ocr-staging/documents/${encodeURIComponent(docId)}/reject`,
        ),
        payload,
        { withCredentials: true },
      ),
    );
    return normalizeOcrDoc(raw, 0);
  }

  async approveConvertOcrDocument(
    companyId: string,
    docId: string,
    payload: ApproveConvertOcrRequest,
  ): Promise<ApproveConvertOcrResponse> {
    const raw = await firstValueFrom(
      this.http.post<Record<string, unknown>>(
        this.companyUrl(
          companyId,
          `/banking/ocr-staging/documents/${encodeURIComponent(docId)}/approve-convert`,
        ),
        payload,
        { headers: this.idempotentHeaders(), withCredentials: true },
      ),
    );
    return {
      documentId: raw['documentId'] ? String(raw['documentId']) : docId,
      convertedVoucherId: String(raw['convertedVoucherId'] ?? raw['voucherId'] ?? ''),
      voucherNumber: raw['voucherNumber'] ? String(raw['voucherNumber']) : null,
      status: String(raw['status'] ?? 'APPROVED_CONVERTED'),
      conversionMode: raw['conversionMode'] ? String(raw['conversionMode']) : payload.conversionMode ?? 'POSTED',
      voucherStatus: raw['voucherStatus'] ? String(raw['voucherStatus']) : undefined,
      ocrDocumentId: raw['ocrDocumentId'] ? String(raw['ocrDocumentId']) : docId,
    };
  }

  // -------------------------------------------------------------------------
  // Connected Banking Statement Pull & Payout Instruction Staging (`SUPER_ADMIN`)
  // -------------------------------------------------------------------------

  async pullConnectedBankStatement(
    companyId: string,
    profileId: string,
    payload: ConnectedBankStatementPullRequest = {},
  ): Promise<ConnectedBankStatementPullResponse> {
    const raw = await firstValueFrom(
      this.http.post<Record<string, unknown>>(
        this.companyUrl(
          companyId,
          `/banking/connected/${encodeURIComponent(profileId)}/pull-statement`,
        ),
        payload,
        { headers: this.idempotentHeaders(), withCredentials: true },
      ),
    );
    const impRaw = raw['statementImport'] as Record<string, unknown> | null | undefined;
    return {
      stagingId: String(raw['stagingId'] ?? ''),
      profileId: String(raw['profileId'] ?? profileId),
      providerCode: String(raw['providerCode'] ?? ''),
      environment: String(raw['environment'] ?? 'SANDBOX'),
      bankLedgerId: String(raw['bankLedgerId'] ?? ''),
      bankLedgerName: String(raw['bankLedgerName'] ?? ''),
      status: String(raw['status'] ?? 'SANDBOX_SIMULATED'),
      externalReference: raw['externalReference'] ? String(raw['externalReference']) : null,
      sanitisedNote: raw['sanitisedNote'] ? String(raw['sanitisedNote']) : null,
      statementImport: impRaw
        ? {
            statementImportId: String(impRaw['statementImportId'] ?? impRaw['id'] ?? ''),
            bankLedgerId: String(impRaw['bankLedgerId'] ?? raw['bankLedgerId'] ?? ''),
            fileName: String(impRaw['fileName'] ?? 'connected_pull.json'),
            sourceFormat: 'CSV',
            importedLinesCount: safeInt(impRaw['importedLinesCount'] ?? impRaw['totalLines']),
            duplicateDetected: Boolean(impRaw['duplicateDetected']),
          }
        : null,
    };
  }

  async stageConnectedBankPayout(
    companyId: string,
    profileId: string,
    payload: StageConnectedBankPayoutRequest,
  ): Promise<ConnectedBankStagingDto> {
    return firstValueFrom(
      this.http.post<ConnectedBankStagingDto>(
        this.companyUrl(
          companyId,
          `/banking/connected/${encodeURIComponent(profileId)}/stage-payout`,
        ),
        payload,
        { headers: this.idempotentHeaders(), withCredentials: true },
      ),
    );
  }

  async listConnectedBankStaging(
    companyId: string,
    profileId: string,
  ): Promise<readonly ConnectedBankStagingDto[]> {
    const body = await firstValueFrom(
      this.http.get<readonly ConnectedBankStagingDto[]>(
        this.companyUrl(companyId, `/banking/connected/${encodeURIComponent(profileId)}/staging`),
        { withCredentials: true },
      ),
    );
    return Array.isArray(body) ? body : [];
  }

  // -------------------------------------------------------------------------
  // Payroll Masters
  // -------------------------------------------------------------------------

  async listPayrollHeads(companyId: string): Promise<readonly PayrollHeadDto[]> {
    const body = await firstValueFrom(
      this.http.get<CursorPage<PayrollHeadDto> | readonly PayrollHeadDto[]>(
        this.companyUrl(companyId, '/banking/payroll/heads'),
        { withCredentials: true },
      ),
    );
    return unwrapList(body);
  }

  async createPayrollHead(
    companyId: string,
    payload: { readonly name: string; readonly headType: string },
  ): Promise<PayrollHeadDto> {
    return firstValueFrom(
      this.http.post<PayrollHeadDto>(this.companyUrl(companyId, '/banking/payroll/heads'), payload, {
        withCredentials: true,
      }),
    );
  }

  async listEmployees(companyId: string): Promise<readonly EmployeeDto[]> {
    const body = await firstValueFrom(
      this.http.get<CursorPage<EmployeeDto> | readonly EmployeeDto[]>(
        this.companyUrl(companyId, '/banking/payroll/employees'),
        { withCredentials: true },
      ),
    );
    return unwrapList(body);
  }

  async createEmployee(
    companyId: string,
    payload: {
      readonly employeeCode: string;
      readonly displayName: string;
      readonly designation?: string;
      readonly dateOfJoining?: string;
    },
  ): Promise<EmployeeDto> {
    return firstValueFrom(
      this.http.post<EmployeeDto>(
        this.companyUrl(companyId, '/banking/payroll/employees'),
        payload,
        { withCredentials: true },
      ),
    );
  }
}
