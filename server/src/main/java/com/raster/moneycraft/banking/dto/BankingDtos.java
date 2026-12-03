package com.raster.moneycraft.banking.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.raster.moneycraft.accounting.dto.VoucherDtos;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Banking Auto-BRS (CSV, MT940, CAMT.053, Excel), Potential Matches, Consolidated Bank Vouchers,
 * 7-Bucket Cheque Register, CTS-2010 Cheque Printing, Cash & Cheque Deposit Slips,
 * Post-Dated Summary / Regularize PDC, Optional Payroll, Docs-by-Ira OCR Document Review Queue,
 * and Air-Gap-Safe Connected Banking Staging DTOs.
 */
public final class BankingDtos {

    private BankingDtos() {
    }

    public record CreateChequeBookRequest(
        UUID bankLedgerId,
        String bookName,
        String prefix,
        Long fromNumber,
        Long toNumber,
        String fromLeafNo,
        String toLeafNo
    ) {
    }

    public record ChequeBookDto(
        UUID id,
        UUID bankLedgerId,
        String bankLedgerName,
        String bookName,
        String prefix,
        long fromNumber,
        long toNumber,
        String fromLeafNo,
        String toLeafNo,
        int numberOfLeaves,
        int totalLeaves,
        int availableLeaves,
        boolean active,
        long versionNo
    ) {
    }

    public record ChequeLeafDto(
        UUID id,
        UUID chequeBookId,
        UUID bankLedgerId,
        String chequeNumber,
        String leafNumber,
        long leafSeq,
        String status,
        UUID journalId,
        UUID voucherId,
        String voucherNumber,
        String payeeName,
        LocalDate chequeDate,
        LocalDate instrumentDate,
        String amount,
        String remarks,
        long versionNo,
        Instant printedAt,
        UUID printedBy,
        String cancelReason,
        Instant cancelledAt,
        UUID cancelledBy
    ) {
        public ChequeLeafDto(
            UUID id,
            UUID chequeBookId,
            UUID bankLedgerId,
            String chequeNumber,
            String leafNumber,
            long leafSeq,
            String status,
            UUID journalId,
            UUID voucherId,
            String voucherNumber,
            String payeeName,
            LocalDate chequeDate,
            LocalDate instrumentDate,
            String amount,
            String remarks,
            long versionNo
        ) {
            this(
                id, chequeBookId, bankLedgerId, chequeNumber, leafNumber, leafSeq, status,
                journalId, voucherId, voucherNumber, payeeName, chequeDate, instrumentDate,
                amount, remarks, versionNo, null, null, null, null, null
            );
        }
    }

    public record ChequeRegisterBucketCountsDto(
        int availableCount,
        int unreconciledCount,
        int reconciledCount,
        int blankCount,
        int cancelledCount,
        int postDatedCount,
        int outOfRangeCount,
        int totalInRangeLeaves,
        String unreconciledAmount,
        String reconciledAmount,
        String postDatedAmount,
        String outOfRangeAmount
    ) {
    }

    public record ChequeBookRegisterSummaryDto(
        UUID chequeBookId,
        String bookName,
        UUID bankLedgerId,
        String bankLedgerName,
        String prefix,
        long fromNumber,
        long toNumber,
        int totalLeaves,
        int availableCount,
        int unreconciledCount,
        int reconciledCount,
        int blankCount,
        int cancelledCount,
        int postDatedCount
    ) {
    }

    public record ChequeRegisterEntryDto(
        UUID leafId,
        UUID chequeBookId,
        String bookName,
        UUID bankLedgerId,
        String bankLedgerName,
        String chequeNumber,
        Long leafSeq,
        String registerBucket,
        String leafStatus,
        UUID journalId,
        String voucherNumber,
        LocalDate voucherDate,
        String payeeName,
        LocalDate chequeDate,
        LocalDate bankersDate,
        String amount,
        Instant printedAt,
        String cancelReason,
        Instant cancelledAt,
        String remarks,
        long versionNo
    ) {
    }

    public record ChequeRegisterResponseDto(
        UUID bankLedgerId,
        String bankLedgerName,
        ChequeRegisterBucketCountsDto buckets,
        List<ChequeBookRegisterSummaryDto> chequeBooks,
        List<ChequeRegisterEntryDto> entries
    ) {
    }

