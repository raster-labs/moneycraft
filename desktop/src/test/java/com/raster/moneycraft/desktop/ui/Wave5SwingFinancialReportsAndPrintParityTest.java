package com.raster.moneycraft.desktop.ui;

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
import com.raster.moneycraft.desktop.device.CompletionEvidenceSource;
import com.raster.moneycraft.desktop.device.PagePrintAdapter;
import com.raster.moneycraft.desktop.device.PrintAttemptLedger;
import com.raster.moneycraft.desktop.device.PrintAttemptRecord;
import com.raster.moneycraft.desktop.device.PrintAttemptState;
import com.raster.moneycraft.desktop.device.ScaleAndBarcodeCaptureManager;
import com.raster.moneycraft.desktop.help.ContextualHelpCatalog;
import com.raster.moneycraft.desktop.keyboard.DesktopCommandRegistry;
import com.raster.moneycraft.desktop.keyboard.ModalActionSpec;
import com.raster.moneycraft.desktop.preferences.DesktopPreferencesManager;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.print.DocFlavor;
import javax.swing.Action;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Comprehensive Wave 5 Java 25 Swing Desktop parity proof covering ALL 5 Wave 5 Swing gaps
 * ({@code GAP-W5-SWG-001} through {@code GAP-W5-SWG-005}) against the exact shipped Spring Boot 4.1
 * {@code /api/v1} wire contracts and server-admitted {@code UiPreferencesService} registries.
 */
final class Wave5SwingFinancialReportsAndPrintParityTest {

    private static final UUID COMPANY_ID = UUID.fromString("55555555-1111-4111-8111-555555555501");
    private static final UUID GRP_CAPITAL_ID = UUID.fromString("55555555-2222-4222-8222-555555555501");
    private static final UUID GRP_CURRENT_ASSETS_ID = UUID.fromString("55555555-2222-4222-8222-555555555502");
    private static final UUID GRP_SUNDRY_DEBTORS_ID = UUID.fromString("55555555-2222-4222-8222-555555555503");
    private static final UUID GRP_CURRENT_LIAB_ID = UUID.fromString("55555555-2222-4222-8222-555555555504");
    private static final UUID GRP_SALES_ID = UUID.fromString("55555555-2222-4222-8222-555555555505");
    private static final UUID GRP_INDIRECT_EXP_ID = UUID.fromString("55555555-2222-4222-8222-555555555506");
    private static final UUID LDG_ALPHA_DEBTOR_ID = UUID.fromString("55555555-3333-4333-8333-555555555501");
    private static final UUID LDG_CASH_ID = UUID.fromString("55555555-3333-4333-8333-555555555502");
    private static final UUID LDG_SALES_18_ID = UUID.fromString("55555555-3333-4333-8333-555555555503");
    private static final UUID LDG_UNMAPPED_ID = UUID.fromString("55555555-3333-4333-8333-555555555504");
    private static final UUID VCH_SALES_ID = UUID.fromString("55555555-4444-4444-8444-555555555501");
    private static final UUID VCH_POST_DATED_ID = UUID.fromString("55555555-4444-4444-8444-555555555502");
    private static final UUID ITEM_WIDGET_ID = UUID.fromString("55555555-5555-4555-8555-555555555501");
    private static final UUID COST_CAT_ID = UUID.fromString("55555555-6666-4666-8666-555555555501");
    private static final UUID COST_CENTRE_ID = UUID.fromString("55555555-6666-4666-8666-555555555502");

    private static final byte[] REAL_SERVER_PDF_BYTES = (
        "%PDF-1.7\n%MoneyCraft-Deterministic-Signed-Statement-PDF\n"
            + "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n"
            + "2 0 obj << /Type /Pages /Count 1 /Kids [3 0 R] >> endobj\n"
            + "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] >> endobj\n"
            + "%%EOF\n"
    ).getBytes(StandardCharsets.UTF_8);

    private static final byte[] REAL_DUPLICATE_PDF_BYTES = (
        "%PDF-1.7\n%MoneyCraft-DUPLICATE-WATERMARK-REPRINT-PDF\n"
            + "1 0 obj << /Type /Catalog /Pages 2 0 R /Watermark (DUPLICATE / REPRINT) >> endobj\n"
            + "2 0 obj << /Type /Pages /Count 1 /Kids [3 0 R] >> endobj\n"
            + "%%EOF\n"
    ).getBytes(StandardCharsets.UTF_8);

    private static final byte[] REAL_SCHEDULE_III_XLSX_BYTES = new byte[]{
        0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00, 0x08, 0x00,
        'S', 'c', 'h', 'e', 'd', 'u', 'l', 'e', '-', 'I', 'I', 'I', '-', 'X', 'L', 'S', 'X'
    };

    @TempDir
    Path tempDir;

    // =========================================================================
    // GAP-W5-SWG-001: Real PagePrintAdapter, RawDevicePrintCompiler,
    //                 PrintAttemptLedger, PDF/XLSX Disk Save & Persistent Print Config
    // =========================================================================

