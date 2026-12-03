package com.raster.moneycraft.reporting.web;

import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.reporting.dto.ReportingDtos;
import com.raster.moneycraft.reporting.service.FinancialStatementService;
import com.raster.moneycraft.reporting.service.TallyLevel3ReportingService;
import java.time.LocalDate;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for Trial Balance, Trading &amp; P&amp;L, Balance Sheet, MCA Schedule III (+ Excel Export),
 * Cash Flow, Funds Flow, Ratio Analysis, Cost Centres, Bills Receivable/Payable Ageing,
 * and Level 2/3 Tally Reports (Statistics, Exception Reports, Account Books / Columnar Registers,
 * and Single-Item Stock Query).
 */
@RestController
@RequestMapping("/api/v1/companies/{companyId}/reports")
public class FinancialReportingController {

    private static final MediaType XLSX_MEDIA_TYPE = MediaType.parseMediaType(
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    );

    private final FinancialStatementService financialStatementService;
    private final TallyLevel3ReportingService tallyLevel3ReportingService;

    public FinancialReportingController(FinancialStatementService financialStatementService) {
        this(financialStatementService, null);
    }

    @Autowired
    public FinancialReportingController(
        FinancialStatementService financialStatementService,
        TallyLevel3ReportingService tallyLevel3ReportingService
    ) {
        this.financialStatementService = financialStatementService;
        this.tallyLevel3ReportingService = tallyLevel3ReportingService;
    }

    @GetMapping("/trial-balance")
    public ReportingDtos.TrialBalanceReportDto getTrialBalance(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(defaultValue = "false") boolean includeOptional,
        @RequestParam(defaultValue = "false") boolean includePostDated,
        @RequestParam(required = false) String basis,
        @RequestParam(required = false) String roundingScale
    ) {
        boolean effOptional = resolveIncludeOptional(includeOptional, basis);
        boolean effPostDated = resolveIncludePostDated(includePostDated, basis);
        if (roundingScale == null || roundingScale.isBlank()) {
            return financialStatementService.getTrialBalance(
                principal, companyId, fromDate, toDate, effOptional, effPostDated
            );
        }
        return financialStatementService.getTrialBalance(
            principal, companyId, fromDate, toDate, effOptional, effPostDated, roundingScale
        );
    }

    @GetMapping("/profit-and-loss")
    public ReportingDtos.ProfitAndLossReportDto getProfitAndLoss(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(defaultValue = "HORIZONTAL") String format,
        @RequestParam(defaultValue = "false") boolean includeOptional,
        @RequestParam(defaultValue = "false") boolean includePostDated,
        @RequestParam(required = false) String basis,
        @RequestParam(defaultValue = "UNITS") String roundingScale
    ) {
        boolean effOptional = resolveIncludeOptional(includeOptional, basis);
        boolean effPostDated = resolveIncludePostDated(includePostDated, basis);
        return financialStatementService.getProfitAndLoss(
            principal, companyId, fromDate, toDate, effOptional, effPostDated, format, roundingScale
        );
    }

    @GetMapping("/balance-sheet")
    public ReportingDtos.BalanceSheetReportDto getBalanceSheet(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate,
        @RequestParam(defaultValue = "HORIZONTAL") String format,
        @RequestParam(defaultValue = "false") boolean includeOptional,
        @RequestParam(defaultValue = "false") boolean includePostDated,
        @RequestParam(required = false) String basis,
        @RequestParam(defaultValue = "UNITS") String roundingScale
    ) {
        boolean effOptional = resolveIncludeOptional(includeOptional, basis);
        boolean effPostDated = resolveIncludePostDated(includePostDated, basis);
        return financialStatementService.getBalanceSheet(
            principal, companyId, asOfDate, format, effOptional, effPostDated, roundingScale
        );
    }

