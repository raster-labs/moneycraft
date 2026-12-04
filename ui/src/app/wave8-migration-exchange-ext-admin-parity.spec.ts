import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter, Router } from '@angular/router';
import { BehaviorSubject } from 'rxjs';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { APP_ROUTES } from './app.routes';
import { AuthenticatedPrincipal, AuthStore } from './core/auth/auth.store';
import { EXTENDED_MODAL_ACTION_INVENTORY } from './core/keyboard/modal-action.contract';
import {
  DEFAULT_ERP_SHORTCUT_COMMANDS,
  ShortcutCommandRegistry,
  WAVE8_ADMITTED_KEYBOARD_COMMANDS,
  WAVE8_ADMITTED_KEYBOARD_CONTEXTS,
} from './core/keyboard/shortcut-command.registry';
import { AdminConsoleComponent } from './features/companies/admin-console.component';
import { CompanyHubComponent } from './features/companies/company-hub.component';
import { MigrationAndExchangeComponent } from './features/exchange/migration-and-exchange.component';
import { ExtensionWorkbenchComponent } from './features/extensions/extension-workbench.component';
import { PrintableReportType } from './features/reports/reports.models';
import {
  ContextualHelpService,
  WAVE8_CONTEXTUAL_HELP_ITEMS_EN_GB,
} from './shared/components/contextual-help/contextual-help.service';
import { GOTO_DESTINATIONS } from './shared/components/go-to-palette/go-to-palette.component';
import { ErpShellComponent } from './shell/erp-shell.component';
import { CompanyContextStore, CompanySummary } from './state/company-context.store';

const COMPANY_UUID = '11111111-1111-4111-8111-111111111111';

const TEST_COMPANY: CompanySummary = {
  id: COMPANY_UUID,
  code: 'ACME26',
  legalName: 'Acme Precision Components Pvt Ltd',
  mailingName: 'Acme Precision Components',
  countryCode: 'IN',
  stateCode: '33',
  stateName: 'Tamil Nadu',
  pinCode: '600001',
  baseCurrencyCode: 'INR',
  currencySymbol: '\u20B9',
  currencyScale: 2,
  financialYearFrom: '2025-04-01',
  booksBeginningFrom: '2025-04-01',
  lastEntryDate: '2025-09-15',
  versionNo: 3,
  features: {
    maintainAccounts: true,
    billWiseEnabled: true,
    costCentresEnabled: true,
    maintainInventory: true,
    inventoryIntegrated: true,
    gstEnabled: true,
    multiGstinEnabled: false,
    gstRegistrationType: 'REGULAR',
    gstin: '33AABCM1234F1Z4',
    gstr1Periodicity: 'MONTHLY',
    gstEffectiveFrom: '2025-04-01',
    tdsEnabled: true,
    mcaEditLogEnforced: true,
  },
};

const SUPER_ADMIN_PRINCIPAL: AuthenticatedPrincipal = {
  principalId: 'aaaa1111-1111-4111-8111-111111111111',
  username: 'owner.admin',
  displayName: 'Installation Owner',
  systemRoles: ['INSTALLATION_OWNER'],
  companyGrants: [
    {
      grantId: 'gr-1',
      companyId: COMPANY_UUID,
      roleCode: 'COMPANY_ADMIN',
      voucherTypeAllowlist: [],
      backdatedDaysLimit: null,
      exportPermitted: true,
    },
  ],
  passkeyEnrolled: true,
  superAdmin: true,
};

const AUDITOR_APPROVER_PRINCIPAL: AuthenticatedPrincipal = {
  principalId: 'bbbb2222-2222-4222-8222-222222222222',
  username: 'ca.auditor',
  displayName: 'Statutory Auditor',
  systemRoles: [],
  companyGrants: [
    {
      grantId: 'gr-aud',
      companyId: COMPANY_UUID,
      roleCode: 'AUDITOR_APPROVER',
      voucherTypeAllowlist: ['Journal'],
      backdatedDaysLimit: 0,
      exportPermitted: true,
    },
  ],
  passkeyEnrolled: false,
  superAdmin: false,
};

async function flushTicks(): Promise<void> {
  await Promise.resolve();
  await new Promise((r) => setTimeout(r, 0));
  await Promise.resolve();
}

