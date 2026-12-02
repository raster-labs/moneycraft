package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.SupplyChainDtos;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Strongly-typed multi-row table renderer and exact {@link BigDecimal} subtotal calculator for all
 * Wave 4 Inventory Books &amp; Statements ({@code GAP-W4-SWG-001}, {@code GAP-W4-SWG-005}).
 */
public final class InventoryReportRenderer {

    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    private InventoryReportRenderer() {
    }

    public enum RowKind {
        DATA,
        GROUP,
        SECTION_HEADER,
        TOTAL
    }

    public record RenderedRow(
        String rowKey,
        RowKind kind,
        Object[] cells,
        UUID stockGroupId,
        UUID stockItemId,
        UUID godownId,
        UUID voucherId,
        SupplyChainDtos.OpenOrderLineDto openOrder,
        LocalDate drillFromDate,
        LocalDate drillToDate,
        BigDecimal inwardVal,
        BigDecimal outwardVal,
        BigDecimal closingQty,
        BigDecimal closingVal,
        BigDecimal consumptionVal,
        BigDecimal grossProfitVal,
        List<BigDecimal> comparativeValues
    ) {
        public RenderedRow {
            comparativeValues = comparativeValues == null ? List.of() : List.copyOf(comparativeValues);
        }
    }

    public record RenderedTable(
        String[] headers,
        List<RenderedRow> rows,
        String summaryText,
        boolean hasGrandTotalFooter
    ) {
    }

    public record DrillFrame(
        String route,
        UUID stockGroupId,
        UUID stockItemId,
        UUID godownId,
        LocalDate fromDate,
        LocalDate toDate,
        int selectedRowIndex
    ) {
    }

    // -------------------------------------------------------------------------
    // 1. Stock Summary & Stock Group Summary (with F5, F7, Alt+F1, Alt+C/N)
    // -------------------------------------------------------------------------

    public static RenderedTable renderStockSummary(
        SupplyChainDtos.StockSummaryReportDto report,
        boolean detailedMode,
        boolean itemWiseMode,
        boolean showProfit,
        List<ComparativeColumnDialog.ColumnSpec> comparativeCols,
        Map<Integer, SupplyChainDtos.StockSummaryReportDto> comparativeData,
        LocalDate fallbackFrom,
        LocalDate fallbackTo
    ) {
        LocalDate from = report != null && report.fromDate() != null ? report.fromDate() : fallbackFrom;
        LocalDate to = report != null && report.toDate() != null ? report.toDate() : fallbackTo;
        String periodText = from + " .. " + to;
        List<ComparativeColumnDialog.ColumnSpec> comps = comparativeCols == null ? List.of() : comparativeCols;
        Map<Integer, SupplyChainDtos.StockSummaryReportDto> compMap = comparativeData == null ? Map.of() : comparativeData;

        List<String> headers = new ArrayList<>();
        boolean extraProfitCols = showProfit || (report != null && report.showProfit());
        if (!detailedMode && !extraProfitCols && comps.isEmpty()) {
            headers.add("Stock Item / Group");
            headers.add("UOM / Valuation");
            headers.add("Period");
            headers.add("Inward Qty / Value (\u20B9)");
            headers.add("Outward Qty / Value (\u20B9)");
            headers.add("Closing Value (\u20B9)");
        } else {
            headers.add("Stock Item / Group");
            headers.add("UOM / Valuation");
            headers.add(detailedMode ? "Opening Qty / Value (\u20B9)" : "Period");
            headers.add("Inward Qty / Value (\u20B9)");
            headers.add("Outward Qty / Value (\u20B9)");
            headers.add("Closing Qty @ Rate = Value (\u20B9)");
            if (extraProfitCols) {
                headers.add("Consumption / COGS (\u20B9)");
                headers.add("Gross Profit (\u20B9)");
                headers.add("GP %");
            }
            if (detailedMode) {
                headers.add("Market / NRV Value (\u20B9)");
            }
            for (ComparativeColumnDialog.ColumnSpec col : comps) {
                headers.add(col.label() + " (Closing \u20B9)");
            }
        }

        List<RenderedRow> rows = new ArrayList<>();
        if (report == null) {
            return new RenderedTable(headers.toArray(new String[0]), rows, "No matching records", false);
        }

        // Index comparative results by stockItemId and stockGroupId
        List<Map<UUID, BigDecimal>> compItemVals = new ArrayList<>();
        List<Map<UUID, BigDecimal>> compGroupVals = new ArrayList<>();
        for (int i = 0; i < comps.size(); i++) {
            Map<UUID, BigDecimal> itemLookup = new LinkedHashMap<>();
            Map<UUID, BigDecimal> grpLookup = new LinkedHashMap<>();
            SupplyChainDtos.StockSummaryReportDto compRep = compMap.get(i);
            if (compRep != null) {
                for (SupplyChainDtos.StockSummaryItemDto it : compRep.items()) {
                    if (it.stockItemId() != null) {
                        itemLookup.put(it.stockItemId(), safeDec(it.closingValue()));
                    }
                }
                for (SupplyChainDtos.StockSummaryGroupNodeDto grp : compRep.groups()) {
                    if (grp.stockGroupId() != null) {
                        grpLookup.put(grp.stockGroupId(), safeDec(grp.closingValue()));
                    }
                }
            }
            compItemVals.add(itemLookup);
            compGroupVals.add(grpLookup);
        }

        if (!itemWiseMode && !report.groups().isEmpty()) {
            Map<UUID, List<SupplyChainDtos.StockSummaryItemDto>> itemsByGroup = new LinkedHashMap<>();
            List<SupplyChainDtos.StockSummaryItemDto> ungrouped = new ArrayList<>();
            for (SupplyChainDtos.StockSummaryItemDto item : report.items()) {
                if (item.stockGroupId() != null) {
                    itemsByGroup.computeIfAbsent(item.stockGroupId(), k -> new ArrayList<>()).add(item);
                } else {
                    ungrouped.add(item);
                }
            }
            for (SupplyChainDtos.StockSummaryGroupNodeDto grp : report.groups()) {
                List<BigDecimal> compVals = new ArrayList<>();
                for (int i = 0; i < comps.size(); i++) {
                    compVals.add(compGroupVals.get(i).getOrDefault(grp.stockGroupId(), BigDecimal.ZERO));
                }
                rows.add(buildStockGroupRow(
                    grp, periodText, detailedMode, extraProfitCols, comps.size(), compVals, from, to
                ));
                List<SupplyChainDtos.StockSummaryItemDto> children = itemsByGroup.getOrDefault(grp.stockGroupId(), List.of());
                for (SupplyChainDtos.StockSummaryItemDto item : children) {
                    List<BigDecimal> itemCompVals = new ArrayList<>();
                    for (int i = 0; i < comps.size(); i++) {
                        itemCompVals.add(compItemVals.get(i).getOrDefault(item.stockItemId(), BigDecimal.ZERO));
                    }
                    rows.add(buildStockItemRow(
                        item, "  ", periodText, detailedMode, extraProfitCols, comps.size(), itemCompVals, from, to
                    ));
                }
            }
            for (SupplyChainDtos.StockSummaryItemDto item : ungrouped) {
                List<BigDecimal> itemCompVals = new ArrayList<>();
                for (int i = 0; i < comps.size(); i++) {
                    itemCompVals.add(compItemVals.get(i).getOrDefault(item.stockItemId(), BigDecimal.ZERO));
                }
                rows.add(buildStockItemRow(
                    item, "", periodText, detailedMode, extraProfitCols, comps.size(), itemCompVals, from, to
                ));
            }
        } else {
            for (SupplyChainDtos.StockSummaryItemDto item : report.items()) {
                List<BigDecimal> itemCompVals = new ArrayList<>();
                for (int i = 0; i < comps.size(); i++) {
                    itemCompVals.add(compItemVals.get(i).getOrDefault(item.stockItemId(), BigDecimal.ZERO));
                }
                rows.add(buildStockItemRow(
                    item, "", periodText, detailedMode, extraProfitCols, comps.size(), itemCompVals, from, to
                ));
            }
        }

        String methodNote = report.valuationMethodOverride() != null && !report.valuationMethodOverride().isBlank()
            ? " | Override: " + report.valuationMethodOverride()
            : "";
        String profitNote = extraProfitCols
            ? " | COGS: \u20B9 " + fmtAmt(report.totalConsumptionValue())
                + " | GP: \u20B9 " + fmtAmt(report.totalGrossProfit())
                + " (" + fmtAmt(report.totalGrossProfitPct()) + "%)"
            : "";
        String summary = "Stock Summary (" + periodText + ")" + methodNote
            + " | Items: " + report.items().size()
            + " | Closing Value: \u20B9 " + fmtAmt(report.totalClosingValue())
            + profitNote;
        return new RenderedTable(headers.toArray(new String[0]), rows, summary, !rows.isEmpty());
    }

