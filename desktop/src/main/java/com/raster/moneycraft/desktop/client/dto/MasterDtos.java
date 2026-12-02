package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Strongly-typed Wave 2 canonical request and response wire DTOs for all 14 Accounting, Inventory,
 * and Statutory Master domains plus MCA Rule 3(1) Edit Log versions (GAP-W2-SWG-001, GAP-W2-SWG-009).
 *
 * <p>Every monetary amount, tax rate, and stock quantity is represented via exact {@link BigDecimal}
 * (serialized by {@code DesktopJcsCanonicalizer} as plain decimal strings) — zero {@code float}/{@code double}.
 */
public final class MasterDtos {

    private MasterDtos() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BankDetailsDto(
        String accountHolder,
        String accountNumber,
        String ifscCode,
        String bankName,
        String branch,
        String upiId
    ) {
    }

    // -------------------------------------------------------------------------
    // 1. Account Groups
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AccountGroupDto(
        UUID id,
        UUID companyId,
        String name,
        String aliasCode,
        UUID parentGroupId,
        String parentGroupName,
        String nature,
        boolean affectsGrossProfit,
        boolean behavesLikeSubledger,
        boolean netDebitCreditForReporting,
        boolean usedForCalculation,
        String methodToAllocatePurchase,
        String scheduleIiiLineCode,
        BigDecimal defaultGstRatePct,
        String defaultHsnSacCode,
        int depthLevel,
        boolean isSystemGroup,
        int sortOrder,
        long masterSeqId,
        long alterId,
        long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertAccountGroupCommand(
        String name,
        String aliasCode,
        UUID parentGroupId,
        String nature,
        Boolean affectsGrossProfit,
        Boolean behavesLikeSubledger,
        Boolean netDebitCreditForReporting,
        Boolean usedForCalculation,
        String methodToAllocatePurchase,
        String scheduleIiiLineCode,
        BigDecimal defaultGstRatePct,
        String defaultHsnSacCode,
        Integer sortOrder,
        Long versionNo
    ) {
    }

    // -------------------------------------------------------------------------
    // 2. Currencies & Forex Rates
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CurrencyDto(
        UUID id,
        UUID companyId,
        String isoCode,
        String symbol,
        String formalName,
        int decimalPlaces,
        String decimalSymbol,
        boolean showAmountInMillions,
        boolean suffixSymbolToAmount,
        boolean addSpaceBetweenAmountAndSymbol,
        boolean isBaseCurrency,
        boolean active,
        long masterSeqId,
        long alterId,
        long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertCurrencyCommand(
        String isoCode,
        String symbol,
        String formalName,
        Integer decimalPlaces,
        String decimalSymbol,
        Boolean showAmountInMillions,
        Boolean suffixSymbolToAmount,
        Boolean addSpaceBetweenAmountAndSymbol,
        Boolean active,
        Long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ForexRateDto(
        UUID id,
        UUID companyId,
        UUID currencyId,
        String isoCode,
        LocalDate effectiveDate,
        BigDecimal standardRate,
        BigDecimal sellingRate,
        BigDecimal buyingRate,
        long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertForexRateCommand(
        LocalDate effectiveDate,
        BigDecimal standardRate,
        BigDecimal sellingRate,
        BigDecimal buyingRate
    ) {
    }

    // -------------------------------------------------------------------------
    // 3. Cost Categories & Cost Centres
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CostCategoryDto(
        UUID id,
        UUID companyId,
        String name,
        boolean allocateRevenueItems,
        boolean allocateNonRevenueItems,
        boolean isPrimaryCategory,
        boolean active,
        long masterSeqId,
        long alterId,
        long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertCostCategoryCommand(
        String name,
        Boolean allocateRevenueItems,
        Boolean allocateNonRevenueItems,
        Boolean active,
        Long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CostCentreDto(
        UUID id,
        UUID companyId,
        UUID categoryId,
        String categoryName,
        UUID parentCostCentreId,
        String parentCostCentreName,
        String name,
        String aliasCode,
        int depthLevel,
        boolean active,
        long masterSeqId,
        long alterId,
        long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertCostCentreCommand(
        UUID categoryId,
        UUID parentCostCentreId,
        String name,
        String aliasCode,
        Boolean active,
        Long versionNo
    ) {
    }

    // -------------------------------------------------------------------------
    // 4. Voucher Types & Number Series
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record VoucherTypeDto(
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

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertVoucherTypeCommand(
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
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record NumberSeriesDto(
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

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertNumberSeriesCommand(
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

    // -------------------------------------------------------------------------
    // 5. Inventory Masters (UOM, Godown, Stock Group, Stock Category, Stock Item, Price List, BOM)
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UomDto(
        UUID id,
        UUID companyId,
        String uomType,
        String symbol,
        String formalName,
        String gstUqcCode,
        int decimalPlaces,
        UUID firstUomId,
        String firstUomSymbol,
        BigDecimal conversionFactor,
        UUID secondUomId,
        String secondUomSymbol,
        boolean active,
        long masterSeqId,
        long alterId,
        long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertUomCommand(
        String uomType,
        String symbol,
        String formalName,
        String gstUqcCode,
        Integer decimalPlaces,
        UUID firstUomId,
        BigDecimal conversionFactor,
        UUID secondUomId,
        Boolean active,
        Long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GodownDto(
        UUID id,
        UUID companyId,
        String name,
        String aliasCode,
        UUID parentGodownId,
        String parentGodownName,
        String address,
        Boolean allowStorageOfMaterials,
        boolean ourStockWithThirdParty,
        boolean thirdPartyStockWithUs,
        String treePath,
        int depthLevel,
        boolean isSystemGodown,
        boolean active,
        long masterSeqId,
        long alterId,
        long versionNo
    ) {
        public GodownDto {
            if (allowStorageOfMaterials == null) {
                allowStorageOfMaterials = Boolean.TRUE;
            }
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertGodownCommand(
        String name,
        String aliasCode,
        UUID parentGodownId,
        String address,
        Boolean allowStorageOfMaterials,
        Boolean ourStockWithThirdParty,
        Boolean thirdPartyStockWithUs,
        Boolean active,
        Long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockGroupDto(
        UUID id,
        UUID companyId,
        String name,
        String aliasCode,
        UUID parentStockGroupId,
        String parentStockGroupName,
        boolean shouldQuantitiesOfItemsBeAdded,
        String hsnSacCode,
        BigDecimal gstRatePct,
        BigDecimal cessRatePct,
        String treePath,
        int depthLevel,
        boolean active,
        long masterSeqId,
        long alterId,
        long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertStockGroupCommand(
        String name,
        String aliasCode,
        UUID parentStockGroupId,
        Boolean shouldQuantitiesOfItemsBeAdded,
        String hsnSacCode,
        BigDecimal gstRatePct,
        BigDecimal cessRatePct,
        Boolean active,
        Long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockCategoryDto(
        UUID id,
        UUID companyId,
        String name,
        String aliasCode,
        UUID parentStockCategoryId,
        String parentStockCategoryName,
        String treePath,
        int depthLevel,
        boolean active,
        long masterSeqId,
        long alterId,
        long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertStockCategoryCommand(
        String name,
        String aliasCode,
        UUID parentStockCategoryId,
        Boolean active,
        Long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StockItemDto(
        UUID id,
        UUID companyId,
        String name,
        String aliasCode,
        String partNo,
        String description,
        UUID stockGroupId,
        String stockGroupName,
        UUID stockCategoryId,
        String stockCategoryName,
        UUID baseUomId,
        String baseUomSymbol,
        int baseUomDecimals,
        UUID alternateUomId,
        String alternateUomSymbol,
        BigDecimal conversionNumerator,
        BigDecimal conversionDenominator,
        boolean maintainInBatches,
        boolean trackDateOfMfg,
        boolean useExpiryDates,
        String costingMethod,
        String marketValuationMethod,
        BigDecimal standardCost,
        BigDecimal standardSellingPrice,
        BigDecimal openingQty,
        BigDecimal openingRate,
        BigDecimal openingValue,
        UUID openingGodownId,
        String openingBatchName,
        LocalDate openingMfgDate,
        LocalDate openingExpiryDate,
        String gstApplicability,
        String gstSupplyType,
        String hsnSacCode,
        BigDecimal gstRatePct,
        BigDecimal cessRatePct,
        BigDecimal cessPerUnit,
        boolean isTobaccoMrpItem,
        BigDecimal mrpPerUnit,
        UUID defaultSalesLedgerId,
        UUID defaultPurchaseLedgerId,
        boolean active,
        long masterSeqId,
        long alterId,
        long versionNo,
        BigDecimal nrvUnitPrice
    ) {
        public StockItemDto(
            UUID id,
            UUID companyId,
            String name,
            String aliasCode,
            String partNo,
            String description,
            UUID stockGroupId,
            String stockGroupName,
            UUID stockCategoryId,
            String stockCategoryName,
            UUID baseUomId,
            String baseUomSymbol,
            int baseUomDecimals,
            UUID alternateUomId,
            String alternateUomSymbol,
            BigDecimal conversionNumerator,
            BigDecimal conversionDenominator,
            boolean maintainInBatches,
            boolean trackDateOfMfg,
            boolean useExpiryDates,
            String costingMethod,
            String marketValuationMethod,
            BigDecimal standardCost,
            BigDecimal standardSellingPrice,
            BigDecimal openingQty,
            BigDecimal openingRate,
            BigDecimal openingValue,
            UUID openingGodownId,
            String openingBatchName,
            LocalDate openingMfgDate,
            LocalDate openingExpiryDate,
            String gstApplicability,
            String gstSupplyType,
            String hsnSacCode,
            BigDecimal gstRatePct,
            BigDecimal cessRatePct,
            BigDecimal cessPerUnit,
            boolean isTobaccoMrpItem,
            BigDecimal mrpPerUnit,
            UUID defaultSalesLedgerId,
            UUID defaultPurchaseLedgerId,
            boolean active,
            long masterSeqId,
            long alterId,
            long versionNo
        ) {
            this(
                id, companyId, name, aliasCode, partNo, description, stockGroupId, stockGroupName,
                stockCategoryId, stockCategoryName, baseUomId, baseUomSymbol, baseUomDecimals,
                alternateUomId, alternateUomSymbol, conversionNumerator, conversionDenominator,
                maintainInBatches, trackDateOfMfg, useExpiryDates, costingMethod, marketValuationMethod,
                standardCost, standardSellingPrice, openingQty, openingRate, openingValue,
                openingGodownId, openingBatchName, openingMfgDate, openingExpiryDate,
                gstApplicability, gstSupplyType, hsnSacCode, gstRatePct, cessRatePct, cessPerUnit,
                isTobaccoMrpItem, mrpPerUnit, defaultSalesLedgerId, defaultPurchaseLedgerId,
                active, masterSeqId, alterId, versionNo, null
            );
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertStockItemCommand(
        String name,
        String aliasCode,
        String partNo,
        String description,
        UUID stockGroupId,
        UUID stockCategoryId,
        UUID baseUomId,
        UUID alternateUomId,
        BigDecimal conversionNumerator,
        BigDecimal conversionDenominator,
        Boolean maintainInBatches,
        Boolean trackDateOfMfg,
        Boolean useExpiryDates,
        String costingMethod,
        String marketValuationMethod,
        BigDecimal standardCost,
        BigDecimal standardSellingPrice,
        BigDecimal openingQty,
        BigDecimal openingRate,
        BigDecimal openingValue,
        UUID openingGodownId,
        String openingBatchName,
        LocalDate openingMfgDate,
        LocalDate openingExpiryDate,
        String gstApplicability,
        String gstSupplyType,
        String hsnSacCode,
        BigDecimal gstRatePct,
        BigDecimal cessRatePct,
        BigDecimal cessPerUnit,
        Boolean isTobaccoMrpItem,
        BigDecimal mrpPerUnit,
        UUID defaultSalesLedgerId,
        UUID defaultPurchaseLedgerId,
        Boolean active,
        Long versionNo,
        BigDecimal nrvUnitPrice
    ) {
        public UpsertStockItemCommand(
            String name,
            String aliasCode,
            String partNo,
            String description,
            UUID stockGroupId,
            UUID stockCategoryId,
            UUID baseUomId,
            UUID alternateUomId,
            BigDecimal conversionNumerator,
            BigDecimal conversionDenominator,
            Boolean maintainInBatches,
            Boolean trackDateOfMfg,
            Boolean useExpiryDates,
            String costingMethod,
            String marketValuationMethod,
            BigDecimal standardCost,
            BigDecimal standardSellingPrice,
            BigDecimal openingQty,
            BigDecimal openingRate,
            BigDecimal openingValue,
            UUID openingGodownId,
            String openingBatchName,
            LocalDate openingMfgDate,
            LocalDate openingExpiryDate,
            String gstApplicability,
            String gstSupplyType,
            String hsnSacCode,
            BigDecimal gstRatePct,
            BigDecimal cessRatePct,
            BigDecimal cessPerUnit,
            Boolean isTobaccoMrpItem,
            BigDecimal mrpPerUnit,
            UUID defaultSalesLedgerId,
            UUID defaultPurchaseLedgerId,
            Boolean active,
            Long versionNo
        ) {
            this(
                name, aliasCode, partNo, description, stockGroupId, stockCategoryId,
                baseUomId, alternateUomId, conversionNumerator, conversionDenominator,
                maintainInBatches, trackDateOfMfg, useExpiryDates, costingMethod,
                marketValuationMethod, standardCost, standardSellingPrice,
                openingQty, openingRate, openingValue, openingGodownId, openingBatchName,
                openingMfgDate, openingExpiryDate, gstApplicability, gstSupplyType,
                hsnSacCode, gstRatePct, cessRatePct, cessPerUnit, isTobaccoMrpItem,
                mrpPerUnit, defaultSalesLedgerId, defaultPurchaseLedgerId, active, versionNo,
                null
            );
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PriceTierDto(
        UUID id,
        UUID stockItemId,
        String stockItemName,
        BigDecimal fromQty,
        BigDecimal lessThanQty,
        BigDecimal rate,
        BigDecimal discountPct
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PriceListDto(
        UUID id,
        UUID companyId,
        String priceLevelName,
        @JsonAlias("applicableFrom") LocalDate effectiveFrom,
        String currencyCode,
        List<PriceTierDto> tiers,
        boolean active,
        long masterSeqId,
        long alterId,
        long versionNo
    ) {
        public PriceListDto {
            tiers = tiers == null ? List.of() : List.copyOf(tiers);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertPriceListCommand(
        String priceLevelName,
        LocalDate effectiveFrom,
        String currencyCode,
        List<PriceTierDto> tiers,
        Boolean active,
        Long versionNo
    ) {
        public UpsertPriceListCommand {
            tiers = tiers == null ? List.of() : List.copyOf(tiers);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PriceLookupDto(
        UUID priceListId,
        String priceLevelName,
        LocalDate effectiveFrom,
        UUID stockItemId,
        String currencyCode,
        BigDecimal rate,
        BigDecimal discountPct
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BomComponentDto(
        Integer lineNo,
        UUID componentItemId,
        UUID stockItemId,
        String componentItemName,
        String stockItemName,
        String componentType,
        UUID godownId,
        UUID uomId,
        BigDecimal quantity,
        BigDecimal costAllocationPct
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BomAdditionalCostRuleDto(
        UUID ledgerId,
        String ledgerName,
        String description,
        String calculationBasis,
        BigDecimal rateOrAmount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BomDto(
        UUID id,
        UUID companyId,
        UUID stockItemId,
        String stockItemName,
        String bomName,
        BigDecimal unitOfManufacture,
        List<BomAdditionalCostRuleDto> additionalCostRules,
        List<BomComponentDto> components,
        boolean active,
        long masterSeqId,
        long alterId,
        long versionNo
    ) {
        public BomDto {
            additionalCostRules = additionalCostRules == null ? List.of() : List.copyOf(additionalCostRules);
            components = components == null ? List.of() : List.copyOf(components);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertBomCommand(
        UUID stockItemId,
        String bomName,
        BigDecimal unitOfManufacture,
        List<BomAdditionalCostRuleDto> additionalCostRules,
        List<BomComponentDto> components,
        Boolean active,
        Long versionNo
    ) {
        public UpsertBomCommand {
            additionalCostRules = additionalCostRules == null ? List.of() : List.copyOf(additionalCostRules);
            components = components == null ? List.of() : List.copyOf(components);
        }
    }

    // -------------------------------------------------------------------------
    // 6. Statutory Masters (Multi-GSTIN Registration & TDS Nature of Payment)
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        @JsonAlias("gstr1Periodicity") String periodicity,
        @JsonAlias("eInvoiceApplicable") boolean einvoiceApplicable,
        @JsonAlias("eInvoiceEffectiveFrom") LocalDate einvoiceApplicableFrom,
        String einvoiceBillFromPlace,
        @JsonAlias("eWayBillApplicable") boolean ewayBillApplicable,
        LocalDate ewayBillApplicableFrom,
        @JsonAlias("eWayBillThreshold") BigDecimal ewayBillThresholdOverride,
        BigDecimal defaultGstRatePct,
        String defaultHsnSacCode,
        @JsonAlias("lutBondNumber") String lutBondNo,
        LocalDate lutValidFrom,
        LocalDate lutValidTo,
        @JsonAlias("isPrimary") boolean isDefault,
        boolean active,
        long masterSeqId,
        long alterId,
        long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertGstRegistrationCommand(
        String registrationName,
        String stateCode,
        String stateName,
        String registrationType,
        String gstin,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        String periodicity,
        Boolean einvoiceApplicable,
        LocalDate einvoiceApplicableFrom,
        String einvoiceBillFromPlace,
        Boolean ewayBillApplicable,
        LocalDate ewayBillApplicableFrom,
        BigDecimal ewayBillThresholdOverride,
        BigDecimal defaultGstRatePct,
        String defaultHsnSacCode,
        String lutBondNo,
        LocalDate lutValidFrom,
        LocalDate lutValidTo,
        Boolean isDefault,
        Boolean active,
        Long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TdsNatureDto(
        UUID id,
        String sectionCode,
        String paymentCode,
        String name,
        String description,
        BigDecimal singleBillThreshold,
        BigDecimal annualAggregateThreshold,
        BigDecimal rateIndividualHufPct,
        BigDecimal rateOtherDeducteePct,
        BigDecimal noPanHigherRatePct,
        boolean isTcs,
        LocalDate effectiveFrom,
        boolean active,
        long masterSeqId,
        long alterId,
        long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertTdsNatureCommand(
        String sectionCode,
        String paymentCode,
        String name,
        String description,
        BigDecimal rateIndividualHufPct,
        BigDecimal rateOtherDeducteePct,
        BigDecimal noPanHigherRatePct,
        BigDecimal singleBillThreshold,
        BigDecimal annualAggregateThreshold,
        Boolean isTcs,
        LocalDate effectiveFrom,
        Boolean active,
        Long versionNo
    ) {
    }

    // -------------------------------------------------------------------------
    // 7. MCA Rule 3(1) Edit Log (`Alt+Q`)
    // -------------------------------------------------------------------------

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EditLogChangedFieldDto(
        String fieldPath,
        Object beforeValue,
        Object afterValue
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        @JsonAlias("voucherNumber") String voucherNumberSnapshot,
        LocalDate voucherDateSnapshot,
        Object canonicalSnapshot,
        List<EditLogChangedFieldDto> changedFields,
        String snapshotSha256Hex
    ) {
        public EditLogVersionDto {
            changedFields = changedFields == null ? List.of() : List.copyOf(changedFields);
        }
    }
}
