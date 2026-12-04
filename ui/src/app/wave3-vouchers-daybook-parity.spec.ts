import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { describe, expect, it, vi } from 'vitest';
import { APP_ROUTES } from './app.routes';
import { AuthStore } from './core/auth/auth.store';
import { etagInterceptor } from './core/http/etag.interceptor';
import { idempotencyInterceptor } from './core/http/idempotency.interceptor';
import { problemDetailsInterceptor } from './core/http/problem-details.interceptor';
import { ShortcutCommandRegistry } from './core/keyboard/shortcut-command.registry';
import { RUPEE_SYMBOL } from './core/money/exact-decimal';
import { StockItemMaster } from './features/inventory/inventory.models';
import { InventoryStore } from './features/inventory/inventory.store';
import { ChartOfAccountsStore } from './features/masters/chart-of-accounts.store';
import {
  AccountGroup,
  CostCategory,
  CostCentre,
  Ledger,
  PREDEFINED_28_ACCOUNT_GROUPS,
  VoucherTypeMaster,
} from './features/masters/masters.models';
import { ApprovalQueueComponent } from './features/vouchers/approval-queue.component';
import { BankAllocationPopoverComponent } from './features/vouchers/bank-allocation-popover.component';
import { CostAllocationPopoverComponent } from './features/vouchers/cost-allocation-popover.component';
import { DayBookComponent } from './features/vouchers/day-book.component';
import { GodownBatchPopoverComponent } from './features/vouchers/godown-batch-popover.component';
import { VoucherGridComponent } from './features/vouchers/voucher-grid.component';
import { VoucherService } from './features/vouchers/voucher.service';
import {
  BankAllocationDto,
  CostAllocationDto,
  PREDEFINED_24_VOUCHER_SPECS,
  VoucherBatchAllocationDto,
  VoucherDetailDto,
  resolveVoucherSpecByCategory,
} from './features/vouchers/vouchers.models';
import { CompanyContextStore, CompanyFeaturesConfig, CompanySummary } from './state/company-context.store';

async function flushTicks(count = 10): Promise<void> {
  for (let i = 0; i < count; i += 1) {
    await Promise.resolve();
  }
}

function seedCompany(
  companyStore: CompanyContextStore,
  featureOverrides: Partial<CompanyFeaturesConfig> = {},
): CompanySummary {
  const company: CompanySummary = {
    id: 'comp-w3-01',
    code: 'MCW3',
    legalName: 'MoneyCraft Wave 3 Parity Ltd',
    mailingName: 'MoneyCraft Wave 3 Parity Ltd',
    countryCode: 'IN',
    stateCode: '33',
    pinCode: '600001',
    baseCurrencyCode: 'INR',
    currencySymbol: RUPEE_SYMBOL,
    currencyScale: 2,
    financialYearFrom: '2025-04-01',
    booksBeginningFrom: '2025-04-01',
    lastEntryDate: '2025-05-31',
    versionNo: 1,
    features: {
      maintainAccounts: true,
      billWiseEnabled: true,
      costCentresEnabled: true,
      maintainInventory: true,
      inventoryIntegrated: true,
      useDiscountColumnInInvoices: true,
      useSeparateActualAndBilledQty: true,
      multiplePriceLevelsEnabled: true,
      gstEnabled: true,
      multiGstinEnabled: false,
      gstRegistrationType: 'REGULAR',
      gstin: '33AABCM1234F1Z4',
      gstr1Periodicity: 'MONTHLY',
      gstEffectiveFrom: '2025-04-01',
      tdsEnabled: true,
      mcaEditLogEnforced: true,
      ...featureOverrides,
    },
  };
  companyStore.setCompanies([company], company.id);
  companyStore.setWorkingDate('2025-05-20');
  companyStore.setPeriodRange('2025-04-01', '2026-03-31');
  return company;
}

