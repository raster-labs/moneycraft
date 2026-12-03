package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.BankingDtos;
import com.raster.moneycraft.desktop.client.dto.GovernmentVaultDtos;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Strongly-typed multi-row table renderer for ALL Wave 7 Banking, Auto-BRS, Potential Matches,
 * 7-Bucket Cheque Register, CTS-2010 Cheque Printing, Cash &amp; Cheque Deposit Slips,
 * Post-Dated Summary, Offline-First OCR Staging, and {@code SUPER_ADMIN} Connected Portals &amp;
 * Banking Vault screens ({@code W7-SWG-003}..{@code W7-SWG-009}).
 *
 * <p>Uses {@link BigDecimal} exclusively for all currency, total, and variance displays (zero
 * {@code float}/{@code double} arithmetic). Preserves the canonical 6-column table headers for
 * every existing Swing parity proof contract.
 */
public final class BankingReportRenderer {

    public static final String[] BRS_HEADERS = {
        "Bank Ledger / Instrument", "Cheque / Txn Ref", "Voucher Date",
        "Books Dr / Deposit (\u20B9)", "Books Cr / Withdrawal (\u20B9)", "Bank Date / BRS Status"
    };

    public static final String[] CHEQUE_HEADERS = {
        "Bank Account", "Cheque Book / Series", "From - To Leaf",
        "Leaves Used / Available", "Instrument Status", "Cheque Amount (\u20B9)"
    };

    public static final String[] OCR_HEADERS = {
        "Staging Doc ID", "Source File / Bank", "Statement Period",
        "Extracted Lines", "Confidence / Status", "Net Staged Amount (\u20B9)"
    };

    public static final String[] GOV_VAULT_HEADERS = {
        "Capability / Provider ID", "Family / Domain", "Operation Scope",
        "Channel / Environment", "Auth / Consent Profile", "Implementation & Egress Status"
    };

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private BankingReportRenderer() {
    }

    public enum RowKind {
        SECTION_HEADER,
        DATA,
        SUBTOTAL,
        TOTAL,
        ALERT
    }

    public record BankingRow(
        String rowKey,
        RowKind kind,
        Object[] cells,
        UUID bankLedgerId,
        UUID bankAllocationId,
        UUID statementLineId,
        UUID matchId,
        UUID chequeLeafId,
        UUID chequeBookId,
        UUID journalId,
        UUID voucherId,
        UUID ocrDocId,
        UUID govProfileId,
        boolean selectable,
        boolean alertHighlight,
        BankingDtos.BrsAllocationRowDto allocationRef,
        BankingDtos.BrsStatementLineDto statementLineRef,
        BankingDtos.BrsPotentialMatchItemDto matchRef,
        BankingDtos.ChequeRegisterEntryDto chequeEntryRef,
        BankingDtos.ChequePendingPrintDto pendingChequeRef,
        BankingDtos.CashDepositSlipDto cashSlipRef,
        BankingDtos.ChequeDepositSlipItemDto chequeSlipRef,
        BankingDtos.PostDatedVoucherRowDto pdcRowRef,
        BankingDtos.OcrStagedDocumentDto ocrDocRef,
        GovernmentVaultDtos.GovernmentIntegrationProfileDto govProfileRef
    ) {
        public static BankingRow section(String key, String c0, String c1, String c2) {
            return new BankingRow(
                key, RowKind.SECTION_HEADER, new Object[]{c0, c1, c2, "", "", ""},
                null, null, null, null, null, null, null, null, null, null,
                false, false, null, null, null, null, null, null, null, null, null, null
            );
        }

        public static BankingRow total(String key, Object[] cells, boolean alert) {
            return new BankingRow(
                key, RowKind.TOTAL, cells,
                null, null, null, null, null, null, null, null, null, null,
                false, alert, null, null, null, null, null, null, null, null, null, null
            );
        }

        public static BankingRow alert(String key, Object[] cells) {
            return new BankingRow(
                key, RowKind.ALERT, cells,
                null, null, null, null, null, null, null, null, null, null,
                false, true, null, null, null, null, null, null, null, null, null, null
            );
        }
    }

    public record BankingTable(
        String[] headers,
        List<BankingRow> rows,
        String summaryText,
        String statusText
    ) {
    }

    // =========================================================================
    // 1. All-Banks BRS Overview & Interactive Auto-BRS + Potential Matches
    // =========================================================================

    public static BankingTable renderBrsOverview(List<BankingDtos.BankLedgerBrsOverviewDto> banks) {
        List<BankingRow> rows = new ArrayList<>();
        rows.add(BankingRow.section("brs:hdr", "ALL BANK ACCOUNTS — BRS SUMMARY", "IFSC / GROUP", "AS OF DATE"));
        BigDecimal totalBooks = ZERO;
        BigDecimal totalComputed = ZERO;
        if (banks == null || banks.isEmpty()) {
            rows.add(BankingRow.alert("brs:empty", new Object[]{
                "No Bank Accounts / Bank OD ledgers found", "Create a Bank Account ledger under Masters > Ledger",
                "-", "0.00", "0.00", "EMPTY"
            }));
        } else {
            for (BankingDtos.BankLedgerBrsOverviewDto b : banks) {
                BigDecimal books = parseDec(b.balanceAsPerCompanyBooks());
                BigDecimal computed = parseDec(b.balanceAsPerBankComputed());
                totalBooks = totalBooks.add(books);
                totalComputed = totalComputed.add(computed);
                String status = "Unrec: " + b.unreconciledBookCount()
                    + " | BankUnm: " + b.unmatchedStatementLineCount()
                    + " | Prob: " + b.suggestedMatchCount()
                    + " | Diff: \u20B9 " + fmt(b.differenceAmount());
                rows.add(new BankingRow(
                    "bank:" + b.bankLedgerId(), RowKind.DATA,
                    new Object[]{
                        nonNull(b.bankLedgerName()),
                        nonNull(b.bankIfscCode()).isEmpty() ? nonNull(b.groupName()) : b.bankIfscCode(),
                        b.asOfDate() != null ? b.asOfDate().toString() : "-",
                        fmt(b.balanceAsPerCompanyBooks()),
                        fmt(b.balanceAsPerBankComputed()),
                        status
                    },
                    b.bankLedgerId(), null, null, null, null, null, null, null, null, null,
                    false, parseDec(b.differenceAmount()).compareTo(BigDecimal.ZERO) != 0,
                    null, null, null, null, null, null, null, null, null, null
                ));
            }
        }
        rows.add(BankingRow.total("brs:ov-total", new Object[]{
            "TOTAL BANK ACCOUNTS (" + (banks == null ? 0 : banks.size()) + ")",
            "ALL BANKS", "-",
            fmt(totalBooks), fmt(totalComputed), "Select a Bank Ledger [F4] to Reconcile"
        }, false));
        String summary = "Banks: " + (banks == null ? 0 : banks.size())
            + " | Total Books: \u20B9 " + fmt(totalBooks)
            + " | Computed Bank: \u20B9 " + fmt(totalComputed);
        return new BankingTable(BRS_HEADERS, rows, summary, "Loaded All-Banks BRS Summary");
    }

