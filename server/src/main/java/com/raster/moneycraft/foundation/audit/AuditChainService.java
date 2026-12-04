package com.raster.moneycraft.foundation.audit;

import com.raster.moneycraft.foundation.crypto.JcsCanonicalizer;
import com.raster.moneycraft.foundation.tenant.TenantContextHolder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class AuditChainService {

    private static final Set<String> REDACTED_KEYS = Set.of(
        "password",
        "confirmPassword",
        "secret",
        "rawSecretOnce",
        "clientSecret",
        "argon2idHash",
        "recoveryReceipt",
        "recoveryReceiptCode",
        "pan",
        "bankAccountNumber",
        "attestationObject",
        "signature"
    );

    private final JdbcTemplate businessJdbcTemplate;
    private final JcsCanonicalizer jcsCanonicalizer;
    private final ObjectMapper objectMapper;

    public AuditChainService(
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        JcsCanonicalizer jcsCanonicalizer,
        ObjectMapper objectMapper
    ) {
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.jcsCanonicalizer = jcsCanonicalizer;
        this.objectMapper = objectMapper;
    }

    @Transactional(transactionManager = "transactionManager", propagation = Propagation.MANDATORY)
    public byte[] appendInstallationEvent(
        UUID installationId,
        UUID actorPrincipalId,
        String actorKind,
        String operation,
        String entityType,
        String entityId,
        String outcome,
        String errorCode,
        Map<String, Object> payload
    ) {
        return appendScopedEvent(
            "INSTALLATION",
            installationId,
            null,
            actorPrincipalId,
            actorKind,
            operation,
            entityType,
            entityId,
            outcome,
            errorCode,
            payload
        );
    }

    @Transactional(transactionManager = "transactionManager", propagation = Propagation.MANDATORY)
    public byte[] appendCompanyEvent(
        UUID companyId,
        UUID actorPrincipalId,
        String actorKind,
        String operation,
        String entityType,
        String entityId,
        String outcome,
        String errorCode,
        Map<String, Object> payload
    ) {
        return appendScopedEvent(
            "COMPANY",
            companyId,
            companyId,
            actorPrincipalId,
            actorKind,
            operation,
            entityType,
            entityId,
            outcome,
            errorCode,
            payload
        );
    }

    private byte[] appendScopedEvent(
        String scopeType,
        UUID scopeId,
        UUID companyId,
        UUID actorPrincipalId,
        String actorKind,
        String operation,
        String entityType,
        String entityId,
        String outcome,
        String errorCode,
        Map<String, Object> payload
    ) {
        byte[] genesisAnchor = computeGenesisSeedHash(scopeType, scopeId);
        businessJdbcTemplate.update(
            """
            INSERT INTO mc_audit_tail (scope_id, scope_type, next_seq, last_event_hash)
            VALUES (?, ?, 1, ?)
            ON CONFLICT (scope_id) DO NOTHING
            """,
            scopeId,
            scopeType,
            genesisAnchor
        );

        TailRow lockedTail = businessJdbcTemplate.queryForObject(
            """
            SELECT next_seq, last_event_hash
              FROM mc_audit_tail
             WHERE scope_id = ?
               FOR UPDATE
            """,
            (rs, rowNum) -> new TailRow(rs.getLong("next_seq"), rs.getBytes("last_event_hash")),
            scopeId
        );
        if (lockedTail == null) {
            throw new IllegalStateException("mc_audit_tail lock acquisition returned null for " + scopeId);
        }

        Map<String, Object> redactedMap = redactMap(payload);
        String redactedJson;
        JsonNode payloadNode;
        try {
            redactedJson = objectMapper.writeValueAsString(redactedMap);
            payloadNode = objectMapper.readTree(redactedJson);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize redacted audit payload", ex);
        }

        long seqNo = lockedTail.nextSeq();
        byte[] prevHash = lockedTail.lastEventHash();
        byte[] eventHash = computeEventHash(
            prevHash,
            scopeType,
            scopeId,
            companyId,
            seqNo,
            actorPrincipalId,
            actorKind,
            operation,
            entityType,
            entityId,
            outcome,
            errorCode,
            payloadNode
        );

        UUID eventId = UUID.randomUUID();
        businessJdbcTemplate.update(
            """
            INSERT INTO mc_audit_event (
                id, scope_type, scope_id, company_id, seq_no,
                actor_principal_id, actor_kind, operation, entity_type, entity_id,
                outcome, error_code, correlation_id, redacted_payload, prev_hash, event_hash
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, ?::jsonb, ?, ?)
            """,
            eventId,
            scopeType,
            scopeId,
            companyId,
            seqNo,
            actorPrincipalId,
            actorKind,
            operation,
            entityType,
            entityId,
            outcome,
            errorCode,
            redactedJson,
            prevHash,
            eventHash
        );

        businessJdbcTemplate.update(
            """
            UPDATE mc_audit_tail
               SET next_seq = ?,
                   last_event_hash = ?,
                   version_no = version_no + 1,
                   updated_at = clock_timestamp()
             WHERE scope_id = ?
            """,
            seqNo + 1L,
            eventHash,
            scopeId
        );

        return eventHash;
    }

    public AuditVerifyResult verifyAllStreams() {
        List<StreamTailRow> tails = businessJdbcTemplate.query(
            """
            SELECT scope_id, scope_type, next_seq, last_event_hash
              FROM mc_audit_tail
             ORDER BY scope_type DESC, scope_id ASC
            """,
            (rs, rowNum) -> new StreamTailRow(
                rs.getObject("scope_id", UUID.class),
                rs.getString("scope_type"),
                rs.getLong("next_seq"),
                rs.getBytes("last_event_hash")
            )
        );

        if (tails.isEmpty()) {
            byte[] emptyDigest = jcsCanonicalizer.sha256("MC-AUDIT-2:EMPTY".getBytes(StandardCharsets.UTF_8));
            return new AuditVerifyResult(true, 0L, JcsCanonicalizer.toHex(emptyDigest), Instant.now(), null);
        }

        long totalChecked = 0L;
        MessageDigest aggregateDigest;
        try {
            aggregateDigest = MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }

        for (StreamTailRow tail : tails) {
            List<StoredEventRow> events = businessJdbcTemplate.query(
                """
                SELECT scope_type, scope_id, company_id, seq_no, actor_principal_id,
                       actor_kind, operation, entity_type, entity_id, outcome, error_code,
                       redacted_payload::text AS payload_text, prev_hash, event_hash
                  FROM mc_audit_event
                 WHERE scope_id = ?
                 ORDER BY seq_no ASC
                """,
                (rs, rowNum) -> new StoredEventRow(
                    rs.getString("scope_type"),
                    rs.getObject("scope_id", UUID.class),
                    rs.getObject("company_id", UUID.class),
                    rs.getLong("seq_no"),
                    rs.getObject("actor_principal_id", UUID.class),
                    rs.getString("actor_kind"),
                    rs.getString("operation"),
                    rs.getString("entity_type"),
                    rs.getString("entity_id"),
                    rs.getString("outcome"),
                    rs.getString("error_code"),
                    rs.getString("payload_text"),
                    rs.getBytes("prev_hash"),
                    rs.getBytes("event_hash")
                ),
                tail.scopeId()
            );

            long expectedCount = tail.nextSeq() - 1L;
            if (events.size() != expectedCount) {
                return new AuditVerifyResult(
                    false,
                    totalChecked,
                    JcsCanonicalizer.toHex(tail.lastEventHash()),
                    Instant.now(),
                    "Audit event count mismatch for scope " + tail.scopeId()
                        + ": expected " + expectedCount + " but found " + events.size(),
                    expectedCount > 0L ? expectedCount : 1L,
                    tail.scopeId()
                );
            }

            byte[] expectedPrev = computeGenesisSeedHash(tail.scopeType(), tail.scopeId());
            long expectedSeq = 1L;
            for (StoredEventRow ev : events) {
                if (ev.seqNo() != expectedSeq) {
                    return new AuditVerifyResult(
                        false,
                        totalChecked,
                        JcsCanonicalizer.toHex(tail.lastEventHash()),
                        Instant.now(),
                        "Sequence gap in scope " + tail.scopeId() + " at seq " + ev.seqNo(),
                        ev.seqNo(),
                        tail.scopeId()
                    );
                }
                if (!MessageDigest.isEqual(expectedPrev, ev.prevHash())) {
                    return new AuditVerifyResult(
                        false,
                        totalChecked,
                        JcsCanonicalizer.toHex(tail.lastEventHash()),
                        Instant.now(),
                        "Broken prev_hash link in scope " + tail.scopeId() + " at seq " + ev.seqNo(),
                        ev.seqNo(),
                        tail.scopeId()
                    );
                }

                JsonNode payloadNode;
                try {
                    payloadNode = objectMapper.readTree(ev.payloadText());
                } catch (JacksonException ex) {
                    return new AuditVerifyResult(
                        false,
                        totalChecked,
                        JcsCanonicalizer.toHex(tail.lastEventHash()),
                        Instant.now(),
                        "Corrupted JSON payload in mc_audit_event seq " + ev.seqNo(),
                        ev.seqNo(),
                        tail.scopeId()
                    );
                }

                byte[] recomputed = computeEventHash(
                    ev.prevHash(),
                    ev.scopeType(),
                    ev.scopeId(),
                    ev.companyId(),
                    ev.seqNo(),
                    ev.actorPrincipalId(),
                    ev.actorKind(),
                    ev.operation(),
                    ev.entityType(),
                    ev.entityId(),
                    ev.outcome(),
                    ev.errorCode(),
                    payloadNode
                );
                if (!MessageDigest.isEqual(recomputed, ev.eventHash())) {
                    return new AuditVerifyResult(
                        false,
                        totalChecked,
                        JcsCanonicalizer.toHex(tail.lastEventHash()),
                        Instant.now(),
                        "Event SHA-256 mismatch in scope " + tail.scopeId() + " at seq " + ev.seqNo(),
                        ev.seqNo(),
                        tail.scopeId()
                    );
                }
                expectedPrev = ev.eventHash();
                expectedSeq++;
                totalChecked++;
            }

            if (!MessageDigest.isEqual(expectedPrev, tail.lastEventHash())) {
                return new AuditVerifyResult(
                    false,
                    totalChecked,
                    JcsCanonicalizer.toHex(tail.lastEventHash()),
                    Instant.now(),
                    "mc_audit_tail.last_event_hash does not match head of mc_audit_event in scope " + tail.scopeId(),
                    expectedSeq > 1L ? expectedSeq - 1L : 1L,
                    tail.scopeId()
                );
            }
            aggregateDigest.update(tail.lastEventHash());
        }

        byte[] finalTail = tails.size() == 1
            ? Arrays.copyOf(tails.getFirst().lastEventHash(), tails.getFirst().lastEventHash().length)
            : aggregateDigest.digest();
        return new AuditVerifyResult(true, totalChecked, JcsCanonicalizer.toHex(finalTail), Instant.now(), null);
    }

    /**
     * Read-only forensic MC-AUDIT-2 event listing permitted even while QUARANTINED.
     * Evaluates per-row cryptographic chain status (VALID, SEQUENCE_GAP, BROKEN_LINK, HASH_MISMATCH).
     */
    public List<ForensicAuditEventRecord> listForensicEvents(
        UUID companyId,
        Set<UUID> restrictedCompanyIds,
        String eventType,
        Instant fromTs,
        Instant toTs,
        Long aroundSequence,
        int requestedLimit
    ) {
        int limit = Math.max(1, Math.min(requestedLimit <= 0 ? 100 : requestedLimit, 500));
        return TenantContextHolder.callWithSystemBypass("forensic-audit-events-read", () -> {
            List<Object> params = new ArrayList<>();
            StringBuilder where = new StringBuilder("1 = 1");
            if (companyId != null) {
                where.append(" AND company_id = ?");
                params.add(companyId);
            } else if (restrictedCompanyIds != null && !restrictedCompanyIds.isEmpty()) {
                String placeholders = String.join(",", restrictedCompanyIds.stream().map(u -> "?").toList());
                where.append(" AND company_id IN (").append(placeholders).append(")");
                params.addAll(restrictedCompanyIds);
            }
            if (eventType != null && !eventType.isBlank()) {
                where.append(" AND upper(operation) = upper(?)");
                params.add(eventType.trim());
            }
            if (fromTs != null) {
                where.append(" AND occurred_at >= ?");
                params.add(Timestamp.from(fromTs));
            }
            if (toTs != null) {
                where.append(" AND occurred_at <= ?");
                params.add(Timestamp.from(toTs));
            }
            if (aroundSequence != null && aroundSequence > 0L) {
                long half = Math.max(10L, limit / 2L);
                long minSeq = Math.max(1L, aroundSequence - half);
                long maxSeq = aroundSequence + half;
                where.append(" AND seq_no BETWEEN ? AND ?");
                params.add(minSeq);
                params.add(maxSeq);
            }

            String orderClause = (aroundSequence != null && aroundSequence > 0L)
                ? " ORDER BY seq_no ASC, occurred_at ASC LIMIT ?"
                : " ORDER BY occurred_at DESC, seq_no DESC LIMIT ?";
            params.add(limit);

            List<ForensicRow> rawRows = businessJdbcTemplate.query(
                """
                SELECT id, scope_type, scope_id, company_id, seq_no,
                       actor_principal_id, actor_kind, operation, entity_type, entity_id,
                       outcome, error_code, redacted_payload::text AS payload_text,
                       prev_hash, event_hash, occurred_at
                  FROM mc_audit_event
                 WHERE
                """ + where + orderClause,
                (rs, rowNum) -> {
                    Timestamp ts = rs.getTimestamp("occurred_at");
                    return new ForensicRow(
                        rs.getObject("id", UUID.class),
                        rs.getString("scope_type"),
                        rs.getObject("scope_id", UUID.class),
                        rs.getObject("company_id", UUID.class),
                        rs.getLong("seq_no"),
                        rs.getObject("actor_principal_id", UUID.class),
                        rs.getString("actor_kind"),
                        rs.getString("operation"),
                        rs.getString("entity_type"),
                        rs.getString("entity_id"),
                        rs.getString("outcome"),
                        rs.getString("error_code"),
                        rs.getString("payload_text"),
                        rs.getBytes("prev_hash"),
                        rs.getBytes("event_hash"),
                        ts == null ? Instant.now() : ts.toInstant()
                    );
                },
                params.toArray()
            );

            // Compute authoritative per-event chain status by walking affected scopes in seq_no order
            Map<UUID, Map<Long, String>> statusByScope = new HashMap<>();
            for (ForensicRow row : rawRows) {
                if (row.scopeId() != null && !statusByScope.containsKey(row.scopeId())) {
                    statusByScope.put(row.scopeId(), evaluateScopeChainStatuses(row.scopeType(), row.scopeId()));
                }
            }

            List<ForensicAuditEventRecord> out = new ArrayList<>(rawRows.size());
            for (ForensicRow row : rawRows) {
                String chainStatus = statusByScope
                    .getOrDefault(row.scopeId(), Map.of())
                    .getOrDefault(row.seqNo(), verifySingleRowHashStatus(row));
                Object parsedPayload = parseRedactedPayloadSafe(row.payloadText());
                out.add(
                    new ForensicAuditEventRecord(
                        row.id(),
                        row.scopeType(),
                        row.scopeId(),
                        row.companyId(),
                        row.seqNo(),
                        row.operation(),
                        row.actorPrincipalId(),
                        row.actorKind(),
                        row.entityType(),
                        row.entityId(),
                        row.outcome(),
                        row.errorCode(),
                        row.prevHash() == null ? "" : JcsCanonicalizer.toHex(row.prevHash()),
                        row.eventHash() == null ? "" : JcsCanonicalizer.toHex(row.eventHash()),
                        row.occurredAt(),
                        parsedPayload,
                        chainStatus
                    )
                );
            }
            return List.copyOf(out);
        });
    }

    private Map<Long, String> evaluateScopeChainStatuses(String scopeType, UUID scopeId) {
        List<StoredEventRow> events = businessJdbcTemplate.query(
            """
            SELECT scope_type, scope_id, company_id, seq_no, actor_principal_id,
                   actor_kind, operation, entity_type, entity_id, outcome, error_code,
                   redacted_payload::text AS payload_text, prev_hash, event_hash
              FROM mc_audit_event
             WHERE scope_id = ?
             ORDER BY seq_no ASC
            """,
            (rs, rowNum) -> new StoredEventRow(
                rs.getString("scope_type"),
                rs.getObject("scope_id", UUID.class),
                rs.getObject("company_id", UUID.class),
                rs.getLong("seq_no"),
                rs.getObject("actor_principal_id", UUID.class),
                rs.getString("actor_kind"),
                rs.getString("operation"),
                rs.getString("entity_type"),
                rs.getString("entity_id"),
                rs.getString("outcome"),
                rs.getString("error_code"),
                rs.getString("payload_text"),
                rs.getBytes("prev_hash"),
                rs.getBytes("event_hash")
            ),
            scopeId
        );
        Map<Long, String> statuses = new HashMap<>();
        byte[] expectedPrev = computeGenesisSeedHash(scopeType, scopeId);
        long expectedSeq = 1L;
        for (StoredEventRow ev : events) {
            String st = "VALID";
            if (ev.seqNo() != expectedSeq) {
                st = "SEQUENCE_GAP";
            } else if (!MessageDigest.isEqual(expectedPrev, ev.prevHash())) {
                st = "BROKEN_LINK";
            } else {
                try {
                    JsonNode payloadNode = objectMapper.readTree(ev.payloadText());
                    byte[] recomputed = computeEventHash(
                        ev.prevHash(),
                        ev.scopeType(),
                        ev.scopeId(),
                        ev.companyId(),
                        ev.seqNo(),
                        ev.actorPrincipalId(),
                        ev.actorKind(),
                        ev.operation(),
                        ev.entityType(),
                        ev.entityId(),
                        ev.outcome(),
                        ev.errorCode(),
                        payloadNode
                    );
                    if (!MessageDigest.isEqual(recomputed, ev.eventHash())) {
                        st = "HASH_MISMATCH";
                    }
                } catch (JacksonException ex) {
                    st = "HASH_MISMATCH";
                }
            }
            statuses.put(ev.seqNo(), st);
            expectedPrev = ev.eventHash();
            expectedSeq = ev.seqNo() + 1L;
        }
        return statuses;
    }

    private String verifySingleRowHashStatus(ForensicRow row) {
        try {
            JsonNode payloadNode = objectMapper.readTree(row.payloadText());
            byte[] recomputed = computeEventHash(
                row.prevHash(),
                row.scopeType(),
                row.scopeId(),
                row.companyId(),
                row.seqNo(),
                row.actorPrincipalId(),
                row.actorKind(),
                row.operation(),
                row.entityType(),
                row.entityId(),
                row.outcome(),
                row.errorCode(),
                payloadNode
            );
            return MessageDigest.isEqual(recomputed, row.eventHash()) ? "VALID" : "HASH_MISMATCH";
        } catch (RuntimeException ex) {
            return "HASH_MISMATCH";
        }
    }

    private Object parseRedactedPayloadSafe(String payloadText) {
        if (payloadText == null || payloadText.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(payloadText, Object.class);
        } catch (JacksonException ex) {
            return Map.of("raw", payloadText);
        }
    }

    public record ForensicAuditEventRecord(
        UUID id,
        String scopeType,
        UUID scopeId,
        UUID companyId,
        long seqNo,
        String eventType,
        UUID actorPrincipalId,
        String actorKind,
        String entityType,
        String entityId,
        String outcome,
        String errorCode,
        String prevHash,
        String eventHash,
        Instant createdAt,
        Object redactedPayload,
        String chainStatus
    ) {
    }

    private record ForensicRow(
        UUID id,
        String scopeType,
        UUID scopeId,
        UUID companyId,
        long seqNo,
        UUID actorPrincipalId,
        String actorKind,
        String operation,
        String entityType,
        String entityId,
        String outcome,
        String errorCode,
        String payloadText,
        byte[] prevHash,
        byte[] eventHash,
        Instant occurredAt
    ) {
    }

    private byte[] computeGenesisSeedHash(String scopeType, UUID scopeId) {
        String seed = "MC-AUDIT-2-GENESIS|" + scopeType + "|" + scopeId;
        return jcsCanonicalizer.sha256(seed.getBytes(StandardCharsets.UTF_8));
    }

    private byte[] computeEventHash(
        byte[] prevHash,
        String scopeType,
        UUID scopeId,
        UUID companyId,
        long seqNo,
        UUID actorPrincipalId,
        String actorKind,
        String operation,
        String entityType,
        String entityId,
        String outcome,
        String errorCode,
        JsonNode payloadNode
    ) {
        CanonicalAuditEnvelope envelope = new CanonicalAuditEnvelope(
            scopeType,
            scopeId == null ? null : scopeId.toString(),
            companyId == null ? null : companyId.toString(),
            seqNo,
            actorPrincipalId == null ? null : actorPrincipalId.toString(),
            actorKind,
            operation,
            entityType,
            entityId,
            outcome,
            errorCode,
            payloadNode
        );
        String jcs = jcsCanonicalizer.canonicalizeObject(envelope);
        return jcsCanonicalizer.sha256Concat(prevHash, jcs.getBytes(StandardCharsets.UTF_8));
    }

    private static Map<String, Object> redactMap(Map<String, Object> input) {
        if (input == null || input.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> clean = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : input.entrySet()) {
            String key = entry.getKey();
            if (REDACTED_KEYS.contains(key)) {
                clean.put(key, "[REDACTED]");
            } else {
                clean.put(key, entry.getValue());
            }
        }
        return clean;
    }

    public record CanonicalAuditEnvelope(
        String scopeType,
        String scopeId,
        String companyId,
        long seqNo,
        String actorPrincipalId,
        String actorKind,
        String operation,
        String entityType,
        String entityId,
        String outcome,
        String errorCode,
        JsonNode payload
    ) {
    }

    private record TailRow(long nextSeq, byte[] lastEventHash) {
    }

    private record StreamTailRow(UUID scopeId, String scopeType, long nextSeq, byte[] lastEventHash) {
    }

    private record StoredEventRow(
        String scopeType,
        UUID scopeId,
        UUID companyId,
        long seqNo,
        UUID actorPrincipalId,
        String actorKind,
        String operation,
        String entityType,
        String entityId,
        String outcome,
        String errorCode,
        String payloadText,
        byte[] prevHash,
        byte[] eventHash
    ) {
    }
}
