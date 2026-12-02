package com.raster.moneycraft.inventory.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Exact string-decimal DTOs for Supply Chain (O2C/P2P), Physical Stock Verification,
 * Multi-BOM Manufacturing Preview, and 12-Method Inventory Valuation & Reporting.
 */
public final class SupplyChainReportDtos {

    private SupplyChainReportDtos() {
    }

    // -------------------------------------------------------------------------
    // 1. Physical Stock Verification Preview (GAP-W4-SRV-001)
    // -------------------------------------------------------------------------

    public record PhysicalStockPreviewLineInput(
        UUID stockItemId,
        UUID godownId,
        String batchName,
        @JsonAlias({"actualQty", "countedQty"}) String physicalCountedQty
    ) {
    }

    public record PhysicalStockPreviewRequest(
        LocalDate asOfDate,
        List<PhysicalStockPreviewLineInput> lines
    ) {
    }

    public record PhysicalStockPreviewLineDto(
        UUID stockItemId,
        String stockItemName,
        String uomSymbol,
        UUID godownId,
        String godownName,
        String batchName,
        String bookQtyBefore,
        String physicalCountedQty,
        String varianceQty,
        String adjustmentDirection,
        String effectiveDirection,
        String valuationRate,
        String unitCost,
        String varianceValue
    ) {
    }

    public record PhysicalStockPreviewResponse(
        LocalDate asOfDate,
        List<PhysicalStockPreviewLineDto> lines,
        String totalVarianceQty,
        String totalVarianceValue
    ) {
    }

    // -------------------------------------------------------------------------
    // 2. O2C / P2P Open Orders, Pre-Close & Bills Pending (GAP-W4-SRV-002)
    // -------------------------------------------------------------------------

