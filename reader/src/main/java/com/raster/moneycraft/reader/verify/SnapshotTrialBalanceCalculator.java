package com.raster.moneycraft.reader.verify;

import com.raster.moneycraft.reader.model.LedgerBalanceSummary;
import com.raster.moneycraft.reader.model.RawGroup;
import com.raster.moneycraft.reader.model.RawInventoryLine;
import com.raster.moneycraft.reader.model.RawLedger;
import com.raster.moneycraft.reader.model.RawStockItem;
import com.raster.moneycraft.reader.model.RawVoucher;
import com.raster.moneycraft.reader.model.RawVoucherLine;
import com.raster.moneycraft.reader.model.RawVoucherType;
import com.raster.moneycraft.reader.model.ReconciliationSummary;
import com.raster.moneycraft.reader.model.TrialBalanceLine;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Computes exact fixed-point double-entry turnover, ledger & top-group Trial Balance,
 * perpetual Avg. Cost / FIFO closing stock (with Purchase Return Debit Note cost-layer reversal),
 * Gross Profit, and Net Profit using BigDecimal exclusively.
 */
public final class SnapshotTrialBalanceCalculator {

    private static final BigDecimal ZERO_2DP = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
    private static final int RATE_COMPARE_SCALE = 6;

    public ReconciliationSummary calculate(
            List<RawGroup> groups,
            List<RawLedger> ledgers,
            List<RawVoucherType> voucherTypes,
            List<RawStockItem> stockItems,
            List<RawVoucher> vouchers,
            boolean shadowCommitVerified) {
        Map<String, RawGroup> groupsByName = new HashMap<>();
        for (RawGroup g : groups) {
            groupsByName.put(g.name(), g);
        }

        Map<String, LedgerAccumulator> accumulators = new LinkedHashMap<>();
        for (RawLedger ledger : ledgers) {
            accumulators.put(
                    ledger.name(),
                    new LedgerAccumulator(ledger.name(), ledger.parentGroupName(), scale2(ledger.openingBalanceSigned())));
        }

        int postedVoucherCount = 0;
        int deletedVoucherCount = 0;
        int cancelledVoucherCount = 0;
        int optionalVoucherCount = 0;
        boolean allVouchersBalanced = true;
        BigDecimal grossDebitTurnover = ZERO_2DP;
        BigDecimal grossCreditTurnover = ZERO_2DP;

        for (RawVoucher voucher : vouchers) {
            if (voucher.deleted()) {
                deletedVoucherCount++;
                continue;
            }
            if (voucher.cancelled()) {
                cancelledVoucherCount++;
                continue;
            }
            if (voucher.optional()) {
                optionalVoucherCount++;
                continue;
            }
            if (voucher.ledgerLines().isEmpty()) {
                continue;
            }

            postedVoucherCount++;
            BigDecimal voucherDr = ZERO_2DP;
            BigDecimal voucherCr = ZERO_2DP;

            for (RawVoucherLine line : voucher.ledgerLines()) {
                BigDecimal signed = scale2(line.amountSigned());
                LedgerAccumulator acc = accumulators.computeIfAbsent(
                        line.ledgerName(),
                        lname -> new LedgerAccumulator(lname, "Suspense A/c", ZERO_2DP));
                if (signed.signum() < 0) {
                    BigDecimal dr = signed.negate();
                    voucherDr = voucherDr.add(dr);
                    grossDebitTurnover = grossDebitTurnover.add(dr);
                    acc.debitTurnover = acc.debitTurnover.add(dr);
                } else if (signed.signum() > 0) {
                    voucherCr = voucherCr.add(signed);
                    grossCreditTurnover = grossCreditTurnover.add(signed);
                    acc.creditTurnover = acc.creditTurnover.add(signed);
                }
            }

            if (voucherDr.compareTo(voucherCr) != 0 || voucherDr.signum() <= 0) {
                allVouchersBalanced = false;
            }
        }

        List<TrialBalanceLine> tbLines = new ArrayList<>();
        Map<String, LedgerBalanceSummary> ledgerBalances = new LinkedHashMap<>();
        BigDecimal netTbDebit = ZERO_2DP;
        BigDecimal netTbCredit = ZERO_2DP;
        Map<String, BigDecimal> topGroupSignedTotals = new HashMap<>();

        BigDecimal directTradingNetSigned = ZERO_2DP;
        BigDecimal indirectRevenueNetSigned = ZERO_2DP;
        BigDecimal openingStockTotal = ZERO_2DP;

        List<LedgerAccumulator> sortedAccumulators = new ArrayList<>(accumulators.values());
        sortedAccumulators.sort(Comparator.comparing(a -> a.ledgerName));

        for (LedgerAccumulator acc : sortedAccumulators) {
            BigDecimal openingDr = acc.openingSigned.signum() < 0 ? acc.openingSigned.negate() : ZERO_2DP;
            BigDecimal openingCr = acc.openingSigned.signum() > 0 ? acc.openingSigned : ZERO_2DP;
            BigDecimal closingSigned = acc.openingSigned
                    .subtract(acc.debitTurnover)
                    .add(acc.creditTurnover);
            BigDecimal closingDr = closingSigned.signum() < 0 ? closingSigned.negate() : ZERO_2DP;
            BigDecimal closingCr = closingSigned.signum() > 0 ? closingSigned : ZERO_2DP;

            netTbDebit = netTbDebit.add(closingDr);
            netTbCredit = netTbCredit.add(closingCr);

            tbLines.add(new TrialBalanceLine(
                    acc.ledgerName,
                    acc.parentGroupName,
                    acc.openingSigned,
                    acc.debitTurnover,
                    acc.creditTurnover,
                    closingDr,
                    closingCr,
                    closingSigned));

            ledgerBalances.put(
                    acc.ledgerName,
                    new LedgerBalanceSummary(
                            acc.ledgerName,
                            acc.parentGroupName,
                            openingDr,
                            openingCr,
                            acc.debitTurnover,
                            acc.creditTurnover,
                            closingDr,
                            closingCr));

            RawGroup topGroup = resolveTopGroup(acc.parentGroupName, groupsByName);
            String topGroupName = topGroup != null ? topGroup.name() : acc.parentGroupName;
            topGroupSignedTotals.merge(topGroupName, closingSigned, BigDecimal::add);

            if ("Stock-in-Hand".equals(acc.parentGroupName) && acc.openingSigned.signum() < 0) {
                openingStockTotal = openingStockTotal.add(acc.openingSigned.negate());
            }

            if (topGroup != null && topGroup.revenue()) {
                if (topGroup.affectsGrossProfit()) {
                    directTradingNetSigned = directTradingNetSigned.add(closingSigned);
                } else {
                    indirectRevenueNetSigned = indirectRevenueNetSigned.add(closingSigned);
                }
            }
        }

        BigDecimal topGroupDr = ZERO_2DP;
        BigDecimal topGroupCr = ZERO_2DP;
        for (BigDecimal grpSigned : topGroupSignedTotals.values()) {
            if (grpSigned.signum() < 0) {
                topGroupDr = topGroupDr.add(grpSigned.negate());
            } else if (grpSigned.signum() > 0) {
                topGroupCr = topGroupCr.add(grpSigned);
            }
        }

        for (RawStockItem item : stockItems) {
            if (item.openingValueSigned().signum() != 0) {
                openingStockTotal = openingStockTotal.add(item.openingValueSigned().abs());
            }
        }

        BigDecimal closingStockValue = computeClosingStockValue(stockItems, voucherTypes, vouchers);
        BigDecimal grossProfit = scale2(directTradingNetSigned.add(closingStockValue).subtract(openingStockTotal));
        BigDecimal netProfit = scale2(grossProfit.add(indirectRevenueNetSigned));

        boolean tbReconciled = allVouchersBalanced
                && grossDebitTurnover.compareTo(grossCreditTurnover) == 0
                && netTbDebit.compareTo(netTbCredit) == 0
                && topGroupDr.compareTo(topGroupCr) == 0;

        return new ReconciliationSummary(
                groups.size(),
                ledgers.size(),
                voucherTypes.size(),
                postedVoucherCount,
                deletedVoucherCount,
                cancelledVoucherCount,
                optionalVoucherCount,
                grossDebitTurnover,
                grossCreditTurnover,
                netTbDebit,
                netTbCredit,
                topGroupDr,
                topGroupCr,
                closingStockValue,
                grossProfit,
                netProfit,
                shadowCommitVerified,
                allVouchersBalanced,
                tbReconciled,
                tbLines,
                ledgerBalances);
    }

