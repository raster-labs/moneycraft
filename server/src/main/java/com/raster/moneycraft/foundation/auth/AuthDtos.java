package com.raster.moneycraft.foundation.auth;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.raster.moneycraft.foundation.authority.InstallationSecurityState;
import com.raster.moneycraft.foundation.security.CompanyGrantInfo;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.SystemRole;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record SystemStatusResponse(
        InstallationSecurityState securityState,
        long fenceEpoch,
        String version,
        String quarantineReason
    ) {
    }

    public record InitialiseInstallationRequest(
        String installationLabel,
        String ownerUsername,
        String ownerDisplayName,
        String password
    ) {
    }

    public record InitialiseInstallationResponse(
        UUID installationId,
        AuthenticatedPrincipalDto ownerPrincipal,
        String recoveryReceiptCode
    ) {
    }

    public record CompanyGrantSummaryDto(
        UUID grantId,
        UUID companyId,
        CompanyRole roleCode,
        List<String> voucherTypeAllowlist,
        Integer backdatedDaysLimit,
        boolean exportPermitted
    ) {
        public static CompanyGrantSummaryDto from(CompanyGrantInfo info) {
            return new CompanyGrantSummaryDto(
                info.grantId(),
                info.companyId(),
                info.roleCode(),
                info.voucherTypeAllowlist(),
                info.backdatedDaysLimit(),
                info.exportPermitted()
            );
        }
    }

    public record AuthenticatedPrincipalDto(
        UUID principalId,
        String username,
        String displayName,
        List<SystemRole> systemRoles,
        List<CompanyGrantSummaryDto> companyGrants,
        boolean passkeyEnrolled,
        boolean superAdmin,
        String csrfToken
    ) {
        public AuthenticatedPrincipalDto(
            UUID principalId,
            String username,
            String displayName,
            List<SystemRole> systemRoles,
            List<CompanyGrantSummaryDto> companyGrants,
            boolean passkeyEnrolled,
            String csrfToken
        ) {
            this(
                principalId,
                username,
                displayName,
                systemRoles,
                companyGrants,
                passkeyEnrolled,
                false,
                csrfToken
            );
        }

        public static AuthenticatedPrincipalDto from(MoneyCraftPrincipal principal, String csrfToken) {
            List<CompanyGrantSummaryDto> mappedGrants = principal.companyGrants().stream()
                .map(CompanyGrantSummaryDto::from)
                .toList();
            return new AuthenticatedPrincipalDto(
                principal.principalId(),
                principal.username(),
                principal.displayName(),
                principal.systemRoles(),
                mappedGrants,
                principal.passkeyEnrolled(),
                principal.superAdmin(),
                csrfToken
            );
        }
    }

    public record LoginRequest(String username, String password) {
    }

    public record PasswordStepUpRequest(
        String password,
        UUID targetProfileId,
        String action,
        Long expectedRevision,
        String targetResourceRef
    ) {
        public PasswordStepUpRequest(
            String password,
            UUID targetProfileId,
            String action,
            Long expectedRevision
        ) {
            this(password, targetProfileId, action, expectedRevision, null);
        }
    }

    public record PasswordStepUpResponse(
        UUID stepUpIntentId,
        OffsetDateTime expiresAt,
        String action,
        UUID targetProfileId,
        Long expectedRevision,
        String targetResourceRef
    ) {
        public PasswordStepUpResponse(
            UUID stepUpIntentId,
            OffsetDateTime expiresAt,
            String action,
            UUID targetProfileId,
            Long expectedRevision
        ) {
            this(stepUpIntentId, expiresAt, action, targetProfileId, expectedRevision, null);
        }
    }

    public record PasskeySummaryDto(
        UUID id,
        String label,
        UUID aaguid,
        long signCount,
        boolean backupEligible,
        boolean backupState,
        String state,
        OffsetDateTime createdAt,
        OffsetDateTime lastUsedAt,
        OffsetDateTime revokedAt
    ) {
    }

    public record TotpEnrollRequest(String label) {
    }

    public record TotpEnrollResponse(
        UUID factorId,
        String label,
        String issuerName,
        String base32Secret,
        String otpauthUri,
        List<String> recoveryCodesOnce,
        int digits,
        int periodSeconds,
        String state
    ) {
    }

    public record TotpVerifyRequest(UUID factorId, String code) {
    }

    public record TotpDisableRequest(String password) {
    }

    public record TotpStatusDto(
        boolean enrolled,
        UUID factorId,
        String label,
        String state,
        int remainingRecoveryCodes,
        OffsetDateTime enrolledAt,
        OffsetDateTime activatedAt
    ) {
    }

    public record SuperAdminDesignationRequest(String reason) {
    }

    public record SuperAdminDesignationDto(
        UUID principalId,
        String username,
        String state,
        String ceremonySource,
        String ceremonyReason,
        OffsetDateTime designatedAt,
        OffsetDateTime revokedAt
    ) {
    }

    public record NativeAuthorizeApproveRequest(
        @JsonProperty("client_id") String clientId,
        @JsonProperty("redirect_uri") String redirectUri,
        String scope,
        String state,
        String nonce,
        @JsonProperty("code_challenge") String codeChallenge,
        @JsonProperty("code_challenge_method") String codeChallengeMethod,
        String nativeAuthorizeQuery
    ) {
    }

    public record NativeAuthorizeApproveResponse(
        String redirectUri,
        String code,
        String state
    ) {
    }

    public record NativeTokenResponseDto(
        @JsonProperty("token_type") String tokenType,
        @JsonProperty("access_token") String accessToken,
        @JsonProperty("refresh_token") String refreshToken,
        @JsonProperty("id_token") String idToken,
        @JsonProperty("expires_in") long expiresIn,
        String scope
    ) {
    }

    public record NativeOidcDiscoveryDto(
        String issuer,
        @JsonProperty("authorization_endpoint") String authorizationEndpoint,
        @JsonProperty("token_endpoint") String tokenEndpoint,
        @JsonProperty("revocation_endpoint") String revocationEndpoint,
        @JsonProperty("jwks_uri") String jwksUri,
        @JsonProperty("response_types_supported") List<String> responseTypesSupported,
        @JsonProperty("grant_types_supported") List<String> grantTypesSupported,
        @JsonProperty("code_challenge_methods_supported") List<String> codeChallengeMethodsSupported,
        @JsonProperty("token_endpoint_auth_methods_supported") List<String> tokenEndpointAuthMethodsSupported,
        @JsonProperty("id_token_signing_alg_values_supported") List<String> idTokenSigningAlgValuesSupported,
        @JsonProperty("public_key_pem") String publicKeyPem
    ) {
    }

    public record PasskeyRegisterOptionsRequest(String label) {
    }

    public record PasskeyRpDto(String name, String id) {
    }

    public record PasskeyUserDto(String id, String name, String displayName) {
    }

    public record PasskeyCredParamDto(String type, int alg) {
    }

    public record PasskeyCredentialDescriptorDto(String id, String type) {
    }

    public record PasskeyCreationOptionsResponse(
        String challenge,
        PasskeyRpDto rp,
        PasskeyUserDto user,
        List<PasskeyCredParamDto> pubKeyCredParams,
        long timeout,
        String attestation,
        List<PasskeyCredentialDescriptorDto> excludeCredentials
    ) {
    }

    public record PasskeyRegisterVerifyRequest(
        String label,
        String credentialId,
        String rawId,
        String type,
        String clientDataJSON,
        String attestationObject
    ) {
    }

    public record PasskeyAuthOptionsRequest(String username) {
    }

    public record PasskeyRequestOptionsResponse(
        String challenge,
        String rpId,
        long timeout,
        String userVerification,
        List<PasskeyCredentialDescriptorDto> allowCredentials
    ) {
    }

    public record PasskeyAuthVerifyRequest(
        String credentialId,
        String rawId,
        String type,
        String clientDataJSON,
        String authenticatorData,
        String signature,
        String userHandle
    ) {
    }

    public record OidcAuthorizeResponse(String authorizationUrl, String state) {
    }

    public record OidcCallbackRequest(String code, String state) {
    }

    public record CreateOidcIssuerRequest(
        String registrationId,
        String displayName,
        String issuerUri,
        String authorizationUri,
        String tokenUri,
        String jwksUri,
        String userinfoUri,
        String clientId,
        String clientSecret,
        String scopes,
        String linkPrincipalUsername,
        String linkSubject
    ) {
    }

    public record OidcIssuerDto(
        UUID issuerId,
        String registrationId,
        String displayName,
        String issuerUri,
        String clientId,
        boolean pkceRequired,
        String state
    ) {
        public OidcIssuerDto(
            UUID issuerId,
            String registrationId,
            String displayName,
            String issuerUri,
            String clientId,
            boolean pkceRequired
        ) {
            this(issuerId, registrationId, displayName, issuerUri, clientId, pkceRequired, "ENABLED");
        }
    }

    public record UpdateOidcIssuerRequest(
        String state,
        String displayName,
        String scopes
    ) {
    }

    public record OidcLinkDto(
        UUID id,
        UUID principalId,
        String username,
        UUID issuerId,
        String issuerRegistrationId,
        String subject,
        String externalEmail,
        String state,
        OffsetDateTime linkedAt,
        OffsetDateTime lastVerifiedAt
    ) {
    }

    public record CreateOidcLinkRequest(
        String principalRef,
        UUID issuerId,
        String subject,
        String externalEmail
    ) {
    }

    public record PublicOidcIssuerDto(
        UUID id,
        String registrationId,
        String displayName
    ) {
    }

    public record CreatePrincipalRequest(
        String username,
        String displayName,
        String email,
        String password,
        List<SystemRole> systemRoles
    ) {
    }

    public record AdminPrincipalRecordDto(
        UUID id,
        String username,
        String displayName,
        List<SystemRole> systemRoles,
        boolean active,
        String principalKind,
        String status,
        boolean superAdmin,
        OffsetDateTime lockedUntil,
        int failedLoginCount,
        OffsetDateTime createdAt,
        List<CompanyGrantSummaryDto> companyGrants
    ) {
        public AdminPrincipalRecordDto(
            UUID id,
            String username,
            String displayName,
            List<SystemRole> systemRoles,
            boolean active
        ) {
            this(
                id,
                username,
                displayName,
                systemRoles,
                active,
                "PERSON",
                active ? "ENABLED" : "DISABLED",
                false,
                null,
                0,
                null,
                List.of()
            );
        }
    }

    public record UpdatePrincipalStatusRequest(
        String status,
        String reason
    ) {
    }

    public record ResetPrincipalPasswordRequest(
        String newPassword,
        Boolean mustChangePassword,
        String reason
    ) {
    }

    public record PasswordResetResultDto(
        UUID principalId,
        String username,
        boolean mustChangePassword,
        int sessionsRevoked,
        OffsetDateTime resetAt
    ) {
    }

    public record AssignCompanyGrantRequest(
        UUID companyId,
        @JsonAlias("roleName") CompanyRole roleCode,
        List<String> permissions,
        List<String> voucherTypeAllowlist,
        Integer backdatedDaysLimit,
        Boolean exportPermitted
    ) {
    }

    public record CreateServiceKeyRequest(
        String label,
        @JsonAlias("companyAllowlist") List<UUID> companyIds,
        List<String> endpointAllowlist,
        OffsetDateTime expiresAt,
        List<String> scopes,
        Integer expiresInDays
    ) {
        public CreateServiceKeyRequest(
            String label,
            List<UUID> companyIds,
            List<String> endpointAllowlist,
            OffsetDateTime expiresAt
        ) {
            this(label, companyIds, endpointAllowlist, expiresAt, null, null);
        }
    }

    public record CreatedServiceKeyResponse(
        UUID keyId,
        String label,
        String keyPrefix,
        String rawSecretOnce,
        OffsetDateTime expiresAt
    ) {
        @JsonProperty("plaintextKey")
        public String plaintextKey() {
            return rawSecretOnce;
        }
    }

    public record ServiceKeySummaryDto(
        UUID keyId,
        UUID principalId,
        String label,
        String keyPrefix,
        String maskedPrefix,
        List<String> scopes,
        List<UUID> companyAllowlist,
        List<String> endpointAllowlist,
        String state,
        OffsetDateTime expiresAt,
        OffsetDateTime lastUsedAt,
        OffsetDateTime revokedAt,
        OffsetDateTime createdAt
    ) {
    }

    public record AuditChainVerifyResponseDto(
        boolean verified,
        long checkedEventCount,
        String tailHashSha256,
        String verifiedAt,
        String failureDetail,
        Long failureSequenceNo,
        boolean quarantined,
        String quarantineReason
    ) {
        public AuditChainVerifyResponseDto(
            boolean verified,
            long checkedEventCount,
            String tailHashSha256,
            String verifiedAt,
            String failureDetail
        ) {
            this(verified, checkedEventCount, tailHashSha256, verifiedAt, failureDetail, null, false, null);
        }
    }

    public record AuditForensicEventDto(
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
        String createdAt,
        Object redactedPayload,
        String chainStatus
    ) {
    }

    public record AuditForensicEventsResponseDto(
        boolean quarantined,
        String quarantineReason,
        int returnedCount,
        List<AuditForensicEventDto> events
    ) {
    }

    public record EnterQuarantineRequest(String reason) {
    }

    public record RecoverQuarantineRequest(String recoveryReceipt, String recoveryReceiptCode) {
        public String resolvedReceipt() {
            if (recoveryReceipt != null && !recoveryReceipt.isBlank()) {
                return recoveryReceipt.trim();
            }
            if (recoveryReceiptCode != null && !recoveryReceiptCode.isBlank()) {
                return recoveryReceiptCode.trim();
            }
            return "";
        }
    }
}
