import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter, Router } from '@angular/router';
import { BehaviorSubject } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { APP_ROUTES } from './app.routes';
import { etagInterceptor } from './core/http/etag.interceptor';
import { idempotencyInterceptor } from './core/http/idempotency.interceptor';
import { problemDetailsInterceptor } from './core/http/problem-details.interceptor';
import { ShortcutCommandRegistry } from './core/keyboard/shortcut-command.registry';
import { computeGstinMod36CheckChar } from './core/validation/gstin-validator';
import { GodownWorkbenchComponent } from './features/inventory/godown-workbench.component';
import {
  BomMaster,
  GodownMaster,
  PriceListMaster,
  StockCategoryMaster,
  StockGroupMaster,
  StockItemMaster,
  UomMaster,
} from './features/inventory/inventory.models';
import { InventoryStore } from './features/inventory/inventory.store';
import { PriceListWorkbenchComponent } from './features/inventory/price-list-workbench.component';
import { StockGroupWorkbenchComponent } from './features/inventory/stock-group-workbench.component';
import { StockItemWorkbenchComponent } from './features/inventory/stock-item-workbench.component';
import { UomWorkbenchComponent } from './features/inventory/uom-workbench.component';
import { ChartOfAccountsStore } from './features/masters/chart-of-accounts.store';
import {
  COA_MASTER_VIEW_OPTIONS,
  CoaExplorerComponent,
} from './features/masters/coa-explorer.component';
import { CostCentreWorkbenchComponent } from './features/masters/cost-centre-workbench.component';
import { CurrencyWorkbenchComponent } from './features/masters/currency-workbench.component';
import { LedgerWorkbenchComponent } from './features/masters/ledger-workbench.component';
import {
  AccountGroup,
  CostCategory,
  CostCentre,
  CurrencyMaster,
  ForexRate,
  Ledger,
  NumberSeriesMaster,
  VoucherTypeMaster,
} from './features/masters/masters.models';
import { MastersHubComponent } from './features/masters/masters-hub.component';
import { SecondaryMasterModalComponent } from './features/masters/secondary-master-modal.component';
import { SecondaryMasterModalService } from './features/masters/secondary-master-modal.service';
import { VoucherTypeWorkbenchComponent } from './features/masters/voucher-type-workbench.component';
import { EditLogModalService } from './features/statutory/edit-log-modal.service';
import { GstRegistrationWorkbenchComponent } from './features/statutory/gst-registration-workbench.component';
import { GstRegistrationMaster, TdsNatureDto } from './features/statutory/statutory.models';
import { StatutoryService } from './features/statutory/statutory.service';
import { Tds26qWorkbenchComponent } from './features/statutory/tds-26q-workbench.component';
import { TdsNatureWorkbenchComponent } from './features/statutory/tds-nature-workbench.component';
import { VoucherGridComponent } from './features/vouchers/voucher-grid.component';
import {
  TypeaheadOption,
  TypeaheadSelectComponent,
} from './shared/components/typeahead-select/typeahead-select.component';
import { GATEWAY_MENU_ITEMS, GatewayComponent } from './shell/gateway.component';
import { CompanyContextStore, CompanySummary } from './state/company-context.store';

const TEST_COMPANY_ID = 'comp-w2-01';

const TEST_COMPANY: CompanySummary = {
  id: TEST_COMPANY_ID,
  code: 'MCW201',
  legalName: 'MoneyCraft Wave2 Enterprises Pvt Ltd',
  mailingName: 'MoneyCraft Wave2',
  stateCode: '33',
  pinCode: '600001',
  countryCode: 'IN',
  financialYearFrom: '2025-04-01',
  booksBeginningFrom: '2025-04-01',
  baseCurrencyCode: 'INR',
  currencySymbol: '₹',
  currencyScale: 2,
  lastEntryDate: '2025-05-20',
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
    mcaEditLogEnforced: true,
  },
};

function makeGroup(
  overrides: Partial<AccountGroup> & Pick<AccountGroup, 'id' | 'name' | 'nature'>,
): AccountGroup {
  return {
    companyId: TEST_COMPANY_ID,
    aliasCode: null,
    parentGroupId: null,
    affectsGrossProfit: false,
    behavesLikeSubledger: false,
    netDebitCreditForReporting: false,
    usedForCalculation: false,
    methodToAllocatePurchase: 'NOT_APPLICABLE',
    scheduleIiiLineCode: null,
    defaultGstRatePct: null,
    defaultHsnSacCode: null,
    depthLevel: 0,
    isSystemGroup: true,
    sortOrder: 10,
    versionNo: 1,
    ...overrides,
  };
}

