package com.raster.moneycraft.reader;

import com.raster.moneycraft.reader.api.CorruptSnapshotException;
import com.raster.moneycraft.reader.api.TallySnapshotReader;
import com.raster.moneycraft.reader.format.CompanionXmlSnapshotParser;
import com.raster.moneycraft.reader.format.PredefinedTallyCatalog;
import com.raster.moneycraft.reader.format.Sector512PageReader;
import com.raster.moneycraft.reader.model.ExtractedCompanySnapshot;
import com.raster.moneycraft.reader.model.LedgerBalanceSummary;
import com.raster.moneycraft.reader.model.RawAuditLogEntry;
import com.raster.moneycraft.reader.model.RawGroup;
import com.raster.moneycraft.reader.model.RawInventoryLine;
import com.raster.moneycraft.reader.model.RawLedger;
import com.raster.moneycraft.reader.model.RawStockItem;
import com.raster.moneycraft.reader.model.RawVoucher;
import com.raster.moneycraft.reader.model.RawVoucherLine;
import com.raster.moneycraft.reader.model.RawVoucherType;
import com.raster.moneycraft.reader.model.ReconciliationSummary;
import com.raster.moneycraft.reader.verify.SnapshotTrialBalanceCalculator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure-JDK unit tests for Wave 8 reader upgrades:
 * - W8-RDR-001: Purchase Return (Debit Note) inward FIFO & Avg. Cost cost-layer adjustment (Golden Vector B).
 * - W8-RDR-002: Per-ledger Trial Balance breakdown ({@link LedgerBalanceSummary}) and optional
 *   {@code <AUDITLIST>}/{@code <EDITLOG>} version metadata extraction onto {@link RawVoucher}.
 * - SEC-015: Strict {@code .lic} / {@code *lic*} file exclusion and rejection.
 */
class Wave8ReaderUpgradeTest {

    private final SnapshotTrialBalanceCalculator calculator = new SnapshotTrialBalanceCalculator();

