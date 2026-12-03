package com.raster.moneycraft.banking.web;

import com.raster.moneycraft.banking.dto.BankingDtos;
import com.raster.moneycraft.banking.service.BankingAndBrsService;
import com.raster.moneycraft.banking.service.Wave7BankingOperationsService;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.print.service.DeterministicPdfPrintService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for Banking Cheque Books, 7-Bucket Cheque Register, CTS-2010 Cheque Printing,
 * Auto-BRS (CSV/MT940/CAMT.053/Excel), Potential Matches, Consolidated Bank Vouchers,
 * Cash & Cheque Deposit Slips, Post-Dated Summary / Regularize PDC, Payroll Masters,
 * Docs-by-Ira OCR Document Review Queue, and Air-Gap-Safe Connected Banking Staging.
 */
@RestController
@RequestMapping("/api/v1/companies/{companyId}/banking")
public class BankingController {

    private final BankingAndBrsService bankingService;
    private final Wave7BankingOperationsService wave7OperationsService;
    private final DeterministicPdfPrintService pdfPrintService;

    public BankingController(BankingAndBrsService bankingService) {
        this(bankingService, null, null);
    }

    @Autowired
    public BankingController(
        BankingAndBrsService bankingService,
        Wave7BankingOperationsService wave7OperationsService,
        DeterministicPdfPrintService pdfPrintService
    ) {
        this.bankingService = bankingService;
        this.wave7OperationsService = wave7OperationsService;
        this.pdfPrintService = pdfPrintService;
    }

    // -------------------------------------------------------------------------
    // Cheque Books, 7-Bucket Cheque Register & CTS-2010 Cheque Printing
    // -------------------------------------------------------------------------

    @GetMapping("/cheque-books")
    public List<BankingDtos.ChequeBookDto> listChequeBooks(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId
    ) {
        return bankingService.listChequeBooks(principal, companyId);
    }

    @PostMapping("/cheque-books")
    @ResponseStatus(HttpStatus.CREATED)
    public BankingDtos.ChequeBookDto createChequeBook(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestBody BankingDtos.CreateChequeBookRequest request
    ) {
        return bankingService.createChequeBook(principal, companyId, request);
    }

    @GetMapping("/cheque-books/{bookId}/leaves")
    public List<BankingDtos.ChequeLeafDto> listChequeLeaves(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID bookId
    ) {
        return bankingService.listChequeLeaves(principal, companyId, bookId);
    }

    @GetMapping("/cheques/register")
    public BankingDtos.ChequeRegisterResponseDto getChequeRegister(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(required = false) UUID bankLedgerId,
        @RequestParam(required = false) UUID chequeBookId,
        @RequestParam(required = false) String statusBucket,
        @RequestParam(required = false) String status,
        @RequestParam(required = false) String search,
        @RequestParam(required = false) String fromNumber,
        @RequestParam(required = false) String toNumber,
        @RequestParam(required = false) String minAmount,
        @RequestParam(required = false) String maxAmount,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate
    ) {
        String effectiveBucket = (statusBucket != null && !statusBucket.isBlank()) ? statusBucket : status;
        return wave7OperationsService.getChequeRegister(
            principal,
            companyId,
            bankLedgerId,
            chequeBookId,
            effectiveBucket,
            search,
            fromNumber,
            toNumber,
            minAmount,
            maxAmount,
            fromDate,
            toDate
        );
    }

    @PutMapping("/cheques/leaves/{leafId}/status")
    public BankingDtos.ChequeLeafDto updateChequeLeafStatus(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID leafId,
        @RequestBody BankingDtos.UpdateChequeLeafStatusRequest request
    ) {
        return wave7OperationsService.updateChequeLeafStatus(principal, companyId, leafId, request);
    }

    @GetMapping("/cheques/print-config/presets")
    public List<BankingDtos.ChequePrintConfigDto> listChequePrintPresets(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId
    ) {
        return wave7OperationsService.listChequePrintPresets(principal, companyId);
    }

    @GetMapping("/cheques/print-config/{bankLedgerId}")
    public BankingDtos.ChequePrintConfigDto getChequePrintConfig(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID bankLedgerId
    ) {
        return wave7OperationsService.getChequePrintConfig(principal, companyId, bankLedgerId);
    }

    @PutMapping("/cheques/print-config/{bankLedgerId}")
    public BankingDtos.ChequePrintConfigDto upsertChequePrintConfig(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID bankLedgerId,
        @RequestBody BankingDtos.UpsertChequePrintConfigRequest request
    ) {
        return wave7OperationsService.upsertChequePrintConfig(principal, companyId, bankLedgerId, request);
    }

    @GetMapping("/cheques/pending-print")
    public List<BankingDtos.ChequePendingPrintDto> listPendingPrintCheques(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(required = false) UUID bankLedgerId,
        @RequestParam(required = false) String printStatus,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate
    ) {
        return wave7OperationsService.listPendingPrintCheques(
            principal, companyId, bankLedgerId, printStatus, fromDate, toDate
        );
    }