    public static BankingTable renderBrsDetail(
        BankingDtos.BrsSummaryDto brs,
        BankingDtos.BrsPotentialMatchesSummaryDto potential,
        String bucketTab,
        Set<String> selectedKeys
    ) {
        List<BankingRow> rows = new ArrayList<>();
        String mode = bucketTab == null || bucketTab.isBlank() ? "ALL_BOOKS" : bucketTab.toUpperCase(Locale.ROOT);
        String bankName = brs != null ? nonNull(brs.bankLedgerName()) : "Bank Account";

        int exactCnt = potential != null ? potential.exactCount() : (brs != null ? brs.matches().size() : 0);
        int probCnt = potential != null ? potential.probableCount() : 0;
        int unmBankCnt = potential != null
            ? potential.unmatchedBankCount()
            : (brs != null ? brs.unmatchedStatementLines().size() : 0);
        int unmBooksCnt = potential != null
            ? potential.unmatchedBooksCount()
            : (brs != null ? brs.unreconciledAllocations().size() : 0);

        rows.add(BankingRow.section(
            "brs:buckets",
            "POTENTIAL MATCHES [" + mode + "] — " + bankName,
            "Exact:" + exactCnt + " | Probable:" + probCnt,
            "UnmBank:" + unmBankCnt + " | UnmBooks:" + unmBooksCnt
        ));

        if ("EXACT".equals(mode) && potential != null) {
            if (potential.exactMatches().isEmpty()) {
                rows.add(BankingRow.section("brs:exact-empty", "No Exact / Confirmed Matches yet", "-", "-"));
            } else {
                for (BankingDtos.BrsPotentialMatchItemDto m : potential.exactMatches()) {
                    String dr = "DR".equalsIgnoreCase(m.side()) ? fmt(m.amount()) : "0.00";
                    String cr = "CR".equalsIgnoreCase(m.side()) ? fmt(m.amount()) : "0.00";
                    rows.add(new BankingRow(
                        "match:" + m.matchId(), RowKind.DATA,
                        new Object[]{
                            nonNull(m.partyOrNarration()) + " \u2194 " + nonNull(m.statementDescription()),
                            nonNull(m.voucherNumber()) + " / " + nonNull(m.bookInstrumentNo()),
                            m.voucherDate() != null ? m.voucherDate().toString() : "-",
                            dr, cr,
                            (m.bankersDate() != null ? m.bankersDate().toString() : "-")
                                + " [" + nonNull(m.matchMethod()) + " " + nonNull(m.confidenceScore()) + "%]"
                        },
                        potential.bankLedgerId(), m.bankAllocationId(), m.statementLineId(), m.matchId(),
                        null, null, m.voucherId(), m.voucherId(), null, null,
                        false, false, null, null, m, null, null, null, null, null, null, null
                    ));
                }
            }
        } else if ("PROBABLE".equals(mode) && potential != null) {
            if (potential.probableMatches().isEmpty()) {
                rows.add(BankingRow.section("brs:prob-empty", "No Probable (SUGGESTED) Matches pending review", "-", "-"));
            } else {
                for (BankingDtos.BrsPotentialMatchItemDto m : potential.probableMatches()) {
                    String dr = "DR".equalsIgnoreCase(m.side()) ? fmt(m.amount()) : "0.00";
                    String cr = "CR".equalsIgnoreCase(m.side()) ? fmt(m.amount()) : "0.00";
                    rows.add(new BankingRow(
                        "prob:" + m.matchId(), RowKind.DATA,
                        new Object[]{
                            nonNull(m.partyOrNarration()) + " \u2194 " + nonNull(m.statementDescription()),
                            nonNull(m.voucherNumber()) + " / " + nonNull(m.statementInstrumentNo()),
                            (m.voucherDate() != null ? m.voucherDate() : "-") + " (\u0394" + m.dayDelta() + "d)",
                            dr, cr,
                            "SUGGESTED (" + nonNull(m.confidenceScore()) + "%) [Alt+A Accept / Alt+R Reject]"
                        },
                        potential.bankLedgerId(), m.bankAllocationId(), m.statementLineId(), m.matchId(),
                        null, null, m.voucherId(), m.voucherId(), null, null,
                        false, true, null, null, m, null, null, null, null, null, null, null
                    ));
                }
            }
        } else if ("UNMATCHED_BANK".equals(mode)) {
            List<BankingDtos.BrsStatementLineDto> lines = potential != null
                ? potential.unmatchedInBank()
                : (brs != null ? brs.unmatchedStatementLines() : List.of());
            if (lines.isEmpty()) {
                rows.add(BankingRow.section("brs:bank-empty", "Zero Unmatched Bank Statement Lines", "-", "-"));
            } else {
                for (BankingDtos.BrsStatementLineDto l : lines) {
                    String key = "stmt:" + l.id();
                    boolean sel = selectedKeys != null && selectedKeys.contains(key);
                    String prefix = sel ? "[*] " : "[ ] ";
                    rows.add(new BankingRow(
                        key, RowKind.DATA,
                        new Object[]{
                            prefix + "#" + l.lineNo() + " " + nonNull(l.description()),
                            !nonNull(l.instrumentNo()).isEmpty() ? l.instrumentNo() : nonNull(l.utrReference()),
                            l.valueDate() != null ? l.valueDate().toString()
                                : (l.txnDate() != null ? l.txnDate().toString() : "-"),
                            fmt(l.depositAmount()),
                            fmt(l.withdrawalAmount()),
                            nonNull(l.matchStatus()) + " [Space Select / Alt+C Vch / Alt+V Merge]"
                        },
                        brs != null ? brs.bankLedgerId() : null, null, l.id(), null,
                        null, null, l.createdJournalId(), l.createdJournalId(), null, null,
                        true, false, null, l, null, null, null, null, null, null, null, null
                    ));
                }
            }
        } else {
            List<BankingDtos.BrsAllocationRowDto> allocs;
            if ("UNMATCHED_BOOKS".equals(mode) && potential != null) {
                allocs = potential.unmatchedInBooks();
            } else if (brs != null) {
                allocs = brs.includeReconciled() && !brs.allocations().isEmpty()
                    ? brs.allocations()
                    : brs.unreconciledAllocations();
            } else {
                allocs = List.of();
            }
            if (allocs.isEmpty()) {
                rows.add(BankingRow.section("brs:books-empty", "All Book Entries Reconciled for Period", "-", "-"));
            } else {
                for (BankingDtos.BrsAllocationRowDto a : allocs) {
                    String particulars = nonNull(a.partyOrNarration());
                    if (brs != null && brs.showFavouringName() && !nonNull(a.favouringName()).isEmpty()) {
                        particulars = particulars + " (Fav: " + a.favouringName() + ")";
                    }
                    if (brs != null && brs.showRemarks() && !nonNull(a.remarks()).isEmpty()) {
                        particulars = particulars + " — " + a.remarks();
                    }
                    String bankStatus = a.bankersDate() != null
                        ? a.bankersDate() + " [" + nonNull(a.reconciliationStatus()) + "]"
                        : "UNRECONCILED [Enter: Set Bank Date]";
                    rows.add(new BankingRow(
                        "alloc:" + a.resolvedAllocationId(), RowKind.DATA,
                        new Object[]{
                            particulars,
                            nonNull(a.voucherNumber()) + (nonNull(a.instrumentNo()).isEmpty()
                                ? "" : " #" + a.instrumentNo()),
                            a.voucherDate() != null ? a.voucherDate().toString() : "-",
                            fmt(a.debitAmount()),
                            fmt(a.creditAmount()),
                            bankStatus
                        },
                        brs != null ? brs.bankLedgerId() : null, a.resolvedAllocationId(), null, null,
                        null, null, a.voucherId(), a.voucherId(), null, null,
                        false, a.bankersDate() == null, a, null, null, null, null, null, null, null, null, null
                    ));
                }
            }
            if ("ALL_BOOKS".equals(mode) && brs != null && !brs.unmatchedStatementLines().isEmpty()) {
                rows.add(BankingRow.section(
                    "brs:unm-bank-hdr",
                    "UNMATCHED BANK STATEMENT LINES (" + brs.unmatchedStatementLines().size() + ")",
                    "INST / UTR",
                    "VALUE DATE"
                ));
                for (BankingDtos.BrsStatementLineDto l : brs.unmatchedStatementLines()) {
                    String key = "stmt:" + l.id();
                    boolean sel = selectedKeys != null && selectedKeys.contains(key);
                    rows.add(new BankingRow(
                        key, RowKind.DATA,
                        new Object[]{
                            (sel ? "[*] " : "[ ] ") + "Bank Line #" + l.lineNo() + ": " + nonNull(l.description()),
                            !nonNull(l.instrumentNo()).isEmpty() ? l.instrumentNo() : nonNull(l.utrReference()),
                            l.valueDate() != null ? l.valueDate().toString()
                                : (l.txnDate() != null ? l.txnDate().toString() : "-"),
                            fmt(l.depositAmount()),
                            fmt(l.withdrawalAmount()),
                            "UNMATCHED_BANK [Alt+C / Alt+V Create Voucher]"
                        },
                        brs.bankLedgerId(), null, l.id(), null,
                        null, null, l.createdJournalId(), l.createdJournalId(), null, null,
                        true, false, null, l, null, null, null, null, null, null, null, null
                    ));
                }
            }
        }

        // Canonical Tally BRS Reconciliation Footer
        BigDecimal booksBal = brs != null ? parseDec(brs.balanceAsPerCompanyBooks()) : ZERO;
        BigDecimal unrefDr = brs != null ? parseDec(brs.amountsNotReflectedInBankDr()) : ZERO;
        BigDecimal unrefCr = brs != null ? parseDec(brs.amountsNotReflectedInBankCr()) : ZERO;
        BigDecimal computedBank = brs != null ? parseDec(brs.balanceAsPerBankComputed()) : ZERO;
        BigDecimal stmtClosing = brs != null ? parseDec(brs.statementClosingBalance()) : ZERO;
        BigDecimal diff = brs != null ? parseDec(brs.differenceAmount()) : computedBank.subtract(stmtClosing).abs();
        boolean reconciledZeroDiff = diff.compareTo(BigDecimal.ZERO) == 0;

        rows.add(BankingRow.total("brs:ft-books", new Object[]{
            "Balance as per Company Books", bankName,
            brs != null && brs.asOfDate() != null ? brs.asOfDate().toString() : "-",
            fmt(booksBal), "", "BOOKS"
        }, false));
        rows.add(BankingRow.total("brs:ft-unref", new Object[]{
            "Amounts not reflected in Bank (Dr / Cr)", "UNPRESENTED", "-",
            fmt(unrefDr), fmt(unrefCr), "UNREFLECTED"
        }, false));
        rows.add(BankingRow.total("brs:ft-bank", new Object[]{
            "Balance as per Bank (Computed) | Stmt Closing: \u20B9 " + fmt(stmtClosing),
            "DIFF", "-",
            fmt(computedBank), fmt(diff),
            reconciledZeroDiff ? "Reconciled (\u20B9 0.00 Diff)" : "Variance \u20B9 " + fmt(diff)
        }, !reconciledZeroDiff));

        String summary = bankName
            + " | Books: \u20B9 " + fmt(booksBal)
            + " | Computed Bank: \u20B9 " + fmt(computedBank)
            + " | Diff: \u20B9 " + fmt(diff)
            + " | Exact:" + exactCnt + " Prob:" + probCnt + " UnmBank:" + unmBankCnt;
        return new BankingTable(BRS_HEADERS, rows, summary, "Loaded BRS for " + bankName);
    }

