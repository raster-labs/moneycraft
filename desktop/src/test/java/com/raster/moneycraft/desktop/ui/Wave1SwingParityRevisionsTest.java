package com.raster.moneycraft.desktop.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.raster.moneycraft.desktop.auth.AdmittedNativeIssuerProfile;
import com.raster.moneycraft.desktop.auth.HostNativeIssuerFactory;
import com.raster.moneycraft.desktop.auth.InMemoryAccessTokenHolder;
import com.raster.moneycraft.desktop.auth.NativeAuthSecurityException;
import com.raster.moneycraft.desktop.auth.NativePkceAuthClient;
import com.raster.moneycraft.desktop.auth.PlatformSecretStoreCredentialVault;
import com.raster.moneycraft.desktop.auth.StoredNativeCredentials;
import com.raster.moneycraft.desktop.client.ContextEpochGuard;
import com.raster.moneycraft.desktop.client.DesktopApiClient;
import com.raster.moneycraft.desktop.client.DesktopClientConfig;
import com.raster.moneycraft.desktop.client.DesktopJcsCanonicalizer;
import com.raster.moneycraft.desktop.client.DesktopSessionCoordinator;
import com.raster.moneycraft.desktop.client.VersionedResponse;
import com.raster.moneycraft.desktop.client.dto.CompanyDto;
import com.raster.moneycraft.desktop.client.dto.CreateCompanyCommand;
import com.raster.moneycraft.desktop.device.PrintAttemptLedger;
import com.raster.moneycraft.desktop.device.ScaleAndBarcodeCaptureManager;
import com.raster.moneycraft.desktop.help.ContextualHelpCatalog;
import com.raster.moneycraft.desktop.keyboard.DesktopCommandRegistry;
import com.raster.moneycraft.desktop.keyboard.ModalActionSpec;
import com.raster.moneycraft.desktop.keyboard.ShortcutMode;
import com.raster.moneycraft.desktop.platform.NativeDesktopPlatformAdapter;
import com.raster.moneycraft.desktop.preferences.AppearanceMode;
import com.raster.moneycraft.desktop.preferences.DesktopPreferencesManager;
import com.raster.moneycraft.desktop.preferences.UiPreferencesEnvelopeDto;
import com.raster.moneycraft.desktop.preferences.UiPreferencesV2Dto;
import com.sun.net.httpserver.HttpServer;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import javax.swing.JMenu;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Comprehensive Wave 1 Java 25 Swing Desktop parity verification suite covering every single
 * gap {@code GAP-W1-SWG-001} through {@code GAP-W1-SWG-017} from
 * {@code execution/parity/wave-01/PARITY_GAP_MATRIX.md}.
 */
class Wave1SwingParityRevisionsTest {

    @TempDir
    Path tempDir;

    @Test
    void gap001_physicalKeyEventDispatcherDrivesModalsEscapeGatewayAndRespectsTextFields() {
        MoneyCraftDesktopFrame frame = buildOfflineFrame(true);
        assertEquals(MoneyCraftDesktopFrame.VIEW_GATEWAY, frame.activeViewName());
        assertEquals(0, frame.gatewayTree().selectedIndex());

        // Physical ArrowDown & ArrowUp drive GatewayCascadeTree live
        KeyEvent down = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 1L, 0, KeyEvent.VK_DOWN, KeyEvent.CHAR_UNDEFINED);
        assertTrue(frame.dispatchPhysicalKeyEvent(down, frame.rootPane(), false));
        assertEquals(1, frame.gatewayTree().selectedIndex());

