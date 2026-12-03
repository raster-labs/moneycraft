package com.raster.moneycraft.statutory.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Statutory Compliance (Multi-GSTIN, Rule Packs, 6-Tier GST, Rel 7.2 Tobacco MRP,
 * GSTR-1/2B/3B/9, Rel 7.2 IMS Reconciliation, 30-Day e-Invoice/EWB, TDS 26Q/TCS 27EQ/FVU 1.2)
 * and MCA Edit Log wire contracts. Every monetary value, rate, and quantity is serialized as
 * an exact string.
 */
public final class StatutoryDtos {

    private StatutoryDtos() {
    }

    // -------------------------------------------------------------------------
    // 1. Multi-GSTIN & Signed Declarative Statutory Rule Packs
    // -------------------------------------------------------------------------

    public record GstRegistrationDto(
        UUID id,
        UUID companyId,
        String registrationName,
        String stateCode,
        String stateName,
        String registrationType,
        String gstin,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        String periodicity,
        String gstr1Periodicity,
        boolean einvoiceApplicable,
        boolean eInvoiceApplicable,
        LocalDate einvoiceApplicableFrom,
        LocalDate eInvoiceEffectiveFrom,
        String einvoiceBillFromPlace,
        boolean ewayBillApplicable,
        boolean eWayBillApplicable,
        LocalDate ewayBillApplicableFrom,
        String ewayBillThresholdOverride,
        String eWayBillThreshold,
        String defaultGstRatePct,
        String defaultHsnSacCode,
        String lutBondNo,
        String lutBondNumber,
        LocalDate lutValidFrom,
        LocalDate lutValidTo,
        boolean isDefault,
        boolean isPrimary,
        boolean active,
        long masterSeqId,
        long alterId,
        long versionNo
    ) {
    }

    public record UpsertGstRegistrationRequest(
        String registrationName,
        String stateCode,
        String stateName,
        String registrationType,
        String gstin,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        @JsonAlias("gstr1Periodicity")
        String periodicity,
        @JsonAlias("eInvoiceApplicable")
        Boolean einvoiceApplicable,
        @JsonAlias("eInvoiceEffectiveFrom")
        LocalDate einvoiceApplicableFrom,
        String einvoiceBillFromPlace,
        @JsonAlias("eWayBillApplicable")
        Boolean ewayBillApplicable,
        LocalDate ewayBillApplicableFrom,
        @JsonAlias("eWayBillThreshold")
        String ewayBillThresholdOverride,
        String defaultGstRatePct,
        String defaultHsnSacCode,
        @JsonAlias("lutBondNumber")
        String lutBondNo,
        LocalDate lutValidFrom,
        LocalDate lutValidTo,
        @JsonAlias("isPrimary")
        Boolean isDefault,
        Boolean active,
        Long versionNo
    ) {
    }

    public record StatutoryRulePackDto(
        UUID id,
        String packCode,
        String countryCode,
        String jurisdiction,
        String fiscalYearLabel,
        String schemaVersion,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        String b2clThreshold,
        String eWayBillThreshold,
        List<String> gstSlabs,
        List<String> inheritanceHierarchy,
        List<TdsNatureDto> tdsSections,
        Map<String, Object> rulesJson,
        String packSha256,
        String signatureAlg,
        String signatureStatus,
        boolean active
    ) {
    }

    // -------------------------------------------------------------------------
    // 2. GST Compute Preview (`POST /gst/compute-preview`) & Uncertain Vouchers
    // -------------------------------------------------------------------------

