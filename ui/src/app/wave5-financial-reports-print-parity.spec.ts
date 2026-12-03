import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { APP_ROUTES } from './app.routes';
import { EXTENDED_MODAL_ACTION_INVENTORY } from './core/keyboard/modal-action.contract';
import { ShortcutCommandRegistry } from './core/keyboard/shortcut-command.registry';
import { AccountBooksAndExceptionsComponent } from './features/reports/account-books-and-exceptions.component';
import { BalanceSheetComponent } from './features/reports/balance-sheet.component';
import { BillsAgeingComponent } from './features/reports/bills-ageing.component';
import { CashFlowAndRatiosComponent } from './features/reports/cash-flow-and-ratios.component';
import { CostCentresReportComponent } from './features/reports/cost-centres-report.component';
import { ProfitAndLossComponent } from './features/reports/profit-and-loss.component';
import { ReportsService } from './features/reports/reports.service';
import { ScheduleIiiComponent } from './features/reports/schedule-iii.component';
import { TrialBalanceComponent } from './features/reports/trial-balance.component';
import { GOTO_DESTINATIONS } from './shared/components/go-to-palette/go-to-palette.component';
import { ErpShellComponent } from './shell/erp-shell.component';
import { GATEWAY_MENU_ITEMS } from './shell/gateway.component';
import { CompanyContextStore, CompanySummary } from './state/company-context.store';
import { NavigationStackStore } from './state/navigation-stack.store';

const CID = 'cmp-w5-001';

const W5_COMPANY: CompanySummary = {
  id: CID,
  code: 'MCW501',
  legalName: 'MoneyCraft Wave 5 Precision Pvt Ltd',
  mailingName: 'MoneyCraft Wave 5 Precision Pvt Ltd',
  baseCurrencyCode: 'INR',
  currencySymbol: '₹',
  currencyScale: 2,
  booksBeginningFrom: '2025-04-01',
  financialYearFrom: '2025-04-01',
  stateCode: '29',
  countryCode: 'IN',
  pinCode: '560001',
  lastEntryDate: '2026-03-31',
  versionNo: 1,
  features: {
    maintainAccounts: true,
    billWiseEnabled: true,
    costCentresEnabled: true,
    maintainInventory: true,
    inventoryIntegrated: true,
    gstEnabled: true,
    multiGstinEnabled: false,
    gstRegistrationType: 'REGULAR',
    gstin: '29AABCM1234K1Z5',
    gstr1Periodicity: 'MONTHLY',
    gstEffectiveFrom: '2025-04-01',
    tdsEnabled: false,
    mcaEditLogEnforced: true,
  },
};

async function flushTicks(): Promise<void> {
  await Promise.resolve();
  await new Promise((resolve) => setTimeout(resolve, 0));
  await Promise.resolve();
}

