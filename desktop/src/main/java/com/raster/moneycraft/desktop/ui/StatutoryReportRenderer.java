package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.StatutoryDtos;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Strongly-typed multi-row table renderer for ALL Wave 6 Statutory Compliance &amp; Audit routes
 * ({@code GAP-W6-SWG-001}..{@code GAP-W6-SWG-010}):
 * GSTR-1 (all 12 sections), GST Uncertain Transactions, GSTR-2B Reconciliation, Rel 7.2 IMS
 * Workbench (Default / Recon / Action / Books Views), GSTR-3B (Tables 3.1/3.2/4/5/6.1 Rule 88A),
 * One-Click GSTR-9 (Parts II–VI + Variance), e-Invoice Register (30-Day Window), e-Way Bill
 * Register, TDS Form 26Q / TCS Form 27EQ / Challan ITNS 281 / Outstandings, 18-Entity MCA Edit Log
 * Explorer, and MC-AUDIT-2 Cryptographic Hash-Chain Verifier + Read-Only Forensic Event Viewer.
 *
 * <p>Uses {@link BigDecimal} exclusively (zero {@code float}/{@code double} arithmetic).
 */
public final class StatutoryReportRenderer {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private StatutoryReportRenderer() {
    }

    public enum RowKind {
        SECTION_HEADER,
        DATA,
        SUBTOTAL,
        TOTAL,
        ALERT
    }

    public record StatutoryRow(
        String rowKey,
        RowKind kind,
        Object[] cells,
        UUID voucherId,
        UUID entityId,
        String entityType,
        String entityLabel,
        UUID imsInvoiceId,
        UUID gstr2bEntryId,
        UUID tdsChallanId,
        UUID tdsDeductionId,
        boolean selectable,
        boolean alertHighlight,
        StatutoryDtos.UncertainTransactionDto uncertainRef,
        StatutoryDtos.ImsInvoiceDto imsRef,
        StatutoryDtos.Gstr2bReconciliationRowDto gstr2bRef,
        StatutoryDtos.EinvoiceRegisterRowDto einvoiceRef,
        StatutoryDtos.EwayBillRegisterRowDto ewayBillRef,
        StatutoryDtos.TdsChallanDto challanRef,
        StatutoryDtos.TdsDeductionRowDto deductionRef
    ) {
        public static StatutoryRow section(String key, String col0, String col1, String col2) {
            return new StatutoryRow(
                key, RowKind.SECTION_HEADER,
                new Object[]{col0, col1, col2, "", "", ""},
                null, null, null, null, null, null, null, null,
                false, false, null, null, null, null, null, null, null
            );
        }

        public static StatutoryRow total(String key, Object[] cells) {
            return new StatutoryRow(
                key, RowKind.TOTAL, cells,
                null, null, null, null, null, null, null, null,
                false, false, null, null, null, null, null, null, null
            );
        }

        public static StatutoryRow alert(String key, Object[] cells) {
            return new StatutoryRow(
                key, RowKind.ALERT, cells,
                null, null, null, null, null, null, null, null,
                false, true, null, null, null, null, null, null, null
            );
        }

        public static StatutoryRow data(String key, Object[] cells, UUID voucherId) {
            return new StatutoryRow(
                key, RowKind.DATA, cells,
                voucherId, null, null, null, null, null, null, null,
                false, false, null, null, null, null, null, null, null
            );
        }
    }

    public record StatutoryTable(
        String[] headers,
        List<StatutoryRow> rows,
        String summaryText,
        boolean hasAlert,
        String alertBannerText
    ) {
        public StatutoryTable {
            rows = rows == null ? List.of() : List.copyOf(rows);
        }
    }

    // =========================================================================
    // 1. Form GSTR-1 (All 12 Sections + Phase III HSN + Table 13 Doc Summary)
    // =========================================================================