    @PostMapping(value = "/cheques/print-pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> printChequePdf(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestBody(required = false) BankingDtos.ChequePrintPdfRequest request
    ) {
        byte[] pdfBytes = pdfPrintService.printChequePdf(principal, companyId, request);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(
            ContentDisposition.attachment()
                .filename("cheque-print-" + companyId + ".pdf")
                .build()
        );
        return ResponseEntity.ok().headers(headers).body(pdfBytes);
    }

    // -------------------------------------------------------------------------
    // Auto-BRS Statement Import, Summary, Potential Matches & Create Voucher
    // -------------------------------------------------------------------------

    @PostMapping("/statements/import")
    public ResponseEntity<BankingDtos.BankStatementImportResponse> importBankStatement(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestBody BankingDtos.ImportBankStatementRequest request
    ) {
        BankingDtos.BankStatementImportResponse response = bankingService.importBankStatement(
            principal, companyId, request
        );
        HttpStatus status = response.duplicateDetected() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(response);
    }

    @GetMapping("/brs/summary")
    public List<BankingDtos.BankLedgerBrsOverviewDto> listAllBanksBrsSummary(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate
    ) {
        return bankingService.listAllBanksBrsSummary(principal, companyId, asOfDate);
    }

    @GetMapping("/brs")
    public BankingDtos.BrsSummaryDto getBrsSummary(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam UUID bankLedgerId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(required = false) Boolean includeReconciled,
        @RequestParam(required = false) Boolean includeUnreconciled,
        @RequestParam(required = false) Boolean showRemarks,
        @RequestParam(required = false) Boolean showFavouringName,
        @RequestParam(required = false) Boolean showFavouredBy
    ) {
        Boolean effectiveFavouring = showFavouringName != null ? showFavouringName : showFavouredBy;
        return bankingService.getBrsSummary(
            principal,
            companyId,
            bankLedgerId,
            asOfDate,
            fromDate,
            toDate,
            includeReconciled,
            includeUnreconciled,
            showRemarks,
            effectiveFavouring
        );
    }

    @PostMapping("/brs/auto-match")
    public BankingDtos.AutoMatchBrsResponse autoMatchBrs(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestBody BankingDtos.AutoMatchBrsRequest request
    ) {
        return bankingService.autoMatchBrs(principal, companyId, request);
    }

    @PutMapping("/brs/reconcile")
    public BankingDtos.BrsSummaryDto manualReconcileBrs(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestBody BankingDtos.ManualReconcileBrsRequest request
    ) {
        return bankingService.manualReconcileBrs(principal, companyId, request);
    }

    @GetMapping("/brs/potential-matches")
    public BankingDtos.BrsPotentialMatchesSummaryDto getPotentialMatchesSummary(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam UUID bankLedgerId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate
    ) {
        return bankingService.getPotentialMatchesSummary(principal, companyId, bankLedgerId, asOfDate);
    }

    @PostMapping("/brs/matches/{matchId}/accept")
    public BankingDtos.BrsSummaryDto acceptBrsMatch(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID matchId
    ) {
        return bankingService.acceptBrsMatch(principal, companyId, matchId);
    }

    @PostMapping("/brs/matches/{matchId}/reject")
    public BankingDtos.BrsSummaryDto rejectBrsMatch(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID matchId,
        @RequestBody(required = false) BankingDtos.RejectBrsMatchRequest request
    ) {
        return bankingService.rejectBrsMatch(principal, companyId, matchId, request);
    }

    @DeleteMapping("/brs/matches/{matchId}")
    public BankingDtos.BrsSummaryDto unmatchBrsMatch(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID matchId
    ) {
        return bankingService.unmatchBrsMatch(principal, companyId, matchId);
    }

    @PostMapping("/brs/create-voucher")
    @ResponseStatus(HttpStatus.CREATED)
    public BankingDtos.CreateVoucherFromBankLinesResponse createVoucherFromBankLines(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestBody BankingDtos.CreateVoucherFromBankLinesRequest request
    ) {
        return bankingService.createVoucherFromBankLines(principal, companyId, request);
    }

    // -------------------------------------------------------------------------
    // Deposit Slips (Cash Denominations & Cheque Deposit Slip)
    // -------------------------------------------------------------------------

    @GetMapping("/deposit-slips")
    public BankingDtos.DepositSlipListResponseDto listDepositSlips(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(required = false) String type,
        @RequestParam(required = false) UUID bankLedgerId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate
    ) {
        return wave7OperationsService.listDepositSlips(principal, companyId, type, bankLedgerId, fromDate, toDate);
    }

    @GetMapping("/deposit-slips/cash/{journalId}/denominations")
    public BankingDtos.CashDepositSlipDto getCashDepositSlip(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID journalId
    ) {
        return wave7OperationsService.getCashDepositSlip(principal, companyId, journalId);
    }

    @PutMapping("/deposit-slips/cash/{journalId}/denominations")
    public BankingDtos.CashDepositSlipDto upsertCashDepositSlip(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID journalId,
        @RequestBody BankingDtos.UpsertCashDepositSlipRequest request
    ) {
        return wave7OperationsService.upsertCashDepositSlip(principal, companyId, journalId, request);
    }

