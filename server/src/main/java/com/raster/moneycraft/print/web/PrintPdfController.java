package com.raster.moneycraft.print.web;

import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.print.dto.PrintDtos;
import com.raster.moneycraft.print.service.CompanyPrintConfigService;
import com.raster.moneycraft.print.service.DeterministicPdfPrintService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for persistent Company Print Configuration (V015) and deterministic
 * Brand Identity v0.2.0 PDF generation (Tax Invoices / Purchase Orders / Vouchers and
 * all Wave 5 Financial / Analytical / Supply-Chain Statements).
 */
@RestController
@RequestMapping("/api/v1/companies/{companyId}")
public class PrintPdfController {

    private final DeterministicPdfPrintService printService;
    private final CompanyPrintConfigService companyPrintConfigService;

    public PrintPdfController(DeterministicPdfPrintService printService) {
        this(printService, null);
    }

    @Autowired
    public PrintPdfController(
        DeterministicPdfPrintService printService,
        CompanyPrintConfigService companyPrintConfigService
    ) {
        this.printService = printService;
        this.companyPrintConfigService = companyPrintConfigService;
    }

    @GetMapping("/print-config")
    public ResponseEntity<PrintDtos.PrintConfigDto> getPrintConfig(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId
    ) {
        PrintDtos.PrintConfigDto config = companyPrintConfigService.getPrintConfig(principal, companyId);
        return ResponseEntity.ok()
            .eTag(CompanyPrintConfigService.formatEtag(config.versionNo()))
            .body(config);
    }

    @PutMapping("/print-config")
    public ResponseEntity<PrintDtos.PrintConfigDto> updatePrintConfig(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestHeader(value = "If-Match", required = false) String ifMatchHeader,
        @RequestBody PrintDtos.UpdatePrintConfigRequest body
    ) {
        PrintDtos.PrintConfigDto updated = companyPrintConfigService.updatePrintConfig(
            principal, companyId, ifMatchHeader, body
        );
        return ResponseEntity.ok()
            .eTag(CompanyPrintConfigService.formatEtag(updated.versionNo()))
            .body(updated);
    }

    @PostMapping(value = "/vouchers/{voucherId}/print-pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> printVoucherPdf(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID voucherId,
        @RequestBody(required = false) PrintDtos.VoucherPrintRequest body
    ) {
        byte[] pdfBytes = printService.printVoucherPdf(principal, companyId, voucherId, body);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(
            ContentDisposition.attachment()
                .filename("voucher-" + voucherId + ".pdf")
                .build()
        );
        return ResponseEntity.ok().headers(headers).body(pdfBytes);
    }

