package com.raster.moneycraft.foundation.preferences;

import com.raster.moneycraft.foundation.authority.AdminReceiptService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.crypto.JcsCanonicalizer;
import com.raster.moneycraft.foundation.crypto.TinkCryptoService;
import com.raster.moneycraft.foundation.error.GlobalProblemExceptionHandler;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.OidcClockSource;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Pure JUnit 5 unit tests for Wave 1 server gaps GAP-W1-SRV-002 (Closed Keyboard Registry Validation)
 * and GAP-W1-SRV-003 (412 UI Preferences Conflict Schema Alignment).
 */
class UiPreferencesParityUnitTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void closedKeyboardRegistryAcceptsCanonicalWebAndSwingProfilesContextsCommandsAndChords() throws Exception {
        JsonNode validWeb = objectMapper.readTree("""
            {
              "version": 1,
              "mode": "MODIFIER",
              "locale": "en-GB",
              "profileId": "mc-en-gb-qualified-mod-v1",
              "overrides": [
                {
                  "contextId": "context.dateDialog",
                  "commandId": "context.applyDate",
                  "chordId": "Alt+Shift+A"
                },
                {
                  "contextId": "nav.goTo",
                  "commandId": "editor.close",
                  "chordId": "Ctrl+Shift+F2"
                }
              ]
            }
            """);

        UiPreferencesDtos.KeyboardPreferenceV1Dto parsedWeb =
            UiPreferencesService.validateClosedKeyboardNode(validWeb);
        Assertions.assertThat(parsedWeb.profileId()).isEqualTo("mc-en-gb-qualified-mod-v1");
        Assertions.assertThat(parsedWeb.overrides()).hasSize(2);

        JsonNode validSwing = objectMapper.readTree("""
            {
              "version": 1,
              "mode": "MODIFIER",
              "locale": "en-GB",
              "profileId": "mc-swing-default-en-gb",
              "overrides": [
                {
                  "contextId": "f11.companyFeatures",
                  "commandId": "company.features",
                  "chordId": "ctrl shift F11"
                },
                {
                  "contextId": "search.smartFind",
                  "commandId": "search.smartFind",
                  "chordId": "alt shift F"
                }
              ]
            }
            """);