    @Test
    void purchaseReturnDebitNoteReconcilesGoldenVectorBFifoAndAvgCostExact() {
        List<RawGroup> groups = PredefinedTallyCatalog.canonical28Groups("gv-b");
        List<RawVoucherType> voucherTypes = PredefinedTallyCatalog.canonical24VoucherTypes("gv-b");
        List<RawLedger> ledgers = List.of(
                new RawLedger(1, "l-sup", "Chennai Suppliers Pvt Ltd", "Sundry Creditors",
                        BigDecimal.ZERO, true, "", "Tamil Nadu", 1),
                new RawLedger(2, "l-cust", "Madurai Traders TN", "Sundry Debtors",
                        BigDecimal.ZERO, true, "", "Tamil Nadu", 2),
                new RawLedger(3, "l-pur", "Purchases GST", "Purchase Accounts",
                        BigDecimal.ZERO, false, "", "", 3),
                new RawLedger(4, "l-sal", "Sales Domestic GST", "Sales Accounts",
                        BigDecimal.ZERO, false, "", "", 4));

        RawStockItem widgetFifo = new RawStockItem(
                1, "si-fifo", "Widget-FIFO", "Electronics", "NOS", "FIFO", BigDecimal.ZERO, BigDecimal.ZERO);
        RawStockItem widgetAvg = new RawStockItem(
                2, "si-avg", "Widget-AVG", "Electronics", "NOS", "Avg. Cost", BigDecimal.ZERO, BigDecimal.ZERO);

        List<RawVoucher> vouchers = List.of(
                // Back-dated Purchase #3 on 2025-04-02: 5 NOS @ 70 = 350 each
                purchaseVoucher(4, "3", LocalDate.of(2025, 4, 2), "Chennai Suppliers Pvt Ltd", "SUP-3",
                        List.of(
                                inwardLine("Widget-FIFO", "5", "70.00", "-350.00"),
                                inwardLine("Widget-AVG", "5", "70.00", "-350.00")),
                        new BigDecimal("700.00")),
                // Initial Purchase #1 on 2025-05-01: 10 NOS @ 100 = 1000 each
                purchaseVoucher(1, "1", LocalDate.of(2025, 5, 1), "Chennai Suppliers Pvt Ltd", "SUP-1",
                        List.of(
                                inwardLine("Widget-FIFO", "10", "100.00", "-1000.00"),
                                inwardLine("Widget-AVG", "10", "100.00", "-1000.00")),
                        new BigDecimal("2000.00")),
                // Purchase #2 on 2025-05-02: 10 NOS @ 130 = 1300 each
                purchaseVoucher(2, "2", LocalDate.of(2025, 5, 2), "Chennai Suppliers Pvt Ltd", "SUP-2",
                        List.of(
                                inwardLine("Widget-FIFO", "10", "130.00", "-1300.00"),
                                inwardLine("Widget-AVG", "10", "130.00", "-1300.00")),
                        new BigDecimal("2600.00")),
                // Purchase Return (Debit Note #1) on 2025-05-02: 2 NOS @ 130 = 260 each
                debitNoteVoucher(5, "DN-1", LocalDate.of(2025, 5, 2), "Debit Note",
                        "Chennai Suppliers Pvt Ltd", "",
                        List.of(
                                outwardLine("Widget-FIFO", "2", "130.00", "260.00"),
                                outwardLine("Widget-AVG", "2", "130.00", "260.00")),
                        new BigDecimal("520.00")),
                // Sales #1 on 2025-05-31: 12 NOS @ 200 = 2400 each
                salesVoucher(3, "1", LocalDate.of(2025, 5, 31), "Madurai Traders TN",
                        List.of(
                                outwardLine("Widget-FIFO", "12", "200.00", "2400.00"),
                                outwardLine("Widget-AVG", "12", "200.00", "2400.00")),
                        new BigDecimal("4800.00")));

        // Verify Widget-FIFO independently: 3 @ 100 + 8 @ 130 = 1340.00 (NOT 1400.00 from naive FIFO issue)
        ReconciliationSummary fifoOnly = calculator.calculate(
                groups, ledgers, voucherTypes, List.of(widgetFifo),
                filterItemVouchers(vouchers, "Widget-FIFO"), true);
        assertEquals(new BigDecimal("1340.00"), fifoOnly.closingStockValue());

        // Verify Widget-AVG independently: 11 * (2390 / 23) = 1143.04 (NOT 1166.00 from naive avg deduction)
        ReconciliationSummary avgOnly = calculator.calculate(
                groups, ledgers, voucherTypes, List.of(widgetAvg),
                filterItemVouchers(vouchers, "Widget-AVG"), true);
        assertEquals(new BigDecimal("1143.04"), avgOnly.closingStockValue());

        // Verify combined Golden Vector B Electronics closing stock: 1340.00 + 1143.04 = 2483.04
        ReconciliationSummary combined = calculator.calculate(
                groups, ledgers, voucherTypes, List.of(widgetFifo, widgetAvg), vouchers, true);
        assertTrue(combined.trialBalanceReconciled());
        assertEquals(new BigDecimal("2483.04"), combined.closingStockValue());
        assertEquals(new BigDecimal("2503.04"), combined.grossProfit());
        assertEquals(new BigDecimal("2503.04"), combined.netProfit());
    }

