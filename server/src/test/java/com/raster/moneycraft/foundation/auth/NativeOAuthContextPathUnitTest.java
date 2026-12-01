package com.raster.moneycraft.foundation.auth;

import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.config.MoneyCraftProperties;
import com.raster.moneycraft.foundation.crypto.JcsCanonicalizer;
import com.raster.moneycraft.foundation.crypto.TinkCryptoService;
import com.raster.moneycraft.foundation.security.OidcClockSource;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.sql.ResultSet;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import tools.jackson.databind.ObjectMapper;

/**
 * Pure JUnit 5 unit tests for Wave 1 server gap GAP-W1-SRV-006
 * (Non-root WAR contextPath preservation on Native OAuth redirect and OIDC discovery).
 */
class NativeOAuthContextPathUnitTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @SuppressWarnings("unchecked")
    void unauthenticatedAuthorizeRedirectAndDiscoveryPreserveNonRootWarContextPath() throws Exception {
        MoneyCraftProperties properties = new MoneyCraftProperties();
        properties.setBaseUrl("https://erp.company.local:8443");

        AuthorityGuard authorityGuard = Mockito.mock(AuthorityGuard.class);
        JdbcTemplate authorityJdbc = Mockito.mock(JdbcTemplate.class);
        RbacAuthorizationService rbac = new RbacAuthorizationService(
            authorityJdbc,
            new OidcClockSource(),
            objectMapper
        );
        TinkCryptoService tink = Mockito.mock(TinkCryptoService.class);
        JcsCanonicalizer jcs = new JcsCanonicalizer();
        PlatformTransactionManager txManager = new NoOpTransactionManager();

        UUID installationId = UUID.randomUUID();
        UUID incarnationId = UUID.randomUUID();
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("EC");
        kpg.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair kp = kpg.generateKeyPair();
        byte[] fakeCipher = kp.getPrivate().getEncoded();
        String storedKeyConfigJson = objectMapper.writeValueAsString(Map.of(
            "kid", "mc-native-es256-test",
            "x509Base64", Base64.getEncoder().encodeToString(kp.getPublic().getEncoded()),
            "pkcs8CipherBase64", Base64.getEncoder().encodeToString(fakeCipher)
        ));
        Mockito.when(tink.decryptGcm(ArgumentMatchers.any(), ArgumentMatchers.any()))
            .thenReturn(kp.getPrivate().getEncoded());

        Mockito.when(authorityJdbc.query(
            ArgumentMatchers.contains("FROM ma_state"),
            ArgumentMatchers.any(RowMapper.class)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("installation_id", UUID.class)).thenReturn(installationId);
            Mockito.when(rs.getObject("incarnation", UUID.class)).thenReturn(incarnationId);
            return List.of(mapper.mapRow(rs, 0));
        });

        Mockito.when(authorityJdbc.query(
            ArgumentMatchers.contains("FROM ma_native_oauth_client"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq("moneycraft-swing-desktop")
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getString("client_id")).thenReturn("moneycraft-swing-desktop");
            Mockito.when(rs.getString("client_kind")).thenReturn("DESKTOP_SWING");
            Mockito.when(rs.getBoolean("allow_loopback_redirect")).thenReturn(true);
            Mockito.when(rs.getString("loopback_callback_path")).thenReturn("/oauth2/callback");
            Mockito.when(rs.getString("https_json")).thenReturn("[]");
            Mockito.when(rs.getString("scopes_json")).thenReturn("[\"openid\",\"profile\"]");
            Mockito.when(rs.getInt("access_token_ttl_sec")).thenReturn(900);
            Mockito.when(rs.getInt("refresh_token_ttl_sec")).thenReturn(2592000);
            Mockito.when(rs.getString("state")).thenReturn("ENABLED");
            return List.of(mapper.mapRow(rs, 0));
        });

        Mockito.when(authorityJdbc.query(
            ArgumentMatchers.contains("FROM ma_policy"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(installationId),
            ArgumentMatchers.anyString()
        )).thenReturn(List.of(storedKeyConfigJson));

        NativeOAuthPkceService service = new NativeOAuthPkceService(
            properties,
            authorityGuard,
            rbac,
            new OidcClockSource(),
            tink,
            jcs,
            objectMapper,
            authorityJdbc,
            txManager
        );

        Map<String, String> queryParams = Map.of(
            "response_type", "code",
            "client_id", "moneycraft-swing-desktop",
            "redirect_uri", "http://127.0.0.1:51923/oauth2/callback",
            "scope", "openid profile",
            "state", "state-ctx-001",
            "nonce", "nonce-ctx-001",
            "code_challenge", "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            "code_challenge_method", "S256"
        );

        // 1. Non-root /moneycraft WAR deployment
        MockHttpServletRequest nonRootReq = new MockHttpServletRequest("GET", "/moneycraft/api/v1/auth/native/authorize");
        nonRootReq.setScheme("https");
        nonRootReq.setServerName("erp.company.local");
        nonRootReq.setServerPort(8443);
        nonRootReq.setContextPath("/moneycraft");

        NativeOAuthPkceService.AuthorizeOutcome nonRootOutcome =
            service.handleBrowserAuthorizeGet(nonRootReq, queryParams);
        String nonRootLocation = nonRootOutcome.redirectTarget().toString();
        Assertions.assertThat(nonRootLocation).startsWith("/moneycraft/login?nativeAuthorize=");
        String decodedTarget = URLDecoder.decode(
            nonRootLocation.substring("/moneycraft/login?nativeAuthorize=".length()),
            StandardCharsets.UTF_8
        );
        Assertions.assertThat(decodedTarget)
            .startsWith("/moneycraft/api/v1/auth/native/authorize?response_type=code");

        // 2. OIDC discovery document includes /moneycraft context path on issuer and all endpoints
        AuthDtos.NativeOidcDiscoveryDto discovery = service.buildDiscoveryDocument(nonRootReq);
        Assertions.assertThat(discovery.issuer()).isEqualTo("https://erp.company.local:8443/moneycraft");
        Assertions.assertThat(discovery.authorizationEndpoint())
            .isEqualTo("https://erp.company.local:8443/moneycraft/api/v1/auth/native/authorize");
        Assertions.assertThat(discovery.tokenEndpoint())
            .isEqualTo("https://erp.company.local:8443/moneycraft/api/v1/auth/native/token");
        Assertions.assertThat(discovery.revocationEndpoint())
            .isEqualTo("https://erp.company.local:8443/moneycraft/api/v1/auth/native/revoke");
        Assertions.assertThat(discovery.jwksUri())
            .isEqualTo("https://erp.company.local:8443/moneycraft/api/v1/auth/native/jwks.json");

        // 3. Root ("") context path remains unchanged
        MockHttpServletRequest rootReq = new MockHttpServletRequest("GET", "/api/v1/auth/native/authorize");
        rootReq.setScheme("https");
        rootReq.setServerName("erp.company.local");
        rootReq.setServerPort(8443);
        rootReq.setContextPath("");

        NativeOAuthPkceService.AuthorizeOutcome rootOutcome =
            service.handleBrowserAuthorizeGet(rootReq, queryParams);
        Assertions.assertThat(rootOutcome.redirectTarget().toString()).startsWith("/login?nativeAuthorize=");
    }

    @Test
    void controllerPrefixesRelativeLoginRedirectWithContextPathWithoutTouchingLoopbackCallback() throws Exception {
        NativeOAuthPkceService mockService = Mockito.mock(NativeOAuthPkceService.class);
        NativeOAuthController controller = new NativeOAuthController(mockService, objectMapper);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();

        // Case A: Service returns root-relative /login -> controller ensures /moneycraft prefix
        Mockito.when(mockService.handleBrowserAuthorizeGet(ArgumentMatchers.any(), ArgumentMatchers.anyMap()))
            .thenReturn(new NativeOAuthPkceService.AuthorizeOutcome(
                URI.create("/login?nativeAuthorize=%2Fmoneycraft%2Fapi%2Fv1%2Fauth%2Fnative%2Fauthorize"),
                null,
                "st1",
                false
            ));

        MvcResult res1 = mvc.perform(
            MockMvcRequestBuilders.get("/moneycraft/api/v1/auth/native/authorize")
                .contextPath("/moneycraft")
                .param("state", "st1")
        )
            .andExpect(MockMvcResultMatchers.status().isFound())
            .andReturn();
        Assertions.assertThat(res1.getResponse().getHeader(HttpHeaders.LOCATION))
            .isEqualTo("/moneycraft/login?nativeAuthorize=%2Fmoneycraft%2Fapi%2Fv1%2Fauth%2Fnative%2Fauthorize");

        // Case B: Service already prefixed /moneycraft/login -> controller does NOT double-prefix
        Mockito.when(mockService.handleBrowserAuthorizeGet(ArgumentMatchers.any(), ArgumentMatchers.anyMap()))
            .thenReturn(new NativeOAuthPkceService.AuthorizeOutcome(
                URI.create("/moneycraft/login?nativeAuthorize=%2Fmoneycraft%2Fapi%2Fv1%2Fauth%2Fnative%2Fauthorize"),
                null,
                "st2",
                false
            ));

        MvcResult res2 = mvc.perform(
            MockMvcRequestBuilders.get("/moneycraft/api/v1/auth/native/authorize")
                .contextPath("/moneycraft")
                .param("state", "st2")
        )
            .andExpect(MockMvcResultMatchers.status().isFound())
            .andReturn();
        Assertions.assertThat(res2.getResponse().getHeader(HttpHeaders.LOCATION))
            .isEqualTo("/moneycraft/login?nativeAuthorize=%2Fmoneycraft%2Fapi%2Fv1%2Fauth%2Fnative%2Fauthorize");

        // Case C: Authenticated loopback callback URI is absolute -> controller leaves it untouched
        Mockito.when(mockService.handleBrowserAuthorizeGet(ArgumentMatchers.any(), ArgumentMatchers.anyMap()))
            .thenReturn(new NativeOAuthPkceService.AuthorizeOutcome(
                URI.create("http://127.0.0.1:51923/oauth2/callback?code=mc_nat_cd_abc&state=st3"),
                "mc_nat_cd_abc",
                "st3",
                true
            ));

        MvcResult res3 = mvc.perform(
            MockMvcRequestBuilders.get("/moneycraft/api/v1/auth/native/authorize")
                .contextPath("/moneycraft")
                .param("state", "st3")
        )
            .andExpect(MockMvcResultMatchers.status().isFound())
            .andReturn();
        Assertions.assertThat(res3.getResponse().getHeader(HttpHeaders.LOCATION))
            .isEqualTo("http://127.0.0.1:51923/oauth2/callback?code=mc_nat_cd_abc&state=st3");
    }

    private static final class NoOpTransactionManager implements PlatformTransactionManager {

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            // No-op for pure unit tests
        }

        @Override
        public void rollback(TransactionStatus status) {
            // No-op for pure unit tests
        }
    }
}
