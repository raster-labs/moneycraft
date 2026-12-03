import { DOCUMENT } from '@angular/common';
import { HttpClient, HttpErrorResponse, HttpHeaders, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { RuntimeConfigService } from '../../core/http/runtime-config.service';
import { ExactDecimal } from '../../core/money/exact-decimal';
import {
  AccountBookMonthlySummaryDto,
  AccountBookReportDto,
  AccountBookRowDto,
  AccountBookType,
  AgeingBillRowDto,
  AgeingBucketDefinitionDto,
  AgeingBucketTotalsDto,
  AgeingByMode,
  AgeingOnAccountRowDto,
  AgeingPartySummaryDto,
  BalanceSheetFormat,
  BalanceSheetReportDto,
  BillsAgeingReportDto,
  BillsAgeingType,
  CashFlowActivityRowDto,
  CashFlowMonthRowDto,
  CashFlowReportDto,
  CostCentreReportDto,
  CostCentreReportRowDto,
  CostCentreViewMode,
  CostCentreVoucherRowDto,
  DEFAULT_PRINT_CONFIG_REQUEST,
  ExceptionReportDto,
  ExceptionReportRowDto,
  ExceptionReportType,
  FinancialStatementLineDto,
  FundsFlowLineDto,
  FundsFlowMonthRowDto,
  FundsFlowReportDto,
  FundsFlowWorkingCapitalRowDto,
  PrintConfigDto,
  PrintConfigWithEtag,
  PrintOrientation,
  PrintPaperSize,
  PrintableReportType,
  ProfitAndLossReportDto,
  RatioAnalysisItemDto,
  RatioAnalysisReportDto,
  ReportRoundingScale,
  ScheduleIiiEntityFormat,
  ScheduleIiiLineDto,
  ScheduleIiiNoteDto,
  ScheduleIiiReportDto,
  ScheduleIiiRoundingScale,
  ScheduleIiiUnmappedLedgerDto,
  StatementLineKind,
  StatisticsMasterRowDto,
  StatisticsReportDto,
  StatisticsVoucherTypeRowDto,
  StockQueryGodownRowDto,
  StockQueryReportDto,
  TrialBalanceReportDto,
  TrialBalanceRowDto,
  UpdatePrintConfigRequest,
} from './reports.models';

function allocateIdempotencyKey(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `mc-print-${Date.now()}-${Math.floor(Math.random() * 1_000_000)}`;
}

function safeWire(value: unknown, scale = 2): string {
  if (typeof value === 'string' && value.trim().length > 0) {
    const parsed = ExactDecimal.tryParse(value, 6, 'HALF_UP');
    return parsed ? parsed.rescale(scale, 'HALF_UP').toWireString(scale) : value.trim();
  }
  if (typeof value === 'number' && Number.isFinite(value)) {
    const parsed = ExactDecimal.tryParse(String(value), 6, 'HALF_UP');
    return parsed ? parsed.rescale(scale, 'HALF_UP').toWireString(scale) : '0.00';
  }
  return ExactDecimal.zero(scale).toWireString(scale);
}

function normalizeStringMap(raw: unknown, scale = 2): Readonly<Record<string, string>> {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return {};
  }
  const out: Record<string, string> = {};
  for (const [k, v] of Object.entries(raw as Record<string, unknown>)) {
    out[k] = safeWire(v, scale);
  }
  return out;
}

function normalizeTbRow(
  raw: Record<string, unknown>,
  defaultType: 'GROUP' | 'LEDGER',
): TrialBalanceRowDto {
  const hasGroupChildren =
    Array.isArray(raw['children']) ||
    Array.isArray(raw['ledgers']) ||
    Array.isArray(raw['childLedgers']);
  const isExplicitLedger = raw['rowType'] === 'LEDGER' || (Boolean(raw['ledgerId']) && !hasGroupChildren);
  const rowType: 'GROUP' | 'LEDGER' = isExplicitLedger
    ? 'LEDGER'
    : raw['rowType'] === 'GROUP' || Boolean(raw['groupId']) || hasGroupChildren
      ? 'GROUP'
      : defaultType;

  const subGroups = Array.isArray(raw['children'])
    ? (raw['children'] as readonly Record<string, unknown>[]).map((c) => normalizeTbRow(c, 'GROUP'))
    : [];
  const rawLedgers = Array.isArray(raw['ledgers'])
    ? (raw['ledgers'] as readonly Record<string, unknown>[])
    : Array.isArray(raw['childLedgers'])
      ? (raw['childLedgers'] as readonly Record<string, unknown>[])
      : [];
  const childLedgers = rawLedgers.map((c) => normalizeTbRow(c, 'LEDGER'));

  const resolvedId =
    rowType === 'LEDGER'
      ? String(raw['id'] ?? raw['ledgerId'] ?? raw['name'] ?? '')
      : String(raw['id'] ?? raw['groupId'] ?? raw['name'] ?? '');

  return {
    id: resolvedId,
    groupId: rowType === 'GROUP' ? (raw['groupId'] ? String(raw['groupId']) : resolvedId || null) : (raw['groupId'] ? String(raw['groupId']) : null),
    ledgerId: rowType === 'LEDGER' ? (raw['ledgerId'] ? String(raw['ledgerId']) : resolvedId || null) : null,
    ledgerName: raw['ledgerName'] ? String(raw['ledgerName']) : null,
    parentGroupId: raw['parentGroupId']
      ? String(raw['parentGroupId'])
      : rowType === 'LEDGER' && raw['groupId']
        ? String(raw['groupId'])
        : null,
    groupName: raw['groupName'] ? String(raw['groupName']) : null,
    code: raw['code'] ?? raw['aliasCode'] ? String(raw['code'] ?? raw['aliasCode']) : null,
    name: String(raw['name'] ?? raw['groupName'] ?? raw['ledgerName'] ?? raw['particulars'] ?? 'Row'),
    nature: raw['nature'] ? String(raw['nature']) : null,
    rowType,
    depthLevel: typeof raw['depthLevel'] === 'number' ? raw['depthLevel'] : 0,
    openingDebit: safeWire(raw['openingDebit'] ?? raw['openingDr']),
    openingCredit: safeWire(raw['openingCredit'] ?? raw['openingCr']),
    periodDebit: safeWire(raw['periodDebit'] ?? raw['periodDr'] ?? raw['debitTurnover']),
    periodCredit: safeWire(raw['periodCredit'] ?? raw['periodCr'] ?? raw['creditTurnover']),
    closingDebit: safeWire(raw['closingDebit'] ?? raw['closingDr'] ?? raw['debitAmount']),
    closingCredit: safeWire(raw['closingCredit'] ?? raw['closingCr'] ?? raw['creditAmount']),
    children: [...subGroups, ...childLedgers],
  };
}

function normalizeStatementLine(raw: Record<string, unknown>): FinancialStatementLineDto {
  const rawType = String(raw['lineType'] ?? raw['rowType'] ?? raw['type'] ?? 'GROUP').toUpperCase();
  const validKinds: readonly StatementLineKind[] = [
    'GROUP',
    'LEDGER',
    'STOCK',
    'PROFIT_LOSS',
    'FOREX',
    'DIFF',
    'SUBTOTAL',
  ];
  const lineType: StatementLineKind = (validKinds as readonly string[]).includes(rawType)
    ? (rawType as StatementLineKind)
    : 'GROUP';

  const rawChildren = Array.isArray(raw['children'])
    ? raw['children']
    : Array.isArray(raw['subLines'])
      ? raw['subLines']
      : Array.isArray(raw['ledgerLines'])
        ? raw['ledgerLines']
        : [];

  return {
    id: String(
      raw['id'] ?? raw['groupId'] ?? raw['ledgerId'] ?? raw['code'] ?? raw['name'] ?? raw['particulars'] ?? '',
    ),
    lineType,
    code: raw['code'] ? String(raw['code']) : null,
    name: String(raw['name'] ?? raw['particulars'] ?? raw['groupName'] ?? raw['ledgerName'] ?? ''),
    amount: safeWire(raw['amount'] ?? raw['balance'] ?? raw['closingBalance']),
    comparativeAmount:
      raw['comparativeAmount'] !== undefined && raw['comparativeAmount'] !== null
        ? safeWire(raw['comparativeAmount'])
        : null,
    ledgerId: raw['ledgerId']
      ? String(raw['ledgerId'])
      : lineType === 'LEDGER' && raw['id']
        ? String(raw['id'])
        : null,
    groupId: raw['groupId']
      ? String(raw['groupId'])
      : lineType === 'GROUP' && raw['id']
        ? String(raw['id'])
        : null,
    pctOfSales:
      raw['pctOfSales'] !== undefined && raw['pctOfSales'] !== null
        ? safeWire(raw['pctOfSales'])
        : null,
    children: (rawChildren as readonly Record<string, unknown>[]).map(normalizeStatementLine),
  };
}

function normalizeScheduleIiiLine(raw: Record<string, unknown>): ScheduleIiiLineDto {
  return {
    lineCode: String(raw['lineCode'] ?? raw['code'] ?? ''),
    particulars: String(raw['particulars'] ?? raw['name'] ?? raw['label'] ?? ''),
    noteNo:
      raw['noteNo'] !== undefined && raw['noteNo'] !== null && String(raw['noteNo']).length > 0
        ? String(raw['noteNo'])
        : null,
    section: raw['section'] ? String(raw['section']) : null,
    indentLevel: typeof raw['indentLevel'] === 'number' ? raw['indentLevel'] : 0,
    isSubtotal: Boolean(raw['isSubtotal'] ?? raw['subtotal'] ?? raw['isTotal']),
    currentAmount: safeWire(raw['currentAmount'] ?? raw['amount']),
    comparativeAmount: safeWire(raw['comparativeAmount'] ?? raw['priorAmount']),
  };
}

function normalizeScheduleIiiNote(raw: Record<string, unknown>, idx: number): ScheduleIiiNoteDto {
  const rawItems = Array.isArray(raw['items'])
    ? raw['items']
    : Array.isArray(raw['lines'])
      ? raw['lines']
      : [];
  const ledgerIds = Array.isArray(raw['ledgerIds'])
    ? (raw['ledgerIds'] as unknown[]).map((id) => String(id))
    : [];
  return {
    noteNo: String(raw['noteNo'] ?? idx + 1),
    lineCode: String(raw['lineCode'] ?? ''),
    title: String(raw['title'] ?? raw['particulars'] ?? `Note ${idx + 1}`),
    totalAmount: raw['totalAmount'] !== undefined ? safeWire(raw['totalAmount']) : undefined,
    currentTotal: safeWire(raw['currentTotal'] ?? raw['currentAmount'] ?? raw['amount']),
    comparativeTotal: safeWire(raw['comparativeTotal'] ?? raw['comparativeAmount']),
    items: (rawItems as readonly Record<string, unknown>[]).map((it, itemIdx) => ({
      id: String(it['id'] ?? it['ledgerId'] ?? it['groupId'] ?? `note-item-${idx}-${itemIdx}`),
      name: String(it['name'] ?? it['particulars'] ?? it['ledgerName'] ?? ''),
      currentAmount: safeWire(it['currentAmount'] ?? it['amount']),
      comparativeAmount: safeWire(it['comparativeAmount'] ?? it['priorAmount']),
      entityType: it['entityType'] ? String(it['entityType']) : null,
      ledgerId: it['ledgerId'] ? String(it['ledgerId']) : null,
      groupId: it['groupId'] ? String(it['groupId']) : null,
    })),
    ledgerIds,
  };
}

