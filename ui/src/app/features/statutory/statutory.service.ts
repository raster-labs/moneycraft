import { DOCUMENT } from '@angular/common';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { RuntimeConfigService } from '../../core/http/runtime-config.service';
import { ExactDecimal } from '../../core/money/exact-decimal';
import { CursorPage } from '../masters/masters.models';
import { UpsertVoucherRequest } from '../vouchers/vouchers.models';
import {
  AcceptGstConflictRequest,
  AuditChainVerifyResponseDto,
  AuditForensicEventsResponseDto,
  CreateTdsChallanRequest,
  EditLogChangedFieldDto,
  EditLogEntityType,
  EditLogExplorerQuery,
  EditLogExplorerResponseDto,
  EditLogVersionDto,
  EinvoiceCancelRequest,
  EinvoiceGenerateResponse,
  EinvoiceOfflineImportRequest,
  EinvoiceRegisterRowDto,
  EwayBillCancelRequest,
  EwayBillExtendRequest,
  EwayBillGenerateRequest,
  EwayBillGenerateResponse,
  EwayBillOfflineImportRequest,
  EwayBillPartBUpdateRequest,
  EwayBillRegisterRowDto,
  GstComputePreviewResponse,
  GstRegistrationMaster,
  GstinLookupRequest,
  GstinLookupResponse,
  Gstr1ReportDto,
  Gstr2bImportRequest,
  Gstr2bMatchRequest,
  Gstr2bReconciliationResponseDto,
  Gstr2bReconciliationRowDto,
  Gstr3bReportDto,
  Gstr3bTable32RowDto,
  Gstr3bTable5ExemptInwardDto,
  Gstr3bTable61TaxPaymentRowDto,
  Gstr3bTaxBucketDto,
  Gstr9ExportFormat,
  Gstr9ReportDto,
  Gstr9SectionsScope,
  ImsActionRequest,
  ImsActionType,
  ImsBatchActionRequest,
  ImsBatchActionResponse,
  ImsBooksViewRowDto,
  ImsImportPayload,
  ImsInvoiceDto,
  ImsMatchStatus,
  MapChallanDeductionsRequest,
  ResolveUncertainTransactionRequest,
  StatutoryRulePackDto,
  TdsChallanDto,
  TdsDeductionRowDto,
  TdsForm26qReportDto,
  TdsFormType,
  TdsFvuFileFormat,
  TdsFvuValidationResponseDto,
  TdsNatureDto,
  TdsQuarter,
  UncertainTransactionDto,
  UpsertGstRegistrationRequest,
  UpsertTdsNatureRequest,
} from './statutory.models';

function ifMatchHeader(versionNo?: number): Readonly<Record<string, string>> {
  return versionNo !== undefined ? { 'If-Match': `"v${versionNo}"` } : {};
}

const UUID_WIRE_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function isUuidWire(val: string | null | undefined): val is string {
  return typeof val === 'string' && UUID_WIRE_RE.test(val.trim());
}

function unwrapList<T>(body: CursorPage<T> | readonly T[] | null | undefined): readonly T[] {
  if (!body) {
    return [];
  }
  if (Array.isArray(body)) {
    return body as readonly T[];
  }
  const page = body as CursorPage<T>;
  return Array.isArray(page.items) ? page.items : [];
}

function safeDecimalWire(val: unknown, fallback = '0.00'): string {
  if (typeof val === 'string' && val.trim().length > 0) {
    return val.trim();
  }
  if (typeof val === 'number' && Number.isFinite(val)) {
    return ExactDecimal.parse(String(val), 2, 'HALF_UP').toWireString(2);
  }
  return fallback;
}

function normalizeGstRegistration(raw: Record<string, unknown>): GstRegistrationMaster {
  const periodicity = String(
    raw['gstr1Periodicity'] ?? raw['periodicity'] ?? 'MONTHLY',
  ).toUpperCase() as 'MONTHLY' | 'QUARTERLY';
  return {
    id: String(raw['id'] ?? ''),
    companyId: raw['companyId'] ? String(raw['companyId']) : undefined,
    registrationName: (raw['registrationName'] as string | null | undefined) ?? null,
    gstin: String(raw['gstin'] ?? ''),
    stateCode: String(raw['stateCode'] ?? ''),
    stateName: (raw['stateName'] as string | null | undefined) ?? null,
    registrationType: String(raw['registrationType'] ?? 'REGULAR') as GstRegistrationMaster['registrationType'],
    effectiveFrom: String(raw['effectiveFrom'] ?? ''),
    effectiveTo: (raw['effectiveTo'] as string | null | undefined) ?? null,
    gstr1Periodicity: periodicity,
    lutBondNumber:
      (raw['lutBondNumber'] as string | null | undefined) ??
      (raw['lutBondNo'] as string | null | undefined) ??
      null,
    lutValidFrom: (raw['lutValidFrom'] as string | null | undefined) ?? null,
    lutValidTo: (raw['lutValidTo'] as string | null | undefined) ?? null,
    eInvoiceApplicable: Boolean(raw['eInvoiceApplicable'] ?? raw['einvoiceApplicable']),
    eInvoiceEffectiveFrom:
      (raw['eInvoiceEffectiveFrom'] as string | null | undefined) ??
      (raw['einvoiceApplicableFrom'] as string | null | undefined) ??
      null,
    einvoiceBillFromPlace: (raw['einvoiceBillFromPlace'] as string | null | undefined) ?? null,
    eWayBillApplicable: Boolean(raw['eWayBillApplicable'] ?? raw['ewayBillApplicable']),
    ewayBillApplicableFrom: (raw['ewayBillApplicableFrom'] as string | null | undefined) ?? null,
    eWayBillThreshold:
      (raw['eWayBillThreshold'] as string | null | undefined) ??
      (raw['ewayBillThresholdOverride'] as string | null | undefined) ??
      null,
    defaultGstRatePct: (raw['defaultGstRatePct'] as string | null | undefined) ?? null,
    defaultHsnSacCode: (raw['defaultHsnSacCode'] as string | null | undefined) ?? null,
    isPrimary: Boolean(raw['isPrimary'] ?? raw['isDefault']),
    active: raw['active'] === undefined ? true : Boolean(raw['active']),
    versionNo: Number(raw['versionNo'] ?? 1),
  };
}

function normalizeTaxBucket(raw: unknown): Gstr3bTaxBucketDto {
  const rec = (raw && typeof raw === 'object' ? raw : {}) as Record<string, unknown>;
  const igstAmount = safeDecimalWire(rec['igstAmount'] ?? rec['igst']);
  const cgstAmount = safeDecimalWire(rec['cgstAmount'] ?? rec['cgst']);
  const sgstAmount = safeDecimalWire(rec['sgstAmount'] ?? rec['sgst']);
  const cessAmount = safeDecimalWire(rec['cessAmount'] ?? rec['cess']);
  const explicitTotal = rec['totalTax'] ?? rec['total'];
  const totalTax =
    explicitTotal !== undefined && explicitTotal !== null
      ? safeDecimalWire(explicitTotal)
      : ExactDecimal.sum([igstAmount, cgstAmount, sgstAmount, cessAmount], 2).toWireString(2);
  const taxableRaw = rec['taxableValue'] ?? rec['assessableValue'];
  return {
    taxableValue: taxableRaw !== undefined && taxableRaw !== null ? safeDecimalWire(taxableRaw) : undefined,
    igstAmount,
    cgstAmount,
    sgstAmount,
    cessAmount,
    totalTax,
  };
}

