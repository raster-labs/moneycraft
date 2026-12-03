package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Typed live GST Tax Analysis &amp; Autofill preview response matching server
 * {@code StatutoryDtos.GstComputePreviewResponse}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GstComputePreviewDto(
    String supplyNature,
    String detailedSupplyNature,
    String companyStateCode,
    String placeOfSupplyState,
    List<LineBreakup> lineBreakups,
    List<SlabTotal> slabTotals,
    BigDecimal totalAssessableValue,
    BigDecimal totalCgst,
    BigDecimal totalSgst,
    BigDecimal totalIgst,
    BigDecimal totalCess,
    BigDecimal totalTax,
    List<SuggestedTaxLine> suggestedTaxLines
) {
    public GstComputePreviewDto {
        lineBreakups = lineBreakups == null ? List.of() : List.copyOf(lineBreakups);
        slabTotals = slabTotals == null ? List.of() : List.copyOf(slabTotals);
        suggestedTaxLines = suggestedTaxLines == null ? List.of() : List.copyOf(suggestedTaxLines);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LineBreakup(
        int lineNo,
        String description,
        String hsnSacCode,
        String uqcCode,
        BigDecimal billedQty,
        String rateSourceLevel,
        BigDecimal gstRatePct,
        BigDecimal cessRatePct,
        BigDecimal commercialTaxableValue,
        BigDecimal apportionedExpenseValue,
        BigDecimal declaredMrp,
        BigDecimal deemedMrpTaxableValue,
        boolean isDeemedMrpValuation,
        BigDecimal assessableValue,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal sgstUtgstAmount,
        BigDecimal igstAmount,
        BigDecimal cessAmount,
        BigDecimal totalTaxAmount,
        BigDecimal cessPerUnit
    ) {
        public LineBreakup(
            int lineNo,
            String description,
            String hsnSacCode,
            String uqcCode,
            BigDecimal billedQty,
            String rateSourceLevel,
            BigDecimal gstRatePct,
            BigDecimal cessRatePct,
            BigDecimal commercialTaxableValue,
            BigDecimal apportionedExpenseValue,
            BigDecimal declaredMrp,
            BigDecimal deemedMrpTaxableValue,
            boolean isDeemedMrpValuation,
            BigDecimal assessableValue,
            BigDecimal cgstAmount,
            BigDecimal sgstAmount,
            BigDecimal sgstUtgstAmount,
            BigDecimal igstAmount,
            BigDecimal cessAmount,
            BigDecimal totalTaxAmount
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
                BigDecimal.ZERO
            );
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SlabTotal(
        BigDecimal gstRatePct,
        BigDecimal assessableValue,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal sgstUtgstAmount,
        BigDecimal igstAmount,
        BigDecimal cessAmount,
        BigDecimal totalTaxAmount
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SuggestedTaxLine(
        String dutyHead,
        UUID ledgerId,
        String ledgerName,
        String side,
        BigDecimal ratePct,
        BigDecimal amount
    ) {
    }
}