    public record UpdateChequeLeafStatusRequest(
        String status,
        @JsonAlias("targetStatus") String targetStatus,
        String reason
    ) {
        public String resolvedStatus() {
            return (status != null && !status.isBlank()) ? status : targetStatus;
        }
    }

    public record ChequePrintConfigDto(
        UUID companyId,
        UUID bankLedgerId,
        String bankLedgerName,
        String templateCode,
        String widthMm,
        String heightMm,
        boolean crossAccountPayee,
        String crossText,
        boolean printCompanyName,
        String signatoryLabel,
        String payeeXMm,
        String payeeYMm,
        String dateXMm,
        String dateYMm,
        String dateBoxSpacingMm,
        String amountWordsXMm,
        String amountWordsYMm,
        String amountWordsLine2YMm,
        String amountFiguresXMm,
        String amountFiguresYMm,
        String fontSizePt,
        long versionNo,
        UUID updatedBy,
        Instant updatedAt
    ) {
    }

    public record UpsertChequePrintConfigRequest(
        String templateCode,
        String widthMm,
        String heightMm,
        Boolean crossAccountPayee,
        String crossText,
        Boolean printCompanyName,
        String signatoryLabel,
        String payeeXMm,
        String payeeYMm,
        String dateXMm,
        String dateYMm,
        String dateBoxSpacingMm,
        String amountWordsXMm,
        String amountWordsYMm,
        String amountWordsLine2YMm,
        String amountFiguresXMm,
        String amountFiguresYMm,
        String fontSizePt
    ) {
    }

    public record ChequePendingPrintDto(
        UUID journalId,
        UUID leafId,
        UUID bankLedgerId,
        String bankLedgerName,
        String voucherNumber,
        LocalDate voucherDate,
        String chequeNumber,
        LocalDate chequeDate,
        String payeeName,
        String amount,
        String amountInWords,
        boolean printed,
        Instant printedAt,
        boolean postDated,
        String reconciliationStatus
    ) {
    }

    public record ChequePrintPdfRequest(
        UUID bankLedgerId,
        List<UUID> journalIds,
        List<UUID> leafIds,
        Boolean omitDate,
        Boolean stampPrinted,
        UpsertChequePrintConfigRequest overrideConfig
    ) {
    }

    public record StructuredStatementLineInput(
        LocalDate txnDate,
        LocalDate valueDate,
        String instrumentNo,
        String utrReference,
        String description,
        String withdrawalAmount,
        String depositAmount,
        String runningBalance
    ) {
    }

    public record ImportBankStatementRequest(
        UUID bankLedgerId,
        String fileName,
        String sourceFormat,
        String format,
        String rawContent,
        String content,
        LocalDate statementFromDate,
        LocalDate statementToDate,
        String openingBalance,
        String closingBalance,
        List<StructuredStatementLineInput> lines,
        String base64Content
    ) {
        public ImportBankStatementRequest(
            UUID bankLedgerId,
            String fileName,
            String sourceFormat,
            String format,
            String rawContent,
            String content,
            LocalDate statementFromDate,
            LocalDate statementToDate,
            String openingBalance,
            String closingBalance,
            List<StructuredStatementLineInput> lines
        ) {
            this(
                bankLedgerId, fileName, sourceFormat, format, rawContent, content,
                statementFromDate, statementToDate, openingBalance, closingBalance, lines, null
            );
        }
    }

    public record BankStatementImportResponse(
        UUID id,
        UUID statementImportId,
        UUID bankLedgerId,
        String fileName,
        String sourceFormat,
        LocalDate statementFromDate,
        LocalDate statementToDate,
        String openingBalance,
        String closingBalance,
        int totalLines,
        int importedLinesCount,
        int matchedLines,
        Instant importedAt,
        boolean duplicateDetected,
        UUID existingImportId,
        int runningBalanceMismatchCount,
        String fileSha256Hex
    ) {
        public BankStatementImportResponse(
            UUID id,
            UUID statementImportId,
            UUID bankLedgerId,
            String fileName,
            String sourceFormat,
            LocalDate statementFromDate,
            LocalDate statementToDate,
            String openingBalance,
            String closingBalance,
            int totalLines,
            int importedLinesCount,
            int matchedLines,
            Instant importedAt
        ) {
            this(
                id, statementImportId, bankLedgerId, fileName, sourceFormat,
                statementFromDate, statementToDate, openingBalance, closingBalance,
                totalLines, importedLinesCount, matchedLines, importedAt,
                false, null, 0, null
            );
        }
    }

