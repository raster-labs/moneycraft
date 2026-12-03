package com.raster.moneycraft.banking.service;

import com.raster.moneycraft.banking.dto.BankingDtos;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/**
 * CTS-2010 Indian cheque printing geometry presets and exact BigDecimal millimetre
 * validation matching V017 mc_cheque_print_config CHECK constraints (W7-SRV-006).
 */
public final class ChequePrintConfigPresets {

    public static final Set<String> ADMITTED_TEMPLATES = Set.of(
        "CTS_2010_STANDARD",
        "HDFC_CTS_2010",
        "ICICI_CTS_2010",
        "SBI_CTS_2010",
        "AXIS_CTS_2010",
        "CUSTOM"
    );

    private static final BigDecimal MAX_DIMENSION_MM = new BigDecimal("300.00");
    private static final BigDecimal MAX_DATE_SPACING_MM = new BigDecimal("30.00");
    private static final BigDecimal MIN_FONT_PT = new BigDecimal("6.00");
    private static final BigDecimal MAX_FONT_PT = new BigDecimal("24.00");

    private static final Map<String, ValidatedChequeGeometry> PRESETS = buildPresets();

    private ChequePrintConfigPresets() {
    }

    public static List<BankingDtos.ChequePrintConfigDto> listPresetCatalog() {
        return PRESETS.values().stream()
            .map(g -> g.toDto(null, null, g.templateCode(), 1L, null, null))
            .toList();
    }

    public static ValidatedChequeGeometry defaultPreset(String templateCode) {
        String key = (templateCode == null || templateCode.isBlank())
            ? "CTS_2010_STANDARD"
            : templateCode.trim().toUpperCase(Locale.ROOT);
        return PRESETS.getOrDefault(key, PRESETS.get("CTS_2010_STANDARD"));
    }

    public static ValidatedChequeGeometry validateAndMerge(
        BankingDtos.UpsertChequePrintConfigRequest req,
        ValidatedChequeGeometry fallback
    ) {
        String templateCode = (req != null && req.templateCode() != null && !req.templateCode().isBlank())
            ? req.templateCode().trim().toUpperCase(Locale.ROOT)
            : (fallback != null ? fallback.templateCode() : "CTS_2010_STANDARD");

        if (!ADMITTED_TEMPLATES.contains(templateCode)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-CHEQUE-GEOMETRY-INVALID",
                "Unsupported Cheque Print Template",
                "templateCode must be one of " + ADMITTED_TEMPLATES + "."
            );
        }

        // If switching to a named bank preset and no explicit dimensions supplied, seed from that preset
        ValidatedChequeGeometry base = (fallback != null && templateCode.equals(fallback.templateCode()))
            ? fallback
            : ("CUSTOM".equals(templateCode) && fallback != null ? fallback : defaultPreset(templateCode));

        if (req == null) {
            return base;
        }

        BigDecimal widthMm = parseMm(req.widthMm(), base.widthMm(), "widthMm");
        BigDecimal heightMm = parseMm(req.heightMm(), base.heightMm(), "heightMm");
        if (widthMm.signum() <= 0 || widthMm.compareTo(MAX_DIMENSION_MM) > 0) {
            throw geometryInvalid("widthMm must be > 0 and <= 300 mm.");
        }
        if (heightMm.signum() <= 0 || heightMm.compareTo(MAX_DIMENSION_MM) > 0) {
            throw geometryInvalid("heightMm must be > 0 and <= 300 mm.");
        }

        BigDecimal payeeXMm = parseMm(req.payeeXMm(), base.payeeXMm(), "payeeXMm");
        BigDecimal payeeYMm = parseMm(req.payeeYMm(), base.payeeYMm(), "payeeYMm");
        BigDecimal dateXMm = parseMm(req.dateXMm(), base.dateXMm(), "dateXMm");
        BigDecimal dateYMm = parseMm(req.dateYMm(), base.dateYMm(), "dateYMm");
        BigDecimal dateBoxSpacingMm = parseMm(req.dateBoxSpacingMm(), base.dateBoxSpacingMm(), "dateBoxSpacingMm");
        BigDecimal amountWordsXMm = parseMm(req.amountWordsXMm(), base.amountWordsXMm(), "amountWordsXMm");
        BigDecimal amountWordsYMm = parseMm(req.amountWordsYMm(), base.amountWordsYMm(), "amountWordsYMm");
        BigDecimal amountWordsLine2YMm = parseMm(
            req.amountWordsLine2YMm(), base.amountWordsLine2YMm(), "amountWordsLine2YMm"
        );
        BigDecimal amountFiguresXMm = parseMm(req.amountFiguresXMm(), base.amountFiguresXMm(), "amountFiguresXMm");
        BigDecimal amountFiguresYMm = parseMm(req.amountFiguresYMm(), base.amountFiguresYMm(), "amountFiguresYMm");
        BigDecimal fontSizePt = parseMm(req.fontSizePt(), base.fontSizePt(), "fontSizePt");