        UiPreferencesDtos.KeyboardPreferenceV1Dto parsedSwing =
            UiPreferencesService.validateClosedKeyboardNode(validSwing);
        Assertions.assertThat(parsedSwing.profileId()).isEqualTo("mc-swing-default-en-gb");
        Assertions.assertThat(parsedSwing.overrides()).hasSize(2);
    }

    @Test
    void closedKeyboardRegistryAdmitsWave3RejectApprovalDaybookAndUnusedNumbersOverrides() throws Exception {
        JsonNode wave3Web = objectMapper.readTree("""
            {
              "version": 1,
              "mode": "MODIFIER",
              "locale": "en-GB",
              "profileId": "mc-en-gb-qualified-mod-v1",
              "overrides": [
                {
                  "contextId": "journal.rejectConfirm",
                  "commandId": "journal.reject",
                  "chordId": "Alt+Shift+J"
                },
                {
                  "contextId": "journal.rejectConfirm",
                  "commandId": "approval.reject",
                  "chordId": "Alt+Shift+R"
                },
                {
                  "contextId": "journal.postConfirm",
                  "commandId": "approval.post",
                  "chordId": "Alt+Shift+P"
                },
                {
                  "contextId": "report.filters",
                  "commandId": "daybook.filterType",
                  "chordId": "Ctrl+Shift+F4"
                },
                {
                  "contextId": "commands.menu",
                  "commandId": "voucher.unusedNumbers",
                  "chordId": "Ctrl+Alt+U"
                }
              ]
            }
            """);

        UiPreferencesDtos.KeyboardPreferenceV1Dto parsedWeb =
            UiPreferencesService.validateClosedKeyboardNode(wave3Web);
        Assertions.assertThat(parsedWeb.overrides()).hasSize(5);
        Assertions.assertThat(parsedWeb.overrides())
            .extracting(UiPreferencesDtos.KeyboardOverrideDto::contextId)
            .contains("journal.rejectConfirm");
        Assertions.assertThat(parsedWeb.overrides())
            .extracting(UiPreferencesDtos.KeyboardOverrideDto::commandId)
            .containsExactlyInAnyOrder(
                "journal.reject",
                "approval.reject",
                "approval.post",
                "daybook.filterType",
                "voucher.unusedNumbers"
            );

        JsonNode wave3Swing = objectMapper.readTree("""
            {
              "version": 1,
              "mode": "MODIFIER",
              "locale": "en-GB",
              "profileId": "mc-swing-default-en-gb",
              "overrides": [
                {
                  "contextId": "journal.rejectConfirm",
                  "commandId": "approval.reject",
                  "chordId": "alt shift R"
                },
                {
                  "contextId": "journal.postConfirm",
                  "commandId": "approval.post",
                  "chordId": "alt shift P"
                },
                {
                  "contextId": "report.filters",
                  "commandId": "daybook.filterType",
                  "chordId": "ctrl shift F4"
                },
                {
                  "contextId": "commands.menu",
                  "commandId": "voucher.unusedNumbers",
                  "chordId": "ctrl alt U"
                }
              ]
            }
            """);

        UiPreferencesDtos.KeyboardPreferenceV1Dto parsedSwing =
            UiPreferencesService.validateClosedKeyboardNode(wave3Swing);
        Assertions.assertThat(parsedSwing.overrides()).hasSize(4);
    }

    @Test
    void closedKeyboardRegistryRejectsUnknownProfileContextCommandAndDisallowedChords() throws Exception {
        JsonNode badProfile = objectMapper.readTree("""
            {
              "version": 1,
              "mode": "MODIFIER",
              "locale": "en-GB",
              "profileId": "unknown-profile",
              "overrides": []
            }
            """);
        MoneyCraftException profileEx = Assertions.catchThrowableOfType(
            MoneyCraftException.class,
            () -> UiPreferencesService.validateClosedKeyboardNode(badProfile)
        );
        Assertions.assertThat(profileEx.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        Assertions.assertThat(profileEx.code()).isEqualTo("MC-PREFERENCES-KEYBOARD-INVALID");
        Assertions.assertThat(profileEx.fieldErrors()).containsKey("keyboard.profileId");

        JsonNode badContext = objectMapper.readTree("""
            {
              "version": 1,
              "mode": "MODIFIER",
              "locale": "en-GB",
              "profileId": "mc-en-gb-qualified-mod-v1",
              "overrides": [
                {"contextId": "fake.ctx", "commandId": "editor.close", "chordId": "Alt+Shift+C"}
              ]
            }
            """);
        MoneyCraftException ctxEx = Assertions.catchThrowableOfType(
            MoneyCraftException.class,
            () -> UiPreferencesService.validateClosedKeyboardNode(badContext)
        );
        Assertions.assertThat(ctxEx.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        Assertions.assertThat(ctxEx.code()).isEqualTo("MC-PREFERENCES-KEYBOARD-INVALID");
        Assertions.assertThat(ctxEx.fieldErrors()).containsKey("keyboard.overrides[0].contextId");

        JsonNode badCommand = objectMapper.readTree("""
            {
              "version": 1,
              "mode": "MODIFIER",
              "locale": "en-GB",
              "profileId": "mc-en-gb-qualified-mod-v1",
              "overrides": [
                {"contextId": "editor.dirty", "commandId": "fake.cmd", "chordId": "Alt+Shift+S"}
              ]
            }
            """);
        MoneyCraftException cmdEx = Assertions.catchThrowableOfType(
            MoneyCraftException.class,
            () -> UiPreferencesService.validateClosedKeyboardNode(badCommand)
        );
        Assertions.assertThat(cmdEx.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        Assertions.assertThat(cmdEx.code()).isEqualTo("MC-PREFERENCES-KEYBOARD-INVALID");
        Assertions.assertThat(cmdEx.fieldErrors()).containsKey("keyboard.overrides[0].commandId");

        for (String disallowedChord : List.of("a", "Ctrl+N", "Alt+F4", "Meta+Q", "Ctrl+Shift+F99", "bogus+chord")) {
            JsonNode badChord = objectMapper.readTree("""
                {
                  "version": 1,
                  "mode": "MODIFIER",
                  "locale": "en-GB",
                  "profileId": "mc-en-gb-qualified-mod-v1",
                  "overrides": [
                    {"contextId": "editor.dirty", "commandId": "editor.stay", "chordId": "%s"}
                  ]
                }
                """.formatted(disallowedChord));
            MoneyCraftException chordEx = Assertions.catchThrowableOfType(
                MoneyCraftException.class,
                () -> UiPreferencesService.validateClosedKeyboardNode(badChord)
            );
            Assertions.assertThat(chordEx.status())
                .as("Rejected chord %s", disallowedChord)
                .isEqualTo(HttpStatus.BAD_REQUEST);
            Assertions.assertThat(chordEx.code()).isEqualTo("MC-PREFERENCES-KEYBOARD-INVALID");
            Assertions.assertThat(chordEx.fieldErrors()).containsKey("keyboard.overrides[0].chordId");
        }

        // Cross-syntax collision ("Ctrl+Shift+A" vs "ctrl shift A") inside same context is caught
        JsonNode crossSyntaxCollision = objectMapper.readTree("""
            {
              "version": 1,
              "mode": "MODIFIER",
              "locale": "en-GB",
              "profileId": "mc-en-gb-qualified-mod-v1",
              "overrides": [
                {"contextId": "editor.dirty", "commandId": "journal.saveDraft", "chordId": "Ctrl+Shift+A"},
                {"contextId": "editor.dirty", "commandId": "editor.stay", "chordId": "ctrl shift A"}
              ]
            }
            """);
        MoneyCraftException collisionEx = Assertions.catchThrowableOfType(
            MoneyCraftException.class,
            () -> UiPreferencesService.validateClosedKeyboardNode(crossSyntaxCollision)
        );
        Assertions.assertThat(collisionEx.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        Assertions.assertThat(collisionEx.code()).isEqualTo("MC-PREFERENCES-KEYBOARD-COLLISION");
    }

    @Test
    @SuppressWarnings("unchecked")
    void conflict412EmitsStructuredCurrentEnvelopeAndBackwardCompatibleFlatFields() throws Exception {
        UUID installationId = UUID.randomUUID();
        UUID principalId = UUID.randomUUID();

        AuthorityGuard authorityGuard = Mockito.mock(AuthorityGuard.class);
        AdminReceiptService receiptService = Mockito.mock(AdminReceiptService.class);
        TinkCryptoService tinkCrypto = Mockito.mock(TinkCryptoService.class);
        JcsCanonicalizer jcs = new JcsCanonicalizer();
        OidcClockSource clock = new OidcClockSource();
        clock.overrideForTesting(
            Clock.fixed(Instant.parse("2026-06-01T10:00:00Z"), ZoneOffset.UTC),
            System::nanoTime
        );
        JdbcTemplate authorityJdbc = Mockito.mock(JdbcTemplate.class);
        PlatformTransactionManager txManager = new NoOpTransactionManager();

        Mockito.when(tinkCrypto.computeIdempotencyHmac(ArgumentMatchers.any()))
            .thenReturn(new TinkCryptoService.HmacDigestResult(UUID.randomUUID(), new byte[32]));

        UiPreferencesService service = new UiPreferencesService(
            authorityGuard,
            receiptService,
            tinkCrypto,
            jcs,
            clock,
            objectMapper,
            authorityJdbc,
            txManager,
            txManager
        );

        String subjectScope = service.deriveSubjectScope(installationId, principalId);
        String staleEtag = UiPreferencesService.formatEtag(subjectScope, "0");
        String currentEtag = UiPreferencesService.formatEtag(subjectScope, "1");

        UiPreferencesDtos.UiPreferencesV2Dto serverPrefs = new UiPreferencesDtos.UiPreferencesV2Dto(
            2,
            "DARK",
            new BigDecimal("125"),
            UiPreferencesDtos.KeyboardPreferenceV1Dto.defaults()
        );
        String serverPrefsJson = objectMapper.writeValueAsString(serverPrefs);

        Mockito.when(authorityJdbc.query(
            ArgumentMatchers.contains("FROM ma_state"),
            ArgumentMatchers.any(RowMapper.class)
        )).thenReturn(List.of(installationId));

        Mockito.when(authorityJdbc.query(
            ArgumentMatchers.contains("FROM ma_receipt"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any()
        )).thenReturn(List.of());

        Mockito.when(authorityJdbc.queryForObject(
            ArgumentMatchers.contains("FROM ma_principal"),
            ArgumentMatchers.eq(UUID.class),
            ArgumentMatchers.eq(principalId)
        )).thenReturn(principalId);

        Mockito.when(authorityJdbc.query(
            ArgumentMatchers.contains("FROM ma_person_ui_preference"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(principalId),
            ArgumentMatchers.eq(installationId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            java.sql.ResultSet rs = Mockito.mock(java.sql.ResultSet.class);
            Mockito.when(rs.getString("prefs_json")).thenReturn(serverPrefsJson);
            Mockito.when(rs.getLong("revision")).thenReturn(1L);
            Mockito.when(rs.getString("subject_scope")).thenReturn(subjectScope);
            return List.of(mapper.mapRow(rs, 0));
        });

        MoneyCraftPrincipal person = new MoneyCraftPrincipal(
            principalId, "PERSON", "alice", "Alice Accountant",
            List.of(), List.of(), false, null, List.of(), List.of()
        );
        RbacAuthorizationService mockRbac = Mockito.mock(RbacAuthorizationService.class);
        Mockito.when(mockRbac.requirePersonPrincipal()).thenReturn(person);

        UiPreferencesController controller = new UiPreferencesController(service, mockRbac);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();

        String patchBody = """
            {"schemaVersion":2,"changes":{"appearance":"LIGHT"}}
            """;

        mvc.perform(
            MockMvcRequestBuilders.patch("/api/v1/me/ui-preferences")
                .header(HttpHeaders.IF_MATCH, staleEtag)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(patchBody.getBytes(StandardCharsets.UTF_8))
        )
            .andExpect(MockMvcResultMatchers.status().isPreconditionFailed())
            .andExpect(MockMvcResultMatchers.header().string(HttpHeaders.ETAG, currentEtag))
            .andExpect(MockMvcResultMatchers.header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.code").value("MC-PREFERENCES-REVISION-CONFLICT"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.current.preferences.schemaVersion").value(2))
            .andExpect(MockMvcResultMatchers.jsonPath("$.current.preferences.appearance").value("DARK"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.current.preferences.textScalePercent").value(125))
            .andExpect(MockMvcResultMatchers.jsonPath("$.current.revision").value("1"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.current.subjectScope").value(subjectScope))
            .andExpect(MockMvcResultMatchers.jsonPath("$.current.etag").value(currentEtag))
            .andExpect(MockMvcResultMatchers.jsonPath("$.serverCurrent.appearance").value("DARK"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.serverRevision").value("1"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.serverEtag").value(currentEtag))
            .andExpect(MockMvcResultMatchers.jsonPath("$.subjectScope").value(subjectScope))
            .andExpect(MockMvcResultMatchers.jsonPath("$.conflictingFields[0]").value("appearance"));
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
