import { GstSupplyType } from '../masters/masters.models';

/**
 * MoneyCraft 1.0.0 — Phase 4 Inventory, Warehouse, Batch, Price List, BOM
 * & Valuation Reporting Domain Models.
 *
 * All quantities, unit rates, conversion factors, MRP values, percentages, and
 * monetary amounts are string-encoded exact decimals (zero IEEE-754 float math).
 */

export type UomType = 'SIMPLE' | 'COMPOUND';

/**
 * Canonical Stock Item GST Applicability values enforced by
 * `InventoryMasterService.VALID_GST_APPLICABILITY` (server rejects `UNDEFINED` with HTTP 422).
 */
export type StockItemGstApplicability =
  | 'APPLICABLE'
  | 'NOT_APPLICABLE'
  | 'EXEMPT'
  | 'NIL_RATED'
  | 'NON_GST';

export const STOCK_ITEM_GST_APPLICABILITY_OPTIONS: readonly {
  readonly value: StockItemGstApplicability;
  readonly label: string;
}[] = [
  { value: 'APPLICABLE', label: 'Applicable' },
  { value: 'NOT_APPLICABLE', label: 'Not Applicable' },
  { value: 'EXEMPT', label: 'Exempt' },
  { value: 'NIL_RATED', label: 'Nil Rated' },
  { value: 'NON_GST', label: 'Non-GST' },
];

const VALID_STOCK_ITEM_GST_APPLICABILITY = new Set<string>(
  STOCK_ITEM_GST_APPLICABILITY_OPTIONS.map((o) => o.value),
);

export function normalizeStockItemGstApplicability(
  raw: string | null | undefined,
): StockItemGstApplicability {
  const upper = (raw ?? '').trim().toUpperCase();
  if (VALID_STOCK_ITEM_GST_APPLICABILITY.has(upper)) {
    return upper as StockItemGstApplicability;
  }
  return 'APPLICABLE';
}

export type StockCostingMethod =
  | 'AVG_COST'
  | 'AVG_COST_MONTHLY'
  | 'FIFO'
  | 'FIFO_ANNUAL'
  | 'FIFO_PERPETUAL'
  | 'LIFO'
  | 'LIFO_ANNUAL'
  | 'LIFO_PERPETUAL'
  | 'LAST_PURCHASE_COST'
  | 'STD_COST'
  | 'STANDARD_COST'
  | 'AT_ZERO_COST';

export type StockValuationOverrideMethod =
  | StockCostingMethod
  | 'LOWER_OF_COST_OR_NRV'
  | 'MARK_TO_MARKET'
  | 'AVG_PRICE'
  | 'LAST_SALE_PRICE'
  | 'STD_PRICE'
  | 'STD_SELLING_PRICE'
  | 'AT_ZERO_PRICE';

export type MarketValuationMethod =
  | 'AVG_PRICE'
  | 'LAST_SALE_PRICE'
  | 'STD_PRICE'
  | 'STD_SELLING_PRICE'
  | 'AT_ZERO_PRICE'
  | 'LOWER_OF_COST_OR_NRV'
  | 'MARK_TO_MARKET'
  | 'NONE';

export type InventoryMovementDirection = 'INWARD' | 'OUTWARD';

export type OrderVoucherKind =
  | 'SALES_ORDER'
  | 'PURCHASE_ORDER'
  | 'JOB_WORK_OUT_ORDER'
  | 'JOB_WORK_IN_ORDER';

export type OrderStatusFilter = 'OPEN' | 'ALL' | 'OVERDUE' | 'PRECLOSED' | 'FULFILLED';

export type BillsPendingType = 'SALES_BILLS_TO_MAKE' | 'PURCHASE_BILLS_TO_RECEIVE';

export type MovementAnalysisGroupBy = 'ITEM' | 'STOCK_GROUP' | 'PARTY' | 'TRANSFER';

export type BatchExpiryStatus = 'EXPIRED' | 'EXPIRING_SOON' | 'FRESH' | 'NO_EXPIRY';

export type InventoryRegisterType =
  | 'STOCK_TRANSFERS'
  | 'PHYSICAL_STOCK'
  | 'DELIVERY_NOTES'
  | 'RECEIPT_NOTES';

export interface GstUqcOption {
  readonly code: string;
  readonly description: string;
}

