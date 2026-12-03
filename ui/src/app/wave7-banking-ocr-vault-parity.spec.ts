import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { ActivatedRoute, convertToParamMap, provideRouter, Router } from '@angular/router';
import { BehaviorSubject, map } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { APP_ROUTES } from './app.routes';
import { AuthenticatedPrincipal, AuthStore, SystemRole } from './core/auth/auth.store';
import {
  DEFAULT_ERP_SHORTCUT_COMMANDS,
  ShortcutCommandRegistry,
  WAVE7_ADMITTED_KEYBOARD_COMMANDS,
  WAVE7_ADMITTED_KEYBOARD_CONTEXTS,
} from './core/keyboard/shortcut-command.registry';
import { BankingBrsWorkbenchComponent } from './features/banking/banking-brs-workbench.component';
import { BankingChequePrintComponent } from './features/banking/banking-cheque-print.component';
import { BankingDepositSlipsComponent } from './features/banking/banking-deposit-slips.component';
import { BankingPostDatedSummaryComponent } from './features/banking/banking-post-dated-summary.component';
import {
  BrsAllocationRowDto,
  BrsPotentialMatchItemDto,
  BrsSummaryDto,
  CashDepositSlipDto,
  ChequeRegisterEntryDto,
  computeCashDenominationTotal,
  computeCashDenominationVariance,
  OcrStagedDocumentDto,
  PostDatedVoucherRowDto,
} from './features/banking/banking.models';
import { BrsCreateVoucherModalComponent } from './features/banking/brs-create-voucher-modal.component';
import { GovernmentIntegrationsComponent } from './features/companies/government-integrations.component';
import { LedgerTypeaheadItem } from './features/masters/masters.models';
import { BillWisePopoverComponent } from './features/vouchers/bill-wise-popover.component';
import {
  GOTO_DESTINATIONS,
  GoToPaletteComponent,
} from './shared/components/go-to-palette/go-to-palette.component';
import { ErpShellComponent } from './shell/erp-shell.component';
import { GATEWAY_MENU_ITEMS } from './shell/gateway.component';
import { CompanyContextStore } from './state/company-context.store';

const COMPANY_UUID = '11111111-1111-4111-8111-111111111111';
const BANK_HDFC_UUID = '22222222-2222-4222-8222-222222222222';
const BANK_ICICI_UUID = '33333333-3333-4333-8333-333333333333';
const PARTY_A_UUID = '44444444-4444-4444-8444-444444444444';
const PARTY_B_UUID = '55555555-5555-4555-8555-555555555555';

const HDFC_LEDGER: LedgerTypeaheadItem = {
  id: BANK_HDFC_UUID,
  name: 'HDFC Bank Current A/c',
  aliasCode: 'HDFC-01',
  groupId: 'grp-bank',
  groupName: 'Bank Accounts',
  gstin: null,
  stateCode: '33',
  maintainBalancesBillByBill: false,
  costCentresApplicable: false,
  taxType: 'NONE',
  dutyHead: null,
};

const ICICI_LEDGER: LedgerTypeaheadItem = {
  id: BANK_ICICI_UUID,
  name: 'ICICI Bank Current A/c',
  aliasCode: 'ICICI-01',
  groupId: 'grp-bank',
  groupName: 'Bank Accounts',
  gstin: null,
  stateCode: '33',
  maintainBalancesBillByBill: false,
  costCentresApplicable: false,
  taxType: 'NONE',
  dutyHead: null,
};

async function flushTicks(): Promise<void> {
  await Promise.resolve();
  await new Promise((r) => setTimeout(r, 0));
  await Promise.resolve();
}

function seedCompany(store: CompanyContextStore): void {
  store.setCompanies([
    {
      id: COMPANY_UUID,
      code: 'MCW7',
      legalName: 'MoneyCraft Wave 7 Trading Pvt Ltd',
      mailingName: 'MoneyCraft Wave 7 Trading Pvt Ltd',
      addressLines: '10 Anna Salai, Chennai',
      countryCode: 'IN',
      stateCode: '33',
      stateName: 'Tamil Nadu',
      pinCode: '600002',
      tan: 'CHEN77777A',
      baseCurrencyCode: 'INR',
      currencySymbol: '\u20B9',
      currencyScale: 2,
      financialYearFrom: '2025-04-01',
      booksBeginningFrom: '2025-04-01',
      lastEntryDate: null,
      versionNo: 1,
      features: {
        maintainAccounts: true,
        billWiseEnabled: true,
        costCentresEnabled: true,
        maintainInventory: true,
        inventoryIntegrated: true,
        gstEnabled: true,
        multiGstinEnabled: true,
        gstRegistrationType: 'REGULAR',
        gstr1Periodicity: 'MONTHLY',
        gstEffectiveFrom: '2025-04-01',
        gstin: '33AABCM1234F1Z4',
        tdsEnabled: true,
        tcsEnabled: true,
        payrollEnabled: true,
        mcaEditLogEnforced: true,
      },
    },
  ]);
  store.selectActiveCompany(COMPANY_UUID, true);
}

function makePrincipal(
  superAdmin: boolean,
  systemRoles: readonly SystemRole[] = [],
): AuthenticatedPrincipal {
  return {
    principalId: superAdmin ? 'usr-sa-1' : 'usr-acct-1',
    username: superAdmin ? 'superadmin' : 'accountant',
    displayName: superAdmin ? 'Installation Super Admin' : 'Senior Accountant',
    systemRoles,
    companyGrants: [
      {
        grantId: 'grant-1',
        companyId: COMPANY_UUID,
        roleCode: 'COMPANY_ADMIN',
        voucherTypeAllowlist: [],
        backdatedDaysLimit: null,
        exportPermitted: true,
      },
    ],
    passkeyEnrolled: false,
    superAdmin,
    csrfToken: 'csrf-w7-token',
  };
}

