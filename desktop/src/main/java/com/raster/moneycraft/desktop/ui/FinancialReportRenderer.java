package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.AccountBookReportDto;
import com.raster.moneycraft.desktop.client.dto.BalanceSheetReportDto;
import com.raster.moneycraft.desktop.client.dto.FinancialReportDtos;
import com.raster.moneycraft.desktop.client.dto.ProfitAndLossReportDto;
import com.raster.moneycraft.desktop.client.dto.TrialBalanceReportDto;
import com.raster.moneycraft.desktop.client.dto.TrialBalanceRowDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Strongly-typed multi-row table renderer and exact {@link BigDecimal} visible-subtotal engine
 * for ALL Wave 5 Financial Statements, Account Books, Outstandings/Ageing, Cost Centres,
 * Statistics, and Exception Reports ({@code GAP-W5-SWG-002}, {@code GAP-W5-SWG-003},
 * {@code GAP-W5-SWG-004}, {@code GAP-W5-SWG-005}).
 *
 * <p>Uses {@link BigDecimal} exclusively (zero {@code float}/{@code double} arithmetic).
 */
public final class FinancialReportRenderer {

    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private FinancialReportRenderer() {
    }

    public enum RowKind {
        DATA,
        GROUP,
        LEDGER,
        MONTH,
        BILL,
        NOTE,
        SECTION_HEADER,
        SUBTOTAL,
        TOTAL
    }

    public record FinancialRow(
        String rowKey,
        RowKind kind,
        int depthLevel,
        String parentRowKey,
        Object[] cells,
        UUID groupId,
        UUID ledgerId,
        UUID voucherId,
        UUID stockItemId,
        UUID costCategoryId,
        UUID costCentreId,
        UUID secondaryGroupId,
        UUID secondaryLedgerId,
        String targetRoute,
        String drillEntityType,
        String drillCode,
        LocalDate drillFromDate,
        LocalDate drillToDate,
        boolean expandable,
        BigDecimal numA,
        BigDecimal numB,
        BigDecimal numC,
        BigDecimal numD,
        BigDecimal numE,
        BigDecimal numF,
        List<BigDecimal> comparativeValues
    ) {
        public FinancialRow {
            comparativeValues = comparativeValues == null ? List.of() : List.copyOf(comparativeValues);
        }

        public boolean isDataOrGroup() {
            return kind != RowKind.SECTION_HEADER && kind != RowKind.SUBTOTAL && kind != RowKind.TOTAL;
        }
    }

    public record FinancialTable(
        String[] headers,
        List<FinancialRow> rows,
        String summaryText,
        boolean hasGrandTotalFooter,
        String totalStrategy
    ) {
    }

    public record FinancialDrillFrame(
        String viewName,
        String route,
        UUID groupId,
        UUID ledgerId,
        UUID costCategoryId,
        UUID costCentreId,
        String costCentreView,
        LocalDate fromDate,
        LocalDate toDate,
        boolean monthlyMode,
        boolean columnarMode,
        boolean ledgerWiseMode,
        int selectedRowIndex,
        String selectedRowKey
    ) {
    }

    // =========================================================================
    // 1. Trial Balance (Hierarchical Group Tree + F5 Ledger-Wise + Unadj Forex)
    // =========================================================================

    public static FinancialTable renderTrialBalance(
        TrialBalanceReportDto report,
        boolean detailedMode,
        boolean ledgerWiseMode,
        boolean showOpening,
        boolean showTransactions,
        UUID scopedGroupId,
        Set<String> explodedRowKeys,
        List<ComparativeColumnDialog.ColumnSpec> comparativeCols,
        Map<Integer, TrialBalanceReportDto> comparativeData
    ) {
        List<ComparativeColumnDialog.ColumnSpec> comps = comparativeCols == null ? List.of() : comparativeCols;
        Map<Integer, TrialBalanceReportDto> compMap = comparativeData == null ? Map.of() : comparativeData;
        Set<String> exploded = explodedRowKeys == null ? Set.of() : explodedRowKeys;

        List<String> headers = new ArrayList<>();
        headers.add("Account / Group");
        if (showOpening) {
            headers.add("Opening Dr (\u20B9)");
            headers.add("Opening Cr (\u20B9)");
        }
        if (showTransactions) {
            headers.add("Transactions Dr (\u20B9)");
            headers.add("Transactions Cr (\u20B9)");
        }
        headers.add("Closing Dr (\u20B9)");
        headers.add("Closing Cr (\u20B9)");
        for (ComparativeColumnDialog.ColumnSpec c : comps) {
            headers.add(c.label() + " (Net \u20B9)");
        }

        List<FinancialRow> rows = new ArrayList<>();
        if (report == null) {
            return new FinancialTable(headers.toArray(new String[0]), rows, "No matching records", false, "TRIAL_BALANCE");
        }

        List<Map<String, BigDecimal>> compClosingNet = new ArrayList<>();
        for (int i = 0; i < comps.size(); i++) {
            Map<String, BigDecimal> index = new LinkedHashMap<>();
            TrialBalanceReportDto comp = compMap.get(i);
            if (comp != null) {
                indexTrialBalanceRows(comp.groupRows(), index);
                indexTrialBalanceRows(comp.ledgerRows(), index);
            }
            compClosingNet.add(index);
        }

        if (ledgerWiseMode && !report.ledgerRows().isEmpty()) {
            List<TrialBalanceRowDto> source = report.ledgerRows();
            for (TrialBalanceRowDto row : source) {
                if (scopedGroupId != null
                    && !scopedGroupId.equals(row.groupId())
                    && !scopedGroupId.equals(row.parentGroupId())) {
                    continue;
                }
                rows.add(buildTrialBalanceRow(
                    row, 0, null, false, false, showOpening, showTransactions, comps.size(), compClosingNet,
                    report.fromDate(), report.toDate()
                ));
            }
        } else {
            List<TrialBalanceRowDto> roots = resolveTrialBalanceRoots(report, scopedGroupId);
            for (TrialBalanceRowDto row : roots) {
                appendTrialBalanceTreeRecursive(
                    row, 0, null, detailedMode, exploded, showOpening, showTransactions,
                    comps.size(), compClosingNet, report.fromDate(), report.toDate(), rows
                );
            }
        }

        BigDecimal forexDr = safe(report.unadjustedForexDebit());
        BigDecimal forexCr = safe(report.unadjustedForexCredit());
        if (scopedGroupId == null && (forexDr.signum() > 0 || forexCr.signum() > 0)) {
            List<Object> cells = new ArrayList<>();
            cells.add("Unadjusted Forex Gain/Loss");
            if (showOpening) {
                cells.add("0.00");
                cells.add("0.00");
            }
            if (showTransactions) {
                cells.add("0.00");
                cells.add("0.00");
            }
            cells.add(fmt(forexDr));
            cells.add(fmt(forexCr));
            for (int i = 0; i < comps.size(); i++) {
                cells.add("0.00");
            }
            rows.add(new FinancialRow(
                "TB:UNADJUSTED_FOREX", RowKind.DATA, 0, null, cells.toArray(),
                null, null, null, null, null, null, null, null,
                null, "FOREX", "FOREX", report.fromDate(), report.toDate(), false,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, forexDr, forexCr,
                zeroList(comps.size())
            ));
        }

        BigDecimal openDiff = safe(report.totalOpeningDebit()).subtract(safe(report.totalOpeningCredit()));
        if (scopedGroupId == null && openDiff.signum() != 0) {
            BigDecimal diffDr = openDiff.signum() < 0 ? openDiff.abs() : BigDecimal.ZERO;
            BigDecimal diffCr = openDiff.signum() > 0 ? openDiff : BigDecimal.ZERO;
            List<Object> cells = new ArrayList<>();
            cells.add("Difference in Opening Balances");
            if (showOpening) {
                cells.add(fmt(diffDr));
                cells.add(fmt(diffCr));
            }
            if (showTransactions) {
                cells.add("0.00");
                cells.add("0.00");
            }
            cells.add(fmt(diffDr));
            cells.add(fmt(diffCr));
            for (int i = 0; i < comps.size(); i++) {
                cells.add("0.00");
            }
            rows.add(new FinancialRow(
                "TB:OPENING_DIFF", RowKind.DATA, 0, null, cells.toArray(),
                null, null, null, null, null, null, null, null,
                null, "OPENING_DIFF", "OPEN_DIFF", report.fromDate(), report.toDate(), false,
                diffDr, diffCr, BigDecimal.ZERO, BigDecimal.ZERO, diffDr, diffCr,
                zeroList(comps.size())
            ));
        }

        String scaleTag = !"UNITS".equalsIgnoreCase(report.roundingScale()) ? " | Scale: " + report.roundingScale() : "";
        String balTag = report.isBalanced() ? "Balanced" : ("Diff: \u20B9 " + fmt(report.differenceAmount()));
        String summary = "Trial Balance (" + report.fromDate() + " .. " + report.toDate() + ")"
            + (ledgerWiseMode ? " [Ledger-Wise]" : " [Group-Wise]")
            + (detailedMode ? " [Detailed]" : " [Condensed]")
            + scaleTag
            + " | Closing Dr: \u20B9 " + fmt(report.totalClosingDebit())
            + " | Closing Cr: \u20B9 " + fmt(report.totalClosingCredit())
            + " | " + balTag;
        return new FinancialTable(headers.toArray(new String[0]), rows, summary, !rows.isEmpty(), "TRIAL_BALANCE");
    }