function normalizeTable4aBreakdown(
  raw: unknown,
): Readonly<Record<string, Gstr3bTaxBucketDto>> | undefined {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return undefined;
  }
  const source = raw as Record<string, unknown>;
  const result: Record<string, Gstr3bTaxBucketDto> = {};
  for (const key of Object.keys(source)) {
    result[key] = normalizeTaxBucket(source[key]);
  }
  return result;
}

function normalizeImsInvoice(raw: Record<string, unknown>): ImsInvoiceDto {
  const igstAmount = safeDecimalWire(raw['igstAmount']);
  const cgstAmount = safeDecimalWire(raw['cgstAmount']);
  const sgstAmount = safeDecimalWire(raw['sgstAmount']);
  const cessAmount = safeDecimalWire(raw['cessAmount']);
  const portalItcRaw = raw['portalItcAmount'] ?? raw['totalItcAmount'] ?? raw['totalTaxAmount'];
  const portalItcAmount =
    portalItcRaw !== undefined && portalItcRaw !== null
      ? safeDecimalWire(portalItcRaw)
      : ExactDecimal.sum([igstAmount, cgstAmount, sgstAmount, cessAmount], 2).toWireString(2);

  const rawStatus = String(
    raw['imsStatus'] ?? raw['imsAction'] ?? raw['action'] ?? raw['status'] ?? 'NO_ACTION',
  ).toUpperCase() as ImsActionType;

  const rawMatch = String(raw['matchStatus'] ?? 'EXACT_MATCH').toUpperCase() as ImsMatchStatus;
  const effectiveFilingPeriod =
    (raw['effectiveFilingPeriod'] as string | null | undefined) ?? null;

  return {
    id: String(raw['id'] ?? raw['imsInvoiceId'] ?? ''),
    gstRegistrationId: (raw['gstRegistrationId'] as string | null | undefined) ?? null,
    supplierGstin: String(raw['supplierGstin'] ?? ''),
    supplierName: String(raw['supplierName'] ?? ''),
    docType: raw['docType'] ? String(raw['docType']) : 'B2B',
    imsSection: raw['imsSection']
      ? String(raw['imsSection'])
      : raw['docType']
        ? String(raw['docType'])
        : 'B2B',
    invoiceNumber: String(raw['invoiceNumber'] ?? ''),
    invoiceDate: String(raw['invoiceDate'] ?? ''),
    placeOfSupplyState: (raw['placeOfSupplyState'] as string | null | undefined) ?? null,
    isRcm: Boolean(raw['isRcm']),
    returnPeriod: String(raw['returnPeriod'] ?? ''),
    invoiceValue: safeDecimalWire(raw['invoiceValue']),
    taxableValue: safeDecimalWire(raw['taxableValue']),
    igstAmount,
    cgstAmount,
    sgstAmount,
    cessAmount,
    portalItcAmount,
    booksVoucherId: (raw['booksVoucherId'] as string | null | undefined) ?? null,
    booksInvoiceValue:
      raw['booksInvoiceValue'] !== undefined && raw['booksInvoiceValue'] !== null
        ? safeDecimalWire(raw['booksInvoiceValue'])
        : null,
    booksTaxAmount:
      raw['booksTaxAmount'] !== undefined && raw['booksTaxAmount'] !== null
        ? safeDecimalWire(raw['booksTaxAmount'])
        : null,
    matchStatus: rawMatch,
    imsStatus: rawStatus,
    itcReductionAmount: safeDecimalWire(raw['itcReductionAmount']),
    remarks: (raw['remarks'] as string | null | undefined) ?? null,
    effectiveFilingPeriod,
    excludeFromGstr3b: Boolean(raw['excludeFromGstr3b']),
    effectiveGstr2bPeriod:
      (raw['effectiveGstr2bPeriod'] as string | null | undefined) ?? effectiveFilingPeriod,
    effectiveGstr3bPeriod:
      (raw['effectiveGstr3bPeriod'] as string | null | undefined) ?? effectiveFilingPeriod,
    amendmentOriginalInvoiceNo:
      (raw['amendmentOriginalInvoiceNo'] as string | null | undefined) ?? null,
    amendmentOriginalInvoiceDate:
      (raw['amendmentOriginalInvoiceDate'] as string | null | undefined) ?? null,
    versionNo: raw['versionNo'] !== undefined ? Number(raw['versionNo']) : undefined,
  };
}

function normalizeEditLogVersion(raw: Record<string, unknown>): EditLogVersionDto {
  const rawDiffs = Array.isArray(raw['changedFields']) ? raw['changedFields'] : [];
  const changedFields: EditLogChangedFieldDto[] = rawDiffs.map((item) => {
    const entry = (item && typeof item === 'object' ? item : {}) as Record<string, unknown>;
    return {
      fieldPath: String(entry['fieldPath'] ?? entry['field'] ?? ''),
      beforeValue: entry['beforeValue'] !== undefined ? entry['beforeValue'] : entry['oldValue'],
      afterValue: entry['afterValue'] !== undefined ? entry['afterValue'] : entry['newValue'],
    };
  });

  let canonicalSnapshot: Record<string, unknown> | string = {};
  const snapRaw = raw['canonicalSnapshot'];
  if (typeof snapRaw === 'string') {
    try {
      const parsed: unknown = JSON.parse(snapRaw);
      canonicalSnapshot =
        parsed && typeof parsed === 'object' && !Array.isArray(parsed)
          ? (parsed as Record<string, unknown>)
          : snapRaw;
    } catch {
      canonicalSnapshot = snapRaw;
    }
  } else if (snapRaw && typeof snapRaw === 'object') {
    canonicalSnapshot = snapRaw as Record<string, unknown>;
  }

  return {
    id: raw['id'] ? String(raw['id']) : undefined,
    entityType: raw['entityType'] ? String(raw['entityType']) : undefined,
    entityId: raw['entityId'] ? String(raw['entityId']) : undefined,
    versionNo: Number(raw['versionNo'] ?? 1),
    masterId: Number(raw['masterId'] ?? 0),
    alterId: Number(raw['alterId'] ?? 0),
    operation: String(raw['operation'] ?? 'CREATE'),
    actorPrincipalId: (raw['actorPrincipalId'] as string | null | undefined) ?? null,
    actorUsername: String(raw['actorUsername'] ?? 'system'),
    occurredAt: String(raw['occurredAt'] ?? ''),
    voucherNumberSnapshot: (raw['voucherNumberSnapshot'] as string | null | undefined) ?? null,
    voucherDateSnapshot: (raw['voucherDateSnapshot'] as string | null | undefined) ?? null,
    canonicalSnapshot,
    changedFields,
    snapshotSha256Hex: String(raw['snapshotSha256Hex'] ?? raw['snapshotSha256'] ?? ''),
  };
}

@Injectable({ providedIn: 'root' })
export class StatutoryService {
  private readonly http = inject(HttpClient);
  private readonly runtimeConfig = inject(RuntimeConfigService);
  private readonly document = inject(DOCUMENT);

  /** Tracks the last triggered client download for deterministic unit-test inspection. */
  lastDownloadedFilename: string | null = null;

  private readonly cachedTdsNaturesCompanyId = signal<string | null>(null);
  private readonly cachedTdsNaturesSignal = signal<readonly TdsNatureDto[]>([]);
  readonly cachedTdsNatures = this.cachedTdsNaturesSignal.asReadonly();

  cachedTdsNaturesFor(companyId: string | null | undefined): readonly TdsNatureDto[] {
    if (!companyId || this.cachedTdsNaturesCompanyId() !== companyId) {
      return [];
    }
    return this.cachedTdsNaturesSignal();
  }

  clearTdsNaturesCache(): void {
    this.cachedTdsNaturesCompanyId.set(null);
    this.cachedTdsNaturesSignal.set([]);
  }

