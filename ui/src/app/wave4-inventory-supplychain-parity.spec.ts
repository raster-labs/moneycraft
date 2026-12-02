import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { APP_ROUTES } from './app.routes';
import { McProblemError } from './core/http/problem-details.interceptor';
import { ShortcutCommandRegistry } from './core/keyboard/shortcut-command.registry';
import {
  BatchAgeingReportDto,
  BillsPendingReportDto,
  BomCostEstimationReportDto,
  BomMaster,
  GodownMaster,
  GodownSummaryReportDto,
  InventoryRegisterReportDto,
  ManufacturingPreviewResponse,
  MovementAnalysisReportDto,
  OpenOrderLineDto,
  PhysicalStockPreviewResponse,
  StockCategorySummaryReportDto,
  StockGroupMaster,
  StockItemMaster,
  StockSummaryReportDto,
  UomMaster,
} from './features/inventory/inventory.models';
import { InventoryStore } from './features/inventory/inventory.store';
import { StockItemWorkbenchComponent } from './features/inventory/stock-item-workbench.component';
import { StockSummaryComponent } from './features/inventory/stock-summary.component';
import { ChartOfAccountsStore } from './features/masters/chart-of-accounts.store';
import { AccountGroup, Ledger, VoucherTypeMaster } from './features/masters/masters.models';
import { SecondaryMasterModalComponent } from './features/masters/secondary-master-modal.component';
import { SecondaryMasterModalService } from './features/masters/secondary-master-modal.service';
import { AccountBooksAndExceptionsComponent } from './features/reports/account-books-and-exceptions.component';
import { DayBookComponent } from './features/vouchers/day-book.component';
import { GodownBatchPopoverComponent } from './features/vouchers/godown-batch-popover.component';
import { VoucherGridComponent } from './features/vouchers/voucher-grid.component';
import { VoucherDetailDto } from './features/vouchers/vouchers.models';
import { VoucherService } from './features/vouchers/voucher.service';
import { GATEWAY_MENU_ITEMS } from './shell/gateway.component';
import { CompanyContextStore, CompanySummary } from './state/company-context.store';
import { NavigationStackStore } from './state/navigation-stack.store';

const CID = 'comp-w4-01';

const W4_COMPANY: CompanySummary = {
  id: CID,
  code: 'MCW401',
  legalName: 'Wave 4 Supply Chain Co.',
  mailingName: 'Wave 4 Supply Chain Co.',
  baseCurrencyCode: 'INR',
  currencySymbol: '₹',
  currencyScale: 2,
  booksBeginningFrom: '2025-04-01',
  financialYearFrom: '2025-04-01',
  stateCode: '33',
  countryCode: 'IN',
  pinCode: '600001',
  lastEntryDate: '2025-05-20',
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
    gstin: '33AAACW4001A1Z5',
    gstr1Periodicity: 'MONTHLY',
    gstEffectiveFrom: '2025-04-01',
    tdsEnabled: false,
    mcaEditLogEnforced: true,
  },
};

function makeGroup(
  id: string,
  name: string,
  nature: AccountGroup['nature'],
  behavesLikeSubledger = false,
): AccountGroup {
  return {
    id,
    companyId: CID,
    name,
    aliasCode: null,
    parentGroupId: null,
    nature,
    affectsGrossProfit: false,
    behavesLikeSubledger,
    netDebitCreditForReporting: false,
    usedForCalculation: false,
    methodToAllocatePurchase: 'NOT_APPLICABLE',
    scheduleIiiLineCode: null,
    defaultGstRatePct: null,
    defaultHsnSacCode: null,
    depthLevel: 1,
    isSystemGroup: true,
    sortOrder: 10,
    versionNo: 1,
  };
}

const W4_GROUPS: readonly AccountGroup[] = [
  makeGroup('grp-debtors', 'Sundry Debtors', 'ASSETS', true),
  makeGroup('grp-creditors', 'Sundry Creditors', 'LIABILITIES', true),
  makeGroup('grp-sales', 'Sales Accounts', 'INCOME'),
  makeGroup('grp-purchase', 'Purchase Accounts', 'EXPENSES'),
  makeGroup('grp-direct-exp', 'Direct Expenses', 'EXPENSES'),
];

function makeLedger(
  overrides: Partial<Ledger> & Pick<Ledger, 'id' | 'name' | 'groupId' | 'groupName'>,
): Ledger {
  return {
    companyId: CID,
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
  };
}

const W4_LEDGERS: readonly Ledger[] = [
  makeLedger({
    id: 'ldg-cust',
    name: 'Apollo Distributors',
    groupId: 'grp-debtors',
    groupName: 'Sundry Debtors',
    maintainBalancesBillByBill: true,
    defaultCreditPeriodDays: 30,
    partyRegistrationType: 'REGULAR',
    gstin: '33AABCA1111B1Z2',
  }),
  makeLedger({
    id: 'ldg-supp',
    name: 'Bharat Steel Works',
    groupId: 'grp-creditors',
    groupName: 'Sundry Creditors',
    openingSide: 'CR',
    maintainBalancesBillByBill: true,
    defaultCreditPeriodDays: 30,
    partyRegistrationType: 'REGULAR',
    gstin: '33AABCB2222C1Z3',
  }),
  makeLedger({
    id: 'ldg-sales',
    name: 'Local Sales',
    groupId: 'grp-sales',
    groupName: 'Sales Accounts',
    openingSide: 'CR',
    inventoryValuesAffected: true,
    gstApplicability: 'APPLICABLE',
    gstRatePct: '18',
    gstSupplyType: 'GOODS',
  }),
  makeLedger({
    id: 'ldg-purchase',
    name: 'Local Purchases',
    groupId: 'grp-purchase',
    groupName: 'Purchase Accounts',
    inventoryValuesAffected: true,
    gstApplicability: 'APPLICABLE',
    gstRatePct: '18',
    gstSupplyType: 'GOODS',
  }),
  makeLedger({
    id: 'ldg-wages',
    name: 'Factory Labour Wages',
    groupId: 'grp-direct-exp',
    groupName: 'Direct Expenses',
  }),
];

function makeVt(
  id: string,
  name: string,
  abbreviation: string,
  baseCategory: VoucherTypeMaster['baseCategory'],
  defaultEntryMode: VoucherTypeMaster['defaultEntryMode'] = 'ITEM_INVOICE',
): VoucherTypeMaster {
  return {
    id,
    companyId: CID,
    name,
    abbreviation,
    baseCategory,
    parentVoucherTypeId: null,
    postsAccountingEntries: baseCategory === 'SALES' || baseCategory === 'DEBIT_NOTE',
    movesInventory: true,
    defaultEntryMode,
    numberingMethod: 'AUTOMATIC_RETAIN_NUMBERS',
    preventDuplicateNumbers: true,
    useEffectiveDates: false,
    allowZeroValuedTransactions: false,
    makeOptionalByDefault: false,
    allowNarrationPerLedger: false,
    printAfterSave: false,
    isManufacturingJournal: false,
    approvalPolicy: 'SINGLE_STEP',
    shortcutKey: null,
    isSystemVoucherType: true,
    active: true,
    versionNo: 1,
  };
}

const W4_VOUCHER_TYPES: readonly VoucherTypeMaster[] = [
  makeVt('vt-so', 'Sales Order', 'S/Ord', 'SALES_ORDER'),
  makeVt('vt-dn', 'Delivery Note', 'Dely', 'DELIVERY_NOTE'),
  makeVt('vt-sales', 'Sales', 'Sale', 'SALES'),
  makeVt('vt-drn', 'Debit Note', 'D/Note', 'DEBIT_NOTE'),
  makeVt('vt-sj', 'Stock Journal', 'StkJrnl', 'STOCK_JOURNAL', 'DOUBLE_ENTRY'),
  makeVt('vt-phy', 'Physical Stock', 'PhyStk', 'PHYSICAL_STOCK'),
  makeVt('vt-jwo', 'Job Work Out Order', 'JWOut', 'JOB_WORK_OUT_ORDER'),
];

const W4_UOMS: readonly UomMaster[] = [
  { id: 'uom-nos', uomType: 'SIMPLE', symbol: 'NOS', formalName: 'Numbers', gstUqcCode: 'NOS', decimalPlaces: 0, firstUomId: null, conversionFactor: null, secondUomId: null, versionNo: 1 },
  { id: 'uom-kgs', uomType: 'SIMPLE', symbol: 'KGS', formalName: 'Kilograms', gstUqcCode: 'KGS', decimalPlaces: 3, firstUomId: null, conversionFactor: null, secondUomId: null, versionNo: 1 },
];

const W4_GODOWNS: readonly GodownMaster[] = [
  {
    id: 'gd-zone-parent',
    name: 'South India Zone (Parent Non-Storage)',
    aliasCode: 'ZONE-S',
    parentGodownId: null,
    address: 'Regional Office',
    allowStorageOfMaterials: false,
    ourStockWithThirdParty: false,
    thirdPartyStockWithUs: false,
    isSystemGodown: false,
    versionNo: 1,
  },
  {
    id: 'gd-main',
    name: 'Main Location',
    aliasCode: 'MAIN',
    parentGodownId: 'gd-zone-parent',
    address: 'Chennai Plant',
    allowStorageOfMaterials: true,
    ourStockWithThirdParty: false,
    thirdPartyStockWithUs: false,
    isSystemGodown: true,
    versionNo: 1,
  },
  {
    id: 'gd-depot',
    name: 'Coimbatore Depot',
    aliasCode: 'CBE',
    parentGodownId: 'gd-zone-parent',
    address: 'Coimbatore',
    allowStorageOfMaterials: true,
    ourStockWithThirdParty: false,
    thirdPartyStockWithUs: false,
    isSystemGodown: false,
    versionNo: 1,
  },
];

const W4_STOCK_GROUPS: readonly StockGroupMaster[] = [
  {
    id: 'sg-elec',
    name: 'Electronics',
    aliasCode: 'ELEC',
    parentStockGroupId: null,
    shouldQuantitiesOfItemsBeAdded: true,
    hsnSacCode: '8504',
    gstRatePct: '18',
    cessRatePct: '0',
    versionNo: 1,
  },
];

