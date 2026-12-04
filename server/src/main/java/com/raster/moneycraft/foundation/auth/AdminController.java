package com.raster.moneycraft.foundation.auth;

import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.AuditVerifyResult;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.authority.InstallationSecurityState;
import com.raster.moneycraft.foundation.config.MoneyCraftProperties;
import com.raster.moneycraft.foundation.security.CompanyGrantInfo;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.foundation.security.SystemRole;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * MoneyCraft Protected Authority administration, RBAC grants, service keys, Super Admin ceremonies,
 * MC-AUDIT-2 verification, and fail-closed QUARANTINE recovery endpoints (/api/v1/admin).
 */
@RestController
@RequestMapping("/api/v1/admin")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class AdminController {

    private final MoneyCraftProperties moneyCraftProperties;
    private final AuthService moneyCraftAuthService;
    private final StepUpAuthService stepUpAuthService;
    private final SuperAdminService superAdminService;
    private final OidcPkceService enterpriseOidcService;
    private final AuditChainService mcAuditChainService;
    private final AuthorityGuard authorityGuard;
    private final RbacAuthorizationService rbacGuard;

    public AdminController(
        MoneyCraftProperties moneyCraftProperties,
        AuthService moneyCraftAuthService,
        StepUpAuthService stepUpAuthService,
        SuperAdminService superAdminService,
        OidcPkceService enterpriseOidcService,
        AuditChainService mcAuditChainService,
        AuthorityGuard authorityGuard,
        RbacAuthorizationService rbacGuard
    ) {
        this.moneyCraftProperties = moneyCraftProperties;
        this.moneyCraftAuthService = moneyCraftAuthService;
        this.stepUpAuthService = stepUpAuthService;
        this.superAdminService = superAdminService;
        this.enterpriseOidcService = enterpriseOidcService;
        this.mcAuditChainService = mcAuditChainService;
        this.authorityGuard = authorityGuard;
        this.rbacGuard = rbacGuard;
    }

    @PostMapping("/principals")
    public ResponseEntity<AuthDtos.AdminPrincipalRecordDto> createOperatorPrincipal(
        @RequestBody AuthDtos.CreatePrincipalRequest payload
    ) {
        MoneyCraftPrincipal owner = rbacGuard.requireInstallationOwner();
        AuthDtos.AdminPrincipalRecordDto created = moneyCraftAuthService.createPrincipal(owner, payload);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/principals")
    public List<AuthDtos.AdminPrincipalRecordDto> listOperatorPrincipals() {
        rbacGuard.requireAdminOrAuditorRead();
        return moneyCraftAuthService.listPrincipals();
    }

    @PatchMapping("/principals/{principalRef}/status")
    public AuthDtos.AdminPrincipalRecordDto updateOperatorPrincipalStatus(
        @PathVariable("principalRef") String principalRef,
        @RequestHeader(value = "X-Step-Up-Proof", required = false) String stepUpProof,
        @RequestHeader(value = "X-MoneyCraft-StepUp-Token", required = false) String stepUpToken,
        @RequestHeader(value = "X-Step-Up-Intent", required = false) String stepUpIntent,
        @RequestBody AuthDtos.UpdatePrincipalStatusRequest payload
    ) {
        MoneyCraftPrincipal owner = rbacGuard.requireInstallationOwner();
        UUID stepUpId = StepUpAuthService.resolveStepUpIntentId(stepUpProof, stepUpToken, stepUpIntent);
        return moneyCraftAuthService.updatePrincipalStatus(owner, principalRef, payload, stepUpId);
    }

    @GetMapping("/principals/{principalRef}/grants")
    public List<AuthDtos.CompanyGrantSummaryDto> listPrincipalCompanyGrants(
        @PathVariable("principalRef") String principalRef
    ) {
        rbacGuard.requireAdminOrAuditorRead();
        return moneyCraftAuthService.listPrincipalGrants(principalRef);
    }

    @PutMapping("/principals/{principalRef}/grants")
    public AuthDtos.CompanyGrantSummaryDto upsertPrincipalCompanyGrant(
        @PathVariable("principalRef") String principalRef,
        @RequestBody AuthDtos.AssignCompanyGrantRequest payload
    ) {
        MoneyCraftPrincipal owner = rbacGuard.requireInstallationOwner();
        return moneyCraftAuthService.assignCompanyGrant(owner, principalRef, payload);
    }

    @PostMapping("/principals/{principalRef}/grants")
    public AuthDtos.CompanyGrantSummaryDto createPrincipalCompanyGrant(
        @PathVariable("principalRef") String principalRef,
        @RequestBody AuthDtos.AssignCompanyGrantRequest payload
    ) {
        MoneyCraftPrincipal owner = rbacGuard.requireInstallationOwner();
        return moneyCraftAuthService.assignCompanyGrant(owner, principalRef, payload);
    }

    @DeleteMapping("/principals/{principalRef}/grants/{companyId}")
    public ResponseEntity<Void> revokePrincipalCompanyGrant(
        @PathVariable("principalRef") String principalRef,
        @PathVariable("companyId") UUID companyId
    ) {
        MoneyCraftPrincipal owner = rbacGuard.requireInstallationOwner();
        moneyCraftAuthService.revokeCompanyGrant(owner, principalRef, companyId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/principals/{principalRef}/reset-password")
    public AuthDtos.PasswordResetResultDto resetOperatorPrincipalPassword(
        @PathVariable("principalRef") String principalRef,
        @RequestHeader(value = "X-Step-Up-Proof", required = false) String stepUpProof,
        @RequestHeader(value = "X-MoneyCraft-StepUp-Token", required = false) String stepUpToken,
        @RequestHeader(value = "X-Step-Up-Intent", required = false) String stepUpIntent,
        @RequestBody AuthDtos.ResetPrincipalPasswordRequest payload
    ) {
        MoneyCraftPrincipal owner = rbacGuard.requireInstallationOwner();
        UUID stepUpId = StepUpAuthService.resolveStepUpIntentId(stepUpProof, stepUpToken, stepUpIntent);
        return moneyCraftAuthService.resetPrincipalPassword(owner, principalRef, payload, stepUpId);
    }

    @PutMapping("/super-admin-designations/{principalId}")
    public AuthDtos.SuperAdminDesignationDto designateInstallationSuperAdmin(
        @PathVariable("principalId") UUID principalId,
        @RequestBody(required = false) AuthDtos.SuperAdminDesignationRequest payload
    ) {
        MoneyCraftPrincipal owner = rbacGuard.requireInstallationOwner();
        String reason = payload == null ? null : payload.reason();
        return superAdminService.designateSuperAdmin(owner, principalId, reason);
    }

    @DeleteMapping("/super-admin-designations/{principalId}")
    public AuthDtos.SuperAdminDesignationDto revokeInstallationSuperAdmin(
        @PathVariable("principalId") UUID principalId,
        @RequestBody(required = false) AuthDtos.SuperAdminDesignationRequest payload
    ) {
        MoneyCraftPrincipal owner = rbacGuard.requireInstallationOwner();
        String reason = payload == null ? null : payload.reason();
        return superAdminService.revokeSuperAdmin(owner, principalId, reason);
    }

    @GetMapping("/service-keys")
    public List<AuthDtos.ServiceKeySummaryDto> listScopedServiceApiKeys() {
        rbacGuard.requireAdminOrAuditorRead();
        return moneyCraftAuthService.listServiceKeys();
    }

    @PostMapping("/service-keys")
    public ResponseEntity<AuthDtos.CreatedServiceKeyResponse> issueScopedServiceApiKey(
        @RequestHeader(value = "X-Step-Up-Proof", required = false) String stepUpProof,
        @RequestHeader(value = "X-MoneyCraft-StepUp-Token", required = false) String stepUpToken,
        @RequestHeader(value = "X-Step-Up-Intent", required = false) String stepUpIntent,
        @RequestBody AuthDtos.CreateServiceKeyRequest payload
    ) {
        MoneyCraftPrincipal owner = rbacGuard.requireInstallationOwner();
        UUID stepUpId = StepUpAuthService.resolveStepUpIntentId(stepUpProof, stepUpToken, stepUpIntent);
        AuthDtos.CreatedServiceKeyResponse issued = moneyCraftAuthService.issueServiceKey(owner, payload, stepUpId);
        return ResponseEntity.status(HttpStatus.CREATED).body(issued);
    }

    @PostMapping("/service-keys/{keyId}/revoke")
    public AuthDtos.ServiceKeySummaryDto revokeScopedServiceApiKey(
        @PathVariable("keyId") UUID keyId,
        @RequestHeader(value = "X-Step-Up-Proof", required = false) String stepUpProof,
        @RequestHeader(value = "X-MoneyCraft-StepUp-Token", required = false) String stepUpToken,
        @RequestHeader(value = "X-Step-Up-Intent", required = false) String stepUpIntent
    ) {
        MoneyCraftPrincipal owner = rbacGuard.requireInstallationOwner();
        UUID stepUpId = StepUpAuthService.resolveStepUpIntentId(stepUpProof, stepUpToken, stepUpIntent);
        return moneyCraftAuthService.revokeServiceKey(owner, keyId, stepUpId);
    }

    @PostMapping({"/oidc-issuers", "/oidc/issuers"})
    public ResponseEntity<AuthDtos.OidcIssuerDto> registerEnterpriseOidcIssuer(
        @RequestBody AuthDtos.CreateOidcIssuerRequest payload
    ) {
        MoneyCraftPrincipal owner = rbacGuard.requireInstallationOwner();
        AuthDtos.OidcIssuerDto registered = enterpriseOidcService.registerIssuer(owner, payload);
        return ResponseEntity.status(HttpStatus.CREATED).body(registered);
    }

    @GetMapping({"/oidc-issuers", "/oidc/issuers"})
    public List<AuthDtos.OidcIssuerDto> listEnterpriseOidcIssuers(
        @RequestParam(name = "includeDisabled", defaultValue = "false") boolean includeDisabled
    ) {
        rbacGuard.requireAdminOrAuditorRead();
        return enterpriseOidcService.listIssuers(includeDisabled);
    }

    @PatchMapping({"/oidc-issuers/{issuerId}", "/oidc/issuers/{issuerId}"})
    public AuthDtos.OidcIssuerDto updateEnterpriseOidcIssuer(
        @PathVariable("issuerId") UUID issuerId,
        @RequestBody AuthDtos.UpdateOidcIssuerRequest payload
    ) {
        MoneyCraftPrincipal owner = rbacGuard.requireInstallationOwner();
        return enterpriseOidcService.updateIssuer(owner, issuerId, payload);
    }

    @GetMapping("/oidc/links")
    public List<AuthDtos.OidcLinkDto> listEnterpriseOidcLinks() {
        rbacGuard.requireAdminOrAuditorRead();
        return enterpriseOidcService.listOidcLinks();
    }

    @PostMapping("/oidc/links")
    public ResponseEntity<AuthDtos.OidcLinkDto> createEnterpriseOidcLink(
        @RequestBody AuthDtos.CreateOidcLinkRequest payload
    ) {
        MoneyCraftPrincipal owner = rbacGuard.requireInstallationOwner();
        AuthDtos.OidcLinkDto created = enterpriseOidcService.createOidcLink(owner, payload);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @DeleteMapping("/oidc/links/{linkId}")
    public ResponseEntity<Void> revokeEnterpriseOidcLink(
        @PathVariable("linkId") UUID linkId
    ) {
        MoneyCraftPrincipal owner = rbacGuard.requireInstallationOwner();
        enterpriseOidcService.revokeOidcLink(owner, linkId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/audit/verify")
    public AuthDtos.AuditChainVerifyResponseDto verifyMcAudit2Chain() {
        rbacGuard.requireForensicAuditRead(null);
        AuditVerifyResult verified = mcAuditChainService.verifyAllStreams();
        AuthorityGuard.GuardSnapshot snap = authorityGuard.cachedSnapshot();
        if (!verified.verified()
            && (snap == null || snap.securityState() != InstallationSecurityState.QUARANTINED)) {
            snap = authorityGuard.enterQuarantine(
                null,
                "MC-AUDIT-2 hash chain tamper detected: " + verified.failureDetail()
            );
        }
        boolean quarantined = snap != null && snap.securityState() == InstallationSecurityState.QUARANTINED;
        String quarantineReason = snap != null ? snap.quarantineReason() : null;
        return new AuthDtos.AuditChainVerifyResponseDto(
            verified.verified(),
            verified.checkedEventCount(),
            verified.tailHashSha256(),
            verified.verifiedAt().toString(),
            verified.failureDetail(),
            verified.failureSequenceNo(),
            quarantined,
            quarantineReason
        );
    }

    @GetMapping("/audit/events")
    public AuthDtos.AuditForensicEventsResponseDto listForensicAuditEvents(
        @RequestParam(name = "companyId", required = false) UUID companyId,
        @RequestParam(name = "eventType", required = false) String eventType,
        @RequestParam(name = "fromTs", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant fromTs,
        @RequestParam(name = "toTs", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant toTs,
        @RequestParam(name = "aroundSequence", required = false) Long aroundSequence,
        @RequestParam(name = "limit", required = false, defaultValue = "100") int limit
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireForensicAuditRead(companyId);
        Set<UUID> restrictedCompanyIds = null;
        boolean globalAuditRole = principal.hasSystemRole(SystemRole.INSTALLATION_OWNER)
            || principal.hasSystemRole(SystemRole.SECURITY_AUDITOR)
            || principal.hasSystemRole(SystemRole.SYSTEM_OPERATOR);
        if (!globalAuditRole) {
            restrictedCompanyIds = principal.companyGrants().stream()
                .filter(g -> g.roleCode() == CompanyRole.AUDITOR_APPROVER)
                .map(CompanyGrantInfo::companyId)
                .collect(Collectors.toSet());
        }

        List<AuditChainService.ForensicAuditEventRecord> records = mcAuditChainService.listForensicEvents(
            companyId,
            restrictedCompanyIds,
            eventType,
            fromTs,
            toTs,
            aroundSequence,
            limit
        );
        List<AuthDtos.AuditForensicEventDto> events = records.stream()
            .map(r -> new AuthDtos.AuditForensicEventDto(
                r.id(),
                r.scopeType(),
                r.scopeId(),
                r.companyId(),
                r.seqNo(),
                r.eventType(),
                r.actorPrincipalId(),
                r.actorKind(),
                r.entityType(),
                r.entityId(),
                r.outcome(),
                r.errorCode(),
                r.prevHash(),
                r.eventHash(),
                r.createdAt().toString(),
                r.redactedPayload(),
                r.chainStatus()
            ))
            .toList();

        AuthorityGuard.GuardSnapshot snap = authorityGuard.cachedSnapshot();
        boolean quarantined = snap != null && snap.securityState() == InstallationSecurityState.QUARANTINED;
        String quarantineReason = snap != null ? snap.quarantineReason() : null;
        return new AuthDtos.AuditForensicEventsResponseDto(
            quarantined,
            quarantineReason,
            events.size(),
            events
        );
    }

    @PostMapping("/quarantine/enter")
    public AuthDtos.SystemStatusResponse enterFailClosedQuarantine(
        @RequestBody(required = false) AuthDtos.EnterQuarantineRequest payload
    ) {
        MoneyCraftPrincipal owner = rbacGuard.requireInstallationOwner();
        String reason = payload == null ? null : payload.reason();
        AuthorityGuard.GuardSnapshot snap = authorityGuard.enterQuarantine(owner.principalId(), reason);
        return new AuthDtos.SystemStatusResponse(
            snap.securityState(),
            snap.fenceEpoch(),
            moneyCraftProperties.getVersion(),
            snap.quarantineReason()
        );
    }

    @PostMapping("/quarantine/recover")
    public AuthDtos.SystemStatusResponse recoverFromQuarantineCeremony(
        @RequestHeader(value = "X-Step-Up-Proof", required = false) String stepUpProof,
        @RequestHeader(value = "X-MoneyCraft-StepUp-Token", required = false) String stepUpToken,
        @RequestHeader(value = "X-Step-Up-Intent", required = false) String stepUpIntent,
        @RequestBody AuthDtos.RecoverQuarantineRequest payload
    ) {
        MoneyCraftPrincipal owner = rbacGuard.requireInstallationOwner();
        UUID stepUpId = StepUpAuthService.resolveStepUpIntentId(stepUpProof, stepUpToken, stepUpIntent);
        if (stepUpId != null || moneyCraftProperties.getSecurity().isEnforceAdminStepUp()) {
            stepUpAuthService.verifyAndConsumeResourceStepUpIntent(
                stepUpId,
                owner.principalId(),
                Set.of("QUARANTINE_RECOVER"),
                null,
                true
            );
        }
        String receipt = payload == null ? "" : payload.resolvedReceipt();
        AuthorityGuard.GuardSnapshot snap = authorityGuard.recoverFromQuarantine(owner.principalId(), receipt);
        return new AuthDtos.SystemStatusResponse(
            snap.securityState(),
            snap.fenceEpoch(),
            moneyCraftProperties.getVersion(),
            snap.quarantineReason()
        );
    }
}