    @Test
    void purchaseReturnAdjustsCorrespondingFifoLotDistinctFromOrdinarySaleAndSupportsSubtypeAndSameDayOrder() {
        List<RawGroup> groups = PredefinedTallyCatalog.canonical28Groups("pr-cmp");
        List<RawVoucherType> voucherTypes = new ArrayList<>(PredefinedTallyCatalog.canonical24VoucherTypes("pr-cmp"));
        voucherTypes.add(new RawVoucherType(99, "vt-sub", "Supplier Return", "Debit Note", "SR", 0, true, 99));

        List<RawLedger> ledgers = List.of(
                new RawLedger(1, "l-a", "Alpha Suppliers", "Sundry Creditors", BigDecimal.ZERO, true, "", "", 1),
                new RawLedger(2, "l-b", "Beta Suppliers", "Sundry Creditors", BigDecimal.ZERO, true, "", "", 2),
                new RawLedger(3, "l-c", "Retail Customer", "Sundry Debtors", BigDecimal.ZERO, true, "", "", 3),
                new RawLedger(4, "l-p", "Purchases", "Purchase Accounts", BigDecimal.ZERO, false, "", "", 4),
                new RawLedger(5, "l-s", "Sales", "Sales Accounts", BigDecimal.ZERO, false, "", "", 5));
        RawStockItem fifoItem = new RawStockItem(
                1, "si-1", "Precision Sensor", "Hardware", "NOS", "FIFO", BigDecimal.ZERO, BigDecimal.ZERO);

        RawVoucher lot1 = purchaseVoucher(10, "PUR-1", LocalDate.of(2025, 4, 1), "Alpha Suppliers", "INV-101",
                List.of(inwardLine("Precision Sensor", "5", "70.00", "-350.00")), new BigDecimal("350.00"));
        RawVoucher lot2 = purchaseVoucher(20, "PUR-2", LocalDate.of(2025, 4, 5), "Beta Suppliers", "INV-102",
                List.of(inwardLine("Precision Sensor", "10", "130.00", "-1300.00")), new BigDecimal("1300.00"));

        // Case A: Ordinary Sales of 2 consumes oldest FIFO lot (5 @ 70 -> 3 @ 70), closing = 210 + 1300 = 1510.00
        RawVoucher saleOf2 = salesVoucher(30, "SAL-1", LocalDate.of(2025, 4, 5), "Retail Customer",
                List.of(outwardLine("Precision Sensor", "2", "200.00", "400.00")), new BigDecimal("400.00"));
        ReconciliationSummary afterSale = calculator.calculate(
                groups, ledgers, voucherTypes, List.of(fifoItem), List.of(lot1, lot2, saleOf2), true);
        assertEquals(new BigDecimal("1510.00"), afterSale.closingStockValue());

        // Case B: Same-day Debit Note (even with lower masterId = 15 < 20!) returns 2 @ 130 to Beta Suppliers
        // Must reduce Lot 2 (10 @ 130 -> 8 @ 130), leaving 5 @ 70 + 8 @ 130 = 1390.00 (distinct from 1510.00!)
        RawVoucher returnLot2 = debitNoteVoucher(15, "DN-1", LocalDate.of(2025, 4, 5), "Debit Note",
                "Beta Suppliers", "INV-102",
                List.of(outwardLine("Precision Sensor", "2", "130.00", "260.00")), new BigDecimal("260.00"));
        ReconciliationSummary afterDebitNoteLot2 = calculator.calculate(
                groups, ledgers, voucherTypes, List.of(fifoItem), List.of(lot1, lot2, returnLot2), true);
        assertEquals(new BigDecimal("1390.00"), afterDebitNoteLot2.closingStockValue());

        // Case C: Custom Debit Note subtype ("Supplier Return") targeting earlier Lot 1 by reference INV-101
        // Must reduce Lot 1 (5 @ 70 -> 3 @ 70), leaving 3 @ 70 + 10 @ 130 = 1510.00
        RawVoucher returnLot1BySubtype = debitNoteVoucher(35, "SR-1", LocalDate.of(2025, 4, 6), "Supplier Return",
                "Alpha Suppliers", "INV-101",
                List.of(outwardLine("Precision Sensor", "2", "70.00", "140.00")), new BigDecimal("140.00"));
        ReconciliationSummary afterSubtypeReturn = calculator.calculate(
                groups, ledgers, voucherTypes, List.of(fifoItem), List.of(lot1, lot2, returnLot1BySubtype), true);
        assertEquals(new BigDecimal("1510.00"), afterSubtypeReturn.closingStockValue());

        // Case D: Batch-matched Debit Note targeting Batch B-LOT1 (earlier lot) even with different return value
        RawVoucher batchLot1 = purchaseVoucher(40, "PUR-B1", LocalDate.of(2025, 4, 1), "Alpha Suppliers", "",
                List.of(new RawInventoryLine("Precision Sensor", true, new BigDecimal("6"), new BigDecimal("6"),
                        "NOS", new BigDecimal("80.00"), new BigDecimal("-480.00"), "Main Location", "B-LOT1")),
                new BigDecimal("480.00"));
        RawVoucher batchLot2 = purchaseVoucher(41, "PUR-B2", LocalDate.of(2025, 4, 3), "Beta Suppliers", "",
                List.of(new RawInventoryLine("Precision Sensor", true, new BigDecimal("10"), new BigDecimal("10"),
                        "NOS", new BigDecimal("120.00"), new BigDecimal("-1200.00"), "Main Location", "B-LOT2")),
                new BigDecimal("1200.00"));
        RawVoucher batchReturn = debitNoteVoucher(42, "DN-B1", LocalDate.of(2025, 4, 4), "Debit Note",
                "Alpha Suppliers", "",
                List.of(new RawInventoryLine("Precision Sensor", false, new BigDecimal("2"), new BigDecimal("2"),
                        "NOS", new BigDecimal("80.00"), new BigDecimal("160.00"), "Main Location", "B-LOT1")),
                new BigDecimal("160.00"));
        ReconciliationSummary afterBatchReturn = calculator.calculate(
                groups, ledgers, voucherTypes, List.of(fifoItem),
                List.of(batchLot1, batchLot2, batchReturn), true);
        // 4 @ 80 + 10 @ 120 = 320 + 1200 = 1520.00
        assertEquals(new BigDecimal("1520.00"), afterBatchReturn.closingStockValue());

        // Case E: Unreferenced Debit Note with non-matching rate falls back to latest inward lot (NOT oldest FIFO lot)
        RawVoucher fallbackReturn = debitNoteVoucher(50, "DN-FB", LocalDate.of(2025, 4, 6), "Debit Note",
                "", "",
                List.of(outwardLine("Precision Sensor", "2", "125.00", "250.00")), new BigDecimal("250.00"));
        ReconciliationSummary afterFallbackReturn = calculator.calculate(
                groups, ledgers, voucherTypes, List.of(fifoItem),
                List.of(lot1, lot2, fallbackReturn), true);
        // Lot 1 (350.00) untouched + Lot 2 reduced from 1300.00 by 250.00 -> 1050.00; total = 1400.00
        assertEquals(new BigDecimal("1400.00"), afterFallbackReturn.closingStockValue());
    }