    public record PrecloseOrderRequest(
        String precloseQty,
        String reason,
        LocalDate precloseDate,
        Long versionNo
    ) {
        public PrecloseOrderRequest(String precloseQty, String reason, LocalDate precloseDate) {
            this(precloseQty, reason, precloseDate, null);
        }
    }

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
        String orderedQty,
        String deliveredReceivedQty,
        String billedQty,
        String rejectedQty,
        String pendingQty,
        String trackingNo,
        String status,
        String rate,
        String discountPct,
        String preclosedQty,
        String precloseReason,
        LocalDate precloseDate,
        Instant preclosedAt,
        UUID preclosedBy,
        String pendingDeliverQty,
        String pendingBillQty,
        long overdueDays,
        String pendingValue,
        Long versionNo
    ) {
        public OpenOrderLineDto(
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
            String orderedQty,
            String deliveredReceivedQty,
            String billedQty,
            String rejectedQty,
            String pendingQty,
            String trackingNo,
            String status,
            String rate,
            String discountPct
        ) {
            this(
                orderVoucherId, orderAllocationId, orderNo, orderDate, dueDate, orderType,
                partyLedgerId, partyLedgerName, stockItemId, stockItemName, uomId, uomSymbol,
                orderedQty, deliveredReceivedQty, billedQty, rejectedQty, pendingQty,
                trackingNo, status, rate, discountPct,
                "0", null, null, null, null,
                pendingQty, pendingQty, 0L, "0.00", null
            );
        }
    }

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
        String deliveredQty,
        String billedQty,
        String rejectedQty,
        String pendingQty,
        String rate,
        String pendingValue,
        String category
    ) {
    }

    public record BillsPendingReportDto(
        String type,
        String side,
        LocalDate asOfDate,
        List<BillsPendingRowDto> rows,
        List<BillsPendingRowDto> goodsPendingRows,
        String totalPendingQty,
        String totalPendingValue
    ) {
    }

    // -------------------------------------------------------------------------
    // 3. Multi-BOM Manufacturing Preview (GAP-W4-SRV-004)
    // -------------------------------------------------------------------------

    public record ManufacturingAdditionalCostInput(
        UUID ledgerId,
        String description,
        @JsonAlias({"type"}) String calculationBasis,
        String rateOrAmount,
        String pct,
        String amount
    ) {
    }

    public record ManufacturingAdditionalCostLineDto(
        UUID ledgerId,
        String ledgerName,
        String description,
        String type,
        String calculationBasis,
        String rateOrAmount,
        String amount,
        String computedAmount
    ) {
    }

    public record ManufacturingPreviewRequest(
        UUID bomId,
        UUID finishedStockItemId,
        @JsonAlias({"manufacturedQty"}) String finishedQty,
        @JsonAlias({"targetGodownId"}) UUID godownId,
        LocalDate asOfDate,
        List<ManufacturingAdditionalCostInput> additionalCosts
    ) {
    }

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
        String requiredQty,
        String quantity,
        String unitRate,
        String rate,
        String amount,
        String costAllocationPct
    ) {
    }

    public record ManufacturingPreviewResponse(
        UUID bomId,
        String bomName,
        UUID finishedStockItemId,
        String finishedStockItemName,
        String finishedUomSymbol,
        String manufacturedQty,
        String finishedQty,
        List<ManufacturingPreviewLineDto> components,
        List<ManufacturingPreviewLineDto> coProductsAndScrap,
        List<ManufacturingAdditionalCostLineDto> additionalCostLines,
        String componentTotalCost,
        String scrapDeductionTotal,
        String additionalCostTotal,
        String totalManufacturingCost,
        String finishedTotalCost,
        String effectiveUnitRate,
        String finishedUnitCost
    ) {
        public ManufacturingPreviewResponse(
            UUID bomId,
            String bomName,
            UUID finishedStockItemId,
            String finishedStockItemName,
            String finishedUomSymbol,
            String manufacturedQty,
            String finishedQty,
            List<ManufacturingPreviewLineDto> components,
            List<ManufacturingPreviewLineDto> coProductsAndScrap,
            String componentTotalCost,
            String scrapDeductionTotal,
            String additionalCostTotal,
            String totalManufacturingCost,
            String finishedTotalCost,
            String effectiveUnitRate,
            String finishedUnitCost
        ) {
            this(
                bomId, bomName, finishedStockItemId, finishedStockItemName, finishedUomSymbol,
                manufacturedQty, finishedQty, components, coProductsAndScrap, List.of(),
                componentTotalCost, scrapDeductionTotal, additionalCostTotal,
                totalManufacturingCost, finishedTotalCost, effectiveUnitRate, finishedUnitCost
            );
        }
    }

    // -------------------------------------------------------------------------
    // 4. Stock Summary (COGS / GP / NRV / Basis) & Monthly Summary (GAP-W4-SRV-005, 006)
    // -------------------------------------------------------------------------

    public record StockSummaryItemDto(
        UUID stockItemId,
        String stockItemName,
        UUID stockGroupId,
        String stockGroupName,
        String hsnSacCode,
        String uomSymbol,
        String costingMethod,
        String openingQty,
        String openingRate,
        String openingValue,
        String inwardQty,
        String inwardValue,
        String outwardQty,
        String outwardValue,
        String closingQty,
        String closingRate,
        String closingValue,
        String consumptionValue,
        String grossProfit,
        String grossProfitPct,
        UUID stockCategoryId,
        String stockCategoryName,
        String marketValuationMethod,
        String nrvUnitPrice,
        String marketRate,
        String marketValue,
        boolean negativeStock,
        @JsonProperty("isNegativeStock") boolean isNegativeStock
    ) {
        public StockSummaryItemDto(
            UUID stockItemId,
            String stockItemName,
            UUID stockGroupId,
            String stockGroupName,
            String hsnSacCode,
            String uomSymbol,
            String costingMethod,
            String openingQty,
            String openingRate,
            String openingValue,
            String inwardQty,
            String inwardValue,
            String outwardQty,
            String outwardValue,
            String closingQty,
            String closingRate,
            String closingValue
        ) {
            this(
                stockItemId, stockItemName, stockGroupId, stockGroupName, hsnSacCode,
                uomSymbol, costingMethod, openingQty, openingRate, openingValue,
                inwardQty, inwardValue, outwardQty, outwardValue, closingQty, closingRate,
                closingValue, "0.00", "0.00", "0.00",
                null, null, "AVG_PRICE", null, "0.00", "0.00", false, false
            );
        }
    }

    public record StockSummaryGroupNodeDto(
        UUID stockGroupId,
        String stockGroupName,
        UUID parentStockGroupId,
        String closingQty,
        String openingValue,
        String inwardValue,
        String outwardValue,
        String closingValue,
        String consumptionValue,
        String grossProfit,
        String grossProfitPct
    ) {
        public StockSummaryGroupNodeDto(
            UUID stockGroupId,
            String stockGroupName,
            UUID parentStockGroupId,
            String closingQty,
            String openingValue,
            String inwardValue,
            String outwardValue,
            String closingValue
        ) {
            this(
                stockGroupId, stockGroupName, parentStockGroupId, closingQty,
                openingValue, inwardValue, outwardValue, closingValue,
                "0.00", "0.00", "0.00"
            );
        }
    }

    public record StockSummaryReportDto(
        LocalDate fromDate,
        LocalDate toDate,
        String valuationMethodOverride,
        List<StockSummaryGroupNodeDto> groups,
        List<StockSummaryItemDto> items,
        String totalOpeningValue,
        String totalInwardValue,
        String totalOutwardValue,
        String totalClosingQty,
        String totalClosingValue,
        String totalConsumptionValue,
        String totalGrossProfit,
        String totalGrossProfitPct,
        boolean includeOptional,
        boolean includeZero,
        boolean showProfit,
        String groupBy
    ) {
        public StockSummaryReportDto(
            LocalDate fromDate,
            LocalDate toDate,
            String valuationMethodOverride,
            List<StockSummaryGroupNodeDto> groups,
            List<StockSummaryItemDto> items,
            String totalOpeningValue,
            String totalInwardValue,
            String totalOutwardValue,
            String totalClosingQty,
            String totalClosingValue
        ) {
            this(
                fromDate, toDate, valuationMethodOverride, groups, items,
                totalOpeningValue, totalInwardValue, totalOutwardValue, totalClosingQty,
                totalClosingValue, "0.00", "0.00", "0.00", false, true, false, "GROUP"
            );
        }
    }

    public record StockItemMonthlyBucketDto(
        String yearMonth,
        String monthLabel,
        LocalDate periodFrom,
        LocalDate periodTo,
        long voucherCount,
        String openingQty,
        String openingRate,
        String openingValue,
        String inwardQty,
        String inwardValue,
        String outwardQty,
        String outwardValue,
        String closingQty,
        String closingRate,
        String closingValue
    ) {
    }

    public record StockItemMonthlyReportDto(
        UUID stockItemId,
        String stockItemName,
        String uomSymbol,
        String costingMethod,
        UUID godownId,
        LocalDate fromDate,
        LocalDate toDate,
        String openingQty,
        String openingRate,
        String openingValue,
        String totalInwardQty,
        String totalInwardValue,
        String totalOutwardQty,
        String totalOutwardValue,
        String closingQty,
        String closingRate,
        String closingValue,
        List<StockItemMonthlyBucketDto> months
    ) {
    }

    // -------------------------------------------------------------------------
    // 5. Hierarchical Godown Summary (GAP-W4-SRV-007)
    // -------------------------------------------------------------------------

    public record GodownSummaryRowDto(
        UUID godownId,
        String godownName,
        UUID stockItemId,
        String stockItemName,
        String uomSymbol,
        String closingQty,
        String closingRate,
        String closingValue,
        UUID parentGodownId,
        int depthLevel,
        String openingQty,
        String openingValue,
        String inwardQty,
        String inwardValue,
        String outwardQty,
        String outwardValue
    ) {
        public GodownSummaryRowDto(
            UUID godownId,
            String godownName,
            UUID stockItemId,
            String stockItemName,
            String uomSymbol,
            String closingQty,
            String closingRate,
            String closingValue
        ) {
            this(
                godownId, godownName, stockItemId, stockItemName, uomSymbol,
                closingQty, closingRate, closingValue,
                null, 0, "0", "0.00", "0", "0.00", "0", "0.00"
            );
        }
    }

    public record GodownHierarchyNodeDto(
        UUID godownId,
        String godownName,
        UUID parentGodownId,
        int depthLevel,
        boolean allowStorageOfMaterials,
        String openingQty,
        String openingValue,
        String inwardQty,
        String inwardValue,
        String outwardQty,
        String outwardValue,
        String closingQty,
        String closingValue,
        List<GodownHierarchyNodeDto> children
    ) {
    }

    public record GodownSummaryReportDto(
        LocalDate asOfDate,
        List<GodownSummaryRowDto> rows,
        String totalClosingValue,
        LocalDate fromDate,
        List<GodownHierarchyNodeDto> godowns,
        String totalOpeningValue,
        String totalInwardValue,
        String totalOutwardValue
    ) {
        public GodownSummaryReportDto(
            LocalDate asOfDate,
            List<GodownSummaryRowDto> rows,
            String totalClosingValue
        ) {
            this(asOfDate, rows, totalClosingValue, null, List.of(), "0.00", "0.00", "0.00");
        }
    }

    // -------------------------------------------------------------------------
    // 6. Multi-Pivot Movement Analysis (GAP-W4-SRV-007)
    // -------------------------------------------------------------------------

    public record MovementAnalysisVoucherRowDto(
        UUID voucherId,
        LocalDate voucherDate,
        String voucherTypeName,
        String voucherNumber,
        String particulars,
        String movementDirection,
        String quantity,
        String rate,
        String value,
        UUID stockItemId,
        String stockItemName
    ) {
        public MovementAnalysisVoucherRowDto(
            UUID voucherId,
            LocalDate voucherDate,
            String voucherTypeName,
            String voucherNumber,
            String particulars,
            String movementDirection,
            String quantity,
            String rate,
            String value
        ) {
            this(
                voucherId, voucherDate, voucherTypeName, voucherNumber, particulars,
                movementDirection, quantity, rate, value, null, null
            );
        }
    }

    public record MovementAnalysisGroupRowDto(
        UUID groupKeyId,
        String groupKeyName,
        String groupKind,
        String uomSymbol,
        String inwardQty,
        String inwardEffectiveRate,
        String inwardValue,
        String outwardQty,
        String outwardEffectiveRate,
        String outwardValue,
        long voucherCount
    ) {
    }

    public record MovementAnalysisReportDto(
        UUID stockItemId,
        String stockItemName,
        String uomSymbol,
        LocalDate fromDate,
        LocalDate toDate,
        String inwardQty,
        String inwardValue,
        String outwardQty,
        String outwardValue,
        List<MovementAnalysisVoucherRowDto> movements,
        String groupBy,
        String inwardEffectiveRate,
        String outwardEffectiveRate,
        List<MovementAnalysisGroupRowDto> groupedRows
    ) {
        public MovementAnalysisReportDto(
            UUID stockItemId,
            String stockItemName,
            String uomSymbol,
            LocalDate fromDate,
            LocalDate toDate,
            String inwardQty,
            String inwardValue,
            String outwardQty,
            String outwardValue,
            List<MovementAnalysisVoucherRowDto> movements
        ) {
            this(
                stockItemId, stockItemName, uomSymbol, fromDate, toDate,
                inwardQty, inwardValue, outwardQty, outwardValue, movements,
                "ITEM", "0.00", "0.00", List.of()
            );
        }
    }

    // -------------------------------------------------------------------------
    // 7. Batch Ageing & Expiry Buckets (GAP-W4-SRV-007)
    // -------------------------------------------------------------------------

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
        String closingQty,
        String closingValue,
        String expiryStatus
    ) {
        public BatchAgeingRowDto(
            UUID batchId,
            UUID stockItemId,
            String stockItemName,
            UUID godownId,
            String godownName,
            String batchName,
            LocalDate mfgDate,
            LocalDate expiryDate,
            Long daysToExpiry,
            boolean isExpired,
            String closingQty,
            String closingValue
        ) {
            this(
                batchId, stockItemId, stockItemName, godownId, godownName, batchName,
                mfgDate, expiryDate, daysToExpiry, isExpired, closingQty, closingValue,
                expiryDate == null ? "NO_EXPIRY" : (isExpired ? "EXPIRED" : "FRESH")
            );
        }
    }

    public record BatchAgeingReportDto(
        LocalDate asOfDate,
        List<BatchAgeingRowDto> batches,
        int expiryThresholdDays,
        long expiredCount,
        long expiringSoonCount,
        long freshCount,
        long noExpiryCount
    ) {
        public BatchAgeingReportDto(LocalDate asOfDate, List<BatchAgeingRowDto> batches) {
            this(asOfDate, batches, 30, 0L, 0L, 0L, 0L);
        }
    }

    // -------------------------------------------------------------------------
    // 8. Inventory Registers, Stock Category Summary & BOM Cost Estimation (GAP-W4-SRV-007)
    // -------------------------------------------------------------------------

    public record InventoryRegisterMonthRowDto(
        String yearMonth,
        String monthLabel,
        LocalDate periodFrom,
        LocalDate periodTo,
        long voucherCount,
        String inwardQty,
        String inwardValue,
        String outwardQty,
        String outwardValue
    ) {
    }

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
        String inwardQty,
        String inwardValue,
        String outwardQty,
        String outwardValue,
        String bookQtyBefore,
        String physicalCountedQty,
        String varianceQty,
        String varianceValue,
        String status,
        String narration
    ) {
    }

    public record InventoryRegisterReportDto(
        String registerType,
        String title,
        LocalDate fromDate,
        LocalDate toDate,
        int voucherCount,
        String totalInwardQty,
        String totalInwardValue,
        String totalOutwardQty,
        String totalOutwardValue,
        String totalVarianceQty,
        String totalVarianceValue,
        List<InventoryRegisterMonthRowDto> monthlySummary,
        List<InventoryRegisterVoucherRowDto> vouchers
    ) {
    }

    public record StockCategorySummaryRowDto(
        UUID stockCategoryId,
        String stockCategoryName,
        UUID parentStockCategoryId,
        int depthLevel,
        int itemCount,
        String openingQty,
        String openingValue,
        String inwardQty,
        String inwardValue,
        String outwardQty,
        String outwardValue,
        String closingQty,
        String closingValue
    ) {
    }

    public record StockCategorySummaryReportDto(
        LocalDate fromDate,
        LocalDate toDate,
        String valuationMethodOverride,
        List<StockCategorySummaryRowDto> categories,
        List<StockSummaryItemDto> items,
        String totalOpeningValue,
        String totalInwardValue,
        String totalOutwardValue,
        String totalClosingQty,
        String totalClosingValue
    ) {
    }

    public record BomCostEstimationRowDto(
        UUID bomId,
        String bomName,
        UUID stockItemId,
        String stockItemName,
        UUID stockGroupId,
        String stockGroupName,
        String uomSymbol,
        String unitOfManufacture,
        String estimatedQty,
        String componentTotalCost,
        String additionalCostTotal,
        String scrapDeductionTotal,
        String effectiveTotalCost,
        String effectiveUnitCost,
        String standardSellingPrice,
        String estimatedMarginAmount,
        String estimatedMarginPct,
        List<ManufacturingPreviewLineDto> components,
        List<ManufacturingPreviewLineDto> coProductsAndScrap,
        List<ManufacturingAdditionalCostLineDto> additionalCostLines
    ) {
    }

    public record BomCostEstimationReportDto(
        LocalDate asOfDate,
        List<BomCostEstimationRowDto> estimations
    ) {
    }
}
