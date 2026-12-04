import { HttpClient, HttpResponse } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ProblemFeedbackStore } from '../core/http/problem-details.interceptor';
import { RuntimeConfigService } from '../core/http/runtime-config.service';

export type InstallationSecurityState = 'UNINITIALISED' | 'ACTIVE' | 'QUARANTINED';
export type FiscalPeriodState = 'OPEN' | 'SOFT_LOCKED' | 'CLOSED';

export interface SystemStatusResponse {
  readonly securityState: InstallationSecurityState;
  readonly fenceEpoch: number;
  readonly version: string;
  readonly quarantineReason?: string | null;
}

export interface CompanyFeaturesConfig {
  readonly maintainAccounts: boolean;
  readonly billWiseEnabled: boolean;
  readonly costCentresEnabled: boolean;
  readonly interestCalculationEnabled?: boolean;
  readonly maintainInventory: boolean;
  readonly inventoryIntegrated: boolean;
  readonly multiplePriceLevelsEnabled?: boolean;
  readonly batchesEnabled?: boolean;
  readonly expiryDateForBatchesEnabled?: boolean;
  readonly jobOrderProcessingEnabled?: boolean;
  readonly costTrackingEnabled?: boolean;
  readonly jobCostingEnabled?: boolean;
  readonly useDiscountColumnInInvoices?: boolean;
  readonly useSeparateActualAndBilledQty?: boolean;
  readonly gstEnabled: boolean;
  readonly multiGstinEnabled: boolean;
  readonly gstRegistrationType: 'REGULAR' | 'COMPOSITION' | 'ISD' | 'SEZ';
  readonly gstin: string;
  readonly gstr1Periodicity: 'MONTHLY' | 'QUARTERLY';
  readonly gstEffectiveFrom: string;
  readonly eInvoiceApplicable?: boolean;
  readonly eWayBillApplicable?: boolean;
  readonly eWayBillThresholdLimit?: string;
  readonly tdsEnabled: boolean;
  readonly tcsEnabled?: boolean;
  readonly vatEnabled?: boolean;
  readonly exciseEnabled?: boolean;
  readonly serviceTaxEnabled?: boolean;
  readonly payrollEnabled?: boolean;
  readonly payrollStatutoryEnabled?: boolean;
  readonly multipleAddressesEnabled?: boolean;
  readonly markModifiedVouchers?: boolean;
  readonly mcaEditLogEnforced: boolean;
}

export interface BankingBrsF12Config {
  readonly includeReconciled: boolean;
  readonly showRemarks: boolean;
  readonly showFavouringName: boolean;
  readonly defaultDateToleranceDays: number;
  readonly autoStageProbableMatches: boolean;
}

export const DEFAULT_BANKING_BRS_F12_CONFIG: BankingBrsF12Config = {
  includeReconciled: false,
  showRemarks: true,
  showFavouringName: true,
  defaultDateToleranceDays: 5,
  autoStageProbableMatches: true,
};

export interface CompanyF12Config {
  readonly useCrDrInsteadOfToBy: boolean;
  readonly provideReferenceNoAndDate: boolean;
  readonly provideDispatchOrderExportDetails: boolean;
  readonly warnOnNegativeCash: boolean;
  readonly warnOnNegativeStock: boolean;
  readonly preallocateBills: boolean;
  readonly showBillWiseList: boolean;
  readonly showBillFinalBalances: boolean;
  readonly useSingleEntryForPaymentReceiptContra: boolean;
  readonly showLedgerCurrentBalance: boolean;
  readonly showBalancesAsOnVoucherDate: boolean;
  readonly provideLineNarration: boolean;
  readonly provideCommonNarration: boolean;
  readonly consolidateStockItemsWithSameRate: boolean;
  readonly allowGstRateOverride: boolean;
  readonly provideAliases: boolean;
  readonly billWiseForNonTradingAccounts: boolean;
  readonly provideCreditLimits: boolean;
  readonly provideLedgerAddresses: boolean;
  readonly provideLedgerBankDetails: boolean;
  readonly providePartNumbers: boolean;
  readonly provideAlternateUnits: boolean;
  readonly provideStandardRates: boolean;
  readonly showOpeningBalances: boolean;
  readonly showTransactions: boolean;
  readonly showNettTransactionsOnly: boolean;
  readonly showClosingBalances: boolean;
  readonly showPercentages: boolean;
  readonly reportFormat: string;
  readonly scaleFactor: string;
  readonly sortingMethod: string;
  readonly bankingBrs?: BankingBrsF12Config;
}

export const DEFAULT_COMPANY_F12_CONFIG: CompanyF12Config = {
  useCrDrInsteadOfToBy: true,
  provideReferenceNoAndDate: true,
  provideDispatchOrderExportDetails: true,
  warnOnNegativeCash: true,
  warnOnNegativeStock: true,
  preallocateBills: true,
  showBillWiseList: true,
  showBillFinalBalances: true,
  useSingleEntryForPaymentReceiptContra: true,
  showLedgerCurrentBalance: true,
  showBalancesAsOnVoucherDate: true,
  provideLineNarration: false,
  provideCommonNarration: true,
  consolidateStockItemsWithSameRate: false,
  allowGstRateOverride: true,
  provideAliases: true,
  billWiseForNonTradingAccounts: false,
  provideCreditLimits: true,
  provideLedgerAddresses: true,
  provideLedgerBankDetails: true,
  providePartNumbers: true,
  provideAlternateUnits: true,
  provideStandardRates: true,
  showOpeningBalances: false,
  showTransactions: false,
  showNettTransactionsOnly: false,
  showClosingBalances: true,
  showPercentages: false,
  reportFormat: 'CONDENSED',
  scaleFactor: 'DEFAULT',
  sortingMethod: 'DEFAULT',
  bankingBrs: DEFAULT_BANKING_BRS_F12_CONFIG,
};