export const GST_UQC_OPTIONS: readonly GstUqcOption[] = [
  { code: 'NOS', description: 'NOS — Numbers' },
  { code: 'PCS', description: 'PCS — Pieces' },
  { code: 'KGS', description: 'KGS — Kilograms' },
  { code: 'GMS', description: 'GMS — Grams' },
  { code: 'MTR', description: 'MTR — Meters' },
  { code: 'LTR', description: 'LTR — Litres' },
  { code: 'MLT', description: 'MLT — Millilitres' },
  { code: 'BOX', description: 'BOX — Boxes' },
  { code: 'PAC', description: 'PAC — Packs' },
  { code: 'SET', description: 'SET — Sets' },
  { code: 'BTL', description: 'BTL — Bottles' },
  { code: 'BAG', description: 'BAG — Bags' },
  { code: 'DOZ', description: 'DOZ — Dozens' },
  { code: 'UNT', description: 'UNT — Units' },
  { code: 'OTH', description: 'OTH — Others' },
];

export interface CostingMethodOption {
  readonly value: StockCostingMethod;
  readonly label: string;
}

export const STOCK_COSTING_METHOD_OPTIONS: readonly CostingMethodOption[] = [
  { value: 'AVG_COST', label: 'Avg. Cost' },
  { value: 'AVG_COST_MONTHLY', label: 'Avg. Cost (Monthly)' },
  { value: 'FIFO', label: 'FIFO' },
  { value: 'FIFO_PERPETUAL', label: 'FIFO Perpetual' },
  { value: 'LIFO_ANNUAL', label: 'LIFO Annual' },
  { value: 'LIFO_PERPETUAL', label: 'LIFO Perpetual' },
  { value: 'LAST_PURCHASE_COST', label: 'Last Purchase Cost' },
  { value: 'STD_COST', label: 'Std. Cost' },
  { value: 'AT_ZERO_COST', label: 'At Zero Cost' },
];

export interface ValuationOverrideOption {
  readonly value: StockValuationOverrideMethod;
  readonly label: string;
}

export const STOCK_VALUATION_OVERRIDE_OPTIONS: readonly ValuationOverrideOption[] = [
  ...STOCK_COSTING_METHOD_OPTIONS,
  { value: 'LOWER_OF_COST_OR_NRV', label: 'Lower of Cost or NRV (Ind AS 2)' },
  { value: 'MARK_TO_MARKET', label: 'Mark to Market (NRV)' },
];

export interface MarketValuationOption {
  readonly value: MarketValuationMethod;
  readonly label: string;
}

export const MARKET_VALUATION_METHOD_OPTIONS: readonly MarketValuationOption[] = [
  { value: 'AVG_PRICE', label: 'Avg. Price' },
  { value: 'LAST_SALE_PRICE', label: 'Last Sale Price' },
  { value: 'STD_PRICE', label: 'Std. Price' },
  { value: 'STD_SELLING_PRICE', label: 'Std. Selling Price' },
  { value: 'AT_ZERO_PRICE', label: 'At Zero Price' },
  { value: 'LOWER_OF_COST_OR_NRV', label: 'Lower of Cost or NRV (Ind AS 2)' },
  { value: 'MARK_TO_MARKET', label: 'Mark to Market (NRV)' },
  { value: 'NONE', label: 'None' },
];

// ---------------------------------------------------------------------------
// 1. Units of Measure (UOM)
// ---------------------------------------------------------------------------

export interface UomMaster {
  readonly id: string;
  readonly companyId?: string;
  readonly uomType: UomType;
  readonly symbol: string;
  readonly formalName: string | null;
  readonly gstUqcCode: string | null;
  readonly decimalPlaces: number;
  readonly firstUomId: string | null;
  readonly firstUomSymbol?: string | null;
  readonly conversionFactor: string | null;
  readonly secondUomId: string | null;
  readonly secondUomSymbol?: string | null;
  readonly active?: boolean;
  readonly versionNo: number;
}

export interface UpsertUomRequest {
  readonly uomType: UomType;
  readonly symbol: string;
  readonly formalName?: string | null;
  readonly gstUqcCode?: string | null;
  readonly decimalPlaces: number;
  readonly firstUomId?: string | null;
  readonly conversionFactor?: string | null;
  readonly secondUomId?: string | null;
  readonly active?: boolean;
  readonly versionNo?: number;
}

// ---------------------------------------------------------------------------
// 2. Godowns / Locations
// ---------------------------------------------------------------------------

export interface GodownMaster {
  readonly id: string;
  readonly companyId?: string;
  readonly name: string;
  readonly aliasCode: string | null;
  readonly parentGodownId: string | null;
  readonly parentGodownName?: string | null;
  readonly address: string | null;
  readonly allowStorageOfMaterials: boolean;
  readonly ourStockWithThirdParty: boolean;
  readonly thirdPartyStockWithUs: boolean;
  readonly isSystemGodown: boolean;
  readonly active?: boolean;
  readonly versionNo: number;
}

