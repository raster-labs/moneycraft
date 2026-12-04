package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.device.CompletionEvidenceSource;
import com.raster.moneycraft.desktop.device.DeviceAuthorityContext;
import com.raster.moneycraft.desktop.device.DeviceProfile;
import com.raster.moneycraft.desktop.device.PagePrintAdapter;
import com.raster.moneycraft.desktop.device.PrintAttemptLedger;
import com.raster.moneycraft.desktop.device.PrintAttemptRecord;
import com.raster.moneycraft.desktop.device.PrintableDocumentModel;
import com.raster.moneycraft.desktop.device.PrintableLineItem;
import com.raster.moneycraft.desktop.device.RawDevicePrintCompiler;
import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import javax.print.Doc;
import javax.print.DocFlavor;
import javax.print.DocPrintJob;
import javax.print.PrintException;
import javax.print.PrintService;
import javax.print.PrintServiceLookup;
import javax.print.SimpleDoc;
import javax.swing.JFileChooser;

/**
 * Coordinates real OS-driver page printing ({@link PagePrintAdapter}), raw ESC/POS / ESC/P / TSPL
 * compilation ({@link RawDevicePrintCompiler}), 7-state AES-GCM {@link PrintAttemptLedger} custody,
 * active-report PDF slug resolution across all 25 backend report types, audited duplicate reprint
 * dispatch, and deterministic PDF / Excel file persistence ({@code GAP-W5-SWG-001}, {@code WF-RPT-011},
 * {@code WF-RPT-012}).
 */
public final class DesktopPrintCoordinator {

    public enum OutputProfileKind {
        OS_PAGE_PDF("OS Page Printer (PDF — PagePrintAdapter)"),
        EPSON_ESC_POS("Thermal 80mm Receipt (ESC/POS — RawDevicePrintCompiler)"),
        DOT_MATRIX_ESC_P("Dot-Matrix Continuous Form (ESC/P — RawDevicePrintCompiler)"),
        BARCODE_LABEL_TSPL("Barcode Label 50mm (TSPL — RawDevicePrintCompiler)");

        private final String label;

