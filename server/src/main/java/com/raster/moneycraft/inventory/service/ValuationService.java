package com.raster.moneycraft.inventory.service;

import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.inventory.dto.InventoryMasterDtos;
import com.raster.moneycraft.inventory.dto.SupplyChainReportDtos;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Dynamic 12-method high-precision inventory valuation engine (MathContext.DECIMAL128),
 * Market Valuation / NRV evaluator, O2C/P2P open-order tracker, Multi-BOM manufacturing preview,
 * and supply-chain reporting service.
 */
@Service
public class ValuationService {

    public static final Set<String> VALID_COSTING_METHODS = Set.of(
        "AVG_COST",
        "AVG_COST_MONTHLY",
        "FIFO",
        "FIFO_ANNUAL",
        "FIFO_PERPETUAL",
        "LIFO",
        "LIFO_ANNUAL",
        "LIFO_PERPETUAL",
        "LAST_PURCHASE_COST",
        "STD_COST",
        "STANDARD_COST",
        "AT_ZERO_COST"
    );

    public static final Set<String> VALID_VALUATION_OVERRIDES = Set.of(
        "AVG_COST",
        "AVG_COST_MONTHLY",
        "FIFO",
        "FIFO_ANNUAL",
        "FIFO_PERPETUAL",
        "LIFO",
        "LIFO_ANNUAL",
        "LIFO_PERPETUAL",
        "LAST_PURCHASE_COST",
        "STD_COST",
        "STANDARD_COST",
        "AT_ZERO_COST",
        "LOWER_OF_COST_OR_NRV",
        "MARK_TO_MARKET",
        "AVG_PRICE",
        "LAST_SALE_PRICE",
        "STD_PRICE",
        "STD_SELLING_PRICE",
        "AT_ZERO_PRICE"
    );

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final MathContext HIGH_PREC = MathContext.DECIMAL128;

    private final JdbcTemplate businessJdbcTemplate;
    private final CompanyMasterSequenceHelper sequenceHelper;
    private final RbacAuthorizationService rbacGuard;
    private final ObjectMapper objectMapper;

    public ValuationService(
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        CompanyMasterSequenceHelper sequenceHelper,
        RbacAuthorizationService rbacGuard,
        ObjectMapper objectMapper
    ) {
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.sequenceHelper = sequenceHelper;
        this.rbacGuard = rbacGuard;
        this.objectMapper = objectMapper;
    }

    /**
     * Converts a quantity expressed in {@code lineUomId} to the stock item's {@code baseUomId}
     * supporting Simple, Alternate (numerator/denominator), and Compound (first/second) UOMs.
     */
    public BigDecimal convertToBaseUom(
        BigDecimal qty,
        UUID lineUomId,
        ItemValuationMeta item,
        Map<UUID, UomConversionMeta> uomsById
    ) {
        if (qty == null || qty.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO;
        }
        if (lineUomId == null || lineUomId.equals(item.baseUomId())) {
            return qty.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().scale() < 0
                ? new BigDecimal(qty.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString())
                : qty.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros();
        }
        if (item.alternateUomId() != null
            && lineUomId.equals(item.alternateUomId())
            && item.conversionNumerator() != null
            && item.conversionDenominator() != null
            && item.conversionDenominator().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal converted = qty.multiply(item.conversionNumerator(), HIGH_PREC)
                .divide(item.conversionDenominator(), 6, RoundingMode.HALF_UP);
            return normalizeQtyScale6(converted);
        }

        UomConversionMeta lineUom = uomsById.get(lineUomId);
        UomConversionMeta baseUom = uomsById.get(item.baseUomId());
        if (lineUom != null && "COMPOUND".equals(lineUom.uomType()) && lineUom.conversionFactor() != null) {
            if (item.baseUomId().equals(lineUom.secondUomId())) {
                return normalizeQtyScale6(qty.multiply(lineUom.conversionFactor(), HIGH_PREC));
            }
            if (item.baseUomId().equals(lineUom.firstUomId())) {
                return normalizeQtyScale6(qty);
            }
        }
        if (baseUom != null && "COMPOUND".equals(baseUom.uomType()) && baseUom.conversionFactor() != null) {
            if (lineUomId.equals(baseUom.secondUomId())) {
                return normalizeQtyScale6(qty.divide(baseUom.conversionFactor(), 6, RoundingMode.HALF_UP));
            }
            if (lineUomId.equals(baseUom.firstUomId())) {
                return normalizeQtyScale6(qty);
            }
        }
        return normalizeQtyScale6(qty);
    }

