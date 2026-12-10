package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.auth.AdmittedNativeIssuerProfile;
import com.raster.moneycraft.desktop.auth.HostNativeIssuerFactory;
import com.raster.moneycraft.desktop.auth.InMemoryAccessTokenHolder;
import com.raster.moneycraft.desktop.auth.NativePkceAuthClient;
import com.raster.moneycraft.desktop.auth.PlatformSecretStoreCredentialVault;
import com.raster.moneycraft.desktop.client.ContextEpochGuard;
import com.raster.moneycraft.desktop.client.DesktopApiClient;
import com.raster.moneycraft.desktop.client.DesktopClientConfig;
import com.raster.moneycraft.desktop.client.DesktopJcsCanonicalizer;
import com.raster.moneycraft.desktop.client.DesktopSessionCoordinator;
import com.raster.moneycraft.desktop.client.VersionedResponse;
import com.raster.moneycraft.desktop.client.dto.CompanyDto;
import com.raster.moneycraft.desktop.client.dto.MasterDtos;
import com.raster.moneycraft.desktop.client.dto.SupplyChainDtos;
import com.raster.moneycraft.desktop.client.dto.UpsertVoucherCommand;
import com.raster.moneycraft.desktop.client.dto.VoucherDto;
import com.raster.moneycraft.desktop.client.dto.VoucherInventoryLineDto;
import com.raster.moneycraft.desktop.device.PrintAttemptLedger;
import com.raster.moneycraft.desktop.device.ScaleAndBarcodeCaptureManager;
import com.raster.moneycraft.desktop.help.ContextualHelpCatalog;
import com.raster.moneycraft.desktop.keyboard.DesktopCommandRegistry;
import com.raster.moneycraft.desktop.preferences.DesktopPreferencesManager;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import javax.swing.Action;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Comprehensive Wave 4 Java 25 Swing Desktop parity proof covering ALL 7 Wave 4 Swing gaps
 * ({@code GAP-W4-SWG-001} through {@code GAP-W4-SWG-007}) against the exact shipped Spring Boot 4.1
 * {@code /api/v1} wire contracts and server-admitted {@code UiPreferencesService} registries.
 */
final class Wave4SwingInventorySupplyChainParityTest {

    private static final UUID COMPANY_ID = UUID.fromString("44444444-1111-4111-8111-444444444401");
    private static final UUID GRP_ELECTRONICS_ID = UUID.fromString("44444444-2222-4222-8222-444444444401");
    private static final UUID ITEM_WIDGET_FIFO_ID = UUID.fromString("44444444-3333-4333-8333-444444444401");
    private static final UUID ITEM_WIDGET_AVG_ID = UUID.fromString("44444444-3333-4333-8333-444444444402");
    private static final UUID ITEM_RAW_STEEL_ID = UUID.fromString("44444444-3333-4333-8333-444444444403");
    private static final UUID ITEM_FINISHED_PUMP_ID = UUID.fromString("44444444-3333-4333-8333-444444444404");
    private static final UUID ITEM_STEEL_SCRAP_ID = UUID.fromString("44444444-3333-4333-8333-444444444405");
    private static final UUID UOM_NOS_ID = UUID.fromString("44444444-4444-4444-8444-444444444401");
    private static final UUID GODOWN_PARENT_GROUP_ID = UUID.fromString("44444444-5555-4555-8555-444444444400");
    private static final UUID GODOWN_MAIN_ID = UUID.fromString("44444444-5555-4555-8555-444444444401");
    private static final UUID GODOWN_CHENNAI_ID = UUID.fromString("44444444-5555-4555-8555-444444444402");
    private static final UUID BOM_PUMP_ID = UUID.fromString("44444444-6666-4666-8666-444444444401");
    private static final UUID LEDGER_PARTY_DEBTOR_ID = UUID.fromString("44444444-7777-4777-8777-444444444401");
    private static final UUID LEDGER_SALES_ID = UUID.fromString("44444444-7777-4777-8777-444444444402");
    private static final UUID LEDGER_POWER_ID = UUID.fromString("44444444-7777-4777-8777-444444444403");
    private static final UUID LEDGER_WAGES_ID = UUID.fromString("44444444-7777-4777-8777-444444444404");
    private static final UUID ORDER_VOUCHER_ID = UUID.fromString("44444444-8888-4888-8888-444444444401");
    private static final UUID ORDER_ALLOC_ID = UUID.fromString("44444444-8888-4888-8888-444444444402");
    private static final UUID SAMPLE_VOUCHER_ID = UUID.fromString("44444444-9999-4999-8999-444444444401");
    private static final UUID LINKED_INWARD_ALLOC_ID = UUID.fromString("44444444-aaaa-4aaa-8aaa-444444444401");

    @TempDir
    Path tempDir;

    // =========================================================================
    // GAP-W4-SWG-001: Real Multi-Row Inventory Reports & Golden Vector B Parity
    // =========================================================================

    @Test
    void gap001_allInventoryReportsRenderRealMultiRowServerDataAndGoldenVectorBZeroBogusStubs() throws Exception {
        try (MockWave4Server server = new MockWave4Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            ReportsWorkbenchPanel reports = frame.reportsWorkbenchPanel();

            // 1. Stock Summary: exact Golden Vector B rows (Widget-FIFO 1340.00, Widget-AVG 1143.04, Electronics 2483.04)
            reports.activateRoute("REPORT:STOCK_SUMMARY", null);
            frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() == 4, 3000);
            assertTrue(String.valueOf(frame.reportsExplorerTableModel().getValueAt(0, 0)).contains("Electronics"));
            assertEquals("2483.04", String.valueOf(frame.reportsExplorerTableModel().getValueAt(0, 5)));
            assertTrue(String.valueOf(frame.reportsExplorerTableModel().getValueAt(1, 0)).contains("Widget-FIFO"));
            assertTrue(String.valueOf(frame.reportsExplorerTableModel().getValueAt(1, 5)).contains("1340.00"));
            assertTrue(String.valueOf(frame.reportsExplorerTableModel().getValueAt(2, 0)).contains("Widget-AVG"));
            assertTrue(String.valueOf(frame.reportsExplorerTableModel().getValueAt(2, 5)).contains("1143.04"));
            assertEquals("GRAND TOTAL", String.valueOf(frame.reportsExplorerTableModel().getValueAt(3, 0)));
            assertTrue(String.valueOf(frame.reportsExplorerTableModel().getValueAt(3, 5)).contains("2483.04"));

            // 2. Movement Analysis WITHOUT stockItemId (zero HTTP 400!)
            server.requests.clear();
            reports.activateRoute("INV_BOOK:MOVEMENT_ANALYSIS", null);
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() == 2, 3000);
            RecordedRequest movReq = server.findFirst("GET", "/reports/movement-analysis");
            assertNotNull(movReq);
            assertTrue(movReq.query().contains("groupBy=ITEM"));
            assertFalse(movReq.query().contains("stockItemId="));