export const DEFAULT_F12_CONFIG = DEFAULT_COMPANY_F12_CONFIG;

export function normalizeCompanyFeatures(
  raw?: Partial<CompanyFeaturesConfig> | null,
): CompanyFeaturesConfig {
  const maintainAccounts = raw?.maintainAccounts ?? true;
  const maintainInventory = raw?.maintainInventory ?? true;
  const batchesEnabled = raw?.batchesEnabled ?? true;
  const costCentresEnabled = raw?.costCentresEnabled ?? false;
  const payrollEnabled = raw?.payrollEnabled ?? false;
  return {
    maintainAccounts,
    billWiseEnabled: maintainAccounts ? (raw?.billWiseEnabled ?? true) : false,
    costCentresEnabled,
    interestCalculationEnabled: raw?.interestCalculationEnabled ?? false,
    maintainInventory,
    inventoryIntegrated:
      maintainAccounts && maintainInventory ? (raw?.inventoryIntegrated ?? true) : false,
    multiplePriceLevelsEnabled: raw?.multiplePriceLevelsEnabled ?? false,
    batchesEnabled,
    expiryDateForBatchesEnabled: batchesEnabled
      ? (raw?.expiryDateForBatchesEnabled ?? true)
      : false,
    jobOrderProcessingEnabled: raw?.jobOrderProcessingEnabled ?? false,
    costTrackingEnabled: raw?.costTrackingEnabled ?? false,
    jobCostingEnabled: costCentresEnabled ? (raw?.jobCostingEnabled ?? false) : false,
    useDiscountColumnInInvoices: raw?.useDiscountColumnInInvoices ?? true,
    useSeparateActualAndBilledQty: raw?.useSeparateActualAndBilledQty ?? true,
    gstEnabled: raw?.gstEnabled ?? true,
    multiGstinEnabled: raw?.multiGstinEnabled ?? false,
    gstRegistrationType: raw?.gstRegistrationType ?? 'REGULAR',
    gstin: raw?.gstin ?? '',
    gstr1Periodicity: raw?.gstr1Periodicity ?? 'MONTHLY',
    gstEffectiveFrom: raw?.gstEffectiveFrom ?? '2025-04-01',
    eInvoiceApplicable: raw?.eInvoiceApplicable ?? false,
    eWayBillApplicable: raw?.eWayBillApplicable ?? true,
    eWayBillThresholdLimit: raw?.eWayBillThresholdLimit ?? '50000.00',
    tdsEnabled: raw?.tdsEnabled ?? true,
    tcsEnabled: raw?.tcsEnabled ?? false,
    vatEnabled: raw?.vatEnabled ?? false,
    exciseEnabled: raw?.exciseEnabled ?? false,
    serviceTaxEnabled: raw?.serviceTaxEnabled ?? false,
    payrollEnabled,
    payrollStatutoryEnabled: payrollEnabled ? (raw?.payrollStatutoryEnabled ?? false) : false,
    multipleAddressesEnabled: raw?.multipleAddressesEnabled ?? false,
    markModifiedVouchers: raw?.markModifiedVouchers ?? false,
    mcaEditLogEnforced: raw?.mcaEditLogEnforced ?? true,
  };
}

export interface CompanySummary {
  readonly id: string;
  readonly code: string;
  readonly legalName: string;
  readonly mailingName: string;
  readonly addressLines?: string;
  readonly countryCode: string;
  readonly stateCode: string;
  readonly stateName?: string;
  readonly pinCode: string;
  readonly pincode?: string;
  readonly telephone?: string | null;
  readonly email?: string | null;
  readonly website?: string | null;
  readonly panMasked?: string | null;
  readonly pan?: string | null;
  readonly tan?: string | null;
  readonly cin?: string | null;
  readonly baseCurrencyCode: string;
  readonly currencySymbol: string;
  readonly currencyScale: number;
  readonly financialYearFrom: string;
  readonly booksBeginningFrom: string;
  readonly lastEntryDate: string | null;
  readonly versionNo: number;
  readonly tcsEnabled?: boolean;
  readonly payrollEnabled?: boolean;
  readonly features: CompanyFeaturesConfig;
}

export interface FiscalPeriodSummary {
  readonly id: string;
  readonly fiscalYearId: string;
  readonly periodNo?: number;
  readonly code?: string;
  readonly periodCode: string;
  readonly name?: string;
  readonly startDate: string;
  readonly endDate: string;
  readonly state: FiscalPeriodState;
  readonly lockedReason?: string | null;
  readonly versionNo?: number;
}

export interface FiscalYearSummary {
  readonly id: string;
  readonly fiscalYearId: string;
  readonly code: string;
  readonly periodCode: string;
  readonly displayLabel: string;
  readonly startDate: string;
  readonly endDate: string;
  readonly closed: boolean;
  readonly state: string;
  readonly versionNo: number;
  readonly periods: readonly FiscalPeriodSummary[];
}

export interface CreateFiscalYearPayload {
  readonly code: string;
  readonly displayLabel: string;
  readonly startDate: string;
  readonly endDate: string;
}

