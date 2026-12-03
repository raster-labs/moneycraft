package com.raster.moneycraft.print.service;

import com.raster.moneycraft.accounting.dto.CursorPage;
import com.raster.moneycraft.accounting.dto.VoucherDtos;
import com.raster.moneycraft.accounting.service.VoucherService;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.inventory.dto.SupplyChainReportDtos;
import com.raster.moneycraft.inventory.service.ValuationService;
import com.raster.moneycraft.print.dto.PrintDtos;
import com.raster.moneycraft.reporting.dto.ReportingDtos;
import com.raster.moneycraft.reporting.service.FinancialStatementService;
import com.raster.moneycraft.reporting.service.TallyLevel3ReportingService;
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
        "bills-pending"
    );

    private final RbacAuthorizationService rbacGuard;
    private final VoucherService voucherService;
    private final FinancialStatementService financialStatementService;
    private final TallyLevel3ReportingService tallyLevel3ReportingService;
    private final ValuationService valuationService;
    private final CompanyPrintConfigService companyPrintConfigService;
    private final PlaywrightBrowserPool playwrightBrowserPool;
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
                CursorPage<VoucherDtos.VoucherSummaryDto> page = voucherService.listVouchers(
                    principal, companyId, req.fromDate(), req.toDate(),
                    null, null, null, null, includeOpt, true, 500, null
                );
                title = "DAY BOOK REGISTER";
                codeLabel = "RPT-DAYBOOK";
                dateBanner = (req.fromDate() != null ? req.fromDate().toString() : "Start")
                    + " to " + (req.toDate() != null ? req.toDate().toString() : "Current");
                rows.add(PrintSectionRow.sectionHeader("PARTICULARS & TYPE", "VCH NO / DATE", "STATUS", "DEBIT AMOUNT"));
                for (VoucherDtos.VoucherSummaryDto v : page.items()) {
                    rows.add(PrintSectionRow.itemLine(
                        (v.primaryParticulars() != null ? v.primaryParticulars() : v.voucherTypeName())
                            + " [" + v.voucherTypeName() + "]",
                        (v.voucherNumber() != null ? v.voucherNumber() : "-") + " " + v.voucherDate(),
                        v.status(),
                        "\u20B9 " + formatSignedDisplay(v.totalDebit())
                    ));
                }
                String exactTotalDebit = sumDayBookDebit(page.items(), header.currencyScale());
                rows.add(PrintSectionRow.totalLine(
                    "Total Day Book Vouchers",
                    "COUNT=" + page.items().size(),
                    "\u20B9 " + formatSignedDisplay(exactTotalDebit)
                ));
                summarySeed = "DAYBOOK|" + page.items().size() + "|" + exactTotalDebit;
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