    public record GstLineBreakupDto(
        int lineNo,
        String description,
        String hsnSacCode,
        String uqcCode,
        String billedQty,
        String rateSourceLevel,
        String gstRatePct,
        String cessRatePct,
        String commercialTaxableValue,
        String apportionedExpenseValue,
        String declaredMrp,
        String deemedMrpTaxableValue,
        boolean isDeemedMrpValuation,
        String assessableValue,
        String cgstAmount,
        String sgstAmount,
        String sgstUtgstAmount,
        String igstAmount,
        String cessAmount,
        String totalTaxAmount,
        String cessPerUnit
    ) {
        public GstLineBreakupDto(
            int lineNo,
            String description,
            String hsnSacCode,
            String uqcCode,
            String billedQty,
            String rateSourceLevel,
            String gstRatePct,
            String cessRatePct,
            String commercialTaxableValue,
            String apportionedExpenseValue,
            String declaredMrp,
            String deemedMrpTaxableValue,
            boolean isDeemedMrpValuation,
            String assessableValue,
            String cgstAmount,
            String sgstAmount,
            String sgstUtgstAmount,
            String igstAmount,
            String cessAmount,
            String totalTaxAmount
        ) {
            this(
                lineNo,
                description,
                hsnSacCode,
                uqcCode,
                billedQty,
                rateSourceLevel,
                gstRatePct,
                cessRatePct,
                commercialTaxableValue,
                apportionedExpenseValue,
                declaredMrp,
                deemedMrpTaxableValue,
                isDeemedMrpValuation,
                assessableValue,
                cgstAmount,
                sgstAmount,
                sgstUtgstAmount,
                igstAmount,
                cessAmount,
                totalTaxAmount,
                "0.00"
            );
        }
    }

    public record GstSlabTotalDto(
        String gstRatePct,
        String assessableValue,
        String cgstAmount,
        String sgstAmount,
        String sgstUtgstAmount,
        String igstAmount,
        String cessAmount,
        String totalTaxAmount
    ) {
    }

    public record GstSuggestedTaxLineDto(
        String dutyHead,
        UUID ledgerId,
        String ledgerName,
        String side,
        String ratePct,
        String amount
    ) {
    }

