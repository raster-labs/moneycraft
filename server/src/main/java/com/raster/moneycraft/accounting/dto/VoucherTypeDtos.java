package com.raster.moneycraft.accounting.dto;

import java.util.UUID;

/**
 * TallyPrime 7.2 24 predefined and custom Voucher Type master & Number Series wire contracts.
 */
public final class VoucherTypeDtos {

    private VoucherTypeDtos() {
    }

    public record VoucherTypeResponse(
        UUID id,
        UUID companyId,
        String name,
        String abbreviation,
        UUID parentVoucherTypeId,
        String parentVoucherType,
        String category,
        boolean postsAccountingEntries,
        boolean movesInventory,
        String defaultEntryMode,
        String numberingMethod,
        String approvalPolicy,
        boolean preventDuplicates,
        boolean useEffectiveDates,
        boolean allowZeroValued,
        boolean isOptionalByDefault,
        boolean allowNarrationPerLedger,
        boolean printAfterSave,
        boolean isManufacturingJournal,
        String shortcutKey,
        boolean isSystemType,
        boolean active,
        long masterSeqId,
        long alterId,
        long versionNo
    ) {
    }

    public record CreateOrUpdateVoucherTypeRequest(
        String name,
        String abbreviation,
        UUID parentVoucherTypeId,
        String parentVoucherType,
        String category,
        Boolean postsAccountingEntries,
        Boolean movesInventory,
        String defaultEntryMode,
        String numberingMethod,
        String approvalPolicy,
        Boolean preventDuplicates,
        Boolean useEffectiveDates,
        Boolean allowZeroValued,
        Boolean isOptionalByDefault,
        Boolean allowNarrationPerLedger,
        Boolean printAfterSave,
        Boolean isManufacturingJournal,
        String shortcutKey,
        Boolean active,
        Long versionNo
    ) {

        /**
         * Backward-compatible constructor for callers using the original 17-field shape.
         */
        public CreateOrUpdateVoucherTypeRequest(
            String name,
            String abbreviation,
            UUID parentVoucherTypeId,
            String parentVoucherType,
            String category,
            Boolean postsAccountingEntries,
            Boolean movesInventory,
            String defaultEntryMode,
            String numberingMethod,
            String approvalPolicy,
            Boolean preventDuplicates,
            Boolean allowZeroValued,
            Boolean isOptionalByDefault,
            Boolean printAfterSave,
            String shortcutKey,
            Boolean active,
            Long versionNo
        ) {
            this(
                name,
                abbreviation,
                parentVoucherTypeId,
                parentVoucherType,
                category,
                postsAccountingEntries,
                movesInventory,
                defaultEntryMode,
                numberingMethod,
                approvalPolicy,
                preventDuplicates,
                null,
                allowZeroValued,
                isOptionalByDefault,
                null,
                printAfterSave,
                null,
                shortcutKey,
                active,
                versionNo
            );
        }
    }

    public record NumberSeriesResponse(
        UUID id,
        UUID companyId,
        UUID voucherTypeId,
        UUID fiscalYearId,
        UUID gstRegistrationId,
        String seriesName,
        String prefix,
        String suffix,
        long startingNumber,
        long nextNumber,
        int minWidth,
        boolean prefillWithZero,
        String restartPeriodicity,
        String previewExample,
        long versionNo
    ) {
    }

    public record UpsertNumberSeriesRequest(
        UUID fiscalYearId,
        UUID gstRegistrationId,
        String seriesName,
        String prefix,
        String suffix,
        Long startingNumber,
        Integer minWidth,
        Boolean prefillWithZero,
        String restartPeriodicity,
        Long versionNo
    ) {
    }
}
