package com.raster.moneycraft.foundation.auth;

import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.foundation.security.SystemRole;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * MoneyCraft operator authentication, step-up proof, FIDO2 passkey ceremony, and OIDC PKCE endpoints.
 */
@RestController
@RequestMapping("/api/v1/auth")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class AuthController {

    private final AuthService moneyCraftAuthService;
    private final StepUpAuthService stepUpAuthService;
    private final PasskeyWebAuthnService fidoPasskeyService;
    private final TotpMfaService totpMfaService;
    private final OidcPkceService enterpriseOidcService;
    private final RbacAuthorizationService rbacGuard;
    private final CookieCsrfTokenRepository xsrfCookieRepository;

    public AuthController(
        AuthService moneyCraftAuthService,
        StepUpAuthService stepUpAuthService,
        PasskeyWebAuthnService fidoPasskeyService,
        TotpMfaService totpMfaService,
        OidcPkceService enterpriseOidcService,
        RbacAuthorizationService rbacGuard,
        CookieCsrfTokenRepository xsrfCookieRepository
    ) {
        this.moneyCraftAuthService = moneyCraftAuthService;
        this.stepUpAuthService = stepUpAuthService;
        this.fidoPasskeyService = fidoPasskeyService;
        this.totpMfaService = totpMfaService;
        this.enterpriseOidcService = enterpriseOidcService;
        this.rbacGuard = rbacGuard;
        this.xsrfCookieRepository = xsrfCookieRepository;
    }

    @PostMapping("/login")
    public AuthDtos.AuthenticatedPrincipalDto signInWithArgon2Password(
        @RequestBody AuthDtos.LoginRequest credentials,
        HttpServletRequest servletRequest,
        HttpServletResponse servletResponse
    ) {
        MoneyCraftPrincipal operator = moneyCraftAuthService.authenticatePassword(credentials);
        return moneyCraftAuthService.establishSession(
            servletRequest,
            servletResponse,
            xsrfCookieRepository,
            operator
        );
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> signOutCurrentSession(
        HttpServletRequest servletRequest,
        HttpServletResponse servletResponse
    ) {
        moneyCraftAuthService.logoutSession(servletRequest, servletResponse, xsrfCookieRepository);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public AuthDtos.AuthenticatedPrincipalDto currentOperatorProfile(
        HttpServletRequest servletRequest,
        HttpServletResponse servletResponse
    ) {
        MoneyCraftPrincipal liveProfile = rbacGuard.requireAuthenticatedPrincipal();
        if (liveProfile.isNativeBearerAuthenticated() || liveProfile.isServiceKeyAuthenticated()) {
            servletResponse.setHeader("Cache-Control", "no-store");
            return AuthDtos.AuthenticatedPrincipalDto.from(liveProfile, null);
        }
        CsrfToken activeXsrf = xsrfCookieRepository.loadToken(servletRequest);
        if (activeXsrf == null) {
            activeXsrf = xsrfCookieRepository.generateToken(servletRequest);
            xsrfCookieRepository.saveToken(activeXsrf, servletRequest, servletResponse);
        }
        return AuthDtos.AuthenticatedPrincipalDto.from(liveProfile, activeXsrf.getToken());
    }

    @PostMapping("/step-up/password")
    public ResponseEntity<AuthDtos.PasswordStepUpResponse> createPasswordStepUpIntent(
        @RequestBody AuthDtos.PasswordStepUpRequest request
    ) {
        String normalizedAction = request == null ? "" : StepUpAuthService.normalizeAction(request.action());
        MoneyCraftPrincipal actor;
        if (StepUpAuthService.isGovernmentProfileAction(normalizedAction)) {
            actor = rbacGuard.requireSuperAdminPerson();
        } else if (StepUpAuthService.ADMIN_STEP_UP_ACTIONS.contains(normalizedAction)) {
            actor = rbacGuard.requirePersonPrincipal();
            if (!actor.hasSystemRole(SystemRole.INSTALLATION_OWNER) && !actor.superAdmin()) {
                throw new MoneyCraftException(
                    HttpStatus.FORBIDDEN,
                    "MC-RBAC-OWNER-REQUIRED",
                    "Installation Owner Role Required",
                    "Administrative step-up action " + normalizedAction
                        + " requires INSTALLATION_OWNER or Super Admin designation."
                );
            }
        } else if (StepUpAuthService.DATA_OPS_STEP_UP_ACTIONS.contains(normalizedAction)) {
            actor = rbacGuard.requirePersonPrincipal();
            boolean isCompanyAdmin = actor.companyGrants().stream()
                .anyMatch(g -> g.roleCode() == CompanyRole.COMPANY_ADMIN);
            if (!actor.hasSystemRole(SystemRole.INSTALLATION_OWNER) && !actor.superAdmin() && !isCompanyAdmin) {
                throw new MoneyCraftException(
                    HttpStatus.FORBIDDEN,
                    "MC-RBAC-ROLE-INSUFFICIENT",
                    "Company Admin Role Required",
                    "Data operations step-up action " + normalizedAction
                        + " requires COMPANY_ADMIN or INSTALLATION_OWNER role."
                );
            }
        } else {
            actor = rbacGuard.requirePersonPrincipal();
        }
        AuthDtos.PasswordStepUpResponse issued = stepUpAuthService.issuePasswordStepUp(actor, request);
        return ResponseEntity.ok()
            .header("Cache-Control", "no-store")
            .body(issued);
    }

    @GetMapping("/passkeys")
    public List<AuthDtos.PasskeySummaryDto> listMyPasskeys() {
        MoneyCraftPrincipal operator = rbacGuard.requirePersonPrincipal();
        return fidoPasskeyService.listPasskeys(operator);
    }

    @DeleteMapping("/passkeys/{passkeyId}")
    public ResponseEntity<Void> revokeMyPasskey(
        @PathVariable("passkeyId") UUID passkeyId
    ) {
        MoneyCraftPrincipal operator = rbacGuard.requirePersonPrincipal();
        fidoPasskeyService.revokePasskey(operator, passkeyId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/mfa/totp")
    public ResponseEntity<AuthDtos.TotpStatusDto> getTotpMfaStatus() {
        MoneyCraftPrincipal operator = rbacGuard.requirePersonPrincipal();
        return ResponseEntity.ok()
            .header("Cache-Control", "no-store")
            .body(totpMfaService.getStatus(operator));
    }

    @PostMapping("/mfa/totp/enroll")
    public ResponseEntity<AuthDtos.TotpEnrollResponse> enrollTotpMfa(
        @RequestBody(required = false) AuthDtos.TotpEnrollRequest request
    ) {
        MoneyCraftPrincipal operator = rbacGuard.requirePersonPrincipal();
        return ResponseEntity.status(HttpStatus.CREATED)
            .header("Cache-Control", "no-store")
            .body(totpMfaService.enroll(operator, request));
    }

    @PostMapping("/mfa/totp/verify")
    public ResponseEntity<AuthDtos.TotpStatusDto> verifyTotpMfa(
        @RequestBody AuthDtos.TotpVerifyRequest request
    ) {
        MoneyCraftPrincipal operator = rbacGuard.requirePersonPrincipal();
        return ResponseEntity.ok()
            .header("Cache-Control", "no-store")
            .body(totpMfaService.verify(operator, request));
    }

    @DeleteMapping("/mfa/totp")
    public ResponseEntity<Void> disableTotpMfa(
        @RequestHeader(value = "X-Step-Up-Proof", required = false) String stepUpProof,
        @RequestHeader(value = "X-MoneyCraft-StepUp-Token", required = false) String stepUpToken,
        @RequestHeader(value = "X-Step-Up-Intent", required = false) String stepUpIntent,
        @RequestBody(required = false) AuthDtos.TotpDisableRequest request
    ) {
        MoneyCraftPrincipal operator = rbacGuard.requirePersonPrincipal();
        UUID stepUpId = StepUpAuthService.resolveStepUpIntentId(stepUpProof, stepUpToken, stepUpIntent);
        totpMfaService.disable(operator, request, stepUpId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/passkeys/register/options")
    public AuthDtos.PasskeyCreationOptionsResponse beginPasskeyEnrollment(
        @RequestBody(required = false) AuthDtos.PasskeyRegisterOptionsRequest payload,
        HttpServletRequest servletRequest
    ) {
        MoneyCraftPrincipal operator = rbacGuard.requireAuthenticatedPrincipal();
        HttpSession activeSession = servletRequest.getSession(false);
        String sessionHandle = activeSession == null ? "" : activeSession.getId();
        return fidoPasskeyService.createRegistrationOptions(operator, sessionHandle, payload);
    }

    @PostMapping("/passkeys/register/verify")
    public ResponseEntity<Void> finishPasskeyEnrollment(
        @RequestBody AuthDtos.PasskeyRegisterVerifyRequest attestationPayload
    ) {
        MoneyCraftPrincipal operator = rbacGuard.requireAuthenticatedPrincipal();
        fidoPasskeyService.verifyRegistration(operator, attestationPayload);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/passkeys/authenticate/options")
    public AuthDtos.PasskeyRequestOptionsResponse beginPasskeyAssertion(
        @RequestBody(required = false) AuthDtos.PasskeyAuthOptionsRequest hintPayload,
        HttpServletRequest servletRequest
    ) {
        HttpSession ceremonySession = servletRequest.getSession(true);
        return fidoPasskeyService.createAuthenticationOptions(ceremonySession.getId(), hintPayload);
    }

    @PostMapping("/passkeys/authenticate/verify")
    public AuthDtos.AuthenticatedPrincipalDto finishPasskeyAssertion(
        @RequestBody AuthDtos.PasskeyAuthVerifyRequest assertionPayload,
        HttpServletRequest servletRequest,
        HttpServletResponse servletResponse
    ) {
        HttpSession ceremonySession = servletRequest.getSession(false);
        String sessionHandle = ceremonySession == null ? null : ceremonySession.getId();
        MoneyCraftPrincipal operator = fidoPasskeyService.verifyAuthentication(sessionHandle, assertionPayload);
        return moneyCraftAuthService.establishSession(
            servletRequest,
            servletResponse,
            xsrfCookieRepository,
            operator
        );
    }

    @GetMapping("/oidc/issuers")
    public List<AuthDtos.PublicOidcIssuerDto> listPublicOidcIssuers() {
        return enterpriseOidcService.listPublicIssuers();
    }

    @GetMapping("/oidc/{issuerId}/authorize")
    public AuthDtos.OidcAuthorizeResponse beginOidcPkceRedirect(
        @PathVariable("issuerId") String issuerRef
    ) {
        return enterpriseOidcService.buildAuthorizationRedirect(issuerRef);
    }

    @PostMapping("/oidc/callback")
    public AuthDtos.AuthenticatedPrincipalDto completeOidcPkceExchange(
        @RequestBody AuthDtos.OidcCallbackRequest callbackPayload,
        HttpServletRequest servletRequest,
        HttpServletResponse servletResponse
    ) {
        MoneyCraftPrincipal operator = enterpriseOidcService.completePkceCallback(callbackPayload);
        return moneyCraftAuthService.establishSession(
            servletRequest,
            servletResponse,
            xsrfCookieRepository,
            operator
        );
    }
}