    private static RawGroup resolveTopGroup(String groupName, Map<String, RawGroup> groupsByName) {
        if (groupName == null || "Primary".equals(groupName)) {
            return null;
        }
        RawGroup current = groupsByName.get(groupName);
        int safety = 0;
        while (current != null && !"Primary".equals(current.parentName()) && safety < 32) {
            RawGroup parent = groupsByName.get(current.parentName());
            if (parent == null) {
                break;
            }
            current = parent;
            safety++;
        }
        return current;
    }

    private static BigDecimal computeClosingStockValue(
            List<RawStockItem> stockItems,
            List<RawVoucherType> voucherTypes,
            List<RawVoucher> vouchers) {
        Map<String, RawStockItem> itemsByName = new HashMap<>();
        for (RawStockItem item : stockItems) {
            itemsByName.put(item.name(), item);
        }

        Map<String, String> voucherTypeParentsByLower = new HashMap<>();
        if (voucherTypes != null) {
            for (RawVoucherType vt : voucherTypes) {
                if (vt.name() != null && !vt.name().isBlank() && vt.parentName() != null && !vt.parentName().isBlank()) {
                    voucherTypeParentsByLower.put(vt.name().trim().toLowerCase(Locale.ROOT), vt.parentName().trim());
                }
            }
        }

        List<StockMovement> movements = new ArrayList<>();
        for (RawVoucher v : vouchers) {
            if (v.deleted() || v.cancelled() || v.optional() || v.inventoryLines().isEmpty()) {
                continue;
            }
            LocalDate sortDate = v.date() != null ? v.date() : LocalDate.MIN;
            boolean purchaseReturnVoucher = isPurchaseReturnVoucher(v, voucherTypeParentsByLower);
            List<RawInventoryLine> lines = v.inventoryLines();
            for (int i = 0; i < lines.size(); i++) {
                RawInventoryLine inv = lines.get(i);
                int inwardPriority = inv.deemedPositive() ? 0 : 1;
                boolean isPurchaseReturn = purchaseReturnVoucher && !inv.deemedPositive();
                movements.add(new StockMovement(sortDate, inwardPriority, v.masterId(), i, v, inv, isPurchaseReturn));
            }
        }
        if (movements.isEmpty() && stockItems.isEmpty()) {
            return ZERO_2DP;
        }

        movements.sort(Comparator
                .comparing(StockMovement::date)
                .thenComparingInt(StockMovement::inwardPriority)
                .thenComparingInt(StockMovement::masterId)
                .thenComparingInt(StockMovement::lineIndex));

        Map<String, ItemValuationState> states = new LinkedHashMap<>();
        for (RawStockItem item : stockItems) {
            states.put(
                    item.name(),
                    new ItemValuationState(item.costingMethod(), item.openingQty(), item.openingValueSigned().abs()));
        }

        for (StockMovement movement : movements) {
            RawVoucher v = movement.voucher();
            RawInventoryLine inv = movement.line();
            RawStockItem meta = itemsByName.get(inv.stockItemName());
            String method = meta != null ? meta.costingMethod() : "Avg. Cost";
            ItemValuationState state = states.computeIfAbsent(
                    inv.stockItemName(),
                    k -> new ItemValuationState(method, BigDecimal.ZERO, BigDecimal.ZERO));

            BigDecimal qty = inv.actualQty().signum() > 0 ? inv.actualQty() : inv.billedQty();
            if (qty.signum() <= 0) {
                continue;
            }
            if (inv.deemedPositive()) {
                BigDecimal inwardValue = inv.amountSigned().abs();
                if (inwardValue.signum() == 0 && inv.ratePerUnit().signum() > 0) {
                    inwardValue = qty.multiply(inv.ratePerUnit(), MathContext.DECIMAL128);
                }
                state.recordInward(
                        qty,
                        inwardValue,
                        v.partyLedgerName(),
                        v.voucherNumber(),
                        v.reference(),
                        inv.batchName(),
                        inv.godownName());
            } else if (movement.purchaseReturn()) {
                BigDecimal returnValue = inv.amountSigned().abs();
                if (returnValue.signum() == 0 && inv.ratePerUnit().signum() > 0) {
                    returnValue = qty.multiply(inv.ratePerUnit(), MathContext.DECIMAL128);
                }
                state.recordPurchaseReturn(
                        qty,
                        returnValue,
                        inv.ratePerUnit(),
                        v.partyLedgerName(),
                        v.reference(),
                        inv.batchName(),
                        inv.godownName());
            } else {
                state.recordOutward(qty);
            }
        }

        BigDecimal totalClosing = ZERO_2DP;
        for (ItemValuationState state : states.values()) {
            totalClosing = totalClosing.add(state.closingValueRounded());
        }
        return totalClosing;
    }