        assertCoordInBounds(payeeXMm, widthMm, "payeeXMm");
        assertCoordInBounds(payeeYMm, heightMm, "payeeYMm");
        assertCoordInBounds(dateXMm, widthMm, "dateXMm");
        assertCoordInBounds(dateYMm, heightMm, "dateYMm");
        if (dateBoxSpacingMm.signum() <= 0 || dateBoxSpacingMm.compareTo(MAX_DATE_SPACING_MM) > 0) {
            throw geometryInvalid("dateBoxSpacingMm must be > 0 and <= 30 mm.");
        }
        assertCoordInBounds(amountWordsXMm, widthMm, "amountWordsXMm");
        assertCoordInBounds(amountWordsYMm, heightMm, "amountWordsYMm");
        assertCoordInBounds(amountWordsLine2YMm, heightMm, "amountWordsLine2YMm");
        assertCoordInBounds(amountFiguresXMm, widthMm, "amountFiguresXMm");
        assertCoordInBounds(amountFiguresYMm, heightMm, "amountFiguresYMm");
        if (fontSizePt.compareTo(MIN_FONT_PT) < 0 || fontSizePt.compareTo(MAX_FONT_PT) > 0) {
            throw geometryInvalid("fontSizePt must be between 6 and 24 pt.");
        }

        boolean crossAccountPayee = req.crossAccountPayee() != null
            ? req.crossAccountPayee()
            : base.crossAccountPayee();
        String crossText = (req.crossText() != null && !req.crossText().isBlank())
            ? req.crossText().trim()
            : base.crossText();
        if (crossText.isEmpty() || crossText.length() > 64) {
            throw geometryInvalid("crossText must be 1..64 characters.");
        }
        boolean printCompanyName = req.printCompanyName() != null
            ? req.printCompanyName()
            : base.printCompanyName();
        String signatoryLabel = (req.signatoryLabel() != null && !req.signatoryLabel().isBlank())
            ? req.signatoryLabel().trim()
            : base.signatoryLabel();
        if (signatoryLabel.isEmpty() || signatoryLabel.length() > 120) {
            throw geometryInvalid("signatoryLabel must be 1..120 characters.");
        }