    @Test
    void gap001_realPagePrintAdapterRawDeviceCompilerPrintAttemptLedgerPdfSaveAndPersistentPrintConfig()
        throws Exception {
        try (MockWave5Server server = new MockWave5Server()) {
            PrintAttemptLedger ledger = newLedger();
            MoneyCraftDesktopFrame frame = createConnectedFrame(server, ledger);
            ReportsWorkbenchPanel reports = frame.reportsWorkbenchPanel();

            List<byte[]> submittedOsPdfs = new CopyOnWriteArrayList<>();
            List<byte[]> submittedRawStreams = new CopyOnWriteArrayList<>();
            frame.printCoordinator().setSelectedPrinterDestination("Mock-PDF-Spooler");
            frame.printCoordinator().setOsPagePrintBackend(new PagePrintAdapter.OsPagePrintBackend() {
                @Override
                public PagePrintAdapter.OsServiceCapability inspectServiceCapability(
                    String serviceName,
                    DocFlavor requiredFlavor
                ) {
                    return new PagePrintAdapter.OsServiceCapability(true, true, List.of("application/pdf"));
                }

                @Override
                public PagePrintAdapter.OsSubmissionOutcome submitPdfJob(
                    String serviceName,
                    String jobName,
                    byte[] pdfBytes
                ) {
                    submittedOsPdfs.add(pdfBytes.clone());
                    return new PagePrintAdapter.OsSubmissionOutcome(
                        true,
                        false,
                        "Transferred " + pdfBytes.length + " bytes to " + serviceName
                    );
                }
            });
            frame.printCoordinator().setRawDeviceTransport((profile, destination, rawBytes) -> {
                submittedRawStreams.add(rawBytes.clone());
                return new DesktopPrintCoordinator.RawSubmissionOutcome(
                    true,
                    false,
                    "Dispatched raw " + profile.commandLanguage() + " (" + rawBytes.length + " bytes)"
                );
            });
            frame.printCoordinator().setExportTargetResolver(name -> tempDir.resolve("exports").resolve(name));

            // 1. Persistent Company Print Configuration (GET + PUT /print-config with ETag / If-Match)
            server.requests.clear();
            long cfgGen = onEdtGet(frame::openPrintConfigurationModal);
            awaitCondition(() -> server.hasRequest("GET", "/print-config")
                && frame.isPrintConfigLoadedFromServer()
                && "TAX INVOICE — ABC & CO".equals(frame.printConfigInvoiceTitleField().getText()), 8000);
            assertEquals("\"v1\"", onEdtGet(frame::cachedPrintConfigEtag));

            onEdt(() -> {
                frame.printConfigPaperBox().setSelectedItem("A5");
                frame.printConfigOrientBox().setSelectedItem("LANDSCAPE");
                frame.printConfigCopiesField().setText("2");
                frame.printConfigInvoiceTitleField().setText("PROFORMA TAX INVOICE");
                frame.printConfigWatermarkField().setText("CONFIDENTIAL");
                frame.printConfigFooterField().setText("Subject to Bengaluru Jurisdiction");
            });

            pressModalChar(frame, cfgGen, KeyEvent.VK_A, 'a');
            awaitCondition(() -> server.hasRequest("PUT", "/print-config")
                && "\"v2\"".equals(frame.cachedPrintConfigEtag()), 8000);
            MockRequest putCfg = server.lastRequest("PUT", "/print-config");
            assertEquals("\"v1\"", putCfg.ifMatch());
            assertNotNull(putCfg.idempotencyKey());
            assertTrue(putCfg.body().contains("\"paperSize\":\"A5\""));
            assertTrue(putCfg.body().contains("\"orientation\":\"LANDSCAPE\""));
            assertTrue(putCfg.body().contains("\"invoiceTitle\":\"PROFORMA TAX INVOICE\""));
            assertTrue(putCfg.body().contains("\"watermarkText\":\"CONFIDENTIAL\""));

            // 2. Exact active report PDF slug across 5 reports (NEVER hardcoded "trial-balance"!)
            String[][] routeAndSlug = {
                {"REPORT:BALANCE_SHEET", "/reports/balance-sheet/pdf"},
                {"REPORT:PROFIT_AND_LOSS", "/reports/profit-and-loss/pdf"},
                {"REPORT:SCHEDULE_III", "/reports/schedule-iii/pdf"},
                {"STATEMENT:COST_CENTRES", "/reports/cost-centres/pdf"},
                {"BOOK:SALES_REGISTER", "/reports/account-book/pdf"}
            };
            for (String[] pair : routeAndSlug) {
                server.requests.clear();
                submittedOsPdfs.clear();
                onEdt(() -> {
                    reports.activateRoute(pair[0], () -> { });
                    frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
                });
                int beforeAttempts = ledger.listAttemptsForCompany(COMPANY_ID).size();

                long outGen = onEdtGet(() -> frame.openReportOutputModal(
                    frame::executeDefaultPrintDispatch,
                    frame::executeDefaultPdfExportDispatch
                ));
                pressModalChar(frame, outGen, KeyEvent.VK_P, 'p');

                awaitCondition(() -> server.hasRequest("POST", pair[1]) && submittedOsPdfs.size() == 1, 8000);
                assertArrayEquals(REAL_SERVER_PDF_BYTES, submittedOsPdfs.get(0));
                assertTrue(submittedOsPdfs.get(0).length > 100, "Must never dispatch 16-byte dummy PDF");

                List<PrintAttemptRecord> after = ledger.listAttemptsForCompany(COMPANY_ID);
                assertEquals(beforeAttempts + 1, after.size());
                PrintAttemptRecord rec = after.get(after.size() - 1);
                assertEquals(PrintAttemptState.SUBMITTED, rec.state());
                assertEquals(CompletionEvidenceSource.SPOOLER_DATA_TRANSFERRED, rec.evidenceSource());
                assertEquals(sha256Hex(REAL_SERVER_PDF_BYTES), rec.payloadSha256Hex());
                assertFalse(rec.reprint());
            }

            // 3. Real PDF file save (never discarding byte[])
            server.requests.clear();
            onEdt(() -> {
                reports.activateRoute("REPORT:BALANCE_SHEET", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            long expGen = onEdtGet(() -> frame.openReportOutputModal(
                frame::executeDefaultPrintDispatch,
                frame::executeDefaultPdfExportDispatch
            ));
            pressModalChar(frame, expGen, KeyEvent.VK_E, 'e');
            awaitCondition(() -> frame.printCoordinator().lastExportedPdfPath().isPresent(), 8000);
            Path savedPdf = frame.printCoordinator().lastExportedPdfPath().orElseThrow();
            assertTrue(Files.exists(savedPdf), "Exported PDF must be written to disk");
            assertArrayEquals(REAL_SERVER_PDF_BYTES, Files.readAllBytes(savedPdf));
            assertTrue(savedPdf.getFileName().toString().contains("balance-sheet"));

            // 4. Schedule III Export Excel (.xlsx) via report.output [X]
            server.requests.clear();
            onEdt(() -> {
                reports.activateRoute("REPORT:SCHEDULE_III", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            long s3OutGen = onEdtGet(() -> frame.openReportOutputModal(
                frame::executeDefaultPrintDispatch,
                frame::executeDefaultPdfExportDispatch
            ));
            assertTrue(frame.commandRegistry().activeModalActions().stream()
                .anyMatch(a -> "print.exportExcel".equals(a.commandId())));
            pressModalChar(frame, s3OutGen, KeyEvent.VK_X, 'x');
            awaitCondition(() -> frame.printCoordinator().lastExportedExcelPath().isPresent(), 8000);
            Path savedXlsx = frame.printCoordinator().lastExportedExcelPath().orElseThrow();
            assertTrue(Files.exists(savedXlsx), "Schedule III Excel workbook must be written to disk");
            assertArrayEquals(REAL_SCHEDULE_III_XLSX_BYTES, Files.readAllBytes(savedXlsx));

            // 5. Real RawDevicePrintCompiler dispatch (ESC/POS + Dot-Matrix ESC/P) + PrintAttemptLedger
            submittedRawStreams.clear();
            onEdt(() -> {
                frame.showView(MoneyCraftDesktopFrame.VIEW_DEVICE_CONSOLE);
                assertTrue(frame.refreshDiscoveredOsPrintersIntoCombo() >= 0);
                frame.deviceProfileComboBox().setSelectedItem(DesktopPrintCoordinator.OutputProfileKind.EPSON_ESC_POS);
                frame.executeDefaultPrintDispatch();
            });
            assertEquals(1, submittedRawStreams.size());
            assertTrue(submittedRawStreams.get(0).length > 20);
            assertEquals(0x1B, submittedRawStreams.get(0)[0] & 0xFF, "ESC/POS stream must start with ESC");

            onEdt(() -> {
                frame.deviceProfileComboBox().setSelectedItem(DesktopPrintCoordinator.OutputProfileKind.DOT_MATRIX_ESC_P);
                frame.executeDefaultPrintDispatch();
            });
            assertEquals(2, submittedRawStreams.size());
            assertEquals(0x1B, submittedRawStreams.get(1)[0] & 0xFF, "ESC/P stream must start with ESC");

            // 6. Real Audited Duplicate Reprint (re-fetches server PDF with duplicateWatermark=true — ZERO dummy bytes!)
            onEdt(() -> {
                frame.deviceProfileComboBox().setSelectedItem(DesktopPrintCoordinator.OutputProfileKind.OS_PAGE_PDF);
                reports.activateRoute("REPORT:PROFIT_AND_LOSS", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
                submittedOsPdfs.clear();
                frame.executeDefaultPrintDispatch();
            });
            awaitCondition(() -> submittedOsPdfs.size() == 1, 8000);

            server.requests.clear();
            submittedOsPdfs.clear();
            int beforeReprintCount = ledger.listAttemptsForCompany(COMPANY_ID).size();
            onEdt(() -> frame.executeAuditedReprint("Customer lost original tax copy"));
            awaitCondition(() -> submittedOsPdfs.size() == 1, 8000);
            MockRequest dupPdfReq = server.lastRequest("POST", "/reports/profit-and-loss/pdf");
            assertNotNull(dupPdfReq);
            assertTrue(dupPdfReq.body().contains("\"duplicateWatermark\":true"));
            assertArrayEquals(REAL_DUPLICATE_PDF_BYTES, submittedOsPdfs.get(0));
            List<PrintAttemptRecord> afterReprint = ledger.listAttemptsForCompany(COMPANY_ID);
            assertEquals(beforeReprintCount + 1, afterReprint.size());
            PrintAttemptRecord reprintRec = afterReprint.get(afterReprint.size() - 1);
            assertTrue(reprintRec.reprint());
            assertEquals(sha256Hex(REAL_DUPLICATE_PDF_BYTES), reprintRec.payloadSha256Hex());
        }
    }

    @Test
    void retryRound1_printConfigExplicitClearCopies15RgbHexAndPurchaseBillsPendingPdfType() throws Exception {
        try (MockWave5Server server = new MockWave5Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server, newLedger());
            ReportsWorkbenchPanel reports = frame.reportsWorkbenchPanel();
            frame.printCoordinator().setExportTargetResolver(name -> tempDir.resolve("exports-r1").resolve(name));

            // 1. DEFECT-W5-004: Save LEGAL paper, defaultCopies=15 (not clamped to 10), #068 3-hex accent (not clobbered!)
            //    plus populated optional fields (watermark, logo, bank override, terms, footer)
            server.requests.clear();
            long gen1 = onEdtGet(frame::openPrintConfigurationModal);
            awaitCondition(() -> server.hasRequest("GET", "/print-config")
                && frame.isPrintConfigLoadedFromServer()
                && "TAX INVOICE — ABC & CO".equals(frame.printConfigInvoiceTitleField().getText()), 8000);

            onEdt(() -> {
                frame.printConfigPaperBox().setSelectedItem("LEGAL");
                frame.printConfigCopiesField().setText("15");
                frame.printConfigAccentField().setText("#068");
                frame.printConfigWatermarkField().setText("CONFIDENTIAL");
                frame.printConfigLogoField().setText("data:image/png;base64,iVBORw0KGgo=");
                frame.printConfigBankOverrideField().setText("SBI Current A/c 123456");
                frame.printConfigTermsField().setText("Net 30 Days");
                frame.printConfigFooterField().setText("Subject to Chennai Jurisdiction");
            });

            pressModalChar(frame, gen1, KeyEvent.VK_A, 'a');
            awaitCondition(() -> server.hasRequest("PUT", "/print-config")
                && "\"v2\"".equals(frame.cachedPrintConfigEtag()), 8000);
            MockRequest put1 = server.lastRequest("PUT", "/print-config");
            assertTrue(put1.body().contains("\"paperSize\":\"LEGAL\""), "LEGAL paper size must be preserved");
            assertTrue(put1.body().contains("\"defaultCopies\":15"), "defaultCopies=15 must not clamp to 10");
            assertTrue(put1.body().contains("\"accentColorHex\":\"#068\""), "3-hex #RGB accent must not be clobbered");

            // 2. DEFECT-W5-002: Re-open and CLEAR all optional fields -> MUST send explicit "" (NEVER null) so server clears to NULL
            server.requests.clear();
            long gen2 = onEdtGet(frame::openPrintConfigurationModal);
            awaitCondition(() -> server.hasRequest("GET", "/print-config")
                && frame.isPrintConfigLoadedFromServer()
                && "CONFIDENTIAL".equals(frame.printConfigWatermarkField().getText()), 8000);

            onEdt(() -> {
                frame.printConfigWatermarkField().setText("");
                frame.printConfigLogoField().setText("");
                frame.printConfigBankOverrideField().setText("");
                frame.printConfigTermsField().setText("");
                frame.printConfigFooterField().setText("");
            });

            pressModalChar(frame, gen2, KeyEvent.VK_A, 'a');
            awaitCondition(() -> server.hasRequest("PUT", "/print-config")
                && "\"v3\"".equals(frame.cachedPrintConfigEtag()), 8000);
            MockRequest put2 = server.lastRequest("PUT", "/print-config");
            assertTrue(put2.body().contains("\"watermarkText\":\"\""), "Cleared watermarkText must serialize as \"\"");
            assertTrue(put2.body().contains("\"companyLogoDataUri\":\"\""), "Cleared companyLogoDataUri must serialize as \"\"");
            assertTrue(put2.body().contains("\"bankDetailsOverride\":\"\""), "Cleared bankDetailsOverride must serialize as \"\"");
            assertTrue(put2.body().contains("\"termsAndConditions\":\"\""), "Cleared termsAndConditions must serialize as \"\"");
            assertTrue(put2.body().contains("\"footerNote\":\"\""), "Cleared footerNote must serialize as \"\"");

            // Confirm server persisted NULLs and re-opening modal shows empty cleared values (never resurrected!)
            server.requests.clear();
            long gen3 = onEdtGet(frame::openPrintConfigurationModal);
            awaitCondition(() -> server.hasRequest("GET", "/print-config")
                && frame.isPrintConfigLoadedFromServer(), 8000);
            onEdt(() -> {
                assertEquals("", frame.printConfigWatermarkField().getText());
                assertEquals("", frame.printConfigLogoField().getText());
                assertEquals("", frame.printConfigBankOverrideField().getText());
                assertEquals("", frame.printConfigTermsField().getText());
                assertEquals("", frame.printConfigFooterField().getText());
            });
            pressModalChar(frame, gen3, KeyEvent.VK_C, 'c');

            // 3. DEFECT-W5-005: INV_BOOK:PURCHASE_BILLS_PENDING PDF export MUST send type=PURCHASE_ORDER (and SALES_ORDER for sales)
            server.requests.clear();
            onEdt(() -> {
                reports.activateRoute("INV_BOOK:PURCHASE_BILLS_PENDING", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
                frame.executeDefaultPdfExportDispatch();
            });
            awaitCondition(() -> server.hasRequest("POST", "/reports/bills-pending/pdf"), 8000);
            MockRequest poPdfReq = server.lastRequest("POST", "/reports/bills-pending/pdf");
            assertNotNull(poPdfReq);
            assertTrue(
                poPdfReq.body().contains("\"type\":\"PURCHASE_ORDER\""),
                "Purchase Bills Pending PDF must pass type=PURCHASE_ORDER to DeterministicPdfPrintService"
            );

            server.requests.clear();
            onEdt(() -> {
                reports.activateRoute("INV_BOOK:SALES_BILLS_PENDING", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
                frame.executeDefaultPdfExportDispatch();
            });
            awaitCondition(() -> server.hasRequest("POST", "/reports/bills-pending/pdf"), 8000);
            MockRequest soPdfReq = server.lastRequest("POST", "/reports/bills-pending/pdf");
            assertNotNull(soPdfReq);
            assertTrue(
                soPdfReq.body().contains("\"type\":\"SALES_ORDER\""),
                "Sales Bills Pending PDF must pass type=SALES_ORDER to DeterministicPdfPrintService"
            );
        }
    }

    // =========================================================================
    // GAP-W5-SWG-002: Multi-Row Financial Statements, Schedule III, Cash/Funds Flow,
    //                 Ratios (all 6 new metrics), Ageing/On-Account, Cost Centres & Statistics
    // =========================================================================

    @Test
    void gap002_multiRowFinancialStatementsScheduleIiiCashFundsFlowRatiosAgeingCostCentresAndStatistics()
        throws Exception {
        try (MockWave5Server server = new MockWave5Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server, newLedger());
            ReportsWorkbenchPanel reports = frame.reportsWorkbenchPanel();
            JComponent shell = frame.shellContentPanel();

            // 1. Balance Sheet: Horizontal T-format multi-row (with Unadjusted Forex 700.00 + Net Profit) & Ctrl+H Vertical
            onEdt(() -> {
                reports.activateRoute("REPORT:BALANCE_SHEET", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 4, 8000);
            String bsTextHorizontal = dumpTableText(frame.reportsExplorerTableModel());
            assertTrue(bsTextHorizontal.contains("Capital Account"));
            assertTrue(bsTextHorizontal.contains("Current Assets"));
            assertTrue(bsTextHorizontal.contains("Unadjusted Forex"));
            assertTrue(bsTextHorizontal.contains("700.00"));
            assertEquals("HORIZONTAL", onEdtGet(reports::activeStatementFormat));

            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_H, InputEvent.CTRL_DOWN_MASK));
            assertEquals("VERTICAL", onEdtGet(reports::activeStatementFormat));
            String bsTextVertical = dumpTableText(frame.reportsExplorerTableModel());
            assertTrue(bsTextVertical.contains("SOURCES OF FUNDS"));
            assertTrue(bsTextVertical.contains("APPLICATION OF FUNDS"));

            // 2. Profit & Loss: multi-row Trading + P&L + F7 % of Sales column
            onEdt(() -> reports.activateRoute("REPORT:PROFIT_AND_LOSS", () -> { }));
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 5, 8000);
            String pnlText = dumpTableText(frame.reportsExplorerTableModel());
            assertTrue(pnlText.contains("Sales Accounts"));
            assertTrue(pnlText.contains("Purchase Accounts"));
            assertTrue(pnlText.contains("Gross Profit"));
            assertTrue(pnlText.contains("Nett Profit") || pnlText.contains("Net Profit"));
            int colsBeforeF7 = onEdtGet(() -> frame.reportsExplorerTableModel().getColumnCount());
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F7, 0));
            assertTrue(onEdtGet(() -> frame.reportsExplorerTableModel().getColumnCount()) > colsBeforeF7,
                "F7 must add % of Sales column");
            assertEquals(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, onEdtGet(frame::activeViewName));

            // 3. Schedule III: Part I BS + Part II P&L + Part III Notes + Unmapped Ledgers warning
            onEdt(() -> reports.activateRoute("REPORT:SCHEDULE_III", () -> { }));
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 6, 8000);
            String s3Text = dumpTableText(frame.reportsExplorerTableModel());
            assertTrue(s3Text.contains("PART I"));
            assertTrue(s3Text.contains("PART II"));
            assertTrue(s3Text.contains("Note 1") || s3Text.contains("NOTE 1") || s3Text.contains("Share Capital"));
            assertTrue(s3Text.contains("UNMAPPED") || s3Text.contains("Unmapped"));
            assertTrue(s3Text.contains("Suspense Unmapped A/c"));

            // 4. Cash Flow: Operating / Investing / Financing multi-row + F6 Monthly
            onEdt(() -> reports.activateRoute("REPORT:CASH_FLOW", () -> { }));
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 5, 8000);
            String cfText = dumpTableText(frame.reportsExplorerTableModel());
            assertTrue(cfText.contains("OPERATING ACTIVITIES"));
            assertTrue(cfText.contains("INVESTING ACTIVITIES"));
            assertTrue(cfText.contains("FINANCING ACTIVITIES"));

            // 5. Funds Flow (/reports/funds-flow)
            server.requests.clear();
            onEdt(() -> reports.activateRoute("REPORT:FUNDS_FLOW", () -> { }));
            awaitCondition(() -> server.hasRequest("GET", "/reports/funds-flow")
                && frame.reportsExplorerTableModel().getRowCount() >= 4, 8000);
            String ffText = dumpTableText(frame.reportsExplorerTableModel());
            assertTrue(ffText.contains("WORKING CAPITAL"));
            assertTrue(ffText.contains("SOURCES OF FUNDS"));
            assertTrue(ffText.contains("APPLICATION OF FUNDS"));

            // 6. Ratio Analysis: all 6 new Wave 5 metrics present!
            onEdt(() -> reports.activateRoute("REPORT:RATIO_ANALYSIS", () -> { }));
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 20, 8000);
            String ratioText = dumpTableText(frame.reportsExplorerTableModel());
            assertTrue(ratioText.contains("Bank OD A/c"));
            assertTrue(ratioText.contains("Debtors (Due till today)"));
            assertTrue(ratioText.contains("Creditors (Due till today)"));
            assertTrue(ratioText.contains("Working Capital Turnover"));
            assertTrue(ratioText.contains("Operating Cost %"));
            assertTrue(ratioText.contains("Return on Investment %"));

            // 7. Bills Receivable & Ageing: dynamic buckets + onAccountRows + F6 Ageing Buckets modal
            onEdt(() -> reports.activateRoute("STATEMENT:BILLS_RECEIVABLE", () -> { }));
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 2, 8000);
            String ageText = dumpTableText(frame.reportsExplorerTableModel());
            assertTrue(ageText.contains("INV-2026-001"));
            assertTrue(ageText.contains("On-Account") || ageText.contains("ON-ACCOUNT") || ageText.contains("On Account"));
            assertTrue(ageText.contains("Alpha Debtors"));

            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F6, 0));
            assertEquals("ageing.buckets", frame.commandRegistry().activeModalContextId().orElseThrow());
            AgeingBucketsDialog ageDlg = onEdtGet(frame::activeAgeingBucketsDialog);
            assertNotNull(ageDlg);
            onEdt(() -> {
                ageDlg.ageingByCombo().setSelectedItem("BILL_DATE");
                ageDlg.bucketsField().setText("0,15,45,90");
            });
            long ageGen = frame.commandRegistry().currentGeneration();
            pressModalChar(frame, ageGen, KeyEvent.VK_A, 'a');
            awaitCondition(() -> server.findRequests("GET", "/reports/ageing").stream()
                .anyMatch(r -> r.query().contains("ageingBy=BILL_DATE") && r.query().contains("buckets=0,15,45,90")), 8000);