describe('Wave 7 Angular 22 Banking, Auto-BRS, Cheques, PDC, OCR Staging & SUPER_ADMIN Vault Parity (W7-WEB-001..010)', () => {
  beforeEach(() => {
    TestBed.resetTestingModule();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('W7-WEB-001: wires 7 Banking routes, Gateway N cascade, Alt+G Go To destinations, and reactive ?view= deep-links', async () => {
    const appRoute = APP_ROUTES.find((r) => r.path === 'app');
    const bankingRoute = appRoute?.children?.find((r) => r.path === 'banking');
    const bankingChildPaths = (bankingRoute?.children ?? []).map((c) => c.path);
    expect(bankingChildPaths).toEqual(
      expect.arrayContaining([
        'brs',
        'cheque-books',
        'cheque-printing',
        'deposit-slips',
        'post-dated-summary',
        'ocr-queue',
        'payroll',
      ]),
    );

    const gatewayBanking = GATEWAY_MENU_ITEMS.find((m) => m.key === 'N');
    expect(gatewayBanking).toBeDefined();
    const childKeys = (gatewayBanking?.children ?? []).map((c) => c.key);
    expect(childKeys).toEqual(expect.arrayContaining(['B', 'C', 'D', 'P', 'O', 'Y']));
    expect(gatewayBanking?.children?.find((c) => c.key === 'P')?.route).toBe(
      '/app/banking/post-dated-summary',
    );
    const chequeNode = gatewayBanking?.children?.find((c) => c.key === 'C');
    expect((chequeNode?.children ?? []).map((c) => c.key)).toEqual(['R', 'P', 'B']);

    // Verify D -> V has zero Vault exposure
    const displayMore = GATEWAY_MENU_ITEMS.find((m) => m.key === 'D');
    const analysisNode = displayMore?.children?.find((c) => c.key === 'V');
    expect(
      (analysisNode?.children ?? []).some((c) => c.route?.includes('government-integrations')),
    ).toBe(false);

    // Verify Go To includes all Wave 7 banking destinations + superAdminOnly Vault
    const gotoIds = GOTO_DESTINATIONS.map((d) => d.id);
    expect(gotoIds).toEqual(
      expect.arrayContaining([
        'reg-banking-brs-summary',
        'reg-cheque-register',
        'reg-cheque-printing',
        'reg-deposit-slips',
        'reg-post-dated-summary',
        'adm-gov-vault',
      ]),
    );
    expect(GOTO_DESTINATIONS.find((d) => d.id === 'adm-gov-vault')?.superAdminOnly).toBe(true);

    // Reactive ?view= routing on BankingBrsWorkbenchComponent
    const qpSubject = new BehaviorSubject<Record<string, string>>({ view: 'register' });
    TestBed.configureTestingModule({
      imports: [BankingBrsWorkbenchComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: {
              data: { bankingTab: 'CHEQUE_BOOKS' },
              queryParamMap: convertToParamMap({ view: 'register' }),
            },
            queryParamMap: qpSubject.asObservable().pipe(map((p) => convertToParamMap(p))),
          },
        },
      ],
    });
    const httpMock = TestBed.inject(HttpTestingController);
    seedCompany(TestBed.inject(CompanyContextStore));

    const fixture = TestBed.createComponent(BankingBrsWorkbenchComponent);
    fixture.detectChanges();
    await flushTicks();

    const comp = fixture.componentInstance;
    expect(comp.activeTab()).toBe('CHEQUE_BOOKS');
    expect(comp.chequeSubView()).toBe('REGISTER');

    for (const r of httpMock.match(() => true)) {
      if (r.request.url.includes('/cheques/register')) {
        r.flush({
          bankLedgerId: null,
          bankLedgerName: null,
          buckets: {
            availableCount: 0,
            unreconciledCount: 0,
            reconciledCount: 0,
            blankCount: 0,
            cancelledCount: 0,
            postDatedCount: 0,
            outOfRangeCount: 0,
            totalInRangeLeaves: 0,
            unreconciledAmount: '0.00',
            reconciledAmount: '0.00',
            postDatedAmount: '0.00',
            outOfRangeAmount: '0.00',
          },
          chequeBooks: [],
          entries: [],
        });
      } else {
        r.flush([]);
      }
    }
    await flushTicks();

    qpSubject.next({ view: 'deposit-slips' });
    await flushTicks();
    expect(comp.activeTab()).toBe('DEPOSIT_SLIPS');

    qpSubject.next({ view: 'post-dated' });
    await flushTicks();
    expect(comp.activeTab()).toBe('POST_DATED');

    qpSubject.next({ view: 'cheque-printing' });
    await flushTicks();
    expect(comp.activeTab()).toBe('CHEQUE_PRINTING');

    qpSubject.next({ view: 'ocr-staging', action: 'stage' });
    await flushTicks();
    expect(comp.activeTab()).toBe('OCR_QUEUE');
    expect(comp.stageNewOcrDocModal()).toBe(true);
    comp.stageNewOcrDocModal.set(false);

    for (const r of httpMock.match(() => true)) {
      r.flush([]);
    }
  });

  it('W7-WEB-002: executes Auto-BRS All-Banks Summary, Excel import dedup/mismatch badges, F12 Configure, manual reconcile footer refresh + Clear Bank Date, 4-bucket Potential Matches Accept/Reject/Unmatch, & BRS PDF', async () => {
    TestBed.configureTestingModule({
      imports: [BankingBrsWorkbenchComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const httpMock = TestBed.inject(HttpTestingController);
    seedCompany(TestBed.inject(CompanyContextStore));

    const fixture = TestBed.createComponent(BankingBrsWorkbenchComponent);
    fixture.componentRef.setInput('initialTab', 'BRS');
    fixture.componentRef.setInput('initialBankLedgerId', BANK_HDFC_UUID);
    fixture.detectChanges();

    const allocRow: BrsAllocationRowDto = {
      bankAllocationId: 'alloc-101',
      voucherId: 'j-101',
      voucherNumber: 'PMT/001',
      voucherTypeName: 'Payment',
      voucherDate: '2025-04-10',
      transactionType: 'CHEQUE',
      instrumentNo: '000042',
      instrumentDate: '2025-04-10',
      partyOrNarration: 'Kaveri Suppliers',
      side: 'CR',
      amount: '10000.00',
      debitAmount: '0.00',
      creditAmount: '10000.00',
      bankersDate: null,
      reconciled: false,
      favouringName: 'Kaveri Suppliers',
      bankName: 'HDFC Bank',
      remarks: 'March invoice',
      transferModeRef: 'CHQ',
    };
    const baseBrs: BrsSummaryDto = {
      bankLedgerId: BANK_HDFC_UUID,
      bankLedgerName: 'HDFC Bank Current A/c',
      asOfDate: '2026-03-31',
      balanceAsPerCompanyBooks: '150000.00',
      amountsNotReflectedInBankDr: '25000.00',
      amountsNotReflectedInBankCr: '10000.00',
      balanceAsPerBankComputed: '135000.00',
      statementClosingBalance: '150000.00',
      differenceAmount: '15000.00',
      unreconciledAllocations: [allocRow],
      reconciledAllocations: [],
      allocations: [allocRow],
      unmatchedStatementLines: [],
      matches: [],
    };

    const initBrsReq = httpMock.expectOne(
      (r) =>
        r.method === 'GET' &&
        r.url.includes(`/companies/${COMPANY_UUID}/banking/brs`) &&
        r.params.get('bankLedgerId') === BANK_HDFC_UUID,
    );
    initBrsReq.flush(baseBrs);
    await flushTicks();
    fixture.detectChanges();

    const comp = fixture.componentInstance;

    // 1. All-Banks Summary
    const allBanksPromise = comp.toggleAllBanksSummary();
    const summaryReq = httpMock.expectOne(
      (r) => r.method === 'GET' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/brs/summary`),
    );
    summaryReq.flush([
      {
        bankLedgerId: BANK_HDFC_UUID,
        bankLedgerName: 'HDFC Bank Current A/c',
        groupName: 'Bank Accounts',
        bankIfscCode: 'HDFC0000001',
        bankName: 'HDFC Bank',
        bankBranch: 'Anna Salai',
        asOfDate: '2026-03-31',
        balanceAsPerCompanyBooks: '150000.00',
        amountsNotReflectedInBankDr: '25000.00',
        amountsNotReflectedInBankCr: '10000.00',
        balanceAsPerBankComputed: '135000.00',
        statementClosingBalance: '150000.00',
        differenceAmount: '15000.00',
        unreconciledBookCount: 1,
        unmatchedStatementLineCount: 2,
        suggestedMatchCount: 1,
        reconciledCount: 0,
      },
    ]);
    await allBanksPromise;
    fixture.detectChanges();
    expect(comp.allBanksOverview().length).toBe(1);
    expect(fixture.nativeElement.querySelector('[data-testid="brs-all-banks-table"]')).not.toBeNull();
    comp.showAllBanksSummary.set(false);

    // 2. Excel Import with base64Content + duplicateDetected & runningBalanceMismatchCount
    comp.openImportModal();
    fixture.detectChanges();
    expect(TestBed.inject(ShortcutCommandRegistry).topModalContextId()).toBe('banking.statementImport');
    comp.stmtFormat = 'EXCEL';
    comp.stmtFileName = 'hdfc-april.xlsx';
    comp.stmtBase64Content = 'UEsDBBQAAAAI';
    const importPromise = comp.submitStatementImport();
    const impReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/statements/import`),
    );
    expect(impReq.request.headers.get('Idempotency-Key')).toBeTruthy();
    expect(impReq.request.body).toEqual(
      expect.objectContaining({
        bankLedgerId: BANK_HDFC_UUID,
        sourceFormat: 'EXCEL',
        base64Content: 'UEsDBBQAAAAI',
      }),
    );
    impReq.flush({
      statementImportId: 'imp-xlsx-1',
      bankLedgerId: BANK_HDFC_UUID,
      sourceFormat: 'EXCEL',
      fileName: 'hdfc-april.xlsx',
      importedLinesCount: 4,
      fileSha256Hex: 'abc123def456',
      duplicateDetected: true,
      existingImportId: 'imp-xlsx-0',
      runningBalanceMismatchCount: 1,
    });
    await flushTicks();
    httpMock.expectOne((r) => r.method === 'GET' && r.url.includes('/banking/brs')).flush(baseBrs);
    await importPromise;
    fixture.detectChanges();
    expect(comp.lastImportResult()?.duplicateDetected).toBe(true);
    expect(comp.lastImportResult()?.runningBalanceMismatchCount).toBe(1);
    expect(fixture.nativeElement.querySelector('[data-testid="brs-duplicate-import-badge"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="brs-running-bal-mismatch-badge"]')).not.toBeNull();

    // 3. F12 Configure BRS -> includeReconciled=true
    comp.openBrsConfigureModal();
    fixture.detectChanges();
    expect(TestBed.inject(ShortcutCommandRegistry).topModalContextId()).toBe('banking.brsConfigure');
    comp.cfgIncludeReconciled = true;
    const f12Promise = comp.applyBrsConfiguration();
    await flushTicks();
    const f12Req = httpMock.expectOne(
      (r) =>
        r.method === 'GET' &&
        r.url.includes(`/companies/${COMPANY_UUID}/banking/brs`) &&
        r.params.get('includeReconciled') === 'true',
    );
    f12Req.flush(baseBrs);
    await f12Promise;

    // 4. Manual Reconcile updates footer immediately & Clear Bank Date sends clearBankDate: true
    comp.setBankersDate('alloc-101', '2025-04-12');
    const recPromise = comp.manualReconcile(allocRow);
    const recReq = httpMock.expectOne(
      (r) => r.method === 'PUT' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/brs/reconcile`),
    );
    expect(recReq.request.body).toEqual({
      bankAllocationId: 'alloc-101',
      bankersDate: '2025-04-12',
      statementLineId: null,
    });
    const reconciledBrs: BrsSummaryDto = {
      ...baseBrs,
      balanceAsPerBankComputed: '150000.00',
      differenceAmount: '0.00',
      unreconciledAllocations: [],
      reconciledAllocations: [{ ...allocRow, bankersDate: '2025-04-12', reconciled: true }],
      allocations: [{ ...allocRow, bankersDate: '2025-04-12', reconciled: true }],
    };
    recReq.flush(reconciledBrs);
    await recPromise;
    expect(comp.brsSummary()?.balanceAsPerBankComputed).toBe('150000.00');
    expect(comp.brsSummary()?.differenceAmount).toBe('0.00');

    const clearPromise = comp.clearBankersDate({ ...allocRow, bankersDate: '2025-04-12', reconciled: true });
    const clearReq = httpMock.expectOne(
      (r) => r.method === 'PUT' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/brs/reconcile`),
    );
    expect(clearReq.request.body).toEqual(
      expect.objectContaining({
        bankAllocationId: 'alloc-101',
        bankersDate: null,
        clearBankDate: true,
      }),
    );
    clearReq.flush(baseBrs);
    await clearPromise;
    expect(comp.brsSummary()?.balanceAsPerBankComputed).toBe('135000.00');

    // 5. 4-Bucket Potential Matches: Accept, Reject, Unmatch
    const pmPromise = comp.loadPotentialMatches();
    const pmReq = httpMock.expectOne(
      (r) => r.method === 'GET' && r.url.includes(`/companies/${COMPANY_UUID}/banking/brs/potential-matches`),
    );
    const sampleExact: BrsPotentialMatchItemDto = {
      matchId: 'm-exact-1',
      bankAllocationId: 'alloc-101',
      statementLineId: 'sl-1',
      voucherId: 'j-101',
      voucherNumber: 'PMT/001',
      voucherTypeName: 'Payment',
      voucherDate: '2025-04-10',
      statementTxnDate: '2025-04-11',
      bankersDate: '2025-04-11',
      dayDelta: 1,
      bookInstrumentNo: '000042',
      statementInstrumentNo: '000042',
      utrReference: 'UTR000042',
      partyOrNarration: 'Kaveri Suppliers',
      statementDescription: 'CHQ 000042',
      side: 'CR',
      amount: '10000.00',
      matchMethod: 'EXACT_INSTRUMENT',
      matchState: 'CONFIRMED',
      confidenceScore: '100.00',
      rejectedReason: null,
    };
    const sampleProbable: BrsPotentialMatchItemDto = {
      ...sampleExact,
      matchId: 'm-prob-1',
      matchMethod: 'PROBABLE_AMOUNT_DATE',
      matchState: 'SUGGESTED',
      confidenceScore: '82.50',
    };
    const emptyPm = {
      bankLedgerId: BANK_HDFC_UUID,
      bankLedgerName: 'HDFC Bank Current A/c',
      asOfDate: '2026-03-31',
      exactCount: 0,
      exactTotalAmount: '0.00',
      exactMatches: [],
      probableCount: 0,
      probableTotalAmount: '0.00',
      probableMatches: [],
      unmatchedBankCount: 0,
      unmatchedBankWithdrawalTotal: '0.00',
      unmatchedBankDepositTotal: '0.00',
      unmatchedInBank: [],
      unmatchedBooksCount: 0,
      unmatchedBooksDrTotal: '0.00',
      unmatchedBooksCrTotal: '0.00',
      unmatchedInBooks: [],
    };
    pmReq.flush({
      ...emptyPm,
      exactCount: 1,
      exactTotalAmount: '10000.00',
      exactMatches: [sampleExact],
      probableCount: 1,
      probableTotalAmount: '10000.00',
      probableMatches: [sampleProbable],
    });
    await pmPromise;
    expect(comp.potentialMatches()?.probableMatches.length).toBe(1);

    // Accept Probable Match
    const acceptPromise = comp.acceptProbableMatch(sampleProbable);
    httpMock
      .expectOne((r) => r.method === 'POST' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/brs/matches/m-prob-1/accept`))
      .flush(reconciledBrs);
    await flushTicks();
    httpMock.expectOne((r) => r.url.includes('/brs/potential-matches')).flush(emptyPm);
    await acceptPromise;

    // Reject Probable Match
    const rejectPromise = comp.rejectProbableMatch(sampleProbable);
    const rejReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/brs/matches/m-prob-1/reject`),
    );
    expect(rejReq.request.body).toEqual({ reason: expect.any(String) });
    rejReq.flush(baseBrs);
    await flushTicks();
    httpMock.expectOne((r) => r.url.includes('/brs/potential-matches')).flush(emptyPm);
    await rejectPromise;

    // Unmatch Confirmed Pair
    const unmatchPromise = comp.unmatchBrsPair(sampleExact);
    httpMock
      .expectOne((r) => r.method === 'DELETE' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/brs/matches/m-exact-1`))
      .flush(baseBrs);
    await flushTicks();
    httpMock.expectOne((r) => r.url.includes('/brs/potential-matches')).flush(emptyPm);
    await unmatchPromise;

    // 6. BRS PDF uses valid UUID bankLedgerId
    const pdfPromise = comp.printBrsPdf();
    const pdfReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.endsWith(`/companies/${COMPANY_UUID}/reports/brs/pdf`),
    );
    expect(pdfReq.request.body).toEqual(expect.objectContaining({ bankLedgerId: BANK_HDFC_UUID }));
    pdfReq.flush(new Blob(['%PDF-1.4'], { type: 'application/pdf' }));
    await pdfPromise;
  });

  it('W7-WEB-003: creates a consolidated multi-entry bank voucher from 2 selected unmatched statement lines with bill-wise allocations and ExactDecimal check', async () => {
    TestBed.configureTestingModule({
      imports: [BrsCreateVoucherModalComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const httpMock = TestBed.inject(HttpTestingController);
    seedCompany(TestBed.inject(CompanyContextStore));

    const fixture = TestBed.createComponent(BrsCreateVoucherModalComponent);
    fixture.componentRef.setInput('isOpen', true);
    fixture.componentRef.setInput('companyId', COMPANY_UUID);
    fixture.componentRef.setInput('bankLedgerId', BANK_HDFC_UUID);
    fixture.componentRef.setInput('selectedLines', [
      {
        id: 'sl-a',
        lineNo: 1,
        valueDate: '2025-04-14',
        instrumentNo: 'UTR-1001',
        utrReference: 'UTR-1001',
        description: 'NEFT FROM CUSTOMER A',
        debitAmount: '0.00',
        creditAmount: '15000.00',
        withdrawalAmount: '0.00',
        depositAmount: '15000.00',
        runningBalance: '215000.00',
        matchStatus: 'UNMATCHED',
      },
      {
        id: 'sl-b',
        lineNo: 2,
        valueDate: '2025-04-14',
        instrumentNo: 'UTR-1002',
        utrReference: 'UTR-1002',
        description: 'NEFT FROM CUSTOMER B',
        debitAmount: '0.00',
        creditAmount: '10000.00',
        withdrawalAmount: '0.00',
        depositAmount: '10000.00',
        runningBalance: '225000.00',
        matchStatus: 'UNMATCHED',
      },
    ]);
    fixture.detectChanges();
    httpMock
      .expectOne((r) => r.url.includes(`/companies/${COMPANY_UUID}/ledgers/typeahead`))
      .flush([
        { ...HDFC_LEDGER, id: PARTY_A_UUID, name: 'Alpha Traders', groupName: 'Sundry Debtors' },
        { ...HDFC_LEDGER, id: PARTY_B_UUID, name: 'Beta Distributors', groupName: 'Sundry Debtors' },
      ]);
    await flushTicks();

    const comp = fixture.componentInstance;
    expect(TestBed.inject(ShortcutCommandRegistry).topModalContextId()).toBe('banking.brsCreateVoucher');
    expect(comp.consolidatedBankSummary().totalWire).toBe('25000.00');
    expect(comp.voucherTypeName).toBe('Receipt');

    comp.onRowLedgerChange(0, PARTY_A_UUID);
    comp.onRowAmountChange(0, '15000.00');
    comp.addAllocationRow();
    comp.onRowLedgerChange(1, PARTY_B_UUID);
    comp.onRowAmountChange(1, '10000.00');
    comp.onBillWiseCommitted(0, [
      {
        allocationType: 'AGST_REF',
        billName: 'INV-2025-001',
        side: 'CR',
        amount: '15000.00',
      },
    ]);

    expect(comp.allocationSummary().allocatedWire).toBe('25000.00');
    expect(comp.allocationSummary().isBalanced).toBe(true);

    let emittedVoucherNo = '';
    comp.voucherCreated.subscribe((res) => {
      emittedVoucherNo = res.voucherNumber;
    });

    const postPromise = comp.submitVoucher();
    const postReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/brs/create-voucher`),
    );
    expect(postReq.request.headers.get('Idempotency-Key')).toBeTruthy();
    expect(postReq.request.body).toEqual(
      expect.objectContaining({
        bankLedgerId: BANK_HDFC_UUID,
        statementLineIds: ['sl-a', 'sl-b'],
        voucherTypeName: 'Receipt',
        allocations: [
          expect.objectContaining({
            ledgerId: PARTY_A_UUID,
            amount: '15000.00',
            billAllocations: [
              expect.objectContaining({
                allocationType: 'AGST_REF',
                billName: 'INV-2025-001',
                side: 'CR',
                amount: '15000.00',
              }),
            ],
          }),
          expect.objectContaining({
            ledgerId: PARTY_B_UUID,
            amount: '10000.00',
          }),
        ],
      }),
    );
    postReq.flush({
      voucherId: 'vch-brs-1',
      voucherNumber: 'RCT/0099',
      voucherTypeName: 'Receipt',
      voucherDate: '2025-04-14',
      stampedBankersDate: '2025-04-14',
      consolidatedAmount: '25000.00',
      reconciledLineCount: 2,
      status: 'POSTED',
      brsSummary: null,
    });
    await postPromise;
    expect(emittedVoucherNo).toBe('RCT/0099');
  });

  it('W7-WEB-004: enforces bank-ledger dropdown on Cheque Book creation, 7-Bucket Cheque Register + Cancel modal, and CTS-2010 Cheque Print Config + PDF', async () => {
    TestBed.configureTestingModule({
      imports: [BankingBrsWorkbenchComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const httpMock = TestBed.inject(HttpTestingController);
    seedCompany(TestBed.inject(CompanyContextStore));

    const fixture = TestBed.createComponent(BankingBrsWorkbenchComponent);
    fixture.componentRef.setInput('initialTab', 'CHEQUE_BOOKS');
    fixture.componentRef.setInput('initialBankLedgerId', BANK_HDFC_UUID);
    fixture.detectChanges();

    httpMock
      .expectOne((r) => r.method === 'GET' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/cheque-books`))
      .flush([]);
    await flushTicks();

    const comp = fixture.componentInstance;
    comp.bankLedgers.set([HDFC_LEDGER]);
    fixture.detectChanges();

    const selectEl = fixture.nativeElement.querySelector('[data-testid="cb-bank-select"]') as HTMLSelectElement | null;
    expect(selectEl).not.toBeNull();
    expect(selectEl?.tagName).toBe('SELECT');

    comp.cbBankLedgerId = BANK_HDFC_UUID;
    comp.cbBookName = 'HDFC Main Series 2025';
    comp.cbFromLeaf = '000001';
    comp.cbToLeaf = '000050';
    expect(comp.computedChequeBookLeafCount()).toBe(50);

    const createBookPromise = comp.createChequeBook();
    const cbPost = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/cheque-books`),
    );
    expect(cbPost.request.body).toEqual(
      expect.objectContaining({
        bankLedgerId: BANK_HDFC_UUID,
        bookName: 'HDFC Main Series 2025',
        fromLeafNo: '000001',
        toLeafNo: '000050',
      }),
    );
    cbPost.flush({
      id: 'cb-1',
      bankLedgerId: BANK_HDFC_UUID,
      bookName: 'HDFC Main Series 2025',
      fromLeafNo: '000001',
      toLeafNo: '000050',
      totalLeaves: 50,
      availableLeaves: 50,
    });
    await createBookPromise;
    expect(comp.chequeBooks().length).toBe(1);

    // 7-Bucket Cheque Register
    comp.setChequeSubView('REGISTER');
    const regReq = httpMock.expectOne(
      (r) => r.method === 'GET' && r.url.includes(`/companies/${COMPANY_UUID}/banking/cheques/register`),
    );
    const leafEntry: ChequeRegisterEntryDto = {
      leafId: 'leaf-42',
      chequeBookId: 'cb-1',
      bookName: 'HDFC Main Series 2025',
      bankLedgerId: BANK_HDFC_UUID,
      bankLedgerName: 'HDFC Bank Current A/c',
      chequeNumber: '000042',
      leafSeq: 42,
      registerBucket: 'AVAILABLE',
      leafStatus: 'AVAILABLE',
      journalId: null,
      voucherNumber: null,
      voucherDate: null,
      payeeName: null,
      chequeDate: null,
      bankersDate: null,
      amount: null,
      printedAt: null,
      cancelReason: null,
      cancelledAt: null,
      remarks: null,
      versionNo: 1,
    };
    regReq.flush({
      bankLedgerId: BANK_HDFC_UUID,
      bankLedgerName: 'HDFC Bank Current A/c',
      buckets: {
        availableCount: 44,
        unreconciledCount: 1,
        reconciledCount: 1,
        blankCount: 1,
        cancelledCount: 1,
        postDatedCount: 1,
        outOfRangeCount: 1,
        totalInRangeLeaves: 50,
        unreconciledAmount: '5000.00',
        reconciledAmount: '12000.00',
        postDatedAmount: '7500.00',
        outOfRangeAmount: '1000.00',
      },
      chequeBooks: [],
      entries: [leafEntry],
    });
    await flushTicks();
    fixture.detectChanges();

    for (const bucket of ['AVAILABLE', 'UNRECONCILED', 'RECONCILED', 'BLANK', 'CANCELLED', 'POST_DATED', 'OUT_OF_RANGE']) {
      expect(fixture.nativeElement.querySelector(`[data-testid="chq-bucket-${bucket}"]`)).not.toBeNull();
    }

    // Mark Cancelled via banking.chequeStatus modal
    comp.openChequeStatusModal(leafEntry, 'CANCELLED');
    fixture.detectChanges();
    expect(TestBed.inject(ShortcutCommandRegistry).topModalContextId()).toBe('banking.chequeStatus');
    comp.chequeStatusReason = 'Printer jam damaged leaf';
    const statusPromise = comp.confirmChequeStatusUpdate();
    const statusPut = httpMock.expectOne(
      (r) => r.method === 'PUT' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/cheques/leaves/leaf-42/status`),
    );
    expect(statusPut.request.body).toEqual({ status: 'CANCELLED', reason: 'Printer jam damaged leaf' });
    statusPut.flush({ id: 'leaf-42', chequeBookId: 'cb-1', leafNumber: '000042', status: 'CANCELLED' });
    await flushTicks();
    httpMock.expectOne((r) => r.url.includes('/cheques/register')).flush(comp.chequeRegister());
    await statusPromise;

    // Part B: CTS-2010 Cheque Printing Component
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      imports: [BankingChequePrintComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const httpMock2 = TestBed.inject(HttpTestingController);
    seedCompany(TestBed.inject(CompanyContextStore));
    const printFixture = TestBed.createComponent(BankingChequePrintComponent);
    printFixture.componentRef.setInput('initialBankLedgerId', BANK_HDFC_UUID);
    printFixture.componentRef.setInput('bankLedgers', [HDFC_LEDGER]);
    printFixture.detectChanges();

    const presetCfg = {
      templateCode: 'HDFC_CTS_2010',
      widthMm: '203.00',
      heightMm: '93.00',
      crossAccountPayee: true,
      crossText: 'A/C PAYEE ONLY',
      printCompanyName: true,
      signatoryLabel: 'Authorised Signatory',
      payeeXMm: '24.00',
      payeeYMm: '26.00',
      dateXMm: '154.00',
      dateYMm: '11.00',
      dateBoxSpacingMm: '5.50',
      amountWordsXMm: '30.00',
      amountWordsYMm: '36.00',
      amountWordsLine2YMm: '44.00',
      amountFiguresXMm: '156.00',
      amountFiguresYMm: '40.00',
      fontSizePt: '10.00',
    };
    httpMock2
      .expectOne((r) => r.method === 'GET' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/cheques/print-config/presets`))
      .flush([presetCfg]);
    httpMock2
      .expectOne((r) => r.method === 'GET' && r.url.includes(`/companies/${COMPANY_UUID}/banking/cheques/pending-print`))
      .flush([
        {
          journalId: 'j-p1',
          leafId: 'leaf-43',
          bankLedgerId: BANK_HDFC_UUID,
          bankLedgerName: 'HDFC Bank Current A/c',
          voucherNumber: 'PMT/005',
          voucherDate: '2025-04-15',
          chequeNumber: '000043',
          chequeDate: '2025-04-15',
          payeeName: 'Kaveri Industrial Supplies',
          amount: '25000.00',
          amountInWords: 'Rupees Twenty Five Thousand Only',
          printed: false,
          printedAt: null,
          postDated: false,
          reconciliationStatus: 'UNRECONCILED',
        },
      ]);
    await flushTicks();
    httpMock2
      .expectOne((r) => r.method === 'GET' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/cheques/print-config/${BANK_HDFC_UUID}`))
      .flush(presetCfg);
    await flushTicks();
    printFixture.detectChanges();

    const pComp = printFixture.componentInstance;
    expect(printFixture.nativeElement.querySelector('[data-testid="chq-ac-payee-crossing"]')?.textContent).toContain(
      'A/C PAYEE ONLY',
    );

    // Open F12 Cheque Print Config modal & verify contextId
    pComp.openConfigModal();
    expect(TestBed.inject(ShortcutCommandRegistry).topModalContextId()).toBe('banking.chequePrintConfig');
    const saveCfgPromise = pComp.savePrintConfig();
    httpMock2
      .expectOne((r) => r.method === 'PUT' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/cheques/print-config/${BANK_HDFC_UUID}`))
      .flush(presetCfg);
    await saveCfgPromise;

    // Print Cheque PDF
    const printPdfPromise = pComp.printSelectedCheques();
    const chqPdfReq = httpMock2.expectOne(
      (r) => r.method === 'POST' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/cheques/print-pdf`),
    );
    expect(chqPdfReq.request.body).toEqual(
      expect.objectContaining({
        bankLedgerId: BANK_HDFC_UUID,
        journalIds: ['j-p1'],
        stampPrinted: true,
        omitDate: false,
      }),
    );
    chqPdfReq.flush(new Blob(['%PDF-1.4'], { type: 'application/pdf' }));
    await flushTicks();
    httpMock2.expectOne((r) => r.url.includes('/cheques/pending-print')).flush([]);
    await printPdfPromise;
  });

  it('W7-WEB-005: computes Cash Denomination subtotals & variance with exact ExactDecimal bigint math and persists Deposit Slips + PDFs', async () => {
    const exactCounts = {
      denom2000: 0,
      denom500: 20,
      denom200: 10,
      denom100: 8,
      denom50: 1,
      denom20: 1,
      denom10: 0,
      denom5: 0,
      denom2: 0,
      denom1: 0,
      coinsAmount: '0.00',
    };
    expect(computeCashDenominationTotal(exactCounts)).toBe('12870.00');
    const exactEval = computeCashDenominationVariance('12870.00', exactCounts);
    expect(exactEval.varianceAmount).toBe('0.00');
    expect(exactEval.isReconciled).toBe(true);
    const mismatchEval = computeCashDenominationVariance('12870.01', exactCounts);
    expect(mismatchEval.varianceAmount).toBe('0.01');
    expect(mismatchEval.isReconciled).toBe(false);

    TestBed.configureTestingModule({
      imports: [BankingDepositSlipsComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const httpMock = TestBed.inject(HttpTestingController);
    seedCompany(TestBed.inject(CompanyContextStore));
    const fixture = TestBed.createComponent(BankingDepositSlipsComponent);
    fixture.componentRef.setInput('initialBankLedgerId', BANK_HDFC_UUID);
    fixture.componentRef.setInput('bankLedgers', [HDFC_LEDGER]);
    fixture.detectChanges();

    httpMock
      .expectOne(
        (r) =>
          r.method === 'GET' &&
          r.url.includes(`/companies/${COMPANY_UUID}/banking/deposit-slips`) &&
          r.params.get('type') === 'CHEQUE',
      )
      .flush({
        type: 'CHEQUE',
        bankLedgerId: BANK_HDFC_UUID,
        bankLedgerName: 'HDFC Bank Current A/c',
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        totalAmount: '0.00',
        totalCount: 0,
        chequeItems: [],
        cashItems: [],
      });
    await flushTicks();

    const comp = fixture.componentInstance;
    const cashSlipItem: CashDepositSlipDto = {
      id: null,
      journalId: 'j-cash-1',
      voucherNumber: 'CNT/001',
      voucherDate: '2025-04-16',
      bankLedgerId: BANK_HDFC_UUID,
      bankLedgerName: 'HDFC Bank Current A/c',
      depositDate: '2025-04-16',
      bankBranch: 'Anna Salai Branch',
      voucherCashAmount: '12870.00',
      denom2000: 0,
      denom500: 0,
      denom200: 0,
      denom100: 0,
      denom50: 0,
      denom20: 0,
      denom10: 0,
      denom5: 0,
      denom2: 0,
      denom1: 0,
      coinsAmount: '0.00',
      totalAmount: '0.00',
      varianceAmount: '12870.00',
      denominationsReconciled: false,
      remarks: null,
      versionNo: 1,
    };

    comp.switchSlipType('CASH');
    httpMock
      .expectOne(
        (r) =>
          r.method === 'GET' &&
          r.url.includes(`/companies/${COMPANY_UUID}/banking/deposit-slips`) &&
          r.params.get('type') === 'CASH',
      )
      .flush({
        type: 'CASH',
        bankLedgerId: BANK_HDFC_UUID,
        bankLedgerName: 'HDFC Bank Current A/c',
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        totalAmount: '12870.00',
        totalCount: 1,
        chequeItems: [],
        cashItems: [cashSlipItem],
      });
    await flushTicks();
    fixture.detectChanges();

    expect(comp.liveDenomEvaluation().isReconciled).toBe(false);

    comp.updateDenomCount('denom500', 20);
    comp.updateDenomCount('denom200', 10);
    comp.updateDenomCount('denom100', 8);
    comp.updateDenomCount('denom50', 1);
    comp.updateDenomCount('denom20', 1);
    expect(comp.liveDenomEvaluation().totalAmount).toBe('12870.00');
    expect(comp.liveDenomEvaluation().varianceAmount).toBe('0.00');
    expect(comp.liveDenomEvaluation().isReconciled).toBe(true);

    const savePromise = comp.saveCashDenominations();
    const saveReq = httpMock.expectOne(
      (r) =>
        r.method === 'PUT' &&
        r.url.endsWith(`/companies/${COMPANY_UUID}/banking/deposit-slips/cash/j-cash-1/denominations`),
    );
    expect(saveReq.request.headers.get('Idempotency-Key')).toBeTruthy();
    expect(saveReq.request.body).toEqual(
      expect.objectContaining({
        denom500: 20,
        denom200: 10,
        denom100: 8,
        denom50: 1,
        denom20: 1,
        coinsAmount: '0.00',
      }),
    );
    saveReq.flush({
      ...cashSlipItem,
      ...exactCounts,
      totalAmount: '12870.00',
      varianceAmount: '0.00',
      denominationsReconciled: true,
    });
    await savePromise;

    // Cash Deposit Slip PDF
    const pdfPromise = comp.printDepositSlipPdf();
    const pdfReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.endsWith(`/companies/${COMPANY_UUID}/reports/cash-deposit-slip/pdf`),
    );
    expect(pdfReq.request.body).toEqual(expect.objectContaining({ bankLedgerId: BANK_HDFC_UUID }));
    pdfReq.flush(new Blob(['%PDF-1.4'], { type: 'application/pdf' }));
    await pdfPromise;
  });

  it('W7-WEB-006: renders Post-Dated Summary projected balance KPI strip, Regularizes PDC via banking.pdcRegularize modal, & exports PDF', async () => {
    TestBed.configureTestingModule({
      imports: [BankingPostDatedSummaryComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const httpMock = TestBed.inject(HttpTestingController);
    seedCompany(TestBed.inject(CompanyContextStore));
    const fixture = TestBed.createComponent(BankingPostDatedSummaryComponent);
    fixture.componentRef.setInput('initialBankLedgerId', BANK_HDFC_UUID);
    fixture.componentRef.setInput('bankLedgers', [HDFC_LEDGER]);
    fixture.detectChanges();

    const pdcRow: PostDatedVoucherRowDto = {
      voucherId: 'vch-pdc-1',
      voucherNumber: 'PMT/PDC/01',
      voucherTypeName: 'Payment',
      voucherDate: '2025-05-01',
      effectiveDate: '2025-05-01',
      bankOrCashLedgerId: BANK_HDFC_UUID,
      bankOrCashLedgerName: 'HDFC Bank Current A/c',
      partyLedgerId: PARTY_A_UUID,
      partyLedgerName: 'Alpha Traders',
      instrumentNo: '000099',
      debitAmount: '0.00',
      creditAmount: '40000.00',
      runningProjectedBalance: '125000.00',
      maturityStatus: 'DUE_TODAY',
      narration: 'PDC cheque for May rent',
    };
    httpMock
      .expectOne((r) => r.method === 'GET' && r.url.includes(`/companies/${COMPANY_UUID}/banking/post-dated-summary`))
      .flush({
        ledgerId: BANK_HDFC_UUID,
        ledgerName: 'HDFC Bank Current A/c',
        asOfDate: '2025-05-01',
        fromDate: null,
        toDate: null,
        statusFilter: 'ALL',
        currentBookBalance: '150000.00',
        pendingPdcDr: '15000.00',
        pendingPdcCr: '40000.00',
        projectedBalance: '125000.00',
        totalPdcCount: 1,
        perLedgerSummaries: [
          {
            ledgerId: BANK_HDFC_UUID,
            ledgerName: 'HDFC Bank Current A/c',
            groupName: 'Bank Accounts',
            currentBookBalance: '150000.00',
            pendingPdcDr: '15000.00',
            pendingPdcCr: '40000.00',
            projectedBalance: '125000.00',
            pdcCount: 1,
          },
        ],
        vouchers: [pdcRow],
      });
    await flushTicks();
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[data-testid="pdc-kpi-strip"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="pdc-projected-bal"]')?.textContent).toContain(
      '1,25,000.00',
    );

    const comp = fixture.componentInstance;
    comp.openRegularizeModal(pdcRow);
    expect(TestBed.inject(ShortcutCommandRegistry).topModalContextId()).toBe('banking.pdcRegularize');
    comp.regularizeDate = '2025-05-01';
    const regPromise = comp.confirmRegularize();
    const regReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/post-dated/vch-pdc-1/regularize`),
    );
    expect(regReq.request.headers.get('Idempotency-Key')).toBeTruthy();
    expect(regReq.request.body).toEqual(expect.objectContaining({ effectivePostingDate: '2025-05-01' }));
    regReq.flush({
      voucherId: 'vch-pdc-1',
      voucherNumber: 'PMT/PDC/01',
      voucherTypeName: 'Payment',
      effectivePostingDate: '2025-05-01',
      status: 'POSTED',
      isPostDated: false,
      updatedChequeLeafCount: 1,
      totalDebit: '40000.00',
      totalCredit: '40000.00',
    });
    await flushTicks();
    httpMock.expectOne((r) => r.url.includes('/banking/post-dated-summary')).flush({
      ...comp.summary()!,
      vouchers: [],
    });
    await regPromise;

    const pdfPromise = comp.printPdcPdf();
    httpMock
      .expectOne((r) => r.method === 'POST' && r.url.endsWith(`/companies/${COMPANY_UUID}/reports/post-dated-summary/pdf`))
      .flush(new Blob(['%PDF-1.4'], { type: 'application/pdf' }));
    await pdfPromise;
  });

  it('W7-WEB-007: renders OCR air-gap banner, confidence/duplicate/GSTIN indicators, Review & Edit (PUT), explicit DRAFT vs POSTED convert, and Reject modal', async () => {
    TestBed.configureTestingModule({
      imports: [BankingBrsWorkbenchComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const httpMock = TestBed.inject(HttpTestingController);
    seedCompany(TestBed.inject(CompanyContextStore));

    const fixture = TestBed.createComponent(BankingBrsWorkbenchComponent);
    fixture.componentRef.setInput('initialTab', 'OCR_QUEUE');
    fixture.detectChanges();

    const sampleOcr: OcrStagedDocumentDto = {
      id: 'ocr-doc-1',
      fileName: 'supplier-inv-77.pdf',
      documentType: 'PURCHASE_INVOICE',
      targetVoucherCategory: 'PURCHASE',
      ocrProvider: 'LOCAL_STUB',
      reviewStatus: 'PENDING_REVIEW',
      supplierName: 'Deccan Steel Corp',
      supplierGstin: '33AABCM1234F1Z4',
      invoiceNumber: 'DSC/25-26/077',
      invoiceDate: '2025-04-14',
      taxableAmount: '10000.00',
      taxAmount: '1800.00',
      cgstAmount: '900.00',
      sgstAmount: '900.00',
      igstAmount: '0.00',
      cessAmount: '0.00',
      totalAmount: '11800.00',
      confidencePct: '92.50',
      gstinValid: true,
      duplicateWarning: true,
      duplicateOfJournalId: 'vch-pur-14',
      externalOcrConnectorEnabled: false,
      versionNo: 1,
      lineItems: [],
      convertedVoucherId: null,
      rejectionReason: null,
    };
    httpMock
      .expectOne((r) => r.method === 'GET' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/ocr-staging/documents`))
      .flush([sampleOcr]);
    await flushTicks();
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    expect(fixture.nativeElement.querySelector('[data-testid="ocr-airgap-banner"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="ocr-dup-badge-ocr-doc-1"]')).not.toBeNull();
    expect(comp.confidenceBadgeClass('92.50')).toBe('mc-badge-jade');
    expect(comp.confidenceBadgeClass('80.00')).toBe('mc-badge-warning');
    expect(comp.confidenceBadgeClass('62.00')).toBe('mc-badge-danger');

    // Open Review & Override Modal (banking.ocrReview)
    comp.openOcrReviewModal(sampleOcr);
    fixture.detectChanges();
    expect(TestBed.inject(ShortcutCommandRegistry).topModalContextId()).toBe('banking.ocrReview');
    expect(comp.revComputedTotalWire()).toBe('11800.00');
    expect(comp.revTotalsMatch()).toBe(true);

    comp.revSupplierName = 'Deccan Steel Corporation Ltd';
    const saveOcrPromise = comp.saveOcrOverrides();
    const putOcrReq = httpMock.expectOne(
      (r) => r.method === 'PUT' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/ocr-staging/documents/ocr-doc-1`),
    );
    expect(putOcrReq.request.body).toEqual(
      expect.objectContaining({
        supplierName: 'Deccan Steel Corporation Ltd',
        cgstAmount: '900.00',
        sgstAmount: '900.00',
        versionNo: 1,
      }),
    );
    putOcrReq.flush({ ...sampleOcr, supplierName: 'Deccan Steel Corporation Ltd', versionNo: 2 });
    await saveOcrPromise;

    // Explicit POSTED vs DRAFT mode selector
    comp.ocrConversionMode.set('POSTED');
    const convPromise = comp.approveAndConvertOcr(sampleOcr, true);
    const convReq = httpMock.expectOne(
      (r) =>
        r.method === 'POST' &&
        r.url.endsWith(`/companies/${COMPANY_UUID}/banking/ocr-staging/documents/ocr-doc-1/approve-convert`),
    );
    expect(convReq.request.headers.get('Idempotency-Key')).toBeTruthy();
    expect(convReq.request.body).toEqual(
      expect.objectContaining({ conversionMode: 'POSTED', allowDuplicateOverride: true }),
    );
    convReq.flush({
      documentId: 'ocr-doc-1',
      ocrDocumentId: 'ocr-doc-1',
      convertedVoucherId: 'vch-pur-77',
      voucherNumber: 'PUR/0077',
      status: 'APPROVED_CONVERTED',
      conversionMode: 'POSTED',
    });
    await convPromise;
    expect(comp.bannerMessage()).toContain('vch-pur-77');
    expect(comp.bannerMessage()).toContain('ocr-doc-1');

    // Reject / Archive modal (banking.ocrReject)
    comp.reviewingOcrDoc.set(null);
    comp.openOcrRejectModal(sampleOcr);
    fixture.detectChanges();
    expect(TestBed.inject(ShortcutCommandRegistry).topModalContextId()).toBe('banking.ocrReject');
    comp.ocrRejectStatus = 'REJECTED_DUPLICATE';
    comp.ocrRejectReason = 'Duplicate of PUR/014';
    const rejPromise = comp.confirmRejectOcrDoc();
    const rejReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/ocr-staging/documents/ocr-doc-1/reject`),
    );
    expect(rejReq.request.body).toEqual({ targetStatus: 'REJECTED_DUPLICATE', reason: 'Duplicate of PUR/014' });
    rejReq.flush({ ...sampleOcr, reviewStatus: 'REJECTED_DUPLICATE', rejectionReason: 'Duplicate of PUR/014' });
    await rejPromise;
  });

  it('W7-WEB-008: hides Alt+Z->G & Alt+G Vault for non-SUPER_ADMIN, renders live 5-min step-up countdown, sends X-Step-Up-Proof + X-Step-Up-Intent, SPI allowlist & credential version history', async () => {
    TestBed.configureTestingModule({
      imports: [ErpShellComponent, GoToPaletteComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const authStore = TestBed.inject(AuthStore);
    seedCompany(TestBed.inject(CompanyContextStore));

    // Non-SUPER_ADMIN (even INSTALLATION_OWNER!) must NOT see exchange.govProfiles or adm-gov-vault
    authStore.setAuthenticatedPrincipal(makePrincipal(false, ['INSTALLATION_OWNER']));
    const shellFixture = TestBed.createComponent(ErpShellComponent);
    shellFixture.detectChanges();
    const shell = shellFixture.componentInstance;

    shell.toggleTopBarMenu('EXCHANGE');
    expect(shell.currentTopBarMenuItems().some((e) => e.id === 'exchange.govProfiles')).toBe(false);
    shell.toggleTopBarMenu('COMPANY');
    expect(shell.currentTopBarMenuItems().some((e) => e.id === 'company.govIntegrations')).toBe(false);

    const goToFixture = TestBed.createComponent(GoToPaletteComponent);
    goToFixture.componentRef.setInput('isOpen', true);
    goToFixture.detectChanges();
    expect(goToFixture.componentInstance.filteredDestinations().some((d) => d.id === 'adm-gov-vault')).toBe(false);

    // SUPER_ADMIN sees BOTH Alt+Z -> G, Alt+K -> G, and Go To Vault
    authStore.setAuthenticatedPrincipal(makePrincipal(true, ['INSTALLATION_OWNER']));
    shellFixture.detectChanges();
    goToFixture.detectChanges();

    shell.openTopBarMenu.set('EXCHANGE');
    expect(shell.currentTopBarMenuItems().some((e) => e.id === 'exchange.govProfiles')).toBe(true);
    shell.openTopBarMenu.set('COMPANY');
    expect(shell.currentTopBarMenuItems().some((e) => e.id === 'company.govIntegrations')).toBe(true);
    expect(goToFixture.componentInstance.filteredDestinations().some((d) => d.id === 'adm-gov-vault')).toBe(true);

    // Part B: GovernmentIntegrationsComponent SPI status, Credential Versions, Audit Detail, & 5-min Step-Up Countdown
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      imports: [GovernmentIntegrationsComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const httpMock = TestBed.inject(HttpTestingController);
    TestBed.inject(AuthStore).setAuthenticatedPrincipal(makePrincipal(true, ['INSTALLATION_OWNER']));
    seedCompany(TestBed.inject(CompanyContextStore));

    const govFixture = TestBed.createComponent(GovernmentIntegrationsComponent);
    govFixture.detectChanges();

    httpMock
      .expectOne((r) => r.method === 'GET' && r.url.endsWith('/api/v1/admin/outbound-connectors/status'))
      .flush({
        connectorSpiEnabled: false,
        airGapPosture: 'AIR_GAPPED_DEFAULT',
        egressHostnameAllowlist: ['einvoice1.gst.gov.in', 'apibankingone.icicibank.com'],
        connectors: [
          {
            connectorCode: 'NIC_EINVOICE_IRP',
            displayName: 'NIC e-Invoice IRP',
            category: 'GOVERNMENT_STATUTORY',
            approvedHostnames: ['einvoice1.gst.gov.in'],
            enabled: false,
          },
        ],
      });
    httpMock
      .expectOne((r) => r.method === 'GET' && r.url.endsWith('/api/v1/admin/government-integration-profiles'))
      .flush([
        {
          id: 'prof-irp-1',
          profileName: 'IRP6 TN Sandbox',
          providerCode: 'EINVOICE_IRP6',
          adapterCode: 'NIC_EINVOICE_IRP6',
          endpointProfileId: 'EINVOICE_IRP6_SANDBOX',
          domainCategory: 'GOVERNMENT_STATUTORY',
          environment: 'SANDBOX',
          companyId: COMPANY_UUID,
          registrationRef: '33AABCM1234F1Z4',
          allowedOperationIds: ['GOV-D12', 'GOV-D17'],
          consentEvidenceRef: 'BOARD-2025-01',
          status: 'CONFIGURED',
          credentialRevision: '1',
          credentialSlots: [],
          revision: '1',
          etag: '"gov:prof-irp-1:1"',
        },
      ]);
    httpMock
      .expectOne((r) => r.method === 'GET' && r.url.endsWith('/api/v1/admin/government-interface-inventory'))
      .flush([]);
    await flushTicks();

    httpMock
      .expectOne((r) => r.method === 'GET' && r.url.endsWith('/api/v1/admin/government-integration-profiles/prof-irp-1/credential-versions'))
      .flush([
        {
          credentialVersionId: 'cv-1',
          profileId: 'prof-irp-1',
          credentialRevision: '1',
          environmentNamespace: 'SANDBOX',
          state: 'STAGED',
          slotKeys: ['client_id', 'client_secret'],
          slotCount: 2,
          stagedBy: 'superadmin',
          stagedAt: '2025-04-15T10:00:00Z',
          activatedAt: null,
          retiredAt: null,
        },
      ]);
    httpMock
      .expectOne((r) => r.method === 'GET' && r.url.endsWith('/api/v1/admin/government-integration-profiles/prof-irp-1/audit'))
      .flush([
        {
          eventId: 'aud-1',
          timestamp: '2025-04-15T10:01:00Z',
          actor: 'superadmin',
          action: 'CREDENTIAL_STAGE',
          revision: '1',
          result: 'COMMITTED',
          reason: null,
          detail: 'Staged 2 encrypted slots via Tink AEAD',
          correlationId: 'corr-1',
        },
      ]);
    await flushTicks();
    govFixture.detectChanges();

    const govComp = govFixture.componentInstance;
    expect(govFixture.nativeElement.querySelector('[data-testid="gov-spi-status-card"]')?.textContent).toContain(
      'AIR-GAPPED DEFAULT',
    );
    expect(govFixture.nativeElement.querySelector('[data-testid="gov-spi-status-card"]')?.textContent).toContain(
      'einvoice1.gst.gov.in',
    );
    expect(govFixture.nativeElement.querySelector('[data-testid="gov-cred-versions-table"]')?.textContent).toContain(
      'client_id, client_secret',
    );
    expect(govFixture.nativeElement.querySelector('[data-testid="gov-audit-detail"]')?.textContent).toContain(
      'Staged 2 encrypted slots via Tink AEAD',
    );

    // Trigger safe validation -> verifies live 5-min step-up countdown AND X-Step-Up-Proof + X-Step-Up-Intent headers
    govComp.startSafeValidation(govComp.selectedProfile()!);
    govComp.stepUpPasswordInput = 'SuperAdmin#2026!';
    const stepUpPromise = govComp.submitStepUpPassword();

    const expiresAt = new Date(Date.now() + 295_000).toISOString();
    httpMock
      .expectOne((r) => r.method === 'POST' && r.url.endsWith('/api/v1/auth/step-up/password'))
      .flush({ stepUpIntentId: 'proof-w7-999', expiresAt });
    await flushTicks();

    const valPost = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.endsWith('/api/v1/admin/government-integration-profiles/prof-irp-1/validations'),
    );
    expect(valPost.request.headers.get('X-Step-Up-Proof')).toBe('proof-w7-999');
    expect(valPost.request.headers.get('X-Step-Up-Intent')).toBe('proof-w7-999');
    expect(valPost.request.headers.get('If-Match')).toBe('"gov:prof-irp-1:1"');
    valPost.flush({ validationId: 'val-101', status: 'VALIDATED' });
    await flushTicks();

    httpMock.expectOne((r) => r.url.endsWith('/validations/val-101')).flush({ status: 'VALIDATED', testedRevision: '1' });
    await flushTicks();
    httpMock.expectOne((r) => r.url.endsWith('/government-integration-profiles/prof-irp-1')).flush(govComp.selectedProfile());
    await flushTicks();
    httpMock.expectOne((r) => r.url.endsWith('/prof-irp-1/audit')).flush([]);
    await stepUpPromise;
    govFixture.detectChanges();

    expect(govComp.stepUpRemainingSeconds()).toBeGreaterThan(240);
    expect(govFixture.nativeElement.querySelector('[data-testid="gov-step-up-countdown"]')?.textContent).toContain(
      'Step-Up Verified: 04:',
    );
  });

  it('W7-WEB-009: links Connected Banking profile (ICICI_CIB) to company bank ledger via government.bankLedgerLink modal and executes air-gap statement pull & payout staging', async () => {
    TestBed.configureTestingModule({
      imports: [GovernmentIntegrationsComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const httpMock = TestBed.inject(HttpTestingController);
    TestBed.inject(AuthStore).setAuthenticatedPrincipal(makePrincipal(true, ['INSTALLATION_OWNER']));
    seedCompany(TestBed.inject(CompanyContextStore));

    const fixture = TestBed.createComponent(GovernmentIntegrationsComponent);
    fixture.detectChanges();

    const iciciProfile = {
      id: 'prof-icici-1',
      profileName: 'ICICI CIB Corporate Live',
      providerCode: 'ICICI_CIB',
      adapterCode: 'CONNECTED_BANK_ICICI_CIB',
      endpointProfileId: 'ICICI_CIB_SANDBOX',
      domainCategory: 'CONNECTED_BANKING',
      environment: 'SANDBOX',
      companyId: COMPANY_UUID,
      registrationRef: 'ICICI-CORP-9001',
      allowedOperationIds: ['BANK-CB01'],
      consentEvidenceRef: 'ICICI-BOARD-RES-01',
      status: 'ACTIVE',
      credentialRevision: '2',
      credentialSlots: [],
      revision: '3',
      etag: '"gov:prof-icici-1:3"',
      mappedBankLedgerId: null as string | null,
      mappedBankLedgerName: null as string | null,
    };

    httpMock.expectOne((r) => r.url.endsWith('/outbound-connectors/status')).flush({
      connectorSpiEnabled: false,
      airGapPosture: 'AIR_GAPPED_DEFAULT',
      egressHostnameAllowlist: [],
      connectors: [],
    });
    httpMock.expectOne((r) => r.url.endsWith('/government-integration-profiles')).flush([iciciProfile]);
    httpMock.expectOne((r) => r.url.endsWith('/government-interface-inventory')).flush([]);
    await flushTicks();
    httpMock.expectOne((r) => r.url.endsWith('/prof-icici-1/credential-versions')).flush([]);
    httpMock.expectOne((r) => r.url.endsWith(`/companies/${COMPANY_UUID}/banking/connected/prof-icici-1/staging`)).flush([]);
    httpMock.expectOne((r) => r.url.endsWith('/prof-icici-1/audit')).flush([]);
    await flushTicks();
    fixture.detectChanges();

    const comp = fixture.componentInstance;

    // 1. Open Link Bank Ledger modal (government.bankLedgerLink)
    comp.openBankLedgerLinkModal(comp.selectedProfile()!);
    expect(TestBed.inject(ShortcutCommandRegistry).topModalContextId()).toBe('government.bankLedgerLink');
    httpMock
      .expectOne((r) => r.url.includes(`/companies/${COMPANY_UUID}/ledgers/typeahead`))
      .flush([ICICI_LEDGER]);
    await flushTicks();

    comp.linkBankLedgerSelectionId = BANK_ICICI_UUID;
    comp.confirmBankLedgerLink(comp.selectedProfile()!);
    comp.stepUpPasswordInput = 'SuperAdmin#2026!';
    const linkPromise = comp.submitStepUpPassword();

    httpMock.expectOne((r) => r.url.endsWith('/auth/step-up/password')).flush({
      stepUpIntentId: 'proof-link-1',
      expiresAt: new Date(Date.now() + 300_000).toISOString(),
    });
    await flushTicks();

    const putLink = httpMock.expectOne(
      (r) => r.method === 'PUT' && r.url.endsWith('/api/v1/admin/government-integration-profiles/prof-icici-1'),
    );
    expect(putLink.request.body).toEqual(
      expect.objectContaining({
        bankLedgerId: BANK_ICICI_UUID,
        mappedBankLedgerId: BANK_ICICI_UUID,
      }),
    );
    putLink.flush({
      ...iciciProfile,
      revision: '4',
      mappedBankLedgerId: BANK_ICICI_UUID,
      mappedBankLedgerName: 'ICICI Bank Current A/c',
    });
    await flushTicks();
    httpMock.expectOne((r) => r.url.endsWith('/prof-icici-1/audit')).flush([]);
    await linkPromise;
    fixture.detectChanges();

    expect(comp.selectedProfile()?.mappedBankLedgerId).toBe(BANK_ICICI_UUID);

    // 2. Pull Connected Bank Statement
    const pullPromise = comp.pullConnectedBankStatement(comp.selectedProfile()!);
    const pullReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/connected/prof-icici-1/pull-statement`),
    );
    expect(pullReq.request.headers.get('Idempotency-Key')).toBeTruthy();
    pullReq.flush({
      stagingId: 'stg-pull-1',
      profileId: 'prof-icici-1',
      providerCode: 'ICICI_CIB',
      environment: 'SANDBOX',
      bankLedgerId: BANK_ICICI_UUID,
      bankLedgerName: 'ICICI Bank Current A/c',
      status: 'STAGED_OFFLINE',
      externalReference: null,
      sanitisedNote: 'Sandbox statement pull staged offline',
      statementImport: null,
    });
    await flushTicks();
    httpMock.expectOne((r) => r.url.endsWith(`/companies/${COMPANY_UUID}/banking/connected/prof-icici-1/staging`)).flush([]);
    await pullPromise;

    // 3. Stage Payment Instruction with masked account display
    comp.payoutBeneficiaryName = 'Kaveri Industrial Supplies';
    comp.payoutBeneficiaryAcct = '000405012345';
    comp.payoutBeneficiaryIfsc = 'ICIC0000004';
    comp.payoutTransferMode = 'NEFT';
    comp.payoutAmount = '45000.50';
    const payoutPromise = comp.submitConnectedBankPayout(comp.selectedProfile()!);
    const payoutReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/connected/prof-icici-1/stage-payout`),
    );
    expect(payoutReq.request.body).toEqual(
      expect.objectContaining({
        beneficiaryName: 'Kaveri Industrial Supplies',
        beneficiaryIfsc: 'ICIC0000004',
        transferMode: 'NEFT',
        amount: '45000.50',
      }),
    );
    const stagedPayout = {
      id: 'stg-pay-1',
      companyId: COMPANY_UUID,
      bankLedgerId: BANK_ICICI_UUID,
      bankLedgerName: 'ICICI Bank Current A/c',
      govProfileId: 'prof-icici-1',
      providerCode: 'ICICI_CIB',
      operationType: 'PAYMENT_INSTRUCTION',
      journalId: null,
      beneficiaryName: 'Kaveri Industrial Supplies',
      beneficiaryAccountMasked: 'XXXXXXXX2345',
      beneficiaryIfsc: 'ICIC0000004',
      transferMode: 'NEFT',
      amount: '45000.50',
      status: 'STAGED_OFFLINE',
      externalReference: null,
      sanitisedNote: 'Staged locally — zero live fund transfer',
      createdAt: '2025-04-16T09:05:00Z',
      updatedAt: '2025-04-16T09:05:00Z',
    };
    payoutReq.flush(stagedPayout);
    await flushTicks();
    httpMock
      .expectOne((r) => r.url.endsWith(`/companies/${COMPANY_UUID}/banking/connected/prof-icici-1/staging`))
      .flush([stagedPayout]);
    await payoutPromise;
    fixture.detectChanges();

    const tableText =
      fixture.nativeElement.querySelector('[data-testid="gov-connected-staging-table"]')?.textContent ?? '';
    expect(tableText).toContain('XXXXXXXX2345');
    expect(tableText).not.toContain('000405012345');
  });

  it('W7-WEB-010: registers all 33 Wave 7 commands & 17 contexts with zero same-scope collisions, zero browser-reserved chords, splits Alt+O (B/O), and routes Alt+P -> Q to /app/banking/cheque-printing', async () => {
    expect(WAVE7_ADMITTED_KEYBOARD_CONTEXTS.length).toBe(17);
    expect(WAVE7_ADMITTED_KEYBOARD_COMMANDS.length).toBe(33);

    const registeredIds = new Set(DEFAULT_ERP_SHORTCUT_COMMANDS.map((c) => c.id));
    for (const cmdId of WAVE7_ADMITTED_KEYBOARD_COMMANDS) {
      expect(registeredIds.has(cmdId), `Missing Wave 7 commandId: ${cmdId}`).toBe(true);
    }

    const forbidden = new Set(['ctrl+n', 'ctrl+t', 'ctrl+w']);
    const seen = new Map<string, string>();
    for (const cmd of DEFAULT_ERP_SHORTCUT_COMMANDS) {
      for (const chord of [cmd.primaryBinding, ...(cmd.alternateBindings ?? [])]) {
        const lower = chord.toLowerCase();
        expect(forbidden.has(lower), `Forbidden browser chord ${chord} on ${cmd.id}`).toBe(false);
        const key = `${cmd.scope}::${lower}`;
        expect(seen.has(key), `Collision ${key}: ${seen.get(key)} vs ${cmd.id}`).toBe(false);
        seen.set(key, cmd.id);
      }
    }

    TestBed.configureTestingModule({
      imports: [ErpShellComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const router = TestBed.inject(Router);
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const navUrlSpy = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    seedCompany(TestBed.inject(CompanyContextStore));

    const fixture = TestBed.createComponent(ErpShellComponent);
    fixture.detectChanges();
    const shell = fixture.componentInstance;

    shell.openTopBarMenu.set('IMPORT');
    const importItems = shell.currentTopBarMenuItems();
    expect(importItems.find((e) => e.id === 'import.bank')?.mnemonic).toBe('B');
    expect(importItems.find((e) => e.id === 'import.ocr')?.mnemonic).toBe('O');

    shell.executeTopBarMenuEntry('import.bank');
    expect(navSpy).toHaveBeenCalledWith(['/app/banking/brs'], { queryParams: { action: 'import' } });

    shell.openTopBarMenu.set('IMPORT');
    shell.executeTopBarMenuEntry('import.ocr');
    expect(navSpy).toHaveBeenCalledWith(['/app/banking/ocr-queue'], { queryParams: { action: 'stage' } });

    shell.openTopBarMenu.set('PRINT');
    shell.executeTopBarMenuEntry('print.cheque');
    expect(navUrlSpy).toHaveBeenCalledWith('/app/banking/cheque-printing');
  });

  it('DEFECT-W7-003 regression: opens <mc-bill-wise-popover> when clicking Bill-Wise Refs on Row 0 and attaches AGST_REF to Row 0 in POST /banking/brs/create-voucher', async () => {
    TestBed.configureTestingModule({
      imports: [BrsCreateVoucherModalComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const httpMock = TestBed.inject(HttpTestingController);
    seedCompany(TestBed.inject(CompanyContextStore));

    const fixture = TestBed.createComponent(BrsCreateVoucherModalComponent);
    fixture.componentRef.setInput('isOpen', true);
    fixture.componentRef.setInput('companyId', COMPANY_UUID);
    fixture.componentRef.setInput('bankLedgerId', BANK_HDFC_UUID);
    fixture.componentRef.setInput('selectedLines', [
      {
        id: 'sl-row0',
        lineNo: 1,
        valueDate: '2025-04-18',
        instrumentNo: 'UTR-9001',
        utrReference: 'UTR-9001',
        description: 'NEFT FROM ALPHA TRADERS',
        debitAmount: '0.00',
        creditAmount: '15000.00',
        withdrawalAmount: '0.00',
        depositAmount: '15000.00',
        runningBalance: '215000.00',
        matchStatus: 'UNMATCHED',
      },
    ]);
    fixture.detectChanges();
    httpMock
      .expectOne((r) => r.url.includes(`/companies/${COMPANY_UUID}/ledgers/typeahead`))
      .flush([
        { ...HDFC_LEDGER, id: PARTY_A_UUID, name: 'Alpha Traders', groupName: 'Sundry Debtors' },
      ]);
    await flushTicks();
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    comp.onRowLedgerChange(0, PARTY_A_UUID);
    fixture.detectChanges();

    // Click actual "Bill-Wise Refs" button on Row 0 (falsy index 0!)
    const row0Btn = fixture.nativeElement.querySelector(
      '[data-testid="brs-vch-billwise-btn-0"]',
    ) as HTMLButtonElement | null;
    expect(row0Btn).not.toBeNull();
    expect(row0Btn?.disabled).toBe(false);
    row0Btn?.click();
    fixture.detectChanges();

    expect(comp.billWiseRowIndex()).toBe(0);
    const popoverDebugEl = fixture.debugElement.query(By.directive(BillWisePopoverComponent));
    expect(popoverDebugEl).not.toBeNull();

    // Flush open-bills GET fired by BillWisePopoverComponent
    const openBillsReq = httpMock.expectOne(
      (r) =>
        r.method === 'GET' &&
        r.url.includes(`/companies/${COMPANY_UUID}`) &&
        r.url.includes(PARTY_A_UUID),
    );
    const openBill = {
      billName: 'INV-ROW0-2025',
      billDate: '2025-04-01',
      dueDate: '2025-05-01',
      totalDr: '15000.00',
      totalCr: '0.00',
      pendingAmount: '15000.00',
      pendingSide: 'DR' as const,
    };
    openBillsReq.flush([openBill]);
    await flushTicks();
    fixture.detectChanges();

    // Commit AGST_REF allocation from rendered popover on Row 0
    const popoverComp = popoverDebugEl.componentInstance as BillWisePopoverComponent;
    popoverComp.applyOpenBillToActiveRow(openBill);
    popoverComp.commitAllocations();
    fixture.detectChanges();

    expect(comp.billWiseRowIndex()).toBeNull();
    expect(comp.rows()[0].billAllocations.length).toBe(1);
    expect(row0Btn?.textContent).toContain('Bills (1)');

    const postPromise = comp.submitVoucher();
    const postReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/brs/create-voucher`),
    );
    expect(postReq.request.body.allocations[0].billAllocations).toEqual([
      expect.objectContaining({
        allocationType: 'AGST_REF',
        billName: 'INV-ROW0-2025',
        amount: '15000.00',
      }),
    ]);
    postReq.flush({
      voucherId: 'vch-row0-1',
      voucherNumber: 'RCT/0100',
      voucherTypeName: 'Receipt',
      voucherDate: '2025-04-18',
      stampedBankersDate: '2025-04-18',
      consolidatedAmount: '15000.00',
      reconciledLineCount: 1,
      status: 'POSTED',
      brsSummary: null,
    });
    await postPromise;
  });

  it('DEFECT-W7-004 regression: sends explicit ?printStatus=ALL when All Cheque Vouchers filter is selected in BankingChequePrintComponent', async () => {
    TestBed.configureTestingModule({
      imports: [BankingChequePrintComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const httpMock = TestBed.inject(HttpTestingController);
    seedCompany(TestBed.inject(CompanyContextStore));

    const fixture = TestBed.createComponent(BankingChequePrintComponent);
    fixture.componentRef.setInput('initialBankLedgerId', BANK_HDFC_UUID);
    fixture.componentRef.setInput('bankLedgers', [HDFC_LEDGER]);
    fixture.detectChanges();

    httpMock
      .expectOne((r) => r.url.endsWith(`/companies/${COMPANY_UUID}/banking/cheques/print-config/presets`))
      .flush([]);
    const initPendingReq = httpMock.expectOne(
      (r) => r.method === 'GET' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/cheques/pending-print`),
    );
    expect(initPendingReq.request.params.get('printStatus')).toBe('PENDING');
    initPendingReq.flush([]);
    await flushTicks();
    httpMock
      .expectOne((r) => r.url.endsWith(`/companies/${COMPANY_UUID}/banking/cheques/print-config/${BANK_HDFC_UUID}`))
      .flush({ templateCode: 'HDFC_CTS_2010' });
    await flushTicks();
    fixture.detectChanges();

    // Switch filter to ALL ("All Cheque Vouchers")
    const comp = fixture.componentInstance;
    comp.onStatusFilterChange('ALL');
    const allReq = httpMock.expectOne(
      (r) => r.method === 'GET' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/cheques/pending-print`),
    );
    expect(allReq.request.params.get('printStatus')).toBe('ALL');
    expect(allReq.request.params.get('bankLedgerId')).toBe(BANK_HDFC_UUID);
    allReq.flush([]);
    await flushTicks();
  });

  it('DEFECT-W7-005 regression: maps CREDIT_NOTE -> Credit Note and DEBIT_NOTE -> Debit Note on OCR approve-convert', async () => {
    TestBed.configureTestingModule({
      imports: [BankingBrsWorkbenchComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const httpMock = TestBed.inject(HttpTestingController);
    seedCompany(TestBed.inject(CompanyContextStore));

    const fixture = TestBed.createComponent(BankingBrsWorkbenchComponent);
    fixture.componentRef.setInput('initialTab', 'OCR_QUEUE');
    fixture.detectChanges();

    const cnDoc: OcrStagedDocumentDto = {
      id: 'ocr-cn-1',
      fileName: 'cn-001.pdf',
      documentType: 'PURCHASE_INVOICE',
      targetVoucherCategory: 'CREDIT_NOTE',
      supplierName: 'Kaveri Suppliers',
      supplierGstin: '33AABCM1234F1Z4',
      invoiceNumber: 'CN/25-26/01',
      invoiceDate: '2025-04-18',
      taxableAmount: '1000.00',
      taxAmount: '180.00',
      totalAmount: '1180.00',
      confidencePct: '95.00',
      reviewStatus: 'PENDING_REVIEW',
    };
    const dnDoc: OcrStagedDocumentDto = {
      ...cnDoc,
      id: 'ocr-dn-1',
      fileName: 'dn-001.pdf',
      targetVoucherCategory: 'DEBIT_NOTE',
      invoiceNumber: 'DN/25-26/01',
    };
    httpMock
      .expectOne((r) => r.method === 'GET' && r.url.endsWith(`/companies/${COMPANY_UUID}/banking/ocr-staging/documents`))
      .flush([cnDoc, dnDoc]);
    await flushTicks();

    const comp = fixture.componentInstance;

    const cnPromise = comp.approveAndConvertOcr(cnDoc);
    const cnReq = httpMock.expectOne(
      (r) =>
        r.method === 'POST' &&
        r.url.endsWith(`/companies/${COMPANY_UUID}/banking/ocr-staging/documents/ocr-cn-1/approve-convert`),
    );
    expect(cnReq.request.body.voucherTypeName).toBe('Credit Note');
    cnReq.flush({
      documentId: 'ocr-cn-1',
      ocrDocumentId: 'ocr-cn-1',
      convertedVoucherId: 'vch-cn-1',
      status: 'APPROVED_CONVERTED',
      conversionMode: 'DRAFT',
    });
    await cnPromise;

    const dnPromise = comp.approveAndConvertOcr(dnDoc);
    const dnReq = httpMock.expectOne(
      (r) =>
        r.method === 'POST' &&
        r.url.endsWith(`/companies/${COMPANY_UUID}/banking/ocr-staging/documents/ocr-dn-1/approve-convert`),
    );
    expect(dnReq.request.body.voucherTypeName).toBe('Debit Note');
    dnReq.flush({
      documentId: 'ocr-dn-1',
      ocrDocumentId: 'ocr-dn-1',
      convertedVoucherId: 'vch-dn-1',
      status: 'APPROVED_CONVERTED',
      conversionMode: 'DRAFT',
    });
    await dnPromise;
  });
});