    public static StatutoryTable renderGstr1(
        StatutoryDtos.Gstr1ReportDto report,
        String sectionFilter
    ) {
        String[] headers = {
            "GSTR-1 Table / Section", "Recipient GSTIN / HSN", "Return Period",
            "Taxable Value (\u20B9)", "IGST + CGST + SGST (\u20B9)", "Invoice Total (\u20B9)"
        };
        if (report == null) {
            return new StatutoryTable(headers, List.of(), "No GSTR-1 data loaded.", false, null);
        }
        String filter = sectionFilter == null || sectionFilter.isBlank()
            ? "ALL" : sectionFilter.trim().toUpperCase(Locale.ROOT);
        String period = fmtDate(report.fromDate()) + " .. " + fmtDate(report.toDate());
        List<StatutoryRow> rows = new ArrayList<>();

        if (report.uncertainCount() > 0) {
            rows.add(StatutoryRow.alert(
                "GSTR1:UNCERTAIN_ALERT",
                new Object[]{
                    "\u26A0 UNCERTAIN TRANSACTIONS (" + report.uncertainCount() + ") — Press [Ctrl+J] to Resolve",
                    nonNull(report.gstin()), period, "EXCLUDED", "ACTION NEEDED", "Ctrl+J"
                }
            ));
        }

        if ("ALL".equals(filter) || "B2B".equals(filter)) {
            rows.add(StatutoryRow.section("GSTR1:HDR:B2B", "Table 4 — B2B Supplies (" + report.b2b().size() + ")", "Registered Recipients", period));
            for (StatutoryDtos.Gstr1B2bRowDto r : report.b2b()) {
                BigDecimal tax = sum(r.igstAmount(), r.cgstAmount(), r.sgstAmount(), r.cessAmount());
                rows.add(StatutoryRow.data(
                    "GSTR1:B2B:" + r.voucherId() + ":" + r.invoiceNumber(),
                    new Object[]{
                        "B2B " + nonNull(r.invoiceNumber()) + " — " + nonNull(r.partyName()),
                        nonNull(r.partyGstin()) + " (POS " + nonNull(r.placeOfSupply()) + ")",
                        fmtDate(r.invoiceDate()) + " @ " + fmtPct(r.gstRatePct()),
                        fmt(r.taxableValue()),
                        fmt(tax),
                        fmt(r.invoiceValue())
                    },
                    r.voucherId()
                ));
            }
        }

        if ("ALL".equals(filter) || "B2CL".equals(filter)) {
            rows.add(StatutoryRow.section("GSTR1:HDR:B2CL", "Table 5 — B2CL Large Inter-State (" + report.b2cl().size() + ")", "Unregistered > Threshold", period));
            for (StatutoryDtos.Gstr1B2clRowDto r : report.b2cl()) {
                BigDecimal tax = sum(r.igstAmount(), r.cessAmount());
                rows.add(StatutoryRow.data(
                    "GSTR1:B2CL:" + r.voucherId() + ":" + r.invoiceNumber(),
                    new Object[]{
                        "B2CL " + nonNull(r.invoiceNumber()),
                        "POS " + nonNull(r.placeOfSupply()),
                        fmtDate(r.invoiceDate()) + " @ " + fmtPct(r.gstRatePct()),
                        fmt(r.taxableValue()),
                        fmt(tax),
                        fmt(r.invoiceValue())
                    },
                    r.voucherId()
                ));
            }
        }

        if ("ALL".equals(filter) || "B2CS".equals(filter)) {
            rows.add(StatutoryRow.section("GSTR1:HDR:B2CS", "Table 7 — B2CS Small Supplies (" + report.b2cs().size() + ")", "Aggregated by POS & Rate", period));
            int idx = 0;
            for (StatutoryDtos.Gstr1B2csRowDto r : report.b2cs()) {
                BigDecimal tax = sum(r.igstAmount(), r.cgstAmount(), r.sgstAmount(), r.cessAmount());
                BigDecimal inv = sum(r.taxableValue(), tax);
                rows.add(StatutoryRow.data(
                    "GSTR1:B2CS:" + (idx++),
                    new Object[]{
                        "B2CS " + nonNull(r.supplyType()),
                        "POS " + nonNull(r.placeOfSupply()) + " @ " + fmtPct(r.gstRatePct()),
                        period,
                        fmt(r.taxableValue()),
                        fmt(tax),
                        fmt(inv)
                    },
                    null
                ));
            }
        }

        if ("ALL".equals(filter) || "CDNR".equals(filter)) {
            rows.add(StatutoryRow.section("GSTR1:HDR:CDNR", "Table 9B — CDNR Credit/Debit Notes (" + report.cdnr().size() + ")", "Registered Parties", period));
            for (StatutoryDtos.Gstr1CdnrRowDto r : report.cdnr()) {
                BigDecimal tax = sum(r.igstAmount(), r.cgstAmount(), r.sgstAmount(), r.cessAmount());
                rows.add(StatutoryRow.data(
                    "GSTR1:CDNR:" + r.voucherId() + ":" + r.noteNumber(),
                    new Object[]{
                        "CDNR [" + nonNull(r.noteType()) + "] " + nonNull(r.noteNumber()) + " — " + nonNull(r.partyName()),
                        nonNull(r.partyGstin()) + (r.originalInvoiceNumber() != null ? " (Orig " + r.originalInvoiceNumber() + ")" : ""),
                        fmtDate(r.noteDate()),
                        fmt(r.taxableValue()),
                        fmt(tax),
                        fmt(r.noteValue())
                    },
                    r.voucherId()
                ));
            }
        }

        if ("ALL".equals(filter) || "CDNUR".equals(filter)) {
            rows.add(StatutoryRow.section("GSTR1:HDR:CDNUR", "Table 9B — CDNUR Unregistered Notes (" + report.cdnur().size() + ")", "B2CL / Export Only", period));
            for (StatutoryDtos.Gstr1CdnrRowDto r : report.cdnur()) {
                BigDecimal tax = sum(r.igstAmount(), r.cgstAmount(), r.sgstAmount(), r.cessAmount());
                rows.add(StatutoryRow.data(
                    "GSTR1:CDNUR:" + r.voucherId() + ":" + r.noteNumber(),
                    new Object[]{
                        "CDNUR [" + nonNull(r.noteType()) + "] " + nonNull(r.noteNumber()),
                        "POS " + nonNull(r.placeOfSupply()),
                        fmtDate(r.noteDate()),
                        fmt(r.taxableValue()),
                        fmt(tax),
                        fmt(r.noteValue())
                    },
                    r.voucherId()
                ));
            }
        }

        if ("ALL".equals(filter) || "EXP".equals(filter)) {
            rows.add(StatutoryRow.section("GSTR1:HDR:EXP", "Table 6A — Exports (" + report.exp().size() + ")", "WPAY / WOPAY LUT", period));
            for (StatutoryDtos.Gstr1ExportRowDto r : report.exp()) {
                BigDecimal tax = sum(r.igstAmount(), r.cessAmount());
                String portInfo = (r.portCode() != null ? r.portCode() : "-")
                    + (r.shippingBillNo() != null ? " / SB " + r.shippingBillNo() : "");
                rows.add(StatutoryRow.data(
                    "GSTR1:EXP:" + r.voucherId() + ":" + r.invoiceNumber(),
                    new Object[]{
                        "EXP [" + nonNull(r.exportType()) + "] " + nonNull(r.invoiceNumber()),
                        portInfo,
                        fmtDate(r.invoiceDate()),
                        fmt(r.taxableValue()),
                        fmt(tax),
                        fmt(r.invoiceValue())
                    },
                    r.voucherId()
                ));
            }
        }

        if ("ALL".equals(filter) || "AT".equals(filter)) {
            rows.add(StatutoryRow.section("GSTR1:HDR:AT", "Table 11A — Advances Received (" + report.at().size() + ")", "Tax Liability on Advances", period));
            int idx = 0;
            for (StatutoryDtos.Gstr1AdvanceRowDto r : report.at()) {
                BigDecimal tax = sum(r.igstAmount(), r.cgstAmount(), r.sgstAmount(), r.cessAmount());
                rows.add(StatutoryRow.data(
                    "GSTR1:AT:" + (idx++),
                    new Object[]{
                        "AT " + nonNull(r.supplyType()),
                        "POS " + nonNull(r.placeOfSupply()) + " @ " + fmtPct(r.gstRatePct()),
                        period,
                        fmt(r.advanceAmount()),
                        fmt(tax),
                        fmt(sum(r.advanceAmount(), tax))
                    },
                    null
                ));
            }
        }

        if ("ALL".equals(filter) || "ATADJ".equals(filter)) {
            rows.add(StatutoryRow.section("GSTR1:HDR:ATADJ", "Table 11B — Advance Adjustments (" + report.atadj().size() + ")", "Adjusted Advances", period));
            int idx = 0;
            for (StatutoryDtos.Gstr1AdvanceRowDto r : report.atadj()) {
                BigDecimal tax = sum(r.igstAmount(), r.cgstAmount(), r.sgstAmount(), r.cessAmount());
                rows.add(StatutoryRow.data(
                    "GSTR1:ATADJ:" + (idx++),
                    new Object[]{
                        "ATADJ " + nonNull(r.supplyType()),
                        "POS " + nonNull(r.placeOfSupply()) + " @ " + fmtPct(r.gstRatePct()),
                        period,
                        fmt(r.advanceAmount()),
                        fmt(tax),
                        fmt(sum(r.advanceAmount(), tax))
                    },
                    null
                ));
            }
        }

        if ("ALL".equals(filter) || "EXEMPT".equals(filter)) {
            rows.add(StatutoryRow.section("GSTR1:HDR:EXEMPT", "Table 8 — Nil / Exempt / Non-GST (" + report.exempt().size() + ")", "Outward Non-Taxable", period));
            int idx = 0;
            for (StatutoryDtos.Gstr1ExemptSummaryRowDto r : report.exempt()) {
                BigDecimal total = sum(r.nilRatedAmount(), r.exemptedAmount(), r.nonGstAmount());
                rows.add(StatutoryRow.data(
                    "GSTR1:EXEMPT:" + (idx++),
                    new Object[]{
                        "Table 8 — " + nonNull(r.supplyCategory()),
                        "Nil: " + fmt(r.nilRatedAmount()) + " | Exempt: " + fmt(r.exemptedAmount()),
                        "Non-GST: " + fmt(r.nonGstAmount()),
                        fmt(total),
                        "0.00",
                        fmt(total)
                    },
                    null
                ));
            }
        }

        if ("ALL".equals(filter) || "HSN_B2B".equals(filter) || "HSN".equals(filter)) {
            rows.add(StatutoryRow.section("GSTR1:HDR:HSN_B2B", "Table 12 — Phase III HSN B2B (" + report.hsnB2b().size() + ")", "HSN / UQC / Qty", period));
            int idx = 0;
            for (StatutoryDtos.Gstr1HsnSummaryRowDto r : report.hsnB2b()) {
                BigDecimal tax = sum(r.igstAmount(), r.cgstAmount(), r.sgstAmount(), r.cessAmount());
                BigDecimal qty = r.totalQuantity() != null ? r.totalQuantity() : r.totalQty();
                String uqc = r.uqcCode() != null && !r.uqcCode().isBlank() ? r.uqcCode() : nonNull(r.uqc());
                rows.add(StatutoryRow.data(
                    "GSTR1:HSN_B2B:" + (idx++),
                    new Object[]{
                        "HSN B2B " + nonNull(r.hsnSacCode()) + " — " + nonNull(r.description()),
                        uqc + " | Qty " + fmtQty(qty) + " @ " + fmtPct(r.gstRatePct()),
                        period,
                        fmt(r.taxableValue()),
                        fmt(tax),
                        fmt(r.totalValue() != null ? r.totalValue() : sum(r.taxableValue(), tax))
                    },
                    null
                ));
            }
        }

        if ("ALL".equals(filter) || "HSN_B2C".equals(filter) || "HSN".equals(filter)) {
            rows.add(StatutoryRow.section("GSTR1:HDR:HSN_B2C", "Table 12 — Phase III HSN B2C (" + report.hsnB2c().size() + ")", "HSN / UQC / Qty", period));
            int idx = 0;
            for (StatutoryDtos.Gstr1HsnSummaryRowDto r : report.hsnB2c()) {
                BigDecimal tax = sum(r.igstAmount(), r.cgstAmount(), r.sgstAmount(), r.cessAmount());
                BigDecimal qty = r.totalQuantity() != null ? r.totalQuantity() : r.totalQty();
                String uqc = r.uqcCode() != null && !r.uqcCode().isBlank() ? r.uqcCode() : nonNull(r.uqc());
                rows.add(StatutoryRow.data(
                    "GSTR1:HSN_B2C:" + (idx++),
                    new Object[]{
                        "HSN B2C " + nonNull(r.hsnSacCode()) + " — " + nonNull(r.description()),
                        uqc + " | Qty " + fmtQty(qty) + " @ " + fmtPct(r.gstRatePct()),
                        period,
                        fmt(r.taxableValue()),
                        fmt(tax),
                        fmt(r.totalValue() != null ? r.totalValue() : sum(r.taxableValue(), tax))
                    },
                    null
                ));
            }
        }

        if ("ALL".equals(filter) || "DOC_SUMMARY".equals(filter)) {
            rows.add(StatutoryRow.section("GSTR1:HDR:DOC", "Table 13 — Document Summary (" + report.documentSummary().size() + ")", "Natural Numeric Range", period));
            int idx = 0;
            for (StatutoryDtos.Gstr1DocSummaryRowDto r : report.documentSummary()) {
                rows.add(StatutoryRow.data(
                    "GSTR1:DOC:" + (idx++),
                    new Object[]{
                        nonNull(r.documentNature()) + " (" + nonNull(r.voucherTypeName()) + ")",
                        "From " + nonNull(r.serialFrom()) + " To " + nonNull(r.serialTo()),
                        "Total: " + r.totalCount() + " | Cancelled: " + r.cancelledCount() + " | Unused: " + r.unusedCount(),
                        String.valueOf(r.totalCount()),
                        String.valueOf(r.cancelledCount()),
                        "Net Issued: " + r.netIssuedCount()
                    },
                    null
                ));
            }
        }

        BigDecimal totalInv = sum(report.totalTaxableValue(), report.totalTax());
        rows.add(StatutoryRow.total(
            "GSTR1:TOTAL",
            new Object[]{
                "TOTAL GSTR-1 OUTWARD SUPPLIES",
                "GSTIN: " + nonNull(report.gstin()),
                period,
                fmt(report.totalTaxableValue()),
                fmt(report.totalTax()),
                fmt(totalInv)
            }
        ));

        String summary = "GSTR-1 | GSTIN " + nonNull(report.gstin())
            + " | Taxable \u20B9 " + fmt(report.totalTaxableValue())
            + " | IGST \u20B9 " + fmt(report.totalIgst())
            + " | CGST \u20B9 " + fmt(report.totalCgst())
            + " | SGST \u20B9 " + fmt(report.totalSgst())
            + " | Cess \u20B9 " + fmt(report.totalCess())
            + " | Total Tax \u20B9 " + fmt(report.totalTax())
            + " | Uncertain: " + report.uncertainCount() + " [Ctrl+J]";

        return new StatutoryTable(
            headers, rows, summary,
            report.uncertainCount() > 0,
            report.uncertainCount() > 0
                ? report.uncertainCount() + " GST Uncertain Transaction(s) excluded from return — press Ctrl+J to resolve."
                : null
        );
    }