    // =========================================================================
    // 2. 7-Bucket Cheque Register & CTS-2010 Cheque Printing
    // =========================================================================

    public static BankingTable renderChequeRegister(
        BankingDtos.ChequeRegisterResponseDto reg,
        List<BankingDtos.ChequeBookDto> books,
        String activeBucket
    ) {
        List<BankingRow> rows = new ArrayList<>();
        BankingDtos.ChequeRegisterBucketCountsDto b = reg != null ? reg.buckets() : null;
        String bucketSummary = b == null
            ? "Available:0 | Unreconciled:0 | Reconciled:0 | Blank:0 | Cancelled:0 | Post-Dated:0 | Out-of-Range:0"
            : "Avail:" + b.availableCount()
                + " | Unrec:" + b.unreconciledCount()
                + " | Rec:" + b.reconciledCount()
                + " | Blank:" + b.blankCount()
                + " | Canc:" + b.cancelledCount()
                + " | PDC:" + b.postDatedCount()
                + " | OOR:" + b.outOfRangeCount();
        rows.add(BankingRow.section(
            "chq:buckets",
            "7-BUCKET CHEQUE REGISTER [" + (activeBucket == null ? "ALL" : activeBucket) + "]",
            bucketSummary,
            reg != null ? nonNull(reg.bankLedgerName()) : "All Banks"
        ));

        if (reg != null && !reg.chequeBooks().isEmpty()) {
            for (BankingDtos.ChequeBookRegisterSummaryDto cb : reg.chequeBooks()) {
                rows.add(new BankingRow(
                    "book:" + cb.chequeBookId(), RowKind.SUBTOTAL,
                    new Object[]{
                        nonNull(cb.bankLedgerName()),
                        nonNull(cb.bookName()),
                        nonNull(cb.prefix()) + cb.fromNumber() + " - " + nonNull(cb.prefix()) + cb.toNumber(),
                        "Avail " + cb.availableCount() + " / Total " + cb.totalLeaves(),
                        "Unrec:" + cb.unreconciledCount() + " Rec:" + cb.reconciledCount()
                            + " PDC:" + cb.postDatedCount() + " Canc:" + cb.cancelledCount(),
                        "0.00"
                    },
                    cb.bankLedgerId(), null, null, null, null, cb.chequeBookId(), null, null, null, null,
                    false, false, null, null, null, null, null, null, null, null, null, null
                ));
            }
        } else if (books != null && !books.isEmpty()) {
            for (BankingDtos.ChequeBookDto cb : books) {
                rows.add(new BankingRow(
                    "book:" + cb.id(), RowKind.SUBTOTAL,
                    new Object[]{
                        nonNull(cb.bankLedgerName()),
                        nonNull(cb.bookName()),
                        nonNull(cb.prefix()) + cb.fromNumber() + " - " + nonNull(cb.prefix()) + cb.toNumber(),
                        "Avail " + cb.availableLeaves() + " / Total " + cb.totalLeaves(),
                        cb.active() ? "ACTIVE" : "INACTIVE",
                        "0.00"
                    },
                    cb.bankLedgerId(), null, null, null, null, cb.id(), null, null, null, null,
                    false, false, null, null, null, null, null, null, null, null, null, null
                ));
            }
        }

        if (reg != null && !reg.entries().isEmpty()) {
            rows.add(BankingRow.section("chq:entries-hdr", "CHEQUE LEAVES & OUT-OF-RANGE INSTRUMENTS", "PAYEE / VOUCHER", "BUCKET"));
            for (BankingDtos.ChequeRegisterEntryDto e : reg.entries()) {
                String statusDetail = nonNull(e.registerBucket())
                    + (e.cancelReason() != null && !e.cancelReason().isBlank() ? " (" + e.cancelReason() + ")" : "")
                    + (e.printedAt() != null ? " [PRINTED]" : "");
                rows.add(new BankingRow(
                    "leaf:" + (e.leafId() != null ? e.leafId() : e.chequeNumber()),
                    RowKind.DATA,
                    new Object[]{
                        nonNull(e.bankLedgerName()),
                        nonNull(e.bookName()) + (nonNull(e.voucherNumber()).isEmpty() ? "" : " | " + e.voucherNumber()),
                        nonNull(e.chequeNumber()),
                        !nonNull(e.payeeName()).isEmpty() ? e.payeeName() : "-",
                        statusDetail,
                        e.amount() != null ? fmt(e.amount()) : "0.00"
                    },
                    e.bankLedgerId(), null, null, null, e.leafId(), e.chequeBookId(), e.journalId(), e.journalId(),
                    null, null,
                    false, "OUT_OF_RANGE".equalsIgnoreCase(e.registerBucket()) || "CANCELLED".equalsIgnoreCase(e.registerBucket()),
                    null, null, null, e, null, null, null, null, null, null
                ));
            }
        }

        rows.add(BankingRow.total("chq:total", new Object[]{
            "TOTAL IN-RANGE LEAVES: " + (b != null ? b.totalInRangeLeaves() : 0)
                + " | OUT-OF-RANGE: " + (b != null ? b.outOfRangeCount() : 0),
            "UNRECONCILED / RECONCILED / PDC",
            "-",
            b != null ? "Unrec \u20B9 " + fmt(b.unreconciledAmount()) : "0.00",
            b != null ? "Rec \u20B9 " + fmt(b.reconciledAmount()) : "0.00",
            b != null ? fmt(b.postDatedAmount()) : "0.00"
        }, false));
        return new BankingTable(CHEQUE_HEADERS, rows, "Cheque Register | " + bucketSummary, "Loaded 7-Bucket Cheque Register");
    }

