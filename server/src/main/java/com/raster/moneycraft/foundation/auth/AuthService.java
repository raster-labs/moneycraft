package com.raster.moneycraft.foundation.auth;

import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.authority.AdminReceiptService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.config.MoneyCraftProperties;
import com.raster.moneycraft.foundation.crypto.JcsCanonicalizer;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.events.SseBroadcasterService;
import com.raster.moneycraft.foundation.security.CompanyPermissions;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.foundation.security.ServiceApiKeyAuthFilter;
import com.raster.moneycraft.foundation.security.SystemRole;
import com.raster.moneycraft.foundation.tenant.TenantContextHolder;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Service
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int MAX_FAILED_ATTEMPTS = 10;

    private final MoneyCraftProperties properties;
    private final AuthorityGuard authorityGuard;
    private final AdminReceiptService adminReceiptService;
    private final AuditChainService auditChainService;
    private final RbacAuthorizationService rbacAuthorizationService;
    private final StepUpAuthService stepUpAuthService;
    private final SseBroadcasterService sseBroadcasterService;
    private final JcsCanonicalizer jcsCanonicalizer;
    private final Argon2PasswordEncoder passwordEncoder;
    private final ObjectMapper objectMapper;
    private final JdbcTemplate authorityJdbcTemplate;
    private final JdbcTemplate businessJdbcTemplate;
    private final TransactionTemplate authorityTxTemplate;
    private final TransactionTemplate businessTxTemplate;

    public AuthService(
        MoneyCraftProperties properties,
        AuthorityGuard authorityGuard,
        AdminReceiptService adminReceiptService,
        AuditChainService auditChainService,
        RbacAuthorizationService rbacAuthorizationService,
        StepUpAuthService stepUpAuthService,
        SseBroadcasterService sseBroadcasterService,
        JcsCanonicalizer jcsCanonicalizer,
        Argon2PasswordEncoder passwordEncoder,
        ObjectMapper objectMapper,
        @Qualifier("authorityJdbcTemplate") JdbcTemplate authorityJdbcTemplate,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("authorityTransactionManager") PlatformTransactionManager authorityTransactionManager,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this.properties = properties;
        this.authorityGuard = authorityGuard;
        this.adminReceiptService = adminReceiptService;
        this.auditChainService = auditChainService;
        this.rbacAuthorizationService = rbacAuthorizationService;
        this.stepUpAuthService = stepUpAuthService;
        this.sseBroadcasterService = sseBroadcasterService;
        this.jcsCanonicalizer = jcsCanonicalizer;
        this.passwordEncoder = passwordEncoder;
        this.objectMapper = objectMapper;
        this.authorityJdbcTemplate = authorityJdbcTemplate;
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.authorityTxTemplate = new TransactionTemplate(authorityTransactionManager);
        this.businessTxTemplate = new TransactionTemplate(businessTransactionManager);
    }

    public MoneyCraftPrincipal authenticatePassword(AuthDtos.LoginRequest request) {
        if (request == null || request.username() == null || request.username().isBlank()
            || request.password() == null || request.password().isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-AUTH-CREDENTIALS-REQUIRED",
                "Credentials Required",
                "Both username and password are required."
            );
        }

        List<LoginTargetRow> rows = authorityJdbcTemplate.query(
            """
            SELECT p.principal_id, p.status, p.failed_login_count, p.locked_until, pw.argon2id_hash
              FROM ma_principal p
              JOIN ma_password pw ON pw.principal_id = p.principal_id
             WHERE p.username = ?
            """,
            (rs, rowNum) -> new LoginTargetRow(
                rs.getObject("principal_id", UUID.class),
                rs.getString("status"),
                rs.getInt("failed_login_count"),
                rs.getObject("locked_until", OffsetDateTime.class),
                rs.getString("argon2id_hash")
            ),
            request.username().trim()
        );

        if (rows.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.UNAUTHORIZED,
                "MC-AUTH-INVALID-CREDENTIALS",
                "Invalid Credentials",
                "Username or password could not be verified."
            );
        }

        LoginTargetRow target = rows.getFirst();
        if (!"ENABLED".equals(target.status())
            || (target.lockedUntil() != null && target.lockedUntil().isAfter(OffsetDateTime.now()))) {
            throw new MoneyCraftException(
                HttpStatus.FORBIDDEN,
                "MC-AUTH-ACCOUNT-LOCKED",
                "Account Locked or Disabled",
                "Principal account is currently locked or disabled."
            );
        }

        if (!passwordEncoder.matches(request.password(), target.argon2idHash())) {
            int nextFailed = target.failedLoginCount() + 1;
            if (nextFailed >= MAX_FAILED_ATTEMPTS) {
                authorityJdbcTemplate.update(
                    """
                    UPDATE ma_principal
                       SET failed_login_count = ?,
                           locked_until = clock_timestamp() + interval '15 minutes',
                           updated_at = clock_timestamp()
                     WHERE principal_id = ?
                    """,
                    nextFailed,
                    target.principalId()
                );
            } else {
                authorityJdbcTemplate.update(
                    """
                    UPDATE ma_principal
                       SET failed_login_count = ?,
                           updated_at = clock_timestamp()
                     WHERE principal_id = ?
                    """,
                    nextFailed,
                    target.principalId()
                );
            }
            throw new MoneyCraftException(
                HttpStatus.UNAUTHORIZED,
                "MC-AUTH-INVALID-CREDENTIALS",
                "Invalid Credentials",
                "Username or password could not be verified."
            );
        }

        authorityJdbcTemplate.update(
            """
            UPDATE ma_principal
               SET failed_login_count = 0,
                   locked_until = NULL,
                   last_authenticated_at = clock_timestamp(),
                   updated_at = clock_timestamp()
             WHERE principal_id = ?
            """,
            target.principalId()
        );

        return rbacAuthorizationService.loadPrincipalProfile(target.principalId());
    }

    public AuthDtos.AuthenticatedPrincipalDto establishSession(
        HttpServletRequest request,
        HttpServletResponse response,
        CookieCsrfTokenRepository csrfTokenRepository,
        MoneyCraftPrincipal principal
    ) {
        HttpSession existing = request.getSession(false);
        HttpSession session;
        if (existing != null) {
            request.changeSessionId();
            session = existing;
        } else {
            session = request.getSession(true);
        }

        UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
            principal,
            null,
            principal.toGrantedAuthorities()
        );
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authToken);
        SecurityContextHolder.setContext(context);
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        if (principal.isOidcAuthenticated()) {
            String bindingAttr = "MC_OIDC_BINDING:" + principal.principalId() + ":" + principal.oidcIssuerId();
            session.setAttribute(bindingAttr, Boolean.TRUE);
        }

        CsrfToken csrf = csrfTokenRepository.generateToken(request);
        csrfTokenRepository.saveToken(csrf, request, response);
        return AuthDtos.AuthenticatedPrincipalDto.from(principal, csrf.getToken());
    }

    public void logoutSession(
        HttpServletRequest request,
        HttpServletResponse response,
        CookieCsrfTokenRepository csrfTokenRepository
    ) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        csrfTokenRepository.saveToken(null, request, response);
    }

    public AuthDtos.AdminPrincipalRecordDto createPrincipal(
        MoneyCraftPrincipal actor,
        AuthDtos.CreatePrincipalRequest request
    ) {
        authorityGuard.assertWritable();
        if (request == null || request.username() == null || request.username().isBlank()
            || request.displayName() == null || request.displayName().isBlank()
            || request.password() == null || request.password().length() < 8) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-PRINCIPAL-INVALID",
                "Invalid Principal Payload",
                "username, displayName, and password (minimum 8 characters) are required."
            );
        }

        String username = request.username().trim();
        String displayName = request.displayName().trim();
        String email = (request.email() == null || request.email().isBlank()) ? null : request.email().trim();
        List<SystemRole> sysRoles = request.systemRoles() == null ? List.of() : List.copyOf(request.systemRoles());

        Integer dupCount = authorityJdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM ma_principal WHERE username = ?",
            Integer.class,
            username
        );
        if (dupCount != null && dupCount > 0) {
            throw new MoneyCraftException(
                HttpStatus.CONFLICT,
                "MC-PRINCIPAL-DUPLICATE-USERNAME",
                "Username Already Exists",
                "A principal with username '" + username + "' already exists."
            );
        }

        UUID installationId = requireActiveInstallationId();
        UUID newPrincipalId = UUID.randomUUID();
        String rolesJson = toJsonString(sysRoles.stream().map(Enum::name).toList());
        String argonHash = passwordEncoder.encode(request.password());
        MoneyCraftProperties.Argon2 argonCfg = properties.getSecurity().getArgon2();

        authorityTxTemplate.executeWithoutResult(status -> {
            authorityJdbcTemplate.update(
                """
                INSERT INTO ma_principal (
                    principal_id, installation_id, kind, username, display_name, email,
                    status, auth_authority, system_roles, owner_principal_id
                ) VALUES (?, ?, 'PERSON', ?, ?, ?, 'ENABLED', 'LOCAL', ?::jsonb, ?)
                """,
                newPrincipalId,
                installationId,
                username,
                displayName,
                email,
                rolesJson,
                actor.principalId()
            );

            authorityJdbcTemplate.update(
                """
                INSERT INTO ma_password (
                    principal_id, argon2id_hash, memory_kib, iterations, parallelism, must_change_password
                ) VALUES (?, ?, ?, ?, ?, false)
                """,
                newPrincipalId,
                argonHash,
                Math.max(19456, argonCfg.getMemoryKib()),
                argonCfg.getIterations(),
                argonCfg.getParallelism()
            );
        });

        byte[] digest = jcsCanonicalizer.sha256(
            ("PRINCIPAL|" + newPrincipalId + "|" + username + "|" + rolesJson).getBytes(StandardCharsets.UTF_8)
        );

        TenantContextHolder.callWithSystemBypass("admin-create-principal", () -> {
            businessTxTemplate.executeWithoutResult(status -> {
                businessJdbcTemplate.update(
                    """
                    INSERT INTO mc_principal_projection (
                        principal_id, kind, username, display_name, enabled,
                        system_roles, authority_epoch, authority_digest
                    ) VALUES (?, 'PERSON', ?, ?, true, ?::jsonb, 1, ?)
                    """,
                    newPrincipalId,
                    username,
                    displayName,
                    rolesJson,
                    digest
                );

                adminReceiptService.recordAndMirrorAdminReceipt(
                    installationId,
                    actor.principalId(),
                    null,
                    "PRINCIPAL_CREATE",
                    "PRINCIPAL",
                    newPrincipalId.toString(),
                    null,
                    null,
                    Map.of("username", username, "systemRoles", sysRoles.stream().map(Enum::name).toList())
                );

                auditChainService.appendInstallationEvent(
                    installationId,
                    actor.principalId(),
                    actor.kind(),
                    "PRINCIPAL_CREATE",
                    "PRINCIPAL",
                    newPrincipalId.toString(),
                    "SUCCESS",
                    null,
                    Map.of(
                        "username", username,
                        "displayName", displayName,
                        "systemRoles", sysRoles.stream().map(Enum::name).toList()
                    )
                );
            });
            return null;
        });

        return new AuthDtos.AdminPrincipalRecordDto(
            newPrincipalId,
            username,
            displayName,
            sysRoles,
            true
        );
    }

    public List<AuthDtos.AdminPrincipalRecordDto> listPrincipals() {
        return authorityJdbcTemplate.query(
            """
            SELECT p.principal_id,
                   p.kind,
                   COALESCE(p.username::text, p.display_name) AS username,
                   p.display_name,
                   p.status,
                   p.system_roles::text AS roles_json,
                   p.locked_until,
                   p.failed_login_count,
                   p.created_at,
                   EXISTS (
                       SELECT 1 FROM ma_super_admin_designation d
                        WHERE d.principal_id = p.principal_id AND d.state = 'ACTIVE'
                   ) AS super_admin
              FROM ma_principal p
             ORDER BY p.created_at ASC
            """,
            (rs, rowNum) -> {
                UUID principalId = rs.getObject("principal_id", UUID.class);
                String status = rs.getString("status");
                List<AuthDtos.CompanyGrantSummaryDto> grants = rbacAuthorizationService.loadActiveGrants(principalId)
                    .stream()
                    .map(AuthDtos.CompanyGrantSummaryDto::from)
                    .toList();
                return new AuthDtos.AdminPrincipalRecordDto(
                    principalId,
                    rs.getString("username"),
                    rs.getString("display_name"),
                    rbacAuthorizationService.parseSystemRoles(rs.getString("roles_json")),
                    "ENABLED".equals(status),
                    rs.getString("kind"),
                    status,
                    rs.getBoolean("super_admin"),
                    rs.getObject("locked_until", OffsetDateTime.class),
                    rs.getInt("failed_login_count"),
                    rs.getObject("created_at", OffsetDateTime.class),
                    grants
                );
            }
        );
    }

    public AuthDtos.AdminPrincipalRecordDto updatePrincipalStatus(
        MoneyCraftPrincipal actor,
        String principalRef,
        AuthDtos.UpdatePrincipalStatusRequest request,
        UUID stepUpIntentId
    ) {
        authorityGuard.assertWritable();
        if (request == null || request.status() == null || request.status().isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-PRINCIPAL-STATUS-REQUIRED",
                "Principal Status Required",
                "Specify target status: ENABLED, DISABLED, SUSPENDED, LOCKED, or UNLOCK."
            );
        }

        UUID targetPrincipalId = resolvePrincipalReference(principalRef);
        String rawStatus = request.status().trim().toUpperCase(Locale.ROOT);
        String targetStatus = switch (rawStatus) {
            case "ENABLED", "ACTIVE", "UNLOCK", "UNLOCKED" -> "ENABLED";
            case "DISABLED", "SUSPENDED" -> "DISABLED";
            case "LOCKED" -> "LOCKED";
            default -> throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-PRINCIPAL-STATUS-INVALID",
                "Unsupported Principal Status",
                "Status must be ENABLED, DISABLED, SUSPENDED, LOCKED, or UNLOCK."
            );
        };
        boolean disabling = !"ENABLED".equals(targetStatus);
        if (disabling && targetPrincipalId.equals(actor.principalId())) {
            throw new MoneyCraftException(
                HttpStatus.CONFLICT,
                "MC-PRINCIPAL-SELF-DISABLE-FORBIDDEN",
                "Cannot Disable Own Administrative Account",
                "An installation owner cannot suspend, lock, or disable their own account."
            );
        }

        PrincipalMetaRow meta = loadPrincipalMeta(targetPrincipalId);
        boolean targetIsAdmin = meta.systemRoles().contains(SystemRole.INSTALLATION_OWNER)
            || rbacAuthorizationService.hasActiveSuperAdminDesignation(targetPrincipalId);
        if ((disabling && (targetIsAdmin || properties.getSecurity().isEnforceAdminStepUp()))
            || stepUpIntentId != null) {
            stepUpAuthService.verifyAndConsumeResourceStepUpIntent(
                stepUpIntentId,
                actor.principalId(),
                Set.of("PRINCIPAL_SUSPEND"),
                targetPrincipalId.toString(),
                false
            );
        }

        String reason = request.reason() == null || request.reason().isBlank()
            ? ("Status changed to " + targetStatus)
            : request.reason().trim();

        authorityTxTemplate.executeWithoutResult(tx -> {
            if ("ENABLED".equals(targetStatus)) {
                authorityJdbcTemplate.update(
                    """
                    UPDATE ma_principal
                       SET status = 'ENABLED',
                           failed_login_count = 0,
                           locked_until = NULL,
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE principal_id = ?
                    """,
                    targetPrincipalId
                );
            } else {
                authorityJdbcTemplate.update(
                    """
                    UPDATE ma_principal
                       SET status = ?,
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE principal_id = ?
                    """,
                    targetStatus,
                    targetPrincipalId
                );
                revokePrincipalSessionsAndNativeTokensInTx(targetPrincipalId, meta.username(), "PRINCIPAL_" + targetStatus);
            }
        });

        UUID installationId = requireActiveInstallationId();
        boolean enabledFlag = "ENABLED".equals(targetStatus);
        TenantContextHolder.callWithSystemBypass("admin-update-principal-status", () -> {
            businessTxTemplate.executeWithoutResult(tx -> {
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_principal_projection
                       SET enabled = ?,
                           version_no = version_no + 1,
                           synced_at = clock_timestamp()
                     WHERE principal_id = ?
                    """,
                    enabledFlag,
                    targetPrincipalId
                );

                adminReceiptService.recordAndMirrorAdminReceipt(
                    installationId,
                    actor.principalId(),
                    null,
                    "PRINCIPAL_STATUS_UPDATE",
                    "PRINCIPAL",
                    targetPrincipalId.toString(),
                    null,
                    null,
                    Map.of(
                        "previousStatus", meta.status(),
                        "newStatus", targetStatus,
                        "reason", reason
                    )
                );
                auditChainService.appendInstallationEvent(
                    installationId,
                    actor.principalId(),
                    actor.kind(),
                    "PRINCIPAL_STATUS_UPDATE",
                    "PRINCIPAL",
                    targetPrincipalId.toString(),
                    "SUCCESS",
                    null,
                    Map.of(
                        "username", meta.username(),
                        "previousStatus", meta.status(),
                        "newStatus", targetStatus,
                        "reason", reason
                    )
                );
            });
            return null;
        });

        return listPrincipals().stream()
            .filter(p -> p.id().equals(targetPrincipalId))
            .findFirst()
            .orElseThrow();
    }

    public List<AuthDtos.CompanyGrantSummaryDto> listPrincipalGrants(String principalRef) {
        UUID targetPrincipalId = resolvePrincipalReference(principalRef);
        return rbacAuthorizationService.loadActiveGrants(targetPrincipalId).stream()
            .map(AuthDtos.CompanyGrantSummaryDto::from)
            .toList();
    }

    public void revokeCompanyGrant(
        MoneyCraftPrincipal actor,
        String principalRef,
        UUID companyId
    ) {
        authorityGuard.assertWritable();
        UUID targetPrincipalId = resolvePrincipalReference(principalRef);
        UUID installationId = requireActiveInstallationId();

        int updated = authorityTxTemplate.execute(tx -> {
            int count = authorityJdbcTemplate.update(
                """
                UPDATE ma_grant
                   SET state = 'REVOKED',
                       version_no = version_no + 1,
                       updated_at = clock_timestamp()
                 WHERE principal_id = ? AND company_id = ? AND state = 'ACTIVE'
                """,
                targetPrincipalId,
                companyId
            );
            if (count > 0) {
                authorityJdbcTemplate.update(
                    """
                    UPDATE ma_grant_guard
                       SET grant_epoch = grant_epoch + 1,
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE principal_id = ? AND company_id = ?
                    """,
                    targetPrincipalId,
                    companyId
                );
            }
            return count;
        });

        if (updated == 0) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-GRANT-NOT-FOUND",
                "Active Company Grant Not Found",
                "Principal " + targetPrincipalId + " does not hold an active grant on company " + companyId + "."
            );
        }

        TenantContextHolder.callWithSystemBypass("admin-revoke-grant", () -> {
            businessTxTemplate.executeWithoutResult(tx -> {
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_principal_grant
                       SET active = false,
                           grant_epoch = grant_epoch + 1,
                           version_no = version_no + 1,
                           synced_at = clock_timestamp()
                     WHERE principal_id = ? AND company_id = ? AND active = true
                    """,
                    targetPrincipalId,
                    companyId
                );
                adminReceiptService.recordAndMirrorAdminReceipt(
                    installationId,
                    actor.principalId(),
                    companyId,
                    "GRANT_REVOKE",
                    "GRANT",
                    targetPrincipalId + ":" + companyId,
                    null,
                    null,
                    Map.of(
                        "principalId", targetPrincipalId.toString(),
                        "companyId", companyId.toString(),
                        "revokedCount", updated
                    )
                );
                auditChainService.appendCompanyEvent(
                    companyId,
                    actor.principalId(),
                    actor.kind(),
                    "GRANT_REVOKE",
                    "GRANT",
                    targetPrincipalId + ":" + companyId,
                    "SUCCESS",
                    null,
                    Map.of(
                        "principalId", targetPrincipalId.toString(),
                        "revokedCount", updated
                    )
                );
            });
            return null;
        });

        sseBroadcasterService.broadcast(
            "GRANT_REVOKED",
            companyId,
            Map.of(
                "principalId", targetPrincipalId.toString(),
                "companyId", companyId.toString()
            )
        );
    }

    public AuthDtos.PasswordResetResultDto resetPrincipalPassword(
        MoneyCraftPrincipal actor,
        String principalRef,
        AuthDtos.ResetPrincipalPasswordRequest request,
        UUID stepUpIntentId
    ) {
        authorityGuard.assertWritable();
        if (request == null || request.newPassword() == null || request.newPassword().length() < 12) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-PASSWORD-POLICY-VIOLATION",
                "New Password Does Not Meet Minimum Policy",
                "newPassword is required and must be at least 12 characters long."
            );
        }

        UUID targetPrincipalId = resolvePrincipalReference(principalRef);
        PrincipalMetaRow meta = loadPrincipalMeta(targetPrincipalId);
        if (!"PERSON".equals(meta.kind())) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-PRINCIPAL-NOT-PERSON",
                "Password Reset Only Valid For Person Principals",
                "Service principals authenticate via scoped service API keys, not passwords."
            );
        }

        stepUpAuthService.verifyAndConsumeResourceStepUpIntent(
            stepUpIntentId,
            actor.principalId(),
            Set.of("PRINCIPAL_PASSWORD_RESET"),
            targetPrincipalId.toString(),
            false
        );

        boolean mustChange = request.mustChangePassword() == null || request.mustChangePassword();
        String argonHash = passwordEncoder.encode(request.newPassword());
        MoneyCraftProperties.Argon2 argonCfg = properties.getSecurity().getArgon2();
        String reason = request.reason() == null || request.reason().isBlank()
            ? "Administrative password reset"
            : request.reason().trim();

        int revokedSessions = authorityTxTemplate.execute(tx -> {
            authorityJdbcTemplate.update(
                """
                INSERT INTO ma_password (
                    principal_id, argon2id_hash, memory_kib, iterations, parallelism,
                    must_change_password, password_changed_at, version_no
                ) VALUES (?, ?, ?, ?, ?, ?, clock_timestamp(), 1)
                ON CONFLICT (principal_id) DO UPDATE
                   SET argon2id_hash = EXCLUDED.argon2id_hash,
                       memory_kib = EXCLUDED.memory_kib,
                       iterations = EXCLUDED.iterations,
                       parallelism = EXCLUDED.parallelism,
                       must_change_password = EXCLUDED.must_change_password,
                       password_changed_at = clock_timestamp(),
                       version_no = ma_password.version_no + 1
                """,
                targetPrincipalId,
                argonHash,
                Math.max(19456, argonCfg.getMemoryKib()),
                argonCfg.getIterations(),
                argonCfg.getParallelism(),
                mustChange
            );
            authorityJdbcTemplate.update(
                """
                UPDATE ma_principal
                   SET failed_login_count = 0,
                       locked_until = NULL,
                       version_no = version_no + 1,
                       updated_at = clock_timestamp()
                 WHERE principal_id = ?
                """,
                targetPrincipalId
            );
            return revokePrincipalSessionsAndNativeTokensInTx(targetPrincipalId, meta.username(), "PASSWORD_RESET");
        });

        UUID installationId = requireActiveInstallationId();
        TenantContextHolder.callWithSystemBypass("admin-reset-password", () -> {
            businessTxTemplate.executeWithoutResult(tx -> {
                adminReceiptService.recordAndMirrorAdminReceipt(
                    installationId,
                    actor.principalId(),
                    null,
                    "PRINCIPAL_PASSWORD_RESET",
                    "PRINCIPAL",
                    targetPrincipalId.toString(),
                    null,
                    null,
                    Map.of(
                        "username", meta.username(),
                        "mustChangePassword", mustChange,
                        "sessionsRevoked", revokedSessions,
                        "reason", reason
                    )
                );
                auditChainService.appendInstallationEvent(
                    installationId,
                    actor.principalId(),
                    actor.kind(),
                    "PRINCIPAL_PASSWORD_RESET",
                    "PRINCIPAL",
                    targetPrincipalId.toString(),
                    "SUCCESS",
                    null,
                    Map.of(
                        "username", meta.username(),
                        "mustChangePassword", mustChange,
                        "sessionsRevoked", revokedSessions,
                        "reason", reason
                    )
                );
            });
            return null;
        });

        return new AuthDtos.PasswordResetResultDto(
            targetPrincipalId,
            meta.username(),
            mustChange,
            revokedSessions,
            OffsetDateTime.now(ZoneOffset.UTC)
        );
    }

    public AuthDtos.CompanyGrantSummaryDto assignCompanyGrant(
        MoneyCraftPrincipal actor,
        String principalRef,
        AuthDtos.AssignCompanyGrantRequest request
    ) {
        authorityGuard.assertWritable();
        if (request == null || request.companyId() == null || request.roleCode() == null) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-GRANT-INVALID",
                "Invalid Role Grant Payload",
                "companyId and roleCode are required."
            );
        }
        if (request.backdatedDaysLimit() != null && request.backdatedDaysLimit() < 0) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-GRANT-BACKDATED-INVALID",
                "Invalid Backdated Days Limit",
                "backdatedDaysLimit must be greater than or equal to 0."
            );
        }

        UUID targetPrincipalId = resolvePrincipalReference(principalRef);
        UUID companyId = request.companyId();

        Integer compExists = TenantContextHolder.callWithSystemBypass("verify-company-exists", () ->
            businessJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM mc_company WHERE id = ?",
                Integer.class,
                companyId
            )
        );
        if (compExists == null || compExists == 0) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-COMPANY-NOT-FOUND",
                "Company Not Found",
                "Target company " + companyId + " does not exist."
            );
        }

        UUID installationId = requireActiveInstallationId();
        List<String> explicitPermissions = request.permissions() == null
            ? List.of()
            : List.copyOf(request.permissions());
        for (String perm : explicitPermissions) {
            if (!CompanyPermissions.ALL_KNOWN_COMPANY_PERMISSIONS.contains(perm)) {
                throw new MoneyCraftException(
                    HttpStatus.BAD_REQUEST,
                    "MC-GRANT-PERMISSION-INVALID",
                    "Invalid Company Permission",
                    "Unknown company permission '" + perm + "'."
                );
            }
        }
        List<String> voucherAllowlist = request.voucherTypeAllowlist() == null
            ? List.of()
            : List.copyOf(request.voucherTypeAllowlist());
        boolean exportPermitted = request.exportPermitted() != null
            ? request.exportPermitted()
            : (request.roleCode() == CompanyRole.COMPANY_ADMIN
                || request.roleCode() == CompanyRole.AUDITOR_APPROVER
                || request.roleCode() == CompanyRole.SENIOR_ACCOUNTANT);

        UUID grantId = upsertAuthorityAndBusinessGrant(
            installationId,
            actor.principalId(),
            actor.kind(),
            targetPrincipalId,
            companyId,
            request.roleCode(),
            explicitPermissions,
            voucherAllowlist,
            request.backdatedDaysLimit(),
            exportPermitted,
            true
        );

        sseBroadcasterService.broadcast(
            "GRANT_UPDATED",
            companyId,
            Map.of(
                "principalId", targetPrincipalId.toString(),
                "companyId", companyId.toString(),
                "roleCode", request.roleCode().name()
            )
        );

        return new AuthDtos.CompanyGrantSummaryDto(
            grantId,
            companyId,
            request.roleCode(),
            voucherAllowlist,
            request.backdatedDaysLimit(),
            exportPermitted
        );
    }

    public UUID grantCompanyCreatorAdminWithinCurrentTx(
        UUID installationId,
        UUID companyId,
        MoneyCraftPrincipal creator
    ) {
        return upsertAuthorityAndBusinessGrant(
            installationId,
            creator.principalId(),
            creator.kind(),
            creator.principalId(),
            companyId,
            CompanyRole.COMPANY_ADMIN,
            List.of(),
            List.of(),
            null,
            true,
            false
        );
    }

    public AuthDtos.CreatedServiceKeyResponse issueServiceKey(
        MoneyCraftPrincipal actor,
        AuthDtos.CreateServiceKeyRequest request
    ) {
        return issueServiceKey(actor, request, null);
    }

    public AuthDtos.CreatedServiceKeyResponse issueServiceKey(
        MoneyCraftPrincipal actor,
        AuthDtos.CreateServiceKeyRequest request,
        UUID stepUpIntentId
    ) {
        authorityGuard.assertWritable();
        if (stepUpIntentId != null || properties.getSecurity().isEnforceAdminStepUp()) {
            stepUpAuthService.verifyAndConsumeResourceStepUpIntent(
                stepUpIntentId,
                actor.principalId(),
                Set.of("SERVICE_KEY_ISSUE"),
                null,
                false
            );
        }
        if (request == null || request.label() == null || request.label().isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-SERVICE-KEY-LABEL-REQUIRED",
                "Service Key Label Required",
                "Provide a descriptive label for the scoped service API key."
            );
        }

        String label = request.label().trim();
        OffsetDateTime expiresAt;
        if (request.expiresAt() != null) {
            expiresAt = request.expiresAt();
        } else if (request.expiresInDays() != null) {
            if (request.expiresInDays() < 1 || request.expiresInDays() > 3650) {
                throw new MoneyCraftException(
                    HttpStatus.BAD_REQUEST,
                    "MC-SERVICE-KEY-EXPIRY-INVALID",
                    "Invalid Service Key Expiration",
                    "expiresInDays must be between 1 and 3650."
                );
            }
            expiresAt = OffsetDateTime.now().plusDays(request.expiresInDays());
        } else {
            expiresAt = OffsetDateTime.now().plusDays(90);
        }
        if (!expiresAt.isAfter(OffsetDateTime.now().plusMinutes(1))) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-SERVICE-KEY-EXPIRY-INVALID",
                "Invalid Service Key Expiration",
                "Service API key expiration must be in the future."
            );
        }

        List<UUID> companyIds = request.companyIds() == null ? List.of() : List.copyOf(request.companyIds());
        List<String> endpointAllowlist = request.endpointAllowlist() == null
            ? List.of()
            : List.copyOf(request.endpointAllowlist());
        List<String> scopes = (request.scopes() == null || request.scopes().isEmpty())
            ? List.of("COMPANY_API")
            : request.scopes().stream()
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                .toList();
        if (scopes.isEmpty()) {
            scopes = List.of("COMPANY_API");
        }

        UUID installationId = requireActiveInstallationId();
        UUID servicePrincipalId = UUID.randomUUID();
        UUID keyId = UUID.randomUUID();

        byte[] prefixBytes = new byte[5];
        SECURE_RANDOM.nextBytes(prefixBytes);
        String keyPrefix = HexFormat.of().formatHex(prefixBytes);

        byte[] secretBytes = new byte[32];
        SECURE_RANDOM.nextBytes(secretBytes);
        String rawSecretPart = Base64.getUrlEncoder().withoutPadding().encodeToString(secretBytes);
        String fullTokenOnce = ServiceApiKeyAuthFilter.KEY_PREFIX_MARKER + keyPrefix + "_" + rawSecretPart;
        String secretHash = ServiceApiKeyAuthFilter.hashServiceKeySecret(
            jcsCanonicalizer,
            keyPrefix,
            rawSecretPart
        );

        String scopesJson = toJsonString(scopes);
        String companiesJson = toJsonString(companyIds.stream().map(UUID::toString).toList());
        String endpointsJson = toJsonString(endpointAllowlist);
        String svcUsername = "svc-" + keyPrefix;

        authorityTxTemplate.executeWithoutResult(status -> {
            authorityJdbcTemplate.update(
                """
                INSERT INTO ma_principal (
                    principal_id, installation_id, kind, username, display_name,
                    status, auth_authority, system_roles, owner_principal_id
                ) VALUES (?, ?, 'SERVICE', ?, ?, 'ENABLED', 'SERVICE_KEY', '[]'::jsonb, ?)
                """,
                servicePrincipalId,
                installationId,
                svcUsername,
                label,
                actor.principalId()
            );

            authorityJdbcTemplate.update(
                """
                INSERT INTO ma_service_key (
                    id, principal_id, name, key_prefix, secret_hash,
                    scopes, company_allowlist, endpoint_allowlist,
                    state, expires_at, created_by
                ) VALUES (?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb, 'ACTIVE', ?, ?)
                """,
                keyId,
                servicePrincipalId,
                label,
                keyPrefix,
                secretHash,
                scopesJson,
                companiesJson,
                endpointsJson,
                expiresAt,
                actor.principalId()
            );
        });

        byte[] svcDigest = jcsCanonicalizer.sha256(
            ("SERVICE_PRINCIPAL|" + servicePrincipalId + "|" + keyPrefix).getBytes(StandardCharsets.UTF_8)
        );

        TenantContextHolder.callWithSystemBypass("admin-issue-service-key", () -> {
            businessTxTemplate.executeWithoutResult(status -> {
                businessJdbcTemplate.update(
                    """
                    INSERT INTO mc_principal_projection (
                        principal_id, kind, username, display_name, enabled,
                        system_roles, authority_epoch, authority_digest
                    ) VALUES (?, 'SERVICE', ?, ?, true, '[]'::jsonb, 1, ?)
                    """,
                    servicePrincipalId,
                    svcUsername,
                    label,
                    svcDigest
                );

                adminReceiptService.recordAndMirrorAdminReceipt(
                    installationId,
                    actor.principalId(),
                    null,
                    "SERVICE_KEY_ISSUE",
                    "SERVICE_KEY",
                    keyId.toString(),
                    null,
                    null,
                    Map.of(
                        "keyPrefix", keyPrefix,
                        "label", label,
                        "companyCount", companyIds.size()
                    )
                );

                auditChainService.appendInstallationEvent(
                    installationId,
                    actor.principalId(),
                    actor.kind(),
                    "SERVICE_KEY_ISSUE",
                    "SERVICE_KEY",
                    keyId.toString(),
                    "SUCCESS",
                    null,
                    Map.of(
                        "keyPrefix", keyPrefix,
                        "label", label,
                        "servicePrincipalId", servicePrincipalId.toString(),
                        "companyIds", companyIds.stream().map(UUID::toString).toList()
                    )
                );
            });
            return null;
        });

        for (UUID companyId : companyIds) {
            upsertAuthorityAndBusinessGrant(
                installationId,
                actor.principalId(),
                actor.kind(),
                servicePrincipalId,
                companyId,
                CompanyRole.COMPANY_ADMIN,
                List.of(),
                List.of(),
                null,
                true,
                false
            );
        }

        return new AuthDtos.CreatedServiceKeyResponse(
            keyId,
            label,
            keyPrefix,
            fullTokenOnce,
            expiresAt
        );
    }

    public List<AuthDtos.ServiceKeySummaryDto> listServiceKeys() {
        return authorityJdbcTemplate.query(
            """
            SELECT id, principal_id, name, key_prefix,
                   scopes::text AS scopes_json,
                   company_allowlist::text AS companies_json,
                   endpoint_allowlist::text AS endpoints_json,
                   state, expires_at, last_used_at, revoked_at, created_at
              FROM ma_service_key
             ORDER BY created_at DESC
            """,
            (rs, rowNum) -> {
                String prefix = rs.getString("key_prefix");
                List<String> compStrings = rbacAuthorizationService.parseStringArray(rs.getString("companies_json"));
                List<UUID> compIds = new ArrayList<>(compStrings.size());
                for (String s : compStrings) {
                    try {
                        compIds.add(UUID.fromString(s));
                    } catch (IllegalArgumentException ignored) {
                        // Ignore non-UUID allowlist entries
                    }
                }
                return new AuthDtos.ServiceKeySummaryDto(
                    rs.getObject("id", UUID.class),
                    rs.getObject("principal_id", UUID.class),
                    rs.getString("name"),
                    prefix,
                    ServiceApiKeyAuthFilter.KEY_PREFIX_MARKER + prefix + "_********",
                    rbacAuthorizationService.parseStringArray(rs.getString("scopes_json")),
                    List.copyOf(compIds),
                    rbacAuthorizationService.parseStringArray(rs.getString("endpoints_json")),
                    rs.getString("state"),
                    rs.getObject("expires_at", OffsetDateTime.class),
                    rs.getObject("last_used_at", OffsetDateTime.class),
                    rs.getObject("revoked_at", OffsetDateTime.class),
                    rs.getObject("created_at", OffsetDateTime.class)
                );
            }
        );
    }

    public AuthDtos.ServiceKeySummaryDto revokeServiceKey(
        MoneyCraftPrincipal actor,
        UUID keyId,
        UUID stepUpIntentId
    ) {
        authorityGuard.assertWritable();
        stepUpAuthService.verifyAndConsumeResourceStepUpIntent(
            stepUpIntentId,
            actor.principalId(),
            Set.of("SERVICE_KEY_REVOKE"),
            keyId.toString(),
            false
        );

        ServiceKeyTargetRow target = authorityTxTemplate.execute(tx -> {
            List<ServiceKeyTargetRow> rows = authorityJdbcTemplate.query(
                """
                SELECT id, principal_id, name, key_prefix, state
                  FROM ma_service_key
                 WHERE id = ?
                   FOR UPDATE
                """,
                (rs, rowNum) -> new ServiceKeyTargetRow(
                    rs.getObject("id", UUID.class),
                    rs.getObject("principal_id", UUID.class),
                    rs.getString("name"),
                    rs.getString("key_prefix"),
                    rs.getString("state")
                ),
                keyId
            );
            if (rows.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-SERVICE-KEY-NOT-FOUND",
                    "Service API Key Not Found",
                    "Service API key " + keyId + " does not exist."
                );
            }
            ServiceKeyTargetRow row = rows.getFirst();
            if (!"REVOKED".equals(row.state())) {
                authorityJdbcTemplate.update(
                    """
                    UPDATE ma_service_key
                       SET state = 'REVOKED',
                           revoked_at = clock_timestamp(),
                           version_no = version_no + 1
                     WHERE id = ?
                    """,
                    keyId
                );
                authorityJdbcTemplate.update(
                    """
                    UPDATE ma_principal
                       SET status = 'DISABLED',
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE principal_id = ?
                    """,
                    row.principalId()
                );
            }
            return row;
        });

        UUID installationId = requireActiveInstallationId();
        TenantContextHolder.callWithSystemBypass("admin-revoke-service-key", () -> {
            businessTxTemplate.executeWithoutResult(tx -> {
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_principal_projection
                       SET enabled = false,
                           version_no = version_no + 1,
                           synced_at = clock_timestamp()
                     WHERE principal_id = ?
                    """,
                    target.principalId()
                );
                adminReceiptService.recordAndMirrorAdminReceipt(
                    installationId,
                    actor.principalId(),
                    null,
                    "SERVICE_KEY_REVOKE",
                    "SERVICE_KEY",
                    keyId.toString(),
                    null,
                    null,
                    Map.of(
                        "keyPrefix", target.keyPrefix(),
                        "label", target.label(),
                        "servicePrincipalId", target.principalId().toString()
                    )
                );
                auditChainService.appendInstallationEvent(
                    installationId,
                    actor.principalId(),
                    actor.kind(),
                    "SERVICE_KEY_REVOKE",
                    "SERVICE_KEY",
                    keyId.toString(),
                    "SUCCESS",
                    null,
                    Map.of(
                        "keyPrefix", target.keyPrefix(),
                        "label", target.label(),
                        "servicePrincipalId", target.principalId().toString()
                    )
                );
            });
            return null;
        });

        return listServiceKeys().stream()
            .filter(k -> k.keyId().equals(keyId))
            .findFirst()
            .orElseThrow();
    }

    public UUID requireActiveInstallationId() {
        List<UUID> ids = authorityJdbcTemplate.query(
            "SELECT installation_id FROM ma_state WHERE singleton = 1",
            (rs, rowNum) -> rs.getObject("installation_id", UUID.class)
        );
        if (ids.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.CONFLICT,
                "MC-SYSTEM-UNINITIALISED",
                "Installation Not Initialised",
                "Protected Authority ma_state has not been initialised yet."
            );
        }
        return ids.getFirst();
    }

    private UUID resolvePrincipalReference(String principalRef) {
        if (principalRef == null || principalRef.isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-PRINCIPAL-REF-REQUIRED",
                "Principal Identifier Required",
                "Specify a valid principal UUID or username."
            );
        }
        String trimmed = principalRef.trim();
        try {
            UUID parsed = UUID.fromString(trimmed);
            List<UUID> byId = authorityJdbcTemplate.query(
                "SELECT principal_id FROM ma_principal WHERE principal_id = ?",
                (rs, rowNum) -> rs.getObject("principal_id", UUID.class),
                parsed
            );
            if (!byId.isEmpty()) {
                return byId.getFirst();
            }
        } catch (IllegalArgumentException ignored) {
            // Look up by username below
        }

        List<UUID> byUsername = authorityJdbcTemplate.query(
            "SELECT principal_id FROM ma_principal WHERE username = ?",
            (rs, rowNum) -> rs.getObject("principal_id", UUID.class),
            trimmed
        );
        if (byUsername.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-PRINCIPAL-NOT-FOUND",
                "Principal Not Found",
                "No principal found matching '" + trimmed + "'."
            );
        }
        return byUsername.getFirst();
    }

    private UUID upsertAuthorityAndBusinessGrant(
        UUID installationId,
        UUID actorPrincipalId,
        String actorKind,
        UUID targetPrincipalId,
        UUID companyId,
        CompanyRole roleCode,
        List<String> explicitPermissions,
        List<String> voucherAllowlist,
        Integer backdatedDaysLimit,
        boolean exportPermitted,
        boolean appendStandaloneAudit
    ) {
        String permissionsJson = toJsonString(explicitPermissions);
        String allowlistJson = toJsonString(voucherAllowlist);
        byte[] guardDigest = jcsCanonicalizer.sha256(
            ("GRANT|" + targetPrincipalId + "|" + companyId + "|" + roleCode.name() + "|" + permissionsJson)
                .getBytes(StandardCharsets.UTF_8)
        );

        UUID grantId = authorityTxTemplate.execute(status -> {
            Long epoch = authorityJdbcTemplate.queryForObject(
                """
                INSERT INTO ma_grant_guard (principal_id, company_id, grant_epoch, guard_digest)
                VALUES (?, ?, 1, ?)
                ON CONFLICT (principal_id, company_id) DO UPDATE
                   SET grant_epoch = ma_grant_guard.grant_epoch + 1,
                       guard_digest = EXCLUDED.guard_digest,
                       version_no = ma_grant_guard.version_no + 1,
                       updated_at = clock_timestamp()
                RETURNING grant_epoch
                """,
                Long.class,
                targetPrincipalId,
                companyId,
                guardDigest
            );
            long resolvedEpoch = epoch == null ? 1L : epoch;

            List<UUID> existingIds = authorityJdbcTemplate.query(
                """
                SELECT grant_id
                  FROM ma_grant
                 WHERE principal_id = ?
                   AND company_id = ?
                   AND role_code = ?
                   AND source = 'EXPLICIT'
                 ORDER BY created_at ASC
                 LIMIT 1
                 FOR UPDATE
                """,
                (rs, rowNum) -> rs.getObject("grant_id", UUID.class),
                targetPrincipalId,
                companyId,
                roleCode.name()
            );

            if (!existingIds.isEmpty()) {
                UUID existingGrantId = existingIds.getFirst();
                authorityJdbcTemplate.update(
                    """
                    UPDATE ma_grant
                       SET permissions = ?::jsonb,
                           voucher_type_allowlist = ?::jsonb,
                           backdated_days_limit = ?,
                           export_permitted = ?,
                           grant_epoch = ?,
                           state = 'ACTIVE',
                           granted_by = ?,
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE grant_id = ?
                    """,
                    permissionsJson,
                    allowlistJson,
                    backdatedDaysLimit,
                    exportPermitted,
                    resolvedEpoch,
                    actorPrincipalId,
                    existingGrantId
                );
                return existingGrantId;
            }

            UUID candidateId = UUID.randomUUID();
            authorityJdbcTemplate.update(
                """
                INSERT INTO ma_grant (
                    grant_id, principal_id, company_id, role_code, permissions,
                    voucher_type_allowlist, backdated_days_limit, export_permitted,
                    private_fields_permitted, grant_epoch, state, granted_by, source, source_ref
                ) VALUES (?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, true, ?, 'ACTIVE', ?, 'EXPLICIT', NULL)
                """,
                candidateId,
                targetPrincipalId,
                companyId,
                roleCode.name(),
                permissionsJson,
                allowlistJson,
                backdatedDaysLimit,
                exportPermitted,
                resolvedEpoch,
                actorPrincipalId
            );
            return candidateId;
        });

        Runnable mirrorAndProject = () -> {
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_principal_grant (
                    grant_id, principal_id, company_id, role_code, permissions,
                    voucher_type_allowlist, backdated_days_limit, export_permitted,
                    private_fields_permitted, active, grant_epoch, authority_epoch, authority_digest
                ) VALUES (?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, true, true, 1, 1, ?)
                ON CONFLICT (principal_id, company_id, role_code) DO UPDATE
                   SET permissions = EXCLUDED.permissions,
                       voucher_type_allowlist = EXCLUDED.voucher_type_allowlist,
                       backdated_days_limit = EXCLUDED.backdated_days_limit,
                       export_permitted = EXCLUDED.export_permitted,
                       active = true,
                       grant_epoch = mc_principal_grant.grant_epoch + 1,
                       authority_digest = EXCLUDED.authority_digest,
                       version_no = mc_principal_grant.version_no + 1,
                       synced_at = clock_timestamp()
                """,
                grantId,
                targetPrincipalId,
                companyId,
                roleCode.name(),
                permissionsJson,
                allowlistJson,
                backdatedDaysLimit,
                exportPermitted,
                guardDigest
            );

            adminReceiptService.recordAndMirrorAdminReceipt(
                installationId,
                actorPrincipalId,
                companyId,
                "GRANT_ASSIGN",
                "GRANT",
                grantId.toString(),
                null,
                null,
                Map.of(
                    "principalId", targetPrincipalId.toString(),
                    "companyId", companyId.toString(),
                    "roleCode", roleCode.name()
                )
            );

            if (appendStandaloneAudit) {
                auditChainService.appendCompanyEvent(
                    companyId,
                    actorPrincipalId,
                    actorKind,
                    "GRANT_ASSIGN",
                    "GRANT",
                    grantId.toString(),
                    "SUCCESS",
                    null,
                    Map.of(
                        "principalId", targetPrincipalId.toString(),
                        "roleCode", roleCode.name(),
                        "backdatedDaysLimit", backdatedDaysLimit == null ? -1 : backdatedDaysLimit,
                        "exportPermitted", exportPermitted
                    )
                );
            }
        };

        if (appendStandaloneAudit) {
            TenantContextHolder.callWithSystemBypass("admin-assign-grant", () -> {
                businessTxTemplate.executeWithoutResult(status -> mirrorAndProject.run());
                return null;
            });
        } else {
            mirrorAndProject.run();
        }
        return grantId;
    }

    private String toJsonString(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize JSON array", ex);
        }
    }

    private PrincipalMetaRow loadPrincipalMeta(UUID principalId) {
        List<PrincipalMetaRow> rows = authorityJdbcTemplate.query(
            """
            SELECT principal_id, kind, COALESCE(username::text, display_name) AS username,
                   display_name, status, system_roles::text AS roles_json
              FROM ma_principal
             WHERE principal_id = ?
            """,
            (rs, rowNum) -> new PrincipalMetaRow(
                rs.getObject("principal_id", UUID.class),
                rs.getString("kind"),
                rs.getString("username"),
                rs.getString("display_name"),
                rs.getString("status"),
                rbacAuthorizationService.parseSystemRoles(rs.getString("roles_json"))
            ),
            principalId
        );
        if (rows.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-PRINCIPAL-NOT-FOUND",
                "Principal Not Found",
                "No principal found matching '" + principalId + "'."
            );
        }
        return rows.getFirst();
    }

    private int revokePrincipalSessionsAndNativeTokensInTx(
        UUID principalId,
        String username,
        String reason
    ) {
        int totalRevoked = 0;
        if (username != null && !username.isBlank()) {
            totalRevoked += authorityJdbcTemplate.update(
                "DELETE FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ?",
                username
            );
        }
        totalRevoked += authorityJdbcTemplate.update(
            """
            UPDATE ma_native_token
               SET state = 'REVOKED',
                   revoked_at = clock_timestamp(),
                   revoke_reason = ?
             WHERE principal_id = ? AND state IN ('ACTIVE', 'ROTATED')
            """,
            reason,
            principalId
        );
        return totalRevoked;
    }

    private record LoginTargetRow(
        UUID principalId,
        String status,
        int failedLoginCount,
        OffsetDateTime lockedUntil,
        String argon2idHash
    ) {
    }

    private record PrincipalMetaRow(
        UUID principalId,
        String kind,
        String username,
        String displayName,
        String status,
        List<SystemRole> systemRoles
    ) {
    }

    private record ServiceKeyTargetRow(
        UUID keyId,
        UUID principalId,
        String label,
        String keyPrefix,
        String state
    ) {
    }
}