export interface CreateOrUpdateCompanyPayload {
  readonly code: string;
  readonly legalName: string;
  readonly mailingName: string;
  readonly addressLines?: string;
  readonly countryCode: string;
  readonly stateCode: string;
  readonly stateName?: string;
  readonly pinCode: string;
  readonly telephone?: string | null;
  readonly email?: string | null;
  readonly website?: string | null;
  readonly pan?: string | null;
  readonly tan?: string | null;
  readonly cin?: string | null;
  readonly baseCurrencyCode: string;
  readonly currencySymbol: string;
  readonly currencyScale: number;
  readonly financialYearFrom: string;
  readonly booksBeginningFrom: string;
  readonly versionNo?: number;
  readonly tcsEnabled?: boolean;
  readonly payrollEnabled?: boolean;
  readonly features: CompanyFeaturesConfig;
}

function normalizeCompanySummary(c: CompanySummary): CompanySummary {
  const normalizedFeatures = normalizeCompanyFeatures({
    ...c.features,
    ...(c.tcsEnabled !== undefined && c.features?.tcsEnabled === undefined
      ? { tcsEnabled: c.tcsEnabled }
      : {}),
    ...(c.payrollEnabled !== undefined && c.features?.payrollEnabled === undefined
      ? { payrollEnabled: c.payrollEnabled }
      : {}),
  });
  return {
    ...c,
    addressLines: c.addressLines ?? '',
    stateName: c.stateName ?? '',
    pinCode: c.pinCode ?? c.pincode ?? '',
    pincode: c.pincode ?? c.pinCode ?? '',
    telephone: c.telephone ?? null,
    email: c.email ?? null,
    website: c.website ?? null,
    panMasked: c.panMasked ?? c.pan ?? null,
    pan: c.pan ?? c.panMasked ?? null,
    tan: c.tan ?? null,
    cin: c.cin ?? null,
    tcsEnabled: c.tcsEnabled ?? Boolean(normalizedFeatures.tcsEnabled),
    payrollEnabled: c.payrollEnabled ?? Boolean(normalizedFeatures.payrollEnabled),
    features: normalizedFeatures,
  };
}

const SESSION_ACTIVE_COMPANY_KEY = 'mc.activeCompanyId';
const SESSION_PERIOD_PREFIX = 'mc.period.';
const SESSION_WORKDATE_PREFIX = 'mc.workDate.';
const SESSION_F12_PREFIX = 'mc.f12Config.';

function isBrowserStorageAvailable(): boolean {
  if (typeof sessionStorage === 'undefined') {
    return false;
  }
  if (typeof navigator !== 'undefined' && /jsdom/i.test(navigator.userAgent)) {
    return false;
  }
  return true;
}

function readSessionValue(key: string): string | null {
  try {
    return isBrowserStorageAvailable() ? sessionStorage.getItem(key) : null;
  } catch {
    return null;
  }
}

function writeSessionValue(key: string, value: string): void {
  try {
    if (isBrowserStorageAvailable()) {
      sessionStorage.setItem(key, value);
    }
  } catch {
    // Ignore storage quota or restricted context errors
  }
}

function removeSessionValue(key: string): void {
  try {
    if (typeof sessionStorage !== 'undefined') {
      sessionStorage.removeItem(key);
    }
  } catch {
    // Ignore restricted context errors
  }
}

function parseVersionFromEtag(etag: string | null | undefined): number | null {
  if (!etag) {
    return null;
  }
  const match = /^(?:W\/)?"?v?(\d+)"?$/i.exec(etag.trim());
  if (!match) {
    return null;
  }
  const parsed = Number.parseInt(match[1], 10);
  return Number.isInteger(parsed) && parsed > 0 ? parsed : null;
}

function clearCompanySessionStorage(): void {
  try {
    if (typeof sessionStorage === 'undefined') {
      return;
    }
    const keysToRemove: string[] = [];
    for (let i = 0; i < sessionStorage.length; i += 1) {
      const k = sessionStorage.key(i);
      if (
        k &&
        (k === SESSION_ACTIVE_COMPANY_KEY ||
          k.startsWith(SESSION_PERIOD_PREFIX) ||
          k.startsWith(SESSION_WORKDATE_PREFIX) ||
          k.startsWith(SESSION_F12_PREFIX))
      ) {
        keysToRemove.push(k);
      }
    }
    for (const k of keysToRemove) {
      sessionStorage.removeItem(k);
    }
  } catch {
    // Ignore storage access errors
  }
}

@Injectable({ providedIn: 'root' })
export class CompanyContextStore {
  private readonly http = inject(HttpClient);
  private readonly runtimeConfig = inject(RuntimeConfigService);
  private readonly problemFeedback = inject(ProblemFeedbackStore);

  private readonly systemStatusSignal = signal<InstallationSecurityState>('ACTIVE');
  private readonly statusLoadedSignal = signal<boolean>(false);
  private readonly companiesLoadedSignal = signal<boolean>(false);
  private readonly fenceEpochSignal = signal<number>(1);
  private readonly quarantineReasonSignal = signal<string | null>(null);

  private readonly authorizedCompaniesSignal = signal<readonly CompanySummary[]>([]);
  private readonly openCompanyIdsSignal = signal<readonly string[]>([]);
  private readonly activeCompanyIdSignal = signal<string | null>(
    readSessionValue(SESSION_ACTIVE_COMPANY_KEY),
  );
  private readonly periodsSignal = signal<readonly FiscalPeriodSummary[]>([]);
  private readonly fiscalYearsSignal = signal<readonly FiscalYearSummary[]>([]);

  private readonly periodFromSignal = signal<string>('2025-04-01');
  private readonly periodToSignal = signal<string>('2026-03-31');
  private readonly workingDateSignal = signal<string>('2025-04-01');
  private readonly hasUnsavedDraftSignal = signal<boolean>(false);
  private readonly f12ConfigSignal = signal<CompanyF12Config>(DEFAULT_COMPANY_F12_CONFIG);
  private readonly f12EtagSignal = signal<string | null>(null);