    public record BankLedgerBrsOverviewDto(
        UUID bankLedgerId,
        String bankLedgerName,
        String groupName,
        String bankIfscCode,
        String bankName,
        String bankBranch,
        LocalDate asOfDate,
        String balanceAsPerCompanyBooks,
        String amountsNotReflectedInBankDr,
        String amountsNotReflectedInBankCr,
        String balanceAsPerBankComputed,
        String statementClosingBalance,
        String differenceAmount,
        int unreconciledBookCount,
        int unmatchedStatementLineCount,
        int suggestedMatchCount,
        int reconciledCount
    ) {
    }

    public record BrsAllocationRowDto(
        UUID id,
        UUID bankAllocationId,
        UUID voucherId,
        String voucherNumber,
        String voucherTypeName,
        LocalDate voucherDate,
        String transactionType,
        String instrumentNo,
        LocalDate instrumentDate,
        String partyOrNarration,
        String side,
        String amount,
        String debitAmount,
        String creditAmount,
        LocalDate bankersDate,
        String reconciliationStatus,
        String favouringName,
        String bankName,
        String remarks,
        String transferModeRef,
        boolean reconciled
    ) {
        public BrsAllocationRowDto(
            UUID id,
            UUID bankAllocationId,
            UUID voucherId,
            String voucherNumber,
            String voucherTypeName,
            LocalDate voucherDate,
            String transactionType,
            String instrumentNo,
            LocalDate instrumentDate,
            String partyOrNarration,
            String side,
            String amount,
            String debitAmount,
            String creditAmount,
            LocalDate bankersDate,
            String reconciliationStatus
        ) {
            this(
                id, bankAllocationId, voucherId, voucherNumber, voucherTypeName, voucherDate,
                transactionType, instrumentNo, instrumentDate, partyOrNarration, side,
                amount, debitAmount, creditAmount, bankersDate, reconciliationStatus,
                null, null, null, null, bankersDate != null
            );
        }
    }

    public record BrsStatementLineDto(
        UUID id,
        int lineNo,
        LocalDate txnDate,
        LocalDate valueDate,
        String description,
        String instrumentNo,
        String utrReference,
        String debitAmount,
        String creditAmount,
        String withdrawalAmount,
        String depositAmount,
        String runningBalance,
        String matchStatus,
        UUID createdJournalId,
        String ignoredReason
    ) {
        public BrsStatementLineDto(
            UUID id,
            int lineNo,
            LocalDate txnDate,
            LocalDate valueDate,
            String description,
            String instrumentNo,
            String utrReference,
            String debitAmount,
            String creditAmount,
            String withdrawalAmount,
            String depositAmount,
            String runningBalance,
            String matchStatus
        ) {
            this(
                id, lineNo, txnDate, valueDate, description, instrumentNo, utrReference,
                debitAmount, creditAmount, withdrawalAmount, depositAmount, runningBalance,
                matchStatus, null, null
            );
        }
    }

    public record BrsMatchRowDto(
        UUID id,
        UUID bankAllocationId,
        UUID statementLineId,
        String voucherNumber,
        String instrumentNo,
        String amount,
        LocalDate bankersDate,
        String matchMethod,
        String matchConfidence,
        String matchState,
        String confidenceScore,
        String rejectedReason
    ) {
        public BrsMatchRowDto(
            UUID id,
            UUID bankAllocationId,
            UUID statementLineId,
            String voucherNumber,
            String instrumentNo,
            String amount,
            LocalDate bankersDate,
            String matchMethod,
            String matchConfidence
        ) {
            this(
                id, bankAllocationId, statementLineId, voucherNumber, instrumentNo,
                amount, bankersDate, matchMethod, matchConfidence, "CONFIRMED", "100.00", null
            );
        }
    }

