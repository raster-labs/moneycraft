package com.raster.moneycraft.inventory.web;

import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.inventory.dto.SupplyChainReportDtos;
import com.raster.moneycraft.inventory.service.InventoryReportingService;
import com.raster.moneycraft.inventory.service.OrderPrecloseService;
import com.raster.moneycraft.inventory.service.ValuationService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for Supply Chain Order Lifecycle, Physical Stock & Manufacturing Previews,
 * Multi-Method Inventory Valuation, and Wave 4 Inventory Books & Statements.
 */
@RestController
@RequestMapping("/api/v1/companies/{companyId}")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class InventorySupplyChainController {

    private final ValuationService valuationService;
    private final OrderPrecloseService orderPrecloseService;
    private final InventoryReportingService inventoryReportingService;
    private final RbacAuthorizationService rbacGuard;

    public InventorySupplyChainController(
        ValuationService valuationService,
        OrderPrecloseService orderPrecloseService,
        InventoryReportingService inventoryReportingService,
        RbacAuthorizationService rbacGuard
    ) {
        this.valuationService = valuationService;
        this.orderPrecloseService = orderPrecloseService;
        this.inventoryReportingService = inventoryReportingService;
        this.rbacGuard = rbacGuard;
    }

    @GetMapping("/orders/open")
    public List<SupplyChainReportDtos.OpenOrderLineDto> listOpenOrders(
        @PathVariable("companyId") UUID companyId,
        @RequestParam(value = "orderType", required = false) String orderType,
        @RequestParam(value = "partyLedgerId", required = false) UUID partyLedgerId,
        @RequestParam(value = "statusFilter", required = false) String statusFilter,
        @RequestParam(value = "stockGroupId", required = false) UUID stockGroupId,
        @RequestParam(value = "stockItemId", required = false) UUID stockItemId,
        @RequestParam(value = "asOfDate", required = false) LocalDate asOfDate
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        return valuationService.listOpenOrders(
            principal,
            companyId,
            orderType,
            partyLedgerId,
            statusFilter,
            stockGroupId,
            stockItemId,
            asOfDate
        );
    }

    @PostMapping("/orders/{orderAllocationId}/preclose")
    public ResponseEntity<SupplyChainReportDtos.OpenOrderLineDto> precloseOrder(
        @PathVariable("companyId") UUID companyId,
        @PathVariable("orderAllocationId") UUID orderAllocationId,
        @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatchHeader,
        @RequestBody SupplyChainReportDtos.PrecloseOrderRequest request
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        SupplyChainReportDtos.OpenOrderLineDto updated = orderPrecloseService.precloseOrder(
            principal,
            companyId,
            orderAllocationId,
            ifMatchHeader,
            request
        );
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
        if (updated.versionNo() != null) {
            builder.eTag("v" + updated.versionNo());
        }
        return builder.body(updated);
    }

    @PostMapping("/vouchers/physical-stock-preview")
    public SupplyChainReportDtos.PhysicalStockPreviewResponse previewPhysicalStock(
        @PathVariable("companyId") UUID companyId,
        @RequestBody SupplyChainReportDtos.PhysicalStockPreviewRequest request
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        return inventoryReportingService.previewPhysicalStock(principal, companyId, request);
    }

    @PostMapping("/vouchers/manufacturing-preview")
    public SupplyChainReportDtos.ManufacturingPreviewResponse previewManufacturing(
        @PathVariable("companyId") UUID companyId,
        @RequestBody SupplyChainReportDtos.ManufacturingPreviewRequest request
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        return valuationService.previewManufacturing(principal, companyId, request);
    }

    @GetMapping("/reports/bills-pending")
    public SupplyChainReportDtos.BillsPendingReportDto getBillsPending(
        @PathVariable("companyId") UUID companyId,
        @RequestParam(value = "type", required = false) String type,
        @RequestParam(value = "side", required = false) String side,
        @RequestParam(value = "asOfDate", required = false) LocalDate asOfDate,
        @RequestParam(value = "partyLedgerId", required = false) UUID partyLedgerId
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        return inventoryReportingService.getBillsPending(
            principal,
            companyId,
            type,
            side,
            asOfDate,
            partyLedgerId
        );
    }

    @GetMapping("/reports/stock-summary")
    public SupplyChainReportDtos.StockSummaryReportDto getStockSummary(
        @PathVariable("companyId") UUID companyId,
        @RequestParam(value = "fromDate", required = false) LocalDate fromDate,
        @RequestParam(value = "toDate", required = false) LocalDate toDate,
        @RequestParam(value = "stockGroupId", required = false) UUID stockGroupId,
        @RequestParam(value = "valuationMethodOverride", required = false) String valuationMethodOverride,
        @RequestParam(value = "includeOptional", defaultValue = "false") boolean includeOptional,
        @RequestParam(value = "includeZero", defaultValue = "true") boolean includeZero,
        @RequestParam(value = "showProfit", defaultValue = "false") boolean showProfit,
        @RequestParam(value = "groupBy", required = false) String groupBy
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        return valuationService.getStockSummary(
            principal,
            companyId,
            fromDate,
            toDate,
            stockGroupId,
            valuationMethodOverride,
            includeOptional,
            includeZero,
            showProfit,
            groupBy
        );
    }

    @GetMapping("/reports/stock-item-monthly")
    public SupplyChainReportDtos.StockItemMonthlyReportDto getStockItemMonthly(
        @PathVariable("companyId") UUID companyId,
        @RequestParam("stockItemId") UUID stockItemId,
        @RequestParam(value = "fromDate", required = false) LocalDate fromDate,
        @RequestParam(value = "toDate", required = false) LocalDate toDate,
        @RequestParam(value = "godownId", required = false) UUID godownId,
        @RequestParam(value = "valuationMethod", required = false) String valuationMethod,
        @RequestParam(value = "valuationMethodOverride", required = false) String valuationMethodOverride,
        @RequestParam(value = "includeOptional", defaultValue = "false") boolean includeOptional
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        String effectiveMethod = valuationMethod != null && !valuationMethod.isBlank()
            ? valuationMethod
            : valuationMethodOverride;
        return inventoryReportingService.getStockItemMonthly(
            principal,
            companyId,
            stockItemId,
            fromDate,
            toDate,
            godownId,
            effectiveMethod,
            includeOptional
        );
    }

    @GetMapping("/reports/godown-summary")
    public SupplyChainReportDtos.GodownSummaryReportDto getGodownSummary(
        @PathVariable("companyId") UUID companyId,
        @RequestParam(value = "godownId", required = false) UUID godownId,
        @RequestParam(value = "fromDate", required = false) LocalDate fromDate,
        @RequestParam(value = "asOfDate", required = false) LocalDate asOfDate,
        @RequestParam(value = "toDate", required = false) LocalDate toDate
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        LocalDate effectiveAsOf = asOfDate != null ? asOfDate : toDate;
        return valuationService.getGodownSummary(principal, companyId, godownId, fromDate, effectiveAsOf);
    }

    @GetMapping("/reports/movement-analysis")
    public SupplyChainReportDtos.MovementAnalysisReportDto getMovementAnalysis(
        @PathVariable("companyId") UUID companyId,
        @RequestParam(value = "groupBy", required = false) String groupBy,
        @RequestParam(value = "stockItemId", required = false) UUID stockItemId,
        @RequestParam(value = "stockGroupId", required = false) UUID stockGroupId,
        @RequestParam(value = "partyLedgerId", required = false) UUID partyLedgerId,
        @RequestParam(value = "fromDate", required = false) LocalDate fromDate,
        @RequestParam(value = "toDate", required = false) LocalDate toDate
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        return valuationService.getMovementAnalysis(
            principal,
            companyId,
            groupBy,
            stockItemId,
            stockGroupId,
            partyLedgerId,
            fromDate,
            toDate
        );
    }

    @GetMapping("/reports/batch-ageing")
    public SupplyChainReportDtos.BatchAgeingReportDto getBatchAgeing(
        @PathVariable("companyId") UUID companyId,
        @RequestParam(value = "stockItemId", required = false) UUID stockItemId,
        @RequestParam(value = "asOfDate", required = false) LocalDate asOfDate,
        @RequestParam(value = "expiryThresholdDays", required = false) Integer expiryThresholdDays,
        @RequestParam(value = "expiringWithinDays", required = false) Integer expiringWithinDays
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        Integer effectiveThreshold = expiryThresholdDays != null ? expiryThresholdDays : expiringWithinDays;
        return valuationService.getBatchAgeing(principal, companyId, stockItemId, asOfDate, effectiveThreshold);
    }

    @GetMapping("/reports/inventory-registers")
    public SupplyChainReportDtos.InventoryRegisterReportDto getInventoryRegisters(
        @PathVariable("companyId") UUID companyId,
        @RequestParam(value = "type", required = false) String type,
        @RequestParam(value = "registerType", required = false) String registerType,
        @RequestParam(value = "fromDate", required = false) LocalDate fromDate,
        @RequestParam(value = "toDate", required = false) LocalDate toDate
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        String effectiveType = type != null && !type.isBlank() ? type : registerType;
        return inventoryReportingService.getInventoryRegisters(
            principal,
            companyId,
            effectiveType,
            fromDate,
            toDate
        );
    }

    @GetMapping("/reports/stock-category-summary")
    public SupplyChainReportDtos.StockCategorySummaryReportDto getStockCategorySummary(
        @PathVariable("companyId") UUID companyId,
        @RequestParam(value = "stockCategoryId", required = false) UUID stockCategoryId,
        @RequestParam(value = "fromDate", required = false) LocalDate fromDate,
        @RequestParam(value = "toDate", required = false) LocalDate toDate,
        @RequestParam(value = "valuationMethodOverride", required = false) String valuationMethodOverride
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        return inventoryReportingService.getStockCategorySummary(
            principal,
            companyId,
            stockCategoryId,
            fromDate,
            toDate,
            valuationMethodOverride
        );
    }

    @GetMapping("/reports/bom-cost-estimation")
    public SupplyChainReportDtos.BomCostEstimationReportDto getBomCostEstimation(
        @PathVariable("companyId") UUID companyId,
        @RequestParam(value = "bomId", required = false) UUID bomId,
        @RequestParam(value = "stockItemId", required = false) UUID stockItemId,
        @RequestParam(value = "stockGroupId", required = false) UUID stockGroupId,
        @RequestParam(value = "quantity", required = false) String quantity,
        @RequestParam(value = "asOfDate", required = false) LocalDate asOfDate
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        return inventoryReportingService.getBomCostEstimation(
            principal,
            companyId,
            bomId,
            stockItemId,
            stockGroupId,
            quantity,
            asOfDate
        );
    }
}