    public static BankingTable renderChequePendingPrint(
        List<BankingDtos.ChequePendingPrintDto> pending,
        BankingDtos.ChequePrintConfigDto config,
        Set<String> selectedKeys
    ) {
        List<BankingRow> rows = new ArrayList<>();
        String geom = config == null
            ? "CTS_2010_STANDARD (203.00 x 93.00 mm)"
            : nonNull(config.templateCode()) + " (" + fmt(config.widthMm()) + " x " + fmt(config.heightMm()) + " mm"
                + (config.crossAccountPayee() ? ", " + nonNull(config.crossText()) : "") + ")";
        rows.add(BankingRow.section("chqp:hdr", "CTS-2010 CHEQUE PRINTING QUEUE", geom, "[F12] Dimensions | [Ctrl+P] Print PDF"));

        BigDecimal totalAmt = ZERO;
        if (pending == null || pending.isEmpty()) {
            rows.add(BankingRow.section("chqp:empty", "No cheques pending printing for selected bank", "-", "-"));
        } else {
            for (BankingDtos.ChequePendingPrintDto p : pending) {
                String key = "chqp:" + p.journalId();
                boolean sel = selectedKeys != null && selectedKeys.contains(key);
                totalAmt = totalAmt.add(parseDec(p.amount()));
                rows.add(new BankingRow(
                    key, RowKind.DATA,
                    new Object[]{
                        (sel ? "[*] " : "[ ] ") + nonNull(p.bankLedgerName()),
                        nonNull(p.voucherNumber()) + " (" + (p.voucherDate() != null ? p.voucherDate() : "-") + ")",
                        nonNull(p.chequeNumber()) + (p.chequeDate() != null ? " / " + p.chequeDate() : ""),
                        nonNull(p.payeeName()),
                        (p.printed() ? "PRINTED" : "PENDING_PRINT") + (p.postDated() ? " [PDC]" : ""),
                        fmt(p.amount())
                    },
                    p.bankLedgerId(), null, null, null, p.leafId(), null, p.journalId(), p.journalId(), null, null,
                    true, !p.printed(), null, null, null, null, p, null, null, null, null, null
                ));
            }
        }
        rows.add(BankingRow.total("chqp:total", new Object[]{
            "TOTAL CHEQUES IN QUEUE: " + (pending == null ? 0 : pending.size()),
            geom, "-", "-", "READY", fmt(totalAmt)
        }, false));
        return new BankingTable(CHEQUE_HEADERS, rows, "Cheque Printing | " + geom + " | Total: \u20B9 " + fmt(totalAmt),
            "Loaded Cheque Printing Queue");
    }