function makeLedger(
  overrides: Partial<Ledger> & Pick<Ledger, 'id' | 'name' | 'groupId'>,
): Ledger {
  return {
    companyId: TEST_COMPANY_ID,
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
    lowerTdsApplicable: false,
    lowerTdsCertificateNo: null,
    lowerTdsRatePct: null,
    lowerTdsValidFrom: null,
    lowerTdsValidTo: null,
    bankAccountHolder: null,
    bankAccountMasked: null,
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

const SEED_GROUPS: readonly AccountGroup[] = [
  makeGroup({ id: 'grp-ca', name: 'Current Assets', nature: 'ASSETS', sortOrder: 1 }),
  makeGroup({
    id: 'grp-debtors',
    name: 'Sundry Debtors',
    nature: 'ASSETS',
    parentGroupId: 'grp-ca',
    depthLevel: 1,
    behavesLikeSubledger: true,
    sortOrder: 2,
  }),
  makeGroup({
    id: 'grp-bank',
    name: 'Bank Accounts',
    nature: 'ASSETS',
    parentGroupId: 'grp-ca',
    depthLevel: 1,
    sortOrder: 3,
  }),
  makeGroup({
    id: 'grp-cash',
    name: 'Cash-in-Hand',
    nature: 'ASSETS',
    parentGroupId: 'grp-ca',
    depthLevel: 1,
    sortOrder: 4,
  }),
  makeGroup({
    id: 'grp-sales',
    name: 'Sales Accounts',
    nature: 'INCOME',
    affectsGrossProfit: true,
    sortOrder: 5,
  }),
  makeGroup({
    id: 'grp-indirect-exp',
    name: 'Indirect Expenses',
    nature: 'EXPENSES',
    sortOrder: 6,
  }),
  makeGroup({
    id: 'grp-custom-zone',
    name: 'South Zone Dealers',
    nature: 'ASSETS',
    parentGroupId: 'grp-debtors',
    depthLevel: 2,
    isSystemGroup: false,
    sortOrder: 7,
  }),
];

const SEED_LEDGERS: readonly Ledger[] = [
  makeLedger({
    id: 'led-cash',
    name: 'Cash',
    groupId: 'grp-cash',
    groupName: 'Cash-in-Hand',
    isSystemLedger: true,
  }),
  makeLedger({
    id: 'led-hdfc',
    name: 'HDFC Bank Current A/c',
    groupId: 'grp-bank',
    groupName: 'Bank Accounts',
    bankAccountHolder: 'MoneyCraft Wave2 Enterprises',
    bankAccountMasked: '****9876',
    bankIfscCode: 'HDFC0000240',
    bankName: 'HDFC Bank',
    bankBranch: 'Anna Salai Branch',
    upiId: 'moneycraft@hdfcbank',
    bankDetails: {
      accountHolder: 'MoneyCraft Wave2 Enterprises',
      accountNumber: '****9876',
      ifscCode: 'HDFC0000240',
      bankName: 'HDFC Bank',
      branch: 'Anna Salai Branch',
      upiId: 'moneycraft@hdfcbank',
    },
  }),
  makeLedger({
    id: 'led-alpha',
    name: 'Alpha Traders',
    groupId: 'grp-debtors',
    groupName: 'Sundry Debtors',
    maintainBalancesBillByBill: true,
    partyRegistrationType: 'REGULAR',
    gstin: '33AAACA1234C1ZV',
    stateCode: '33',
    stateName: 'Tamil Nadu',
  }),
  makeLedger({
    id: 'led-sales',
    name: 'Domestic Sales A/c',
    groupId: 'grp-sales',
    groupName: 'Sales Accounts',
    openingSide: 'CR',
    gstApplicability: 'APPLICABLE',
    gstSupplyType: 'GOODS',
    gstRatePct: '18',
  }),
  makeLedger({
    id: 'led-rent',
    name: 'Office Rent Expense',
    groupId: 'grp-indirect-exp',
    groupName: 'Indirect Expenses',
    tdsApplicable: true,
    tdsNatureCode: '194I',
  }),
];

const SEED_VOUCHER_TYPES: readonly VoucherTypeMaster[] = [
  {
    id: 'vt-sales-sys',
    companyId: TEST_COMPANY_ID,
    name: 'Sales',
    abbreviation: 'Sales',
    baseCategory: 'SALES',
    parentVoucherTypeId: null,
    postsAccountingEntries: true,
    movesInventory: true,
    defaultEntryMode: 'ITEM_INVOICE',
    numberingMethod: 'AUTOMATIC_RETAIN_NUMBERS',
    preventDuplicateNumbers: true,
    useEffectiveDates: false,
    allowZeroValuedTransactions: false,
    makeOptionalByDefault: false,
    allowNarrationPerLedger: false,
    printAfterSave: false,
    isManufacturingJournal: false,
    approvalPolicy: 'SINGLE_STEP',
    shortcutKey: 'F8',
    isSystemVoucherType: true,
    active: true,
    versionNo: 1,
  },
  {
    id: 'vt-tax-inv-custom',
    companyId: TEST_COMPANY_ID,
    name: 'Export Tax Invoice',
    abbreviation: 'ExpInv',
    baseCategory: 'SALES',
    parentVoucherTypeId: 'vt-sales-sys',
    postsAccountingEntries: true,
    movesInventory: true,
    defaultEntryMode: 'ITEM_INVOICE',
    numberingMethod: 'AUTOMATIC_MANUAL_OVERRIDE',
    preventDuplicateNumbers: true,
    useEffectiveDates: true,
    allowZeroValuedTransactions: false,
    makeOptionalByDefault: false,
    allowNarrationPerLedger: true,
    printAfterSave: true,
    isManufacturingJournal: false,
    approvalPolicy: 'SINGLE_STEP',
    shortcutKey: null,
    isSystemVoucherType: false,
    active: true,
    versionNo: 2,
  },
];

const SEED_CURRENCIES: readonly CurrencyMaster[] = [
  {
    id: 'cur-inr',
    companyId: TEST_COMPANY_ID,
    isoCode: 'INR',
    symbol: '₹',
    formalName: 'Indian Rupee',
    decimalPlaces: 2,
    decimalSymbol: 'Paise',
    showAmountInMillions: false,
    suffixSymbolToAmount: false,
    addSpaceBetweenAmountAndSymbol: true,
    isBaseCurrency: true,
    versionNo: 1,
  },
  {
    id: 'cur-usd',
    companyId: TEST_COMPANY_ID,
    isoCode: 'USD',
    symbol: '$',
    formalName: 'US Dollar',
    decimalPlaces: 2,
    decimalSymbol: 'Cents',
    showAmountInMillions: true,
    suffixSymbolToAmount: false,
    addSpaceBetweenAmountAndSymbol: true,
    isBaseCurrency: false,
    versionNo: 1,
  },
];

const SEED_COST_CATEGORIES: readonly CostCategory[] = [
  {
    id: 'ccat-primary',
    companyId: TEST_COMPANY_ID,
    name: 'Primary Cost Category',
    allocateRevenueItems: true,
    allocateNonRevenueItems: false,
    isPrimaryCategory: true,
    versionNo: 1,
  },
  {
    id: 'ccat-branch',
    companyId: TEST_COMPANY_ID,
    name: 'Branch Division',
    allocateRevenueItems: true,
    allocateNonRevenueItems: true,
    isPrimaryCategory: false,
    versionNo: 1,
  },
];

const SEED_COST_CENTRES: readonly CostCentre[] = [
  {
    id: 'cc-sales-dept',
    companyId: TEST_COMPANY_ID,
    costCategoryId: 'ccat-primary',
    categoryId: 'ccat-primary',
    costCategoryName: 'Primary Cost Category',
    categoryName: 'Primary Cost Category',
    name: 'Sales Department',
    aliasCode: 'SLS',
    parentCostCentreId: null,
    depthLevel: 0,
    active: true,
    versionNo: 1,
  },
  {
    id: 'cc-chennai-br',
    companyId: TEST_COMPANY_ID,
    costCategoryId: 'ccat-branch',
    categoryId: 'ccat-branch',
    costCategoryName: 'Branch Division',
    categoryName: 'Branch Division',
    name: 'Chennai Branch',
    aliasCode: 'CHN',
    parentCostCentreId: null,
    depthLevel: 0,
    active: true,
    versionNo: 1,
  },
  {
    id: 'cc-madurai-br',
    companyId: TEST_COMPANY_ID,
    costCategoryId: 'ccat-branch',
    categoryId: 'ccat-branch',
    costCategoryName: 'Branch Division',
    categoryName: 'Branch Division',
    name: 'Madurai Branch',
    aliasCode: 'MDU',
    parentCostCentreId: 'cc-chennai-br',
    depthLevel: 1,
    active: true,
    versionNo: 1,
  },
];

const SEED_UOMS: readonly UomMaster[] = [
  {
    id: 'uom-nos',
    companyId: TEST_COMPANY_ID,
    uomType: 'SIMPLE',
    symbol: 'NOS',
    formalName: 'Numbers',
    gstUqcCode: 'NOS',
    decimalPlaces: 0,
    firstUomId: null,
    conversionFactor: null,
    secondUomId: null,
    versionNo: 1,
  },
  {
    id: 'uom-box',
    companyId: TEST_COMPANY_ID,
    uomType: 'SIMPLE',
    symbol: 'BOX',
    formalName: 'Boxes',
    gstUqcCode: 'BOX',
    decimalPlaces: 0,
    firstUomId: null,
    conversionFactor: null,
    secondUomId: null,
    versionNo: 1,
  },
];

const SEED_GODOWNS: readonly GodownMaster[] = [
  {
    id: 'gd-main',
    companyId: TEST_COMPANY_ID,
    name: 'Main Location',
    aliasCode: 'MAIN',
    parentGodownId: null,
    address: 'Chennai Central',
    allowStorageOfMaterials: true,
    ourStockWithThirdParty: false,
    thirdPartyStockWithUs: false,
    isSystemGodown: true,
    versionNo: 1,
  },
  {
    id: 'gd-east',
    companyId: TEST_COMPANY_ID,
    name: 'East Warehouse',
    aliasCode: 'EAST',
    parentGodownId: 'gd-main',
    address: 'Ambattur Hub',
    allowStorageOfMaterials: true,
    ourStockWithThirdParty: false,
    thirdPartyStockWithUs: false,
    isSystemGodown: false,
    versionNo: 1,
  },
];

const SEED_STOCK_GROUPS: readonly StockGroupMaster[] = [
  {
    id: 'sg-elec',
    companyId: TEST_COMPANY_ID,
    name: 'Electronics',
    aliasCode: 'ELEC',
    parentStockGroupId: null,
    shouldQuantitiesOfItemsBeAdded: true,
    hsnSacCode: '85044090',
    gstRatePct: '18',
    cessRatePct: null,
    versionNo: 1,
  },
];

const SEED_STOCK_CATEGORIES: readonly StockCategoryMaster[] = [
  {
    id: 'sc-prem',
    companyId: TEST_COMPANY_ID,
    name: 'Premium Grade',
    aliasCode: 'PREM',
    parentStockCategoryId: null,
    versionNo: 1,
  },
];

const SEED_STOCK_ITEMS: readonly StockItemMaster[] = [
  {
    id: 'item-ups',
    companyId: TEST_COMPANY_ID,
    name: 'Online UPS 3kVA',
    aliasCode: 'UPS-3K',
    partNo: 'MC-UPS-3000',
    description: 'Industrial double-conversion UPS',
    stockGroupId: 'sg-elec',
    stockGroupName: 'Electronics',
    stockCategoryId: 'sc-prem',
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
    costingMethod: 'AVG_COST',
    marketValuationMethod: 'AVG_PRICE',
    standardCost: '15000.00',
    standardSellingPrice: '22000.00',
    openingQty: '5',
    openingRate: '15000.00',
    openingValue: '75000.00',
    openingGodownId: 'gd-main',
    openingBatchName: null,
    openingMfgDate: null,
    openingExpiryDate: null,
    gstApplicability: 'APPLICABLE',
    gstSupplyType: 'GOODS',
    hsnSacCode: '85044090',
    gstRatePct: '18',
    cessRatePct: null,
    cessPerUnit: null,
    isTobaccoMrpItem: false,
    mrpPerUnit: null,
    defaultSalesLedgerId: 'led-sales',
    defaultPurchaseLedgerId: null,
    versionNo: 1,
  },
];

const SEED_BOMS: readonly BomMaster[] = [
  {
    id: 'bom-ups-01',
    companyId: TEST_COMPANY_ID,
    stockItemId: 'item-ups',
    stockItemName: 'Online UPS 3kVA',
    bomName: 'UPS 3kVA Standard BOM',
    unitOfManufacture: '1',
    components: [
      {
        stockItemId: 'item-ups',
        stockItemName: 'Online UPS 3kVA',
        componentType: 'COMPONENT',
        godownId: 'gd-main',
        quantity: '1',
        uomId: 'uom-nos',
      },
    ],
    additionalCostRules: [],
    versionNo: 1,
  },
];

const SEED_PRICE_LISTS: readonly PriceListMaster[] = [
  {
    id: 'pl-wholesale',
    companyId: TEST_COMPANY_ID,
    priceLevelName: 'Wholesale',
    applicableFrom: '2025-04-01',
    tiers: [
      {
        stockItemId: 'item-ups',
        stockItemName: 'Online UPS 3kVA',
        fromQty: '1',
        lessThanQty: '10',
        rate: '20000.00',
        discountPct: '2.50',
      },
    ],
    versionNo: 1,
  },
];

const SEED_TDS_NATURES: readonly TdsNatureDto[] = [
  {
    id: 'tds-194j',
    sectionCode: '194J',
    paymentCode: '94J',
    name: 'Fees for Professional Services',
    description: 'Professional & Technical Fees',
    rateIndividualHufPct: '10.00',
    rateOtherDeducteePct: '10.00',
    noPanHigherRatePct: '20.00',
    singleBillThreshold: '0.00',
    annualAggregateThreshold: '30000.00',
    isTcs: false,
    effectiveFrom: '2025-04-01',
    active: true,
    versionNo: 1,
  },
  {
    id: 'tds-194r',
    sectionCode: '194R',
    paymentCode: '94R',
    name: 'Business Perquisites & Benefits',
    description: 'Custom Wave 2 TDS Section 194R',
    rateIndividualHufPct: '10.00',
    rateOtherDeducteePct: '10.00',
    noPanHigherRatePct: '20.00',
    singleBillThreshold: '0.00',
    annualAggregateThreshold: '20000.00',
    isTcs: false,
    effectiveFrom: '2025-04-01',
    active: true,
    versionNo: 1,
  },
];

const SEED_GST_REGISTRATIONS: readonly GstRegistrationMaster[] = [
  {
    id: 'gst-tn-primary',
    companyId: TEST_COMPANY_ID,
    registrationName: 'Tamil Nadu HQ',
    stateCode: '33',
    stateName: 'Tamil Nadu',
    gstin: '33AABCM1234F1Z4',
    registrationType: 'REGULAR',
    gstr1Periodicity: 'MONTHLY',
    effectiveFrom: '2025-04-01',
    effectiveTo: null,
    lutBondNumber: null,
    lutValidFrom: null,
    lutValidTo: null,
    eInvoiceApplicable: true,
    eInvoiceEffectiveFrom: '2025-04-01',
    eWayBillApplicable: true,
    eWayBillThreshold: '50000.00',
    defaultHsnSacCode: '85044090',
    defaultGstRatePct: '18.00',
    isPrimary: true,
    active: true,
    versionNo: 1,
  },
  {
    id: 'gst-ka-branch',
    companyId: TEST_COMPANY_ID,
    registrationName: 'Karnataka Branch',
    stateCode: '29',
    stateName: 'Karnataka',
    gstin: '29AABCM1234F1Z2',
    registrationType: 'REGULAR',
    gstr1Periodicity: 'MONTHLY',
    effectiveFrom: '2025-04-01',
    effectiveTo: null,
    lutBondNumber: null,
    lutValidFrom: null,
    lutValidTo: null,
    eInvoiceApplicable: true,
    eInvoiceEffectiveFrom: null,
    eWayBillApplicable: true,
    eWayBillThreshold: '50000.00',
    defaultHsnSacCode: null,
    defaultGstRatePct: null,
    isPrimary: false,
    active: true,
    versionNo: 1,
  },
];

async function flushTicks(): Promise<void> {
  await Promise.resolve();
  await Promise.resolve();
  await Promise.resolve();
  await Promise.resolve();
}

@Component({
  standalone: true,
  imports: [TypeaheadSelectComponent],
  template: `
    <mc-typeahead-select
      inputId="test-ta"
      listTitle="List of Ledgers"
      [options]="options()"
      [selectedId]="selectedId()"
      [allowInlineCreate]="true"
      (optionSelected)="lastSelected.set($event)"
      (alterRequested)="lastAltered.set($event)"
      (createRequested)="lastCreated.set($event)"
    />
  `,
})
class TypeaheadHostComponent {
  readonly options = signal<readonly TypeaheadOption[]>([
    { id: 'led-cash', label: 'Cash' },
    { id: 'led-alpha', label: 'Alpha Traders' },
  ]);
  readonly selectedId = signal<string | null>('led-alpha');
  readonly lastSelected = signal<TypeaheadOption | null>(null);
  readonly lastAltered = signal<TypeaheadOption | null>(null);
  readonly lastCreated = signal<string | null>(null);
}

describe('Wave 2 Masters Parity Suite (GAP-W2-WEB-001 through GAP-W2-WEB-009)', () => {
  let httpMock: HttpTestingController;
  let companyContext: CompanyContextStore;
  let coaStore: ChartOfAccountsStore;
  let inventoryStore: InventoryStore;
  let shortcutRegistry: ShortcutCommandRegistry;
  let editLogModal: EditLogModalService;
  let secondaryModal: SecondaryMasterModalService;
  let statutoryService: StatutoryService;
  let queryParamSubject: BehaviorSubject<ReturnType<typeof convertToParamMap>>;

  async function seedSecondaryCoaMasters(): Promise<void> {
    const pVt = coaStore.loadVoucherTypes(TEST_COMPANY_ID);
    const pCur = coaStore.loadCurrencies(TEST_COMPANY_ID);
    const pCost = coaStore.loadCostCentresAndCategories(TEST_COMPANY_ID);
    httpMock
      .match((r) => r.url.endsWith('/voucher-types'))
      .forEach((r) => r.flush(SEED_VOUCHER_TYPES));
    httpMock
      .match((r) => r.url.endsWith('/currencies'))
      .forEach((r) => r.flush(SEED_CURRENCIES));
    httpMock
      .match((r) => r.url.endsWith('/cost-categories'))
      .forEach((r) => r.flush(SEED_COST_CATEGORIES));
    httpMock
      .match((r) => r.url.endsWith('/cost-centres'))
      .forEach((r) => r.flush(SEED_COST_CENTRES));
    await Promise.all([pVt, pCur, pCost]);
  }

  function setupTestBed(initialQueryParams: Record<string, string> = {}): void {
    queryParamSubject = new BehaviorSubject(convertToParamMap(initialQueryParams));
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideRouter(APP_ROUTES),
        {
          provide: ActivatedRoute,
          useValue: {
            get snapshot() {
              return {
                paramMap: convertToParamMap({}),
                queryParamMap: queryParamSubject.value,
              };
            },
            paramMap: new BehaviorSubject(convertToParamMap({})).asObservable(),
            queryParamMap: queryParamSubject.asObservable(),
          },
        },
        provideHttpClient(
          withInterceptors([idempotencyInterceptor, etagInterceptor, problemDetailsInterceptor]),
        ),
        provideHttpClientTesting(),
      ],
    });

    httpMock = TestBed.inject(HttpTestingController);
    companyContext = TestBed.inject(CompanyContextStore);
    coaStore = TestBed.inject(ChartOfAccountsStore);
    inventoryStore = TestBed.inject(InventoryStore);
    shortcutRegistry = TestBed.inject(ShortcutCommandRegistry);
    editLogModal = TestBed.inject(EditLogModalService);
    secondaryModal = TestBed.inject(SecondaryMasterModalService);
    statutoryService = TestBed.inject(StatutoryService);

    companyContext.setCompanies([TEST_COMPANY], TEST_COMPANY_ID);
    companyContext.setWorkingDate('2025-05-20');
    companyContext.setPeriodRange('2025-04-01', '2026-03-31');

    coaStore.setGroupsAndLedgers(SEED_GROUPS, SEED_LEDGERS);

    inventoryStore.setInventoryMasters(
      {
        uoms: SEED_UOMS,
        godowns: SEED_GODOWNS,
        stockGroups: SEED_STOCK_GROUPS,
        stockCategories: SEED_STOCK_CATEGORIES,
        stockItems: SEED_STOCK_ITEMS,
        priceLists: SEED_PRICE_LISTS,
        boms: SEED_BOMS,
      },
      TEST_COMPANY_ID,
    );
  }

  beforeEach(async () => {
    setupTestBed();
    await seedSecondaryCoaMasters();
  });

  // =========================================================================
  // GAP-W2-WEB-001: Inline Ctrl+Enter Master Alteration & Label Sync
  // =========================================================================
  it('GAP-W2-WEB-001: re-syncs Typeahead label on same-id rename, alters Party Ledger via Ctrl+Enter inside VoucherGrid, and supports STOCK_CATEGORY / COST_CATEGORY / VOUCHER_TYPE in SecondaryMasterModal', async () => {
    // 1. Stale label sync fix on TypeaheadSelectComponent
    const hostFixture = TestBed.createComponent(TypeaheadHostComponent);
    hostFixture.detectChanges();
    const taInput = hostFixture.nativeElement.querySelector('#test-ta') as HTMLInputElement;
    expect(taInput.value).toBe('Alpha Traders');

    // Rename option while preserving the exact same selectedId
    hostFixture.componentInstance.options.set([
      { id: 'led-cash', label: 'Cash' },
      { id: 'led-alpha', label: 'Alpha Traders Pvt Ltd' },
    ]);
    hostFixture.detectChanges();
    expect(taInput.value).toBe('Alpha Traders Pvt Ltd');
    hostFixture.destroy();

    // 2. Ctrl+Enter on VoucherGrid Party Ledger -> SecondaryMasterModal ALTER -> GET + PUT + label & GSTIN refresh
    const secFixture = TestBed.createComponent(SecondaryMasterModalComponent);
    secFixture.detectChanges();

    const gridFixture = TestBed.createComponent(VoucherGridComponent);
    gridFixture.detectChanges();
    httpMock
      .match((r) => r.url.endsWith('/voucher-types'))
      .forEach((r) => r.flush(SEED_VOUCHER_TYPES));
    await flushTicks();
    httpMock
      .match((r) => r.url.endsWith('/vouchers/next-number'))
      .forEach((r) => r.flush({ voucherNumber: 'INV/0001/25-26' }));
    await flushTicks();

    const grid = gridFixture.componentInstance;
    grid.switchToCategory('SALES');
    httpMock
      .match((r) => r.url.endsWith('/vouchers/next-number'))
      .forEach((r) => r.flush({ voucherNumber: 'INV/0001/25-26' }));
    await flushTicks();

    grid.onPartyLedgerSelected({ id: 'led-alpha', label: 'Alpha Traders' });
    gridFixture.detectChanges();
    expect(grid.partyMailingName()).toBe('Alpha Traders');
    expect(grid.partyGstin()).toBe('33AAACA1234C1ZV');

    // Trigger Ctrl+Enter alter handler wired to Party Ledger typeahead
    grid.openInlineLedgerAlter('HEADER_PARTY', -1, { id: 'led-alpha', label: 'Alpha Traders' });
    secFixture.detectChanges();

    const getLedReq = httpMock.expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/ledgers/led-alpha`);
    expect(getLedReq.request.method).toBe('GET');
    getLedReq.flush(SEED_LEDGERS[2]);
    await flushTicks();
    secFixture.detectChanges();

    const secComp = secFixture.componentInstance;
    expect(secondaryModal.activeSession()?.mode).toBe('ALTER');
    expect(secComp.ledgerName).toBe('Alpha Traders');

    secComp.ledgerName = 'Alpha Traders Pvt Ltd';
    secComp.ledgerGstin.set('29AADCA3456J1ZI');
    secComp.ledgerStateCode.set('29');

    const alterPromise = secComp.saveActiveSecondaryMaster();
    const putLedReq = httpMock.expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/ledgers/led-alpha`);
    expect(putLedReq.request.method).toBe('PUT');
    expect(putLedReq.request.headers.get('If-Match')).toBe('"v1"');
    expect(putLedReq.request.body.name).toBe('Alpha Traders Pvt Ltd');
    putLedReq.flush({
      ...SEED_LEDGERS[2],
      name: 'Alpha Traders Pvt Ltd',
      mailingName: 'Alpha Traders Pvt Ltd',
      gstin: '29AADCA3456J1ZI',
      stateCode: '29',
      stateName: 'Karnataka',
      versionNo: 2,
    } satisfies Ledger);
    await alterPromise;
    gridFixture.detectChanges();

    expect(grid.partyMailingName()).toBe('Alpha Traders Pvt Ltd');
    expect(grid.partyGstin()).toBe('29AADCA3456J1ZI');
    expect(grid.placeOfSupplyState()).toBe('29');
    expect(secondaryModal.isOpen()).toBe(false);

    // 3. New Wave 2 SecondaryMasterModal kinds: STOCK_CATEGORY, COST_CATEGORY, VOUCHER_TYPE
    let createdCatName = '';
    void secondaryModal.open({
      kind: 'STOCK_CATEGORY',
      initialName: 'Export Grade',
      onCreated: (c) => {
        createdCatName = c.name;
      },
    });
    secFixture.detectChanges();
    const scPromise = secComp.saveActiveSecondaryMaster();
    const scReq = httpMock.expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/stock-categories`);
    expect(scReq.request.method).toBe('POST');
    scReq.flush({
      id: 'sc-export',
      companyId: TEST_COMPANY_ID,
      name: 'Export Grade',
      aliasCode: null,
      parentStockCategoryId: null,
      versionNo: 1,
    } satisfies StockCategoryMaster);
    await scPromise;
    expect(createdCatName).toBe('Export Grade');

    let alteredCostCatName = '';
    void secondaryModal.openAlter('COST_CATEGORY', 'ccat-branch', (saved) => {
      alteredCostCatName = saved.name;
    });
    secFixture.detectChanges();
    const getCcatReq = httpMock.expectOne(
      `/api/v1/companies/${TEST_COMPANY_ID}/cost-categories/ccat-branch`,
    );
    getCcatReq.flush(SEED_COST_CATEGORIES[1]);
    await flushTicks();
    secComp.costCategoryName = 'Regional Branch Division';
    const ccatPromise = secComp.saveActiveSecondaryMaster();
    const putCcatReq = httpMock.expectOne(
      `/api/v1/companies/${TEST_COMPANY_ID}/cost-categories/ccat-branch`,
    );
    expect(putCcatReq.request.method).toBe('PUT');
    putCcatReq.flush({
      ...SEED_COST_CATEGORIES[1],
      name: 'Regional Branch Division',
      versionNo: 2,
    } satisfies CostCategory);
    await ccatPromise;
    expect(alteredCostCatName).toBe('Regional Branch Division');

    let createdVtName = '';
    void secondaryModal.open({
      kind: 'VOUCHER_TYPE',
      initialName: 'POS Retail Sales',
      onCreated: (c) => {
        createdVtName = c.name;
      },
    });
    secFixture.detectChanges();
    const vtPromise = secComp.saveActiveSecondaryMaster();
    const vtReq = httpMock.expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/voucher-types`);
    expect(vtReq.request.method).toBe('POST');
    vtReq.flush({
      ...SEED_VOUCHER_TYPES[1],
      id: 'vt-pos-retail',
      name: 'POS Retail Sales',
    } satisfies VoucherTypeMaster);
    await vtPromise;
    expect(createdVtName).toBe('POS Retail Sales');

    gridFixture.destroy();
    secFixture.destroy();
    httpMock.verify();
  });

  // =========================================================================
  // GAP-W2-WEB-002: Strict Combobox Spelling Error on Tab & Blur
  // =========================================================================
  it('GAP-W2-WEB-002: raises blocking Spelling Error on BOTH Tab and blur for unmatched text without silently wiping, while preserving empty advance and exact match commit', () => {
    const fixture = TestBed.createComponent(TypeaheadHostComponent);
    fixture.detectChanges();
    const ta = fixture.debugElement.children[0].componentInstance as TypeaheadSelectComponent;
    const inputEl = fixture.nativeElement.querySelector('#test-ta') as HTMLInputElement;

    const typeText = (val: string): void => {
      inputEl.value = val;
      inputEl.dispatchEvent(new Event('input'));
      fixture.detectChanges();
    };

    // 1. Unmatched text + Tab -> preventDefault + Spelling Error open + text preserved
    typeText('NonExistentXYZ');
    const tabEvent = new KeyboardEvent('keydown', { key: 'Tab', cancelable: true });
    inputEl.dispatchEvent(tabEvent);
    fixture.detectChanges();

    expect(tabEvent.defaultPrevented).toBe(true);
    expect(ta.spellingErrorOpen()).toBe(true);
    expect(ta.spellingErrorInvalid()).toBe(true);
    expect(ta.queryText()).toBe('NonExistentXYZ');

    // Dismiss Spelling Error -> back to input
    ta.dismissSpellingError();
    fixture.detectChanges();
    expect(ta.spellingErrorOpen()).toBe(false);

    // 2. Unmatched text + Blur -> raises blocking Spelling Error (never silently wipes/reverts!)
    typeText('WrongAccount99');
    ta.onBlur();
    fixture.detectChanges();

    expect(ta.spellingErrorOpen()).toBe(true);
    expect(ta.spellingErrorInvalid()).toBe(true);
    expect(ta.queryText()).toBe('WrongAccount99');
    ta.dismissSpellingError();

    // 3. Exact match + Tab -> commits cleanly with zero Spelling Error
    typeText('Cash');
    const validTab = new KeyboardEvent('keydown', { key: 'Tab', cancelable: true });
    inputEl.dispatchEvent(validTab);
    fixture.detectChanges();

    expect(ta.spellingErrorOpen()).toBe(false);
    expect(fixture.componentInstance.lastSelected()?.id).toBe('led-cash');

    // 4. Empty text + Tab -> advances cleanly without blocking
    typeText('');
    const emptyTab = new KeyboardEvent('keydown', { key: 'Tab', cancelable: true });
    inputEl.dispatchEvent(emptyTab);
    fixture.detectChanges();
    expect(emptyTab.defaultPrevented).toBe(false);
    expect(ta.spellingErrorOpen()).toBe(false);

    fixture.destroy();
  });

  // =========================================================================
  // GAP-W2-WEB-003: Ledger Workbench Bank Preservation, Non-Party Bill-Wise, Full Fields & Live TDS
  // =========================================================================
  it('GAP-W2-WEB-003: preserves encrypted bank account on alter, sends clearBankDetails only when checked, honors F12 non-party bill-wise, persists full fields, and loads live /tds/natures', async () => {
    const fixture = TestBed.createComponent(LedgerWorkbenchComponent);
    fixture.detectChanges();
    const comp = fixture.componentInstance;

    // 1. Alter Bank Ledger without re-typing masked account -> omits accountNumber & clearBankDetails
    comp.selectLedgerForAlter(SEED_LEDGERS[1]);
    fixture.detectChanges();
    expect(comp.editingLedger()?.bankAccountMasked).toBe('****9876');
    expect(comp.formBankBranch()).toBe('Anna Salai Branch');
    expect(comp.formUpiId()).toBe('moneycraft@hdfcbank');

    comp.formAlias.set('HDFC-MAIN');
    comp.formMailingName.set('HDFC Bank Corporate');
    comp.formMailingAddress.set('120 Anna Salai, Chennai');
    comp.formMsmeRegType.set('SMALL');
    comp.formMsmeUdyamNo.set('UDYAM-TN-02-0012345');
    comp.formCurrencyCode.set('USD');
    comp.formCessRatePct.set('1.50');
    comp.onAppropriateForChange('GST');
    comp.formRoundingMethod.set('NORMAL_HALF_UP');
    comp.formRoundingLimit.set('1.00');

    const saveBankPromise = comp.saveLedger();
    const putBankReq = httpMock.expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/ledgers/led-hdfc`);
    expect(putBankReq.request.method).toBe('PUT');
    expect(putBankReq.request.body.clearBankDetails).toBeUndefined();
    expect(putBankReq.request.body.bankDetails?.accountNumber).toBeNull();
    expect(putBankReq.request.body.bankDetails?.branch).toBe('Anna Salai Branch');
    expect(putBankReq.request.body.bankDetails?.upiId).toBe('moneycraft@hdfcbank');
    expect(putBankReq.request.body.currencyCode).toBe('USD');
    expect(putBankReq.request.body.mailingName).toBe('HDFC Bank Corporate');
    expect(putBankReq.request.body.mailingAddress).toBe('120 Anna Salai, Chennai');
    expect(putBankReq.request.body.msmeRegistrationType).toBe('SMALL');
    expect(putBankReq.request.body.msmeUdyamNo).toBe('UDYAM-TN-02-0012345');
    expect(putBankReq.request.body.cessRatePct).toBe('1.50');
    expect(putBankReq.request.body.appropriationBasis).toBe('BY_VALUE');
    expect(putBankReq.request.body.roundingLimit).toBe('1.00');
    putBankReq.flush({ ...SEED_LEDGERS[1], versionNo: 2 });
    await saveBankPromise;

    // 2. Explicit Clear Bank Details toggle sends clearBankDetails: true and bankDetails: null
    comp.formClearBankDetails.set(true);
    const clearBankPromise = comp.saveLedger();
    const clearReq = httpMock.expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/ledgers/led-hdfc`);
    expect(clearReq.request.body.clearBankDetails).toBe(true);
    expect(clearReq.request.body.bankDetails).toBeNull();
    clearReq.flush({ ...SEED_LEDGERS[1], bankAccountMasked: null, bankDetails: null, versionNo: 3 });
    await clearBankPromise;

    // 3. F12 non-party bill-wise + Lower TDS + Live GET /tds/natures
    comp.selectLedgerForAlter(SEED_LEDGERS[4]); // Indirect Expenses (non-party, tdsApplicable = true)
    fixture.detectChanges();
    const tdsNaturesReq = httpMock.expectOne(
      (r) => r.url === `/api/v1/companies/${TEST_COMPANY_ID}/tds/natures`,
    );
    tdsNaturesReq.flush(SEED_TDS_NATURES);
    await flushTicks();
    fixture.detectChanges();

    expect(comp.tdsNatureOptions().some((s) => s.id === '194R')).toBe(true);

    void companyContext.updateF12Config({ billWiseForNonTradingAccounts: true });
    httpMock
      .match((r) => r.url.endsWith('/f12-config'))
      .forEach((r) => r.flush(companyContext.f12Config()));
    comp.formBillWise.set(true);
    comp.formTdsNatureCode.set('194R');
    comp.formLowerTdsApplicable.set(true);
    comp.formLowerTdsCertNo.set('CERT-197-2025');
    comp.formLowerTdsRatePct.set('2.50');
    comp.formLowerTdsValidFrom.set('2025-04-01');
    comp.formLowerTdsValidTo.set('2026-03-31');

    const saveExpPromise = comp.saveLedger();
    const putExpReq = httpMock.expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/ledgers/led-rent`);
    expect(putExpReq.request.body.maintainBalancesBillByBill).toBe(true);
    expect(putExpReq.request.body.tdsNatureCode).toBe('194R');
    expect(putExpReq.request.body.lowerTdsApplicable).toBe(true);
    expect(putExpReq.request.body.lowerTdsCertificateNo).toBe('CERT-197-2025');
    expect(putExpReq.request.body.lowerTdsRatePct).toBe('2.50');
    putExpReq.flush({ ...SEED_LEDGERS[4], versionNo: 2 });
    await saveExpPromise;

    fixture.destroy();
    httpMock.verify();
  });

  // =========================================================================
  // GAP-W2-WEB-004: TDS Nature of Payment CRUD UI, Live Challans & Gateway Routes
  // =========================================================================
  it('GAP-W2-WEB-004: supports full TDS Nature CRUD (Create/Alter/Alt+D Delete with 409/Alt+Q Edit Log/ExactDecimal validation), live Challan natures, and corrected Gateway/MastersHub routes', async () => {
    const fixture = TestBed.createComponent(TdsNatureWorkbenchComponent);
    fixture.detectChanges();
    const initReq = httpMock.expectOne(
      (r) => r.url === `/api/v1/companies/${TEST_COMPANY_ID}/tds/natures`,
    );
    initReq.flush(SEED_TDS_NATURES);
    await flushTicks();
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    expect(comp.natures().length).toBe(2);

    // ExactDecimal validation rejects >100% rate
    comp.sectionCode.set('194A');
    comp.name.set('Interest Other Than Securities');
    comp.rateIndividualHufPct.set('120.00');
    await comp.save();
    expect(comp.feedbackIsError()).toBe(true);
    expect(comp.feedbackMessage()).toContain('0 and 100');

    // Valid POST /tds/natures
    comp.rateIndividualHufPct.set('10.00');
    comp.rateOtherDeducteePct.set('10.00');
    comp.noPanHigherRatePct.set('20.00');
    comp.singleBillThreshold.set('0.00');
    comp.annualAggregateThreshold.set('40000.00');
    const createPromise = comp.save();
    const postReq = httpMock.expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/tds/natures`);
    expect(postReq.request.method).toBe('POST');
    expect(postReq.request.body.sectionCode).toBe('194A');
    const createdNature: TdsNatureDto = {
      id: 'tds-194a',
      sectionCode: '194A',
      name: 'Interest Other Than Securities',
      description: 'Interest Other Than Securities',
      rateIndividualHufPct: '10.00',
      rateOtherDeducteePct: '10.00',
      noPanHigherRatePct: '20.00',
      singleBillThreshold: '0.00',
      annualAggregateThreshold: '40000.00',
      isTcs: false,
      effectiveFrom: '2025-04-01',
      active: true,
      versionNo: 1,
    };
    postReq.flush(createdNature);
    await createPromise;

    // Alter + Alt+Q Edit Log + Alt+D Delete with 409 surfacing
    comp.selectForAlter(createdNature);
    fixture.detectChanges();

    const editLogSpy = vi.spyOn(editLogModal, 'open');
    shortcutRegistry.triggerCommand('audit.editLog');
    expect(editLogSpy).toHaveBeenCalledWith(
      expect.objectContaining({ entityType: 'TDS_NATURE', entityId: 'tds-194a' }),
    );
    editLogModal.close();

    shortcutRegistry.triggerCommand('register.deleteVoucher');
    expect(comp.confirmDeleteOpen()).toBe(true);
    const delConflictPromise = comp.confirmDelete();
    const delReq = httpMock.expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/tds/natures/tds-194a`);
    expect(delReq.request.method).toBe('DELETE');
    delReq.flush(
      {
        title: 'Conflict',
        status: 409,
        detail: 'TDS Nature 194A is referenced by 2 posted deductions.',
      },
      { status: 409, statusText: 'Conflict' },
    );
    await delConflictPromise;
    expect(comp.feedbackIsError()).toBe(true);
    expect(comp.feedbackMessage()).toContain('referenced by 2 posted deductions');
    fixture.destroy();

    // Live cached TDS natures flow directly into Tds26qWorkbenchComponent Challan modal
    expect(
      statutoryService.cachedTdsNaturesFor(TEST_COMPANY_ID).some((n) => n.sectionCode === '194R'),
    ).toBe(true);
    const tds26Fixture = TestBed.createComponent(Tds26qWorkbenchComponent);
    tds26Fixture.detectChanges();
    httpMock
      .match((r) => r.url.includes('/tds/'))
      .forEach((r) => r.flush(r.request.url.endsWith('/natures') ? SEED_TDS_NATURES : []));
    await flushTicks();
    expect(
      tds26Fixture.componentInstance.challanSectionOptions().some((opt) => opt.sectionCode === '194R'),
    ).toBe(true);
    tds26Fixture.destroy();

    // Gateway & MastersHub routes fixed
    const router = TestBed.inject(Router);
    const navByUrlSpy = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);

    const hubFixture = TestBed.createComponent(MastersHubComponent);
    hubFixture.detectChanges();
    httpMock
      .match((r) => r.url.includes('/companies/'))
      .forEach((r) => r.flush([]));
    const hub = hubFixture.componentInstance;
    hub.showMore.set(true);
    const tdsTile = hub.filteredEntries().find((t) => t.id === 'tds-nature');
    const tcsTile = hub.filteredEntries().find((t) => t.id === 'tcs-nature');
    const ccClassTile = hub.filteredEntries().find((t) => t.id === 'cost-centre-class');
    const creditLimitTile = hub.filteredEntries().find((t) => t.id === 'credit-limits');
    expect(tdsTile?.route).toBe('/app/statutory/tds-natures');
    expect(tcsTile?.route).toBe('/app/statutory/tds-natures');
    expect(tcsTile?.extraParams).toEqual({ tab: 'tcs' });
    expect(ccClassTile?.extraParams).toEqual({ tab: 'categories' });
    expect(creditLimitTile?.extraParams).toEqual({ section: 'credit-limits' });
    hubFixture.destroy();

    const gwFixture = TestBed.createComponent(GatewayComponent);
    gwFixture.detectChanges();
    const gw = gwFixture.componentInstance;
    const createMenuItem = GATEWAY_MENU_ITEMS.find((i) => i.key === 'C');
    expect(createMenuItem).toBeDefined();
    gw.activateMenuItem(createMenuItem!);
    const statutoryNode = gw.visibleDrillNodes().find((n) => n.key === 'S');
    expect(statutoryNode).toBeDefined();
    gw.activateSubNode(statutoryNode!);
    const statTdsNode = gw.visibleDrillNodes().find((n) => n.key === 'T');
    expect(statTdsNode).toBeDefined();
    gw.activateSubNode(statTdsNode!);
    expect(navByUrlSpy).toHaveBeenCalledWith('/app/statutory/tds-natures?mode=create');
    gw.showMore.set(true);
    const statGstClassNode = gw.visibleDrillNodes().find((n) => n.key === 'C');
    expect(statGstClassNode).toBeDefined();
    gw.activateSubNode(statGstClassNode!);
    expect(navByUrlSpy).toHaveBeenCalledWith('/app/inventory/stock-groups?mode=create');
    gwFixture.destroy();
    httpMock.verify();
  });

  // =========================================================================
  // GAP-W2-WEB-005: Chart of Accounts (H) 10-View F10 Switcher, Condensed Search & Actions
  // =========================================================================
  it('GAP-W2-WEB-005: exposes all 10 master views via F10 in CoA, finds Ledgers in Condensed mode, and wires Ctrl+Enter, Alt+D, and Alt+Q', async () => {
    const fixture = TestBed.createComponent(CoaExplorerComponent);
    fixture.detectChanges();
    const comp = fixture.componentInstance;

    // 1. All 10 views registered and F10 opens master switcher
    expect(COA_MASTER_VIEW_OPTIONS.length).toBe(10);
    shortcutRegistry.triggerCommand('voucher.otherVouchers');
    expect(comp.masterSwitcherOpen()).toBe(true);

    // Switch to Voucher Types view and inspect rows + Alt+Q
    const editLogSpy = vi.spyOn(editLogModal, 'open');
    comp.selectMasterView('VOUCHER_TYPES');
    fixture.detectChanges();
    expect(comp.masterSwitcherOpen()).toBe(false);
    expect(comp.genericMasterRows().length).toBe(2);
    comp.selectedRowIndex.set(1); // Export Tax Invoice (custom)
    shortcutRegistry.triggerCommand('audit.editLog');
    expect(editLogSpy).toHaveBeenCalledWith(
      expect.objectContaining({ entityType: 'VOUCHER_TYPE', entityId: 'vt-tax-inv-custom' }),
    );
    editLogModal.close();

    // Switch back to Groups & Ledgers (Condensed mode = false) -> search finds HDFC Bank Ledger!
    comp.selectMasterView('GROUPS_LEDGERS');
    comp.detailedMode.set(false);
    comp.searchFilter.set('HDFC Bank');
    fixture.detectChanges();
    const rows = comp.visibleRows();
    const hdfcIndex = rows.findIndex((r) => r.rowType === 'LEDGER' && r.id === 'led-hdfc');
    expect(hdfcIndex).toBeGreaterThan(-1);

    // Ctrl+Enter on HDFC Bank opens SecondaryMasterModal in ALTER mode
    const alterSpy = vi.spyOn(secondaryModal, 'openAlter').mockResolvedValue(null);
    comp.selectedRowIndex.set(hdfcIndex);
    comp.alterHighlightedInline();
    expect(alterSpy).toHaveBeenCalledWith('LEDGER', 'led-hdfc');

    // Alt+D on custom group opens confirmation and executes DELETE
    comp.searchFilter.set('South Zone Dealers');
    fixture.detectChanges();
    const customIdx = comp.visibleRows().findIndex((r) => r.id === 'grp-custom-zone');
    expect(customIdx).toBeGreaterThan(-1);
    comp.selectedRowIndex.set(customIdx);
    shortcutRegistry.triggerCommand('register.deleteVoucher');
    expect(comp.confirmDeleteTarget()?.id).toBe('grp-custom-zone');

    const delPromise = comp.confirmDeleteSelected();
    const delGrpReq = httpMock.expectOne(
      `/api/v1/companies/${TEST_COMPANY_ID}/account-groups/grp-custom-zone`,
    );
    expect(delGrpReq.request.method).toBe('DELETE');
    delGrpReq.flush(null, { status: 204, statusText: 'No Content' });
    await delPromise;

    fixture.destroy();
    httpMock.verify();
  });

  // =========================================================================
  // GAP-W2-WEB-006 & GAP-W2-WEB-007: Consistent Alt+D Delete & Alt+Q Edit Log Across ALL Workbenches
  // =========================================================================
  it('GAP-W2-WEB-006 & GAP-W2-WEB-007: wires Alt+D delete + 409 surfacing AND Alt+Q MCA Edit Log across all missing master workbenches', async () => {
    const editLogSpy = vi.spyOn(editLogModal, 'open');

    // 1. Stock Groups & Stock Categories
    const sgFixture = TestBed.createComponent(StockGroupWorkbenchComponent);
    sgFixture.detectChanges();
    const sgComp = sgFixture.componentInstance;
    sgComp.selectGroup(SEED_STOCK_GROUPS[0]);
    shortcutRegistry.triggerCommand('audit.editLog');
    expect(editLogSpy).toHaveBeenLastCalledWith(
      expect.objectContaining({ entityType: 'STOCK_GROUP', entityId: 'sg-elec' }),
    );
    editLogModal.close();
    shortcutRegistry.triggerCommand('register.deleteVoucher');
    expect(sgComp.confirmDeleteOpen()).toBe(true);
    const delSgP = sgComp.confirmDeleteActive();
    httpMock
      .expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/stock-groups/sg-elec`)
      .flush(
        { title: 'Conflict', status: 409, detail: 'Stock Group has dependent items.' },
        { status: 409, statusText: 'Conflict' },
      );
    await delSgP;
    expect(sgComp.errorMsg()).toContain('dependent items');

    sgComp.switchTab('CATEGORIES');
    sgComp.selectCategory(SEED_STOCK_CATEGORIES[0]);
    shortcutRegistry.triggerCommand('audit.editLog');
    expect(editLogSpy).toHaveBeenLastCalledWith(
      expect.objectContaining({ entityType: 'STOCK_CATEGORY', entityId: 'sc-prem' }),
    );
    editLogModal.close();
    shortcutRegistry.triggerCommand('register.deleteVoucher');
    expect(sgComp.confirmDeleteOpen()).toBe(true);
    const delScP = sgComp.confirmDeleteActive();
    httpMock
      .expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/stock-categories/sc-prem`)
      .flush(null, { status: 204, statusText: 'No Content' });
    await delScP;
    sgFixture.destroy();

    // 2. Voucher Types (blocks system, deletes custom, Alt+Q -> VOUCHER_TYPE)
    const vtFixture = TestBed.createComponent(VoucherTypeWorkbenchComponent);
    vtFixture.detectChanges();
    httpMock
      .match((r) => r.url.endsWith('/voucher-types'))
      .forEach((r) => r.flush(SEED_VOUCHER_TYPES));
    await flushTicks();
    const vtComp = vtFixture.componentInstance;
    vtComp.selectVoucherTypeForAlter(SEED_VOUCHER_TYPES[0], false); // System Sales
    shortcutRegistry.triggerCommand('register.deleteVoucher');
    expect(vtComp.confirmDeleteOpen()).toBe(false);

    vtComp.selectVoucherTypeForAlter(SEED_VOUCHER_TYPES[1], false); // Custom Export Tax Invoice
    shortcutRegistry.triggerCommand('audit.editLog');
    expect(editLogSpy).toHaveBeenLastCalledWith(
      expect.objectContaining({ entityType: 'VOUCHER_TYPE', entityId: 'vt-tax-inv-custom' }),
    );
    editLogModal.close();
    shortcutRegistry.triggerCommand('register.deleteVoucher');
    expect(vtComp.confirmDeleteOpen()).toBe(true);
    const delVtP = vtComp.confirmDeleteVoucherType();
    httpMock
      .expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/voucher-types/vt-tax-inv-custom`)
      .flush(null, { status: 204, statusText: 'No Content' });
    await delVtP;
    vtFixture.destroy();

    // 3. Currencies & Forex Rates (blocks base INR, deletes USD & Forex Rate, Alt+Q -> CURRENCY)
    const curFixture = TestBed.createComponent(CurrencyWorkbenchComponent);
    curFixture.detectChanges();
    httpMock
      .match((r) => r.url.endsWith('/currencies'))
      .forEach((r) => r.flush(SEED_CURRENCIES));
    await flushTicks();
    const curComp = curFixture.componentInstance;
    curComp.selectCurrencyForAlter(SEED_CURRENCIES[0]); // Base INR
    shortcutRegistry.triggerCommand('register.deleteVoucher');
    expect(curComp.confirmDeleteOpen()).toBe(false);

    curComp.selectCurrencyForAlter(SEED_CURRENCIES[1]); // USD
    shortcutRegistry.triggerCommand('audit.editLog');
    expect(editLogSpy).toHaveBeenLastCalledWith(
      expect.objectContaining({ entityType: 'CURRENCY', entityId: 'cur-usd' }),
    );
    editLogModal.close();
    const fxRow: ForexRate = {
      id: 'fx-usd-1',
      companyId: TEST_COMPANY_ID,
      currencyId: 'cur-usd',
      effectiveDate: '2025-05-01',
      standardRate: '84.25',
      sellingRate: '84.50',
      buyingRate: '84.00',
      versionNo: 1,
    };
    const delFxP = curComp.deleteForexRate(fxRow);
    httpMock
      .expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/currencies/cur-usd/rates/fx-usd-1`)
      .flush(null, { status: 204, statusText: 'No Content' });
    await delFxP;

    shortcutRegistry.triggerCommand('register.deleteVoucher');
    expect(curComp.confirmDeleteOpen()).toBe(true);
    const delCurP = curComp.confirmDeleteCurrency();
    httpMock
      .expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/currencies/cur-usd`)
      .flush(null, { status: 204, statusText: 'No Content' });
    await delCurP;
    curFixture.destroy();

    // 4. Cost Centres & Cost Categories (Alt+Q -> COST_CENTRE & COST_CATEGORY; Alt+D deletes custom category)
    const ccFixture = TestBed.createComponent(CostCentreWorkbenchComponent);
    ccFixture.detectChanges();
    httpMock
      .match((r) => r.url.includes('/cost-'))
      .forEach((r) =>
        r.flush(
          r.request.url.endsWith('/cost-categories') ? SEED_COST_CATEGORIES : SEED_COST_CENTRES,
        ),
      );
    await flushTicks();
    const ccComp = ccFixture.componentInstance;
    ccComp.selectCentreForAlter(SEED_COST_CENTRES[1]);
    shortcutRegistry.triggerCommand('audit.editLog');
    expect(editLogSpy).toHaveBeenLastCalledWith(
      expect.objectContaining({ entityType: 'COST_CENTRE', entityId: 'cc-chennai-br' }),
    );
    editLogModal.close();

    ccComp.activeTab.set('categories');
    ccComp.selectCategoryForAlter(SEED_COST_CATEGORIES[1]);
    shortcutRegistry.triggerCommand('audit.editLog');
    expect(editLogSpy).toHaveBeenLastCalledWith(
      expect.objectContaining({ entityType: 'COST_CATEGORY', entityId: 'ccat-branch' }),
    );
    editLogModal.close();
    shortcutRegistry.triggerCommand('register.deleteVoucher');
    expect(ccComp.confirmDeleteCategoryOpen()).toBe(true);
    const delCatP = ccComp.confirmDeleteCategory();
    httpMock
      .expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/cost-categories/ccat-branch`)
      .flush(null, { status: 204, statusText: 'No Content' });
    await delCatP;
    ccFixture.destroy();

    // 5. UOM, Godown, Price List, Multi-GSTIN, and BOM Modal (Alt+Q + Alt+D)
    const uomFixture = TestBed.createComponent(UomWorkbenchComponent);
    uomFixture.detectChanges();
    await flushTicks();
    uomFixture.componentInstance.selectForAlter(SEED_UOMS[1]);
    shortcutRegistry.triggerCommand('audit.editLog');
    expect(editLogSpy).toHaveBeenLastCalledWith(
      expect.objectContaining({ entityType: 'UOM', entityId: 'uom-box' }),
    );
    editLogModal.close();
    shortcutRegistry.triggerCommand('register.deleteVoucher');
    expect(uomFixture.componentInstance.confirmDeleteOpen()).toBe(true);
    uomFixture.destroy();

    const gdFixture = TestBed.createComponent(GodownWorkbenchComponent);
    gdFixture.detectChanges();
    await flushTicks();
    gdFixture.componentInstance.selectForAlter(SEED_GODOWNS[1]);
    shortcutRegistry.triggerCommand('audit.editLog');
    expect(editLogSpy).toHaveBeenLastCalledWith(
      expect.objectContaining({ entityType: 'GODOWN', entityId: 'gd-east' }),
    );
    editLogModal.close();
    shortcutRegistry.triggerCommand('register.deleteVoucher');
    expect(gdFixture.componentInstance.confirmDeleteOpen()).toBe(true);
    gdFixture.destroy();

    const plFixture = TestBed.createComponent(PriceListWorkbenchComponent);
    plFixture.detectChanges();
    await flushTicks();
    plFixture.componentInstance.selectForAlter(SEED_PRICE_LISTS[0]);
    shortcutRegistry.triggerCommand('audit.editLog');
    expect(editLogSpy).toHaveBeenLastCalledWith(
      expect.objectContaining({ entityType: 'PRICE_LIST', entityId: 'pl-wholesale' }),
    );
    editLogModal.close();
    shortcutRegistry.triggerCommand('register.deleteVoucher');
    expect(plFixture.componentInstance.confirmDeleteOpen()).toBe(true);
    const delPlP = plFixture.componentInstance.confirmDelete();
    httpMock
      .expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/price-lists/pl-wholesale`)
      .flush(null, { status: 204, statusText: 'No Content' });
    await delPlP;
    plFixture.destroy();

    const gstFixture = TestBed.createComponent(GstRegistrationWorkbenchComponent);
    gstFixture.detectChanges();
    httpMock
      .expectOne((r) => r.url === `/api/v1/companies/${TEST_COMPANY_ID}/gst/registrations`)
      .flush(SEED_GST_REGISTRATIONS);
    await flushTicks();
    const gstComp = gstFixture.componentInstance;
    gstComp.selectForEdit(SEED_GST_REGISTRATIONS[1]); // Secondary KA GSTIN
    shortcutRegistry.triggerCommand('audit.editLog');
    expect(editLogSpy).toHaveBeenLastCalledWith(
      expect.objectContaining({ entityType: 'GST_REGISTRATION', entityId: 'gst-ka-branch' }),
    );
    editLogModal.close();
    shortcutRegistry.triggerCommand('register.deleteVoucher');
    expect(gstComp.confirmDeleteOpen()).toBe(true);
    const delGstP = gstComp.confirmDelete();
    httpMock
      .expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/gst/registrations/gst-ka-branch`)
      .flush(null, { status: 204, statusText: 'No Content' });
    await delGstP;
    gstFixture.destroy();

    const siFixture = TestBed.createComponent(StockItemWorkbenchComponent);
    siFixture.detectChanges();
    await flushTicks();
    const siComp = siFixture.componentInstance;
    siComp.selectForAlter(SEED_STOCK_ITEMS[0]);
    siComp.openBomModal();
    siFixture.detectChanges();
    shortcutRegistry.triggerCommand('audit.editLog');
    expect(editLogSpy).toHaveBeenLastCalledWith(
      expect.objectContaining({ entityType: 'BOM', entityId: 'bom-ups-01' }),
    );
    editLogModal.close();
    shortcutRegistry.triggerCommand('register.deleteVoucher');
    expect(siComp.bomConfirmDeleteOpen()).toBe(true);
    const delBomP = siComp.confirmDeleteBom();
    httpMock
      .expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/boms/bom-ups-01`)
      .flush(null, { status: 204, statusText: 'No Content' });
    await delBomP;
    siFixture.destroy();

    httpMock.verify();
  });

  // =========================================================================
  // GAP-W2-WEB-008: ?mode=create vs ?mode=alter, Dirty Guard & Modal Ctrl+A Scope
  // =========================================================================
  it('GAP-W2-WEB-008: honors ?mode=create vs ?mode=alter on VoucherTypeWorkbench, tracks hasUnsavedDraft on edits, and scopes Ctrl+A inside BOM modal strictly to BOM save', async () => {
    // 1. VoucherTypeWorkbench with ?mode=create opens blank Create form (NEVER auto-selects loaded[0]!)
    setupTestBed({ mode: 'create' });
    const vtFixture = TestBed.createComponent(VoucherTypeWorkbenchComponent);
    vtFixture.detectChanges();
    httpMock
      .match((r) => r.url.endsWith('/voucher-types'))
      .forEach((r) => r.flush(SEED_VOUCHER_TYPES));
    await flushTicks();

    const vtComp = vtFixture.componentInstance;
    expect(vtComp.editingVoucherType()).toBeNull();
    expect(vtComp.formName).toBe('');

    // Dirty tracking sets hasUnsavedDraft(true) on edit and clears on reset
    vtComp.markDirty();
    expect(companyContext.hasUnsavedDraft()).toBe(true);
    vtComp.startCreateVoucherType();
    expect(companyContext.hasUnsavedDraft()).toBe(false);

    // Reactive queryParamMap switch to ?mode=alter selects first voucher type
    queryParamSubject.next(convertToParamMap({ mode: 'alter' }));
    await flushTicks();
    httpMock
      .match((r) => r.url.includes('/number-series'))
      .forEach((r) => r.flush([]));
    expect(vtComp.editingVoucherType()?.id).toBe('vt-sales-sys');
    vtFixture.destroy();

    // 2. Ctrl+A inside BOM modal submits ONLY BOM (does NOT save underlying Stock Item)
    queryParamSubject.next(convertToParamMap({ mode: 'create' }));
    const siFixture = TestBed.createComponent(StockItemWorkbenchComponent);
    siFixture.detectChanges();
    await flushTicks();
    const siComp = siFixture.componentInstance;
    siComp.name = 'Panel Inverter 5kVA';
    siComp.markDirty();
    expect(companyContext.hasUnsavedDraft()).toBe(true);

    siComp.openBomModal();
    siComp.bomName = 'Inverter 5kVA BOM';
    siComp.bomComponents.set([
      {
        rowKey: 1,
        componentType: 'COMPONENT',
        stockItemId: 'item-ups',
        godownId: 'gd-main',
        quantity: '2',
        costAllocationPct: '',
      },
    ]);
    siFixture.detectChanges();

    const saveItemSpy = vi.spyOn(siComp, 'saveStockItem');
    shortcutRegistry.triggerCommand('screen.accept');
    await flushTicks();

    expect(saveItemSpy).not.toHaveBeenCalled();
    expect(siComp.bomModalOpen()).toBe(false);
    expect(siComp.pendingBomDraft()?.bomName).toBe('Inverter 5kVA BOM');
    siFixture.destroy();
    httpMock.verify();
  });

  // =========================================================================
  // GAP-W2-WEB-009: Master Form Completeness & Client Guards
  // =========================================================================
  it('GAP-W2-WEB-009: enforces Voucher Type Number Series + flags, Multi-GSTIN effectiveTo & real errors, Stock Item description/Tobacco MRP > 0/staged-BOM failure safety, Cost Centre category filter, Compound UOM distinctness, and Main Location lock', async () => {
    // 1. Voucher Type Number Series + AUTOMATIC_MANUAL_OVERRIDE + 3 booleans
    const vtFixture = TestBed.createComponent(VoucherTypeWorkbenchComponent);
    vtFixture.detectChanges();
    httpMock
      .match((r) => r.url.endsWith('/voucher-types'))
      .forEach((r) => r.flush(SEED_VOUCHER_TYPES));
    await flushTicks();

    const vtComp = vtFixture.componentInstance;
    vtComp.selectVoucherTypeForAlter(SEED_VOUCHER_TYPES[1], true);
    const getSeriesReq = httpMock.expectOne(
      `/api/v1/companies/${TEST_COMPANY_ID}/voucher-types/vt-tax-inv-custom/number-series`,
    );
    getSeriesReq.flush([]);
    await flushTicks();

    vtComp.formNumberingMethod = 'AUTOMATIC_MANUAL_OVERRIDE';
    vtComp.formUseEffectiveDates = true;
    vtComp.formAllowNarrationPerLedger = true;
    vtComp.seriesPrefix.set('EXP/');
    vtComp.seriesSuffix.set('/25-26');
    vtComp.seriesMinWidth.set(4);
    vtComp.seriesPrefillWithZero.set(true);
    vtComp.seriesStartingNumber.set(1);
    expect(vtComp.computedSeriesPreview()).toBe('EXP/0001/25-26');

    const saveSeriesP = vtComp.saveNumberSeries();
    const putSeriesReq = httpMock.expectOne(
      `/api/v1/companies/${TEST_COMPANY_ID}/voucher-types/vt-tax-inv-custom/number-series`,
    );
    expect(putSeriesReq.request.method).toBe('PUT');
    expect(putSeriesReq.request.body).toMatchObject({
      prefix: 'EXP/',
      suffix: '/25-26',
      minWidth: 4,
      prefillWithZero: true,
    });
    putSeriesReq.flush({
      id: 'ns-exp-1',
      companyId: TEST_COMPANY_ID,
      voucherTypeId: 'vt-tax-inv-custom',
      fiscalYearId: null,
      gstRegistrationId: null,
      seriesName: 'Default Series',
      prefix: 'EXP/',
      suffix: '/25-26',
      startingNumber: 1,
      nextNumber: 1,
      minWidth: 4,
      prefillWithZero: true,
      restartPeriodicity: 'YEARLY',
      previewExample: 'EXP/0001/25-26',
      versionNo: 1,
    } satisfies NumberSeriesMaster);
    await saveSeriesP;
    vtFixture.destroy();

    // 2. Multi-GSTIN effectiveTo validation, GSTIN state auto-sync, and real RFC 9457 ProblemDetail error surfacing
    const gstFixture = TestBed.createComponent(GstRegistrationWorkbenchComponent);
    gstFixture.detectChanges();
    httpMock
      .expectOne((r) => r.url === `/api/v1/companies/${TEST_COMPANY_ID}/gst/registrations`)
      .flush(SEED_GST_REGISTRATIONS);
    await flushTicks();
    const gstComp = gstFixture.componentInstance;

    const validMhGstin = `27AABCM1234F1Z${computeGstinMod36CheckChar('27AABCM1234F1Z')}`;
    gstComp.onGstinInput(validMhGstin);
    expect(gstComp.stateCode()).toBe('27'); // Auto-synced Maharashtra from GSTIN prefix!

    gstComp.effectiveFrom.set('2025-05-01');
    gstComp.effectiveTo.set('2025-04-01');
    await gstComp.save();
    expect(gstComp.feedbackIsError()).toBe(true);
    expect(gstComp.feedbackMessage()).toContain('Effective To');

    // Valid dates + server 422 ProblemDetail surfaces verbatim
    gstComp.effectiveTo.set('2026-03-31');
    const gstSaveP = gstComp.save();
    const gstPostReq = httpMock.expectOne(
      `/api/v1/companies/${TEST_COMPANY_ID}/gst/registrations`,
    );
    expect(gstPostReq.request.body.effectiveTo).toBe('2026-03-31');
    gstPostReq.flush(
      {
        title: 'Validation Failed',
        status: 422,
        detail: `Duplicate GSTIN ${validMhGstin} already exists for this company.`,
      },
      { status: 422, statusText: 'Unprocessable Entity' },
    );
    await gstSaveP;
    expect(gstComp.feedbackMessage()).toContain(`Duplicate GSTIN ${validMhGstin}`);
    gstFixture.destroy();

    // 3. Stock Item description input, Tobacco MRP > 0 guard, and staged BOM partial-failure recovery
    const siFixture = TestBed.createComponent(StockItemWorkbenchComponent);
    siFixture.detectChanges();
    await flushTicks();
    const siComp = siFixture.componentInstance;
    expect(
      siFixture.nativeElement.querySelector('[data-testid="si-description-input"]'),
    ).not.toBeNull();

    siComp.name = 'Tobacco Pack MRP Test';
    siComp.description = 'Retail Sale Price governed SKU';
    siComp.isTobaccoMrpItem.set(true);
    siComp.mrpPerUnit = '0.00';
    await siComp.saveStockItem();
    expect(siComp.errorMsg()).toContain('greater than zero');

    // Staged BOM partial failure recovery: POST /stock-items succeeds -> POST /boms fails -> editingId retained -> retry sends PUT + POST /boms (no duplicate POST /stock-items!)
    siComp.isTobaccoMrpItem.set(false);
    siComp.mrpPerUnit = '';
    siComp.pendingBomDraft.set({
      bomName: 'Retry Safe BOM',
      unitOfManufacture: '1',
      components: [
        {
          stockItemId: 'item-ups',
          componentType: 'COMPONENT',
          godownId: 'gd-main',
          quantity: '1',
          costAllocationPct: null,
        },
      ],
      additionalCostRules: [],
    });

    const firstAttempt = siComp.saveStockItem();
    const postItemReq = httpMock.expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/stock-items`);
    expect(postItemReq.request.method).toBe('POST');
    expect(postItemReq.request.body.description).toBe('Retail Sale Price governed SKU');
    postItemReq.flush({
      ...SEED_STOCK_ITEMS[0],
      id: 'item-new-safe',
      name: 'Tobacco Pack MRP Test',
      description: 'Retail Sale Price governed SKU',
      versionNo: 1,
    } satisfies StockItemMaster);
    await flushTicks();

    const failedBomReq = httpMock.expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/boms`);
    failedBomReq.flush(
      { title: 'Validation', status: 422, detail: 'Component quantity mismatch' },
      { status: 422, statusText: 'Unprocessable Entity' },
    );
    await firstAttempt;

    expect(siComp.editingId()).toBe('item-new-safe');
    expect(siComp.pendingBomDraft()).not.toBeNull();
    expect(siComp.errorMsg()).toContain('Component quantity mismatch');

    // Retry saves via PUT /stock-items/item-new-safe + POST /boms
    const retryAttempt = siComp.saveStockItem();
    const putItemReq = httpMock.expectOne(
      `/api/v1/companies/${TEST_COMPANY_ID}/stock-items/item-new-safe`,
    );
    expect(putItemReq.request.method).toBe('PUT');
    putItemReq.flush({
      ...SEED_STOCK_ITEMS[0],
      id: 'item-new-safe',
      name: 'Tobacco Pack MRP Test',
      versionNo: 2,
    } satisfies StockItemMaster);
    await flushTicks();
    const retryBomReq = httpMock.expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/boms`);
    expect(retryBomReq.request.method).toBe('POST');
    retryBomReq.flush({
      ...SEED_BOMS[0],
      id: 'bom-retry-ok',
      stockItemId: 'item-new-safe',
      bomName: 'Retry Safe BOM',
    } satisfies BomMaster);
    await retryAttempt;
    expect(siComp.pendingBomDraft()).toBeNull();
    siFixture.destroy();

    // 4. Cost Centre parent filter by selected category & self-exclusion
    const ccFixture = TestBed.createComponent(CostCentreWorkbenchComponent);
    ccFixture.detectChanges();
    httpMock
      .match((r) => r.url.includes('/cost-'))
      .forEach((r) =>
        r.flush(
          r.request.url.endsWith('/cost-categories') ? SEED_COST_CATEGORIES : SEED_COST_CENTRES,
        ),
      );
    await flushTicks();
    const ccComp = ccFixture.componentInstance;
    ccComp.selectCentreForAlter(SEED_COST_CENTRES[1]); // Chennai Branch (Category = ccat-branch, child = Madurai)
    const parentIds = ccComp.availableParentCentreOptions().map((o) => o.id);
    expect(parentIds).not.toContain('cc-sales-dept'); // Different category excluded!
    expect(parentIds).not.toContain('cc-chennai-br'); // Self excluded!
    expect(parentIds).not.toContain('cc-madurai-br'); // Descendant excluded!
    ccFixture.destroy();

    // 5. Compound UOM blocks identical firstUomId === secondUomId
    const uomFixture = TestBed.createComponent(UomWorkbenchComponent);
    uomFixture.detectChanges();
    await flushTicks();
    const uomComp = uomFixture.componentInstance;
    uomComp.onUomTypeChange('COMPOUND');
    uomComp.symbol = 'BOX10';
    uomComp.firstUomId = 'uom-nos';
    uomComp.secondUomId = 'uom-nos';
    uomComp.conversionFactor = '10';
    await uomComp.saveUom();
    expect(uomComp.errorMsg()).toContain('must be different');
    uomFixture.destroy();

    // 6. Godown locks Main Location name input & excludes self from parent list
    const gdFixture = TestBed.createComponent(GodownWorkbenchComponent);
    gdFixture.detectChanges();
    await flushTicks();
    const gdComp = gdFixture.componentInstance;
    gdComp.selectForAlter(SEED_GODOWNS[0]); // Main Location (isSystemGodown = true)
    gdFixture.detectChanges();
    const gdNameInput = gdFixture.nativeElement.querySelector('#gd-name') as HTMLInputElement;
    expect(gdNameInput.readOnly).toBe(true);
    expect(gdComp.availableParentGodownOptions().some((o) => o.id === 'gd-main')).toBe(false);
    gdFixture.destroy();

    httpMock.verify();
  });

  // =========================================================================
  // DEFECT-W2-004 & DEFECT-W2-006: Live Server Stock Item GST Applicability & BOM RAW_MATERIAL Round-Trip
  // =========================================================================
  it('DEFECT-W2-004 & DEFECT-W2-006: emits canonical Stock Item gstApplicability (never UNDEFINED), exposes all 5 server GST options, and round-trips BOM RAW_MATERIAL cleanly', async () => {
    const allowedGstApps = ['APPLICABLE', 'NOT_APPLICABLE', 'EXEMPT', 'NIL_RATED', 'NON_GST'];

    // 1. SecondaryMasterModal inline Alt+C Stock Item with blank GST rate -> MUST emit APPLICABLE (never UNDEFINED)
    const secFixture = TestBed.createComponent(SecondaryMasterModalComponent);
    secFixture.detectChanges();
    const secComp = secFixture.componentInstance;

    void secondaryModal.open({
      kind: 'STOCK_ITEM',
      initialName: 'Zero-Rate Packaging Tape',
    });
    secFixture.detectChanges();
    secComp.stockItemGstRate = '';

    const createSecItemP = secComp.saveActiveSecondaryMaster();
    const postSecItemReq = httpMock.expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/stock-items`);
    expect(postSecItemReq.request.method).toBe('POST');
    expect(postSecItemReq.request.body.gstApplicability).toBe('APPLICABLE');
    expect(allowedGstApps).toContain(postSecItemReq.request.body.gstApplicability);
    expect(postSecItemReq.request.body.gstApplicability).not.toBe('UNDEFINED');
    postSecItemReq.flush({
      ...SEED_STOCK_ITEMS[0],
      id: 'item-tape-1',
      name: 'Zero-Rate Packaging Tape',
      gstApplicability: 'APPLICABLE',
      gstRatePct: null,
      versionNo: 1,
    } satisfies StockItemMaster);
    await createSecItemP;

    // Inline Ctrl+Enter alter of an EXEMPT Stock Item with blank GST rate preserves EXEMPT (never UNDEFINED)
    void secondaryModal.openAlter('STOCK_ITEM', 'item-exempt-1');
    secFixture.detectChanges();
    const getExemptReq = httpMock.expectOne(
      `/api/v1/companies/${TEST_COMPANY_ID}/stock-items/item-exempt-1`,
    );
    getExemptReq.flush({
      ...SEED_STOCK_ITEMS[0],
      id: 'item-exempt-1',
      name: 'Fresh Agricultural Produce',
      gstApplicability: 'EXEMPT',
      gstRatePct: null,
      versionNo: 1,
    } satisfies StockItemMaster);
    await flushTicks();
    secFixture.detectChanges();
    secComp.stockItemName = 'Fresh Agricultural Produce Grade A';
    const alterExemptP = secComp.saveActiveSecondaryMaster();
    const putExemptReq = httpMock.expectOne(
      `/api/v1/companies/${TEST_COMPANY_ID}/stock-items/item-exempt-1`,
    );
    expect(putExemptReq.request.method).toBe('PUT');
    expect(putExemptReq.request.body.gstApplicability).toBe('EXEMPT');
    putExemptReq.flush({
      ...SEED_STOCK_ITEMS[0],
      id: 'item-exempt-1',
      name: 'Fresh Agricultural Produce Grade A',
      gstApplicability: 'EXEMPT',
      gstRatePct: null,
      versionNo: 2,
    } satisfies StockItemMaster);
    await alterExemptP;
    secFixture.destroy();

    // 2. StockItemWorkbenchComponent exposes all 5 server GST options (zero UNDEFINED) and saves NIL_RATED cleanly
    const siFixture = TestBed.createComponent(StockItemWorkbenchComponent);
    siFixture.detectChanges();
    await flushTicks();
    const siComp = siFixture.componentInstance;

    const gstSelect = siFixture.nativeElement.querySelector(
      '[data-testid="si-gst-app-select"]',
    ) as HTMLSelectElement;
    expect(gstSelect).not.toBeNull();
    const optionValues = Array.from(gstSelect.options).map((o) => o.value);
    expect(optionValues).toEqual(allowedGstApps);
    expect(optionValues).not.toContain('UNDEFINED');

    siComp.name = 'Nil Rated Essential Good';
    siComp.gstApplicability = 'NIL_RATED';
    const saveNilP = siComp.saveStockItem();
    const postNilReq = httpMock.expectOne(`/api/v1/companies/${TEST_COMPANY_ID}/stock-items`);
    expect(postNilReq.request.body.gstApplicability).toBe('NIL_RATED');
    postNilReq.flush({
      ...SEED_STOCK_ITEMS[0],
      id: 'item-nil-1',
      name: 'Nil Rated Essential Good',
      gstApplicability: 'NIL_RATED',
      versionNo: 1,
    } satisfies StockItemMaster);
    await saveNilP;

    // 3. BOM componentType round-trips server RAW_MATERIAL without blanking the <select>
    const serverRawBom: BomMaster = {
      id: 'bom-raw-roundtrip',
      companyId: TEST_COMPANY_ID,
      stockItemId: 'item-ups',
      stockItemName: 'Online UPS 3kVA',
      bomName: 'UPS Live Server BOM',
      unitOfManufacture: '1',
      components: [
        {
          stockItemId: 'item-tape-1',
          stockItemName: 'Zero-Rate Packaging Tape',
          componentType: 'RAW_MATERIAL',
          godownId: 'gd-main',
          quantity: '3',
          uomId: 'uom-nos',
        },
      ],
      additionalCostRules: [],
      versionNo: 1,
    };
    siComp.selectForAlter(SEED_STOCK_ITEMS[0]);
    siComp.openBomModal();
    siComp.loadBomIntoModal(serverRawBom);
    siFixture.detectChanges();
    await flushTicks();
    siFixture.detectChanges();

    const roleSelect = siFixture.nativeElement.querySelector(
      '[data-testid="bom-comp-role-0"]',
    ) as HTMLSelectElement;
    expect(roleSelect).not.toBeNull();
    expect(siComp.bomComponents()[0].componentType).toBe('RAW_MATERIAL');
    expect(roleSelect.value).toBe('RAW_MATERIAL');

    const saveBomP = siComp.saveBomFromModal();
    const putBomReq = httpMock.expectOne(
      `/api/v1/companies/${TEST_COMPANY_ID}/boms/bom-raw-roundtrip`,
    );
    expect(putBomReq.request.method).toBe('PUT');
    expect(putBomReq.request.body.components[0].componentType).toBe('RAW_MATERIAL');
    putBomReq.flush({ ...serverRawBom, versionNo: 2 } satisfies BomMaster);
    await saveBomP;
    siFixture.destroy();

    httpMock.verify();
  });
});