        OutputProfileKind(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public record RawSubmissionOutcome(
        boolean dataTransferredToSpooler,
        boolean printerHardwareConfirmed,
        String diagnostic
    ) {
    }

    @FunctionalInterface
    public interface RawDeviceTransport {
        RawSubmissionOutcome submitRawBytes(DeviceProfile profile, String destination, byte[] rawBytes);
    }

    public record PrintAttemptMetadata(
        UUID documentId,
        long documentVersion,
        boolean voucherDocument,
        UUID voucherId,
        String reportSlug,
        Map<String, Object> filterBody,
        PrintableDocumentModel printableModel,
        OutputProfileKind profileKind,
        String destination
    ) {
        public PrintAttemptMetadata {
            filterBody = filterBody == null ? Map.of() : Map.copyOf(filterBody);
        }
    }

    private final PrintAttemptLedger attemptLedger;
    private final RawDevicePrintCompiler rawCompiler = new RawDevicePrintCompiler();
    private final Map<UUID, PrintAttemptMetadata> attemptMetadataById = new ConcurrentHashMap<>();

    private PagePrintAdapter.OsPagePrintBackend osPageBackend = new PagePrintAdapter.JavaxPrintOsBackend();
    private PagePrintAdapter pagePrintAdapter;
    private RawDeviceTransport rawDeviceTransport = new JavaxRawPrintTransport();
    private OutputProfileKind selectedProfileKind = OutputProfileKind.OS_PAGE_PDF;
    private String selectedPrinterDestination = "OS-DEFAULT-PRINTER";
    private Function<String, Path> exportTargetResolver;
    private Path lastExportedPdfPath;
    private Path lastExportedExcelPath;
    private Path lastExportedStatutoryPath;
    private byte[] lastDispatchedRawBytes;

    public DesktopPrintCoordinator(PrintAttemptLedger attemptLedger) {
        this.attemptLedger = Objects.requireNonNull(attemptLedger, "attemptLedger must not be null");
        this.pagePrintAdapter = new PagePrintAdapter(attemptLedger, this.osPageBackend);
        List<String> discovered = discoverOsPrintServices();
        if (!discovered.isEmpty()) {
            this.selectedPrinterDestination = sanitizeDestinationName(discovered.get(0));
        }
    }

    public PagePrintAdapter pagePrintAdapter() {
        return pagePrintAdapter;
    }

    public RawDevicePrintCompiler rawDevicePrintCompiler() {
        return rawCompiler;
    }

    public void setOsPagePrintBackend(PagePrintAdapter.OsPagePrintBackend backend) {
        this.osPageBackend = Objects.requireNonNull(backend, "backend must not be null");
        this.pagePrintAdapter = new PagePrintAdapter(attemptLedger, this.osPageBackend);
    }

    public void setRawDeviceTransport(RawDeviceTransport transport) {
        this.rawDeviceTransport = Objects.requireNonNull(transport, "transport must not be null");
    }

    public void setExportTargetResolver(Function<String, Path> resolver) {
        this.exportTargetResolver = resolver;
    }

    public OutputProfileKind selectedProfileKind() {
        return selectedProfileKind;
    }

    public void setSelectedProfileKind(OutputProfileKind kind) {
        if (kind != null) {
            this.selectedProfileKind = kind;
        }
    }

    public String selectedPrinterDestination() {
        return selectedPrinterDestination;
    }

    public void setSelectedPrinterDestination(String destination) {
        if (destination != null && !destination.isBlank()) {
            this.selectedPrinterDestination = sanitizeDestinationName(destination);
        }
    }

    public Optional<Path> lastExportedPdfPath() {
        return Optional.ofNullable(lastExportedPdfPath);
    }

    public Optional<Path> lastExportedExcelPath() {
        return Optional.ofNullable(lastExportedExcelPath);
    }

    public Optional<Path> lastExportedStatutoryPath() {
        return Optional.ofNullable(lastExportedStatutoryPath);
    }

    public Optional<byte[]> lastDispatchedRawBytes() {
        return Optional.ofNullable(lastDispatchedRawBytes == null ? null : lastDispatchedRawBytes.clone());
    }

    public Optional<PrintAttemptMetadata> metadataForAttempt(UUID attemptId) {
        return attemptId == null ? Optional.empty() : Optional.ofNullable(attemptMetadataById.get(attemptId));
    }

    /**
     * Safely enumerates installed OS printers via {@link PrintServiceLookup} (headless-safe).
     */
    public List<String> discoverOsPrintServices() {
        List<String> names = new ArrayList<>();
        try {
            PrintService[] services = PrintServiceLookup.lookupPrintServices(null, null);
            if (services != null) {
                for (PrintService svc : services) {
                    if (svc != null && svc.getName() != null && !svc.getName().isBlank()) {
                        names.add(svc.getName().trim());
                    }
                }
            }
        } catch (Throwable ignored) {
            // Headless or CUPS-unavailable environments cleanly return empty list.
        }
        return List.copyOf(names);
    }

    /**
     * Resolves the exact backend {@code /reports/{reportType}/pdf} slug for the active Swing
     * view and report route (covers all Financial, Inventory, Statutory, Audit, and Wave 7 Banking
     * report slugs — NEVER falling back to {@code trial-balance} for any {@code BANKING:*} route).
     */
    public static String resolveReportPdfSlug(String activeViewName, String activeReportRoute) {
        return resolveReportPdfSlug(activeViewName, activeReportRoute, null);
    }

    public static String resolveReportPdfSlug(
        String activeViewName,
        String activeReportRoute,
        String depositSlipType
    ) {
        if (MoneyCraftDesktopFrame.VIEW_TRIAL_BALANCE.equals(activeViewName)) {
            return "trial-balance";
        }
        if (MoneyCraftDesktopFrame.VIEW_DAY_BOOK.equals(activeViewName)) {
            return "day-book";
        }
        if (activeReportRoute == null || activeReportRoute.isBlank()) {
            return "trial-balance";
        }
        return switch (activeReportRoute) {
            case "REPORT:BALANCE_SHEET" -> "balance-sheet";
            case "REPORT:PROFIT_AND_LOSS" -> "profit-and-loss";
            case "REPORT:SCHEDULE_III" -> "schedule-iii";
            case "REPORT:CASH_FLOW" -> "cash-flow";
            case "REPORT:FUNDS_FLOW" -> "funds-flow";
            case "REPORT:RATIO_ANALYSIS" -> "ratios";
            case "REPORT:STOCK_SUMMARY", "INV_BOOK:GROUP_SUMMARY" -> "stock-summary";
            case "INV_STMT:STOCK_QUERY" -> "stock-query";
            case "INV_STMT:GODOWN_SUMMARY" -> "godown-summary";
            case "INV_BOOK:BATCH_AGEING" -> "batch-ageing";
            case "INV_BOOK:MOVEMENT_ANALYSIS" -> "movement-analysis";
            case "INV_BOOK:SALES_BILLS_PENDING", "INV_BOOK:PURCHASE_BILLS_PENDING" -> "bills-pending";
            case "BOOK:LEDGER_VOUCHERS" -> "ledger-statement";
            case "BOOK:GROUP_SUMMARY" -> "group-summary";
            case "STATEMENT:BILLS_RECEIVABLE" -> "bills-receivable";
            case "STATEMENT:BILLS_PAYABLE" -> "bills-payable";
            case "STATEMENT:LEDGER_OUTSTANDINGS", "STATEMENT:GROUP_OUTSTANDINGS", "STATEMENT:AGEING" -> "ageing";
            case "STATEMENT:COST_CENTRES" -> "cost-centres";
            case "STATEMENT:STATISTICS" -> "statistics";
            // Wave 6 Statutory & Audit PDF Slugs (GAP-W6-SWG-013)
            case "STAT_REPORT:GSTR_1", "STAT_REPORT:HSN_SUMMARY", "STAT_REPORT:GST_UNCERTAIN" -> "gstr-1";
            case "STAT_REPORT:GSTR_2B" -> "gstr-2b";
            case "STAT_REPORT:GSTR_3B" -> "gstr-3b";
            case "STAT_REPORT:GSTR_9" -> "gstr-9";
            case "STAT_REPORT:IMS" -> "ims";
            case "STAT_REPORT:EINVOICE" -> "einvoice-register";
            case "STAT_REPORT:EWAY_BILL" -> "eway-bill-register";
            case "STAT_REPORT:TDS_26Q", "STAT_REPORT:TDS_CHALLAN", "STAT_REPORT:TDS_OUTSTANDINGS" -> "tds-26q";
            case "STAT_REPORT:TCS_27EQ" -> "tcs-27eq";
            case "AUDIT:EDIT_LOG" -> "edit-log";
            // Wave 7 Banking, Auto-BRS, Cheque Register/Print, Deposit Slips, Post-Dated & OCR Slugs (W7-SWG-010)
            case "BANKING:BRS", "BANKING:BRS_SUMMARY" -> "brs";
            case "BANKING:CHEQUE_REGISTER", "BANKING:PAYMENT_ADVICE" -> "cheque-register";
            case "BANKING:CHEQUE_PRINT" -> "cheque-print";
            case "BANKING:DEPOSIT_SLIP" -> {
                if ("CASH".equalsIgnoreCase(depositSlipType)) {
                    yield "cash-deposit-slip";
                }
                if ("CHEQUE".equalsIgnoreCase(depositSlipType)) {
                    yield "cheque-deposit-slip";
                }
                yield "deposit-slip";
            }
            case "BANKING:POST_DATED" -> "post-dated-summary";
            case "BANKING:OCR_STAGING" -> "ocr-staging";
            // Wave 8 Migration, Guided Spreadsheet, Static .tdl & Data Verification PDF Slugs (W8-SWG-007)
            case "EXCHANGE:LEGACY_1800" -> "migration-reconciliation";
            case "EXCHANGE:SPREADSHEET" -> "spreadsheet-reconciliation";
            case "EXTENSION:TDL_IMPORTER" -> "tdl-parity-matrix";
            case "DATA:VERIFY", "DATA:REPAIR" -> "data-verification";
            default -> {
                if (activeReportRoute.startsWith("BANKING:")) {
                    yield "brs";
                }
                if (activeReportRoute.startsWith("BOOK:")) {
                    yield "account-book";
                }
                if (activeReportRoute.startsWith("EXCEPTION:")) {
                    yield "exceptions";
                }
                if (activeReportRoute.startsWith("INV_BOOK:") || activeReportRoute.startsWith("INV_STMT:")) {
                    yield "stock-summary";
                }
                yield "trial-balance";
            }
        };
    }

    public DeviceProfile buildProfileForKind(OutputProfileKind kind) {
        OutputProfileKind eff = kind == null ? OutputProfileKind.OS_PAGE_PDF : kind;
        String os = System.getProperty("os.name", "ALL");
        String arch = System.getProperty("os.arch", "ALL");
        return switch (eff) {
            case OS_PAGE_PDF -> new DeviceProfile(
                "OS-PAGE-PDF-A4", "1.0", true,
                "System", "PagePrintAdapter", "1.0", os, arch,
                DeviceProfile.TransportMode.OS_PRINT_DRIVER,
                DeviceProfile.CommandLanguage.OS_PAGE_PDF,
                "UTF-8", 0, 210, 80, 60, 10,
                Set.of("CODE128"), Set.of('\u20B9'), Optional.of("INR "),
                false, false,
                DeviceProfile.CompletionEvidenceCapability.SPOOLER_DATA_TRANSFERRED_ONLY
            );
            case EPSON_ESC_POS -> new DeviceProfile(
                "EPSON-TM-T82-80MM", "1.0", true,
                "Epson", "TM-T82III", "1.0", os, arch,
                DeviceProfile.TransportMode.USB_RAW_PORT,
                DeviceProfile.CommandLanguage.EPSON_ESC_POS,
                "ISO-8859-1", 0, 80, 42, 0, 10,
                Set.of("CODE128"), Set.of(), Optional.of("INR "),
                true, false,
                DeviceProfile.CompletionEvidenceCapability.SPOOLER_DATA_TRANSFERRED_ONLY
            );
            case DOT_MATRIX_ESC_P -> new DeviceProfile(
                "EPSON-LX-310-ESCP", "1.0", true,
                "Epson", "LX-310", "1.0", os, arch,
                DeviceProfile.TransportMode.OS_PRINT_DRIVER,
                DeviceProfile.CommandLanguage.DOT_MATRIX_ESC_P,
                "ISO-8859-1", 0, 210, 80, 60, 10,
                Set.of("CODE128"), Set.of(), Optional.of("INR "),
                false, false,
                DeviceProfile.CompletionEvidenceCapability.SPOOLER_DATA_TRANSFERRED_ONLY
            );
            case BARCODE_LABEL_TSPL -> new DeviceProfile(
                "TSC-TE244-TSPL", "1.0", true,
                "TSC", "TE244", "1.0", os, arch,
                DeviceProfile.TransportMode.USB_RAW_PORT,
                DeviceProfile.CommandLanguage.BARCODE_LABEL_TSPL,
                "US-ASCII", 0, 50, 32, 0, 12,
                Set.of("CODE128", "EAN13"), Set.of(), Optional.of("INR "),
                false, false,
                DeviceProfile.CompletionEvidenceCapability.SPOOLER_DATA_TRANSFERRED_ONLY
            );
        };
    }

    /**
     * Dispatches canonical server-rendered PDF bytes via {@link PagePrintAdapter} and records
     * full {@link PrintAttemptLedger} custody and reprint metadata.
     */
    public PrintAttemptRecord dispatchServerPdf(
        DeviceAuthorityContext authority,
        UUID documentId,
        long documentVersion,
        byte[] serverPdfBytes,
        boolean voucherDocument,
        UUID voucherId,
        String reportSlug,
        Map<String, Object> filterBody,
        PrintableDocumentModel modelSnapshot
    ) {
        DeviceProfile profile = buildProfileForKind(OutputProfileKind.OS_PAGE_PDF);
        String dest = sanitizeDestinationName(selectedPrinterDestination);
        PrintAttemptRecord record = pagePrintAdapter.printServerPdf(
            authority,
            documentId,
            Math.max(1L, documentVersion),
            false,
            serverPdfBytes,
            profile,
            dest
        );
        attemptMetadataById.put(record.attemptId(), new PrintAttemptMetadata(
            documentId,
            Math.max(1L, documentVersion),
            voucherDocument,
            voucherId,
            reportSlug,
            filterBody,
            modelSnapshot,
            OutputProfileKind.OS_PAGE_PDF,
            dest
        ));
        return record;
    }

    /**
     * Compiles a real {@link PrintableDocumentModel} via {@link RawDevicePrintCompiler} and
     * dispatches the byte-preserving ESC/POS, ESC/P, or TSPL stream through {@link PrintAttemptLedger}.
     */
    public PrintAttemptRecord dispatchRawDocument(
        DeviceAuthorityContext authority,
        PrintableDocumentModel document,
        OutputProfileKind rawProfileKind,
        boolean voucherDocument,
        UUID voucherId,
        String reportSlug,
        Map<String, Object> filterBody
    ) {
        DeviceProfile profile = buildProfileForKind(rawProfileKind);
        byte[] compiledBytes = rawCompiler.compile(document, profile, authority);
        this.lastDispatchedRawBytes = compiledBytes.clone();

        String dest = sanitizeDestinationName(
            selectedPrinterDestination != null && !selectedPrinterDestination.isBlank()
                ? selectedPrinterDestination
                : profile.profileId()
        );
        PrintAttemptRecord prepared = attemptLedger.prepareAttempt(
            authority,
            document.documentId(),
            document.documentVersion(),
            document.containsSelectedPrivateFields(),
            compiledBytes,
            profile,
            dest
        );
        attemptLedger.beginSubmitting(prepared.attemptId(), authority);
        PrintAttemptRecord finalRec = executeRawTransport(prepared.attemptId(), profile, dest, compiledBytes);
        attemptMetadataById.put(finalRec.attemptId(), new PrintAttemptMetadata(
            document.documentId(),
            document.documentVersion(),
            voucherDocument,
            voucherId,
            reportSlug,
            filterBody,
            document,
            rawProfileKind,
            dest
        ));
        return finalRec;
    }

    /**
     * Executes an audited DUPLICATE / REPRINT dispatch using real duplicate-watermarked PDF bytes
     * or real {@link PrintableDocumentModel#asDuplicateReprint()} raw bytes — never dummy bytes.
     */
    public PrintAttemptRecord dispatchAuditedReprintWithRealBytes(
        PrintAttemptRecord originalAttempt,
        DeviceAuthorityContext authority,
        String reason,
        byte[] realDuplicatePayloadBytes,
        OutputProfileKind profileKind
    ) {
        PrintAttemptRecord preparedReprint = attemptLedger.createAuditedReprint(
            originalAttempt.attemptId(),
            authority,
            reason,
            realDuplicatePayloadBytes
        );
        String dest = sanitizeDestinationName(originalAttempt.destination());
        DeviceProfile profile = buildProfileForKind(profileKind);

        if (profileKind == OutputProfileKind.OS_PAGE_PDF) {
            PagePrintAdapter.OsServiceCapability cap = osPageBackend.inspectServiceCapability(
                dest, DocFlavor.BYTE_ARRAY.PDF
            );
            if (!cap.serviceFound()) {
                return attemptLedger.markFailedBeforeSubmission(
                    preparedReprint.attemptId(),
                    "OS print service '" + dest + "' was not found for audited reprint; zero bytes transferred."
                );
            }
            if (!cap.flavorSupported()) {
                return attemptLedger.markFailedBeforeSubmission(
                    preparedReprint.attemptId(),
                    "OS print service '" + dest + "' rejected PDF DocFlavor for audited reprint."
                );
            }
            attemptLedger.beginSubmitting(preparedReprint.attemptId(), authority);
            try {
                PagePrintAdapter.OsSubmissionOutcome out = osPageBackend.submitPdfJob(
                    dest,
                    "MoneyCraft-REPRINT-" + originalAttempt.documentId() + "-v" + originalAttempt.documentVersion(),
                    realDuplicatePayloadBytes
                );
                if (out.dataTransferredToSpooler()) {
                    return attemptLedger.markSubmitted(
                        preparedReprint.attemptId(),
                        CompletionEvidenceSource.SPOOLER_DATA_TRANSFERRED,
                        out.diagnostic()
                    );
                }
                return attemptLedger.markOutcomeUnknown(preparedReprint.attemptId(), out.diagnostic());
            } catch (RuntimeException ex) {
                return attemptLedger.markOutcomeUnknown(
                    preparedReprint.attemptId(),
                    "Audited reprint submission interrupted: " + ex.getMessage()
                );
            }
        }

        this.lastDispatchedRawBytes = realDuplicatePayloadBytes.clone();
        attemptLedger.beginSubmitting(preparedReprint.attemptId(), authority);
        return executeRawTransport(preparedReprint.attemptId(), profile, dest, realDuplicatePayloadBytes);
    }

    private PrintAttemptRecord executeRawTransport(
        UUID attemptId,
        DeviceProfile profile,
        String dest,
        byte[] rawBytes
    ) {
        try {
            RawSubmissionOutcome out = rawDeviceTransport.submitRawBytes(profile, dest, rawBytes);
            if (out.printerHardwareConfirmed()
                && profile.completionEvidenceCapability()
                    == DeviceProfile.CompletionEvidenceCapability.PRINTER_HARDWARE_CONFIRMED) {
                return attemptLedger.markConfirmedComplete(
                    attemptId,
                    CompletionEvidenceSource.PRINTER_HARDWARE_CONFIRMED,
                    out.diagnostic()
                );
            }
            if (out.dataTransferredToSpooler()) {
                return attemptLedger.markSubmitted(
                    attemptId,
                    CompletionEvidenceSource.SPOOLER_DATA_TRANSFERRED,
                    out.diagnostic()
                );
            }
            return attemptLedger.markFailedBeforeSubmission(attemptId, out.diagnostic());
        } catch (PagePrintAdapter.BeforeTransferFailureException ex) {
            return attemptLedger.markFailedBeforeSubmission(attemptId, ex.getMessage());
        } catch (RuntimeException ex) {
            return attemptLedger.markOutcomeUnknown(
                attemptId,
                "Raw device transfer interrupted: " + ex.getMessage()
            );
        }
    }

    /**
     * Persists exported PDF or Excel bytes cleanly to disk (never discarding {@code byte[]}).
     * Uses injected {@code exportTargetResolver} when set, {@link JFileChooser} when interactive,
     * or a deterministic file under the MoneyCraft export directory in headless/test mode.
     */
    public Path saveExportedFile(
        Component parent,
        String suggestedFileName,
        byte[] bytes,
        boolean isExcel
    ) throws IOException {
        Objects.requireNonNull(bytes, "bytes must not be null");
        String safeName = suggestedFileName == null || suggestedFileName.isBlank()
            ? (isExcel ? "moneycraft-export.xlsx" : "moneycraft-export.pdf")
            : suggestedFileName.replaceAll("[^A-Za-z0-9._-]", "_");

        Path target = null;
        if (exportTargetResolver != null) {
            target = exportTargetResolver.apply(safeName);
        } else if (!GraphicsEnvironment.isHeadless() && parent != null && parent.isShowing()) {
            JFileChooser chooser = new JFileChooser();
            chooser.setSelectedFile(Path.of(safeName).toFile());
            int result = chooser.showSaveDialog(parent);
            if (result == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
                target = chooser.getSelectedFile().toPath();
            } else {
                return null;
            }
        }
        if (target == null) {
            Path exportDir = Path.of(System.getProperty("java.io.tmpdir"), "moneycraft-desktop-exports");
            Files.createDirectories(exportDir);
            target = exportDir.resolve(safeName);
        } else if (target.getParent() != null) {
            Files.createDirectories(target.getParent());
        }
        Files.write(target, bytes);
        if (isExcel) {
            this.lastExportedExcelPath = target;
            this.lastExportedStatutoryPath = target;
        } else if (safeName.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")) {
            this.lastExportedPdfPath = target;
        } else {
            this.lastExportedStatutoryPath = target;
        }
        return target;
    }

    /**
     * Builds a sanitized, control-byte-free {@link PrintableDocumentModel} suitable for
     * {@link RawDevicePrintCompiler} (ESC/POS, ESC/P, or TSPL).
     */
    public static PrintableDocumentModel buildPrintableModel(
        UUID companyId,
        String companyName,
        UUID documentId,
        long documentVersion,
        String documentNumber,
        LocalDate documentDate,
        String partyOrSubtitle,
        String narration,
        List<PrintableLineItem> lineItems,
        BigDecimal totalAmount,
        OutputProfileKind profileKind
    ) {
        PrintableDocumentModel.DocumentKind docKind = switch (profileKind == null ? OutputProfileKind.EPSON_ESC_POS : profileKind) {
            case DOT_MATRIX_ESC_P -> PrintableDocumentModel.DocumentKind.CONTINUOUS_FORM_VOUCHER;
            case BARCODE_LABEL_TSPL -> PrintableDocumentModel.DocumentKind.BARCODE_LABEL;
            default -> PrintableDocumentModel.DocumentKind.THERMAL_RECEIPT;
        };
        int maxCols = profileKind == OutputProfileKind.BARCODE_LABEL_TSPL
            ? 30
            : (profileKind == OutputProfileKind.EPSON_ESC_POS ? 40 : 76);

        String safeCompany = truncateClean(companyName == null || companyName.isBlank() ? "MoneyCraft ERP" : companyName, maxCols);
        String safeNumber = truncateClean(documentNumber == null || documentNumber.isBlank() ? "DOC-001" : documentNumber, 18);
        String safeParty = partyOrSubtitle == null || partyOrSubtitle.isBlank()
            ? null
            : truncateClean(partyOrSubtitle, Math.max(12, maxCols - 10));
        String safeNarration = narration == null || narration.isBlank()
            ? null
            : truncateClean(narration, maxCols);

        List<PrintableLineItem> sanitizedItems = new ArrayList<>();
        if (lineItems != null) {
            for (PrintableLineItem item : lineItems) {
                sanitizedItems.add(new PrintableLineItem(
                    truncateClean(item.description(), maxCols),
                    item.quantity(),
                    truncateClean(item.uomSymbol(), 8),
                    item.rate(),
                    item.amount()
                ));
            }
        }
        if (sanitizedItems.isEmpty()) {
            sanitizedItems.add(new PrintableLineItem(
                truncateClean(safeNumber, maxCols),
                BigDecimal.ONE,
                "NOS",
                totalAmount == null ? BigDecimal.ZERO : totalAmount,
                totalAmount == null ? BigDecimal.ZERO : totalAmount
            ));
        }

        String barcodeVal = docKind == PrintableDocumentModel.DocumentKind.BARCODE_LABEL
            ? safeNumber.replaceAll("[^A-Za-z0-9\\-]", "")
            : null;
        if (docKind == PrintableDocumentModel.DocumentKind.BARCODE_LABEL && (barcodeVal == null || barcodeVal.isBlank())) {
            barcodeVal = "MC000001";
        }

        return new PrintableDocumentModel(
            documentId == null ? UUID.randomUUID() : documentId,
            companyId,
            safeCompany,
            docKind,
            safeNumber,
            Math.max(1L, documentVersion),
            documentDate == null ? LocalDate.now() : documentDate,
            "\u20B9",
            safeParty,
            safeNarration,
            sanitizedItems,
            totalAmount == null ? BigDecimal.ZERO : totalAmount,
            barcodeVal,
            barcodeVal != null ? "CODE128" : null,
            PrintableDocumentModel.CopyBanner.ORIGINAL,
            false,
            profileKind == OutputProfileKind.EPSON_ESC_POS,
            false
        );
    }

    public static DeviceAuthorityContext interactiveAuthority(UUID companyId, String principalId) {
        UUID actorId = principalId != null && !principalId.isBlank()
            ? UUID.nameUUIDFromBytes(principalId.getBytes(StandardCharsets.UTF_8))
            : UUID.nameUUIDFromBytes("operator".getBytes(StandardCharsets.UTF_8));
        return new DeviceAuthorityContext(
            DeviceAuthorityContext.ActorKind.INTERACTIVE_PERSON,
            actorId,
            companyId,
            true,
            Set.of("company.read", "export", "privateField.read")
        );
    }

    public static String sanitizeDestinationName(String raw) {
        if (raw == null || raw.isBlank()) {
            return "OS-DEFAULT-PRINTER";
        }
        String cleaned = raw.replaceAll("[^A-Za-z0-9._:\\- ]", "_").trim();
        if (cleaned.isEmpty()) {
            return "OS-DEFAULT-PRINTER";
        }
        if (cleaned.length() > 80) {
            cleaned = cleaned.substring(0, 80).trim();
        }
        return cleaned;
    }

    public static String truncateClean(String value, int maxLen) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch > 0x1F && ch != 0x7F && !(ch >= 0x80 && ch <= 0x9F) && ch != '"' && ch != '\\') {
                sb.append(ch);
            }
        }
        String clean = sb.toString().trim();
        if (clean.length() > maxLen) {
            return clean.substring(0, maxLen).trim();
        }
        return clean;
    }

    /**
     * Production {@link DocPrintJob} raw byte-stream transport using {@link DocFlavor.BYTE_ARRAY#AUTOSENSE}.
     */
    private static final class JavaxRawPrintTransport implements RawDeviceTransport {
        @Override
        public RawSubmissionOutcome submitRawBytes(DeviceProfile profile, String destination, byte[] rawBytes) {
            PrintService[] services = PrintServiceLookup.lookupPrintServices(null, null);
            PrintService matched = null;
            if (services != null) {
                for (PrintService svc : services) {
                    if (svc != null && destination.equalsIgnoreCase(svc.getName())) {
                        matched = svc;
                        break;
                    }
                }
            }
            if (matched == null) {
                return new RawSubmissionOutcome(
                    false,
                    false,
                    "Raw print service '" + destination + "' not found on host OS; zero bytes transferred."
                );
            }
            if (!matched.isDocFlavorSupported(DocFlavor.BYTE_ARRAY.AUTOSENSE)) {
                return new RawSubmissionOutcome(
                    false,
                    false,
                    "Print service '" + destination + "' does not accept raw AUTOSENSE byte stream."
                );
            }
            try {
                DocPrintJob job = matched.createPrintJob();
                Doc doc = new SimpleDoc(rawBytes, DocFlavor.BYTE_ARRAY.AUTOSENSE, null);
                job.print(doc, null);
                return new RawSubmissionOutcome(
                    true,
                    false,
                    "Dispatched " + rawBytes.length + " compiled " + profile.commandLanguage() + " bytes to '" + destination + "'."
                );
            } catch (PrintException ex) {
                throw new IllegalStateException("Raw DocPrintJob failed: " + ex.getMessage(), ex);
            }
        }
    }

    public static Map<String, Object> buildStandardReportFilterBody(
        String slug,
        String activeReportRoute,
        LocalDate fromDate,
        LocalDate toDate,
        ReportBasisOfValuesDialog.BasisConfig basis,
        AgeingBucketsDialog.AgeingConfig ageingCfg,
        UUID groupId,
        UUID ledgerId,
        UUID costCategoryId,
        UUID costCentreId,
        String costCentreView,
        UUID stockItemId,
        UUID stockGroupId,
        boolean columnar,
        boolean duplicateWatermark,
        String paperSize,
        String orientation
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (fromDate != null) {
            body.put("fromDate", fromDate.toString());
        }
        if (toDate != null) {
            body.put("toDate", toDate.toString());
            body.put("asOfDate", toDate.toString());
        }
        if (basis != null) {
            body.put("includeOptional", basis.includeOptional());
            body.put("includePostDated", basis.includePostDated());
            if (basis.roundingScale() != null && !basis.roundingScale().isBlank()) {
                body.put("roundingScale", basis.roundingScale());
            }
            if (basis.statementFormat() != null && !basis.statementFormat().isBlank()) {
                body.put("format", basis.statementFormat());
            }
            if (basis.valuationMethodOverride() != null && !basis.valuationMethodOverride().isBlank()) {
                body.put("valuationMethodOverride", basis.valuationMethodOverride());
            }
        }
        if ("schedule-iii".equals(slug) && fromDate != null) {
            body.put("comparativeAsOfDate", fromDate.minusDays(1).toString());
            body.put("entityFormat", "DIVISION_I");
        }
        if (groupId != null) {
            body.put("groupId", groupId.toString());
        }
        if (ledgerId != null) {
            body.put("ledgerId", ledgerId.toString());
        }
        if (costCategoryId != null) {
            body.put("costCategoryId", costCategoryId.toString());
        }
        if (costCentreId != null) {
            body.put("costCentreId", costCentreId.toString());
        }
        if (costCentreView != null && !costCentreView.isBlank() && "cost-centres".equals(slug)) {
            body.put("view", costCentreView);
        }
        if (stockItemId != null) {
            body.put("stockItemId", stockItemId.toString());
        }
        if (stockGroupId != null) {
            body.put("stockGroupId", stockGroupId.toString());
        }
        if (activeReportRoute != null && activeReportRoute.startsWith("BOOK:")) {
            body.put("bookType", activeReportRoute.substring("BOOK:".length()));
            if (columnar) {
                body.put("columnar", true);
            }
        }
        if (activeReportRoute != null && activeReportRoute.startsWith("EXCEPTION:")) {
            body.put("type", activeReportRoute.substring("EXCEPTION:".length()));
        }
        if ("bills-receivable".equals(slug)) {
            body.put("type", "RECEIVABLES");
        } else if ("bills-payable".equals(slug)) {
            body.put("type", "PAYABLES");
        } else if ("ageing".equals(slug)) {
            body.put("type", "STATEMENT:BILLS_PAYABLE".equals(activeReportRoute) ? "PAYABLES" : "RECEIVABLES");
        } else if ("bills-pending".equals(slug)) {
            body.put(
                "type",
                "INV_BOOK:PURCHASE_BILLS_PENDING".equals(activeReportRoute) ? "PURCHASE_ORDER" : "SALES_ORDER"
            );
        }
        if (ageingCfg != null && ("ageing".equals(slug) || "bills-receivable".equals(slug) || "bills-payable".equals(slug))) {
            body.put("ageingBy", ageingCfg.ageingBy());
            body.put("buckets", ageingCfg.buckets());
        }
        if (duplicateWatermark) {
            body.put("duplicateWatermark", true);
        }
        if (paperSize != null && !paperSize.isBlank()) {
            body.put("paperSize", paperSize);
        }
        if (orientation != null && !orientation.isBlank()) {
            body.put("orientation", orientation);
        }
        return body;
    }
}
