package com.raster.moneycraft.inventory.service;

import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.EditLogSnapshotService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.inventory.dto.SupplyChainReportDtos;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Handles Sales Order, Purchase Order, and Job Work Order pre-closure (`GAP-W4-SRV-002`)
 * with deterministic MCJ1-TXN-01 locking, optimistic concurrency (`If-Match` / `versionNo`),
 * MCA Edit Log recording, and MC-AUDIT-2 hash-chain persistence.
 */
@Service
public class OrderPrecloseService {

    private static final MathContext HIGH_PREC = MathContext.DECIMAL128;

    private final JdbcTemplate businessJdbcTemplate;
    private final TransactionTemplate businessTxTemplate;
    private final AuthorityGuard authorityGuard;
    private final RbacAuthorizationService rbacGuard;
    private final CompanyMasterSequenceHelper sequenceHelper;
    private final EditLogSnapshotService editLogSnapshotService;
    private final AuditChainService auditChainService;

    public OrderPrecloseService(
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTxManager,
        AuthorityGuard authorityGuard,
        RbacAuthorizationService rbacGuard,
        CompanyMasterSequenceHelper sequenceHelper,
        EditLogSnapshotService editLogSnapshotService,
        AuditChainService auditChainService
    ) {
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.businessTxTemplate = new TransactionTemplate(businessTxManager);
        this.authorityGuard = authorityGuard;
        this.rbacGuard = rbacGuard;
        this.sequenceHelper = sequenceHelper;
        this.editLogSnapshotService = editLogSnapshotService;
        this.auditChainService = auditChainService;
    }