    private static boolean isPurchaseReturnVoucher(
            RawVoucher voucher,
            Map<String, String> voucherTypeParentsByLower) {
        String current = voucher.voucherTypeName();
        int safety = 0;
        while (current != null && !current.isBlank() && safety < 16) {
            String lower = current.trim().toLowerCase(Locale.ROOT);
            if ("debit note".equals(lower)
                    || "purchase return".equals(lower)
                    || "rejections out".equals(lower)
                    || lower.contains("debit note")
                    || lower.contains("purchase return")) {
                return true;
            }
            String parent = voucherTypeParentsByLower.get(lower);
            if (parent == null || parent.equalsIgnoreCase(current)) {
                break;
            }
            current = parent;
            safety++;
        }
        return false;
    }

    private static boolean equalsIgnoreCaseNonBlank(String a, String b) {
        return a != null && !a.isBlank() && b != null && !b.isBlank()
                && a.trim().equalsIgnoreCase(b.trim());
    }

    private static boolean isSpecificBatch(String batchName) {
        return batchName != null
                && !batchName.isBlank()
                && !"Primary Batch".equalsIgnoreCase(batchName.trim());
    }

    private static BigDecimal scale2(BigDecimal val) {
        if (val == null) {
            return ZERO_2DP;
        }
        return val.setScale(2, RoundingMode.HALF_UP);
    }

