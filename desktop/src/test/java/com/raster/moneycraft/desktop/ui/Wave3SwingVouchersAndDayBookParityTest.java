package com.raster.moneycraft.desktop.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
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
import com.raster.moneycraft.desktop.client.dto.BankAllocationDto;
import com.raster.moneycraft.desktop.client.dto.BatchAllocationDto;
import com.raster.moneycraft.desktop.client.dto.BillAllocationDto;
import com.raster.moneycraft.desktop.client.dto.CompanyDto;
import com.raster.moneycraft.desktop.client.dto.CostAllocationDto;
import com.raster.moneycraft.desktop.client.dto.GstComputePreviewDto;
import com.raster.moneycraft.desktop.client.dto.NextVoucherNumberDto;
import com.raster.moneycraft.desktop.client.dto.RejectVoucherCommand;
import com.raster.moneycraft.desktop.client.dto.UnusedVoucherNumberDto;
import com.raster.moneycraft.desktop.client.dto.UpsertVoucherCommand;
import com.raster.moneycraft.desktop.client.dto.VoucherDto;
import com.raster.moneycraft.desktop.client.dto.VoucherInventoryLineDto;
import com.raster.moneycraft.desktop.client.dto.VoucherLineCommand;
import com.raster.moneycraft.desktop.client.dto.VoucherSummaryDto;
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
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import javax.swing.Action;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * End-to-end Wave 3 Java 25 Swing Desktop parity proof covering {@code GAP-W3-SWG-001} through
 * {@code GAP-W3-SWG-010}: real multi-mode voucher entry, F10 24+custom type picker, all 4
 * conditional sub-allocation dialogs, GST Tax Analysis/Autofill/Repeat-Narration/Adjacent/Delete/
 * Post-Dated/Unused-Numbers, Day Book register actions, multi-row registers & Four-Eyes Approval
 * Queue (SoD/Approve/Post/Reject), DesktopApiClient Wave 3 contracts, and shortcut parity.
 */