    public record BrsSummaryDto(
        UUID bankLedgerId,
        String bankLedgerName,
        LocalDate asOfDate,
        String balanceAsPerCompanyBooks,
        String amountsNotReflectedInBankDr,
        String amountsNotReflectedInBankCr,
        String balanceAsPerBankComputed,
        String statementClosingBalance,
        List<BrsAllocationRowDto> unreconciledAllocations,
        List<BrsStatementLineDto> unmatchedStatementLines,
        List<BrsMatchRowDto> matches,
        LocalDate fromDate,
        LocalDate toDate,
        String differenceAmount,
        boolean includeReconciled,
        boolean showRemarks,
        boolean showFavouringName,
        List<BrsAllocationRowDto> reconciledAllocations,
        List<BrsAllocationRowDto> allocations
    ) {
        public BrsSummaryDto(
            UUID bankLedgerId,
            String bankLedgerName,
            LocalDate asOfDate,
            String balanceAsPerCompanyBooks,
            String amountsNotReflectedInBankDr,
            String amountsNotReflectedInBankCr,
            String balanceAsPerBankComputed,
            String statementClosingBalance,
            List<BrsAllocationRowDto> unreconciledAllocations,
            List<BrsStatementLineDto> unmatchedStatementLines,
            List<BrsMatchRowDto> matches
        ) {
            this(
                bankLedgerId, bankLedgerName, asOfDate, balanceAsPerCompanyBooks,
                amountsNotReflectedInBankDr, amountsNotReflectedInBankCr,
                balanceAsPerBankComputed, statementClosingBalance,
                unreconciledAllocations, unmatchedStatementLines, matches,
                null, asOfDate, "0.00", false, true, true, List.of(), unreconciledAllocations
            );
        }
    }

    public record AutoMatchBrsRequest(
        UUID bankLedgerId,
        UUID statementImportId,
        Integer dateWindowDays,
        Integer dateToleranceDays,
        Boolean stageProbableAsSuggested
    ) {
        public AutoMatchBrsRequest(
            UUID bankLedgerId,
            UUID statementImportId,
            Integer dateWindowDays,
            Integer dateToleranceDays
        ) {
            this(bankLedgerId, statementImportId, dateWindowDays, dateToleranceDays, null);
        }
    }

    public record AutoMatchBrsResponse(
        int matchedCount,
        int remainingUnreconciledCount,
        BrsSummaryDto summary,
        int exactMatchedCount,
        int probableSuggestedCount
    ) {
        public AutoMatchBrsResponse(
            int matchedCount,
            int remainingUnreconciledCount,
            BrsSummaryDto summary
        ) {
            this(matchedCount, remainingUnreconciledCount, summary, matchedCount, 0);
        }
    }

    public record ManualReconcileBrsRequest(
        UUID bankAllocationId,
        LocalDate bankersDate,
        UUID statementLineId,
        Boolean clearBankDate,
        LocalDate asOfDate,
        Boolean includeReconciled
    ) {
        public ManualReconcileBrsRequest(
            UUID bankAllocationId,
            LocalDate bankersDate,
            UUID statementLineId
        ) {
            this(bankAllocationId, bankersDate, statementLineId, null, null, null);
        }
    }

    public record BrsPotentialMatchItemDto(
        UUID matchId,
        UUID bankAllocationId,
        UUID statementLineId,
        UUID voucherId,
        String voucherNumber,
        String voucherTypeName,
        LocalDate voucherDate,
        LocalDate statementTxnDate,
        LocalDate bankersDate,
        int dayDelta,
        String bookInstrumentNo,
        String statementInstrumentNo,
        String utrReference,
        String partyOrNarration,
        String statementDescription,
        String side,
        String amount,
        String matchMethod,
        String matchState,
        String confidenceScore,
        String rejectedReason
    ) {
    }

    public record BrsPotentialMatchesSummaryDto(
        UUID bankLedgerId,
        String bankLedgerName,
        LocalDate asOfDate,
        int exactCount,
        String exactTotalAmount,
        List<BrsPotentialMatchItemDto> exactMatches,
        int probableCount,
        String probableTotalAmount,
        List<BrsPotentialMatchItemDto> probableMatches,
        int unmatchedBankCount,
        String unmatchedBankWithdrawalTotal,
        String unmatchedBankDepositTotal,
        List<BrsStatementLineDto> unmatchedInBank,
        int unmatchedBooksCount,
        String unmatchedBooksDrTotal,
        String unmatchedBooksCrTotal,
        List<BrsAllocationRowDto> unmatchedInBooks
    ) {
    }

    public record RejectBrsMatchRequest(
        String reason
    ) {
    }