    private record StockMovement(
            LocalDate date,
            int inwardPriority,
            int masterId,
            int lineIndex,
            RawVoucher voucher,
            RawInventoryLine line,
            boolean purchaseReturn
    ) {
    }

    private static final class LedgerAccumulator {
        private final String ledgerName;
        private final String parentGroupName;
        private final BigDecimal openingSigned;
        private BigDecimal debitTurnover = ZERO_2DP;
        private BigDecimal creditTurnover = ZERO_2DP;

        LedgerAccumulator(String ledgerName, String parentGroupName, BigDecimal openingSigned) {
            this.ledgerName = ledgerName;
            this.parentGroupName = parentGroupName;
            this.openingSigned = openingSigned;
        }
    }

    private static final class ItemValuationState {
        private final boolean fifo;
        private BigDecimal avgPoolQty = BigDecimal.ZERO;
        private BigDecimal avgPoolValue = BigDecimal.ZERO;
        private final List<FifoLot> fifoLots = new ArrayList<>();

        ItemValuationState(String costingMethod, BigDecimal openingQty, BigDecimal openingValue) {
            this.fifo = costingMethod != null && costingMethod.toUpperCase(Locale.ROOT).contains("FIFO");
            if (openingQty.signum() > 0) {
                recordInward(openingQty, openingValue, "", "", "", "", "");
            }
        }

        void recordInward(
                BigDecimal qty,
                BigDecimal value,
                String partyLedgerName,
                String voucherNumber,
                String reference,
                String batchName,
                String godownName) {
            if (fifo) {
                BigDecimal unitCost = value.divide(qty, MathContext.DECIMAL128);
                fifoLots.add(new FifoLot(
                        partyLedgerName,
                        voucherNumber,
                        reference,
                        batchName,
                        godownName,
                        qty,
                        value,
                        unitCost));
            } else {
                avgPoolQty = avgPoolQty.add(qty, MathContext.DECIMAL128);
                avgPoolValue = avgPoolValue.add(value, MathContext.DECIMAL128);
            }
        }

