package com.raster.moneycraft.print.service;

import com.raster.moneycraft.accounting.dto.CursorPage;
import com.raster.moneycraft.accounting.dto.VoucherDtos;
import com.raster.moneycraft.accounting.service.VoucherService;
import com.raster.moneycraft.banking.dto.BankingDtos;
import com.raster.moneycraft.banking.service.BankingAndBrsService;
import com.raster.moneycraft.banking.service.ChequePrintConfigPresets;
import com.raster.moneycraft.banking.service.Wave7BankingOperationsService;
import com.raster.moneycraft.exchange.dto.ExchangeDtos;
import com.raster.moneycraft.exchange.dto.SpreadsheetImportDtos;
import com.raster.moneycraft.exchange.service.DataExchangeService;
import com.raster.moneycraft.exchange.service.GuidedSpreadsheetImportService;
import com.raster.moneycraft.extension.dto.ExtensionDtos;
import com.raster.moneycraft.extension.service.TdlStaticImporterService;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.inventory.dto.SupplyChainReportDtos;
import com.raster.moneycraft.inventory.service.ValuationService;
import com.raster.moneycraft.migration.dto.MigrationDtos;
import com.raster.moneycraft.migration.service.Tally1800MigrationService;
import com.raster.moneycraft.print.dto.PrintDtos;
import com.raster.moneycraft.reporting.dto.ReportingDtos;
import com.raster.moneycraft.reporting.service.FinancialStatementService;
import com.raster.moneycraft.reporting.service.TallyLevel3ReportingService;
import com.raster.moneycraft.statutory.dto.StatutoryDtos;
import com.raster.moneycraft.statutory.service.EInvoiceAndEWayBillService;
import com.raster.moneycraft.statutory.service.GstReturnsAndImsService;
import com.raster.moneycraft.statutory.service.TdsAndEditLogService;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Deterministic air-gapped server-side PDF renderer enforcing Brand Identity v0.2.0:
 * - Embedded TrueType subsets of Manrope (prose + ₹ U+20B9 / − U+2212 tabular amounts)
 *   and JetBrains Mono (voucher numbers, GSTINs, HSNs, IRNs, SHA-256 digests).
 * - Strictly forbids U+20B9 inside JetBrains Mono and scrubs programming ligature codepoints.
 * - Hydrates persistent {@code mc_company_print_config} (V015) into Tax Invoices, Purchase Orders,
 *   Vouchers, and all 25 Wave 5 financial/analytical/inventory statement PDFs.
 * - Supports pooled Playwright Chromium rendering ({@link PlaywrightBrowserPool}) when
 *   {@code moneycraft.print.engine=playwright} and upgraded Apache PDFBox 3 vector rendering
 *   with exact {@code PDFont.getStringWidth} right-alignment, explicit bold headings/totals,
 *   custom paper sizes/orientations, local PNG logos, and local vector QR matrices.
 */
@Service
public class DeterministicPdfPrintService {

    private static final String MANROPE_CLASSPATH = "fonts/Manrope-Regular.ttf";
    private static final String JETBRAINS_MONO_CLASSPATH = "fonts/JetBrainsMono-Regular.ttf";

    private static final BigDecimal THOUSAND = new BigDecimal("1000");
    private static final BigDecimal MM_TO_PT = new BigDecimal("72")
        .divide(new BigDecimal("25.4"), 6, RoundingMode.HALF_UP);
    private static final DateTimeFormatter CHEQUE_DATE_DIGITS_FMT = DateTimeFormatter.ofPattern("ddMMyyyy");

    public static final Set<String> SUPPORTED_REPORTS = Set.of(
        "trial-balance",
        "profit-and-loss",
        "balance-sheet",
        "schedule-iii",
        "cash-flow",
        "funds-flow",
        "ratios",
        "day-book",
        "ledger",
        "ledger-statement",
        "group-summary",
        "account-books",
        "account-book",
        "bills-receivable",
        "bills-payable",
        "ageing",
        "cost-centres",
        "statistics",
        "exceptions",
        "stock-summary",
        "stock-query",
        "godown-summary",
        "batch-ageing",
        "movement-analysis",
        "bills-pending",
        // Wave 6 Statutory & Audit PDF Slugs (canonical + hyphen-free aliases)
        "gstr-1",
        "gstr1",
        "gstr-2b",
        "gstr2b",
        "gstr-3b",
        "gstr3b",
        "gstr-9",
        "gstr9",
        "ims",
        "einvoice-register",
        "eway-bill-register",
        "tds-26q",
        "tcs-27eq",
        "tds-27eq",
        "edit-log",
        // Wave 7 Banking, Cheques, Deposit Slips, PDC & OCR PDF Slugs
        "brs",
        "bank-reconciliation",
        "cheque-register",
        "cheque-print",
        "deposit-slip",
        "cash-deposit-slip",
        "cheque-deposit-slip",
        "post-dated-summary",
        "ocr-staging",
        // Wave 8 Migration, Spreadsheet, Static TDL & Company Data Verification PDF Slugs
        "migration-reconciliation",
        "spreadsheet-reconciliation",
        "tdl-parity-matrix",
        "data-verification"
    );

    private final RbacAuthorizationService rbacGuard;
    private final VoucherService voucherService;
    private final FinancialStatementService financialStatementService;
    private final TallyLevel3ReportingService tallyLevel3ReportingService;
    private final ValuationService valuationService;
    private final CompanyPrintConfigService companyPrintConfigService;
    private final PlaywrightBrowserPool playwrightBrowserPool;
    private final GstReturnsAndImsService gstReturnsAndImsService;
    private final EInvoiceAndEWayBillService einvoiceAndEWayBillService;
    private final TdsAndEditLogService tdsAndEditLogService;
    private final BankingAndBrsService bankingAndBrsService;
    private final Wave7BankingOperationsService wave7BankingOperationsService;
    private final Tally1800MigrationService tally1800MigrationService;
    private final GuidedSpreadsheetImportService guidedSpreadsheetImportService;
    private final TdlStaticImporterService tdlStaticImporterService;
    private final DataExchangeService dataExchangeService;
    private final JdbcTemplate businessJdbcTemplate;
    private final TransactionTemplate businessTxTemplate;
    private final String printEngineMode;
    private final byte[] manropeFontBytes;
    private final byte[] jetBrainsMonoFontBytes;

    public DeterministicPdfPrintService(
        RbacAuthorizationService rbacGuard,
        VoucherService voucherService,
        FinancialStatementService financialStatementService,
        ValuationService valuationService,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager,
        @Value("${moneycraft.print.engine:pdfbox}") String printEngineMode
    ) {
        this(
            rbacGuard,
            voucherService,
            financialStatementService,
            null,
            valuationService,
            null,
            new PlaywrightBrowserPool(),
            null,
            null,
            null,
            null,
            null,
            businessJdbcTemplate,
            businessTransactionManager,
            printEngineMode
        );
    }

    public DeterministicPdfPrintService(
        RbacAuthorizationService rbacGuard,
        VoucherService voucherService,
        FinancialStatementService financialStatementService,
        TallyLevel3ReportingService tallyLevel3ReportingService,
        ValuationService valuationService,
        CompanyPrintConfigService companyPrintConfigService,
        PlaywrightBrowserPool playwrightBrowserPool,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager,
        @Value("${moneycraft.print.engine:pdfbox}") String printEngineMode
    ) {
        this(
            rbacGuard,
            voucherService,
            financialStatementService,
            tallyLevel3ReportingService,
            valuationService,
            companyPrintConfigService,
            playwrightBrowserPool,
            null,
            null,
            null,
            null,
            null,
            businessJdbcTemplate,
            businessTransactionManager,
            printEngineMode
        );
    }

    public DeterministicPdfPrintService(
        RbacAuthorizationService rbacGuard,
        VoucherService voucherService,
        FinancialStatementService financialStatementService,
        TallyLevel3ReportingService tallyLevel3ReportingService,
        ValuationService valuationService,
        CompanyPrintConfigService companyPrintConfigService,
        PlaywrightBrowserPool playwrightBrowserPool,
        GstReturnsAndImsService gstReturnsAndImsService,
        EInvoiceAndEWayBillService einvoiceAndEWayBillService,
        TdsAndEditLogService tdsAndEditLogService,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager,
        @Value("${moneycraft.print.engine:pdfbox}") String printEngineMode
    ) {
        this(
            rbacGuard,
            voucherService,
            financialStatementService,
            tallyLevel3ReportingService,
            valuationService,
            companyPrintConfigService,
            playwrightBrowserPool,
            gstReturnsAndImsService,
            einvoiceAndEWayBillService,
            tdsAndEditLogService,
            null,
            null,
            businessJdbcTemplate,
            businessTransactionManager,
            printEngineMode
        );
    }

    public DeterministicPdfPrintService(
        RbacAuthorizationService rbacGuard,
        VoucherService voucherService,
        FinancialStatementService financialStatementService,
        TallyLevel3ReportingService tallyLevel3ReportingService,
        ValuationService valuationService,
        CompanyPrintConfigService companyPrintConfigService,
        PlaywrightBrowserPool playwrightBrowserPool,
        GstReturnsAndImsService gstReturnsAndImsService,
        EInvoiceAndEWayBillService einvoiceAndEWayBillService,
        TdsAndEditLogService tdsAndEditLogService,
        BankingAndBrsService bankingAndBrsService,
        Wave7BankingOperationsService wave7BankingOperationsService,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager,
        @Value("${moneycraft.print.engine:pdfbox}") String printEngineMode
    ) {
        this(
            rbacGuard,
            voucherService,
            financialStatementService,
            tallyLevel3ReportingService,
            valuationService,
            companyPrintConfigService,
            playwrightBrowserPool,
            gstReturnsAndImsService,
            einvoiceAndEWayBillService,
            tdsAndEditLogService,
            bankingAndBrsService,
            wave7BankingOperationsService,
            null,
            null,
            null,
            null,
            businessJdbcTemplate,
            businessTransactionManager,
            printEngineMode
        );
    }

    @Autowired
    public DeterministicPdfPrintService(
        RbacAuthorizationService rbacGuard,
        VoucherService voucherService,
        FinancialStatementService financialStatementService,
        TallyLevel3ReportingService tallyLevel3ReportingService,
        ValuationService valuationService,
        CompanyPrintConfigService companyPrintConfigService,
        PlaywrightBrowserPool playwrightBrowserPool,
        GstReturnsAndImsService gstReturnsAndImsService,
        EInvoiceAndEWayBillService einvoiceAndEWayBillService,
        TdsAndEditLogService tdsAndEditLogService,
        BankingAndBrsService bankingAndBrsService,
        Wave7BankingOperationsService wave7BankingOperationsService,
        Tally1800MigrationService tally1800MigrationService,
        GuidedSpreadsheetImportService guidedSpreadsheetImportService,
        TdlStaticImporterService tdlStaticImporterService,
        DataExchangeService dataExchangeService,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager,
        @Value("${moneycraft.print.engine:pdfbox}") String printEngineMode
    ) {
        this.rbacGuard = rbacGuard;
        this.voucherService = voucherService;
        this.financialStatementService = financialStatementService;
        this.tallyLevel3ReportingService = tallyLevel3ReportingService;
        this.valuationService = valuationService;
        this.companyPrintConfigService = companyPrintConfigService;
        this.playwrightBrowserPool = playwrightBrowserPool != null ? playwrightBrowserPool : new PlaywrightBrowserPool();
        this.gstReturnsAndImsService = gstReturnsAndImsService;
        this.einvoiceAndEWayBillService = einvoiceAndEWayBillService;
        this.tdsAndEditLogService = tdsAndEditLogService;
        this.bankingAndBrsService = bankingAndBrsService;
        this.wave7BankingOperationsService = wave7BankingOperationsService;
        this.tally1800MigrationService = tally1800MigrationService;
        this.guidedSpreadsheetImportService = guidedSpreadsheetImportService;
        this.tdlStaticImporterService = tdlStaticImporterService;
        this.dataExchangeService = dataExchangeService;
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.businessTxTemplate = new TransactionTemplate(businessTransactionManager);
        this.printEngineMode = printEngineMode == null ? "pdfbox" : printEngineMode.trim().toLowerCase(Locale.ROOT);
        this.manropeFontBytes = readClasspathBytes(MANROPE_CLASSPATH);
        this.jetBrainsMonoFontBytes = readClasspathBytes(JETBRAINS_MONO_CLASSPATH);
    }

    public byte[] printVoucherPdf(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID voucherId,
        PrintDtos.VoucherPrintRequest request
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        VoucherDtos.VoucherDetailDto voucher = voucherService.getVoucher(principal, companyId, voucherId);
        PrintDtos.PrintConfigDto config = loadEffectivePrintConfig(companyId);
        CompanyPrintHeader header = loadCompanyPrintHeader(companyId, voucher.companyGstinId(), voucher.partyLedgerId());
        VoucherStatutoryPrintMeta statMeta = loadVoucherStatutoryMeta(companyId, voucherId);
        Map<UUID, String> itemHsns = loadItemHsnMap(companyId, voucher.inventoryLines());
        List<HsnTaxSummaryRow> hsnRows = config.showHsnSummary()
            ? loadVoucherHsnTaxSummary(companyId, voucher, itemHsns, header.currencyScale())
            : List.of();
        String bankDetails = resolveBankDetails(companyId, config);

        return renderDocument(buildVoucherDocumentModel(
            companyId, voucher, config, header, statMeta, itemHsns, hsnRows, bankDetails, request
        ));
    }

    static PrintDocumentModel buildVoucherDocumentModel(
        UUID companyId,
        VoucherDtos.VoucherDetailDto voucher,
        PrintDtos.PrintConfigDto config,
        CompanyPrintHeader header,
        VoucherStatutoryPrintMeta statMeta,
        Map<UUID, String> itemHsns,
        List<HsnTaxSummaryRow> hsnRows,
        String bankDetails,
        PrintDtos.VoucherPrintRequest request
    ) {
        boolean showNarration = request != null && request.showNarration() != null
            ? request.showNarration()
            : config.showNarration();
        boolean showBills = request == null || request.showBillAllocations() == null || request.showBillAllocations();
        boolean showInv = request == null || request.showInventoryDetails() == null || request.showInventoryDetails();
        String copiesLabel = request != null && request.copiesLabel() != null && !request.copiesLabel().isBlank()
            ? sanitizeProse(request.copiesLabel())
            : "ORIGINAL FOR RECIPIENT";
        String docTitle = resolveVoucherPrintTitle(voucher, request != null ? request.title() : null, config);

        String effectivePaper = request != null && request.paperSize() != null && !request.paperSize().isBlank()
            ? request.paperSize()
            : config.paperSize();
        String effectiveOrientation = request != null && request.orientation() != null && !request.orientation().isBlank()
            ? request.orientation()
            : config.orientation();
        String effectiveWatermark = request != null && Boolean.TRUE.equals(request.duplicateWatermark())
            ? "DUPLICATE / REPRINT"
            : config.watermarkText();

        List<PrintSectionRow> rows = new ArrayList<>();

        if (header.companyAddress() != null && !header.companyAddress().isBlank()) {
            rows.add(PrintSectionRow.proseNote("Seller Address: " + header.companyAddress()));
        }
        if (config.showGstinPan() && header.companyPanMasked() != null && !header.companyPanMasked().isBlank()) {
            rows.add(PrintSectionRow.codeMeta("Company PAN", header.companyPanMasked()));
        }

        String partyName = voucher.partyLedgerName() != null ? voucher.partyLedgerName() : firstLineLedgerName(voucher);
        String partyGstin = voucher.partyGstin() != null && !voucher.partyGstin().isBlank()
            ? voucher.partyGstin()
            : header.fallbackPartyGstin();
        rows.add(PrintSectionRow.kv("Buyer / Party", partyName, partyGstin));

        if (header.partyAddress() != null && !header.partyAddress().isBlank()) {
            rows.add(PrintSectionRow.proseNote("Buyer Address: " + header.partyAddress()));
        }
        if (voucher.placeOfSupplyState() != null && !voucher.placeOfSupplyState().isBlank()) {
            rows.add(PrintSectionRow.codeMeta("Place of Supply State", voucher.placeOfSupplyState()));
        }
        if (voucher.supplierInvoiceNo() != null && !voucher.supplierInvoiceNo().isBlank()) {
            rows.add(PrintSectionRow.codeMeta("Reference / Supplier Inv No", voucher.supplierInvoiceNo()));
        }

        if (showInv && voucher.inventoryLines() != null && !voucher.inventoryLines().isEmpty()) {
            rows.add(PrintSectionRow.sectionHeader("ITEM / INVENTORY DETAILS", "HSN/SAC", "QTY & RATE", "AMOUNT"));
            for (VoucherDtos.VoucherInventoryLineDto inv : voucher.inventoryLines()) {
                String hsn = itemHsns != null && inv.stockItemId() != null
                    ? itemHsns.getOrDefault(inv.stockItemId(), "-")
                    : "-";
                String qtyRate = inv.billedQty()
                    + (inv.uomSymbol() != null && !inv.uomSymbol().isBlank() ? " " + inv.uomSymbol() : "")
                    + " @ \u20B9 " + formatSignedDisplay(inv.rate());
                rows.add(PrintSectionRow.itemLine(
                    inv.stockItemName() != null ? inv.stockItemName() : "Item",
                    hsn,
                    qtyRate,
                    "\u20B9 " + formatSignedDisplay(inv.amount())
                ));
            }
        }

        rows.add(PrintSectionRow.sectionHeader("ACCOUNTING LEDGER ALLOCATIONS", "SIDE", "BILL / REF", "AMOUNT"));
        for (VoucherDtos.VoucherLineDetailDto line : voucher.lines()) {
            String refCode = "-";
            if (showBills && line.billAllocations() != null && !line.billAllocations().isEmpty()) {
                VoucherDtos.BillAllocationDto firstBill = line.billAllocations().getFirst();
                refCode = firstBill.billName() + " (" + firstBill.allocationType() + ")";
            } else if (line.bankAllocations() != null && !line.bankAllocations().isEmpty()) {
                VoucherDtos.BankAllocationDto firstBank = line.bankAllocations().getFirst();
                refCode = (firstBank.transactionType() != null ? firstBank.transactionType() : "BANK")
                    + (firstBank.instrumentNo() != null ? " #" + firstBank.instrumentNo() : "");
            }
            rows.add(PrintSectionRow.itemLine(
                line.ledgerName() != null ? line.ledgerName() : "Ledger",
                line.side(),
                refCode,
                "\u20B9 " + formatSignedDisplay(line.amount())
            ));
        }

        rows.add(PrintSectionRow.totalLine(
            "Total Voucher Amount (Debit = Credit)",
            "DR=CR",
            "\u20B9 " + formatSignedDisplay(voucher.totalDebit())
        ));

        // Amount Chargeable in Words (Indian Numbering System — Crores / Lakhs / Paise)
        if (config.showAmountInWords()) {
            String words = IndianAmountInWords.toIndianRupees(voucher.totalDebit());
            rows.add(PrintSectionRow.proseNote("Amount Chargeable (in words): " + words));
        }

        // HSN/SAC Tax Summary Table
        if (config.showHsnSummary() && hsnRows != null && !hsnRows.isEmpty()) {
            rows.add(PrintSectionRow.sectionHeader("HSN/SAC TAX SUMMARY", "TAXABLE VALUE", "CGST / SGST / IGST", "TOTAL TAX"));
            BigDecimal sumTaxable = BigDecimal.ZERO;
            BigDecimal sumTotalTax = BigDecimal.ZERO;
            for (HsnTaxSummaryRow hr : hsnRows) {
                sumTaxable = sumTaxable.add(hr.taxableValue());
                sumTotalTax = sumTotalTax.add(hr.totalTax());
                String taxBreakdown = "C:" + formatSignedDisplay(ExactMoneyValidator.formatExactScale(hr.cgst(), header.currencyScale()))
                    + " S:" + formatSignedDisplay(ExactMoneyValidator.formatExactScale(hr.sgst(), header.currencyScale()))
                    + " I:" + formatSignedDisplay(ExactMoneyValidator.formatExactScale(hr.igst(), header.currencyScale()));
                rows.add(PrintSectionRow.itemLine(
                    "HSN " + hr.hsnCode(),
                    hr.hsnCode(),
                    "\u20B9 " + formatSignedDisplay(ExactMoneyValidator.formatExactScale(hr.taxableValue(), header.currencyScale()))
                        + " (" + taxBreakdown + ")",
                    "\u20B9 " + formatSignedDisplay(ExactMoneyValidator.formatExactScale(hr.totalTax(), header.currencyScale()))
                ));
            }
            rows.add(PrintSectionRow.totalLine(
                "HSN Tax Summary Total (Taxable \u20B9 "
                    + formatSignedDisplay(ExactMoneyValidator.formatExactScale(sumTaxable, header.currencyScale())) + ")",
                "GST-HSN",
                "\u20B9 " + formatSignedDisplay(ExactMoneyValidator.formatExactScale(sumTotalTax, header.currencyScale()))
            ));
        }

        if (showNarration && voucher.narration() != null && !voucher.narration().isBlank()) {
            rows.add(PrintSectionRow.proseNote("Narration: " + voucher.narration()));
        }
        if (statMeta.irn() != null && !statMeta.irn().isBlank()) {
            rows.add(PrintSectionRow.codeMeta("e-Invoice IRN", statMeta.irn()));
        }
        if (statMeta.ackNo() != null && !statMeta.ackNo().isBlank()) {
            rows.add(PrintSectionRow.codeMeta("Ack No", statMeta.ackNo()));
        }
        if (statMeta.ewbNo() != null && !statMeta.ewbNo().isBlank()) {
            rows.add(PrintSectionRow.codeMeta("e-Way Bill No", statMeta.ewbNo()));
        }
        if (config.showBankDetails() && bankDetails != null && !bankDetails.isBlank()) {
            rows.add(PrintSectionRow.proseNote("Company's Bank Details: " + bankDetails));
        }
        if (config.termsAndConditions() != null && !config.termsAndConditions().isBlank()) {
            rows.add(PrintSectionRow.proseNote("Terms & Conditions: " + config.termsAndConditions()));
        }
        if (config.declarationText() != null && !config.declarationText().isBlank()) {
            rows.add(PrintSectionRow.proseNote("Declaration: " + config.declarationText()));
        }
        rows.add(PrintSectionRow.proseNote(
            "For " + header.companyName() + " — " + config.authorizedSignatoryLabel()
        ));
        if (config.footerNote() != null && !config.footerNote().isBlank()) {
            rows.add(PrintSectionRow.proseNote(config.footerNote()));
        }

        String docCode = (voucher.voucherTypeName() != null ? voucher.voucherTypeName() : "VOUCHER")
            + " #" + (voucher.voucherNumber() != null ? voucher.voucherNumber() : "DRAFT");
        String periodOrDate = voucher.voucherDate() != null ? voucher.voucherDate().toString() : "";
        String digest = computeVerificationDigest(
            companyId + "|" + voucher.id() + "|" + docCode + "|" + voucher.totalDebit() + "|" + voucher.versionNo()
        );

        String qrPayload = null;
        if (config.showSignedQr()) {
            if (statMeta.signedQrCode() != null && !statMeta.signedQrCode().isBlank()) {
                qrPayload = statMeta.signedQrCode();
            } else if (statMeta.irn() != null && !statMeta.irn().isBlank()) {
                qrPayload = "IRN:" + statMeta.irn() + "|DOC:" + docCode + "|AMT:" + voucher.totalDebit();
            } else if ("SALES".equals(voucher.voucherTypeCategory()) || "PURCHASE_ORDER".equals(voucher.voucherTypeCategory())) {
                qrPayload = "MC-VCH|" + (header.companyGstin() != null ? header.companyGstin() : header.companyCode())
                    + "|" + docCode + "|" + periodOrDate + "|" + voucher.totalDebit() + "|" + digest.substring(0, 16);
            }
        }

        return new PrintDocumentModel(
            header.companyName(),
            header.companyCode(),
            config.showGstinPan() ? header.companyGstin() : null,
            header.stateName(),
            docTitle + " (" + copiesLabel + ")",
            docCode,
            periodOrDate,
            rows,
            digest,
            effectivePaper,
            effectiveOrientation,
            config.accentColorHex(),
            effectiveWatermark,
            config.showCompanyLogo() ? config.companyLogoDataUri() : null,
            qrPayload,
            config.footerNote()
        );
    }