    // =========================================================================
    // 2. GST Uncertain Transactions (`Ctrl+J`, Resolve, Accept Conflict)
    // =========================================================================

    public static StatutoryTable renderGstUncertain(
        List<StatutoryDtos.UncertainTransactionDto> items,
        LocalDate from,
        LocalDate to
    ) {
        String[] headers = {
            "Voucher No / Type", "Party & GSTIN", "Exception Category",
            "Taxable Value (\u20B9)", "Computed vs Booked Tax (\u20B9)", "Delta / Status"
        };
        List<StatutoryDtos.UncertainTransactionDto> safe = items == null ? List.of() : items;
        List<StatutoryRow> rows = new ArrayList<>();
        BigDecimal totalTaxable = ZERO;
        BigDecimal totalDiff = ZERO;
        int unresolved = 0;

        for (StatutoryDtos.UncertainTransactionDto u : safe) {
            totalTaxable = totalTaxable.add(nz(u.taxableAmount()));
            totalDiff = totalDiff.add(nz(u.differenceAmount()));
            if (!u.conflictAccepted()) {
                unresolved++;
            }
            String code = u.exceptionCode() != null && !u.exceptionCode().isBlank()
                ? u.exceptionCode() : nonNull(u.uncertainReasonCode());
            String status = u.conflictAccepted()
                ? "ACCEPTED (" + nonNull(u.acceptedReason()) + ")"
                : "\u26A0 UNRESOLVED (\u0394 " + fmt(u.differenceAmount()) + ")";
            rows.add(new StatutoryRow(
                "UNCERTAIN:" + u.voucherId(),
                u.conflictAccepted() ? RowKind.DATA : RowKind.ALERT,
                new Object[]{
                    nonNull(u.voucherTypeName()) + " #" + nonNull(u.voucherNumber()) + " (" + fmtDate(u.voucherDate()) + ")",
                    nonNull(u.partyName()) + (u.partyGstin() != null ? " [" + u.partyGstin() + "]" : " [NO GSTIN]"),
                    code + (u.exceptionReason() != null ? " — " + u.exceptionReason() : ""),
                    fmt(u.taxableAmount()),
                    fmt(u.computedTaxAmount()) + " / " + fmt(u.bookedTaxAmount()),
                    status
                },
                u.voucherId(), u.voucherId(), "VOUCHER", nonNull(u.voucherNumber()),
                null, null, null, null,
                false, !u.conflictAccepted(),
                u, null, null, null, null, null, null
            ));
        }

        String summary = "GST Uncertain Transactions (" + fmtDate(from) + " .. " + fmtDate(to) + ")"
            + " | Total: " + safe.size() + " | Unresolved: " + unresolved
            + " | Taxable \u20B9 " + fmt(totalTaxable) + " | Net Delta \u20B9 " + fmt(totalDiff)
            + " | [Enter/Alt+S] Resolve | [Alt+A] Accept Conflict";
        return new StatutoryTable(headers, rows, summary, unresolved > 0, null);
    }

    // =========================================================================
    // 3. Form GSTR-2B Reconciliation Workbench (4-Status + Tolerance)
    // =========================================================================

    public static StatutoryTable renderGstr2b(
        StatutoryDtos.Gstr2bReconciliationResponseDto recon,
        String statusFilter
    ) {
        String[] headers = {
            "Supplier GSTIN / Legal Name", "Supplier Invoice No.", "Invoice Date",
            "Taxable Value (\u20B9)", "Eligible ITC (\u20B9)", "IMS Action (Accept/Reject/Pending)"
        };
        if (recon == null) {
            return new StatutoryTable(headers, List.of(), "No GSTR-2B reconciliation imported yet. Press [Alt+O] to import GSTR-2B JSON.", false, null);
        }
        String filter = statusFilter == null || statusFilter.isBlank()
            ? "ALL" : statusFilter.trim().toUpperCase(Locale.ROOT);
        List<StatutoryRow> rows = new ArrayList<>();
        StatutoryDtos.Gstr2bReconciliationSummaryDto s = recon.summary();

        if (s != null) {
            rows.add(StatutoryRow.section(
                "GSTR2B:KPI",
                "GSTR-2B Recon (" + nonNull(recon.returnPeriod()) + ") | Tolerance \u20B9 " + fmt(recon.toleranceAmount()),
                "Matched: " + s.matchedCount() + " | Mismatched: " + s.mismatchedCount(),
                "Only 2B: " + s.availableOnlyIn2bCount() + " | Only Books: " + s.availableOnlyInBooksCount()
            ));
        }

        for (StatutoryDtos.Gstr2bReconciliationRowDto r : recon.rows()) {
            String st = nonNull(r.matchStatus());
            if (!"ALL".equals(filter) && !filter.equalsIgnoreCase(st)) {
                continue;
            }
            boolean isMismatchOrMissing = "MISMATCHED".equalsIgnoreCase(st)
                || "AVAILABLE_ONLY_IN_2B".equalsIgnoreCase(st)
                || "AVAILABLE_ONLY_IN_BOOKS".equalsIgnoreCase(st);
            String statusCol = st
                + (r.matchedVoucherNumber() != null ? " (Vch " + r.matchedVoucherNumber() + ")" : "")
                + (r.mismatchReason() != null && !r.mismatchReason().isBlank() ? " — " + r.mismatchReason() : "");
            String taxCol = fmt(r.portalTotalItc()) + " vs Books " + fmt(r.booksTotalItc())
                + " (\u0394 " + fmt(r.taxDifference()) + ")";
            rows.add(new StatutoryRow(
                "GSTR2B:" + (r.id() != null ? r.id() : r.invoiceNumber()),
                isMismatchOrMissing ? RowKind.ALERT : RowKind.DATA,
                new Object[]{
                    nonNull(r.supplierGstin()) + " — " + nonNull(r.supplierName()),
                    "[" + nonNull(r.docType()) + "] " + nonNull(r.invoiceNumber()),
                    fmtDate(r.invoiceDate()),
                    fmt(r.portalTaxableValue()) + " / " + fmt(r.booksTaxableValue()),
                    taxCol,
                    statusCol
                },
                r.matchedVoucherId(), null, null, nonNull(r.invoiceNumber()),
                null, r.id(), null, null,
                false, isMismatchOrMissing,
                null, null, r, null, null, null, null
            ));
        }

        if (s != null) {
            rows.add(StatutoryRow.total(
                "GSTR2B:TOTAL",
                new Object[]{
                    "TOTAL GSTR-2B RECONCILIATION (" + s.totalRows() + " rows)",
                    "GSTIN: " + nonNull(recon.gstin()),
                    nonNull(recon.returnPeriod()),
                    fmt(s.portalTotalTaxable()) + " / " + fmt(s.booksTotalTaxable()),
                    fmt(s.portalTotalItc()) + " / " + fmt(s.booksTotalItc()),
                    "Net ITC Diff: \u20B9 " + fmt(s.netItcDifference())
                }
            ));
        }

        String summary = s == null
            ? "GSTR-2B Reconciliation | Period " + nonNull(recon.returnPeriod()) + " | " + recon.rows().size() + " rows"
            : "GSTR-2B | Matched: " + s.matchedCount()
                + " | Mismatched: " + s.mismatchedCount()
                + " | Only 2B: " + s.availableOnlyIn2bCount()
                + " | Only Books: " + s.availableOnlyInBooksCount()
                + " | Portal ITC \u20B9 " + fmt(s.portalTotalItc())
                + " | Books ITC \u20B9 " + fmt(s.booksTotalItc())
                + " | Diff \u20B9 " + fmt(s.netItcDifference());
        return new StatutoryTable(headers, rows, summary, s != null && s.mismatchedCount() > 0, null);
    }

    // =========================================================================
    // 4. Rel 7.2 IMS Inward Supplies Workbench (F6 Default / F7 Recon / F8 Action / F9 Books View)
    // =========================================================================