    @GetMapping("/schedule-iii")
    public ReportingDtos.ScheduleIiiReportDto getScheduleIii(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate comparativeAsOfDate,
        @RequestParam(defaultValue = "DIVISION_I") String entityFormat,
        @RequestParam(defaultValue = "ACTUAL") String roundingScale,
        @RequestParam(defaultValue = "false") boolean includeOptional,
        @RequestParam(defaultValue = "false") boolean includePostDated,
        @RequestParam(required = false) String basis
    ) {
        boolean effOptional = resolveIncludeOptional(includeOptional, basis);
        boolean effPostDated = resolveIncludePostDated(includePostDated, basis);
        return financialStatementService.getScheduleIii(
            principal, companyId, asOfDate, comparativeAsOfDate, entityFormat, roundingScale,
            effOptional, effPostDated
        );
    }

    @GetMapping("/schedule-iii/export-excel")
    public ResponseEntity<byte[]> exportScheduleIiiExcel(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate comparativeAsOfDate,
        @RequestParam(defaultValue = "DIVISION_I") String entityFormat,
        @RequestParam(defaultValue = "ACTUAL") String roundingScale,
        @RequestParam(defaultValue = "false") boolean includeOptional,
        @RequestParam(defaultValue = "false") boolean includePostDated,
        @RequestParam(required = false) String basis
    ) {
        boolean effOptional = resolveIncludeOptional(includeOptional, basis);
        boolean effPostDated = resolveIncludePostDated(includePostDated, basis);
        byte[] xlsxBytes = financialStatementService.exportScheduleIiiExcel(
            principal, companyId, fromDate, toDate, asOfDate, comparativeAsOfDate,
            entityFormat, roundingScale, effOptional, effPostDated
        );
        LocalDate labelDate = asOfDate != null ? asOfDate : (toDate != null ? toDate : LocalDate.now());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(XLSX_MEDIA_TYPE);
        headers.setContentDisposition(
            ContentDisposition.attachment()
                .filename("schedule-iii-" + labelDate + ".xlsx")
                .build()
        );
        return ResponseEntity.ok().headers(headers).body(xlsxBytes);
    }

    @GetMapping("/cash-flow")
    public ReportingDtos.CashFlowReportDto getCashFlow(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(defaultValue = "false") boolean includeOptional,
        @RequestParam(defaultValue = "false") boolean includePostDated,
        @RequestParam(required = false) String basis,
        @RequestParam(defaultValue = "UNITS") String roundingScale
    ) {
        boolean effOptional = resolveIncludeOptional(includeOptional, basis);
        boolean effPostDated = resolveIncludePostDated(includePostDated, basis);
        return financialStatementService.getCashFlow(
            principal, companyId, fromDate, toDate, effOptional, effPostDated, roundingScale
        );
    }

    @GetMapping("/funds-flow")
    public ReportingDtos.FundsFlowReportDto getFundsFlow(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(defaultValue = "false") boolean includeOptional,
        @RequestParam(defaultValue = "false") boolean includePostDated,
        @RequestParam(required = false) String basis,
        @RequestParam(defaultValue = "UNITS") String roundingScale
    ) {
        boolean effOptional = resolveIncludeOptional(includeOptional, basis);
        boolean effPostDated = resolveIncludePostDated(includePostDated, basis);
        return financialStatementService.getFundsFlow(
            principal, companyId, fromDate, toDate, effOptional, effPostDated, roundingScale
        );
    }

    @GetMapping("/ratios")
    public ReportingDtos.RatioAnalysisReportDto getRatios(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(defaultValue = "false") boolean includeOptional,
        @RequestParam(defaultValue = "false") boolean includePostDated,
        @RequestParam(required = false) String basis,
        @RequestParam(defaultValue = "UNITS") String roundingScale
    ) {
        boolean effOptional = resolveIncludeOptional(includeOptional, basis);
        boolean effPostDated = resolveIncludePostDated(includePostDated, basis);
        return financialStatementService.getRatios(
            principal, companyId, fromDate, toDate, effOptional, effPostDated, roundingScale
        );
    }