function seedWave3Masters(companyId: string): {
  readonly groups: AccountGroup[];
  readonly ledgers: Ledger[];
  readonly voucherTypes: VoucherTypeMaster[];
  readonly costCategories: CostCategory[];
  readonly costCentres: CostCentre[];
  readonly stockItems: StockItemMaster[];
} {
  const idByName = new Map<string, string>();
  PREDEFINED_28_ACCOUNT_GROUPS.forEach((desc, idx) => {
    idByName.set(desc.name, `grp-${idx + 1}`);
  });

  const groups: AccountGroup[] = PREDEFINED_28_ACCOUNT_GROUPS.map((desc, idx) => ({
    id: idByName.get(desc.name)!,
    companyId,
    name: desc.name,
    aliasCode: null,
    parentGroupId: desc.parentName ? (idByName.get(desc.parentName) ?? null) : null,
    parentGroupName: desc.parentName,
    nature: desc.nature,
    affectsGrossProfit: desc.affectsGrossProfit,
    behavesLikeSubledger: desc.behavesLikeSubledger,
    netDebitCreditForReporting: false,
    usedForCalculation: false,
    methodToAllocatePurchase: 'NOT_APPLICABLE',
    scheduleIiiLineCode: null,
    defaultGstRatePct: null,
    defaultHsnSacCode: null,
    depthLevel: desc.parentName ? 1 : 0,
    isSystemGroup: true,
    sortOrder: idx + 1,
    versionNo: 1,
  }));

  const makeLedger = (
    overrides: Partial<Ledger> & Pick<Ledger, 'id' | 'name' | 'groupId'>,
  ): Ledger => ({
    companyId,
    aliasCode: null,
    currencyCode: 'INR',
    openingBalance: '0.00',
    openingSide: 'DR',
    maintainBalancesBillByBill: false,
    defaultCreditPeriodDays: null,
    checkCreditDaysDuringVoucher: false,
    creditLimit: null,
    inventoryValuesAffected: false,
    costCentresApplicable: false,
    taxType: 'NONE',
    dutyHead: null,
    gstApplicability: 'UNDEFINED',
    gstSupplyType: null,
    hsnSacCode: null,
    gstRatePct: null,
    cessRatePct: null,
    appropriateFor: 'NONE',
    appropriationBasis: null,
    roundingMethod: 'NONE',
    roundingLimit: null,
    partyRegistrationType: 'UNKNOWN',
    gstin: null,
    countryCode: 'IN',
    stateCode: '33',
    stateName: 'Tamil Nadu',
    pincode: null,
    mailingName: overrides.name,
    mailingAddress: null,
    panPlainMasked: null,
    msmeRegistrationType: null,
    msmeUdyamNo: null,
    tdsApplicable: false,
    tdsNatureCode: null,
    tdsDeducteeType: null,
    bankAccountHolder: null,
    bankIfscCode: null,
    bankName: null,
    bankBranch: null,
    upiId: null,
    isSystemLedger: false,
    active: true,
    versionNo: 1,
    ...overrides,
  });

  const ledgers: Ledger[] = [
    makeLedger({
      id: 'led-hdfc',
      name: 'HDFC Bank Current A/c',
      groupId: idByName.get('Bank Accounts')!,
      openingBalance: '10000.00',
      openingSide: 'DR',
      currentBalance: '85000.00',
      currentBalanceSide: 'DR',
      bankName: 'HDFC Bank',
    }),
    makeLedger({
      id: 'led-cash',
      name: 'Cash',
      groupId: idByName.get('Cash-in-Hand')!,
      openingBalance: '5000.00',
      openingSide: 'DR',
      isSystemLedger: true,
    }),
    makeLedger({
      id: 'led-debtor',
      name: 'Apex Diagnostics Pvt Ltd',
      groupId: idByName.get('Sundry Debtors')!,
      openingBalance: '12000.00',
      openingSide: 'DR',
      currentBalance: '42000.00',
      currentBalanceSide: 'DR',
      maintainBalancesBillByBill: true,
      defaultCreditPeriodDays: 30,
      checkCreditDaysDuringVoucher: true,
      creditLimit: '50000.00',
      partyRegistrationType: 'REGULAR',
      gstin: '33AABCA5678K1Z2',
      stateCode: '33',
    }),
    makeLedger({
      id: 'led-creditor',
      name: 'Kaveri MedTech Suppliers',
      groupId: idByName.get('Sundry Creditors')!,
      openingBalance: '20000.00',
      openingSide: 'CR',
      currentBalance: '31000.00',
      currentBalanceSide: 'CR',
      maintainBalancesBillByBill: true,
      partyRegistrationType: 'REGULAR',
      gstin: '33AABCK9999L1Z1',
      stateCode: '33',
    }),
    makeLedger({
      id: 'led-sales',
      name: 'Domestic Sales',
      groupId: idByName.get('Sales Accounts')!,
      gstApplicability: 'APPLICABLE',
      gstRatePct: '18',
    }),
    makeLedger({
      id: 'led-purchase',
      name: 'Domestic Purchases',
      groupId: idByName.get('Purchase Accounts')!,
      gstApplicability: 'APPLICABLE',
      gstRatePct: '18',
    }),
    makeLedger({
      id: 'led-cgst-generic',
      name: 'CGST',
      groupId: idByName.get('Duties & Taxes')!,
      taxType: 'GST',
      dutyHead: 'CGST',
      gstRatePct: null,
    }),
    makeLedger({
      id: 'led-sgst-generic',
      name: 'SGST',
      groupId: idByName.get('Duties & Taxes')!,
      taxType: 'GST',
      dutyHead: 'SGST_UTGST',
      gstRatePct: null,
    }),
    makeLedger({
      id: 'led-tds-194j',
      name: 'TDS Payable 194J',
      groupId: idByName.get('Duties & Taxes')!,
      taxType: 'TDS',
    }),
    makeLedger({
      id: 'led-rent',
      name: 'Office Rent Expense',
      groupId: idByName.get('Indirect Expenses')!,
      costCentresApplicable: true,
    }),
  ];

  const makeVt = (
    id: string,
    name: string,
    abbr: string,
    baseCategory: VoucherTypeMaster['baseCategory'],
    defaultEntryMode: VoucherTypeMaster['defaultEntryMode'],
    shortcutKey: string | null,
    numberingMethod: VoucherTypeMaster['numberingMethod'] = 'AUTOMATIC_RETAIN_NUMBERS',
  ): VoucherTypeMaster => ({
    id,
    companyId,
    name,
    abbreviation: abbr,
    baseCategory,
    parentVoucherTypeId: null,
    postsAccountingEntries: true,
    movesInventory: true,
    defaultEntryMode,
    numberingMethod,
    preventDuplicateNumbers: true,
    useEffectiveDates: false,
    allowZeroValuedTransactions: false,
    makeOptionalByDefault: false,
    allowNarrationPerLedger: false,
    printAfterSave: false,
    isManufacturingJournal: false,
    approvalPolicy: 'SINGLE_STEP',
    isSystemVoucherType: true,
    shortcutKey,
    active: true,
    versionNo: 1,
  });

  const voucherTypes: VoucherTypeMaster[] = [
    makeVt('vt-payment', 'Payment', 'Pymt', 'PAYMENT', 'SINGLE_ENTRY', 'F5'),
    makeVt('vt-journal', 'Journal', 'Jrnl', 'JOURNAL', 'AS_VOUCHER', 'F7'),
    makeVt('vt-sales', 'Sales', 'Sale', 'SALES', 'ITEM_INVOICE', 'F8', 'AUTOMATIC_MANUAL_OVERRIDE'),
    makeVt('vt-purchase', 'Purchase', 'Purc', 'PURCHASE', 'ITEM_INVOICE', 'F9'),
    makeVt('vt-dn', 'Debit Note', 'D/Note', 'DEBIT_NOTE', 'ITEM_INVOICE', 'Alt+F5'),
    makeVt('vt-cn', 'Credit Note', 'C/Note', 'CREDIT_NOTE', 'ITEM_INVOICE', 'Alt+F6'),
  ];

  const costCategories: CostCategory[] = [
    {
      id: 'cat-branch',
      companyId,
      name: 'Branch',
      allocateRevenueItems: true,
      allocateNonRevenueItems: false,
      isPrimaryCategory: true,
      versionNo: 1,
    },
    {
      id: 'cat-dept',
      companyId,
      name: 'Department',
      allocateRevenueItems: true,
      allocateNonRevenueItems: false,
      isPrimaryCategory: false,
      versionNo: 1,
    },
  ];

  const costCentres: CostCentre[] = [
    {
      id: 'cc-chn',
      companyId,
      costCategoryId: 'cat-branch',
      parentCostCentreId: null,
      name: 'Chennai Branch',
      aliasCode: 'CHN',
      depthLevel: 0,
      active: true,
      versionNo: 1,
    },
    {
      id: 'cc-blr',
      companyId,
      costCategoryId: 'cat-branch',
      parentCostCentreId: null,
      name: 'Bengaluru Branch',
      aliasCode: 'BLR',
      depthLevel: 0,
      active: true,
      versionNo: 1,
    },
    {
      id: 'cc-rd',
      companyId,
      costCategoryId: 'cat-dept',
      parentCostCentreId: null,
      name: 'R&D Division',
      aliasCode: 'RD',
      depthLevel: 0,
      active: true,
      versionNo: 1,
    },
    {
      id: 'cc-ops',
      companyId,
      costCategoryId: 'cat-dept',
      parentCostCentreId: null,
      name: 'Operations',
      aliasCode: 'OPS',
      depthLevel: 0,
      active: true,
      versionNo: 1,
    },
  ];

  const stockItems: StockItemMaster[] = [
    {
      id: 'item-reagent',
      companyId,
      name: 'Hematology Reagent Kit',
      aliasCode: 'HRK-100',
      partNo: 'P-100',
      description: null,
      stockGroupId: null,
      stockCategoryId: null,
      baseUomId: 'uom-box',
      baseUomSymbol: 'BOX',
      baseUomDecimals: 0,
      alternateUomId: null,
      alternateUomSymbol: null,
      conversionNumerator: null,
      conversionDenominator: null,
      maintainInBatches: false,
      trackDateOfMfg: false,
      useExpiryDates: false,
      costingMethod: 'AVG_COST',
      marketValuationMethod: 'AVG_PRICE',
      standardCost: '800.00',
      standardSellingPrice: '1000.00',
      openingQty: '100',
      openingRate: '800.00',
      openingValue: '80000.00',
      openingGodownId: null,
      openingBatchName: null,
      openingMfgDate: null,
      openingExpiryDate: null,
      gstApplicability: 'APPLICABLE',
      gstSupplyType: 'GOODS',
      hsnSacCode: '38220090',
      gstRatePct: '18',
      cessRatePct: '0',
      cessPerUnit: null,
      isTobaccoMrpItem: false,
      mrpPerUnit: null,
      defaultSalesLedgerId: 'led-sales',
      defaultPurchaseLedgerId: 'led-purchase',
      active: true,
      versionNo: 1,
    },
    {
      id: 'item-cuvette',
      companyId,
      name: 'Optical Cuvette Pack',
      aliasCode: 'OCP-50',
      partNo: 'P-200',
      description: null,
      stockGroupId: null,
      stockCategoryId: null,
      baseUomId: 'uom-box',
      baseUomSymbol: 'BOX',
      baseUomDecimals: 0,
      alternateUomId: null,
      alternateUomSymbol: null,
      conversionNumerator: null,
      conversionDenominator: null,
      maintainInBatches: false,
      trackDateOfMfg: false,
      useExpiryDates: false,
      costingMethod: 'AVG_COST',
      marketValuationMethod: 'AVG_PRICE',
      standardCost: '200.00',
      standardSellingPrice: '300.00',
      openingQty: '50',
      openingRate: '200.00',
      openingValue: '10000.00',
      openingGodownId: null,
      openingBatchName: null,
      openingMfgDate: null,
      openingExpiryDate: null,
      gstApplicability: 'APPLICABLE',
      gstSupplyType: 'GOODS',
      hsnSacCode: '39269099',
      gstRatePct: '18',
      cessRatePct: '0',
      cessPerUnit: null,
      isTobaccoMrpItem: false,
      mrpPerUnit: null,
      defaultSalesLedgerId: 'led-sales',
      defaultPurchaseLedgerId: 'led-purchase',
      active: true,
      versionNo: 1,
    },
  ];

  return { groups, ledgers, voucherTypes, costCategories, costCentres, stockItems };
}

function flushNextNumber(httpMock: HttpTestingController, voucherNumber = 'INV/25-26/101'): void {
  for (const req of httpMock.match((r) => r.url.includes('/vouchers/next-number'))) {
    req.flush({ voucherNumber });
  }
}

