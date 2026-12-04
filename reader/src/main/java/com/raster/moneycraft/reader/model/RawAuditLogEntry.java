package com.raster.moneycraft.reader.model;

/**
 * Immutable optional MCA Edit Log / audit trail metadata entry captured from XML &lt;AUDITLIST&gt; or &lt;EDITLOG&gt;.
 */
public record RawAuditLogEntry(
        int versionNo,
        String action,
        String actor,
        String timestamp,
        String remarks
) {
    public RawAuditLogEntry {
        versionNo = Math.max(1, versionNo);
        action = action == null ? "" : action;
        actor = actor == null ? "" : actor;
        timestamp = timestamp == null ? "" : timestamp;
        remarks = remarks == null ? "" : remarks;
    }
}