    public record BrsCounterpartyAllocationInput(
        UUID ledgerId,
        String amount,
        String lineNarration,
        List<VoucherDtos.BillAllocationDto> billAllocations,
        List<VoucherDtos.CostAllocationDto> costAllocations
    ) {
    }

    public record CreateVoucherFromBankLinesRequest(
        UUID bankLedgerId,
        List<UUID> statementLineIds,
        UUID statementLineId,
        String voucherTypeName,
        LocalDate voucherDate,
        String narration,
        List<BrsCounterpartyAllocationInput> allocations
    ) {
    }

    public record CreateVoucherFromBankLinesResponse(
        UUID voucherId,
        String voucherNumber,
        String voucherTypeName,
        LocalDate voucherDate,
        LocalDate stampedBankersDate,
        String consolidatedAmount,
        int reconciledLineCount,
        String status,
        BrsSummaryDto brsSummary
    ) {
    }

    public record ChequeDepositSlipItemDto(
        UUID bankAllocationId,
        UUID journalId,
        String voucherNumber,
        LocalDate voucherDate,
        UUID bankLedgerId,
        String bankLedgerName,
        String partyName,
        String counterpartyBankName,
        String instrumentNo,
        LocalDate instrumentDate,
        String transactionType,
        String amount,
        String reconciliationStatus,
        LocalDate bankersDate
    ) {
    }

    public record CashDepositSlipDto(
        UUID id,
        UUID journalId,
        String voucherNumber,
        LocalDate voucherDate,
        UUID bankLedgerId,
        String bankLedgerName,
        LocalDate depositDate,
        String bankBranch,
        String voucherCashAmount,
        int denom2000,
        int denom500,
        int denom200,
        int denom100,
        int denom50,
        int denom20,
        int denom10,
        int denom5,
        int denom2,
        int denom1,
        String coinsAmount,
        String totalAmount,
        String varianceAmount,
        boolean denominationsReconciled,
        String remarks,
        long versionNo
    ) {
    }

    public record UpsertCashDepositSlipRequest(
        UUID bankLedgerId,
        LocalDate depositDate,
        String bankBranch,
        Integer denom2000,
        Integer denom500,
        Integer denom200,
        Integer denom100,
        Integer denom50,
        Integer denom20,
        Integer denom10,
        Integer denom5,
        Integer denom2,
        Integer denom1,
        String coinsAmount,
        String remarks
    ) {
    }

    public record DepositSlipListResponseDto(
        String type,
        UUID bankLedgerId,
        String bankLedgerName,
        LocalDate fromDate,
        LocalDate toDate,
        String totalAmount,
        int totalCount,
        List<ChequeDepositSlipItemDto> chequeItems,
        List<CashDepositSlipDto> cashItems
    ) {
    }

    public record PostDatedLedgerBalanceDto(
        UUID ledgerId,
        String ledgerName,
        String groupName,
        String currentBookBalance,
        String pendingPdcDr,
        String pendingPdcCr,
        String projectedBalance,
        int pdcCount
    ) {
    }

    public record PostDatedVoucherRowDto(
        UUID voucherId,
        String voucherNumber,
        String voucherTypeName,
        LocalDate voucherDate,
        LocalDate effectiveDate,
        UUID bankOrCashLedgerId,
        String bankOrCashLedgerName,
        UUID partyLedgerId,
        String partyLedgerName,
        String instrumentNo,
        String debitAmount,
        String creditAmount,
        String runningProjectedBalance,
        String maturityStatus,
        String narration
    ) {
    }

    public record PostDatedSummaryDto(
        UUID ledgerId,
        String ledgerName,
        LocalDate asOfDate,
        LocalDate fromDate,
        LocalDate toDate,
        String statusFilter,
        String currentBookBalance,
        String pendingPdcDr,
        String pendingPdcCr,
        String projectedBalance,
        int totalPdcCount,
        List<PostDatedLedgerBalanceDto> perLedgerSummaries,
        List<PostDatedVoucherRowDto> vouchers
    ) {
    }

    public record RegularizePdcRequest(
        LocalDate effectivePostingDate,
        String narration
    ) {
    }

    public record RegularizePdcResponse(
        UUID voucherId,
        String voucherNumber,
        String voucherTypeName,
        LocalDate effectivePostingDate,
        String status,
        boolean isPostDated,
        int updatedChequeLeafCount,
        String totalDebit,
        String totalCredit
    ) {
    }