final class Wave3SwingVouchersAndDayBookParityTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private static final UUID COMPANY_ID = UUID.fromString("5eeb242a-976c-44e3-898e-0423c32b464c");
    private static final UUID VT_SALES_ID = UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final UUID VT_PURCHASE_ID = UUID.fromString("10000000-0000-4000-8000-000000000002");
    private static final UUID VT_PAYMENT_ID = UUID.fromString("10000000-0000-4000-8000-000000000003");
    private static final UUID VT_RECEIPT_ID = UUID.fromString("10000000-0000-4000-8000-000000000004");
    private static final UUID VT_CONTRA_ID = UUID.fromString("10000000-0000-4000-8000-000000000005");
    private static final UUID VT_JOURNAL_ID = UUID.fromString("10000000-0000-4000-8000-000000000006");
    private static final UUID VT_DEBIT_NOTE_ID = UUID.fromString("10000000-0000-4000-8000-000000000007");
    private static final UUID VT_CREDIT_NOTE_ID = UUID.fromString("10000000-0000-4000-8000-000000000008");
    private static final UUID VT_STOCK_JOURNAL_ID = UUID.fromString("10000000-0000-4000-8000-000000000009");
    private static final UUID VT_REVERSING_ID = UUID.fromString("10000000-0000-4000-8000-000000000010");
    private static final UUID VT_CUSTOM_EXPORT_ID = UUID.fromString("10000000-0000-4000-8000-000000000099");
    private static final UUID VT_INACTIVE_MEMO_ID = UUID.fromString("10000000-0000-4000-8000-000000000098");
    private static final UUID VT_MANUAL_CUSTOM_ID = UUID.fromString("10000000-0000-4000-8000-000000000097");

    private static final UUID LEDGER_CASH_ID = UUID.fromString("20000000-0000-4000-8000-000000000001");
    private static final UUID LEDGER_HDFC_ID = UUID.fromString("20000000-0000-4000-8000-000000000002");
    private static final UUID LEDGER_PARTY_ID = UUID.fromString("20000000-0000-4000-8000-000000000003");
    private static final UUID LEDGER_SALES_ID = UUID.fromString("20000000-0000-4000-8000-000000000004");
    private static final UUID LEDGER_PURCHASE_ID = UUID.fromString("20000000-0000-4000-8000-000000000005");
    private static final UUID LEDGER_RENT_ID = UUID.fromString("20000000-0000-4000-8000-000000000006");
    private static final UUID LEDGER_CGST_ID = UUID.fromString("20000000-0000-4000-8000-000000000007");
    private static final UUID LEDGER_SGST_ID = UUID.fromString("20000000-0000-4000-8000-000000000008");

    private static final UUID ITEM_WIDGET_ID = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private static final UUID ITEM_PHARMA_BATCH_ID = UUID.fromString("30000000-0000-4000-8000-000000000002");
    private static final UUID UOM_NOS_ID = UUID.fromString("31000000-0000-4000-8000-000000000001");
    private static final UUID UOM_BOX_ID = UUID.fromString("31000000-0000-4000-8000-000000000002");
    private static final UUID GODOWN_MAIN_ID = UUID.fromString("32000000-0000-4000-8000-000000000001");
    private static final UUID GODOWN_CHENNAI_ID = UUID.fromString("32000000-0000-4000-8000-000000000002");
    private static final UUID COST_CAT_BRANCH_ID = UUID.fromString("33000000-0000-4000-8000-000000000001");
    private static final UUID COST_CAT_DEPT_ID = UUID.fromString("33000000-0000-4000-8000-000000000002");
    private static final UUID CC_CHENNAI_ID = UUID.fromString("34000000-0000-4000-8000-000000000001");
    private static final UUID CC_MUMBAI_ID = UUID.fromString("34000000-0000-4000-8000-000000000002");
    private static final UUID CC_ENG_ID = UUID.fromString("34000000-0000-4000-8000-000000000003");
    private static final UUID CC_OPS_ID = UUID.fromString("34000000-0000-4000-8000-000000000004");
    private static final UUID GST_REG_TN_ID = UUID.fromString("35000000-0000-4000-8000-000000000001");

    private static final UUID VCH_EXISTING_ID = UUID.fromString("40000000-0000-4000-8000-000000000001");
    private static final UUID VCH_PREV_ID = UUID.fromString("40000000-0000-4000-8000-000000000002");
    private static final UUID VCH_PROTECTED_ID = UUID.fromString("40000000-0000-4000-8000-000000000003");
    private static final UUID VCH_DRAFT_DELETABLE_ID = UUID.fromString("40000000-0000-4000-8000-000000000004");
    private static final UUID VCH_APPROVAL_SELF_ID = UUID.fromString("40000000-0000-4000-8000-000000000010");
    private static final UUID VCH_APPROVAL_PEER_1_ID = UUID.fromString("40000000-0000-4000-8000-000000000011");
    private static final UUID VCH_APPROVAL_PEER_2_ID = UUID.fromString("40000000-0000-4000-8000-000000000012");
    private static final UUID VCH_APPROVED_READY_ID = UUID.fromString("40000000-0000-4000-8000-000000000013");

    private static final UUID PRINCIPAL_CURRENT = UUID.fromString("50000000-0000-4000-8000-000000000001");
    private static final UUID PRINCIPAL_OTHER_MAKER = UUID.fromString("50000000-0000-4000-8000-000000000002");

    @TempDir
    Path tempDir;

    // =========================================================================
    // GAP-W3-SWG-001: Real Voucher Canvas, POST /vouchers, PUT /vouchers/{id}, Full DTOs
    // =========================================================================

    @Test
    void gap001_realVoucherEntryCanvasCreatePostAlterPutIfMatchAndFullDtoRoundTrip() throws Exception {
        // 1. Verify full Wave 3 DTO JSON round-trip
        UpsertVoucherCommand sampleCmd = new UpsertVoucherCommand(
            VT_SALES_ID, "Sales", null, "SLS/26-27/001", LocalDate.of(2026, 4, 15),
            LocalDate.of(2026, 4, 15), null, "ITEM_INVOICE", "NORMAL", "POST",
            "SUP-99", LocalDate.of(2026, 4, 14), LEDGER_PARTY_ID, LEDGER_SALES_ID,
            "33", GST_REG_TN_ID, "33AABCU9603R1ZM", "Acme Traders", "33", false, null,
            "INR", BigDecimal.ONE, "Being tax invoice", null, null,
            List.of(new VoucherLineCommand(
                1, "PARTY", LEDGER_PARTY_ID, "DR", new BigDecimal("11800.00"),
                null, null, null, null, null, false, null, null,
                List.of(new BillAllocationDto(null, "NEW_REF", "INV-1", 30, LocalDate.of(2026, 5, 15),
                    "DR", new BigDecimal("11800.00"), null, null, null, null, false)),
                List.of(new CostAllocationDto(null, COST_CAT_BRANCH_ID, "Branch", CC_CHENNAI_ID,
                    "Chennai", "DR", new BigDecimal("11800.00"))),
                List.of(new BankAllocationDto(null, LEDGER_HDFC_ID, "E_FUND_TRANSFER", "UTR9988",
                    LocalDate.of(2026, 4, 15), null, "Acme Traders", "HDFC Bank", "NEFT-01",
                    "DR", new BigDecimal("11800.00"), "PENDING"))
            )),
            List.of(new VoucherInventoryLineDto(
                null, 1, LEDGER_SALES_ID, ITEM_PHARMA_BATCH_ID, "Paracetamol 500mg", "OUTWARD",
                UOM_NOS_ID, "Nos", new BigDecimal("10.000"), new BigDecimal("10.000"),
                new BigDecimal("1000.00"), new BigDecimal("0.00"), new BigDecimal("0.00"),
                new BigDecimal("10000.00"), null, "SO-1", "TRK-1", null, false,
                List.of(new BatchAllocationDto(null, GODOWN_MAIN_ID, "Main Location", null, "B-2026A",
                    new BigDecimal("10.000"), new BigDecimal("10.000"), new BigDecimal("1000.00"),
                    new BigDecimal("10000.00"), LocalDate.of(2026, 1, 1), LocalDate.of(2027, 12, 31), false))
            )),
            true,
            false
        );
        String roundTripJson = MAPPER.writeValueAsString(sampleCmd);
        UpsertVoucherCommand parsed = MAPPER.readValue(roundTripJson, UpsertVoucherCommand.class);
        assertEquals("NORMAL", parsed.postingNature());
        assertEquals("POST", parsed.action());
        assertTrue(Boolean.TRUE.equals(parsed.isPostDated()));
        assertEquals(1, parsed.lines().size());
        assertEquals(1, parsed.lines().get(0).billAllocations().size());
        assertEquals(1, parsed.lines().get(0).costAllocations().size());
        assertEquals(1, parsed.lines().get(0).bankAllocations().size());
        assertEquals("HDFC Bank", parsed.lines().get(0).bankAllocations().get(0).bankName());
        assertEquals("E_FUND_TRANSFER", parsed.lines().get(0).bankAllocations().get(0).transactionType());
        assertEquals(1, parsed.inventoryLines().size());
        assertEquals("OUTWARD", parsed.inventoryLines().get(0).movementDirection());
        assertEquals(1, parsed.inventoryLines().get(0).batchAllocations().size());

        try (MockWave3Server server = new MockWave3Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            VoucherEntryPanel vep = frame.voucherEntryPanel();
            JComponent shell = frame.shellContentPanel();

            frame.selectVoucherType("Journal");
            awaitCondition(() -> vep.loadedLedgers().size() >= 6 && vep.loadedVoucherTypes().size() >= 10, 3000);

            // 2. Build real balanced Double Entry rows with real loaded ledger UUIDs -> Ctrl+S sends POST action=SAVE_DRAFT
            vep.doubleEntryTableModel().setRowCount(0);
            vep.doubleEntryTableModel().addRow(new Object[]{"DR", "Office Rent", "12500.00", "", "", "April rent"});
            vep.doubleEntryTableModel().addRow(new Object[]{"CR", "HDFC Current A/c", "", "12500.00", "", "Bank transfer"});
            frame.voucherNarrationField().setText("Being April office rent");
            frame.setVoucherDraftDirty(true);

            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK));
            awaitCondition(() -> !server.findRequests("POST", "/vouchers").isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);

            CapturedRequest draftPost = server.findRequests("POST", "/vouchers").get(0);
            JsonNode draftBody = draftPost.jsonBody();
            assertEquals("SAVE_DRAFT", draftBody.path("action").asText());
            assertEquals("NORMAL", draftBody.path("postingNature").asText(), "Must NEVER send REGULAR");
            assertEquals(VT_JOURNAL_ID.toString(), draftBody.path("voucherTypeId").asText());
            assertEquals(LEDGER_RENT_ID.toString(), draftBody.path("lines").get(0).path("ledgerId").asText());
            assertEquals("DR", draftBody.path("lines").get(0).path("side").asText());
            assertEquals("12500.00", draftBody.path("lines").get(0).path("amount").asText());
            assertEquals(LEDGER_HDFC_ID.toString(), draftBody.path("lines").get(1).path("ledgerId").asText());
            assertEquals("CR", draftBody.path("lines").get(1).path("side").asText());
            assertNotNull(draftPost.idempotencyKey());
            assertTrue(server.findRequests("PUT", "/vouchers/").isEmpty());

            // 3. Brand-new voucher via Ctrl+A sends POST /vouchers with action="POST"
            vep.prepareNewBlankVoucher(LocalDate.of(2026, 4, 16), "Journal", null);
            frame.sessionCoordinator().orElseThrow().clearActiveVoucherContext();
            vep.doubleEntryTableModel().setRowCount(0);
            vep.doubleEntryTableModel().addRow(new Object[]{"DR", "Office Rent", "8000.00", "", "", ""});
            vep.doubleEntryTableModel().addRow(new Object[]{"CR", "Cash", "", "8000.00", "", ""});
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_A, InputEvent.CTRL_DOWN_MASK));
            awaitCondition(() -> !server.findRequests("POST", "/vouchers").isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            assertEquals("POST", server.findRequests("POST", "/vouchers").get(0).jsonBody().path("action").asText());
            assertEquals("NORMAL", server.findRequests("POST", "/vouchers").get(0).jsonBody().path("postingNature").asText());

            // 4. Alter existing voucher -> GET /vouchers/{id} then Ctrl+A sends PUT /vouchers/{id} with If-Match: "v3"
            server.requests.clear();
            frame.openVoucherByIdForAlter(VCH_EXISTING_ID, false);
            awaitCondition(() -> VCH_EXISTING_ID.equals(vep.loadedVoucherId()), 3000);
            assertEquals(Long.valueOf(3L), vep.loadedVersionNo());
            frame.voucherNarrationField().setText("Amended sales invoice narration");
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_A, InputEvent.CTRL_DOWN_MASK));
            awaitCondition(() -> !server.findRequests("PUT", "/vouchers/" + VCH_EXISTING_ID).isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            CapturedRequest alterPut = server.findRequests("PUT", "/vouchers/" + VCH_EXISTING_ID).get(0);
            assertEquals("\"v3\"", alterPut.ifMatch());
            assertEquals("POST", alterPut.jsonBody().path("action").asText());
            assertTrue(server.findRequests("POST", "/vouchers").isEmpty(), "Alter must NEVER send duplicate POST");
        }
    }

    // =========================================================================
    // GAP-W3-SWG-002: Mode Switching (Ctrl+H) & Mode-Specific Canvases
    // =========================================================================

    @Test
    void gap002_entryModeSwitchingSingleDoubleItemAccountingAsVoucherAndStockManufacturingJournal() throws Exception {
        try (MockWave3Server server = new MockWave3Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            VoucherEntryPanel vep = frame.voucherEntryPanel();
            JComponent shell = frame.shellContentPanel();

            // 1. Payment defaults to SINGLE_ENTRY (Cash/Bank header + Cur Bal); Ctrl+H toggles DOUBLE_ENTRY with auto-residual
            frame.selectVoucherType("Payment");
            awaitCondition(() -> vep.loadedLedgers().size() >= 6 && vep.loadedStockItems().size() >= 2, 3000);
            assertEquals(VoucherEntryPanel.MODE_SINGLE_ENTRY, frame.activeVoucherMode());
            vep.singleAccountCombo().setSelectedById(LEDGER_HDFC_ID);
            vep.singleEntryTableModel().setRowCount(0);
            vep.singleEntryTableModel().addRow(new Object[]{"Office Rent", "15000.00", "", "", "Apr Rent"});
            vep.recomputeRunningTotals();
            assertTrue(vep.totalsFooterLabel().getText().contains("15000.00"));

            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_H, InputEvent.CTRL_DOWN_MASK));
            assertEquals(VoucherEntryPanel.MODE_DOUBLE_ENTRY, frame.activeVoucherMode());
            // Auto-residual on Row 2 when Row 1 has DR 12500.00
            vep.doubleEntryTableModel().setRowCount(0);
            vep.doubleEntryTableModel().addRow(new Object[]{"DR", "Office Rent", "12500.00", "", "", ""});
            vep.addDoubleEntryRowWithResidual("HDFC Current A/c");
            assertEquals(2, vep.doubleEntryTableModel().getRowCount());
            assertEquals("CR", vep.doubleEntryTableModel().getValueAt(1, 0));
            assertEquals("12500.00", vep.doubleEntryTableModel().getValueAt(1, 3));

            // 2. Sales defaults to ITEM_INVOICE; Ctrl+H cycles ITEM_INVOICE -> ACCOUNTING_INVOICE -> AS_VOUCHER -> ITEM_INVOICE
            frame.setVoucherDraftDirty(false);
            frame.selectVoucherType("Sales");
            assertEquals(VoucherEntryPanel.MODE_ITEM_INVOICE, frame.activeVoucherMode());
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_H, InputEvent.CTRL_DOWN_MASK));
            assertEquals(VoucherEntryPanel.MODE_ACCOUNTING_INVOICE, frame.activeVoucherMode());
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_H, InputEvent.CTRL_DOWN_MASK));
            assertEquals(VoucherEntryPanel.MODE_AS_VOUCHER, frame.activeVoucherMode());
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_H, InputEvent.CTRL_DOWN_MASK));
            assertEquals(VoucherEntryPanel.MODE_ITEM_INVOICE, frame.activeVoucherMode());

            // 3. ITEM_INVOICE math: Qty * Rate, dual Disc % & Disc Amt, Amount -> Rate back-calc, UOM skip when altUom == null
            vep.partyLedgerCombo().setSelectedById(LEDGER_PARTY_ID);
            vep.salesPurchaseLedgerCombo().setSelectedById(LEDGER_SALES_ID);
            vep.itemGridTableModel().setRowCount(0);
            vep.itemGridTableModel().addRow(new Object[]{
                "Industrial Widget", "Main Location", "10.000", "500.00", "Nos", "10.00", "0.00", "4500.00", "8471", "18.00"
            });
            // Widget has alternateUomId == null -> per/UOM column (col 4) MUST skip (not editable)
            assertFalse(vep.itemGridTableModel().isCellEditable(0, 4),
                "per/UOM column must skip when item has no alternate UOM");
            // Pharma item has alternateUomId != null -> col 4 IS editable
            vep.itemGridTableModel().addRow(new Object[]{
                "Paracetamol 500mg", "Main Location", "2.000", "100.00", "Nos", "0.00", "0.00", "200.00", "3004", "12.00"
            });
            assertTrue(vep.itemGridTableModel().isCellEditable(1, 4),
                "per/UOM column must be editable when item has alternate UOM");

            // Edit Disc % (col 5) to 5.00 on row 0 -> Amount (col 7) = 4750.00; then add flat Disc Amt (col 6) 250.00 -> 4500.00
            vep.itemGridTableModel().setValueAt("5.00", 0, 5);
            assertEquals("4750.00", vep.itemGridTableModel().getValueAt(0, 7));
            vep.itemGridTableModel().setValueAt("250.00", 0, 6);
            assertEquals("4500.00", vep.itemGridTableModel().getValueAt(0, 7));

            // Back-calculate Rate (col 3) from Amount (col 7): edit Amount on row 1 (qty=2, disc=0) to 300.00 -> Rate becomes 150.00
            vep.itemGridTableModel().setValueAt("300.00", 1, 7);
            assertEquals("150.00", vep.itemGridTableModel().getValueAt(1, 3));

            // Verify canonical stock direction and GST duty sides
            assertEquals("OUTWARD", VoucherEntryPanel.canonicalStockMovementDirection("SALES"));
            assertEquals("OUTWARD", VoucherEntryPanel.canonicalStockMovementDirection("DEBIT_NOTE"));
            assertEquals("INWARD", VoucherEntryPanel.canonicalStockMovementDirection("PURCHASE"));
            assertEquals("INWARD", VoucherEntryPanel.canonicalStockMovementDirection("CREDIT_NOTE"));
            assertEquals("CR", VoucherEntryPanel.canonicalGstDutySide("SALES"));
            assertEquals("CR", VoucherEntryPanel.canonicalGstDutySide("DEBIT_NOTE"));
            assertEquals("DR", VoucherEntryPanel.canonicalGstDutySide("PURCHASE"));
            assertEquals("DR", VoucherEntryPanel.canonicalGstDutySide("CREDIT_NOTE"));

            // 4. Stock Journal (Alt+F7): dual Source (OUTWARD) + Destination (INWARD) + Ctrl+H -> Manufacturing Journal BOM
            frame.setVoucherDraftDirty(false);
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F7, InputEvent.ALT_DOWN_MASK));
            assertEquals("Stock Journal", frame.activeVoucherType());
            assertEquals(VoucherEntryPanel.MODE_STOCK_JOURNAL, frame.activeVoucherMode());
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_H, InputEvent.CTRL_DOWN_MASK));
            assertEquals(VoucherEntryPanel.MODE_MANUFACTURING_JOURNAL, frame.activeVoucherMode());

            vep.stockSourceTableModel().setRowCount(0);
            vep.stockSourceTableModel().addRow(new Object[]{"Industrial Widget", "Main Location", "", "5.000", "200.00", "1000.00"});
            vep.stockDestTableModel().setRowCount(0);
            vep.stockDestTableModel().addRow(new Object[]{"Paracetamol 500mg", "Chennai Depot", "B-MFG-01", "2.000", "500.00", "1000.00"});

            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_A, InputEvent.CTRL_DOWN_MASK));
            awaitCondition(() -> !server.findRequests("POST", "/vouchers").isEmpty(), 3000);
            JsonNode sjBody = server.findRequests("POST", "/vouchers").get(0).jsonBody();
            assertEquals(2, sjBody.path("inventoryLines").size());
            assertEquals("OUTWARD", sjBody.path("inventoryLines").get(0).path("movementDirection").asText());
            assertEquals("INWARD", sjBody.path("inventoryLines").get(1).path("movementDirection").asText());
        }
    }

    // =========================================================================
    // GAP-W3-SWG-003: Searchable F10 Other Vouchers Picker (24 + Custom + Inactive)
    // =========================================================================

    @Test
    void gap003_f10SearchableOtherVouchersPickerListsAll24AndCustomTypesAndFiltersWithKeyboard() throws Exception {
        try (MockWave3Server server = new MockWave3Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            VoucherEntryPanel vep = frame.voucherEntryPanel();
            JComponent shell = frame.shellContentPanel();

            frame.selectVoucherType("Sales");
            awaitCondition(() -> vep.loadedVoucherTypes().size() >= 12, 3000);

            // Press F10 -> opens searchable picker modal (NOT hardcoded Memorandum!)
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F10, 0));
            assertEquals("commands.menu", frame.commandRegistry().activeModalContextId().orElseThrow());
            VoucherEntryPanel.OtherVouchersPickerWidget picker = frame.activeOtherVouchersPickerWidget();
            assertNotNull(picker);
            assertTrue(picker.filteredEntries().size() >= 25,
                "F10 picker must list all 24 predefined types plus active custom server voucher types");
            assertFalse(
                picker.filteredEntries().stream().anyMatch(vt -> "Legacy Inactive Memo".equals(vt.name())),
                "Inactive voucher types must be hidden until Show Inactive is checked"
            );

            // Filter for custom server voucher type "Export Tax Invoice" and confirm
            picker.searchField().setText("export");
            assertEquals(1, picker.filteredEntries().size());
            assertEquals("Export Tax Invoice", picker.filteredEntries().get(0).name());
            server.requests.clear();
            picker.confirmSelection().run();
            assertTrue(frame.commandRegistry().activeModalContextId().isEmpty());
            assertEquals("Export Tax Invoice", frame.activeVoucherType());
            assertEquals(VT_CUSTOM_EXPORT_ID, vep.activeVoucherTypeDto().id());
            awaitCondition(() -> !server.findRequests("GET", "/vouchers/next-number").isEmpty(), 3000);

            // Re-open F10, toggle Show Inactive -> reveals inactive type; pick Reversing Journal
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F10, 0));
            VoucherEntryPanel.OtherVouchersPickerWidget picker2 = frame.activeOtherVouchersPickerWidget();
            picker2.showInactiveCheckBox().setSelected(true);
            picker2.searchField().setText("inactive");
            assertEquals(1, picker2.filteredEntries().size());
            assertEquals("Legacy Inactive Memo", picker2.filteredEntries().get(0).name());

            picker2.searchField().setText("reversing");
            assertEquals(1, picker2.filteredEntries().size());
            picker2.confirmSelection().run();
            assertEquals("Reversing Journal", frame.activeVoucherType());
            vep.doubleEntryTableModel().setRowCount(0);
            vep.doubleEntryTableModel().addRow(new Object[]{"DR", "Office Rent", "1000.00", "", "", ""});
            vep.doubleEntryTableModel().addRow(new Object[]{"CR", "Cash", "", "1000.00", "", ""});
            assertEquals("REVERSING_JOURNAL",
                vep.buildUpsertVoucherCommand("POST", LocalDate.of(2026, 4, 15)).postingNature());
        }
    }

    // =========================================================================
    // GAP-W3-SWG-004: All 4 Conditional Sub-Allocation Dialogs & Serialization
    // =========================================================================

    @Test
    void gap004_allFourConditionalSubAllocationDialogsValidateAndSerializeIntoVoucherPayload() throws Exception {
        try (MockWave3Server server = new MockWave3Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            VoucherEntryPanel vep = frame.voucherEntryPanel();
            JComponent shell = frame.shellContentPanel();

            frame.selectVoucherType("Sales");
            awaitCondition(() -> vep.loadedLedgers().size() >= 6
                && vep.loadedStockItems().size() >= 2
                && vep.loadedGodowns().size() >= 2
                && vep.loadedCostCategories().size() >= 2
                && vep.loadedCostCentres().size() >= 4, 3000);

            // Set up Item Invoice with Paracetamol batch item (10 columns) & Party + Sales ledger
            vep.voucherDateField().setText("2026-04-15");
            vep.partyLedgerCombo().setSelectedById(LEDGER_PARTY_ID);
            vep.salesPurchaseLedgerCombo().setSelectedById(LEDGER_SALES_ID);
            vep.itemGridTableModel().setRowCount(0);
            vep.itemGridTableModel().addRow(new Object[]{
                "Paracetamol 500mg", "Main Location", "10.000", "100.00", "Nos", "0.00", "0.00", "1000.00", "3004", "12.00"
            });

            // 1. Bill-Wise Allocation Dialog (loads live /open-bills, rejects under-allocation, accepts exact match)
            frame.openBillWiseAllocationModal(-1);
            BillWiseAllocationDialog billDlg = frame.activeBillWiseDialog();
            assertNotNull(billDlg);
            awaitCondition(() -> billDlg.openBills().size() >= 1, 3000);
            assertEquals("INV/26-27/0009", billDlg.openBills().get(0).billName());

            // Under-allocated row -> rejected
            billDlg.tableModel().setRowCount(0);
            billDlg.tableModel().addRow(new Object[]{"AGST_REF", "INV/26-27/0009", "30", "2026-05-15", "DR", "400.00"});
            assertNull(billDlg.validateAndBuild(), "Under-allocated bills must fail exact zero-residual validation");

            // Balanced split (400 AGST_REF + 600 NEW_REF = 1000.00) -> accepted
            billDlg.tableModel().addRow(new Object[]{"NEW_REF", "INV-NEW-01", "15", "", "DR", "600.00"});
            List<BillAllocationDto> bills = billDlg.validateAndBuild();
            assertNotNull(bills);
            assertEquals(2, bills.size());
            assertEquals(LocalDate.of(2026, 4, 15).plusDays(15), bills.get(1).dueDate());
            vep.attachBillAllocations(-1, bills);
            frame.closeModal("report.filters");

            // 2. Godown / Batch Allocation Dialog (loads live /batches, applies to FOCUSED row, rejects blank batch & qty mismatch)
            frame.openGodownBatchAllocationModal(0);
            GodownBatchAllocationDialog batchDlg = frame.activeGodownBatchDialog();
            assertNotNull(batchDlg);
            awaitCondition(() -> batchDlg.availableBatches().size() >= 2, 3000);

            // Reject blank batch when maintainInBatches == true
            batchDlg.tableModel().setRowCount(0);
            batchDlg.tableModel().addRow(new Object[]{"Main Location", "", "", "", "10.000", "10.000", "100.00", "1000.00"});
            assertNull(batchDlg.validateAndBuild(), "Blank batch name must be rejected for batch-tracked item");

            // Reject qty mismatch
            batchDlg.tableModel().setValueAt("BATCH-A1", 0, 1);
            batchDlg.tableModel().setValueAt("6.000", 0, 4);
            assertNull(batchDlg.validateAndBuild(), "Sum of batch qty != line qty must be rejected");

            // Add row 1, select row 1, and apply available batch #1 to FOCUSED row 1 (verifying fix for row-0 overwrite bug)
            batchDlg.tableModel().addRow(new Object[]{"Main Location", "", "", "", "4.000", "4.000", "100.00", "400.00"});
            batchDlg.allocationTable().setRowSelectionInterval(1, 1);
            batchDlg.applyBatchToRow(1, batchDlg.availableBatches().get(1));
            assertEquals("BATCH-A1", batchDlg.tableModel().getValueAt(0, 1), "Row 0 must remain untouched");
            assertEquals("BATCH-B2", batchDlg.tableModel().getValueAt(1, 1), "Focused row 1 must receive selected batch");
            assertEquals("Chennai Depot", batchDlg.tableModel().getValueAt(1, 0));

            List<BatchAllocationDto> batches = batchDlg.validateAndBuild();
            assertNotNull(batches);
            assertEquals(2, batches.size());
            vep.attachBatchAllocations(0, batches);
            frame.closeModal("report.filters");

            // 3. Submit Sales Item Invoice -> verify billAllocations & batchAllocations in POST /vouchers payload
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_A, InputEvent.CTRL_DOWN_MASK));
            awaitCondition(() -> !server.findRequests("POST", "/vouchers").isEmpty(), 3000);
            JsonNode invPayload = server.findRequests("POST", "/vouchers").get(0).jsonBody();
            assertEquals(2, invPayload.path("lines").get(0).path("billAllocations").size());
            assertEquals("AGST_REF", invPayload.path("lines").get(0).path("billAllocations").get(0).path("allocationType").asText());
            assertEquals(2, invPayload.path("inventoryLines").get(0).path("batchAllocations").size());
            assertEquals("BATCH-B2", invPayload.path("inventoryLines").get(0).path("batchAllocations").get(1).path("batchName").asText());

            // 4. Cost Centre Allocation Dialog (parallel multi-category 100% check) & Bank Allocation Dialog (multi-row E_FUND_TRANSFER)
            frame.setVoucherDraftDirty(false);
            frame.selectVoucherType("Payment");
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_H, InputEvent.CTRL_DOWN_MASK)); // DOUBLE_ENTRY
            vep.doubleEntryTableModel().setRowCount(0);
            vep.doubleEntryTableModel().addRow(new Object[]{"DR", "Office Rent", "20000.00", "", "", ""});
            vep.doubleEntryTableModel().addRow(new Object[]{"CR", "HDFC Current A/c", "", "20000.00", "", ""});

            frame.openCostCentreAllocationModal(0);
            CostCentreAllocationDialog ccDlg = frame.activeCostCentreDialog();
            assertNotNull(ccDlg);
            // Partial Branch category -> rejected (4 columns: Category, Cost Centre, %, Amount)
            ccDlg.tableModel().setRowCount(0);
            ccDlg.tableModel().addRow(new Object[]{"Branch", "Chennai", "60.00", "12000.00"});
            assertNull(ccDlg.validateAndBuild(), "Partial cost category sum must be rejected");
            // Complete Branch (12000 + 8000 = 20000) AND Department (15000 + 5000 = 20000) parallel splits -> accepted
            ccDlg.tableModel().addRow(new Object[]{"Branch", "Mumbai", "40.00", "8000.00"});
            ccDlg.tableModel().addRow(new Object[]{"Department", "Engineering", "75.00", "15000.00"});
            ccDlg.tableModel().addRow(new Object[]{"Department", "Operations", "25.00", "5000.00"});
            List<CostAllocationDto> costAllocs = ccDlg.validateAndBuild();
            assertNotNull(costAllocs);
            assertEquals(4, costAllocs.size());
            vep.attachCostAllocations(0, costAllocs);
            frame.closeModal("report.filters");

            frame.openBankAllocationModal(1);
            BankAllocationDialog bankDlg = frame.activeBankAllocationDialog();
            assertNotNull(bankDlg);
            bankDlg.tableModel().setRowCount(0);
            bankDlg.tableModel().addRow(new Object[]{
                "E_FUND_TRANSFER", "UTR-2026-01", "2026-04-15", "HDFC Bank", "Landlord Corp", "IMPS-REF-88", "12000.00"
            });
            bankDlg.tableModel().addRow(new Object[]{
                "CHEQUE", "CHQ-440122", "2026-04-15", "HDFC Bank", "Landlord Corp", "", "8000.00"
            });
            List<BankAllocationDto> bankAllocs = bankDlg.validateAndBuild();
            assertNotNull(bankAllocs);
            assertEquals(2, bankAllocs.size());
            assertEquals("E_FUND_TRANSFER", bankAllocs.get(0).transactionType());
            assertEquals("HDFC Bank", bankAllocs.get(0).bankName());
            assertEquals("IMPS-REF-88", bankAllocs.get(0).transferModeRef());
            assertEquals("UTR-2026-01", bankAllocs.get(0).instrumentNo());
            vep.attachBankAllocations(1, bankAllocs);
            frame.closeModal("report.filters");

            // Submit Payment -> verify costAllocations & bankAllocations serialized into POST /vouchers
            frame.sessionCoordinator().orElseThrow().clearActiveVoucherContext();
            vep.setLoadedVoucherMeta(null, null, null);
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_A, InputEvent.CTRL_DOWN_MASK));
            awaitCondition(() -> !server.findRequests("POST", "/vouchers").isEmpty(), 3000);
            JsonNode payPayload = server.findRequests("POST", "/vouchers").get(0).jsonBody();
            assertEquals(4, payPayload.path("lines").get(0).path("costAllocations").size());
            assertEquals(2, payPayload.path("lines").get(1).path("bankAllocations").size());
            assertEquals("E_FUND_TRANSFER", payPayload.path("lines").get(1).path("bankAllocations").get(0).path("transactionType").asText());
            assertEquals("HDFC Bank", payPayload.path("lines").get(1).path("bankAllocations").get(0).path("bankName").asText());
            assertEquals("IMPS-REF-88", payPayload.path("lines").get(1).path("bankAllocations").get(0).path("transferModeRef").asText());
        }
    }

    // =========================================================================
    // GAP-W3-SWG-005: Lifecycle Actions (Ctrl+I, Ctrl+Alt+F, Ctrl+R, PgUp/PgDn, Ctrl+D, Ctrl+T, Ctrl+Alt+U)
    // =========================================================================

    @Test
    void gap005_voucherLifecycleActionsCtrlICtrlAltFCtrlRPgUpPgDnCtrlDCtrlTAndCtrlAltU() throws Exception {
        try (MockWave3Server server = new MockWave3Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            VoucherEntryPanel vep = frame.voucherEntryPanel();
            JComponent shell = frame.shellContentPanel();

            frame.selectVoucherType("Debit Note");
            awaitCondition(() -> vep.loadedLedgers().size() >= 6 && vep.loadedStockItems().size() >= 2, 3000);

            vep.partyLedgerCombo().setSelectedById(LEDGER_PARTY_ID);
            vep.salesPurchaseLedgerCombo().setSelectedById(LEDGER_SALES_ID);
            vep.itemGridTableModel().setRowCount(0);
            vep.itemGridTableModel().addRow(new Object[]{
                "Industrial Widget", "Main Location", "10.000", "1000.00", "Nos", "0.00", "0.00", "10000.00", "8471", "18.00"
            });

            // 1. Ctrl+I calls real POST /gst/compute-preview & opens Tax Analysis modal
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_I, InputEvent.CTRL_DOWN_MASK));
            awaitCondition(() -> "message.details".equals(frame.commandRegistry().activeModalContextId().orElse(null)), 3000);
            assertFalse(server.findRequests("POST", "/gst/compute-preview").isEmpty());
            assertTrue(frame.statusBannerLabel().getText().contains("1800.00"));
            frame.closeModal("message.details");

            // 2. Ctrl+Alt+F calls POST /gst/compute-preview & inserts canonical GST duty lines (Debit Note -> CR!)
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK));
            awaitCondition(() -> vep.additionalTaxTableModel().getRowCount() == 2, 3000);
            assertEquals("Output CGST 9%", vep.additionalTaxTableModel().getValueAt(0, 0));
            assertEquals("900.00", vep.additionalTaxTableModel().getValueAt(0, 2));
            assertEquals("CR", vep.additionalTaxTableModel().getValueAt(0, 3), "Debit Note GST duty side must be CR");
            assertEquals("CR", vep.additionalTaxTableModel().getValueAt(1, 3));

            // 3. Ctrl+R passes exact canonical voucherCategory=DEBIT_NOTE to GET /vouchers/last-narration
            frame.voucherNarrationField().setText("");
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.CTRL_DOWN_MASK));
            awaitCondition(() -> "Being rate difference debit note".equals(frame.voucherNarrationField().getText()), 3000);
            CapturedRequest narReq = server.findRequests("GET", "/vouchers/last-narration").get(0);
            assertTrue(narReq.query().contains("voucherCategory=DEBIT_NOTE"));

            // 4. Ctrl+T toggles POST-DATED badge AND sends isPostDated: true in POST /vouchers
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_T, InputEvent.CTRL_DOWN_MASK));
            assertTrue(frame.isPostDatedVoucherFlag());
            assertTrue(vep.postDatedBadgeLabel().isVisible());
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_A, InputEvent.CTRL_DOWN_MASK));
            awaitCondition(() -> !server.findRequests("POST", "/vouchers").isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            assertTrue(server.findRequests("POST", "/vouchers").get(0).jsonBody().path("isPostDated").asBoolean());

            // 5. Ctrl+Alt+U loads GET /vouchers/unused-numbers & reuses selected unused number
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_U, InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK));
            awaitCondition(() -> "message.details".equals(frame.commandRegistry().activeModalContextId().orElse(null)), 3000);
            assertFalse(server.findRequests("GET", "/vouchers/unused-numbers").isEmpty());
            long unusedGen = frame.commandRegistry().currentGeneration();
            pressModalChar(frame, unusedGen, KeyEvent.VK_U, 'u');
            assertEquals("DN/26-27/0004", frame.voucherNumberField().getText());

            // 6. Ctrl+D deletes EXACT focused row (row 1 of 3) & recomputes totals
            frame.setVoucherDraftDirty(false);
            frame.selectVoucherType("Journal");
            vep.doubleEntryTableModel().setRowCount(0);
            vep.doubleEntryTableModel().addRow(new Object[]{"DR", "Office Rent", "5000.00", "", "", ""});
            vep.doubleEntryTableModel().addRow(new Object[]{"DR", "Acme Traders", "3000.00", "", "", ""});
            vep.doubleEntryTableModel().addRow(new Object[]{"CR", "Cash", "", "8000.00", "", ""});
            vep.doubleEntryTable().setRowSelectionInterval(1, 1);
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_D, InputEvent.CTRL_DOWN_MASK));
            assertEquals(2, vep.doubleEntryTableModel().getRowCount());
            assertEquals("Office Rent", vep.doubleEntryTableModel().getValueAt(0, 1));
            assertEquals("Cash", vep.doubleEntryTableModel().getValueAt(1, 1));
            assertTrue(vep.totalsFooterLabel().getText().contains("5000.00"));

            // 7. PageUp while dirty guards via editor.dirty; when clean fetches GET /vouchers/adjacent & hydrates full voucher
            frame.setVoucherDraftDirty(true);
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_UP, 0));
            assertEquals("editor.dirty", frame.commandRegistry().activeModalContextId().orElseThrow());
            frame.closeModal("editor.dirty");

            frame.setVoucherDraftDirty(false);
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_UP, 0));
            awaitCondition(() -> VCH_PREV_ID.equals(vep.loadedVoucherId()), 3000);
            CapturedRequest adjReq = server.findRequests("GET", "/vouchers/adjacent").get(0);
            assertTrue(adjReq.query().contains("direction=PREV"));
            assertEquals("JV/26-27/0007", frame.voucherNumberField().getText());
            assertEquals("Prior journal loaded via PageUp", frame.voucherNarrationField().getText());
        }
    }

    // =========================================================================
    // GAP-W3-SWG-006: Real Day Book Panel & Complete Register Actions
    // =========================================================================

    @Test
    void gap006_realDayBookPanelSortingSubtotalsAlterAddInsertDuplicateCancelDeleteHideRestoreExplodeEditLogAndF4()
        throws Exception {
        try (MockWave3Server server = new MockWave3Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            DayBookPanel dbp = frame.dayBookPanel();
            JComponent shell = frame.shellContentPanel();

            // 1. Day Book starts empty (ZERO fake seeded rows)
            assertEquals(0, frame.dayBookVisibleRowCount());

            // 2. Open Day Book via Gateway 'K' -> loads unsorted server rows -> canonical sort & accurate sticky totals
            frame.gatewayTree().resetToRoot();
            frame.triggerGatewayMnemonic('K');
            awaitCondition(() -> frame.dayBookVisibleRowCount() == 5, 3000);

            // Canonical sort: 2026-04-10 Sales SLS-0001, 2026-04-12 Payment PAY-0002,
            // 2026-04-12 Sales SLS-0002 (CANCELLED), 2026-04-15 Journal JV-0001 (OPTIONAL),
            // 2026-04-18 Sales SLS-0003 (POST-DATED)
            assertEquals("SLS-0001", frame.dayBookTableModel().getValueAt(0, 3));
            assertEquals("PAY-0002", frame.dayBookTableModel().getValueAt(1, 3));
            assertEquals("SLS-0002", frame.dayBookTableModel().getValueAt(2, 3));
            // Only active NORMAL non-cancelled non-post-dated rows (15000 + 5000 = 20000) contribute to totals!
            assertEquals(new BigDecimal("20000.00"), dbp.visibleTotalDebit());
            assertEquals(new BigDecimal("20000.00"), dbp.visibleTotalCredit());

            // 3. Space + Ctrl+Space multi-select + Alt+R hide selected + live subtotal recalc + Alt+U / Ctrl+U restore
            dbp.dayBookTable().setRowSelectionInterval(0, 0);
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0));
            assertEquals(1, frame.selectedDayBookRowIndices().size());
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.ALT_DOWN_MASK));
            assertEquals(4, frame.dayBookVisibleRowCount());
            assertEquals(new BigDecimal("5000.00"), dbp.visibleTotalDebit(),
                "Hiding 15000.00 row must immediately recalculate footer total to 5000.00");
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_U, InputEvent.ALT_DOWN_MASK));
            assertEquals(5, frame.dayBookVisibleRowCount());
            assertEquals(new BigDecimal("20000.00"), dbp.visibleTotalDebit());

            // 4. Shift+Enter explodes ONLY focused row 0 in-place (not row 1!)
            dbp.dayBookTable().setRowSelectionInterval(0, 0);
            assertTrue(dbp.toggleExplodeHighlightedRow());
            assertEquals(8, frame.dayBookTableModel().getRowCount(),
                "Exploding row 0 should insert 2 lineBreakups + 1 narration sub-row only for row 0");
            assertFalse(dbp.toggleExplodeHighlightedRow());
            assertEquals(5, frame.dayBookTableModel().getRowCount());

            // 5. Alt+X Cancel -> confirmation modal -> POST /cancel with If-Match & reason -> row becomes CANCELLED
            dbp.dayBookTable().setRowSelectionInterval(0, 0);
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_X, InputEvent.ALT_DOWN_MASK));
            assertEquals("journal.postConfirm", frame.commandRegistry().activeModalContextId().orElseThrow());
            long cancelGen = frame.commandRegistry().currentGeneration();
            pressModalChar(frame, cancelGen, KeyEvent.VK_Y, 'y');
            awaitCondition(() -> !server.findRequests("POST", "/cancel").isEmpty(), 3000);
            CapturedRequest cancelReq = server.findRequests("POST", "/cancel").get(0);
            assertEquals("\"v3\"", cancelReq.ifMatch());
            assertTrue(cancelReq.jsonBody().path("reason").asText().contains("Cancelled"));
            awaitCondition(() -> "CANCELLED".equals(frame.dayBookRowStatus(0)), 3000);
            assertEquals(new BigDecimal("5000.00"), dbp.visibleTotalDebit());

            // 6. Alt+D Delete -> 409 protected row surfaces error & preserves row; deletable DRAFT row removed on 204
            dbp.dayBookTable().setRowSelectionInterval(1, 1); // VCH_DRAFT_DELETABLE_ID
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_D, InputEvent.ALT_DOWN_MASK));
            assertEquals("journal.postConfirm", frame.commandRegistry().activeModalContextId().orElseThrow());
            pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_D, 'd');
            awaitCondition(() -> !server.findRequests("DELETE", "/vouchers/" + VCH_DRAFT_DELETABLE_ID).isEmpty(), 3000);
            assertEquals("\"v1\"", server.findRequests("DELETE", "/vouchers/" + VCH_DRAFT_DELETABLE_ID).get(0).ifMatch());
            awaitCondition(() -> frame.dayBookVisibleRowCount() == 4, 3000);

            // Protected row -> 409 MC-ACC-VOUCHER-DELETE-PROTECTED -> error modal opens & row count unchanged
            dbp.dayBookTable().setRowSelectionInterval(1, 1); // VCH_PROTECTED_ID
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_D, InputEvent.ALT_DOWN_MASK));
            pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_D, 'd');
            awaitCondition(() -> "error.recoverable".equals(frame.commandRegistry().activeModalContextId().orElse(null)), 3000);
            assertEquals(4, frame.dayBookVisibleRowCount());
            frame.closeModal("error.recoverable");

            // 7. Alt+Q opens EditLogRedlinePanel for highlighted voucher's REAL UUID
            dbp.dayBookTable().setRowSelectionInterval(0, 0);
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_Q, InputEvent.ALT_DOWN_MASK));
            awaitCondition(() -> !server.findRequests("GET", "/edit-log/VOUCHER/" + VCH_EXISTING_ID + "/versions").isEmpty(), 3000);
            frame.closeModal("message.details");

            // 8. Alt+2 Duplicate fetches real GET /vouchers/{id} & loads NEW clone draft (ZERO DUP-01!)
            dbp.dayBookTable().setRowSelectionInterval(0, 0);
            server.requests.clear();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_2, InputEvent.ALT_DOWN_MASK));
            awaitCondition(() -> MoneyCraftDesktopFrame.VIEW_VOUCHER_ENTRY.equals(frame.activeViewName()), 3000);
            assertFalse(server.findRequests("GET", "/vouchers/" + VCH_EXISTING_ID).isEmpty());
            assertNull(frame.voucherEntryPanel().loadedVoucherId(), "Duplicate clone must have null loadedVoucherId");
            assertFalse("DUP-01".equals(frame.voucherNumberField().getText()), "Must NEVER use DUP-01 stub");

            // 9. Alt+A Add & Alt+I Insert seed date & voucher type from Day Book row; F4 filters by type
            frame.setVoucherDraftDirty(false);
            frame.showView(MoneyCraftDesktopFrame.VIEW_DAY_BOOK);
            dbp.dayBookTable().setRowSelectionInterval(0, 0);
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_A, InputEvent.ALT_DOWN_MASK));
            assertEquals(MoneyCraftDesktopFrame.VIEW_VOUCHER_ENTRY, frame.activeViewName());
            assertEquals("2026-04-10", frame.voucherEntryPanel().voucherDateField().getText());
            assertEquals("Sales", frame.activeVoucherType());

            frame.showView(MoneyCraftDesktopFrame.VIEW_DAY_BOOK);
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_F4, 0));
            assertEquals("report.filters", frame.commandRegistry().activeModalContextId().orElseThrow());
            frame.closeModal("report.filters");
        }
    }

    // =========================================================================
    // GAP-W3-SWG-007: Multi-Row Registers & Real Four-Eyes Approval Queue (SoD/Approve/Post/Reject)
    // =========================================================================

    @Test
    void gap007_multiRowAccountBooksExceptionReportsAndRealFourEyesApprovalQueueWithSoDApprovePostReject()
        throws Exception {
        try (MockWave3Server server = new MockWave3Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();
            JComponent shell = frame.shellContentPanel();

            // 1. Account Book (BOOK:SALES_REGISTER) renders ALL 3 rows (never collapsed to 1) & Enter drills into Alter
            rwp.activateRoute("BOOK:SALES_REGISTER", () -> { });
            frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER);
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() == 3, 3000);
            assertEquals("Sales #SLS-101", frame.reportsExplorerTableModel().getValueAt(0, 1));
            assertEquals("Sales #SLS-102", frame.reportsExplorerTableModel().getValueAt(1, 1));
            assertEquals("Sales #SLS-103", frame.reportsExplorerTableModel().getValueAt(2, 1));

            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(0, 0);
                server.requests.clear();
                rwp.drillIntoSelectedRowVoucher();
            });
            awaitCondition(() -> MoneyCraftDesktopFrame.VIEW_VOUCHER_ENTRY.equals(frame.activeViewName())
                && VCH_EXISTING_ID.equals(frame.voucherEntryPanel().loadedVoucherId()), 3000);

            // 2. Exception Report (EXCEPTION:OPTIONAL_VOUCHERS) renders ALL 3 rows (never collapsed to 1)
            rwp.activateRoute("EXCEPTION:OPTIONAL_VOUCHERS", () -> { });
            SwingUtilities.invokeAndWait(() -> frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER));
            awaitCondition(() -> frame.reportsExplorerTableModel().getRowCount() == 3, 3000);

            // 3. Real Approval Queue (EXCEPTION:APPROVAL_QUEUE) loads DRAFT + APPROVED from GET /vouchers
            server.requests.clear();
            long initialReloadEpoch = rwp.approvalQueueReloadEpoch();
            rwp.activateRoute("EXCEPTION:APPROVAL_QUEUE", () -> { });
            awaitCondition(() -> rwp.approvalQueueReloadEpoch() > initialReloadEpoch
                && frame.reportsExplorerTableModel().getRowCount() == 4
                && rwp.reportTable().getRowCount() == 4, 8000);
            assertTrue(server.findRequests("GET", "/vouchers").stream().anyMatch(r -> r.query().contains("status=DRAFT")));
            assertTrue(server.findRequests("GET", "/vouchers").stream().anyMatch(r -> r.query().contains("status=APPROVED")));

            // 3a. Maker == Checker SoD enforcement on VCH_APPROVAL_SELF_ID (row 0)
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(0, 0);
                VoucherSummaryDto selfRow = rwp.selectedApprovalVoucher().orElseThrow();
                assertEquals(VCH_APPROVAL_SELF_ID, selfRow.id());
                assertTrue(rwp.isSelfMaker(selfRow), "Current user must be detected as Maker on self-created voucher");
                server.requests.clear();
                rwp.triggerApprovalAction(true);
                assertTrue(server.findRequests("POST", "/approve").isEmpty(), "Self-approval must be blocked before HTTP");
                assertTrue(frame.statusBannerLabel().getText().contains("SoD"));
            });

            // 3b. Approve Only (postImmediately=false) on peer DRAFT voucher (VCH_APPROVAL_PEER_1_ID, row 1)
            long reloadBeforeApproveOnly = rwp.approvalQueueReloadEpoch();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(1, 1);
                assertEquals(VCH_APPROVAL_PEER_1_ID, rwp.selectedApprovalVoucher().orElseThrow().id());
                server.requests.clear();
                rwp.triggerApprovalAction(false);
                assertEquals("journal.approveConfirm", frame.commandRegistry().activeModalContextId().orElseThrow());
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_A, 'a');
            });
            awaitCondition(() -> !server.findRequests("POST", "/vouchers/" + VCH_APPROVAL_PEER_1_ID + "/approve").isEmpty()
                && server.findRequests("GET", "/vouchers").stream().anyMatch(r -> r.query().contains("status=DRAFT"))
                && server.findRequests("GET", "/vouchers").stream().anyMatch(r -> r.query().contains("status=APPROVED"))
                && rwp.approvalQueueReloadEpoch() > reloadBeforeApproveOnly
                && rwp.reportTable().getRowCount() == 4
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            CapturedRequest approveOnlyReq = server.findRequests("POST", "/vouchers/" + VCH_APPROVAL_PEER_1_ID + "/approve").get(0);
            assertEquals("\"v1\"", approveOnlyReq.ifMatch());
            assertFalse(approveOnlyReq.jsonBody().path("postImmediately").asBoolean());

            // 3c. Approve & Post (postImmediately=true) on peer DRAFT voucher (VCH_APPROVAL_PEER_2_ID, row 2)
            long reloadBeforeApprovePost = rwp.approvalQueueReloadEpoch();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(2, 2);
                server.requests.clear();
                rwp.triggerApprovalAction(true);
                assertEquals("journal.approveConfirm", frame.commandRegistry().activeModalContextId().orElseThrow());
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_A, 'a');
            });
            awaitCondition(() -> !server.findRequests("POST", "/vouchers/" + VCH_APPROVAL_PEER_2_ID + "/approve").isEmpty()
                && server.findRequests("GET", "/vouchers").stream().anyMatch(r -> r.query().contains("status=DRAFT"))
                && server.findRequests("GET", "/vouchers").stream().anyMatch(r -> r.query().contains("status=APPROVED"))
                && rwp.approvalQueueReloadEpoch() > reloadBeforeApprovePost
                && rwp.reportTable().getRowCount() == 4
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            assertTrue(server.findRequests("POST", "/vouchers/" + VCH_APPROVAL_PEER_2_ID + "/approve").get(0)
                .jsonBody().path("postImmediately").asBoolean());

            // 3d. Reject via Alt+R modal (requires non-blank reason, posts to /vouchers/{realId}/reject with If-Match)
            long reloadBeforeReject = rwp.approvalQueueReloadEpoch();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(1, 1);
                server.requests.clear();
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.ALT_DOWN_MASK));
                assertEquals("journal.approveConfirm", frame.commandRegistry().activeModalContextId().orElseThrow());
                // Empty reason blocked
                frame.activeReasonInputField().setText("");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_X, 'x');
            });
            assertTrue(server.findRequests("POST", "/reject").isEmpty());
            assertEquals("journal.approveConfirm", frame.commandRegistry().activeModalContextId().orElseThrow());
            SwingUtilities.invokeAndWait(() -> {
                // Valid reason accepted
                frame.activeReasonInputField().setText("Missing supplier GSTIN verification");
                pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_X, 'x');
            });
            awaitCondition(() -> !server.findRequests("POST", "/vouchers/" + VCH_APPROVAL_PEER_1_ID + "/reject").isEmpty()
                && server.findRequests("GET", "/vouchers").stream().anyMatch(r -> r.query().contains("status=DRAFT"))
                && server.findRequests("GET", "/vouchers").stream().anyMatch(r -> r.query().contains("status=APPROVED"))
                && rwp.approvalQueueReloadEpoch() > reloadBeforeReject
                && rwp.reportTable().getRowCount() == 4
                && frame.commandRegistry().activeModalContextId().isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            CapturedRequest rejectReq = server.findRequests("POST", "/vouchers/" + VCH_APPROVAL_PEER_1_ID + "/reject").get(0);
            assertEquals("\"v1\"", rejectReq.ifMatch());
            assertEquals("Missing supplier GSTIN verification", rejectReq.jsonBody().path("reason").asText());

            // 3e. Post via Alt+P on APPROVED voucher (VCH_APPROVED_READY_ID, row 3)
            long reloadBeforePost = rwp.approvalQueueReloadEpoch();
            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(3, 3);
                assertEquals(VCH_APPROVED_READY_ID, rwp.selectedApprovalVoucher().orElseThrow().id());
                server.requests.clear();
                fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_P, InputEvent.ALT_DOWN_MASK));
            });
            awaitCondition(() -> !server.findRequests("POST", "/vouchers/" + VCH_APPROVED_READY_ID + "/post").isEmpty()
                && server.findRequests("GET", "/vouchers").stream().anyMatch(r -> r.query().contains("status=DRAFT"))
                && server.findRequests("GET", "/vouchers").stream().anyMatch(r -> r.query().contains("status=APPROVED"))
                && rwp.approvalQueueReloadEpoch() > reloadBeforePost
                && rwp.reportTable().getRowCount() == 4
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
            assertEquals("\"v2\"", server.findRequests("POST", "/vouchers/" + VCH_APPROVED_READY_ID + "/post").get(0).ifMatch());
        }
    }

    // =========================================================================
    // GAP-W3-SWG-008: Complete DesktopApiClient Voucher Surface
    // =========================================================================

    @Test
    void gap008_desktopApiClientCompleteWave3VoucherEndpointsAndHeaders() throws Exception {
        try (MockWave3Server server = new MockWave3Server()) {
            DesktopApiClient api = new DesktopApiClient(
                DesktopClientConfig.loopbackTestConfig(server.hostOrigin()),
                () -> java.util.Optional.of("mc_nat_at_wave3")
            );

            // 1. Expanded listVouchers with all filter params
            server.requests.clear();
            var page = api.listVouchers(
                COMPANY_ID, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 30),
                VT_SALES_ID, "SALES", LEDGER_PARTY_ID, "POSTED", true, true, true, null, 250
            ).join();
            assertNotNull(page);
            CapturedRequest listReq = server.findRequests("GET", "/vouchers").get(0);
            assertTrue(listReq.query().contains("voucherTypeId=" + VT_SALES_ID));
            assertTrue(listReq.query().contains("voucherCategory=SALES"));
            assertTrue(listReq.query().contains("ledgerId=" + LEDGER_PARTY_ID));
            assertTrue(listReq.query().contains("status=POSTED"));
            assertTrue(listReq.query().contains("includePostDated=true"));

            // 2. cancelVoucher with If-Match & Idempotency-Key
            server.requests.clear();
            VersionedResponse<VoucherDto> cancelled = api.cancelVoucher(
                COMPANY_ID, VCH_EXISTING_ID, "Duplicate entry", "\"v3\"", UUID.randomUUID()
            ).join();
            assertEquals("CANCELLED", cancelled.body().status());
            assertEquals("\"v3\"", server.findRequests("POST", "/cancel").get(0).ifMatch());

            // 3. deleteVoucher with If-Match & Idempotency-Key (204 No Content)
            server.requests.clear();
            api.deleteVoucher(COMPANY_ID, VCH_DRAFT_DELETABLE_ID, "\"v1\"", UUID.randomUUID()).join();
            CapturedRequest delReq = server.findRequests("DELETE", "/vouchers/" + VCH_DRAFT_DELETABLE_ID).get(0);
            assertEquals("\"v1\"", delReq.ifMatch());
            assertNotNull(delReq.idempotencyKey());

            // 4. rejectVoucher with If-Match & RejectVoucherCommand
            server.requests.clear();
            VersionedResponse<VoucherDto> rejected = api.rejectVoucher(
                COMPANY_ID, VCH_APPROVAL_PEER_1_ID, new RejectVoucherCommand("Wrong HSN"), "\"v1\"", UUID.randomUUID()
            ).join();
            assertEquals("REJECTED", rejected.body().status());
            assertEquals("Wrong HSN", server.findRequests("POST", "/reject").get(0).jsonBody().path("reason").asText());

            // 5. listUnusedVoucherNumbers
            List<UnusedVoucherNumberDto> unused = api.listUnusedVoucherNumbers(COMPANY_ID, VT_DEBIT_NOTE_ID, "Debit Note").join();
            assertEquals(1, unused.size());
            assertEquals("DN/26-27/0004", unused.get(0).voucherNumber());

            // 6. getNextVoucherNumberTyped with gstRegistrationId
            server.requests.clear();
            NextVoucherNumberDto next = api.getNextVoucherNumberTyped(
                COMPANY_ID, VT_SALES_ID, "Sales", LocalDate.of(2026, 4, 15), GST_REG_TN_ID
            ).join();
            assertEquals("SLS/26-27/0042", next.effectivePreviewNumber());
            assertTrue(server.findRequests("GET", "/vouchers/next-number").get(0).query().contains("gstRegistrationId=" + GST_REG_TN_ID));

            // 7. computeGstPreview typed
            UpsertVoucherCommand previewCmd = new UpsertVoucherCommand(
                VT_SALES_ID, "Sales", "SLS-1", LocalDate.of(2026, 4, 15), "ITEM_INVOICE", "NORMAL", "POST",
                "INR", BigDecimal.ONE, "Preview", null,
                List.of(
                    new VoucherLineCommand(LEDGER_PARTY_ID, "DR", new BigDecimal("10000.00"), "Party"),
                    new VoucherLineCommand(LEDGER_SALES_ID, "CR", new BigDecimal("10000.00"), "Sales")
                )
            );
            GstComputePreviewDto preview = api.computeGstPreview(COMPANY_ID, previewCmd, UUID.randomUUID()).join().body();
            assertEquals(new BigDecimal("1800.00"), preview.totalTax());
            assertEquals(2, preview.suggestedTaxLines().size());
        }
    }

    // =========================================================================
    // GAP-W3-SWG-009: Shortcut Registry Contextual Bindings & Zero Collisions
    // =========================================================================

    @Test
    void gap009_shortcutRegistryContextualBindingsZeroShellCollisionsAndAdmittedModalCommands() throws Exception {
        try (MockWave3Server server = new MockWave3Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            DesktopCommandRegistry registry = frame.commandRegistry();
            JComponent shell = frame.shellContentPanel();

            // 1. Ctrl+O bound on audit.editLog, Ctrl+Alt+U on voucher.unusedNumbers, Alt+Shift+U on grid.restoreLine
            assertEquals(KeyStroke.getKeyStroke("ctrl O"), registry.commands().get("audit.editLog").qualifiedAlternativeBinding());
            assertEquals(KeyStroke.getKeyStroke("ctrl alt U"), registry.commands().get("voucher.unusedNumbers").primaryBinding());
            assertEquals(KeyStroke.getKeyStroke("alt shift U"), registry.commands().get("grid.restoreLine").qualifiedAlternativeBinding());
            assertTrue(registry.commands().containsKey("daybook.filterType"));
            assertTrue(registry.commands().containsKey("approval.reject"));
            assertTrue(registry.commands().containsKey("approval.post"));

            // 2. Contextual alias metadata complete
            Map<String, List<KeyStroke>> aliases = registry.contextualAliasBindings();
            assertTrue(aliases.containsKey("audit.editLog"));
            assertTrue(aliases.containsKey("shell.calculator"));
            assertTrue(aliases.containsKey("voucher.repeatNarration"));
            assertTrue(aliases.containsKey("voucher.toggleOptional"));
            assertTrue(aliases.containsKey("daybook.filterType"));
            assertTrue(aliases.containsKey("approval.reject"));
            assertTrue(aliases.containsKey("approval.post"));

            // 3. ZERO shell-scope chord collisions!
            Set<String> boundShellCommands = new LinkedHashSet<>();
            InputMap im = shell.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
            for (KeyStroke ks : im.allKeys()) {
                Object cmd = im.get(ks);
                if (cmd != null) {
                    boundShellCommands.add(String.valueOf(cmd));
                }
            }
            assertTrue(registry.findChordCollisionsInScope(boundShellCommands).isEmpty(),
                "Wave 3 shortcut additions must maintain zero shell chord collisions");

            // 4. Contextual Alt+N opens Calculator in Voucher Entry, while adding comparative column in Trial Balance
            frame.selectVoucherType("Sales");
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_N, InputEvent.ALT_DOWN_MASK));
            assertTrue(frame.statusBannerLabel().getText().contains("Calculator"),
                "Alt+N must trigger Calculator outside comparative reports");

            frame.showView(MoneyCraftDesktopFrame.VIEW_TRIAL_BALANCE);
            int colsBefore = frame.comparativeColumnCount();
            fireKeyStroke(shell, KeyStroke.getKeyStroke(KeyEvent.VK_N, InputEvent.ALT_DOWN_MASK));
            assertEquals(colsBefore + 4, frame.comparativeColumnCount());
        }
    }

    // =========================================================================
    // GAP-W3-SWG-010: Live Voucher Types Hydration, Manual Numbering, Dirty Guard
    // =========================================================================

    @Test
    void gap010_liveVoucherTypesHydrationCustomTypesNextNumberManualOverrideAndDirtyGuard() throws Exception {
        try (MockWave3Server server = new MockWave3Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            VoucherEntryPanel vep = frame.voucherEntryPanel();

            frame.selectVoucherType("Sales");
            awaitCondition(() -> vep.loadedVoucherTypes().size() >= 12, 3000);

            // 1. AUTOMATIC_RETAIN_NUMBERS -> voucher number field is read-only & receives preview
            awaitCondition(() -> "SLS/26-27/0042".equals(frame.voucherNumberField().getText()), 3000);
            assertFalse(frame.voucherNumberField().isEditable(),
                "AUTOMATIC_RETAIN_NUMBERS voucher type must keep voucherNumberField read-only");

            // 2. Custom MANUAL voucher type -> editable voucherNumberField!
            frame.selectVoucherType("Branch Transfer Manual");
            assertEquals("Branch Transfer Manual", frame.activeVoucherType());
            assertEquals(VT_MANUAL_CUSTOM_ID, vep.activeVoucherTypeDto().id());
            assertTrue(frame.voucherNumberField().isEditable(),
                "MANUAL numbering voucher type must make voucherNumberField editable");

            // 3. Dirty guard when switching voucher type -> Stay preserves type; Discard switches cleanly
            frame.setVoucherDraftDirty(true);
            frame.selectVoucherType("Purchase");
            assertEquals("editor.dirty", frame.commandRegistry().activeModalContextId().orElseThrow());
            assertEquals("Branch Transfer Manual", frame.activeVoucherType());

            // Press 't' (Stay) -> stays on Branch Transfer Manual
            pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_T, 't');
            assertTrue(frame.commandRegistry().activeModalContextId().isEmpty());
            assertEquals("Branch Transfer Manual", frame.activeVoucherType());

            // Try again -> press 'd' (Discard) -> switches to Purchase & clears dirty
            frame.selectVoucherType("Purchase");
            assertEquals("editor.dirty", frame.commandRegistry().activeModalContextId().orElseThrow());
            pressModalChar(frame, frame.commandRegistry().currentGeneration(), KeyEvent.VK_D, 'd');
            assertTrue(frame.commandRegistry().activeModalContextId().isEmpty());
            assertEquals("Purchase", frame.activeVoucherType());
            assertFalse(frame.isVoucherDraftDirty());
        }
    }

    // =========================================================================
    // Retry Round 1 Regression Proofs: DEFECT-W3-001, DEFECT-W3-003, DEFECT-W3-004
    // =========================================================================

    @Test
    void retryRound1_defects001_003_004_noMasterReloadStormCreditDebitFallbackAndBoundPanelCommands() throws Exception {
        try (MockWave3Server server = new MockWave3Server()) {
            MoneyCraftDesktopFrame frame = createConnectedFrame(server);
            VoucherEntryPanel vep = frame.voucherEntryPanel();
            DesktopCommandRegistry registry = frame.commandRegistry();

            // 1. DEFECT-W3-001: First voucher entry hydrates masters ONCE + exactly 1 next-number preview
            server.requests.clear();
            frame.selectVoucherType("Sales");
            awaitCondition(() -> vep.loadedLedgers().size() >= 6
                && vep.loadedVoucherTypes().size() >= 12
                && vep.loadedStockItems().size() >= 2
                && !server.findRequests("GET", "/vouchers/next-number").isEmpty(), 3000);
            assertEquals(1, server.findRequests("GET", "/ledgers").size(), "First entry should load ledgers once");
            assertEquals(1, server.findRequests("GET", "/voucher-types").size(), "First entry should load voucher-types once");
            assertEquals(1, server.findRequests("GET", "/vouchers/next-number").size(),
                "Must NOT fire duplicate next-number preview during initial load");

            // Switching through 5 more voucher types on the SAME company must fire ZERO master GETs & 1 next-number each
            server.requests.clear();
            for (String vt : List.of("Purchase", "Payment", "Receipt", "Contra", "Journal")) {
                frame.selectVoucherType(vt);
            }
            awaitCondition(() -> server.findRequests("GET", "/vouchers/next-number").size() == 5, 3000);
            assertTrue(server.findRequests("GET", "/ledgers").isEmpty(), "Must not reload /ledgers on type switch");
            assertTrue(server.findRequests("GET", "/voucher-types").isEmpty(), "Must not reload /voucher-types on type switch");
            assertTrue(server.findRequests("GET", "/stock-items").isEmpty(), "Must not reload /stock-items on type switch");
            assertTrue(server.findRequests("GET", "/godowns").isEmpty(), "Must not reload /godowns on type switch");
            assertTrue(server.findRequests("GET", "/cost-categories").isEmpty(), "Must not reload /cost-categories on type switch");
            assertTrue(server.findRequests("GET", "/gst/registrations").isEmpty(), "Must not reload /gst/registrations on type switch");
            assertTrue(server.findRequests("GET", "/price-lists").isEmpty(), "Must not reload /price-lists on type switch");
            assertTrue(server.findRequests("GET", "/boms").isEmpty(), "Must not reload /boms on type switch");
            assertEquals(5, server.findRequests("GET", "/vouchers/next-number").size(),
                "Exactly 1 next-number request per voucher type switch");

            // Invalidating cache (e.g. after inline master mutation / company switch) re-enables hydration cleanly
            frame.invalidateVoucherMastersCache();
            server.requests.clear();
            frame.showView(MoneyCraftDesktopFrame.VIEW_VOUCHER_ENTRY);
            awaitCondition(() -> server.findRequests("GET", "/ledgers").size() == 1, 3000);

            // 2. DEFECT-W3-003: CREDIT_NOTE falls back to defaultSalesLedgerId; DEBIT_NOTE falls back to defaultPurchaseLedgerId
            assertTrue(VoucherEntryPanel.isSalesSideCommercialCategory("SALES"));
            assertTrue(VoucherEntryPanel.isSalesSideCommercialCategory("CREDIT_NOTE"));
            assertFalse(VoucherEntryPanel.isSalesSideCommercialCategory("PURCHASE"));
            assertFalse(VoucherEntryPanel.isSalesSideCommercialCategory("DEBIT_NOTE"));

            // Credit Note (INWARD stock, Sales Return) with unset header accounting ledger -> defaultSalesLedgerId
            frame.selectVoucherType("Credit Note");
            vep.partyLedgerCombo().setSelectedById(LEDGER_PARTY_ID);
            vep.salesPurchaseLedgerCombo().clearSelectionSilently();
            vep.itemGridTableModel().setRowCount(0);
            vep.itemGridTableModel().addRow(new Object[]{
                "Industrial Widget", "Main Location", "2.000", "500.00", "Nos", "0.00", "0.00", "1000.00", "8471", "18.00"
            });
            UpsertVoucherCommand cnCmd = vep.buildUpsertVoucherCommand("POST", LocalDate.of(2026, 4, 15));
            assertEquals("INWARD", cnCmd.inventoryLines().get(0).movementDirection());
            assertEquals(LEDGER_SALES_ID, cnCmd.inventoryLines().get(0).accountingLedgerId(),
                "CREDIT_NOTE (Sales Return) must fall back to item.defaultSalesLedgerId()");

            // Debit Note (OUTWARD stock, Purchase Return) with unset header accounting ledger -> defaultPurchaseLedgerId
            frame.setVoucherDraftDirty(false);
            frame.selectVoucherType("Debit Note");
            vep.partyLedgerCombo().setSelectedById(LEDGER_PARTY_ID);
            vep.salesPurchaseLedgerCombo().clearSelectionSilently();
            vep.itemGridTableModel().setRowCount(0);
            vep.itemGridTableModel().addRow(new Object[]{
                "Industrial Widget", "Main Location", "2.000", "200.00", "Nos", "0.00", "0.00", "400.00", "8471", "18.00"
            });
            UpsertVoucherCommand dnCmd = vep.buildUpsertVoucherCommand("POST", LocalDate.of(2026, 4, 15));
            assertEquals("OUTWARD", dnCmd.inventoryLines().get(0).movementDirection());
            assertEquals(LEDGER_PURCHASE_ID, dnCmd.inventoryLines().get(0).accountingLedgerId(),
                "DEBIT_NOTE (Purchase Return) must fall back to item.defaultPurchaseLedgerId()");

            // 3. DEFECT-W3-004: Explicit handlers bound in DesktopCommandRegistry for daybook.filterType, approval.reject, approval.post
            assertTrue(registry.hasBoundHandler("daybook.filterType"));
            assertTrue(registry.hasBoundHandler("approval.reject"));
            assertTrue(registry.hasBoundHandler("approval.post"));
            assertNotNull(frame.shellContentPanel().getActionMap().get("daybook.filterType"));
            assertNotNull(frame.shellContentPanel().getActionMap().get("approval.reject"));
            assertNotNull(frame.shellContentPanel().getActionMap().get("approval.post"));

            // Trigger daybook.filterType directly through DesktopCommandRegistry while on Day Book
            frame.setVoucherDraftDirty(false);
            frame.showView(MoneyCraftDesktopFrame.VIEW_DAY_BOOK);
            assertTrue(registry.triggerBoundCommand("daybook.filterType"));
            assertEquals("report.filters", registry.activeModalContextId().orElseThrow());
            frame.closeModal("report.filters");

            // Trigger approval.reject & approval.post directly through DesktopCommandRegistry while on Approval Queue
            ReportsWorkbenchPanel rwp = frame.reportsWorkbenchPanel();
            long reloadBeforeGap009 = rwp.approvalQueueReloadEpoch();
            rwp.activateRoute("EXCEPTION:APPROVAL_QUEUE", () -> { });
            SwingUtilities.invokeAndWait(() -> frame.showView(MoneyCraftDesktopFrame.VIEW_REPORTS_EXPLORER));
            awaitCondition(() -> rwp.approvalQueueReloadEpoch() > reloadBeforeGap009
                && frame.reportsExplorerTableModel().getRowCount() == 4
                && rwp.reportTable().getRowCount() == 4, 8000);

            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(1, 1); // peer DRAFT voucher
                assertTrue(registry.triggerBoundCommand("approval.reject"));
                assertEquals("journal.approveConfirm", registry.activeModalContextId().orElseThrow());
                frame.closeModal("journal.approveConfirm");
            });

            SwingUtilities.invokeAndWait(() -> {
                rwp.reportTable().setRowSelectionInterval(3, 3); // APPROVED ready-to-post voucher
                server.requests.clear();
                assertTrue(registry.triggerBoundCommand("approval.post"));
            });
            awaitCondition(() -> !server.findRequests("POST", "/vouchers/" + VCH_APPROVED_READY_ID + "/post").isEmpty()
                && frame.commandRegistry().inFlightMutationCommandId().isEmpty(), 8000);
        }
    }

    // =========================================================================
    // Test Infrastructure & Loopback Wave 3 Mock Server
    // =========================================================================

    private MoneyCraftDesktopFrame createConnectedFrame(MockWave3Server server) {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        BrandSwingTheme theme = new BrandSwingTheme();
        DesktopCommandRegistry registry = new DesktopCommandRegistry();
        DesktopPreferencesManager prefs = new DesktopPreferencesManager(
            server.hostOrigin(),
            tempDir.resolve("prefs-" + UUID.randomUUID()),
            "mc-swing-default-en-gb",
            registry,
            () -> false
        );
        MoneyCraftDesktopFrame frame = new MoneyCraftDesktopFrame(
            theme,
            registry,
            new PrintAttemptLedger(tempDir.resolve("ledger-" + UUID.randomUUID() + ".enc"), key),
            new ScaleAndBarcodeCaptureManager(registry),
            prefs,
            new ContextualHelpCatalog(),
            new ContextEpochGuard(),
            null
        );
        AdmittedNativeIssuerProfile issuer = HostNativeIssuerFactory.forHostOrigin(server.hostOrigin(), true);
        InMemoryAccessTokenHolder tokenHolder = new InMemoryAccessTokenHolder();
        tokenHolder.storeInMemory(
            server.hostOrigin(),
            server.hostOrigin().toString(),
            issuer.clientId(),
            PRINCIPAL_CURRENT.toString(),
            "mc_nat_at_wave3_test",
            "distinct_id_token",
            Instant.now().plusSeconds(3600)
        );
        PlatformSecretStoreCredentialVault vault = new PlatformSecretStoreCredentialVault(
            server.hostOrigin(),
            issuer.clientId(),
            "wave3-test",
            tokenHolder,
            new PlatformSecretStoreCredentialVault.UnavailableOsSecretBackend(
                PlatformSecretStoreCredentialVault.PlatformKind.MACOS_KEYCHAIN
            ),
            true
        );
        NativePkceAuthClient authClient = new NativePkceAuthClient(vault, uri -> { });
        DesktopApiClient apiClient = new DesktopApiClient(
            DesktopClientConfig.loopbackTestConfig(server.hostOrigin()),
            () -> tokenHolder.accessTokenForOrigin(server.hostOrigin())
        );
        DesktopSessionCoordinator coordinator = new DesktopSessionCoordinator(
            apiClient,
            authClient,
            issuer,
            frame.epochGuard(),
            frame.preferencesManager(),
            frame.commandRegistry()
        );
        frame.attachSessionCoordinator(coordinator);
        coordinator.hydrateSessionFromCurrentTokenAsync().join();
        coordinator.selectCompany(new CompanyDto(
            COMPANY_ID, "100001", "Raster Labs Pvt Ltd", "Raster Labs Pvt Ltd", "IN", "33",
            "INR", "\u20B9", 2, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 1), 1L
        ), "\"v1\"");
        return frame;
    }

    private static void fireKeyStroke(JComponent container, KeyStroke ks) {
        InputMap im = container.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        Object key = im.get(ks);
        assertNotNull(key, "Expected InputMap binding for " + ks);
        Action action = container.getActionMap().get(key);
        assertNotNull(action, "Expected ActionMap entry for " + key);
        action.actionPerformed(new ActionEvent(container, ActionEvent.ACTION_PERFORMED, String.valueOf(key)));
    }

    private static void pressModalChar(MoneyCraftDesktopFrame frame, long gen, int keyCode, char ch) {
        KeyEvent pressed = new KeyEvent(
            frame.rootPane(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, keyCode, ch
        );
        assertTrue(frame.dispatchKeyToActiveModal(pressed, frame.rootPane(), false, gen));
        KeyEvent released = new KeyEvent(
            frame.rootPane(), KeyEvent.KEY_RELEASED, System.currentTimeMillis(), 0, keyCode, ch
        );
        frame.commandRegistry().processModalKeyEvent(released, frame.rootPane(), false, gen);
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
            Thread.sleep(20);
        }
        boolean[] finalCheck = new boolean[1];
        SwingUtilities.invokeAndWait(() -> finalCheck[0] = condition.getAsBoolean());
        assertTrue(finalCheck[0], "Condition not satisfied within " + effectiveTimeoutMs + "ms");
    }

    private record CapturedRequest(
        String method,
        String path,
        String query,
        String ifMatch,
        String idempotencyKey,
        String rawBody
    ) {
        JsonNode jsonBody() throws IOException {
            return MAPPER.readTree(rawBody == null || rawBody.isBlank() ? "{}" : rawBody);
        }
    }

    private static final class MockWave3Server implements AutoCloseable {
        private final HttpServer server;
        private final URI origin;
        private final CopyOnWriteArrayList<CapturedRequest> requests = new CopyOnWriteArrayList<>();
        private final AtomicInteger createdCounter = new AtomicInteger(100);
        private final AtomicBoolean protectDelete = new AtomicBoolean(true);

        private MockWave3Server() throws IOException {
            this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            this.origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            this.server.createContext("/api/v1", this::handle);
            this.server.start();
        }

        private URI hostOrigin() {
            return origin;
        }

        private List<CapturedRequest> findRequests(String method, String pathSubstring) {
            return requests.stream()
                .filter(r -> method.equalsIgnoreCase(r.method()) && r.path().contains(pathSubstring))
                .toList();
        }

        private void handle(HttpExchange ex) throws IOException {
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getPath();
            String query = ex.getRequestURI().getRawQuery() == null ? "" : ex.getRequestURI().getRawQuery();
            String ifMatch = ex.getRequestHeaders().getFirst("If-Match");
            String idemKey = ex.getRequestHeaders().getFirst("Idempotency-Key");
            String rawBody = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(new CapturedRequest(method, path, query, ifMatch, idemKey, rawBody));

            int status = 200;
            String etag = "\"v1\"";
            String body = "{}";

            if (path.endsWith("/me")) {
                body = """
                    {"principalId":"%s","displayName":"Current Operator","roles":["ADMIN"]}
                    """.formatted(PRINCIPAL_CURRENT);
            } else if (path.endsWith("/me/ui-preferences")) {
                body = """
                    {"schemaVersion":2,"preferences":{"appearanceMode":"LIGHT","textScalePct":100}}
                    """;
            } else if (path.endsWith("/companies")) {
                body = """
                    [{"id":"%s","code":"100001","legalName":"Raster Labs Pvt Ltd","mailingName":"Raster Labs Pvt Ltd",
                      "countryCode":"IN","stateCode":"33","baseCurrencyCode":"INR","currencySymbol":"\\u20B9",
                      "currencyScale":2,"financialYearFrom":"2026-04-01","booksBeginningFrom":"2026-04-01","versionNo":1}]
                    """.formatted(COMPANY_ID);
            } else if (path.endsWith("/voucher-types")) {
                body = voucherTypesJson();
            } else if (path.endsWith("/ledgers")) {
                body = ledgersPageJson();
            } else if (path.endsWith("/stock-items")) {
                body = stockItemsJson();
            } else if (path.endsWith("/godowns")) {
                body = godownsJson();
            } else if (path.endsWith("/cost-categories")) {
                body = costCategoriesJson();
            } else if (path.endsWith("/cost-centres")) {
                body = costCentresJson();
            } else if (path.endsWith("/gst/registrations")) {
                body = gstRegistrationsJson();
            } else if (path.endsWith("/price-lists") || path.endsWith("/boms")) {
                body = "[]";
            } else if (path.contains("/open-bills")) {
                body = """
                    [{"billName":"INV/26-27/0009","originalDate":"2026-03-20","dueDate":"2026-04-19",
                      "openingSide":"DR","originalAmount":"1000.00","pendingAmount":"400.00",
                      "overdueDays":0,"isOnAccount":false}]
                    """;
            } else if (path.contains("/batches")) {
                body = """
                    [
                      {"id":"60000000-0000-4000-8000-000000000001","stockItemId":"%s","godownId":"%s",
                       "godownName":"Main Location","batchName":"BATCH-A1","mfgDate":"2026-01-01",
                       "expiryDate":"2027-06-30","closingQty":"50.000","isExpired":false},
                      {"id":"60000000-0000-4000-8000-000000000002","stockItemId":"%s","godownId":"%s",
                       "godownName":"Chennai Depot","batchName":"BATCH-B2","mfgDate":"2026-02-01",
                       "expiryDate":"2027-12-31","closingQty":"40.000","isExpired":false}
                    ]
                    """.formatted(ITEM_PHARMA_BATCH_ID, GODOWN_MAIN_ID, ITEM_PHARMA_BATCH_ID, GODOWN_CHENNAI_ID);
            } else if (path.endsWith("/gst/compute-preview")) {
                body = """
                    {"supplyNature":"INTRA_STATE","detailedSupplyNature":"Sales Taxable",
                     "companyStateCode":"33","placeOfSupplyState":"33",
                     "totalAssessableValue":"10000.00","totalCgst":"900.00","totalSgst":"900.00",
                     "totalIgst":"0.00","totalCess":"0.00","totalTax":"1800.00",
                     "lineBreakups":[
                       {"lineNo":1,"description":"Industrial Widget","hsnSacCode":"8471","uqcCode":"NOS",
                        "billedQty":"10.000","rateSourceLevel":"STOCK_ITEM","gstRatePct":"18.00","cessRatePct":"0.00",
                        "commercialTaxableValue":"10000.00","apportionedExpenseValue":"0.00",
                        "isDeemedMrpValuation":false,"assessableValue":"10000.00",
                        "cgstAmount":"900.00","sgstAmount":"900.00","sgstUtgstAmount":"900.00",
                        "igstAmount":"0.00","cessAmount":"0.00","totalTaxAmount":"1800.00"}
                     ],
                     "slabTotals":[
                       {"gstRatePct":"18.00","assessableValue":"10000.00","cgstAmount":"900.00",
                        "sgstAmount":"900.00","sgstUtgstAmount":"900.00","igstAmount":"0.00",
                        "cessAmount":"0.00","totalTaxAmount":"1800.00"}
                     ],
                     "suggestedTaxLines":[
                       {"dutyHead":"CGST","ledgerId":"%s","ledgerName":"Output CGST 9%%","side":"CR","ratePct":"9.00","amount":"900.00"},
                       {"dutyHead":"SGST","ledgerId":"%s","ledgerName":"Output SGST 9%%","side":"CR","ratePct":"9.00","amount":"900.00"}
                     ]}
                    """.formatted(LEDGER_CGST_ID, LEDGER_SGST_ID);
            } else if (path.endsWith("/vouchers/next-number")) {
                body = """
                    {"voucherTypeId":"%s","voucherTypeName":"Sales","numberingMethod":"AUTOMATIC_RETAIN_NUMBERS",
                     "nextVoucherNumber":"SLS/26-27/0042","expectedVoucherNumber":"SLS/26-27/0042",
                     "nextSeqNo":42,"manualRequired":false,"automatic":true}
                    """.formatted(VT_SALES_ID);
            } else if (path.endsWith("/vouchers/unused-numbers")) {
                body = """
                    [{"id":"70000000-0000-4000-8000-000000000001","voucherTypeId":"%s",
                      "voucherNumber":"DN/26-27/0004","releasedAt":"2026-04-12T10:00:00Z","reason":"Deleted draft"}]
                    """.formatted(VT_DEBIT_NOTE_ID);
            } else if (path.endsWith("/vouchers/last-narration")) {
                body = """
                    {"found":true,"voucherTypeName":"Debit Note","narration":"Being rate difference debit note"}
                    """;
            } else if (path.endsWith("/vouchers/adjacent")) {
                body = """
                    {"found":true,"direction":"PREV","voucher":%s}
                    """.formatted(voucherDetailJson(VCH_PREV_ID, VT_JOURNAL_ID, "Journal", "JOURNAL",
                    "JV/26-27/0007", "POSTED", "DOUBLE_ENTRY", "Prior journal loaded via PageUp", 2L));
            } else if (path.endsWith("/vouchers") && "GET".equals(method)) {
                body = listVouchersResponseJson(query);
            } else if (path.endsWith("/vouchers") && "POST".equals(method)) {
                JsonNode reqNode = MAPPER.readTree(rawBody);
                String act = reqNode.path("action").asText("POST");
                String st = "SAVE_DRAFT".equals(act) ? "DRAFT" : "POSTED";
                String num = "VCH/26-27/" + createdCounter.incrementAndGet();
                body = voucherDetailJson(UUID.randomUUID(), VT_JOURNAL_ID,
                    reqNode.path("voucherTypeName").asText("Journal"), "JOURNAL",
                    num, st, reqNode.path("persistedView").asText("AS_VOUCHER"),
                    reqNode.path("narration").asText(""), 1L);
                etag = "\"v1\"";
            } else if (path.endsWith("/cancel") && "POST".equals(method)) {
                body = voucherDetailJson(VCH_EXISTING_ID, VT_SALES_ID, "Sales", "SALES",
                    "SLS-0001", "CANCELLED", "ITEM_INVOICE", "(Cancelled)", 4L);
                etag = "\"v4\"";
            } else if (path.endsWith("/approve") && "POST".equals(method)) {
                JsonNode reqNode = MAPPER.readTree(rawBody);
                boolean postImm = reqNode.path("postImmediately").asBoolean(false);
                UUID id = extractVoucherIdFromPath(path);
                body = voucherDetailJson(id, VT_JOURNAL_ID, "Journal", "JOURNAL",
                    "JV-APP", postImm ? "POSTED" : "APPROVED", "AS_VOUCHER", "Approved", 2L);
                etag = "\"v2\"";
            } else if (path.endsWith("/reject") && "POST".equals(method)) {
                UUID id = extractVoucherIdFromPath(path);
                body = voucherDetailJson(id, VT_JOURNAL_ID, "Journal", "JOURNAL",
                    "JV-REJ", "REJECTED", "AS_VOUCHER", "Rejected", 2L);
                etag = "\"v2\"";
            } else if (path.endsWith("/post") && "POST".equals(method)) {
                UUID id = extractVoucherIdFromPath(path);
                body = voucherDetailJson(id, VT_JOURNAL_ID, "Journal", "JOURNAL",
                    "JV-POST", "POSTED", "AS_VOUCHER", "Posted", 3L);
                etag = "\"v3\"";
            } else if (path.contains("/vouchers/") && "DELETE".equals(method)) {
                if (path.endsWith("/" + VCH_PROTECTED_ID) && protectDelete.get()) {
                    status = 409;
                    body = """
                        {"type":"about:blank","title":"Voucher delete protected","status":409,
                         "errorCode":"MC-ACC-VOUCHER-DELETE-PROTECTED",
                         "detail":"Posted voucher cannot be deleted when MCA Edit Log is enforced."}
                        """;
                } else {
                    status = 204;
                    body = "";
                }
            } else if (path.contains("/vouchers/") && "PUT".equals(method)) {
                UUID id = extractVoucherIdFromPath(path);
                body = voucherDetailJson(id, VT_SALES_ID, "Sales", "SALES",
                    "SLS-0001", "POSTED", "ITEM_INVOICE", "Amended", 4L);
                etag = "\"v4\"";
            } else if (path.contains("/vouchers/") && "GET".equals(method)) {
                UUID id = extractVoucherIdFromPath(path);
                body = voucherDetailJson(id, VT_SALES_ID, "Sales", "SALES",
                    "SLS-0001", "POSTED", "ITEM_INVOICE", "Existing Sales Invoice", 3L);
                etag = "\"v3\"";
            } else if (path.contains("/edit-log/VOUCHER/")) {
                body = """
                    [{"versionNo":1,"alterId":1,"actionType":"CREATE","actorName":"Admin",
                      "createdAt":"2026-04-10T10:00:00Z","reason":"Initial post",
                      "snapshotJson":{"voucherNumber":"SLS-0001","status":"POSTED"}}]
                    """;
            } else if (path.contains("/reports/account-books")) {
                body = """
                    {"bookType":"SALES_REGISTER","fromDate":"2026-04-01","toDate":"2027-03-31",
                     "totalDebit":"45000.00","totalCredit":"45000.00",
                     "voucherRows":[
                       {"voucherId":"%s","voucherDate":"2026-04-10","voucherNumber":"SLS-101","voucherTypeName":"Sales",
                        "particulars":"Acme Traders","debitAmount":"15000.00","creditAmount":"0.00","narration":"Inv 1"},
                       {"voucherId":"%s","voucherDate":"2026-04-12","voucherNumber":"SLS-102","voucherTypeName":"Sales",
                        "particulars":"Acme Traders","debitAmount":"10000.00","creditAmount":"0.00","narration":"Inv 2"},
                       {"voucherId":"%s","voucherDate":"2026-04-15","voucherNumber":"SLS-103","voucherTypeName":"Sales",
                        "particulars":"Acme Traders","debitAmount":"20000.00","creditAmount":"0.00","narration":"Inv 3"}
                     ]}
                    """.formatted(VCH_EXISTING_ID, UUID.randomUUID(), UUID.randomUUID());
            } else if (path.contains("/reports/exceptions")) {
                body = """
                    {"exceptionType":"OPTIONAL_VOUCHERS","fromDate":"2026-04-01","toDate":"2027-03-31",
                     "totalCount":3,"totalAmount":"30000.00","rows":[
                       {"entityId":"%s","entityName":"OPT-01","reference":"2026-04-10","category":"Sales","detail":"Draft quote 1","amount":"10000.00"},
                       {"entityId":"%s","entityName":"OPT-02","reference":"2026-04-11","category":"Sales","detail":"Draft quote 2","amount":"10000.00"},
                       {"entityId":"%s","entityName":"OPT-03","reference":"2026-04-12","category":"Sales","detail":"Draft quote 3","amount":"10000.00"}
                     ]}
                    """.formatted(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
            }

            ex.getResponseHeaders().set("Content-Type", status >= 400 ? "application/problem+json" : "application/json");
            ex.getResponseHeaders().set("ETag", etag);
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            if (status == 204) {
                ex.sendResponseHeaders(204, -1);
            } else {
                ex.sendResponseHeaders(status, bytes.length);
                try (OutputStream os = ex.getResponseBody()) {
                    os.write(bytes);
                }
            }
            ex.close();
        }

        private static UUID extractVoucherIdFromPath(String path) {
            String[] segs = path.split("/");
            for (int i = 0; i < segs.length; i++) {
                if ("vouchers".equals(segs[i]) && i + 1 < segs.length) {
                    try {
                        return UUID.fromString(segs[i + 1]);
                    } catch (IllegalArgumentException ignored) {
                        return VCH_EXISTING_ID;
                    }
                }
            }
            return VCH_EXISTING_ID;
        }

        private static String voucherTypesJson() {
            return """
                [
                  {"id":"%s","name":"Sales","abbreviation":"Sale","category":"SALES","isSystemType":true,"active":true,"defaultEntryMode":"ITEM_INVOICE","numberingMethod":"AUTOMATIC_RETAIN_NUMBERS","approvalPolicy":"SINGLE_STEP","shortcutKey":"F8","versionNo":1},
                  {"id":"%s","name":"Purchase","abbreviation":"Purc","category":"PURCHASE","isSystemType":true,"active":true,"defaultEntryMode":"ITEM_INVOICE","numberingMethod":"AUTOMATIC_RETAIN_NUMBERS","approvalPolicy":"SINGLE_STEP","shortcutKey":"F9","versionNo":1},
                  {"id":"%s","name":"Payment","abbreviation":"Pymt","category":"PAYMENT","isSystemType":true,"active":true,"defaultEntryMode":"SINGLE_ENTRY","numberingMethod":"AUTOMATIC_RETAIN_NUMBERS","approvalPolicy":"SINGLE_STEP","shortcutKey":"F5","versionNo":1},
                  {"id":"%s","name":"Receipt","abbreviation":"Rcpt","category":"RECEIPT","isSystemType":true,"active":true,"defaultEntryMode":"SINGLE_ENTRY","numberingMethod":"AUTOMATIC_RETAIN_NUMBERS","approvalPolicy":"SINGLE_STEP","shortcutKey":"F6","versionNo":1},
                  {"id":"%s","name":"Contra","abbreviation":"Ctra","category":"CONTRA","isSystemType":true,"active":true,"defaultEntryMode":"SINGLE_ENTRY","numberingMethod":"AUTOMATIC_RETAIN_NUMBERS","approvalPolicy":"SINGLE_STEP","shortcutKey":"F4","versionNo":1},
                  {"id":"%s","name":"Journal","abbreviation":"Jrnl","category":"JOURNAL","isSystemType":true,"active":true,"defaultEntryMode":"DOUBLE_ENTRY","numberingMethod":"AUTOMATIC_RETAIN_NUMBERS","approvalPolicy":"FOUR_EYES","shortcutKey":"F7","versionNo":1},
                  {"id":"%s","name":"Debit Note","abbreviation":"DNote","category":"DEBIT_NOTE","isSystemType":true,"active":true,"defaultEntryMode":"ITEM_INVOICE","numberingMethod":"AUTOMATIC_RETAIN_NUMBERS","approvalPolicy":"SINGLE_STEP","shortcutKey":"Alt+F5","versionNo":1},
                  {"id":"%s","name":"Credit Note","abbreviation":"CNote","category":"CREDIT_NOTE","isSystemType":true,"active":true,"defaultEntryMode":"ITEM_INVOICE","numberingMethod":"AUTOMATIC_RETAIN_NUMBERS","approvalPolicy":"SINGLE_STEP","shortcutKey":"Alt+F6","versionNo":1},
                  {"id":"%s","name":"Stock Journal","abbreviation":"StkJrnl","category":"STOCK_JOURNAL","isSystemType":true,"active":true,"defaultEntryMode":"ITEM_INVOICE","numberingMethod":"AUTOMATIC_RETAIN_NUMBERS","approvalPolicy":"SINGLE_STEP","shortcutKey":"Alt+F7","versionNo":1},
                  {"id":"%s","name":"Reversing Journal","abbreviation":"RevJrnl","category":"REVERSING_JOURNAL","isSystemType":true,"active":true,"defaultEntryMode":"AS_VOUCHER","numberingMethod":"AUTOMATIC_RETAIN_NUMBERS","approvalPolicy":"SINGLE_STEP","shortcutKey":"F10","versionNo":1},
                  {"id":"%s","name":"Export Tax Invoice","abbreviation":"ExpInv","category":"SALES","isSystemType":false,"active":true,"defaultEntryMode":"ITEM_INVOICE","numberingMethod":"AUTOMATIC_MANUAL_OVERRIDE","approvalPolicy":"SINGLE_STEP","shortcutKey":null,"versionNo":1},
                  {"id":"%s","name":"Legacy Inactive Memo","abbreviation":"OldMemo","category":"MEMORANDUM","isSystemType":false,"active":false,"defaultEntryMode":"AS_VOUCHER","numberingMethod":"MANUAL","approvalPolicy":"SINGLE_STEP","shortcutKey":null,"versionNo":1},
                  {"id":"%s","name":"Branch Transfer Manual","abbreviation":"BrTrf","category":"SALES","isSystemType":false,"active":true,"defaultEntryMode":"ITEM_INVOICE","numberingMethod":"MANUAL","approvalPolicy":"SINGLE_STEP","shortcutKey":null,"versionNo":1}
                ]
                """.formatted(
                VT_SALES_ID, VT_PURCHASE_ID, VT_PAYMENT_ID, VT_RECEIPT_ID, VT_CONTRA_ID,
                VT_JOURNAL_ID, VT_DEBIT_NOTE_ID, VT_CREDIT_NOTE_ID, VT_STOCK_JOURNAL_ID,
                VT_REVERSING_ID, VT_CUSTOM_EXPORT_ID, VT_INACTIVE_MEMO_ID, VT_MANUAL_CUSTOM_ID
            );
        }

        private static String ledgersPageJson() {
            return """
                {"items":[
                  {"id":"%s","name":"Cash","groupName":"Cash-in-Hand","openingBalance":"50000.00","openingSide":"DR","billWiseEnabled":false,"costCentreEnabled":false,"versionNo":1},
                  {"id":"%s","name":"HDFC Current A/c","groupName":"Bank Accounts","openingBalance":"250000.00","openingSide":"DR","billWiseEnabled":false,"costCentreEnabled":false,"versionNo":1},
                  {"id":"%s","name":"Acme Traders","groupName":"Sundry Debtors","openingBalance":"12000.00","openingSide":"DR","billWiseEnabled":true,"costCentreEnabled":false,"gstin":"33AABCU9603R1ZM","stateCode":"33","versionNo":1},
                  {"id":"%s","name":"Sales Account","groupName":"Sales Accounts","openingBalance":"0.00","openingSide":"CR","billWiseEnabled":false,"costCentreEnabled":true,"versionNo":1},
                  {"id":"%s","name":"Purchase Account","groupName":"Purchase Accounts","openingBalance":"0.00","openingSide":"DR","billWiseEnabled":false,"costCentreEnabled":true,"versionNo":1},
                  {"id":"%s","name":"Office Rent","groupName":"Indirect Expenses","openingBalance":"0.00","openingSide":"DR","billWiseEnabled":false,"costCentreEnabled":true,"versionNo":1},
                  {"id":"%s","name":"Output CGST 9%%","groupName":"Duties & Taxes","openingBalance":"0.00","openingSide":"CR","billWiseEnabled":false,"costCentreEnabled":false,"taxType":"GST","taxDutyHead":"CGST","gstRatePct":"9.00","versionNo":1},
                  {"id":"%s","name":"Output SGST 9%%","groupName":"Duties & Taxes","openingBalance":"0.00","openingSide":"CR","billWiseEnabled":false,"costCentreEnabled":false,"taxType":"GST","taxDutyHead":"SGST","gstRatePct":"9.00","versionNo":1}
                ],"nextCursor":null,"hasMore":false}
                """.formatted(
                LEDGER_CASH_ID, LEDGER_HDFC_ID, LEDGER_PARTY_ID, LEDGER_SALES_ID,
                LEDGER_PURCHASE_ID, LEDGER_RENT_ID, LEDGER_CGST_ID, LEDGER_SGST_ID
            );
        }

        private static String stockItemsJson() {
            return """
                [
                  {"id":"%s","name":"Industrial Widget","baseUomId":"%s","baseUomSymbol":"Nos","alternateUomId":null,
                   "maintainInBatches":false,"trackMfgDate":false,"trackExpiryDate":false,
                   "defaultSalesLedgerId":"%s","defaultPurchaseLedgerId":"%s",
                   "standardCost":"200.00","standardSellingPrice":"500.00","isActive":true,"versionNo":1},
                  {"id":"%s","name":"Paracetamol 500mg","baseUomId":"%s","baseUomSymbol":"Nos","alternateUomId":"%s","alternateUomSymbol":"Box",
                   "maintainInBatches":true,"trackMfgDate":true,"trackExpiryDate":true,
                   "defaultSalesLedgerId":"%s","defaultPurchaseLedgerId":"%s",
                   "standardCost":"50.00","standardSellingPrice":"100.00","isActive":true,"versionNo":1}
                ]
                """.formatted(
                ITEM_WIDGET_ID, UOM_NOS_ID, LEDGER_SALES_ID, LEDGER_PURCHASE_ID,
                ITEM_PHARMA_BATCH_ID, UOM_NOS_ID, UOM_BOX_ID, LEDGER_SALES_ID, LEDGER_PURCHASE_ID
            );
        }

        private static String godownsJson() {
            return """
                [
                  {"id":"%s","name":"Main Location","isSystemGodown":true,"isActive":true,"versionNo":1},
                  {"id":"%s","name":"Chennai Depot","isSystemGodown":false,"isActive":true,"versionNo":1}
                ]
                """.formatted(GODOWN_MAIN_ID, GODOWN_CHENNAI_ID);
        }

        private static String costCategoriesJson() {
            return """
                [
                  {"id":"%s","name":"Branch","isActive":true,"versionNo":1},
                  {"id":"%s","name":"Department","isActive":true,"versionNo":1}
                ]
                """.formatted(COST_CAT_BRANCH_ID, COST_CAT_DEPT_ID);
        }

        private static String costCentresJson() {
            return """
                [
                  {"id":"%s","name":"Chennai","categoryId":"%s","categoryName":"Branch","isActive":true,"versionNo":1},
                  {"id":"%s","name":"Mumbai","categoryId":"%s","categoryName":"Branch","isActive":true,"versionNo":1},
                  {"id":"%s","name":"Engineering","categoryId":"%s","categoryName":"Department","isActive":true,"versionNo":1},
                  {"id":"%s","name":"Operations","categoryId":"%s","categoryName":"Department","isActive":true,"versionNo":1}
                ]
                """.formatted(
                CC_CHENNAI_ID, COST_CAT_BRANCH_ID,
                CC_MUMBAI_ID, COST_CAT_BRANCH_ID,
                CC_ENG_ID, COST_CAT_DEPT_ID,
                CC_OPS_ID, COST_CAT_DEPT_ID
            );
        }

        private static String gstRegistrationsJson() {
            return """
                [
                  {"id":"%s","registrationName":"TN Primary GSTIN","gstin":"33AABCU9603R1ZM",
                   "stateCode":"33","registrationType":"REGULAR","isDefault":true,"isActive":true,"versionNo":1}
                ]
                """.formatted(GST_REG_TN_ID);
        }

        private static String listVouchersResponseJson(String query) {
            if (query.contains("status=DRAFT")) {
                return """
                    {"items":[
                      {"id":"%s","voucherDate":"2026-04-14","voucherTypeId":"%s","voucherTypeName":"Journal","voucherTypeCategory":"JOURNAL",
                       "voucherNumber":"JV-SELF-01","status":"DRAFT","postingNature":"NORMAL","persistedView":"DOUBLE_ENTRY",
                       "primaryParticulars":"Self Entry","totalDebit":"5000.00","totalCredit":"5000.00","narration":"Self created",
                       "versionNo":1,"createdBy":"%s","createdByName":"Current Operator","approvalPolicy":"FOUR_EYES","isPostDated":false},
                      {"id":"%s","voucherDate":"2026-04-15","voucherTypeId":"%s","voucherTypeName":"Journal","voucherTypeCategory":"JOURNAL",
                       "voucherNumber":"JV-PEER-01","status":"DRAFT","postingNature":"NORMAL","persistedView":"DOUBLE_ENTRY",
                       "primaryParticulars":"Peer Entry 1","totalDebit":"12000.00","totalCredit":"12000.00","narration":"Peer draft 1",
                       "versionNo":1,"createdBy":"%s","createdByName":"Maker Alice","approvalPolicy":"FOUR_EYES","isPostDated":false},
                      {"id":"%s","voucherDate":"2026-04-16","voucherTypeId":"%s","voucherTypeName":"Journal","voucherTypeCategory":"JOURNAL",
                       "voucherNumber":"JV-PEER-02","status":"DRAFT","postingNature":"NORMAL","persistedView":"DOUBLE_ENTRY",
                       "primaryParticulars":"Peer Entry 2","totalDebit":"18000.00","totalCredit":"18000.00","narration":"Peer draft 2",
                       "versionNo":1,"createdBy":"%s","createdByName":"Maker Alice","approvalPolicy":"FOUR_EYES","isPostDated":false}
                    ],"nextCursor":null,"hasMore":false}
                    """.formatted(
                    VCH_APPROVAL_SELF_ID, VT_JOURNAL_ID, PRINCIPAL_CURRENT,
                    VCH_APPROVAL_PEER_1_ID, VT_JOURNAL_ID, PRINCIPAL_OTHER_MAKER,
                    VCH_APPROVAL_PEER_2_ID, VT_JOURNAL_ID, PRINCIPAL_OTHER_MAKER
                );
            }
            if (query.contains("status=APPROVED")) {
                return """
                    {"items":[
                      {"id":"%s","voucherDate":"2026-04-17","voucherTypeId":"%s","voucherTypeName":"Journal","voucherTypeCategory":"JOURNAL",
                       "voucherNumber":"JV-APPR-01","status":"APPROVED","postingNature":"NORMAL","persistedView":"DOUBLE_ENTRY",
                       "primaryParticulars":"Ready to Post","totalDebit":"25000.00","totalCredit":"25000.00","narration":"Approved ready",
                       "versionNo":2,"createdBy":"%s","createdByName":"Maker Alice","approvalPolicy":"FOUR_EYES","isPostDated":false}
                    ],"nextCursor":null,"hasMore":false}
                    """.formatted(VCH_APPROVED_READY_ID, VT_JOURNAL_ID, PRINCIPAL_OTHER_MAKER);
            }
            // Unsorted Day Book response (includes POSTED, DRAFT, CANCELLED, OPTIONAL, POST-DATED + lineBreakups)
            return """
                {"items":[
                  {"id":"%s","voucherDate":"2026-04-18","voucherTypeId":"%s","voucherTypeName":"Sales","voucherTypeCategory":"SALES",
                   "voucherNumber":"SLS-0003","status":"POSTED","postingNature":"NORMAL","persistedView":"ITEM_INVOICE",
                   "primaryParticulars":"Acme Traders","totalDebit":"9000.00","totalCredit":"9000.00","narration":"Future dated",
                   "versionNo":1,"isPostDated":true},
                  {"id":"%s","voucherDate":"2026-04-12","voucherTypeId":"%s","voucherTypeName":"Sales","voucherTypeCategory":"SALES",
                   "voucherNumber":"SLS-0002","status":"CANCELLED","postingNature":"NORMAL","persistedView":"ITEM_INVOICE",
                   "primaryParticulars":"(Cancelled)","totalDebit":"7000.00","totalCredit":"7000.00","narration":"Void",
                   "versionNo":2,"isPostDated":false},
                  {"id":"%s","voucherDate":"2026-04-15","voucherTypeId":"%s","voucherTypeName":"Journal","voucherTypeCategory":"JOURNAL",
                   "voucherNumber":"JV-0001","status":"DRAFT","postingNature":"OPTIONAL","persistedView":"DOUBLE_ENTRY",
                   "primaryParticulars":"Office Rent","totalDebit":"4000.00","totalCredit":"4000.00","narration":"Optional memo",
                   "versionNo":1,"isPostDated":false},
                  {"id":"%s","voucherDate":"2026-04-12","voucherTypeId":"%s","voucherTypeName":"Payment","voucherTypeCategory":"PAYMENT",
                   "voucherNumber":"PAY-0002","status":"DRAFT","postingNature":"NORMAL","persistedView":"SINGLE_ENTRY",
                   "primaryParticulars":"Office Rent","totalDebit":"5000.00","totalCredit":"5000.00","narration":"Deletable draft",
                   "versionNo":1,"isPostDated":false},
                  {"id":"%s","voucherDate":"2026-04-10","voucherTypeId":"%s","voucherTypeName":"Sales","voucherTypeCategory":"SALES",
                   "voucherNumber":"SLS-0001","status":"POSTED","postingNature":"NORMAL","persistedView":"ITEM_INVOICE",
                   "primaryParticulars":"Acme Traders","totalDebit":"15000.00","totalCredit":"15000.00","narration":"Invoice 1",
                   "versionNo":3,"isPostDated":false,
                   "lineBreakups":[
                     {"lineNo":1,"ledgerName":"Acme Traders","side":"DR","amount":"15000.00"},
                     {"lineNo":2,"ledgerName":"Sales Account","side":"CR","amount":"15000.00"}
                   ]}
                ],"nextCursor":null,"hasMore":false}
                """.formatted(
                UUID.randomUUID(), VT_SALES_ID,
                VCH_PROTECTED_ID, VT_SALES_ID,
                UUID.randomUUID(), VT_JOURNAL_ID,
                VCH_DRAFT_DELETABLE_ID, VT_PAYMENT_ID,
                VCH_EXISTING_ID, VT_SALES_ID
            );
        }

        private static String voucherDetailJson(
            UUID id,
            UUID vtId,
            String vtName,
            String vtCat,
            String number,
            String status,
            String view,
            String narration,
            long versionNo
        ) {
            return """
                {"id":"%s","companyId":"%s","voucherTypeId":"%s","voucherTypeName":"%s",
                 "voucherTypeCategory":"%s","voucherNumber":"%s","voucherDate":"2026-04-10",
                 "effectiveDate":"2026-04-10","persistedView":"%s","postingNature":"NORMAL",
                 "status":"%s","partyLedgerId":"%s","partyLedgerName":"Acme Traders",
                 "accountingLedgerId":"%s","accountingLedgerName":"Sales Account",
                 "placeOfSupplyState":"33","companyGstinId":"%s","currencyCode":"INR",
                 "exchangeRate":"1.000000","totalDebit":"15000.00","totalCredit":"15000.00",
                 "narration":"%s","versionNo":%d,"isPostDated":false,
                 "lines":[
                   {"id":"%s","lineNo":1,"lineRole":"PARTY","ledgerId":"%s","ledgerName":"Acme Traders","side":"DR","amount":"15000.00"},
                   {"id":"%s","lineNo":2,"lineRole":"ACCOUNTING","ledgerId":"%s","ledgerName":"Sales Account","side":"CR","amount":"15000.00"}
                 ],"inventoryLines":[]}
                """.formatted(
                id, COMPANY_ID, vtId, vtName, vtCat, number, view, status,
                LEDGER_PARTY_ID, LEDGER_SALES_ID, GST_REG_TN_ID, narration, versionNo,
                UUID.randomUUID(), LEDGER_PARTY_ID,
                UUID.randomUUID(), LEDGER_SALES_ID
            );
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