  readonly systemStatus = this.systemStatusSignal.asReadonly();
  readonly statusLoaded = this.statusLoadedSignal.asReadonly();
  readonly companiesLoaded = this.companiesLoadedSignal.asReadonly();
  readonly fenceEpoch = this.fenceEpochSignal.asReadonly();
  readonly quarantineReason = computed<string | null>(
    () => this.quarantineReasonSignal() ?? this.problemFeedback.quarantineReason(),
  );

  readonly authorizedCompanies = this.authorizedCompaniesSignal.asReadonly();
  readonly openCompanyIds = this.openCompanyIdsSignal.asReadonly();
  readonly openCompanies = computed<readonly CompanySummary[]>(() => {
    const openIds = new Set(this.openCompanyIdsSignal());
    return this.authorizedCompaniesSignal().filter((c) => openIds.has(c.id));
  });
  readonly activeCompanyId = this.activeCompanyIdSignal.asReadonly();
  readonly periods = this.periodsSignal.asReadonly();
  readonly fiscalYears = this.fiscalYearsSignal.asReadonly();
  readonly periodFrom = this.periodFromSignal.asReadonly();
  readonly periodTo = this.periodToSignal.asReadonly();
  readonly workingDate = this.workingDateSignal.asReadonly();
  readonly hasUnsavedDraft = this.hasUnsavedDraftSignal.asReadonly();
  readonly f12Config = this.f12ConfigSignal.asReadonly();
  readonly f12Etag = this.f12EtagSignal.asReadonly();

  readonly activeCompany = computed<CompanySummary | null>(() => {
    const id = this.activeCompanyIdSignal();
    if (!id) {
      return null;
    }
    return this.openCompanies().find((c) => c.id === id) ?? null;
  });

  readonly currencyScale = computed<number>(() => this.activeCompany()?.currencyScale ?? 2);
  readonly currencySymbol = computed<string>(() => this.activeCompany()?.currencySymbol ?? '\u20B9');

  readonly isInventoryEnabled = computed<boolean>(
    () => this.activeCompany()?.features.maintainInventory !== false,
  );
  readonly isBillWiseEnabled = computed<boolean>(
    () =>
      this.activeCompany()?.features.billWiseEnabled !== false &&
      this.activeCompany()?.features.maintainAccounts !== false,
  );
  readonly isCostCentresEnabled = computed<boolean>(() =>
    Boolean(this.activeCompany()?.features.costCentresEnabled),
  );
  readonly isGstEnabled = computed<boolean>(
    () => this.activeCompany()?.features.gstEnabled !== false,
  );
  readonly isTdsEnabled = computed<boolean>(
    () => this.activeCompany()?.features.tdsEnabled !== false,
  );
  readonly isTcsEnabled = computed<boolean>(() =>
    Boolean(this.activeCompany()?.features.tcsEnabled),
  );
  readonly isPayrollEnabled = computed<boolean>(() =>
    Boolean(this.activeCompany()?.features.payrollEnabled),
  );
  readonly isPriceLevelsEnabled = computed<boolean>(() =>
    Boolean(this.activeCompany()?.features.multiplePriceLevelsEnabled),
  );
  readonly isBatchesEnabled = computed<boolean>(
    () => this.activeCompany()?.features.batchesEnabled !== false,
  );
  readonly isDiscountColEnabled = computed<boolean>(
    () => this.activeCompany()?.features.useDiscountColumnInInvoices !== false,
  );
  readonly isActualBilledQtySplit = computed<boolean>(
    () => this.activeCompany()?.features.useSeparateActualAndBilledQty !== false,
  );

  readonly quarantined = computed<boolean>(
    () =>
      this.systemStatusSignal() === 'QUARANTINED' || this.problemFeedback.quarantineDetected(),
  );

  setSystemStatus(state: InstallationSecurityState, reason: string | null = null): void {
    this.systemStatusSignal.set(state);
    this.quarantineReasonSignal.set(reason);
    this.statusLoadedSignal.set(true);
    if (state === 'QUARANTINED') {
      this.problemFeedback.quarantineDetected.set(true);
      if (reason) {
        this.problemFeedback.quarantineReason.set(reason);
      }
    } else {
      this.problemFeedback.clearQuarantine();
    }
  }

  setQuarantined(quarantined: boolean, reason: string | null = null): void {
    this.setSystemStatus(quarantined ? 'QUARANTINED' : 'ACTIVE', quarantined ? reason : null);
  }

  setHasUnsavedDraft(dirty: boolean): void {
    this.hasUnsavedDraftSignal.set(dirty);
  }

  setWorkingDate(isoDate: string): void {
    if (/^\d{4}-\d{2}-\d{2}$/.test(isoDate)) {
      this.workingDateSignal.set(isoDate);
      const activeId = this.activeCompany()?.id;
      if (activeId) {
        writeSessionValue(SESSION_WORKDATE_PREFIX + activeId, isoDate);
      }
    }
  }

  setPeriodRange(fromDate: string, toDate: string): void {
    if (fromDate > toDate) {
      throw new Error('Period "From" date must be on or before "To" date.');
    }
    this.periodFromSignal.set(fromDate);
    this.periodToSignal.set(toDate);
    const activeId = this.activeCompany()?.id;
    if (activeId) {
      writeSessionValue(SESSION_PERIOD_PREFIX + activeId, `${fromDate}..${toDate}`);
    }
  }

