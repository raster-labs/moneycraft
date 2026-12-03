package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Strongly-typed Wave 7 Banking Auto-BRS (CSV, MT940, CAMT.053, Excel), Potential Matches,
 * Consolidated Multi-Entry Bank Vouchers, 7-Bucket Cheque Register, CTS-2010 Cheque Printing,
 * Cash &amp; Cheque Deposit Slips, Post-Dated Summary / Regularize PDC, Docs-by-Ira OCR Document
 * Review Queue, and Air-Gap-Safe Connected Banking Staging DTOs ({@code W7-SWG-002}).
 *
 * <p>All monetary, tax, rate, and millimetre geometry values are serialized as exact decimal strings
 * (zero {@code float}/{@code double} arithmetic).
 */
public final class BankingDtos {

    private BankingDtos() {
    }

    // -------------------------------------------------------------------------
    // 1. Cheque Books, 7-Bucket Cheque Register & CTS-2010 Cheque Printing
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CreateChequeBookRequest(
        UUID bankLedgerId,
        String bookName,
        String prefix,
        Long fromNumber,
        Long toNumber,
        String fromLeafNo,
        String toLeafNo
    ) {
        public CreateChequeBookRequest(
            UUID bankLedgerId,
            String bookName,
            String prefix,
            Long fromNumber,
            Long toNumber
        ) {
            this(
                bankLedgerId,
                bookName,
                prefix,
                fromNumber,
                toNumber,
                fromNumber != null ? fromNumber.toString() : null,
                toNumber != null ? toNumber.toString() : null
            );
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ChequeRegisterResponseDto(
        UUID bankLedgerId,
        String bankLedgerName,
        ChequeRegisterBucketCountsDto buckets,
        List<ChequeBookRegisterSummaryDto> chequeBooks,
        List<ChequeRegisterEntryDto> entries
    ) {
        public ChequeRegisterResponseDto {
            chequeBooks = chequeBooks == null ? List.of() : List.copyOf(chequeBooks);
            entries = entries == null ? List.of() : List.copyOf(entries);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpdateChequeLeafStatusRequest(
        String status,
        @JsonAlias("targetStatus") String targetStatus,
        String reason
    ) {
        public UpdateChequeLeafStatusRequest(String status, String reason) {
            this(status, status, reason);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        public static ChequePrintConfigDto cts2010Defaults(UUID companyId, UUID bankLedgerId, String bankName) {
            return new ChequePrintConfigDto(
                companyId, bankLedgerId, bankName, "CTS_2010_STANDARD",
                "203.00", "93.00", true, "A/C PAYEE ONLY", true,
                "For Company — Authorised Signatory",
                "25.00", "24.00", "156.00", "10.00", "5.50",
                "32.00", "35.00", "43.00", "155.00", "38.00", "10.00",
                1L, null, null
            );
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ChequePrintPdfRequest(
        UUID bankLedgerId,
        List<UUID> journalIds,
        List<UUID> leafIds,
        Boolean omitDate,
        Boolean stampPrinted,
        UpsertChequePrintConfigRequest overrideConfig
    ) {
    }

    // -------------------------------------------------------------------------
    // 2. Auto-BRS, Statement Import, Potential Matches & Create Bank Voucher
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        public UUID resolvedAllocationId() {
            return bankAllocationId != null ? bankAllocationId : id;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        public BrsSummaryDto {
            unreconciledAllocations = unreconciledAllocations == null ? List.of() : List.copyOf(unreconciledAllocations);
            unmatchedStatementLines = unmatchedStatementLines == null ? List.of() : List.copyOf(unmatchedStatementLines);
            matches = matches == null ? List.of() : List.copyOf(matches);
            reconciledAllocations = reconciledAllocations == null ? List.of() : List.copyOf(reconciledAllocations);
            allocations = allocations == null ? unreconciledAllocations : List.copyOf(allocations);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AutoMatchBrsRequest(
        UUID bankLedgerId,
        UUID statementImportId,
        Integer dateWindowDays,
        Integer dateToleranceDays,
        Boolean stageProbableAsSuggested
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AutoMatchBrsResponse(
        int matchedCount,
        int remainingUnreconciledCount,
        BrsSummaryDto summary,
        int exactMatchedCount,
        int probableSuggestedCount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ManualReconcileBrsRequest(
        UUID bankAllocationId,
        LocalDate bankersDate,
        UUID statementLineId,
        Boolean clearBankDate,
        LocalDate asOfDate,
        Boolean includeReconciled
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        public BrsPotentialMatchesSummaryDto {
            exactMatches = exactMatches == null ? List.of() : List.copyOf(exactMatches);
            probableMatches = probableMatches == null ? List.of() : List.copyOf(probableMatches);
            unmatchedInBank = unmatchedInBank == null ? List.of() : List.copyOf(unmatchedInBank);
            unmatchedInBooks = unmatchedInBooks == null ? List.of() : List.copyOf(unmatchedInBooks);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RejectBrsMatchRequest(
        String reason
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BrsCounterpartyAllocationInput(
        UUID ledgerId,
        String amount,
        String lineNarration,
        List<BillAllocationDto> billAllocations,
        List<CostAllocationDto> costAllocations
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    // -------------------------------------------------------------------------
    // 3. Deposit Slips (Cash Denominations & Cheque Deposit Slip)
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        public DepositSlipListResponseDto {
            chequeItems = chequeItems == null ? List.of() : List.copyOf(chequeItems);
            cashItems = cashItems == null ? List.of() : List.copyOf(cashItems);
        }
    }

    // -------------------------------------------------------------------------
    // 4. Post-Dated Summary & Regularize PDC
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        public PostDatedSummaryDto {
            perLedgerSummaries = perLedgerSummaries == null ? List.of() : List.copyOf(perLedgerSummaries);
            vouchers = vouchers == null ? List.of() : List.copyOf(vouchers);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RegularizePdcRequest(
        LocalDate effectivePostingDate,
        String narration
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    // -------------------------------------------------------------------------
    // 5. Docs-by-Ira OCR Document Review Queue
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RejectOcrDocumentRequest(
        String targetStatus,
        String reason
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        public OcrStagedDocumentDto {
            lineItems = lineItems == null ? List.of() : List.copyOf(lineItems);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        List<BillAllocationDto> billAllocations
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ApproveConvertOcrResponse(
        UUID documentId,
        UUID convertedVoucherId,
        String voucherNumber,
        String status,
        String conversionMode,
        String voucherStatus,
        UUID ocrDocumentId
    ) {
    }

    // -------------------------------------------------------------------------
    // 6. Air-Gap-Safe Connected Banking Staging (SUPER_ADMIN Only)
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ConnectedBankStatementPullRequest(
        LocalDate fromDate,
        LocalDate toDate,
        List<StructuredStatementLineInput> sandboxLines
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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