    // =========================================================================
    // 3. Deposit Slips (Cash 2000..1 Denominations & Cheque)
    // =========================================================================

    public static BankingTable renderDepositSlips(
        BankingDtos.DepositSlipListResponseDto resp,
        Set<String> selectedKeys
    ) {
        List<BankingRow> rows = new ArrayList<>();
        String type = resp != null && resp.type() != null ? resp.type().toUpperCase(Locale.ROOT) : "CHEQUE";
        String bankName = resp != null ? nonNull(resp.bankLedgerName()) : "Bank Account";
        rows.add(BankingRow.section(
            "dep:hdr",
            ("CASH".equals(type) ? "CASH DEPOSIT SLIP (2000..1 DENOMINATIONS)" : "CHEQUE DEPOSIT SLIP") + " — " + bankName,
            "[F6] Cheque Slip | [F7] Cash Slip",
            "[Enter] Edit Denominations | [Ctrl+P] Print Slip"
        ));

        if ("CASH".equals(type)) {
            List<BankingDtos.CashDepositSlipDto> cash = resp != null ? resp.cashItems() : List.of();
            if (cash.isEmpty()) {
                rows.add(BankingRow.section("dep:cash-empty", "No Cash Deposit Contra/Receipt vouchers in period", "-", "-"));
            } else {
                for (BankingDtos.CashDepositSlipDto c : cash) {
                    String key = "cash:" + c.journalId();
                    boolean sel = selectedKeys != null && selectedKeys.contains(key);
                    String denomStr = "500x" + c.denom500() + " 200x" + c.denom200() + " 100x" + c.denom100()
                        + " 50x" + c.denom50() + " 20x" + c.denom20() + " 10x" + c.denom10()
                        + (parseDec(c.coinsAmount()).compareTo(BigDecimal.ZERO) > 0
                            ? " Coins:\u20B9" + fmt(c.coinsAmount()) : "");
                    rows.add(new BankingRow(
                        key, RowKind.DATA,
                        new Object[]{
                            (sel ? "[*] " : "[ ] ") + nonNull(c.bankLedgerName())
                                + (nonNull(c.bankBranch()).isEmpty() ? "" : " (" + c.bankBranch() + ")"),
                            nonNull(c.voucherNumber()) + " | " + denomStr,
                            c.depositDate() != null ? c.depositDate().toString()
                                : (c.voucherDate() != null ? c.voucherDate().toString() : "-"),
                            fmt(c.voucherCashAmount()),
                            fmt(c.totalAmount()),
                            c.denominationsReconciled()
                                ? "RECONCILED (\u20B9 0.00 Var)"
                                : "PENDING DENOM (Var \u20B9 " + fmt(c.varianceAmount()) + ")"
                        },
                        c.bankLedgerId(), null, null, null, null, null, c.journalId(), c.journalId(), null, null,
                        true, !c.denominationsReconciled(), null, null, null, null, null, c, null, null, null, null
                    ));
                }
            }
        } else {
            List<BankingDtos.ChequeDepositSlipItemDto> cheques = resp != null ? resp.chequeItems() : List.of();
            if (cheques.isEmpty()) {
                rows.add(BankingRow.section("dep:chq-empty", "No inward Cheque/DD receipts for bank in period", "-", "-"));
            } else {
                for (BankingDtos.ChequeDepositSlipItemDto c : cheques) {
                    String key = "chqslip:" + c.journalId();
                    boolean sel = selectedKeys != null && selectedKeys.contains(key);
                    rows.add(new BankingRow(
                        key, RowKind.DATA,
                        new Object[]{
                            (sel ? "[*] " : "[ ] ") + nonNull(c.partyName())
                                + (nonNull(c.counterpartyBankName()).isEmpty() ? "" : " — " + c.counterpartyBankName()),
                            nonNull(c.instrumentNo()) + " (" + nonNull(c.voucherNumber()) + ")",
                            c.instrumentDate() != null ? c.instrumentDate().toString()
                                : (c.voucherDate() != null ? c.voucherDate().toString() : "-"),
                            fmt(c.amount()),
                            "0.00",
                            nonNull(c.reconciliationStatus())
                                + (c.bankersDate() != null ? " (" + c.bankersDate() + ")" : "")
                        },
                        c.bankLedgerId(), c.bankAllocationId(), null, null, null, null, c.journalId(), c.journalId(),
                        null, null,
                        true, false, null, null, null, null, null, null, c, null, null, null
                    ));
                }
            }
        }

        String totalAmt = resp != null ? fmt(resp.totalAmount()) : "0.00";
        int totalCnt = resp != null ? resp.totalCount() : 0;
        rows.add(BankingRow.total("dep:total", new Object[]{
            "TOTAL " + type + " DEPOSIT SLIPS (" + totalCnt + ")", bankName, "-",
            totalAmt, "0.00", "READY TO PRINT [Ctrl+P]"
        }, false));
        return new BankingTable(BRS_HEADERS, rows,
            type + " Deposit Slips | " + bankName + " | Items: " + totalCnt + " | Total: \u20B9 " + totalAmt,
            "Loaded " + type + " Deposit Slips");
    }