  /**
   * GAP-W1-WEB-001: Completely resets tenant company state & sessionStorage pointers on sign-out
   * or principal switch so a subsequent user can never inherit a prior user's company context.
   */
  resetForLogout(): void {
    this.authorizedCompaniesSignal.set([]);
    this.openCompanyIdsSignal.set([]);
    this.activeCompanyIdSignal.set(null);
    this.companiesLoadedSignal.set(false);
    this.periodsSignal.set([]);
    this.fiscalYearsSignal.set([]);
    this.periodFromSignal.set('2025-04-01');
    this.periodToSignal.set('2026-03-31');
    this.workingDateSignal.set('2025-04-01');
    this.hasUnsavedDraftSignal.set(false);
    this.f12ConfigSignal.set(DEFAULT_COMPANY_F12_CONFIG);
    this.f12EtagSignal.set(null);
    clearCompanySessionStorage();
  }

  isCompanyOpen(companyId: string): boolean {
    return this.openCompanyIdsSignal().includes(companyId);
  }

  setCompanies(companies: readonly CompanySummary[], selectId?: string | null): void {
    const normalized = companies.map((c) => normalizeCompanySummary(c));
    this.authorizedCompaniesSignal.set(normalized);
    this.companiesLoadedSignal.set(true);

    if (normalized.length === 0 || selectId === null) {
      this.openCompanyIdsSignal.set([]);
      this.activeCompanyIdSignal.set(null);
      this.f12ConfigSignal.set(DEFAULT_COMPANY_F12_CONFIG);
      this.f12EtagSignal.set(null);
      removeSessionValue(SESSION_ACTIVE_COMPANY_KEY);
      return;
    }

    if (typeof selectId === 'string') {
      const targetExists = normalized.some((c) => c.id === selectId);
      this.openCompanyIdsSignal.set(normalized.map((c) => c.id));
      if (targetExists) {
        this.selectActiveCompany(selectId, true);
      } else {
        this.activeCompanyIdSignal.set(null);
        removeSessionValue(SESSION_ACTIVE_COMPANY_KEY);
      }
      return;
    }

    // No explicit selectId: restore remembered active company if still authorized; otherwise stay on
    // startup Select Company (`company.initial`) per WF-SHL-004 / GAP-W1-WEB-007.
    const rememberedId = this.activeCompanyIdSignal() ?? readSessionValue(SESSION_ACTIVE_COMPANY_KEY);
    if (rememberedId && normalized.some((c) => c.id === rememberedId)) {
      this.openCompanyIdsSignal.set(normalized.map((c) => c.id));
      this.selectActiveCompany(rememberedId, true);
    } else {
      this.openCompanyIdsSignal.set([]);
      this.activeCompanyIdSignal.set(null);
      removeSessionValue(SESSION_ACTIVE_COMPANY_KEY);
    }
  }

  /**
   * UX-002: Switching company must never silently redirect an unsaved transaction into another company.
   * Re-opens a previously shut company automatically if it exists in `authorizedCompanies`.
   */
  selectActiveCompany(
    companyId: string,
    forceDiscardDraft = false,
    options?: { readonly hydrateRemote?: boolean },
  ): boolean {
    if (
      this.hasUnsavedDraftSignal() &&
      !forceDiscardDraft &&
      this.activeCompanyIdSignal() !== null &&
      this.activeCompanyIdSignal() !== companyId
    ) {
      return false;
    }

    const found = this.authorizedCompaniesSignal().find((c) => c.id === companyId);
    if (!found) {
      return false;
    }

    if (!this.openCompanyIdsSignal().includes(found.id)) {
      this.openCompanyIdsSignal.set([...this.openCompanyIdsSignal(), found.id]);
    }

    this.activeCompanyIdSignal.set(found.id);
    writeSessionValue(SESSION_ACTIVE_COMPANY_KEY, found.id);
    const fyStart = found.financialYearFrom || '2025-04-01';
    const startYear = Number.parseInt(fyStart.slice(0, 4), 10);
    const fyEnd = Number.isNaN(startYear) ? '2026-03-31' : `${startYear + 1}-03-31`;

    const savedPeriod = readSessionValue(SESSION_PERIOD_PREFIX + found.id);
    const savedParts = savedPeriod ? savedPeriod.split('..') : [];
    if (
      savedParts.length === 2 &&
      /^\d{4}-\d{2}-\d{2}$/.test(savedParts[0]) &&
      /^\d{4}-\d{2}-\d{2}$/.test(savedParts[1]) &&
      savedParts[0] <= savedParts[1]
    ) {
      this.periodFromSignal.set(savedParts[0]);
      this.periodToSignal.set(savedParts[1]);
    } else {
      this.periodFromSignal.set(fyStart);
      this.periodToSignal.set(fyEnd);
    }

    const savedWorkDate = readSessionValue(SESSION_WORKDATE_PREFIX + found.id);
    if (savedWorkDate && /^\d{4}-\d{2}-\d{2}$/.test(savedWorkDate)) {
      this.workingDateSignal.set(savedWorkDate);
    } else {
      this.workingDateSignal.set(found.lastEntryDate ?? fyStart);
    }

    const savedF12 = readSessionValue(SESSION_F12_PREFIX + found.id);
    if (savedF12) {
      try {
        const parsed = JSON.parse(savedF12) as Partial<CompanyF12Config>;
        this.f12ConfigSignal.set({ ...DEFAULT_COMPANY_F12_CONFIG, ...parsed });
      } catch {
        this.f12ConfigSignal.set(DEFAULT_COMPANY_F12_CONFIG);
      }
    } else {
      this.f12ConfigSignal.set(DEFAULT_COMPANY_F12_CONFIG);
    }
    this.f12EtagSignal.set(null);

    if (forceDiscardDraft) {
      this.hasUnsavedDraftSignal.set(false);
    }

    // GAP-W1-WEB-012: Hydrate authoritative server F12 configuration (and ETag) on company selection.
    const shouldHydrate =
      options?.hydrateRemote === true ||
      (options?.hydrateRemote !== false && isBrowserStorageAvailable());
    if (shouldHydrate) {
      void this.loadF12Config(found.id);
    }
    return true;
  }