    // -------------------------------------------------------------------------
    // Post-Dated Summary & Regularize PDC
    // -------------------------------------------------------------------------

    @GetMapping("/post-dated-summary")
    public BankingDtos.PostDatedSummaryDto getPostDatedSummary(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam(required = false) UUID ledgerId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate,
        @RequestParam(required = false) String status
    ) {
        return wave7OperationsService.getPostDatedSummary(
            principal, companyId, ledgerId, fromDate, toDate, asOfDate, status
        );
    }

    @PostMapping("/post-dated/{voucherId}/regularize")
    public BankingDtos.RegularizePdcResponse regularizePostDatedVoucher(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID voucherId,
        @RequestBody(required = false) BankingDtos.RegularizePdcRequest request
    ) {
        return wave7OperationsService.regularizePostDatedVoucher(principal, companyId, voucherId, request);
    }

    // -------------------------------------------------------------------------
    // Payroll Masters
    // -------------------------------------------------------------------------

    @GetMapping("/payroll/heads")
    public List<BankingDtos.PayrollHeadDto> listPayrollHeads(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId
    ) {
        return bankingService.listPayrollHeads(principal, companyId);
    }

    @PostMapping("/payroll/heads")
    @ResponseStatus(HttpStatus.CREATED)
    public BankingDtos.PayrollHeadDto createPayrollHead(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestBody BankingDtos.CreatePayrollHeadRequest request
    ) {
        return bankingService.createPayrollHead(principal, companyId, request);
    }

    @GetMapping("/payroll/employees")
    public List<BankingDtos.EmployeeDto> listEmployees(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId
    ) {
        return bankingService.listEmployees(principal, companyId);
    }

    @PostMapping("/payroll/employees")
    @ResponseStatus(HttpStatus.CREATED)
    public BankingDtos.EmployeeDto createEmployee(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestBody BankingDtos.CreateEmployeeRequest request
    ) {
        return bankingService.createEmployee(principal, companyId, request);
    }

    // -------------------------------------------------------------------------
    // Docs-by-Ira OCR Document Review Queue
    // -------------------------------------------------------------------------

    @GetMapping("/ocr-staging/documents")
    public List<BankingDtos.OcrStagedDocumentDto> listOcrDocuments(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId
    ) {
        return bankingService.listOcrDocuments(principal, companyId);
    }

    @PostMapping("/ocr-staging/documents")
    @ResponseStatus(HttpStatus.CREATED)
    public BankingDtos.OcrStagedDocumentDto stageOcrDocument(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestBody BankingDtos.CreateOcrStagedDocRequest request
    ) {
        return bankingService.stageOcrDocument(principal, companyId, request);
    }

    @PutMapping("/ocr-staging/documents/{docId}")
    public BankingDtos.OcrStagedDocumentDto updateOcrDocument(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID docId,
        @RequestBody BankingDtos.UpdateOcrStagedDocRequest request
    ) {
        return bankingService.updateOcrDocument(principal, companyId, docId, request);
    }

    @PostMapping("/ocr-staging/documents/{docId}/reject")
    public BankingDtos.OcrStagedDocumentDto rejectOcrDocument(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID docId,
        @RequestBody BankingDtos.RejectOcrDocumentRequest request
    ) {
        return bankingService.rejectOcrDocument(principal, companyId, docId, request);
    }

    @PostMapping("/ocr-staging/documents/{docId}/approve-convert")
    public BankingDtos.ApproveConvertOcrResponse approveAndConvertOcrDocument(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID docId,
        @RequestBody(required = false) BankingDtos.ApproveConvertOcrRequest request
    ) {
        return bankingService.approveAndConvertOcrDocument(principal, companyId, docId, request);
    }

    // -------------------------------------------------------------------------
    // Air-Gap-Safe Connected Banking Operations (SUPER_ADMIN Only)
    // -------------------------------------------------------------------------

    @PostMapping("/connected/{profileId}/pull-statement")
    public BankingDtos.ConnectedBankStatementPullResponse pullConnectedBankStatement(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID profileId,
        @RequestBody(required = false) BankingDtos.ConnectedBankStatementPullRequest request
    ) {
        return wave7OperationsService.pullConnectedBankStatement(principal, companyId, profileId, request);
    }

    @PostMapping("/connected/{profileId}/stage-payout")
    @ResponseStatus(HttpStatus.CREATED)
    public BankingDtos.ConnectedBankStagingDto stageConnectedBankPayout(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID profileId,
        @RequestBody BankingDtos.StageConnectedBankPayoutRequest request
    ) {
        return wave7OperationsService.stageConnectedBankPayout(principal, companyId, profileId, request);
    }

    @GetMapping("/connected/{profileId}/staging")
    public List<BankingDtos.ConnectedBankStagingDto> listConnectedBankStaging(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID profileId
    ) {
        return wave7OperationsService.listConnectedBankStaging(principal, companyId, profileId);
    }
}
