package com.raster.moneycraft.reader.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Extracted accounting/inventory voucher from TranMgr.1800 or companion XML collection.
 */
public record RawVoucher(
        int masterId,
        int alterId,
        String guid,
        String voucherTypeName,
        String voucherNumber,
        LocalDate date,
        LocalDate effectiveDate,
        String partyLedgerName,
        String reference,
        String narration,
        String placeOfSupply,
        boolean deleted,
        boolean cancelled,
        boolean optional,
        int editLogVersionCount,
        List<RawVoucherLine> ledgerLines,
        List<RawInventoryLine> inventoryLines,
        List<RawAuditLogEntry> auditLogEntries
) {
    public RawVoucher {
        Objects.requireNonNull(guid, "guid must not be null");
        Objects.requireNonNull(voucherTypeName, "voucherTypeName must not be null");
        voucherNumber = voucherNumber == null ? "" : voucherNumber;
        partyLedgerName = partyLedgerName == null ? "" : partyLedgerName;
        reference = reference == null ? "" : reference;
        narration = narration == null ? "" : narration;
        placeOfSupply = placeOfSupply == null ? "" : placeOfSupply;
        editLogVersionCount = Math.max(1, editLogVersionCount);
        ledgerLines = ledgerLines == null ? List.of() : List.copyOf(ledgerLines);
        inventoryLines = inventoryLines == null ? List.of() : List.copyOf(inventoryLines);
        auditLogEntries = auditLogEntries == null ? List.of() : List.copyOf(auditLogEntries);
    }

    /**
     * Backward-compatible 17-argument constructor defaulting {@link #auditLogEntries()} to an empty list.
     */
    public RawVoucher(
            int masterId,
            int alterId,
            String guid,
            String voucherTypeName,
            String voucherNumber,
            LocalDate date,
            LocalDate effectiveDate,
            String partyLedgerName,
            String reference,
            String narration,
            String placeOfSupply,
            boolean deleted,
            boolean cancelled,
            boolean optional,
            int editLogVersionCount,
            List<RawVoucherLine> ledgerLines,
            List<RawInventoryLine> inventoryLines) {
        this(
                masterId,
                alterId,
                guid,
                voucherTypeName,
                voucherNumber,
                date,
                effectiveDate,
                partyLedgerName,
                reference,
                narration,
                placeOfSupply,
                deleted,
                cancelled,
                optional,
                editLogVersionCount,
                ledgerLines,
                inventoryLines,
                List.of());
    }

    /**
     * Convenience 16-argument constructor defaulting {@code versionNo = 1} and empty {@link #auditLogEntries()}.
     */
    public RawVoucher(
            int masterId,
            int alterId,
            String guid,
            String voucherTypeName,
            String voucherNumber,
            LocalDate date,
            LocalDate effectiveDate,
            String partyLedgerName,
            String reference,
            String narration,
            String placeOfSupply,
            boolean deleted,
            boolean cancelled,
            boolean optional,
            List<RawVoucherLine> ledgerLines,
            List<RawInventoryLine> inventoryLines) {
        this(
                masterId,
                alterId,
                guid,
                voucherTypeName,
                voucherNumber,
                date,
                effectiveDate,
                partyLedgerName,
                reference,
                narration,
                placeOfSupply,
                deleted,
                cancelled,
                optional,
                1,
                ledgerLines,
                inventoryLines,
                List.of());
    }

    public int versionNo() {
        return editLogVersionCount;
    }

    public boolean isPostedAccounting() {
        return !deleted && !cancelled && !optional && !ledgerLines.isEmpty();
    }
}