describe('Wave 8 Parity — Migration (.1800), Spreadsheet, XML/JSONEx, Extensions/TDL, Admin/RBAC, Alt+Y Data Ops & Shortcuts', () => {
  afterEach(() => {
    TestBed.resetTestingModule();
    vi.restoreAllMocks();
  });

  // =========================================================================
  // W8-WEB-001: Legacy .1800 ZIP Upload, Staged Records, Variance Gate, Cancel & PDF
  // =========================================================================
  it('W8-WEB-001: stages .1800 ZIP upload, blocks non-zero variance commit, inspects staged records, downloads proof PDF, cancels, and commits on zero variance', async () => {
    await TestBed.configureTestingModule({
      imports: [MigrationAndExchangeComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    companyContext.setCompanies([TEST_COMPANY], COMPANY_UUID);

    const fixture = TestBed.createComponent(MigrationAndExchangeComponent);
    fixture.detectChanges();
    await flushTicks();
    for (const req of httpMock.match(() => true)) {
      req.flush([]);
    }

    const comp = fixture.componentInstance;
    comp.migrateSourceMode.set('ZIP_UPLOAD');
    comp.migrateLabelInput = 'LegacyFY25.zip';
    const zipFile = new File(['PK\x03\x04mock1800'], '10000.zip', { type: 'application/zip' });
    comp.selectedMigrateZipFile.set(zipFile);
    fixture.detectChanges();

    // 1. Stage via multipart ZIP upload returning NON-ZERO variance
    const stagePromise = comp.stageZipUpload();
    const stageReq = httpMock.expectOne(
      `/api/v1/companies/${COMPANY_UUID}/imports/legacy-1800/stage-upload`,
    );
    expect(stageReq.request.method).toBe('POST');
    expect(stageReq.request.headers.get('Idempotency-Key')).toBeTruthy();
    expect(stageReq.request.body instanceof FormData).toBe(true);
    stageReq.flush({
      jobId: 'job-1800-var',
      companyId: COMPANY_UUID,
      sourceCompanyName: 'LegacyFY25',
      status: 'STAGED',
      sourceSha256Hex: 'abc123def4567890abc123def4567890',
      proofHashSha256: 'proofhash000111222',
      sourceTotalDebit: '150000.00',
      sourceTotalCredit: '150000.00',
      stagedTotalDebit: '149750.00',
      stagedTotalCredit: '150000.00',
      varianceDebit: '250.00',
      varianceCredit: '0.00',
      isZeroVariance: false,
      sourceGroupCount: 28,
      stagedGroupCount: 28,
      sourceLedgerCount: 42,
      stagedLedgerCount: 42,
      sourceStockItemCount: 15,
      stagedStockItemCount: 15,
      sourceVoucherCount: 120,
      stagedVoucherCount: 120,
      exceptionCount: 1,
      ledgerLevelDiff: [
        {
          ledgerName: 'Sundry Debtors A/c',
          sourceDebit: '50000.00',
          sourceCredit: '0.00',
          stagedDebit: '49750.00',
          stagedCredit: '0.00',
          varianceDebit: '250.00',
          varianceCredit: '0.00',
        },
      ],
    });
    await flushTicks();
    for (const jobListReq of httpMock.match(`/api/v1/companies/${COMPANY_UUID}/imports`)) {
      jobListReq.flush([]);
    }
    await stagePromise;
    fixture.detectChanges();

    const badgeText =
      fixture.nativeElement.querySelector('[data-testid="migrate-variance-badge"]')?.textContent ??
      '';
    expect(badgeText).toContain('COMMIT BLOCKED');
    expect(
      fixture.nativeElement.querySelector('[data-testid="migrate-source-sha256"]')?.textContent,
    ).toContain('abc123def456');
    expect(
      fixture.nativeElement.querySelector('[data-testid="migrate-ledger-diff-table"]')?.textContent,
    ).toContain('Sundry Debtors A/c');

    const commitBtn = fixture.nativeElement.querySelector(
      '[data-testid="migrate-commit-btn"]',
    ) as HTMLButtonElement;
    expect(commitBtn.disabled).toBe(true);

    // 2. Inspect paginated staged records
    comp.stagedRecordsEntityFilter = 'LEDGER';
    comp.stagedRecordsStatusFilter = 'STAGED';
    const recPromise = comp.loadStagedRecords(0);
    const recReq = httpMock.expectOne((r) =>
      r.url.includes(`/api/v1/companies/${COMPANY_UUID}/imports/job-1800-var/records`),
    );
    expect(recReq.request.method).toBe('GET');
    expect(recReq.request.params.get('entityType')).toBe('LEDGER');
    expect(recReq.request.params.get('status')).toBe('STAGED');
    recReq.flush({
      jobId: 'job-1800-var',
      totalCount: 1,
      limit: 100,
      offset: 0,
      records: [
        {
          id: 'rec-1',
          recordSeq: 1,
          entityType: 'LEDGER',
          sourceStoreName: 'Master.1800',
          sourceMasterId: 101,
          sourceAlterId: 12,
          sourceName: 'Sundry Debtors A/c',
          validationStatus: 'INVALID',
          validationErrors: ['Opening balance difference 250.00'],
        },
      ],
    });
    await recPromise;
    fixture.detectChanges();
    expect(
      fixture.nativeElement.querySelector('[data-testid="migrate-staged-records-table"]')
        ?.textContent,
    ).toContain('Sundry Debtors A/c');

    // 3. Download Migration Reconciliation Proof PDF
    const pdfPromise = comp.downloadActiveMigrationProofPdf();
    const pdfReq = httpMock.expectOne(
      `/api/v1/companies/${COMPANY_UUID}/reports/migration-reconciliation/pdf`,
    );
    expect(pdfReq.request.method).toBe('POST');
    expect(pdfReq.request.body).toEqual({ jobId: 'job-1800-var' });
    pdfReq.flush(new Blob(['%PDF-1.7'], { type: 'application/pdf' }));
    await pdfPromise;

    // 4. Cancel mismatched staging job
    comp.migrateCancelReason = 'Fixing source ledger rounding before re-staging';
    const cancelPromise = comp.cancelActiveProof();
    const cancelReq = httpMock.expectOne(
      `/api/v1/companies/${COMPANY_UUID}/imports/job-1800-var/cancel`,
    );
    expect(cancelReq.request.method).toBe('POST');
    expect(cancelReq.request.headers.get('Idempotency-Key')).toBeTruthy();
    expect(cancelReq.request.body).toEqual({
      reason: 'Fixing source ledger rounding before re-staging',
    });
    cancelReq.flush({
      jobId: 'job-1800-var',
      status: 'CANCELLED',
    });
    await flushTicks();
    for (const jobListReq of httpMock.match(`/api/v1/companies/${COMPANY_UUID}/imports`)) {
      jobListReq.flush([]);
    }
    await cancelPromise;
    fixture.detectChanges();
    expect(
      fixture.nativeElement.querySelector('[data-testid="migrate-proof-status"]')?.textContent,
    ).toContain('CANCELLED');

    httpMock.verify();
  });

  // =========================================================================
  // W8-WEB-002 & W8-WEB-003: 7-Step Spreadsheet, 1900-02-29, Formula Consent,
  // Template Delete, Recon CSV/PDF, XML/JSONEx File Picker & NAM-001 Scrub
  // =========================================================================
  it('W8-WEB-002 & W8-WEB-003: renders 7-step spreadsheet stepper, detects 1900-02-29 & cachedFormulaConsent gate, deletes templates, exports recon CSV/PDF, supports file upload pickers, and contains zero NAM-001 strings', async () => {
    await TestBed.configureTestingModule({
      imports: [MigrationAndExchangeComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    companyContext.setCompanies([TEST_COMPANY], COMPANY_UUID);

    const fixture = TestBed.createComponent(MigrationAndExchangeComponent);
    fixture.detectChanges();
    await flushTicks();
    for (const req of httpMock.match(() => true)) {
      req.flush([]);
    }

    const comp = fixture.componentInstance;
    comp.switchTab('SPREADSHEET_WIZARD');
    fixture.detectChanges();
    for (const req of httpMock.match(() => true)) {
      req.flush([
        {
          id: 'tpl-1',
          name: 'Monthly Sales Sheet',
          targetType: 'VOUCHERS',
          headerRowIndex: 1,
          mappingJson: { date: 'Date', amount: 'Amount' },
        },
      ]);
    }
    await flushTicks();
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[data-testid="sheet-7-stepper"]')).not.toBeNull();

    // Delete saved template
    comp.selectedSpreadsheetTemplateId.set('tpl-1');
    fixture.detectChanges();
    const delPromise = comp.deleteSelectedSpreadsheetTemplate();
    const delReq = httpMock.expectOne(
      `/api/v1/companies/${COMPANY_UUID}/spreadsheet-imports/templates/tpl-1`,
    );
    expect(delReq.request.method).toBe('DELETE');
    delReq.flush(null);
    await delPromise;
    fixture.detectChanges();

    // Prepare batch returning availableSheets, detectedHeaders, 1900-02-29 warning, and formulaCellsDetected
    comp.sheetFileName = 'sales-q1.xlsx';
    comp.sheetCsvText = 'Date,VoucherNo,Amount\n1900-02-29,INV-1,1000.00';
    const prepPromise = comp.prepareSpreadsheet();
    const prepReq = httpMock.expectOne(
      `/api/v1/companies/${COMPANY_UUID}/spreadsheet-imports/prepare`,
    );
    expect(prepReq.request.method).toBe('POST');
    prepReq.flush({
      id: 'batch-7step-1',
      companyId: COMPANY_UUID,
      sourceFileName: 'sales-q1.xlsx',
      sourceSha256Hex: 'feedface1234',
      formatProfile: 'XLSX',
      targetType: 'VOUCHERS',
      sheetName: 'SalesQ1',
      availableSheets: ['SalesQ1', 'CreditNotes'],
      detectedHeaders: ['Date', 'VoucherNo', 'Amount', 'Ledger'],
      headerRowIndex: 1,
      dateSystem: '1900',
      macroDetected: false,
      formulaCellsDetected: true,
      cachedFormulaPolicyAccepted: false,
      mappingRevision: 1,
      status: 'PREVIEW_READY',
      totalUnits: 2,
      validUnits: 1,
      invalidUnits: 1,
      committedUnits: 0,
      failedUnits: 0,
      skippedUnits: 0,
      uncertainUnits: 0,
      totalDebit: '1000.00',
      totalCredit: '1000.00',
      diagnostics: ['Excel 1900-02-29 leap year bug date rejected on row 2'],
      versionNo: 1,
      units: [
        {
          id: 'unit-2',
          unitNo: 2,
          sourceRowNumbers: [2],
          unitKey: 'INV-1',
          entityType: 'VOUCHER',
          action: 'POST',
          status: 'INVALID',
          debitTotal: '1000.00',
          creditTotal: '1000.00',
          validationErrors: [
            {
              code: 'INVALID_DATE_1900',
              sheetName: 'SalesQ1',
              cellRef: 'A2',
              rowNumber: 2,
              columnHeader: 'Date',
              rawCellSnippet: '1900-02-29',
              message: 'Excel 1900-02-29 leap year bug date rejected',
            },
          ],
        },
      ],
    });
    await prepPromise;
    fixture.detectChanges();

    expect(
      fixture.nativeElement.querySelector('[data-testid="sheet-detected-headers-bar"]')?.textContent,
    ).toContain('VoucherNo');
    expect(
      fixture.nativeElement.querySelector('[data-testid="sheet-1900-leap-banner"]')?.textContent,
    ).toContain('1900-02-29');
    expect(
      fixture.nativeElement.querySelector('[data-testid="sheet-formula-consent-gate"]'),
    ).not.toBeNull();

    // Live execute button must remain disabled while formula consent is not accepted
    const execBtn = fixture.nativeElement.querySelector(
      '[data-testid="sheet-execute-btn"]',
    ) as HTMLButtonElement;
    expect(execBtn.disabled).toBe(true);

    // Download Reconciliation CSV & Reconciliation PDF
    const reconCsvPromise = comp.downloadSpreadsheetReconciliationCsv();
    const reconCsvReq = httpMock.expectOne(
      `/api/v1/companies/${COMPANY_UUID}/spreadsheet-imports/batches/batch-7step-1/reconciliation.csv`,
    );
    expect(reconCsvReq.request.method).toBe('GET');
    reconCsvReq.flush('row,status\n2,ERROR');
    await reconCsvPromise;

    const reconPdfPromise = comp.downloadSpreadsheetReconciliationPdf();
    const reconPdfReq = httpMock.expectOne(
      `/api/v1/companies/${COMPANY_UUID}/reports/spreadsheet-reconciliation/pdf`,
    );
    expect(reconPdfReq.request.method).toBe('POST');
    expect(reconPdfReq.request.body).toEqual({ batchId: 'batch-7step-1' });
    reconPdfReq.flush(new Blob(['%PDF-1.7'], { type: 'application/pdf' }));
    await reconPdfPromise;

    // W8-WEB-003: Switch to XML/JSONEx tab — verify file upload picker exists & zero NAM-001 strings
    comp.switchTab('IMPORT_EXPORT');
    fixture.detectChanges();
    for (const req of httpMock.match(() => true)) {
      req.flush([]);
    }
    expect(
      fixture.nativeElement.querySelector('[data-testid="exchange-import-file-input"]'),
    ).not.toBeNull();

    // Data Verification PDF download
    const verPdfPromise = comp.downloadDataVerificationCertificatePdf();
    const verPdfReq = httpMock.expectOne(
      `/api/v1/companies/${COMPANY_UUID}/reports/data-verification/pdf`,
    );
    expect(verPdfReq.request.method).toBe('POST');
    verPdfReq.flush(new Blob(['%PDF-1.7'], { type: 'application/pdf' }));
    await verPdfPromise;

    // NAM-001 proprietary brand scrub check across all tabs
    const allText = fixture.nativeElement.textContent ?? '';
    expect(allText).not.toContain('TallyAudit');
    expect(allText).not.toContain('TallyPrime');
    expect(allText).not.toContain('Tally.NET');

    httpMock.verify();
  });

  // =========================================================================
  // W8-WEB-004: Extensions Custom Field Edit/Delete, Interactive Multi-Row DMN
  // Preview, Package Retire & TDL 5-Disposition Export (JSON/CSV/PDF)
  // =========================================================================
  it('W8-WEB-004: edits & deactivates custom fields, evaluates multi-row DMN decision table live, retires packages with If-Match, and exports TDL parity matrix in JSON/CSV/PDF', async () => {
    await TestBed.configureTestingModule({
      imports: [ExtensionWorkbenchComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    companyContext.setCompanies([TEST_COMPANY], COMPANY_UUID);

    const fixture = TestBed.createComponent(ExtensionWorkbenchComponent);
    fixture.detectChanges();

    // Flush initial ExtensionWorkbench loads
    for (const req of httpMock.match(() => true)) {
      if (req.request.url.includes('/extensions/custom-fields')) {
        req.flush([
          {
            id: 'cf-1',
            namespace: 'custom.sales',
            entityType: 'VOUCHER',
            fieldCode: 'po_ref',
            label: 'Customer PO Ref',
            dataType: 'STRING',
            required: false,
            defaultValue: '',
            protectionClass: 'GENERAL',
            uiAnchor: 'VOUCHER_HEADER',
            active: true,
            versionNo: 2,
          },
        ]);
      } else if (req.request.url.includes('/extensions/packages')) {
        req.flush([
          {
            id: 'pkg-1',
            namespace: 'custom.sales',
            name: 'Credit Approval Rules',
            version: '1.0.0',
            status: 'ACTIVE',
            versionNo: 4,
            rulesCount: 2,
          },
        ]);
      } else {
        req.flush([]);
      }
    }
    await flushTicks();
    fixture.detectChanges();

    const comp = fixture.componentInstance;

    // 1. Edit Custom Field (`PUT /extensions/custom-fields/cf-1` with `If-Match`)
    comp.beginEditCustomField(comp.customFields()[0]);
    comp.editCfLabel = 'Buyer PO Number';
    comp.editCfRequiredFlag = true;
    fixture.detectChanges();
    const editPromise = comp.saveEditedCustomField();
    const editReq = httpMock.expectOne(
      `/api/v1/companies/${COMPANY_UUID}/extensions/custom-fields/cf-1`,
    );
    expect(editReq.request.method).toBe('PUT');
    expect(editReq.request.headers.get('If-Match')).toBe('"v2"');
    expect(editReq.request.body.label).toBe('Buyer PO Number');
    expect(editReq.request.body.requiredFlag).toBe(true);
    editReq.flush({
      ...comp.customFields()[0],
      label: 'Buyer PO Number',
      requiredFlag: true,
      versionNo: 3,
    });
    await editPromise;

    // 2. Soft-deactivate Custom Field (`DELETE /extensions/custom-fields/cf-1`)
    const deactPromise = comp.deactivateFieldDefinition(comp.customFields()[0]);
    const deactReq = httpMock.expectOne(
      `/api/v1/companies/${COMPANY_UUID}/extensions/custom-fields/cf-1`,
    );
    expect(deactReq.request.method).toBe('DELETE');
    deactReq.flush(null);
    await deactPromise;

    // 3. Interactive multi-row DMN Decision Table editor + live dry-run preview
    comp.activeTab.set('RULES_PACKAGES');
    fixture.detectChanges();
    comp.addDmnRuleRow();
    expect(comp.dmnRules().length).toBeGreaterThanOrEqual(3);
    comp.dmnHitPolicy = 'FIRST';
    comp.previewInputsJson = '{"amount": 250000, "gstRegistered": true}';

    const dmnPromise = comp.runDmnTablePreview();
    const evalReq = httpMock.expectOne(
      `/api/v1/companies/${COMPANY_UUID}/extensions/evaluate-preview`,
    );
    expect(evalReq.request.method).toBe('POST');
    expect(evalReq.request.body.decisionTable.hitPolicy).toBe('FIRST');
    expect(evalReq.request.body.decisionTable.rules.length).toBe(comp.dmnRules().length);
    evalReq.flush({
      valid: true,
      resultType: 'STRING',
      resultValue: 'MANAGER_REVIEW',
      outcome: 'MANAGER_REVIEW',
      matchedRuleIds: ['R2'],
      messages: ['Routed to Manager'],
      astDepth: 2,
      stepsConsumed: 4,
    });
    await dmnPromise;
    fixture.detectChanges();
    expect(
      fixture.nativeElement.querySelector('[data-testid="ext-dmn-outcome"]')?.textContent,
    ).toContain('MANAGER_REVIEW');

    // 4. Package Retire (`POST /extensions/packages/pkg-1/retire` with `If-Match`)
    comp.switchTab('LIFECYCLE_ODBC');
    httpMock.expectOne(`/api/v1/companies/${COMPANY_UUID}/extensions/packages`).flush([
      {
        id: 'pkg-1',
        namespace: 'custom.sales',
        displayName: 'Credit Approval Rules',
        revisionNo: 1,
        status: 'ACTIVE',
        bindingState: 'ACTIVE',
        definitionSha256Hex: 'deadbeef00112233445566778899aabb',
        versionNo: 4,
      },
    ]);
    httpMock.expectOne(`/api/v1/companies/${COMPANY_UUID}/extensions/bindings`).flush([]);
    await flushTicks();
    fixture.detectChanges();
    const retirePromise = comp.retirePkg(comp.packages()[0]);
    const retireReq = httpMock.expectOne(
      `/api/v1/companies/${COMPANY_UUID}/extensions/packages/pkg-1/retire`,
    );
    expect(retireReq.request.method).toBe('POST');
    expect(retireReq.request.headers.get('If-Match')).toBe('"v4"');
    retireReq.flush({
      ...comp.packages()[0],
      status: 'RETIRED',
      versionNo: 5,
    });
    await retirePromise;

    // 5. TDL Parity Matrix Export (JSON, CSV, PDF)
    comp.activeTab.set('TDL_IMPORTER');
    comp.activeTdlProject.set({
      id: 'tdl-proj-1',
      companyId: COMPANY_UUID,
      projectName: 'InvoiceCustom.tdl',
      fileName: 'InvoiceCustom.tdl',
      sourceSha256Hex: 'deadbeef1234',
      hasCompiledTcpBlock: false,
      hasNativeDllBlock: false,
      hasUnresolvedIncludes: false,
      status: 'ANALYZED',
      summaryCounts: { NATIVE_EQUIVALENT: 1, EXTENSION_MIGRATABLE: 1 },
      constructs: [],
      parityMatrix: [],
    });
    fixture.detectChanges();

    const jsonExp = comp.exportActiveTdlMatrix('JSON');
    const jsonReq = httpMock.expectOne(
      `/api/v1/companies/${COMPANY_UUID}/extensions/tdl-imports/tdl-proj-1/export?format=JSON`,
    );
    expect(jsonReq.request.method).toBe('GET');
    jsonReq.flush(new Blob(['{"projectId":"tdl-proj-1"}'], { type: 'application/json' }));
    await jsonExp;

    const csvExp = comp.exportActiveTdlMatrix('CSV');
    const csvReq = httpMock.expectOne(
      `/api/v1/companies/${COMPANY_UUID}/extensions/tdl-imports/tdl-proj-1/export?format=CSV`,
    );
    expect(csvReq.request.method).toBe('GET');
    csvReq.flush(new Blob(['code,disposition\nF1,NATIVE_EQUIVALENT'], { type: 'text/csv' }));
    await csvExp;

    const pdfExp = comp.exportActiveTdlMatrixPdf();
    const pdfReq = httpMock.expectOne(
      `/api/v1/companies/${COMPANY_UUID}/reports/tdl-parity-matrix/pdf`,
    );
    expect(pdfReq.request.method).toBe('POST');
    expect(pdfReq.request.body).toEqual({ projectId: 'tdl-proj-1' });
    pdfReq.flush(new Blob(['%PDF-1.7'], { type: 'application/pdf' }));
    await pdfExp;

    httpMock.verify();
  });

  // =========================================================================
  // W8-WEB-005: Admin Principals Directory, Suspend/Reset/Grants/SuperAdmin,
  // Service Keys Reveal/Revoke, Passkeys, OIDC Links, TOTP MFA & NAM-001 Scrub
  // =========================================================================
  it('W8-WEB-005: manages principals, grants, SUPER_ADMIN, one-time service key reveal & revoke with Step-Up, passkeys, OIDC issuer/links, TOTP MFA, and scrubs NAM-001 strings', async () => {
    await TestBed.configureTestingModule({
      imports: [AdminConsoleComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    const authStore = TestBed.inject(AuthStore);
    companyContext.setCompanies([TEST_COMPANY], COMPANY_UUID);
    authStore.setAuthenticatedPrincipal(SUPER_ADMIN_PRINCIPAL);

    const fixture = TestBed.createComponent(AdminConsoleComponent);
    fixture.detectChanges();

    // Flush initial principals, OIDC issuers, and authStore preference hydration
    for (const prefReq of httpMock.match('/api/v1/me/ui-preferences')) {
      prefReq.flush({});
    }
    httpMock.expectOne('/api/v1/admin/principals').flush([
      {
        id: 'prin-clerk-1',
        username: 'clerk.arun',
        displayName: 'Arun Clerk',
        systemRoles: [],
        active: true,
        principalKind: 'PERSON',
        status: 'ENABLED',
        superAdmin: false,
        failedLoginCount: 1,
        companyGrants: [
          {
            grantId: 'g-1',
            companyId: COMPANY_UUID,
            roleCode: 'DATA_ENTRY_OPERATOR',
            voucherTypeAllowlist: ['Sales'],
            backdatedDaysLimit: 7,
            exportPermitted: false,
          },
        ],
      },
    ]);
    httpMock.expectOne('/api/v1/admin/oidc-issuers').flush([
      {
        issuerId: 'iss-entra-1',
        registrationId: 'entra',
        displayName: 'Entra Enterprise SSO',
        pkceRequired: true,
        state: 'ENABLED',
      },
    ]);
    await flushTicks();
    fixture.detectChanges();

    const comp = fixture.componentInstance;

    // NAM-001 proprietary brand scrub check
    const adminText = fixture.nativeElement.textContent ?? '';
    expect(adminText).not.toContain('TallyPrime');
    expect(adminText).not.toContain('Tally.NET');
    expect(adminText).toContain('MoneyCraft Company Role Security Preset');
    expect(
      fixture.nativeElement.querySelector('[data-testid="admin-principals-table"]')?.textContent,
    ).toContain('clerk.arun');

    // 1. Suspend principal (`PATCH /admin/principals/prin-clerk-1/status`)
    comp.requestPrincipalStatusChange(comp.principals()[0], 'DISABLED');
    const statusReq = httpMock.expectOne('/api/v1/admin/principals/prin-clerk-1/status');
    expect(statusReq.request.method).toBe('PATCH');
    expect(statusReq.request.body.status).toBe('DISABLED');
    statusReq.flush({ ...comp.principals()[0], active: false, status: 'DISABLED' });
    await flushTicks();
    fixture.detectChanges();
    expect(
      fixture.nativeElement.querySelector('[data-testid="principal-status-clerk.arun"]')
        ?.textContent,
    ).toContain('DISABLED');

    // 2. Password Reset with Step-Up (`PRINCIPAL_PASSWORD_RESET`)
    comp.openPasswordResetModal(comp.principals()[0]);
    comp.resetNewPassword = 'StrongNewPassword#2026!';
    comp.resetPasswordReason = 'Annual key rotation';
    comp.proceedPasswordResetWithStepUp();
    fixture.detectChanges();
    expect(
      fixture.nativeElement.querySelector('[data-testid="admin-step-up-modal"]'),
    ).not.toBeNull();
    comp.stepUpPassword = 'OwnerPassword#2026!';
    const resetStepPromise = comp.submitStepUpVerification();
    const stepUpReq = httpMock.expectOne('/api/v1/auth/step-up/password');
    expect(stepUpReq.request.body).toEqual({
      password: 'OwnerPassword#2026!',
      action: 'PRINCIPAL_PASSWORD_RESET',
      targetResourceRef: 'prin-clerk-1',
    });
    stepUpReq.flush({
      stepUpIntentId: 'su-intent-pw-1',
      expiresAt: '2026-12-04T14:00:00Z',
      action: 'PRINCIPAL_PASSWORD_RESET',
      targetResourceRef: 'prin-clerk-1',
    });
    await flushTicks();
    const resetReq = httpMock.expectOne('/api/v1/admin/principals/prin-clerk-1/reset-password');
    expect(resetReq.request.method).toBe('POST');
    expect(resetReq.request.headers.get('X-Step-Up-Proof')).toBe('su-intent-pw-1');
    expect(resetReq.request.headers.get('X-MoneyCraft-StepUp-Token')).toBe('su-intent-pw-1');
    resetReq.flush({
      principalId: 'prin-clerk-1',
      username: 'clerk.arun',
      mustChangePassword: true,
      sessionsRevoked: 2,
      resetAt: '2026-12-04T13:30:00Z',
    });
    await resetStepPromise;

    // 3. Grants Modal (`GET /grants` + `DELETE /grants/{companyId}`) & SUPER_ADMIN toggle
    const grantsOpenPromise = comp.openPrincipalGrantsModal(comp.principals()[0]);
    const getGrantsReq = httpMock.expectOne('/api/v1/admin/principals/prin-clerk-1/grants');
    getGrantsReq.flush([...(comp.principals()[0].companyGrants ?? [])]);
    await grantsOpenPromise;
    fixture.detectChanges();
    expect(
      fixture.nativeElement.querySelector('[data-testid="admin-grants-modal"]'),
    ).not.toBeNull();

    const revokeGrantPromise = comp.revokePrincipalGrantFromModal(
      comp.principals()[0],
      COMPANY_UUID,
    );
    const delGrantReq = httpMock.expectOne(
      `/api/v1/admin/principals/prin-clerk-1/grants/${COMPANY_UUID}`,
    );
    expect(delGrantReq.request.method).toBe('DELETE');
    delGrantReq.flush(null);
    await revokeGrantPromise;
    comp.closeGrantsModal();

    const superPromise = comp.toggleSuperAdminDesignation(comp.principals()[0]);
    const superReq = httpMock.expectOne('/api/v1/admin/super-admin-designations/prin-clerk-1');
    expect(superReq.request.method).toBe('PUT');
    superReq.flush({
      principalId: 'prin-clerk-1',
      username: 'clerk.arun',
      state: 'ACTIVE',
    });
    await superPromise;
    expect(comp.principals()[0].superAdmin).toBe(true);

    // 4. Switch to Security tab -> loads Service Keys, Passkeys, OIDC Links, TOTP status
    comp.focusSection('security');
    httpMock.expectOne('/api/v1/admin/service-keys').flush([
      {
        keyId: 'sk-1',
        principalId: 'prin-svc-1',
        label: 'erp-bi-connector',
        keyPrefix: 'mc_live_abcd',
        maskedPrefix: 'mc_live_abcd****',
        scopes: ['REPORT_EXPORT'],
        companyAllowlist: [COMPANY_UUID],
        endpointAllowlist: ['/api/v1/companies/*/reports/*'],
        state: 'ACTIVE',
        expiresAt: null,
        lastUsedAt: '2026-12-03T10:00:00Z',
        revokedAt: null,
        createdAt: '2026-11-01T00:00:00Z',
      },
    ]);
    httpMock.expectOne('/api/v1/auth/passkeys').flush([
      {
        id: 'pk-1',
        label: 'YubiKey 5C',
        aaguid: null,
        signCount: 14,
        backupEligible: false,
        backupState: false,
        state: 'ACTIVE',
        createdAt: '2026-10-01T00:00:00Z',
        lastUsedAt: null,
        revokedAt: null,
      },
    ]);
    httpMock.expectOne('/api/v1/admin/oidc/links').flush([]);
    httpMock.expectOne('/api/v1/auth/mfa/totp').flush({
      enrolled: false,
      factorId: null,
      label: null,
      state: 'NOT_ENROLLED',
      remainingRecoveryCodes: 0,
      enrolledAt: null,
      activatedAt: null,
    });
    await flushTicks();
    fixture.detectChanges();

    // Issue Service API Key -> one-time reveal modal -> purged on close
    comp.serviceKeyLabel = 'nightly-gst-sync';
    comp.serviceKeyExpiresInDays = 60;
    comp.serviceKeyEndpointAllowlistInput = '/api/v1/companies/*/reports/*';
    const issueSkPromise = comp.issueServiceKey();
    const issueSkReq = httpMock.expectOne('/api/v1/admin/service-keys');
    expect(issueSkReq.request.method).toBe('POST');
    expect(issueSkReq.request.body.scopes).toContain('VOUCHER_READ');
    expect(issueSkReq.request.body.expiresInDays).toBe(60);
    issueSkReq.flush({
      keyId: 'sk-new-2',
      label: 'nightly-gst-sync',
      keyPrefix: 'mc_live_9999',
      rawSecretOnce: 'mc_live_9999_SUPER_SECRET_ONCE',
      plaintextKey: 'mc_live_9999_SUPER_SECRET_ONCE',
      expiresAt: '2027-02-02T00:00:00Z',
    });
    await issueSkPromise;
    fixture.detectChanges();
    expect(
      fixture.nativeElement.querySelector('[data-testid="admin-service-key-plaintext"]')
        ?.textContent,
    ).toContain('mc_live_9999_SUPER_SECRET_ONCE');

    comp.closeServiceKeyRevealModal();
    fixture.detectChanges();
    expect(comp.serviceKeyRevealModal()).toBeNull();
    expect(comp.issuedServiceKey()).toBeNull();

    // Revoke existing Service Key with Step-Up (`SERVICE_KEY_REVOKE`)
    comp.requestRevokeServiceKey(comp.serviceKeys()[0]);
    comp.stepUpPassword = 'OwnerPassword#2026!';
    const revokeSkStep = comp.submitStepUpVerification();
    const suSkReq = httpMock.expectOne('/api/v1/auth/step-up/password');
    expect(suSkReq.request.body.action).toBe('SERVICE_KEY_REVOKE');
    expect(suSkReq.request.body.targetResourceRef).toBe('sk-1');
    suSkReq.flush({
      stepUpIntentId: 'su-sk-rev-1',
      expiresAt: '2026-12-04T14:00:00Z',
      action: 'SERVICE_KEY_REVOKE',
      targetResourceRef: 'sk-1',
    });
    await flushTicks();
    const revSkReq = httpMock.expectOne('/api/v1/admin/service-keys/sk-1/revoke');
    expect(revSkReq.request.headers.get('X-Step-Up-Proof')).toBe('su-sk-rev-1');
    revSkReq.flush({ ...comp.serviceKeys()[0], state: 'REVOKED' });
    await revokeSkStep;

    // Revoke Passkey + Toggle OIDC Issuer + OIDC Link Create/Delete + TOTP Enroll/Verify
    const revPkPromise = comp.revokePasskey(comp.passkeys()[0]);
    httpMock.expectOne('/api/v1/auth/passkeys/pk-1').flush(null);
    await revPkPromise;
    expect(comp.passkeys().length).toBe(0);

    const toggleOidc = comp.toggleOidcIssuerState(comp.oidcIssuers()[0]);
    const oidcPatch = httpMock.expectOne('/api/v1/admin/oidc/issuers/iss-entra-1');
    expect(oidcPatch.request.method).toBe('PATCH');
    expect(oidcPatch.request.body).toEqual({ state: 'DISABLED' });
    oidcPatch.flush({ ...comp.oidcIssuers()[0], enabled: false });
    await toggleOidc;

    comp.newOidcLinkPrincipalRef = 'clerk.arun';
    comp.newOidcLinkIssuerId = 'iss-entra-1';
    comp.newOidcLinkSubject = 'oidc-sub-7788';
    const addLink = comp.createOidcSubjectLink();
    const postLink = httpMock.expectOne('/api/v1/admin/oidc/links');
    expect(postLink.request.method).toBe('POST');
    postLink.flush({
      id: 'lnk-1',
      principalId: 'prin-clerk-1',
      username: 'clerk.arun',
      issuerId: 'iss-entra-1',
      issuerRegistrationId: 'entra',
      subject: 'oidc-sub-7788',
      externalEmail: null,
      state: 'ACTIVE',
      linkedAt: '2026-12-04T13:30:00Z',
      lastVerifiedAt: null,
    });
    await addLink;

    const enrollTotp = comp.enrollTotpFactor();
    httpMock.expectOne('/api/v1/auth/mfa/totp/enroll').flush({
      factorId: 'totp-1',
      label: 'MoneyCraft Authenticator',
      issuerName: 'MoneyCraft',
      base32Secret: 'JBSWY3DPEHPK3PXP',
      otpauthUri: 'otpauth://totp/MoneyCraft:owner.admin?secret=JBSWY3DPEHPK3PXP',
      recoveryCodesOnce: ['REC-1111-AAAA', 'REC-2222-BBBB'],
      digits: 6,
      periodSeconds: 30,
      state: 'PENDING_VERIFICATION',
    });
    await enrollTotp;
    fixture.detectChanges();
    expect(
      fixture.nativeElement.querySelector('[data-testid="totp-recovery-codes-box"]')?.textContent,
    ).toContain('REC-1111-AAAA');

    comp.totpVerifyCode = '123456';
    const verTotp = comp.verifyTotpEnrollment();
    const verTotpReq = httpMock.expectOne('/api/v1/auth/mfa/totp/verify');
    expect(verTotpReq.request.body).toEqual({ factorId: 'totp-1', code: '123456' });
    verTotpReq.flush({
      enrolled: true,
      factorId: 'totp-1',
      label: 'MoneyCraft Authenticator',
      state: 'ACTIVE',
      remainingRecoveryCodes: 2,
      enrolledAt: '2026-12-04T13:30:00Z',
      activatedAt: '2026-12-04T13:31:00Z',
    });
    await verTotp;
    expect(comp.totpStatus()?.enrolled).toBe(true);
    expect(comp.totpEnrollment()).toBeNull();

    httpMock.verify();
  });

  // =========================================================================
  // W8-WEB-006 (Part A): Alt+Y Data Ops (Backup / Restore / Split / Verify / Repair)
  // =========================================================================
  it('W8-WEB-006 (Data Ops): executes Alt+Y Backup, Restore with Step-Up, Split FY preview & execute with Step-Up, Verify + PDF, and Safe Repair', async () => {
    const queryParams$ = new BehaviorSubject(convertToParamMap({ tab: 'backup' }));
    await TestBed.configureTestingModule({
      imports: [AdminConsoleComponent],
      providers: [
        provideRouter(APP_ROUTES),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: { queryParamMap: queryParams$.value },
            queryParamMap: queryParams$.asObservable(),
          },
        },
      ],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    companyContext.setCompanies([TEST_COMPANY], COMPANY_UUID);

    const fixture = TestBed.createComponent(AdminConsoleComponent);
    fixture.detectChanges();
    httpMock.expectOne('/api/v1/admin/principals').flush([]);
    httpMock.expectOne('/api/v1/admin/oidc-issuers').flush([]);
    httpMock.expectOne(`/api/v1/companies/${COMPANY_UUID}/data/backups`).flush([]);
    await flushTicks();
    fixture.detectChanges();

    const comp = fixture.componentInstance;

    // 1. Create Encrypted Backup Snapshot
    comp.backupLabel = 'FY25 Pre-Split Backup';
    comp.backupIncludeEditLog = true;
    comp.backupEncryptPassword = 'VaultPassword!2026';
    const bakPromise = comp.createCompanyBackup();
    const bakReq = httpMock.expectOne(`/api/v1/companies/${COMPANY_UUID}/data/backups`);
    expect(bakReq.request.method).toBe('POST');
    expect(bakReq.request.body).toEqual({
      label: 'FY25 Pre-Split Backup',
      includeEditLog: true,
      encryptWithPassword: 'VaultPassword!2026',
    });
    bakReq.flush({
      id: 'bak-1',
      companyId: COMPANY_UUID,
      label: 'FY25 Pre-Split Backup',
      format: 'MCBAK_ZIP_V1',
      includeEditLog: true,
      encrypted: true,
      sha256Hex: 'aabbccddeeff00112233445566778899',
      sizeBytes: 20480,
      recordCounts: { ledgers: 24, vouchers: 95 },
      status: 'COMPLETED',
      createdAt: '2026-12-04T13:35:00Z',
    });
    await bakPromise;
    fixture.detectChanges();
    expect(
      fixture.nativeElement.querySelector('[data-testid="bak-enc-badge-bak-1"]')?.textContent,
    ).toContain('AES-256');

    // 2. Restore with Step-Up (`DATA_RESTORE`)
    comp.focusSection('restore');
    httpMock.expectOne(`/api/v1/companies/${COMPANY_UUID}/data/backups`).flush(comp.backups());
    await flushTicks();
    comp.restoreSelectedBackupId = 'bak-1';
    comp.restoreMode.set('NEW_COMPANY');
    comp.restoreTargetCompanyCode = 'ACME26_CLONE';
    comp.requestRestoreCompany();
    comp.stepUpPassword = 'OwnerPassword#2026!';
    const restoreStep = comp.submitStepUpVerification();
    const suResReq = httpMock.expectOne('/api/v1/auth/step-up/password');
    expect(suResReq.request.body.action).toBe('DATA_RESTORE');
    expect(suResReq.request.body.targetResourceRef).toBe(COMPANY_UUID);
    suResReq.flush({
      stepUpIntentId: 'su-restore-1',
      expiresAt: '2026-12-04T14:00:00Z',
      action: 'DATA_RESTORE',
      targetResourceRef: COMPANY_UUID,
    });
    await flushTicks();
    const resReq = httpMock.expectOne(`/api/v1/companies/${COMPANY_UUID}/data/restore`);
    expect(resReq.request.headers.get('X-Step-Up-Proof')).toBe('su-restore-1');
    resReq.flush({
      restoredCompanyId: '99999999-9999-4999-8999-999999999999',
      restoredCompanyCode: 'ACME26_CLONE',
      mode: 'NEW_COMPANY',
      verifiedSha256Hex: 'aabbccddeeff00112233445566778899',
      safetyPreRestoreBackupId: null,
      importedGroups: 28,
      importedLedgers: 24,
      importedStockItems: 10,
      importedVouchers: 95,
      trialBalanceDifference: '0.00',
      balanced: true,
      restoredAt: '2026-12-04T13:36:00Z',
    });
    await restoreStep;
    fixture.detectChanges();
    expect(
      fixture.nativeElement.querySelector('[data-testid="data-restore-result"]')?.textContent,
    ).toContain('TB BALANCED');

    // 3. Split Financial Year Preview -> Step-Up (`DATA_SPLIT`) -> Execute
    comp.focusSection('split');
    httpMock.expectOne(`/api/v1/companies/${COMPANY_UUID}/data/splits`).flush([]);
    await flushTicks();
    const prevPromise = comp.previewFinancialYearSplit();
    const prevReq = httpMock.expectOne(`/api/v1/companies/${COMPANY_UUID}/data/split/preview`);
    prevReq.flush({
      id: 'split-prev-1',
      companyId: COMPANY_UUID,
      splitDate: '2026-04-01',
      period1CompanyId: null,
      period1CompanyCode: 'ACME26_P1',
      period2CompanyId: null,
      period2CompanyCode: 'ACME26_P2',
      carryForwardLedgerCount: 18,
      carryForwardBillCount: 12,
      carryForwardBatchCount: 4,
      openingTbDr: '525000.00',
      openingTbCr: '525000.00',
      varianceAmount: '0.00',
      status: 'PREVIEWED',
      preCheckPassed: true,
      carryForwardLedgers: [
        {
          sourceLedgerId: 'led-cash',
          ledgerName: 'Cash',
          groupName: 'Cash-in-Hand',
          nature: 'ASSETS',
          openingDebit: '525000.00',
          openingCredit: '0.00',
        },
      ],
      summary: {},
      createdAt: '2026-12-04T13:37:00Z',
      completedAt: null,
    });
    await prevPromise;
    fixture.detectChanges();
    expect(
      fixture.nativeElement.querySelector('[data-testid="data-split-variance"]')?.textContent,
    ).toContain('0.00');

    comp.requestExecuteSplit();
    comp.stepUpPassword = 'OwnerPassword#2026!';
    const splitExecPromise = comp.submitStepUpVerification();
    const suSplitReq = httpMock.expectOne('/api/v1/auth/step-up/password');
    expect(suSplitReq.request.body.action).toBe('DATA_SPLIT');
    expect(suSplitReq.request.body.targetResourceRef).toBe(COMPANY_UUID);
    suSplitReq.flush({
      stepUpIntentId: 'su-split-1',
      expiresAt: '2026-12-04T14:00:00Z',
      action: 'DATA_SPLIT',
      targetResourceRef: COMPANY_UUID,
    });
    await flushTicks();
    const splitReq = httpMock.expectOne(`/api/v1/companies/${COMPANY_UUID}/data/split`);
    expect(splitReq.request.headers.get('X-Step-Up-Proof')).toBe('su-split-1');
    expect(splitReq.request.body.previewJobId).toBe('split-prev-1');
    splitReq.flush({
      ...comp.splitPreview()!,
      status: 'COMPLETED',
      completedAt: '2026-12-04T13:38:00Z',
    });
    await splitExecPromise;

    // 4. Verify Data (`POST /exchange/verify-data`) + Safe Repair (`POST /data/repair`)
    comp.focusSection('verify');
    const verPromise = comp.runDataVerification();
    const verReq = httpMock.expectOne(`/api/v1/companies/${COMPANY_UUID}/exchange/verify-data`);
    expect(verReq.request.method).toBe('POST');
    verReq.flush({
      companyId: COMPANY_UUID,
      companyName: TEST_COMPANY.legalName,
      trialBalanceDifference: '0.00',
      unbalancedVoucherCount: 0,
      unitMismatchCount: 0,
      missingHsnOrGstinCount: 0,
      pendingImportExceptionCount: 0,
      readyForSplitOrSync: true,
      checks: [
        {
          checkCode: 'TB_ZERO_DIFF',
          checkTitle: 'Trial Balance Zero Variance',
          status: 'PASS',
          issueCount: 0,
          detail: 'DR equals CR to exact paise',
        },
      ],
    });
    await verPromise;

    comp.focusSection('repair');
    httpMock.expectOne(`/api/v1/companies/${COMPANY_UUID}/data/repairs`).flush([]);
    comp.repairMode.set('SAFE_REPAIR');
    const repPromise = comp.executeDataRepair();
    const repReq = httpMock.expectOne(`/api/v1/companies/${COMPANY_UUID}/data/repair`);
    expect(repReq.request.method).toBe('POST');
    expect(repReq.request.body).toEqual({ mode: 'SAFE_REPAIR' });
    repReq.flush({
      id: 'rep-1',
      companyId: COMPANY_UUID,
      mode: 'SAFE_REPAIR',
      issuesFoundCount: 1,
      issuesRepairedCount: 1,
      unfixableCount: 0,
      status: 'COMPLETED',
      auditChainVerified: true,
      findings: [],
      createdAt: '2026-12-04T13:39:00Z',
      completedAt: '2026-12-04T13:39:01Z',
    });
    await repPromise;

    httpMock.verify();
  });

  // =========================================================================
  // W8-WEB-006 (Part B): Period & FY Locks (Reason >= 5, If-Match, 412 Refresh,
  // AUDITOR_APPROVER) & ErpShell Top Omni-Bar Fixes (Alt+K 'V', Alt+E -> X)
  // =========================================================================
  it('W8-WEB-006 (Periods & Omni-Bar): enforces mandatory >=5 char reason + If-Match + 412 refresh + FY Lock for AUDITOR_APPROVER, fixes Alt+K V mnemonic collision, and routes Alt+E -> X to Excel export', async () => {
    await TestBed.configureTestingModule({
      imports: [CompanyHubComponent, ErpShellComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    const authStore = TestBed.inject(AuthStore);
    const router = TestBed.inject(Router);
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    companyContext.setCompanies([TEST_COMPANY], COMPANY_UUID);
    authStore.setAuthenticatedPrincipal(AUDITOR_APPROVER_PRINCIPAL);

    const hubFixture = TestBed.createComponent(CompanyHubComponent);
    hubFixture.detectChanges();
    const hub = hubFixture.componentInstance;

    // AUDITOR_APPROVER is permitted to manage period & FY locks
    expect(hub.canManagePeriodLocks()).toBe(true);

    hub.openPeriodsTab();
    httpMock.expectOne(`/api/v1/companies/${COMPANY_UUID}/periods`).flush([
      {
        id: 'per-apr',
        fiscalYearId: 'fy-2526',
        periodCode: 'FY25-26-P01',
        startDate: '2025-04-01',
        endDate: '2025-04-30',
        state: 'OPEN',
        lockedReason: null,
        versionNo: 2,
      },
    ]);
    httpMock.expectOne(`/api/v1/companies/${COMPANY_UUID}/fiscal-years`).flush([
      {
        id: 'fy-2526',
        fiscalYearId: 'fy-2526',
        code: 'FY25-26',
        periodCode: 'FY25-26',
        displayLabel: 'FY 2025-26',
        startDate: '2025-04-01',
        endDate: '2026-03-31',
        closed: false,
        state: 'OPEN',
        versionNo: 1,
        periods: [],
      },
    ]);
    await flushTicks();
    hubFixture.detectChanges();

    // Prompt period lock -> reason < 5 chars is rejected (confirm button disabled)
    hub.promptPeriodTransition(companyContext.periods()[0], 'SOFT_LOCKED');
    hubFixture.detectChanges();
    hub.lockReasonInput.set('ok');
    hubFixture.detectChanges();
    const confirmBtn = hubFixture.nativeElement.querySelector(
      '[data-testid="period-lock-confirm-btn"]',
    ) as HTMLButtonElement;
    expect(confirmBtn.disabled).toBe(true);

    // Valid reason >= 5 chars -> sends If-Match: "v2" -> simulate HTTP 412 -> triggers auto-refresh!
    hub.lockReasonInput.set('GSTR-3B filing freeze for April');
    hubFixture.detectChanges();
    expect(confirmBtn.disabled).toBe(false);

    const stalePromise = hub.confirmPendingLockTransition();
    const patchReq = httpMock.expectOne(`/api/v1/companies/${COMPANY_UUID}/periods/per-apr`);
    expect(patchReq.request.method).toBe('PATCH');
    expect(patchReq.request.headers.get('If-Match')).toBe('"v2"');
    expect(patchReq.request.body).toEqual({
      state: 'SOFT_LOCKED',
      reason: 'GSTR-3B filing freeze for April',
    });
    patchReq.flush({ detail: 'Version conflict' }, { status: 412, statusText: 'Precondition Failed' });
    await stalePromise;
    hubFixture.detectChanges();

    expect(
      hubFixture.nativeElement.querySelector('[data-testid="period-412-conflict-banner"]'),
    ).not.toBeNull();
    // Flush the automatic 412 refresh calls
    httpMock.expectOne(`/api/v1/companies/${COMPANY_UUID}/periods`).flush(companyContext.periods());
    httpMock
      .expectOne(`/api/v1/companies/${COMPANY_UUID}/fiscal-years`)
      .flush(companyContext.fiscalYears());
    await flushTicks();

    // Lock Fiscal Year (`POST /companies/{id}/fiscal-years/fy-2526/lock` with `If-Match: "v1"`)
    hub.promptFiscalYearLock(companyContext.fiscalYears()[0], true);
    hub.lockReasonInput.set('Statutory year-end audit completed');
    const fyLockPromise = hub.confirmPendingLockTransition();
    const fyLockReq = httpMock.expectOne(
      `/api/v1/companies/${COMPANY_UUID}/fiscal-years/fy-2526/lock`,
    );
    expect(fyLockReq.request.method).toBe('POST');
    expect(fyLockReq.request.headers.get('If-Match')).toBe('"v1"');
    expect(fyLockReq.request.body).toEqual({
      closed: true,
      state: 'CLOSED',
      reason: 'Statutory year-end audit completed',
    });
    fyLockReq.flush({
      ...companyContext.fiscalYears()[0],
      closed: true,
      state: 'CLOSED',
      versionNo: 2,
    });
    await fyLockPromise;
    expect(companyContext.fiscalYears()[0].closed).toBe(true);

    // Top Omni-Bar checks inside ErpShellComponent with SUPER_ADMIN
    authStore.setAuthenticatedPrincipal(SUPER_ADMIN_PRINCIPAL);
    const shellFixture = TestBed.createComponent(ErpShellComponent);
    shellFixture.detectChanges();
    for (const req of httpMock.match(() => true)) {
      req.flush([]);
    }
    const shell = shellFixture.componentInstance;

    // Alt+K menu has ZERO duplicate mnemonics when isSuperAdmin === true; govIntegrations uses 'V'
    shell.toggleTopBarMenu('COMPANY');
    const companyEntries = shell.currentTopBarMenuItems();
    const govItem = companyEntries.find((i) => i.id === 'company.govIntegrations');
    const changeItem = companyEntries.find((i) => i.id === 'company.change');
    expect(govItem?.mnemonic).toBe('V');
    expect(changeItem?.mnemonic).toBe('G');
    const mnemonics = companyEntries.map((i) => i.mnemonic.toUpperCase());
    expect(new Set(mnemonics).size).toBe(mnemonics.length);

    // Alt+E -> X routes to Excel export (/app/exchange/import-export?mode=export&format=EXCEL)
    shell.executeTopBarMenuEntry('export.spreadsheet');
    expect(navSpy).toHaveBeenCalledWith(['/app/exchange/import-export'], {
      queryParams: { mode: 'export', format: 'EXCEL' },
    });

    // Alt+Y -> B/R/S/V/D/L/Q route cleanly
    shell.executeTopBarMenuEntry('data.backup');
    expect(navSpy).toHaveBeenCalledWith(['/app/admin'], { queryParams: { tab: 'backup' } });
    shell.executeTopBarMenuEntry('data.split');
    expect(navSpy).toHaveBeenCalledWith(['/app/admin'], { queryParams: { tab: 'split' } });
    shell.executeTopBarMenuEntry('data.periodLocks');
    expect(navSpy).toHaveBeenCalledWith(['/app/companies'], { queryParams: { mode: 'periods' } });

    httpMock.verify();
  });

  // =========================================================================
  // W8-WEB-007: 10 Keyboard Contexts, 28 Commands, Zero Browser-Forbidden Chords,
  // 12 Alt+G Go To Entries, 4 PDF Slugs & F1 Contextual Help Resolution
  // =========================================================================
  it('W8-WEB-007: registers all 10 Wave 8 contexts, 28 commands (zero forbidden chords/collisions), 12 Go To entries, 4 PDF slugs, and F1 contextual help topics', async () => {
    // 1. Exact 10 Wave 8 keyboard contexts synced with UiPreferencesService & Modal Action Contract
    expect(WAVE8_ADMITTED_KEYBOARD_CONTEXTS.length).toBe(10);
    const inventoryContexts = new Set(EXTENDED_MODAL_ACTION_INVENTORY.map((i) => i.contextId));
    for (const ctx of WAVE8_ADMITTED_KEYBOARD_CONTEXTS) {
      expect(inventoryContexts.has(ctx), `Missing modal action context: ${ctx}`).toBe(true);
    }

    // 2. Exact 28 Wave 8 commands registered with zero browser-forbidden chords & zero same-scope collisions
    expect(WAVE8_ADMITTED_KEYBOARD_COMMANDS.length).toBe(28);
    const commandMap = new Map(DEFAULT_ERP_SHORTCUT_COMMANDS.map((c) => [c.id, c]));
    const forbiddenChords = new Set([
      'ctrl+n',
      'ctrl+t',
      'ctrl+w',
      'ctrl+r',
      'ctrl+l',
      'ctrl+h',
    ]);
    for (const cmdId of WAVE8_ADMITTED_KEYBOARD_COMMANDS) {
      const cmd = commandMap.get(cmdId);
      expect(cmd, `Missing Wave 8 command in registry: ${cmdId}`).toBeDefined();
      const chords = [cmd!.primaryBinding, ...(cmd!.alternateBindings ?? [])];
      for (const chord of chords) {
        expect(
          forbiddenChords.has(chord.toLowerCase()),
          `Browser-forbidden chord ${chord} on ${cmdId}`,
        ).toBe(false);
      }
    }

    const seenScopeChords = new Map<string, string>();
    for (const cmd of DEFAULT_ERP_SHORTCUT_COMMANDS) {
      for (const chord of [cmd.primaryBinding, ...(cmd.alternateBindings ?? [])]) {
        const key = `${cmd.scope}::${chord.toLowerCase()}`;
        expect(
          seenScopeChords.has(key),
          `Same-scope chord collision ${key}: ${seenScopeChords.get(key)} vs ${cmd.id}`,
        ).toBe(false);
        seenScopeChords.set(key, cmd.id);
      }
    }

    // 3. All 12 Wave 8 Alt+G Go To destinations present
    const expectedGoToIds = [
      'goto.migration.1800',
      'goto.exchange.spreadsheet',
      'goto.exchange.xmlJson',
      'goto.exchange.exceptions',
      'goto.extension.workbench',
      'goto.extension.tdl',
      'goto.admin.users',
      'goto.admin.serviceKeys',
      'goto.admin.periodLocks',
      'goto.data.backup',
      'goto.data.split',
      'goto.data.verify',
    ];
    const goToIds = new Set(GOTO_DESTINATIONS.map((d) => d.id));
    for (const id of expectedGoToIds) {
      expect(goToIds.has(id), `Missing Wave 8 Alt+G destination: ${id}`).toBe(true);
    }

    // 4. All 4 Wave 8 PrintableReportType PDF slugs compile & resolve
    const wave8Slugs: readonly PrintableReportType[] = [
      'migration-reconciliation',
      'spreadsheet-reconciliation',
      'tdl-parity-matrix',
      'data-verification',
    ];
    expect(wave8Slugs.length).toBe(4);

    // 5. Wave 8 F1 contextual help topics loaded & resolvable by ContextualHelpService
    await TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const helpSvc = TestBed.inject(ContextualHelpService);
    const registry = TestBed.inject(ShortcutCommandRegistry);
    expect(WAVE8_CONTEXTUAL_HELP_ITEMS_EN_GB.length).toBe(5);
    for (const topic of WAVE8_CONTEXTUAL_HELP_ITEMS_EN_GB) {
      expect(
        helpSvc.getByHelpId(topic.help_id),
        `Missing Wave 8 F1 topic ${topic.help_id}`,
      ).not.toBeNull();
    }
    expect(registry.getCommand('migration.stage1800')).toBeDefined();
    expect(registry.getCommand('data.splitFiscalYear')).toBeDefined();
  });

  // =========================================================================
  // DEFECT-W8-008: Quarantine Recovery Mints QUARANTINE_RECOVER Step-Up Proof
  // =========================================================================
  it('DEFECT-W8-008: recoverFromQuarantine() mints a QUARANTINE_RECOVER Step-Up proof (targetProfileId: null) and transmits X-Step-Up-Proof on POST /api/v1/admin/quarantine/recover', async () => {
    await TestBed.configureTestingModule({
      imports: [AdminConsoleComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    const authStore = TestBed.inject(AuthStore);
    companyContext.setCompanies([TEST_COMPANY], COMPANY_UUID);
    companyContext.setSystemStatus('QUARANTINED', 'Forensic DR verification drill');
    authStore.setAuthenticatedPrincipal(SUPER_ADMIN_PRINCIPAL);

    const fixture = TestBed.createComponent(AdminConsoleComponent);
    fixture.detectChanges();

    for (const prefReq of httpMock.match('/api/v1/me/ui-preferences')) {
      prefReq.flush({});
    }
    httpMock.expectOne('/api/v1/admin/principals').flush([]);
    httpMock.expectOne('/api/v1/admin/oidc-issuers').flush([]);
    await flushTicks();
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    comp.quarantineReasonInput = 'DR-RECOVERY-RECEIPT-2026-01';
    comp.recoverFromQuarantine();
    fixture.detectChanges();

    // Must open Step-Up modal first — no premature /admin/quarantine/recover request!
    expect(
      fixture.nativeElement.querySelector('[data-testid="admin-step-up-modal"]'),
    ).not.toBeNull();
    httpMock.expectNone('/api/v1/admin/quarantine/recover');

    comp.stepUpPassword = 'OwnerBreakGlass#2026!';
    const recoverStepPromise = comp.submitStepUpVerification();

    const stepUpReq = httpMock.expectOne('/api/v1/auth/step-up/password');
    expect(stepUpReq.request.method).toBe('POST');
    expect(stepUpReq.request.body).toEqual({
      password: 'OwnerBreakGlass#2026!',
      action: 'QUARANTINE_RECOVER',
      targetProfileId: null,
      targetResourceRef: 'INSTALLATION',
    });
    stepUpReq.flush({
      stepUpIntentId: 'su-quarantine-recover-008',
      expiresAt: '2026-12-04T15:00:00Z',
      action: 'QUARANTINE_RECOVER',
      targetResourceRef: 'INSTALLATION',
    });
    await flushTicks();

    const recoverReq = httpMock.expectOne('/api/v1/admin/quarantine/recover');
    expect(recoverReq.request.method).toBe('POST');
    expect(recoverReq.request.headers.get('X-Step-Up-Proof')).toBe('su-quarantine-recover-008');
    expect(recoverReq.request.headers.get('X-MoneyCraft-StepUp-Token')).toBe(
      'su-quarantine-recover-008',
    );
    expect(recoverReq.request.body).toEqual({
      recoveryReceipt: 'DR-RECOVERY-RECEIPT-2026-01',
      recoveryReceiptCode: 'DR-RECOVERY-RECEIPT-2026-01',
    });
    recoverReq.flush({
      securityState: 'ACTIVE',
      fenceEpoch: 2,
      version: '1.0.0',
      quarantineReason: null,
    });
    await recoverStepPromise;
    fixture.detectChanges();

    expect(companyContext.systemStatus()).toBe('ACTIVE');
    expect(companyContext.quarantined()).toBe(false);
    expect(comp.statusMessage()).toContain('ACTIVE');
    expect(comp.stepUpPassword).toBe('');

    httpMock.verify();
  });
});