    private static RenderedRow buildStockGroupRow(
        SupplyChainDtos.StockSummaryGroupNodeDto grp,
        String periodText,
        boolean detailedMode,
        boolean extraProfitCols,
        int compCount,
        List<BigDecimal> compVals,
        LocalDate from,
        LocalDate to
    ) {
        List<Object> cells = new ArrayList<>();
        cells.add("[Group] " + nonNull(grp.stockGroupName()));
        cells.add("Stock Group");
        cells.add(detailedMode ? "\u20B9 " + fmtAmt(grp.openingValue()) : periodText);
        cells.add("\u20B9 " + fmtAmt(grp.inwardValue()));
        cells.add("\u20B9 " + fmtAmt(grp.outwardValue()));
        if (!detailedMode && !extraProfitCols && compCount == 0) {
            cells.add(fmtAmt(grp.closingValue()));
        } else {
            cells.add(fmtQty(grp.closingQty()) + " = \u20B9 " + fmtAmt(grp.closingValue()));
            if (extraProfitCols) {
                cells.add(fmtAmt(grp.consumptionValue()));
                cells.add(fmtAmt(grp.grossProfit()));
                cells.add(fmtAmt(grp.grossProfitPct()) + "%");
            }
            if (detailedMode) {
                cells.add("-");
            }
            for (BigDecimal cv : compVals) {
                cells.add(fmtAmt(cv));
            }
        }
        return new RenderedRow(
            "GRP:" + (grp.stockGroupId() != null ? grp.stockGroupId() : grp.stockGroupName()),
            RowKind.GROUP,
            cells.toArray(),
            grp.stockGroupId(),
            null,
            null,
            null,
            null,
            from,
            to,
            safeDec(grp.inwardValue()),
            safeDec(grp.outwardValue()),
            safeDec(grp.closingQty()),
            safeDec(grp.closingValue()),
            safeDec(grp.consumptionValue()),
            safeDec(grp.grossProfit()),
            compVals
        );
    }

    private static RenderedRow buildStockItemRow(
        SupplyChainDtos.StockSummaryItemDto item,
        String indent,
        String periodText,
        boolean detailedMode,
        boolean extraProfitCols,
        int compCount,
        List<BigDecimal> compVals,
        LocalDate from,
        LocalDate to
    ) {
        String negTag = item.negativeStock() ? " [NEG]" : "";
        String uomVal = nonNull(item.uomSymbol()) + " / " + nonNull(item.costingMethod()) + negTag;
        List<Object> cells = new ArrayList<>();
        cells.add(indent + nonNull(item.stockItemName()));
        cells.add(uomVal.trim());
        cells.add(detailedMode
            ? fmtQty(item.openingQty()) + " (\u20B9 " + fmtAmt(item.openingValue()) + ")"
            : periodText);
        cells.add(fmtQty(item.inwardQty()) + " / \u20B9 " + fmtAmt(item.inwardValue()));
        cells.add(fmtQty(item.outwardQty()) + " / \u20B9 " + fmtAmt(item.outwardValue()));
        if (!detailedMode && !extraProfitCols && compCount == 0) {
            cells.add(fmtQty(item.closingQty()) + " @ " + fmtAmt(item.closingRate()) + " = " + fmtAmt(item.closingValue()));
        } else {
            cells.add(fmtQty(item.closingQty()) + " @ " + fmtAmt(item.closingRate()) + " = \u20B9 " + fmtAmt(item.closingValue()));
            if (extraProfitCols) {
                cells.add(fmtAmt(item.consumptionValue()));
                cells.add(fmtAmt(item.grossProfit()));
                cells.add(fmtAmt(item.grossProfitPct()) + "%");
            }
            if (detailedMode) {
                String nrvText = item.marketValue() != null
                    ? fmtAmt(item.marketValue()) + " (" + nonNull(item.marketValuationMethod()) + ")"
                    : "-";
                cells.add(nrvText);
            }
            for (BigDecimal cv : compVals) {
                cells.add(fmtAmt(cv));
            }
        }
        return new RenderedRow(
            "ITEM:" + (item.stockItemId() != null ? item.stockItemId() : item.stockItemName()),
            RowKind.DATA,
            cells.toArray(),
            item.stockGroupId(),
            item.stockItemId(),
            null,
            null,
            null,
            from,
            to,
            safeDec(item.inwardValue()),
            safeDec(item.outwardValue()),
            safeDec(item.closingQty()),
            safeDec(item.closingValue()),
            safeDec(item.consumptionValue()),
            safeDec(item.grossProfit()),
            compVals
        );
    }

