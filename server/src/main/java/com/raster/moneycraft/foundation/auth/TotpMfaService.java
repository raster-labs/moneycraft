package com.raster.moneycraft.foundation.auth;

import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.authority.AdminReceiptService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.crypto.TinkCryptoService;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.OidcClockSource;
import com.raster.moneycraft.foundation.tenant.TenantContextHolder;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * RFC 6238 TOTP MFA enrollment, verification, recovery-code, and disablement service backed by
 * {@code ma_totp_factor} inside Protected Authority DB (W8-SRV-012).
 */
@Service
public class TotpMfaService {

    public static final String DEFAULT_ISSUER = "MoneyCraft";
    public static final int DEFAULT_DIGITS = 6;
    public static final int DEFAULT_PERIOD_SECONDS = 30;
    private static final int RECOVERY_CODE_COUNT = 8;
    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final AuthorityGuard authorityGuard;
    private final AuthService authService;
    private final StepUpAuthService stepUpAuthService;
    private final TinkCryptoService tinkCryptoService;
    private final Argon2PasswordEncoder passwordEncoder;
    private final OidcClockSource clockSource;
    private final AdminReceiptService adminReceiptService;
    private final AuditChainService auditChainService;
    private final ObjectMapper objectMapper;
    private final JdbcTemplate authorityJdbcTemplate;
    private final TransactionTemplate authorityTxTemplate;
    private final TransactionTemplate businessTxTemplate;

    public TotpMfaService(
        AuthorityGuard authorityGuard,
        AuthService authService,
        StepUpAuthService stepUpAuthService,
        TinkCryptoService tinkCryptoService,
        Argon2PasswordEncoder passwordEncoder,
        OidcClockSource clockSource,
        AdminReceiptService adminReceiptService,
        AuditChainService auditChainService,
        ObjectMapper objectMapper,
        @Qualifier("authorityJdbcTemplate") JdbcTemplate authorityJdbcTemplate,
        @Qualifier("authorityTransactionManager") PlatformTransactionManager authorityTransactionManager,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this.authorityGuard = authorityGuard;
        this.authService = authService;
        this.stepUpAuthService = stepUpAuthService;
        this.tinkCryptoService = tinkCryptoService;
        this.passwordEncoder = passwordEncoder;
        this.clockSource = clockSource;
        this.adminReceiptService = adminReceiptService;
        this.auditChainService = auditChainService;
        this.objectMapper = objectMapper;
        this.authorityJdbcTemplate = authorityJdbcTemplate;
        this.authorityTxTemplate = new TransactionTemplate(authorityTransactionManager);
        this.businessTxTemplate = new TransactionTemplate(businessTransactionManager);
    }

    public AuthDtos.TotpStatusDto getStatus(MoneyCraftPrincipal principal) {
        List<TotpFactorRow> rows = authorityJdbcTemplate.query(
            """
            SELECT id, principal_id, label, encrypted_secret, key_id, issuer_name,
                   digits, period_seconds, state, recovery_codes_hashes_json::text AS recovery_json,
                   last_verified_step, enrolled_at, activated_at
              FROM ma_totp_factor
             WHERE principal_id = ?
               AND state IN ('ACTIVE', 'PENDING_VERIFICATION')
             ORDER BY CASE WHEN state = 'ACTIVE' THEN 0 ELSE 1 END, enrolled_at DESC
             LIMIT 1
            """,
            (rs, rowNum) -> mapRow(rs),
            principal.principalId()
        );
        if (rows.isEmpty()) {
            return new AuthDtos.TotpStatusDto(false, null, null, "NOT_ENROLLED", 0, null, null);
        }
        TotpFactorRow row = rows.getFirst();
        List<String> remaining = parseStringList(row.recoveryHashesJson());
        return new AuthDtos.TotpStatusDto(
            "ACTIVE".equals(row.state()),
            row.id(),
            row.label(),
            row.state(),
            remaining.size(),
            row.enrolledAt(),
            row.activatedAt()
        );
    }