    public SupplyChainReportDtos.OpenOrderLineDto precloseOrder(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID orderAllocationId,
        String ifMatchHeader,
        SupplyChainReportDtos.PrecloseOrderRequest request
    ) {
        authorityGuard.assertWritable();
        CompanyMasterSequenceHelper.requireInventoryWriteRole(rbacGuard, actor, companyId);

        if (request == null || request.precloseQty() == null || request.precloseQty().isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-PRECLOSE-QTY-INVALID",
                "Invalid Pre-Close Quantity",
                "precloseQty must be strictly greater than zero."
            );
        }
        BigDecimal precloseQty = ExactMoneyValidator.parseAndValidateBoundedDecimal(
            request.precloseQty(), 6, BigDecimal.ZERO, null, false, "precloseQty"
        );
        if (precloseQty.compareTo(BigDecimal.ZERO) <= 0) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-PRECLOSE-QTY-INVALID",
                "Invalid Pre-Close Quantity",
                "precloseQty must be strictly greater than zero."
            );
        }
        if (request.reason() == null || request.reason().isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-INV-PRECLOSE-REASON-REQUIRED",
                "Pre-Close Reason Required",
                "A non-blank reason is required to pre-close an order line."
            );
        }
        String trimmedReason = request.reason().trim();
        if (trimmedReason.length() > 255) {
            trimmedReason = trimmedReason.substring(0, 255);
        }

        Long expectedVersion = null;
        if ((ifMatchHeader != null && !ifMatchHeader.isBlank()) || request.versionNo() != null) {
            expectedVersion = CompanyMasterSequenceHelper.requireIfMatchVersion(ifMatchHeader, request.versionNo());
        }
        final Long finalExpectedVersion = expectedVersion;
        final String finalReason = trimmedReason;
        final LocalDate precloseDate = request.precloseDate() != null ? request.precloseDate() : LocalDate.now();

        return businessTxTemplate.execute(tx -> {
            // MCJ1-TXN-01 lock order: mc_company -> mc_journal -> mc_order_line_fulfillment
            CompanyMasterSequenceHelper.AllocatedMasterSeq seq =
                sequenceHelper.allocateForAlterOrDelete(companyId, false);
            int scale = seq.currencyScale();

            List<LockedOrderLine> rows = businessJdbcTemplate.query(
                """
                SELECT olf.id AS fulfillment_id, olf.order_journal_id, olf.order_allocation_id,
                       olf.order_ref_no, j.voucher_date AS order_date, olf.due_on_date,
                       vt.base_category AS order_type,
                       olf.party_ledger_id, pl.name AS party_name,
                       olf.stock_item_id, si.name AS item_name,
                       COALESCE(ia.uom_id, si.base_uom_id) AS uom_id, u.symbol AS uom_symbol,
                       olf.ordered_qty, olf.delivered_received_qty, olf.billed_qty,
                       olf.rejected_qty, olf.preclosed_qty, olf.preclose_reason,
                       olf.preclose_date, olf.preclosed_at, olf.preclosed_by,
                       olf.tracking_no, olf.status,
                       j.voucher_number, j.master_seq_id, j.version_no,
                       COALESCE(ia.rate, 0) AS unit_rate,
                       COALESCE(ia.discount_pct, 0) AS discount_pct
                  FROM mc_order_line_fulfillment olf
                  JOIN mc_journal j
                    ON j.company_id = olf.company_id AND j.id = olf.order_journal_id
                  JOIN mc_voucher_type vt
                    ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
                  JOIN mc_stock_item si
                    ON si.company_id = olf.company_id AND si.id = olf.stock_item_id
                  LEFT JOIN mc_inventory_allocation ia
                    ON ia.company_id = olf.company_id AND ia.id = olf.order_allocation_id
                  JOIN mc_uom u
                    ON u.company_id = si.company_id AND u.id = COALESCE(ia.uom_id, si.base_uom_id)
                  LEFT JOIN mc_ledger pl
                    ON pl.company_id = olf.company_id AND pl.id = olf.party_ledger_id
                 WHERE olf.company_id = ?
                   AND (olf.order_allocation_id = ? OR olf.id = ?)
                   FOR UPDATE OF j, olf
                """,
                (rs, rowNum) -> {
                    OffsetDateTime odt = rs.getObject("preclosed_at", OffsetDateTime.class);
                    return new LockedOrderLine(
                        rs.getObject("fulfillment_id", UUID.class),
                        rs.getObject("order_journal_id", UUID.class),
                        rs.getObject("order_allocation_id", UUID.class),
                        rs.getString("order_ref_no"),
                        rs.getObject("order_date", LocalDate.class),
                        rs.getObject("due_on_date", LocalDate.class),
                        rs.getString("order_type"),
                        rs.getObject("party_ledger_id", UUID.class),
                        rs.getString("party_name"),
                        rs.getObject("stock_item_id", UUID.class),
                        rs.getString("item_name"),
                        rs.getObject("uom_id", UUID.class),
                        rs.getString("uom_symbol"),
                        rs.getBigDecimal("ordered_qty"),
                        rs.getBigDecimal("delivered_received_qty"),
                        rs.getBigDecimal("billed_qty"),
                        rs.getBigDecimal("rejected_qty"),
                        rs.getBigDecimal("preclosed_qty"),
                        rs.getString("preclose_reason"),
                        rs.getObject("preclose_date", LocalDate.class),
                        odt == null ? null : odt.toInstant(),
                        rs.getObject("preclosed_by", UUID.class),
                        rs.getString("tracking_no"),
                        rs.getString("status"),
                        rs.getString("voucher_number"),
                        rs.getLong("master_seq_id"),
                        rs.getLong("version_no"),
                        rs.getBigDecimal("unit_rate"),
                        rs.getBigDecimal("discount_pct")
                    );
                },
                companyId,
                orderAllocationId,
                orderAllocationId
            );

            if (rows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-INV-ORDER-NOT-FOUND",
                    "Order Line Not Found",
                    "Order allocation " + orderAllocationId + " does not exist in company " + companyId + "."
                );
            }

            LockedOrderLine current = rows.getFirst();
            if (finalExpectedVersion != null) {
                CompanyMasterSequenceHelper.assertExpectedVersion(
                    finalExpectedVersion,
                    current.versionNo(),
                    "order"
                );
            }

            BigDecimal netDeliv = current.deliveredQty().subtract(current.rejectedQty()).max(BigDecimal.ZERO);
            BigDecimal currentPendingDeliver = current.orderedQty()
                .subtract(netDeliv)
                .subtract(current.preclosedQty())
                .max(BigDecimal.ZERO);
            BigDecimal currentPendingBill = current.orderedQty()
                .subtract(current.billedQty())
                .subtract(current.preclosedQty())
                .max(BigDecimal.ZERO);
            BigDecimal currentPending = currentPendingDeliver.max(currentPendingBill);

            if (currentPending.compareTo(BigDecimal.ZERO) <= 0 || precloseQty.compareTo(currentPending) > 0) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-INV-PRECLOSE-QTY-INVALID",
                    "Pre-Close Quantity Exceeds Pending Quantity",
                    "precloseQty (" + precloseQty.toPlainString()
                        + ") must be between 0 (exclusive) and remaining pending quantity ("
                        + currentPending.toPlainString() + ")."
                );
            }

            BigDecimal newPreclosed = ValuationService.normalizeQtyScale6(current.preclosedQty().add(precloseQty));
            BigDecimal nextPendingDeliver = current.orderedQty()
                .subtract(netDeliv)
                .subtract(newPreclosed)
                .max(BigDecimal.ZERO);
            BigDecimal nextPendingBill = current.orderedQty()
                .subtract(current.billedQty())
                .subtract(newPreclosed)
                .max(BigDecimal.ZERO);
            BigDecimal nextPending = nextPendingDeliver.max(nextPendingBill);

            boolean fullyDelivered = netDeliv.add(newPreclosed).compareTo(current.orderedQty()) >= 0;
            boolean fullyBilled = current.billedQty().add(newPreclosed).compareTo(current.orderedQty()) >= 0;
            String nextStatus = (fullyDelivered && fullyBilled) ? "PRECLOSED" : "PARTIAL";

            Instant preclosedAt = Instant.now();
            businessJdbcTemplate.update(
                """
                UPDATE mc_order_line_fulfillment
                   SET preclosed_qty = ?,
                       preclose_reason = ?,
                       preclose_date = ?,
                       preclosed_at = ?,
                       preclosed_by = ?,
                       status = ?,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                newPreclosed,
                finalReason,
                precloseDate,
                OffsetDateTime.ofInstant(preclosedAt, ZoneOffset.UTC),
                actor.principalId(),
                nextStatus,
                companyId,
                current.fulfillmentId()
            );

            long nextVersion = current.versionNo() + 1L;
            businessJdbcTemplate.update(
                """
                UPDATE mc_journal
                   SET version_no = ?,
                       alter_id = ?,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                nextVersion,
                seq.alterId(),
                companyId,
                current.orderJournalId()
            );

            Map<String, Object> beforeSnap = buildPrecloseSnapshot(
                current.orderAllocationId(),
                current.orderNo(),
                current.orderedQty(),
                current.deliveredQty(),
                current.billedQty(),
                current.rejectedQty(),
                current.preclosedQty(),
                current.precloseReason(),
                current.precloseDate(),
                current.status()
            );
            Map<String, Object> afterSnap = buildPrecloseSnapshot(
                current.orderAllocationId(),
                current.orderNo(),
                current.orderedQty(),
                current.deliveredQty(),
                current.billedQty(),
                current.rejectedQty(),
                newPreclosed,
                finalReason,
                precloseDate,
                nextStatus
            );

            editLogSnapshotService.recordVersion(
                companyId,
                "VOUCHER",
                current.orderJournalId(),
                current.masterSeqId(),
                seq.alterId(),
                nextVersion,
                "ALTER",
                actor.principalId(),
                actor.username(),
                current.voucherNumber() != null ? current.voucherNumber() : current.orderNo(),
                current.orderDate(),
                beforeSnap,
                afterSnap
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "ORDER_PRECLOSE",
                "ORDER_FULFILLMENT",
                current.orderAllocationId().toString(),
                "SUCCESS",
                null,
                Map.of(
                    "orderRefNo", current.orderNo(),
                    "precloseQty", precloseQty.toPlainString(),
                    "totalPreclosedQty", newPreclosed.toPlainString(),
                    "status", nextStatus,
                    "reason", finalReason,
                    "versionNo", nextVersion
                )
            );

            long overdueDays = 0L;
            if (current.dueDate() != null
                && nextPending.compareTo(BigDecimal.ZERO) > 0
                && precloseDate.isAfter(current.dueDate())) {
                overdueDays = ChronoUnit.DAYS.between(current.dueDate(), precloseDate);
            }
            BigDecimal pendingVal = nextPending.multiply(current.unitRate(), HIGH_PREC)
                .setScale(scale, RoundingMode.HALF_UP);

            return new SupplyChainReportDtos.OpenOrderLineDto(
                current.orderJournalId(),
                current.orderAllocationId(),
                current.orderNo(),
                current.orderDate(),
                current.dueDate(),
                current.orderType(),
                current.partyLedgerId(),
                current.partyLedgerName(),
                current.stockItemId(),
                current.itemName(),
                current.uomId(),
                current.uomSymbol(),
                ExactMoneyValidator.formatPlainDecimal(current.orderedQty()),
                ExactMoneyValidator.formatPlainDecimal(current.deliveredQty()),
                ExactMoneyValidator.formatPlainDecimal(current.billedQty()),
                ExactMoneyValidator.formatPlainDecimal(current.rejectedQty()),
                ExactMoneyValidator.formatPlainDecimal(nextPending),
                current.trackingNo(),
                nextStatus,
                ExactMoneyValidator.formatPlainDecimal(current.unitRate()),
                ExactMoneyValidator.formatPlainDecimal(current.discountPct()),
                ExactMoneyValidator.formatPlainDecimal(newPreclosed),
                finalReason,
                precloseDate,
                preclosedAt,
                actor.principalId(),
                ExactMoneyValidator.formatPlainDecimal(nextPendingDeliver),
                ExactMoneyValidator.formatPlainDecimal(nextPendingBill),
                overdueDays,
                ExactMoneyValidator.formatExactScale(pendingVal, scale),
                nextVersion
            );
        });
    }

    private static Map<String, Object> buildPrecloseSnapshot(
        UUID orderAllocationId,
        String orderRefNo,
        BigDecimal orderedQty,
        BigDecimal deliveredQty,
        BigDecimal billedQty,
        BigDecimal rejectedQty,
        BigDecimal preclosedQty,
        String precloseReason,
        LocalDate precloseDate,
        String status
    ) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("orderAllocationId", orderAllocationId.toString());
        snap.put("orderRefNo", orderRefNo);
        snap.put("orderedQty", ExactMoneyValidator.formatPlainDecimal(orderedQty));
        snap.put("deliveredReceivedQty", ExactMoneyValidator.formatPlainDecimal(deliveredQty));
        snap.put("billedQty", ExactMoneyValidator.formatPlainDecimal(billedQty));
        snap.put("rejectedQty", ExactMoneyValidator.formatPlainDecimal(rejectedQty));
        snap.put("preclosedQty", ExactMoneyValidator.formatPlainDecimal(preclosedQty));
        snap.put("precloseReason", precloseReason);
        snap.put("precloseDate", precloseDate == null ? null : precloseDate.toString());
        snap.put("status", status);
        return snap;
    }

    private record LockedOrderLine(
        UUID fulfillmentId,
        UUID orderJournalId,
        UUID orderAllocationId,
        String orderNo,
        LocalDate orderDate,
        LocalDate dueDate,
        String orderType,
        UUID partyLedgerId,
        String partyLedgerName,
        UUID stockItemId,
        String itemName,
        UUID uomId,
        String uomSymbol,
        BigDecimal orderedQty,
        BigDecimal deliveredQty,
        BigDecimal billedQty,
        BigDecimal rejectedQty,
        BigDecimal preclosedQty,
        String precloseReason,
        LocalDate precloseDate,
        Instant preclosedAt,
        UUID preclosedBy,
        String trackingNo,
        String status,
        String voucherNumber,
        long masterSeqId,
        long versionNo,
        BigDecimal unitRate,
        BigDecimal discountPct
    ) {
    }
}
