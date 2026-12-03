package com.raster.moneycraft.print.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Request & response contracts for persistent Company Print Configuration (V015) and
 * Brand Identity v0.2.0 deterministic server-side PDF rendering
 * (Tax Invoices / Purchase Orders / Vouchers and Financial / Analytical / Inventory Statements).
 */
public final class PrintDtos {

    private PrintDtos() {
    }

    public record PrintConfigDto(
        UUID companyId,
        String paperSize,
        String orientation,
        int defaultCopies,
        String invoiceTitle,
        String purchaseOrderTitle,
        String accentColorHex,
        String watermarkText,
        String companyLogoDataUri,
        boolean showCompanyLogo,
        boolean showBankDetails,
        boolean showHsnSummary,
        boolean showAmountInWords,
        boolean showSignedQr,
        boolean showGstinPan,
        boolean showNarration,
        String bankDetailsOverride,
        String termsAndConditions,
        String declarationText,
        String authorizedSignatoryLabel,
        String footerNote,
        long versionNo,
        UUID updatedBy,
        OffsetDateTime updatedAt
    ) {
    }

    public record UpdatePrintConfigRequest(
        String paperSize,
        String orientation,
        Integer defaultCopies,
        String invoiceTitle,
        String purchaseOrderTitle,
        String accentColorHex,
        String watermarkText,
        String companyLogoDataUri,
        Boolean showCompanyLogo,
        Boolean showBankDetails,
        Boolean showHsnSummary,
        Boolean showAmountInWords,
        Boolean showSignedQr,
        Boolean showGstinPan,
        Boolean showNarration,
        String bankDetailsOverride,
        String termsAndConditions,
        String declarationText,
        String authorizedSignatoryLabel,
        String footerNote,
        Long versionNo
    ) {
    }

    public record VoucherPrintRequest(
        String title,
        Boolean showNarration,
        Boolean showBillAllocations,
        Boolean showInventoryDetails,
        String copiesLabel,
        Boolean duplicateWatermark,
        String paperSize,
        String orientation
    ) {
        public VoucherPrintRequest(
            String title,
            Boolean showNarration,
            Boolean showBillAllocations,
            Boolean showInventoryDetails,
            String copiesLabel
        ) {
            this(title, showNarration, showBillAllocations, showInventoryDetails, copiesLabel, false, null, null);
        }
    }

    public record ReportPrintRequest(
        LocalDate fromDate,
        LocalDate toDate,
        LocalDate asOfDate,
        LocalDate comparativeAsOfDate,
        String format,
        String type,
        String entityFormat,
        String roundingScale,
        Boolean includeOptional,
        UUID stockGroupId,
        String valuationMethodOverride,
        Boolean includePostDated,
        UUID groupId,
        UUID ledgerId,
        UUID costCategoryId,
        UUID costCentreId,
        UUID stockItemId,
        String bookType,
        Boolean columnar,
        String ageingBy,
        String buckets,
        String view,
        Boolean duplicateWatermark,
        String paperSize,
        String orientation,
        UUID gstRegistrationId,
        String returnPeriod,
        UUID fiscalYearId,
        String quarter,
        String entityType,
        UUID entityId,
        String sections,
        String tolerance,
        String operation
    ) {
        public ReportPrintRequest(
            LocalDate fromDate,
            LocalDate toDate,
            LocalDate asOfDate,
            LocalDate comparativeAsOfDate,
            String format,
            String type,
            String entityFormat,
            String roundingScale,
            Boolean includeOptional,
            UUID stockGroupId,
            String valuationMethodOverride,
            Boolean includePostDated,
            UUID groupId,
            UUID ledgerId,
            UUID costCategoryId,
            UUID costCentreId,
            UUID stockItemId,
            String bookType,
            Boolean columnar,
            String ageingBy,
            String buckets,
            String view,
            Boolean duplicateWatermark,
            String paperSize,
            String orientation,
            UUID gstRegistrationId,
            String returnPeriod,
            UUID fiscalYearId,
            String quarter,
            String entityType,
            UUID entityId
        ) {
            this(
                fromDate,
                toDate,
                asOfDate,
                comparativeAsOfDate,
                format,
                type,
                entityFormat,
                roundingScale,
                includeOptional,
                stockGroupId,
                valuationMethodOverride,
                includePostDated,
                groupId,
                ledgerId,
                costCategoryId,
                costCentreId,
                stockItemId,
                bookType,
                columnar,
                ageingBy,
                buckets,
                view,
                duplicateWatermark,
                paperSize,
                orientation,
                gstRegistrationId,
                returnPeriod,
                fiscalYearId,
                quarter,
                entityType,
                entityId,
                null,
                null,
                null
            );
        }

        public ReportPrintRequest(
            LocalDate fromDate,
            LocalDate toDate,
            LocalDate asOfDate,
            LocalDate comparativeAsOfDate,
            String format,
            String type,
            String entityFormat,
            String roundingScale,
            Boolean includeOptional,
            UUID stockGroupId,
            String valuationMethodOverride,
            Boolean includePostDated,
            UUID groupId,
            UUID ledgerId,
            UUID costCategoryId,
            UUID costCentreId,
            UUID stockItemId,
            String bookType,
            Boolean columnar,
            String ageingBy,
            String buckets,
            String view,
            Boolean duplicateWatermark,
            String paperSize,
            String orientation
        ) {
            this(
                fromDate,
                toDate,
                asOfDate,
                comparativeAsOfDate,
                format,
                type,
                entityFormat,
                roundingScale,
                includeOptional,
                stockGroupId,
                valuationMethodOverride,
                includePostDated,
                groupId,
                ledgerId,
                costCategoryId,
                costCentreId,
                stockItemId,
                bookType,
                columnar,
                ageingBy,
                buckets,
                view,
                duplicateWatermark,
                paperSize,
                orientation,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
            );
        }

        public ReportPrintRequest(
            LocalDate fromDate,
            LocalDate toDate,
            LocalDate asOfDate,
            LocalDate comparativeAsOfDate,
            String format,
            String type,
            String entityFormat,
            String roundingScale,
            Boolean includeOptional,
            UUID stockGroupId,
            String valuationMethodOverride
        ) {
            this(
                fromDate,
                toDate,
                asOfDate,
                comparativeAsOfDate,
                format,
                type,
                entityFormat,
                roundingScale,
                includeOptional,
                stockGroupId,
                valuationMethodOverride,
                Boolean.FALSE,
                null,
                null,
                null,
                null,
                null,
                null,
                Boolean.FALSE,
                null,
                null,
                null,
                Boolean.FALSE,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
            );
        }
    }
}