    /**
     * Recomputes a visible Grand Total footer row across all visible (non-hidden) data rows using
     * exact {@link BigDecimal} math ({@code Alt+R}/{@code Alt+U}/{@code Ctrl+U}).
     */
    public static Object[] buildGrandTotalRowForVisible(
        String[] headers,
        List<RenderedRow> visibleRows
    ) {
        int cols = headers.length;
        Object[] footer = new Object[cols];
        for (int i = 0; i < cols; i++) {
            footer[i] = "";
        }
        boolean hasDataRows = visibleRows.stream().anyMatch(r -> r.kind() == RowKind.DATA);
        BigDecimal totalIn = BigDecimal.ZERO;
        BigDecimal totalOut = BigDecimal.ZERO;
        BigDecimal totalQty = BigDecimal.ZERO;
        BigDecimal totalVal = BigDecimal.ZERO;
        BigDecimal totalCogs = BigDecimal.ZERO;
        BigDecimal totalGp = BigDecimal.ZERO;
        int maxComp = 0;
        for (RenderedRow r : visibleRows) {
            if (r.kind() == RowKind.SECTION_HEADER || r.kind() == RowKind.TOTAL) {
                continue;
            }
            if (hasDataRows && r.kind() == RowKind.GROUP) {
                continue;
            }
            totalIn = totalIn.add(safeDec(r.inwardVal()));
            totalOut = totalOut.add(safeDec(r.outwardVal()));
            totalQty = totalQty.add(safeDec(r.closingQty()));
            totalVal = totalVal.add(safeDec(r.closingVal()));
            totalCogs = totalCogs.add(safeDec(r.consumptionVal()));
            totalGp = totalGp.add(safeDec(r.grossProfitVal()));
            maxComp = Math.max(maxComp, r.comparativeValues().size());
        }
        BigDecimal[] compTotals = new BigDecimal[maxComp];
        for (int i = 0; i < maxComp; i++) {
            compTotals[i] = BigDecimal.ZERO;
        }
        for (RenderedRow r : visibleRows) {
            if (r.kind() == RowKind.SECTION_HEADER || r.kind() == RowKind.TOTAL) {
                continue;
            }
            if (hasDataRows && r.kind() == RowKind.GROUP) {
                continue;
            }
            for (int i = 0; i < r.comparativeValues().size() && i < maxComp; i++) {
                compTotals[i] = compTotals[i].add(safeDec(r.comparativeValues().get(i)));
            }
        }
        footer[0] = "GRAND TOTAL";
        if (cols > 1) {
            footer[1] = "Exact BigDecimal";
        }
        if (cols > 3) {
            footer[3] = "\u20B9 " + fmtAmt(totalIn);
        }
        if (cols > 4) {
            footer[4] = "\u20B9 " + fmtAmt(totalOut);
        }
        if (cols > 5) {
            footer[5] = fmtQty(totalQty) + " = \u20B9 " + fmtAmt(totalVal);
        }
        int colIdx = 6;
        if (colIdx + 2 < cols && headers[colIdx].contains("COGS")) {
            footer[colIdx++] = fmtAmt(totalCogs);
            footer[colIdx++] = fmtAmt(totalGp);
            BigDecimal gpPct = totalOut.signum() > 0
                ? totalGp.multiply(ONE_HUNDRED).divide(totalOut, 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            footer[colIdx++] = fmtAmt(gpPct) + "%";
        }
        if (colIdx < cols && headers[colIdx].contains("NRV")) {
            footer[colIdx++] = "-";
        }
        for (int i = 0; i < maxComp && colIdx < cols; i++) {
            footer[colIdx++] = fmtAmt(compTotals[i]);
        }
        return footer;
    }

    // -------------------------------------------------------------------------
    // 2. Stock Item Monthly Summary (12 Indian FY Months, Level 3)
    // -------------------------------------------------------------------------

    public static RenderedTable renderStockItemMonthly(SupplyChainDtos.StockItemMonthlyReportDto report) {
        String[] headers = new String[]{
            "Month (FY)", "Vouchers", "Period",
            "Inward Qty / Value (\u20B9)", "Outward Qty / Value (\u20B9)", "Closing Qty @ Rate = Value (\u20B9)"
        };
        List<RenderedRow> rows = new ArrayList<>();
        if (report == null) {
            return new RenderedTable(headers, rows, "Select a Stock Item [F4] for Monthly Summary", false);
        }
        for (SupplyChainDtos.StockItemMonthlyBucketDto m : report.months()) {
            rows.add(new RenderedRow(
                "MON:" + nonNull(m.yearMonth()),
                RowKind.DATA,
                new Object[]{
                    nonNull(m.monthLabel()),
                    m.voucherCount() + " voucher(s)",
                    m.periodFrom() + " .. " + m.periodTo(),
                    fmtQty(m.inwardQty()) + " / \u20B9 " + fmtAmt(m.inwardValue()),
                    fmtQty(m.outwardQty()) + " / \u20B9 " + fmtAmt(m.outwardValue()),
                    fmtQty(m.closingQty()) + " @ " + fmtAmt(m.closingRate()) + " = \u20B9 " + fmtAmt(m.closingValue())
                },
                null,
                report.stockItemId(),
                report.godownId(),
                null,
                null,
                m.periodFrom(),
                m.periodTo(),
                safeDec(m.inwardValue()),
                safeDec(m.outwardValue()),
                safeDec(m.closingQty()),
                safeDec(m.closingValue()),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                List.of()
            ));
        }
        String summary = "Stock Item Monthly: " + nonNull(report.stockItemName())
            + " (" + nonNull(report.uomSymbol()) + " / " + nonNull(report.costingMethod()) + ")"
            + " | Opening: " + fmtQty(report.openingQty())
            + " | Closing: " + fmtQty(report.closingQty()) + " = \u20B9 " + fmtAmt(report.closingValue());
        return new RenderedTable(headers, rows, summary, false);
    }

    // -------------------------------------------------------------------------
    // 3. Movement Analysis (4 Pivots: ITEM | STOCK_GROUP | PARTY | TRANSFER)
    // -------------------------------------------------------------------------

    public static RenderedTable renderMovementAnalysis(
        SupplyChainDtos.MovementAnalysisReportDto report,
        String[] baseHeaders
    ) {
        List<RenderedRow> rows = new ArrayList<>();
        if (report == null) {
            return new RenderedTable(baseHeaders, rows, "No matching records", false);
        }
        String period = report.fromDate() + " .. " + report.toDate();
        if (!report.movements().isEmpty() && report.stockItemId() != null) {
            for (SupplyChainDtos.MovementAnalysisVoucherRowDto m : report.movements()) {
                boolean inward = "INWARD".equalsIgnoreCase(m.movementDirection());
                rows.add(new RenderedRow(
                    "MOV:" + (m.voucherId() != null ? m.voucherId() : m.voucherNumber()),
                    RowKind.DATA,
                    new Object[]{
                        nonNull(m.particulars()) + (m.stockItemName() != null ? " — " + m.stockItemName() : ""),
                        nonNull(m.voucherTypeName()) + " #" + nonNull(m.voucherNumber()) + " (" + nonNull(m.movementDirection()) + ")",
                        m.voucherDate() != null ? m.voucherDate().toString() : period,
                        inward ? fmtQty(m.quantity()) + " @ " + fmtAmt(m.rate()) : "-",
                        !inward ? fmtQty(m.quantity()) + " @ " + fmtAmt(m.rate()) : "-",
                        fmtAmt(m.value())
                    },
                    null,
                    m.stockItemId() != null ? m.stockItemId() : report.stockItemId(),
                    null,
                    m.voucherId(),
                    null,
                    report.fromDate(),
                    report.toDate(),
                    inward ? safeDec(m.value()) : BigDecimal.ZERO,
                    !inward ? safeDec(m.value()) : BigDecimal.ZERO,
                    safeDec(m.quantity()),
                    safeDec(m.value()),
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    List.of()
                ));
            }
        } else {
            for (SupplyChainDtos.MovementAnalysisGroupRowDto g : report.groupedRows()) {
                UUID itemId = "ITEM".equalsIgnoreCase(g.groupKind()) ? g.groupKeyId() : null;
                UUID groupId = "STOCK_GROUP".equalsIgnoreCase(g.groupKind()) ? g.groupKeyId() : null;
                rows.add(new RenderedRow(
                    "MOVG:" + (g.groupKeyId() != null ? g.groupKeyId() : g.groupKeyName()),
                    RowKind.DATA,
                    new Object[]{
                        nonNull(g.groupKeyName()),
                        nonNull(g.groupKind()) + " (" + g.voucherCount() + " vch)",
                        period,
                        fmtQty(g.inwardQty()) + " @ " + fmtAmt(g.inwardEffectiveRate()),
                        fmtQty(g.outwardQty()) + " @ " + fmtAmt(g.outwardEffectiveRate()),
                        "\u20B9 " + fmtAmt(g.inwardValue()) + " / \u20B9 " + fmtAmt(g.outwardValue())
                    },
                    groupId,
                    itemId,
                    null,
                    null,
                    null,
                    report.fromDate(),
                    report.toDate(),
                    safeDec(g.inwardValue()),
                    safeDec(g.outwardValue()),
                    safeDec(g.inwardQty()).subtract(safeDec(g.outwardQty())),
                    safeDec(g.inwardValue()).subtract(safeDec(g.outwardValue())),
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    List.of()
                ));
            }
        }
        String summary = "Movement Analysis [" + nonNull(report.groupBy()) + "] (" + period + ")"
            + " | Inward: " + fmtQty(report.inwardQty()) + " (\u20B9 " + fmtAmt(report.inwardValue()) + ")"
            + " | Outward: " + fmtQty(report.outwardQty()) + " (\u20B9 " + fmtAmt(report.outwardValue()) + ")";
        return new RenderedTable(baseHeaders, rows, summary, false);
    }

    // -------------------------------------------------------------------------
    // 4. Batch Ageing & Expiry Buckets
    // -------------------------------------------------------------------------

    public static RenderedTable renderBatchAgeing(
        SupplyChainDtos.BatchAgeingReportDto report,
        String bucketFilter,
        String[] baseHeaders
    ) {
        List<RenderedRow> rows = new ArrayList<>();
        if (report == null) {
            return new RenderedTable(baseHeaders, rows, "No matching records", false);
        }
        String filter = bucketFilter == null || bucketFilter.isBlank() ? "ALL" : bucketFilter.trim().toUpperCase(Locale.ROOT);
        for (SupplyChainDtos.BatchAgeingRowDto b : report.batches()) {
            String status = b.resolvedExpiryStatus().toUpperCase(Locale.ROOT);
            if (!"ALL".equals(filter) && !filter.equals(status)) {
                continue;
            }
            String mfgExp = (b.mfgDate() != null ? b.mfgDate().toString() : "-")
                + " / " + (b.expiryDate() != null ? b.expiryDate().toString() : "No Expiry");
            String bucketText = status + (b.daysToExpiry() != null ? " (" + b.daysToExpiry() + "d)" : "");
            rows.add(new RenderedRow(
                "BAT:" + (b.batchId() != null ? b.batchId() : (b.stockItemName() + "|" + b.batchName())),
                RowKind.DATA,
                new Object[]{
                    nonNull(b.stockItemName()) + " [" + nonNull(b.batchName()) + "]",
                    mfgExp,
                    nonNull(b.godownName()),
                    fmtQty(b.closingQty()),
                    bucketText,
                    fmtAmt(b.closingValue())
                },
                null,
                b.stockItemId(),
                b.godownId(),
                null,
                null,
                null,
                report.asOfDate(),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                safeDec(b.closingQty()),
                safeDec(b.closingValue()),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                List.of()
            ));
        }
        String summary = "Batch Ageing as of " + report.asOfDate()
            + " (Threshold " + report.expiryThresholdDays() + "d) | Expired: " + report.expiredCount()
            + " | Expiring Soon: " + report.expiringSoonCount()
            + " | Fresh: " + report.freshCount()
            + " | No Expiry: " + report.noExpiryCount();
        return new RenderedTable(baseHeaders, rows, summary, !rows.isEmpty());
    }

    // -------------------------------------------------------------------------
    // 5. Sales / Purchase Order Outstandings (+ F6 Age-Wise + Alt+W Pre-Close)
    // -------------------------------------------------------------------------

    public static RenderedTable renderOrderOutstandings(
        String route,
        List<SupplyChainDtos.OpenOrderLineDto> orders,
        String statusFilter,
        boolean ageWiseMode,
        String[] baseHeaders
    ) {
        List<RenderedRow> rows = new ArrayList<>();
        List<SupplyChainDtos.OpenOrderLineDto> list = orders == null ? List.of() : orders;
        String label = "INV_BOOK:PURCHASE_ORDERS".equals(route)
            ? "Purchase Order Outstandings"
            : "Sales Order Outstandings";

        if (ageWiseMode) {
            String[] ageHeaders = new String[]{
                "Ageing Bucket (Overdue Days)", "Orders Count", "Status Scope",
                "Ordered Qty", "Pending Qty", "Pending Value (\u20B9)"
            };
            String[] bucketLabels = {"0-30 Days", "31-60 Days", "61-90 Days", "> 90 Days"};
            int[] counts = new int[4];
            BigDecimal[] ordQtys = {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
            BigDecimal[] pendQtys = {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
            BigDecimal[] pendVals = {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
            for (SupplyChainDtos.OpenOrderLineDto o : list) {
                long d = Math.max(0L, o.overdueDays());
                int b = d <= 30 ? 0 : (d <= 60 ? 1 : (d <= 90 ? 2 : 3));
                counts[b]++;
                ordQtys[b] = ordQtys[b].add(safeDec(o.orderedQty()));
                pendQtys[b] = pendQtys[b].add(safeDec(o.pendingQty()));
                pendVals[b] = pendVals[b].add(resolveOrderPendingValue(o));
            }
            for (int i = 0; i < 4; i++) {
                rows.add(new RenderedRow(
                    "AGE:" + i,
                    RowKind.DATA,
                    new Object[]{
                        bucketLabels[i],
                        counts[i] + " line(s)",
                        statusFilter,
                        fmtQty(ordQtys[i]),
                        fmtQty(pendQtys[i]),
                        fmtAmt(pendVals[i])
                    },
                    null, null, null, null, null, null, null,
                    BigDecimal.ZERO, BigDecimal.ZERO, pendQtys[i], pendVals[i],
                    BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                ));
            }
            return new RenderedTable(
                ageHeaders,
                rows,
                label + " [Age-Wise F6] | Scope: " + statusFilter + " | Total Lines: " + list.size(),
                true
            );
        }

        BigDecimal totalPendingVal = BigDecimal.ZERO;
        for (SupplyChainDtos.OpenOrderLineDto o : list) {
            BigDecimal pVal = resolveOrderPendingValue(o);
            totalPendingVal = totalPendingVal.add(pVal);
            String dueStr = (o.orderDate() != null ? o.orderDate().toString() : "")
                + (o.dueDate() != null ? " / Due " + o.dueDate() : "")
                + (o.overdueDays() > 0 ? " (" + o.overdueDays() + "d overdue)" : "");
            String statusTag = nonNull(o.status())
                + (o.preclosedQty() != null && o.preclosedQty().signum() > 0
                    ? " [Pre-Closed " + fmtQty(o.preclosedQty()) + "]"
                    : "");
            rows.add(new RenderedRow(
                "ORD:" + (o.orderAllocationId() != null ? o.orderAllocationId() : o.orderNo()),
                RowKind.DATA,
                new Object[]{
                    nonNull(o.orderNo()) + " — " + nonNull(o.partyLedgerName()),
                    nonNull(o.stockItemName()) + " [" + statusTag + "]",
                    dueStr.trim(),
                    fmtQty(o.orderedQty()),
                    fmtQty(o.pendingQty()) + " (Deliv " + fmtQty(o.deliveredReceivedQty()) + " / Bill " + fmtQty(o.billedQty()) + ")",
                    fmtAmt(pVal)
                },
                null,
                o.stockItemId(),
                null,
                o.orderVoucherId(),
                o,
                o.orderDate(),
                o.dueDate(),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                safeDec(o.pendingQty()),
                pVal,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                List.of()
            ));
        }
        String summary = label + " [" + statusFilter + "] | Lines: " + list.size()
            + " | Total Pending Value: \u20B9 " + fmtAmt(totalPendingVal)
            + " | [F8] All/Pending | [F6] Age-Wise | [Alt+W] Pre-Close";
        return new RenderedTable(baseHeaders, rows, summary, !rows.isEmpty());
    }

    // -------------------------------------------------------------------------
    // 6. Bills Pending (Sales Bills To Make / Purchase Bills To Receive)
    // -------------------------------------------------------------------------

    public static RenderedTable renderBillsPending(SupplyChainDtos.BillsPendingReportDto report) {
        String[] headers = new String[]{
            "Party & Stock Item", "Tracking / Order Ref", "Voucher Date / No.",
            "Delivered / Recd Qty", "Billed / Pending Qty", "Pending Value (\u20B9)"
        };
        List<RenderedRow> rows = new ArrayList<>();
        if (report == null) {
            return new RenderedTable(headers, rows, "No matching records", false);
        }
        for (SupplyChainDtos.BillsPendingRowDto r : report.rows()) {
            rows.add(buildBillsPendingRow(r, "BILLS_PENDING"));
        }
        if (!report.goodsPendingRows().isEmpty()) {
            rows.add(new RenderedRow(
                "SEC:GOODS_PENDING",
                RowKind.SECTION_HEADER,
                new Object[]{"--- Bills Made / Received, Goods Pending ---", "", "", "", "", ""},
                null, null, null, null, null, null, null,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
            for (SupplyChainDtos.BillsPendingRowDto r : report.goodsPendingRows()) {
                rows.add(buildBillsPendingRow(r, "GOODS_PENDING"));
            }
        }
        String summary = "Bills Pending (" + nonNull(report.type()) + ") as of " + report.asOfDate()
            + " | Pending Qty: " + fmtQty(report.totalPendingQty())
            + " | Pending Value: \u20B9 " + fmtAmt(report.totalPendingValue());
        return new RenderedTable(headers, rows, summary, !rows.isEmpty());
    }

    private static RenderedRow buildBillsPendingRow(SupplyChainDtos.BillsPendingRowDto r, String tag) {
        String ref = (r.trackingNo() != null && !r.trackingNo().isBlank() ? "Trk: " + r.trackingNo() : "")
            + (r.orderRefNo() != null && !r.orderRefNo().isBlank() ? " / Ord: " + r.orderRefNo() : "");
        return new RenderedRow(
            tag + ":" + (r.allocationId() != null ? r.allocationId() : r.voucherNumber()),
            RowKind.DATA,
            new Object[]{
                nonNull(r.partyName()) + " — " + nonNull(r.stockItemName()),
                ref.trim().isEmpty() ? nonNull(r.category()) : ref.trim(),
                (r.voucherDate() != null ? r.voucherDate().toString() : "") + " #" + nonNull(r.voucherNumber()),
                fmtQty(r.deliveredQty()),
                "Billed " + fmtQty(r.billedQty()) + " / Pend " + fmtQty(r.pendingQty()),
                fmtAmt(r.pendingValue())
            },
            null,
            r.stockItemId(),
            null,
            r.voucherId(),
            null,
            r.voucherDate(),
            r.voucherDate(),
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            safeDec(r.pendingQty()),
            safeDec(r.pendingValue()),
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            List.of()
        );
    }

    // -------------------------------------------------------------------------
    // 7. Inventory Registers (STOCK_TRANSFERS / PHYSICAL_STOCK)
    // -------------------------------------------------------------------------

    public static RenderedTable renderInventoryRegister(SupplyChainDtos.InventoryRegisterReportDto report) {
        boolean physical = report != null && "PHYSICAL_STOCK".equalsIgnoreCase(report.registerType());
        String[] headers = physical
            ? new String[]{
                "Stock Item / Godown / Batch", "Vch No. & Status", "Voucher Date",
                "Book Qty -> Physical Count", "Variance (+/-)", "Variance Value (\u20B9)"
            }
            : new String[]{
                "Stock Item / Party / Mode", "Vch Type & No.", "Voucher Date",
                "Inward / Prod Qty (\u20B9)", "Outward / Cons Qty (\u20B9)", "Net Value (\u20B9)"
            };
        List<RenderedRow> rows = new ArrayList<>();
        if (report == null) {
            return new RenderedTable(headers, rows, "No matching records", false);
        }
        if (!report.vouchers().isEmpty()) {
            for (SupplyChainDtos.InventoryRegisterVoucherRowDto v : report.vouchers()) {
                Object[] cells = physical
                    ? new Object[]{
                        nonNull(v.stockItemName()) + " (" + nonNull(v.godownName())
                            + (v.batchName() != null && !v.batchName().isBlank() ? " / " + v.batchName() : "") + ")",
                        "#" + nonNull(v.voucherNumber()) + " [" + nonNull(v.status()) + "]",
                        v.voucherDate() != null ? v.voucherDate().toString() : "",
                        fmtQty(v.bookQtyBefore()) + " -> " + fmtQty(v.physicalCountedQty()),
                        fmtQty(v.varianceQty()),
                        fmtAmt(v.varianceValue())
                    }
                    : new Object[]{
                        nonNull(v.stockItemName())
                            + (v.persistedView() != null ? " [" + v.persistedView() + "]" : ""),
                        nonNull(v.voucherTypeName()) + " #" + nonNull(v.voucherNumber()),
                        v.voucherDate() != null ? v.voucherDate().toString() : "",
                        fmtQty(v.inwardQty()) + " / \u20B9 " + fmtAmt(v.inwardValue()),
                        fmtQty(v.outwardQty()) + " / \u20B9 " + fmtAmt(v.outwardValue()),
                        fmtAmt(safeDec(v.inwardValue()).subtract(safeDec(v.outwardValue())))
                    };
                rows.add(new RenderedRow(
                    "REG:" + (v.voucherId() != null ? v.voucherId() : v.voucherNumber()),
                    RowKind.DATA,
                    cells,
                    null,
                    null,
                    null,
                    v.voucherId(),
                    null,
                    v.voucherDate(),
                    v.voucherDate(),
                    safeDec(v.inwardValue()),
                    safeDec(v.outwardValue()),
                    physical ? safeDec(v.varianceQty()) : safeDec(v.inwardQty()),
                    physical ? safeDec(v.varianceValue()) : safeDec(v.inwardValue()),
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    List.of()
                ));
            }
        } else {
            for (SupplyChainDtos.InventoryRegisterMonthRowDto m : report.monthlySummary()) {
                rows.add(new RenderedRow(
                    "REGM:" + nonNull(m.yearMonth()),
                    RowKind.DATA,
                    new Object[]{
                        nonNull(m.monthLabel()),
                        m.voucherCount() + " voucher(s)",
                        m.periodFrom() + " .. " + m.periodTo(),
                        fmtQty(m.inwardQty()) + " / \u20B9 " + fmtAmt(m.inwardValue()),
                        fmtQty(m.outwardQty()) + " / \u20B9 " + fmtAmt(m.outwardValue()),
                        fmtAmt(safeDec(m.inwardValue()))
                    },
                    null, null, null, null, null, m.periodFrom(), m.periodTo(),
                    safeDec(m.inwardValue()), safeDec(m.outwardValue()),
                    safeDec(m.inwardQty()), safeDec(m.inwardValue()),
                    BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                ));
            }
        }
        String summary = nonNull(report.title()) + " (" + report.fromDate() + " .. " + report.toDate() + ")"
            + " | Vouchers: " + report.voucherCount()
            + (physical
                ? " | Total Variance Qty: " + fmtQty(report.totalVarianceQty())
                    + " | Variance Value: \u20B9 " + fmtAmt(report.totalVarianceValue())
                : " | Inward: \u20B9 " + fmtAmt(report.totalInwardValue())
                    + " | Outward: \u20B9 " + fmtAmt(report.totalOutwardValue()));
        return new RenderedTable(headers, rows, summary, !rows.isEmpty());
    }

    // -------------------------------------------------------------------------
    // 8. Hierarchical Godown Summary
    // -------------------------------------------------------------------------

    public static RenderedTable renderGodownSummary(
        SupplyChainDtos.GodownSummaryReportDto report,
        boolean detailedMode,
        String[] baseHeaders
    ) {
        List<RenderedRow> rows = new ArrayList<>();
        if (report == null) {
            return new RenderedTable(baseHeaders, rows, "No matching records", false);
        }
        String asOfStr = report.asOfDate() != null ? report.asOfDate().toString() : "";
        if (!report.godowns().isEmpty()) {
            for (SupplyChainDtos.GodownHierarchyNodeDto root : report.godowns()) {
                appendGodownHierarchyNode(rows, root, asOfStr, report.rows(), detailedMode);
            }
        } else {
            for (SupplyChainDtos.GodownSummaryRowDto r : report.rows()) {
                rows.add(buildGodownItemRow(r, "", asOfStr));
            }
        }
        String summary = "Godown Summary as of " + asOfStr
            + " | Opening: \u20B9 " + fmtAmt(report.totalOpeningValue())
            + " | Inward: \u20B9 " + fmtAmt(report.totalInwardValue())
            + " | Outward: \u20B9 " + fmtAmt(report.totalOutwardValue())
            + " | Closing: \u20B9 " + fmtAmt(report.totalClosingValue());
        return new RenderedTable(baseHeaders, rows, summary, !rows.isEmpty());
    }

    private static void appendGodownHierarchyNode(
        List<RenderedRow> rows,
        SupplyChainDtos.GodownHierarchyNodeDto node,
        String asOfStr,
        List<SupplyChainDtos.GodownSummaryRowDto> itemRows,
        boolean detailedMode
    ) {
        String indent = "  ".repeat(Math.max(0, node.depthLevel()));
        String storageBadge = node.allowStorageOfMaterials() ? "" : " [Group Only]";
        rows.add(new RenderedRow(
            "GDN:" + (node.godownId() != null ? node.godownId() : node.godownName()),
            RowKind.GROUP,
            new Object[]{
                indent + nonNull(node.godownName()) + storageBadge,
                "Opening " + fmtQty(node.openingQty()) + " (\u20B9 " + fmtAmt(node.openingValue()) + ")",
                asOfStr,
                fmtQty(node.inwardQty()) + " / \u20B9 " + fmtAmt(node.inwardValue()),
                fmtQty(node.outwardQty()) + " / \u20B9 " + fmtAmt(node.outwardValue()),
                fmtQty(node.closingQty()) + " = \u20B9 " + fmtAmt(node.closingValue())
            },
            null,
            null,
            node.godownId(),
            null,
            null,
            null,
            null,
            safeDec(node.inwardValue()),
            safeDec(node.outwardValue()),
            safeDec(node.closingQty()),
            safeDec(node.closingValue()),
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            List.of()
        ));
        if (detailedMode || node.children().isEmpty()) {
            for (SupplyChainDtos.GodownSummaryRowDto ir : itemRows) {
                if (node.godownId() != null && node.godownId().equals(ir.godownId())) {
                    rows.add(buildGodownItemRow(ir, indent + "  ", asOfStr));
                }
            }
        }
        for (SupplyChainDtos.GodownHierarchyNodeDto child : node.children()) {
            appendGodownHierarchyNode(rows, child, asOfStr, itemRows, detailedMode);
        }
    }

    private static RenderedRow buildGodownItemRow(
        SupplyChainDtos.GodownSummaryRowDto r,
        String indent,
        String asOfStr
    ) {
        return new RenderedRow(
            "GDNI:" + r.godownId() + ":" + r.stockItemId(),
            RowKind.DATA,
            new Object[]{
                indent + nonNull(r.godownName()),
                nonNull(r.stockItemName()) + " (" + nonNull(r.uomSymbol()) + ")",
                asOfStr,
                fmtQty(r.inwardQty()) + " / \u20B9 " + fmtAmt(r.inwardValue()),
                fmtQty(r.outwardQty()) + " / \u20B9 " + fmtAmt(r.outwardValue()),
                fmtQty(r.closingQty()) + " @ " + fmtAmt(r.closingRate()) + " = \u20B9 " + fmtAmt(r.closingValue())
            },
            null,
            r.stockItemId(),
            r.godownId(),
            null,
            null,
            null,
            null,
            safeDec(r.inwardValue()),
            safeDec(r.outwardValue()),
            safeDec(r.closingQty()),
            safeDec(r.closingValue()),
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            List.of()
        );
    }

    // -------------------------------------------------------------------------
    // 9. Stock Category Summary
    // -------------------------------------------------------------------------

    public static RenderedTable renderStockCategorySummary(
        SupplyChainDtos.StockCategorySummaryReportDto report,
        boolean detailedMode
    ) {
        String[] headers = new String[]{
            "Stock Category / Item", "Items / UOM", "Period",
            "Inward Qty / Value (\u20B9)", "Outward Qty / Value (\u20B9)", "Closing Qty / Value (\u20B9)"
        };
        List<RenderedRow> rows = new ArrayList<>();
        if (report == null) {
            return new RenderedTable(headers, rows, "No matching records", false);
        }
        String period = report.fromDate() + " .. " + report.toDate();
        for (SupplyChainDtos.StockCategorySummaryRowDto cat : report.categories()) {
            String indent = "  ".repeat(Math.max(0, cat.depthLevel()));
            rows.add(new RenderedRow(
                "CAT:" + (cat.stockCategoryId() != null ? cat.stockCategoryId() : cat.stockCategoryName()),
                RowKind.GROUP,
                new Object[]{
                    indent + "[Category] " + nonNull(cat.stockCategoryName()),
                    cat.itemCount() + " item(s)",
                    period,
                    fmtQty(cat.inwardQty()) + " / \u20B9 " + fmtAmt(cat.inwardValue()),
                    fmtQty(cat.outwardQty()) + " / \u20B9 " + fmtAmt(cat.outwardValue()),
                    fmtQty(cat.closingQty()) + " = \u20B9 " + fmtAmt(cat.closingValue())
                },
                null, null, null, null, null, report.fromDate(), report.toDate(),
                safeDec(cat.inwardValue()), safeDec(cat.outwardValue()),
                safeDec(cat.closingQty()), safeDec(cat.closingValue()),
                BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
            if (detailedMode || report.categories().size() <= 5) {
                for (SupplyChainDtos.StockSummaryItemDto item : report.items()) {
                    if (cat.stockCategoryId() != null && cat.stockCategoryId().equals(item.stockCategoryId())) {
                        rows.add(new RenderedRow(
                            "CATI:" + item.stockItemId(),
                            RowKind.DATA,
                            new Object[]{
                                indent + "  " + nonNull(item.stockItemName()),
                                nonNull(item.uomSymbol()) + " / " + nonNull(item.costingMethod()),
                                period,
                                fmtQty(item.inwardQty()) + " / \u20B9 " + fmtAmt(item.inwardValue()),
                                fmtQty(item.outwardQty()) + " / \u20B9 " + fmtAmt(item.outwardValue()),
                                fmtQty(item.closingQty()) + " @ " + fmtAmt(item.closingRate()) + " = \u20B9 " + fmtAmt(item.closingValue())
                            },
                            item.stockGroupId(), item.stockItemId(), null, null, null,
                            report.fromDate(), report.toDate(),
                            safeDec(item.inwardValue()), safeDec(item.outwardValue()),
                            safeDec(item.closingQty()), safeDec(item.closingValue()),
                            BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                        ));
                    }
                }
            }
        }
        String summary = "Stock Category Summary (" + period + ") | Categories: " + report.categories().size()
            + " | Closing Value: \u20B9 " + fmtAmt(report.totalClosingValue());
        return new RenderedTable(headers, rows, summary, !rows.isEmpty());
    }

    // -------------------------------------------------------------------------
    // 10. BOM Cost Estimation
    // -------------------------------------------------------------------------

    public static RenderedTable renderBomCostEstimation(
        SupplyChainDtos.BomCostEstimationReportDto report,
        boolean detailedMode
    ) {
        String[] headers = new String[]{
            "Finished Product & BOM", "Unit / Est. Qty", "As Of Date",
            "Components + Addl Cost (\u20B9)", "Scrap Credit / Std Price (\u20B9)", "Effective Unit Cost / Margin"
        };
        List<RenderedRow> rows = new ArrayList<>();
        if (report == null) {
            return new RenderedTable(headers, rows, "No matching records", false);
        }
        String asOf = report.asOfDate() != null ? report.asOfDate().toString() : "";
        for (SupplyChainDtos.BomCostEstimationRowDto est : report.estimations()) {
            rows.add(new RenderedRow(
                "BOM:" + est.bomId(),
                RowKind.DATA,
                new Object[]{
                    nonNull(est.stockItemName()) + " — " + nonNull(est.bomName()),
                    fmtQty(est.estimatedQty()) + " " + nonNull(est.uomSymbol()) + " (Base " + fmtQty(est.unitOfManufacture()) + ")",
                    asOf,
                    "\u20B9 " + fmtAmt(est.componentTotalCost()) + " + \u20B9 " + fmtAmt(est.additionalCostTotal()),
                    "-\u20B9 " + fmtAmt(est.scrapDeductionTotal()) + " | SP \u20B9 " + fmtAmt(est.standardSellingPrice()),
                    "\u20B9 " + fmtAmt(est.effectiveUnitCost()) + "/u (" + fmtAmt(est.estimatedMarginPct()) + "%)"
                },
                est.stockGroupId(), est.stockItemId(), null, null, null, null, report.asOfDate(),
                safeDec(est.componentTotalCost()), safeDec(est.additionalCostTotal()),
                safeDec(est.estimatedQty()), safeDec(est.effectiveTotalCost()),
                BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
            if (detailedMode) {
                for (SupplyChainDtos.ManufacturingPreviewLineDto comp : est.components()) {
                    rows.add(new RenderedRow(
                        "BOMC:" + est.bomId() + ":" + comp.lineNo(),
                        RowKind.SECTION_HEADER,
                        new Object[]{
                            "  [Raw] " + nonNull(comp.stockItemName()),
                            fmtQty(comp.resolvedQuantity()) + " " + nonNull(comp.uomSymbol()),
                            "RAW_MATERIAL",
                            "@ \u20B9 " + fmtAmt(comp.resolvedRate()),
                            "",
                            "\u20B9 " + fmtAmt(comp.amount())
                        },
                        null, comp.stockItemId(), comp.godownId(), null, null, null, null,
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                    ));
                }
                for (SupplyChainDtos.ManufacturingPreviewLineDto co : est.coProductsAndScrap()) {
                    rows.add(new RenderedRow(
                        "BOMS:" + est.bomId() + ":" + co.lineNo(),
                        RowKind.SECTION_HEADER,
                        new Object[]{
                            "  [" + nonNull(co.componentType()) + "] " + nonNull(co.stockItemName()),
                            fmtQty(co.resolvedQuantity()) + " " + nonNull(co.uomSymbol()),
                            fmtAmt(co.costAllocationPct()) + "% alloc",
                            "",
                            "@ \u20B9 " + fmtAmt(co.resolvedRate()),
                            "-\u20B9 " + fmtAmt(co.amount())
                        },
                        null, co.stockItemId(), co.godownId(), null, null, null, null,
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                    ));
                }
            }
        }
        String summary = "BOM Cost Estimation as of " + asOf + " | Active BOMs: " + report.estimations().size()
            + " | [Alt+F1] Expand Components & Scrap";
        return new RenderedTable(headers, rows, summary, false);
    }

    // -------------------------------------------------------------------------
    // 11. Full 360° Stock Query (All 7 Sections + ATP + Clickable Alternatives & Movements)
    // -------------------------------------------------------------------------

    public static RenderedTable renderStockQuery360(
        SupplyChainDtos.StockQuery360ReportDto q,
        String[] baseHeaders
    ) {
        List<RenderedRow> rows = new ArrayList<>();
        if (q == null) {
            return new RenderedTable(baseHeaders, rows, "Select a Stock Item [F4] for 360\u00B0 Stock Query", false);
        }
        String period = q.fromDate() + " .. " + q.toDate();

        // Section 1: Master, HSN/GST, Valuation & Standard Prices
        rows.add(new RenderedRow(
            "SQ:MASTER",
            RowKind.GROUP,
            new Object[]{
                "Master: " + nonNull(q.stockItemName()) + " (" + nonNull(q.stockGroupName()) + " / " + nonNull(q.stockCategoryName()) + ")",
                "HSN " + nonNull(q.hsnSacCode()) + " | GST " + fmtAmt(q.gstRatePct()) + "% | " + nonNull(q.costingMethod()),
                "Mkt: " + nonNull(q.marketValuationMethod()) + (q.nrvUnitPrice() != null ? " (NRV \u20B9 " + fmtAmt(q.nrvUnitPrice()) + ")" : ""),
                "Std Cost: \u20B9 " + fmtAmt(q.standardCost()),
                "Std SP: \u20B9 " + fmtAmt(q.standardSellingPrice()),
                "Closing: " + fmtQty(q.closingQty()) + " " + nonNull(q.uomSymbol()) + " = \u20B9 " + fmtAmt(q.closingValue())
            },
            q.stockGroupId(), q.stockItemId(), null, null, null, q.fromDate(), q.toDate(),
            BigDecimal.ZERO, BigDecimal.ZERO, safeDec(q.closingQty()), safeDec(q.closingValue()),
            BigDecimal.ZERO, BigDecimal.ZERO, List.of()
        ));

        // Section 2: Balance & Available-to-Promise (ATP)
        rows.add(new RenderedRow(
            "SQ:ATP",
            RowKind.GROUP,
            new Object[]{
                "Balance & Available-to-Promise (ATP)",
                "Opening: " + fmtQty(q.openingQty()) + " (\u20B9 " + fmtAmt(q.openingValue()) + ")",
                period,
                "In: " + fmtQty(q.inwardQty()) + " | Pend PO: " + fmtQty(q.pendingPurchaseOrderQty()),
                "Out: " + fmtQty(q.outwardQty()) + " | Pend SO: " + fmtQty(q.pendingSalesOrderQty()),
                "ATP: " + fmtQty(q.availableToPromiseQty()) + " " + nonNull(q.uomSymbol())
            },
            q.stockGroupId(), q.stockItemId(), null, null, null, q.fromDate(), q.toDate(),
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, List.of()
        ));

        // Section 3: Last Purchase & Last Sale (Enter opens voucher!)
        SupplyChainDtos.StockQueryLastPartyTxDto lp = q.lastPurchase();
        SupplyChainDtos.StockQueryLastPartyTxDto ls = q.lastSale();
        LocalDate lpDate = lp != null ? lp.voucherDate() : q.lastPurchaseDate();
        String lpParty = lp != null ? nonNull(lp.partyName()) : nonNull(q.lastPurchaseParty());
        BigDecimal lpQty = lp != null ? lp.quantity() : q.lastPurchaseQty();
        BigDecimal lpRate = lp != null ? lp.rate() : q.lastPurchaseRate();
        LocalDate lsDate = ls != null ? ls.voucherDate() : (q.lastSaleDate() != null ? q.lastSaleDate() : q.lastSalesDate());
        String lsParty = ls != null ? nonNull(ls.partyName()) : (q.lastSaleParty() != null ? q.lastSaleParty() : nonNull(q.lastSalesParty()));
        BigDecimal lsQty = ls != null ? ls.quantity() : (q.lastSaleQty() != null ? q.lastSaleQty() : q.lastSalesQty());
        BigDecimal lsRate = ls != null ? ls.rate() : (q.lastSaleRate() != null ? q.lastSaleRate() : q.lastSalesRate());

        rows.add(new RenderedRow(
            "SQ:LAST_PUR_SALE",
            RowKind.DATA,
            new Object[]{
                "Last Purchase: " + (lpParty.isEmpty() ? "-" : lpParty)
                    + " | Last Sale: " + (lsParty.isEmpty() ? "-" : lsParty),
                (lp != null ? "#" + nonNull(lp.voucherNumber()) : "-")
                    + " / " + (ls != null ? "#" + nonNull(ls.voucherNumber()) : "-"),
                (lpDate != null ? lpDate.toString() : "-") + " / " + (lsDate != null ? lsDate.toString() : "-"),
                lpQty != null ? fmtQty(lpQty) + " @ \u20B9 " + fmtAmt(lpRate) : "-",
                lsQty != null ? fmtQty(lsQty) + " @ \u20B9 " + fmtAmt(lsRate) : "-",
                "Rate \u20B9 " + fmtAmt(q.closingRate())
            },
            null, q.stockItemId(), null,
            ls != null && ls.voucherId() != null ? ls.voucherId() : (lp != null ? lp.voucherId() : null),
            null, q.fromDate(), q.toDate(),
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, List.of()
        ));

        // Section 4: Godown & Batch Breakup
        for (SupplyChainDtos.StockQueryGodownBatchRowDto gb : q.effectiveGodownBreakup()) {
            String expTag = gb.expiryDate() != null
                ? "Exp " + gb.expiryDate() + (gb.expired() ? " [EXPIRED]" : "")
                : "No Expiry";
            rows.add(new RenderedRow(
                "SQ:GB:" + gb.godownId() + ":" + gb.batchId(),
                RowKind.DATA,
                new Object[]{
                    "[Godown/Batch] " + nonNull(gb.godownName()),
                    nonNull(gb.batchName()) + " (" + expTag + ")",
                    gb.mfgDate() != null ? "Mfg " + gb.mfgDate() : "-",
                    fmtQty(gb.closingQty()),
                    "@ \u20B9 " + fmtAmt(gb.closingRate()),
                    "\u20B9 " + fmtAmt(gb.closingValue())
                },
                null, q.stockItemId(), gb.godownId(), null, null, null, null,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
        }

        // Section 5: Pending Sales & Purchase Orders
        for (SupplyChainDtos.StockQueryPendingOrderRowDto so : q.pendingSalesOrders()) {
            rows.add(new RenderedRow(
                "SQ:PSO:" + so.orderAllocationId(),
                RowKind.DATA,
                new Object[]{
                    "[Pending SO] " + nonNull(so.orderNo()) + " — " + nonNull(so.partyName()),
                    nonNull(so.status()),
                    so.dueDate() != null ? "Due " + so.dueDate() : "",
                    "Ord " + fmtQty(so.orderedQty()),
                    "Pend " + fmtQty(so.pendingQty()) + " @ " + fmtAmt(so.rate()),
                    "\u20B9 " + fmtAmt(so.pendingValue())
                },
                null, q.stockItemId(), null, so.orderVoucherId(), null, null, null,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
        }
        for (SupplyChainDtos.StockQueryPendingOrderRowDto po : q.pendingPurchaseOrders()) {
            rows.add(new RenderedRow(
                "SQ:PPO:" + po.orderAllocationId(),
                RowKind.DATA,
                new Object[]{
                    "[Pending PO] " + nonNull(po.orderNo()) + " — " + nonNull(po.partyName()),
                    nonNull(po.status()),
                    po.dueDate() != null ? "Due " + po.dueDate() : "",
                    "Ord " + fmtQty(po.orderedQty()),
                    "Pend " + fmtQty(po.pendingQty()) + " @ " + fmtAmt(po.rate()),
                    "\u20B9 " + fmtAmt(po.pendingValue())
                },
                null, q.stockItemId(), null, po.orderVoucherId(), null, null, null,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
        }

        // Section 6: Same-Category Alternatives (Enter pivots Stock Query to selected alternative!)
        for (SupplyChainDtos.StockQueryAlternativeItemDto alt : q.sameCategoryAlternatives()) {
            rows.add(new RenderedRow(
                "SQ:ALT:" + alt.stockItemId(),
                RowKind.DATA,
                new Object[]{
                    "[Same-Category Alt] " + nonNull(alt.stockItemName()),
                    nonNull(alt.partNo()) + " (" + nonNull(alt.uomSymbol()) + ")",
                    "Enter -> Pivot Query",
                    "Close " + fmtQty(alt.closingQty()) + " @ " + fmtAmt(alt.closingRate()),
                    "Std SP \u20B9 " + fmtAmt(alt.standardSellingPrice()),
                    "\u20B9 " + fmtAmt(alt.closingValue())
                },
                null, alt.stockItemId(), null, null, null, q.fromDate(), q.toDate(),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
        }

        // Section 7: Recent Movements (Enter opens voucher!)
        for (SupplyChainDtos.StockQueryMovementRowDto mov : q.movements()) {
            boolean inward = "INWARD".equalsIgnoreCase(mov.movementDirection());
            rows.add(new RenderedRow(
                "SQ:MOV:" + (mov.voucherId() != null ? mov.voucherId() : mov.voucherNumber()),
                RowKind.DATA,
                new Object[]{
                    "[Movement] " + nonNull(mov.particulars()),
                    nonNull(mov.voucherTypeName()) + " #" + nonNull(mov.voucherNumber()),
                    mov.voucherDate() != null ? mov.voucherDate().toString() : "",
                    inward ? fmtQty(mov.quantity()) + " @ " + fmtAmt(mov.rate()) : "-",
                    !inward ? fmtQty(mov.quantity()) + " @ " + fmtAmt(mov.rate()) : "-",
                    "\u20B9 " + fmtAmt(mov.value())
                },
                null, q.stockItemId(), null, mov.voucherId(), null, null, null,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
        }

        String summary = "360\u00B0 Stock Query: " + nonNull(q.stockItemName())
            + " | Closing: " + fmtQty(q.closingQty()) + " " + nonNull(q.uomSymbol())
            + " (\u20B9 " + fmtAmt(q.closingValue()) + ")"
            + " | ATP: " + fmtQty(q.availableToPromiseQty())
            + " | Alts: " + q.sameCategoryAlternatives().size()
            + " | Movements: " + q.movements().size();
        return new RenderedTable(baseHeaders, rows, summary, false);
    }

    private static BigDecimal resolveOrderPendingValue(SupplyChainDtos.OpenOrderLineDto o) {
        if (o.pendingValue() != null && o.pendingValue().signum() > 0) {
            return o.pendingValue().setScale(2, RoundingMode.HALF_UP);
        }
        return safeDec(o.pendingQty()).multiply(safeDec(o.rate())).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal safeDec(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String nonNull(String s) {
        return s == null ? "" : s;
    }

    private static String fmtAmt(BigDecimal val) {
        return (val == null ? BigDecimal.ZERO : val).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String fmtQty(BigDecimal val) {
        return (val == null ? BigDecimal.ZERO : val).setScale(3, RoundingMode.HALF_UP).toPlainString();
    }
}