describe('Wave 3 Angular 22 Vouchers, Day Book & Approval Parity Suite (GAP-W3-WEB-001 through GAP-W3-WEB-009)', () => {
  // =========================================================================
  // GAP-W3-WEB-001
  // =========================================================================
  it('GAP-W3-WEB-001: ApprovalQueue queries real DRAFT/APPROVED/REJECTED statuses (never PENDING_APPROVAL), enforces SoD on Approve & Reject, honours postImmediately truthfully, and persists Reject reason', async () => {
    await TestBed.configureTestingModule({
      imports: [ApprovalQueueComponent],
      providers: [
        provideRouter(APP_ROUTES),
        provideHttpClient(withInterceptors([idempotencyInterceptor, etagInterceptor, problemDetailsInterceptor])),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyStore = TestBed.inject(CompanyContextStore);
    const authStore = TestBed.inject(AuthStore);
    const company = seedCompany(companyStore);

    vi.spyOn(authStore, 'principal').mockReturnValue({
      principalId: 'principal-anita',
      username: 'anita_checker',
      displayName: 'Anita Checker',
      systemRoles: [],
      companyGrants: [],
      passkeyEnrolled: false,
    });

    const fixture = TestBed.createComponent(ApprovalQueueComponent);
    fixture.detectChanges();

    const listReqs = httpMock.match(
      (r) => r.method === 'GET' && r.url.endsWith(`/companies/${company.id}/vouchers`),
    );
    expect(listReqs.length).toBe(3);
    const queriedStatuses = listReqs.map((r) => r.request.params.get('status'));
    expect(queriedStatuses).toEqual(['DRAFT', 'APPROVED', 'REJECTED']);
    expect(queriedStatuses).not.toContain('PENDING_APPROVAL');

    listReqs[0].flush({
      items: [
        {
          id: 'vch-self-4eyes',
          voucherDate: '2025-05-18',
          voucherTypeId: 'vt-payment',
          voucherTypeName: 'Payment',
          voucherNumber: 'P-01',
          particulars: 'Self Created Four-Eyes Payment',
          status: 'DRAFT',
          approvalPolicy: 'FOUR_EYES',
          postingNature: 'NORMAL',
          debitAmount: '50000.00',
          creditAmount: '0.00',
          createdBy: 'principal-anita',
          createdByName: 'Anita Checker',
          versionNo: 1,
        },
        {
          id: 'vch-other-4eyes',
          voucherDate: '2025-05-19',
          voucherTypeId: 'vt-payment',
          voucherTypeName: 'Payment',
          voucherNumber: 'P-02',
          particulars: 'Vendor Payment by Ravi',
          status: 'DRAFT',
          approvalPolicy: 'FOUR_EYES',
          postingNature: 'NORMAL',
          debitAmount: '30000.00',
          creditAmount: '0.00',
          createdBy: 'principal-ravi',
          createdByName: 'Ravi Maker',
          versionNo: 1,
        },
        {
          id: 'vch-other-reject',
          voucherDate: '2025-05-19',
          voucherTypeId: 'vt-payment',
          voucherTypeName: 'Payment',
          voucherNumber: 'P-03',
          particulars: 'Unsupported Expense Claim',
          status: 'DRAFT',
          approvalPolicy: 'FOUR_EYES',
          postingNature: 'NORMAL',
          debitAmount: '12000.00',
          creditAmount: '0.00',
          createdBy: 'principal-ravi',
          createdByName: 'Ravi Maker',
          versionNo: 2,
        },
      ],
      nextCursor: null,
      hasMore: false,
    });
    listReqs[1].flush({ items: [], nextCursor: null, hasMore: false });
    listReqs[2].flush({ items: [], nextCursor: null, hasMore: false });
    await flushTicks();
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    expect(comp.pendingCount()).toBe(3);

    // Maker == Checker SoD blocks BOTH Approve and Reject on vch-self-4eyes
    const selfItem = comp.filteredItems().find((v) => v.id === 'vch-self-4eyes')!;
    expect(comp.isSelfMaker(selfItem)).toBe(true);
    comp.openApproveModal(selfItem);
    expect(comp.approveModalTarget()).toBeNull();
    expect(comp.errorBanner()).toContain('Maker');
    comp.openRejectModal(selfItem);
    expect(comp.rejectModalTarget()).toBeNull();
    expect(comp.errorBanner()).toContain('Maker');

    // Approve Only (`postImmediately: false`) moves voucher to APPROVED tab with truthful message
    const otherItem = comp.filteredItems().find((v) => v.id === 'vch-other-4eyes')!;
    comp.openApproveModal(otherItem);
    fixture.detectChanges();
    await flushTicks();

    // Safe focus on Return [R] per Doc 59 §4 (`GAP-W3-WEB-006`)
    const returnBtn = (fixture.nativeElement as HTMLElement).querySelector(
      '[data-testid="approve-return-btn"]',
    ) as HTMLButtonElement | null;
    expect(document.activeElement).toBe(returnBtn);

    comp.approvePostImmediately = false;
    comp.approvalRemarks = 'Verified invoices';
    const approveOnlyPromise = comp.confirmApprove();
    const approveOnlyReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.endsWith(`/companies/${company.id}/vouchers/vch-other-4eyes/approve`),
    );
    expect(approveOnlyReq.request.headers.get('If-Match')).toBe('"v1"');
    expect(approveOnlyReq.request.headers.get('Idempotency-Key')).toBeTruthy();
    expect(approveOnlyReq.request.body).toEqual({
      remarks: 'Verified invoices',
      postImmediately: false,
    });
    approveOnlyReq.flush({
      id: 'vch-other-4eyes',
      companyId: company.id,
      voucherTypeId: 'vt-payment',
      voucherTypeName: 'Payment',
      voucherNumber: 'P-02',
      voucherDate: '2025-05-19',
      persistedView: 'SINGLE_ENTRY',
      postingNature: 'NORMAL',
      status: 'APPROVED',
      currencyCode: 'INR',
      narration: '',
      totalDebit: '30000.00',
      totalCredit: '30000.00',
      lines: [],
      versionNo: 2,
    });
    await approveOnlyPromise;
    fixture.detectChanges();

    expect(comp.statusBanner()).toContain('Ready to Post');
    expect(comp.approvedCount()).toBe(1);

    // Reject modal requires non-blank reason and calls POST /vouchers/{id}/reject
    const rejectItem = comp.filteredItems().find((v) => v.id === 'vch-other-reject')!;
    comp.openRejectModal(rejectItem);
    comp.rejectionReason = '   ';
    await comp.confirmReject();
    expect(comp.rejectValidationError()).toContain('Rejection reason');

    comp.rejectionReason = 'Missing supporting GST tax invoice';
    const rejectPromise = comp.confirmReject();
    const rejectReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.endsWith(`/companies/${company.id}/vouchers/vch-other-reject/reject`),
    );
    expect(rejectReq.request.headers.get('If-Match')).toBe('"v2"');
    expect(rejectReq.request.headers.get('Idempotency-Key')).toBeTruthy();
    expect(rejectReq.request.body).toEqual({ reason: 'Missing supporting GST tax invoice' });
    rejectReq.flush({
      id: 'vch-other-reject',
      companyId: company.id,
      voucherTypeId: 'vt-payment',
      voucherTypeName: 'Payment',
      voucherNumber: 'P-03',
      voucherDate: '2025-05-19',
      persistedView: 'SINGLE_ENTRY',
      postingNature: 'NORMAL',
      status: 'REJECTED',
      rejectionReason: 'Missing supporting GST tax invoice',
      currencyCode: 'INR',
      narration: '',
      totalDebit: '12000.00',
      totalCredit: '12000.00',
      lines: [],
      versionNo: 3,
    });
    await rejectPromise;
    fixture.detectChanges();

    expect(comp.rejectedCount()).toBe(1);
    comp.activeTab.set('REJECTED');
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Missing supporting GST tax invoice');

    httpMock.verify();
  });

  // =========================================================================
  // GAP-W3-WEB-002
  // =========================================================================
  it('GAP-W3-WEB-002: Credit Note emits INWARD stock & DR GST lines; Debit Note emits OUTWARD stock & CR GST lines', async () => {
    await TestBed.configureTestingModule({
      imports: [VoucherGridComponent],
      providers: [
        provideRouter(APP_ROUTES),
        provideHttpClient(withInterceptors([idempotencyInterceptor, etagInterceptor])),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyStore = TestBed.inject(CompanyContextStore);
    const coaStore = TestBed.inject(ChartOfAccountsStore);
    const invStore = TestBed.inject(InventoryStore);

    const company = seedCompany(companyStore);
    const masters = seedWave3Masters(company.id);
    coaStore.setGroupsAndLedgers(masters.groups, masters.ledgers);
    invStore.setInventoryMasters({ stockItems: masters.stockItems }, company.id);

    const fixture = TestBed.createComponent(VoucherGridComponent);
    fixture.detectChanges();
    for (const r of httpMock.match((req) => req.url.endsWith('/voucher-types'))) {
      r.flush(masters.voucherTypes);
    }
    await flushTicks();
    flushNextNumber(httpMock, 'P-1');
    await flushTicks();

    const grid = fixture.componentInstance;

    // 1. CREDIT_NOTE (Sales Return) -> INWARD inventory + DR GST tax lines
    grid.initializeBlankVoucher('CREDIT_NOTE');
    flushNextNumber(httpMock, 'CN-001');
    expect(grid.isOutwardStockMovement()).toBe(false);
    expect(grid.isOutwardInvoice()).toBe(false);
    grid.openItemBatchModal('SOURCE', 0);
    expect(grid.activeBatchModalDirection()).toBe('INWARD');
    grid.activeItemBatchModal.set(null);

    grid.onPartyLedgerSelected({ id: 'led-debtor', label: 'Apex Diagnostics Pvt Ltd' });
    grid.onStockItemSelected(0, { id: 'item-reagent', label: 'Hematology Reagent Kit' });
    grid.onItemHookQtyOrRateChange(0, '5', '1000.00', '0');

    grid.applySuggestedGstLines({
      supplyNature: 'INTRA_STATE',
      companyStateCode: '33',
      placeOfSupplyState: '33',
      lineBreakups: [],
      slabTotals: [],
      totalAssessableValue: '5000.00',
      totalCgst: '450.00',
      totalSgst: '450.00',
      totalIgst: '0.00',
      totalCess: '0.00',
      totalTax: '900.00',
      suggestedTaxLines: [
        { dutyHead: 'CGST', ledgerId: 'led-cgst-generic', ledgerName: 'CGST', ratePct: '9', amount: '450.00' },
        { dutyHead: 'SGST_UTGST', ledgerId: 'led-sgst-generic', ledgerName: 'SGST', ratePct: '9', amount: '450.00' },
      ],
    });

    expect(grid.gridLines()[0].side).toBe('DR');
    expect(grid.gridLines()[1].side).toBe('DR');

    const cnReq = grid.buildUpsertRequest('POST');
    expect(cnReq.inventoryLines?.[0].movementDirection).toBe('INWARD');
    expect(cnReq.lines.find((l) => l.ledgerId === 'led-cgst-generic')?.side).toBe('DR');
    expect(cnReq.lines.find((l) => l.ledgerId === 'led-debtor')?.side).toBe('CR');

    // 2. DEBIT_NOTE (Purchase Return) -> OUTWARD inventory + CR GST tax lines
    grid.initializeBlankVoucher('DEBIT_NOTE');
    flushNextNumber(httpMock, 'DN-001');
    expect(grid.isOutwardStockMovement()).toBe(true);
    expect(grid.isOutwardInvoice()).toBe(true);
    grid.openItemBatchModal('SOURCE', 0);
    expect(grid.activeBatchModalDirection()).toBe('OUTWARD');
    grid.activeItemBatchModal.set(null);

    grid.onPartyLedgerSelected({ id: 'led-creditor', label: 'Kaveri MedTech Suppliers' });
    grid.onStockItemSelected(0, { id: 'item-reagent', label: 'Hematology Reagent Kit' });
    grid.onItemHookQtyOrRateChange(0, '5', '800.00', '0');

    grid.applySuggestedGstLines({
      supplyNature: 'INTRA_STATE',
      companyStateCode: '33',
      placeOfSupplyState: '33',
      lineBreakups: [],
      slabTotals: [],
      totalAssessableValue: '4000.00',
      totalCgst: '360.00',
      totalSgst: '360.00',
      totalIgst: '0.00',
      totalCess: '0.00',
      totalTax: '720.00',
      suggestedTaxLines: [
        { dutyHead: 'CGST', ledgerId: 'led-cgst-generic', ledgerName: 'CGST', ratePct: '9', amount: '360.00' },
        { dutyHead: 'SGST_UTGST', ledgerId: 'led-sgst-generic', ledgerName: 'SGST', ratePct: '9', amount: '360.00' },
      ],
    });

    expect(grid.gridLines()[0].side).toBe('CR');
    expect(grid.gridLines()[1].side).toBe('CR');

    const dnReq = grid.buildUpsertRequest('POST');
    expect(dnReq.inventoryLines?.[0].movementDirection).toBe('OUTWARD');
    expect(dnReq.lines.find((l) => l.ledgerId === 'led-cgst-generic')?.side).toBe('CR');
    expect(dnReq.lines.find((l) => l.ledgerId === 'led-creditor')?.side).toBe('DR');

    httpMock.verify();
  });

  // =========================================================================
  // GAP-W3-WEB-003
  // =========================================================================
  it('GAP-W3-WEB-003: Order specs default to NORMAL, Invoices default to ITEM_INVOICE (or ACCOUNTING_INVOICE when accounts-only), REJECTIONS_OUT uses Ctrl+F5, and unused numbers parse DTOs without [object Object]', async () => {
    expect(resolveVoucherSpecByCategory('SALES_ORDER').defaultPostingNature).toBe('NORMAL');
    expect(resolveVoucherSpecByCategory('PURCHASE_ORDER').defaultPostingNature).toBe('NORMAL');
    expect(resolveVoucherSpecByCategory('JOB_WORK_OUT_ORDER').defaultPostingNature).toBe('NORMAL');
    expect(resolveVoucherSpecByCategory('JOB_WORK_IN_ORDER').defaultPostingNature).toBe('NORMAL');
    expect(resolveVoucherSpecByCategory('SALES').defaultPersistedView).toBe('ITEM_INVOICE');
    expect(resolveVoucherSpecByCategory('PURCHASE').defaultPersistedView).toBe('ITEM_INVOICE');
    expect(resolveVoucherSpecByCategory('DEBIT_NOTE').defaultPersistedView).toBe('ITEM_INVOICE');
    expect(resolveVoucherSpecByCategory('CREDIT_NOTE').defaultPersistedView).toBe('ITEM_INVOICE');
    expect(resolveVoucherSpecByCategory('REJECTIONS_OUT').shortcutKey).toBe('Ctrl+F5');

    // No duplicate shortcut keys across PREDEFINED_24_VOUCHER_SPECS
    const keys = PREDEFINED_24_VOUCHER_SPECS.map((s) => s.shortcutKey).filter(Boolean);
    expect(new Set(keys).size).toBe(keys.length);

    await TestBed.configureTestingModule({
      imports: [VoucherGridComponent],
      providers: [
        provideRouter(APP_ROUTES),
        provideHttpClient(withInterceptors([idempotencyInterceptor])),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyStore = TestBed.inject(CompanyContextStore);
    const coaStore = TestBed.inject(ChartOfAccountsStore);

    const company = seedCompany(companyStore, { maintainInventory: true, inventoryIntegrated: false });
    const masters = seedWave3Masters(company.id);
    coaStore.setGroupsAndLedgers(masters.groups, masters.ledgers);

    const fixture = TestBed.createComponent(VoucherGridComponent);
    fixture.detectChanges();
    for (const r of httpMock.match((req) => req.url.endsWith('/voucher-types'))) {
      r.flush(masters.voucherTypes.map((vt) => ({ ...vt, defaultEntryMode: null })));
    }
    await flushTicks();
    flushNextNumber(httpMock, 'P-1');
    await flushTicks();

    const grid = fixture.componentInstance;
    // Accounts-only (`inventoryIntegrated: false`) falls back cleanly to ACCOUNTING_INVOICE
    grid.initializeBlankVoucher('SALES');
    flushNextNumber(httpMock, 'S-1');
    expect(grid.persistedView()).toBe('ACCOUNTING_INVOICE');

    // Unused voucher numbers modal parses structured UnusedVoucherNumberDto[] cleanly
    const unusedPromise = grid.openUnusedVoucherNumbersModal();
    const unusedReq = httpMock.expectOne(
      (r) => r.method === 'GET' && r.url.includes(`/companies/${company.id}/vouchers/unused-numbers`),
    );
    unusedReq.flush([
      {
        id: 'u-1',
        voucherTypeId: 'vt-sales',
        voucherNumber: 'INV/25-26/004',
        numericSeq: 4,
        status: 'AVAILABLE',
        releasedReason: 'Deleted draft',
      },
      {
        id: 'u-2',
        voucherTypeId: 'vt-sales',
        voucherNumber: 'INV/25-26/009',
        numericSeq: 9,
        status: 'AVAILABLE',
        releasedReason: 'Inserted earlier voucher',
      },
    ]);
    await unusedPromise;
    fixture.detectChanges();

    expect(grid.unusedVoucherNumbers()).toEqual(['INV/25-26/004', 'INV/25-26/009']);
    const modalText = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(modalText).toContain('INV/25-26/004');
    expect(modalText).toContain('Deleted draft');
    expect(modalText).not.toContain('[object Object]');

    httpMock.verify();
  });

  // =========================================================================
  // GAP-W3-WEB-004
  // =========================================================================
  it('GAP-W3-WEB-004: persists isPostDated with Alt+T badge, guards PageUp/PageDown when dirty, deletes focused middle row via Ctrl+D in Ledger & Item grids, and calls DELETE /vouchers/{id} via Alt+D', async () => {
    await TestBed.configureTestingModule({
      imports: [VoucherGridComponent],
      providers: [
        provideRouter(APP_ROUTES),
        provideHttpClient(withInterceptors([idempotencyInterceptor, etagInterceptor])),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyStore = TestBed.inject(CompanyContextStore);
    const coaStore = TestBed.inject(ChartOfAccountsStore);
    const invStore = TestBed.inject(InventoryStore);
    const shortcutRegistry = TestBed.inject(ShortcutCommandRegistry);

    const company = seedCompany(companyStore);
    const masters = seedWave3Masters(company.id);
    coaStore.setGroupsAndLedgers(masters.groups, masters.ledgers);
    invStore.setInventoryMasters({ stockItems: masters.stockItems }, company.id);

    const fixture = TestBed.createComponent(VoucherGridComponent);
    fixture.detectChanges();
    for (const r of httpMock.match((req) => req.url.endsWith('/voucher-types'))) {
      r.flush(masters.voucherTypes);
    }
    await flushTicks();
    flushNextNumber(httpMock, 'P-1');
    await flushTicks();
    fixture.detectChanges();

    const grid = fixture.componentInstance;

    // 1. Alt+T badge uses single underline (mc-key-alt) and persists isPostDated
    const pdBtn = (fixture.nativeElement as HTMLElement).querySelector(
      '[data-testid="btn-toggle-postdated"]',
    );
    expect(pdBtn?.querySelector('.mc-key-alt')?.textContent?.trim()).toBe('T');
    expect(pdBtn?.querySelector('.mc-key-ctrl')).toBeNull();

    grid.initializeBlankVoucher('JOURNAL');
    flushNextNumber(httpMock, 'J-1');
    grid.onLineLedgerSelected(0, { id: 'led-rent', label: 'Office Rent Expense' });
    grid.onLineAmountChange(0, '5000.00');
    grid.appendBlankLine();
    grid.onLineSideChange(1, 'CR');
    grid.onLineLedgerSelected(1, { id: 'led-cash', label: 'Cash' });
    grid.onLineAmountChange(1, '5000.00');
    shortcutRegistry.triggerCommand('voucher.togglePostDated');
    expect(grid.isPostDated()).toBe(true);
    expect(grid.buildUpsertRequest('POST').isPostDated).toBe(true);

    // 2. PageUp while dirty opens dirty-nav guard WITHOUT firing GET /vouchers/adjacent
    expect(companyStore.hasUnsavedDraft()).toBe(true);
    await grid.navigateAdjacentVoucher('PREV');
    expect(grid.dirtyNavPromptOpen()).toBe(true);
    httpMock.expectNone((r) => r.url.includes('/vouchers/adjacent'));

    // Discard proceeds to fetch adjacent voucher and hydrates isPostDated
    const discardPromise = grid.discardAndProceedDirtyNav();
    const adjReq = httpMock.expectOne(
      (r) => r.method === 'GET' && r.url.includes(`/companies/${company.id}/vouchers/adjacent`),
    );
    adjReq.flush({
      id: 'vch-draft-del',
      companyId: company.id,
      voucherTypeId: 'vt-journal',
      voucherTypeName: 'Journal',
      voucherCategory: 'JOURNAL',
      voucherNumber: 'J-90',
      voucherDate: '2025-05-19',
      persistedView: 'AS_VOUCHER',
      postingNature: 'NORMAL',
      isPostDated: true,
      status: 'DRAFT',
      currencyCode: 'INR',
      narration: 'Draft journal for deletion',
      totalDebit: '2000.00',
      totalCredit: '2000.00',
      lines: [
        { lineNo: 1, lineRole: 'LEDGER', ledgerId: 'led-rent', side: 'DR', amount: '2000.00' },
        { lineNo: 2, lineRole: 'LEDGER', ledgerId: 'led-cash', side: 'CR', amount: '2000.00' },
      ],
      versionNo: 3,
    } satisfies VoucherDetailDto);
    await discardPromise;
    expect(grid.editingVoucherId()).toBe('vch-draft-del');
    expect(grid.isPostDated()).toBe(true);

    // 3. Alt+D on saved DRAFT opens confirmation modal -> calls DELETE /vouchers/vch-draft-del with If-Match: "v3"
    shortcutRegistry.triggerCommand('register.deleteVoucher');
    fixture.detectChanges();
    expect(grid.deleteModalOpen()).toBe(true);
    const delPromise = grid.confirmDeleteSavedVoucher();
    const delReq = httpMock.expectOne(
      (r) => r.method === 'DELETE' && r.url.endsWith(`/companies/${company.id}/vouchers/vch-draft-del`),
    );
    expect(delReq.request.headers.get('If-Match')).toBe('"v3"');
    expect(delReq.request.headers.get('Idempotency-Key')).toBeTruthy();
    delReq.flush(null, { status: 204, statusText: 'No Content' });
    await delPromise;
    flushNextNumber(httpMock, 'J-91');
    expect(grid.editingVoucherId()).toBeNull();
    expect(grid.isPostDated()).toBe(false); // Reset on blank init!

    // 4. Ctrl+D deletes FOCUSED middle row (index 1 of 3) in Ledger Grid
    grid.onLineLedgerSelected(0, { id: 'led-rent', label: 'Office Rent Expense' });
    grid.appendBlankLine();
    grid.onLineLedgerSelected(1, { id: 'led-cash', label: 'Cash' });
    grid.appendBlankLine();
    grid.onLineLedgerSelected(2, { id: 'led-hdfc', label: 'HDFC Bank Current A/c' });
    grid.setActiveGridCell('LEDGER', 1);
    expect(grid.deleteActiveGridRow()).toBe(true);
    expect(grid.gridLines().map((l) => l.ledgerId)).toEqual(['led-rent', 'led-hdfc']);

    // 5. Ctrl+D deletes FOCUSED middle row (index 1 of 3) in Item Grid
    grid.initializeBlankVoucher('SALES');
    flushNextNumber(httpMock, 'S-200');
    grid.onStockItemSelected(0, { id: 'item-reagent', label: 'Hematology Reagent Kit' });
    grid.addItemHookRow();
    grid.onStockItemSelected(1, { id: 'item-cuvette', label: 'Optical Cuvette Pack' });
    grid.addItemHookRow();
    grid.onStockItemSelected(2, { id: 'item-reagent', label: 'Hematology Reagent Kit' });
    grid.setActiveGridCell('ITEM', 1);
    expect(grid.deleteActiveGridRow()).toBe(true);
    expect(grid.itemHookRows().map((r) => r.stockItemId)).toEqual(['item-reagent', 'item-reagent']);

    httpMock.verify();
  });

  // =========================================================================
  // GAP-W3-WEB-005
  // =========================================================================
  it('GAP-W3-WEB-005: shows live Cur Bal, supports Amount->Rate back-calc, dual Disc % + Disc Amt, blank-Item Enter advance, generic CGST auto-calc, Price Level lookup, editable >50 rows, AUTOMATIC_MANUAL_OVERRIDE, overrideCreditLimit & multi-GSTIN next-number', async () => {
    await TestBed.configureTestingModule({
      imports: [VoucherGridComponent],
      providers: [
        provideRouter(APP_ROUTES),
        provideHttpClient(withInterceptors([idempotencyInterceptor])),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyStore = TestBed.inject(CompanyContextStore);
    const coaStore = TestBed.inject(ChartOfAccountsStore);
    const invStore = TestBed.inject(InventoryStore);

    const company = seedCompany(companyStore, { multiGstinEnabled: true });
    const masters = seedWave3Masters(company.id);
    coaStore.setGroupsAndLedgers(masters.groups, masters.ledgers);
    invStore.setInventoryMasters({ stockItems: masters.stockItems }, company.id);

    const fixture = TestBed.createComponent(VoucherGridComponent);
    fixture.detectChanges();
    for (const r of httpMock.match((req) => req.url.endsWith('/voucher-types'))) {
      r.flush(masters.voucherTypes);
    }
    await flushTicks();
    flushNextNumber(httpMock, 'P-1');
    await flushTicks();

    const grid = fixture.componentInstance;

    // 1. Live Cur Bal on Single Entry uses currentBalance (85,000.00), NOT static openingBalance (10,000.00)
    grid.onSingleEntryAccountSelected({ id: 'led-hdfc', label: 'HDFC Bank Current A/c' });
    expect(grid.headerAccountCurrentBalance()).toEqual({ balance: '85000.00', side: 'DR' });

    // 2. Switch to SALES (ITEM_INVOICE + AUTOMATIC_MANUAL_OVERRIDE -> editable voucher number)
    grid.initializeBlankVoucher('SALES');
    flushNextNumber(httpMock, 'S-01');
    expect(grid.persistedView()).toBe('ITEM_INVOICE');
    expect(grid.isManualNumbering()).toBe(true);

    // Multi-GSTIN next-number passes gstRegistrationId
    grid.onCompanyGstinChange('gstin-mh-27');
    const nextNoReq = httpMock.expectOne(
      (r) =>
        r.method === 'GET' &&
        r.url.includes(`/companies/${company.id}/vouchers/next-number`) &&
        r.params.get('gstRegistrationId') === 'gstin-mh-27',
    );
    nextNoReq.flush({ voucherNumber: 'MH/25-26/001' });
    await flushTicks();
    expect(grid.voucherNumber()).toBe('MH/25-26/001');

    // Party live Cur Bal shows 42,000.00 (not static 12,000.00 openingBalance)
    grid.onPartyLedgerSelected({ id: 'led-debtor', label: 'Apex Diagnostics Pvt Ltd' });
    expect(grid.partyCurrentBalance()?.balance).toBe('42000.00');

    // Dual Disc % + Disc Amt exact arithmetic: 10 * 100.00 = 1000 -> -10% = 900 -> -50.00 = 850.00
    grid.onStockItemSelected(0, { id: 'item-reagent', label: 'Hematology Reagent Kit' });
    grid.onItemHookQtyOrRateChange(0, '10', '100.00', '10', '0');
    expect(grid.itemHookRows()[0].amount).toBe('900.00');
    grid.onItemHookDiscountAmountChange(0, '50.00');
    expect(grid.itemHookRows()[0].amount).toBe('850.00');

    // Amount -> Rate exact back-calculation: amount=2250.00, qty=10, discPct=10%, discAmt=0 -> rate=250.00
    grid.onItemHookDiscountAmountChange(0, '0');
    grid.onItemHookAmountOverride(0, '2250.00');
    expect(grid.itemHookRows()[0].rate).toBe('250.00');

    // Price Level lookup queries GET /price-lists/lookup and updates rate + discountPct
    grid.onPriceLevelChange('Wholesale');
    const plReq = httpMock.expectOne(
      (r) =>
        r.method === 'GET' &&
        r.url.endsWith(`/companies/${company.id}/price-lists/lookup`) &&
        r.params.get('priceLevelName') === 'Wholesale' &&
        r.params.get('stockItemId') === 'item-reagent',
    );
    plReq.flush({
      stockItemId: 'item-reagent',
      priceLevelName: 'Wholesale',
      rate: '1000.00',
      discountPct: '0',
    });
    await flushTicks();
    expect(grid.itemHookRows()[0].rate).toBe('1000.00');
    expect(grid.itemHookRows()[0].amount).toBe('10000.00');

    // Blank Item row Enter advances to Additional/Tax Ledgers section
    grid.addItemHookRow();
    expect(grid.itemHookRows()).toHaveLength(2);
    grid.onEmptyItemRowAdvanceToLedgers(1);
    expect(grid.itemHookRows()).toHaveLength(1);
    expect(grid.activeGridSection()).toBe('LEDGER');

    // Selecting generic CGST (gstRatePct = null) auto-populates slab-computed 900.00 (9% of 10,000)
    grid.onLineLedgerSelected(0, { id: 'led-cgst-generic', label: 'CGST' });
    expect(grid.gridLines()[0].amount).toBe('900.00');

    // overrideCreditLimit + discountAmount + companyGstinId serialized cleanly in UpsertVoucherRequest
    grid.overrideCreditLimit.set(true);
    grid.onItemHookDiscountAmountChange(0, '100.00');
    const req = grid.buildUpsertRequest('POST');
    expect(req.overrideCreditLimit).toBe(true);
    expect(req.companyGstinId).toBe('gstin-mh-27');
    expect(req.inventoryLines?.[0].discountAmount).toBe('100.00');
    expect(req.inventoryLines?.[0].accountingLedgerId).toBe('led-sales');

    // > 50 rows in AS_VOUCHER remain editable (uses real controls inside virtual viewport, not read-only spans)
    grid.initializeBlankVoucher('JOURNAL');
    flushNextNumber(httpMock, 'J-55');
    for (let i = 0; i < 54; i += 1) {
      grid.appendBlankLine();
    }
    fixture.detectChanges();
    expect(grid.gridLines().length).toBe(55);
    expect((fixture.nativeElement as HTMLElement).querySelector('cdk-virtual-scroll-viewport')).toBeTruthy();

    httpMock.verify();
  });

  // =========================================================================
  // GAP-W3-WEB-006
  // =========================================================================
  it('GAP-W3-WEB-006: Ctrl+Alt+F calls live POST /gst/compute-preview on invoices and opens Statutory/TDS autofill on non-invoices; journal.postConfirm defaults focus to safe Return [R]', async () => {
    await TestBed.configureTestingModule({
      imports: [VoucherGridComponent],
      providers: [
        provideRouter(APP_ROUTES),
        provideHttpClient(withInterceptors([idempotencyInterceptor])),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyStore = TestBed.inject(CompanyContextStore);
    const coaStore = TestBed.inject(ChartOfAccountsStore);
    const shortcutRegistry = TestBed.inject(ShortcutCommandRegistry);

    const company = seedCompany(companyStore);
    const masters = seedWave3Masters(company.id);
    coaStore.setGroupsAndLedgers(masters.groups, masters.ledgers);

    const fixture = TestBed.createComponent(VoucherGridComponent);
    fixture.detectChanges();
    for (const r of httpMock.match((req) => req.url.endsWith('/voucher-types'))) {
      r.flush(masters.voucherTypes);
    }
    await flushTicks();
    flushNextNumber(httpMock, 'P-1');
    await flushTicks();

    const grid = fixture.componentInstance;

    // 1. Non-invoice Ctrl+Alt+F opens Statutory / TDS Autofill modal and computes exact TDS line
    grid.initializeBlankVoucher('JOURNAL');
    flushNextNumber(httpMock, 'J-1');
    grid.onLineLedgerSelected(0, { id: 'led-rent', label: 'Office Rent Expense' });
    grid.onLineAmountChange(0, '50000.00');
    shortcutRegistry.triggerCommand('voucher.autofill');
    fixture.detectChanges();
    expect(grid.statutoryAutofillModalOpen()).toBe(true);
    grid.statutoryAutofillBaseAmount.set('50000.00');
    grid.statutoryAutofillRatePct.set('10');
    grid.applyStatutoryAutofill();
    expect(grid.gridLines().some((l) => l.ledgerId === 'led-tds-194j' && l.amount === '5000.00')).toBe(true);

    // 2. Invoice Ctrl+Alt+F invokes live server POST /gst/compute-preview
    grid.initializeBlankVoucher('SALES');
    flushNextNumber(httpMock, 'S-1');
    grid.applyPersistedView('ACCOUNTING_INVOICE');
    grid.onPartyLedgerSelected({ id: 'led-debtor', label: 'Apex Diagnostics Pvt Ltd' });
    grid.onLineLedgerSelected(0, { id: 'led-sales', label: 'Domestic Sales' });
    grid.onInvoiceLineAmountManualChange(0, '20000.00');
    fixture.detectChanges();

    shortcutRegistry.triggerCommand('voucher.autofill');
    const gstReq = httpMock.expectOne(
      (r) => r.method === 'POST' && r.url.endsWith(`/companies/${company.id}/gst/compute-preview`),
    );
    gstReq.flush({
      supplyNature: 'INTRA_STATE',
      companyStateCode: '33',
      placeOfSupplyState: '33',
      lineBreakups: [],
      slabTotals: [],
      totalAssessableValue: '20000.00',
      totalCgst: '1800.00',
      totalSgst: '1800.00',
      totalIgst: '0.00',
      totalCess: '0.00',
      totalTax: '3600.00',
      suggestedTaxLines: [
        { dutyHead: 'CGST', ledgerId: 'led-cgst-generic', ledgerName: 'CGST', ratePct: '9', amount: '1800.00', side: 'CR' },
        { dutyHead: 'SGST_UTGST', ledgerId: 'led-sgst-generic', ledgerName: 'SGST', ratePct: '9', amount: '1800.00', side: 'CR' },
      ],
    });
    await flushTicks();
    expect(grid.gridLines()).toHaveLength(3);
    expect(grid.gridLines()[1].amount).toBe('1800.00');

    // 3. Narration Enter opens journal.postConfirm with SAFE initial focus on Return [R]
    grid.onNarrationEnter(new Event('keydown'));
    fixture.detectChanges();
    await flushTicks();
    const returnBtn = (fixture.nativeElement as HTMLElement).querySelector(
      '[data-testid="accept-no-btn"]',
    ) as HTMLButtonElement | null;
    expect(document.activeElement).toBe(returnBtn);

    // Pressing Enter inside accept prompt does NOT hijack and auto-post!
    const submitSpy = vi.spyOn(grid, 'submitVoucher');
    grid.onAcceptPromptKeyDown(new KeyboardEvent('keydown', { key: 'Enter' }));
    expect(submitSpy).not.toHaveBeenCalled();

    httpMock.verify();
  });

  // =========================================================================
  // GAP-W3-WEB-007
  // =========================================================================
  it('GAP-W3-WEB-007: validates per-Cost-Category 100% allocation, multi-row Bank Allocation with Bank Name & E_FUND_TRANSFER & distinct transferModeRef, and GodownBatch activeRowIndex chip + maintainInBatches guard + Escape', async () => {
    await TestBed.configureTestingModule({
      imports: [
        CostAllocationPopoverComponent,
        BankAllocationPopoverComponent,
        GodownBatchPopoverComponent,
      ],
      providers: [
        provideHttpClient(withInterceptors([idempotencyInterceptor])),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyStore = TestBed.inject(CompanyContextStore);
    const coaStore = TestBed.inject(ChartOfAccountsStore);
    const invStore = TestBed.inject(InventoryStore);
    const shortcutRegistry = TestBed.inject(ShortcutCommandRegistry);

    const company = seedCompany(companyStore);
    const masters = seedWave3Masters(company.id);
    coaStore.setGroupsAndLedgers(masters.groups, masters.ledgers);
    const costLoadPromise = coaStore.loadCostCentresAndCategories(company.id);
    httpMock
      .expectOne((r) => r.url.endsWith(`/companies/${company.id}/cost-categories`))
      .flush(masters.costCategories);
    httpMock
      .expectOne((r) => r.url.endsWith(`/companies/${company.id}/cost-centres`))
      .flush(masters.costCentres);
    await costLoadPromise;
    invStore.setInventoryMasters(
      {
        godowns: [
          {
            id: 'gd-main',
            companyId: company.id,
            name: 'Main Location',
            aliasCode: 'MAIN',
            parentGodownId: null,
            address: null,
            isSystemGodown: true,
            allowStorageOfMaterials: true,
            ourStockWithThirdParty: false,
            thirdPartyStockWithUs: false,
            active: true,
            versionNo: 1,
          },
        ],
      },
      company.id,
    );

    // 1. CostAllocationPopoverComponent: parallel multi-category 100% validation
    const costFixture = TestBed.createComponent(CostAllocationPopoverComponent);
    costFixture.componentRef.setInput('isOpen', true);
    costFixture.componentRef.setInput('ledgerName', 'Office Rent Expense');
    costFixture.componentRef.setInput('targetAmount', '10000.00');
    costFixture.componentRef.setInput('targetSide', 'DR');
    costFixture.detectChanges();

    const costComp = costFixture.componentInstance;
    const committedCosts: (readonly CostAllocationDto[])[] = [];
    costComp.allocationsCommitted.subscribe((v) => committedCosts.push(v));

    // Category 1 (Branch): 6000 + 4000 = 10000; Category 2 (Department): 7000 (unbalanced!)
    costComp.rows.set([
      { rowId: 'c1', costCategoryId: 'cat-branch', costCategoryName: 'Branch', costCentreId: 'cc-chn', costCentreName: 'Chennai Branch', amount: '6000.00' },
      { rowId: 'c2', costCategoryId: 'cat-branch', costCategoryName: 'Branch', costCentreId: 'cc-blr', costCentreName: 'Bengaluru Branch', amount: '4000.00' },
      { rowId: 'c3', costCategoryId: 'cat-dept', costCategoryName: 'Department', costCentreId: 'cc-rd', costCentreName: 'R&D Division', amount: '7000.00' },
    ]);
    costComp.commitAllocations();
    expect(committedCosts).toHaveLength(0);
    expect(costComp.validationError()).toContain('Department');

    // Add balancing 3000 to Operations in Department -> BOTH categories total 10,000.00 (100% each) -> commits!
    costComp.rows.set([
      ...costComp.rows(),
      { rowId: 'c4', costCategoryId: 'cat-dept', costCategoryName: 'Department', costCentreId: 'cc-ops', costCentreName: 'Operations', amount: '3000.00' },
    ]);
    costComp.commitAllocations();
    expect(committedCosts).toHaveLength(1);
    expect(committedCosts[0]).toHaveLength(4);
    costFixture.destroy();

    // 2. BankAllocationPopoverComponent: Bank Name, E_FUND_TRANSFER, distinct transferModeRef, multi-row
    const bankFixture = TestBed.createComponent(BankAllocationPopoverComponent);
    bankFixture.componentRef.setInput('isOpen', true);
    bankFixture.componentRef.setInput('bankLedgerId', 'led-hdfc');
    bankFixture.componentRef.setInput('bankLedgerName', 'HDFC Bank Current A/c');
    bankFixture.componentRef.setInput('targetAmount', '25000.00');
    bankFixture.componentRef.setInput('targetSide', 'CR');
    bankFixture.componentRef.setInput('voucherDate', '2025-05-20');
    bankFixture.detectChanges();

    const bankComp = bankFixture.componentInstance;
    const committedBanks: (readonly BankAllocationDto[])[] = [];
    bankComp.allocationsCommitted.subscribe((v) => committedBanks.push(v));

    bankComp.rows.set([
      {
        rowId: 'b1',
        transactionType: 'E_FUND_TRANSFER',
        instrumentNo: 'UTR-001',
        instrumentDate: '2025-05-20',
        favouringName: 'Kaveri MedTech',
        bankName: 'State Bank of India',
        transferModeRef: 'IMPS-REF-991',
        amount: '15000.00',
      },
      {
        rowId: 'b2',
        transactionType: 'CHEQUE',
        instrumentNo: 'CHQ-7788',
        instrumentDate: '2025-05-20',
        favouringName: 'Kaveri MedTech',
        bankName: 'HDFC Bank',
        transferModeRef: '',
        amount: '10000.00',
      },
    ]);
    bankComp.commitAllocations();
    expect(committedBanks).toHaveLength(1);
    expect(committedBanks[0]).toHaveLength(2);
    expect(committedBanks[0][0]).toMatchObject({
      transactionType: 'E_FUND_TRANSFER',
      bankName: 'State Bank of India',
      instrumentNo: 'UTR-001',
      transferModeRef: 'IMPS-REF-991',
    });
    bankFixture.destroy();

    // 3. GodownBatchPopoverComponent: activeRowIndex chip click, blank batchName guard, nav.escape
    const batchFixture = TestBed.createComponent(GodownBatchPopoverComponent);
    batchFixture.componentRef.setInput('isOpen', true);
    batchFixture.componentRef.setInput('companyId', company.id);
    batchFixture.componentRef.setInput('stockItemId', 'item-reagent');
    batchFixture.componentRef.setInput('stockItemName', 'Hematology Reagent Kit');
    batchFixture.componentRef.setInput('movementDirection', 'OUTWARD');
    batchFixture.componentRef.setInput('maintainInBatches', true);
    batchFixture.componentRef.setInput('targetActualQty', '10');
    batchFixture.componentRef.setInput('targetBilledQty', '10');
    batchFixture.componentRef.setInput('defaultRate', '1000.00');
    batchFixture.componentRef.setInput('voucherDate', '2025-05-20');
    batchFixture.detectChanges();

    const batchReq = httpMock.expectOne((r) => r.url.includes('/batches'));
    batchReq.flush([
      {
        godownId: 'gd-main',
        godownName: 'Main Location',
        batchName: 'LOT-A1',
        availableQty: '6',
        mfgDate: '2025-01-01',
        expiryDate: '2026-01-01',
      },
      {
        godownId: 'gd-main',
        godownName: 'Main Location',
        batchName: 'LOT-B2',
        availableQty: '10',
        mfgDate: '2025-02-01',
        expiryDate: '2026-06-01',
      },
    ]);
    await flushTicks();
    batchFixture.detectChanges();

    const batchComp = batchFixture.componentInstance;
    const committedBatches: (readonly VoucherBatchAllocationDto[])[] = [];
    let cancelledCount = 0;
    batchComp.allocationsCommitted.subscribe((v) => committedBatches.push(v));
    batchComp.cancelled.subscribe(() => {
      cancelledCount += 1;
    });

    // Populate row 0, add row 1, focus row 1, click chip LOT-B2 -> populates ROW 1 (leaving ROW 0 intact!)
    batchComp.onBatchNameChange(0, 'LOT-A1');
    batchComp.onBilledQtyChange(0, '6');
    batchComp.appendSplitRow();
    batchComp.activeRowIndex.set(1);
    batchComp.pickAvailableBatch(batchComp.activeRowIndex(), batchComp.availableBatches()[1]);
    expect(batchComp.rows()[0].batchName).toBe('LOT-A1');
    expect(batchComp.rows()[1].batchName).toBe('LOT-B2');

    // Blank batchName when maintainInBatches === true must be rejected
    batchComp.onBatchNameChange(1, '   ');
    batchComp.onBilledQtyChange(1, '4');
    batchComp.commitAllocations();
    expect(committedBatches).toHaveLength(0);
    expect(batchComp.validationError()).toContain('Batch / Lot Name');

    // Restore batchName -> commits cleanly
    batchComp.onBatchNameChange(1, 'LOT-B2');
    batchComp.onBilledQtyChange(1, '4');
    batchComp.commitAllocations();
    expect(committedBatches).toHaveLength(1);
    expect(committedBatches[0]).toHaveLength(2);

    // nav.escape handled cleanly at MODAL scope
    shortcutRegistry.triggerCommand('nav.escape');
    expect(cancelledCount).toBe(1);
    batchFixture.destroy();

    httpMock.verify();
  });

  // =========================================================================
  // GAP-W3-WEB-008
  // =========================================================================
  it('GAP-W3-WEB-008: DayBook supports Alt+D DELETE with 409 surfacing, Space multi-select + Alt+R/Alt+U batch hide/restore, Shift+Enter single-row explode, distinct Alt+I Insert vs Alt+A Add, and accurate footerTotals excluding non-posting/post-dated rows', async () => {
    await TestBed.configureTestingModule({
      imports: [DayBookComponent],
      providers: [
        provideRouter(APP_ROUTES),
        provideHttpClient(withInterceptors([idempotencyInterceptor, etagInterceptor, problemDetailsInterceptor])),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyStore = TestBed.inject(CompanyContextStore);
    const router = TestBed.inject(Router);
    const voucherService = TestBed.inject(VoucherService);
    const shortcutRegistry = TestBed.inject(ShortcutCommandRegistry);
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    const company = seedCompany(companyStore);

    const fixture = TestBed.createComponent(DayBookComponent);
    fixture.detectChanges();
    for (const r of httpMock.match((req) => req.url.endsWith('/voucher-types'))) {
      r.flush([]);
    }

    const listReq = httpMock.expectOne(
      (r) => r.method === 'GET' && r.url.endsWith(`/companies/${company.id}/vouchers`),
    );
    listReq.flush({
      items: [
        {
          id: 'vch-posted-1',
          voucherDate: '2025-05-15',
          voucherTypeId: 'vt-sales',
          voucherTypeName: 'Sales',
          voucherCategory: 'SALES',
          voucherNumber: '1',
          particulars: 'Apex Diagnostics',
          status: 'POSTED',
          postingNature: 'NORMAL',
          isPostDated: false,
          debitAmount: '50000.00',
          creditAmount: '0.00',
          versionNo: 1,
        },
        {
          id: 'vch-draft-2',
          voucherDate: '2025-05-15',
          voucherTypeId: 'vt-payment',
          voucherTypeName: 'Payment',
          voucherCategory: 'PAYMENT',
          voucherNumber: '2',
          particulars: 'Draft Rent Payment',
          status: 'DRAFT',
          postingNature: 'NORMAL',
          isPostDated: false,
          debitAmount: '10000.00',
          creditAmount: '0.00',
          versionNo: 1,
        },
        {
          id: 'vch-opt-3',
          voucherDate: '2025-05-15',
          voucherTypeId: 'vt-sales',
          voucherTypeName: 'Sales',
          voucherCategory: 'SALES',
          voucherNumber: '3',
          particulars: 'Optional Proforma',
          status: 'POSTED',
          postingNature: 'OPTIONAL',
          isPostDated: false,
          debitAmount: '25000.00',
          creditAmount: '0.00',
          versionNo: 1,
        },
        {
          id: 'vch-pd-4',
          voucherDate: '2025-06-01',
          voucherTypeId: 'vt-payment',
          voucherTypeName: 'Payment',
          voucherCategory: 'PAYMENT',
          voucherNumber: '4',
          particulars: 'Post-Dated Cheque',
          status: 'POSTED',
          postingNature: 'NORMAL',
          isPostDated: true,
          debitAmount: '15000.00',
          creditAmount: '0.00',
          versionNo: 1,
        },
      ],
      nextCursor: null,
      hasMore: false,
    });
    await flushTicks();
    fixture.detectChanges();

    const db = fixture.componentInstance;

    // 1. footerTotals excludes OPTIONAL (25k) and isPostDated (15k) by default -> 50k + 10k = 60,000.00
    expect(db.footerTotals().totalDebitWire).toBe('60000.00');
    db.includeNonPostingInTotals.set(true);
    expect(db.footerTotals().totalDebitWire).toBe('100000.00');
    db.includeNonPostingInTotals.set(false);

    // 2. Shift+Enter explodes ONLY highlighted row (Payment #2 = index 0 in canonical sort) without enabling global detailedMode
    expect(db.visibleVouchers().map((v) => v.id)).toEqual([
      'vch-draft-2',
      'vch-posted-1',
      'vch-opt-3',
      'vch-pd-4',
    ]);
    const postedIdx = db.visibleVouchers().findIndex((v) => v.id === 'vch-posted-1');
    db.selectRow(postedIdx);
    shortcutRegistry.triggerCommand('report.explodeRow');
    fixture.detectChanges();
    expect(db.detailedMode()).toBe(false);
    expect(db.explodedRowIds().has('vch-posted-1')).toBe(true);
    expect(db.explodedRowIds().has('vch-draft-2')).toBe(false);

    // 3. Space selects multiple rows -> count pill appears -> Alt+R hides BOTH -> Alt+U restores BOTH
    db.toggleRowSelectionById('vch-posted-1');
    db.toggleRowSelectionById('vch-draft-2');
    fixture.detectChanges();
    expect(db.selectedRowIds().size).toBe(2);
    expect((fixture.nativeElement as HTMLElement).querySelector('[data-testid="daybook-selected-count"]')?.textContent).toContain('2 selected');

    db.removeSelectedLine();
    expect(db.visibleVouchers().map((v) => v.id)).toEqual(['vch-opt-3', 'vch-pd-4']);
    db.restoreLastRemovedLine();
    expect(db.visibleVouchers().map((v) => v.id)).toEqual([
      'vch-draft-2',
      'vch-posted-1',
      'vch-opt-3',
      'vch-pd-4',
    ]);

    // 4. Alt+I Insert passes insertBeforeVoucherId/Number differently from Alt+A Add
    db.selectRow(0); // vch-draft-2 (Payment #2)
    db.insertVoucher();
    expect(navSpy).toHaveBeenLastCalledWith(['/app/vouchers/new'], {
      queryParams: {
        mode: 'insert',
        insertBefore: 'vch-draft-2',
      },
    });
    const insertSeed = voucherService.consumeSeedParams();
    expect(insertSeed?.insertBeforeVoucherId).toBe('vch-draft-2');
    expect(insertSeed?.insertBeforeVoucherNumber).toBe('2');

    db.addVoucher();
    expect(navSpy).toHaveBeenLastCalledWith(['/app/vouchers/new']);
    const addSeed = voucherService.consumeSeedParams();
    expect(addSeed?.insertBeforeVoucherId).toBeUndefined();

    // 5. Alt+D on DRAFT calls DELETE /vouchers/vch-draft-2 and removes row; on POSTED 409 surfaces cleanly
    db.selectRow(0); // vch-draft-2
    db.openDeleteConfirmation();
    expect(db.deleteModalOpen()).toBe(true);
    const delDraftPromise = db.confirmDeleteSelectedVoucher();
    const delDraftReq = httpMock.expectOne(
      (r) => r.method === 'DELETE' && r.url.endsWith(`/companies/${company.id}/vouchers/vch-draft-2`),
    );
    expect(delDraftReq.request.headers.get('If-Match')).toBe('"v1"');
    delDraftReq.flush(null, { status: 204, statusText: 'No Content' });
    await delDraftPromise;
    expect(db.visibleVouchers().some((v) => v.id === 'vch-draft-2')).toBe(false);

    db.selectRow(0); // vch-posted-1 is now row 0!
    db.openDeleteConfirmation();
    const delPostedPromise = db.confirmDeleteSelectedVoucher();
    const delPostedReq = httpMock.expectOne(
      (r) => r.method === 'DELETE' && r.url.endsWith(`/companies/${company.id}/vouchers/vch-posted-1`),
    );
    delPostedReq.flush(
      { detail: 'Posted normal voucher cannot be deleted under MCA Edit Log (MC-ACC-VOUCHER-DELETE-PROTECTED).' },
      { status: 409, statusText: 'Conflict' },
    );
    await delPostedPromise;
    expect(db.errorBanner()).toContain('MC-ACC-VOUCHER-DELETE-PROTECTED');
    expect(db.visibleVouchers().some((v) => v.id === 'vch-posted-1')).toBe(true);

    httpMock.verify();
  });

  // =========================================================================
  // GAP-W3-WEB-009
  // =========================================================================
  it('GAP-W3-WEB-009: prevents Ctrl+Enter collision with screen.accept inside Typeahead, supports Alt+R narration repeat in Voucher scope without colliding with DayBook Alt+R, and supports Alt+N calculator outside Report scope', () => {
    TestBed.configureTestingModule({});
    const registry = TestBed.inject(ShortcutCommandRegistry);

    // 1. Verify zero same-scope chord collisions across entire registry
    const scopeChords = new Map<string, string>();
    for (const cmd of registry.commands()) {
      for (const chord of [cmd.primaryBinding, ...(cmd.alternateBindings ?? [])]) {
        const key = `${cmd.scope}::${chord}`;
        expect(scopeChords.has(key)).toBe(false);
        scopeChords.set(key, cmd.id);
      }
    }

    // 2. Ctrl+Enter inside mc-typeahead-select NEVER triggers screen.accept
    let acceptFired = 0;
    let alterFired = 0;
    const d1 = registry.bindHandler('screen.accept', 'SCREEN', () => {
      acceptFired += 1;
    });
    const d2 = registry.bindHandler('inline.alterMaster', 'EDITOR', () => {
      alterFired += 1;
    });

    const host = document.createElement('mc-typeahead-select');
    const inp = document.createElement('input');
    host.appendChild(inp);
    document.body.appendChild(host);

    const ctrlEnterEv = new KeyboardEvent('keydown', {
      key: 'Enter',
      ctrlKey: true,
      bubbles: true,
      cancelable: true,
    });
    Object.defineProperty(ctrlEnterEv, 'target', { value: inp });
    registry.dispatchKeyboardEvent(ctrlEnterEv);
    expect(alterFired).toBe(1);
    expect(acceptFired).toBe(0);

    d2();
    // Even if no inline.alterMaster registry handler is bound (component handles keydown locally),
    // Ctrl+Enter inside mc-typeahead-select MUST NOT fall through to screen.accept!
    const ctrlEnterLocalEv = new KeyboardEvent('keydown', {
      key: 'Enter',
      ctrlKey: true,
      bubbles: true,
      cancelable: true,
    });
    Object.defineProperty(ctrlEnterLocalEv, 'target', { value: inp });
    registry.dispatchKeyboardEvent(ctrlEnterLocalEv);
    expect(acceptFired).toBe(0);

    document.body.removeChild(host);
    d1();

    // 3. Alt+R in VOUCHER scope triggers voucher.repeatNarration; in SCREEN scope (DayBook) triggers register.removeLine
    let narrationRepeatCount = 0;
    let removeLineCount = 0;
    const dRemove = registry.bindHandler('register.removeLine', 'SCREEN', () => {
      removeLineCount += 1;
    });
    const dNarration = registry.bindHandler('voucher.repeatNarration', 'VOUCHER', () => {
      narrationRepeatCount += 1;
    });

    registry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'r', altKey: true }));
    expect(narrationRepeatCount).toBe(1);
    expect(removeLineCount).toBe(0);

    dNarration();
    registry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'r', altKey: true }));
    expect(removeLineCount).toBe(1);
    dRemove();

    // 4. Alt+N triggers report.autoColumn on Report screens and shell.calculator outside Report screens
    let calcCount = 0;
    let autoColCount = 0;
    const dCalc = registry.bindHandler('shell.calculator', 'GLOBAL', () => {
      calcCount += 1;
    });
    const dAutoCol = registry.bindHandler('report.autoColumn', 'REPORT', () => {
      autoColCount += 1;
    });

    registry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'n', altKey: true }));
    expect(autoColCount).toBe(1);
    expect(calcCount).toBe(0);

    dAutoCol();
    registry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'n', altKey: true }));
    expect(calcCount).toBe(1);
    dCalc();
  });

  it('Bug 2 regression: clearing narration on blank new voucher clears hasUnsavedDraft so PageUp loads adjacent voucher, while non-empty draft and editing mode preserve dirty guard', async () => {
    await TestBed.configureTestingModule({
      imports: [VoucherGridComponent],
      providers: [
        provideRouter(APP_ROUTES),
        provideHttpClient(withInterceptors([idempotencyInterceptor, etagInterceptor])),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyStore = TestBed.inject(CompanyContextStore);
    const coaStore = TestBed.inject(ChartOfAccountsStore);
    const invStore = TestBed.inject(InventoryStore);

    const company = seedCompany(companyStore);
    const masters = seedWave3Masters(company.id);
    coaStore.setGroupsAndLedgers(masters.groups, masters.ledgers);
    invStore.setInventoryMasters({ stockItems: masters.stockItems }, company.id);

    const fixture = TestBed.createComponent(VoucherGridComponent);
    fixture.detectChanges();
    for (const r of httpMock.match((req) => req.url.endsWith('/voucher-types'))) {
      r.flush(masters.voucherTypes);
    }
    await flushTicks();
    flushNextNumber(httpMock, 'P-1');
    await flushTicks();
    fixture.detectChanges();

    const grid = fixture.componentInstance;
    expect(grid.editingVoucherId()).toBeNull();
    expect(companyStore.hasUnsavedDraft()).toBe(false);

    // 1. Ctrl+R repeatLastNarration populates narration -> sets hasUnsavedDraft = true -> PageUp guards
    const repeatPromise = grid.repeatLastNarration();
    const lastNarrReq = httpMock.expectOne((r) =>
      r.url.includes(`/companies/${company.id}/vouchers/last-narration`),
    );
    lastNarrReq.flush({ narration: 'Being monthly office rent paid' });
    await repeatPromise;
    expect(grid.narration()).toBe('Being monthly office rent paid');
    expect(grid.hasMeaningfulDraftContent()).toBe(true);
    expect(companyStore.hasUnsavedDraft()).toBe(true);

    await grid.navigateAdjacentVoucher('PREV');
    expect(grid.dirtyNavPromptOpen()).toBe(true);
    httpMock.expectNone((r) => r.url.includes('/vouchers/adjacent'));
    grid.cancelDirtyNavPrompt();

    // 2. Clearing narration back to empty on blank new voucher clears hasUnsavedDraft -> PageUp loads adjacent voucher
    grid.narration.set('');
    grid.markDirty();
    expect(grid.hasMeaningfulDraftContent()).toBe(false);
    expect(companyStore.hasUnsavedDraft()).toBe(false);

    const navPromise = grid.navigateAdjacentVoucher('PREV');
    expect(grid.dirtyNavPromptOpen()).toBe(false);
    const adjReq = httpMock.expectOne(
      (r) => r.method === 'GET' && r.url.includes(`/companies/${company.id}/vouchers/adjacent`),
    );
    adjReq.flush({
      id: 'vch-prev-101',
      companyId: company.id,
      voucherTypeId: 'vt-payment',
      voucherTypeName: 'Payment',
      voucherCategory: 'PAYMENT',
      voucherNumber: 'P-100',
      voucherDate: '2025-05-19',
      persistedView: 'SINGLE_ENTRY',
      postingNature: 'NORMAL',
      status: 'POSTED',
      currencyCode: 'INR',
      narration: 'Prior posted payment',
      totalDebit: '1500.00',
      totalCredit: '1500.00',
      lines: [
        { lineNo: 1, lineRole: 'ACCOUNTING', ledgerId: 'led-hdfc', side: 'CR', amount: '1500.00' },
        { lineNo: 2, lineRole: 'LEDGER', ledgerId: 'led-rent', side: 'DR', amount: '1500.00' },
      ],
      versionNo: 2,
    } satisfies VoucherDetailDto);
    await navPromise;
    expect(grid.editingVoucherId()).toBe('vch-prev-101');
    expect(companyStore.hasUnsavedDraft()).toBe(false);

    // 3. Clearing narration on an existing loaded voucher (editingVoucherId !== null) MUST keep dirty guard active
    grid.narration.set('');
    grid.markDirty();
    expect(companyStore.hasUnsavedDraft()).toBe(true);
    await grid.navigateAdjacentVoucher('PREV');
    expect(grid.dirtyNavPromptOpen()).toBe(true);
    httpMock.expectNone((r) => r.url.includes('/vouchers/adjacent'));

    fixture.destroy();
    httpMock.verify();
  });
});