    // =========================================================================
    // 4. Post-Dated Summary (Current vs Projected Bank Balance) & Regularize PDC
    // =========================================================================

    public static BankingTable renderPostDatedSummary(BankingDtos.PostDatedSummaryDto pdc) {
        List<BankingRow> rows = new ArrayList<>();
        String scope = pdc != null && pdc.ledgerName() != null ? pdc.ledgerName() : "All Bank & Cash Ledgers";
        BigDecimal curBal = pdc != null ? parseDec(pdc.currentBookBalance()) : ZERO;
        BigDecimal pdcDr = pdc != null ? parseDec(pdc.pendingPdcDr()) : ZERO;
        BigDecimal pdcCr = pdc != null ? parseDec(pdc.pendingPdcCr()) : ZERO;
        BigDecimal projBal = pdc != null ? parseDec(pdc.projectedBalance()) : curBal.add(pdcDr).subtract(pdcCr);

        rows.add(BankingRow.section(
            "pdc:kpi",
            "POST-DATED SUMMARY — " + scope,
            "Current Books: \u20B9 " + fmt(curBal) + " | Projected: \u20B9 " + fmt(projBal),
            "[Alt+R] Regularize PDC | [Enter] Alter | [Alt+X] Cancel"
        ));

        if (pdc != null && !pdc.perLedgerSummaries().isEmpty()) {
            for (BankingDtos.PostDatedLedgerBalanceDto lb : pdc.perLedgerSummaries()) {
                rows.add(new BankingRow(
                    "pdcl:" + lb.ledgerId(), RowKind.SUBTOTAL,
                    new Object[]{
                        nonNull(lb.ledgerName()) + " [" + nonNull(lb.groupName()) + "]",
                        "PDC Count: " + lb.pdcCount(),
                        "Current: \u20B9 " + fmt(lb.currentBookBalance()),
                        fmt(lb.pendingPdcDr()),
                        fmt(lb.pendingPdcCr()),
                        "Projected: \u20B9 " + fmt(lb.projectedBalance())
                    },
                    lb.ledgerId(), null, null, null, null, null, null, null, null, null,
                    false, false, null, null, null, null, null, null, null, null, null, null
                ));
            }
        }

        if (pdc == null || pdc.vouchers().isEmpty()) {
            rows.add(BankingRow.section("pdc:empty", "No pending Post-Dated Vouchers for selected filter", "-", "-"));
        } else {
            rows.add(BankingRow.section("pdc:vch-hdr", "POST-DATED VOUCHERS REGISTER", "VCH NO / INST NO", "MATURITY DATE"));
            for (BankingDtos.PostDatedVoucherRowDto v : pdc.vouchers()) {
                boolean overdue = "OVERDUE_FOR_REGULARIZATION".equalsIgnoreCase(v.maturityStatus())
                    || "DUE_TODAY".equalsIgnoreCase(v.maturityStatus());
                rows.add(new BankingRow(
                    "pdc:" + v.voucherId(), RowKind.DATA,
                    new Object[]{
                        nonNull(v.partyLedgerName()) + " (" + nonNull(v.bankOrCashLedgerName()) + ")",
                        nonNull(v.voucherTypeName()) + " #" + nonNull(v.voucherNumber())
                            + (nonNull(v.instrumentNo()).isEmpty() ? "" : " Chq#" + v.instrumentNo()),
                        v.effectiveDate() != null ? v.effectiveDate().toString()
                            : (v.voucherDate() != null ? v.voucherDate().toString() : "-"),
                        fmt(v.debitAmount()),
                        fmt(v.creditAmount()),
                        nonNull(v.maturityStatus()) + " | Proj \u20B9 " + fmt(v.runningProjectedBalance())
                    },
                    v.bankOrCashLedgerId(), null, null, null, null, null, v.voucherId(), v.voucherId(), null, null,
                    false, overdue, null, null, null, null, null, null, null, v, null, null
                ));
            }
        }

        rows.add(BankingRow.total("pdc:total", new Object[]{
            "PROJECTED BANK BALANCE (Current \u20B9 " + fmt(curBal) + " + PDC Dr - PDC Cr)",
            "TOTAL PDCS: " + (pdc != null ? pdc.totalPdcCount() : 0),
            pdc != null && pdc.asOfDate() != null ? pdc.asOfDate().toString() : "-",
            fmt(pdcDr),
            fmt(pdcCr),
            "\u20B9 " + fmt(projBal)
        }, false));

        String summary = "Current Books: \u20B9 " + fmt(curBal)
            + " | Pending PDC Dr: \u20B9 " + fmt(pdcDr)
            + " | Pending PDC Cr: \u20B9 " + fmt(pdcCr)
            + " | Projected Balance: \u20B9 " + fmt(projBal);
        return new BankingTable(BRS_HEADERS, rows, summary, "Loaded Post-Dated Summary");
    }

    // =========================================================================
    // 5. Docs-by-Ira OCR Document Staging Workbench
    // =========================================================================

