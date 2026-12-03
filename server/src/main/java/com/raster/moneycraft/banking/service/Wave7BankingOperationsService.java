package com.raster.moneycraft.banking.service;

import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.accounting.service.VoucherService;
import com.raster.moneycraft.banking.dto.BankingDtos;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.ops.connector.GovernmentIntegrationDtos;
import com.raster.moneycraft.ops.connector.GovernmentIntegrationService;
import com.raster.moneycraft.ops.connector.OutboundConnectorRegistry;
import com.raster.moneycraft.print.service.IndianAmountInWords;
import java.math.BigDecimal;
import java.net.URI;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Wave 7 Banking operations service covering:
 * - 7-bucket Cheque Register & Blank/Cancel Leaf lifecycle (W7-SRV-004, W7-SRV-005)
 * - CTS-2010 Cheque Printing Geometry Configuration & Print Queue / Stamp (W7-SRV-006)
 * - Cash Denomination & Cheque Deposit Slips (W7-SRV-007)
 * - Post-Dated Summary with Projected Balance & Regularize PDC (W7-SRV-008)
 * - Air-Gap-Safe Connected Banking Statement Pull & Payment Instruction Staging (W7-SRV-011)
 */
@Service
public class Wave7BankingOperationsService {

    private static final Set<String> BANK_GROUP_NAMES = Set.of(
        "bank accounts", "bank od a/c", "bank occ a/c"
    );
    private static final Set<String> CASH_GROUP_NAMES = Set.of("cash-in-hand");
    private static final Set<String> MANUAL_LEAF_TARGET_STATUSES = Set.of(
        "BLANK", "CANCELLED", "BLANK_CANCELLED", "SPOILED"
    );
    private static final Set<String> ADMITTED_TRANSFER_MODES = Set.of(
        "NEFT", "RTGS", "IMPS", "UPI", "IFT", "E_FUND_TRANSFER"
    );
    private static final Set<String> STATEMENT_PULL_OPS = Set.of("BANK-STMT-PULL", "BANK-BAL-INQUIRY");
    private static final Set<String> PAYOUT_STAGE_OPS = Set.of(
        "BANK-COMPOSITE-PAYOUT", "BANK-BULK-PAYOUT", "BANK-TRANSFER-PAYMENT", "BANK-CMP-PAYMENT"
    );
    private static final Pattern IFSC_PATTERN = Pattern.compile("^[A-Z]{4}0[A-Z0-9]{6}$");

    private final AuthorityGuard authorityGuard;
    private final RbacAuthorizationService rbacGuard;
    private final AuditChainService auditChainService;
    private final CompanyMasterSequenceHelper sequenceHelper;
    private final BankingAndBrsService bankingAndBrsService;
    private final VoucherService voucherService;
    private final GovernmentIntegrationService governmentIntegrationService;
    private final OutboundConnectorRegistry connectorRegistry;
    private final JdbcTemplate businessJdbcTemplate;
    private final TransactionTemplate businessTxTemplate;

    public Wave7BankingOperationsService(
        AuthorityGuard authorityGuard,
        RbacAuthorizationService rbacGuard,
        AuditChainService auditChainService,
        CompanyMasterSequenceHelper sequenceHelper,
        BankingAndBrsService bankingAndBrsService,
        VoucherService voucherService,
        GovernmentIntegrationService governmentIntegrationService,
        OutboundConnectorRegistry connectorRegistry,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this.authorityGuard = authorityGuard;
        this.rbacGuard = rbacGuard;
        this.auditChainService = auditChainService;
        this.sequenceHelper = sequenceHelper;
        this.bankingAndBrsService = bankingAndBrsService;
        this.voucherService = voucherService;
        this.governmentIntegrationService = governmentIntegrationService;
        this.connectorRegistry = connectorRegistry;
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.businessTxTemplate = new TransactionTemplate(businessTransactionManager);
    }

    // =========================================================================
    // 1. 7-Bucket Cheque Register & Leaf Lifecycle (W7-SRV-004, W7-SRV-005)
    // =========================================================================

    public BankingDtos.ChequeRegisterResponseDto getChequeRegister(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID bankLedgerId,
        UUID chequeBookId,
        String rawStatusBucket,
        String rawSearch,
        String rawFromNumber,
        String rawToNumber,
        String rawMinAmount,
        String rawMaxAmount,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int scale = loadCompanyScale(companyId);

        String bankLedgerName = bankLedgerId != null ? requireLedgerName(companyId, bankLedgerId) : "All Bank Accounts";
        String statusBucketFilter = normalizeOptionalUpper(rawStatusBucket);
        String search = rawSearch != null ? rawSearch.trim().toLowerCase(Locale.ROOT) : "";
        Long fromSeqFilter = parseOptionalNumeric(rawFromNumber);
        Long toSeqFilter = parseOptionalNumeric(rawToNumber);
        BigDecimal minAmt = parseOptionalNonNegativeAmount(rawMinAmount, scale, "minAmount");
        BigDecimal maxAmt = parseOptionalNonNegativeAmount(rawMaxAmount, scale, "maxAmount");

        // Load cheque books in scope
        StringBuilder bookSql = new StringBuilder(
            """
            SELECT cb.id, cb.book_name, cb.bank_ledger_id, l.name AS bank_ledger_name,
                   cb.prefix, cb.from_number, cb.to_number, cb.number_of_leaves
              FROM mc_cheque_book cb
              JOIN mc_ledger l ON l.company_id = cb.company_id AND l.id = cb.bank_ledger_id
             WHERE cb.company_id = ?
            """
        );
        List<Object> bookParams = new ArrayList<>();
        bookParams.add(companyId);
        if (bankLedgerId != null) {
            bookSql.append(" AND cb.bank_ledger_id = ?");
            bookParams.add(bankLedgerId);
        }
        if (chequeBookId != null) {
            bookSql.append(" AND cb.id = ?");
            bookParams.add(chequeBookId);
        }
        bookSql.append(" ORDER BY l.name ASC, cb.from_number ASC, cb.book_name ASC");

        List<ChequeBookMetaRow> books = businessJdbcTemplate.query(
            bookSql.toString(),
            (rs, r) -> new ChequeBookMetaRow(
                rs.getObject("id", UUID.class),
                rs.getString("book_name"),
                rs.getObject("bank_ledger_id", UUID.class),
                rs.getString("bank_ledger_name"),
                rs.getString("prefix"),
                rs.getLong("from_number"),
                rs.getLong("to_number"),
                rs.getInt("number_of_leaves")
            ),
            bookParams.toArray()
        );

        // Load in-range cheque leaves with linked journal & latest bank allocation reconciliation metadata
        StringBuilder leafSql = new StringBuilder(
            """
            SELECT cl.id AS leaf_id, cl.cheque_book_id, cb.book_name, cl.bank_ledger_id,
                   l.name AS bank_ledger_name, cl.cheque_number, cl.leaf_seq, cl.status AS leaf_status,
                   cl.journal_id, j.voucher_number, j.voucher_date,
                   COALESCE(cl.payee_name, ba.favouring_name) AS payee_name,
                   COALESCE(cl.cheque_date, ba.instrument_date, j.voucher_date) AS cheque_date,
                   ba.bankers_date, ba.reconciliation_status,
                   COALESCE(cl.amount, ba.amount, 0) AS effective_amount,
                   cl.printed_at, cl.cancel_reason, cl.cancelled_at, cl.remarks, cl.version_no
              FROM mc_cheque_leaf cl
              JOIN mc_cheque_book cb
                ON cb.company_id = cl.company_id AND cb.id = cl.cheque_book_id
              JOIN mc_ledger l
                ON l.company_id = cl.company_id AND l.id = cl.bank_ledger_id
              LEFT JOIN mc_journal j
                ON j.company_id = cl.company_id AND j.id = cl.journal_id
              LEFT JOIN LATERAL (
                  SELECT b.favouring_name, b.instrument_date, b.bankers_date,
                         b.reconciliation_status, b.amount
                    FROM mc_bank_allocation b
                   WHERE b.company_id = cl.company_id
                     AND b.journal_id = cl.journal_id
                     AND b.bank_ledger_id = cl.bank_ledger_id
                     AND upper(b.transaction_type) = 'CHEQUE'
                   ORDER BY CASE
                                WHEN upper(COALESCE(b.instrument_no, '')) = upper(cl.cheque_number) THEN 0
                                ELSE 1
                            END,
                            b.created_at ASC
                   LIMIT 1
              ) ba ON cl.journal_id IS NOT NULL
             WHERE cl.company_id = ?
            """
        );
        List<Object> leafParams = new ArrayList<>();
        leafParams.add(companyId);
        if (bankLedgerId != null) {
            leafSql.append(" AND cl.bank_ledger_id = ?");
            leafParams.add(bankLedgerId);
        }
        if (chequeBookId != null) {
            leafSql.append(" AND cl.cheque_book_id = ?");
            leafParams.add(chequeBookId);
        }
        leafSql.append(" ORDER BY l.name ASC, cb.from_number ASC, cl.leaf_seq ASC");

        Map<UUID, BookBucketAccumulator> perBookAcc = new LinkedHashMap<>();
        for (ChequeBookMetaRow b : books) {
            perBookAcc.put(b.chequeBookId(), new BookBucketAccumulator(b));
        }

        int availableCount = 0;
        int unreconciledCount = 0;
        int reconciledCount = 0;
        int blankCount = 0;
        int cancelledCount = 0;
        int postDatedCount = 0;
        BigDecimal unreconciledAmt = BigDecimal.ZERO;
        BigDecimal reconciledAmt = BigDecimal.ZERO;
        BigDecimal postDatedAmt = BigDecimal.ZERO;

        Set<String> matchedAllocationKeys = new HashSet<>();
        List<BankingDtos.ChequeRegisterEntryDto> allEntries = new ArrayList<>();

        List<LeafRegisterRow> leafRows = businessJdbcTemplate.query(
            leafSql.toString(),
            (rs, r) -> new LeafRegisterRow(
                rs.getObject("leaf_id", UUID.class),
                rs.getObject("cheque_book_id", UUID.class),
                rs.getString("book_name"),
                rs.getObject("bank_ledger_id", UUID.class),
                rs.getString("bank_ledger_name"),
                rs.getString("cheque_number"),
                rs.getLong("leaf_seq"),
                rs.getString("leaf_status"),
                rs.getObject("journal_id", UUID.class),
                rs.getString("voucher_number"),
                rs.getObject("voucher_date", LocalDate.class),
                rs.getString("payee_name"),
                rs.getObject("cheque_date", LocalDate.class),
                rs.getObject("bankers_date", LocalDate.class),
                rs.getString("reconciliation_status"),
                rs.getBigDecimal("effective_amount"),
                toInstant(rs, "printed_at"),
                rs.getString("cancel_reason"),
                toInstant(rs, "cancelled_at"),
                rs.getString("remarks"),
                rs.getLong("version_no")
            ),
            leafParams.toArray()
        );

        for (LeafRegisterRow row : leafRows) {
            String bucket = classifyChequeLeafBucket(row.leafStatus(), row.bankersDate(), row.reconciliationStatus());
            BigDecimal amt = row.effectiveAmount() != null ? row.effectiveAmount() : BigDecimal.ZERO;
            BookBucketAccumulator acc = perBookAcc.get(row.chequeBookId());
            switch (bucket) {
                case "AVAILABLE" -> {
                    availableCount++;
                    if (acc != null) {
                        acc.available++;
                    }
                }
                case "UNRECONCILED" -> {
                    unreconciledCount++;
                    unreconciledAmt = unreconciledAmt.add(amt);
                    if (acc != null) {
                        acc.unreconciled++;
                    }
                }
                case "RECONCILED" -> {
                    reconciledCount++;
                    reconciledAmt = reconciledAmt.add(amt);
                    if (acc != null) {
                        acc.reconciled++;
                    }
                }
                case "BLANK" -> {
                    blankCount++;
                    if (acc != null) {
                        acc.blank++;
                    }
                }
                case "CANCELLED" -> {
                    cancelledCount++;
                    if (acc != null) {
                        acc.cancelled++;
                    }
                }
                case "POST_DATED" -> {
                    postDatedCount++;
                    postDatedAmt = postDatedAmt.add(amt);
                    if (acc != null) {
                        acc.postDated++;
                    }
                }
                default -> {
                    availableCount++;
                    if (acc != null) {
                        acc.available++;
                    }
                }
            }

            if (row.journalId() != null) {
                matchedAllocationKeys.add(
                    row.journalId() + "|" + row.bankLedgerId() + "|" + row.chequeNumber().toUpperCase(Locale.ROOT)
                );
                matchedAllocationKeys.add(
                    row.journalId() + "|" + row.bankLedgerId() + "|" + row.leafSeq()
                );
            }

            allEntries.add(new BankingDtos.ChequeRegisterEntryDto(
                row.leafId(),
                row.chequeBookId(),
                row.bookName(),
                row.bankLedgerId(),
                row.bankLedgerName(),
                row.chequeNumber(),
                row.leafSeq(),
                bucket,
                row.leafStatus(),
                row.journalId(),
                row.voucherNumber(),
                row.voucherDate(),
                row.payeeName(),
                row.chequeDate(),
                row.bankersDate(),
                amt.signum() > 0 ? ExactMoneyValidator.formatExactScale(amt, scale) : null,
                row.printedAt(),
                row.cancelReason(),
                row.cancelledAt(),
                row.remarks(),
                row.versionNo()
            ));
        }

        // Load OUT_OF_RANGE cheque allocations (posted normal cheque issuances with no matching in-range leaf)
        int outOfRangeCount = 0;
        BigDecimal outOfRangeAmt = BigDecimal.ZERO;
        if (chequeBookId == null) {
            StringBuilder oorSql = new StringBuilder(
                """
                SELECT ba.bank_ledger_id, l.name AS bank_ledger_name, ba.journal_id,
                       j.voucher_number, j.voucher_date, j.is_post_dated,
                       ba.instrument_no, ba.instrument_date, ba.bankers_date,
                       ba.favouring_name, ba.amount, ba.reconciliation_status, j.narration
                  FROM mc_bank_allocation ba
                  JOIN mc_journal j
                    ON j.company_id = ba.company_id AND j.id = ba.journal_id
                  JOIN mc_ledger l
                    ON l.company_id = ba.company_id AND l.id = ba.bank_ledger_id
                 WHERE ba.company_id = ?
                   AND j.status = 'POSTED'
                   AND j.posting_nature = 'NORMAL'
                   AND upper(ba.transaction_type) = 'CHEQUE'
                   AND ba.instrument_no IS NOT NULL
                   AND trim(ba.instrument_no) <> ''
                """
            );
            List<Object> oorParams = new ArrayList<>();
            oorParams.add(companyId);
            if (bankLedgerId != null) {
                oorSql.append(" AND ba.bank_ledger_id = ?");
                oorParams.add(bankLedgerId);
            }
            oorSql.append(" ORDER BY j.voucher_date DESC, ba.instrument_no ASC");

            List<OutOfRangeRow> oorRows = businessJdbcTemplate.query(
                oorSql.toString(),
                (rs, r) -> new OutOfRangeRow(
                    rs.getObject("bank_ledger_id", UUID.class),
                    rs.getString("bank_ledger_name"),
                    rs.getObject("journal_id", UUID.class),
                    rs.getString("voucher_number"),
                    rs.getObject("voucher_date", LocalDate.class),
                    rs.getBoolean("is_post_dated"),
                    rs.getString("instrument_no"),
                    rs.getObject("instrument_date", LocalDate.class),
                    rs.getObject("bankers_date", LocalDate.class),
                    rs.getString("favouring_name"),
                    rs.getBigDecimal("amount"),
                    rs.getString("reconciliation_status"),
                    rs.getString("narration")
                ),
                oorParams.toArray()
            );

            for (OutOfRangeRow oor : oorRows) {
                String inst = oor.instrumentNo().trim();
                String keyByStr = oor.journalId() + "|" + oor.bankLedgerId() + "|" + inst.toUpperCase(Locale.ROOT);
                Long parsedSeq = parseOptionalNumeric(inst);
                String keyBySeq = parsedSeq != null
                    ? oor.journalId() + "|" + oor.bankLedgerId() + "|" + parsedSeq
                    : null;
                if (matchedAllocationKeys.contains(keyByStr)
                    || (keyBySeq != null && matchedAllocationKeys.contains(keyBySeq))) {
                    continue;
                }
                BigDecimal amt = oor.amount() != null ? oor.amount() : BigDecimal.ZERO;
                outOfRangeCount++;
                outOfRangeAmt = outOfRangeAmt.add(amt);
                allEntries.add(new BankingDtos.ChequeRegisterEntryDto(
                    null,
                    null,
                    "OUT OF RANGE",
                    oor.bankLedgerId(),
                    oor.bankLedgerName(),
                    inst,
                    parsedSeq,
                    "OUT_OF_RANGE",
                    oor.isPostDated() ? "POST_DATED" : "ISSUED",
                    oor.journalId(),
                    oor.voucherNumber(),
                    oor.voucherDate(),
                    oor.favouringName(),
                    oor.instrumentDate() != null ? oor.instrumentDate() : oor.voucherDate(),
                    oor.bankersDate(),
                    ExactMoneyValidator.formatExactScale(amt, scale),
                    null,
                    null,
                    null,
                    oor.narration(),
                    1L
                ));
            }
        }

        // Apply filters to entries
        List<BankingDtos.ChequeRegisterEntryDto> filteredEntries = new ArrayList<>();
        for (BankingDtos.ChequeRegisterEntryDto entry : allEntries) {
            if (!statusBucketFilter.isEmpty() && !"ALL".equals(statusBucketFilter)
                && !statusBucketFilter.equals(entry.registerBucket())) {
                continue;
            }
            if (!search.isEmpty() && !matchesChequeSearch(entry, search)) {
                continue;
            }
            if (fromSeqFilter != null || toSeqFilter != null) {
                Long seq = entry.leafSeq() != null ? entry.leafSeq() : parseOptionalNumeric(entry.chequeNumber());
                if (seq == null) {
                    continue;
                }
                if (fromSeqFilter != null && seq < fromSeqFilter) {
                    continue;
                }
                if (toSeqFilter != null && seq > toSeqFilter) {
                    continue;
                }
            }
            if (minAmt != null || maxAmt != null) {
                if (entry.amount() == null) {
                    continue;
                }
                BigDecimal entryAmt = new BigDecimal(entry.amount());
                if (minAmt != null && entryAmt.compareTo(minAmt) < 0) {
                    continue;
                }
                if (maxAmt != null && entryAmt.compareTo(maxAmt) > 0) {
                    continue;
                }
            }
            if (fromDate != null || toDate != null) {
                LocalDate d = entry.chequeDate() != null ? entry.chequeDate() : entry.voucherDate();
                if (d == null) {
                    continue;
                }
                if (fromDate != null && d.isBefore(fromDate)) {
                    continue;
                }
                if (toDate != null && d.isAfter(toDate)) {
                    continue;
                }
            }
            filteredEntries.add(entry);
        }

        List<BankingDtos.ChequeBookRegisterSummaryDto> bookSummaries = perBookAcc.values().stream()
            .map(BookBucketAccumulator::toDto)
            .toList();

        BankingDtos.ChequeRegisterBucketCountsDto bucketCounts = new BankingDtos.ChequeRegisterBucketCountsDto(
            availableCount,
            unreconciledCount,
            reconciledCount,
            blankCount,
            cancelledCount,
            postDatedCount,
            outOfRangeCount,
            leafRows.size(),
            ExactMoneyValidator.formatExactScale(unreconciledAmt, scale),
            ExactMoneyValidator.formatExactScale(reconciledAmt, scale),
            ExactMoneyValidator.formatExactScale(postDatedAmt, scale),
            ExactMoneyValidator.formatExactScale(outOfRangeAmt, scale)
        );

        return new BankingDtos.ChequeRegisterResponseDto(
            bankLedgerId,
            bankLedgerName,
            bucketCounts,
            bookSummaries,
            List.copyOf(filteredEntries)
        );
    }