  /**
   * GAP-W1-WEB-005: Closes company from the open-session list ONLY (retaining it in
   * `authorizedCompanies` so Select Company can re-open it without a page reload) and clears
   * `sessionStorage['mc.activeCompanyId']` when no open company remains.
   */
  shutCompany(companyId: string): void {
    const remainingIds = this.openCompanyIdsSignal().filter((id) => id !== companyId);
    this.openCompanyIdsSignal.set(remainingIds);
    if (this.activeCompanyIdSignal() === companyId) {
      const remainingOpen = this.openCompanies();
      if (remainingOpen.length > 0) {
        this.selectActiveCompany(remainingOpen[0].id, true);
      } else {
        this.activeCompanyIdSignal.set(null);
        this.f12ConfigSignal.set(DEFAULT_COMPANY_F12_CONFIG);
        this.f12EtagSignal.set(null);
        this.periodsSignal.set([]);
        this.fiscalYearsSignal.set([]);
        removeSessionValue(SESSION_ACTIVE_COMPANY_KEY);
      }
    }
  }

  async fetchSystemStatus(): Promise<SystemStatusResponse> {
    try {
      const status = await firstValueFrom(
        this.http.get<SystemStatusResponse>(this.runtimeConfig.url('/system/status'), {
          withCredentials: true,
        }),
      );
      this.systemStatusSignal.set(status.securityState);
      this.fenceEpochSignal.set(status.fenceEpoch ?? 1);
      this.quarantineReasonSignal.set(status.quarantineReason ?? null);
      this.statusLoadedSignal.set(true);
      return status;
    } catch {
      this.statusLoadedSignal.set(true);
      return {
        securityState: this.systemStatusSignal(),
        fenceEpoch: this.fenceEpochSignal(),
        version: this.runtimeConfig.config().releaseVersion,
      };
    }
  }

  async loadCompanies(): Promise<readonly CompanySummary[]> {
    try {
      const companies = await firstValueFrom(
        this.http.get<readonly CompanySummary[]>(this.runtimeConfig.url('/companies'), {
          withCredentials: true,
        }),
      );
      this.setCompanies(companies);
      return this.authorizedCompaniesSignal();
    } catch {
      return this.authorizedCompaniesSignal();
    } finally {
      this.companiesLoadedSignal.set(true);
    }
  }

  async createCompany(payload: CreateOrUpdateCompanyPayload): Promise<CompanySummary> {
    const created = await firstValueFrom(
      this.http.post<CompanySummary>(this.runtimeConfig.url('/companies'), payload, {
        withCredentials: true,
      }),
    );
    const normalizedCreated = normalizeCompanySummary(created);
    const updated = [...this.authorizedCompaniesSignal(), normalizedCreated];
    this.authorizedCompaniesSignal.set(updated);
    this.companiesLoadedSignal.set(true);
    if (!this.openCompanyIdsSignal().includes(normalizedCreated.id)) {
      this.openCompanyIdsSignal.set([...this.openCompanyIdsSignal(), normalizedCreated.id]);
    }
    this.selectActiveCompany(normalizedCreated.id, true);
    return normalizedCreated;
  }

  private syncCompanyVersionFromEtag(
    companyId: string,
    etag: string | null | undefined,
    fallbackIncrement = false,
  ): void {
    const parsedVersion = parseVersionFromEtag(etag);
    const existing = this.authorizedCompaniesSignal().find((c) => c.id === companyId);
    if (!existing) {
      return;
    }
    const nextVersionNo = parsedVersion ?? (fallbackIncrement ? existing.versionNo + 1 : null);
    if (nextVersionNo === null || nextVersionNo === existing.versionNo) {
      return;
    }
    this.authorizedCompaniesSignal.set(
      this.authorizedCompaniesSignal().map((c) =>
        c.id === companyId ? { ...c, versionNo: nextVersionNo } : c,
      ),
    );
  }