function normalizeAgeingBill(raw: Record<string, unknown>, idx: number): AgeingBillRowDto {
  const pending = safeWire(raw['pendingAmount'] ?? raw['closingBalance'] ?? raw['amount']);
  const ageDays = typeof raw['ageDays'] === 'number' ? raw['ageDays'] : Number(raw['ageDays'] ?? 0);
  const overdueDays =
    typeof raw['overdueDays'] === 'number' ? raw['overdueDays'] : Number(raw['overdueDays'] ?? ageDays);

  let bucket: string = '0_30';
  const rawBucket = String(raw['bucket'] ?? '');
  if (rawBucket === '31_60' || rawBucket === '31-60') bucket = '31_60';
  else if (rawBucket === '61_90' || rawBucket === '61-90') bucket = '61_90';
  else if (rawBucket === 'GT_90' || rawBucket === '>90' || rawBucket === '90+') bucket = 'GT_90';
  else if (rawBucket === '0_30' || rawBucket === '0-30') bucket = '0_30';
  else if (rawBucket.length > 0) bucket = rawBucket;
  else if (ageDays > 90) bucket = 'GT_90';
  else if (ageDays > 60) bucket = '61_90';
  else if (ageDays > 30) bucket = '31_60';

  const dynamicBucketAmounts = normalizeStringMap(
    raw['dynamicBucketAmounts'] ?? raw['dynamicBuckets'],
  );

  return {
    id: String(raw['id'] ?? raw['billAllocationId'] ?? `bill-${idx}`),
    voucherId: raw['voucherId'] ? String(raw['voucherId']) : null,
    ledgerId: String(raw['ledgerId'] ?? raw['partyLedgerId'] ?? ''),
    partyName: String(raw['partyName'] ?? raw['ledgerName'] ?? ''),
    partyGstin: raw['partyGstin'] ? String(raw['partyGstin']) : null,
    billName: String(raw['billName'] ?? raw['refName'] ?? raw['billRef'] ?? ''),
    billDate: String(raw['billDate'] ?? raw['voucherDate'] ?? ''),
    dueDate: String(raw['dueDate'] ?? raw['billDate'] ?? ''),
    ageDays: Number.isFinite(ageDays) ? ageDays : 0,
    overdueDays: Number.isFinite(overdueDays) ? overdueDays : 0,
    bucket,
    originalAmount: safeWire(raw['originalAmount'] ?? pending),
    pendingAmount: pending,
    bucket0To30:
      raw['bucket0To30'] !== undefined
        ? safeWire(raw['bucket0To30'])
        : bucket === '0_30'
          ? pending
          : '0.00',
    bucket31To60:
      raw['bucket31To60'] !== undefined
        ? safeWire(raw['bucket31To60'])
        : bucket === '31_60'
          ? pending
          : '0.00',
    bucket61To90:
      raw['bucket61To90'] !== undefined
        ? safeWire(raw['bucket61To90'])
        : bucket === '61_90'
          ? pending
          : '0.00',
    bucketOver90:
      raw['bucketOver90'] !== undefined
        ? safeWire(raw['bucketOver90'])
        : bucket === 'GT_90'
          ? pending
          : '0.00',
    dynamicBucketAmounts,
  };
}

function normalizeAccountBookRow(
  r: Record<string, unknown>,
  idx: number,
  fallbackType: string,
): AccountBookRowDto {
  const rawChildren = Array.isArray(r['children']) ? (r['children'] as Record<string, unknown>[]) : [];
  return {
    id: String(
      r['id'] ?? r['voucherId'] ?? r['entityId'] ?? r['groupId'] ?? r['ledgerId'] ?? `ab-row-${idx}`,
    ),
    entityId: r['entityId'] ? String(r['entityId']) : r['ledgerId'] ? String(r['ledgerId']) : r['groupId'] ? String(r['groupId']) : null,
    rowType: r['rowType'] ? String(r['rowType']) : null,
    parentGroupId: r['parentGroupId'] ? String(r['parentGroupId']) : null,
    voucherId: r['voucherId'] ? String(r['voucherId']) : null,
    rowDate: String(r['rowDate'] ?? r['voucherDate'] ?? r['date'] ?? ''),
    particulars: String(
      r['particulars'] ?? r['name'] ?? r['partyLedgerName'] ?? r['ledgerName'] ?? r['groupName'] ?? 'Entry',
    ),
    voucherTypeName: String(
      r['voucherTypeName'] ?? r['rowType'] ?? r['parentGroupName'] ?? fallbackType,
    ),
    voucherNumber: String(r['voucherNumber'] ?? r['code'] ?? ''),
    partyGstin: r['partyGstin'] ? String(r['partyGstin']) : null,
    supplierInvoiceNo: r['supplierInvoiceNo'] ? String(r['supplierInvoiceNo']) : null,
    debitAmount: safeWire(
      r['debitAmount'] ?? r['closingDebit'] ?? r['periodDebit'] ?? r['totalDebit'],
    ),
    creditAmount: safeWire(
      r['creditAmount'] ?? r['closingCredit'] ?? r['periodCredit'] ?? r['totalCredit'],
    ),
    closingBalance: safeWire(
      r['runningBalance'] ?? r['closingBalance'] ?? r['closingDebit'] ?? r['balance'],
    ),
    runningSide: r['runningSide'] ? String(r['runningSide']) : null,
    children: rawChildren.map((ch, cIdx) => normalizeAccountBookRow(ch, cIdx, fallbackType)),
    columnAmounts: normalizeStringMap(r['columnAmounts']),
  };
}

function normalizeCostCentreRow(raw: Record<string, unknown>, idx: number): CostCentreReportRowDto {
  const rawChildren = Array.isArray(raw['children'])
    ? (raw['children'] as Record<string, unknown>[])
    : [];
  return {
    entityId: String(
      raw['entityId'] ?? raw['costCentreId'] ?? raw['categoryId'] ?? raw['ledgerId'] ?? `cc-row-${idx}`,
    ),
    rowType: String(raw['rowType'] ?? 'COST_CENTRE'),
    name: String(raw['name'] ?? raw['costCentreName'] ?? raw['categoryName'] ?? 'Cost Centre'),
    categoryId: raw['categoryId'] ? String(raw['categoryId']) : null,
    categoryName: raw['categoryName'] ? String(raw['categoryName']) : null,
    costCentreId: raw['costCentreId'] ? String(raw['costCentreId']) : null,
    costCentreName: raw['costCentreName'] ? String(raw['costCentreName']) : null,
    parentEntityId: raw['parentEntityId'] ? String(raw['parentEntityId']) : null,
    ledgerId: raw['ledgerId'] ? String(raw['ledgerId']) : null,
    groupId: raw['groupId'] ? String(raw['groupId']) : null,
    depthLevel: typeof raw['depthLevel'] === 'number' ? raw['depthLevel'] : 0,
    voucherCount: Number(raw['voucherCount'] ?? 0),
    debitTotal: safeWire(raw['debitTotal']),
    creditTotal: safeWire(raw['creditTotal']),
    closingBalance: safeWire(raw['closingBalance']),
    closingSide: String(raw['closingSide'] ?? 'DR'),
    children: rawChildren.map((c, cIdx) => normalizeCostCentreRow(c, cIdx)),
  };
}

function normalizePrintConfig(raw: Record<string, unknown>, companyId: string): PrintConfigDto {
  const paper = String(raw['paperSize'] ?? DEFAULT_PRINT_CONFIG_REQUEST.paperSize).toUpperCase();
  const validPapers: readonly PrintPaperSize[] = [
    'A4',
    'A5',
    'LETTER',
    'LEGAL',
    'THERMAL_80MM',
    'THERMAL_58MM',
  ];
  const paperSize: PrintPaperSize = (validPapers as readonly string[]).includes(paper)
    ? (paper as PrintPaperSize)
    : 'A4';
  const orientation: PrintOrientation =
    String(raw['orientation'] ?? 'PORTRAIT').toUpperCase() === 'LANDSCAPE'
      ? 'LANDSCAPE'
      : 'PORTRAIT';
  const rawCopies = Number(raw['defaultCopies'] ?? 1);
  return {
    companyId: String(raw['companyId'] ?? companyId),
    paperSize,
    orientation,
    defaultCopies: Number.isFinite(rawCopies) ? Math.min(20, Math.max(1, Math.trunc(rawCopies))) : 1,
    invoiceTitle: String(raw['invoiceTitle'] ?? DEFAULT_PRINT_CONFIG_REQUEST.invoiceTitle),
    purchaseOrderTitle: String(
      raw['purchaseOrderTitle'] ?? DEFAULT_PRINT_CONFIG_REQUEST.purchaseOrderTitle,
    ),
    accentColorHex: String(raw['accentColorHex'] ?? DEFAULT_PRINT_CONFIG_REQUEST.accentColorHex),
    watermarkText: raw['watermarkText'] ? String(raw['watermarkText']) : null,
    companyLogoDataUri: raw['companyLogoDataUri'] ? String(raw['companyLogoDataUri']) : null,
    showCompanyLogo:
      raw['showCompanyLogo'] !== undefined ? Boolean(raw['showCompanyLogo']) : true,
    showBankDetails:
      raw['showBankDetails'] !== undefined ? Boolean(raw['showBankDetails']) : true,
    showHsnSummary: raw['showHsnSummary'] !== undefined ? Boolean(raw['showHsnSummary']) : true,
    showAmountInWords:
      raw['showAmountInWords'] !== undefined ? Boolean(raw['showAmountInWords']) : true,
    showSignedQr: raw['showSignedQr'] !== undefined ? Boolean(raw['showSignedQr']) : true,
    showGstinPan: raw['showGstinPan'] !== undefined ? Boolean(raw['showGstinPan']) : true,
    showNarration: raw['showNarration'] !== undefined ? Boolean(raw['showNarration']) : true,
    bankDetailsOverride: raw['bankDetailsOverride'] ? String(raw['bankDetailsOverride']) : null,
    termsAndConditions: raw['termsAndConditions'] ? String(raw['termsAndConditions']) : null,
    declarationText:
      raw['declarationText'] !== undefined
        ? (raw['declarationText'] ? String(raw['declarationText']) : null)
        : DEFAULT_PRINT_CONFIG_REQUEST.declarationText,
    authorizedSignatoryLabel: String(
      raw['authorizedSignatoryLabel'] ?? DEFAULT_PRINT_CONFIG_REQUEST.authorizedSignatoryLabel,
    ),
    footerNote:
      raw['footerNote'] !== undefined
        ? (raw['footerNote'] ? String(raw['footerNote']) : null)
        : DEFAULT_PRINT_CONFIG_REQUEST.footerNote,
    versionNo: Number(raw['versionNo'] ?? 1),
    updatedBy: raw['updatedBy'] ? String(raw['updatedBy']) : null,
    updatedAt: raw['updatedAt'] ? String(raw['updatedAt']) : null,
  };
}

export class PrintConfigHttpError extends Error {
  constructor(
    public readonly status: number,
    public readonly errorCode: string | null,
    message: string,
  ) {
    super(message);
    this.name = 'PrintConfigHttpError';
  }
}

