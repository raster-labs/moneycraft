package com.raster.moneycraft.foundation.audit;

import java.time.Instant;
import java.util.UUID;

public record AuditVerifyResult(
    boolean verified,
    long checkedEventCount,
    String tailHashSha256,
    Instant verifiedAt,
    String failureDetail,
    Long failureSequenceNo,
    UUID failureScopeId
) {
    public AuditVerifyResult(
        boolean verified,
        long checkedEventCount,
        String tailHashSha256,
        Instant verifiedAt,
        String failureDetail
    ) {
        this(verified, checkedEventCount, tailHashSha256, verifiedAt, failureDetail, null, null);
    }
}