export interface UpsertGodownRequest {
  readonly name: string;
  readonly aliasCode?: string | null;
  readonly parentGodownId?: string | null;
  readonly address?: string | null;
  readonly allowStorageOfMaterials: boolean;
  readonly ourStockWithThirdParty: boolean;
  readonly thirdPartyStockWithUs: boolean;
  readonly active?: boolean;
  readonly versionNo?: number;
}

// ---------------------------------------------------------------------------
// 3. Stock Groups & Stock Categories
// ---------------------------------------------------------------------------

export interface StockGroupMaster {
  readonly id: string;
  readonly companyId?: string;
  readonly name: string;
  readonly aliasCode: string | null;
  readonly parentStockGroupId: string | null;
  readonly parentStockGroupName?: string | null;
  readonly shouldQuantitiesOfItemsBeAdded: boolean;
  readonly hsnSacCode: string | null;
  readonly gstRatePct: string | null;
  readonly cessRatePct: string | null;
  readonly isSystemGroup?: boolean;
  readonly active?: boolean;
  readonly versionNo: number;
}

export interface UpsertStockGroupRequest {
  readonly name: string;
  readonly aliasCode?: string | null;
  readonly parentStockGroupId?: string | null;
  readonly shouldQuantitiesOfItemsBeAdded: boolean;
  readonly hsnSacCode?: string | null;
  readonly gstRatePct?: string | null;
  readonly cessRatePct?: string | null;
  readonly active?: boolean;
  readonly versionNo?: number;
}

export interface StockCategoryMaster {
  readonly id: string;
  readonly companyId?: string;
  readonly name: string;
  readonly aliasCode: string | null;
  readonly parentStockCategoryId: string | null;
  readonly parentStockCategoryName?: string | null;
  readonly isSystemCategory?: boolean;
  readonly active?: boolean;
  readonly versionNo: number;
}

export interface UpsertStockCategoryRequest {
  readonly name: string;
  readonly aliasCode?: string | null;
  readonly parentStockCategoryId?: string | null;
  readonly active?: boolean;
  readonly versionNo?: number;
}

// ---------------------------------------------------------------------------
// 4. Stock Items & Batches
// ---------------------------------------------------------------------------

export interface StockItemMaster {
  readonly id: string;
  readonly companyId?: string;
  readonly name: string;
  readonly aliasCode: string | null;
  readonly partNo: string | null;
  readonly description: string | null;
  readonly stockGroupId: string | null;
  readonly stockGroupName?: string | null;
  readonly stockCategoryId: string | null;
  readonly stockCategoryName?: string | null;
  readonly baseUomId: string;
  readonly baseUomSymbol: string;
  readonly baseUomDecimals: number;
  readonly alternateUomId: string | null;
  readonly alternateUomSymbol?: string | null;
  readonly conversionNumerator: string | null;
  readonly conversionDenominator: string | null;
  readonly maintainInBatches: boolean;
  readonly trackDateOfMfg: boolean;
  readonly useExpiryDates: boolean;
  readonly costingMethod: StockCostingMethod;
  readonly marketValuationMethod: MarketValuationMethod;
  readonly standardCost: string | null;
  readonly standardSellingPrice: string | null;
  readonly nrvUnitPrice?: string | null;
  readonly openingQty: string | null;
  readonly openingRate: string | null;
  readonly openingValue: string | null;
  readonly openingGodownId: string | null;
  readonly openingBatchName: string | null;
  readonly openingMfgDate: string | null;
  readonly openingExpiryDate: string | null;
  readonly gstApplicability: StockItemGstApplicability;
  readonly gstSupplyType: GstSupplyType | null;
  readonly hsnSacCode: string | null;
  readonly gstRatePct: string | null;
  readonly cessRatePct: string | null;
  readonly cessPerUnit: string | null;
  readonly isTobaccoMrpItem: boolean;
  readonly mrpPerUnit: string | null;
  readonly defaultSalesLedgerId: string | null;
  readonly defaultPurchaseLedgerId: string | null;
  readonly active?: boolean;
  readonly versionNo: number;
}