    @Test
    void computesImmutablePerLedgerBalancesWithOpeningPeriodAndClosingDrCrAndPreservesLegacyConstructor() {
        List<RawGroup> groups = PredefinedTallyCatalog.canonical28Groups("lb-test");
        List<RawVoucherType> voucherTypes = PredefinedTallyCatalog.canonical24VoucherTypes("lb-test");
        List<RawLedger> ledgers = List.of(
                new RawLedger(1, "l-cash", "Cash", "Cash-in-Hand",
                        new BigDecimal("-5000.00"), false, "", "", 1),
                new RawLedger(2, "l-cap", "Capital", "Capital Account",
                        new BigDecimal("5000.00"), false, "", "", 2),
                new RawLedger(3, "l-sales", "Sales Account", "Sales Accounts",
                        BigDecimal.ZERO, false, "", "", 3));
        RawVoucher receiptSale = new RawVoucher(
                1, 1, "v-1", "Sales", "S-1",
                LocalDate.of(2026, 4, 2), LocalDate.of(2026, 4, 2),
                "Cash", "", "Cash sale", "Tamil Nadu",
                false, false, false,
                List.of(
                        new RawVoucherLine("Cash", true, true, new BigDecimal("-1250.50"), List.of()),
                        new RawVoucherLine("Sales Account", false, false, new BigDecimal("1250.50"), List.of())),
                List.of());
        assertEquals(1, receiptSale.editLogVersionCount());
        assertEquals(1, receiptSale.versionNo());
        assertTrue(receiptSale.auditLogEntries().isEmpty());

        ReconciliationSummary summary = calculator.calculate(
                groups, ledgers, voucherTypes, List.of(), List.of(receiptSale), true);
        assertTrue(summary.trialBalanceReconciled());

        Map<String, LedgerBalanceSummary> balances = summary.ledgerBalances();
        assertEquals(3, balances.size());
        assertEquals(List.of("Capital", "Cash", "Sales Account"), new ArrayList<>(balances.keySet()));

        LedgerBalanceSummary cash = balances.get("Cash");
        assertEquals("Cash-in-Hand", cash.groupName());
        assertEquals(new BigDecimal("5000.00"), cash.openingDebit());
        assertEquals(new BigDecimal("0.00"), cash.openingCredit());
        assertEquals(new BigDecimal("1250.50"), cash.periodDebit());
        assertEquals(new BigDecimal("0.00"), cash.periodCredit());
        assertEquals(new BigDecimal("6250.50"), cash.closingDebit());
        assertEquals(new BigDecimal("0.00"), cash.closingCredit());

        LedgerBalanceSummary capital = balances.get("Capital");
        assertEquals(new BigDecimal("0.00"), capital.openingDebit());
        assertEquals(new BigDecimal("5000.00"), capital.openingCredit());
        assertEquals(new BigDecimal("5000.00"), capital.closingCredit());

        LedgerBalanceSummary sales = balances.get("Sales Account");
        assertEquals(new BigDecimal("1250.50"), sales.periodCredit());
        assertEquals(new BigDecimal("1250.50"), sales.closingCredit());

        // Map must be unmodifiable
        assertThrows(RuntimeException.class, () -> balances.put("Tamper", cash));

        // Legacy 20-arg constructor preserves compilation compatibility and derives ledgerBalances automatically
        ReconciliationSummary viaLegacyCtor = new ReconciliationSummary(
                summary.groupCount(),
                summary.ledgerCount(),
                summary.voucherTypeCount(),
                summary.postedVoucherCount(),
                summary.deletedVoucherCount(),
                summary.cancelledVoucherCount(),
                summary.optionalVoucherCount(),
                summary.grossDebitTurnover(),
                summary.grossCreditTurnover(),
                summary.netTrialBalanceDebit(),
                summary.netTrialBalanceCredit(),
                summary.topGroupTrialBalanceDebit(),
                summary.topGroupTrialBalanceCredit(),
                summary.closingStockValue(),
                summary.grossProfit(),
                summary.netProfit(),
                summary.shadowCommitVerified(),
                summary.voucherDoubleEntryBalanced(),
                summary.trialBalanceReconciled(),
                summary.trialBalanceLines());
        assertEquals(summary.ledgerBalances(), viaLegacyCtor.ledgerBalances());
    }