  private companyUrl(companyId: string, suffix: string): string {
    return this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}${suffix}`);
  }

  triggerBlobDownload(blob: Blob, filename: string): void {
    this.lastDownloadedFilename = filename;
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

  // ---------------------------------------------------------------------------
  // 1. Multi-GSTIN & Statutory Rule Packs
  // ---------------------------------------------------------------------------

  async listGstRegistrations(
    companyId: string,
    options?: { readonly includeInactive?: boolean },
  ): Promise<readonly GstRegistrationMaster[]> {
    let params = new HttpParams();
    if (options?.includeInactive !== undefined) {
      params = params.set('includeInactive', String(options.includeInactive));
    }
    const body = await firstValueFrom(
      this.http.get<CursorPage<Record<string, unknown>> | readonly Record<string, unknown>[]>(
        this.companyUrl(companyId, '/gst/registrations'),
        { params, withCredentials: true },
      ),
    );
    return unwrapList(body).map((item) => normalizeGstRegistration(item));
  }

  async getGstRegistration(
    companyId: string,
    registrationId: string,
  ): Promise<GstRegistrationMaster> {
    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(
        this.companyUrl(companyId, `/gst/registrations/${encodeURIComponent(registrationId)}`),
        { withCredentials: true },
      ),
    );
    return normalizeGstRegistration(raw);
  }

  async createGstRegistration(
    companyId: string,
    payload: UpsertGstRegistrationRequest,
  ): Promise<GstRegistrationMaster> {
    const raw = await firstValueFrom(
      this.http.post<Record<string, unknown>>(
        this.companyUrl(companyId, '/gst/registrations'),
        payload,
        { withCredentials: true },
      ),
    );
    return normalizeGstRegistration(raw);
  }

  async updateGstRegistration(
    companyId: string,
    registrationId: string,
    payload: UpsertGstRegistrationRequest,
    versionNo?: number,
  ): Promise<GstRegistrationMaster> {
    const raw = await firstValueFrom(
      this.http.put<Record<string, unknown>>(
        this.companyUrl(companyId, `/gst/registrations/${encodeURIComponent(registrationId)}`),
        payload,
        { headers: ifMatchHeader(versionNo ?? payload.versionNo), withCredentials: true },
      ),
    );
    return normalizeGstRegistration(raw);
  }

  async deleteGstRegistration(
    companyId: string,
    registrationId: string,
    versionNo?: number,
  ): Promise<void> {
    await firstValueFrom(
      this.http.delete<void>(
        this.companyUrl(companyId, `/gst/registrations/${encodeURIComponent(registrationId)}`),
        { headers: ifMatchHeader(versionNo), withCredentials: true },
      ),
    );
  }

  async listRulePacks(
    companyId: string,
    asOfDate?: string,
  ): Promise<readonly StatutoryRulePackDto[]> {
    let params = new HttpParams();
    if (asOfDate) {
      params = params.set('asOfDate', asOfDate);
    }
    const body = await firstValueFrom(
      this.http.get<CursorPage<StatutoryRulePackDto> | readonly StatutoryRulePackDto[]>(
        this.companyUrl(companyId, '/statutory/rule-packs'),
        { params, withCredentials: true },
      ),
    );
    return unwrapList(body);
  }

  // ---------------------------------------------------------------------------
  // 2. Live GST Compute Preview & Uncertain Transactions (`Ctrl+J`)
  // ---------------------------------------------------------------------------

  async computeGstPreview(
    companyId: string,
    payload: UpsertVoucherRequest,
  ): Promise<GstComputePreviewResponse> {
    return firstValueFrom(
      this.http.post<GstComputePreviewResponse>(
        this.companyUrl(companyId, '/gst/compute-preview'),
        payload,
        { withCredentials: true },
      ),
    );
  }

  async listUncertainTransactions(
    companyId: string,
    fromDate?: string,
    toDate?: string,
    gstRegistrationId?: string | null,
  ): Promise<readonly UncertainTransactionDto[]> {
    let params = new HttpParams();
    if (fromDate) {
      params = params.set('fromDate', fromDate);
    }
    if (toDate) {
      params = params.set('toDate', toDate);
    }
    if (gstRegistrationId) {
      params = params.set('gstRegistrationId', gstRegistrationId);
    }
    const body = await firstValueFrom(
      this.http.get<CursorPage<UncertainTransactionDto> | readonly UncertainTransactionDto[]>(
        this.companyUrl(companyId, '/gst/uncertain-transactions'),
        { params, withCredentials: true },
      ),
    );
    return unwrapList(body);
  }

  async resolveUncertainTransaction(
    companyId: string,
    voucherId: string,
    payload: ResolveUncertainTransactionRequest,
  ): Promise<UncertainTransactionDto> {
    return firstValueFrom(
      this.http.post<UncertainTransactionDto>(
        this.companyUrl(
          companyId,
          `/gst/uncertain-transactions/${encodeURIComponent(voucherId)}/resolve`,
        ),
        payload,
        { withCredentials: true },
      ),
    );
  }

  async acceptUncertainConflict(
    companyId: string,
    voucherId: string,
    reason: string,
  ): Promise<UncertainTransactionDto | Record<string, unknown>> {
    const body: AcceptGstConflictRequest = { reason };
    return firstValueFrom(
      this.http.post<UncertainTransactionDto | Record<string, unknown>>(
        this.companyUrl(
          companyId,
          `/gst/uncertain-transactions/${encodeURIComponent(voucherId)}/accept-conflict`,
        ),
        body,
        { withCredentials: true },
      ),
    );
  }

  // ---------------------------------------------------------------------------
  // 3. GST Returns (`GSTR-1`, `GSTR-2B`, `GSTR-3B`, One-Click `GSTR-9`)
  // ---------------------------------------------------------------------------

  async getGstr1(
    companyId: string,
    query: {
      readonly fromDate?: string;
      readonly toDate?: string;
      readonly gstRegistrationId?: string | null;
    } = {},
  ): Promise<Gstr1ReportDto> {
    let params = new HttpParams();
    if (query.fromDate) {
      params = params.set('fromDate', query.fromDate);
    }
    if (query.toDate) {
      params = params.set('toDate', query.toDate);
    }
    if (query.gstRegistrationId) {
      params = params.set('gstRegistrationId', query.gstRegistrationId);
    }
    const raw = await firstValueFrom(
      this.http.get<Gstr1ReportDto>(this.companyUrl(companyId, '/gst/gstr1'), {
        params,
        withCredentials: true,
      }),
    );
    return {
      ...raw,
      b2b: raw.b2b ?? [],
      b2cl: raw.b2cl ?? [],
      b2cs: raw.b2cs ?? [],
      cdnr: raw.cdnr ?? [],
      cdnur: raw.cdnur ?? [],
      exp: raw.exp ?? [],
      at: raw.at ?? [],
      atadj: raw.atadj ?? [],
      exempt: raw.exempt ?? [],
      hsnB2b: raw.hsnB2b ?? [],
      hsnB2c: raw.hsnB2c ?? [],
      documentSummary: raw.documentSummary ?? [],
      uncertainCount: raw.uncertainCount ?? 0,
      totalTaxableValue: safeDecimalWire(raw.totalTaxableValue),
      totalIgst: safeDecimalWire(raw.totalIgst),
      totalCgst: safeDecimalWire(raw.totalCgst),
      totalSgst: safeDecimalWire(raw.totalSgst),
      totalCess: safeDecimalWire(raw.totalCess),
      totalTax: safeDecimalWire(raw.totalTax),
    };
  }

  async exportGstr1(
    companyId: string,
    query: {
      readonly fromDate?: string;
      readonly toDate?: string;
      readonly gstRegistrationId?: string | null;
    } = {},
    autoDownload = true,
  ): Promise<Blob> {
    let params = new HttpParams();
    if (query.fromDate) {
      params = params.set('fromDate', query.fromDate);
    }
    if (query.toDate) {
      params = params.set('toDate', query.toDate);
    }
    if (query.gstRegistrationId) {
      params = params.set('gstRegistrationId', query.gstRegistrationId);
    }
    const blob = await firstValueFrom(
      this.http.post(this.companyUrl(companyId, '/gst/gstr1/export'), query, {
        params,
        responseType: 'blob',
        withCredentials: true,
      }),
    );
    if (autoDownload) {
      const periodSlug = `${query.fromDate ?? 'period'}_${query.toDate ?? 'end'}`;
      this.triggerBlobDownload(blob, `GSTR1_${periodSlug}.json`);
    }
    return blob;
  }

  async importGstr2b(
    companyId: string,
    payload: Gstr2bImportRequest,
  ): Promise<Gstr2bReconciliationResponseDto> {
    const raw = await firstValueFrom(
      this.http.post<Gstr2bReconciliationResponseDto>(
        this.companyUrl(companyId, '/gst/gstr2b/import'),
        payload,
        { withCredentials: true },
      ),
    );
    return {
      ...raw,
      toleranceAmount: safeDecimalWire(raw.toleranceAmount, '1.00'),
      rows: raw.rows ?? [],
    };
  }

  async getGstr2bReconciliation(
    companyId: string,
    query: {
      readonly gstRegistrationId?: string | null;
      readonly returnPeriod?: string;
      readonly status?: string | null;
      readonly tolerance?: string | null;
    } = {},
  ): Promise<Gstr2bReconciliationResponseDto> {
    let params = new HttpParams();
    if (query.gstRegistrationId) {
      params = params.set('gstRegistrationId', query.gstRegistrationId);
    }
    if (query.returnPeriod) {
      params = params.set('returnPeriod', query.returnPeriod);
    }
    if (query.status && query.status !== 'ALL') {
      params = params.set('status', query.status);
    }
    if (query.tolerance) {
      params = params.set('tolerance', query.tolerance);
    }
    const raw = await firstValueFrom(
      this.http.get<Gstr2bReconciliationResponseDto>(
        this.companyUrl(companyId, '/gst/gstr2b/reconciliation'),
        { params, withCredentials: true },
      ),
    );
    return {
      ...raw,
      toleranceAmount: safeDecimalWire(raw.toleranceAmount, query.tolerance ?? '1.00'),
      rows: raw.rows ?? [],
    };
  }

  async matchGstr2bEntry(
    companyId: string,
    entryId: string,
    payload: Gstr2bMatchRequest,
  ): Promise<Gstr2bReconciliationRowDto> {
    return firstValueFrom(
      this.http.post<Gstr2bReconciliationRowDto>(
        this.companyUrl(companyId, `/gst/gstr2b/${encodeURIComponent(entryId)}/match`),
        payload,
        { withCredentials: true },
      ),
    );
  }

  async getGstr3b(
    companyId: string,
    query: {
      readonly fromDate?: string;
      readonly toDate?: string;
      readonly returnPeriod?: string;
      readonly gstRegistrationId?: string | null;
    } = {},
  ): Promise<Gstr3bReportDto> {
    let params = new HttpParams();
    if (query.fromDate) {
      params = params.set('fromDate', query.fromDate);
    }
    if (query.toDate) {
      params = params.set('toDate', query.toDate);
    }
    if (query.returnPeriod) {
      params = params.set('returnPeriod', query.returnPeriod);
    }
    if (query.gstRegistrationId) {
      params = params.set('gstRegistrationId', query.gstRegistrationId);
    }
    const raw = await firstValueFrom(
      this.http.get<Record<string, unknown>>(this.companyUrl(companyId, '/gst/gstr3b'), {
        params,
        withCredentials: true,
      }),
    );

    const rawT5 = raw['table5ExemptNilNonGst'] as Record<string, unknown> | undefined;
    const table5ExemptNilNonGst: Gstr3bTable5ExemptInwardDto = {
      compositionExemptNilInterState: safeDecimalWire(rawT5?.['compositionExemptNilInterState']),
      compositionExemptNilIntraState: safeDecimalWire(rawT5?.['compositionExemptNilIntraState']),
      nonGstInterState: safeDecimalWire(rawT5?.['nonGstInterState']),
      nonGstIntraState: safeDecimalWire(rawT5?.['nonGstIntraState']),
    };

    const table32InterStateUnregistered: readonly Gstr3bTable32RowDto[] = Array.isArray(
      raw['table32InterStateUnregistered'],
    )
      ? (raw['table32InterStateUnregistered'] as readonly Gstr3bTable32RowDto[])
      : [];

    const table61PaymentOfTax: readonly Gstr3bTable61TaxPaymentRowDto[] = Array.isArray(
      raw['table61PaymentOfTax'],
    )
      ? (raw['table61PaymentOfTax'] as readonly Gstr3bTable61TaxPaymentRowDto[])
      : [];

    return {
      fromDate: (raw['fromDate'] as string | undefined) ?? query.fromDate,
      toDate: (raw['toDate'] as string | undefined) ?? query.toDate,
      returnPeriod: (raw['returnPeriod'] as string | undefined) ?? query.returnPeriod,
      gstRegistrationId:
        (raw['gstRegistrationId'] as string | null | undefined) ?? query.gstRegistrationId ?? null,
      gstin: (raw['gstin'] as string | null | undefined) ?? null,
      outwardTaxable: normalizeTaxBucket(raw['outwardTaxable']),
      outwardZeroRated: normalizeTaxBucket(raw['outwardZeroRated']),
      outwardNilExempt: normalizeTaxBucket(raw['outwardNilExempt']),
      inwardRcm: normalizeTaxBucket(raw['inwardRcm']),
      outwardNonGst: normalizeTaxBucket(raw['outwardNonGst']),
      eligibleItc: normalizeTaxBucket(raw['eligibleItc']),
      itcTable4aBreakdown: normalizeTable4aBreakdown(raw['itcTable4aBreakdown']),
      itcReversed: normalizeTaxBucket(raw['itcReversed']),
      netTaxPayable: normalizeTaxBucket(raw['netTaxPayable']),
      imsAcceptedCount:
        raw['imsAcceptedCount'] !== undefined ? Number(raw['imsAcceptedCount']) : undefined,
      imsPendingItcDeferred:
        raw['imsPendingItcDeferred'] !== undefined
          ? safeDecimalWire(raw['imsPendingItcDeferred'])
          : undefined,
      imsItcReductionTotal:
        raw['imsItcReductionTotal'] !== undefined
          ? safeDecimalWire(raw['imsItcReductionTotal'])
          : undefined,
      uncertainCount:
        raw['uncertainCount'] !== undefined ? Number(raw['uncertainCount']) : undefined,
      table32InterStateUnregistered,
      table5ExemptNilNonGst,
      table61PaymentOfTax,
    };
  }

  async exportGstr3b(
    companyId: string,
    query: {
      readonly fromDate?: string;
      readonly toDate?: string;
      readonly returnPeriod?: string;
      readonly gstRegistrationId?: string | null;
    } = {},
    autoDownload = true,
  ): Promise<Blob> {
    let params = new HttpParams();
    if (query.fromDate) {
      params = params.set('fromDate', query.fromDate);
    }
    if (query.toDate) {
      params = params.set('toDate', query.toDate);
    }
    if (query.returnPeriod) {
      params = params.set('returnPeriod', query.returnPeriod);
    }
    if (query.gstRegistrationId) {
      params = params.set('gstRegistrationId', query.gstRegistrationId);
    }
    const blob = await firstValueFrom(
      this.http.post(this.companyUrl(companyId, '/gst/gstr3b/export'), query, {
        params,
        responseType: 'blob',
        withCredentials: true,
      }),
    );
    if (autoDownload) {
      const suffix = query.returnPeriod || query.toDate || 'return';
      this.triggerBlobDownload(blob, `GSTR3B_${suffix}.json`);
    }
    return blob;
  }

  async getGstr9(
    companyId: string,
    fiscalYearId?: string,
    options?: {
      readonly gstRegistrationId?: string | null;
      readonly sections?: Gstr9SectionsScope;
    },
  ): Promise<Gstr9ReportDto> {
    let params = new HttpParams();
    if (isUuidWire(fiscalYearId)) {
      params = params.set('fiscalYearId', fiscalYearId.trim());
    }
    if (options?.gstRegistrationId) {
      params = params.set('gstRegistrationId', options.gstRegistrationId);
    }
    if (options?.sections) {
      params = params.set('sections', options.sections);
    }
    const raw = await firstValueFrom(
      this.http.get<Gstr9ReportDto>(this.companyUrl(companyId, '/gst/gstr9'), {
        params,
        withCredentials: true,
      }),
    );
    return {
      ...raw,
      table4Outward: raw.table4Outward ?? [],
      table5Exempt: raw.table5Exempt ?? [],
      table6ItcAvailed: raw.table6ItcAvailed ?? [],
      table7ItcReversed: raw.table7ItcReversed ?? [],
      table8Reconciliation: raw.table8Reconciliation ?? [],
      table9TaxPaid: raw.table9TaxPaid ?? [],
      table10To13PriorFyAmendments: raw.table10To13PriorFyAmendments ?? [],
      table14DifferentialTax: raw.table14DifferentialTax ?? [],
      table15DemandsRefunds: raw.table15DemandsRefunds ?? [],
      table16CompositionDeemedSupply: raw.table16CompositionDeemedSupply ?? [],
      table17HsnOutward: raw.table17HsnOutward ?? [],
      table18HsnInward: raw.table18HsnInward ?? [],
      reconciliationVariance: raw.reconciliationVariance ?? [],
      totalOutwardTaxable: safeDecimalWire(raw.totalOutwardTaxable),
      totalOutwardTax: safeDecimalWire(raw.totalOutwardTax),
      totalItcAvailed: safeDecimalWire(raw.totalItcAvailed),
      totalItcReversed: safeDecimalWire(raw.totalItcReversed),
      netTaxPayable: safeDecimalWire(raw.netTaxPayable),
      reconciliationDifference: safeDecimalWire(raw.reconciliationDifference),
    };
  }

  async exportGstr9(
    companyId: string,
    fiscalYearId: string,
    format: Gstr9ExportFormat,
    autoDownload = true,
    options?: {
      readonly gstRegistrationId?: string | null;
      readonly sections?: Gstr9SectionsScope;
    },
  ): Promise<Blob> {
    let params = new HttpParams().set('format', format);
    const fyUuid = isUuidWire(fiscalYearId) ? fiscalYearId.trim() : undefined;
    if (fyUuid) {
      params = params.set('fiscalYearId', fyUuid);
    }
    if (options?.gstRegistrationId) {
      params = params.set('gstRegistrationId', options.gstRegistrationId);
    }
    if (options?.sections) {
      params = params.set('sections', options.sections);
    }
    const bodyPayload: Record<string, unknown> = {
      format,
      ...(fyUuid ? { fiscalYearId: fyUuid } : {}),
      ...(options?.gstRegistrationId ? { gstRegistrationId: options.gstRegistrationId } : {}),
      ...(options?.sections ? { sections: options.sections } : {}),
    };
    const blob = await firstValueFrom(
      this.http.post(this.companyUrl(companyId, '/gst/gstr9/export'), bodyPayload, {
        params,
        responseType: 'blob',
        withCredentials: true,
      }),
    );
    if (autoDownload) {
      const ext = format === 'XLSX' ? 'xlsx' : 'json';
      this.triggerBlobDownload(blob, `GSTR9_${fiscalYearId || 'annual'}.${ext}`);
    }
    return blob;
  }

  // ---------------------------------------------------------------------------
  // 4. Rel 7.2 IMS (Invoice Management System) Reconciliation & GSTIN Lookup
  // ---------------------------------------------------------------------------

  async importImsJson(
    companyId: string,
    payload: ImsImportPayload | Record<string, unknown>,
  ): Promise<readonly ImsInvoiceDto[]> {
    const body = await firstValueFrom(
      this.http.post<CursorPage<Record<string, unknown>> | readonly Record<string, unknown>[]>(
        this.companyUrl(companyId, '/gst/ims/import-json'),
        payload,
        { withCredentials: true },
      ),
    );
    return unwrapList(body).map((item) => normalizeImsInvoice(item));
  }

  async listImsInvoices(
    companyId: string,
    query: {
      readonly returnPeriod?: string;
      readonly gstRegistrationId?: string | null;
      readonly docType?: string | null;
      readonly imsSection?: string | null;
    } = {},
  ): Promise<readonly ImsInvoiceDto[]> {
    let params = new HttpParams();
    if (query.returnPeriod) {
      params = params.set('returnPeriod', query.returnPeriod);
    }
    if (query.gstRegistrationId) {
      params = params.set('gstRegistrationId', query.gstRegistrationId);
    }
    if (query.docType) {
      params = params.set('docType', query.docType);
    }
    if (query.imsSection) {
      params = params.set('imsSection', query.imsSection);
    }
    const body = await firstValueFrom(
      this.http.get<CursorPage<Record<string, unknown>> | readonly Record<string, unknown>[]>(
        this.companyUrl(companyId, '/gst/ims/invoices'),
        { params, withCredentials: true },
      ),
    );
    return unwrapList(body).map((item) => normalizeImsInvoice(item));
  }

  async listImsBooksView(
    companyId: string,
    query: {
      readonly gstRegistrationId?: string | null;
      readonly returnPeriod?: string;
    } = {},
  ): Promise<readonly ImsBooksViewRowDto[]> {
    let params = new HttpParams();
    if (query.gstRegistrationId) {
      params = params.set('gstRegistrationId', query.gstRegistrationId);
    }
    if (query.returnPeriod) {
      params = params.set('returnPeriod', query.returnPeriod);
    }
    const body = await firstValueFrom(
      this.http.get<CursorPage<ImsBooksViewRowDto> | readonly ImsBooksViewRowDto[]>(
        this.companyUrl(companyId, '/gst/ims/books-view'),
        { params, withCredentials: true },
      ),
    );
    return unwrapList(body);
  }

  async applyImsAction(companyId: string, payload: ImsActionRequest): Promise<ImsInvoiceDto> {
    const raw = await firstValueFrom(
      this.http.post<Record<string, unknown>>(
        this.companyUrl(companyId, '/gst/ims/actions'),
        payload,
        { withCredentials: true },
      ),
    );
    return normalizeImsInvoice(raw);
  }

  async applyImsBatchAction(
    companyId: string,
    payload: ImsBatchActionRequest,
  ): Promise<ImsBatchActionResponse> {
    const raw = await firstValueFrom(
      this.http.post<Record<string, unknown>>(
        this.companyUrl(companyId, '/gst/ims/actions/batch'),
        payload,
        { withCredentials: true },
      ),
    );
    const updatedList = Array.isArray(raw['updatedInvoices'])
      ? (raw['updatedInvoices'] as Record<string, unknown>[]).map((item) =>
          normalizeImsInvoice(item),
        )
      : [];
    return {
      processedCount: Number(raw['processedCount'] ?? updatedList.length),
      action: String(raw['action'] ?? payload.action),
      effectiveItcDelta: safeDecimalWire(raw['effectiveItcDelta']),
      updatedInvoices: updatedList,
    };
  }

  async exportImsOfflineJson(
    companyId: string,
    query: {
      readonly returnPeriod?: string;
      readonly gstRegistrationId?: string | null;
    } = {},
    autoDownload = true,
  ): Promise<Blob> {
    let params = new HttpParams();
    if (query.returnPeriod) {
      params = params.set('returnPeriod', query.returnPeriod);
    }
    if (query.gstRegistrationId) {
      params = params.set('gstRegistrationId', query.gstRegistrationId);
    }
    const blob = await firstValueFrom(
      this.http.post(this.companyUrl(companyId, '/gst/ims/export-json'), query, {
        params,
        responseType: 'blob',
        withCredentials: true,
      }),
    );
    if (autoDownload) {
      this.triggerBlobDownload(blob, `IMS_ACTIONS_${query.returnPeriod || 'current'}.json`);
    }
    return blob;
  }

  async lookupGstin(
    companyId: string,
    payload: GstinLookupRequest,
  ): Promise<GstinLookupResponse> {
    return firstValueFrom(
      this.http.post<GstinLookupResponse>(
        this.companyUrl(companyId, '/gst/gstin-lookup'),
        payload,
        { withCredentials: true },
      ),
    );
  }

  // ---------------------------------------------------------------------------
  // 5. e-Invoice & e-Way Bill Registers + Lifecycle Operations
  // ---------------------------------------------------------------------------

  async listEinvoiceRegister(
    companyId: string,
    query: {
      readonly fromDate?: string;
      readonly toDate?: string;
      readonly status?: string | null;
      readonly gstRegistrationId?: string | null;
    } = {},
  ): Promise<readonly EinvoiceRegisterRowDto[]> {
    let params = new HttpParams();
    if (query.fromDate) {
      params = params.set('fromDate', query.fromDate);
    }
    if (query.toDate) {
      params = params.set('toDate', query.toDate);
    }
    if (query.status && query.status !== 'ALL') {
      params = params.set('status', query.status);
    }
    if (query.gstRegistrationId) {
      params = params.set('gstRegistrationId', query.gstRegistrationId);
    }
    const body = await firstValueFrom(
      this.http.get<CursorPage<EinvoiceRegisterRowDto> | readonly EinvoiceRegisterRowDto[]>(
        this.companyUrl(companyId, '/gst/einvoice'),
        { params, withCredentials: true },
      ),
    );
    return unwrapList(body);
  }

  async generateEinvoice(
    companyId: string,
    voucherId: string,
    enforce30DayWindow = true,
  ): Promise<EinvoiceGenerateResponse> {
    const params = new HttpParams().set('enforce30DayWindow', String(enforce30DayWindow));
    return firstValueFrom(
      this.http.post<EinvoiceGenerateResponse>(
        this.companyUrl(companyId, `/gst/einvoice/${encodeURIComponent(voucherId)}/generate`),
        {},
        { params, withCredentials: true },
      ),
    );
  }

  async cancelEinvoice(
    companyId: string,
    voucherId: string,
    payload: EinvoiceCancelRequest,
  ): Promise<EinvoiceGenerateResponse> {
    return firstValueFrom(
      this.http.post<EinvoiceGenerateResponse>(
        this.companyUrl(companyId, `/gst/einvoice/${encodeURIComponent(voucherId)}/cancel`),
        payload,
        { withCredentials: true },
      ),
    );
  }

  async importEinvoiceOffline(
    companyId: string,
    payload: EinvoiceOfflineImportRequest,
  ): Promise<readonly EinvoiceGenerateResponse[]> {
    const body = await firstValueFrom(
      this.http.post<
        CursorPage<EinvoiceGenerateResponse> | readonly EinvoiceGenerateResponse[]
      >(this.companyUrl(companyId, '/gst/einvoice/import-offline'), payload, {
        withCredentials: true,
      }),
    );
    return unwrapList(body);
  }

  async exportEinvoiceOfflineJson(
    companyId: string,
    voucherIds: readonly string[] = [],
    autoDownload = true,
  ): Promise<Blob> {
    const blob = await firstValueFrom(
      this.http.post(
        this.companyUrl(companyId, '/gst/einvoice/export-offline-json'),
        { voucherIds },
        { responseType: 'blob', withCredentials: true },
      ),
    );
    if (autoDownload) {
      this.triggerBlobDownload(blob, 'einvoice_bulk_offline.json');
    }
    return blob;
  }

  async listEwayBillRegister(
    companyId: string,
    query: {
      readonly fromDate?: string;
      readonly toDate?: string;
      readonly status?: string | null;
      readonly gstRegistrationId?: string | null;
    } = {},
  ): Promise<readonly EwayBillRegisterRowDto[]> {
    let params = new HttpParams();
    if (query.fromDate) {
      params = params.set('fromDate', query.fromDate);
    }
    if (query.toDate) {
      params = params.set('toDate', query.toDate);
    }
    if (query.status && query.status !== 'ALL') {
      params = params.set('status', query.status);
    }
    if (query.gstRegistrationId) {
      params = params.set('gstRegistrationId', query.gstRegistrationId);
    }
    const body = await firstValueFrom(
      this.http.get<CursorPage<EwayBillRegisterRowDto> | readonly EwayBillRegisterRowDto[]>(
        this.companyUrl(companyId, '/gst/eway-bill'),
        { params, withCredentials: true },
      ),
    );
    return unwrapList(body);
  }

  async generateEwayBill(
    companyId: string,
    voucherId: string,
    payload: EwayBillGenerateRequest,
  ): Promise<EwayBillGenerateResponse> {
    return firstValueFrom(
      this.http.post<EwayBillGenerateResponse>(
        this.companyUrl(companyId, `/gst/eway-bill/${encodeURIComponent(voucherId)}/generate`),
        payload,
        { withCredentials: true },
      ),
    );
  }

  async cancelEwayBill(
    companyId: string,
    voucherId: string,
    payload: EwayBillCancelRequest,
  ): Promise<EwayBillGenerateResponse> {
    return firstValueFrom(
      this.http.post<EwayBillGenerateResponse>(
        this.companyUrl(companyId, `/gst/eway-bill/${encodeURIComponent(voucherId)}/cancel`),
        payload,
        { withCredentials: true },
      ),
    );
  }

  async updateEwayBillPartB(
    companyId: string,
    voucherId: string,
    payload: EwayBillPartBUpdateRequest,
  ): Promise<EwayBillGenerateResponse> {
    return firstValueFrom(
      this.http.put<EwayBillGenerateResponse>(
        this.companyUrl(companyId, `/gst/eway-bill/${encodeURIComponent(voucherId)}/part-b`),
        payload,
        { withCredentials: true },
      ),
    );
  }

  async extendEwayBillValidity(
    companyId: string,
    voucherId: string,
    payload: EwayBillExtendRequest,
  ): Promise<EwayBillGenerateResponse> {
    return firstValueFrom(
      this.http.post<EwayBillGenerateResponse>(
        this.companyUrl(companyId, `/gst/eway-bill/${encodeURIComponent(voucherId)}/extend`),
        payload,
        { withCredentials: true },
      ),
    );
  }

  async importEwayBillOffline(
    companyId: string,
    payload: EwayBillOfflineImportRequest,
  ): Promise<readonly EwayBillGenerateResponse[]> {
    const body = await firstValueFrom(
      this.http.post<
        CursorPage<EwayBillGenerateResponse> | readonly EwayBillGenerateResponse[]
      >(this.companyUrl(companyId, '/gst/eway-bill/import-offline'), payload, {
        withCredentials: true,
      }),
    );
    return unwrapList(body);
  }

  async exportEwayBillOfflineJson(
    companyId: string,
    voucherIds: readonly string[] = [],
    autoDownload = true,
  ): Promise<Blob> {
    const blob = await firstValueFrom(
      this.http.post(
        this.companyUrl(companyId, '/gst/eway-bill/export-offline-json'),
        { voucherIds },
        { responseType: 'blob', withCredentials: true },
      ),
    );
    if (autoDownload) {
      this.triggerBlobDownload(blob, 'ewaybill_bulk_offline.json');
    }
    return blob;
  }

  // ---------------------------------------------------------------------------
  // 6. TDS Form 26Q, TCS Form 27EQ, Challan ITNS 281 & Protean FVU 1.2
  // ---------------------------------------------------------------------------

  async listTdsNatures(
    companyId: string,
    options?: { readonly includeInactive?: boolean },
  ): Promise<readonly TdsNatureDto[]> {
    let params = new HttpParams();
    if (options?.includeInactive !== undefined) {
      params = params.set('includeInactive', String(options.includeInactive));
    }
    const body = await firstValueFrom(
      this.http.get<CursorPage<TdsNatureDto> | readonly TdsNatureDto[]>(
        this.companyUrl(companyId, '/tds/natures'),
        { params, withCredentials: true },
      ),
    );
    const list = unwrapList(body);
    this.cachedTdsNaturesCompanyId.set(companyId);
    this.cachedTdsNaturesSignal.set(list);
    return list;
  }

  async getTdsNature(companyId: string, natureId: string): Promise<TdsNatureDto> {
    return firstValueFrom(
      this.http.get<TdsNatureDto>(
        this.companyUrl(companyId, `/tds/natures/${encodeURIComponent(natureId)}`),
        { withCredentials: true },
      ),
    );
  }

  async createTdsNature(
    companyId: string,
    payload: UpsertTdsNatureRequest,
  ): Promise<TdsNatureDto> {
    const created = await firstValueFrom(
      this.http.post<TdsNatureDto>(this.companyUrl(companyId, '/tds/natures'), payload, {
        withCredentials: true,
      }),
    );
    if (this.cachedTdsNaturesCompanyId() === companyId) {
      this.cachedTdsNaturesSignal.set([...this.cachedTdsNaturesSignal(), created]);
    } else {
      this.cachedTdsNaturesCompanyId.set(companyId);
      this.cachedTdsNaturesSignal.set([created]);
    }
    return created;
  }

  async updateTdsNature(
    companyId: string,
    natureId: string,
    payload: UpsertTdsNatureRequest,
    versionNo?: number,
  ): Promise<TdsNatureDto> {
    const v = versionNo ?? payload.versionNo;
    const body = v !== undefined ? { ...payload, versionNo: v } : payload;
    const updated = await firstValueFrom(
      this.http.put<TdsNatureDto>(
        this.companyUrl(companyId, `/tds/natures/${encodeURIComponent(natureId)}`),
        body,
        { headers: ifMatchHeader(v), withCredentials: true },
      ),
    );
    if (this.cachedTdsNaturesCompanyId() === companyId) {
      this.cachedTdsNaturesSignal.set(
        this.cachedTdsNaturesSignal().map((item) => (item.id === natureId ? updated : item)),
      );
    }
    return updated;
  }

  async deleteTdsNature(
    companyId: string,
    natureId: string,
    versionNo?: number,
  ): Promise<void> {
    await firstValueFrom(
      this.http.delete<void>(
        this.companyUrl(companyId, `/tds/natures/${encodeURIComponent(natureId)}`),
        { headers: ifMatchHeader(versionNo), withCredentials: true },
      ),
    );
    if (this.cachedTdsNaturesCompanyId() === companyId) {
      this.cachedTdsNaturesSignal.set(
        this.cachedTdsNaturesSignal().filter((item) => item.id !== natureId),
      );
    }
  }

  async listTdsDeductions(
    companyId: string,
    query: {
      readonly fiscalYearId?: string;
      readonly quarter?: TdsQuarter | string;
      readonly sectionCode?: string;
      readonly status?: 'ALL' | 'MAPPED' | 'UNMAPPED';
      readonly isTcs?: boolean;
    } = {},
  ): Promise<readonly TdsDeductionRowDto[]> {
    let params = new HttpParams();
    if (isUuidWire(query.fiscalYearId)) {
      params = params.set('fiscalYearId', query.fiscalYearId.trim());
    }
    if (query.quarter) {
      params = params.set('quarter', query.quarter);
    }
    if (query.sectionCode) {
      params = params.set('sectionCode', query.sectionCode);
    }
    if (query.status) {
      params = params.set('status', query.status);
    }
    if (query.isTcs !== undefined) {
      params = params.set('isTcs', String(query.isTcs));
    }
    const body = await firstValueFrom(
      this.http.get<CursorPage<TdsDeductionRowDto> | readonly TdsDeductionRowDto[]>(
        this.companyUrl(companyId, '/tds/deductions'),
        { params, withCredentials: true },
      ),
    );
    return unwrapList(body);
  }

  async listTdsChallans(
    companyId: string,
    query: {
      readonly fiscalYearId?: string;
      readonly quarter?: TdsQuarter | string;
      readonly sectionCode?: string;
    } = {},
  ): Promise<readonly TdsChallanDto[]> {
    let params = new HttpParams();
    if (isUuidWire(query.fiscalYearId)) {
      params = params.set('fiscalYearId', query.fiscalYearId.trim());
    }
    if (query.quarter) {
      params = params.set('quarter', query.quarter);
    }
    if (query.sectionCode) {
      params = params.set('sectionCode', query.sectionCode);
    }
    const body = await firstValueFrom(
      this.http.get<CursorPage<TdsChallanDto> | readonly TdsChallanDto[]>(
        this.companyUrl(companyId, '/tds/challans'),
        { params, withCredentials: true },
      ),
    );
    return unwrapList(body);
  }

  async createTdsChallan(
    companyId: string,
    payload: CreateTdsChallanRequest,
  ): Promise<TdsChallanDto> {
    const wirePayload: CreateTdsChallanRequest = isUuidWire(payload.fiscalYearId)
      ? payload
      : { ...payload, fiscalYearId: undefined };
    return firstValueFrom(
      this.http.post<TdsChallanDto>(this.companyUrl(companyId, '/tds/challans'), wirePayload, {
        withCredentials: true,
      }),
    );
  }

  async mapChallanDeductions(
    companyId: string,
    challanId: string,
    payload: MapChallanDeductionsRequest,
  ): Promise<TdsChallanDto> {
    return firstValueFrom(
      this.http.post<TdsChallanDto>(
        this.companyUrl(companyId, `/tds/challans/${encodeURIComponent(challanId)}/map`),
        payload,
        { withCredentials: true },
      ),
    );
  }

  async getTdsForm26q(
    companyId: string,
    quarter: TdsQuarter,
    fiscalYearId?: string,
  ): Promise<TdsForm26qReportDto> {
    let params = new HttpParams().set('quarter', quarter);
    if (isUuidWire(fiscalYearId)) {
      params = params.set('fiscalYearId', fiscalYearId.trim());
    }
    const raw = await firstValueFrom(
      this.http.get<TdsForm26qReportDto>(this.companyUrl(companyId, '/tds/form26q'), {
        params,
        withCredentials: true,
      }),
    );
    return this.normalizeTdsReport(raw, quarter, fiscalYearId);
  }

  async getTdsForm27eq(
    companyId: string,
    quarter: TdsQuarter,
    fiscalYearId?: string,
  ): Promise<TdsForm26qReportDto> {
    let params = new HttpParams().set('quarter', quarter);
    if (isUuidWire(fiscalYearId)) {
      params = params.set('fiscalYearId', fiscalYearId.trim());
    }
    const raw = await firstValueFrom(
      this.http.get<TdsForm26qReportDto>(this.companyUrl(companyId, '/tds/form-27eq'), {
        params,
        withCredentials: true,
      }),
    );
    return this.normalizeTdsReport(raw, quarter, fiscalYearId);
  }

  async validateTdsFvu(
    companyId: string,
    query: {
      readonly quarter: TdsQuarter;
      readonly fiscalYearId?: string;
      readonly formType?: TdsFormType;
    },
  ): Promise<TdsFvuValidationResponseDto> {
    const formType = query.formType ?? '26Q';
    let params = new HttpParams().set('quarter', query.quarter).set('formType', formType);
    const fyUuid = isUuidWire(query.fiscalYearId) ? query.fiscalYearId.trim() : undefined;
    if (fyUuid) {
      params = params.set('fiscalYearId', fyUuid);
    }
    const bodyPayload: Record<string, unknown> = {
      quarter: query.quarter,
      formType,
      ...(fyUuid ? { fiscalYearId: fyUuid } : {}),
    };
    return firstValueFrom(
      this.http.post<TdsFvuValidationResponseDto>(
        this.companyUrl(companyId, '/tds/validate-fvu'),
        bodyPayload,
        { params, withCredentials: true },
      ),
    );
  }

  async exportTdsFvu(
    companyId: string,
    quarter: TdsQuarter,
    fiscalYearId?: string,
    autoDownload = true,
    options?: {
      readonly formType?: TdsFormType;
      readonly fileFormat?: TdsFvuFileFormat;
    },
  ): Promise<Blob> {
    const formType = options?.formType ?? '26Q';
    const fileFormat = options?.fileFormat ?? 'FVU';
    let params = new HttpParams()
      .set('quarter', quarter)
      .set('formType', formType)
      .set('fileFormat', fileFormat);
    const fyUuid = isUuidWire(fiscalYearId) ? fiscalYearId.trim() : undefined;
    if (fyUuid) {
      params = params.set('fiscalYearId', fyUuid);
    }
    const bodyPayload: Record<string, unknown> = {
      quarter,
      formType,
      fileFormat,
      ...(fyUuid ? { fiscalYearId: fyUuid } : {}),
    };
    const blob = await firstValueFrom(
      this.http.post(this.companyUrl(companyId, '/tds/export-fvu'), bodyPayload, {
        params,
        responseType: 'blob',
        withCredentials: true,
      }),
    );
    if (autoDownload) {
      const ext = fileFormat === 'TXT' ? 'txt' : 'fvu';
      this.triggerBlobDownload(blob, `Form${formType}_${quarter}_${fiscalYearId || 'FY'}.${ext}`);
    }
    return blob;
  }

  // ---------------------------------------------------------------------------
  // 7. Immutable MCA Edit Log (`Alt+Q` & 18-Entity Explorer)
  // ---------------------------------------------------------------------------

  async exploreEditLog(
    companyId: string,
    query: EditLogExplorerQuery = {},
  ): Promise<EditLogExplorerResponseDto> {
    let params = new HttpParams();
    if (query.entityType && query.entityType !== 'ALL') {
      params = params.set('entityType', query.entityType);
    }
    if (query.operation && query.operation !== 'ALL') {
      params = params.set('operation', query.operation);
    }
    if (query.actorId) {
      params = params.set('actorId', query.actorId);
    }
    if (query.fromDate) {
      params = params.set('fromDate', query.fromDate);
    }
    if (query.toDate) {
      params = params.set('toDate', query.toDate);
    }
    if (query.search && query.search.trim().length > 0) {
      params = params.set('search', query.search.trim());
    }
    if (query.cursor) {
      params = params.set('cursor', query.cursor);
    }
    if (query.limit !== undefined) {
      params = params.set('limit', String(query.limit));
    }
    const raw = await firstValueFrom(
      this.http.get<EditLogExplorerResponseDto>(this.companyUrl(companyId, '/edit-log/explorer'), {
        params,
        withCredentials: true,
      }),
    );
    return {
      ...raw,
      items: raw.items ?? [],
    };
  }

  async getEditLogVersions(
    companyId: string,
    entityType: EditLogEntityType | string,
    entityId: string,
  ): Promise<readonly EditLogVersionDto[]> {
    const body = await firstValueFrom(
      this.http.get<CursorPage<Record<string, unknown>> | readonly Record<string, unknown>[]>(
        this.companyUrl(
          companyId,
          `/edit-log/${encodeURIComponent(entityType)}/${encodeURIComponent(entityId)}/versions`,
        ),
        { withCredentials: true },
      ),
    );
    return unwrapList(body)
      .map((item) => normalizeEditLogVersion(item))
      .sort((a, b) => a.versionNo - b.versionNo);
  }

  // ---------------------------------------------------------------------------
  // 8. Cryptographic MC-AUDIT-2 Verification & Read-Only Forensic Events
  // ---------------------------------------------------------------------------

  async verifyAuditChain(): Promise<AuditChainVerifyResponseDto> {
    return firstValueFrom(
      this.http.get<AuditChainVerifyResponseDto>(this.runtimeConfig.url('/admin/audit/verify'), {
        withCredentials: true,
      }),
    );
  }

  async listForensicAuditEvents(
    query: {
      readonly companyId?: string | null;
      readonly eventType?: string | null;
      readonly fromTs?: string | null;
      readonly toTs?: string | null;
      readonly aroundSequence?: number | null;
      readonly limit?: number;
    } = {},
  ): Promise<AuditForensicEventsResponseDto> {
    let params = new HttpParams();
    if (query.companyId) {
      params = params.set('companyId', query.companyId);
    }
    if (query.eventType && query.eventType.trim().length > 0) {
      params = params.set('eventType', query.eventType.trim());
    }
    if (query.fromTs) {
      params = params.set('fromTs', query.fromTs);
    }
    if (query.toTs) {
      params = params.set('toTs', query.toTs);
    }
    if (query.aroundSequence !== undefined && query.aroundSequence !== null) {
      params = params.set('aroundSequence', String(query.aroundSequence));
    }
    if (query.limit !== undefined) {
      params = params.set('limit', String(query.limit));
    }
    const raw = await firstValueFrom(
      this.http.get<AuditForensicEventsResponseDto>(this.runtimeConfig.url('/admin/audit/events'), {
        params,
        withCredentials: true,
      }),
    );
    return {
      ...raw,
      events: raw.events ?? [],
    };
  }

  private normalizeTdsReport(
    raw: TdsForm26qReportDto,
    quarter: TdsQuarter,
    fiscalYearId?: string,
  ): TdsForm26qReportDto {
    return {
      ...raw,
      quarter: raw.quarter ?? quarter,
      fiscalYearId: raw.fiscalYearId ?? fiscalYearId ?? '',
      deductions: raw.deductions ?? [],
      challans: raw.challans ?? [],
      totalGrossAmount: safeDecimalWire(raw.totalGrossAmount),
      totalTdsDeducted: safeDecimalWire(raw.totalTdsDeducted),
      totalTdsDeposited: safeDecimalWire(raw.totalTdsDeposited),
      unpaidTdsAmount: safeDecimalWire(raw.unpaidTdsAmount),
    };
  }
}