@Injectable({ providedIn: 'root' })
export class ReportsService {
  private readonly http = inject(HttpClient);
  private readonly runtimeConfig = inject(RuntimeConfigService);
  private readonly document = inject(DOCUMENT);

  /** Tracks last PDF download, print preview, & Excel export for deterministic Vitest assertions. */
  lastDownloadedPdfFilename: string | null = null;
  lastPdfBlobSize = 0;
  lastPrintedPdfFilename: string | null = null;
  lastPrintedPdfBlobSize = 0;
  lastExportedExcelFilename: string | null = null;
  lastExcelBlobSize = 0;

  private companyUrl(companyId: string, suffix: string): string {
    return this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}${suffix}`);
  }

  private triggerBlobDownload(blob: Blob, filename: string): void {
    if (
      typeof URL === 'undefined' ||
      typeof URL.createObjectURL !== 'function' ||
      !this.document?.body ||
      (typeof navigator !== 'undefined' && /jsdom/i.test(navigator.userAgent))
    ) {
      return;
    }
    const objectUrl = URL.createObjectURL(blob);
    try {
      const anchor = this.document.createElement('a');
      anchor.href = objectUrl;
      anchor.download = filename;
      anchor.rel = 'noopener';
      this.document.body.appendChild(anchor);
      anchor.click();
      this.document.body.removeChild(anchor);
    } finally {
      if (typeof URL.revokeObjectURL === 'function') {
        URL.revokeObjectURL(objectUrl);
      }
    }
  }

  triggerPdfDownload(blob: Blob, filename: string): void {
    this.lastDownloadedPdfFilename = filename;
    this.lastPdfBlobSize = blob.size;
    this.triggerBlobDownload(blob, filename);
  }

  triggerPdfPrintPreview(blob: Blob, filename: string): void {
    this.lastPrintedPdfFilename = filename;
    this.lastPrintedPdfBlobSize = blob.size;
    if (
      typeof URL === 'undefined' ||
      typeof URL.createObjectURL !== 'function' ||
      !this.document?.body ||
      (typeof navigator !== 'undefined' && /jsdom/i.test(navigator.userAgent))
    ) {
      return;
    }
    const objectUrl = URL.createObjectURL(blob);
    try {
      const iframe = this.document.createElement('iframe');
      iframe.style.position = 'fixed';
      iframe.style.right = '0';
      iframe.style.bottom = '0';
      iframe.style.width = '0';
      iframe.style.height = '0';
      iframe.style.border = '0';
      iframe.src = objectUrl;
      iframe.onload = () => {
        try {
          iframe.contentWindow?.focus();
          iframe.contentWindow?.print();
        } catch {
          this.document.defaultView?.open(objectUrl, '_blank', 'noopener');
        }
        setTimeout(() => {
          iframe.remove();
          if (typeof URL.revokeObjectURL === 'function') {
            URL.revokeObjectURL(objectUrl);
          }
        }, 60_000);
      };
      this.document.body.appendChild(iframe);
    } catch {
      this.document.defaultView?.open(objectUrl, '_blank', 'noopener');
    }
  }

  // -------------------------------------------------------------------------
  // Persistent Company Print Configuration (`GET / PUT /print-config`)
  // -------------------------------------------------------------------------

  async getPrintConfig(companyId: string): Promise<PrintConfigWithEtag> {
    const resp = await firstValueFrom(
      this.http.get<Record<string, unknown>>(this.companyUrl(companyId, '/print-config'), {
        observe: 'response',
        withCredentials: true,
      }),
    );
    const body = resp.body ?? {};
    const config = normalizePrintConfig(body, companyId);
    const etag = resp.headers.get('ETag') ?? `"v${config.versionNo}"`;
    return { config, etag };
  }

  async updatePrintConfig(
    companyId: string,
    payload: UpdatePrintConfigRequest,
    ifMatchEtag: string,
  ): Promise<PrintConfigWithEtag> {
    const headers = new HttpHeaders()
      .set('If-Match', ifMatchEtag)
      .set('Idempotency-Key', allocateIdempotencyKey());
    try {
      const resp = await firstValueFrom(
        this.http.put<Record<string, unknown>>(
          this.companyUrl(companyId, '/print-config'),
          payload,
          { headers, observe: 'response', withCredentials: true },
        ),
      );
      const body = resp.body ?? {};
      const config = normalizePrintConfig(body, companyId);
      const etag = resp.headers.get('ETag') ?? `"v${config.versionNo}"`;
      return { config, etag };
    } catch (err: unknown) {
      if (err instanceof HttpErrorResponse) {
        const problem = (err.error ?? {}) as Record<string, unknown>;
        const code = typeof problem['errorCode'] === 'string' ? problem['errorCode'] : null;
        const detail =
          typeof problem['detail'] === 'string' && problem['detail'].trim().length > 0
            ? problem['detail']
            : err.status === 412
              ? 'Print configuration was modified in another session (HTTP 412). Reload latest before saving.'
              : err.status === 422
                ? 'Invalid print configuration value (check logo Data URI, accent hex, or copy count).'
                : err.message;
        throw new PrintConfigHttpError(err.status, code, detail);
      }
      throw err;
    }
  }

  // -------------------------------------------------------------------------
  // Financial Statements
  // -------------------------------------------------------------------------

  async getTrialBalance(
    companyId: string,
    query: {
      readonly fromDate: string;
      readonly toDate: string;
      readonly includeOptional?: boolean;
      readonly includePostDated?: boolean;
      readonly roundingScale?: ReportRoundingScale;
    },
  ): Promise<TrialBalanceReportDto> {
    let params = new HttpParams()
      .set('fromDate', query.fromDate)
      .set('toDate', query.toDate)
      .set('includeOptional', String(query.includeOptional ?? false));
    if (query.includePostDated) {
      params = params.set('includePostDated', 'true');
    }
    if (query.roundingScale && query.roundingScale !== 'UNITS' && query.roundingScale !== 'ACTUAL') {
      params = params.set('roundingScale', query.roundingScale);
    }

    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(this.companyUrl(companyId, '/reports/trial-balance'), {
        params,
        withCredentials: true,
      }),
    );

    const groupRows = (
      Array.isArray(raw['groupRows']) ? (raw['groupRows'] as Record<string, unknown>[]) : []
    ).map((r) => normalizeTbRow(r, 'GROUP'));
    const ledgerRows = (
      Array.isArray(raw['ledgerRows']) ? (raw['ledgerRows'] as Record<string, unknown>[]) : []
    ).map((r) => normalizeTbRow(r, 'LEDGER'));

    const closingDr = safeWire(raw['totalClosingDebit']);
    const closingCr = safeWire(raw['totalClosingCredit']);
    const diff = safeWire(raw['differenceAmount']);

    return {
      fromDate: String(raw['fromDate'] ?? query.fromDate),
      toDate: String(raw['toDate'] ?? query.toDate),
      includeOptional: Boolean(raw['includeOptional'] ?? query.includeOptional),
      includePostDated: Boolean(raw['includePostDated'] ?? query.includePostDated ?? false),
      roundingScale: (raw['roundingScale'] as ReportRoundingScale | undefined) ?? query.roundingScale ?? 'UNITS',
      groupRows,
      ledgerRows,
      unadjustedForexDebit: safeWire(raw['unadjustedForexDebit']),
      unadjustedForexCredit: safeWire(raw['unadjustedForexCredit']),
      totalOpeningDebit: safeWire(raw['totalOpeningDebit']),
      totalOpeningCredit: safeWire(raw['totalOpeningCredit']),
      totalPeriodDebit: safeWire(raw['totalPeriodDebit']),
      totalPeriodCredit: safeWire(raw['totalPeriodCredit']),
      totalClosingDebit: closingDr,
      totalClosingCredit: closingCr,
      differenceAmount: diff,
      isBalanced:
        raw['isBalanced'] !== undefined
          ? Boolean(raw['isBalanced'])
          : closingDr === closingCr && (ExactDecimal.tryParse(diff, 2)?.isZero() ?? true),
    };
  }

  async getProfitAndLoss(
    companyId: string,
    query: {
      readonly fromDate: string;
      readonly toDate: string;
      readonly format?: BalanceSheetFormat;
      readonly includeOptional?: boolean;
      readonly includePostDated?: boolean;
      readonly roundingScale?: ReportRoundingScale;
    },
  ): Promise<ProfitAndLossReportDto> {
    let params = new HttpParams()
      .set('fromDate', query.fromDate)
      .set('toDate', query.toDate)
      .set('includeOptional', String(query.includeOptional ?? false));
    if (query.format && query.format !== 'HORIZONTAL') {
      params = params.set('format', query.format);
    }
    if (query.includePostDated) {
      params = params.set('includePostDated', 'true');
    }
    if (query.roundingScale && query.roundingScale !== 'UNITS' && query.roundingScale !== 'ACTUAL') {
      params = params.set('roundingScale', query.roundingScale);
    }

    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(
        this.companyUrl(companyId, '/reports/profit-and-loss'),
        { params, withCredentials: true },
      ),
    );

    return {
      fromDate: String(raw['fromDate'] ?? query.fromDate),
      toDate: String(raw['toDate'] ?? query.toDate),
      format: raw['format'] === 'VERTICAL' ? 'VERTICAL' : (query.format ?? 'HORIZONTAL'),
      roundingScale: (raw['roundingScale'] as ReportRoundingScale | undefined) ?? query.roundingScale ?? 'UNITS',
      includeOptional: Boolean(raw['includeOptional'] ?? query.includeOptional ?? false),
      includePostDated: Boolean(raw['includePostDated'] ?? query.includePostDated ?? false),
      openingStockValue: safeWire(raw['openingStockValue']),
      closingStockValue: safeWire(raw['closingStockValue']),
      salesTotal: safeWire(raw['salesTotal']),
      purchaseTotal: safeWire(raw['purchaseTotal']),
      directExpensesTotal: safeWire(raw['directExpensesTotal']),
      directIncomesTotal: safeWire(raw['directIncomesTotal']),
      indirectExpensesTotal: safeWire(raw['indirectExpensesTotal']),
      indirectIncomesTotal: safeWire(raw['indirectIncomesTotal']),
      tradingDebitLines: (
        Array.isArray(raw['tradingDebitLines'])
          ? (raw['tradingDebitLines'] as Record<string, unknown>[])
          : []
      ).map(normalizeStatementLine),
      tradingCreditLines: (
        Array.isArray(raw['tradingCreditLines'])
          ? (raw['tradingCreditLines'] as Record<string, unknown>[])
          : []
      ).map(normalizeStatementLine),
      tradingTotal: safeWire(raw['tradingTotal']),
      grossProfit: safeWire(raw['grossProfit']),
      grossLoss: safeWire(raw['grossLoss']),
      pnlDebitLines: (
        Array.isArray(raw['pnlDebitLines'])
          ? (raw['pnlDebitLines'] as Record<string, unknown>[])
          : []
      ).map(normalizeStatementLine),
      pnlCreditLines: (
        Array.isArray(raw['pnlCreditLines'])
          ? (raw['pnlCreditLines'] as Record<string, unknown>[])
          : []
      ).map(normalizeStatementLine),
      pnlTotal: safeWire(raw['pnlTotal']),
      netProfit: safeWire(raw['netProfit']),
      netLoss: safeWire(raw['netLoss']),
      signedNetProfit: safeWire(raw['signedNetProfit'] ?? raw['netProfit']),
    };
  }

  async getBalanceSheet(
    companyId: string,
    query: {
      readonly asOfDate: string;
      readonly format?: BalanceSheetFormat;
      readonly includeOptional?: boolean;
      readonly includePostDated?: boolean;
      readonly roundingScale?: ReportRoundingScale;
    },
  ): Promise<BalanceSheetReportDto> {
    const format = query.format ?? 'HORIZONTAL';
    let params = new HttpParams()
      .set('asOfDate', query.asOfDate)
      .set('format', format)
      .set('includeOptional', String(query.includeOptional ?? false));
    if (query.includePostDated) {
      params = params.set('includePostDated', 'true');
    }
    if (query.roundingScale && query.roundingScale !== 'UNITS' && query.roundingScale !== 'ACTUAL') {
      params = params.set('roundingScale', query.roundingScale);
    }

    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(this.companyUrl(companyId, '/reports/balance-sheet'), {
        params,
        withCredentials: true,
      }),
    );

    const totalLiab = safeWire(raw['totalLiabilities']);
    const totalAst = safeWire(raw['totalAssets']);
    const diff = safeWire(raw['differenceAmount']);

    return {
      asOfDate: String(raw['asOfDate'] ?? query.asOfDate),
      format: raw['format'] === 'VERTICAL' ? 'VERTICAL' : format,
      roundingScale: (raw['roundingScale'] as ReportRoundingScale | undefined) ?? query.roundingScale ?? 'UNITS',
      includeOptional: Boolean(raw['includeOptional'] ?? query.includeOptional ?? false),
      includePostDated: Boolean(raw['includePostDated'] ?? query.includePostDated ?? false),
      liabilityLines: (
        Array.isArray(raw['liabilityLines'])
          ? (raw['liabilityLines'] as Record<string, unknown>[])
          : []
      ).map(normalizeStatementLine),
      assetLines: (
        Array.isArray(raw['assetLines'])
          ? (raw['assetLines'] as Record<string, unknown>[])
          : []
      ).map(normalizeStatementLine),
      closingStockValue: safeWire(raw['closingStockValue']),
      profitAndLossBalance: safeWire(raw['profitAndLossBalance']),
      unadjustedForexDebit: safeWire(raw['unadjustedForexDebit']),
      unadjustedForexCredit: safeWire(raw['unadjustedForexCredit']),
      openingBalanceDifference: safeWire(raw['openingBalanceDifference']),
      totalLiabilities: totalLiab,
      totalAssets: totalAst,
      differenceAmount: diff,
      isBalanced:
        raw['isBalanced'] !== undefined
          ? Boolean(raw['isBalanced'])
          : totalLiab === totalAst && (ExactDecimal.tryParse(diff, 2)?.isZero() ?? true),
    };
  }

  async getScheduleIii(
    companyId: string,
    query: {
      readonly asOfDate: string;
      readonly comparativeAsOfDate?: string | null;
      readonly entityFormat?: ScheduleIiiEntityFormat;
      readonly roundingScale?: ScheduleIiiRoundingScale;
      readonly includeOptional?: boolean;
      readonly includePostDated?: boolean;
    },
  ): Promise<ScheduleIiiReportDto> {
    const entityFormat = query.entityFormat ?? 'DIVISION_I';
    const roundingScale = query.roundingScale ?? 'ACTUAL';
    let params = new HttpParams()
      .set('asOfDate', query.asOfDate)
      .set('entityFormat', entityFormat)
      .set('roundingScale', roundingScale);
    if (query.comparativeAsOfDate) {
      params = params.set('comparativeAsOfDate', query.comparativeAsOfDate);
    }
    if (query.includeOptional) {
      params = params.set('includeOptional', 'true');
    }
    if (query.includePostDated) {
      params = params.set('includePostDated', 'true');
    }

    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(this.companyUrl(companyId, '/reports/schedule-iii'), {
        params,
        withCredentials: true,
      }),
    );

    const totalEqLiab = safeWire(raw['totalEquityAndLiabilities']);
    const totalAst = safeWire(raw['totalAssets']);

    const unmappedLedgers: ScheduleIiiUnmappedLedgerDto[] = (
      Array.isArray(raw['unmappedLedgers'])
        ? (raw['unmappedLedgers'] as Record<string, unknown>[])
        : []
    ).map((u) => ({
      ledgerId: String(u['ledgerId'] ?? ''),
      ledgerName: String(u['ledgerName'] ?? ''),
      groupId: u['groupId'] ? String(u['groupId']) : null,
      groupName: String(u['groupName'] ?? ''),
      nature: String(u['nature'] ?? ''),
      fallbackLineCode: String(u['fallbackLineCode'] ?? ''),
      closingAmount: safeWire(u['closingAmount']),
      closingSide: String(u['closingSide'] ?? 'DR'),
    }));

    return {
      asOfDate: String(raw['asOfDate'] ?? query.asOfDate),
      comparativeAsOfDate: raw['comparativeAsOfDate']
        ? String(raw['comparativeAsOfDate'])
        : (query.comparativeAsOfDate ?? null),
      entityFormat: raw['entityFormat'] === 'NCE' ? 'NCE' : entityFormat,
      roundingScale: (raw['roundingScale'] as ScheduleIiiRoundingScale) ?? roundingScale,
      includeOptional: Boolean(raw['includeOptional'] ?? query.includeOptional ?? false),
      includePostDated: Boolean(raw['includePostDated'] ?? query.includePostDated ?? false),
      balanceSheetLines: (
        Array.isArray(raw['balanceSheetLines'])
          ? (raw['balanceSheetLines'] as Record<string, unknown>[])
          : []
      ).map(normalizeScheduleIiiLine),
      statementOfPnlLines: (
        Array.isArray(raw['statementOfPnlLines'])
          ? (raw['statementOfPnlLines'] as Record<string, unknown>[])
          : []
      ).map(normalizeScheduleIiiLine),
      notes: (Array.isArray(raw['notes']) ? (raw['notes'] as Record<string, unknown>[]) : []).map(
        normalizeScheduleIiiNote,
      ),
      unmappedLedgers,
      totalEquityAndLiabilities: totalEqLiab,
      totalAssets: totalAst,
      netProfitForPeriod: safeWire(raw['netProfitForPeriod']),
      isBalanced:
        raw['isBalanced'] !== undefined ? Boolean(raw['isBalanced']) : totalEqLiab === totalAst,
    };
  }

  async exportScheduleIiiExcel(
    companyId: string,
    query: {
      readonly fromDate?: string | null;
      readonly toDate?: string | null;
      readonly asOfDate?: string | null;
      readonly comparativeAsOfDate?: string | null;
      readonly entityFormat?: ScheduleIiiEntityFormat;
      readonly roundingScale?: ScheduleIiiRoundingScale;
      readonly includeOptional?: boolean;
      readonly includePostDated?: boolean;
    },
    filename?: string,
  ): Promise<Blob> {
    let params = new HttpParams()
      .set('entityFormat', query.entityFormat ?? 'DIVISION_I')
      .set('roundingScale', query.roundingScale ?? 'ACTUAL');
    if (query.fromDate) params = params.set('fromDate', query.fromDate);
    if (query.toDate) params = params.set('toDate', query.toDate);
    if (query.asOfDate) params = params.set('asOfDate', query.asOfDate);
    if (query.comparativeAsOfDate) {
      params = params.set('comparativeAsOfDate', query.comparativeAsOfDate);
    }
    if (query.includeOptional) params = params.set('includeOptional', 'true');
    if (query.includePostDated) params = params.set('includePostDated', 'true');

    const blob = await firstValueFrom(
      this.http.get(this.companyUrl(companyId, '/reports/schedule-iii/export-excel'), {
        params,
        responseType: 'blob',
        withCredentials: true,
      }),
    );
    const resolvedName =
      filename ?? `schedule-iii-${query.asOfDate ?? query.toDate ?? 'report'}.xlsx`;
    this.lastExportedExcelFilename = resolvedName;
    this.lastExcelBlobSize = blob.size;
    this.triggerBlobDownload(blob, resolvedName);
    return blob;
  }

  async getCashFlow(
    companyId: string,
    query: {
      readonly fromDate: string;
      readonly toDate: string;
      readonly includeOptional?: boolean;
      readonly includePostDated?: boolean;
      readonly roundingScale?: ReportRoundingScale;
    },
  ): Promise<CashFlowReportDto> {
    let params = new HttpParams().set('fromDate', query.fromDate).set('toDate', query.toDate);
    if (query.includeOptional) params = params.set('includeOptional', 'true');
    if (query.includePostDated) params = params.set('includePostDated', 'true');
    if (query.roundingScale && query.roundingScale !== 'UNITS' && query.roundingScale !== 'ACTUAL') {
      params = params.set('roundingScale', query.roundingScale);
    }

    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(this.companyUrl(companyId, '/reports/cash-flow'), {
        params,
        withCredentials: true,
      }),
    );

    const monthlySummary: CashFlowMonthRowDto[] = (
      Array.isArray(raw['monthlySummary'])
        ? (raw['monthlySummary'] as Record<string, unknown>[])
        : []
    ).map((m) => ({
      monthLabel: String(m['monthLabel'] ?? m['month'] ?? ''),
      fromDate: String(m['fromDate'] ?? ''),
      toDate: String(m['toDate'] ?? ''),
      inflow: safeWire(m['inflow']),
      outflow: safeWire(m['outflow']),
      netFlow: safeWire(m['netFlow']),
      closingBalance: safeWire(m['closingBalance']),
    }));

    const activities: CashFlowActivityRowDto[] = (
      Array.isArray(raw['activities']) ? (raw['activities'] as Record<string, unknown>[]) : []
    ).map((a) => {
      const rawCat = String(a['category'] ?? a['activityType'] ?? 'OPERATING').toUpperCase();
      return {
        category:
          rawCat === 'INVESTING' || rawCat === 'FINANCING' ? rawCat : 'OPERATING',
        particulars: String(a['particulars'] ?? a['name'] ?? ''),
        inflow: safeWire(a['inflow']),
        outflow: safeWire(a['outflow']),
        netFlow: safeWire(a['netFlow']),
        groupId: a['groupId'] ? String(a['groupId']) : null,
      };
    });

    return {
      fromDate: String(raw['fromDate'] ?? query.fromDate),
      toDate: String(raw['toDate'] ?? query.toDate),
      includeOptional: Boolean(raw['includeOptional'] ?? query.includeOptional ?? false),
      includePostDated: Boolean(raw['includePostDated'] ?? query.includePostDated ?? false),
      roundingScale: (raw['roundingScale'] as ReportRoundingScale | undefined) ?? query.roundingScale ?? 'UNITS',
      openingCashAndBank: safeWire(raw['openingCashAndBank']),
      operatingInflow: safeWire(raw['operatingInflow']),
      operatingOutflow: safeWire(raw['operatingOutflow']),
      netOperatingCashFlow: safeWire(raw['netOperatingCashFlow']),
      investingCashFlow: safeWire(raw['investingCashFlow'] ?? raw['netInvestingCashFlow']),
      financingCashFlow: safeWire(raw['financingCashFlow'] ?? raw['netFinancingCashFlow']),
      netCashMovement: safeWire(raw['netCashMovement']),
      closingCashAndBank: safeWire(raw['closingCashAndBank']),
      isReconciled: raw['isReconciled'] !== undefined ? Boolean(raw['isReconciled']) : true,
      monthlySummary,
      activities,
    };
  }

  async getFundsFlow(
    companyId: string,
    query: {
      readonly fromDate: string;
      readonly toDate: string;
      readonly includeOptional?: boolean;
      readonly includePostDated?: boolean;
      readonly roundingScale?: ReportRoundingScale;
    },
  ): Promise<FundsFlowReportDto> {
    let params = new HttpParams().set('fromDate', query.fromDate).set('toDate', query.toDate);
    if (query.includeOptional) params = params.set('includeOptional', 'true');
    if (query.includePostDated) params = params.set('includePostDated', 'true');
    if (query.roundingScale && query.roundingScale !== 'UNITS' && query.roundingScale !== 'ACTUAL') {
      params = params.set('roundingScale', query.roundingScale);
    }

    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(this.companyUrl(companyId, '/reports/funds-flow'), {
        params,
        withCredentials: true,
      }),
    );

    const mapLines = (list: unknown, defaultSide: string): FundsFlowLineDto[] =>
      Array.isArray(list)
        ? (list as Record<string, unknown>[]).map((l, idx) => ({
            id: String(l['id'] ?? `${defaultSide.toLowerCase()}-${idx}`),
            side: String(l['side'] ?? defaultSide),
            particulars: String(l['particulars'] ?? l['name'] ?? ''),
            amount: safeWire(l['amount']),
            groupId: l['groupId'] ? String(l['groupId']) : null,
          }))
        : [];

    const workingCapitalLines: FundsFlowWorkingCapitalRowDto[] = Array.isArray(
      raw['workingCapitalLines'],
    )
      ? (raw['workingCapitalLines'] as Record<string, unknown>[]).map((w) => ({
          groupId: w['groupId'] ? String(w['groupId']) : null,
          section: String(w['section'] ?? 'CURRENT_ASSETS'),
          particulars: String(w['particulars'] ?? w['name'] ?? ''),
          openingAmount: safeWire(w['openingAmount']),
          closingAmount: safeWire(w['closingAmount']),
          changeAmount: safeWire(w['changeAmount']),
          workingCapitalImpact: safeWire(w['workingCapitalImpact']),
        }))
      : [];

    const monthlySummary: FundsFlowMonthRowDto[] = Array.isArray(raw['monthlySummary'])
      ? (raw['monthlySummary'] as Record<string, unknown>[]).map((m) => ({
          monthLabel: String(m['monthLabel'] ?? ''),
          fromDate: String(m['fromDate'] ?? ''),
          toDate: String(m['toDate'] ?? ''),
          openingWorkingCapital: safeWire(m['openingWorkingCapital']),
          closingWorkingCapital: safeWire(m['closingWorkingCapital']),
          workingCapitalChange: safeWire(m['workingCapitalChange']),
          sourcesTotal: safeWire(m['sourcesTotal']),
          applicationsTotal: safeWire(m['applicationsTotal']),
          netFlow: safeWire(m['netFlow']),
        }))
      : [];

    const totalSources = safeWire(raw['totalSources']);
    const totalApplications = safeWire(raw['totalApplications']);

    return {
      fromDate: String(raw['fromDate'] ?? query.fromDate),
      toDate: String(raw['toDate'] ?? query.toDate),
      includeOptional: Boolean(raw['includeOptional'] ?? query.includeOptional ?? false),
      includePostDated: Boolean(raw['includePostDated'] ?? query.includePostDated ?? false),
      roundingScale: (raw['roundingScale'] as ReportRoundingScale | undefined) ?? query.roundingScale ?? 'UNITS',
      openingCurrentAssets: safeWire(raw['openingCurrentAssets']),
      closingCurrentAssets: safeWire(raw['closingCurrentAssets']),
      openingCurrentLiabilities: safeWire(raw['openingCurrentLiabilities']),
      closingCurrentLiabilities: safeWire(raw['closingCurrentLiabilities']),
      openingWorkingCapital: safeWire(raw['openingWorkingCapital']),
      closingWorkingCapital: safeWire(raw['closingWorkingCapital']),
      workingCapitalChange: safeWire(raw['workingCapitalChange']),
      fundsFromOperations: safeWire(raw['fundsFromOperations']),
      totalSources,
      totalApplications,
      differenceAmount: safeWire(raw['differenceAmount']),
      isBalanced:
        raw['isBalanced'] !== undefined ? Boolean(raw['isBalanced']) : totalSources === totalApplications,
      sourcesOfFunds: mapLines(raw['sourcesOfFunds'], 'SOURCE'),
      applicationOfFunds: mapLines(raw['applicationOfFunds'], 'APPLICATION'),
      workingCapitalLines,
      monthlySummary,
    };
  }

  async getRatios(
    companyId: string,
    query: {
      readonly fromDate: string;
      readonly toDate: string;
      readonly includeOptional?: boolean;
      readonly includePostDated?: boolean;
      readonly roundingScale?: ReportRoundingScale;
    },
  ): Promise<RatioAnalysisReportDto> {
    let params = new HttpParams().set('fromDate', query.fromDate).set('toDate', query.toDate);
    if (query.includeOptional) params = params.set('includeOptional', 'true');
    if (query.includePostDated) params = params.set('includePostDated', 'true');
    if (query.roundingScale && query.roundingScale !== 'UNITS' && query.roundingScale !== 'ACTUAL') {
      params = params.set('roundingScale', query.roundingScale);
    }

    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(this.companyUrl(companyId, '/reports/ratios'), {
        params,
        withCredentials: true,
      }),
    );

    const items: RatioAnalysisItemDto[] = Array.isArray(raw['items'])
      ? (raw['items'] as Record<string, unknown>[]).map((it) => ({
          code: String(it['code'] ?? ''),
          label: String(it['label'] ?? ''),
          side: String(it['side'] ?? 'LEFT'),
          value: safeWire(it['value']),
          unit: String(it['unit'] ?? ''),
          groupId: it['groupId'] ? String(it['groupId']) : null,
          route: it['route'] ? String(it['route']) : null,
        }))
      : [];

    return {
      fromDate: String(raw['fromDate'] ?? query.fromDate),
      toDate: String(raw['toDate'] ?? query.toDate),
      includeOptional: Boolean(raw['includeOptional'] ?? query.includeOptional ?? false),
      includePostDated: Boolean(raw['includePostDated'] ?? query.includePostDated ?? false),
      roundingScale: (raw['roundingScale'] as ReportRoundingScale | undefined) ?? query.roundingScale ?? 'UNITS',
      workingCapital: safeWire(raw['workingCapital']),
      cashInHand: safeWire(raw['cashInHand']),
      bankAccounts: safeWire(raw['bankAccounts']),
      bankOdAc: safeWire(raw['bankOdAc']),
      sundryDebtors: safeWire(raw['sundryDebtors']),
      debtorsDueTillToday: safeWire(raw['debtorsDueTillToday']),
      sundryCreditors: safeWire(raw['sundryCreditors']),
      creditorsDueTillToday: safeWire(raw['creditorsDueTillToday']),
      salesAccounts: safeWire(raw['salesAccounts']),
      purchaseAccounts: safeWire(raw['purchaseAccounts']),
      stockInHand: safeWire(raw['stockInHand']),
      netProfit: safeWire(raw['netProfit']),
      workingCapitalTurnover: safeWire(raw['workingCapitalTurnover']),
      currentRatio: safeWire(raw['currentRatio']),
      quickRatio: safeWire(raw['quickRatio']),
      debtEquityRatio: safeWire(raw['debtEquityRatio']),
      grossProfitPct: safeWire(raw['grossProfitPct']),
      netProfitPct: safeWire(raw['netProfitPct']),
      operatingCostPct: safeWire(raw['operatingCostPct']),
      returnOnInvestmentPct: safeWire(raw['returnOnInvestmentPct']),
      returnOnWorkingCapitalPct: safeWire(raw['returnOnWorkingCapitalPct']),
      inventoryTurnover: safeWire(raw['inventoryTurnover']),
      receivableTurnoverDays: safeWire(raw['receivableTurnoverDays']),
      items,
    };
  }

  async getBillsAgeing(
    companyId: string,
    query: {
      readonly type: BillsAgeingType;
      readonly asOfDate: string;
      readonly ageingBy?: AgeingByMode;
      readonly buckets?: string | null;
      readonly ledgerId?: string | null;
      readonly groupId?: string | null;
      readonly includeOptional?: boolean;
      readonly includePostDated?: boolean;
      readonly roundingScale?: ReportRoundingScale;
    },
  ): Promise<BillsAgeingReportDto> {
    let params = new HttpParams().set('type', query.type).set('asOfDate', query.asOfDate);
    if (query.ageingBy) params = params.set('ageingBy', query.ageingBy);
    if (query.buckets) params = params.set('buckets', query.buckets);
    if (query.ledgerId) params = params.set('ledgerId', query.ledgerId);
    if (query.groupId) params = params.set('groupId', query.groupId);
    if (query.includeOptional) params = params.set('includeOptional', 'true');
    if (query.includePostDated) params = params.set('includePostDated', 'true');
    if (query.roundingScale && query.roundingScale !== 'UNITS' && query.roundingScale !== 'ACTUAL') {
      params = params.set('roundingScale', query.roundingScale);
    }

    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(this.companyUrl(companyId, '/reports/ageing'), {
        params,
        withCredentials: true,
      }),
    );

    const bills = (
      Array.isArray(raw['bills']) ? (raw['bills'] as Record<string, unknown>[]) : []
    ).map(normalizeAgeingBill);

    const rawTotals = (raw['bucketTotals'] ?? {}) as Record<string, unknown>;
    let sum0 = ExactDecimal.zero(2);
    let sum31 = ExactDecimal.zero(2);
    let sum61 = ExactDecimal.zero(2);
    let sum90 = ExactDecimal.zero(2);
    for (const b of bills) {
      sum0 = sum0.add(ExactDecimal.tryParse(b.bucket0To30, 2) ?? ExactDecimal.zero(2), 2);
      sum31 = sum31.add(ExactDecimal.tryParse(b.bucket31To60, 2) ?? ExactDecimal.zero(2), 2);
      sum61 = sum61.add(ExactDecimal.tryParse(b.bucket61To90, 2) ?? ExactDecimal.zero(2), 2);
      sum90 = sum90.add(ExactDecimal.tryParse(b.bucketOver90, 2) ?? ExactDecimal.zero(2), 2);
    }
    const computedTotal = sum0.add(sum31, 2).add(sum61, 2).add(sum90, 2).toWireString(2);
    const totalPending =
      raw['totalPendingAmount'] !== undefined
        ? safeWire(raw['totalPendingAmount'])
        : computedTotal;

    const bucketTotals: AgeingBucketTotalsDto = {
      bucket0To30:
        rawTotals['bucket0To30'] !== undefined
          ? safeWire(rawTotals['bucket0To30'])
          : rawTotals['0_30'] !== undefined
            ? safeWire(rawTotals['0_30'])
            : sum0.toWireString(2),
      bucket31To60:
        rawTotals['bucket31To60'] !== undefined
          ? safeWire(rawTotals['bucket31To60'])
          : rawTotals['31_60'] !== undefined
            ? safeWire(rawTotals['31_60'])
            : sum31.toWireString(2),
      bucket61To90:
        rawTotals['bucket61To90'] !== undefined
          ? safeWire(rawTotals['bucket61To90'])
          : rawTotals['61_90'] !== undefined
            ? safeWire(rawTotals['61_90'])
            : sum61.toWireString(2),
      bucketOver90:
        rawTotals['bucketOver90'] !== undefined
          ? safeWire(rawTotals['bucketOver90'])
          : rawTotals['GT_90'] !== undefined
            ? safeWire(rawTotals['GT_90'])
            : sum90.toWireString(2),
      totalPending:
        rawTotals['totalPending'] !== undefined ? safeWire(rawTotals['totalPending']) : totalPending,
    };

    const bucketDefinitions: AgeingBucketDefinitionDto[] = Array.isArray(raw['bucketDefinitions'])
      ? (raw['bucketDefinitions'] as Record<string, unknown>[]).map((d) => ({
          code: String(d['code'] ?? ''),
          label: String(d['label'] ?? ''),
          minDays: Number(d['minDays'] ?? 0),
          maxDaysInclusive:
            d['maxDaysInclusive'] !== null && d['maxDaysInclusive'] !== undefined
              ? Number(d['maxDaysInclusive'])
              : null,
        }))
      : [];

    const onAccountRows: AgeingOnAccountRowDto[] = Array.isArray(raw['onAccountRows'])
      ? (raw['onAccountRows'] as Record<string, unknown>[]).map((oa) => ({
          ledgerId: String(oa['ledgerId'] ?? ''),
          partyName: String(oa['partyName'] ?? ''),
          partyGstin: oa['partyGstin'] ? String(oa['partyGstin']) : null,
          onAccountAmount: safeWire(oa['onAccountAmount']),
          side: String(oa['side'] ?? 'CR'),
        }))
      : [];

    const partySummaries: AgeingPartySummaryDto[] = Array.isArray(raw['partySummaries'])
      ? (raw['partySummaries'] as Record<string, unknown>[]).map((p) => ({
          ledgerId: String(p['ledgerId'] ?? ''),
          partyName: String(p['partyName'] ?? ''),
          partyGstin: p['partyGstin'] ? String(p['partyGstin']) : null,
          billCount: Number(p['billCount'] ?? 0),
          bucket0To30: safeWire(p['bucket0To30']),
          bucket31To60: safeWire(p['bucket31To60']),
          bucket61To90: safeWire(p['bucket61To90']),
          bucketOver90: safeWire(p['bucketOver90']),
          totalPending: safeWire(p['totalPending']),
          onAccountAmount: safeWire(p['onAccountAmount']),
          dynamicBucketAmounts: normalizeStringMap(p['dynamicBucketAmounts']),
        }))
      : [];

    const totalOnAccount = safeWire(raw['totalOnAccountAmount']);
    const netPending =
      raw['netPendingAfterOnAccount'] !== undefined
        ? safeWire(raw['netPendingAfterOnAccount'])
        : totalPending;

    return {
      type: raw['type'] === 'PAYABLES' ? 'PAYABLES' : query.type,
      asOfDate: String(raw['asOfDate'] ?? query.asOfDate),
      ageingBy: raw['ageingBy'] === 'BILL_DATE' ? 'BILL_DATE' : (query.ageingBy ?? 'DUE_DATE'),
      bucketsSpec: raw['bucketsSpec'] ? String(raw['bucketsSpec']) : (query.buckets ?? '0-30,31-60,61-90,90+'),
      ledgerId: raw['ledgerId'] ? String(raw['ledgerId']) : (query.ledgerId ?? null),
      groupId: raw['groupId'] ? String(raw['groupId']) : (query.groupId ?? null),
      includeOptional: Boolean(raw['includeOptional'] ?? query.includeOptional ?? false),
      includePostDated: Boolean(raw['includePostDated'] ?? query.includePostDated ?? false),
      roundingScale: (raw['roundingScale'] as ReportRoundingScale | undefined) ?? query.roundingScale ?? 'UNITS',
      bills,
      bucketTotals,
      totalPendingAmount: totalPending,
      totalOnAccountAmount: totalOnAccount,
      netPendingAfterOnAccount: netPending,
      bucketDefinitions,
      dynamicBucketTotals: normalizeStringMap(raw['dynamicBucketTotals']),
      partySummaries,
      onAccountRows,
    };
  }

  async getCostCentres(
    companyId: string,
    query: {
      readonly view?: CostCentreViewMode;
      readonly categoryId?: string | null;
      readonly costCentreId?: string | null;
      readonly ledgerId?: string | null;
      readonly groupId?: string | null;
      readonly fromDate: string;
      readonly toDate: string;
      readonly includeOptional?: boolean;
      readonly includePostDated?: boolean;
      readonly roundingScale?: ReportRoundingScale;
    },
  ): Promise<CostCentreReportDto> {
    let params = new HttpParams()
      .set('view', query.view ?? 'CATEGORY_SUMMARY')
      .set('fromDate', query.fromDate)
      .set('toDate', query.toDate);
    if (query.categoryId) params = params.set('categoryId', query.categoryId);
    if (query.costCentreId) params = params.set('costCentreId', query.costCentreId);
    if (query.ledgerId) params = params.set('ledgerId', query.ledgerId);
    if (query.groupId) params = params.set('groupId', query.groupId);
    if (query.includeOptional) params = params.set('includeOptional', 'true');
    if (query.includePostDated) params = params.set('includePostDated', 'true');
    if (query.roundingScale && query.roundingScale !== 'UNITS' && query.roundingScale !== 'ACTUAL') {
      params = params.set('roundingScale', query.roundingScale);
    }

    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(this.companyUrl(companyId, '/reports/cost-centres'), {
        params,
        withCredentials: true,
      }),
    );

    const rows = (
      Array.isArray(raw['rows']) ? (raw['rows'] as Record<string, unknown>[]) : []
    ).map((r, idx) => normalizeCostCentreRow(r, idx));

    const voucherRows: CostCentreVoucherRowDto[] = Array.isArray(raw['voucherRows'])
      ? (raw['voucherRows'] as Record<string, unknown>[]).map((v) => ({
          voucherId: String(v['voucherId'] ?? ''),
          voucherDate: String(v['voucherDate'] ?? ''),
          voucherTypeName: String(v['voucherTypeName'] ?? ''),
          voucherNumber: String(v['voucherNumber'] ?? ''),
          ledgerId: v['ledgerId'] ? String(v['ledgerId']) : null,
          ledgerName: String(v['ledgerName'] ?? ''),
          costCategoryId: v['costCategoryId'] ? String(v['costCategoryId']) : null,
          costCategoryName: v['costCategoryName'] ? String(v['costCategoryName']) : null,
          costCentreId: v['costCentreId'] ? String(v['costCentreId']) : null,
          costCentreName: v['costCentreName'] ? String(v['costCentreName']) : null,
          side: String(v['side'] ?? 'DR'),
          amount: safeWire(v['amount']),
          narration: v['narration'] ? String(v['narration']) : null,
        }))
      : [];

    return {
      view: (raw['view'] as CostCentreViewMode | undefined) ?? query.view ?? 'CATEGORY_SUMMARY',
      title: String(raw['title'] ?? 'Cost Centres Report'),
      fromDate: String(raw['fromDate'] ?? query.fromDate),
      toDate: String(raw['toDate'] ?? query.toDate),
      includeOptional: Boolean(raw['includeOptional'] ?? query.includeOptional ?? false),
      includePostDated: Boolean(raw['includePostDated'] ?? query.includePostDated ?? false),
      roundingScale: (raw['roundingScale'] as ReportRoundingScale | undefined) ?? query.roundingScale ?? 'UNITS',
      categoryId: raw['categoryId'] ? String(raw['categoryId']) : (query.categoryId ?? null),
      costCentreId: raw['costCentreId'] ? String(raw['costCentreId']) : (query.costCentreId ?? null),
      ledgerId: raw['ledgerId'] ? String(raw['ledgerId']) : (query.ledgerId ?? null),
      groupId: raw['groupId'] ? String(raw['groupId']) : (query.groupId ?? null),
      totalDebit: safeWire(raw['totalDebit']),
      totalCredit: safeWire(raw['totalCredit']),
      netBalance: safeWire(raw['netBalance']),
      netSide: String(raw['netSide'] ?? 'DR'),
      rows,
      voucherRows,
    };
  }

  // -------------------------------------------------------------------------
  // PDF Generation (Export Download vs. Browser Print Preview)
  // -------------------------------------------------------------------------

  async exportReportPdf(
    companyId: string,
    reportType: PrintableReportType,
    payload: Record<string, unknown> = {},
    filename?: string,
  ): Promise<Blob> {
    const blob = await firstValueFrom(
      this.http.post(
        this.companyUrl(companyId, `/reports/${encodeURIComponent(reportType)}/pdf`),
        payload,
        { responseType: 'blob', withCredentials: true },
      ),
    );
    this.triggerPdfDownload(blob, filename ?? `${reportType}_${companyId}.pdf`);
    return blob;
  }

  async printReportPdf(
    companyId: string,
    reportType: PrintableReportType,
    payload: Record<string, unknown> = {},
    filename?: string,
  ): Promise<Blob> {
    const blob = await firstValueFrom(
      this.http.post(
        this.companyUrl(companyId, `/reports/${encodeURIComponent(reportType)}/pdf`),
        payload,
        { responseType: 'blob', withCredentials: true },
      ),
    );
    this.triggerPdfPrintPreview(blob, filename ?? `${reportType}_${companyId}.pdf`);
    return blob;
  }

  async printVoucherPdf(
    companyId: string,
    voucherId: string,
    filename?: string,
  ): Promise<Blob> {
    const blob = await firstValueFrom(
      this.http.post(
        this.companyUrl(companyId, `/vouchers/${encodeURIComponent(voucherId)}/print-pdf`),
        {},
        { responseType: 'blob', withCredentials: true },
      ),
    );
    this.triggerPdfDownload(blob, filename ?? `Voucher_${voucherId}.pdf`);
    return blob;
  }

  // -------------------------------------------------------------------------
  // Level 2/3 Account Books, Exceptions, Statistics, Stock Query
  // -------------------------------------------------------------------------

  async getAccountBook(
    companyId: string,
    query: {
      readonly bookType: AccountBookType;
      readonly fromDate: string;
      readonly toDate: string;
      readonly groupId?: string | null;
      readonly ledgerId?: string | null;
      readonly columnar?: boolean;
      readonly includeOptional?: boolean;
      readonly includePostDated?: boolean;
      readonly roundingScale?: ReportRoundingScale;
    },
  ): Promise<AccountBookReportDto> {
    let params = new HttpParams()
      .set('bookType', query.bookType)
      .set('fromDate', query.fromDate)
      .set('toDate', query.toDate);
    if (query.groupId) params = params.set('groupId', query.groupId);
    if (query.ledgerId) params = params.set('ledgerId', query.ledgerId);
    if (query.columnar) params = params.set('columnar', 'true');
    if (query.includeOptional) params = params.set('includeOptional', 'true');
    if (query.includePostDated) params = params.set('includePostDated', 'true');
    if (query.roundingScale && query.roundingScale !== 'UNITS' && query.roundingScale !== 'ACTUAL') {
      params = params.set('roundingScale', query.roundingScale);
    }

    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(this.companyUrl(companyId, '/reports/account-books'), {
        params,
        withCredentials: true,
      }),
    );

    const rawMonthly = Array.isArray(raw['monthlySummary'])
      ? (raw['monthlySummary'] as Record<string, unknown>[])
      : Array.isArray(raw['months'])
        ? (raw['months'] as Record<string, unknown>[])
        : [];
    const monthlySummary: AccountBookMonthlySummaryDto[] = rawMonthly.map((m) => ({
      monthKey: m['monthKey'] ? String(m['monthKey']) : undefined,
      monthLabel: String(m['monthLabel'] ?? m['monthKey'] ?? m['month'] ?? m['periodLabel'] ?? ''),
      fromDate: String(m['fromDate'] ?? ''),
      toDate: String(m['toDate'] ?? ''),
      voucherCount: Number(m['voucherCount'] ?? m['count'] ?? 0),
      debitAmount: safeWire(
        m['debitTotal'] ?? m['debitAmount'] ?? m['totalDebit'] ?? m['periodDebit'],
      ),
      creditAmount: safeWire(
        m['creditTotal'] ?? m['creditAmount'] ?? m['totalCredit'] ?? m['periodCredit'],
      ),
      closingBalance: safeWire(m['closingBalance'] ?? m['netAmount'] ?? m['netBalance']),
      closingSide: m['closingSide'] ? String(m['closingSide']) : undefined,
    }));

    const rawVoucherRows = Array.isArray(raw['voucherRows'])
      ? (raw['voucherRows'] as Record<string, unknown>[])
      : [];
    const rawSummaryRows = Array.isArray(raw['summaryRows'])
      ? (raw['summaryRows'] as Record<string, unknown>[])
      : [];
    const rawFallbackRows = Array.isArray(raw['rows'])
      ? (raw['rows'] as Record<string, unknown>[])
      : Array.isArray(raw['vouchers'])
        ? (raw['vouchers'] as Record<string, unknown>[])
        : Array.isArray(raw['items'])
          ? (raw['items'] as Record<string, unknown>[])
          : [];

    const sourceRows =
      rawVoucherRows.length > 0
        ? rawVoucherRows
        : rawSummaryRows.length > 0
          ? rawSummaryRows
          : rawFallbackRows;

    const rows: AccountBookRowDto[] = sourceRows.map((r, idx) =>
      normalizeAccountBookRow(r, idx, query.bookType),
    );

    const columnHeaders = Array.isArray(raw['columnHeaders'])
      ? (raw['columnHeaders'] as unknown[]).map((h) => String(h))
      : [];

    return {
      bookType: (raw['bookType'] as AccountBookType | undefined) ?? query.bookType,
      title: raw['title'] ? String(raw['title']) : undefined,
      groupId: raw['groupId'] ? String(raw['groupId']) : (query.groupId ?? null),
      groupName: raw['groupName'] ? String(raw['groupName']) : null,
      ledgerId: raw['ledgerId'] ? String(raw['ledgerId']) : (query.ledgerId ?? null),
      ledgerName: raw['ledgerName'] ? String(raw['ledgerName']) : null,
      fromDate: String(raw['fromDate'] ?? query.fromDate),
      toDate: String(raw['toDate'] ?? query.toDate),
      columnar: Boolean(raw['columnar'] ?? query.columnar ?? false),
      includeOptional: Boolean(raw['includeOptional'] ?? query.includeOptional ?? false),
      includePostDated: Boolean(raw['includePostDated'] ?? query.includePostDated ?? false),
      roundingScale: (raw['roundingScale'] as ReportRoundingScale | undefined) ?? query.roundingScale ?? 'UNITS',
      voucherCount: raw['voucherCount'] !== undefined ? Number(raw['voucherCount']) : rows.length,
      openingDebit: raw['openingDebit'] !== undefined ? safeWire(raw['openingDebit']) : undefined,
      openingCredit: raw['openingCredit'] !== undefined ? safeWire(raw['openingCredit']) : undefined,
      closingDebit: raw['closingDebit'] !== undefined ? safeWire(raw['closingDebit']) : undefined,
      closingCredit: raw['closingCredit'] !== undefined ? safeWire(raw['closingCredit']) : undefined,
      columnHeaders,
      columnTotals: normalizeStringMap(raw['columnTotals']),
      monthlySummary,
      rows,
      totalDebit: safeWire(raw['totalDebit'] ?? raw['closingDebit'] ?? raw['totalClosingDebit']),
      totalCredit: safeWire(raw['totalCredit'] ?? raw['closingCredit'] ?? raw['totalClosingCredit']),
      closingBalance: safeWire(
        raw['closingBalance'] ?? raw['closingDebit'] ?? raw['netBalance'],
      ),
    };
  }

  async getExceptionReport(
    companyId: string,
    query: {
      readonly type: ExceptionReportType;
      readonly fromDate: string;
      readonly toDate: string;
      readonly asOfDate?: string;
    },
  ): Promise<ExceptionReportDto> {
    let params = new HttpParams()
      .set('type', query.type)
      .set('fromDate', query.fromDate)
      .set('toDate', query.toDate);
    if (query.asOfDate) {
      params = params.set('asOfDate', query.asOfDate);
    }

    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(this.companyUrl(companyId, '/reports/exceptions'), {
        params,
        withCredentials: true,
      }),
    );

    const rawRows = Array.isArray(raw['rows'])
      ? (raw['rows'] as Record<string, unknown>[])
      : Array.isArray(raw['items'])
        ? (raw['items'] as Record<string, unknown>[])
        : [];
    const rows: ExceptionReportRowDto[] = rawRows.map((r, idx) => {
      const entityType = String(r['entityType'] ?? '').toUpperCase();
      const entityId = String(r['entityId'] ?? r['id'] ?? '');
      const resolvedVoucherId = r['voucherId']
        ? String(r['voucherId'])
        : entityType === 'VOUCHER' && entityId
          ? entityId
          : null;
      return {
        id: String(r['id'] ?? r['voucherId'] ?? r['entityId'] ?? `exc-${idx}`),
        entityId,
        entityType: entityType || undefined,
        voucherId: resolvedVoucherId,
        code: String(
          r['referenceNumber'] ?? r['code'] ?? r['voucherNumber'] ?? r['billName'] ?? '',
        ),
        name: String(
          r['particulars'] ?? r['name'] ?? r['stockItemName'] ?? r['ledgerName'] ?? r['partyName'] ?? '',
        ),
        secondaryLabel: String(
          r['groupOrCategory'] ?? r['secondaryLabel'] ?? r['voucherTypeName'] ?? r['groupName'] ?? r['uomSymbol'] ?? '',
        ),
        rowDate: String(r['date'] ?? r['rowDate'] ?? r['voucherDate'] ?? r['dueDate'] ?? ''),
        dueDate: r['dueDate'] ? String(r['dueDate']) : null,
        overdueDays:
          r['overdueDays'] !== null && r['overdueDays'] !== undefined
            ? Number(r['overdueDays'])
            : null,
        quantity: safeWire(r['quantity'] ?? r['closingQty'], 4),
        amount: safeWire(
          r['balanceOrAmount'] ?? r['amount'] ?? r['closingBalance'] ?? r['pendingAmount'] ?? r['debitAmount'],
        ),
        status: String(r['status'] ?? r['postingNature'] ?? query.type),
        narration: r['narration'] ? String(r['narration']) : null,
      };
    });

    return {
      exceptionType: (raw['type'] as ExceptionReportType | undefined) ?? query.type,
      fromDate: String(raw['fromDate'] ?? query.fromDate),
      toDate: String(raw['toDate'] ?? query.toDate),
      rows,
      totalCount: Number(raw['rowCount'] ?? raw['totalCount'] ?? raw['count'] ?? rows.length),
      totalAmount: safeWire(raw['totalAmount'] ?? raw['totalDebit'] ?? raw['totalPendingAmount']),
    };
  }

  async getStatistics(
    companyId: string,
    query: { readonly fromDate: string; readonly toDate: string },
  ): Promise<StatisticsReportDto> {
    const params = new HttpParams()
      .set('fromDate', query.fromDate)
      .set('toDate', query.toDate);

    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(this.companyUrl(companyId, '/reports/statistics'), {
        params,
        withCredentials: true,
      }),
    );

    const rawVch = Array.isArray(raw['voucherTypeCounts'])
      ? (raw['voucherTypeCounts'] as Record<string, unknown>[])
      : [];
    const voucherTypeCounts: StatisticsVoucherTypeRowDto[] = rawVch.map((v) => {
      const posted = Number(v['postedCount'] ?? v['activeCount'] ?? v['count'] ?? 0);
      const optional = Number(v['optionalCount'] ?? 0);
      const cancelled = Number(v['cancelledCount'] ?? 0);
      const draft = Number(v['draftCount'] ?? 0);
      const postDated = Number(v['postDatedCount'] ?? 0);
      const total = Number(v['totalCount'] ?? posted + optional + cancelled + postDated);
      return {
        voucherTypeId: v['voucherTypeId'] ? String(v['voucherTypeId']) : null,
        voucherTypeName: String(v['voucherTypeName'] ?? v['name'] ?? 'Voucher'),
        abbreviation: v['abbreviation'] ? String(v['abbreviation']) : null,
        category: String(v['category'] ?? v['baseCategory'] ?? ''),
        shortcutKey: v['shortcutKey'] ? String(v['shortcutKey']) : null,
        postedCount: posted,
        optionalCount: optional,
        cancelledCount: cancelled,
        draftCount: draft,
        postDatedCount: postDated,
        activeCount: Number(v['activeCount'] ?? posted),
        totalCount: total,
      };
    });

    const masterCounts: StatisticsMasterRowDto[] = [];
    const rawMasters = raw['masterCounts'];
    if (Array.isArray(rawMasters)) {
      for (const m of rawMasters as Record<string, unknown>[]) {
        masterCounts.push({
          code: m['code'] ? String(m['code']) : undefined,
          masterType: String(m['masterType'] ?? m['label'] ?? m['name'] ?? ''),
          count: Number(m['count'] ?? 0),
          route: m['route'] ? String(m['route']) : null,
        });
      }
    } else if (rawMasters && typeof rawMasters === 'object') {
      for (const [k, v] of Object.entries(rawMasters as Record<string, unknown>)) {
        masterCounts.push({
          masterType: k,
          count: Number(v ?? 0),
        });
      }
    }

    const totalVouchers = voucherTypeCounts.reduce((acc, r) => acc + r.totalCount, 0);
    const totalPostDatedVouchers = voucherTypeCounts.reduce(
      (acc, r) => acc + (r.postDatedCount ?? 0),
      0,
    );
    const totalMasters = masterCounts.reduce((acc, r) => acc + r.count, 0);

    return {
      fromDate: String(raw['fromDate'] ?? query.fromDate),
      toDate: String(raw['toDate'] ?? query.toDate),
      voucherTypeCounts,
      masterCounts,
      totalPostedVouchers:
        raw['totalPostedVouchers'] !== undefined ? Number(raw['totalPostedVouchers']) : undefined,
      totalOptionalVouchers:
        raw['totalOptionalVouchers'] !== undefined
          ? Number(raw['totalOptionalVouchers'])
          : undefined,
      totalCancelledVouchers:
        raw['totalCancelledVouchers'] !== undefined
          ? Number(raw['totalCancelledVouchers'])
          : undefined,
      totalDraftVouchers:
        raw['totalDraftVouchers'] !== undefined ? Number(raw['totalDraftVouchers']) : undefined,
      totalPostDatedVouchers: Number(raw['totalPostDatedVouchers'] ?? totalPostDatedVouchers),
      totalVouchers: Number(raw['totalVouchers'] ?? totalVouchers),
      totalMasters: Number(raw['totalMasters'] ?? totalMasters),
    };
  }

  async getStockQuery(
    companyId: string,
    query: {
      readonly stockItemId?: string | null;
      readonly fromDate: string;
      readonly toDate: string;
    },
  ): Promise<StockQueryReportDto> {
    let params = new HttpParams()
      .set('fromDate', query.fromDate)
      .set('toDate', query.toDate);
    if (query.stockItemId) {
      params = params.set('stockItemId', query.stockItemId);
    }

    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(this.companyUrl(companyId, '/reports/stock-query'), {
        params,
        withCredentials: true,
      }),
    );

    const mapGodownBatchRows = (rawList: unknown): StockQueryGodownRowDto[] => {
      if (!Array.isArray(rawList)) return [];
      return (rawList as Record<string, unknown>[]).map((g) => ({
        godownId: g['godownId'] ? String(g['godownId']) : null,
        godownName: String(g['godownName'] ?? g['name'] ?? 'Main Location'),
        batchId: g['batchId'] ? String(g['batchId']) : null,
        batchName: String(g['batchName'] ?? 'Primary Batch'),
        mfgDate: g['mfgDate'] ? String(g['mfgDate']) : null,
        expiryDate: g['expiryDate'] ? String(g['expiryDate']) : null,
        expired: Boolean(g['expired'] ?? g['isExpired'] ?? false),
        closingQty: safeWire(g['closingQty'] ?? g['quantity'], 4),
        closingRate: safeWire(g['closingRate'] ?? g['rate'], 2),
        closingValue: safeWire(g['closingValue'] ?? g['value'], 2),
      }));
    };

    const godownBreakup = mapGodownBatchRows(
      raw['godownBreakup'] ?? raw['godownBatchBreakup'] ?? raw['godowns'],
    );
    const batchBreakup = mapGodownBatchRows(
      raw['batchBreakup'] ?? raw['godownBatchBreakup'] ?? raw['godownBreakup'],
    );

    const mapLastTx = (rawTx: unknown): StockQueryReportDto['lastPurchase'] => {
      if (!rawTx || typeof rawTx !== 'object') return null;
      const t = rawTx as Record<string, unknown>;
      return {
        voucherId: t['voucherId'] ? String(t['voucherId']) : null,
        voucherDate: t['voucherDate'] ? String(t['voucherDate']) : null,
        voucherTypeName: t['voucherTypeName'] ? String(t['voucherTypeName']) : null,
        voucherNumber: t['voucherNumber'] ? String(t['voucherNumber']) : null,
        partyLedgerId: t['partyLedgerId'] ? String(t['partyLedgerId']) : null,
        partyName: String(t['partyName'] ?? '—'),
        quantity: safeWire(t['quantity'], 4),
        uomSymbol: t['uomSymbol'] ? String(t['uomSymbol']) : null,
        rate: safeWire(t['rate'], 2),
        discountPct:
          t['discountPct'] !== null && t['discountPct'] !== undefined
            ? safeWire(t['discountPct'], 2)
            : null,
        amount: safeWire(t['amount'], 2),
      };
    };

    const mapPendingOrders = (
      rawOrders: unknown,
    ): NonNullable<StockQueryReportDto['pendingSalesOrders']> => {
      if (!Array.isArray(rawOrders)) return [];
      return (rawOrders as Record<string, unknown>[]).map((o) => ({
        orderVoucherId: o['orderVoucherId'] ? String(o['orderVoucherId']) : null,
        orderAllocationId: o['orderAllocationId'] ? String(o['orderAllocationId']) : null,
        orderNo: String(o['orderNo'] ?? ''),
        orderDate: String(o['orderDate'] ?? ''),
        dueDate: o['dueDate'] ? String(o['dueDate']) : null,
        orderType: String(o['orderType'] ?? ''),
        partyLedgerId: o['partyLedgerId'] ? String(o['partyLedgerId']) : null,
        partyName: String(o['partyName'] ?? o['partyLedgerName'] ?? '—'),
        orderedQty: safeWire(o['orderedQty'], 4),
        pendingQty: safeWire(o['pendingQty'], 4),
        rate: safeWire(o['rate'], 2),
        pendingValue: safeWire(o['pendingValue'], 2),
        status: String(o['status'] ?? 'OPEN'),
      }));
    };

    const sameCategoryAlternatives = Array.isArray(raw['sameCategoryAlternatives'])
      ? (raw['sameCategoryAlternatives'] as Record<string, unknown>[]).map((a) => ({
          stockItemId: String(a['stockItemId'] ?? ''),
          stockItemName: String(a['stockItemName'] ?? ''),
          aliasCode: a['aliasCode'] ? String(a['aliasCode']) : null,
          partNo: a['partNo'] ? String(a['partNo']) : null,
          uomSymbol: String(a['uomSymbol'] ?? 'NOS'),
          closingQty: safeWire(a['closingQty'], 4),
          closingRate: safeWire(a['closingRate'], 2),
          closingValue: safeWire(a['closingValue'], 2),
          standardSellingPrice:
            a['standardSellingPrice'] !== null && a['standardSellingPrice'] !== undefined
              ? safeWire(a['standardSellingPrice'], 2)
              : null,
        }))
      : [];

    const movements = Array.isArray(raw['movements'])
      ? (raw['movements'] as Record<string, unknown>[]).map((m) => ({
          voucherId: String(m['voucherId'] ?? ''),
          voucherDate: String(m['voucherDate'] ?? ''),
          voucherTypeName: String(m['voucherTypeName'] ?? ''),
          voucherNumber: String(m['voucherNumber'] ?? ''),
          particulars: String(m['particulars'] ?? ''),
          movementDirection: String(m['movementDirection'] ?? 'INWARD'),
          quantity: safeWire(m['quantity'], 4),
          rate: safeWire(m['rate'], 2),
          value: safeWire(m['value'], 2),
        }))
      : [];

    const lastSalesParty = String(raw['lastSaleParty'] ?? raw['lastSalesParty'] ?? '—');
    const lastSalesRate = safeWire(raw['lastSaleRate'] ?? raw['lastSalesRate'], 2);
    const lastSalesDate = raw['lastSaleDate']
      ? String(raw['lastSaleDate'])
      : raw['lastSalesDate']
        ? String(raw['lastSalesDate'])
        : null;
    const lastSalesQty =
      raw['lastSaleQty'] !== null && raw['lastSaleQty'] !== undefined
        ? safeWire(raw['lastSaleQty'], 4)
        : raw['lastSalesQty'] !== null && raw['lastSalesQty'] !== undefined
          ? safeWire(raw['lastSalesQty'], 4)
          : null;

    const closingQty = safeWire(raw['closingQty'], 4);

    return {
      stockItemId: String(raw['stockItemId'] ?? query.stockItemId ?? ''),
      stockItemName: String(raw['stockItemName'] ?? raw['name'] ?? ''),
      aliasCode: raw['aliasCode'] ? String(raw['aliasCode']) : null,
      partNo: raw['partNo'] ? String(raw['partNo']) : null,
      stockGroupId: raw['stockGroupId'] ? String(raw['stockGroupId']) : null,
      stockGroupName: raw['stockGroupName'] ? String(raw['stockGroupName']) : null,
      stockCategoryId: raw['stockCategoryId'] ? String(raw['stockCategoryId']) : null,
      stockCategoryName: raw['stockCategoryName'] ? String(raw['stockCategoryName']) : null,
      uomSymbol: String(raw['uomSymbol'] ?? raw['baseUomSymbol'] ?? 'NOS'),
      costingMethod: String(raw['costingMethod'] ?? 'AVG_COST'),
      marketValuationMethod: raw['marketValuationMethod']
        ? String(raw['marketValuationMethod'])
        : null,
      nrvUnitPrice:
        raw['nrvUnitPrice'] !== null && raw['nrvUnitPrice'] !== undefined
          ? safeWire(raw['nrvUnitPrice'], 2)
          : null,
      hsnSacCode: raw['hsnSacCode'] ? String(raw['hsnSacCode']) : null,
      gstRatePct:
        raw['gstRatePct'] !== null && raw['gstRatePct'] !== undefined
          ? safeWire(raw['gstRatePct'], 2)
          : null,
      standardCost:
        raw['standardCost'] !== null && raw['standardCost'] !== undefined
          ? safeWire(raw['standardCost'], 2)
          : null,
      standardSellingPrice:
        raw['standardSellingPrice'] !== null && raw['standardSellingPrice'] !== undefined
          ? safeWire(raw['standardSellingPrice'], 2)
          : null,
      fromDate: String(raw['fromDate'] ?? query.fromDate),
      toDate: String(raw['toDate'] ?? query.toDate),
      openingQty: safeWire(raw['openingQty'], 4),
      openingRate: safeWire(raw['openingRate'], 2),
      openingValue: safeWire(raw['openingValue'], 2),
      inwardQty: safeWire(raw['inwardQty'], 4),
      inwardValue: safeWire(raw['inwardValue'], 2),
      outwardQty: safeWire(raw['outwardQty'], 4),
      outwardValue: safeWire(raw['outwardValue'], 2),
      closingQty,
      closingRate: safeWire(raw['closingRate'], 2),
      closingValue: safeWire(raw['closingValue'], 2),
      lastPurchaseDate: raw['lastPurchaseDate'] ? String(raw['lastPurchaseDate']) : null,
      lastPurchaseParty: String(raw['lastPurchaseParty'] ?? '—'),
      lastPurchaseQty:
        raw['lastPurchaseQty'] !== null && raw['lastPurchaseQty'] !== undefined
          ? safeWire(raw['lastPurchaseQty'], 4)
          : null,
      lastPurchaseRate: safeWire(raw['lastPurchaseRate'], 2),
      lastSalesDate,
      lastSalesParty,
      lastSalesQty,
      lastSalesRate,
      lastSaleDate: lastSalesDate,
      lastSaleParty: lastSalesParty,
      lastSaleQty: lastSalesQty,
      lastSaleRate: lastSalesRate,
      lastPurchase: mapLastTx(raw['lastPurchase']),
      lastSale: mapLastTx(raw['lastSale']),
      pendingSalesOrderQty: safeWire(raw['pendingSalesOrderQty'], 4),
      pendingPurchaseOrderQty: safeWire(raw['pendingPurchaseOrderQty'], 4),
      availableToPromiseQty:
        raw['availableToPromiseQty'] !== null && raw['availableToPromiseQty'] !== undefined
          ? safeWire(raw['availableToPromiseQty'], 4)
          : closingQty,
      pendingSalesOrders: mapPendingOrders(raw['pendingSalesOrders']),
      pendingPurchaseOrders: mapPendingOrders(raw['pendingPurchaseOrders']),
      sameCategoryAlternatives,
      godownBreakup,
      batchBreakup,
      movements,
    };
  }
}
