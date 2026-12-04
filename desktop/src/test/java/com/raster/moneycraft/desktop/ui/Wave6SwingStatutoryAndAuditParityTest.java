package com.raster.moneycraft.desktop.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import com.raster.moneycraft.desktop.client.dto.CreateCompanyCommand;
import com.raster.moneycraft.desktop.client.dto.StatutoryDtos;
import com.raster.moneycraft.desktop.device.PrintAttemptLedger;
import com.raster.moneycraft.desktop.device.ScaleAndBarcodeCaptureManager;
import com.raster.moneycraft.desktop.help.ContextualHelpCatalog;
import com.raster.moneycraft.desktop.keyboard.DesktopCommandRegistry;
import com.raster.moneycraft.desktop.preferences.DesktopPreferencesManager;
import com.sun.net.httpserver.HttpServer;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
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
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.Action;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * End-to-end Wave 6 Swing Desktop Statutory Compliance &amp; Cryptographic Audit Parity Suite
 * verifying ALL 14 gaps ({@code GAP-W6-SWG-001} through {@code GAP-W6-SWG-014}) against a real
 * loopback HTTP server implementing the locked Wave 6 Spring Boot 4.1 contracts.
 */
class Wave6SwingStatutoryAndAuditParityTest {

    private static final UUID COMPANY_ID = UUID.fromString("5eeb242a-976c-44e3-898e-0423c32b464c");
    private static final UUID FY_ID = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaa01");
    private static final UUID GST_REG_ID = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbb01");
    private static final UUID VOUCHER_1 = UUID.fromString("cccccccc-cccc-4ccc-8ccc-cccccccccc01");
    private static final UUID VOUCHER_2 = UUID.fromString("cccccccc-cccc-4ccc-8ccc-cccccccccc02");
    private static final UUID IMS_INV_1 = UUID.fromString("dddddddd-dddd-4ddd-8ddd-dddddddddd01");
    private static final UUID IMS_INV_2 = UUID.fromString("dddddddd-dddd-4ddd-8ddd-dddddddddd02");
    private static final UUID GSTR2B_ENTRY_1 = UUID.fromString("eeeeeeee-eeee-4eee-8eee-eeeeeeeeee01");
    private static final UUID TDS_DED_1 = UUID.fromString("ffffffff-ffff-4fff-8fff-ffffffffff01");
    private static final UUID TDS_CHALLAN_1 = UUID.fromString("ffffffff-ffff-4fff-8fff-ffffffffff02");
    private static final UUID EMPLOYEE_1 = UUID.fromString("99999999-9999-4999-8999-999999999901");

    @TempDir
    Path tempDir;

