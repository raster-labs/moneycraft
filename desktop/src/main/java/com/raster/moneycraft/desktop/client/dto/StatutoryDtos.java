package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Strongly-typed Wave 6 Statutory Compliance (GSTR-1/2B/3B/9, Rel 7.2 IMS, GST Uncertain,
 * e-Invoice, e-Way Bill, TDS 26Q / TCS 27EQ / Challan ITNS 281 / Protean FVU 1.2) and
 * MCA Edit Log Explorer / MC-AUDIT-2 Forensic Audit &amp; Quarantine wire contracts
 * ({@code GAP-W6-SWG-001}..{@code GAP-W6-SWG-014}).
 *
 * <p>Every monetary, tax, rate, and quantity amount uses exact {@link BigDecimal} (zero float/double).
 */
public final class StatutoryDtos {

    private StatutoryDtos() {
    }

    // -------------------------------------------------------------------------
    // 1. Fiscal Years
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FiscalYearDto(
        UUID id,
        UUID fiscalYearId,
        String code,
        String periodCode,
        String displayLabel,
        LocalDate startDate,
        LocalDate endDate,
        boolean closed,
        String state,
        long versionNo
    ) {
        public UUID resolvedId() {
            return id != null ? id : fiscalYearId;
        }

        public String label() {
            if (displayLabel != null && !displayLabel.isBlank()) {
                return displayLabel;
            }
            if (code != null && !code.isBlank()) {
                return code;
            }
            if (startDate != null && endDate != null) {
                return startDate + " .. " + endDate;
            }
            return resolvedId() != null ? resolvedId().toString() : "FY";
        }
    }