        void recordPurchaseReturn(
                BigDecimal qty,
                BigDecimal returnValue,
                BigDecimal explicitUnitRate,
                String partyLedgerName,
                String reference,
                String batchName,
                String godownName) {
            if (!fifo) {
                if (avgPoolQty.compareTo(qty) <= 0) {
                    avgPoolQty = BigDecimal.ZERO;
                    avgPoolValue = BigDecimal.ZERO;
                } else {
                    BigDecimal deduction = returnValue.signum() > 0
                            ? returnValue
                            : qty.multiply(avgPoolValue.divide(avgPoolQty, MathContext.DECIMAL128), MathContext.DECIMAL128);
                    avgPoolQty = avgPoolQty.subtract(qty, MathContext.DECIMAL128);
                    avgPoolValue = avgPoolValue.subtract(deduction, MathContext.DECIMAL128);
                    if (avgPoolValue.signum() < 0) {
                        avgPoolValue = BigDecimal.ZERO;
                    }
                }
                return;
            }

            BigDecimal returnUnitRate = null;
            if (returnValue.signum() > 0 && qty.signum() > 0) {
                returnUnitRate = returnValue.divide(qty, MathContext.DECIMAL128)
                        .setScale(RATE_COMPARE_SCALE, RoundingMode.HALF_UP);
            } else if (explicitUnitRate != null && explicitUnitRate.signum() > 0) {
                returnUnitRate = explicitUnitRate.setScale(RATE_COMPARE_SCALE, RoundingMode.HALF_UP);
            }

            BigDecimal remaining = qty;

            // Pass 1: Match original supplier invoice / voucher number reference (same party first, then any)
            if (reference != null && !reference.isBlank()) {
                for (int pass = 0; pass < 2 && remaining.signum() > 0; pass++) {
                    boolean requireSameParty = pass == 0 && partyLedgerName != null && !partyLedgerName.isBlank();
                    for (int i = fifoLots.size() - 1; i >= 0 && remaining.signum() > 0; i--) {
                        FifoLot lot = fifoLots.get(i);
                        if (lot.qtyRemaining.signum() <= 0) {
                            continue;
                        }
                        if (requireSameParty && !equalsIgnoreCaseNonBlank(partyLedgerName, lot.partyLedgerName)) {
                            continue;
                        }
                        if (equalsIgnoreCaseNonBlank(reference, lot.reference)
                                || equalsIgnoreCaseNonBlank(reference, lot.voucherNumber)) {
                            remaining = deductFromLot(lot, remaining, returnValue, qty);
                        }
                    }
                }
            }

            // Pass 2: Match explicit non-default batch (same godown first, then any)
            if (remaining.signum() > 0 && isSpecificBatch(batchName)) {
                for (int pass = 0; pass < 2 && remaining.signum() > 0; pass++) {
                    boolean requireSameGodown = pass == 0 && godownName != null && !godownName.isBlank();
                    for (int i = fifoLots.size() - 1; i >= 0 && remaining.signum() > 0; i--) {
                        FifoLot lot = fifoLots.get(i);
                        if (lot.qtyRemaining.signum() <= 0) {
                            continue;
                        }
                        if (requireSameGodown && !equalsIgnoreCaseNonBlank(godownName, lot.godownName)) {
                            continue;
                        }
                        if (equalsIgnoreCaseNonBlank(batchName, lot.batchName)) {
                            remaining = deductFromLot(lot, remaining, returnValue, qty);
                        }
                    }
                }
            }

            // Pass 3 & 4: Match same supplier + matching unit cost, then matching unit cost across inward lots
            if (remaining.signum() > 0 && returnUnitRate != null) {
                for (int pass = 0; pass < 2 && remaining.signum() > 0; pass++) {
                    boolean requireSameParty = pass == 0 && partyLedgerName != null && !partyLedgerName.isBlank();
                    for (int i = fifoLots.size() - 1; i >= 0 && remaining.signum() > 0; i--) {
                        FifoLot lot = fifoLots.get(i);
                        if (lot.qtyRemaining.signum() <= 0) {
                            continue;
                        }
                        if (requireSameParty && !equalsIgnoreCaseNonBlank(partyLedgerName, lot.partyLedgerName)) {
                            continue;
                        }
                        BigDecimal lotUnit = lot.unitCost.setScale(RATE_COMPARE_SCALE, RoundingMode.HALF_UP);
                        if (lotUnit.compareTo(returnUnitRate) == 0) {
                            remaining = deductFromLot(lot, remaining, returnValue, qty);
                        }
                    }
                }
            }

            // Pass 5: Same supplier latest inward lot
            if (remaining.signum() > 0 && partyLedgerName != null && !partyLedgerName.isBlank()) {
                for (int i = fifoLots.size() - 1; i >= 0 && remaining.signum() > 0; i--) {
                    FifoLot lot = fifoLots.get(i);
                    if (lot.qtyRemaining.signum() > 0
                            && equalsIgnoreCaseNonBlank(partyLedgerName, lot.partyLedgerName)) {
                        remaining = deductFromLot(lot, remaining, returnValue, qty);
                    }
                }
            }

            // Pass 6: Fallback adjusts latest available inward lot(s) rather than oldest FIFO lot
            for (int i = fifoLots.size() - 1; i >= 0 && remaining.signum() > 0; i--) {
                FifoLot lot = fifoLots.get(i);
                if (lot.qtyRemaining.signum() > 0) {
                    remaining = deductFromLot(lot, remaining, returnValue, qty);
                }
            }

            fifoLots.removeIf(lot -> lot.qtyRemaining.signum() <= 0);
        }