    @Test
    void gapW6Swg001_and_003_gstr1All12SectionsUncertainCtrlJInlineResolveAndJsonExportSavedToDisk() throws Exception {
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();
            JComponent shell = (JComponent) frame.rootPane().getContentPane().getComponent(0);

            SwingUtilities.invokeAndWait(() -> {
                rwp.activateRoute("STAT_REPORT:GSTR_1", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            waitForEdt(350);

            String tableDump = dumpTable(frame.reportsExplorerTableModel());
            assertTrue(frame.reportsExplorerTableModel().getRowCount() >= 14,
                "GSTR-1 must render multi-row 12-section table, got " + frame.reportsExplorerTableModel().getRowCount());
            assertTrue(tableDump.contains("INV-B2B-001"), "Expected B2B row");
            assertTrue(tableDump.contains("INV-B2CL-002"), "Expected B2CL row");
            assertTrue(tableDump.contains("B2CS"), "Expected B2CS row");
            assertTrue(tableDump.contains("CN-001"), "Expected CDNR row");
            assertTrue(tableDump.contains("EXP-001"), "Expected EXP row");
            assertTrue(tableDump.contains("8471"), "Expected HSN B2B/B2C rows");
            assertTrue(tableDump.contains("Sales Invoices"), "Expected Table 13 Document Summary");
            assertTrue(tableDump.contains("UNCERTAIN TRANSACTIONS (1)"), "Expected Uncertain Alert banner");

            // Select Multi-GSTIN registration -> verifies gstRegistrationId query parameter sent
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() -> rwp.gstRegistrationCombo().setSelectedIndex(1));
            waitForEdt(250);
            assertTrue(
                h.recordedRequests.stream().anyMatch(r -> r.contains("/gst/gstr1") && r.contains("gstRegistrationId=" + GST_REG_ID)),
                "Expected Multi-GSTIN filter in GSTR-1 request, got: " + h.recordedRequests
            );

            // Drill into B2B row via Enter -> opens voucher alteration
            h.recordedRequests.clear();
            int b2bRowIndex = findRowContaining(frame.reportsExplorerTableModel(), "INV-B2B-001");
            assertTrue(b2bRowIndex >= 0);
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(b2bRowIndex, b2bRowIndex);
                assertTrue(rwp.drillIntoSelectedRowVoucher());
            });
            waitForEdt(250);
            assertEquals(MoneyCraftDesktopFrame.VIEW_VOUCHER_ENTRY, frame.activeViewName());
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.contains("/vouchers/" + VOUCHER_1)));

            // Return to GSTR-1 and press Alt+E -> exports GSTR-1 JSON bytes to disk (not discarded!)
            SwingUtilities.invokeAndWait(() -> {
                rwp.activateRoute("STAT_REPORT:GSTR_1", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            waitForEdt(250);
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() ->
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_E, InputEvent.ALT_DOWN_MASK))
            );
            waitForEdt(300);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/gst/gstr1/export")));
            Path savedGstr1 = frame.printCoordinator().lastExportedStatutoryPath().orElse(null);
            assertNotNull(savedGstr1, "GSTR-1 export must persist JSON bytes to disk");
            assertTrue(Files.exists(savedGstr1));
            assertTrue(Files.readString(savedGstr1).contains("\"gstin\":\"29AABCU9603R1Z9\""));

            // Press Ctrl+J on GSTR-1 -> MUST open STAT_REPORT:GST_UNCERTAIN (NOT NEGATIVE_STOCK!)
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() ->
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_J, InputEvent.CTRL_DOWN_MASK))
            );
            waitForEdt(300);
            assertEquals("STAT_REPORT:GST_UNCERTAIN", rwp.currentRoute());
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.contains("/gst/uncertain-transactions")));
            assertTrue(dumpTable(frame.reportsExplorerTableModel()).contains("INVALID_GSTIN"));

            // Inline Resolve modal (gst.uncertainResolve) -> POST /gst/uncertain-transactions/{id}/resolve
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(0, 0);
                rwp.triggerStatutoryResolveOrMatch();
            });
            assertEquals("gst.uncertainResolve", frame.commandRegistry().activeModalContextId().orElseThrow());
            StatutoryActionDialogs.UncertainResolvePanel resolvePanel =
                (StatutoryActionDialogs.UncertainResolvePanel) frame.activeStatutoryDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                resolvePanel.partyGstinField().setText("27AABCU9603R1ZN");
                resolvePanel.hsnSacField().setText("8471");
                resolvePanel.gstRateField().setText("18.00");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            });
            waitForEdt(300);
            assertTrue(
                h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/gst/uncertain-transactions/" + VOUCHER_2 + "/resolve")),
                "Expected resolve POST, got: " + h.recordedRequests
            );

            // Also verify Accept Conflict (POST .../accept-conflict)
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(0, 0);
                rwp.triggerStatutoryResolveOrMatch();
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_A, 'a');
            });
            waitForEdt(300);
            assertTrue(
                h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/gst/uncertain-transactions/" + VOUCHER_2 + "/accept-conflict")),
                "Expected accept-conflict POST, got: " + h.recordedRequests
            );
        } finally {
            h.close();
        }
    }

    @Test
    void gapW6Swg002_auditHashChainTamperDetectionGlobalQuarantineBannerForensicsAndRecovery() throws Exception {
        TestHarness h = startHarness();
        try {
            h.auditChainTampered.set(true);
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();

            SwingUtilities.invokeAndWait(() -> {
                rwp.activateRoute("AUDIT:HASH_CHAIN", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            waitForEdt(350);

            String dump = dumpTable(frame.reportsExplorerTableModel());
            assertTrue(dump.contains("TAMPERED / BROKEN AT SEQ #42"), "Tampered chain must show TAMPERED alert, got:\n" + dump);
            assertTrue(dump.contains("HASH_MISMATCH"), "Must display failureDetail & forensic event");
            assertFalse(dump.contains("VERIFIED INTACT"), "Tampered chain must NEVER claim intact/OK");
            assertTrue(frame.isSystemQuarantined(), "Tampered audit chain must activate global quarantine mode");
            assertTrue(frame.quarantineBannerPanel().isVisible(), "Global red Quarantine banner must be visible");
            assertTrue(frame.quarantineBannerLabel().getText().contains("QUARANTINED"));
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.contains("/api/v1/admin/audit/events")),
                "Must fetch read-only forensic MC-AUDIT-2 events");

            // Recover from Quarantine -> Step-Up QUARANTINE_RECOVER -> POST /api/v1/admin/quarantine/recover clears banner
            h.auditChainTampered.set(false);
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() -> {
                frame.openQuarantineRecoverModal();
                StatutoryActionDialogs.QuarantineActionPanel qp =
                    (StatutoryActionDialogs.QuarantineActionPanel) frame.activeStatutoryDialogPanel();
                qp.reasonOrReceiptField().setText("REC-ADMIN-2026-0042");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_R, 'r');
            });
            waitForEdt(80);
            SwingUtilities.invokeAndWait(() -> {
                Wave8AdminDataOpsDialogs.Wave8StepUpAuthPanel su =
                    (Wave8AdminDataOpsDialogs.Wave8StepUpAuthPanel) frame.activeWave8DialogPanel();
                su.passwordField().setText("OwnerPass#2026!");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_V, 'v');
            });
            waitForEdt(350);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST /api/v1/auth/step-up/password")));
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST /api/v1/admin/quarantine/recover")));
            assertFalse(frame.isSystemQuarantined(), "System must exit Quarantine after valid recovery receipt");
            assertFalse(frame.quarantineBannerPanel().isVisible());

            // Enter Quarantine manually -> POST /api/v1/admin/quarantine/enter re-enables banner
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() -> {
                frame.openQuarantineEnterModal();
                StatutoryActionDialogs.QuarantineActionPanel qp =
                    (StatutoryActionDialogs.QuarantineActionPanel) frame.activeStatutoryDialogPanel();
                qp.reasonOrReceiptField().setText("Suspected ledger hash anomaly under forensic investigation");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_Q, 'q');
            });
            waitForEdt(350);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST /api/v1/admin/quarantine/enter")));
            assertTrue(frame.isSystemQuarantined());
            assertTrue(frame.quarantineBannerPanel().isVisible());

            // Also verify 503 MC-SYSTEM-QUARANTINED automatic listener triggers Quarantine from any endpoint
            SwingUtilities.invokeAndWait(() -> frame.updateSystemQuarantineState(false, null, null));
            assertFalse(frame.isSystemQuarantined());
            h.return503QuarantineOnNextWrite.set(true);
            SwingUtilities.invokeAndWait(() ->
                h.coordinator.apiClient().resolveGstUncertainTransaction(
                    COMPANY_ID, VOUCHER_2,
                    new StatutoryDtos.ResolveGstUncertainRequest(
                        null, null, null, null, null, null, null, null, null, null, null, null, null, false, "test"
                    ),
                    UUID.randomUUID()
                ).exceptionally(ex -> null)
            );
            waitForEdt(300);
            assertTrue(frame.isSystemQuarantined(), "503 MC-SYSTEM-QUARANTINED must auto-activate global Quarantine banner");
            assertTrue(frame.quarantineBannerPanel().isVisible());
        } finally {
            h.close();
        }
    }

    @Test
    void gapW6Swg004_gstr2bImport4StatusReconciliationToleranceAndManualMatch() throws Exception {
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();
            JComponent shell = (JComponent) frame.rootPane().getContentPane().getComponent(0);

            SwingUtilities.invokeAndWait(() -> {
                rwp.activateRoute("STAT_REPORT:GSTR_2B", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            waitForEdt(300);

            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.contains("/gst/gstr2b/reconciliation")),
                "GSTR-2B MUST call /gst/gstr2b/reconciliation, got: " + h.recordedRequests);
            assertFalse(h.recordedRequests.stream().anyMatch(r -> r.contains("/gst/ims/invoices")),
                "GSTR-2B must NEVER call /gst/ims/invoices");
            String dump = dumpTable(frame.reportsExplorerTableModel());
            assertTrue(dump.contains("SUP-2B-001"));
            assertTrue(dump.contains("MISMATCHED"));

            // Alt+O opens gst.gstr2bImport modal -> POST /gst/gstr2b/import
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() ->
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_O, InputEvent.ALT_DOWN_MASK))
            );
            assertEquals("gst.gstr2bImport", frame.commandRegistry().activeModalContextId().orElseThrow());
            StatutoryActionDialogs.Gstr2bImportPanel importPanel =
                (StatutoryActionDialogs.Gstr2bImportPanel) frame.activeStatutoryDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                importPanel.jsonTextArea().setText("{\"b2b\":[{\"ctin\":\"27AABCU9603R1ZN\"}]}");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_I, 'i');
            });
            waitForEdt(300);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/gst/gstr2b/import")));

            // Filter by status=MISMATCHED
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() -> rwp.gstr2bStatusCombo().setSelectedItem("MISMATCHED"));
            waitForEdt(250);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.contains("/gst/gstr2b/reconciliation") && r.contains("status=MISMATCHED")));

            // Manual Match modal -> POST /gst/gstr2b/{entryId}/match
            h.recordedRequests.clear();
            int mismatchIdx = findRowContaining(frame.reportsExplorerTableModel(), "SUP-2B-001");
            assertTrue(mismatchIdx >= 0);
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(mismatchIdx, mismatchIdx);
                rwp.triggerStatutoryResolveOrMatch();
            });
            assertEquals("statutory.gstr2b", frame.commandRegistry().activeModalContextId().orElseThrow());
            StatutoryActionDialogs.Gstr2bManualMatchPanel matchPanel =
                (StatutoryActionDialogs.Gstr2bManualMatchPanel) frame.activeStatutoryDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                matchPanel.voucherIdField().setText(VOUCHER_1.toString());
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_M, 'm');
            });
            waitForEdt(300);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/gst/gstr2b/" + GSTR2B_ENTRY_1 + "/match")));
        } finally {
            h.close();
        }
    }

    @Test
    void gapW6Swg005_rel72ImsRealUuidBatchNoHardcodedIdBooksViewGstinLookupAndZeroAltMCollision() throws Exception {
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();
            JComponent shell = (JComponent) frame.rootPane().getContentPane().getComponent(0);

            SwingUtilities.invokeAndWait(() -> {
                rwp.activateRoute("STAT_REPORT:IMS", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            waitForEdt(300);

            // Button label must NOT advertise Alt+M (BRS collision killed!)
            assertFalse(rwp.primaryDomainActionButton().getText().contains("Alt+M"));
            assertTrue(rwp.primaryDomainActionButton().getText().contains("F10"));
            assertTrue(dumpTable(frame.reportsExplorerTableModel()).contains("IMS-SUP-101"));

            // Select BOTH real IMS invoice rows via Space -> F10 -> batch action with partial ITC reduction
            h.recordedRequests.clear();
            h.lastRequestBody.set("");
            int imsRow1 = findRowContaining(frame.reportsExplorerTableModel(), "IMS-SUP-101");
            int imsRow2 = findRowContaining(frame.reportsExplorerTableModel(), "IMS-SUP-102");
            assertTrue(imsRow1 >= 0 && imsRow2 >= 0);
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(imsRow1, imsRow1);
                assertTrue(rwp.toggleSelectHighlightedRow());
                rwp.reportTable().setRowSelectionInterval(imsRow2, imsRow2);
                assertTrue(rwp.toggleSelectHighlightedRow());
                assertEquals(List.of(IMS_INV_1, IMS_INV_2), rwp.selectedOrHighlightedImsInvoiceIds());
                fireKeyStroke(rwp, KeyStroke.getKeyStroke(KeyEvent.VK_F10, 0));
            });
            assertEquals("ims.setAction", frame.commandRegistry().activeModalContextId().orElseThrow());
            StatutoryActionDialogs.ImsActionPanel imsPanel =
                (StatutoryActionDialogs.ImsActionPanel) frame.activeStatutoryDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                imsPanel.selectAction("ACCEPT");
                imsPanel.itcReductionField().setText("1500.00");
                imsPanel.remarksField().setText("Short quantity accepted in Swing");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's');
            });
            waitForEdt(300);

            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/gst/ims/actions/batch")));
            String batchBody = h.lastRequestBody.get();
            assertTrue(batchBody.contains(IMS_INV_1.toString()), "Batch must send real UUID 1: " + batchBody);
            assertTrue(batchBody.contains(IMS_INV_2.toString()), "Batch must send real UUID 2: " + batchBody);
            assertTrue(batchBody.contains("1500.00"), "Batch must send exact itcReductionAmount: " + batchBody);
            assertFalse(batchBody.contains("IMS-INV-001"), "Hardcoded IMS-INV-001 must NEVER be sent!");

            // F9 Books View -> GET /gst/ims/books-view
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() -> fireKeyStroke(rwp, KeyStroke.getKeyStroke(KeyEvent.VK_F9, 0)));
            waitForEdt(300);
            assertEquals("BOOKS", rwp.imsViewMode());
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.contains("/gst/ims/books-view")));
            assertTrue(dumpTable(frame.reportsExplorerTableModel()).contains("BOOKS_ONLY"));

            // Shift+F9 GSTIN Lookup: test 503 MC-CONNECTOR-DISABLED air-gapped handling + 200 OK
            h.gstinLookupAirGapped.set(true);
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() ->
                fireKeyStroke(rwp, KeyStroke.getKeyStroke(KeyEvent.VK_F9, InputEvent.SHIFT_DOWN_MASK))
            );
            assertEquals("statutory.ims", frame.commandRegistry().activeModalContextId().orElseThrow());
            StatutoryActionDialogs.GstinLookupPanel lookupPanel =
                (StatutoryActionDialogs.GstinLookupPanel) frame.activeStatutoryDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                lookupPanel.gstinField().setText("29AABCU9603R1Z9");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_L, 'l');
            });
            waitForEdt(300);
            assertTrue(lookupPanel.resultLabel().getText().contains("MC-CONNECTOR-DISABLED"));

            h.gstinLookupAirGapped.set(false);
            SwingUtilities.invokeAndWait(() ->
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_L, 'l')
            );
            waitForEdt(300);
            assertTrue(lookupPanel.resultLabel().getText().contains("Acme Components Pvt Ltd"));
            SwingUtilities.invokeAndWait(() -> frame.closeModal("statutory.ims"));

            // Alt+E exports offline IMS JSON to disk
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() ->
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_E, InputEvent.ALT_DOWN_MASK))
            );
            waitForEdt(300);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/gst/ims/export-json")));
            assertTrue(Files.exists(frame.printCoordinator().lastExportedStatutoryPath().orElseThrow()));
        } finally {
            h.close();
        }
    }

    @Test
    void gapW6Swg006_gstr3bMultiRowTablesRule88AAndJsonExport() throws Exception {
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();
            JComponent shell = (JComponent) frame.rootPane().getContentPane().getComponent(0);

            SwingUtilities.invokeAndWait(() -> {
                rwp.activateRoute("STAT_REPORT:GSTR_3B", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            waitForEdt(300);

            String dump = dumpTable(frame.reportsExplorerTableModel());
            assertTrue(frame.reportsExplorerTableModel().getRowCount() >= 10, "GSTR-3B must render multi-row tables");
            assertTrue(dump.contains("3.1(a)"), "Expected Table 3.1(a)");
            assertTrue(dump.contains("3.2"), "Expected Table 3.2");
            assertTrue(dump.contains("Table 4 \u2014 Eligible ITC"), "Expected Table 4 ITC:\n" + dump);
            assertTrue(dump.contains("6.1"), "Expected Table 6.1 Rule 88A payment breakup");
            assertTrue(dump.contains("Rule 88A"));

            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() ->
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_E, InputEvent.ALT_DOWN_MASK))
            );
            waitForEdt(300);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/gst/gstr3b/export")));
            Path saved = frame.printCoordinator().lastExportedStatutoryPath().orElse(null);
            assertNotNull(saved);
            assertTrue(Files.readString(saved).contains("\"table61\""));
        } finally {
            h.close();
        }
    }

    @Test
    void gapW6Swg007_and_014_gstr9RealFiscalYearUuidAndBinaryXlsxDownloadWithoutJacksonCrash() throws Exception {
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();
            JComponent shell = (JComponent) frame.rootPane().getContentPane().getComponent(0);

            SwingUtilities.invokeAndWait(() -> {
                rwp.activateRoute("STAT_REPORT:GSTR_9", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            waitForEdt(350);

            // Must fetch real fiscalYearId UUID (NEVER "2026-27")
            assertTrue(
                h.recordedRequests.stream().anyMatch(r -> r.contains("/gst/gstr9") && r.contains("fiscalYearId=" + FY_ID)),
                "GSTR-9 must pass real fiscalYearId UUID, got: " + h.recordedRequests
            );
            assertFalse(h.recordedRequests.stream().anyMatch(r -> r.contains("fiscalYearId=2026-27")));
            String dump = dumpTable(frame.reportsExplorerTableModel());
            assertTrue(dump.contains("Table 4"));
            assertTrue(dump.contains("Table 6"));
            assertTrue(dump.contains("Variance"), "Expected GSTR-9 reconciliationVariance table");

            // Binary XLSX download (PK\003\004 header) must succeed cleanly with ZERO Jackson parse error!
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.gstr9FormatCombo().setSelectedItem("XLSX");
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_E, InputEvent.ALT_DOWN_MASK));
            });
            waitForEdt(350);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/gst/gstr9/export") && r.contains("format=XLSX")));
            Path xlsxFile = frame.printCoordinator().lastExportedStatutoryPath().orElse(null);
            assertNotNull(xlsxFile, "Binary GSTR-9 .xlsx must be saved to disk");
            assertTrue(xlsxFile.getFileName().toString().endsWith(".xlsx"));
            byte[] xlsxBytes = Files.readAllBytes(xlsxFile);
            assertTrue(xlsxBytes.length >= 4 && xlsxBytes[0] == 'P' && xlsxBytes[1] == 'K' && xlsxBytes[2] == 3 && xlsxBytes[3] == 4,
                "Expected intact ZIP/XLSX magic header");
        } finally {
            h.close();
        }
    }

    @Test
    void gapW6Swg008_einvoiceAndEwayBillRegistersLifecycleAndOfflineNicImportExport() throws Exception {
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();
            JComponent shell = (JComponent) frame.rootPane().getContentPane().getComponent(0);

            // 1. e-Invoice Register: MUST call /gst/einvoice (NEVER /gst/gstr1!)
            SwingUtilities.invokeAndWait(() -> {
                rwp.activateRoute("STAT_REPORT:EINVOICE", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            waitForEdt(300);

            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.contains("/gst/einvoice")));
            assertFalse(h.recordedRequests.stream().anyMatch(r -> r.contains("/gst/gstr1")),
                "e-Invoice Register must NEVER call /gst/gstr1");
            String einvDump = dumpTable(frame.reportsExplorerTableModel());
            assertTrue(einvDump.contains("SLS-001"));
            assertTrue(einvDump.contains("EXPIRED (>70d)"), "Expected EXPIRED (>70d) badge:\n" + einvDump);

            // Generate (F8), Cancel (Alt+X), Offline Export (Alt+E), Offline Import (Alt+O)
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(0, 0);
                fireKeyStroke(rwp, KeyStroke.getKeyStroke(KeyEvent.VK_F8, 0));
            });
            waitForEdt(300);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/gst/einvoice/" + VOUCHER_1 + "/generate") && r.contains("enforce30DayWindow=true")));

            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(0, 0);
                fireKeyStroke(rwp, KeyStroke.getKeyStroke(KeyEvent.VK_X, InputEvent.ALT_DOWN_MASK));
            });
            assertEquals("gst.einvoiceCancel", frame.commandRegistry().activeModalContextId().orElseThrow());
            SwingUtilities.invokeAndWait(() ->
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_X, 'x')
            );
            waitForEdt(300);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/gst/einvoice/" + VOUCHER_1 + "/cancel")));

            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() ->
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_E, InputEvent.ALT_DOWN_MASK))
            );
            waitForEdt(300);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/gst/einvoice/export-offline-json")));

            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() ->
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_O, InputEvent.ALT_DOWN_MASK))
            );
            assertEquals("statutory.einvoice", frame.commandRegistry().activeModalContextId().orElseThrow());
            StatutoryActionDialogs.OfflineNicImportPanel nicPanel =
                (StatutoryActionDialogs.OfflineNicImportPanel) frame.activeStatutoryDialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                nicPanel.irnOrEwbField().setText("a1b2c3d4e5f60718293a4b5c6d7e8f901234567890abcdef1234567890abcdef");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_I, 'i');
            });
            waitForEdt(300);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/gst/einvoice/import-offline")));

            // 2. e-Way Bill Register: MUST call /gst/eway-bill (NEVER /gst/gstr1!)
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() -> rwp.activateRoute("STAT_REPORT:EWAY_BILL", () -> { }));
            waitForEdt(300);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.contains("/gst/eway-bill")));
            assertFalse(h.recordedRequests.stream().anyMatch(r -> r.contains("/gst/gstr1")));
            assertTrue(dumpTable(frame.reportsExplorerTableModel()).contains("KA01AB1234"));

            // Alt+B Update Part-B -> PUT /gst/eway-bill/{id}/part-b
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(0, 0);
                fireKeyStroke(rwp, KeyStroke.getKeyStroke(KeyEvent.VK_B, InputEvent.ALT_DOWN_MASK));
            });
            assertEquals("gst.ewbPartB", frame.commandRegistry().activeModalContextId().orElseThrow());
            SwingUtilities.invokeAndWait(() ->
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_B, 'b')
            );
            waitForEdt(300);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("PUT ") && r.contains("/gst/eway-bill/" + VOUCHER_1 + "/part-b")));

            // Alt+V Extend Validity -> POST /gst/eway-bill/{id}/extend
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(0, 0);
                fireKeyStroke(rwp, KeyStroke.getKeyStroke(KeyEvent.VK_V, InputEvent.ALT_DOWN_MASK));
            });
            assertEquals("gst.ewbExtend", frame.commandRegistry().activeModalContextId().orElseThrow());
            SwingUtilities.invokeAndWait(() ->
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_E, 'e')
            );
            waitForEdt(300);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/gst/eway-bill/" + VOUCHER_1 + "/extend")));
        } finally {
            h.close();
        }
    }

    @Test
    void gapW6Swg009_and_014_tds26qTcs27eqRealUuidChallanMapValidateFvuAndRawTextFvuExport() throws Exception {
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();
            JComponent shell = (JComponent) frame.rootPane().getContentPane().getComponent(0);

            SwingUtilities.invokeAndWait(() -> {
                rwp.activateRoute("STAT_REPORT:TDS_26Q", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            waitForEdt(350);

            assertTrue(
                h.recordedRequests.stream().anyMatch(r -> r.contains("/tds/form-26q") && r.contains("fiscalYearId=" + FY_ID) && r.contains("quarter=Q1")),
                "TDS 26Q must pass real fiscalYearId UUID, got: " + h.recordedRequests
            );
            String dump26q = dumpTable(frame.reportsExplorerTableModel());
            assertTrue(dump26q.contains("ABCDE1234F"));
            assertTrue(dump26q.contains("Sec 197") || dump26q.contains("206AA") || dump26q.contains("194J"));

            // Alt+V Validate FVU 1.2 -> POST /tds/validate-fvu
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() ->
                fireKeyStroke(rwp, KeyStroke.getKeyStroke(KeyEvent.VK_V, InputEvent.ALT_DOWN_MASK))
            );
            waitForEdt(300);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/tds/validate-fvu")));
            assertTrue(frame.statusBannerLabel().getText().contains("FVU 1.2 Validation PASSED"));

            // Alt+C Challan Record & Map modal (tds.challanMap) -> POST /tds/challans + POST /tds/challans/{id}/map
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() ->
                fireKeyStroke(rwp, KeyStroke.getKeyStroke(KeyEvent.VK_C, InputEvent.ALT_DOWN_MASK))
            );
            assertEquals("tds.challanMap", frame.commandRegistry().activeModalContextId().orElseThrow());
            SwingUtilities.invokeAndWait(() ->
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_S, 's')
            );
            waitForEdt(350);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/tds/challans")));

            // Alt+E Export Raw text/plain Protean FVU 1.2 -> ZERO Jackson crash!
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() ->
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_E, InputEvent.ALT_DOWN_MASK))
            );
            waitForEdt(350);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.startsWith("POST ") && r.contains("/tds/export-fvu") && r.contains("formType=26Q")));
            Path fvuFile = frame.printCoordinator().lastExportedStatutoryPath().orElse(null);
            assertNotNull(fvuFile, "Raw FVU file must be persisted to disk");
            assertTrue(Files.readString(fvuFile).startsWith("1^FH^NS1^26Q^"));

            // TCS Form 27EQ -> real GET /tds/form-27eq
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() -> rwp.activateRoute("STAT_REPORT:TCS_27EQ", () -> { }));
            waitForEdt(300);
            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.contains("/tds/form-27eq") && r.contains("fiscalYearId=" + FY_ID)));
            assertTrue(dumpTable(frame.reportsExplorerTableModel()).contains("206C"));
        } finally {
            h.close();
        }
    }

    @Test
    void gapW6Swg010_and_011_18EntityEditLogExplorerPhysicalF12AndRecursiveNestedDiff() throws Exception {
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();

            // Verify all 18 entity types present in Explorer dropdown (ALL + 18 = 19 items, including EMPLOYEE!)
            assertEquals(18, EditLogRedlinePanel.ALL_18_EXPLORER_ENTITY_TYPES.size());
            assertTrue(EditLogRedlinePanel.ALL_18_EXPLORER_ENTITY_TYPES.contains("EMPLOYEE"));
            assertEquals(19, rwp.editLogEntityTypeCombo().getItemCount());

            // Verify DEFECT-W6-002: canonical V012 operations strictly {"ALL","CREATE","ALTER","CANCEL","DELETE","APPROVE","REJECT","MIGRATE_IN"}
            List<String> actualOps = new ArrayList<>();
            for (int i = 0; i < rwp.editLogOperationCombo().getItemCount(); i++) {
                actualOps.add(rwp.editLogOperationCombo().getItemAt(i));
            }
            assertEquals(
                List.of("ALL", "CREATE", "ALTER", "CANCEL", "DELETE", "APPROVE", "REJECT", "MIGRATE_IN"),
                actualOps,
                "Edit Log operation filter must strictly match canonical V012 enum (zero invalid 'UPDATE')"
            );

            SwingUtilities.invokeAndWait(() -> {
                rwp.activateRoute("AUDIT:EDIT_LOG", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            waitForEdt(300);

            assertTrue(h.recordedRequests.stream().anyMatch(r -> r.contains("/edit-log/explorer")));
            String dump = dumpTable(frame.reportsExplorerTableModel());
            assertTrue(dump.contains("EMPLOYEE"), "Explorer must show deleted EMPLOYEE entity across 18 types");
            assertTrue(dump.contains("DELETED"), "Explorer must show deleted entity badge");
            assertFalse(dump.contains("Original Posting"), "Fake offline seed 'Vch #1 / Original Posting' must NEVER appear");

            // Filter by entityType=EMPLOYEE & operation=APPROVE (canonical V012 enum, DEFECT-W6-002)
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() -> {
                rwp.editLogEntityTypeCombo().setSelectedItem("EMPLOYEE");
                rwp.editLogOperationCombo().setSelectedItem("APPROVE");
            });
            waitForEdt(250);
            assertTrue(h.recordedRequests.stream().anyMatch(r ->
                r.contains("/edit-log/explorer") && r.contains("entityType=EMPLOYEE") && r.contains("operation=APPROVE")));

            // Also verify operation=DELETE
            h.recordedRequests.clear();
            SwingUtilities.invokeAndWait(() -> rwp.editLogOperationCombo().setSelectedItem("DELETE"));
            waitForEdt(250);
            assertTrue(h.recordedRequests.stream().anyMatch(r ->
                r.contains("/edit-log/explorer") && r.contains("entityType=EMPLOYEE") && r.contains("operation=DELETE")));

            // Press Enter on Explorer row -> opens EditLogRedlinePanel with real entityType & entityId
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(0, 0);
                assertTrue(rwp.drillIntoSelectedRowVoucher());
            });
            waitForEdt(300);
            EditLogRedlinePanel redline = frame.activeEditLogRedlinePanel();
            assertNotNull(redline, "Enter on Edit Log Explorer row must open EditLogRedlinePanel");
            assertEquals("EMPLOYEE", redline.entityType());
            assertEquals(EMPLOYEE_1, redline.entityId());

            // Verify recursive nested JSON flattening (bankDetails.ifscCode & lines[0].amount)
            String redlineDumpAll = dumpTable(redline.diffTableModel());
            assertTrue(redlineDumpAll.contains("bankDetails.ifscCode"),
                "Recursive JSON flattener must diff nested object field bankDetails.ifscCode:\n" + redlineDumpAll);
            assertTrue(redlineDumpAll.contains("lines[0].amount"),
                "Recursive JSON flattener must diff nested array element lines[0].amount:\n" + redlineDumpAll);
            // Verify physical KeyEvent.VK_F12 directly bound on EditLogRedlinePanel toggles showAlteredOnly (true -> false -> true)!
            assertTrue(redline.isShowAlteredOnly(), "EditLogRedlinePanel defaults to Show Altered Values Only");
            int alteredOnlyRows = redline.diffTableModel().getRowCount();
            SwingUtilities.invokeAndWait(() -> {
                Action f12Action = redline.getActionMap().get("audit.toggleAlteredOnly");
                assertNotNull(f12Action, "EditLogRedlinePanel must bind physical VK_F12 -> audit.toggleAlteredOnly");
                assertEquals("audit.toggleAlteredOnly",
                    redline.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(KeyStroke.getKeyStroke(KeyEvent.VK_F12, 0)));
                f12Action.actionPerformed(new ActionEvent(redline, ActionEvent.ACTION_PERFORMED, "audit.toggleAlteredOnly"));
            });
            assertFalse(redline.isShowAlteredOnly());
            assertTrue(redline.diffTableModel().getRowCount() > alteredOnlyRows,
                "F12 showing all snapshot fields must include unchanged 'name' row");
            SwingUtilities.invokeAndWait(() -> redline.getActionMap().get("audit.toggleAlteredOnly")
                .actionPerformed(new ActionEvent(redline, ActionEvent.ACTION_PERFORMED, "audit.toggleAlteredOnly")));
            assertTrue(redline.isShowAlteredOnly());
            assertEquals(alteredOnlyRows, redline.diffTableModel().getRowCount());

            // Baseline version selector allows comparing v1 vs v2
            assertTrue(redline.baselineVersionCombo().getItemCount() >= 2);
            SwingUtilities.invokeAndWait(() -> frame.closeModal("message.details"));
        } finally {
            h.close();
        }
    }

    @Test
    void gapW6Swg012_voucherTobaccoDeclaredMrpPreviewAndCompanyTanValidationAndAltQ() throws Exception {
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            VoucherEntryPanel vep = frame.voucherEntryPanel();

            // 1. VoucherEntryPanel Declared MRP column & ORACLE-STAT-003 BigDecimal math
            assertEquals(14, vep.itemGridTableModel().getColumnCount());
            assertEquals("Declared MRP (\u20B9)", vep.itemGridTableModel().getColumnName(13));
            VoucherEntryPanel.TobaccoMrpPreview preview = VoucherEntryPanel.computeTobaccoDeemedMrpPreview(
                new BigDecimal("10.000"),
                new BigDecimal("280.00"),
                new BigDecimal("28.00"),
                new BigDecimal("12.00"),
                new BigDecimal("5.00"),
                2
            );
            assertEquals(new BigDecimal("2800.00"), preview.grossMrp());
            assertEquals(new BigDecimal("140.00"), preview.divisor());
            assertEquals(new BigDecimal("2000.00"), preview.deemedAssessableValue());
            assertEquals(new BigDecimal("560.00"), preview.gstTaxAmount());
            assertEquals(new BigDecimal("290.00"), preview.cessAmount());
            assertEquals(new BigDecimal("850.00"), preview.totalTaxAmount());

            // 2. Company TAN validation (invalid rejected, valid BLRM12345A sent)
            SwingUtilities.invokeAndWait(() -> {
                frame.openCreateCompanyView();
                frame.createCompanyTanField().setText("BADTAN12");
                long gen = frame.submitCreateCompanyAndOpenF11Features(null);
                assertEquals(-1L, gen);
                assertTrue(frame.companyFormErrorLabel().getText().contains("Invalid TAN"));
            });

            h.recordedRequests.clear();
            h.lastRequestBody.set("");
            SwingUtilities.invokeAndWait(() -> {
                frame.createCompanyCodeField().setText("100099");
                frame.createCompanyNameField().setText("Tan Test Corp Pvt Ltd");
                frame.createCompanyTanField().setText("blrm12345a");
                frame.submitCreateCompanyAndOpenF11Features(null);
            });
            waitForEdt(300);
            assertTrue(h.lastRequestBody.get().contains("\"tan\":\"BLRM12345A\""),
                "Valid uppercase TAN must be sent in CreateCompanyCommand: " + h.lastRequestBody.get());
            while (frame.commandRegistry().activeModalContextId().isPresent()) {
                SwingUtilities.invokeAndWait(() ->
                    frame.closeModal(frame.commandRegistry().activeModalContextId().get())
                );
            }

            // 3. Alt+Q on Company Selector/Alter opens EditLogRedlinePanel for COMPANY entity!
            JComponent shell = (JComponent) frame.rootPane().getContentPane().getComponent(0);
            SwingUtilities.invokeAndWait(() -> {
                frame.showView(MoneyCraftDesktopFrame.VIEW_COMPANY_SELECTOR);
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_Q, InputEvent.ALT_DOWN_MASK));
            });
            waitForEdt(300);
            assertNotNull(frame.activeEditLogRedlinePanel());
            assertEquals("COMPANY", frame.activeEditLogRedlinePanel().entityType());
            SwingUtilities.invokeAndWait(() -> frame.closeModal("message.details"));
        } finally {
            h.close();
        }
    }

    @Test
    void gapW6Swg013_gatewayMenusTopBarSmartFind10PdfSlugsZeroCollisionsAndServerAllowlistSync() throws Exception {
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            GatewayCascadeTree tree = frame.gatewayTree();

            // 1. Gateway D -> O has all 14 statutory routes & D -> V has all 5 audit routes
            tree.resetToRoot();
            assertTrue(tree.activateByMnemonic('D').drilledIntoSubmenu());
            assertTrue(tree.activateByMnemonic('O').drilledIntoSubmenu());
            Set<String> statRoutes = Set.copyOf(tree.currentItems().stream().map(GatewayCascadeTree.MenuNode::targetActionId).toList());
            assertTrue(statRoutes.containsAll(List.of(
                "STAT_REPORT:GSTR_1", "STAT_REPORT:GSTR_2B", "STAT_REPORT:GSTR_3B", "STAT_REPORT:GSTR_9",
                "STAT_REPORT:IMS", "STAT_REPORT:EINVOICE", "STAT_REPORT:EWAY_BILL", "STAT_REPORT:GST_UNCERTAIN",
                "STAT_REPORT:HSN_SUMMARY", "STAT_REPORT:TDS_26Q", "STAT_REPORT:TDS_CHALLAN",
                "STAT_REPORT:TDS_OUTSTANDINGS", "STAT_REPORT:TCS_27EQ", "STATUTORY:GST_REGISTRATIONS"
            )));

            assertTrue(tree.stepBackOnEscape());
            assertTrue(tree.activateByMnemonic('V').drilledIntoSubmenu());
            Set<String> nonSuperAdminAuditRoutes = Set.copyOf(
                tree.currentItems().stream().map(GatewayCascadeTree.MenuNode::targetActionId).toList()
            );
            assertTrue(nonSuperAdminAuditRoutes.containsAll(List.of(
                "AUDIT:EDIT_LOG", "AUDIT:HASH_CHAIN", "AUDIT:QUARANTINE", "AUDIT:OPENING_DIFF"
            )));
            assertFalse(nonSuperAdminAuditRoutes.contains("AUDIT:GOV_INTEGRATIONS"),
                "W7-SWG-009: Non-SUPER_ADMIN must not see Government & Banking Vault under D -> V");

            SwingUtilities.invokeAndWait(() -> h.coordinator.setSuperAdmin(true));
            Set<String> auditRoutes = Set.copyOf(
                tree.currentItems().stream().map(GatewayCascadeTree.MenuNode::targetActionId).toList()
            );
            assertTrue(auditRoutes.containsAll(List.of(
                "AUDIT:EDIT_LOG", "AUDIT:HASH_CHAIN", "AUDIT:QUARANTINE", "AUDIT:OPENING_DIFF", "AUDIT:GOV_INTEGRATIONS"
            )));

            // 2. Top Omni-Bar contains Wave 6 statutory & quarantine menus
            assertTrue(menuLabels(frame.topMenuByKey("DATA")).stream().anyMatch(s -> s.contains("Quarantine")));
            assertTrue(menuLabels(frame.topMenuByKey("EXCHANGE")).stream().anyMatch(s -> s.contains("GSTIN Lookup")));
            assertTrue(menuLabels(frame.topMenuByKey("IMPORT")).stream().anyMatch(s -> s.contains("GSTR-2B")));
            assertTrue(menuLabels(frame.topMenuByKey("EXPORT")).stream().anyMatch(s -> s.contains("FVU 1.2")));

            // 3. All 10 Wave 6 statutory/audit PDF slugs resolve cleanly!
            assertEquals("gstr-1", DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "STAT_REPORT:GSTR_1"));
            assertEquals("gstr-2b", DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "STAT_REPORT:GSTR_2B"));
            assertEquals("gstr-3b", DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "STAT_REPORT:GSTR_3B"));
            assertEquals("gstr-9", DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "STAT_REPORT:GSTR_9"));
            assertEquals("ims", DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "STAT_REPORT:IMS"));
            assertEquals("einvoice-register", DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "STAT_REPORT:EINVOICE"));
            assertEquals("eway-bill-register", DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "STAT_REPORT:EWAY_BILL"));
            assertEquals("tds-26q", DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "STAT_REPORT:TDS_26Q"));
            assertEquals("tcs-27eq", DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "STAT_REPORT:TCS_27EQ"));
            assertEquals("edit-log", DesktopPrintCoordinator.resolveReportPdfSlug(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "AUDIT:EDIT_LOG"));

            // 4. Zero chord collisions on BOTH shellContentPanel AND reportsWorkbenchPanel!
            JComponent shell = (JComponent) frame.rootPane().getContentPane().getComponent(0);
            assertTrue(frame.commandRegistry().findChordCollisionsInScope(collectBoundCommands(shell)).isEmpty(),
                "Expected 0 chord collisions on shellContentPanel");
            assertTrue(frame.commandRegistry().findChordCollisionsInScope(collectBoundCommands(frame.reportsWorkbenchPanel())).isEmpty(),
                "Expected 0 chord collisions on reportsWorkbenchPanel");

            // 5. Verify EVERY Wave 6 modal context & command ID exists in server UiPreferencesService allowlists!
            Path uiPrefsFile = resolveWorkspaceFile(
                "moneycraft-target/server/src/main/java/com/raster/moneycraft/foundation/preferences/UiPreferencesService.java"
            );
            String serverSource = Files.readString(uiPrefsFile, StandardCharsets.UTF_8);
            Set<String> serverContexts = extractQuotedStrings(serverSource, "ADMITTED_KEYBOARD_CONTEXTS");
            Set<String> serverCommands = extractQuotedStrings(serverSource, "ADMITTED_KEYBOARD_COMMANDS");
            List<String> wave6Contexts = List.of(
                "gst.uncertainResolve", "gst.imsBatchAction", "gst.gstr2bImport", "gst.einvoiceCancel",
                "gst.ewbPartB", "gst.ewbExtend", "tds.challanMap", "audit.quarantineConfirm",
                "statutory.gstr1", "statutory.gstr2b", "statutory.gstr3b", "statutory.gstr9",
                "statutory.ims", "statutory.einvoice", "statutory.ewayBill", "statutory.tds26q",
                "statutory.tcs27eq", "statutory.editLogExplorer", "statutory.auditChain",
                "ims.setAction", "ims.remarks", "audit.editLog", "admin.quarantineRecover"
            );
            for (String ctx : wave6Contexts) {
                assertTrue(serverContexts.contains(ctx), "Context missing from server UiPreferencesService: " + ctx);
            }
            List<String> wave6Commands = List.of(
                "ims.accept", "ims.reject", "ims.pending", "ims.noAction", "ims.itcReduction", "ims.remarks",
                "ims.defaultView", "ims.reconView", "ims.actionView", "ims.booksView", "ims.gstinLookup",
                "ims.batchAction", "ims.setAction", "gst.resolveUncertain", "gst.acceptConflict",
                "gst.exportJson", "gst.importJson", "gst.gstr2bReconcile", "gst.gstr2bManualMatch",
                "gst.einvoiceGenerate", "gst.einvoiceCancel", "gst.einvoiceImportOffline",
                "gst.ewbPartB", "gst.ewbExtend", "gst.ewbCancel", "tds.validateFvu", "tds.exportFvu",
                "tds.recordChallan", "tds.mapChallan", "audit.verifyChain", "audit.toggleAlteredOnly",
                "audit.quarantineEnter", "audit.quarantineRecover"
            );
            for (String cmd : wave6Commands) {
                assertTrue(serverCommands.contains(cmd), "Command missing from server UiPreferencesService: " + cmd);
                assertTrue(frame.commandRegistry().commands().containsKey(cmd),
                    "Wave 6 command missing from DesktopCommandRegistry: " + cmd);
            }
        } finally {
            h.close();
        }
    }

    // =========================================================================
    // Test Harness & Loopback Server Implementing Locked Wave 6 Contracts
    // =========================================================================

    private final class TestHarness {
        final HttpServer server;
        final DesktopSessionCoordinator coordinator;
        final MoneyCraftDesktopFrame frame;
        final List<String> recordedRequests = new CopyOnWriteArrayList<>();
        final AtomicReference<String> lastRequestBody = new AtomicReference<>("");
        final AtomicBoolean auditChainTampered = new AtomicBoolean(false);
        final AtomicBoolean gstinLookupAirGapped = new AtomicBoolean(false);
        final AtomicBoolean return503QuarantineOnNextWrite = new AtomicBoolean(false);

        TestHarness() throws Exception {
            this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            this.server.createContext("/api/v1/", exchange -> {
                String method = exchange.getRequestMethod();
                String rawPath = exchange.getRequestURI().getPath();
                String query = exchange.getRequestURI().getRawQuery();
                String fullUrl = method + " " + rawPath + (query != null ? "?" + query : "");
                recordedRequests.add(fullUrl);
                String reqBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                if (!reqBody.isBlank()) {
                    lastRequestBody.set(reqBody);
                }

                if (return503QuarantineOnNextWrite.getAndSet(false) && !"GET".equals(method)) {
                    sendProblem(exchange, 503, "MC-SYSTEM-QUARANTINED", "Authority database is in QUARANTINE mode");
                    return;
                }
                if (rawPath.endsWith("/gst/gstin-lookup") && gstinLookupAirGapped.get()) {
                    sendProblem(exchange, 503, "MC-CONNECTOR-DISABLED", "Outbound GSTIN Lookup connector is disabled in air-gapped mode");
                    return;
                }
                if (rawPath.endsWith("/gst/gstr9/export") && query != null && query.contains("format=XLSX")) {
                    byte[] xlsx = new byte[]{'P', 'K', 3, 4, 20, 0, 0, 0, 8, 0, 1, 2, 3, 4};
                    exchange.getResponseHeaders().add("Content-Type",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
                    exchange.sendResponseHeaders(200, xlsx.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(xlsx);
                    }
                    return;
                }
                if (rawPath.endsWith("/tds/export-fvu")) {
                    byte[] fvu = "1^FH^NS1^26Q^BLRM12345A^2026-27^Q1\n2^BH^1^1^10000.00\n".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "text/plain; charset=utf-8");
                    exchange.sendResponseHeaders(200, fvu.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(fvu);
                    }
                    return;
                }

                String json = routeJson(method, rawPath, query);
                byte[] out = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.getResponseHeaders().add("ETag", "\"v2\"");
                exchange.sendResponseHeaders(200, out.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(out);
                }
            });
            this.server.start();

            URI origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            ContextEpochGuard epochGuard = new ContextEpochGuard();
            byte[] key = new byte[32];
            new SecureRandom().nextBytes(key);
            DesktopCommandRegistry registry = new DesktopCommandRegistry();
            DesktopPreferencesManager prefs = new DesktopPreferencesManager(
                origin, tempDir.resolve("prefs-" + UUID.randomUUID()),
                "mc-swing-default-en-gb", registry, () -> false
            );
            this.frame = new MoneyCraftDesktopFrame(
                new BrandSwingTheme(),
                registry,
                new PrintAttemptLedger(tempDir.resolve("ledger-" + UUID.randomUUID() + ".enc"), key),
                new ScaleAndBarcodeCaptureManager(registry),
                prefs,
                new ContextualHelpCatalog(),
                epochGuard,
                null
            );
            AdmittedNativeIssuerProfile issuerProfile = HostNativeIssuerFactory.forHostOrigin(origin, true);
            InMemoryAccessTokenHolder tokenHolder = new InMemoryAccessTokenHolder();
            tokenHolder.storeInMemory(
                origin, origin.toString(), issuerProfile.clientId(),
                "operator-wave6", "mc_nat_at_wave6", "id_token_wave6", Instant.now().plusSeconds(3600)
            );
            PlatformSecretStoreCredentialVault vault = new PlatformSecretStoreCredentialVault(
                origin, issuerProfile.clientId(), "wave6-test", tokenHolder,
                new PlatformSecretStoreCredentialVault.UnavailableOsSecretBackend(
                    PlatformSecretStoreCredentialVault.PlatformKind.MACOS_KEYCHAIN
                ),
                true
            );
            DesktopApiClient apiClient = new DesktopApiClient(
                DesktopClientConfig.loopbackTestConfig(origin),
                () -> tokenHolder.accessTokenForOrigin(origin)
            );
            this.coordinator = new DesktopSessionCoordinator(
                apiClient,
                new NativePkceAuthClient(vault, uri -> { }),
                issuerProfile,
                epochGuard,
                prefs,
                registry
            );
            CompanyDto activeCompany = new CompanyDto(
                COMPANY_ID, "100001", "MoneyCraft Wave 6 Corp", "MoneyCraft Wave 6 Corp",
                "Bengaluru", "IN", "29", "Karnataka", "560001", null, null, null,
                "AABCU9603R", null, "INR", "\u20B9", 2,
                LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 1), null,
                1L, true, true, CreateCompanyCommand.Features.defaults(), "BLRM12345A"
            );
            this.coordinator.selectCompany(activeCompany, "\"v1\"");
            this.frame.printCoordinator().setExportTargetResolver(name -> tempDir.resolve("exports").resolve(name));
            this.frame.attachSessionCoordinator(coordinator);
            this.frame.populateCompanies(List.of(activeCompany));
            this.frame.activateSelectedCompany(activeCompany);
        }

        private String routeJson(String method, String path, String query) {
            if (path.endsWith("/system/status")) {
                return "{\"status\":\"UP\",\"securityState\":\"" + (auditChainTampered.get() ? "QUARANTINED" : "NORMAL") + "\"}";
            }
            if (path.endsWith("/fiscal-years")) {
                return """
                    [{"id":"%s","code":"FY2026-27","displayLabel":"FY 2026-27",
                      "startDate":"2026-04-01","endDate":"2027-03-31","closed":false,"state":"OPEN","versionNo":1}]
                    """.formatted(FY_ID);
            }
            if (path.endsWith("/gst/registrations")) {
                return """
                    [{"id":"%s","registrationName":"KA Primary","gstin":"29AABCU9603R1Z9","stateCode":"29",
                      "stateName":"Karnataka","registrationType":"REGULAR","effectiveFrom":"2026-04-01",
                      "periodicity":"MONTHLY","isDefault":true,"active":true,"versionNo":1}]
                    """.formatted(GST_REG_ID);
            }
            if (path.endsWith("/companies") && "POST".equals(method)) {
                return """
                    {"id":"%s","code":"100099","legalName":"Tan Test Corp Pvt Ltd","mailingName":"Tan Test Corp Pvt Ltd",
                     "countryCode":"IN","stateCode":"29","stateName":"Karnataka","tan":"BLRM12345A",
                     "baseCurrencyCode":"INR","currencySymbol":"\\u20B9","currencyScale":2,
                     "financialYearFrom":"2026-04-01","booksBeginningFrom":"2026-04-01","versionNo":1}
                    """.formatted(UUID.randomUUID());
            }
            if (path.endsWith("/vouchers/" + VOUCHER_1)) {
                return """
                    {"id":"%s","voucherNumber":"INV-B2B-001","voucherDate":"2026-04-12","voucherTypeName":"Sales",
                     "entryMode":"ITEM_INVOICE","status":"POSTED","narration":"B2B Sale","versionNo":1,"entries":[]}
                    """.formatted(VOUCHER_1);
            }
            if (path.endsWith("/gst/gstr1/export")) {
                return "{\"gstin\":\"29AABCU9603R1Z9\",\"fp\":\"042026\",\"b2b\":[{\"inv\":[{\"inum\":\"INV-B2B-001\"}]}]}";
            }
            if (path.endsWith("/gst/gstr1")) {
                return """
                    {"gstin":"29AABCU9603R1Z9","fromDate":"2026-04-01","toDate":"2026-04-30",
                     "b2b":[{"voucherId":"%s","invoiceNumber":"INV-B2B-001","invoiceDate":"2026-04-12",
                       "partyName":"Acme Ltd","partyGstin":"27AABCU9603R1ZN","placeOfSupply":"27",
                       "gstRatePct":"18.00","taxableValue":"100000.00","igstAmount":"18000.00",
                       "cgstAmount":"0.00","sgstAmount":"0.00","cessAmount":"0.00","invoiceValue":"118000.00"}],
                     "b2cl":[{"voucherId":"%s","invoiceNumber":"INV-B2CL-002","invoiceDate":"2026-04-14",
                       "placeOfSupply":"27","gstRatePct":"18.00","taxableValue":"300000.00","igstAmount":"54000.00",
                       "cessAmount":"0.00","invoiceValue":"354000.00"}],
                     "b2cs":[{"supplyType":"INTRA_STATE","placeOfSupply":"29","gstRatePct":"18.00",
                       "taxableValue":"25000.00","igstAmount":"0.00","cgstAmount":"2250.00","sgstAmount":"2250.00","cessAmount":"0.00"}],
                     "cdnr":[{"voucherId":"%s","noteNumber":"CN-001","noteDate":"2026-04-15","noteType":"C",
                       "partyName":"Acme Ltd","partyGstin":"27AABCU9603R1ZN","originalInvoiceNumber":"INV-B2B-001",
                       "taxableValue":"5000.00","igstAmount":"900.00","cgstAmount":"0.00","sgstAmount":"0.00","cessAmount":"0.00","noteValue":"5900.00"}],
                     "cdnur":[],
                     "exp":[{"voucherId":"%s","invoiceNumber":"EXP-001","invoiceDate":"2026-04-18","exportType":"WOPAY",
                       "portCode":"INMAA1","shippingBillNo":"SB-991","taxableValue":"80000.00","igstAmount":"0.00","cessAmount":"0.00","invoiceValue":"80000.00"}],
                     "hsnB2b":[{"hsnSacCode":"8471","description":"Servers","uqc":"NOS","totalQuantity":"2.000",
                       "gstRatePct":"18.00","taxableValue":"100000.00","igstAmount":"18000.00","cgstAmount":"0.00","sgstAmount":"0.00","cessAmount":"0.00","totalValue":"118000.00"}],
                     "hsnB2c":[{"hsnSacCode":"8471","description":"Servers","uqc":"NOS","totalQuantity":"1.000",
                       "gstRatePct":"18.00","taxableValue":"25000.00","igstAmount":"0.00","cgstAmount":"2250.00","sgstAmount":"2250.00","cessAmount":"0.00","totalValue":"29500.00"}],
                     "documentSummary":[{"documentNature":"Sales Invoices","serialFrom":"INV-001","serialTo":"INV-010","totalCount":10,"cancelledCount":1,"netIssuedCount":9}],
                     "at":[],"atadj":[],"exempt":[],
                     "uncertainCount":1,"totalTaxableValue":"510000.00","totalTaxAmount":"77400.00","totalInvoiceValue":"587400.00"}
                    """.formatted(VOUCHER_1, VOUCHER_2, VOUCHER_1, VOUCHER_1);
            }
            if (path.endsWith("/gst/uncertain-transactions")) {
                return """
                    [{"voucherId":"%s","voucherNumber":"SLS-ERR-02","voucherDate":"2026-04-19",
                      "partyName":"Bad GSTIN Trader","partyGstin":"INVALID","exceptionCode":"INVALID_GSTIN",
                      "reason":"Party GSTIN checksum failed","taxableValue":"12000.00","taxAmount":"2160.00","resolved":false}]
                    """.formatted(VOUCHER_2);
            }
            if (path.contains("/gst/uncertain-transactions/") && (path.endsWith("/resolve") || path.endsWith("/accept-conflict"))) {
                return """
                    {"voucherId":"%s","voucherNumber":"SLS-ERR-02","voucherDate":"2026-04-19",
                     "partyName":"Bad GSTIN Trader","partyGstin":"27AABCU9603R1ZN","exceptionCode":"INVALID_GSTIN",
                     "reason":"Resolved","taxableValue":"12000.00","taxAmount":"2160.00","resolved":true}
                    """.formatted(VOUCHER_2);
            }
            if (path.endsWith("/gst/gstr2b/import") || path.endsWith("/gst/gstr2b/reconciliation")) {
                return """
                    {"returnPeriod":"042026","tolerance":"1.00",
                     "summary":{"matchedCount":1,"mismatchedCount":1,"onlyIn2bCount":0,"onlyInBooksCount":0,
                       "totalPortalTaxable":"50000.00","totalPortalItc":"9000.00","totalBooksTaxable":"49500.00","totalBooksItc":"8910.00"},
                     "rows":[{"id":"%s","returnPeriod":"042026","supplierGstin":"27AABCU9603R1ZN","supplierName":"Acme Supplier",
                       "invoiceNumber":"SUP-2B-001","invoiceDate":"2026-04-10","portalTaxableValue":"50000.00",
                       "portalIgst":"9000.00","portalCgst":"0.00","portalSgst":"0.00","portalCess":"0.00",
                       "booksTaxableValue":"49500.00","booksTotalItc":"8910.00","matchStatus":"MISMATCHED",
                       "taxDifference":"90.00","itcAvailability":"Y"}]}
                    """.formatted(GSTR2B_ENTRY_1);
            }
            if (path.contains("/gst/gstr2b/") && path.endsWith("/match")) {
                return """
                    {"id":"%s","invoiceNumber":"SUP-2B-001","reconciliationStatus":"MATCHED","matchedVoucherId":"%s"}
                    """.formatted(GSTR2B_ENTRY_1, VOUCHER_1);
            }
            if (path.endsWith("/gst/ims/invoices")) {
                return """
                    [{"id":"%s","supplierGstin":"27AABCU9603R1ZN","supplierName":"Supplier Alpha",
                      "invoiceNumber":"IMS-SUP-101","invoiceDate":"2026-04-05","docType":"INVOICE","imsSection":"B2B",
                      "returnPeriod":"042026","taxableValue":"40000.00","igstAmount":"7200.00","cgstAmount":"0.00",
                      "sgstAmount":"0.00","cessAmount":"0.00","action":"NO_ACTION","reconciliationStatus":"MATCHED",
                      "matchedVoucherId":"%s","matchedVoucherNumber":"PUR-101","itcReductionAmount":"0.00"},
                     {"id":"%s","supplierGstin":"27AABCU9603R1ZN","supplierName":"Supplier Beta",
                      "invoiceNumber":"IMS-SUP-102","invoiceDate":"2026-04-07","docType":"INVOICE","imsSection":"B2B",
                      "returnPeriod":"042026","taxableValue":"20000.00","igstAmount":"3600.00","cgstAmount":"0.00",
                      "sgstAmount":"0.00","cessAmount":"0.00","action":"NO_ACTION","reconciliationStatus":"ONLY_IN_IMS",
                      "itcReductionAmount":"0.00"}]
                    """.formatted(IMS_INV_1, VOUCHER_1, IMS_INV_2);
            }
            if (path.endsWith("/gst/ims/books-view")) {
                return """
                    [{"voucherId":"%s","voucherNumber":"PUR-BOOK-99","voucherDate":"2026-04-08",
                      "supplierName":"Local Unfiled Vendor","supplierGstin":"29AABCU9603R1Z9",
                      "taxableValue":"15000.00","totalTaxAmount":"2700.00","status":"BOOKS_ONLY"}]
                    """.formatted(VOUCHER_2);
            }
            if (path.endsWith("/gst/ims/actions/batch")) {
                return "{\"processedCount\":2,\"action\":\"ACCEPT\",\"effectiveItcDelta\":\"9300.00\",\"updatedInvoices\":[]}";
            }
            if (path.endsWith("/gst/ims/export-json")) {
                return "{\"returnPeriod\":\"042026\",\"actions\":[{\"invoiceNumber\":\"IMS-SUP-101\",\"action\":\"ACCEPT\"}]}";
            }
            if (path.endsWith("/gst/gstin-lookup")) {
                return "{\"gstin\":\"29AABCU9603R1Z9\",\"legalName\":\"Acme Components Pvt Ltd\",\"tradeName\":\"Acme\",\"status\":\"Active\",\"stateCode\":\"29\",\"source\":\"LOCAL_CACHE\"}";
            }
            if (path.endsWith("/gst/gstr3b/export")) {
                return "{\"ret_period\":\"042026\",\"table61\":{\"igstOffset\":\"18000.00\",\"cashPayable\":\"4500.00\"}}";
            }
            if (path.endsWith("/gst/gstr3b")) {
                return """
                    {"returnPeriod":"042026","fromDate":"2026-04-01","toDate":"2026-04-30",
                     "table31aTaxable":"100000.00","table31aIgst":"18000.00","table31aCgst":"0.00","table31aSgst":"0.00","table31aCess":"0.00",
                     "table31bTaxable":"80000.00","table31bIgst":"0.00",
                     "table31cTaxable":"0.00","table31dTaxable":"10000.00","table31dIgst":"1800.00",
                     "table31eTaxable":"0.00",
                     "table32InterStateUnregistered":[{"placeOfSupply":"27","taxableValue":"300000.00","igstAmount":"54000.00"}],
                     "table4aIgst":"10000.00","table4aCgst":"2000.00","table4aSgst":"2000.00","table4aCess":"0.00",
                     "table4bReversedIgst":"500.00","table4bReversedCgst":"0.00","table4bReversedSgst":"0.00","table4bReversedCess":"0.00",
                     "table4cNetItcIgst":"9500.00","table4cNetItcCgst":"2000.00","table4cNetItcSgst":"2000.00","table4cNetItcCess":"0.00",
                     "table4dIneligibleIgst":"0.00",
                     "table5ExemptSupplies":[{"nature":"Nil Rated","interStateAmount":"0.00","intraStateAmount":"5000.00"}],
                     "table61PaymentBreakup":[
                       {"taxHead":"IGST","taxPayable":"18000.00","paidThroughIgstItc":"9500.00","paidThroughCgstItc":"0.00",
                        "paidThroughSgstItc":"0.00","paidInCash":"8500.00","rule88aApplied":true}]}
                    """;
            }
            if (path.endsWith("/gst/gstr9")) {
                return """
                    {"fiscalYearId":"%s","fiscalYearCode":"FY2026-27","gstin":"29AABCU9603R1Z9",
                     "table4OutwardTaxable":[{"tableCode":"Table 4A","description":"B2C Supplies","taxableValue":"120000.00","igst":"0.00","cgst":"10800.00","sgst":"10800.00","cess":"0.00"}],
                     "table5OutwardExempt":[],
                     "table6ItcAvailed":[{"tableCode":"Table 6B","description":"Inward Supplies","taxableValue":"80000.00","igst":"14400.00","cgst":"0.00","sgst":"0.00","cess":"0.00"}],
                     "table7ItcReversed":[],"table8OtherItc":[],"table9TaxPaid":[],"table10To13PriorYear":[],
                     "table14DifferentialTax":[],"table15DemandsRefunds":[],"table16CompositionDeemed":[],
                     "table17HsnOutward":[],"table18HsnInward":[],
                     "reconciliationVariance":[{"metric":"Outward Taxable Turnover","gstr1Or2bAmount":"120000.00","gstr3bAmount":"120000.00","booksAmount":"120000.00","variance":"0.00"}]}
                    """.formatted(FY_ID);
            }
            if (path.endsWith("/gst/einvoice")) {
                return """
                    [{"voucherId":"%s","voucherNumber":"SLS-001","voucherDate":"2026-04-12","docType":"INV",
                      "partyName":"Acme Ltd","partyGstin":"27AABCU9603R1ZN","invoiceValue":"118000.00",
                      "irnStatus":"PENDING","within30DayWindow":true,"ageDays":5,"daysRemainingIn30DayWindow":25,"windowStatus":"WITHIN_WINDOW"},
                     {"voucherId":"%s","voucherNumber":"SLS-OLD-02","voucherDate":"2026-02-01","docType":"INV",
                      "partyName":"Old Party","partyGstin":"27AABCU9603R1ZN","invoiceValue":"50000.00",
                      "irnStatus":"PENDING","within30DayWindow":false,"ageDays":70,"daysRemainingIn30DayWindow":0,"windowStatus":"EXPIRED"}]
                    """.formatted(VOUCHER_1, VOUCHER_2);
            }
            if (path.contains("/gst/einvoice/") && (path.endsWith("/generate") || path.endsWith("/cancel"))) {
                return """
                    {"id":"%s","voucherId":"%s","voucherNumber":"SLS-001","status":"GENERATED",
                     "irn":"a1b2c3d4e5f60718293a4b5c6d7e8f901234567890abcdef1234567890abcdef","ackNo":"11202600001"}
                    """.formatted(UUID.randomUUID(), VOUCHER_1);
            }
            if (path.endsWith("/gst/einvoice/export-offline-json")) {
                return "[{\"Version\":\"1.1\",\"DocDtls\":{\"No\":\"SLS-001\"}}]";
            }
            if (path.endsWith("/gst/einvoice/import-offline")) {
                return "[{\"voucherId\":\"" + VOUCHER_1 + "\",\"status\":\"GENERATED\",\"irn\":\"a1b2c3d4\"}]";
            }
            if (path.endsWith("/gst/eway-bill")) {
                return """
                    [{"voucherId":"%s","voucherNumber":"SLS-001","voucherDate":"2026-04-12",
                      "partyName":"Acme Ltd","partyGstin":"27AABCU9603R1ZN","ewbNo":"391009123456",
                      "status":"GENERATED","vehicleNo":"KA01AB1234","transportMode":"ROAD","distanceKm":350,
                      "invoiceValue":"118000.00"}]
                    """.formatted(VOUCHER_1);
            }
            if (path.contains("/gst/eway-bill/") && (path.endsWith("/part-b") || path.endsWith("/extend") || path.endsWith("/generate") || path.endsWith("/cancel"))) {
                return "{\"voucherId\":\"" + VOUCHER_1 + "\",\"ewbNo\":\"391009123456\",\"status\":\"GENERATED\"}";
            }
            if (path.endsWith("/tds/form-26q")) {
                return """
                    {"fiscalYearId":"%s","quarter":"Q1","formType":"26Q","companyTan":"BLRM12345A",
                     "totalAmountPaid":"200000.00","totalTdsDeducted":"20000.00","totalTdsDeposited":"20000.00",
                     "deductions":[{"id":"%s","voucherId":"%s","voucherNumber":"PUR-94J-01","voucherDate":"2026-04-15",
                       "deducteeName":"Legal Counsel LLP","deducteePan":"ABCDE1234F","sectionCode":"194J",
                       "amountPaid":"200000.00","appliedRatePct":"10.00","tdsAmount":"20000.00","netTdsAmount":"20000.00",
                       "lowerDeductionCertificateNo":"197-CERT-99","higherRate206aa":false,"status":"UNPAID"}],
                     "challans":[{"id":"%s","bsrCode":"0510001","challanSerialNo":"00123","depositDate":"2026-05-07",
                       "quarter":"Q1","sectionCode":"194J","totalAmount":"20000.00","mappedCount":1}]}
                    """.formatted(FY_ID, TDS_DED_1, VOUCHER_1, TDS_CHALLAN_1);
            }
            if (path.endsWith("/tds/form-27eq")) {
                return """
                    {"fiscalYearId":"%s","quarter":"Q1","formType":"27EQ","companyTan":"BLRM12345A",
                     "totalAmountPaid":"500000.00","totalTdsDeducted":"5000.00","totalTdsDeposited":"5000.00",
                     "deductions":[{"id":"%s","voucherId":"%s","voucherNumber":"SLS-TCS-01","voucherDate":"2026-04-20",
                       "deducteeName":"Scrap Buyer Co","deducteePan":"PQRST5678K","sectionCode":"206C",
                       "amountPaid":"500000.00","appliedRatePct":"1.00","tdsAmount":"5000.00","netTdsAmount":"5000.00","status":"PAID"}],
                     "challans":[]}
                    """.formatted(FY_ID, TDS_DED_1, VOUCHER_1);
            }
            if (path.endsWith("/tds/validate-fvu")) {
                return "{\"valid\":true,\"formType\":\"26Q\",\"quarter\":\"Q1\",\"errors\":[],\"warnings\":[]}";
            }
            if (path.endsWith("/tds/challans") && "POST".equals(method)) {
                return "{\"id\":\"" + TDS_CHALLAN_1 + "\",\"bsrCode\":\"0510001\",\"challanSerialNo\":\"00123\",\"quarter\":\"Q1\",\"totalAmount\":\"20000.00\"}";
            }
            if (path.contains("/tds/challans/") && path.endsWith("/map")) {
                return "{\"id\":\"" + TDS_CHALLAN_1 + "\",\"bsrCode\":\"0510001\",\"challanSerialNo\":\"00123\",\"mappedCount\":1}";
            }
            if (path.endsWith("/edit-log/explorer")) {
                return """
                    {"items":[{"entityType":"EMPLOYEE","entityId":"%s","entityLabel":"EMP-042 Priya Nair",
                      "latestVersionNo":2,"latestAlterId":18,"latestOperation":"DELETE","cancelled":false,"deleted":true,
                      "actorName":"hr_admin","changedAt":"2026-04-21T11:30:00Z","summary":"Soft deleted employee"}],
                     "totalReturned":1,"nextCursor":null,"hasMore":false}
                    """.formatted(EMPLOYEE_1);
            }
            if (path.contains("/edit-log/") && path.endsWith("/versions")) {
                return """
                    [{"id":"%s","entityType":"EMPLOYEE","entityId":"%s","versionNo":1,"alterId":17,"operation":"CREATE",
                      "actorUsername":"hr_admin","occurredAt":"2026-04-01T09:00:00Z",
                      "canonicalSnapshot":{"name":"Priya Nair","bankDetails":{"ifscCode":"HDFC0000001"},"lines":[{"amount":"50000.00"}]}},
                     {"id":"%s","entityType":"EMPLOYEE","entityId":"%s","versionNo":2,"alterId":18,"operation":"UPDATE",
                      "actorUsername":"hr_admin","occurredAt":"2026-04-21T11:30:00Z",
                      "canonicalSnapshot":{"name":"Priya Nair","bankDetails":{"ifscCode":"ICIC0000999"},"lines":[{"amount":"62500.00"}]}}]
                    """.formatted(UUID.randomUUID(), EMPLOYEE_1, UUID.randomUUID(), EMPLOYEE_1);
            }
            if (path.endsWith("/admin/audit/verify")) {
                if (auditChainTampered.get()) {
                    return """
                        {"verified":false,"totalEventsChecked":42,"checkedEventCount":42,
                         "failureSequenceNo":42,"failureDetail":"HASH_MISMATCH at sequence 42",
                         "quarantined":true,"quarantineReason":"HASH_CHAIN_BROKEN"}
                        """;
                }
                return """
                    {"verified":true,"totalEventsChecked":42,"checkedEventCount":42,
                     "tailHashSha256":"0123456789abcdef","quarantined":false,"quarantineReason":null}
                    """;
            }
            if (path.endsWith("/admin/audit/events")) {
                return """
                    {"events":[{"sequenceNo":42,"eventType":"VOUCHER_POSTED","entityType":"VOUCHER",
                      "actorName":"accountant","occurredAt":"2026-04-20T12:00:00Z",
                      "eventHashSha256":"deadbeef12345678","previousHashSha256":"0011223344556677",
                      "chainLinkValid":false,"summary":"HASH_MISMATCH detected during verify"}],
                     "totalReturned":1,"quarantined":%s}
                    """.formatted(auditChainTampered.get());
            }
            if (path.endsWith("/admin/quarantine/enter")) {
                auditChainTampered.set(true);
                return "{\"status\":\"UP\",\"securityState\":\"QUARANTINED\",\"quarantineReason\":\"Manual quarantine\"}";
            }
            if (path.endsWith("/auth/step-up/password")) {
                return "{\"stepUpIntentId\":\"88000000-0000-4000-8000-000000000099\",\"action\":\"QUARANTINE_RECOVER\","
                    + "\"targetProfileId\":null,\"targetResourceRef\":\"INSTALLATION\",\"expiresAt\":\"2026-12-04T15:00:00Z\"}";
            }
            if (path.endsWith("/admin/quarantine/recover")) {
                auditChainTampered.set(false);
                return "{\"status\":\"UP\",\"securityState\":\"NORMAL\"}";
            }
            return "{}";
        }

        private void sendProblem(
            com.sun.net.httpserver.HttpExchange exchange,
            int status,
            String errorCode,
            String detail
        ) throws IOException {
            String body = "{\"title\":\"" + errorCode + "\",\"status\":" + status
                + ",\"errorCode\":\"" + errorCode + "\",\"detail\":\"" + detail + "\"}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/problem+json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }

        void close() {
            server.stop(0);
        }
    }

    private TestHarness startHarness() throws Exception {
        return new TestHarness();
    }

    private static void waitForEdt(long millis) throws Exception {
        Thread.sleep(millis);
        SwingUtilities.invokeAndWait(() -> { });
    }

    private static String dumpTable(javax.swing.table.DefaultTableModel model) {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < model.getRowCount(); r++) {
            for (int c = 0; c < model.getColumnCount(); c++) {
                sb.append(model.getValueAt(r, c)).append(" | ");
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static int findRowContaining(javax.swing.table.DefaultTableModel model, String needle) {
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

    private static List<String> menuLabels(javax.swing.JMenu menu) {
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < menu.getItemCount(); i++) {
            javax.swing.JMenuItem item = menu.getItem(i);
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

    private static void pressModalChar(MoneyCraftDesktopFrame frame, long generation, int keyCode, char keyChar) {
        KeyEvent pressed = new KeyEvent(
            frame.rootPane(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, keyCode, keyChar
        );
        KeyEvent released = new KeyEvent(
            frame.rootPane(), KeyEvent.KEY_RELEASED, System.currentTimeMillis() + 1, 0, keyCode, keyChar
        );
        frame.dispatchKeyToActiveModal(pressed, frame.rootPane(), false, generation);
        frame.dispatchKeyToActiveModal(released, frame.rootPane(), false, generation);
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
