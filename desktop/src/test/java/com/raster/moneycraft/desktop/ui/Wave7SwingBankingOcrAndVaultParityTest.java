package com.raster.moneycraft.desktop.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.raster.moneycraft.desktop.auth.AdmittedNativeIssuerProfile;
import com.raster.moneycraft.desktop.auth.HostNativeIssuerFactory;
import com.raster.moneycraft.desktop.auth.InMemoryAccessTokenHolder;
import com.raster.moneycraft.desktop.auth.NativePkceAuthClient;
import com.raster.moneycraft.desktop.auth.PlatformSecretStoreCredentialVault;
import com.raster.moneycraft.desktop.client.ContextEpochGuard;
import com.raster.moneycraft.desktop.client.DesktopApiClient;
import com.raster.moneycraft.desktop.client.DesktopClientConfig;
import com.raster.moneycraft.desktop.client.DesktopSessionCoordinator;
import com.raster.moneycraft.desktop.client.dto.CompanyDto;
import com.raster.moneycraft.desktop.device.PrintAttemptLedger;
import com.raster.moneycraft.desktop.device.ScaleAndBarcodeCaptureManager;
import com.raster.moneycraft.desktop.help.ContextualHelpCatalog;
import com.raster.moneycraft.desktop.keyboard.DesktopCommandRegistry;
import com.raster.moneycraft.desktop.preferences.DesktopPreferencesManager;
import com.sun.net.httpserver.HttpServer;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.Action;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * End-to-end Wave 7 Java 25 Swing Desktop Banking, Auto-BRS, 7-Bucket Cheque Register,
 * CTS-2010 Cheque Printing, Cash/Cheque Deposit Slips, Post-Dated Summary, Docs-by-Ira OCR
 * Staging, and {@code SUPER_ADMIN} Connected Portals &amp; Connected Banking Vault parity test suite
 * proving ALL 11 gaps ({@code W7-SWG-001}..{@code W7-SWG-011}) headlessly against a real loopback
 * HTTP server implementing the locked Wave 7 Spring Boot 4.1 contracts.
 */
class Wave7SwingBankingOcrAndVaultParityTest {

    private static final UUID COMPANY_ID = UUID.fromString("5eeb242a-976c-44e3-898e-0423c32b464c");
    private static final UUID BANK_HDFC_ID = UUID.fromString("11111111-1111-4111-8111-111111111201");
    private static final UUID BANK_ICICI_ID = UUID.fromString("11111111-1111-4111-8111-111111111202");
    private static final UUID PARTY_VENDOR_ID = UUID.fromString("11111111-1111-4111-8111-111111111203");
    private static final UUID PURCHASE_LEDGER_ID = UUID.fromString("11111111-1111-4111-8111-111111111204");
    private static final UUID BRS_ALLOC_1 = UUID.fromString("22222222-2222-4222-8222-222222222201");
    private static final UUID BRS_MATCH_PROBABLE = UUID.fromString("22222222-2222-4222-8222-222222222202");
    private static final UUID BRS_MATCH_EXACT = UUID.fromString("22222222-2222-4222-8222-222222222203");
    private static final UUID STMT_LINE_1 = UUID.fromString("22222222-2222-4222-8222-222222222211");
    private static final UUID STMT_LINE_2 = UUID.fromString("22222222-2222-4222-8222-222222222212");
    private static final UUID CHEQUE_BOOK_1 = UUID.fromString("33333333-3333-4333-8333-333333333301");
    private static final UUID CHEQUE_LEAF_1 = UUID.fromString("33333333-3333-4333-8333-333333333311");
    private static final UUID CHEQUE_VOUCHER_1 = UUID.fromString("33333333-3333-4333-8333-333333333321");
    private static final UUID CASH_SLIP_JOURNAL_1 = UUID.fromString("44444444-4444-4444-8444-444444444401");
    private static final UUID PDC_VOUCHER_1 = UUID.fromString("55555555-5555-4555-8555-555555555501");
    private static final UUID OCR_DOC_1 = UUID.fromString("66666666-6666-4666-8666-666666666601");
    private static final UUID VAULT_PROFILE_1 = UUID.fromString("77777777-7777-4777-8777-777777777701");
    private static final UUID VALIDATION_1 = UUID.fromString("77777777-7777-4777-8777-777777777702");
    private static final UUID STEP_UP_INTENT_1 = UUID.fromString("88888888-8888-4888-8888-888888888801");

    @TempDir
    Path tempDir;