    public static StatutoryTable renderImsInvoices(
        List<StatutoryDtos.ImsInvoiceDto> invoices,
        String viewMode,
        String sectionFilter,
        Set<String> selectedRowKeys
    ) {
        String[] headers = {
            "Supplier GSTIN / Legal Name", "Supplier Invoice No.", "Invoice Date",
            "Taxable Value (\u20B9)", "Eligible ITC (\u20B9)", "IMS Action (Accept/Reject/Pending)"
        };
        List<StatutoryDtos.ImsInvoiceDto> safe = invoices == null ? List.of() : invoices;
        String mode = viewMode == null || viewMode.isBlank() ? "DEFAULT" : viewMode.trim().toUpperCase(Locale.ROOT);
        String secFilter = sectionFilter == null || sectionFilter.isBlank() ? "ALL" : sectionFilter.trim().toUpperCase(Locale.ROOT);
        Set<String> sel = selectedRowKeys == null ? Set.of() : selectedRowKeys;

        List<StatutoryDtos.ImsInvoiceDto> filtered = new ArrayList<>();
        for (StatutoryDtos.ImsInvoiceDto inv : safe) {
            if ("ALL".equals(secFilter) || secFilter.equalsIgnoreCase(inv.resolvedSection())) {
                filtered.add(inv);
            }
        }

        Map<String, List<StatutoryDtos.ImsInvoiceDto>> grouped = new LinkedHashMap<>();
        for (StatutoryDtos.ImsInvoiceDto inv : filtered) {
            String groupKey = switch (mode) {
                case "RECON" -> nonNull(inv.matchStatus()).isBlank() ? "UNRECONCILED" : inv.matchStatus();
                case "ACTION" -> inv.resolvedAction();
                default -> inv.resolvedSection();
            };
            grouped.computeIfAbsent(groupKey, k -> new ArrayList<>()).add(inv);
        }

        List<StatutoryRow> rows = new ArrayList<>();
        BigDecimal totalTaxable = ZERO;
        BigDecimal totalPortalItc = ZERO;
        BigDecimal totalReducedItc = ZERO;

        for (Map.Entry<String, List<StatutoryDtos.ImsInvoiceDto>> entry : grouped.entrySet()) {
            rows.add(StatutoryRow.section(
                "IMS:GRP:" + mode + ":" + entry.getKey(),
                "[" + mode + " VIEW] " + entry.getKey() + " (" + entry.getValue().size() + ")",
                "Space/Ctrl+Space Select | F10 Set Action",
                "Alt+W Remarks | Shift+F9 GSTIN Lookup"
            ));
            for (StatutoryDtos.ImsInvoiceDto inv : entry.getValue()) {
                String rowKey = "IMS:" + inv.id();
                boolean checked = sel.contains(rowKey);
                BigDecimal portalItc = nz(inv.portalItcAmount());
                BigDecimal reduced = nz(inv.itcReductionAmount());
                BigDecimal netItc = portalItc.subtract(reduced).max(BigDecimal.ZERO);
                totalTaxable = totalTaxable.add(nz(inv.taxableValue()));
                totalPortalItc = totalPortalItc.add(portalItc);
                totalReducedItc = totalReducedItc.add(reduced);

                String prefix = checked ? "[\u2713] " : "[ ] ";
                String actionInfo = inv.resolvedAction()
                    + (reduced.signum() > 0 ? " (-ITC \u20B9 " + fmt(reduced) + ")" : "")
                    + (inv.excludeFromGstr3b() ? " [EXCL-3B]" : "")
                    + (inv.effectiveFilingPeriod() != null && !inv.effectiveFilingPeriod().isBlank()
                        ? " [Eff " + inv.effectiveFilingPeriod() + "]" : "")
                    + (inv.remarks() != null && !inv.remarks().isBlank() ? " — " + inv.remarks() : "");
                String itcCell = "RECON".equals(mode)
                    ? fmt(portalItc) + " vs Books " + fmt(inv.booksTaxAmount()) + " [" + nonNull(inv.matchStatus()) + "]"
                    : fmt(netItc) + (reduced.signum() > 0 ? " (Portal " + fmt(portalItc) + ")" : "");
                boolean alert = "REJECT".equalsIgnoreCase(inv.resolvedAction())
                    || "MISMATCHED".equalsIgnoreCase(inv.matchStatus());

                rows.add(new StatutoryRow(
                    rowKey,
                    alert ? RowKind.ALERT : RowKind.DATA,
                    new Object[]{
                        prefix + nonNull(inv.supplierGstin()) + " — " + nonNull(inv.supplierName()),
                        "[" + inv.resolvedSection() + "] " + nonNull(inv.invoiceNumber()),
                        fmtDate(inv.invoiceDate()) + " (" + nonNull(inv.returnPeriod()) + ")",
                        fmt(inv.taxableValue()),
                        itcCell,
                        actionInfo
                    },
                    inv.booksVoucherId(), inv.id(), "IMS_INVOICE", nonNull(inv.invoiceNumber()),
                    inv.id(), null, null, null,
                    true, alert,
                    null, inv, null, null, null, null, null
                ));
            }
        }

        rows.add(StatutoryRow.total(
            "IMS:TOTAL",
            new Object[]{
                "TOTAL IMS INWARD SUPPLIES (" + filtered.size() + " | Selected: " + sel.size() + ")",
                "View: " + mode,
                "Section: " + secFilter,
                fmt(totalTaxable),
                fmt(totalPortalItc.subtract(totalReducedItc).max(BigDecimal.ZERO)),
                "Reduced ITC: \u20B9 " + fmt(totalReducedItc)
            }
        ));

        String summary = "IMS [" + mode + "] | Invoices: " + filtered.size()
            + " | Selected: " + sel.size()
            + " | Portal ITC \u20B9 " + fmt(totalPortalItc)
            + " | ITC Reduction \u20B9 " + fmt(totalReducedItc)
            + " | [F6] Default [F7] Recon [F8] Action [F9] Books [F10] Set Action";
        return new StatutoryTable(headers, rows, summary, false, null);
    }

    public static StatutoryTable renderImsBooksView(List<StatutoryDtos.ImsBooksViewRowDto> bookRows) {
        String[] headers = {
            "Supplier GSTIN / Legal Name", "Supplier Invoice No.", "Invoice Date",
            "Taxable Value (\u20B9)", "Eligible ITC (\u20B9)", "IMS Action (Accept/Reject/Pending)"
        };
        List<StatutoryDtos.ImsBooksViewRowDto> safe = bookRows == null ? List.of() : bookRows;
        List<StatutoryRow> rows = new ArrayList<>();
        BigDecimal totalTaxable = ZERO;
        BigDecimal totalItc = ZERO;

        rows.add(StatutoryRow.section(
            "IMS:BOOKS:HDR",
            "[F9 BOOKS VIEW] Available Only in Books (" + safe.size() + ")",
            "Purchases missing from GSTN IMS Portal",
            "Press [Enter] to inspect voucher"
        ));
        for (StatutoryDtos.ImsBooksViewRowDto r : safe) {
            totalTaxable = totalTaxable.add(nz(r.taxableValue()));
            totalItc = totalItc.add(nz(r.totalTaxAmount()));
            String invNo = r.supplierInvoiceNo() != null && !r.supplierInvoiceNo().isBlank()
                ? r.supplierInvoiceNo() + " (Vch " + nonNull(r.voucherNumber()) + ")"
                : nonNull(r.voucherNumber());
            rows.add(StatutoryRow.data(
                "IMS:BOOKS:" + r.voucherId(),
                new Object[]{
                    nonNull(r.supplierGstin()) + " — " + nonNull(r.supplierName()),
                    invNo,
                    fmtDate(r.supplierInvoiceDate() != null ? r.supplierInvoiceDate() : r.voucherDate()),
                    fmt(r.taxableValue()),
                    fmt(r.totalTaxAmount()),
                    "AVAILABLE_ONLY_IN_BOOKS (" + nonNull(r.status()) + ")"
                },
                r.voucherId()
            ));
        }
        rows.add(StatutoryRow.total(
            "IMS:BOOKS:TOTAL",
            new Object[]{
                "TOTAL BOOKS-ONLY PURCHASES (" + safe.size() + ")",
                "Absent from IMS",
                "",
                fmt(totalTaxable),
                fmt(totalItc),
                "Follow Up with Supplier"
            }
        ));
        String summary = "IMS [F9 BOOKS VIEW] | Only in Books: " + safe.size()
            + " | Taxable \u20B9 " + fmt(totalTaxable) + " | Unreflected ITC \u20B9 " + fmt(totalItc);
        return new StatutoryTable(headers, rows, summary, !safe.isEmpty(), null);
    }

    // =========================================================================
    // 5. Form GSTR-3B Monthly Summary (Tables 3.1, 3.2, 4, 5, 6.1 Rule 88A)
    // =========================================================================