  async updateCompany(
    companyId: string,
    payload: CreateOrUpdateCompanyPayload,
  ): Promise<CompanySummary> {
    const existing = this.authorizedCompaniesSignal().find((c) => c.id === companyId);
    const versionNo = payload.versionNo ?? existing?.versionNo;
    const headers: Record<string, string> =
      versionNo !== undefined ? { 'If-Match': `"v${versionNo}"` } : {};
    const body: CreateOrUpdateCompanyPayload =
      versionNo !== undefined ? { ...payload, versionNo } : payload;

    const response: HttpResponse<CompanySummary> = await firstValueFrom(
      this.http.put<CompanySummary>(
        this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}`),
        body,
        { headers, observe: 'response', withCredentials: true },
      ),
    );
    const updatedCompany = response.body;
    if (!updatedCompany) {
      throw new Error('Company update returned an empty response.');
    }
    const responseEtag = response.headers?.get('ETag')?.trim() ?? '';
    const parsedEtagVersion = parseVersionFromEtag(responseEtag);
    const normalizedBase = normalizeCompanySummary(updatedCompany);
    const normalizedUpdated: CompanySummary =
      parsedEtagVersion !== null && parsedEtagVersion > normalizedBase.versionNo
        ? { ...normalizedBase, versionNo: parsedEtagVersion }
        : normalizedBase;
    const updatedList = this.authorizedCompaniesSignal().map((c) =>
      c.id === companyId ? normalizedUpdated : c,
    );
    this.authorizedCompaniesSignal.set(updatedList);
    if (companyId === this.activeCompanyIdSignal()) {
      const nextEtag =
        responseEtag.length > 0 ? responseEtag : `"v${normalizedUpdated.versionNo}"`;
      this.f12EtagSignal.set(nextEtag);
    }
    return normalizedUpdated;
  }

  async loadF12Config(companyId?: string): Promise<CompanyF12Config> {
    const cid = companyId ?? this.activeCompany()?.id;
    if (!cid) {
      return this.f12ConfigSignal();
    }
    try {
      const response: HttpResponse<Partial<CompanyF12Config>> = await firstValueFrom(
        this.http.get<Partial<CompanyF12Config>>(
          this.runtimeConfig.url(`/companies/${encodeURIComponent(cid)}/f12-config`),
          { observe: 'response', withCredentials: true },
        ),
      );
      const etag = response.headers?.get('ETag')?.trim() ?? '';
      const merged: CompanyF12Config = {
        ...DEFAULT_COMPANY_F12_CONFIG,
        ...(response.body ?? {}),
      };
      if (etag.length > 0) {
        this.syncCompanyVersionFromEtag(cid, etag, false);
      }
      if (this.activeCompanyIdSignal() === cid || !companyId) {
        if (etag.length > 0) {
          this.f12EtagSignal.set(etag);
        }
        this.f12ConfigSignal.set(merged);
      }
      writeSessionValue(SESSION_F12_PREFIX + cid, JSON.stringify(merged));
      return merged;
    } catch {
      return this.f12ConfigSignal();
    }
  }

  async updateF12Config(
    patch: Partial<CompanyF12Config>,
    options?: { readonly forceHttp?: boolean },
  ): Promise<CompanyF12Config> {
    const previous = this.f12ConfigSignal();
    const merged: CompanyF12Config = { ...previous, ...patch };
    this.f12ConfigSignal.set(merged);
    const activeCompany = this.activeCompany();
    const cid = activeCompany?.id;
    if (cid) {
      writeSessionValue(SESSION_F12_PREFIX + cid, JSON.stringify(merged));
      if (options?.forceHttp || isBrowserStorageAvailable()) {
        const etag =
          this.f12EtagSignal() ??
          (activeCompany?.versionNo !== undefined ? `"v${activeCompany.versionNo}"` : null);
        const headers: Record<string, string> = etag ? { 'If-Match': etag } : {};
        try {
          const response: HttpResponse<Partial<CompanyF12Config>> = await firstValueFrom(
            this.http.put<Partial<CompanyF12Config>>(
              this.runtimeConfig.url(`/companies/${encodeURIComponent(cid)}/f12-config`),
              merged,
              { headers, observe: 'response', withCredentials: true },
            ),
          );
          const nextEtag = response.headers?.get('ETag')?.trim() ?? '';
          this.syncCompanyVersionFromEtag(cid, nextEtag, true);
          if (nextEtag.length > 0) {
            this.f12EtagSignal.set(nextEtag);
          } else {
            const refreshedCompany = this.authorizedCompaniesSignal().find((c) => c.id === cid);
            if (refreshedCompany) {
              this.f12EtagSignal.set(`"v${refreshedCompany.versionNo}"`);
            }
          }
          const synced: CompanyF12Config = {
            ...DEFAULT_COMPANY_F12_CONFIG,
            ...merged,
            ...(response.body ?? {}),
          };
          this.f12ConfigSignal.set(synced);
          writeSessionValue(SESSION_F12_PREFIX + cid, JSON.stringify(synced));
          return synced;
        } catch (err: unknown) {
          this.f12ConfigSignal.set(previous);
          writeSessionValue(SESSION_F12_PREFIX + cid, JSON.stringify(previous));
          throw err;
        }
      }
    }
    return merged;
  }

  async patchFeatureToggle(
    patch: Partial<CompanyFeaturesConfig>,
    options?: { readonly forceHttp?: boolean },
  ): Promise<CompanySummary | null> {
    const active = this.activeCompany();
    if (!active) {
      return null;
    }
    const mergedFeatures = normalizeCompanyFeatures({
      ...active.features,
      ...patch,
      mcaEditLogEnforced: active.features.mcaEditLogEnforced
        ? true
        : (patch.mcaEditLogEnforced ?? active.features.mcaEditLogEnforced),
    });
    const previousCompanies = this.authorizedCompaniesSignal();
    const optimistic: CompanySummary = {
      ...active,
      tcsEnabled: Boolean(mergedFeatures.tcsEnabled),
      payrollEnabled: Boolean(mergedFeatures.payrollEnabled),
      features: mergedFeatures,
    };
    this.authorizedCompaniesSignal.set(
      previousCompanies.map((c) => (c.id === active.id ? optimistic : c)),
    );

    if (options?.forceHttp || isBrowserStorageAvailable()) {
      try {
        return await this.updateCompany(active.id, {
          code: active.code,
          legalName: active.legalName,
          mailingName: active.mailingName,
          addressLines: active.addressLines,
          countryCode: active.countryCode,
          stateCode: active.stateCode,
          stateName: active.stateName,
          pinCode: active.pinCode,
          telephone: active.telephone,
          email: active.email,
          website: active.website,
          tan: active.tan ?? null,
          cin: active.cin,
          baseCurrencyCode: active.baseCurrencyCode,
          currencySymbol: active.currencySymbol,
          currencyScale: active.currencyScale,
          financialYearFrom: active.financialYearFrom,
          booksBeginningFrom: active.booksBeginningFrom,
          versionNo: active.versionNo,
          tcsEnabled: Boolean(mergedFeatures.tcsEnabled),
          payrollEnabled: Boolean(mergedFeatures.payrollEnabled),
          features: mergedFeatures,
        });
      } catch (err: unknown) {
        this.authorizedCompaniesSignal.set(previousCompanies);
        throw err;
      }
    }
    return optimistic;
  }

  async enableCompanyFeature(
    featureKey: keyof CompanyFeaturesConfig,
  ): Promise<CompanySummary | null> {
    const patch: Record<string, unknown> = { [featureKey]: true };
    if (
      featureKey === 'multiplePriceLevelsEnabled' ||
      featureKey === 'batchesEnabled' ||
      featureKey === 'expiryDateForBatchesEnabled' ||
      featureKey === 'jobOrderProcessingEnabled' ||
      featureKey === 'costTrackingEnabled' ||
      featureKey === 'useDiscountColumnInInvoices' ||
      featureKey === 'useSeparateActualAndBilledQty'
    ) {
      patch['maintainInventory'] = true;
    }
    if (featureKey === 'expiryDateForBatchesEnabled') {
      patch['batchesEnabled'] = true;
    }
    if (featureKey === 'jobCostingEnabled') {
      patch['costCentresEnabled'] = true;
    }
    if (featureKey === 'payrollStatutoryEnabled') {
      patch['payrollEnabled'] = true;
    }
    if (featureKey === 'billWiseEnabled' || featureKey === 'costCentresEnabled' || featureKey === 'interestCalculationEnabled') {
      patch['maintainAccounts'] = true;
    }
    return this.patchFeatureToggle(patch as Partial<CompanyFeaturesConfig>);
  }

  async loadFiscalPeriods(companyId: string): Promise<readonly FiscalPeriodSummary[]> {
    try {
      const list = await firstValueFrom(
        this.http.get<readonly FiscalPeriodSummary[]>(
          this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}/periods`),
          { withCredentials: true },
        ),
      );
      this.periodsSignal.set(list);
      return list;
    } catch {
      return this.periodsSignal();
    }
  }

  async loadFiscalYears(companyId: string): Promise<readonly FiscalYearSummary[]> {
    const list = await firstValueFrom(
      this.http.get<readonly FiscalYearSummary[]>(
        this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}/fiscal-years`),
        { withCredentials: true },
      ),
    );
    this.fiscalYearsSignal.set(list);
    return list;
  }

  async createFiscalYear(
    companyId: string,
    payload: CreateFiscalYearPayload,
  ): Promise<FiscalYearSummary> {
    const created = await firstValueFrom(
      this.http.post<FiscalYearSummary>(
        this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}/fiscal-years`),
        payload,
        { withCredentials: true },
      ),
    );
    this.fiscalYearsSignal.set([...this.fiscalYearsSignal(), created]);
    await this.loadFiscalPeriods(companyId);
    return created;
  }

  async lockFiscalYear(
    companyId: string,
    fyId: string,
    closed: boolean,
    reason: string,
    versionNoOverride?: number,
  ): Promise<FiscalYearSummary> {
    const existing = this.fiscalYearsSignal().find((fy) => fy.id === fyId || fy.fiscalYearId === fyId);
    const versionNo = versionNoOverride ?? existing?.versionNo;
    const headers: Record<string, string> =
      versionNo !== undefined ? { 'If-Match': `"v${versionNo}"` } : {};

    const updated = await firstValueFrom(
      this.http.post<FiscalYearSummary>(
        this.runtimeConfig.url(
          `/companies/${encodeURIComponent(companyId)}/fiscal-years/${encodeURIComponent(fyId)}/lock`,
        ),
        {
          closed,
          state: closed ? 'CLOSED' : 'OPEN',
          reason: reason.trim(),
        },
        { headers, withCredentials: true },
      ),
    );
    const current = this.fiscalYearsSignal();
    const existsInList = current.some((fy) => fy.id === updated.id);
    this.fiscalYearsSignal.set(
      existsInList
        ? current.map((fy) => (fy.id === updated.id ? updated : fy))
        : [...current, updated],
    );
    if (Array.isArray(updated.periods) && updated.periods.length > 0) {
      const updatedPeriodMap = new Map(updated.periods.map((p) => [p.id, p]));
      const mergedPeriods = this.periodsSignal().map((p) => updatedPeriodMap.get(p.id) ?? p);
      this.periodsSignal.set(mergedPeriods.length > 0 ? mergedPeriods : updated.periods);
    }
    return updated;
  }

  async changePeriodState(
    companyId: string,
    periodId: string,
    state: FiscalPeriodState,
    reason?: string,
    versionNoOverride?: number,
  ): Promise<FiscalPeriodSummary> {
    const existing = this.periodsSignal().find((p) => p.id === periodId);
    const versionNo = versionNoOverride ?? existing?.versionNo;
    const headers: Record<string, string> =
      versionNo !== undefined ? { 'If-Match': `"v${versionNo}"` } : {};

    const updated = await firstValueFrom(
      this.http.patch<FiscalPeriodSummary>(
        this.runtimeConfig.url(
          `/companies/${encodeURIComponent(companyId)}/periods/${encodeURIComponent(periodId)}`,
        ),
        { state, reason: reason?.trim() || `Period transitioned to ${state}` },
        { headers, withCredentials: true },
      ),
    );
    this.periodsSignal.set(
      this.periodsSignal().map((p) => (p.id === periodId ? updated : p)),
    );
    return updated;
  }
}
