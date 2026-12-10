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
import com.raster.moneycraft.desktop.client.VersionedResponse;
import com.raster.moneycraft.desktop.client.dto.CompanyDto;
import com.raster.moneycraft.desktop.client.dto.Wave8AdminDataOpsDtos;
import com.raster.moneycraft.desktop.client.dto.Wave8MigrationExchangeDtos;
import com.raster.moneycraft.desktop.device.PrintAttemptLedger;
import com.raster.moneycraft.desktop.device.ScaleAndBarcodeCaptureManager;
import com.raster.moneycraft.desktop.help.ContextualHelpCatalog;
import com.raster.moneycraft.desktop.keyboard.DesktopCommandRegistry;
import com.raster.moneycraft.desktop.preferences.DesktopPreferencesManager;
import com.sun.net.httpserver.HttpServer;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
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
import javax.swing.InputMap;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.table.TableModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * End-to-end Wave 8 Java 25 Swing Desktop parity proof suite covering ALL 8 Wave 8 desktop gaps
 * ({@code W8-SWG-001}..{@code W8-SWG-008}) headlessly against a live loopback HTTP server
 * implementing the locked Wave 8 Spring Boot 4.1 API contracts.
 */
class Wave8SwingMigrationExchangeExtAdminParityTest {

    private static final UUID COMPANY_ID = UUID.fromString("5eeb242a-976c-44e3-898e-0423c32b464c");
    private static final UUID MIG_JOB_1 = UUID.fromString("81000000-0000-4000-8000-000000000001");
    private static final UUID MIG_JOB_2 = UUID.fromString("81000000-0000-4000-8000-000000000002");
    private static final UUID SHEET_BATCH_1 = UUID.fromString("82000000-0000-4000-8000-000000000001");
    private static final UUID SHEET_TMPL_1 = UUID.fromString("82000000-0000-4000-8000-000000000011");
    private static final UUID SYNC_RULE_1 = UUID.fromString("83000000-0000-4000-8000-000000000001");
    private static final UUID CUSTOM_FIELD_1 = UUID.fromString("84000000-0000-4000-8000-000000000001");
    private static final UUID EXT_PKG_1 = UUID.fromString("84000000-0000-4000-8000-000000000011");
    private static final UUID TDL_PROJ_1 = UUID.fromString("84000000-0000-4000-8000-000000000021");
    private static final UUID PRINCIPAL_1 = UUID.fromString("85000000-0000-4000-8000-000000000001");
    private static final UUID SERVICE_KEY_1 = UUID.fromString("85000000-0000-4000-8000-000000000011");
    private static final UUID PASSKEY_1 = UUID.fromString("85000000-0000-4000-8000-000000000021");
    private static final UUID OIDC_ISSUER_1 = UUID.fromString("85000000-0000-4000-8000-000000000031");
    private static final UUID OIDC_LINK_1 = UUID.fromString("85000000-0000-4000-8000-000000000032");
    private static final UUID TOTP_FACTOR_1 = UUID.fromString("85000000-0000-4000-8000-000000000041");
    private static final UUID FY_ID_1 = UUID.fromString("86000000-0000-4000-8000-000000000001");
    private static final UUID PERIOD_ID_1 = UUID.fromString("86000000-0000-4000-8000-000000000011");
    private static final UUID BACKUP_ID_1 = UUID.fromString("87000000-0000-4000-8000-000000000001");
    private static final UUID SPLIT_JOB_1 = UUID.fromString("87000000-0000-4000-8000-000000000011");
    private static final UUID STEP_UP_INTENT_1 = UUID.fromString("88000000-0000-4000-8000-000000000001");

    @TempDir
    Path tempDir;

    @Test
    void w8Swg001_fixedSpreadsheetPrepareUrlAndTypedWave8ApiClientContracts() throws Exception {
        TestHarness h = startHarness();
        try {
            DesktopApiClient api = h.coordinator.apiClient();
            h.requests.clear();

            // 1. Legacy stageSpreadsheetBatch MUST now call /spreadsheet-imports/prepare (NOT /batches!)
            api.stageSpreadsheetBatch(COMPANY_ID, Map.of("fileName", "opening.csv"), UUID.randomUUID()).join();
            RecordedRequest legacyPrep = h.findLast("POST", "/spreadsheet-imports/prepare");
            assertNotNull(legacyPrep, "stageSpreadsheetBatch must call /spreadsheet-imports/prepare");
            assertTrue(
                h.requests.stream().noneMatch(r -> "POST".equals(r.method) && r.path.endsWith("/spreadsheet-imports/batches")),
                "Must NEVER POST to /spreadsheet-imports/batches"
            );

            // 2. Typed prepareSpreadsheetBatch also calls /spreadsheet-imports/prepare with Idempotency-Key
            Wave8MigrationExchangeDtos.PrepareSpreadsheetBatchRequest prepReq =
                new Wave8MigrationExchangeDtos.PrepareSpreadsheetBatchRequest(
                    "ledgers.csv", null, null, "LedgerName,GroupName\nCash,Cash-in-Hand",
                    "Sheet1", 1, ",", false, false, null, null
                );
            VersionedResponse<Wave8MigrationExchangeDtos.SpreadsheetBatchDto> prepResp =
                api.prepareSpreadsheetBatch(COMPANY_ID, prepReq, UUID.randomUUID()).join();
            assertEquals(SHEET_BATCH_1, prepResp.body().id());
            assertTrue(prepResp.body().formulaCellsDetected());
            assertNotNull(h.findLast("POST", "/spreadsheet-imports/prepare").idempotencyKey);

            // 3. Step-Up proof endpoint passes targetProfileId=null & targetResourceRef
            VersionedResponse<Wave8AdminDataOpsDtos.Wave8StepUpResponse> stepUpResp =
                api.issueStepUpProof(
                    Wave8AdminDataOpsDtos.Wave8StepUpRequest.forResource("AdminPass#2026!", "DATA_RESTORE", COMPANY_ID.toString())
                ).join();
            assertEquals(STEP_UP_INTENT_1, stepUpResp.body().stepUpIntentId());
            RecordedRequest suReq = h.findLast("POST", "/auth/step-up/password");
            assertNotNull(suReq);
            assertTrue(suReq.body.contains("\"targetResourceRef\":\"" + COMPANY_ID + "\""));
            assertTrue(suReq.body.contains("\"action\":\"DATA_RESTORE\""));

            // 4. Period lock sends If-Match + reason
            api.lockFiscalPeriod(
                COMPANY_ID, PERIOD_ID_1,
                new Wave8AdminDataOpsDtos.PatchPeriodStateRequest("SOFT_LOCKED", "Q1 monthly close signoff"),
                "\"v1\"",
                UUID.randomUUID()
            ).join();
            RecordedRequest lockReq = h.findLast("PATCH", "/periods/" + PERIOD_ID_1);
            assertNotNull(lockReq);
            assertEquals("\"v1\"", lockReq.ifMatch);
            assertTrue(lockReq.body.contains("Q1 monthly close signoff"));

            // 5. Data Ops restore sends X-MoneyCraft-StepUp-Token AND X-Step-Up-Proof
            String proofStr = stepUpResp.body().stepUpIntentId().toString();
            api.restoreCompanyBackup(
                COMPANY_ID,
                new Wave8AdminDataOpsDtos.RestoreCompanyRequest(
                    BACKUP_ID_1, null, "NEW_COMPANY", "REST-01", "Restored Books", null, null, null
                ),
                proofStr,
                UUID.randomUUID()
            ).join();
            RecordedRequest restReq = h.findLast("POST", "/data/restore");
            assertNotNull(restReq);
            assertEquals(proofStr, restReq.stepUpToken);
            assertEquals(proofStr, restReq.stepUpProof);
        } finally {
            h.close();
        }
    }