    public static StatutoryTable renderGstr3b(StatutoryDtos.Gstr3bReportDto report) {
        String[] headers = {
            "GSTR-3B Table Section", "Supply / ITC Nature", "Return Period",
            "Taxable Value (\u20B9)", "Integrated / Central Tax (\u20B9)", "State Tax / Net Payable (\u20B9)"
        };
        if (report == null) {
            return new StatutoryTable(headers, List.of(), "No GSTR-3B data loaded.", false, null);
        }
        String period = report.returnPeriod() != null && !report.returnPeriod().isBlank()
            ? report.returnPeriod()
            : (fmtDate(report.fromDate()) + " .. " + fmtDate(report.toDate()));
        List<StatutoryRow> rows = new ArrayList<>();

        if (report.uncertainCount() > 0) {
            rows.add(StatutoryRow.alert(
                "GSTR3B:UNCERTAIN",
                new Object[]{
                    "\u26A0 UNCERTAIN TRANSACTIONS (" + report.uncertainCount() + ") — Press [Ctrl+J]",
                    "Excluded from GSTR-3B", period, "0.00", "ACTION NEEDED", "Ctrl+J"
                }
            ));
        }

        rows.add(StatutoryRow.section("GSTR3B:HDR:31", "Table 3.1 — Outward & RCM Inward Supplies", "GSTIN " + nonNull(report.gstin()), period));
        addGstr3bBucketRow(rows, "3.1(a)", "Outward taxable supplies (other than zero/nil/exempt)", period, report.outwardTaxable());
        addGstr3bBucketRow(rows, "3.1(b)", "Outward taxable supplies (zero-rated / Exports & SEZ)", period, report.outwardZeroRated());
        addGstr3bBucketRow(rows, "3.1(c)", "Other outward supplies (Nil-rated, exempted)", period, report.outwardNilExempt());
        addGstr3bBucketRow(rows, "3.1(d)", "Inward supplies liable to Reverse Charge (RCM — Cash Only)", period, report.inwardRcm());
        addGstr3bBucketRow(rows, "3.1(e)", "Non-GST outward supplies", period, report.outwardNonGst());

        rows.add(StatutoryRow.section("GSTR3B:HDR:32", "Table 3.2 — Inter-State Unregistered / Composition / UIN", "By Place of Supply", period));
        if (report.table32InterStateUnregistered().isEmpty()) {
            rows.add(StatutoryRow.data("GSTR3B:32:EMPTY", new Object[]{"3.2", "No inter-state unregistered/composition/UIN supplies", period, "0.00", "0.00", "0.00"}, null));
        } else {
            int idx = 0;
            for (StatutoryDtos.Gstr3bTable32RowDto r : report.table32InterStateUnregistered()) {
                rows.add(StatutoryRow.data(
                    "GSTR3B:32:" + (idx++),
                    new Object[]{
                        "3.2 " + nonNull(r.recipientCategory()),
                        "POS " + nonNull(r.placeOfSupply()),
                        period,
                        fmt(r.taxableValue()),
                        "IGST " + fmt(r.igstAmount()),
                        "0.00"
                    },
                    null
                ));
            }
        }

        rows.add(StatutoryRow.section("GSTR3B:HDR:4", "Table 4 — Eligible ITC (Reconciled with IMS)", "IMS Accepted: " + report.imsAcceptedCount(), period));
        for (Map.Entry<String, StatutoryDtos.Gstr3bTaxBucketDto> entry : report.itcTable4aBreakdown().entrySet()) {
            addGstr3bBucketRow(rows, "4A " + entry.getKey(), "ITC Available — " + entry.getKey(), period, entry.getValue());
        }
        addGstr3bBucketRow(rows, "4B", "ITC Reversed (Rules 38/42/43, Sec 17(5) & IMS Reduction)", period, report.itcReversed());
        addGstr3bBucketRow(rows, "4C", "Net ITC Available (4A - 4B)", period, report.eligibleItc());

        rows.add(StatutoryRow.section("GSTR3B:HDR:5", "Table 5 — Exempt, Nil-Rated & Non-GST Inward Supplies", "Inter-State & Intra-State", period));
        StatutoryDtos.Gstr3bTable5ExemptInwardDto t5 = report.table5ExemptNilNonGst();
        if (t5 != null) {
            rows.add(StatutoryRow.data(
                "GSTR3B:5:COMP",
                new Object[]{
                    "5(a) Composition / Exempt / Nil-Rated Inward",
                    "Inter-State vs Intra-State",
                    period,
                    fmt(sum(t5.compositionExemptNilInterState(), t5.compositionExemptNilIntraState())),
                    "Inter: " + fmt(t5.compositionExemptNilInterState()),
                    "Intra: " + fmt(t5.compositionExemptNilIntraState())
                },
                null
            ));
            rows.add(StatutoryRow.data(
                "GSTR3B:5:NONGST",
                new Object[]{
                    "5(b) Non-GST Inward Supplies",
                    "Inter-State vs Intra-State",
                    period,
                    fmt(sum(t5.nonGstInterState(), t5.nonGstIntraState())),
                    "Inter: " + fmt(t5.nonGstInterState()),
                    "Intra: " + fmt(t5.nonGstIntraState())
                },
                null
            ));
        }

        rows.add(StatutoryRow.section("GSTR3B:HDR:61", "Table 6.1 — Payment of Tax (CGST Rule 88A Set-Off)", "ITC Cross-Utilization vs Cash", period));
        BigDecimal totalCash = ZERO;
        int pIdx = 0;
        for (StatutoryDtos.Gstr3bTable61TaxPaymentRowDto p : report.table61PaymentOfTax()) {
            BigDecimal itcUsed = sum(p.paidThroughIgstItc(), p.paidThroughCgstItc(), p.paidThroughSgstItc(), p.paidThroughCessItc());
            totalCash = totalCash.add(nz(p.paidInCash()));
            rows.add(StatutoryRow.data(
                "GSTR3B:61:" + (pIdx++),
                new Object[]{
                    "6.1 " + nonNull(p.taxHead()) + " (" + nonNull(p.supplyCategory()) + ")",
                    "ITC: I=" + fmt(p.paidThroughIgstItc()) + " C=" + fmt(p.paidThroughCgstItc()) + " S=" + fmt(p.paidThroughSgstItc()),
                    period,
                    "Payable: " + fmt(p.taxPayable()),
                    "Via ITC: " + fmt(itcUsed),
                    "Cash: " + fmt(p.paidInCash())
                },
                null
            ));
        }

        BigDecimal netTax = report.netTaxPayable() != null ? nz(report.netTaxPayable().totalTax()) : totalCash;
        rows.add(StatutoryRow.total(
            "GSTR3B:TOTAL",
            new Object[]{
                "NET TAX PAYABLE (GSTR-3B SUMMARY)",
                "IMS Deferred: \u20B9 " + fmt(report.imsPendingItcDeferred()) + " | Reduced: \u20B9 " + fmt(report.imsItcReductionTotal()),
                period,
                fmt(report.outwardTaxable() != null ? report.outwardTaxable().taxableValue() : ZERO),
                "Net ITC: " + fmt(report.eligibleItc() != null ? report.eligibleItc().totalTax() : ZERO),
                "Net Payable: " + fmt(netTax)
            }
        ));

        String summary = "GSTR-3B | Outward Tax \u20B9 " + fmt(report.outwardTaxable() != null ? report.outwardTaxable().totalTax() : ZERO)
            + " | RCM \u20B9 " + fmt(report.inwardRcm() != null ? report.inwardRcm().totalTax() : ZERO)
            + " | Net ITC \u20B9 " + fmt(report.eligibleItc() != null ? report.eligibleItc().totalTax() : ZERO)
            + " | Net Payable \u20B9 " + fmt(netTax)
            + " | Uncertain: " + report.uncertainCount() + " [Ctrl+J]";
        return new StatutoryTable(headers, rows, summary, report.uncertainCount() > 0, null);
    }

    private static void addGstr3bBucketRow(
        List<StatutoryRow> rows,
        String code,
        String label,
        String period,
        StatutoryDtos.Gstr3bTaxBucketDto b
    ) {
        BigDecimal taxable = b != null ? nz(b.taxableValue()) : ZERO;
        BigDecimal igst = b != null ? nz(b.igstAmount()) : ZERO;
        BigDecimal cgst = b != null ? nz(b.cgstAmount()) : ZERO;
        BigDecimal sgst = b != null ? nz(b.sgstAmount()) : ZERO;
        BigDecimal cess = b != null ? nz(b.cessAmount()) : ZERO;
        BigDecimal totalTax = b != null && b.totalTax() != null ? b.totalTax() : sum(igst, cgst, sgst, cess);
        rows.add(StatutoryRow.data(
            "GSTR3B:" + code,
            new Object[]{
                code,
                label,
                period,
                fmt(taxable),
                "I:" + fmt(igst) + " / C:" + fmt(cgst),
                "S:" + fmt(sgst) + " / Tot:" + fmt(totalTax)
            },
            null
        ));
    }

    // =========================================================================
    // 6. One-Click Form GSTR-9 Annual Return (Parts II–VI + Variance Table)
    // =========================================================================