export interface UpsertStockItemRequest {
  readonly name: string;
  readonly aliasCode?: string | null;
  readonly partNo?: string | null;
  readonly description?: string | null;
  readonly stockGroupId?: string | null;
  readonly stockCategoryId?: string | null;
  readonly baseUomId: string;
  readonly alternateUomId?: string | null;
  readonly conversionNumerator?: string | null;
  readonly conversionDenominator?: string | null;
  readonly maintainInBatches: boolean;
  readonly trackDateOfMfg: boolean;
  readonly useExpiryDates: boolean;
  readonly costingMethod: StockCostingMethod;
  readonly marketValuationMethod: MarketValuationMethod;
  readonly standardCost?: string | null;
  readonly standardSellingPrice?: string | null;
  readonly nrvUnitPrice?: string | null;
  readonly openingQty?: string | null;
  readonly openingRate?: string | null;
  readonly openingValue?: string | null;
  readonly openingGodownId?: string | null;
  readonly openingBatchName?: string | null;
  readonly openingMfgDate?: string | null;
  readonly openingExpiryDate?: string | null;
  readonly gstApplicability: StockItemGstApplicability;
  readonly gstSupplyType?: GstSupplyType | null;
  readonly hsnSacCode?: string | null;
  readonly gstRatePct?: string | null;
  readonly cessRatePct?: string | null;
  readonly cessPerUnit?: string | null;
  readonly isTobaccoMrpItem: boolean;
  readonly mrpPerUnit?: string | null;
  readonly defaultSalesLedgerId?: string | null;
  readonly defaultPurchaseLedgerId?: string | null;
  readonly active?: boolean;
  readonly versionNo?: number;
}

export interface StockBatchDto {
  readonly batchId?: string;
  readonly stockItemId: string;
  readonly godownId?: string | null;
  readonly godownName?: string | null;
  readonly batchName: string;
  readonly mfgDate?: string | null;
  readonly expiryDate?: string | null;
  readonly closingQty: string;
  readonly rate?: string | null;
  readonly mrpPerUnit?: string | null;
  readonly isExpired?: boolean;
}

// ---------------------------------------------------------------------------
// 5. Price Lists & Quantity Tiers
// ---------------------------------------------------------------------------

export interface PriceTierDto {
  readonly stockItemId: string;
  readonly stockItemName?: string;
  readonly fromQty: string;
  readonly lessThanQty: string | null;
  readonly rate: string;
  readonly discountPct: string;
}

export interface PriceListMaster {
  readonly id: string;
  readonly companyId?: string;
  readonly priceLevelName: string;
  readonly applicableFrom: string;
  readonly currencyCode?: string;
  readonly tiers: readonly PriceTierDto[];
  readonly active?: boolean;
  readonly versionNo: number;
}

export interface UpsertPriceListRequest {
  readonly priceLevelName: string;
  readonly applicableFrom: string;
  readonly currencyCode?: string;
  readonly tiers: readonly PriceTierDto[];
  readonly active?: boolean;
  readonly versionNo?: number;
}

export interface PriceLookupResponseDto {
  readonly stockItemId: string;
  readonly priceLevelName: string;
  readonly rate: string;
  readonly discountPct: string;
}

// ---------------------------------------------------------------------------
// 6. Bills of Materials (BOM) & Manufacturing Preview
// ---------------------------------------------------------------------------

export type CanonicalBomComponentRole = 'RAW_MATERIAL' | 'CO_PRODUCT' | 'BY_PRODUCT' | 'SCRAP';
export type BomComponentRole = CanonicalBomComponentRole | 'COMPONENT';
export type BomCostRuleBasis = 'PERCENTAGE' | 'FIXED_AMOUNT';

export function normalizeBomComponentRole(
  raw: string | null | undefined,
): CanonicalBomComponentRole {
  const upper = (raw ?? '').trim().toUpperCase();
  if (upper === 'CO_PRODUCT' || upper === 'BY_PRODUCT' || upper === 'SCRAP') {
    return upper;
  }
  return 'RAW_MATERIAL';
}

export interface BomComponentDto {
  readonly stockItemId: string;
  readonly stockItemName?: string;
  readonly componentType?: BomComponentRole;
  readonly godownId?: string | null;
  readonly quantity: string;
  readonly uomId?: string | null;
  readonly costAllocationPct?: string | null;
}

export interface BomAdditionalCostRuleDto {
  readonly ledgerId: string;
  readonly ledgerName?: string;
  readonly calculationBasis: BomCostRuleBasis;
  readonly rateOrAmount: string;
}

export interface BomMaster {
  readonly id: string;
  readonly companyId?: string;
  readonly stockItemId: string;
  readonly stockItemName?: string;
  readonly bomName: string;
  readonly unitOfManufacture: string;
  readonly components: readonly BomComponentDto[];
  readonly additionalCostRules: readonly BomAdditionalCostRuleDto[];
  readonly active?: boolean;
  readonly versionNo: number;
}

