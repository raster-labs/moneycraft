package com.raster.moneycraft.inventory.service;

import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.inventory.dto.SupplyChainReportDtos;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Wave 4 Inventory Reporting & Preview Service covering Physical Stock variance preview
 * (`GAP-W4-SRV-001`), Bills Pending (`GAP-W4-SRV-002`), Stock Item Monthly (`F6`, `GAP-W4-SRV-006`),
 * Inventory Registers, Stock Category Summary, and BOM Cost Estimation (`GAP-W4-SRV-007`).
 */
@Service
public class InventoryReportingService {

    private static final MathContext HIGH_PREC = MathContext.DECIMAL128;
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final DateTimeFormatter MONTH_LABEL_FMT = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);

    private final JdbcTemplate businessJdbcTemplate;
    private final CompanyMasterSequenceHelper sequenceHelper;
    private final RbacAuthorizationService rbacGuard;
    private final ValuationService valuationService;

    public InventoryReportingService(
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        CompanyMasterSequenceHelper sequenceHelper,
        RbacAuthorizationService rbacGuard,
        ValuationService valuationService
    ) {
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.sequenceHelper = sequenceHelper;
        this.rbacGuard = rbacGuard;
        this.valuationService = valuationService;
    }

    // =========================================================================
    // 1. Physical Stock Variance Preview (GAP-W4-SRV-001)
    // =========================================================================

    public SupplyChainReportDtos.PhysicalStockPreviewResponse previewPhysicalStock(
        MoneyCraftPrincipal principal,
        UUID companyId,
        SupplyChainReportDtos.PhysicalStockPreviewRequest request
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        if (request == null || request.lines() == null || request.lines().isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-LINES-REQUIRED",
                "Physical Stock Lines Required",
                "Provide at least one stock item line to preview physical stock variance."
            );
        }

        CompanyMasterSequenceHelper.CompanyCurrencyMeta companyMeta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        int scale = companyMeta.currencyScale();
        LocalDate asOfDate = request.asOfDate() != null ? request.asOfDate() : LocalDate.now();
        UUID defaultGodownId = valuationService.findMainLocationGodownId(companyId);

        Map<UUID, String> godownNames = new HashMap<>();
        businessJdbcTemplate.query(
            "SELECT id, name FROM mc_godown WHERE company_id = ?",
            rs -> {
                godownNames.put(rs.getObject("id", UUID.class), rs.getString("name"));
            },
            companyId
        );

        List<SupplyChainReportDtos.PhysicalStockPreviewLineDto> previewLines = new ArrayList<>(request.lines().size());
        BigDecimal totalVarianceQty = BigDecimal.ZERO;
        BigDecimal totalVarianceValue = BigDecimal.ZERO;

        for (int i = 0; i < request.lines().size(); i++) {
            SupplyChainReportDtos.PhysicalStockPreviewLineInput input = request.lines().get(i);
            if (input == null || input.stockItemId() == null) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-INV-ITEM-REQUIRED",
                    "Stock Item Required",
                    "lines[" + i + "].stockItemId is required."
                );
            }
            ValuationService.ItemValuationMeta item = valuationService.loadSingleItemMeta(companyId, input.stockItemId());
            if (item == null) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-INV-ITEM-NOT-FOUND",
                    "Stock Item Not Found",
                    "Stock item " + input.stockItemId() + " does not exist."
                );
            }
            BigDecimal physicalCounted = ExactMoneyValidator.parseAndValidateBoundedDecimal(
                input.physicalCountedQty(),
                6,
                BigDecimal.ZERO,
                null,
                false,
                "lines[" + i + "].physicalCountedQty"
            );
            UUID godownId = input.godownId() != null ? input.godownId() : defaultGodownId;
            String batchName = input.batchName() == null || input.batchName().isBlank()
                ? "Primary Batch"
                : input.batchName().trim();

            BigDecimal bookQtyBefore = valuationService.computeBatchBookQtyAsOf(
                companyId,
                item.id(),
                godownId,
                batchName,
                asOfDate,
                null
            );
            BigDecimal varianceQty = ValuationService.normalizeQtyScale6(physicalCounted.subtract(bookQtyBefore));
            String direction;
            if (varianceQty.compareTo(BigDecimal.ZERO) > 0) {
                direction = "INWARD";
            } else if (varianceQty.compareTo(BigDecimal.ZERO) < 0) {
                direction = "OUTWARD";
            } else {
                direction = "NONE";
            }

            BigDecimal unitRate = valuationService.resolveUnitCostAsOf(companyId, item, asOfDate, scale);
            BigDecimal varianceValue = varianceQty.multiply(unitRate, HIGH_PREC)
                .setScale(scale, RoundingMode.HALF_UP);
            totalVarianceQty = totalVarianceQty.add(varianceQty);
            totalVarianceValue = totalVarianceValue.add(varianceValue);

            String fmtRate = ExactMoneyValidator.formatExactScale(unitRate, scale);
            previewLines.add(new SupplyChainReportDtos.PhysicalStockPreviewLineDto(
                item.id(),
                item.name(),
                item.baseUomSymbol(),
                godownId,
                godownNames.getOrDefault(godownId, "Main Location"),
                batchName,
                ExactMoneyValidator.formatPlainDecimal(bookQtyBefore),
                ExactMoneyValidator.formatPlainDecimal(physicalCounted),
                ExactMoneyValidator.formatPlainDecimal(varianceQty),
                direction,
                direction,
                fmtRate,
                fmtRate,
                ExactMoneyValidator.formatExactScale(varianceValue, scale)
            ));
        }

        return new SupplyChainReportDtos.PhysicalStockPreviewResponse(
            asOfDate,
            previewLines,
            ExactMoneyValidator.formatPlainDecimal(totalVarianceQty),
            ExactMoneyValidator.formatExactScale(totalVarianceValue, scale)
        );
    }

    // =========================================================================
    // 2. Sales Bills to Make / Purchase Bills to Receive (GAP-W4-SRV-002)
    // =========================================================================

    public SupplyChainReportDtos.BillsPendingReportDto getBillsPending(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String rawType,
        String rawSide,
        LocalDate rawAsOfDate,
        UUID partyLedgerId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        CompanyMasterSequenceHelper.CompanyCurrencyMeta companyMeta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        int scale = companyMeta.currencyScale();
        LocalDate asOfDate = rawAsOfDate != null ? rawAsOfDate : LocalDate.now();

        String reportType = normalizeBillsPendingType(rawType, rawSide);
        boolean isSales = "SALES_BILLS_TO_MAKE".equals(reportType);
        String side = isSales ? "SALES" : "PURCHASE";
        String noteCategory = isSales ? "DELIVERY_NOTE" : "RECEIPT_NOTE";
        String billCategory = isSales ? "SALES" : "PURCHASE";
        String rejectCategory = isSales ? "REJECTIONS_IN" : "REJECTIONS_OUT";

        StringBuilder sql = new StringBuilder(
            """
            SELECT j.id AS journal_id, ia.id AS alloc_id, j.voucher_date, j.voucher_number,
                   ia.tracking_no, ia.order_ref_no, j.party_ledger_id, pl.name AS party_name,
                   ia.stock_item_id, si.name AS item_name, u.symbol AS uom_symbol,
                   ia.actual_qty AS note_qty, ia.rate, ia.amount,
                   COALESCE((
                       SELECT SUM(ia2.billed_qty)
                         FROM mc_inventory_allocation ia2
                         JOIN mc_journal j2
                           ON j2.company_id = ia2.company_id AND j2.id = ia2.journal_id
                         JOIN mc_voucher_type vt2
                           ON vt2.company_id = j2.company_id AND vt2.id = j2.voucher_type_id
                        WHERE ia2.company_id = ia.company_id
                          AND ia2.stock_item_id = ia.stock_item_id
                          AND j2.status = 'POSTED'
                          AND j2.posting_nature = 'NORMAL'
                          AND j2.is_post_dated = false
                          AND j2.effective_date <= ?
                          AND vt2.base_category = ?
                          AND (
                              (ia.tracking_no IS NOT NULL AND ia.tracking_no <> ''
                               AND lower(COALESCE(ia2.tracking_no, '')) = lower(ia.tracking_no))
                              OR ((ia.tracking_no IS NULL OR ia.tracking_no = '')
                                  AND ia.order_ref_no IS NOT NULL AND ia.order_ref_no <> ''
                                  AND lower(COALESCE(ia2.order_ref_no, '')) = lower(ia.order_ref_no))
                          )
                   ), 0) AS billed_qty,
                   COALESCE((
                       SELECT SUM(ia3.actual_qty)
                         FROM mc_inventory_allocation ia3
                         JOIN mc_journal j3
                           ON j3.company_id = ia3.company_id AND j3.id = ia3.journal_id
                         JOIN mc_voucher_type vt3
                           ON vt3.company_id = j3.company_id AND vt3.id = j3.voucher_type_id
                        WHERE ia3.company_id = ia.company_id
                          AND ia3.stock_item_id = ia.stock_item_id
                          AND j3.status = 'POSTED'
                          AND j3.posting_nature = 'NORMAL'
                          AND j3.is_post_dated = false
                          AND j3.effective_date <= ?
                          AND vt3.base_category = ?
                          AND ia.tracking_no IS NOT NULL AND ia.tracking_no <> ''
                          AND lower(COALESCE(ia3.tracking_no, '')) = lower(ia.tracking_no)
                   ), 0) AS rejected_qty
              FROM mc_inventory_allocation ia
              JOIN mc_journal j
                ON j.company_id = ia.company_id AND j.id = ia.journal_id
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              JOIN mc_stock_item si
                ON si.company_id = ia.company_id AND si.id = ia.stock_item_id
              JOIN mc_uom u
                ON u.company_id = ia.company_id AND u.id = ia.uom_id
              LEFT JOIN mc_ledger pl
                ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
             WHERE ia.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND j.effective_date <= ?
               AND vt.base_category = ?
            """
        );
        List<Object> params = new ArrayList<>();
        params.add(asOfDate);
        params.add(billCategory);
        params.add(asOfDate);
        params.add(rejectCategory);
        params.add(companyId);
        params.add(asOfDate);
        params.add(noteCategory);

        if (partyLedgerId != null) {
            sql.append(" AND j.party_ledger_id = ?");
            params.add(partyLedgerId);
        }
        sql.append(" ORDER BY j.voucher_date ASC, j.voucher_number ASC, ia.line_no ASC");

        List<SupplyChainReportDtos.BillsPendingRowDto> rows = new ArrayList<>();
        BigDecimal[] totalPendingQty = { BigDecimal.ZERO };
        BigDecimal[] totalPendingVal = { BigDecimal.ZERO };

        businessJdbcTemplate.query(
            sql.toString(),
            rs -> {
                BigDecimal noteQty = rs.getBigDecimal("note_qty");
                BigDecimal billedQty = rs.getBigDecimal("billed_qty");
                BigDecimal rejectedQty = rs.getBigDecimal("rejected_qty");
                BigDecimal pendingQty = noteQty.subtract(billedQty).subtract(rejectedQty);
                if (pendingQty.compareTo(BigDecimal.ZERO) <= 0) {
                    return;
                }
                BigDecimal rate = rs.getBigDecimal("rate");
                BigDecimal amount = rs.getBigDecimal("amount");
                BigDecimal effectiveRate = rate != null && rate.compareTo(BigDecimal.ZERO) > 0
                    ? rate
                    : (noteQty.compareTo(BigDecimal.ZERO) > 0 && amount != null
                        ? amount.divide(noteQty, HIGH_PREC)
                        : BigDecimal.ZERO);
                BigDecimal pendingValue = pendingQty.multiply(effectiveRate, HIGH_PREC)
                    .setScale(scale, RoundingMode.HALF_UP);

                rows.add(new SupplyChainReportDtos.BillsPendingRowDto(
                    rs.getObject("journal_id", UUID.class),
                    rs.getObject("alloc_id", UUID.class),
                    rs.getObject("voucher_date", LocalDate.class),
                    rs.getString("voucher_number"),
                    rs.getString("tracking_no"),
                    rs.getString("order_ref_no"),
                    rs.getObject("party_ledger_id", UUID.class),
                    rs.getString("party_name"),
                    rs.getObject("stock_item_id", UUID.class),
                    rs.getString("item_name"),
                    rs.getString("uom_symbol"),
                    ExactMoneyValidator.formatPlainDecimal(noteQty),
                    ExactMoneyValidator.formatPlainDecimal(billedQty),
                    ExactMoneyValidator.formatPlainDecimal(rejectedQty),
                    ExactMoneyValidator.formatPlainDecimal(pendingQty),
                    ExactMoneyValidator.formatExactScale(effectiveRate.setScale(scale, RoundingMode.HALF_UP), scale),
                    ExactMoneyValidator.formatExactScale(pendingValue, scale),
                    reportType
                ));
                totalPendingQty[0] = totalPendingQty[0].add(pendingQty);
                totalPendingVal[0] = totalPendingVal[0].add(pendingValue);
            },
            params.toArray()
        );

        List<SupplyChainReportDtos.BillsPendingRowDto> goodsPendingRows = loadGoodsPendingRows(
            companyId,
            isSales,
            billCategory,
            noteCategory,
            rejectCategory,
            asOfDate,
            partyLedgerId,
            scale
        );

        return new SupplyChainReportDtos.BillsPendingReportDto(
            reportType,
            side,
            asOfDate,
            rows,
            goodsPendingRows,
            ExactMoneyValidator.formatPlainDecimal(totalPendingQty[0]),
            ExactMoneyValidator.formatExactScale(totalPendingVal[0], scale)
        );
    }

    private List<SupplyChainReportDtos.BillsPendingRowDto> loadGoodsPendingRows(
        UUID companyId,
        boolean isSales,
        String billCategory,
        String noteCategory,
        String rejectCategory,
        LocalDate asOfDate,
        UUID partyLedgerId,
        int scale
    ) {
        String goodsCategory = isSales ? "SALES_GOODS_TO_DELIVER" : "PURCHASE_GOODS_TO_RECEIVE";
        String orderCategory = isSales ? "SALES_ORDER" : "PURCHASE_ORDER";
        List<SupplyChainReportDtos.BillsPendingRowDto> out = new ArrayList<>();
        Set<String> seenTrackingKeys = new HashSet<>();

        // 1. Invoices (SALES / PURCHASE) carrying tracking_no billed ahead of full Delivery/Receipt Note quantity
        StringBuilder billSql = new StringBuilder(
            """
            SELECT bj.id AS journal_id, bia.id AS alloc_id, bj.voucher_date, bj.voucher_number,
                   bia.tracking_no, bia.order_ref_no, bj.party_ledger_id, pl.name AS party_name,
                   bia.stock_item_id, si.name AS item_name, u.symbol AS uom_symbol,
                   bia.billed_qty, bia.rate, bia.amount,
                   COALESCE((
                       SELECT SUM(na.actual_qty)
                         FROM mc_inventory_allocation na
                         JOIN mc_journal nj
                           ON nj.company_id = na.company_id AND nj.id = na.journal_id
                         JOIN mc_voucher_type nvt
                           ON nvt.company_id = nj.company_id AND nvt.id = nj.voucher_type_id
                        WHERE na.company_id = bia.company_id
                          AND na.stock_item_id = bia.stock_item_id
                          AND nj.status = 'POSTED'
                          AND nj.posting_nature = 'NORMAL'
                          AND nj.is_post_dated = false
                          AND nj.effective_date <= ?
                          AND nvt.base_category = ?
                          AND lower(COALESCE(na.tracking_no, '')) = lower(bia.tracking_no)
                   ), 0) AS delivered_qty,
                   COALESCE((
                       SELECT SUM(ra.actual_qty)
                         FROM mc_inventory_allocation ra
                         JOIN mc_journal rj
                           ON rj.company_id = ra.company_id AND rj.id = ra.journal_id
                         JOIN mc_voucher_type rvt
                           ON rvt.company_id = rj.company_id AND rvt.id = rj.voucher_type_id
                        WHERE ra.company_id = bia.company_id
                          AND ra.stock_item_id = bia.stock_item_id
                          AND rj.status = 'POSTED'
                          AND rj.posting_nature = 'NORMAL'
                          AND rj.is_post_dated = false
                          AND rj.effective_date <= ?
                          AND rvt.base_category = ?
                          AND lower(COALESCE(ra.tracking_no, '')) = lower(bia.tracking_no)
                   ), 0) AS rejected_qty
              FROM mc_inventory_allocation bia
              JOIN mc_journal bj
                ON bj.company_id = bia.company_id AND bj.id = bia.journal_id
              JOIN mc_voucher_type bvt
                ON bvt.company_id = bj.company_id AND bvt.id = bj.voucher_type_id
              JOIN mc_stock_item si
                ON si.company_id = bia.company_id AND si.id = bia.stock_item_id
              JOIN mc_uom u
                ON u.company_id = bia.company_id AND u.id = bia.uom_id
              LEFT JOIN mc_ledger pl
                ON pl.company_id = bj.company_id AND pl.id = bj.party_ledger_id
             WHERE bia.company_id = ?
               AND bj.status = 'POSTED'
               AND bj.posting_nature = 'NORMAL'
               AND bj.is_post_dated = false
               AND bj.effective_date <= ?
               AND bvt.base_category = ?
               AND bia.tracking_no IS NOT NULL
               AND bia.tracking_no <> ''
            """
        );
        List<Object> billParams = new ArrayList<>();
        billParams.add(asOfDate);
        billParams.add(noteCategory);
        billParams.add(asOfDate);
        billParams.add(rejectCategory);
        billParams.add(companyId);
        billParams.add(asOfDate);
        billParams.add(billCategory);
        if (partyLedgerId != null) {
            billSql.append(" AND bj.party_ledger_id = ?");
            billParams.add(partyLedgerId);
        }
        billSql.append(" ORDER BY bj.voucher_date ASC, bj.voucher_number ASC, bia.line_no ASC");

        businessJdbcTemplate.query(
            billSql.toString(),
            rs -> {
                BigDecimal billedQty = rs.getBigDecimal("billed_qty");
                BigDecimal deliveredQty = rs.getBigDecimal("delivered_qty");
                BigDecimal rejectedQty = rs.getBigDecimal("rejected_qty");
                BigDecimal netDelivered = deliveredQty.subtract(rejectedQty).max(BigDecimal.ZERO);
                BigDecimal pendingGoodsQty = billedQty.subtract(netDelivered);
                if (pendingGoodsQty.compareTo(BigDecimal.ZERO) <= 0) {
                    return;
                }
                UUID itemId = rs.getObject("stock_item_id", UUID.class);
                String trk = rs.getString("tracking_no");
                if (trk != null && !trk.isBlank()) {
                    seenTrackingKeys.add(itemId + "|" + trk.trim().toLowerCase(Locale.ROOT));
                }
                BigDecimal rate = rs.getBigDecimal("rate");
                BigDecimal amount = rs.getBigDecimal("amount");
                BigDecimal effectiveRate = rate != null && rate.compareTo(BigDecimal.ZERO) > 0
                    ? rate
                    : (billedQty.compareTo(BigDecimal.ZERO) > 0 && amount != null
                        ? amount.divide(billedQty, HIGH_PREC)
                        : BigDecimal.ZERO);
                BigDecimal pendingValue = pendingGoodsQty.multiply(effectiveRate, HIGH_PREC)
                    .setScale(scale, RoundingMode.HALF_UP);

                out.add(new SupplyChainReportDtos.BillsPendingRowDto(
                    rs.getObject("journal_id", UUID.class),
                    rs.getObject("alloc_id", UUID.class),
                    rs.getObject("voucher_date", LocalDate.class),
                    rs.getString("voucher_number"),
                    trk,
                    rs.getString("order_ref_no"),
                    rs.getObject("party_ledger_id", UUID.class),
                    rs.getString("party_name"),
                    itemId,
                    rs.getString("item_name"),
                    rs.getString("uom_symbol"),
                    ExactMoneyValidator.formatPlainDecimal(netDelivered),
                    ExactMoneyValidator.formatPlainDecimal(billedQty),
                    ExactMoneyValidator.formatPlainDecimal(rejectedQty),
                    ExactMoneyValidator.formatPlainDecimal(pendingGoodsQty),
                    ExactMoneyValidator.formatExactScale(effectiveRate.setScale(scale, RoundingMode.HALF_UP), scale),
                    ExactMoneyValidator.formatExactScale(pendingValue, scale),
                    goodsCategory
                ));
            },
            billParams.toArray()
        );

        // 2. Order lines where billed_qty exceeds net delivered/received quantity (invoiced before full dispatch/receipt)
        StringBuilder olfSql = new StringBuilder(
            """
            SELECT olf.order_journal_id AS journal_id, olf.order_allocation_id AS alloc_id,
                   oj.voucher_date, oj.voucher_number, olf.tracking_no, olf.order_ref_no,
                   olf.party_ledger_id, pl.name AS party_name,
                   olf.stock_item_id, si.name AS item_name, u.symbol AS uom_symbol,
                   olf.delivered_received_qty, olf.billed_qty, olf.rejected_qty,
                   COALESCE(oia.rate, 0) AS rate
              FROM mc_order_line_fulfillment olf
              JOIN mc_journal oj
                ON oj.company_id = olf.company_id AND oj.id = olf.order_journal_id
              JOIN mc_voucher_type ovt
                ON ovt.company_id = oj.company_id AND ovt.id = oj.voucher_type_id
              JOIN mc_stock_item si
                ON si.company_id = olf.company_id AND si.id = olf.stock_item_id
              LEFT JOIN mc_inventory_allocation oia
                ON oia.company_id = olf.company_id AND oia.id = olf.order_allocation_id
              JOIN mc_uom u
                ON u.company_id = si.company_id AND u.id = COALESCE(oia.uom_id, si.base_uom_id)
              LEFT JOIN mc_ledger pl
                ON pl.company_id = olf.company_id AND pl.id = olf.party_ledger_id
             WHERE olf.company_id = ?
               AND oj.status = 'POSTED'
               AND oj.posting_nature = 'NORMAL'
               AND oj.is_post_dated = false
               AND oj.effective_date <= ?
               AND ovt.base_category = ?
               AND olf.billed_qty > GREATEST(0, olf.delivered_received_qty - olf.rejected_qty)
            """
        );
        List<Object> olfParams = new ArrayList<>();
        olfParams.add(companyId);
        olfParams.add(asOfDate);
        olfParams.add(orderCategory);
        if (partyLedgerId != null) {
            olfSql.append(" AND olf.party_ledger_id = ?");
            olfParams.add(partyLedgerId);
        }
        olfSql.append(" ORDER BY oj.voucher_date ASC, olf.order_ref_no ASC");

        businessJdbcTemplate.query(
            olfSql.toString(),
            rs -> {
                UUID itemId = rs.getObject("stock_item_id", UUID.class);
                String trk = rs.getString("tracking_no");
                if (trk != null && !trk.isBlank()
                    && seenTrackingKeys.contains(itemId + "|" + trk.trim().toLowerCase(Locale.ROOT))) {
                    return;
                }
                BigDecimal deliveredQty = rs.getBigDecimal("delivered_received_qty");
                BigDecimal billedQty = rs.getBigDecimal("billed_qty");
                BigDecimal rejectedQty = rs.getBigDecimal("rejected_qty");
                BigDecimal netDelivered = deliveredQty.subtract(rejectedQty).max(BigDecimal.ZERO);
                BigDecimal pendingGoodsQty = billedQty.subtract(netDelivered);
                if (pendingGoodsQty.compareTo(BigDecimal.ZERO) <= 0) {
                    return;
                }
                BigDecimal rate = rs.getBigDecimal("rate");
                BigDecimal effectiveRate = rate != null ? rate : BigDecimal.ZERO;
                BigDecimal pendingValue = pendingGoodsQty.multiply(effectiveRate, HIGH_PREC)
                    .setScale(scale, RoundingMode.HALF_UP);

                out.add(new SupplyChainReportDtos.BillsPendingRowDto(
                    rs.getObject("journal_id", UUID.class),
                    rs.getObject("alloc_id", UUID.class),
                    rs.getObject("voucher_date", LocalDate.class),
                    rs.getString("voucher_number"),
                    trk,
                    rs.getString("order_ref_no"),
                    rs.getObject("party_ledger_id", UUID.class),
                    rs.getString("party_name"),
                    itemId,
                    rs.getString("item_name"),
                    rs.getString("uom_symbol"),
                    ExactMoneyValidator.formatPlainDecimal(netDelivered),
                    ExactMoneyValidator.formatPlainDecimal(billedQty),
                    ExactMoneyValidator.formatPlainDecimal(rejectedQty),
                    ExactMoneyValidator.formatPlainDecimal(pendingGoodsQty),
                    ExactMoneyValidator.formatExactScale(effectiveRate.setScale(scale, RoundingMode.HALF_UP), scale),
                    ExactMoneyValidator.formatExactScale(pendingValue, scale),
                    goodsCategory
                ));
            },
            olfParams.toArray()
        );

        return out;
    }

    static String normalizeBillsPendingType(String rawType, String rawSide) {
        if (rawType != null && !rawType.isBlank()) {
            String norm = rawType.trim().toUpperCase(Locale.ROOT);
            return switch (norm) {
                case "SALES_BILLS_TO_MAKE", "SALES" -> "SALES_BILLS_TO_MAKE";
                case "PURCHASE_BILLS_TO_RECEIVE", "PURCHASE" -> "PURCHASE_BILLS_TO_RECEIVE";
                default -> throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-INV-INVALID-REPORT-TYPE",
                    "Invalid Bills Pending Type",
                    "type must be SALES_BILLS_TO_MAKE or PURCHASE_BILLS_TO_RECEIVE."
                );
            };
        }
        if (rawSide != null && !rawSide.isBlank()) {
            String norm = rawSide.trim().toUpperCase(Locale.ROOT);
            return switch (norm) {
                case "SALES" -> "SALES_BILLS_TO_MAKE";
                case "PURCHASE" -> "PURCHASE_BILLS_TO_RECEIVE";
                default -> throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-INV-INVALID-REPORT-TYPE",
                    "Invalid Bills Pending Side",
                    "side must be SALES or PURCHASE."
                );
            };
        }
        return "SALES_BILLS_TO_MAKE";
    }

    // =========================================================================
    // 3. Stock Item Monthly Summary (F6 Drill-Down, GAP-W4-SRV-006)
    // =========================================================================

    public SupplyChainReportDtos.StockItemMonthlyReportDto getStockItemMonthly(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID stockItemId,
        LocalDate rawFromDate,
        LocalDate rawToDate,
        UUID godownId,
        String valuationMethodOverride,
        boolean includeOptional
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        if (stockItemId == null) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-INV-ITEM-REQUIRED",
                "Stock Item Required",
                "Query parameter stockItemId is required."
            );
        }
        String methodOverride = valuationService.normalizeOptionalMethodOverride(valuationMethodOverride);
        ValuationService.ItemValuationMeta item = valuationService.loadSingleItemMeta(companyId, stockItemId);
        if (item == null) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-INV-ITEM-NOT-FOUND",
                "Stock Item Not Found",
                "Stock item " + stockItemId + " does not exist."
            );
        }

        CompanyMasterSequenceHelper.CompanyCurrencyMeta companyMeta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        int scale = companyMeta.currencyScale();
        LocalDate booksFrom = sequenceHelper.readBooksBeginningFrom(companyId);
        LocalDate fromDate = rawFromDate != null
            ? rawFromDate
            : ValuationService.indianFiscalYearStart(booksFrom, rawToDate != null ? rawToDate : booksFrom);
        LocalDate toDate = rawToDate != null
            ? rawToDate
            : fromDate.plusMonths(12).minusDays(1);
        if (toDate.isBefore(fromDate)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-INVALID-DATE-RANGE",
                "Invalid Report Date Range",
                "toDate must be on or after fromDate."
            );
        }

        Map<UUID, ValuationService.UomConversionMeta> uoms = valuationService.loadCompanyUoms(companyId);
        List<ValuationService.RawMovement> allMovements = valuationService.loadActiveMovementsForItem(
            companyId,
            stockItemId,
            toDate,
            includeOptional
        );
        if (godownId != null) {
            allMovements = allMovements.stream()
                .filter(m -> godownId.equals(m.firstGodownId()))
                .toList();
        }
        String effectiveMethod = methodOverride != null ? methodOverride : item.costingMethod();
        List<ValuationService.EffectiveMovement> fullEff = valuationService.buildEffectiveMovements(
            allMovements,
            item,
            uoms,
            toDate
        );

        YearMonth startYm = YearMonth.from(fromDate);
        YearMonth endYm = YearMonth.from(toDate);
        List<SupplyChainReportDtos.StockItemMonthlyBucketDto> buckets = new ArrayList<>();

        YearMonth cursor = startYm;
        int monthSafety = 0;
        while (!cursor.isAfter(endYm) && monthSafety < 60) {
            LocalDate mStart = cursor.atDay(1).isBefore(fromDate) ? fromDate : cursor.atDay(1);
            LocalDate mEnd = cursor.atEndOfMonth().isAfter(toDate) ? toDate : cursor.atEndOfMonth();

            ValuationService.PeriodValuationResult period = valuationService.evaluateItemOverPeriod(
                item,
                booksFrom,
                mStart,
                mEnd,
                effectiveMethod,
                scale,
                allMovements,
                uoms
            );

            Set<UUID> allJournals = new HashSet<>();
            for (ValuationService.EffectiveMovement m : fullEff) {
                if (m.effectiveDate().isBefore(mStart) || m.effectiveDate().isAfter(mEnd) || m.skipPhysicalStock()) {
                    continue;
                }
                allJournals.add(m.journalId());
            }

            buckets.add(new SupplyChainReportDtos.StockItemMonthlyBucketDto(
                cursor.toString(),
                cursor.format(MONTH_LABEL_FMT),
                mStart,
                mEnd,
                allJournals.size(),
                ExactMoneyValidator.formatPlainDecimal(period.openingQty()),
                ExactMoneyValidator.formatExactScale(period.openingRate(), scale),
                ExactMoneyValidator.formatExactScale(period.openingValue(), scale),
                ExactMoneyValidator.formatPlainDecimal(period.inwardQty()),
                ExactMoneyValidator.formatExactScale(period.inwardValue(), scale),
                ExactMoneyValidator.formatPlainDecimal(period.outwardQty()),
                ExactMoneyValidator.formatExactScale(period.outwardValue(), scale),
                ExactMoneyValidator.formatPlainDecimal(period.closingQty()),
                ExactMoneyValidator.formatExactScale(period.closingRate(), scale),
                ExactMoneyValidator.formatExactScale(period.closingValue(), scale)
            ));

            cursor = cursor.plusMonths(1);
            monthSafety++;
        }

        ValuationService.PeriodValuationResult totalPeriod = valuationService.evaluateItemOverPeriod(
            item,
            booksFrom,
            fromDate,
            toDate,
            effectiveMethod,
            scale,
            allMovements,
            uoms
        );

        return new SupplyChainReportDtos.StockItemMonthlyReportDto(
            item.id(),
            item.name(),
            item.baseUomSymbol(),
            effectiveMethod,
            godownId,
            fromDate,
            toDate,
            ExactMoneyValidator.formatPlainDecimal(totalPeriod.openingQty()),
            ExactMoneyValidator.formatExactScale(totalPeriod.openingRate(), scale),
            ExactMoneyValidator.formatExactScale(totalPeriod.openingValue(), scale),
            ExactMoneyValidator.formatPlainDecimal(totalPeriod.inwardQty()),
            ExactMoneyValidator.formatExactScale(totalPeriod.inwardValue(), scale),
            ExactMoneyValidator.formatPlainDecimal(totalPeriod.outwardQty()),
            ExactMoneyValidator.formatExactScale(totalPeriod.outwardValue(), scale),
            ExactMoneyValidator.formatPlainDecimal(totalPeriod.closingQty()),
            ExactMoneyValidator.formatExactScale(totalPeriod.closingRate(), scale),
            ExactMoneyValidator.formatExactScale(totalPeriod.closingValue(), scale),
            buckets
        );
    }

    // =========================================================================
    // 4. Inventory Registers (STOCK_TRANSFERS, PHYSICAL_STOCK, DELIVERY_NOTES,
    //    RECEIPT_NOTES) (GAP-W4-SRV-007)
    // =========================================================================

    public SupplyChainReportDtos.InventoryRegisterReportDto getInventoryRegisters(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String rawType,
        LocalDate rawFromDate,
        LocalDate rawToDate
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        CompanyMasterSequenceHelper.CompanyCurrencyMeta companyMeta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        int scale = companyMeta.currencyScale();
        LocalDate booksFrom = sequenceHelper.readBooksBeginningFrom(companyId);
        LocalDate fromDate = rawFromDate != null ? rawFromDate : booksFrom;
        LocalDate today = LocalDate.now();
        LocalDate effectiveToDate = rawToDate != null
            ? rawToDate
            : (today.isBefore(fromDate) ? fromDate : today);
        if (effectiveToDate.isBefore(fromDate)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-INVALID-DATE-RANGE",
                "Invalid Report Date Range",
                "toDate must be on or after fromDate."
            );
        }

        RegisterSpec spec = resolveInventoryRegisterSpec(rawType);

        List<SupplyChainReportDtos.InventoryRegisterVoucherRowDto> vouchers = new ArrayList<>();
        Map<YearMonth, RegisterMonthAccumulator> monthlyAcc = new LinkedHashMap<>();
        BigDecimal[] totalInQty = { BigDecimal.ZERO };
        BigDecimal[] totalInVal = { BigDecimal.ZERO };
        BigDecimal[] totalOutQty = { BigDecimal.ZERO };
        BigDecimal[] totalOutVal = { BigDecimal.ZERO };
        BigDecimal[] totalVarQty = { BigDecimal.ZERO };
        BigDecimal[] totalVarVal = { BigDecimal.ZERO };

        businessJdbcTemplate.query(
            """
            SELECT j.id AS journal_id, j.voucher_date, vt.name AS vt_name, vt.base_category,
                   j.persisted_view, j.voucher_number, j.status, j.narration,
                   pl.name AS party_name,
                   MIN(si.name) AS first_item_name,
                   MIN(g.name) AS first_godown_name,
                   MIN(ba.batch_name) AS first_batch_name,
                   MIN(ia.tracking_no) AS first_tracking_no,
                   COALESCE(SUM(CASE WHEN ia.movement_direction = 'INWARD' THEN ia.actual_qty ELSE 0 END), 0) AS in_qty,
                   COALESCE(SUM(CASE WHEN ia.movement_direction = 'INWARD' THEN ia.amount ELSE 0 END), 0) AS in_val,
                   COALESCE(SUM(CASE WHEN ia.movement_direction = 'OUTWARD' THEN ia.actual_qty ELSE 0 END), 0) AS out_qty,
                   COALESCE(SUM(CASE WHEN ia.movement_direction = 'OUTWARD' THEN ia.amount ELSE 0 END), 0) AS out_val,
                   SUM(ia.book_qty_before) AS sum_book_before,
                   SUM(ia.physical_counted_qty) AS sum_phys_counted,
                   SUM(ia.variance_qty) AS sum_var_qty,
                   COALESCE(SUM(CASE WHEN ia.variance_qty < 0 THEN -ia.amount ELSE ia.amount END), 0) AS signed_var_val
              FROM mc_journal j
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              LEFT JOIN mc_ledger pl
                ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
              LEFT JOIN mc_inventory_allocation ia
                ON ia.company_id = j.company_id AND ia.journal_id = j.id
              LEFT JOIN mc_stock_item si
                ON si.company_id = ia.company_id AND si.id = ia.stock_item_id
              LEFT JOIN mc_batch_allocation ba
                ON ba.company_id = ia.company_id AND ba.inventory_allocation_id = ia.id
              LEFT JOIN mc_godown g
                ON g.company_id = ba.company_id AND g.id = ba.godown_id
             WHERE j.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND vt.base_category = ?
               AND j.effective_date >= ?
               AND j.effective_date <= ?
             GROUP BY j.id, j.voucher_date, vt.name, vt.base_category,
                      j.persisted_view, j.voucher_number, j.status, j.narration, pl.name
             ORDER BY j.voucher_date ASC, j.voucher_number ASC, j.id ASC
            """,
            rs -> {
                LocalDate vDate = rs.getObject("voucher_date", LocalDate.class);
                BigDecimal inQty = rs.getBigDecimal("in_qty");
                BigDecimal inVal = rs.getBigDecimal("in_val").setScale(scale, RoundingMode.HALF_UP);
                BigDecimal outQty = rs.getBigDecimal("out_qty");
                BigDecimal outVal = rs.getBigDecimal("out_val").setScale(scale, RoundingMode.HALF_UP);
                BigDecimal bookBefore = rs.getBigDecimal("sum_book_before");
                BigDecimal physCounted = rs.getBigDecimal("sum_phys_counted");
                BigDecimal varQty = rs.getBigDecimal("sum_var_qty");
                BigDecimal signedVarVal = rs.getBigDecimal("signed_var_val").setScale(scale, RoundingMode.HALF_UP);
                boolean isPhys = "PHYSICAL_STOCK".equals(spec.baseCategory());

                vouchers.add(new SupplyChainReportDtos.InventoryRegisterVoucherRowDto(
                    rs.getObject("journal_id", UUID.class),
                    vDate,
                    rs.getString("vt_name"),
                    rs.getString("base_category"),
                    rs.getString("persisted_view"),
                    rs.getString("voucher_number"),
                    rs.getString("party_name"),
                    rs.getString("first_item_name"),
                    rs.getString("first_godown_name"),
                    rs.getString("first_batch_name"),
                    rs.getString("first_tracking_no"),
                    ExactMoneyValidator.formatPlainDecimal(inQty),
                    ExactMoneyValidator.formatExactScale(inVal, scale),
                    ExactMoneyValidator.formatPlainDecimal(outQty),
                    ExactMoneyValidator.formatExactScale(outVal, scale),
                    bookBefore == null ? null : ExactMoneyValidator.formatPlainDecimal(bookBefore),
                    physCounted == null ? null : ExactMoneyValidator.formatPlainDecimal(physCounted),
                    isPhys && varQty != null ? ExactMoneyValidator.formatPlainDecimal(varQty) : null,
                    isPhys ? ExactMoneyValidator.formatExactScale(signedVarVal, scale) : null,
                    rs.getString("status"),
                    rs.getString("narration")
                ));

                if (vDate != null) {
                    YearMonth ym = YearMonth.from(vDate);
                    RegisterMonthAccumulator acc = monthlyAcc.computeIfAbsent(ym, RegisterMonthAccumulator::new);
                    acc.voucherCount++;
                    acc.inwardQty = acc.inwardQty.add(inQty);
                    acc.inwardVal = acc.inwardVal.add(inVal);
                    acc.outwardQty = acc.outwardQty.add(outQty);
                    acc.outwardVal = acc.outwardVal.add(outVal);
                }
                totalInQty[0] = totalInQty[0].add(inQty);
                totalInVal[0] = totalInVal[0].add(inVal);
                totalOutQty[0] = totalOutQty[0].add(outQty);
                totalOutVal[0] = totalOutVal[0].add(outVal);
                if (varQty != null) {
                    totalVarQty[0] = totalVarQty[0].add(varQty);
                }
                if (isPhys) {
                    totalVarVal[0] = totalVarVal[0].add(signedVarVal);
                }
            },
            companyId,
            spec.baseCategory(),
            fromDate,
            effectiveToDate
        );

        List<SupplyChainReportDtos.InventoryRegisterMonthRowDto> monthlySummary = monthlyAcc.values().stream()
            .map(acc -> new SupplyChainReportDtos.InventoryRegisterMonthRowDto(
                acc.yearMonth.toString(),
                acc.yearMonth.format(MONTH_LABEL_FMT),
                acc.yearMonth.atDay(1),
                acc.yearMonth.atEndOfMonth(),
                acc.voucherCount,
                ExactMoneyValidator.formatPlainDecimal(acc.inwardQty),
                ExactMoneyValidator.formatExactScale(acc.inwardVal, scale),
                ExactMoneyValidator.formatPlainDecimal(acc.outwardQty),
                ExactMoneyValidator.formatExactScale(acc.outwardVal, scale)
            ))
            .toList();

        return new SupplyChainReportDtos.InventoryRegisterReportDto(
            spec.canonicalType(),
            spec.title(),
            fromDate,
            effectiveToDate,
            vouchers.size(),
            ExactMoneyValidator.formatPlainDecimal(totalInQty[0]),
            ExactMoneyValidator.formatExactScale(totalInVal[0], scale),
            ExactMoneyValidator.formatPlainDecimal(totalOutQty[0]),
            ExactMoneyValidator.formatExactScale(totalOutVal[0], scale),
            ExactMoneyValidator.formatPlainDecimal(totalVarQty[0]),
            ExactMoneyValidator.formatExactScale(totalVarVal[0], scale),
            monthlySummary,
            vouchers
        );
    }

    static RegisterSpec resolveInventoryRegisterSpec(String rawType) {
        if (rawType == null || rawType.isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-INVALID-REGISTER-TYPE",
                "Inventory Register Type Required",
                "type must be STOCK_TRANSFERS, PHYSICAL_STOCK, DELIVERY_NOTES, or RECEIPT_NOTES."
            );
        }
        String norm = rawType.trim().toUpperCase(Locale.ROOT);
        return switch (norm) {
            case "STOCK_TRANSFERS", "STOCK_TRANSFER", "STOCK_JOURNAL", "STOCK_TRANSFERS_REGISTER" ->
                new RegisterSpec("STOCK_TRANSFERS", "STOCK_JOURNAL", "Stock Transfers Register");
            case "PHYSICAL_STOCK", "PHYSICAL_STOCK_REGISTER" ->
                new RegisterSpec("PHYSICAL_STOCK", "PHYSICAL_STOCK", "Physical Stock Register");
            case "DELIVERY_NOTES", "DELIVERY_NOTE", "DELIVERY_NOTE_REGISTER" ->
                new RegisterSpec("DELIVERY_NOTES", "DELIVERY_NOTE", "Delivery Note Register");
            case "RECEIPT_NOTES", "RECEIPT_NOTE", "RECEIPT_NOTE_REGISTER" ->
                new RegisterSpec("RECEIPT_NOTES", "RECEIPT_NOTE", "Receipt Note Register");
            default -> throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-INVALID-REGISTER-TYPE",
                "Invalid Inventory Register Type",
                "type must be STOCK_TRANSFERS, PHYSICAL_STOCK, DELIVERY_NOTES, or RECEIPT_NOTES."
            );
        };
    }

    // =========================================================================
    // 5. Stock Category Summary (GAP-W4-SRV-007)
    // =========================================================================

    public SupplyChainReportDtos.StockCategorySummaryReportDto getStockCategorySummary(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID stockCategoryId,
        LocalDate rawFromDate,
        LocalDate rawToDate,
        String valuationMethodOverride
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        String methodOverride = valuationService.normalizeOptionalMethodOverride(valuationMethodOverride);
        CompanyMasterSequenceHelper.CompanyCurrencyMeta companyMeta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        int scale = companyMeta.currencyScale();
        LocalDate booksFrom = sequenceHelper.readBooksBeginningFrom(companyId);
        LocalDate fromDate = rawFromDate != null ? rawFromDate : booksFrom;
        LocalDate today = LocalDate.now();
        LocalDate effectiveToDate = rawToDate != null
            ? rawToDate
            : (today.isBefore(fromDate) ? fromDate : today);
        if (effectiveToDate.isBefore(fromDate)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-INVALID-DATE-RANGE",
                "Invalid Report Date Range",
                "toDate must be on or after fromDate."
            );
        }

        List<CategoryMetaRow> categoryRows = businessJdbcTemplate.query(
            """
            SELECT id, name, parent_stock_category_id, depth_level
              FROM mc_stock_category
             WHERE company_id = ? AND active = true
             ORDER BY depth_level ASC, lower(name) ASC
            """,
            (rs, rowNum) -> new CategoryMetaRow(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getObject("parent_stock_category_id", UUID.class),
                rs.getInt("depth_level")
            ),
            companyId
        );
        List<ValuationService.GroupRow> catAsGroups = categoryRows.stream()
            .map(c -> new ValuationService.GroupRow(c.id(), c.name(), c.parentId(), true))
            .toList();
        Set<UUID> allowedCatIds = stockCategoryId == null
            ? null
            : valuationService.resolveSubtreeGroupIds(catAsGroups, stockCategoryId);

        Map<UUID, ValuationService.UomConversionMeta> uoms = valuationService.loadCompanyUoms(companyId);
        List<ValuationService.ItemValuationMeta> items = valuationService.loadActiveItems(companyId, null);
        Map<UUID, List<ValuationService.RawMovement>> movementsByItem =
            valuationService.loadAllActiveMovementsUpTo(companyId, effectiveToDate, false);

        Map<UUID, CategoryAccumulator> accByCat = new LinkedHashMap<>();
        for (CategoryMetaRow cat : categoryRows) {
            if (allowedCatIds == null || allowedCatIds.contains(cat.id())) {
                accByCat.put(cat.id(), new CategoryAccumulator(cat.id(), cat.name(), cat.parentId(), cat.depthLevel()));
            }
        }
        CategoryAccumulator uncategorized = new CategoryAccumulator(null, "Uncategorized", null, 0);

        List<SupplyChainReportDtos.StockSummaryItemDto> itemDtos = new ArrayList<>();
        BigDecimal totalOpeningVal = BigDecimal.ZERO;
        BigDecimal totalInwardVal = BigDecimal.ZERO;
        BigDecimal totalOutwardVal = BigDecimal.ZERO;
        BigDecimal totalClosingQty = BigDecimal.ZERO;
        BigDecimal totalClosingVal = BigDecimal.ZERO;

        for (ValuationService.ItemValuationMeta item : items) {
            UUID catId = item.stockCategoryId();
            if (allowedCatIds != null && (catId == null || !allowedCatIds.contains(catId))) {
                continue;
            }
            String effectiveMethod = methodOverride != null ? methodOverride : item.costingMethod();
            List<ValuationService.RawMovement> itemRaw = movementsByItem.getOrDefault(item.id(), List.of());
            ValuationService.PeriodValuationResult val = valuationService.evaluateItemOverPeriod(
                item,
                booksFrom,
                fromDate,
                effectiveToDate,
                effectiveMethod,
                scale,
                itemRaw,
                uoms
            );
            BigDecimal consumption = val.openingValue().add(val.inwardValue()).subtract(val.closingValue())
                .setScale(scale, RoundingMode.HALF_UP);
            BigDecimal gp = val.outwardValue().subtract(consumption).setScale(scale, RoundingMode.HALF_UP);
            BigDecimal gpPct = ValuationService.computeGrossProfitPct(gp, val.outwardValue());

            List<ValuationService.EffectiveMovement> closeEff =
                valuationService.buildEffectiveMovements(itemRaw, item, uoms, effectiveToDate);
            BigDecimal marketRateHigh = valuationService.evaluateMarketUnitRate(item, closeEff, null);
            BigDecimal marketRate = marketRateHigh.setScale(scale, RoundingMode.HALF_UP);
            BigDecimal marketValue = val.closingQty().multiply(marketRateHigh, HIGH_PREC)
                .setScale(scale, RoundingMode.HALF_UP);
            boolean negStock = val.closingQty().compareTo(BigDecimal.ZERO) < 0;

            itemDtos.add(new SupplyChainReportDtos.StockSummaryItemDto(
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
                ExactMoneyValidator.formatExactScale(consumption, scale),
                ExactMoneyValidator.formatExactScale(gp, scale),
                ExactMoneyValidator.formatExactScale(gpPct, 2),
                item.stockCategoryId(),
                item.stockCategoryName(),
                item.marketValuationMethod(),
                item.nrvUnitPrice() == null ? null : ExactMoneyValidator.formatPlainDecimal(item.nrvUnitPrice()),
                ExactMoneyValidator.formatExactScale(marketRate, scale),
                ExactMoneyValidator.formatExactScale(marketValue, scale),
                negStock,
                negStock
            ));

            CategoryAccumulator target = catId != null ? accByCat.get(catId) : uncategorized;
            if (target == null) {
                target = uncategorized;
            }
            target.itemCount++;
            target.openingQty = target.openingQty.add(val.openingQty());
            target.openingValue = target.openingValue.add(val.openingValue());
            target.inwardQty = target.inwardQty.add(val.inwardQty());
            target.inwardValue = target.inwardValue.add(val.inwardValue());
            target.outwardQty = target.outwardQty.add(val.outwardQty());
            target.outwardValue = target.outwardValue.add(val.outwardValue());
            target.closingQty = target.closingQty.add(val.closingQty());
            target.closingValue = target.closingValue.add(val.closingValue());

            totalOpeningVal = totalOpeningVal.add(val.openingValue());
            totalInwardVal = totalInwardVal.add(val.inwardValue());
            totalOutwardVal = totalOutwardVal.add(val.outwardValue());
            totalClosingQty = totalClosingQty.add(val.closingQty());
            totalClosingVal = totalClosingVal.add(val.closingValue());
        }

        List<SupplyChainReportDtos.StockCategorySummaryRowDto> rows = new ArrayList<>();
        for (CategoryAccumulator acc : accByCat.values()) {
            rows.add(toCategoryRowDto(acc, scale));
        }
        if (allowedCatIds == null && uncategorized.itemCount > 0) {
            rows.add(toCategoryRowDto(uncategorized, scale));
        }

        return new SupplyChainReportDtos.StockCategorySummaryReportDto(
            fromDate,
            effectiveToDate,
            methodOverride,
            rows,
            itemDtos,
            ExactMoneyValidator.formatExactScale(totalOpeningVal, scale),
            ExactMoneyValidator.formatExactScale(totalInwardVal, scale),
            ExactMoneyValidator.formatExactScale(totalOutwardVal, scale),
            ExactMoneyValidator.formatPlainDecimal(totalClosingQty),
            ExactMoneyValidator.formatExactScale(totalClosingVal, scale)
        );
    }

    private static SupplyChainReportDtos.StockCategorySummaryRowDto toCategoryRowDto(
        CategoryAccumulator acc,
        int scale
    ) {
        return new SupplyChainReportDtos.StockCategorySummaryRowDto(
            acc.id,
            acc.name,
            acc.parentId,
            acc.depthLevel,
            acc.itemCount,
            ExactMoneyValidator.formatPlainDecimal(acc.openingQty),
            ExactMoneyValidator.formatExactScale(acc.openingValue, scale),
            ExactMoneyValidator.formatPlainDecimal(acc.inwardQty),
            ExactMoneyValidator.formatExactScale(acc.inwardValue, scale),
            ExactMoneyValidator.formatPlainDecimal(acc.outwardQty),
            ExactMoneyValidator.formatExactScale(acc.outwardValue, scale),
            ExactMoneyValidator.formatPlainDecimal(acc.closingQty),
            ExactMoneyValidator.formatExactScale(acc.closingValue, scale)
        );
    }

    // =========================================================================
    // 6. BOM Cost Estimation Report (GAP-W4-SRV-007)
    // =========================================================================

    public SupplyChainReportDtos.BomCostEstimationReportDto getBomCostEstimation(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID bomId,
        UUID stockItemId,
        UUID stockGroupId,
        String rawQuantity,
        LocalDate rawAsOfDate
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        CompanyMasterSequenceHelper.CompanyCurrencyMeta companyMeta = sequenceHelper.readCompanyCurrencyMeta(companyId);
        int scale = companyMeta.currencyScale();
        LocalDate asOfDate = rawAsOfDate != null ? rawAsOfDate : LocalDate.now();
        String qtyParam = rawQuantity == null || rawQuantity.isBlank() ? "1" : rawQuantity.trim();

        Set<UUID> allowedGroupIds = null;
        if (stockGroupId != null) {
            List<ValuationService.GroupRow> groups = valuationService.loadStockGroups(companyId);
            allowedGroupIds = valuationService.resolveSubtreeGroupIds(groups, stockGroupId);
        }

        List<BomLookupRow> targetBoms = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
            """
            SELECT b.id, b.stock_item_id, b.unit_of_manufacture,
                   si.stock_group_id, sg.name AS stock_group_name,
                   si.standard_selling_price
              FROM mc_bom b
              JOIN mc_stock_item si
                ON si.company_id = b.company_id AND si.id = b.stock_item_id
              LEFT JOIN mc_stock_group sg
                ON sg.company_id = si.company_id AND sg.id = si.stock_group_id
             WHERE b.company_id = ? AND b.active = true
            """
        );
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        if (bomId != null) {
            sql.append(" AND b.id = ?");
            params.add(bomId);
        } else if (stockItemId != null) {
            sql.append(" AND b.stock_item_id = ?");
            params.add(stockItemId);
        }
        sql.append(" ORDER BY lower(si.name) ASC, lower(b.bom_name) ASC");

        final Set<UUID> groupFilter = allowedGroupIds;
        businessJdbcTemplate.query(
            sql.toString(),
            rs -> {
                UUID gId = rs.getObject("stock_group_id", UUID.class);
                if (groupFilter == null || (gId != null && groupFilter.contains(gId))) {
                    targetBoms.add(new BomLookupRow(
                        rs.getObject("id", UUID.class),
                        rs.getObject("stock_item_id", UUID.class),
                        rs.getBigDecimal("unit_of_manufacture"),
                        gId,
                        rs.getString("stock_group_name"),
                        rs.getBigDecimal("standard_selling_price")
                    ));
                }
            },
            params.toArray()
        );

        List<SupplyChainReportDtos.BomCostEstimationRowDto> estimations = new ArrayList<>(targetBoms.size());
        for (BomLookupRow bom : targetBoms) {
            SupplyChainReportDtos.ManufacturingPreviewResponse preview = valuationService.previewManufacturing(
                principal,
                companyId,
                new SupplyChainReportDtos.ManufacturingPreviewRequest(
                    bom.bomId(),
                    bom.stockItemId(),
                    qtyParam,
                    null,
                    asOfDate,
                    null
                )
            );
            BigDecimal effUnitCost = new BigDecimal(preview.effectiveUnitRate());
            String sspStr = null;
            String marginAmtStr = null;
            String marginPctStr = null;
            if (bom.standardSellingPrice() != null && bom.standardSellingPrice().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal ssp = bom.standardSellingPrice().setScale(scale, RoundingMode.HALF_UP);
                BigDecimal marginAmt = ssp.subtract(effUnitCost).setScale(scale, RoundingMode.HALF_UP);
                BigDecimal marginPct = marginAmt.multiply(HUNDRED, HIGH_PREC)
                    .divide(ssp, 2, RoundingMode.HALF_UP);
                sspStr = ExactMoneyValidator.formatExactScale(ssp, scale);
                marginAmtStr = ExactMoneyValidator.formatExactScale(marginAmt, scale);
                marginPctStr = ExactMoneyValidator.formatExactScale(marginPct, 2);
            }

            estimations.add(new SupplyChainReportDtos.BomCostEstimationRowDto(
                preview.bomId(),
                preview.bomName(),
                preview.finishedStockItemId(),
                preview.finishedStockItemName(),
                bom.stockGroupId(),
                bom.stockGroupName(),
                preview.finishedUomSymbol(),
                ExactMoneyValidator.formatPlainDecimal(bom.unitOfManufacture()),
                preview.finishedQty(),
                preview.componentTotalCost(),
                preview.additionalCostTotal(),
                preview.scrapDeductionTotal(),
                preview.totalManufacturingCost(),
                preview.effectiveUnitRate(),
                sspStr,
                marginAmtStr,
                marginPctStr,
                preview.components(),
                preview.coProductsAndScrap(),
                preview.additionalCostLines()
            ));
        }

        return new SupplyChainReportDtos.BomCostEstimationReportDto(asOfDate, estimations);
    }

    record RegisterSpec(String canonicalType, String baseCategory, String title) {
    }

    private record CategoryMetaRow(UUID id, String name, UUID parentId, int depthLevel) {
    }

    private record BomLookupRow(
        UUID bomId,
        UUID stockItemId,
        BigDecimal unitOfManufacture,
        UUID stockGroupId,
        String stockGroupName,
        BigDecimal standardSellingPrice
    ) {
    }

    private static final class RegisterMonthAccumulator {
        final YearMonth yearMonth;
        long voucherCount;
        BigDecimal inwardQty = BigDecimal.ZERO;
        BigDecimal inwardVal = BigDecimal.ZERO;
        BigDecimal outwardQty = BigDecimal.ZERO;
        BigDecimal outwardVal = BigDecimal.ZERO;

        RegisterMonthAccumulator(YearMonth yearMonth) {
            this.yearMonth = yearMonth;
        }
    }

    private static final class CategoryAccumulator {
        final UUID id;
        final String name;
        final UUID parentId;
        final int depthLevel;
        int itemCount;
        BigDecimal openingQty = BigDecimal.ZERO;
        BigDecimal openingValue = BigDecimal.ZERO;
        BigDecimal inwardQty = BigDecimal.ZERO;
        BigDecimal inwardValue = BigDecimal.ZERO;
        BigDecimal outwardQty = BigDecimal.ZERO;
        BigDecimal outwardValue = BigDecimal.ZERO;
        BigDecimal closingQty = BigDecimal.ZERO;
        BigDecimal closingValue = BigDecimal.ZERO;

        CategoryAccumulator(UUID id, String name, UUID parentId, int depthLevel) {
            this.id = id;
            this.name = name;
            this.parentId = parentId;
            this.depthLevel = depthLevel;
        }
    }
}