    public static StatutoryTable renderGstr9(
        StatutoryDtos.Gstr9ReportDto report,
        String sectionScope
    ) {
        String[] headers = {
            "GSTR-9 Part & Table", "Annual Return Description", "Financial Year",
            "Turnover / ITC Claimed (\u20B9)", "Tax Payable (\u20B9)", "Tax Paid / Reconciled (\u20B9)"
        };
        if (report == null) {
            return new StatutoryTable(headers, List.of(), "No GSTR-9 annual return loaded.", false, null);
        }
        String fy = nonNull(report.financialYearLabel());
        boolean hsnOnly = "HSN_ONLY".equalsIgnoreCase(sectionScope);
        List<StatutoryRow> rows = new ArrayList<>();

        if (!hsnOnly) {
            appendGstr9Section(rows, "Part II — Table 4: Outward & RCM Taxable Supplies", fy, report.table4Outward());
            appendGstr9Section(rows, "Part II — Table 5: Exempt, Nil-Rated & Non-GST Supplies", fy, report.table5Exempt());
            appendGstr9Section(rows, "Part III — Table 6: Details of ITC Availed", fy, report.table6ItcAvailed());
            appendGstr9Section(rows, "Part III — Table 7: ITC Reversed & Ineligible ITC", fy, report.table7ItcReversed());
            appendGstr9Section(rows, "Part III — Table 8: Other ITC Reconciliation (8A–8D)", fy, report.table8Reconciliation());
            appendGstr9Section(rows, "Part IV — Table 9: Tax Paid as Declared in GSTR-3B", fy, report.table9TaxPaid());
            if (!report.table10To13PriorFyAmendments().isEmpty()) {
                appendGstr9Section(rows, "Part V — Tables 10–13: Prior FY Amendments", fy, report.table10To13PriorFyAmendments());
            }
            if (!report.table14DifferentialTax().isEmpty()) {
                appendGstr9Section(rows, "Part V — Table 14: Differential Tax Paid", fy, report.table14DifferentialTax());
            }
            if (!report.table15DemandsRefunds().isEmpty()) {
                appendGstr9Section(rows, "Part VI — Table 15: Demands & Refunds", fy, report.table15DemandsRefunds());
            }
            if (!report.table16CompositionDeemedSupply().isEmpty()) {
                appendGstr9Section(rows, "Part VI — Table 16: Composition / Deemed Supply", fy, report.table16CompositionDeemedSupply());
            }
        }

        rows.add(StatutoryRow.section("GSTR9:HDR:17", "Part VI — Table 17: HSN Outward Summary (" + report.table17HsnOutward().size() + ")", "GSTIN " + nonNull(report.gstin()), fy));
        int idx17 = 0;
        for (StatutoryDtos.Gstr1HsnSummaryRowDto h : report.table17HsnOutward()) {
            BigDecimal tax = sum(h.igstAmount(), h.cgstAmount(), h.sgstAmount(), h.cessAmount());
            rows.add(StatutoryRow.data(
                "GSTR9:17:" + (idx17++),
                new Object[]{
                    "17 HSN " + nonNull(h.hsnSacCode()),
                    nonNull(h.description()) + " @ " + fmtPct(h.gstRatePct()),
                    fy,
                    fmt(h.taxableValue()),
                    fmt(tax),
                    fmt(h.totalValue() != null ? h.totalValue() : sum(h.taxableValue(), tax))
                },
                null
            ));
        }

        rows.add(StatutoryRow.section("GSTR9:HDR:18", "Part VI — Table 18: HSN Inward Summary (" + report.table18HsnInward().size() + ")", "GSTIN " + nonNull(report.gstin()), fy));
        int idx18 = 0;
        for (StatutoryDtos.Gstr1HsnSummaryRowDto h : report.table18HsnInward()) {
            BigDecimal tax = sum(h.igstAmount(), h.cgstAmount(), h.sgstAmount(), h.cessAmount());
            rows.add(StatutoryRow.data(
                "GSTR9:18:" + (idx18++),
                new Object[]{
                    "18 HSN " + nonNull(h.hsnSacCode()),
                    nonNull(h.description()) + " @ " + fmtPct(h.gstRatePct()),
                    fy,
                    fmt(h.taxableValue()),
                    fmt(tax),
                    fmt(h.totalValue() != null ? h.totalValue() : sum(h.taxableValue(), tax))
                },
                null
            ));
        }

        boolean varianceAlert = false;
        rows.add(StatutoryRow.section("GSTR9:HDR:VAR", "Books vs GSTR-1 vs GSTR-3B Annual Reconciliation Variance", "Target Variance = \u20B9 0.00", fy));
        int vIdx = 0;
        for (StatutoryDtos.Gstr9VarianceRowDto v : report.reconciliationVariance()) {
            boolean nonZero = nz(v.booksVsGstr1Diff()).signum() != 0 || nz(v.gstr1VsGstr3bDiff()).signum() != 0;
            if (nonZero) {
                varianceAlert = true;
            }
            rows.add(new StatutoryRow(
                "GSTR9:VAR:" + (vIdx++),
                nonZero ? RowKind.ALERT : RowKind.DATA,
                new Object[]{
                    "Variance — " + nonNull(v.metric()),
                    "Books: " + fmt(v.booksAmount()) + " | GSTR-1: " + fmt(v.gstr1Amount()),
                    "GSTR-3B: " + fmt(v.gstr3bAmount()),
                    fmt(v.booksAmount()),
                    "B-G1: " + fmt(v.booksVsGstr1Diff()),
                    "G1-3B: " + fmt(v.gstr1VsGstr3bDiff())
                },
                null, null, null, null, null, null, null, null,
                false, nonZero, null, null, null, null, null, null, null
            ));
        }

        rows.add(StatutoryRow.total(
            "GSTR9:TOTAL",
            new Object[]{
                "TOTAL GSTR-9 ANNUAL (" + nonNull(report.sections()) + ")",
                "GSTIN: " + nonNull(report.gstin()),
                fy,
                fmt(report.totalOutwardTaxable()),
                fmt(report.totalOutwardTax()),
                "Net Payable: " + fmt(report.netTaxPayable()) + " | Diff: " + fmt(report.reconciliationDifference())
            }
        ));

        String summary = "GSTR-9 (" + fy + ") | Outward Taxable \u20B9 " + fmt(report.totalOutwardTaxable())
            + " | Tax \u20B9 " + fmt(report.totalOutwardTax())
            + " | ITC Availed \u20B9 " + fmt(report.totalItcAvailed())
            + " | Net Payable \u20B9 " + fmt(report.netTaxPayable())
            + " | Variance \u20B9 " + fmt(report.reconciliationDifference());
        return new StatutoryTable(headers, rows, summary, varianceAlert, null);
    }

    private static void appendGstr9Section(
        List<StatutoryRow> rows,
        String heading,
        String fy,
        List<StatutoryDtos.Gstr9TableRowDto> sectionRows
    ) {
        rows.add(StatutoryRow.section("GSTR9:SEC:" + heading, heading, "", fy));
        int idx = 0;
        for (StatutoryDtos.Gstr9TableRowDto r : sectionRows) {
            BigDecimal tax = sum(r.igstAmount(), r.cgstAmount(), r.sgstAmount(), r.cessAmount());
            rows.add(StatutoryRow.data(
                "GSTR9:ROW:" + nonNull(r.tableCode()) + ":" + (idx++),
                new Object[]{
                    nonNull(r.tableCode()),
                    nonNull(r.description()),
                    fy,
                    fmt(r.taxableValue()),
                    "I:" + fmt(r.igstAmount()) + " C:" + fmt(r.cgstAmount()) + " S:" + fmt(r.sgstAmount()),
                    fmt(tax)
                },
                null
            ));
        }
    }

    // =========================================================================
    // 7. e-Invoice Register (30-Day Window, IRN, Ack No, QR) & e-Way Bill Register
    // =========================================================================

    public static StatutoryTable renderEinvoiceRegister(
        List<StatutoryDtos.EinvoiceRegisterRowDto> registerRows,
        Set<String> selectedRowKeys
    ) {
        String[] headers = {
            "Voucher No / Doc Type", "Party GSTIN / Vehicle", "Invoice Date",
            "IRN / e-Way Bill No", "30-Day Window Status", "Invoice Value (\u20B9)"
        };
        List<StatutoryDtos.EinvoiceRegisterRowDto> safe = registerRows == null ? List.of() : registerRows;
        Set<String> sel = selectedRowKeys == null ? Set.of() : selectedRowKeys;
        List<StatutoryRow> rows = new ArrayList<>();
        BigDecimal totalVal = ZERO;
        int generated = 0;
        int expired = 0;

        for (StatutoryDtos.EinvoiceRegisterRowDto r : safe) {
            String rowKey = "EINV:" + r.voucherId();
            boolean checked = sel.contains(rowKey);
            totalVal = totalVal.add(nz(r.invoiceValue()));
            if ("GENERATED".equalsIgnoreCase(r.irnStatus())) {
                generated++;
            }
            boolean isExpired = !r.within30DayWindow() && !"GENERATED".equalsIgnoreCase(r.irnStatus())
                && !"CANCELLED".equalsIgnoreCase(r.irnStatus());
            if (isExpired) {
                expired++;
            }
            String windowBadge = isExpired
                ? "EXPIRED (>" + r.ageDays() + "d)"
                : (r.windowStatus() != null && !r.windowStatus().isBlank()
                    ? r.windowStatus() + " (" + r.daysRemainingIn30DayWindow() + "d left)"
                    : "ELIGIBLE (" + r.daysRemainingIn30DayWindow() + "d left)");
            String irnCell = r.irn() != null && !r.irn().isBlank()
                ? abbreviate(r.irn(), 18) + (r.ackNo() != null ? " | Ack " + r.ackNo() : "")
                : nonNull(r.irnStatus());

            rows.add(new StatutoryRow(
                rowKey,
                isExpired ? RowKind.ALERT : RowKind.DATA,
                new Object[]{
                    (checked ? "[\u2713] " : "[ ] ") + nonNull(r.voucherNumber()) + " [" + nonNull(r.docType()) + "]",
                    nonNull(r.partyGstin()) + " — " + nonNull(r.partyName()),
                    fmtDate(r.voucherDate()),
                    irnCell,
                    windowBadge + " | " + nonNull(r.irnStatus()),
                    fmt(r.invoiceValue())
                },
                r.voucherId(), r.einvoiceId(), "EINVOICE", nonNull(r.voucherNumber()),
                null, null, null, null,
                true, isExpired,
                null, null, null, r, null, null, null
            ));
        }

        String summary = "e-Invoice Register | Total: " + safe.size()
            + " | Generated: " + generated + " | 30-Day Expired: " + expired
            + " | Selected: " + sel.size() + " | Total \u20B9 " + fmt(totalVal)
            + " | [F8] Generate [Alt+X] Cancel [Alt+O] Import NIC [Alt+E] Export NIC";
        return new StatutoryTable(headers, rows, summary, expired > 0, null);
    }