    public static BankingTable renderOcrStagingQueue(List<BankingDtos.OcrStagedDocumentDto> docs) {
        List<BankingRow> rows = new ArrayList<>();
        boolean extEnabled = docs != null && docs.stream().anyMatch(BankingDtos.OcrStagedDocumentDto::externalOcrConnectorEnabled);
        rows.add(BankingRow.section(
            "ocr:posture",
            extEnabled
                ? "OCR Mode: Outbound OCR Connector ENABLED (Egress Allowlisted)"
                : "OCR Mode: Offline Local Staging (Outbound OCR Connector Disabled)",
            "[Alt+A] Stage Document | [Enter] Review/Edit",
            "[Alt+V] Convert (DRAFT/POSTED) | [Alt+X] Reject"
        ));

        BigDecimal sumTotal = ZERO;
        int duplicateCount = 0;
        if (docs == null || docs.isEmpty()) {
            rows.add(BankingRow.section("ocr:empty", "No OCR documents staged yet — press [Alt+A] to stage", "-", "-"));
        } else {
            for (BankingDtos.OcrStagedDocumentDto d : docs) {
                sumTotal = sumTotal.add(parseDec(d.totalAmount()));
                if (d.duplicateWarning()) {
                    duplicateCount++;
                }
                String docCode = d.id() != null ? d.id().toString().substring(0, 8) : "DOC";
                String supplierInfo = nonNull(d.fileName()) + " | " + nonNull(d.supplierName())
                    + (nonNull(d.supplierGstin()).isEmpty() ? "" : " (" + d.supplierGstin() + (d.gstinValid() ? "" : " INVALID") + ")");
                String invInfo = nonNull(d.invoiceNumber())
                    + (d.invoiceDate() != null ? " / " + d.invoiceDate() : "");
                String gstSplit = "Lines:" + d.lineItems().size()
                    + " | Tax:\u20B9" + fmt(d.taxAmount())
                    + " (C:" + fmt(d.cgstAmount()) + " S:" + fmt(d.sgstAmount()) + " I:" + fmt(d.igstAmount()) + ")";
                String confStatus = nonNull(d.confidencePct()) + "% | " + nonNull(d.reviewStatus())
                    + (d.duplicateWarning() ? " [DUPLICATE!]" : "")
                    + (nonNull(d.conversionMode()).isEmpty() ? "" : " [" + d.conversionMode() + "]");
                rows.add(new BankingRow(
                    "ocr:" + d.id(), RowKind.DATA,
                    new Object[]{docCode, supplierInfo, invInfo, gstSplit, confStatus, fmt(d.totalAmount())},
                    null, null, null, null, null, null, d.promotedJournalId(), d.convertedVoucherId(), d.id(), null,
                    false, d.duplicateWarning() || !d.gstinValid(),
                    null, null, null, null, null, null, null, null, d, null
                ));
            }
        }
        rows.add(BankingRow.total("ocr:total", new Object[]{
            "TOTAL STAGED OCR DOCUMENTS: " + (docs == null ? 0 : docs.size()),
            "DUPLICATE ALERTS: " + duplicateCount,
            "-", "-", "EXACT BIGDECIMAL", fmt(sumTotal)
        }, duplicateCount > 0));
        String summary = "OCR Queue: " + (docs == null ? 0 : docs.size())
            + " docs | Duplicates: " + duplicateCount
            + " | Total: \u20B9 " + fmt(sumTotal)
            + " | Mode: " + (extEnabled ? "CONNECTOR_ENABLED" : "OFFLINE_AIRGAPPED");
        return new BankingTable(OCR_HEADERS, rows, summary, "Loaded OCR Document Staging Queue");
    }

    // =========================================================================
    // 6. SUPER_ADMIN Connected Portals & Connected Banking Vault
    // =========================================================================

    public static BankingTable renderSuperAdminDenied() {
        List<BankingRow> rows = List.of(
            BankingRow.alert("vault:403", new Object[]{
                "403 MC-SUPER-ADMIN-REQUIRED",
                "RBAC ISOLATION GUARD",
                "Connected Portals & Banking Vault",
                "SUPER_ADMIN ONLY",
                "Access Denied",
                "Zero Vault API Calls Executed"
            })
        );
        return new BankingTable(
            GOV_VAULT_HEADERS,
            rows,
            "403 Access Denied — Installation SUPER_ADMIN designation required",
            "Blocked non-SUPER_ADMIN access to Connected Portals Vault"
        );
    }