    public AuthDtos.TotpEnrollResponse enroll(
        MoneyCraftPrincipal principal,
        AuthDtos.TotpEnrollRequest request
    ) {
        authorityGuard.assertWritable();
        String label = (request != null && request.label() != null && !request.label().isBlank())
            ? request.label().trim()
            : "Authenticator App";
        if (label.length() > 120) {
            label = label.substring(0, 120);
        }

        byte[] rawSecret = new byte[20];
        SECURE_RANDOM.nextBytes(rawSecret);
        String base32Secret = encodeBase32(rawSecret);

        List<String> recoveryCodesOnce = new ArrayList<>(RECOVERY_CODE_COUNT);
        List<String> hashedRecoveryCodes = new ArrayList<>(RECOVERY_CODE_COUNT);
        for (int i = 0; i < RECOVERY_CODE_COUNT; i++) {
            String code = generateRecoveryCode();
            recoveryCodesOnce.add(code);
            hashedRecoveryCodes.add(passwordEncoder.encode(code));
        }

        UUID factorId = UUID.randomUUID();
        byte[] aad = buildAad(principal.principalId(), factorId);
        byte[] encryptedSecret = tinkCryptoService.encryptGcm(aad, rawSecret);
        String keyId = "tink-gcm-v1";
        String recoveryHashesJson = toJson(hashedRecoveryCodes);
        String finalLabel = label;

        authorityTxTemplate.executeWithoutResult(status -> {
            authorityJdbcTemplate.update(
                """
                UPDATE ma_totp_factor
                   SET state = 'REVOKED',
                       revoked_at = clock_timestamp(),
                       revoked_by = ?
                 WHERE principal_id = ? AND state = 'PENDING_VERIFICATION'
                """,
                principal.principalId(),
                principal.principalId()
            );

            authorityJdbcTemplate.update(
                """
                INSERT INTO ma_totp_factor (
                    id, principal_id, label, encrypted_secret, key_id,
                    issuer_name, digits, period_seconds, state, recovery_codes_hashes_json
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PENDING_VERIFICATION', ?::jsonb)
                """,
                factorId,
                principal.principalId(),
                finalLabel,
                encryptedSecret,
                keyId,
                DEFAULT_ISSUER,
                (short) DEFAULT_DIGITS,
                (short) DEFAULT_PERIOD_SECONDS,
                recoveryHashesJson
            );
        });

        UUID installationId = authService.requireActiveInstallationId();
        TenantContextHolder.callWithSystemBypass("totp-enroll-audit", () -> {
            businessTxTemplate.executeWithoutResult(status -> {
                adminReceiptService.recordAndMirrorAdminReceipt(
                    installationId,
                    principal.principalId(),
                    null,
                    "TOTP_ENROLL",
                    "TOTP_FACTOR",
                    factorId.toString(),
                    null,
                    null,
                    Map.of("label", finalLabel)
                );
                auditChainService.appendInstallationEvent(
                    installationId,
                    principal.principalId(),
                    principal.kind(),
                    "TOTP_ENROLL",
                    "TOTP_FACTOR",
                    factorId.toString(),
                    "SUCCESS",
                    null,
                    Map.of("label", finalLabel, "state", "PENDING_VERIFICATION")
                );
            });
            return null;
        });

        String accountLabel = URLEncoder.encode(DEFAULT_ISSUER + ":" + principal.username(), StandardCharsets.UTF_8);
        String issuerParam = URLEncoder.encode(DEFAULT_ISSUER, StandardCharsets.UTF_8);
        String otpauthUri = "otpauth://totp/" + accountLabel
            + "?secret=" + base32Secret
            + "&issuer=" + issuerParam
            + "&algorithm=SHA1&digits=" + DEFAULT_DIGITS
            + "&period=" + DEFAULT_PERIOD_SECONDS;

        return new AuthDtos.TotpEnrollResponse(
            factorId,
            finalLabel,
            DEFAULT_ISSUER,
            base32Secret,
            otpauthUri,
            List.copyOf(recoveryCodesOnce),
            DEFAULT_DIGITS,
            DEFAULT_PERIOD_SECONDS,
            "PENDING_VERIFICATION"
        );
    }

    public AuthDtos.TotpStatusDto verify(
        MoneyCraftPrincipal principal,
        AuthDtos.TotpVerifyRequest request
    ) {
        authorityGuard.assertWritable();
        if (request == null || request.code() == null || request.code().isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-TOTP-CODE-REQUIRED",
                "TOTP Verification Code Required",
                "Provide a 6-digit authenticator code or recovery code."
            );
        }
        String supplied = request.code().trim().replace(" ", "");