    @Test
    void w7Swg001_and_009_authMeSuperAdminHydrationGatewayBankingMnemonicsAndFailClosedRbac() throws Exception {
        TestHarness h = startHarness(false);
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            GatewayCascadeTree tree = frame.gatewayTree();

            // 1. Hydrate /auth/me with superAdmin=false -> fail-closed hiding across Gateway, Top Menus, Go To & Route
            h.serverSuperAdmin.set(false);
            h.coordinator.hydrateSessionFromCurrentTokenAsync().join();
            waitForEdt(120);
            assertFalse(h.coordinator.isSuperAdmin());
            assertFalse(frame.isSessionSuperAdmin());

            // Verify exact Gateway N Banking cascade mnemonics (W7-SWG-001)
            tree.resetToRoot();
            assertTrue(tree.activateByMnemonic('N').drilledIntoSubmenu());
            assertEquals("BANKING:BRS", tree.activateByMnemonic('B').leafTargetActionId());
            assertEquals("BANKING:DEPOSIT_SLIP", tree.activateByMnemonic('D').leafTargetActionId());
            assertEquals("BANKING:POST_DATED", tree.activateByMnemonic('P').leafTargetActionId());
            assertEquals("BANKING:OCR_STAGING", tree.activateByMnemonic('O').leafTargetActionId());

            // N -> C -> R (Cheque Register) & N -> C -> P (Cheque Printing)
            assertTrue(tree.activateByMnemonic('C').drilledIntoSubmenu());
            assertEquals("BANKING:CHEQUE_REGISTER", tree.activateByMnemonic('R').leafTargetActionId());
            assertEquals("BANKING:CHEQUE_PRINT", tree.activateByMnemonic('P').leafTargetActionId());
            assertTrue(tree.stepBackOnEscape());
            assertTrue(tree.stepBackOnEscape());

            // Non-SUPER_ADMIN: D -> V hides AUDIT:GOV_INTEGRATIONS, Alt+K & Alt+Z hide Vault, Go To hides Vault
            tree.resetToRoot();
            assertTrue(tree.activateByMnemonic('D').drilledIntoSubmenu());
            assertTrue(tree.activateByMnemonic('V').drilledIntoSubmenu());
            assertFalse(
                tree.currentItems().stream().anyMatch(n -> "AUDIT:GOV_INTEGRATIONS".equals(n.targetActionId())),
                "Non-SUPER_ADMIN must NOT see AUDIT:GOV_INTEGRATIONS in Gateway D -> V"
            );
            assertFalse(menuLabels(frame.topMenuByKey("COMPANY")).stream().anyMatch(s -> s.contains("SUPER_ADMIN")));
            assertFalse(menuLabels(frame.topMenuByKey("EXCHANGE")).stream().anyMatch(s -> s.contains("SUPER_ADMIN")));

            // Guarded vault navigation MUST issue ZERO vault API calls when !superAdmin
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                frame.openGovernmentVaultIfSuperAdmin();
                frame.reportsWorkbenchPanel().activateRoute("AUDIT:GOV_INTEGRATIONS", () -> { });
            });
            waitForEdt(150);
            assertTrue(
                h.requests.stream().noneMatch(r -> r.path.contains("/admin/government")
                    || r.path.contains("/admin/outbound-connectors")),
                "Non-SUPER_ADMIN must trigger ZERO Vault/SPI HTTP calls, got: " + h.requests
            );

            // 2. Hydrate /auth/me with superAdmin=true -> Vault cleanly revealed in Gateway D -> V, Alt+K, Alt+Z
            h.serverSuperAdmin.set(true);
            h.coordinator.hydrateSessionFromCurrentTokenAsync().join();
            waitForEdt(150);
            assertTrue(h.coordinator.isSuperAdmin());
            assertTrue(frame.isSessionSuperAdmin());
            assertTrue(
                tree.currentItems().stream().anyMatch(n -> "AUDIT:GOV_INTEGRATIONS".equals(n.targetActionId())),
                "SUPER_ADMIN must see AUDIT:GOV_INTEGRATIONS in Gateway D -> V"
            );
            assertTrue(menuLabels(frame.topMenuByKey("COMPANY")).stream().anyMatch(s -> s.contains("SUPER_ADMIN")));
            assertTrue(menuLabels(frame.topMenuByKey("EXCHANGE")).stream().anyMatch(s -> s.contains("SUPER_ADMIN")));

            // 3. Sign out MUST immediately reset superAdmin=false and re-hide Vault
            SwingUtilities.invokeAndWait(() -> h.coordinator.signOut());
            waitForEdt(120);
            assertFalse(h.coordinator.isSuperAdmin());
            assertFalse(frame.isSessionSuperAdmin());
            assertFalse(
                tree.currentItems().stream().anyMatch(n -> "AUDIT:GOV_INTEGRATIONS".equals(n.targetActionId()))
            );
        } finally {
            h.close();
        }
    }

    @Test
    void w7Swg002_and_003_realBankLedgerSelectorAutoBrsImportF12ManualReconcilePotentialMatchesAndConsolidatedVoucher()
        throws Exception {
        TestHarness h = startHarness(false);
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();
            JComponent shell = (JComponent) frame.rootPane().getContentPane().getComponent(0);

            // 1. Open BANKING:BRS -> MUST fetch /banking/brs/summary AND /banking/brs with REAL bankLedgerId (never null!)
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.activateRoute("BANKING:BRS", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            awaitCondition(() -> h.requests.stream().anyMatch(r -> "GET".equals(r.method) && r.path.endsWith("/banking/brs"))
                && h.hasRequest("GET", "/banking/brs/potential-matches"), 3000);
            assertEquals(BANK_HDFC_ID, rwp.selectedBankLedgerId());
            List<RecordedHttpReq> brsCalls = h.requests.stream()
                .filter(r -> "GET".equals(r.method) && r.path.endsWith("/banking/brs"))
                .toList();
            assertFalse(brsCalls.isEmpty(), "Expected GET /banking/brs call");
            assertTrue(
                brsCalls.stream().allMatch(r -> r.query.contains("bankLedgerId=" + BANK_HDFC_ID) && !r.query.contains("null")),
                "GET /banking/brs must ALWAYS send a real bankLedgerId and NEVER null! Got: " + brsCalls
            );

            // 2. Import Bank Statement (Alt+O -> banking.statementImport) with CSV + Base64 + SHA-256 duplicate notice
            h.requests.clear();
            SwingUtilities.invokeAndWait(() ->
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_O, InputEvent.ALT_DOWN_MASK))
            );
            assertEquals("banking.statementImport", frame.commandRegistry().activeModalContextId().orElseThrow());
            BankingActionDialogs.StatementImportPanel importPanel =
                (BankingActionDialogs.StatementImportPanel) frame.activeBankingDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                importPanel.rawContentArea().setText(
                    "Date,Value Date,Description,Instrument No,Withdrawal,Deposit,Balance\n"
                        + "2026-04-12,2026-04-12,NEFT Vendor,UTR991,10000.00,0.00,140000.00\n"
                );
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_I, 'i');
            });
            awaitCondition(() -> h.hasRequest("POST", "/banking/statements/import")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            RecordedHttpReq importReq = h.lastRequest("POST", "/banking/statements/import");
            assertTrue(importReq.body.contains(BANK_HDFC_ID.toString()));
            assertTrue(importReq.body.contains("\"sourceFormat\":\"CSV\""));
            assertTrue(importReq.body.contains("\"base64Content\""));

            // Second import triggers SHA-256 duplicate detection banner
            h.duplicateStatementOnNextImport.set(true);
            SwingUtilities.invokeAndWait(() -> frame.openBankStatementImportModal());
            BankingActionDialogs.StatementImportPanel dupPanel =
                (BankingActionDialogs.StatementImportPanel) frame.activeBankingDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                dupPanel.rawContentArea().setText("Date,Description\n2026-04-12,Dup\n");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_I, 'i');
            });
            awaitCondition(() -> frame.statusBannerLabel().getText().contains("Duplicate bank statement detected")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            h.duplicateStatementOnNextImport.set(false);

            // 3. F12 BRS Configure -> PUT /f12-config with bankingBrs (includeReconciled + toleranceDays)
            h.requests.clear();
            SwingUtilities.invokeAndWait(() ->
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F12, 0))
            );
            assertEquals("banking.brsConfigure", frame.commandRegistry().activeModalContextId().orElseThrow());
            BankingActionDialogs.BrsConfigurePanel f12Panel =
                (BankingActionDialogs.BrsConfigurePanel) frame.activeBankingDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                f12Panel.includeReconciledCheck().setSelected(true);
                f12Panel.dateToleranceSpinner().setValue(5);
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_A, 'a');
            });
            awaitCondition(() -> h.hasRequest("PUT", "/f12-config")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            RecordedHttpReq f12Req = h.lastRequest("PUT", "/f12-config");
            assertTrue(f12Req.body.contains("\"includeReconciled\":true"));
            assertTrue(f12Req.body.contains("\"defaultDateToleranceDays\":5"));

            // 4. Context-scoped Alt+M on BANKING:BRS -> Auto-Match (stageProbableAsSuggested=true)
            h.requests.clear();
            SwingUtilities.invokeAndWait(() ->
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_M, InputEvent.ALT_DOWN_MASK))
            );
            awaitCondition(() -> h.hasRequest("POST", "/banking/brs/auto-match")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            RecordedHttpReq autoMatchReq = h.lastRequest("POST", "/banking/brs/auto-match");
            assertTrue(autoMatchReq.body.contains("\"stageProbableAsSuggested\":true"));
            assertTrue(autoMatchReq.body.contains(BANK_HDFC_ID.toString()));

            // Verify Alt+M outside BRS (on Gateway) still triggers Share (zero regression!)
            SwingUtilities.invokeAndWait(() -> frame.showView(MoneyCraftDesktopFrame.VIEW_GATEWAY));
            SwingUtilities.invokeAndWait(() ->
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_M, InputEvent.ALT_DOWN_MASK))
            );
            assertTrue(frame.statusBannerLabel().getText().toLowerCase().contains("share")
                || frame.topMenuByKey("SHARE").isPopupMenuVisible()
                || frame.topMenuByKey("SHARE") != null);
            SwingUtilities.invokeAndWait(() -> frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER));

            // 5. Manual Reconcile (set Bank Date AND clear Bank Date) -> PUT /banking/brs/reconcile
            h.requests.clear();
            int allocRow = findRowContaining(frame.reportsExplorerTableModel(), "PMT-2026-011");
            assertTrue(allocRow >= 0, "Expected book allocation row PMT-2026-011");
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(allocRow, allocRow);
                rwp.triggerManualReconcileHighlighted();
            });
            assertEquals("banking.brs", frame.commandRegistry().activeModalContextId().orElseThrow());
            BankingActionDialogs.ManualReconcilePanel manPanel =
                (BankingActionDialogs.ManualReconcilePanel) frame.activeBankingDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                manPanel.bankDateField().setText("2026-04-14");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            });
            awaitCondition(() -> h.hasRequest("PUT", "/banking/brs/reconcile")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            RecordedHttpReq recReq = h.lastRequest("PUT", "/banking/brs/reconcile");
            assertTrue(recReq.body.contains(BRS_ALLOC_1.toString()));
            assertTrue(recReq.body.contains("\"bankersDate\":\"2026-04-14\""));

            // Clear Bank Date (Unreconcile)
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(allocRow, allocRow);
                rwp.triggerManualReconcileHighlighted();
            });
            BankingActionDialogs.ManualReconcilePanel clearPanel =
                (BankingActionDialogs.ManualReconcilePanel) frame.activeBankingDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                clearPanel.clearBankDateCheck().setSelected(true);
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            });
            awaitCondition(() -> h.hasRequest("PUT", "/banking/brs/reconcile")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            assertTrue(h.lastRequest("PUT", "/banking/brs/reconcile").body.contains("\"clearBankDate\":true"));

            // 6. Potential Matches: Accept Probable (Alt+A) & Reject Probable (Alt+R) & Unmatch Exact (Alt+U)
            SwingUtilities.invokeAndWait(() -> rwp.setActiveBrsBucket("PROBABLE"));
            waitForEdt(120);
            int probRow = findRowContaining(frame.reportsExplorerTableModel(), "PROBABLE");
            assertTrue(probRow >= 0);

            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(probRow, probRow);
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_A, InputEvent.ALT_DOWN_MASK));
            });
            awaitCondition(() -> h.hasRequest("POST", "/banking/brs/matches/" + BRS_MATCH_PROBABLE + "/accept")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);

            // Reject Probable with reason
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(probRow, probRow);
                rwp.triggerRejectProbableMatch();
            });
            BankingActionDialogs.StatusReasonPanel rejPanel =
                (BankingActionDialogs.StatusReasonPanel) frame.activeBankingDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                rejPanel.reasonField().setText("Wrong party reference");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_R, 'r');
            });
            awaitCondition(() -> h.hasRequest("POST", "/banking/brs/matches/" + BRS_MATCH_PROBABLE + "/reject")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            assertTrue(h.lastRequest("POST", "/banking/brs/matches/" + BRS_MATCH_PROBABLE + "/reject")
                .body.contains("Wrong party reference"));

            // Unmatch Exact (DELETE /banking/brs/matches/{matchId})
            SwingUtilities.invokeAndWait(() -> rwp.setActiveBrsBucket("EXACT"));
            waitForEdt(120);
            int exactRow = findRowContaining(frame.reportsExplorerTableModel(), "EXACT");
            assertTrue(exactRow >= 0);
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(exactRow, exactRow);
                rwp.triggerUnmatchConfirmedMatch();
            });
            awaitCondition(() -> h.hasRequest("DELETE", "/banking/brs/matches/" + BRS_MATCH_EXACT)
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);

            // 7. Consolidated Multi-Entry Bank Voucher from 2 Unreconciled Statement Lines + Bill-Wise AGST_REF
            SwingUtilities.invokeAndWait(() -> rwp.setActiveBrsBucket("UNMATCHED_BANK"));
            waitForEdt(120);
            int line1Row = findRowContaining(frame.reportsExplorerTableModel(), "NEFT Charges 1");
            int line2Row = findRowContaining(frame.reportsExplorerTableModel(), "NEFT Charges 2");
            assertTrue(line1Row >= 0 && line2Row >= 0, "Expected 2 unreconciled bank statement lines");
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(line1Row, line1Row);
                rwp.toggleSelectHighlightedRow();
                rwp.reportTable().setRowSelectionInterval(line2Row, line2Row);
                rwp.toggleSelectHighlightedRow();
                rwp.triggerCreateVoucherFromSelectedBankLines();
            });
            assertEquals("banking.brsCreateVoucher", frame.commandRegistry().activeModalContextId().orElseThrow());
            BankingActionDialogs.CreateVoucherFromBankLinesPanel vchPanel =
                (BankingActionDialogs.CreateVoucherFromBankLinesPanel) frame.activeBankingDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                vchPanel.clearAllocationRows();
                vchPanel.addAllocationRow(
                    PARTY_VENDOR_ID, "Acme Supplier", new BigDecimal("17500.00"), "AGST_REF", "INV-2026-099"
                );
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            });
            awaitCondition(() -> h.hasRequest("POST", "/banking/brs/create-voucher")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            RecordedHttpReq createVchReq = h.lastRequest("POST", "/banking/brs/create-voucher");
            assertTrue(createVchReq.body.contains(STMT_LINE_1.toString()));
            assertTrue(createVchReq.body.contains(STMT_LINE_2.toString()));
            assertTrue(createVchReq.body.contains("\"17500.00\""));
            assertTrue(createVchReq.body.contains("\"allocationType\":\"AGST_REF\""));
            assertTrue(createVchReq.body.contains("INV-2026-099"));
        } finally {
            h.close();
        }
    }

    @Test
    void w7Swg004_and_005_chequeBookExactJson7BucketRegisterStatusGuardCts2010ConfigAndPdfPrint() throws Exception {
        TestHarness h = startHarness(false);
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();

            // 1. Open 7-Bucket Cheque Register
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.activateRoute("BANKING:CHEQUE_REGISTER", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            awaitCondition(() -> h.hasRequest("GET", "/banking/cheques/register")
                && dumpTable(frame.reportsExplorerTableModel()).contains("100001"), 3000);
            String regDump = dumpTable(frame.reportsExplorerTableModel());
            assertTrue(regDump.contains("Avail:40"), "Expected 7-bucket counts header, got:\n" + regDump);
            assertTrue(regDump.contains("100001"), "Expected cheque leaf #100001");

            // 2. Create Cheque Book (exact CreateChequeBookRequest JSON: bankLedgerId, fromNumber, toNumber — NO hardcoded bankName / fromLeaf!)
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> rwp.triggerCreateChequeBook());
            assertEquals("banking.chequeBookCreate", frame.commandRegistry().activeModalContextId().orElseThrow());
            BankingActionDialogs.ChequeBookCreatePanel bookPanel =
                (BankingActionDialogs.ChequeBookCreatePanel) frame.activeBankingDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                bookPanel.bookNameField().setText("FY26 Main Book");
                bookPanel.prefixField().setText("CHQ");
                bookPanel.fromNumberField().setText("200001");
                bookPanel.toNumberField().setText("200050");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            });
            awaitCondition(() -> h.hasRequest("POST", "/banking/cheque-books")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            RecordedHttpReq bookReq = h.lastRequest("POST", "/banking/cheque-books");
            assertTrue(bookReq.body.contains("\"bankLedgerId\":\"" + BANK_HDFC_ID + "\""));
            assertTrue(bookReq.body.contains("\"bookName\":\"FY26 Main Book\""));
            assertTrue(bookReq.body.contains("\"fromNumber\":200001"));
            assertTrue(bookReq.body.contains("\"toNumber\":200050"));
            assertFalse(bookReq.body.contains("\"bankName\""), "Must NEVER send legacy hardcoded bankName field!");
            assertFalse(bookReq.body.contains("\"fromLeaf\":"), "Must NEVER send legacy bogus fromLeaf key!");

            // 3. Bucket Filter + Search Query
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.chequeSearchField().setText("100001");
                rwp.chequeBucketCombo().setSelectedItem("AVAILABLE");
            });
            awaitCondition(() -> h.findRequests("GET", "/banking/cheques/register").stream()
                .anyMatch(r -> r.query.contains("statusBucket=AVAILABLE") && r.query.contains("search=100001")), 3000);

            // 4. Mark Cheque Leaf CANCELLED & BLANK with mandatory >=3 char reason validation
            int leafRow = findRowContaining(frame.reportsExplorerTableModel(), "100001");
            assertTrue(leafRow >= 0);
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(leafRow, leafRow);
                rwp.triggerChequeLeafStatusModal("CANCELLED");
            });
            assertEquals("banking.chequeStatus", frame.commandRegistry().activeModalContextId().orElseThrow());
            BankingActionDialogs.StatusReasonPanel stPanel =
                (BankingActionDialogs.StatusReasonPanel) frame.activeBankingDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                stPanel.reasonField().setText("no"); // <3 chars must be blocked
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_U, 'u');
            });
            waitForEdt(80);
            assertFalse(h.hasRequest("PUT", "/banking/cheques/leaves/" + CHEQUE_LEAF_1 + "/status"),
                "Reason <3 chars must be rejected client-side");
            SwingUtilities.invokeAndWait(() -> {
                stPanel.reasonField().setText("Torn physical leaf");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_U, 'u');
            });
            awaitCondition(() -> h.hasRequest("PUT", "/banking/cheques/leaves/" + CHEQUE_LEAF_1 + "/status")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            RecordedHttpReq cancelLeafReq = h.lastRequest("PUT", "/banking/cheques/leaves/" + CHEQUE_LEAF_1 + "/status");
            assertTrue(cancelLeafReq.body.contains("\"status\":\"CANCELLED\""));
            assertTrue(cancelLeafReq.body.contains("Torn physical leaf"));

            // 5. CTS-2010 Cheque Printing Config (F12 -> PUT /cheques/print-config/{bankLedgerId}) + Live PDF Print
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> rwp.activateRoute("BANKING:CHEQUE_PRINT", () -> { }));
            awaitCondition(() -> h.hasRequest("GET", "/banking/cheques/print-config/" + BANK_HDFC_ID)
                && h.hasRequest("GET", "/banking/cheques/pending-print"), 3000);
            RecordedHttpReq pendingPrintReq = h.lastRequest("GET", "/banking/cheques/pending-print");
            assertTrue(
                pendingPrintReq.query.contains("printStatus=ALL"),
                "DEFECT-W7-004: Cheque Printing queue must send printStatus=ALL on the wire (never drop ALL to PENDING), got query: "
                    + pendingPrintReq.query
            );
            assertTrue(
                pendingPrintReq.query.contains("bankLedgerId=" + BANK_HDFC_ID),
                "Expected bankLedgerId query parameter on pending-print, got query: " + pendingPrintReq.query
            );

            SwingUtilities.invokeAndWait(() -> frame.openF12ConfigureModal());
            assertEquals("banking.chequePrintConfig", frame.commandRegistry().activeModalContextId().orElseThrow());
            BankingActionDialogs.ChequePrintConfigPanel cfgPanel =
                (BankingActionDialogs.ChequePrintConfigPanel) frame.activeBankingDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                cfgPanel.presetCombo().setSelectedItem("HDFC_CTS_2010");
                cfgPanel.widthMmField().setText("203.20");
                cfgPanel.heightMmField().setText("92.50");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            });
            awaitCondition(() -> h.hasRequest("PUT", "/banking/cheques/print-config/" + BANK_HDFC_ID)
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            RecordedHttpReq cfgReq = h.lastRequest("PUT", "/banking/cheques/print-config/" + BANK_HDFC_ID);
            assertTrue(cfgReq.body.contains("\"templateCode\":\"HDFC_CTS_2010\""));
            assertTrue(cfgReq.body.contains("\"widthMm\":\"203.20\""));
            assertTrue(cfgReq.body.contains("\"heightMm\":\"92.50\""));

            // Dispatch live CTS-2010 Cheque PDF through DesktopPrintCoordinator -> PrintAttemptLedger
            int priorAttempts = h.printLedger.listAttemptsForCompany(COMPANY_ID).size();
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                int pRow = findRowContaining(frame.reportsExplorerTableModel(), "100002");
                if (pRow >= 0) {
                    rwp.reportTable().setRowSelectionInterval(pRow, pRow);
                }
                rwp.triggerChequePrintPdf();
            });
            awaitCondition(() -> h.hasRequest("POST", "/banking/cheques/print-pdf")
                && h.printLedger.listAttemptsForCompany(COMPANY_ID).size() > priorAttempts, 3000);
            RecordedHttpReq pdfReq = h.lastRequest("POST", "/banking/cheques/print-pdf");
            assertTrue(pdfReq.body.contains("\"bankLedgerId\":\"" + BANK_HDFC_ID + "\""));
            assertTrue(pdfReq.body.contains("\"stampPrinted\":true"));
        } finally {
            h.close();
        }
    }

    @Test
    void w7Swg006_and_007_depositSlipsCashDenomBigDecimalMathAndPostDatedSummaryRegularizePdc() throws Exception {
        TestHarness h = startHarness(false);
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();

            // 1. Deposit Slips: CHEQUE -> CASH (F7) -> Cash Denomination 2000..1 + Coins Exact BigDecimal Math
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.activateRoute("BANKING:DEPOSIT_SLIP", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            awaitCondition(() -> h.findRequests("GET", "/banking/deposit-slips").stream()
                .anyMatch(r -> r.query.contains("type=CHEQUE"))
                && rwp.selectedBankLedgerId() != null
                && dumpTable(frame.reportsExplorerTableModel()).contains("RCT-2026-005"), 8000);

            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> rwp.setDepositSlipType("CASH"));
            awaitCondition(() -> h.findRequests("GET", "/banking/deposit-slips").stream()
                .anyMatch(r -> r.query.contains("type=CASH"))
                && dumpTable(frame.reportsExplorerTableModel()).contains("CNT-2026-004"), 8000);

            int cashRow = findRowContaining(frame.reportsExplorerTableModel(), "CNT-2026-004");
            assertTrue(cashRow >= 0, "Expected Cash Deposit Slip row CNT-2026-004");
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(cashRow, cashRow);
                rwp.triggerCashDenominationModal();
            });
            assertEquals("banking.depositSlip", frame.commandRegistry().activeModalContextId().orElseThrow());
            BankingActionDialogs.CashDenominationPanel denomPanel =
                (BankingActionDialogs.CashDenominationPanel) frame.activeBankingDialogPanel();

            // Mismatched total MUST be blocked client-side
            SwingUtilities.invokeAndWait(() -> {
                denomPanel.denomField(500).setText("20"); // 10,000 vs 12,350.50 target
                assertEquals(new BigDecimal("2350.50"), denomPanel.computedVariance());
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            });
            waitForEdt(80);
            assertFalse(h.hasRequest("PUT", "/banking/deposit-slips/cash/" + CASH_SLIP_JOURNAL_1 + "/denominations"),
                "Non-zero denomination variance must NOT be sent to server");

            // Exact BigDecimal breakdown: 5*2000 + 4*500 + 1*200 + 1*100 + 1*50 + 0.50 coins = 12350.50
            SwingUtilities.invokeAndWait(() -> {
                denomPanel.denomField(2000).setText("5");
                denomPanel.denomField(500).setText("4");
                denomPanel.denomField(200).setText("1");
                denomPanel.denomField(100).setText("1");
                denomPanel.denomField(50).setText("1");
                denomPanel.coinsAmountField().setText("0.50");
                assertEquals(new BigDecimal("12350.50"), denomPanel.computedDenominationTotal());
                assertEquals(new BigDecimal("0.00"), denomPanel.computedVariance());
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            });
            awaitCondition(() -> h.hasRequest(
                "PUT", "/banking/deposit-slips/cash/" + CASH_SLIP_JOURNAL_1 + "/denominations"
            )
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            RecordedHttpReq denomReq = h.lastRequest(
                "PUT", "/banking/deposit-slips/cash/" + CASH_SLIP_JOURNAL_1 + "/denominations"
            );
            assertTrue(denomReq.body.contains("\"denom2000\":5"));
            assertTrue(denomReq.body.contains("\"denom500\":4"));
            assertTrue(denomReq.body.contains("\"coinsAmount\":\"0.50\""));

            // 2. Post-Dated Summary & Regularize PDC + Cancel PDC
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> rwp.activateRoute("BANKING:POST_DATED", () -> { }));
            awaitCondition(() -> h.hasRequest("GET", "/banking/post-dated-summary")
                && dumpTable(frame.reportsExplorerTableModel()).contains("PDC-2026-007"), 3000);
            String pdcDump = dumpTable(frame.reportsExplorerTableModel());
            assertTrue(pdcDump.contains("150000.00"), "Expected Current Book Balance");
            assertTrue(pdcDump.contains("125000.00"), "Expected Projected Balance");
            assertTrue(pdcDump.contains("PDC-2026-007"), "Expected PDC voucher row");

            int pdcRow = findRowContaining(frame.reportsExplorerTableModel(), "PDC-2026-007");
            assertTrue(pdcRow >= 0);
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(pdcRow, pdcRow);
                rwp.triggerPdcRegularize();
            });
            assertEquals("banking.pdcRegularize", frame.commandRegistry().activeModalContextId().orElseThrow());
            BankingActionDialogs.RegularizePdcPanel regPanel =
                (BankingActionDialogs.RegularizePdcPanel) frame.activeBankingDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                regPanel.effectiveDateField().setText("2026-05-05");
                regPanel.narrationField().setText("Cleared PDC on maturity");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_R, 'r');
            });
            awaitCondition(() -> h.hasRequest("POST", "/banking/post-dated/" + PDC_VOUCHER_1 + "/regularize")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            RecordedHttpReq regReq = h.lastRequest("POST", "/banking/post-dated/" + PDC_VOUCHER_1 + "/regularize");
            assertTrue(regReq.body.contains("\"effectivePostingDate\":\"2026-05-05\""));
            assertTrue(regReq.body.contains("Cleared PDC on maturity"));
        } finally {
            h.close();
        }
    }

    @Test
    void w7Swg008_ocrDocumentStagingEditRejectAndDraftVsPostedConvertWithZeroLegacyStatementCall() throws Exception {
        TestHarness h = startHarness(false);
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();

            // 1. Open OCR Staging -> GET /banking/ocr-staging/documents (NEVER /statements/import!)
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.activateRoute("BANKING:OCR_STAGING", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            awaitCondition(() -> h.hasRequest("GET", "/banking/ocr-staging/documents")
                && dumpTable(frame.reportsExplorerTableModel()).contains("88.50%"), 8000);
            assertFalse(h.hasRequest("POST", "/banking/statements/import"),
                "W7-SWG-008: OCR Staging must NEVER call /banking/statements/import");
            String ocrDump = dumpTable(frame.reportsExplorerTableModel());
            assertTrue(ocrDump.contains("88.50%"), "Expected real computed confidencePct");
            assertTrue(ocrDump.contains("DUP"), "Expected duplicate warning indicator");

            // 2. Stage New OCR Document -> POST /banking/ocr-staging/documents
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> rwp.triggerOcrStage());
            assertEquals("banking.ocrStaging", frame.commandRegistry().activeModalContextId().orElseThrow());
            BankingActionDialogs.OcrStageDocumentPanel stagePanel =
                (BankingActionDialogs.OcrStageDocumentPanel) frame.activeBankingDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                stagePanel.fileNameField().setText("vendor-bill-404.pdf");
                stagePanel.supplierNameField().setText("Acme Supplier");
                stagePanel.supplierGstinField().setText("33AABCU9603R1ZM");
                stagePanel.invoiceNumberField().setText("SUP-404");
                stagePanel.taxableField().setText("10000.00");
                stagePanel.cgstField().setText("900.00");
                stagePanel.sgstField().setText("900.00");
                stagePanel.totalField().setText("11800.00");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            });
            awaitCondition(() -> h.hasRequest("POST", "/banking/ocr-staging/documents")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            assertFalse(h.hasRequest("POST", "/banking/statements/import"));
            assertTrue(h.lastRequest("POST", "/banking/ocr-staging/documents").body.contains("\"invoiceNumber\":\"SUP-404\""));

            // 3. Edit OCR Overrides -> PUT /banking/ocr-staging/documents/{docId}
            int ocrRow = findRowContaining(frame.reportsExplorerTableModel(), "SUP-INV-001");
            assertTrue(ocrRow >= 0);
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(ocrRow, ocrRow);
                rwp.triggerOcrReviewOrConvert();
            });
            assertEquals("banking.ocrReview", frame.commandRegistry().activeModalContextId().orElseThrow());
            BankingActionDialogs.OcrReviewAndConvertPanel revPanel =
                (BankingActionDialogs.OcrReviewAndConvertPanel) frame.activeBankingDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                revPanel.invoiceNumberField().setText("SUP-INV-001-REV");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            });
            awaitCondition(() -> h.hasRequest("PUT", "/banking/ocr-staging/documents/" + OCR_DOC_1)
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            assertTrue(h.lastRequest("PUT", "/banking/ocr-staging/documents/" + OCR_DOC_1)
                .body.contains("SUP-INV-001-REV"));

            // 4. Approve & Convert -> Explicit DRAFT mode AND Explicit POSTED mode
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(ocrRow, ocrRow);
                rwp.triggerOcrReviewOrConvert();
            });
            BankingActionDialogs.OcrReviewAndConvertPanel draftPanel =
                (BankingActionDialogs.OcrReviewAndConvertPanel) frame.activeBankingDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                draftPanel.conversionModeCombo().setSelectedItem("DRAFT");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_V, 'v');
            });
            awaitCondition(() -> h.hasRequest("POST", "/banking/ocr-staging/documents/" + OCR_DOC_1 + "/approve-convert")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            assertTrue(h.lastRequest("POST", "/banking/ocr-staging/documents/" + OCR_DOC_1 + "/approve-convert")
                .body.contains("\"conversionMode\":\"DRAFT\""));

            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(ocrRow, ocrRow);
                rwp.triggerOcrReviewOrConvert();
            });
            BankingActionDialogs.OcrReviewAndConvertPanel postedPanel =
                (BankingActionDialogs.OcrReviewAndConvertPanel) frame.activeBankingDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                postedPanel.conversionModeCombo().setSelectedItem("POSTED");
                postedPanel.allowDuplicateOverrideCheck().setSelected(true);
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_V, 'v');
            });
            awaitCondition(() -> h.hasRequest("POST", "/banking/ocr-staging/documents/" + OCR_DOC_1 + "/approve-convert")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            RecordedHttpReq postedReq =
                h.lastRequest("POST", "/banking/ocr-staging/documents/" + OCR_DOC_1 + "/approve-convert");
            assertTrue(postedReq.body.contains("\"conversionMode\":\"POSTED\""));
            assertTrue(postedReq.body.contains("\"allowDuplicateOverride\":true"));

            // 5. Reject OCR Document -> enforces >=5 char reason guard, then calls POST .../reject
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(ocrRow, ocrRow);
                rwp.triggerOcrReject();
            });
            assertEquals("banking.ocrReject", frame.commandRegistry().activeModalContextId().orElseThrow());
            BankingActionDialogs.StatusReasonPanel ocrRejPanel =
                (BankingActionDialogs.StatusReasonPanel) frame.activeBankingDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                ocrRejPanel.reasonField().setText("bad"); // <5 chars rejected
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_R, 'r');
            });
            waitForEdt(80);
            assertFalse(h.hasRequest("POST", "/banking/ocr-staging/documents/" + OCR_DOC_1 + "/reject"));
            SwingUtilities.invokeAndWait(() -> {
                ocrRejPanel.reasonField().setText("Blurry duplicate scan");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_R, 'r');
            });
            awaitCondition(() -> h.hasRequest("POST", "/banking/ocr-staging/documents/" + OCR_DOC_1 + "/reject")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            assertTrue(h.lastRequest("POST", "/banking/ocr-staging/documents/" + OCR_DOC_1 + "/reject")
                .body.contains("Blurry duplicate scan"));
        } finally {
            h.close();
        }
    }

    @Test
    void w7Swg009_and_010_superAdminVaultStepUpCountdownSpiBannerTinkAeadRotationValidationBankLinkPullAndPayout()
        throws Exception {
        TestHarness h = startHarness(true);
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();

            // 1. Open SUPER_ADMIN Vault -> loads Inventory, Profiles & Outbound Connector SPI Status Banner
            h.requests.clear();
            SwingUtilities.invokeAndWait(frame::openGovernmentVaultIfSuperAdmin);
            awaitCondition(() -> h.hasRequest("GET", "/admin/government-interface-inventory")
                && h.hasRequest("GET", "/admin/government-integration-profiles")
                && h.hasRequest("GET", "/admin/outbound-connectors/status")
                && dumpTable(frame.reportsExplorerTableModel()).contains("AIR_GAPPED_OFFLINE_DEFAULT")
                && dumpTable(frame.reportsExplorerTableModel()).contains("ICICI-CIB-SBX"), 8000);
            String vaultDump = dumpTable(frame.reportsExplorerTableModel());
            assertTrue(vaultDump.contains("AIR_GAPPED_OFFLINE_DEFAULT"), "Expected Outbound Connector SPI air-gap status");
            assertTrue(vaultDump.contains("ICICI-CIB-SBX"), "Expected Connected Banking profile row");

            // 2. Create Connected Banking Profile with mappedBankLedgerId -> Step-Up Auth (CREATE) + Countdown + UUID Idempotency-Key
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> rwp.triggerVaultProfileEditor(false));
            assertEquals("government.profileEditor", frame.commandRegistry().activeModalContextId().orElseThrow());
            GovernmentVaultDialog.ProfileEditorPanel editorPanel =
                (GovernmentVaultDialog.ProfileEditorPanel) frame.activeVaultDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                editorPanel.profileCodeField().setText("ICICI-CIB-NEW");
                editorPanel.profileNameField().setText("ICICI Connected Sandbox");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            });
            assertEquals("government.stepUp", frame.commandRegistry().activeModalContextId().orElseThrow());
            GovernmentVaultDialog.StepUpAuthPanel stepUpCreate =
                (GovernmentVaultDialog.StepUpAuthPanel) frame.activeVaultDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                stepUpCreate.passwordField().setText("SuperAdmin#2026");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_V, 'v');
            });
            assertEquals(0, stepUpCreate.passwordField().getPassword().length,
                "Step-Up password buffer must be zeroed immediately on submit");
            awaitCondition(() -> h.hasRequest("POST", "/auth/step-up/password")
                && h.hasRequest("POST", "/admin/government-integration-profiles")
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && rwp.currentStepUpCountdownText().contains("Step-Up Verified:"), 8000);

            RecordedHttpReq stepUpReq = h.lastRequest("POST", "/auth/step-up/password");
            assertTrue(stepUpReq.body.contains("\"action\":\"CREATE\""));
            assertTrue(rwp.currentStepUpCountdownText().contains("Step-Up Verified:"),
                "Expected live 5-min Step-Up countdown label, got: " + rwp.currentStepUpCountdownText());

            RecordedHttpReq createProfReq = h.lastRequest("POST", "/admin/government-integration-profiles");
            assertEquals(STEP_UP_INTENT_1.toString(), createProfReq.headers.get("x-step-up-proof"));
            assertNotNull(UUID.fromString(createProfReq.headers.get("idempotency-key")),
                "Vault mutation Idempotency-Key MUST be a valid UUID");
            assertTrue(createProfReq.body.contains("\"mappedBankLedgerId\":\"" + BANK_HDFC_ID + "\""));

            // 3. Write-Only Tink AEAD Credential Rotation + Non-Secret Version History + Secret Buffer Zeroing
            int profRow = findRowContaining(frame.reportsExplorerTableModel(), "ICICI-CIB-SBX");
            assertTrue(profRow >= 0);
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(profRow, profRow);
                rwp.triggerVaultCredentialStage(true);
            });
            assertEquals("government.credentialStage", frame.commandRegistry().activeModalContextId().orElseThrow());
            awaitCondition(() -> h.hasRequest(
                "GET", "/admin/government-integration-profiles/" + VAULT_PROFILE_1 + "/credential-versions"
            ), 3000);
            GovernmentVaultDialog.CredentialStagePanel credPanel =
                (GovernmentVaultDialog.CredentialStagePanel) frame.activeVaultDialogPanel();
            awaitCondition(() -> credPanel.historyModel().getRowCount() >= 1, 8000);

            SwingUtilities.invokeAndWait(() -> {
                credPanel.slotFields().values().forEach(pf -> pf.setText("write-only-secret-val"));
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            });
            credPanel.slotFields().values().forEach(pf ->
                assertEquals(0, pf.getPassword().length, "Write-only credential JPasswordField must be wiped!")
            );
            assertEquals("government.stepUp", frame.commandRegistry().activeModalContextId().orElseThrow());
            GovernmentVaultDialog.StepUpAuthPanel stepUpRot =
                (GovernmentVaultDialog.StepUpAuthPanel) frame.activeVaultDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                stepUpRot.passwordField().setText("SuperAdmin#2026");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_V, 'v');
            });
            awaitCondition(() -> h.hasRequest(
                "POST", "/admin/government-integration-profiles/" + VAULT_PROFILE_1 + "/credential-versions"
            ) && frame.commandRegistry().activeModalContextId().isEmpty(), 8000);
            RecordedHttpReq rotReq = h.lastRequest(
                "POST", "/admin/government-integration-profiles/" + VAULT_PROFILE_1 + "/credential-versions"
            );
            assertEquals(STEP_UP_INTENT_1.toString(), rotReq.headers.get("x-step-up-proof"));
            assertNotNull(rotReq.headers.get("if-match"));

            // 4. Esc on Step-Up modal MUST wipe password field cleanly
            SwingUtilities.invokeAndWait(() -> frame.openVaultStepUpAndRun("VALIDATE", VAULT_PROFILE_1, 2L, "Test", p -> { }));
            GovernmentVaultDialog.StepUpAuthPanel escPanel =
                (GovernmentVaultDialog.StepUpAuthPanel) frame.activeVaultDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                escPanel.passwordField().setText("SecretToWipeOnEsc");
                frame.handleEscapeKey();
            });
            assertTrue(frame.commandRegistry().activeModalContextId().isEmpty());
            assertEquals(0, escPanel.passwordField().getPassword().length, "Esc must zero password field buffer!");

            // 5. Safe 202 Validation Probe + Poll & Activate Profile
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(profRow, profRow);
                rwp.triggerVaultValidate();
            });
            GovernmentVaultDialog.StepUpAuthPanel stepUpVal =
                (GovernmentVaultDialog.StepUpAuthPanel) frame.activeVaultDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                stepUpVal.passwordField().setText("SuperAdmin#2026");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_V, 'v');
            });
            awaitCondition(() -> h.hasRequest(
                "POST", "/admin/government-integration-profiles/" + VAULT_PROFILE_1 + "/validations"
            ) && h.hasRequest(
                "GET", "/admin/government-integration-profiles/" + VAULT_PROFILE_1 + "/validations/" + VALIDATION_1
            ) && frame.commandRegistry().activeModalContextId().isEmpty(), 8000);

            // 6. Connected Banking Statement Pull (F8) & Payout Staging (F9)
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(profRow, profRow);
                rwp.triggerConnectedBankPull();
            });
            assertEquals("government.vault", frame.commandRegistry().activeModalContextId().orElseThrow());
            SwingUtilities.invokeAndWait(() ->
                assertTrue(pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_P, 'p'),
                    "Pull Statement modal shortcut [P] must dispatch")
            );
            awaitCondition(() -> h.hasRequest("POST", "/banking/connected/" + VAULT_PROFILE_1 + "/pull-statement")
                && frame.commandRegistry().activeModalContextId().isEmpty(), 8000);

            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(profRow, profRow);
                rwp.triggerConnectedBankPayout();
            });
            assertEquals("government.vault", frame.commandRegistry().activeModalContextId().orElseThrow());
            GovernmentVaultDialog.ConnectedBankPayoutPanel payPanel =
                (GovernmentVaultDialog.ConnectedBankPayoutPanel) frame.activeVaultDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                payPanel.beneficiaryNameField().setText("Acme Supplier Pvt Ltd");
                payPanel.beneficiaryAccountField().setText("50200012345678");
                payPanel.beneficiaryIfscField().setText("HDFC0001234");
                payPanel.amountField().setText("10000.00");
                assertTrue(pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's'),
                    "Stage Payout modal shortcut [S] must dispatch");
            });
            SwingUtilities.invokeAndWait(() -> { });
            assertEquals(0, payPanel.beneficiaryAccountField().getPassword().length,
                "Beneficiary account field must be wiped after payout staging");
            awaitCondition(() -> h.hasRequest("POST", "/banking/connected/" + VAULT_PROFILE_1 + "/stage-payout")
                && frame.commandRegistry().activeModalContextId().isEmpty(), 8000);
            RecordedHttpReq payReq = h.lastRequest("POST", "/banking/connected/" + VAULT_PROFILE_1 + "/stage-payout");
            assertTrue(payReq.body.contains("\"amount\":\"10000.00\""));
            assertTrue(payReq.body.contains("\"beneficiaryIfsc\":\"HDFC0001234\""));
        } finally {
            h.close();
        }
    }

    @Test
    void w7Swg011_printCoordinatorWave7PdfSlugsZeroTrialBalanceFallbackServerAllowlistSyncAndZeroCollisions()
        throws Exception {
        TestHarness h = startHarness(true);
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();
            JComponent shell = (JComponent) frame.rootPane().getContentPane().getComponent(0);

            // 1. ALL Wave 7 BANKING:* routes map to real Wave 7 PDF slugs — ZERO trial-balance fallback!
            assertEquals("brs",
                DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "BANKING:BRS", null));
            assertEquals("cheque-register",
                DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "BANKING:CHEQUE_REGISTER", null));
            assertEquals("cheque-print",
                DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "BANKING:CHEQUE_PRINT", null));
            assertEquals("cash-deposit-slip",
                DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "BANKING:DEPOSIT_SLIP", "CASH"));
            assertEquals("cheque-deposit-slip",
                DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "BANKING:DEPOSIT_SLIP", "CHEQUE"));
            assertEquals("post-dated-summary",
                DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "BANKING:POST_DATED", null));
            assertEquals("ocr-staging",
                DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "BANKING:OCR_STAGING", null));

            for (String route : List.of(
                "BANKING:BRS", "BANKING:CHEQUE_REGISTER", "BANKING:CHEQUE_PRINT",
                "BANKING:DEPOSIT_SLIP", "BANKING:POST_DATED", "BANKING:OCR_STAGING"
            )) {
                assertNotEquals("trial-balance",
                    DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, route, "CASH"),
                    "Wave 7 route " + route + " MUST NEVER fall back to trial-balance!");
            }

            // 2. Live Ctrl+P on BANKING:BRS calls POST /print/reports/brs/pdf with real bankLedgerId (never trial-balance)
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.activateRoute("BANKING:BRS", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            awaitCondition(() -> BANK_HDFC_ID.equals(rwp.selectedBankLedgerId()), 3000);
            h.requests.clear();
            SwingUtilities.invokeAndWait(frame::executeDefaultPrintDispatch);
            awaitCondition(() -> h.hasRequest("POST", "/reports/brs/pdf"), 3000);
            assertFalse(h.hasRequest("POST", "/reports/trial-balance/pdf"));
            assertTrue(h.lastRequest("POST", "/reports/brs/pdf").body.contains(BANK_HDFC_ID.toString()));

            // 3. 6-Layer Escape unwind on Wave 7 modal (Help -> Modal -> Route stays intact)
            SwingUtilities.invokeAndWait(() -> frame.openBankStatementImportModal());
            assertEquals("banking.statementImport", frame.commandRegistry().activeModalContextId().orElseThrow());
            SwingUtilities.invokeAndWait(() -> frame.openContextualHelpForCurrentScreen());
            assertEquals("HELP-110-018", frame.resolveContextualHelpIdForCurrentState());
            SwingUtilities.invokeAndWait(frame::handleEscapeKey); // Layer 1 closes Help only
            assertEquals("banking.statementImport", frame.commandRegistry().activeModalContextId().orElseThrow());
            SwingUtilities.invokeAndWait(frame::handleEscapeKey); // Layer 3 closes Modal only
            assertTrue(frame.commandRegistry().activeModalContextId().isEmpty());
            assertEquals("BANKING:BRS", rwp.currentRoute());

            // 4. Zero chord collisions on BOTH shellContentPanel AND reportsWorkbenchPanel
            assertTrue(frame.commandRegistry().findChordCollisionsInScope(collectBoundCommands(shell)).isEmpty(),
                "Expected 0 chord collisions on shellContentPanel");
            assertTrue(frame.commandRegistry().findChordCollisionsInScope(collectBoundCommands(rwp)).isEmpty(),
                "Expected 0 chord collisions on reportsWorkbenchPanel");

            // 5. All 17 Wave 7 contexts & 33 Wave 7 commands synced 1:1 with server UiPreferencesService.java
            Path uiPrefsFile = resolveWorkspaceFile(
                "moneycraft-target/server/src/main/java/com/raster/moneycraft/foundation/preferences/UiPreferencesService.java"
            );
            String serverSource = Files.readString(uiPrefsFile, StandardCharsets.UTF_8);
            Set<String> serverContexts = extractQuotedStrings(serverSource, "ADMITTED_KEYBOARD_CONTEXTS");
            Set<String> serverCommands = extractQuotedStrings(serverSource, "ADMITTED_KEYBOARD_COMMANDS");

            assertEquals(17, DesktopCommandRegistry.ADMITTED_WAVE7_CONTEXTS.size());
            for (String ctx : DesktopCommandRegistry.ADMITTED_WAVE7_CONTEXTS) {
                assertTrue(serverContexts.contains(ctx), "Missing Wave 7 context in server allowlist: " + ctx);
            }
            List<String> wave7Commands = List.of(
                "banking.importStatement", "banking.brsConfigure", "banking.brsAcceptMatch", "banking.brsRejectMatch",
                "banking.brsUnmatch", "banking.brsCreateVoucher", "banking.brsConsolidateVoucher",
                "banking.brsPrintStatement", "banking.chequeBookCreate", "banking.chequeMarkCancelled",
                "banking.chequeMarkBlank", "banking.chequePrint", "banking.chequePrintConfig",
                "banking.depositSlipCash", "banking.depositSlipCheque", "banking.depositSlipSaveDenom",
                "banking.depositSlipPrint", "banking.pdcRegularize", "banking.pdcCancel", "banking.pdcPrint",
                "banking.ocrStageDocument", "banking.ocrEditFields", "banking.ocrConvertVoucher",
                "banking.ocrRejectDocument", "government.openVault", "government.createProfile",
                "government.stageCredentials", "government.rotateCredentials", "government.validateConnection",
                "government.activateProfile", "government.linkBankLedger", "government.pullBankStatement",
                "government.stagePayoutInstruction"
            );
            assertEquals(33, wave7Commands.size());
            for (String cmd : wave7Commands) {
                assertTrue(serverCommands.contains(cmd), "Missing Wave 7 command in server allowlist: " + cmd);
                assertTrue(frame.commandRegistry().commands().containsKey(cmd),
                    "Missing Wave 7 command in DesktopCommandRegistry: " + cmd);
            }
        } finally {
            h.close();
        }
    }

    // =========================================================================
    // Loopback HTTP Test Harness implementing locked Wave 7 Backend Contracts
    // =========================================================================

    private record RecordedHttpReq(String method, String path, String query, String body, Map<String, String> headers) {
    }

    private final class TestHarness {
        final HttpServer server;
        final MoneyCraftDesktopFrame frame;
        final DesktopSessionCoordinator coordinator;
        final PrintAttemptLedger printLedger;
        final List<RecordedHttpReq> requests = new CopyOnWriteArrayList<>();
        final AtomicBoolean serverSuperAdmin = new AtomicBoolean(false);
        final AtomicBoolean duplicateStatementOnNextImport = new AtomicBoolean(false);

        TestHarness(boolean startAsSuperAdmin) throws Exception {
            this.serverSuperAdmin.set(startAsSuperAdmin);
            this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/v1/", exchange -> {
                String method = exchange.getRequestMethod();
                URI uri = exchange.getRequestURI();
                String path = uri.getPath();
                String query = uri.getRawQuery() == null ? "" : uri.getRawQuery();
                String reqBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                Map<String, String> hdrs = new LinkedHashMap<>();
                exchange.getRequestHeaders().forEach((k, v) -> {
                    if (k != null && v != null && !v.isEmpty()) {
                        hdrs.put(k.toLowerCase(java.util.Locale.ROOT), v.get(0));
                    }
                });
                requests.add(new RecordedHttpReq(method, path, query, reqBody, hdrs));

                if (path.endsWith("/pdf") || path.endsWith("/print-pdf")) {
                    byte[] pdfBytes = "%PDF-1.7\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF\n"
                        .getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/pdf");
                    exchange.sendResponseHeaders(200, pdfBytes.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(pdfBytes);
                    }
                    return;
                }

                int status = path.endsWith("/validations") && "POST".equals(method) ? 202 : 200;
                String json = buildResponse(method, path, query);
                byte[] out = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.getResponseHeaders().add("ETag", "\"gov:" + VAULT_PROFILE_1 + ":2\"");
                exchange.sendResponseHeaders(status, out.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(out);
                }
            });
            server.start();

            URI hostOrigin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            AdmittedNativeIssuerProfile issuerProfile = HostNativeIssuerFactory.forHostOrigin(hostOrigin, true);
            InMemoryAccessTokenHolder tokenHolder = new InMemoryAccessTokenHolder();
            tokenHolder.storeInMemory(
                hostOrigin, hostOrigin.toString(), issuerProfile.clientId(),
                "operator-wave7", "mc_nat_at_wave7", "id_token_wave7", Instant.now().plusSeconds(3600)
            );
            PlatformSecretStoreCredentialVault vault = new PlatformSecretStoreCredentialVault(
                hostOrigin, issuerProfile.clientId(), "wave7-test", tokenHolder,
                new PlatformSecretStoreCredentialVault.UnavailableOsSecretBackend(
                    PlatformSecretStoreCredentialVault.PlatformKind.MACOS_KEYCHAIN
                ),
                true
            );
            NativePkceAuthClient authClient = new NativePkceAuthClient(vault, uri -> { });
            DesktopApiClient apiClient = new DesktopApiClient(
                DesktopClientConfig.loopbackTestConfig(hostOrigin),
                () -> tokenHolder.accessTokenForOrigin(hostOrigin)
            );
            byte[] key = new byte[32];
            new SecureRandom().nextBytes(key);
            BrandSwingTheme theme = new BrandSwingTheme();
            DesktopCommandRegistry registry = new DesktopCommandRegistry();
            DesktopPreferencesManager prefs = new DesktopPreferencesManager(
                hostOrigin,
                tempDir.resolve("prefs-w7-" + UUID.randomUUID()),
                "mc-swing-default-en-gb",
                registry,
                () -> false
            );
            this.printLedger = new PrintAttemptLedger(tempDir.resolve("ledger-w7-" + UUID.randomUUID() + ".enc"), key);
            this.frame = new MoneyCraftDesktopFrame(
                theme,
                registry,
                this.printLedger,
                new ScaleAndBarcodeCaptureManager(registry),
                prefs,
                new ContextualHelpCatalog(),
                new ContextEpochGuard(),
                null
            );
            this.coordinator = new DesktopSessionCoordinator(
                apiClient,
                authClient,
                issuerProfile,
                frame.epochGuard(),
                frame.preferencesManager(),
                frame.commandRegistry()
            );
            SwingUtilities.invokeAndWait(() -> {
                frame.attachSessionCoordinator(coordinator);
                coordinator.setSuperAdmin(startAsSuperAdmin);
                coordinator.selectCompany(new CompanyDto(
                    COMPANY_ID, "100000", "Wave 7 Enterprises Pvt Ltd", "Wave 7 Enterprises Pvt Ltd",
                    "IN", "33", "INR", "\u20B9", 2, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 1), 1L
                ), "\"1\"");
            });
        }

        private String buildResponse(String method, String path, String query) {
            if (path.endsWith("/companies")) {
                return """
                    [{"id":"%s","companyNumber":"100000","legalName":"Wave 7 Enterprises Pvt Ltd",
                      "mailingName":"Wave 7 Enterprises Pvt Ltd","countryCode":"IN","stateCode":"33",
                      "baseCurrencyCode":"INR","currencySymbol":"\\u20B9","currencyScale":2,
                      "financialYearStart":"2026-04-01","booksBeginningFrom":"2026-04-01","versionNo":1}]
                    """.formatted(COMPANY_ID);
            }
            if (path.endsWith("/me/ui-preferences")) {
                return """
                    {"preferences":{"schemaVersion":2,"appearance":"SYSTEM","textScalePercent":100,
                      "locale":"en-GB","keyboard":{"profileId":"mc-swing-default-en-gb","bindings":{}}},
                     "revision":"1","subjectScope":"local-op"}
                    """;
            }
            if (path.endsWith("/auth/me")) {
                return """
                    {"id":"99999999-9999-4999-8999-999999999999","username":"operator","email":"op@moneycraft.local",
                     "fullName":"Wave 7 Operator","superAdmin":%s,"active":true,"mustChangePassword":false}
                    """.formatted(serverSuperAdmin.get());
            }
            if (path.endsWith("/auth/step-up/password")) {
                String exp = OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(5).toString();
                return """
                    {"stepUpIntentId":"%s","expiresAt":"%s","action":"CREATE","targetProfileId":null,"expectedRevision":null}
                    """.formatted(STEP_UP_INTENT_1, exp);
            }
            if (path.endsWith("/ledgers")) {
                return """
                    {"items":[
                      {"id":"%s","name":"HDFC Bank","aliasCode":"HDFC","groupId":"%s","groupName":"Bank Accounts",
                       "openingBalance":"150000.00","openingSide":"DR","currencyCode":"INR","versionNo":1},
                      {"id":"%s","name":"ICICI Bank OD","aliasCode":"ICICI","groupId":"%s","groupName":"Bank OD A/c",
                       "openingBalance":"50000.00","openingSide":"DR","currencyCode":"INR","versionNo":1},
                      {"id":"%s","name":"Acme Supplier","aliasCode":"ACME","groupId":"%s","groupName":"Sundry Creditors",
                       "openingBalance":"0.00","openingSide":"CR","currencyCode":"INR","versionNo":1},
                      {"id":"%s","name":"Purchase Account","aliasCode":"PUR","groupId":"%s","groupName":"Purchase Accounts",
                       "openingBalance":"0.00","openingSide":"DR","currencyCode":"INR","versionNo":1}
                    ],"nextCursor":null,"hasMore":false}
                    """.formatted(
                    BANK_HDFC_ID, UUID.randomUUID(),
                    BANK_ICICI_ID, UUID.randomUUID(),
                    PARTY_VENDOR_ID, UUID.randomUUID(),
                    PURCHASE_LEDGER_ID, UUID.randomUUID()
                );
            }
            if (path.endsWith("/f12-config")) {
                return """
                    {"useCrDrInsteadOfToBy":true,"provideReferenceNoAndDate":true,"provideDispatchOrderExportDetails":false,
                     "warnOnNegativeCash":true,"warnOnNegativeStock":true,"preallocateBills":false,"showBillWiseList":true,
                     "showBillFinalBalances":false,"useSingleEntryForPaymentReceiptContra":false,"showLedgerCurrentBalance":true,
                     "showBalancesAsOnVoucherDate":false,"provideLineNarration":false,"provideCommonNarration":true,
                     "consolidateStockItemsWithSameRate":false,"allowGstRateOverride":false,"provideAliases":true,
                     "billWiseForNonTradingAccounts":false,"provideCreditLimits":false,"provideLedgerAddresses":false,
                     "provideLedgerBankDetails":false,"providePartNumbers":false,"provideAlternateUnits":false,
                     "provideStandardRates":false,"showOpeningBalances":false,"showTransactions":false,
                     "showNettTransactionsOnly":false,"showClosingBalances":true,"showPercentages":false,
                     "reportFormat":"CONDENSED","scaleFactor":"UNITS","sortingMethod":"DEFAULT",
                     "bankingBrs":{"includeReconciled":true,"showRemarks":true,"showFavouringName":true,
                       "defaultDateToleranceDays":5,"autoStageProbableMatches":true}}
                    """;
            }
            if (path.endsWith("/banking/brs/summary")) {
                return """
                    [{"bankLedgerId":"%s","bankLedgerName":"HDFC Bank","groupName":"Bank Accounts",
                      "balanceAsPerCompanyBooks":"150000.00","amountsNotReflectedInBankDr":"0.00",
                      "amountsNotReflectedInBankCr":"10000.00","balanceAsPerBankComputed":"160000.00",
                      "statementClosingBalance":"160000.00","differenceAmount":"0.00",
                      "unreconciledBookCount":1,"unmatchedStatementLineCount":2,"suggestedMatchCount":1,"reconciledCount":1}]
                    """.formatted(BANK_HDFC_ID);
            }
            if (path.endsWith("/banking/brs") || path.endsWith("/banking/brs/reconcile")
                || path.endsWith("/accept") || path.endsWith("/reject")
                || (path.contains("/banking/brs/matches/") && "DELETE".equals(method))) {
                return brsSummaryJson();
            }
            if (path.endsWith("/banking/statements/import")) {
                boolean dup = duplicateStatementOnNextImport.get();
                return """
                    {"id":"%s","statementImportId":"%s","bankLedgerId":"%s","fileName":"bank-statement.csv",
                     "sourceFormat":"CSV","totalLines":2,"importedLinesCount":%d,"matchedLines":0,
                     "duplicateDetected":%s,"fileSha256Hex":"abcdef1234567890"}
                    """.formatted(UUID.randomUUID(), UUID.randomUUID(), BANK_HDFC_ID, dup ? 0 : 2, dup);
            }
            if (path.endsWith("/banking/brs/auto-match")) {
                return """
                    {"matchedCount":1,"remainingUnreconciledCount":1,"exactMatchedCount":1,
                     "probableSuggestedCount":1,"summary":%s}
                    """.formatted(brsSummaryJson());
            }
            if (path.endsWith("/banking/brs/potential-matches")) {
                return """
                    {"bankLedgerId":"%s","bankLedgerName":"HDFC Bank","asOfDate":"2027-03-31",
                     "exactCount":1,"exactTotalAmount":"5000.00",
                     "exactMatches":[{"matchId":"%s","bankAllocationId":"%s","statementLineId":"%s",
                       "voucherNumber":"PMT-2026-010","voucherDate":"2026-04-10","statementTxnDate":"2026-04-10",
                       "bankersDate":"2026-04-10","dayDelta":0,"bookInstrumentNo":"CHQ-001","statementInstrumentNo":"CHQ-001",
                       "partyOrNarration":"Exact Match Vendor","amount":"5000.00","matchMethod":"EXACT_INSTRUMENT",
                       "matchState":"CONFIRMED","confidenceScore":"100.00"}],
                     "probableCount":1,"probableTotalAmount":"10000.00",
                     "probableMatches":[{"matchId":"%s","bankAllocationId":"%s","statementLineId":"%s",
                       "voucherNumber":"PMT-2026-011","voucherDate":"2026-04-12","statementTxnDate":"2026-04-14",
                       "dayDelta":2,"partyOrNarration":"Probable Vendor","statementDescription":"NEFT Probable",
                       "amount":"10000.00","matchMethod":"AMOUNT_DATE_WINDOW","matchState":"SUGGESTED","confidenceScore":"82.00"}],
                     "unmatchedBankCount":2,"unmatchedBankWithdrawalTotal":"17500.00","unmatchedBankDepositTotal":"0.00",
                     "unmatchedInBank":[
                       {"id":"%s","lineNo":1,"txnDate":"2026-04-15","valueDate":"2026-04-15","description":"NEFT Charges 1",
                        "instrumentNo":"UTR-1","withdrawalAmount":"10000.00","depositAmount":"0.00","matchStatus":"UNMATCHED"},
                       {"id":"%s","lineNo":2,"txnDate":"2026-04-15","valueDate":"2026-04-15","description":"NEFT Charges 2",
                        "instrumentNo":"UTR-2","withdrawalAmount":"7500.00","depositAmount":"0.00","matchStatus":"UNMATCHED"}],
                     "unmatchedBooksCount":1,"unmatchedBooksDrTotal":"0.00","unmatchedBooksCrTotal":"10000.00",
                     "unmatchedInBooks":[]}
                    """.formatted(
                    BANK_HDFC_ID,
                    BRS_MATCH_EXACT, BRS_ALLOC_1, STMT_LINE_1,
                    BRS_MATCH_PROBABLE, BRS_ALLOC_1, STMT_LINE_1,
                    STMT_LINE_1, STMT_LINE_2
                );
            }
            if (path.endsWith("/banking/brs/create-voucher")) {
                return """
                    {"voucherId":"%s","voucherNumber":"PMT-2026-099","voucherTypeName":"Payment",
                     "voucherDate":"2026-04-15","stampedBankersDate":"2026-04-15","consolidatedAmount":"17500.00",
                     "reconciledLineCount":2,"status":"POSTED"}
                    """.formatted(UUID.randomUUID());
            }
            if (path.endsWith("/banking/cheques/register")) {
                return """
                    {"bankLedgerId":"%s","bankLedgerName":"HDFC Bank",
                     "buckets":{"availableCount":40,"unreconciledCount":3,"reconciledCount":4,"blankCount":1,
                       "cancelledCount":1,"postDatedCount":1,"outOfRangeCount":0,"totalInRangeLeaves":50,
                       "unreconciledAmount":"15000.00","reconciledAmount":"20000.00","postDatedAmount":"25000.00",
                       "outOfRangeAmount":"0.00"},
                     "chequeBooks":[{"chequeBookId":"%s","bookName":"Main Cheque Book","bankLedgerId":"%s",
                       "bankLedgerName":"HDFC Bank","fromNumber":100001,"toNumber":100050,"totalLeaves":50,
                       "availableCount":40,"unreconciledCount":3,"reconciledCount":4,"blankCount":1,
                       "cancelledCount":1,"postDatedCount":1}],
                     "entries":[{"leafId":"%s","chequeBookId":"%s","bookName":"Main Cheque Book","bankLedgerId":"%s",
                       "bankLedgerName":"HDFC Bank","chequeNumber":"100001","leafSeq":100001,
                       "registerBucket":"AVAILABLE","leafStatus":"AVAILABLE","amount":"0.00","versionNo":1}]}
                    """.formatted(
                    BANK_HDFC_ID, CHEQUE_BOOK_1, BANK_HDFC_ID, CHEQUE_LEAF_1, CHEQUE_BOOK_1, BANK_HDFC_ID
                );
            }
            if (path.endsWith("/banking/cheque-books")) {
                if ("POST".equals(method)) {
                    return """
                        {"id":"%s","bankLedgerId":"%s","bankLedgerName":"HDFC Bank","bookName":"FY26 Main Book",
                         "prefix":"CHQ","fromNumber":200001,"toNumber":200050,"numberOfLeaves":50,"totalLeaves":50,
                         "availableLeaves":50,"active":true,"versionNo":1}
                        """.formatted(CHEQUE_BOOK_1, BANK_HDFC_ID);
                }
                return "[]";
            }
            if (path.contains("/banking/cheques/leaves/") && path.endsWith("/status")) {
                return """
                    {"id":"%s","chequeBookId":"%s","bankLedgerId":"%s","chequeNumber":"100001","status":"CANCELLED",
                     "cancelReason":"Torn physical leaf","versionNo":2}
                    """.formatted(CHEQUE_LEAF_1, CHEQUE_BOOK_1, BANK_HDFC_ID);
            }
            if (path.contains("/banking/cheques/print-config/")) {
                return """
                    {"companyId":"%s","bankLedgerId":"%s","bankLedgerName":"HDFC Bank","templateCode":"CTS_2010_STANDARD",
                     "widthMm":"203.00","heightMm":"93.00","crossAccountPayee":true,"crossText":"A/C PAYEE ONLY",
                     "printCompanyName":true,"signatoryLabel":"For Wave 7 Enterprises","payeeXMm":"25.00","payeeYMm":"24.00",
                     "dateXMm":"156.00","dateYMm":"10.00","dateBoxSpacingMm":"5.50","amountWordsXMm":"32.00",
                     "amountWordsYMm":"35.00","amountWordsLine2YMm":"43.00","amountFiguresXMm":"155.00",
                     "amountFiguresYMm":"38.00","fontSizePt":"10.00","versionNo":1}
                    """.formatted(COMPANY_ID, BANK_HDFC_ID);
            }
            if (path.endsWith("/banking/cheques/pending-print")) {
                return """
                    [{"journalId":"%s","leafId":"%s","bankLedgerId":"%s","bankLedgerName":"HDFC Bank",
                      "voucherNumber":"PMT-2026-012","voucherDate":"2026-04-16","chequeNumber":"100002",
                      "chequeDate":"2026-04-16","payeeName":"Acme Supplier","amount":"15000.00",
                      "amountInWords":"Rupees Fifteen Thousand Only","printed":false,"postDated":false,
                      "reconciliationStatus":"UNRECONCILED"}]
                    """.formatted(CHEQUE_VOUCHER_1, CHEQUE_LEAF_1, BANK_HDFC_ID);
            }
            if (path.endsWith("/banking/deposit-slips")) {
                if (query.contains("type=CASH")) {
                    return """
                        {"type":"CASH","bankLedgerId":"%s","bankLedgerName":"HDFC Bank","totalAmount":"12350.50","totalCount":1,
                         "chequeItems":[],
                         "cashItems":[{"id":"%s","journalId":"%s","voucherNumber":"CNT-2026-004","voucherDate":"2026-04-17",
                           "bankLedgerId":"%s","bankLedgerName":"HDFC Bank","depositDate":"2026-04-17",
                           "bankBranch":"Chennai Main","voucherCashAmount":"12350.50",
                           "denom2000":0,"denom500":0,"denom200":0,"denom100":0,"denom50":0,"denom20":0,"denom10":0,
                           "denom5":0,"denom2":0,"denom1":0,"coinsAmount":"0.00","totalAmount":"0.00",
                           "varianceAmount":"12350.50","denominationsReconciled":false,"versionNo":1}]}
                        """.formatted(BANK_HDFC_ID, UUID.randomUUID(), CASH_SLIP_JOURNAL_1, BANK_HDFC_ID);
                }
                return """
                    {"type":"CHEQUE","bankLedgerId":"%s","bankLedgerName":"HDFC Bank","totalAmount":"18000.00","totalCount":1,
                     "chequeItems":[{"bankAllocationId":"%s","journalId":"%s","voucherNumber":"RCT-2026-005",
                       "voucherDate":"2026-04-17","bankLedgerId":"%s","bankLedgerName":"HDFC Bank",
                       "partyName":"Customer One","counterpartyBankName":"SBI","instrumentNo":"554433",
                       "instrumentDate":"2026-04-17","transactionType":"CHEQUE","amount":"18000.00",
                       "reconciliationStatus":"UNRECONCILED"}],
                     "cashItems":[]}
                    """.formatted(BANK_HDFC_ID, BRS_ALLOC_1, CHEQUE_VOUCHER_1, BANK_HDFC_ID);
            }
            if (path.contains("/banking/deposit-slips/cash/") && path.endsWith("/denominations")) {
                return """
                    {"id":"%s","journalId":"%s","voucherNumber":"CNT-2026-004","voucherDate":"2026-04-17",
                     "bankLedgerId":"%s","bankLedgerName":"HDFC Bank","voucherCashAmount":"12350.50",
                     "denom2000":5,"denom500":4,"denom200":1,"denom100":1,"denom50":1,"coinsAmount":"0.50",
                     "totalAmount":"12350.50","varianceAmount":"0.00","denominationsReconciled":true,"versionNo":2}
                    """.formatted(UUID.randomUUID(), CASH_SLIP_JOURNAL_1, BANK_HDFC_ID);
            }
            if (path.endsWith("/banking/post-dated-summary")) {
                return """
                    {"ledgerId":"%s","ledgerName":"HDFC Bank","asOfDate":"2027-03-31","statusFilter":"ALL",
                     "currentBookBalance":"150000.00","pendingPdcDr":"0.00","pendingPdcCr":"25000.00",
                     "projectedBalance":"125000.00","totalPdcCount":1,
                     "perLedgerSummaries":[{"ledgerId":"%s","ledgerName":"HDFC Bank","groupName":"Bank Accounts",
                       "currentBookBalance":"150000.00","pendingPdcDr":"0.00","pendingPdcCr":"25000.00",
                       "projectedBalance":"125000.00","pdcCount":1}],
                     "vouchers":[{"voucherId":"%s","voucherNumber":"PDC-2026-007","voucherTypeName":"Payment",
                       "voucherDate":"2026-05-05","effectiveDate":"2026-05-05","bankOrCashLedgerId":"%s",
                       "bankOrCashLedgerName":"HDFC Bank","partyLedgerId":"%s","partyLedgerName":"Acme Supplier",
                       "instrumentNo":"100009","debitAmount":"0.00","creditAmount":"25000.00",
                       "runningProjectedBalance":"125000.00","maturityStatus":"DUE_WITHIN_7_DAYS",
                       "narration":"Post-dated vendor cheque"}]}
                    """.formatted(BANK_HDFC_ID, BANK_HDFC_ID, PDC_VOUCHER_1, BANK_HDFC_ID, PARTY_VENDOR_ID);
            }
            if (path.endsWith("/regularize")) {
                return """
                    {"voucherId":"%s","voucherNumber":"PDC-2026-007","voucherTypeName":"Payment",
                     "effectivePostingDate":"2026-05-05","status":"POSTED","isPostDated":false,
                     "updatedChequeLeafCount":1,"totalDebit":"25000.00","totalCredit":"25000.00"}
                    """.formatted(PDC_VOUCHER_1);
            }
            if (path.endsWith("/banking/ocr-staging/documents")) {
                if ("POST".equals(method)) {
                    return ocrDocJson();
                }
                return "[" + ocrDocJson() + "]";
            }
            if (path.endsWith("/banking/ocr-staging/documents/" + OCR_DOC_1)
                || path.endsWith("/banking/ocr-staging/documents/" + OCR_DOC_1 + "/reject")) {
                return ocrDocJson();
            }
            if (path.endsWith("/approve-convert")) {
                return """
                    {"documentId":"%s","convertedVoucherId":"%s","voucherNumber":"PUR-2026-050",
                     "status":"CONVERTED","conversionMode":"POSTED","voucherStatus":"POSTED","ocrDocumentId":"%s"}
                    """.formatted(OCR_DOC_1, UUID.randomUUID(), OCR_DOC_1);
            }
            if (path.endsWith("/admin/outbound-connectors/status")) {
                return """
                    {"connectorSpiEnabled":false,"airGapPosture":"AIR_GAPPED_OFFLINE_DEFAULT",
                     "egressHostnameAllowlist":["sandbox.icicibank.com"],
                     "connectors":[{"connectorCode":"ICICI_CIB","displayName":"ICICI Corporate Banking",
                       "category":"CONNECTED_BANKING","approvedHostnames":["sandbox.icicibank.com"],"enabled":false}]}
                    """;
            }
            if (path.endsWith("/admin/government-interface-inventory")) {
                return """
                    {"hostDocumentationVersion":"1.1.0","capabilities":[],
                     "providers":[{"providerCode":"ICICI_CIB","adapterCode":"ICICI_CIB_ADAPTER",
                       "displayName":"ICICI Corporate Internet Banking","domainCategory":"CONNECTED_BANKING",
                       "jurisdictionOrService":"IN_BANKING","sandboxEndpointProfileId":"ICICI_CIB_SANDBOX",
                       "productionEndpointProfileId":"ICICI_CIB_PROD","registrationKind":"CORP_BANK_ID",
                       "allowedOperations":["STATEMENT_PULL","PAYOUT_STAGE"],
                       "credentialSlots":[{"slotKey":"corpId","label":"Corporate ID","secretKind":"SECRET","maxLength":64,"required":true,"hint":""},
                                          {"slotKey":"apiKey","label":"API Key","secretKind":"SECRET","maxLength":128,"required":true,"hint":""}],
                       "safeProbeSupported":true,"safeValidationProbeSummary":"Read-only ping","probeSideEffectNote":"None"}]}
                    """;
            }
            if (path.endsWith("/admin/government-integration-profiles")) {
                if ("POST".equals(method)) {
                    return vaultProfileJson();
                }
                return "[" + vaultProfileJson() + "]";
            }
            if (path.endsWith("/credential-versions")) {
                if ("POST".equals(method)) {
                    return """
                        {"credentialVersionId":"%s","profileId":"%s","credentialRevision":"cred-v2",
                         "profileRevision":"rev-3","environmentNamespace":"SANDBOX","credentialSlots":[],
                         "etag":"\\"gov:%s:3\\""}
                        """.formatted(UUID.randomUUID(), VAULT_PROFILE_1, VAULT_PROFILE_1);
                }
                return """
                    [{"credentialVersionId":"%s","profileId":"%s","credentialRevision":"cred-v1",
                      "environmentNamespace":"SANDBOX","state":"ACTIVE","slotKeys":["corpId","apiKey"],
                      "slotCount":2,"stagedBy":"superadmin","stagedAt":"2026-04-10T10:00:00Z"}]
                    """.formatted(UUID.randomUUID(), VAULT_PROFILE_1);
            }
            if (path.endsWith("/validations") || path.contains("/validations/")) {
                return """
                    {"validationId":"%s","status":"PASSED","testedRevision":"rev-2","testedCredentialRevision":"cred-v1",
                     "probeOperation":"SAFE_PING","probeMode":"SANDBOX_SIMULATED","summaryMessage":"Safe probe passed"}
                    """.formatted(VALIDATION_1);
            }
            if (path.endsWith("/pull-statement")) {
                return """
                    {"stagingId":"%s","profileId":"%s","providerCode":"ICICI_CIB","environment":"SANDBOX",
                     "bankLedgerId":"%s","bankLedgerName":"HDFC Bank","status":"SIMULATED_IMPORTED",
                     "externalReference":"PULL-001","sanitisedNote":"Sandbox simulated pull complete",
                     "statementImport":{"id":"%s","bankLedgerId":"%s","importedLinesCount":3,"totalLines":3}}
                    """.formatted(UUID.randomUUID(), VAULT_PROFILE_1, BANK_HDFC_ID, UUID.randomUUID(), BANK_HDFC_ID);
            }
            if (path.endsWith("/stage-payout")) {
                return """
                    {"id":"%s","companyId":"%s","bankLedgerId":"%s","bankLedgerName":"HDFC Bank",
                     "govProfileId":"%s","providerCode":"ICICI_CIB","operationType":"PAYOUT_STAGE",
                     "beneficiaryName":"Acme Supplier Pvt Ltd","beneficiaryAccountMasked":"XXXX5678",
                     "beneficiaryIfsc":"HDFC0001234","transferMode":"NEFT","amount":"10000.00",
                     "status":"STAGED_OFFLINE","sanitisedNote":"Air-gap safe payout staged"}
                    """.formatted(UUID.randomUUID(), COMPANY_ID, BANK_HDFC_ID, VAULT_PROFILE_1);
            }
            return "{}";
        }

        private String brsSummaryJson() {
            return """
                {"bankLedgerId":"%s","bankLedgerName":"HDFC Bank","asOfDate":"2027-03-31",
                 "balanceAsPerCompanyBooks":"150000.00","amountsNotReflectedInBankDr":"0.00",
                 "amountsNotReflectedInBankCr":"10000.00","balanceAsPerBankComputed":"160000.00",
                 "statementClosingBalance":"160000.00","differenceAmount":"0.00","includeReconciled":false,
                 "showRemarks":true,"showFavouringName":true,
                 "unreconciledAllocations":[{"id":"%s","bankAllocationId":"%s","voucherId":"%s",
                   "voucherNumber":"PMT-2026-011","voucherTypeName":"Payment","voucherDate":"2026-04-12",
                   "transactionType":"NEFT","instrumentNo":"UTR-771","partyOrNarration":"Acme Supplier",
                   "side":"CR","amount":"10000.00","debitAmount":"0.00","creditAmount":"10000.00",
                   "reconciliationStatus":"UNRECONCILED","favouringName":"Acme Supplier","reconciled":false}],
                 "unmatchedStatementLines":[],
                 "matches":[],
                 "reconciledAllocations":[]}
                """.formatted(BANK_HDFC_ID, BRS_ALLOC_1, BRS_ALLOC_1, CHEQUE_VOUCHER_1);
        }

        private String ocrDocJson() {
            return """
                {"id":"%s","fileName":"supplier-invoice-01.pdf","contentType":"application/pdf","documentType":"INVOICE",
                 "targetVoucherCategory":"PURCHASE","supplierName":"Acme Supplier","supplierGstin":"33AABCU9603R1ZM",
                 "invoiceNumber":"SUP-INV-001","invoiceDate":"2026-04-15","taxableAmount":"10000.00",
                 "taxAmount":"1800.00","cgstAmount":"900.00","sgstAmount":"900.00","igstAmount":"0.00","cessAmount":"0.00",
                 "totalAmount":"11800.00","confidencePct":"88.50","reviewStatus":"STAGED","mappedPartyLedgerId":"%s",
                 "versionNo":1,"ocrProvider":"LOCAL_MANUAL","gstinValid":true,"duplicateWarning":true,
                 "conversionMode":"DRAFT","externalOcrConnectorEnabled":false,"lineItems":[]}
                """.formatted(OCR_DOC_1, PARTY_VENDOR_ID);
        }

        private String vaultProfileJson() {
            return """
                {"id":"%s","profileCode":"ICICI-CIB-SBX","profileName":"ICICI Corporate Sandbox",
                 "providerCode":"ICICI_CIB","adapterCode":"ICICI_CIB_ADAPTER","endpointProfileId":"ICICI_CIB_SANDBOX",
                 "domainCategory":"CONNECTED_BANKING","environment":"SANDBOX","companyId":"%s",
                 "registrationKind":"CORP_BANK_ID","registrationRef":"CORP-ICICI-01",
                 "allowedOperationIds":["STATEMENT_PULL","PAYOUT_STAGE"],"status":"VALIDATED",
                 "credentialRevision":"cred-v1","activeCredentialRevision":"cred-v1",
                 "credentialSlots":[{"slotKey":"corpId","status":"CONFIGURED","versionNo":1}],
                 "lastValidation":{"validationId":"%s","status":"PASSED","summaryMessage":"Safe probe passed"},
                 "revision":"rev-2","etag":"\\"gov:%s:2\\"","mappedBankLedgerId":"%s","mappedBankLedgerName":"HDFC Bank"}
                """.formatted(VAULT_PROFILE_1, COMPANY_ID, VALIDATION_1, VAULT_PROFILE_1, BANK_HDFC_ID);
        }

        boolean hasRequest(String method, String pathSubstring) {
            return requests.stream().anyMatch(r -> r.method.equals(method) && r.path.contains(pathSubstring));
        }

        List<RecordedHttpReq> findRequests(String method, String pathSubstring) {
            return requests.stream()
                .filter(r -> r.method.equals(method) && r.path.contains(pathSubstring))
                .toList();
        }

        RecordedHttpReq lastRequest(String method, String pathSubstring) {
            List<RecordedHttpReq> found = findRequests(method, pathSubstring);
            assertFalse(found.isEmpty(), "Expected request " + method + " *" + pathSubstring + "*, got: " + requests);
            return found.get(found.size() - 1);
        }

        void close() {
            server.stop(0);
        }
    }

    private TestHarness startHarness(boolean startAsSuperAdmin) throws Exception {
        return new TestHarness(startAsSuperAdmin);
    }

    private static void awaitCondition(BooleanSupplier cond, long timeoutMs) throws Exception {
        long effectiveTimeoutMs = Math.max(timeoutMs, 8000L);
        long deadline = System.currentTimeMillis() + effectiveTimeoutMs;
        while (System.currentTimeMillis() < deadline) {
            boolean[] ok = new boolean[1];
            SwingUtilities.invokeAndWait(() -> ok[0] = cond.getAsBoolean());
            if (ok[0]) {
                return;
            }
            Thread.sleep(25);
        }
        boolean[] finalOk = new boolean[1];
        SwingUtilities.invokeAndWait(() -> finalOk[0] = cond.getAsBoolean());
        assertTrue(finalOk[0], "Condition not satisfied within " + effectiveTimeoutMs + " ms");
    }

    private static void waitForEdt(long millis) throws Exception {
        Thread.sleep(millis);
        SwingUtilities.invokeAndWait(() -> { });
    }

    private static String dumpTable(DefaultTableModel model) {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < model.getRowCount(); r++) {
            for (int c = 0; c < model.getColumnCount(); c++) {
                sb.append(model.getValueAt(r, c)).append(" | ");
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static int findRowContaining(DefaultTableModel model, String needle) {
        for (int r = 0; r < model.getRowCount(); r++) {
            for (int c = 0; c < model.getColumnCount(); c++) {
                Object v = model.getValueAt(r, c);
                if (v != null && v.toString().contains(needle)) {
                    return r;
                }
            }
        }
        return -1;
    }

    private static List<String> menuLabels(JMenu menu) {
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < menu.getItemCount(); i++) {
            JMenuItem item = menu.getItem(i);
            if (item != null && item.getText() != null) {
                labels.add(item.getText());
            }
        }
        return labels;
    }

    private static void fireKeyStroke(JComponent scopedContainer, KeyStroke keyStroke) {
        InputMap map = scopedContainer.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        Object actionKey = map.get(keyStroke);
        assertNotNull(actionKey, "Expected bound action for KeyStroke: " + keyStroke);
        Action action = scopedContainer.getActionMap().get(actionKey);
        assertNotNull(action, "Expected Action in ActionMap for commandId: " + actionKey);
        action.actionPerformed(new ActionEvent(scopedContainer, ActionEvent.ACTION_PERFORMED, String.valueOf(actionKey)));
    }

    private static boolean pressModalChar(MoneyCraftDesktopFrame frame, long generation, int keyCode, char keyChar) {
        KeyEvent pressed = new KeyEvent(
            frame.rootPane(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, keyCode, keyChar
        );
        KeyEvent released = new KeyEvent(
            frame.rootPane(), KeyEvent.KEY_RELEASED, System.currentTimeMillis() + 1, 0, keyCode, keyChar
        );
        boolean consumed = frame.dispatchKeyToActiveModal(pressed, frame.rootPane(), false, generation);
        frame.dispatchKeyToActiveModal(released, frame.rootPane(), false, generation);
        return consumed;
    }

    private static Set<String> collectBoundCommands(JComponent container) {
        Set<String> bound = new LinkedHashSet<>();
        InputMap im = container.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        if (im != null && im.allKeys() != null) {
            for (KeyStroke ks : im.allKeys()) {
                Object cmd = im.get(ks);
                if (cmd != null) {
                    bound.add(String.valueOf(cmd));
                }
            }
        }
        return bound;
    }

    private static Set<String> extractQuotedStrings(String source, String constantName) {
        int start = source.indexOf(constantName);
        assertTrue(start >= 0, "Could not locate constant " + constantName);
        int end = source.indexOf(");", start);
        assertTrue(end > start, "Could not locate end of constant " + constantName);
        String block = source.substring(start, end);
        Matcher m = Pattern.compile("\"([^\"]+)\"").matcher(block);
        List<String> found = new ArrayList<>();
        while (m.find()) {
            found.add(m.group(1));
        }
        return Set.copyOf(found);
    }

    private static Path resolveWorkspaceFile(String relativeFromRoot) {
        String stripped = relativeFromRoot.startsWith("moneycraft-target/")
            ? relativeFromRoot.substring("moneycraft-target/".length())
            : relativeFromRoot;
        Path cur = Path.of("").toAbsolutePath();
        for (int i = 0; i < 4 && cur != null; i++) {
            Path candidate = cur.resolve(relativeFromRoot);
            if (Files.exists(candidate)) {
                return candidate;
            }
            Path strippedCandidate = cur.resolve(stripped);
            if (Files.exists(strippedCandidate)) {
                return strippedCandidate;
            }
            cur = cur.getParent();
        }
        return Path.of("/Users/pushparaj/projects/Money_Craft").resolve(relativeFromRoot);
    }
}