    public record GstComputePreviewResponse(
        String supplyNature,
        String detailedSupplyNature,
        String companyStateCode,
        String placeOfSupplyState,
        List<GstLineBreakupDto> lineBreakups,
        List<GstSlabTotalDto> slabTotals,
        String totalAssessableValue,
        String totalCgst,
        String totalSgst,
        String totalIgst,
        String totalCess,
        String totalTax,
        List<GstSuggestedTaxLineDto> suggestedTaxLines
    ) {
    }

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
        String taxableAmount,
        String computedTaxAmount,
        String bookedTaxAmount,
        String differenceAmount,
        boolean conflictAccepted,
        UUID conflictAcceptedBy,
        String acceptedReason
    ) {
    }

    public record AcceptGstConflictRequest(
        String reason
    ) {
    }

    public record ResolveGstUncertainRequest(
        String partyGstin,
        String placeOfSupplyState,
        String hsnSacCode,
        String gstRatePct,
        String cessRatePct,
        String exportType,
        String shippingBillNo,
        LocalDate shippingBillDate,
        @JsonAlias("portCode")
        String shippingPortCode,
        @JsonAlias("originalInvoiceNumber")
        String originalInvoiceNo,
        LocalDate originalInvoiceDate,
        @JsonAlias("reasonCode")
        String cdnReasonCode,
        Map<UUID, String> dutyLedgerTaxHeads,
        Boolean updatePartyMaster,
        @JsonAlias("reason")
        String resolutionRemarks
    ) {
    }

    // -------------------------------------------------------------------------
    // 3. GSTR-1, GSTR-2B, GSTR-3B & Rel 7.2 One-Click GSTR-9 Annual Return
    // -------------------------------------------------------------------------

    public record Gstr1B2bRowDto(
        UUID voucherId,
        String partyGstin,
        String partyName,
        String invoiceNumber,
        LocalDate invoiceDate,
        String invoiceValue,
        String placeOfSupply,
        boolean reverseCharge,
        String gstRatePct,
        String taxableValue,
        String igstAmount,
        String cgstAmount,
        String sgstAmount,
        String cessAmount
    ) {
    }

    public record Gstr1B2clRowDto(
        UUID voucherId,
        String invoiceNumber,
        LocalDate invoiceDate,
        String invoiceValue,
        String placeOfSupply,
        String gstRatePct,
        String taxableValue,
        String igstAmount,
        String cessAmount
    ) {
    }

    public record Gstr1B2csRowDto(
        String supplyType,
        String placeOfSupply,
        String gstRatePct,
        String taxableValue,
        String igstAmount,
        String cgstAmount,
        String sgstAmount,
        String cessAmount
    ) {
    }

    public record Gstr1CdnrRowDto(
        UUID voucherId,
        String partyGstin,
        String partyName,
        String noteNumber,
        LocalDate noteDate,
        String noteType,
        String placeOfSupply,
        String noteValue,
        String taxableValue,
        String igstAmount,
        String cgstAmount,
        String sgstAmount,
        String cessAmount,
        String originalInvoiceNumber,
        LocalDate originalInvoiceDate,
        String reasonCode,
        String gstRatePct
    ) {
        public Gstr1CdnrRowDto(
            UUID voucherId,
            String partyGstin,
            String partyName,
            String noteNumber,
            LocalDate noteDate,
            String noteType,
            String placeOfSupply,
            String noteValue,
            String taxableValue,
            String igstAmount,
            String cgstAmount,
            String sgstAmount,
            String cessAmount
        ) {
            this(
                voucherId,
                partyGstin,
                partyName,
                noteNumber,
                noteDate,
                noteType,
                placeOfSupply,
                noteValue,
                taxableValue,
                igstAmount,
                cgstAmount,
                sgstAmount,
                cessAmount,
                null,
                null,
                null,
                "0.00"
            );
        }
    }

    public record Gstr1ExportRowDto(
        UUID voucherId,
        String exportType,
        String invoiceNumber,
        LocalDate invoiceDate,
        String invoiceValue,
        String portCode,
        String shippingBillNo,
        LocalDate shippingBillDate,
        String taxableValue,
        String igstAmount,
        String cessAmount
    ) {
    }

    public record Gstr1AdvanceRowDto(
        String placeOfSupply,
        String supplyType,
        String gstRatePct,
        String advanceAmount,
        String igstAmount,
        String cgstAmount,
        String sgstAmount,
        String cessAmount
    ) {
    }

    public record Gstr1ExemptSummaryRowDto(
        String supplyCategory,
        String nilRatedAmount,
        String exemptedAmount,
        String nonGstAmount
    ) {
    }

    public record Gstr1HsnSummaryRowDto(
        String hsnSacCode,
        String description,
        String uqc,
        String uqcCode,
        String totalQty,
        String totalQuantity,
        String totalValue,
        String gstRatePct,
        String taxableValue,
        String igstAmount,
        String cgstAmount,
        String sgstAmount,
        String cessAmount
    ) {
    }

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
        public Gstr1DocSummaryRowDto(
            String documentNature,
            String voucherTypeName,
            String baseCategory,
            String serialFrom,
            String serialTo,
            long totalCount,
            long cancelledCount,
            long netIssuedCount
        ) {
            this(
                documentNature,
                voucherTypeName,
                baseCategory,
                serialFrom,
                serialTo,
                totalCount,
                cancelledCount,
                netIssuedCount,
                null,
                0L
            );
        }
    }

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
        String totalTaxableValue,
        String totalIgst,
        String totalCgst,
        String totalSgst,
        String totalCess,
        String totalTax,
        List<Gstr1AdvanceRowDto> at,
        List<Gstr1AdvanceRowDto> atadj,
        List<Gstr1ExemptSummaryRowDto> exempt
    ) {
        public Gstr1ReportDto(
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
            String totalTaxableValue,
            String totalIgst,
            String totalCgst,
            String totalSgst,
            String totalCess,
            String totalTax
        ) {
            this(
                fromDate,
                toDate,
                gstRegistrationId,
                gstin,
                b2b,
                b2cl,
                b2cs,
                cdnr,
                cdnur,
                exp,
                hsnB2b,
                hsnB2c,
                documentSummary,
                uncertainCount,
                totalTaxableValue,
                totalIgst,
                totalCgst,
                totalSgst,
                totalCess,
                totalTax,
                List.of(),
                List.of(),
                List.of()
            );
        }
    }

    public record Gstr1ExportRequest(
        LocalDate fromDate,
        LocalDate toDate,
        UUID gstRegistrationId
    ) {
    }

    public record Gstr2bImportRequest(
        String returnPeriod,
        UUID gstRegistrationId,
        String sourceFilename,
        @JsonAlias("tolerance")
        String toleranceAmount,
        String gstin,
        Map<String, Object> data,
        Map<String, Object> docdata,
        @JsonAlias("invoices")
        List<Map<String, Object>> entries
    ) {
    }

    public record Gstr2bMatchRequest(
        UUID entryId,
        @JsonAlias("voucherId")
        UUID matchedVoucherId,
        String matchStatus,
        String mismatchReason,
        Boolean unmatch
    ) {
    }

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
        String portalTaxableValue,
        String portalIgst,
        String portalCgst,
        String portalSgst,
        String portalCess,
        String portalTotalItc,
        String booksTaxableValue,
        String booksIgst,
        String booksCgst,
        String booksSgst,
        String booksCess,
        String booksTotalItc,
        String taxDifference,
        String matchStatus,
        UUID matchedVoucherId,
        String matchedVoucherNumber,
        String mismatchReason,
        boolean manualOverride,
        long versionNo
    ) {
    }

    public record Gstr2bReconciliationSummaryDto(
        int totalRows,
        int matchedCount,
        int mismatchedCount,
        int availableOnlyIn2bCount,
        int availableOnlyInBooksCount,
        String portalTotalTaxable,
        String portalTotalItc,
        String booksTotalTaxable,
        String booksTotalItc,
        String netItcDifference
    ) {
    }

    public record Gstr2bReconciliationResponseDto(
        UUID batchId,
        UUID gstRegistrationId,
        String gstin,
        String returnPeriod,
        String toleranceAmount,
        Gstr2bReconciliationSummaryDto summary,
        List<Gstr2bReconciliationRowDto> rows
    ) {
    }

    public record Gstr3bTaxBucketDto(
        String taxableValue,
        String igstAmount,
        String cgstAmount,
        String sgstAmount,
        String cessAmount,
        String totalTax
    ) {
    }

    public record Gstr3bTable32RowDto(
        String recipientCategory,
        String placeOfSupply,
        String taxableValue,
        String igstAmount
    ) {
    }

    public record Gstr3bTable5ExemptInwardDto(
        String compositionExemptNilInterState,
        String compositionExemptNilIntraState,
        String nonGstInterState,
        String nonGstIntraState
    ) {
    }

    public record Gstr3bTable61TaxPaymentRowDto(
        String taxHead,
        String supplyCategory,
        String taxPayable,
        String paidThroughIgstItc,
        String paidThroughCgstItc,
        String paidThroughSgstItc,
        String paidThroughCessItc,
        String paidInCash,
        String interestAmount,
        String lateFeeAmount
    ) {
    }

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
        String imsPendingItcDeferred,
        String imsItcReductionTotal,
        int uncertainCount,
        Gstr3bTaxBucketDto outwardNonGst,
        List<Gstr3bTable32RowDto> table32InterStateUnregistered,
        Gstr3bTable5ExemptInwardDto table5ExemptNilNonGst,
        List<Gstr3bTable61TaxPaymentRowDto> table61PaymentOfTax
    ) {
        public Gstr3bReportDto(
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
            String imsPendingItcDeferred,
            String imsItcReductionTotal,
            int uncertainCount
        ) {
            this(
                fromDate,
                toDate,
                returnPeriod,
                gstRegistrationId,
                gstin,
                outwardTaxable,
                outwardZeroRated,
                outwardNilExempt,
                inwardRcm,
                eligibleItc,
                itcTable4aBreakdown,
                itcReversed,
                netTaxPayable,
                imsAcceptedCount,
                imsPendingItcDeferred,
                imsItcReductionTotal,
                uncertainCount,
                new Gstr3bTaxBucketDto("0.00", "0.00", "0.00", "0.00", "0.00", "0.00"),
                List.of(),
                new Gstr3bTable5ExemptInwardDto("0.00", "0.00", "0.00", "0.00"),
                List.of()
            );
        }
    }

    public record Gstr9TableRowDto(
        String tableCode,
        String description,
        String taxableValue,
        String igstAmount,
        String cgstAmount,
        String sgstAmount,
        String cessAmount
    ) {
    }

    public record Gstr9VarianceRowDto(
        String metric,
        String booksAmount,
        String gstr1Amount,
        String gstr3bAmount,
        String booksVsGstr1Diff,
        String gstr1VsGstr3bDiff
    ) {
    }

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
        String totalOutwardTaxable,
        String totalOutwardTax,
        String totalItcAvailed,
        String totalItcReversed,
        String netTaxPayable,
        String reconciliationDifference,
        UUID gstRegistrationId,
        String sections,
        List<Gstr9TableRowDto> table10To13PriorFyAmendments,
        List<Gstr9TableRowDto> table14DifferentialTax,
        List<Gstr9TableRowDto> table15DemandsRefunds,
        List<Gstr9TableRowDto> table16CompositionDeemedSupply,
        List<Gstr9VarianceRowDto> reconciliationVariance
    ) {
        public Gstr9ReportDto(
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
            String totalOutwardTaxable,
            String totalOutwardTax,
            String totalItcAvailed,
            String totalItcReversed,
            String netTaxPayable,
            String reconciliationDifference
        ) {
            this(
                fiscalYearId,
                financialYearLabel,
                gstin,
                table4Outward,
                table5Exempt,
                table6ItcAvailed,
                table7ItcReversed,
                table8Reconciliation,
                table9TaxPaid,
                table17HsnOutward,
                table18HsnInward,
                totalOutwardTaxable,
                totalOutwardTax,
                totalItcAvailed,
                totalItcReversed,
                netTaxPayable,
                reconciliationDifference,
                null,
                "ALL_SECTIONS",
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of()
            );
        }
    }

    public record Gstr9ExportRequest(
        UUID fiscalYearId,
        String format,
        UUID gstRegistrationId,
        String sections
    ) {
        public Gstr9ExportRequest(UUID fiscalYearId, String format) {
            this(fiscalYearId, format, null, "ALL_SECTIONS");
        }
    }

    // -------------------------------------------------------------------------
    // 4. Rel 7.2 IMS (Invoice Management System) Reconciliation & GSTIN Lookup
    // -------------------------------------------------------------------------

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
        String invoiceValue,
        String taxableValue,
        String igstAmount,
        String cgstAmount,
        String sgstAmount,
        String cessAmount,
        String portalItcAmount,
        String itcReductionAmount,
        String imsStatus,
        String imsAction,
        String remarks,
        String matchStatus,
        UUID booksVoucherId,
        String booksInvoiceValue,
        String booksTaxAmount,
        long versionNo,
        String imsSection,
        boolean excludeFromGstr3b,
        String effectiveGstr2bPeriod,
        String effectiveGstr3bPeriod,
        String amendmentOriginalInvoiceNo,
        LocalDate amendmentOriginalInvoiceDate
    ) {
        public ImsInvoiceDto(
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
            String invoiceValue,
            String taxableValue,
            String igstAmount,
            String cgstAmount,
            String sgstAmount,
            String cessAmount,
            String portalItcAmount,
            String itcReductionAmount,
            String imsStatus,
            String imsAction,
            String remarks,
            String matchStatus,
            UUID booksVoucherId,
            String booksInvoiceValue,
            String booksTaxAmount,
            long versionNo
        ) {
            this(
                id,
                gstRegistrationId,
                supplierGstin,
                supplierName,
                docType,
                invoiceNumber,
                invoiceDate,
                placeOfSupplyState,
                isRcm,
                returnPeriod,
                effectiveFilingPeriod,
                invoiceValue,
                taxableValue,
                igstAmount,
                cgstAmount,
                sgstAmount,
                cessAmount,
                portalItcAmount,
                itcReductionAmount,
                imsStatus,
                imsAction,
                remarks,
                matchStatus,
                booksVoucherId,
                booksInvoiceValue,
                booksTaxAmount,
                versionNo,
                "B2B",
                false,
                effectiveFilingPeriod,
                effectiveFilingPeriod,
                null,
                null
            );
        }
    }

    public record ImsImportRequest(
        String returnPeriod,
        UUID gstRegistrationId,
        List<Map<String, Object>> invoices,
        Map<String, Object> data,
        Map<String, Object> docdata,
        Map<String, Object> invdata
    ) {
        public ImsImportRequest(
            String returnPeriod,
            UUID gstRegistrationId,
            List<Map<String, Object>> invoices
        ) {
            this(returnPeriod, gstRegistrationId, invoices, null, null, null);
        }
    }

    public record ImsActionRequest(
        @JsonAlias("id")
        UUID imsInvoiceId,
        String action,
        String itcReductionAmount,
        String remarks,
        String effectiveFilingPeriod,
        Boolean excludeFromGstr3b,
        String effectiveGstr2bPeriod,
        String effectiveGstr3bPeriod
    ) {
        public ImsActionRequest(
            UUID imsInvoiceId,
            String action,
            String itcReductionAmount,
            String remarks,
            String effectiveFilingPeriod
        ) {
            this(imsInvoiceId, action, itcReductionAmount, remarks, effectiveFilingPeriod, null, null, null);
        }
    }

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

    public record ImsBatchActionResponse(
        int processedCount,
        String action,
        String effectiveItcDelta,
        List<ImsInvoiceDto> updatedInvoices
    ) {
    }

    public record ImsBooksViewRowDto(
        UUID voucherId,
        String voucherNumber,
        LocalDate voucherDate,
        String voucherTypeName,
        String supplierName,
        String supplierGstin,
        String supplierInvoiceNo,
        LocalDate supplierInvoiceDate,
        String taxableValue,
        String igstAmount,
        String cgstAmount,
        String sgstAmount,
        String cessAmount,
        String totalTaxAmount,
        String invoiceValue,
        String status
    ) {
    }

    public record GstinLookupRequest(
        String gstin,
        Boolean preferLocalCache
    ) {
    }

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
    // 5. 30-Day e-Invoice & e-Way Bill Connector & Register Contracts
    // -------------------------------------------------------------------------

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

    public record EinvoiceRegisterRowDto(
        UUID voucherId,
        String voucherNumber,
        LocalDate voucherDate,
        String docType,
        String partyName,
        String partyGstin,
        String invoiceValue,
        String taxableValue,
        String taxAmount,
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

    public record EinvoiceCancelRequest(
        String cancelReasonCode,
        String cancelRemarks
    ) {
    }

    public record EinvoiceOfflineImportItem(
        UUID voucherId,
        @JsonAlias({"DocNo", "docNo"})
        String voucherNumber,
        @JsonAlias("Irn")
        String irn,
        @JsonAlias("AckNo")
        String ackNo,
        @JsonAlias({"AckDt", "ackDt"})
        String ackDate,
        @JsonAlias("SignedInvoice")
        String signedInvoice,
        @JsonAlias({"SignedQRCode", "signedQr"})
        String signedQrCode,
        @JsonAlias("EwbNo")
        String ewbNo
    ) {
    }

    public record EinvoiceOfflineImportRequest(
        String sourceFilename,
        List<EinvoiceOfflineImportItem> records,
        UUID voucherId,
        @JsonAlias({"DocNo", "docNo"})
        String voucherNumber,
        @JsonAlias("Irn")
        String irn,
        @JsonAlias("AckNo")
        String ackNo,
        @JsonAlias({"AckDt", "ackDt"})
        String ackDate,
        @JsonAlias("SignedInvoice")
        String signedInvoice,
        @JsonAlias({"SignedQRCode", "signedQr"})
        String signedQrCode,
        @JsonAlias("EwbNo")
        String ewbNo
    ) {
        public EinvoiceOfflineImportRequest(String sourceFilename, List<EinvoiceOfflineImportItem> records) {
            this(sourceFilename, records, null, null, null, null, null, null, null, null);
        }
    }

    public record EwayBillGenerateRequest(
        String transporterId,
        String transporterName,
        String transportMode,
        Integer distanceKm,
        @JsonAlias("vehicleNumber")
        String vehicleNo,
        String vehicleType,
        String transportDocNo,
        LocalDate transportDocDate
    ) {
    }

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

    public record EwayBillRegisterRowDto(
        UUID voucherId,
        String voucherNumber,
        LocalDate voucherDate,
        String partyName,
        String partyGstin,
        String consignmentValue,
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

    public record EwayBillCancelRequest(
        String cancelReasonCode,
        String cancelRemarks
    ) {
    }

    public record EwayBillPartBUpdateRequest(
        String transportMode,
        @JsonAlias("vehicleNumber")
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

    public record EwayBillExtendRequest(
        Integer remainingDistanceKm,
        String fromPlace,
        String fromState,
        @JsonAlias("vehicleNumber")
        String vehicleNo,
        String transportMode,
        String reasonCode,
        String remarks,
        Boolean enforce8HourWindow
    ) {
    }

    public record EwayBillOfflineImportItem(
        UUID voucherId,
        @JsonAlias({"docNo", "DocNo"})
        String voucherNumber,
        @JsonAlias("EwbNo")
        String ewbNo,
        String ewbDate,
        String validUpto,
        String transportMode,
        Integer distanceKm,
        @JsonAlias("vehicleNumber")
        String vehicleNo,
        String vehicleType,
        String transporterId,
        String transporterName,
        String transportDocNo,
        LocalDate transportDocDate
    ) {
    }

    public record EwayBillOfflineImportRequest(
        String sourceFilename,
        List<EwayBillOfflineImportItem> records
    ) {
    }

    public record OfflineBulkExportRequest(
        List<UUID> voucherIds
    ) {
    }

    // -------------------------------------------------------------------------
    // 6. TDS Form 26Q, TCS Form 27EQ, Challan ITNS 281 & Protean FVU 1.2
    // -------------------------------------------------------------------------

    public record TdsNatureDto(
        UUID id,
        String sectionCode,
        String paymentCode,
        String name,
        String description,
        String singleBillThreshold,
        String annualAggregateThreshold,
        String rateIndividualHufPct,
        String rateOtherDeducteePct,
        String noPanHigherRatePct,
        boolean isTcs,
        LocalDate effectiveFrom,
        boolean active,
        long masterSeqId,
        long alterId,
        long versionNo
    ) {
    }

    public record UpsertTdsNatureRequest(
        String sectionCode,
        String paymentCode,
        String name,
        String description,
        String rateIndividualHufPct,
        @JsonAlias("rateOtherPct")
        String rateOtherDeducteePct,
        @JsonAlias("noPanRatePct")
        String noPanHigherRatePct,
        String singleBillThreshold,
        String annualAggregateThreshold,
        Boolean isTcs,
        LocalDate effectiveFrom,
        Boolean active,
        Long versionNo
    ) {
    }

    public record CreateTdsChallanRequest(
        String quarter,
        UUID fiscalYearId,
        String assessmentYear,
        String sectionCode,
        String bsrCode,
        String challanSerialNo,
        @JsonAlias("tenderDate")
        LocalDate depositDate,
        UUID paymentJournalId,
        UUID bankLedgerId,
        String chequeDdUtrNo,
        String tdsAmount,
        String surchargeAmount,
        String cessAmount,
        String interestAmount,
        @JsonAlias("fee234eAmount")
        String feeSec234eAmount,
        String otherPenaltyAmount,
        String minorHeadCode,
        List<UUID> deductionIds
    ) {
    }

    public record TdsChallanDto(
        UUID id,
        String quarter,
        String assessmentYear,
        String sectionCode,
        String bsrCode,
        String challanSerialNo,
        LocalDate depositDate,
        LocalDate tenderDate,
        String tdsAmount,
        String surchargeAmount,
        String cessAmount,
        String interestAmount,
        String feeSec234eAmount,
        String otherPenaltyAmount,
        String totalAmount,
        String minorHeadCode,
        int linkedDeductionCount,
        String allocatedAmount,
        String unallocatedBalance
    ) {
        public TdsChallanDto(
            UUID id,
            String quarter,
            String assessmentYear,
            String sectionCode,
            String bsrCode,
            String challanSerialNo,
            LocalDate depositDate,
            LocalDate tenderDate,
            String tdsAmount,
            String surchargeAmount,
            String cessAmount,
            String interestAmount,
            String feeSec234eAmount,
            String otherPenaltyAmount,
            String totalAmount,
            String minorHeadCode,
            int linkedDeductionCount
        ) {
            this(
                id,
                quarter,
                assessmentYear,
                sectionCode,
                bsrCode,
                challanSerialNo,
                depositDate,
                tenderDate,
                tdsAmount,
                surchargeAmount,
                cessAmount,
                interestAmount,
                feeSec234eAmount,
                otherPenaltyAmount,
                totalAmount,
                minorHeadCode,
                linkedDeductionCount,
                "0.00",
                tdsAmount
            );
        }
    }

    public record MapChallanDeductionsRequest(
        List<UUID> deductionIds,
        Boolean replaceExisting
    ) {
    }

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
        String grossAmount,
        String grossCreditedAmount,
        String tdsRatePct,
        String appliedRatePct,
        String tdsAmount,
        String totalTaxDeducted,
        UUID challanId,
        String challanSerialNo,
        String deductionReasonCode,
        boolean isTcs
    ) {
        public TdsDeductionRowDto(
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
            String grossAmount,
            String grossCreditedAmount,
            String tdsRatePct,
            String appliedRatePct,
            String tdsAmount,
            String totalTaxDeducted,
            UUID challanId,
            String challanSerialNo
        ) {
            this(
                id,
                voucherId,
                voucherNumber,
                deductionDate,
                sectionCode,
                paymentCode,
                partyLedgerId,
                deducteeName,
                deducteePan,
                deducteePanMasked,
                hasValidPan,
                higherRate206aaApplied,
                isNoPanHigherRate,
                lowerCertNumber,
                grossAmount,
                grossCreditedAmount,
                tdsRatePct,
                appliedRatePct,
                tdsAmount,
                totalTaxDeducted,
                challanId,
                challanSerialNo,
                null,
                false
            );
        }
    }

    public record TdsForm26qReportDto(
        String quarter,
        UUID fiscalYearId,
        String assessmentYear,
        List<TdsDeductionRowDto> deductions,
        List<TdsChallanDto> challans,
        String totalGrossAmount,
        String totalTdsDeducted,
        String totalTdsDeposited,
        String unpaidTdsAmount
    ) {
    }

    public record TdsFvuValidationErrorDto(
        String code,
        String field,
        UUID voucherId,
        String voucherNumber,
        String message
    ) {
    }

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
    }

    public record TdsExportFvuRequest(
        String quarter,
        UUID fiscalYearId,
        String formType,
        String fileFormat
    ) {
        public TdsExportFvuRequest(String quarter, UUID fiscalYearId) {
            this(quarter, fiscalYearId, "26Q", "FVU");
        }
    }

    // -------------------------------------------------------------------------
    // 7. Immutable MCA Rule 3(1) Edit Log (`Alt+Q` & 18-Entity Explorer)
    // -------------------------------------------------------------------------

    public record EditLogChangedFieldDto(
        String fieldPath,
        Object beforeValue,
        Object afterValue
    ) {
    }

    public record EditLogVersionDto(
        UUID id,
        String entityType,
        UUID entityId,
        long versionNo,
        long masterId,
        long alterId,
        String operation,
        UUID actorPrincipalId,
        String actorUsername,
        Instant occurredAt,
        String voucherNumberSnapshot,
        LocalDate voucherDateSnapshot,
        Object canonicalSnapshot,
        List<EditLogChangedFieldDto> changedFields,
        String snapshotSha256Hex
    ) {
    }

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

    public record EditLogExplorerResponseDto(
        UUID companyId,
        int totalReturned,
        boolean hasMore,
        String nextCursor,
        List<EditLogExplorerItemDto> items
    ) {
    }
}