    public static StatutoryTable renderEwayBillRegister(
        List<StatutoryDtos.EwayBillRegisterRowDto> registerRows,
        Set<String> selectedRowKeys
    ) {
        String[] headers = {
            "Voucher No / Doc Type", "Party GSTIN / Vehicle", "Invoice Date",
            "IRN / e-Way Bill No", "30-Day Window Status", "Invoice Value (\u20B9)"
        };
        List<StatutoryDtos.EwayBillRegisterRowDto> safe = registerRows == null ? List.of() : registerRows;
        Set<String> sel = selectedRowKeys == null ? Set.of() : selectedRowKeys;
        List<StatutoryRow> rows = new ArrayList<>();
        BigDecimal totalVal = ZERO;
        int generated = 0;

        for (StatutoryDtos.EwayBillRegisterRowDto r : safe) {
            String rowKey = "EWB:" + r.voucherId();
            boolean checked = sel.contains(rowKey);
            totalVal = totalVal.add(nz(r.consignmentValue()));
            if ("GENERATED".equalsIgnoreCase(r.status()) || "PART_B_UPDATED".equalsIgnoreCase(r.status())
                || "EXTENDED".equalsIgnoreCase(r.status())) {
                generated++;
            }
            String vehicleInfo = nonNull(r.transportMode())
                + (r.vehicleNo() != null && !r.vehicleNo().isBlank() ? " / " + r.vehicleNo() : "")
                + (r.distanceKm() > 0 ? " (" + r.distanceKm() + " km)" : "");
            String ewbCell = r.ewbNo() != null && !r.ewbNo().isBlank()
                ? "EWB " + r.ewbNo() + (r.validUpto() != null ? " (Valid " + r.validUpto().toString().substring(0, 10) + ")" : "")
                : "PENDING";
            String statusCell = nonNull(r.status())
                + (r.extendedCount() > 0 ? " (Ext #" + r.extendedCount() + ")" : "");
            boolean cancelled = "CANCELLED".equalsIgnoreCase(r.status());

            rows.add(new StatutoryRow(
                rowKey,
                cancelled ? RowKind.ALERT : RowKind.DATA,
                new Object[]{
                    (checked ? "[\u2713] " : "[ ] ") + nonNull(r.voucherNumber()),
                    nonNull(r.partyGstin()) + " | " + vehicleInfo,
                    fmtDate(r.voucherDate()),
                    ewbCell,
                    statusCell,
                    fmt(r.consignmentValue())
                },
                r.voucherId(), r.ewayBillId(), "EWAY_BILL", nonNull(r.voucherNumber()),
                null, null, null, null,
                true, cancelled,
                null, null, null, null, r, null, null
            ));
        }

        String summary = "e-Way Bill Register | Total: " + safe.size()
            + " | Active EWB: " + generated + " | Selected: " + sel.size()
            + " | Value \u20B9 " + fmt(totalVal)
            + " | [F8] Generate [Alt+B] Part-B [Alt+V] Extend [Alt+X] Cancel";
        return new StatutoryTable(headers, rows, summary, false, null);
    }

    // =========================================================================
    // 8. TDS Form 26Q, TCS Form 27EQ, Challan ITNS 281 & Deduction Register
    // =========================================================================

    public static StatutoryTable renderTdsFormReport(
        StatutoryDtos.TdsForm26qReportDto report,
        String route,
        List<StatutoryDtos.TdsDeductionRowDto> deductionsOverride,
        List<StatutoryDtos.TdsChallanDto> challansOverride,
        Set<String> selectedRowKeys
    ) {
        String[] headers = {
            "Deductee PAN / BSR Code", "Section / Challan No", "Quarter / Date",
            "Amount Paid (\u20B9)", "TDS Deducted (\u20B9)", "TDS Deposited / FVU Status"
        };
        boolean isTcs = "STAT_REPORT:TCS_27EQ".equals(route);
        boolean isChallanOnly = "STAT_REPORT:TDS_CHALLAN".equals(route);
        boolean isOutstandings = "STAT_REPORT:TDS_OUTSTANDINGS".equals(route);
        String formLabel = isTcs ? "Form 27EQ (TCS)" : "Form 26Q (TDS)";
        Set<String> sel = selectedRowKeys == null ? Set.of() : selectedRowKeys;

        List<StatutoryDtos.TdsDeductionRowDto> deductions = deductionsOverride != null
            ? deductionsOverride
            : (report != null ? report.deductions() : List.of());
        List<StatutoryDtos.TdsChallanDto> challans = challansOverride != null
            ? challansOverride
            : (report != null ? report.challans() : List.of());

        List<StatutoryRow> rows = new ArrayList<>();
        BigDecimal totalGross = ZERO;
        BigDecimal totalTax = ZERO;
        BigDecimal totalDeposited = ZERO;

        if (!isChallanOnly) {
            rows.add(StatutoryRow.section(
                "TDS:HDR:DED",
                (isOutstandings ? "Unpaid / Unmapped Deductions" : formLabel + " Deductions") + " (" + deductions.size() + ")",
                "Space Select | Alt+C Record/Map Challan",
                "Alt+V Validate FVU 1.2 | Alt+E Export FVU"
            ));
            for (StatutoryDtos.TdsDeductionRowDto d : deductions) {
                if (isOutstandings && d.challanId() != null) {
                    continue;
                }
                String rowKey = "TDS_DED:" + d.id();
                boolean checked = sel.contains(rowKey);
                BigDecimal gross = d.resolvedGross();
                BigDecimal tax = d.resolvedTds();
                totalGross = totalGross.add(gross);
                totalTax = totalTax.add(tax);

                String panText = d.deducteePan() != null && !d.deducteePan().isBlank()
                    ? d.deducteePan()
                    : (d.deducteePanMasked() != null && !d.deducteePanMasked().isBlank() ? d.deducteePanMasked() : "PANNOTAVBL");
                String rateBadge = fmtPct(d.resolvedRate());
                if (d.higherRate206aaApplied() || d.isNoPanHigherRate()) {
                    rateBadge = rateBadge + " [206AA]";
                } else if (d.lowerCertNumber() != null && !d.lowerCertNumber().isBlank()) {
                    rateBadge = rateBadge + " [197:" + d.lowerCertNumber() + "]";
                }
                String challanStatus = d.challanId() != null
                    ? "MAPPED (Challan #" + nonNull(d.challanSerialNo()) + ")"
                    : "UNMAPPED (Challan Pending)";
                boolean unmapped = d.challanId() == null;

                rows.add(new StatutoryRow(
                    rowKey,
                    unmapped ? RowKind.ALERT : RowKind.DATA,
                    new Object[]{
                        (checked ? "[\u2713] " : "[ ] ") + panText + " — " + nonNull(d.deducteeName()),
                        "Sec " + nonNull(d.sectionCode()) + " | Vch #" + nonNull(d.voucherNumber()) + " @ " + rateBadge,
                        fmtDate(d.deductionDate()),
                        fmt(gross),
                        fmt(tax),
                        challanStatus
                    },
                    d.voucherId(), d.id(), "TDS_DEDUCTION", nonNull(d.voucherNumber()),
                    null, null, d.challanId(), d.id(),
                    true, unmapped,
                    null, null, null, null, null, null, d
                ));
            }
        }

        if (!isOutstandings) {
            rows.add(StatutoryRow.section(
                "TDS:HDR:CHL",
                "Challan ITNS 281 Register (" + challans.size() + ")",
                "BSR (7d) & Serial (5d)",
                "Allocated vs Unallocated"
            ));
            for (StatutoryDtos.TdsChallanDto c : challans) {
                totalDeposited = totalDeposited.add(nz(c.totalAmount() != null ? c.totalAmount() : c.tdsAmount()));
                String rowKey = "TDS_CHL:" + c.id();
                rows.add(new StatutoryRow(
                    rowKey,
                    RowKind.DATA,
                    new Object[]{
                        "BSR " + nonNull(c.bsrCode()) + " | Minor " + nonNull(c.minorHeadCode()),
                        "Sec " + nonNull(c.sectionCode()) + " | Challan #" + nonNull(c.challanSerialNo()),
                        nonNull(c.quarter()) + " / " + fmtDate(c.depositDate()),
                        "TDS: " + fmt(c.tdsAmount()),
                        "Total: " + fmt(c.totalAmount()),
                        "Linked: " + c.linkedDeductionCount() + " | Unalloc: \u20B9 " + fmt(c.unallocatedBalance())
                    },
                    null, c.id(), "TDS_CHALLAN", nonNull(c.challanSerialNo()),
                    null, null, c.id(), null,
                    false, false,
                    null, null, null, null, null, c, null
                ));
            }
        }

        BigDecimal summaryGross = report != null && report.totalGrossAmount() != null ? report.totalGrossAmount() : totalGross;
        BigDecimal summaryTds = report != null && report.totalTdsDeducted() != null ? report.totalTdsDeducted() : totalTax;
        BigDecimal summaryDep = report != null && report.totalTdsDeposited() != null ? report.totalTdsDeposited() : totalDeposited;
        BigDecimal summaryUnpaid = report != null && report.unpaidTdsAmount() != null
            ? report.unpaidTdsAmount()
            : summaryTds.subtract(summaryDep).max(BigDecimal.ZERO);

        rows.add(StatutoryRow.total(
            "TDS:TOTAL",
            new Object[]{
                "TOTAL " + formLabel.toUpperCase(Locale.ROOT),
                "AY " + (report != null ? nonNull(report.assessmentYear()) : ""),
                report != null ? nonNull(report.quarter()) : "",
                fmt(summaryGross),
                fmt(summaryTds),
                "Deposited: " + fmt(summaryDep) + " | Unpaid: " + fmt(summaryUnpaid)
            }
        ));

        String summary = formLabel
            + " | Gross \u20B9 " + fmt(summaryGross)
            + " | Deducted \u20B9 " + fmt(summaryTds)
            + " | Deposited \u20B9 " + fmt(summaryDep)
            + " | Unpaid \u20B9 " + fmt(summaryUnpaid);
        return new StatutoryTable(headers, rows, summary, summaryUnpaid.signum() > 0, null);
    }

    // =========================================================================
    // 9. 18-Entity MCA Edit Log Explorer (All 18 Types + Deleted & Cancelled)
    // =========================================================================