    // -------------------------------------------------------------------------
    // 2. GST Uncertain Transactions (`Ctrl+J`, Resolve, Accept Conflict)
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UncertainTransactionDto(
        UUID voucherId,
        LocalDate voucherDate,
        String voucherTypeName,
        String voucherNumber,
        String partyName,
        String partyGstin,
        String exceptionCode,
        String uncertainReasonCode,
        String exceptionReason,
        BigDecimal taxableAmount,
        BigDecimal computedTaxAmount,
        BigDecimal bookedTaxAmount,
        BigDecimal differenceAmount,
        boolean conflictAccepted,
        UUID conflictAcceptedBy,
        String acceptedReason
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AcceptGstConflictRequest(
        String reason
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ResolveGstUncertainRequest(
        String partyGstin,
        String placeOfSupplyState,
        String hsnSacCode,
        String gstRatePct,
        String cessRatePct,
        String exportType,
        String shippingBillNo,
        LocalDate shippingBillDate,
        String shippingPortCode,
        String originalInvoiceNo,
        LocalDate originalInvoiceDate,
        String cdnReasonCode,
        Map<UUID, String> dutyLedgerTaxHeads,
        Boolean updatePartyMaster,
        String resolutionRemarks
    ) {
    }

    // -------------------------------------------------------------------------
    // 3. Form GSTR-1 (All 12 Sections, Phase III HSN, Table 13 Doc Summary)
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr1B2bRowDto(
        UUID voucherId,
        String partyGstin,
        String partyName,
        String invoiceNumber,
        LocalDate invoiceDate,
        BigDecimal invoiceValue,
        String placeOfSupply,
        boolean reverseCharge,
        BigDecimal gstRatePct,
        BigDecimal taxableValue,
        BigDecimal igstAmount,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal cessAmount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr1B2clRowDto(
        UUID voucherId,
        String invoiceNumber,
        LocalDate invoiceDate,
        BigDecimal invoiceValue,
        String placeOfSupply,
        BigDecimal gstRatePct,
        BigDecimal taxableValue,
        BigDecimal igstAmount,
        BigDecimal cessAmount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr1B2csRowDto(
        String supplyType,
        String placeOfSupply,
        BigDecimal gstRatePct,
        BigDecimal taxableValue,
        BigDecimal igstAmount,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal cessAmount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr1CdnrRowDto(
        UUID voucherId,
        String partyGstin,
        String partyName,
        String noteNumber,
        LocalDate noteDate,
        String noteType,
        String placeOfSupply,
        BigDecimal noteValue,
        BigDecimal taxableValue,
        BigDecimal igstAmount,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal cessAmount,
        String originalInvoiceNumber,
        LocalDate originalInvoiceDate,
        String reasonCode,
        BigDecimal gstRatePct
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr1ExportRowDto(
        UUID voucherId,
        String exportType,
        String invoiceNumber,
        LocalDate invoiceDate,
        BigDecimal invoiceValue,
        String portCode,
        String shippingBillNo,
        LocalDate shippingBillDate,
        BigDecimal taxableValue,
        BigDecimal igstAmount,
        BigDecimal cessAmount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr1AdvanceRowDto(
        String placeOfSupply,
        String supplyType,
        BigDecimal gstRatePct,
        BigDecimal advanceAmount,
        BigDecimal igstAmount,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal cessAmount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr1ExemptSummaryRowDto(
        String supplyCategory,
        BigDecimal nilRatedAmount,
        BigDecimal exemptedAmount,
        BigDecimal nonGstAmount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr1HsnSummaryRowDto(
        String hsnSacCode,
        String description,
        String uqc,
        String uqcCode,
        BigDecimal totalQty,
        BigDecimal totalQuantity,
        BigDecimal totalValue,
        BigDecimal gstRatePct,
        BigDecimal taxableValue,
        BigDecimal igstAmount,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal cessAmount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr1DocSummaryRowDto(
        String documentNature,
        String voucherTypeName,
        String baseCategory,
        String serialFrom,
        String serialTo,
        long totalCount,
        long cancelledCount,
        long netIssuedCount,
        UUID numberSeriesId,
        long unusedCount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr1ReportDto(
        LocalDate fromDate,
        LocalDate toDate,
        UUID gstRegistrationId,
        String gstin,
        List<Gstr1B2bRowDto> b2b,
        List<Gstr1B2clRowDto> b2cl,
        List<Gstr1B2csRowDto> b2cs,
        List<Gstr1CdnrRowDto> cdnr,
        List<Gstr1CdnrRowDto> cdnur,
        List<Gstr1ExportRowDto> exp,
        List<Gstr1HsnSummaryRowDto> hsnB2b,
        List<Gstr1HsnSummaryRowDto> hsnB2c,
        List<Gstr1DocSummaryRowDto> documentSummary,
        int uncertainCount,
        BigDecimal totalTaxableValue,
        BigDecimal totalIgst,
        BigDecimal totalCgst,
        BigDecimal totalSgst,
        BigDecimal totalCess,
        BigDecimal totalTax,
        List<Gstr1AdvanceRowDto> at,
        List<Gstr1AdvanceRowDto> atadj,
        List<Gstr1ExemptSummaryRowDto> exempt
    ) {
        public Gstr1ReportDto {
            b2b = b2b == null ? List.of() : List.copyOf(b2b);
            b2cl = b2cl == null ? List.of() : List.copyOf(b2cl);
            b2cs = b2cs == null ? List.of() : List.copyOf(b2cs);
            cdnr = cdnr == null ? List.of() : List.copyOf(cdnr);
            cdnur = cdnur == null ? List.of() : List.copyOf(cdnur);
            exp = exp == null ? List.of() : List.copyOf(exp);
            hsnB2b = hsnB2b == null ? List.of() : List.copyOf(hsnB2b);
            hsnB2c = hsnB2c == null ? List.of() : List.copyOf(hsnB2c);
            documentSummary = documentSummary == null ? List.of() : List.copyOf(documentSummary);
            at = at == null ? List.of() : List.copyOf(at);
            atadj = atadj == null ? List.of() : List.copyOf(atadj);
            exempt = exempt == null ? List.of() : List.copyOf(exempt);
        }
    }

    // -------------------------------------------------------------------------
    // 4. Form GSTR-2B Reconciliation Workbench
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr2bImportRequest(
        String returnPeriod,
        UUID gstRegistrationId,
        String sourceFilename,
        String toleranceAmount,
        String gstin,
        Map<String, Object> data,
        Map<String, Object> docdata,
        List<Map<String, Object>> entries
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr2bMatchRequest(
        UUID entryId,
        UUID matchedVoucherId,
        String matchStatus,
        String mismatchReason,
        Boolean unmatch
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr2bReconciliationRowDto(
        UUID id,
        UUID batchId,
        UUID gstRegistrationId,
        String returnPeriod,
        String supplierGstin,
        String supplierName,
        String docType,
        String invoiceNumber,
        LocalDate invoiceDate,
        String placeOfSupply,
        boolean reverseCharge,
        String itcAvailability,
        BigDecimal portalTaxableValue,
        BigDecimal portalIgst,
        BigDecimal portalCgst,
        BigDecimal portalSgst,
        BigDecimal portalCess,
        BigDecimal portalTotalItc,
        BigDecimal booksTaxableValue,
        BigDecimal booksIgst,
        BigDecimal booksCgst,
        BigDecimal booksSgst,
        BigDecimal booksCess,
        BigDecimal booksTotalItc,
        BigDecimal taxDifference,
        String matchStatus,
        UUID matchedVoucherId,
        String matchedVoucherNumber,
        String mismatchReason,
        boolean manualOverride,
        long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr2bReconciliationSummaryDto(
        int totalRows,
        int matchedCount,
        int mismatchedCount,
        int availableOnlyIn2bCount,
        int availableOnlyInBooksCount,
        BigDecimal portalTotalTaxable,
        BigDecimal portalTotalItc,
        BigDecimal booksTotalTaxable,
        BigDecimal booksTotalItc,
        BigDecimal netItcDifference
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr2bReconciliationResponseDto(
        UUID batchId,
        UUID gstRegistrationId,
        String gstin,
        String returnPeriod,
        BigDecimal toleranceAmount,
        Gstr2bReconciliationSummaryDto summary,
        List<Gstr2bReconciliationRowDto> rows
    ) {
        public Gstr2bReconciliationResponseDto {
            rows = rows == null ? List.of() : List.copyOf(rows);
        }
    }

    // -------------------------------------------------------------------------
    // 5. Form GSTR-3B (Tables 3.1, 3.2, 4, 5, 6.1 Rule 88A)
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr3bTaxBucketDto(
        BigDecimal taxableValue,
        BigDecimal igstAmount,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal cessAmount,
        BigDecimal totalTax
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr3bTable32RowDto(
        String recipientCategory,
        String placeOfSupply,
        BigDecimal taxableValue,
        BigDecimal igstAmount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr3bTable5ExemptInwardDto(
        BigDecimal compositionExemptNilInterState,
        BigDecimal compositionExemptNilIntraState,
        BigDecimal nonGstInterState,
        BigDecimal nonGstIntraState
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr3bTable61TaxPaymentRowDto(
        String taxHead,
        String supplyCategory,
        BigDecimal taxPayable,
        BigDecimal paidThroughIgstItc,
        BigDecimal paidThroughCgstItc,
        BigDecimal paidThroughSgstItc,
        BigDecimal paidThroughCessItc,
        BigDecimal paidInCash,
        BigDecimal interestAmount,
        BigDecimal lateFeeAmount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr3bReportDto(
        LocalDate fromDate,
        LocalDate toDate,
        String returnPeriod,
        UUID gstRegistrationId,
        String gstin,
        Gstr3bTaxBucketDto outwardTaxable,
        Gstr3bTaxBucketDto outwardZeroRated,
        Gstr3bTaxBucketDto outwardNilExempt,
        Gstr3bTaxBucketDto inwardRcm,
        Gstr3bTaxBucketDto eligibleItc,
        Map<String, Gstr3bTaxBucketDto> itcTable4aBreakdown,
        Gstr3bTaxBucketDto itcReversed,
        Gstr3bTaxBucketDto netTaxPayable,
        int imsAcceptedCount,
        BigDecimal imsPendingItcDeferred,
        BigDecimal imsItcReductionTotal,
        int uncertainCount,
        Gstr3bTaxBucketDto outwardNonGst,
        List<Gstr3bTable32RowDto> table32InterStateUnregistered,
        Gstr3bTable5ExemptInwardDto table5ExemptNilNonGst,
        List<Gstr3bTable61TaxPaymentRowDto> table61PaymentOfTax
    ) {
        public Gstr3bReportDto {
            itcTable4aBreakdown = itcTable4aBreakdown == null ? Map.of() : Map.copyOf(itcTable4aBreakdown);
            table32InterStateUnregistered = table32InterStateUnregistered == null
                ? List.of() : List.copyOf(table32InterStateUnregistered);
            table61PaymentOfTax = table61PaymentOfTax == null ? List.of() : List.copyOf(table61PaymentOfTax);
        }
    }

    // -------------------------------------------------------------------------
    // 6. One-Click Form GSTR-9 Annual Return (Tables 4-18 & Variance)
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr9TableRowDto(
        String tableCode,
        String description,
        BigDecimal taxableValue,
        BigDecimal igstAmount,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal cessAmount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr9VarianceRowDto(
        String metric,
        BigDecimal booksAmount,
        BigDecimal gstr1Amount,
        BigDecimal gstr3bAmount,
        BigDecimal booksVsGstr1Diff,
        BigDecimal gstr1VsGstr3bDiff
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Gstr9ReportDto(
        UUID fiscalYearId,
        String financialYearLabel,
        String gstin,
        List<Gstr9TableRowDto> table4Outward,
        List<Gstr9TableRowDto> table5Exempt,
        List<Gstr9TableRowDto> table6ItcAvailed,
        List<Gstr9TableRowDto> table7ItcReversed,
        List<Gstr9TableRowDto> table8Reconciliation,
        List<Gstr9TableRowDto> table9TaxPaid,
        List<Gstr1HsnSummaryRowDto> table17HsnOutward,
        List<Gstr1HsnSummaryRowDto> table18HsnInward,
        BigDecimal totalOutwardTaxable,
        BigDecimal totalOutwardTax,
        BigDecimal totalItcAvailed,
        BigDecimal totalItcReversed,
        BigDecimal netTaxPayable,
        BigDecimal reconciliationDifference,
        UUID gstRegistrationId,
        String sections,
        List<Gstr9TableRowDto> table10To13PriorFyAmendments,
        List<Gstr9TableRowDto> table14DifferentialTax,
        List<Gstr9TableRowDto> table15DemandsRefunds,
        List<Gstr9TableRowDto> table16CompositionDeemedSupply,
        List<Gstr9VarianceRowDto> reconciliationVariance
    ) {
        public Gstr9ReportDto {
            table4Outward = table4Outward == null ? List.of() : List.copyOf(table4Outward);
            table5Exempt = table5Exempt == null ? List.of() : List.copyOf(table5Exempt);
            table6ItcAvailed = table6ItcAvailed == null ? List.of() : List.copyOf(table6ItcAvailed);
            table7ItcReversed = table7ItcReversed == null ? List.of() : List.copyOf(table7ItcReversed);
            table8Reconciliation = table8Reconciliation == null ? List.of() : List.copyOf(table8Reconciliation);
            table9TaxPaid = table9TaxPaid == null ? List.of() : List.copyOf(table9TaxPaid);
            table17HsnOutward = table17HsnOutward == null ? List.of() : List.copyOf(table17HsnOutward);
            table18HsnInward = table18HsnInward == null ? List.of() : List.copyOf(table18HsnInward);
            table10To13PriorFyAmendments = table10To13PriorFyAmendments == null
                ? List.of() : List.copyOf(table10To13PriorFyAmendments);
            table14DifferentialTax = table14DifferentialTax == null
                ? List.of() : List.copyOf(table14DifferentialTax);
            table15DemandsRefunds = table15DemandsRefunds == null
                ? List.of() : List.copyOf(table15DemandsRefunds);
            table16CompositionDeemedSupply = table16CompositionDeemedSupply == null
                ? List.of() : List.copyOf(table16CompositionDeemedSupply);
            reconciliationVariance = reconciliationVariance == null
                ? List.of() : List.copyOf(reconciliationVariance);
        }
    }

    // -------------------------------------------------------------------------
    // 7. Rel 7.2 IMS Inward Supplies & GSTIN Lookup
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ImsInvoiceDto(
        UUID id,
        UUID gstRegistrationId,
        String supplierGstin,
        String supplierName,
        String docType,
        String invoiceNumber,
        LocalDate invoiceDate,
        String placeOfSupplyState,
        boolean isRcm,
        String returnPeriod,
        String effectiveFilingPeriod,
        BigDecimal invoiceValue,
        BigDecimal taxableValue,
        BigDecimal igstAmount,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal cessAmount,
        BigDecimal portalItcAmount,
        BigDecimal itcReductionAmount,
        String imsStatus,
        String imsAction,
        String remarks,
        String matchStatus,
        UUID booksVoucherId,
        BigDecimal booksInvoiceValue,
        BigDecimal booksTaxAmount,
        long versionNo,
        String imsSection,
        boolean excludeFromGstr3b,
        String effectiveGstr2bPeriod,
        String effectiveGstr3bPeriod,
        String amendmentOriginalInvoiceNo,
        LocalDate amendmentOriginalInvoiceDate
    ) {
        public String resolvedAction() {
            if (imsAction != null && !imsAction.isBlank()) {
                return imsAction;
            }
            if (imsStatus != null && !imsStatus.isBlank()) {
                return imsStatus;
            }
            return "NO_ACTION";
        }

        public String resolvedSection() {
            if (imsSection != null && !imsSection.isBlank()) {
                return imsSection;
            }
            return docType != null && !docType.isBlank() ? docType : "B2B";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ImsImportRequest(
        String returnPeriod,
        UUID gstRegistrationId,
        List<Map<String, Object>> invoices,
        Map<String, Object> data,
        Map<String, Object> docdata,
        Map<String, Object> invdata
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ImsActionRequest(
        UUID imsInvoiceId,
        String action,
        String itcReductionAmount,
        String remarks,
        String effectiveFilingPeriod,
        Boolean excludeFromGstr3b,
        String effectiveGstr2bPeriod,
        String effectiveGstr3bPeriod
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ImsBatchActionRequest(
        List<UUID> imsInvoiceIds,
        String action,
        String itcReductionAmount,
        String remarks,
        String effectiveFilingPeriod,
        Boolean excludeFromGstr3b,
        String effectiveGstr2bPeriod,
        String effectiveGstr3bPeriod
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ImsBatchActionResponse(
        int processedCount,
        String action,
        BigDecimal effectiveItcDelta,
        List<ImsInvoiceDto> updatedInvoices
    ) {
        public ImsBatchActionResponse {
            updatedInvoices = updatedInvoices == null ? List.of() : List.copyOf(updatedInvoices);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ImsBooksViewRowDto(
        UUID voucherId,
        String voucherNumber,
        LocalDate voucherDate,
        String voucherTypeName,
        String supplierName,
        String supplierGstin,
        String supplierInvoiceNo,
        LocalDate supplierInvoiceDate,
        BigDecimal taxableValue,
        BigDecimal igstAmount,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal cessAmount,
        BigDecimal totalTaxAmount,
        BigDecimal invoiceValue,
        String status
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GstinLookupRequest(
        String gstin,
        Boolean preferLocalCache
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GstinLookupResponse(
        String gstin,
        String legalName,
        String tradeName,
        String stateCode,
        String stateName,
        String registrationType,
        String status,
        String source
    ) {
    }

    // -------------------------------------------------------------------------
    // 8. e-Invoice & e-Way Bill Registers & Lifecycle Operations
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EinvoiceGenerateResponse(
        UUID id,
        UUID voucherId,
        String voucherNumber,
        String status,
        String irn,
        String ackNo,
        Instant ackDate,
        String signedQrCode,
        String ewbNo,
        Instant sessionValidUntil
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EinvoiceRegisterRowDto(
        UUID voucherId,
        String voucherNumber,
        LocalDate voucherDate,
        String docType,
        String partyName,
        String partyGstin,
        BigDecimal invoiceValue,
        BigDecimal taxableValue,
        BigDecimal taxAmount,
        UUID gstRegistrationId,
        String sellerGstin,
        long ageDays,
        long daysRemainingIn30DayWindow,
        boolean within30DayWindow,
        String windowStatus,
        String irnStatus,
        UUID einvoiceId,
        String irn,
        String ackNo,
        Instant ackDate,
        String signedQrCode,
        String ewbNo,
        String sourceChannel,
        String cancelReasonCode,
        String cancelRemarks,
        Instant cancelledAt
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EinvoiceCancelRequest(
        String cancelReasonCode,
        String cancelRemarks
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EinvoiceOfflineImportItem(
        UUID voucherId,
        String voucherNumber,
        String irn,
        String ackNo,
        String ackDate,
        String signedInvoice,
        String signedQrCode,
        String ewbNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EinvoiceOfflineImportRequest(
        String sourceFilename,
        List<EinvoiceOfflineImportItem> records,
        UUID voucherId,
        String voucherNumber,
        String irn,
        String ackNo,
        String ackDate,
        String signedInvoice,
        String signedQrCode,
        String ewbNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EwayBillGenerateRequest(
        String transporterId,
        String transporterName,
        String transportMode,
        Integer distanceKm,
        String vehicleNo,
        String vehicleType,
        String transportDocNo,
        LocalDate transportDocDate
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EwayBillGenerateResponse(
        UUID id,
        UUID voucherId,
        String ewbNo,
        Instant ewbDate,
        Instant ewbValidUpto,
        String transportMode,
        int distanceKm,
        String vehicleNo,
        String status,
        Instant sessionValidUntil
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EwayBillRegisterRowDto(
        UUID voucherId,
        String voucherNumber,
        LocalDate voucherDate,
        String partyName,
        String partyGstin,
        BigDecimal consignmentValue,
        UUID gstRegistrationId,
        String sellerGstin,
        UUID ewayBillId,
        String ewbNo,
        Instant ewbDate,
        Instant validUpto,
        String transportMode,
        int distanceKm,
        String vehicleNo,
        String vehicleType,
        String transporterId,
        String transporterName,
        String transportDocNo,
        LocalDate transportDocDate,
        String status,
        int extendedCount,
        String sourceChannel,
        String partBFromPlace,
        String partBFromState,
        String cancelReasonCode,
        String cancelRemarks,
        Instant cancelledAt
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EwayBillCancelRequest(
        String cancelReasonCode,
        String cancelRemarks
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EwayBillPartBUpdateRequest(
        String transportMode,
        String vehicleNo,
        String vehicleType,
        String transporterId,
        String transporterName,
        String transportDocNo,
        LocalDate transportDocDate,
        String fromPlace,
        String fromState,
        String reasonCode,
        String remarks,
        Integer distanceKm
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EwayBillExtendRequest(
        Integer remainingDistanceKm,
        String fromPlace,
        String fromState,
        String vehicleNo,
        String transportMode,
        String reasonCode,
        String remarks,
        Boolean enforce8HourWindow
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EwayBillOfflineImportItem(
        UUID voucherId,
        String voucherNumber,
        String ewbNo,
        String ewbDate,
        String validUpto,
        String transportMode,
        Integer distanceKm,
        String vehicleNo,
        String vehicleType,
        String transporterId,
        String transporterName,
        String transportDocNo,
        LocalDate transportDocDate
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EwayBillOfflineImportRequest(
        String sourceFilename,
        List<EwayBillOfflineImportItem> records
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OfflineBulkExportRequest(
        List<UUID> voucherIds
    ) {
    }

    // -------------------------------------------------------------------------
    // 9. TDS Form 26Q, TCS Form 27EQ, Challan ITNS 281 & Protean FVU 1.2
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CreateTdsChallanRequest(
        String quarter,
        UUID fiscalYearId,
        String assessmentYear,
        String sectionCode,
        String bsrCode,
        String challanSerialNo,
        LocalDate depositDate,
        UUID paymentJournalId,
        UUID bankLedgerId,
        String chequeDdUtrNo,
        String tdsAmount,
        String surchargeAmount,
        String cessAmount,
        String interestAmount,
        String feeSec234eAmount,
        String otherPenaltyAmount,
        String minorHeadCode,
        List<UUID> deductionIds
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TdsChallanDto(
        UUID id,
        String quarter,
        String assessmentYear,
        String sectionCode,
        String bsrCode,
        String challanSerialNo,
        LocalDate depositDate,
        LocalDate tenderDate,
        BigDecimal tdsAmount,
        BigDecimal surchargeAmount,
        BigDecimal cessAmount,
        BigDecimal interestAmount,
        BigDecimal feeSec234eAmount,
        BigDecimal otherPenaltyAmount,
        BigDecimal totalAmount,
        String minorHeadCode,
        int linkedDeductionCount,
        BigDecimal allocatedAmount,
        BigDecimal unallocatedBalance
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MapChallanDeductionsRequest(
        List<UUID> deductionIds,
        Boolean replaceExisting
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TdsDeductionRowDto(
        UUID id,
        UUID voucherId,
        String voucherNumber,
        LocalDate deductionDate,
        String sectionCode,
        String paymentCode,
        UUID partyLedgerId,
        String deducteeName,
        String deducteePan,
        String deducteePanMasked,
        boolean hasValidPan,
        boolean higherRate206aaApplied,
        boolean isNoPanHigherRate,
        String lowerCertNumber,
        BigDecimal grossAmount,
        BigDecimal grossCreditedAmount,
        BigDecimal tdsRatePct,
        BigDecimal appliedRatePct,
        BigDecimal tdsAmount,
        BigDecimal totalTaxDeducted,
        UUID challanId,
        String challanSerialNo,
        String deductionReasonCode,
        boolean isTcs
    ) {
        public BigDecimal resolvedGross() {
            return grossAmount != null ? grossAmount : (grossCreditedAmount != null ? grossCreditedAmount : BigDecimal.ZERO);
        }

        public BigDecimal resolvedTds() {
            return totalTaxDeducted != null ? totalTaxDeducted : (tdsAmount != null ? tdsAmount : BigDecimal.ZERO);
        }

        public BigDecimal resolvedRate() {
            return appliedRatePct != null ? appliedRatePct : (tdsRatePct != null ? tdsRatePct : BigDecimal.ZERO);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TdsForm26qReportDto(
        String quarter,
        UUID fiscalYearId,
        String assessmentYear,
        List<TdsDeductionRowDto> deductions,
        List<TdsChallanDto> challans,
        BigDecimal totalGrossAmount,
        BigDecimal totalTdsDeducted,
        BigDecimal totalTdsDeposited,
        BigDecimal unpaidTdsAmount
    ) {
        public TdsForm26qReportDto {
            deductions = deductions == null ? List.of() : List.copyOf(deductions);
            challans = challans == null ? List.of() : List.copyOf(challans);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TdsFvuValidationErrorDto(
        String code,
        String field,
        UUID voucherId,
        String voucherNumber,
        String message
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TdsFvuValidationResponseDto(
        boolean valid,
        int errorCount,
        List<TdsFvuValidationErrorDto> errors,
        List<String> warnings,
        String fvuVersion,
        String formType,
        String quarter,
        String companyTan,
        int deductionCount,
        int mappedDeductionCount,
        int unmappedDeductionCount,
        boolean readyForExport
    ) {
        public TdsFvuValidationResponseDto {
            errors = errors == null ? List.of() : List.copyOf(errors);
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
        }
    }

    // -------------------------------------------------------------------------
    // 10. 18-Entity MCA Edit Log Explorer & MC-AUDIT-2 Forensic / Quarantine
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EditLogExplorerItemDto(
        String entityType,
        UUID entityId,
        String entityLabel,
        String voucherNumber,
        LocalDate voucherDate,
        long versionCount,
        long latestVersionNo,
        long masterId,
        long latestAlterId,
        String lastOperation,
        UUID lastActorPrincipalId,
        String lastActorUsername,
        Instant lastOccurredAt,
        boolean deleted,
        boolean cancelled,
        int latestChangedFieldCount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EditLogExplorerResponseDto(
        UUID companyId,
        int totalReturned,
        boolean hasMore,
        String nextCursor,
        List<EditLogExplorerItemDto> items
    ) {
        public EditLogExplorerResponseDto {
            items = items == null ? List.of() : List.copyOf(items);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AuditChainVerifyDto(
        boolean verified,
        @JsonAlias("totalEventsChecked")
        long checkedEventCount,
        String tailHashSha256,
        String verifiedAt,
        String failureDetail,
        Long failureSequenceNo,
        boolean quarantined,
        String quarantineReason
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AuditForensicEventDto(
        UUID id,
        String scopeType,
        UUID scopeId,
        UUID companyId,
        long seqNo,
        String eventType,
        UUID actorPrincipalId,
        String actorKind,
        String entityType,
        String entityId,
        String outcome,
        String errorCode,
        String prevHash,
        String eventHash,
        String createdAt,
        Object redactedPayload,
        String chainStatus
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AuditForensicEventsResponseDto(
        boolean quarantined,
        String quarantineReason,
        int returnedCount,
        List<AuditForensicEventDto> events
    ) {
        public AuditForensicEventsResponseDto {
            events = events == null ? List.of() : List.copyOf(events);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EnterQuarantineRequest(
        String reason
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RecoverQuarantineRequest(
        String recoveryReceipt,
        String recoveryReceiptCode
    ) {
    }
}