    public record CreatePayrollHeadRequest(
        String name,
        String payHeadType,
        String calculationType,
        UUID ledgerId,
        Boolean affectNetSalary,
        String payslipDisplayName
    ) {
    }

    public record PayrollHeadDto(
        UUID id,
        String name,
        String payHeadType,
        String calculationType,
        UUID ledgerId,
        String ledgerName,
        boolean affectNetSalary,
        String payslipDisplayName,
        boolean active,
        long versionNo
    ) {
    }

    public record CreateEmployeeRequest(
        String employeeCode,
        String name,
        String employeeName,
        String department,
        String designation,
        UUID costCentreId,
        LocalDate dateOfJoining,
        LocalDate dateOfResignation,
        String pan,
        String uanNo,
        String uan,
        String esiNo,
        String bankAccountNo,
        String bankAccountNumber,
        String bankIfsc,
        String bankName
    ) {
    }

    public record EmployeeDto(
        UUID id,
        String employeeCode,
        String name,
        String department,
        String designation,
        UUID costCentreId,
        LocalDate dateOfJoining,
        LocalDate dateOfResignation,
        String panMasked,
        String uanNo,
        String esiNo,
        boolean hasEncryptedBankDetails,
        boolean active,
        long versionNo
    ) {
    }

    public record OcrLineItemDto(
        String description,
        String hsnSacCode,
        String quantity,
        String rate,
        String taxableValue,
        String gstRatePct,
        String taxAmount
    ) {
    }

    public record CreateOcrStagedDocRequest(
        String fileName,
        String contentType,
        String documentType,
        String targetVoucherCategory,
        String supplierName,
        String supplierGstin,
        String invoiceNumber,
        LocalDate invoiceDate,
        String taxableAmount,
        String taxAmount,
        String totalAmount,
        String extractedText,
        String rawExtractedJson,
        String base64Blob,
        UUID mappedPartyLedgerId,
        Boolean useExternalOcrConnector,
        String ocrProvider,
        String cgstAmount,
        String sgstAmount,
        String igstAmount,
        String cessAmount,
        String confidencePct,
        List<OcrLineItemDto> lineItems
    ) {
        public CreateOcrStagedDocRequest(
            String fileName,
            String contentType,
            String documentType,
            String targetVoucherCategory,
            String supplierName,
            String supplierGstin,
            String invoiceNumber,
            LocalDate invoiceDate,
            String taxableAmount,
            String taxAmount,
            String totalAmount,
            String extractedText,
            String rawExtractedJson,
            String base64Blob,
            UUID mappedPartyLedgerId
        ) {
            this(
                fileName, contentType, documentType, targetVoucherCategory,
                supplierName, supplierGstin, invoiceNumber, invoiceDate,
                taxableAmount, taxAmount, totalAmount, extractedText, rawExtractedJson,
                base64Blob, mappedPartyLedgerId, false, null, null, null, null, null, null, null
            );
        }
    }

    public record UpdateOcrStagedDocRequest(
        String targetVoucherCategory,
        String supplierName,
        String supplierGstin,
        String invoiceNumber,
        LocalDate invoiceDate,
        String taxableAmount,
        String taxAmount,
        String cgstAmount,
        String sgstAmount,
        String igstAmount,
        String cessAmount,
        String totalAmount,
        UUID mappedPartyLedgerId,
        String extractedText,
        String confidencePct,
        List<OcrLineItemDto> lineItems,
        Long versionNo
    ) {
    }

    public record RejectOcrDocumentRequest(
        String targetStatus,
        String reason
    ) {
    }