        return new ValidatedChequeGeometry(
            templateCode,
            widthMm,
            heightMm,
            crossAccountPayee,
            crossText,
            printCompanyName,
            signatoryLabel,
            payeeXMm,
            payeeYMm,
            dateXMm,
            dateYMm,
            dateBoxSpacingMm,
            amountWordsXMm,
            amountWordsYMm,
            amountWordsLine2YMm,
            amountFiguresXMm,
            amountFiguresYMm,
            fontSizePt
        );
    }

    private static BigDecimal parseMm(String raw, BigDecimal fallback, String field) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return ExactMoneyValidator.parseAndValidateBoundedDecimal(
                raw, 6, null, null, false, field
            );
        } catch (MoneyCraftException ex) {
            throw geometryInvalid("Invalid numeric millimetre value for '" + field + "': " + raw);
        }
    }

    private static void assertCoordInBounds(BigDecimal coord, BigDecimal limit, String field) {
        if (coord.signum() < 0 || coord.compareTo(limit) >= 0) {
            throw geometryInvalid(
                "Coordinate '" + field + "' (" + coord + " mm) must be >= 0 and strictly < " + limit + " mm."
            );
        }
    }

    private static MoneyCraftException geometryInvalid(String detail) {
        return new MoneyCraftException(
            HttpStatus.UNPROCESSABLE_ENTITY,
            "MC-BNK-CHEQUE-GEOMETRY-INVALID",
            "Invalid Cheque Printing Geometry",
            detail
        );
    }

    private static Map<String, ValidatedChequeGeometry> buildPresets() {
        Map<String, ValidatedChequeGeometry> m = new LinkedHashMap<>();
        m.put("CTS_2010_STANDARD", preset(
            "CTS_2010_STANDARD", "203.00", "93.00",
            "25.00", "23.00", "154.00", "10.00", "5.20",
            "32.00", "34.00", "43.00", "155.00", "42.00", "10.00"
        ));
        m.put("HDFC_CTS_2010", preset(
            "HDFC_CTS_2010", "203.00", "93.00",
            "24.00", "22.50", "155.00", "9.50", "5.10",
            "31.00", "33.50", "42.50", "156.00", "41.50", "10.00"
        ));
        m.put("ICICI_CTS_2010", preset(
            "ICICI_CTS_2010", "203.00", "93.00",
            "26.00", "23.50", "153.50", "10.50", "5.25",
            "33.00", "34.50", "43.50", "154.50", "42.50", "10.00"
        ));
        m.put("SBI_CTS_2010", preset(
            "SBI_CTS_2010", "203.00", "93.00",
            "23.00", "24.00", "154.00", "11.00", "5.20",
            "30.00", "35.00", "44.00", "156.00", "43.00", "10.00"
        ));
        m.put("AXIS_CTS_2010", preset(
            "AXIS_CTS_2010", "203.00", "93.00",
            "25.50", "22.00", "154.50", "10.00", "5.15",
            "32.50", "33.00", "42.00", "155.50", "41.00", "10.00"
        ));
        m.put("CUSTOM", preset(
            "CUSTOM", "203.00", "93.00",
            "25.00", "23.00", "154.00", "10.00", "5.20",
            "32.00", "34.00", "43.00", "155.00", "42.00", "10.00"
        ));
        return Map.copyOf(m);
    }

    private static ValidatedChequeGeometry preset(
        String code,
        String width,
        String height,
        String payeeX,
        String payeeY,
        String dateX,
        String dateY,
        String dateSpacing,
        String wordsX,
        String wordsY,
        String wordsLine2Y,
        String figuresX,
        String figuresY,
        String fontPt
    ) {
        return new ValidatedChequeGeometry(
            code,
            new BigDecimal(width),
            new BigDecimal(height),
            true,
            "A/C PAYEE ONLY",
            true,
            "For Company \u2014 Authorised Signatory",
            new BigDecimal(payeeX),
            new BigDecimal(payeeY),
            new BigDecimal(dateX),
            new BigDecimal(dateY),
            new BigDecimal(dateSpacing),
            new BigDecimal(wordsX),
            new BigDecimal(wordsY),
            new BigDecimal(wordsLine2Y),
            new BigDecimal(figuresX),
            new BigDecimal(figuresY),
            new BigDecimal(fontPt)
        );
    }

    public record ValidatedChequeGeometry(
        String templateCode,
        BigDecimal widthMm,
        BigDecimal heightMm,
        boolean crossAccountPayee,
        String crossText,
        boolean printCompanyName,
        String signatoryLabel,
        BigDecimal payeeXMm,
        BigDecimal payeeYMm,
        BigDecimal dateXMm,
        BigDecimal dateYMm,
        BigDecimal dateBoxSpacingMm,
        BigDecimal amountWordsXMm,
        BigDecimal amountWordsYMm,
        BigDecimal amountWordsLine2YMm,
        BigDecimal amountFiguresXMm,
        BigDecimal amountFiguresYMm,
        BigDecimal fontSizePt
    ) {
        public BankingDtos.ChequePrintConfigDto toDto(
            UUID companyId,
            UUID bankLedgerId,
            String bankLedgerName,
            long versionNo,
            UUID updatedBy,
            java.time.Instant updatedAt
        ) {
            return new BankingDtos.ChequePrintConfigDto(
                companyId,
                bankLedgerId,
                bankLedgerName,
                templateCode,
                ExactMoneyValidator.formatExactScale(widthMm, 2),
                ExactMoneyValidator.formatExactScale(heightMm, 2),
                crossAccountPayee,
                crossText,
                printCompanyName,
                signatoryLabel,
                ExactMoneyValidator.formatExactScale(payeeXMm, 2),
                ExactMoneyValidator.formatExactScale(payeeYMm, 2),
                ExactMoneyValidator.formatExactScale(dateXMm, 2),
                ExactMoneyValidator.formatExactScale(dateYMm, 2),
                ExactMoneyValidator.formatExactScale(dateBoxSpacingMm, 2),
                ExactMoneyValidator.formatExactScale(amountWordsXMm, 2),
                ExactMoneyValidator.formatExactScale(amountWordsYMm, 2),
                ExactMoneyValidator.formatExactScale(amountWordsLine2YMm, 2),
                ExactMoneyValidator.formatExactScale(amountFiguresXMm, 2),
                ExactMoneyValidator.formatExactScale(amountFiguresYMm, 2),
                ExactMoneyValidator.formatExactScale(fontSizePt, 2),
                versionNo,
                updatedBy,
                updatedAt
            );
        }
    }
}