    @PostMapping(value = "/reports/{reportType}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> printReportPdf(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable String reportType,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate comparativeAsOfDate,
        @RequestParam(required = false) String format,
        @RequestParam(required = false) String type,
        @RequestParam(required = false) String entityFormat,
        @RequestParam(required = false) String roundingScale,
        @RequestParam(required = false) Boolean includeOptional,
        @RequestParam(required = false) Boolean includePostDated,
        @RequestParam(required = false) UUID stockGroupId,
        @RequestParam(required = false) String valuationMethodOverride,
        @RequestParam(required = false) UUID groupId,
        @RequestParam(required = false) UUID ledgerId,
        @RequestParam(required = false) UUID costCategoryId,
        @RequestParam(required = false) UUID costCentreId,
        @RequestParam(required = false) UUID stockItemId,
        @RequestParam(required = false) String bookType,
        @RequestParam(required = false) Boolean columnar,
        @RequestParam(required = false) String ageingBy,
        @RequestParam(required = false) String buckets,
        @RequestParam(required = false) String view,
        @RequestParam(required = false) Boolean duplicateWatermark,
        @RequestParam(required = false) String paperSize,
        @RequestParam(required = false) String orientation,
        @RequestParam(required = false) UUID gstRegistrationId,
        @RequestParam(required = false) String returnPeriod,
        @RequestParam(required = false) UUID fiscalYearId,
        @RequestParam(required = false) String quarter,
        @RequestParam(required = false) String entityType,
        @RequestParam(required = false) UUID entityId,
        @RequestParam(required = false) String sections,
        @RequestParam(required = false) String tolerance,
        @RequestParam(required = false) String operation,
        @RequestParam(required = false) UUID bankLedgerId,
        @RequestParam(required = false) Boolean includeReconciled,
        @RequestParam(required = false) String slipType,
        @RequestParam(required = false) List<UUID> journalIds,
        @RequestParam(required = false) List<UUID> leafIds,
        @RequestParam(required = false) Boolean omitDate,
        @RequestParam(required = false) UUID jobId,
        @RequestParam(required = false) UUID batchId,
        @RequestParam(required = false) UUID projectId,
        @RequestBody(required = false) PrintDtos.ReportPrintRequest body
    ) {
        PrintDtos.ReportPrintRequest merged = new PrintDtos.ReportPrintRequest(
            firstNonNull(fromDate, body != null ? body.fromDate() : null),
            firstNonNull(toDate, body != null ? body.toDate() : null),
            firstNonNull(asOfDate, body != null ? body.asOfDate() : null),
            firstNonNull(comparativeAsOfDate, body != null ? body.comparativeAsOfDate() : null),
            firstNonNull(format, body != null ? body.format() : null),
            firstNonNull(type, body != null ? body.type() : null),
            firstNonNull(entityFormat, body != null ? body.entityFormat() : null),
            firstNonNull(roundingScale, body != null ? body.roundingScale() : null),
            firstNonNull(includeOptional, body != null ? body.includeOptional() : Boolean.FALSE),
            firstNonNull(stockGroupId, body != null ? body.stockGroupId() : null),
            firstNonNull(valuationMethodOverride, body != null ? body.valuationMethodOverride() : null),
            firstNonNull(includePostDated, body != null ? body.includePostDated() : Boolean.FALSE),
            firstNonNull(groupId, body != null ? body.groupId() : null),
            firstNonNull(ledgerId, body != null ? body.ledgerId() : null),
            firstNonNull(costCategoryId, body != null ? body.costCategoryId() : null),
            firstNonNull(costCentreId, body != null ? body.costCentreId() : null),
            firstNonNull(stockItemId, body != null ? body.stockItemId() : null),
            firstNonNull(bookType, body != null ? body.bookType() : null),
            firstNonNull(columnar, body != null ? body.columnar() : Boolean.FALSE),
            firstNonNull(ageingBy, body != null ? body.ageingBy() : null),
            firstNonNull(buckets, body != null ? body.buckets() : null),
            firstNonNull(view, body != null ? body.view() : null),
            firstNonNull(duplicateWatermark, body != null ? body.duplicateWatermark() : Boolean.FALSE),
            firstNonNull(paperSize, body != null ? body.paperSize() : null),
            firstNonNull(orientation, body != null ? body.orientation() : null),
            firstNonNull(gstRegistrationId, body != null ? body.gstRegistrationId() : null),
            firstNonNull(returnPeriod, body != null ? body.returnPeriod() : null),
            firstNonNull(fiscalYearId, body != null ? body.fiscalYearId() : null),
            firstNonNull(quarter, body != null ? body.quarter() : null),
            firstNonNull(entityType, body != null ? body.entityType() : null),
            firstNonNull(entityId, body != null ? body.entityId() : null),
            firstNonNull(sections, body != null ? body.sections() : null),
            firstNonNull(tolerance, body != null ? body.tolerance() : null),
            firstNonNull(operation, body != null ? body.operation() : null),
            firstNonNull(bankLedgerId, body != null ? body.bankLedgerId() : null),
            firstNonNull(includeReconciled, body != null ? body.includeReconciled() : null),
            firstNonNull(slipType, body != null ? body.slipType() : null),
            firstNonNull(journalIds, body != null ? body.journalIds() : null),
            firstNonNull(leafIds, body != null ? body.leafIds() : null),
            firstNonNull(omitDate, body != null ? body.omitDate() : null),
            firstNonNull(jobId, body != null ? body.jobId() : null),
            firstNonNull(batchId, body != null ? body.batchId() : null),
            firstNonNull(projectId, body != null ? body.projectId() : null)
        );
        byte[] pdfBytes = printService.printReportPdf(principal, companyId, reportType, merged);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(
            ContentDisposition.attachment()
                .filename(reportType + "-" + companyId + ".pdf")
                .build()
        );
        return ResponseEntity.ok().headers(headers).body(pdfBytes);
    }

    private static <T> T firstNonNull(T a, T b) {
        return a != null ? a : b;
    }
}