    @Test
    void parsesOptionalAuditListAndEditLogVersionMetadataAndRejectsLicenseFiles(@TempDir Path tempDir)
            throws IOException {
        Path xmlDir = tempDir.resolve("audit_xml");
        Files.createDirectories(xmlDir);

        // Place a forbidden .lic file in the directory to prove SEC-015 exclusion & direct read rejection
        Path licFile = xmlDir.resolve("company_license.lic");
        Files.writeString(licFile, "FORBIDDEN_LIC", StandardCharsets.UTF_8);

        Path vouchersXml = xmlDir.resolve("all_vouchers_collection.xml");
        Files.writeString(vouchersXml, """
                <ENVELOPE>
                 <BODY>
                  <DATA>
                   <COLLECTION>
                    <VOUCHER VCHTYPE="Sales">
                     <MASTERID>1</MASTERID>
                     <ALTERID>1</ALTERID>
                     <GUID>11111111-1111-1111-1111-111111111111-00000001</GUID>
                     <DATE>20260401</DATE>
                     <VOUCHERTYPENAME>Sales</VOUCHERTYPENAME>
                     <VOUCHERNUMBER>S-001</VOUCHERNUMBER>
                     <PARTYLEDGERNAME>Alpha Debtor</PARTYLEDGERNAME>
                     <AUDITENTRIES.LIST>     </AUDITENTRIES.LIST>
                     <OLDAUDITENTRIES.LIST>     </OLDAUDITENTRIES.LIST>
                     <ALLLEDGERENTRIES.LIST>
                      <LEDGERNAME>Alpha Debtor</LEDGERNAME>
                      <ISDEEMEDPOSITIVE>Yes</ISDEEMEDPOSITIVE>
                      <AMOUNT>-1000.00</AMOUNT>
                     </ALLLEDGERENTRIES.LIST>
                     <ALLLEDGERENTRIES.LIST>
                      <LEDGERNAME>Sales GST</LEDGERNAME>
                      <ISDEEMEDPOSITIVE>No</ISDEEMEDPOSITIVE>
                      <AMOUNT>1000.00</AMOUNT>
                     </ALLLEDGERENTRIES.LIST>
                    </VOUCHER>
                    <VOUCHER VCHTYPE="Sales">
                     <MASTERID>2</MASTERID>
                     <ALTERID>5</ALTERID>
                     <GUID>11111111-1111-1111-1111-111111111111-00000002</GUID>
                     <DATE>20260402</DATE>
                     <VOUCHERTYPENAME>Sales</VOUCHERTYPENAME>
                     <VOUCHERNUMBER>S-002</VOUCHERNUMBER>
                     <PARTYLEDGERNAME>Alpha Debtor</PARTYLEDGERNAME>
                     <AUDITLIST>
                      <AUDITENTRY>
                       <VERSIONNO>1</VERSIONNO>
                       <ACTIVITY>Create</ACTIVITY>
                       <USERNAME>clerk_a</USERNAME>
                       <DATETIME>20260402100000</DATETIME>
                       <REMARKS>Initial invoice entry</REMARKS>
                      </AUDITENTRY>
                      <AUDITENTRY>
                       <VERSIONNO>2</VERSIONNO>
                       <ACTIVITY>Alter</ACTIVITY>
                       <USERNAME>ca_reviewer</USERNAME>
                       <DATETIME>20260402113000</DATETIME>
                       <REMARKS>Corrected narration</REMARKS>
                      </AUDITENTRY>
                      <AUDITENTRY>
                       <VERSIONNO>3</VERSIONNO>
                       <ACTIVITY>Alter</ACTIVITY>
                       <USERNAME>ca_partner</USERNAME>
                       <DATETIME>20260402154500</DATETIME>
                       <REMARKS>Final approval sign-off</REMARKS>
                      </AUDITENTRY>
                     </AUDITLIST>
                     <ALLLEDGERENTRIES.LIST>
                      <LEDGERNAME>Alpha Debtor</LEDGERNAME>
                      <ISDEEMEDPOSITIVE>Yes</ISDEEMEDPOSITIVE>
                      <AMOUNT>-2500.00</AMOUNT>
                     </ALLLEDGERENTRIES.LIST>
                     <ALLLEDGERENTRIES.LIST>
                      <LEDGERNAME>Sales GST</LEDGERNAME>
                      <ISDEEMEDPOSITIVE>No</ISDEEMEDPOSITIVE>
                      <AMOUNT>2500.00</AMOUNT>
                     </ALLLEDGERENTRIES.LIST>
                    </VOUCHER>
                    <VOUCHER VCHTYPE="Payment">
                     <MASTERID>3</MASTERID>
                     <ALTERID>7</ALTERID>
                     <GUID>11111111-1111-1111-1111-111111111111-00000003</GUID>
                     <DATE>20260403</DATE>
                     <VOUCHERTYPENAME>Payment</VOUCHERTYPENAME>
                     <VOUCHERNUMBER>P-001</VOUCHERNUMBER>
                     <EDITLOG.LIST>
                      <VERSIONNO>1</VERSIONNO>
                      <ACTION>Create</ACTION>
                      <USER>treasury_1</USER>
                      <TIMESTAMP>2026-04-03T09:00:00Z</TIMESTAMP>
                     </EDITLOG.LIST>
                     <EDITLOG.LIST>
                      <VERSIONNO>2</VERSIONNO>
                      <ACTION>Alter</ACTION>
                      <USER>cfo_user</USER>
                      <TIMESTAMP>2026-04-03T10:15:00Z</TIMESTAMP>
                      <REASON>Updated UTR reference</REASON>
                     </EDITLOG.LIST>
                     <ALLLEDGERENTRIES.LIST>
                      <LEDGERNAME>Office Rent</LEDGERNAME>
                      <ISDEEMEDPOSITIVE>Yes</ISDEEMEDPOSITIVE>
                      <AMOUNT>-500.00</AMOUNT>
                     </ALLLEDGERENTRIES.LIST>
                     <ALLLEDGERENTRIES.LIST>
                      <LEDGERNAME>Cash</LEDGERNAME>
                      <ISDEEMEDPOSITIVE>No</ISDEEMEDPOSITIVE>
                      <AMOUNT>500.00</AMOUNT>
                     </ALLLEDGERENTRIES.LIST>
                    </VOUCHER>
                    <VOUCHER VCHTYPE="Journal">
                     <MASTERID>4</MASTERID>
                     <ALTERID>11</ALTERID>
                     <GUID>11111111-1111-1111-1111-111111111111-00000004</GUID>
                     <DATE>20260404</DATE>
                     <VOUCHERTYPENAME>Journal</VOUCHERTYPENAME>
                     <VOUCHERNUMBER>J-001</VOUCHERNUMBER>
                     <EDITLOG>
                      <VERSIONCOUNT>4</VERSIONCOUNT>
                     </EDITLOG>
                     <ALLLEDGERENTRIES.LIST>
                      <LEDGERNAME>Office Rent</LEDGERNAME>
                      <ISDEEMEDPOSITIVE>Yes</ISDEEMEDPOSITIVE>
                      <AMOUNT>-250.00</AMOUNT>
                     </ALLLEDGERENTRIES.LIST>
                     <ALLLEDGERENTRIES.LIST>
                      <LEDGERNAME>Cash</LEDGERNAME>
                      <ISDEEMEDPOSITIVE>No</ISDEEMEDPOSITIVE>
                      <AMOUNT>250.00</AMOUNT>
                     </ALLLEDGERENTRIES.LIST>
                    </VOUCHER>
                   </COLLECTION>
                  </DATA>
                 </BODY>
                </ENVELOPE>
                """, StandardCharsets.UTF_8);

        // Direct read of .lic file must fail closed in both CompanionXmlSnapshotParser and Sector512PageReader
        CorruptSnapshotException xmlLicEx = assertThrows(
                CorruptSnapshotException.class,
                () -> CompanionXmlSnapshotParser.readAndSanitizeXml(licFile));
        assertEquals("LICENSE_FILE_FORBIDDEN", xmlLicEx.errorCode());

        Sector512PageReader pageReader = new Sector512PageReader();
        CorruptSnapshotException binLicEx = assertThrows(
                CorruptSnapshotException.class,
                () -> pageReader.inspectStoreFile(licFile));
        assertEquals("LICENSE_FILE_FORBIDDEN", binLicEx.errorCode());

        // Reading directory skips .lic and parses vouchers with full audit metadata & ledgerBalances
        TallySnapshotReader reader = new TallySnapshotReader();
        ExtractedCompanySnapshot snapshot = reader.read(xmlDir);
        assertEquals(4, snapshot.vouchers().size());

        RawVoucher v1 = snapshot.vouchers().get(0);
        assertEquals(1, v1.editLogVersionCount());
        assertEquals(1, v1.versionNo());
        assertTrue(v1.auditLogEntries().isEmpty());

        RawVoucher v2 = snapshot.vouchers().get(1);
        assertEquals(3, v2.editLogVersionCount());
        assertEquals(3, v2.versionNo());
        assertEquals(3, v2.auditLogEntries().size());
        RawAuditLogEntry v2Latest = v2.auditLogEntries().get(2);
        assertEquals(3, v2Latest.versionNo());
        assertEquals("Alter", v2Latest.action());
        assertEquals("ca_partner", v2Latest.actor());
        assertEquals("20260402154500", v2Latest.timestamp());
        assertEquals("Final approval sign-off", v2Latest.remarks());

        RawVoucher v3 = snapshot.vouchers().get(2);
        assertEquals(2, v3.editLogVersionCount());
        assertEquals(2, v3.auditLogEntries().size());
        assertEquals("cfo_user", v3.auditLogEntries().get(1).actor());
        assertEquals("Updated UTR reference", v3.auditLogEntries().get(1).remarks());

        RawVoucher v4 = snapshot.vouchers().get(3);
        assertEquals(4, v4.editLogVersionCount());
        assertEquals(4, v4.versionNo());

        // Verify ledgerBalances sums reconcile to net TB (4250.00 == 4250.00)
        ReconciliationSummary rec = snapshot.reconciliation();
        assertTrue(rec.trialBalanceReconciled());
        BigDecimal sumDr = rec.ledgerBalances().values().stream()
                .map(LedgerBalanceSummary::closingDebit)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal sumCr = rec.ledgerBalances().values().stream()
                .map(LedgerBalanceSummary::closingCredit)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(new BigDecimal("4250.00"), sumDr);
        assertEquals(new BigDecimal("4250.00"), sumCr);
        assertEquals(rec.netTrialBalanceDebit(), sumDr);
        assertEquals(rec.netTrialBalanceCredit(), sumCr);
    }