    public record OcrStagedDocumentDto(
        UUID id,
        String fileName,
        String contentType,
        String documentType,
        String targetVoucherCategory,
        String supplierName,
        String supplierGstin,
        String invoiceNumber,
        LocalDate invoiceDate,
        String taxableAmount,
        String taxAmount,
        String totalAmount,
        String confidencePct,
        String reviewStatus,
        UUID mappedPartyLedgerId,
        UUID convertedVoucherId,
        UUID promotedJournalId,
        UUID reviewedBy,
        Instant reviewedAt,
        long versionNo,
        String ocrProvider,
        String cgstAmount,
        String sgstAmount,
        String igstAmount,
        String cessAmount,
        List<OcrLineItemDto> lineItems,
        boolean gstinValid,
        boolean duplicateWarning,
        UUID duplicateOfJournalId,
        UUID duplicateOfDocId,
        String rejectionReason,
        String conversionMode,
        String fileSha256Hex,
        boolean externalOcrConnectorEnabled
    ) {
        public OcrStagedDocumentDto(
            UUID id,
            String fileName,
            String contentType,
            String documentType,
            String targetVoucherCategory,
            String supplierName,
            String supplierGstin,
            String invoiceNumber,
            LocalDate invoiceDate,
            String taxableAmount,
            String taxAmount,
            String totalAmount,
            String confidencePct,
            String reviewStatus,
            UUID mappedPartyLedgerId,
            UUID convertedVoucherId,
            UUID promotedJournalId,
            UUID reviewedBy,
            Instant reviewedAt,
            long versionNo
        ) {
            this(
                id, fileName, contentType, documentType, targetVoucherCategory,
                supplierName, supplierGstin, invoiceNumber, invoiceDate,
                taxableAmount, taxAmount, totalAmount, confidencePct, reviewStatus,
                mappedPartyLedgerId, convertedVoucherId, promotedJournalId, reviewedBy,
                reviewedAt, versionNo, "LOCAL_MANUAL", "0.00", "0.00", "0.00", "0.00",
                List.of(), true, false, null, null, null, "POSTED", null, false
            );
        }
    }

    public record ApproveConvertOcrRequest(
        String voucherTypeName,
        UUID partyLedgerId,
        UUID expenseOrPurchaseLedgerId,
        String verifiedTotalAmount,
        LocalDate voucherDate,
        String narration,
        String conversionMode,
        UUID cgstLedgerId,
        UUID sgstLedgerId,
        UUID igstLedgerId,
        UUID cessLedgerId,
        Boolean allowDuplicateOverride,
        List<VoucherDtos.BillAllocationDto> billAllocations
    ) {
        public ApproveConvertOcrRequest(
            String voucherTypeName,
            UUID partyLedgerId,
            UUID expenseOrPurchaseLedgerId,
            String verifiedTotalAmount,
            LocalDate voucherDate,
            String narration
        ) {
            this(
                voucherTypeName, partyLedgerId, expenseOrPurchaseLedgerId,
                verifiedTotalAmount, voucherDate, narration, "POSTED",
                null, null, null, null, false, List.of()
            );
        }
    }

    public record ApproveConvertOcrResponse(
        UUID documentId,
        UUID convertedVoucherId,
        String voucherNumber,
        String status,
        String conversionMode,
        String voucherStatus,
        UUID ocrDocumentId
    ) {
        public ApproveConvertOcrResponse(
            UUID documentId,
            UUID convertedVoucherId,
            String voucherNumber,
            String status
        ) {
            this(documentId, convertedVoucherId, voucherNumber, status, "POSTED", "POSTED", documentId);
        }
    }

    public record ConnectedBankStatementPullRequest(
        LocalDate fromDate,
        LocalDate toDate,
        List<StructuredStatementLineInput> sandboxLines
    ) {
    }

    public record ConnectedBankStatementPullResponse(
        UUID stagingId,
        UUID profileId,
        String providerCode,
        String environment,
        UUID bankLedgerId,
        String bankLedgerName,
        String status,
        String externalReference,
        String sanitisedNote,
        BankStatementImportResponse statementImport
    ) {
    }

    public record StageConnectedBankPayoutRequest(
        UUID journalId,
        String beneficiaryName,
        String beneficiaryAccountNo,
        String beneficiaryIfsc,
        String transferMode,
        String amount,
        String remarks,
        Boolean dispatchLive
    ) {
    }

    public record ConnectedBankStagingDto(
        UUID id,
        UUID companyId,
        UUID bankLedgerId,
        String bankLedgerName,
        UUID govProfileId,
        String providerCode,
        String operationType,
        UUID journalId,
        String beneficiaryName,
        String beneficiaryAccountMasked,
        String beneficiaryIfsc,
        String transferMode,
        String amount,
        String status,
        String externalReference,
        String sanitisedNote,
        UUID createdBy,
        Instant createdAt,
        Instant updatedAt
    ) {
    }
}