        KeyEvent up = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 2L, 0, KeyEvent.VK_UP, KeyEvent.CHAR_UNDEFINED);
        assertTrue(frame.dispatchPhysicalKeyEvent(up, frame.rootPane(), false));
        assertEquals(0, frame.gatewayTree().selectedIndex());

        // Single-letter mnemonic 'C' drills into Gateway > Create when non-text focused
        KeyEvent mnemonicC = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 3L, 0, KeyEvent.VK_C, 'c');
        assertTrue(frame.dispatchPhysicalKeyEvent(mnemonicC, frame.rootPane(), false));
        assertEquals(2, frame.gatewayTree().currentLevelDepth());
        assertEquals("Gateway > Create", frame.gatewayBreadcrumbText());

        // Typing 'a' inside a JTextField is NOT swallowed by Gateway mnemonics
        JTextField textInput = new JTextField();
        KeyEvent typingInField = new KeyEvent(textInput, KeyEvent.KEY_PRESSED, 4L, 0, KeyEvent.VK_A, 'a');
        assertFalse(frame.dispatchPhysicalKeyEvent(typingInField, textInput, false));
        assertEquals(2, frame.gatewayTree().currentLevelDepth());

        // Physical Escape steps back Gateway L2 -> L1
        KeyEvent escGateway = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 5L, 0, KeyEvent.VK_ESCAPE, KeyEvent.CHAR_UNDEFINED);
        assertTrue(frame.dispatchPhysicalKeyEvent(escGateway, frame.rootPane(), false));
        assertEquals(1, frame.gatewayTree().currentLevelDepth());

        // Physical keystrokes reach active modal and Escape closes it cleanly
        frame.openContextDateDialogModal(LocalDate.of(2026, 4, 20));
        assertEquals("context.dateDialog", frame.commandRegistry().activeModalContextId().orElseThrow());

        KeyEvent escModal = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 6L, 0, KeyEvent.VK_ESCAPE, KeyEvent.CHAR_UNDEFINED);
        assertTrue(frame.dispatchPhysicalKeyEvent(escModal, frame.rootPane(), false));
        assertTrue(frame.commandRegistry().activeModalContextId().isEmpty());
    }

    @Test
    void gap002_realF11CompanyFeaturesModalHydratesEditsPreservesProfileAndSurfacesErrors() throws Exception {
        UUID companyId = UUID.randomUUID();
        AtomicReference<String> lastPutBody = new AtomicReference<>();
        AtomicReference<String> lastIfMatch = new AtomicReference<>();
        AtomicBoolean failNextPut = new AtomicBoolean(false);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/companies/" + companyId, exchange -> {
            String path = exchange.getRequestURI().getPath();
            if ("GET".equals(exchange.getRequestMethod()) && path.endsWith("/periods")) {
                sendJson(exchange, 200, "[]", null);
                return;
            }
            if ("GET".equals(exchange.getRequestMethod()) && path.endsWith("/f12-config")) {
                sendJson(exchange, 200, "{\"showNarrationInDayBook\":true}", "\"v1\"");
                return;
            }
            if ("GET".equals(exchange.getRequestMethod())) {
                String json = companyJson(
                    companyId, "COMP-01", "Raster Textiles Pvt. Ltd.", "42 MG Road, Mumbai",
                    "27", "Maharashtra", "400001", "27AABCR1234F1Z5", 4L, false, false, "50000.00"
                );
                sendJson(exchange, 200, json, "\"v4\"");
                return;
            }
            if ("PUT".equals(exchange.getRequestMethod())) {
                lastPutBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                lastIfMatch.set(exchange.getRequestHeaders().getFirst("If-Match"));
                if (failNextPut.get()) {
                    String errJson = """
                        {"type":"about:blank","title":"Invalid GSTIN format","status":400,
                         "detail":"GSTIN checksum failed","errorCode":"MC-GST-400"}
                        """;
                    sendJson(exchange, 400, errJson, null);
                    return;
                }
                String updatedJson = companyJson(
                    companyId, "COMP-01", "Raster Textiles Pvt. Ltd.", "42 MG Road, Mumbai",
                    "27", "Maharashtra", "400001", "27AABCR1234F1Z9", 5L, true, true, "100000.00"
                );
                sendJson(exchange, 200, updatedJson, "\"v5\"");
            }
        });
        server.start();
        try {
            MoneyCraftDesktopFrame frame = buildConnectedFrame(server);
            CompanyDto initial = new CompanyDto(
                companyId, "COMP-01", "Raster Textiles Pvt. Ltd.", "Raster Textiles",
                "42 MG Road, Mumbai", "IN", "27", "Maharashtra", "400001",
                "+91-22-40001111", "accounts@raster.in", "https://raster.in",
                "AABCR1234F", "U72900MH2020PTC123456",
                "INR", "\u20B9", 2,
                LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 1), null,
                4L, false, false,
                new CreateCompanyCommand.Features(
                    true, true, true, false, true, true, false, true, true,
                    true, false, "REGULAR", "27AABCR1234F1Z5", "MONTHLY", LocalDate.of(2026, 4, 1),
                    false, true, "50000.00", true, false, false, true
                )
            );
            frame.populateCompanies(List.of(initial));
            frame.activateSelectedCompany(initial);

            frame.openF11CompanyFeaturesModal();
            assertEquals("f11.companyFeatures", frame.commandRegistry().activeModalContextId().orElseThrow());
            assertEquals("27AABCR1234F1Z5", frame.f11GstinField().getText());
            assertFalse(frame.f11TcsEnabledCheckBox().isSelected());
            assertFalse(frame.f11PayrollEnabledCheckBox().isSelected());

            // Modify real F11 checkboxes and GSTIN + threshold and accept via Ctrl+A
            frame.f11TcsEnabledCheckBox().setSelected(true);
            frame.f11PayrollEnabledCheckBox().setSelected(true);
            frame.f11GstinField().setText("27AABCR1234F1Z9");
            frame.f11EWayBillThresholdField().setText("100000.00");

            KeyEvent ctrlA = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 10L, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_A, 'a');
            assertTrue(frame.dispatchPhysicalKeyEvent(ctrlA, frame.rootPane(), false));
            awaitCondition(
                () -> frame.commandRegistry().activeModalContextId().isEmpty() && lastPutBody.get() != null,
                8000
            );

            assertTrue(frame.commandRegistry().activeModalContextId().isEmpty());
            assertEquals("\"v4\"", lastIfMatch.get());
            String sent = lastPutBody.get();
            assertNotNull(sent);
            assertTrue(sent.contains("42 MG Road, Mumbai"), "Must preserve existing company address");
            assertTrue(sent.contains("400001"), "Must preserve existing company pincode");
            assertTrue(sent.contains("\"stateCode\":\"27\""), "Must preserve existing stateCode");
            assertTrue(sent.contains("\"tcsEnabled\":true"));
            assertTrue(sent.contains("\"payrollEnabled\":true"));
            assertTrue(sent.contains("27AABCR1234F1Z9"));
            assertTrue(sent.contains("100000.00"));

            // Error case: server returns 400 -> modal stays open and surfaces error cleanly
            failNextPut.set(true);
            frame.openF11CompanyFeaturesModal();
            frame.f11GstinField().setText("INVALID");
            KeyEvent ctrlAFail = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 11L, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_A, 'a');
            assertTrue(frame.dispatchPhysicalKeyEvent(ctrlAFail, frame.rootPane(), false));
            awaitCondition(() -> frame.f11ErrorLabel().getText().contains("MC-GST-400"), 8000);
            assertEquals("f11.companyFeatures", frame.commandRegistry().activeModalContextId().orElseThrow());
            assertTrue(frame.f11ErrorLabel().getText().contains("MC-GST-400"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void gap003_companySelectorLiveFilterCreateAlterErrorHandlingAndGuardedShut() throws Exception {
        UUID createdId = UUID.randomUUID();
        AtomicBoolean rejectCreate = new AtomicBoolean(true);
        AtomicReference<String> createdPayload = new AtomicReference<>();
        AtomicReference<String> alteredPayload = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/companies", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();
            if ("POST".equals(method) && "/api/v1/companies".equals(path)) {
                createdPayload.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                if (rejectCreate.get()) {
                    sendJson(exchange, 400,
                        "{\"title\":\"Duplicate company code\",\"status\":400,\"errorCode\":\"MC-COMP-DUP\"}", null);
                    return;
                }
                sendJson(exchange, 201, companyJson(
                    createdId, "DL-99", "Delhi Precision Works", "Connaught Place",
                    "07", "Delhi", "110001", "07AABCD1111E1Z2", 1L, false, false, "50000.00"
                ), "\"v1\"");
                return;
            }
            if ("PUT".equals(method) && path.endsWith("/" + createdId)) {
                alteredPayload.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                sendJson(exchange, 200, companyJson(
                    createdId, "DL-99", "Delhi Precision Works Altered", "Saket District",
                    "07", "Delhi", "110017", "07AABCD1111E1Z2", 2L, false, false, "50000.00"
                ), "\"v2\"");
                return;
            }
            if ("GET".equals(method) && path.endsWith("/" + createdId)) {
                sendJson(exchange, 200, companyJson(
                    createdId, "DL-99", "Delhi Precision Works", "Connaught Place",
                    "07", "Delhi", "110001", "07AABCD1111E1Z2", 1L, false, false, "50000.00"
                ), "\"v1\"");
                return;
            }
            if ("GET".equals(method) && path.endsWith("/periods")) {
                sendJson(exchange, 200, "[{\"startDate\":\"2026-04-01\",\"endDate\":\"2027-03-31\"}]", null);
                return;
            }
            if ("GET".equals(method) && path.endsWith("/f12-config")) {
                sendJson(exchange, 200, "{\"showNarrationInDayBook\":true}", "\"v1\"");
                return;
            }
            sendJson(exchange, 200, "[]", null);
        });
        server.start();
        try {
            MoneyCraftDesktopFrame frame = buildConnectedFrame(server);

            // Live search filter on company selector & opening actual selected row
            CompanyDto alpha = new CompanyDto(
                UUID.randomUUID(), "C-ALPHA", "Alpha Textiles Ltd", "Alpha",
                "IN", "33", "INR", "\u20B9", 2, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 1), 1L
            );
            CompanyDto beta = new CompanyDto(
                UUID.randomUUID(), "C-BETA", "Beta Steel Works", "Beta",
                "IN", "27", "INR", "\u20B9", 2, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 1), 1L
            );
            frame.populateCompanies(List.of(alpha, beta));
            assertEquals(2, frame.companyTable().getRowCount());

            frame.companySearchField().setText("Beta");
            assertEquals(1, frame.companyTable().getRowCount());
            frame.openSelectedCompanyFromTable();
            assertEquals(beta.id(), frame.epochGuard().activeCompanyId());
            assertEquals(MoneyCraftDesktopFrame.VIEW_GATEWAY, frame.activeViewName());
            frame.companySearchField().setText("");

            // Full Create Company form with 38+ GST states + server error handling (no optimistic corruption)
            assertTrue(IndianGstStates.allStates().size() >= 38);
            frame.openCreateCompanyView();
            frame.createCompanyCodeField().setText("DL-99");
            frame.createCompanyNameField().setText("Delhi Precision Works");
            frame.createCompanyAddressField().setText("Connaught Place");
            frame.createCompanyStateComboBox().setSelectedItem(IndianGstStates.displayOptionForCode("07"));
            frame.createCompanyPincodeField().setText("110001");
            frame.createCompanyTelephoneField().setText("+91-11-23456789");
            frame.createCompanyEmailField().setText("ops@delhiprecision.in");
            frame.createCompanyPanField().setText("AABCD1111E");

            frame.submitCreateCompanyAndOpenF11Features(null);
            awaitCondition(() -> frame.companyFormErrorLabel().getText().contains("MC-COMP-DUP"), 8000);
            assertEquals(MoneyCraftDesktopFrame.VIEW_COMPANY_CREATE, frame.activeViewName());
            assertTrue(frame.companyFormErrorLabel().getText().contains("MC-COMP-DUP"));
            frame.handleEscapeKey(); // dismiss error.recoverable modal before retrying

            // Now server accepts create -> activates company, switches to Gateway, auto-opens F11!
            rejectCreate.set(false);
            frame.submitCreateCompanyAndOpenF11Features(null);
            awaitCondition(
                () -> createdId.equals(frame.epochGuard().activeCompanyId())
                    && "f11.companyFeatures".equals(frame.commandRegistry().activeModalContextId().orElse(""))
                    && createdPayload.get() != null,
                8000
            );
            assertEquals(createdId, frame.epochGuard().activeCompanyId());
            assertEquals(MoneyCraftDesktopFrame.VIEW_GATEWAY, frame.activeViewName());
            assertEquals("f11.companyFeatures", frame.commandRegistry().activeModalContextId().orElseThrow());
            assertTrue(createdPayload.get().contains("\"stateCode\":\"07\""));
            assertTrue(createdPayload.get().contains("Connaught Place"));
            frame.closeModal("f11.companyFeatures");

            // Alter Company updates server record
            frame.openAlterCompanyView();
            waitForEdt();
            assertEquals(MoneyCraftDesktopFrame.VIEW_COMPANY_ALTER, frame.activeViewName());
            frame.createCompanyAddressField().setText("Saket District");
            frame.createCompanyPincodeField().setText("110017");
            frame.submitAlterCompany();
            awaitCondition(
                () -> alteredPayload.get() != null
                    && MoneyCraftDesktopFrame.VIEW_GATEWAY.equals(frame.activeViewName()),
                8000
            );
            assertTrue(alteredPayload.get().contains("Saket District"));
            assertEquals(MoneyCraftDesktopFrame.VIEW_GATEWAY, frame.activeViewName());

            // Shut Company (Ctrl+F3) guarded behind editor.dirty when dirty!
            frame.selectVoucherType("Sales");
            frame.setVoucherDraftDirty(true);
            frame.triggerShutActiveCompany();
            assertEquals("editor.dirty", frame.commandRegistry().activeModalContextId().orElseThrow());

            // Discard via physical 'd' key -> closes dirty modal and shuts company
            KeyEvent discardD = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 20L, 0, KeyEvent.VK_D, 'd');
            assertTrue(frame.dispatchPhysicalKeyEvent(discardD, frame.rootPane(), false));
            assertNotEquals(createdId, frame.epochGuard().activeCompanyId());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void gap004_realF2WorkingDateAndAltF2PeriodModalsValidateAndRefresh() throws Exception {
        List<String> requestedUrls = new CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/companies/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            requestedUrls.add(exchange.getRequestURI().toString());
            if (path.endsWith("/periods")) {
                sendJson(exchange, 200, "[]", null);
                return;
            }
            if (path.endsWith("/f12-config")) {
                sendJson(exchange, 200, "{\"showNarrationInDayBook\":true}", "\"v1\"");
                return;
            }
            sendJson(exchange, 200, "{\"groupRows\":[],\"ledgerRows\":[]}", null);
        });
        server.start();
        try {
            MoneyCraftDesktopFrame frame = buildConnectedFrame(server);
            CompanyDto comp = new CompanyDto(
                UUID.randomUUID(), "C-1", "Test Corp", "Test Corp",
                "IN", "33", "INR", "\u20B9", 2, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 1), 1L
            );
            frame.activateSelectedCompany(comp);
            frame.showView(MoneyCraftDesktopFrame.VIEW_TRIAL_BALANCE);
            waitForEdt();
            requestedUrls.clear();

            // F2 rejects invalid date, accepts Tally DD-MM-YYYY format
            frame.openContextDateDialogModal(LocalDate.of(2026, 4, 15));
            frame.contextDateInputField().setText("not-a-valid-date");
            KeyEvent ctrlA = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 30L, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_A, 'a');
            assertTrue(frame.dispatchPhysicalKeyEvent(ctrlA, frame.rootPane(), false));
            assertEquals("context.dateDialog", frame.commandRegistry().activeModalContextId().orElseThrow());
            assertTrue(frame.contextDateErrorLabel().getText().contains("Invalid date"));

            frame.contextDateInputField().setText("18-05-2026");
            KeyEvent ctrlA2 = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 31L, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_A, 'a');
            assertTrue(frame.dispatchPhysicalKeyEvent(ctrlA2, frame.rootPane(), false));
            assertEquals(LocalDate.of(2026, 5, 18), frame.activeContextDate());
            assertTrue(frame.commandRegistry().activeModalContextId().isEmpty());

            // Alt+F2 rejects to < from, accepts DD-MMM-YYYY and refreshes Trial Balance
            frame.openReportFiltersModal(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31), null);
            frame.reportFromDateInputField().setText("2026-09-01");
            frame.reportToDateInputField().setText("2026-04-01");
            KeyEvent ctrlAPeriodFail = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 32L, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_A, 'a');
            assertTrue(frame.dispatchPhysicalKeyEvent(ctrlAPeriodFail, frame.rootPane(), false));
            assertEquals("report.filters", frame.commandRegistry().activeModalContextId().orElseThrow());
            assertTrue(frame.reportPeriodErrorLabel().getText().contains("cannot precede"));

            frame.reportFromDateInputField().setText("01-Apr-2026");
            frame.reportToDateInputField().setText("30-Jun-2026");
            KeyEvent ctrlAPeriodOk = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 33L, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_A, 'a');
            assertTrue(frame.dispatchPhysicalKeyEvent(ctrlAPeriodOk, frame.rootPane(), false));
            awaitCondition(
                () -> requestedUrls.stream().anyMatch(u -> u.contains("fromDate=2026-04-01") && u.contains("toDate=2026-06-30")),
                8000
            );
            assertEquals(LocalDate.of(2026, 4, 1), frame.activeReportFromDate());
            assertEquals(LocalDate.of(2026, 6, 30), frame.activeReportToDate());
            assertTrue(requestedUrls.stream().anyMatch(u -> u.contains("fromDate=2026-04-01") && u.contains("toDate=2026-06-30")));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void gap005_realF12ScreenConfigurationModalAndApiEtagRbac() throws Exception {
        UUID companyId = UUID.randomUUID();
        AtomicReference<String> receivedIfMatch = new AtomicReference<>();
        AtomicReference<String> receivedBody = new AtomicReference<>();
        AtomicBoolean enforceForbidden = new AtomicBoolean(false);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/companies/" + companyId + "/f12-config", exchange -> {
            if ("GET".equals(exchange.getRequestMethod())) {
                sendJson(exchange, 200,
                    "{\"showOpeningBalances\":true,\"provideLineNarration\":false,\"reportFormat\":\"CONDENSED\",\"scaleFactor\":\"DEFAULT\"}",
                    "\"v2\"");
                return;
            }
            if ("PUT".equals(exchange.getRequestMethod())) {
                receivedIfMatch.set(exchange.getRequestHeaders().getFirst("If-Match"));
                receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                if (enforceForbidden.get()) {
                    sendJson(exchange, 403,
                        "{\"title\":\"Read-only viewer cannot alter F12 configuration\",\"status\":403,\"errorCode\":\"MC-RBAC-403\"}",
                        null);
                    return;
                }
                sendJson(exchange, 200, receivedBody.get(), "\"v3\"");
            }
        });
        server.createContext("/api/v1/companies/" + companyId + "/periods", exchange -> sendJson(exchange, 200, "[]", null));
        server.start();
        try {
            MoneyCraftDesktopFrame frame = buildConnectedFrame(server);
            CompanyDto comp = new CompanyDto(
                companyId, "C-F12", "F12 Corp", "F12 Corp",
                "IN", "33", "INR", "\u20B9", 2, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 1), 1L
            );
            SwingUtilities.invokeAndWait(() -> frame.activateSelectedCompany(comp));
            awaitCondition(() -> "\"v2\"".equals(frame.activeF12ConfigEtag()), 8000);

            // Pressing F12 opens real company.configure modal (NOT preferences screen!)
            SwingUtilities.invokeAndWait(() -> {
                KeyEvent f12 = new KeyEvent(
                    frame.rootPane(), KeyEvent.KEY_PRESSED, 40L, 0, KeyEvent.VK_F12, KeyEvent.CHAR_UNDEFINED
                );
                assertTrue(frame.dispatchPhysicalKeyEvent(f12, frame.rootPane(), false));
                assertEquals("company.configure", frame.commandRegistry().activeModalContextId().orElseThrow());
                assertNotEquals(MoneyCraftDesktopFrame.VIEW_PREFERENCES_AND_HELP, frame.activeViewName());

                frame.f12CheckBoxes().get("provideLineNarration").setSelected(true);
                frame.f12ReportFormatBox().setSelectedItem("DETAILED");
                frame.f12ScaleFactorBox().setSelectedItem("LAKHS");

                KeyEvent ctrlA = new KeyEvent(
                    frame.rootPane(), KeyEvent.KEY_PRESSED, 41L, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_A, 'a'
                );
                assertTrue(frame.dispatchPhysicalKeyEvent(ctrlA, frame.rootPane(), false));
            });
            awaitCondition(
                () -> frame.commandRegistry().activeModalContextId().isEmpty()
                    && receivedBody.get() != null
                    && frame.activeF12Config() != null
                    && "LAKHS".equals(frame.activeF12Config().scaleFactor()),
                8000
            );

            assertEquals("\"v2\"", receivedIfMatch.get());
            assertTrue(receivedBody.get().contains("\"provideLineNarration\":true"));
            assertTrue(receivedBody.get().contains("\"reportFormat\":\"DETAILED\""));
            assertTrue(receivedBody.get().contains("\"scaleFactor\":\"LAKHS\""));
            assertEquals("LAKHS", frame.activeF12Config().scaleFactor());

            // 403 RBAC failure surfaces inline error cleanly
            enforceForbidden.set(true);
            SwingUtilities.invokeAndWait(() -> {
                frame.openF12ConfigureModal();
                KeyEvent ctrlAFail = new KeyEvent(
                    frame.rootPane(), KeyEvent.KEY_PRESSED, 42L, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_A, 'a'
                );
                assertTrue(frame.dispatchPhysicalKeyEvent(ctrlAFail, frame.rootPane(), false));
            });
            awaitCondition(() -> frame.f12ErrorLabel().getText().contains("MC-RBAC-403"), 8000);
            assertEquals("company.configure", frame.commandRegistry().activeModalContextId().orElseThrow());
            assertTrue(frame.f12ErrorLabel().getText().contains("MC-RBAC-403"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void gap006_realAltGGoToFuzzyLauncherDepth8CapFocusRestoreAndCtrlGSwitchTo() {
        MoneyCraftDesktopFrame frame = buildOfflineFrame(true);
        frame.selectVoucherType("Sales");
        frame.voucherDebitField().setText("25000.00");
        frame.voucherCreditField().setText("25000.00");
        frame.voucherNarrationField().setText("Focus restore proof");
        frame.setVoucherDraftDirty(true);

        // Alt+G opens real fuzzy launcher with 30+ destinations
        KeyEvent altG = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 50L, InputEvent.ALT_DOWN_MASK, KeyEvent.VK_G, 'g');
        assertTrue(frame.dispatchPhysicalKeyEvent(altG, frame.voucherNarrationField(), false));
        assertEquals("nav.goTo", frame.commandRegistry().activeModalContextId().orElseThrow());
        assertTrue(frame.goToResultsList().getModel().getSize() >= 25);

        // Fuzzy filter finds GSTR-1 cleanly
        frame.goToSearchField().setText("gstr 1");
        assertTrue(frame.goToResultsList().getModel().getSize() >= 1);
        assertTrue(frame.goToResultsList().getModel().getElementAt(0).contains("GSTR-1"));
        frame.closeModal("nav.goTo");

        // Enforce depth-8 stack cap + originating focus capture & restore on Escape
        frame.triggerGoToOverlay(MoneyCraftDesktopFrame.VIEW_TRIAL_BALANCE, frame.voucherNarrationField());
        for (int i = 2; i <= MoneyCraftDesktopFrame.MAX_GOTO_STACK_DEPTH; i++) {
            frame.triggerGoToOverlay(MoneyCraftDesktopFrame.VIEW_DAY_BOOK, frame.rootPane());
        }
        assertEquals(MoneyCraftDesktopFrame.MAX_GOTO_STACK_DEPTH, frame.goToStackDepth());

        // 9th push is rejected (bounded at depth 8)
        frame.triggerGoToOverlay(MoneyCraftDesktopFrame.VIEW_TRIAL_BALANCE, frame.rootPane());
        assertEquals(MoneyCraftDesktopFrame.MAX_GOTO_STACK_DEPTH, frame.goToStackDepth());
        assertTrue(frame.statusBannerLabel().getText().contains("8/8"));

        // Unwind all 8 frames -> restores dirty voucher & originating focus component!
        for (int i = 0; i < MoneyCraftDesktopFrame.MAX_GOTO_STACK_DEPTH; i++) {
            frame.handleEscapeKey();
        }
        assertEquals(0, frame.goToStackDepth());
        assertEquals(MoneyCraftDesktopFrame.VIEW_VOUCHER_ENTRY, frame.activeViewName());
        assertTrue(frame.isVoucherDraftDirty());
        assertEquals("Focus restore proof", frame.voucherNarrationField().getText());
        assertSame(frame.voucherNarrationField(), frame.lastRestoredFocusComponent());

        // Ctrl+G Switch To while dirty routes through editor.dirty (canonical nav.goTo context in switch mode)
        KeyEvent ctrlG = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 51L, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_G, 'g');
        assertTrue(frame.dispatchPhysicalKeyEvent(ctrlG, frame.rootPane(), false));
        assertEquals("nav.goTo", frame.commandRegistry().activeModalContextId().orElseThrow());
        assertTrue(frame.isGoToLauncherSwitchMode());
        assertTrue(frame.activateGoToDestinationByQuery("Day Book"));
        assertEquals("editor.dirty", frame.commandRegistry().activeModalContextId().orElseThrow());
    }

    @Test
    void gap007_realSmartFindModalScopeToggleAnd13RowCommandsMenu() throws Exception {
        UUID companyId = UUID.randomUUID();
        List<String> smartFindQueries = new CopyOnWriteArrayList<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/companies/" + companyId + "/search/smartfind", exchange -> {
            smartFindQueries.add(exchange.getRequestURI().getQuery());
            sendJson(exchange, 200, """
                {"items":[
                    {"entityType":"REPORT","name":"Trial Balance","code":"TB","route":"/app/reports/trial-balance"}
                ]}
                """, null);
        });
        server.createContext("/api/v1/companies/" + companyId + "/periods", exchange -> sendJson(exchange, 200, "[]", null));
        server.createContext("/api/v1/companies/" + companyId + "/f12-config", exchange -> sendJson(exchange, 200, "{}", "\"v1\""));
        server.createContext("/api/v1/companies/" + companyId + "/reports/trial-balance",
            exchange -> sendJson(exchange, 200, "{\"groupRows\":[],\"ledgerRows\":[]}", null));
        server.start();
        try {
            MoneyCraftDesktopFrame frame = buildConnectedFrame(server);
            CompanyDto comp = new CompanyDto(
                companyId, "C-SF", "SmartFind Corp", "SmartFind Corp",
                "IN", "33", "INR", "\u20B9", 2, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 1), 1L
            );
            frame.activateSelectedCompany(comp);
            waitForEdt();

            // Alt+F opens real search.smartFind modal
            KeyEvent altF = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 60L, InputEvent.ALT_DOWN_MASK, KeyEvent.VK_F, 'f');
            assertTrue(frame.dispatchPhysicalKeyEvent(altF, frame.rootPane(), false));
            assertEquals("search.smartFind", frame.commandRegistry().activeModalContextId().orElseThrow());
            assertEquals("ACTIVE", frame.smartFindScope());

            // Alt+S toggles scope to ALL_OPEN_COMPANIES and re-queries backend
            KeyEvent altS = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 61L, InputEvent.ALT_DOWN_MASK, KeyEvent.VK_S, 's');
            assertTrue(frame.dispatchPhysicalKeyEvent(altS, frame.smartFindSearchField(), false));
            waitForEdt();
            assertEquals("ALL_OPEN_COMPANIES", frame.smartFindScope());
            assertTrue(smartFindQueries.stream().anyMatch(q -> q != null && q.contains("scope=ALL_OPEN_COMPANIES")));

            // Selecting returned canonical route navigates to Trial Balance
            assertTrue(frame.activateSelectedSmartFindHit());
            assertEquals(MoneyCraftDesktopFrame.VIEW_TRIAL_BALANCE, frame.activeViewName());

            // Ctrl+K opens searchable 13-row commands.menu
            KeyEvent ctrlK = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 62L, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_K, 'k');
            assertTrue(frame.dispatchPhysicalKeyEvent(ctrlK, frame.rootPane(), false));
            assertEquals("commands.menu", frame.commandRegistry().activeModalContextId().orElseThrow());
            assertEquals(13, frame.commandsMenuEntries().size());

            frame.commandsMenuSearchField().setText("shut");
            assertEquals(List.of("company.shut"), frame.commandsMenuEntries());
            frame.closeModal("commands.menu");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void gap008_topOmniBarMenusCompleteDoc59ItemsAndPrintConfiguration() {
        MoneyCraftDesktopFrame frame = buildOfflineFrame(true);

        String[] keys = {"COMPANY", "DATA", "EXCHANGE", "IMPORT", "EXPORT", "SHARE", "PRINT"};
        int[] vks = {KeyEvent.VK_K, KeyEvent.VK_Y, KeyEvent.VK_Z, KeyEvent.VK_O, KeyEvent.VK_E, KeyEvent.VK_M, KeyEvent.VK_P};
        for (int i = 0; i < keys.length; i++) {
            KeyEvent altKey = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 70L + i, InputEvent.ALT_DOWN_MASK, vks[i], 'a');
            assertTrue(frame.dispatchPhysicalKeyEvent(altKey, frame.rootPane(), false));
            assertEquals(keys[i], frame.lastOpenedTopMenu());
            assertTrue(frame.isTopMenuDropdownOpen());
            JMenu menu = frame.topMenuByKey(keys[i]);
            assertNotNull(menu);
            assertTrue(menu.getItemCount() >= 3, "Menu " + keys[i] + " must contain full Doc 59 items");
        }
        assertTrue(frame.topMenuByKey("COMPANY").getItemCount() >= 10);
        assertTrue(frame.topMenuByKey("IMPORT").getItemCount() >= 5);
        assertTrue(frame.topMenuByKey("EXPORT").getItemCount() >= 4);
        assertTrue(frame.topMenuByKey("PRINT").getItemCount() >= 4);

        frame.openPrintConfigurationModal();
        assertEquals("print.configure", frame.commandRegistry().activeModalContextId().orElseThrow());
        KeyEvent ctrlA = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 80L, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_A, 'a');
        assertTrue(frame.dispatchPhysicalKeyEvent(ctrlA, frame.rootPane(), false));
        assertTrue(frame.statusBannerLabel().getText().contains("Print Configuration saved"));
    }

    @Test
    void gap009_exactSixLayerEscapeUnwindPriorityAndUncertainNoOp() {
        MoneyCraftDesktopFrame frame = buildOfflineFrame(true);

        // Layer 1 (Help) -> Layer 2 (Dropdown) -> Layer 3 (Modal) -> Layer 4 (Go To) -> Layer 5 (Gateway) -> Layer 6 (Dirty)
        frame.selectVoucherType("Journal");
        frame.setVoucherDraftDirty(true);
        frame.triggerGoToOverlay(MoneyCraftDesktopFrame.VIEW_TRIAL_BALANCE, frame.voucherDebitField());
        assertEquals(1, frame.goToStackDepth());

        // Push request.uncertain + open dropdown + open help overlay simultaneously
        frame.openRequestUncertainModal(false, () -> { }, () -> { });
        frame.openTopMenuDropdown("COMPANY");
        frame.openContextualHelpForCurrentScreen();
        assertTrue(frame.helpCatalog().activeOverlayEntry().isPresent());
        assertTrue(frame.isTopMenuDropdownOpen());
        assertEquals("request.uncertain", frame.commandRegistry().activeModalContextId().orElseThrow());

        // 1st Esc: Layer 1 closes Help ONLY
        frame.handleEscapeKey();
        assertTrue(frame.helpCatalog().activeOverlayEntry().isEmpty());
        assertTrue(frame.isTopMenuDropdownOpen());
        assertEquals("request.uncertain", frame.commandRegistry().activeModalContextId().orElseThrow());

        // 2nd Esc: Layer 2 closes open dropdown ONLY
        frame.handleEscapeKey();
        assertFalse(frame.isTopMenuDropdownOpen());
        assertEquals("request.uncertain", frame.commandRegistry().activeModalContextId().orElseThrow());

        // 3rd Esc: Layer 3 on request.uncertain is STRICT NO-OP (modal stays open AND Go To stack intact!)
        frame.handleEscapeKey();
        assertEquals("request.uncertain", frame.commandRegistry().activeModalContextId().orElseThrow());
        assertEquals(1, frame.goToStackDepth());
        frame.closeModal("request.uncertain");

        // Layer 3 on company.initial with no active company is non-dismissing
        frame.epochGuard().onCompanySwitched(null);
        frame.openCompanyInitialModal(() -> { });
        frame.handleEscapeKey();
        assertEquals("company.initial", frame.commandRegistry().activeModalContextId().orElseThrow());
        frame.closeModal("company.initial");

        // Layer 4: Esc pops Alt+G stack back to dirty voucher
        frame.handleEscapeKey();
        assertEquals(0, frame.goToStackDepth());
        assertEquals(MoneyCraftDesktopFrame.VIEW_VOUCHER_ENTRY, frame.activeViewName());
        assertTrue(frame.isVoucherDraftDirty());

        // Layer 6: Esc on dirty voucher opens editor.dirty; Esc on editor.dirty acts as Stay!
        frame.handleEscapeKey();
        assertEquals("editor.dirty", frame.commandRegistry().activeModalContextId().orElseThrow());
        frame.handleEscapeKey();
        assertTrue(frame.commandRegistry().activeModalContextId().isEmpty());
        assertEquals(MoneyCraftDesktopFrame.VIEW_VOUCHER_ENTRY, frame.activeViewName());
        assertTrue(frame.isVoucherDraftDirty());

        // Layer 5: Gateway L3 -> L2 -> L1 unwind strictly one level per Esc
        frame.setVoucherDraftDirty(false);
        frame.showView(MoneyCraftDesktopFrame.VIEW_GATEWAY);
        frame.triggerGatewayMnemonic('D');
        frame.triggerGatewayMnemonic('A');
        assertEquals(3, frame.gatewayTree().currentLevelDepth());
        frame.handleEscapeKey();
        assertEquals(2, frame.gatewayTree().currentLevelDepth());
        frame.handleEscapeKey();
        assertEquals(1, frame.gatewayTree().currentLevelDepth());
    }

    @Test
    void gap010_relaunchAndDockReopenRotatesRefreshTokenInsteadOfSendingSentinelBearer() throws Exception {
        List<String> observedAuthHeaders = new CopyOnWriteArrayList<>();
        AtomicInteger refreshCalls = new AtomicInteger(0);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/auth/native/token", exchange -> {
            refreshCalls.incrementAndGet();
            String tokenJson = """
                {"access_token":"fresh-rotated-access-token","refresh_token":"rotated-refresh-2",
                 "expires_in":900,"token_type":"Bearer","subject":"user-1"}
                """;
            sendJson(exchange, 200, tokenJson, null);
        });
        server.createContext("/api/v1/companies", exchange -> {
            observedAuthHeaders.add(exchange.getRequestHeaders().getFirst("Authorization"));
            sendJson(exchange, 200, "[]", null);
        });
        server.start();
        try {
            URI origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            DesktopClientConfig config = DesktopClientConfig.loopbackTestConfig(origin);
            InMemoryAccessTokenHolder memHolder = new InMemoryAccessTokenHolder();
            TestMemorySecretBackend secretBackend = new TestMemorySecretBackend();
            PlatformSecretStoreCredentialVault vault = new PlatformSecretStoreCredentialVault(
                origin, HostNativeIssuerFactory.SWING_PUBLIC_CLIENT_ID, "default-profile", memHolder, secretBackend, true
            );

            // Initial sign-in stores refresh token in OS vault and access token in RAM
            vault.store(new StoredNativeCredentials(
                origin.toString(), "user-1", HostNativeIssuerFactory.DEFAULT_NATIVE_AUDIENCE,
                "initial-token", "refresh-1", Instant.now().plusSeconds(600), List.of("openid", "profile")
            ));
            // Simulate app relaunch / Dock reopen: RAM cleared, OS vault still holds refresh token!
            memHolder.clear();

            StoredNativeCredentials reloaded = vault.load().orElseThrow();
            assertNull(reloaded.accessToken(), "Must NOT return sentinel string as access token");
            assertFalse(reloaded.hasUsableAccessToken(Instant.now()));
            assertEquals("refresh-1", reloaded.refreshToken());

            // Also verify DesktopApiClient refuses the sentinel even if supplied directly
            DesktopApiClient sentinelGuardClient = new DesktopApiClient(
                config,
                new DesktopJcsCanonicalizer(),
                () -> Optional.of(PlatformSecretStoreCredentialVault.REFRESH_REQUIRED_SENTINEL)
            );
            assertThrows(Exception.class, () -> sentinelGuardClient.listCompanies().join());

            // Now verify NativePkceAuthClient + DesktopSessionCoordinator automatically rotate refresh token!
            AdmittedNativeIssuerProfile profile = HostNativeIssuerFactory.forHostOrigin(origin, true);
            NativePkceAuthClient authClient = new NativePkceAuthClient(vault, uri -> { });
            DesktopApiClient apiClient = new DesktopApiClient(
                config,
                new DesktopJcsCanonicalizer(),
                () -> authClient.currentAccessTokenOrRefresh(profile)
            );
            DesktopCommandRegistry registry = new DesktopCommandRegistry();
            DesktopPreferencesManager prefs = new DesktopPreferencesManager(
                origin, tempDir.resolve("prefs-relaunch"), "mc-swing-default-en-gb", registry, () -> false
            );
            DesktopSessionCoordinator coordinator = new DesktopSessionCoordinator(
                apiClient, authClient, profile, new ContextEpochGuard(), prefs, registry
            );

            List<CompanyDto> companies = coordinator.hydrateSessionFromCurrentTokenAsync().get(5, TimeUnit.SECONDS);
            assertNotNull(companies);
            assertEquals(1, refreshCalls.get(), "Must rotate refresh token on relaunch/reopen");
            assertEquals(List.of("Bearer fresh-rotated-access-token"), observedAuthHeaders);
            assertFalse(observedAuthHeaders.stream().anyMatch(
                h -> h != null && h.contains(PlatformSecretStoreCredentialVault.REFRESH_REQUIRED_SENTINEL)
            ));
            coordinator.close();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void gap011_windowCloseGuardProtectsDirtyDraftAndMacOsDockReopen() {
        // 1. macOS lifecycle: dirty draft blocks close & opens editor.dirty; clean close hides (non-terminating)
        AtomicBoolean reopened = new AtomicBoolean(false);
        MoneyCraftDesktopFrame macFrame = buildOfflineFrameWithOs("Mac OS X", () -> reopened.set(true));
        macFrame.selectVoucherType("Payment");
        macFrame.setVoucherDraftDirty(true);

        assertFalse(macFrame.handleWindowCloseRequest());
        assertEquals("editor.dirty", macFrame.commandRegistry().activeModalContextId().orElseThrow());
        assertFalse(macFrame.platformAdapter().isApplicationTerminated());
        macFrame.closeModal("editor.dirty");

        macFrame.setVoucherDraftDirty(false);
        assertTrue(macFrame.handleWindowCloseRequest());
        assertFalse(macFrame.platformAdapter().isApplicationTerminated(), "macOS close hides without terminating");
        macFrame.handleWindowReopen();
        assertEquals(MoneyCraftDesktopFrame.VIEW_VOUCHER_ENTRY, macFrame.activeViewName());

        // 2. Windows lifecycle: clean close terminates application
        MoneyCraftDesktopFrame winFrame = buildOfflineFrameWithOs("Windows 11", () -> { });
        winFrame.setVoucherDraftDirty(false);
        assertTrue(winFrame.handleWindowCloseRequest());
        assertTrue(winFrame.platformAdapter().isApplicationTerminated());
    }

    @Test
    void gap012_liveThemeScaleRepaintAsyncOffEdtPreferencesOsDarkDetectorAndKeyboardModal() {
        MoneyCraftDesktopFrame frame = buildOfflineFrame(true);
        assertEquals(BrandSwingTheme.PAPER, frame.shellContentPanel().getBackground());

        // Switch to Dark + 150% scale and verify live recursive repaint on existing Swing tree!
        frame.preferencesManager().saveLocalDesktopOverride(AppearanceMode.DARK, new BigDecimal("150"), null);
        frame.refreshThemeAndScale();
        assertEquals(BrandSwingTheme.DARK_PAGE, frame.shellContentPanel().getBackground());

        // OS dark detector executes cleanly without throwing in headless/desktop environments
        DesktopPreferencesManager.detectOsDarkMode();

        // Rebind host origin cleanly
        URI newOrigin = URI.create("https://erp.company.local:9443/moneycraft");
        frame.preferencesManager().rebindHostOrigin(newOrigin);
        assertEquals(newOrigin, frame.preferencesManager().hostOrigin());

        // Keyboard Settings modal exposes real mode/profile/wedge controls and applies them!
        frame.openKeyboardSettingsModal();
        assertEquals("keyboard.settings", frame.commandRegistry().activeModalContextId().orElseThrow());
        frame.keyboardModeComboBox().setSelectedItem(ShortcutMode.MODIFIER);
        frame.keyboardModalWedgeCheckBox().setSelected(true);
        KeyEvent ctrlA = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 90L, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_A, 'a');
        assertTrue(frame.dispatchPhysicalKeyEvent(ctrlA, frame.rootPane(), false));

        assertEquals(ShortcutMode.MODIFIER, frame.commandRegistry().preferenceState().mode());
        assertTrue(frame.commandRegistry().isUnframedWedgeScannerActive());
    }

    @Test
    void gap013_securityHardeningFailClosedJwsMacOsStdinKeychainAndContextPathPreservation() throws Exception {
        // 1. Fail-closed JWS verification when verificationKey == null (live refresh returning unverified id_token)
        String header = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("{\"alg\":\"RS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("{\"iss\":\"http://127.0.0.1\",\"sub\":\"u1\",\"aud\":\"moneycraft-api\",\"exp\":4102444800}".getBytes(StandardCharsets.UTF_8));
        String fakeJwt = header + "." + payload + ".ZmFrZXNpZw";

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/moneycraft/api/v1/auth/native/token", exchange -> sendJson(
            exchange, 200,
            "{\"access_token\":\"tok\",\"refresh_token\":\"ref2\",\"id_token\":\"" + fakeJwt + "\",\"expires_in\":900}",
            null
        ));
        server.createContext("/moneycraft/api/v1/auth/native/.well-known/openid-configuration", exchange -> sendJson(
            exchange, 404, "{\"title\":\"not found\"}", null
        ));
        server.start();
        try {
            URI originWithContext = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/moneycraft");
            AdmittedNativeIssuerProfile profile = HostNativeIssuerFactory.forHostOrigin(originWithContext, true);

            // Non-root Servlet context path (/moneycraft) preserved across issuer and all OAuth endpoints!
            assertEquals(originWithContext, profile.issuerUri());
            assertEquals(
                URI.create(originWithContext + "/api/v1/auth/native/authorize"),
                profile.authorizationEndpoint()
            );
            assertEquals(
                URI.create(originWithContext + "/api/v1/auth/native/token"),
                profile.tokenEndpoint()
            );
            assertEquals(
                URI.create(originWithContext + "/api/v1/auth/native/revoke"),
                profile.revocationEndpoint()
            );

            InMemoryAccessTokenHolder memHolder = new InMemoryAccessTokenHolder();
            PlatformSecretStoreCredentialVault vault = new PlatformSecretStoreCredentialVault(
                originWithContext, HostNativeIssuerFactory.SWING_PUBLIC_CLIENT_ID, "p1",
                memHolder, new TestMemorySecretBackend(), true
            );
            vault.store(new StoredNativeCredentials(
                originWithContext.toString(), "u1", HostNativeIssuerFactory.DEFAULT_NATIVE_AUDIENCE,
                null, "ref-1", Instant.EPOCH, List.of("openid")
            ));
            try (NativePkceAuthClient authClient = new NativePkceAuthClient(vault, uri -> { })) {
                NativeAuthSecurityException ex = assertThrows(
                    NativeAuthSecurityException.class,
                    () -> authClient.rotateRefreshToken(profile)
                );
                assertEquals("MC-IDTOKEN-KEY-UNAVAILABLE", ex.errorCode());
            }
        } finally {
            server.stop(0);
        }

        // 2. macOS Keychain backend uses interactive stdin (`-i`), NEVER `-w <secret>` on CLI argv!
        List<String> args = PlatformSecretStoreCredentialVault.MacOsKeychainBackend.interactiveWriteCommandArgs();
        assertEquals(List.of("/usr/bin/security", "-i"), args);
        assertFalse(args.contains("-w"));
        String stdinCmd = PlatformSecretStoreCredentialVault.MacOsKeychainBackend.formatInteractiveAddCommand(
            "acct-key-1", "c3VwZXItc2VjcmV0"
        );
        assertTrue(stdinCmd.startsWith("add-generic-password -U"));
    }

    @Test
    void gap014_contextSensitiveF1HelpAndHelp110026Alignment() {
        MoneyCraftDesktopFrame frame = buildOfflineFrame(true);

        assertEquals("HELP-110-026", frame.resolveContextualHelpIdForCurrentState());
        assertTrue(frame.helpCatalog().findByHelpId("HELP-110-026").orElseThrow().title().contains("Keyboard shortcuts"));
        assertTrue(frame.helpCatalog().findByHelpId("HELP-110-027").orElseThrow().title().contains("Local printers"));

        frame.selectVoucherType("Sales");
        assertEquals("HELP-110-010", frame.resolveContextualHelpIdForCurrentState());

        frame.showView(MoneyCraftDesktopFrame.VIEW_TRIAL_BALANCE);
        assertEquals("HELP-110-016", frame.resolveContextualHelpIdForCurrentState());

        frame.showView(MoneyCraftDesktopFrame.VIEW_PREFERENCES_AND_HELP);
        assertEquals("HELP-110-001", frame.resolveContextualHelpIdForCurrentState());

        frame.showView(MoneyCraftDesktopFrame.VIEW_DEVICE_CONSOLE);
        assertEquals("HELP-110-027", frame.resolveContextualHelpIdForCurrentState());

        frame.openRequestUncertainModal(false, () -> { }, () -> { });
        assertEquals("HELP-110-014", frame.resolveContextualHelpIdForCurrentState());

        KeyEvent f1 = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 100L, 0, KeyEvent.VK_F1, KeyEvent.CHAR_UNDEFINED);
        assertTrue(frame.dispatchPhysicalKeyEvent(f1, frame.rootPane(), false));
        assertEquals("HELP-110-014", frame.helpCatalog().activeOverlayEntry().orElseThrow().helpId());
    }

    @Test
    void gap015_zeroShellChordCollisionsAndPlatformShortcutMask() {
        MoneyCraftDesktopFrame frame = buildOfflineFrame(true);
        DesktopCommandRegistry registry = frame.commandRegistry();

        // Collect all shell-bound commands from the actual shell InputMap
        List<String> boundShellCommands = new java.util.ArrayList<>();
        javax.swing.InputMap inputMap = frame.shellContentPanel().getInputMap(javax.swing.JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        if (inputMap.allKeys() != null) {
            for (KeyStroke ks : inputMap.allKeys()) {
                Object cmd = inputMap.get(ks);
                if (cmd != null && !boundShellCommands.contains(cmd.toString())) {
                    boundShellCommands.add(cmd.toString());
                }
            }
        }
        assertTrue(boundShellCommands.size() >= 35, "Expected >= 35 bound shell commands, found: " + boundShellCommands.size());
        Map<KeyStroke, List<String>> collisions = registry.findChordCollisionsInScope(boundShellCommands);
        assertTrue(collisions.isEmpty(), "Expected zero SHELL chord collisions, found: " + collisions);

        int platformMask = DesktopCommandRegistry.resolvePlatformMenuShortcutMask();
        assertTrue(platformMask == InputEvent.META_DOWN_MASK || platformMask == InputEvent.CTRL_DOWN_MASK);
    }

    @Test
    void gap016_gatewayCreateVsAlterDistinctionAndLevel1StatutoryReports() {
        MoneyCraftDesktopFrame frame = buildOfflineFrame(true);

        // C -> Accounting Masters -> Ledger opens MastersWorkbenchPanel in CREATE mode
        frame.triggerGatewayMnemonic('C');
        frame.triggerGatewayEnter();
        frame.gatewayTree().moveSelection(1);
        GatewayCascadeTree.DrillOutcome createLeaf = frame.triggerGatewayEnter();
        assertEquals("MASTER_CREATE:LEDGER", createLeaf.leafTargetActionId());
        assertEquals(MastersWorkbenchPanel.WorkbenchMode.CREATE, frame.mastersPanel().activeMode());

        // A -> Accounting Masters -> Ledger opens MastersWorkbenchPanel in ALTER mode
        frame.showView(MoneyCraftDesktopFrame.VIEW_GATEWAY);
        frame.gatewayTree().resetToRoot();
        frame.triggerGatewayMnemonic('A');
        frame.triggerGatewayEnter();
        frame.gatewayTree().moveSelection(1);
        GatewayCascadeTree.DrillOutcome alterLeaf = frame.triggerGatewayEnter();
        assertEquals("MASTER_ALTER:LEDGER", alterLeaf.leafTargetActionId());
        assertEquals(MastersWorkbenchPanel.WorkbenchMode.ALTER, frame.mastersPanel().activeMode());

        // Level 1 'O' Statutory Reports exists and drills cleanly to GST & TDS reports
        frame.showView(MoneyCraftDesktopFrame.VIEW_GATEWAY);
        frame.gatewayTree().resetToRoot();
        GatewayCascadeTree.DrillOutcome statL2 = frame.triggerGatewayMnemonic('O');
        assertTrue(statL2.drilledIntoSubmenu());
        assertEquals("Gateway > Statutory Reports", statL2.breadcrumb());
        GatewayCascadeTree.DrillOutcome gstr1 = frame.triggerGatewayMnemonic('1');
        assertEquals("STAT_REPORT:GSTR_1", gstr1.leafTargetActionId());
    }

    @Test
    void gap017_fullCompanyDtoAnd412PreferencesConflictHydration() throws Exception {
        // 1. Deserialize full server CompanySummaryDto JSON into CompanyDto
        DesktopJcsCanonicalizer canonicalizer = new DesktopJcsCanonicalizer();
        UUID id = UUID.randomUUID();
        String json = companyJson(
            id, "FULL-01", "Full Field Co.", "123 Anna Salai, Chennai",
            "33", "Tamil Nadu", "600002", "33AABCF9999K1Z5", 7L, true, true, "75000.00"
        );
        CompanyDto parsed = canonicalizer.wireMapper().readValue(json, CompanyDto.class);
        assertEquals("123 Anna Salai, Chennai", parsed.addressLines());
        assertEquals("Tamil Nadu", parsed.stateName());
        assertEquals("600002", parsed.pinCode());
        assertEquals("+91-44-28001234", parsed.telephone());
        assertEquals("info@company.in", parsed.email());
        assertEquals("https://company.in", parsed.website());
        assertEquals("AABCF9999K", parsed.panMasked());
        assertEquals("U72900TN2024PTC001234", parsed.cin());
        assertTrue(parsed.tcsEnabled());
        assertTrue(parsed.payrollEnabled());
        assertEquals(0, new BigDecimal("75000.00").compareTo(new BigDecimal(parsed.features().eWayBillThresholdLimit())));

        // 2. HTTP 412 Preferences Conflict parsing + reloadLatestFromConflict without extra GET!
        String subjectScope = "subject-scope-user-0001";
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/me/ui-preferences", exchange -> {
            String conflictBody = """
                {
                  "type": "about:blank",
                  "title": "UI preferences revision conflict",
                  "status": 412,
                  "detail": "Another session saved revision rev-9",
                  "errorCode": "MC-PREF-CONFLICT",
                  "conflictingFields": ["appearance", "textScalePercent"],
                  "serverRevision": "rev-9",
                  "serverEtag": "\\"rev-9\\"",
                  "current": {
                    "subjectScope": "%s",
                    "revision": "rev-9",
                    "etag": "\\"rev-9\\"",
                    "preferences": {
                      "schemaVersion": 2,
                      "appearance": "DARK",
                      "textScalePercent": 125,
                      "keyboard": {
                        "version": 1,
                        "mode": "CHARACTER",
                        "locale": "en-GB",
                        "profileId": null,
                        "overrides": []
                      }
                    }
                  }
                }
                """.formatted(subjectScope);
            sendJson(exchange, 412, conflictBody, "\"rev-9\"");
        });
        server.start();
        try {
            URI origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            DesktopClientConfig config = DesktopClientConfig.loopbackTestConfig(origin);
            DesktopApiClient apiClient = new DesktopApiClient(
                config, new DesktopJcsCanonicalizer(), () -> Optional.of("valid-bearer")
            );
            DesktopCommandRegistry registry = new DesktopCommandRegistry();
            DesktopPreferencesManager prefs = new DesktopPreferencesManager(
                origin, tempDir.resolve("prefs-412"), "mc-swing-default-en-gb", registry, () -> false
            );
            prefs.onAuthenticatedAccountLoaded(
                new VersionedResponse<>(
                    new UiPreferencesEnvelopeDto(UiPreferencesV2Dto.defaults(), "rev-1", subjectScope),
                    "\"rev-1\"",
                    200
                )
            );

            prefs.patchAccountPreferencesAsync(
                apiClient,
                new UiPreferencesEnvelopeDto.PatchChanges(AppearanceMode.LIGHT, new BigDecimal("150"), null),
                UUID.randomUUID(),
                null
            ).get(5, TimeUnit.SECONDS);

            DesktopPreferencesManager.ConflictDetails conflict = prefs.lastConflict().orElseThrow();
            assertEquals("rev-9", conflict.serverRevision());
            assertEquals("\"rev-9\"", conflict.serverEtag());
            assertEquals(List.of("appearance", "textScalePercent"), conflict.conflictingFields());
            assertEquals(AppearanceMode.DARK, conflict.currentAccountValue().appearance());
            assertEquals(0, new BigDecimal("125").compareTo(conflict.currentAccountValue().textScalePercent()));

            // Reload latest applies server 412 snapshot immediately without extra GET
            prefs.reloadLatestFromConflict();
            assertTrue(prefs.lastConflict().isEmpty());
            assertEquals("rev-9", prefs.accountRevision());
            assertEquals("\"rev-9\"", prefs.accountEtag());
            assertEquals(AppearanceMode.DARK, prefs.effectiveAppearanceChoice());
            assertEquals(0, new BigDecimal("125").compareTo(prefs.effectiveTextScalePercent()));
            apiClient.close();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void retryRound1_canonicalKeyboardOverrideSerializationAccountSyncAndClosedServerRegistryAlignment() throws Exception {
        Pattern serverSwingChordPattern = Pattern.compile(
            "^(?:ctrl shift|alt shift|ctrl alt shift|ctrl alt) (?:[A-Z]|F(?:[1-9]|1[0-2]))$"
        );
        Set<String> serverAdmittedProfiles = Set.of(
            "mc-en-gb-qualified-mod-v1",
            "mc-swing-default-en-gb"
        );
        Set<String> serverAdmittedContexts = Set.of(
            "company.initial", "company.pick", "company.create", "company.alter",
            "company.features", "company.configure", "f11.companyFeatures",
            "ledger.lookup", "ledger.create", "ledger.inlineCreate",
            "journal.approveConfirm", "journal.postConfirm", "editor.dirty",
            "context.dateDialog", "voucher.date", "report.filters", "report.output",
            "request.uncertain", "error.recoverable", "message.details",
            "keyboard.settings", "preferences.conflict", "commands.menu",
            "nav.goTo", "search.smartFind", "shell.calculator", "print.configure",
            "government.disableConfirm", "government.stepUp", "government.profileEditor"
        );
        Set<String> serverAdmittedCommands = Set.of(
            "company.open", "company.create", "company.alter", "company.select",
            "company.shut", "company.features", "company.configure",
            "ledger.select", "ledger.create", "ledger.save",
            "journal.create", "journal.saveDraft", "journal.approve", "journal.post",
            "editor.close", "editor.discard", "editor.stay",
            "context.date", "context.changeDate", "context.period", "context.changePeriod",
            "context.applyDate", "context.selectCompany",
            "report.open", "report.back", "report.refresh", "report.filters",
            "report.applyFilters", "report.clearFilters", "report.output",
            "report.print", "report.export", "report.toggleDetailed", "report.explodeRow",
            "report.addColumn", "report.autoColumn", "report.basisOfValues", "report.exceptions",
            "request.check", "request.retryOriginal", "request.details",
            "keyboard.open", "keyboard.apply", "keyboard.defaults",
            "preferences.open", "preferences.reloadLatest", "preferences.reapplyMine",
            "help.open", "help.contextual", "commands.menu", "session.logout",
            "screen.accept", "screen.configure", "app.quitOrBack", "shell.calculator",
            "nav.goTo", "nav.switchTo", "nav.escape", "search.smartFind", "smartFind.toggleScope",
            "menu.company", "menu.data", "menu.exchange", "menu.import", "menu.export", "menu.share", "menu.print",
            "print.current", "print.configure"
        );

        // 1. Canonical Swing chord formatter normalizes reversed/JDK chords and rejects unqualified chords
        assertEquals("ctrl shift S", DesktopPreferencesManager.formatCanonicalSwingChord(KeyStroke.getKeyStroke("shift ctrl S")));
        assertEquals("alt shift A", DesktopPreferencesManager.formatCanonicalSwingChord(KeyStroke.getKeyStroke("shift alt A")));
        assertEquals("ctrl alt F2", DesktopPreferencesManager.formatCanonicalSwingChord(KeyStroke.getKeyStroke("alt ctrl F2")));
        assertEquals("ctrl alt shift K", DesktopPreferencesManager.formatCanonicalSwingChord(KeyStroke.getKeyStroke("shift alt ctrl K")));
        assertTrue(serverSwingChordPattern.matcher("ctrl shift S").matches());
        assertTrue(serverSwingChordPattern.matcher("ctrl alt shift K").matches());
        assertThrows(IllegalArgumentException.class,
            () -> DesktopPreferencesManager.formatCanonicalSwingChord(KeyStroke.getKeyStroke("ctrl S")));
        assertThrows(IllegalArgumentException.class,
            () -> DesktopPreferencesManager.formatCanonicalSwingChord(KeyStroke.getKeyStroke("shift S")));

        // 2. Keyboard Settings UI emits server-admitted profileId, contextId (never "modal"), commandId, and chordId
        //    AND savePreferencesToAccountAsync() transmits the canonical keyboard payload (never null!)
        String subjectScope = "subject-scope-kbd-0001";
        AtomicReference<String> receivedPatchBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/me/ui-preferences", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            receivedPatchBody.set(body);
            String respJson = """
                {
                  "preferences": {
                    "schemaVersion": 2,
                    "appearance": "SYSTEM",
                    "textScalePercent": 100,
                    "keyboard": {
                      "version": 1,
                      "mode": "MODIFIER",
                      "locale": "en-GB",
                      "profileId": "mc-swing-default-en-gb",
                      "overrides": [
                        {"contextId": "editor.dirty", "commandId": "journal.saveDraft", "chordId": "ctrl shift S"}
                      ]
                    }
                  },
                  "revision": "2",
                  "subjectScope": "%s"
                }
                """.formatted(subjectScope);
            sendJson(exchange, 200, respJson, "\"ui:" + subjectScope + ":2\"");
        });
        server.start();
        try {
            MoneyCraftDesktopFrame frame = buildConnectedFrame(server);
            frame.preferencesManager().onAuthenticatedAccountLoaded(
                new VersionedResponse<>(
                    new UiPreferencesEnvelopeDto(UiPreferencesV2Dto.defaults(), "1", subjectScope),
                    "\"ui:" + subjectScope + ":1\"",
                    200
                )
            );

            // Unqualified chord rejected inline in Keyboard Settings modal
            frame.openKeyboardSettingsModal();
            frame.keyboardModeComboBox().setSelectedItem(ShortcutMode.MODIFIER);
            frame.keyboardOverrideCommandBox().setSelectedItem("editor.dirty::journal.saveDraft");
            frame.keyboardOverrideChordField().setText("ctrl S");
            KeyEvent ctrlABad = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 110L, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_A, 'a');
            assertTrue(frame.dispatchPhysicalKeyEvent(ctrlABad, frame.rootPane(), false));
            assertEquals("keyboard.settings", frame.commandRegistry().activeModalContextId().orElseThrow());
            assertTrue(frame.keyboardSettingsErrorLabel().getText().contains("ctrl shift"));

            // Valid chord normalized from "shift ctrl S" -> "ctrl shift S"
            frame.keyboardOverrideChordField().setText("shift ctrl S");
            KeyEvent ctrlAGood = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, 111L, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_A, 'a');
            assertTrue(frame.dispatchPhysicalKeyEvent(ctrlAGood, frame.rootPane(), false));
            assertTrue(frame.commandRegistry().activeModalContextId().isEmpty());

            UiPreferencesV2Dto.KeyboardWireValue emitted = frame.preferencesManager().effectiveKeyboardWireValue();
            assertTrue(serverAdmittedProfiles.contains(emitted.profileId()));
            assertEquals(1, emitted.overrides().size());
            UiPreferencesV2Dto.KeyboardOverrideEntry override = emitted.overrides().get(0);
            assertEquals("editor.dirty", override.contextId());
            assertEquals("journal.saveDraft", override.commandId());
            assertEquals("ctrl shift S", override.chordId());
            assertTrue(serverAdmittedContexts.contains(override.contextId()));
            assertTrue(serverAdmittedCommands.contains(override.commandId()));
            assertTrue(serverSwingChordPattern.matcher(override.chordId()).matches());

            // Account sync PATCH includes canonical keyboard payload (not null) with zero JDK KeyStroke syntax
            frame.savePreferencesToAccountAsync();
            waitForEdt();
            String sentJson = receivedPatchBody.get();
            assertNotNull(sentJson, "PATCH /api/v1/me/ui-preferences must be sent");
            assertTrue(sentJson.contains("\"keyboard\":{"), "Account sync must include keyboard object");
            assertTrue(sentJson.contains("\"profileId\":\"mc-swing-default-en-gb\""));
            assertTrue(sentJson.contains("\"contextId\":\"editor.dirty\""));
            assertTrue(sentJson.contains("\"commandId\":\"journal.saveDraft\""));
            assertTrue(sentJson.contains("\"chordId\":\"ctrl shift S\""));
            assertFalse(sentJson.contains("pressed"), "Must never emit JDK KeyStroke.toString() 'pressed' syntax");
            assertFalse(sentJson.contains("\"contextId\":\"modal\""), "Must never emit non-admitted 'modal' contextId");

            // 3. Verify EVERY Swing modal opened in Wave 1 uses strictly admitted server contextId & commandIds!
            List<Runnable> modalOpeners = List.of(
                frame::openF11CompanyFeaturesModal,
                frame::openF12ConfigureModal,
                () -> frame.openGoToLauncherModal(false),
                () -> frame.openGoToLauncherModal(true),
                frame::openSmartFindModal,
                frame::openCommandsMenuModal,
                frame::openPrintConfigurationModal,
                frame::openKeyboardSettingsModal,
                () -> frame.openPreferencesConflictModal(new DesktopPreferencesManager.ConflictDetails(
                    UiPreferencesV2Dto.defaults(), UiPreferencesV2Dto.defaults(), "Conflict",
                    "2", "\"ui:scope:2\"", List.of("appearance")
                )),
                () -> frame.openContextDateDialogModal(LocalDate.of(2026, 4, 15)),
                () -> frame.openReportFiltersModal(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31), null),
                () -> frame.openEditorDirtyModal(MoneyCraftDesktopFrame.VIEW_GATEWAY),
                () -> frame.openRequestUncertainModal(false, () -> { }, () -> { }),
                () -> frame.openReportOutputModal(() -> { }, () -> { }),
                () -> frame.openApproveConfirmationModal(() -> { }),
                () -> frame.openPostConfirmationModal(() -> { }),
                () -> frame.openCompanyInitialModal(() -> { }),
                () -> frame.openCompanyPickModal(() -> { }),
                () -> frame.openLedgerLookupModal(s -> { }, () -> { }),
                () -> frame.openInlineLedgerCreateModal("Test Ledger", s -> { }),
                () -> frame.openErrorRecoverableModal("Error", false, null),
                () -> frame.openMessageDetailsModal("Details")
            );
            for (Runnable opener : modalOpeners) {
                opener.run();
                String activeCtx = frame.commandRegistry().activeModalContextId().orElseThrow();
                assertTrue(
                    serverAdmittedContexts.contains(activeCtx),
                    "Swing modal contextId '" + activeCtx + "' is not admitted by server UiPreferencesService"
                );
                for (ModalActionSpec spec : frame.commandRegistry().activeModalActions()) {
                    assertEquals(activeCtx, spec.contextId());
                    assertTrue(
                        serverAdmittedCommands.contains(spec.commandId()),
                        "Swing modal commandId '" + spec.commandId() + "' in context '" + activeCtx
                            + "' is not admitted by server UiPreferencesService"
                    );
                }
                frame.closeModal(activeCtx);
            }
        } finally {
            server.stop(0);
        }
    }

    private MoneyCraftDesktopFrame buildOfflineFrame(boolean macOs) {
        return buildOfflineFrameWithOs(macOs ? "Mac OS X" : "Windows 11", () -> { });
    }

    private MoneyCraftDesktopFrame buildOfflineFrameWithOs(String osName, Runnable onReopen) {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        DesktopCommandRegistry registry = new DesktopCommandRegistry();
        DesktopPreferencesManager prefs = new DesktopPreferencesManager(
            URI.create("https://localhost:8443"),
            tempDir.resolve("prefs-" + UUID.randomUUID()),
            "mc-swing-default-en-gb",
            registry,
            () -> false
        );
        NativeDesktopPlatformAdapter adapter = new NativeDesktopPlatformAdapter(
            osName,
            () -> { },
            () -> { },
            onReopen,
            () -> true
        );
        return new MoneyCraftDesktopFrame(
            new BrandSwingTheme(),
            registry,
            new PrintAttemptLedger(tempDir.resolve("ledger-" + UUID.randomUUID() + ".enc"), key),
            new ScaleAndBarcodeCaptureManager(registry),
            prefs,
            new ContextualHelpCatalog(),
            new ContextEpochGuard(),
            adapter
        );
    }

    private MoneyCraftDesktopFrame buildConnectedFrame(HttpServer server) {
        URI origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        DesktopClientConfig config = DesktopClientConfig.loopbackTestConfig(origin);
        DesktopCommandRegistry registry = new DesktopCommandRegistry();
        DesktopPreferencesManager prefs = new DesktopPreferencesManager(
            origin,
            tempDir.resolve("prefs-" + UUID.randomUUID()),
            "mc-swing-default-en-gb",
            registry,
            () -> false
        );
        ContextEpochGuard epochGuard = new ContextEpochGuard();
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        MoneyCraftDesktopFrame frame = new MoneyCraftDesktopFrame(
            new BrandSwingTheme(),
            registry,
            new PrintAttemptLedger(tempDir.resolve("ledger-" + UUID.randomUUID() + ".enc"), key),
            new ScaleAndBarcodeCaptureManager(registry),
            prefs,
            new ContextualHelpCatalog(),
            epochGuard,
            null
        );
        InMemoryAccessTokenHolder memHolder = new InMemoryAccessTokenHolder();
        PlatformSecretStoreCredentialVault vault = new PlatformSecretStoreCredentialVault(
            origin, HostNativeIssuerFactory.SWING_PUBLIC_CLIENT_ID, "test-profile",
            memHolder, new TestMemorySecretBackend(), true
        );
        vault.store(new StoredNativeCredentials(
            origin.toString(), "test-user", HostNativeIssuerFactory.DEFAULT_NATIVE_AUDIENCE,
            "test-access-token", "test-refresh-token", Instant.now().plusSeconds(600), List.of("openid", "profile")
        ));
        AdmittedNativeIssuerProfile profile = HostNativeIssuerFactory.forHostOrigin(origin, true);
        NativePkceAuthClient authClient = new NativePkceAuthClient(vault, uri -> { });
        DesktopApiClient apiClient = new DesktopApiClient(
            config,
            new DesktopJcsCanonicalizer(),
            () -> authClient.currentAccessTokenOrRefresh(profile)
        );
        DesktopSessionCoordinator coordinator = new DesktopSessionCoordinator(
            apiClient, authClient, profile, epochGuard, prefs, registry
        );
        frame.attachSessionCoordinator(coordinator);
        return frame;
    }

    private static String companyJson(
        UUID id,
        String code,
        String legalName,
        String addressLines,
        String stateCode,
        String stateName,
        String pinCode,
        String gstin,
        long versionNo,
        boolean tcsEnabled,
        boolean payrollEnabled,
        String eWayThreshold
    ) {
        return """
            {
              "id": "%s",
              "code": "%s",
              "legalName": "%s",
              "mailingName": "%s",
              "addressLines": "%s",
              "countryCode": "IN",
              "stateCode": "%s",
              "stateName": "%s",
              "pinCode": "%s",
              "telephone": "+91-44-28001234",
              "email": "info@company.in",
              "website": "https://company.in",
              "panMasked": "AABCF9999K",
              "cin": "U72900TN2024PTC001234",
              "financialYearFrom": "2026-04-01",
              "booksBeginningFrom": "2026-04-01",
              "baseCurrencyCode": "INR",
              "currencySymbol": "\u20B9",
              "currencyScale": 2,
              "tcsEnabled": %s,
              "payrollEnabled": %s,
              "versionNo": %d,
              "features": {
                "maintainAccounts": true,
                "billWiseEnabled": true,
                "costCentresEnabled": true,
                "maintainInventory": true,
                "inventoryIntegrated": true,
                "multiplePriceLevelsEnabled": false,
                "batchesEnabled": true,
                "expiryDateForBatchesEnabled": true,
                "gstEnabled": true,
                "multiGstinEnabled": false,
                "gstRegistrationType": "REGULAR",
                "gstin": "%s",
                "gstr1Periodicity": "MONTHLY",
                "eWayBillThresholdLimit": %s,
                "tdsEnabled": true,
                "tcsEnabled": %s,
                "payrollEnabled": %s,
                "mcaEditLogEnforced": true
              }
            }
            """.formatted(
            id, code, legalName, legalName, addressLines, stateCode, stateName, pinCode,
            tcsEnabled, payrollEnabled, versionNo, gstin, eWayThreshold, tcsEnabled, payrollEnabled
        );
    }

    private static void sendJson(
        com.sun.net.httpserver.HttpExchange exchange,
        int status,
        String body,
        String etag
    ) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        if (etag != null) {
            exchange.getResponseHeaders().set("ETag", etag);
        }
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static void waitForEdt() throws Exception {
        Thread.sleep(150);
        SwingUtilities.invokeAndWait(() -> { });
        Thread.sleep(100);
        SwingUtilities.invokeAndWait(() -> { });
    }

    private static void awaitCondition(BooleanSupplier condition, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + Math.max(timeoutMs, 8000L);
        while (System.currentTimeMillis() < deadline) {
            boolean[] ok = new boolean[1];
            SwingUtilities.invokeAndWait(() -> ok[0] = condition.getAsBoolean());
            if (ok[0]) {
                return;
            }
            Thread.sleep(25);
        }
        boolean[] finalOk = new boolean[1];
        SwingUtilities.invokeAndWait(() -> finalOk[0] = condition.getAsBoolean());
        assertTrue(finalOk[0], "Condition not satisfied within " + timeoutMs + " ms");
    }

    private static final class TestMemorySecretBackend implements PlatformSecretStoreCredentialVault.OsSecretBackend {
        private final Map<String, String> store = new ConcurrentHashMap<>();

        @Override
        public PlatformSecretStoreCredentialVault.PlatformKind platformKind() {
            return PlatformSecretStoreCredentialVault.PlatformKind.MACOS_KEYCHAIN;
        }

        @Override
        public boolean isUnlockedAndAvailable() {
            return true;
        }

        @Override
        public void putSecret(String scopedKey, String secretPayload) {
            store.put(scopedKey, secretPayload);
        }

        @Override
        public Optional<String> getSecret(String scopedKey) {
            return Optional.ofNullable(store.get(scopedKey));
        }

        @Override
        public void deleteSecret(String scopedKey) {
            store.remove(scopedKey);
        }
    }
}
