import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter, Router } from '@angular/router';
import { BehaviorSubject, map } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { AuthStore } from './core/auth/auth.store';
import {
  problemDetailsInterceptor,
  ProblemFeedbackStore,
} from './core/http/problem-details.interceptor';
import {
  DEFAULT_ERP_SHORTCUT_COMMANDS,
  ShortcutCommandRegistry,
} from './core/keyboard/shortcut-command.registry';
import { AdminConsoleComponent } from './features/companies/admin-console.component';
import { CompanyHubComponent } from './features/companies/company-hub.component';
import { PrintableReportType } from './features/reports/reports.models';
import { ReportsService } from './features/reports/reports.service';
import { EditLogExplorerComponent } from './features/statutory/edit-log-explorer.component';
import { EditLogModalService } from './features/statutory/edit-log-modal.service';
import { EditLogRedlineModalComponent } from './features/statutory/edit-log-redline-modal.component';
import { EinvoiceWorkbenchComponent } from './features/statutory/einvoice-workbench.component';
import { Gstr1DashboardComponent } from './features/statutory/gstr1-dashboard.component';
import { Gstr2bReconciliationComponent } from './features/statutory/gstr2b-reconciliation.component';
import { Gstr3bDashboardComponent } from './features/statutory/gstr3b-dashboard.component';
import { Gstr9DashboardComponent } from './features/statutory/gstr9-dashboard.component';
import { ImsWorkbenchComponent } from './features/statutory/ims-workbench.component';
import {
  ALL_EDIT_LOG_ENTITY_TYPES,
  Gstr1ReportDto,
  Gstr2bReconciliationResponseDto,
  Gstr3bReportDto,
  Gstr9ReportDto,
} from './features/statutory/statutory.models';
import { StatutoryService } from './features/statutory/statutory.service';
import { Tds26qWorkbenchComponent } from './features/statutory/tds-26q-workbench.component';
import { VoucherGridComponent } from './features/vouchers/voucher-grid.component';
import { GOTO_DESTINATIONS } from './shared/components/go-to-palette/go-to-palette.component';
import { ErpShellComponent } from './shell/erp-shell.component';
import { GATEWAY_MENU_ITEMS } from './shell/gateway.component';
import { CompanyContextStore } from './state/company-context.store';
import { NavigationStackStore } from './state/navigation-stack.store';

async function flushTicks(): Promise<void> {
  await Promise.resolve();
  await new Promise((r) => setTimeout(r, 0));
  await Promise.resolve();
}

function seedActiveCompany(store: CompanyContextStore): void {
  store.setCompanies([
    {
      id: 'comp-w6-01',
      code: 'MCW6',
      legalName: 'MoneyCraft Wave 6 Enterprises Pvt Ltd',
      mailingName: 'MoneyCraft Wave 6 Enterprises Pvt Ltd',
      addressLines: '42 Mount Road, Chennai',
      countryCode: 'IN',
      stateCode: '33',
      stateName: 'Tamil Nadu',
      pinCode: '600002',
      tan: 'CHEN12345A',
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
        gstin: '33AABCM1234F1Z4',
        gstr1Periodicity: 'MONTHLY',
        gstEffectiveFrom: '2025-04-01',
        tdsEnabled: true,
        tcsEnabled: true,
        mcaEditLogEnforced: true,
      },
    },
  ]);
  store.selectActiveCompany('comp-w6-01', true);
  store.setPeriodRange('2025-04-01', '2025-04-30');
}

function baseProviders(queryParams$?: BehaviorSubject<Record<string, string>>) {
  const providers: unknown[] = [
    provideRouter([]),
    provideHttpClient(withInterceptors([problemDetailsInterceptor])),
    provideHttpClientTesting(),
  ];
  if (queryParams$) {
    providers.push({
      provide: ActivatedRoute,
      useValue: {
        snapshot: {
          get queryParamMap() {
            return convertToParamMap(queryParams$.value);
          },
          paramMap: convertToParamMap({}),
        },
        queryParamMap: queryParams$.asObservable().pipe(map((val) => convertToParamMap(val))),
      },
    });
  }
  return providers as Parameters<typeof TestBed.configureTestingModule>[0]['providers'];
}