    private static RawInventoryLine inwardLine(String item, String qty, String rate, String amountSigned) {
        BigDecimal q = new BigDecimal(qty);
        return new RawInventoryLine(item, true, q, q, "NOS", new BigDecimal(rate), new BigDecimal(amountSigned),
                "Main Location", "");
    }

    private static RawInventoryLine outwardLine(String item, String qty, String rate, String amountSigned) {
        BigDecimal q = new BigDecimal(qty);
        return new RawInventoryLine(item, false, q, q, "NOS", new BigDecimal(rate), new BigDecimal(amountSigned),
                "Main Location", "");
    }

    private static RawVoucher purchaseVoucher(
            int masterId,
            String vchNo,
            LocalDate date,
            String supplier,
            String ref,
            List<RawInventoryLine> invLines,
            BigDecimal total) {
        return new RawVoucher(
                masterId, masterId, "pur-" + masterId, "Purchase", vchNo, date, date,
                supplier, ref, "", "", false, false, false, 1,
                List.of(
                        new RawVoucherLine("Purchases GST", true, false, total.negate(), List.of()),
                        new RawVoucherLine(supplier, false, true, total, List.of())),
                invLines);
    }

    private static RawVoucher debitNoteVoucher(
            int masterId,
            String vchNo,
            LocalDate date,
            String voucherType,
            String supplier,
            String ref,
            List<RawInventoryLine> invLines,
            BigDecimal total) {
        return new RawVoucher(
                masterId, masterId, "dn-" + masterId, voucherType, vchNo, date, date,
                supplier, ref, "", "", false, false, false, 1,
                List.of(
                        new RawVoucherLine(supplier, true, true, total.negate(), List.of()),
                        new RawVoucherLine("Purchases GST", false, false, total, List.of())),
                invLines);
    }