        TotpFactorRow factor = authorityTxTemplate.execute(status -> {
            List<TotpFactorRow> rows;
            if (request.factorId() != null) {
                rows = authorityJdbcTemplate.query(
                    """
                    SELECT id, principal_id, label, encrypted_secret, key_id, issuer_name,
                           digits, period_seconds, state, recovery_codes_hashes_json::text AS recovery_json,
                           last_verified_step, enrolled_at, activated_at
                      FROM ma_totp_factor
                     WHERE principal_id = ? AND id = ? AND state IN ('PENDING_VERIFICATION', 'ACTIVE')
                       FOR UPDATE
                    """,
                    (rs, rowNum) -> mapRow(rs),
                    principal.principalId(),
                    request.factorId()
                );
            } else {
                rows = authorityJdbcTemplate.query(
                    """
                    SELECT id, principal_id, label, encrypted_secret, key_id, issuer_name,
                           digits, period_seconds, state, recovery_codes_hashes_json::text AS recovery_json,
                           last_verified_step, enrolled_at, activated_at
                      FROM ma_totp_factor
                     WHERE principal_id = ? AND state IN ('PENDING_VERIFICATION', 'ACTIVE')
                     ORDER BY CASE WHEN state = 'PENDING_VERIFICATION' THEN 0 ELSE 1 END, enrolled_at DESC
                     LIMIT 1
                       FOR UPDATE
                    """,
                    (rs, rowNum) -> mapRow(rs),
                    principal.principalId()
                );
            }
            if (rows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-TOTP-NOT-ENROLLED",
                    "TOTP Factor Not Found",
                    "No pending or active TOTP factor exists for this principal."
                );
            }

            TotpFactorRow row = rows.getFirst();
            byte[] secret = tinkCryptoService.decryptGcm(
                buildAad(principal.principalId(), row.id()),
                row.encryptedSecret()
            );

            long currentStep = clockSource.instant().getEpochSecond() / row.periodSeconds();
            Long matchedStep = matchTotpStep(secret, supplied, currentStep, row.digits());
            List<String> hashes = new ArrayList<>(parseStringList(row.recoveryHashesJson()));
            boolean usedRecoveryCode = false;

            if (matchedStep != null) {
                if (row.lastVerifiedStep() != null && matchedStep <= row.lastVerifiedStep()) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-TOTP-CODE-REPLAYED",
                        "TOTP Code Already Used",
                        "This TOTP time-step code was already verified; wait for the next 30-second code."
                    );
                }
            } else if ("ACTIVE".equals(row.state())) {
                int matchedIdx = -1;
                for (int i = 0; i < hashes.size(); i++) {
                    if (passwordEncoder.matches(supplied.toUpperCase(Locale.ROOT), hashes.get(i))) {
                        matchedIdx = i;
                        break;
                    }
                }
                if (matchedIdx < 0) {
                    throw new MoneyCraftException(
                        HttpStatus.UNAUTHORIZED,
                        "MC-TOTP-CODE-INVALID",
                        "Invalid TOTP Code",
                        "Supplied TOTP or recovery code did not match."
                    );
                }
                hashes.remove(matchedIdx);
                usedRecoveryCode = true;
            } else {
                throw new MoneyCraftException(
                    HttpStatus.UNAUTHORIZED,
                    "MC-TOTP-CODE-INVALID",
                    "Invalid TOTP Enrollment Code",
                    "Supplied 6-digit TOTP code did not match the enrolled authenticator seed."
                );
            }

            OffsetDateTime nowTs = OffsetDateTime.ofInstant(clockSource.instant(), ZoneOffset.UTC);
            if ("PENDING_VERIFICATION".equals(row.state())) {
                authorityJdbcTemplate.update(
                    """
                    UPDATE ma_totp_factor
                       SET state = 'REVOKED',
                           revoked_at = ?,
                           revoked_by = ?
                     WHERE principal_id = ? AND state = 'ACTIVE' AND id <> ?
                    """,
                    nowTs,
                    principal.principalId(),
                    principal.principalId(),
                    row.id()
                );
                authorityJdbcTemplate.update(
                    """
                    UPDATE ma_totp_factor
                       SET state = 'ACTIVE',
                           activated_at = ?,
                           last_verified_step = ?
                     WHERE id = ?
                    """,
                    nowTs,
                    matchedStep,
                    row.id()
                );
            } else if (usedRecoveryCode) {
                authorityJdbcTemplate.update(
                    """
                    UPDATE ma_totp_factor
                       SET recovery_codes_hashes_json = ?::jsonb
                     WHERE id = ?
                    """,
                    toJson(hashes),
                    row.id()
                );
            } else {
                authorityJdbcTemplate.update(
                    """
                    UPDATE ma_totp_factor
                       SET last_verified_step = ?
                     WHERE id = ?
                    """,
                    matchedStep,
                    row.id()
                );
            }
            return row;
        });

        UUID installationId = authService.requireActiveInstallationId();
        TenantContextHolder.callWithSystemBypass("totp-verify-audit", () -> {
            businessTxTemplate.executeWithoutResult(status ->
                auditChainService.appendInstallationEvent(
                    installationId,
                    principal.principalId(),
                    principal.kind(),
                    "TOTP_VERIFY",
                    "TOTP_FACTOR",
                    factor.id().toString(),
                    "SUCCESS",
                    null,
                    Map.of("previousState", factor.state(), "label", factor.label())
                )
            );
            return null;
        });

        return getStatus(principal);
    }

    public void disable(
        MoneyCraftPrincipal principal,
        AuthDtos.TotpDisableRequest request,
        UUID stepUpIntentId
    ) {
        authorityGuard.assertWritable();
        if (stepUpIntentId != null) {
            stepUpAuthService.verifyAndConsumeResourceStepUpIntent(
                stepUpIntentId,
                principal.principalId(),
                Set.of("TOTP_DISABLE"),
                principal.principalId().toString(),
                false
            );
        } else if (request != null && request.password() != null && !request.password().isEmpty()) {
            List<String> pwRows = authorityJdbcTemplate.query(
                "SELECT argon2id_hash FROM ma_password WHERE principal_id = ?",
                (rs, rowNum) -> rs.getString("argon2id_hash"),
                principal.principalId()
            );
            if (pwRows.isEmpty() || !passwordEncoder.matches(request.password(), pwRows.getFirst())) {
                throw new MoneyCraftException(
                    HttpStatus.UNAUTHORIZED,
                    "MC-STEP-UP-INVALID-CREDENTIALS",
                    "Password Verification Failed",
                    "Current password or fresh TOTP_DISABLE step-up proof is required to disable TOTP."
                );
            }
        } else {
            throw new MoneyCraftException(
                HttpStatus.FORBIDDEN,
                "MC-STEP-UP-REQUIRED",
                "Step-Up Proof or Current Password Required",
                "Supply a TOTP_DISABLE step-up proof header or current password to disable TOTP MFA."
            );
        }

        int revoked = authorityTxTemplate.execute(status ->
            authorityJdbcTemplate.update(
                """
                UPDATE ma_totp_factor
                   SET state = 'REVOKED',
                       revoked_at = clock_timestamp(),
                       revoked_by = ?
                 WHERE principal_id = ?
                   AND state IN ('ACTIVE', 'PENDING_VERIFICATION')
                """,
                principal.principalId(),
                principal.principalId()
            )
        );
        if (revoked == 0) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-TOTP-NOT-ENROLLED",
                "No Active TOTP Factor",
                "Principal does not currently have an enrolled TOTP factor."
            );
        }

        UUID installationId = authService.requireActiveInstallationId();
        TenantContextHolder.callWithSystemBypass("totp-disable-audit", () -> {
            businessTxTemplate.executeWithoutResult(status -> {
                adminReceiptService.recordAndMirrorAdminReceipt(
                    installationId,
                    principal.principalId(),
                    null,
                    "TOTP_DISABLE",
                    "TOTP_FACTOR",
                    principal.principalId().toString(),
                    null,
                    null,
                    Map.of("revokedCount", revoked)
                );
                auditChainService.appendInstallationEvent(
                    installationId,
                    principal.principalId(),
                    principal.kind(),
                    "TOTP_DISABLE",
                    "TOTP_FACTOR",
                    principal.principalId().toString(),
                    "SUCCESS",
                    null,
                    Map.of("revokedCount", revoked)
                );
            });
            return null;
        });
    }

    public static String generateTotpCode(byte[] secret, long timeStep, int digits) {
        try {
            byte[] counter = ByteBuffer.allocate(8).putLong(timeStep).array();
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret, "HmacSHA1"));
            byte[] hash = mac.doFinal(counter);
            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                | ((hash[offset + 1] & 0xFF) << 16)
                | ((hash[offset + 2] & 0xFF) << 8)
                | (hash[offset + 3] & 0xFF);
            int modulo = digits == 8 ? 100_000_000 : 1_000_000;
            int otp = binary % modulo;
            return String.format(Locale.ROOT, "%0" + digits + "d", otp);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to compute RFC 6238 TOTP code", ex);
        }
    }

    public static Long matchTotpStep(byte[] secret, String suppliedCode, long currentStep, int digits) {
        for (long delta = -1L; delta <= 1L; delta++) {
            long candidateStep = currentStep + delta;
            if (candidateStep < 0L) {
                continue;
            }
            if (generateTotpCode(secret, candidateStep, digits).equals(suppliedCode)) {
                return candidateStep;
            }
        }
        return null;
    }

    public static String encodeBase32(byte[] data) {
        StringBuilder sb = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0;
        int bitsLeft = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                int idx = (buffer >> (bitsLeft - 5)) & 0x1F;
                sb.append(BASE32_ALPHABET.charAt(idx));
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            int idx = (buffer << (5 - bitsLeft)) & 0x1F;
            sb.append(BASE32_ALPHABET.charAt(idx));
        }
        return sb.toString();
    }

    public static byte[] decodeBase32(String base32) {
        String cleaned = base32.trim().replace("=", "").replace(" ", "").toUpperCase(Locale.ROOT);
        byte[] out = new byte[(cleaned.length() * 5) / 8];
        int buffer = 0;
        int bitsLeft = 0;
        int pos = 0;
        for (int i = 0; i < cleaned.length(); i++) {
            int val = BASE32_ALPHABET.indexOf(cleaned.charAt(i));
            if (val < 0) {
                throw new IllegalArgumentException("Invalid Base32 character: " + cleaned.charAt(i));
            }
            buffer = (buffer << 5) | val;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                out[pos++] = (byte) ((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return out;
    }

    private static String generateRecoveryCode() {
        StringBuilder sb = new StringBuilder(9);
        for (int i = 0; i < 8; i++) {
            if (i == 4) {
                sb.append('-');
            }
            sb.append(BASE32_ALPHABET.charAt(SECURE_RANDOM.nextInt(BASE32_ALPHABET.length())));
        }
        return sb.toString();
    }

    private static byte[] buildAad(UUID principalId, UUID factorId) {
        return ("ma_totp_factor|" + principalId + "|" + factorId).getBytes(StandardCharsets.UTF_8);
    }

    private static TotpFactorRow mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new TotpFactorRow(
            rs.getObject("id", UUID.class),
            rs.getObject("principal_id", UUID.class),
            rs.getString("label"),
            rs.getBytes("encrypted_secret"),
            rs.getString("key_id"),
            rs.getString("issuer_name"),
            rs.getShort("digits"),
            rs.getShort("period_seconds"),
            rs.getString("state"),
            rs.getString("recovery_json"),
            rs.getObject("last_verified_step", Long.class),
            rs.getObject("enrolled_at", OffsetDateTime.class),
            rs.getObject("activated_at", OffsetDateTime.class)
        );
    }

    private List<String> parseStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() { });
        } catch (JacksonException ignored) {
            return List.of();
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize TOTP JSON", ex);
        }
    }

    private record TotpFactorRow(
        UUID id,
        UUID principalId,
        String label,
        byte[] encryptedSecret,
        String keyId,
        String issuerName,
        int digits,
        int periodSeconds,
        String state,
        String recoveryHashesJson,
        Long lastVerifiedStep,
        OffsetDateTime enrolledAt,
        OffsetDateTime activatedAt
    ) {
    }
}