    /**
     * Rebuilds persisted {@code mc_stock_cost_layer} rows for the given stock items inside the
     * active business transaction so chronological FIFO/LIFO/opening layers stay 100% free of
     * back-dated or voucher-alteration drift.
     */
    @Transactional(transactionManager = "transactionManager", propagation = Propagation.MANDATORY)
    public void syncCostLayersForItems(UUID companyId, Set<UUID> stockItemIds) {
        if (stockItemIds == null || stockItemIds.isEmpty()) {
            return;
        }
        CompanyMasterSequenceHelper.CompanyCurrencyMeta meta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        int currencyScale = meta.currencyScale();
        LocalDate booksFrom = sequenceHelper.readBooksBeginningFrom(companyId);
        Map<UUID, UomConversionMeta> uoms = loadCompanyUoms(companyId);

        List<UUID> sortedIds = stockItemIds.stream()
            .sorted(Comparator.comparing(UUID::toString))
            .toList();

        for (UUID itemId : sortedIds) {
            ItemValuationMeta item = loadSingleItemMeta(companyId, itemId);
            if (item == null) {
                continue;
            }
            businessJdbcTemplate.update(
                "DELETE FROM mc_stock_cost_layer WHERE company_id = ? AND stock_item_id = ?",
                companyId,
                itemId
            );

            List<RawMovement> rawMovements = loadActiveMovementsForItem(companyId, itemId, null);
            List<EffectiveMovement> effective = buildEffectiveMovements(rawMovements, item, uoms, null);

            List<MutableLayer> layers = buildSimulatedLayers(
                item,
                booksFrom,
                effective,
                "FIFO_PERPETUAL",
                currencyScale
            );

            UUID openingGodownId = findOpeningGodownId(companyId, itemId);
            UUID openingBatchId = findOpeningBatchId(companyId, itemId);

            long seqNo = 1L;
            for (MutableLayer layer : layers) {
                if (layer.inwardQty.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                BigDecimal inQty = normalizeQtyScale6(layer.inwardQty);
                BigDecimal remQty = normalizeQtyScale6(layer.remainingQty.max(BigDecimal.ZERO).min(inQty));
                BigDecimal inVal = normalizeValScale6(layer.inwardValue.max(BigDecimal.ZERO));
                BigDecimal remVal = normalizeValScale6(layer.remainingValue.max(BigDecimal.ZERO));
                BigDecimal unitHigh = layer.unitCostHighPrec.max(BigDecimal.ZERO)
                    .setScale(18, RoundingMode.HALF_UP)
                    .stripTrailingZeros();
                if (unitHigh.scale() < 0) {
                    unitHigh = new BigDecimal(unitHigh.toPlainString());
                }
                boolean exhausted = remQty.compareTo(BigDecimal.ZERO) == 0;

                businessJdbcTemplate.update(
                    """
                    INSERT INTO mc_stock_cost_layer (
                        id, company_id, stock_item_id, godown_id, stock_batch_id,
                        source_journal_id, source_allocation_id, layer_date, layer_seq,
                        inward_qty, remaining_qty, inward_value, remaining_value,
                        unit_cost_high_prec, is_opening_layer, exhausted
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    UUID.randomUUID(),
                    companyId,
                    itemId,
                    layer.isOpening ? openingGodownId : layer.godownId,
                    layer.isOpening ? openingBatchId : layer.stockBatchId,
                    layer.sourceJournalId,
                    layer.sourceAllocationId,
                    layer.layerDate,
                    seqNo,
                    inQty,
                    remQty,
                    inVal,
                    remVal,
                    unitHigh,
                    layer.isOpening,
                    exhausted
                );
                seqNo++;
            }
        }
    }

    public SupplyChainReportDtos.StockSummaryReportDto getStockSummary(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawFromDate,
        LocalDate rawToDate,
        UUID stockGroupId,
        String valuationMethodOverride
    ) {
        return getStockSummary(
            principal,
            companyId,
            rawFromDate,
            rawToDate,
            stockGroupId,
            valuationMethodOverride,
            false,
            true,
            false,
            "GROUP"
        );
    }

    public SupplyChainReportDtos.StockSummaryReportDto getStockSummary(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawFromDate,
        LocalDate rawToDate,
        UUID stockGroupId,
        String valuationMethodOverride,
        boolean includeOptional,
        boolean includeZero,
        boolean showProfit,
        String rawGroupBy
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        String methodOverride = normalizeOptionalMethodOverride(valuationMethodOverride);
        String groupBy = normalizeStockSummaryGroupBy(rawGroupBy);
        CompanyMasterSequenceHelper.CompanyCurrencyMeta companyMeta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        int scale = companyMeta.currencyScale();
        LocalDate booksFrom = sequenceHelper.readBooksBeginningFrom(companyId);
        LocalDate fromDate = rawFromDate != null ? rawFromDate : booksFrom;
        LocalDate toDate = rawToDate != null ? rawToDate : LocalDate.of(2099, 12, 31);
        if (toDate.isBefore(fromDate)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-INVALID-DATE-RANGE",
                "Invalid Report Date Range",
                "toDate must be on or after fromDate."
            );
        }

        Map<UUID, UomConversionMeta> uoms = loadCompanyUoms(companyId);
        List<GroupRow> allGroups = "CATEGORY".equals(groupBy)
            ? loadStockCategoriesAsGroupRows(companyId)
            : loadStockGroups(companyId);
        Set<UUID> allowedGroupIds = "CATEGORY".equals(groupBy)
            ? Set.of()
            : resolveSubtreeGroupIds(allGroups, stockGroupId);
        List<ItemValuationMeta> items = loadActiveItems(
            companyId,
            (stockGroupId == null || "CATEGORY".equals(groupBy)) ? null : allowedGroupIds
        );
        Map<UUID, List<RawMovement>> movementsByItem = loadAllActiveMovementsUpTo(companyId, toDate, includeOptional);

        List<SupplyChainReportDtos.StockSummaryItemDto> itemRows = new ArrayList<>();
        Map<UUID, GroupAccumulator> groupTotals = new LinkedHashMap<>();
        for (GroupRow g : allGroups) {
            if (stockGroupId == null || "CATEGORY".equals(groupBy) || allowedGroupIds.contains(g.id())) {
                groupTotals.put(g.id(), new GroupAccumulator(g));
            }
        }

        BigDecimal totalOpeningVal = BigDecimal.ZERO;
        BigDecimal totalInwardVal = BigDecimal.ZERO;
        BigDecimal totalOutwardVal = BigDecimal.ZERO;
        BigDecimal totalClosingQty = BigDecimal.ZERO;
        BigDecimal totalClosingVal = BigDecimal.ZERO;
        BigDecimal totalConsumptionVal = BigDecimal.ZERO;
        BigDecimal totalGrossProfit = BigDecimal.ZERO;

        for (ItemValuationMeta item : items) {
            String effectiveMethod = methodOverride != null ? methodOverride : item.costingMethod();
            List<RawMovement> itemRaw = movementsByItem.getOrDefault(item.id(), List.of());
            PeriodValuationResult val = evaluateItemOverPeriod(
                item,
                booksFrom,
                fromDate,
                toDate,
                effectiveMethod,
                scale,
                itemRaw,
                uoms
            );

            boolean allZero = val.openingQty().compareTo(BigDecimal.ZERO) == 0
                && val.inwardQty().compareTo(BigDecimal.ZERO) == 0
                && val.outwardQty().compareTo(BigDecimal.ZERO) == 0
                && val.closingQty().compareTo(BigDecimal.ZERO) == 0;
            if (!includeZero && allZero) {
                continue;
            }

            BigDecimal consumptionVal = val.openingValue()
                .add(val.inwardValue())
                .subtract(val.closingValue())
                .setScale(scale, RoundingMode.HALF_UP);
            BigDecimal grossProfit = val.outwardValue()
                .subtract(consumptionVal)
                .setScale(scale, RoundingMode.HALF_UP);
            BigDecimal grossProfitPct = computeGrossProfitPct(grossProfit, val.outwardValue());

            List<EffectiveMovement> closeEff = buildEffectiveMovements(itemRaw, item, uoms, toDate);
            BigDecimal marketRateHigh = evaluateMarketUnitRate(item, closeEff, null);
            BigDecimal marketRate = marketRateHigh.setScale(scale, RoundingMode.HALF_UP);
            BigDecimal marketValue = val.closingQty().multiply(marketRateHigh, HIGH_PREC)
                .setScale(scale, RoundingMode.HALF_UP);
            boolean negStock = val.closingQty().compareTo(BigDecimal.ZERO) < 0;

            itemRows.add(new SupplyChainReportDtos.StockSummaryItemDto(
                item.id(),
                item.name(),
                item.stockGroupId(),
                item.stockGroupName(),
                item.hsnSacCode(),
                item.baseUomSymbol(),
                effectiveMethod,
                ExactMoneyValidator.formatPlainDecimal(val.openingQty()),
                ExactMoneyValidator.formatExactScale(val.openingRate(), scale),
                ExactMoneyValidator.formatExactScale(val.openingValue(), scale),
                ExactMoneyValidator.formatPlainDecimal(val.inwardQty()),
                ExactMoneyValidator.formatExactScale(val.inwardValue(), scale),
                ExactMoneyValidator.formatPlainDecimal(val.outwardQty()),
                ExactMoneyValidator.formatExactScale(val.outwardValue(), scale),
                ExactMoneyValidator.formatPlainDecimal(val.closingQty()),
                ExactMoneyValidator.formatExactScale(val.closingRate(), scale),
                ExactMoneyValidator.formatExactScale(val.closingValue(), scale),
                ExactMoneyValidator.formatExactScale(consumptionVal, scale),
                ExactMoneyValidator.formatExactScale(grossProfit, scale),
                ExactMoneyValidator.formatExactScale(grossProfitPct, 2),
                item.stockCategoryId(),
                item.stockCategoryName(),
                item.marketValuationMethod(),
                item.nrvUnitPrice() == null ? null : ExactMoneyValidator.formatPlainDecimal(item.nrvUnitPrice()),
                ExactMoneyValidator.formatExactScale(marketRate, scale),
                ExactMoneyValidator.formatExactScale(marketValue, scale),
                negStock,
                negStock
            ));

            totalOpeningVal = totalOpeningVal.add(val.openingValue());
            totalInwardVal = totalInwardVal.add(val.inwardValue());
            totalOutwardVal = totalOutwardVal.add(val.outwardValue());
            totalClosingQty = totalClosingQty.add(val.closingQty());
            totalClosingVal = totalClosingVal.add(val.closingValue());
            totalConsumptionVal = totalConsumptionVal.add(consumptionVal);
            totalGrossProfit = totalGrossProfit.add(grossProfit);

            // Roll up values along parent group or category hierarchy
            UUID gCursor = "CATEGORY".equals(groupBy) ? item.stockCategoryId() : item.stockGroupId();
            Set<UUID> visited = new HashSet<>();
            while (gCursor != null && visited.add(gCursor)) {
                GroupAccumulator acc = groupTotals.get(gCursor);
                if (acc == null) {
                    break;
                }
                acc.closingQty = acc.closingQty.add(val.closingQty());
                acc.openingValue = acc.openingValue.add(val.openingValue());
                acc.inwardValue = acc.inwardValue.add(val.inwardValue());
                acc.outwardValue = acc.outwardValue.add(val.outwardValue());
                acc.closingValue = acc.closingValue.add(val.closingValue());
                acc.consumptionValue = acc.consumptionValue.add(consumptionVal);
                acc.grossProfit = acc.grossProfit.add(grossProfit);
                gCursor = acc.group.parentStockGroupId();
            }
        }

        List<SupplyChainReportDtos.StockSummaryGroupNodeDto> groupNodes = groupTotals.values().stream()
            .map(acc -> new SupplyChainReportDtos.StockSummaryGroupNodeDto(
                acc.group.id(),
                acc.group.name(),
                acc.group.parentStockGroupId(),
                acc.group.shouldAddQty() ? ExactMoneyValidator.formatPlainDecimal(acc.closingQty) : null,
                ExactMoneyValidator.formatExactScale(acc.openingValue, scale),
                ExactMoneyValidator.formatExactScale(acc.inwardValue, scale),
                ExactMoneyValidator.formatExactScale(acc.outwardValue, scale),
                ExactMoneyValidator.formatExactScale(acc.closingValue, scale),
                ExactMoneyValidator.formatExactScale(acc.consumptionValue, scale),
                ExactMoneyValidator.formatExactScale(acc.grossProfit, scale),
                ExactMoneyValidator.formatExactScale(computeGrossProfitPct(acc.grossProfit, acc.outwardValue), 2)
            ))
            .toList();

        BigDecimal totalGrossProfitPct = computeGrossProfitPct(totalGrossProfit, totalOutwardVal);

        return new SupplyChainReportDtos.StockSummaryReportDto(
            fromDate,
            rawToDate,
            methodOverride,
            groupNodes,
            itemRows,
            ExactMoneyValidator.formatExactScale(totalOpeningVal, scale),
            ExactMoneyValidator.formatExactScale(totalInwardVal, scale),
            ExactMoneyValidator.formatExactScale(totalOutwardVal, scale),
            ExactMoneyValidator.formatPlainDecimal(totalClosingQty),
            ExactMoneyValidator.formatExactScale(totalClosingVal, scale),
            ExactMoneyValidator.formatExactScale(totalConsumptionVal, scale),
            ExactMoneyValidator.formatExactScale(totalGrossProfit, scale),
            ExactMoneyValidator.formatExactScale(totalGrossProfitPct, 2),
            includeOptional,
            includeZero,
            showProfit,
            groupBy
        );
    }

    static BigDecimal computeGrossProfitPct(BigDecimal grossProfit, BigDecimal outwardValue) {
        if (outwardValue == null || outwardValue.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return grossProfit.multiply(HUNDRED, HIGH_PREC)
            .divide(outwardValue, 2, RoundingMode.HALF_UP);
    }

    private static String normalizeStockSummaryGroupBy(String rawGroupBy) {
        if (rawGroupBy == null || rawGroupBy.isBlank()) {
            return "GROUP";
        }
        String norm = rawGroupBy.trim().toUpperCase(Locale.ROOT);
        if (!"GROUP".equals(norm) && !"ITEM".equals(norm) && !"CATEGORY".equals(norm)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-INVALID-GROUP-BY",
                "Invalid Stock Summary Group By",
                "groupBy must be GROUP, ITEM, or CATEGORY."
            );
        }
        return norm;
    }

    public SupplyChainReportDtos.GodownSummaryReportDto getGodownSummary(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID godownId,
        LocalDate rawAsOfDate
    ) {
        return getGodownSummary(principal, companyId, godownId, null, rawAsOfDate);
    }

    public SupplyChainReportDtos.GodownSummaryReportDto getGodownSummary(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID godownId,
        LocalDate rawFromDate,
        LocalDate rawAsOfDate
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        CompanyMasterSequenceHelper.CompanyCurrencyMeta companyMeta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        int scale = companyMeta.currencyScale();
        LocalDate booksFrom = sequenceHelper.readBooksBeginningFrom(companyId);
        LocalDate fromDate = rawFromDate != null ? rawFromDate : booksFrom;
        LocalDate asOfDate = rawAsOfDate != null ? rawAsOfDate : LocalDate.of(2099, 12, 31);

        Map<UUID, UomConversionMeta> uoms = loadCompanyUoms(companyId);
        List<ItemValuationMeta> items = loadActiveItems(companyId, null);
        Map<UUID, ItemValuationMeta> itemsById = new LinkedHashMap<>();
        for (ItemValuationMeta item : items) {
            itemsById.put(item.id(), item);
        }

        List<GodownMetaRow> allGodowns = loadAllGodownMeta(companyId);
        Map<UUID, GodownMetaRow> godownById = new LinkedHashMap<>();
        for (GodownMetaRow gm : allGodowns) {
            godownById.put(gm.id(), gm);
        }
        Set<UUID> allowedGodowns = resolveSubtreeGodownIdsFromMeta(allGodowns, godownId);

        Map<UUID, PointValuation> itemValuations = new HashMap<>();
        Map<UUID, List<RawMovement>> movementsByItem = loadAllActiveMovementsUpTo(companyId, asOfDate, false);
        for (ItemValuationMeta item : items) {
            List<EffectiveMovement> eff = buildEffectiveMovements(
                movementsByItem.getOrDefault(item.id(), List.of()),
                item,
                uoms,
                asOfDate
            );
            itemValuations.put(
                item.id(),
                evaluatePointValuation(item, booksFrom, asOfDate, eff, item.costingMethod(), scale)
            );
        }

        Map<GodownItemKey, GodownPeriodFlow> flowsByGodownItem = computeGodownItemFlowsOverPeriod(
            companyId,
            booksFrom,
            fromDate,
            asOfDate,
            itemsById
        );

        List<SupplyChainReportDtos.GodownSummaryRowDto> rows = new ArrayList<>();
        Map<UUID, GodownNodeAccumulator> nodeAccumulators = new LinkedHashMap<>();
        for (GodownMetaRow gm : allGodowns) {
            if (godownId == null || allowedGodowns.contains(gm.id())) {
                nodeAccumulators.put(gm.id(), new GodownNodeAccumulator(gm));
            }
        }

        BigDecimal totalOpeningValue = BigDecimal.ZERO;
        BigDecimal totalInwardValue = BigDecimal.ZERO;
        BigDecimal totalOutwardValue = BigDecimal.ZERO;
        BigDecimal totalClosingValue = BigDecimal.ZERO;

        for (Map.Entry<GodownItemKey, GodownPeriodFlow> entry : flowsByGodownItem.entrySet()) {
            GodownItemKey key = entry.getKey();
            GodownPeriodFlow flow = entry.getValue();
            if (flow.openingQty.compareTo(BigDecimal.ZERO) == 0
                && flow.inwardQty.compareTo(BigDecimal.ZERO) == 0
                && flow.outwardQty.compareTo(BigDecimal.ZERO) == 0
                && flow.closingQty.compareTo(BigDecimal.ZERO) == 0) {
                continue;
            }
            if (godownId != null && !allowedGodowns.contains(key.godownId())) {
                continue;
            }
            ItemValuationMeta item = itemsById.get(key.stockItemId());
            if (item == null) {
                continue;
            }
            GodownMetaRow gm = godownById.get(key.godownId());
            PointValuation pv = itemValuations.get(item.id());
            BigDecimal closeVal = BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP);
            BigDecimal closeRate = BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP);
            if (pv != null && flow.closingQty.compareTo(BigDecimal.ZERO) != 0) {
                if (pv.closingQty().compareTo(BigDecimal.ZERO) != 0
                    && flow.closingQty.compareTo(pv.closingQty()) == 0) {
                    closeVal = pv.closingValue();
                    closeRate = pv.closingRate();
                } else if (pv.closingQty().compareTo(BigDecimal.ZERO) != 0) {
                    closeVal = pv.closingValue()
                        .multiply(flow.closingQty, HIGH_PREC)
                        .divide(pv.closingQty(), scale, RoundingMode.HALF_UP);
                    closeRate = closeVal.abs().divide(flow.closingQty.abs(), scale, RoundingMode.HALF_UP);
                } else {
                    BigDecimal unit = pv.closingRate();
                    closeVal = flow.closingQty.multiply(unit, HIGH_PREC).setScale(scale, RoundingMode.HALF_UP);
                    closeRate = unit;
                }
            }
            BigDecimal openRateRef = item.openingRate() != null ? item.openingRate() : closeRate;
            BigDecimal openVal = flow.openingQty.multiply(openRateRef, HIGH_PREC).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal inVal = flow.inwardValue.setScale(scale, RoundingMode.HALF_UP);
            BigDecimal outVal = flow.outwardValue.setScale(scale, RoundingMode.HALF_UP);

            rows.add(new SupplyChainReportDtos.GodownSummaryRowDto(
                key.godownId(),
                gm != null ? gm.name() : "Main Location",
                item.id(),
                item.name(),
                item.baseUomSymbol(),
                ExactMoneyValidator.formatPlainDecimal(flow.closingQty),
                ExactMoneyValidator.formatExactScale(closeRate, scale),
                ExactMoneyValidator.formatExactScale(closeVal, scale),
                gm != null ? gm.parentGodownId() : null,
                gm != null ? gm.depthLevel() : 0,
                ExactMoneyValidator.formatPlainDecimal(flow.openingQty),
                ExactMoneyValidator.formatExactScale(openVal, scale),
                ExactMoneyValidator.formatPlainDecimal(flow.inwardQty),
                ExactMoneyValidator.formatExactScale(inVal, scale),
                ExactMoneyValidator.formatPlainDecimal(flow.outwardQty),
                ExactMoneyValidator.formatExactScale(outVal, scale)
            ));

            totalOpeningValue = totalOpeningValue.add(openVal);
            totalInwardValue = totalInwardValue.add(inVal);
            totalOutwardValue = totalOutwardValue.add(outVal);
            totalClosingValue = totalClosingValue.add(closeVal);

            // Roll up into godown and ancestors
            UUID gCursor = key.godownId();
            Set<UUID> visited = new HashSet<>();
            while (gCursor != null && visited.add(gCursor)) {
                GodownNodeAccumulator acc = nodeAccumulators.get(gCursor);
                if (acc == null) {
                    break;
                }
                acc.openingQty = acc.openingQty.add(flow.openingQty);
                acc.openingValue = acc.openingValue.add(openVal);
                acc.inwardQty = acc.inwardQty.add(flow.inwardQty);
                acc.inwardValue = acc.inwardValue.add(inVal);
                acc.outwardQty = acc.outwardQty.add(flow.outwardQty);
                acc.outwardValue = acc.outwardValue.add(outVal);
                acc.closingQty = acc.closingQty.add(flow.closingQty);
                acc.closingValue = acc.closingValue.add(closeVal);
                gCursor = acc.meta.parentGodownId();
            }
        }

        List<SupplyChainReportDtos.GodownHierarchyNodeDto> tree = buildGodownHierarchyTree(nodeAccumulators, godownId, scale);

        return new SupplyChainReportDtos.GodownSummaryReportDto(
            rawAsOfDate,
            rows,
            ExactMoneyValidator.formatExactScale(totalClosingValue, scale),
            fromDate,
            tree,
            ExactMoneyValidator.formatExactScale(totalOpeningValue, scale),
            ExactMoneyValidator.formatExactScale(totalInwardValue, scale),
            ExactMoneyValidator.formatExactScale(totalOutwardValue, scale)
        );
    }

    public SupplyChainReportDtos.MovementAnalysisReportDto getMovementAnalysis(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID stockItemId,
        LocalDate rawFromDate,
        LocalDate rawToDate
    ) {
        return getMovementAnalysis(principal, companyId, null, stockItemId, null, null, rawFromDate, rawToDate);
    }

    public SupplyChainReportDtos.MovementAnalysisReportDto getMovementAnalysis(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String rawGroupBy,
        UUID stockItemId,
        UUID stockGroupId,
        UUID partyLedgerId,
        LocalDate rawFromDate,
        LocalDate rawToDate
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        CompanyMasterSequenceHelper.CompanyCurrencyMeta companyMeta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        int scale = companyMeta.currencyScale();
        LocalDate booksFrom = sequenceHelper.readBooksBeginningFrom(companyId);
        LocalDate fromDate = rawFromDate != null ? rawFromDate : booksFrom;
        LocalDate toDate = rawToDate != null ? rawToDate : LocalDate.of(2099, 12, 31);
        if (toDate.isBefore(fromDate)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-INVALID-DATE-RANGE",
                "Invalid Report Date Range",
                "toDate must be on or after fromDate."
            );
        }

        String groupBy = normalizeMovementGroupBy(rawGroupBy, stockItemId, partyLedgerId);
        Map<UUID, UomConversionMeta> uoms = loadCompanyUoms(companyId);
        List<GroupRow> allGroups = loadStockGroups(companyId);
        Set<UUID> allowedGroupIds = stockGroupId == null ? null : resolveSubtreeGroupIds(allGroups, stockGroupId);

        List<ItemValuationMeta> targetItems;
        ItemValuationMeta primaryItem = null;
        if (stockItemId != null) {
            primaryItem = loadSingleItemMeta(companyId, stockItemId);
            if (primaryItem == null) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-INV-ITEM-NOT-FOUND",
                    "Stock Item Not Found",
                    "Stock item " + stockItemId + " does not exist."
                );
            }
            targetItems = List.of(primaryItem);
        } else {
            targetItems = loadActiveItems(companyId, allowedGroupIds);
        }

        Map<UUID, List<RawMovement>> movementsByItem = stockItemId != null
            ? Map.of(stockItemId, loadActiveMovementsForItem(companyId, stockItemId, toDate))
            : loadAllActiveMovementsUpTo(companyId, toDate, false);

        BigDecimal inwardQty = BigDecimal.ZERO;
        BigDecimal inwardVal = BigDecimal.ZERO;
        BigDecimal outwardQty = BigDecimal.ZERO;
        BigDecimal outwardVal = BigDecimal.ZERO;
        List<SupplyChainReportDtos.MovementAnalysisVoucherRowDto> movementRows = new ArrayList<>();
        Map<String, MovementGroupAccumulator> groupedAcc = new LinkedHashMap<>();

        for (ItemValuationMeta item : targetItems) {
            List<RawMovement> raw = movementsByItem.getOrDefault(item.id(), List.of());
            List<EffectiveMovement> eff = buildEffectiveMovements(raw, item, uoms, toDate);
            for (EffectiveMovement m : eff) {
                if (m.effectiveDate.isBefore(fromDate) || m.effectiveDate.isAfter(toDate)) {
                    continue;
                }
                if (m.skipPhysicalStock) {
                    continue;
                }
                if ("TRANSFER".equals(groupBy) && !"STOCK_JOURNAL".equals(m.baseCategory)) {
                    continue;
                }
                if (partyLedgerId != null && !partyLedgerId.equals(m.partyLedgerId)) {
                    continue;
                }
                BigDecimal rate = m.baseQty.compareTo(BigDecimal.ZERO) > 0
                    ? m.amount.divide(m.baseQty, scale, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP);
                if ("INWARD".equals(m.direction)) {
                    inwardQty = inwardQty.add(m.baseQty);
                    inwardVal = inwardVal.add(m.amount);
                } else {
                    outwardQty = outwardQty.add(m.baseQty);
                    outwardVal = outwardVal.add(m.amount);
                }
                movementRows.add(new SupplyChainReportDtos.MovementAnalysisVoucherRowDto(
                    m.journalId,
                    m.voucherDate,
                    m.voucherTypeName,
                    m.voucherNumber == null ? "" : m.voucherNumber,
                    m.partyName == null ? m.voucherTypeName : m.partyName,
                    m.direction,
                    ExactMoneyValidator.formatPlainDecimal(m.baseQty),
                    ExactMoneyValidator.formatExactScale(rate, scale),
                    ExactMoneyValidator.formatExactScale(m.amount, scale),
                    item.id(),
                    item.name()
                ));

                UUID grpKeyId;
                String grpKeyName;
                String grpKind;
                String grpUom;
                if ("STOCK_GROUP".equals(groupBy)) {
                    grpKeyId = item.stockGroupId();
                    grpKeyName = item.stockGroupName() != null ? item.stockGroupName() : "Primary";
                    grpKind = "STOCK_GROUP";
                    grpUom = "";
                } else if ("PARTY".equals(groupBy) || (stockItemId != null && "ITEM".equals(groupBy))) {
                    grpKeyId = m.partyLedgerId;
                    grpKeyName = m.partyName != null ? m.partyName : m.voucherTypeName;
                    grpKind = "PARTY";
                    grpUom = item.baseUomSymbol();
                } else if ("TRANSFER".equals(groupBy)) {
                    grpKeyId = item.id();
                    grpKeyName = item.name();
                    grpKind = "TRANSFER";
                    grpUom = item.baseUomSymbol();
                } else {
                    grpKeyId = item.id();
                    grpKeyName = item.name();
                    grpKind = "STOCK_ITEM";
                    grpUom = item.baseUomSymbol();
                }

                String mapKey = grpKind + "|" + (grpKeyId != null ? grpKeyId : grpKeyName);
                MovementGroupAccumulator acc = groupedAcc.computeIfAbsent(
                    mapKey,
                    k -> new MovementGroupAccumulator(grpKeyId, grpKeyName, grpKind, grpUom)
                );
                acc.voucherIds.add(m.journalId);
                if ("INWARD".equals(m.direction)) {
                    acc.inwardQty = acc.inwardQty.add(m.baseQty);
                    acc.inwardVal = acc.inwardVal.add(m.amount);
                } else {
                    acc.outwardQty = acc.outwardQty.add(m.baseQty);
                    acc.outwardVal = acc.outwardVal.add(m.amount);
                }
            }
        }

        List<SupplyChainReportDtos.MovementAnalysisGroupRowDto> groupedRows = groupedAcc.values().stream()
            .map(acc -> {
                BigDecimal inEffRate = acc.inwardQty.compareTo(BigDecimal.ZERO) > 0
                    ? acc.inwardVal.divide(acc.inwardQty, scale, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP);
                BigDecimal outEffRate = acc.outwardQty.compareTo(BigDecimal.ZERO) > 0
                    ? acc.outwardVal.divide(acc.outwardQty, scale, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP);
                return new SupplyChainReportDtos.MovementAnalysisGroupRowDto(
                    acc.groupKeyId,
                    acc.groupKeyName,
                    acc.groupKind,
                    acc.uomSymbol,
                    ExactMoneyValidator.formatPlainDecimal(acc.inwardQty),
                    ExactMoneyValidator.formatExactScale(inEffRate, scale),
                    ExactMoneyValidator.formatExactScale(acc.inwardVal, scale),
                    ExactMoneyValidator.formatPlainDecimal(acc.outwardQty),
                    ExactMoneyValidator.formatExactScale(outEffRate, scale),
                    ExactMoneyValidator.formatExactScale(acc.outwardVal, scale),
                    acc.voucherIds.size()
                );
            })
            .toList();

        BigDecimal totalInEffRate = inwardQty.compareTo(BigDecimal.ZERO) > 0
            ? inwardVal.divide(inwardQty, scale, RoundingMode.HALF_UP)
            : BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP);
        BigDecimal totalOutEffRate = outwardQty.compareTo(BigDecimal.ZERO) > 0
            ? outwardVal.divide(outwardQty, scale, RoundingMode.HALF_UP)
            : BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP);

        return new SupplyChainReportDtos.MovementAnalysisReportDto(
            primaryItem != null ? primaryItem.id() : null,
            primaryItem != null ? primaryItem.name() : ("ALL (" + groupBy + ")"),
            primaryItem != null ? primaryItem.baseUomSymbol() : "",
            fromDate,
            rawToDate,
            ExactMoneyValidator.formatPlainDecimal(inwardQty),
            ExactMoneyValidator.formatExactScale(inwardVal, scale),
            ExactMoneyValidator.formatPlainDecimal(outwardQty),
            ExactMoneyValidator.formatExactScale(outwardVal, scale),
            movementRows,
            groupBy,
            ExactMoneyValidator.formatExactScale(totalInEffRate, scale),
            ExactMoneyValidator.formatExactScale(totalOutEffRate, scale),
            groupedRows
        );
    }

    private static String normalizeMovementGroupBy(String rawGroupBy, UUID stockItemId, UUID partyLedgerId) {
        if (rawGroupBy == null || rawGroupBy.isBlank()) {
            if (stockItemId != null) {
                return "ITEM";
            }
            if (partyLedgerId != null) {
                return "PARTY";
            }
            return "STOCK_GROUP";
        }
        String norm = rawGroupBy.trim().toUpperCase(Locale.ROOT);
        if ("STOCK_ITEM".equals(norm)) {
            return "ITEM";
        }
        if (!"ITEM".equals(norm) && !"STOCK_GROUP".equals(norm) && !"PARTY".equals(norm) && !"TRANSFER".equals(norm)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-INVALID-GROUP-BY",
                "Invalid Movement Analysis Group By",
                "groupBy must be ITEM, STOCK_GROUP, PARTY, or TRANSFER."
            );
        }
        return norm;
    }

    public SupplyChainReportDtos.BatchAgeingReportDto getBatchAgeing(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID stockItemId,
        LocalDate rawAsOfDate
    ) {
        return getBatchAgeing(principal, companyId, stockItemId, rawAsOfDate, 30);
    }

    public SupplyChainReportDtos.BatchAgeingReportDto getBatchAgeing(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID stockItemId,
        LocalDate rawAsOfDate,
        Integer rawExpiryThresholdDays
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int thresholdDays = rawExpiryThresholdDays == null ? 30 : rawExpiryThresholdDays;
        if (thresholdDays < 0 || thresholdDays > 3650) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-INVALID-EXPIRY-THRESHOLD",
                "Invalid Expiry Threshold Days",
                "expiryThresholdDays must be between 0 and 3650."
            );
        }
        CompanyMasterSequenceHelper.CompanyCurrencyMeta companyMeta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        int scale = companyMeta.currencyScale();
        LocalDate booksFrom = sequenceHelper.readBooksBeginningFrom(companyId);
        LocalDate asOfDate = rawAsOfDate != null ? rawAsOfDate : LocalDate.now();

        Map<UUID, UomConversionMeta> uoms = loadCompanyUoms(companyId);
        List<ItemValuationMeta> items = stockItemId == null
            ? loadActiveItems(companyId, null)
            : List.of();
        Map<UUID, ItemValuationMeta> itemsById = new LinkedHashMap<>();
        if (stockItemId != null) {
            ItemValuationMeta single = loadSingleItemMeta(companyId, stockItemId);
            if (single == null) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-INV-ITEM-NOT-FOUND",
                    "Stock Item Not Found",
                    "Stock item " + stockItemId + " does not exist."
                );
            }
            itemsById.put(single.id(), single);
        } else {
            for (ItemValuationMeta im : items) {
                itemsById.put(im.id(), im);
            }
        }

        Map<UUID, List<RawMovement>> movementsByItem = loadAllActiveMovementsUpTo(companyId, asOfDate, false);
        Map<UUID, PointValuation> itemValuations = new HashMap<>();
        for (ItemValuationMeta item : itemsById.values()) {
            List<EffectiveMovement> eff = buildEffectiveMovements(
                movementsByItem.getOrDefault(item.id(), List.of()),
                item,
                uoms,
                asOfDate
            );
            itemValuations.put(
                item.id(),
                evaluatePointValuation(item, booksFrom, asOfDate, eff, item.costingMethod(), scale)
            );
        }

        Map<UUID, BigDecimal> batchQtyAsOf = computeBatchClosingQuantitiesAsOf(
            companyId,
            stockItemId,
            asOfDate,
            itemsById,
            uoms
        );

        StringBuilder sql = new StringBuilder(
            """
            SELECT b.id, b.stock_item_id, si.name AS item_name,
                   b.godown_id, g.name AS godown_name,
                   b.batch_name, b.mfg_date, b.expiry_date, b.closing_qty
              FROM mc_stock_batch b
              JOIN mc_stock_item si
                ON si.company_id = b.company_id AND si.id = b.stock_item_id
              JOIN mc_godown g
                ON g.company_id = b.company_id AND g.id = b.godown_id
             WHERE b.company_id = ?
               AND si.active = true
            """
        );
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        if (stockItemId != null) {
            sql.append(" AND b.stock_item_id = ?");
            params.add(stockItemId);
        }
        sql.append(" ORDER BY b.expiry_date ASC NULLS LAST, si.name ASC, b.batch_name ASC");

        List<SupplyChainReportDtos.BatchAgeingRowDto> rows = new ArrayList<>();
        long[] counts = new long[4]; // 0=EXPIRED, 1=EXPIRING_SOON, 2=FRESH, 3=NO_EXPIRY
        businessJdbcTemplate.query(
            sql.toString(),
            rs -> {
                UUID batchId = rs.getObject("id", UUID.class);
                UUID itemId = rs.getObject("stock_item_id", UUID.class);
                BigDecimal qty = batchQtyAsOf.getOrDefault(batchId, rs.getBigDecimal("closing_qty"));
                if (qty.compareTo(BigDecimal.ZERO) <= 0) {
                    return;
                }
                LocalDate expiry = rs.getObject("expiry_date", LocalDate.class);
                Long daysToExpiry = expiry == null ? null : ChronoUnit.DAYS.between(asOfDate, expiry);
                String expiryStatus = classifyBatchExpiryStatus(daysToExpiry, thresholdDays);
                boolean expired = "EXPIRED".equals(expiryStatus);
                switch (expiryStatus) {
                    case "EXPIRED" -> counts[0]++;
                    case "EXPIRING_SOON" -> counts[1]++;
                    case "FRESH" -> counts[2]++;
                    default -> counts[3]++;
                }

                PointValuation pv = itemValuations.get(itemId);
                BigDecimal batchVal = BigDecimal.ZERO;
                if (pv != null && pv.closingQty().compareTo(BigDecimal.ZERO) > 0) {
                    if (qty.compareTo(pv.closingQty()) == 0) {
                        batchVal = pv.closingValue();
                    } else {
                        batchVal = pv.closingValue()
                            .multiply(qty, HIGH_PREC)
                            .divide(pv.closingQty(), scale, RoundingMode.HALF_UP);
                    }
                }
                rows.add(new SupplyChainReportDtos.BatchAgeingRowDto(
                    batchId,
                    itemId,
                    rs.getString("item_name"),
                    rs.getObject("godown_id", UUID.class),
                    rs.getString("godown_name"),
                    rs.getString("batch_name"),
                    rs.getObject("mfg_date", LocalDate.class),
                    expiry,
                    daysToExpiry,
                    expired,
                    ExactMoneyValidator.formatPlainDecimal(qty),
                    ExactMoneyValidator.formatExactScale(batchVal, scale),
                    expiryStatus
                ));
            },
            params.toArray()
        );

        return new SupplyChainReportDtos.BatchAgeingReportDto(
            asOfDate,
            rows,
            thresholdDays,
            counts[0],
            counts[1],
            counts[2],
            counts[3]
        );
    }

    static String classifyBatchExpiryStatus(Long daysToExpiry, int expiryThresholdDays) {
        if (daysToExpiry == null) {
            return "NO_EXPIRY";
        }
        if (daysToExpiry < 0L) {
            return "EXPIRED";
        }
        if (daysToExpiry <= expiryThresholdDays) {
            return "EXPIRING_SOON";
        }
        return "FRESH";
    }

    public List<SupplyChainReportDtos.OpenOrderLineDto> listOpenOrders(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String rawOrderType,
        UUID partyLedgerId
    ) {
        return listOpenOrders(principal, companyId, rawOrderType, partyLedgerId, "OPEN", null, null, null);
    }

    static String normalizeOrderStatusFilter(String rawStatusFilter) {
        if (rawStatusFilter == null || rawStatusFilter.isBlank()) {
            return "OPEN";
        }
        String norm = rawStatusFilter.trim().toUpperCase(Locale.ROOT);
        return switch (norm) {
            case "OPEN", "OPEN_ONLY" -> "OPEN";
            case "ALL" -> "ALL";
            case "OVERDUE" -> "OVERDUE";
            case "PRECLOSED", "PRECLOSED_ONLY" -> "PRECLOSED";
            case "FULFILLED" -> "FULFILLED";
            default -> throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-INVALID-ORDER-STATUS-FILTER",
                "Invalid Order Status Filter",
                "statusFilter must be OPEN, ALL, OVERDUE, PRECLOSED, or FULFILLED."
            );
        };
    }

    public List<SupplyChainReportDtos.OpenOrderLineDto> listOpenOrders(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String rawOrderType,
        UUID partyLedgerId,
        String rawStatusFilter,
        UUID stockGroupId,
        UUID stockItemId,
        LocalDate rawAsOfDate
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        CompanyMasterSequenceHelper.CompanyCurrencyMeta companyMeta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        int scale = companyMeta.currencyScale();
        LocalDate asOfDate = rawAsOfDate != null ? rawAsOfDate : LocalDate.now();
        String orderType = rawOrderType == null ? "" : rawOrderType.trim().toUpperCase(Locale.ROOT);
        if (!orderType.isEmpty()
            && !"SALES_ORDER".equals(orderType)
            && !"PURCHASE_ORDER".equals(orderType)
            && !"JOB_WORK_OUT_ORDER".equals(orderType)
            && !"JOB_WORK_IN_ORDER".equals(orderType)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-INVALID-ORDER-TYPE",
                "Invalid Order Type",
                "orderType must be SALES_ORDER, PURCHASE_ORDER, JOB_WORK_OUT_ORDER, or JOB_WORK_IN_ORDER."
            );
        }

        String statusFilter = normalizeOrderStatusFilter(rawStatusFilter);

        Set<UUID> allowedGroupIds = stockGroupId == null
            ? null
            : resolveSubtreeGroupIds(loadStockGroups(companyId), stockGroupId);

        StringBuilder sql = new StringBuilder(
            """
            SELECT olf.order_journal_id, olf.order_allocation_id, olf.order_ref_no,
                   j.voucher_date AS order_date, olf.due_on_date, vt.base_category,
                   olf.party_ledger_id, pl.name AS party_name,
                   olf.stock_item_id, si.name AS item_name, si.stock_group_id,
                   ia.uom_id, u.symbol AS uom_symbol,
                   olf.ordered_qty, olf.delivered_received_qty, olf.billed_qty,
                   olf.rejected_qty, olf.preclosed_qty, olf.preclose_reason,
                   olf.preclose_date, olf.preclosed_at, olf.preclosed_by,
                   olf.tracking_no, olf.status,
                   ia.rate, ia.discount_pct, j.version_no
              FROM mc_order_line_fulfillment olf
              JOIN mc_journal j
                ON j.company_id = olf.company_id AND j.id = olf.order_journal_id
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              JOIN mc_inventory_allocation ia
                ON ia.company_id = olf.company_id AND ia.id = olf.order_allocation_id
              JOIN mc_stock_item si
                ON si.company_id = olf.company_id AND si.id = olf.stock_item_id
              JOIN mc_uom u
                ON u.company_id = ia.company_id AND u.id = ia.uom_id
              LEFT JOIN mc_ledger pl
                ON pl.company_id = olf.company_id AND pl.id = olf.party_ledger_id
             WHERE olf.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
            """
        );
        List<Object> params = new ArrayList<>();
        params.add(companyId);

        switch (statusFilter) {
            case "OPEN" -> sql.append(" AND olf.status IN ('OPEN', 'PARTIAL')");
            case "OVERDUE" -> {
                sql.append(" AND olf.status IN ('OPEN', 'PARTIAL') AND olf.due_on_date IS NOT NULL AND olf.due_on_date < ?");
                params.add(asOfDate);
            }
            case "PRECLOSED" -> sql.append(" AND (olf.status = 'PRECLOSED' OR olf.preclosed_qty > 0)");
            case "FULFILLED" -> sql.append(" AND olf.status = 'FULFILLED' AND olf.preclosed_qty = 0");
            default -> {
                // ALL: no status restriction
            }
        }
        if (!orderType.isEmpty()) {
            sql.append(" AND vt.base_category = ?");
            params.add(orderType);
        }
        if (partyLedgerId != null) {
            sql.append(" AND olf.party_ledger_id = ?");
            params.add(partyLedgerId);
        }
        if (stockItemId != null) {
            sql.append(" AND olf.stock_item_id = ?");
            params.add(stockItemId);
        }
        if (rawAsOfDate != null) {
            sql.append(" AND j.voucher_date <= ?");
            params.add(rawAsOfDate);
        }
        sql.append(" ORDER BY j.voucher_date ASC, olf.order_ref_no ASC, ia.line_no ASC");

        List<SupplyChainReportDtos.OpenOrderLineDto> openLines = new ArrayList<>();
        businessJdbcTemplate.query(
            sql.toString(),
            (rs, rowNum) -> {
                UUID itemGroupId = rs.getObject("stock_group_id", UUID.class);
                if (allowedGroupIds != null && (itemGroupId == null || !allowedGroupIds.contains(itemGroupId))) {
                    return null;
                }
                BigDecimal ordered = rs.getBigDecimal("ordered_qty");
                BigDecimal deliv = rs.getBigDecimal("delivered_received_qty");
                BigDecimal billed = rs.getBigDecimal("billed_qty");
                BigDecimal rejected = rs.getBigDecimal("rejected_qty");
                BigDecimal preclosed = rs.getBigDecimal("preclosed_qty");
                BigDecimal netDeliv = deliv.subtract(rejected).max(BigDecimal.ZERO);
                BigDecimal remDeliver = ordered.subtract(netDeliv).subtract(preclosed).max(BigDecimal.ZERO);
                BigDecimal remBill = ordered.subtract(billed).subtract(preclosed).max(BigDecimal.ZERO);
                BigDecimal pending = remDeliver.max(remBill);
                BigDecimal rate = rs.getBigDecimal("rate");
                BigDecimal pendingVal = pending.multiply(rate, HIGH_PREC).setScale(scale, RoundingMode.HALF_UP);
                LocalDate dueDate = rs.getObject("due_on_date", LocalDate.class);
                long overdueDays = (dueDate != null && pending.compareTo(BigDecimal.ZERO) > 0 && asOfDate.isAfter(dueDate))
                    ? ChronoUnit.DAYS.between(dueDate, asOfDate)
                    : 0L;

                if ("OPEN".equals(statusFilter) && pending.compareTo(BigDecimal.ZERO) <= 0) {
                    return null;
                }
                if ("OVERDUE".equals(statusFilter)
                    && (pending.compareTo(BigDecimal.ZERO) <= 0 || overdueDays <= 0L)) {
                    return null;
                }
                if ("FULFILLED".equals(statusFilter)
                    && (pending.compareTo(BigDecimal.ZERO) > 0 || preclosed.compareTo(BigDecimal.ZERO) > 0)) {
                    return null;
                }

                OffsetDateTime preclosedOdt = rs.getObject("preclosed_at", OffsetDateTime.class);

                SupplyChainReportDtos.OpenOrderLineDto dto = new SupplyChainReportDtos.OpenOrderLineDto(
                    rs.getObject("order_journal_id", UUID.class),
                    rs.getObject("order_allocation_id", UUID.class),
                    rs.getString("order_ref_no"),
                    rs.getObject("order_date", LocalDate.class),
                    dueDate,
                    rs.getString("base_category"),
                    rs.getObject("party_ledger_id", UUID.class),
                    rs.getString("party_name"),
                    rs.getObject("stock_item_id", UUID.class),
                    rs.getString("item_name"),
                    rs.getObject("uom_id", UUID.class),
                    rs.getString("uom_symbol"),
                    ExactMoneyValidator.formatPlainDecimal(ordered),
                    ExactMoneyValidator.formatPlainDecimal(deliv),
                    ExactMoneyValidator.formatPlainDecimal(billed),
                    ExactMoneyValidator.formatPlainDecimal(rejected),
                    ExactMoneyValidator.formatPlainDecimal(pending),
                    rs.getString("tracking_no"),
                    rs.getString("status"),
                    ExactMoneyValidator.formatExactScale(rate.setScale(scale, RoundingMode.HALF_UP), scale),
                    ExactMoneyValidator.formatPlainDecimal(rs.getBigDecimal("discount_pct")),
                    ExactMoneyValidator.formatPlainDecimal(preclosed),
                    rs.getString("preclose_reason"),
                    rs.getObject("preclose_date", LocalDate.class),
                    preclosedOdt == null ? null : preclosedOdt.toInstant(),
                    rs.getObject("preclosed_by", UUID.class),
                    ExactMoneyValidator.formatPlainDecimal(remDeliver),
                    ExactMoneyValidator.formatPlainDecimal(remBill),
                    overdueDays,
                    ExactMoneyValidator.formatExactScale(pendingVal, scale),
                    rs.getObject("version_no", Long.class)
                );
                openLines.add(dto);
                return dto;
            },
            params.toArray()
        );

        // Include standalone unbilled Delivery Notes / Receipt Notes for OPEN, ALL, and OVERDUE views
        if ("OPEN".equals(statusFilter) || "ALL".equals(statusFilter) || "OVERDUE".equals(statusFilter)) {
            appendStandaloneUnbilledTrackingNotes(
                companyId,
                orderType,
                partyLedgerId,
                allowedGroupIds,
                stockItemId,
                rawAsOfDate,
                asOfDate,
                "OVERDUE".equals(statusFilter),
                scale,
                openLines
            );
        }
        return openLines;
    }

    private void appendStandaloneUnbilledTrackingNotes(
        UUID companyId,
        String orderType,
        UUID partyLedgerId,
        Set<UUID> allowedGroupIds,
        UUID stockItemId,
        LocalDate filterAsOfDate,
        LocalDate overdueRefDate,
        boolean overdueOnly,
        int scale,
        List<SupplyChainReportDtos.OpenOrderLineDto> out
    ) {
        if ("JOB_WORK_OUT_ORDER".equals(orderType) || "JOB_WORK_IN_ORDER".equals(orderType)) {
            return;
        }
        StringBuilder sql = new StringBuilder(
            """
            SELECT j.id AS note_journal_id, ia.id AS note_alloc_id,
                   COALESCE(j.voucher_number, ia.tracking_no) AS note_no,
                   j.voucher_date, vt.base_category,
                   j.party_ledger_id, pl.name AS party_name,
                   ia.stock_item_id, si.name AS item_name, si.stock_group_id,
                   ia.uom_id, u.symbol AS uom_symbol,
                   ia.actual_qty, ia.tracking_no, ia.rate, ia.discount_pct,
                   COALESCE((
                       SELECT SUM(inv.billed_qty)
                         FROM mc_inventory_allocation inv
                         JOIN mc_journal ij ON ij.company_id = inv.company_id AND ij.id = inv.journal_id
                         JOIN mc_voucher_type ivt ON ivt.company_id = ij.company_id AND ivt.id = ij.voucher_type_id
                        WHERE inv.company_id = ia.company_id
                          AND inv.stock_item_id = ia.stock_item_id
                          AND lower(COALESCE(inv.tracking_no, '')) = lower(ia.tracking_no)
                          AND ij.status = 'POSTED'
                          AND ij.posting_nature = 'NORMAL'
                          AND ij.is_post_dated = false
                          AND (
                              (vt.base_category = 'DELIVERY_NOTE' AND ivt.base_category = 'SALES')
                              OR (vt.base_category = 'RECEIPT_NOTE' AND ivt.base_category = 'PURCHASE')
                          )
                   ), 0) AS total_billed_qty,
                   COALESCE((
                       SELECT SUM(rej.actual_qty)
                         FROM mc_inventory_allocation rej
                         JOIN mc_journal rj ON rj.company_id = rej.company_id AND rj.id = rej.journal_id
                         JOIN mc_voucher_type rvt ON rvt.company_id = rj.company_id AND rvt.id = rj.voucher_type_id
                        WHERE rej.company_id = ia.company_id
                          AND rej.stock_item_id = ia.stock_item_id
                          AND lower(COALESCE(rej.tracking_no, '')) = lower(ia.tracking_no)
                          AND rj.status = 'POSTED'
                          AND rj.posting_nature = 'NORMAL'
                          AND rj.is_post_dated = false
                          AND (
                              (vt.base_category = 'DELIVERY_NOTE' AND rvt.base_category = 'REJECTIONS_IN')
                              OR (vt.base_category = 'RECEIPT_NOTE' AND rvt.base_category = 'REJECTIONS_OUT')
                          )
                   ), 0) AS total_rejected_qty
              FROM mc_inventory_allocation ia
              JOIN mc_journal j ON j.company_id = ia.company_id AND j.id = ia.journal_id
              JOIN mc_voucher_type vt ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              JOIN mc_stock_item si ON si.company_id = ia.company_id AND si.id = ia.stock_item_id
              JOIN mc_uom u ON u.company_id = ia.company_id AND u.id = ia.uom_id
              LEFT JOIN mc_ledger pl ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
             WHERE ia.company_id = ?
               AND ia.tracking_no IS NOT NULL
               AND ia.order_ref_no IS NULL
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND vt.base_category IN ('DELIVERY_NOTE', 'RECEIPT_NOTE')
            """
        );
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        if ("SALES_ORDER".equals(orderType)) {
            sql.append(" AND vt.base_category = 'DELIVERY_NOTE'");
        } else if ("PURCHASE_ORDER".equals(orderType)) {
            sql.append(" AND vt.base_category = 'RECEIPT_NOTE'");
        }
        if (partyLedgerId != null) {
            sql.append(" AND j.party_ledger_id = ?");
            params.add(partyLedgerId);
        }
        if (stockItemId != null) {
            sql.append(" AND ia.stock_item_id = ?");
            params.add(stockItemId);
        }
        if (filterAsOfDate != null) {
            sql.append(" AND j.voucher_date <= ?");
            params.add(filterAsOfDate);
        }
        sql.append(" ORDER BY j.voucher_date ASC, ia.id ASC");

        businessJdbcTemplate.query(
            sql.toString(),
            rs -> {
                UUID itemGroupId = rs.getObject("stock_group_id", UUID.class);
                if (allowedGroupIds != null && (itemGroupId == null || !allowedGroupIds.contains(itemGroupId))) {
                    return;
                }
                BigDecimal noteQty = rs.getBigDecimal("actual_qty");
                BigDecimal billedQty = rs.getBigDecimal("total_billed_qty");
                BigDecimal rejectedQty = rs.getBigDecimal("total_rejected_qty");
                BigDecimal remaining = noteQty.subtract(billedQty).subtract(rejectedQty);
                if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                    return;
                }
                String cat = rs.getString("base_category");
                String mappedOrderType = "DELIVERY_NOTE".equals(cat) ? "SALES_ORDER" : "PURCHASE_ORDER";
                BigDecimal rate = rs.getBigDecimal("rate");
                BigDecimal pendingVal = remaining.multiply(rate, HIGH_PREC).setScale(scale, RoundingMode.HALF_UP);
                LocalDate vDate = rs.getObject("voucher_date", LocalDate.class);
                long overdueDays = (vDate != null && overdueRefDate.isAfter(vDate))
                    ? ChronoUnit.DAYS.between(vDate, overdueRefDate)
                    : 0L;
                if (overdueOnly && overdueDays <= 0L) {
                    return;
                }

                out.add(new SupplyChainReportDtos.OpenOrderLineDto(
                    rs.getObject("note_journal_id", UUID.class),
                    rs.getObject("note_alloc_id", UUID.class),
                    rs.getString("note_no"),
                    vDate,
                    vDate,
                    mappedOrderType,
                    rs.getObject("party_ledger_id", UUID.class),
                    rs.getString("party_name"),
                    rs.getObject("stock_item_id", UUID.class),
                    rs.getString("item_name"),
                    rs.getObject("uom_id", UUID.class),
                    rs.getString("uom_symbol"),
                    ExactMoneyValidator.formatPlainDecimal(noteQty),
                    ExactMoneyValidator.formatPlainDecimal(noteQty),
                    ExactMoneyValidator.formatPlainDecimal(billedQty),
                    ExactMoneyValidator.formatPlainDecimal(rejectedQty),
                    ExactMoneyValidator.formatPlainDecimal(remaining),
                    rs.getString("tracking_no"),
                    "PARTIAL",
                    ExactMoneyValidator.formatExactScale(rate.setScale(scale, RoundingMode.HALF_UP), scale),
                    ExactMoneyValidator.formatPlainDecimal(rs.getBigDecimal("discount_pct")),
                    "0",
                    null,
                    null,
                    null,
                    null,
                    "0",
                    ExactMoneyValidator.formatPlainDecimal(remaining),
                    overdueDays,
                    ExactMoneyValidator.formatExactScale(pendingVal, scale),
                    null
                ));
            },
            params.toArray()
        );
    }

    public SupplyChainReportDtos.ManufacturingPreviewResponse previewManufacturing(
        MoneyCraftPrincipal principal,
        UUID companyId,
        SupplyChainReportDtos.ManufacturingPreviewRequest request
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        if (request == null || request.bomId() == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-BOM-REQUIRED",
                "BOM Required",
                "bomId is required for manufacturing preview."
            );
        }
        BigDecimal finishedQty = ExactMoneyValidator.parseAndValidateBoundedDecimal(
            request.finishedQty(),
            6,
            BigDecimal.ZERO,
            null,
            true,
            "finishedQty"
        );
        CompanyMasterSequenceHelper.CompanyCurrencyMeta companyMeta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        int scale = companyMeta.currencyScale();
        LocalDate booksFrom = sequenceHelper.readBooksBeginningFrom(companyId);
        LocalDate asOfDate = request.asOfDate() != null ? request.asOfDate() : LocalDate.now();

        List<BomHeaderRow> boms = businessJdbcTemplate.query(
            """
            SELECT b.id, b.stock_item_id, si.name AS item_name, u.symbol AS uom_symbol,
                   b.bom_name, b.unit_of_manufacture, b.additional_cost_rules::text AS rules_json
              FROM mc_bom b
              JOIN mc_stock_item si
                ON si.company_id = b.company_id AND si.id = b.stock_item_id
              JOIN mc_uom u
                ON u.company_id = si.company_id AND u.id = si.base_uom_id
             WHERE b.company_id = ? AND b.id = ? AND b.active = true
            """,
            (rs, rowNum) -> new BomHeaderRow(
                rs.getObject("id", UUID.class),
                rs.getObject("stock_item_id", UUID.class),
                rs.getString("item_name"),
                rs.getString("uom_symbol"),
                rs.getString("bom_name"),
                rs.getBigDecimal("unit_of_manufacture"),
                rs.getString("rules_json")
            ),
            companyId,
            request.bomId()
        );
        if (boms.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-INV-BOM-NOT-FOUND",
                "BOM Not Found",
                "Active BOM " + request.bomId() + " does not exist."
            );
        }
        BomHeaderRow bom = boms.getFirst();
        UUID defaultGodownId = request.godownId() != null ? request.godownId() : findMainLocationGodownId(companyId);

        List<BomCompRow> compRows = businessJdbcTemplate.query(
            """
            SELECT bc.line_no, bc.component_item_id, bc.component_type,
                   bc.godown_id, bc.quantity, bc.cost_allocation_pct
              FROM mc_bom_component bc
             WHERE bc.company_id = ? AND bc.bom_id = ?
             ORDER BY bc.line_no ASC
            """,
            (rs, rowNum) -> new BomCompRow(
                rs.getInt("line_no"),
                rs.getObject("component_item_id", UUID.class),
                rs.getString("component_type"),
                rs.getObject("godown_id", UUID.class),
                rs.getBigDecimal("quantity"),
                rs.getBigDecimal("cost_allocation_pct")
            ),
            companyId,
            bom.id()
        );

        BigDecimal totalCoProductAllocPct = BigDecimal.ZERO;
        for (BomCompRow comp : compRows) {
            if (!"RAW_MATERIAL".equals(comp.componentType()) && comp.costAllocationPct() != null) {
                totalCoProductAllocPct = totalCoProductAllocPct.add(comp.costAllocationPct());
            }
        }
        if (totalCoProductAllocPct.compareTo(HUNDRED) > 0) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-BOM-COST-ALLOC-EXCEEDS-100",
                "Co-Product Cost Allocation Exceeds 100%",
                "Sum of co-product, by-product, and scrap costAllocationPct ("
                    + totalCoProductAllocPct.toPlainString() + "%) cannot exceed 100%."
            );
        }

        Map<UUID, UomConversionMeta> uoms = loadCompanyUoms(companyId);
        List<SupplyChainReportDtos.ManufacturingPreviewLineDto> rawMatLines = new ArrayList<>();
        List<SupplyChainReportDtos.ManufacturingPreviewLineDto> byProductLines = new ArrayList<>();
        BigDecimal componentTotalCost = BigDecimal.ZERO;

        for (BomCompRow comp : compRows) {
            if (!"RAW_MATERIAL".equals(comp.componentType())) {
                continue;
            }
            ItemValuationMeta item = loadSingleItemMeta(companyId, comp.componentItemId());
            if (item == null) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-INV-ITEM-NOT-FOUND",
                    "BOM Component Item Not Found",
                    "Component item " + comp.componentItemId() + " does not exist."
                );
            }
            BigDecimal reqQty = normalizeQtyScale6(
                comp.quantity().multiply(finishedQty, HIGH_PREC)
                    .divide(bom.unitOfManufacture(), 6, RoundingMode.HALF_UP)
            );
            BigDecimal issueCost = estimateOutwardConsumptionValue(
                companyId,
                item,
                booksFrom,
                asOfDate,
                reqQty,
                scale,
                uoms
            );
            BigDecimal unitRate = reqQty.compareTo(BigDecimal.ZERO) > 0
                ? issueCost.divide(reqQty, scale, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP);
            componentTotalCost = componentTotalCost.add(issueCost);

            UUID lineGodown = comp.godownId() != null ? comp.godownId() : defaultGodownId;
            String qtyStr = ExactMoneyValidator.formatPlainDecimal(reqQty);
            String rateStr = ExactMoneyValidator.formatExactScale(unitRate, scale);
            rawMatLines.add(new SupplyChainReportDtos.ManufacturingPreviewLineDto(
                comp.lineNo(),
                item.id(),
                item.id(),
                item.name(),
                "RAW_MATERIAL",
                "OUTWARD",
                lineGodown,
                item.baseUomId(),
                item.baseUomSymbol(),
                qtyStr,
                qtyStr,
                rateStr,
                rateStr,
                ExactMoneyValidator.formatExactScale(issueCost, scale),
                "0"
            ));
        }

        List<SupplyChainReportDtos.ManufacturingAdditionalCostLineDto> additionalCostLines =
            buildManufacturingAdditionalCostLines(
                companyId,
                bom,
                finishedQty,
                componentTotalCost,
                request.additionalCosts(),
                scale
            );
        BigDecimal additionalCostTotal = BigDecimal.ZERO;
        for (SupplyChainReportDtos.ManufacturingAdditionalCostLineDto cl : additionalCostLines) {
            additionalCostTotal = additionalCostTotal.add(new BigDecimal(cl.amount()));
        }
        BigDecimal grossPool = componentTotalCost.add(additionalCostTotal);

        // Two-pass allocation:
        // Pass 1: Subtract realizable SCRAP value for any SCRAP with costAllocationPct == 0 & selling/NRV price > 0
        Map<Integer, BigDecimal> realizableScrapValByLine = new HashMap<>();
        BigDecimal realizableScrapTotal = BigDecimal.ZERO;
        for (BomCompRow comp : compRows) {
            if (!"SCRAP".equals(comp.componentType())) {
                continue;
            }
            if (comp.costAllocationPct() != null && comp.costAllocationPct().compareTo(BigDecimal.ZERO) > 0) {
                continue;
            }
            ItemValuationMeta item = loadSingleItemMeta(companyId, comp.componentItemId());
            if (item == null) {
                continue;
            }
            BigDecimal realizableRate = item.nrvUnitPrice() != null
                ? item.nrvUnitPrice()
                : (item.standardSellingPrice() != null
                    ? item.standardSellingPrice()
                    : (item.standardCost() != null ? item.standardCost() : BigDecimal.ZERO));
            if (realizableRate.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal outQty = normalizeQtyScale6(
                    comp.quantity().multiply(finishedQty, HIGH_PREC)
                        .divide(bom.unitOfManufacture(), 6, RoundingMode.HALF_UP)
                );
                BigDecimal scrapVal = outQty.multiply(realizableRate, HIGH_PREC).setScale(scale, RoundingMode.HALF_UP);
                realizableScrapValByLine.put(comp.lineNo(), scrapVal);
                realizableScrapTotal = realizableScrapTotal.add(scrapVal);
            }
        }
        BigDecimal netAllocatablePool = grossPool.subtract(realizableScrapTotal).max(BigDecimal.ZERO);
        BigDecimal scrapDeductionTotal = BigDecimal.ZERO;

        // Pass 2: Allocate percentage-based Co-Products / By-Products / Scrap & emit all non-raw-material outputs
        for (BomCompRow comp : compRows) {
            if ("RAW_MATERIAL".equals(comp.componentType())) {
                continue;
            }
            ItemValuationMeta item = loadSingleItemMeta(companyId, comp.componentItemId());
            if (item == null) {
                continue;
            }
            BigDecimal outQty = normalizeQtyScale6(
                comp.quantity().multiply(finishedQty, HIGH_PREC)
                    .divide(bom.unitOfManufacture(), 6, RoundingMode.HALF_UP)
            );
            BigDecimal allocVal;
            if (realizableScrapValByLine.containsKey(comp.lineNo())) {
                allocVal = realizableScrapValByLine.get(comp.lineNo()).min(grossPool);
            } else {
                allocVal = netAllocatablePool.multiply(comp.costAllocationPct(), HIGH_PREC)
                    .divide(HUNDRED, scale, RoundingMode.HALF_UP);
            }
            BigDecimal unitRate = outQty.compareTo(BigDecimal.ZERO) > 0
                ? allocVal.divide(outQty, scale, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP);
            scrapDeductionTotal = scrapDeductionTotal.add(allocVal);

            UUID lineGodown = comp.godownId() != null ? comp.godownId() : defaultGodownId;
            String qtyStr = ExactMoneyValidator.formatPlainDecimal(outQty);
            String rateStr = ExactMoneyValidator.formatExactScale(unitRate, scale);
            byProductLines.add(new SupplyChainReportDtos.ManufacturingPreviewLineDto(
                comp.lineNo(),
                item.id(),
                item.id(),
                item.name(),
                comp.componentType(),
                "INWARD",
                lineGodown,
                item.baseUomId(),
                item.baseUomSymbol(),
                qtyStr,
                qtyStr,
                rateStr,
                rateStr,
                ExactMoneyValidator.formatExactScale(allocVal, scale),
                ExactMoneyValidator.formatPlainDecimal(comp.costAllocationPct())
            ));
        }

        BigDecimal finishedTotalCost = grossPool.subtract(scrapDeductionTotal)
            .max(BigDecimal.ZERO)
            .setScale(scale, RoundingMode.HALF_UP);
        BigDecimal finishedUnitCost = finishedTotalCost.divide(finishedQty, scale, RoundingMode.HALF_UP);

        String finQtyStr = ExactMoneyValidator.formatPlainDecimal(finishedQty);
        String finTotalStr = ExactMoneyValidator.formatExactScale(finishedTotalCost, scale);
        String finUnitStr = ExactMoneyValidator.formatExactScale(finishedUnitCost, scale);

        return new SupplyChainReportDtos.ManufacturingPreviewResponse(
            bom.id(),
            bom.bomName(),
            bom.stockItemId(),
            bom.stockItemName(),
            bom.uomSymbol(),
            finQtyStr,
            finQtyStr,
            rawMatLines,
            byProductLines,
            additionalCostLines,
            ExactMoneyValidator.formatExactScale(componentTotalCost, scale),
            ExactMoneyValidator.formatExactScale(scrapDeductionTotal, scale),
            ExactMoneyValidator.formatExactScale(additionalCostTotal, scale),
            finTotalStr,
            finTotalStr,
            finUnitStr,
            finUnitStr
        );
    }

    // =========================================================================
    // Core 12-Method Costing + 8-Method Market / NRV Valuation Engine
    // =========================================================================

    public PointValuation evaluateItemAtDate(UUID companyId, UUID stockItemId, LocalDate asOfDate) {
        CompanyMasterSequenceHelper.CompanyCurrencyMeta meta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        LocalDate booksFrom = sequenceHelper.readBooksBeginningFrom(companyId);
        ItemValuationMeta item = loadSingleItemMeta(companyId, stockItemId);
        if (item == null) {
            return new PointValuation(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, false);
        }
        Map<UUID, UomConversionMeta> uoms = loadCompanyUoms(companyId);
        List<RawMovement> raw = loadActiveMovementsForItem(companyId, stockItemId, asOfDate);
        List<EffectiveMovement> eff = buildEffectiveMovements(raw, item, uoms, asOfDate);
        return evaluatePointValuation(item, booksFrom, asOfDate, eff, item.costingMethod(), meta.currencyScale());
    }

    /**
     * Computes exact current unit cost for an item as of {@code asOfDate}, used for valuing
     * Physical Stock surpluses without zero-cost distortion.
     */
    public BigDecimal resolveUnitCostAsOf(
        UUID companyId,
        ItemValuationMeta item,
        LocalDate asOfDate,
        int scale
    ) {
        if (item == null) {
            return BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP);
        }
        if ("AT_ZERO_COST".equals(normalizeCostingMethod(item.costingMethod()))) {
            return BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP);
        }
        LocalDate booksFrom = sequenceHelper.readBooksBeginningFrom(companyId);
        Map<UUID, UomConversionMeta> uoms = loadCompanyUoms(companyId);
        List<RawMovement> raw = loadActiveMovementsForItem(companyId, item.id(), asOfDate);
        List<EffectiveMovement> eff = buildEffectiveMovements(raw, item, uoms, asOfDate);
        PointValuation pv = evaluatePointValuation(item, booksFrom, asOfDate, eff, item.costingMethod(), scale);
        if (pv.closingRate().compareTo(BigDecimal.ZERO) > 0) {
            return pv.closingRate();
        }
        return resolveIndicativeUnitCost(item, eff).setScale(scale, RoundingMode.HALF_UP);
    }

    /**
     * Computes the chronological book stock quantity for a specific (item, godown, batch) as of
     * {@code asOfDate}, optionally excluding a voucher being altered.
     */
    public BigDecimal computeBatchBookQtyAsOf(
        UUID companyId,
        UUID stockItemId,
        UUID godownId,
        String batchName,
        LocalDate asOfDate,
        UUID excludeJournalId
    ) {
        UUID effectiveGodownId = godownId != null ? godownId : findMainLocationGodownId(companyId);
        String effectiveBatchName = (batchName == null || batchName.isBlank()) ? "Primary Batch" : batchName.trim();
        LocalDate effectiveAsOf = asOfDate != null ? asOfDate : LocalDate.of(2099, 12, 31);

        BigDecimal[] running = new BigDecimal[]{BigDecimal.ZERO};
        businessJdbcTemplate.query(
            """
            SELECT COALESCE(SUM(opening_qty), 0) AS open_qty
              FROM mc_stock_batch
             WHERE company_id = ?
               AND stock_item_id = ?
               AND godown_id = ?
               AND lower(batch_name) = lower(?)
            """,
            rs -> {
                BigDecimal oq = rs.getBigDecimal("open_qty");
                if (oq != null) {
                    running[0] = oq;
                }
            },
            companyId,
            stockItemId,
            effectiveGodownId,
            effectiveBatchName
        );

        Set<String> activeDeliveryTrackings = loadActiveTrackingKeys(companyId, "DELIVERY_NOTE", effectiveAsOf);
        Set<String> activeReceiptTrackings = loadActiveTrackingKeys(companyId, "RECEIPT_NOTE", effectiveAsOf);

        StringBuilder sql = new StringBuilder(
            """
            SELECT ia.journal_id, ia.movement_direction, ia.tracking_no, ia.physical_counted_qty,
                   vt.base_category, ba.actual_qty,
                   (SELECT COUNT(*) FROM mc_batch_allocation b2
                     WHERE b2.company_id = ia.company_id AND b2.inventory_allocation_id = ia.id) AS batch_cnt
              FROM mc_batch_allocation ba
              JOIN mc_inventory_allocation ia
                ON ia.company_id = ba.company_id AND ia.id = ba.inventory_allocation_id
              JOIN mc_journal j
                ON j.company_id = ia.company_id AND j.id = ia.journal_id
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
             WHERE ba.company_id = ?
               AND ia.stock_item_id = ?
               AND ba.godown_id = ?
               AND lower(ba.batch_name) = lower(?)
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND vt.moves_inventory = true
               AND j.effective_date <= ?
            """
        );
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(stockItemId);
        params.add(effectiveGodownId);
        params.add(effectiveBatchName);
        params.add(effectiveAsOf);
        if (excludeJournalId != null) {
            sql.append(" AND j.id <> ?");
            params.add(excludeJournalId);
        }
        sql.append(
            """
             ORDER BY j.effective_date ASC,
                      CASE
                          WHEN vt.base_category = 'PHYSICAL_STOCK' THEN 2
                          WHEN ia.movement_direction = 'INWARD'
                           AND vt.base_category NOT IN ('CREDIT_NOTE', 'REJECTIONS_IN') THEN 0
                          ELSE 1
                      END ASC,
                      COALESCE(j.post_seq, j.alter_id) ASC,
                      COALESCE(j.voucher_seq_no, 9223372036854775807) ASC,
                      ia.line_no ASC,
                      ba.id ASC
            """
        );

        businessJdbcTemplate.query(
            sql.toString(),
            rs -> {
                String cat = rs.getString("base_category");
                String trk = rs.getString("tracking_no");
                if (trk != null && !trk.isBlank()) {
                    String key = stockItemId + "|" + trk.trim();
                    if ("SALES".equals(cat) && activeDeliveryTrackings.contains(key)) {
                        return;
                    }
                    if ("PURCHASE".equals(cat) && activeReceiptTrackings.contains(key)) {
                        return;
                    }
                }
                BigDecimal physCount = rs.getBigDecimal("physical_counted_qty");
                long batchCnt = rs.getLong("batch_cnt");
                if ("PHYSICAL_STOCK".equals(cat) && physCount != null && batchCnt <= 1L) {
                    running[0] = physCount;
                    return;
                }
                BigDecimal qty = rs.getBigDecimal("actual_qty");
                BigDecimal signed = "INWARD".equals(rs.getString("movement_direction")) ? qty : qty.negate();
                running[0] = running[0].add(signed);
            },
            params.toArray()
        );
        return normalizeQtyScale6(running[0]);
    }

    PeriodValuationResult evaluateItemOverPeriod(
        ItemValuationMeta item,
        LocalDate booksFrom,
        LocalDate fromDate,
        LocalDate toDate,
        String costingMethod,
        int scale,
        List<RawMovement> rawMovementsUpToEnd,
        Map<UUID, UomConversionMeta> uoms
    ) {
        PointValuation opening;
        if (!fromDate.isAfter(booksFrom)) {
            BigDecimal openQty = item.openingQty();
            BigDecimal openVal = item.openingValue().setScale(scale, RoundingMode.HALF_UP);
            BigDecimal openRate = openQty.compareTo(BigDecimal.ZERO) > 0
                ? openVal.divide(openQty, scale, RoundingMode.HALF_UP)
                : item.openingRate().setScale(scale, RoundingMode.HALF_UP);
            opening = new PointValuation(openQty, openRate, openVal, openQty.compareTo(BigDecimal.ZERO) < 0);
        } else {
            LocalDate openAsOf = fromDate.minusDays(1);
            List<EffectiveMovement> openEff = buildEffectiveMovements(rawMovementsUpToEnd, item, uoms, openAsOf);
            opening = evaluatePointValuation(item, booksFrom, openAsOf, openEff, costingMethod, scale);
        }

        List<EffectiveMovement> closeEff = buildEffectiveMovements(rawMovementsUpToEnd, item, uoms, toDate);
        PointValuation closing = evaluatePointValuation(item, booksFrom, toDate, closeEff, costingMethod, scale);

        BigDecimal inwardQty = BigDecimal.ZERO;
        BigDecimal inwardVal = BigDecimal.ZERO;
        BigDecimal outwardQty = BigDecimal.ZERO;
        BigDecimal outwardVal = BigDecimal.ZERO;

        for (EffectiveMovement m : closeEff) {
            if (m.effectiveDate.isBefore(fromDate) || m.effectiveDate.isAfter(toDate) || m.skipPhysicalStock) {
                continue;
            }
            if ("INWARD".equals(m.direction)) {
                inwardQty = inwardQty.add(m.baseQty);
                inwardVal = inwardVal.add(m.amount);
            } else {
                outwardQty = outwardQty.add(m.baseQty);
                outwardVal = outwardVal.add(m.amount);
            }
        }

        return new PeriodValuationResult(
            opening.closingQty(),
            opening.closingRate(),
            opening.closingValue(),
            inwardQty,
            inwardVal.setScale(scale, RoundingMode.HALF_UP),
            outwardQty,
            outwardVal.setScale(scale, RoundingMode.HALF_UP),
            closing.closingQty(),
            closing.closingRate(),
            closing.closingValue()
        );
    }

    PointValuation evaluatePointValuation(
        ItemValuationMeta item,
        LocalDate booksFrom,
        LocalDate asOfDate,
        List<EffectiveMovement> effectiveMovements,
        String rawMethod,
        int scale
    ) {
        BigDecimal closingQty = item.openingQty();
        for (EffectiveMovement m : effectiveMovements) {
            if (m.skipPhysicalStock) {
                continue;
            }
            if ("INWARD".equals(m.direction)) {
                closingQty = closingQty.add(m.baseQty);
            } else {
                closingQty = closingQty.subtract(m.baseQty);
            }
        }

        String requestedMethod = rawMethod == null || rawMethod.isBlank()
            ? item.costingMethod()
            : rawMethod.trim().toUpperCase(Locale.ROOT);

        if (closingQty.compareTo(BigDecimal.ZERO) == 0) {
            return new PointValuation(
                BigDecimal.ZERO,
                BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP),
                BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP),
                false
            );
        }

        // Negative closing stock costing (GAP-W4-SRV-005): value shortage at last/avg/std cost, mark negativeStock=true
        if (closingQty.compareTo(BigDecimal.ZERO) < 0) {
            String normNeg = normalizeCostingMethod(requestedMethod);
            if ("AT_ZERO_COST".equals(normNeg) || "AT_ZERO_PRICE".equals(requestedMethod)) {
                return new PointValuation(
                    closingQty,
                    BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP),
                    BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP),
                    true
                );
            }
            BigDecimal unitCost = "STD_COST".equals(normNeg)
                ? (item.standardCost() != null ? item.standardCost() : item.openingRate())
                : resolveIndicativeUnitCost(item, effectiveMovements);
            BigDecimal negVal = closingQty.multiply(unitCost, HIGH_PREC).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal posRate = unitCost.setScale(scale, RoundingMode.HALF_UP);
            return new PointValuation(closingQty, posRate, negVal, true);
        }

        // Direct Market Valuation / NRV overrides or item-level NRV policy
        if ("LOWER_OF_COST_OR_NRV".equals(requestedMethod)) {
            PointValuation costVal = evaluateCostPointValuation(
                item, booksFrom, asOfDate, effectiveMovements, closingQty, item.costingMethod(), scale
            );
            BigDecimal nrvUnit = item.nrvUnitPrice() != null
                ? item.nrvUnitPrice()
                : evaluateMarketUnitRate(item, effectiveMovements, null);
            BigDecimal nrvVal = closingQty.multiply(nrvUnit, HIGH_PREC).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal lowerVal = costVal.closingValue().min(nrvVal);
            BigDecimal lowerRate = lowerVal.divide(closingQty, scale, RoundingMode.HALF_UP);
            return new PointValuation(closingQty, lowerRate, lowerVal, false);
        }
        if ("MARK_TO_MARKET".equals(requestedMethod)
            || "AVG_PRICE".equals(requestedMethod)
            || "LAST_SALE_PRICE".equals(requestedMethod)
            || "STD_PRICE".equals(requestedMethod)
            || "STD_SELLING_PRICE".equals(requestedMethod)
            || "AT_ZERO_PRICE".equals(requestedMethod)) {
            BigDecimal mktUnit = "MARK_TO_MARKET".equals(requestedMethod) && item.nrvUnitPrice() != null
                ? item.nrvUnitPrice()
                : evaluateMarketUnitRate(
                    item,
                    effectiveMovements,
                    "MARK_TO_MARKET".equals(requestedMethod) ? null : requestedMethod
                );
            BigDecimal mktVal = closingQty.multiply(mktUnit, HIGH_PREC).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal mktRate = mktVal.divide(closingQty, scale, RoundingMode.HALF_UP);
            return new PointValuation(closingQty, mktRate, mktVal, false);
        }

        PointValuation baseCostVal = evaluateCostPointValuation(
            item, booksFrom, asOfDate, effectiveMovements, closingQty, requestedMethod, scale
        );

        // Apply item-level LOWER_OF_COST_OR_NRV / MARK_TO_MARKET when no explicit costing override differs from item default
        boolean usingItemDefault = requestedMethod.equalsIgnoreCase(item.costingMethod());
        if (usingItemDefault && "LOWER_OF_COST_OR_NRV".equalsIgnoreCase(item.marketValuationMethod())) {
            BigDecimal nrvUnit = item.nrvUnitPrice() != null
                ? item.nrvUnitPrice()
                : evaluateMarketUnitRate(item, effectiveMovements, null);
            BigDecimal nrvVal = closingQty.multiply(nrvUnit, HIGH_PREC).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal lowerVal = baseCostVal.closingValue().min(nrvVal);
            BigDecimal lowerRate = lowerVal.divide(closingQty, scale, RoundingMode.HALF_UP);
            return new PointValuation(closingQty, lowerRate, lowerVal, false);
        }
        if (usingItemDefault && "MARK_TO_MARKET".equalsIgnoreCase(item.marketValuationMethod())) {
            BigDecimal nrvUnit = item.nrvUnitPrice() != null
                ? item.nrvUnitPrice()
                : evaluateMarketUnitRate(item, effectiveMovements, null);
            BigDecimal mktVal = closingQty.multiply(nrvUnit, HIGH_PREC).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal mktRate = mktVal.divide(closingQty, scale, RoundingMode.HALF_UP);
            return new PointValuation(closingQty, mktRate, mktVal, false);
        }
        return baseCostVal;
    }

    private PointValuation evaluateCostPointValuation(
        ItemValuationMeta item,
        LocalDate booksFrom,
        LocalDate asOfDate,
        List<EffectiveMovement> effectiveMovements,
        BigDecimal closingQty,
        String rawCostingMethod,
        int scale
    ) {
        String costingMethod = normalizeCostingMethod(rawCostingMethod);
        return switch (costingMethod) {
            case "AT_ZERO_COST" -> new PointValuation(
                closingQty,
                BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP),
                BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP),
                false
            );
            case "STD_COST" -> {
                BigDecimal stdUnit = item.standardCost() != null ? item.standardCost() : item.openingRate();
                BigDecimal val = closingQty.multiply(stdUnit, HIGH_PREC).setScale(scale, RoundingMode.HALF_UP);
                BigDecimal rate = val.divide(closingQty, scale, RoundingMode.HALF_UP);
                yield new PointValuation(closingQty, rate, val, false);
            }
            case "LAST_PURCHASE_COST" -> {
                BigDecimal lastUnitCost = item.openingRate();
                for (EffectiveMovement m : effectiveMovements) {
                    if ("INWARD".equals(m.direction)
                        && !m.isSalesReturn
                        && !m.isSameVoucherTransfer
                        && !m.isPhysicalSurplus
                        && m.baseQty.compareTo(BigDecimal.ZERO) > 0) {
                        lastUnitCost = m.amount.divide(m.baseQty, HIGH_PREC);
                    }
                }
                BigDecimal val = closingQty.multiply(lastUnitCost, HIGH_PREC).setScale(scale, RoundingMode.HALF_UP);
                BigDecimal rate = val.divide(closingQty, scale, RoundingMode.HALF_UP);
                yield new PointValuation(closingQty, rate, val, false);
            }
            case "AVG_COST" -> evaluatePeriodicAverageCost(item, booksFrom, asOfDate, effectiveMovements, closingQty, scale);
            case "AVG_COST_MONTHLY" -> evaluateMonthlyAverageCost(item, effectiveMovements, closingQty, scale);
            case "FIFO", "FIFO_PERPETUAL", "LIFO_ANNUAL", "LIFO_PERPETUAL" -> {
                List<MutableLayer> layers = buildSimulatedLayers(
                    item,
                    booksFrom,
                    effectiveMovements,
                    costingMethod,
                    scale
                );
                BigDecimal highVal = BigDecimal.ZERO;
                for (MutableLayer layer : layers) {
                    if (layer.remainingQty.compareTo(BigDecimal.ZERO) > 0) {
                        highVal = highVal.add(layer.remainingValue);
                    }
                }
                BigDecimal finalVal = highVal.setScale(scale, RoundingMode.HALF_UP);
                BigDecimal finalRate = finalVal.divide(closingQty, scale, RoundingMode.HALF_UP);
                yield new PointValuation(closingQty, finalRate, finalVal, false);
            }
            default -> evaluatePeriodicAverageCost(item, booksFrom, asOfDate, effectiveMovements, closingQty, scale);
        };
    }

    /**
     * Evaluates high-precision Market / NRV unit price per TallyPrime's 4 market valuation methods
     * (AVG_PRICE, LAST_SALE_PRICE, STD_PRICE / STD_SELLING_PRICE, AT_ZERO_PRICE) plus explicit nrvUnitPrice.
     */
    BigDecimal evaluateMarketUnitRate(
        ItemValuationMeta item,
        List<EffectiveMovement> effectiveMovements,
        String explicitMarketMethod
    ) {
        String method = explicitMarketMethod != null && !explicitMarketMethod.isBlank()
            ? explicitMarketMethod.trim().toUpperCase(Locale.ROOT)
            : (item.marketValuationMethod() == null || item.marketValuationMethod().isBlank()
                ? "AVG_PRICE"
                : item.marketValuationMethod().trim().toUpperCase(Locale.ROOT));

        return switch (method) {
            case "AT_ZERO_PRICE" -> BigDecimal.ZERO;
            case "STD_PRICE", "STD_SELLING_PRICE" -> {
                if (item.standardSellingPrice() != null) {
                    yield item.standardSellingPrice();
                }
                yield item.nrvUnitPrice() != null ? item.nrvUnitPrice() : BigDecimal.ZERO;
            }
            case "LAST_SALE_PRICE" -> {
                BigDecimal lastSaleRate = null;
                for (EffectiveMovement m : effectiveMovements) {
                    if ("OUTWARD".equals(m.direction)
                        && ("SALES".equals(m.baseCategory) || "DELIVERY_NOTE".equals(m.baseCategory))
                        && m.baseQty.compareTo(BigDecimal.ZERO) > 0) {
                        lastSaleRate = m.amount.divide(m.baseQty, HIGH_PREC);
                    }
                }
                if (lastSaleRate != null) {
                    yield lastSaleRate;
                }
                if (item.standardSellingPrice() != null) {
                    yield item.standardSellingPrice();
                }
                yield item.nrvUnitPrice() != null ? item.nrvUnitPrice() : BigDecimal.ZERO;
            }
            case "AVG_PRICE" -> {
                BigDecimal salesQty = BigDecimal.ZERO;
                BigDecimal salesVal = BigDecimal.ZERO;
                for (EffectiveMovement m : effectiveMovements) {
                    if ("OUTWARD".equals(m.direction)
                        && ("SALES".equals(m.baseCategory) || "DELIVERY_NOTE".equals(m.baseCategory))
                        && m.baseQty.compareTo(BigDecimal.ZERO) > 0) {
                        salesQty = salesQty.add(m.baseQty);
                        salesVal = salesVal.add(m.amount);
                    }
                }
                if (salesQty.compareTo(BigDecimal.ZERO) > 0) {
                    yield salesVal.divide(salesQty, HIGH_PREC);
                }
                if (item.standardSellingPrice() != null) {
                    yield item.standardSellingPrice();
                }
                yield item.nrvUnitPrice() != null ? item.nrvUnitPrice() : BigDecimal.ZERO;
            }
            default -> {
                if (item.nrvUnitPrice() != null) {
                    yield item.nrvUnitPrice();
                }
                if (item.standardSellingPrice() != null) {
                    yield item.standardSellingPrice();
                }
                yield evaluateMarketUnitRate(item, effectiveMovements, "LAST_SALE_PRICE");
            }
        };
    }

    private BigDecimal resolveIndicativeUnitCost(
        ItemValuationMeta item,
        List<EffectiveMovement> effectiveMovements
    ) {
        BigDecimal lastInRate = null;
        BigDecimal poolQty = item.openingQty().max(BigDecimal.ZERO);
        BigDecimal poolVal = item.openingValue().max(BigDecimal.ZERO);
        for (EffectiveMovement m : effectiveMovements) {
            if (m.skipPhysicalStock) {
                continue;
            }
            if ("INWARD".equals(m.direction)
                && !m.isSalesReturn
                && !m.isSameVoucherTransfer
                && !m.isPhysicalSurplus
                && m.baseQty.compareTo(BigDecimal.ZERO) > 0) {
                lastInRate = m.amount.divide(m.baseQty, HIGH_PREC);
                poolQty = poolQty.add(m.baseQty);
                poolVal = poolVal.add(m.amount);
            }
        }
        if (lastInRate != null && lastInRate.compareTo(BigDecimal.ZERO) > 0) {
            return lastInRate;
        }
        if (poolQty.compareTo(BigDecimal.ZERO) > 0 && poolVal.compareTo(BigDecimal.ZERO) > 0) {
            return poolVal.divide(poolQty, HIGH_PREC);
        }
        if (item.standardCost() != null && item.standardCost().compareTo(BigDecimal.ZERO) > 0) {
            return item.standardCost();
        }
        return item.openingRate() != null ? item.openingRate() : BigDecimal.ZERO;
    }

    /**
     * TallyPrime Monthly Weighted Average ("Avg. Cost Monthly") with MathContext.DECIMAL128:
     * Recomputes weighted average at the end of each calendar month, carrying each month's
     * closing stock forward as the next month's opening pool.
     */
    private PointValuation evaluateMonthlyAverageCost(
        ItemValuationMeta item,
        List<EffectiveMovement> movements,
        BigDecimal closingQty,
        int scale
    ) {
        BigDecimal runningQty = item.openingQty();
        BigDecimal runningVal = item.openingValue();
        BigDecimal lastRate = item.openingQty().compareTo(BigDecimal.ZERO) > 0
            ? item.openingValue().divide(item.openingQty(), HIGH_PREC)
            : (item.openingRate() != null ? item.openingRate() : BigDecimal.ZERO);

        Map<YearMonth, List<EffectiveMovement>> byMonth = new TreeMap<>();
        for (EffectiveMovement m : movements) {
            if (!m.skipPhysicalStock) {
                byMonth.computeIfAbsent(YearMonth.from(m.effectiveDate), k -> new ArrayList<>()).add(m);
            }
        }

        for (List<EffectiveMovement> monthMoves : byMonth.values()) {
            BigDecimal monthPoolQty = runningQty.max(BigDecimal.ZERO);
            BigDecimal monthPoolVal = runningVal.max(BigDecimal.ZERO);

            for (EffectiveMovement m : monthMoves) {
                if (m.isSameVoucherTransfer) {
                    if ("INWARD".equals(m.direction) && m.transferAdditionalCost.compareTo(BigDecimal.ZERO) > 0) {
                        monthPoolVal = monthPoolVal.add(m.transferAdditionalCost);
                    }
                    continue;
                }
                if ("INWARD".equals(m.direction)) {
                    runningQty = runningQty.add(m.baseQty);
                    if (!m.isSalesReturn) {
                        BigDecimal addVal = (m.isPhysicalSurplus && m.amount.compareTo(BigDecimal.ZERO) == 0)
                            ? m.baseQty.multiply(
                                monthPoolQty.compareTo(BigDecimal.ZERO) > 0
                                    ? monthPoolVal.divide(monthPoolQty, HIGH_PREC)
                                    : lastRate,
                                HIGH_PREC
                            )
                            : m.amount;
                        monthPoolQty = monthPoolQty.add(m.baseQty);
                        monthPoolVal = monthPoolVal.add(addVal);
                    }
                } else if (m.isPurchaseReturn) {
                    runningQty = runningQty.subtract(m.baseQty);
                    monthPoolQty = monthPoolQty.subtract(m.baseQty);
                    monthPoolVal = monthPoolVal.subtract(m.amount);
                } else {
                    runningQty = runningQty.subtract(m.baseQty);
                }
            }

            if (monthPoolQty.compareTo(BigDecimal.ZERO) > 0 && monthPoolVal.compareTo(BigDecimal.ZERO) > 0) {
                lastRate = monthPoolVal.divide(monthPoolQty, HIGH_PREC);
            }
            runningVal = runningQty.compareTo(BigDecimal.ZERO) > 0
                ? runningQty.multiply(lastRate, HIGH_PREC)
                : BigDecimal.ZERO;
        }

        BigDecimal closingValue = closingQty.multiply(lastRate, HIGH_PREC)
            .setScale(scale, RoundingMode.HALF_UP);
        BigDecimal closingRate = closingValue.divide(closingQty, scale, RoundingMode.HALF_UP);
        return new PointValuation(closingQty, closingRate, closingValue, false);
    }

    /**
     * TallyPrime Periodic/Annual Weighted Average ("Avg. Cost") with MathContext.DECIMAL128:
     * Net Inward Pool = Opening + Purchases/Receipts/Mfg - Purchase Returns (Debit Notes).
     * Final rounding HALF_UP to company.currencyScale occurs strictly once on closingValue.
     */
    private PointValuation evaluatePeriodicAverageCost(
        ItemValuationMeta item,
        LocalDate booksFrom,
        LocalDate asOfDate,
        List<EffectiveMovement> movements,
        BigDecimal closingQty,
        int scale
    ) {
        LocalDate fyStart = indianFiscalYearStart(booksFrom, asOfDate);
        BigDecimal poolQty;
        BigDecimal poolValue;

        if (!fyStart.isAfter(booksFrom)) {
            poolQty = item.openingQty();
            poolValue = item.openingValue();
        } else {
            LocalDate priorFyEnd = fyStart.minusDays(1);
            List<EffectiveMovement> priorMovements = movements.stream()
                .filter(m -> !m.effectiveDate.isAfter(priorFyEnd))
                .toList();
            PointValuation priorClosing = evaluatePointValuation(
                item,
                booksFrom,
                priorFyEnd,
                priorMovements,
                "AVG_COST",
                scale
            );
            poolQty = priorClosing.closingQty().max(BigDecimal.ZERO);
            poolValue = priorClosing.closingValue().max(BigDecimal.ZERO);
        }

        for (EffectiveMovement m : movements) {
            if (m.effectiveDate.isBefore(fyStart) || m.skipPhysicalStock) {
                continue;
            }
            if (m.isSameVoucherTransfer) {
                if ("INWARD".equals(m.direction) && m.transferAdditionalCost.compareTo(BigDecimal.ZERO) > 0) {
                    poolValue = poolValue.add(m.transferAdditionalCost);
                }
                continue;
            }
            if ("INWARD".equals(m.direction) && !m.isSalesReturn) {
                if (m.isPhysicalSurplus && m.amount.compareTo(BigDecimal.ZERO) == 0) {
                    BigDecimal currentAvg = poolQty.compareTo(BigDecimal.ZERO) > 0
                        ? poolValue.divide(poolQty, HIGH_PREC)
                        : (item.standardCost() != null ? item.standardCost() : item.openingRate());
                    poolQty = poolQty.add(m.baseQty);
                    poolValue = poolValue.add(m.baseQty.multiply(currentAvg, HIGH_PREC));
                } else {
                    poolQty = poolQty.add(m.baseQty);
                    poolValue = poolValue.add(m.amount);
                }
            } else if ("OUTWARD".equals(m.direction) && m.isPurchaseReturn) {
                poolQty = poolQty.subtract(m.baseQty);
                poolValue = poolValue.subtract(m.amount);
            }
        }

        BigDecimal highPrecAvgUnitCost;
        if (poolQty.compareTo(BigDecimal.ZERO) > 0 && poolValue.compareTo(BigDecimal.ZERO) > 0) {
            highPrecAvgUnitCost = poolValue.divide(poolQty, HIGH_PREC);
        } else {
            highPrecAvgUnitCost = item.openingRate();
        }

        BigDecimal closingValue = closingQty.multiply(highPrecAvgUnitCost, HIGH_PREC)
            .setScale(scale, RoundingMode.HALF_UP);
        BigDecimal closingRate = closingValue.divide(closingQty, scale, RoundingMode.HALF_UP);
        return new PointValuation(closingQty, closingRate, closingValue, false);
    }

    List<MutableLayer> buildSimulatedLayers(
        ItemValuationMeta item,
        LocalDate booksFrom,
        List<EffectiveMovement> movements,
        String rawCostingMethod,
        int scale
    ) {
        String costingMethod = normalizeCostingMethod(rawCostingMethod);
        if ("LIFO_ANNUAL".equals(costingMethod) && !movements.isEmpty()) {
            return simulateAnnualLifoLayers(item, booksFrom, movements, scale);
        }

        List<MutableLayer> layers = new ArrayList<>();
        BigDecimal pendingShortageQty = BigDecimal.ZERO;
        LocalDate effectiveStart = booksFrom;

        // Annual FIFO ("FIFO" / "FIFO_ANNUAL") consolidates prior FY closing stock into a single FY-opening layer;
        // "FIFO_PERPETUAL" retains individual purchase layers continuously across FY boundaries.
        if ("FIFO".equals(costingMethod) && !movements.isEmpty()) {
            LocalDate maxDate = movements.getLast().effectiveDate;
            LocalDate fyStart = indianFiscalYearStart(booksFrom, maxDate);
            if (fyStart.isAfter(booksFrom)) {
                effectiveStart = fyStart;
                LocalDate priorEnd = fyStart.minusDays(1);
                List<EffectiveMovement> priorMovements = movements.stream()
                    .filter(m -> !m.effectiveDate.isAfter(priorEnd))
                    .toList();
                PointValuation priorClosing = evaluatePointValuation(
                    item,
                    booksFrom,
                    priorEnd,
                    priorMovements,
                    "FIFO",
                    scale
                );
                if (priorClosing.closingQty().compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal unit = priorClosing.closingValue().divide(priorClosing.closingQty(), HIGH_PREC);
                    layers.add(new MutableLayer(
                        true,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        fyStart,
                        priorClosing.closingQty(),
                        priorClosing.closingQty(),
                        priorClosing.closingValue(),
                        priorClosing.closingValue(),
                        unit
                    ));
                } else if (priorClosing.closingQty().compareTo(BigDecimal.ZERO) < 0) {
                    pendingShortageQty = priorClosing.closingQty().abs();
                }
            }
        }

        if (effectiveStart.equals(booksFrom) && item.openingQty().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal openUnit = item.openingValue().divide(item.openingQty(), HIGH_PREC);
            layers.add(new MutableLayer(
                true,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                booksFrom,
                item.openingQty(),
                item.openingQty(),
                item.openingValue(),
                item.openingValue(),
                openUnit
            ));
        }

        BigDecimal fallbackRate = item.standardCost() != null && item.standardCost().compareTo(BigDecimal.ZERO) > 0
            ? item.standardCost()
            : item.openingRate();

        for (EffectiveMovement m : movements) {
            if ("FIFO".equals(costingMethod) && m.effectiveDate.isBefore(effectiveStart)) {
                continue;
            }
            if (m.skipPhysicalStock) {
                continue;
            }
            if (m.isSameVoucherTransfer) {
                if ("INWARD".equals(m.direction) && m.transferAdditionalCost.compareTo(BigDecimal.ZERO) > 0) {
                    capitalizeTransferAdditionalCostOnLayers(layers, m.transferAdditionalCost);
                }
                continue;
            }
            if ("INWARD".equals(m.direction)) {
                BigDecimal layerVal = m.amount;
                if (m.isSalesReturn || (m.isPhysicalSurplus && m.amount.compareTo(BigDecimal.ZERO) == 0)) {
                    BigDecimal currentAvg = currentWeightedCost(layers, fallbackRate);
                    layerVal = m.baseQty.multiply(currentAvg, HIGH_PREC);
                }
                BigDecimal unitCost = m.baseQty.compareTo(BigDecimal.ZERO) > 0
                    ? layerVal.divide(m.baseQty, HIGH_PREC)
                    : BigDecimal.ZERO;

                // Mid-period negative stock offset (GAP-W4-SRV-003): clear accumulated deficit before adding layer qty
                BigDecimal remainingQty = m.baseQty;
                if (pendingShortageQty.compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal offset = remainingQty.min(pendingShortageQty);
                    pendingShortageQty = pendingShortageQty.subtract(offset);
                    remainingQty = remainingQty.subtract(offset);
                }
                BigDecimal remainingVal = remainingQty.multiply(unitCost, HIGH_PREC);

                layers.add(new MutableLayer(
                    false,
                    m.journalId,
                    m.allocationId,
                    m.godownId,
                    m.stockBatchId,
                    m.partyLedgerId,
                    m.voucherNumber,
                    m.supplierInvoiceNo,
                    m.trackingNo,
                    m.effectiveDate,
                    m.baseQty,
                    remainingQty,
                    layerVal,
                    remainingVal,
                    unitCost
                ));
            } else if (m.isPurchaseReturn) {
                BigDecimal unfulfilled = applyPurchaseReturnToInwardLayer(layers, m);
                if (unfulfilled.compareTo(BigDecimal.ZERO) > 0) {
                    pendingShortageQty = pendingShortageQty.add(unfulfilled);
                }
            } else {
                BigDecimal unfulfilled = consumeOutwardFromLayers(
                    layers,
                    m.baseQty,
                    "LIFO_PERPETUAL".equals(costingMethod)
                );
                if (unfulfilled.compareTo(BigDecimal.ZERO) > 0) {
                    pendingShortageQty = pendingShortageQty.add(unfulfilled);
                }
            }
        }
        return layers;
    }

    private void capitalizeTransferAdditionalCostOnLayers(List<MutableLayer> layers, BigDecimal extraCost) {
        BigDecimal totalRemQty = BigDecimal.ZERO;
        for (MutableLayer layer : layers) {
            if (layer.remainingQty.compareTo(BigDecimal.ZERO) > 0) {
                totalRemQty = totalRemQty.add(layer.remainingQty);
            }
        }
        if (totalRemQty.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        for (MutableLayer layer : layers) {
            if (layer.remainingQty.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            BigDecimal share = extraCost.multiply(layer.remainingQty, HIGH_PREC).divide(totalRemQty, HIGH_PREC);
            layer.inwardValue = layer.inwardValue.add(share);
            layer.remainingValue = layer.remainingValue.add(share);
            layer.unitCostHighPrec = layer.remainingValue.divide(layer.remainingQty, HIGH_PREC);
        }
    }

    private List<MutableLayer> simulateAnnualLifoLayers(
        ItemValuationMeta item,
        LocalDate booksFrom,
        List<EffectiveMovement> movements,
        int scale
    ) {
        LocalDate maxDate = movements.getLast().effectiveDate;
        LocalDate fyStart = indianFiscalYearStart(booksFrom, maxDate);
        List<MutableLayer> layers = new ArrayList<>();
        BigDecimal netOutwardInFy = BigDecimal.ZERO;

        if (!fyStart.isAfter(booksFrom)) {
            if (item.openingQty().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal openUnit = item.openingValue().divide(item.openingQty(), HIGH_PREC);
                layers.add(new MutableLayer(
                    true,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    booksFrom,
                    item.openingQty(),
                    item.openingQty(),
                    item.openingValue(),
                    item.openingValue(),
                    openUnit
                ));
            }
        } else {
            LocalDate priorEnd = fyStart.minusDays(1);
            List<EffectiveMovement> prior = movements.stream()
                .filter(m -> !m.effectiveDate.isAfter(priorEnd))
                .toList();
            PointValuation pv = evaluatePointValuation(item, booksFrom, priorEnd, prior, "LIFO_ANNUAL", scale);
            if (pv.closingQty().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal unit = pv.closingValue().divide(pv.closingQty(), HIGH_PREC);
                layers.add(new MutableLayer(
                    true,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    fyStart,
                    pv.closingQty(),
                    pv.closingQty(),
                    pv.closingValue(),
                    pv.closingValue(),
                    unit
                ));
            } else if (pv.closingQty().compareTo(BigDecimal.ZERO) < 0) {
                netOutwardInFy = netOutwardInFy.add(pv.closingQty().abs());
            }
        }

        BigDecimal fallbackRate = item.standardCost() != null && item.standardCost().compareTo(BigDecimal.ZERO) > 0
            ? item.standardCost()
            : item.openingRate();

        for (EffectiveMovement m : movements) {
            if (m.effectiveDate.isBefore(fyStart) || m.skipPhysicalStock) {
                continue;
            }
            if (m.isSameVoucherTransfer) {
                if ("INWARD".equals(m.direction) && m.transferAdditionalCost.compareTo(BigDecimal.ZERO) > 0) {
                    capitalizeTransferAdditionalCostOnLayers(layers, m.transferAdditionalCost);
                }
                continue;
            }
            if ("INWARD".equals(m.direction)) {
                if (m.isSalesReturn) {
                    netOutwardInFy = netOutwardInFy.subtract(m.baseQty);
                } else {
                    BigDecimal layerVal = (m.isPhysicalSurplus && m.amount.compareTo(BigDecimal.ZERO) == 0)
                        ? m.baseQty.multiply(currentWeightedCost(layers, fallbackRate), HIGH_PREC)
                        : m.amount;
                    BigDecimal unit = m.baseQty.compareTo(BigDecimal.ZERO) > 0
                        ? layerVal.divide(m.baseQty, HIGH_PREC)
                        : BigDecimal.ZERO;
                    layers.add(new MutableLayer(
                        false,
                        m.journalId,
                        m.allocationId,
                        m.godownId,
                        m.stockBatchId,
                        m.partyLedgerId,
                        m.voucherNumber,
                        m.supplierInvoiceNo,
                        m.trackingNo,
                        m.effectiveDate,
                        m.baseQty,
                        m.baseQty,
                        layerVal,
                        layerVal,
                        unit
                    ));
                }
            } else if (m.isPurchaseReturn) {
                BigDecimal unfulfilled = applyPurchaseReturnToInwardLayer(layers, m);
                if (unfulfilled.compareTo(BigDecimal.ZERO) > 0) {
                    netOutwardInFy = netOutwardInFy.add(unfulfilled);
                }
            } else {
                netOutwardInFy = netOutwardInFy.add(m.baseQty);
            }
        }

        if (netOutwardInFy.compareTo(BigDecimal.ZERO) > 0) {
            consumeOutwardFromLayers(layers, netOutwardInFy, true);
        }
        return layers;
    }

    private BigDecimal applyPurchaseReturnToInwardLayer(List<MutableLayer> layers, EffectiveMovement debitNote) {
        BigDecimal remReturnQty = debitNote.baseQty;
        BigDecimal returnUnitRate = debitNote.baseQty.compareTo(BigDecimal.ZERO) > 0
            ? debitNote.amount.divide(debitNote.baseQty, 6, RoundingMode.HALF_UP)
            : BigDecimal.ZERO;

        // 1. Exact linkedInwardAllocationId match
        if (debitNote.linkedInwardAllocationId != null) {
            for (MutableLayer layer : layers) {
                if (debitNote.linkedInwardAllocationId.equals(layer.sourceAllocationId)
                    && layer.remainingQty.compareTo(BigDecimal.ZERO) > 0) {
                    remReturnQty = deductFromSpecificLayer(layer, remReturnQty, debitNote.amount, debitNote.baseQty);
                    if (remReturnQty.compareTo(BigDecimal.ZERO) <= 0) {
                        return BigDecimal.ZERO;
                    }
                }
            }
        }

        // 1b. Exact trackingNo match (e.g., REJECTIONS_OUT against RECEIPT_NOTE inward layer)
        if (debitNote.trackingNo != null && !debitNote.trackingNo.isBlank()) {
            for (int i = layers.size() - 1; i >= 0; i--) {
                MutableLayer layer = layers.get(i);
                if (layer.remainingQty.compareTo(BigDecimal.ZERO) > 0
                    && layer.trackingNo != null
                    && debitNote.trackingNo.trim().equalsIgnoreCase(layer.trackingNo.trim())) {
                    remReturnQty = deductFromSpecificLayer(layer, remReturnQty, debitNote.amount, debitNote.baseQty);
                    if (remReturnQty.compareTo(BigDecimal.ZERO) <= 0) {
                        return BigDecimal.ZERO;
                    }
                }
            }
        }

        // 2. Match supplier invoice / voucher number + party
        if (debitNote.supplierInvoiceNo != null && !debitNote.supplierInvoiceNo.isBlank()) {
            for (int i = layers.size() - 1; i >= 0; i--) {
                MutableLayer layer = layers.get(i);
                if (layer.remainingQty.compareTo(BigDecimal.ZERO) > 0
                    && (debitNote.supplierInvoiceNo.equalsIgnoreCase(layer.supplierInvoiceNo)
                        || debitNote.supplierInvoiceNo.equalsIgnoreCase(layer.voucherNumber))) {
                    remReturnQty = deductFromSpecificLayer(layer, remReturnQty, debitNote.amount, debitNote.baseQty);
                    if (remReturnQty.compareTo(BigDecimal.ZERO) <= 0) {
                        return BigDecimal.ZERO;
                    }
                }
            }
        }

        // 3. Match same party + matching unit cost (or matching unit cost across inward layers)
        for (int pass = 0; pass < 2; pass++) {
            boolean requireSameParty = pass == 0 && debitNote.partyLedgerId != null;
            for (int i = layers.size() - 1; i >= 0; i--) {
                MutableLayer layer = layers.get(i);
                if (layer.remainingQty.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                if (requireSameParty && !debitNote.partyLedgerId.equals(layer.partyLedgerId)) {
                    continue;
                }
                BigDecimal layerUnit6 = layer.unitCostHighPrec.setScale(6, RoundingMode.HALF_UP);
                if (layerUnit6.compareTo(returnUnitRate) == 0) {
                    remReturnQty = deductFromSpecificLayer(layer, remReturnQty, debitNote.amount, debitNote.baseQty);
                    if (remReturnQty.compareTo(BigDecimal.ZERO) <= 0) {
                        return BigDecimal.ZERO;
                    }
                }
            }
        }

        // 4. Fallback: reduce latest available inward layer and return any unfulfilled shortage
        return consumeOutwardFromLayers(layers, remReturnQty, true);
    }

    private BigDecimal deductFromSpecificLayer(
        MutableLayer layer,
        BigDecimal remReturnQty,
        BigDecimal totalReturnAmount,
        BigDecimal totalReturnQty
    ) {
        BigDecimal take = remReturnQty.min(layer.remainingQty);
        BigDecimal takeVal = totalReturnQty.compareTo(BigDecimal.ZERO) > 0
            ? totalReturnAmount.multiply(take, HIGH_PREC).divide(totalReturnQty, HIGH_PREC)
            : take.multiply(layer.unitCostHighPrec, HIGH_PREC);
        layer.inwardQty = layer.inwardQty.subtract(take).max(BigDecimal.ZERO);
        layer.remainingQty = layer.remainingQty.subtract(take).max(BigDecimal.ZERO);
        layer.inwardValue = layer.inwardValue.subtract(takeVal).max(BigDecimal.ZERO);
        layer.remainingValue = layer.remainingValue.subtract(takeVal).max(BigDecimal.ZERO);
        if (layer.remainingQty.compareTo(BigDecimal.ZERO) > 0) {
            layer.unitCostHighPrec = layer.remainingValue.divide(layer.remainingQty, HIGH_PREC);
        }
        return remReturnQty.subtract(take);
    }

    private BigDecimal consumeOutwardFromLayers(List<MutableLayer> layers, BigDecimal outwardQty, boolean lifoOrder) {
        BigDecimal rem = outwardQty;
        if (lifoOrder) {
            for (int i = layers.size() - 1; i >= 0 && rem.compareTo(BigDecimal.ZERO) > 0; i--) {
                rem = takeFromLayer(layers.get(i), rem);
            }
        } else {
            for (int i = 0; i < layers.size() && rem.compareTo(BigDecimal.ZERO) > 0; i++) {
                rem = takeFromLayer(layers.get(i), rem);
            }
        }
        return rem;
    }

    private BigDecimal takeFromLayer(MutableLayer layer, BigDecimal rem) {
        if (layer.remainingQty.compareTo(BigDecimal.ZERO) <= 0) {
            return rem;
        }
        if (layer.remainingQty.compareTo(rem) <= 0) {
            BigDecimal taken = layer.remainingQty;
            layer.remainingQty = BigDecimal.ZERO;
            layer.remainingValue = BigDecimal.ZERO;
            return rem.subtract(taken);
        }
        layer.remainingQty = layer.remainingQty.subtract(rem);
        layer.remainingValue = layer.remainingQty.multiply(layer.unitCostHighPrec, HIGH_PREC);
        return BigDecimal.ZERO;
    }

    private BigDecimal currentWeightedCost(List<MutableLayer> layers, BigDecimal fallbackRate) {
        BigDecimal totalQty = BigDecimal.ZERO;
        BigDecimal totalVal = BigDecimal.ZERO;
        for (MutableLayer layer : layers) {
            if (layer.remainingQty.compareTo(BigDecimal.ZERO) > 0) {
                totalQty = totalQty.add(layer.remainingQty);
                totalVal = totalVal.add(layer.remainingValue);
            }
        }
        if (totalQty.compareTo(BigDecimal.ZERO) > 0) {
            return totalVal.divide(totalQty, HIGH_PREC);
        }
        return fallbackRate != null ? fallbackRate : BigDecimal.ZERO;
    }

    private BigDecimal estimateOutwardConsumptionValue(
        UUID companyId,
        ItemValuationMeta item,
        LocalDate booksFrom,
        LocalDate asOfDate,
        BigDecimal requiredQty,
        int scale,
        Map<UUID, UomConversionMeta> uoms
    ) {
        List<RawMovement> raw = loadActiveMovementsForItem(companyId, item.id(), asOfDate);
        List<EffectiveMovement> eff = buildEffectiveMovements(raw, item, uoms, asOfDate);
        PointValuation before = evaluatePointValuation(item, booksFrom, asOfDate, eff, item.costingMethod(), scale);
        if (before.closingQty().compareTo(BigDecimal.ZERO) <= 0) {
            BigDecimal fallback = item.standardCost() != null ? item.standardCost() : item.openingRate();
            return requiredQty.multiply(fallback, HIGH_PREC).setScale(scale, RoundingMode.HALF_UP);
        }
        String norm = normalizeCostingMethod(item.costingMethod());
        if ("FIFO".equals(norm)
            || "FIFO_PERPETUAL".equals(norm)
            || "LIFO_ANNUAL".equals(norm)
            || "LIFO_PERPETUAL".equals(norm)) {
            List<MutableLayer> layers = buildSimulatedLayers(item, booksFrom, eff, norm, scale);
            BigDecimal rem = requiredQty;
            BigDecimal consumedVal = BigDecimal.ZERO;
            boolean lifo = norm.startsWith("LIFO");
            int start = lifo ? layers.size() - 1 : 0;
            int step = lifo ? -1 : 1;
            for (int i = start; i >= 0 && i < layers.size() && rem.compareTo(BigDecimal.ZERO) > 0; i += step) {
                MutableLayer l = layers.get(i);
                if (l.remainingQty.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                BigDecimal take = rem.min(l.remainingQty);
                consumedVal = consumedVal.add(take.multiply(l.unitCostHighPrec, HIGH_PREC));
                rem = rem.subtract(take);
            }
            if (rem.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal unit = before.closingValue().divide(before.closingQty(), HIGH_PREC);
                consumedVal = consumedVal.add(rem.multiply(unit, HIGH_PREC));
            }
            return consumedVal.setScale(scale, RoundingMode.HALF_UP);
        }
        BigDecimal unitHigh = before.closingValue().divide(before.closingQty(), HIGH_PREC);
        return requiredQty.multiply(unitHigh, HIGH_PREC).setScale(scale, RoundingMode.HALF_UP);
    }

    private List<SupplyChainReportDtos.ManufacturingAdditionalCostLineDto> buildManufacturingAdditionalCostLines(
        UUID companyId,
        BomHeaderRow bom,
        BigDecimal finishedQty,
        BigDecimal componentTotalCost,
        List<SupplyChainReportDtos.ManufacturingAdditionalCostInput> overrides,
        int scale
    ) {
        Set<UUID> ledgerIds = new HashSet<>();
        if (overrides != null && !overrides.isEmpty()) {
            for (SupplyChainReportDtos.ManufacturingAdditionalCostInput in : overrides) {
                if (in != null && in.ledgerId() != null) {
                    ledgerIds.add(in.ledgerId());
                }
            }
        } else {
            for (InventoryMasterDtos.BomAdditionalCostRuleDto r : parseBomCostRules(bom.rulesJson())) {
                if (r != null && r.ledgerId() != null) {
                    ledgerIds.add(r.ledgerId());
                }
            }
        }
        Map<UUID, String> ledgerNames = loadLedgerNamesByIds(companyId, ledgerIds);

        List<SupplyChainReportDtos.ManufacturingAdditionalCostLineDto> lines = new ArrayList<>();
        if (overrides != null && !overrides.isEmpty()) {
            for (SupplyChainReportDtos.ManufacturingAdditionalCostInput in : overrides) {
                if (in == null) {
                    continue;
                }
                BigDecimal computed = BigDecimal.ZERO;
                String basis;
                String rateOrAmt;
                if (in.amount() != null && !in.amount().isBlank()) {
                    BigDecimal amt = ExactMoneyValidator.parseAndValidateBoundedDecimal(
                        in.amount(),
                        6,
                        BigDecimal.ZERO,
                        null,
                        false,
                        "additionalCost.amount"
                    );
                    computed = amt.setScale(scale, RoundingMode.HALF_UP);
                    basis = "FIXED_AMOUNT";
                    rateOrAmt = ExactMoneyValidator.formatExactScale(computed, scale);
                } else if (in.pct() != null && !in.pct().isBlank()) {
                    BigDecimal pct = ExactMoneyValidator.parseAndValidateBoundedDecimal(
                        in.pct(),
                        6,
                        BigDecimal.ZERO,
                        HUNDRED,
                        false,
                        "additionalCost.pct"
                    );
                    computed = componentTotalCost.multiply(pct, HIGH_PREC)
                        .divide(HUNDRED, scale, RoundingMode.HALF_UP);
                    basis = "PERCENTAGE";
                    rateOrAmt = ExactMoneyValidator.formatPlainDecimal(pct);
                } else if (in.rateOrAmount() != null && !in.rateOrAmount().isBlank()) {
                    BigDecimal val = ExactMoneyValidator.parseAndValidateBoundedDecimal(
                        in.rateOrAmount(),
                        6,
                        BigDecimal.ZERO,
                        null,
                        false,
                        "additionalCost.rateOrAmount"
                    );
                    if ("PERCENTAGE".equalsIgnoreCase(in.calculationBasis())) {
                        computed = componentTotalCost.multiply(val, HIGH_PREC)
                            .divide(HUNDRED, scale, RoundingMode.HALF_UP);
                        basis = "PERCENTAGE";
                        rateOrAmt = ExactMoneyValidator.formatPlainDecimal(val);
                    } else {
                        computed = val.setScale(scale, RoundingMode.HALF_UP);
                        basis = "FIXED_AMOUNT";
                        rateOrAmt = ExactMoneyValidator.formatExactScale(computed, scale);
                    }
                } else {
                    continue;
                }
                String lName = in.ledgerId() != null ? ledgerNames.get(in.ledgerId()) : null;
                String desc = in.description() != null && !in.description().isBlank()
                    ? in.description().trim()
                    : (lName != null ? lName : "Additional Cost");
                String amtStr = ExactMoneyValidator.formatExactScale(computed, scale);
                lines.add(new SupplyChainReportDtos.ManufacturingAdditionalCostLineDto(
                    in.ledgerId(),
                    lName,
                    desc,
                    basis,
                    basis,
                    rateOrAmt,
                    amtStr,
                    amtStr
                ));
            }
            return lines;
        }

        List<InventoryMasterDtos.BomAdditionalCostRuleDto> rules = parseBomCostRules(bom.rulesJson());
        for (InventoryMasterDtos.BomAdditionalCostRuleDto r : rules) {
            if (r == null) {
                continue;
            }
            String rawVal = r.rateOrAmount() != null ? r.rateOrAmount() : (r.pct() != null ? r.pct() : r.amount());
            if (rawVal == null || rawVal.isBlank()) {
                continue;
            }
            BigDecimal val = new BigDecimal(rawVal.trim());
            boolean isPct = "PERCENTAGE".equalsIgnoreCase(r.calculationBasis())
                || (r.calculationBasis() == null && r.pct() != null);
            BigDecimal computed;
            String basis;
            if (isPct) {
                computed = componentTotalCost.multiply(val, HIGH_PREC)
                    .divide(HUNDRED, scale, RoundingMode.HALF_UP);
                basis = "PERCENTAGE";
            } else {
                computed = val.multiply(finishedQty, HIGH_PREC)
                    .divide(bom.unitOfManufacture(), scale, RoundingMode.HALF_UP);
                basis = "FIXED_AMOUNT";
            }
            String lName = r.ledgerName() != null && !r.ledgerName().isBlank()
                ? r.ledgerName()
                : (r.ledgerId() != null ? ledgerNames.get(r.ledgerId()) : null);
            String desc = r.description() != null && !r.description().isBlank()
                ? r.description().trim()
                : (lName != null ? lName : "Additional Cost");
            String amtStr = ExactMoneyValidator.formatExactScale(computed, scale);
            lines.add(new SupplyChainReportDtos.ManufacturingAdditionalCostLineDto(
                r.ledgerId(),
                lName,
                desc,
                basis,
                basis,
                ExactMoneyValidator.formatPlainDecimal(val),
                amtStr,
                amtStr
            ));
        }
        return lines;
    }

    private Map<UUID, String> loadLedgerNamesByIds(UUID companyId, Set<UUID> ledgerIds) {
        if (ledgerIds == null || ledgerIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> map = new HashMap<>();
        for (UUID ledgerId : ledgerIds) {
            businessJdbcTemplate.query(
                "SELECT id, name FROM mc_ledger WHERE company_id = ? AND id = ?",
                rs -> {
                    map.put(rs.getObject("id", UUID.class), rs.getString("name"));
                },
                companyId,
                ledgerId
            );
        }
        return map;
    }

    private List<InventoryMasterDtos.BomAdditionalCostRuleDto> parseBomCostRules(String json) {
        if (json == null || json.isBlank() || "[]".equals(json.trim())) {
            return List.of();
        }
        try {
            return objectMapper.readValue(
                json,
                new TypeReference<List<InventoryMasterDtos.BomAdditionalCostRuleDto>>() { }
            );
        } catch (JacksonException ignored) {
            return List.of();
        }
    }

    /**
     * Resolves deterministic same-day Inward-Before-Outward ordering, trackingNo deduplication
     * (Receipt Note -> Purchase, Delivery Note -> Sales), inter-godown transfer pairing (with
     * explicit transfer additional cost capitalization), and dynamic Physical Stock variance delta.
     */
    List<EffectiveMovement> buildEffectiveMovements(
        List<RawMovement> rawMovements,
        ItemValuationMeta item,
        Map<UUID, UomConversionMeta> uoms,
        LocalDate maxEffectiveDate
    ) {
        List<RawMovement> filtered = new ArrayList<>();
        for (RawMovement m : rawMovements) {
            if (maxEffectiveDate == null || !m.effectiveDate.isAfter(maxEffectiveDate)) {
                filtered.add(m);
            }
        }
        // Deterministic same-day chronological order: Inward non-returns (0) -> Outward/returns (1) -> Physical Stock (2)
        filtered.sort(
            Comparator.comparing((RawMovement m) -> m.effectiveDate)
                .thenComparingInt(ValuationService::movementSortPriority)
        );

        Map<String, BigDecimal> purchaseBilledAmountByTracking = new HashMap<>();
        Set<String> activeDeliveryTrackings = new HashSet<>();
        Set<String> activeReceiptTrackings = new HashSet<>();
        Map<UUID, BigDecimal> stockJournalInQty = new HashMap<>();
        Map<UUID, BigDecimal> stockJournalOutQty = new HashMap<>();
        Map<UUID, BigDecimal> stockJournalInVal = new HashMap<>();
        Map<UUID, BigDecimal> stockJournalOutVal = new HashMap<>();
        Set<String> distinctBuckets = new HashSet<>();

        for (RawMovement m : filtered) {
            BigDecimal baseQty = convertToBaseUom(m.actualQty, m.uomId, item, uoms);
            distinctBuckets.add(bucketKey(m.firstGodownId, m.firstStockBatchId));
            if (m.trackingNo != null && !m.trackingNo.isBlank()) {
                String tKey = m.trackingNo.trim();
                if ("DELIVERY_NOTE".equals(m.baseCategory)) {
                    activeDeliveryTrackings.add(tKey);
                } else if ("RECEIPT_NOTE".equals(m.baseCategory)) {
                    activeReceiptTrackings.add(tKey);
                } else if ("PURCHASE".equals(m.baseCategory)) {
                    purchaseBilledAmountByTracking.merge(tKey, m.amount, BigDecimal::add);
                }
            }
            if ("STOCK_JOURNAL".equals(m.baseCategory)) {
                if ("INWARD".equals(m.direction)) {
                    stockJournalInQty.merge(m.journalId, baseQty, BigDecimal::add);
                    stockJournalInVal.merge(m.journalId, m.amount, BigDecimal::add);
                } else {
                    stockJournalOutQty.merge(m.journalId, baseQty, BigDecimal::add);
                    stockJournalOutVal.merge(m.journalId, m.amount, BigDecimal::add);
                }
            }
        }

        boolean singleBucket = distinctBuckets.size() <= 1;
        BigDecimal runningTotalQty = item.openingQty();
        Map<String, BigDecimal> runningQtyByBucket = new HashMap<>();
        if (singleBucket && !distinctBuckets.isEmpty()) {
            runningQtyByBucket.put(distinctBuckets.iterator().next(), item.openingQty());
        }

        Set<String> consumedPurchaseTrackingOverride = new HashSet<>();
        List<EffectiveMovement> result = new ArrayList<>(filtered.size());

        for (RawMovement m : filtered) {
            BigDecimal baseQty = convertToBaseUom(m.actualQty, m.uomId, item, uoms);
            String tKey = m.trackingNo == null || m.trackingNo.isBlank() ? null : m.trackingNo.trim();
            String bKey = bucketKey(m.firstGodownId, m.firstStockBatchId);

            boolean skipPhysical = false;
            String effectiveDirection = m.direction;
            BigDecimal effectiveQty = baseQty;
            BigDecimal effectiveAmount = m.amount;
            boolean isPhysicalSurplus = false;
            boolean isPhysicalShortage = false;

            if ("PHYSICAL_STOCK".equals(m.baseCategory) && m.physicalCountedQty != null) {
                BigDecimal currentBookQty = singleBucket
                    ? runningTotalQty
                    : runningQtyByBucket.getOrDefault(bKey, BigDecimal.ZERO);
                BigDecimal dynamicVariance = m.physicalCountedQty.subtract(currentBookQty);
                if (dynamicVariance.compareTo(BigDecimal.ZERO) == 0) {
                    skipPhysical = true;
                    effectiveDirection = "INWARD";
                    effectiveQty = BigDecimal.ZERO;
                    effectiveAmount = BigDecimal.ZERO;
                } else if (dynamicVariance.compareTo(BigDecimal.ZERO) > 0) {
                    effectiveDirection = "INWARD";
                    effectiveQty = dynamicVariance;
                    isPhysicalSurplus = true;
                    if (baseQty.compareTo(BigDecimal.ZERO) > 0 && m.amount.compareTo(BigDecimal.ZERO) > 0) {
                        effectiveAmount = m.amount.multiply(dynamicVariance, HIGH_PREC)
                            .divide(baseQty, HIGH_PREC);
                    } else {
                        effectiveAmount = BigDecimal.ZERO;
                    }
                } else {
                    effectiveDirection = "OUTWARD";
                    effectiveQty = dynamicVariance.abs();
                    isPhysicalShortage = true;
                    if (baseQty.compareTo(BigDecimal.ZERO) > 0 && m.amount.compareTo(BigDecimal.ZERO) > 0) {
                        effectiveAmount = m.amount.multiply(effectiveQty, HIGH_PREC)
                            .divide(baseQty, HIGH_PREC);
                    } else {
                        effectiveAmount = BigDecimal.ZERO;
                    }
                }
            } else if ("SALES".equals(m.baseCategory) && tKey != null && activeDeliveryTrackings.contains(tKey)) {
                skipPhysical = true;
            } else if ("PURCHASE".equals(m.baseCategory) && tKey != null && activeReceiptTrackings.contains(tKey)) {
                skipPhysical = true;
            } else if ("RECEIPT_NOTE".equals(m.baseCategory)
                && tKey != null
                && purchaseBilledAmountByTracking.containsKey(tKey)
                && consumedPurchaseTrackingOverride.add(tKey)) {
                effectiveAmount = purchaseBilledAmountByTracking.get(tKey);
            }

            if (!skipPhysical) {
                BigDecimal signedDelta = "INWARD".equals(effectiveDirection) ? effectiveQty : effectiveQty.negate();
                runningTotalQty = runningTotalQty.add(signedDelta);
                runningQtyByBucket.merge(bKey, signedDelta, BigDecimal::add);
            }

            boolean sameVoucherTransfer = false;
            BigDecimal transferAdditionalCost = BigDecimal.ZERO;
            if ("STOCK_JOURNAL".equals(m.baseCategory)) {
                BigDecimal inQ = stockJournalInQty.getOrDefault(m.journalId, BigDecimal.ZERO);
                BigDecimal outQ = stockJournalOutQty.getOrDefault(m.journalId, BigDecimal.ZERO);
                if (inQ.compareTo(BigDecimal.ZERO) > 0 && inQ.compareTo(outQ) == 0) {
                    sameVoucherTransfer = true;
                    if ("INWARD".equals(effectiveDirection)) {
                        BigDecimal inV = stockJournalInVal.getOrDefault(m.journalId, BigDecimal.ZERO);
                        BigDecimal outV = stockJournalOutVal.getOrDefault(m.journalId, BigDecimal.ZERO);
                        BigDecimal extraDelta = inV.subtract(outV);
                        if (extraDelta.compareTo(BigDecimal.ZERO) > 0) {
                            transferAdditionalCost = extraDelta.multiply(effectiveQty, HIGH_PREC)
                                .divide(inQ, HIGH_PREC);
                        }
                    }
                }
            }

            boolean isPurchaseReturn = "OUTWARD".equals(effectiveDirection)
                && ("DEBIT_NOTE".equals(m.baseCategory) || "REJECTIONS_OUT".equals(m.baseCategory));
            boolean isSalesReturn = "INWARD".equals(effectiveDirection)
                && ("CREDIT_NOTE".equals(m.baseCategory) || "REJECTIONS_IN".equals(m.baseCategory));

            result.add(new EffectiveMovement(
                m.allocationId,
                m.journalId,
                m.voucherDate,
                m.effectiveDate,
                m.voucherTypeName,
                m.baseCategory,
                m.voucherNumber,
                m.supplierInvoiceNo,
                m.partyLedgerId,
                m.partyName,
                effectiveDirection,
                effectiveQty,
                effectiveAmount,
                m.trackingNo,
                m.linkedInwardAllocationId,
                m.firstGodownId,
                m.firstStockBatchId,
                skipPhysical,
                sameVoucherTransfer,
                isPurchaseReturn,
                isSalesReturn,
                isPhysicalSurplus,
                isPhysicalShortage,
                transferAdditionalCost
            ));
        }
        return result;
    }

    private static int movementSortPriority(RawMovement m) {
        if ("PHYSICAL_STOCK".equals(m.baseCategory)) {
            return 2;
        }
        if ("INWARD".equals(m.direction)
            && !"CREDIT_NOTE".equals(m.baseCategory)
            && !"REJECTIONS_IN".equals(m.baseCategory)) {
            return 0;
        }
        return 1;
    }

    private static String bucketKey(UUID godownId, UUID batchId) {
        return (godownId == null ? "G0" : godownId.toString())
            + "|"
            + (batchId == null ? "B0" : batchId.toString());
    }

    // =========================================================================
    // Database Loaders (Strictly Materialized, Non-Nested)
    // =========================================================================

    public Map<UUID, UomConversionMeta> loadCompanyUoms(UUID companyId) {
        Map<UUID, UomConversionMeta> map = new LinkedHashMap<>();
        businessJdbcTemplate.query(
            """
            SELECT id, uom_type, symbol, decimal_places, first_uom_id, conversion_factor, second_uom_id
              FROM mc_uom
             WHERE company_id = ?
            """,
            rs -> {
                UUID id = rs.getObject("id", UUID.class);
                map.put(id, new UomConversionMeta(
                    id,
                    rs.getString("uom_type"),
                    rs.getString("symbol"),
                    rs.getShort("decimal_places"),
                    rs.getObject("first_uom_id", UUID.class),
                    rs.getBigDecimal("conversion_factor"),
                    rs.getObject("second_uom_id", UUID.class)
                ));
            },
            companyId
        );
        return map;
    }

    public ItemValuationMeta loadSingleItemMeta(UUID companyId, UUID stockItemId) {
        List<ItemValuationMeta> rows = businessJdbcTemplate.query(
            """
            SELECT si.id, si.name, si.stock_group_id, sg.name AS group_name, si.hsn_sac_code,
                   si.base_uom_id, u.symbol AS base_uom_symbol,
                   si.alternate_uom_id, si.conversion_numerator, si.conversion_denominator,
                   si.costing_method, si.standard_cost,
                   si.opening_qty, si.opening_rate, si.opening_value,
                   si.stock_category_id, sc.name AS category_name,
                   si.market_valuation_method, si.standard_selling_price, si.nrv_unit_price
              FROM mc_stock_item si
              JOIN mc_uom u
                ON u.company_id = si.company_id AND u.id = si.base_uom_id
              LEFT JOIN mc_stock_group sg
                ON sg.company_id = si.company_id AND sg.id = si.stock_group_id
              LEFT JOIN mc_stock_category sc
                ON sc.company_id = si.company_id AND sc.id = si.stock_category_id
             WHERE si.company_id = ? AND si.id = ?
            """,
            (rs, rowNum) -> mapItemValuationMeta(rs),
            companyId,
            stockItemId
        );
        return rows.isEmpty() ? null : rows.getFirst();
    }

    List<ItemValuationMeta> loadActiveItems(UUID companyId, Set<UUID> filterGroupIds) {
        List<ItemValuationMeta> all = businessJdbcTemplate.query(
            """
            SELECT si.id, si.name, si.stock_group_id, sg.name AS group_name, si.hsn_sac_code,
                   si.base_uom_id, u.symbol AS base_uom_symbol,
                   si.alternate_uom_id, si.conversion_numerator, si.conversion_denominator,
                   si.costing_method, si.standard_cost,
                   si.opening_qty, si.opening_rate, si.opening_value,
                   si.stock_category_id, sc.name AS category_name,
                   si.market_valuation_method, si.standard_selling_price, si.nrv_unit_price
              FROM mc_stock_item si
              JOIN mc_uom u
                ON u.company_id = si.company_id AND u.id = si.base_uom_id
              LEFT JOIN mc_stock_group sg
                ON sg.company_id = si.company_id AND sg.id = si.stock_group_id
              LEFT JOIN mc_stock_category sc
                ON sc.company_id = si.company_id AND sc.id = si.stock_category_id
             WHERE si.company_id = ? AND si.active = true
             ORDER BY lower(si.name) ASC, si.id ASC
            """,
            (rs, rowNum) -> mapItemValuationMeta(rs),
            companyId
        );
        if (filterGroupIds == null) {
            return all;
        }
        return all.stream()
            .filter(i -> i.stockGroupId() != null && filterGroupIds.contains(i.stockGroupId()))
            .toList();
    }

    private ItemValuationMeta mapItemValuationMeta(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new ItemValuationMeta(
            rs.getObject("id", UUID.class),
            rs.getString("name"),
            rs.getObject("stock_group_id", UUID.class),
            rs.getString("group_name"),
            rs.getString("hsn_sac_code"),
            rs.getObject("base_uom_id", UUID.class),
            rs.getString("base_uom_symbol"),
            rs.getObject("alternate_uom_id", UUID.class),
            rs.getBigDecimal("conversion_numerator"),
            rs.getBigDecimal("conversion_denominator"),
            rs.getString("costing_method"),
            rs.getBigDecimal("standard_cost"),
            rs.getBigDecimal("opening_qty"),
            rs.getBigDecimal("opening_rate"),
            rs.getBigDecimal("opening_value"),
            rs.getObject("stock_category_id", UUID.class),
            rs.getString("category_name"),
            rs.getString("market_valuation_method"),
            rs.getBigDecimal("standard_selling_price"),
            rs.getBigDecimal("nrv_unit_price")
        );
    }

    List<RawMovement> loadActiveMovementsForItem(UUID companyId, UUID stockItemId, LocalDate upToDate) {
        return loadActiveMovementsForItem(companyId, stockItemId, upToDate, false);
    }

    List<RawMovement> loadActiveMovementsForItem(
        UUID companyId,
        UUID stockItemId,
        LocalDate upToDate,
        boolean includeOptional
    ) {
        StringBuilder sql = new StringBuilder(
            """
            SELECT ia.id AS alloc_id, ia.journal_id, ia.stock_item_id, ia.movement_direction,
                   ia.uom_id, ia.actual_qty, ia.amount, ia.tracking_no, ia.linked_inward_allocation_id,
                   ia.physical_counted_qty, ia.book_qty_before, ia.variance_qty,
                   j.voucher_date, j.effective_date, j.voucher_number, j.supplier_invoice_no,
                   j.party_ledger_id, pl.name AS party_name,
                   vt.name AS vt_name, vt.base_category,
                   fb.godown_id AS first_godown_id, fb.stock_batch_id AS first_batch_id
              FROM mc_inventory_allocation ia
              JOIN mc_journal j
                ON j.company_id = ia.company_id AND j.id = ia.journal_id
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              LEFT JOIN mc_ledger pl
                ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
              LEFT JOIN LATERAL (
                  SELECT ba.godown_id, ba.stock_batch_id
                    FROM mc_batch_allocation ba
                   WHERE ba.company_id = ia.company_id
                     AND ba.inventory_allocation_id = ia.id
                   ORDER BY ba.id ASC
                   LIMIT 1
              ) fb ON true
             WHERE ia.company_id = ?
               AND ia.stock_item_id = ?
               AND j.is_post_dated = false
               AND vt.moves_inventory = true
            """
        );
        if (includeOptional) {
            sql.append(" AND j.status <> 'CANCELLED' AND j.posting_nature IN ('NORMAL', 'OPTIONAL')");
        } else {
            sql.append(" AND j.status = 'POSTED' AND j.posting_nature = 'NORMAL'");
        }
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        params.add(stockItemId);
        if (upToDate != null) {
            sql.append(" AND j.effective_date <= ?");
            params.add(upToDate);
        }
        sql.append(
            """
             ORDER BY j.effective_date ASC,
                      CASE
                          WHEN vt.base_category = 'PHYSICAL_STOCK' THEN 2
                          WHEN ia.movement_direction = 'INWARD'
                           AND vt.base_category NOT IN ('CREDIT_NOTE', 'REJECTIONS_IN') THEN 0
                          ELSE 1
                      END ASC,
                      COALESCE(j.post_seq, j.alter_id) ASC,
                      COALESCE(j.voucher_seq_no, 9223372036854775807) ASC,
                      ia.line_no ASC,
                      ia.id ASC
            """
        );
        return businessJdbcTemplate.query(
            sql.toString(),
            (rs, rowNum) -> mapRawMovement(rs),
            params.toArray()
        );
    }

    Map<UUID, List<RawMovement>> loadAllActiveMovementsUpTo(UUID companyId, LocalDate upToDate) {
        return loadAllActiveMovementsUpTo(companyId, upToDate, false);
    }

    Map<UUID, List<RawMovement>> loadAllActiveMovementsUpTo(
        UUID companyId,
        LocalDate upToDate,
        boolean includeOptional
    ) {
        Map<UUID, List<RawMovement>> byItem = new HashMap<>();
        String statusPredicate = includeOptional
            ? "j.status <> 'CANCELLED' AND j.posting_nature IN ('NORMAL', 'OPTIONAL')"
            : "j.status = 'POSTED' AND j.posting_nature = 'NORMAL'";
        String sql = """
            SELECT ia.id AS alloc_id, ia.journal_id, ia.stock_item_id, ia.movement_direction,
                   ia.uom_id, ia.actual_qty, ia.amount, ia.tracking_no, ia.linked_inward_allocation_id,
                   ia.physical_counted_qty, ia.book_qty_before, ia.variance_qty,
                   j.voucher_date, j.effective_date, j.voucher_number, j.supplier_invoice_no,
                   j.party_ledger_id, pl.name AS party_name,
                   vt.name AS vt_name, vt.base_category,
                   fb.godown_id AS first_godown_id, fb.stock_batch_id AS first_batch_id
              FROM mc_inventory_allocation ia
              JOIN mc_journal j
                ON j.company_id = ia.company_id AND j.id = ia.journal_id
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              LEFT JOIN mc_ledger pl
                ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
              LEFT JOIN LATERAL (
                  SELECT ba.godown_id, ba.stock_batch_id
                    FROM mc_batch_allocation ba
                   WHERE ba.company_id = ia.company_id
                     AND ba.inventory_allocation_id = ia.id
                   ORDER BY ba.id ASC
                   LIMIT 1
              ) fb ON true
             WHERE ia.company_id = ?
               AND %s
               AND j.is_post_dated = false
               AND vt.moves_inventory = true
               AND j.effective_date <= ?
             ORDER BY j.effective_date ASC,
                      CASE
                          WHEN vt.base_category = 'PHYSICAL_STOCK' THEN 2
                          WHEN ia.movement_direction = 'INWARD'
                           AND vt.base_category NOT IN ('CREDIT_NOTE', 'REJECTIONS_IN') THEN 0
                          ELSE 1
                      END ASC,
                      COALESCE(j.post_seq, j.alter_id) ASC,
                      COALESCE(j.voucher_seq_no, 9223372036854775807) ASC,
                      ia.line_no ASC,
                      ia.id ASC
            """.formatted(statusPredicate);
        businessJdbcTemplate.query(
            sql,
            rs -> {
                RawMovement rm = mapRawMovement(rs);
                byItem.computeIfAbsent(rm.stockItemId, ignored -> new ArrayList<>()).add(rm);
            },
            companyId,
            upToDate
        );
        return byItem;
    }

    private RawMovement mapRawMovement(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new RawMovement(
            rs.getObject("alloc_id", UUID.class),
            rs.getObject("journal_id", UUID.class),
            rs.getObject("stock_item_id", UUID.class),
            rs.getObject("voucher_date", LocalDate.class),
            rs.getObject("effective_date", LocalDate.class),
            rs.getString("vt_name"),
            rs.getString("base_category"),
            rs.getString("voucher_number"),
            rs.getString("supplier_invoice_no"),
            rs.getObject("party_ledger_id", UUID.class),
            rs.getString("party_name"),
            rs.getString("movement_direction"),
            rs.getObject("uom_id", UUID.class),
            rs.getBigDecimal("actual_qty"),
            rs.getBigDecimal("amount"),
            rs.getString("tracking_no"),
            rs.getObject("linked_inward_allocation_id", UUID.class),
            rs.getObject("first_godown_id", UUID.class),
            rs.getObject("first_batch_id", UUID.class),
            rs.getBigDecimal("physical_counted_qty"),
            rs.getBigDecimal("book_qty_before"),
            rs.getBigDecimal("variance_qty")
        );
    }

    private Map<GodownItemKey, GodownPeriodFlow> computeGodownItemFlowsOverPeriod(
        UUID companyId,
        LocalDate booksFrom,
        LocalDate fromDate,
        LocalDate asOfDate,
        Map<UUID, ItemValuationMeta> itemsById
    ) {
        Map<GodownItemKey, GodownPeriodFlow> flows = new LinkedHashMap<>();
        businessJdbcTemplate.query(
            """
            SELECT godown_id, stock_item_id, SUM(opening_qty) AS open_qty
              FROM mc_stock_batch
             WHERE company_id = ?
             GROUP BY godown_id, stock_item_id
            """,
            rs -> {
                BigDecimal oq = rs.getBigDecimal("open_qty");
                if (oq != null && oq.compareTo(BigDecimal.ZERO) != 0) {
                    GodownItemKey key = new GodownItemKey(
                        rs.getObject("godown_id", UUID.class),
                        rs.getObject("stock_item_id", UUID.class)
                    );
                    GodownPeriodFlow flow = flows.computeIfAbsent(key, ignored -> new GodownPeriodFlow());
                    flow.openingQty = flow.openingQty.add(oq);
                    flow.closingQty = flow.closingQty.add(oq);
                }
            },
            companyId
        );

        Set<String> activeDeliveryTrackings = loadActiveTrackingKeys(companyId, "DELIVERY_NOTE", asOfDate);
        Set<String> activeReceiptTrackings = loadActiveTrackingKeys(companyId, "RECEIPT_NOTE", asOfDate);

        businessJdbcTemplate.query(
            """
            SELECT ba.godown_id, ia.stock_item_id, ia.movement_direction,
                   ia.tracking_no, ia.physical_counted_qty, vt.base_category,
                   j.effective_date, ba.actual_qty, ba.amount,
                   (SELECT COUNT(*) FROM mc_batch_allocation ba2
                     WHERE ba2.company_id = ia.company_id
                       AND ba2.inventory_allocation_id = ia.id) AS batch_cnt
              FROM mc_batch_allocation ba
              JOIN mc_inventory_allocation ia
                ON ia.company_id = ba.company_id AND ia.id = ba.inventory_allocation_id
              JOIN mc_journal j
                ON j.company_id = ia.company_id AND j.id = ia.journal_id
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
             WHERE ba.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND vt.moves_inventory = true
               AND j.effective_date <= ?
             ORDER BY j.effective_date ASC,
                      CASE
                          WHEN vt.base_category = 'PHYSICAL_STOCK' THEN 2
                          WHEN ia.movement_direction = 'INWARD'
                           AND vt.base_category NOT IN ('CREDIT_NOTE', 'REJECTIONS_IN') THEN 0
                          ELSE 1
                      END ASC,
                      COALESCE(j.post_seq, j.alter_id) ASC,
                      COALESCE(j.voucher_seq_no, 9223372036854775807) ASC,
                      ia.line_no ASC,
                      ba.id ASC
            """,
            rs -> {
                UUID itemId = rs.getObject("stock_item_id", UUID.class);
                ItemValuationMeta item = itemsById.get(itemId);
                if (item == null) {
                    return;
                }
                String cat = rs.getString("base_category");
                String trk = rs.getString("tracking_no");
                if (trk != null && !trk.isBlank()) {
                    String key = itemId + "|" + trk.trim();
                    if ("SALES".equals(cat) && activeDeliveryTrackings.contains(key)) {
                        return;
                    }
                    if ("PURCHASE".equals(cat) && activeReceiptTrackings.contains(key)) {
                        return;
                    }
                }
                UUID gId = rs.getObject("godown_id", UUID.class);
                GodownPeriodFlow flow = flows.computeIfAbsent(
                    new GodownItemKey(gId, itemId),
                    ignored -> new GodownPeriodFlow()
                );

                BigDecimal signed;
                BigDecimal rawAmt = rs.getBigDecimal("amount");
                BigDecimal amt = rawAmt != null ? rawAmt : BigDecimal.ZERO;
                BigDecimal physCount = rs.getBigDecimal("physical_counted_qty");
                long batchCnt = rs.getLong("batch_cnt");
                if ("PHYSICAL_STOCK".equals(cat) && physCount != null && batchCnt <= 1L) {
                    signed = physCount.subtract(flow.closingQty);
                } else {
                    BigDecimal baseQty = rs.getBigDecimal("actual_qty");
                    signed = "INWARD".equals(rs.getString("movement_direction")) ? baseQty : baseQty.negate();
                }

                LocalDate effDate = rs.getObject("effective_date", LocalDate.class);
                if (effDate != null && effDate.isBefore(fromDate)) {
                    flow.openingQty = flow.openingQty.add(signed);
                    flow.closingQty = flow.closingQty.add(signed);
                } else {
                    flow.closingQty = flow.closingQty.add(signed);
                    if (signed.compareTo(BigDecimal.ZERO) > 0) {
                        flow.inwardQty = flow.inwardQty.add(signed);
                        flow.inwardValue = flow.inwardValue.add(amt);
                    } else if (signed.compareTo(BigDecimal.ZERO) < 0) {
                        flow.outwardQty = flow.outwardQty.add(signed.abs());
                        flow.outwardValue = flow.outwardValue.add(amt);
                    }
                }
            },
            companyId,
            asOfDate
        );
        return flows;
    }

    public Map<UUID, BigDecimal> computeBatchClosingQuantitiesAsOf(
        UUID companyId,
        UUID filterStockItemId,
        LocalDate asOfDate,
        Map<UUID, ItemValuationMeta> itemsById,
        Map<UUID, UomConversionMeta> uoms
    ) {
        Map<UUID, BigDecimal> map = new HashMap<>();
        StringBuilder openSql = new StringBuilder(
            "SELECT id, opening_qty FROM mc_stock_batch WHERE company_id = ?"
        );
        List<Object> openParams = new ArrayList<>();
        openParams.add(companyId);
        if (filterStockItemId != null) {
            openSql.append(" AND stock_item_id = ?");
            openParams.add(filterStockItemId);
        }
        businessJdbcTemplate.query(
            openSql.toString(),
            rs -> {
                map.put(rs.getObject("id", UUID.class), rs.getBigDecimal("opening_qty"));
            },
            openParams.toArray()
        );

        Set<String> activeDeliveryTrackings = loadActiveTrackingKeys(companyId, "DELIVERY_NOTE", asOfDate);
        Set<String> activeReceiptTrackings = loadActiveTrackingKeys(companyId, "RECEIPT_NOTE", asOfDate);

        StringBuilder movSql = new StringBuilder(
            """
            SELECT ba.stock_batch_id, ia.stock_item_id, ia.movement_direction,
                   ia.tracking_no, ia.physical_counted_qty, vt.base_category, ba.actual_qty,
                   (SELECT COUNT(*) FROM mc_batch_allocation ba2
                     WHERE ba2.company_id = ia.company_id
                       AND ba2.inventory_allocation_id = ia.id) AS batch_cnt
              FROM mc_batch_allocation ba
              JOIN mc_inventory_allocation ia
                ON ia.company_id = ba.company_id AND ia.id = ba.inventory_allocation_id
              JOIN mc_journal j
                ON j.company_id = ia.company_id AND j.id = ia.journal_id
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
             WHERE ba.company_id = ?
               AND ba.stock_batch_id IS NOT NULL
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND vt.moves_inventory = true
               AND j.effective_date <= ?
            """
        );
        List<Object> movParams = new ArrayList<>();
        movParams.add(companyId);
        movParams.add(asOfDate);
        if (filterStockItemId != null) {
            movSql.append(" AND ia.stock_item_id = ?");
            movParams.add(filterStockItemId);
        }
        movSql.append(
            """
             ORDER BY j.effective_date ASC,
                      CASE
                          WHEN vt.base_category = 'PHYSICAL_STOCK' THEN 2
                          WHEN ia.movement_direction = 'INWARD'
                           AND vt.base_category NOT IN ('CREDIT_NOTE', 'REJECTIONS_IN') THEN 0
                          ELSE 1
                      END ASC,
                      COALESCE(j.post_seq, j.alter_id) ASC,
                      COALESCE(j.voucher_seq_no, 9223372036854775807) ASC,
                      ia.line_no ASC,
                      ba.id ASC
            """
        );
        businessJdbcTemplate.query(
            movSql.toString(),
            rs -> {
                UUID batchId = rs.getObject("stock_batch_id", UUID.class);
                UUID itemId = rs.getObject("stock_item_id", UUID.class);
                String cat = rs.getString("base_category");
                String trk = rs.getString("tracking_no");
                if (trk != null && !trk.isBlank()) {
                    String key = itemId + "|" + trk.trim();
                    if ("SALES".equals(cat) && activeDeliveryTrackings.contains(key)) {
                        return;
                    }
                    if ("PURCHASE".equals(cat) && activeReceiptTrackings.contains(key)) {
                        return;
                    }
                }
                BigDecimal physCount = rs.getBigDecimal("physical_counted_qty");
                long batchCnt = rs.getLong("batch_cnt");
                if ("PHYSICAL_STOCK".equals(cat) && physCount != null && batchCnt <= 1L) {
                    map.put(batchId, physCount);
                    return;
                }
                BigDecimal qty = rs.getBigDecimal("actual_qty");
                BigDecimal signed = "INWARD".equals(rs.getString("movement_direction")) ? qty : qty.negate();
                map.merge(batchId, signed, BigDecimal::add);
            },
            movParams.toArray()
        );
        return map;
    }

    private Set<String> loadActiveTrackingKeys(UUID companyId, String baseCategory, LocalDate asOfDate) {
        Set<String> keys = new HashSet<>();
        businessJdbcTemplate.query(
            """
            SELECT ia.stock_item_id, ia.tracking_no
              FROM mc_inventory_allocation ia
              JOIN mc_journal j
                ON j.company_id = ia.company_id AND j.id = ia.journal_id
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
             WHERE ia.company_id = ?
               AND ia.tracking_no IS NOT NULL
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND vt.base_category = ?
               AND j.effective_date <= ?
            """,
            rs -> {
                String trk = rs.getString("tracking_no");
                if (trk != null && !trk.isBlank()) {
                    keys.add(rs.getObject("stock_item_id", UUID.class) + "|" + trk.trim());
                }
            },
            companyId,
            baseCategory,
            asOfDate
        );
        return keys;
    }

    List<GroupRow> loadStockGroups(UUID companyId) {
        return businessJdbcTemplate.query(
            """
            SELECT id, name, parent_stock_group_id, should_quantities_of_items_be_added
              FROM mc_stock_group
             WHERE company_id = ? AND active = true
             ORDER BY depth_level ASC, lower(name) ASC
            """,
            (rs, rowNum) -> new GroupRow(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getObject("parent_stock_group_id", UUID.class),
                rs.getBoolean("should_quantities_of_items_be_added")
            ),
            companyId
        );
    }

    List<GroupRow> loadStockCategoriesAsGroupRows(UUID companyId) {
        return businessJdbcTemplate.query(
            """
            SELECT id, name, parent_stock_category_id
              FROM mc_stock_category
             WHERE company_id = ? AND active = true
             ORDER BY depth_level ASC, lower(name) ASC
            """,
            (rs, rowNum) -> new GroupRow(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getObject("parent_stock_category_id", UUID.class),
                true
            ),
            companyId
        );
    }

    Set<UUID> resolveSubtreeGroupIds(List<GroupRow> groups, UUID rootGroupId) {
        if (rootGroupId == null) {
            return Set.of();
        }
        Set<UUID> allowed = new HashSet<>();
        allowed.add(rootGroupId);
        boolean added = true;
        while (added) {
            added = false;
            for (GroupRow g : groups) {
                if (g.parentStockGroupId() != null
                    && allowed.contains(g.parentStockGroupId())
                    && allowed.add(g.id())) {
                    added = true;
                }
            }
        }
        return allowed;
    }

    private List<GodownMetaRow> loadAllGodownMeta(UUID companyId) {
        return businessJdbcTemplate.query(
            """
            SELECT id, name, parent_godown_id, depth_level, allow_storage_of_materials
              FROM mc_godown
             WHERE company_id = ? AND active = true
             ORDER BY depth_level ASC, lower(name) ASC
            """,
            (rs, rowNum) -> new GodownMetaRow(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getObject("parent_godown_id", UUID.class),
                rs.getInt("depth_level"),
                rs.getBoolean("allow_storage_of_materials")
            ),
            companyId
        );
    }

    private Set<UUID> resolveSubtreeGodownIdsFromMeta(List<GodownMetaRow> all, UUID rootGodownId) {
        if (rootGodownId == null) {
            Set<UUID> allIds = new LinkedHashSet<>();
            for (GodownMetaRow g : all) {
                allIds.add(g.id());
            }
            return allIds;
        }
        Set<UUID> allowed = new LinkedHashSet<>();
        allowed.add(rootGodownId);
        boolean added = true;
        while (added) {
            added = false;
            for (GodownMetaRow g : all) {
                if (g.parentGodownId() != null && allowed.contains(g.parentGodownId()) && allowed.add(g.id())) {
                    added = true;
                }
            }
        }
        return allowed;
    }

    private List<SupplyChainReportDtos.GodownHierarchyNodeDto> buildGodownHierarchyTree(
        Map<UUID, GodownNodeAccumulator> nodeAccumulators,
        UUID rootFilterId,
        int scale
    ) {
        Map<UUID, List<UUID>> childrenByParent = new HashMap<>();
        List<UUID> roots = new ArrayList<>();
        for (GodownNodeAccumulator acc : nodeAccumulators.values()) {
            UUID parentId = acc.meta.parentGodownId();
            if ((rootFilterId != null && acc.meta.id().equals(rootFilterId))
                || parentId == null
                || !nodeAccumulators.containsKey(parentId)) {
                roots.add(acc.meta.id());
            } else {
                childrenByParent.computeIfAbsent(parentId, ignored -> new ArrayList<>()).add(acc.meta.id());
            }
        }
        List<SupplyChainReportDtos.GodownHierarchyNodeDto> result = new ArrayList<>();
        for (UUID rootId : roots) {
            result.add(buildGodownHierarchyNode(rootId, nodeAccumulators, childrenByParent, scale, new HashSet<>()));
        }
        return result;
    }

    private SupplyChainReportDtos.GodownHierarchyNodeDto buildGodownHierarchyNode(
        UUID godownId,
        Map<UUID, GodownNodeAccumulator> nodeAccumulators,
        Map<UUID, List<UUID>> childrenByParent,
        int scale,
        Set<UUID> visited
    ) {
        GodownNodeAccumulator acc = nodeAccumulators.get(godownId);
        List<SupplyChainReportDtos.GodownHierarchyNodeDto> children = new ArrayList<>();
        if (visited.add(godownId)) {
            for (UUID childId : childrenByParent.getOrDefault(godownId, List.of())) {
                children.add(buildGodownHierarchyNode(childId, nodeAccumulators, childrenByParent, scale, visited));
            }
        }
        return new SupplyChainReportDtos.GodownHierarchyNodeDto(
            acc.meta.id(),
            acc.meta.name(),
            acc.meta.parentGodownId(),
            acc.meta.depthLevel(),
            acc.meta.allowStorageOfMaterials(),
            ExactMoneyValidator.formatPlainDecimal(acc.openingQty),
            ExactMoneyValidator.formatExactScale(acc.openingValue, scale),
            ExactMoneyValidator.formatPlainDecimal(acc.inwardQty),
            ExactMoneyValidator.formatExactScale(acc.inwardValue, scale),
            ExactMoneyValidator.formatPlainDecimal(acc.outwardQty),
            ExactMoneyValidator.formatExactScale(acc.outwardValue, scale),
            ExactMoneyValidator.formatPlainDecimal(acc.closingQty),
            ExactMoneyValidator.formatExactScale(acc.closingValue, scale),
            children
        );
    }

    public UUID findMainLocationGodownId(UUID companyId) {
        List<UUID> ids = businessJdbcTemplate.query(
            """
            SELECT id FROM mc_godown
             WHERE company_id = ? AND is_system_godown = true
             ORDER BY created_at ASC
             LIMIT 1
            """,
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            companyId
        );
        if (!ids.isEmpty()) {
            return ids.getFirst();
        }
        List<UUID> fallback = businessJdbcTemplate.query(
            "SELECT id FROM mc_godown WHERE company_id = ? ORDER BY created_at ASC LIMIT 1",
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            companyId
        );
        if (fallback.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-GODOWN-NOT-FOUND",
                "Default Godown Missing",
                "No godown exists in company " + companyId + "."
            );
        }
        return fallback.getFirst();
    }

    private UUID findOpeningGodownId(UUID companyId, UUID stockItemId) {
        List<UUID> ids = businessJdbcTemplate.query(
            """
            SELECT godown_id FROM mc_stock_batch
             WHERE company_id = ? AND stock_item_id = ? AND opening_qty > 0
             ORDER BY created_at ASC LIMIT 1
            """,
            (rs, rowNum) -> rs.getObject("godown_id", UUID.class),
            companyId,
            stockItemId
        );
        return ids.isEmpty() ? null : ids.getFirst();
    }

    private UUID findOpeningBatchId(UUID companyId, UUID stockItemId) {
        List<UUID> ids = businessJdbcTemplate.query(
            """
            SELECT id FROM mc_stock_batch
             WHERE company_id = ? AND stock_item_id = ? AND opening_qty > 0
             ORDER BY created_at ASC LIMIT 1
            """,
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            companyId,
            stockItemId
        );
        return ids.isEmpty() ? null : ids.getFirst();
    }

    public static String normalizeCostingMethod(String raw) {
        if (raw == null || raw.isBlank()) {
            return "AVG_COST";
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "FIFO_ANNUAL" -> "FIFO";
            case "LIFO" -> "LIFO_ANNUAL";
            case "STANDARD_COST" -> "STD_COST";
            default -> raw.trim().toUpperCase(Locale.ROOT);
        };
    }

    String normalizeOptionalMethodOverride(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        if (!VALID_VALUATION_OVERRIDES.contains(norm)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-INVALID-COSTING-METHOD",
                "Invalid Valuation Method",
                "valuationMethodOverride must be one of " + VALID_VALUATION_OVERRIDES + "."
            );
        }
        return norm;
    }

    static LocalDate indianFiscalYearStart(LocalDate booksFrom, LocalDate date) {
        int startYear = date.getMonthValue() >= 4 ? date.getYear() : date.getYear() - 1;
        LocalDate candidate = LocalDate.of(startYear, 4, 1);
        return candidate.isBefore(booksFrom) ? booksFrom : candidate;
    }

    public static BigDecimal normalizeQtyScale6(BigDecimal val) {
        BigDecimal scaled = val.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros();
        return scaled.scale() < 0 ? new BigDecimal(scaled.toPlainString()) : scaled;
    }

    private static BigDecimal normalizeValScale6(BigDecimal val) {
        BigDecimal scaled = val.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros();
        return scaled.scale() < 0 ? new BigDecimal(scaled.toPlainString()) : scaled;
    }

    // =========================================================================
    // Internal Records & Accumulators
    // =========================================================================

    public record UomConversionMeta(
        UUID id,
        String uomType,
        String symbol,
        int decimalPlaces,
        UUID firstUomId,
        BigDecimal conversionFactor,
        UUID secondUomId
    ) {
    }

    public record ItemValuationMeta(
        UUID id,
        String name,
        UUID stockGroupId,
        String stockGroupName,
        String hsnSacCode,
        UUID baseUomId,
        String baseUomSymbol,
        UUID alternateUomId,
        BigDecimal conversionNumerator,
        BigDecimal conversionDenominator,
        String costingMethod,
        BigDecimal standardCost,
        BigDecimal openingQty,
        BigDecimal openingRate,
        BigDecimal openingValue,
        UUID stockCategoryId,
        String stockCategoryName,
        String marketValuationMethod,
        BigDecimal standardSellingPrice,
        BigDecimal nrvUnitPrice
    ) {
        public ItemValuationMeta(
            UUID id,
            String name,
            UUID stockGroupId,
            String stockGroupName,
            String hsnSacCode,
            UUID baseUomId,
            String baseUomSymbol,
            UUID alternateUomId,
            BigDecimal conversionNumerator,
            BigDecimal conversionDenominator,
            String costingMethod,
            BigDecimal standardCost,
            BigDecimal openingQty,
            BigDecimal openingRate,
            BigDecimal openingValue
        ) {
            this(
                id,
                name,
                stockGroupId,
                stockGroupName,
                hsnSacCode,
                baseUomId,
                baseUomSymbol,
                alternateUomId,
                conversionNumerator,
                conversionDenominator,
                costingMethod,
                standardCost,
                openingQty,
                openingRate,
                openingValue,
                null,
                null,
                "AVG_PRICE",
                null,
                null
            );
        }
    }

    public record PointValuation(
        BigDecimal closingQty,
        BigDecimal closingRate,
        BigDecimal closingValue,
        boolean negativeStock
    ) {
        public PointValuation(
            BigDecimal closingQty,
            BigDecimal closingRate,
            BigDecimal closingValue
        ) {
            this(closingQty, closingRate, closingValue, closingQty != null && closingQty.compareTo(BigDecimal.ZERO) < 0);
        }
    }

    record PeriodValuationResult(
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

    record RawMovement(
        UUID allocationId,
        UUID journalId,
        UUID stockItemId,
        LocalDate voucherDate,
        LocalDate effectiveDate,
        String voucherTypeName,
        String baseCategory,
        String voucherNumber,
        String supplierInvoiceNo,
        UUID partyLedgerId,
        String partyName,
        String direction,
        UUID uomId,
        BigDecimal actualQty,
        BigDecimal amount,
        String trackingNo,
        UUID linkedInwardAllocationId,
        UUID firstGodownId,
        UUID firstStockBatchId,
        BigDecimal physicalCountedQty,
        BigDecimal bookQtyBefore,
        BigDecimal varianceQty
    ) {
        RawMovement(
            UUID allocationId,
            UUID journalId,
            UUID stockItemId,
            LocalDate voucherDate,
            LocalDate effectiveDate,
            String voucherTypeName,
            String baseCategory,
            String voucherNumber,
            String supplierInvoiceNo,
            UUID partyLedgerId,
            String partyName,
            String direction,
            UUID uomId,
            BigDecimal actualQty,
            BigDecimal amount,
            String trackingNo,
            UUID linkedInwardAllocationId,
            UUID firstGodownId,
            UUID firstStockBatchId
        ) {
            this(
                allocationId,
                journalId,
                stockItemId,
                voucherDate,
                effectiveDate,
                voucherTypeName,
                baseCategory,
                voucherNumber,
                supplierInvoiceNo,
                partyLedgerId,
                partyName,
                direction,
                uomId,
                actualQty,
                amount,
                trackingNo,
                linkedInwardAllocationId,
                firstGodownId,
                firstStockBatchId,
                null,
                null,
                null
            );
        }
    }

    record EffectiveMovement(
        UUID allocationId,
        UUID journalId,
        LocalDate voucherDate,
        LocalDate effectiveDate,
        String voucherTypeName,
        String baseCategory,
        String voucherNumber,
        String supplierInvoiceNo,
        UUID partyLedgerId,
        String partyName,
        String direction,
        BigDecimal baseQty,
        BigDecimal amount,
        String trackingNo,
        UUID linkedInwardAllocationId,
        UUID godownId,
        UUID stockBatchId,
        boolean skipPhysicalStock,
        boolean isSameVoucherTransfer,
        boolean isPurchaseReturn,
        boolean isSalesReturn,
        boolean isPhysicalSurplus,
        boolean isPhysicalShortage,
        BigDecimal transferAdditionalCost
    ) {
    }

    static final class MutableLayer {
        final boolean isOpening;
        final UUID sourceJournalId;
        final UUID sourceAllocationId;
        final UUID godownId;
        final UUID stockBatchId;
        final UUID partyLedgerId;
        final String voucherNumber;
        final String supplierInvoiceNo;
        final String trackingNo;
        final LocalDate layerDate;
        BigDecimal inwardQty;
        BigDecimal remainingQty;
        BigDecimal inwardValue;
        BigDecimal remainingValue;
        BigDecimal unitCostHighPrec;

        MutableLayer(
            boolean isOpening,
            UUID sourceJournalId,
            UUID sourceAllocationId,
            UUID godownId,
            UUID stockBatchId,
            UUID partyLedgerId,
            String voucherNumber,
            String supplierInvoiceNo,
            String trackingNo,
            LocalDate layerDate,
            BigDecimal inwardQty,
            BigDecimal remainingQty,
            BigDecimal inwardValue,
            BigDecimal remainingValue,
            BigDecimal unitCostHighPrec
        ) {
            this.isOpening = isOpening;
            this.sourceJournalId = sourceJournalId;
            this.sourceAllocationId = sourceAllocationId;
            this.godownId = godownId;
            this.stockBatchId = stockBatchId;
            this.partyLedgerId = partyLedgerId;
            this.voucherNumber = voucherNumber;
            this.supplierInvoiceNo = supplierInvoiceNo;
            this.trackingNo = trackingNo;
            this.layerDate = layerDate;
            this.inwardQty = inwardQty;
            this.remainingQty = remainingQty;
            this.inwardValue = inwardValue;
            this.remainingValue = remainingValue;
            this.unitCostHighPrec = unitCostHighPrec;
        }
    }

    record GroupRow(
        UUID id,
        String name,
        UUID parentStockGroupId,
        boolean shouldAddQty
    ) {
    }

    private static final class GroupAccumulator {
        final GroupRow group;
        BigDecimal closingQty = BigDecimal.ZERO;
        BigDecimal openingValue = BigDecimal.ZERO;
        BigDecimal inwardValue = BigDecimal.ZERO;
        BigDecimal outwardValue = BigDecimal.ZERO;
        BigDecimal closingValue = BigDecimal.ZERO;
        BigDecimal consumptionValue = BigDecimal.ZERO;
        BigDecimal grossProfit = BigDecimal.ZERO;

        GroupAccumulator(GroupRow group) {
            this.group = group;
        }
    }

    private record GodownItemKey(UUID godownId, UUID stockItemId) {
    }

    private record GodownMetaRow(
        UUID id,
        String name,
        UUID parentGodownId,
        int depthLevel,
        boolean allowStorageOfMaterials
    ) {
    }

    private static final class GodownPeriodFlow {
        BigDecimal openingQty = BigDecimal.ZERO;
        BigDecimal inwardQty = BigDecimal.ZERO;
        BigDecimal inwardValue = BigDecimal.ZERO;
        BigDecimal outwardQty = BigDecimal.ZERO;
        BigDecimal outwardValue = BigDecimal.ZERO;
        BigDecimal closingQty = BigDecimal.ZERO;
    }

    private static final class GodownNodeAccumulator {
        final GodownMetaRow meta;
        BigDecimal openingQty = BigDecimal.ZERO;
        BigDecimal openingValue = BigDecimal.ZERO;
        BigDecimal inwardQty = BigDecimal.ZERO;
        BigDecimal inwardValue = BigDecimal.ZERO;
        BigDecimal outwardQty = BigDecimal.ZERO;
        BigDecimal outwardValue = BigDecimal.ZERO;
        BigDecimal closingQty = BigDecimal.ZERO;
        BigDecimal closingValue = BigDecimal.ZERO;

        GodownNodeAccumulator(GodownMetaRow meta) {
            this.meta = meta;
        }
    }

    private static final class MovementGroupAccumulator {
        final UUID groupKeyId;
        final String groupKeyName;
        final String groupKind;
        final String uomSymbol;
        BigDecimal inwardQty = BigDecimal.ZERO;
        BigDecimal inwardVal = BigDecimal.ZERO;
        BigDecimal outwardQty = BigDecimal.ZERO;
        BigDecimal outwardVal = BigDecimal.ZERO;
        final Set<UUID> voucherIds = new HashSet<>();

        MovementGroupAccumulator(UUID groupKeyId, String groupKeyName, String groupKind, String uomSymbol) {
            this.groupKeyId = groupKeyId;
            this.groupKeyName = groupKeyName;
            this.groupKind = groupKind;
            this.uomSymbol = uomSymbol;
        }
    }

    private record BomHeaderRow(
        UUID id,
        UUID stockItemId,
        String stockItemName,
        String uomSymbol,
        String bomName,
        BigDecimal unitOfManufacture,
        String rulesJson
    ) {
    }

    private record BomCompRow(
        int lineNo,
        UUID componentItemId,
        String componentType,
        UUID godownId,
        BigDecimal quantity,
        BigDecimal costAllocationPct
    ) {
    }
}