export interface UpsertBomRequest {
  readonly stockItemId: string;
  readonly bomName: string;
  readonly unitOfManufacture: string;
  readonly components: readonly BomComponentDto[];
  readonly additionalCostRules: readonly BomAdditionalCostRuleDto[];
  readonly active?: boolean;
  readonly versionNo?: number;
}

export interface ManufacturingAdditionalCostInput {
  readonly ledgerId?: string | null;
  readonly description?: string | null;
  readonly calculationBasis?: BomCostRuleBasis;
  readonly rateOrAmount?: string | null;
  readonly pct?: string | null;
  readonly amount?: string | null;
}

export interface ManufacturingAdditionalCostLineDto {
  readonly ledgerId?: string | null;
  readonly ledgerName?: string | null;
  readonly description?: string | null;
  readonly type?: string | null;
  readonly calculationBasis?: BomCostRuleBasis | string | null;
  readonly rateOrAmount?: string | null;
  readonly amount?: string | null;
  readonly computedAmount?: string | null;
}

export interface ManufacturingPreviewRequest {
  readonly bomId: string;
  readonly finishedStockItemId?: string;
  readonly manufacturedQty: string;
  readonly targetGodownId?: string | null;
  readonly asOfDate?: string;
  readonly additionalCosts?: readonly ManufacturingAdditionalCostInput[];
}

export interface ManufacturingPreviewComponentLine {
  readonly lineNo?: number;
  readonly stockItemId: string;
  readonly componentItemId?: string;
  readonly stockItemName: string;
  readonly componentType?: BomComponentRole;
  readonly movementDirection?: InventoryMovementDirection;
  readonly godownId?: string | null;
  readonly uomId?: string | null;
  readonly uomSymbol?: string;
  readonly requiredQty: string;
  readonly quantity?: string;
  readonly unitRate: string;
  readonly rate?: string;
  readonly amount: string;
  readonly costAllocationPct?: string | null;
}

export interface ManufacturingPreviewResponse {
  readonly bomId: string;
  readonly bomName: string;
  readonly finishedStockItemId: string;
  readonly finishedStockItemName?: string;
  readonly finishedUomSymbol?: string;
  readonly manufacturedQty: string;
  readonly finishedQty?: string;
  readonly components: readonly ManufacturingPreviewComponentLine[];
  readonly coProductsAndScrap?: readonly ManufacturingPreviewComponentLine[];
  readonly additionalCostLines?: readonly ManufacturingAdditionalCostLineDto[];
  readonly componentTotalCost: string;
  readonly scrapDeductionTotal?: string;
  readonly additionalCostTotal: string;
  readonly totalManufacturingCost: string;
  readonly finishedTotalCost?: string;
  readonly effectiveUnitRate: string;
  readonly finishedUnitCost?: string;
}

// ---------------------------------------------------------------------------
// 6B. Physical Stock Verification Preview (`POST /vouchers/physical-stock-preview`)
// ---------------------------------------------------------------------------

export interface PhysicalStockPreviewLineInput {
  readonly stockItemId: string;
  readonly godownId?: string | null;
  readonly batchName?: string | null;
  readonly physicalCountedQty: string;
}

export interface PhysicalStockPreviewRequest {
  readonly asOfDate: string;
  readonly lines: readonly PhysicalStockPreviewLineInput[];
}

export interface PhysicalStockPreviewLineDto {
  readonly stockItemId: string;
  readonly stockItemName: string;
  readonly uomSymbol: string;
  readonly godownId?: string | null;
  readonly godownName?: string | null;
  readonly batchName?: string | null;
  readonly bookQtyBefore: string;
  readonly physicalCountedQty: string;
  readonly varianceQty: string;
  readonly adjustmentDirection: 'INWARD' | 'OUTWARD' | 'NONE';
  readonly effectiveDirection?: 'INWARD' | 'OUTWARD' | 'NONE';
  readonly valuationRate: string;
  readonly unitCost?: string;
  readonly varianceValue: string;
}

export interface PhysicalStockPreviewResponse {
  readonly asOfDate: string;
  readonly lines: readonly PhysicalStockPreviewLineDto[];
  readonly totalVarianceQty: string;
  readonly totalVarianceValue: string;
}

// ---------------------------------------------------------------------------
// 7. Open Sales / Purchase Orders, Pre-Close & Supply-Chain Reports
// ---------------------------------------------------------------------------

export interface PrecloseOrderRequest {
  readonly precloseQty: string;
  readonly reason: string;
  readonly precloseDate: string;
  readonly versionNo?: number | null;
}