    public static TrialBalanceRowDto findTrialBalanceNodeRecursive(List<TrialBalanceRowDto> nodes, UUID targetGroupId) {
        if (nodes == null || targetGroupId == null) {
            return null;
        }
        for (TrialBalanceRowDto node : nodes) {
            if (targetGroupId.equals(node.effectiveGroupId()) || targetGroupId.equals(node.id())) {
                return node;
            }
            TrialBalanceRowDto found = findTrialBalanceNodeRecursive(node.children(), targetGroupId);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static List<TrialBalanceRowDto> resolveTrialBalanceRoots(TrialBalanceReportDto report, UUID scopedGroupId) {
        if (scopedGroupId == null) {
            return !report.groupRows().isEmpty() ? report.groupRows() : report.ledgerRows();
        }
        TrialBalanceRowDto matched = findTrialBalanceNodeRecursive(report.groupRows(), scopedGroupId);
        if (matched != null && !matched.children().isEmpty()) {
            return matched.children();
        }
        List<TrialBalanceRowDto> directLedgers = new ArrayList<>();
        for (TrialBalanceRowDto lr : report.ledgerRows()) {
            if (scopedGroupId.equals(lr.groupId()) || scopedGroupId.equals(lr.parentGroupId())) {
                directLedgers.add(lr);
            }
        }
        if (!directLedgers.isEmpty()) {
            return directLedgers;
        }
        return matched != null ? List.of(matched) : List.of();
    }

    private static void appendTrialBalanceTreeRecursive(
        TrialBalanceRowDto node,
        int depth,
        String parentKey,
        boolean detailedMode,
        Set<String> explodedRowKeys,
        boolean showOpening,
        boolean showTransactions,
        int compCount,
        List<Map<String, BigDecimal>> compClosingNet,
        LocalDate fromDate,
        LocalDate toDate,
        List<FinancialRow> out
    ) {
        String key = tbRowKey(node);
        boolean hasChildren = node.children() != null && !node.children().isEmpty();
        boolean expanded = hasChildren && (detailedMode || explodedRowKeys.contains(key));
        out.add(buildTrialBalanceRow(
            node, depth, parentKey, hasChildren, expanded, showOpening, showTransactions,
            compCount, compClosingNet, fromDate, toDate
        ));
        if (expanded) {
            for (TrialBalanceRowDto child : node.children()) {
                appendTrialBalanceTreeRecursive(
                    child, depth + 1, key, detailedMode, explodedRowKeys, showOpening, showTransactions,
                    compCount, compClosingNet, fromDate, toDate, out
                );
            }
        }
    }

    private static FinancialRow buildTrialBalanceRow(
        TrialBalanceRowDto node,
        int depth,
        String parentKey,
        boolean expandable,
        boolean expanded,
        boolean showOpening,
        boolean showTransactions,
        int compCount,
        List<Map<String, BigDecimal>> compClosingNet,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        String key = tbRowKey(node);
        String indent = "  ".repeat(Math.max(0, depth));
        String marker = expandable ? (expanded ? "[-] " : "[+] ") : "";
        boolean isLedger = "LEDGER".equalsIgnoreCase(node.rowType())
            || (node.ledgerId() != null && node.children().isEmpty());

        List<BigDecimal> compVals = new ArrayList<>();
        for (int i = 0; i < compCount; i++) {
            compVals.add(compClosingNet.get(i).getOrDefault(key, BigDecimal.ZERO));
        }

        List<Object> cells = new ArrayList<>();
        cells.add(indent + marker + node.displayName());
        if (showOpening) {
            cells.add(fmt(node.openingDebit()));
            cells.add(fmt(node.openingCredit()));
        }
        if (showTransactions) {
            cells.add(fmt(node.periodDebit()));
            cells.add(fmt(node.periodCredit()));
        }
        cells.add(fmt(node.closingDebit()));
        cells.add(fmt(node.closingCredit()));
        for (BigDecimal cv : compVals) {
            cells.add(fmt(cv));
        }

        return new FinancialRow(
            key,
            isLedger ? RowKind.LEDGER : RowKind.GROUP,
            depth,
            parentKey,
            cells.toArray(),
            isLedger ? node.groupId() : node.effectiveGroupId(),
            isLedger ? node.effectiveLedgerId() : null,
            null,
            null,
            null,
            null,
            null,
            null,
            isLedger ? "BOOK:LEDGER_VOUCHERS" : "BOOK:GROUP_SUMMARY",
            isLedger ? "LEDGER" : "GROUP",
            node.code() != null ? node.code() : node.nature(),
            fromDate,
            toDate,
            expandable,
            safe(node.openingDebit()),
            safe(node.openingCredit()),
            safe(node.periodDebit()),
            safe(node.periodCredit()),
            safe(node.closingDebit()),
            safe(node.closingCredit()),
            compVals
        );
    }

    private static String tbRowKey(TrialBalanceRowDto node) {
        if (node.effectiveLedgerId() != null) {
            return "TB:L:" + node.effectiveLedgerId();
        }
        if (node.effectiveGroupId() != null) {
            return "TB:G:" + node.effectiveGroupId();
        }
        return "TB:N:" + node.displayName();
    }

    private static void indexTrialBalanceRows(List<TrialBalanceRowDto> rows, Map<String, BigDecimal> out) {
        if (rows == null) {
            return;
        }
        for (TrialBalanceRowDto r : rows) {
            BigDecimal net = safe(r.closingDebit()).subtract(safe(r.closingCredit()));
            out.put(tbRowKey(r), net);
            indexTrialBalanceRows(r.children(), out);
        }
    }

    // =========================================================================
    // 2. Balance Sheet (Horizontal T-Format default + Ctrl+H Vertical)
    // =========================================================================

    public static FinancialTable renderBalanceSheet(
        BalanceSheetReportDto bs,
        boolean detailedMode,
        String requestedFormat,
        Set<String> explodedRowKeys,
        List<ComparativeColumnDialog.ColumnSpec> comparativeCols,
        Map<Integer, BalanceSheetReportDto> comparativeData
    ) {
        List<ComparativeColumnDialog.ColumnSpec> comps = comparativeCols == null ? List.of() : comparativeCols;
        Map<Integer, BalanceSheetReportDto> compMap = comparativeData == null ? Map.of() : comparativeData;
        Set<String> exploded = explodedRowKeys == null ? Set.of() : explodedRowKeys;

        List<String> headers = new ArrayList<>(List.of(
            "Liabilities / Assets Head",
            "Schedule / Note",
            "As Of Date",
            "Liabilities (\u20B9)",
            "Assets (\u20B9)",
            "Working Capital / Net (\u20B9)"
        ));
        for (ComparativeColumnDialog.ColumnSpec c : comps) {
            headers.add(c.label() + " (\u20B9)");
        }

        List<FinancialRow> rows = new ArrayList<>();
        if (bs == null) {
            return new FinancialTable(headers.toArray(new String[0]), rows, "No matching records", false, "BALANCE_SHEET");
        }

        boolean hasStructuredData = !bs.liabilityLines().isEmpty()
            || !bs.assetLines().isEmpty()
            || (bs.unadjustedForexCredit() != null && bs.unadjustedForexCredit().signum() > 0)
            || (bs.unadjustedForexDebit() != null && bs.unadjustedForexDebit().signum() > 0)
            || (bs.profitAndLossBalance() != null && bs.profitAndLossBalance().signum() != 0)
            || (bs.closingStockValue() != null && bs.closingStockValue().signum() > 0)
            || (bs.openingBalanceDifference() != null && bs.openingBalanceDifference().signum() != 0);

        if (!hasStructuredData && comps.isEmpty()) {
            // Preserve legacy 2-row summary fallback for minimal stub DTOs without line arrays
            String dateStr = String.valueOf(bs.asOfDate());
            rows.add(new FinancialRow(
                "BS:LIAB_TOTAL", RowKind.DATA, 0, null,
                new Object[]{"Total Liabilities & Equity", "BS-LIAB", dateStr, "0.00", fmt(bs.totalLiabilities()), fmt(bs.totalLiabilities())},
                null, null, null, null, null, null, null, null, null, "BS", "BS-LIAB", null, bs.asOfDate(), false,
                safe(bs.totalLiabilities()), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
            rows.add(new FinancialRow(
                "BS:ASSET_TOTAL", RowKind.DATA, 0, null,
                new Object[]{"Total Assets", "BS-ASSET", dateStr, fmt(bs.totalAssets()), "0.00", fmt(bs.totalAssets())},
                null, null, null, null, null, null, null, null, null, "BS", "BS-ASSET", null, bs.asOfDate(), false,
                BigDecimal.ZERO, safe(bs.totalAssets()), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
            String summary = "As of " + bs.asOfDate() + " | Assets: \u20B9 " + fmt(bs.totalAssets())
                + " | Liabilities: \u20B9 " + fmt(bs.totalLiabilities());
            return new FinancialTable(headers.toArray(new String[0]), rows, summary, false, "NONE");
        }

        List<Map<String, BigDecimal>> compLookup = new ArrayList<>();
        for (int i = 0; i < comps.size(); i++) {
            Map<String, BigDecimal> idx = new LinkedHashMap<>();
            BalanceSheetReportDto comp = compMap.get(i);
            if (comp != null) {
                indexStatementLines("LIAB", comp.liabilityLines(), idx);
                indexStatementLines("ASSET", comp.assetLines(), idx);
                if (comp.profitAndLossBalance() != null) {
                    idx.put("BS:PNL", comp.profitAndLossBalance().abs());
                }
                if (comp.unadjustedForexCredit() != null) {
                    idx.put("BS:FOREX:CR", comp.unadjustedForexCredit());
                }
                if (comp.unadjustedForexDebit() != null) {
                    idx.put("BS:FOREX:DR", comp.unadjustedForexDebit());
                }
            }
            compLookup.add(idx);
        }

        String effFormat = requestedFormat != null && !requestedFormat.isBlank()
            ? requestedFormat.toUpperCase(Locale.ROOT)
            : (bs.format() != null ? bs.format().toUpperCase(Locale.ROOT) : "HORIZONTAL");
        String dateStr = String.valueOf(bs.asOfDate());

        List<FlatStatementNode> leftNodes = new ArrayList<>();
        flattenStatementLines("LIAB", bs.liabilityLines(), 0, null, detailedMode, exploded, leftNodes);
        if (bs.unadjustedForexCredit() != null && bs.unadjustedForexCredit().signum() > 0
            && !containsName(leftNodes, "Unadjusted Forex")) {
            leftNodes.add(new FlatStatementNode(
                "BS:FOREX:CR", null, 0, "Unadjusted Forex Gain/Loss", "FOREX-CR",
                bs.unadjustedForexCredit(), null, null, null, false, false, null
            ));
        }
        if (bs.profitAndLossBalance() != null && bs.profitAndLossBalance().signum() > 0
            && !containsName(leftNodes, "Profit & Loss")) {
            leftNodes.add(new FlatStatementNode(
                "BS:PNL", null, 0, "Profit & Loss A/c", "PNL",
                bs.profitAndLossBalance(), null, null, "REPORT:PROFIT_AND_LOSS", false, false, null
            ));
        }
        if (bs.openingBalanceDifference() != null && bs.openingBalanceDifference().signum() > 0
            && !containsName(leftNodes, "Difference in Opening")) {
            leftNodes.add(new FlatStatementNode(
                "BS:OPEN_DIFF:CR", null, 0, "Difference in Opening Balances", "OPEN-DIFF",
                bs.openingBalanceDifference(), null, null, null, false, false, null
            ));
        }

        List<FlatStatementNode> rightNodes = new ArrayList<>();
        flattenStatementLines("ASSET", bs.assetLines(), 0, null, detailedMode, exploded, rightNodes);
        if (bs.closingStockValue() != null && bs.closingStockValue().signum() > 0
            && !containsName(rightNodes, "Closing Stock") && !containsName(rightNodes, "Stock-in-Hand")) {
            rightNodes.add(new FlatStatementNode(
                "BS:CLOSING_STOCK", null, 0, "Closing Stock (Stock-in-Hand)", "STOCK",
                bs.closingStockValue(), null, null, "REPORT:STOCK_SUMMARY", false, false, null
            ));
        }
        if (bs.unadjustedForexDebit() != null && bs.unadjustedForexDebit().signum() > 0
            && !containsName(rightNodes, "Unadjusted Forex")) {
            rightNodes.add(new FlatStatementNode(
                "BS:FOREX:DR", null, 0, "Unadjusted Forex Gain/Loss", "FOREX-DR",
                bs.unadjustedForexDebit(), null, null, null, false, false, null
            ));
        }
        if (bs.profitAndLossBalance() != null && bs.profitAndLossBalance().signum() < 0
            && !containsName(rightNodes, "Profit & Loss")) {
            rightNodes.add(new FlatStatementNode(
                "BS:PNL", null, 0, "Profit & Loss A/c (Net Loss)", "PNL",
                bs.profitAndLossBalance().abs(), null, null, "REPORT:PROFIT_AND_LOSS", false, false, null
            ));
        }
        if (bs.openingBalanceDifference() != null && bs.openingBalanceDifference().signum() < 0
            && !containsName(rightNodes, "Difference in Opening")) {
            rightNodes.add(new FlatStatementNode(
                "BS:OPEN_DIFF:DR", null, 0, "Difference in Opening Balances", "OPEN-DIFF",
                bs.openingBalanceDifference().abs(), null, null, null, false, false, null
            ));
        }

        if ("VERTICAL".equals(effFormat)) {
            rows.add(sectionHeaderRow("BS:SEC:LIAB", "SOURCES OF FUNDS (LIABILITIES)", headers.size()));
            for (FlatStatementNode n : leftNodes) {
                rows.add(buildVerticalBalanceSheetRow(n, true, dateStr, comps.size(), compLookup, bs.asOfDate()));
            }
            rows.add(sectionHeaderRow("BS:SEC:ASSET", "APPLICATION OF FUNDS (ASSETS)", headers.size()));
            for (FlatStatementNode n : rightNodes) {
                rows.add(buildVerticalBalanceSheetRow(n, false, dateStr, comps.size(), compLookup, bs.asOfDate()));
            }
        } else {
            // Horizontal T-Format: pair Left (Liabilities) & Right (Assets) side-by-side
            int maxRows = Math.max(leftNodes.size(), rightNodes.size());
            for (int i = 0; i < maxRows; i++) {
                FlatStatementNode left = i < leftNodes.size() ? leftNodes.get(i) : null;
                FlatStatementNode right = i < rightNodes.size() ? rightNodes.get(i) : null;
                String leftText = left != null ? formatFlatLabel(left) : "";
                String rightText = right != null ? formatFlatLabel(right) : "";
                BigDecimal leftAmt = left != null ? safe(left.amount()) : BigDecimal.ZERO;
                BigDecimal rightAmt = right != null ? safe(right.amount()) : BigDecimal.ZERO;
                BigDecimal netAmt = rightAmt.subtract(leftAmt);

                String primaryKey = left != null ? left.rowKey() : right.rowKey();
                List<BigDecimal> compVals = new ArrayList<>();
                for (int c = 0; c < comps.size(); c++) {
                    BigDecimal lv = left != null ? compLookup.get(c).getOrDefault(left.rowKey(), BigDecimal.ZERO) : BigDecimal.ZERO;
                    BigDecimal rv = right != null ? compLookup.get(c).getOrDefault(right.rowKey(), BigDecimal.ZERO) : BigDecimal.ZERO;
                    compVals.add(left != null ? lv : rv);
                }

                List<Object> cells = new ArrayList<>();
                cells.add(leftText);
                cells.add(rightText);
                cells.add(dateStr);
                cells.add(left != null ? fmt(leftAmt) : "");
                cells.add(right != null ? fmt(rightAmt) : "");
                cells.add(fmt(netAmt));
                for (BigDecimal cv : compVals) {
                    cells.add(fmt(cv));
                }

                UUID primaryGroupId = left != null && left.groupId() != null
                    ? left.groupId()
                    : (right != null ? right.groupId() : null);
                UUID primaryLedgerId = left != null && left.ledgerId() != null
                    ? left.ledgerId()
                    : (right != null ? right.ledgerId() : null);
                String targetRoute = left != null && left.targetRoute() != null
                    ? left.targetRoute()
                    : (right != null ? right.targetRoute() : null);
                boolean expandable = (left != null && left.expandable()) || (right != null && right.expandable());
                int depth = left != null ? left.depth() : (right != null ? right.depth() : 0);
                String parentKey = left != null ? left.parentKey() : (right != null ? right.parentKey() : null);

                rows.add(new FinancialRow(
                    primaryKey,
                    primaryLedgerId != null ? RowKind.LEDGER : RowKind.GROUP,
                    depth,
                    parentKey,
                    cells.toArray(),
                    primaryGroupId,
                    primaryLedgerId,
                    null,
                    null,
                    null,
                    null,
                    right != null ? right.groupId() : null,
                    right != null ? right.ledgerId() : null,
                    targetRoute,
                    primaryLedgerId != null ? "LEDGER" : "GROUP",
                    right != null ? right.rowKey() : null,
                    null,
                    bs.asOfDate(),
                    expandable,
                    leftAmt,
                    rightAmt,
                    netAmt,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    compVals
                ));
            }
        }

        String scaleTag = !"UNITS".equalsIgnoreCase(bs.roundingScale()) ? " | Scale: " + bs.roundingScale() : "";
        String summary = "Balance Sheet (" + effFormat + ") as of " + bs.asOfDate() + scaleTag
            + " | Liabilities: \u20B9 " + fmt(bs.totalLiabilities())
            + " | Assets: \u20B9 " + fmt(bs.totalAssets())
            + (bs.isBalanced() ? " | Balanced" : " | Diff: \u20B9 " + fmt(bs.differenceAmount()));
        return new FinancialTable(headers.toArray(new String[0]), rows, summary, !rows.isEmpty(), "BALANCE_SHEET");
    }

    private static FinancialRow buildVerticalBalanceSheetRow(
        FlatStatementNode node,
        boolean isLiability,
        String dateStr,
        int compCount,
        List<Map<String, BigDecimal>> compLookup,
        LocalDate asOfDate
    ) {
        BigDecimal amt = safe(node.amount());
        List<BigDecimal> compVals = new ArrayList<>();
        for (int c = 0; c < compCount; c++) {
            compVals.add(compLookup.get(c).getOrDefault(node.rowKey(), BigDecimal.ZERO));
        }
        List<Object> cells = new ArrayList<>();
        cells.add(formatFlatLabel(node));
        cells.add(node.code() != null ? node.code() : (isLiability ? "LIABILITY" : "ASSET"));
        cells.add(dateStr);
        cells.add(isLiability ? fmt(amt) : "0.00");
        cells.add(isLiability ? "0.00" : fmt(amt));
        cells.add(fmt(amt));
        for (BigDecimal cv : compVals) {
            cells.add(fmt(cv));
        }
        return new FinancialRow(
            node.rowKey(),
            node.ledgerId() != null ? RowKind.LEDGER : RowKind.GROUP,
            node.depth(),
            node.parentKey(),
            cells.toArray(),
            node.groupId(),
            node.ledgerId(),
            null, null, null, null, null, null,
            node.targetRoute(),
            node.ledgerId() != null ? "LEDGER" : "GROUP",
            node.code(),
            null, asOfDate,
            node.expandable(),
            isLiability ? amt : BigDecimal.ZERO,
            isLiability ? BigDecimal.ZERO : amt,
            amt,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            compVals
        );
    }

    // =========================================================================
    // 3. Trading & Profit & Loss A/c (Horizontal + Ctrl+H Vertical + F7 %)
    // =========================================================================

    public static FinancialTable renderProfitAndLoss(
        ProfitAndLossReportDto pnl,
        boolean detailedMode,
        String requestedFormat,
        boolean showPercentages,
        Set<String> explodedRowKeys,
        List<ComparativeColumnDialog.ColumnSpec> comparativeCols,
        Map<Integer, ProfitAndLossReportDto> comparativeData
    ) {
        List<ComparativeColumnDialog.ColumnSpec> comps = comparativeCols == null ? List.of() : comparativeCols;
        Map<Integer, ProfitAndLossReportDto> compMap = comparativeData == null ? Map.of() : comparativeData;
        Set<String> exploded = explodedRowKeys == null ? Set.of() : explodedRowKeys;

        List<String> headers = new ArrayList<>(List.of(
            "Trading / P&L Particulars",
            "Schedule / Group",
            "Period",
            "Expenses / Dr (\u20B9)",
            "Income / Cr (\u20B9)",
            "Gross / Net Profit (\u20B9)"
        ));
        if (showPercentages) {
            headers.add("% of Sales");
        }
        for (ComparativeColumnDialog.ColumnSpec c : comps) {
            headers.add(c.label() + " (\u20B9)");
        }

        List<FinancialRow> rows = new ArrayList<>();
        if (pnl == null) {
            return new FinancialTable(headers.toArray(new String[0]), rows, "No matching records", false, "PNL");
        }

        boolean hasLines = !pnl.tradingDebitLines().isEmpty()
            || !pnl.tradingCreditLines().isEmpty()
            || !pnl.pnlDebitLines().isEmpty()
            || !pnl.pnlCreditLines().isEmpty();

        String periodText = pnl.fromDate() + " .. " + pnl.toDate();
        if (!hasLines && !showPercentages && comps.isEmpty()) {
            // Preserve legacy 3-row fallback for minimal stub DTOs without structured lines
            rows.add(simplePnlStubRow("PNL:SALES", "Sales Accounts", "PNL-SALES", periodText, BigDecimal.ZERO, safe(pnl.salesTotal())));
            rows.add(simplePnlStubRow("PNL:PURCH", "Purchase Accounts", "PNL-PURCH", periodText, safe(pnl.purchaseTotal()), BigDecimal.ZERO));
            rows.add(simplePnlStubRow("PNL:NET", "Net Profit", "PNL-NET", periodText, BigDecimal.ZERO, safe(pnl.netProfit())));
            String summary = "Period: " + periodText + " | Net Profit: \u20B9 " + fmt(pnl.netProfit());
            return new FinancialTable(headers.toArray(new String[0]), rows, summary, false, "NONE");
        }

        List<Map<String, BigDecimal>> compLookup = new ArrayList<>();
        for (int i = 0; i < comps.size(); i++) {
            Map<String, BigDecimal> idx = new LinkedHashMap<>();
            ProfitAndLossReportDto comp = compMap.get(i);
            if (comp != null) {
                indexStatementLines("TRD-DR", comp.tradingDebitLines(), idx);
                indexStatementLines("TRD-CR", comp.tradingCreditLines(), idx);
                indexStatementLines("PNL-DR", comp.pnlDebitLines(), idx);
                indexStatementLines("PNL-CR", comp.pnlCreditLines(), idx);
                idx.put("PNL:GP_CO", safe(comp.grossProfit()));
                idx.put("PNL:GL_CO", safe(comp.grossLoss()));
                idx.put("PNL:NP", safe(comp.netProfit()));
                idx.put("PNL:NL", safe(comp.netLoss()));
            }
            compLookup.add(idx);
        }

        String effFormat = requestedFormat != null && !requestedFormat.isBlank()
            ? requestedFormat.toUpperCase(Locale.ROOT)
            : (pnl.format() != null ? pnl.format().toUpperCase(Locale.ROOT) : "HORIZONTAL");
        BigDecimal salesDenominator = safe(pnl.salesTotal());

        List<FlatStatementNode> trdDr = new ArrayList<>();
        flattenStatementLines("TRD-DR", pnl.tradingDebitLines(), 0, null, detailedMode, exploded, trdDr);
        if (safe(pnl.grossProfit()).signum() > 0 && !containsName(trdDr, "Gross Profit")) {
            trdDr.add(new FlatStatementNode(
                "PNL:GP_CO", null, 0, "Gross Profit c/o", "GP-CO",
                safe(pnl.grossProfit()), null, null, null, false, false, pct(pnl.grossProfit(), salesDenominator)
            ));
        }

        List<FlatStatementNode> trdCr = new ArrayList<>();
        flattenStatementLines("TRD-CR", pnl.tradingCreditLines(), 0, null, detailedMode, exploded, trdCr);
        if (safe(pnl.grossLoss()).signum() > 0 && !containsName(trdCr, "Gross Loss")) {
            trdCr.add(new FlatStatementNode(
                "PNL:GL_CO", null, 0, "Gross Loss c/o", "GL-CO",
                safe(pnl.grossLoss()), null, null, null, false, false, pct(pnl.grossLoss(), salesDenominator)
            ));
        }

        List<FlatStatementNode> pnlDr = new ArrayList<>();
        if (safe(pnl.grossLoss()).signum() > 0) {
            pnlDr.add(new FlatStatementNode(
                "PNL:GL_BF", null, 0, "Gross Loss b/f", "GL-BF",
                safe(pnl.grossLoss()), null, null, null, false, false, pct(pnl.grossLoss(), salesDenominator)
            ));
        }
        flattenStatementLines("PNL-DR", pnl.pnlDebitLines(), 0, null, detailedMode, exploded, pnlDr);
        if (safe(pnl.netProfit()).signum() > 0 && !containsName(pnlDr, "Nett Profit") && !containsName(pnlDr, "Net Profit")) {
            pnlDr.add(new FlatStatementNode(
                "PNL:NP", null, 0, "Nett Profit", "NET-PROFIT",
                safe(pnl.netProfit()), null, null, null, false, false, pct(pnl.netProfit(), salesDenominator)
            ));
        }

        List<FlatStatementNode> pnlCr = new ArrayList<>();
        if (safe(pnl.grossProfit()).signum() > 0) {
            pnlCr.add(new FlatStatementNode(
                "PNL:GP_BF", null, 0, "Gross Profit b/f", "GP-BF",
                safe(pnl.grossProfit()), null, null, null, false, false, pct(pnl.grossProfit(), salesDenominator)
            ));
        }
        flattenStatementLines("PNL-CR", pnl.pnlCreditLines(), 0, null, detailedMode, exploded, pnlCr);
        if (safe(pnl.netLoss()).signum() > 0 && !containsName(pnlCr, "Nett Loss") && !containsName(pnlCr, "Net Loss")) {
            pnlCr.add(new FlatStatementNode(
                "PNL:NL", null, 0, "Nett Loss", "NET-LOSS",
                safe(pnl.netLoss()), null, null, null, false, false, pct(pnl.netLoss(), salesDenominator)
            ));
        }

        if ("VERTICAL".equals(effFormat)) {
            rows.add(sectionHeaderRow("PNL:SEC:TRD_INC", "TRADING ACCOUNT — INCOME (SALES & CLOSING STOCK)", headers.size()));
            for (FlatStatementNode n : trdCr) {
                rows.add(buildVerticalPnlRow(n, false, periodText, showPercentages, salesDenominator, comps.size(), compLookup, pnl.fromDate(), pnl.toDate()));
            }
            rows.add(sectionHeaderRow("PNL:SEC:TRD_EXP", "TRADING ACCOUNT — COST OF GOODS & DIRECT EXPENSES", headers.size()));
            for (FlatStatementNode n : trdDr) {
                rows.add(buildVerticalPnlRow(n, true, periodText, showPercentages, salesDenominator, comps.size(), compLookup, pnl.fromDate(), pnl.toDate()));
            }
            rows.add(sectionHeaderRow("PNL:SEC:PNL_INC", "PROFIT & LOSS — INDIRECT INCOMES", headers.size()));
            for (FlatStatementNode n : pnlCr) {
                rows.add(buildVerticalPnlRow(n, false, periodText, showPercentages, salesDenominator, comps.size(), compLookup, pnl.fromDate(), pnl.toDate()));
            }
            rows.add(sectionHeaderRow("PNL:SEC:PNL_EXP", "PROFIT & LOSS — INDIRECT EXPENSES & NET PROFIT", headers.size()));
            for (FlatStatementNode n : pnlDr) {
                rows.add(buildVerticalPnlRow(n, true, periodText, showPercentages, salesDenominator, comps.size(), compLookup, pnl.fromDate(), pnl.toDate()));
            }
        } else {
            // Horizontal T-Format: Section 1 Trading Account, Section 2 P&L Account
            rows.add(sectionHeaderRow("PNL:SEC:TRADING", "TRADING ACCOUNT (Debit / Expenses  |  Credit / Income)", headers.size()));
            appendPairedPnlRows(trdDr, trdCr, periodText, showPercentages, salesDenominator, comps.size(), compLookup, pnl.fromDate(), pnl.toDate(), rows);
            rows.add(sectionHeaderRow("PNL:SEC:PNL", "PROFIT & LOSS ACCOUNT (Debit / Expenses  |  Credit / Income)", headers.size()));
            appendPairedPnlRows(pnlDr, pnlCr, periodText, showPercentages, salesDenominator, comps.size(), compLookup, pnl.fromDate(), pnl.toDate(), rows);
        }

        String scaleTag = !"UNITS".equalsIgnoreCase(pnl.roundingScale()) ? " | Scale: " + pnl.roundingScale() : "";
        String gpPctText = salesDenominator.signum() > 0 ? " (" + fmt(pct(pnl.grossProfit(), salesDenominator)) + "%)" : "";
        String npPctText = salesDenominator.signum() > 0 ? " (" + fmt(pct(pnl.netProfit(), salesDenominator)) + "%)" : "";
        String summary = "Profit & Loss (" + effFormat + ", " + periodText + ")" + scaleTag
            + " | Gross Profit: \u20B9 " + fmt(pnl.grossProfit()) + gpPctText
            + " | Net Profit: \u20B9 " + fmt(pnl.netProfit()) + npPctText;
        return new FinancialTable(headers.toArray(new String[0]), rows, summary, !rows.isEmpty(), "PNL");
    }

    private static void appendPairedPnlRows(
        List<FlatStatementNode> drNodes,
        List<FlatStatementNode> crNodes,
        String periodText,
        boolean showPercentages,
        BigDecimal salesDenominator,
        int compCount,
        List<Map<String, BigDecimal>> compLookup,
        LocalDate from,
        LocalDate to,
        List<FinancialRow> out
    ) {
        int maxRows = Math.max(drNodes.size(), crNodes.size());
        for (int i = 0; i < maxRows; i++) {
            FlatStatementNode dr = i < drNodes.size() ? drNodes.get(i) : null;
            FlatStatementNode cr = i < crNodes.size() ? crNodes.get(i) : null;
            BigDecimal drAmt = dr != null ? safe(dr.amount()) : BigDecimal.ZERO;
            BigDecimal crAmt = cr != null ? safe(cr.amount()) : BigDecimal.ZERO;
            BigDecimal netAmt = crAmt.subtract(drAmt);
            String key = dr != null ? dr.rowKey() : cr.rowKey();

            List<BigDecimal> compVals = new ArrayList<>();
            for (int c = 0; c < compCount; c++) {
                BigDecimal dv = dr != null ? compLookup.get(c).getOrDefault(dr.rowKey(), BigDecimal.ZERO) : BigDecimal.ZERO;
                BigDecimal cv = cr != null ? compLookup.get(c).getOrDefault(cr.rowKey(), BigDecimal.ZERO) : BigDecimal.ZERO;
                compVals.add(cr != null ? cv : dv);
            }

            List<Object> cells = new ArrayList<>();
            cells.add(dr != null ? formatFlatLabel(dr) : "");
            cells.add(cr != null ? formatFlatLabel(cr) : "");
            cells.add(periodText);
            cells.add(dr != null ? fmt(drAmt) : "");
            cells.add(cr != null ? fmt(crAmt) : "");
            cells.add(fmt(netAmt));
            if (showPercentages) {
                BigDecimal linePct = cr != null
                    ? (cr.pctOfSales() != null ? cr.pctOfSales() : pct(crAmt, salesDenominator))
                    : (dr != null && dr.pctOfSales() != null ? dr.pctOfSales() : pct(drAmt, salesDenominator));
                cells.add(fmt(linePct) + "%");
            }
            for (BigDecimal cv : compVals) {
                cells.add(fmt(cv));
            }

            UUID grpId = dr != null && dr.groupId() != null ? dr.groupId() : (cr != null ? cr.groupId() : null);
            UUID ledId = dr != null && dr.ledgerId() != null ? dr.ledgerId() : (cr != null ? cr.ledgerId() : null);
            String targetRoute = dr != null && dr.targetRoute() != null
                ? dr.targetRoute()
                : (cr != null ? cr.targetRoute() : null);
            boolean expandable = (dr != null && dr.expandable()) || (cr != null && cr.expandable());
            int depth = dr != null ? dr.depth() : (cr != null ? cr.depth() : 0);
            String parentKey = dr != null ? dr.parentKey() : (cr != null ? cr.parentKey() : null);

            out.add(new FinancialRow(
                key,
                ledId != null ? RowKind.LEDGER : RowKind.GROUP,
                depth,
                parentKey,
                cells.toArray(),
                grpId,
                ledId,
                null, null, null, null,
                cr != null ? cr.groupId() : null,
                cr != null ? cr.ledgerId() : null,
                targetRoute,
                ledId != null ? "LEDGER" : "GROUP",
                cr != null ? cr.rowKey() : null,
                from, to,
                expandable,
                drAmt, crAmt, netAmt, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                compVals
            ));
        }
    }

    private static FinancialRow buildVerticalPnlRow(
        FlatStatementNode node,
        boolean isDebit,
        String periodText,
        boolean showPercentages,
        BigDecimal salesDenominator,
        int compCount,
        List<Map<String, BigDecimal>> compLookup,
        LocalDate from,
        LocalDate to
    ) {
        BigDecimal amt = safe(node.amount());
        List<BigDecimal> compVals = new ArrayList<>();
        for (int c = 0; c < compCount; c++) {
            compVals.add(compLookup.get(c).getOrDefault(node.rowKey(), BigDecimal.ZERO));
        }
        List<Object> cells = new ArrayList<>();
        cells.add(formatFlatLabel(node));
        cells.add(node.code() != null ? node.code() : (isDebit ? "EXPENSE" : "INCOME"));
        cells.add(periodText);
        cells.add(isDebit ? fmt(amt) : "0.00");
        cells.add(isDebit ? "0.00" : fmt(amt));
        cells.add(fmt(isDebit ? amt.negate() : amt));
        if (showPercentages) {
            BigDecimal linePct = node.pctOfSales() != null ? node.pctOfSales() : pct(amt, salesDenominator);
            cells.add(fmt(linePct) + "%");
        }
        for (BigDecimal cv : compVals) {
            cells.add(fmt(cv));
        }
        return new FinancialRow(
            node.rowKey(),
            node.ledgerId() != null ? RowKind.LEDGER : RowKind.GROUP,
            node.depth(),
            node.parentKey(),
            cells.toArray(),
            node.groupId(),
            node.ledgerId(),
            null, null, null, null, null, null,
            node.targetRoute(),
            node.ledgerId() != null ? "LEDGER" : "GROUP",
            node.code(),
            from, to,
            node.expandable(),
            isDebit ? amt : BigDecimal.ZERO,
            isDebit ? BigDecimal.ZERO : amt,
            isDebit ? amt.negate() : amt,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            compVals
        );
    }

    private static FinancialRow simplePnlStubRow(
        String key,
        String label,
        String code,
        String periodText,
        BigDecimal dr,
        BigDecimal cr
    ) {
        BigDecimal net = cr.signum() > 0 ? cr : dr;
        return new FinancialRow(
            key, RowKind.DATA, 0, null,
            new Object[]{label, code, periodText, fmt(dr), fmt(cr), fmt(net)},
            null, null, null, null, null, null, null, null, null, "PNL", code, null, null, false,
            dr, cr, net, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
        );
    }

    // =========================================================================
    // 4. MCA Schedule III (Part I BS + Part II P&L + Part III Notes + Unmapped)
    // =========================================================================

    public static FinancialTable renderScheduleIii(
        FinancialReportDtos.ScheduleIiiReportDto report,
        String sectionMode,
        boolean detailedMode,
        Set<String> explodedRowKeys
    ) {
        String[] headers = new String[]{
            "MCA Schedule III Line Item",
            "Note No.",
            "As Of Date",
            "Current Period (\u20B9)",
            "Previous Period (\u20B9)",
            "Variance (\u20B9)"
        };
        List<FinancialRow> rows = new ArrayList<>();
        if (report == null) {
            return new FinancialTable(headers, rows, "No matching records", false, "NONE");
        }

        Set<String> exploded = explodedRowKeys == null ? Set.of() : explodedRowKeys;
        String effSection = sectionMode == null || sectionMode.isBlank() ? "ALL" : sectionMode.toUpperCase(Locale.ROOT);
        String asOf = String.valueOf(report.asOfDate());

        Map<String, FinancialReportDtos.ScheduleIiiNoteDto> noteByNo = new LinkedHashMap<>();
        for (FinancialReportDtos.ScheduleIiiNoteDto note : report.notes()) {
            if (note.noteNo() != null) {
                noteByNo.put(note.noteNo(), note);
            }
        }

        if ("ALL".equals(effSection) || "BALANCE_SHEET".equals(effSection)) {
            rows.add(sectionHeaderRow("SCH3:SEC:BS", "PART I — BALANCE SHEET (" + nonNull(report.entityFormat()) + ")", headers.length));
            for (FinancialReportDtos.ScheduleIiiLineDto line : report.balanceSheetLines()) {
                appendScheduleIiiLine(line, "BS", asOf, noteByNo, detailedMode, exploded, rows);
            }
        }
        if ("ALL".equals(effSection) || "PNL".equals(effSection)) {
            rows.add(sectionHeaderRow("SCH3:SEC:PNL", "PART II — STATEMENT OF PROFIT AND LOSS", headers.length));
            for (FinancialReportDtos.ScheduleIiiLineDto line : report.statementOfPnlLines()) {
                appendScheduleIiiLine(line, "PNL", asOf, noteByNo, detailedMode, exploded, rows);
            }
        }
        if ("ALL".equals(effSection) || "NOTES".equals(effSection)) {
            rows.add(sectionHeaderRow("SCH3:SEC:NOTES", "PART III — NOTES TO ACCOUNTS", headers.length));
            for (FinancialReportDtos.ScheduleIiiNoteDto note : report.notes()) {
                BigDecimal cur = safe(note.currentTotal() != null ? note.currentTotal() : note.totalAmount());
                BigDecimal prev = safe(note.comparativeTotal());
                BigDecimal var = cur.subtract(prev);
                String noteKey = "SCH3:NOTE:" + nonNull(note.noteNo());
                boolean hasItems = !note.items().isEmpty();
                boolean expanded = hasItems && (detailedMode || "NOTES".equals(effSection) || exploded.contains(noteKey));
                String marker = hasItems ? (expanded ? "[-] " : "[+] ") : "";
                rows.add(new FinancialRow(
                    noteKey, RowKind.NOTE, 0, null,
                    new Object[]{marker + "Note " + nonNull(note.noteNo()) + " — " + nonNull(note.title()), nonNull(note.noteNo()), asOf, fmt(cur), fmt(prev), fmt(var)},
                    null, null, null, null, null, null, null, null, null, "NOTE", note.noteNo(),
                    null, report.asOfDate(), hasItems, cur, prev, var, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                ));
                if (expanded) {
                    for (FinancialReportDtos.ScheduleIiiNoteItemDto item : note.items()) {
                        BigDecimal iCur = safe(item.currentAmount());
                        BigDecimal iPrev = safe(item.comparativeAmount());
                        rows.add(new FinancialRow(
                            noteKey + ":ITEM:" + nonNull(item.id()) + ":" + nonNull(item.name()),
                            "GROUP".equalsIgnoreCase(item.entityType()) ? RowKind.GROUP : RowKind.LEDGER,
                            1, noteKey,
                            new Object[]{"    " + nonNull(item.name()), nonNull(item.entityType()), asOf, fmt(iCur), fmt(iPrev), fmt(iCur.subtract(iPrev))},
                            item.groupId(), item.ledgerId(), null, null, null, null, null, null,
                            item.ledgerId() != null ? "BOOK:LEDGER_VOUCHERS" : "BOOK:GROUP_SUMMARY",
                            nonNull(item.entityType()), note.noteNo(), null, report.asOfDate(), false,
                            iCur, iPrev, iCur.subtract(iPrev), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                        ));
                    }
                }
            }
        }
        if (!report.unmappedLedgers().isEmpty()) {
            rows.add(sectionHeaderRow(
                "SCH3:SEC:UNMAPPED",
                "WARNING: " + report.unmappedLedgers().size() + " UNMAPPED LEDGER(S) USING FALLBACK SCHEDULE III LINE",
                headers.length
            ));
            for (FinancialReportDtos.ScheduleIiiUnmappedLedgerDto ul : report.unmappedLedgers()) {
                BigDecimal amt = safe(ul.closingAmount());
                rows.add(new FinancialRow(
                    "SCH3:UNMAPPED:" + ul.ledgerId(), RowKind.LEDGER, 0, null,
                    new Object[]{
                        "[UNMAPPED] " + nonNull(ul.ledgerName()) + " (" + nonNull(ul.groupName()) + ")",
                        "Fallback: " + nonNull(ul.fallbackLineCode()),
                        nonNull(ul.closingSide()),
                        fmt(amt),
                        "0.00",
                        fmt(amt)
                    },
                    ul.groupId(), ul.ledgerId(), null, null, null, null, null, null,
                    "BOOK:LEDGER_VOUCHERS", "LEDGER", ul.fallbackLineCode(), null, report.asOfDate(), false,
                    amt, BigDecimal.ZERO, amt, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                ));
            }
        }

        String unmappedBanner = report.unmappedLedgers().isEmpty()
            ? ""
            : " | \u26A0 Unmapped Ledgers: " + report.unmappedLedgers().size();
        String summary = "Schedule III (" + nonNull(report.entityFormat()) + " | " + effSection + " | Scale: " + nonNull(report.roundingScale()) + ")"
            + " | Eq & Liab: \u20B9 " + fmt(report.totalEquityAndLiabilities())
            + " | Assets: \u20B9 " + fmt(report.totalAssets())
            + " | Net Profit: \u20B9 " + fmt(report.netProfitForPeriod())
            + unmappedBanner
            + " | [Alt+E Excel]";
        return new FinancialTable(headers, rows, summary, false, "NONE");
    }

    private static void appendScheduleIiiLine(
        FinancialReportDtos.ScheduleIiiLineDto line,
        String prefix,
        String asOf,
        Map<String, FinancialReportDtos.ScheduleIiiNoteDto> noteByNo,
        boolean detailedMode,
        Set<String> exploded,
        List<FinancialRow> out
    ) {
        String label = line.particulars() != null && !line.particulars().isBlank() ? line.particulars() : nonNull(line.label());
        String indent = "  ".repeat(Math.max(0, line.indentLevel()));
        BigDecimal cur = safe(line.currentAmount());
        BigDecimal prev = safe(line.comparativeAmount());
        BigDecimal var = cur.subtract(prev);
        String key = "SCH3:" + prefix + ":" + nonNull(line.lineCode()) + ":" + label;
        FinancialReportDtos.ScheduleIiiNoteDto linkedNote = line.noteNo() != null ? noteByNo.get(line.noteNo()) : null;
        boolean expandable = linkedNote != null && !linkedNote.items().isEmpty();
        boolean expanded = expandable && (detailedMode || exploded.contains(key));
        String marker = expandable ? (expanded ? "[-] " : "[+] ") : "";
        out.add(new FinancialRow(
            key, line.isSubtotal() ? RowKind.SUBTOTAL : RowKind.DATA, line.indentLevel(), null,
            new Object[]{indent + marker + label, nonNull(line.noteNo()), asOf, fmt(cur), fmt(prev), fmt(var)},
            null, null, null, null, null, null, null, null, null, "SCHEDULE_III_LINE", line.noteNo(),
            null, null, expandable, cur, prev, var, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
        ));
        if (expanded) {
            for (FinancialReportDtos.ScheduleIiiNoteItemDto item : linkedNote.items()) {
                BigDecimal iCur = safe(item.currentAmount());
                BigDecimal iPrev = safe(item.comparativeAmount());
                out.add(new FinancialRow(
                    key + ":ITEM:" + nonNull(item.id()) + ":" + nonNull(item.name()),
                    "GROUP".equalsIgnoreCase(item.entityType()) ? RowKind.GROUP : RowKind.LEDGER,
                    line.indentLevel() + 1, key,
                    new Object[]{indent + "    " + nonNull(item.name()), "Note " + line.noteNo(), asOf, fmt(iCur), fmt(iPrev), fmt(iCur.subtract(iPrev))},
                    item.groupId(), item.ledgerId(), null, null, null, null, null, null,
                    item.ledgerId() != null ? "BOOK:LEDGER_VOUCHERS" : "BOOK:GROUP_SUMMARY",
                    nonNull(item.entityType()), line.noteNo(), null, null, false,
                    iCur, iPrev, iCur.subtract(iPrev), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                ));
            }
        }
    }

    // =========================================================================
    // 5. Cash Flow Statement (Activities + F6 Monthly Summary)
    // =========================================================================

    public static FinancialTable renderCashFlow(
        FinancialReportDtos.CashFlowReportDto report,
        boolean monthlyMode
    ) {
        String[] headers = new String[]{
            "Cash Flow Activity / Month",
            "Activity Code",
            "Period",
            "Cash Inflow (\u20B9)",
            "Cash Outflow (\u20B9)",
            "Net Cash Flow (\u20B9)"
        };
        List<FinancialRow> rows = new ArrayList<>();
        if (report == null) {
            return new FinancialTable(headers, rows, "No matching records", false, "CASH_FLOW");
        }
        String periodText = report.fromDate() + " .. " + report.toDate();

        if (monthlyMode && !report.monthlySummary().isEmpty()) {
            for (FinancialReportDtos.CashFlowMonthRowDto m : report.monthlySummary()) {
                String mPeriod = m.fromDate() + " .. " + m.toDate();
                rows.add(new FinancialRow(
                    "CF:MONTH:" + nonNull(m.monthLabel()), RowKind.MONTH, 0, null,
                    new Object[]{nonNull(m.monthLabel()), "MONTHLY", mPeriod, fmt(m.inflow()), fmt(m.outflow()), fmt(m.netFlow())},
                    null, null, null, null, null, null, null, null,
                    "BOOK:CASH_BANK_SUMMARY", "MONTH", m.monthLabel(), m.fromDate(), m.toDate(), false,
                    safe(m.inflow()), safe(m.outflow()), safe(m.netFlow()), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                ));
            }
        } else {
            rows.add(new FinancialRow(
                "CF:OPENING", RowKind.SUBTOTAL, 0, null,
                new Object[]{"Opening Cash & Cash Equivalents", "OPENING", periodText, "0.00", "0.00", fmt(report.openingCashAndBank())},
                null, null, null, null, null, null, null, null,
                "BOOK:CASH_BANK_SUMMARY", "GROUP", "OPENING", report.fromDate(), report.toDate(), false,
                BigDecimal.ZERO, BigDecimal.ZERO, safe(report.openingCashAndBank()), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
            appendCashFlowSection("OPERATING ACTIVITIES", "OPERATING", report.operatingLines(), periodText, report.fromDate(), report.toDate(), rows);
            appendCashFlowSection("INVESTING ACTIVITIES", "INVESTING", report.investingLines(), periodText, report.fromDate(), report.toDate(), rows);
            appendCashFlowSection("FINANCING ACTIVITIES", "FINANCING", report.financingLines(), periodText, report.fromDate(), report.toDate(), rows);
            if (report.operatingLines().isEmpty() && report.investingLines().isEmpty() && report.financingLines().isEmpty()
                && !report.activities().isEmpty()) {
                appendCashFlowSection("CASH FLOW ACTIVITIES", "ACTIVITY", report.activities(), periodText, report.fromDate(), report.toDate(), rows);
            }
            if (!report.monthlySummary().isEmpty()) {
                rows.add(sectionHeaderRow("CF:SEC:MONTHLY", "MONTHLY SUMMARY [F6 to focus monthly]", headers.length));
                for (FinancialReportDtos.CashFlowMonthRowDto m : report.monthlySummary()) {
                    rows.add(new FinancialRow(
                        "CF:M:" + nonNull(m.monthLabel()), RowKind.MONTH, 0, null,
                        new Object[]{nonNull(m.monthLabel()), "MONTH", m.fromDate() + " .. " + m.toDate(), fmt(m.inflow()), fmt(m.outflow()), fmt(m.netFlow())},
                        null, null, null, null, null, null, null, null,
                        "BOOK:CASH_BANK_SUMMARY", "MONTH", m.monthLabel(), m.fromDate(), m.toDate(), false,
                        safe(m.inflow()), safe(m.outflow()), safe(m.netFlow()), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                    ));
                }
            }
            rows.add(new FinancialRow(
                "CF:CLOSING", RowKind.SUBTOTAL, 0, null,
                new Object[]{"Closing Cash & Cash Equivalents", report.isReconciled() ? "RECONCILED" : "CHECK", periodText, "0.00", "0.00", fmt(report.closingCashAndBank())},
                null, null, null, null, null, null, null, null,
                "BOOK:CASH_BANK_SUMMARY", "GROUP", "CLOSING", report.fromDate(), report.toDate(), false,
                BigDecimal.ZERO, BigDecimal.ZERO, safe(report.closingCashAndBank()), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
        }

        String summary = "Cash Flow (" + periodText + ") | Opening: \u20B9 " + fmt(report.openingCashAndBank())
            + " | Net Movement: \u20B9 " + fmt(report.netCashMovement())
            + " | Closing: \u20B9 " + fmt(report.closingCashAndBank())
            + (report.isReconciled() ? " | Reconciled" : "");
        return new FinancialTable(headers, rows, summary, false, "CASH_FLOW");
    }

    private static void appendCashFlowSection(
        String title,
        String code,
        List<FinancialReportDtos.CashFlowActivityRowDto> lines,
        String periodText,
        LocalDate from,
        LocalDate to,
        List<FinancialRow> out
    ) {
        if (lines == null || lines.isEmpty()) {
            return;
        }
        out.add(sectionHeaderRow("CF:SEC:" + code, title, 6));
        for (int i = 0; i < lines.size(); i++) {
            FinancialReportDtos.CashFlowActivityRowDto row = lines.get(i);
            out.add(new FinancialRow(
                "CF:" + code + ":" + i + ":" + nonNull(row.particulars()), RowKind.GROUP, 0, null,
                new Object[]{nonNull(row.particulars()), nonNull(row.category()).isBlank() ? code : row.category(), periodText, fmt(row.inflow()), fmt(row.outflow()), fmt(row.netFlow())},
                row.groupId(), null, null, null, null, null, null, null,
                row.groupId() != null ? "BOOK:GROUP_SUMMARY" : "BOOK:CASH_BANK_SUMMARY",
                "GROUP", code, from, to, false,
                safe(row.inflow()), safe(row.outflow()), safe(row.netFlow()), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
        }
    }

    // =========================================================================
    // 6. Funds Flow Statement (Sources, Applications, Working Capital & Monthly)
    // =========================================================================

    public static FinancialTable renderFundsFlow(
        FinancialReportDtos.FundsFlowReportDto report,
        boolean monthlyMode
    ) {
        String[] headers = new String[]{
            "Funds Flow / Working Capital Head",
            "Section / Side",
            "Period",
            "Opening / Sources (\u20B9)",
            "Closing / Applications (\u20B9)",
            "Net Change / Impact (\u20B9)"
        };
        List<FinancialRow> rows = new ArrayList<>();
        if (report == null) {
            return new FinancialTable(headers, rows, "No matching records", false, "FUNDS_FLOW");
        }
        String periodText = report.fromDate() + " .. " + report.toDate();

        if (monthlyMode && !report.monthlySummary().isEmpty()) {
            for (FinancialReportDtos.FundsFlowMonthRowDto m : report.monthlySummary()) {
                rows.add(new FinancialRow(
                    "FF:MONTH:" + nonNull(m.monthLabel()), RowKind.MONTH, 0, null,
                    new Object[]{
                        nonNull(m.monthLabel()), "MONTHLY", m.fromDate() + " .. " + m.toDate(),
                        fmt(m.sourcesTotal()), fmt(m.applicationsTotal()), fmt(m.workingCapitalChange())
                    },
                    null, null, null, null, null, null, null, null,
                    null, "MONTH", m.monthLabel(), m.fromDate(), m.toDate(), false,
                    safe(m.sourcesTotal()), safe(m.applicationsTotal()), safe(m.workingCapitalChange()),
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                ));
            }
        } else {
            rows.add(sectionHeaderRow("FF:SEC:SOURCES", "SOURCES OF FUNDS", headers.length));
            for (FinancialReportDtos.FundsFlowLineDto src : report.sourcesOfFunds()) {
                rows.add(new FinancialRow(
                    "FF:SRC:" + nonNull(src.id()) + ":" + nonNull(src.particulars()), RowKind.GROUP, 0, null,
                    new Object[]{nonNull(src.particulars()), "SOURCE", periodText, fmt(src.amount()), "0.00", fmt(src.amount())},
                    src.groupId(), null, null, null, null, null, null, null,
                    src.groupId() != null ? "BOOK:GROUP_SUMMARY" : null, "GROUP", "SOURCE",
                    report.fromDate(), report.toDate(), false,
                    safe(src.amount()), BigDecimal.ZERO, safe(src.amount()), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                ));
            }
            rows.add(sectionHeaderRow("FF:SEC:APPS", "APPLICATION OF FUNDS", headers.length));
            for (FinancialReportDtos.FundsFlowLineDto app : report.applicationOfFunds()) {
                rows.add(new FinancialRow(
                    "FF:APP:" + nonNull(app.id()) + ":" + nonNull(app.particulars()), RowKind.GROUP, 0, null,
                    new Object[]{nonNull(app.particulars()), "APPLICATION", periodText, "0.00", fmt(app.amount()), fmt(safe(app.amount()).negate())},
                    app.groupId(), null, null, null, null, null, null, null,
                    app.groupId() != null ? "BOOK:GROUP_SUMMARY" : null, "GROUP", "APPLICATION",
                    report.fromDate(), report.toDate(), false,
                    BigDecimal.ZERO, safe(app.amount()), safe(app.amount()).negate(), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                ));
            }
            rows.add(sectionHeaderRow("FF:SEC:WC", "WORKING CAPITAL BREAK-UP (Current Assets - Current Liabilities)", headers.length));
            for (FinancialReportDtos.FundsFlowWorkingCapitalRowDto wc : report.workingCapitalLines()) {
                rows.add(new FinancialRow(
                    "FF:WC:" + nonNull(wc.particulars()), RowKind.GROUP, 0, null,
                    new Object[]{
                        nonNull(wc.particulars()), nonNull(wc.section()), periodText,
                        fmt(wc.openingAmount()), fmt(wc.closingAmount()), fmt(wc.workingCapitalImpact())
                    },
                    wc.groupId(), null, null, null, null, null, null, null,
                    wc.groupId() != null ? "BOOK:GROUP_SUMMARY" : null, "GROUP", wc.section(),
                    report.fromDate(), report.toDate(), false,
                    safe(wc.openingAmount()), safe(wc.closingAmount()), safe(wc.workingCapitalImpact()),
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                ));
            }
        }

        String summary = "Funds Flow (" + periodText + ") | Sources: \u20B9 " + fmt(report.totalSources())
            + " | Applications: \u20B9 " + fmt(report.totalApplications())
            + " | Working Capital Change: \u20B9 " + fmt(report.workingCapitalChange())
            + (report.isBalanced() ? " | Balanced" : " | Diff: \u20B9 " + fmt(report.differenceAmount()));
        return new FinancialTable(headers, rows, summary, false, "FUNDS_FLOW");
    }

    // =========================================================================
    // 7. Ratio Analysis (All Principal Groups & Ratios + Constituent Drill-Down)
    // =========================================================================

    public static FinancialTable renderRatioAnalysis(FinancialReportDtos.RatioAnalysisReportDto report) {
        String[] headers = new String[]{
            "Principal Group / Ratio Name",
            "Formula / Code",
            "Period",
            "Principal Value (\u20B9)",
            "Benchmark / Target",
            "Computed Ratio"
        };
        List<FinancialRow> rows = new ArrayList<>();
        if (report == null) {
            return new FinancialTable(headers, rows, "No matching records", false, "NONE");
        }
        String periodText = report.fromDate() + " .. " + report.toDate();

        if (!report.items().isEmpty()) {
            for (FinancialReportDtos.RatioAnalysisItemDto item : report.items()) {
                boolean isGroup = "LEFT".equalsIgnoreCase(item.side()) || "PRINCIPAL_GROUP".equalsIgnoreCase(item.side());
                String valDisplay = fmt(item.value());
                String unit = nonNull(item.unit());
                String ratioCol = isGroup ? "" : (valDisplay + (unit.isBlank() ? "" : " " + unit));
                String principalCol = isGroup ? valDisplay : "";
                rows.add(new FinancialRow(
                    "RATIO:" + nonNull(item.code()),
                    RowKind.DATA, 0, null,
                    new Object[]{nonNull(item.label()), nonNull(item.code()), periodText, principalCol, unit, ratioCol},
                    item.groupId(), null, null, null, null, null, null, null,
                    mapRatioRoute(item.route(), item.code()), "RATIO", item.code(),
                    report.fromDate(), report.toDate(), false,
                    safe(item.value()), BigDecimal.ZERO, safe(item.value()), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                ));
            }
        } else {
            addRatioRow(rows, "WORKING_CAPITAL", "Working Capital (CA - CL)", "CA - CL", periodText, report.workingCapital(), "INR", "", "REPORT:BALANCE_SHEET");
            addRatioRow(rows, "CASH_IN_HAND", "Cash-in-Hand", "CASH", periodText, report.cashInHand(), "INR", "", "BOOK:CASH_BANK_SUMMARY");
            addRatioRow(rows, "BANK_ACCOUNTS", "Bank Accounts", "BANK", periodText, report.bankAccounts(), "INR", "", "BOOK:CASH_BANK_SUMMARY");
            addRatioRow(rows, "BANK_OD_AC", "Bank OD A/c", "BANK-OD", periodText, report.bankOdAc(), "INR", "", "BOOK:CASH_BANK_SUMMARY");
            addRatioRow(rows, "SUNDRY_DEBTORS", "Sundry Debtors", "DEBTORS", periodText, report.sundryDebtors(), "INR", "", "STATEMENT:BILLS_RECEIVABLE");
            addRatioRow(rows, "DEBTORS_DUE", "Sundry Debtors (Due till today)", "DEBTORS-DUE", periodText, report.debtorsDueTillToday(), "INR", "", "STATEMENT:BILLS_RECEIVABLE");
            addRatioRow(rows, "SUNDRY_CREDITORS", "Sundry Creditors", "CREDITORS", periodText, report.sundryCreditors(), "INR", "", "STATEMENT:BILLS_PAYABLE");
            addRatioRow(rows, "CREDITORS_DUE", "Sundry Creditors (Due till today)", "CREDITORS-DUE", periodText, report.creditorsDueTillToday(), "INR", "", "STATEMENT:BILLS_PAYABLE");
            addRatioRow(rows, "SALES_ACCOUNTS", "Sales Accounts", "SALES", periodText, report.salesAccounts(), "INR", "", "BOOK:SALES_REGISTER");
            addRatioRow(rows, "PURCHASE_ACCOUNTS", "Purchase Accounts", "PURCHASE", periodText, report.purchaseAccounts(), "INR", "", "BOOK:PURCHASE_REGISTER");
            addRatioRow(rows, "STOCK_IN_HAND", "Stock-in-Hand", "STOCK", periodText, report.stockInHand(), "INR", "", "REPORT:STOCK_SUMMARY");
            addRatioRow(rows, "NET_PROFIT", "Nett Profit", "NP", periodText, report.netProfit(), "INR", "", "REPORT:PROFIT_AND_LOSS");
            addRatioRow(rows, "WKG_CAP_TURNOVER", "Working Capital Turnover", "Sales / WC", periodText, null, "x", fmt(report.workingCapitalTurnover()), "REPORT:BALANCE_SHEET");
            addRatioRow(rows, "INV_TURNOVER", "Inventory Turnover", "Sales / Stock", periodText, null, "x", fmt(report.inventoryTurnover()), "REPORT:STOCK_SUMMARY");
            addRatioRow(rows, "CURRENT_RATIO", "Current Ratio", "CA : CL", periodText, null, ": 1", fmt(report.currentRatio()) + " : 1", "REPORT:BALANCE_SHEET");
            addRatioRow(rows, "QUICK_RATIO", "Quick Ratio", "(CA - Stock) : CL", periodText, null, ": 1", fmt(report.quickRatio()) + " : 1", "REPORT:BALANCE_SHEET");
            addRatioRow(rows, "DEBT_EQUITY", "Debt / Equity Ratio", "Loans : Equity", periodText, null, ": 1", fmt(report.debtEquityRatio()) + " : 1", "REPORT:BALANCE_SHEET");
            addRatioRow(rows, "GROSS_PROFIT_PCT", "Gross Profit %", "GP / Sales", periodText, null, "%", fmt(report.grossProfitPct()) + " %", "REPORT:PROFIT_AND_LOSS");
            addRatioRow(rows, "NET_PROFIT_PCT", "Nett Profit %", "NP / Sales", periodText, null, "%", fmt(report.netProfitPct()) + " %", "REPORT:PROFIT_AND_LOSS");
            addRatioRow(rows, "OPERATING_COST_PCT", "Operating Cost %", "Cost / Sales", periodText, null, "%", fmt(report.operatingCostPct()) + " %", "REPORT:PROFIT_AND_LOSS");
            addRatioRow(rows, "RECV_TURNOVER_DAYS", "Receivable Turnover in Days", "Days", periodText, null, "days", fmt(report.receivableTurnoverDays()) + " days", "STATEMENT:BILLS_RECEIVABLE");
            addRatioRow(rows, "ROI_PCT", "Return on Investment %", "NP / Capital", periodText, null, "%", fmt(report.returnOnInvestmentPct()) + " %", "REPORT:BALANCE_SHEET");
            addRatioRow(rows, "ROWC_PCT", "Return on Working Capital %", "NP / WC", periodText, null, "%", fmt(report.returnOnWorkingCapitalPct()) + " %", "REPORT:BALANCE_SHEET");
        }

        String summary = "Ratio Analysis (" + periodText + ") | Working Capital: \u20B9 " + fmt(report.workingCapital())
            + " | Current Ratio: " + fmt(report.currentRatio()) + " : 1"
            + " | GP %: " + fmt(report.grossProfitPct()) + "%"
            + " | NP %: " + fmt(report.netProfitPct()) + "%"
            + " | Op Cost %: " + fmt(report.operatingCostPct()) + "%"
            + " | ROI %: " + fmt(report.returnOnInvestmentPct()) + "%";
        return new FinancialTable(headers, rows, summary, false, "NONE");
    }

    private static void addRatioRow(
        List<FinancialRow> out,
        String code,
        String label,
        String formula,
        String periodText,
        BigDecimal principalVal,
        String benchmark,
        String ratioText,
        String targetRoute
    ) {
        out.add(new FinancialRow(
            "RATIO:" + code, RowKind.DATA, 0, null,
            new Object[]{label, formula, periodText, principalVal != null ? fmt(principalVal) : "", benchmark, ratioText},
            null, null, null, null, null, null, null, null,
            targetRoute, "RATIO", code, null, null, false,
            safe(principalVal), BigDecimal.ZERO, safe(principalVal), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
        ));
    }

    private static String mapRatioRoute(String serverRoute, String code) {
        if (serverRoute != null) {
            if (serverRoute.contains("profit-and-loss")) {
                return "REPORT:PROFIT_AND_LOSS";
            }
            if (serverRoute.contains("stock-summary")) {
                return "REPORT:STOCK_SUMMARY";
            }
            if (serverRoute.contains("bills-ageing") || serverRoute.contains("bills-receivable")) {
                return "STATEMENT:BILLS_RECEIVABLE";
            }
            if (serverRoute.contains("bills-payable")) {
                return "STATEMENT:BILLS_PAYABLE";
            }
            if (serverRoute.contains("balance-sheet")) {
                return "REPORT:BALANCE_SHEET";
            }
        }
        if (code != null && code.toUpperCase(Locale.ROOT).contains("STOCK")) {
            return "REPORT:STOCK_SUMMARY";
        }
        if (code != null && code.toUpperCase(Locale.ROOT).contains("PROFIT")) {
            return "REPORT:PROFIT_AND_LOSS";
        }
        return "BOOK:GROUP_SUMMARY";
    }

    // =========================================================================
    // 8. Bills Receivable / Payable, Ledger/Group Outstandings & Ageing
    // =========================================================================

    public static FinancialTable renderAgeing(
        FinancialReportDtos.AgeingReportDto report,
        String route,
        boolean partySummaryMode,
        boolean showDynamicBuckets
    ) {
        List<String> headers = new ArrayList<>(List.of(
            "Party Ledger / Cost Centre",
            "Bill Ref No.",
            "Bill / Due Date",
            "Pending Amount (\u20B9)",
            "Ageing Bucket (Days)",
            "Overdue Balance (\u20B9)"
        ));
        List<FinancialReportDtos.AgeingBucketDefinitionDto> defs = report != null ? report.bucketDefinitions() : List.of();
        boolean appendDynamic = showDynamicBuckets && !defs.isEmpty();
        if (appendDynamic) {
            for (FinancialReportDtos.AgeingBucketDefinitionDto def : defs) {
                headers.add(def.label() != null ? def.label() : def.code());
            }
        }

        List<FinancialRow> rows = new ArrayList<>();
        if (report == null) {
            return new FinancialTable(headers.toArray(new String[0]), rows, "No matching records", false, "AGEING");
        }

        if ((partySummaryMode || "STATEMENT:GROUP_OUTSTANDINGS".equals(route)) && !report.partySummaries().isEmpty()) {
            for (FinancialReportDtos.AgeingPartySummaryDto party : report.partySummaries()) {
                List<Object> cells = new ArrayList<>();
                cells.add(nonNull(party.partyName()));
                cells.add(party.billCount() + " bill(s)");
                cells.add(nonNull(party.partyGstin()));
                cells.add(fmt(party.totalPending()));
                cells.add("0-30:" + fmt(party.bucket0To30()) + " | >90:" + fmt(party.bucketOver90()));
                cells.add(fmt(party.totalPending()));
                List<BigDecimal> dynVals = new ArrayList<>();
                if (appendDynamic) {
                    for (FinancialReportDtos.AgeingBucketDefinitionDto def : defs) {
                        String raw = party.dynamicBucketAmounts().getOrDefault(def.code(), "0.00");
                        cells.add(raw);
                        dynVals.add(parseDec(raw));
                    }
                }
                rows.add(new FinancialRow(
                    "AGE:PARTY:" + party.ledgerId(), RowKind.LEDGER, 0, null, cells.toArray(),
                    report.groupId(), party.ledgerId(), null, null, null, null, null, null,
                    "STATEMENT:LEDGER_OUTSTANDINGS", "LEDGER", party.partyName(), null, report.asOfDate(), false,
                    safe(party.totalPending()), safe(party.totalPending()), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, dynVals
                ));
            }
        } else {
            for (FinancialReportDtos.AgeingBillRowDto bill : report.bills()) {
                List<Object> cells = new ArrayList<>();
                cells.add(nonNull(bill.partyName()));
                cells.add(nonNull(bill.billName()));
                cells.add(bill.billDate() + " / Due " + bill.dueDate());
                cells.add(fmt(bill.pendingAmount()));
                cells.add(nonNull(bill.bucket()) + " (" + bill.overdueDays() + "d)");
                cells.add(bill.overdueDays() > 0 ? fmt(bill.pendingAmount()) : "0.00");
                List<BigDecimal> dynVals = new ArrayList<>();
                if (appendDynamic) {
                    for (FinancialReportDtos.AgeingBucketDefinitionDto def : defs) {
                        String raw = bill.dynamicBucketAmounts().getOrDefault(def.code(), "0.00");
                        cells.add(raw);
                        dynVals.add(parseDec(raw));
                    }
                }
                BigDecimal overdueAmt = bill.overdueDays() > 0 ? safe(bill.pendingAmount()) : BigDecimal.ZERO;
                rows.add(new FinancialRow(
                    "AGE:BILL:" + (bill.id() != null ? bill.id() : bill.billName()), RowKind.BILL, 0, null, cells.toArray(),
                    report.groupId(), bill.ledgerId(), bill.voucherId(), null, null, null, null, null,
                    null, "BILL", bill.billName(), bill.billDate(), bill.dueDate(), false,
                    safe(bill.pendingAmount()), overdueAmt, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, dynVals
                ));
            }
        }

        if (!report.onAccountRows().isEmpty()) {
            rows.add(sectionHeaderRow("AGE:SEC:ON_ACCOUNT", "ON ACCOUNT BALANCES (Unallocated Advances / Credits)", headers.size()));
            for (FinancialReportDtos.AgeingOnAccountRowDto oa : report.onAccountRows()) {
                List<Object> cells = new ArrayList<>();
                cells.add(nonNull(oa.partyName()));
                cells.add("On Account (" + nonNull(oa.side()) + ")");
                cells.add(String.valueOf(report.asOfDate()));
                cells.add(fmt(oa.onAccountAmount()));
                cells.add("ON_ACCOUNT");
                cells.add("0.00");
                if (appendDynamic) {
                    for (int i = 0; i < defs.size(); i++) {
                        cells.add("0.00");
                    }
                }
                rows.add(new FinancialRow(
                    "AGE:OA:" + oa.ledgerId(), RowKind.LEDGER, 0, null, cells.toArray(),
                    report.groupId(), oa.ledgerId(), null, null, null, null, null, null,
                    "BOOK:LEDGER_VOUCHERS", "LEDGER", "ON_ACCOUNT", null, report.asOfDate(), false,
                    safe(oa.onAccountAmount()), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    zeroList(appendDynamic ? defs.size() : 0)
                ));
            }
        }

        String summary = nonNull(report.type()) + " Ageing (" + nonNull(report.ageingBy()) + " | " + nonNull(report.bucketsSpec()) + ")"
            + " | Pending: \u20B9 " + fmt(report.totalPendingAmount())
            + " | On Account: \u20B9 " + fmt(report.totalOnAccountAmount())
            + " | Net Pending: \u20B9 " + fmt(report.netPendingAfterOnAccount() != null ? report.netPendingAfterOnAccount() : report.totalPendingAmount());
        return new FinancialTable(headers.toArray(new String[0]), rows, summary, !rows.isEmpty(), "AGEING");
    }

    // =========================================================================
    // 9. Cost Centres Analytical Report (4 Views + Hierarchical Drill-Down)
    // =========================================================================

    public static FinancialTable renderCostCentres(
        FinancialReportDtos.CostCentreReportDto report,
        boolean detailedMode,
        Set<String> explodedRowKeys
    ) {
        String[] headers = new String[]{
            "Party Ledger / Cost Centre",
            "Bill Ref No.",
            "Bill / Due Date",
            "Pending Amount (\u20B9)",
            "Ageing Bucket (Days)",
            "Overdue Balance (\u20B9)"
        };
        if (report != null) {
            headers = new String[]{
                "Cost Category / Centre / Ledger",
                "View / Type",
                "Period / Vch Date",
                "Debit (\u20B9)",
                "Credit (\u20B9)",
                "Closing Balance (\u20B9)"
            };
        }
        List<FinancialRow> rows = new ArrayList<>();
        if (report == null) {
            return new FinancialTable(headers, rows, "No matching records", false, "COST_CENTRES");
        }
        Set<String> exploded = explodedRowKeys == null ? Set.of() : explodedRowKeys;
        String periodText = report.fromDate() + " .. " + report.toDate();

        for (FinancialReportDtos.CostCentreReportRowDto row : report.rows()) {
            appendCostCentreRecursive(row, 0, null, periodText, detailedMode, exploded, report.fromDate(), report.toDate(), rows);
        }
        if (!report.voucherRows().isEmpty()) {
            rows.add(sectionHeaderRow("CC:SEC:VOUCHERS", "ALLOCATED VOUCHERS (" + report.voucherRows().size() + ")", headers.length));
            for (FinancialReportDtos.CostCentreVoucherRowDto v : report.voucherRows()) {
                BigDecimal dr = "DR".equalsIgnoreCase(v.side()) ? safe(v.amount()) : BigDecimal.ZERO;
                BigDecimal cr = "CR".equalsIgnoreCase(v.side()) ? safe(v.amount()) : BigDecimal.ZERO;
                rows.add(new FinancialRow(
                    "CC:VCH:" + v.voucherId() + ":" + nonNull(v.costCentreName()), RowKind.DATA, 0, null,
                    new Object[]{
                        nonNull(v.ledgerName()) + " [" + nonNull(v.costCentreName()) + "]",
                        nonNull(v.voucherTypeName()) + " #" + nonNull(v.voucherNumber()),
                        String.valueOf(v.voucherDate()),
                        fmt(dr), fmt(cr), fmt(v.amount()) + " " + nonNull(v.side())
                    },
                    null, v.ledgerId(), v.voucherId(), null, v.costCategoryId(), v.costCentreId(), null, null,
                    null, "VOUCHER", v.voucherNumber(), v.voucherDate(), v.voucherDate(), false,
                    dr, cr, safe(v.amount()), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                ));
            }
        }

        String summary = nonNull(report.title()) + " (" + nonNull(report.view()) + " | " + periodText + ")"
            + " | Dr: \u20B9 " + fmt(report.totalDebit())
            + " | Cr: \u20B9 " + fmt(report.totalCredit())
            + " | Net: \u20B9 " + fmt(report.netBalance()) + " " + nonNull(report.netSide());
        return new FinancialTable(headers, rows, summary, !rows.isEmpty(), "COST_CENTRES");
    }

    private static void appendCostCentreRecursive(
        FinancialReportDtos.CostCentreReportRowDto node,
        int depth,
        String parentKey,
        String periodText,
        boolean detailedMode,
        Set<String> exploded,
        LocalDate from,
        LocalDate to,
        List<FinancialRow> out
    ) {
        String key = "CC:" + nonNull(node.rowType()) + ":" + (node.entityId() != null ? node.entityId() : node.name());
        boolean hasChildren = !node.children().isEmpty();
        boolean expanded = hasChildren && (detailedMode || exploded.contains(key));
        String indent = "  ".repeat(Math.max(0, depth));
        String marker = hasChildren ? (expanded ? "[-] " : "[+] ") : "";
        out.add(new FinancialRow(
            key,
            "LEDGER".equalsIgnoreCase(node.rowType()) ? RowKind.LEDGER : RowKind.GROUP,
            depth,
            parentKey,
            new Object[]{
                indent + marker + nonNull(node.name()),
                nonNull(node.rowType()) + " (" + node.voucherCount() + " vch)",
                periodText,
                fmt(node.debitTotal()),
                fmt(node.creditTotal()),
                fmt(node.closingBalance()) + " " + nonNull(node.closingSide())
            },
            node.groupId(),
            node.ledgerId(),
            null,
            null,
            node.categoryId(),
            node.costCentreId(),
            null,
            null,
            "STATEMENT:COST_CENTRES",
            nonNull(node.rowType()),
            node.name(),
            from,
            to,
            hasChildren,
            safe(node.debitTotal()),
            safe(node.creditTotal()),
            safe(node.closingBalance()),
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            List.of()
        ));
        if (expanded) {
            for (FinancialReportDtos.CostCentreReportRowDto child : node.children()) {
                appendCostCentreRecursive(child, depth + 1, key, periodText, detailedMode, exploded, from, to, out);
            }
        }
    }

    // =========================================================================
    // 10. Statistics (Real DTO Keys name/postDatedCount + 24 Vch & 11 Master Drill)
    // =========================================================================

    public static FinancialTable renderStatistics(AccountBookReportDto.StatisticsReportDto stats) {
        String[] headers = new String[]{
            "Type of Voucher / Account",
            "Register / Master Code",
            "Period",
            "Posted / Active Count",
            "Optional / Cancelled",
            "Total Count"
        };
        List<FinancialRow> rows = new ArrayList<>();
        if (stats == null) {
            return new FinancialTable(headers, rows, "No matching records", false, "NONE");
        }
        String periodText = stats.fromDate() + " .. " + stats.toDate();

        for (Map<String, Object> vchRow : stats.voucherTypeCounts()) {
            String name = strFirst(vchRow, "name", "voucherTypeName", "Voucher Type");
            String abbr = strFirst(vchRow, "abbreviation", "baseCategory", "VCH-STAT");
            String baseCategory = strFirst(vchRow, "baseCategory", "name", "");
            long posted = longVal(vchRow.get("postedCount"));
            long optional = longVal(vchRow.get("optionalCount"));
            long cancelled = longVal(vchRow.get("cancelledCount"));
            long postDated = longVal(vchRow.get("postDatedCount"));
            long total = longVal(vchRow.get("totalCount"));
            String optCanPd = "Opt:" + optional + " | Can:" + cancelled + " | PD:" + postDated;
            String targetRoute = mapVoucherTypeToRegisterRoute(baseCategory, name);
            rows.add(new FinancialRow(
                "STAT:VCH:" + name, RowKind.DATA, 0, null,
                new Object[]{name, abbr, periodText, String.valueOf(posted), optCanPd, String.valueOf(total)},
                null, null, null, null, null, null, null, null,
                targetRoute, "VOUCHER_TYPE", baseCategory, stats.fromDate(), stats.toDate(), false,
                BigDecimal.valueOf(posted), BigDecimal.valueOf(postDated), BigDecimal.valueOf(total),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
        }

        for (Map<String, Object> masterRow : stats.masterCounts()) {
            String name = strFirst(masterRow, "name", "masterType", "Master");
            String code = strFirst(masterRow, "code", "masterType", "MST-STAT");
            long count = longVal(masterRow.get("count"));
            String targetMasterRoute = mapMasterStatToRoute(code, name);
            rows.add(new FinancialRow(
                "STAT:MST:" + code, RowKind.DATA, 0, null,
                new Object[]{name, code, periodText, String.valueOf(count), "Active Master", String.valueOf(count)},
                null, null, null, null, null, null, null, null,
                targetMasterRoute, "MASTER_STAT", code, stats.fromDate(), stats.toDate(), false,
                BigDecimal.valueOf(count), BigDecimal.ZERO, BigDecimal.valueOf(count),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
        }

        String summary = "Statistics (" + periodText + ") | Total Vouchers: " + stats.totalVouchers()
            + " (Posted: " + stats.totalPostedVouchers()
            + ", Optional: " + stats.totalOptionalVouchers()
            + ", Post-Dated: " + stats.totalPostDatedVouchers()
            + ", Cancelled: " + stats.totalCancelledVouchers()
            + ") | Masters: " + stats.masterCounts().size() + " types";
        return new FinancialTable(headers, rows, summary, false, "NONE");
    }

    public static String mapVoucherTypeToRegisterRoute(String baseCategory, String name) {
        String key = (baseCategory != null && !baseCategory.isBlank() ? baseCategory : nonNull(name))
            .toUpperCase(Locale.ROOT).replace(' ', '_');
        if (key.contains("SALES_ORDER")) {
            return "INV_BOOK:SALES_ORDERS";
        }
        if (key.contains("PURCHASE_ORDER")) {
            return "INV_BOOK:PURCHASE_ORDERS";
        }
        if (key.contains("STOCK_JOURNAL") || key.contains("MANUFACTURING")) {
            return "INV_BOOK:STOCK_TRANSFERS";
        }
        if (key.contains("PHYSICAL_STOCK")) {
            return "INV_BOOK:PHYSICAL_STOCK";
        }
        if (key.contains("CONTRA")) {
            return "BOOK:CONTRA_REGISTER";
        }
        if (key.contains("PAYMENT")) {
            return "BOOK:PAYMENT_REGISTER";
        }
        if (key.contains("RECEIPT_NOTE")) {
            return "INV_BOOK:PURCHASE_BILLS_PENDING";
        }
        if (key.contains("RECEIPT")) {
            return "BOOK:RECEIPT_REGISTER";
        }
        if (key.contains("DELIVERY_NOTE")) {
            return "INV_BOOK:SALES_BILLS_PENDING";
        }
        if (key.contains("DEBIT_NOTE")) {
            return "BOOK:DEBIT_NOTE_REGISTER";
        }
        if (key.contains("CREDIT_NOTE")) {
            return "BOOK:CREDIT_NOTE_REGISTER";
        }
        if (key.contains("SALES")) {
            return "BOOK:SALES_REGISTER";
        }
        if (key.contains("PURCHASE")) {
            return "BOOK:PURCHASE_REGISTER";
        }
        if (key.contains("JOURNAL")) {
            return "BOOK:JOURNAL_REGISTER";
        }
        if (key.contains("MEMORANDUM")) {
            return "EXCEPTION:MEMORANDUM_VOUCHERS";
        }
        if (key.contains("REVERSING")) {
            return "EXCEPTION:REVERSING_JOURNALS";
        }
        return MoneyCraftDesktopFrame.VIEW_DAY_BOOK;
    }

    public static String mapMasterStatToRoute(String code, String name) {
        String key = (code != null && !code.isBlank() ? code : nonNull(name)).toUpperCase(Locale.ROOT);
        if (key.contains("STOCK_GROUP")) {
            return "MASTER:STOCK_GROUP";
        }
        if (key.contains("STOCK_CATEG")) {
            return "MASTER:STOCK_CATEGORY";
        }
        if (key.contains("STOCK_ITEM")) {
            return "MASTER:STOCK_ITEM";
        }
        if (key.contains("UNIT") || key.contains("UOM")) {
            return "MASTER:UOM";
        }
        if (key.contains("GODOWN")) {
            return "MASTER:GODOWN";
        }
        if (key.contains("COST_CATEG")) {
            return "MASTER:COST_CATEGORY";
        }
        if (key.contains("COST_CENTRE") || key.contains("COST_CENTER")) {
            return "MASTER:COST_CENTRE";
        }
        if (key.contains("VOUCHER_TYPE")) {
            return "MASTER:VOUCHER_TYPE";
        }
        if (key.contains("CURRENC")) {
            return "MASTER:CURRENCY";
        }
        if (key.contains("GROUP")) {
            return "MASTER:GROUP";
        }
        if (key.contains("LEDGER")) {
            return "MASTER:LEDGER";
        }
        return "MASTER:COA_TREE";
    }

    // =========================================================================
    // 11. Account Books (Cash/Bank Hierarchy, Group Summary, F6 Monthly, F8 Columnar)
    // =========================================================================

    @SuppressWarnings("unchecked")
    public static FinancialTable renderAccountBook(
        AccountBookReportDto book,
        boolean detailedMode,
        boolean monthlyMode,
        boolean columnarMode,
        Set<String> explodedRowKeys
    ) {
        boolean isColumnar = (columnarMode || (book != null && book.columnar()))
            && book != null && !book.columnHeaders().isEmpty();

        List<String> headers = new ArrayList<>();
        if (isColumnar) {
            headers.add("Ledger / Register Particulars");
            headers.add("Voucher Type / No");
            headers.add("Date / Period");
            headers.add("Debit (\u20B9)");
            headers.add("Credit (\u20B9)");
            headers.add("Closing Balance (\u20B9)");
            for (String ch : book.columnHeaders()) {
                headers.add(ch + " (\u20B9)");
            }
        } else {
            headers.addAll(List.of(
                "Ledger / Register Particulars",
                "Voucher Type / No",
                "Date / Period",
                "Debit (\u20B9)",
                "Credit (\u20B9)",
                "Closing Balance (\u20B9)"
            ));
        }

        List<FinancialRow> rows = new ArrayList<>();
        if (book == null) {
            return new FinancialTable(headers.toArray(new String[0]), rows, "No matching records", false, "ACCOUNT_BOOK");
        }
        Set<String> exploded = explodedRowKeys == null ? Set.of() : explodedRowKeys;
        String periodText = book.fromDate() + " .. " + book.toDate();
        boolean isSummaryBook = "CASH_BANK_SUMMARY".equalsIgnoreCase(book.bookType())
            || "GROUP_SUMMARY".equalsIgnoreCase(book.bookType());

        if (isSummaryBook && !book.summaryRows().isEmpty()) {
            for (Map<String, Object> sRow : book.summaryRows()) {
                appendAccountBookSummaryRecursive(sRow, 0, null, periodText, detailedMode, exploded, book.fromDate(), book.toDate(), rows);
            }
        } else if (monthlyMode && !book.monthlySummary().isEmpty()) {
            for (Map<String, Object> mRow : book.monthlySummary()) {
                String monthLabel = strFirst(mRow, "monthLabel", "monthKey", "Month");
                String count = strVal(mRow.get("voucherCount"), "0") + " vouchers";
                LocalDate mFrom = parseDate(mRow.get("fromDate"), book.fromDate());
                LocalDate mTo = parseDate(mRow.get("toDate"), book.toDate());
                BigDecimal dr = parseDec(mRow.get("debitTotal"));
                BigDecimal cr = parseDec(mRow.get("creditTotal"));
                String closing = strVal(mRow.get("closingBalance"), "0.00")
                    + (mRow.get("closingSide") != null ? " " + mRow.get("closingSide") : "");
                rows.add(new FinancialRow(
                    "AB:MONTH:" + monthLabel, RowKind.MONTH, 0, null,
                    new Object[]{monthLabel, count, mFrom + " .. " + mTo, fmt(dr), fmt(cr), closing.trim()},
                    book.groupId(), book.ledgerId(), null, null, null, null, null, null,
                    "BOOK:" + book.bookType(), "MONTH", monthLabel, mFrom, mTo, false,
                    dr, cr, parseDec(mRow.get("closingBalance")), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                ));
            }
        } else if (!book.voucherRows().isEmpty()) {
            for (Map<String, Object> vRow : book.voucherRows()) {
                UUID vId = parseUuid(vRow.get("voucherId"));
                String particulars = strFirst(vRow, "particulars", "partyLedgerName", nonNull(book.title()));
                String vchRef = strVal(vRow.get("voucherTypeName"), nonNull(book.bookType()))
                    + " #" + strVal(vRow.get("voucherNumber"), "");
                String dateStr = strVal(vRow.get("voucherDate"), "");
                BigDecimal dr = parseDec(vRow.get("debitAmount"));
                BigDecimal cr = parseDec(vRow.get("creditAmount"));
                String closing = strVal(vRow.get("runningBalance"), "0.00")
                    + (vRow.get("runningSide") != null ? " " + vRow.get("runningSide") : "");

                List<Object> cells = new ArrayList<>(List.of(particulars, vchRef, dateStr, fmt(dr), fmt(cr), closing.trim()));
                List<BigDecimal> colVals = new ArrayList<>();
                if (isColumnar) {
                    Map<String, Object> colMap = vRow.get("columnAmounts") instanceof Map<?, ?> m
                        ? (Map<String, Object>) m
                        : Map.of();
                    for (String ch : book.columnHeaders()) {
                        BigDecimal cv = parseDec(colMap.get(ch));
                        cells.add(fmt(cv));
                        colVals.add(cv);
                    }
                }
                rows.add(new FinancialRow(
                    "AB:VCH:" + (vId != null ? vId : vchRef + ":" + dateStr), RowKind.DATA, 0, null, cells.toArray(),
                    book.groupId(), book.ledgerId(), vId, null, null, null, null, null,
                    null, "VOUCHER", vchRef, parseDate(vRow.get("voucherDate"), book.fromDate()),
                    parseDate(vRow.get("voucherDate"), book.toDate()), false,
                    dr, cr, parseDec(vRow.get("runningBalance")), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, colVals
                ));
            }
        } else if (!book.monthlySummary().isEmpty()) {
            for (Map<String, Object> mRow : book.monthlySummary()) {
                String monthLabel = strFirst(mRow, "monthLabel", "monthKey", "Month");
                LocalDate mFrom = parseDate(mRow.get("fromDate"), book.fromDate());
                LocalDate mTo = parseDate(mRow.get("toDate"), book.toDate());
                BigDecimal dr = parseDec(mRow.get("debitTotal"));
                BigDecimal cr = parseDec(mRow.get("creditTotal"));
                String closing = strVal(mRow.get("closingBalance"), "0.00")
                    + (mRow.get("closingSide") != null ? " " + mRow.get("closingSide") : "");
                rows.add(new FinancialRow(
                    "AB:MONTH:" + monthLabel, RowKind.MONTH, 0, null,
                    new Object[]{monthLabel, strVal(mRow.get("voucherCount"), "0") + " vouchers", mFrom + " .. " + mTo, fmt(dr), fmt(cr), closing.trim()},
                    book.groupId(), book.ledgerId(), null, null, null, null, null, null,
                    "BOOK:" + book.bookType(), "MONTH", monthLabel, mFrom, mTo, false,
                    dr, cr, parseDec(mRow.get("closingBalance")), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                ));
            }
        } else if (!book.summaryRows().isEmpty()) {
            for (Map<String, Object> sRow : book.summaryRows()) {
                appendAccountBookSummaryRecursive(sRow, 0, null, periodText, detailedMode, exploded, book.fromDate(), book.toDate(), rows);
            }
        } else {
            rows.add(new FinancialRow(
                "AB:EMPTY:" + nonNull(book.bookType()), RowKind.DATA, 0, null,
                new Object[]{nonNull(book.title()), nonNull(book.bookType()), periodText, fmt(book.totalDebit()), fmt(book.totalCredit()), fmt(book.closingDebit())},
                book.groupId(), book.ledgerId(), null, null, null, null, null, null,
                null, "EMPTY", book.bookType(), book.fromDate(), book.toDate(), false,
                safe(book.totalDebit()), safe(book.totalCredit()), safe(book.closingDebit()), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
        }

        String targetTag = book.ledgerName() != null && !book.ledgerName().isBlank()
            ? " [" + book.ledgerName() + "]"
            : (book.groupName() != null && !book.groupName().isBlank() ? " [" + book.groupName() + "]" : "");
        String modeTag = isColumnar ? " [Columnar F8]" : (monthlyMode ? " [Monthly F6]" : "");
        String summary = nonNull(book.title()) + targetTag + modeTag + " (" + rows.size() + " rows)"
            + " | Dr: \u20B9 " + fmt(book.totalDebit())
            + " | Cr: \u20B9 " + fmt(book.totalCredit());
        return new FinancialTable(
            headers.toArray(new String[0]),
            rows,
            summary,
            isColumnar && !rows.isEmpty() && !rows.get(0).rowKey().startsWith("AB:EMPTY:"),
            "ACCOUNT_BOOK"
        );
    }

    @SuppressWarnings("unchecked")
    private static void appendAccountBookSummaryRecursive(
        Map<String, Object> row,
        int depth,
        String parentKey,
        String periodText,
        boolean detailedMode,
        Set<String> exploded,
        LocalDate from,
        LocalDate to,
        List<FinancialRow> out
    ) {
        UUID entityId = parseUuid(row.get("entityId"));
        String rowType = strVal(row.get("rowType"), "GROUP");
        String name = strVal(row.get("name"), "Account");
        String parentGrp = strVal(row.get("parentGroupName"), rowType);
        BigDecimal dr = parseDec(row.get("periodDebit"));
        BigDecimal cr = parseDec(row.get("periodCredit"));
        BigDecimal closeDr = parseDec(row.get("closingDebit"));
        BigDecimal closeCr = parseDec(row.get("closingCredit"));
        String closingStr = closeDr.signum() > 0
            ? fmt(closeDr) + " Dr"
            : (closeCr.signum() > 0 ? fmt(closeCr) + " Cr" : "0.00");

        List<Map<String, Object>> children = row.get("children") instanceof List<?> list
            ? (List<Map<String, Object>>) list
            : List.of();
        String key = "AB:SUM:" + rowType + ":" + (entityId != null ? entityId : name);
        boolean hasChildren = !children.isEmpty();
        boolean expanded = hasChildren && (detailedMode || exploded.contains(key));
        String indent = "  ".repeat(Math.max(0, depth));
        String marker = hasChildren ? (expanded ? "[-] " : "[+] ") : "";
        boolean isLedger = "LEDGER".equalsIgnoreCase(rowType);

        out.add(new FinancialRow(
            key,
            isLedger ? RowKind.LEDGER : RowKind.GROUP,
            depth,
            parentKey,
            new Object[]{indent + marker + name, parentGrp, periodText, fmt(dr), fmt(cr), closingStr},
            isLedger ? parseUuid(row.get("parentGroupId")) : entityId,
            isLedger ? entityId : null,
            null, null, null, null, null, null,
            isLedger ? "BOOK:LEDGER_VOUCHERS" : "BOOK:GROUP_SUMMARY",
            rowType, name, from, to, hasChildren,
            dr, cr, closeDr.subtract(closeCr), BigDecimal.ZERO, closeDr, closeCr, List.of()
        ));
        if (expanded) {
            for (Map<String, Object> child : children) {
                appendAccountBookSummaryRecursive(child, depth + 1, key, periodText, detailedMode, exploded, from, to, out);
            }
        }
    }

    // =========================================================================
    // 12. Exception Reports (All 10 Types incl. POST_DATED + Entity-Aware Drill)
    // =========================================================================

    public static FinancialTable renderExceptionReport(String route, AccountBookReportDto.ExceptionReportDto exc) {
        String[] headers = new String[]{
            "Exception Item / Voucher",
            "Voucher / Ref No",
            "Date / Due Date",
            "Debit / Opening (\u20B9)",
            "Credit / Cleared (\u20B9)",
            "Exception Balance / Status"
        };
        List<FinancialRow> rows = new ArrayList<>();
        if (exc == null) {
            return new FinancialTable(headers, rows, "No matching records", false, "NONE");
        }

        if (!exc.rows().isEmpty()) {
            for (int i = 0; i < exc.rows().size(); i++) {
                Map<String, Object> row = exc.rows().get(i);
                String entityType = strVal(row.get("entityType"), "VOUCHER").toUpperCase(Locale.ROOT);
                UUID entityId = parseUuid(row.get("entityId"));
                UUID voucherId = "VOUCHER".equals(entityType) ? entityId : parseUuid(row.get("voucherId"));
                UUID ledgerId = "LEDGER".equals(entityType) ? entityId : parseUuid(row.get("ledgerId"));
                UUID stockItemId = "STOCK_ITEM".equals(entityType) ? entityId : parseUuid(row.get("stockItemId"));

                String item = strFirst(row, "particulars", "groupOrCategory", nonNull(exc.title()));
                String ref = strFirst(row, "referenceNumber", "voucherTypeName", nonNull(exc.type()));
                String dateStr = strFirst(row, "date", "dueDate", "");
                String dr = strFirst(row, "debitAmount", "quantity", "0.00");
                String cr = strVal(row.get("creditAmount"), "0.00");
                String bal = strVal(row.get("balanceOrAmount"), "0.00")
                    + (row.get("status") != null ? " (" + row.get("status") + ")" : "");

                String targetRoute = switch (entityType) {
                    case "LEDGER" -> "BOOK:LEDGER_VOUCHERS";
                    case "STOCK_ITEM" -> "INV_STMT:STOCK_QUERY";
                    case "BILL" -> "OVERDUE_PAYABLES".equalsIgnoreCase(exc.type())
                        ? "STATEMENT:BILLS_PAYABLE"
                        : "STATEMENT:BILLS_RECEIVABLE";
                    default -> null;
                };

                rows.add(new FinancialRow(
                    "EXC:" + nonNull(exc.type()) + ":" + i + ":" + (entityId != null ? entityId : ref),
                    RowKind.DATA, 0, null,
                    new Object[]{item, ref, dateStr, dr, cr, bal.trim()},
                    null, ledgerId, voucherId, stockItemId, null, null, null, null,
                    targetRoute, entityType, ref, exc.fromDate(), exc.toDate(), false,
                    parseDec(row.get("debitAmount")), parseDec(row.get("creditAmount")), parseDec(row.get("balanceOrAmount")),
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
                ));
            }
        } else {
            rows.add(new FinancialRow(
                "EXC:EMPTY:" + nonNull(exc.type()), RowKind.DATA, 0, null,
                new Object[]{nonNull(exc.title()), nonNull(exc.type()), exc.fromDate() + " .. " + exc.toDate(), fmt(exc.totalDebit()), fmt(exc.totalCredit()), fmt(exc.totalAmount())},
                null, null, null, null, null, null, null, null, null, "EMPTY", exc.type(), exc.fromDate(), exc.toDate(), false,
                safe(exc.totalDebit()), safe(exc.totalCredit()), safe(exc.totalAmount()), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
            ));
        }

        String summary = nonNull(exc.title()) + " | " + exc.rows().size() + " exception(s) | Total: \u20B9 " + fmt(exc.totalAmount());
        return new FinancialTable(headers, rows, summary, false, "NONE");
    }

    // =========================================================================
    // Exact BigDecimal Visible Grand Total & Selected Sum Recalculation (Alt+R)
    // =========================================================================

    /**
     * Recomputes exact {@link BigDecimal} grand totals strictly across currently visible rows,
     * deduplicating nested parent/child rows so hiding either a parent group or a child ledger
     * produces accurate visible subtotals without double-counting.
     */
    public static Object[] buildGrandTotalRowForVisible(
        String[] headers,
        List<FinancialRow> visibleRows,
        String strategy
    ) {
        Object[] footer = new Object[headers.length];
        for (int i = 0; i < footer.length; i++) {
            footer[i] = "";
        }
        footer[0] = "Grand Total (Visible)";

        List<FinancialRow> topContributing = deduplicateHierarchyForTotals(visibleRows);
        BigDecimal sumA = BigDecimal.ZERO;
        BigDecimal sumB = BigDecimal.ZERO;
        BigDecimal sumC = BigDecimal.ZERO;
        BigDecimal sumD = BigDecimal.ZERO;
        BigDecimal sumE = BigDecimal.ZERO;
        BigDecimal sumF = BigDecimal.ZERO;
        int maxComp = 0;
        for (FinancialRow r : topContributing) {
            sumA = sumA.add(safe(r.numA()));
            sumB = sumB.add(safe(r.numB()));
            sumC = sumC.add(safe(r.numC()));
            sumD = sumD.add(safe(r.numD()));
            sumE = sumE.add(safe(r.numE()));
            sumF = sumF.add(safe(r.numF()));
            maxComp = Math.max(maxComp, r.comparativeValues().size());
        }
        BigDecimal[] compSums = new BigDecimal[maxComp];
        for (int i = 0; i < maxComp; i++) {
            compSums[i] = BigDecimal.ZERO;
        }
        for (FinancialRow r : topContributing) {
            for (int i = 0; i < r.comparativeValues().size(); i++) {
                compSums[i] = compSums[i].add(safe(r.comparativeValues().get(i)));
            }
        }

        if ("TRIAL_BALANCE".equals(strategy)) {
            int col = 1;
            for (int h = 1; h < headers.length; h++) {
                String hdr = headers[h];
                if (hdr.startsWith("Opening Dr")) {
                    footer[h] = fmt(sumA);
                } else if (hdr.startsWith("Opening Cr")) {
                    footer[h] = fmt(sumB);
                } else if (hdr.startsWith("Transactions Dr")) {
                    footer[h] = fmt(sumC);
                } else if (hdr.startsWith("Transactions Cr")) {
                    footer[h] = fmt(sumD);
                } else if (hdr.startsWith("Closing Dr")) {
                    footer[h] = fmt(sumE);
                } else if (hdr.startsWith("Closing Cr")) {
                    footer[h] = fmt(sumF);
                } else {
                    int compIdx = h - (headers.length - maxComp);
                    if (compIdx >= 0 && compIdx < compSums.length) {
                        footer[h] = fmt(compSums[compIdx]);
                    }
                }
                col++;
            }
            return footer;
        }

        if ("BALANCE_SHEET".equals(strategy) || "PNL".equals(strategy)
            || "ACCOUNT_BOOK".equals(strategy) || "COST_CENTRES".equals(strategy)) {
            if (headers.length > 3) {
                footer[3] = fmt(sumA);
            }
            if (headers.length > 4) {
                footer[4] = fmt(sumB);
            }
            if (headers.length > 5) {
                footer[5] = fmt("BALANCE_SHEET".equals(strategy) ? sumB.subtract(sumA) : sumC);
            }
            int compStart = headers.length - maxComp;
            for (int i = 0; i < maxComp; i++) {
                if (compStart + i >= 6 && compStart + i < headers.length) {
                    footer[compStart + i] = fmt(compSums[i]);
                }
            }
            return footer;
        }

        if ("AGEING".equals(strategy)) {
            if (headers.length > 3) {
                footer[3] = fmt(sumA);
            }
            if (headers.length > 5) {
                footer[5] = fmt(sumB);
            }
            int compStart = headers.length - maxComp;
            for (int i = 0; i < maxComp; i++) {
                if (compStart + i >= 6 && compStart + i < headers.length) {
                    footer[compStart + i] = fmt(compSums[i]);
                }
            }
            return footer;
        }

        if (headers.length > 3) {
            footer[3] = fmt(sumA);
        }
        if (headers.length > 4) {
            footer[4] = fmt(sumB);
        }
        if (headers.length > 5) {
            footer[5] = fmt(sumC);
        }
        return footer;
    }

    public static BigDecimal computeSelectedRowsTotal(List<FinancialRow> visibleRows, Set<String> selectedKeys) {
        if (visibleRows == null || selectedKeys == null || selectedKeys.isEmpty()) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal total = BigDecimal.ZERO;
        for (FinancialRow row : visibleRows) {
            if (selectedKeys.contains(row.rowKey())) {
                BigDecimal val = row.numE().signum() != 0 || row.numF().signum() != 0
                    ? row.numE().add(row.numF())
                    : (row.numA().signum() != 0 || row.numB().signum() != 0
                        ? row.numA().add(row.numB())
                        : row.numC());
                total = total.add(val);
            }
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    private static List<FinancialRow> deduplicateHierarchyForTotals(List<FinancialRow> visibleRows) {
        Set<String> presentKeys = new LinkedHashSet<>();
        for (FinancialRow r : visibleRows) {
            if (r.isDataOrGroup()) {
                presentKeys.add(r.rowKey());
            }
        }
        // Check which parents have visible children: if a parent has visible children, sum children
        // (so hiding one child reduces the visible total accurately!). Otherwise sum the parent itself!
        Set<String> parentsWithVisibleChildren = new LinkedHashSet<>();
        for (FinancialRow r : visibleRows) {
            if (r.isDataOrGroup() && r.parentRowKey() != null && presentKeys.contains(r.parentRowKey())) {
                parentsWithVisibleChildren.add(r.parentRowKey());
            }
        }
        List<FinancialRow> contributing = new ArrayList<>();
        for (FinancialRow r : visibleRows) {
            if (!r.isDataOrGroup()) {
                continue;
            }
            if (parentsWithVisibleChildren.contains(r.rowKey())) {
                continue;
            }
            contributing.add(r);
        }
        return contributing;
    }

    // =========================================================================
    // Internal Statement Flattening & Exact BigDecimal Formatting Helpers
    // =========================================================================

    private record FlatStatementNode(
        String rowKey,
        String parentKey,
        int depth,
        String name,
        String code,
        BigDecimal amount,
        UUID groupId,
        UUID ledgerId,
        String targetRoute,
        boolean expandable,
        boolean expanded,
        BigDecimal pctOfSales
    ) {
    }

    private static void flattenStatementLines(
        String prefix,
        List<FinancialReportDtos.FinancialStatementLineDto> lines,
        int depth,
        String parentKey,
        boolean detailedMode,
        Set<String> explodedRowKeys,
        List<FlatStatementNode> out
    ) {
        if (lines == null) {
            return;
        }
        for (int i = 0; i < lines.size(); i++) {
            FinancialReportDtos.FinancialStatementLineDto line = lines.get(i);
            String key = statementLineKey(prefix, line, i);
            boolean hasChildren = !line.children().isEmpty();
            boolean expanded = hasChildren && (detailedMode || explodedRowKeys.contains(key));
            String route = resolveStatementLineTargetRoute(line);
            out.add(new FlatStatementNode(
                key, parentKey, depth, nonNull(line.name()), line.code(),
                safe(line.amount()), line.groupId(), line.ledgerId(), route,
                hasChildren, expanded, line.pctOfSales()
            ));
            if (expanded) {
                flattenStatementLines(prefix, line.children(), depth + 1, key, detailedMode, explodedRowKeys, out);
            }
        }
    }

    private static String resolveStatementLineTargetRoute(FinancialReportDtos.FinancialStatementLineDto line) {
        String nm = nonNull(line.name()).toLowerCase(Locale.ROOT);
        if (nm.contains("opening stock") || nm.contains("closing stock") || nm.contains("stock-in-hand")) {
            return "REPORT:STOCK_SUMMARY";
        }
        if (nm.contains("profit & loss")) {
            return "REPORT:PROFIT_AND_LOSS";
        }
        if (line.ledgerId() != null) {
            return "BOOK:LEDGER_VOUCHERS";
        }
        if (line.groupId() != null) {
            return "BOOK:GROUP_SUMMARY";
        }
        return null;
    }

    private static String statementLineKey(String prefix, FinancialReportDtos.FinancialStatementLineDto line, int idx) {
        if (line.groupId() != null) {
            return prefix + ":G:" + line.groupId();
        }
        if (line.ledgerId() != null) {
            return prefix + ":L:" + line.ledgerId();
        }
        if (line.id() != null && !line.id().isBlank()) {
            return prefix + ":ID:" + line.id();
        }
        return prefix + ":N:" + nonNull(line.name()) + ":" + idx;
    }

    private static void indexStatementLines(
        String prefix,
        List<FinancialReportDtos.FinancialStatementLineDto> lines,
        Map<String, BigDecimal> out
    ) {
        if (lines == null) {
            return;
        }
        for (int i = 0; i < lines.size(); i++) {
            FinancialReportDtos.FinancialStatementLineDto line = lines.get(i);
            out.put(statementLineKey(prefix, line, i), safe(line.amount()));
            indexStatementLines(prefix, line.children(), out);
        }
    }

    private static boolean containsName(List<FlatStatementNode> nodes, String needle) {
        String lower = needle.toLowerCase(Locale.ROOT);
        for (FlatStatementNode n : nodes) {
            if (n.name().toLowerCase(Locale.ROOT).contains(lower)) {
                return true;
            }
        }
        return false;
    }

    private static String formatFlatLabel(FlatStatementNode node) {
        String indent = "  ".repeat(Math.max(0, node.depth()));
        String marker = node.expandable() ? (node.expanded() ? "[-] " : "[+] ") : "";
        return indent + marker + node.name();
    }

    private static FinancialRow sectionHeaderRow(String key, String title, int colCount) {
        Object[] cells = new Object[Math.max(1, colCount)];
        cells[0] = "=== " + title + " ===";
        for (int i = 1; i < cells.length; i++) {
            cells[i] = "";
        }
        return new FinancialRow(
            key, RowKind.SECTION_HEADER, 0, null, cells,
            null, null, null, null, null, null, null, null,
            null, "SECTION", key, null, null, false,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of()
        );
    }

    private static BigDecimal pct(BigDecimal part, BigDecimal total) {
        BigDecimal p = safe(part);
        BigDecimal t = safe(total);
        if (t.signum() == 0) {
            return ZERO;
        }
        return p.multiply(ONE_HUNDRED).divide(t, 2, RoundingMode.HALF_UP);
    }

    private static List<BigDecimal> zeroList(int count) {
        List<BigDecimal> list = new ArrayList<>(Math.max(0, count));
        for (int i = 0; i < count; i++) {
            list.add(BigDecimal.ZERO);
        }
        return list;
    }

    public static BigDecimal safe(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    public static String fmt(BigDecimal value) {
        return value == null ? "0.00" : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }

    private static String strVal(Object value, String fallback) {
        if (value == null) {
            return fallback == null ? "" : fallback;
        }
        String s = String.valueOf(value).trim();
        return s.isEmpty() ? (fallback == null ? "" : fallback) : s;
    }

    private static String strFirst(Map<String, Object> map, String primary, String secondary, String fallback) {
        Object v = map.get(primary);
        if (v != null && !String.valueOf(v).trim().isEmpty()) {
            return String.valueOf(v).trim();
        }
        Object v2 = map.get(secondary);
        if (v2 != null && !String.valueOf(v2).trim().isEmpty()) {
            return String.valueOf(v2).trim();
        }
        return fallback == null ? "" : fallback;
    }

    private static long longVal(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof Number num) {
            return num.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    private static BigDecimal parseDec(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        try {
            return new BigDecimal(String.valueOf(value).trim().replace(",", ""));
        } catch (NumberFormatException ex) {
            return BigDecimal.ZERO;
        }
    }

    private static UUID parseUuid(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof UUID u) {
            return u;
        }
        try {
            return UUID.fromString(String.valueOf(value).trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static LocalDate parseDate(Object value, LocalDate fallback) {
        if (value == null) {
            return fallback;
        }
        if (value instanceof LocalDate ld) {
            return ld;
        }
        try {
            return LocalDate.parse(String.valueOf(value).trim());
        } catch (Exception ex) {
            return fallback;
        }
    }
}