const W4_STOCK_ITEMS: readonly StockItemMaster[] = [
  {
    id: 'item-widget',
    name: 'Precision Sensor Widget',
    aliasCode: 'PSW-1',
    partNo: 'PART-PSW-01',
    description: 'Precision widget',
    stockGroupId: 'sg-elec',
    stockGroupName: 'Electronics',
    stockCategoryId: 'sc-sensors',
    stockCategoryName: 'Optical Sensors',
    baseUomId: 'uom-nos',
    baseUomSymbol: 'NOS',
    baseUomDecimals: 0,
    alternateUomId: null,
    conversionNumerator: null,
    conversionDenominator: null,
    maintainInBatches: true,
    trackDateOfMfg: true,
    useExpiryDates: true,
    costingMethod: 'FIFO',
    marketValuationMethod: 'STD_PRICE',
    standardCost: '100.00',
    standardSellingPrice: '180.00',
    openingQty: '100',
    openingRate: '100.00',
    openingValue: '10000.00',
    openingGodownId: 'gd-main',
    openingBatchName: 'BATCH-01',
    openingMfgDate: '2025-04-01',
    openingExpiryDate: '2026-06-30',
    gstApplicability: 'APPLICABLE',
    gstSupplyType: 'GOODS',
    hsnSacCode: '85044090',
    gstRatePct: '18',
    cessRatePct: '0',
    cessPerUnit: null,
    isTobaccoMrpItem: false,
    mrpPerUnit: null,
    defaultSalesLedgerId: 'ldg-sales',
    defaultPurchaseLedgerId: 'ldg-purchase',
    versionNo: 1,
  },
  {
    id: 'item-steel',
    name: 'Raw Alloy Sheet',
    aliasCode: 'RAS',
    partNo: 'RAW-01',
    description: null,
    stockGroupId: 'sg-elec',
    stockGroupName: 'Electronics',
    stockCategoryId: null,
    baseUomId: 'uom-kgs',
    baseUomSymbol: 'KGS',
    baseUomDecimals: 3,
    alternateUomId: null,
    conversionNumerator: null,
    conversionDenominator: null,
    maintainInBatches: false,
    trackDateOfMfg: false,
    useExpiryDates: false,
    costingMethod: 'AVG_COST',
    marketValuationMethod: 'AVG_PRICE',
    standardCost: '200.00',
    standardSellingPrice: '250.00',
    openingQty: '50',
    openingRate: '200.00',
    openingValue: '10000.00',
    openingGodownId: 'gd-main',
    openingBatchName: null,
    openingMfgDate: null,
    openingExpiryDate: null,
    gstApplicability: 'APPLICABLE',
    gstSupplyType: 'GOODS',
    hsnSacCode: '7208',
    gstRatePct: '18',
    cessRatePct: '0',
    cessPerUnit: null,
    isTobaccoMrpItem: false,
    mrpPerUnit: null,
    defaultSalesLedgerId: 'ldg-sales',
    defaultPurchaseLedgerId: 'ldg-purchase',
    versionNo: 1,
  },
  {
    id: 'item-scrap',
    name: 'Alloy Trim Scrap',
    aliasCode: 'SCRAP-01',
    partNo: null,
    description: null,
    stockGroupId: 'sg-elec',
    stockGroupName: 'Electronics',
    stockCategoryId: null,
    baseUomId: 'uom-kgs',
    baseUomSymbol: 'KGS',
    baseUomDecimals: 3,
    alternateUomId: null,
    conversionNumerator: null,
    conversionDenominator: null,
    maintainInBatches: false,
    trackDateOfMfg: false,
    useExpiryDates: false,
    costingMethod: 'AVG_COST',
    marketValuationMethod: 'AVG_PRICE',
    standardCost: '20.00',
    standardSellingPrice: '25.00',
    openingQty: '0',
    openingRate: '0.00',
    openingValue: '0.00',
    openingGodownId: 'gd-main',
    openingBatchName: null,
    openingMfgDate: null,
    openingExpiryDate: null,
    gstApplicability: 'APPLICABLE',
    gstSupplyType: 'GOODS',
    hsnSacCode: '7204',
    gstRatePct: '18',
    cessRatePct: '0',
    cessPerUnit: null,
    isTobaccoMrpItem: false,
    mrpPerUnit: null,
    defaultSalesLedgerId: 'ldg-sales',
    defaultPurchaseLedgerId: 'ldg-purchase',
    versionNo: 1,
  },
];

const W4_BOMS: readonly BomMaster[] = [
  {
    id: 'bom-widget-v1',
    stockItemId: 'item-widget',
    stockItemName: 'Precision Sensor Widget',
    bomName: 'Widget Standard BOM',
    unitOfManufacture: '1',
    components: [
      { stockItemId: 'item-steel', stockItemName: 'Raw Alloy Sheet', componentType: 'RAW_MATERIAL', quantity: '2' },
      { stockItemId: 'item-scrap', stockItemName: 'Alloy Trim Scrap', componentType: 'SCRAP', quantity: '0.2', costAllocationPct: '10' },
    ],
    additionalCostRules: [
      { ledgerId: 'ldg-wages', ledgerName: 'Factory Labour Wages', calculationBasis: 'FIXED_AMOUNT', rateOrAmount: '50.00' },
    ],
    versionNo: 1,
  },
];

async function flushTicks(): Promise<void> {
  await Promise.resolve();
  await new Promise((r) => setTimeout(r, 0));
  await Promise.resolve();
}