export interface OpenOrderLineDto {
  readonly orderVoucherId?: string;
  readonly orderAllocationId?: string;
  readonly orderNo: string;
  readonly orderDate: string;
  readonly dueDate?: string | null;
  readonly orderType: OrderVoucherKind;
  readonly partyLedgerId: string;
  readonly partyLedgerName?: string;
  readonly stockItemId: string;
  readonly stockItemName: string;
  readonly uomId?: string | null;
  readonly uomSymbol?: string;
  readonly orderedQty: string;
  readonly deliveredReceivedQty?: string;
  readonly billedQty?: string;
  readonly rejectedQty?: string;
  readonly pendingQty: string;
  readonly trackingNo?: string | null;
  readonly status?: string | null;
  readonly rate: string;
  readonly discountPct?: string | null;
  readonly preclosedQty?: string | null;
  readonly precloseReason?: string | null;
  readonly precloseDate?: string | null;
  readonly pendingDeliverQty?: string | null;
  readonly pendingBillQty?: string | null;
  readonly overdueDays?: number;
  readonly pendingValue?: string | null;
  readonly versionNo?: number | null;
}

export interface BillsPendingRowDto {
  readonly voucherId: string;
  readonly allocationId?: string | null;
  readonly voucherDate: string;
  readonly voucherNumber: string;
  readonly trackingNo?: string | null;
  readonly orderRefNo?: string | null;
  readonly partyLedgerId?: string | null;
  readonly partyName: string;
  readonly stockItemId: string;
  readonly stockItemName: string;
  readonly uomSymbol: string;
  readonly deliveredQty: string;
  readonly billedQty: string;
  readonly rejectedQty: string;
  readonly pendingQty: string;
  readonly rate: string;
  readonly pendingValue: string;
  readonly category: string;
}

export interface BillsPendingReportDto {
  readonly type: BillsPendingType | string;
  readonly side: 'SALES' | 'PURCHASE' | string;
  readonly asOfDate: string;
  readonly rows: readonly BillsPendingRowDto[];
  readonly goodsPendingRows?: readonly BillsPendingRowDto[];
  readonly totalPendingQty: string;
  readonly totalPendingValue: string;
}

export interface StockSummaryItemDto {
  readonly stockItemId: string;
  readonly stockItemName: string;
  readonly stockGroupId: string | null;
  readonly stockGroupName: string | null;
  readonly hsnSacCode?: string | null;
  readonly uomSymbol: string;
  readonly costingMethod: StockCostingMethod;
  readonly openingQty: string;
  readonly openingRate: string;
  readonly openingValue: string;
  readonly inwardQty: string;
  readonly inwardValue: string;
  readonly outwardQty: string;
  readonly outwardValue: string;
  readonly closingQty: string;
  readonly closingRate: string;
  readonly closingValue: string;
  readonly consumptionValue?: string;
  readonly grossProfit?: string;
  readonly grossProfitPct?: string;
  readonly stockCategoryId?: string | null;
  readonly stockCategoryName?: string | null;
  readonly marketValuationMethod?: MarketValuationMethod | string | null;
  readonly nrvUnitPrice?: string | null;
  readonly marketRate?: string | null;
  readonly marketValue?: string | null;
  readonly negativeStock?: boolean;
  readonly isNegativeStock?: boolean;
}

export interface StockSummaryGroupNodeDto {
  readonly stockGroupId: string;
  readonly stockGroupName: string;
  readonly parentStockGroupId?: string | null;
  readonly closingQty?: string | null;
  readonly openingValue: string;
  readonly inwardValue: string;
  readonly outwardValue: string;
  readonly closingValue: string;
  readonly consumptionValue?: string;
  readonly grossProfit?: string;
  readonly grossProfitPct?: string;
}

export interface StockSummaryReportDto {
  readonly fromDate?: string;
  readonly toDate?: string;
  readonly valuationMethodOverride?: StockValuationOverrideMethod | null;
  readonly groups: readonly StockSummaryGroupNodeDto[];
  readonly items: readonly StockSummaryItemDto[];
  readonly totalOpeningValue: string;
  readonly totalInwardValue: string;
  readonly totalOutwardValue: string;
  readonly totalClosingQty: string;
  readonly totalClosingValue: string;
  readonly totalConsumptionValue?: string;
  readonly totalGrossProfit?: string;
  readonly totalGrossProfitPct?: string;
  readonly includeOptional?: boolean;
  readonly includeZero?: boolean;
  readonly showProfit?: boolean;
  readonly groupBy?: string;
}