    public BankingDtos.ChequeLeafDto updateChequeLeafStatus(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID leafId,
        BankingDtos.UpdateChequeLeafStatusRequest req
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);

        String targetStatus = req != null ? normalizeOptionalUpper(req.resolvedStatus()) : "";
        if (!MANUAL_LEAF_TARGET_STATUSES.contains(targetStatus)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-CHEQUE-STATUS-INVALID",
                "Invalid Cheque Leaf Target Status",
                "status must be one of " + MANUAL_LEAF_TARGET_STATUSES + "."
            );
        }
        String reason = req != null && req.reason() != null ? req.reason().trim() : "";
        if (reason.length() < 3) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-REASON-REQUIRED",
                "Mandatory Audit Reason Required",
                "A reason of at least 3 characters is required when marking a cheque leaf " + targetStatus + "."
            );
        }
        if (reason.length() > 255) {
            reason = reason.substring(0, 255);
        }
        String finalReason = reason;

        return businessTxTemplate.execute(tx -> {
            CompanyMasterSequenceHelper.AllocatedMasterSeq meta =
                sequenceHelper.allocateForAlterOrDelete(companyId, false);
            ensurePrincipalProjected(actor);

            List<LockedLeafRow> rows = businessJdbcTemplate.query(
                """
                SELECT id, cheque_book_id, bank_ledger_id, cheque_number, leaf_seq, status, journal_id, version_no
                  FROM mc_cheque_leaf
                 WHERE company_id = ? AND id = ?
                   FOR UPDATE
                """,
                (rs, r) -> new LockedLeafRow(
                    rs.getObject("id", UUID.class),
                    rs.getObject("cheque_book_id", UUID.class),
                    rs.getObject("bank_ledger_id", UUID.class),
                    rs.getString("cheque_number"),
                    rs.getLong("leaf_seq"),
                    rs.getString("status"),
                    rs.getObject("journal_id", UUID.class),
                    rs.getLong("version_no")
                ),
                companyId,
                leafId
            );
            if (rows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-BNK-CHEQUE-LEAF-NOT-FOUND",
                    "Cheque Leaf Not Found",
                    "Cheque leaf " + leafId + " does not exist."
                );
            }
            LockedLeafRow current = rows.getFirst();
            if ("ISSUED".equals(current.status())
                || "POST_DATED".equals(current.status())
                || current.journalId() != null) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-BNK-LEAF-ALREADY-ISSUED",
                    "Cheque Leaf Linked to Active Voucher",
                    "Cheque leaf '" + current.chequeNumber() + "' is currently " + current.status()
                        + " and linked to a voucher; cancel or alter the voucher instead."
                );
            }

            boolean isCancellation = !"BLANK".equals(targetStatus);
            if (isCancellation) {
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_cheque_leaf
                       SET status = ?,
                           cancel_reason = ?,
                           cancelled_at = clock_timestamp(),
                           cancelled_by = ?,
                           remarks = ?,
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE company_id = ? AND id = ?
                    """,
                    targetStatus,
                    finalReason,
                    actor.principalId(),
                    finalReason,
                    companyId,
                    leafId
                );
            } else {
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_cheque_leaf
                       SET status = 'BLANK',
                           remarks = ?,
                           cancel_reason = NULL,
                           cancelled_at = NULL,
                           cancelled_by = NULL,
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE company_id = ? AND id = ?
                    """,
                    finalReason,
                    companyId,
                    leafId
                );
            }

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "CHEQUE_LEAF_STATUS_CHANGE",
                "CHEQUE_LEAF",
                leafId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "chequeNumber", current.chequeNumber(),
                    "priorStatus", current.status(),
                    "newStatus", targetStatus,
                    "reason", finalReason
                )
            );

            return loadSingleChequeLeafDto(companyId, leafId, meta.currencyScale());
        });
    }

    // =========================================================================
    // 2. CTS-2010 Cheque Print Configuration & Print Queue (W7-SRV-006)
    // =========================================================================

    public List<BankingDtos.ChequePrintConfigDto> listChequePrintPresets(
        MoneyCraftPrincipal principal,
        UUID companyId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return ChequePrintConfigPresets.listPresetCatalog();
    }

    public BankingDtos.ChequePrintConfigDto getChequePrintConfig(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID bankLedgerId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        String bankName = requireLedgerName(companyId, bankLedgerId);
        return loadPersistedOrDefaultChequePrintConfig(companyId, bankLedgerId, bankName);
    }

    public BankingDtos.ChequePrintConfigDto upsertChequePrintConfig(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID bankLedgerId,
        BankingDtos.UpsertChequePrintConfigRequest req
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);

        return businessTxTemplate.execute(tx -> {
            sequenceHelper.allocateForAlterOrDelete(companyId, false);
            ensurePrincipalProjected(actor);
            String bankName = requireBankGroupLedger(companyId, bankLedgerId);

            ChequePrintConfigPresets.ValidatedChequeGeometry existingGeom = loadPersistedGeometryOrNull(
                companyId, bankLedgerId
            );
            ChequePrintConfigPresets.ValidatedChequeGeometry validated = ChequePrintConfigPresets.validateAndMerge(
                req, existingGeom
            );

            businessJdbcTemplate.update(
                """
                INSERT INTO mc_cheque_print_config (
                    company_id, bank_ledger_id, template_code, width_mm, height_mm,
                    cross_account_payee, cross_text, print_company_name, signatory_label,
                    payee_x_mm, payee_y_mm, date_x_mm, date_y_mm, date_box_spacing_mm,
                    amount_words_x_mm, amount_words_y_mm, amount_words_line2_y_mm,
                    amount_figures_x_mm, amount_figures_y_mm, font_size_pt,
                    version_no, updated_by, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, clock_timestamp(), clock_timestamp())
                ON CONFLICT (company_id, bank_ledger_id) DO UPDATE SET
                    template_code = EXCLUDED.template_code,
                    width_mm = EXCLUDED.width_mm,
                    height_mm = EXCLUDED.height_mm,
                    cross_account_payee = EXCLUDED.cross_account_payee,
                    cross_text = EXCLUDED.cross_text,
                    print_company_name = EXCLUDED.print_company_name,
                    signatory_label = EXCLUDED.signatory_label,
                    payee_x_mm = EXCLUDED.payee_x_mm,
                    payee_y_mm = EXCLUDED.payee_y_mm,
                    date_x_mm = EXCLUDED.date_x_mm,
                    date_y_mm = EXCLUDED.date_y_mm,
                    date_box_spacing_mm = EXCLUDED.date_box_spacing_mm,
                    amount_words_x_mm = EXCLUDED.amount_words_x_mm,
                    amount_words_y_mm = EXCLUDED.amount_words_y_mm,
                    amount_words_line2_y_mm = EXCLUDED.amount_words_line2_y_mm,
                    amount_figures_x_mm = EXCLUDED.amount_figures_x_mm,
                    amount_figures_y_mm = EXCLUDED.amount_figures_y_mm,
                    font_size_pt = EXCLUDED.font_size_pt,
                    version_no = mc_cheque_print_config.version_no + 1,
                    updated_by = EXCLUDED.updated_by,
                    updated_at = clock_timestamp()
                """,
                companyId,
                bankLedgerId,
                validated.templateCode(),
                validated.widthMm(),
                validated.heightMm(),
                validated.crossAccountPayee(),
                validated.crossText(),
                validated.printCompanyName(),
                validated.signatoryLabel(),
                validated.payeeXMm(),
                validated.payeeYMm(),
                validated.dateXMm(),
                validated.dateYMm(),
                validated.dateBoxSpacingMm(),
                validated.amountWordsXMm(),
                validated.amountWordsYMm(),
                validated.amountWordsLine2YMm(),
                validated.amountFiguresXMm(),
                validated.amountFiguresYMm(),
                validated.fontSizePt(),
                actor.principalId()
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "CHEQUE_PRINT_CONFIG_UPDATE",
                "CHEQUE_PRINT_CONFIG",
                bankLedgerId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "bankLedgerName", bankName,
                    "templateCode", validated.templateCode(),
                    "widthMm", ExactMoneyValidator.formatExactScale(validated.widthMm(), 2),
                    "heightMm", ExactMoneyValidator.formatExactScale(validated.heightMm(), 2)
                )
            );

            return loadPersistedOrDefaultChequePrintConfig(companyId, bankLedgerId, bankName);
        });
    }

    public List<BankingDtos.ChequePendingPrintDto> listPendingPrintCheques(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID bankLedgerId,
        String rawPrintStatus,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int scale = loadCompanyScale(companyId);
        String printStatus = normalizeOptionalUpper(rawPrintStatus);
        if (printStatus.isEmpty()) {
            printStatus = "PENDING";
        }

        StringBuilder sql = new StringBuilder(
            """
            SELECT j.id AS journal_id, cl.id AS leaf_id, ba.bank_ledger_id, l.name AS bank_ledger_name,
                   j.voucher_number, j.voucher_date,
                   COALESCE(cl.cheque_number, ba.instrument_no) AS cheque_number,
                   COALESCE(ba.instrument_date, cl.cheque_date, j.voucher_date) AS cheque_date,
                   COALESCE(NULLIF(trim(ba.favouring_name), ''), cl.payee_name, pl.name, 'Self') AS payee_name,
                   ba.amount, cl.printed_at, j.is_post_dated, ba.reconciliation_status
              FROM mc_bank_allocation ba
              JOIN mc_journal j
                ON j.company_id = ba.company_id AND j.id = ba.journal_id
              JOIN mc_ledger l
                ON l.company_id = ba.company_id AND l.id = ba.bank_ledger_id
              LEFT JOIN mc_ledger pl
                ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
              LEFT JOIN LATERAL (
                  SELECT c.id, c.cheque_number, c.payee_name, c.cheque_date, c.printed_at
                    FROM mc_cheque_leaf c
                   WHERE c.company_id = ba.company_id
                     AND c.journal_id = ba.journal_id
                     AND c.bank_ledger_id = ba.bank_ledger_id
                   ORDER BY CASE
                                WHEN upper(c.cheque_number) = upper(COALESCE(ba.instrument_no, '')) THEN 0
                                ELSE 1
                            END,
                            c.leaf_seq ASC
                   LIMIT 1
              ) cl ON true
             WHERE ba.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND upper(ba.transaction_type) = 'CHEQUE'
               AND trim(ba.side) = 'CR'
            """
        );
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        if (bankLedgerId != null) {
            sql.append(" AND ba.bank_ledger_id = ?");
            params.add(bankLedgerId);
        }
        if (fromDate != null) {
            sql.append(" AND COALESCE(ba.instrument_date, j.voucher_date) >= ?");
            params.add(fromDate);
        }
        if (toDate != null) {
            sql.append(" AND COALESCE(ba.instrument_date, j.voucher_date) <= ?");
            params.add(toDate);
        }
        if ("PENDING".equals(printStatus)) {
            sql.append(" AND cl.printed_at IS NULL");
        } else if ("PRINTED".equals(printStatus)) {
            sql.append(" AND cl.printed_at IS NOT NULL");
        }
        sql.append(" ORDER BY j.voucher_date DESC, j.voucher_number ASC");

        return businessJdbcTemplate.query(
            sql.toString(),
            (rs, r) -> {
                String amtStr = ExactMoneyValidator.formatExactScale(rs.getBigDecimal("amount"), scale);
                Instant printedAt = toInstant(rs, "printed_at");
                return new BankingDtos.ChequePendingPrintDto(
                    rs.getObject("journal_id", UUID.class),
                    rs.getObject("leaf_id", UUID.class),
                    rs.getObject("bank_ledger_id", UUID.class),
                    rs.getString("bank_ledger_name"),
                    rs.getString("voucher_number"),
                    rs.getObject("voucher_date", LocalDate.class),
                    rs.getString("cheque_number"),
                    rs.getObject("cheque_date", LocalDate.class),
                    rs.getString("payee_name"),
                    amtStr,
                    IndianAmountInWords.toIndianRupees(amtStr),
                    printedAt != null,
                    printedAt,
                    rs.getBoolean("is_post_dated"),
                    rs.getString("reconciliation_status")
                );
            },
            params.toArray()
        );
    }

    public PreparedChequePrintBatch prepareChequePrintBatchAndStamp(
        MoneyCraftPrincipal actor,
        UUID companyId,
        BankingDtos.ChequePrintPdfRequest req
    ) {
        rbacGuard.requireCompanyAccess(actor, companyId);
        boolean stampPrinted = req == null || req.stampPrinted() == null || req.stampPrinted();
        boolean omitDate = req != null && Boolean.TRUE.equals(req.omitDate());
        if (stampPrinted) {
            authorityGuard.assertActiveLease();
        }

        return businessTxTemplate.execute(tx -> {
            int scale = loadCompanyScale(companyId);
            String companyName = businessJdbcTemplate.queryForObject(
                "SELECT COALESCE(NULLIF(trim(mailing_name), ''), legal_name) FROM mc_company WHERE id = ?",
                String.class,
                companyId
            );

            Set<UUID> requestedJournals = new LinkedHashSet<>();
            if (req != null && req.journalIds() != null) {
                for (UUID id : req.journalIds()) {
                    if (id != null) {
                        requestedJournals.add(id);
                    }
                }
            }
            Set<UUID> requestedLeaves = new LinkedHashSet<>();
            if (req != null && req.leafIds() != null) {
                for (UUID id : req.leafIds()) {
                    if (id != null) {
                        requestedLeaves.add(id);
                    }
                }
            }

            List<ChequePrintItem> items = new ArrayList<>();
            UUID resolvedBankLedgerId = req != null ? req.bankLedgerId() : null;
            String resolvedBankName = null;

            for (UUID jid : requestedJournals) {
                ChequePrintItem item = loadChequeItemByJournal(companyId, jid, resolvedBankLedgerId, scale);
                items.add(item);
                if (resolvedBankLedgerId == null) {
                    resolvedBankLedgerId = item.bankLedgerId();
                }
                if (resolvedBankName == null) {
                    resolvedBankName = item.bankLedgerName();
                }
            }

            for (UUID lid : requestedLeaves) {
                ChequePrintItem item = loadChequeItemByLeaf(companyId, lid, scale);
                boolean alreadyAdded = items.stream()
                    .anyMatch(existing -> Objects.equals(existing.leafId(), item.leafId())
                        && Objects.equals(existing.journalId(), item.journalId()));
                if (!alreadyAdded) {
                    items.add(item);
                }
                if (resolvedBankLedgerId == null) {
                    resolvedBankLedgerId = item.bankLedgerId();
                }
                if (resolvedBankName == null) {
                    resolvedBankName = item.bankLedgerName();
                }
            }

            if (items.isEmpty() && resolvedBankLedgerId != null) {
                List<BankingDtos.ChequePendingPrintDto> pending = listPendingPrintCheques(
                    actor, companyId, resolvedBankLedgerId, "PENDING", null, null
                );
                for (BankingDtos.ChequePendingPrintDto p : pending) {
                    items.add(new ChequePrintItem(
                        p.journalId(),
                        p.leafId(),
                        p.bankLedgerId(),
                        p.bankLedgerName(),
                        p.voucherNumber(),
                        p.chequeNumber(),
                        p.payeeName(),
                        p.chequeDate(),
                        p.amount(),
                        p.amountInWords()
                    ));
                    if (resolvedBankName == null) {
                        resolvedBankName = p.bankLedgerName();
                    }
                }
            }

            if (items.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-BNK-CHEQUE-SELECTION-EMPTY",
                    "No Printable Cheques Selected",
                    "Select at least one active cheque voucher or leaf (or bank ledger with pending cheques) to print."
                );
            }

            if (resolvedBankName == null && resolvedBankLedgerId != null) {
                resolvedBankName = requireLedgerName(companyId, resolvedBankLedgerId);
            }

            ChequePrintConfigPresets.ValidatedChequeGeometry persistedGeom = resolvedBankLedgerId != null
                ? loadPersistedGeometryOrNull(companyId, resolvedBankLedgerId)
                : null;
            ChequePrintConfigPresets.ValidatedChequeGeometry effectiveGeom =
                (req != null && req.overrideConfig() != null)
                    ? ChequePrintConfigPresets.validateAndMerge(req.overrideConfig(), persistedGeom)
                    : (persistedGeom != null ? persistedGeom : ChequePrintConfigPresets.defaultPreset("CTS_2010_STANDARD"));

            if (stampPrinted) {
                ensurePrincipalProjected(actor);
                List<String> stampedLeafIds = new ArrayList<>();
                for (ChequePrintItem item : items) {
                    if (item.leafId() != null) {
                        int updated = businessJdbcTemplate.update(
                            """
                            UPDATE mc_cheque_leaf
                               SET printed_at = clock_timestamp(),
                                   printed_by = ?,
                                   version_no = version_no + 1,
                                   updated_at = clock_timestamp()
                             WHERE company_id = ? AND id = ?
                            """,
                            actor.principalId(),
                            companyId,
                            item.leafId()
                        );
                        if (updated > 0) {
                            stampedLeafIds.add(item.leafId().toString());
                        }
                    }
                }
                auditChainService.appendCompanyEvent(
                    companyId,
                    actor.principalId(),
                    actor.kind(),
                    "CHEQUE_PRINTED",
                    "CHEQUE_PRINT",
                    resolvedBankLedgerId != null ? resolvedBankLedgerId.toString() : companyId.toString(),
                    "SUCCESS",
                    null,
                    Map.of(
                        "templateCode", effectiveGeom.templateCode(),
                        "chequeCount", items.size(),
                        "stampedLeafCount", stampedLeafIds.size(),
                        "omitDate", omitDate
                    )
                );
            }

            return new PreparedChequePrintBatch(
                companyName != null ? companyName : "MoneyCraft Company",
                resolvedBankLedgerId,
                resolvedBankName != null ? resolvedBankName : "Bank Account",
                effectiveGeom,
                omitDate,
                List.copyOf(items)
            );
        });
    }

    // =========================================================================
    // 3. Deposit Slips — Cash Denominations & Cheque Deposit Slips (W7-SRV-007)
    // =========================================================================

    public BankingDtos.DepositSlipListResponseDto listDepositSlips(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String rawType,
        UUID bankLedgerId,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int scale = loadCompanyScale(companyId);
        String type = normalizeOptionalUpper(rawType);
        if (type.isEmpty()) {
            type = "CHEQUE";
        }
        if (!"CHEQUE".equals(type) && !"CASH".equals(type)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-DEPOSIT-SLIP-TYPE-INVALID",
                "Invalid Deposit Slip Type",
                "type must be CHEQUE or CASH."
            );
        }
        String bankName = bankLedgerId != null ? requireLedgerName(companyId, bankLedgerId) : "All Bank Accounts";

        if ("CHEQUE".equals(type)) {
            StringBuilder sql = new StringBuilder(
                """
                SELECT ba.id AS bank_allocation_id, ba.journal_id, j.voucher_number, j.voucher_date,
                       ba.bank_ledger_id, bl.name AS bank_ledger_name,
                       COALESCE(NULLIF(trim(ba.favouring_name), ''), pl.name, j.narration, 'Party') AS party_name,
                       ba.bank_name AS counterparty_bank_name,
                       ba.instrument_no, ba.instrument_date, ba.transaction_type,
                       ba.amount, ba.reconciliation_status, ba.bankers_date
                  FROM mc_bank_allocation ba
                  JOIN mc_journal j
                    ON j.company_id = ba.company_id AND j.id = ba.journal_id
                  JOIN mc_ledger bl
                    ON bl.company_id = ba.company_id AND bl.id = ba.bank_ledger_id
                  LEFT JOIN mc_ledger pl
                    ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
                 WHERE ba.company_id = ?
                   AND j.status = 'POSTED'
                   AND j.posting_nature = 'NORMAL'
                   AND j.is_post_dated = false
                   AND trim(ba.side) = 'DR'
                   AND upper(ba.transaction_type) IN ('CHEQUE', 'DD')
                """
            );
            List<Object> params = new ArrayList<>();
            params.add(companyId);
            if (bankLedgerId != null) {
                sql.append(" AND ba.bank_ledger_id = ?");
                params.add(bankLedgerId);
            }
            if (fromDate != null) {
                sql.append(" AND j.voucher_date >= ?");
                params.add(fromDate);
            }
            if (toDate != null) {
                sql.append(" AND j.voucher_date <= ?");
                params.add(toDate);
            }
            sql.append(" ORDER BY j.voucher_date DESC, j.voucher_number ASC");

            List<BankingDtos.ChequeDepositSlipItemDto> items = businessJdbcTemplate.query(
                sql.toString(),
                (rs, r) -> new BankingDtos.ChequeDepositSlipItemDto(
                    rs.getObject("bank_allocation_id", UUID.class),
                    rs.getObject("journal_id", UUID.class),
                    rs.getString("voucher_number"),
                    rs.getObject("voucher_date", LocalDate.class),
                    rs.getObject("bank_ledger_id", UUID.class),
                    rs.getString("bank_ledger_name"),
                    rs.getString("party_name"),
                    rs.getString("counterparty_bank_name"),
                    rs.getString("instrument_no"),
                    rs.getObject("instrument_date", LocalDate.class),
                    rs.getString("transaction_type"),
                    ExactMoneyValidator.formatExactScale(rs.getBigDecimal("amount"), scale),
                    rs.getString("reconciliation_status"),
                    rs.getObject("bankers_date", LocalDate.class)
                ),
                params.toArray()
            );
            BigDecimal sum = BigDecimal.ZERO;
            for (BankingDtos.ChequeDepositSlipItemDto i : items) {
                sum = sum.add(new BigDecimal(i.amount()));
            }
            return new BankingDtos.DepositSlipListResponseDto(
                "CHEQUE",
                bankLedgerId,
                bankName,
                fromDate,
                toDate,
                ExactMoneyValidator.formatExactScale(sum, scale),
                items.size(),
                List.copyOf(items),
                List.of()
            );
        }

        // CASH Deposit Slips (Bank DR paired with Cash-in-Hand CR or CASH bank allocation)
        StringBuilder cashSql = new StringBuilder(
            """
            SELECT j.id AS journal_id, j.voucher_number, j.voucher_date,
                   bl.id AS bank_ledger_id, bl.name AS bank_ledger_name,
                   COALESCE(cds.bank_branch, bl.bank_branch) AS bank_branch,
                   SUM(jl.amount) AS cash_amount,
                   cds.id AS slip_id, cds.deposit_date,
                   COALESCE(cds.denom_2000, 0) AS denom_2000,
                   COALESCE(cds.denom_500, 0) AS denom_500,
                   COALESCE(cds.denom_200, 0) AS denom_200,
                   COALESCE(cds.denom_100, 0) AS denom_100,
                   COALESCE(cds.denom_50, 0) AS denom_50,
                   COALESCE(cds.denom_20, 0) AS denom_20,
                   COALESCE(cds.denom_10, 0) AS denom_10,
                   COALESCE(cds.denom_5, 0) AS denom_5,
                   COALESCE(cds.denom_2, 0) AS denom_2,
                   COALESCE(cds.denom_1, 0) AS denom_1,
                   COALESCE(cds.coins_amount, 0) AS coins_amount,
                   COALESCE(cds.total_amount, 0) AS slip_total_amount,
                   cds.remarks AS slip_remarks,
                   COALESCE(cds.version_no, 0) AS slip_version_no
              FROM mc_journal j
              JOIN mc_journal_line jl
                ON jl.company_id = j.company_id AND jl.journal_id = j.id AND trim(jl.side) = 'DR'
              JOIN mc_ledger bl
                ON bl.company_id = jl.company_id AND bl.id = jl.ledger_id
              JOIN mc_account_group bg
                ON bg.company_id = bl.company_id AND bg.id = bl.group_id
              LEFT JOIN mc_cash_deposit_slip cds
                ON cds.company_id = j.company_id AND cds.journal_id = j.id
             WHERE j.company_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND lower(bg.name) IN ('bank accounts', 'bank od a/c', 'bank occ a/c')
               AND (
                   EXISTS (
                       SELECT 1
                         FROM mc_journal_line cl
                         JOIN mc_ledger cash_l ON cash_l.company_id = cl.company_id AND cash_l.id = cl.ledger_id
                         JOIN mc_account_group cg ON cg.company_id = cash_l.company_id AND cg.id = cash_l.group_id
                        WHERE cl.company_id = j.company_id
                          AND cl.journal_id = j.id
                          AND trim(cl.side) = 'CR'
                          AND lower(cg.name) = 'cash-in-hand'
                   )
                   OR EXISTS (
                       SELECT 1
                         FROM mc_bank_allocation ba
                        WHERE ba.company_id = j.company_id
                          AND ba.journal_id = j.id
                          AND ba.bank_ledger_id = bl.id
                          AND trim(ba.side) = 'DR'
                          AND upper(ba.transaction_type) IN ('CASH', 'CASH_DEPOSIT')
                   )
                   OR cds.id IS NOT NULL
               )
            """
        );
        List<Object> params = new ArrayList<>();
        params.add(companyId);
        if (bankLedgerId != null) {
            cashSql.append(" AND bl.id = ?");
            params.add(bankLedgerId);
        }
        if (fromDate != null) {
            cashSql.append(" AND j.voucher_date >= ?");
            params.add(fromDate);
        }
        if (toDate != null) {
            cashSql.append(" AND j.voucher_date <= ?");
            params.add(toDate);
        }
        cashSql.append(
            """
             GROUP BY j.id, j.voucher_number, j.voucher_date, bl.id, bl.name, bl.bank_branch,
                      cds.id, cds.deposit_date, cds.bank_branch, cds.denom_2000, cds.denom_500,
                      cds.denom_200, cds.denom_100, cds.denom_50, cds.denom_20, cds.denom_10,
                      cds.denom_5, cds.denom_2, cds.denom_1, cds.coins_amount, cds.total_amount,
                      cds.remarks, cds.version_no
             ORDER BY j.voucher_date DESC, j.voucher_number ASC
            """
        );

        List<BankingDtos.CashDepositSlipDto> cashItems = businessJdbcTemplate.query(
            cashSql.toString(),
            (rs, r) -> mapCashDepositSlipRow(rs, scale),
            params.toArray()
        );
        BigDecimal sum = BigDecimal.ZERO;
        for (BankingDtos.CashDepositSlipDto c : cashItems) {
            sum = sum.add(new BigDecimal(c.voucherCashAmount()));
        }
        return new BankingDtos.DepositSlipListResponseDto(
            "CASH",
            bankLedgerId,
            bankName,
            fromDate,
            toDate,
            ExactMoneyValidator.formatExactScale(sum, scale),
            cashItems.size(),
            List.of(),
            List.copyOf(cashItems)
        );
    }

    public BankingDtos.CashDepositSlipDto getCashDepositSlip(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID journalId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int scale = loadCompanyScale(companyId);
        return loadCashDepositSlipForJournal(companyId, journalId, scale);
    }

    public BankingDtos.CashDepositSlipDto upsertCashDepositSlip(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID journalId,
        BankingDtos.UpsertCashDepositSlipRequest req
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);

        return businessTxTemplate.execute(tx -> {
            CompanyMasterSequenceHelper.AllocatedMasterSeq meta =
                sequenceHelper.allocateForAlterOrDelete(companyId, false);
            int scale = meta.currencyScale();
            ensurePrincipalProjected(actor);

            CashDepositVoucherContext voucherCtx = resolveCashDepositVoucherContext(
                companyId, journalId, req != null ? req.bankLedgerId() : null
            );

            CashDepositDenominationCalculator.ValidatedDenominations denoms =
                CashDepositDenominationCalculator.validateAndSum(req, scale);
            CashDepositDenominationCalculator.assertMatchesVoucherCashAmount(
                denoms.totalAmount(), voucherCtx.cashAmount(), scale
            );

            LocalDate depositDate = (req != null && req.depositDate() != null)
                ? req.depositDate()
                : voucherCtx.voucherDate();
            String branch = (req != null && req.bankBranch() != null && !req.bankBranch().isBlank())
                ? safeTruncate(req.bankBranch().trim(), 160)
                : voucherCtx.defaultBranch();
            String remarks = (req != null && req.remarks() != null && !req.remarks().isBlank())
                ? safeTruncate(req.remarks().trim(), 255)
                : null;

            UUID slipId = UUID.randomUUID();
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_cash_deposit_slip (
                    id, company_id, journal_id, bank_ledger_id, deposit_date, bank_branch,
                    denom_2000, denom_500, denom_200, denom_100, denom_50,
                    denom_20, denom_10, denom_5, denom_2, denom_1,
                    coins_amount, total_amount, remarks, version_no, updated_by, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, clock_timestamp(), clock_timestamp())
                ON CONFLICT (company_id, journal_id) DO UPDATE SET
                    bank_ledger_id = EXCLUDED.bank_ledger_id,
                    deposit_date = EXCLUDED.deposit_date,
                    bank_branch = EXCLUDED.bank_branch,
                    denom_2000 = EXCLUDED.denom_2000,
                    denom_500 = EXCLUDED.denom_500,
                    denom_200 = EXCLUDED.denom_200,
                    denom_100 = EXCLUDED.denom_100,
                    denom_50 = EXCLUDED.denom_50,
                    denom_20 = EXCLUDED.denom_20,
                    denom_10 = EXCLUDED.denom_10,
                    denom_5 = EXCLUDED.denom_5,
                    denom_2 = EXCLUDED.denom_2,
                    denom_1 = EXCLUDED.denom_1,
                    coins_amount = EXCLUDED.coins_amount,
                    total_amount = EXCLUDED.total_amount,
                    remarks = EXCLUDED.remarks,
                    version_no = mc_cash_deposit_slip.version_no + 1,
                    updated_by = EXCLUDED.updated_by,
                    updated_at = clock_timestamp()
                """,
                slipId,
                companyId,
                journalId,
                voucherCtx.bankLedgerId(),
                depositDate,
                branch,
                denoms.denom2000(),
                denoms.denom500(),
                denoms.denom200(),
                denoms.denom100(),
                denoms.denom50(),
                denoms.denom20(),
                denoms.denom10(),
                denoms.denom5(),
                denoms.denom2(),
                denoms.denom1(),
                denoms.coinsAmount(),
                denoms.totalAmount(),
                remarks,
                actor.principalId()
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "CASH_DEPOSIT_SLIP_SAVE",
                "CASH_DEPOSIT_SLIP",
                journalId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "bankLedgerId", voucherCtx.bankLedgerId().toString(),
                    "depositDate", depositDate.toString(),
                    "totalAmount", ExactMoneyValidator.formatExactScale(denoms.totalAmount(), scale)
                )
            );

            return loadCashDepositSlipForJournal(companyId, journalId, scale);
        });
    }

    // =========================================================================
    // 4. Post-Dated Summary & Regularize PDC (W7-SRV-008)
    // =========================================================================

    public BankingDtos.PostDatedSummaryDto getPostDatedSummary(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID ledgerId,
        LocalDate fromDate,
        LocalDate toDate,
        LocalDate asOfDate,
        String rawStatusFilter
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        int scale = loadCompanyScale(companyId);
        LocalDate effectiveAsOf = asOfDate != null ? asOfDate : LocalDate.now();
        String statusFilter = normalizeOptionalUpper(rawStatusFilter);
        if (statusFilter.isEmpty()) {
            statusFilter = "ALL";
        }
        String ledgerScopeName = ledgerId != null ? requireLedgerName(companyId, ledgerId) : "All Cash & Bank Ledgers";

        // Load all Bank / Cash ledgers (or specifically requested ledger) with current book balance up to effectiveAsOf
        StringBuilder ledgerSql = new StringBuilder(
            """
            SELECT l.id, l.name, g.name AS group_name,
                   CASE
                       WHEN trim(l.opening_side) = 'CR' THEN -COALESCE(l.opening_balance, 0)
                       ELSE COALESCE(l.opening_balance, 0)
                   END AS signed_opening,
                   COALESCE((
                       SELECT SUM(CASE WHEN trim(e.side) = 'DR' THEN e.amount ELSE -e.amount END)
                         FROM mc_entry e
                         JOIN mc_journal j ON j.company_id = e.company_id AND j.id = e.journal_id
                        WHERE e.company_id = l.company_id
                          AND e.ledger_id = l.id
                          AND j.status = 'POSTED'
                          AND j.posting_nature = 'NORMAL'
                          AND j.is_post_dated = false
                          AND e.entry_date <= ?
                   ), 0) AS posted_net
              FROM mc_ledger l
              JOIN mc_account_group g ON g.company_id = l.company_id AND g.id = l.group_id
             WHERE l.company_id = ?
               AND l.active = true
            """
        );
        List<Object> ledgerParams = new ArrayList<>();
        ledgerParams.add(effectiveAsOf);
        ledgerParams.add(companyId);
        if (ledgerId != null) {
            ledgerSql.append(" AND l.id = ?");
            ledgerParams.add(ledgerId);
        } else {
            ledgerSql.append(" AND lower(g.name) IN ('bank accounts', 'bank od a/c', 'bank occ a/c', 'cash-in-hand')");
        }
        ledgerSql.append(" ORDER BY l.name ASC");

        Map<UUID, LedgerBalanceAccumulator> ledgerAccs = new LinkedHashMap<>();
        businessJdbcTemplate.query(
            ledgerSql.toString(),
            rs -> {
                UUID lid = rs.getObject("id", UUID.class);
                BigDecimal currentBal = rs.getBigDecimal("signed_opening").add(rs.getBigDecimal("posted_net"));
                ledgerAccs.put(lid, new LedgerBalanceAccumulator(
                    lid, rs.getString("name"), rs.getString("group_name"), currentBal
                ));
            },
            ledgerParams.toArray()
        );

        // Load all active post-dated vouchers (is_post_dated = true, status <> 'CANCELLED')
        StringBuilder pdcSql = new StringBuilder(
            """
            SELECT j.id AS voucher_id, j.voucher_number, vt.name AS voucher_type_name,
                   j.voucher_date, j.effective_date, j.party_ledger_id, pl.name AS party_ledger_name,
                   j.narration,
                   (
                       SELECT ba.instrument_no
                         FROM mc_bank_allocation ba
                        WHERE ba.company_id = j.company_id AND ba.journal_id = j.id
                          AND ba.instrument_no IS NOT NULL AND trim(ba.instrument_no) <> ''
                        ORDER BY ba.created_at ASC
                        LIMIT 1
                   ) AS instrument_no
              FROM mc_journal j
              JOIN mc_voucher_type vt ON vt.company_id = j.company_id AND vt.id = j.voucher_type_id
              LEFT JOIN mc_ledger pl ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
             WHERE j.company_id = ?
               AND j.is_post_dated = true
               AND j.status <> 'CANCELLED'
            """
        );
        List<Object> pdcParams = new ArrayList<>();
        pdcParams.add(companyId);
        if (fromDate != null) {
            pdcSql.append(" AND j.voucher_date >= ?");
            pdcParams.add(fromDate);
        }
        if (toDate != null) {
            pdcSql.append(" AND j.voucher_date <= ?");
            pdcParams.add(toDate);
        }
        if (ledgerId != null) {
            pdcSql.append(
                """
                 AND EXISTS (
                     SELECT 1 FROM mc_journal_line jl
                      WHERE jl.company_id = j.company_id AND jl.journal_id = j.id AND jl.ledger_id = ?
                 )
                """
            );
            pdcParams.add(ledgerId);
        }
        pdcSql.append(" ORDER BY j.effective_date ASC, j.voucher_date ASC, j.voucher_number ASC");

        List<PdcHeaderRow> pdcHeaders = businessJdbcTemplate.query(
            pdcSql.toString(),
            (rs, r) -> new PdcHeaderRow(
                rs.getObject("voucher_id", UUID.class),
                rs.getString("voucher_number"),
                rs.getString("voucher_type_name"),
                rs.getObject("voucher_date", LocalDate.class),
                rs.getObject("effective_date", LocalDate.class),
                rs.getObject("party_ledger_id", UUID.class),
                rs.getString("party_ledger_name"),
                rs.getString("narration"),
                rs.getString("instrument_no")
            ),
            pdcParams.toArray()
        );

        Map<UUID, List<PdcLineRow>> linesByJournal = new HashMap<>();
        if (!pdcHeaders.isEmpty()) {
            businessJdbcTemplate.query(
                """
                SELECT jl.journal_id, jl.ledger_id, l.name AS ledger_name, g.name AS group_name,
                       trim(jl.side) AS side, jl.amount
                  FROM mc_journal_line jl
                  JOIN mc_journal j ON j.company_id = jl.company_id AND j.id = jl.journal_id
                  JOIN mc_ledger l ON l.company_id = jl.company_id AND l.id = jl.ledger_id
                  JOIN mc_account_group g ON g.company_id = l.company_id AND g.id = l.group_id
                 WHERE jl.company_id = ?
                   AND j.is_post_dated = true
                   AND j.status <> 'CANCELLED'
                 ORDER BY jl.line_no ASC
                """,
                rs -> {
                    UUID jid = rs.getObject("journal_id", UUID.class);
                    linesByJournal.computeIfAbsent(jid, k -> new ArrayList<>()).add(
                        new PdcLineRow(
                            rs.getObject("ledger_id", UUID.class),
                            rs.getString("ledger_name"),
                            rs.getString("group_name"),
                            rs.getString("side"),
                            rs.getBigDecimal("amount")
                        )
                    );
                },
                companyId
            );
        }

        BigDecimal totalCurrentBalance = BigDecimal.ZERO;
        for (LedgerBalanceAccumulator acc : ledgerAccs.values()) {
            totalCurrentBalance = totalCurrentBalance.add(acc.currentBookBalance);
        }

        BigDecimal runningProjected = totalCurrentBalance;
        BigDecimal totalPendingDr = BigDecimal.ZERO;
        BigDecimal totalPendingCr = BigDecimal.ZERO;
        List<BankingDtos.PostDatedVoucherRowDto> rows = new ArrayList<>();

        for (PdcHeaderRow hdr : pdcHeaders) {
            String maturity = classifyPdcMaturity(hdr.effectiveDate(), effectiveAsOf);
            if (!matchesPdcStatusFilter(maturity, statusFilter)) {
                continue;
            }
            List<PdcLineRow> jLines = linesByJournal.getOrDefault(hdr.voucherId(), List.of());

            // Pick target bank/cash line (or explicitly filtered ledgerId)
            UUID focusLedgerId = null;
            String focusLedgerName = null;
            BigDecimal rowDr = BigDecimal.ZERO;
            BigDecimal rowCr = BigDecimal.ZERO;
            UUID fallbackPartyId = hdr.partyLedgerId();
            String fallbackPartyName = hdr.partyLedgerName();

            for (PdcLineRow ln : jLines) {
                boolean isTarget = ledgerId != null
                    ? ledgerId.equals(ln.ledgerId())
                    : isBankOrCashGroup(ln.groupName());
                if (isTarget) {
                    if (focusLedgerId == null) {
                        focusLedgerId = ln.ledgerId();
                        focusLedgerName = ln.ledgerName();
                    }
                    if ("DR".equals(ln.side())) {
                        rowDr = rowDr.add(ln.amount());
                    } else {
                        rowCr = rowCr.add(ln.amount());
                    }
                    LedgerBalanceAccumulator acc = ledgerAccs.get(ln.ledgerId());
                    if (acc != null) {
                        if ("DR".equals(ln.side())) {
                            acc.pendingPdcDr = acc.pendingPdcDr.add(ln.amount());
                        } else {
                            acc.pendingPdcCr = acc.pendingPdcCr.add(ln.amount());
                        }
                        acc.pdcCount++;
                    }
                } else if (fallbackPartyId == null) {
                    fallbackPartyId = ln.ledgerId();
                    fallbackPartyName = ln.ledgerName();
                }
            }

            // Fallback for non-cash/bank PDC journal vouchers
            if (focusLedgerId == null && !jLines.isEmpty()) {
                PdcLineRow first = jLines.getFirst();
                focusLedgerId = first.ledgerId();
                focusLedgerName = first.ledgerName();
                if ("DR".equals(first.side())) {
                    rowDr = first.amount();
                } else {
                    rowCr = first.amount();
                }
            }

            totalPendingDr = totalPendingDr.add(rowDr);
            totalPendingCr = totalPendingCr.add(rowCr);
            runningProjected = runningProjected.add(rowDr).subtract(rowCr);

            rows.add(new BankingDtos.PostDatedVoucherRowDto(
                hdr.voucherId(),
                hdr.voucherNumber(),
                hdr.voucherTypeName(),
                hdr.voucherDate(),
                hdr.effectiveDate(),
                focusLedgerId,
                focusLedgerName,
                fallbackPartyId,
                fallbackPartyName,
                hdr.instrumentNo(),
                ExactMoneyValidator.formatExactScale(rowDr, scale),
                ExactMoneyValidator.formatExactScale(rowCr, scale),
                ExactMoneyValidator.formatExactScale(runningProjected, scale),
                maturity,
                hdr.narration()
            ));
        }

        List<BankingDtos.PostDatedLedgerBalanceDto> perLedger = ledgerAccs.values().stream()
            .map(acc -> acc.toDto(scale))
            .toList();

        BigDecimal projectedBalance = totalCurrentBalance.add(totalPendingDr).subtract(totalPendingCr);
        return new BankingDtos.PostDatedSummaryDto(
            ledgerId,
            ledgerScopeName,
            effectiveAsOf,
            fromDate,
            toDate,
            statusFilter,
            ExactMoneyValidator.formatExactScale(totalCurrentBalance, scale),
            ExactMoneyValidator.formatExactScale(totalPendingDr, scale),
            ExactMoneyValidator.formatExactScale(totalPendingCr, scale),
            ExactMoneyValidator.formatExactScale(projectedBalance, scale),
            rows.size(),
            perLedger,
            List.copyOf(rows)
        );
    }

    public BankingDtos.RegularizePdcResponse regularizePostDatedVoucher(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID voucherId,
        BankingDtos.RegularizePdcRequest req
    ) {
        VoucherService.RegularizedPdcResult result = voucherService.regularizePostDatedVoucher(
            actor,
            companyId,
            voucherId,
            req != null ? req.effectivePostingDate() : null,
            req != null ? req.narration() : null
        );
        return new BankingDtos.RegularizePdcResponse(
            result.voucher().id(),
            result.voucher().voucherNumber(),
            result.voucher().voucherTypeName(),
            result.voucher().effectiveDate(),
            result.voucher().status(),
            result.voucher().isPostDated(),
            result.updatedChequeLeafCount(),
            result.voucher().totalDebit(),
            result.voucher().totalCredit()
        );
    }

    // =========================================================================
    // 5. Air-Gap-Safe Connected Banking Operations (W7-SRV-011)
    // =========================================================================

    public BankingDtos.ConnectedBankStatementPullResponse pullConnectedBankStatement(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID profileId,
        BankingDtos.ConnectedBankStatementPullRequest req
    ) {
        authorityGuard.assertActiveLease();
        GovernmentIntegrationDtos.ConnectedBankingProfileBinding binding =
            governmentIntegrationService.requireActiveConnectedBankingProfile(
                companyId,
                profileId,
                STATEMENT_PULL_OPS,
                "CONNECTED_BANK_STATEMENT_PULL"
            );

        boolean spiEnabled = connectorRegistry.isConnectorSpiEnabled();
        if (!spiEnabled && "PRODUCTION".equals(binding.environment())) {
            governmentIntegrationService.recordConnectedBankingAudit(
                binding,
                actor,
                "CONNECTED_BANK_STATEMENT_PULL",
                "DENIED",
                "MC-CONNECTOR-DISABLED",
                "Blocked PRODUCTION connected banking statement pull while Outbound Connector SPI is disabled."
            );
            throw new MoneyCraftException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "MC-CONNECTOR-DISABLED",
                "Outbound Connector SPI Disabled",
                "Outbound Connector SPI is disabled; PRODUCTION connected banking statement pull is blocked in air-gapped mode."
            );
        }
        if (spiEnabled) {
            connectorRegistry.requireEnabledConnector(binding.connectorCode(), URI.create(binding.probeUri()));
        }

        LocalDate toDate = (req != null && req.toDate() != null) ? req.toDate() : LocalDate.now();
        LocalDate fromDate = (req != null && req.fromDate() != null) ? req.fromDate() : toDate.minusDays(7);
        List<BankingDtos.StructuredStatementLineInput> lines =
            (req != null && req.sandboxLines() != null && !req.sandboxLines().isEmpty())
                ? req.sandboxLines()
                : List.of(
                    new BankingDtos.StructuredStatementLineInput(
                        toDate,
                        toDate,
                        "CB-" + binding.providerCode().substring(0, Math.min(4, binding.providerCode().length())) + "-001",
                        "UTR" + toDate.toString().replace("-", "") + "001",
                        "Connected Banking " + binding.providerCode() + " Sandbox Pull",
                        "0.00",
                        "1000.00",
                        "1000.00"
                    )
                );

        String fileName = "connected-" + binding.providerCode().toLowerCase(Locale.ROOT)
            + "-" + fromDate + "-to-" + toDate + ".csv";
        BankingDtos.BankStatementImportResponse imported = bankingAndBrsService.importBankStatement(
            actor,
            companyId,
            new BankingDtos.ImportBankStatementRequest(
                binding.mappedBankLedgerId(),
                fileName,
                "CSV",
                "CSV",
                null,
                null,
                fromDate,
                toDate,
                "0.00",
                null,
                lines,
                null
            )
        );

        String status = (!spiEnabled || "SANDBOX".equals(binding.environment())) ? "SANDBOX_SIMULATED" : "SUBMITTED";
        String extRef = "STMT-" + binding.providerCode() + "-" + imported.statementImportId().toString().substring(0, 8);
        String note = "Pulled " + imported.importedLinesCount() + " statement line(s) for "
            + binding.mappedBankLedgerName() + " (" + binding.environment() + ").";

        UUID stagingId = businessTxTemplate.execute(tx -> {
            ensurePrincipalProjected(actor);
            UUID id = UUID.randomUUID();
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_connected_bank_payout_staging (
                    id, company_id, bank_ledger_id, gov_profile_id, provider_code, operation_type,
                    journal_id, beneficiary_name, beneficiary_account_masked, beneficiary_ifsc,
                    transfer_mode, amount, status, external_reference, sanitised_note,
                    created_by, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, 'STATEMENT_PULL', NULL, NULL, NULL, NULL, NULL, 0, ?, ?, ?, ?, clock_timestamp(), clock_timestamp())
                """,
                id,
                companyId,
                binding.mappedBankLedgerId(),
                binding.profileId(),
                binding.providerCode(),
                status,
                extRef,
                safeTruncate(note, 512),
                actor.principalId()
            );
            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "CONNECTED_BANK_STATEMENT_PULL",
                "CONNECTED_BANKING",
                id.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "profileId", binding.profileId().toString(),
                    "providerCode", binding.providerCode(),
                    "bankLedgerId", binding.mappedBankLedgerId().toString(),
                    "statementImportId", imported.statementImportId().toString(),
                    "status", status
                )
            );
            return id;
        });

        governmentIntegrationService.recordConnectedBankingAudit(
            binding,
            actor,
            "CONNECTED_BANK_STATEMENT_PULL",
            "SUCCEEDED",
            null,
            note
        );

        return new BankingDtos.ConnectedBankStatementPullResponse(
            stagingId,
            binding.profileId(),
            binding.providerCode(),
            binding.environment(),
            binding.mappedBankLedgerId(),
            binding.mappedBankLedgerName(),
            status,
            extRef,
            note,
            imported
        );
    }

    public BankingDtos.ConnectedBankStagingDto stageConnectedBankPayout(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID profileId,
        BankingDtos.StageConnectedBankPayoutRequest req
    ) {
        authorityGuard.assertActiveLease();
        GovernmentIntegrationDtos.ConnectedBankingProfileBinding binding =
            governmentIntegrationService.requireActiveConnectedBankingProfile(
                companyId,
                profileId,
                PAYOUT_STAGE_OPS,
                "CONNECTED_BANK_PAYOUT_STAGE"
            );

        if (req == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-PAYOUT-INVALID",
                "Payout Payload Required",
                "Connected banking payout staging payload is required."
            );
        }

        boolean dispatchLive = Boolean.TRUE.equals(req.dispatchLive());
        boolean spiEnabled = connectorRegistry.isConnectorSpiEnabled();
        if (dispatchLive && !spiEnabled) {
            governmentIntegrationService.recordConnectedBankingAudit(
                binding,
                actor,
                "CONNECTED_BANK_PAYOUT_DISPATCH",
                "DENIED",
                "MC-CONNECTOR-DISABLED",
                "Blocked live payment dispatch while Outbound Connector SPI is disabled."
            );
            throw new MoneyCraftException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "MC-CONNECTOR-DISABLED",
                "Outbound Connector SPI Disabled",
                "Outbound Connector SPI is disabled; live connected banking payment dispatch is blocked in air-gapped mode."
            );
        }
        if (dispatchLive) {
            connectorRegistry.requireEnabledConnector(binding.connectorCode(), URI.create(binding.probeUri()));
        }

        String beneficiaryName = req.beneficiaryName() != null ? req.beneficiaryName().trim() : "";
        if (beneficiaryName.isEmpty() || beneficiaryName.length() > 200) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-PAYOUT-BENEFICIARY-REQUIRED",
                "Beneficiary Name Required",
                "beneficiaryName is required (1..200 characters)."
            );
        }
        String rawAccount = req.beneficiaryAccountNo() != null ? req.beneficiaryAccountNo().trim() : "";
        if (rawAccount.length() < 4 || rawAccount.length() > 34) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-PAYOUT-ACCOUNT-INVALID",
                "Invalid Beneficiary Account Number",
                "beneficiaryAccountNo must be 4..34 characters."
            );
        }
        String maskedAccount = maskAccountNumber(rawAccount);

        String ifsc = req.beneficiaryIfsc() != null ? req.beneficiaryIfsc().trim().toUpperCase(Locale.ROOT) : "";
        if (!IFSC_PATTERN.matcher(ifsc).matches()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-PAYOUT-IFSC-INVALID",
                "Invalid Beneficiary IFSC",
                "beneficiaryIfsc must match 11-character Indian IFSC format (e.g., HDFC0000240)."
            );
        }

        String transferMode = normalizeOptionalUpper(req.transferMode());
        if (transferMode.isEmpty()) {
            transferMode = "NEFT";
        }
        if (!ADMITTED_TRANSFER_MODES.contains(transferMode)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-PAYOUT-MODE-INVALID",
                "Unsupported Transfer Mode",
                "transferMode must be one of " + ADMITTED_TRANSFER_MODES + "."
            );
        }

        int scale = loadCompanyScale(companyId);
        BigDecimal amount = ExactMoneyValidator.parseAndValidateBoundedDecimal(
            req.amount(), scale, null, null, true, "amount"
        );
        String finalMode = transferMode;
        String status = dispatchLive
            ? ("SANDBOX".equals(binding.environment()) ? "SANDBOX_SIMULATED" : "SUBMITTED")
            : "STAGED";
        String extRef = "PAY-" + binding.providerCode() + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        String note = (req.remarks() != null && !req.remarks().isBlank())
            ? safeTruncate(req.remarks().trim(), 512)
            : ("Staged " + finalMode + " payout to " + beneficiaryName + " (" + maskedAccount + ") — air-gap safe.");

        BankingDtos.ConnectedBankStagingDto saved = businessTxTemplate.execute(tx -> {
            ensurePrincipalProjected(actor);
            if (req.journalId() != null) {
                List<String> statuses = businessJdbcTemplate.query(
                    "SELECT status FROM mc_journal WHERE company_id = ? AND id = ?",
                    (rs, r) -> rs.getString("status"),
                    companyId,
                    req.journalId()
                );
                if (statuses.isEmpty()) {
                    throw new MoneyCraftException(
                        HttpStatus.NOT_FOUND,
                        "MC-ACC-VOUCHER-NOT-FOUND",
                        "Linked Voucher Not Found",
                        "Journal " + req.journalId() + " does not exist."
                    );
                }
                if ("CANCELLED".equals(statuses.getFirst())) {
                    throw new MoneyCraftException(
                        HttpStatus.CONFLICT,
                        "MC-BNK-PAYOUT-VOUCHER-CANCELLED",
                        "Linked Voucher Cancelled",
                        "Cannot stage a payout for a cancelled voucher."
                    );
                }
            }

            UUID id = UUID.randomUUID();
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_connected_bank_payout_staging (
                    id, company_id, bank_ledger_id, gov_profile_id, provider_code, operation_type,
                    journal_id, beneficiary_name, beneficiary_account_masked, beneficiary_ifsc,
                    transfer_mode, amount, status, external_reference, sanitised_note,
                    created_by, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, 'PAYMENT_INSTRUCTION', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, clock_timestamp(), clock_timestamp())
                """,
                id,
                companyId,
                binding.mappedBankLedgerId(),
                binding.profileId(),
                binding.providerCode(),
                req.journalId(),
                beneficiaryName,
                maskedAccount,
                ifsc,
                finalMode,
                amount,
                status,
                extRef,
                note,
                actor.principalId()
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "CONNECTED_BANK_PAYOUT_STAGE",
                "CONNECTED_BANKING",
                id.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "profileId", binding.profileId().toString(),
                    "providerCode", binding.providerCode(),
                    "transferMode", finalMode,
                    "amount", ExactMoneyValidator.formatExactScale(amount, scale),
                    "beneficiaryAccountMasked", maskedAccount,
                    "status", status
                )
            );

            return loadConnectedBankStagingRow(companyId, id, scale);
        });

        governmentIntegrationService.recordConnectedBankingAudit(
            binding,
            actor,
            "CONNECTED_BANK_PAYOUT_STAGE",
            "SUCCEEDED",
            null,
            "Staged " + finalMode + " instruction (" + status + ") for " + maskedAccount
                + " amount INR " + ExactMoneyValidator.formatExactScale(amount, scale) + "."
        );

        return saved;
    }

    public List<BankingDtos.ConnectedBankStagingDto> listConnectedBankStaging(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID profileId
    ) {
        governmentIntegrationService.requireConnectedBankingProfileForRead(companyId, profileId);
        int scale = loadCompanyScale(companyId);
        return businessJdbcTemplate.query(
            """
            SELECT s.id, s.company_id, s.bank_ledger_id, l.name AS bank_ledger_name,
                   s.gov_profile_id, s.provider_code, s.operation_type, s.journal_id,
                   s.beneficiary_name, s.beneficiary_account_masked, s.beneficiary_ifsc,
                   s.transfer_mode, s.amount, s.status, s.external_reference, s.sanitised_note,
                   s.created_by, s.created_at, s.updated_at
              FROM mc_connected_bank_payout_staging s
              JOIN mc_ledger l ON l.company_id = s.company_id AND l.id = s.bank_ledger_id
             WHERE s.company_id = ? AND s.gov_profile_id = ?
             ORDER BY s.created_at DESC, s.id DESC
             LIMIT 200
            """,
            (rs, r) -> mapConnectedBankStagingRow(rs, scale),
            companyId,
            profileId
        );
    }

    // =========================================================================
    // Internal helpers
    // =========================================================================

    static String classifyChequeLeafBucket(String leafStatus, LocalDate bankersDate, String reconciliationStatus) {
        if (leafStatus == null) {
            return "AVAILABLE";
        }
        return switch (leafStatus.trim().toUpperCase(Locale.ROOT)) {
            case "AVAILABLE" -> "AVAILABLE";
            case "BLANK" -> "BLANK";
            case "CANCELLED", "BLANK_CANCELLED", "SPOILED" -> "CANCELLED";
            case "POST_DATED" -> "POST_DATED";
            case "ISSUED" -> (bankersDate != null || "RECONCILED".equalsIgnoreCase(reconciliationStatus))
                ? "RECONCILED"
                : "UNRECONCILED";
            default -> "AVAILABLE";
        };
    }

    static String classifyPdcMaturity(LocalDate effectiveDate, LocalDate asOfDate) {
        if (effectiveDate == null || asOfDate == null) {
            return "FUTURE";
        }
        if (effectiveDate.isBefore(asOfDate)) {
            return "OVERDUE_FOR_REGULARIZATION";
        }
        if (effectiveDate.isEqual(asOfDate)) {
            return "DUE_TODAY";
        }
        return "FUTURE";
    }

    static boolean matchesPdcStatusFilter(String maturity, String filter) {
        if (filter == null || filter.isBlank() || "ALL".equals(filter)) {
            return true;
        }
        return switch (filter) {
            case "OVERDUE", "OVERDUE_FOR_REGULARIZATION" -> "OVERDUE_FOR_REGULARIZATION".equals(maturity);
            case "DUE_TODAY" -> "DUE_TODAY".equals(maturity);
            case "FUTURE" -> "FUTURE".equals(maturity);
            case "DUE", "DUE_OR_OVERDUE" ->
                "OVERDUE_FOR_REGULARIZATION".equals(maturity) || "DUE_TODAY".equals(maturity);
            default -> true;
        };
    }

    static String maskAccountNumber(String rawAccount) {
        String clean = rawAccount.replaceAll("\\s+", "");
        if (clean.length() <= 4) {
            return "XXXX";
        }
        return "XXXX" + clean.substring(clean.length() - 4);
    }

    private static boolean matchesChequeSearch(BankingDtos.ChequeRegisterEntryDto entry, String search) {
        return containsIgnoreCase(entry.chequeNumber(), search)
            || containsIgnoreCase(entry.payeeName(), search)
            || containsIgnoreCase(entry.voucherNumber(), search)
            || containsIgnoreCase(entry.bookName(), search)
            || containsIgnoreCase(entry.bankLedgerName(), search)
            || containsIgnoreCase(entry.remarks(), search)
            || containsIgnoreCase(entry.cancelReason(), search);
    }

    private static boolean containsIgnoreCase(String value, String needleLower) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needleLower);
    }

    private ChequePrintItem loadChequeItemByJournal(
        UUID companyId,
        UUID journalId,
        UUID optionalBankLedgerId,
        int scale
    ) {
        List<ChequeJournalLookupRow> rows = businessJdbcTemplate.query(
            """
            SELECT j.id AS journal_id, j.status AS journal_status, j.voucher_number, j.voucher_date,
                   ba.bank_ledger_id, l.name AS bank_ledger_name,
                   COALESCE(cl.id, NULL) AS leaf_id,
                   COALESCE(cl.status, 'ISSUED') AS leaf_status,
                   COALESCE(cl.cheque_number, ba.instrument_no, j.voucher_number) AS cheque_number,
                   COALESCE(ba.instrument_date, cl.cheque_date, j.voucher_date) AS cheque_date,
                   COALESCE(NULLIF(trim(ba.favouring_name), ''), cl.payee_name, pl.name, 'Self') AS payee_name,
                   ba.amount
              FROM mc_journal j
              JOIN mc_bank_allocation ba
                ON ba.company_id = j.company_id AND ba.journal_id = j.id
               AND upper(ba.transaction_type) = 'CHEQUE'
              JOIN mc_ledger l
                ON l.company_id = ba.company_id AND l.id = ba.bank_ledger_id
              LEFT JOIN mc_ledger pl
                ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
              LEFT JOIN LATERAL (
                  SELECT c.id, c.status, c.cheque_number, c.cheque_date, c.payee_name
                    FROM mc_cheque_leaf c
                   WHERE c.company_id = ba.company_id
                     AND c.journal_id = ba.journal_id
                     AND c.bank_ledger_id = ba.bank_ledger_id
                   ORDER BY CASE WHEN upper(c.cheque_number) = upper(COALESCE(ba.instrument_no, '')) THEN 0 ELSE 1 END
                   LIMIT 1
              ) cl ON true
             WHERE j.company_id = ? AND j.id = ?
             ORDER BY CASE WHEN ?::uuid IS NOT NULL AND ba.bank_ledger_id = ?::uuid THEN 0 ELSE 1 END,
                      ba.created_at ASC
             LIMIT 1
            """,
            (rs, r) -> new ChequeJournalLookupRow(
                rs.getObject("journal_id", UUID.class),
                rs.getString("journal_status"),
                rs.getString("voucher_number"),
                rs.getObject("voucher_date", LocalDate.class),
                rs.getObject("bank_ledger_id", UUID.class),
                rs.getString("bank_ledger_name"),
                rs.getObject("leaf_id", UUID.class),
                rs.getString("leaf_status"),
                rs.getString("cheque_number"),
                rs.getObject("cheque_date", LocalDate.class),
                rs.getString("payee_name"),
                rs.getBigDecimal("amount")
            ),
            companyId,
            journalId,
            optionalBankLedgerId,
            optionalBankLedgerId
        );
        if (rows.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-BNK-CHEQUE-VOUCHER-NOT-FOUND",
                "Cheque Allocation Not Found",
                "No cheque bank allocation found on voucher " + journalId + "."
            );
        }
        ChequeJournalLookupRow row = rows.getFirst();
        if ("CANCELLED".equals(row.journalStatus())
            || Set.of("CANCELLED", "BLANK_CANCELLED", "SPOILED").contains(row.leafStatus())) {
            throw new MoneyCraftException(
                HttpStatus.CONFLICT,
                "MC-BNK-CHEQUE-CANCELLED",
                "Cancelled Cheque Cannot Be Printed",
                "Voucher '" + row.voucherNumber() + "' / cheque '" + row.chequeNumber() + "' is cancelled."
            );
        }
        String amt = ExactMoneyValidator.formatExactScale(row.amount(), scale);
        return new ChequePrintItem(
            row.journalId(),
            row.leafId(),
            row.bankLedgerId(),
            row.bankLedgerName(),
            row.voucherNumber(),
            row.chequeNumber(),
            row.payeeName(),
            row.chequeDate(),
            amt,
            IndianAmountInWords.toIndianRupees(amt)
        );
    }

    private ChequePrintItem loadChequeItemByLeaf(UUID companyId, UUID leafId, int scale) {
        List<ChequeJournalLookupRow> rows = businessJdbcTemplate.query(
            """
            SELECT cl.journal_id, COALESCE(j.status, 'POSTED') AS journal_status,
                   j.voucher_number, j.voucher_date,
                   cl.bank_ledger_id, l.name AS bank_ledger_name,
                   cl.id AS leaf_id, cl.status AS leaf_status,
                   cl.cheque_number,
                   COALESCE(cl.cheque_date, j.voucher_date) AS cheque_date,
                   COALESCE(cl.payee_name, pl.name, 'Self') AS payee_name,
                   COALESCE(cl.amount, 0) AS amount
              FROM mc_cheque_leaf cl
              JOIN mc_ledger l ON l.company_id = cl.company_id AND l.id = cl.bank_ledger_id
              LEFT JOIN mc_journal j ON j.company_id = cl.company_id AND j.id = cl.journal_id
              LEFT JOIN mc_ledger pl ON pl.company_id = j.company_id AND pl.id = j.party_ledger_id
             WHERE cl.company_id = ? AND cl.id = ?
            """,
            (rs, r) -> new ChequeJournalLookupRow(
                rs.getObject("journal_id", UUID.class),
                rs.getString("journal_status"),
                rs.getString("voucher_number"),
                rs.getObject("voucher_date", LocalDate.class),
                rs.getObject("bank_ledger_id", UUID.class),
                rs.getString("bank_ledger_name"),
                rs.getObject("leaf_id", UUID.class),
                rs.getString("leaf_status"),
                rs.getString("cheque_number"),
                rs.getObject("cheque_date", LocalDate.class),
                rs.getString("payee_name"),
                rs.getBigDecimal("amount")
            ),
            companyId,
            leafId
        );
        if (rows.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-BNK-CHEQUE-LEAF-NOT-FOUND",
                "Cheque Leaf Not Found",
                "Cheque leaf " + leafId + " does not exist."
            );
        }
        ChequeJournalLookupRow row = rows.getFirst();
        if ("CANCELLED".equals(row.journalStatus())
            || Set.of("CANCELLED", "BLANK_CANCELLED", "SPOILED").contains(row.leafStatus())) {
            throw new MoneyCraftException(
                HttpStatus.CONFLICT,
                "MC-BNK-CHEQUE-CANCELLED",
                "Cancelled Cheque Cannot Be Printed",
                "Cheque leaf '" + row.chequeNumber() + "' is in status " + row.leafStatus() + "."
            );
        }
        if (row.amount() == null || row.amount().signum() <= 0) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-CHEQUE-AMOUNT-MISSING",
                "Cheque Amount Missing",
                "Cheque leaf '" + row.chequeNumber() + "' has no issued amount to print."
            );
        }
        String amt = ExactMoneyValidator.formatExactScale(row.amount(), scale);
        return new ChequePrintItem(
            row.journalId(),
            row.leafId(),
            row.bankLedgerId(),
            row.bankLedgerName(),
            row.voucherNumber(),
            row.chequeNumber(),
            row.payeeName(),
            row.chequeDate(),
            amt,
            IndianAmountInWords.toIndianRupees(amt)
        );
    }

    private BankingDtos.ChequePrintConfigDto loadPersistedOrDefaultChequePrintConfig(
        UUID companyId,
        UUID bankLedgerId,
        String bankName
    ) {
        List<BankingDtos.ChequePrintConfigDto> rows = businessJdbcTemplate.query(
            """
            SELECT template_code, width_mm, height_mm, cross_account_payee, cross_text,
                   print_company_name, signatory_label, payee_x_mm, payee_y_mm,
                   date_x_mm, date_y_mm, date_box_spacing_mm,
                   amount_words_x_mm, amount_words_y_mm, amount_words_line2_y_mm,
                   amount_figures_x_mm, amount_figures_y_mm, font_size_pt,
                   version_no, updated_by, updated_at
              FROM mc_cheque_print_config
             WHERE company_id = ? AND bank_ledger_id = ?
            """,
            (rs, r) -> new ChequePrintConfigPresets.ValidatedChequeGeometry(
                rs.getString("template_code"),
                rs.getBigDecimal("width_mm"),
                rs.getBigDecimal("height_mm"),
                rs.getBoolean("cross_account_payee"),
                rs.getString("cross_text"),
                rs.getBoolean("print_company_name"),
                rs.getString("signatory_label"),
                rs.getBigDecimal("payee_x_mm"),
                rs.getBigDecimal("payee_y_mm"),
                rs.getBigDecimal("date_x_mm"),
                rs.getBigDecimal("date_y_mm"),
                rs.getBigDecimal("date_box_spacing_mm"),
                rs.getBigDecimal("amount_words_x_mm"),
                rs.getBigDecimal("amount_words_y_mm"),
                rs.getBigDecimal("amount_words_line2_y_mm"),
                rs.getBigDecimal("amount_figures_x_mm"),
                rs.getBigDecimal("amount_figures_y_mm"),
                rs.getBigDecimal("font_size_pt")
            ).toDto(
                companyId,
                bankLedgerId,
                bankName,
                rs.getLong("version_no"),
                rs.getObject("updated_by", UUID.class),
                toInstant(rs, "updated_at")
            ),
            companyId,
            bankLedgerId
        );
        if (!rows.isEmpty()) {
            return rows.getFirst();
        }
        return ChequePrintConfigPresets.defaultPreset("CTS_2010_STANDARD")
            .toDto(companyId, bankLedgerId, bankName, 1L, null, null);
    }

    private ChequePrintConfigPresets.ValidatedChequeGeometry loadPersistedGeometryOrNull(
        UUID companyId,
        UUID bankLedgerId
    ) {
        List<ChequePrintConfigPresets.ValidatedChequeGeometry> rows = businessJdbcTemplate.query(
            """
            SELECT template_code, width_mm, height_mm, cross_account_payee, cross_text,
                   print_company_name, signatory_label, payee_x_mm, payee_y_mm,
                   date_x_mm, date_y_mm, date_box_spacing_mm,
                   amount_words_x_mm, amount_words_y_mm, amount_words_line2_y_mm,
                   amount_figures_x_mm, amount_figures_y_mm, font_size_pt
              FROM mc_cheque_print_config
             WHERE company_id = ? AND bank_ledger_id = ?
            """,
            (rs, r) -> new ChequePrintConfigPresets.ValidatedChequeGeometry(
                rs.getString("template_code"),
                rs.getBigDecimal("width_mm"),
                rs.getBigDecimal("height_mm"),
                rs.getBoolean("cross_account_payee"),
                rs.getString("cross_text"),
                rs.getBoolean("print_company_name"),
                rs.getString("signatory_label"),
                rs.getBigDecimal("payee_x_mm"),
                rs.getBigDecimal("payee_y_mm"),
                rs.getBigDecimal("date_x_mm"),
                rs.getBigDecimal("date_y_mm"),
                rs.getBigDecimal("date_box_spacing_mm"),
                rs.getBigDecimal("amount_words_x_mm"),
                rs.getBigDecimal("amount_words_y_mm"),
                rs.getBigDecimal("amount_words_line2_y_mm"),
                rs.getBigDecimal("amount_figures_x_mm"),
                rs.getBigDecimal("amount_figures_y_mm"),
                rs.getBigDecimal("font_size_pt")
            ),
            companyId,
            bankLedgerId
        );
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private CashDepositVoucherContext resolveCashDepositVoucherContext(
        UUID companyId,
        UUID journalId,
        UUID explicitBankLedgerId
    ) {
        List<CashDepositVoucherContext> rows = businessJdbcTemplate.query(
            """
            SELECT j.id, j.status, j.posting_nature, j.voucher_date,
                   bl.id AS bank_ledger_id, bl.name AS bank_ledger_name, bl.bank_branch,
                   SUM(jl.amount) AS cash_amount
              FROM mc_journal j
              JOIN mc_journal_line jl
                ON jl.company_id = j.company_id AND jl.journal_id = j.id AND trim(jl.side) = 'DR'
              JOIN mc_ledger bl
                ON bl.company_id = jl.company_id AND bl.id = jl.ledger_id
              JOIN mc_account_group bg
                ON bg.company_id = bl.company_id AND bg.id = bl.group_id
             WHERE j.company_id = ?
               AND j.id = ?
               AND lower(bg.name) IN ('bank accounts', 'bank od a/c', 'bank occ a/c')
               AND (?::uuid IS NULL OR bl.id = ?::uuid)
             GROUP BY j.id, j.status, j.posting_nature, j.voucher_date, bl.id, bl.name, bl.bank_branch
             ORDER BY bl.name ASC
             LIMIT 1
            """,
            (rs, r) -> new CashDepositVoucherContext(
                rs.getObject("id", UUID.class),
                rs.getString("status"),
                rs.getString("posting_nature"),
                rs.getObject("voucher_date", LocalDate.class),
                rs.getObject("bank_ledger_id", UUID.class),
                rs.getString("bank_ledger_name"),
                rs.getString("bank_branch"),
                rs.getBigDecimal("cash_amount")
            ),
            companyId,
            journalId,
            explicitBankLedgerId,
            explicitBankLedgerId
        );
        if (rows.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-BNK-CASH-DEPOSIT-VOUCHER-NOT-FOUND",
                "Cash Deposit Bank Voucher Not Found",
                "No active bank deposit debit entry found for voucher " + journalId + "."
            );
        }
        CashDepositVoucherContext ctx = rows.getFirst();
        if (!"POSTED".equals(ctx.status()) || !"NORMAL".equals(ctx.postingNature())) {
            throw new MoneyCraftException(
                HttpStatus.CONFLICT,
                "MC-BNK-VOUCHER-NOT-POSTED",
                "Voucher Must Be Posted",
                "Cash deposit denominations can only be saved on POSTED NORMAL vouchers."
            );
        }
        return ctx;
    }

    private BankingDtos.CashDepositSlipDto loadCashDepositSlipForJournal(UUID companyId, UUID journalId, int scale) {
        List<BankingDtos.CashDepositSlipDto> rows = businessJdbcTemplate.query(
            """
            SELECT j.id AS journal_id, j.voucher_number, j.voucher_date,
                   bl.id AS bank_ledger_id, bl.name AS bank_ledger_name,
                   COALESCE(cds.bank_branch, bl.bank_branch) AS bank_branch,
                   SUM(jl.amount) AS cash_amount,
                   cds.id AS slip_id, cds.deposit_date,
                   COALESCE(cds.denom_2000, 0) AS denom_2000,
                   COALESCE(cds.denom_500, 0) AS denom_500,
                   COALESCE(cds.denom_200, 0) AS denom_200,
                   COALESCE(cds.denom_100, 0) AS denom_100,
                   COALESCE(cds.denom_50, 0) AS denom_50,
                   COALESCE(cds.denom_20, 0) AS denom_20,
                   COALESCE(cds.denom_10, 0) AS denom_10,
                   COALESCE(cds.denom_5, 0) AS denom_5,
                   COALESCE(cds.denom_2, 0) AS denom_2,
                   COALESCE(cds.denom_1, 0) AS denom_1,
                   COALESCE(cds.coins_amount, 0) AS coins_amount,
                   COALESCE(cds.total_amount, 0) AS slip_total_amount,
                   cds.remarks AS slip_remarks,
                   COALESCE(cds.version_no, 0) AS slip_version_no
              FROM mc_journal j
              JOIN mc_journal_line jl
                ON jl.company_id = j.company_id AND jl.journal_id = j.id AND trim(jl.side) = 'DR'
              JOIN mc_ledger bl
                ON bl.company_id = jl.company_id AND bl.id = jl.ledger_id
              JOIN mc_account_group bg
                ON bg.company_id = bl.company_id AND bg.id = bl.group_id
              LEFT JOIN mc_cash_deposit_slip cds
                ON cds.company_id = j.company_id AND cds.journal_id = j.id
             WHERE j.company_id = ?
               AND j.id = ?
               AND lower(bg.name) IN ('bank accounts', 'bank od a/c', 'bank occ a/c')
             GROUP BY j.id, j.voucher_number, j.voucher_date, bl.id, bl.name, bl.bank_branch,
                      cds.id, cds.deposit_date, cds.bank_branch, cds.denom_2000, cds.denom_500,
                      cds.denom_200, cds.denom_100, cds.denom_50, cds.denom_20, cds.denom_10,
                      cds.denom_5, cds.denom_2, cds.denom_1, cds.coins_amount, cds.total_amount,
                      cds.remarks, cds.version_no
             LIMIT 1
            """,
            (rs, r) -> mapCashDepositSlipRow(rs, scale),
            companyId,
            journalId
        );
        if (rows.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-BNK-CASH-DEPOSIT-VOUCHER-NOT-FOUND",
                "Cash Deposit Voucher Not Found",
                "No cash deposit slip voucher found for " + journalId + "."
            );
        }
        return rows.getFirst();
    }

    private BankingDtos.CashDepositSlipDto mapCashDepositSlipRow(ResultSet rs, int scale) throws SQLException {
        UUID slipId = rs.getObject("slip_id", UUID.class);
        LocalDate vchDate = rs.getObject("voucher_date", LocalDate.class);
        LocalDate depDate = rs.getObject("deposit_date", LocalDate.class);
        BigDecimal cashAmt = rs.getBigDecimal("cash_amount");
        BigDecimal slipTotal = rs.getBigDecimal("slip_total_amount");
        BigDecimal variance = cashAmt.subtract(slipTotal);
        boolean reconciled = slipId != null && variance.signum() == 0;
        return new BankingDtos.CashDepositSlipDto(
            slipId,
            rs.getObject("journal_id", UUID.class),
            rs.getString("voucher_number"),
            vchDate,
            rs.getObject("bank_ledger_id", UUID.class),
            rs.getString("bank_ledger_name"),
            depDate != null ? depDate : vchDate,
            rs.getString("bank_branch"),
            ExactMoneyValidator.formatExactScale(cashAmt, scale),
            rs.getInt("denom_2000"),
            rs.getInt("denom_500"),
            rs.getInt("denom_200"),
            rs.getInt("denom_100"),
            rs.getInt("denom_50"),
            rs.getInt("denom_20"),
            rs.getInt("denom_10"),
            rs.getInt("denom_5"),
            rs.getInt("denom_2"),
            rs.getInt("denom_1"),
            ExactMoneyValidator.formatExactScale(rs.getBigDecimal("coins_amount"), scale),
            ExactMoneyValidator.formatExactScale(slipTotal, scale),
            ExactMoneyValidator.formatExactScale(variance, scale),
            reconciled,
            rs.getString("slip_remarks"),
            rs.getLong("slip_version_no")
        );
    }

    private BankingDtos.ChequeLeafDto loadSingleChequeLeafDto(UUID companyId, UUID leafId, int scale) {
        return businessJdbcTemplate.queryForObject(
            """
            SELECT cl.id, cl.cheque_book_id, cl.bank_ledger_id, cl.cheque_number, cl.leaf_seq,
                   cl.status, cl.journal_id, j.voucher_number, cl.payee_name, cl.cheque_date,
                   cl.amount, cl.remarks, cl.version_no, cl.printed_at, cl.printed_by,
                   cl.cancel_reason, cl.cancelled_at, cl.cancelled_by
              FROM mc_cheque_leaf cl
              LEFT JOIN mc_journal j ON j.company_id = cl.company_id AND j.id = cl.journal_id
             WHERE cl.company_id = ? AND cl.id = ?
            """,
            (rs, r) -> {
                BigDecimal amt = rs.getBigDecimal("amount");
                return new BankingDtos.ChequeLeafDto(
                    rs.getObject("id", UUID.class),
                    rs.getObject("cheque_book_id", UUID.class),
                    rs.getObject("bank_ledger_id", UUID.class),
                    rs.getString("cheque_number"),
                    rs.getString("cheque_number"),
                    rs.getLong("leaf_seq"),
                    rs.getString("status"),
                    rs.getObject("journal_id", UUID.class),
                    rs.getObject("journal_id", UUID.class),
                    rs.getString("voucher_number"),
                    rs.getString("payee_name"),
                    rs.getObject("cheque_date", LocalDate.class),
                    rs.getObject("cheque_date", LocalDate.class),
                    amt == null ? null : ExactMoneyValidator.formatExactScale(amt, scale),
                    rs.getString("remarks"),
                    rs.getLong("version_no"),
                    toInstant(rs, "printed_at"),
                    rs.getObject("printed_by", UUID.class),
                    rs.getString("cancel_reason"),
                    toInstant(rs, "cancelled_at"),
                    rs.getObject("cancelled_by", UUID.class)
                );
            },
            companyId,
            leafId
        );
    }

    private BankingDtos.ConnectedBankStagingDto loadConnectedBankStagingRow(UUID companyId, UUID id, int scale) {
        return businessJdbcTemplate.queryForObject(
            """
            SELECT s.id, s.company_id, s.bank_ledger_id, l.name AS bank_ledger_name,
                   s.gov_profile_id, s.provider_code, s.operation_type, s.journal_id,
                   s.beneficiary_name, s.beneficiary_account_masked, s.beneficiary_ifsc,
                   s.transfer_mode, s.amount, s.status, s.external_reference, s.sanitised_note,
                   s.created_by, s.created_at, s.updated_at
              FROM mc_connected_bank_payout_staging s
              JOIN mc_ledger l ON l.company_id = s.company_id AND l.id = s.bank_ledger_id
             WHERE s.company_id = ? AND s.id = ?
            """,
            (rs, r) -> mapConnectedBankStagingRow(rs, scale),
            companyId,
            id
        );
    }

    private BankingDtos.ConnectedBankStagingDto mapConnectedBankStagingRow(ResultSet rs, int scale) throws SQLException {
        return new BankingDtos.ConnectedBankStagingDto(
            rs.getObject("id", UUID.class),
            rs.getObject("company_id", UUID.class),
            rs.getObject("bank_ledger_id", UUID.class),
            rs.getString("bank_ledger_name"),
            rs.getObject("gov_profile_id", UUID.class),
            rs.getString("provider_code"),
            rs.getString("operation_type"),
            rs.getObject("journal_id", UUID.class),
            rs.getString("beneficiary_name"),
            rs.getString("beneficiary_account_masked"),
            rs.getString("beneficiary_ifsc"),
            rs.getString("transfer_mode"),
            ExactMoneyValidator.formatExactScale(rs.getBigDecimal("amount"), scale),
            rs.getString("status"),
            rs.getString("external_reference"),
            rs.getString("sanitised_note"),
            rs.getObject("created_by", UUID.class),
            toInstant(rs, "created_at"),
            toInstant(rs, "updated_at")
        );
    }

    private void ensurePrincipalProjected(MoneyCraftPrincipal actor) {
        if (actor == null || actor.principalId() == null) {
            return;
        }
        String kind = "SERVICE".equalsIgnoreCase(actor.kind()) ? "SERVICE" : "PERSON";
        String uname = actor.username() != null ? actor.username() : actor.principalId().toString();
        businessJdbcTemplate.update(
            """
            INSERT INTO mc_principal_projection (principal_id, kind, username, display_name, enabled, version_no)
            VALUES (?, ?, ?, ?, true, 1)
            ON CONFLICT (principal_id) DO NOTHING
            """,
            actor.principalId(),
            kind,
            uname,
            uname
        );
    }

    private int loadCompanyScale(UUID companyId) {
        Integer sc = businessJdbcTemplate.queryForObject(
            "SELECT currency_scale FROM mc_company WHERE id = ?",
            Integer.class,
            companyId
        );
        return sc != null ? sc : 2;
    }

    private String requireLedgerName(UUID companyId, UUID ledgerId) {
        List<String> names = businessJdbcTemplate.query(
            "SELECT name FROM mc_ledger WHERE company_id = ? AND id = ?",
            (rs, r) -> rs.getString("name"),
            companyId,
            ledgerId
        );
        if (names.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-LEDGER-NOT-FOUND",
                "Ledger Not Found",
                "Ledger " + ledgerId + " does not exist."
            );
        }
        return names.getFirst();
    }

    private String requireBankGroupLedger(UUID companyId, UUID bankLedgerId) {
        List<String[]> rows = businessJdbcTemplate.query(
            """
            SELECT l.name, g.name AS group_name
              FROM mc_ledger l
              JOIN mc_account_group g ON g.company_id = l.company_id AND g.id = l.group_id
             WHERE l.company_id = ? AND l.id = ? AND l.active = true
            """,
            (rs, r) -> new String[]{rs.getString("name"), rs.getString("group_name")},
            companyId,
            bankLedgerId
        );
        if (rows.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-LEDGER-NOT-FOUND",
                "Bank Ledger Not Found",
                "Active bank ledger " + bankLedgerId + " does not exist."
            );
        }
        String groupName = rows.getFirst()[1] != null ? rows.getFirst()[1].toLowerCase(Locale.ROOT) : "";
        if (!BANK_GROUP_NAMES.contains(groupName)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-BANK-LEDGER-REQUIRED",
                "Bank Group Ledger Required",
                "Ledger '" + rows.getFirst()[0] + "' belongs to group '" + rows.getFirst()[1]
                    + "' (expected Bank Accounts / Bank OD A/c / Bank OCC A/c)."
            );
        }
        return rows.getFirst()[0];
    }

    private static boolean isBankOrCashGroup(String groupName) {
        if (groupName == null) {
            return false;
        }
        String lower = groupName.trim().toLowerCase(Locale.ROOT);
        return BANK_GROUP_NAMES.contains(lower) || CASH_GROUP_NAMES.contains(lower);
    }

    private static String normalizeOptionalUpper(String raw) {
        return raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
    }

    private static Long parseOptionalNumeric(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String digits = raw.trim().replaceAll("[^0-9]", "");
        if (digits.isEmpty() || digits.length() > 18) {
            return null;
        }
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static BigDecimal parseOptionalNonNegativeAmount(String raw, int scale, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        BigDecimal val = ExactMoneyValidator.parseAndValidateExactScale(raw, scale, field);
        if (val.signum() < 0) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-FILTER-AMOUNT-INVALID",
                "Invalid Filter Amount",
                "Filter '" + field + "' must be >= 0."
            );
        }
        return val;
    }

    private static String safeTruncate(String s, int maxLen) {
        if (s == null) {
            return "";
        }
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }

    private static Instant toInstant(ResultSet rs, String col) throws SQLException {
        Timestamp ts = rs.getTimestamp(col);
        return ts == null ? null : ts.toInstant();
    }

    // =========================================================================
    // Public Batch Record (consumed by DeterministicPdfPrintService)
    // =========================================================================

    public record ChequePrintItem(
        UUID journalId,
        UUID leafId,
        UUID bankLedgerId,
        String bankLedgerName,
        String voucherNumber,
        String chequeNumber,
        String payeeName,
        LocalDate chequeDate,
        String amount,
        String amountInWords
    ) {
    }

    public record PreparedChequePrintBatch(
        String companyName,
        UUID bankLedgerId,
        String bankLedgerName,
        ChequePrintConfigPresets.ValidatedChequeGeometry geometry,
        boolean omitDate,
        List<ChequePrintItem> items
    ) {
    }

    // =========================================================================
    // Internal projection records / accumulators
    // =========================================================================

    private record ChequeBookMetaRow(
        UUID chequeBookId,
        String bookName,
        UUID bankLedgerId,
        String bankLedgerName,
        String prefix,
        long fromNumber,
        long toNumber,
        int numberOfLeaves
    ) {
    }

    private static final class BookBucketAccumulator {
        final ChequeBookMetaRow meta;
        int available;
        int unreconciled;
        int reconciled;
        int blank;
        int cancelled;
        int postDated;

        BookBucketAccumulator(ChequeBookMetaRow meta) {
            this.meta = meta;
        }

        BankingDtos.ChequeBookRegisterSummaryDto toDto() {
            return new BankingDtos.ChequeBookRegisterSummaryDto(
                meta.chequeBookId(),
                meta.bookName(),
                meta.bankLedgerId(),
                meta.bankLedgerName(),
                meta.prefix(),
                meta.fromNumber(),
                meta.toNumber(),
                meta.numberOfLeaves(),
                available,
                unreconciled,
                reconciled,
                blank,
                cancelled,
                postDated
            );
        }
    }

    private record LeafRegisterRow(
        UUID leafId,
        UUID chequeBookId,
        String bookName,
        UUID bankLedgerId,
        String bankLedgerName,
        String chequeNumber,
        long leafSeq,
        String leafStatus,
        UUID journalId,
        String voucherNumber,
        LocalDate voucherDate,
        String payeeName,
        LocalDate chequeDate,
        LocalDate bankersDate,
        String reconciliationStatus,
        BigDecimal effectiveAmount,
        Instant printedAt,
        String cancelReason,
        Instant cancelledAt,
        String remarks,
        long versionNo
    ) {
    }

    private record OutOfRangeRow(
        UUID bankLedgerId,
        String bankLedgerName,
        UUID journalId,
        String voucherNumber,
        LocalDate voucherDate,
        boolean isPostDated,
        String instrumentNo,
        LocalDate instrumentDate,
        LocalDate bankersDate,
        String favouringName,
        BigDecimal amount,
        String reconciliationStatus,
        String narration
    ) {
    }

    private record LockedLeafRow(
        UUID id,
        UUID chequeBookId,
        UUID bankLedgerId,
        String chequeNumber,
        long leafSeq,
        String status,
        UUID journalId,
        long versionNo
    ) {
    }

    private record ChequeJournalLookupRow(
        UUID journalId,
        String journalStatus,
        String voucherNumber,
        LocalDate voucherDate,
        UUID bankLedgerId,
        String bankLedgerName,
        UUID leafId,
        String leafStatus,
        String chequeNumber,
        LocalDate chequeDate,
        String payeeName,
        BigDecimal amount
    ) {
    }

    private record CashDepositVoucherContext(
        UUID journalId,
        String status,
        String postingNature,
        LocalDate voucherDate,
        UUID bankLedgerId,
        String bankLedgerName,
        String defaultBranch,
        BigDecimal cashAmount
    ) {
    }

    private static final class LedgerBalanceAccumulator {
        final UUID ledgerId;
        final String ledgerName;
        final String groupName;
        final BigDecimal currentBookBalance;
        BigDecimal pendingPdcDr = BigDecimal.ZERO;
        BigDecimal pendingPdcCr = BigDecimal.ZERO;
        int pdcCount;

        LedgerBalanceAccumulator(UUID ledgerId, String ledgerName, String groupName, BigDecimal currentBookBalance) {
            this.ledgerId = ledgerId;
            this.ledgerName = ledgerName;
            this.groupName = groupName;
            this.currentBookBalance = currentBookBalance;
        }

        BankingDtos.PostDatedLedgerBalanceDto toDto(int scale) {
            BigDecimal projected = currentBookBalance.add(pendingPdcDr).subtract(pendingPdcCr);
            return new BankingDtos.PostDatedLedgerBalanceDto(
                ledgerId,
                ledgerName,
                groupName,
                ExactMoneyValidator.formatExactScale(currentBookBalance, scale),
                ExactMoneyValidator.formatExactScale(pendingPdcDr, scale),
                ExactMoneyValidator.formatExactScale(pendingPdcCr, scale),
                ExactMoneyValidator.formatExactScale(projected, scale),
                pdcCount
            );
        }
    }

    private record PdcHeaderRow(
        UUID voucherId,
        String voucherNumber,
        String voucherTypeName,
        LocalDate voucherDate,
        LocalDate effectiveDate,
        UUID partyLedgerId,
        String partyLedgerName,
        String narration,
        String instrumentNo
    ) {
    }

    private record PdcLineRow(
        UUID ledgerId,
        String ledgerName,
        String groupName,
        String side,
        BigDecimal amount
    ) {
    }
}