describe('Wave 4 Inventory Supply Chain, BOM Manufacturing, Physical Stock & Inventory Reports Parity (GAP-W4-WEB-001..007)', () => {
  let httpMock: HttpTestingController;
  let companyContext: CompanyContextStore;
  let coaStore: ChartOfAccountsStore;
  let inventoryStore: InventoryStore;
  let shortcutRegistry: ShortcutCommandRegistry;
  let navStack: NavigationStackStore;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [
        VoucherGridComponent,
        StockSummaryComponent,
        StockItemWorkbenchComponent,
        SecondaryMasterModalComponent,
        AccountBooksAndExceptionsComponent,
        DayBookComponent,
        GodownBatchPopoverComponent,
      ],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
    companyContext = TestBed.inject(CompanyContextStore);
    coaStore = TestBed.inject(ChartOfAccountsStore);
    inventoryStore = TestBed.inject(InventoryStore);
    shortcutRegistry = TestBed.inject(ShortcutCommandRegistry);
    navStack = TestBed.inject(NavigationStackStore);

    companyContext.setCompanies([W4_COMPANY], CID);
    companyContext.setPeriodRange('2025-04-01', '2026-03-31');
    companyContext.setWorkingDate('2025-05-20');
    coaStore.setGroupsAndLedgers(W4_GROUPS, W4_LEDGERS);
    inventoryStore.setInventoryMasters(
      {
        uoms: W4_UOMS,
        godowns: W4_GODOWNS,
        stockGroups: W4_STOCK_GROUPS,
        stockItems: W4_STOCK_ITEMS,
        boms: W4_BOMS,
      },
      CID,
    );
  });

  afterEach(() => {
    navStack.clear();
  });

  // ---------------------------------------------------------------------------
  // GAP-W4-WEB-001: Complete O2C / P2P Order & Tracking UI + Keyboard Picker + Alt+W Pre-Close
  // ---------------------------------------------------------------------------
  it('GAP-W4-WEB-001: links O2C/P2P Tracking & Order No via keyboard Open Order Picker, sends dueOnDate & linkedInwardAllocationId, supports Job Work Orders, and runs Alt+W Pre-Close with If-Match', async () => {
    const fixture = TestBed.createComponent(VoucherGridComponent);
    fixture.detectChanges();
    httpMock.match((r) => r.url.endsWith('/voucher-types')).forEach((r) => r.flush(W4_VOUCHER_TYPES));
    await flushTicks();
    httpMock.match((r) => r.url.endsWith('/vouchers/next-number')).forEach((r) => r.flush({ voucherNumber: '1' }));
    await flushTicks();

    const grid = fixture.componentInstance;

    // 1. Sales Order -> Due On date & Order No. sent cleanly
    grid.switchToCategory('SALES_ORDER');
    httpMock.match((r) => r.url.endsWith('/vouchers/next-number')).forEach((r) => r.flush({ voucherNumber: 'SO/001' }));
    await flushTicks();
    fixture.detectChanges();

    grid.onPartyLedgerSelected({ id: 'ldg-cust', label: 'Apollo Distributors' });
    grid.onStockItemSelected(0, { id: 'item-widget', label: 'Precision Sensor Widget' });
    grid.onItemSupplyChainMetaChange(0, { orderRefNo: 'SO/001', dueOnDate: '2025-06-15' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="item-due-on-0"]')).not.toBeNull();
    const soPayload = grid.buildUpsertRequest('POST');
    expect(soPayload.inventoryLines?.[0].orderRefNo).toBe('SO/001');
    expect(soPayload.inventoryLines?.[0].dueOnDate).toBe('2025-06-15');

    // 2. Job Work Out Order resolves JOB_WORK_OUT_ORDER kind
    grid.switchToCategory('JOB_WORK_OUT_ORDER');
    httpMock.match((r) => r.url.endsWith('/vouchers/next-number')).forEach((r) => r.flush({ voucherNumber: 'JWO/01' }));
    expect(grid.resolveOpenOrderKindForCategory()).toBe('JOB_WORK_OUT_ORDER');

    // 3. Sales Invoice -> keyboard-navigable Open Order Picker (Alt+Shift+O), preserves trackingNo AND supports Alt+W Pre-Close
    grid.switchToCategory('SALES');
    httpMock.match((r) => r.url.endsWith('/vouchers/next-number')).forEach((r) => r.flush({ voucherNumber: 'INV/01' }));
    await flushTicks();
    grid.onPartyLedgerSelected({ id: 'ldg-cust', label: 'Apollo Distributors' });
    grid.onAccountingLedgerSelected({ id: 'ldg-sales', label: 'Local Sales' });

    const openPromise = grid.openOrderLinkerModal();
    const openOrdReq = httpMock.expectOne(
      (r) =>
        r.url === `/api/v1/companies/${CID}/orders/open` &&
        r.params.get('orderType') === 'SALES_ORDER',
    );
    const openOrdersFixture: readonly OpenOrderLineDto[] = [
      {
        orderVoucherId: 'vch-so-1',
        orderAllocationId: 'alloc-so-1',
        orderNo: 'SO/001',
        orderDate: '2025-05-01',
        dueDate: '2025-06-15',
        orderType: 'SALES_ORDER',
        partyLedgerId: 'ldg-cust',
        partyLedgerName: 'Apollo Distributors',
        stockItemId: 'item-widget',
        stockItemName: 'Precision Sensor Widget',
        uomId: 'uom-nos',
        uomSymbol: 'NOS',
        orderedQty: '20',
        deliveredReceivedQty: '10',
        billedQty: '0',
        rejectedQty: '0',
        pendingQty: '10',
        trackingNo: 'DN-CHALLAN-77',
        status: 'PARTIAL',
        rate: '180.00',
        discountPct: '0',
        versionNo: 3,
      },
      {
        orderVoucherId: 'vch-so-2',
        orderAllocationId: 'alloc-so-2',
        orderNo: 'SO/002',
        orderDate: '2025-05-05',
        dueDate: '2025-06-20',
        orderType: 'SALES_ORDER',
        partyLedgerId: 'ldg-cust',
        partyLedgerName: 'Apollo Distributors',
        stockItemId: 'item-steel',
        stockItemName: 'Raw Alloy Sheet',
        uomId: 'uom-kgs',
        uomSymbol: 'KGS',
        orderedQty: '5',
        pendingQty: '5',
        trackingNo: 'DN-CHALLAN-88',
        status: 'OPEN',
        rate: '250.00',
        versionNo: 2,
      },
    ];
    openOrdReq.flush(openOrdersFixture);
    await openPromise;
    fixture.detectChanges();

    expect(grid.openOrderModalOpen()).toBe(true);
    // Keyboard navigate: ArrowDown -> Space select -> Alt+W Pre-Close highlighted order (SO/002)
    grid.onOpenOrderModalKeyDown(new KeyboardEvent('keydown', { key: 'ArrowDown', cancelable: true }));
    expect(grid.openOrderHighlightIdx()).toBe(1);

    grid.onOpenOrderModalKeyDown(
      new KeyboardEvent('keydown', { key: 'w', altKey: true, cancelable: true }),
    );
    fixture.detectChanges();
    expect(grid.precloseModalOpen()).toBe(true);
    grid.precloseQtyDraft.set('5');
    grid.precloseReasonDraft.set('Customer cancelled remainder');
    const preclosePromise = grid.submitPrecloseOrder();
    const precloseReq = httpMock.expectOne(`/api/v1/companies/${CID}/orders/alloc-so-2/preclose`);
    expect(precloseReq.request.method).toBe('POST');
    expect(precloseReq.request.headers.get('If-Match')).toBe('"v2"');
    expect(precloseReq.request.body).toMatchObject({
      precloseQty: '5',
      reason: 'Customer cancelled remainder',
      versionNo: 2,
    });
    precloseReq.flush({ ...openOrdersFixture[1], status: 'PRECLOSED', pendingQty: '0', preclosedQty: '5', versionNo: 3 });
    await preclosePromise;
    fixture.detectChanges();
    expect(grid.precloseModalOpen()).toBe(false);

    // ArrowUp to SO/001 -> Enter imports BOTH orderRefNo AND trackingNo!
    grid.openOrderHighlightIdx.set(0);
    grid.onOpenOrderModalKeyDown(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
    fixture.detectChanges();
    expect(grid.openOrderModalOpen()).toBe(false);
    const importedRow = grid.itemHookRows()[grid.itemHookRows().length - 1];
    expect(importedRow.orderRefNo).toBe('SO/001');
    expect(importedRow.trackingNo).toBe('DN-CHALLAN-77');
    const salesUpsert = grid.buildUpsertRequest('POST');
    const importedWireLine = salesUpsert.inventoryLines?.[salesUpsert.inventoryLines.length - 1];
    expect(importedWireLine?.orderRefNo).toBe('SO/001');
    expect(importedWireLine?.trackingNo).toBe('DN-CHALLAN-77');

    // 4. Debit Note -> exposes linkedInwardAllocationId and sends it cleanly in UpsertVoucherRequest
    grid.switchToCategory('DEBIT_NOTE');
    httpMock.match((r) => r.url.endsWith('/vouchers/next-number')).forEach((r) => r.flush({ voucherNumber: 'DN/01' }));
    await flushTicks();
    grid.onPartyLedgerSelected({ id: 'ldg-supp', label: 'Bharat Steel Works' });
    grid.onAccountingLedgerSelected({ id: 'ldg-purchase', label: 'Local Purchases' });
    grid.onStockItemSelected(0, { id: 'item-widget', label: 'Precision Sensor Widget' });
    grid.onItemSupplyChainMetaChange(0, { linkedInwardAllocationId: 'inw-alloc-999' });
    grid.allowOverFulfillmentOverride.set(true);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="item-linked-inward-0"]')).not.toBeNull();
    const dnReq = grid.buildUpsertRequest('POST');
    expect(dnReq.inventoryLines?.[0].linkedInwardAllocationId).toBe('inw-alloc-999');
    expect(dnReq.inventoryLines?.[0].allowOverFulfillment).toBe(true);

    fixture.destroy();
    httpMock.verify();
  });

  // ---------------------------------------------------------------------------
  // GAP-W4-WEB-002: Full BOM Manufacturing Journal (Co-Products/Scrap, Additional Costs & Reload Persistence)
  // ---------------------------------------------------------------------------
  it('GAP-W4-WEB-002: renders and persists Co-Products/Scrap, editable Additional Costs, Effective Unit Cost, and restores MANUFACTURING_JOURNAL mode on reload', async () => {
    const fixture = TestBed.createComponent(VoucherGridComponent);
    fixture.detectChanges();
    httpMock.match((r) => r.url.endsWith('/voucher-types')).forEach((r) => r.flush(W4_VOUCHER_TYPES));
    await flushTicks();
    httpMock.match((r) => r.url.endsWith('/vouchers/next-number')).forEach((r) => r.flush({ voucherNumber: '1' }));
    await flushTicks();

    const grid = fixture.componentInstance;
    grid.switchToCategory('STOCK_JOURNAL');
    httpMock.match((r) => r.url.endsWith('/vouchers/next-number')).forEach((r) => r.flush({ voucherNumber: 'SJ/10' }));
    await flushTicks();

    // Ctrl+H switches STOCK_JOURNAL -> MANUFACTURING_JOURNAL
    shortcutRegistry.triggerCommand('voucher.changeMode');
    fixture.detectChanges();
    expect(grid.bomManufacturingMode()).toBe(true);
    expect(grid.persistedView()).toBe('MANUFACTURING_JOURNAL');

    grid.onManufacturingProductSelected({ id: 'item-widget', label: 'Precision Sensor Widget' });
    grid.manufacturedQty.set('10');
    grid.manufacturingTargetGodownId.set('gd-main');

    const previewPromise = grid.runManufacturingBomPreview();
    const previewReq = httpMock.expectOne(`/api/v1/companies/${CID}/vouchers/manufacturing-preview`);
    const previewResp: ManufacturingPreviewResponse = {
      bomId: 'bom-widget-v1',
      bomName: 'Widget Standard BOM',
      finishedStockItemId: 'item-widget',
      finishedStockItemName: 'Precision Sensor Widget',
      manufacturedQty: '10',
      finishedQty: '10',
      components: [
        {
          stockItemId: 'item-steel',
          stockItemName: 'Raw Alloy Sheet',
          componentType: 'RAW_MATERIAL',
          godownId: 'gd-main',
          uomId: 'uom-kgs',
          uomSymbol: 'KGS',
          requiredQty: '20',
          unitRate: '200.00',
          amount: '4000.00',
        },
      ],
      coProductsAndScrap: [
        {
          stockItemId: 'item-scrap',
          stockItemName: 'Alloy Trim Scrap',
          componentType: 'SCRAP',
          godownId: 'gd-main',
          uomId: 'uom-kgs',
          uomSymbol: 'KGS',
          requiredQty: '2',
          unitRate: '225.00',
          amount: '450.00',
          costAllocationPct: '10',
        },
      ],
      additionalCostLines: [
        {
          ledgerId: 'ldg-wages',
          ledgerName: 'Factory Labour Wages',
          description: 'Shopfloor Labour',
          calculationBasis: 'FIXED_AMOUNT',
          rateOrAmount: '500.00',
          computedAmount: '500.00',
        },
      ],
      componentTotalCost: '4000.00',
      additionalCostTotal: '500.00',
      scrapDeductionTotal: '450.00',
      totalManufacturingCost: '4500.00',
      finishedTotalCost: '4050.00',
      effectiveUnitRate: '405.00',
    };
    previewReq.flush(previewResp);
    await previewPromise;
    fixture.detectChanges();

    // Primary finished good + Scrap row BOTH rendered in Destination pane!
    expect(grid.stockJournalDestRows()).toHaveLength(2);
    expect(grid.stockJournalDestRows()[1]).toMatchObject({
      stockItemId: 'item-scrap',
      componentType: 'SCRAP',
      amount: '450.00',
    });
    expect(fixture.nativeElement.querySelector('[data-testid="mfg-dest-role-1"]')?.textContent).toContain('SCRAP');
    expect(fixture.nativeElement.querySelector('[data-testid="mfg-effective-unit-cost"]')?.textContent).toContain('405.00');

    // Edit additional cost -> recomputes effective unit cost cleanly via ExactDecimal!
    grid.onMfgAdditionalCostChange(0, { rateOrAmount: '1000.00' });
    fixture.detectChanges();
    // 4000 + 1000 - 450 = 4550 / 10 = 455.00
    expect(grid.manufacturingCostSummary()?.effectiveUnitRate).toBe('455.00');

    const upsert = grid.buildUpsertRequest('POST');
    expect(upsert.persistedView).toBe('MANUFACTURING_JOURNAL');
    expect(upsert.bomId).toBe('bom-widget-v1');
    expect(upsert.manufacturingAdditionalCosts).toHaveLength(1);
    expect(upsert.manufacturingAdditionalCosts?.[0].amount).toBe('1000.00');
    expect(upsert.inventoryLines).toHaveLength(3); // 1 OUTWARD raw + 1 INWARD primary + 1 INWARD scrap!

    // Reload / Hydrate saved Manufacturing Journal -> preserves MANUFACTURING_JOURNAL mode, BOM & Additional Costs!
    const savedDetail: VoucherDetailDto = {
      id: 'vch-mfg-001',
      companyId: CID,
      voucherTypeId: 'vt-sj',
      voucherTypeName: 'Stock Journal',
      voucherCategory: 'STOCK_JOURNAL',
      voucherNumber: 'SJ/10',
      voucherDate: '2025-05-20',
      persistedView: 'MANUFACTURING_JOURNAL',
      postingNature: 'NORMAL',
      status: 'POSTED',
      currencyCode: 'INR',
      narration: 'Batch 10 units',
      totalDebit: '0.00',
      totalCredit: '0.00',
      versionNo: 1,
      lines: [],
      inventoryLines: upsert.inventoryLines,
      bomId: 'bom-widget-v1',
      manufacturingAdditionalCosts: upsert.manufacturingAdditionalCosts,
    };
    grid.bomManufacturingMode.set(false);
    grid.selectedBomId.set(null);
    grid.manufacturingAdditionalCosts.set([]);

    await grid.hydrateFromVoucherDetail(savedDetail, false);
    fixture.detectChanges();
    expect(grid.bomManufacturingMode()).toBe(true);
    expect(grid.selectedBomId()).toBe('bom-widget-v1');
    expect(grid.manufacturingAdditionalCosts()).toHaveLength(1);
    expect(grid.stockJournalDestRows()).toHaveLength(2);

    fixture.destroy();
    httpMock.verify();
  });

  // ---------------------------------------------------------------------------
  // GAP-W4-WEB-003: Dedicated Physical Stock (Ctrl+F7) Variance Canvas & Count 0 Support
  // ---------------------------------------------------------------------------
  it('GAP-W4-WEB-003: renders dedicated Physical Stock variance canvas, previews book vs physical count, and submits count "0" cleanly', async () => {
    const fixture = TestBed.createComponent(VoucherGridComponent);
    fixture.detectChanges();
    httpMock.match((r) => r.url.endsWith('/voucher-types')).forEach((r) => r.flush(W4_VOUCHER_TYPES));
    await flushTicks();
    httpMock.match((r) => r.url.endsWith('/vouchers/next-number')).forEach((r) => r.flush({ voucherNumber: '1' }));
    await flushTicks();

    const grid = fixture.componentInstance;
    grid.switchToCategory('PHYSICAL_STOCK');
    httpMock.match((r) => r.url.endsWith('/vouchers/next-number')).forEach((r) => r.flush({ voucherNumber: 'PS/001' }));
    await flushTicks();
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[data-testid="physical-stock-canvas"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="item-invoice-section"]')).toBeNull();

    // Select item -> triggers POST /vouchers/physical-stock-preview
    grid.onPhysicalStockItemSelected(0, { id: 'item-widget', label: 'Precision Sensor Widget' });
    const initPreviewReq = httpMock.expectOne(`/api/v1/companies/${CID}/vouchers/physical-stock-preview`);
    expect(initPreviewReq.request.method).toBe('POST');
    initPreviewReq.flush({
      asOfDate: '2025-05-20',
      lines: [
        {
          stockItemId: 'item-widget',
          stockItemName: 'Precision Sensor Widget',
          uomSymbol: 'NOS',
          godownId: 'gd-main',
          godownName: 'Main Location',
          batchName: 'Primary Batch',
          bookQtyBefore: '100',
          physicalCountedQty: '0',
          varianceQty: '-100',
          adjustmentDirection: 'OUTWARD',
          valuationRate: '100.00',
          varianceValue: '-10000.00',
        },
      ],
      totalVarianceQty: '-100',
      totalVarianceValue: '-10000.00',
    } satisfies PhysicalStockPreviewResponse);
    await flushTicks();
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[data-testid="phy-book-qty-0"]')?.textContent).toContain('100');
    expect(fixture.nativeElement.querySelector('[data-testid="phy-variance-qty-0"]')?.textContent).toContain('-100');
    expect(fixture.nativeElement.querySelector('[data-testid="phy-direction-0"]')?.textContent).toContain('OUTWARD');

    // Submit physical count "0" -> allowed without error and sends physicalCountedQty: "0" + OUTWARD!
    const zeroPayload = grid.buildUpsertRequest('POST');
    expect(zeroPayload.inventoryLines).toHaveLength(1);
    expect(zeroPayload.inventoryLines?.[0].physicalCountedQty).toBe('0');
    expect(zeroPayload.inventoryLines?.[0].bookQtyBefore).toBe('100');
    expect(zeroPayload.inventoryLines?.[0].varianceQty).toBe('-100');
    expect(zeroPayload.inventoryLines?.[0].movementDirection).toBe('OUTWARD');

    // Enter physical count 85 -> variance -15 (Shortage)
    grid.onPhysicalCountedQtyChange(0, '85');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="phy-variance-qty-0"]')?.textContent).toContain('-15');
    const partialPayload = grid.buildUpsertRequest('POST');
    expect(partialPayload.inventoryLines?.[0].physicalCountedQty).toBe('85');
    expect(partialPayload.inventoryLines?.[0].varianceQty).toBe('-15');

    fixture.destroy();
    httpMock.verify();
  });

  // ---------------------------------------------------------------------------
  // GAP-W4-WEB-004: All Gateway D -> I / D -> E Inventory Routes, app.routes & DayBook ?category=
  // ---------------------------------------------------------------------------
  it('GAP-W4-WEB-004: mounts all Wave 4 report routes, eliminates Gateway Master CRUD misrouting, and honors DayBook ?category= & StockSummary query params', async () => {
    const reportsBranch = APP_ROUTES.find((r) => r.path === 'reports');
    const reportPaths = (reportsBranch?.children ?? []).map((c) => c.path);
    expect(reportPaths).toContain('movement-analysis');
    expect(reportPaths).toContain('stock-category-summary');
    expect(reportPaths).toContain('bom-cost-estimation');
    expect(reportPaths).toContain('bills-pending');
    expect(reportPaths).toContain('inventory-registers');

    // Gateway D -> I and D -> E routes must all land on real reports (ZERO Master CRUD!)
    const displayItem = GATEWAY_MENU_ITEMS.find((i) => i.key === 'D');
    const invBooks = displayItem?.children?.find((c) => c.key === 'I');
    const invStmts = displayItem?.children?.find((c) => c.key === 'E');
    const allInvRoutes = [
      ...(invBooks?.children ?? []).map((c) => c.route ?? ''),
      ...(invStmts?.children ?? []).map((c) => c.route ?? ''),
    ];
    expect(allInvRoutes.some((r) => r.startsWith('/app/inventory/'))).toBe(false);
    expect(allInvRoutes).toContain('/app/reports/movement-analysis');
    expect(allInvRoutes).toContain('/app/reports/stock-category-summary');
    expect(allInvRoutes).toContain('/app/reports/bom-cost-estimation');
    expect(allInvRoutes).toContain('/app/reports/inventory-registers?type=STOCK_TRANSFERS');
    expect(allInvRoutes).toContain('/app/reports/inventory-registers?type=PHYSICAL_STOCK');
    expect(allInvRoutes).toContain('/app/reports/bills-pending?type=SALES_BILLS_TO_MAKE');
    expect(allInvRoutes).toContain('/app/reports/bills-pending?type=PURCHASE_BILLS_TO_RECEIVE');

    // DayBookComponent honors initialCategory / ?category=STOCK_JOURNAL
    const dbFixture = TestBed.createComponent(DayBookComponent);
    dbFixture.componentRef.setInput('initialCategory', 'STOCK_JOURNAL');
    dbFixture.detectChanges();
    httpMock.match((r) => r.url.endsWith('/voucher-types')).forEach((r) => r.flush(W4_VOUCHER_TYPES));
    const dbReq = httpMock.expectOne((r) => r.url.includes('/vouchers') && r.method === 'GET');
    expect(dbFixture.componentInstance.filterVoucherCategory()).toBe('STOCK_JOURNAL');
    dbReq.flush({ items: [], hasMore: false, nextCursor: null });
    dbFixture.destroy();

    // StockSummaryComponent honors ?kind=PURCHASE_ORDER on Open Orders
    const ordFixture = TestBed.createComponent(StockSummaryComponent);
    ordFixture.componentRef.setInput('initialTab', 'OPEN_ORDERS');
    ordFixture.componentRef.setInput('initialParams', { kind: 'PURCHASE_ORDER' });
    ordFixture.detectChanges();
    const poReq = httpMock.expectOne(
      (r) =>
        r.url === `/api/v1/companies/${CID}/orders/open` &&
        r.params.get('orderType') === 'PURCHASE_ORDER',
    );
    poReq.flush([]);
    expect(ordFixture.componentInstance.openOrderFilterKind()).toBe('PURCHASE_ORDER');
    ordFixture.destroy();

    // StockSummaryComponent opens Movement Analysis WITHOUT stockItemId (zero HTTP 400!)
    const mvFixture = TestBed.createComponent(StockSummaryComponent);
    mvFixture.componentRef.setInput('initialTab', 'MOVEMENT_ANALYSIS');
    mvFixture.detectChanges();
    const mvReq = httpMock.expectOne(
      (r) =>
        r.url === `/api/v1/companies/${CID}/reports/movement-analysis` &&
        !r.params.has('stockItemId') &&
        r.params.get('groupBy') === 'STOCK_GROUP',
    );
    mvReq.flush({
      stockItemId: null,
      stockItemName: 'All Items',
      uomSymbol: '',
      inwardQty: '20',
      inwardValue: '2000.00',
      outwardQty: '10',
      outwardValue: '1500.00',
      groupBy: 'STOCK_GROUP',
      groupedRows: [
        {
          groupKeyId: 'sg-elec',
          groupKeyName: 'Electronics',
          groupKind: 'STOCK_GROUP',
          inwardQty: '20',
          inwardEffectiveRate: '100.00',
          inwardValue: '2000.00',
          outwardQty: '10',
          outwardEffectiveRate: '150.00',
          outwardValue: '1500.00',
          voucherCount: 3,
        },
      ],
      movements: [],
    } satisfies MovementAnalysisReportDto);
    await flushTicks();
    mvFixture.detectChanges();
    expect(mvFixture.nativeElement.textContent).toContain('Electronics');
    mvFixture.destroy();

    httpMock.verify();
  });

  // ---------------------------------------------------------------------------
  // GAP-W4-WEB-005: Stock Summary Shortcuts, Profit/GP%, Comparative Columns, Hide/Restore & New Report Tabs
  // ---------------------------------------------------------------------------
  it('GAP-W4-WEB-005: wires F5 Item-wise, F7 Profit/GP%, Alt+C/N/D Comparative Columns, Space+Alt+R/U Hide/Restore ExactDecimal recalc, Alt+S, Alt+W, Ctrl+J, Batch buckets & new report tabs', async () => {
    const router = TestBed.inject(Router);
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    const fixture = TestBed.createComponent(StockSummaryComponent);
    fixture.detectChanges();
    const comp = fixture.componentInstance;

    const baseSummary: StockSummaryReportDto = {
      fromDate: '2025-04-01',
      toDate: '2026-03-31',
      valuationMethodOverride: null,
      groups: [
        {
          stockGroupId: 'sg-elec',
          stockGroupName: 'Electronics',
          openingValue: '10000.00',
          inwardValue: '5000.00',
          outwardValue: '8000.00',
          closingQty: '90',
          closingValue: '9000.00',
          consumptionValue: '6000.00',
          grossProfit: '2000.00',
          grossProfitPct: '25.00',
        },
      ],
      items: [
        {
          stockItemId: 'item-widget',
          stockItemName: 'Precision Sensor Widget',
          stockGroupId: 'sg-elec',
          stockGroupName: 'Electronics',
          uomSymbol: 'NOS',
          costingMethod: 'FIFO',
          openingQty: '50',
          openingRate: '100.00',
          openingValue: '5000.00',
          inwardQty: '20',
          inwardValue: '2000.00',
          outwardQty: '30',
          outwardValue: '5000.00',
          closingQty: '40',
          closingRate: '100.00',
          closingValue: '4000.00',
          consumptionValue: '3000.00',
          grossProfit: '2000.00',
          grossProfitPct: '40.00',
        },
        {
          stockItemId: 'item-steel',
          stockItemName: 'Raw Alloy Sheet',
          stockGroupId: 'sg-elec',
          stockGroupName: 'Electronics',
          uomSymbol: 'KGS',
          costingMethod: 'AVG_COST',
          openingQty: '50',
          openingRate: '100.00',
          openingValue: '5000.00',
          inwardQty: '30',
          inwardValue: '3000.00',
          outwardQty: '30',
          outwardValue: '3000.00',
          closingQty: '50',
          closingRate: '100.00',
          closingValue: '5000.00',
          consumptionValue: '3000.00',
          grossProfit: '0.00',
          grossProfitPct: '0.00',
        },
      ],
      totalOpeningValue: '10000.00',
      totalInwardValue: '5000.00',
      totalOutwardValue: '8000.00',
      totalClosingQty: '90',
      totalClosingValue: '9000.00',
      totalConsumptionValue: '6000.00',
      totalGrossProfit: '2000.00',
      totalGrossProfitPct: '25.00',
    };

    httpMock.expectOne((r) => r.url.endsWith('/reports/stock-summary')).flush(baseSummary);
    await flushTicks();
    fixture.detectChanges();

    // F7 Show Profit -> sends showProfit=true and renders COGS + Gross Profit + GP %
    shortcutRegistry.triggerCommand('report.toggleProfit');
    httpMock
      .expectOne(
        (r) => r.url.endsWith('/reports/stock-summary') && r.params.get('showProfit') === 'true',
      )
      .flush({ ...baseSummary, showProfit: true });
    await flushTicks();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="gp-val-item-widget"]')?.textContent).toContain('2,000.00');
    expect(fixture.nativeElement.querySelector('[data-testid="gp-pct-item-widget"]')?.textContent).toContain('40.00%');

    // F5 Item-wise flat toggle -> sends groupBy=ITEM
    shortcutRegistry.triggerCommand('report.toggleItemWise');
    httpMock
      .expectOne(
        (r) => r.url.endsWith('/reports/stock-summary') && r.params.get('groupBy') === 'ITEM',
      )
      .flush({ ...baseSummary, groupBy: 'ITEM' });
    await flushTicks();
    fixture.detectChanges();
    expect(comp.itemWiseMode()).toBe(true);

    // Space + Alt+R Hide focused item (`item-widget`) -> Grand Total recalculates cleanly to 5000.00 via ExactDecimal!
    shortcutRegistry.triggerCommand('register.toggleSelectRow');
    shortcutRegistry.triggerCommand('register.removeLine');
    fixture.detectChanges();
    expect(comp.computedGrandTotals().closingValue).toBe('5000.00');
    expect(comp.computedGrandTotals().closingQty).toBe('50');

    // Alt+U Restores hidden line -> back to 9000.00!
    shortcutRegistry.triggerCommand('register.restoreLine');
    fixture.detectChanges();
    expect(comp.computedGrandTotals().closingValue).toBe('9000.00');

    // Alt+C Comparative Column -> fetches live server column and Alt+D removes it!
    shortcutRegistry.triggerCommand('report.addColumn');
    fixture.detectChanges();
    expect(comp.addColumnModalOpen()).toBe(true);
    comp.draftColumnLabel = 'NRV Comparison';
    comp.draftColumnValuationMethod = 'LOWER_OF_COST_OR_NRV';
    const colPromise = comp.applyComparativeColumn();
    httpMock
      .expectOne(
        (r) =>
          r.url.endsWith('/reports/stock-summary') &&
          r.params.get('valuationMethodOverride') === 'LOWER_OF_COST_OR_NRV',
      )
      .flush({ ...baseSummary, totalClosingValue: '8400.00' });
    await colPromise;
    fixture.detectChanges();
    expect(comp.comparativeColumns()).toHaveLength(1);
    shortcutRegistry.triggerCommand('report.deleteColumn');
    expect(comp.comparativeColumns()).toHaveLength(0);

    // Alt+S jumps to Stock Query carrying focused stockItemId!
    comp.selectStockItemById('item-widget');
    shortcutRegistry.triggerCommand('voucher.stockQuery');
    expect(navStack.topFrame()?.route).toBe('/app/reports/stock-query');
    expect(navStack.topFrame()?.params['stockItemId']).toBe('item-widget');
    navStack.pop();

    // Ctrl+J jumps to Negative Stock Exceptions!
    shortcutRegistry.triggerCommand('report.exceptions');
    expect(navSpy).toHaveBeenCalledWith(['/app/reports/exceptions'], {
      queryParams: { type: 'NEGATIVE_STOCK' },
    });

    // Batch Ageing renders EXPIRED, EXPIRING_SOON, FRESH buckets
    comp.switchTab('BATCH_AGEING');
    httpMock
      .expectOne((r) => r.url.endsWith('/reports/batch-ageing'))
      .flush({
        asOfDate: '2026-03-31',
        expiryThresholdDays: 30,
        expiredCount: 1,
        expiringSoonCount: 1,
        freshCount: 1,
        noExpiryCount: 0,
        batches: [
          { stockItemId: 'item-widget', stockItemName: 'Precision Sensor Widget', godownName: 'Main Location', batchName: 'B-EXP', mfgDate: '2024-01-01', expiryDate: '2025-01-01', daysToExpiry: -90, isExpired: true, expiryStatus: 'EXPIRED', closingQty: '5', closingValue: '500.00' },
          { stockItemId: 'item-widget', stockItemName: 'Precision Sensor Widget', godownName: 'Main Location', batchName: 'B-SOON', mfgDate: '2025-04-01', expiryDate: '2026-04-15', daysToExpiry: 15, isExpired: false, expiryStatus: 'EXPIRING_SOON', closingQty: '10', closingValue: '1000.00' },
          { stockItemId: 'item-widget', stockItemName: 'Precision Sensor Widget', godownName: 'Main Location', batchName: 'B-FRESH', mfgDate: '2025-05-01', expiryDate: '2027-05-01', daysToExpiry: 396, isExpired: false, expiryStatus: 'FRESH', closingQty: '25', closingValue: '2500.00' },
        ],
      } satisfies BatchAgeingReportDto);
    await flushTicks();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="batch-expired-badge"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="batch-expiring-soon-badge"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="batch-fresh-badge"]')).not.toBeNull();

    // Bills Pending, Inventory Registers, Stock Category Summary & BOM Cost Estimation live endpoints
    comp.switchTab('BILLS_PENDING');
    httpMock
      .expectOne((r) => r.url.endsWith('/reports/bills-pending'))
      .flush({
        type: 'SALES_BILLS_TO_MAKE',
        side: 'SALES',
        asOfDate: '2026-03-31',
        rows: [
          { voucherId: 'vch-dn-1', voucherDate: '2025-05-10', voucherNumber: 'DN/01', trackingNo: 'TRK-01', orderRefNo: 'SO/01', partyName: 'Apollo Distributors', stockItemId: 'item-widget', stockItemName: 'Precision Sensor Widget', uomSymbol: 'NOS', deliveredQty: '10', billedQty: '4', rejectedQty: '1', pendingQty: '5', rate: '180.00', pendingValue: '900.00', category: 'GOODS_DELIVERED_BILLS_PENDING' },
        ],
        totalPendingQty: '5',
        totalPendingValue: '900.00',
      } satisfies BillsPendingReportDto);
    await flushTicks();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="bills-pending-total-val"]')?.textContent).toContain('900.00');

    comp.switchTab('INVENTORY_REGISTERS');
    httpMock
      .expectOne((r) => r.url.endsWith('/reports/inventory-registers'))
      .flush({
        registerType: 'STOCK_TRANSFERS',
        title: 'Stock Transfers Register',
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        voucherCount: 1,
        totalInwardQty: '10',
        totalInwardValue: '4050.00',
        totalOutwardQty: '20',
        totalOutwardValue: '4000.00',
        monthlySummary: [],
        vouchers: [
          { voucherId: 'vch-sj-1', voucherDate: '2025-05-20', voucherTypeName: 'Stock Journal', voucherCategory: 'STOCK_JOURNAL', persistedView: 'MANUFACTURING_JOURNAL', voucherNumber: 'SJ/10', stockItemName: 'Precision Sensor Widget', godownName: 'Main Location', inwardQty: '10', inwardValue: '4050.00', outwardQty: '20', outwardValue: '4000.00', status: 'POSTED' },
        ],
      } satisfies InventoryRegisterReportDto);
    await flushTicks();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('BOM Mfg');

    comp.switchTab('STOCK_CATEGORY_SUMMARY');
    httpMock
      .expectOne((r) => r.url.endsWith('/reports/stock-category-summary'))
      .flush({
        fromDate: '2025-04-01',
        toDate: '2026-03-31',
        categories: [
          { stockCategoryId: 'sc-sensors', stockCategoryName: 'Optical Sensors', depthLevel: 0, itemCount: 2, openingQty: '50', openingValue: '5000.00', inwardQty: '20', inwardValue: '2000.00', outwardQty: '30', outwardValue: '5000.00', closingQty: '40', closingValue: '4000.00' },
        ],
        items: [],
        totalOpeningValue: '5000.00',
        totalInwardValue: '2000.00',
        totalOutwardValue: '5000.00',
        totalClosingQty: '40',
        totalClosingValue: '4000.00',
      } satisfies StockCategorySummaryReportDto);
    await flushTicks();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="category-total-closing-val"]')?.textContent).toContain('4,000.00');

    comp.switchTab('BOM_COST_ESTIMATION');
    httpMock
      .expectOne((r) => r.url.endsWith('/reports/bom-cost-estimation'))
      .flush({
        asOfDate: '2026-03-31',
        estimations: [
          { bomId: 'bom-widget-v1', bomName: 'Widget Standard BOM', stockItemId: 'item-widget', stockItemName: 'Precision Sensor Widget', uomSymbol: 'NOS', unitOfManufacture: '1', estimatedQty: '10', componentTotalCost: '4000.00', additionalCostTotal: '500.00', scrapDeductionTotal: '450.00', effectiveTotalCost: '4050.00', effectiveUnitCost: '405.00', standardSellingPrice: '600.00', estimatedMarginAmount: '1950.00', estimatedMarginPct: '32.50', components: [], coProductsAndScrap: [], additionalCostLines: [] },
        ],
      } satisfies BomCostEstimationReportDto);
    await flushTicks();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="bom-unit-cost-bom-widget-v1"]')?.textContent).toContain('405.00');
    expect(fixture.nativeElement.querySelector('[data-testid="bom-margin-bom-widget-v1"]')?.textContent).toContain('32.50%');

    // Hierarchical Godown Summary keyboard nav
    comp.switchTab('GODOWN_SUMMARY');
    httpMock
      .expectOne((r) => r.url.endsWith('/reports/godown-summary'))
      .flush({
        asOfDate: '2026-03-31',
        rows: [],
        godowns: [
          {
            godownId: 'gd-main',
            godownName: 'Main Location',
            depthLevel: 0,
            allowStorageOfMaterials: true,
            openingQty: '50',
            openingValue: '5000.00',
            inwardQty: '20',
            inwardValue: '2000.00',
            outwardQty: '30',
            outwardValue: '3000.00',
            closingQty: '40',
            closingValue: '4000.00',
            children: [],
          },
        ],
        totalClosingValue: '4000.00',
      } satisfies GodownSummaryReportDto);
    await flushTicks();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="godown-tree-row-gd-main"]')).not.toBeNull();

    // Open Orders tab + Alt+W Order Pre-Close modal (`POST /orders/{id}/preclose` with If-Match)
    comp.switchTab('OPEN_ORDERS');
    httpMock
      .expectOne(
        (r) =>
          r.url === `/api/v1/companies/${CID}/orders/open` &&
          r.params.get('orderType') === 'SALES_ORDER',
      )
      .flush([
        {
          orderVoucherId: 'vch-so-9',
          orderAllocationId: 'alloc-so-9',
          orderNo: 'SO/009',
          orderDate: '2025-05-01',
          dueDate: '2025-05-10',
          orderType: 'SALES_ORDER',
          partyLedgerId: 'ldg-cust',
          partyLedgerName: 'Apollo Distributors',
          stockItemId: 'item-widget',
          stockItemName: 'Precision Sensor Widget',
          uomId: 'uom-nos',
          uomSymbol: 'NOS',
          orderedQty: '20',
          pendingQty: '12',
          status: 'OPEN',
          rate: '180.00',
          pendingValue: '2160.00',
          versionNo: 4,
        },
      ]);
    httpMock
      .expectOne(
        (r) =>
          r.url === `/api/v1/companies/${CID}/orders/open` &&
          r.params.get('orderType') === 'PURCHASE_ORDER',
      )
      .flush([]);
    await flushTicks();
    fixture.detectChanges();
    shortcutRegistry.triggerCommand('order.preclose');
    fixture.detectChanges();
    expect(comp.precloseModalOpen()).toBe(true);
    comp.precloseQtyDraft.set('12');
    comp.precloseReasonDraft.set('Short closed per buyer email');
    const precloseReqPromise = comp.submitPrecloseOrder();
    const precloseReportReq = httpMock.expectOne(
      `/api/v1/companies/${CID}/orders/alloc-so-9/preclose`,
    );
    expect(precloseReportReq.request.headers.get('If-Match')).toBe('"v4"');
    expect(precloseReportReq.request.body).toMatchObject({
      precloseQty: '12',
      reason: 'Short closed per buyer email',
      versionNo: 4,
    });
    precloseReportReq.flush({
      orderVoucherId: 'vch-so-9',
      orderAllocationId: 'alloc-so-9',
      orderNo: 'SO/009',
      orderDate: '2025-05-01',
      orderType: 'SALES_ORDER',
      partyLedgerId: 'ldg-cust',
      partyLedgerName: 'Apollo Distributors',
      stockItemId: 'item-widget',
      stockItemName: 'Precision Sensor Widget',
      uomId: 'uom-nos',
      uomSymbol: 'NOS',
      orderedQty: '20',
      pendingQty: '0',
      preclosedQty: '12',
      status: 'PRECLOSED',
      rate: '180.00',
      versionNo: 5,
    });
    await flushTicks();
    httpMock.match((r) => r.url === `/api/v1/companies/${CID}/orders/open`).forEach((r) => r.flush([]));
    await precloseReqPromise;
    fixture.detectChanges();
    expect(comp.precloseModalOpen()).toBe(false);

    fixture.destroy();
    httpMock.verify();
  });

  // ---------------------------------------------------------------------------
  // GAP-W4-WEB-006: Full 360° Stock Query & Contextual Alt+S
  // ---------------------------------------------------------------------------
  it('GAP-W4-WEB-006: renders complete 360° Stock Query payload, forwards focused stockItemId on Alt+S from VoucherGrid, pivots on Same-Category Alternative, and drills into Movement voucher', async () => {
    const router = TestBed.inject(Router);
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    // 1. VoucherGrid Alt+S pushes active row's stockItemId onto navStack
    const vchFixture = TestBed.createComponent(VoucherGridComponent);
    vchFixture.detectChanges();
    httpMock.match((r) => r.url.endsWith('/voucher-types')).forEach((r) => r.flush(W4_VOUCHER_TYPES));
    await flushTicks();
    httpMock.match((r) => r.url.endsWith('/vouchers/next-number')).forEach((r) => r.flush({ voucherNumber: '1' }));
    await flushTicks();
    const grid = vchFixture.componentInstance;
    grid.switchToCategory('SALES');
    httpMock.match((r) => r.url.endsWith('/vouchers/next-number')).forEach((r) => r.flush({ voucherNumber: 'INV/1' }));
    grid.onStockItemSelected(0, { id: 'item-widget', label: 'Precision Sensor Widget' });
    grid.setActiveGridCell('ITEM', 0);
    grid.openStockQueryOverlay();
    expect(navStack.topFrame()?.route).toBe('/app/reports/stock-query');
    expect(navStack.topFrame()?.params['stockItemId']).toBe('item-widget');
    vchFixture.destroy();

    // 2. AccountBooksAndExceptionsComponent Stock Query receives initialStockItemId and renders full 360° view
    const sqFixture = TestBed.createComponent(AccountBooksAndExceptionsComponent);
    sqFixture.componentRef.setInput('initialMode', 'STOCK_QUERY');
    sqFixture.componentRef.setInput('initialStockItemId', 'item-widget');
    sqFixture.detectChanges();
    await flushTicks();

    const sqReq = httpMock.expectOne(
      (r) =>
        r.url === `/api/v1/companies/${CID}/reports/stock-query` &&
        r.params.get('stockItemId') === 'item-widget',
    );
    sqReq.flush({
      stockItemId: 'item-widget',
      stockItemName: 'Precision Sensor Widget',
      aliasCode: 'PSW-1',
      partNo: 'PART-PSW-01',
      stockGroupName: 'Electronics',
      stockCategoryName: 'Optical Sensors',
      uomSymbol: 'NOS',
      costingMethod: 'FIFO',
      marketValuationMethod: 'STD_PRICE',
      nrvUnitPrice: '175.00',
      hsnSacCode: '85044090',
      gstRatePct: '18.00',
      standardCost: '100.00',
      standardSellingPrice: '180.00',
      openingQty: '50',
      openingValue: '5000.00',
      inwardQty: '20',
      inwardValue: '2000.00',
      outwardQty: '30',
      outwardValue: '5400.00',
      closingQty: '40',
      closingRate: '100.00',
      closingValue: '4000.00',
      pendingSalesOrderQty: '15',
      pendingPurchaseOrderQty: '25',
      availableToPromiseQty: '50',
      lastPurchase: {
        voucherId: 'vch-pur-10',
        voucherDate: '2025-05-02',
        voucherTypeName: 'Purchase',
        voucherNumber: 'PUR/10',
        partyName: 'Bharat Steel Works',
        quantity: '20',
        uomSymbol: 'NOS',
        rate: '100.00',
        amount: '2000.00',
      },
      lastSale: {
        voucherId: 'vch-sal-22',
        voucherDate: '2025-05-18',
        voucherTypeName: 'Sales',
        voucherNumber: 'INV/22',
        partyName: 'Apollo Distributors',
        quantity: '10',
        uomSymbol: 'NOS',
        rate: '180.00',
        amount: '1800.00',
      },
      pendingSalesOrders: [
        { orderVoucherId: 'vch-so-1', orderNo: 'SO/001', orderDate: '2025-05-01', dueDate: '2025-06-15', orderType: 'SALES_ORDER', partyName: 'Apollo Distributors', orderedQty: '20', pendingQty: '15', rate: '180.00', pendingValue: '2700.00', status: 'PARTIAL' },
      ],
      pendingPurchaseOrders: [
        { orderVoucherId: 'vch-po-1', orderNo: 'PO/001', orderDate: '2025-05-03', dueDate: '2025-06-10', orderType: 'PURCHASE_ORDER', partyName: 'Bharat Steel Works', orderedQty: '25', pendingQty: '25', rate: '95.00', pendingValue: '2375.00', status: 'OPEN' },
      ],
      sameCategoryAlternatives: [
        { stockItemId: 'item-steel', stockItemName: 'Raw Alloy Sheet', aliasCode: 'RAS', partNo: 'RAW-01', uomSymbol: 'KGS', closingQty: '50', closingRate: '200.00', closingValue: '10000.00', standardSellingPrice: '250.00' },
      ],
      batchBreakup: [
        { godownName: 'Main Location', batchName: 'BATCH-01', mfgDate: '2025-04-01', expiryDate: '2026-06-30', expired: false, closingQty: '40', closingRate: '100.00', closingValue: '4000.00' },
      ],
      movements: [
        { voucherId: 'vch-sal-22', voucherDate: '2025-05-18', voucherTypeName: 'Sales', voucherNumber: 'INV/22', particulars: 'Apollo Distributors', movementDirection: 'OUTWARD', quantity: '10', rate: '180.00', value: '1800.00' },
      ],
    });
    await flushTicks();
    sqFixture.detectChanges();

    const el = sqFixture.nativeElement as HTMLElement;
    expect(el.querySelector('[data-testid="sq-hsn-code"]')?.textContent).toContain('85044090');
    expect(el.querySelector('[data-testid="sq-gst-rate"]')?.textContent).toContain('18.00%');
    expect(el.querySelector('[data-testid="sq-std-cost"]')?.textContent).toContain('100.00');
    expect(el.querySelector('[data-testid="sq-std-price"]')?.textContent).toContain('180.00');
    expect(el.querySelector('[data-testid="sq-nrv-price"]')?.textContent).toContain('175.00');
    expect(el.querySelector('[data-testid="sq-atp-qty"]')?.textContent).toContain('50');
    expect(el.querySelector('[data-testid="sq-pending-sales-orders"]')?.textContent).toContain('SO/001');
    expect(el.querySelector('[data-testid="sq-pending-purchase-orders"]')?.textContent).toContain('PO/001');
    expect(el.querySelector('[data-testid="sq-alternatives-table"]')?.textContent).toContain('Raw Alloy Sheet');
    expect(el.querySelector('[data-testid="sq-movements-table"]')?.textContent).toContain('INV/22');

    // Enter on focused movement row opens voucher alteration!
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
    expect(navSpy).toHaveBeenCalledWith(['/app/vouchers', 'vch-sal-22']);

    // Clicking Same-Category Alternative pivots Stock Query to `item-steel`!
    const altRow = el.querySelector('[data-testid="sq-alt-row-item-steel"]') as HTMLElement;
    altRow.click();
    await flushTicks();
    const pivotReq = httpMock.expectOne(
      (r) =>
        r.url === `/api/v1/companies/${CID}/reports/stock-query` &&
        r.params.get('stockItemId') === 'item-steel',
    );
    pivotReq.flush({ stockItemId: 'item-steel', stockItemName: 'Raw Alloy Sheet', uomSymbol: 'KGS', costingMethod: 'AVG_COST', openingQty: '0', openingValue: '0', inwardQty: '0', inwardValue: '0', outwardQty: '0', outwardValue: '0', closingQty: '50', closingValue: '10000.00', lastPurchaseParty: '—', lastPurchaseRate: '0', lastSalesParty: '—', lastSalesRate: '0', godownBreakup: [] });
    await flushTicks();
    sqFixture.detectChanges();
    expect(sqFixture.componentInstance.selectedStockItemId()).toBe('item-steel');

    sqFixture.destroy();
    httpMock.verify();
  });

  // ---------------------------------------------------------------------------
  // GAP-W4-WEB-007: Filter Non-Storage Godowns (`allowStorageOfMaterials === false`)
  // ---------------------------------------------------------------------------
  it('GAP-W4-WEB-007: filters out non-storage parent godowns in GodownBatchPopover and VoucherGrid Manufacturing target godown selector', async () => {
    expect(inventoryStore.godowns()).toHaveLength(3);
    expect(inventoryStore.storageGodowns()).toHaveLength(2);
    expect(inventoryStore.storageGodowns().some((g) => g.id === 'gd-zone-parent')).toBe(false);
    expect(inventoryStore.excludedNonStorageGodownCount()).toBe(1);

    // 1. GodownBatchPopover excludes non-storage parent godown and displays exclusion caption
    const gbFixture = TestBed.createComponent(GodownBatchPopoverComponent);
    gbFixture.componentRef.setInput('isOpen', true);
    gbFixture.componentRef.setInput('companyId', CID);
    gbFixture.componentRef.setInput('stockItemId', 'item-widget');
    gbFixture.componentRef.setInput('stockItemName', 'Precision Sensor Widget');
    gbFixture.componentRef.setInput('movementDirection', 'INWARD');
    gbFixture.componentRef.setInput('targetActualQty', '5');
    gbFixture.componentRef.setInput('targetBilledQty', '5');
    gbFixture.detectChanges();

    expect(gbFixture.componentInstance.godownOptions().map((o) => o.id)).toEqual([
      'gd-main',
      'gd-depot',
    ]);
    expect(
      gbFixture.nativeElement.querySelector('[data-testid="godown-non-storage-caption"]')?.textContent,
    ).toContain('1 non-storage parent godown');
    gbFixture.destroy();

    // 2. VoucherGrid Manufacturing target godown dropdown also filters out non-storage godown
    const vchFixture = TestBed.createComponent(VoucherGridComponent);
    vchFixture.detectChanges();
    httpMock.match((r) => r.url.endsWith('/voucher-types')).forEach((r) => r.flush(W4_VOUCHER_TYPES));
    await flushTicks();
    httpMock.match((r) => r.url.endsWith('/vouchers/next-number')).forEach((r) => r.flush({ voucherNumber: '1' }));
    await flushTicks();
    const grid = vchFixture.componentInstance;
    grid.switchToCategory('STOCK_JOURNAL');
    httpMock.match((r) => r.url.endsWith('/vouchers/next-number')).forEach((r) => r.flush({ voucherNumber: 'SJ/1' }));
    grid.toggleStockJournalManufacturingMode();
    vchFixture.detectChanges();

    const mfgSelect = vchFixture.nativeElement.querySelector(
      '[data-testid="mfg-godown-select"]',
    ) as HTMLSelectElement;
    const optionValues = Array.from(mfgSelect.options).map((o) => o.value);
    expect(optionValues).toEqual(['gd-main', 'gd-depot']);
    expect(optionValues).not.toContain('gd-zone-parent');
    expect(
      vchFixture.nativeElement.querySelector('[data-testid="mfg-godown-excluded-note"]')?.textContent,
    ).toContain('1 non-storage');

    vchFixture.destroy();
    httpMock.verify();
  });

  // ---------------------------------------------------------------------------
  // DEFECT-W4-003: Stock Item nrvUnitPrice, AVG_COST_MONTHLY & NRV Market Valuation Round-Trip
  // ---------------------------------------------------------------------------
  it('DEFECT-W4-003: exposes AVG_COST_MONTHLY, LOWER_OF_COST_OR_NRV/MARK_TO_MARKET & nrvUnitPrice in StockItemWorkbench and preserves nrvUnitPrice on SecondaryMasterModal inline alter', async () => {
    const wbFixture = TestBed.createComponent(StockItemWorkbenchComponent);
    wbFixture.detectChanges();
    await flushTicks();
    wbFixture.detectChanges();

    const wbEl = wbFixture.nativeElement as HTMLElement;
    const costingSelect = wbEl.querySelector('[data-testid="si-costing-select"]') as HTMLSelectElement;
    const marketSelect = wbEl.querySelector('[data-testid="si-market-select"]') as HTMLSelectElement;
    const nrvInput = wbEl.querySelector('[data-testid="si-nrv-unit-price-input"]') as HTMLInputElement;

    expect(Array.from(costingSelect.options).map((o) => o.value)).toContain('AVG_COST_MONTHLY');
    const marketValues = Array.from(marketSelect.options).map((o) => o.value);
    expect(marketValues).toContain('LOWER_OF_COST_OR_NRV');
    expect(marketValues).toContain('MARK_TO_MARKET');
    expect(marketValues).toContain('STD_SELLING_PRICE');
    expect(marketValues).toContain('NONE');
    expect(nrvInput).not.toBeNull();

    // 1. Create Stock Item with AVG_COST_MONTHLY + LOWER_OF_COST_OR_NRV + nrvUnitPrice
    const wb = wbFixture.componentInstance;
    wb.name = 'Optical Grade Prism';
    wb.baseUomId.set('uom-nos');
    wb.costingMethod = 'AVG_COST_MONTHLY';
    wb.marketValuationMethod = 'LOWER_OF_COST_OR_NRV';
    wb.standardCost = '210.00';
    wb.standardSellingPrice = '260.00';
    wb.nrvUnitPrice = '175.50';

    const createPromise = wb.saveStockItem();
    const createReq = httpMock.expectOne(`/api/v1/companies/${CID}/stock-items`);
    expect(createReq.request.method).toBe('POST');
    expect(createReq.request.body).toMatchObject({
      name: 'Optical Grade Prism',
      costingMethod: 'AVG_COST_MONTHLY',
      marketValuationMethod: 'LOWER_OF_COST_OR_NRV',
      nrvUnitPrice: '175.50',
    });

    const createdItem: StockItemMaster = {
      id: 'item-prism',
      companyId: CID,
      name: 'Optical Grade Prism',
      aliasCode: null,
      partNo: 'PRISM-01',
      description: null,
      stockGroupId: 'sg-elec',
      stockGroupName: 'Electronics',
      stockCategoryId: null,
      stockCategoryName: null,
      baseUomId: 'uom-nos',
      baseUomSymbol: 'NOS',
      baseUomDecimals: 0,
      alternateUomId: null,
      alternateUomSymbol: null,
      conversionNumerator: null,
      conversionDenominator: null,
      maintainInBatches: false,
      trackDateOfMfg: false,
      useExpiryDates: false,
      costingMethod: 'AVG_COST_MONTHLY',
      marketValuationMethod: 'LOWER_OF_COST_OR_NRV',
      standardCost: '210.00',
      standardSellingPrice: '260.00',
      nrvUnitPrice: '175.50',
      openingQty: null,
      openingRate: null,
      openingValue: null,
      openingGodownId: null,
      openingBatchName: null,
      openingMfgDate: null,
      openingExpiryDate: null,
      gstApplicability: 'APPLICABLE',
      gstSupplyType: 'GOODS',
      hsnSacCode: '90019090',
      gstRatePct: '18',
      cessRatePct: null,
      cessPerUnit: null,
      isTobaccoMrpItem: false,
      mrpPerUnit: null,
      defaultSalesLedgerId: null,
      defaultPurchaseLedgerId: null,
      active: true,
      versionNo: 1,
    };
    createReq.flush(createdItem);
    await createPromise;

    // 2. Alter item via StockItemWorkbench -> hydrates nrvUnitPrice and NEVER wipes it to null!
    wb.selectForAlter(createdItem);
    expect(wb.costingMethod).toBe('AVG_COST_MONTHLY');
    expect(wb.marketValuationMethod).toBe('LOWER_OF_COST_OR_NRV');
    expect(wb.nrvUnitPrice).toBe('175.50');

    wb.name = 'Optical Grade Prism Mk II';
    const alterPromise = wb.saveStockItem();
    const alterReq = httpMock.expectOne(`/api/v1/companies/${CID}/stock-items/item-prism`);
    expect(alterReq.request.method).toBe('PUT');
    expect(alterReq.request.body).toMatchObject({
      name: 'Optical Grade Prism Mk II',
      costingMethod: 'AVG_COST_MONTHLY',
      marketValuationMethod: 'LOWER_OF_COST_OR_NRV',
      nrvUnitPrice: '175.50',
    });
    const alteredItem: StockItemMaster = {
      ...createdItem,
      name: 'Optical Grade Prism Mk II',
      versionNo: 2,
    };
    alterReq.flush(alteredItem);
    await alterPromise;
    wbFixture.destroy();

    // 3. Inline Ctrl+Enter Stock Item alter in SecondaryMasterModal preserves nrvUnitPrice, costingMethod & marketValuationMethod!
    const modalService = TestBed.inject(SecondaryMasterModalService);
    const modalFixture = TestBed.createComponent(SecondaryMasterModalComponent);
    modalFixture.detectChanges();

    const openModalPromise = modalService.openAlter('STOCK_ITEM', 'item-prism');
    modalFixture.detectChanges();
    await flushTicks();
    const inlineGetReq = httpMock.expectOne(
      (r) => r.url === `/api/v1/companies/${CID}/stock-items/item-prism` && r.method === 'GET',
    );
    inlineGetReq.flush(alteredItem);
    await flushTicks();
    modalFixture.detectChanges();

    const modalComp = modalFixture.componentInstance;
    modalComp.stockItemPartNo = 'PRISM-02';
    const inlineSavePromise = modalComp.saveActiveSecondaryMaster();
    const inlinePutReq = httpMock.expectOne(
      (r) => r.url === `/api/v1/companies/${CID}/stock-items/item-prism` && r.method === 'PUT',
    );
    expect(inlinePutReq.request.method).toBe('PUT');
    expect(inlinePutReq.request.body).toMatchObject({
      partNo: 'PRISM-02',
      costingMethod: 'AVG_COST_MONTHLY',
      marketValuationMethod: 'LOWER_OF_COST_OR_NRV',
      nrvUnitPrice: '175.50',
    });
    inlinePutReq.flush({ ...alteredItem, partNo: 'PRISM-02', versionNo: 3 });
    await inlineSavePromise;
    const savedModalResult = await openModalPromise;
    expect(savedModalResult?.id).toBe('item-prism');

    modalFixture.destroy();
    httpMock.verify();
  });

  // ---------------------------------------------------------------------------
  // DEFECT-W4-004: Live 422 MC-INV-ORDER-OVERFULFILLED Triggers Override Prompt & Resubmits
  // ---------------------------------------------------------------------------
  it('DEFECT-W4-004: surfaces overFulfillmentPromptVisible on live 422 MC-INV-ORDER-OVERFULFILLED (both McProblemError & HttpErrorResponse) and resubmits with allowOverFulfillment=true', async () => {
    const fixture = TestBed.createComponent(VoucherGridComponent);
    fixture.detectChanges();
    httpMock.match((r) => r.url.endsWith('/voucher-types')).forEach((r) => r.flush(W4_VOUCHER_TYPES));
    await flushTicks();
    httpMock.match((r) => r.url.endsWith('/vouchers/next-number')).forEach((r) => r.flush({ voucherNumber: '1' }));
    await flushTicks();

    const grid = fixture.componentInstance;
    grid.switchToCategory('SALES');
    httpMock.match((r) => r.url.endsWith('/vouchers/next-number')).forEach((r) => r.flush({ voucherNumber: 'INV/90' }));
    await flushTicks();

    grid.onPartyLedgerSelected({ id: 'ldg-cust', label: 'Apollo Distributors' });
    grid.onAccountingLedgerSelected({ id: 'ldg-sales', label: 'Local Sales' });
    grid.onStockItemSelected(0, { id: 'item-widget', label: 'Precision Sensor Widget' });
    grid.onItemHookQtyOrRateChange(0, '25', '180.00', '0');
    grid.onItemSupplyChainMetaChange(0, { orderRefNo: 'SO/001' });
    fixture.detectChanges();

    // 1. Live McProblemError matching problemDetailsInterceptor output for server MC-INV-ORDER-OVERFULFILLED
    const voucherService = TestBed.inject(VoucherService);
    const problemSpy = vi.spyOn(voucherService, 'createVoucher').mockRejectedValueOnce(
      new McProblemError({
        type: 'https://moneycraft.local/errors/MC-INV-ORDER-OVERFULFILLED',
        title: 'Order Quantity Over-Fulfilled',
        status: 422,
        code: 'MC-INV-ORDER-OVERFULFILLED',
        detail: "Fulfillment exceeds remaining open order quantity (10) on order reference 'SO/001'.",
      }),
    );

    const firstResult = await grid.submitVoucher('POST');
    fixture.detectChanges();
    expect(firstResult).toBe(false);
    expect(grid.overFulfillmentPromptVisible()).toBe(true);
    expect(
      fixture.nativeElement.querySelector('[data-testid="over-fulfillment-override-checkbox"]'),
    ).not.toBeNull();
    problemSpy.mockRestore();

    // 2. Also verify raw HttpErrorResponse 422 carrying body.code === 'MC-INV-ORDER-OVERFULFILLED'
    grid.overFulfillmentPromptVisible.set(false);
    const secondPromise = grid.submitVoucher('POST');
    const secondReq = httpMock.expectOne(`/api/v1/companies/${CID}/vouchers`);
    expect(secondReq.request.method).toBe('POST');
    expect(secondReq.request.body.inventoryLines?.[0].allowOverFulfillment).toBeUndefined();
    secondReq.flush(
      {
        type: 'https://moneycraft.local/errors/MC-INV-ORDER-OVERFULFILLED',
        title: 'Order Quantity Over-Fulfilled',
        status: 422,
        code: 'MC-INV-ORDER-OVERFULFILLED',
        detail: "Fulfillment exceeds remaining open order quantity (10) on order reference 'SO/001'.",
      },
      { status: 422, statusText: 'Unprocessable Entity' },
    );
    const secondResult = await secondPromise;
    fixture.detectChanges();
    expect(secondResult).toBe(false);
    expect(grid.overFulfillmentPromptVisible()).toBe(true);

    // 3. Check override checkbox -> resubmit sends allowOverFulfillment: true and posts cleanly!
    grid.allowOverFulfillmentOverride.set(true);
    const overridePromise = grid.submitVoucher('POST');
    const overrideReq = httpMock.expectOne(`/api/v1/companies/${CID}/vouchers`);
    expect(overrideReq.request.method).toBe('POST');
    expect(overrideReq.request.body.inventoryLines?.[0].allowOverFulfillment).toBe(true);
    overrideReq.flush({
      id: 'vch-inv-90',
      companyId: CID,
      voucherTypeId: 'vt-sales',
      voucherTypeName: 'Sales',
      voucherCategory: 'SALES',
      voucherNumber: 'INV/90',
      voucherDate: '2025-05-20',
      persistedView: 'ITEM_INVOICE',
      postingNature: 'NORMAL',
      status: 'POSTED',
      currencyCode: 'INR',
      narration: '',
      totalDebit: '4500.00',
      totalCredit: '4500.00',
      versionNo: 1,
      lines: [],
    } satisfies VoucherDetailDto);
    await flushTicks();
    httpMock.match((r) => r.url.endsWith('/vouchers/next-number')).forEach((r) => r.flush({ voucherNumber: 'INV/91' }));
    const overrideResult = await overridePromise;
    expect(overrideResult).toBe(true);

    fixture.destroy();
    httpMock.verify();
  });
});
