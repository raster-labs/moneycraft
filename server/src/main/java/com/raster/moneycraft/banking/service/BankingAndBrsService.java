package com.raster.moneycraft.banking.service;

import com.raster.moneycraft.accounting.dto.VoucherDtos;
import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.accounting.service.VoucherService;
import com.raster.moneycraft.banking.dto.BankingDtos;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.crypto.TinkCryptoService;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.ops.connector.OutboundConnectorRegistry;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Banking Cheque Books, CSV / MT940 / CAMT.053 Statement Import, Auto-BRS Match Engine,
 * Optional Payroll Masters (Tink AES256_SIV PAN + AES256_GCM bank details), and
 * Docs-by-Ira OCR Document Staging Queue with mandatory human-review conversion.
 */
@Service
public class BankingAndBrsService {

    private static final Pattern MT940_TAG61 = Pattern.compile(
        "^:61:(\\d{6})(?:\\d{4})?(RC|RD|C|D)[A-Z]?([0-9]+(?:[.,][0-9]{1,6})?)([A-Z0-9]{4})?([^\\r\\n]*)$"
    );
    private static final Pattern MT940_BAL = Pattern.compile(
        "^:6[02][FM]:(C|D)(\\d{6})([A-Z]{3})([0-9]+(?:[.,][0-9]{1,6})?)$"
    );

    private static final List<DateTimeFormatter> FLEX_DATE_FORMATS = List.of(
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatter.ofPattern("dd-MM-yyyy"),
        DateTimeFormatter.ofPattern("dd/MM/yyyy"),
        DateTimeFormatter.ofPattern("yyyyMMdd"),
        new DateTimeFormatterBuilder()
            .parseCaseInsensitive()
            .appendPattern("d-MMM-yy")
            .toFormatter(Locale.ENGLISH),
        new DateTimeFormatterBuilder()
            .parseCaseInsensitive()
            .appendPattern("d-MMM-yyyy")
            .toFormatter(Locale.ENGLISH)
    );

    private final AuthorityGuard authorityGuard;
    private final RbacAuthorizationService rbacGuard;
    private final CompanyMasterSequenceHelper sequenceHelper;
    private final TinkCryptoService tinkCryptoService;
    private final VoucherService voucherService;
    private final AuditChainService auditChainService;
    private final OutboundConnectorRegistry outboundConnectorRegistry;
    private final ObjectMapper objectMapper;
    private final JdbcTemplate businessJdbcTemplate;
    private final TransactionTemplate businessTxTemplate;

    public BankingAndBrsService(
        AuthorityGuard authorityGuard,
        RbacAuthorizationService rbacGuard,
        CompanyMasterSequenceHelper sequenceHelper,
        TinkCryptoService tinkCryptoService,
        VoucherService voucherService,
        AuditChainService auditChainService,
        ObjectMapper objectMapper,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this(
            authorityGuard, rbacGuard, sequenceHelper, tinkCryptoService, voucherService,
            auditChainService, null, objectMapper, businessJdbcTemplate, businessTransactionManager
        );
    }

    @Autowired
    public BankingAndBrsService(
        AuthorityGuard authorityGuard,
        RbacAuthorizationService rbacGuard,
        CompanyMasterSequenceHelper sequenceHelper,
        TinkCryptoService tinkCryptoService,
        VoucherService voucherService,
        AuditChainService auditChainService,
        OutboundConnectorRegistry outboundConnectorRegistry,
        ObjectMapper objectMapper,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this.authorityGuard = authorityGuard;
        this.rbacGuard = rbacGuard;
        this.sequenceHelper = sequenceHelper;
        this.tinkCryptoService = tinkCryptoService;
        this.voucherService = voucherService;
        this.auditChainService = auditChainService;
        this.outboundConnectorRegistry = outboundConnectorRegistry;
        this.objectMapper = objectMapper;
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.businessTxTemplate = new TransactionTemplate(businessTransactionManager);
    }