export interface StockItemMonthlyBucketDto {
  readonly yearMonth: string;
  readonly monthLabel: string;
  readonly periodFrom: string;
  readonly periodTo: string;
  readonly voucherCount: number;
  readonly openingQty: string;
  readonly openingRate: string;
  readonly openingValue: string;
  readonly inwardQty: string;
  readonly inwardValue: string;
  readonly outwardQty: string;
  readonly outwardValue: string;
  readonly closingQty: string;
  readonly closingRate: string;
  readonly closingValue: string;
}

export interface StockItemMonthlyReportDto {
  readonly stockItemId: string;
  readonly stockItemName: string;
  readonly uomSymbol: string;
  readonly costingMethod: string;
  readonly godownId?: string | null;
  readonly fromDate: string;
  readonly toDate: string;
  readonly openingQty: string;
  readonly openingRate: string;
  readonly openingValue: string;
  readonly totalInwardQty: string;
  readonly totalInwardValue: string;
  readonly totalOutwardQty: string;
  readonly totalOutwardValue: string;
  readonly closingQty: string;
  readonly closingRate: string;
  readonly closingValue: string;
  readonly months: readonly StockItemMonthlyBucketDto[];
}

export interface GodownSummaryRowDto {
  readonly godownId: string;
  readonly godownName: string;
  readonly stockItemId?: string | null;
  readonly stockItemName?: string | null;
  readonly uomSymbol?: string | null;
  readonly closingQty: string;
  readonly closingRate?: string | null;
  readonly closingValue: string;
  readonly parentGodownId?: string | null;
  readonly depthLevel?: number;
  readonly openingQty?: string;
  readonly openingValue?: string;
  readonly inwardQty?: string;
  readonly inwardValue?: string;
  readonly outwardQty?: string;
  readonly outwardValue?: string;
}

export interface GodownHierarchyNodeDto {
  readonly godownId: string;
  readonly godownName: string;
  readonly parentGodownId?: string | null;
  readonly depthLevel: number;
  readonly allowStorageOfMaterials: boolean;
  readonly openingQty: string;
  readonly openingValue: string;
  readonly inwardQty: string;
  readonly inwardValue: string;
  readonly outwardQty: string;
  readonly outwardValue: string;
  readonly closingQty: string;
  readonly closingValue: string;
  readonly children: readonly GodownHierarchyNodeDto[];
}

export interface GodownSummaryReportDto {
  readonly asOfDate?: string;
  readonly fromDate?: string | null;
  readonly rows: readonly GodownSummaryRowDto[];
  readonly godowns?: readonly GodownHierarchyNodeDto[];
  readonly totalOpeningValue?: string;
  readonly totalInwardValue?: string;
  readonly totalOutwardValue?: string;
  readonly totalClosingValue: string;
}

export interface MovementAnalysisVoucherRowDto {
  readonly voucherId: string;
  readonly voucherDate: string;
  readonly voucherTypeName: string;
  readonly voucherNumber: string;
  readonly particulars: string;
  readonly movementDirection: InventoryMovementDirection;
  readonly quantity: string;
  readonly rate: string;
  readonly value: string;
  readonly stockItemId?: string | null;
  readonly stockItemName?: string | null;
}

export interface MovementAnalysisGroupRowDto {
  readonly groupKeyId?: string | null;
  readonly groupKeyName: string;
  readonly groupKind: string;
  readonly uomSymbol?: string | null;
  readonly inwardQty: string;
  readonly inwardEffectiveRate: string;
  readonly inwardValue: string;
  readonly outwardQty: string;
  readonly outwardEffectiveRate: string;
  readonly outwardValue: string;
  readonly voucherCount: number;
}

export interface MovementAnalysisReportDto {
  readonly stockItemId: string | null;
  readonly stockItemName: string;
  readonly uomSymbol: string;
  readonly fromDate?: string;
  readonly toDate?: string;
  readonly inwardQty: string;
  readonly inwardValue: string;
  readonly outwardQty: string;
  readonly outwardValue: string;
  readonly movements: readonly MovementAnalysisVoucherRowDto[];
  readonly groupBy?: MovementAnalysisGroupBy | string;
  readonly inwardEffectiveRate?: string;
  readonly outwardEffectiveRate?: string;
  readonly groupedRows?: readonly MovementAnalysisGroupRowDto[];
}