    public static StatutoryTable renderEditLogExplorer(StatutoryDtos.EditLogExplorerResponseDto explorer) {
        String[] headers = {
            "Entity / Voucher No", "Version / AlterID", "Operation & Timestamp",
            "Previous Amount (\u20B9)", "New Amount (\u20B9)", "Redline Diff / Cancelled"
        };
        if (explorer == null) {
            return new StatutoryTable(headers, List.of(), "No MCA Edit Log entries loaded.", false, null);
        }
        List<StatutoryRow> rows = new ArrayList<>();
        int deletedCount = 0;
        int cancelledCount = 0;

        for (StatutoryDtos.EditLogExplorerItemDto item : explorer.items()) {
            if (item.deleted()) {
                deletedCount++;
            }
            if (item.cancelled()) {
                cancelledCount++;
            }
            String label = item.entityLabel() != null && !item.entityLabel().isBlank()
                ? item.entityLabel()
                : (item.voucherNumber() != null ? "Vch #" + item.voucherNumber() : String.valueOf(item.entityId()));
            String statusText;
            if (item.deleted()) {
                statusText = "DELETED (Retained in MCA Edit Log) — Enter for Redline";
            } else if (item.cancelled()) {
                statusText = "CANCELLED (No. " + nonNull(item.voucherNumber()) + " Retained) — Enter for Redline";
            } else {
                statusText = item.latestChangedFieldCount() + " altered field(s) — Enter / Alt+Q for Redline";
            }
            boolean highlight = item.deleted() || item.cancelled();
            rows.add(new StatutoryRow(
                "EDITLOG:" + item.entityType() + ":" + item.entityId(),
                highlight ? RowKind.ALERT : RowKind.DATA,
                new Object[]{
                    "[" + nonNull(item.entityType()) + "] " + label,
                    "v" + item.latestVersionNo() + " (" + item.versionCount() + " vers) / A:" + item.latestAlterId(),
                    nonNull(item.lastOperation()) + " @ " + (item.lastOccurredAt() != null ? item.lastOccurredAt().toString() : ""),
                    nonNull(item.lastActorUsername()),
                    item.voucherDate() != null ? item.voucherDate().toString() : "M:" + item.masterId(),
                    statusText
                },
                "VOUCHER".equalsIgnoreCase(item.entityType()) ? item.entityId() : null,
                item.entityId(),
                item.entityType(),
                label,
                null, null, null, null,
                false, highlight,
                null, null, null, null, null, null, null
            ));
        }

        String summary = "MCA Rule 3(1) Edit Log Explorer (18 Entity Types) | Entities: " + explorer.items().size()
            + " | Deleted: " + deletedCount + " | Cancelled: " + cancelledCount
            + " | Press [Enter] or [Alt+Q] for Side-by-Side Redline Diff";
        return new StatutoryTable(headers, rows, summary, false, null);
    }

    // =========================================================================
    // 10. MC-AUDIT-2 Hash-Chain Verifier + Read-Only Forensic Event Viewer (GAP-W6-SWG-002)
    // =========================================================================

    public static StatutoryTable renderAuditHashChainAndForensics(
        StatutoryDtos.AuditChainVerifyDto verify,
        StatutoryDtos.AuditForensicEventsResponseDto forensics
    ) {
        String[] headers = {
            "Audit / Connector Component", "Algorithm / SPI ID", "Verification Scope",
            "Verified Events / Dr", "Discrepancies / Cr", "Chain Integrity / Egress"
        };
        List<StatutoryRow> rows = new ArrayList<>();
        boolean tampered = verify != null && !verify.verified();
        boolean quarantined = (verify != null && verify.quarantined())
            || (forensics != null && forensics.quarantined())
            || tampered;
        String quarantineReason = verify != null && verify.quarantineReason() != null && !verify.quarantineReason().isBlank()
            ? verify.quarantineReason()
            : (forensics != null ? forensics.quarantineReason() : null);

        if (verify != null) {
            if (tampered) {
                String seqTag = verify.failureSequenceNo() != null
                    ? "SEQ #" + verify.failureSequenceNo()
                    : "HASH MISMATCH";
                String integrityText = "TAMPERED / BROKEN AT " + seqTag
                    + (verify.failureDetail() != null && !verify.failureDetail().isBlank()
                        ? " — " + verify.failureDetail() : "");
                rows.add(StatutoryRow.alert(
                    "AUDIT:VERIFY:TAMPERED",
                    new Object[]{
                        "\u26A0 MC-AUDIT-2 HASH CHAIN TAMPERED",
                        "SHA-256 + RFC 8785 JCS",
                        "Checked: " + verify.checkedEventCount() + " | VerifiedAt: " + nonNull(verify.verifiedAt()),
                        String.valueOf(verify.checkedEventCount()),
                        "1 (" + seqTag + ")",
                        integrityText
                    }
                ));
            } else {
                rows.add(StatutoryRow.data(
                    "AUDIT:VERIFY:INTACT",
                    new Object[]{
                        "MC-AUDIT-2 Cryptographic Hash Chain",
                        "SHA-256 + RFC 8785 JCS",
                        "Tail: " + abbreviate(verify.tailHashSha256(), 18),
                        String.valueOf(verify.checkedEventCount()),
                        "0",
                        quarantined ? "QUARANTINED (Manual Hold)" : "INTACT / VERIFIED"
                    },
                    null
                ));
            }
        }

        if (quarantined) {
            rows.add(StatutoryRow.alert(
                "AUDIT:QUARANTINE:ACTIVE",
                new Object[]{
                    "\u26D4 SYSTEM QUARANTINED (Fail-Closed 503)",
                    "AuthorityGuard",
                    "All Business Writes Blocked",
                    "Read-Only Forensics Active",
                    verify != null && verify.failureSequenceNo() != null ? "Seq #" + verify.failureSequenceNo() : "ACTIVE",
                    nonNull(quarantineReason != null ? quarantineReason : "Installation is in fail-closed QUARANTINE")
                }
            ));
        }

        if (forensics != null) {
            rows.add(StatutoryRow.section(
                "AUDIT:FORENSICS:HDR",
                "Read-Only Forensic MC-AUDIT-2 Event Stream (" + forensics.events().size() + " events)",
                "Permitted During QUARANTINE",
                "Seq # | Entity | Chain Status"
            ));
            for (StatutoryDtos.AuditForensicEventDto ev : forensics.events()) {
                boolean broken = "HASH_MISMATCH".equalsIgnoreCase(ev.chainStatus())
                    || "BROKEN_LINK".equalsIgnoreCase(ev.chainStatus())
                    || (verify != null && verify.failureSequenceNo() != null
                        && verify.failureSequenceNo().longValue() == ev.seqNo());
                rows.add(new StatutoryRow(
                    "AUDIT:EV:" + ev.seqNo(),
                    broken ? RowKind.ALERT : RowKind.DATA,
                    new Object[]{
                        "Seq #" + ev.seqNo() + " — " + nonNull(ev.eventType()),
                        nonNull(ev.entityType()) + " / " + abbreviate(ev.entityId(), 16),
                        nonNull(ev.createdAt()),
                        "Prev: " + abbreviate(ev.prevHash(), 12),
                        "Hash: " + abbreviate(ev.eventHash(), 12),
                        (broken ? "\u26A0 " : "") + nonNull(ev.chainStatus()) + " (" + nonNull(ev.outcome()) + ")"
                    },
                    null, ev.id(), "AUDIT_EVENT", "Seq #" + ev.seqNo(),
                    null, null, null, null,
                    false, broken,
                    null, null, null, null, null, null, null
                ));
            }
        }

        String alertBanner = null;
        if (tampered) {
            alertBanner = "MC-AUDIT-2 TAMPERED AT SEQ #"
                + (verify.failureSequenceNo() != null ? verify.failureSequenceNo() : "?")
                + (verify.failureDetail() != null ? ": " + verify.failureDetail() : "");
        } else if (quarantined) {
            alertBanner = "SYSTEM QUARANTINED: " + nonNull(quarantineReason);
        }

        String summary = tampered
            ? "\u26A0 TAMPER DETECTED — " + alertBanner
            : (quarantined
                ? "\u26D4 SYSTEM QUARANTINED — " + nonNull(quarantineReason)
                : "MC-AUDIT-2 INTACT | Verified Events: " + (verify != null ? verify.checkedEventCount() : 0)
                    + " | Forensic Rows: " + (forensics != null ? forensics.events().size() : 0));
        return new StatutoryTable(headers, rows, summary, quarantined || tampered, alertBanner);
    }

    // =========================================================================
    // Exact BigDecimal Formatting Helpers (Zero float/double)
    // =========================================================================

    public static String fmt(BigDecimal val) {
        return nz(val).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    public static String fmtQty(BigDecimal val) {
        return nz(val).setScale(3, RoundingMode.HALF_UP).toPlainString();
    }

    public static String fmtPct(BigDecimal val) {
        BigDecimal v = nz(val).stripTrailingZeros();
        if (v.scale() < 0) {
            v = v.setScale(0, RoundingMode.HALF_UP);
        }
        return v.toPlainString() + "%";
    }

    private static BigDecimal nz(BigDecimal val) {
        return val == null ? ZERO : val;
    }

    private static BigDecimal sum(BigDecimal... vals) {
        BigDecimal total = BigDecimal.ZERO;
        if (vals != null) {
            for (BigDecimal v : vals) {
                if (v != null) {
                    total = total.add(v);
                }
            }
        }
        return total;
    }

    private static String fmtDate(LocalDate d) {
        return d == null ? "" : d.toString();
    }

    private static String nonNull(String s) {
        return s == null ? "" : s;
    }

    private static String abbreviate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() > max ? s.substring(0, max) + "\u2026" : s;
    }
}
