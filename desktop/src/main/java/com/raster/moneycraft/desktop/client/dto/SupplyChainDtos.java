package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Strongly-typed Wave 4 wire DTOs for Supply Chain (O2C/P2P), Physical Stock Verification,
 * Multi-BOM Manufacturing Preview, 12-Method Stock Valuation, Inventory Books &amp; Statements,
 * and 360° Stock Query ({@code GAP-W4-SWG-006}).
 *
 * <p>Every monetary amount, rate, percentage, and stock quantity uses exact {@link BigDecimal}
 * (zero {@code float}/{@code double}).
 */
public final class SupplyChainDtos {

    private SupplyChainDtos() {
    }

    // -------------------------------------------------------------------------
    // 1. Physical Stock Verification Preview (POST /vouchers/physical-stock-preview)
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PhysicalStockPreviewLineInput(
        UUID stockItemId,
        UUID godownId,
        String batchName,
        BigDecimal physicalCountedQty
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PhysicalStockPreviewRequest(
        LocalDate asOfDate,
        List<PhysicalStockPreviewLineInput> lines
    ) {
        public PhysicalStockPreviewRequest {
            lines = lines == null ? List.of() : List.copyOf(lines);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PhysicalStockPreviewLineDto(
        UUID stockItemId,
        String stockItemName,
        String uomSymbol,
        UUID godownId,
        String godownName,
        String batchName,
        BigDecimal bookQtyBefore,
        BigDecimal physicalCountedQty,
        BigDecimal varianceQty,
        String adjustmentDirection,
        String effectiveDirection,
        BigDecimal valuationRate,
        BigDecimal unitCost,
        BigDecimal varianceValue
    ) {
        public String resolvedDirection() {
            if (adjustmentDirection != null && !adjustmentDirection.isBlank()) {
                return adjustmentDirection;
            }
            if (effectiveDirection != null && !effectiveDirection.isBlank()) {
                return effectiveDirection;
            }
            if (varianceQty == null || varianceQty.signum() == 0) {
                return "MATCH";
            }
            return varianceQty.signum() > 0 ? "INWARD" : "OUTWARD";
        }

        public BigDecimal resolvedRate() {
            if (valuationRate != null) {
                return valuationRate;
            }
            return unitCost != null ? unitCost : BigDecimal.ZERO;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PhysicalStockPreviewResponse(
        LocalDate asOfDate,
        List<PhysicalStockPreviewLineDto> lines,
        BigDecimal totalVarianceQty,
        BigDecimal totalVarianceValue
    ) {
        public PhysicalStockPreviewResponse {
            lines = lines == null ? List.of() : List.copyOf(lines);
        }
    }

    // -------------------------------------------------------------------------
    // 2. O2C / P2P Open Orders, Pre-Close & Bills Pending
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PrecloseOrderRequest(
        BigDecimal precloseQty,
        String reason,
        LocalDate precloseDate,
        Long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OpenOrderLineDto(
        UUID orderVoucherId,
        UUID orderAllocationId,
        String orderNo,
        LocalDate orderDate,
        LocalDate dueDate,
        String orderType,
        UUID partyLedgerId,
        String partyLedgerName,
        UUID stockItemId,
        String stockItemName,
        UUID uomId,
        String uomSymbol,
        BigDecimal orderedQty,
        BigDecimal deliveredReceivedQty,
        BigDecimal billedQty,
        BigDecimal rejectedQty,
        BigDecimal pendingQty,
        String trackingNo,
        String status,
        BigDecimal rate,
        BigDecimal discountPct,
        BigDecimal preclosedQty,
        String precloseReason,
        LocalDate precloseDate,
        Instant preclosedAt,
        UUID preclosedBy,
        BigDecimal pendingDeliverQty,
        BigDecimal pendingBillQty,
        long overdueDays,
        BigDecimal pendingValue,
        Long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BillsPendingRowDto(
        UUID voucherId,
        UUID allocationId,
        LocalDate voucherDate,
        String voucherNumber,
        String trackingNo,
        String orderRefNo,
        UUID partyLedgerId,
        String partyName,
        UUID stockItemId,
        String stockItemName,
        String uomSymbol,
        BigDecimal deliveredQty,
        BigDecimal billedQty,
        BigDecimal rejectedQty,
        BigDecimal pendingQty,
        BigDecimal rate,
        BigDecimal pendingValue,
        String category
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BillsPendingReportDto(
        String type,
        String side,
        LocalDate asOfDate,
        List<BillsPendingRowDto> rows,
        List<BillsPendingRowDto> goodsPendingRows,
        BigDecimal totalPendingQty,
        BigDecimal totalPendingValue
    ) {
        public BillsPendingReportDto {
            rows = rows == null ? List.of() : List.copyOf(rows);
            goodsPendingRows = goodsPendingRows == null ? List.of() : List.copyOf(goodsPendingRows);
        }
    }

    // -------------------------------------------------------------------------
    // 3. Multi-BOM Manufacturing Preview & Persisted Additional Costs
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ManufacturingAdditionalCostDto(
        UUID ledgerId,
        String ledgerName,
        String description,
        String calculationBasis,
        BigDecimal rateOrAmount,
        BigDecimal amount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ManufacturingAdditionalCostInput(
        UUID ledgerId,
        String description,
        String calculationBasis,
        BigDecimal rateOrAmount,
        BigDecimal pct,
        BigDecimal amount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ManufacturingAdditionalCostLineDto(
        UUID ledgerId,
        String ledgerName,
        String description,
        String type,
        String calculationBasis,
        BigDecimal rateOrAmount,
        BigDecimal amount,
        BigDecimal computedAmount
    ) {
        public BigDecimal resolvedComputedAmount() {
            if (computedAmount != null) {
                return computedAmount;
            }
            return amount != null ? amount : BigDecimal.ZERO;
        }

        public String resolvedBasis() {
            if (calculationBasis != null && !calculationBasis.isBlank()) {
                return calculationBasis;
            }
            return type != null && !type.isBlank() ? type : "FIXED_AMOUNT";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ManufacturingPreviewRequest(
        UUID bomId,
        UUID finishedStockItemId,
        BigDecimal finishedQty,
        UUID godownId,
        LocalDate asOfDate,
        List<ManufacturingAdditionalCostInput> additionalCosts
    ) {
        public ManufacturingPreviewRequest {
            additionalCosts = additionalCosts == null ? List.of() : List.copyOf(additionalCosts);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ManufacturingPreviewLineDto(
        int lineNo,
        UUID stockItemId,
        UUID componentItemId,
        String stockItemName,
        String componentType,
        String movementDirection,
        UUID godownId,
        UUID uomId,
        String uomSymbol,
        BigDecimal requiredQty,
        BigDecimal quantity,
        BigDecimal unitRate,
        BigDecimal rate,
        BigDecimal amount,
        BigDecimal costAllocationPct
    ) {
        public BigDecimal resolvedQuantity() {
            if (requiredQty != null) {
                return requiredQty;
            }
            return quantity != null ? quantity : BigDecimal.ZERO;
        }

        public BigDecimal resolvedRate() {
            if (unitRate != null) {
                return unitRate;
            }
            return rate != null ? rate : BigDecimal.ZERO;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ManufacturingPreviewResponse(
        UUID bomId,
        String bomName,
        UUID finishedStockItemId,
        String finishedStockItemName,
        String finishedUomSymbol,
        BigDecimal manufacturedQty,
        BigDecimal finishedQty,
        List<ManufacturingPreviewLineDto> components,
        List<ManufacturingPreviewLineDto> coProductsAndScrap,
        List<ManufacturingAdditionalCostLineDto> additionalCostLines,
        BigDecimal componentTotalCost,
        BigDecimal scrapDeductionTotal,
        BigDecimal additionalCostTotal,
        BigDecimal totalManufacturingCost,
        BigDecimal finishedTotalCost,
        BigDecimal effectiveUnitRate,
        BigDecimal finishedUnitCost
    ) {
        public ManufacturingPreviewResponse {
            components = components == null ? List.of() : List.copyOf(components);
            coProductsAndScrap = coProductsAndScrap == null ? List.of() : List.copyOf(coProductsAndScrap);
            additionalCostLines = additionalCostLines == null ? List.of() : List.copyOf(additionalCostLines);
        }

        public BigDecimal resolvedFinishedQty() {
            if (finishedQty != null) {
                return finishedQty;
            }
            return manufacturedQty != null ? manufacturedQty : BigDecimal.ZERO;
        }

        public BigDecimal resolvedEffectiveUnitRate() {
            if (effectiveUnitRate != null) {
                return effectiveUnitRate;
            }
            return finishedUnitCost != null ? finishedUnitCost : BigDecimal.ZERO;
        }

        public BigDecimal resolvedFinishedTotalCost() {
            if (finishedTotalCost != null) {
                return finishedTotalCost;
            }
            return totalManufacturingCost != null ? totalManufacturingCost : BigDecimal.ZERO;
        }
    }

    // -------------------------------------------------------------------------
    // 4. Stock Summary & 12-Month Stock Item Monthly Summary
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockSummaryItemDto(
        UUID stockItemId,
        String stockItemName,
        UUID stockGroupId,
        String stockGroupName,
        String hsnSacCode,
        String uomSymbol,
        String costingMethod,
        BigDecimal openingQty,
        BigDecimal openingRate,
        BigDecimal openingValue,
        BigDecimal inwardQty,
        BigDecimal inwardValue,
        BigDecimal outwardQty,
        BigDecimal outwardValue,
        BigDecimal closingQty,
        BigDecimal closingRate,
        BigDecimal closingValue,
        BigDecimal consumptionValue,
        BigDecimal grossProfit,
        BigDecimal grossProfitPct,
        UUID stockCategoryId,
        String stockCategoryName,
        String marketValuationMethod,
        BigDecimal nrvUnitPrice,
        BigDecimal marketRate,
        BigDecimal marketValue,
        @JsonAlias("isNegativeStock") boolean negativeStock
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockSummaryGroupNodeDto(
        UUID stockGroupId,
        String stockGroupName,
        UUID parentStockGroupId,
        BigDecimal closingQty,
        BigDecimal openingValue,
        BigDecimal inwardValue,
        BigDecimal outwardValue,
        BigDecimal closingValue,
        BigDecimal consumptionValue,
        BigDecimal grossProfit,
        BigDecimal grossProfitPct
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockSummaryReportDto(
        LocalDate fromDate,
        LocalDate toDate,
        String valuationMethodOverride,
        List<StockSummaryGroupNodeDto> groups,
        List<StockSummaryItemDto> items,
        BigDecimal totalOpeningValue,
        BigDecimal totalInwardValue,
        BigDecimal totalOutwardValue,
        BigDecimal totalClosingQty,
        BigDecimal totalClosingValue,
        BigDecimal totalConsumptionValue,
        BigDecimal totalGrossProfit,
        BigDecimal totalGrossProfitPct,
        boolean includeOptional,
        boolean includeZero,
        boolean showProfit,
        String groupBy
    ) {
        public StockSummaryReportDto {
            groups = groups == null ? List.of() : List.copyOf(groups);
            items = items == null ? List.of() : List.copyOf(items);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockItemMonthlyBucketDto(
        String yearMonth,
        String monthLabel,
        LocalDate periodFrom,
        LocalDate periodTo,
        long voucherCount,
        BigDecimal openingQty,
        BigDecimal openingRate,
        BigDecimal openingValue,
        BigDecimal inwardQty,
        BigDecimal inwardValue,
        BigDecimal outwardQty,
        BigDecimal outwardValue,
        BigDecimal closingQty,
        BigDecimal closingRate,
        BigDecimal closingValue
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockItemMonthlyReportDto(
        UUID stockItemId,
        String stockItemName,
        String uomSymbol,
        String costingMethod,
        UUID godownId,
        LocalDate fromDate,
        LocalDate toDate,
        BigDecimal openingQty,
        BigDecimal openingRate,
        BigDecimal openingValue,
        BigDecimal totalInwardQty,
        BigDecimal totalInwardValue,
        BigDecimal totalOutwardQty,
        BigDecimal totalOutwardValue,
        BigDecimal closingQty,
        BigDecimal closingRate,
        BigDecimal closingValue,
        List<StockItemMonthlyBucketDto> months
    ) {
        public StockItemMonthlyReportDto {
            months = months == null ? List.of() : List.copyOf(months);
        }
    }

    // -------------------------------------------------------------------------
    // 5. Hierarchical Godown Summary
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GodownSummaryRowDto(
        UUID godownId,
        String godownName,
        UUID stockItemId,
        String stockItemName,
        String uomSymbol,
        BigDecimal closingQty,
        BigDecimal closingRate,
        BigDecimal closingValue,
        UUID parentGodownId,
        int depthLevel,
        BigDecimal openingQty,
        BigDecimal openingValue,
        BigDecimal inwardQty,
        BigDecimal inwardValue,
        BigDecimal outwardQty,
        BigDecimal outwardValue
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GodownHierarchyNodeDto(
        UUID godownId,
        String godownName,
        UUID parentGodownId,
        int depthLevel,
        boolean allowStorageOfMaterials,
        BigDecimal openingQty,
        BigDecimal openingValue,
        BigDecimal inwardQty,
        BigDecimal inwardValue,
        BigDecimal outwardQty,
        BigDecimal outwardValue,
        BigDecimal closingQty,
        BigDecimal closingValue,
        List<GodownHierarchyNodeDto> children
    ) {
        public GodownHierarchyNodeDto {
            children = children == null ? List.of() : List.copyOf(children);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GodownSummaryReportDto(
        LocalDate asOfDate,
        List<GodownSummaryRowDto> rows,
        BigDecimal totalClosingValue,
        LocalDate fromDate,
        List<GodownHierarchyNodeDto> godowns,
        BigDecimal totalOpeningValue,
        BigDecimal totalInwardValue,
        BigDecimal totalOutwardValue
    ) {
        public GodownSummaryReportDto {
            rows = rows == null ? List.of() : List.copyOf(rows);
            godowns = godowns == null ? List.of() : List.copyOf(godowns);
        }
    }

    // -------------------------------------------------------------------------
    // 6. Multi-Pivot Movement Analysis
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MovementAnalysisVoucherRowDto(
        UUID voucherId,
        LocalDate voucherDate,
        String voucherTypeName,
        String voucherNumber,
        String particulars,
        String movementDirection,
        BigDecimal quantity,
        BigDecimal rate,
        BigDecimal value,
        UUID stockItemId,
        String stockItemName
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MovementAnalysisGroupRowDto(
        UUID groupKeyId,
        String groupKeyName,
        String groupKind,
        String uomSymbol,
        BigDecimal inwardQty,
        BigDecimal inwardEffectiveRate,
        BigDecimal inwardValue,
        BigDecimal outwardQty,
        BigDecimal outwardEffectiveRate,
        BigDecimal outwardValue,
        long voucherCount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MovementAnalysisReportDto(
        UUID stockItemId,
        String stockItemName,
        String uomSymbol,
        LocalDate fromDate,
        LocalDate toDate,
        BigDecimal inwardQty,
        BigDecimal inwardValue,
        BigDecimal outwardQty,
        BigDecimal outwardValue,
        List<MovementAnalysisVoucherRowDto> movements,
        String groupBy,
        BigDecimal inwardEffectiveRate,
        BigDecimal outwardEffectiveRate,
        List<MovementAnalysisGroupRowDto> groupedRows
    ) {
        public MovementAnalysisReportDto {
            movements = movements == null ? List.of() : List.copyOf(movements);
            groupedRows = groupedRows == null ? List.of() : List.copyOf(groupedRows);
        }
    }

    // -------------------------------------------------------------------------
    // 7. Batch Ageing & Expiry Buckets
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BatchAgeingRowDto(
        UUID batchId,
        UUID stockItemId,
        String stockItemName,
        UUID godownId,
        String godownName,
        String batchName,
        LocalDate mfgDate,
        LocalDate expiryDate,
        Long daysToExpiry,
        @JsonProperty("isExpired") boolean isExpired,
        BigDecimal closingQty,
        BigDecimal closingValue,
        String expiryStatus
    ) {
        public String resolvedExpiryStatus() {
            if (expiryStatus != null && !expiryStatus.isBlank()) {
                return expiryStatus;
            }
            if (expiryDate == null) {
                return "NO_EXPIRY";
            }
            return isExpired ? "EXPIRED" : "FRESH";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BatchAgeingReportDto(
        LocalDate asOfDate,
        List<BatchAgeingRowDto> batches,
        int expiryThresholdDays,
        long expiredCount,
        long expiringSoonCount,
        long freshCount,
        long noExpiryCount
    ) {
        public BatchAgeingReportDto {
            batches = batches == null ? List.of() : List.copyOf(batches);
        }
    }

    // -------------------------------------------------------------------------
    // 8. Inventory Registers, Stock Category Summary & BOM Cost Estimation
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record InventoryRegisterMonthRowDto(
        String yearMonth,
        String monthLabel,
        LocalDate periodFrom,
        LocalDate periodTo,
        long voucherCount,
        BigDecimal inwardQty,
        BigDecimal inwardValue,
        BigDecimal outwardQty,
        BigDecimal outwardValue
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record InventoryRegisterVoucherRowDto(
        UUID voucherId,
        LocalDate voucherDate,
        String voucherTypeName,
        String voucherCategory,
        String persistedView,
        String voucherNumber,
        String partyName,
        String stockItemName,
        String godownName,
        String batchName,
        String trackingNo,
        BigDecimal inwardQty,
        BigDecimal inwardValue,
        BigDecimal outwardQty,
        BigDecimal outwardValue,
        BigDecimal bookQtyBefore,
        BigDecimal physicalCountedQty,
        BigDecimal varianceQty,
        BigDecimal varianceValue,
        String status,
        String narration
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record InventoryRegisterReportDto(
        String registerType,
        String title,
        LocalDate fromDate,
        LocalDate toDate,
        int voucherCount,
        BigDecimal totalInwardQty,
        BigDecimal totalInwardValue,
        BigDecimal totalOutwardQty,
        BigDecimal totalOutwardValue,
        BigDecimal totalVarianceQty,
        BigDecimal totalVarianceValue,
        List<InventoryRegisterMonthRowDto> monthlySummary,
        List<InventoryRegisterVoucherRowDto> vouchers
    ) {
        public InventoryRegisterReportDto {
            monthlySummary = monthlySummary == null ? List.of() : List.copyOf(monthlySummary);
            vouchers = vouchers == null ? List.of() : List.copyOf(vouchers);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockCategorySummaryRowDto(
        UUID stockCategoryId,
        String stockCategoryName,
        UUID parentStockCategoryId,
        int depthLevel,
        int itemCount,
        BigDecimal openingQty,
        BigDecimal openingValue,
        BigDecimal inwardQty,
        BigDecimal inwardValue,
        BigDecimal outwardQty,
        BigDecimal outwardValue,
        BigDecimal closingQty,
        BigDecimal closingValue
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockCategorySummaryReportDto(
        LocalDate fromDate,
        LocalDate toDate,
        String valuationMethodOverride,
        List<StockCategorySummaryRowDto> categories,
        List<StockSummaryItemDto> items,
        BigDecimal totalOpeningValue,
        BigDecimal totalInwardValue,
        BigDecimal totalOutwardValue,
        BigDecimal totalClosingQty,
        BigDecimal totalClosingValue
    ) {
        public StockCategorySummaryReportDto {
            categories = categories == null ? List.of() : List.copyOf(categories);
            items = items == null ? List.of() : List.copyOf(items);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BomCostEstimationRowDto(
        UUID bomId,
        String bomName,
        UUID stockItemId,
        String stockItemName,
        UUID stockGroupId,
        String stockGroupName,
        String uomSymbol,
        BigDecimal unitOfManufacture,
        BigDecimal estimatedQty,
        BigDecimal componentTotalCost,
        BigDecimal additionalCostTotal,
        BigDecimal scrapDeductionTotal,
        BigDecimal effectiveTotalCost,
        BigDecimal effectiveUnitCost,
        BigDecimal standardSellingPrice,
        BigDecimal estimatedMarginAmount,
        BigDecimal estimatedMarginPct,
        List<ManufacturingPreviewLineDto> components,
        List<ManufacturingPreviewLineDto> coProductsAndScrap,
        List<ManufacturingAdditionalCostLineDto> additionalCostLines
    ) {
        public BomCostEstimationRowDto {
            components = components == null ? List.of() : List.copyOf(components);
            coProductsAndScrap = coProductsAndScrap == null ? List.of() : List.copyOf(coProductsAndScrap);
            additionalCostLines = additionalCostLines == null ? List.of() : List.copyOf(additionalCostLines);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BomCostEstimationReportDto(
        LocalDate asOfDate,
        List<BomCostEstimationRowDto> estimations
    ) {
        public BomCostEstimationReportDto {
            estimations = estimations == null ? List.of() : List.copyOf(estimations);
        }
    }

    // -------------------------------------------------------------------------
    // 9. Full 360° Stock Query (GET /reports/stock-query)
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockQueryLastPartyTxDto(
        UUID voucherId,
        LocalDate voucherDate,
        String voucherTypeName,
        String voucherNumber,
        UUID partyLedgerId,
        String partyName,
        BigDecimal quantity,
        String uomSymbol,
        BigDecimal rate,
        BigDecimal discountPct,
        BigDecimal amount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockQueryGodownBatchRowDto(
        UUID godownId,
        String godownName,
        UUID batchId,
        String batchName,
        LocalDate mfgDate,
        LocalDate expiryDate,
        boolean expired,
        BigDecimal closingQty,
        BigDecimal closingRate,
        BigDecimal closingValue
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockQueryMovementRowDto(
        UUID voucherId,
        LocalDate voucherDate,
        String voucherTypeName,
        String voucherNumber,
        String particulars,
        String movementDirection,
        BigDecimal quantity,
        BigDecimal rate,
        BigDecimal value
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockQueryPendingOrderRowDto(
        UUID orderVoucherId,
        UUID orderAllocationId,
        String orderNo,
        LocalDate orderDate,
        LocalDate dueDate,
        String orderType,
        UUID partyLedgerId,
        String partyName,
        BigDecimal orderedQty,
        BigDecimal pendingQty,
        BigDecimal rate,
        BigDecimal pendingValue,
        String status
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockQueryAlternativeItemDto(
        UUID stockItemId,
        String stockItemName,
        String aliasCode,
        String partNo,
        String uomSymbol,
        BigDecimal closingQty,
        BigDecimal closingRate,
        BigDecimal closingValue,
        BigDecimal standardSellingPrice
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockQuery360ReportDto(
        UUID stockItemId,
        String stockItemName,
        String aliasCode,
        String partNo,
        UUID stockGroupId,
        String stockGroupName,
        UUID stockCategoryId,
        String stockCategoryName,
        String uomSymbol,
        String costingMethod,
        String hsnSacCode,
        BigDecimal gstRatePct,
        BigDecimal standardCost,
        BigDecimal standardSellingPrice,
        LocalDate fromDate,
        LocalDate toDate,
        BigDecimal openingQty,
        BigDecimal openingRate,
        BigDecimal openingValue,
        BigDecimal inwardQty,
        BigDecimal inwardValue,
        BigDecimal outwardQty,
        BigDecimal outwardValue,
        BigDecimal closingQty,
        BigDecimal closingRate,
        BigDecimal closingValue,
        LocalDate lastPurchaseDate,
        String lastPurchaseParty,
        BigDecimal lastPurchaseQty,
        BigDecimal lastPurchaseRate,
        LocalDate lastSalesDate,
        String lastSalesParty,
        BigDecimal lastSalesQty,
        BigDecimal lastSalesRate,
        StockQueryLastPartyTxDto lastPurchase,
        StockQueryLastPartyTxDto lastSale,
        List<StockQueryGodownBatchRowDto> godownBatchBreakup,
        List<StockQueryMovementRowDto> movements,
        String marketValuationMethod,
        BigDecimal nrvUnitPrice,
        LocalDate lastSaleDate,
        String lastSaleParty,
        BigDecimal lastSaleQty,
        BigDecimal lastSaleRate,
        BigDecimal pendingSalesOrderQty,
        BigDecimal pendingPurchaseOrderQty,
        BigDecimal availableToPromiseQty,
        List<StockQueryPendingOrderRowDto> pendingSalesOrders,
        List<StockQueryPendingOrderRowDto> pendingPurchaseOrders,
        List<StockQueryAlternativeItemDto> sameCategoryAlternatives,
        List<StockQueryGodownBatchRowDto> godownBreakup,
        List<StockQueryGodownBatchRowDto> batchBreakup
    ) {
        public StockQuery360ReportDto {
            godownBatchBreakup = godownBatchBreakup == null ? List.of() : List.copyOf(godownBatchBreakup);
            movements = movements == null ? List.of() : List.copyOf(movements);
            pendingSalesOrders = pendingSalesOrders == null ? List.of() : List.copyOf(pendingSalesOrders);
            pendingPurchaseOrders = pendingPurchaseOrders == null ? List.of() : List.copyOf(pendingPurchaseOrders);
            sameCategoryAlternatives = sameCategoryAlternatives == null
                ? List.of()
                : List.copyOf(sameCategoryAlternatives);
            godownBreakup = godownBreakup == null ? List.of() : List.copyOf(godownBreakup);
            batchBreakup = batchBreakup == null ? List.of() : List.copyOf(batchBreakup);
        }

        public List<StockQueryGodownBatchRowDto> effectiveGodownBreakup() {
            return !godownBreakup.isEmpty() ? godownBreakup : godownBatchBreakup;
        }

        public List<StockQueryGodownBatchRowDto> effectiveBatchBreakup() {
            return !batchBreakup.isEmpty() ? batchBreakup : godownBatchBreakup;
        }
    }
}
