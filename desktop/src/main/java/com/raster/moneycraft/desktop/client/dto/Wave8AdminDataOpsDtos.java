package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Strongly-typed Wave 8 wire contracts for Protected Authority Admin Console (Principals, RBAC
 * Grants, {@code SUPER_ADMIN} Designations, Scoped Service API Keys, WebAuthn Passkeys, Enterprise
 * OIDC Issuers/Links, TOTP MFA, Wave 8 Step-Up Auth Proof), Fiscal Years &amp; Period Locks, and
 * {@code Alt+Y} Company Data Operations (Backup, Restore, Split Financial Year, Safe Data Repair)
 * ({@code W8-SWG-001}, {@code W8-SWG-005}).
 */
public final class Wave8AdminDataOpsDtos {

    private Wave8AdminDataOpsDtos() {
    }

    // =========================================================================
    // Sub-Domain D1: Principals, RBAC Grants, Service API Keys, Passkeys, OIDC, TOTP
    // =========================================================================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CompanyGrantSummaryDto(
        UUID grantId,
        UUID companyId,
        String roleCode,
        List<String> voucherTypeAllowlist,
        Integer backdatedDaysLimit,
        boolean exportPermitted
    ) {
        public CompanyGrantSummaryDto {
            voucherTypeAllowlist = voucherTypeAllowlist == null ? List.of() : List.copyOf(voucherTypeAllowlist);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CreatePrincipalRequest(
        String username,
        String displayName,
        String email,
        String password,
        List<String> systemRoles
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AdminPrincipalRecordDto(
        UUID id,
        String username,
        String displayName,
        List<String> systemRoles,
        boolean active,
        String principalKind,
        String status,
        boolean superAdmin,
        OffsetDateTime lockedUntil,
        int failedLoginCount,
        OffsetDateTime createdAt,
        List<CompanyGrantSummaryDto> companyGrants
    ) {
        public AdminPrincipalRecordDto {
            systemRoles = systemRoles == null ? List.of() : List.copyOf(systemRoles);
            companyGrants = companyGrants == null ? List.of() : List.copyOf(companyGrants);
        }

        public String effectiveStatus() {
            if (status != null && !status.isBlank()) {
                return status;
            }
            return active ? "ENABLED" : "DISABLED";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpdatePrincipalStatusRequest(
        String status,
        String reason
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ResetPrincipalPasswordRequest(
        String newPassword,
        Boolean mustChangePassword,
        String reason
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PasswordResetResultDto(
        UUID principalId,
        String username,
        boolean mustChangePassword,
        int sessionsRevoked,
        OffsetDateTime resetAt
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AssignCompanyGrantRequest(
        UUID companyId,
        String roleCode,
        List<String> permissions,
        List<String> voucherTypeAllowlist,
        Integer backdatedDaysLimit,
        Boolean exportPermitted
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SuperAdminDesignationRequest(
        String reason
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CreateServiceKeyRequest(
        String label,
        List<UUID> companyIds,
        List<String> endpointAllowlist,
        OffsetDateTime expiresAt,
        List<String> scopes,
        Integer expiresInDays
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CreatedServiceKeyResponse(
        UUID keyId,
        String label,
        String keyPrefix,
        String rawSecretOnce,
        String plaintextKey,
        OffsetDateTime expiresAt
    ) {
        public String effectivePlaintextKey() {
            if (plaintextKey != null && !plaintextKey.isBlank()) {
                return plaintextKey;
            }
            return rawSecretOnce != null ? rawSecretOnce : "";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        public ServiceKeySummaryDto {
            scopes = scopes == null ? List.of() : List.copyOf(scopes);
            companyAllowlist = companyAllowlist == null ? List.of() : List.copyOf(companyAllowlist);
            endpointAllowlist = endpointAllowlist == null ? List.of() : List.copyOf(endpointAllowlist);
        }

        public String effectiveMaskedPrefix() {
            if (maskedPrefix != null && !maskedPrefix.isBlank()) {
                return maskedPrefix;
            }
            return keyPrefix != null && !keyPrefix.isBlank() ? keyPrefix + "****" : "mc_sk_****";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OidcIssuerDto(
        UUID issuerId,
        String registrationId,
        String displayName,
        String issuerUri,
        String clientId,
        boolean pkceRequired,
        String state
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpdateOidcIssuerRequest(
        String state,
        String displayName,
        String scopes
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CreateOidcLinkRequest(
        String principalRef,
        UUID issuerId,
        String subject,
        String externalEmail
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TotpEnrollRequest(String label) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        public TotpEnrollResponse {
            recoveryCodesOnce = recoveryCodesOnce == null ? List.of() : List.copyOf(recoveryCodesOnce);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TotpVerifyRequest(UUID factorId, String code) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TotpDisableRequest(String password) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Wave8StepUpRequest(
        String password,
        UUID targetProfileId,
        String action,
        Long expectedRevision,
        String targetResourceRef
    ) {
        public static Wave8StepUpRequest forResource(String password, String action, String targetResourceRef) {
            return new Wave8StepUpRequest(password, null, action, null, targetResourceRef);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Wave8StepUpResponse(
        UUID stepUpIntentId,
        OffsetDateTime expiresAt,
        String action,
        UUID targetProfileId,
        Long expectedRevision,
        String targetResourceRef
    ) {
    }

    // =========================================================================
    // Sub-Domain D2: Fiscal Years & Period Locks (`If-Match` + Mandatory Reason)
    // =========================================================================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AccountingPeriodDto(
        UUID id,
        UUID fiscalYearId,
        int periodNo,
        String code,
        String periodCode,
        String name,
        LocalDate startDate,
        LocalDate endDate,
        String state,
        String lockedReason,
        long versionNo
    ) {
        public String effectiveCode() {
            if (periodCode != null && !periodCode.isBlank()) {
                return periodCode;
            }
            return code != null ? code : ("P" + periodNo);
        }

        public String resolvedIfMatchEtag() {
            return "\"v" + Math.max(1L, versionNo) + "\"";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FiscalYearLockDto(
        UUID id,
        UUID fiscalYearId,
        String code,
        String periodCode,
        String displayLabel,
        LocalDate startDate,
        LocalDate endDate,
        boolean closed,
        String state,
        long versionNo,
        List<AccountingPeriodDto> periods
    ) {
        public FiscalYearLockDto {
            periods = periods == null ? List.of() : List.copyOf(periods);
        }

        public UUID effectiveId() {
            return id != null ? id : fiscalYearId;
        }

        public String resolvedIfMatchEtag() {
            return "\"v" + Math.max(1L, versionNo) + "\"";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PatchPeriodStateRequest(
        String state,
        String reason
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LockFiscalYearRequest(
        Boolean closed,
        String state,
        String reason
    ) {
    }

    // =========================================================================
    // Sub-Domain D3: Alt+Y Company Data Operations (Backup / Restore / Split / Repair)
    // =========================================================================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CreateBackupRequest(
        String label,
        Boolean includeEditLog,
        String encryptWithPassword
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BackupSnapshotDto(
        UUID id,
        UUID companyId,
        String label,
        String format,
        boolean includeEditLog,
        boolean encrypted,
        String sha256Hex,
        long sizeBytes,
        Map<String, Integer> recordCounts,
        String status,
        UUID createdBy,
        Instant createdAt
    ) {
        public BackupSnapshotDto {
            recordCounts = recordCounts == null ? Map.of() : Map.copyOf(recordCounts);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RestoreCompanyRequest(
        UUID backupId,
        String backupZipBase64,
        String mode,
        String targetCompanyCode,
        String targetCompanyLegalName,
        String decryptionPassword,
        String confirmOverwriteCode,
        String expectedSha256Hex
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RestoreCompanyResultDto(
        UUID restoredCompanyId,
        String restoredCompanyCode,
        String mode,
        String verifiedSha256Hex,
        UUID safetyPreRestoreBackupId,
        int importedGroups,
        int importedLedgers,
        int importedStockItems,
        int importedVouchers,
        String trialBalanceDifference,
        boolean balanced,
        Instant restoredAt
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SplitPreviewRequest(
        LocalDate splitDate,
        String period1CompanyCode,
        String period2CompanyCode,
        String period1LegalName,
        String period2LegalName
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SplitExecuteRequest(
        LocalDate splitDate,
        String period1CompanyCode,
        String period2CompanyCode,
        String period1LegalName,
        String period2LegalName,
        UUID previewJobId
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CarryForwardLedgerDto(
        UUID sourceLedgerId,
        String ledgerName,
        String groupName,
        String nature,
        String openingDebit,
        String openingCredit
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SplitJobDto(
        UUID id,
        UUID companyId,
        LocalDate splitDate,
        UUID period1CompanyId,
        String period1CompanyCode,
        UUID period2CompanyId,
        String period2CompanyCode,
        int carryForwardLedgerCount,
        int carryForwardBillCount,
        int carryForwardBatchCount,
        String openingTbDr,
        String openingTbCr,
        String varianceAmount,
        String status,
        boolean preCheckPassed,
        List<CarryForwardLedgerDto> carryForwardLedgers,
        Map<String, Object> summary,
        UUID createdBy,
        Instant createdAt,
        Instant completedAt
    ) {
        public SplitJobDto {
            carryForwardLedgers = carryForwardLedgers == null ? List.of() : List.copyOf(carryForwardLedgers);
            summary = summary == null ? Map.of() : Map.copyOf(summary);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DataRepairRequest(
        String mode
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DataRepairFindingDto(
        String code,
        String severity,
        String category,
        String message,
        boolean repairable,
        boolean repaired
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DataRepairRunDto(
        UUID id,
        UUID companyId,
        String mode,
        int issuesFoundCount,
        int issuesRepairedCount,
        int unfixableCount,
        String status,
        boolean auditChainVerified,
        List<DataRepairFindingDto> findings,
        UUID createdBy,
        Instant createdAt,
        Instant completedAt
    ) {
        public DataRepairRunDto {
            findings = findings == null ? List.of() : List.copyOf(findings);
        }
    }
}