        private BigDecimal deductFromLot(
                FifoLot lot,
                BigDecimal remainingReturnQty,
                BigDecimal totalReturnValue,
                BigDecimal totalReturnQty) {
            BigDecimal take = remainingReturnQty.min(lot.qtyRemaining);
            BigDecimal takeVal = totalReturnValue.signum() > 0 && totalReturnQty.signum() > 0
                    ? totalReturnValue.multiply(take, MathContext.DECIMAL128)
                            .divide(totalReturnQty, MathContext.DECIMAL128)
                    : take.multiply(lot.unitCost, MathContext.DECIMAL128);
            lot.qtyRemaining = lot.qtyRemaining.subtract(take, MathContext.DECIMAL128);
            if (lot.qtyRemaining.signum() <= 0) {
                lot.qtyRemaining = BigDecimal.ZERO;
                lot.valueRemaining = BigDecimal.ZERO;
            } else {
                lot.valueRemaining = lot.valueRemaining.subtract(takeVal, MathContext.DECIMAL128);
                if (lot.valueRemaining.signum() < 0) {
                    lot.valueRemaining = BigDecimal.ZERO;
                }
                lot.unitCost = lot.valueRemaining.divide(lot.qtyRemaining, MathContext.DECIMAL128);
            }
            return remainingReturnQty.subtract(take, MathContext.DECIMAL128);
        }

        void recordOutward(BigDecimal qty) {
            if (fifo) {
                BigDecimal remainingToIssue = qty;
                int index = 0;
                while (remainingToIssue.signum() > 0 && index < fifoLots.size()) {
                    FifoLot head = fifoLots.get(index);
                    if (head.qtyRemaining.compareTo(remainingToIssue) <= 0) {
                        remainingToIssue = remainingToIssue.subtract(head.qtyRemaining, MathContext.DECIMAL128);
                        head.qtyRemaining = BigDecimal.ZERO;
                        head.valueRemaining = BigDecimal.ZERO;
                        index++;
                    } else {
                        head.qtyRemaining = head.qtyRemaining.subtract(remainingToIssue, MathContext.DECIMAL128);
                        head.valueRemaining = head.qtyRemaining.multiply(head.unitCost, MathContext.DECIMAL128);
                        remainingToIssue = BigDecimal.ZERO;
                    }
                }
                if (index > 0) {
                    fifoLots.subList(0, index).clear();
                }
            } else {
                if (avgPoolQty.compareTo(qty) <= 0) {
                    avgPoolQty = BigDecimal.ZERO;
                    avgPoolValue = BigDecimal.ZERO;
                } else {
                    BigDecimal avgCost = avgPoolValue.divide(avgPoolQty, MathContext.DECIMAL128);
                    avgPoolQty = avgPoolQty.subtract(qty, MathContext.DECIMAL128);
                    avgPoolValue = avgPoolQty.multiply(avgCost, MathContext.DECIMAL128);
                }
            }
        }

        BigDecimal closingValueRounded() {
            if (fifo) {
                BigDecimal sum = BigDecimal.ZERO;
                for (FifoLot lot : fifoLots) {
                    if (lot.qtyRemaining.signum() > 0) {
                        sum = sum.add(lot.valueRemaining, MathContext.DECIMAL128);
                    }
                }
                return sum.setScale(2, RoundingMode.HALF_UP);
            }
            if (avgPoolQty.signum() <= 0) {
                return ZERO_2DP;
            }
            return avgPoolValue.setScale(2, RoundingMode.HALF_UP);
        }
    }

    private static final class FifoLot {
        private final String partyLedgerName;
        private final String voucherNumber;
        private final String reference;
        private final String batchName;
        private final String godownName;
        private BigDecimal qtyRemaining;
        private BigDecimal valueRemaining;
        private BigDecimal unitCost;

        FifoLot(
                String partyLedgerName,
                String voucherNumber,
                String reference,
                String batchName,
                String godownName,
                BigDecimal qtyRemaining,
                BigDecimal valueRemaining,
                BigDecimal unitCost) {
            this.partyLedgerName = partyLedgerName == null ? "" : partyLedgerName;
            this.voucherNumber = voucherNumber == null ? "" : voucherNumber;
            this.reference = reference == null ? "" : reference;
            this.batchName = batchName == null ? "" : batchName;
            this.godownName = godownName == null ? "" : godownName;
            this.qtyRemaining = qtyRemaining;
            this.valueRemaining = valueRemaining;
            this.unitCost = unitCost;
        }
    }
}