export interface BatchAgeingRowDto {
  readonly batchId?: string | null;
  readonly stockItemId: string;
  readonly stockItemName: string;
  readonly godownId?: string | null;
  readonly godownName: string;
  readonly batchName: string;
  readonly mfgDate: string | null;
  readonly expiryDate: string | null;
  readonly daysToExpiry: number | null;
  readonly isExpired: boolean;
  readonly closingQty: string;
  readonly closingValue: string;
  readonly expiryStatus?: BatchExpiryStatus;
}

export interface BatchAgeingReportDto {
  readonly asOfDate: string;
  readonly batches: readonly BatchAgeingRowDto[];
  readonly expiryThresholdDays?: number;
  readonly expiredCount?: number;
  readonly expiringSoonCount?: number;
  readonly freshCount?: number;
  readonly noExpiryCount?: number;
}

export interface InventoryRegisterMonthRowDto {
  readonly yearMonth: string;
  readonly monthLabel: string;
  readonly periodFrom: string;
  readonly periodTo: string;
  readonly voucherCount: number;
  readonly inwardQty: string;
  readonly inwardValue: string;
  readonly outwardQty: string;
  readonly outwardValue: string;
}

export interface InventoryRegisterVoucherRowDto {
  readonly voucherId: string;
  readonly voucherDate: string;
  readonly voucherTypeName: string;
  readonly voucherCategory: string;
  readonly persistedView?: string | null;
  readonly voucherNumber: string;
  readonly partyName?: string | null;
  readonly stockItemName?: string | null;
  readonly godownName?: string | null;
  readonly batchName?: string | null;
  readonly trackingNo?: string | null;
  readonly inwardQty: string;
  readonly inwardValue: string;
  readonly outwardQty: string;
  readonly outwardValue: string;
  readonly bookQtyBefore?: string | null;
  readonly physicalCountedQty?: string | null;
  readonly varianceQty?: string | null;
  readonly varianceValue?: string | null;
  readonly status: string;
  readonly narration?: string | null;
}

export interface InventoryRegisterReportDto {
  readonly registerType: InventoryRegisterType | string;
  readonly title: string;
  readonly fromDate: string;
  readonly toDate: string;
  readonly voucherCount: number;
  readonly totalInwardQty: string;
  readonly totalInwardValue: string;
  readonly totalOutwardQty: string;
  readonly totalOutwardValue: string;
  readonly totalVarianceQty?: string;
  readonly totalVarianceValue?: string;
  readonly monthlySummary: readonly InventoryRegisterMonthRowDto[];
  readonly vouchers: readonly InventoryRegisterVoucherRowDto[];
}

export interface StockCategorySummaryRowDto {
  readonly stockCategoryId?: string | null;
  readonly stockCategoryName: string;
  readonly parentStockCategoryId?: string | null;
  readonly depthLevel: number;
  readonly itemCount: number;
  readonly openingQty: string;
  readonly openingValue: string;
  readonly inwardQty: string;
  readonly inwardValue: string;
  readonly outwardQty: string;
  readonly outwardValue: string;
  readonly closingQty: string;
  readonly closingValue: string;
}

export interface StockCategorySummaryReportDto {
  readonly fromDate: string;
  readonly toDate: string;
  readonly valuationMethodOverride?: StockValuationOverrideMethod | null;
  readonly categories: readonly StockCategorySummaryRowDto[];
  readonly items: readonly StockSummaryItemDto[];
  readonly totalOpeningValue: string;
  readonly totalInwardValue: string;
  readonly totalOutwardValue: string;
  readonly totalClosingQty: string;
  readonly totalClosingValue: string;
}

export interface BomCostEstimationRowDto {
  readonly bomId: string;
  readonly bomName: string;
  readonly stockItemId: string;
  readonly stockItemName: string;
  readonly stockGroupId?: string | null;
  readonly stockGroupName?: string | null;
  readonly uomSymbol: string;
  readonly unitOfManufacture: string;
  readonly estimatedQty: string;
  readonly componentTotalCost: string;
  readonly additionalCostTotal: string;
  readonly scrapDeductionTotal: string;
  readonly effectiveTotalCost: string;
  readonly effectiveUnitCost: string;
  readonly standardSellingPrice?: string | null;
  readonly estimatedMarginAmount?: string | null;
  readonly estimatedMarginPct?: string | null;
  readonly components: readonly ManufacturingPreviewComponentLine[];
  readonly coProductsAndScrap: readonly ManufacturingPreviewComponentLine[];
  readonly additionalCostLines: readonly ManufacturingAdditionalCostLineDto[];
}

export interface BomCostEstimationReportDto {
  readonly asOfDate: string;
  readonly estimations: readonly BomCostEstimationRowDto[];
}