    @GetMapping("/ageing")
    public ReportingDtos.AgeingReportDto getAgeing(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(defaultValue = "RECEIVABLES") String type,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate,
        @RequestParam(defaultValue = "DUE_DATE") String ageingBy,
        @RequestParam(required = false) String buckets,
        @RequestParam(required = false) UUID ledgerId,
        @RequestParam(required = false) UUID groupId,
        @RequestParam(defaultValue = "false") boolean includeOptional,
        @RequestParam(defaultValue = "false") boolean includePostDated,
        @RequestParam(required = false) String basis,
        @RequestParam(defaultValue = "UNITS") String roundingScale
    ) {
        boolean effOptional = resolveIncludeOptional(includeOptional, basis);
        boolean effPostDated = resolveIncludePostDated(includePostDated, basis);
        return financialStatementService.getAgeing(
            principal, companyId, type, asOfDate, ageingBy, buckets, ledgerId, groupId,
            effOptional, effPostDated, roundingScale
        );
    }

    @GetMapping("/cost-centres")
    public ReportingDtos.CostCentreReportDto getCostCentres(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(defaultValue = "CATEGORY_SUMMARY") String view,
        @RequestParam(required = false) UUID categoryId,
        @RequestParam(required = false) UUID costCategoryId,
        @RequestParam(required = false) UUID costCentreId,
        @RequestParam(required = false) UUID ledgerId,
        @RequestParam(required = false) UUID groupId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(defaultValue = "false") boolean includeOptional,
        @RequestParam(defaultValue = "false") boolean includePostDated,
        @RequestParam(required = false) String basis,
        @RequestParam(defaultValue = "UNITS") String roundingScale
    ) {
        UUID resolvedCategoryId = categoryId != null ? categoryId : costCategoryId;
        boolean effOptional = resolveIncludeOptional(includeOptional, basis);
        boolean effPostDated = resolveIncludePostDated(includePostDated, basis);
        return tallyLevel3ReportingService.getCostCentres(
            principal,
            companyId,
            view,
            resolvedCategoryId,
            costCentreId,
            ledgerId,
            groupId,
            fromDate,
            toDate,
            effOptional,
            effPostDated,
            roundingScale
        );
    }

    @GetMapping("/statistics")
    public ReportingDtos.StatisticsReportDto getStatistics(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate
    ) {
        return tallyLevel3ReportingService.getStatistics(principal, companyId, fromDate, toDate);
    }

    @GetMapping("/exceptions")
    public ReportingDtos.ExceptionReportDto getExceptions(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(defaultValue = "NEGATIVE_STOCK") String type,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate
    ) {
        return tallyLevel3ReportingService.getExceptions(principal, companyId, type, fromDate, toDate, asOfDate);
    }

    @GetMapping("/account-books")
    public ReportingDtos.AccountBookReportDto getAccountBooks(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(defaultValue = "CASH_BANK_SUMMARY") String bookType,
        @RequestParam(required = false) UUID groupId,
        @RequestParam(required = false) UUID ledgerId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(defaultValue = "false") boolean columnar,
        @RequestParam(defaultValue = "false") boolean includeOptional,
        @RequestParam(defaultValue = "false") boolean includePostDated,
        @RequestParam(required = false) String basis,
        @RequestParam(defaultValue = "UNITS") String roundingScale
    ) {
        boolean effOptional = resolveIncludeOptional(includeOptional, basis);
        boolean effPostDated = resolveIncludePostDated(includePostDated, basis);
        return tallyLevel3ReportingService.getAccountBooks(
            principal,
            companyId,
            bookType,
            groupId,
            ledgerId,
            fromDate,
            toDate,
            columnar,
            effOptional,
            effPostDated,
            roundingScale
        );
    }

    @GetMapping("/stock-query")
    public ReportingDtos.StockQueryReportDto getStockQuery(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(required = false) UUID stockItemId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate
    ) {
        return tallyLevel3ReportingService.getStockQuery(principal, companyId, stockItemId, fromDate, toDate);
    }

    private static boolean resolveIncludeOptional(boolean includeOptional, String basis) {
        return includeOptional || "INCLUDE_OPTIONAL".equalsIgnoreCase(basis);
    }

    private static boolean resolveIncludePostDated(boolean includePostDated, String basis) {
        return includePostDated
            || "INCLUDE_POST_DATED".equalsIgnoreCase(basis)
            || "POST_DATED".equalsIgnoreCase(basis);
    }
}