    public List<BankingDtos.ChequeBookDto> listChequeBooks(MoneyCraftPrincipal principal, UUID companyId) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(tx -> businessJdbcTemplate.query(
            """
            SELECT cb.id, cb.bank_ledger_id, l.name AS bank_name, cb.book_name,
                   cb.prefix, cb.from_number, cb.to_number, cb.number_of_leaves,
                   cb.active, cb.version_no,
                   (SELECT COUNT(*) FROM mc_cheque_leaf cl
                     WHERE cl.company_id = cb.company_id
                       AND cl.cheque_book_id = cb.id
                       AND cl.status = 'AVAILABLE') AS avail_cnt
              FROM mc_cheque_book cb
              JOIN mc_ledger l
                ON l.company_id = cb.company_id
               AND l.id = cb.bank_ledger_id
             WHERE cb.company_id = ?
             ORDER BY cb.created_at DESC
            """,
            (rs, rowNum) -> {
                String pfx = rs.getString("prefix");
                long fromNo = rs.getLong("from_number");
                long toNo = rs.getLong("to_number");
                int total = rs.getInt("number_of_leaves");
                return new BankingDtos.ChequeBookDto(
                    rs.getObject("id", UUID.class),
                    rs.getObject("bank_ledger_id", UUID.class),
                    rs.getString("bank_name"),
                    rs.getString("book_name"),
                    pfx,
                    fromNo,
                    toNo,
                    formatChequeNo(pfx, fromNo),
                    formatChequeNo(pfx, toNo),
                    total,
                    total,
                    rs.getInt("avail_cnt"),
                    rs.getBoolean("active"),
                    rs.getLong("version_no")
                );
            },
            companyId
        ));
    }

    public BankingDtos.ChequeBookDto createChequeBook(
        MoneyCraftPrincipal actor,
        UUID companyId,
        BankingDtos.CreateChequeBookRequest req
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (req == null || req.bankLedgerId() == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-LEDGER-REQUIRED",
                "Bank Ledger Required",
                "Field 'bankLedgerId' is required."
            );
        }

        String prefix = req.prefix() != null ? req.prefix().trim() : extractAlphaPrefix(req.fromLeafNo());
        long fromNo = req.fromNumber() != null ? req.fromNumber() : parseLeafDigits(req.fromLeafNo(), "fromLeafNo");
        long toNo = req.toNumber() != null ? req.toNumber() : parseLeafDigits(req.toLeafNo(), "toLeafNo");
        if (fromNo < 1L || toNo < fromNo || (toNo - fromNo + 1L) > 10000L) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-INVALID-CHEQUE-RANGE",
                "Invalid Cheque Leaf Range",
                "Cheque range must satisfy fromNumber >= 1, toNumber >= fromNumber, and <= 10000 leaves."
            );
        }
        String bookName = (req.bookName() == null || req.bookName().isBlank())
            ? "Cheque Book " + formatChequeNo(prefix, fromNo) + "-" + formatChequeNo(prefix, toNo)
            : req.bookName().trim();
        int leafCount = (int) (toNo - fromNo + 1L);

        return businessTxTemplate.execute(tx -> {
            sequenceHelper.allocateForCreate(companyId, false);
            String bankName = requireLedgerName(companyId, req.bankLedgerId());

            List<String> overlaps = businessJdbcTemplate.query(
                """
                SELECT book_name
                  FROM mc_cheque_book
                 WHERE company_id = ?
                   AND bank_ledger_id = ?
                   AND prefix = ?
                   AND active = true
                   AND NOT (to_number < ? OR from_number > ?)
                 LIMIT 1
                """,
                (rs, r) -> rs.getString("book_name"),
                companyId,
                req.bankLedgerId(),
                prefix,
                fromNo,
                toNo
            );
            if (!overlaps.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-BNK-CHEQUE-RANGE-OVERLAP",
                    "Cheque Book Range Overlaps Existing Book",
                    "Range " + formatChequeNo(prefix, fromNo) + "–" + formatChequeNo(prefix, toNo)
                        + " overlaps existing cheque book '" + overlaps.getFirst() + "'."
                );
            }

            UUID bookId = UUID.randomUUID();

            businessJdbcTemplate.update(
                """
                INSERT INTO mc_cheque_book (
                    id, company_id, bank_ledger_id, book_name, prefix,
                    from_number, to_number, number_of_leaves, active, version_no
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, true, 1)
                """,
                bookId, companyId, req.bankLedgerId(), bookName, prefix, fromNo, toNo, leafCount
            );

            for (long seq = fromNo; seq <= toNo; seq++) {
                String chqNo = formatChequeNo(prefix, seq);
                businessJdbcTemplate.update(
                    """
                    INSERT INTO mc_cheque_leaf (
                        id, company_id, cheque_book_id, bank_ledger_id,
                        cheque_number, leaf_seq, status, version_no
                    ) VALUES (?, ?, ?, ?, ?, ?, 'AVAILABLE', 1)
                    """,
                    UUID.randomUUID(), companyId, bookId, req.bankLedgerId(), chqNo, seq
                );
            }

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "CHEQUE_BOOK_CREATE",
                "CHEQUE_BOOK",
                bookId.toString(),
                "SUCCESS",
                null,
                Map.of("bookName", bookName, "leaves", leafCount)
            );

            return new BankingDtos.ChequeBookDto(
                bookId,
                req.bankLedgerId(),
                bankName,
                bookName,
                prefix,
                fromNo,
                toNo,
                formatChequeNo(prefix, fromNo),
                formatChequeNo(prefix, toNo),
                leafCount,
                leafCount,
                leafCount,
                true,
                1L
            );
        });
    }

    public List<BankingDtos.ChequeLeafDto> listChequeLeaves(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID bookId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(tx -> {
            int scale = loadCompanyScale(companyId);
            return businessJdbcTemplate.query(
                """
                SELECT cl.id, cl.cheque_book_id, cl.bank_ledger_id, cl.cheque_number,
                       cl.leaf_seq, cl.status, cl.journal_id, j.voucher_number,
                       cl.payee_name, cl.cheque_date, cl.amount, cl.remarks, cl.version_no,
                       cl.printed_at, cl.printed_by, cl.cancel_reason, cl.cancelled_at, cl.cancelled_by
                  FROM mc_cheque_leaf cl
                  LEFT JOIN mc_journal j
                    ON j.company_id = cl.company_id
                   AND j.id = cl.journal_id
                 WHERE cl.company_id = ?
                   AND cl.cheque_book_id = ?
                 ORDER BY cl.leaf_seq ASC
                """,
                (rs, rowNum) -> {
                    String chqNo = rs.getString("cheque_number");
                    UUID jid = rs.getObject("journal_id", UUID.class);
                    LocalDate chqDate = rs.getObject("cheque_date", LocalDate.class);
                    BigDecimal amt = rs.getBigDecimal("amount");
                    Timestamp printedTs = rs.getTimestamp("printed_at");
                    Timestamp cancelledTs = rs.getTimestamp("cancelled_at");
                    return new BankingDtos.ChequeLeafDto(
                        rs.getObject("id", UUID.class),
                        rs.getObject("cheque_book_id", UUID.class),
                        rs.getObject("bank_ledger_id", UUID.class),
                        chqNo,
                        chqNo,
                        rs.getLong("leaf_seq"),
                        rs.getString("status"),
                        jid,
                        jid,
                        rs.getString("voucher_number"),
                        rs.getString("payee_name"),
                        chqDate,
                        chqDate,
                        amt != null ? ExactMoneyValidator.formatExactScale(amt, scale) : null,
                        rs.getString("remarks"),
                        rs.getLong("version_no"),
                        printedTs != null ? printedTs.toInstant() : null,
                        rs.getObject("printed_by", UUID.class),
                        rs.getString("cancel_reason"),
                        cancelledTs != null ? cancelledTs.toInstant() : null,
                        rs.getObject("cancelled_by", UUID.class)
                    );
                },
                companyId,
                bookId
            );
        });
    }

    public BankingDtos.BankStatementImportResponse importBankStatement(
        MoneyCraftPrincipal actor,
        UUID companyId,
        BankingDtos.ImportBankStatementRequest req
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (req == null || req.bankLedgerId() == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-LEDGER-REQUIRED",
                "Bank Ledger Required",
                "Field 'bankLedgerId' is required."
            );
        }

        String format = normalizeStmtFormat(firstNonBlank(req.sourceFormat(), req.format()));
        String rawText = firstNonBlank(req.rawContent(), req.content());
        String base64Payload = req.base64Content() != null ? req.base64Content().trim() : "";
        String fileName = firstNonBlank(req.fileName(), "statement." + format.toLowerCase(Locale.ROOT));

        byte[] canonicalSourceBytes = resolveCanonicalStatementBytes(format, rawText, base64Payload, fileName, req);
        byte[] sha256 = sha256(canonicalSourceBytes);
        String sha256Hex = HexFormat.of().formatHex(sha256);

        ParsedStatement parsed = parseStatement(format, rawText, base64Payload, req);
        if (parsed.lines().isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-EMPTY-STATEMENT",
                "No Statement Lines Found",
                "Bank statement contained zero non-zero debit/credit transaction lines."
            );
        }

        int runningBalanceMismatchCount = computeRunningBalanceMismatchCount(parsed);

        return businessTxTemplate.execute(tx -> {
            sequenceHelper.allocateForCreate(companyId, false);
            ensurePrincipalProjected(actor);
            requireLedgerName(companyId, req.bankLedgerId());
            int scale = loadCompanyScale(companyId);

            // W7-SRV-001: SHA-256 idempotent deduplication (zero duplicate mc_bank_statement_line rows!)
            List<ExistingImportRow> existingImports = businessJdbcTemplate.query(
                """
                SELECT id, bank_ledger_id, file_name, source_format,
                       statement_from_date, statement_to_date,
                       opening_balance, closing_balance,
                       total_lines, matched_lines, imported_at
                  FROM mc_bank_statement_import
                 WHERE company_id = ?
                   AND bank_ledger_id = ?
                   AND file_sha256 = ?
                 ORDER BY imported_at ASC
                 LIMIT 1
                """,
                (rs, r) -> new ExistingImportRow(
                    rs.getObject("id", UUID.class),
                    rs.getObject("bank_ledger_id", UUID.class),
                    rs.getString("file_name"),
                    rs.getString("source_format"),
                    rs.getObject("statement_from_date", LocalDate.class),
                    rs.getObject("statement_to_date", LocalDate.class),
                    rs.getBigDecimal("opening_balance"),
                    rs.getBigDecimal("closing_balance"),
                    rs.getInt("total_lines"),
                    rs.getInt("matched_lines"),
                    rs.getTimestamp("imported_at").toInstant()
                ),
                companyId,
                req.bankLedgerId(),
                sha256
            );
            if (!existingImports.isEmpty()) {
                ExistingImportRow ex = existingImports.getFirst();
                return new BankingDtos.BankStatementImportResponse(
                    ex.id(),
                    ex.id(),
                    ex.bankLedgerId(),
                    ex.fileName(),
                    ex.sourceFormat(),
                    ex.fromDate(),
                    ex.toDate(),
                    ExactMoneyValidator.formatExactScale(ex.openingBalance(), scale),
                    ExactMoneyValidator.formatExactScale(ex.closingBalance(), scale),
                    ex.totalLines(),
                    0,
                    ex.matchedLines(),
                    ex.importedAt(),
                    true,
                    ex.id(),
                    0,
                    sha256Hex
                );
            }

            UUID importId = UUID.randomUUID();
            Instant now = Instant.now();

            businessJdbcTemplate.update(
                """
                INSERT INTO mc_bank_statement_import (
                    id, company_id, bank_ledger_id, file_name, source_format,
                    file_sha256, statement_from_date, statement_to_date,
                    opening_balance, closing_balance, total_lines, matched_lines, imported_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?)
                """,
                importId,
                companyId,
                req.bankLedgerId(),
                fileName,
                format,
                sha256,
                parsed.fromDate(),
                parsed.toDate(),
                parsed.openingBalance(),
                parsed.closingBalance(),
                parsed.lines().size(),
                actor.principalId()
            );

            int seq = 1;
            for (ParsedStmtLine line : parsed.lines()) {
                businessJdbcTemplate.update(
                    """
                    INSERT INTO mc_bank_statement_line (
                        id, company_id, statement_import_id, bank_ledger_id, line_no,
                        txn_date, value_date, instrument_no, utr_reference, description,
                        withdrawal_amount, deposit_amount, running_balance, match_status
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'UNMATCHED')
                    """,
                    UUID.randomUUID(),
                    companyId,
                    importId,
                    req.bankLedgerId(),
                    seq++,
                    line.txnDate(),
                    line.valueDate() != null ? line.valueDate() : line.txnDate(),
                    trimMax(line.instrumentNo(), 64),
                    trimMax(line.utrReference(), 80),
                    line.description() == null ? "" : line.description(),
                    line.withdrawalAmount(),
                    line.depositAmount(),
                    line.runningBalance()
                );
            }

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "BANK_STATEMENT_IMPORT",
                "BANK_STATEMENT_IMPORT",
                importId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "format", format,
                    "lines", parsed.lines().size(),
                    "runningBalanceMismatchCount", runningBalanceMismatchCount
                )
            );

            return new BankingDtos.BankStatementImportResponse(
                importId,
                importId,
                req.bankLedgerId(),
                fileName,
                format,
                parsed.fromDate(),
                parsed.toDate(),
                ExactMoneyValidator.formatExactScale(parsed.openingBalance(), scale),
                ExactMoneyValidator.formatExactScale(parsed.closingBalance(), scale),
                parsed.lines().size(),
                parsed.lines().size(),
                0,
                now,
                false,
                null,
                runningBalanceMismatchCount,
                sha256Hex
            );
        });
    }

    public List<BankingDtos.BankLedgerBrsOverviewDto> listAllBanksBrsSummary(
        MoneyCraftPrincipal principal,
        UUID companyId,
        LocalDate rawAsOfDate
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(tx -> {
            LocalDate asOfDate = rawAsOfDate != null ? rawAsOfDate : defaultAsOfDate(companyId);
            int scale = loadCompanyScale(companyId);
            List<BankOverviewSeed> banks = businessJdbcTemplate.query(
                """
                WITH RECURSIVE bank_groups AS (
                    SELECT id, company_id, name
                      FROM mc_account_group
                     WHERE company_id = ?
                       AND lower(name) IN ('bank accounts', 'bank od a/c', 'bank occ a/c')
                    UNION ALL
                    SELECT child.id, child.company_id, child.name
                      FROM mc_account_group child
                      JOIN bank_groups bg
                        ON bg.company_id = child.company_id
                       AND bg.id = child.parent_group_id
                )
                SELECT l.id, l.name, bg.name AS group_name,
                       l.bank_ifsc_code, l.bank_name, l.bank_branch
                  FROM mc_ledger l
                  JOIN bank_groups bg
                    ON bg.company_id = l.company_id
                   AND bg.id = l.group_id
                 WHERE l.company_id = ?
                   AND l.active = true
                 ORDER BY l.name ASC
                """,
                (rs, rowNum) -> new BankOverviewSeed(
                    rs.getObject("id", UUID.class),
                    rs.getString("name"),
                    rs.getString("group_name"),
                    rs.getString("bank_ifsc_code"),
                    rs.getString("bank_name"),
                    rs.getString("bank_branch")
                ),
                companyId,
                companyId
            );

            List<BankingDtos.BankLedgerBrsOverviewDto> out = new ArrayList<>(banks.size());
            for (BankOverviewSeed bank : banks) {
                if (authorityGuard.currentSnapshot().writerLeaseHeld()) {
                    ensureBankAllocationsForPostedLines(companyId, bank.id());
                }
                BankingDtos.BrsSummaryDto brs = computeBrsSummaryInTx(
                    companyId, bank.id(), null, asOfDate, false, true, false, false
                );
                Integer suggestedCnt = businessJdbcTemplate.queryForObject(
                    """
                    SELECT COUNT(*)
                      FROM mc_brs_match m
                      JOIN mc_bank_allocation ba
                        ON ba.company_id = m.company_id
                       AND ba.id = m.bank_allocation_id
                     WHERE m.company_id = ?
                       AND ba.bank_ledger_id = ?
                       AND m.match_state = 'SUGGESTED'
                    """,
                    Integer.class,
                    companyId,
                    bank.id()
                );
                Integer reconciledCnt = businessJdbcTemplate.queryForObject(
                    """
                    SELECT COUNT(*)
                      FROM mc_bank_allocation ba
                      JOIN mc_journal j
                        ON j.company_id = ba.company_id
                       AND j.id = ba.journal_id
                     WHERE ba.company_id = ?
                       AND ba.bank_ledger_id = ?
                       AND j.status = 'POSTED'
                       AND j.posting_nature = 'NORMAL'
                       AND j.is_post_dated = false
                       AND ba.bankers_date IS NOT NULL
                       AND ba.bankers_date <= ?
                    """,
                    Integer.class,
                    companyId,
                    bank.id(),
                    asOfDate
                );
                out.add(new BankingDtos.BankLedgerBrsOverviewDto(
                    bank.id(),
                    bank.name(),
                    bank.groupName(),
                    bank.ifsc(),
                    bank.bankName(),
                    bank.branch(),
                    brs.asOfDate(),
                    brs.balanceAsPerCompanyBooks(),
                    brs.amountsNotReflectedInBankDr(),
                    brs.amountsNotReflectedInBankCr(),
                    brs.balanceAsPerBankComputed(),
                    brs.statementClosingBalance(),
                    brs.differenceAmount(),
                    brs.unreconciledAllocations().size(),
                    brs.unmatchedStatementLines().size(),
                    suggestedCnt != null ? suggestedCnt : 0,
                    reconciledCnt != null ? reconciledCnt : 0
                ));
            }
            return List.copyOf(out);
        });
    }

    public BankingDtos.BrsSummaryDto getBrsSummary(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID bankLedgerId,
        LocalDate rawAsOfDate
    ) {
        return getBrsSummary(principal, companyId, bankLedgerId, rawAsOfDate, null, null, false, true, true, true);
    }

    public BankingDtos.BrsSummaryDto getBrsSummary(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID bankLedgerId,
        LocalDate rawAsOfDate,
        LocalDate fromDate,
        LocalDate toDate,
        Boolean includeReconciled,
        Boolean includeUnreconciled,
        Boolean showRemarks,
        Boolean showFavouringName
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        if (bankLedgerId == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-LEDGER-REQUIRED",
                "Bank Ledger Required",
                "Query parameter 'bankLedgerId' is required."
            );
        }
        boolean incRec = Boolean.TRUE.equals(includeReconciled);
        boolean incUnrec = includeUnreconciled == null || includeUnreconciled;
        boolean remarks = showRemarks == null || showRemarks;
        boolean favouring = showFavouringName == null || showFavouringName;
        return businessTxTemplate.execute(tx -> {
            LocalDate asOfDate = rawAsOfDate != null
                ? rawAsOfDate
                : (toDate != null ? toDate : defaultAsOfDate(companyId));
            if (authorityGuard.currentSnapshot().writerLeaseHeld()) {
                ensureBankAllocationsForPostedLines(companyId, bankLedgerId);
            }
            return computeBrsSummaryInTx(
                companyId, bankLedgerId, fromDate, asOfDate, incRec, incUnrec, remarks, favouring
            );
        });
    }

    public BankingDtos.AutoMatchBrsResponse autoMatchBrs(
        MoneyCraftPrincipal actor,
        UUID companyId,
        BankingDtos.AutoMatchBrsRequest req
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (req == null || req.bankLedgerId() == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-LEDGER-REQUIRED",
                "Bank Ledger Required",
                "Field 'bankLedgerId' is required."
            );
        }
        Integer explicitWindow = req.dateWindowDays() != null ? req.dateWindowDays() : req.dateToleranceDays();
        int windowDays = explicitWindow != null ? Math.max(0, explicitWindow) : 5;
        boolean stageProbable = Boolean.TRUE.equals(req.stageProbableAsSuggested());

        return businessTxTemplate.execute(tx -> {
            sequenceHelper.allocateForCreate(companyId, false);
            ensurePrincipalProjected(actor);
            ensureBankAllocationsForPostedLines(companyId, req.bankLedgerId());

            List<CandidateAlloc> unrecAllocs = loadUnreconciledAllocations(companyId, req.bankLedgerId());
            List<CandidateStmtLine> unmatchedLines = loadUnmatchedStatementLines(
                companyId, req.bankLedgerId(), req.statementImportId()
            );
            Set<String> rejectedPairs = loadRejectedMatchPairKeys(companyId, req.bankLedgerId());

            Set<UUID> matchedAllocIds = new HashSet<>();
            Set<UUID> matchedLineIds = new HashSet<>();
            Set<UUID> touchedImportIds = new HashSet<>();
            int exactMatchedCount = 0;
            int probableCount = 0;

            // Pass 1: AUTO_EXACT (exact amount + matching instrument_no / transfer_mode_ref / utr_reference)
            for (CandidateAlloc alloc : unrecAllocs) {
                for (CandidateStmtLine sLine : unmatchedLines) {
                    if (matchedLineIds.contains(sLine.id())) {
                        continue;
                    }
                    if (!sameDirectionAndAmount(alloc, sLine)) {
                        continue;
                    }
                    if (rejectedPairs.contains(pairKey(sLine.id(), alloc.id()))) {
                        continue;
                    }
                    if (referencesMatch(alloc, sLine)) {
                        persistMatch(
                            companyId,
                            actor.principalId(),
                            alloc,
                            sLine,
                            "AUTO_EXACT",
                            "CONFIRMED",
                            new BigDecimal("100.00")
                        );
                        matchedAllocIds.add(alloc.id());
                        matchedLineIds.add(sLine.id());
                        touchedImportIds.add(sLine.statementImportId());
                        exactMatchedCount++;
                        break;
                    }
                }
            }

            // Pass 2: Probable match (exact amount within +-windowDays, boosted by party/favouring name)
            for (CandidateAlloc alloc : unrecAllocs) {
                if (matchedAllocIds.contains(alloc.id())) {
                    continue;
                }
                CandidateStmtLine bestLine = null;
                long bestDayDiff = Long.MAX_VALUE;
                boolean bestNameHit = false;
                for (CandidateStmtLine sLine : unmatchedLines) {
                    if (matchedLineIds.contains(sLine.id())) {
                        continue;
                    }
                    if (!sameDirectionAndAmount(alloc, sLine)) {
                        continue;
                    }
                    if (rejectedPairs.contains(pairKey(sLine.id(), alloc.id()))) {
                        continue;
                    }
                    LocalDate allocDate = alloc.instrumentDate() != null ? alloc.instrumentDate() : alloc.voucherDate();
                    long diff = Math.abs(ChronoUnit.DAYS.between(allocDate, sLine.txnDate()));
                    if (diff <= windowDays) {
                        boolean nameHit = partyTokenMatches(alloc.favouringName(), sLine.description());
                        if (bestLine == null
                            || (nameHit && !bestNameHit)
                            || (nameHit == bestNameHit && diff < bestDayDiff)) {
                            bestDayDiff = diff;
                            bestNameHit = nameHit;
                            bestLine = sLine;
                        }
                    }
                }
                if (bestLine != null) {
                    BigDecimal conf = bestNameHit
                        ? new BigDecimal("95.00")
                        : (bestDayDiff <= 2L
                            ? new BigDecimal("90.00")
                            : (bestDayDiff <= 5L ? new BigDecimal("85.00") : new BigDecimal("80.00")));
                    String method = stageProbable ? "AUTO_PROBABLE" : "AUTO_INSTRUMENT_WINDOW";
                    String state = stageProbable ? "SUGGESTED" : "CONFIRMED";
                    persistMatch(
                        companyId,
                        actor.principalId(),
                        alloc,
                        bestLine,
                        method,
                        state,
                        conf
                    );
                    matchedAllocIds.add(alloc.id());
                    matchedLineIds.add(bestLine.id());
                    touchedImportIds.add(bestLine.statementImportId());
                    probableCount++;
                }
            }

            for (UUID impId : touchedImportIds) {
                refreshImportMatchedCount(companyId, impId);
            }

            LocalDate asOfDate = defaultAsOfDate(companyId);
            BankingDtos.BrsSummaryDto summary = computeBrsSummaryInTx(
                companyId, req.bankLedgerId(), null, asOfDate, false, true, true, true
            );
            int totalMatched = stageProbable ? exactMatchedCount : (exactMatchedCount + probableCount);

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "BRS_AUTO_MATCH",
                "BANK_RECONCILIATION",
                req.bankLedgerId().toString(),
                "SUCCESS",
                null,
                Map.of(
                    "matchedCount", totalMatched,
                    "exactMatchedCount", exactMatchedCount,
                    "probableSuggestedCount", stageProbable ? probableCount : 0,
                    "stageProbableAsSuggested", stageProbable
                )
            );

            return new BankingDtos.AutoMatchBrsResponse(
                totalMatched,
                summary.unreconciledAllocations().size(),
                summary,
                exactMatchedCount,
                stageProbable ? probableCount : 0
            );
        });
    }

    public BankingDtos.BrsSummaryDto manualReconcileBrs(
        MoneyCraftPrincipal actor,
        UUID companyId,
        BankingDtos.ManualReconcileBrsRequest req
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (req == null || req.bankAllocationId() == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-RECONCILE-ARGS-REQUIRED",
                "Reconciliation Fields Required",
                "Field 'bankAllocationId' is required."
            );
        }
        boolean clearing = Boolean.TRUE.equals(req.clearBankDate())
            || (req.clearBankDate() == null && req.bankersDate() == null);
        if (!clearing && req.bankersDate() == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-RECONCILE-ARGS-REQUIRED",
                "Reconciliation Fields Required",
                "Provide 'bankersDate' or set 'clearBankDate' to true."
            );
        }

        return businessTxTemplate.execute(tx -> {
            sequenceHelper.allocateForCreate(companyId, false);
            ensurePrincipalProjected(actor);

            List<AllocMeta> rows = businessJdbcTemplate.query(
                """
                SELECT bank_ledger_id, amount
                  FROM mc_bank_allocation
                 WHERE company_id = ? AND id = ?
                   FOR UPDATE
                """,
                (rs, rowNum) -> new AllocMeta(
                    rs.getObject("bank_ledger_id", UUID.class),
                    rs.getBigDecimal("amount")
                ),
                companyId,
                req.bankAllocationId()
            );
            if (rows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-BNK-ALLOCATION-NOT-FOUND",
                    "Bank Allocation Not Found",
                    "Bank allocation " + req.bankAllocationId() + " does not exist."
                );
            }
            AllocMeta meta = rows.getFirst();

            if (clearing) {
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_bank_allocation
                       SET bankers_date = NULL,
                           reconciliation_status = 'UNRECONCILED',
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE company_id = ? AND id = ?
                    """,
                    companyId,
                    req.bankAllocationId()
                );

                List<UUID> linkedLineIds = businessJdbcTemplate.query(
                    """
                    SELECT statement_line_id
                      FROM mc_brs_match
                     WHERE company_id = ?
                       AND bank_allocation_id = ?
                       AND match_state IN ('CONFIRMED', 'SUGGESTED')
                    """,
                    (rs, r) -> rs.getObject("statement_line_id", UUID.class),
                    companyId,
                    req.bankAllocationId()
                );
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_brs_match
                       SET match_state = 'UNMATCHED',
                           updated_at = clock_timestamp()
                     WHERE company_id = ?
                       AND bank_allocation_id = ?
                       AND match_state IN ('CONFIRMED', 'SUGGESTED')
                    """,
                    companyId,
                    req.bankAllocationId()
                );
                Set<UUID> touchedImports = new HashSet<>();
                for (UUID lineId : linkedLineIds) {
                    businessJdbcTemplate.update(
                        """
                        UPDATE mc_bank_statement_line
                           SET match_status = 'UNMATCHED'
                         WHERE company_id = ? AND id = ? AND match_status IN ('RECONCILED', 'SUGGESTED')
                        """,
                        companyId,
                        lineId
                    );
                    touchedImports.addAll(businessJdbcTemplate.query(
                        "SELECT statement_import_id FROM mc_bank_statement_line WHERE company_id = ? AND id = ?",
                        (rs, r) -> rs.getObject("statement_import_id", UUID.class),
                        companyId,
                        lineId
                    ));
                }
                for (UUID impId : touchedImports) {
                    refreshImportMatchedCount(companyId, impId);
                }

                auditChainService.appendCompanyEvent(
                    companyId,
                    actor.principalId(),
                    actor.kind(),
                    "BRS_CLEAR_BANK_DATE",
                    "BANK_RECONCILIATION",
                    req.bankAllocationId().toString(),
                    "SUCCESS",
                    null,
                    Map.of("bankLedgerId", meta.bankLedgerId().toString())
                );
            } else {
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_bank_allocation
                       SET bankers_date = ?,
                           reconciliation_status = 'MANUALLY_RECONCILED',
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE company_id = ? AND id = ?
                    """,
                    req.bankersDate(),
                    companyId,
                    req.bankAllocationId()
                );

                if (req.statementLineId() != null) {
                    businessJdbcTemplate.update(
                        """
                        INSERT INTO mc_brs_match (
                            id, company_id, statement_line_id, bank_allocation_id,
                            match_method, match_state, confidence_score, matched_amount,
                            bankers_date, reconciled_by, updated_at
                        ) VALUES (?, ?, ?, ?, 'MANUAL', 'CONFIRMED', 100, ?, ?, ?, clock_timestamp())
                        ON CONFLICT (company_id, statement_line_id, bank_allocation_id) DO UPDATE
                           SET match_method = 'MANUAL',
                               match_state = 'CONFIRMED',
                               confidence_score = 100,
                               matched_amount = EXCLUDED.matched_amount,
                               bankers_date = EXCLUDED.bankers_date,
                               reconciled_by = EXCLUDED.reconciled_by,
                               rejected_reason = NULL,
                               updated_at = clock_timestamp()
                        """,
                        UUID.randomUUID(),
                        companyId,
                        req.statementLineId(),
                        req.bankAllocationId(),
                        meta.amount(),
                        req.bankersDate(),
                        actor.principalId()
                    );
                    businessJdbcTemplate.update(
                        """
                        UPDATE mc_bank_statement_line
                           SET match_status = 'RECONCILED'
                         WHERE company_id = ? AND id = ?
                        """,
                        companyId,
                        req.statementLineId()
                    );
                    List<UUID> impIds = businessJdbcTemplate.query(
                        "SELECT statement_import_id FROM mc_bank_statement_line WHERE company_id = ? AND id = ?",
                        (rs, r) -> rs.getObject("statement_import_id", UUID.class),
                        companyId,
                        req.statementLineId()
                    );
                    for (UUID impId : impIds) {
                        refreshImportMatchedCount(companyId, impId);
                    }
                }

                auditChainService.appendCompanyEvent(
                    companyId,
                    actor.principalId(),
                    actor.kind(),
                    "BRS_MANUAL_RECONCILE",
                    "BANK_RECONCILIATION",
                    req.bankAllocationId().toString(),
                    "SUCCESS",
                    null,
                    Map.of("bankersDate", req.bankersDate().toString())
                );
            }

            LocalDate baseAsOf = req.asOfDate() != null ? req.asOfDate() : defaultAsOfDate(companyId);
            LocalDate effectiveAsOf = (!clearing && req.bankersDate().isAfter(baseAsOf))
                ? req.bankersDate()
                : baseAsOf;
            return computeBrsSummaryInTx(
                companyId,
                meta.bankLedgerId(),
                null,
                effectiveAsOf,
                Boolean.TRUE.equals(req.includeReconciled()),
                true,
                true,
                true
            );
        });
    }

    public BankingDtos.BrsPotentialMatchesSummaryDto getPotentialMatchesSummary(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID bankLedgerId,
        LocalDate rawAsOfDate
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        if (bankLedgerId == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-LEDGER-REQUIRED",
                "Bank Ledger Required",
                "Query parameter 'bankLedgerId' is required."
            );
        }
        return businessTxTemplate.execute(tx -> {
            LocalDate asOfDate = rawAsOfDate != null ? rawAsOfDate : defaultAsOfDate(companyId);
            if (authorityGuard.currentSnapshot().writerLeaseHeld()) {
                ensureBankAllocationsForPostedLines(companyId, bankLedgerId);
            }
            int scale = loadCompanyScale(companyId);
            String bankName = requireLedgerName(companyId, bankLedgerId);
            BankingDtos.BrsSummaryDto brs = computeBrsSummaryInTx(
                companyId, bankLedgerId, null, asOfDate, false, true, true, true
            );

            List<BankingDtos.BrsPotentialMatchItemDto> allMatches = businessJdbcTemplate.query(
                """
                SELECT m.id, m.bank_allocation_id, m.statement_line_id,
                       ba.journal_id, COALESCE(j.voucher_number, '1') AS vch_no,
                       vt.name AS vch_type, j.effective_date,
                       sl.txn_date AS stmt_txn_date, m.bankers_date,
                       ba.instrument_no AS book_inst, sl.instrument_no AS stmt_inst,
                       sl.utr_reference,
                       COALESCE(NULLIF(ba.favouring_name, ''), NULLIF(j.narration, ''), vt.name) AS party_narr,
                       sl.description AS stmt_desc,
                       trim(ba.side) AS side, m.matched_amount, m.match_method,
                       m.match_state, m.confidence_score, m.rejected_reason
                  FROM mc_brs_match m
                  JOIN mc_bank_allocation ba
                    ON ba.company_id = m.company_id
                   AND ba.id = m.bank_allocation_id
                  JOIN mc_journal j
                    ON j.company_id = ba.company_id
                   AND j.id = ba.journal_id
                  JOIN mc_voucher_type vt
                    ON vt.company_id = j.company_id
                   AND vt.id = j.voucher_type_id
                  JOIN mc_bank_statement_line sl
                    ON sl.company_id = m.company_id
                   AND sl.id = m.statement_line_id
                 WHERE m.company_id = ?
                   AND ba.bank_ledger_id = ?
                   AND m.match_state IN ('CONFIRMED', 'SUGGESTED')
                 ORDER BY m.confidence_score DESC, m.reconciled_at DESC
                """,
                (rs, rowNum) -> {
                    LocalDate vchDt = rs.getObject("effective_date", LocalDate.class);
                    LocalDate stmtDt = rs.getObject("stmt_txn_date", LocalDate.class);
                    int dayDelta = (vchDt != null && stmtDt != null)
                        ? (int) Math.abs(ChronoUnit.DAYS.between(vchDt, stmtDt))
                        : 0;
                    return new BankingDtos.BrsPotentialMatchItemDto(
                        rs.getObject("id", UUID.class),
                        rs.getObject("bank_allocation_id", UUID.class),
                        rs.getObject("statement_line_id", UUID.class),
                        rs.getObject("journal_id", UUID.class),
                        rs.getString("vch_no"),
                        rs.getString("vch_type"),
                        vchDt,
                        stmtDt,
                        rs.getObject("bankers_date", LocalDate.class),
                        dayDelta,
                        rs.getString("book_inst"),
                        rs.getString("stmt_inst"),
                        rs.getString("utr_reference"),
                        rs.getString("party_narr"),
                        rs.getString("stmt_desc"),
                        rs.getString("side"),
                        ExactMoneyValidator.formatExactScale(rs.getBigDecimal("matched_amount"), scale),
                        rs.getString("match_method"),
                        rs.getString("match_state"),
                        ExactMoneyValidator.formatExactScale(rs.getBigDecimal("confidence_score"), 2),
                        rs.getString("rejected_reason")
                    );
                },
                companyId,
                bankLedgerId
            );

            List<BankingDtos.BrsPotentialMatchItemDto> exactMatches = new ArrayList<>();
            List<BankingDtos.BrsPotentialMatchItemDto> probableMatches = new ArrayList<>();
            BigDecimal exactSum = BigDecimal.ZERO;
            BigDecimal probableSum = BigDecimal.ZERO;
            for (BankingDtos.BrsPotentialMatchItemDto item : allMatches) {
                if ("CONFIRMED".equals(item.matchState())) {
                    exactMatches.add(item);
                    exactSum = exactSum.add(new BigDecimal(item.amount()));
                } else if ("SUGGESTED".equals(item.matchState())) {
                    probableMatches.add(item);
                    probableSum = probableSum.add(new BigDecimal(item.amount()));
                }
            }

            BigDecimal unmBankW = BigDecimal.ZERO;
            BigDecimal unmBankD = BigDecimal.ZERO;
            for (BankingDtos.BrsStatementLineDto sl : brs.unmatchedStatementLines()) {
                unmBankW = unmBankW.add(new BigDecimal(sl.withdrawalAmount()));
                unmBankD = unmBankD.add(new BigDecimal(sl.depositAmount()));
            }
            BigDecimal unmBookDr = BigDecimal.ZERO;
            BigDecimal unmBookCr = BigDecimal.ZERO;
            for (BankingDtos.BrsAllocationRowDto al : brs.unreconciledAllocations()) {
                unmBookDr = unmBookDr.add(new BigDecimal(al.debitAmount()));
                unmBookCr = unmBookCr.add(new BigDecimal(al.creditAmount()));
            }

            return new BankingDtos.BrsPotentialMatchesSummaryDto(
                bankLedgerId,
                bankName,
                asOfDate,
                exactMatches.size(),
                ExactMoneyValidator.formatExactScale(exactSum, scale),
                List.copyOf(exactMatches),
                probableMatches.size(),
                ExactMoneyValidator.formatExactScale(probableSum, scale),
                List.copyOf(probableMatches),
                brs.unmatchedStatementLines().size(),
                ExactMoneyValidator.formatExactScale(unmBankW, scale),
                ExactMoneyValidator.formatExactScale(unmBankD, scale),
                brs.unmatchedStatementLines(),
                brs.unreconciledAllocations().size(),
                ExactMoneyValidator.formatExactScale(unmBookDr, scale),
                ExactMoneyValidator.formatExactScale(unmBookCr, scale),
                brs.unreconciledAllocations()
            );
        });
    }

    public BankingDtos.BrsSummaryDto acceptBrsMatch(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID matchId
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);

        return businessTxTemplate.execute(tx -> {
            sequenceHelper.allocateForCreate(companyId, false);
            ensurePrincipalProjected(actor);

            LockedBrsMatchRow match = lockBrsMatch(companyId, matchId);
            if (!"SUGGESTED".equals(match.matchState())) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-BNK-MATCH-CONFLICT",
                    "Match Not In Suggested State",
                    "Only SUGGESTED matches can be accepted (current state=" + match.matchState() + ")."
                );
            }
            if (match.allocBankersDate() != null || !"UNRECONCILED".equals(match.allocReconStatus())) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-BNK-MATCH-CONFLICT",
                    "Book Allocation Already Reconciled",
                    "Bank allocation " + match.bankAllocationId() + " is already reconciled."
                );
            }
            if ("RECONCILED".equals(match.stmtMatchStatus()) || "VOUCHER_CREATED".equals(match.stmtMatchStatus())) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-BNK-MATCH-CONFLICT",
                    "Statement Line Already Consumed",
                    "Bank statement line " + match.statementLineId() + " is already reconciled."
                );
            }

            businessJdbcTemplate.update(
                """
                UPDATE mc_brs_match
                   SET match_state = 'CONFIRMED',
                       reconciled_by = ?,
                       reconciled_at = clock_timestamp(),
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                actor.principalId(),
                companyId,
                matchId
            );
            businessJdbcTemplate.update(
                """
                UPDATE mc_bank_allocation
                   SET bankers_date = ?,
                       reconciliation_status = 'AUTO_MATCHED',
                       version_no = version_no + 1,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                match.bankersDate(),
                companyId,
                match.bankAllocationId()
            );
            businessJdbcTemplate.update(
                """
                UPDATE mc_bank_statement_line
                   SET match_status = 'RECONCILED'
                 WHERE company_id = ? AND id = ?
                """,
                companyId,
                match.statementLineId()
            );
            // Clear any competing SUGGESTED matches touching the same line or allocation
            businessJdbcTemplate.update(
                """
                UPDATE mc_brs_match
                   SET match_state = 'UNMATCHED',
                       updated_at = clock_timestamp()
                 WHERE company_id = ?
                   AND id <> ?
                   AND match_state = 'SUGGESTED'
                   AND (statement_line_id = ? OR bank_allocation_id = ?)
                """,
                companyId,
                matchId,
                match.statementLineId(),
                match.bankAllocationId()
            );

            refreshImportMatchedCount(companyId, match.statementImportId());

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "BRS_MATCH_ACCEPT",
                "BANK_RECONCILIATION",
                matchId.toString(),
                "SUCCESS",
                null,
                Map.of("bankLedgerId", match.bankLedgerId().toString())
            );

            LocalDate asOf = defaultAsOfDate(companyId);
            return computeBrsSummaryInTx(
                companyId,
                match.bankLedgerId(),
                null,
                match.bankersDate().isAfter(asOf) ? match.bankersDate() : asOf,
                false,
                true,
                true,
                true
            );
        });
    }

    public BankingDtos.BrsSummaryDto rejectBrsMatch(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID matchId,
        BankingDtos.RejectBrsMatchRequest req
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        String reason = (req != null && req.reason() != null && !req.reason().isBlank())
            ? trimMax(req.reason(), 255)
            : "Rejected by user during BRS review";

        return businessTxTemplate.execute(tx -> {
            sequenceHelper.allocateForCreate(companyId, false);
            ensurePrincipalProjected(actor);

            LockedBrsMatchRow match = lockBrsMatch(companyId, matchId);
            if (!"SUGGESTED".equals(match.matchState())) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-BNK-MATCH-CONFLICT",
                    "Match Not In Suggested State",
                    "Only SUGGESTED matches can be rejected (current state=" + match.matchState() + ")."
                );
            }

            businessJdbcTemplate.update(
                """
                UPDATE mc_brs_match
                   SET match_state = 'REJECTED',
                       rejected_reason = ?,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                reason,
                companyId,
                matchId
            );

            Integer otherActive = businessJdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                  FROM mc_brs_match
                 WHERE company_id = ?
                   AND statement_line_id = ?
                   AND match_state IN ('SUGGESTED', 'CONFIRMED')
                """,
                Integer.class,
                companyId,
                match.statementLineId()
            );
            if (otherActive == null || otherActive == 0) {
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_bank_statement_line
                       SET match_status = 'UNMATCHED'
                     WHERE company_id = ? AND id = ? AND match_status = 'SUGGESTED'
                    """,
                    companyId,
                    match.statementLineId()
                );
            }

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "BRS_MATCH_REJECT",
                "BANK_RECONCILIATION",
                matchId.toString(),
                "SUCCESS",
                null,
                Map.of("reason", reason)
            );

            return computeBrsSummaryInTx(
                companyId, match.bankLedgerId(), null, defaultAsOfDate(companyId), false, true, true, true
            );
        });
    }

    public BankingDtos.BrsSummaryDto unmatchBrsMatch(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID matchId
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);

        return businessTxTemplate.execute(tx -> {
            sequenceHelper.allocateForCreate(companyId, false);
            ensurePrincipalProjected(actor);

            LockedBrsMatchRow match = lockBrsMatch(companyId, matchId);
            if (!"CONFIRMED".equals(match.matchState())) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-BNK-MATCH-CONFLICT",
                    "Match Is Not Confirmed",
                    "Only CONFIRMED matches can be unmatched (current state=" + match.matchState() + ")."
                );
            }

            businessJdbcTemplate.update(
                """
                UPDATE mc_bank_allocation
                   SET bankers_date = NULL,
                       reconciliation_status = 'UNRECONCILED',
                       version_no = version_no + 1,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                companyId,
                match.bankAllocationId()
            );
            businessJdbcTemplate.update(
                """
                UPDATE mc_bank_statement_line
                   SET match_status = 'UNMATCHED'
                 WHERE company_id = ? AND id = ?
                """,
                companyId,
                match.statementLineId()
            );
            businessJdbcTemplate.update(
                """
                UPDATE mc_brs_match
                   SET match_state = 'UNMATCHED',
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                companyId,
                matchId
            );

            refreshImportMatchedCount(companyId, match.statementImportId());

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "BRS_UNMATCH",
                "BANK_RECONCILIATION",
                matchId.toString(),
                "SUCCESS",
                null,
                Map.of("bankLedgerId", match.bankLedgerId().toString())
            );

            return computeBrsSummaryInTx(
                companyId, match.bankLedgerId(), null, defaultAsOfDate(companyId), false, true, true, true
            );
        });
    }

    public BankingDtos.CreateVoucherFromBankLinesResponse createVoucherFromBankLines(
        MoneyCraftPrincipal actor,
        UUID companyId,
        BankingDtos.CreateVoucherFromBankLinesRequest req
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (req == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-CREATE-VOUCHER-REQUIRED",
                "Request Body Required",
                "Provide statementLineIds and counterparty allocations."
            );
        }

        LinkedHashSet<UUID> lineIdSet = new LinkedHashSet<>();
        if (req.statementLineIds() != null) {
            for (UUID id : req.statementLineIds()) {
                if (id != null) {
                    lineIdSet.add(id);
                }
            }
        }
        if (req.statementLineId() != null) {
            lineIdSet.add(req.statementLineId());
        }
        if (lineIdSet.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-STMT-LINES-REQUIRED",
                "Statement Lines Required",
                "Select at least one unreconciled bank statement line."
            );
        }
        if (req.allocations() == null || req.allocations().isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-ALLOCATIONS-REQUIRED",
                "Counterparty Allocations Required",
                "Provide at least one counterparty/expense ledger allocation."
            );
        }

        List<UUID> sortedLineIds = lineIdSet.stream()
            .sorted(Comparator.comparing(UUID::toString))
            .toList();

        return businessTxTemplate.execute(tx -> {
            ensurePrincipalProjected(actor);
            int scale = loadCompanyScale(companyId);

            // Lock selected statement lines in canonical UUID order
            List<LockedStmtLineForVoucher> selectedLines = new ArrayList<>(sortedLineIds.size());
            for (UUID lineId : sortedLineIds) {
                List<LockedStmtLineForVoucher> rows = businessJdbcTemplate.query(
                    """
                    SELECT id, statement_import_id, bank_ledger_id, txn_date, value_date,
                           instrument_no, utr_reference, description,
                           withdrawal_amount, deposit_amount, match_status
                      FROM mc_bank_statement_line
                     WHERE company_id = ? AND id = ?
                       FOR UPDATE
                    """,
                    (rs, r) -> new LockedStmtLineForVoucher(
                        rs.getObject("id", UUID.class),
                        rs.getObject("statement_import_id", UUID.class),
                        rs.getObject("bank_ledger_id", UUID.class),
                        rs.getObject("txn_date", LocalDate.class),
                        rs.getObject("value_date", LocalDate.class),
                        rs.getString("instrument_no"),
                        rs.getString("utr_reference"),
                        rs.getString("description"),
                        rs.getBigDecimal("withdrawal_amount"),
                        rs.getBigDecimal("deposit_amount"),
                        rs.getString("match_status")
                    ),
                    companyId,
                    lineId
                );
                if (rows.isEmpty()) {
                    throw new MoneyCraftException(
                        HttpStatus.NOT_FOUND,
                        "MC-BNK-STMT-LINE-NOT-FOUND",
                        "Bank Statement Line Not Found",
                        "Statement line " + lineId + " does not exist."
                    );
                }
                selectedLines.add(rows.getFirst());
            }

            UUID bankLedgerId = req.bankLedgerId() != null
                ? req.bankLedgerId()
                : selectedLines.getFirst().bankLedgerId();

            boolean hasWithdrawal = false;
            boolean hasDeposit = false;
            BigDecimal consolidatedTotal = BigDecimal.ZERO;
            LocalDate maxBankersDate = null;
            List<String> narrParts = new ArrayList<>();

            for (LockedStmtLineForVoucher line : selectedLines) {
                if (!bankLedgerId.equals(line.bankLedgerId())) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-BNK-MIXED-BANK-LEDGER",
                        "Mixed Bank Ledgers",
                        "All selected statement lines must belong to the same bank ledger."
                    );
                }
                if ("RECONCILED".equals(line.matchStatus()) || "VOUCHER_CREATED".equals(line.matchStatus())) {
                    throw new MoneyCraftException(
                        HttpStatus.CONFLICT,
                        "MC-BNK-STMT-LINE-ALREADY-RECONCILED",
                        "Statement Line Already Reconciled",
                        "Statement line " + line.id() + " is already in status " + line.matchStatus() + "."
                    );
                }
                boolean isW = line.withdrawalAmount().signum() > 0;
                boolean isD = line.depositAmount().signum() > 0;
                if (isW && isD) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-BNK-MIXED-DIRECTION",
                        "Ambiguous Statement Line Direction",
                        "Statement line " + line.id() + " has both withdrawal and deposit amounts."
                    );
                }
                hasWithdrawal |= isW;
                hasDeposit |= isD;
                BigDecimal lineAmt = isW ? line.withdrawalAmount() : line.depositAmount();
                consolidatedTotal = consolidatedTotal.add(lineAmt);
                LocalDate lineEffDate = line.valueDate() != null ? line.valueDate() : line.txnDate();
                if (maxBankersDate == null || lineEffDate.isAfter(maxBankersDate)) {
                    maxBankersDate = lineEffDate;
                }
                String descToken = firstNonBlank(line.description(), line.utrReference(), line.instrumentNo());
                if (!descToken.isBlank()) {
                    narrParts.add(descToken);
                }
            }

            if (hasWithdrawal && hasDeposit) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-BNK-MIXED-DIRECTION",
                    "Mixed Withdrawal and Deposit Lines",
                    "Selected bank statement lines must all be withdrawals or all be deposits."
                );
            }

            String bankSide = hasWithdrawal ? "CR" : "DR";
            String counterpartySide = hasWithdrawal ? "DR" : "CR";
            String vchTypeName = (req.voucherTypeName() != null && !req.voucherTypeName().isBlank())
                ? req.voucherTypeName().trim()
                : (hasWithdrawal ? "Payment" : "Receipt");

            // Validate counterparty allocations exact sum == consolidatedTotal
            BigDecimal allocSum = BigDecimal.ZERO;
            List<BigDecimal> parsedAllocAmounts = new ArrayList<>(req.allocations().size());
            for (int i = 0; i < req.allocations().size(); i++) {
                BankingDtos.BrsCounterpartyAllocationInput alloc = req.allocations().get(i);
                if (alloc == null || alloc.ledgerId() == null) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-BNK-ALLOCATION-LEDGER-REQUIRED",
                        "Counterparty Ledger Required",
                        "Allocation row " + (i + 1) + " requires a valid ledgerId."
                    );
                }
                BigDecimal amt = ExactMoneyValidator.parseAndValidateExactScale(
                    alloc.amount(), scale, "allocations[" + i + "].amount"
                );
                if (amt.signum() <= 0) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-BNK-ALLOCATION-AMOUNT-POSITIVE",
                        "Allocation Amount Must Be Positive",
                        "Allocation row " + (i + 1) + " amount must be > 0."
                    );
                }
                parsedAllocAmounts.add(amt);
                allocSum = allocSum.add(amt);
            }
            if (allocSum.compareTo(consolidatedTotal) != 0) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-BNK-VOUCHER-UNBALANCED",
                    "Counterparty Allocations Do Not Match Consolidated Bank Total",
                    "Counterparty sum \u20B9 " + ExactMoneyValidator.formatExactScale(allocSum, scale)
                        + " != selected bank statement total \u20B9 "
                        + ExactMoneyValidator.formatExactScale(consolidatedTotal, scale) + "."
                );
            }

            UUID primaryPartyId = req.allocations().getFirst().ledgerId();
            String primaryPartyName = requireLedgerName(companyId, primaryPartyId);
            LocalDate vchDate = req.voucherDate() != null ? req.voucherDate() : maxBankersDate;
            String narration = (req.narration() != null && !req.narration().isBlank())
                ? req.narration().trim()
                : trimMax("Auto-BRS voucher: " + String.join(" | ", narrParts), 500);

            // Build 1 BankAllocationDto per selected bank statement line so each maps 1:1 to mc_brs_match
            List<VoucherDtos.BankAllocationDto> bankAllocDtos = new ArrayList<>(selectedLines.size());
            for (LockedStmtLineForVoucher line : selectedLines) {
                BigDecimal lineAmt = hasWithdrawal ? line.withdrawalAmount() : line.depositAmount();
                LocalDate bDate = line.valueDate() != null ? line.valueDate() : line.txnDate();
                String txnType = inferTransactionType(line.instrumentNo(), line.utrReference(), line.description());
                bankAllocDtos.add(new VoucherDtos.BankAllocationDto(
                    null,
                    bankLedgerId,
                    txnType,
                    trimMax(line.instrumentNo(), 64),
                    line.txnDate(),
                    bDate,
                    trimMax(primaryPartyName, 200),
                    null,
                    trimMax(firstNonBlank(line.utrReference(), line.instrumentNo()), 80),
                    bankSide,
                    ExactMoneyValidator.formatExactScale(lineAmt, scale),
                    "AUTO_MATCHED"
                ));
            }

            List<VoucherDtos.VoucherLineRequest> vchLines = new ArrayList<>(req.allocations().size() + 1);
            int lineNo = 1;
            vchLines.add(new VoucherDtos.VoucherLineRequest(
                lineNo++,
                "BANK",
                bankLedgerId,
                bankSide,
                ExactMoneyValidator.formatExactScale(consolidatedTotal, scale),
                null, null, null, null, null, null, null,
                narration,
                List.of(),
                List.of(),
                bankAllocDtos
            ));

            for (int i = 0; i < req.allocations().size(); i++) {
                BankingDtos.BrsCounterpartyAllocationInput alloc = req.allocations().get(i);
                String amtStr = ExactMoneyValidator.formatExactScale(parsedAllocAmounts.get(i), scale);
                List<VoucherDtos.BillAllocationDto> normalizedBills = normalizeCounterpartyBills(
                    alloc.billAllocations(), counterpartySide
                );
                List<VoucherDtos.CostAllocationDto> costs = alloc.costAllocations() != null
                    ? alloc.costAllocations()
                    : List.of();
                vchLines.add(new VoucherDtos.VoucherLineRequest(
                    lineNo++,
                    i == 0 ? "PARTY" : "ACCOUNTING",
                    alloc.ledgerId(),
                    counterpartySide,
                    amtStr,
                    null, null, null, null, null, null, null,
                    alloc.lineNarration(),
                    normalizedBills,
                    costs,
                    List.of()
                ));
            }

            VoucherDtos.UpsertVoucherRequest vchReq = new VoucherDtos.UpsertVoucherRequest(
                null,
                vchTypeName,
                null,
                null,
                vchDate,
                vchDate,
                null,
                "AS_VOUCHER",
                "NORMAL",
                "POST",
                null,
                null,
                primaryPartyId,
                bankLedgerId,
                null,
                null,
                null,
                primaryPartyName,
                null,
                false,
                null,
                null,
                null,
                narration,
                null,
                null,
                vchLines,
                List.of()
            );

            VoucherDtos.VoucherDetailDto created = voucherService.createImportedVoucher(
                actor, companyId, vchReq, "BANK_STATEMENT_BRS", "CREATE"
            );

            // Retrieve persisted mc_bank_allocation rows for this voucher & stamp AUTO_MATCHED + mc_brs_match
            List<UUID> createdBankAllocIds = businessJdbcTemplate.query(
                """
                SELECT id
                  FROM mc_bank_allocation
                 WHERE company_id = ? AND journal_id = ? AND bank_ledger_id = ?
                 ORDER BY created_at ASC, id ASC
                """,
                (rs, r) -> rs.getObject("id", UUID.class),
                companyId,
                created.id(),
                bankLedgerId
            );

            Set<UUID> touchedImports = new HashSet<>();
            for (int i = 0; i < selectedLines.size(); i++) {
                LockedStmtLineForVoucher line = selectedLines.get(i);
                UUID bankAllocId = i < createdBankAllocIds.size()
                    ? createdBankAllocIds.get(i)
                    : createdBankAllocIds.getFirst();
                LocalDate bDate = line.valueDate() != null ? line.valueDate() : line.txnDate();
                BigDecimal lineAmt = hasWithdrawal ? line.withdrawalAmount() : line.depositAmount();

                businessJdbcTemplate.update(
                    """
                    UPDATE mc_bank_allocation
                       SET bankers_date = ?,
                           reconciliation_status = 'AUTO_MATCHED',
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE company_id = ? AND id = ?
                    """,
                    bDate,
                    companyId,
                    bankAllocId
                );

                businessJdbcTemplate.update(
                    """
                    INSERT INTO mc_brs_match (
                        id, company_id, statement_line_id, bank_allocation_id,
                        match_method, match_state, confidence_score, matched_amount,
                        bankers_date, reconciled_by, updated_at
                    ) VALUES (?, ?, ?, ?, 'VOUCHER_CREATED', 'CONFIRMED', 100.00, ?, ?, ?, clock_timestamp())
                    ON CONFLICT (company_id, statement_line_id, bank_allocation_id) DO UPDATE
                       SET match_method = 'VOUCHER_CREATED',
                           match_state = 'CONFIRMED',
                           confidence_score = 100.00,
                           matched_amount = EXCLUDED.matched_amount,
                           bankers_date = EXCLUDED.bankers_date,
                           reconciled_by = EXCLUDED.reconciled_by,
                           updated_at = clock_timestamp()
                    """,
                    UUID.randomUUID(),
                    companyId,
                    line.id(),
                    bankAllocId,
                    lineAmt,
                    bDate,
                    actor.principalId()
                );

                businessJdbcTemplate.update(
                    """
                    UPDATE mc_bank_statement_line
                       SET match_status = 'VOUCHER_CREATED',
                           created_journal_id = ?
                     WHERE company_id = ? AND id = ?
                    """,
                    created.id(),
                    companyId,
                    line.id()
                );
                touchedImports.add(line.statementImportId());
            }

            for (UUID impId : touchedImports) {
                refreshImportMatchedCount(companyId, impId);
            }

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "BRS_VOUCHER_CREATED",
                "BANK_RECONCILIATION",
                created.id().toString(),
                "SUCCESS",
                null,
                Map.of(
                    "bankLedgerId", bankLedgerId.toString(),
                    "voucherNumber", created.voucherNumber() == null ? "" : created.voucherNumber(),
                    "reconciledLineCount", selectedLines.size(),
                    "amount", ExactMoneyValidator.formatExactScale(consolidatedTotal, scale)
                )
            );

            LocalDate baseAsOf = defaultAsOfDate(companyId);
            LocalDate effAsOf = maxBankersDate.isAfter(baseAsOf) ? maxBankersDate : baseAsOf;
            BankingDtos.BrsSummaryDto brsSummary = computeBrsSummaryInTx(
                companyId, bankLedgerId, null, effAsOf, false, true, true, true
            );

            return new BankingDtos.CreateVoucherFromBankLinesResponse(
                created.id(),
                created.voucherNumber(),
                created.voucherTypeName(),
                created.voucherDate(),
                maxBankersDate,
                ExactMoneyValidator.formatExactScale(consolidatedTotal, scale),
                selectedLines.size(),
                created.status(),
                brsSummary
            );
        });
    }

    public List<BankingDtos.PayrollHeadDto> listPayrollHeads(MoneyCraftPrincipal principal, UUID companyId) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(tx -> businessJdbcTemplate.query(
            """
            SELECT ph.id, ph.name, ph.pay_head_type, ph.calculation_type, ph.ledger_id,
                   l.name AS ledger_name, ph.affect_net_salary, ph.payslip_display_name,
                   ph.active, ph.version_no
              FROM mc_payroll_head ph
              JOIN mc_ledger l
                ON l.company_id = ph.company_id
               AND l.id = ph.ledger_id
             WHERE ph.company_id = ?
             ORDER BY ph.name ASC
            """,
            (rs, rowNum) -> new BankingDtos.PayrollHeadDto(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("pay_head_type"),
                rs.getString("calculation_type"),
                rs.getObject("ledger_id", UUID.class),
                rs.getString("ledger_name"),
                rs.getBoolean("affect_net_salary"),
                rs.getString("payslip_display_name"),
                rs.getBoolean("active"),
                rs.getLong("version_no")
            ),
            companyId
        ));
    }

    public BankingDtos.PayrollHeadDto createPayrollHead(
        MoneyCraftPrincipal actor,
        UUID companyId,
        BankingDtos.CreatePayrollHeadRequest req
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (req == null || req.name() == null || req.name().isBlank() || req.ledgerId() == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-PAY-HEAD-INVALID",
                "Payroll Head Name and Ledger Required",
                "Fields 'name' and 'ledgerId' are required."
            );
        }
        String headType = firstNonBlank(req.payHeadType(), "EARNINGS_FOR_EMPLOYEES").toUpperCase(Locale.ROOT);
        String calcType = firstNonBlank(req.calculationType(), "FLAT_RATE").toUpperCase(Locale.ROOT);
        boolean affectNet = req.affectNetSalary() == null || req.affectNetSalary();
        String name = req.name().trim();
        String displayName = firstNonBlank(req.payslipDisplayName(), name);

        return businessTxTemplate.execute(tx -> {
            sequenceHelper.allocateForCreate(companyId, false);
            String ledgerName = requireLedgerName(companyId, req.ledgerId());
            UUID id = UUID.randomUUID();
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_payroll_head (
                    id, company_id, name, pay_head_type, calculation_type,
                    ledger_id, affect_net_salary, payslip_display_name, active, version_no
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, true, 1)
                """,
                id, companyId, name, headType, calcType, req.ledgerId(), affectNet, displayName
            );
            return new BankingDtos.PayrollHeadDto(
                id, name, headType, calcType, req.ledgerId(), ledgerName, affectNet, displayName, true, 1L
            );
        });
    }

    public List<BankingDtos.EmployeeDto> listEmployees(MoneyCraftPrincipal principal, UUID companyId) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(tx -> businessJdbcTemplate.query(
            """
            SELECT id, employee_code, name, department, designation, cost_centre_id,
                   date_of_joining, date_of_resignation, pan_plain_masked, uan_no, esi_no,
                   bank_details_gcm, active, version_no
              FROM mc_employee
             WHERE company_id = ?
             ORDER BY employee_code ASC
            """,
            (rs, rowNum) -> new BankingDtos.EmployeeDto(
                rs.getObject("id", UUID.class),
                rs.getString("employee_code"),
                rs.getString("name"),
                rs.getString("department"),
                rs.getString("designation"),
                rs.getObject("cost_centre_id", UUID.class),
                rs.getObject("date_of_joining", LocalDate.class),
                rs.getObject("date_of_resignation", LocalDate.class),
                rs.getString("pan_plain_masked"),
                rs.getString("uan_no"),
                rs.getString("esi_no"),
                rs.getBytes("bank_details_gcm") != null,
                rs.getBoolean("active"),
                rs.getLong("version_no")
            ),
            companyId
        ));
    }

    public BankingDtos.EmployeeDto createEmployee(
        MoneyCraftPrincipal actor,
        UUID companyId,
        BankingDtos.CreateEmployeeRequest req
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        String resolvedName = req == null ? null : firstNonBlank(req.name(), req.employeeName());
        if (req == null || req.employeeCode() == null || req.employeeCode().isBlank()
            || resolvedName == null || resolvedName.isBlank() || req.dateOfJoining() == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-PAY-EMPLOYEE-INVALID",
                "Employee Code, Name, and Date of Joining Required",
                "Fields 'employeeCode', 'name', and 'dateOfJoining' are required."
            );
        }

        String code = req.employeeCode().trim();
        String name = resolvedName.trim();
        String resolvedUan = firstNonBlank(req.uanNo(), req.uan());
        String resolvedBankAcc = firstNonBlank(req.bankAccountNo(), req.bankAccountNumber());
        byte[] panSiv = null;
        String panMasked = null;
        if (req.pan() != null && !req.pan().isBlank()) {
            String cleanPan = req.pan().trim().toUpperCase(Locale.ROOT);
            panSiv = tinkCryptoService.encryptDeterministicSiv(companyId, "mc_employee", "pan_siv", cleanPan);
            panMasked = ExactMoneyValidator.maskPan(cleanPan);
        }

        UUID empId = UUID.randomUUID();
        byte[] bankGcm = null;
        if (resolvedBankAcc != null && !resolvedBankAcc.isBlank()) {
            String json = objectMapper.writeValueAsString(Map.of(
                "accountNo", resolvedBankAcc.trim(),
                "ifsc", firstNonBlank(req.bankIfsc(), ""),
                "bankName", firstNonBlank(req.bankName(), "")
            ));
            byte[] ad = ("mc_employee:" + companyId + ":" + empId).getBytes(StandardCharsets.UTF_8);
            bankGcm = tinkCryptoService.encryptGcm(ad, json.getBytes(StandardCharsets.UTF_8));
        }

        final byte[] finalPanSiv = panSiv;
        final String finalPanMasked = panMasked;
        final byte[] finalBankGcm = bankGcm;

        return businessTxTemplate.execute(tx -> {
            sequenceHelper.allocateForCreate(companyId, false);
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_employee (
                    id, company_id, employee_code, name, department, designation,
                    cost_centre_id, date_of_joining, date_of_resignation,
                    pan_siv, pan_plain_masked, uan_no, esi_no, bank_details_gcm,
                    active, version_no
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, true, 1)
                """,
                empId,
                companyId,
                code,
                name,
                trimMax(req.department(), 120),
                trimMax(req.designation(), 120),
                req.costCentreId(),
                req.dateOfJoining(),
                req.dateOfResignation(),
                finalPanSiv,
                finalPanMasked,
                trimMax(resolvedUan, 24),
                trimMax(req.esiNo(), 24),
                finalBankGcm
            );

            return new BankingDtos.EmployeeDto(
                empId,
                code,
                name,
                req.department(),
                req.designation(),
                req.costCentreId(),
                req.dateOfJoining(),
                req.dateOfResignation(),
                finalPanMasked,
                resolvedUan,
                req.esiNo(),
                finalBankGcm != null,
                true,
                1L
            );
        });
    }

    private static final String OCR_SELECT_COLUMNS = """
        SELECT id, source_file_name, content_type, file_sha256, ocr_provider, target_voucher_category,
               extracted_supplier_name, extracted_supplier_gstin, extracted_invoice_no,
               extracted_invoice_date, extracted_total_amount, extracted_tax_amount,
               extracted_cgst_amount, extracted_sgst_amount, extracted_igst_amount, extracted_cess_amount,
               extracted_line_items_json::text AS line_items_json,
               confidence_pct, review_status, mapped_party_ledger_id, promoted_journal_id,
               duplicate_of_journal_id, duplicate_of_doc_id, rejection_reason, conversion_mode,
               reviewed_by, reviewed_at, version_no
          FROM mc_imported_doc_staging
        """;

    public List<BankingDtos.OcrStagedDocumentDto> listOcrDocuments(
        MoneyCraftPrincipal principal,
        UUID companyId
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(tx -> {
            int scale = loadCompanyScale(companyId);
            return businessJdbcTemplate.query(
                OCR_SELECT_COLUMNS + " WHERE company_id = ? ORDER BY created_at DESC",
                (rs, rowNum) -> mapOcrRow(rs, scale),
                companyId
            );
        });
    }

    public BankingDtos.OcrStagedDocumentDto stageOcrDocument(
        MoneyCraftPrincipal actor,
        UUID companyId,
        BankingDtos.CreateOcrStagedDocRequest req
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireInventoryWriteRole(rbacGuard, actor, companyId);
        if (req == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-OCR-BODY-REQUIRED",
                "OCR Document Payload Required",
                "Request body is required."
            );
        }

        // W7-SRV-010: Fail closed with 503 MC-CONNECTOR-DISABLED if external OCR requested while SPI disabled!
        if (Boolean.TRUE.equals(req.useExternalOcrConnector())) {
            if (outboundConnectorRegistry == null || !outboundConnectorRegistry.isConnectorSpiEnabled()) {
                throw new MoneyCraftException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "MC-CONNECTOR-DISABLED",
                    "Outbound OCR Connector Disabled",
                    "External OCR extraction requires enabling moneycraft.connector.enabled and allowlisting OCR_ENGINE."
                );
            }
            outboundConnectorRegistry.requireEnabledConnector(
                "OCR_ENGINE",
                URI.create("https://ocr.moneycraft.local/v1/extract")
            );
        }

        String fileName = firstNonBlank(req.fileName(), "scanned-invoice.pdf");
        String contentType = firstNonBlank(req.contentType(), "application/pdf");
        String targetCat = resolveTargetCategory(req.targetVoucherCategory(), req.documentType());
        String ocrProvider = Boolean.TRUE.equals(req.useExternalOcrConnector())
            ? "OCR_ENGINE_SPI"
            : firstNonBlank(
                req.ocrProvider(),
                (req.rawExtractedJson() != null && !req.rawExtractedJson().isBlank())
                    ? "LOCAL_JSON_STRUCTURED"
                    : "LOCAL_MANUAL"
            );

        return businessTxTemplate.execute(tx -> {
            CompanyMasterSequenceHelper.AllocatedMasterSeq seq = sequenceHelper.allocateForCreate(companyId, false);
            ensurePrincipalProjected(actor);
            int scale = seq.currencyScale();

            // Hydrate fallback fields from rawExtractedJson if caller submitted structured JSON
            JsonNode extractedJsonNode = parseOptionalJsonObject(req.rawExtractedJson());
            String supplierName = firstNonBlank(req.supplierName(), jsonText(extractedJsonNode, "supplierName"));
            String supplierGstin = firstNonBlank(req.supplierGstin(), jsonText(extractedJsonNode, "supplierGstin"));
            if (!supplierGstin.isEmpty()) {
                supplierGstin = supplierGstin.toUpperCase(Locale.ROOT);
            }
            String invoiceNo = firstNonBlank(req.invoiceNumber(), jsonText(extractedJsonNode, "invoiceNumber"));
            LocalDate invDate = req.invoiceDate() != null
                ? req.invoiceDate()
                : tryParseFlexDate(jsonText(extractedJsonNode, "invoiceDate"));
            if (invDate == null) {
                invDate = defaultAsOfDate(companyId);
            }

            OcrConfidenceAndGstHelper.ResolvedOcrAmounts amounts = OcrConfidenceAndGstHelper.validateAndResolveAmounts(
                firstNonBlank(req.taxableAmount(), jsonText(extractedJsonNode, "taxableAmount")),
                firstNonBlank(req.taxAmount(), jsonText(extractedJsonNode, "taxAmount")),
                firstNonBlank(req.cgstAmount(), jsonText(extractedJsonNode, "cgstAmount")),
                firstNonBlank(req.sgstAmount(), jsonText(extractedJsonNode, "sgstAmount")),
                firstNonBlank(req.igstAmount(), jsonText(extractedJsonNode, "igstAmount")),
                firstNonBlank(req.cessAmount(), jsonText(extractedJsonNode, "cessAmount")),
                firstNonBlank(req.totalAmount(), jsonText(extractedJsonNode, "totalAmount")),
                scale
            );

            List<BankingDtos.OcrLineItemDto> lineItems = OcrConfidenceAndGstHelper.sanitizeLineItems(
                req.lineItems(), scale
            );
            String lineItemsJson = serializeJson(lineItems);

            BigDecimal confidencePct = OcrConfidenceAndGstHelper.computeDeterministicConfidence(
                supplierName,
                supplierGstin,
                invoiceNo,
                invDate,
                amounts.totalAmount(),
                amounts.taxAmount(),
                amounts.taxableAmount(),
                lineItems,
                req.confidencePct()
            );

            byte[] rawBlob = req.base64Blob() != null && !req.base64Blob().isBlank()
                ? decodeBase64Strict(req.base64Blob().trim(), "base64Blob")
                : (fileName + ":" + invoiceNo + ":" + amounts.totalAmount())
                    .getBytes(StandardCharsets.UTF_8);
            byte[] fileSha256 = sha256(rawBlob);

            UUID docId = UUID.randomUUID();
            byte[] ad = ("mc_imported_doc_staging:" + companyId + ":" + docId).getBytes(StandardCharsets.UTF_8);
            byte[] encryptedBlob = tinkCryptoService.encryptGcm(ad, rawBlob);

            DuplicateInvoiceMatch dup = detectDuplicateSupplierInvoice(
                companyId,
                docId,
                invoiceNo,
                supplierGstin,
                req.mappedPartyLedgerId()
            );

            String payloadJson = req.rawExtractedJson() != null && !req.rawExtractedJson().isBlank()
                ? req.rawExtractedJson()
                : serializeJson(Map.of(
                    "invoiceNumber", invoiceNo,
                    "supplierName", supplierName,
                    "supplierGstin", supplierGstin,
                    "totalAmount", ExactMoneyValidator.formatExactScale(amounts.totalAmount(), scale),
                    "confidencePct", ExactMoneyValidator.formatExactScale(confidencePct, 2)
                ));

            businessJdbcTemplate.update(
                """
                INSERT INTO mc_imported_doc_staging (
                    id, company_id, source_file_name, content_type, file_sha256,
                    encrypted_blob_gcm, ocr_provider, review_status, target_voucher_category,
                    extracted_supplier_name, extracted_supplier_gstin, extracted_invoice_no,
                    extracted_invoice_date, extracted_total_amount, extracted_tax_amount,
                    extracted_cgst_amount, extracted_sgst_amount, extracted_igst_amount, extracted_cess_amount,
                    extracted_line_items_json, confidence_pct,
                    duplicate_of_journal_id, duplicate_of_doc_id, conversion_mode,
                    extracted_text, extracted_payload_json, mapped_party_ledger_id,
                    version_no, created_by
                ) VALUES (
                    ?, ?, ?, ?, ?,
                    ?, ?, 'EXTRACTED_PENDING_REVIEW', ?,
                    ?, ?, ?,
                    ?, ?, ?,
                    ?, ?, ?, ?,
                    CAST(? AS jsonb), ?,
                    ?, ?, 'POSTED',
                    ?, CAST(? AS jsonb), ?,
                    1, ?
                )
                """,
                docId,
                companyId,
                fileName,
                contentType,
                fileSha256,
                encryptedBlob,
                trimMax(ocrProvider, 64),
                targetCat,
                trimMax(supplierName, 200),
                trimMax(supplierGstin, 15),
                trimMax(invoiceNo, 64),
                invDate,
                amounts.totalAmount(),
                amounts.taxAmount(),
                amounts.cgstAmount(),
                amounts.sgstAmount(),
                amounts.igstAmount(),
                amounts.cessAmount(),
                lineItemsJson,
                confidencePct,
                dup.duplicateOfJournalId(),
                dup.duplicateOfDocId(),
                firstNonBlank(req.extractedText(), fileName),
                payloadJson,
                req.mappedPartyLedgerId(),
                actor.principalId()
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "OCR_DOCUMENT_STAGE",
                "OCR_STAGED_DOC",
                docId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "fileName", fileName,
                    "targetCategory", targetCat,
                    "confidencePct", ExactMoneyValidator.formatExactScale(confidencePct, 2),
                    "duplicateDetected", dup.isDuplicate()
                )
            );

            return businessJdbcTemplate.query(
                OCR_SELECT_COLUMNS + " WHERE company_id = ? AND id = ?",
                (rs, rowNum) -> mapOcrRow(rs, scale),
                companyId,
                docId
            ).getFirst();
        });
    }

    public BankingDtos.OcrStagedDocumentDto updateOcrDocument(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID docId,
        BankingDtos.UpdateOcrStagedDocRequest req
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireInventoryWriteRole(rbacGuard, actor, companyId);
        if (req == null) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-OCR-BODY-REQUIRED",
                "OCR Update Payload Required",
                "Request body is required."
            );
        }

        return businessTxTemplate.execute(tx -> {
            ensurePrincipalProjected(actor);
            int scale = loadCompanyScale(companyId);

            List<StagedDocRow> rows = loadStagedDocForUpdate(companyId, docId);
            if (rows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-OCR-DOC-NOT-FOUND",
                    "Staged OCR Document Not Found",
                    "OCR document " + docId + " does not exist."
                );
            }
            StagedDocRow existing = rows.getFirst();
            if ("APPROVED_CONVERTED".equals(existing.reviewStatus())) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-OCR-ALREADY-CONVERTED",
                    "OCR Document Already Converted",
                    "Converted OCR document " + docId + " cannot be edited."
                );
            }
            if (req.versionNo() != null && req.versionNo() != existing.versionNo()) {
                throw new MoneyCraftException(
                    HttpStatus.PRECONDITION_FAILED,
                    "MC-CONCURRENCY-STALE-VERSION",
                    "Stale OCR Document Version",
                    "Expected version " + req.versionNo() + " but current version is " + existing.versionNo() + "."
                );
            }

            String targetCat = (req.targetVoucherCategory() != null && !req.targetVoucherCategory().isBlank())
                ? resolveTargetCategory(req.targetVoucherCategory(), null)
                : existing.targetCategory();
            String supplierName = req.supplierName() != null ? req.supplierName().trim() : existing.supplierName();
            String supplierGstin = req.supplierGstin() != null
                ? req.supplierGstin().trim().toUpperCase(Locale.ROOT)
                : existing.supplierGstin();
            String invoiceNo = req.invoiceNumber() != null ? req.invoiceNumber().trim() : existing.invoiceNo();
            LocalDate invDate = req.invoiceDate() != null ? req.invoiceDate() : existing.invoiceDate();
            UUID mappedParty = req.mappedPartyLedgerId() != null
                ? req.mappedPartyLedgerId()
                : existing.mappedPartyLedgerId();

            String effTotal = req.totalAmount() != null
                ? req.totalAmount()
                : ExactMoneyValidator.formatExactScale(
                    existing.extractedTotalAmount() != null ? existing.extractedTotalAmount() : BigDecimal.ZERO, scale
                );
            String effTax = req.taxAmount() != null
                ? req.taxAmount()
                : (req.cgstAmount() != null || req.sgstAmount() != null
                    || req.igstAmount() != null || req.cessAmount() != null
                    ? null
                    : ExactMoneyValidator.formatExactScale(
                        existing.extractedTaxAmount() != null ? existing.extractedTaxAmount() : BigDecimal.ZERO, scale
                    ));
            String effCgst = req.cgstAmount() != null
                ? req.cgstAmount()
                : ExactMoneyValidator.formatExactScale(existing.cgstAmount(), scale);
            String effSgst = req.sgstAmount() != null
                ? req.sgstAmount()
                : ExactMoneyValidator.formatExactScale(existing.sgstAmount(), scale);
            String effIgst = req.igstAmount() != null
                ? req.igstAmount()
                : ExactMoneyValidator.formatExactScale(existing.igstAmount(), scale);
            String effCess = req.cessAmount() != null
                ? req.cessAmount()
                : ExactMoneyValidator.formatExactScale(existing.cessAmount(), scale);

            OcrConfidenceAndGstHelper.ResolvedOcrAmounts amounts = OcrConfidenceAndGstHelper.validateAndResolveAmounts(
                req.taxableAmount(),
                effTax,
                effCgst,
                effSgst,
                effIgst,
                effCess,
                effTotal,
                scale
            );

            List<BankingDtos.OcrLineItemDto> lineItems = req.lineItems() != null
                ? OcrConfidenceAndGstHelper.sanitizeLineItems(req.lineItems(), scale)
                : deserializeOcrLineItems(existing.lineItemsJson());
            String lineItemsJson = serializeJson(lineItems);

            BigDecimal confidencePct = OcrConfidenceAndGstHelper.computeDeterministicConfidence(
                supplierName,
                supplierGstin,
                invoiceNo,
                invDate,
                amounts.totalAmount(),
                amounts.taxAmount(),
                amounts.taxableAmount(),
                lineItems,
                req.confidencePct()
            );

            DuplicateInvoiceMatch dup = detectDuplicateSupplierInvoice(
                companyId,
                docId,
                invoiceNo,
                supplierGstin,
                mappedParty
            );

            businessJdbcTemplate.update(
                """
                UPDATE mc_imported_doc_staging
                   SET review_status = 'IN_REVIEW',
                       target_voucher_category = ?,
                       extracted_supplier_name = ?,
                       extracted_supplier_gstin = ?,
                       extracted_invoice_no = ?,
                       extracted_invoice_date = ?,
                       extracted_total_amount = ?,
                       extracted_tax_amount = ?,
                       extracted_cgst_amount = ?,
                       extracted_sgst_amount = ?,
                       extracted_igst_amount = ?,
                       extracted_cess_amount = ?,
                       extracted_line_items_json = CAST(? AS jsonb),
                       confidence_pct = ?,
                       duplicate_of_journal_id = ?,
                       duplicate_of_doc_id = ?,
                       mapped_party_ledger_id = ?,
                       extracted_text = COALESCE(?, extracted_text),
                       version_no = version_no + 1,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                targetCat,
                trimMax(supplierName, 200),
                trimMax(supplierGstin, 15),
                trimMax(invoiceNo, 64),
                invDate,
                amounts.totalAmount(),
                amounts.taxAmount(),
                amounts.cgstAmount(),
                amounts.sgstAmount(),
                amounts.igstAmount(),
                amounts.cessAmount(),
                lineItemsJson,
                confidencePct,
                dup.duplicateOfJournalId(),
                dup.duplicateOfDocId(),
                mappedParty,
                req.extractedText(),
                companyId,
                docId
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "OCR_DOCUMENT_UPDATE",
                "OCR_STAGED_DOC",
                docId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "confidencePct", ExactMoneyValidator.formatExactScale(confidencePct, 2),
                    "duplicateDetected", dup.isDuplicate()
                )
            );

            return businessJdbcTemplate.query(
                OCR_SELECT_COLUMNS + " WHERE company_id = ? AND id = ?",
                (rs, rowNum) -> mapOcrRow(rs, scale),
                companyId,
                docId
            ).getFirst();
        });
    }

    public BankingDtos.OcrStagedDocumentDto rejectOcrDocument(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID docId,
        BankingDtos.RejectOcrDocumentRequest req
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);
        if (req == null || req.reason() == null || req.reason().trim().length() < 5) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-OCR-REJECT-REASON-REQUIRED",
                "Rejection Reason Required",
                "Provide a rejection/archive reason of at least 5 characters."
            );
        }
        String targetStatus = (req.targetStatus() == null || req.targetStatus().isBlank())
            ? "REJECTED"
            : req.targetStatus().trim().toUpperCase(Locale.ROOT);
        if (!Set.of("REJECTED", "REJECTED_DUPLICATE", "ARCHIVED").contains(targetStatus)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-OCR-INVALID-REJECT-STATUS",
                "Invalid Reject Target Status",
                "targetStatus must be REJECTED, REJECTED_DUPLICATE, or ARCHIVED."
            );
        }
        String reason = trimMax(req.reason(), 512);

        return businessTxTemplate.execute(tx -> {
            ensurePrincipalProjected(actor);
            int scale = loadCompanyScale(companyId);

            List<StagedDocRow> rows = loadStagedDocForUpdate(companyId, docId);
            if (rows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-OCR-DOC-NOT-FOUND",
                    "Staged OCR Document Not Found",
                    "OCR document " + docId + " does not exist."
                );
            }
            StagedDocRow existing = rows.getFirst();
            if ("APPROVED_CONVERTED".equals(existing.reviewStatus())) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-OCR-ALREADY-CONVERTED",
                    "OCR Document Already Converted",
                    "Converted OCR document " + docId + " cannot be rejected or archived."
                );
            }

            businessJdbcTemplate.update(
                """
                UPDATE mc_imported_doc_staging
                   SET review_status = ?,
                       rejection_reason = ?,
                       reviewed_by = ?,
                       reviewed_at = clock_timestamp(),
                       version_no = version_no + 1,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                targetStatus,
                reason,
                actor.principalId(),
                companyId,
                docId
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "OCR_DOCUMENT_REJECT",
                "OCR_STAGED_DOC",
                docId.toString(),
                "SUCCESS",
                null,
                Map.of("targetStatus", targetStatus, "reason", reason)
            );

            return businessJdbcTemplate.query(
                OCR_SELECT_COLUMNS + " WHERE company_id = ? AND id = ?",
                (rs, rowNum) -> mapOcrRow(rs, scale),
                companyId,
                docId
            ).getFirst();
        });
    }

    public BankingDtos.ApproveConvertOcrResponse approveAndConvertOcrDocument(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID docId,
        BankingDtos.ApproveConvertOcrRequest req
    ) {
        authorityGuard.assertActiveLease();
        CompanyMasterSequenceHelper.requireMasterWriteRole(rbacGuard, actor, companyId);

        String conversionMode = (req != null && req.conversionMode() != null && !req.conversionMode().isBlank())
            ? req.conversionMode().trim().toUpperCase(Locale.ROOT)
            : "POSTED";
        if (!"DRAFT".equals(conversionMode) && !"POSTED".equals(conversionMode)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-OCR-INVALID-CONVERSION-MODE",
                "Invalid Conversion Mode",
                "conversionMode must be DRAFT or POSTED."
            );
        }

        return businessTxTemplate.execute(tx -> {
            ensurePrincipalProjected(actor);
            int scale = loadCompanyScale(companyId);

            List<StagedDocRow> docs = loadStagedDocForUpdate(companyId, docId);
            if (docs.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-OCR-DOC-NOT-FOUND",
                    "Staged OCR Document Not Found",
                    "OCR document " + docId + " does not exist."
                );
            }
            StagedDocRow doc = docs.getFirst();
            if ("APPROVED_CONVERTED".equals(doc.reviewStatus()) && doc.promotedJournalId() != null) {
                return new BankingDtos.ApproveConvertOcrResponse(
                    docId,
                    doc.promotedJournalId(),
                    "",
                    "APPROVED_CONVERTED",
                    doc.conversionMode(),
                    "DRAFT".equals(doc.conversionMode()) ? "DRAFT" : "POSTED",
                    docId
                );
            }
            if (Set.of("REJECTED", "REJECTED_DUPLICATE", "ARCHIVED", "FAILED").contains(doc.reviewStatus())) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-OCR-INVALID-STATE",
                    "OCR Document Cannot Be Converted",
                    "OCR document in status " + doc.reviewStatus() + " cannot be converted."
                );
            }

            // Re-verify duplicate supplier invoice guard
            UUID requestedParty = req != null ? req.partyLedgerId() : null;
            DuplicateInvoiceMatch liveDup = detectDuplicateSupplierInvoice(
                companyId,
                docId,
                doc.invoiceNo(),
                doc.supplierGstin(),
                requestedParty != null ? requestedParty : doc.mappedPartyLedgerId()
            );
            boolean hasDup = doc.duplicateOfJournalId() != null
                || doc.duplicateOfDocId() != null
                || liveDup.isDuplicate();
            if (hasDup && (req == null || !Boolean.TRUE.equals(req.allowDuplicateOverride()))) {
                throw new MoneyCraftException(
                    HttpStatus.CONFLICT,
                    "MC-OCR-DUPLICATE-INVOICE",
                    "Duplicate Supplier Invoice Detected",
                    "Invoice '" + firstNonBlank(doc.invoiceNo(), "") + "' appears to be a duplicate. "
                        + "Set allowDuplicateOverride=true after human verification to proceed."
                );
            }

            BigDecimal verifiedAmt = (req != null && req.verifiedTotalAmount() != null
                && !req.verifiedTotalAmount().isBlank())
                ? ExactMoneyValidator.parseAndValidateExactScale(req.verifiedTotalAmount(), scale, "verifiedTotalAmount")
                : (doc.extractedTotalAmount() != null ? doc.extractedTotalAmount() : BigDecimal.ZERO);
            if (verifiedAmt.signum() <= 0) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-OCR-POSITIVE-AMOUNT-REQUIRED",
                    "Verified Amount Must Be Positive",
                    "Approved OCR conversion requires a positive verifiedTotalAmount."
                );
            }

            boolean salesSide = "SALES".equals(doc.targetCategory());
            String defaultVchType = switch (doc.targetCategory()) {
                case "SALES" -> "Sales";
                case "EXPENSE_PAYMENT" -> "Payment";
                case "CREDIT_NOTE" -> "Credit Note";
                case "DEBIT_NOTE" -> "Debit Note";
                default -> "Purchase";
            };
            String vchTypeName = (req != null && req.voucherTypeName() != null && !req.voucherTypeName().isBlank())
                ? req.voucherTypeName().trim()
                : defaultVchType;

            UUID partyLedgerId = resolveOrCreatePartyLedger(
                companyId,
                requestedParty,
                doc.mappedPartyLedgerId(),
                doc.supplierName(),
                doc.supplierGstin(),
                salesSide
            );
            UUID counterLedgerId = resolveOrCreateCounterLedger(
                companyId,
                req != null ? req.expenseOrPurchaseLedgerId() : null,
                doc.targetCategory()
            );

            boolean partyBillWise = Boolean.TRUE.equals(businessJdbcTemplate.queryForObject(
                "SELECT maintain_balances_bill_by_bill FROM mc_ledger WHERE company_id = ? AND id = ?",
                Boolean.class,
                companyId,
                partyLedgerId
            ));

            String amtStr = ExactMoneyValidator.formatExactScale(verifiedAmt, scale);
            LocalDate vchDate = (req != null && req.voucherDate() != null)
                ? req.voucherDate()
                : (doc.invoiceDate() != null ? doc.invoiceDate() : defaultAsOfDate(companyId));

            String partySide = salesSide ? "DR" : "CR";
            String counterSide = salesSide ? "CR" : "DR";
            String billRef = firstNonBlank(doc.invoiceNo(), "OCR-" + docId.toString().substring(0, 8));

            List<VoucherDtos.BillAllocationDto> partyBills;
            if (req != null && req.billAllocations() != null && !req.billAllocations().isEmpty()) {
                partyBills = normalizeCounterpartyBills(req.billAllocations(), partySide);
            } else if (partyBillWise) {
                partyBills = List.of(new VoucherDtos.BillAllocationDto(
                    null, "NEW_REF", billRef, null, vchDate, partySide, amtStr, null, null, null, null, null
                ));
            } else {
                partyBills = List.of();
            }

            // Build multi-line voucher supporting per-head GST duty ledgers while preserving SUM(DR) == SUM(CR)
            List<VoucherDtos.VoucherLineRequest> vchLines = new ArrayList<>();
            int lineNo = 1;
            vchLines.add(new VoucherDtos.VoucherLineRequest(
                lineNo++, "PARTY", partyLedgerId, partySide, amtStr,
                null, null, null, null, null, null, null, null,
                partyBills, List.of(), List.of()
            ));

            BigDecimal allocatedDuty = BigDecimal.ZERO;
            List<VoucherDtos.VoucherLineRequest> dutyLines = new ArrayList<>();
            BigDecimal cgst = doc.cgstAmount() != null ? doc.cgstAmount() : BigDecimal.ZERO;
            BigDecimal sgst = doc.sgstAmount() != null ? doc.sgstAmount() : BigDecimal.ZERO;
            BigDecimal igst = doc.igstAmount() != null ? doc.igstAmount() : BigDecimal.ZERO;
            BigDecimal cess = doc.cessAmount() != null ? doc.cessAmount() : BigDecimal.ZERO;

            if (cgst.add(sgst).add(igst).add(cess).compareTo(verifiedAmt) < 0) {
                if (cgst.signum() > 0) {
                    UUID lid = resolveOptionalDutyLedger(companyId, req != null ? req.cgstLedgerId() : null, "CGST");
                    if (lid != null) {
                        allocatedDuty = allocatedDuty.add(cgst);
                        dutyLines.add(new VoucherDtos.VoucherLineRequest(
                            0, "TAX", lid, counterSide, ExactMoneyValidator.formatExactScale(cgst, scale),
                            null, null, null, null, null, null, null, null,
                            List.of(), List.of(), List.of()
                        ));
                    }
                }
                if (sgst.signum() > 0) {
                    UUID lid = resolveOptionalDutyLedger(companyId, req != null ? req.sgstLedgerId() : null, "SGST");
                    if (lid != null) {
                        allocatedDuty = allocatedDuty.add(sgst);
                        dutyLines.add(new VoucherDtos.VoucherLineRequest(
                            0, "TAX", lid, counterSide, ExactMoneyValidator.formatExactScale(sgst, scale),
                            null, null, null, null, null, null, null, null,
                            List.of(), List.of(), List.of()
                        ));
                    }
                }
                if (igst.signum() > 0) {
                    UUID lid = resolveOptionalDutyLedger(companyId, req != null ? req.igstLedgerId() : null, "IGST");
                    if (lid != null) {
                        allocatedDuty = allocatedDuty.add(igst);
                        dutyLines.add(new VoucherDtos.VoucherLineRequest(
                            0, "TAX", lid, counterSide, ExactMoneyValidator.formatExactScale(igst, scale),
                            null, null, null, null, null, null, null, null,
                            List.of(), List.of(), List.of()
                        ));
                    }
                }
                if (cess.signum() > 0) {
                    UUID lid = resolveOptionalDutyLedger(companyId, req != null ? req.cessLedgerId() : null, "CESS");
                    if (lid != null) {
                        allocatedDuty = allocatedDuty.add(cess);
                        dutyLines.add(new VoucherDtos.VoucherLineRequest(
                            0, "TAX", lid, counterSide, ExactMoneyValidator.formatExactScale(cess, scale),
                            null, null, null, null, null, null, null, null,
                            List.of(), List.of(), List.of()
                        ));
                    }
                }
            }

            BigDecimal baseCounterAmt = verifiedAmt.subtract(allocatedDuty);
            vchLines.add(new VoucherDtos.VoucherLineRequest(
                lineNo++, "ACCOUNTING", counterLedgerId, counterSide,
                ExactMoneyValidator.formatExactScale(baseCounterAmt, scale),
                null, null, null, null, null, null, null, null,
                List.of(), List.of(), List.of()
            ));
            for (VoucherDtos.VoucherLineRequest dl : dutyLines) {
                vchLines.add(new VoucherDtos.VoucherLineRequest(
                    lineNo++, dl.lineRole(), dl.ledgerId(), dl.side(), dl.amount(),
                    null, null, null, null, null, null, null, null,
                    List.of(), List.of(), List.of()
                ));
            }

            String voucherAction = "DRAFT".equals(conversionMode) ? "SAVE_DRAFT" : "POST";
            VoucherDtos.UpsertVoucherRequest vchReq = new VoucherDtos.UpsertVoucherRequest(
                null,
                vchTypeName,
                null,
                null,
                vchDate,
                vchDate,
                null,
                "AS_VOUCHER",
                "NORMAL",
                voucherAction,
                doc.invoiceNo(),
                doc.invoiceDate(),
                partyLedgerId,
                counterLedgerId,
                null,
                null,
                doc.supplierGstin(),
                doc.supplierName(),
                null,
                false,
                null,
                null,
                null,
                firstNonBlank(
                    req != null ? req.narration() : null,
                    "Human-verified OCR conversion: " + billRef
                ),
                null,
                null,
                vchLines,
                List.of()
            );

            VoucherDtos.VoucherDetailDto created = voucherService.createImportedVoucher(
                actor, companyId, vchReq, "OCR_STAGED", "CREATE"
            );

            // Bidirectional OCR provenance: mc_journal.ocr_document_id <-> mc_imported_doc_staging.promoted_journal_id
            businessJdbcTemplate.update(
                """
                UPDATE mc_journal
                   SET ocr_document_id = ?
                 WHERE company_id = ? AND id = ?
                """,
                docId,
                companyId,
                created.id()
            );

            businessJdbcTemplate.update(
                """
                UPDATE mc_imported_doc_staging
                   SET review_status = 'APPROVED_CONVERTED',
                       conversion_mode = ?,
                       mapped_party_ledger_id = ?,
                       promoted_journal_id = ?,
                       reviewed_by = ?,
                       reviewed_at = clock_timestamp(),
                       version_no = version_no + 1,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                conversionMode,
                partyLedgerId,
                created.id(),
                actor.principalId(),
                companyId,
                docId
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "OCR_DOCUMENT_APPROVE_CONVERT",
                "OCR_STAGED_DOC",
                docId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "promotedJournalId", created.id().toString(),
                    "conversionMode", conversionMode,
                    "voucherStatus", created.status()
                )
            );

            return new BankingDtos.ApproveConvertOcrResponse(
                docId,
                created.id(),
                created.voucherNumber(),
                "APPROVED_CONVERTED",
                conversionMode,
                created.status(),
                docId
            );
        });
    }

    private BankingDtos.BrsSummaryDto computeBrsSummaryInTx(
        UUID companyId,
        UUID bankLedgerId,
        LocalDate fromDate,
        LocalDate asOfDate,
        boolean includeReconciled,
        boolean includeUnreconciled,
        boolean showRemarks,
        boolean showFavouringName
    ) {
        int scale = loadCompanyScale(companyId);
        List<BankLedgerRow> ledgers = businessJdbcTemplate.query(
            """
            SELECT name, opening_balance, opening_side
              FROM mc_ledger
             WHERE company_id = ? AND id = ?
            """,
            (rs, rowNum) -> new BankLedgerRow(
                rs.getString("name"),
                rs.getBigDecimal("opening_balance"),
                rs.getString("opening_side")
            ),
            companyId,
            bankLedgerId
        );
        if (ledgers.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-BNK-LEDGER-NOT-FOUND",
                "Bank Ledger Not Found",
                "Bank ledger " + bankLedgerId + " does not exist."
            );
        }
        BankLedgerRow bank = ledgers.getFirst();

        BigDecimal openSigned = "DR".equals(bank.openingSide())
            ? bank.openingBalance()
            : bank.openingBalance().negate();

        BigDecimal glDelta = businessJdbcTemplate.queryForObject(
            """
            SELECT COALESCE(SUM(CASE WHEN e.side = 'DR' THEN e.amount ELSE -e.amount END), 0)
              FROM mc_entry e
              JOIN mc_journal j
                ON j.company_id = e.company_id
               AND j.id = e.journal_id
             WHERE j.company_id = ?
               AND e.ledger_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND e.posting_batch_no = j.current_posting_batch_no
               AND e.is_reversal = false
               AND j.effective_date <= ?
            """,
            BigDecimal.class,
            companyId,
            bankLedgerId,
            asOfDate
        );
        BigDecimal booksBalance = openSigned.add(glDelta != null ? glDelta : BigDecimal.ZERO);

        List<BankingDtos.BrsAllocationRowDto> unrec = new ArrayList<>();
        List<BankingDtos.BrsAllocationRowDto> reconciled = new ArrayList<>();
        List<BankingDtos.BrsAllocationRowDto> combined = new ArrayList<>();
        BigDecimal unrefDr = BigDecimal.ZERO;
        BigDecimal unrefCr = BigDecimal.ZERO;

        // Always load all active allocations up to asOfDate so unrefDr/unrefCr balance math is exact
        List<RawBrsAlloc> allocRows = businessJdbcTemplate.query(
            """
            SELECT ba.id, ba.journal_id, COALESCE(j.voucher_number, '1') AS vch_no,
                   vt.name AS vch_type, j.effective_date, ba.transaction_type,
                   ba.instrument_no, ba.instrument_date,
                   COALESCE(NULLIF(ba.favouring_name, ''), NULLIF(j.narration, ''), vt.name) AS party_narr,
                   ba.favouring_name, ba.bank_name, j.narration AS vch_narration,
                   ba.transfer_mode_ref, trim(ba.side) AS side, ba.amount,
                   ba.bankers_date, ba.reconciliation_status
              FROM mc_bank_allocation ba
              JOIN mc_journal j
                ON j.company_id = ba.company_id
               AND j.id = ba.journal_id
              JOIN mc_voucher_type vt
                ON vt.company_id = j.company_id
               AND vt.id = j.voucher_type_id
             WHERE ba.company_id = ?
               AND ba.bank_ledger_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND j.effective_date <= ?
             ORDER BY j.effective_date ASC, ba.created_at ASC
            """,
            (rs, rowNum) -> new RawBrsAlloc(
                rs.getObject("id", UUID.class),
                rs.getObject("journal_id", UUID.class),
                rs.getString("vch_no"),
                rs.getString("vch_type"),
                rs.getObject("effective_date", LocalDate.class),
                rs.getString("transaction_type"),
                rs.getString("instrument_no"),
                rs.getObject("instrument_date", LocalDate.class),
                rs.getString("party_narr"),
                rs.getString("favouring_name"),
                rs.getString("bank_name"),
                rs.getString("vch_narration"),
                rs.getString("transfer_mode_ref"),
                rs.getString("side"),
                rs.getBigDecimal("amount"),
                rs.getObject("bankers_date", LocalDate.class),
                rs.getString("reconciliation_status")
            ),
            companyId,
            bankLedgerId,
            asOfDate
        );

        for (RawBrsAlloc r : allocRows) {
            boolean isUnreconciledAsOf = r.bankersDate() == null || r.bankersDate().isAfter(asOfDate);
            boolean dr = "DR".equals(r.side());
            if (isUnreconciledAsOf) {
                if (dr) {
                    unrefDr = unrefDr.add(r.amount());
                } else {
                    unrefCr = unrefCr.add(r.amount());
                }
            }
            if (fromDate != null && r.vchDate() != null && r.vchDate().isBefore(fromDate)) {
                continue;
            }
            BankingDtos.BrsAllocationRowDto rowDto = new BankingDtos.BrsAllocationRowDto(
                r.id(),
                r.id(),
                r.journalId(),
                r.vchNo(),
                r.vchType(),
                r.vchDate(),
                r.txnType(),
                r.instrumentNo(),
                r.instrumentDate(),
                r.partyNarr(),
                r.side(),
                ExactMoneyValidator.formatExactScale(r.amount(), scale),
                ExactMoneyValidator.formatExactScale(dr ? r.amount() : BigDecimal.ZERO, scale),
                ExactMoneyValidator.formatExactScale(dr ? BigDecimal.ZERO : r.amount(), scale),
                r.bankersDate(),
                r.reconStatus(),
                showFavouringName ? r.favouringName() : null,
                showFavouringName ? r.bankName() : null,
                showRemarks ? r.vchNarration() : null,
                r.transferModeRef(),
                !isUnreconciledAsOf
            );
            if (isUnreconciledAsOf) {
                if (includeUnreconciled) {
                    unrec.add(rowDto);
                    combined.add(rowDto);
                }
            } else if (includeReconciled) {
                reconciled.add(rowDto);
                combined.add(rowDto);
            }
        }

        BigDecimal computedBankBal = booksBalance.subtract(unrefDr).add(unrefCr);

        List<BigDecimal> latestClosings = businessJdbcTemplate.query(
            """
            SELECT closing_balance
              FROM mc_bank_statement_import
             WHERE company_id = ? AND bank_ledger_id = ?
             ORDER BY statement_to_date DESC, imported_at DESC
             LIMIT 1
            """,
            (rs, r) -> rs.getBigDecimal("closing_balance"),
            companyId,
            bankLedgerId
        );
        BigDecimal stmtClosing = latestClosings.isEmpty() ? computedBankBal : latestClosings.getFirst();
        BigDecimal diffAmt = computedBankBal.subtract(stmtClosing).abs();

        List<BankingDtos.BrsStatementLineDto> unmatchedLines = businessJdbcTemplate.query(
            """
            SELECT id, line_no, txn_date, value_date, description, instrument_no, utr_reference,
                   withdrawal_amount, deposit_amount, running_balance, match_status,
                   created_journal_id, ignored_reason
              FROM mc_bank_statement_line
             WHERE company_id = ?
               AND bank_ledger_id = ?
               AND match_status = 'UNMATCHED'
             ORDER BY txn_date ASC, line_no ASC
            """,
            (rs, rowNum) -> {
                BigDecimal w = rs.getBigDecimal("withdrawal_amount");
                BigDecimal d = rs.getBigDecimal("deposit_amount");
                BigDecimal rb = rs.getBigDecimal("running_balance");
                String ws = ExactMoneyValidator.formatExactScale(w, scale);
                String ds = ExactMoneyValidator.formatExactScale(d, scale);
                return new BankingDtos.BrsStatementLineDto(
                    rs.getObject("id", UUID.class),
                    rs.getInt("line_no"),
                    rs.getObject("txn_date", LocalDate.class),
                    rs.getObject("value_date", LocalDate.class),
                    rs.getString("description"),
                    rs.getString("instrument_no"),
                    rs.getString("utr_reference"),
                    ws,
                    ds,
                    ws,
                    ds,
                    rb != null ? ExactMoneyValidator.formatExactScale(rb, scale) : null,
                    rs.getString("match_status"),
                    rs.getObject("created_journal_id", UUID.class),
                    rs.getString("ignored_reason")
                );
            },
            companyId,
            bankLedgerId
        );

        List<BankingDtos.BrsMatchRowDto> matches = businessJdbcTemplate.query(
            """
            SELECT m.id, m.bank_allocation_id, m.statement_line_id,
                   COALESCE(j.voucher_number, '1') AS vch_no, ba.instrument_no,
                   m.matched_amount, m.bankers_date, m.match_method,
                   m.match_state, m.confidence_score, m.rejected_reason
              FROM mc_brs_match m
              JOIN mc_bank_allocation ba
                ON ba.company_id = m.company_id
               AND ba.id = m.bank_allocation_id
              JOIN mc_journal j
                ON j.company_id = ba.company_id
               AND j.id = ba.journal_id
             WHERE m.company_id = ?
               AND ba.bank_ledger_id = ?
               AND m.match_state IN ('CONFIRMED', 'SUGGESTED')
             ORDER BY m.reconciled_at DESC
            """,
            (rs, rowNum) -> new BankingDtos.BrsMatchRowDto(
                rs.getObject("id", UUID.class),
                rs.getObject("bank_allocation_id", UUID.class),
                rs.getObject("statement_line_id", UUID.class),
                rs.getString("vch_no"),
                rs.getString("instrument_no"),
                ExactMoneyValidator.formatExactScale(rs.getBigDecimal("matched_amount"), scale),
                rs.getObject("bankers_date", LocalDate.class),
                rs.getString("match_method"),
                rs.getString("match_method"),
                rs.getString("match_state"),
                ExactMoneyValidator.formatExactScale(rs.getBigDecimal("confidence_score"), 2),
                rs.getString("rejected_reason")
            ),
            companyId,
            bankLedgerId
        );

        return new BankingDtos.BrsSummaryDto(
            bankLedgerId,
            bank.name(),
            asOfDate,
            ExactMoneyValidator.formatExactScale(booksBalance, scale),
            ExactMoneyValidator.formatExactScale(unrefDr, scale),
            ExactMoneyValidator.formatExactScale(unrefCr, scale),
            ExactMoneyValidator.formatExactScale(computedBankBal, scale),
            ExactMoneyValidator.formatExactScale(stmtClosing, scale),
            unrec,
            unmatchedLines,
            matches,
            fromDate,
            asOfDate,
            ExactMoneyValidator.formatExactScale(diffAmt, scale),
            includeReconciled,
            showRemarks,
            showFavouringName,
            reconciled,
            combined
        );
    }

    private void ensureBankAllocationsForPostedLines(UUID companyId, UUID bankLedgerId) {
        businessJdbcTemplate.update(
            """
            INSERT INTO mc_bank_allocation (
                id, company_id, journal_id, journal_line_id, bank_ledger_id,
                transaction_type, instrument_no, instrument_date,
                favouring_name, side, amount, reconciliation_status
            )
            SELECT gen_random_uuid(), jl.company_id, jl.journal_id, jl.id, jl.ledger_id,
                   'OTHERS', j.supplier_invoice_no, j.effective_date,
                   LEFT(COALESCE(j.narration, ''), 200), jl.side, jl.amount, 'UNRECONCILED'
              FROM mc_journal_line jl
              JOIN mc_journal j
                ON j.company_id = jl.company_id
               AND j.id = jl.journal_id
             WHERE jl.company_id = ?
               AND jl.ledger_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND jl.amount > 0
               AND NOT EXISTS (
                   SELECT 1 FROM mc_bank_allocation ba
                    WHERE ba.company_id = jl.company_id
                      AND ba.journal_line_id = jl.id
               )
            """,
            companyId,
            bankLedgerId
        );
    }

    private List<CandidateAlloc> loadUnreconciledAllocations(UUID companyId, UUID bankLedgerId) {
        return businessJdbcTemplate.query(
            """
            SELECT ba.id, j.effective_date, ba.instrument_no, ba.instrument_date,
                   ba.transfer_mode_ref, ba.favouring_name, trim(ba.side) AS side, ba.amount
              FROM mc_bank_allocation ba
              JOIN mc_journal j
                ON j.company_id = ba.company_id
               AND j.id = ba.journal_id
             WHERE ba.company_id = ?
               AND ba.bank_ledger_id = ?
               AND j.status = 'POSTED'
               AND j.posting_nature = 'NORMAL'
               AND j.is_post_dated = false
               AND ba.reconciliation_status = 'UNRECONCILED'
               AND ba.bankers_date IS NULL
             ORDER BY j.effective_date ASC, ba.created_at ASC
               FOR UPDATE OF ba
            """,
            (rs, rowNum) -> new CandidateAlloc(
                rs.getObject("id", UUID.class),
                rs.getObject("effective_date", LocalDate.class),
                rs.getString("instrument_no"),
                rs.getObject("instrument_date", LocalDate.class),
                rs.getString("transfer_mode_ref"),
                rs.getString("favouring_name"),
                rs.getString("side"),
                rs.getBigDecimal("amount")
            ),
            companyId,
            bankLedgerId
        );
    }

    private Set<String> loadRejectedMatchPairKeys(UUID companyId, UUID bankLedgerId) {
        List<String> keys = businessJdbcTemplate.query(
            """
            SELECT m.statement_line_id, m.bank_allocation_id
              FROM mc_brs_match m
              JOIN mc_bank_allocation ba
                ON ba.company_id = m.company_id
               AND ba.id = m.bank_allocation_id
             WHERE m.company_id = ?
               AND ba.bank_ledger_id = ?
               AND m.match_state = 'REJECTED'
            """,
            (rs, r) -> pairKey(
                rs.getObject("statement_line_id", UUID.class),
                rs.getObject("bank_allocation_id", UUID.class)
            ),
            companyId,
            bankLedgerId
        );
        return new HashSet<>(keys);
    }

    private LockedBrsMatchRow lockBrsMatch(UUID companyId, UUID matchId) {
        List<LockedBrsMatchRow> rows = businessJdbcTemplate.query(
            """
            SELECT m.id, m.statement_line_id, m.bank_allocation_id, m.match_state, m.bankers_date,
                   ba.bank_ledger_id, ba.bankers_date AS alloc_bankers_date, ba.reconciliation_status,
                   sl.statement_import_id, sl.match_status AS stmt_match_status
              FROM mc_brs_match m
              JOIN mc_bank_allocation ba
                ON ba.company_id = m.company_id
               AND ba.id = m.bank_allocation_id
              JOIN mc_bank_statement_line sl
                ON sl.company_id = m.company_id
               AND sl.id = m.statement_line_id
             WHERE m.company_id = ? AND m.id = ?
               FOR UPDATE OF m, ba, sl
            """,
            (rs, r) -> new LockedBrsMatchRow(
                rs.getObject("id", UUID.class),
                rs.getObject("statement_line_id", UUID.class),
                rs.getObject("bank_allocation_id", UUID.class),
                rs.getString("match_state"),
                rs.getObject("bankers_date", LocalDate.class),
                rs.getObject("bank_ledger_id", UUID.class),
                rs.getObject("alloc_bankers_date", LocalDate.class),
                rs.getString("reconciliation_status"),
                rs.getObject("statement_import_id", UUID.class),
                rs.getString("stmt_match_status")
            ),
            companyId,
            matchId
        );
        if (rows.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-BNK-MATCH-NOT-FOUND",
                "BRS Match Not Found",
                "BRS match " + matchId + " does not exist."
            );
        }
        return rows.getFirst();
    }

    private List<CandidateStmtLine> loadUnmatchedStatementLines(
        UUID companyId,
        UUID bankLedgerId,
        UUID statementImportId
    ) {
        return businessJdbcTemplate.query(
            """
            SELECT id, statement_import_id, txn_date, value_date, instrument_no,
                   utr_reference, description, withdrawal_amount, deposit_amount
              FROM mc_bank_statement_line
             WHERE company_id = ?
               AND bank_ledger_id = ?
               AND match_status = 'UNMATCHED'
               AND (?::uuid IS NULL OR statement_import_id = ?::uuid)
             ORDER BY txn_date ASC, line_no ASC
               FOR UPDATE
            """,
            (rs, rowNum) -> new CandidateStmtLine(
                rs.getObject("id", UUID.class),
                rs.getObject("statement_import_id", UUID.class),
                rs.getObject("txn_date", LocalDate.class),
                rs.getObject("value_date", LocalDate.class),
                rs.getString("instrument_no"),
                rs.getString("utr_reference"),
                rs.getString("description"),
                rs.getBigDecimal("withdrawal_amount"),
                rs.getBigDecimal("deposit_amount")
            ),
            companyId,
            bankLedgerId,
            statementImportId,
            statementImportId
        );
    }

    private void persistMatch(
        UUID companyId,
        UUID actorId,
        CandidateAlloc alloc,
        CandidateStmtLine sLine,
        String method,
        String matchState,
        BigDecimal confidence
    ) {
        LocalDate bankersDate = sLine.valueDate() != null ? sLine.valueDate() : sLine.txnDate();
        businessJdbcTemplate.update(
            """
            INSERT INTO mc_brs_match (
                id, company_id, statement_line_id, bank_allocation_id,
                match_method, match_state, confidence_score, matched_amount,
                bankers_date, reconciled_by, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, clock_timestamp())
            ON CONFLICT (company_id, statement_line_id, bank_allocation_id) DO UPDATE
               SET match_method = EXCLUDED.match_method,
                   match_state = EXCLUDED.match_state,
                   confidence_score = EXCLUDED.confidence_score,
                   matched_amount = EXCLUDED.matched_amount,
                   bankers_date = EXCLUDED.bankers_date,
                   reconciled_by = EXCLUDED.reconciled_by,
                   rejected_reason = NULL,
                   updated_at = clock_timestamp()
            """,
            UUID.randomUUID(),
            companyId,
            sLine.id(),
            alloc.id(),
            method,
            matchState,
            confidence,
            alloc.amount(),
            bankersDate,
            actorId
        );
        if ("CONFIRMED".equals(matchState)) {
            businessJdbcTemplate.update(
                """
                UPDATE mc_bank_allocation
                   SET bankers_date = ?,
                       reconciliation_status = 'AUTO_MATCHED',
                       version_no = version_no + 1,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                bankersDate,
                companyId,
                alloc.id()
            );
            businessJdbcTemplate.update(
                """
                UPDATE mc_bank_statement_line
                   SET match_status = 'RECONCILED'
                 WHERE company_id = ? AND id = ?
                """,
                companyId,
                sLine.id()
            );
        } else {
            businessJdbcTemplate.update(
                """
                UPDATE mc_bank_statement_line
                   SET match_status = 'SUGGESTED'
                 WHERE company_id = ? AND id = ?
                """,
                companyId,
                sLine.id()
            );
        }
    }

    private void refreshImportMatchedCount(UUID companyId, UUID importId) {
        businessJdbcTemplate.update(
            """
            UPDATE mc_bank_statement_import
               SET matched_lines = (
                   SELECT COUNT(*) FROM mc_bank_statement_line
                    WHERE company_id = ?
                      AND statement_import_id = ?
                      AND match_status IN ('RECONCILED', 'VOUCHER_CREATED')
               )
             WHERE company_id = ? AND id = ?
            """,
            companyId, importId, companyId, importId
        );
    }

    private static boolean sameDirectionAndAmount(CandidateAlloc alloc, CandidateStmtLine sLine) {
        if ("DR".equals(alloc.side())) {
            return sLine.depositAmount().compareTo(alloc.amount()) == 0;
        }
        return sLine.withdrawalAmount().compareTo(alloc.amount()) == 0;
    }

    private static boolean referencesMatch(CandidateAlloc alloc, CandidateStmtLine sLine) {
        String aRef = normalizeRefToken(firstNonBlank(alloc.instrumentNo(), alloc.transferModeRef()));
        if (aRef.isEmpty()) {
            return false;
        }
        String sInst = normalizeRefToken(sLine.instrumentNo());
        String sUtr = normalizeRefToken(sLine.utrReference());
        String sDesc = normalizeRefToken(sLine.description());
        return (!sInst.isEmpty() && (sInst.equals(aRef) || sInst.contains(aRef) || aRef.contains(sInst)))
            || (!sUtr.isEmpty() && (sUtr.equals(aRef) || sUtr.contains(aRef)))
            || (!sDesc.isEmpty() && sDesc.contains(aRef));
    }

    private static boolean partyTokenMatches(String favouringName, String stmtDesc) {
        if (favouringName == null || favouringName.isBlank() || stmtDesc == null || stmtDesc.isBlank()) {
            return false;
        }
        String lowerDesc = stmtDesc.toLowerCase(Locale.ROOT);
        for (String tok : favouringName.trim().split("\\s+")) {
            String clean = tok.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
            if (clean.length() >= 4 && lowerDesc.contains(clean)) {
                return true;
            }
        }
        return false;
    }

    private static String pairKey(UUID stmtLineId, UUID allocId) {
        return stmtLineId + "|" + allocId;
    }

    private static String normalizeRefToken(String s) {
        if (s == null) {
            return "";
        }
        String stripped = s.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        return stripped.replaceFirst("^0+(?!$)", "");
    }

    private byte[] resolveCanonicalStatementBytes(
        String format,
        String rawText,
        String base64Payload,
        String fileName,
        BankingDtos.ImportBankStatementRequest req
    ) {
        if (!base64Payload.isEmpty()) {
            return decodeBase64Strict(base64Payload, "base64Content");
        }
        if ("EXCEL".equals(format) && rawText != null && !rawText.isBlank()) {
            byte[] maybeDecoded = tryDecodeBase64(rawText.trim());
            if (maybeDecoded != null && BankStatementExcelParser.isExcelWorkbookBytes(maybeDecoded)) {
                return maybeDecoded;
            }
        }
        if (rawText != null && !rawText.isEmpty()) {
            return rawText.getBytes(StandardCharsets.UTF_8);
        }
        if (req.lines() != null && !req.lines().isEmpty()) {
            return (fileName + "|" + format + "|" + serializeJson(req.lines())).getBytes(StandardCharsets.UTF_8);
        }
        return (fileName + "|" + format).getBytes(StandardCharsets.UTF_8);
    }

    private ParsedStatement parseStatement(
        String format,
        String rawText,
        String base64Payload,
        BankingDtos.ImportBankStatementRequest req
    ) {
        if (req.lines() != null && !req.lines().isEmpty()) {
            return parseStructuredLines(req);
        }
        if ("EXCEL".equals(format)) {
            byte[] excelBytes = !base64Payload.isEmpty()
                ? decodeBase64Strict(base64Payload, "base64Content")
                : (rawText != null && !rawText.isBlank() ? tryDecodeBase64(rawText.trim()) : null);
            if (excelBytes != null && BankStatementExcelParser.isExcelWorkbookBytes(excelBytes)) {
                List<BankStatementExcelParser.ParsedExcelRow> excelRows =
                    BankStatementExcelParser.parseWorkbook(excelBytes);
                List<ParsedStmtLine> converted = new ArrayList<>(excelRows.size());
                for (BankStatementExcelParser.ParsedExcelRow er : excelRows) {
                    converted.add(new ParsedStmtLine(
                        er.txnDate(), er.valueDate(), er.instrumentNo(), er.utrReference(),
                        er.description(), er.withdrawalAmount(), er.depositAmount(), er.runningBalance()
                    ));
                }
                return finalizeParsedStatement(converted, req, null, null);
            }
            if (!base64Payload.isEmpty()) {
                // Caller explicitly sent binary Excel payload that is NOT a valid .xlsx/.xls archive
                BankStatementExcelParser.parseWorkbook(excelBytes);
            }
            if (rawText == null || rawText.isBlank()) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-BNK-STATEMENT-CONTENT-REQUIRED",
                    "Bank Statement Content Required",
                    "Provide 'base64Content' (.xlsx/.xls), 'rawContent'/'content', or structured 'lines'."
                );
            }
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-BNK-STATEMENT-INVALID",
                "Malformed Excel Bank Statement",
                "EXCEL format requires valid base64-encoded .xlsx or .xls workbook bytes."
            );
        }
        String effectiveText = rawText;
        if ((effectiveText == null || effectiveText.isBlank()) && !base64Payload.isEmpty()) {
            effectiveText = new String(decodeBase64Strict(base64Payload, "base64Content"), StandardCharsets.UTF_8);
        }
        if (effectiveText == null || effectiveText.isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-STATEMENT-CONTENT-REQUIRED",
                "Bank Statement Content Required",
                "Provide either 'rawContent'/'content', 'base64Content', or structured 'lines'."
            );
        }
        return switch (format) {
            case "MT940" -> parseMt940(effectiveText, req);
            case "CAMT_053" -> parseCamt053(effectiveText, req);
            default -> parseCsv(effectiveText, req);
        };
    }

    private static int computeRunningBalanceMismatchCount(ParsedStatement parsed) {
        if (parsed == null || parsed.lines().isEmpty()) {
            return 0;
        }
        int mismatches = 0;
        BigDecimal running = null;
        for (ParsedStmtLine line : parsed.lines()) {
            BigDecimal delta = line.depositAmount().subtract(line.withdrawalAmount());
            if (running == null) {
                if (parsed.openingBalance() != null && parsed.openingBalance().signum() != 0) {
                    running = parsed.openingBalance().add(delta);
                } else if (line.runningBalance() != null) {
                    running = line.runningBalance();
                    continue;
                } else {
                    running = delta;
                    continue;
                }
            } else {
                running = running.add(delta);
            }
            if (line.runningBalance() != null && running.compareTo(line.runningBalance()) != 0) {
                mismatches++;
                running = line.runningBalance();
            }
        }
        return mismatches;
    }

    private ParsedStatement parseStructuredLines(BankingDtos.ImportBankStatementRequest req) {
        List<ParsedStmtLine> list = new ArrayList<>();
        for (BankingDtos.StructuredStatementLineInput in : req.lines()) {
            BigDecimal w = parseOptionalDec(in.withdrawalAmount());
            BigDecimal d = parseOptionalDec(in.depositAmount());
            if (w.signum() <= 0 && d.signum() <= 0) {
                continue;
            }
            LocalDate dt = in.txnDate() != null ? in.txnDate() : LocalDate.now();
            BigDecimal rb = in.runningBalance() != null && !in.runningBalance().isBlank()
                ? parseSignedDec(in.runningBalance())
                : null;
            list.add(new ParsedStmtLine(
                dt, in.valueDate(), in.instrumentNo(), in.utrReference(), in.description(), w, d, rb
            ));
        }
        return finalizeParsedStatement(list, req, null, null);
    }

    private ParsedStatement parseCsv(String csv, BankingDtos.ImportBankStatementRequest req) {
        String[] rows = csv.split("\\r?\\n");
        List<ParsedStmtLine> lines = new ArrayList<>();
        int dateIdx = 0;
        int descIdx = 1;
        int instIdx = 2;
        int utrIdx = -1;
        int debitIdx = 3;
        int creditIdx = 4;
        int balIdx = 5;
        boolean headerChecked = false;

        for (String rawRow : rows) {
            String trimmed = rawRow.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            List<String> cols = splitCsvLine(trimmed);
            if (!headerChecked) {
                headerChecked = true;
                String joinedLower = trimmed.toLowerCase(Locale.ROOT);
                if (joinedLower.contains("date") && (joinedLower.contains("debit")
                    || joinedLower.contains("withdrawal") || joinedLower.contains("deposit")
                    || joinedLower.contains("credit") || joinedLower.contains("amount"))) {
                    instIdx = -1;
                    for (int i = 0; i < cols.size(); i++) {
                        String h = cols.get(i).trim().toLowerCase(Locale.ROOT);
                        if (h.equals("date") || (h.contains("date") && !h.contains("value") && dateIdx == 0)) {
                            dateIdx = i;
                        } else if (h.contains("desc") || h.contains("narr") || h.contains("particular")) {
                            descIdx = i;
                        } else if (h.contains("utr")) {
                            utrIdx = i;
                        } else if (h.contains("ref") || h.contains("chq") || h.contains("cheque")
                            || h.contains("inst")) {
                            instIdx = i;
                        } else if (h.contains("withdraw") || h.contains("debit") || h.equals("dr")) {
                            debitIdx = i;
                        } else if (h.contains("deposit") || h.contains("credit") || h.equals("cr")) {
                            creditIdx = i;
                        } else if (h.contains("bal")) {
                            balIdx = i;
                        }
                    }
                    continue;
                }
            }
            if (cols.size() < 3) {
                continue;
            }
            LocalDate txnDate = tryParseFlexDate(colAt(cols, dateIdx));
            if (txnDate == null) {
                continue;
            }
            String desc = colAt(cols, descIdx);
            String instVal = instIdx >= 0 ? colAt(cols, instIdx) : "";
            String utrVal = utrIdx >= 0 ? colAt(cols, utrIdx) : "";
            String instOut = firstNonBlank(instVal, utrVal);
            String utrOut = firstNonBlank(utrVal, instVal);
            BigDecimal debit = parseOptionalDec(colAt(cols, debitIdx));
            BigDecimal credit = parseOptionalDec(colAt(cols, creditIdx));
            if (debit.signum() <= 0 && credit.signum() <= 0) {
                continue;
            }
            String balRaw = colAt(cols, balIdx);
            BigDecimal runBal = !balRaw.isEmpty() ? parseSignedDec(balRaw) : null;
            lines.add(new ParsedStmtLine(txnDate, txnDate, instOut, utrOut, desc, debit, credit, runBal));
        }
        return finalizeParsedStatement(lines, req, null, null);
    }

    private ParsedStatement parseMt940(String mt940, BankingDtos.ImportBankStatementRequest req) {
        String[] rawLines = mt940.split("\\r?\\n");
        List<ParsedStmtLine> parsed = new ArrayList<>();
        BigDecimal openBal = null;
        BigDecimal closeBal = null;

        for (String raw : rawLines) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith(":60F:") || line.startsWith(":60M:")
                || line.startsWith(":62F:") || line.startsWith(":62M:")) {
                Matcher bm = MT940_BAL.matcher(line);
                if (bm.matches()) {
                    BigDecimal amt = new BigDecimal(bm.group(4).replace(',', '.'));
                    if ("D".equals(bm.group(1))) {
                        amt = amt.negate();
                    }
                    if (line.startsWith(":60")) {
                        openBal = amt;
                    } else {
                        closeBal = amt;
                    }
                }
            } else if (line.startsWith(":61:")) {
                Matcher m = MT940_TAG61.matcher(line);
                if (m.matches()) {
                    LocalDate dt = parseYyMmDd(m.group(1));
                    String dc = m.group(2);
                    BigDecimal amt = new BigDecimal(m.group(3).replace(',', '.'));
                    String tail = m.group(5) != null ? m.group(5).trim() : "";
                    String custRef = tail;
                    String bankRef = null;
                    int slashIdx = tail.indexOf("//");
                    if (slashIdx >= 0) {
                        custRef = tail.substring(0, slashIdx).trim();
                        bankRef = tail.substring(slashIdx + 2).trim();
                    }
                    if ("NONREF".equalsIgnoreCase(custRef)) {
                        custRef = null;
                    }
                    boolean credit = "C".equals(dc) || "RD".equals(dc);
                    parsed.add(new ParsedStmtLine(
                        dt,
                        dt,
                        custRef,
                        bankRef != null ? bankRef : custRef,
                        custRef != null ? custRef : "MT940 Entry",
                        credit ? BigDecimal.ZERO : amt,
                        credit ? amt : BigDecimal.ZERO,
                        null
                    ));
                }
            } else if (line.startsWith(":86:") && !parsed.isEmpty()) {
                ParsedStmtLine prev = parsed.removeLast();
                String info = line.substring(4).trim();
                parsed.add(new ParsedStmtLine(
                    prev.txnDate(),
                    prev.valueDate(),
                    prev.instrumentNo(),
                    prev.utrReference(),
                    info,
                    prev.withdrawalAmount(),
                    prev.depositAmount(),
                    prev.runningBalance()
                ));
            }
        }
        return finalizeParsedStatement(parsed, req, openBal, closeBal);
    }

    private ParsedStatement parseCamt053(String xmlText, BankingDtos.ImportBankStatementRequest req) {
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
            dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            dbf.setNamespaceAware(false);
            DocumentBuilder builder = dbf.newDocumentBuilder();
            Document doc = builder.parse(new ByteArrayInputStream(xmlText.getBytes(StandardCharsets.UTF_8)));

            NodeList entries = doc.getElementsByTagName("Ntry");
            List<ParsedStmtLine> list = new ArrayList<>();
            for (int i = 0; i < entries.getLength(); i++) {
                Element ntry = (Element) entries.item(i);
                BigDecimal amt = parseOptionalDec(firstChildText(ntry, "Amt"));
                if (amt.signum() <= 0) {
                    continue;
                }
                String ind = firstChildText(ntry, "CdtDbtInd").toUpperCase(Locale.ROOT);
                boolean credit = !"DBIT".equals(ind);
                String dtStr = firstNonBlank(
                    firstChildText(ntry, "Dt"),
                    firstChildText(ntry, "DtTm")
                );
                if (dtStr.length() >= 10) {
                    dtStr = dtStr.substring(0, 10);
                }
                LocalDate dt = tryParseFlexDate(dtStr);
                if (dt == null) {
                    dt = LocalDate.now();
                }
                String ref = firstNonBlank(
                    firstChildText(ntry, "ChqNb"),
                    firstChildText(ntry, "EndToEndId"),
                    firstChildText(ntry, "InstrId"),
                    firstChildText(ntry, "AcctSvcrRef")
                );
                String desc = firstNonBlank(
                    firstChildText(ntry, "AddtlNtryInf"),
                    firstChildText(ntry, "Ustrd"),
                    ref
                );
                list.add(new ParsedStmtLine(
                    dt, dt, ref, ref, desc, credit ? BigDecimal.ZERO : amt, credit ? amt : BigDecimal.ZERO, null
                ));
            }
            return finalizeParsedStatement(list, req, null, null);
        } catch (MoneyCraftException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-BNK-CAMT053-INVALID",
                "Malformed CAMT.053 XML",
                "Failed to parse ISO 20022 CAMT.053 bank statement XML."
            );
        }
    }

    private ParsedStatement finalizeParsedStatement(
        List<ParsedStmtLine> lines,
        BankingDtos.ImportBankStatementRequest req,
        BigDecimal parsedOpen,
        BigDecimal parsedClose
    ) {
        LocalDate minDate = lines.stream()
            .map(ParsedStmtLine::txnDate)
            .min(Comparator.naturalOrder())
            .orElse(LocalDate.now());
        LocalDate maxDate = lines.stream()
            .map(ParsedStmtLine::txnDate)
            .max(Comparator.naturalOrder())
            .orElse(minDate);

        LocalDate fromDate = req.statementFromDate() != null ? req.statementFromDate() : minDate;
        LocalDate toDate = req.statementToDate() != null ? req.statementToDate() : maxDate;
        if (toDate.isBefore(fromDate)) {
            toDate = fromDate;
        }

        BigDecimal openBal = req.openingBalance() != null && !req.openingBalance().isBlank()
            ? parseSignedDec(req.openingBalance())
            : (parsedOpen != null ? parsedOpen : BigDecimal.ZERO);

        BigDecimal closeBal;
        if (req.closingBalance() != null && !req.closingBalance().isBlank()) {
            closeBal = parseSignedDec(req.closingBalance());
        } else if (parsedClose != null) {
            closeBal = parsedClose;
        } else if (!lines.isEmpty() && lines.getLast().runningBalance() != null) {
            closeBal = lines.getLast().runningBalance();
        } else {
            BigDecimal net = BigDecimal.ZERO;
            for (ParsedStmtLine l : lines) {
                net = net.add(l.depositAmount()).subtract(l.withdrawalAmount());
            }
            closeBal = openBal.add(net);
        }

        return new ParsedStatement(fromDate, toDate, openBal, closeBal, lines);
    }

    private UUID resolveOrCreatePartyLedger(
        UUID companyId,
        UUID reqPartyId,
        UUID mappedPartyId,
        String supplierName,
        String supplierGstin,
        boolean salesSide
    ) {
        if (reqPartyId != null) {
            return reqPartyId;
        }
        if (mappedPartyId != null) {
            return mappedPartyId;
        }
        if (supplierGstin != null && !supplierGstin.isBlank()) {
            List<UUID> byGstin = businessJdbcTemplate.query(
                "SELECT id FROM mc_ledger WHERE company_id = ? AND upper(gstin) = ? LIMIT 1",
                (rs, r) -> rs.getObject("id", UUID.class),
                companyId,
                supplierGstin.trim().toUpperCase(Locale.ROOT)
            );
            if (!byGstin.isEmpty()) {
                return byGstin.getFirst();
            }
        }
        String partyName = firstNonBlank(supplierName, salesSide ? "OCR Customer A/c" : "OCR Supplier A/c");
        List<UUID> byName = businessJdbcTemplate.query(
            "SELECT id FROM mc_ledger WHERE company_id = ? AND lower(name) = lower(?) LIMIT 1",
            (rs, r) -> rs.getObject("id", UUID.class),
            companyId,
            partyName
        );
        if (!byName.isEmpty()) {
            return byName.getFirst();
        }

        String grpName = salesSide ? "Sundry Debtors" : "Sundry Creditors";
        UUID groupId = businessJdbcTemplate.queryForObject(
            "SELECT id FROM mc_account_group WHERE company_id = ? AND lower(name) = lower(?)",
            UUID.class,
            companyId,
            grpName
        );
        CompanyMasterSequenceHelper.AllocatedMasterSeq seq = sequenceHelper.allocateForCreate(companyId, false);
        UUID newLedgerId = UUID.randomUUID();
        businessJdbcTemplate.update(
            """
            INSERT INTO mc_ledger (
                id, company_id, group_id, name, maintain_balances_bill_by_bill,
                gstin, opening_balance, opening_side,
                master_seq_id, alter_id, active, version_no
            ) VALUES (?, ?, ?, ?, true, ?, 0, ?, ?, ?, true, 1)
            """,
            newLedgerId,
            companyId,
            groupId,
            partyName,
            trimMax(supplierGstin, 15),
            salesSide ? "DR" : "CR",
            seq.masterSeqId(),
            seq.alterId()
        );
        return newLedgerId;
    }

    private UUID resolveOrCreateCounterLedger(UUID companyId, UUID explicitId, String targetCategory) {
        if (explicitId != null) {
            return explicitId;
        }
        String targetGroup = switch (targetCategory) {
            case "SALES", "CREDIT_NOTE" -> "Sales Accounts";
            case "EXPENSE_PAYMENT" -> "Indirect Expenses";
            default -> "Purchase Accounts";
        };
        List<UUID> existing = businessJdbcTemplate.query(
            """
            SELECT l.id
              FROM mc_ledger l
              JOIN mc_account_group g
                ON g.company_id = l.company_id
               AND g.id = l.group_id
             WHERE l.company_id = ?
               AND lower(g.name) = lower(?)
               AND l.active = true
             ORDER BY l.created_at ASC
             LIMIT 1
            """,
            (rs, r) -> rs.getObject("id", UUID.class),
            companyId,
            targetGroup
        );
        if (!existing.isEmpty()) {
            return existing.getFirst();
        }
        UUID groupId = businessJdbcTemplate.queryForObject(
            "SELECT id FROM mc_account_group WHERE company_id = ? AND lower(name) = lower(?)",
            UUID.class,
            companyId,
            targetGroup
        );
        String defaultName = "Sales Accounts".equals(targetGroup)
            ? "OCR Sales A/c"
            : ("Indirect Expenses".equals(targetGroup) ? "OCR Expense A/c" : "OCR Purchases A/c");
        CompanyMasterSequenceHelper.AllocatedMasterSeq seq = sequenceHelper.allocateForCreate(companyId, false);
        UUID newId = UUID.randomUUID();
        businessJdbcTemplate.update(
            """
            INSERT INTO mc_ledger (
                id, company_id, group_id, name, opening_balance, opening_side,
                master_seq_id, alter_id, active, version_no
            ) VALUES (?, ?, ?, ?, 0, 'DR', ?, ?, true, 1)
            """,
            newId, companyId, groupId, defaultName, seq.masterSeqId(), seq.alterId()
        );
        return newId;
    }

    private List<StagedDocRow> loadStagedDocForUpdate(UUID companyId, UUID docId) {
        return businessJdbcTemplate.query(
            """
            SELECT id, review_status, target_voucher_category, extracted_supplier_name,
                   extracted_supplier_gstin, extracted_invoice_no, extracted_invoice_date,
                   extracted_total_amount, extracted_tax_amount,
                   extracted_cgst_amount, extracted_sgst_amount, extracted_igst_amount, extracted_cess_amount,
                   extracted_line_items_json::text AS line_items_json,
                   mapped_party_ledger_id, promoted_journal_id,
                   duplicate_of_journal_id, duplicate_of_doc_id,
                   conversion_mode, version_no
              FROM mc_imported_doc_staging
             WHERE company_id = ? AND id = ?
               FOR UPDATE
            """,
            (rs, rowNum) -> new StagedDocRow(
                rs.getObject("id", UUID.class),
                rs.getString("review_status"),
                rs.getString("target_voucher_category"),
                rs.getString("extracted_supplier_name"),
                rs.getString("extracted_supplier_gstin"),
                rs.getString("extracted_invoice_no"),
                rs.getObject("extracted_invoice_date", LocalDate.class),
                rs.getBigDecimal("extracted_total_amount"),
                rs.getBigDecimal("extracted_tax_amount"),
                rs.getBigDecimal("extracted_cgst_amount"),
                rs.getBigDecimal("extracted_sgst_amount"),
                rs.getBigDecimal("extracted_igst_amount"),
                rs.getBigDecimal("extracted_cess_amount"),
                rs.getString("line_items_json"),
                rs.getObject("mapped_party_ledger_id", UUID.class),
                rs.getObject("promoted_journal_id", UUID.class),
                rs.getObject("duplicate_of_journal_id", UUID.class),
                rs.getObject("duplicate_of_doc_id", UUID.class),
                rs.getString("conversion_mode"),
                rs.getLong("version_no")
            ),
            companyId,
            docId
        );
    }

    private DuplicateInvoiceMatch detectDuplicateSupplierInvoice(
        UUID companyId,
        UUID excludeDocId,
        String invoiceNo,
        String supplierGstin,
        UUID partyLedgerId
    ) {
        if (invoiceNo == null || invoiceNo.isBlank()) {
            return new DuplicateInvoiceMatch(null, null);
        }
        String cleanInv = invoiceNo.trim().toLowerCase(Locale.ROOT);
        String cleanGstin = (supplierGstin != null && !supplierGstin.isBlank())
            ? supplierGstin.trim().toUpperCase(Locale.ROOT)
            : null;

        List<UUID> dupJournals = businessJdbcTemplate.query(
            """
            SELECT id
              FROM mc_journal
             WHERE company_id = ?
               AND status <> 'CANCELLED'
               AND lower(trim(supplier_invoice_no)) = ?
               AND (
                   (?::text IS NOT NULL AND upper(trim(party_gstin)) = ?::text)
                   OR (?::uuid IS NOT NULL AND party_ledger_id = ?::uuid)
                   OR (?::text IS NULL AND ?::uuid IS NULL)
               )
             ORDER BY created_at DESC
             LIMIT 1
            """,
            (rs, r) -> rs.getObject("id", UUID.class),
            companyId,
            cleanInv,
            cleanGstin,
            cleanGstin,
            partyLedgerId,
            partyLedgerId,
            cleanGstin,
            partyLedgerId
        );
        UUID dupJournalId = dupJournals.isEmpty() ? null : dupJournals.getFirst();

        List<UUID> dupDocs = businessJdbcTemplate.query(
            """
            SELECT id
              FROM mc_imported_doc_staging
             WHERE company_id = ?
               AND id <> ?
               AND review_status NOT IN ('REJECTED', 'REJECTED_DUPLICATE', 'ARCHIVED', 'FAILED')
               AND lower(trim(extracted_invoice_no)) = ?
               AND (
                   (?::text IS NOT NULL AND upper(trim(extracted_supplier_gstin)) = ?::text)
                   OR (?::uuid IS NOT NULL AND mapped_party_ledger_id = ?::uuid)
                   OR (?::text IS NULL AND ?::uuid IS NULL)
               )
             ORDER BY created_at DESC
             LIMIT 1
            """,
            (rs, r) -> rs.getObject("id", UUID.class),
            companyId,
            excludeDocId,
            cleanInv,
            cleanGstin,
            cleanGstin,
            partyLedgerId,
            partyLedgerId,
            cleanGstin,
            partyLedgerId
        );
        UUID dupDocId = dupDocs.isEmpty() ? null : dupDocs.getFirst();
        return new DuplicateInvoiceMatch(dupJournalId, dupDocId);
    }

    private UUID resolveOptionalDutyLedger(UUID companyId, UUID explicitLedgerId, String dutyToken) {
        if (explicitLedgerId != null) {
            return explicitLedgerId;
        }
        String normalizedToken = dutyToken == null ? "" : dutyToken.trim().toUpperCase(Locale.ROOT);
        String dutyHeadCode = "SGST".equals(normalizedToken) ? "SGST_UTGST" : normalizedToken;
        List<UUID> found = businessJdbcTemplate.query(
            """
            SELECT l.id
              FROM mc_ledger l
              JOIN mc_account_group g
                ON g.company_id = l.company_id
               AND g.id = l.group_id
             WHERE l.company_id = ?
               AND l.active = true
               AND lower(g.name) = 'duties & taxes'
               AND (upper(COALESCE(l.duty_head, '')) = ? OR upper(l.name) LIKE ?)
             ORDER BY l.created_at ASC
             LIMIT 1
            """,
            (rs, r) -> rs.getObject("id", UUID.class),
            companyId,
            dutyHeadCode,
            "%" + normalizedToken + "%"
        );
        return found.isEmpty() ? null : found.getFirst();
    }

    private BankingDtos.OcrStagedDocumentDto mapOcrRow(java.sql.ResultSet rs, int scale)
        throws java.sql.SQLException {
        String cat = rs.getString("target_voucher_category");
        String docType = switch (cat) {
            case "SALES" -> "SALES_INVOICE";
            case "EXPENSE_PAYMENT" -> "EXPENSE_RECEIPT";
            default -> "PURCHASE_INVOICE";
        };
        BigDecimal total = rs.getBigDecimal("extracted_total_amount");
        BigDecimal tax = rs.getBigDecimal("extracted_tax_amount");
        BigDecimal cgst = rs.getBigDecimal("extracted_cgst_amount");
        BigDecimal sgst = rs.getBigDecimal("extracted_sgst_amount");
        BigDecimal igst = rs.getBigDecimal("extracted_igst_amount");
        BigDecimal cess = rs.getBigDecimal("extracted_cess_amount");
        BigDecimal conf = rs.getBigDecimal("confidence_pct");
        BigDecimal totSafe = total != null ? total : BigDecimal.ZERO;
        BigDecimal taxSafe = tax != null ? tax : BigDecimal.ZERO;
        BigDecimal taxable = totSafe.subtract(taxSafe).max(BigDecimal.ZERO);
        UUID promotedId = rs.getObject("promoted_journal_id", UUID.class);
        UUID dupJournalId = rs.getObject("duplicate_of_journal_id", UUID.class);
        UUID dupDocId = rs.getObject("duplicate_of_doc_id", UUID.class);
        Timestamp revTs = rs.getTimestamp("reviewed_at");
        String supplierGstin = rs.getString("extracted_supplier_gstin");
        byte[] shaBytes = rs.getBytes("file_sha256");
        String shaHex = shaBytes != null ? HexFormat.of().formatHex(shaBytes) : null;
        boolean spiEnabled = outboundConnectorRegistry != null && outboundConnectorRegistry.isConnectorSpiEnabled();

        return new BankingDtos.OcrStagedDocumentDto(
            rs.getObject("id", UUID.class),
            rs.getString("source_file_name"),
            rs.getString("content_type"),
            docType,
            cat,
            firstNonBlank(rs.getString("extracted_supplier_name"), ""),
            supplierGstin,
            firstNonBlank(rs.getString("extracted_invoice_no"), ""),
            rs.getObject("extracted_invoice_date", LocalDate.class),
            ExactMoneyValidator.formatExactScale(taxable, scale),
            ExactMoneyValidator.formatExactScale(taxSafe, scale),
            ExactMoneyValidator.formatExactScale(totSafe, scale),
            ExactMoneyValidator.formatExactScale(conf != null ? conf : new BigDecimal("85.00"), 2),
            rs.getString("review_status"),
            rs.getObject("mapped_party_ledger_id", UUID.class),
            promotedId,
            promotedId,
            rs.getObject("reviewed_by", UUID.class),
            revTs != null ? revTs.toInstant() : null,
            rs.getLong("version_no"),
            firstNonBlank(rs.getString("ocr_provider"), "LOCAL_MANUAL"),
            ExactMoneyValidator.formatExactScale(cgst != null ? cgst : BigDecimal.ZERO, scale),
            ExactMoneyValidator.formatExactScale(sgst != null ? sgst : BigDecimal.ZERO, scale),
            ExactMoneyValidator.formatExactScale(igst != null ? igst : BigDecimal.ZERO, scale),
            ExactMoneyValidator.formatExactScale(cess != null ? cess : BigDecimal.ZERO, scale),
            deserializeOcrLineItems(rs.getString("line_items_json")),
            OcrConfidenceAndGstHelper.isGstinChecksumValid(supplierGstin),
            dupJournalId != null || dupDocId != null,
            dupJournalId,
            dupDocId,
            rs.getString("rejection_reason"),
            firstNonBlank(rs.getString("conversion_mode"), "POSTED"),
            shaHex,
            spiEnabled
        );
    }

    private List<BankingDtos.OcrLineItemDto> deserializeOcrLineItems(String rawJson) {
        if (rawJson == null || rawJson.isBlank() || "[]".equals(rawJson.trim())) {
            return List.of();
        }
        try {
            JsonNode arr = objectMapper.readTree(rawJson);
            if (arr == null || !arr.isArray()) {
                return List.of();
            }
            List<BankingDtos.OcrLineItemDto> out = new ArrayList<>();
            for (JsonNode n : arr) {
                out.add(new BankingDtos.OcrLineItemDto(
                    n.path("description").asString(""),
                    jsonText(n, "hsnSacCode"),
                    jsonText(n, "quantity"),
                    jsonText(n, "rate"),
                    jsonText(n, "taxableValue"),
                    jsonText(n, "gstRatePct"),
                    jsonText(n, "taxAmount")
                ));
            }
            return List.copyOf(out);
        } catch (JacksonException ignored) {
            return List.of();
        }
    }

    private JsonNode parseOptionalJsonObject(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(rawJson);
            return node != null && node.isObject() ? node : null;
        } catch (JacksonException ignored) {
            return null;
        }
    }

    private static String jsonText(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return null;
        }
        String val = node.get(field).asString("").trim();
        return val.isEmpty() ? null : val;
    }

    private String serializeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed serializing JSON payload", ex);
        }
    }

    private static byte[] decodeBase64Strict(String raw, String field) {
        try {
            return Base64.getDecoder().decode(raw.replaceAll("\\s+", ""));
        } catch (IllegalArgumentException ex) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-BNK-BASE64-INVALID",
                "Invalid Base64 Payload",
                "Field '" + field + "' is not valid Base64."
            );
        }
    }

    private static byte[] tryDecodeBase64(String raw) {
        try {
            return Base64.getDecoder().decode(raw.replaceAll("\\s+", ""));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String inferTransactionType(String instNo, String utrRef, String desc) {
        String combined = (firstNonBlank(instNo, "") + " " + firstNonBlank(utrRef, "")
            + " " + firstNonBlank(desc, "")).toUpperCase(Locale.ROOT);
        if (combined.contains("RTGS")) {
            return "RTGS";
        }
        if (combined.contains("NEFT")) {
            return "NEFT";
        }
        if (combined.contains("IMPS")) {
            return "IMPS";
        }
        if (combined.contains("UPI")) {
            return "UPI";
        }
        if (combined.contains("CHQ") || combined.contains("CHEQUE")
            || (instNo != null && instNo.trim().matches("^[0-9]{6}$"))) {
            return "CHEQUE";
        }
        if (combined.contains("CHARG")) {
            return "BANK_CHARGES";
        }
        return "E_FUND_TRANSFER";
    }

    private static List<VoucherDtos.BillAllocationDto> normalizeCounterpartyBills(
        List<VoucherDtos.BillAllocationDto> rawBills,
        String defaultSide
    ) {
        if (rawBills == null || rawBills.isEmpty()) {
            return List.of();
        }
        List<VoucherDtos.BillAllocationDto> out = new ArrayList<>(rawBills.size());
        for (VoucherDtos.BillAllocationDto b : rawBills) {
            if (b == null) {
                continue;
            }
            String side = (b.side() != null && !b.side().isBlank()) ? b.side() : defaultSide;
            out.add(new VoucherDtos.BillAllocationDto(
                b.id(),
                b.allocationType(),
                b.billName(),
                b.creditPeriodDays(),
                b.dueDate(),
                side,
                b.amount(),
                b.forexCurrencyCode(),
                b.forexAmount(),
                b.forexRate(),
                b.unadjustedForexDelta(),
                b.allowOverSettlement()
            ));
        }
        return List.copyOf(out);
    }

    private void ensurePrincipalProjected(MoneyCraftPrincipal actor) {
        String kind = "SERVICE".equalsIgnoreCase(actor.kind()) ? "SERVICE" : "PERSON";
        businessJdbcTemplate.update(
            """
            INSERT INTO mc_principal_projection (principal_id, kind, username, display_name, enabled, version_no)
            VALUES (?, ?, ?, ?, true, 1)
            ON CONFLICT (principal_id) DO NOTHING
            """,
            actor.principalId(),
            kind,
            actor.username(),
            actor.username()
        );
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

    private int loadCompanyScale(UUID companyId) {
        Integer sc = businessJdbcTemplate.queryForObject(
            "SELECT currency_scale FROM mc_company WHERE id = ?",
            Integer.class,
            companyId
        );
        return sc != null ? sc : 2;
    }

    private LocalDate defaultAsOfDate(UUID companyId) {
        LocalDate maxVch = businessJdbcTemplate.queryForObject(
            "SELECT MAX(effective_date) FROM mc_journal WHERE company_id = ?"
                + " AND status = 'POSTED' AND posting_nature = 'NORMAL' AND is_post_dated = false",
            LocalDate.class,
            companyId
        );
        if (maxVch != null) {
            return maxVch;
        }
        LocalDate fyFrom = businessJdbcTemplate.queryForObject(
            "SELECT financial_year_from FROM mc_company WHERE id = ?",
            LocalDate.class,
            companyId
        );
        return fyFrom != null ? fyFrom.plusYears(1).minusDays(1) : LocalDate.now();
    }

    private static String resolveTargetCategory(String rawCat, String rawDocType) {
        if (rawCat != null && !rawCat.isBlank()) {
            String up = rawCat.trim().toUpperCase(Locale.ROOT);
            if (Set.of("PURCHASE", "SALES", "EXPENSE_PAYMENT", "CREDIT_NOTE", "DEBIT_NOTE").contains(up)) {
                return up;
            }
        }
        if (rawDocType != null) {
            String up = rawDocType.trim().toUpperCase(Locale.ROOT);
            if ("SALES_INVOICE".equals(up)) {
                return "SALES";
            }
            if ("EXPENSE_RECEIPT".equals(up)) {
                return "EXPENSE_PAYMENT";
            }
        }
        return "PURCHASE";
    }

    private static String normalizeStmtFormat(String raw) {
        if (raw == null || raw.isBlank()) {
            return "CSV";
        }
        String up = raw.trim().toUpperCase(Locale.ROOT).replace('.', '_');
        if ("MT940".equals(up) || "CAMT_053".equals(up) || "CSV".equals(up) || "EXCEL".equals(up)) {
            return up;
        }
        return "CSV";
    }

    private static String extractAlphaPrefix(String rawLeaf) {
        if (rawLeaf == null) {
            return "";
        }
        String trimmed = rawLeaf.trim();
        int idx = 0;
        while (idx < trimmed.length() && !Character.isDigit(trimmed.charAt(idx))) {
            idx++;
        }
        return idx > 0 ? trimmed.substring(0, Math.min(idx, 16)) : "";
    }

    private static long parseLeafDigits(String rawLeaf, String fieldName) {
        if (rawLeaf == null || rawLeaf.isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-LEAF-REQUIRED",
                "Cheque Leaf Number Required",
                "Field '" + fieldName + "' is required."
            );
        }
        String digits = rawLeaf.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-LEAF-INVALID",
                "Invalid Cheque Leaf Number",
                "Field '" + fieldName + "' must contain digits."
            );
        }
        return Long.parseLong(digits);
    }

    private static String formatChequeNo(String prefix, long num) {
        String p = prefix == null ? "" : prefix;
        return p + String.format("%06d", num);
    }

    private static List<String> splitCsvLine(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (c == ',' && !inQuotes) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString().trim());
        return out;
    }

    private static String colAt(List<String> cols, int idx) {
        return idx >= 0 && idx < cols.size() ? cols.get(idx).trim() : "";
    }

    private static LocalDate tryParseFlexDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String clean = raw.trim();
        for (DateTimeFormatter fmt : FLEX_DATE_FORMATS) {
            try {
                return LocalDate.parse(clean, fmt);
            } catch (RuntimeException ignored) {
                // try next pattern
            }
        }
        return null;
    }

    private static LocalDate parseYyMmDd(String yymmdd) {
        int yy = Integer.parseInt(yymmdd.substring(0, 2));
        int mm = Integer.parseInt(yymmdd.substring(2, 4));
        int dd = Integer.parseInt(yymmdd.substring(4, 6));
        return LocalDate.of(2000 + yy, mm, dd);
    }

    private static BigDecimal parseOptionalDec(String raw) {
        if (raw == null || raw.isBlank()) {
            return BigDecimal.ZERO;
        }
        String cleaned = raw.replace(",", "").replace("\u20B9", "").trim();
        if (cleaned.isEmpty() || "-".equals(cleaned)) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(cleaned).abs();
        } catch (NumberFormatException ex) {
            return BigDecimal.ZERO;
        }
    }

    private static BigDecimal parseSignedDec(String raw) {
        if (raw == null || raw.isBlank()) {
            return BigDecimal.ZERO;
        }
        String cleaned = raw.replace(",", "").replace("\u20B9", "").trim();
        try {
            return new BigDecimal(cleaned);
        } catch (NumberFormatException ex) {
            return BigDecimal.ZERO;
        }
    }

    private static String firstChildText(Element parent, String tagName) {
        NodeList nl = parent.getElementsByTagName(tagName);
        if (nl.getLength() == 0 || nl.item(0) == null) {
            return "";
        }
        String t = nl.item(0).getTextContent();
        return t == null ? "" : t.trim();
    }

    private static byte[] sha256(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String trimMax(String s, int maxLen) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        if (t.isEmpty()) {
            return null;
        }
        return t.length() <= maxLen ? t : t.substring(0, maxLen);
    }

    private static String firstNonBlank(String... vals) {
        for (String v : vals) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return "";
    }

    private record ParsedStmtLine(
        LocalDate txnDate,
        LocalDate valueDate,
        String instrumentNo,
        String utrReference,
        String description,
        BigDecimal withdrawalAmount,
        BigDecimal depositAmount,
        BigDecimal runningBalance
    ) {
    }

    private record ParsedStatement(
        LocalDate fromDate,
        LocalDate toDate,
        BigDecimal openingBalance,
        BigDecimal closingBalance,
        List<ParsedStmtLine> lines
    ) {
    }

    private record BankLedgerRow(String name, BigDecimal openingBalance, String openingSide) {
    }

    private record ExistingImportRow(
        UUID id,
        UUID bankLedgerId,
        String fileName,
        String sourceFormat,
        LocalDate fromDate,
        LocalDate toDate,
        BigDecimal openingBalance,
        BigDecimal closingBalance,
        int totalLines,
        int matchedLines,
        Instant importedAt
    ) {
    }

    private record BankOverviewSeed(
        UUID id,
        String name,
        String groupName,
        String ifsc,
        String bankName,
        String branch
    ) {
    }

    private record RawBrsAlloc(
        UUID id,
        UUID journalId,
        String vchNo,
        String vchType,
        LocalDate vchDate,
        String txnType,
        String instrumentNo,
        LocalDate instrumentDate,
        String partyNarr,
        String favouringName,
        String bankName,
        String vchNarration,
        String transferModeRef,
        String side,
        BigDecimal amount,
        LocalDate bankersDate,
        String reconStatus
    ) {
    }

    private record CandidateAlloc(
        UUID id,
        LocalDate voucherDate,
        String instrumentNo,
        LocalDate instrumentDate,
        String transferModeRef,
        String favouringName,
        String side,
        BigDecimal amount
    ) {
    }

    private record CandidateStmtLine(
        UUID id,
        UUID statementImportId,
        LocalDate txnDate,
        LocalDate valueDate,
        String instrumentNo,
        String utrReference,
        String description,
        BigDecimal withdrawalAmount,
        BigDecimal depositAmount
    ) {
    }

    private record LockedBrsMatchRow(
        UUID id,
        UUID statementLineId,
        UUID bankAllocationId,
        String matchState,
        LocalDate bankersDate,
        UUID bankLedgerId,
        LocalDate allocBankersDate,
        String allocReconStatus,
        UUID statementImportId,
        String stmtMatchStatus
    ) {
    }

    private record LockedStmtLineForVoucher(
        UUID id,
        UUID statementImportId,
        UUID bankLedgerId,
        LocalDate txnDate,
        LocalDate valueDate,
        String instrumentNo,
        String utrReference,
        String description,
        BigDecimal withdrawalAmount,
        BigDecimal depositAmount,
        String matchStatus
    ) {
    }

    private record AllocMeta(UUID bankLedgerId, BigDecimal amount) {
    }

    private record DuplicateInvoiceMatch(UUID duplicateOfJournalId, UUID duplicateOfDocId) {
        boolean isDuplicate() {
            return duplicateOfJournalId != null || duplicateOfDocId != null;
        }
    }

    private record StagedDocRow(
        UUID id,
        String reviewStatus,
        String targetCategory,
        String supplierName,
        String supplierGstin,
        String invoiceNo,
        LocalDate invoiceDate,
        BigDecimal extractedTotalAmount,
        BigDecimal extractedTaxAmount,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal igstAmount,
        BigDecimal cessAmount,
        String lineItemsJson,
        UUID mappedPartyLedgerId,
        UUID promotedJournalId,
        UUID duplicateOfJournalId,
        UUID duplicateOfDocId,
        String conversionMode,
        long versionNo
    ) {
    }
}
