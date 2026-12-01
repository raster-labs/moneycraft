package com.raster.moneycraft.desktop.auth;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Redacted credential holder for an authenticated native PERSON session (SWG-002, DEV-004, GAP-W1-SWG-010).
 */
public record StoredNativeCredentials(
    String issuerUri,
    String subject,
    String audience,
    String accessToken,
    String refreshToken,
    Instant expiresAt,
    List<String> scopes
) {
    public StoredNativeCredentials {
        Objects.requireNonNull(issuerUri, "issuerUri must not be null");
        Objects.requireNonNull(subject, "subject must not be null");
        Objects.requireNonNull(audience, "audience must not be null");
        Objects.requireNonNull(expiresAt, "expiresAt must not be null");
        boolean hasAccess = accessToken != null && !accessToken.isBlank();
        boolean hasRefresh = refreshToken != null && !refreshToken.isBlank();
        if (!hasAccess && !hasRefresh) {
            throw new NativeAuthSecurityException("MC-TOKEN-EMPTY", "Access token must not be blank.");
        }
        if (hasAccess && accessToken.startsWith("mc_sk_")) {
            throw new NativeAuthSecurityException(
                "MC-NATIVE-SERVICE-KEY-FORBIDDEN",
                "Service API keys are prohibited inside interactive native PERSON credential storage."
            );
        }
        scopes = scopes == null ? List.of() : List.copyOf(scopes);
    }

    public boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    public boolean hasUsableAccessToken(Instant now) {
        return accessToken != null
            && !accessToken.isBlank()
            && !PlatformSecretStoreCredentialVault.REFRESH_REQUIRED_SENTINEL.equals(accessToken)
            && !isExpired(now);
    }

    @Override
    public String toString() {
        return "StoredNativeCredentials[issuerUri=" + issuerUri
            + ", subject=" + subject
            + ", audience=" + audience
            + ", accessToken=" + (accessToken == null ? "null" : "[REDACTED]")
            + ", refreshToken=" + (refreshToken == null ? "null" : "[REDACTED]")
            + ", expiresAt=" + expiresAt
            + ", scopes=" + scopes + "]";
    }
}