describe('Wave 5 — Financial Statements, Progressive Drill-Down, Analytical Reports & Print/PDF Parity (GAP-W5-WEB-001..005)', () => {
  let httpMock: HttpTestingController;
  let companyContext: CompanyContextStore;
  let shortcutRegistry: ShortcutCommandRegistry;
  let navStack: NavigationStackStore;
  let reportsService: ReportsService;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [
        ErpShellComponent,
        BalanceSheetComponent,
        ProfitAndLossComponent,
        TrialBalanceComponent,
        ScheduleIiiComponent,
        CashFlowAndRatiosComponent,
        BillsAgeingComponent,
        CostCentresReportComponent,
        AccountBooksAndExceptionsComponent,
      ],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
    companyContext = TestBed.inject(CompanyContextStore);
    shortcutRegistry = TestBed.inject(ShortcutCommandRegistry);
    navStack = TestBed.inject(NavigationStackStore);
    reportsService = TestBed.inject(ReportsService);

    companyContext.setCompanies([W5_COMPANY], W5_COMPANY.id);
    companyContext.setPeriodRange('2025-04-01', '2026-03-31');
    navStack.clear();
  });

  afterEach(() => {
    navStack.clear();
    httpMock.match(() => true).forEach((req) => req.flush({}));
  });

  // ---------------------------------------------------------------------------
  // GAP-W5-WEB-001: 4-Level Progressive Drill-Down & Recursive Nested Sub-Groups
  // ---------------------------------------------------------------------------
  it('GAP-W5-WEB-001: executes full 4-level drill-down (BS -> Current Assets -> nested Sundry Debtors -> Ledger Monthly -> April Vouchers -> Voucher -> Esc unwind)', async () => {
    const router = TestBed.inject(Router);
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    // Level 1: Balance Sheet -> Enter on Current Assets pushes Trial Balance overlay WITH groupId
    const bsFixture = TestBed.createComponent(BalanceSheetComponent);
    bsFixture.detectChanges();
    httpMock
      .expectOne((r) => r.url.endsWith(`/companies/${CID}/reports/balance-sheet`))
      .flush({
        asOfDate: '2026-03-31',
        format: 'HORIZONTAL',
        liabilityLines: [
          { id: 'grp-cap', lineType: 'GROUP', name: 'Capital Account', amount: '500000.00', groupId: 'grp-cap', children: [] },
        ],
        assetLines: [
          { id: 'grp-ca', lineType: 'GROUP', name: 'Current Assets', amount: '500000.00', groupId: 'grp-ca', children: [] },
        ],
        totalLiabilities: '500000.00',
        totalAssets: '500000.00',
        differenceAmount: '0.00',
        isBalanced: true,
      });
    await flushTicks();
    bsFixture.detectChanges();

    bsFixture.componentInstance.selectedKey.set('A:grp-ca');
    bsFixture.componentInstance.drillLine(bsFixture.componentInstance.visibleAssetLines()[0]);
    const tbFrame = navStack.topFrame();
    expect(tbFrame?.route).toBe('/app/reports/trial-balance');
    expect(tbFrame?.params['groupId']).toBe('grp-ca');
    expect(tbFrame?.params['groupName']).toBe('Current Assets');
    bsFixture.destroy();

    // Level 2: Embedded Trial Balance receives initialGroupId='grp-ca' and recursively finds nested depth-1 Sundry Debtors
    const tbFixture = TestBed.createComponent(TrialBalanceComponent);
    tbFixture.componentRef.setInput('embeddedOverlay', true);
    tbFixture.componentRef.setInput('overlayFrameId', tbFrame!.id);
    tbFixture.componentRef.setInput('initialGroupId', tbFrame!.params['groupId']);
    tbFixture.componentRef.setInput('initialGroupName', tbFrame!.params['groupName']);
    tbFixture.detectChanges();

    httpMock
      .expectOne((r) => r.url.endsWith(`/companies/${CID}/reports/trial-balance`))
      .flush({
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        groupRows: [
          {
            groupId: 'grp-ca',
            groupName: 'Current Assets',
            nature: 'ASSETS',
            depthLevel: 0,
            openingDebit: '0.00',
            openingCredit: '0.00',
            periodDebit: '500000.00',
            periodCredit: '0.00',
            closingDebit: '500000.00',
            closingCredit: '0.00',
            children: [
              {
                groupId: 'grp-sd',
                groupName: 'Sundry Debtors',
                nature: 'ASSETS',
                depthLevel: 1,
                openingDebit: '0.00',
                openingCredit: '0.00',
                periodDebit: '320000.00',
                periodCredit: '0.00',
                closingDebit: '320000.00',
                closingCredit: '0.00',
                children: [],
                ledgers: [
                  {
                    ledgerId: 'led-apex',
                    ledgerName: 'Apex Traders',
                    groupId: 'grp-sd',
                    groupName: 'Sundry Debtors',
                    openingDebit: '0.00',
                    openingCredit: '0.00',
                    periodDebit: '320000.00',
                    periodCredit: '0.00',
                    closingDebit: '320000.00',
                    closingCredit: '0.00',
                  },
                ],
              },
            ],
            ledgers: [],
          },
        ],
        ledgerRows: [],
        totalOpeningDebit: '0.00',
        totalOpeningCredit: '0.00',
        totalPeriodDebit: '500000.00',
        totalPeriodCredit: '0.00',
        totalClosingDebit: '500000.00',
        totalClosingCredit: '0.00',
        isBalanced: true,
      });
    await flushTicks();
    tbFixture.detectChanges();

    const tb = tbFixture.componentInstance;
    expect(tb.activeGroupDrill()?.groupId).toBe('grp-ca');
    // Visible rows under Current Assets show nested Sundry Debtors
    expect(tb.displayRows().some((r) => r.id === 'grp-sd')).toBe(true);

    // Drill into nested Sundry Debtors (depth 1 -> proves recursive lookup!)
    const sdIdx = tb.displayRows().findIndex((r) => r.id === 'grp-sd');
    tb.selectedIndex.set(sdIdx);
    tb.drillDownRow(tb.displayRows()[sdIdx]);
    tbFixture.detectChanges();
    expect(tb.activeGroupDrill()?.groupId).toBe('grp-sd');
    expect(tb.displayRows().some((r) => r.id === 'led-apex')).toBe(true);

    // Level 3: Enter on Apex Traders ledger opens Account Books LEDGER_VOUCHERS in MONTHLY view!
    const apexIdx = tb.displayRows().findIndex((r) => r.id === 'led-apex');
    tb.selectedIndex.set(apexIdx);
    tb.drillDownRow(tb.displayRows()[apexIdx]);
    const abFrame = navStack.topFrame();
    expect(abFrame?.route).toBe('/app/reports/account-books');
    expect(abFrame?.params['bookType']).toBe('LEDGER_VOUCHERS');
    expect(abFrame?.params['ledgerId']).toBe('led-apex');
    expect(abFrame?.params['view']).toBe('MONTHLY');
    tbFixture.destroy();

    // Level 3 -> Level 4: AccountBooks renders Monthly Summary, Enter on April drills to April Vouchers, Enter on Voucher opens Alteration, Esc unwinds!
    const abFixture = TestBed.createComponent(AccountBooksAndExceptionsComponent);
    abFixture.componentRef.setInput('embeddedOverlay', true);
    abFixture.componentRef.setInput('overlayFrameId', abFrame!.id);
    abFixture.componentRef.setInput('initialMode', 'ACCOUNT_BOOKS');
    abFixture.componentRef.setInput('initialBookType', 'LEDGER_VOUCHERS');
    abFixture.componentRef.setInput('initialLedgerId', 'led-apex');
    abFixture.componentRef.setInput('initialLedgerName', 'Apex Traders');
    abFixture.componentRef.setInput('initialView', 'MONTHLY');
    abFixture.detectChanges();

    httpMock
      .expectOne(
        (r) =>
          r.url.endsWith(`/companies/${CID}/reports/account-books`) &&
          r.params.get('bookType') === 'LEDGER_VOUCHERS' &&
          r.params.get('ledgerId') === 'led-apex',
      )
      .flush({
        bookType: 'LEDGER_VOUCHERS',
        ledgerId: 'led-apex',
        ledgerName: 'Apex Traders',
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        totalDebit: '320000.00',
        totalCredit: '0.00',
        closingBalance: '320000.00',
        monthlySummary: [
          {
            monthKey: '2025-04',
            monthLabel: 'April 2025',
            fromDate: '2025-04-01',
            toDate: '2025-04-30',
            voucherCount: 1,
            debitTotal: '320000.00',
            creditTotal: '0.00',
            closingBalance: '320000.00',
            closingSide: 'DR',
          },
        ],
        voucherRows: [],
      });
    await flushTicks();
    abFixture.detectChanges();

    const abEl = abFixture.nativeElement as HTMLElement;
    expect(abEl.querySelector('[data-testid="l3-monthly-summary-table"]')).not.toBeNull();
    expect(abEl.textContent).toContain('April 2025');

    // Press Enter on April 2025 -> scopes period and loads April vouchers
    abFixture.componentInstance.onDocumentKeyDown(
      new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }),
    );
    httpMock
      .expectOne(
        (r) =>
          r.url.endsWith(`/companies/${CID}/reports/account-books`) &&
          r.params.get('fromDate') === '2025-04-01' &&
          r.params.get('toDate') === '2025-04-30',
      )
      .flush({
        bookType: 'LEDGER_VOUCHERS',
        ledgerId: 'led-apex',
        ledgerName: 'Apex Traders',
        fromDate: '2025-04-01',
        toDate: '2025-04-30',
        totalDebit: '320000.00',
        totalCredit: '0.00',
        closingBalance: '320000.00',
        monthlySummary: [],
        voucherRows: [
          {
            id: 'vr-1',
            voucherId: 'vch-apr-01',
            rowDate: '2025-04-12',
            particulars: 'Sales Account',
            voucherTypeName: 'Sales',
            voucherNumber: 'INV/001',
            debitAmount: '320000.00',
            creditAmount: '0.00',
            closingBalance: '320000.00',
          },
        ],
      });
    await flushTicks();
    abFixture.detectChanges();

    expect(abFixture.componentInstance.accountBookView()).toBe('VOUCHERS');
    expect(abFixture.componentInstance.accountBookDrillStack().length).toBe(1);

    // Press Enter on voucher -> pushes /app/vouchers/vch-apr-01 onto overlay stack
    abFixture.componentInstance.onDocumentKeyDown(
      new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }),
    );
    expect(navStack.topFrame()?.route).toBe('/app/vouchers/vch-apr-01');
    expect(navSpy).not.toHaveBeenCalled();

    // Esc pops Voucher overlay -> back to AccountBooks -> Esc pops Month back to Monthly Summary!
    navStack.pop();
    expect(navStack.topFrame()?.id).toBe(abFrame!.id);
    abFixture.componentInstance.popDrillStack();
    httpMock
      .expectOne(
        (r) =>
          r.url.endsWith(`/companies/${CID}/reports/account-books`) &&
          r.params.get('toDate') === '2026-03-31',
      )
      .flush({
        bookType: 'LEDGER_VOUCHERS',
        ledgerId: 'led-apex',
        ledgerName: 'Apex Traders',
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        totalDebit: '320000.00',
        totalCredit: '0.00',
        closingBalance: '320000.00',
        monthlySummary: [],
        voucherRows: [],
      });
    await flushTicks();
    expect(abFixture.componentInstance.accountBookView()).toBe('MONTHLY');
    expect(abFixture.componentInstance.accountBookDrillStack().length).toBe(0);
    abFixture.destroy();
  });

  // ---------------------------------------------------------------------------
  // GAP-W5-WEB-002: Persistent V015 Print Config (GET/PUT + ETag 412/422) & Exact PDF Slugs
  // ---------------------------------------------------------------------------
  it('GAP-W5-WEB-002: persists Print Configuration via GET/PUT /print-config with If-Match ETag (412/422 handling) and emits exact report PDF slugs through report.output modal', async () => {
    const shellFixture = TestBed.createComponent(ErpShellComponent);
    shellFixture.detectChanges();
    httpMock.match((r) => !r.url.includes('/print-config')).forEach((r) => r.flush([]));
    await flushTicks();

    const shell = shellFixture.componentInstance;
    shell.executeTopBarMenuEntry('print.configure');
    shellFixture.detectChanges();
    expect(shell.printConfigModalOpen()).toBe(true);

    const getCfg = httpMock.expectOne(
      (r) => r.method === 'GET' && r.url.endsWith(`/companies/${CID}/print-config`),
    );
    getCfg.flush(
      {
        companyId: CID,
        paperSize: 'A4',
        orientation: 'PORTRAIT',
        defaultCopies: 2,
        invoiceTitle: 'GST Tax Invoice',
        purchaseOrderTitle: 'Purchase Order',
        accentColorHex: '#008D87',
        watermarkText: 'ORIGINAL',
        companyLogoDataUri: 'data:image/png;base64,iVBORw0KGgo=',
        showCompanyLogo: true,
        showBankDetails: true,
        showHsnSummary: true,
        showAmountInWords: true,
        showSignedQr: true,
        showGstinPan: true,
        showNarration: false,
        bankDetailsOverride: 'HDFC Bank A/c 0011223344',
        termsAndConditions: 'Payment within 30 days.',
        declarationText: 'Certified true & correct.',
        authorizedSignatoryLabel: 'For MoneyCraft',
        footerNote: 'Computer generated invoice',
        versionNo: 2,
      },
      { headers: { ETag: '"v2"' } },
    );
    await flushTicks();
    shellFixture.detectChanges();

    expect(shell.printConfigVersionNo()).toBe(2);
    expect(shell.printConfigEtag()).toBe('"v2"');
    expect(shell.printHeaderTitle).toBe('GST Tax Invoice');
    expect(shell.printWatermarkInput).toBe('ORIGINAL');

    // Update & PUT with If-Match + Idempotency-Key
    shell.printOrientation = 'LANDSCAPE';
    shell.printCopies = 3;
    const savePromise = shell.applyPrintConfigModal();
    const putCfg = httpMock.expectOne(
      (r) => r.method === 'PUT' && r.url.endsWith(`/companies/${CID}/print-config`),
    );
    expect(putCfg.request.headers.get('If-Match')).toBe('"v2"');
    expect(putCfg.request.headers.get('Idempotency-Key')).toBeTruthy();
    expect(putCfg.request.body['orientation']).toBe('LANDSCAPE');
    expect(putCfg.request.body['defaultCopies']).toBe(3);
    putCfg.flush(
      {
        ...putCfg.request.body,
        companyId: CID,
        versionNo: 3,
      },
      { headers: { ETag: '"v3"' } },
    );
    expect(await savePromise).toBe(true);
    expect(shell.printConfigVersionNo()).toBe(3);
    expect(shell.printConfigModalOpen()).toBe(false);

    // 412 Stale ETag conflict surfaces reload button cleanly
    shell.openPrintConfigModal();
    httpMock
      .expectOne((r) => r.method === 'GET' && r.url.endsWith(`/companies/${CID}/print-config`))
      .flush({ companyId: CID, versionNo: 3, paperSize: 'A4', orientation: 'LANDSCAPE', defaultCopies: 3 }, { headers: { ETag: '"v3"' } });
    await flushTicks();

    const stalePromise = shell.applyPrintConfigModal();
    const putStale = httpMock.expectOne(
      (r) => r.method === 'PUT' && r.url.endsWith(`/companies/${CID}/print-config`),
    );
    putStale.flush({ detail: 'Version mismatch' }, { status: 412, statusText: 'Precondition Failed' });
    expect(await stalePromise).toBe(false);
    shellFixture.detectChanges();
    expect(shell.printConfigStaleConflict()).toBe(true);
    expect(shellFixture.nativeElement.querySelector('[data-testid="print-config-reload-btn"]')).not.toBeNull();

    // 422 Invalid logo URI surfaces validation error cleanly
    shell.printLogoUriInput = 'https://cdn.evil.example/logo.png';
    const invalidPromise = shell.applyPrintConfigModal();
    const putInvalid = httpMock.expectOne(
      (r) => r.method === 'PUT' && r.url.endsWith(`/companies/${CID}/print-config`),
    );
    putInvalid.flush(
      { detail: 'Logo must be a local PNG or SVG data URI.' },
      { status: 422, statusText: 'Unprocessable Entity' },
    );
    expect(await invalidPromise).toBe(false);
    shellFixture.detectChanges();
    expect(shell.printConfigError()).toContain('PNG or SVG');
    shell.closePrintConfigModal();
    shellFixture.destroy();

    // Verify AccountBooks, Exceptions, Statistics, BillsAgeing & CashFlow/FundsFlow emit EXACT PDF slugs (NEVER 'trial-balance'!)
    const abFixture = TestBed.createComponent(AccountBooksAndExceptionsComponent);
    abFixture.componentRef.setInput('initialMode', 'ACCOUNT_BOOKS');
    abFixture.componentRef.setInput('initialBookType', 'LEDGER_VOUCHERS');
    abFixture.detectChanges();
    httpMock.expectOne((r) => r.url.includes('/reports/account-books')).flush({
      bookType: 'LEDGER_VOUCHERS',
      fromDate: '2025-04-01',
      toDate: '2026-03-31',
      monthlySummary: [],
      voucherRows: [],
    });
    await flushTicks();

    // Ctrl+P opens report.output modal, [E] exports /reports/ledger/pdf
    shortcutRegistry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'p', code: 'KeyP', ctrlKey: true }));
    abFixture.detectChanges();
    expect(abFixture.componentInstance.outputModalOpen()).toBe(true);
    shortcutRegistry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'e', code: 'KeyE' }));
    shortcutRegistry.recordKeyUp(new KeyboardEvent('keyup', { key: 'e', code: 'KeyE' }));
    httpMock
      .expectOne((r) => r.method === 'POST' && r.url.endsWith(`/companies/${CID}/reports/ledger/pdf`))
      .flush(new Blob(['%PDF-1.7 ledger'], { type: 'application/pdf' }));
    await flushTicks();

    // Switch to EXCEPTIONS -> exports /reports/exceptions/pdf
    abFixture.componentInstance.switchMode('EXCEPTIONS');
    httpMock.expectOne((r) => r.url.includes('/reports/exceptions')).flush({ rows: [] });
    await flushTicks();
    const excPdf = abFixture.componentInstance.exportPdf();
    httpMock
      .expectOne((r) => r.method === 'POST' && r.url.endsWith(`/companies/${CID}/reports/exceptions/pdf`))
      .flush(new Blob(['%PDF-1.7 exceptions'], { type: 'application/pdf' }));
    await excPdf;

    // Switch to STATISTICS -> exports /reports/statistics/pdf (and Print [P] calls printReportPdf!)
    abFixture.componentInstance.switchMode('STATISTICS');
    httpMock.expectOne((r) => r.url.includes('/reports/statistics')).flush({
      voucherTypeCounts: [],
      masterCounts: [],
    });
    await flushTicks();
    const statPrint = abFixture.componentInstance.printPdf();
    httpMock
      .expectOne((r) => r.method === 'POST' && r.url.endsWith(`/companies/${CID}/reports/statistics/pdf`))
      .flush(new Blob(['%PDF-1.7 statistics'], { type: 'application/pdf' }));
    await statPrint;
    expect(reportsService.lastPrintedPdfFilename).toContain('statistics_');
    abFixture.destroy();

    // BillsAgeing Ctrl+P routes through report.output -> bills-receivable / bills-payable slug
    const ageFixture = TestBed.createComponent(BillsAgeingComponent);
    ageFixture.componentRef.setInput('initialType', 'PAYABLES');
    ageFixture.detectChanges();
    httpMock.expectOne((r) => r.url.includes('/reports/ageing')).flush({
      type: 'PAYABLES',
      asOfDate: '2026-03-31',
      bills: [],
    });
    await flushTicks();
    ageFixture.detectChanges();
    shortcutRegistry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'p', code: 'KeyP', ctrlKey: true }));
    ageFixture.detectChanges();
    expect(ageFixture.componentInstance.outputModalOpen()).toBe(true);
    shortcutRegistry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'e', code: 'KeyE' }));
    shortcutRegistry.recordKeyUp(new KeyboardEvent('keyup', { key: 'e', code: 'KeyE' }));
    httpMock
      .expectOne((r) => r.method === 'POST' && r.url.endsWith(`/companies/${CID}/reports/bills-payable/pdf`))
      .flush(new Blob(['%PDF-1.7 payables'], { type: 'application/pdf' }));
    await flushTicks();
    ageFixture.destroy();
  });

  // ---------------------------------------------------------------------------
  // GAP-W5-WEB-003: Live Comparative/Auto Columns, Single-Row Shift+Enter, Space+Alt+R ExactDecimal, P&L Ctrl+H/F7, Full Ctrl+B
  // ---------------------------------------------------------------------------
  it('GAP-W5-WEB-003: loads real live comparative columns on BS/P&L/TB, explodes single row on Shift+Enter, recomputes ExactDecimal subtotals on Space+Alt+R/U/Ctrl+U, supports P&L Ctrl+H/F7 & full Ctrl+B', async () => {
    // 1. Balance Sheet: live Alt+C comparative column + single-row Shift+Enter + Space/Alt+R ExactDecimal recompute + Ctrl+B Basis
    const bsFixture = TestBed.createComponent(BalanceSheetComponent);
    bsFixture.detectChanges();
    httpMock
      .expectOne((r) => r.url.endsWith(`/companies/${CID}/reports/balance-sheet`))
      .flush({
        asOfDate: '2026-03-31',
        format: 'HORIZONTAL',
        liabilityLines: [
          {
            id: 'grp-cap',
            lineType: 'GROUP',
            name: 'Capital Account',
            amount: '300000.00',
            groupId: 'grp-cap',
            children: [{ id: 'led-cap', lineType: 'LEDGER', name: 'Owner Capital', amount: '300000.00' }],
          },
          {
            id: 'grp-cl',
            lineType: 'GROUP',
            name: 'Current Liabilities',
            amount: '200000.00',
            groupId: 'grp-cl',
            children: [{ id: 'led-gst', lineType: 'LEDGER', name: 'Output GST', amount: '200000.00' }],
          },
        ],
        assetLines: [
          { id: 'grp-fa', lineType: 'GROUP', name: 'Fixed Assets', amount: '500000.00', groupId: 'grp-fa', children: [] },
        ],
        totalLiabilities: '500000.00',
        totalAssets: '500000.00',
        differenceAmount: '0.00',
        isBalanced: true,
      });
    await flushTicks();
    bsFixture.detectChanges();

    const bs = bsFixture.componentInstance;

    // Single-row Shift+Enter explodes ONLY Capital Account (leaving Current Liabilities collapsed!)
    bs.selectedKey.set('L:grp-cap');
    shortcutRegistry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'Enter', shiftKey: true }));
    bsFixture.detectChanges();
    expect(bs.detailedMode()).toBe(false);
    expect(bs.explodedRowKeys().has('L:grp-cap')).toBe(true);
    expect(bs.explodedRowKeys().has('L:grp-cl')).toBe(false);
    expect(bsFixture.nativeElement.textContent).toContain('Owner Capital');
    expect(bsFixture.nativeElement.textContent).not.toContain('Output GST');

    // Alt+C adds live comparative column (real API call, non-zero value!)
    shortcutRegistry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'c', code: 'KeyC', altKey: true }));
    bsFixture.detectChanges();
    expect(bs.columnModalOpen()).toBe(true);
    const compPromise = bs.onComparativeColumnSubmitted({
      id: 'comp-prior',
      label: 'Prior FY (31-Mar-2025)',
      fromDate: '2024-04-01',
      toDate: '2025-03-31',
      asOfDate: '2025-03-31',
      includeOptional: false,
      includePostDated: false,
    });
    const compReq = httpMock.expectOne(
      (r) =>
        r.url.endsWith(`/companies/${CID}/reports/balance-sheet`) &&
        r.params.get('asOfDate') === '2025-03-31',
    );
    compReq.flush({
      asOfDate: '2025-03-31',
      format: 'HORIZONTAL',
      liabilityLines: [
        { id: 'grp-cap', lineType: 'GROUP', name: 'Capital Account', amount: '250000.00', children: [] },
        { id: 'grp-cl', lineType: 'GROUP', name: 'Current Liabilities', amount: '150000.00', children: [] },
      ],
      assetLines: [
        { id: 'grp-fa', lineType: 'GROUP', name: 'Fixed Assets', amount: '400000.00', children: [] },
      ],
      totalLiabilities: '400000.00',
      totalAssets: '400000.00',
      differenceAmount: '0.00',
      isBalanced: true,
    });
    await compPromise;
    bsFixture.detectChanges();
    expect(bs.comparativeColumns().length).toBe(1);
    expect(bsFixture.nativeElement.textContent).toContain('2,50,000.00');

    // Alt+R hides Capital Account -> totalLiabilities recomputes via ExactDecimal from 5,00,000.00 -> 2,00,000.00!
    bs.selectedKey.set('L:grp-cap');
    bs.removeSelectedLine();
    bsFixture.detectChanges();
    expect(bs.effectiveTotals().totalLiabilities).toBe('200000.00');
    expect(bsFixture.nativeElement.querySelector('[data-testid="bs-total-liabilities"]')?.textContent).toContain('2,00,000.00');

    // Ctrl+U restores all hidden lines back to 5,00,000.00
    bs.restoreAllRemovedLines();
    bsFixture.detectChanges();
    expect(bs.effectiveTotals().totalLiabilities).toBe('500000.00');

    // Ctrl+B sends includeOptional=true, includePostDated=true, roundingScale=LAKHS
    bs.applyBasisSettings({
      includeOptional: true,
      includePostDated: true,
      roundingScale: 'LAKHS',
      format: 'HORIZONTAL',
    });
    const basisReq = httpMock.expectOne(
      (r) =>
        r.url.endsWith(`/companies/${CID}/reports/balance-sheet`) &&
        r.params.get('includeOptional') === 'true' &&
        r.params.get('includePostDated') === 'true' &&
        r.params.get('roundingScale') === 'LAKHS',
    );
    basisReq.flush({
      asOfDate: '2026-03-31',
      format: 'HORIZONTAL',
      liabilityLines: [],
      assetLines: [],
      totalLiabilities: '5.00',
      totalAssets: '5.00',
      differenceAmount: '0.00',
      isBalanced: true,
    });
    await flushTicks();
    bsFixture.destroy();

    // 2. Profit & Loss: Alt+C opens Comparative Column Modal (NOT detailedMode!), Ctrl+H Vertical, F7 Show % of Sales
    const pnlFixture = TestBed.createComponent(ProfitAndLossComponent);
    pnlFixture.detectChanges();
    httpMock
      .expectOne((r) => r.url.endsWith(`/companies/${CID}/reports/profit-and-loss`))
      .flush({
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        format: 'HORIZONTAL',
        openingStock: '0.00',
        closingStock: '0.00',
        tradingDebitLines: [
          { id: 'grp-pur', lineType: 'GROUP', name: 'Purchase Accounts', amount: '60000.00', pctOfSales: '60.00', children: [] },
        ],
        tradingCreditLines: [
          { id: 'grp-sal', lineType: 'GROUP', name: 'Sales Accounts', amount: '100000.00', pctOfSales: '100.00', children: [] },
        ],
        grossProfit: '40000.00',
        grossLoss: '0.00',
        pnlDebitLines: [
          { id: 'grp-ie', lineType: 'GROUP', name: 'Indirect Expenses', amount: '10000.00', pctOfSales: '10.00', children: [] },
        ],
        pnlCreditLines: [],
        netProfit: '30000.00',
        netLoss: '0.00',
        tradingTotal: '100000.00',
        pnlTotal: '40000.00',
      });
    await flushTicks();
    pnlFixture.detectChanges();

    const pnl = pnlFixture.componentInstance;
    expect(pnl.detailedMode()).toBe(false);

    // Alt+C opens Comparative Column modal and does NOT flip detailedMode!
    shortcutRegistry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'c', code: 'KeyC', altKey: true }));
    pnlFixture.detectChanges();
    expect(pnl.columnModalOpen()).toBe(true);
    expect(pnl.detailedMode()).toBe(false);
    pnl.columnModalOpen.set(false);
    pnlFixture.detectChanges();

    // F7 toggles Show Percentages (% of Sales)
    shortcutRegistry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'F7', code: 'F7' }));
    pnlFixture.detectChanges();
    expect(pnl.showPercentages()).toBe(true);
    expect(pnlFixture.nativeElement.textContent).toContain('60.00%');

    // Ctrl+H toggles Horizontal -> Vertical
    shortcutRegistry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'h', code: 'KeyH', ctrlKey: true }));
    httpMock
      .expectOne(
        (r) =>
          r.url.endsWith(`/companies/${CID}/reports/profit-and-loss`) &&
          r.params.get('format') === 'VERTICAL',
      )
      .flush({
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        format: 'VERTICAL',
        tradingDebitLines: [],
        tradingCreditLines: [],
        pnlDebitLines: [],
        pnlCreditLines: [],
        grossProfit: '40000.00',
        grossLoss: '0.00',
        netProfit: '30000.00',
        netLoss: '0.00',
        tradingTotal: '100000.00',
        pnlTotal: '40000.00',
      });
    await flushTicks();
    pnlFixture.detectChanges();
    expect(pnl.format()).toBe('VERTICAL');
    pnlFixture.destroy();

    // 3. Trial Balance: hiding child ledger in detailed mode deducts child from parent group & grand total via ExactDecimal!
    const tbFixture = TestBed.createComponent(TrialBalanceComponent);
    tbFixture.detectChanges();
    httpMock
      .expectOne((r) => r.url.endsWith(`/companies/${CID}/reports/trial-balance`))
      .flush({
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        groupRows: [
          {
            groupId: 'grp-exp',
            groupName: 'Indirect Expenses',
            nature: 'EXPENSES',
            depthLevel: 0,
            openingDebit: '0.00',
            openingCredit: '0.00',
            periodDebit: '25000.00',
            periodCredit: '0.00',
            closingDebit: '25000.00',
            closingCredit: '0.00',
            children: [],
            ledgers: [
              {
                ledgerId: 'led-rent',
                ledgerName: 'Office Rent',
                groupId: 'grp-exp',
                groupName: 'Indirect Expenses',
                openingDebit: '0.00',
                openingCredit: '0.00',
                periodDebit: '15000.00',
                periodCredit: '0.00',
                closingDebit: '15000.00',
                closingCredit: '0.00',
              },
              {
                ledgerId: 'led-power',
                ledgerName: 'Electricity',
                groupId: 'grp-exp',
                groupName: 'Indirect Expenses',
                openingDebit: '0.00',
                openingCredit: '0.00',
                periodDebit: '10000.00',
                periodCredit: '0.00',
                closingDebit: '10000.00',
                closingCredit: '0.00',
              },
            ],
          },
        ],
        ledgerRows: [],
        totalOpeningDebit: '0.00',
        totalOpeningCredit: '0.00',
        totalPeriodDebit: '25000.00',
        totalPeriodCredit: '0.00',
        totalClosingDebit: '25000.00',
        totalClosingCredit: '0.00',
        isBalanced: true,
      });
    await flushTicks();
    tbFixture.detectChanges();

    const tb = tbFixture.componentInstance;
    tb.toggleDetailed();
    tbFixture.detectChanges();
    // Hide child ledger Office Rent (15,000.00) -> Indirect Expenses group & Grand Total BOTH drop to 10,000.00!
    const rentIdx = tb.displayRows().findIndex((r) => r.id === 'led-rent');
    tb.selectedIndex.set(rentIdx);
    tb.removeSelectedRow();
    tbFixture.detectChanges();
    const expRow = tb.displayRows().find((r) => r.id === 'grp-exp');
    expect(expRow?.closingDebit).toBe('10000.00');
    expect(tb.effectiveTotals().totalClosingDebit).toBe('10000.00');
    tbFixture.destroy();
  });

  // ---------------------------------------------------------------------------
  // GAP-W5-WEB-004: Funds Flow, Cost Centres, Ratios (6 New Metrics), Exceptions & Statistics Drill-Down, Account Books F4/F6/F8
  // ---------------------------------------------------------------------------
  it('GAP-W5-WEB-004: wires Funds Flow & Cost Centres routes/Gateway/reports, Ratios 6 new metrics + drill-down, Exceptions POST_DATED_VOUCHERS + non-voucher drill-down, Statistics drill-down, & Account Books F8 Columnar', async () => {
    // 1. Routes, Go To, and Gateway D -> S -> C / D -> F / D -> A -> L verification
    const reportRoutes = APP_ROUTES.find((r) => r.path === 'app')
      ?.children?.find((c) => c.path === 'reports')
      ?.children?.map((c) => c.path);
    expect(reportRoutes).toContain('funds-flow');
    expect(reportRoutes).toContain('cost-centres');
    expect(GOTO_DESTINATIONS.some((d) => d.route === '/app/reports/funds-flow')).toBe(true);
    expect(GOTO_DESTINATIONS.some((d) => d.route === '/app/reports/cost-centres')).toBe(true);

    const displayMenu = GATEWAY_MENU_ITEMS.find((i) => i.key === 'D')?.children ?? [];
    expect(displayMenu.find((n) => n.key === 'F')?.route).toBe('/app/reports/funds-flow');
    expect(displayMenu.find((n) => n.key === '3')?.route).toBe('/app/reports/schedule-iii');
    const stmtsOfAcc = displayMenu.find((n) => n.key === 'S')?.children ?? [];
    expect(stmtsOfAcc.find((n) => n.key === 'C')?.route).toBe('/app/reports/cost-centres');
    expect(stmtsOfAcc.find((n) => n.key === 'L')?.route).toBe('/app/reports/bills-receivable?view=LEDGER');
    expect(stmtsOfAcc.find((n) => n.key === 'G')?.route).toBe('/app/reports/bills-receivable?view=GROUP');
    const accBooks = displayMenu.find((n) => n.key === 'A')?.children ?? [];
    expect(accBooks.find((n) => n.key === 'L')?.route).toBe('/app/reports/account-books?bookType=LEDGER_VOUCHERS');

    // 2. Funds Flow & Ratios (all 6 new metrics + keyboard drill-down)
    const cfrFixture = TestBed.createComponent(CashFlowAndRatiosComponent);
    cfrFixture.componentRef.setInput('initialTab', 'FUNDS_FLOW');
    cfrFixture.detectChanges();
    httpMock
      .expectOne((r) => r.url.endsWith(`/companies/${CID}/reports/funds-flow`))
      .flush({
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        openingWorkingCapital: '100000.00',
        closingWorkingCapital: '145000.00',
        workingCapitalChange: '45000.00',
        fundsFromOperations: '65000.00',
        totalSources: '65000.00',
        totalApplications: '65000.00',
        differenceAmount: '0.00',
        isBalanced: true,
        sourcesOfFunds: [
          { id: 'src-ffo', side: 'SOURCE', particulars: 'Funds From Operations', amount: '65000.00', groupId: 'grp-pnl' },
        ],
        applicationOfFunds: [
          { id: 'app-fa', side: 'APPLICATION', particulars: 'Fixed Assets Addition', amount: '20000.00', groupId: 'grp-fa' },
          { id: 'app-wc', side: 'APPLICATION', particulars: 'Increase in Working Capital', amount: '45000.00', groupId: null },
        ],
        workingCapitalLines: [],
        monthlySummary: [],
      });
    await flushTicks();
    cfrFixture.detectChanges();
    expect(cfrFixture.nativeElement.textContent).toContain('Funds From Operations');
    expect(cfrFixture.nativeElement.textContent).toContain('1,45,000.00');

    // Switch to RATIOS -> verify 6 new Tally 7.2 ratio metrics & keyboard Enter drill-down
    cfrFixture.componentInstance.switchTab('RATIOS');
    httpMock
      .expectOne((r) => r.url.endsWith(`/companies/${CID}/reports/ratios`))
      .flush({
        workingCapital: '145000.00',
        cashInHand: '25000.00',
        bankAccounts: '120000.00',
        bankOdAc: '15000.00',
        sundryDebtors: '80000.00',
        debtorsDueTillToday: '42000.00',
        sundryCreditors: '60000.00',
        creditorsDueTillToday: '18000.00',
        salesAccounts: '360000.00',
        purchaseAccounts: '215000.00',
        stockInHand: '50000.00',
        netProfit: '144360.00',
        workingCapitalTurnover: '2.49',
        currentRatio: '1.78',
        quickRatio: '1.78',
        debtEquityRatio: '0.25',
        grossProfitPct: '40.10',
        netProfitPct: '40.10',
        operatingCostPct: '59.90',
        returnOnInvestmentPct: '100.00',
        returnOnWorkingCapitalPct: '99.56',
        inventoryTurnover: '4.30',
        receivableTurnoverDays: '81.11',
      });
    await flushTicks();
    cfrFixture.detectChanges();
    const ratiosText = (cfrFixture.nativeElement as HTMLElement).textContent ?? '';
    expect(ratiosText).toContain('15,000.00'); // Bank OD
    expect(ratiosText).toContain('42,000.00'); // Debtors Due Till Today
    expect(ratiosText).toContain('18,000.00'); // Creditors Due Till Today
    expect(ratiosText).toContain('2.49'); // Working Capital Turnover
    expect(ratiosText).toContain('59.90 %'); // Operating Cost %
    expect(ratiosText).toContain('100.00 %'); // Return on Investment %
    cfrFixture.destroy();

    // 3. Cost Centres Analytical Report (4 views + drill-down)
    const ccFixture = TestBed.createComponent(CostCentresReportComponent);
    ccFixture.detectChanges();
    httpMock
      .expectOne(
        (r) =>
          r.url.endsWith(`/companies/${CID}/reports/cost-centres`) &&
          r.params.get('view') === 'CATEGORY_SUMMARY',
      )
      .flush({
        view: 'CATEGORY_SUMMARY',
        title: 'Cost Category Summary',
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        totalDebit: '95000.00',
        totalCredit: '0.00',
        netBalance: '95000.00',
        netSide: 'DR',
        rows: [
          {
            entityId: 'cat-dept',
            rowType: 'CATEGORY',
            name: 'Departments',
            categoryId: 'cat-dept',
            depthLevel: 0,
            voucherCount: 4,
            debitTotal: '95000.00',
            creditTotal: '0.00',
            closingBalance: '95000.00',
            closingSide: 'DR',
            children: [
              {
                entityId: 'cc-eng',
                rowType: 'COST_CENTRE',
                name: 'Engineering',
                categoryId: 'cat-dept',
                costCentreId: 'cc-eng',
                depthLevel: 1,
                voucherCount: 4,
                debitTotal: '95000.00',
                creditTotal: '0.00',
                closingBalance: '95000.00',
                closingSide: 'DR',
                children: [],
              },
            ],
          },
        ],
        voucherRows: [],
      });
    await flushTicks();
    ccFixture.detectChanges();
    expect(ccFixture.nativeElement.textContent).toContain('Departments');
    ccFixture.componentInstance.switchView('COST_CENTRE_BREAKUP');
    httpMock
      .expectOne(
        (r) =>
          r.url.endsWith(`/companies/${CID}/reports/cost-centres`) &&
          r.params.get('view') === 'COST_CENTRE_BREAKUP',
      )
      .flush({
        view: 'COST_CENTRE_BREAKUP',
        title: 'Cost Centre Break-up',
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        totalDebit: '95000.00',
        totalCredit: '0.00',
        netBalance: '95000.00',
        netSide: 'DR',
        rows: [],
        voucherRows: [],
      });
    await flushTicks();
    ccFixture.destroy();

    // 4. Account Books F8 Columnar Register + Exceptions POST_DATED_VOUCHERS & Non-Voucher Drill-Down + Statistics Post-Dated & Drill-Down
    const abFixture = TestBed.createComponent(AccountBooksAndExceptionsComponent);
    abFixture.componentRef.setInput('initialMode', 'ACCOUNT_BOOKS');
    abFixture.componentRef.setInput('initialBookType', 'SALES_REGISTER');
    abFixture.detectChanges();
    httpMock.expectOne((r) => r.url.includes('/reports/account-books')).flush({
      bookType: 'SALES_REGISTER',
      fromDate: '2025-04-01',
      toDate: '2026-03-31',
      totalDebit: '118000.00',
      totalCredit: '118000.00',
      monthlySummary: [],
      voucherRows: [],
    });
    await flushTicks();

    // Press F8 -> triggers columnar=true and renders dynamic columnHeaders & columnAmounts!
    shortcutRegistry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'F8', code: 'F8' }));
    const colReq = httpMock.expectOne(
      (r) =>
        r.url.includes('/reports/account-books') &&
        r.params.get('bookType') === 'SALES_REGISTER' &&
        r.params.get('columnar') === 'true',
    );
    colReq.flush({
      bookType: 'SALES_REGISTER',
      fromDate: '2025-04-01',
      toDate: '2026-03-31',
      columnar: true,
      columnHeaders: ['Sales @ 18%', 'Output CGST', 'Output SGST'],
      columnTotals: { 'Sales @ 18%': '100000.00', 'Output CGST': '9000.00', 'Output SGST': '9000.00' },
      totalDebit: '118000.00',
      totalCredit: '0.00',
      monthlySummary: [],
      voucherRows: [
        {
          id: 'v-col-1',
          voucherId: 'v-col-1',
          rowDate: '2025-05-01',
          particulars: 'Apex Traders',
          voucherTypeName: 'Sales',
          voucherNumber: 'INV/101',
          partyGstin: '29ABCDE1234F1Z5',
          debitAmount: '118000.00',
          creditAmount: '0.00',
          closingBalance: '118000.00',
          columnAmounts: { 'Sales @ 18%': '100000.00', 'Output CGST': '9000.00', 'Output SGST': '9000.00' },
        },
      ],
    });
    await flushTicks();
    abFixture.detectChanges();
    expect(abFixture.nativeElement.querySelector('[data-testid="l3-col-hdr-Output CGST"]')).not.toBeNull();
    expect(abFixture.nativeElement.querySelector('[data-testid="l3-col-tot-Output CGST"]')?.textContent).toContain('9,000.00');

    // Exceptions includes POST_DATED_VOUCHERS (10 types) & drills BILL -> Bills Receivable
    abFixture.componentInstance.switchMode('EXCEPTIONS');
    httpMock.expectOne((r) => r.url.includes('/reports/exceptions')).flush({ rows: [] });
    await flushTicks();
    expect(abFixture.componentInstance.exceptionOptions.some((o) => o.value === 'POST_DATED_VOUCHERS')).toBe(true);

    abFixture.componentInstance.onExceptionTypeChange('OVERDUE_RECEIVABLES');
    httpMock
      .expectOne(
        (r) => r.url.includes('/reports/exceptions') && r.params.get('type') === 'OVERDUE_RECEIVABLES',
      )
      .flush({
        type: 'OVERDUE_RECEIVABLES',
        rows: [
          {
            id: 'bill-exc-1',
            entityId: 'bill-exc-1',
            entityType: 'BILL',
            code: 'INV/OLD/01',
            particulars: 'Apex Traders',
            groupOrCategory: 'Sundry Debtors',
            date: '2025-04-01',
            quantity: '0',
            balanceOrAmount: '42000.00',
            status: 'OVERDUE',
          },
        ],
      });
    await flushTicks();
    abFixture.detectChanges();

    const router = TestBed.inject(Router);
    const navByUrlSpy = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    abFixture.componentInstance.onDocumentKeyDown(new KeyboardEvent('keydown', { key: 'Enter' }));
    expect(navByUrlSpy).toHaveBeenCalledWith('/app/reports/bills-receivable');

    // Statistics shows Post-Dated count & drills Sales row into SALES_REGISTER
    abFixture.componentInstance.switchMode('STATISTICS');
    httpMock.expectOne((r) => r.url.includes('/reports/statistics')).flush({
      fromDate: '2025-04-01',
      toDate: '2026-03-31',
      totalVouchers: 5,
      totalPostDatedVouchers: 2,
      totalMasters: 11,
      voucherTypeCounts: [
        { voucherTypeName: 'Sales', category: 'SALES', postedCount: 3, optionalCount: 0, postDatedCount: 2, cancelledCount: 0, totalCount: 5 },
      ],
      masterCounts: [{ code: 'LEDGER', masterType: 'Ledgers', count: 11, route: '/app/coa' }],
    });
    await flushTicks();
    abFixture.detectChanges();
    expect(abFixture.nativeElement.querySelector('[data-testid="stats-total-postdated"]')?.textContent).toContain('2');
    abFixture.componentInstance.onDocumentKeyDown(new KeyboardEvent('keydown', { key: 'Enter' }));
    httpMock
      .expectOne(
        (r) =>
          r.url.includes('/reports/account-books') &&
          r.params.get('bookType') === 'SALES_REGISTER',
      )
      .flush({ bookType: 'SALES_REGISTER', monthlySummary: [], voucherRows: [] });
    await flushTicks();
    expect(abFixture.componentInstance.mode()).toBe('ACCOUNT_BOOKS');
    expect(abFixture.componentInstance.bookType()).toBe('SALES_REGISTER');
    abFixture.destroy();
  });

  // ---------------------------------------------------------------------------
  // GAP-W5-WEB-005: Schedule III Unmapped/Notes/Excel & Bills Ageing F6 Buckets / F4 Outstandings / On-Account
  // ---------------------------------------------------------------------------
  it('GAP-W5-WEB-005: renders Schedule III unmapped warning + Note drill-down + Alt+E Excel export, and Bills Ageing F6 custom buckets + F4 Ledger Outstandings + On-Account disclosure', async () => {
    // 1. Schedule III
    const s3Fixture = TestBed.createComponent(ScheduleIiiComponent);
    s3Fixture.detectChanges();
    httpMock
      .expectOne((r) => r.url.endsWith(`/companies/${CID}/reports/schedule-iii`))
      .flush({
        asOfDate: '2026-03-31',
        comparativeAsOfDate: '2025-03-31',
        entityFormat: 'DIVISION_I',
        roundingScale: 'UNITS',
        equityAndLiabilities: [
          { noteNumber: '1', label: 'Share Capital', currentAmount: '500000.00', previousAmount: '500000.00', totalRow: false },
        ],
        assets: [
          { noteNumber: '4', label: 'Trade Receivables', currentAmount: '500000.00', previousAmount: '450000.00', totalRow: false },
        ],
        statementOfProfitAndLoss: [
          { noteNumber: '12', label: 'Revenue from Operations', currentAmount: '900000.00', previousAmount: '750000.00', totalRow: false },
        ],
        notes: [
          {
            noteNumber: '4',
            noteTitle: 'Trade Receivables',
            items: [
              {
                name: 'Apex Traders',
                currentAmount: '500000.00',
                previousAmount: '450000.00',
                entityType: 'LEDGER',
                ledgerId: 'led-apex',
              },
            ],
          },
        ],
        unmappedLedgers: [
          {
            ledgerId: 'led-unmapped-1',
            ledgerName: 'Suspense Account',
            groupName: 'Suspense A/c',
            nature: 'ASSETS',
            closingAmount: '12500.00',
            closingSide: 'DR',
          },
        ],
      });
    await flushTicks();
    s3Fixture.detectChanges();

    const s3El = s3Fixture.nativeElement as HTMLElement;
    expect(s3El.querySelector('[data-testid="s3-unmapped-banner"]')?.textContent).toContain('1 Unmapped Ledger');

    // Alt+E triggers Schedule III Excel workbook download
    shortcutRegistry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'e', code: 'KeyE', altKey: true }));
    const xlsxReq = httpMock.expectOne(
      (r) => r.method === 'GET' && r.url.endsWith(`/companies/${CID}/reports/schedule-iii/export-excel`),
    );
    xlsxReq.flush(new Blob(['PK\x03\x04schedule-iii'], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }));
    await flushTicks();
    expect(reportsService.lastExportedExcelFilename).toContain('schedule-iii-');
    expect(reportsService.lastExcelBlobSize).toBeGreaterThan(8);
    s3Fixture.destroy();

    // 2. Bills Ageing: F6 custom buckets + F4 Ledger Outstandings + On-Account disclosure + ExactDecimal recompute
    const ageFixture = TestBed.createComponent(BillsAgeingComponent);
    ageFixture.componentRef.setInput('initialView', 'LEDGER');
    ageFixture.detectChanges();
    httpMock.expectOne((r) => r.url.includes('/reports/ageing')).flush({
      type: 'RECEIVABLES',
      asOfDate: '2026-03-31',
      bills: [],
    });
    await flushTicks();

    // F6 opens Ageing Methods & Custom Buckets modal
    shortcutRegistry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'F6', code: 'F6' }));
    ageFixture.detectChanges();
    expect(ageFixture.componentInstance.bucketsModalOpen()).toBe(true);

    ageFixture.componentInstance.applyBucketsConfig({
      ageingBy: 'BILL_DATE',
      buckets: '0-15,16-45,46-90,90+',
    });
    const customBktReq = httpMock.expectOne(
      (r) =>
        r.url.includes('/reports/ageing') &&
        r.params.get('ageingBy') === 'BILL_DATE' &&
        r.params.get('buckets') === '0-15,16-45,46-90,90+',
    );
    customBktReq.flush({
      type: 'RECEIVABLES',
      asOfDate: '2026-03-31',
      ageingBy: 'BILL_DATE',
      bucketsSpec: '0-15,16-45,46-90,90+',
      bucketDefinitions: [
        { code: '0_15', label: '0 - 15 Days', minDays: 0, maxDaysInclusive: 15 },
        { code: '16_45', label: '16 - 45 Days', minDays: 16, maxDaysInclusive: 45 },
        { code: '46_90', label: '46 - 90 Days', minDays: 46, maxDaysInclusive: 90 },
        { code: 'GT_90', label: '> 90 Days', minDays: 91, maxDaysInclusive: null },
      ],
      dynamicBucketTotals: { '0_15': '10000.00', '16_45': '25000.00', '46_90': '0.00', GT_90: '0.00' },
      totalPendingAmount: '35000.00',
      totalOnAccountAmount: '5000.00',
      netPendingAfterOnAccount: '30000.00',
      onAccountRows: [
        { ledgerId: 'led-apex', partyName: 'Apex Traders', onAccountAmount: '5000.00', side: 'CR' },
      ],
      bills: [
        {
          id: 'b1',
          voucherId: 'v-b1',
          ledgerId: 'led-apex',
          partyName: 'Apex Traders',
          billName: 'INV/10',
          billDate: '2026-03-25',
          dueDate: '2026-04-24',
          ageDays: 6,
          overdueDays: 0,
          bucket: '0_15',
          pendingAmount: '10000.00',
          dynamicBucketAmounts: { '0_15': '10000.00', '16_45': '0.00', '46_90': '0.00', GT_90: '0.00' },
        },
        {
          id: 'b2',
          voucherId: 'v-b2',
          ledgerId: 'led-apex',
          partyName: 'Apex Traders',
          billName: 'INV/02',
          billDate: '2026-03-01',
          dueDate: '2026-03-31',
          ageDays: 30,
          overdueDays: 0,
          bucket: '16_45',
          pendingAmount: '25000.00',
          dynamicBucketAmounts: { '0_15': '0.00', '16_45': '25000.00', '46_90': '0.00', GT_90: '0.00' },
        },
      ],
    });
    await flushTicks();
    ageFixture.detectChanges();

    const ageEl = ageFixture.nativeElement as HTMLElement;
    expect(ageEl.querySelector('[data-testid="ageing-dyn-bkt-0_15"]')?.textContent).toContain('10,000.00');
    expect(ageEl.querySelector('[data-testid="ageing-dyn-bkt-16_45"]')?.textContent).toContain('25,000.00');
    expect(ageEl.querySelector('[data-testid="ageing-on-account-section"]')?.textContent).toContain('5,000.00');
    expect(ageEl.querySelector('[data-testid="ageing-net-pending"]')?.textContent).toContain('30,000.00');

    // Alt+R hides bill b1 (10,000.00) -> dynamic bucket 0_15 drops to 0.00, Total Pending = 25,000.00, Net Pending = 20,000.00!
    ageFixture.componentInstance.selectedIndex.set(0);
    ageFixture.componentInstance.removeSelectedRows();
    ageFixture.detectChanges();
    expect(ageFixture.componentInstance.effectiveDynamicBucketTotals()['0_15']).toBe('0.00');
    expect(ageFixture.componentInstance.effectiveTotalPending()).toBe('25000.00');
    expect(ageFixture.componentInstance.effectiveNetPending()).toBe('20000.00');

    // F4 in LEDGER Outstandings view opens switch-target modal and sends ledgerId=led-apex!
    shortcutRegistry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'F4', code: 'F4' }));
    httpMock.match((r) => r.url.includes('/groups') || r.url.includes('/ledgers')).forEach((r) => r.flush([]));
    await flushTicks();
    ageFixture.detectChanges();
    expect(ageFixture.componentInstance.switchTargetModalOpen()).toBe(true);
    ageFixture.componentInstance.onSwitchTargetSelected({ id: 'led-apex', label: 'Apex Traders', kind: 'LEDGER' });
    httpMock
      .expectOne(
        (r) => r.url.includes('/reports/ageing') && r.params.get('ledgerId') === 'led-apex',
      )
      .flush({ type: 'RECEIVABLES', asOfDate: '2026-03-31', ledgerId: 'led-apex', bills: [] });
    await flushTicks();
    ageFixture.destroy();
  });

  // ---------------------------------------------------------------------------
  // Keyboard Registry Invariants: Zero Same-Scope Collisions & 100% Admitted Wave 5 IDs
  // ---------------------------------------------------------------------------
  it('enforces zero same-scope shortcut collisions and 100% backend-admitted Wave 5 modal contextId & commandId allowlist', () => {
    const seenByScope = new Map<string, string>();
    for (const cmd of shortcutRegistry.commands()) {
      const bindings = [cmd.primaryBinding, ...(cmd.alternateBindings ?? [])];
      for (const binding of bindings) {
        const key = `${cmd.scope}::${binding.toLowerCase()}`;
        expect(seenByScope.has(key), `Duplicate shortcut collision: ${key} (${seenByScope.get(key)} vs ${cmd.id})`).toBe(false);
        seenByScope.set(key, cmd.id);
      }
    }

    const admittedContexts = new Set([
      'print.configure',
      'print.deviceConsole',
      'report.output',
      'report.filters',
      'report.basisOfValues',
      'report.addColumn',
      'report.autoColumn',
      'report.switchTarget',
      'ageing.buckets',
    ]);
    for (const ctx of EXTENDED_MODAL_ACTION_INVENTORY) {
      if (ctx.contextId.startsWith('report.') || ctx.contextId.startsWith('print.') || ctx.contextId === 'ageing.buckets') {
        expect(admittedContexts.has(ctx.contextId)).toBe(true);
      }
    }
  });

  // ---------------------------------------------------------------------------
  // DEFECT-W5-001 [P0]: Zero Double-Scaling on Server-Scaled roundingScale Across All 5 Reports
  // ---------------------------------------------------------------------------
  it('DEFECT-W5-001: renders server-scaled "10.00" (roundingScale=LAKHS) as ₹ 10.00 without double-dividing across TB, BS, P&L, CashFlow/FundsFlow/Ratios, & CostCentres', async () => {
    // 1. Trial Balance
    const tbFixture = TestBed.createComponent(TrialBalanceComponent);
    tbFixture.detectChanges();
    httpMock.expectOne((r) => r.url.endsWith(`/companies/${CID}/reports/trial-balance`)).flush({
      fromDate: '2025-04-01',
      toDate: '2026-03-31',
      roundingScale: 'UNITS',
      groupRows: [],
      ledgerRows: [],
      totalClosingDebit: '0.00',
      totalClosingCredit: '0.00',
      isBalanced: true,
    });
    await flushTicks();
    tbFixture.componentInstance.applyBasisSettings({
      includeOptional: false,
      includePostDated: false,
      roundingScale: 'LAKHS',
    });
    httpMock
      .expectOne(
        (r) =>
          r.url.endsWith(`/companies/${CID}/reports/trial-balance`) &&
          r.params.get('roundingScale') === 'LAKHS',
      )
      .flush({
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        roundingScale: 'LAKHS',
        groupRows: [
          {
            groupId: 'grp-cap',
            groupName: 'Capital Account',
            nature: 'LIABILITIES',
            depthLevel: 0,
            openingDebit: '0.00',
            openingCredit: '0.00',
            periodDebit: '0.00',
            periodCredit: '10.00',
            closingDebit: '0.00',
            closingCredit: '10.00',
            children: [],
            ledgers: [],
          },
          {
            groupId: 'grp-ca',
            groupName: 'Current Assets',
            nature: 'ASSETS',
            depthLevel: 0,
            openingDebit: '0.00',
            openingCredit: '0.00',
            periodDebit: '10.00',
            periodCredit: '0.00',
            closingDebit: '10.00',
            closingCredit: '0.00',
            children: [],
            ledgers: [],
          },
        ],
        ledgerRows: [],
        totalClosingDebit: '10.00',
        totalClosingCredit: '10.00',
        isBalanced: true,
      });
    await flushTicks();
    tbFixture.detectChanges();
    expect(tbFixture.componentInstance.scaleAmount('10.00')).toBe('10.00');
    expect((tbFixture.nativeElement as HTMLElement).textContent).toContain('10.00');
    tbFixture.destroy();

    // 2. Balance Sheet (+ hidden-row ExactDecimal recomputation without double-scaling + client-only MILLIONS)
    const bsFixture = TestBed.createComponent(BalanceSheetComponent);
    bsFixture.detectChanges();
    httpMock.expectOne((r) => r.url.endsWith(`/companies/${CID}/reports/balance-sheet`)).flush({
      asOfDate: '2026-03-31',
      format: 'HORIZONTAL',
      roundingScale: 'UNITS',
      liabilityLines: [],
      assetLines: [],
      totalLiabilities: '1000000.00',
      totalAssets: '1000000.00',
      differenceAmount: '0.00',
      isBalanced: true,
    });
    await flushTicks();
    // Client-only MILLIONS on server UNITS payload divides once: 1000000.00 -> 1.00
    bsFixture.componentInstance.setScaleFactor('MILLIONS');
    expect(bsFixture.componentInstance.scaleAmount('1000000.00')).toBe('1.00');

    bsFixture.componentInstance.applyBasisSettings({
      includeOptional: false,
      includePostDated: false,
      roundingScale: 'LAKHS',
      format: 'HORIZONTAL',
    });
    httpMock
      .expectOne(
        (r) =>
          r.url.endsWith(`/companies/${CID}/reports/balance-sheet`) &&
          r.params.get('roundingScale') === 'LAKHS',
      )
      .flush({
        asOfDate: '2026-03-31',
        format: 'HORIZONTAL',
        roundingScale: 'LAKHS',
        liabilityLines: [
          { id: 'grp-cap', lineType: 'GROUP', name: 'Capital Account', amount: '6.00', children: [] },
          { id: 'grp-cl', lineType: 'GROUP', name: 'Current Liabilities', amount: '4.00', children: [] },
        ],
        assetLines: [
          { id: 'grp-ca', lineType: 'GROUP', name: 'Current Assets', amount: '10.00', children: [] },
        ],
        totalLiabilities: '10.00',
        totalAssets: '10.00',
        differenceAmount: '0.00',
        isBalanced: true,
      });
    await flushTicks();
    bsFixture.detectChanges();
    expect(bsFixture.componentInstance.scaleAmount('10.00')).toBe('10.00');
    expect(
      bsFixture.nativeElement.querySelector('[data-testid="bs-total-assets"]')?.textContent,
    ).toContain('10.00');
    // Hiding Current Liabilities ("4.00") recomputes Total Liabilities to "6.00" (NOT "0.00")
    bsFixture.componentInstance.selectedKey.set('L:grp-cl');
    bsFixture.componentInstance.removeSelectedLine();
    bsFixture.detectChanges();
    expect(
      bsFixture.nativeElement.querySelector('[data-testid="bs-total-liabilities"]')?.textContent,
    ).toContain('6.00');
    bsFixture.destroy();

    // 3. Profit & Loss
    const pnlFixture = TestBed.createComponent(ProfitAndLossComponent);
    pnlFixture.detectChanges();
    httpMock.expectOne((r) => r.url.endsWith(`/companies/${CID}/reports/profit-and-loss`)).flush({
      fromDate: '2025-04-01',
      toDate: '2026-03-31',
      roundingScale: 'UNITS',
      tradingDebitLines: [],
      tradingCreditLines: [],
      pnlDebitLines: [],
      pnlCreditLines: [],
      grossProfit: '0.00',
      grossLoss: '0.00',
      netProfit: '0.00',
      netLoss: '0.00',
    });
    await flushTicks();
    pnlFixture.componentInstance.applyBasisSettings({
      includeOptional: false,
      includePostDated: false,
      roundingScale: 'LAKHS',
      format: 'HORIZONTAL',
    });
    httpMock
      .expectOne(
        (r) =>
          r.url.endsWith(`/companies/${CID}/reports/profit-and-loss`) &&
          r.params.get('roundingScale') === 'LAKHS',
      )
      .flush({
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        roundingScale: 'LAKHS',
        tradingDebitLines: [
          { id: 'grp-pur', lineType: 'GROUP', name: 'Purchase Accounts', amount: '6.00', children: [] },
        ],
        tradingCreditLines: [
          { id: 'grp-sal', lineType: 'GROUP', name: 'Sales Accounts', amount: '10.00', children: [] },
        ],
        pnlDebitLines: [],
        pnlCreditLines: [],
        grossProfit: '4.00',
        grossLoss: '0.00',
        netProfit: '4.00',
        netLoss: '0.00',
        tradingTotal: '10.00',
        pnlTotal: '4.00',
      });
    await flushTicks();
    pnlFixture.detectChanges();
    expect(pnlFixture.componentInstance.scaleAmount('10.00')).toBe('10.00');
    expect((pnlFixture.nativeElement as HTMLElement).textContent).toContain('10.00');
    pnlFixture.destroy();

    // 4. Cash Flow & Ratios
    const cfrFixture = TestBed.createComponent(CashFlowAndRatiosComponent);
    cfrFixture.componentRef.setInput('initialTab', 'CASH_FLOW');
    cfrFixture.detectChanges();
    httpMock.expectOne((r) => r.url.endsWith(`/companies/${CID}/reports/cash-flow`)).flush({
      fromDate: '2025-04-01',
      toDate: '2026-03-31',
      roundingScale: 'UNITS',
      openingCashAndBank: '0.00',
      closingCashAndBank: '0.00',
      netOperatingCashFlow: '0.00',
      investingCashFlow: '0.00',
      financingCashFlow: '0.00',
      netCashMovement: '0.00',
      activities: [],
      monthlySummary: [],
    });
    await flushTicks();
    cfrFixture.componentInstance.applyBasisSettings({
      includeOptional: false,
      includePostDated: false,
      roundingScale: 'LAKHS',
    });
    httpMock
      .expectOne(
        (r) =>
          r.url.endsWith(`/companies/${CID}/reports/cash-flow`) &&
          r.params.get('roundingScale') === 'LAKHS',
      )
      .flush({
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        roundingScale: 'LAKHS',
        openingCashAndBank: '10.00',
        closingCashAndBank: '10.00',
        netOperatingCashFlow: '10.00',
        investingCashFlow: '0.00',
        financingCashFlow: '0.00',
        netCashMovement: '10.00',
        activities: [
          { category: 'OPERATING', particulars: 'Cash Sales', inflow: '10.00', outflow: '0.00', netFlow: '10.00' },
        ],
        monthlySummary: [],
      });
    await flushTicks();
    cfrFixture.detectChanges();
    expect(cfrFixture.componentInstance.scaleAmount('10.00')).toBe('10.00');
    expect((cfrFixture.nativeElement as HTMLElement).textContent).toContain('10.00');
    cfrFixture.destroy();

    // 5. Cost Centres Report
    const ccFixture = TestBed.createComponent(CostCentresReportComponent);
    ccFixture.detectChanges();
    httpMock.expectOne((r) => r.url.endsWith(`/companies/${CID}/reports/cost-centres`)).flush({
      view: 'CATEGORY_SUMMARY',
      title: 'Cost Category Summary',
      fromDate: '2025-04-01',
      toDate: '2026-03-31',
      roundingScale: 'UNITS',
      totalDebit: '0.00',
      totalCredit: '0.00',
      netBalance: '0.00',
      netSide: 'DR',
      rows: [],
      voucherRows: [],
    });
    await flushTicks();
    ccFixture.componentInstance.applyBasisSettings({
      includeOptional: false,
      includePostDated: false,
      roundingScale: 'LAKHS',
    });
    httpMock
      .expectOne(
        (r) =>
          r.url.endsWith(`/companies/${CID}/reports/cost-centres`) &&
          r.params.get('roundingScale') === 'LAKHS',
      )
      .flush({
        view: 'CATEGORY_SUMMARY',
        title: 'Cost Category Summary',
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        roundingScale: 'LAKHS',
        totalDebit: '10.00',
        totalCredit: '0.00',
        netBalance: '10.00',
        netSide: 'DR',
        rows: [
          {
            entityId: 'cat-1',
            rowType: 'CATEGORY',
            name: 'Engineering',
            depthLevel: 0,
            voucherCount: 1,
            debitTotal: '10.00',
            creditTotal: '0.00',
            closingBalance: '10.00',
            closingSide: 'DR',
            children: [],
          },
        ],
        voucherRows: [],
      });
    await flushTicks();
    ccFixture.detectChanges();
    expect(ccFixture.componentInstance.scaleAmount('10.00')).toBe('10.00');
    expect((ccFixture.nativeElement as HTMLElement).textContent).toContain('10.00');
    ccFixture.destroy();
  });

  // ---------------------------------------------------------------------------
  // DEFECT-W5-002 & DEFECT-W5-004 [P1]: Explicit "" Clear on Optional PrintConfig Fields + LEGAL Paper & 1..20 Copies
  // ---------------------------------------------------------------------------
  it('DEFECT-W5-002 & DEFECT-W5-004: sends explicit "" when clearing watermark/logo/bank/terms/footer and round-trips LEGAL paper & defaultCopies=15 cleanly', async () => {
    const shellFixture = TestBed.createComponent(ErpShellComponent);
    shellFixture.detectChanges();
    httpMock.match((r) => !r.url.includes('/print-config')).forEach((r) => r.flush([]));
    await flushTicks();

    const shell = shellFixture.componentInstance;
    shell.openPrintConfigModal();
    shellFixture.detectChanges();

    httpMock
      .expectOne((r) => r.method === 'GET' && r.url.endsWith(`/companies/${CID}/print-config`))
      .flush(
        {
          companyId: CID,
          paperSize: 'LEGAL',
          orientation: 'PORTRAIT',
          defaultCopies: 15,
          invoiceTitle: 'Tax Invoice',
          purchaseOrderTitle: 'Purchase Order',
          accentColorHex: '#008D87',
          watermarkText: 'CONFIDENTIAL',
          companyLogoDataUri: 'data:image/png;base64,iVBORw0KGgo=',
          showCompanyLogo: true,
          showBankDetails: true,
          showHsnSummary: true,
          showAmountInWords: true,
          showSignedQr: true,
          showGstinPan: true,
          showNarration: true,
          bankDetailsOverride: 'SBI Main Branch',
          termsAndConditions: 'Net 30 Days',
          declarationText: 'Certified true.',
          authorizedSignatoryLabel: 'Authorised Signatory',
          footerNote: 'Thank you',
          versionNo: 4,
        },
        { headers: { ETag: '"v4"' } },
      );
    await flushTicks();
    shellFixture.detectChanges();

    // DEFECT-W5-004: LEGAL and defaultCopies=15 preserved without clobbering!
    expect(shell.printPaperSize).toBe('LEGAL');
    expect(shell.printCopies).toBe(15);
    const selectEl = shellFixture.nativeElement.querySelector(
      '[data-testid="print-paper-size-select"]',
    ) as HTMLSelectElement;
    expect(Array.from(selectEl.options).some((opt) => opt.value === 'LEGAL')).toBe(true);
    const copiesEl = shellFixture.nativeElement.querySelector(
      '[data-testid="print-copies-input"]',
    ) as HTMLInputElement;
    expect(copiesEl.getAttribute('max')).toBe('20');

    // DEFECT-W5-002: Clear optional fields -> PUT must send explicit "" (NEVER null!)
    shell.clearPrintLogo();
    shell.printWatermarkInput = '';
    shell.printBankOverrideInput = '';
    shell.printTermsInput = '';
    shell.printFooterNoteInput = '';

    const savePromise = shell.applyPrintConfigModal();
    const putReq = httpMock.expectOne(
      (r) => r.method === 'PUT' && r.url.endsWith(`/companies/${CID}/print-config`),
    );
    expect(putReq.request.body['paperSize']).toBe('LEGAL');
    expect(putReq.request.body['defaultCopies']).toBe(15);
    expect(putReq.request.body['watermarkText']).toBe('');
    expect(putReq.request.body['companyLogoDataUri']).toBe('');
    expect(putReq.request.body['bankDetailsOverride']).toBe('');
    expect(putReq.request.body['termsAndConditions']).toBe('');
    expect(putReq.request.body['footerNote']).toBe('');

    putReq.flush(
      {
        ...putReq.request.body,
        companyId: CID,
        watermarkText: null,
        companyLogoDataUri: null,
        bankDetailsOverride: null,
        termsAndConditions: null,
        footerNote: null,
        versionNo: 5,
      },
      { headers: { ETag: '"v5"' } },
    );
    expect(await savePromise).toBe(true);
    expect(shell.loadedPrintConfig()?.paperSize).toBe('LEGAL');
    expect(shell.loadedPrintConfig()?.defaultCopies).toBe(15);
    expect(shell.loadedPrintConfig()?.watermarkText).toBeNull();
    expect(shell.loadedPrintConfig()?.companyLogoDataUri).toBeNull();
    shellFixture.destroy();
  });

  // ---------------------------------------------------------------------------
  // DEFECT-W5-003 [P1]: Query-Param Clean Splitting & Route Normalization in Statistics & Ratios Drill-Down
  // ---------------------------------------------------------------------------
  it('DEFECT-W5-003: splits route path and queryParams cleanly in Statistics master drill-down and normalizes Ratio drill-down routes', async () => {
    const router = TestBed.inject(Router);
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    // 1. Statistics standalone drill-down: "/app/masters/cost-centres?tab=categories" -> path + { queryParams: { tab: 'categories' } }
    const abFixture = TestBed.createComponent(AccountBooksAndExceptionsComponent);
    abFixture.componentRef.setInput('initialMode', 'STATISTICS');
    abFixture.detectChanges();
    httpMock.expectOne((r) => r.url.includes('/reports/statistics')).flush({
      fromDate: '2025-04-01',
      toDate: '2026-03-31',
      totalVouchers: 0,
      totalMasters: 2,
      voucherTypeCounts: [],
      masterCounts: [
        {
          code: 'COST_CATEGORIES',
          masterType: 'Cost Categories',
          count: 2,
          route: '/app/masters/cost-centres?tab=categories',
        },
      ],
    });
    await flushTicks();
    abFixture.detectChanges();

    abFixture.componentInstance.drillStatisticsMaster({
      code: 'COST_CATEGORIES',
      masterType: 'Cost Categories',
      count: 2,
      route: '/app/masters/cost-centres?tab=categories',
    });
    expect(navSpy).toHaveBeenCalledWith(['/app/masters/cost-centres'], {
      queryParams: { tab: 'categories' },
    });

    // Embedded overlay mode splits route + params cleanly without leaking ?tab=categories into frame.route!
    abFixture.componentRef.setInput('embeddedOverlay', true);
    abFixture.detectChanges();
    abFixture.componentInstance.drillStatisticsMaster({
      code: 'COST_CATEGORIES',
      masterType: 'Cost Categories',
      count: 2,
      route: '/app/masters/cost-centres?tab=categories',
    });
    expect(navStack.topFrame()?.route).toBe('/app/masters/cost-centres');
    expect(navStack.topFrame()?.params['tab']).toBe('categories');
    abFixture.destroy();

    // 2. Ratios drill-down normalizes legacy /app/inventory/stock-summary & /app/reports/bills-ageing?type=PAYABLES cleanly!
    navStack.clear();
    const cfrFixture = TestBed.createComponent(CashFlowAndRatiosComponent);
    cfrFixture.componentRef.setInput('initialTab', 'RATIOS');
    cfrFixture.detectChanges();
    httpMock.expectOne((r) => r.url.endsWith(`/companies/${CID}/reports/ratios`)).flush({
      workingCapital: '1000.00',
      cashInHand: '500.00',
      bankAccounts: '500.00',
      sundryDebtors: '100.00',
      sundryCreditors: '100.00',
      salesAccounts: '1000.00',
      purchaseAccounts: '500.00',
      stockInHand: '200.00',
      netProfit: '500.00',
      currentRatio: '2.00',
      quickRatio: '1.50',
      debtEquityRatio: '0.20',
      grossProfitPct: '50.00',
      netProfitPct: '50.00',
      returnOnWorkingCapitalPct: '50.00',
      inventoryTurnover: '2.50',
      receivableTurnoverDays: '36.50',
      items: [
        {
          code: 'STOCK_IN_HAND',
          label: 'Stock-in-Hand',
          side: 'LEFT',
          value: '200.00',
          unit: 'INR',
          groupId: null,
          route: '/app/inventory/stock-summary',
        },
        {
          code: 'SUNDRY_CREDITORS',
          label: 'Sundry Creditors',
          side: 'LEFT',
          value: '100.00',
          unit: 'INR',
          groupId: null,
          route: '/app/reports/bills-ageing?type=PAYABLES&view=LEDGER',
        },
      ],
    });
    await flushTicks();
    cfrFixture.detectChanges();

    const stockRow = cfrFixture.componentInstance
      .visibleRatioLeftRows()
      .find((r) => r.code === 'stock-in-hand');
    expect(stockRow?.route).toBe('/app/reports/stock-summary');
    cfrFixture.componentInstance.drillNavRow(stockRow!);
    expect(navStack.topFrame()?.route).toBe('/app/reports/stock-summary');

    const credRow = cfrFixture.componentInstance
      .visibleRatioLeftRows()
      .find((r) => r.code === 'sundry-creditors');
    cfrFixture.componentInstance.drillNavRow(credRow!);
    expect(navStack.topFrame()?.route).toBe('/app/reports/bills-payable');
    expect(navStack.topFrame()?.params['view']).toBe('LEDGER');
    cfrFixture.destroy();
  });
});
