package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Strongly-typed SUPER_ADMIN Government Statutory &amp; Connected Banking Vault DTOs plus
 * 5-minute Step-Up Auth Proof contracts ({@code W7-SWG-002}, {@code W7-SWG-009}, {@code W7-SWG-010}).
 *
 * <p>Read DTOs NEVER hold secret plaintext, tokens, private keys, or ciphertext blobs.
 */
public final class GovernmentVaultDtos {

    private GovernmentVaultDtos() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PasswordStepUpRequest(
        String password,
        UUID targetProfileId,
        String action,
        Long expectedRevision
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PasswordStepUpResponse(
        UUID stepUpIntentId,
        OffsetDateTime expiresAt,
        String action,
        UUID targetProfileId,
        Long expectedRevision
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CredentialSlotSchemaDto(
        String slotKey,
        String label,
        String secretKind,
        int maxLength,
        boolean required,
        String hint
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AdmittedProviderSchemaDto(
        String providerCode,
        String adapterCode,
        String displayName,
        String domainCategory,
        String jurisdictionOrService,
        String sandboxEndpointProfileId,
        String productionEndpointProfileId,
        String registrationKind,
        List<String> allowedOperations,
        List<CredentialSlotSchemaDto> credentialSlots,
        boolean safeProbeSupported,
        String safeValidationProbeSummary,
        String probeSideEffectNote
    ) {
        public AdmittedProviderSchemaDto {
            allowedOperations = allowedOperations == null ? List.of() : List.copyOf(allowedOperations);
            credentialSlots = credentialSlots == null ? List.of() : List.copyOf(credentialSlots);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CapabilityInventoryRowDto(
        String draftCapabilityId,
        String capabilityFamily,
        String operationScope,
        String channelClass,
        String officialEvidenceStatus,
        String officialSourceKeys,
        String onboardingAccess,
        String authProfileRef,
        String knownSideEffects,
        String referenceHelpEvidenceIds,
        String sourceCodeEvidenceStatus,
        String moneycraftImplementationStatus,
        String verificationStatus,
        String limitations
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GovernmentInterfaceInventoryResponse(
        String hostDocumentationVersion,
        List<CapabilityInventoryRowDto> capabilities,
        List<AdmittedProviderSchemaDto> providers
    ) {
        public GovernmentInterfaceInventoryResponse {
            capabilities = capabilities == null ? List.of() : List.copyOf(capabilities);
            providers = providers == null ? List.of() : List.copyOf(providers);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CredentialSlotMetadataDto(
        String slotKey,
        String status,
        UUID credentialVersionId,
        long versionNo,
        OffsetDateTime updatedAt
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ValidationOutcomeDto(
        UUID validationId,
        String status,
        String testedRevision,
        String testedCredentialRevision,
        String credentialRevision,
        String probeOperation,
        String probeMode,
        String sideEffectDisclosure,
        String summaryMessage,
        OffsetDateTime checkedAt
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GovernmentIntegrationProfileDto(
        UUID id,
        String profileCode,
        String profileName,
        String providerCode,
        String adapterCode,
        String endpointProfileId,
        String domainCategory,
        String environment,
        UUID companyId,
        String registrationKind,
        String registrationRef,
        List<String> allowedOperationIds,
        String consentEvidenceRef,
        String status,
        String credentialRevision,
        String activeCredentialRevision,
        List<CredentialSlotMetadataDto> credentialSlots,
        String certificateFingerprintSha256,
        OffsetDateTime certificateExpiresAt,
        ValidationOutcomeDto lastValidation,
        String disabledReason,
        String reconciliationNote,
        String revision,
        String etag,
        OffsetDateTime updatedAt,
        UUID mappedBankLedgerId,
        String mappedBankLedgerName
    ) {
        public GovernmentIntegrationProfileDto {
            allowedOperationIds = allowedOperationIds == null ? List.of() : List.copyOf(allowedOperationIds);
            credentialSlots = credentialSlots == null ? List.of() : List.copyOf(credentialSlots);
        }

        public long numericRevision() {
            if (revision != null && !revision.isBlank()) {
                String digits = revision.replaceAll("[^0-9]", "");
                if (!digits.isEmpty()) {
                    try {
                        return Long.parseLong(digits);
                    } catch (NumberFormatException ignored) {
                        // Fall through to ETag check.
                    }
                }
            }
            if (etag != null && !etag.isBlank()) {
                String trimmed = etag.replace("\"", "");
                int lastColon = trimmed.lastIndexOf(':');
                String tail = lastColon >= 0 ? trimmed.substring(lastColon + 1) : trimmed;
                String digits = tail.replaceAll("[^0-9]", "");
                if (!digits.isEmpty()) {
                    try {
                        return Long.parseLong(digits);
                    } catch (NumberFormatException ignored) {
                        // Fall through to default 1L.
                    }
                }
            }
            return 1L;
        }

        public String resolvedIfMatchEtag() {
            if (etag != null && !etag.isBlank()) {
                return etag;
            }
            return id != null ? "\"gov:" + id + ":" + numericRevision() + "\"" : null;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StagedCredentialVersionResponse(
        UUID credentialVersionId,
        UUID profileId,
        String credentialRevision,
        String profileRevision,
        String environmentNamespace,
        List<CredentialSlotMetadataDto> credentialSlots,
        String etag
    ) {
        public StagedCredentialVersionResponse {
            credentialSlots = credentialSlots == null ? List.of() : List.copyOf(credentialSlots);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CredentialVersionHistoryDto(
        UUID credentialVersionId,
        UUID profileId,
        String credentialRevision,
        String environmentNamespace,
        UUID keyId,
        String state,
        List<String> slotKeys,
        int slotCount,
        String stagedBy,
        OffsetDateTime stagedAt,
        OffsetDateTime activatedAt,
        OffsetDateTime retiredAt
    ) {
        public CredentialVersionHistoryDto {
            slotKeys = slotKeys == null ? List.of() : List.copyOf(slotKeys);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OutboundConnectorStatusItemDto(
        String connectorCode,
        String displayName,
        String category,
        List<String> approvedHostnames,
        boolean enabled
    ) {
        public OutboundConnectorStatusItemDto {
            approvedHostnames = approvedHostnames == null ? List.of() : List.copyOf(approvedHostnames);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OutboundConnectorStatusResponse(
        boolean connectorSpiEnabled,
        String airGapPosture,
        List<String> egressHostnameAllowlist,
        List<OutboundConnectorStatusItemDto> connectors
    ) {
        public OutboundConnectorStatusResponse {
            egressHostnameAllowlist = egressHostnameAllowlist == null
                ? List.of() : List.copyOf(egressHostnameAllowlist);
            connectors = connectors == null ? List.of() : List.copyOf(connectors);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ProfileAuditEntryDto(
        UUID eventId,
        OffsetDateTime timestamp,
        String actor,
        String actorKind,
        String action,
        String revision,
        String result,
        String reason,
        String detail,
        String correlationId
    ) {
    }
}