    @Test
    void w8Swg002_realLegacy1800MigrationWorkbenchServerPathZipProofGateRecordsCommitCancel() throws Exception {
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel reports = frame.reportsWorkbenchPanel();

            // First simulate NON-ZERO variance (₹ 500.00) -> Commit MUST be blocked!
            h.migrationZeroVariance.set(false);
            SwingUtilities.invokeAndWait(() -> {
                reports.activateRoute("EXCHANGE:LEGACY_1800", null);
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            waitUntil(
                () -> reports.activeMigrationProof() != null
                    && tableText(reports.reportTable().getModel()).contains("COMMIT BLOCKED"),
                8000
            );
            assertFalse(reports.activeMigrationProof().isZeroVariance());
            assertFalse(
                reports.w8MigrationCommitButton().isEnabled(),
                "Commit button MUST be disabled when variance != 0.00"
            );
            String blockedText = tableText(reports.reportTable().getModel());
            assertTrue(blockedText.contains("COMMIT BLOCKED"), "Expected COMMIT BLOCKED in table, got:\n" + blockedText);

            // Stage via real Server Directory Path (NOT hardcoded "100000"!)
            SwingUtilities.invokeAndWait(frame::openStageLegacy1800Modal);
            waitForEdt(60);
            assertTrue(frame.activeWave8DialogPanel() instanceof Wave8MigrationExchangeDialogs.StageLegacy1800Panel);
            Wave8MigrationExchangeDialogs.StageLegacy1800Panel stagePanel =
                (Wave8MigrationExchangeDialogs.StageLegacy1800Panel) frame.activeWave8DialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                stagePanel.sourceModeCombo().setSelectedItem("SERVER_PATH");
                stagePanel.serverPathField().setText("/srv/moneycraft/imports/company-900123");
                stagePanel.labelField().setText("FY26 Cutover Batch");
                triggerAcceptModal(frame);
            });
            waitUntil(() -> h.findLast("POST", "/imports/legacy-1800/stage") != null
                && frame.commandRegistry().activeModalContextId().isEmpty(), 8000);
            RecordedRequest pathReq = h.findLast("POST", "/imports/legacy-1800/stage");
            assertTrue(pathReq.body.contains("/srv/moneycraft/imports/company-900123"));
            assertFalse(pathReq.body.contains("\"snapshotCompanyCode\":\"100000\""));

            // Stage via .zip Multipart Upload (/imports/legacy-1800/stage-upload) with zero variance verified
            h.migrationZeroVariance.set(true);
            SwingUtilities.invokeAndWait(frame::openStageLegacy1800Modal);
            waitForEdt(60);
            Wave8MigrationExchangeDialogs.StageLegacy1800Panel zipPanel =
                (Wave8MigrationExchangeDialogs.StageLegacy1800Panel) frame.activeWave8DialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                zipPanel.sourceModeCombo().setSelectedItem("ZIP_UPLOAD");
                zipPanel.setLoadedZipPayload("fy26-900123.zip", "PK\u0003\u0004FAKE1800".getBytes(StandardCharsets.UTF_8));
                triggerAcceptModal(frame);
            });
            waitUntil(() -> h.findLast("POST", "/imports/legacy-1800/stage-upload") != null
                && frame.commandRegistry().activeModalContextId().isEmpty(), 8000);
            RecordedRequest zipReq = h.findLast("POST", "/imports/legacy-1800/stage-upload");
            assertTrue(zipReq.contentType.startsWith("multipart/form-data"));
            assertTrue(zipReq.body.contains("filename=\"fy26-900123.zip\""));

            // Inspect proof -> Zero Variance Verified -> Commit enabled -> Filter records by LEDGER
            SwingUtilities.invokeAndWait(reports::triggerInspectSelectedMigrationJob);
            waitUntil(
                () -> reports.activeMigrationProof() != null
                    && reports.activeMigrationProof().isZeroVariance()
                    && reports.w8MigrationCommitButton().isEnabled()
                    && tableText(reports.reportTable().getModel()).contains("ZERO VARIANCE VERIFIED"),
                8000
            );
            assertTrue(
                reports.w8MigrationCommitButton().isEnabled(),
                "Commit button MUST be enabled when isZeroVariance == true & variance == 0.00"
            );
            String verifiedText = tableText(reports.reportTable().getModel());
            assertTrue(verifiedText.contains("ZERO VARIANCE VERIFIED"), "Expected ZERO VARIANCE VERIFIED");

            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> reports.w8MigrationEntityFilterCombo().setSelectedItem("LEDGER"));
            waitUntil(() -> h.requests.stream().anyMatch(r -> r.path.contains("/records")
                && r.query.contains("entityType=LEDGER")), 3000);

            // Atomic Commit -> POST /imports/{jobId}/commit
            SwingUtilities.invokeAndWait(reports::triggerCommitSelectedMigrationJob);
            waitUntil(() -> h.findLast("POST", "/imports/" + MIG_JOB_1 + "/commit") != null, 3000);
            assertNotNull(h.findLast("POST", "/imports/" + MIG_JOB_1 + "/commit").idempotencyKey);

            // Cancel Staged Job -> POST /imports/{jobId}/cancel
            SwingUtilities.invokeAndWait(reports::triggerCancelSelectedMigrationJob);
            waitUntil(() -> h.requests.stream().anyMatch(r -> "POST".equals(r.method) && r.path.endsWith("/cancel")), 3000);
        } finally {
            h.close();
        }
    }

    @Test
    void w8Swg003_sevenStepGuidedSpreadsheetWizardXmlJsonExExcelExceptionsAndSyncRules() throws Exception {
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel reports = frame.reportsWorkbenchPanel();
            List<Path> savedFiles = new CopyOnWriteArrayList<>();
            frame.printCoordinator().setExportTargetResolver(name -> {
                Path target = tempDir.resolve(name);
                savedFiles.add(target);
                return target;
            });

            // 1. Open EXCHANGE:SPREADSHEET & launch 7-Step Guided Wizard
            SwingUtilities.invokeAndWait(() -> {
                reports.activateRoute("EXCHANGE:SPREADSHEET", null);
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            waitForEdt(150);
            SwingUtilities.invokeAndWait(frame::openGuidedSpreadsheetWizardModal);
            waitForEdt(60);
            Wave8MigrationExchangeDialogs.GuidedSpreadsheetWizardPanel wiz =
                (Wave8MigrationExchangeDialogs.GuidedSpreadsheetWizardPanel) frame.activeWave8DialogPanel();

            // DEFECT-W8-006: targetTypeCombo strictly matches server normalizeTargetType ("VOUCHERS", "LEDGERS")
            List<String> targetTypeItems = new ArrayList<>();
            for (int i = 0; i < wiz.targetTypeCombo().getItemCount(); i++) {
                targetTypeItems.add(wiz.targetTypeCombo().getItemAt(i));
            }
            assertEquals(List.of("VOUCHERS", "LEDGERS"), targetTypeItems);

            // DEFECT-W8-002: voucherActionCombo exposes exact server actions ("POST", "SAVE_DRAFT", "SUBMIT_FOR_APPROVAL")
            List<String> actionItems = new ArrayList<>();
            for (int i = 0; i < wiz.voucherActionCombo().getItemCount(); i++) {
                actionItems.add(wiz.voucherActionCombo().getItemAt(i));
            }
            assertEquals(List.of("POST", "SAVE_DRAFT", "SUBMIT_FOR_APPROVAL"), actionItems);
            assertEquals("POST", wiz.voucherActionCombo().getSelectedItem());

            // Step 1-2: Provide CSV & click Prepare (/prepare)
            SwingUtilities.invokeAndWait(() -> {
                wiz.targetTypeCombo().setSelectedItem("LEDGERS");
                wiz.fileNameField().setText("fy26-opening-ledgers.xlsx");
                wiz.csvPreviewArea().setText("LedgerName,GroupName,Date,OpeningBalance\nCash,Cash-in-Hand,1900-02-29,5000.00");
                clickButtonByPrefix(wiz, "1-2. Prepare");
            });
            waitUntil(() -> h.findLast("POST", "/spreadsheet-imports/prepare") != null
                && wiz.errorPreviewModel().getRowCount() > 0, 3000);

            // Verify 1900-02-29 leap-date error & formula warning displayed
            assertTrue(
                wiz.validationBannerLabel().getText().contains("1900-02-29"),
                "Expected 1900-02-29 banner warning, got: " + wiz.validationBannerLabel().getText()
            );
            assertEquals("MC-SPR-INVALID-DATE-1900-LEAP", wiz.errorPreviewModel().getValueAt(0, 1));

            // Attempt Execute BEFORE checking cachedFormulaConsent -> MUST be blocked with zero /execute HTTP calls!
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                wiz.cachedFormulaConsentCheck().setSelected(false);
                triggerAcceptModal(frame);
            });
            waitForEdt(100);
            assertTrue(
                frame.statusBannerLabel().getText().contains("MC-SPR-FORMULA-CONSENT-REQUIRED"),
                "Expected formula consent guard message, got: " + frame.statusBannerLabel().getText()
            );
            assertTrue(h.requests.stream().noneMatch(r -> r.path.endsWith("/execute")));

            // Step 3: Remap + Save Template + Delete Template
            SwingUtilities.invokeAndWait(() -> {
                wiz.cachedFormulaConsentCheck().setSelected(true);
                wiz.saveTemplateNameField().setText("Opening Trial Balance Template");
                clickButtonByPrefix(wiz, "3-4. Remap");
                clickButtonByPrefix(wiz, "Save Template");
            });
            waitUntil(() -> h.findLast("PUT", "/spreadsheet-imports/batches/" + SHEET_BATCH_1 + "/remap") != null
                && h.findLast("POST", "/spreadsheet-imports/templates") != null, 3000);

            // Step 5: Execute batch after consent checked -> MUST send canonical "POST" (NOT "EXECUTE"!)
            SwingUtilities.invokeAndWait(() -> triggerAcceptModal(frame));
            waitUntil(() -> h.findLast("POST", "/spreadsheet-imports/batches/" + SHEET_BATCH_1 + "/execute") != null, 3000);
            RecordedRequest execReq = h.findLast("POST", "/spreadsheet-imports/batches/" + SHEET_BATCH_1 + "/execute");
            assertTrue(execReq.body.contains("\"action\":\"POST\""), "DEFECT-W8-002 execute action: " + execReq.body);
            assertFalse(execReq.body.contains("\"EXECUTE\""));

            // Step 6-7: Resume (canonical "POST", NOT "RESUME"!), Cancel, Download OWASP-safe Errors CSV & Reconciliation CSV
            SwingUtilities.invokeAndWait(() -> {
                reports.triggerResumeSelectedSpreadsheetBatch();
                reports.triggerCancelSelectedSpreadsheetBatch();
                reports.triggerDownloadSelectedSpreadsheetCsv(false);
                reports.triggerDownloadSelectedSpreadsheetCsv(true);
            });
            waitUntil(() -> h.findLast("POST", "/spreadsheet-imports/batches/" + SHEET_BATCH_1 + "/resume") != null
                && h.findLast("POST", "/spreadsheet-imports/batches/" + SHEET_BATCH_1 + "/cancel") != null
                && savedFiles.stream().anyMatch(p -> p.getFileName().toString().contains("spreadsheet-errors-"))
                && savedFiles.stream().anyMatch(p -> p.getFileName().toString().contains("spreadsheet-reconciliation-")), 3000);
            RecordedRequest resumeReq = h.findLast("POST", "/spreadsheet-imports/batches/" + SHEET_BATCH_1 + "/resume");
            assertTrue(resumeReq.body.contains("\"action\":\"POST\""), "DEFECT-W8-002 resume action: " + resumeReq.body);
            assertFalse(resumeReq.body.contains("\"RESUME\""));
            Path errCsv = savedFiles.stream()
                .filter(p -> p.getFileName().toString().contains("spreadsheet-errors-"))
                .findFirst().orElseThrow();
            assertTrue(Files.readString(errCsv).contains("'=SUM(A1)"));

            // 2. Canonical XML & JSONEx Export (SAVED to disk, NOT discarded!) + Import
            SwingUtilities.invokeAndWait(() -> frame.openXmlJsonExModal("EXPORT", "XML", "ALL"));
            waitForEdt(60);
            SwingUtilities.invokeAndWait(() -> triggerAcceptModal(frame));
            waitUntil(() -> h.findLast("POST", "/exports/xml") != null
                && savedFiles.stream().anyMatch(p -> p.getFileName().toString().endsWith(".xml")), 3000);
            Path xmlFile = savedFiles.stream().filter(p -> p.getFileName().toString().endsWith(".xml")).findFirst().orElseThrow();
            assertTrue(Files.readString(xmlFile).contains("<ENVELOPE>"));

            SwingUtilities.invokeAndWait(() -> frame.openXmlJsonExModal("EXPORT", "JSONEX", "MASTERS"));
            waitForEdt(60);
            SwingUtilities.invokeAndWait(() -> triggerAcceptModal(frame));
            waitUntil(() -> h.findLast("POST", "/exports/jsonex") != null
                && savedFiles.stream().anyMatch(p -> p.getFileName().toString().endsWith(".json")), 3000);

            SwingUtilities.invokeAndWait(() -> frame.openXmlJsonExModal("IMPORT", "XML", "VOUCHERS"));
            waitForEdt(60);
            Wave8MigrationExchangeDialogs.XmlJsonExExchangePanel exPanel =
                (Wave8MigrationExchangeDialogs.XmlJsonExExchangePanel) frame.activeWave8DialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                exPanel.payloadArea().setText("<ENVELOPE><BODY/></ENVELOPE>");
                triggerAcceptModal(frame);
            });
            waitUntil(() -> h.findLast("POST", "/imports/xml") != null, 3000);

            // 3. Import Exceptions Resolve & Sync Rules Create + Execute
            SwingUtilities.invokeAndWait(() -> reports.activateRoute("EXCHANGE:EXCEPTIONS", null));
            waitUntil(() -> tableText(reports.reportTable().getModel()).contains("EXC-001"), 3000);
            SwingUtilities.invokeAndWait(reports::triggerResolveHighlightedException);
            waitForEdt(60);
            SwingUtilities.invokeAndWait(() -> triggerAcceptModal(frame));
            waitUntil(() -> h.findLast("POST", "/exchange/import-exceptions/EXC-001/resolve") != null, 3000);

            SwingUtilities.invokeAndWait(() -> reports.activateRoute("EXCHANGE:SYNC_RULES", null));
            waitForEdt(150);
            SwingUtilities.invokeAndWait(reports::triggerCreateSyncRule);
            waitForEdt(60);
            Wave8MigrationExchangeDialogs.CreateSyncRulePanel syncPanel =
                (Wave8MigrationExchangeDialogs.CreateSyncRulePanel) frame.activeWave8DialogPanel();
            // DEFECT-W8-007: Reject blank AND self-sync targetCompanyGuid (must be distinct from activeCompanyId!)
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                syncPanel.targetCompanyGuidField().setText(COMPANY_ID.toString());
                triggerAcceptModal(frame);
            });
            waitForEdt(80);
            assertTrue(
                frame.statusBannerLabel().getText().contains("MC-SYNC-SELF-TARGET"),
                "Self-sync must be rejected client-side, got: " + frame.statusBannerLabel().getText()
            );
            assertTrue(h.requests.stream().noneMatch(r -> "POST".equals(r.method) && r.path.endsWith("/exchange/sync-rules")));

            UUID peerCompanyId = UUID.fromString("99999999-9999-4999-8999-999999999999");
            SwingUtilities.invokeAndWait(() -> {
                syncPanel.targetCompanyGuidField().setText(peerCompanyId.toString());
                triggerAcceptModal(frame);
            });
            waitUntil(() -> h.findLast("POST", "/exchange/sync-rules") != null, 3000);
            RecordedRequest syncReq = h.findLast("POST", "/exchange/sync-rules");
            assertTrue(syncReq.body.contains("\"targetCompanyGuid\":\"" + peerCompanyId + "\""));
            assertTrue(syncReq.body.contains("\"targetCompanyId\":\"" + peerCompanyId + "\""));
            assertFalse(syncReq.body.contains(COMPANY_ID.toString()), "Sync rule must NEVER pass activeCompanyId as target");
            SwingUtilities.invokeAndWait(reports::triggerExecuteSelectedSyncRule);
            waitUntil(() -> h.findLast("POST", "/exchange/sync-rules/" + SYNC_RULE_1 + "/execute") != null, 3000);
        } finally {
            h.close();
        }
    }

    @Test
    void w8Swg004_fullExtensionsWorkbenchCustomFieldsPackagesFeelDmnStaticTdlAndOdbc() throws Exception {
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel reports = frame.reportsWorkbenchPanel();
            List<Path> savedFiles = new CopyOnWriteArrayList<>();
            frame.printCoordinator().setExportTargetResolver(name -> {
                Path target = tempDir.resolve(name);
                savedFiles.add(target);
                return target;
            });

            // 1. Open EXTENSION:WORKBENCH -> Custom Fields Create, Edit & Delete
            SwingUtilities.invokeAndWait(() -> {
                reports.activateRoute("EXTENSION:WORKBENCH", null);
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
                reports.w8ExtensionTabCombo().setSelectedItem("CUSTOM_FIELDS");
            });
            waitForEdt(180);
            SwingUtilities.invokeAndWait(() -> reports.triggerCustomFieldModal(false));
            waitForEdt(60);
            Wave8ExtensionWorkbenchDialogs.CustomFieldEditorPanel cfCreate =
                (Wave8ExtensionWorkbenchDialogs.CustomFieldEditorPanel) frame.activeWave8DialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                cfCreate.fieldCodeField().setText("vendor_secret_code");
                cfCreate.labelField().setText("Vendor Secret Code");
                cfCreate.protectionClassCombo().setSelectedItem("SELECTED_PRIVATE");
                triggerAcceptModal(frame);
            });
            waitUntil(() -> h.findLast("POST", "/extensions/custom-fields") != null
                && frame.commandRegistry().activeModalContextId().isEmpty(), 3000);
            assertTrue(h.findLast("POST", "/extensions/custom-fields").body.contains("SELECTED_PRIVATE"));

            SwingUtilities.invokeAndWait(() -> reports.triggerCustomFieldModal(true));
            waitForEdt(60);
            Wave8ExtensionWorkbenchDialogs.CustomFieldEditorPanel cfEdit =
                (Wave8ExtensionWorkbenchDialogs.CustomFieldEditorPanel) frame.activeWave8DialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                cfEdit.labelField().setText("Updated PO Reference");
                triggerAcceptModal(frame);
            });
            waitUntil(() -> h.findLast("PUT", "/extensions/custom-fields/" + CUSTOM_FIELD_1) != null
                && frame.commandRegistry().activeModalContextId().isEmpty(), 3000);

            SwingUtilities.invokeAndWait(reports::triggerDeleteHighlightedCustomField);
            waitUntil(() -> h.findLast("DELETE", "/extensions/custom-fields/" + CUSTOM_FIELD_1) != null, 3000);

            // 2. MC-EXTENSION-PACKAGE-1 Create + Lifecycle (Validate -> Activate -> Suspend -> Retire)
            SwingUtilities.invokeAndWait(() -> reports.w8ExtensionTabCombo().setSelectedItem("PACKAGES"));
            waitForEdt(100);
            SwingUtilities.invokeAndWait(reports::triggerCreateExtensionPackage);
            waitForEdt(60);
            SwingUtilities.invokeAndWait(() -> triggerAcceptModal(frame));
            waitUntil(() -> h.findLast("POST", "/extensions/packages") != null
                && frame.commandRegistry().activeModalContextId().isEmpty(), 3000);

            SwingUtilities.invokeAndWait(() -> {
                reports.triggerExtensionPackageLifecycle("VALIDATE");
                reports.triggerExtensionPackageLifecycle("ACTIVATE");
                reports.triggerExtensionPackageLifecycle("SUSPEND");
                reports.triggerExtensionPackageLifecycle("RETIRE");
            });
            waitUntil(() -> h.findLast("POST", "/extensions/packages/" + EXT_PKG_1 + "/validate") != null
                && h.findLast("POST", "/extensions/packages/" + EXT_PKG_1 + "/activate") != null
                && h.findLast("POST", "/extensions/packages/" + EXT_PKG_1 + "/suspend") != null
                && h.findLast("POST", "/extensions/packages/" + EXT_PKG_1 + "/retire") != null, 3000);

            // 3. Interactive FEEL AND Multi-Row DMN Sandbox Evaluation (NOT hardcoded!)
            SwingUtilities.invokeAndWait(frame::openFeelDmnSandboxModal);
            waitForEdt(60);
            Wave8ExtensionWorkbenchDialogs.FeelDmnSandboxPanel sandbox =
                (Wave8ExtensionWorkbenchDialogs.FeelDmnSandboxPanel) frame.activeWave8DialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                sandbox.modeCombo().setSelectedItem("FEEL_EXPRESSION");
                sandbox.feelExpressionField().setText("ROUND(amount * 0.12, 2)");
                sandbox.inputsKvField().setText("amount=250000.00");
                assertTrue(triggerAcceptModal(frame), "Ctrl+A must be consumed by FEEL/DMN sandbox modal");
            });
            waitUntil(() -> h.findLast("POST", "/extensions/evaluate-preview") != null
                && sandbox.resultBannerLabel().getText().contains("30000.00"), 3000,
                () -> "evalReq=" + h.findLast("POST", "/extensions/evaluate-preview")
                    + " banner=" + sandbox.resultBannerLabel().getText()
                    + " status=" + frame.statusBannerLabel().getText()
                    + " modal=" + frame.commandRegistry().activeModalContextId());
            assertTrue(h.findLast("POST", "/extensions/evaluate-preview").body.contains("0.12"));

            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                sandbox.modeCombo().setSelectedItem("DMN_DECISION_TABLE");
                sandbox.inputsKvField().setText("amount=750000.00");
                triggerAcceptModal(frame);
            });
            waitUntil(() -> h.findLast("POST", "/extensions/evaluate-preview") != null
                && sandbox.resultBannerLabel().getText().contains("REQUIRE_CFO_APPROVAL"), 3000);
            assertTrue(h.findLast("POST", "/extensions/evaluate-preview").body.contains("\"decisionTable\""));
            SwingUtilities.invokeAndWait(() -> frame.closeModal("extension.workbench"));

            // 4. Static .tdl Importer (ALL 5 dispositions + JSON & CSV export saved to disk)
            SwingUtilities.invokeAndWait(() -> reports.activateRoute("EXTENSION:TDL_IMPORTER", null));
            waitForEdt(150);
            SwingUtilities.invokeAndWait(frame::openAnalyzeTdlModal);
            waitForEdt(60);
            SwingUtilities.invokeAndWait(() -> triggerAcceptModal(frame));
            waitUntil(() -> h.findLast("POST", "/extensions/tdl-imports") != null
                && reports.activeTdlProject() != null, 3000);
            String tdlTable = tableText(reports.reportTable().getModel());
            for (String disp : List.of(
                "AUTO_MAPPED_CUSTOM_FIELD",
                "AUTO_MAPPED_FEEL_OR_DMN",
                "AUTO_MAPPED_PRINT_TEMPLATE",
                "GUIDED_CONVERSION_REQUIRED",
                "UNSUPPORTED_REQUIRES_CORE_WORKFLOW"
            )) {
                assertTrue(tdlTable.contains(disp), "Missing TDL disposition " + disp + " in:\n" + tdlTable);
            }
            SwingUtilities.invokeAndWait(() -> {
                reports.triggerExportTdlMatrix("JSON");
                reports.triggerExportTdlMatrix("CSV");
            });
            waitUntil(() -> savedFiles.stream().anyMatch(p -> p.getFileName().toString().endsWith(".json"))
                && savedFiles.stream().anyMatch(p -> p.getFileName().toString().endsWith(".csv")), 3000);

            // 5. Read-Only ODBC Projection Query
            SwingUtilities.invokeAndWait(() -> reports.activateRoute("EXTENSION:ODBC", null));
            waitForEdt(150);
            SwingUtilities.invokeAndWait(frame::openOdbcQueryModal);
            waitForEdt(60);
            SwingUtilities.invokeAndWait(() -> triggerAcceptModal(frame));
            waitUntil(() -> h.findLast("POST", "/extensions/odbc/query") != null
                && tableText(reports.reportTable().getModel()).contains("Sales Account"), 3000);
        } finally {
            h.close();
        }
    }

    @Test
    void w8Swg005_adminConsoleRbacServiceKeysPasskeysOidcTotpPeriodLocksAndAltYDataOps() throws Exception {
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel reports = frame.reportsWorkbenchPanel();
            List<Path> savedFiles = new CopyOnWriteArrayList<>();
            frame.printCoordinator().setExportTargetResolver(name -> {
                Path target = tempDir.resolve(name);
                savedFiles.add(target);
                return target;
            });

            // 1. Verify Alt+K Vault mnemonic is VK_V (zero duplicate mnemonics across Alt+K/Y/Z/O/E!)
            h.coordinator.hydrateSessionFromCurrentTokenAsync().join();
            waitForEdt(100);
            for (String menuKey : List.of("COMPANY", "DATA", "EXCHANGE", "IMPORT", "EXPORT")) {
                assertNoDuplicateMnemonics(frame.topMenuByKey(menuKey), menuKey);
            }
            JMenu companyMenu = frame.topMenuByKey("COMPANY");
            JMenuItem vaultItem = findMenuItemContaining(companyMenu, "Connected Portals & Banking Vault");
            assertNotNull(vaultItem, "SUPER_ADMIN Vault menu item must be present in Alt+K");
            assertEquals(KeyEvent.VK_V, vaultItem.getMnemonic(), "Alt+K Vault mnemonic must be 'V' (not 'G')");

            // Clicking Alt+K -> Users, Roles & Security Console [U] MUST open ADMIN:CONSOLE (NOT Settings!)
            JMenuItem usersItem = findMenuItemContaining(companyMenu, "Users, Roles & Security Console");
            assertNotNull(usersItem);
            assertEquals(KeyEvent.VK_U, usersItem.getMnemonic());
            SwingUtilities.invokeAndWait(usersItem::doClick);
            waitUntil(() -> "ADMIN:CONSOLE".equals(reports.currentRoute())
                && MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER.equals(frame.activeViewName()), 3000);
            assertNotEquals(MoneyCraftDesktopFrame.VIEW_PREFERENCES_AND_HELP, frame.activeViewName());

            // 2. Create Principal + Suspend Principal (Step-Up!) + RBAC Grants
            SwingUtilities.invokeAndWait(reports::triggerCreatePrincipal);
            waitForEdt(60);
            Wave8AdminDataOpsDialogs.CreatePrincipalPanel cpPanel =
                (Wave8AdminDataOpsDialogs.CreatePrincipalPanel) frame.activeWave8DialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                cpPanel.usernameField().setText("priya.ca");
                cpPanel.displayNameField().setText("Priya Chartered Accountant");
                cpPanel.passwordField().setText("StrongPassword#2026!");
                triggerAcceptModal(frame);
            });
            waitUntil(() -> h.findLast("POST", "/admin/principals") != null, 3000);
            assertEquals(0, cpPanel.passwordField().getPassword().length, "Password field must be cleared immediately");

            // Suspend Principal triggers Wave 8 Step-Up proof with target Principal UUID (DEFECT-W8-004) & zeroes char[]
            SwingUtilities.invokeAndWait(() -> reports.triggerPrincipalStatusOrReset(false));
            waitForEdt(60);
            Wave8AdminDataOpsDialogs.PrincipalStatusAndResetPanel stPanel =
                (Wave8AdminDataOpsDialogs.PrincipalStatusAndResetPanel) frame.activeWave8DialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                stPanel.statusCombo().setSelectedItem("DISABLED");
                stPanel.reasonField().setText("Quarterly access review suspension");
                triggerAcceptModal(frame);
            });
            completeWave8StepUpAndAssertZeroed(frame, "AdminPass#2026!");
            waitUntil(() -> h.findLast("PATCH", "/admin/principals/priya.ca/status") != null, 3000);
            RecordedRequest suspendStepUp = h.findLast("POST", "/auth/step-up/password");
            assertTrue(
                suspendStepUp.body.contains("\"action\":\"PRINCIPAL_SUSPEND\"")
                    && suspendStepUp.body.contains("\"targetResourceRef\":\"" + PRINCIPAL_1 + "\""),
                "DEFECT-W8-004 PRINCIPAL_SUSPEND must send principal UUID, got: " + suspendStepUp.body
            );

            // Reset Password also sends target Principal UUID (DEFECT-W8-004)
            SwingUtilities.invokeAndWait(() -> reports.triggerPrincipalStatusOrReset(true));
            waitForEdt(60);
            Wave8AdminDataOpsDialogs.PrincipalStatusAndResetPanel rstPanel =
                (Wave8AdminDataOpsDialogs.PrincipalStatusAndResetPanel) frame.activeWave8DialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                rstPanel.newPasswordField().setText("RotatedStrongPass#2026!");
                rstPanel.reasonField().setText("Emergency credential rotation");
                triggerAcceptModal(frame);
            });
            completeWave8StepUpAndAssertZeroed(frame, "AdminPass#2026!");
            waitUntil(() -> h.findLast("POST", "/admin/principals/priya.ca/reset-password") != null, 3000);
            RecordedRequest resetStepUp = h.findLast("POST", "/auth/step-up/password");
            assertTrue(
                resetStepUp.body.contains("\"action\":\"PRINCIPAL_PASSWORD_RESET\"")
                    && resetStepUp.body.contains("\"targetResourceRef\":\"" + PRINCIPAL_1 + "\""),
                "DEFECT-W8-004 PRINCIPAL_PASSWORD_RESET must send principal UUID, got: " + resetStepUp.body
            );

            // Manage RBAC Grants -> DEFECT-W8-005 exact 6 canonical server CompanyRole enum values
            SwingUtilities.invokeAndWait(reports::triggerPrincipalGrants);
            waitForEdt(60);
            Wave8AdminDataOpsDialogs.ManagePrincipalGrantsPanel grantsPanel =
                (Wave8AdminDataOpsDialogs.ManagePrincipalGrantsPanel) frame.activeWave8DialogPanel();
            List<String> roleItems = new ArrayList<>();
            for (int i = 0; i < grantsPanel.roleCombo().getItemCount(); i++) {
                roleItems.add(grantsPanel.roleCombo().getItemAt(i));
            }
            assertEquals(
                List.of(
                    "COMPANY_ADMIN",
                    "AUDITOR_APPROVER",
                    "SENIOR_ACCOUNTANT",
                    "DATA_ENTRY_OPERATOR",
                    "INVENTORY_CLERK",
                    "READ_ONLY_VIEWER"
                ),
                roleItems,
                "DEFECT-W8-005 roleCombo must match server CompanyRole enum 1:1"
            );
            SwingUtilities.invokeAndWait(() -> {
                grantsPanel.roleCombo().setSelectedItem("SENIOR_ACCOUNTANT");
                triggerAcceptModal(frame);
            });
            waitUntil(() -> h.findLast("PUT", "/admin/principals/priya.ca/grants") != null, 3000);
            assertTrue(h.findLast("PUT", "/admin/principals/priya.ca/grants").body.contains("\"roleCode\":\"SENIOR_ACCOUNTANT\""));

            // 3. Service API Keys: Step-Up -> Issue -> One-Time Plaintext Reveal -> Masked List -> Revoke (Step-Up)
            SwingUtilities.invokeAndWait(() -> reports.activateRoute("ADMIN:SECURITY_KEYS", null));
            waitForEdt(150);
            SwingUtilities.invokeAndWait(reports::triggerIssueServiceKey);
            waitForEdt(60);
            SwingUtilities.invokeAndWait(() -> triggerAcceptModal(frame));
            completeWave8StepUpAndAssertZeroed(frame, "AdminPass#2026!");
            waitUntil(() -> frame.activeWave8DialogPanel() instanceof Wave8AdminDataOpsDialogs.OneTimeSecretRevealPanel, 3000);
            Wave8AdminDataOpsDialogs.OneTimeSecretRevealPanel reveal =
                (Wave8AdminDataOpsDialogs.OneTimeSecretRevealPanel) frame.activeWave8DialogPanel();
            assertEquals("mc_sk_live_ONE_TIME_SECRET_99999", reveal.secretField().getText());
            SwingUtilities.invokeAndWait(() -> frame.closeModal("admin.serviceKeys"));
            assertEquals("", reveal.secretField().getText(), "One-time secret must clear when modal closes");

            SwingUtilities.invokeAndWait(reports::triggerRevokeSelectedServiceKey);
            completeWave8StepUpAndAssertZeroed(frame, "AdminPass#2026!");
            waitUntil(() -> h.findLast("POST", "/admin/service-keys/" + SERVICE_KEY_1 + "/revoke") != null, 3000);

            // 4. Passkeys, OIDC & TOTP MFA
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> reports.w8AdminTabCombo().setSelectedItem("PASSKEYS_OIDC_TOTP"));
            waitUntil(
                () -> h.findLast("GET", "/auth/passkeys") != null
                    && h.findLast("GET", "/admin/oidc/issuers") != null
                    && tableText(reports.reportTable().getModel()).contains("MacBook Touch ID")
                    && tableText(reports.reportTable().getModel()).contains("Corporate Keycloak"),
                8000
            );
            SwingUtilities.invokeAndWait(() -> {
                reports.triggerRevokeSelectedPasskey();
                reports.triggerToggleOidcOrDeleteLink();
            });
            waitUntil(() -> h.findLast("DELETE", "/auth/passkeys/" + PASSKEY_1) != null
                && h.findLast("PATCH", "/admin/oidc/issuers/" + OIDC_ISSUER_1) != null, 3000);

            SwingUtilities.invokeAndWait(reports::triggerTotpMfaModal);
            waitForEdt(60);
            Wave8AdminDataOpsDialogs.TotpMfaPanel totpPanel =
                (Wave8AdminDataOpsDialogs.TotpMfaPanel) frame.activeWave8DialogPanel();
            SwingUtilities.invokeAndWait(() -> clickButtonByPrefix(totpPanel, "Enroll TOTP"));
            waitUntil(() -> h.findLast("POST", "/auth/mfa/totp/enroll") != null, 3000);

            // DEFECT-W8-004: TOTP_DISABLE must send authenticated actor UUID (or null), NEVER "self"!
            SwingUtilities.invokeAndWait(() -> clickButtonByPrefix(totpPanel, "Disable TOTP"));
            completeWave8StepUpAndAssertZeroed(frame, "AdminPass#2026!");
            waitUntil(() -> h.findLast("DELETE", "/auth/mfa/totp") != null, 3000);
            RecordedRequest totpStepUp = h.findLast("POST", "/auth/step-up/password");
            assertTrue(
                totpStepUp.body.contains("\"action\":\"TOTP_DISABLE\"")
                    && totpStepUp.body.contains("\"targetResourceRef\":\"" + PRINCIPAL_1 + "\""),
                "DEFECT-W8-004 TOTP_DISABLE must send authenticated principal UUID, got: " + totpStepUp.body
            );
            assertFalse(totpStepUp.body.contains("\"self\""));
            SwingUtilities.invokeAndWait(() -> {
                while (frame.commandRegistry().activeModalContextId().isPresent()) {
                    frame.closeModal(frame.commandRegistry().activeModalContextId().get());
                }
            });
            waitUntil(() -> frame.commandRegistry().activeModalContextId().isEmpty(), 8000);

            // 5. Fiscal Period & Fiscal Year Locks (reason < 5 rejected, If-Match enforced)
            SwingUtilities.invokeAndWait(() -> reports.activateRoute("ADMIN:PERIOD_LOCKS", null));
            waitUntil(() -> h.findLast("GET", "/periods") != null
                && tableText(reports.reportTable().getModel()).contains("2026-04-30"), 3000);
            SwingUtilities.invokeAndWait(reports::triggerLockSelectedPeriod);
            waitForEdt(60);
            Wave8AdminDataOpsDialogs.PeriodLockActionPanel pLockPanel =
                (Wave8AdminDataOpsDialogs.PeriodLockActionPanel) frame.activeWave8DialogPanel();
            h.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                pLockPanel.reasonField().setText("abc"); // < 5 chars -> rejected client-side!
                triggerAcceptModal(frame);
            });
            waitForEdt(80);
            assertTrue(h.requests.stream().noneMatch(r -> "PATCH".equals(r.method) && r.path.contains("/periods/")));
            SwingUtilities.invokeAndWait(() -> {
                pLockPanel.reasonField().setText("Monthly GSTR-3B filed and signed off");
                triggerAcceptModal(frame);
            });
            waitUntil(() -> h.findLast("PATCH", "/periods/" + PERIOD_ID_1) != null
                && frame.commandRegistry().activeModalContextId().isEmpty(), 8000);
            assertEquals("\"v1\"", h.findLast("PATCH", "/periods/" + PERIOD_ID_1).ifMatch);

            SwingUtilities.invokeAndWait(reports::triggerLockSelectedFiscalYear);
            waitForEdt(60);
            Wave8AdminDataOpsDialogs.PeriodLockActionPanel fyLockPanel =
                (Wave8AdminDataOpsDialogs.PeriodLockActionPanel) frame.activeWave8DialogPanel();
            SwingUtilities.invokeAndWait(() -> {
                fyLockPanel.reasonField().setText("FY 2026-27 statutory audit complete");
                triggerAcceptModal(frame);
            });
            waitUntil(() -> h.findLast("POST", "/fiscal-years/" + FY_ID_1 + "/lock") != null
                && frame.commandRegistry().activeModalContextId().isEmpty(), 8000);

            // 6. Alt+Y Data Ops: Backup -> Download -> Restore (Step-Up) -> Split Preview & Execute (Step-Up) -> Verify -> Repair
            JMenu dataMenu = frame.topMenuByKey("DATA");
            JMenuItem backupItem = findMenuItemContaining(dataMenu, "Backup Company Data");
            assertNotNull(backupItem);
            assertEquals(KeyEvent.VK_B, backupItem.getMnemonic());
            SwingUtilities.invokeAndWait(backupItem::doClick);
            waitUntil(() -> "DATA:BACKUP".equals(reports.currentRoute()), 8000);

            SwingUtilities.invokeAndWait(reports::triggerCreateBackup);
            waitForEdt(60);
            SwingUtilities.invokeAndWait(() -> triggerAcceptModal(frame));
            waitUntil(() -> h.findLast("POST", "/data/backups") != null
                && frame.commandRegistry().activeModalContextId().isEmpty(), 8000);

            SwingUtilities.invokeAndWait(reports::triggerDownloadSelectedBackup);
            waitUntil(() -> savedFiles.stream().anyMatch(p -> p.getFileName().toString().endsWith(".mcbak.zip")), 3000);

            SwingUtilities.invokeAndWait(reports::triggerRestoreBackup);
            waitForEdt(60);
            SwingUtilities.invokeAndWait(() -> triggerAcceptModal(frame));
            completeWave8StepUpAndAssertZeroed(frame, "AdminPass#2026!");
            waitUntil(() -> h.findLast("POST", "/data/restore") != null, 3000);

            SwingUtilities.invokeAndWait(() -> reports.activateRoute("DATA:SPLIT", null));
            waitForEdt(150);
            SwingUtilities.invokeAndWait(reports::triggerSplitFiscalYear);
            waitForEdt(60);
            Wave8AdminDataOpsDialogs.SplitFiscalYearPanel splitPanel =
                (Wave8AdminDataOpsDialogs.SplitFiscalYearPanel) frame.activeWave8DialogPanel();
            SwingUtilities.invokeAndWait(() -> clickButtonByPrefix(splitPanel, "1. Run Split Preview"));
            waitUntil(() -> h.findLast("POST", "/data/split/preview") != null
                && splitPanel.previewSummaryLabel().getText().contains("PRE-CHECK PASS"), 3000);
            SwingUtilities.invokeAndWait(() -> triggerAcceptModal(frame));
            completeWave8StepUpAndAssertZeroed(frame, "AdminPass#2026!");
            waitUntil(() -> h.findLast("POST", "/data/split") != null, 3000);

            SwingUtilities.invokeAndWait(() -> reports.activateRoute("DATA:VERIFY", null));
            waitUntil(() -> h.findLast("POST", "/exchange/verify-data") != null
                && tableText(reports.reportTable().getModel()).contains("READY"), 3000);

            SwingUtilities.invokeAndWait(reports::triggerRunDataRepair);
            waitUntil(() -> h.findLast("POST", "/data/repair") != null, 3000);
            // DEFECT-W8-003: Data repair must send canonical "SAFE_REPAIR" (NOT "SAFE_REBUILD"!)
            RecordedRequest repairReq = h.findLast("POST", "/data/repair");
            assertTrue(repairReq.body.contains("\"mode\":\"SAFE_REPAIR\""), "DEFECT-W8-003 repair mode: " + repairReq.body);
            assertFalse(repairReq.body.contains("SAFE_REBUILD"));

            // DEFECT-W8-008: Quarantine Recovery prompts QUARANTINE_RECOVER Step-Up (targetResourceRef="INSTALLATION",
            // targetProfileId=null, char[] zeroed) and sends X-Step-Up-Proof / X-MoneyCraft-StepUp-Token
            SwingUtilities.invokeAndWait(() -> {
                frame.openQuarantineRecoverModal();
                StatutoryActionDialogs.QuarantineActionPanel qp =
                    (StatutoryActionDialogs.QuarantineActionPanel) frame.activeStatutoryDialogPanel();
                qp.reasonOrReceiptField().setText("REC-ADMIN-W8-0008");
                triggerAcceptModal(frame);
            });
            completeWave8StepUpAndAssertZeroed(frame, "AdminPass#2026!");
            waitUntil(() -> h.findLast("POST", "/admin/quarantine/recover") != null, 3000);
            RecordedRequest qStepUp = h.findLast("POST", "/auth/step-up/password");
            assertTrue(
                qStepUp.body.contains("\"action\":\"QUARANTINE_RECOVER\"")
                    && qStepUp.body.contains("\"targetResourceRef\":\"INSTALLATION\"")
                    && qStepUp.body.contains("\"targetProfileId\":null"),
                "DEFECT-W8-008 QUARANTINE_RECOVER step-up payload: " + qStepUp.body
            );
            RecordedRequest qRecover = h.findLast("POST", "/admin/quarantine/recover");
            assertEquals(STEP_UP_INTENT_1.toString(), qRecover.stepUpProof);
            assertEquals(STEP_UP_INTENT_1.toString(), qRecover.stepUpToken);
        } finally {
            h.close();
        }
    }

    @Test
    void w8Swg006_wave8CommandRegistryMenusGoTo12EntriesAndContextualF1Help() throws Exception {
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            DesktopCommandRegistry registry = frame.commandRegistry();

            // 1. Verify exact 10 Wave 8 contexts & all 28 Wave 8 commands registered
            assertEquals(10, DesktopCommandRegistry.ADMITTED_WAVE8_CONTEXTS.size());
            List<String> expectedWave8Commands = List.of(
                "migration.stage1800", "migration.inspectProof", "migration.commit", "migration.cancel",
                "exchange.exportXmlJson", "exchange.importXmlJson", "exchange.resolveException",
                "spreadsheet.prepare", "spreadsheet.saveTemplate", "spreadsheet.execute", "spreadsheet.downloadErrors",
                "extension.createField", "extension.createPackage", "extension.evaluateFeelDmn",
                "extension.toggleBinding", "extension.retirePackage", "extension.importTdl",
                "admin.openConsole", "admin.createPrincipal", "admin.manageGrants",
                "admin.issueServiceKey", "admin.managePasskeys", "admin.lockPeriod",
                "data.backup", "data.restore", "data.splitFiscalYear", "data.verifyCompany", "data.repairCompany"
            );
            assertEquals(28, expectedWave8Commands.size());
            for (String cmd : expectedWave8Commands) {
                assertTrue(registry.findCommand(cmd).isPresent(), "Missing Wave 8 command in DesktopCommandRegistry: " + cmd);
            }

            // 2. Verify ZERO chord collisions on shellContentPanel and reportsWorkbenchPanel
            assertTrue(registry.findChordCollisionsInScope(collectBoundCommands(frame.shellContentPanel())).isEmpty());
            assertTrue(registry.findChordCollisionsInScope(collectBoundCommands(frame.reportsWorkbenchPanel())).isEmpty());

            // 3. Verify Alt+O includes Static .tdl Importer & Parity Matrix [L]
            JMenu importMenu = frame.topMenuByKey("IMPORT");
            JMenuItem tdlItem = findMenuItemContaining(importMenu, "Static .tdl Importer");
            assertNotNull(tdlItem, "Alt+O must contain Static .tdl Importer");
            assertEquals(KeyEvent.VK_L, tdlItem.getMnemonic(), "Static .tdl Importer mnemonic must be 'L'");

            // 4. Verify all 12 Wave 8 Alt+G Go To destinations open exact target routes & unwind on Esc
            Map<String, String> goToCases = new LinkedHashMap<>();
            goToCases.put("Native .1800 Company Migration", "EXCHANGE:LEGACY_1800");
            goToCases.put("7-Step Guided Spreadsheet Importer", "EXCHANGE:SPREADSHEET");
            goToCases.put("XML <ENVELOPE> & JSONEx Exchange", "EXCHANGE:XML_JSON");
            goToCases.put("Import Exceptions & Sync Rules", "EXCHANGE:EXCEPTIONS");
            goToCases.put("Extensions & FEEL / DMN Workbench", "EXTENSION:WORKBENCH");
            goToCases.put("Static .tdl Importer & Parity Matrix", "EXTENSION:TDL_IMPORTER");
            goToCases.put("Users, Roles & Security Console", "ADMIN:CONSOLE");
            goToCases.put("Service API Keys, Passkeys & OIDC", "ADMIN:SECURITY_KEYS");
            goToCases.put("Fiscal Years & Period Locks", "ADMIN:PERIOD_LOCKS");
            goToCases.put("Company Backup & Restore", "DATA:BACKUP");
            goToCases.put("Split Financial Year", "DATA:SPLIT");
            goToCases.put("Verify & Repair Company Data", "DATA:VERIFY");
            assertEquals(12, goToCases.size());
            for (Map.Entry<String, String> entry : goToCases.entrySet()) {
                SwingUtilities.invokeAndWait(() -> {
                    frame.openGoToLauncherModal(false);
                    assertTrue(
                        frame.activateGoToDestinationByQuery(entry.getKey()),
                        "Alt+G Go To must match query: " + entry.getKey()
                    );
                });
                waitForEdt(60);
                assertEquals(entry.getValue(), frame.reportsWorkbenchPanel().currentRoute());
                SwingUtilities.invokeAndWait(frame::handleEscapeKey);
                waitForEdt(40);
            }

            // 5. Contextual F1 help for Wave 8 routes resolves HELP-W8-001..005, unwinds on Esc, preserves base catalog size 27
            assertEquals(27, frame.helpCatalog().entriesById().size());
            Map<String, String> helpChecks = Map.of(
                "EXCHANGE:LEGACY_1800", "HELP-W8-001",
                "EXCHANGE:SPREADSHEET", "HELP-W8-002",
                "EXCHANGE:EXCEPTIONS", "HELP-W8-003",
                "EXTENSION:TDL_IMPORTER", "HELP-W8-004",
                "ADMIN:PERIOD_LOCKS", "HELP-W8-005"
            );
            for (Map.Entry<String, String> hc : helpChecks.entrySet()) {
                SwingUtilities.invokeAndWait(() -> {
                    frame.reportsWorkbenchPanel().activateRoute(hc.getKey(), null);
                    frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
                });
                waitForEdt(60);
                ContextualHelpCatalog.HelpEntry[] opened = new ContextualHelpCatalog.HelpEntry[1];
                SwingUtilities.invokeAndWait(() -> opened[0] = frame.openContextualHelpForCurrentScreen());
                assertEquals(hc.getValue(), opened[0].helpId(), "Wrong F1 help ID for " + hc.getKey());
                assertTrue(frame.helpCatalog().activeOverlayEntry().isPresent());
                SwingUtilities.invokeAndWait(frame::handleEscapeKey);
                assertFalse(frame.helpCatalog().activeOverlayEntry().isPresent(), "Layer 1 Esc must dismiss Wave 8 F1 help");
            }
        } finally {
            h.close();
        }
    }

    @Test
    void w8Swg007_wave8PdfSlugMappingAndLiveCtrlPExportWithEntityIds() throws Exception {
        // 1. Unit proof of DesktopPrintCoordinator.resolveReportPdfSlug for all 4 Wave 8 slugs
        assertEquals(
            "migration-reconciliation",
            DesktopPrintCoordinator.resolveReportPdfSlug(
                MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "EXCHANGE:LEGACY_1800", null
            )
        );
        assertEquals(
            "spreadsheet-reconciliation",
            DesktopPrintCoordinator.resolveReportPdfSlug(
                MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "EXCHANGE:SPREADSHEET", null
            )
        );
        assertEquals(
            "tdl-parity-matrix",
            DesktopPrintCoordinator.resolveReportPdfSlug(
                MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "EXTENSION:TDL_IMPORTER", null
            )
        );
        assertEquals(
            "data-verification",
            DesktopPrintCoordinator.resolveReportPdfSlug(
                MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "DATA:VERIFY", null
            )
        );
        assertEquals(
            "data-verification",
            DesktopPrintCoordinator.resolveReportPdfSlug(
                MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, "DATA:REPAIR", null
            )
        );

        // 2. Live Ctrl+P PDF export hits exact Wave 8 PDF slugs with jobId / batchId / projectId!
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            ReportsWorkbenchPanel reports = frame.reportsWorkbenchPanel();
            frame.printCoordinator().setExportTargetResolver(name -> tempDir.resolve(name));

            SwingUtilities.invokeAndWait(() -> {
                reports.activateRoute("EXCHANGE:LEGACY_1800", null);
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            waitUntil(() -> reports.activeMigrationJobId() != null, 3000);
            SwingUtilities.invokeAndWait(frame::executeDefaultPdfExportDispatch);
            waitUntil(() -> h.findLast("POST", "/reports/migration-reconciliation/pdf") != null, 3000);
            assertTrue(h.findLast("POST", "/reports/migration-reconciliation/pdf").body.contains(MIG_JOB_1.toString()));

            SwingUtilities.invokeAndWait(() -> reports.activateRoute("EXCHANGE:SPREADSHEET", null));
            waitUntil(() -> reports.activeSpreadsheetBatchId() != null, 3000);
            SwingUtilities.invokeAndWait(frame::executeDefaultPdfExportDispatch);
            waitUntil(() -> h.findLast("POST", "/reports/spreadsheet-reconciliation/pdf") != null, 3000);
            assertTrue(h.findLast("POST", "/reports/spreadsheet-reconciliation/pdf").body.contains(SHEET_BATCH_1.toString()));

            SwingUtilities.invokeAndWait(() -> reports.activateRoute("EXTENSION:TDL_IMPORTER", null));
            waitUntil(() -> reports.activeTdlProjectId() != null, 3000);
            SwingUtilities.invokeAndWait(frame::executeDefaultPdfExportDispatch);
            waitUntil(() -> h.findLast("POST", "/reports/tdl-parity-matrix/pdf") != null, 3000);
            assertTrue(h.findLast("POST", "/reports/tdl-parity-matrix/pdf").body.contains(TDL_PROJ_1.toString()));

            SwingUtilities.invokeAndWait(() -> reports.activateRoute("DATA:VERIFY", null));
            waitForEdt(150);
            SwingUtilities.invokeAndWait(frame::executeDefaultPdfExportDispatch);
            waitUntil(() -> h.findLast("POST", "/reports/data-verification/pdf") != null, 3000);
            assertTrue(
                h.requests.stream().noneMatch(r -> r.path.contains("/reports/trial-balance/pdf")),
                "Wave 8 routes must NEVER fall back to /reports/trial-balance/pdf"
            );
        } finally {
            h.close();
        }
    }

    @Test
    void w8Swg008_scrubNam001ProprietaryBrandLeakAcrossDesktopMainSources() throws Exception {
        TestHarness h = startHarness();
        try {
            MoneyCraftDesktopFrame frame = h.frame;
            assertEquals("Create Company — MoneyCraft Master Setup", frame.companyFormHeadingLabel().getText());
            SwingUtilities.invokeAndWait(frame::openCreateCompanyView);
            waitForEdt(40);
            assertEquals("Create Company — MoneyCraft Master Setup", frame.companyFormHeadingLabel().getText());
        } finally {
            h.close();
        }

        // Scan every Java string literal under desktop/src/main/java for proprietary brand leaks
        Path mainSrc = Path.of("src/main/java");
        if (!Files.isDirectory(mainSrc)) {
            mainSrc = Path.of("desktop/src/main/java");
        }
        assertTrue(Files.isDirectory(mainSrc), "Expected desktop/src/main/java to exist");
        Pattern literalPattern = Pattern.compile("\"((?:\\\\.|[^\"\\\\])*)\"");
        Pattern forbiddenPattern = Pattern.compile("(?i)tallyprime|tally\\.net|tallyaudit|\\btally\\b");
        List<String> leaks = new ArrayList<>();
        try (var walk = Files.walk(mainSrc)) {
            for (Path file : walk.filter(p -> p.toString().endsWith(".java")).toList()) {
                String content = Files.readString(file, StandardCharsets.UTF_8);
                Matcher m = literalPattern.matcher(content);
                while (m.find()) {
                    String lit = m.group(1);
                    if (forbiddenPattern.matcher(lit).find()) {
                        leaks.add(file.getFileName() + ": \"" + lit + "\"");
                    }
                }
            }
        }
        assertTrue(leaks.isEmpty(), "NAM-001 proprietary brand string leak(s) found: " + leaks);
    }

    // =========================================================================
    // Helpers & Loopback Wave 8 Mock Server Harness
    // =========================================================================

    private static boolean triggerAcceptModal(MoneyCraftDesktopFrame frame) {
        KeyEvent ctrlA = new KeyEvent(
            frame.rootPane(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
            InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_A, 'a'
        );
        return frame.dispatchPhysicalKeyEvent(ctrlA, frame.rootPane(), false);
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

    private static void completeWave8StepUpAndAssertZeroed(
        MoneyCraftDesktopFrame frame,
        String password
    ) throws Exception {
        waitUntil(() -> frame.activeWave8DialogPanel() instanceof Wave8AdminDataOpsDialogs.Wave8StepUpAuthPanel, 3000);
        Wave8AdminDataOpsDialogs.Wave8StepUpAuthPanel stepUp =
            (Wave8AdminDataOpsDialogs.Wave8StepUpAuthPanel) frame.activeWave8DialogPanel();
        SwingUtilities.invokeAndWait(() -> {
            stepUp.passwordField().setText(password);
            triggerAcceptModal(frame);
        });
        waitUntil(
            () -> stepUp.wasLastBufferZeroed()
                && !"government.stepUp".equals(frame.commandRegistry().activeModalContextId().orElse("")),
            8000
        );
        assertTrue(stepUp.wasLastBufferZeroed(), "Step-Up password char[] MUST be zeroed immediately");
        assertEquals(0, stepUp.passwordField().getPassword().length, "Step-Up JPasswordField MUST be cleared");
    }

    private static void clickButtonByPrefix(Container container, String textPrefix) {
        JButton btn = findButtonByPrefix(container, textPrefix);
        assertNotNull(btn, "Button not found with prefix: " + textPrefix);
        btn.doClick();
    }

    private static JButton findButtonByPrefix(Container container, String textPrefix) {
        for (Component c : container.getComponents()) {
            if (c instanceof JButton b && b.getText() != null && b.getText().startsWith(textPrefix)) {
                return b;
            }
            if (c instanceof Container nested) {
                JButton found = findButtonByPrefix(nested, textPrefix);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static JMenuItem findMenuItemContaining(JMenu menu, String snippet) {
        if (menu == null) {
            return null;
        }
        for (int i = 0; i < menu.getItemCount(); i++) {
            JMenuItem item = menu.getItem(i);
            if (item != null && item.getText() != null && item.getText().contains(snippet)) {
                return item;
            }
        }
        return null;
    }

    private static void assertNoDuplicateMnemonics(JMenu menu, String menuKey) {
        assertNotNull(menu, "Top menu missing: " + menuKey);
        Set<Integer> seen = new LinkedHashSet<>();
        for (int i = 0; i < menu.getItemCount(); i++) {
            JMenuItem item = menu.getItem(i);
            if (item == null) {
                continue;
            }
            int mn = item.getMnemonic();
            if (mn != 0) {
                assertTrue(
                    seen.add(mn),
                    "Duplicate mnemonic '" + KeyEvent.getKeyText(mn) + "' in menu " + menuKey + " (" + item.getText() + ")"
                );
            }
        }
    }

    private static String tableText(TableModel model) {
        if (SwingUtilities.isEventDispatchThread()) {
            StringBuilder sb = new StringBuilder();
            for (int r = 0; r < model.getRowCount(); r++) {
                for (int c = 0; c < model.getColumnCount(); c++) {
                    sb.append(model.getValueAt(r, c)).append(" | ");
                }
                sb.append('\n');
            }
            return sb.toString();
        }
        String[] ref = new String[]{""};
        try {
            SwingUtilities.invokeAndWait(() -> ref[0] = tableText(model));
        } catch (Exception ex) {
            throw new AssertionError("Failed reading Swing TableModel text on EDT", ex);
        }
        return ref[0];
    }

    private static void waitForEdt(long millis) throws Exception {
        Thread.sleep(millis);
        SwingUtilities.invokeAndWait(() -> { });
    }

    private static void waitUntil(BooleanSupplier condition, long timeoutMs) throws Exception {
        waitUntil(condition, timeoutMs, () -> "Condition timed out after " + timeoutMs + "ms");
    }

    private static void waitUntil(
        BooleanSupplier condition,
        long timeoutMs,
        java.util.function.Supplier<String> diag
    ) throws Exception {
        long effectiveTimeoutMs = Math.max(timeoutMs, 8000L);
        long deadline = System.currentTimeMillis() + effectiveTimeoutMs;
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
        assertTrue(finalOk[0], diag.get());
    }

    private TestHarness startHarness() throws Exception {
        CopyOnWriteArrayList<RecordedRequest> requests = new CopyOnWriteArrayList<>();
        AtomicBoolean migrationZeroVariance = new AtomicBoolean(true);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1", exchange -> {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            String query = exchange.getRequestURI().getRawQuery() == null ? "" : exchange.getRequestURI().getRawQuery();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String idem = exchange.getRequestHeaders().getFirst("Idempotency-Key");
            String ifMatch = exchange.getRequestHeaders().getFirst("If-Match");
            String suToken = exchange.getRequestHeaders().getFirst("X-MoneyCraft-StepUp-Token");
            String suProof = exchange.getRequestHeaders().getFirst("X-Step-Up-Proof");
            String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
            requests.add(new RecordedRequest(
                method, path, query, body, idem, ifMatch, suToken, suProof,
                contentType == null ? "" : contentType
            ));

            String json = "{}";
            byte[] rawBytes = null;
            String respType = "application/json";
            int status = 200;

            if (path.endsWith("/auth/me")) {
                json = """
                    {"principalId":"%s","username":"owner","displayName":"Installation Owner",
                     "systemRoles":["INSTALLATION_OWNER"],"superAdmin":true,"authMethod":"PASSWORD"}
                    """.formatted(PRINCIPAL_1);
            } else if (path.endsWith("/auth/step-up/password")) {
                json = """
                    {"stepUpIntentId":"%s","action":"DATA_RESTORE","targetProfileId":null,
                     "targetResourceRef":"%s","expiresAt":"2026-12-04T15:00:00Z"}
                    """.formatted(STEP_UP_INTENT_1, COMPANY_ID);
            } else if (path.endsWith("/companies") && "GET".equals(method)) {
                json = """
                    [{"id":"%s","code":"MC-W8","legalName":"MoneyCraft Wave 8 Demo Ltd",
                      "baseCurrencyCode":"INR","currencyScale":2,"booksBeginningFrom":"2026-04-01"}]
                    """.formatted(COMPANY_ID);
            } else if (path.contains("/f12-config")) {
                json = "{\"reportFormat\":\"CONDENSED\"}";
            } else if (path.contains("/imports/legacy-1800/stage-upload") || path.contains("/imports/legacy-1800/stage")) {
                json = """
                    {"jobId":"%s","sourceType":"LEGACY_1800","status":"STAGED","label":"FY26 Cutover Batch",
                     "createdAt":"2026-12-04T10:00:00Z"}
                    """.formatted(MIG_JOB_1);
            } else if (path.endsWith("/imports") && "GET".equals(method)) {
                json = """
                    [{"jobId":"%s","sourceType":"LEGACY_1800","status":"STAGED","label":"FY26 Cutover Batch",
                      "createdAt":"2026-12-04T10:00:00Z"},
                     {"jobId":"%s","sourceType":"LEGACY_1800","status":"STAGED","label":"Backup Snapshot",
                      "createdAt":"2026-12-04T10:05:00Z"}]
                    """.formatted(MIG_JOB_1, MIG_JOB_2);
            } else if (path.endsWith("/proof") && path.contains("/imports/")) {
                boolean zero = migrationZeroVariance.get();
                json = """
                    {"jobId":"%s","status":"STAGED","sourceSystemVersion":"Legacy 1800","companyName":"Demo Legacy",
                     "stagedGroups":28,"stagedLedgers":42,"stagedStockItems":15,"stagedVouchers":120,
                     "sourceTrialBalanceDr":"1000000.00","sourceTrialBalanceCr":"1000000.00",
                     "stagedTrialBalanceDr":"1000000.00","stagedTrialBalanceCr":"%s",
                     "varianceAmount":"%s","isZeroVariance":%s,
                     "ledgerDiffs":[{"ledgerName":"Sales Account","sourceBalance":"500000.00",
                      "stagedBalance":"%s","variance":"%s"}]}
                    """.formatted(
                        MIG_JOB_1,
                        zero ? "1000000.00" : "999500.00",
                        zero ? "0.00" : "500.00",
                        zero,
                        zero ? "500000.00" : "499500.00",
                        zero ? "0.00" : "500.00"
                    );
            } else if (path.endsWith("/records") && path.contains("/imports/")) {
                json = """
                    {"items":[{"id":"%s","entityType":"LEDGER","sourceRecordKey":"L-001","status":"STAGED",
                      "payloadSummary":"Sales Account (Sales Accounts) Cr 500000.00","errorMessage":null}],
                     "totalCount":1,"page":0,"size":100}
                    """.formatted(UUID.randomUUID());
            } else if (path.endsWith("/commit") && path.contains("/imports/")) {
                json = """
                    {"jobId":"%s","status":"COMMITTED","committedGroups":28,"committedLedgers":42,
                     "committedStockItems":15,"committedVouchers":120,"varianceAmount":"0.00"}
                    """.formatted(MIG_JOB_1);
            } else if (path.endsWith("/cancel") && path.contains("/imports/")) {
                json = """
                    {"jobId":"%s","sourceType":"LEGACY_1800","status":"CANCELLED","label":"Cancelled",
                     "createdAt":"2026-12-04T10:05:00Z"}
                    """.formatted(MIG_JOB_2);
            } else if (path.endsWith("/spreadsheet-imports/prepare") || path.endsWith("/remap")
                || path.endsWith("/execute") || path.endsWith("/resume")
                || (path.endsWith("/cancel") && path.contains("/spreadsheet-imports/"))) {
                String st = path.endsWith("/execute") ? "COMPLETED"
                    : (path.endsWith("/cancel") ? "CANCELLED" : "PREPARED");
                json = """
                    {"id":"%s","sourceFileName":"fy26-opening-ledgers.xlsx","targetType":"LEDGER","status":"%s",
                     "sheetName":"Sheet1","availableSheets":["Sheet1","Vouchers"],"headerRowIndex":1,
                     "totalUnits":5,"validUnits":4,"invalidUnits":1,"committedUnits":%d,
                     "formulaCellsDetected":true,"cachedFormulaPolicyAccepted":%s,
                     "units":[{"unitNumber":1,"rowNumber":2,"status":"INVALID","summary":"Cash row",
                      "validationErrors":[{"rowNumber":2,"cellRef":"C2","columnHeader":"Date",
                       "code":"MC-SPR-INVALID-DATE-1900-LEAP",
                       "message":"Excel 1900-02-29 invalid leap date rejected"}]}],
                     "createdAt":"2026-12-04T10:00:00Z"}
                    """.formatted(SHEET_BATCH_1, st, "COMPLETED".equals(st) ? 4 : 0,
                        path.endsWith("/execute") || path.endsWith("/remap"));
            } else if (path.endsWith("/spreadsheet-imports/batches") && "GET".equals(method)) {
                json = """
                    [{"id":"%s","sourceFileName":"fy26-opening-ledgers.xlsx","targetType":"LEDGER","status":"PREPARED",
                      "sheetName":"Sheet1","availableSheets":["Sheet1"],"headerRowIndex":1,
                      "totalUnits":5,"validUnits":4,"invalidUnits":1,"committedUnits":0,
                      "formulaCellsDetected":true,"cachedFormulaPolicyAccepted":false,"units":[],
                      "createdAt":"2026-12-04T10:00:00Z"}]
                    """.formatted(SHEET_BATCH_1);
            } else if (path.contains("/spreadsheet-imports/templates")) {
                if ("GET".equals(method)) {
                    json = """
                        [{"id":"%s","name":"Standard Ledger Template","targetType":"LEDGER","sheetName":"Sheet1",
                          "headerRowIndex":1,"duplicatePolicy":"REJECT","updatedAt":"2026-12-04T10:00:00Z"}]
                        """.formatted(SHEET_TMPL_1);
                } else if ("POST".equals(method)) {
                    json = """
                        {"id":"%s","name":"Opening Trial Balance Template","targetType":"LEDGER","sheetName":"Sheet1",
                         "headerRowIndex":1,"duplicatePolicy":"REJECT","updatedAt":"2026-12-04T10:00:00Z"}
                        """.formatted(SHEET_TMPL_1);
                } else {
                    status = 204;
                    json = "";
                }
            } else if (path.endsWith("/errors.csv")) {
                respType = "text/csv";
                rawBytes = "Row,Cell,Code,Value\n2,C2,MC-SPR-INVALID-DATE-1900-LEAP,'=SUM(A1)\n"
                    .getBytes(StandardCharsets.UTF_8);
            } else if (path.endsWith("/reconciliation.csv")) {
                respType = "text/csv";
                rawBytes = "BatchId,Valid,Invalid,Committed\n82000000,4,1,4\n".getBytes(StandardCharsets.UTF_8);
            } else if (path.endsWith("/exports/xml")) {
                json = """
                    {"fileName":"mc-export.xml","content":"<ENVELOPE><HEADER/></ENVELOPE>","recordCount":12}
                    """;
            } else if (path.endsWith("/exports/jsonex")) {
                json = """
                    {"fileName":"mc-export.json","content":"{\\"schema\\":\\"JSONEx-v1\\"}","recordCount":12,"format":"JSONEX"}
                    """;
            } else if (path.endsWith("/exports/excel") || path.endsWith("/exchange/sample-excel")) {
                respType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
                rawBytes = "PK\u0003\u0004XLSX".getBytes(StandardCharsets.UTF_8);
            } else if (path.endsWith("/imports/xml") || path.endsWith("/imports/jsonex")
                || path.endsWith("/imports/excel")) {
                json = """
                    {"status":"COMPLETED","ledgersImported":5,"vouchersImported":3,"exceptionsRecorded":1}
                    """;
            } else if (path.endsWith("/exchange/import-exceptions") && "GET".equals(method)) {
                json = """
                    [{"exceptionId":"EXC-001","sourceFormat":"XML","entityType":"VOUCHER","status":"OPEN",
                      "errorCode":"LEDGER_NOT_FOUND","errorMessage":"Unknown ledger ABC Traders","createdAt":"2026-12-04T10:00:00Z"}]
                    """;
            } else if (path.contains("/exchange/import-exceptions/") && path.endsWith("/resolve")) {
                json = """
                    {"exceptionId":"EXC-001","sourceFormat":"XML","entityType":"VOUCHER","status":"RESOLVED",
                     "errorCode":"LEDGER_NOT_FOUND","errorMessage":"Resolved","createdAt":"2026-12-04T10:00:00Z"}
                    """;
            } else if (path.endsWith("/exchange/sync-rules") && "GET".equals(method)) {
                json = """
                    [{"id":"%s","ruleName":"HO-Branch Nightly Sync","ruleType":"CLIENT","direction":"SEND_AND_RECEIVE",
                      "targetCompanyName":"Branch Co","status":"ACTIVE","lastRunStatus":"SUCCESS"}]
                    """.formatted(SYNC_RULE_1);
            } else if (path.endsWith("/exchange/sync-rules") && "POST".equals(method)) {
                json = """
                    {"id":"%s","ruleName":"HO-Branch Nightly Sync","ruleType":"CLIENT","direction":"SEND_AND_RECEIVE",
                     "targetCompanyName":"Branch Co","status":"ACTIVE","lastRunStatus":"NEVER"}
                    """.formatted(SYNC_RULE_1);
            } else if (path.contains("/exchange/sync-rules/") && path.endsWith("/execute")) {
                json = """
                    {"ruleId":"%s","status":"COMPLETED","vouchersSent":14,"vouchersReceived":8,"executedAt":"2026-12-04T10:15:00Z"}
                    """.formatted(SYNC_RULE_1);
            } else if (path.endsWith("/exchange/verify-data")) {
                json = """
                    {"companyId":"%s","companyName":"MoneyCraft Wave 8 Demo Ltd",
                     "trialBalanceDifference":"0.00","unbalancedVoucherCount":0,"unitMismatchCount":0,
                     "missingHsnOrGstinCount":0,"pendingImportExceptionCount":0,"readyForSplitOrSync":true,
                     "checks":[{"checkCode":"TB_BALANCE","checkTitle":"Double-Entry Trial Balance",
                      "status":"PASS","issueCount":0,"detail":"0.00 variance"}]}
                    """.formatted(COMPANY_ID);
            } else if (path.endsWith("/extensions/custom-fields") && "GET".equals(method)) {
                json = """
                    [{"id":"%s","namespace":"com.raster.erp.custom","ownerEntityType":"VOUCHER",
                      "fieldCode":"po_ref_code","label":"PO Reference Code","dataType":"TEXT",
                      "protectionClass":"STANDARD","uiAnchor":"VOUCHER_HEADER_EXTRA","requiredFlag":false,"active":true}]
                    """.formatted(CUSTOM_FIELD_1);
            } else if (path.contains("/extensions/custom-fields")) {
                if ("DELETE".equals(method)) {
                    status = 204;
                    json = "";
                } else {
                    json = """
                        {"id":"%s","namespace":"com.raster.erp.custom","ownerEntityType":"VOUCHER",
                         "fieldCode":"vendor_secret_code","label":"Vendor Secret Code","dataType":"TEXT",
                         "protectionClass":"SELECTED_PRIVATE","uiAnchor":"VOUCHER_HEADER_EXTRA","requiredFlag":false,"active":true}
                        """.formatted(CUSTOM_FIELD_1);
                }
            } else if (path.endsWith("/extensions/packages") && "GET".equals(method)) {
                json = """
                    [{"id":"%s","namespace":"com.raster.erp.gst.guard","displayName":"High-Value Invoice Guard Pack",
                      "status":"ACTIVE","versionNumber":1,"ruleCount":2,"customFieldCount":1,"updatedAt":"2026-12-04T10:00:00Z"}]
                    """.formatted(EXT_PKG_1);
            } else if (path.contains("/extensions/packages")) {
                String st = path.endsWith("/retire") ? "RETIRED"
                    : (path.endsWith("/suspend") ? "SUSPENDED"
                    : (path.endsWith("/activate") ? "ACTIVE" : "VALIDATED"));
                json = """
                    {"id":"%s","namespace":"com.raster.erp.gst.guard","displayName":"High-Value Invoice Guard Pack",
                     "status":"%s","versionNumber":1,"ruleCount":2,"customFieldCount":1,"updatedAt":"2026-12-04T10:00:00Z"}
                    """.formatted(EXT_PKG_1, st);
            } else if (path.endsWith("/extensions/evaluate-preview")) {
                if (body.contains("\"decisionTable\":{")) {
                    json = """
                        {"valid":true,"resultType":"DMN_OUTCOME","resultValue":"REQUIRE_CFO_APPROVAL",
                         "outcome":"REQUIRE_CFO_APPROVAL","matchedRuleIds":["R1"],"astDepth":4,"stepsConsumed":12,"messages":[]}
                        """;
                } else {
                    json = """
                        {"valid":true,"resultType":"EXACT_DECIMAL","resultValue":"30000.00",
                         "outcome":"30000.00","matchedRuleIds":[],"astDepth":3,"stepsConsumed":6,"messages":[]}
                        """;
                }
            } else if (path.endsWith("/extensions/tdl-imports") && "GET".equals(method)) {
                json = "[" + sampleTdlProjectJson() + "]";
            } else if (path.endsWith("/extensions/tdl-imports") && "POST".equals(method)) {
                json = sampleTdlProjectJson();
            } else if (path.contains("/extensions/tdl-imports/") && path.endsWith("/export")) {
                if (query.contains("format=CSV")) {
                    respType = "text/csv";
                    rawBytes = "Construct,Disposition\nMyPoNumber,AUTO_MAPPED_CUSTOM_FIELD\n"
                        .getBytes(StandardCharsets.UTF_8);
                } else {
                    rawBytes = "{\"projectId\":\"84000000\",\"dispositions\":5}".getBytes(StandardCharsets.UTF_8);
                }
            } else if (path.endsWith("/extensions/odbc/query")) {
                json = """
                    {"projection":"TRIAL_BALANCE","asOf":"2026-12-04T10:00:00Z","rowCount":1,
                     "columns":[{"name":"Ledger","dataType":"TEXT"},{"name":"Group","dataType":"TEXT"},
                      {"name":"ClosingCr","dataType":"EXACT_DECIMAL"}],
                     "rows":[{"Ledger":"Sales Account","Group":"Sales Accounts","ClosingCr":"500000.00"}]}
                    """;
            } else if (path.endsWith("/admin/principals") && "GET".equals(method)) {
                json = """
                    [{"id":"%s","username":"priya.ca","displayName":"Priya Chartered Accountant",
                      "email":"priya@example.in","status":"ENABLED","systemRoles":["SYSTEM_OPERATOR"],
                      "superAdmin":false,"grantCount":1,"createdAt":"2026-12-04T10:00:00Z"}]
                    """.formatted(PRINCIPAL_1);
            } else if (path.contains("/admin/principals")) {
                json = """
                    {"id":"%s","username":"priya.ca","displayName":"Priya Chartered Accountant",
                     "email":"priya@example.in","status":"DISABLED","systemRoles":["SYSTEM_OPERATOR"],
                     "superAdmin":false,"grantCount":1,"createdAt":"2026-12-04T10:00:00Z"}
                    """.formatted(PRINCIPAL_1);
            } else if (path.endsWith("/admin/service-keys") && "GET".equals(method)) {
                json = """
                    [{"keyId":"%s","label":"ERP Read Key","keyPrefix":"mc_sk_live_ab12","state":"ACTIVE",
                      "scopes":["report.read"],"endpointAllowlist":["/api/v1/companies/*/reports/*"],
                      "expiresAt":"2027-03-04T10:00:00Z","createdAt":"2026-12-04T10:00:00Z"}]
                    """.formatted(SERVICE_KEY_1);
            } else if (path.endsWith("/admin/service-keys") && "POST".equals(method)) {
                json = """
                    {"keyId":"%s","label":"ERP Integration Read-Only Key","keyPrefix":"mc_sk_live_ab12",
                     "plaintextKey":"mc_sk_live_ONE_TIME_SECRET_99999","scopes":["report.read"],
                     "expiresAt":"2027-03-04T10:00:00Z"}
                    """.formatted(SERVICE_KEY_1);
            } else if (path.contains("/admin/service-keys/") && path.endsWith("/revoke")) {
                json = "{\"state\":\"REVOKED\"}";
            } else if (path.endsWith("/auth/passkeys") && "GET".equals(method)) {
                json = """
                    [{"id":"%s","label":"MacBook Touch ID","aaguid":"00000000-0000-0000-0000-000000000000","state":"ACTIVE",
                      "createdAt":"2026-12-04T10:00:00Z"}]
                    """.formatted(PASSKEY_1);
            } else if (path.contains("/auth/passkeys/") && "DELETE".equals(method)) {
                status = 204;
                json = "";
            } else if (path.endsWith("/admin/oidc/issuers") && "GET".equals(method)) {
                json = """
                    [{"issuerId":"%s","displayName":"Corporate Keycloak","issuerUri":"https://sso.corp.local",
                      "clientId":"moneycraft","state":"ENABLED"}]
                    """.formatted(OIDC_ISSUER_1);
            } else if (path.contains("/admin/oidc/issuers/")) {
                json = """
                    {"issuerId":"%s","displayName":"Corporate Keycloak","issuerUri":"https://sso.corp.local",
                     "clientId":"moneycraft","state":"DISABLED"}
                    """.formatted(OIDC_ISSUER_1);
            } else if (path.endsWith("/admin/oidc/links") && "GET".equals(method)) {
                json = """
                    [{"id":"%s","issuerId":"%s","username":"priya.ca","externalSubject":"sub-999","status":"ACTIVE"}]
                    """.formatted(OIDC_LINK_1, OIDC_ISSUER_1);
            } else if (path.endsWith("/auth/mfa/totp") && "GET".equals(method)) {
                json = "{\"enrolled\":false,\"state\":\"NONE\",\"remainingRecoveryCodes\":0}";
            } else if (path.endsWith("/auth/mfa/totp/enroll")) {
                json = """
                    {"factorId":"%s","label":"Authenticator App",
                     "otpauthUri":"otpauth://totp/MoneyCraft:owner?secret=JBSWY3DPEHPK3PXP",
                     "base32Secret":"JBSWY3DPEHPK3PXP","recoveryCodesOnce":["MC-REC-1111","MC-REC-2222"]}
                    """.formatted(TOTP_FACTOR_1);
            } else if (path.endsWith("/auth/mfa/totp/verify")) {
                json = "{\"enrolled\":true,\"state\":\"ACTIVE\",\"remainingRecoveryCodes\":2}";
            } else if (path.endsWith("/auth/mfa/totp") && "DELETE".equals(method)) {
                status = 204;
                json = "";
            } else if (path.endsWith("/fiscal-years") && "GET".equals(method)) {
                json = """
                    [{"id":"%s","label":"FY 2026-27","startDate":"2026-04-01","endDate":"2027-03-31",
                      "closed":false,"state":"OPEN","version":1}]
                    """.formatted(FY_ID_1);
            } else if (path.endsWith("/periods") && "GET".equals(method)) {
                json = """
                    [{"id":"%s","fiscalYearId":"%s","periodCode":"2026-04","startDate":"2026-04-01",
                      "endDate":"2026-04-30","state":"OPEN","version":1,"etag":"\\"v1\\""}]
                    """.formatted(PERIOD_ID_1, FY_ID_1);
            } else if (path.contains("/periods/") && "PATCH".equals(method)) {
                json = """
                    {"id":"%s","fiscalYearId":"%s","periodCode":"2026-04","startDate":"2026-04-01",
                     "endDate":"2026-04-30","state":"SOFT_LOCKED","version":2,"etag":"\\"v2\\""}
                    """.formatted(PERIOD_ID_1, FY_ID_1);
            } else if (path.contains("/fiscal-years/") && path.endsWith("/lock")) {
                json = """
                    {"id":"%s","label":"FY 2026-27","startDate":"2026-04-01","endDate":"2027-03-31",
                     "closed":true,"state":"CLOSED","version":2}
                    """.formatted(FY_ID_1);
            } else if (path.endsWith("/data/backups") && "GET".equals(method)) {
                json = """
                    [{"id":"%s","label":"Manual Backup","status":"COMPLETED","sizeBytes":4096,
                      "sha256Hex":"abcdef0123456789","encrypted":false,"includeEditLog":true,
                      "createdAt":"2026-12-04T10:00:00Z"}]
                    """.formatted(BACKUP_ID_1);
            } else if (path.endsWith("/data/backups") && "POST".equals(method)) {
                json = """
                    {"id":"%s","label":"Manual Backup","status":"COMPLETED","sizeBytes":4096,
                     "sha256Hex":"abcdef0123456789","encrypted":false,"includeEditLog":true,
                     "createdAt":"2026-12-04T10:00:00Z"}
                    """.formatted(BACKUP_ID_1);
            } else if (path.contains("/data/backups/") && path.endsWith("/download")) {
                respType = "application/zip";
                rawBytes = "PK\u0003\u0004MCBAK".getBytes(StandardCharsets.UTF_8);
            } else if (path.endsWith("/data/restore")) {
                json = """
                    {"companyId":"%s","companyCode":"REST-01","companyLegalName":"Restored Books",
                     "mode":"NEW_COMPANY","restoredVouchers":120,"restoredLedgers":42,
                     "sha256Hex":"abcdef0123456789","restoredAt":"2026-12-04T10:15:00Z"}
                    """.formatted(UUID.randomUUID());
            } else if (path.endsWith("/data/split/jobs") && "GET".equals(method)) {
                json = "[]";
            } else if (path.endsWith("/data/split/preview") || path.endsWith("/data/split")) {
                json = """
                    {"id":"%s","splitDate":"2026-10-01","status":"%s","preCheckPassed":true,
                     "carryForwardLedgerCount":42,"openingTbDr":"1000000.00","openingTbCr":"1000000.00",
                     "varianceAmount":"0.00","period1CompanyCode":"FY26-H1","period2CompanyCode":"FY26-H2",
                     "createdAt":"2026-12-04T10:20:00Z"}
                    """.formatted(SPLIT_JOB_1, path.endsWith("/preview") ? "PREVIEWED" : "COMPLETED");
            } else if (path.endsWith("/data/repair/runs") && "GET".equals(method)) {
                json = "[]";
            } else if (path.endsWith("/data/repair") && "POST".equals(method)) {
                json = """
                    {"id":"%s","mode":"SAFE_REBUILD","status":"COMPLETED","checkedLedgers":42,
                     "recomputedSnapshots":42,"rebuiltIndexes":6,"hashChainVerified":true,
                     "summary":"Rebuilt snapshots & verified MC-AUDIT-2 hash chain","executedAt":"2026-12-04T10:22:00Z"}
                    """.formatted(UUID.randomUUID());
            } else if (path.endsWith("/admin/quarantine/recover") && "POST".equals(method)) {
                json = "{\"status\":\"UP\",\"securityState\":\"NORMAL\"}";
            } else if (path.contains("/reports/") && path.endsWith("/pdf")) {
                respType = "application/pdf";
                rawBytes = "%PDF-1.7\n%MoneyCraft Wave 8 PDF\n".getBytes(StandardCharsets.UTF_8);
            }

            byte[] out = rawBytes != null ? rawBytes : json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", respType);
            if (status == 204) {
                exchange.sendResponseHeaders(204, -1);
            } else {
                exchange.sendResponseHeaders(status, out.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(out);
                }
            }
        });
        server.start();

        URI hostOrigin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        AdmittedNativeIssuerProfile issuerProfile = HostNativeIssuerFactory.forHostOrigin(hostOrigin, true);
        InMemoryAccessTokenHolder tokenHolder = new InMemoryAccessTokenHolder();
        tokenHolder.storeInMemory(
            hostOrigin, hostOrigin.toString(), issuerProfile.clientId(),
            "operator-wave8", "mc_nat_at_wave8", "id_token_wave8", Instant.now().plusSeconds(3600)
        );
        PlatformSecretStoreCredentialVault vault = new PlatformSecretStoreCredentialVault(
            hostOrigin, issuerProfile.clientId(), "wave8-test", tokenHolder,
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
        DesktopPreferencesManager prefsManager = new DesktopPreferencesManager(
            hostOrigin,
            tempDir.resolve("prefs-w8-" + UUID.randomUUID()),
            "mc-swing-default-en-gb",
            registry,
            () -> false
        );
        PrintAttemptLedger printLedger = new PrintAttemptLedger(
            tempDir.resolve("ledger-w8-" + UUID.randomUUID() + ".enc"), key
        );
        ScaleAndBarcodeCaptureManager captureManager = new ScaleAndBarcodeCaptureManager(registry);
        ContextualHelpCatalog helpCatalog = new ContextualHelpCatalog();
        ContextEpochGuard epochGuard = new ContextEpochGuard();

        MoneyCraftDesktopFrame[] holder = new MoneyCraftDesktopFrame[1];
        DesktopSessionCoordinator[] coordHolder = new DesktopSessionCoordinator[1];
        SwingUtilities.invokeAndWait(() -> {
            MoneyCraftDesktopFrame frame = new MoneyCraftDesktopFrame(
                theme, registry, printLedger, captureManager, prefsManager, helpCatalog, epochGuard, null
            );
            DesktopSessionCoordinator coordinator = new DesktopSessionCoordinator(
                apiClient, authClient, issuerProfile,
                frame.epochGuard(), frame.preferencesManager(), frame.commandRegistry()
            );
            frame.attachSessionCoordinator(coordinator);
            coordinator.setSuperAdmin(true);
            coordinator.selectCompany(new CompanyDto(
                COMPANY_ID, "100000", "MoneyCraft Wave 8 Demo Ltd", "MoneyCraft Wave 8 Demo Ltd",
                "IN", "33", "INR", "\u20B9", 2, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 1), 1L
            ), "\"1\"");
            holder[0] = frame;
            coordHolder[0] = coordinator;
        });
        waitForEdt(60);
        return new TestHarness(server, coordHolder[0], holder[0], requests, migrationZeroVariance);
    }

    private static String sampleTdlProjectJson() {
        return """
            {"id":"%s","companyId":"%s","projectName":"Custom Invoice UDF Migration","fileName":"invoice-udf.tdl",
             "sourceVersionClaim":"7.2","status":"ANALYZED",
             "summaryCounts":{"AUTO_MAPPED_CUSTOM_FIELD":1,"AUTO_MAPPED_FEEL_OR_DMN":1,
              "AUTO_MAPPED_PRINT_TEMPLATE":1,"GUIDED_CONVERSION_REQUIRED":1,"UNSUPPORTED_REQUIRES_CORE_WORKFLOW":1},
             "constructs":[
               {"constructSeq":1,"constructType":"UDF","identifier":"MyPoNumber","sourceFile":"invoice-udf.tdl",
                "startLine":1,"endLine":2,"disposition":"AUTO_MAPPED_CUSTOM_FIELD",
                "targetComponent":"CustomField:po_ref","explanation":"Mapped cleanly to custom field"},
               {"constructSeq":2,"constructType":"FORMULA","identifier":"HighValueRule","sourceFile":"invoice-udf.tdl",
                "startLine":4,"endLine":6,"disposition":"AUTO_MAPPED_FEEL_OR_DMN",
                "targetComponent":"FEEL:amount>500000","explanation":"Pure BigDecimal FEEL rule"},
               {"constructSeq":3,"constructType":"PART","identifier":"InvoiceHeader","sourceFile":"invoice-udf.tdl",
                "startLine":8,"endLine":10,"disposition":"AUTO_MAPPED_PRINT_TEMPLATE",
                "targetComponent":"PrintSlot:HEADER","explanation":"Mapped to print slot"},
               {"constructSeq":4,"constructType":"REPORT","identifier":"CustomReport","sourceFile":"invoice-udf.tdl",
                "startLine":12,"endLine":15,"disposition":"GUIDED_CONVERSION_REQUIRED",
                "targetComponent":"ODBC:TRIAL_BALANCE","explanation":"Use ODBC projection"},
               {"constructSeq":5,"constructType":"COM_CALL","identifier":"DllHook","sourceFile":"invoice-udf.tdl",
                "startLine":17,"endLine":19,"disposition":"UNSUPPORTED_REQUIRES_CORE_WORKFLOW",
                "targetComponent":"NONE","explanation":"Native DLL hooks disabled by security model"}
             ],"parityMatrix":[
               {"rowNo":1,"sourceRef":"invoice-udf.tdl:1","constructIdentifier":"MyPoNumber",
                "requiredBehaviour":"Store PO ref","targetComponent":"CustomField:po_ref",
                "disposition":"AUTO_MAPPED_CUSTOM_FIELD","executionStatus":"READY"},
               {"rowNo":2,"sourceRef":"invoice-udf.tdl:4","constructIdentifier":"HighValueRule",
                "requiredBehaviour":"High value guard","targetComponent":"FEEL:amount>500000",
                "disposition":"AUTO_MAPPED_FEEL_OR_DMN","executionStatus":"READY"},
               {"rowNo":3,"sourceRef":"invoice-udf.tdl:8","constructIdentifier":"InvoiceHeader",
                "requiredBehaviour":"Header layout","targetComponent":"PrintSlot:HEADER",
                "disposition":"AUTO_MAPPED_PRINT_TEMPLATE","executionStatus":"READY"},
               {"rowNo":4,"sourceRef":"invoice-udf.tdl:12","constructIdentifier":"CustomReport",
                "requiredBehaviour":"Custom report","targetComponent":"ODBC:TRIAL_BALANCE",
                "disposition":"GUIDED_CONVERSION_REQUIRED","executionStatus":"MANUAL"},
               {"rowNo":5,"sourceRef":"invoice-udf.tdl:17","constructIdentifier":"DllHook",
                "requiredBehaviour":"COM DLL call","targetComponent":"NONE",
                "disposition":"UNSUPPORTED_REQUIRES_CORE_WORKFLOW","executionStatus":"BLOCKED"}
             ],"createdAt":"2026-12-04T10:00:00Z"}
            """.formatted(TDL_PROJ_1, COMPANY_ID);
    }

    private record RecordedRequest(
        String method,
        String path,
        String query,
        String body,
        String idempotencyKey,
        String ifMatch,
        String stepUpToken,
        String stepUpProof,
        String contentType
    ) {
    }

    private record TestHarness(
        HttpServer server,
        DesktopSessionCoordinator coordinator,
        MoneyCraftDesktopFrame frame,
        CopyOnWriteArrayList<RecordedRequest> requests,
        AtomicBoolean migrationZeroVariance
    ) {
        RecordedRequest findLast(String method, String pathSuffix) {
            for (int i = requests.size() - 1; i >= 0; i--) {
                RecordedRequest r = requests.get(i);
                if (method.equals(r.method) && r.path.endsWith(pathSuffix)) {
                    return r;
                }
            }
            return null;
        }

        void close() {
            server.stop(0);
        }
    }
}