            // 3. Sales & Purchase Order Outstandings pass canonical SALES_ORDER / PURCHASE_ORDER (zero HTTP 422!)
            server.requests.clear();
            reports.activateRoute("INV_BOOK:SALES_ORDERS", null);
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 2, 3000);
            RecordedRequest soReq = server.findFirst("GET", "/orders/open");
            assertNotNull(soReq);
            assertTrue(soReq.query().contains("orderType=SALES_ORDER"), "Must send canonical SALES_ORDER, got: " + soReq.query());

            server.requests.clear();
            reports.activateRoute("INV_BOOK:PURCHASE_ORDERS", null);
            awaitCondition(() -> !server.findRequests("GET", "/orders/open").isEmpty(), 3000);
            RecordedRequest poReq = server.findFirst("GET", "/orders/open");
            assertTrue(poReq.query().contains("orderType=PURCHASE_ORDER"), "Must send canonical PURCHASE_ORDER, got: " + poReq.query());

            // 4. Batch Ageing with EXPIRED / EXPIRING_SOON / FRESH buckets + counts + filter
            reports.activateRoute("INV_BOOK:BATCH_AGEING", null);
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() == 4, 3000); // 3 batches + total
            assertTrue(reports.summaryMetricsLabel().getText().contains("Expired: 1"));
            assertTrue(reports.summaryMetricsLabel().getText().contains("Expiring Soon: 1"));
            assertTrue(reports.summaryMetricsLabel().getText().contains("Fresh: 1"));
            reports.batchBucketCombo().setSelectedItem("EXPIRED");
            assertEquals(2, frame.reportsExplorerTableModel().getRowCount()); // 1 expired + total

            // 5. Bills Pending (SALES_BILLS_TO_MAKE & PURCHASE_BILLS_TO_RECEIVE)
            server.requests.clear();
            reports.activateRoute("INV_BOOK:SALES_BILLS_PENDING", null);
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 2, 3000);
            assertTrue(server.findFirst("GET", "/reports/bills-pending").query().contains("type=SALES_BILLS_TO_MAKE"));

            // 6. Inventory Registers (STOCK_TRANSFERS & PHYSICAL_STOCK)
            server.requests.clear();
            reports.activateRoute("INV_BOOK:PHYSICAL_STOCK", null);
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 2, 3000);
            assertTrue(server.findFirst("GET", "/reports/inventory-registers").query().contains("type=PHYSICAL_STOCK"));
            assertTrue(String.valueOf(frame.reportsExplorerTableModel().getValueAt(0, 3)).contains("100.000 -> 85.000"));

            // 7. Hierarchical Godown Summary, Stock Category Summary & BOM Cost Estimation
            reports.activateRoute("INV_STMT:GODOWN_SUMMARY", null);
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 3, 3000);
            assertTrue(String.valueOf(frame.reportsExplorerTableModel().getValueAt(0, 0)).contains("South Hub [Group Only]"));

            server.requests.clear();
            reports.activateRoute("INV_STMT:CATEGORY_SUMMARY", null);
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 2, 3000);
            assertNotNull(server.findFirst("GET", "/reports/stock-category-summary"));

            server.requests.clear();
            reports.activateRoute("INV_STMT:BOM_ESTIMATION", null);
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 1, 3000);
            assertNotNull(server.findFirst("GET", "/reports/bom-cost-estimation"));
            assertTrue(String.valueOf(frame.reportsExplorerTableModel().getValueAt(0, 5)).contains("190.00/u"));

            // 8. 360° Stock Query multi-section rendering (ATP, Last Pur/Sale, Godowns, Pending Orders, Same-Category Alts, Movements)
            reports.openStockQueryForItem(ITEM_WIDGET_FIFO_ID);
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 7, 3000);
            assertTrue(reports.summaryMetricsLabel().getText().contains("ATP: 16.000"));
            assertTrue(String.valueOf(frame.reportsExplorerTableModel().getValueAt(0, 1)).contains("HSN 8471"));
            assertTrue(String.valueOf(frame.reportsExplorerTableModel().getValueAt(0, 2)).contains("NRV"));
            // Pivot to Same-Category Alternative row on Enter!
            int altRow = findRowContaining(frame.reportsExplorerTableModel(), "[Same-Category Alt]");
            assertTrue(altRow >= 0, "360° Stock Query must render Same-Category Alternatives");
            reports.reportTable().setRowSelectionInterval(altRow, altRow);
            server.requests.clear();
            assertTrue(reports.drillIntoSelectedRowVoucher());
            awaitCondition(() -> !server.findRequests("GET", "/reports/stock-query").isEmpty(), 3000);
            assertTrue(server.findFirst("GET", "/reports/stock-query").query().contains("stockItemId=" + ITEM_WIDGET_AVG_ID));
        }
    }

    // =========================================================================
    // GAP-W4-SWG-002: O2C/P2P Tracking Linkage, Open Order Picker & Alt+W Pre-Close
    // =========================================================================

    @Test
    void gap002_o2cP2pOrderTrackingLinkageOpenOrderPickerAndAltWPreclose() throws Exception {
        try (MockWave4Server server = new MockWave4Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            VoucherEntryPanel vep = frame.voucherEntryPanel();
            JComponent shell = frame.shellContentPanel();

            frame.selectVoucherType("Delivery Note");
            awaitCondition(() -> vep.loadedStockItems().size() >= 4, 3000);

            // 1. Alt+Shift+O opens keyboard-navigable voucher.openOrderPicker calling GET /orders/open
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke("alt shift O"));
            assertEquals("voucher.openOrderPicker", frame.commandRegistry().activeModalContextId().orElseThrow());
            OpenOrderPickerDialog picker = frame.activeOpenOrderPickerDialog();
            assertNotNull(picker);
            awaitCondition(() -> picker.visibleOrders().size() == 1, 3000);
            assertTrue(server.findFirst("GET", "/orders/open").query().contains("orderType=SALES_ORDER"));

            // Space selects row, Apply imports orderRefNo, trackingNo, dueOnDate onto item grid!
            picker.toggleCheckedForHighlightedRow();
            long pickerGen = frame.commandRegistry().activeModalGeneration();
            pressModalChar(frame, pickerGen, KeyEvent.VK_A, 'a');
            assertTrue(frame.commandRegistry().activeModalContextId().isEmpty());
            assertEquals(1, vep.itemGridTableModel().getRowCount());
            assertEquals("SO/26-27/001", String.valueOf(vep.itemGridTableModel().getValueAt(0, 10)));
            assertEquals("DN-TRK-001", String.valueOf(vep.itemGridTableModel().getValueAt(0, 11)));
            assertEquals("2026-05-15", String.valueOf(vep.itemGridTableModel().getValueAt(0, 12)));

            // Attach linkedInwardAllocationId & allowOverFulfillment, build wire command, and verify round-trip hydration
            vep.setLinkedInwardAllocationForItemRow(0, LINKED_INWARD_ALLOC_ID);
            vep.allowOverFulfillmentCheckBox().setSelected(true);
            UpsertVoucherCommand cmd = vep.buildUpsertVoucherCommand("POST", LocalDate.of(2026, 4, 15));
            assertEquals(1, cmd.inventoryLines().size());
            VoucherInventoryLineDto line = cmd.inventoryLines().get(0);
            assertEquals("SO/26-27/001", line.orderRefNo());
            assertEquals("DN-TRK-001", line.trackingNo());
            assertEquals(LocalDate.of(2026, 5, 15), line.dueOnDate());
            assertEquals(LINKED_INWARD_ALLOC_ID, line.linkedInwardAllocationId());
            assertEquals(Boolean.TRUE, line.allowOverFulfillment());

            // Hydrate from VoucherDto and assert linkage fields survive reload
            VoucherDto reloaded = new VoucherDto(
                SAMPLE_VOUCHER_ID, COMPANY_ID, null, null, null, "Delivery Note", "DELIVERY_NOTE",
                null, "POSTED", "NORMAL", "ITEM_INVOICE", "SINGLE_STEP", false, "DN-1", 1L,
                LocalDate.of(2026, 4, 15), LocalDate.of(2026, 4, 15), null, null, null,
                LEDGER_PARTY_DEBTOR_ID, "Acme Customer", LEDGER_SALES_ID, "Sales Account", "33",
                null, null, null, "33", false, null, "INR", BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO,
                "Linked delivery", null, 1L, 1L, 1, 2L, null, null, null, null, null, null,
                null, null, null, null, null, null, null, List.of(), List.of(line), null, List.of()
            );
            vep.hydrateFromVoucher(reloaded, "\"v2\"", false);
            assertEquals("SO/26-27/001", String.valueOf(vep.itemGridTableModel().getValueAt(0, 10)));
            assertEquals("DN-TRK-001", String.valueOf(vep.itemGridTableModel().getValueAt(0, 11)));
            assertEquals("2026-05-15", String.valueOf(vep.itemGridTableModel().getValueAt(0, 12)));
            assertEquals(LINKED_INWARD_ALLOC_ID, vep.linkedInwardAllocationForItemRow(0));

            // 2. Order Pre-Close modal (Alt+W) from Sales Order Outstandings -> POST /orders/{id}/preclose with If-Match!
            frame.setVoucherDraftDirty(false);
            frame.reportsWorkbenchPanel().activateRoute("INV_BOOK:SALES_ORDERS", null);
            frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 2, 3000);
            frame.reportsWorkbenchPanel().reportTable().setRowSelectionInterval(0, 0);

            fireKeyStroke(shell, KeyStroke.getKeyStroke("alt W"));
            assertEquals("order.preclose", frame.commandRegistry().activeModalContextId().orElseThrow());
            OrderPrecloseDialog precloseDlg = frame.activeOrderPrecloseDialog();
            assertNotNull(precloseDlg);

            // Reject blank reason
            precloseDlg.reasonField().setText("   ");
            assertNull(precloseDlg.validateAndBuild(), "Blank reason must be rejected");
            // Reject qty > pending
            precloseDlg.precloseQtyField().setText("999.000");
            precloseDlg.reasonField().setText("Customer cancelled balance");
            assertNull(precloseDlg.validateAndBuild(), "Qty > pendingQty must be rejected");

            // Valid pre-close submits with If-Match & Idempotency-Key
            server.requests.clear();
            precloseDlg.precloseQtyField().setText("5.000");
            precloseDlg.reasonField().setText("Customer cancelled balance");
            long precloseGen = frame.commandRegistry().activeModalGeneration();
            pressModalChar(frame, precloseGen, KeyEvent.VK_P, 'p');
            awaitCondition(() -> !server.findRequests("POST", "/orders/" + ORDER_ALLOC_ID + "/preclose").isEmpty(), 3000);
            RecordedRequest pcReq = server.findFirst("POST", "/orders/" + ORDER_ALLOC_ID + "/preclose");
            assertEquals("\"v2\"", pcReq.ifMatch());
            assertNotNull(pcReq.idempotencyKey());
            assertEquals("5.000", pcReq.jsonBody().path("precloseQty").asString());
            assertEquals("Customer cancelled balance", pcReq.jsonBody().path("reason").asString());
        }
    }

    // =========================================================================
    // GAP-W4-SWG-003: Real Swing BOM Manufacturing Journal Canvas
    // =========================================================================

    @Test
    void gap003_bomManufacturingJournalLivePreviewCoProductsAdditionalCostsAndPersistedView() throws Exception {
        try (MockWave4Server server = new MockWave4Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            VoucherEntryPanel vep = frame.voucherEntryPanel();
            JComponent shell = frame.shellContentPanel();

            frame.selectVoucherType("Stock Journal");
            awaitCondition(() -> vep.loadedBoms().size() == 1 && vep.loadedGodowns().size() == 3, 3000);

            // Switch to Manufacturing Journal (Ctrl+H)
            fireKeyStroke(shell, KeyStroke.getKeyStroke("ctrl H"));
            assertEquals(VoucherEntryPanel.MODE_MANUFACTURING_JOURNAL, frame.activeVoucherMode());

            // Target Godown dropdown excludes non-storage parent godown ("South Hub")!
            assertEquals(2, vep.storageGodowns().size());
            assertTrue(vep.storageGodowns().stream().noneMatch(g -> "South Hub".equals(g.name())));

            // Select Finished Product + Qty 10 + Add Additional Cost -> Alt+B runs live POST /vouchers/manufacturing-preview
            vep.finishedProductCombo().setSelectedById(ITEM_FINISHED_PUMP_ID);
            vep.mfgQtyField().setText("10.000");
            vep.addManufacturingAdditionalCostRow("Factory Power", "Electricity 10%", "PERCENTAGE", new BigDecimal("10.00"), BigDecimal.ZERO);

            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke("alt B"));
            awaitCondition(() -> !server.findRequests("POST", "/vouchers/manufacturing-preview").isEmpty(), 3000);
            awaitCondition(() -> vep.mfgCoProductsTableModel().getRowCount() == 1, 3000);

            // Verify ORACLE-INV-004 BOM Landed Cost breakdown
            assertEquals(1, vep.stockSourceTableModel().getRowCount());
            assertEquals("Raw Steel", String.valueOf(vep.stockSourceTableModel().getValueAt(0, 0)));
            assertEquals("1600.00", String.valueOf(vep.stockSourceTableModel().getValueAt(0, 5)));
            assertEquals(1, vep.stockDestTableModel().getRowCount());
            assertEquals("190.00", String.valueOf(vep.stockDestTableModel().getValueAt(0, 4)));
            assertEquals("1900.00", String.valueOf(vep.stockDestTableModel().getValueAt(0, 5)));
            assertEquals("Steel Scrap", String.valueOf(vep.mfgCoProductsTableModel().getValueAt(0, 0)));
            assertEquals("100.00", String.valueOf(vep.mfgCoProductsTableModel().getValueAt(0, 6)));
            assertEquals(2, vep.mfgAdditionalCostsTableModel().getRowCount());
            assertTrue(vep.mfgCostSummaryLabel().getText().contains("Unit Rate \u20B9 190.00"));

            // Save (Ctrl+A) -> verify persistedView = "MANUFACTURING_JOURNAL", bomId, manufacturingAdditionalCosts[], & all 3 lines
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke("ctrl A"));
            awaitCondition(() -> !server.findRequests("POST", "/vouchers").isEmpty(), 3000);
            JsonNode body = server.findFirst("POST", "/vouchers").jsonBody();
            assertEquals("MANUFACTURING_JOURNAL", body.path("persistedView").asString());
            assertEquals(BOM_PUMP_ID.toString(), body.path("bomId").asString());
            assertEquals(2, body.path("manufacturingAdditionalCosts").size());
            assertEquals(3, body.path("inventoryLines").size()); // 1 OUTWARD raw + 1 INWARD finished + 1 INWARD scrap

            // Hydrate saved Manufacturing Journal -> stays in MODE_MANUFACTURING_JOURNAL (NOT reset to STOCK_JOURNAL!)
            UpsertVoucherCommand builtCmd = vep.buildUpsertVoucherCommand("POST", LocalDate.of(2026, 4, 15));
            VoucherDto savedMfg = new VoucherDto(
                SAMPLE_VOUCHER_ID, COMPANY_ID, null, null, null, "Stock Journal", "STOCK_JOURNAL",
                null, "POSTED", "NORMAL", "MANUFACTURING_JOURNAL", "SINGLE_STEP", false, "SJ-1", 1L,
                LocalDate.of(2026, 4, 15), LocalDate.of(2026, 4, 15), null, null, null,
                null, null, null, null, null, null, null, null, null, false, null, "INR", BigDecimal.ONE,
                BigDecimal.ZERO, BigDecimal.ZERO, "BOM Run", null, 1L, 1L, 1, 1L,
                null, null, null, null, null, null, null, null, null, null, null, null, null,
                List.of(), builtCmd.inventoryLines(), BOM_PUMP_ID, builtCmd.manufacturingAdditionalCosts()
            );
            vep.hydrateFromVoucher(savedMfg, "\"v1\"", false);
            assertEquals(VoucherEntryPanel.MODE_MANUFACTURING_JOURNAL, vep.activeMode());
            assertEquals(1, vep.mfgCoProductsTableModel().getRowCount());
            assertEquals(2, vep.mfgAdditionalCostsTableModel().getRowCount());
        }
    }

    // =========================================================================
    // GAP-W4-SWG-004: Dedicated Physical Stock (Ctrl+F7) Canvas & Count 0
    // =========================================================================

    @Test
    void gap004_physicalStockDedicatedCanvasLiveVariancePreviewAndZeroCount() throws Exception {
        try (MockWave4Server server = new MockWave4Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            VoucherEntryPanel vep = frame.voucherEntryPanel();
            JComponent shell = frame.shellContentPanel();

            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F7, InputEvent.CTRL_DOWN_MASK));
            assertEquals("Physical Stock", frame.activeVoucherType());
            assertEquals(VoucherEntryPanel.MODE_PHYSICAL_STOCK, frame.activeVoucherMode());
            awaitCondition(() -> vep.loadedStockItems().size() >= 4, 3000);

            // Add row with shortage count 85 (vs book 100), count 0 (vs book 50 — MUST be permitted!), and surplus 115 (vs book 100)
            vep.addPhysicalStockRow("Widget-FIFO", "Main Location", "B-01", new BigDecimal("85.000"));
            vep.addPhysicalStockRow("Widget-AVG", "Main Location", "", BigDecimal.ZERO);
            vep.addPhysicalStockRow("Raw Steel", "Main Location", "B-02", new BigDecimal("115.000"));

            // Trigger live POST /vouchers/physical-stock-preview via Ctrl+Alt+V
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke("ctrl alt V"));
            awaitCondition(() -> !server.findRequests("POST", "/vouchers/physical-stock-preview").isEmpty(), 3000);
            awaitCondition(
                () -> vep.physicalStockTableModel().getRowCount() == 3
                    && "-15.000".equals(String.valueOf(vep.physicalStockTableModel().getValueAt(0, 5))),
                3000
            );

            assertEquals("100.000", String.valueOf(vep.physicalStockTableModel().getValueAt(0, 3)));
            assertEquals("85.000", String.valueOf(vep.physicalStockTableModel().getValueAt(0, 4)));
            assertEquals("SHORTAGE (OUTWARD)", String.valueOf(vep.physicalStockTableModel().getValueAt(0, 6)));
            assertEquals("50.000", String.valueOf(vep.physicalStockTableModel().getValueAt(1, 3)));
            assertEquals("0.000", String.valueOf(vep.physicalStockTableModel().getValueAt(1, 4)));
            assertEquals("-50.000", String.valueOf(vep.physicalStockTableModel().getValueAt(1, 5)));
            assertEquals("100.000", String.valueOf(vep.physicalStockTableModel().getValueAt(2, 3)));
            assertEquals("115.000", String.valueOf(vep.physicalStockTableModel().getValueAt(2, 4)));
            assertEquals("15.000", String.valueOf(vep.physicalStockTableModel().getValueAt(2, 5)));
            assertEquals("SURPLUS (INWARD)", String.valueOf(vep.physicalStockTableModel().getValueAt(2, 6)));

            // Post (Ctrl+A) -> verify DEFECT-W4-002 fix: batchAllocations[0].actualQty == billedQty == line.actualQty == physicalCountedQty!
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke("ctrl A"));
            awaitCondition(() -> !server.findRequests("POST", "/vouchers").isEmpty(), 3000);
            JsonNode invLines = server.findFirst("POST", "/vouchers").jsonBody().path("inventoryLines");
            assertEquals(3, invLines.size());

            // Row 0: Shortage (book 100 -> count 85): all qty fields = 85.000, variance = -15.000
            assertEquals("OUTWARD", invLines.get(0).path("movementDirection").asString());
            assertEquals("85.000", invLines.get(0).path("actualQty").asString());
            assertEquals("85.000", invLines.get(0).path("billedQty").asString());
            assertEquals("85.000", invLines.get(0).path("physicalCountedQty").asString());
            assertEquals("85.000", invLines.get(0).path("batchAllocations").get(0).path("actualQty").asString());
            assertEquals("85.000", invLines.get(0).path("batchAllocations").get(0).path("billedQty").asString());
            assertEquals("100.000", invLines.get(0).path("bookQtyBefore").asString());
            assertEquals("-15.000", invLines.get(0).path("varianceQty").asString());

            // Row 1: Count Zero (book 50 -> count 0): all qty fields = 0.000, variance = -50.000
            assertEquals("OUTWARD", invLines.get(1).path("movementDirection").asString());
            assertEquals("0.000", invLines.get(1).path("actualQty").asString());
            assertEquals("0.000", invLines.get(1).path("billedQty").asString());
            assertEquals("0.000", invLines.get(1).path("physicalCountedQty").asString());
            assertEquals("0.000", invLines.get(1).path("batchAllocations").get(0).path("actualQty").asString());
            assertEquals("0.000", invLines.get(1).path("batchAllocations").get(0).path("billedQty").asString());
            assertEquals("50.000", invLines.get(1).path("bookQtyBefore").asString());
            assertEquals("-50.000", invLines.get(1).path("varianceQty").asString());

            // Row 2: Surplus (book 100 -> count 115): all qty fields = 115.000, variance = 15.000
            assertEquals("INWARD", invLines.get(2).path("movementDirection").asString());
            assertEquals("115.000", invLines.get(2).path("actualQty").asString());
            assertEquals("115.000", invLines.get(2).path("billedQty").asString());
            assertEquals("115.000", invLines.get(2).path("physicalCountedQty").asString());
            assertEquals("115.000", invLines.get(2).path("batchAllocations").get(0).path("actualQty").asString());
            assertEquals("115.000", invLines.get(2).path("batchAllocations").get(0).path("billedQty").asString());
            assertEquals("100.000", invLines.get(2).path("bookQtyBefore").asString());
            assertEquals("15.000", invLines.get(2).path("varianceQty").asString());
        }
    }

    // =========================================================================
    // GAP-W4-SWG-005: 4-Level Drill-Down, Comparative Columns, Hide/Restore & Shortcuts
    // =========================================================================

    @Test
    void gap005_fourLevelInventoryDrillDownComparativeColumnsRowHideRestoreAndReportShortcuts() throws Exception {
        try (MockWave4Server server = new MockWave4Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            ReportsWorkbenchPanel reports = frame.reportsWorkbenchPanel();
            JComponent shell = frame.shellContentPanel();

            reports.activateRoute("REPORT:STOCK_SUMMARY", null);
            frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() == 4, 3000);

            // 1. Space + Alt+R hides Widget-FIFO (1340.00) and recalculates GRAND TOTAL to exact 1143.04!
            reports.reportTable().setRowSelectionInterval(1, 1); // Widget-FIFO
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0));
            assertTrue(String.valueOf(frame.reportsExplorerTableModel().getValueAt(1, 0)).startsWith("[\u2713]"));
            fireKeyStroke(shell, KeyStroke.getKeyStroke("alt R"));
            assertEquals(1, reports.hiddenRowCount());
            int lastRowAfterHide = frame.reportsExplorerTableModel().getRowCount() - 1;
            assertEquals("GRAND TOTAL", String.valueOf(frame.reportsExplorerTableModel().getValueAt(lastRowAfterHide, 0)));
            assertTrue(
                String.valueOf(frame.reportsExplorerTableModel().getValueAt(lastRowAfterHide, 5)).contains("1143.04"),
                "Visible Grand Total must recalculate to exact 1143.04 after hiding 1340.00 row"
            );

            // Alt+U restores hidden row -> GRAND TOTAL returns to 2483.04!
            fireKeyStroke(shell, KeyStroke.getKeyStroke("alt U"));
            assertEquals(0, reports.hiddenRowCount());
            int lastRowAfterRestore = frame.reportsExplorerTableModel().getRowCount() - 1;
            assertTrue(String.valueOf(frame.reportsExplorerTableModel().getValueAt(lastRowAfterRestore, 5)).contains("2483.04"));

            // 2. F7 toggles Show Profit (appends COGS / Gross Profit / GP % columns!)
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F7, 0));
            awaitCondition(
                () -> frame.reportsExplorerTableModel().getColumnCount() >= 9
                    && !server.findRequests("GET", "/reports/stock-summary").isEmpty(),
                3000
            );
            assertEquals("Consumption / COGS (\u20B9)", frame.reportsExplorerTableModel().getColumnName(6));
            assertEquals("Gross Profit (\u20B9)", frame.reportsExplorerTableModel().getColumnName(7));
            assertEquals("GP %", frame.reportsExplorerTableModel().getColumnName(8));
            assertTrue(server.findFirst("GET", "/reports/stock-summary").query().contains("showProfit=true"));

            // 3. Ctrl+B opens Basis of Values modal (report.basisOfValues) with valuationMethodOverride & includeOptional
            fireKeyStroke(shell, KeyStroke.getKeyStroke("ctrl B"));
            assertEquals("report.basisOfValues", frame.commandRegistry().activeModalContextId().orElseThrow());
            ReportBasisOfValuesDialog basisDlg = frame.activeBasisOfValuesDialog();
            assertNotNull(basisDlg);
            basisDlg.valuationMethodCombo().setSelectedItem("LOWER_OF_COST_OR_NRV");
            basisDlg.includeOptionalCheckBox().setSelected(true);
            server.requests.clear();
            pressModalChar(frame, frame.commandRegistry().activeModalGeneration(), KeyEvent.VK_A, 'a');
            awaitCondition(() -> !server.findRequests("GET", "/reports/stock-summary").isEmpty(), 3000);
            String basisQuery = server.findFirst("GET", "/reports/stock-summary").query();
            assertTrue(basisQuery.contains("valuationMethodOverride=LOWER_OF_COST_OR_NRV"));
            assertTrue(basisQuery.contains("includeOptional=true"));

            // 4. Real Comparative Columns (Alt+C -> real column added to JTable, Alt+N -> +4 auto valuation cols, Alt+D -> delete!)
            int colsBeforeComp = frame.reportsExplorerTableModel().getColumnCount();
            fireKeyStroke(shell, KeyStroke.getKeyStroke("alt C"));
            assertEquals("report.addColumn", frame.commandRegistry().activeModalContextId().orElseThrow());
            ComparativeColumnDialog colDlg = frame.activeComparativeColumnDialog();
            colDlg.labelField().setText("Avg Cost Col");
            colDlg.valuationCombo().setSelectedItem("AVG_COST");
            pressModalChar(frame, frame.commandRegistry().activeModalGeneration(), KeyEvent.VK_A, 'a');
            awaitCondition(() -> frame.reportsExplorerTableModel().getColumnCount() == colsBeforeComp + 1, 3000);
            assertEquals(2, frame.comparativeColumnCount());

            fireKeyStroke(shell, KeyStroke.getKeyStroke("alt N")); // +4 auto valuation columns
            awaitCondition(() -> frame.reportsExplorerTableModel().getColumnCount() == colsBeforeComp + 5, 3000);
            assertEquals(6, frame.comparativeColumnCount());

            fireKeyStroke(shell, KeyStroke.getKeyStroke("alt D")); // Delete last comparative column
            assertEquals(colsBeforeComp + 4, frame.reportsExplorerTableModel().getColumnCount());
            assertEquals(5, frame.comparativeColumnCount());

            // 5. Real 4-Level Inventory Drill-Down: Stock Summary -> Group -> 12-Month Summary -> Vouchers -> Esc back!
            reports.activateRoute("REPORT:STOCK_SUMMARY", null);
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() == 4, 3000);

            // Level 1 -> Level 2 (Stock Group Summary)
            reports.reportTable().setRowSelectionInterval(0, 0); // [Group] Electronics
            assertTrue(reports.drillIntoSelectedRowVoucher());
            assertEquals("INV_BOOK:GROUP_SUMMARY", reports.currentRoute());
            assertEquals(1, reports.drillStackDepth());
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() >= 2, 3000);

            // Level 2 -> Level 3 (12-Month Stock Item Monthly Summary via /reports/stock-item-monthly)
            int fifoRow = findRowContaining(frame.reportsExplorerTableModel(), "Widget-FIFO");
            assertTrue(fifoRow >= 0);
            reports.reportTable().setRowSelectionInterval(fifoRow, fifoRow);
            server.requests.clear();
            assertTrue(reports.drillIntoSelectedRowVoucher());
            assertEquals("INV_BOOK:ITEM_MONTHLY", reports.currentRoute());
            assertEquals(2, reports.drillStackDepth());
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() == 12, 3000);
            assertNotNull(server.findFirst("GET", "/reports/stock-item-monthly"));

            // Level 3 -> Level 4 (Stock Item Voucher Register)
            reports.reportTable().setRowSelectionInterval(1, 1); // May 2025
            assertTrue(reports.drillIntoSelectedRowVoucher());
            assertEquals("INV_BOOK:ITEM_VOUCHERS", reports.currentRoute());
            assertEquals(3, reports.drillStackDepth());

            // Esc Layer 4 unwinds Level 4 -> Level 3 -> Level 2 -> Level 1 cleanly!
            SwingUtilities.invokeAndWait(frame::handleEscapeKey);
            assertEquals("INV_BOOK:ITEM_MONTHLY", reports.currentRoute());
            SwingUtilities.invokeAndWait(frame::handleEscapeKey);
            assertEquals("INV_BOOK:GROUP_SUMMARY", reports.currentRoute());
            server.requests.clear();
            SwingUtilities.invokeAndWait(frame::handleEscapeKey);
            assertEquals("REPORT:STOCK_SUMMARY", reports.currentRoute());
            assertEquals(0, reports.drillStackDepth());

            // 6. Alt+S jumps directly to 360° Stock Query for highlighted item and Esc restores Stock Summary!
            awaitCondition(
                () -> !server.findRequests("GET", "/reports/stock-summary").isEmpty()
                    && frame.reportsExplorerTableModel().getRowCount() >= 2
                    && reports.reportTable().getRowCount() >= 2,
                8000
            );
            SwingUtilities.invokeAndWait(() -> reports.reportTable().setRowSelectionInterval(1, 1)); // Widget-FIFO
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke("alt S"));
            awaitCondition(() -> "INV_STMT:STOCK_QUERY".equals(reports.currentRoute()), 3000);
            awaitCondition(() -> !server.findRequests("GET", "/reports/stock-query").isEmpty(), 3000);
            assertTrue(server.findFirst("GET", "/reports/stock-query").query().contains("stockItemId=" + ITEM_WIDGET_FIFO_ID));
            SwingUtilities.invokeAndWait(frame::handleEscapeKey);
            assertEquals("REPORT:STOCK_SUMMARY", reports.currentRoute());
            awaitCondition(
                () -> !server.findRequests("GET", "/reports/stock-summary").isEmpty()
                    && reports.reportTable().getRowCount() >= 2,
                8000
            );

            // 7. F5 (Item-wise flat), Alt+F1 (Detailed), and F6 (12-Month Summary shortcut) on Stock Summary
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0));
            awaitCondition(
                () -> server.findRequests("GET", "/reports/stock-summary").stream()
                    .anyMatch(r -> r.query().contains("groupBy=ITEM")),
                3000
            );
            assertTrue(reports.isInventoryItemWiseMode());

            fireKeyStroke(shell, KeyStroke.getKeyStroke("alt F1"));
            assertTrue(reports.isInventoryDetailedMode());

            reports.reportTable().setRowSelectionInterval(0, 0);
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F6, 0));
            awaitCondition(() -> "INV_BOOK:ITEM_MONTHLY".equals(reports.currentRoute()), 3000);
            awaitCondition(() -> !server.findRequests("GET", "/reports/stock-item-monthly").isEmpty(), 3000);
            frame.handleEscapeKey();
            assertEquals("REPORT:STOCK_SUMMARY", reports.currentRoute());

            // 8. Alt+S from Voucher Entry jumps to 360° Stock Query via Go To stack and Esc restores Voucher Entry!
            frame.selectVoucherType("Sales");
            awaitCondition(() -> frame.voucherEntryPanel().loadedStockItems().size() >= 4, 3000);
            frame.voucherEntryPanel().addItemInvoiceRow(
                "Widget-FIFO", new BigDecimal("2.000"), new BigDecimal("200.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, null, null, null
            );
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke("alt S"));
            awaitCondition(() -> MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER.equals(frame.activeViewName()), 3000);
            assertEquals("INV_STMT:STOCK_QUERY", reports.currentRoute());
            awaitCondition(() -> !server.findRequests("GET", "/reports/stock-query").isEmpty(), 3000);
            assertTrue(server.findFirst("GET", "/reports/stock-query").query().contains("stockItemId=" + ITEM_WIDGET_FIFO_ID));
            frame.handleEscapeKey();
            assertEquals(MoneyCraftDesktopFrame.VIEW_VOUCHER_ENTRY, frame.activeViewName());
            assertEquals(1, frame.voucherEntryPanel().itemGridTableModel().getRowCount());
        }
    }

    // =========================================================================
    // GAP-W4-SWG-006: Complete DesktopApiClient Typed Wave 4 Endpoints
    // =========================================================================

    @Test
    void gap006_desktopApiClientAllWave4TypedEndpointsAndWireParameters() throws Exception {
        try (MockWave4Server server = new MockWave4Server()) {
            DesktopApiClient api = new DesktopApiClient(
                DesktopClientConfig.loopbackTestConfig(server.origin()),
                () -> java.util.Optional.of("mc_nat_at_wave4_test")
            );
            try {
                LocalDate from = LocalDate.of(2025, 4, 1);
                LocalDate to = LocalDate.of(2025, 5, 31);

                VersionedResponse<SupplyChainDtos.PhysicalStockPreviewResponse> psPrev = api.previewPhysicalStock(
                    COMPANY_ID,
                    new SupplyChainDtos.PhysicalStockPreviewRequest(
                        to,
                        List.of(new SupplyChainDtos.PhysicalStockPreviewLineInput(
                            ITEM_WIDGET_FIFO_ID, GODOWN_MAIN_ID, "B-01", new BigDecimal("85.000")
                        ))
                    ),
                    UUID.randomUUID()
                ).join();
                assertEquals(new BigDecimal("-15.000"), psPrev.body().lines().get(0).varianceQty());

                VersionedResponse<SupplyChainDtos.OpenOrderLineDto> preclosed = api.precloseOrder(
                    COMPANY_ID,
                    ORDER_ALLOC_ID,
                    new SupplyChainDtos.PrecloseOrderRequest(new BigDecimal("5.000"), "Cancelled", to, 2L),
                    "\"v2\"",
                    UUID.randomUUID()
                ).join();
                assertEquals("PRECLOSED", preclosed.body().status());

                List<SupplyChainDtos.OpenOrderLineDto> openOrders = api.listOpenOrdersTyped(
                    COMPANY_ID, "SALES_ORDER", LEDGER_PARTY_DEBTOR_ID, "OPEN", GRP_ELECTRONICS_ID, ITEM_WIDGET_FIFO_ID, to
                ).join();
                assertEquals(1, openOrders.size());
                assertEquals("DN-TRK-001", openOrders.get(0).trackingNo());

                SupplyChainDtos.BillsPendingReportDto bills = api.getBillsPending(
                    COMPANY_ID, "SALES_BILLS_TO_MAKE", to, LEDGER_PARTY_DEBTOR_ID
                ).join();
                assertEquals(new BigDecimal("10.000"), bills.totalPendingQty());

                SupplyChainDtos.StockSummaryReportDto ss = api.getStockSummaryTyped(
                    COMPANY_ID, from, to, GRP_ELECTRONICS_ID, "FIFO", false, true, true, "GROUP"
                ).join();
                assertEquals(new BigDecimal("2483.04"), ss.totalClosingValue());

                SupplyChainDtos.StockItemMonthlyReportDto monthly = api.getStockItemMonthly(
                    COMPANY_ID, ITEM_WIDGET_FIFO_ID, from, to, GODOWN_MAIN_ID, "FIFO", false
                ).join();
                assertEquals(12, monthly.months().size());

                SupplyChainDtos.GodownSummaryReportDto gdn = api.getGodownSummaryTyped(
                    COMPANY_ID, null, from, to
                ).join();
                assertFalse(gdn.godowns().isEmpty());

                SupplyChainDtos.MovementAnalysisReportDto mov = api.getMovementAnalysisTyped(
                    COMPANY_ID, "STOCK_GROUP", null, null, null, from, to
                ).join();
                assertEquals(2, mov.groupedRows().size());

                SupplyChainDtos.BatchAgeingReportDto ba = api.getBatchAgeingTyped(
                    COMPANY_ID, ITEM_WIDGET_FIFO_ID, to, 30
                ).join();
                assertEquals(1L, ba.expiredCount());
                assertEquals(1L, ba.expiringSoonCount());

                SupplyChainDtos.InventoryRegisterReportDto reg = api.getInventoryRegisters(
                    COMPANY_ID, "PHYSICAL_STOCK", from, to
                ).join();
                assertEquals(1, reg.vouchers().size());

                SupplyChainDtos.StockCategorySummaryReportDto cat = api.getStockCategorySummary(
                    COMPANY_ID, null, from, to, null
                ).join();
                assertEquals(1, cat.categories().size());

                SupplyChainDtos.BomCostEstimationReportDto bomEst = api.getBomCostEstimation(
                    COMPANY_ID, BOM_PUMP_ID, ITEM_FINISHED_PUMP_ID, null, new BigDecimal("10.000"), to
                ).join();
                assertEquals(new BigDecimal("190.00"), bomEst.estimations().get(0).effectiveUnitCost());

                SupplyChainDtos.StockQuery360ReportDto sq = api.getStockQueryTyped(
                    COMPANY_ID, ITEM_WIDGET_FIFO_ID, from, to
                ).join();
                assertEquals(new BigDecimal("16.000"), sq.availableToPromiseQty());
                assertEquals(1, sq.sameCategoryAlternatives().size());
            } finally {
                api.close();
            }
        }
    }

    // =========================================================================
    // GAP-W4-SWG-007: Server-Admitted Registry IDs, Zero Collisions & Storage Filter
    // =========================================================================

    @Test
    void gap007_commandRegistryServerAdmittedIdsZeroCollisionsAndStorageOnlyGodownFilter() throws Exception {
        try (MockWave4Server server = new MockWave4Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            DesktopCommandRegistry registry = frame.commandRegistry();

            // 1. Every Wave 4 command registered in DesktopCommandRegistry matches UiPreferencesService ADMITTED set!
            Set<String> wave4ServerAdmittedCommands = Set.of(
                "report.addColumn", "report.alterColumn", "report.deleteColumn",
                "report.switchGroup", "report.toggleItemWise", "report.monthlySummary",
                "report.toggleProfit", "order.toggleAllOrders", "order.preclose",
                "order.precloseConfirm", "voucher.stockQuery", "inventory.stockQuery",
                "voucher.linkOpenOrder", "voucher.expandBomPreview",
                "inventory.physicalStockPreview", "report.drillDown", "report.stepUp"
            );
            for (String cmdId : wave4ServerAdmittedCommands) {
                assertTrue(registry.commands().containsKey(cmdId), "Missing Wave 4 commandId: " + cmdId);
            }
            assertEquals(KeyStroke.getKeyStroke("alt C"), registry.commands().get("report.addColumn").primaryBinding());
            assertEquals(KeyStroke.getKeyStroke("ctrl alt C"), registry.commands().get("report.addColumn").qualifiedAlternativeBinding());
            assertTrue(registry.hasBoundHandler("report.addColumn"));
            assertTrue(registry.hasBoundHandler("order.preclose"));
            assertTrue(registry.hasBoundHandler("voucher.stockQuery"));
            assertTrue(registry.hasBoundHandler("inventory.stockQuery"));
            assertTrue(registry.hasBoundHandler("voucher.linkOpenOrder"));
            assertTrue(registry.hasBoundHandler("voucher.expandBomPreview"));
            assertTrue(registry.hasBoundHandler("inventory.physicalStockPreview"));

            // 2. ZERO chord collisions in BOTH shellContent AND reportsExplorerPanel!
            assertTrue(
                registry.findChordCollisionsInScope(collectBoundCommands(frame.shellContentPanel())).isEmpty(),
                "Shell InputMap must have ZERO chord collisions"
            );
            assertTrue(
                registry.findChordCollisionsInScope(collectBoundCommands(frame.reportsWorkbenchPanel())).isEmpty(),
                "ReportsWorkbenchPanel InputMap must have ZERO chord collisions"
            );

            // 3. GodownBatchAllocationDialog filters out allowStorageOfMaterials == false parent godowns!
            MasterDtos.GodownDto nonStorageGroup = new MasterDtos.GodownDto(
                GODOWN_PARENT_GROUP_ID, COMPANY_ID, "South Hub", "SH", null, null, "Chennai",
                Boolean.FALSE, false, false, "/SH", 0, false, true, 1L, 1L, 1L
            );
            MasterDtos.GodownDto storageMain = new MasterDtos.GodownDto(
                GODOWN_MAIN_ID, COMPANY_ID, "Main Location", "MAIN", GODOWN_PARENT_GROUP_ID, "South Hub", "Chennai",
                Boolean.TRUE, false, false, "/SH/MAIN", 1, true, true, 2L, 1L, 1L
            );
            GodownBatchAllocationDialog dialog = new GodownBatchAllocationDialog(
                new BrandSwingTheme(), "Widget-FIFO", "OUTWARD", false, false, false,
                new BigDecimal("5.000"), new BigDecimal("100.00"), LocalDate.of(2026, 4, 15),
                List.of(nonStorageGroup, storageMain), List.of()
            );
            assertEquals(1, dialog.storageGodowns().size());
            assertEquals("Main Location", dialog.storageGodowns().get(0).name());
            dialog.tableModel().setValueAt("South Hub", 0, 0);
            assertNull(dialog.validateAndBuild(), "Non-storage godown must be rejected by GodownBatchAllocationDialog");
            assertTrue(dialog.errorLabel().getText().contains("does not allow storage"));

            // 4. GatewayCascadeTree exposes D -> I -> R (Sales Bills Pending) & D -> I -> E (Purchase Bills Pending)
            frame.gatewayTree().resetToRoot();
            frame.triggerGatewayMnemonic('D');
            frame.triggerGatewayMnemonic('I');
            GatewayCascadeTree.DrillOutcome salesPending = frame.triggerGatewayMnemonic('R');
            assertEquals("INV_BOOK:SALES_BILLS_PENDING", salesPending.leafTargetActionId());
            frame.gatewayTree().resetToRoot();
            frame.triggerGatewayMnemonic('D');
            frame.triggerGatewayMnemonic('I');
            GatewayCascadeTree.DrillOutcome purchasePending = frame.triggerGatewayMnemonic('E');
            assertEquals("INV_BOOK:PURCHASE_BILLS_PENDING", purchasePending.leafTargetActionId());
        }
    }

    // =========================================================================
    // DEFECT-W4-003: Stock Item Master & Inline Modal Preserve nrvUnitPrice,
    //                AVG_COST_MONTHLY & LOWER_OF_COST_OR_NRV / MARK_TO_MARKET
    // =========================================================================

    @Test
    void defect003_stockItemMasterAndSecondaryModalPreserveNrvUnitPriceAvgCostMonthlyAndMarketVal() throws Exception {
        try (MockWave4Server server = new MockWave4Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            MastersWorkbenchPanel masters = frame.mastersWorkbenchPanel();

            // 1. MastersWorkbenchPanel: hydrate AVG_COST_MONTHLY + LOWER_OF_COST_OR_NRV + nrvUnitPrice=92.50 on Alter
            SwingUtilities.invokeAndWait(() -> {
                masters.activateRoute("MASTER:STOCK_ITEM");
                frame.showView(MoneyCraftDesktopFrame.VIEW_MASTERS);
            });
            awaitCondition(() -> frame.mastersTableModel().getRowCount() >= 5, 3000);

            int avgMonthlyRow = findRowContainingInCol(frame.mastersTableModel(), 1, "Widget-AVG");
            assertTrue(avgMonthlyRow >= 0, "Expected Widget-AVG row in Stock Item master table");
            SwingUtilities.invokeAndWait(() -> masters.selectRowForAlter(avgMonthlyRow));

            assertEquals("AVG_COST_MONTHLY", masters.stockItemCostingCombo().getSelectedItem());
            assertEquals("LOWER_OF_COST_OR_NRV", masters.stockItemMarketValCombo().getSelectedItem());
            assertEquals("92.50", masters.stockItemNrvUnitPriceField().getText());

            // Edit NRV -> 88.75 & Market Val -> MARK_TO_MARKET, submit PUT /stock-items/{id}
            server.requests.clear();
            SwingUtilities.invokeAndWait(() -> {
                masters.stockItemMarketValCombo().setSelectedItem("MARK_TO_MARKET");
                masters.stockItemNrvUnitPriceField().setText("88.75");
                masters.submitActiveMasterCreateOrAlter();
            });
            awaitCondition(() -> !server.findRequests("PUT", "/stock-items/" + ITEM_WIDGET_AVG_ID).isEmpty(), 3000);
            JsonNode putBody = server.findFirst("PUT", "/stock-items/" + ITEM_WIDGET_AVG_ID).jsonBody();
            assertEquals("AVG_COST_MONTHLY", putBody.path("costingMethod").asString());
            assertEquals("MARK_TO_MARKET", putBody.path("marketValuationMethod").asString());
            assertEquals("88.75", putBody.path("nrvUnitPrice").asString());

            // 2. SecondaryMasterModalPanel (Ctrl+Enter inline Stock Item alter): must NEVER wipe nrvUnitPrice
            //    or reset AVG_COST_MONTHLY / LOWER_OF_COST_OR_NRV when altering another field!
            server.requests.clear();
            SwingUtilities.invokeAndWait(() -> frame.openInlineMasterModal(
                SecondaryMasterModalPanel.MasterKind.STOCK_ITEM,
                true,
                ITEM_WIDGET_AVG_ID,
                "Widget-AVG",
                saved -> { }
            ));
            SecondaryMasterModalPanel modal = frame.activeSecondaryMasterPanel();
            assertNotNull(modal);
            awaitCondition(() -> "AVG_COST_MONTHLY".equals(modal.modeOrTypeCombo().getSelectedItem()), 3000);

            SwingUtilities.invokeAndWait(() -> {
                modal.nameField().setText("Widget-AVG Renamed");
                modal.submitAsync(
                    frame.sessionCoordinator().orElseThrow(),
                    frame.epochGuard(),
                    saved -> { },
                    () -> { }
                );
            });
            awaitCondition(() -> !server.findRequests("PUT", "/stock-items/" + ITEM_WIDGET_AVG_ID).isEmpty(), 3000);
            JsonNode inlinePut = server.findFirst("PUT", "/stock-items/" + ITEM_WIDGET_AVG_ID).jsonBody();
            assertEquals("Widget-AVG Renamed", inlinePut.path("name").asString());
            assertEquals("AVG_COST_MONTHLY", inlinePut.path("costingMethod").asString());
            assertEquals("LOWER_OF_COST_OR_NRV", inlinePut.path("marketValuationMethod").asString());
            assertEquals("92.50", inlinePut.path("nrvUnitPrice").asString());
        }
    }

    // =========================================================================
    // Helpers & Realistic Wave 4 Loopback Mock Server
    // =========================================================================

    private MoneyCraftDesktopFrame createConnectedFrame(MockWave4Server server) {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        BrandSwingTheme theme = new BrandSwingTheme();
        DesktopCommandRegistry registry = new DesktopCommandRegistry();
        DesktopPreferencesManager prefs = new DesktopPreferencesManager(
            server.origin(), tempDir.resolve("prefs-" + UUID.randomUUID()),
            "mc-swing-default-en-gb", registry, () -> false
        );
        MoneyCraftDesktopFrame frame = new MoneyCraftDesktopFrame(
            theme, registry,
            new PrintAttemptLedger(tempDir.resolve("ledger-" + UUID.randomUUID() + ".enc"), key),
            new ScaleAndBarcodeCaptureManager(registry),
            prefs, new ContextualHelpCatalog(), new ContextEpochGuard(), null
        );
        AdmittedNativeIssuerProfile issuerProfile = HostNativeIssuerFactory.forHostOrigin(server.origin(), true);
        InMemoryAccessTokenHolder tokenHolder = new InMemoryAccessTokenHolder();
        tokenHolder.storeInMemory(
            server.origin(), server.origin().toString(), issuerProfile.clientId(),
            "operator-wave4", "mc_nat_at_wave4", "id_token_wave4", Instant.now().plusSeconds(3600)
        );
        PlatformSecretStoreCredentialVault vault = new PlatformSecretStoreCredentialVault(
            server.origin(), issuerProfile.clientId(), "wave4-test", tokenHolder,
            new PlatformSecretStoreCredentialVault.UnavailableOsSecretBackend(
                PlatformSecretStoreCredentialVault.PlatformKind.MACOS_KEYCHAIN
            ),
            true
        );
        DesktopApiClient apiClient = new DesktopApiClient(
            DesktopClientConfig.loopbackTestConfig(server.origin()),
            () -> tokenHolder.accessTokenForOrigin(server.origin())
        );
        DesktopSessionCoordinator coordinator = new DesktopSessionCoordinator(
            apiClient, new NativePkceAuthClient(vault, uri -> { }),
            issuerProfile, frame.epochGuard(), frame.preferencesManager(), frame.commandRegistry()
        );
        frame.attachSessionCoordinator(coordinator);
        coordinator.selectCompany(new CompanyDto(
            COMPANY_ID, "W4-01", "Wave 4 Supply Chain Co", "Wave 4 Supply Chain Co", "IN", "33",
            "INR", "\u20B9", 2, LocalDate.of(2025, 4, 1), LocalDate.of(2025, 4, 1), 1L
        ), "\"v1\"");
        coordinator.setActivePeriod(LocalDate.of(2025, 4, 1), LocalDate.of(2025, 5, 31));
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

    private static int findRowContaining(javax.swing.table.DefaultTableModel model, String needle) {
        return findRowContainingInCol(model, 0, needle);
    }

    private static int findRowContainingInCol(javax.swing.table.DefaultTableModel model, int col, String needle) {
        for (int r = 0; r < model.getRowCount(); r++) {
            String v = String.valueOf(model.getValueAt(r, col));
            if (v.contains(needle)) {
                return r;
            }
        }
        return -1;
    }

    private static void fireKeyStroke(JComponent container, KeyStroke ks) throws Exception {
        Runnable run = () -> {
            InputMap im = container.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
            Object cmd = im.get(ks);
            assertNotNull(cmd, "Expected command bound to " + ks);
            Action action = container.getActionMap().get(cmd);
            assertNotNull(action, "Expected Action for command " + cmd);
            action.actionPerformed(new ActionEvent(container, ActionEvent.ACTION_PERFORMED, String.valueOf(cmd)));
        };
        if (SwingUtilities.isEventDispatchThread()) {
            run.run();
        } else {
            SwingUtilities.invokeAndWait(run);
        }
    }

    private static void pressModalChar(MoneyCraftDesktopFrame frame, long gen, int keyCode, char ch) {
        KeyEvent pressed = new KeyEvent(frame.rootPane(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, keyCode, ch);
        KeyEvent released = new KeyEvent(frame.rootPane(), KeyEvent.KEY_RELEASED, System.currentTimeMillis() + 1, 0, keyCode, ch);
        frame.dispatchKeyToActiveModal(pressed, frame.rootPane(), false, gen);
        frame.dispatchKeyToActiveModal(released, frame.rootPane(), false, gen);
    }

    private static void awaitCondition(BooleanSupplier condition, long timeoutMs) throws Exception {
        long effectiveTimeoutMs = Math.max(timeoutMs, 8000L);
        long deadline = System.currentTimeMillis() + effectiveTimeoutMs;
        while (System.currentTimeMillis() < deadline) {
            boolean[] satisfied = new boolean[1];
            SwingUtilities.invokeAndWait(() -> satisfied[0] = condition.getAsBoolean());
            if (satisfied[0]) {
                return;
            }
            Thread.sleep(25);
        }
        boolean[] finalCheck = new boolean[1];
        SwingUtilities.invokeAndWait(() -> finalCheck[0] = condition.getAsBoolean());
        assertTrue(finalCheck[0], "Condition not satisfied within " + effectiveTimeoutMs + "ms");
    }

    private record RecordedRequest(
        String method,
        String path,
        String query,
        String ifMatch,
        String idempotencyKey,
        String rawBody,
        JsonNode jsonBody
    ) {
    }

    private static final class MockWave4Server implements AutoCloseable {
        private final HttpServer server;
        private final ObjectMapper mapper = new DesktopJcsCanonicalizer().wireMapper();
        private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();

        private MockWave4Server() throws IOException {
            this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            this.server.createContext("/api/v1", this::handle);
            this.server.start();
        }

        private URI origin() {
            return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        }

        private List<RecordedRequest> findRequests(String method, String pathSuffix) {
            return requests.stream()
                .filter(r -> r.method().equalsIgnoreCase(method) && r.path().endsWith(pathSuffix))
                .toList();
        }

        private RecordedRequest findFirst(String method, String pathSuffix) {
            List<RecordedRequest> found = findRequests(method, pathSuffix);
            return found.isEmpty() ? null : found.get(0);
        }

        private void handle(HttpExchange ex) throws IOException {
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getPath();
            String query = ex.getRequestURI().getRawQuery() == null ? "" : ex.getRequestURI().getRawQuery();
            String rawBody = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            JsonNode jsonBody = mapper.createObjectNode();
            if (!rawBody.isBlank()) {
                try {
                    jsonBody = mapper.readTree(rawBody);
                } catch (Exception ignored) {
                    // Keep empty node
                }
            }
            requests.add(new RecordedRequest(
                method, path, query,
                ex.getRequestHeaders().getFirst("If-Match"),
                ex.getRequestHeaders().getFirst("Idempotency-Key"),
                rawBody, jsonBody
            ));

            int status = 200;
            String resp = "{}";
            if (path.endsWith("/ledgers")) {
                resp = """
                    {"items":[
                      {"id":"%s","name":"Acme Customer","groupName":"Sundry Debtors","openingBalance":"0.00","openingSide":"DR","stateCode":"33","versionNo":1},
                      {"id":"%s","name":"Sales Account","groupName":"Sales Accounts","openingBalance":"0.00","openingSide":"CR","versionNo":1},
                      {"id":"%s","name":"Factory Power","groupName":"Direct Expenses","openingBalance":"0.00","openingSide":"DR","versionNo":1},
                      {"id":"%s","name":"Factory Wages","groupName":"Direct Expenses","openingBalance":"0.00","openingSide":"DR","versionNo":1}
                    ],"nextCursor":null,"hasMore":false}
                    """.formatted(LEDGER_PARTY_DEBTOR_ID, LEDGER_SALES_ID, LEDGER_POWER_ID, LEDGER_WAGES_ID);
            } else if (path.endsWith("/stock-items")) {
                resp = """
                    [
                      {"id":"%s","name":"Widget-FIFO","stockGroupId":"%s","stockGroupName":"Electronics","baseUomId":"%s","baseUomSymbol":"NOS","costingMethod":"FIFO","marketValuationMethod":"LAST_SALE_PRICE","hsnSacCode":"8471","gstRatePct":"18.00","standardSellingPrice":"200.00","active":true,"versionNo":1},
                      {"id":"%s","name":"Widget-AVG","stockGroupId":"%s","stockGroupName":"Electronics","baseUomId":"%s","baseUomSymbol":"NOS","costingMethod":"AVG_COST_MONTHLY","marketValuationMethod":"LOWER_OF_COST_OR_NRV","nrvUnitPrice":"92.50","hsnSacCode":"8471","gstRatePct":"18.00","standardSellingPrice":"200.00","active":true,"versionNo":1},
                      {"id":"%s","name":"Raw Steel","stockGroupId":"%s","stockGroupName":"Electronics","baseUomId":"%s","baseUomSymbol":"KG","costingMethod":"FIFO","standardCost":"80.00","active":true,"versionNo":1},
                      {"id":"%s","name":"Finished Pump","stockGroupId":"%s","stockGroupName":"Electronics","baseUomId":"%s","baseUomSymbol":"NOS","costingMethod":"AVG_COST","standardSellingPrice":"250.00","active":true,"versionNo":1},
                      {"id":"%s","name":"Steel Scrap","stockGroupId":"%s","stockGroupName":"Electronics","baseUomId":"%s","baseUomSymbol":"KG","costingMethod":"AVG_COST","active":true,"versionNo":1}
                    ]
                    """.formatted(
                    ITEM_WIDGET_FIFO_ID, GRP_ELECTRONICS_ID, UOM_NOS_ID,
                    ITEM_WIDGET_AVG_ID, GRP_ELECTRONICS_ID, UOM_NOS_ID,
                    ITEM_RAW_STEEL_ID, GRP_ELECTRONICS_ID, UOM_NOS_ID,
                    ITEM_FINISHED_PUMP_ID, GRP_ELECTRONICS_ID, UOM_NOS_ID,
                    ITEM_STEEL_SCRAP_ID, GRP_ELECTRONICS_ID, UOM_NOS_ID
                );
            } else if (path.contains("/stock-items/")) {
                if ("PUT".equalsIgnoreCase(method)) {
                    resp = """
                        {"id":"%s","name":"%s","stockGroupId":"%s","stockGroupName":"Electronics","baseUomId":"%s","baseUomSymbol":"NOS",
                         "costingMethod":"%s","marketValuationMethod":"%s","nrvUnitPrice":"%s","hsnSacCode":"8471","gstRatePct":"18.00",
                         "standardSellingPrice":"200.00","active":true,"versionNo":2}
                        """.formatted(
                        ITEM_WIDGET_AVG_ID,
                        jsonBody.path("name").asString("Widget-AVG"),
                        GRP_ELECTRONICS_ID,
                        UOM_NOS_ID,
                        jsonBody.path("costingMethod").asString("AVG_COST_MONTHLY"),
                        jsonBody.path("marketValuationMethod").asString("LOWER_OF_COST_OR_NRV"),
                        jsonBody.path("nrvUnitPrice").asString("92.50")
                    );
                } else {
                    resp = """
                        {"id":"%s","name":"Widget-AVG","stockGroupId":"%s","stockGroupName":"Electronics","baseUomId":"%s","baseUomSymbol":"NOS",
                         "costingMethod":"AVG_COST_MONTHLY","marketValuationMethod":"LOWER_OF_COST_OR_NRV","nrvUnitPrice":"92.50",
                         "hsnSacCode":"8471","gstRatePct":"18.00","standardSellingPrice":"200.00","active":true,"versionNo":1}
                        """.formatted(ITEM_WIDGET_AVG_ID, GRP_ELECTRONICS_ID, UOM_NOS_ID);
                }
            } else if (path.endsWith("/uoms")) {
                resp = """
                    [{"id":"%s","uomType":"SIMPLE","symbol":"NOS","formalName":"Numbers","decimalPlaces":0,"active":true,"versionNo":1}]
                    """.formatted(UOM_NOS_ID);
            } else if (path.endsWith("/stock-categories")) {
                resp = "[]";
            } else if (path.endsWith("/stock-groups")) {
                resp = """
                    [{"id":"%s","name":"Electronics","shouldQuantitiesOfItemsBeAdded":true,"active":true,"versionNo":1}]
                    """.formatted(GRP_ELECTRONICS_ID);
            } else if (path.endsWith("/godowns")) {
                resp = """
                    [
                      {"id":"%s","name":"South Hub","allowStorageOfMaterials":false,"isSystemGodown":false,"active":true,"versionNo":1},
                      {"id":"%s","name":"Main Location","allowStorageOfMaterials":true,"isSystemGodown":true,"active":true,"versionNo":1},
                      {"id":"%s","name":"Chennai Depot","allowStorageOfMaterials":true,"isSystemGodown":false,"active":true,"versionNo":1}
                    ]
                    """.formatted(GODOWN_PARENT_GROUP_ID, GODOWN_MAIN_ID, GODOWN_CHENNAI_ID);
            } else if (path.endsWith("/boms")) {
                resp = """
                    [{"id":"%s","stockItemId":"%s","stockItemName":"Finished Pump","bomName":"Pump Std BOM",
                      "unitOfManufacture":"10.000","components":[],"additionalCostRules":[],"active":true,"versionNo":1}]
                    """.formatted(BOM_PUMP_ID, ITEM_FINISHED_PUMP_ID);
            } else if (path.endsWith("/voucher-types") || path.endsWith("/cost-categories")
                || path.endsWith("/cost-centres") || path.endsWith("/gst/registrations") || path.endsWith("/price-lists")) {
                resp = "[]";
            } else if (path.endsWith("/vouchers/next-number")) {
                resp = "{\"previewNumber\":\"VCH-001\",\"numberingMethod\":\"MANUAL\",\"manualRequired\":true}";
            } else if (path.endsWith("/vouchers/physical-stock-preview")) {
                resp = """
                    {"asOfDate":"2025-05-31","lines":[
                      {"stockItemId":"%s","stockItemName":"Widget-FIFO","uomSymbol":"NOS","godownId":"%s","godownName":"Main Location","batchName":"B-01",
                       "bookQtyBefore":"100.000","physicalCountedQty":"85.000","varianceQty":"-15.000","adjustmentDirection":"OUTWARD","valuationRate":"100.00","varianceValue":"-1500.00"},
                      {"stockItemId":"%s","stockItemName":"Widget-AVG","uomSymbol":"NOS","godownId":"%s","godownName":"Main Location","batchName":"",
                       "bookQtyBefore":"50.000","physicalCountedQty":"0.000","varianceQty":"-50.000","adjustmentDirection":"OUTWARD","valuationRate":"100.00","varianceValue":"-5000.00"},
                      {"stockItemId":"%s","stockItemName":"Raw Steel","uomSymbol":"KG","godownId":"%s","godownName":"Main Location","batchName":"B-02",
                       "bookQtyBefore":"100.000","physicalCountedQty":"115.000","varianceQty":"15.000","adjustmentDirection":"INWARD","valuationRate":"80.00","varianceValue":"1200.00"}
                    ],"totalVarianceQty":"-50.000","totalVarianceValue":"-5300.00"}
                    """.formatted(
                    ITEM_WIDGET_FIFO_ID, GODOWN_MAIN_ID,
                    ITEM_WIDGET_AVG_ID, GODOWN_MAIN_ID,
                    ITEM_RAW_STEEL_ID, GODOWN_MAIN_ID
                );
            } else if (path.endsWith("/vouchers/manufacturing-preview")) {
                resp = """
                    {"bomId":"%s","bomName":"Pump Std BOM","finishedStockItemId":"%s","finishedStockItemName":"Finished Pump","finishedUomSymbol":"NOS",
                     "manufacturedQty":"10.000","finishedQty":"10.000",
                     "components":[{"lineNo":1,"stockItemId":"%s","stockItemName":"Raw Steel","componentType":"RAW_MATERIAL","movementDirection":"OUTWARD","godownId":"%s","uomSymbol":"KG","requiredQty":"20.000","unitRate":"80.00","amount":"1600.00"}],
                     "coProductsAndScrap":[{"lineNo":2,"stockItemId":"%s","stockItemName":"Steel Scrap","componentType":"SCRAP","movementDirection":"INWARD","godownId":"%s","uomSymbol":"KG","requiredQty":"2.000","unitRate":"50.00","amount":"100.00","costAllocationPct":"5.00"}],
                     "additionalCostLines":[
                       {"ledgerId":"%s","ledgerName":"Factory Power","description":"Electricity 10%%","calculationBasis":"PERCENTAGE","rateOrAmount":"10.00","computedAmount":"160.00"},
                       {"ledgerId":"%s","ledgerName":"Factory Wages","description":"Fixed Wages","calculationBasis":"FIXED_AMOUNT","rateOrAmount":"240.00","computedAmount":"240.00"}
                     ],
                     "componentTotalCost":"1600.00","additionalCostTotal":"400.00","scrapDeductionTotal":"100.00",
                     "totalManufacturingCost":"2000.00","finishedTotalCost":"1900.00","effectiveUnitRate":"190.00","finishedUnitCost":"190.00"}
                    """.formatted(
                    BOM_PUMP_ID, ITEM_FINISHED_PUMP_ID, ITEM_RAW_STEEL_ID, GODOWN_MAIN_ID,
                    ITEM_STEEL_SCRAP_ID, GODOWN_MAIN_ID, LEDGER_POWER_ID, LEDGER_WAGES_ID
                );
            } else if (path.endsWith("/orders/open")) {
                resp = """
                    [{"orderVoucherId":"%s","orderAllocationId":"%s","orderNo":"SO/26-27/001","orderDate":"2026-04-10","dueDate":"2026-05-15",
                      "orderType":"SALES_ORDER","partyLedgerId":"%s","partyLedgerName":"Acme Customer","stockItemId":"%s","stockItemName":"Widget-FIFO",
                      "uomId":"%s","uomSymbol":"NOS","orderedQty":"20.000","deliveredReceivedQty":"5.000","billedQty":"0.000","rejectedQty":"0.000",
                      "pendingQty":"15.000","trackingNo":"DN-TRK-001","status":"PARTIAL","rate":"200.00","discountPct":"0.00","preclosedQty":"0.000",
                      "pendingDeliverQty":"15.000","pendingBillQty":"20.000","overdueDays":12,"pendingValue":"3000.00","versionNo":2}]
                    """.formatted(ORDER_VOUCHER_ID, ORDER_ALLOC_ID, LEDGER_PARTY_DEBTOR_ID, ITEM_WIDGET_FIFO_ID, UOM_NOS_ID);
            } else if (path.endsWith("/preclose")) {
                resp = """
                    {"orderVoucherId":"%s","orderAllocationId":"%s","orderNo":"SO/26-27/001","orderType":"SALES_ORDER",
                     "partyLedgerId":"%s","partyLedgerName":"Acme Customer","stockItemId":"%s","stockItemName":"Widget-FIFO",
                     "orderedQty":"20.000","deliveredReceivedQty":"5.000","billedQty":"0.000","rejectedQty":"0.000",
                     "pendingQty":"10.000","preclosedQty":"5.000","precloseReason":"Customer cancelled balance","status":"PRECLOSED","versionNo":3}
                    """.formatted(ORDER_VOUCHER_ID, ORDER_ALLOC_ID, LEDGER_PARTY_DEBTOR_ID, ITEM_WIDGET_FIFO_ID);
            } else if (path.endsWith("/reports/stock-summary")) {
                boolean showProfit = query.contains("showProfit=true");
                resp = """
                    {"fromDate":"2025-04-01","toDate":"2025-05-31","valuationMethodOverride":null,
                     "groups":[{"stockGroupId":"%s","stockGroupName":"Electronics","closingQty":"22.000","openingValue":"0.00",
                       "inwardValue":"4780.00","outwardValue":"4800.00","closingValue":"2483.04","consumptionValue":"2296.96","grossProfit":"2503.04","grossProfitPct":"52.15"}],
                     "items":[
                       {"stockItemId":"%s","stockItemName":"Widget-FIFO","stockGroupId":"%s","stockGroupName":"Electronics","uomSymbol":"NOS","costingMethod":"FIFO",
                        "openingQty":"0.000","openingRate":"0.00","openingValue":"0.00","inwardQty":"23.000","inwardValue":"2390.00","outwardQty":"12.000","outwardValue":"2400.00",
                        "closingQty":"11.000","closingRate":"121.82","closingValue":"1340.00","consumptionValue":"1050.00","grossProfit":"1350.00","grossProfitPct":"56.25",
                        "marketValuationMethod":"LAST_SALE_PRICE","marketRate":"200.00","marketValue":"2200.00","negativeStock":false},
                       {"stockItemId":"%s","stockItemName":"Widget-AVG","stockGroupId":"%s","stockGroupName":"Electronics","uomSymbol":"NOS","costingMethod":"AVG_COST",
                        "openingQty":"0.000","openingRate":"0.00","openingValue":"0.00","inwardQty":"23.000","inwardValue":"2390.00","outwardQty":"12.000","outwardValue":"2400.00",
                        "closingQty":"11.000","closingRate":"103.91","closingValue":"1143.04","consumptionValue":"1246.96","grossProfit":"1153.04","grossProfitPct":"48.04",
                        "marketValuationMethod":"AVG_PRICE","marketRate":"200.00","marketValue":"2200.00","negativeStock":false}
                     ],
                     "totalOpeningValue":"0.00","totalInwardValue":"4780.00","totalOutwardValue":"4800.00",
                     "totalClosingQty":"22.000","totalClosingValue":"2483.04","totalConsumptionValue":"2296.96",
                     "totalGrossProfit":"2503.04","totalGrossProfitPct":"52.15","includeOptional":false,"includeZero":true,"showProfit":%s,"groupBy":"GROUP"}
                    """.formatted(
                    GRP_ELECTRONICS_ID, ITEM_WIDGET_FIFO_ID, GRP_ELECTRONICS_ID,
                    ITEM_WIDGET_AVG_ID, GRP_ELECTRONICS_ID, showProfit
                );
            } else if (path.endsWith("/reports/stock-item-monthly")) {
                StringBuilder months = new StringBuilder();
                String[] labels = {"Apr 2025", "May 2025", "Jun 2025", "Jul 2025", "Aug 2025", "Sep 2025",
                    "Oct 2025", "Nov 2025", "Dec 2025", "Jan 2026", "Feb 2026", "Mar 2026"};
                for (int i = 0; i < 12; i++) {
                    int year = i < 9 ? 2025 : 2026;
                    int month = i < 9 ? (i + 4) : (i - 8);
                    LocalDate pFrom = LocalDate.of(year, month, 1);
                    LocalDate pTo = pFrom.withDayOfMonth(pFrom.lengthOfMonth());
                    if (i > 0) {
                        months.append(",");
                    }
                    months.append("""
                        {"yearMonth":"%04d-%02d","monthLabel":"%s","periodFrom":"%s","periodTo":"%s","voucherCount":%d,
                         "openingQty":"0.000","openingRate":"0.00","openingValue":"0.00",
                         "inwardQty":"%s","inwardValue":"%s","outwardQty":"%s","outwardValue":"%s",
                         "closingQty":"11.000","closingRate":"121.82","closingValue":"1340.00"}
                        """.formatted(
                        year, month, labels[i], pFrom, pTo, i == 1 ? 3 : 0,
                        i == 1 ? "23.000" : "0.000", i == 1 ? "2390.00" : "0.00",
                        i == 1 ? "12.000" : "0.000", i == 1 ? "2400.00" : "0.00"
                    ));
                }
                resp = """
                    {"stockItemId":"%s","stockItemName":"Widget-FIFO","uomSymbol":"NOS","costingMethod":"FIFO",
                     "fromDate":"2025-04-01","toDate":"2026-03-31","openingQty":"0.000","openingRate":"0.00","openingValue":"0.00",
                     "totalInwardQty":"23.000","totalInwardValue":"2390.00","totalOutwardQty":"12.000","totalOutwardValue":"2400.00",
                     "closingQty":"11.000","closingRate":"121.82","closingValue":"1340.00","months":[%s]}
                    """.formatted(ITEM_WIDGET_FIFO_ID, months);
            } else if (path.endsWith("/reports/movement-analysis")) {
                if (query.contains("stockItemId=")) {
                    resp = """
                        {"stockItemId":"%s","stockItemName":"Widget-FIFO","uomSymbol":"NOS","fromDate":"2025-05-01","toDate":"2025-05-31",
                         "inwardQty":"23.000","inwardValue":"2390.00","outwardQty":"12.000","outwardValue":"2400.00","groupBy":"ITEM",
                         "movements":[{"voucherId":"%s","voucherDate":"2025-05-31","voucherTypeName":"Sales","voucherNumber":"SLS-1",
                           "particulars":"Acme Customer","movementDirection":"OUTWARD","quantity":"12.000","rate":"200.00","value":"2400.00",
                           "stockItemId":"%s","stockItemName":"Widget-FIFO"}],
                         "groupedRows":[]}
                        """.formatted(ITEM_WIDGET_FIFO_ID, SAMPLE_VOUCHER_ID, ITEM_WIDGET_FIFO_ID);
                } else {
                    resp = """
                        {"fromDate":"2025-04-01","toDate":"2025-05-31","inwardQty":"46.000","inwardValue":"4780.00",
                         "outwardQty":"24.000","outwardValue":"4800.00","groupBy":"ITEM","movements":[],
                         "groupedRows":[
                           {"groupKeyId":"%s","groupKeyName":"Widget-FIFO","groupKind":"ITEM","uomSymbol":"NOS","inwardQty":"23.000","inwardEffectiveRate":"103.91","inwardValue":"2390.00","outwardQty":"12.000","outwardEffectiveRate":"200.00","outwardValue":"2400.00","voucherCount":3},
                           {"groupKeyId":"%s","groupKeyName":"Widget-AVG","groupKind":"ITEM","uomSymbol":"NOS","inwardQty":"23.000","inwardEffectiveRate":"103.91","inwardValue":"2390.00","outwardQty":"12.000","outwardEffectiveRate":"200.00","outwardValue":"2400.00","voucherCount":3}
                         ]}
                        """.formatted(ITEM_WIDGET_FIFO_ID, ITEM_WIDGET_AVG_ID);
                }
            } else if (path.endsWith("/reports/batch-ageing")) {
                resp = """
                    {"asOfDate":"2025-05-31","expiryThresholdDays":30,"expiredCount":1,"expiringSoonCount":1,"freshCount":1,"noExpiryCount":0,
                     "batches":[
                       {"batchId":"%s","stockItemId":"%s","stockItemName":"Widget-FIFO","godownId":"%s","godownName":"Main Location","batchName":"B-EXP","mfgDate":"2024-01-01","expiryDate":"2025-05-01","daysToExpiry":-30,"isExpired":true,"closingQty":"2.000","closingValue":"240.00","expiryStatus":"EXPIRED"},
                       {"batchId":"%s","stockItemId":"%s","stockItemName":"Widget-FIFO","godownId":"%s","godownName":"Main Location","batchName":"B-SOON","mfgDate":"2025-01-01","expiryDate":"2025-06-15","daysToExpiry":15,"isExpired":false,"closingQty":"4.000","closingValue":"480.00","expiryStatus":"EXPIRING_SOON"},
                       {"batchId":"%s","stockItemId":"%s","stockItemName":"Widget-FIFO","godownId":"%s","godownName":"Main Location","batchName":"B-FRESH","mfgDate":"2025-04-01","expiryDate":"2026-04-01","daysToExpiry":305,"isExpired":false,"closingQty":"5.000","closingValue":"620.00","expiryStatus":"FRESH"}
                     ]}
                    """.formatted(
                    UUID.randomUUID(), ITEM_WIDGET_FIFO_ID, GODOWN_MAIN_ID,
                    UUID.randomUUID(), ITEM_WIDGET_FIFO_ID, GODOWN_MAIN_ID,
                    UUID.randomUUID(), ITEM_WIDGET_FIFO_ID, GODOWN_MAIN_ID
                );
            } else if (path.endsWith("/reports/bills-pending")) {
                resp = """
                    {"type":"SALES_BILLS_TO_MAKE","side":"SALES","asOfDate":"2025-05-31",
                     "rows":[{"voucherId":"%s","allocationId":"%s","voucherDate":"2025-05-20","voucherNumber":"DN-1","trackingNo":"DN-TRK-001","orderRefNo":"SO/26-27/001",
                       "partyLedgerId":"%s","partyName":"Acme Customer","stockItemId":"%s","stockItemName":"Widget-FIFO","uomSymbol":"NOS",
                       "deliveredQty":"10.000","billedQty":"0.000","rejectedQty":"0.000","pendingQty":"10.000","rate":"200.00","pendingValue":"2000.00","category":"GOODS_DELIVERED_BILLS_PENDING"}],
                     "goodsPendingRows":[],"totalPendingQty":"10.000","totalPendingValue":"2000.00"}
                    """.formatted(SAMPLE_VOUCHER_ID, UUID.randomUUID(), LEDGER_PARTY_DEBTOR_ID, ITEM_WIDGET_FIFO_ID);
            } else if (path.endsWith("/reports/inventory-registers")) {
                resp = """
                    {"registerType":"PHYSICAL_STOCK","title":"Physical Stock Register","fromDate":"2025-04-01","toDate":"2025-05-31","voucherCount":1,
                     "totalInwardQty":"0.000","totalInwardValue":"0.00","totalOutwardQty":"15.000","totalOutwardValue":"1500.00",
                     "totalVarianceQty":"-15.000","totalVarianceValue":"-1500.00","monthlySummary":[],
                     "vouchers":[{"voucherId":"%s","voucherDate":"2025-05-31","voucherTypeName":"Physical Stock","voucherCategory":"PHYSICAL_STOCK",
                       "voucherNumber":"PS-1","stockItemName":"Widget-FIFO","godownName":"Main Location","batchName":"B-01",
                       "bookQtyBefore":"100.000","physicalCountedQty":"85.000","varianceQty":"-15.000","varianceValue":"-1500.00","status":"POSTED"}]}
                    """.formatted(SAMPLE_VOUCHER_ID);
            } else if (path.endsWith("/reports/godown-summary")) {
                resp = """
                    {"fromDate":"2025-04-01","asOfDate":"2025-05-31","totalOpeningValue":"0.00","totalInwardValue":"4780.00","totalOutwardValue":"4800.00","totalClosingValue":"2483.04",
                     "godowns":[{"godownId":"%s","godownName":"South Hub","depthLevel":0,"allowStorageOfMaterials":false,
                       "openingQty":"0.000","openingValue":"0.00","inwardQty":"46.000","inwardValue":"4780.00","outwardQty":"24.000","outwardValue":"4800.00","closingQty":"22.000","closingValue":"2483.04",
                       "children":[{"godownId":"%s","godownName":"Main Location","parentGodownId":"%s","depthLevel":1,"allowStorageOfMaterials":true,
                         "openingQty":"0.000","openingValue":"0.00","inwardQty":"46.000","inwardValue":"4780.00","outwardQty":"24.000","outwardValue":"4800.00","closingQty":"22.000","closingValue":"2483.04","children":[]}]}],
                     "rows":[{"godownId":"%s","godownName":"Main Location","stockItemId":"%s","stockItemName":"Widget-FIFO","uomSymbol":"NOS","closingQty":"11.000","closingRate":"121.82","closingValue":"1340.00"}]}
                    """.formatted(GODOWN_PARENT_GROUP_ID, GODOWN_MAIN_ID, GODOWN_PARENT_GROUP_ID, GODOWN_MAIN_ID, ITEM_WIDGET_FIFO_ID);
            } else if (path.endsWith("/reports/stock-category-summary")) {
                UUID catId = UUID.randomUUID();
                resp = """
                    {"fromDate":"2025-04-01","toDate":"2025-05-31","categories":[
                      {"stockCategoryId":"%s","stockCategoryName":"Industrial","depthLevel":0,"itemCount":2,"openingQty":"0.000","openingValue":"0.00",
                       "inwardQty":"46.000","inwardValue":"4780.00","outwardQty":"24.000","outwardValue":"4800.00","closingQty":"22.000","closingValue":"2483.04"}
                    ],"items":[],"totalOpeningValue":"0.00","totalInwardValue":"4780.00","totalOutwardValue":"4800.00","totalClosingQty":"22.000","totalClosingValue":"2483.04"}
                    """.formatted(catId);
            } else if (path.endsWith("/reports/bom-cost-estimation")) {
                resp = """
                    {"asOfDate":"2025-05-31","estimations":[
                      {"bomId":"%s","bomName":"Pump Std BOM","stockItemId":"%s","stockItemName":"Finished Pump","stockGroupId":"%s","stockGroupName":"Electronics","uomSymbol":"NOS",
                       "unitOfManufacture":"10.000","estimatedQty":"10.000","componentTotalCost":"1600.00","additionalCostTotal":"400.00","scrapDeductionTotal":"100.00",
                       "effectiveTotalCost":"1900.00","effectiveUnitCost":"190.00","standardSellingPrice":"250.00","estimatedMarginAmount":"600.00","estimatedMarginPct":"24.00",
                       "components":[],"coProductsAndScrap":[],"additionalCostLines":[]}
                    ]}
                    """.formatted(BOM_PUMP_ID, ITEM_FINISHED_PUMP_ID, GRP_ELECTRONICS_ID);
            } else if (path.endsWith("/reports/stock-query")) {
                UUID queriedId = query.contains(ITEM_WIDGET_AVG_ID.toString()) ? ITEM_WIDGET_AVG_ID : ITEM_WIDGET_FIFO_ID;
                String queriedName = queriedId.equals(ITEM_WIDGET_AVG_ID) ? "Widget-AVG" : "Widget-FIFO";
                resp = """
                    {"stockItemId":"%s","stockItemName":"%s","stockGroupId":"%s","stockGroupName":"Electronics","stockCategoryName":"Industrial",
                     "uomSymbol":"NOS","costingMethod":"FIFO","hsnSacCode":"8471","gstRatePct":"18.00","standardCost":"100.00","standardSellingPrice":"200.00",
                     "marketValuationMethod":"LAST_SALE_PRICE","nrvUnitPrice":"195.00","fromDate":"2025-04-01","toDate":"2025-05-31",
                     "openingQty":"0.000","openingRate":"0.00","openingValue":"0.00","inwardQty":"23.000","inwardValue":"2390.00",
                     "outwardQty":"12.000","outwardValue":"2400.00","closingQty":"11.000","closingRate":"121.82","closingValue":"1340.00",
                     "lastPurchase":{"voucherId":"%s","voucherDate":"2025-05-02","voucherTypeName":"Purchase","voucherNumber":"PUR-2","partyName":"Kaveri","quantity":"10.000","rate":"130.00","amount":"1300.00"},
                     "lastSale":{"voucherId":"%s","voucherDate":"2025-05-31","voucherTypeName":"Sales","voucherNumber":"SLS-1","partyName":"Acme Customer","quantity":"12.000","rate":"200.00","amount":"2400.00"},
                     "pendingSalesOrderQty":"5.000","pendingPurchaseOrderQty":"10.000","availableToPromiseQty":"16.000",
                     "pendingSalesOrders":[{"orderVoucherId":"%s","orderAllocationId":"%s","orderNo":"SO/1","dueDate":"2025-06-10","orderType":"SALES_ORDER","partyName":"Acme Customer","orderedQty":"5.000","pendingQty":"5.000","rate":"200.00","pendingValue":"1000.00","status":"OPEN"}],
                     "pendingPurchaseOrders":[],
                     "sameCategoryAlternatives":[{"stockItemId":"%s","stockItemName":"Widget-AVG","partNo":"WA-01","uomSymbol":"NOS","closingQty":"11.000","closingRate":"103.91","closingValue":"1143.04","standardSellingPrice":"200.00"}],
                     "godownBreakup":[{"godownId":"%s","godownName":"Main Location","batchName":"B-01","mfgDate":"2025-04-01","expiryDate":"2026-04-01","expired":false,"closingQty":"11.000","closingRate":"121.82","closingValue":"1340.00"}],
                     "batchBreakup":[],
                     "movements":[{"voucherId":"%s","voucherDate":"2025-05-31","voucherTypeName":"Sales","voucherNumber":"SLS-1","particulars":"Acme Customer","movementDirection":"OUTWARD","quantity":"12.000","rate":"200.00","value":"2400.00"}]}
                    """.formatted(
                    queriedId, queriedName, GRP_ELECTRONICS_ID, SAMPLE_VOUCHER_ID, SAMPLE_VOUCHER_ID,
                    ORDER_VOUCHER_ID, ORDER_ALLOC_ID, ITEM_WIDGET_AVG_ID, GODOWN_MAIN_ID, SAMPLE_VOUCHER_ID
                );
            } else if (path.endsWith("/vouchers") && "POST".equalsIgnoreCase(method)) {
                status = 201;
                resp = """
                    {"id":"%s","companyId":"%s","voucherTypeName":"%s","voucherNumber":"VCH-1","voucherDate":"2026-04-15",
                     "status":"POSTED","postingNature":"NORMAL","persistedView":"%s","totalDebit":"0.00","totalCredit":"0.00","versionNo":1,"lines":[],"inventoryLines":[]}
                    """.formatted(
                    SAMPLE_VOUCHER_ID, COMPANY_ID,
                    jsonBody.path("voucherTypeName").asString("Sales"),
                    jsonBody.path("persistedView").asString("ITEM_INVOICE")
                );
            }

            byte[] out = resp.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.getResponseHeaders().set("ETag", "\"v3\"");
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