    public static BankingTable renderGovernmentVault(
        List<GovernmentVaultDtos.GovernmentIntegrationProfileDto> profiles,
        GovernmentVaultDtos.GovernmentInterfaceInventoryResponse inventory,
        GovernmentVaultDtos.OutboundConnectorStatusResponse spiStatus,
        String activeTab,
        String stepUpCountdownText,
        List<GovernmentVaultDtos.ProfileAuditEntryDto> auditEntries,
        List<BankingDtos.ConnectedBankStagingDto> bankStaging
    ) {
        List<BankingRow> rows = new ArrayList<>();
        String tab = activeTab == null || activeTab.isBlank() ? "PROFILES" : activeTab.toUpperCase(Locale.ROOT);
        String spiBanner = spiStatus == null
            ? "Outbound Connector SPI: Disabled by Default (Air-Gapped)"
            : ("SPI: " + (spiStatus.connectorSpiEnabled() ? "ENABLED" : "AIR-GAPPED (DISABLED)")
                + " | Allowlist: " + spiStatus.egressHostnameAllowlist().size() + " host(s)"
                + " | Connectors: " + spiStatus.connectors().size());
        String stepUpBanner = stepUpCountdownText == null || stepUpCountdownText.isBlank()
            ? "Step-Up Proof: Not Verified (5-min password prompt on write)"
            : stepUpCountdownText;

        rows.add(BankingRow.section("vault:hdr", "SUPER_ADMIN CONNECTED PORTALS & BANKING VAULT [" + tab + "]", spiBanner, stepUpBanner));

        if ("INVENTORY".equals(tab)) {
            List<GovernmentVaultDtos.CapabilityInventoryRowDto> caps = inventory != null
                ? inventory.capabilities() : List.of();
            for (GovernmentVaultDtos.CapabilityInventoryRowDto c : caps) {
                rows.add(new BankingRow(
                    "cap:" + c.draftCapabilityId(), RowKind.DATA,
                    new Object[]{
                        nonNull(c.draftCapabilityId()),
                        nonNull(c.capabilityFamily()),
                        nonNull(c.operationScope()),
                        nonNull(c.channelClass()),
                        nonNull(c.authProfileRef()),
                        nonNull(c.moneycraftImplementationStatus()) + " (" + nonNull(c.verificationStatus()) + ")"
                    },
                    null, null, null, null, null, null, null, null, null, null,
                    false, false, null, null, null, null, null, null, null, null, null, null
                ));
            }
            rows.add(BankingRow.total("vault:inv-total", new Object[]{
                "TOTAL RECONCILED INTERFACE CAPABILITIES: " + caps.size(),
                "GOV-D01..39 + 5 CONNECTED BANKS", "-", "-",
                "PROVIDERS: " + (inventory != null ? inventory.providers().size() : 0),
                spiBanner
            }, false));
        } else if ("AUDIT".equals(tab)) {
            if (auditEntries == null || auditEntries.isEmpty()) {
                rows.add(BankingRow.section("vault:audit-empty", "Select a Profile and click Audit History to inspect secret-free events", "-", "-"));
            } else {
                for (GovernmentVaultDtos.ProfileAuditEntryDto a : auditEntries) {
                    rows.add(new BankingRow(
                        "vaudit:" + a.eventId(), RowKind.DATA,
                        new Object[]{
                            nonNull(a.action()) + " (rev " + nonNull(a.revision()) + ")",
                            nonNull(a.actor()) + " [" + nonNull(a.actorKind()) + "]",
                            nonNull(a.detail()),
                            a.timestamp() != null ? a.timestamp().toString() : "-",
                            nonNull(a.reason()),
                            nonNull(a.result()) + " | corr:" + nonNull(a.correlationId())
                        },
                        null, null, null, null, null, null, null, null, null, null,
                        false, !"SUCCEEDED".equalsIgnoreCase(a.result()),
                        null, null, null, null, null, null, null, null, null, null
                    ));
                }
            }
        } else if ("CONNECTED_STAGING".equals(tab)) {
            if (bankStaging == null || bankStaging.isEmpty()) {
                rows.add(BankingRow.section("vault:stg-empty", "No Connected Banking Statement Pulls or Payout Instructions staged yet", "-", "-"));
            } else {
                for (BankingDtos.ConnectedBankStagingDto s : bankStaging) {
                    rows.add(new BankingRow(
                        "cbstg:" + s.id(), RowKind.DATA,
                        new Object[]{
                            nonNull(s.providerCode()) + " / " + nonNull(s.operationType()),
                            nonNull(s.bankLedgerName()),
                            nonNull(s.beneficiaryName()) + " (" + nonNull(s.beneficiaryAccountMasked()) + " " + nonNull(s.beneficiaryIfsc()) + ")",
                            nonNull(s.transferMode()) + " | \u20B9 " + fmt(s.amount()),
                            nonNull(s.externalReference()),
                            nonNull(s.status()) + " — " + nonNull(s.sanitisedNote())
                        },
                        s.bankLedgerId(), null, null, null, null, null, s.journalId(), s.journalId(), null, s.govProfileId(),
                        false, "FAILED".equalsIgnoreCase(s.status()),
                        null, null, null, null, null, null, null, null, null, null
                    ));
                }
            }
        } else {
            // PROFILES tab (default)
            if (profiles == null || profiles.isEmpty()) {
                rows.add(BankingRow.section("vault:prof-empty", "No Integration Profiles configured yet — press [Alt+A] to create draft", "-", "-"));
            } else {
                for (GovernmentVaultDtos.GovernmentIntegrationProfileDto p : profiles) {
                    String mappedBank = p.mappedBankLedgerId() != null
                        ? " | Bank: " + nonNull(p.mappedBankLedgerName()) : "";
                    String probeStatus = p.lastValidation() != null
                        ? "Probe:" + nonNull(p.lastValidation().status()) : "NOT_VALIDATED";
                    rows.add(new BankingRow(
                        "prof:" + p.id(), RowKind.DATA,
                        new Object[]{
                            nonNull(p.profileCode()) + " — " + nonNull(p.profileName()),
                            nonNull(p.providerCode()) + " [" + nonNull(p.domainCategory()) + "]",
                            String.join(", ", p.allowedOperationIds()) + mappedBank,
                            nonNull(p.environment()) + " / " + nonNull(p.endpointProfileId()),
                            nonNull(p.registrationRef()) + " | " + nonNull(p.credentialRevision()),
                            nonNull(p.status()) + " | " + probeStatus + " (rev " + nonNull(p.revision()) + ")"
                        },
                        p.mappedBankLedgerId(), null, null, null, null, null, null, null, null, p.id(),
                        false, "DISABLED".equalsIgnoreCase(p.status()),
                        null, null, null, null, null, null, null, null, null, p
                    ));
                }
            }
            if (spiStatus != null && !spiStatus.connectors().isEmpty()) {
                rows.add(BankingRow.section(
                    "vault:spi-hdr",
                    "OUTBOUND CONNECTOR SPI ALLOWLIST (" + spiStatus.airGapPosture() + ")",
                    "APPROVED HOSTNAMES",
                    "EGRESS STATUS"
                ));
                for (GovernmentVaultDtos.OutboundConnectorStatusItemDto c : spiStatus.connectors()) {
                    rows.add(new BankingRow(
                        "spi:" + c.connectorCode(), RowKind.SUBTOTAL,
                        new Object[]{
                            nonNull(c.connectorCode()),
                            nonNull(c.category()),
                            nonNull(c.displayName()),
                            String.join(", ", c.approvedHostnames()),
                            "TLS 1.3 HTTPS ALLOWLIST",
                            c.enabled() ? "ENABLED" : "DISABLED (AIR-GAPPED)"
                        },
                        null, null, null, null, null, null, null, null, null, null,
                        false, false, null, null, null, null, null, null, null, null, null, null
                    ));
                }
            }
        }

        String summary = "Vault [" + tab + "] | Profiles: " + (profiles == null ? 0 : profiles.size())
            + " | " + spiBanner + " | " + stepUpBanner;
        return new BankingTable(GOV_VAULT_HEADERS, rows, summary, "Loaded SUPER_ADMIN Connected Portals Vault");
    }

    public static BigDecimal parseDec(String raw) {
        if (raw == null || raw.isBlank()) {
            return ZERO;
        }
        try {
            return new BigDecimal(raw.replace("\u20B9", "").replace(",", "").trim())
                .setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException ex) {
            return ZERO;
        }
    }

    public static String fmt(String raw) {
        return parseDec(raw).toPlainString();
    }

    public static String fmt(BigDecimal value) {
        return (value == null ? ZERO : value.setScale(2, RoundingMode.HALF_UP)).toPlainString();
    }

    private static String nonNull(String raw) {
        return raw == null ? "" : raw.trim();
    }
}