    private static RawVoucher salesVoucher(
            int masterId,
            String vchNo,
            LocalDate date,
            String customer,
            List<RawInventoryLine> invLines,
            BigDecimal total) {
        return new RawVoucher(
                masterId, masterId, "sal-" + masterId, "Sales", vchNo, date, date,
                customer, "", "", "", false, false, false, 1,
                List.of(
                        new RawVoucherLine(customer, true, true, total.negate(), List.of()),
                        new RawVoucherLine("Sales Domestic GST", false, false, total, List.of())),
                invLines);
    }

    private static List<RawVoucher> filterItemVouchers(List<RawVoucher> vouchers, String stockItemName) {
        List<RawVoucher> filtered = new ArrayList<>();
        for (RawVoucher v : vouchers) {
            List<RawInventoryLine> matching = v.inventoryLines().stream()
                    .filter(l -> stockItemName.equals(l.stockItemName()))
                    .toList();
            if (!matching.isEmpty()) {
                filtered.add(new RawVoucher(
                        v.masterId(), v.alterId(), v.guid(), v.voucherTypeName(), v.voucherNumber(),
                        v.date(), v.effectiveDate(), v.partyLedgerName(), v.reference(), v.narration(),
                        v.placeOfSupply(), v.deleted(), v.cancelled(), v.optional(), v.editLogVersionCount(),
                        v.ledgerLines(), matching, v.auditLogEntries()));
            }
        }
        return filtered;
    }
}