            // 8. Cost Centres: all 4 views hit /reports/cost-centres
            for (String ccView : List.of("CATEGORY_SUMMARY", "COST_CENTRE_BREAKUP", "LEDGER_BREAKUP", "GROUP_BREAKUP")) {
                server.requests.clear();
                onEdt(() -> {
                    reports.activateRoute("STATEMENT:COST_CENTRES", () -> { });
                    reports.costCentreViewCombo().setSelectedItem(ccView);
                });
                awaitCondition(() -> server.findRequests("GET", "/reports/cost-centres").stream()
                    .anyMatch(r -> r.query().contains("view=" + ccView))
                    && frame.reportsExplorerTableModel().getRowCount() >= 1, 8000);
            }

            // 9. Statistics: real DTO keys "name" & "postDatedCount" (NEVER literal "Voucher Type" / "Master"!)
            onEdt(() -> reports.activateRoute("STATEMENT:STATISTICS", () -> { }));
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() == 4, 8000);
            String statsText = dumpTableText(frame.reportsExplorerTableModel());
            assertTrue(statsText.contains("Sales"));
            assertTrue(statsText.contains("Payment"));
            assertTrue(statsText.contains("Ledgers"));
            assertTrue(statsText.contains("Groups"));
            assertTrue(statsText.contains("PD:1"));
            assertTrue(onEdtGet(() -> reports.summaryMetricsLabel().getText()).contains("Post-Dated: 2"));
            assertFalse(statsText.contains("Voucher Type |"), "Must never print literal 'Voucher Type' fallback");
        }
    }

    // =========================================================================
    // GAP-W5-SWG-003: Complete Swing Trial Balance Hierarchy, Transactions Dr/Cr,
    //                 Unadjusted Forex, 4-Level Progressive Drill-Down & Live Comparative Columns
    // =========================================================================

    @Test
    void gap003_trialBalanceHierarchyTransactionsForexFourLevelDrillDownAndLiveComparativeColumns()
        throws Exception {
        try (MockWave5Server server = new MockWave5Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server, newLedger());
            ReportsWorkbenchPanel reports = frame.reportsWorkbenchPanel();
            JComponent shell = frame.shellContentPanel();

            onEdt(() -> {
                frame.gatewayTree().resetToRoot();
                frame.triggerGatewayMnemonic('D');
                frame.triggerGatewayMnemonic('T');
            });
            assertEquals(MoneyCraftDesktopFrame.VIEW_TRIAL_BALANCE, onEdtGet(frame::activeViewName));
            awaitCondition(() -> frame.trialBalanceTableModel().getRowCount() >= 4, 8000);

            // 1. Opening + Transactions Dr/Cr + Closing Dr/Cr + Unadjusted Forex + Balanced Grand Total
            assertTrue(onEdtGet(() -> frame.trialBalanceTableModel().getColumnCount()) >= 7);
            String tbCondensed = dumpTableText(frame.trialBalanceTableModel());
            assertTrue(tbCondensed.contains("Current Assets"));
            assertTrue(tbCondensed.contains("Capital Account"));
            assertTrue(tbCondensed.contains("Unadjusted Forex"));
            assertTrue(tbCondensed.contains("700.00"));
            assertTrue(tbCondensed.contains("Grand Total"));
            assertTrue(tbCondensed.contains("338580.00"));
            assertTrue(onEdtGet(() -> frame.trialBalanceSummaryLabel().getText()).contains("Balanced"));

            // 2. Shift+Enter single-row explode in-place
            onEdt(() -> frame.trialBalanceTable().setRowSelectionInterval(0, 0));
            int rowsBeforeExplode = onEdtGet(() -> frame.trialBalanceTableModel().getRowCount());
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK));
            assertTrue(onEdtGet(() -> frame.trialBalanceTableModel().getRowCount()) > rowsBeforeExplode,
                "Shift+Enter must expand child sub-groups/ledgers in-place");
            assertTrue(dumpTableText(frame.trialBalanceTableModel()).contains("Sundry Debtors"));
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK));
            assertEquals(rowsBeforeExplode, onEdtGet(() -> frame.trialBalanceTableModel().getRowCount()));

            // 3. Space + Alt+R removes row and recalculates exact BigDecimal Grand Total; Alt+U restores!
            String grandDrBefore = onEdtGet(() -> {
                int totalRowIdxBefore = frame.trialBalanceTableModel().getRowCount() - 1;
                frame.trialBalanceTable().setRowSelectionInterval(0, 0);
                return String.valueOf(frame.trialBalanceTableModel().getValueAt(totalRowIdxBefore, 5));
            });
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0));
            assertEquals(1, onEdtGet(() -> frame.trialBalanceSelectedRowKeys().size()));
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.ALT_DOWN_MASK));
            assertEquals(1, onEdtGet(frame::trialBalanceHiddenRowCount));
            String grandDrAfterRemove = onEdtGet(() -> {
                int totalRowIdxAfterRemove = frame.trialBalanceTableModel().getRowCount() - 1;
                return String.valueOf(frame.trialBalanceTableModel().getValueAt(totalRowIdxAfterRemove, 5));
            });
            assertNotEquals(grandDrBefore, grandDrAfterRemove, "Alt+R must dynamically recalculate BigDecimal Grand Total");

            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_U, InputEvent.ALT_DOWN_MASK));
            assertEquals(0, onEdtGet(frame::trialBalanceHiddenRowCount));
            String grandDrRestored = onEdtGet(() -> {
                int totalRowIdxRestored = frame.trialBalanceTableModel().getRowCount() - 1;
                return String.valueOf(frame.trialBalanceTableModel().getValueAt(totalRowIdxRestored, 5));
            });
            assertEquals(grandDrBefore, grandDrRestored);

            // 4. F5 toggles Ledger-wise flat view cleanly (never hijacks to Payment Voucher!)
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0));
            assertTrue(onEdtGet(frame::isTrialBalanceLedgerWiseMode));
            assertEquals(MoneyCraftDesktopFrame.VIEW_TRIAL_BALANCE, onEdtGet(frame::activeViewName));
            awaitCondition(() -> dumpTableTextInline(frame.trialBalanceTableModel()).contains("Alpha Debtors"), 8000);
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0));
            assertFalse(onEdtGet(frame::isTrialBalanceLedgerWiseMode));
            awaitCondition(() -> dumpTableTextInline(frame.trialBalanceTableModel()).contains("Current Assets"), 8000);

            // 5. Full 4-Level Progressive Drill-Down + Esc step-up restoring exact highlighted row!
            // Level 1 (TB Root: Current Assets @ row 0) -> Level 2 (TB Scoped: Sundry Debtors)
            assertTrue(onEdtGet(() -> {
                frame.trialBalanceTable().setRowSelectionInterval(0, 0);
                return frame.drillIntoTrialBalanceHighlightedRow();
            }));
            assertEquals(1, onEdtGet(frame::trialBalanceDrillStackDepth));
            assertTrue(dumpTableText(frame.trialBalanceTableModel()).contains("Sundry Debtors"));

            // Level 2 -> Level 3 (BOOK:GROUP_SUMMARY scoped to Sundry Debtors groupId)
            server.requests.clear();
            assertTrue(onEdtGet(() -> {
                frame.trialBalanceTable().setRowSelectionInterval(0, 0);
                return frame.drillIntoTrialBalanceHighlightedRow();
            }));
            assertEquals(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, onEdtGet(frame::activeViewName));
            assertEquals("BOOK:GROUP_SUMMARY", onEdtGet(reports::currentRoute));
            awaitCondition(() -> server.findRequests("GET", "/reports/account-books").stream()
                .anyMatch(r -> r.query().contains("groupId=" + GRP_SUNDRY_DEBTORS_ID))
                && dumpTableTextInline(frame.reportsExplorerTableModel()).contains("Alpha Debtors"), 8000);

            // Level 3 -> Level 3b (BOOK:LEDGER_VOUCHERS Monthly Summary for Alpha Debtors)
            server.requests.clear();
            assertTrue(onEdtGet(() -> {
                reports.reportTable().setRowSelectionInterval(0, 0);
                return reports.drillIntoSelectedRowVoucher();
            }));
            assertEquals("BOOK:LEDGER_VOUCHERS", onEdtGet(reports::currentRoute));
            assertTrue(onEdtGet(reports::isFinancialMonthlyMode));
            awaitCondition(() -> server.findRequests("GET", "/reports/account-books").stream()
                .anyMatch(r -> r.query().contains("ledgerId=" + LDG_ALPHA_DEBTOR_ID))
                && dumpTableTextInline(frame.reportsExplorerTableModel()).contains("April 2026"), 8000);

            // Level 3b (Monthly) -> Level 4 (Month Voucher Register)
            assertTrue(onEdtGet(() -> {
                reports.reportTable().setRowSelectionInterval(0, 0);
                return reports.drillIntoSelectedRowVoucher();
            }));
            assertFalse(onEdtGet(reports::isFinancialMonthlyMode));
            awaitCondition(() -> dumpTableTextInline(frame.reportsExplorerTableModel()).contains("SLS-2026-001"), 8000);

            // Level 4 (Voucher Register) -> Voucher Alteration
            assertTrue(onEdtGet(() -> {
                reports.reportTable().setRowSelectionInterval(0, 0);
                return reports.drillIntoSelectedRowVoucher();
            }));
            awaitCondition(() -> MoneyCraftDesktopFrame.VIEW_VOUCHER_ENTRY.equals(frame.activeViewName())
                && VCH_SALES_ID.equals(frame.voucherEntryPanel().loadedVoucherId()), 8000);

            // Esc step-up: Voucher Alteration -> Ledger Register -> Monthly -> Group Summary -> TB Sub-Group -> TB Root!
            onEdt(frame::handleEscapeKey);
            assertEquals(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER, onEdtGet(frame::activeViewName));
            assertEquals("BOOK:LEDGER_VOUCHERS", onEdtGet(reports::currentRoute));
            assertEquals(0, onEdtGet(() -> reports.reportTable().getSelectedRow()));

            onEdt(frame::handleEscapeKey);
            assertTrue(onEdtGet(reports::isFinancialMonthlyMode));

            onEdt(frame::handleEscapeKey);
            assertEquals("BOOK:GROUP_SUMMARY", onEdtGet(reports::currentRoute));

            onEdt(frame::handleEscapeKey);
            assertEquals(MoneyCraftDesktopFrame.VIEW_TRIAL_BALANCE, onEdtGet(frame::activeViewName));
            assertEquals(1, onEdtGet(frame::trialBalanceDrillStackDepth));

            onEdt(frame::handleEscapeKey);
            assertEquals(MoneyCraftDesktopFrame.VIEW_TRIAL_BALANCE, onEdtGet(frame::activeViewName));
            assertEquals(0, onEdtGet(frame::trialBalanceDrillStackDepth));

            // 6. Live Server-Backed Comparative Columns (Alt+C -> modal -> real HTTP fetch; Alt+N -> 4 Qtrs; Alt+D -> delete)
            server.requests.clear();
            int tbColsBeforeComp = onEdtGet(() -> frame.trialBalanceTableModel().getColumnCount());
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_C, InputEvent.ALT_DOWN_MASK));
            assertEquals("report.addColumn", frame.commandRegistry().activeModalContextId().orElseThrow());
            long addColGen = frame.commandRegistry().currentGeneration();
            pressModalChar(frame, addColGen, KeyEvent.VK_A, 'a');
            awaitCondition(() -> server.hasRequest("GET", "/reports/trial-balance")
                && frame.trialBalanceTableModel().getColumnCount() == tbColsBeforeComp + 1, 8000);
            assertEquals(2, onEdtGet(frame::comparativeColumnCount));

            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_N, InputEvent.ALT_DOWN_MASK));
            assertEquals(6, onEdtGet(frame::comparativeColumnCount));
            awaitCondition(() -> server.findRequests("GET", "/reports/trial-balance").size() >= 4, 8000);

            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_D, InputEvent.ALT_DOWN_MASK));
            assertEquals(5, onEdtGet(frame::comparativeColumnCount));
        }
    }

    // =========================================================================
    // GAP-W5-SWG-004: Unlock ALL Interactive Report Shortcuts Across Financial Reports —
    //                 ZERO Voucher Entry Hijacking & Server-Admitted IDs
    // =========================================================================

    @Test
    void gap004_unlockAllFinancialReportShortcutsZeroVoucherHijackingAndServerAdmittedIds() throws Exception {
        try (MockWave5Server server = new MockWave5Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server, newLedger());
            ReportsWorkbenchPanel reports = frame.reportsWorkbenchPanel();
            JComponent shell = frame.shellContentPanel();

            // 1. Fire F4, F5, F6, F7, F8, Alt+F1, Shift+Enter, Space, Ctrl+Space, Alt+R, Alt+U, Ctrl+U,
            //    Ctrl+B, Ctrl+H, Alt+C, Alt+A, Alt+N, Alt+D on Balance Sheet, P&L, Schedule III & TB:
            //    NEVER hijack into VIEW_VOUCHER_ENTRY!
            for (String route : List.of(
                "REPORT:BALANCE_SHEET",
                "REPORT:PROFIT_AND_LOSS",
                "REPORT:SCHEDULE_III",
                "BOOK:SALES_REGISTER",
                "STATEMENT:BILLS_RECEIVABLE"
            )) {
                onEdt(() -> {
                    reports.activateRoute(route, () -> { });
                    frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
                });
                awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 2, 8000);

                for (KeyStroke ks : List.of(
                    KeyStroke.getKeyStroke(KeyEvent.VK_F4, 0),
                    KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0),
                    KeyStroke.getKeyStroke(KeyEvent.VK_F6, 0),
                    KeyStroke.getKeyStroke(KeyEvent.VK_F7, 0),
                    KeyStroke.getKeyStroke(KeyEvent.VK_F8, 0),
                    KeyStroke.getKeyStroke(KeyEvent.VK_F1, InputEvent.ALT_DOWN_MASK),
                    KeyStroke.getKeyStroke(KeyEvent.VK_H, InputEvent.CTRL_DOWN_MASK),
                    KeyStroke.getKeyStroke(KeyEvent.VK_B, InputEvent.CTRL_DOWN_MASK),
                    KeyStroke.getKeyStroke(KeyEvent.VK_C, InputEvent.ALT_DOWN_MASK)
                )) {
                    // Close any modal opened by previous keystroke before firing next
                    onEdt(() -> {
                        while (frame.commandRegistry().activeModalContextId().isPresent()) {
                            frame.handleEscapeKey();
                        }
                    });
                    fireKeyStroke(shell, ks);
                    assertEquals(
                        MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER,
                        onEdtGet(frame::activeViewName),
                        "KeyStroke " + ks + " on " + route + " MUST NOT hijack into Voucher Entry!"
                    );
                }
                onEdt(() -> {
                    while (frame.commandRegistry().activeModalContextId().isPresent()) {
                        frame.handleEscapeKey();
                    }
                });
            }

            // 2. Ctrl+B Basis of Values on Balance Sheet sends includePostDated=true & roundingScale=LAKHS
            onEdt(() -> {
                reports.activateRoute("REPORT:BALANCE_SHEET", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 4, 8000);
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_B, InputEvent.CTRL_DOWN_MASK));
            assertEquals("report.basisOfValues", frame.commandRegistry().activeModalContextId().orElseThrow());
            ReportBasisOfValuesDialog basisDlg = onEdtGet(frame::activeBasisOfValuesDialog);
            assertNotNull(basisDlg);
            onEdt(() -> {
                basisDlg.includePostDatedCheckBox().setSelected(true);
                basisDlg.roundingScaleCombo().setSelectedItem("LAKHS");
            });
            long basisGen = frame.commandRegistry().currentGeneration();
            pressModalChar(frame, basisGen, KeyEvent.VK_A, 'a');
            awaitCondition(() -> server.findRequests("GET", "/reports/balance-sheet").stream()
                .anyMatch(r -> r.query().contains("includePostDated=true") && r.query().contains("roundingScale=LAKHS")), 8000);

            // 3. Space / Alt+R / Alt+U / Ctrl+U on Balance Sheet
            onEdt(() -> reports.reportTable().setRowSelectionInterval(0, 0));
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0));
            assertEquals(1, onEdtGet(() -> reports.selectedRowKeys().size()));
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.ALT_DOWN_MASK));
            assertEquals(1, onEdtGet(reports::hiddenRowCount));
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_U, InputEvent.ALT_DOWN_MASK));
            assertEquals(0, onEdtGet(reports::hiddenRowCount));

            // 4. Verify ALL Wave 5 modals strictly use UiPreferencesService admitted contextIds & commandIds
            Set<String> serverAdmittedWave5Contexts = Set.of(
                "print.configure", "print.deviceConsole", "report.output", "report.filters",
                "report.basisOfValues", "report.addColumn", "report.autoColumn", "report.switchTarget",
                "ageing.buckets"
            );
            Set<String> serverAdmittedWave5Commands = Set.of(
                "print.configure", "report.clearFilters", "report.print", "report.export",
                "print.exportExcel", "editor.close", "report.applyFilters", "report.addColumn",
                "report.alterColumn", "report.autoColumn", "report.ageingBuckets",
                "report.switchLedgerOrGroup"
            );
            onEdt(() -> {
                reports.activateRoute("REPORT:SCHEDULE_III", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            List<Runnable> wave5ModalOpeners = List.of(
                frame::openPrintConfigurationModal,
                () -> frame.openReportOutputModal(() -> { }, () -> { }),
                frame::openInventoryBasisOfValuesModal,
                () -> frame.openComparativeColumnModal(false),
                () -> frame.openComparativeColumnModal(true),
                frame::openAutoColumnModal,
                frame::openAgeingBucketsModal,
                frame::openReportSwitchTargetModal
            );
            for (Runnable opener : wave5ModalOpeners) {
                onEdt(() -> {
                    opener.run();
                    String ctx = frame.commandRegistry().activeModalContextId().orElseThrow();
                    assertTrue(serverAdmittedWave5Contexts.contains(ctx), "Unadmitted contextId: " + ctx);
                    for (ModalActionSpec spec : frame.commandRegistry().activeModalActions()) {
                        assertTrue(
                            serverAdmittedWave5Commands.contains(spec.commandId()),
                            "Unadmitted commandId '" + spec.commandId() + "' in modal '" + ctx + "'"
                        );
                    }
                    frame.closeModal(ctx);
                });
            }

            // 5. Verify ZERO shell chord collisions across all bound shell commands
            Set<String> boundShellCommands = onEdtGet(() -> collectBoundCommands(shell));
            assertTrue(
                frame.commandRegistry().findChordCollisionsInScope(boundShellCommands).isEmpty(),
                "Shell InputMap must have ZERO chord collisions"
            );
        }
    }

    // =========================================================================
    // GAP-W5-SWG-005: Account Books F4/F6/F8 Columnar, Cost Centres/Outstandings Routing,
    //                 Gateway Funds Flow Separation, Post-Dated & Entity Drill-Downs
    // =========================================================================

    @Test
    void gap005_accountBooksColumnarMonthlySwitchGatewayFundsFlowPostDatedAndEntityDrillDowns()
        throws Exception {
        try (MockWave5Server server = new MockWave5Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server, newLedger());
            ReportsWorkbenchPanel reports = frame.reportsWorkbenchPanel();
            JComponent shell = frame.shellContentPanel();

            // 1. GatewayCascadeTree: D -> F -> REPORT:FUNDS_FLOW (distinct from Schedule III D -> 3 / H)
            GatewayCascadeTree tree = frame.gatewayTree();
            tree.resetToRoot();
            tree.activateByMnemonic('D');
            assertEquals("REPORT:FUNDS_FLOW", tree.activateByMnemonic('F').leafTargetActionId());
            tree.resetToRoot();
            tree.activateByMnemonic('D');
            assertEquals("REPORT:SCHEDULE_III", tree.activateByMnemonic('3').leafTargetActionId());
            tree.resetToRoot();
            tree.activateByMnemonic('D');
            assertEquals("REPORT:SCHEDULE_III", tree.activateByMnemonic('H').leafTargetActionId());

            // Gateway D -> X -> T -> EXCEPTION:POST_DATED_VOUCHERS
            tree.resetToRoot();
            tree.activateByMnemonic('D');
            tree.activateByMnemonic('X');
            assertEquals("EXCEPTION:POST_DATED_VOUCHERS", tree.activateByMnemonic('T').leafTargetActionId());

            // Gateway D -> S -> C -> STATEMENT:COST_CENTRES
            tree.resetToRoot();
            tree.activateByMnemonic('D');
            tree.activateByMnemonic('S');
            assertEquals("STATEMENT:COST_CENTRES", tree.activateByMnemonic('C').leafTargetActionId());

            // 2. Account Books (BOOK:SALES_REGISTER): F8 Columnar Register + F6 Monthly + F4 Switch Target
            server.requests.clear();
            onEdt(() -> {
                reports.activateRoute("BOOK:SALES_REGISTER", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 2, 8000);

            // Verify F8 & F5 ALSO work when focus is directly inside reportsExplorerPanel (never swallowed!)
            fireKeyStroke(reports, KeyStroke.getKeyStroke(KeyEvent.VK_F8, 0));
            assertTrue(onEdtGet(reports::isFinancialColumnarMode));
            awaitCondition(() -> server.findRequests("GET", "/reports/account-books").stream()
                .anyMatch(r -> r.query().contains("columnar=true"))
                && frame.reportsExplorerTableModel().getColumnCount() >= 9, 8000);
            String colHeaderList = dumpColumnHeaders(frame.reportsExplorerTableModel());
            assertTrue(colHeaderList.contains("Sales @ 18%"));
            assertTrue(colHeaderList.contains("Output CGST"));
            assertTrue(colHeaderList.contains("Output SGST"));

            // Toggle F8 off, toggle F6 Monthly on -> Enter drills into month vouchers
            fireKeyStroke(reports, KeyStroke.getKeyStroke(KeyEvent.VK_F8, 0));
            assertFalse(onEdtGet(reports::isFinancialColumnarMode));
            fireKeyStroke(reports, KeyStroke.getKeyStroke(KeyEvent.VK_F6, 0));
            assertTrue(onEdtGet(reports::isFinancialMonthlyMode));
            awaitCondition(() -> dumpTableTextInline(frame.reportsExplorerTableModel()).contains("April 2026"), 8000);

            // F4 Switch Target modal opens report.switchTarget
            fireKeyStroke(reports, KeyStroke.getKeyStroke(KeyEvent.VK_F4, 0));
            assertEquals("report.switchTarget", frame.commandRegistry().activeModalContextId().orElseThrow());
            onEdt(() -> frame.closeModal("report.switchTarget"));

            // F5 on STATEMENT:BILLS_RECEIVABLE fired directly on reportsExplorerPanel toggles financial party-wise mode!
            onEdt(() -> reports.activateRoute("STATEMENT:BILLS_RECEIVABLE", () -> { }));
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 2, 8000);
            boolean ledgerWiseBefore = onEdtGet(reports::isFinancialLedgerWiseMode);
            fireKeyStroke(reports, KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0));
            assertNotEquals(ledgerWiseBefore, onEdtGet(reports::isFinancialLedgerWiseMode),
                "Panel-focused F5 on Bills Receivable must toggle financial party/ledger-wise view");

            // 3. Ledger Outstandings / Group Outstandings route to /reports/ageing with scope; Cost Centres hits /reports/cost-centres
            server.requests.clear();
            onEdt(() -> reports.activateRoute("STATEMENT:COST_CENTRES", () -> { }));
            awaitCondition(() -> server.hasRequest("GET", "/reports/cost-centres"), 8000);
            assertFalse(server.hasRequest("GET", "/reports/ageing"), "Cost Centres MUST NOT route to /reports/ageing");

            server.requests.clear();
            onEdt(() -> reports.activateRoute("STATEMENT:LEDGER_OUTSTANDINGS", () -> { }));
            awaitCondition(() -> server.hasRequest("GET", "/reports/ageing"), 8000);

            // 4. Entity-aware Exception drill-downs (STOCK_ITEM -> Stock Query, LEDGER -> Ledger Vouchers, VOUCHER -> Alter)
            onEdt(() -> reports.activateRoute("EXCEPTION:NEGATIVE_STOCK", () -> { }));
            awaitCondition(() -> dumpTableTextInline(frame.reportsExplorerTableModel()).contains("Widget-FIFO"), 8000);
            assertTrue(onEdtGet(() -> {
                reports.reportTable().setRowSelectionInterval(0, 0);
                return reports.drillIntoSelectedRowVoucher();
            }));
            assertEquals("INV_STMT:STOCK_QUERY", onEdtGet(reports::currentRoute));
            assertEquals(ITEM_WIDGET_ID, onEdtGet(reports::scopedStockItemId));

            onEdt(() -> reports.activateRoute("EXCEPTION:NEGATIVE_LEDGERS", () -> { }));
            awaitCondition(() -> dumpTableTextInline(frame.reportsExplorerTableModel()).contains("Cash in Hand"), 8000);
            assertTrue(onEdtGet(() -> {
                reports.reportTable().setRowSelectionInterval(0, 0);
                return reports.drillIntoSelectedRowVoucher();
            }));
            assertEquals("BOOK:LEDGER_VOUCHERS", onEdtGet(reports::currentRoute));
            assertEquals(LDG_CASH_ID, onEdtGet(reports::scopedLedgerId));

            onEdt(() -> reports.activateRoute("EXCEPTION:OVERDUE_RECEIVABLES", () -> { }));
            awaitCondition(() -> dumpTableTextInline(frame.reportsExplorerTableModel()).contains("INV-2026-001"), 8000);
            assertTrue(onEdtGet(() -> {
                reports.reportTable().setRowSelectionInterval(0, 0);
                return reports.drillIntoSelectedRowVoucher();
            }));
            assertEquals("STATEMENT:BILLS_RECEIVABLE", onEdtGet(reports::currentRoute));

            onEdt(() -> reports.activateRoute("EXCEPTION:POST_DATED_VOUCHERS", () -> { }));
            awaitCondition(() -> server.findRequests("GET", "/reports/exceptions").stream()
                .anyMatch(r -> r.query().contains("type=POST_DATED_VOUCHERS"))
                && dumpTableTextInline(frame.reportsExplorerTableModel()).contains("PDC-001"), 8000);
            assertTrue(onEdtGet(() -> {
                reports.reportTable().setRowSelectionInterval(0, 0);
                return reports.drillIntoSelectedRowVoucher();
            }));
            awaitCondition(() -> MoneyCraftDesktopFrame.VIEW_VOUCHER_ENTRY.equals(frame.activeViewName())
                && VCH_POST_DATED_ID.equals(frame.voucherEntryPanel().loadedVoucherId()), 8000);

            // 5. Statistics entity-aware drill-down (Sales -> BOOK:SALES_REGISTER; Ledgers -> VIEW_MASTERS)
            onEdt(() -> {
                reports.activateRoute("STATEMENT:STATISTICS", () -> { });
                frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            });
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() == 4, 8000);
            int salesRow = findRowContaining(frame.reportsExplorerTableModel(), "Sales");
            assertTrue(salesRow >= 0);
            assertTrue(onEdtGet(() -> {
                reports.reportTable().setRowSelectionInterval(salesRow, salesRow);
                return reports.drillIntoSelectedRowVoucher();
            }));
            assertEquals("BOOK:SALES_REGISTER", onEdtGet(reports::currentRoute));

            onEdt(() -> reports.activateRoute("STATEMENT:STATISTICS", () -> { }));
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() == 4, 8000);
            int ledgersRow = findRowContaining(frame.reportsExplorerTableModel(), "Ledgers");
            assertTrue(ledgersRow >= 0);
            assertTrue(onEdtGet(() -> {
                reports.reportTable().setRowSelectionInterval(ledgersRow, ledgersRow);
                return reports.drillIntoSelectedRowVoucher();
            }));
            assertEquals(MoneyCraftDesktopFrame.VIEW_MASTERS, onEdtGet(frame::activeViewName));
        }
    }

    // =========================================================================
    // Test Harness Helpers
    // =========================================================================

    private PrintAttemptLedger newLedger() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return new PrintAttemptLedger(tempDir.resolve("print-ledger-" + UUID.randomUUID() + ".enc"), key);
    }

    private MoneyCraftDesktopFrame createConnectedFrame(MockWave5Server server, PrintAttemptLedger ledger) {
        BrandSwingTheme theme = new BrandSwingTheme();
        DesktopCommandRegistry registry = new DesktopCommandRegistry();
        URI origin = server.baseOrigin();
        DesktopPreferencesManager prefs = new DesktopPreferencesManager(
            origin,
            tempDir.resolve("prefs-" + UUID.randomUUID()),
            "mc-swing-default-en-gb",
            registry,
            () -> false
        );
        MoneyCraftDesktopFrame frame = new MoneyCraftDesktopFrame(
            theme,
            registry,
            ledger,
            new ScaleAndBarcodeCaptureManager(registry),
            prefs,
            new ContextualHelpCatalog(),
            new ContextEpochGuard(),
            null
        );
        AdmittedNativeIssuerProfile issuer = HostNativeIssuerFactory.forHostOrigin(origin, true);
        InMemoryAccessTokenHolder tokens = new InMemoryAccessTokenHolder();
        tokens.storeInMemory(
            origin,
            origin.toString(),
            issuer.clientId(),
            "operator-wave5",
            "mc_nat_at_wave5",
            "id_token_wave5",
            Instant.now().plusSeconds(3600)
        );
        PlatformSecretStoreCredentialVault vault = new PlatformSecretStoreCredentialVault(
            origin,
            issuer.clientId(),
            "wave5-test",
            tokens,
            new PlatformSecretStoreCredentialVault.UnavailableOsSecretBackend(
                PlatformSecretStoreCredentialVault.PlatformKind.MACOS_KEYCHAIN
            ),
            true
        );
        DesktopApiClient apiClient = new DesktopApiClient(
            DesktopClientConfig.loopbackTestConfig(origin),
            () -> tokens.accessTokenForOrigin(origin)
        );
        DesktopSessionCoordinator coordinator = new DesktopSessionCoordinator(
            apiClient,
            new NativePkceAuthClient(vault, uri -> { }),
            issuer,
            frame.epochGuard(),
            frame.preferencesManager(),
            frame.commandRegistry()
        );
        frame.attachSessionCoordinator(coordinator);
        coordinator.selectCompany(new CompanyDto(
            COMPANY_ID,
            "ABC-01",
            "ABC & Co",
            "ABC & Co",
            "IN",
            "29",
            "INR",
            "\u20B9",
            2,
            LocalDate.of(2026, 4, 1),
            LocalDate.of(2026, 4, 1),
            1L
        ), "\"v1\"");
        coordinator.setActivePeriod(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31));
        return frame;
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

    private static void fireKeyStroke(JComponent component, KeyStroke keyStroke) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Object key = component.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(keyStroke);
            if (key == null) {
                key = component.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(keyStroke);
            }
            if (key != null) {
                Action action = component.getActionMap().get(key);
                if (action != null) {
                    action.actionPerformed(new ActionEvent(component, ActionEvent.ACTION_PERFORMED, String.valueOf(key)));
                }
            }
        });
    }

    private static void pressModalChar(
        MoneyCraftDesktopFrame frame,
        long expectedGen,
        int vk,
        char ch
    ) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            KeyEvent pressed = new KeyEvent(
                frame.rootPane(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, vk, ch
            );
            KeyEvent released = new KeyEvent(
                frame.rootPane(), KeyEvent.KEY_RELEASED, System.currentTimeMillis() + 1, 0, vk, ch
            );
            frame.dispatchKeyToActiveModal(pressed, frame.rootPane(), false, expectedGen);
            frame.dispatchKeyToActiveModal(released, frame.rootPane(), false, expectedGen);
        });
    }

    private static void awaitCondition(BooleanSupplier condition, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            boolean[] satisfied = new boolean[1];
            SwingUtilities.invokeAndWait(() -> satisfied[0] = condition.getAsBoolean());
            if (satisfied[0]) {
                return;
            }
            Thread.sleep(25L);
        }
        boolean[] finalCheck = new boolean[1];
        SwingUtilities.invokeAndWait(() -> finalCheck[0] = condition.getAsBoolean());
        assertTrue(finalCheck[0], "Condition not satisfied within " + timeoutMs + "ms");
    }

    private static void onEdt(ThrowingRunnable action) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            action.run();
            return;
        }
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                action.run();
            } catch (Throwable t) {
                thrown.set(t);
            }
        });
        if (thrown.get() != null) {
            if (thrown.get() instanceof Exception ex) {
                throw ex;
            }
            if (thrown.get() instanceof Error err) {
                throw err;
            }
            throw new RuntimeException(thrown.get());
        }
    }

    private static <T> T onEdtGet(ThrowingSupplier<T> supplier) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            return supplier.get();
        }
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(supplier.get());
            } catch (Throwable t) {
                thrown.set(t);
            }
        });
        if (thrown.get() != null) {
            if (thrown.get() instanceof Exception ex) {
                throw ex;
            }
            if (thrown.get() instanceof Error err) {
                throw err;
            }
            throw new RuntimeException(thrown.get());
        }
        return result.get();
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    @FunctionalInterface
    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    private static String dumpTableText(javax.swing.table.DefaultTableModel model) throws Exception {
        return onEdtGet(() -> dumpTableTextInline(model));
    }

    private static String dumpTableTextInline(javax.swing.table.DefaultTableModel model) {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < model.getRowCount(); r++) {
            for (int c = 0; c < model.getColumnCount(); c++) {
                if (c > 0) {
                    sb.append(" | ");
                }
                sb.append(model.getValueAt(r, c));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static String dumpColumnHeaders(javax.swing.table.DefaultTableModel model) throws Exception {
        return onEdtGet(() -> {
            StringBuilder sb = new StringBuilder();
            for (int c = 0; c < model.getColumnCount(); c++) {
                if (c > 0) {
                    sb.append(" | ");
                }
                sb.append(model.getColumnName(c));
            }
            return sb.toString();
        });
    }

    private static int findRowContaining(javax.swing.table.DefaultTableModel model, String needle) throws Exception {
        return onEdtGet(() -> {
            for (int r = 0; r < model.getRowCount(); r++) {
                if (String.valueOf(model.getValueAt(r, 0)).contains(needle)) {
                    return r;
                }
            }
            return -1;
        });
    }

    private static String sha256Hex(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private record MockRequest(
        String method,
        String path,
        String query,
        String body,
        String ifMatch,
        String idempotencyKey
    ) {
    }

    /**
     * Embedded mock HTTP server implementing ALL exact Wave 5 Spring Boot 4.1 contracts.
     */
    private static final class MockWave5Server implements AutoCloseable {

        private final HttpServer server;
        private final ObjectMapper mapper = new ObjectMapper();
        private final List<MockRequest> requests = new CopyOnWriteArrayList<>();
        private final AtomicInteger printConfigVersion = new AtomicInteger(1);
        private final AtomicReference<String> storedPrintConfigJson = new AtomicReference<>(defaultPrintConfigJson(1));

        MockWave5Server() throws IOException {
            this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            this.server.createContext("/api/v1/", this::handle);
            this.server.start();
        }

        URI baseOrigin() {
            return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        }

        boolean hasRequest(String method, String pathSuffix) {
            return requests.stream().anyMatch(r -> r.method().equalsIgnoreCase(method) && r.path().endsWith(pathSuffix));
        }

        List<MockRequest> findRequests(String method, String pathSuffix) {
            return requests.stream()
                .filter(r -> r.method().equalsIgnoreCase(method) && r.path().endsWith(pathSuffix))
                .toList();
        }

        MockRequest lastRequest(String method, String pathSuffix) {
            List<MockRequest> found = findRequests(method, pathSuffix);
            return found.isEmpty() ? null : found.get(found.size() - 1);
        }

        private static String defaultPrintConfigJson(int version) {
            return """
                {"companyId":"%s","paperSize":"A4","orientation":"PORTRAIT","defaultCopies":1,
                 "invoiceTitle":"TAX INVOICE — ABC & CO","purchaseOrderTitle":"PURCHASE ORDER",
                 "accentColorHex":"#006D68","watermarkText":"","companyLogoDataUri":null,
                 "showCompanyLogo":true,"showBankDetails":true,"showHsnSummary":true,
                 "showAmountInWords":true,"showSignedQr":true,"showGstinPan":true,"showNarration":true,
                 "bankDetailsOverride":"HDFC Bank A/c 5010001234","termsAndConditions":"E.&O.E.",
                 "declarationText":"Certified true and correct.","authorizedSignatoryLabel":"For ABC & Co",
                 "footerNote":"Computer Generated Document","versionNo":%d}
                """.formatted(COMPANY_ID, version);
        }

        private void handle(HttpExchange ex) throws IOException {
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getPath();
            String query = ex.getRequestURI().getQuery() == null ? "" : ex.getRequestURI().getQuery();
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String ifMatch = ex.getRequestHeaders().getFirst("If-Match");
            String idemKey = ex.getRequestHeaders().getFirst("Idempotency-Key");
            requests.add(new MockRequest(method, path, query, body, ifMatch, idemKey));

            // Binary PDF responses
            if (path.endsWith("/pdf") || path.endsWith("/print-pdf")) {
                byte[] pdf = body.contains("\"duplicateWatermark\":true")
                    ? REAL_DUPLICATE_PDF_BYTES
                    : REAL_SERVER_PDF_BYTES;
                ex.getResponseHeaders().set("Content-Type", "application/pdf");
                ex.sendResponseHeaders(200, pdf.length);
                try (OutputStream os = ex.getResponseBody()) {
                    os.write(pdf);
                }
                ex.close();
                return;
            }

            // Binary Schedule III Excel (.xlsx) response
            if (path.endsWith("/reports/schedule-iii/export-excel")) {
                ex.getResponseHeaders().set(
                    "Content-Type",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                );
                ex.sendResponseHeaders(200, REAL_SCHEDULE_III_XLSX_BYTES.length);
                try (OutputStream os = ex.getResponseBody()) {
                    os.write(REAL_SCHEDULE_III_XLSX_BYTES);
                }
                ex.close();
                return;
            }

            // Persistent Print Config GET / PUT (faithfully models CompanyPrintConfigService: "" clears to null, null preserves prior)
            if (path.endsWith("/print-config")) {
                if ("PUT".equalsIgnoreCase(method)) {
                    int nextV = printConfigVersion.incrementAndGet();
                    JsonNode prev = mapper.readTree(storedPrintConfigJson.get());
                    JsonNode in = mapper.readTree(body);
                    java.util.Map<String, Object> merged = new java.util.LinkedHashMap<>();
                    merged.put("companyId", COMPANY_ID.toString());
                    merged.put("paperSize", in.path("paperSize").asString(prev.path("paperSize").asString("A4")));
                    merged.put("orientation", in.path("orientation").asString(prev.path("orientation").asString("PORTRAIT")));
                    merged.put("defaultCopies", in.hasNonNull("defaultCopies")
                        ? in.get("defaultCopies").asInt()
                        : prev.path("defaultCopies").asInt(1));
                    merged.put("invoiceTitle", in.path("invoiceTitle").asString(prev.path("invoiceTitle").asString("TAX INVOICE")));
                    merged.put("purchaseOrderTitle", in.path("purchaseOrderTitle").asString(
                        prev.path("purchaseOrderTitle").asString("PURCHASE ORDER")
                    ));
                    merged.put("accentColorHex", in.path("accentColorHex").asString(prev.path("accentColorHex").asString("#006D68")));
                    merged.put("watermarkText", mergeClearableOptionalField(in, prev, "watermarkText"));
                    merged.put("companyLogoDataUri", mergeClearableOptionalField(in, prev, "companyLogoDataUri"));
                    merged.put("showCompanyLogo", true);
                    merged.put("showBankDetails", true);
                    merged.put("showHsnSummary", true);
                    merged.put("showAmountInWords", true);
                    merged.put("showSignedQr", true);
                    merged.put("showGstinPan", true);
                    merged.put("showNarration", true);
                    merged.put("bankDetailsOverride", mergeClearableOptionalField(in, prev, "bankDetailsOverride"));
                    merged.put("termsAndConditions", mergeClearableOptionalField(in, prev, "termsAndConditions"));
                    merged.put("declarationText", in.path("declarationText").asString("Certified true and correct."));
                    merged.put("authorizedSignatoryLabel", in.path("authorizedSignatoryLabel").asString("For ABC & Co"));
                    merged.put("footerNote", mergeClearableOptionalField(in, prev, "footerNote"));
                    merged.put("versionNo", nextV);
                    String updated = mapper.writeValueAsString(merged);
                    storedPrintConfigJson.set(updated);
                    sendJson(ex, 200, updated, "\"v" + nextV + "\"");
                    return;
                }
                sendJson(ex, 200, storedPrintConfigJson.get(), "\"v" + printConfigVersion.get() + "\"");
                return;
            }

            String resp = "{}";
            if (path.endsWith("/reports/trial-balance")) {
                resp = """
                    {"fromDate":"2026-04-01","toDate":"2027-03-31",
                     "totalOpeningDebit":"100000.00","totalOpeningCredit":"100000.00",
                     "totalPeriodDebit":"238580.00","totalPeriodCredit":"238580.00",
                     "totalClosingDebit":"338580.00","totalClosingCredit":"338580.00",
                     "unadjustedForexDebit":"0.00","unadjustedForexCredit":"700.00",
                     "differenceAmount":"0.00","isBalanced":true,"roundingScale":"UNITS",
                     "groupRows":[
                       {"id":"%s","groupId":"%s","name":"Current Assets","nature":"ASSET","rowType":"GROUP","depthLevel":0,
                        "openingDebit":"100000.00","openingCredit":"0.00","periodDebit":"238580.00","periodCredit":"0.00",
                        "closingDebit":"338580.00","closingCredit":"0.00","children":[
                          {"id":"%s","groupId":"%s","parentGroupId":"%s","name":"Sundry Debtors","nature":"ASSET","rowType":"GROUP","depthLevel":1,
                           "openingDebit":"100000.00","openingCredit":"0.00","periodDebit":"238580.00","periodCredit":"0.00",
                           "closingDebit":"338580.00","closingCredit":"0.00","children":[]}
                        ]},
                       {"id":"%s","groupId":"%s","name":"Capital Account","nature":"LIABILITY","rowType":"GROUP","depthLevel":0,
                        "openingDebit":"0.00","openingCredit":"100000.00","periodDebit":"0.00","periodCredit":"237880.00",
                        "closingDebit":"0.00","closingCredit":"337880.00","children":[]}
                     ],
                     "ledgerRows":[
                       {"id":"%s","ledgerId":"%s","groupId":"%s","name":"Alpha Debtors","nature":"ASSET","rowType":"LEDGER","depthLevel":2,
                        "openingDebit":"100000.00","openingCredit":"0.00","periodDebit":"238580.00","periodCredit":"0.00",
                        "closingDebit":"338580.00","closingCredit":"0.00","children":[]},
                       {"id":"%s","ledgerId":"%s","groupId":"%s","name":"Proprietor Capital","nature":"LIABILITY","rowType":"LEDGER","depthLevel":1,
                        "openingDebit":"0.00","openingCredit":"100000.00","periodDebit":"0.00","periodCredit":"237880.00",
                        "closingDebit":"0.00","closingCredit":"337880.00","children":[]}
                     ]}
                    """.formatted(
                    GRP_CURRENT_ASSETS_ID, GRP_CURRENT_ASSETS_ID,
                    GRP_SUNDRY_DEBTORS_ID, GRP_SUNDRY_DEBTORS_ID, GRP_CURRENT_ASSETS_ID,
                    GRP_CAPITAL_ID, GRP_CAPITAL_ID,
                    LDG_ALPHA_DEBTOR_ID, LDG_ALPHA_DEBTOR_ID, GRP_SUNDRY_DEBTORS_ID,
                    LDG_SALES_18_ID, LDG_SALES_18_ID, GRP_CAPITAL_ID
                );
            } else if (path.endsWith("/reports/balance-sheet")) {
                resp = """
                    {"asOfDate":"2027-03-31","format":"HORIZONTAL","roundingScale":"UNITS",
                     "totalLiabilities":"500700.00","totalAssets":"500700.00",
                     "profitAndLossBalance":"120000.00","closingStockValue":"45000.00",
                     "unadjustedForexCredit":"700.00","unadjustedForexDebit":"0.00",
                     "openingBalanceDifference":"0.00","differenceAmount":"0.00","isBalanced":true,
                     "liabilityLines":[
                       {"id":"%s","lineType":"GROUP","code":"CAP","name":"Capital Account","amount":"300000.00","groupId":"%s","children":[]},
                       {"id":"%s","lineType":"GROUP","code":"CL","name":"Current Liabilities","amount":"80000.00","groupId":"%s","children":[]}
                     ],
                     "assetLines":[
                       {"id":"%s","lineType":"GROUP","code":"CA","name":"Current Assets","amount":"455700.00","groupId":"%s","children":[
                         {"id":"%s","lineType":"GROUP","code":"SD","name":"Sundry Debtors","amount":"338580.00","groupId":"%s","children":[]}
                       ]}
                     ]}
                    """.formatted(
                    GRP_CAPITAL_ID, GRP_CAPITAL_ID,
                    GRP_CURRENT_LIAB_ID, GRP_CURRENT_LIAB_ID,
                    GRP_CURRENT_ASSETS_ID, GRP_CURRENT_ASSETS_ID,
                    GRP_SUNDRY_DEBTORS_ID, GRP_SUNDRY_DEBTORS_ID
                );
            } else if (path.endsWith("/reports/profit-and-loss")) {
                resp = """
                    {"fromDate":"2026-04-01","toDate":"2027-03-31","format":"HORIZONTAL","roundingScale":"UNITS",
                     "openingStockValue":"25000.00","closingStockValue":"45000.00",
                     "salesTotal":"455000.00","purchaseTotal":"295000.00",
                     "directExpensesTotal":"0.00","directIncomesTotal":"0.00",
                     "indirectExpensesTotal":"60000.00","indirectIncomesTotal":"0.00",
                     "tradingTotal":"500000.00","grossProfit":"180000.00","grossLoss":"0.00",
                     "pnlTotal":"180000.00","netProfit":"120000.00","netLoss":"0.00","signedNetProfit":"120000.00",
                     "tradingDebitLines":[
                       {"id":"%s","lineType":"GROUP","code":"PUR","name":"Purchase Accounts","amount":"295000.00","pctOfSales":"64.84","groupId":"%s","children":[]}
                     ],
                     "tradingCreditLines":[
                       {"id":"%s","lineType":"GROUP","code":"SLS","name":"Sales Accounts","amount":"455000.00","pctOfSales":"100.00","groupId":"%s","children":[]}
                     ],
                     "pnlDebitLines":[
                       {"id":"%s","lineType":"GROUP","code":"IEX","name":"Indirect Expenses","amount":"60000.00","pctOfSales":"13.19","groupId":"%s","children":[]}
                     ],
                     "pnlCreditLines":[]}
                    """.formatted(
                    GRP_CURRENT_LIAB_ID, GRP_CURRENT_LIAB_ID,
                    GRP_SALES_ID, GRP_SALES_ID,
                    GRP_INDIRECT_EXP_ID, GRP_INDIRECT_EXP_ID
                );
            } else if (path.endsWith("/reports/schedule-iii")) {
                resp = """
                    {"entityFormat":"DIVISION_I","asOfDate":"2027-03-31",
                     "comparativeAsOfDate":"2026-03-31","roundingScale":"UNITS","totalAssets":"500700.00",
                     "totalEquityAndLiabilities":"500700.00","netProfitForPeriod":"120000.00","isBalanced":true,
                     "balanceSheetLines":[
                       {"lineCode":"I.1","label":"Shareholders' Funds","particulars":"Shareholders' Funds","section":"EQUITY_AND_LIABILITIES","noteNo":"1","indentLevel":0,"isSubtotal":false,"currentAmount":"300000.00","comparativeAmount":"250000.00"},
                       {"lineCode":"II.2","label":"Current Assets","particulars":"Current Assets","section":"ASSETS","noteNo":"2","indentLevel":0,"isSubtotal":false,"currentAmount":"500700.00","comparativeAmount":"410000.00"}
                     ],
                     "statementOfPnlLines":[
                       {"lineCode":"I","label":"Revenue from Operations","particulars":"Revenue from Operations","section":"REVENUE","noteNo":"3","indentLevel":0,"isSubtotal":false,"currentAmount":"455000.00","comparativeAmount":"380000.00"}
                     ],
                     "notes":[
                       {"noteNo":"1","lineCode":"I.1","title":"Share Capital & Reserves","totalAmount":"300000.00","currentTotal":"300000.00","comparativeTotal":"250000.00",
                        "items":[{"id":"%s","name":"Capital Account","currentAmount":"300000.00","comparativeAmount":"250000.00","entityType":"GROUP","ledgerId":null,"groupId":"%s"}],
                        "ledgerIds":[]}
                     ],
                     "unmappedLedgers":[
                       {"ledgerId":"%s","ledgerName":"Suspense Unmapped A/c","groupId":"%s","groupName":"Suspense A/c","nature":"ASSET","fallbackLineCode":"II.2","closingAmount":"1500.00","closingSide":"DR"}
                     ]}
                    """.formatted(GRP_CAPITAL_ID, GRP_CAPITAL_ID, LDG_UNMAPPED_ID, GRP_CURRENT_ASSETS_ID);
            } else if (path.endsWith("/reports/cash-flow")) {
                resp = """
                    {"fromDate":"2026-04-01","toDate":"2027-03-31",
                     "openingCashAndBank":"50000.00","closingCashAndBank":"170000.00",
                     "operatingInflow":"250000.00","operatingOutflow":"100000.00","netOperatingCashFlow":"150000.00",
                     "investingInflow":"0.00","investingOutflow":"50000.00","netInvestingCashFlow":"-50000.00",
                     "financingInflow":"20000.00","financingOutflow":"0.00","netFinancingCashFlow":"20000.00",
                     "netCashMovement":"120000.00","isReconciled":true,
                     "operatingLines":[{"category":"OPERATING","particulars":"Receipts from Debtors","groupId":"%s","inflow":"250000.00","outflow":"100000.00","netFlow":"150000.00"}],
                     "investingLines":[{"category":"INVESTING","particulars":"Purchase of Plant & Machinery","groupId":"%s","inflow":"0.00","outflow":"50000.00","netFlow":"-50000.00"}],
                     "financingLines":[{"category":"FINANCING","particulars":"Capital Introduced","groupId":"%s","inflow":"20000.00","outflow":"0.00","netFlow":"20000.00"}],
                     "activities":[],"monthlySummary":[]}
                    """.formatted(GRP_SUNDRY_DEBTORS_ID, GRP_CURRENT_ASSETS_ID, GRP_CAPITAL_ID);
            } else if (path.endsWith("/reports/funds-flow")) {
                resp = """
                    {"fromDate":"2026-04-01","toDate":"2027-03-31",
                     "openingCurrentAssets":"200000.00","closingCurrentAssets":"310000.00",
                     "openingCurrentLiabilities":"80000.00","closingCurrentLiabilities":"100000.00",
                     "openingWorkingCapital":"120000.00","closingWorkingCapital":"210000.00","workingCapitalChange":"90000.00",
                     "fundsFromOperations":"140000.00","totalSources":"140000.00","totalApplications":"50000.00",
                     "differenceAmount":"0.00","isBalanced":true,
                     "workingCapitalLines":[
                       {"groupId":"%s","section":"CURRENT_ASSETS","particulars":"Current Assets","openingAmount":"200000.00","closingAmount":"310000.00","changeAmount":"110000.00","workingCapitalImpact":"110000.00"}
                     ],
                     "sourcesOfFunds":[
                       {"id":"src-1","side":"SOURCE","particulars":"Funds from Operations","amount":"140000.00","groupId":"%s"}
                     ],
                     "applicationOfFunds":[
                       {"id":"app-1","side":"APPLICATION","particulars":"Purchase of Fixed Assets","amount":"50000.00","groupId":"%s"}
                     ],
                     "monthlySummary":[]}
                    """.formatted(GRP_CURRENT_ASSETS_ID, GRP_CAPITAL_ID, GRP_CURRENT_LIAB_ID);
            } else if (path.endsWith("/reports/ratios")) {
                resp = """
                    {"fromDate":"2026-04-01","toDate":"2027-03-31",
                     "workingCapital":"375700.00","cashInHand":"25000.00","bankAccounts":"145000.00","bankOdAc":"12000.00",
                     "sundryDebtors":"338580.00","sundryCreditors":"80000.00",
                     "debtorsDueTillToday":"95000.00","creditorsDueTillToday":"30000.00",
                     "salesAccounts":"455000.00","purchaseAccounts":"295000.00","stockInHand":"45000.00",
                     "netProfit":"120000.00","currentRatio":"5.70","quickRatio":"5.13","debtEquityRatio":"0.27",
                     "grossProfitPct":"39.56","netProfitPct":"26.37","operatingCostPct":"78.02",
                     "inventoryTurnover":"6.56","receivableTurnoverDays":"72.10","workingCapitalTurnover":"1.21",
                     "returnOnInvestmentPct":"40.00","returnOnWorkingCapitalPct":"31.94",
                     "items":[]}
                    """;
            } else if (path.endsWith("/reports/ageing")) {
                String buckets = query.contains("buckets=0,15,45,90") ? "0,15,45,90" : "0,30,60,90";
                String ageingBy = query.contains("ageingBy=BILL_DATE") ? "BILL_DATE" : "DUE_DATE";
                resp = """
                    {"type":"RECEIVABLES","asOfDate":"2027-03-31","ageingBy":"%s","bucketsSpec":"%s",
                     "bucket0To30":"50000.00","bucket31To60":"25000.00","bucket61To90":"0.00","bucketOver90":"0.00",
                     "bucketDefinitions":[
                       {"code":"0_30","label":"0-30 Days","minDays":0,"maxDaysInclusive":30},
                       {"code":"31_60","label":"31-60 Days","minDays":31,"maxDaysInclusive":60},
                       {"code":"OVER_60","label":">60 Days","minDays":61,"maxDaysInclusive":null}
                     ],
                     "dynamicBucketTotals":{"0_30":"50000.00","31_60":"25000.00","OVER_60":"0.00"},
                     "totalPendingAmount":"75000.00","totalOnAccountAmount":"5000.00","netPendingAfterOnAccount":"70000.00",
                     "partySummaries":[],
                     "bills":[
                       {"id":"%s","voucherId":"%s","ledgerId":"%s","partyName":"Alpha Debtors","billName":"INV-2026-001",
                        "billDate":"2026-04-10","dueDate":"2026-05-10","ageDays":45,"overdueDays":35,"bucket":"31_60",
                        "originalAmount":"75000.00","pendingAmount":"75000.00",
                        "bucket0To30":"0.00","bucket31To60":"75000.00","bucket61To90":"0.00","bucketOver90":"0.00",
                        "dynamicBucketAmounts":{"0_30":"0.00","31_60":"75000.00","OVER_60":"0.00"}}
                     ],
                     "onAccountRows":[
                       {"ledgerId":"%s","partyName":"Alpha Debtors","onAccountAmount":"5000.00","side":"CR"}
                     ]}
                    """.formatted(ageingBy, buckets, UUID.randomUUID(), VCH_SALES_ID, LDG_ALPHA_DEBTOR_ID, LDG_ALPHA_DEBTOR_ID);
            } else if (path.endsWith("/reports/cost-centres")) {
                String view = query.contains("COST_CENTRE_BREAKUP") ? "COST_CENTRE_BREAKUP"
                    : (query.contains("LEDGER_BREAKUP") ? "LEDGER_BREAKUP"
                    : (query.contains("GROUP_BREAKUP") ? "GROUP_BREAKUP" : "CATEGORY_SUMMARY"));
                resp = """
                    {"view":"%s","title":"Cost Centres — %s","fromDate":"2026-04-01","toDate":"2027-03-31",
                     "totalDebit":"60000.00","totalCredit":"120000.00","netBalance":"60000.00","netSide":"CR",
                     "rows":[
                       {"entityId":"%s","rowType":"COST_CENTRE","name":"Bengaluru Branch",
                        "categoryId":"%s","categoryName":"Primary Cost Category",
                        "costCentreId":"%s","costCentreName":"Bengaluru Branch",
                        "ledgerId":"%s","groupId":"%s","depthLevel":0,"voucherCount":4,
                        "debitTotal":"60000.00","creditTotal":"120000.00","closingBalance":"60000.00","closingSide":"CR",
                        "children":[]}
                     ],"voucherRows":[]}
                    """.formatted(view, view, COST_CENTRE_ID, COST_CAT_ID, COST_CENTRE_ID, LDG_ALPHA_DEBTOR_ID, GRP_INDIRECT_EXP_ID);
            } else if (path.endsWith("/reports/statistics")) {
                resp = """
                    {"fromDate":"2026-04-01","toDate":"2027-03-31","totalVouchers":15,"totalOptionalVouchers":1,
                     "totalCancelledVouchers":0,"totalPostDatedVouchers":2,"totalPostedVouchers":12,
                     "totalDraftVouchers":0,"totalActiveVouchers":15,"totalMasterTypes":2,
                     "voucherTypeCounts":[
                       {"voucherTypeId":"%s","name":"Sales","abbreviation":"Sales","baseCategory":"SALES",
                        "postedCount":7,"optionalCount":0,"cancelledCount":0,"draftCount":0,"postDatedCount":1,"activeCount":8,"totalCount":8},
                       {"voucherTypeId":"%s","name":"Payment","abbreviation":"Pymt","baseCategory":"PAYMENT",
                        "postedCount":5,"optionalCount":1,"cancelledCount":0,"draftCount":0,"postDatedCount":1,"activeCount":7,"totalCount":7}
                     ],
                     "masterCounts":[
                       {"code":"GROUP","name":"Groups","count":28,"route":"/app/masters/groups"},
                       {"code":"LEDGER","name":"Ledgers","count":14,"route":"/app/masters/ledgers"}
                     ]}
                    """.formatted(UUID.randomUUID(), UUID.randomUUID());
            } else if (path.endsWith("/reports/account-books")) {
                boolean isGroupSummary = query.contains("bookType=GROUP_SUMMARY");
                boolean isColumnar = query.contains("columnar=true");
                if (isGroupSummary) {
                    resp = """
                        {"bookType":"GROUP_SUMMARY","title":"Group Summary — Sundry Debtors","fromDate":"2026-04-01","toDate":"2027-03-31",
                         "groupId":"%s","groupName":"Sundry Debtors","totalDebit":"238580.00","totalCredit":"0.00","closingDebit":"338580.00","closingCredit":"0.00",
                         "summaryRows":[
                           {"entityId":"%s","rowType":"LEDGER","name":"Alpha Debtors","parentGroupId":"%s","parentGroupName":"Sundry Debtors",
                            "periodDebit":"238580.00","periodCredit":"0.00","closingDebit":"338580.00","closingCredit":"0.00","children":[]}
                         ],"monthlySummary":[],"voucherRows":[]}
                        """.formatted(GRP_SUNDRY_DEBTORS_ID, LDG_ALPHA_DEBTOR_ID, GRP_SUNDRY_DEBTORS_ID);
                } else if (isColumnar) {
                    resp = """
                        {"bookType":"SALES_REGISTER","title":"Sales Register","fromDate":"2026-04-01","toDate":"2027-03-31",
                         "columnar":true,"columnHeaders":["Sales @ 18%%","Output CGST","Output SGST"],
                         "columnTotals":{"Sales @ 18%%":"100000.00","Output CGST":"9000.00","Output SGST":"9000.00"},
                         "totalDebit":"118000.00","totalCredit":"118000.00","closingDebit":"118000.00","closingCredit":"0.00",
                         "voucherRows":[
                           {"voucherId":"%s","voucherDate":"2026-04-15","voucherTypeName":"Sales","voucherNumber":"SLS-2026-001",
                            "particulars":"Alpha Debtors","debitAmount":"118000.00","creditAmount":"0.00","runningBalance":"118000.00","runningSide":"Dr",
                            "columnAmounts":{"Sales @ 18%%":"100000.00","Output CGST":"9000.00","Output SGST":"9000.00"}}
                         ],"monthlySummary":[],"summaryRows":[]}
                        """.formatted(VCH_SALES_ID);
                } else {
                    resp = """
                        {"bookType":"%s","title":"Account Register","fromDate":"2026-04-01","toDate":"2027-03-31",
                         "ledgerId":"%s","ledgerName":"Alpha Debtors","totalDebit":"118000.00","totalCredit":"0.00","closingDebit":"118000.00","closingCredit":"0.00",
                         "monthlySummary":[
                           {"monthKey":"2026-04","monthLabel":"April 2026","fromDate":"2026-04-01","toDate":"2026-04-30",
                            "voucherCount":1,"debitTotal":"118000.00","creditTotal":"0.00","closingBalance":"118000.00","closingSide":"Dr"}
                         ],
                         "voucherRows":[
                           {"voucherId":"%s","voucherDate":"2026-04-15","voucherTypeName":"Sales","voucherNumber":"SLS-2026-001",
                            "particulars":"Alpha Debtors","debitAmount":"118000.00","creditAmount":"0.00","runningBalance":"118000.00","runningSide":"Dr"},
                           {"voucherId":"%s","voucherDate":"2026-04-18","voucherTypeName":"Sales","voucherNumber":"SLS-2026-002",
                            "particulars":"Alpha Debtors","debitAmount":"59000.00","creditAmount":"0.00","runningBalance":"177000.00","runningSide":"Dr"}
                         ],"summaryRows":[]}
                        """.formatted(
                        query.contains("LEDGER_VOUCHERS") ? "LEDGER_VOUCHERS" : "SALES_REGISTER",
                        LDG_ALPHA_DEBTOR_ID,
                        VCH_SALES_ID,
                        VCH_SALES_ID
                    );
                }
            } else if (path.endsWith("/reports/exceptions")) {
                if (query.contains("NEGATIVE_STOCK")) {
                    resp = """
                        {"type":"NEGATIVE_STOCK","title":"Negative Stock","fromDate":"2026-04-01","toDate":"2027-03-31","rowCount":1,
                         "rows":[{"entityType":"STOCK_ITEM","entityId":"%s","particulars":"Widget-FIFO","referenceNumber":"SKU-01","date":"2026-04-15","quantity":"-4.000","creditAmount":"0.00","balanceOrAmount":"-400.00","status":"NEGATIVE"}]}
                        """.formatted(ITEM_WIDGET_ID);
                } else if (query.contains("NEGATIVE_LEDGERS")) {
                    resp = """
                        {"type":"NEGATIVE_LEDGERS","title":"Negative Ledgers","fromDate":"2026-04-01","toDate":"2027-03-31","rowCount":1,
                         "rows":[{"entityType":"LEDGER","entityId":"%s","particulars":"Cash in Hand","referenceNumber":"CASH","date":"2026-04-15","debitAmount":"0.00","creditAmount":"2500.00","balanceOrAmount":"2500.00","status":"NEGATIVE"}]}
                        """.formatted(LDG_CASH_ID);
                } else if (query.contains("OVERDUE_RECEIVABLES")) {
                    resp = """
                        {"type":"OVERDUE_RECEIVABLES","title":"Overdue Receivables","fromDate":"2026-04-01","toDate":"2027-03-31","rowCount":1,
                         "rows":[{"entityType":"BILL","entityId":"%s","particulars":"Alpha Debtors","referenceNumber":"INV-2026-001","date":"2026-04-10","dueDate":"2026-05-10","debitAmount":"75000.00","creditAmount":"0.00","balanceOrAmount":"75000.00","overdueDays":35,"status":"OVERDUE"}]}
                        """.formatted(UUID.randomUUID());
                } else if (query.contains("POST_DATED_VOUCHERS")) {
                    resp = """
                        {"type":"POST_DATED_VOUCHERS","title":"Post-Dated Vouchers","fromDate":"2026-04-01","toDate":"2027-03-31","rowCount":1,
                         "rows":[{"entityType":"VOUCHER","entityId":"%s","particulars":"Alpha Debtors (PDC)","referenceNumber":"PDC-001","date":"2026-06-30","debitAmount":"25000.00","creditAmount":"0.00","balanceOrAmount":"25000.00","status":"POST_DATED"}]}
                        """.formatted(VCH_POST_DATED_ID);
                }
            } else if (path.endsWith("/reports/stock-query")) {
                resp = """
                    {"stockItemId":"%s","stockItemName":"Widget-FIFO","uomSymbol":"NOS","costingMethod":"FIFO",
                     "fromDate":"2026-04-01","toDate":"2027-03-31","openingQty":"0.000","inwardQty":"10.000",
                     "outwardQty":"14.000","closingQty":"-4.000","closingRate":"100.00","closingValue":"-400.00",
                     "pendingSalesOrders":[],"pendingPurchaseOrders":[],"sameCategoryAlternatives":[],
                     "godownBreakup":[],"batchBreakup":[],"movements":[]}
                    """.formatted(ITEM_WIDGET_ID);
            } else if (path.contains("/vouchers/")) {
                UUID vid = path.endsWith(VCH_POST_DATED_ID.toString()) ? VCH_POST_DATED_ID : VCH_SALES_ID;
                String vno = vid.equals(VCH_POST_DATED_ID) ? "PDC-001" : "SLS-2026-001";
                resp = """
                    {"id":"%s","companyId":"%s","voucherTypeName":"Sales","voucherTypeCategory":"SALES",
                     "voucherNumber":"%s","voucherDate":"2026-04-15",
                     "status":"POSTED","postingNature":"%s","persistedView":"ACCOUNTING_VOUCHER",
                     "totalDebit":"118000.00","totalCredit":"118000.00","narration":"Sales invoice","versionNo":1,
                     "lines":[
                       {"lineNo":1,"side":"DR","ledgerId":"%s","ledgerName":"Alpha Debtors","amount":"118000.00"},
                       {"lineNo":2,"side":"CR","ledgerId":"%s","ledgerName":"Sales @ 18%%","amount":"118000.00"}
                     ],"inventoryLines":[]}
                    """.formatted(
                    vid, COMPANY_ID, vno,
                    vid.equals(VCH_POST_DATED_ID) ? "POST_DATED" : "NORMAL",
                    LDG_ALPHA_DEBTOR_ID, LDG_SALES_18_ID
                );
            } else if (path.endsWith("/ledgers")) {
                resp = """
                    {"items":[
                      {"id":"%s","name":"Alpha Debtors","groupId":"%s","groupName":"Sundry Debtors"},
                      {"id":"%s","name":"Cash in Hand","groupId":"%s","groupName":"Cash-in-Hand"}
                    ]}
                    """.formatted(LDG_ALPHA_DEBTOR_ID, GRP_SUNDRY_DEBTORS_ID, LDG_CASH_ID, GRP_CURRENT_ASSETS_ID);
            } else if (path.endsWith("/voucher-types")) {
                resp = """
                    [{"id":"%s","name":"Sales","category":"SALES","numberingMethod":"AUTOMATIC","active":true}]
                    """.formatted(UUID.randomUUID());
            } else if (path.endsWith("/stock-items") || path.endsWith("/stock-groups") || path.endsWith("/godowns")) {
                resp = "[]";
            }
            sendJson(ex, 200, resp, "\"v1\"");
        }

        private static String mergeClearableOptionalField(JsonNode in, JsonNode prev, String field) {
            JsonNode supplied = in.get(field);
            if (supplied != null && !supplied.isNull()) {
                String trimmed = supplied.asString("").trim();
                return trimmed.isEmpty() ? null : trimmed;
            }
            JsonNode prior = prev.get(field);
            return prior != null && !prior.isNull() ? prior.asString() : null;
        }

        private static void sendJson(HttpExchange ex, int status, String json, String etag) throws IOException {
            byte[] out = json.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            if (etag != null) {
                ex.getResponseHeaders().set("ETag", etag);
            }
            ex.sendResponseHeaders(status, out.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(out);
            }
            ex.close();
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