    public byte[] printReportPdf(
        MoneyCraftPrincipal principal,
        UUID companyId,
        String rawReportType,
        PrintDtos.ReportPrintRequest request
    ) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        String reportType = rawReportType == null ? "" : rawReportType.trim().toLowerCase(Locale.ROOT);
        if (!SUPPORTED_REPORTS.contains(reportType)) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-PDF-UNSUPPORTED-REPORT",
                "Unsupported Report Type",
                "Supported PDF report types: " + SUPPORTED_REPORTS
            );
        }

        if ("cheque-print".equals(reportType)) {
            PrintDtos.ReportPrintRequest chequeReq = request != null
                ? request
                : new PrintDtos.ReportPrintRequest(null, null, null, null, null, null, null, null, false, null, null);
            UUID bankId = chequeReq.bankLedgerId() != null ? chequeReq.bankLedgerId() : chequeReq.ledgerId();
            return printChequePdf(
                principal,
                companyId,
                new BankingDtos.ChequePrintPdfRequest(
                    bankId,
                    chequeReq.journalIds(),
                    chequeReq.leafIds(),
                    chequeReq.omitDate(),
                    Boolean.TRUE,
                    null
                )
            );
        }

        PrintDtos.PrintConfigDto config = loadEffectivePrintConfig(companyId);
        CompanyPrintHeader header = loadCompanyPrintHeader(companyId, null, null);
        PrintDtos.ReportPrintRequest req = request != null
            ? request
            : new PrintDtos.ReportPrintRequest(null, null, null, null, null, null, null, null, false, null, null);
        boolean includeOpt = Boolean.TRUE.equals(req.includeOptional());
        boolean includePostDated = Boolean.TRUE.equals(req.includePostDated());
        String roundingScale = req.roundingScale() != null && !req.roundingScale().isBlank()
            ? req.roundingScale()
            : "UNITS";

        List<PrintSectionRow> rows = new ArrayList<>();
        String title;
        String codeLabel;
        String dateBanner;
        String summarySeed;

        switch (reportType) {
            case "trial-balance" -> {
                ReportingDtos.TrialBalanceReportDto tb = financialStatementService.getTrialBalance(
                    principal, companyId, req.fromDate(), req.toDate(), includeOpt, includePostDated, roundingScale
                );
                title = "TRIAL BALANCE";
                codeLabel = "RPT-TB-" + tb.roundingScale();
                dateBanner = tb.fromDate() + " to " + tb.toDate();
                rows.add(PrintSectionRow.sectionHeader("PARTICULARS (GROUP / LEDGER)", "CODE", "CLOSING DR", "CLOSING CR"));
                if (tb.groupRows() != null && !tb.groupRows().isEmpty()) {
                    appendTrialBalanceHierarchy(rows, tb.groupRows(), 0);
                } else {
                    for (ReportingDtos.TrialBalanceRowDto lr : tb.ledgerRows()) {
                        rows.add(PrintSectionRow.itemLine(
                            lr.name(),
                            lr.code() != null && !lr.code().isBlank() ? lr.code() : lr.rowType(),
                            "\u20B9 " + formatSignedDisplay(lr.closingDebit()),
                            "\u20B9 " + formatSignedDisplay(lr.closingCredit())
                        ));
                    }
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total Closing Trial Balance (Balanced=" + tb.isBalanced() + ")",
                    "DR \u20B9 " + formatSignedDisplay(tb.totalClosingDebit()),
                    "CR \u20B9 " + formatSignedDisplay(tb.totalClosingCredit())
                ));
                summarySeed = tb.totalClosingDebit() + "|" + tb.totalClosingCredit();
            }
            case "profit-and-loss" -> {
                ReportingDtos.ProfitAndLossReportDto pnl = financialStatementService.getProfitAndLoss(
                    principal, companyId, req.fromDate(), req.toDate(), includeOpt, includePostDated,
                    req.format(), roundingScale
                );
                title = "TRADING & PROFIT & LOSS ACCOUNT";
                codeLabel = "RPT-PNL-" + pnl.roundingScale();
                dateBanner = pnl.fromDate() + " to " + pnl.toDate();
                rows.add(PrintSectionRow.sectionHeader("TRADING ACCOUNT (DEBIT / EXPENSES)", "CODE", "% SALES", "AMOUNT"));
                for (ReportingDtos.FinancialStatementLineDto l : pnl.tradingDebitLines()) {
                    rows.add(PrintSectionRow.itemLine(
                        l.name(), l.code() != null ? l.code() : "TRD-DR",
                        l.pctOfSales() != null ? l.pctOfSales() + "%" : "DEBIT",
                        "\u20B9 " + formatSignedDisplay(l.amount())
                    ));
                    appendStatementChildren(rows, l.children(), 1);
                }
                rows.add(PrintSectionRow.sectionHeader("TRADING ACCOUNT (CREDIT / INCOME)", "CODE", "% SALES", "AMOUNT"));
                for (ReportingDtos.FinancialStatementLineDto l : pnl.tradingCreditLines()) {
                    rows.add(PrintSectionRow.itemLine(
                        l.name(), l.code() != null ? l.code() : "TRD-CR",
                        l.pctOfSales() != null ? l.pctOfSales() + "%" : "CREDIT",
                        "\u20B9 " + formatSignedDisplay(l.amount())
                    ));
                    appendStatementChildren(rows, l.children(), 1);
                }
                rows.add(PrintSectionRow.sectionHeader("PROFIT & LOSS ACCOUNT", "CODE", "SIDE", "AMOUNT"));
                for (ReportingDtos.FinancialStatementLineDto l : pnl.pnlDebitLines()) {
                    rows.add(PrintSectionRow.itemLine(
                        l.name(), l.code() != null ? l.code() : "PNL-DR", "DEBIT",
                        "\u20B9 " + formatSignedDisplay(l.amount())
                    ));
                    appendStatementChildren(rows, l.children(), 1);
                }
                for (ReportingDtos.FinancialStatementLineDto l : pnl.pnlCreditLines()) {
                    rows.add(PrintSectionRow.itemLine(
                        l.name(), l.code() != null ? l.code() : "PNL-CR", "CREDIT",
                        "\u20B9 " + formatSignedDisplay(l.amount())
                    ));
                    appendStatementChildren(rows, l.children(), 1);
                }
                rows.add(PrintSectionRow.totalLine(
                    "Gross Profit: \u20B9 " + formatSignedDisplay(pnl.grossProfit()) + " | Net Profit",
                    "NET",
                    "\u20B9 " + formatSignedDisplay(pnl.signedNetProfit())
                ));
                summarySeed = pnl.grossProfit() + "|" + pnl.signedNetProfit();
            }
            case "balance-sheet" -> {
                LocalDate bsDate = req.asOfDate() != null ? req.asOfDate() : req.toDate();
                ReportingDtos.BalanceSheetReportDto bs = financialStatementService.getBalanceSheet(
                    principal, companyId, bsDate, req.format(), includeOpt, includePostDated, roundingScale
                );
                title = "BALANCE SHEET";
                codeLabel = "RPT-BS-" + bs.format();
                dateBanner = "As at " + bs.asOfDate();
                rows.add(PrintSectionRow.sectionHeader("LIABILITIES & EQUITY", "SCH-III", "SIDE", "AMOUNT"));
                for (ReportingDtos.FinancialStatementLineDto l : bs.liabilityLines()) {
                    rows.add(PrintSectionRow.itemLine(
                        l.name(),
                        l.code() != null ? l.code() : "LIAB",
                        "LIABILITIES",
                        "\u20B9 " + formatSignedDisplay(l.amount())
                    ));
                    appendStatementChildren(rows, l.children(), 1);
                }
                rows.add(PrintSectionRow.sectionHeader("ASSETS", "SCH-III", "SIDE", "AMOUNT"));
                for (ReportingDtos.FinancialStatementLineDto a : bs.assetLines()) {
                    rows.add(PrintSectionRow.itemLine(
                        a.name(),
                        a.code() != null ? a.code() : "ASSET",
                        "ASSETS",
                        "\u20B9 " + formatSignedDisplay(a.amount())
                    ));
                    appendStatementChildren(rows, a.children(), 1);
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total Liabilities: \u20B9 " + formatSignedDisplay(bs.totalLiabilities()) + " | Total Assets",
                    "BALANCED=" + bs.isBalanced(),
                    "\u20B9 " + formatSignedDisplay(bs.totalAssets())
                ));
                summarySeed = bs.totalLiabilities() + "|" + bs.totalAssets();
            }
            case "schedule-iii" -> {
                LocalDate sDate = req.asOfDate() != null ? req.asOfDate() : req.toDate();
                String schScale = req.roundingScale() != null && !req.roundingScale().isBlank()
                    ? req.roundingScale()
                    : "ACTUAL";
                ReportingDtos.ScheduleIiiReportDto s3 = financialStatementService.getScheduleIii(
                    principal, companyId, sDate, req.comparativeAsOfDate(), req.entityFormat(), schScale,
                    includeOpt, includePostDated
                );
                title = "MCA SCHEDULE III FINANCIAL STATEMENTS (" + s3.entityFormat() + ")";
                codeLabel = "SCH3-" + s3.roundingScale();
                dateBanner = "As at " + s3.asOfDate();

                rows.add(PrintSectionRow.sectionHeader("PART I — BALANCE SHEET", "NOTE / CODE", "COMPARATIVE", "CURRENT"));
                for (ReportingDtos.ScheduleIiiLineDto l : s3.balanceSheetLines()) {
                    rows.add(PrintSectionRow.itemLine(
                        l.particulars(),
                        l.noteNo() != null ? "N-" + l.noteNo() + " " + l.lineCode() : l.lineCode(),
                        "\u20B9 " + formatSignedDisplay(l.comparativeAmount()),
                        "\u20B9 " + formatSignedDisplay(l.currentAmount())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total Equity & Liabilities / Total Assets",
                    "BAL=" + s3.isBalanced(),
                    "\u20B9 " + formatSignedDisplay(s3.totalAssets())
                ));

                rows.add(PrintSectionRow.sectionHeader("PART II — STATEMENT OF PROFIT & LOSS", "NOTE / CODE", "COMPARATIVE", "CURRENT"));
                for (ReportingDtos.ScheduleIiiLineDto l : s3.statementOfPnlLines()) {
                    if (l.isSubtotal()) {
                        rows.add(PrintSectionRow.totalLine(
                            l.particulars(),
                            l.lineCode(),
                            "\u20B9 " + formatSignedDisplay(l.currentAmount())
                        ));
                    } else {
                        rows.add(PrintSectionRow.itemLine(
                            l.particulars(),
                            l.noteNo() != null ? "N-" + l.noteNo() + " " + l.lineCode() : l.lineCode(),
                            "\u20B9 " + formatSignedDisplay(l.comparativeAmount()),
                            "\u20B9 " + formatSignedDisplay(l.currentAmount())
                        ));
                    }
                }

                if (s3.notes() != null && !s3.notes().isEmpty()) {
                    rows.add(PrintSectionRow.sectionHeader("PART III — NOTES TO ACCOUNTS", "NOTE", "COMPARATIVE", "CURRENT"));
                    for (ReportingDtos.ScheduleIiiNoteDto note : s3.notes()) {
                        rows.add(PrintSectionRow.itemLine(
                            "Note " + note.noteNo() + ": " + note.title(),
                            note.lineCode(),
                            "\u20B9 " + formatSignedDisplay(note.comparativeTotal()),
                            "\u20B9 " + formatSignedDisplay(note.currentTotal())
                        ));
                        if (note.items() != null) {
                            for (ReportingDtos.ScheduleIiiNoteItemDto item : note.items()) {
                                rows.add(PrintSectionRow.itemLine(
                                    "  " + item.name(),
                                    item.entityType() != null ? item.entityType() : "ITEM",
                                    "\u20B9 " + formatSignedDisplay(item.comparativeAmount()),
                                    "\u20B9 " + formatSignedDisplay(item.currentAmount())
                                ));
                            }
                        }
                    }
                }
                if (s3.unmappedLedgers() != null && !s3.unmappedLedgers().isEmpty()) {
                    rows.add(PrintSectionRow.proseNote(
                        "Warning: " + s3.unmappedLedgers().size() + " ledger(s) fell back to default Schedule III headings."
                    ));
                }
                summarySeed = s3.totalEquityAndLiabilities() + "|" + s3.totalAssets() + "|" + s3.netProfitForPeriod();
            }
            case "cash-flow" -> {
                ReportingDtos.CashFlowReportDto cf = financialStatementService.getCashFlow(
                    principal, companyId, req.fromDate(), req.toDate(), includeOpt, includePostDated, roundingScale
                );
                title = "CASH FLOW STATEMENT";
                codeLabel = "RPT-CF-" + cf.roundingScale();
                dateBanner = cf.fromDate() + " to " + cf.toDate();
                rows.add(PrintSectionRow.sectionHeader("CASH FLOW ACTIVITIES", "CATEGORY", "INFLOW / OUTFLOW", "NET FLOW"));
                for (ReportingDtos.CashFlowActivityRowDto a : cf.activities()) {
                    rows.add(PrintSectionRow.itemLine(
                        a.particulars(),
                        a.category(),
                        "\u20B9 " + formatSignedDisplay(a.inflow()) + " / \u20B9 " + formatSignedDisplay(a.outflow()),
                        "\u20B9 " + formatSignedDisplay(a.netFlow())
                    ));
                }
                rows.add(PrintSectionRow.sectionHeader("MONTHLY CASH FLOW SUMMARY", "PERIOD", "INFLOW / OUTFLOW", "CLOSING"));
                for (ReportingDtos.CashFlowMonthRowDto m : cf.monthlySummary()) {
                    rows.add(PrintSectionRow.itemLine(
                        m.monthLabel(),
                        m.fromDate() + ".." + m.toDate(),
                        "\u20B9 " + formatSignedDisplay(m.netFlow()),
                        "\u20B9 " + formatSignedDisplay(m.closingBalance())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Opening: \u20B9 " + formatSignedDisplay(cf.openingCashAndBank()) + " | Closing Cash & Bank",
                    "RECON=" + cf.isReconciled(),
                    "\u20B9 " + formatSignedDisplay(cf.closingCashAndBank())
                ));
                summarySeed = cf.openingCashAndBank() + "|" + cf.closingCashAndBank();
            }
            case "funds-flow" -> {
                ReportingDtos.FundsFlowReportDto ff = financialStatementService.getFundsFlow(
                    principal, companyId, req.fromDate(), req.toDate(), includeOpt, includePostDated, roundingScale
                );
                title = "FUNDS FLOW & WORKING CAPITAL STATEMENT";
                codeLabel = "RPT-FF-" + ff.roundingScale();
                dateBanner = ff.fromDate() + " to " + ff.toDate();
                rows.add(PrintSectionRow.sectionHeader("SOURCES OF FUNDS", "SIDE", "CATEGORY", "AMOUNT"));
                for (ReportingDtos.FundsFlowLineDto s : ff.sourcesOfFunds()) {
                    rows.add(PrintSectionRow.itemLine(
                        s.particulars(), "SOURCE", s.id(), "\u20B9 " + formatSignedDisplay(s.amount())
                    ));
                }
                rows.add(PrintSectionRow.sectionHeader("APPLICATION OF FUNDS", "SIDE", "CATEGORY", "AMOUNT"));
                for (ReportingDtos.FundsFlowLineDto a : ff.applicationOfFunds()) {
                    rows.add(PrintSectionRow.itemLine(
                        a.particulars(), "APPLICATION", a.id(), "\u20B9 " + formatSignedDisplay(a.amount())
                    ));
                }
                rows.add(PrintSectionRow.sectionHeader("WORKING CAPITAL CHANGES", "SECTION", "OPEN -> CLOSE", "WC IMPACT"));
                for (ReportingDtos.FundsFlowWorkingCapitalRowDto wc : ff.workingCapitalLines()) {
                    rows.add(PrintSectionRow.itemLine(
                        wc.particulars(),
                        wc.section(),
                        "\u20B9 " + formatSignedDisplay(wc.openingAmount()) + " -> \u20B9 " + formatSignedDisplay(wc.closingAmount()),
                        "\u20B9 " + formatSignedDisplay(wc.workingCapitalImpact())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total Sources: \u20B9 " + formatSignedDisplay(ff.totalSources()) + " | Total Applications",
                    "BAL=" + ff.isBalanced(),
                    "\u20B9 " + formatSignedDisplay(ff.totalApplications())
                ));
                summarySeed = ff.totalSources() + "|" + ff.totalApplications();
            }
            case "ratios" -> {
                ReportingDtos.RatioAnalysisReportDto r = financialStatementService.getRatios(
                    principal, companyId, req.fromDate(), req.toDate(), includeOpt, includePostDated, roundingScale
                );
                title = "RATIO ANALYSIS STATEMENT";
                codeLabel = "RPT-RATIO";
                dateBanner = r.fromDate() + " to " + r.toDate();
                rows.add(PrintSectionRow.sectionHeader("PRINCIPAL GROUPS & RATIOS", "CODE", "TYPE", "VALUE"));
                for (ReportingDtos.RatioAnalysisItemDto item : r.items()) {
                    String formattedVal = "AMOUNT".equals(item.unit())
                        ? "\u20B9 " + formatSignedDisplay(item.value())
                        : ("PERCENT".equals(item.unit()) ? item.value() + " %" : item.value());
                    rows.add(PrintSectionRow.itemLine(item.label(), item.code(), item.side(), formattedVal));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Working Capital / Current Ratio " + r.currentRatio(),
                    "ROI=" + r.returnOnInvestmentPct() + "%",
                    "\u20B9 " + formatSignedDisplay(r.workingCapital())
                ));
                summarySeed = r.workingCapital() + "|" + r.currentRatio() + "|" + r.netProfitPct();
            }
            case "day-book" -> {
                final int dayBookPageSize = 200;
                final int dayBookMaxRows = 1000;
                List<VoucherDtos.VoucherSummaryDto> vouchers = new ArrayList<>();
                String nextCursor = null;
                boolean hasMore = true;
                while (hasMore && vouchers.size() < dayBookMaxRows) {
                    int pageLimit = Math.min(dayBookPageSize, dayBookMaxRows - vouchers.size());
                    CursorPage<VoucherDtos.VoucherSummaryDto> page = voucherService.listVouchers(
                        principal, companyId, req.fromDate(), req.toDate(),
                        null, null, null, null, includeOpt, true, pageLimit, nextCursor
                    );
                    vouchers.addAll(page.items());
                    hasMore = page.hasMore()
                        && !page.items().isEmpty()
                        && page.nextCursor() != null
                        && !page.nextCursor().isBlank();
                    nextCursor = page.nextCursor();
                }
                title = "DAY BOOK REGISTER";
                codeLabel = "RPT-DAYBOOK";
                dateBanner = (req.fromDate() != null ? req.fromDate().toString() : "Start")
                    + " to " + (req.toDate() != null ? req.toDate().toString() : "Current");
                rows.add(PrintSectionRow.sectionHeader("PARTICULARS & TYPE", "VCH NO / DATE", "STATUS", "DEBIT AMOUNT"));
                for (VoucherDtos.VoucherSummaryDto v : vouchers) {
                    rows.add(PrintSectionRow.itemLine(
                        (v.primaryParticulars() != null ? v.primaryParticulars() : v.voucherTypeName())
                            + " [" + v.voucherTypeName() + "]",
                        (v.voucherNumber() != null ? v.voucherNumber() : "-") + " " + v.voucherDate(),
                        v.status(),
                        "\u20B9 " + formatSignedDisplay(v.totalDebit())
                    ));
                }
                String exactTotalDebit = sumDayBookDebit(vouchers, header.currencyScale());
                rows.add(PrintSectionRow.totalLine(
                    "Total Day Book Vouchers",
                    "COUNT=" + vouchers.size(),
                    "\u20B9 " + formatSignedDisplay(exactTotalDebit)
                ));
                summarySeed = "DAYBOOK|" + vouchers.size() + "|" + exactTotalDebit;
            }
            case "ledger", "ledger-statement", "group-summary", "account-books", "account-book" -> {
                String resolvedBookType = req.bookType();
                if (resolvedBookType == null || resolvedBookType.isBlank()) {
                    resolvedBookType = switch (reportType) {
                        case "ledger", "ledger-statement" -> "LEDGER_VOUCHERS";
                        case "group-summary" -> "GROUP_SUMMARY";
                        default -> "CASH_BANK_SUMMARY";
                    };
                }
                ReportingDtos.AccountBookReportDto ab = requireLevel3Service().getAccountBooks(
                    principal, companyId, resolvedBookType, req.groupId(), req.ledgerId(),
                    req.fromDate(), req.toDate(), Boolean.TRUE.equals(req.columnar()),
                    includeOpt, includePostDated, roundingScale
                );
                title = ab.title().toUpperCase(Locale.ROOT);
                codeLabel = "RPT-" + ab.bookType();
                dateBanner = ab.fromDate() + " to " + ab.toDate();
                if (ab.summaryRows() != null && !ab.summaryRows().isEmpty()) {
                    rows.add(PrintSectionRow.sectionHeader("GROUP / LEDGER SUMMARY", "TYPE", "CLOSING DR", "CLOSING CR"));
                    for (ReportingDtos.AccountBookSummaryRowDto sr : ab.summaryRows()) {
                        rows.add(PrintSectionRow.itemLine(
                            sr.name(), sr.rowType(),
                            "\u20B9 " + formatSignedDisplay(sr.closingDebit()),
                            "\u20B9 " + formatSignedDisplay(sr.closingCredit())
                        ));
                        if (sr.children() != null) {
                            for (ReportingDtos.AccountBookSummaryRowDto ch : sr.children()) {
                                rows.add(PrintSectionRow.itemLine(
                                    "  " + ch.name(), ch.rowType(),
                                    "\u20B9 " + formatSignedDisplay(ch.closingDebit()),
                                    "\u20B9 " + formatSignedDisplay(ch.closingCredit())
                                ));
                            }
                        }
                    }
                }
                if (ab.voucherRows() != null && !ab.voucherRows().isEmpty()) {
                    rows.add(PrintSectionRow.sectionHeader("VOUCHER REGISTER", "VCH NO / DATE", "DEBIT / CREDIT", "RUNNING BAL"));
                    for (ReportingDtos.AccountBookVoucherRowDto vr : ab.voucherRows()) {
                        rows.add(PrintSectionRow.itemLine(
                            vr.particulars(),
                            (vr.voucherNumber() != null ? vr.voucherNumber() : "-") + " " + vr.voucherDate(),
                            "\u20B9 " + formatSignedDisplay(vr.debitAmount()) + " / \u20B9 " + formatSignedDisplay(vr.creditAmount()),
                            "\u20B9 " + formatSignedDisplay(vr.runningBalance()) + " " + vr.runningSide()
                        ));
                    }
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total (Vouchers=" + ab.voucherCount() + ")",
                    "DR \u20B9 " + formatSignedDisplay(ab.totalDebit()),
                    "CR \u20B9 " + formatSignedDisplay(ab.totalCredit())
                ));
                summarySeed = ab.bookType() + "|" + ab.totalDebit() + "|" + ab.totalCredit();
            }
            case "cost-centres" -> {
                ReportingDtos.CostCentreReportDto cc = requireLevel3Service().getCostCentres(
                    principal, companyId, req.view(), req.costCategoryId(), req.costCentreId(),
                    req.ledgerId(), req.groupId(), req.fromDate(), req.toDate(),
                    includeOpt, includePostDated, roundingScale
                );
                title = cc.title().toUpperCase(Locale.ROOT);
                codeLabel = "RPT-CC-" + cc.view();
                dateBanner = cc.fromDate() + " to " + cc.toDate();
                rows.add(PrintSectionRow.sectionHeader("COST CATEGORY / CENTRE", "TYPE", "DEBIT / CREDIT", "CLOSING"));
                for (ReportingDtos.CostCentreReportRowDto r : cc.rows()) {
                    rows.add(PrintSectionRow.itemLine(
                        r.name(), r.rowType(),
                        "\u20B9 " + formatSignedDisplay(r.debitTotal()) + " / \u20B9 " + formatSignedDisplay(r.creditTotal()),
                        "\u20B9 " + formatSignedDisplay(r.closingBalance()) + " " + r.closingSide()
                    ));
                    if (r.children() != null) {
                        for (ReportingDtos.CostCentreReportRowDto ch : r.children()) {
                            rows.add(PrintSectionRow.itemLine(
                                "  " + ch.name(), ch.rowType(),
                                "\u20B9 " + formatSignedDisplay(ch.debitTotal()) + " / \u20B9 " + formatSignedDisplay(ch.creditTotal()),
                                "\u20B9 " + formatSignedDisplay(ch.closingBalance()) + " " + ch.closingSide()
                            ));
                        }
                    }
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total Cost Centre Allocations",
                    cc.netSide(),
                    "\u20B9 " + formatSignedDisplay(cc.netBalance())
                ));
                summarySeed = cc.totalDebit() + "|" + cc.totalCredit();
            }
            case "statistics" -> {
                ReportingDtos.StatisticsReportDto st = requireLevel3Service().getStatistics(
                    principal, companyId, req.fromDate(), req.toDate()
                );
                title = "STATISTICS — TYPES OF VOUCHERS & ACCOUNTS";
                codeLabel = "RPT-STATS";
                dateBanner = st.fromDate() + " to " + st.toDate();
                rows.add(PrintSectionRow.sectionHeader("VOUCHER TYPE", "CATEGORY", "POSTED / OPT / PD", "TOTAL"));
                for (ReportingDtos.StatisticsVoucherTypeRowDto vt : st.voucherTypeCounts()) {
                    rows.add(PrintSectionRow.itemLine(
                        vt.name(), vt.baseCategory(),
                        vt.postedCount() + " / " + vt.optionalCount() + " / " + vt.postDatedCount(),
                        Long.toString(vt.totalCount())
                    ));
                }
                rows.add(PrintSectionRow.sectionHeader("ACCOUNT & INVENTORY MASTERS", "CODE", "ROUTE", "COUNT"));
                for (ReportingDtos.StatisticsMasterCountRowDto mc : st.masterCounts()) {
                    rows.add(PrintSectionRow.itemLine(mc.name(), mc.code(), "MASTER", Long.toString(mc.count())));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total Vouchers (Posted=" + st.totalPostedVouchers() + ", Post-Dated=" + st.totalPostDatedVouchers() + ")",
                    "MASTERS=" + st.totalMasterTypes(),
                    "\u20B9 0.00 | COUNT=" + st.totalVouchers()
                ));
                summarySeed = st.totalVouchers() + "|" + st.totalMasterTypes();
            }
            case "exceptions" -> {
                ReportingDtos.ExceptionReportDto ex = requireLevel3Service().getExceptions(
                    principal, companyId, req.type(), req.fromDate(), req.toDate(), req.asOfDate()
                );
                title = "EXCEPTION REPORT — " + ex.title().toUpperCase(Locale.ROOT);
                codeLabel = "RPT-EXC-" + ex.type();
                dateBanner = ex.fromDate() + " to " + ex.toDate();
                rows.add(PrintSectionRow.sectionHeader("PARTICULARS", "REF / DATE", "STATUS", "AMOUNT"));
                for (ReportingDtos.ExceptionReportRowDto r : ex.rows()) {
                    rows.add(PrintSectionRow.itemLine(
                        r.particulars(),
                        (r.referenceNumber() != null ? r.referenceNumber() : r.entityType()) + " " + r.date(),
                        r.status() != null ? r.status() : "-",
                        "\u20B9 " + formatSignedDisplay(r.balanceOrAmount())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total Exceptions Listed",
                    "ROWS=" + ex.rowCount(),
                    "\u20B9 " + formatSignedDisplay(ex.totalAmount())
                ));
                summarySeed = ex.type() + "|" + ex.rowCount() + "|" + ex.totalAmount();
            }
            case "stock-summary" -> {
                SupplyChainReportDtos.StockSummaryReportDto ss = valuationService.getStockSummary(
                    principal, companyId, req.fromDate(), req.toDate(), req.stockGroupId(), req.valuationMethodOverride()
                );
                title = "STOCK SUMMARY STATEMENT";
                codeLabel = "RPT-STOCK";
                dateBanner = ss.fromDate() + " to " + ss.toDate();
                rows.add(PrintSectionRow.sectionHeader("STOCK ITEM", "HSN / METHOD", "CLOSING QTY", "CLOSING VALUE"));
                for (SupplyChainReportDtos.StockSummaryItemDto item : ss.items()) {
                    rows.add(PrintSectionRow.itemLine(
                        item.stockItemName(),
                        (item.hsnSacCode() != null ? item.hsnSacCode() : "-") + " / " + item.costingMethod(),
                        item.closingQty() + " " + item.uomSymbol(),
                        "\u20B9 " + formatSignedDisplay(item.closingValue())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total Closing Inventory Value",
                    "QTY=" + ss.totalClosingQty(),
                    "\u20B9 " + formatSignedDisplay(ss.totalClosingValue())
                ));
                summarySeed = ss.totalClosingValue();
            }
            case "stock-query" -> {
                ReportingDtos.StockQueryReportDto sq = requireLevel3Service().getStockQuery(
                    principal, companyId, req.stockItemId(), req.fromDate(), req.toDate()
                );
                title = "STOCK QUERY — " + sq.stockItemName().toUpperCase(Locale.ROOT);
                codeLabel = "RPT-STKQUERY";
                dateBanner = sq.fromDate() + " to " + sq.toDate();
                rows.add(PrintSectionRow.kv("Stock Item", sq.stockItemName() + " (" + sq.costingMethod() + ")",
                    sq.hsnSacCode() != null ? sq.hsnSacCode() : "-"));
                rows.add(PrintSectionRow.sectionHeader("STOCK MOVEMENTS", "VCH NO / DATE", "DIR / QTY", "VALUE"));
                for (ReportingDtos.StockQueryMovementRowDto mv : sq.movements()) {
                    rows.add(PrintSectionRow.itemLine(
                        mv.particulars(),
                        (mv.voucherNumber() != null ? mv.voucherNumber() : "-") + " " + mv.voucherDate(),
                        mv.movementDirection() + " " + mv.quantity(),
                        "\u20B9 " + formatSignedDisplay(mv.value())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Closing Stock (" + sq.closingQty() + " " + sq.uomSymbol() + " @ \u20B9 " + sq.closingRate() + ")",
                    "ATP=" + sq.availableToPromiseQty(),
                    "\u20B9 " + formatSignedDisplay(sq.closingValue())
                ));
                summarySeed = sq.stockItemId() + "|" + sq.closingValue();
            }
            case "godown-summary" -> {
                LocalDate gDate = req.asOfDate() != null ? req.asOfDate() : req.toDate();
                SupplyChainReportDtos.GodownSummaryReportDto gs = valuationService.getGodownSummary(
                    principal, companyId, null, req.fromDate(), gDate
                );
                title = "GODOWN SUMMARY STATEMENT";
                codeLabel = "RPT-GODOWN";
                dateBanner = "As at " + gs.asOfDate();
                rows.add(PrintSectionRow.sectionHeader("GODOWN / ITEM", "UOM", "CLOSING QTY", "CLOSING VALUE"));
                for (SupplyChainReportDtos.GodownSummaryRowDto gr : gs.rows()) {
                    rows.add(PrintSectionRow.itemLine(
                        gr.godownName() + " — " + gr.stockItemName(),
                        gr.uomSymbol(),
                        gr.closingQty() + " " + gr.uomSymbol(),
                        "\u20B9 " + formatSignedDisplay(gr.closingValue())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total Godown Inventory Value",
                    "ROWS=" + gs.rows().size(),
                    "\u20B9 " + formatSignedDisplay(gs.totalClosingValue())
                ));
                summarySeed = gs.totalClosingValue();
            }
            case "batch-ageing" -> {
                LocalDate bDate = req.asOfDate() != null ? req.asOfDate() : req.toDate();
                SupplyChainReportDtos.BatchAgeingReportDto ba = valuationService.getBatchAgeing(
                    principal, companyId, req.stockItemId(), bDate
                );
                title = "BATCH AGEING & EXPIRY STATEMENT";
                codeLabel = "RPT-BATCH";
                dateBanner = "As at " + ba.asOfDate();
                rows.add(PrintSectionRow.sectionHeader("ITEM / BATCH", "EXPIRY / STATUS", "CLOSING QTY", "CLOSING VALUE"));
                BigDecimal totalVal = BigDecimal.ZERO;
                for (SupplyChainReportDtos.BatchAgeingRowDto b : ba.batches()) {
                    totalVal = totalVal.add(parseDec(b.closingValue()));
                    rows.add(PrintSectionRow.itemLine(
                        b.stockItemName() + " [" + b.batchName() + "]",
                        (b.expiryDate() != null ? b.expiryDate().toString() : "NO-EXP") + " " + b.expiryStatus(),
                        b.closingQty(),
                        "\u20B9 " + formatSignedDisplay(b.closingValue())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total Batches (Expired=" + ba.expiredCount() + ", Soon=" + ba.expiringSoonCount() + ")",
                    "COUNT=" + ba.batches().size(),
                    "\u20B9 " + formatSignedDisplay(ExactMoneyValidator.formatExactScale(totalVal, header.currencyScale()))
                ));
                summarySeed = ba.batches().size() + "|" + totalVal;
            }
            case "movement-analysis" -> {
                SupplyChainReportDtos.MovementAnalysisReportDto ma = valuationService.getMovementAnalysis(
                    principal, companyId, req.stockItemId(), req.fromDate(), req.toDate()
                );
                title = "MOVEMENT ANALYSIS — " + (ma.stockItemName() != null ? ma.stockItemName().toUpperCase(Locale.ROOT) : "ALL ITEMS");
                codeLabel = "RPT-MOVEMENT";
                dateBanner = ma.fromDate() + " to " + ma.toDate();
                rows.add(PrintSectionRow.sectionHeader("PARTICULARS", "VCH NO / DATE", "DIR / QTY", "VALUE"));
                for (SupplyChainReportDtos.MovementAnalysisVoucherRowDto m : ma.movements()) {
                    rows.add(PrintSectionRow.itemLine(
                        m.particulars(),
                        (m.voucherNumber() != null ? m.voucherNumber() : "-") + " " + m.voucherDate(),
                        m.movementDirection() + " " + m.quantity(),
                        "\u20B9 " + formatSignedDisplay(m.value())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Inward \u20B9 " + formatSignedDisplay(ma.inwardValue()) + " | Outward",
                    "QTY IN/OUT=" + ma.inwardQty() + "/" + ma.outwardQty(),
                    "\u20B9 " + formatSignedDisplay(ma.outwardValue())
                ));
                summarySeed = ma.inwardValue() + "|" + ma.outwardValue();
            }
            case "bills-pending" -> {
                LocalDate oDate = req.asOfDate() != null ? req.asOfDate() : req.toDate();
                String orderType = req.type() != null && !req.type().isBlank() ? req.type() : "SALES_ORDER";
                List<SupplyChainReportDtos.OpenOrderLineDto> openOrders = valuationService.listOpenOrders(
                    principal, companyId, orderType, req.ledgerId(), "OPEN", req.stockGroupId(), req.stockItemId(), oDate
                );
                title = "OPEN ORDERS / BILLS PENDING (" + orderType + ")";
                codeLabel = "RPT-ORDERS";
                dateBanner = oDate != null ? "As at " + oDate : "Current";
                rows.add(PrintSectionRow.sectionHeader("PARTY / STOCK ITEM", "ORDER NO / DUE", "PENDING QTY", "PENDING VALUE"));
                BigDecimal totalPend = BigDecimal.ZERO;
                for (SupplyChainReportDtos.OpenOrderLineDto o : openOrders) {
                    totalPend = totalPend.add(parseDec(o.pendingValue()));
                    rows.add(PrintSectionRow.itemLine(
                        o.partyLedgerName() + " — " + o.stockItemName(),
                        o.orderNo() + (o.dueDate() != null ? " (" + o.dueDate() + ")" : ""),
                        o.pendingQty(),
                        "\u20B9 " + formatSignedDisplay(o.pendingValue())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total Pending Order Value",
                    "LINES=" + openOrders.size(),
                    "\u20B9 " + formatSignedDisplay(ExactMoneyValidator.formatExactScale(totalPend, header.currencyScale()))
                ));
                summarySeed = orderType + "|" + openOrders.size() + "|" + totalPend;
            }
            case "gstr-1", "gstr1" -> {
                StatutoryDtos.Gstr1ReportDto g1 = requireService(gstReturnsAndImsService, "GST Returns")
                    .getGstr1(principal, companyId, req.fromDate(), req.toDate(), req.gstRegistrationId());
                title = "GSTR-1 OUTWARD SUPPLIES RETURN";
                codeLabel = "STAT-GSTR1-" + (g1.gstin() != null ? g1.gstin() : "ALL");
                dateBanner = g1.fromDate() + " to " + g1.toDate();
                rows.add(PrintSectionRow.codeMeta("Filing GSTIN", g1.gstin() != null ? g1.gstin() : "UNREGISTERED"));
                rows.add(PrintSectionRow.sectionHeader("GSTR-1 SECTION", "COUNT", "TAXABLE VALUE", "TOTAL TAX"));
                rows.add(PrintSectionRow.itemLine("Table 4A/4B - B2B Supplies", "B2B:" + g1.b2b().size(),
                    "\u20B9 " + formatSignedDisplay(sumGstr1Field(g1.b2b(), StatutoryDtos.Gstr1B2bRowDto::taxableValue)),
                    "\u20B9 " + formatSignedDisplay(sumGstr1B2bTax(g1.b2b()))));
                rows.add(PrintSectionRow.itemLine("Table 5 - B2CL Large (> 2.5L)", "B2CL:" + g1.b2cl().size(),
                    "\u20B9 " + formatSignedDisplay(sumGstr1Field(g1.b2cl(), StatutoryDtos.Gstr1B2clRowDto::taxableValue)),
                    "\u20B9 " + formatSignedDisplay(sumGstr1B2clTax(g1.b2cl()))));
                rows.add(PrintSectionRow.itemLine("Table 7 - B2CS Small", "B2CS:" + g1.b2cs().size(),
                    "\u20B9 " + formatSignedDisplay(sumGstr1Field(g1.b2cs(), StatutoryDtos.Gstr1B2csRowDto::taxableValue)),
                    "\u20B9 " + formatSignedDisplay(sumGstr1B2csTax(g1.b2cs()))));
                rows.add(PrintSectionRow.itemLine("Table 9B - CDNR / CDNUR",
                    "CDN:" + (g1.cdnr().size() + g1.cdnur().size()),
                    "CDNR=" + g1.cdnr().size(), "CDNUR=" + g1.cdnur().size()));
                rows.add(PrintSectionRow.itemLine("Table 6A - Exports (EXP)", "EXP:" + g1.exp().size(),
                    "\u20B9 " + formatSignedDisplay(sumGstr1Field(g1.exp(), StatutoryDtos.Gstr1ExportRowDto::taxableValue)),
                    "AT=" + g1.at().size() + "/EX=" + g1.exempt().size()));
                rows.add(PrintSectionRow.sectionHeader("HSN SUMMARY (B2B / B2C)", "HSN/UQC", "TAXABLE VALUE", "TOTAL TAX"));
                for (StatutoryDtos.Gstr1HsnSummaryRowDto h : g1.hsnB2b()) {
                    BigDecimal hTax = parseDec(h.igstAmount()).add(parseDec(h.cgstAmount()))
                        .add(parseDec(h.sgstAmount())).add(parseDec(h.cessAmount()));
                    rows.add(PrintSectionRow.itemLine(
                        "B2B " + h.description(), h.hsnSacCode() + "/" + h.uqcCode(),
                        "\u20B9 " + formatSignedDisplay(h.taxableValue()),
                        "\u20B9 " + formatSignedDisplay(ExactMoneyValidator.formatExactScale(hTax, 2))
                    ));
                }
                for (StatutoryDtos.Gstr1HsnSummaryRowDto h : g1.hsnB2c()) {
                    BigDecimal hTax = parseDec(h.igstAmount()).add(parseDec(h.cgstAmount()))
                        .add(parseDec(h.sgstAmount())).add(parseDec(h.cessAmount()));
                    rows.add(PrintSectionRow.itemLine(
                        "B2C " + h.description(), h.hsnSacCode() + "/" + h.uqcCode(),
                        "\u20B9 " + formatSignedDisplay(h.taxableValue()),
                        "\u20B9 " + formatSignedDisplay(ExactMoneyValidator.formatExactScale(hTax, 2))
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "GSTR-1 Total (Taxable \u20B9 " + formatSignedDisplay(g1.totalTaxableValue()) + ")",
                    "UNCERTAIN=" + g1.uncertainCount(),
                    "\u20B9 " + formatSignedDisplay(g1.totalTax())
                ));
                summarySeed = g1.totalTaxableValue() + "|" + g1.totalTax();
            }
            case "gstr-2b", "gstr2b" -> {
                BigDecimal parsedTolerance = parseOptionalTolerance(req.tolerance());
                String toleranceParam = parsedTolerance != null ? parsedTolerance.toPlainString() : null;
                StatutoryDtos.Gstr2bReconciliationResponseDto g2b = requireService(gstReturnsAndImsService, "GSTR-2B")
                    .getGstr2bReconciliation(
                        principal, companyId, req.gstRegistrationId(), req.returnPeriod(), req.type(), toleranceParam
                    );
                title = "GSTR-2B ITC RECONCILIATION STATEMENT";
                codeLabel = "STAT-GSTR2B-" + g2b.returnPeriod();
                dateBanner = "Return Period " + g2b.returnPeriod() + " (Tolerance " + g2b.toleranceAmount() + ")";
                rows.add(PrintSectionRow.codeMeta("GSTIN", g2b.gstin() != null ? g2b.gstin() : "UNREGISTERED"));
                rows.add(PrintSectionRow.sectionHeader("RECONCILIATION BUCKET", "COUNT", "PORTAL ITC", "BOOKS ITC"));
                rows.add(PrintSectionRow.itemLine("Matched Invoices", "MATCHED:" + g2b.summary().matchedCount(),
                    "\u20B9 " + formatSignedDisplay(g2b.summary().portalTotalItc()),
                    "\u20B9 " + formatSignedDisplay(g2b.summary().booksTotalItc())));
                rows.add(PrintSectionRow.itemLine("Mismatched / Only in 2B / Only in Books",
                    "M:" + g2b.summary().mismatchedCount() + "/2B:" + g2b.summary().availableOnlyIn2bCount()
                        + "/B:" + g2b.summary().availableOnlyInBooksCount(),
                    "Tolerance \u20B9 " + g2b.toleranceAmount(),
                    "Diff \u20B9 " + formatSignedDisplay(g2b.summary().netItcDifference())));
                rows.add(PrintSectionRow.sectionHeader("SUPPLIER / INVOICE", "GSTIN / STATUS", "PORTAL ITC", "DIFFERENCE"));
                for (StatutoryDtos.Gstr2bReconciliationRowDto r : g2b.rows()) {
                    rows.add(PrintSectionRow.itemLine(
                        r.supplierName() + " (" + r.invoiceNumber() + ")",
                        r.matchStatus(),
                        "\u20B9 " + formatSignedDisplay(r.portalTotalItc()),
                        "\u20B9 " + formatSignedDisplay(r.taxDifference())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Net GSTR-2B vs Books ITC Difference",
                    "ROWS=" + g2b.rows().size(),
                    "\u20B9 " + formatSignedDisplay(g2b.summary().netItcDifference())
                ));
                summarySeed = g2b.returnPeriod() + "|" + g2b.summary().netItcDifference();
            }
            case "gstr-3b", "gstr3b" -> {
                StatutoryDtos.Gstr3bReportDto g3b = requireService(gstReturnsAndImsService, "GSTR-3B")
                    .getGstr3b(
                        principal, companyId, req.fromDate(), req.toDate(), req.returnPeriod(), req.gstRegistrationId()
                    );
                title = "GSTR-3B MONTHLY SUMMARY RETURN (RULE 88A)";
                codeLabel = "STAT-GSTR3B-" + g3b.returnPeriod();
                dateBanner = g3b.fromDate() + " to " + g3b.toDate() + " (" + g3b.returnPeriod() + ")";
                rows.add(PrintSectionRow.codeMeta("Filing GSTIN", g3b.gstin() != null ? g3b.gstin() : "UNREGISTERED"));
                rows.add(PrintSectionRow.sectionHeader("TABLE 3.1 / TABLE 4 SUMMARY", "TABLE", "TAXABLE VALUE", "TOTAL TAX"));
                rows.add(PrintSectionRow.itemLine("Outward Taxable Supplies", "3.1(a)",
                    "\u20B9 " + formatSignedDisplay(g3b.outwardTaxable().taxableValue()),
                    "\u20B9 " + formatSignedDisplay(g3b.outwardTaxable().totalTax())));
                rows.add(PrintSectionRow.itemLine("Outward Zero-Rated Supplies", "3.1(b)",
                    "\u20B9 " + formatSignedDisplay(g3b.outwardZeroRated().taxableValue()),
                    "\u20B9 " + formatSignedDisplay(g3b.outwardZeroRated().totalTax())));
                rows.add(PrintSectionRow.itemLine("Nil Rated / Exempt / Non-GST", "3.1(c/e)",
                    "\u20B9 " + formatSignedDisplay(g3b.outwardNilExempt().taxableValue()),
                    "\u20B9 " + formatSignedDisplay(g3b.outwardNonGst().taxableValue())));
                rows.add(PrintSectionRow.itemLine("Inward Reverse Charge (100% Cash)", "3.1(d)",
                    "\u20B9 " + formatSignedDisplay(g3b.inwardRcm().taxableValue()),
                    "\u20B9 " + formatSignedDisplay(g3b.inwardRcm().totalTax())));
                rows.add(PrintSectionRow.itemLine("Net Eligible ITC Available", "4(C)",
                    "\u20B9 " + formatSignedDisplay(g3b.eligibleItc().taxableValue()),
                    "\u20B9 " + formatSignedDisplay(g3b.eligibleItc().totalTax())));
                rows.add(PrintSectionRow.itemLine("ITC Reversed (Returns / IMS)", "4(B)",
                    "IMS-ACC=" + g3b.imsAcceptedCount(),
                    "\u20B9 " + formatSignedDisplay(g3b.itcReversed().totalTax())));
                rows.add(PrintSectionRow.sectionHeader("TABLE 6.1 PAYMENT OF TAX", "HEAD", "PAID VIA ITC", "PAID IN CASH"));
                for (StatutoryDtos.Gstr3bTable61TaxPaymentRowDto pRow : g3b.table61PaymentOfTax()) {
                    BigDecimal itcUsed = parseDec(pRow.paidThroughIgstItc()).add(parseDec(pRow.paidThroughCgstItc()))
                        .add(parseDec(pRow.paidThroughSgstItc())).add(parseDec(pRow.paidThroughCessItc()));
                    boolean isRcmRow = "REVERSE_CHARGE".equals(pRow.supplyCategory());
                    rows.add(PrintSectionRow.itemLine(
                        pRow.taxHead() + (isRcmRow ? " [Cash RCM]" : ""),
                        isRcmRow ? "RCM" : "REG",
                        "\u20B9 " + formatSignedDisplay(ExactMoneyValidator.formatExactScale(itcUsed, 2)),
                        "\u20B9 " + formatSignedDisplay(pRow.paidInCash())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Net Cash Tax Payable (Rule 88A)",
                    "UNCERTAIN=" + g3b.uncertainCount(),
                    "\u20B9 " + formatSignedDisplay(g3b.netTaxPayable().totalTax())
                ));
                summarySeed = g3b.returnPeriod() + "|" + g3b.netTaxPayable().totalTax();
            }
            case "gstr-9", "gstr9" -> {
                String resolvedSections = firstNonBlank(req.sections(), req.view(), "ALL_SECTIONS");
                StatutoryDtos.Gstr9ReportDto g9 = requireService(gstReturnsAndImsService, "GSTR-9")
                    .getGstr9(principal, companyId, req.fiscalYearId(), req.gstRegistrationId(), resolvedSections);
                title = "GSTR-9 ANNUAL GST RETURN";
                codeLabel = "STAT-GSTR9-" + g9.sections();
                dateBanner = g9.financialYearLabel();
                rows.add(PrintSectionRow.codeMeta("GSTIN", g9.gstin() != null ? g9.gstin() : "UNREGISTERED"));
                rows.add(PrintSectionRow.sectionHeader("ANNUAL TABLE DESCRIPTION", "CODE", "TAXABLE VALUE", "TOTAL TAX"));
                for (StatutoryDtos.Gstr9TableRowDto tr : g9.table4Outward()) {
                    rows.add(PrintSectionRow.itemLine(tr.description(), tr.tableCode(),
                        "\u20B9 " + formatSignedDisplay(tr.taxableValue()),
                        "\u20B9 " + formatSignedDisplay(sumGstr9RowTax(tr))));
                }
                for (StatutoryDtos.Gstr9TableRowDto tr : g9.table6ItcAvailed()) {
                    rows.add(PrintSectionRow.itemLine(tr.description(), tr.tableCode(),
                        "\u20B9 " + formatSignedDisplay(tr.taxableValue()),
                        "\u20B9 " + formatSignedDisplay(sumGstr9RowTax(tr))));
                }
                for (StatutoryDtos.Gstr9TableRowDto tr : g9.table8Reconciliation()) {
                    rows.add(PrintSectionRow.itemLine(tr.description(), tr.tableCode(),
                        "\u20B9 " + formatSignedDisplay(tr.taxableValue()),
                        "\u20B9 " + formatSignedDisplay(sumGstr9RowTax(tr))));
                }
                rows.add(PrintSectionRow.totalLine(
                    "GSTR-9 Net Tax Payable (Recon Diff \u20B9 " + formatSignedDisplay(g9.reconciliationDifference()) + ")",
                    "HSN=" + (g9.table17HsnOutward().size() + g9.table18HsnInward().size()),
                    "\u20B9 " + formatSignedDisplay(g9.netTaxPayable())
                ));
                summarySeed = g9.financialYearLabel() + "|" + g9.netTaxPayable();
            }
            case "ims" -> {
                List<StatutoryDtos.ImsInvoiceDto> imsList = requireService(gstReturnsAndImsService, "IMS")
                    .listImsInvoices(principal, companyId, req.returnPeriod(), req.gstRegistrationId());
                title = "INVOICE MANAGEMENT SYSTEM (IMS) RECONCILIATION";
                codeLabel = "STAT-IMS-" + (req.returnPeriod() != null ? req.returnPeriod() : "ALL");
                dateBanner = "Return Period " + (req.returnPeriod() != null ? req.returnPeriod() : "All Periods");
                rows.add(PrintSectionRow.sectionHeader("SUPPLIER / INVOICE", "DOC / ACTION", "PORTAL ITC", "REDUCTION"));
                BigDecimal totalPortalItc = BigDecimal.ZERO;
                BigDecimal totalRed = BigDecimal.ZERO;
                for (StatutoryDtos.ImsInvoiceDto inv : imsList) {
                    totalPortalItc = totalPortalItc.add(parseDec(inv.portalItcAmount()));
                    totalRed = totalRed.add(parseDec(inv.itcReductionAmount()));
                    rows.add(PrintSectionRow.itemLine(
                        inv.supplierName() + " (" + inv.invoiceNumber() + ")",
                        inv.docType() + "/" + inv.imsAction(),
                        "\u20B9 " + formatSignedDisplay(inv.portalItcAmount()),
                        "\u20B9 " + formatSignedDisplay(inv.itcReductionAmount())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total Portal ITC (Reduction \u20B9 " + formatSignedDisplay(ExactMoneyValidator.formatExactScale(totalRed, 2)) + ")",
                    "INVOICES=" + imsList.size(),
                    "\u20B9 " + formatSignedDisplay(ExactMoneyValidator.formatExactScale(totalPortalItc, 2))
                ));
                summarySeed = "IMS|" + imsList.size() + "|" + totalPortalItc;
            }
            case "einvoice-register" -> {
                List<StatutoryDtos.EinvoiceRegisterRowDto> einvRows = requireService(einvoiceAndEWayBillService, "e-Invoice")
                    .listEinvoiceRegister(
                        principal, companyId, req.fromDate(), req.toDate(), req.type(), req.gstRegistrationId()
                    );
                title = "NIC e-INVOICE (IRP v1.1) REGISTER";
                codeLabel = "STAT-EINV-REG";
                dateBanner = (req.fromDate() != null ? req.fromDate() : "Start") + " to "
                    + (req.toDate() != null ? req.toDate() : "Current");
                rows.add(PrintSectionRow.sectionHeader("VOUCHER / BUYER", "STATUS / ACK", "30D WINDOW", "INVOICE VALUE"));
                BigDecimal totalVal = BigDecimal.ZERO;
                for (StatutoryDtos.EinvoiceRegisterRowDto r : einvRows) {
                    totalVal = totalVal.add(parseDec(r.invoiceValue()));
                    rows.add(PrintSectionRow.itemLine(
                        r.voucherNumber() + " - " + r.partyName(),
                        r.irnStatus() + (r.ackNo() != null ? " #" + r.ackNo() : ""),
                        !r.within30DayWindow() ? "EXPIRED" : r.daysRemainingIn30DayWindow() + "d left",
                        "\u20B9 " + formatSignedDisplay(r.invoiceValue())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total e-Invoice Register Value",
                    "DOCS=" + einvRows.size(),
                    "\u20B9 " + formatSignedDisplay(ExactMoneyValidator.formatExactScale(totalVal, 2))
                ));
                summarySeed = "EINV|" + einvRows.size() + "|" + totalVal;
            }
            case "eway-bill-register" -> {
                List<StatutoryDtos.EwayBillRegisterRowDto> ewbRows = requireService(einvoiceAndEWayBillService, "e-Way Bill")
                    .listEwayBillRegister(
                        principal, companyId, req.fromDate(), req.toDate(), req.type(), req.gstRegistrationId()
                    );
                title = "NIC e-WAY BILL REGISTER";
                codeLabel = "STAT-EWB-REG";
                dateBanner = (req.fromDate() != null ? req.fromDate() : "Start") + " to "
                    + (req.toDate() != null ? req.toDate() : "Current");
                rows.add(PrintSectionRow.sectionHeader("VOUCHER / BUYER", "EWB / MODE", "VEHICLE / KM", "CONSIGNMENT"));
                BigDecimal totalVal = BigDecimal.ZERO;
                for (StatutoryDtos.EwayBillRegisterRowDto r : ewbRows) {
                    totalVal = totalVal.add(parseDec(r.consignmentValue()));
                    String modeStr = r.transportMode() != null ? r.transportMode() : "ROAD";
                    String vehStr = (r.vehicleNo() != null ? r.vehicleNo() : "-") + " / "
                        + (r.distanceKm() > 0 ? r.distanceKm() + "km" : "-");
                    rows.add(PrintSectionRow.itemLine(
                        r.voucherNumber() + " - " + r.partyName(),
                        (r.ewbNo() != null ? r.ewbNo() : r.status()) + "/" + modeStr,
                        vehStr,
                        "\u20B9 " + formatSignedDisplay(r.consignmentValue())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total e-Way Bill Register Value",
                    "DOCS=" + ewbRows.size(),
                    "\u20B9 " + formatSignedDisplay(ExactMoneyValidator.formatExactScale(totalVal, 2))
                ));
                summarySeed = "EWB|" + ewbRows.size() + "|" + totalVal;
            }
            case "tds-26q" -> {
                String q = req.quarter() != null && !req.quarter().isBlank() ? req.quarter() : "Q1";
                StatutoryDtos.TdsForm26qReportDto f26q = requireService(tdsAndEditLogService, "TDS Form 26Q")
                    .getForm26q(principal, companyId, q, req.fiscalYearId());
                title = "TDS QUARTERLY RETURN — FORM 26Q (" + f26q.quarter() + ")";
                codeLabel = "STAT-TDS-26Q-" + f26q.quarter();
                dateBanner = "AY " + f26q.assessmentYear() + " | Quarter " + f26q.quarter();
                rows.add(PrintSectionRow.sectionHeader("DEDUCTEE / VOUCHER", "SEC / PAN", "GROSS AMOUNT", "TDS DEDUCTED"));
                for (StatutoryDtos.TdsDeductionRowDto d : f26q.deductions()) {
                    rows.add(PrintSectionRow.itemLine(
                        d.deducteeName() + " (" + d.voucherNumber() + ")",
                        d.sectionCode() + "/" + (d.deducteePanMasked() != null ? d.deducteePanMasked() : d.deducteePan()),
                        "\u20B9 " + formatSignedDisplay(d.grossAmount()),
                        "\u20B9 " + formatSignedDisplay(d.tdsAmount())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Form 26Q Deposited \u20B9 " + formatSignedDisplay(f26q.totalTdsDeposited())
                        + " | Unpaid \u20B9 " + formatSignedDisplay(f26q.unpaidTdsAmount()),
                    "CHALLANS=" + f26q.challans().size(),
                    "\u20B9 " + formatSignedDisplay(f26q.totalTdsDeducted())
                ));
                summarySeed = "26Q|" + f26q.quarter() + "|" + f26q.totalTdsDeducted();
            }
            case "tcs-27eq", "tds-27eq" -> {
                String q = req.quarter() != null && !req.quarter().isBlank() ? req.quarter() : "Q1";
                StatutoryDtos.TdsForm26qReportDto f27eq = requireService(tdsAndEditLogService, "TCS Form 27EQ")
                    .getForm27eq(principal, companyId, q, req.fiscalYearId());
                title = "TCS QUARTERLY RETURN — FORM 27EQ (" + f27eq.quarter() + ")";
                codeLabel = "STAT-TCS-27EQ-" + f27eq.quarter();
                dateBanner = "AY " + f27eq.assessmentYear() + " | Quarter " + f27eq.quarter();
                rows.add(PrintSectionRow.sectionHeader("COLLECTEE / VOUCHER", "SEC / PAN", "TAXABLE BASE", "TCS COLLECTED"));
                for (StatutoryDtos.TdsDeductionRowDto d : f27eq.deductions()) {
                    rows.add(PrintSectionRow.itemLine(
                        d.deducteeName() + " (" + d.voucherNumber() + ")",
                        d.sectionCode() + "/" + (d.deducteePanMasked() != null ? d.deducteePanMasked() : d.deducteePan()),
                        "\u20B9 " + formatSignedDisplay(d.grossAmount()),
                        "\u20B9 " + formatSignedDisplay(d.tdsAmount())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Form 27EQ Deposited \u20B9 " + formatSignedDisplay(f27eq.totalTdsDeposited())
                        + " | Unpaid \u20B9 " + formatSignedDisplay(f27eq.unpaidTdsAmount()),
                    "CHALLANS=" + f27eq.challans().size(),
                    "\u20B9 " + formatSignedDisplay(f27eq.totalTdsDeducted())
                ));
                summarySeed = "27EQ|" + f27eq.quarter() + "|" + f27eq.totalTdsDeducted();
            }
            case "edit-log" -> {
                TdsAndEditLogService editSvc = requireService(tdsAndEditLogService, "MCA Edit Log");
                title = "MCA RULE 3(1) IMMUTABLE EDIT LOG REPORT";
                codeLabel = "STAT-MCA-EDITLOG";
                if (req.entityType() != null && !req.entityType().isBlank() && req.entityId() != null) {
                    List<StatutoryDtos.EditLogVersionDto> versions = editSvc.listEditLogVersions(
                        principal, companyId, req.entityType(), req.entityId()
                    );
                    dateBanner = req.entityType().toUpperCase(Locale.ROOT) + " " + req.entityId();
                    rows.add(PrintSectionRow.sectionHeader("VERSION / OPERATION", "SHA-256 PREFIX", "ACTOR", "TIMESTAMP"));
                    for (StatutoryDtos.EditLogVersionDto v : versions) {
                        String shaPrefix = v.snapshotSha256Hex() != null && v.snapshotSha256Hex().length() > 12
                            ? v.snapshotSha256Hex().substring(0, 12)
                            : v.snapshotSha256Hex();
                        rows.add(PrintSectionRow.itemLine(
                            "v" + v.versionNo() + " [" + v.operation() + "] Diffs=" + v.changedFields().size(),
                            shaPrefix != null ? shaPrefix : "",
                            v.actorUsername(),
                            v.occurredAt().toString()
                        ));
                    }
                    rows.add(PrintSectionRow.totalLine(
                        "Total Immutable Versions Recorded",
                        req.entityType().toUpperCase(Locale.ROOT),
                        "VERSIONS=" + versions.size()
                    ));
                    summarySeed = "EDITLOG|" + req.entityId() + "|" + versions.size();
                } else {
                    String resolvedOperation = firstNonBlank(req.operation(), req.type());
                    StatutoryDtos.EditLogExplorerResponseDto exp = editSvc.exploreEditLog(
                        principal, companyId, req.entityType(), resolvedOperation, null,
                        req.fromDate(), req.toDate(), null, null, 200
                    );
                    dateBanner = (req.fromDate() != null ? req.fromDate() : "All Time") + " to "
                        + (req.toDate() != null ? req.toDate() : "Current");
                    rows.add(PrintSectionRow.sectionHeader("ENTITY / LABEL", "TYPE / OP", "ACTOR", "VERSIONS"));
                    for (StatutoryDtos.EditLogExplorerItemDto item : exp.items()) {
                        rows.add(PrintSectionRow.itemLine(
                            item.entityLabel(),
                            item.entityType() + "/" + item.lastOperation(),
                            item.lastActorUsername(),
                            "v" + item.latestVersionNo() + " (" + item.versionCount() + ")"
                        ));
                    }
                    rows.add(PrintSectionRow.totalLine(
                        "Total Audited Entities Across 18 MCA Types",
                        "SHOWN=" + exp.items().size(),
                        "TOTAL=" + exp.totalReturned()
                    ));
                    summarySeed = "EDITLOG-EXP|" + exp.totalReturned();
                }
            }
            case "brs", "bank-reconciliation" -> {
                BankingAndBrsService bSvc = requireService(bankingAndBrsService, "Banking BRS");
                UUID targetBankId = req.bankLedgerId() != null ? req.bankLedgerId() : req.ledgerId();
                if (targetBankId == null) {
                    List<BankingDtos.BankLedgerBrsOverviewDto> overview = bSvc.listAllBanksBrsSummary(
                        principal, companyId, req.asOfDate() != null ? req.asOfDate() : req.toDate()
                    );
                    title = "BANK RECONCILIATION SUMMARY (ALL BANKS)";
                    codeLabel = "BNK-BRS-ALL";
                    dateBanner = "As at " + (req.asOfDate() != null ? req.asOfDate()
                        : (overview.isEmpty() ? LocalDate.now() : overview.getFirst().asOfDate()));
                    rows.add(PrintSectionRow.sectionHeader("BANK LEDGER", "IFSC / UNREC", "BOOK BALANCE", "BANK COMPUTED"));
                    BigDecimal sumBooks = BigDecimal.ZERO;
                    BigDecimal sumBank = BigDecimal.ZERO;
                    for (BankingDtos.BankLedgerBrsOverviewDto b : overview) {
                        sumBooks = sumBooks.add(parseDec(b.balanceAsPerCompanyBooks()));
                        sumBank = sumBank.add(parseDec(b.balanceAsPerBankComputed()));
                        rows.add(PrintSectionRow.itemLine(
                            b.bankLedgerName(),
                            (b.bankIfscCode() != null ? b.bankIfscCode() : b.groupName())
                                + " (U:" + b.unreconciledBookCount() + ")",
                            "\u20B9 " + formatSignedDisplay(b.balanceAsPerCompanyBooks()),
                            "\u20B9 " + formatSignedDisplay(b.balanceAsPerBankComputed())
                        ));
                    }
                    rows.add(PrintSectionRow.totalLine(
                        "Total Bank Books vs Computed Bank Balance",
                        "BANKS=" + overview.size(),
                        "\u20B9 " + formatSignedDisplay(
                            ExactMoneyValidator.formatExactScale(sumBank, header.currencyScale())
                        )
                    ));
                    summarySeed = "BRS-ALL|" + overview.size() + "|" + sumBooks + "|" + sumBank;
                } else {
                    BankingDtos.BrsSummaryDto brs = bSvc.getBrsSummary(
                        principal,
                        companyId,
                        targetBankId,
                        req.asOfDate() != null ? req.asOfDate() : req.toDate(),
                        req.fromDate(),
                        req.toDate(),
                        req.includeReconciled(),
                        Boolean.TRUE,
                        Boolean.TRUE,
                        Boolean.TRUE
                    );
                    title = "BANK RECONCILIATION STATEMENT";
                    codeLabel = "BNK-BRS";
                    dateBanner = (brs.fromDate() != null ? brs.fromDate() + " to " : "As at ") + brs.asOfDate();
                    rows.add(PrintSectionRow.kv("Bank Account", brs.bankLedgerName(),
                        brs.includeReconciled() ? "ALL+RECONCILED" : "UNRECONCILED"));
                    rows.add(PrintSectionRow.sectionHeader("PARTICULARS / PARTY", "VCH / INST NO", "BANK DATE / STATUS", "AMOUNT"));
                    List<BankingDtos.BrsAllocationRowDto> lines = brs.allocations() != null && !brs.allocations().isEmpty()
                        ? brs.allocations()
                        : brs.unreconciledAllocations();
                    for (BankingDtos.BrsAllocationRowDto row : lines) {
                        String code = (row.voucherNumber() != null ? row.voucherNumber() : "-")
                            + (row.instrumentNo() != null && !row.instrumentNo().isBlank()
                                ? " #" + row.instrumentNo() : "");
                        String bankStatus = row.bankersDate() != null
                            ? row.bankersDate() + " (" + row.side() + ")"
                            : "UNRECONCILED (" + row.side() + ")";
                        rows.add(PrintSectionRow.itemLine(
                            row.partyOrNarration() != null ? row.partyOrNarration() : row.voucherTypeName(),
                            code,
                            bankStatus,
                            "\u20B9 " + formatSignedDisplay(row.amount())
                        ));
                    }
                    rows.add(PrintSectionRow.itemLine(
                        "Balance as per Company Books", "BOOKS", "DR-CR",
                        "\u20B9 " + formatSignedDisplay(brs.balanceAsPerCompanyBooks())
                    ));
                    rows.add(PrintSectionRow.itemLine(
                        "Amounts not reflected in Bank (Debit / Credit)", "UNREC",
                        "DR \u20B9 " + formatSignedDisplay(brs.amountsNotReflectedInBankDr()),
                        "CR \u20B9 " + formatSignedDisplay(brs.amountsNotReflectedInBankCr())
                    ));
                    rows.add(PrintSectionRow.itemLine(
                        "Statement Closing Balance", "STMT", "CLOSING",
                        "\u20B9 " + formatSignedDisplay(brs.statementClosingBalance())
                    ));
                    rows.add(PrintSectionRow.totalLine(
                        "Balance as per Bank (Diff \u20B9 " + formatSignedDisplay(brs.differenceAmount()) + ")",
                        "BRS-NET",
                        "\u20B9 " + formatSignedDisplay(brs.balanceAsPerBankComputed())
                    ));
                    summarySeed = "BRS|" + brs.bankLedgerId() + "|" + brs.balanceAsPerCompanyBooks()
                        + "|" + brs.balanceAsPerBankComputed() + "|" + brs.differenceAmount();
                }
            }
            case "cheque-register" -> {
                Wave7BankingOperationsService w7 = requireService(wave7BankingOperationsService, "Wave 7 Banking");
                UUID targetBankId = req.bankLedgerId() != null ? req.bankLedgerId() : req.ledgerId();
                BankingDtos.ChequeRegisterResponseDto reg = w7.getChequeRegister(
                    principal, companyId, targetBankId, null, req.view(), null, null, null, null, null,
                    req.fromDate(), req.toDate()
                );
                title = "CHEQUE REGISTER (7-BUCKET SUMMARY)";
                codeLabel = "BNK-CHQ-REG";
                dateBanner = (req.fromDate() != null ? req.fromDate() + " to " : "As at ")
                    + (req.toDate() != null ? req.toDate() : LocalDate.now());
                BankingDtos.ChequeRegisterBucketCountsDto b = reg.buckets();
                rows.add(PrintSectionRow.kv("Bank Scope", reg.bankLedgerName(),
                    "IN-RANGE:" + b.totalInRangeLeaves() + " OOR:" + b.outOfRangeCount()));
                rows.add(PrintSectionRow.proseNote(
                    "Buckets — Available: " + b.availableCount()
                        + " | Unreconciled: " + b.unreconciledCount()
                        + " | Reconciled: " + b.reconciledCount()
                        + " | Blank: " + b.blankCount()
                        + " | Cancelled: " + b.cancelledCount()
                        + " | Post-Dated: " + b.postDatedCount()
                        + " | Out-of-Range: " + b.outOfRangeCount()
                ));
                rows.add(PrintSectionRow.sectionHeader("PAYEE / BANK BOOK", "CHEQUE NO / VCH", "BUCKET / DATE", "AMOUNT"));
                for (BankingDtos.ChequeRegisterEntryDto e : reg.entries()) {
                    rows.add(PrintSectionRow.itemLine(
                        (e.payeeName() != null && !e.payeeName().isBlank() ? e.payeeName() : e.bookName()),
                        e.chequeNumber() + (e.voucherNumber() != null ? " / " + e.voucherNumber() : ""),
                        e.registerBucket() + (e.chequeDate() != null ? " " + e.chequeDate() : ""),
                        e.amount() != null ? "\u20B9 " + formatSignedDisplay(e.amount()) : "-"
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Unreconciled \u20B9 " + formatSignedDisplay(b.unreconciledAmount())
                        + " | Reconciled \u20B9 " + formatSignedDisplay(b.reconciledAmount()),
                    "PDC=" + b.postDatedCount(),
                    "\u20B9 " + formatSignedDisplay(b.postDatedAmount())
                ));
                summarySeed = "CHQ-REG|" + b.totalInRangeLeaves() + "|" + b.outOfRangeCount() + "|" + b.unreconciledAmount();
            }
            case "deposit-slip", "cash-deposit-slip", "cheque-deposit-slip" -> {
                Wave7BankingOperationsService w7 = requireService(wave7BankingOperationsService, "Wave 7 Banking");
                String slipType = switch (reportType) {
                    case "cash-deposit-slip" -> "CASH";
                    case "cheque-deposit-slip" -> "CHEQUE";
                    default -> firstNonBlank(req.slipType(), req.type(), "CHEQUE").toUpperCase(Locale.ROOT);
                };
                UUID targetBankId = req.bankLedgerId() != null ? req.bankLedgerId() : req.ledgerId();
                BankingDtos.DepositSlipListResponseDto slips = w7.listDepositSlips(
                    principal, companyId, slipType, targetBankId, req.fromDate(), req.toDate()
                );
                title = "CASH".equals(slips.type()) ? "CASH DEPOSIT PAY-IN SLIP" : "CHEQUE DEPOSIT PAY-IN SLIP";
                codeLabel = "BNK-DEP-" + slips.type();
                dateBanner = (req.fromDate() != null ? req.fromDate() + " to " : "As at ")
                    + (req.toDate() != null ? req.toDate() : LocalDate.now());
                rows.add(PrintSectionRow.kv("Bank Account", slips.bankLedgerName(), "ITEMS:" + slips.totalCount()));
                if ("CASH".equals(slips.type())) {
                    rows.add(PrintSectionRow.sectionHeader("BANK / VOUCHER / BRANCH", "VCH NO / DATE", "DENOMINATIONS", "AMOUNT"));
                    for (BankingDtos.CashDepositSlipDto c : slips.cashItems()) {
                        String denomSummary = "2000x" + c.denom2000() + " 500x" + c.denom500()
                            + " 200x" + c.denom200() + " 100x" + c.denom100()
                            + " 50x" + c.denom50() + " 20x" + c.denom20() + " 10x" + c.denom10();
                        rows.add(PrintSectionRow.itemLine(
                            c.bankLedgerName() + (c.bankBranch() != null ? " (" + c.bankBranch() + ")" : ""),
                            (c.voucherNumber() != null ? c.voucherNumber() : "-") + " " + c.depositDate(),
                            denomSummary,
                            "\u20B9 " + formatSignedDisplay(c.voucherCashAmount())
                        ));
                        rows.add(PrintSectionRow.proseNote(
                            "Denominations (5x" + c.denom5() + ", 2x" + c.denom2() + ", 1x" + c.denom1()
                                + ", Coins \u20B9 " + formatSignedDisplay(c.coinsAmount())
                                + ") Total: \u20B9 " + formatSignedDisplay(c.totalAmount())
                                + " | Reconciled=" + c.denominationsReconciled()
                                + " | " + IndianAmountInWords.toIndianRupees(c.voucherCashAmount())
                        ));
                    }
                } else {
                    rows.add(PrintSectionRow.sectionHeader("PARTY / DRAWER BANK", "INST NO / DATE", "VCH / STATUS", "AMOUNT"));
                    for (BankingDtos.ChequeDepositSlipItemDto c : slips.chequeItems()) {
                        rows.add(PrintSectionRow.itemLine(
                            c.partyName() + (c.counterpartyBankName() != null ? " — " + c.counterpartyBankName() : ""),
                            (c.instrumentNo() != null ? c.instrumentNo() : "-")
                                + (c.instrumentDate() != null ? " " + c.instrumentDate() : ""),
                            (c.voucherNumber() != null ? c.voucherNumber() : "-") + " " + c.reconciliationStatus(),
                            "\u20B9 " + formatSignedDisplay(c.amount())
                        ));
                    }
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total Deposit Slip Value (" + IndianAmountInWords.toIndianRupees(slips.totalAmount()) + ")",
                    "COUNT=" + slips.totalCount(),
                    "\u20B9 " + formatSignedDisplay(slips.totalAmount())
                ));
                summarySeed = "DEP-" + slips.type() + "|" + slips.totalCount() + "|" + slips.totalAmount();
            }
            case "post-dated-summary" -> {
                Wave7BankingOperationsService w7 = requireService(wave7BankingOperationsService, "Wave 7 Banking");
                UUID targetLedgerId = req.ledgerId() != null ? req.ledgerId() : req.bankLedgerId();
                BankingDtos.PostDatedSummaryDto pdc = w7.getPostDatedSummary(
                    principal, companyId, targetLedgerId, req.fromDate(), req.toDate(), req.asOfDate(), req.view()
                );
                title = "POST-DATED VOUCHERS SUMMARY & PROJECTED BALANCE";
                codeLabel = "BNK-PDC-SUM";
                dateBanner = "As at " + pdc.asOfDate();
                rows.add(PrintSectionRow.kv("Account Scope", pdc.ledgerName(), "PDCS:" + pdc.totalPdcCount()));
                rows.add(PrintSectionRow.itemLine(
                    "Current Book Balance (Excluding PDCs)", "BOOKS", "CURRENT",
                    "\u20B9 " + formatSignedDisplay(pdc.currentBookBalance())
                ));
                rows.add(PrintSectionRow.itemLine(
                    "Pending Post-Dated Receipts (DR) / Payments (CR)", "PDC-NET",
                    "DR \u20B9 " + formatSignedDisplay(pdc.pendingPdcDr()),
                    "CR \u20B9 " + formatSignedDisplay(pdc.pendingPdcCr())
                ));
                rows.add(PrintSectionRow.sectionHeader("PARTY / BANK LEDGER", "VCH / CHQ NO", "EFFECTIVE / STATUS", "RUNNING PROJECTED"));
                for (BankingDtos.PostDatedVoucherRowDto v : pdc.vouchers()) {
                    rows.add(PrintSectionRow.itemLine(
                        (v.partyLedgerName() != null ? v.partyLedgerName() : v.voucherTypeName())
                            + " [" + (v.bankOrCashLedgerName() != null ? v.bankOrCashLedgerName() : "-") + "]",
                        (v.voucherNumber() != null ? v.voucherNumber() : "-")
                            + (v.instrumentNo() != null ? " #" + v.instrumentNo() : ""),
                        v.effectiveDate() + " " + v.maturityStatus(),
                        "\u20B9 " + formatSignedDisplay(v.runningProjectedBalance())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Projected Balance (Including Post-Dated Vouchers)",
                    "PDCS=" + pdc.totalPdcCount(),
                    "\u20B9 " + formatSignedDisplay(pdc.projectedBalance())
                ));
                summarySeed = "PDC|" + pdc.currentBookBalance() + "|" + pdc.projectedBalance() + "|" + pdc.totalPdcCount();
            }
            case "ocr-staging" -> {
                BankingAndBrsService bSvc = requireService(bankingAndBrsService, "Banking OCR Staging");
                List<BankingDtos.OcrStagedDocumentDto> docs = bSvc.listOcrDocuments(principal, companyId);
                title = "OCR DOCUMENT STAGING & REVIEW REGISTER";
                codeLabel = "BNK-OCR-QUEUE";
                dateBanner = "As at " + (req.asOfDate() != null ? req.asOfDate() : LocalDate.now());
                rows.add(PrintSectionRow.sectionHeader("SUPPLIER / FILE", "INV NO / GSTIN", "STATUS / CONF", "TOTAL AMOUNT"));
                BigDecimal sumTotal = BigDecimal.ZERO;
                for (BankingDtos.OcrStagedDocumentDto d : docs) {
                    sumTotal = sumTotal.add(parseDec(d.totalAmount()));
                    rows.add(PrintSectionRow.itemLine(
                        (d.supplierName() != null ? d.supplierName() : d.fileName()) + " [" + d.ocrProvider() + "]",
                        (d.invoiceNumber() != null ? d.invoiceNumber() : "-")
                            + (d.supplierGstin() != null ? " " + d.supplierGstin() : ""),
                        d.reviewStatus() + " " + d.confidencePct() + "%",
                        "\u20B9 " + formatSignedDisplay(d.totalAmount())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total Staged OCR Documents",
                    "DOCS=" + docs.size(),
                    "\u20B9 " + formatSignedDisplay(
                        ExactMoneyValidator.formatExactScale(sumTotal, header.currencyScale())
                    )
                ));
                summarySeed = "OCR|" + docs.size() + "|" + sumTotal;
            }
            case "migration-reconciliation" -> {
                Tally1800MigrationService migSvc = requireService(tally1800MigrationService, "Legacy .1800 Migration");
                UUID targetJobId = req.jobId();
                if (targetJobId == null) {
                    List<MigrationDtos.ImportJobSummaryDto> jobs = migSvc.listImportJobs(principal, companyId);
                    if (jobs.isEmpty()) {
                        throw new MoneyCraftException(
                            HttpStatus.NOT_FOUND,
                            "MC-PRINT-MIGRATION-JOB-NOT-FOUND",
                            "No Migration Job Found",
                            "Supply jobId or stage a .1800 migration job before printing reconciliation proof."
                        );
                    }
                    targetJobId = jobs.getFirst().jobId();
                }
                MigrationDtos.ImportJobProofDto proof = migSvc.getImportJobProof(principal, companyId, targetJobId);
                title = "MIGRATION RECONCILIATION PROOF (.1800)";
                codeLabel = "MIG-1800-PROOF";
                dateBanner = "Job " + proof.jobId() + " | Status: " + proof.status();
                rows.add(PrintSectionRow.kv(
                    "Source Company & Store",
                    proof.sourceCompanyName() + " (#" + proof.sourceCompanyNumber() + ")",
                    proof.snapshotSourceType()
                ));
                rows.add(PrintSectionRow.kv(
                    "Proof SHA-256 Digest",
                    proof.proofSha256Hex() == null ? "-" : proof.proofSha256Hex(),
                    proof.isZeroVariance() ? "ZERO-VARIANCE" : "VARIANCE"
                ));
                rows.add(PrintSectionRow.kv(
                    "Record Parity (Groups / Ledgers / Items / Vouchers)",
                    proof.stagedGroupCount() + "/" + proof.sourceGroupCount()
                        + " | " + proof.stagedLedgerCount() + "/" + proof.sourceLedgerCount()
                        + " | " + proof.stagedStockItemCount() + "/" + proof.sourceStockItemCount()
                        + " | " + proof.stagedVoucherCount() + "/" + proof.sourceVoucherCount(),
                    "EDITLOG-V" + proof.editLogBaselineVersion()
                ));
                rows.add(PrintSectionRow.itemLine(
                    "Gross Debit (Source vs Staged/Live)",
                    "GROSS-DR",
                    "Src \u20B9 " + formatSignedDisplay(proof.sourceGrossDebit()),
                    "Stg \u20B9 " + formatSignedDisplay(proof.stagedGrossDebit())
                ));
                rows.add(PrintSectionRow.itemLine(
                    "Gross Credit (Source vs Staged/Live)",
                    "GROSS-CR",
                    "Src \u20B9 " + formatSignedDisplay(proof.sourceGrossCredit()),
                    "Stg \u20B9 " + formatSignedDisplay(proof.stagedGrossCredit())
                ));
                if (proof.ledgerLevelDiff() != null && !proof.ledgerLevelDiff().isEmpty()) {
                    rows.add(PrintSectionRow.sectionHeader(
                        "LEDGER / GROUP", "PARITY", "SOURCE CLOSING", "VARIANCE"
                    ));
                    for (MigrationDtos.LedgerLevelDiffItemDto ld : proof.ledgerLevelDiff()) {
                        String srcDisp = parseDec(ld.sourceClosingDebit()).compareTo(BigDecimal.ZERO) > 0
                            ? "DR \u20B9 " + formatSignedDisplay(ld.sourceClosingDebit())
                            : "CR \u20B9 " + formatSignedDisplay(ld.sourceClosingCredit());
                        BigDecimal varSum = parseDec(ld.varianceDebit()).add(parseDec(ld.varianceCredit()));
                        rows.add(PrintSectionRow.itemLine(
                            ld.ledgerName() + " [" + (ld.groupName() == null ? "-" : ld.groupName()) + "]",
                            ld.zeroVariance() ? "MATCH" : "DIFF",
                            srcDisp,
                            "\u20B9 " + formatSignedDisplay(
                                ExactMoneyValidator.formatExactScale(varSum, header.currencyScale())
                            )
                        ));
                    }
                }
                rows.add(PrintSectionRow.totalLine(
                    "Net Trial Balance Reconciliation Variance",
                    proof.isZeroVariance() ? "PASS" : "BLOCKED",
                    "\u20B9 " + formatSignedDisplay(proof.varianceAmount())
                ));
                summarySeed = "MIG|" + proof.jobId() + "|" + proof.varianceAmount() + "|" + proof.proofSha256Hex();
            }
            case "spreadsheet-reconciliation" -> {
                GuidedSpreadsheetImportService sheetSvc = requireService(
                    guidedSpreadsheetImportService, "Guided Spreadsheet Import"
                );
                UUID targetBatchId = req.batchId();
                if (targetBatchId == null) {
                    List<SpreadsheetImportDtos.SpreadsheetBatchDto> batches =
                        sheetSvc.listBatches(principal, companyId);
                    if (batches.isEmpty()) {
                        throw new MoneyCraftException(
                            HttpStatus.NOT_FOUND,
                            "MC-PRINT-SHEET-BATCH-NOT-FOUND",
                            "No Spreadsheet Import Batch Found",
                            "Supply batchId or prepare a guided spreadsheet batch before printing reconciliation."
                        );
                    }
                    targetBatchId = batches.getFirst().id();
                }
                SpreadsheetImportDtos.SpreadsheetBatchDto batch = sheetSvc.getBatch(principal, companyId, targetBatchId);
                title = "GUIDED SPREADSHEET IMPORT RECONCILIATION";
                codeLabel = "EXG-SHEET-REC";
                dateBanner = "Batch " + batch.id() + " | Target: " + batch.targetType() + " | Status: " + batch.status();
                rows.add(PrintSectionRow.kv(
                    "Source Workbook & Sheet",
                    batch.sourceFileName() + " (" + batch.sheetName() + ")",
                    batch.formatProfile()
                ));
                rows.add(PrintSectionRow.kv(
                    "Source SHA-256 Digest",
                    batch.sourceSha256Hex() == null ? "-" : batch.sourceSha256Hex(),
                    "REV-" + batch.mappingRevision()
                ));
                rows.add(PrintSectionRow.kv(
                    "Unit Outcomes (Total / Valid / Committed / Failed / Skipped)",
                    batch.totalUnits() + " / " + batch.validUnits() + " / " + batch.committedUnits()
                        + " / " + batch.failedUnits() + " / " + batch.skippedUnits(),
                    batch.status()
                ));
                rows.add(PrintSectionRow.sectionHeader(
                    "UNIT KEY / TYPE", "ROW", "STATUS", "DEBIT / CREDIT"
                ));
                if (batch.units() != null) {
                    for (SpreadsheetImportDtos.SpreadsheetUnitDto unit : batch.units()) {
                        String amtDisp = "DR \u20B9 " + formatSignedDisplay(
                            unit.unitDebit() == null ? "0.00" : unit.unitDebit()
                        );
                        String rowSpan = unit.sourceCoordinates() != null
                            && unit.sourceCoordinates().rowNumbers() != null
                            && !unit.sourceCoordinates().rowNumbers().isEmpty()
                            ? "R" + unit.sourceCoordinates().rowNumbers().getFirst()
                                + "-R" + unit.sourceCoordinates().rowNumbers().getLast()
                            : "U" + unit.unitSeq();
                        rows.add(PrintSectionRow.itemLine(
                            unit.unitKey() + " [" + unit.targetType() + "]",
                            rowSpan,
                            unit.executionStatus(),
                            amtDisp
                        ));
                    }
                }
                rows.add(PrintSectionRow.totalLine(
                    "Reconciled Debit vs Credit Totals",
                    "UNITS=" + batch.totalUnits(),
                    "DR \u20B9 " + formatSignedDisplay(batch.totalDebit())
                        + " / CR \u20B9 " + formatSignedDisplay(batch.totalCredit())
                ));
                summarySeed = "SHEET|" + batch.id() + "|" + batch.totalDebit() + "|" + batch.totalCredit();
            }
            case "tdl-parity-matrix" -> {
                TdlStaticImporterService tdlSvc = requireService(tdlStaticImporterService, "Static TDL Importer");
                UUID targetProjectId = req.projectId();
                if (targetProjectId == null) {
                    List<ExtensionDtos.TdlImportProjectDto> projects = tdlSvc.listProjects(principal, companyId);
                    if (projects.isEmpty()) {
                        throw new MoneyCraftException(
                            HttpStatus.NOT_FOUND,
                            "MC-PRINT-TDL-PROJECT-NOT-FOUND",
                            "No TDL Import Project Found",
                            "Supply projectId or import a static .tdl project before printing parity matrix."
                        );
                    }
                    targetProjectId = projects.getFirst().id();
                }
                ExtensionDtos.TdlImportProjectDto proj = tdlSvc.getProject(principal, companyId, targetProjectId);
                title = "STATIC TDL FUNCTIONAL PARITY MATRIX";
                codeLabel = "EXT-TDL-MATRIX";
                dateBanner = "Project: " + proj.projectName() + " | File: " + proj.fileName()
                    + " | Status: " + proj.status();
                rows.add(PrintSectionRow.kv(
                    "Source SHA-256 Digest",
                    proj.sourceSha256Hex() == null ? "-" : proj.sourceSha256Hex(),
                    proj.status()
                ));
                rows.add(PrintSectionRow.kv(
                    "Static Safety Flags (TCP / Native DLL / Unresolved Includes)",
                    (proj.hasCompiledTcpBlock() ? "TCP-BLOCKED" : "PLAIN-TEXT")
                        + " | " + (proj.hasNativeDllBlock() ? "DLL-BLOCKED" : "NO-DLL")
                        + " | " + (proj.hasUnresolvedIncludes() ? "MISSING-INC" : "INCLUDES-OK"),
                    "ROWS=" + proj.parityMatrix().size()
                ));
                rows.add(PrintSectionRow.sectionHeader(
                    "CONSTRUCT / BEHAVIOUR", "SOURCE REF", "TARGET COMPONENT", "DISPOSITION"
                ));
                for (ExtensionDtos.TdlParityMatrixRowDto row : proj.parityMatrix()) {
                    rows.add(PrintSectionRow.itemLine(
                        row.constructIdentifier() + " - " + row.requiredBehaviour(),
                        row.sourceRef(),
                        row.targetComponent(),
                        row.disposition()
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total Classified TDL Constructs",
                    "COUNT=" + proj.parityMatrix().size(),
                    proj.status()
                ));
                summarySeed = "TDL|" + proj.id() + "|" + proj.sourceSha256Hex() + "|" + proj.parityMatrix().size();
            }
            case "data-verification" -> {
                DataExchangeService exSvc = requireService(dataExchangeService, "Company Data Verification");
                ExchangeDtos.DataVerificationReportDto ver = exSvc.verifyCompanyData(principal, companyId);
                title = "COMPANY DATA VERIFICATION & INTEGRITY REPORT";
                codeLabel = "DAT-VERIFY-RPT";
                dateBanner = "Company: " + ver.companyName()
                    + " | Split/Sync Ready: " + (ver.readyForSplitOrSync() ? "YES" : "NO");
                rows.add(PrintSectionRow.itemLine(
                    "Trial Balance Difference (Expected ₹ 0.00)",
                    "TB-PARITY",
                    ver.readyForSplitOrSync() ? "PASS" : "CHECK",
                    "\u20B9 " + formatSignedDisplay(ver.trialBalanceDifference())
                ));
                rows.add(PrintSectionRow.kv(
                    "Integrity Counters (Unbalanced / UOM / HSN-GSTIN / Import Exceptions)",
                    ver.unbalancedVoucherCount() + " / " + ver.unitMismatchCount()
                        + " / " + ver.missingHsnOrGstinCount() + " / " + ver.pendingImportExceptionCount(),
                    ver.readyForSplitOrSync() ? "READY" : "ACTION-REQ"
                ));
                rows.add(PrintSectionRow.sectionHeader(
                    "CHECK TITLE / DETAIL", "CHECK CODE", "STATUS", "ISSUES"
                ));
                if (ver.checks() != null) {
                    for (ExchangeDtos.DataVerificationCheckDto chk : ver.checks()) {
                        rows.add(PrintSectionRow.itemLine(
                            chk.checkTitle() + " - " + chk.detail(),
                            chk.checkCode(),
                            chk.status(),
                            String.valueOf(chk.issueCount())
                        ));
                    }
                }
                rows.add(PrintSectionRow.totalLine(
                    "Overall Company Data Verification Status",
                    ver.readyForSplitOrSync() ? "CLEAN" : "ISSUES",
                    "\u20B9 " + formatSignedDisplay(ver.trialBalanceDifference())
                ));
                summarySeed = "DATA-VER|" + ver.companyId() + "|" + ver.trialBalanceDifference()
                    + "|" + ver.readyForSplitOrSync();
            }
            default -> {
                // bills-receivable, bills-payable, ageing
                LocalDate aDate = req.asOfDate() != null ? req.asOfDate() : req.toDate();
                String ageingType = switch (reportType) {
                    case "bills-receivable" -> "RECEIVABLES";
                    case "bills-payable" -> "PAYABLES";
                    default -> req.type() != null ? req.type() : "RECEIVABLES";
                };
                ReportingDtos.AgeingReportDto ag = financialStatementService.getAgeing(
                    principal, companyId, ageingType, aDate, req.ageingBy(), req.buckets(),
                    req.ledgerId(), req.groupId(), includeOpt, includePostDated, roundingScale
                );
                title = "BILLS OUTSTANDING AGEING (" + ag.type() + ")";
                codeLabel = "RPT-AGE-" + ag.type();
                dateBanner = "As at " + ag.asOfDate() + " (By " + ag.ageingBy() + ")";
                rows.add(PrintSectionRow.sectionHeader("PARTY LEDGER", "BILL REF / DUE", "AGE BUCKET", "PENDING"));
                for (ReportingDtos.AgeingBillRowDto b : ag.bills()) {
                    rows.add(PrintSectionRow.itemLine(
                        b.partyName(),
                        b.billName() + " (" + b.dueDate() + ")",
                        b.bucket() + " (" + b.ageDays() + "d)",
                        "\u20B9 " + formatSignedDisplay(b.pendingAmount())
                    ));
                }
                rows.add(PrintSectionRow.totalLine(
                    "Total Pending " + ag.type() + " (On-Account \u20B9 " + formatSignedDisplay(ag.totalOnAccountAmount()) + ")",
                    "BILLS=" + ag.bills().size(),
                    "\u20B9 " + formatSignedDisplay(ag.totalPendingAmount())
                ));
                summarySeed = ag.type() + "|" + ag.totalPendingAmount();
            }
        }

        if (config.footerNote() != null && !config.footerNote().isBlank()) {
            rows.add(PrintSectionRow.proseNote(config.footerNote()));
        }

        String effectivePaper = req.paperSize() != null && !req.paperSize().isBlank() ? req.paperSize() : config.paperSize();
        String effectiveOrient = req.orientation() != null && !req.orientation().isBlank() ? req.orientation() : config.orientation();
        String effectiveWatermark = Boolean.TRUE.equals(req.duplicateWatermark()) ? "DUPLICATE / REPRINT" : config.watermarkText();

        String digest = computeVerificationDigest(companyId + "|" + reportType + "|" + dateBanner + "|" + summarySeed);
        PrintDocumentModel model = new PrintDocumentModel(
            header.companyName(),
            header.companyCode(),
            config.showGstinPan() ? header.companyGstin() : null,
            header.stateName(),
            title,
            codeLabel,
            dateBanner,
            rows,
            digest,
            effectivePaper,
            effectiveOrient,
            config.accentColorHex(),
            effectiveWatermark,
            config.showCompanyLogo() ? config.companyLogoDataUri() : null,
            null,
            config.footerNote()
        );
        return renderDocument(model);
    }

    /**
     * Generates exact millimetre-scaled CTS-2010 A/c Payee Cheque PDF(s) for selected vouchers/leaves
     * using persisted {@code mc_cheque_print_config} (or optional preview override) and stamps
     * {@code mc_cheque_leaf.printed_at} when requested (W7-SRV-006).
     */
    public byte[] printChequePdf(
        MoneyCraftPrincipal principal,
        UUID companyId,
        BankingDtos.ChequePrintPdfRequest request
    ) {
        Wave7BankingOperationsService w7 = requireService(wave7BankingOperationsService, "Wave 7 Banking");
        Wave7BankingOperationsService.PreparedChequePrintBatch batch =
            w7.prepareChequePrintBatchAndStamp(principal, companyId, request);
        return renderChequeBatchPdf(batch);
    }

    public byte[] renderChequeBatchPdf(Wave7BankingOperationsService.PreparedChequePrintBatch batch) {
        ChequePrintConfigPresets.ValidatedChequeGeometry geom = batch.geometry();
        float pageWidthPt = mmToPt(geom.widthMm());
        float pageHeightPt = mmToPt(geom.heightMm());
        int fontSize = Math.max(6, Math.min(24, geom.fontSizePt().setScale(0, RoundingMode.HALF_UP).intValue()));
        PDRectangle chequeRect = new PDRectangle(pageWidthPt, pageHeightPt);

        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDDocumentInformation info = doc.getDocumentInformation();
            info.setTitle("CTS-2010 Cheque Print — " + sanitizeProse(batch.bankLedgerName()));
            info.setAuthor("MoneyCraft 1.0.0 Print Engine");
            info.setCreator("MoneyCraft 1.0.0 (Brand Identity v0.2.0)");
            info.setProducer("Apache PDFBox 3 CTS-2010 Cheque Renderer");

            PDType0Font manrope;
            PDType0Font mono;
            try (
                InputStream mIn = new ByteArrayInputStream(manropeFontBytes);
                InputStream jIn = new ByteArrayInputStream(jetBrainsMonoFontBytes)
            ) {
                manrope = PDType0Font.load(doc, mIn, true);
                mono = PDType0Font.load(doc, jIn, true);
            }

            for (Wave7BankingOperationsService.ChequePrintItem item : batch.items()) {
                PDPage page = new PDPage(chequeRect);
                doc.addPage(page);

                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    setFillRgb(cs, 15, 23, 42);
                    setStrokeRgb(cs, 15, 23, 42);

                    // 1. Optional A/C PAYEE ONLY diagonal top-left crossing lines & label
                    if (geom.crossAccountPayee()) {
                        cs.setLineWidth(1);
                        float x1 = mmToPt(new BigDecimal("6.00"));
                        float y1a = topDownToPdfY(pageHeightPt, new BigDecimal("22.00"));
                        float x2a = mmToPt(new BigDecimal("40.00"));
                        float y2a = topDownToPdfY(pageHeightPt, new BigDecimal("4.00"));
                        cs.moveTo(x1, y1a);
                        cs.lineTo(x2a, y2a);
                        cs.stroke();

                        float y1b = topDownToPdfY(pageHeightPt, new BigDecimal("29.00"));
                        float x2b = mmToPt(new BigDecimal("47.00"));
                        float y2b = topDownToPdfY(pageHeightPt, new BigDecimal("7.50"));
                        cs.moveTo(x1, y1b);
                        cs.lineTo(x2b, y2b);
                        cs.stroke();

                        drawText(
                            cs,
                            manrope,
                            Math.max(7, fontSize - 2),
                            Math.round(mmToPt(new BigDecimal("8.00"))),
                            Math.round(topDownToPdfY(pageHeightPt, new BigDecimal("15.50"))),
                            sanitizeProse(geom.crossText()),
                            true
                        );
                    }

                    // 2. Date digits spaced across CTS-2010 DDMMYYYY boxes (JetBrains Mono dotted zero)
                    if (!batch.omitDate() && item.chequeDate() != null) {
                        String digits = CHEQUE_DATE_DIGITS_FMT.format(item.chequeDate());
                        int dateY = Math.round(topDownToPdfY(pageHeightPt, geom.dateYMm()));
                        for (int i = 0; i < digits.length(); i++) {
                            BigDecimal xMm = geom.dateXMm()
                                .add(geom.dateBoxSpacingMm().multiply(BigDecimal.valueOf(i)));
                            drawText(
                                cs,
                                mono,
                                fontSize,
                                Math.round(mmToPt(xMm)),
                                dateY,
                                sanitizeMonoCode(String.valueOf(digits.charAt(i))),
                                false
                            );
                        }
                    }

                    // 3. Payee name
                    String payeeText = "*** " + sanitizeProse(item.payeeName()) + " ***";
                    drawText(
                        cs,
                        manrope,
                        fontSize,
                        Math.round(mmToPt(geom.payeeXMm())),
                        Math.round(topDownToPdfY(pageHeightPt, geom.payeeYMm())),
                        truncate(payeeText, 64),
                        true
                    );

                    // 4. Amount in Indian words wrapped cleanly across line 1 and line 2
                    String words = sanitizeProse(
                        item.amountInWords() != null && !item.amountInWords().isBlank()
                            ? item.amountInWords()
                            : IndianAmountInWords.toIndianRupees(item.amount())
                    );
                    String[] wordLines = wrapChequeWords(words, 52);
                    int wordsX = Math.round(mmToPt(geom.amountWordsXMm()));
                    drawText(
                        cs,
                        manrope,
                        fontSize,
                        wordsX,
                        Math.round(topDownToPdfY(pageHeightPt, geom.amountWordsYMm())),
                        wordLines[0],
                        false
                    );
                    if (!wordLines[1].isEmpty()) {
                        drawText(
                            cs,
                            manrope,
                            fontSize,
                            wordsX,
                            Math.round(topDownToPdfY(pageHeightPt, geom.amountWordsLine2YMm())),
                            wordLines[1],
                            false
                        );
                    }

                    // 5. Amount in figures (Manrope tabular-nums with ₹ U+20B9)
                    String figuresText = "\u20B9 " + formatSignedDisplay(item.amount()) + "/-";
                    drawText(
                        cs,
                        manrope,
                        fontSize + 1,
                        Math.round(mmToPt(geom.amountFiguresXMm())),
                        Math.round(topDownToPdfY(pageHeightPt, geom.amountFiguresYMm())),
                        sanitizeProse(figuresText),
                        true
                    );

                    // 6. Company Name & Authorised Signatory block
                    if (geom.printCompanyName()) {
                        BigDecimal sigXMm = geom.widthMm().subtract(new BigDecimal("72.00")).max(new BigDecimal("10.00"));
                        BigDecimal companyYMm = geom.heightMm().subtract(new BigDecimal("22.00")).max(new BigDecimal("54.00"));
                        BigDecimal sigYMm = geom.heightMm().subtract(new BigDecimal("8.00")).max(new BigDecimal("66.00"));
                        drawText(
                            cs,
                            manrope,
                            Math.max(7, fontSize - 2),
                            Math.round(mmToPt(sigXMm)),
                            Math.round(topDownToPdfY(pageHeightPt, companyYMm)),
                            sanitizeProse("For " + truncate(batch.companyName(), 36)),
                            true
                        );
                        drawText(
                            cs,
                            manrope,
                            Math.max(7, fontSize - 2),
                            Math.round(mmToPt(sigXMm)),
                            Math.round(topDownToPdfY(pageHeightPt, sigYMm)),
                            sanitizeProse(truncate(geom.signatoryLabel(), 40)),
                            false
                        );
                    }

                    // 7. Subtle JetBrains Mono audit reference footer (zero ₹ glyph)
                    String refLine = "CHQ:" + (item.chequeNumber() != null ? item.chequeNumber() : "-")
                        + " | VCH:" + (item.voucherNumber() != null ? item.voucherNumber() : "-")
                        + " | TPL:" + geom.templateCode();
                    drawText(
                        cs,
                        mono,
                        6,
                        Math.round(mmToPt(new BigDecimal("10.00"))),
                        Math.round(topDownToPdfY(pageHeightPt, geom.heightMm().subtract(new BigDecimal("4.00")))),
                        sanitizeMonoCode(refLine),
                        false
                    );
                }
            }

            doc.save(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new MoneyCraftException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "MC-PDF-CHEQUE-RENDER-ERROR",
                "Cheque PDF Generation Failed",
                "Failed to render CTS-2010 Cheque PDF: " + ex.getMessage()
            );
        }
    }

    private static float mmToPt(BigDecimal mm) {
        return mm.multiply(MM_TO_PT).setScale(2, RoundingMode.HALF_UP).floatValue();
    }

    private static float topDownToPdfY(float pageHeightPt, BigDecimal yFromTopMm) {
        BigDecimal yPt = BigDecimal.valueOf(pageHeightPt)
            .subtract(yFromTopMm.multiply(MM_TO_PT))
            .max(new BigDecimal("4.00"));
        return yPt.setScale(2, RoundingMode.HALF_UP).floatValue();
    }

    private static String[] wrapChequeWords(String words, int maxLine1Chars) {
        if (words == null || words.length() <= maxLine1Chars) {
            return new String[]{words == null ? "" : words, ""};
        }
        int splitIdx = words.lastIndexOf(' ', maxLine1Chars);
        if (splitIdx <= 10) {
            splitIdx = maxLine1Chars;
        }
        String line1 = words.substring(0, splitIdx).trim();
        String line2 = words.substring(splitIdx).trim();
        return new String[]{line1, truncate(line2, 64)};
    }

    /**
     * Computes exact sum of debit totals across ALL Day Book rows (fixing the prior
     * {@code getFirst().totalDebit()} defect).
     */
    public static String sumDayBookDebit(List<VoucherDtos.VoucherSummaryDto> items, int scale) {
        BigDecimal total = BigDecimal.ZERO;
        if (items != null) {
            for (VoucherDtos.VoucherSummaryDto v : items) {
                total = total.add(parseDec(v.totalDebit()));
            }
        }
        return ExactMoneyValidator.formatExactScale(total, scale);
    }

    byte[] renderDocument(PrintDocumentModel model) {
        if ("playwright".equals(printEngineMode)) {
            String html = buildOfflineBrandHtml(
                model,
                Base64.getEncoder().encodeToString(manropeFontBytes),
                Base64.getEncoder().encodeToString(jetBrainsMonoFontBytes)
            );
            Optional<byte[]> rendered = playwrightBrowserPool.renderHtmlToPdf(
                html, model.paperSize(), model.orientation()
            );
            if (rendered.isPresent()) {
                return rendered.get();
            }
        }
        return renderWithPdfBoxVectorEngine(model);
    }

    private byte[] renderWithPdfBoxVectorEngine(PrintDocumentModel model) {
        PDRectangle pageRect = resolvePdfBoxRectangle(model.paperSize(), model.orientation());
        int pageWidth = Math.round(pageRect.getWidth());
        int pageHeight = Math.round(pageRect.getHeight());
        boolean thermal = model.paperSize() != null && model.paperSize().startsWith("THERMAL_");
        int leftMargin = thermal ? 10 : 36;
        int rightMargin = pageWidth - leftMargin;
        int topStartY = pageHeight - (thermal ? 20 : 38);
        int bottomLimitY = thermal ? 36 : 66;
        int usableHeight = Math.max(120, topStartY - 82 - (bottomLimitY + 24));
        int maxRowsPerPage = Math.max(8, usableHeight / 15);

        int[] accentRgb = parseHexRgb(model.accentColorHex());

        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDDocumentInformation info = doc.getDocumentInformation();
            info.setTitle(sanitizeProse(model.documentTitle()));
            info.setAuthor("MoneyCraft 1.0.0 Print Engine");
            info.setCreator("MoneyCraft 1.0.0 (Brand Identity v0.2.0)");
            info.setProducer("Apache PDFBox 3 TrueType Subset Renderer");

            PDType0Font manrope;
            PDType0Font mono;
            try (
                InputStream mIn = new ByteArrayInputStream(manropeFontBytes);
                InputStream jIn = new ByteArrayInputStream(jetBrainsMonoFontBytes)
            ) {
                manrope = PDType0Font.load(doc, mIn, true);
                mono = PDType0Font.load(doc, jIn, true);
            }

            PDImageXObject logoImage = tryDecodePngLogo(doc, model.logoDataUri());
            boolean[][] qrMatrix = model.qrPayload() != null && !model.qrPayload().isBlank()
                ? LocalQrSvgGenerator.buildMatrix(model.qrPayload())
                : null;

            List<List<PrintSectionRow>> pages = paginateRows(model.rows(), maxRowsPerPage);
            if (pages.isEmpty()) {
                pages.add(List.of());
            }

            int totalPages = pages.size();
            int col2X = leftMargin + ((rightMargin - leftMargin) * 41) / 100;
            int col3X = leftMargin + ((rightMargin - leftMargin) * 63) / 100;

            for (int pageIdx = 0; pageIdx < totalPages; pageIdx++) {
                PDPage page = new PDPage(pageRect);
                doc.addPage(page);

                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    // Accent top bar
                    setFillRgb(cs, accentRgb[0], accentRgb[1], accentRgb[2]);
                    cs.addRect(leftMargin, pageHeight - 16, rightMargin - leftMargin, 4);
                    cs.fill();
                    setFillRgb(cs, 15, 23, 42);
                    setStrokeRgb(cs, 15, 23, 42);

                    int y = topStartY;
                    int headerTextX = leftMargin;
                    if (logoImage != null && !thermal) {
                        cs.drawImage(logoImage, leftMargin, y - 16, 28, 28);
                        headerTextX = leftMargin + 34;
                    }

                    // Top brand header (explicit Bold rendering on company name)
                    drawText(cs, manrope, thermal ? 10 : 14, headerTextX, y, sanitizeProse(model.companyName()), true);
                    if (!thermal) {
                        String gstinBanner = "GSTIN: " + (model.companyGstin() != null ? model.companyGstin() : "UNREGISTERED");
                        drawRightAlignedText(cs, mono, 9, rightMargin, y, sanitizeMonoCode(gstinBanner), false);
                    }
                    y -= 16;

                    drawText(
                        cs,
                        manrope,
                        thermal ? 7 : 9,
                        headerTextX,
                        y,
                        sanitizeProse("State: " + model.stateName() + " | Currency: \u20B9 INR"),
                        false
                    );
                    if (!thermal) {
                        drawRightAlignedText(
                            cs,
                            mono,
                            9,
                            rightMargin,
                            y,
                            sanitizeMonoCode("DOC: " + model.documentCode() + " | " + model.dateBanner()),
                            false
                        );
                    }
                    y -= 10;

                    drawHorizontalRule(cs, leftMargin, rightMargin, y, accentRgb);
                    y -= 16;

                    drawText(cs, manrope, thermal ? 9 : 12, leftMargin, y, sanitizeProse(model.documentTitle()), true);
                    if (model.watermarkText() != null && !model.watermarkText().isBlank()) {
                        setFillRgb(cs, 180, 35, 24);
                        drawRightAlignedText(
                            cs, manrope, thermal ? 8 : 10, rightMargin, y,
                            sanitizeProse("[" + model.watermarkText() + "]"), true
                        );
                        setFillRgb(cs, 15, 23, 42);
                    }
                    y -= 12;
                    drawHorizontalRule(cs, leftMargin, rightMargin, y, new int[]{203, 213, 225});
                    y -= 16;

                    for (PrintSectionRow row : pages.get(pageIdx)) {
                        if (y < bottomLimitY + 24) {
                            break;
                        }
                        switch (row.kind()) {
                            case KV -> {
                                drawText(
                                    cs, manrope, thermal ? 8 : 10, leftMargin, y,
                                    sanitizeProse(row.col1() + ": " + truncate(row.col2(), thermal ? 28 : 48)),
                                    false
                                );
                                if (!thermal && row.col3() != null && !row.col3().isBlank()) {
                                    drawRightAlignedText(
                                        cs, mono, 9, rightMargin, y,
                                        sanitizeMonoCode("PARTY GSTIN: " + row.col3()), false
                                    );
                                }
                                y -= 16;
                            }
                            case SECTION_HEADER -> {
                                drawHorizontalRule(cs, leftMargin, rightMargin, y + 9, accentRgb);
                                drawText(cs, manrope, thermal ? 7 : 9, leftMargin, y, sanitizeProse(truncate(row.col1(), 36)), true);
                                if (!thermal) {
                                    drawText(cs, mono, 8, col2X, y, sanitizeMonoCode(truncate(row.col2(), 18)), false);
                                    drawText(cs, manrope, 9, col3X, y, sanitizeProse(truncate(row.col3(), 18)), true);
                                }
                                drawRightAlignedText(cs, manrope, thermal ? 7 : 9, rightMargin, y, sanitizeProse(row.col4()), true);
                                y -= 6;
                                drawHorizontalRule(cs, leftMargin, rightMargin, y, new int[]{203, 213, 225});
                                y -= 14;
                            }
                            case ITEM_LINE -> {
                                drawText(cs, manrope, thermal ? 7 : 9, leftMargin, y, sanitizeProse(truncate(row.col1(), thermal ? 22 : 38)), false);
                                if (!thermal) {
                                    drawText(cs, mono, 8, col2X, y, sanitizeMonoCode(truncate(row.col2(), 20)), false);
                                    if (row.col3() != null && row.col3().contains("\u20B9")) {
                                        drawText(cs, manrope, 8, col3X, y, sanitizeProse(truncate(row.col3(), 26)), false);
                                    } else {
                                        drawText(cs, mono, 8, col3X, y, sanitizeMonoCode(truncate(row.col3(), 22)), false);
                                    }
                                }
                                drawRightAlignedText(cs, manrope, thermal ? 7 : 9, rightMargin, y, sanitizeProse(row.col4()), false);
                                y -= 14;
                            }
                            case TOTAL_LINE -> {
                                drawHorizontalRule(cs, leftMargin, rightMargin, y + 10, accentRgb);
                                drawText(cs, manrope, thermal ? 8 : 10, leftMargin, y, sanitizeProse(truncate(row.col1(), thermal ? 24 : 46)), true);
                                if (!thermal && row.col2() != null && !row.col2().isBlank()) {
                                    if (row.col2().contains("\u20B9")) {
                                        drawText(cs, manrope, 9, col3X - 24, y, sanitizeProse(truncate(row.col2(), 24)), true);
                                    } else {
                                        drawText(cs, mono, 8, col3X - 24, y, sanitizeMonoCode(truncate(row.col2(), 22)), false);
                                    }
                                }
                                drawRightAlignedText(cs, manrope, thermal ? 8 : 10, rightMargin, y, sanitizeProse(row.col4()), true);
                                y -= 6;
                                drawHorizontalRule(cs, leftMargin, rightMargin, y, accentRgb);
                                y -= 16;
                            }
                            case PROSE_NOTE -> {
                                drawText(cs, manrope, thermal ? 7 : 8, leftMargin, y, sanitizeProse(truncate(row.col1(), thermal ? 34 : 96)), false);
                                y -= 13;
                            }
                            case CODE_META -> {
                                drawText(cs, manrope, thermal ? 7 : 8, leftMargin, y, sanitizeProse(row.col1() + ":"), true);
                                drawText(cs, mono, thermal ? 6 : 8, leftMargin + (thermal ? 68 : 132), y,
                                    sanitizeMonoCode(truncate(row.col2(), thermal ? 24 : 74)), false);
                                y -= 13;
                            }
                        }
                    }

                    // Draw local vector QR matrix on page 1 when present (zero external QR APIs)
                    if (qrMatrix != null && pageIdx == 0 && !thermal) {
                        drawVectorQr(cs, qrMatrix, rightMargin - 64, bottomLimitY + 6, 2);
                    }

                    // Deterministic footer with SHA-256 verification digest in JetBrains Mono
                    drawHorizontalRule(cs, leftMargin, rightMargin, bottomLimitY - 14, new int[]{203, 213, 225});
                    drawText(
                        cs,
                        manrope,
                        thermal ? 6 : 8,
                        leftMargin,
                        bottomLimitY - 28,
                        sanitizeProse("MoneyCraft 1.0.0 | Exact Fixed-Point Statement | Page " + (pageIdx + 1) + " of " + totalPages),
                        false
                    );
                    drawRightAlignedText(
                        cs,
                        mono,
                        thermal ? 6 : 8,
                        rightMargin,
                        bottomLimitY - 28,
                        sanitizeMonoCode("SHA256:" + model.sha256DigestHex().substring(0, 24)),
                        false
                    );
                }
            }

            doc.save(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new MoneyCraftException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "MC-PDF-RENDER-ERROR",
                "PDF Generation Failed",
                "Failed to generate deterministic PDF document: " + ex.getMessage()
            );
        }
    }

    String buildOfflineBrandHtml(PrintDocumentModel model, String manropeB64, String monoB64) {
        String accent = model.accentColorHex() != null ? model.accentColorHex() : "#006D68";
        StringBuilder sb = new StringBuilder(12288);
        sb.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"UTF-8\"><style>");
        sb.append("@font-face{font-family:'Manrope';src:url('data:font/ttf;base64,")
            .append(manropeB64)
            .append("') format('truetype');font-weight:200 800;font-style:normal;}");
        sb.append("@font-face{font-family:'JetBrains Mono';src:url('data:font/ttf;base64,")
            .append(monoB64)
            .append("') format('truetype');font-weight:400;font-style:normal;}");
        sb.append("body{font-family:'Manrope',sans-serif;font-weight:500;color:#0f172a;margin:24px;font-size:11px;}");
        sb.append("h2,h3,th,.mc-total{font-weight:700;}");
        sb.append(".mc-bar{height:4px;background:").append(escapeHtml(accent)).append(";margin-bottom:10px;}");
        sb.append(".mc-amount{font-family:'Manrope',sans-serif;font-weight:600;font-variant-numeric:tabular-nums lining-nums;text-align:right;}");
        sb.append(".mc-code{font-family:'JetBrains Mono',monospace;font-weight:400;font-feature-settings:'zero' 1,'calt' 0,'liga' 0;font-variant-ligatures:none;}");
        sb.append(".mc-watermark{color:#b42318;font-weight:700;letter-spacing:0.08em;font-size:10px;border:1px solid #b42318;padding:2px 6px;}");
        sb.append("table{width:100%;border-collapse:collapse;margin-top:10px;}th,td{border-bottom:1px solid #cbd5e1;padding:5px 4px;vertical-align:top;}");
        sb.append("</style></head><body>");
        sb.append("<div class=\"mc-bar\"></div>");
        sb.append("<div style=\"display:flex;justify-content:space-between;align-items:center;\">");
        sb.append("<div style=\"display:flex;align-items:center;gap:10px;\">");
        if (model.logoDataUri() != null && !model.logoDataUri().isBlank()) {
            sb.append("<img alt=\"Logo\" style=\"height:36px;max-width:120px;object-fit:contain;\" src=\"")
                .append(escapeHtml(model.logoDataUri()))
                .append("\"/>");
        }
        sb.append("<h2 style=\"margin:0;\">").append(escapeHtml(sanitizeProse(model.companyName()))).append("</h2></div>");
        sb.append("<span class=\"mc-code\">GSTIN: ")
            .append(escapeHtml(sanitizeMonoCode(model.companyGstin() != null ? model.companyGstin() : "UNREGISTERED")))
            .append("</span></div>");
        sb.append("<div style=\"display:flex;justify-content:space-between;margin-top:4px;\">");
        sb.append("<span>State: ").append(escapeHtml(sanitizeProse(model.stateName())))
            .append(" | Currency: &#x20B9; INR</span>");
        sb.append("<span class=\"mc-code\">")
            .append(escapeHtml(sanitizeMonoCode(model.documentCode() + " | " + model.dateBanner())))
            .append("</span></div>");
        sb.append("<div style=\"display:flex;justify-content:space-between;align-items:center;margin-top:8px;\">");
        sb.append("<h3 style=\"margin:0;color:").append(escapeHtml(accent)).append(";\">")
            .append(escapeHtml(sanitizeProse(model.documentTitle()))).append("</h3>");
        if (model.watermarkText() != null && !model.watermarkText().isBlank()) {
            sb.append("<span class=\"mc-watermark\">").append(escapeHtml(sanitizeProse(model.watermarkText()))).append("</span>");
        }
        sb.append("</div>");
        sb.append("<table><tbody>");
        for (PrintSectionRow row : model.rows()) {
            String trClass = row.kind() == RowKind.TOTAL_LINE || row.kind() == RowKind.SECTION_HEADER
                ? " class=\"mc-total\"" : "";
            sb.append("<tr").append(trClass).append("><td>").append(escapeHtml(sanitizeProse(row.col1()))).append("</td>");
            sb.append("<td class=\"mc-code\">").append(escapeHtml(sanitizeMonoCode(row.col2()))).append("</td>");
            sb.append("<td>").append(escapeHtml(sanitizeProse(row.col3()))).append("</td>");
            sb.append("<td class=\"mc-amount\">").append(escapeHtml(sanitizeProse(row.col4()))).append("</td></tr>");
        }
        sb.append("</tbody></table>");
        if (model.qrPayload() != null && !model.qrPayload().isBlank()) {
            sb.append("<div style=\"margin-top:12px;display:flex;justify-content:flex-end;align-items:center;gap:10px;\">");
            sb.append("<span class=\"mc-code\" style=\"font-size:9px;\">Signed QR Verified Offline</span>");
            sb.append(LocalQrSvgGenerator.toInlineSvg(model.qrPayload(), 84));
            sb.append("</div>");
        }
        sb.append("<footer style=\"margin-top:16px;font-size:9px;display:flex;justify-content:space-between;\">");
        sb.append("<span>MoneyCraft 1.0.0 | Exact Fixed-Point Statement</span>");
        sb.append("<span class=\"mc-code\">SHA256:")
            .append(escapeHtml(sanitizeMonoCode(model.sha256DigestHex().substring(0, 24))))
            .append("</span></footer></body></html>");
        return sb.toString();
    }

    private static PDRectangle resolvePdfBoxRectangle(String paperSize, String orientation) {
        String size = paperSize == null ? "A4" : paperSize.trim().toUpperCase(Locale.ROOT);
        PDRectangle base = switch (size) {
            case "A5" -> PDRectangle.A5;
            case "LETTER" -> PDRectangle.LETTER;
            case "LEGAL" -> PDRectangle.LEGAL;
            case "THERMAL_80MM" -> new PDRectangle(227, 842);
            case "THERMAL_58MM" -> new PDRectangle(164, 842);
            default -> PDRectangle.A4;
        };
        if ("LANDSCAPE".equalsIgnoreCase(orientation) && !size.startsWith("THERMAL_")) {
            return new PDRectangle(base.getHeight(), base.getWidth());
        }
        return base;
    }

    private static int[] parseHexRgb(String hex) {
        if (hex == null || !hex.startsWith("#")) {
            return new int[]{0, 109, 104};
        }
        String raw = hex.substring(1).trim();
        try {
            if (raw.length() == 3) {
                int r = Integer.parseInt(raw.substring(0, 1) + raw.substring(0, 1), 16);
                int g = Integer.parseInt(raw.substring(1, 2) + raw.substring(1, 2), 16);
                int b = Integer.parseInt(raw.substring(2, 3) + raw.substring(2, 3), 16);
                return new int[]{r, g, b};
            }
            if (raw.length() == 6) {
                int r = Integer.parseInt(raw.substring(0, 2), 16);
                int g = Integer.parseInt(raw.substring(2, 4), 16);
                int b = Integer.parseInt(raw.substring(4, 6), 16);
                return new int[]{r, g, b};
            }
        } catch (NumberFormatException ignored) {
            // Fall through to Brand Teal default
        }
        return new int[]{0, 109, 104};
    }

    private static PDImageXObject tryDecodePngLogo(PDDocument doc, String logoDataUri) {
        if (logoDataUri == null || logoDataUri.isBlank()) {
            return null;
        }
        String lower = logoDataUri.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("data:image/png;base64,")) {
            return null;
        }
        try {
            byte[] pngBytes = Base64.getDecoder().decode(logoDataUri.substring("data:image/png;base64,".length()));
            return PDImageXObject.createFromByteArray(doc, pngBytes, "company-logo");
        } catch (IllegalArgumentException | IOException ignored) {
            return null;
        }
    }

    private static void drawVectorQr(PDPageContentStream cs, boolean[][] matrix, int startX, int startY, int moduleSize)
        throws IOException {
        int rows = matrix.length;
        int box = rows * moduleSize + 4;
        setFillRgb(cs, 255, 255, 255);
        cs.addRect(startX - 2, startY - 2, box, box);
        cs.fill();
        setFillRgb(cs, 15, 23, 42);
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < matrix[r].length; c++) {
                if (matrix[r][c]) {
                    int x = startX + c * moduleSize;
                    int y = startY + (rows - 1 - r) * moduleSize;
                    cs.addRect(x, y, moduleSize, moduleSize);
                }
            }
        }
        cs.fill();
    }

    private static void drawText(
        PDPageContentStream cs,
        PDType0Font font,
        int fontSize,
        int x,
        int y,
        String text,
        boolean bold
    ) throws IOException {
        if (text == null || text.isEmpty()) {
            return;
        }
        cs.beginText();
        cs.setFont(font, fontSize);
        if (bold) {
            cs.setRenderingMode(RenderingMode.FILL_STROKE);
            cs.setLineWidth(new BigDecimal(fontSize).multiply(new BigDecimal("0.032")).floatValue());
        } else {
            cs.setRenderingMode(RenderingMode.FILL);
        }
        cs.newLineAtOffset(x, y);
        cs.showText(text);
        if (bold) {
            cs.setRenderingMode(RenderingMode.FILL);
        }
        cs.endText();
    }

    /**
     * Exact FontBox glyph-width right-alignment using {@code PDFont.getStringWidth(text)}
     * (replacing legacy character-count heuristics).
     */
    private static void drawRightAlignedText(
        PDPageContentStream cs,
        PDType0Font font,
        int fontSize,
        int rightEdgeX,
        int y,
        String text,
        boolean bold
    ) throws IOException {
        if (text == null || text.isEmpty()) {
            return;
        }
        BigDecimal glyphWidthUnits = BigDecimal.valueOf(font.getStringWidth(text));
        BigDecimal exactWidthPt = glyphWidthUnits
            .multiply(BigDecimal.valueOf(fontSize))
            .divide(THOUSAND, 2, RoundingMode.HALF_UP);
        int startX = Math.max(10, BigDecimal.valueOf(rightEdgeX).subtract(exactWidthPt).intValue());
        drawText(cs, font, fontSize, startX, y, text, bold);
    }

    private static void drawHorizontalRule(PDPageContentStream cs, int leftX, int rightX, int y, int[] rgb)
        throws IOException {
        setStrokeRgb(cs, rgb[0], rgb[1], rgb[2]);
        cs.setLineWidth(1);
        cs.moveTo(leftX, y);
        cs.lineTo(rightX, y);
        cs.stroke();
        setStrokeRgb(cs, 15, 23, 42);
    }

    private static void setFillRgb(PDPageContentStream cs, int r, int g, int b) throws IOException {
        cs.setNonStrokingColor(rgbChannel(r), rgbChannel(g), rgbChannel(b));
    }

    private static void setStrokeRgb(PDPageContentStream cs, int r, int g, int b) throws IOException {
        cs.setStrokingColor(rgbChannel(r), rgbChannel(g), rgbChannel(b));
    }

    private static float rgbChannel(int channel) {
        int clamped = Math.max(0, Math.min(255, channel));
        return BigDecimal.valueOf(clamped)
            .divide(BigDecimal.valueOf(255), 4, RoundingMode.HALF_UP)
            .floatValue();
    }

    private static void appendTrialBalanceHierarchy(
        List<PrintSectionRow> rows,
        List<ReportingDtos.TrialBalanceRowDto> nodes,
        int depth
    ) {
        if (nodes == null) {
            return;
        }
        String indent = "  ".repeat(Math.min(depth, 4));
        for (ReportingDtos.TrialBalanceRowDto n : nodes) {
            rows.add(PrintSectionRow.itemLine(
                indent + n.name(),
                n.code() != null && !n.code().isBlank() ? n.code() : n.rowType(),
                "\u20B9 " + formatSignedDisplay(n.closingDebit()),
                "\u20B9 " + formatSignedDisplay(n.closingCredit())
            ));
            if (n.children() != null && !n.children().isEmpty()) {
                appendTrialBalanceHierarchy(rows, n.children(), depth + 1);
            }
        }
    }

    private static void appendStatementChildren(
        List<PrintSectionRow> rows,
        List<ReportingDtos.FinancialStatementLineDto> children,
        int depth
    ) {
        if (children == null) {
            return;
        }
        String indent = "  ".repeat(Math.min(depth, 4));
        for (ReportingDtos.FinancialStatementLineDto child : children) {
            rows.add(PrintSectionRow.itemLine(
                indent + child.name(),
                child.code() != null ? child.code() : child.lineType(),
                child.pctOfSales() != null ? child.pctOfSales() + "%" : child.lineType(),
                "\u20B9 " + formatSignedDisplay(child.amount())
            ));
            if (child.children() != null && !child.children().isEmpty()) {
                appendStatementChildren(rows, child.children(), depth + 1);
            }
        }
    }

    private static List<List<PrintSectionRow>> paginateRows(List<PrintSectionRow> allRows, int maxPerPage) {
        List<List<PrintSectionRow>> pages = new ArrayList<>();
        for (int i = 0; i < allRows.size(); i += maxPerPage) {
            pages.add(allRows.subList(i, Math.min(allRows.size(), i + maxPerPage)));
        }
        return pages;
    }

    private static String formatSignedDisplay(String rawAmount) {
        if (rawAmount == null || rawAmount.isBlank()) {
            return "0.00";
        }
        String trimmed = rawAmount.trim();
        if (trimmed.startsWith("-")) {
            return "\u2212" + trimmed.substring(1);
        }
        return trimmed;
    }

    static String sanitizeMonoCode(String raw) {
        if (raw == null || raw.isBlank()) {
            return "-";
        }
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch == '\u20B9') {
                sb.append("INR");
            } else if (ch >= '\uFB00' && ch <= '\uFB06') {
                continue;
            } else if (ch >= 0x20 && ch <= 0x7E) {
                sb.append(ch);
            } else if (ch == '\u2212') {
                sb.append('-');
            }
        }
        return sb.isEmpty() ? "-" : sb.toString();
    }

    static String sanitizeProse(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch >= '\uFB00' && ch <= '\uFB06') {
                continue;
            }
            if (ch == '\u20B9' || ch == '\u2212' || (ch >= 0x20 && ch <= 0x00FF)) {
                sb.append(ch);
            } else if (Character.isWhitespace(ch)) {
                sb.append(' ');
            }
        }
        return sb.toString();
    }

    private static String truncate(String val, int maxChars) {
        if (val == null) {
            return "";
        }
        if (val.length() <= maxChars) {
            return val;
        }
        return val.substring(0, Math.max(1, maxChars - 1));
    }

    private static String escapeHtml(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;");
    }

    private static String resolveVoucherPrintTitle(
        VoucherDtos.VoucherDetailDto voucher,
        String customTitle,
        PrintDtos.PrintConfigDto config
    ) {
        if (customTitle != null && !customTitle.isBlank()) {
            return sanitizeProse(customTitle);
        }
        String cat = voucher.voucherTypeCategory() == null ? "" : voucher.voucherTypeCategory();
        return switch (cat) {
            case "SALES" -> config != null && config.invoiceTitle() != null && !config.invoiceTitle().isBlank()
                ? config.invoiceTitle()
                : "TAX INVOICE";
            case "PURCHASE_ORDER" -> config != null && config.purchaseOrderTitle() != null
                && !config.purchaseOrderTitle().isBlank()
                ? config.purchaseOrderTitle()
                : "PURCHASE ORDER";
            case "PURCHASE" -> "PURCHASE INVOICE";
            case "CREDIT_NOTE" -> "CREDIT NOTE";
            case "DEBIT_NOTE" -> "DEBIT NOTE";
            case "PAYMENT" -> "PAYMENT VOUCHER";
            case "RECEIPT" -> "RECEIPT VOUCHER";
            case "CONTRA" -> "CONTRA VOUCHER";
            default -> (voucher.voucherTypeName() != null
                ? voucher.voucherTypeName().toUpperCase(Locale.ROOT) + " VOUCHER"
                : "ACCOUNTING VOUCHER");
        };
    }

    private static String firstLineLedgerName(VoucherDtos.VoucherDetailDto voucher) {
        if (voucher.lines() != null && !voucher.lines().isEmpty()) {
            return voucher.lines().getFirst().ledgerName();
        }
        return "-";
    }

    private static BigDecimal parseDec(String raw) {
        if (raw == null || raw.isBlank()) {
            return BigDecimal.ZERO;
        }
        return new BigDecimal(raw.trim());
    }

    private PrintDtos.PrintConfigDto loadEffectivePrintConfig(UUID companyId) {
        if (companyPrintConfigService == null) {
            return CompanyPrintConfigService.defaults(companyId);
        }
        return companyPrintConfigService.loadEffectiveConfig(companyId);
    }

    private TallyLevel3ReportingService requireLevel3Service() {
        if (tallyLevel3ReportingService == null) {
            throw new MoneyCraftException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "MC-PDF-REPORT-SERVICE-UNAVAILABLE",
                "Reporting Service Unavailable",
                "Level 3 reporting service is not wired for this report PDF."
            );
        }
        return tallyLevel3ReportingService;
    }

    private CompanyPrintHeader loadCompanyPrintHeader(UUID companyId, UUID preferredGstinId, UUID partyLedgerId) {
        return businessTxTemplate.execute(tx -> {
            List<CompanyPrintHeader> headers = businessJdbcTemplate.query(
                """
                SELECT c.code, c.legal_name AS name, COALESCE(c.state_code, '33') AS state_code,
                       c.address_lines, c.pan_plain_masked, c.currency_scale,
                       (
                         SELECT g.gstin
                           FROM mc_gst_registration g
                          WHERE g.company_id = c.id
                            AND g.active = true
                          ORDER BY CASE WHEN g.id = ? THEN 0 WHEN g.is_default THEN 1 ELSE 2 END,
                                   g.created_at ASC
                          LIMIT 1
                       ) AS company_gstin,
                       (
                         SELECT l.gstin
                           FROM mc_ledger l
                          WHERE l.company_id = c.id
                            AND l.id = ?
                       ) AS party_gstin,
                       (
                         SELECT l.mailing_address
                           FROM mc_ledger l
                          WHERE l.company_id = c.id
                            AND l.id = ?
                       ) AS party_address
                  FROM mc_company c
                 WHERE c.id = ?
                """,
                (rs, rowNum) -> new CompanyPrintHeader(
                    rs.getString("code"),
                    rs.getString("name"),
                    rs.getString("state_code"),
                    rs.getString("company_gstin"),
                    rs.getString("party_gstin"),
                    rs.getString("address_lines"),
                    rs.getString("pan_plain_masked"),
                    rs.getString("party_address"),
                    rs.getInt("currency_scale")
                ),
                preferredGstinId,
                partyLedgerId,
                partyLedgerId,
                companyId
            );
            if (headers.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-COMPANY-NOT-FOUND",
                    "Company Not Found",
                    "Company " + companyId + " does not exist."
                );
            }
            return headers.getFirst();
        });
    }

    private VoucherStatutoryPrintMeta loadVoucherStatutoryMeta(UUID companyId, UUID journalId) {
        return businessTxTemplate.execute(tx -> {
            VoucherStatutoryPrintMeta einv = businessJdbcTemplate.query(
                """
                SELECT irn, ack_no, signed_qr_code
                  FROM mc_einvoice_irn
                 WHERE company_id = ? AND journal_id = ? AND irn IS NOT NULL
                 ORDER BY updated_at DESC LIMIT 1
                """,
                rs -> rs.next()
                    ? new VoucherStatutoryPrintMeta(
                        rs.getString("irn"), rs.getString("ack_no"), rs.getString("signed_qr_code"), null
                    )
                    : new VoucherStatutoryPrintMeta(null, null, null, null),
                companyId,
                journalId
            );
            String ewb = businessJdbcTemplate.query(
                """
                SELECT ewb_no FROM mc_eway_bill
                 WHERE company_id = ? AND journal_id = ? AND ewb_no IS NOT NULL
                 ORDER BY updated_at DESC LIMIT 1
                """,
                rs -> rs.next() ? rs.getString("ewb_no") : null,
                companyId,
                journalId
            );
            return new VoucherStatutoryPrintMeta(
                einv != null ? einv.irn() : null,
                einv != null ? einv.ackNo() : null,
                einv != null ? einv.signedQrCode() : null,
                ewb
            );
        });
    }

    private Map<UUID, String> loadItemHsnMap(
        UUID companyId,
        List<VoucherDtos.VoucherInventoryLineDto> invLines
    ) {
        Map<UUID, String> map = new LinkedHashMap<>();
        if (invLines == null || invLines.isEmpty()) {
            return map;
        }
        businessTxTemplate.executeWithoutResult(tx -> businessJdbcTemplate.query(
            """
            SELECT si.id, COALESCE(si.hsn_sac_code, sg.hsn_sac_code, '-') AS hsn
              FROM mc_stock_item si
              LEFT JOIN mc_stock_group sg
                     ON sg.company_id = si.company_id AND sg.id = si.stock_group_id
             WHERE si.company_id = ?
            """,
            rs -> {
                map.put(rs.getObject("id", UUID.class), rs.getString("hsn"));
            },
            companyId
        ));
        return map;
    }

    private List<HsnTaxSummaryRow> loadVoucherHsnTaxSummary(
        UUID companyId,
        VoucherDtos.VoucherDetailDto voucher,
        Map<UUID, String> itemHsns,
        int scale
    ) {
        return businessTxTemplate.execute(tx -> {
            List<HsnTaxSummaryRow> fromAlloc = businessJdbcTemplate.query(
                """
                SELECT COALESCE(NULLIF(trim(hsn_sac_code), ''), '-') AS hsn,
                       COALESCE(SUM(assessable_value), 0) AS taxable,
                       COALESCE(SUM(cgst_amount), 0) AS cgst,
                       COALESCE(SUM(sgst_utgst_amount), 0) AS sgst,
                       COALESCE(SUM(igst_amount), 0) AS igst,
                       COALESCE(SUM(cess_amount), 0) AS cess
                  FROM mc_tax_allocation
                 WHERE company_id = ? AND journal_id = ?
                 GROUP BY COALESCE(NULLIF(trim(hsn_sac_code), ''), '-')
                 ORDER BY hsn ASC
                """,
                (rs, rowNum) -> {
                    BigDecimal cgst = rs.getBigDecimal("cgst");
                    BigDecimal sgst = rs.getBigDecimal("sgst");
                    BigDecimal igst = rs.getBigDecimal("igst");
                    BigDecimal cess = rs.getBigDecimal("cess");
                    return new HsnTaxSummaryRow(
                        rs.getString("hsn"),
                        rs.getBigDecimal("taxable"),
                        cgst,
                        sgst,
                        igst,
                        cess,
                        cgst.add(sgst).add(igst).add(cess)
                    );
                },
                companyId,
                voucher.id()
            );
            if (!fromAlloc.isEmpty()) {
                return fromAlloc;
            }
            if (voucher.inventoryLines() == null || voucher.inventoryLines().isEmpty()) {
                return List.of();
            }
            Map<String, BigDecimal> taxableByHsn = new LinkedHashMap<>();
            for (VoucherDtos.VoucherInventoryLineDto inv : voucher.inventoryLines()) {
                String hsn = itemHsns != null && inv.stockItemId() != null
                    ? itemHsns.getOrDefault(inv.stockItemId(), "-")
                    : "-";
                taxableByHsn.merge(hsn, parseDec(inv.amount()), BigDecimal::add);
            }
            List<HsnTaxSummaryRow> fallback = new ArrayList<>();
            for (Map.Entry<String, BigDecimal> e : taxableByHsn.entrySet()) {
                fallback.add(new HsnTaxSummaryRow(
                    e.getKey(),
                    e.getValue().setScale(scale, RoundingMode.HALF_UP),
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO
                ));
            }
            return fallback;
        });
    }

    private String resolveBankDetails(UUID companyId, PrintDtos.PrintConfigDto config) {
        if (!config.showBankDetails()) {
            return null;
        }
        if (config.bankDetailsOverride() != null && !config.bankDetailsOverride().isBlank()) {
            return config.bankDetailsOverride();
        }
        return businessTxTemplate.execute(tx -> {
            List<String> banks = businessJdbcTemplate.query(
                """
                SELECT l.name, l.bank_name, l.bank_branch, l.bank_ifsc_code, l.upi_id
                  FROM mc_ledger l
                  JOIN mc_account_group g
                    ON g.company_id = l.company_id AND g.id = l.group_id
                 WHERE l.company_id = ?
                   AND l.active = true
                   AND lower(g.name) IN ('bank accounts', 'bank od a/c', 'bank occ a/c')
                 ORDER BY l.created_at ASC
                 LIMIT 1
                """,
                (rs, rowNum) -> {
                    StringBuilder sb = new StringBuilder();
                    String bankName = rs.getString("bank_name");
                    sb.append(bankName != null && !bankName.isBlank() ? bankName : rs.getString("name"));
                    String branch = rs.getString("bank_branch");
                    if (branch != null && !branch.isBlank()) {
                        sb.append(" (").append(branch).append(")");
                    }
                    String ifsc = rs.getString("bank_ifsc_code");
                    if (ifsc != null && !ifsc.isBlank()) {
                        sb.append(" | IFSC: ").append(ifsc);
                    }
                    String upi = rs.getString("upi_id");
                    if (upi != null && !upi.isBlank()) {
                        sb.append(" | UPI: ").append(upi);
                    }
                    return sb.toString();
                },
                companyId
            );
            return banks.isEmpty() ? null : banks.getFirst();
        });
    }

    private static byte[] readClasspathBytes(String resourcePath) {
        try (InputStream in = new ClassPathResource(resourcePath).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException ex) {
            throw new IllegalStateException("Missing bundled Brand v0.2.0 TrueType font: " + resourcePath, ex);
        }
    }

    private static String computeVerificationDigest(String seed) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(seed.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    record CompanyPrintHeader(
        String companyCode,
        String companyName,
        String stateName,
        String companyGstin,
        String fallbackPartyGstin,
        String companyAddress,
        String companyPanMasked,
        String partyAddress,
        int currencyScale
    ) {
    }

    record VoucherStatutoryPrintMeta(
        String irn,
        String ackNo,
        String signedQrCode,
        String ewbNo
    ) {
    }

    record HsnTaxSummaryRow(
        String hsnCode,
        BigDecimal taxableValue,
        BigDecimal cgst,
        BigDecimal sgst,
        BigDecimal igst,
        BigDecimal cess,
        BigDecimal totalTax
    ) {
    }

    enum RowKind {
        KV,
        SECTION_HEADER,
        ITEM_LINE,
        TOTAL_LINE,
        PROSE_NOTE,
        CODE_META
    }

    record PrintSectionRow(
        RowKind kind,
        String col1,
        String col2,
        String col3,
        String col4
    ) {
        static PrintSectionRow kv(String label, String value, String codeRight) {
            return new PrintSectionRow(RowKind.KV, label, value, codeRight, "");
        }

        static PrintSectionRow sectionHeader(String c1, String c2, String c3, String c4) {
            return new PrintSectionRow(RowKind.SECTION_HEADER, c1, c2, c3, c4);
        }

        static PrintSectionRow itemLine(String c1, String c2, String c3, String c4) {
            return new PrintSectionRow(RowKind.ITEM_LINE, c1, c2, c3, c4);
        }

        static PrintSectionRow totalLine(String label, String badge, String totalAmt) {
            return new PrintSectionRow(RowKind.TOTAL_LINE, label, badge, "", totalAmt);
        }

        static PrintSectionRow proseNote(String note) {
            return new PrintSectionRow(RowKind.PROSE_NOTE, note, "", "", "");
        }

        static PrintSectionRow codeMeta(String label, String code) {
            return new PrintSectionRow(RowKind.CODE_META, label, code, "", "");
        }
    }

    private static <T> T requireService(T svc, String label) {
        if (svc == null) {
            throw new MoneyCraftException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "MC-PRINT-SERVICE-UNAVAILABLE",
                label + " Service Unavailable",
                label + " statutory service is not wired into this print context."
            );
        }
        return svc;
    }

    private static <T> String sumGstr1Field(List<T> rows, Function<T, String> getter) {
        BigDecimal sum = BigDecimal.ZERO;
        if (rows != null) {
            for (T r : rows) {
                sum = sum.add(parseDec(getter.apply(r)));
            }
        }
        return ExactMoneyValidator.formatExactScale(sum.setScale(2, RoundingMode.HALF_UP), 2);
    }

    private static String sumGstr1B2bTax(List<StatutoryDtos.Gstr1B2bRowDto> rows) {
        BigDecimal sum = BigDecimal.ZERO;
        if (rows != null) {
            for (StatutoryDtos.Gstr1B2bRowDto r : rows) {
                sum = sum.add(parseDec(r.igstAmount())).add(parseDec(r.cgstAmount()))
                    .add(parseDec(r.sgstAmount())).add(parseDec(r.cessAmount()));
            }
        }
        return ExactMoneyValidator.formatExactScale(sum.setScale(2, RoundingMode.HALF_UP), 2);
    }

    private static String sumGstr1B2clTax(List<StatutoryDtos.Gstr1B2clRowDto> rows) {
        BigDecimal sum = BigDecimal.ZERO;
        if (rows != null) {
            for (StatutoryDtos.Gstr1B2clRowDto r : rows) {
                sum = sum.add(parseDec(r.igstAmount())).add(parseDec(r.cessAmount()));
            }
        }
        return ExactMoneyValidator.formatExactScale(sum.setScale(2, RoundingMode.HALF_UP), 2);
    }

    private static String sumGstr1B2csTax(List<StatutoryDtos.Gstr1B2csRowDto> rows) {
        BigDecimal sum = BigDecimal.ZERO;
        if (rows != null) {
            for (StatutoryDtos.Gstr1B2csRowDto r : rows) {
                sum = sum.add(parseDec(r.igstAmount())).add(parseDec(r.cgstAmount()))
                    .add(parseDec(r.sgstAmount())).add(parseDec(r.cessAmount()));
            }
        }
        return ExactMoneyValidator.formatExactScale(sum.setScale(2, RoundingMode.HALF_UP), 2);
    }

    private static String sumGstr9RowTax(StatutoryDtos.Gstr9TableRowDto r) {
        BigDecimal sum = parseDec(r.igstAmount()).add(parseDec(r.cgstAmount()))
            .add(parseDec(r.sgstAmount())).add(parseDec(r.cessAmount()));
        return ExactMoneyValidator.formatExactScale(sum.setScale(2, RoundingMode.HALF_UP), 2);
    }

    private static BigDecimal parseOptionalTolerance(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            BigDecimal parsed = new BigDecimal(raw.trim());
            if (parsed.signum() < 0) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-PRINT-INVALID-TOLERANCE",
                    "Invalid Tolerance Amount",
                    "tolerance must be a non-negative exact decimal."
                );
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-PRINT-INVALID-TOLERANCE",
                "Invalid Tolerance Amount",
                "tolerance '" + raw + "' is not a valid decimal number."
            );
        }
    }

    private static String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) {
                return c.trim();
            }
        }
        return null;
    }

    record PrintDocumentModel(
        String companyName,
        String companyCode,
        String companyGstin,
        String stateName,
        String documentTitle,
        String documentCode,
        String dateBanner,
        List<PrintSectionRow> rows,
        String sha256DigestHex,
        String paperSize,
        String orientation,
        String accentColorHex,
        String watermarkText,
        String logoDataUri,
        String qrPayload,
        String footerNote
    ) {
    }
}