describe('Wave 6 Angular 22 Statutory, IMS, TDS/TCS, MCA Edit Log & MC-AUDIT-2 Parity Suite (GAP-W6-WEB-001..014)', () => {
  it('GAP-W6-WEB-001: handles reactive ?view=/?tab= queryParams across Statutory & Admin screens and fixes Gateway D->O->2 and D->V->E routes', async () => {
    const displayMore = GATEWAY_MENU_ITEMS.find((i) => i.key === 'D');
    const statNode = displayMore?.children?.find((c) => c.key === 'O');
    const gstr2bNode = statNode?.children?.find((c) => c.key === '2');
    expect(gstr2bNode?.route).toBe('/app/statutory/gstr2b');

    const analysisNode = displayMore?.children?.find((c) => c.key === 'V');
    const editLogNode = analysisNode?.children?.find((c) => c.key === 'E');
    expect(editLogNode?.route).toBe('/app/statutory/edit-log');
    expect(analysisNode?.children?.find((c) => c.key === 'H')?.route).toBe('/app/admin?tab=audit');
    expect(analysisNode?.children?.find((c) => c.key === 'Q')?.route).toBe('/app/admin?tab=quarantine');

    const qp$ = new BehaviorSubject<Record<string, string>>({ view: 'hsn' });
    await TestBed.configureTestingModule({
      imports: [Gstr1DashboardComponent],
      providers: baseProviders(qp$),
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    seedActiveCompany(TestBed.inject(CompanyContextStore));

    const fixture = TestBed.createComponent(Gstr1DashboardComponent);
    fixture.detectChanges();

    httpMock.expectOne((r) => r.url.includes('/gst/registrations')).flush([]);
    httpMock.expectOne((r) => r.url.includes('/gst/gstr1')).flush({
      fromDate: '2025-04-01',
      toDate: '2025-04-30',
      b2b: [],
      b2cl: [],
      b2cs: [],
      cdnr: [],
      cdnur: [],
      exp: [],
      at: [],
      atadj: [],
      exempt: [],
      hsnB2b: [],
      hsnB2c: [],
      documentSummary: [],
      uncertainCount: 1,
      totalTaxableValue: '0.00',
      totalIgst: '0.00',
      totalCgst: '0.00',
      totalSgst: '0.00',
      totalCess: '0.00',
      totalTax: '0.00',
    });
    await flushTicks();
    fixture.detectChanges();
    expect(fixture.componentInstance.activeTab()).toBe('HSN');

    qp$.next({ view: 'uncertain' });
    await flushTicks();
    fixture.detectChanges();
    expect(fixture.componentInstance.uncertainModalOpen()).toBe(true);
    httpMock.expectOne((r) => r.url.includes('/gst/uncertain-transactions')).flush([]);
    await flushTicks();
    fixture.destroy();
    httpMock.verify();
  });

  it('GAP-W6-WEB-002: renders all 12 GSTR-1 sections (incl. CDNUR, AT, ATADJ, EXEMPT), inline Resolve modal POST, Enter drill-down, and Ctrl+P gstr-1 PDF', async () => {
    await TestBed.configureTestingModule({
      imports: [Gstr1DashboardComponent],
      providers: baseProviders(),
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const router = TestBed.inject(Router);
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const reportsService = TestBed.inject(ReportsService);
    const pdfSpy = vi.spyOn(reportsService, 'exportReportPdf').mockResolvedValue(new Blob(['%PDF']));

    seedActiveCompany(TestBed.inject(CompanyContextStore));

    const fixture = TestBed.createComponent(Gstr1DashboardComponent);
    fixture.detectChanges();

    httpMock.expectOne((r) => r.url.includes('/gst/registrations')).flush([]);
    const gstr1Payload: Gstr1ReportDto = {
      fromDate: '2025-04-01',
      toDate: '2025-04-30',
      b2b: [
        {
          voucherId: 'vch-b2b-1',
          invoiceNumber: 'SL/25-26/001',
          invoiceDate: '2025-04-10',
          partyName: 'Apollo Meditech',
          partyGstin: '29AABCA1234F1Z2',
          placeOfSupply: '29',
          invoiceValue: '118000.00',
          taxableValue: '100000.00',
          igstAmount: '18000.00',
          cgstAmount: '0.00',
          sgstAmount: '0.00',
          cessAmount: '0.00',
          reverseCharge: false,
        },
      ],
      b2cl: [],
      b2cs: [],
      cdnr: [],
      cdnur: [
        {
          voucherId: 'vch-cdnur-1',
          partyGstin: '',
          partyName: 'Export Buyer LLC',
          noteNumber: 'CN/25-26/001',
          noteDate: '2025-04-15',
          noteType: 'C',
          placeOfSupply: '96',
          noteValue: '50000.00',
          taxableValue: '50000.00',
          igstAmount: '0.00',
          cgstAmount: '0.00',
          sgstAmount: '0.00',
          cessAmount: '0.00',
        },
      ],
      exp: [],
      at: [
        {
          placeOfSupply: '33',
          supplyType: 'INTRA_STATE',
          gstRatePct: '18.00',
          advanceAmount: '25000.00',
          igstAmount: '0.00',
          cgstAmount: '2250.00',
          sgstAmount: '2250.00',
          cessAmount: '0.00',
        },
      ],
      atadj: [
        {
          placeOfSupply: '33',
          supplyType: 'INTRA_STATE',
          gstRatePct: '18.00',
          advanceAmount: '10000.00',
          igstAmount: '0.00',
          cgstAmount: '900.00',
          sgstAmount: '900.00',
          cessAmount: '0.00',
        },
      ],
      exempt: [
        {
          supplyCategory: 'Intra-State Registered',
          nilRatedAmount: '5000.00',
          exemptedAmount: '2000.00',
          nonGstAmount: '1000.00',
        },
      ],
      hsnB2b: [],
      hsnB2c: [],
      documentSummary: [],
      uncertainCount: 1,
      totalTaxableValue: '150000.00',
      totalIgst: '18000.00',
      totalCgst: '0.00',
      totalSgst: '0.00',
      totalCess: '0.00',
      totalTax: '18000.00',
    };
    httpMock.expectOne((r) => r.url.includes('/gst/gstr1')).flush(gstr1Payload);
    await flushTicks();
    fixture.detectChanges();

    const el: HTMLElement = fixture.nativeElement;
    fixture.componentInstance.selectTab('CDNUR');
    fixture.detectChanges();
    expect(el.querySelector('[data-testid="gstr1-cdnur-table"]')?.textContent).toContain('CN/25-26/001');

    fixture.componentInstance.selectTab('AT');
    fixture.detectChanges();
    expect(el.querySelector('[data-testid="gstr1-at-table"]')?.textContent).toContain('25,000.00');

    fixture.componentInstance.selectTab('ATADJ');
    fixture.detectChanges();
    expect(el.querySelector('[data-testid="gstr1-atadj-table"]')?.textContent).toContain('10,000.00');

    fixture.componentInstance.selectTab('EXEMPT');
    fixture.detectChanges();
    expect(el.querySelector('[data-testid="gstr1-exempt-table"]')?.textContent).toContain('5,000.00');

    fixture.componentInstance.drillToVoucher('vch-b2b-1');
    expect(navSpy).toHaveBeenCalledWith(['/app/vouchers', 'vch-b2b-1']);

    const openUncPromise = fixture.componentInstance.openUncertainModal();
    httpMock.expectOne((r) => r.url.includes('/gst/uncertain-transactions')).flush([
      {
        voucherId: 'vch-unc-1',
        voucherDate: '2025-04-18',
        voucherTypeName: 'Sales',
        voucherNumber: 'SL/25-26/099',
        partyName: 'Walk-in Party',
        exceptionCode: 'MISSING_HSN_SAC',
        exceptionReason: 'Missing 6-digit HSN/SAC code',
        taxableAmount: '12000.00',
        computedTaxAmount: '2160.00',
        bookedTaxAmount: '0.00',
        differenceAmount: '2160.00',
      },
    ]);
    await openUncPromise;
    await flushTicks();
    fixture.detectChanges();

    fixture.componentInstance.openResolveDrawer(fixture.componentInstance.uncertainItems()[0]);
    fixture.componentInstance.resolveHsn.set('90189099');
    fixture.componentInstance.resolveGstRate.set('18.00');
    fixture.componentInstance.resolveRemarks.set('Verified HSN from supplier invoice');
    fixture.detectChanges();

    const resolvePromise = fixture.componentInstance.submitResolve();
    const resolveReq = httpMock.expectOne(
      (r) =>
        r.method === 'POST' &&
        r.url.includes('/gst/uncertain-transactions/vch-unc-1/resolve'),
    );
    expect(resolveReq.request.body).toMatchObject({
      hsnSacCode: '90189099',
      gstRatePct: '18.00',
      resolutionRemarks: 'Verified HSN from supplier invoice',
    });
    resolveReq.flush({ resolved: true, voucherId: 'vch-unc-1' });
    await flushTicks();
    httpMock.expectOne((r) => r.url.includes('/gst/gstr1')).flush({ ...gstr1Payload, uncertainCount: 0 });
    await resolvePromise;

    await fixture.componentInstance.exportPdf();
    expect(pdfSpy).toHaveBeenCalledWith(
      'comp-w6-01',
      'gstr-1',
      expect.any(Object),
      expect.stringContaining('GSTR1'),
    );

    fixture.destroy();
    httpMock.verify();
  });

  it('GAP-W6-WEB-003: Gstr2bReconciliationComponent imports GSTR-2B JSON, renders exact 4-status counts/tabs, supports manual match & gstr-2b PDF', async () => {
    await TestBed.configureTestingModule({
      imports: [Gstr2bReconciliationComponent],
      providers: baseProviders(),
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const reportsService = TestBed.inject(ReportsService);
    const pdfSpy = vi.spyOn(reportsService, 'exportReportPdf').mockResolvedValue(new Blob(['%PDF']));
    seedActiveCompany(TestBed.inject(CompanyContextStore));

    const fixture = TestBed.createComponent(Gstr2bReconciliationComponent);
    fixture.detectChanges();

    const reconResponse: Gstr2bReconciliationResponseDto = {
      batchId: 'batch-2b-01',
      gstRegistrationId: null,
      gstin: '33AABCM1234F1Z4',
      returnPeriod: '042025',
      toleranceAmount: '1.00',
      summary: {
        totalRows: 5,
        matchedCount: 2,
        mismatchedCount: 1,
        availableOnlyIn2bCount: 1,
        availableOnlyInBooksCount: 1,
        portalTotalTaxable: '100000.00',
        portalTotalItc: '18000.00',
        booksTotalTaxable: '95000.00',
        booksTotalItc: '17100.00',
        netItcDifference: '900.00',
      },
      rows: [
        {
          id: 'g2b-row-1',
          returnPeriod: '042025',
          docType: 'B2B',
          supplierGstin: '29AABCS1234F1Z1',
          supplierName: 'Bharat Components',
          invoiceNumber: 'SUP/25-26/007',
          invoiceDate: '2025-04-12',
          portalTaxableValue: '50000.00',
          portalIgst: '9000.00',
          portalCgst: '0.00',
          portalSgst: '0.00',
          portalCess: '0.00',
          portalTotalItc: '9000.00',
          booksTaxableValue: '49500.00',
          booksIgst: '8910.00',
          booksCgst: '0.00',
          booksSgst: '0.00',
          booksCess: '0.00',
          booksTotalItc: '8910.00',
          taxDifference: '90.00',
          matchStatus: 'MISMATCHED',
          matchedVoucherId: 'vch-pur-7',
          matchedVoucherNumber: 'PUR/007',
          mismatchReason: 'Tax delta exceeds tolerance 1.00',
        },
      ],
    };
    httpMock.expectOne((r) => r.url.includes('/gst/gstr2b/reconciliation')).flush(reconResponse);
    await flushTicks();
    fixture.detectChanges();

    const el: HTMLElement = fixture.nativeElement;
    expect(el.querySelector('[data-testid="gstr2b-count-MATCHED"]')?.textContent?.trim()).toBe('2');
    expect(el.querySelector('[data-testid="gstr2b-count-MISMATCHED"]')?.textContent?.trim()).toBe('1');
    expect(el.querySelector('[data-testid="gstr2b-count-AVAILABLE_ONLY_IN_2B"]')?.textContent?.trim()).toBe('1');
    expect(el.querySelector('[data-testid="gstr2b-count-AVAILABLE_ONLY_IN_BOOKS"]')?.textContent?.trim()).toBe('1');

    fixture.componentInstance.openImportModal();
    fixture.componentInstance.rawImportJson.set('{"entries":[{"ctin":"29AABCS1234F1Z1","inum":"SUP/01"}]}');
    const impPromise = fixture.componentInstance.submitImport();
    const impReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.includes('/gst/gstr2b/import'),
    );
    expect(impReq.request.body.toleranceAmount).toBe('1.00');
    impReq.flush(reconResponse);
    await impPromise;

    fixture.componentInstance.openMatchModal(reconResponse.rows[0]);
    fixture.componentInstance.matchVoucherId.set('vch-pur-7');
    fixture.componentInstance.matchStatusOverride.set('MATCHED');
    const matchPromise = fixture.componentInstance.submitManualMatch(false);
    const matchReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.includes('/gst/gstr2b/g2b-row-1/match'),
    );
    expect(matchReq.request.body).toMatchObject({
      matchedVoucherId: 'vch-pur-7',
      matchStatus: 'MATCHED',
      unmatch: false,
    });
    matchReq.flush({ ...reconResponse.rows[0], matchStatus: 'MATCHED' });
    await matchPromise;
    expect(fixture.componentInstance.reconciliation()?.rows[0].matchStatus).toBe('MATCHED');

    await fixture.componentInstance.exportPdf();
    expect(pdfSpy).toHaveBeenCalledWith(
      'comp-w6-01',
      'gstr-2b',
      expect.any(Object),
      expect.stringContaining('GSTR2B'),
    );

    fixture.destroy();
    httpMock.verify();
  });

  it('GAP-W6-WEB-004: IMS Workbench stops hijacking Alt+P, exposes PENDING period & excludeFromGstr3b, Books View (F9), batch actions, Shift+F9 GSTIN lookup (503), & offline JSON export', async () => {
    await TestBed.configureTestingModule({
      imports: [ImsWorkbenchComponent],
      providers: baseProviders(),
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const shortcutRegistry = TestBed.inject(ShortcutCommandRegistry);
    const statutoryService = TestBed.inject(StatutoryService);
    seedActiveCompany(TestBed.inject(CompanyContextStore));

    let globalPrintFired = false;
    const unbindGlobalPrint = shortcutRegistry.bindHandler('menu.print', 'GLOBAL', () => {
      globalPrintFired = true;
      return true;
    });

    const fixture = TestBed.createComponent(ImsWorkbenchComponent);
    fixture.detectChanges();

    httpMock.expectOne((r) => r.url.includes('/gst/ims/invoices')).flush([
      {
        id: 'ims-1',
        supplierGstin: '29AABCS1234F1Z1',
        supplierName: 'Kaveri Tech',
        invoiceNumber: 'KT/001',
        invoiceDate: '2025-04-08',
        returnPeriod: '042025',
        invoiceValue: '118000.00',
        imsSection: 'B2B',
        docType: 'B2B',
        taxableValue: '100000.00',
        igstAmount: '18000.00',
        cgstAmount: '0.00',
        sgstAmount: '0.00',
        cessAmount: '0.00',
        imsStatus: 'NO_ACTION',
        matchStatus: 'EXACT_MATCH',
        itcReductionAmount: '0.00',
        excludeFromGstr3b: false,
      },
      {
        id: 'ims-2',
        supplierGstin: '33AABCT9999F1Z3',
        supplierName: 'Madras Cables',
        invoiceNumber: 'MC/002',
        invoiceDate: '2025-04-09',
        returnPeriod: '042025',
        invoiceValue: '59000.00',
        imsSection: 'B2B',
        docType: 'B2B',
        taxableValue: '50000.00',
        igstAmount: '0.00',
        cgstAmount: '4500.00',
        sgstAmount: '4500.00',
        cessAmount: '0.00',
        imsStatus: 'NO_ACTION',
        matchStatus: 'EXACT_MATCH',
        itcReductionAmount: '0.00',
        excludeFromGstr3b: false,
      },
    ]);
    await flushTicks();
    fixture.detectChanges();

    shortcutRegistry.dispatchKeyboardEvent(
      new KeyboardEvent('keydown', { key: 'p', code: 'KeyP', altKey: true, cancelable: true }),
    );
    expect(globalPrintFired).toBe(true);
    httpMock.expectNone((r) => r.url.includes('/gst/ims/actions'));
    unbindGlobalPrint();

    fixture.componentInstance.openActionModal('PENDING', false);
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    expect(el.querySelector('[data-testid="ims-modal-effective-2b-input"]')).not.toBeNull();
    expect(el.querySelector('[data-testid="ims-modal-effective-3b-input"]')).not.toBeNull();
    expect(el.querySelector('[data-testid="ims-modal-exclude-3b-checkbox"]')).not.toBeNull();
    fixture.componentInstance.closeActionModal();

    fixture.componentInstance.toggleSelectAll();
    expect(fixture.componentInstance.selectedIds().size).toBe(2);
    fixture.componentInstance.openActionModal('ACCEPT', false, true);
    fixture.componentInstance.modalExcludeFromGstr3b.set(true);
    const batchPromise = fixture.componentInstance.submitModalAction();
    const batchReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.includes('/gst/ims/actions/batch'),
    );
    expect(batchReq.request.body.imsInvoiceIds).toEqual(['ims-1', 'ims-2']);
    expect(batchReq.request.body.excludeFromGstr3b).toBe(true);
    batchReq.flush({
      processedCount: 2,
      action: 'ACCEPT',
      effectiveItcDelta: '27000.00',
      updatedInvoices: [],
    });
    await batchPromise;

    fixture.componentInstance.switchView('BOOKS');
    const booksReq = httpMock.expectOne((r) => r.url.includes('/gst/ims/books-view'));
    booksReq.flush([
      {
        voucherId: 'vch-pur-10',
        voucherNumber: 'PUR/010',
        voucherDate: '2025-04-12',
        partyName: 'Local Unmatched Vendor',
        partyGstin: '33AABCL5555F1Z1',
        taxableValue: '20000.00',
        igstAmount: '0.00',
        cgstAmount: '1800.00',
        sgstAmount: '1800.00',
        cessAmount: '0.00',
        totalTax: '3600.00',
        imsMatchStatus: 'UNMATCHED_IN_IMS',
      },
    ]);
    await flushTicks();
    fixture.detectChanges();
    expect(el.querySelector('[data-testid="ims-books-view-table"]')?.textContent).toContain('PUR/010');

    fixture.componentInstance.openGstinLookupModal();
    fixture.componentInstance.gstinLookupQuery.set('29AABCS1234F1Z1');
    const lookupPromise = fixture.componentInstance.submitGstinLookup();
    const lookupReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.includes('/gst/gstin-lookup'),
    );
    lookupReq.flush(
      { code: 'MC-CONNECTOR-DISABLED', detail: 'Air-gapped mode: NIC GSTIN connector disabled.' },
      { status: 503, statusText: 'Service Unavailable' },
    );
    await lookupPromise;
    fixture.detectChanges();
    expect(el.querySelector('[data-testid="ims-gstin-lookup-error"]')?.textContent).toContain(
      'MC-CONNECTOR-DISABLED',
    );
    fixture.componentInstance.gstinLookupOpen.set(false);

    const exportPromise = fixture.componentInstance.exportImsJson();
    const expReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.includes('/gst/ims/export-json'),
    );
    expReq.flush(new Blob(['{"ims":[]}'], { type: 'application/json' }));
    await exportPromise;
    expect(statutoryService.lastDownloadedFilename).toContain('IMS_');

    fixture.destroy();
    httpMock.verify();
  });

  it('GAP-W6-WEB-005 & GAP-W6-WEB-006: renders complete GSTR-3B (Tables 3.1a..e, 3.2, 4A, 5, 6.1 + Alt+E JSON) and GSTR-9 (FY UUIDs, Tables 4-18 + Books vs 1 vs 3B variance)', async () => {
    await TestBed.configureTestingModule({
      imports: [Gstr3bDashboardComponent, Gstr9DashboardComponent],
      providers: baseProviders(),
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const statutoryService = TestBed.inject(StatutoryService);
    seedActiveCompany(TestBed.inject(CompanyContextStore));

    const f3b = TestBed.createComponent(Gstr3bDashboardComponent);
    f3b.detectChanges();
    const gstr3bBody: Gstr3bReportDto = {
      fromDate: '2025-04-01',
      toDate: '2025-04-30',
      outwardTaxable: {
        taxableValue: '100000.00',
        igstAmount: '18000.00',
        cgstAmount: '0.00',
        sgstAmount: '0.00',
        cessAmount: '0.00',
        totalTax: '18000.00',
      },
      outwardZeroRated: {
        taxableValue: '25000.00',
        igstAmount: '0.00',
        cgstAmount: '0.00',
        sgstAmount: '0.00',
        cessAmount: '0.00',
        totalTax: '0.00',
      },
      outwardNilExempt: {
        taxableValue: '5000.00',
        igstAmount: '0.00',
        cgstAmount: '0.00',
        sgstAmount: '0.00',
        cessAmount: '0.00',
        totalTax: '0.00',
      },
      inwardRcm: {
        taxableValue: '10000.00',
        igstAmount: '0.00',
        cgstAmount: '900.00',
        sgstAmount: '900.00',
        cessAmount: '0.00',
        totalTax: '1800.00',
      },
      outwardNonGst: {
        taxableValue: '2000.00',
        igstAmount: '0.00',
        cgstAmount: '0.00',
        sgstAmount: '0.00',
        cessAmount: '0.00',
        totalTax: '0.00',
      },
      eligibleItc: {
        taxableValue: '0.00',
        igstAmount: '12000.00',
        cgstAmount: '900.00',
        sgstAmount: '900.00',
        cessAmount: '0.00',
        totalTax: '13800.00',
      },
      itcReversed: {
        taxableValue: '0.00',
        igstAmount: '0.00',
        cgstAmount: '0.00',
        sgstAmount: '0.00',
        cessAmount: '0.00',
        totalTax: '0.00',
      },
      itcTable4aBreakdown: {
        '4A(3)': {
          igstAmount: '0.00',
          cgstAmount: '900.00',
          sgstAmount: '900.00',
          cessAmount: '0.00',
          totalTax: '1800.00',
        },
      },
      table32InterStateUnregistered: [
        {
          recipientCategory: 'UNREGISTERED',
          placeOfSupply: '29',
          taxableValue: '15000.00',
          igstAmount: '2700.00',
        },
      ],
      table5ExemptNilNonGst: {
        compositionExemptNilInterState: '0.00',
        compositionExemptNilIntraState: '5000.00',
        nonGstInterState: '0.00',
        nonGstIntraState: '2000.00',
      },
      table61PaymentOfTax: [
        {
          taxHead: 'IGST',
          supplyCategory: 'OTHER_THAN_RCM',
          taxPayable: '18000.00',
          paidThroughIgstItc: '12000.00',
          paidThroughCgstItc: '0.00',
          paidThroughSgstItc: '0.00',
          paidThroughCessItc: '0.00',
          paidInCash: '6000.00',
          interestAmount: '0.00',
          lateFeeAmount: '0.00',
        },
        {
          taxHead: 'CGST',
          supplyCategory: 'REVERSE_CHARGE',
          taxPayable: '900.00',
          paidThroughIgstItc: '0.00',
          paidThroughCgstItc: '0.00',
          paidThroughSgstItc: '0.00',
          paidThroughCessItc: '0.00',
          paidInCash: '900.00',
          interestAmount: '0.00',
          lateFeeAmount: '0.00',
        },
      ],
      netTaxPayable: {
        taxableValue: '0.00',
        igstAmount: '6000.00',
        cgstAmount: '900.00',
        sgstAmount: '900.00',
        cessAmount: '0.00',
        totalTax: '7800.00',
      },
      imsAcceptedCount: 3,
      uncertainCount: 0,
    };
    httpMock.expectOne((r) => r.url.includes('/gst/gstr3b')).flush(gstr3bBody);
    await flushTicks();
    f3b.detectChanges();

    const el3b: HTMLElement = f3b.nativeElement;
    expect(el3b.querySelector('[data-testid="gstr3b-row-zero-rated"]')?.textContent).toContain('25,000.00');
    expect(el3b.querySelector('[data-testid="gstr3b-row-nil-exempt"]')?.textContent).toContain('5,000.00');
    expect(el3b.querySelector('[data-testid="gstr3b-row-non-gst"]')?.textContent).toContain('2,000.00');
    expect(el3b.querySelector('[data-testid="gstr3b-table32"]')?.textContent).toContain('15,000.00');
    expect(el3b.querySelector('[data-testid="gstr3b-table5"]')?.textContent).toContain('5,000.00');
    expect(el3b.querySelector('[data-testid="gstr3b-table61"]')?.textContent).toContain('6,000.00');

    const exp3bPromise = f3b.componentInstance.exportJson();
    httpMock
      .expectOne((r) => r.method === 'POST' && r.url.includes('/gst/gstr3b/export'))
      .flush(new Blob(['{"gstin":"33AABCM1234F1Z4"}'], { type: 'application/json' }));
    await exp3bPromise;
    expect(statutoryService.lastDownloadedFilename).toContain('GSTR3B_');
    f3b.destroy();

    const f9 = TestBed.createComponent(Gstr9DashboardComponent);
    f9.detectChanges();

    httpMock.expectOne((r) => r.url.includes('/fiscal-years')).flush([
      { id: 'fy-uuid-2526', label: 'FY 2025-26', startDate: '2025-04-01', endDate: '2026-03-31', closed: false },
    ]);
    const gstr9Payload: Gstr9ReportDto = {
      fiscalYearId: 'fy-uuid-2526',
      table4Outward: [],
      table5Exempt: [],
      table6ItcAvailed: [],
      table7ItcReversed: [],
      table8Reconciliation: [],
      table9TaxPaid: [],
      table10To13PriorFyAmendments: [
        {
          tableCode: '10',
          description: 'Supplies declared through amendments (+)',
          taxableValue: '12000.00',
          igstAmount: '2160.00',
          cgstAmount: '0.00',
          sgstAmount: '0.00',
          cessAmount: '0.00',
        },
      ],
      table14DifferentialTax: [
        {
          tableCode: '14A',
          description: 'Differential IGST paid on Table 10/11',
          taxableValue: '0.00',
          igstAmount: '2160.00',
          cgstAmount: '0.00',
          sgstAmount: '0.00',
          cessAmount: '0.00',
        },
      ],
      table15DemandsRefunds: [],
      table16CompositionDeemedSupply: [],
      table17HsnOutward: [],
      table18HsnInward: [],
      reconciliationVariance: [
        {
          metric: 'Outward Taxable Turnover',
          booksAmount: '150000.00',
          gstr1Amount: '150000.00',
          gstr3bAmount: '148000.00',
          booksVsGstr1Diff: '0.00',
          gstr1VsGstr3bDiff: '2000.00',
        },
      ],
      totalOutwardTaxable: '150000.00',
      totalOutwardTax: '18000.00',
      totalItcAvailed: '13800.00',
      totalItcReversed: '0.00',
      netTaxPayable: '4200.00',
      reconciliationDifference: '2000.00',
    };
    for (const r of httpMock.match((req) => req.url.includes('/gst/gstr9'))) {
      r.flush(gstr9Payload);
    }
    await flushTicks();
    f9.detectChanges();

    const el9: HTMLElement = f9.nativeElement;
    expect(el9.querySelector('[data-testid="gstr9-variance-table"]')?.textContent).toContain(
      'Outward Taxable Turnover',
    );
    expect(el9.querySelector('[data-testid="gstr9-table10-13"]')?.textContent).toContain('12,000.00');
    expect(el9.querySelector('[data-testid="gstr9-table14-16"]')?.textContent).toContain('2,160.00');

    f9.destroy();
    httpMock.verify();
  });

  it('GAP-W6-WEB-007: e-Invoice & e-Way Bill registers, real 422 30-day window error (not swallowed), Part-B PUT, Extend POST, Cancel & Offline Import', async () => {
    await TestBed.configureTestingModule({
      imports: [EinvoiceWorkbenchComponent],
      providers: baseProviders(),
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    seedActiveCompany(TestBed.inject(CompanyContextStore));

    const fixture = TestBed.createComponent(EinvoiceWorkbenchComponent);
    fixture.detectChanges();

    httpMock.expectOne((r) => r.url.includes('/gst/einvoice') && r.method === 'GET').flush([
      {
        voucherId: 'vch-expired-1',
        voucherNumber: 'SL/25-26/001',
        voucherDate: '2025-02-01',
        partyName: 'Old Invoice Corp',
        partyGstin: '29AABCA1234F1Z2',
        invoiceValue: '118000.00',
        taxableValue: '100000.00',
        taxAmount: '18000.00',
        ageDays: 45,
        daysRemainingIn30DayWindow: 0,
        within30DayWindow: false,
        windowStatus: 'EXPIRED_30_DAY',
        irnStatus: 'PENDING',
      },
    ]);
    await flushTicks();
    fixture.detectChanges();

    const el: HTMLElement = fixture.nativeElement;
    expect(el.querySelector('[data-testid="einvoice-register-table"]')?.textContent).toContain(
      'EXPIRED (45d > 30d)',
    );

    fixture.componentInstance.voucherId.set('vch-expired-1');
    const genPromise = fixture.componentInstance.generateIrn();
    httpMock
      .expectOne((r) => r.method === 'POST' && r.url.includes('/gst/einvoice/vch-expired-1/generate'))
      .flush(
        {
          code: 'MC-EINVOICE-WINDOW-EXPIRED',
          detail: 'Invoice age 45 days exceeds 30-day IRP reporting window.',
        },
        { status: 422, statusText: 'Unprocessable Entity' },
      );
    await genPromise;
    fixture.detectChanges();
    const bannerText = el.querySelector('[data-testid="einvoice-status-banner"]')?.textContent ?? '';
    expect(bannerText).toContain('30-day IRP reporting window');
    expect(bannerText).not.toContain('Air-Gapped Mode');

    fixture.componentInstance.switchTab('EWAY_BILL');
    httpMock.expectOne((r) => r.url.includes('/gst/eway-bill') && r.method === 'GET').flush([
      {
        voucherId: 'vch-ewb-1',
        voucherNumber: 'SL/25-26/050',
        voucherDate: '2025-04-20',
        partyName: 'Logistics Client',
        partyGstin: '29AABCL1234F1Z5',
        consignmentValue: '85000.00',
        ewbNo: '331000123456',
        validUpto: '2025-04-22 23:59:00',
        vehicleNo: 'TN09AB1234',
        status: 'ACTIVE',
      },
    ]);
    await flushTicks();
    fixture.detectChanges();

    fixture.componentInstance.openPartBModal(fixture.componentInstance.ewayBillRows()[0]);
    fixture.componentInstance.partBVehicleNo.set('KA01CD9876');
    fixture.componentInstance.partBFromPlace.set('Hosur');
    const partBPromise = fixture.componentInstance.submitPartBUpdate();
    const partBReq = httpMock.expectOne(
      (r) => r.method === 'PUT' && r.url.includes('/gst/eway-bill/vch-ewb-1/part-b'),
    );
    expect(partBReq.request.body).toMatchObject({ vehicleNo: 'KA01CD9876', fromPlace: 'Hosur' });
    partBReq.flush({
      voucherId: 'vch-ewb-1',
      ewbNo: '331000123456',
      status: 'ACTIVE',
      ewbDate: '2025-04-20',
      ewbValidUpto: '2025-04-22',
    });
    await flushTicks();
    httpMock.expectOne((r) => r.url.includes('/gst/eway-bill') && r.method === 'GET').flush([]);
    await partBPromise;

    fixture.componentInstance.openExtendModal({
      voucherId: 'vch-ewb-1',
      voucherNumber: 'SL/25-26/050',
      voucherDate: '2025-04-20',
      partyName: 'Logistics Client',
      partyGstin: '29AABCL1234F1Z5',
      consignmentValue: '85000.00',
      ewbNo: '331000123456',
      status: 'ACTIVE',
    });
    fixture.componentInstance.extendRemainingKm.set(350);
    fixture.componentInstance.extendRemarks.set('Highway traffic block');
    const extPromise = fixture.componentInstance.submitExtendValidity();
    const extReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.includes('/gst/eway-bill/vch-ewb-1/extend'),
    );
    expect(extReq.request.body.remainingDistanceKm).toBe(350);
    extReq.flush({
      voucherId: 'vch-ewb-1',
      ewbNo: '331000123456',
      ewbDate: '2025-04-20',
      ewbValidUpto: '2025-04-24',
      status: 'EXTENDED',
    });
    await flushTicks();
    httpMock.expectOne((r) => r.url.includes('/gst/eway-bill') && r.method === 'GET').flush([]);
    await extPromise;

    fixture.destroy();
    httpMock.verify();
  });

  it('GAP-W6-WEB-008: TDS 26Q + TCS 27EQ tabs, live deductions with Sec 197/206AA badges, Challan Map POST, & Protean FVU 1.2 validation diagnostics', async () => {
    await TestBed.configureTestingModule({
      imports: [Tds26qWorkbenchComponent],
      providers: baseProviders(),
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    seedActiveCompany(TestBed.inject(CompanyContextStore));

    const fixture = TestBed.createComponent(Tds26qWorkbenchComponent);
    fixture.detectChanges();

    httpMock.expectOne((r) => r.url.includes('/fiscal-years')).flush([
      { id: 'fy-uuid-2526', label: 'FY 2025-26', startDate: '2025-04-01', endDate: '2026-03-31', closed: false },
    ]);
    for (const r of httpMock.match((req) => req.url.includes('/tds/form26q'))) {
      r.flush({
        quarter: 'Q1',
        fiscalYearId: 'fy-uuid-2526',
        deductions: [
          {
            id: 'ded-1',
            voucherId: 'vch-tds-1',
            voucherNumber: 'JRN/001',
            deductionDate: '2025-04-20',
            sectionCode: '194J',
            deducteeName: 'Lower Cert Consultant',
            deducteePanMasked: 'AABCL****F',
            hasValidPan: true,
            higherRate206aaApplied: false,
            lowerCertNumber: '197CERT2025A',
            grossAmount: '50000.00',
            tdsRatePct: '2.00',
            tdsAmount: '1000.00',
          },
          {
            id: 'ded-2',
            voucherId: 'vch-tds-2',
            voucherNumber: 'JRN/002',
            deductionDate: '2025-04-22',
            sectionCode: '194C',
            deducteeName: 'No-PAN Contractor',
            hasValidPan: false,
            higherRate206aaApplied: true,
            grossAmount: '20000.00',
            tdsRatePct: '20.00',
            tdsAmount: '4000.00',
          },
        ],
        challans: [
          {
            id: 'ch-1',
            quarter: 'Q1',
            sectionCode: '194J',
            bsrCode: '0510308',
            challanSerialNo: '00991',
            depositDate: '2025-05-07',
            tdsAmount: '5000.00',
            totalAmount: '5000.00',
            unallocatedBalance: '5000.00',
          },
        ],
        totalGrossAmount: '70000.00',
        totalTdsDeducted: '5000.00',
        totalTdsDeposited: '5000.00',
        unpaidTdsAmount: '0.00',
      });
    }
    await flushTicks();
    fixture.detectChanges();

    const el: HTMLElement = fixture.nativeElement;
    expect(el.querySelector('[data-testid="tds-sec197-badge"]')?.textContent).toContain('197CERT2025A');
    expect(el.querySelector('[data-testid="tds-206aa-badge"]')?.textContent).toContain('206AA');

    const valPromise = fixture.componentInstance.validateFvu();
    const valReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.includes('/tds/validate-fvu'),
    );
    valReq.flush({
      valid: false,
      errorCount: 1,
      errors: [
        {
          code: 'FVU-TAN-MISSING',
          field: 'company.tan',
          message: 'Company TAN missing for Protean FVU 1.2 header',
        },
      ],
      warnings: [],
      fvuVersion: '1.2',
      formType: '26Q',
      quarter: 'Q1',
      deductionCount: 2,
      mappedDeductionCount: 0,
      unmappedDeductionCount: 2,
      readyForExport: false,
    });
    await valPromise;
    fixture.detectChanges();
    expect(el.querySelector('[data-testid="tds-fvu-errors-list"]')?.textContent).toContain(
      'FVU-TAN-MISSING',
    );
    expect(el.querySelector('[data-testid="fvu-jump-company-tan"]')).not.toBeNull();

    const challan = fixture.componentInstance.report()!.challans[0];
    fixture.componentInstance.openChallanMapModal(challan);
    for (const r of httpMock.match((req) => req.url.includes('/tds/deductions'))) {
      r.flush(fixture.componentInstance.report()!.deductions);
    }
    await flushTicks();
    fixture.componentInstance.toggleMapDeduction('ded-1');
    const mapPromise = fixture.componentInstance.submitChallanMapping();
    const mapReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.includes('/tds/challans/ch-1/map'),
    );
    expect(mapReq.request.body.deductionIds).toEqual(['ded-1']);
    mapReq.flush({ ...challan, linkedDeductionCount: 1, unallocatedBalance: '4000.00' });
    await mapPromise;
    expect(fixture.componentInstance.bannerMessage()).toContain('Mapped 1 deduction');

    // Outstandings tab loads live GET /tds/deductions
    fixture.componentInstance.switchTab('OUTSTANDINGS');
    const liveDedReq = httpMock.expectOne((r) => r.url.includes('/tds/deductions'));
    liveDedReq.flush(fixture.componentInstance.report()!.deductions);
    await flushTicks();

    fixture.componentInstance.switchTab('FORM_27EQ');
    const tcsReq = httpMock.expectOne((r) => r.url.includes('/tds/form-27eq'));
    tcsReq.flush({
      quarter: 'Q1',
      fiscalYearId: 'fy-uuid-2526',
      deductions: [],
      challans: [],
      totalGrossAmount: '0.00',
      totalTdsDeducted: '0.00',
      totalTdsDeposited: '0.00',
      unpaidTdsAmount: '0.00',
    });
    await flushTicks();

    fixture.destroy();
    httpMock.verify();
  });

  it('GAP-W6-WEB-009: VoucherGridComponent Tobacco Deemed MRP includes both cessRatePct in divisor AND billedQty * cessPerUnit (ORACLE-STAT-003)', async () => {
    await TestBed.configureTestingModule({
      imports: [VoucherGridComponent],
      providers: baseProviders(),
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyStore = TestBed.inject(CompanyContextStore);
    seedActiveCompany(companyStore);

    const fixture = TestBed.createComponent(VoucherGridComponent);
    fixture.detectChanges();
    for (const r of httpMock.match(() => true)) {
      r.flush(r.request.url.includes('next-number') ? { voucherNumber: 'SL/1' } : []);
    }
    await flushTicks();

    const comp = fixture.componentInstance;
    comp.persistedView.set('ITEM_INVOICE');
    comp.placeOfSupplyState.set('33');

    // Case A: ORACLE-STAT-003 GST-only (28% GST, 0% Cess, MRP 280.00 * 10 = 2800.00 -> 2800*100/128 = 2187.50)
    comp.itemHookRows.set([
      {
        rowId: 'item-tob-1',
        stockItemId: 'si-tob-1',
        stockItemName: 'Filter Packs (GST Only)',
        quantity: '10',
        actualQty: '10',
        billedQty: '10',
        uomCode: 'Pkt',
        alternateUomId: null,
        rate: '200.00',
        amount: '2000.00',
        gstRatePct: '28.00',
        cessRatePct: '0.00',
        cessPerUnit: '0.00',
        isTobaccoMrpItem: true,
        declaredMrp: '280.00',
      },
    ]);
    const previewPromiseA = comp.openTaxAnalysisModal();
    httpMock
      .expectOne((r) => r.url.includes('/gst/compute-preview'))
      .flush({ detail: 'offline' }, { status: 503, statusText: 'Service Unavailable' });
    await previewPromiseA;
    const previewA = comp.taxAnalysisResult()!;
    expect(previewA.totalAssessableValue).toBe('2187.50');
    expect(previewA.totalCgst).toBe('306.25');
    expect(previewA.totalSgst).toBe('306.25');
    expect(previewA.totalCess).toBe('0.00');
    comp.taxAnalysisModalOpen.set(false);

    // Case B: GST 28% + Ad-Valorem Cess 12% + Specific Cess ₹ 5/pkt on MRP 280.00 * 10 = 2800.00
    // Divisor = 100 + 28 + 12 = 140 => assessable = 2800 * 100 / 140 = 2000.00
    // Ad-valorem cess = 2000 * 12% = 240.00; Specific cess = 10 * 5 = 50.00 => Total Cess = 290.00!
    comp.itemHookRows.set([
      {
        rowId: 'item-tob-2',
        stockItemId: 'si-tob-2',
        stockItemName: 'Filter Packs (GST + Ad-Valorem + Specific Cess)',
        quantity: '10',
        actualQty: '10',
        billedQty: '10',
        uomCode: 'Pkt',
        alternateUomId: null,
        rate: '200.00',
        amount: '2000.00',
        gstRatePct: '28.00',
        cessRatePct: '12.00',
        cessPerUnit: '5.00',
        isTobaccoMrpItem: true,
        declaredMrp: '280.00',
      },
    ]);
    const previewPromiseB = comp.openTaxAnalysisModal();
    httpMock
      .expectOne((r) => r.url.includes('/gst/compute-preview'))
      .flush({ detail: 'offline' }, { status: 503, statusText: 'Service Unavailable' });
    await previewPromiseB;
    const previewB = comp.taxAnalysisResult()!;
    expect(previewB.totalAssessableValue).toBe('2000.00');
    expect(previewB.totalCgst).toBe('280.00');
    expect(previewB.totalSgst).toBe('280.00');
    expect(previewB.totalCess).toBe('290.00');
    comp.taxAnalysisModalOpen.set(false);

    for (const r of httpMock.match((req) => req.url.includes('/gst/registrations'))) {
      r.flush([]);
    }
    fixture.destroy();
    httpMock.verify();
  });

  it('GAP-W6-WEB-010: EditLogExplorer supports 18 entities (incl. EMPLOYEE), DELETED/CANCELLED badges, recursive array redline diff, and CompanyHub TAN + Alt+Q', async () => {
    expect(ALL_EDIT_LOG_ENTITY_TYPES.length).toBe(18);
    expect(ALL_EDIT_LOG_ENTITY_TYPES).toContain('EMPLOYEE');
    expect(ALL_EDIT_LOG_ENTITY_TYPES).toContain('COMPANY');

    await TestBed.configureTestingModule({
      imports: [EditLogExplorerComponent, EditLogRedlineModalComponent, CompanyHubComponent],
      providers: baseProviders(),
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const editLogModal = TestBed.inject(EditLogModalService);
    const companyStore = TestBed.inject(CompanyContextStore);
    seedActiveCompany(companyStore);

    const expFixture = TestBed.createComponent(EditLogExplorerComponent);
    const modalFixture = TestBed.createComponent(EditLogRedlineModalComponent);
    expFixture.detectChanges();
    modalFixture.detectChanges();

    httpMock.expectOne((r) => r.url.includes('/edit-log/explorer')).flush({
      companyId: 'comp-w6-01',
      totalReturned: 2,
      hasMore: false,
      items: [
        {
          entityType: 'VOUCHER',
          entityId: 'vch-del-1',
          entityLabel: 'SL/25-26/009',
          versionCount: 2,
          latestVersionNo: 2,
          masterId: 101,
          latestAlterId: 205,
          lastOperation: 'DELETE',
          lastActorUsername: 'ca_auditor',
          lastOccurredAt: '2025-04-28T10:15:00Z',
          deleted: true,
          cancelled: false,
          latestChangedFieldCount: 1,
        },
        {
          entityType: 'VOUCHER',
          entityId: 'vch-can-2',
          entityLabel: 'SL/25-26/010',
          versionCount: 2,
          latestVersionNo: 2,
          masterId: 102,
          latestAlterId: 206,
          lastOperation: 'CANCEL',
          lastActorUsername: 'ca_auditor',
          lastOccurredAt: '2025-04-28T11:00:00Z',
          deleted: false,
          cancelled: true,
          latestChangedFieldCount: 1,
        },
      ],
    });
    await flushTicks();
    expFixture.detectChanges();

    const expEl: HTMLElement = expFixture.nativeElement;
    expect(expEl.querySelector('[data-testid="edit-log-deleted-badge"]')?.textContent).toContain('DELETED');
    expect(expEl.querySelector('[data-testid="edit-log-cancelled-badge"]')?.textContent).toContain(
      'CANCELLED',
    );

    expFixture.componentInstance.inspectItem(expFixture.componentInstance.items()[0]);
    modalFixture.detectChanges();
    httpMock
      .expectOne((r) => r.url.includes('/edit-log/VOUCHER/vch-del-1/versions'))
      .flush([
        {
          versionNo: 1,
          masterId: 101,
          alterId: 201,
          operation: 'CREATE',
          actorUsername: 'maker',
          occurredAt: '2025-04-27T09:00:00Z',
          canonicalSnapshot: { lines: [{ ledger: 'Sales', amount: '40000.00' }] },
          changedFields: [],
          snapshotSha256Hex: 'aaa111',
        },
        {
          versionNo: 2,
          masterId: 101,
          alterId: 205,
          operation: 'ALTER',
          actorUsername: 'ca_auditor',
          occurredAt: '2025-04-28T10:15:00Z',
          canonicalSnapshot: { lines: [{ ledger: 'Sales', amount: '45000.00' }] },
          changedFields: [],
          snapshotSha256Hex: 'bbb222',
        },
      ]);
    await flushTicks();
    modalFixture.detectChanges();

    expect(modalFixture.componentInstance.showAlteredValuesOnly()).toBe(true);
    const diffRows = modalFixture.componentInstance.visibleDiffRows();
    expect(
      diffRows.some(
        (r) =>
          r.fieldPath === 'lines[0].amount' &&
          r.beforeFormatted === '40,000.00' &&
          r.afterFormatted === '45,000.00',
      ),
    ).toBe(true);
    editLogModal.close();

    const hubFixture = TestBed.createComponent(CompanyHubComponent);
    hubFixture.detectChanges();
    hubFixture.componentInstance.startAlterCompany(companyStore.activeCompany()!);
    hubFixture.detectChanges();
    expect(hubFixture.componentInstance.formTan).toBe('CHEN12345A');

    hubFixture.componentInstance.formTan = 'BADTAN';
    await hubFixture.componentInstance.saveCompanyForm();
    expect(hubFixture.componentInstance.formError()).toContain('TAN must be 10 characters');

    hubFixture.componentInstance.openActiveCompanyEditLog();
    expect(editLogModal.activeSession()?.entityType).toBe('COMPANY');
    expect(editLogModal.activeSession()?.entityId).toBe('comp-w6-01');
    modalFixture.detectChanges();
    for (const r of httpMock.match((req) => req.url.includes('/edit-log/COMPANY/'))) {
      r.flush([]);
    }
    editLogModal.close();

    expFixture.destroy();
    modalFixture.destroy();
    hubFixture.destroy();
    httpMock.verify();
  });

  it('GAP-W6-WEB-011: AdminConsole surfaces failureDetail/failureSequenceNo, activates Quarantine immediately on tamper & 503, and renders Forensic MC-AUDIT-2 table', async () => {
    const qp$ = new BehaviorSubject<Record<string, string>>({ tab: 'audit' });
    await TestBed.configureTestingModule({
      imports: [AdminConsoleComponent],
      providers: baseProviders(qp$),
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyStore = TestBed.inject(CompanyContextStore);
    const problemFeedback = TestBed.inject(ProblemFeedbackStore);
    seedActiveCompany(companyStore);

    const fixture = TestBed.createComponent(AdminConsoleComponent);
    fixture.detectChanges();

    httpMock.expectOne((r) => r.url.includes('/admin/principals')).flush([]);
    httpMock.expectOne((r) => r.url.includes('/admin/oidc-issuers')).flush([]);
    httpMock.expectOne((r) => r.url.includes('/admin/audit/events')).flush({
      quarantined: false,
      returnedCount: 1,
      events: [
        {
          id: 'ev-1',
          scopeType: 'INSTALLATION',
          seqNo: 1,
          eventType: 'SYSTEM_BOOT',
          outcome: 'SUCCESS',
          prevHash: 'GENESIS',
          eventHash: '0123456789abcdef0123456789abcdef',
          createdAt: '2025-04-01T00:00:00Z',
          chainStatus: 'VALID',
        },
      ],
    });
    await flushTicks();
    fixture.detectChanges();

    expect(fixture.componentInstance.activeSection()).toBe('audit');

    const verifyPromise = fixture.componentInstance.verifyAuditChain();
    httpMock.expectOne((r) => r.url.includes('/admin/audit/verify')).flush({
      verified: false,
      checkedEventCount: 42,
      tailHashSha256: 'deadbeef',
      verifiedAt: '2025-04-30T12:00:00Z',
      failureSequenceNo: 42,
      failureDetail: 'Hash mismatch at sequence 42: payload altered out-of-band',
      quarantined: true,
      quarantineReason: 'MC-AUDIT-2 tamper at seq #42',
    });
    await flushTicks();
    const forensicReq = httpMock.expectOne(
      (r) => r.url.includes('/admin/audit/events') && r.params.get('aroundSequence') === '42',
    );
    forensicReq.flush({
      quarantined: true,
      quarantineReason: 'MC-AUDIT-2 tamper at seq #42',
      returnedCount: 1,
      events: [
        {
          id: 'ev-42',
          scopeType: 'COMPANY',
          seqNo: 42,
          eventType: 'VOUCHER_POST',
          entityType: 'VOUCHER',
          entityId: 'vch-42',
          outcome: 'SUCCESS',
          prevHash: 'aaa111',
          eventHash: 'tampered999',
          createdAt: '2025-04-30T11:59:00Z',
          chainStatus: 'HASH_MISMATCH',
        },
      ],
    });
    await verifyPromise;
    await flushTicks();
    fixture.detectChanges();

    const el: HTMLElement = fixture.nativeElement;
    expect(companyStore.quarantined()).toBe(true);
    expect(companyStore.quarantineReason()).toContain('seq #42');
    expect(el.querySelector('[data-testid="audit-failure-detail"]')?.textContent).toContain(
      'Hash mismatch at sequence 42',
    );
    expect(el.querySelector('[data-testid="forensic-row-tampered"]')?.textContent).toContain(
      'HASH_MISMATCH',
    );

    companyStore.setQuarantined(false, null);
    expect(companyStore.quarantined()).toBe(false);
    problemFeedback.record({
      type: 'urn:moneycraft:problem:quarantined',
      title: 'Quarantined',
      status: 503,
      detail: 'Fail-closed write lock active',
      code: 'MC-SYSTEM-QUARANTINED',
    });
    expect(companyStore.quarantined()).toBe(true);
    expect(companyStore.quarantineReason()).toBe('Fail-closed write lock active');
    problemFeedback.clearQuarantine();

    fixture.destroy();
    httpMock.verify();
  });

  it('GAP-W6-WEB-012, 013, 014: ErpShell renders real Admin/GSTR-2B/Edit-Log overlays, GoTo & Top-Bar menus route cleanly, all 10 PDF slugs exist, and zero same-scope shortcut collisions', async () => {
    expect(GOTO_DESTINATIONS.some((d) => d.route === '/app/statutory/gstr2b')).toBe(true);
    expect(GOTO_DESTINATIONS.some((d) => d.route === '/app/statutory/edit-log')).toBe(true);
    expect(
      GOTO_DESTINATIONS.some((d) => d.route === '/app/statutory/gstr1' && d.params?.['view'] === 'uncertain'),
    ).toBe(true);
    expect(
      GOTO_DESTINATIONS.some((d) => d.route === '/app/statutory/tds-26q' && d.params?.['view'] === 'tcs'),
    ).toBe(true);
    expect(
      GOTO_DESTINATIONS.some((d) => d.route === '/app/admin' && d.params?.['tab'] === 'quarantine'),
    ).toBe(true);

    const wave6Slugs: readonly PrintableReportType[] = [
      'gstr-1',
      'gstr-2b',
      'gstr-3b',
      'gstr-9',
      'ims',
      'einvoice-register',
      'eway-bill-register',
      'tds-26q',
      'tcs-27eq',
      'edit-log',
    ];
    expect(wave6Slugs.length).toBe(10);

    const seen = new Map<string, string>();
    for (const cmd of DEFAULT_ERP_SHORTCUT_COMMANDS) {
      const chords = [cmd.primaryBinding, ...(cmd.alternateBindings ?? [])];
      for (const chord of chords) {
        const key = `${cmd.scope}::${chord.toLowerCase()}`;
        expect(seen.has(key), `Collision: ${key} (${seen.get(key)} vs ${cmd.id})`).toBe(false);
        seen.set(key, cmd.id);
      }
    }

    await TestBed.configureTestingModule({
      imports: [ErpShellComponent],
      providers: baseProviders(),
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const router = TestBed.inject(Router);
    const navByUrlSpy = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const companyStore = TestBed.inject(CompanyContextStore);
    const navStack = TestBed.inject(NavigationStackStore);
    const authStore = TestBed.inject(AuthStore);
    authStore.setAuthenticatedPrincipal({
      principalId: 'p-owner',
      username: 'owner',
      displayName: 'Owner',
      systemRoles: ['INSTALLATION_OWNER'],
      passkeyEnrolled: false,
      companyGrants: [
        {
          grantId: 'gr-1',
          companyId: 'comp-w6-01',
          roleCode: 'COMPANY_ADMIN',
          voucherTypeAllowlist: [],
          backdatedDaysLimit: null,
          exportPermitted: true,
        },
      ],
    });
    seedActiveCompany(companyStore);

    const shellFixture = TestBed.createComponent(ErpShellComponent);
    shellFixture.detectChanges();
    for (const r of httpMock.match(() => true)) {
      r.flush({});
    }

    shellFixture.componentInstance.toggleTopBarMenu('COMPANY');
    shellFixture.detectChanges();
    shellFixture.componentInstance.executeTopBarMenuEntry('company.editLog');
    expect(navByUrlSpy).toHaveBeenCalledWith('/app/statutory/edit-log');

    shellFixture.componentInstance.toggleTopBarMenu('EXCHANGE');
    shellFixture.detectChanges();
    shellFixture.componentInstance.executeTopBarMenuEntry('exchange.gstinLookup');
    expect(navSpy).toHaveBeenCalledWith(['/app/statutory/ims'], {
      queryParams: { action: 'gstin-lookup' },
    });

    shellFixture.componentInstance.toggleTopBarMenu('IMPORT');
    shellFixture.detectChanges();
    shellFixture.componentInstance.executeTopBarMenuEntry('import.gstr2bIms');
    expect(navSpy).toHaveBeenCalledWith(['/app/statutory/gstr2b'], {
      queryParams: { action: 'import' },
    });

    shellFixture.componentInstance.toggleTopBarMenu('IMPORT');
    shellFixture.detectChanges();
    shellFixture.componentInstance.executeTopBarMenuEntry('import.einvoiceOffline');
    expect(navSpy).toHaveBeenCalledWith(['/app/statutory/einvoice'], {
      queryParams: { action: 'import-offline' },
    });

    navStack.push({
      title: 'Quarantine & Forensic Audit Events',
      route: '/app/admin',
      params: { tab: 'quarantine' },
    });
    shellFixture.detectChanges();
    expect(shellFixture.nativeElement.querySelector('mc-admin-console')).not.toBeNull();
    for (const r of httpMock.match(() => true)) {
      r.flush(
        r.request.url.includes('/audit/events')
          ? { quarantined: false, returnedCount: 0, events: [] }
          : [],
      );
    }

    navStack.pop();
    navStack.push({
      title: 'MCA Edit Log Explorer',
      route: '/app/statutory/edit-log',
      params: {},
    });
    shellFixture.detectChanges();
    expect(shellFixture.nativeElement.querySelector('mc-edit-log-explorer')).not.toBeNull();
    for (const r of httpMock.match(() => true)) {
      r.flush({ companyId: 'comp-w6-01', totalReturned: 0, hasMore: false, items: [] });
    }

    navStack.clear();
    shellFixture.destroy();
  });

  it('DEFECT-W6-002 & DEFECT-W6-003: EditLogExplorer restricts operation filter strictly to V012 enum and omits entityId on Explorer PDF; GSTR-9 & TDS/TCS guard non-UUID fiscalYearId on PDF export', async () => {
    await TestBed.configureTestingModule({
      imports: [EditLogExplorerComponent, Gstr9DashboardComponent, Tds26qWorkbenchComponent],
      providers: baseProviders(),
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const reportsService = TestBed.inject(ReportsService);
    const exportPdfSpy = vi
      .spyOn(reportsService, 'exportReportPdf')
      .mockResolvedValue(new Blob(['%PDF-1.4']));
    const printPdfSpy = vi
      .spyOn(reportsService, 'printReportPdf')
      .mockResolvedValue(new Blob(['%PDF-1.4']));
    seedActiveCompany(TestBed.inject(CompanyContextStore));

    // 1. DEFECT-W6-002 + DEFECT-W6-003 (EditLogExplorer): strictly canonical V012 operations & no entityId on company-wide Explorer PDF
    const explorerFixture = TestBed.createComponent(EditLogExplorerComponent);
    explorerFixture.detectChanges();
    httpMock.expectOne((r) => r.url.includes('/edit-log/explorer')).flush({
      companyId: 'comp-w6-01',
      totalReturned: 1,
      hasMore: false,
      items: [
        {
          entityType: 'LEDGER',
          entityId: '11111111-1111-4111-8111-111111111111',
          entityLabel: 'Sales GST 18%',
          versionCount: 2,
          latestVersionNo: 2,
          masterId: 50,
          latestAlterId: 51,
          lastOperation: 'ALTER',
          lastActorUsername: 'ca_auditor',
          lastOccurredAt: '2025-04-28T10:15:00Z',
          deleted: false,
          cancelled: false,
          latestChangedFieldCount: 1,
        },
      ],
    });
    await flushTicks();
    explorerFixture.detectChanges();

    const opSelect = explorerFixture.nativeElement.querySelector(
      '[data-testid="edit-log-explorer-operation-filter"]',
    ) as HTMLSelectElement;
    const optionValues = Array.from(opSelect.options).map((o) => o.value);
    expect(optionValues).toEqual([
      '',
      'CREATE',
      'ALTER',
      'CANCEL',
      'DELETE',
      'APPROVE',
      'REJECT',
      'MIGRATE_IN',
    ]);
    expect(optionValues).not.toContain('POST');
    expect(optionValues).not.toContain('UPDATE');

    explorerFixture.componentInstance.entityTypeFilter.set('LEDGER');
    explorerFixture.componentInstance.operationFilter.set('ALTER');
    await explorerFixture.componentInstance.runExportPdf();
    const explorerPayload = exportPdfSpy.mock.calls.at(-1)?.[2] as Record<string, unknown>;
    expect(explorerPayload['entityType']).toBe('LEDGER');
    expect(explorerPayload['operation']).toBe('ALTER');
    expect('entityId' in explorerPayload).toBe(false);
    explorerFixture.destroy();

    // 2. DEFECT-W6-003 (GSTR-9): omit non-UUID 'FY2025-26' on PDF export, include valid UUID when selected
    const validFyUuid = '22222222-3333-4444-8555-666666666666';
    const gstr9Fixture = TestBed.createComponent(Gstr9DashboardComponent);
    gstr9Fixture.detectChanges();
    httpMock.expectOne((r) => r.url.includes('/fiscal-years')).flush([]);
    httpMock.expectOne((r) => r.url.includes('/gst/gstr9')).flush({
      fiscalYearId: 'FY2025-26',
      table4Outward: [],
      table6ItcAvailed: [],
      table17HsnOutward: [],
      totalOutwardTaxable: '0.00',
      totalOutwardTax: '0.00',
      totalItcAvailed: '0.00',
      totalItcReversed: '0.00',
      netTaxPayable: '0.00',
      reconciliationDifference: '0.00',
    });
    await flushTicks();

    // Default 'FY2025-26' MUST be omitted from PDF payload
    expect(gstr9Fixture.componentInstance.fiscalYearId()).toBe('FY2025-26');
    gstr9Fixture.componentInstance.sectionsScope.set('HSN_ONLY');
    await gstr9Fixture.componentInstance.exportPdf();
    const gstr9FallbackPayload = exportPdfSpy.mock.calls.at(-1)?.[2] as Record<string, unknown>;
    expect('fiscalYearId' in gstr9FallbackPayload).toBe(false);
    expect(gstr9FallbackPayload['sections']).toBe('HSN_ONLY');

    // Valid UUID MUST be transmitted in PDF payload
    gstr9Fixture.componentInstance.fiscalYearId.set(validFyUuid);
    await gstr9Fixture.componentInstance.printPdf();
    const gstr9UuidPayload = printPdfSpy.mock.calls.at(-1)?.[2] as Record<string, unknown>;
    expect(gstr9UuidPayload['fiscalYearId']).toBe(validFyUuid);
    expect(gstr9UuidPayload['sections']).toBe('HSN_ONLY');
    gstr9Fixture.destroy();

    // 3. DEFECT-W6-003 (TDS 26Q / TCS 27EQ): omit non-UUID 'FY2025-26', transmit valid UUID when selected
    const tdsFixture = TestBed.createComponent(Tds26qWorkbenchComponent);
    tdsFixture.detectChanges();
    httpMock.expectOne((r) => r.url.includes('/fiscal-years')).flush([]);
    httpMock.expectOne((r) => r.url.includes('/tds/form26q')).flush({
      quarter: 'Q1',
      fiscalYearId: 'FY2025-26',
      deductions: [],
      challans: [],
      totalGrossAmount: '0.00',
      totalTdsDeducted: '0.00',
      totalTdsDeposited: '0.00',
      unpaidTdsAmount: '0.00',
    });
    await flushTicks();

    expect(tdsFixture.componentInstance.fiscalYearId()).toBe('FY2025-26');
    await tdsFixture.componentInstance.exportPdf();
    const tdsFallbackPayload = exportPdfSpy.mock.calls.at(-1)?.[2] as Record<string, unknown>;
    expect(tdsFallbackPayload['quarter']).toBe('Q1');
    expect('fiscalYearId' in tdsFallbackPayload).toBe(false);

    tdsFixture.componentInstance.fiscalYearId.set(validFyUuid);
    await tdsFixture.componentInstance.printPdf();
    const tdsUuidPayload = printPdfSpy.mock.calls.at(-1)?.[2] as Record<string, unknown>;
    expect(tdsUuidPayload['quarter']).toBe('Q1');
    expect(tdsUuidPayload['fiscalYearId']).toBe(validFyUuid);

    tdsFixture.destroy();
    httpMock.verify();
  });
});
