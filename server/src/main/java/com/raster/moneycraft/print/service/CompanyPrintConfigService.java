package com.raster.moneycraft.print.service;

import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.EditLogSnapshotService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.print.dto.PrintDtos;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Persistent company-scoped Print &amp; Branding Configuration service backed by
 * {@code mc_company_print_config} (V015). Enforces COMPANY_ADMIN / INSTALLATION_OWNER RBAC,
 * ETag/If-Match optimistic locking (412 on stale version), strict local PNG/SVG logo data-URI
 * validation (max 1 MiB, zero external URLs), MCA COMPANY Edit Log, and MC-AUDIT-2 hash-chain events.
 */
@Service
public class CompanyPrintConfigService {

    public static final int MAX_LOGO_BYTES = 1_048_576;
    public static final String DEFAULT_PAPER_SIZE = "A4";
    public static final String DEFAULT_ORIENTATION = "PORTRAIT";
    public static final int DEFAULT_COPIES = 1;
    public static final String DEFAULT_INVOICE_TITLE = "TAX INVOICE";
    public static final String DEFAULT_PO_TITLE = "PURCHASE ORDER";
    public static final String DEFAULT_ACCENT_COLOR = "#006D68";
    public static final String DEFAULT_DECLARATION =
        "We declare that this invoice shows the actual price of the goods/services described and that all particulars are true and correct.";
    public static final String DEFAULT_SIGNATORY = "Authorised Signatory";

    private static final Set<String> ALLOWED_PAPER_SIZES = Set.of(
        "A4", "A5", "LETTER", "LEGAL", "THERMAL_80MM", "THERMAL_58MM"
    );
    private static final Set<String> ALLOWED_ORIENTATIONS = Set.of("PORTRAIT", "LANDSCAPE");
    private static final Pattern HEX_COLOR_PATTERN = Pattern.compile("^#([0-9A-Fa-f]{3}|[0-9A-Fa-f]{6})$");
    private static final Pattern LOGO_DATA_URI_PATTERN = Pattern.compile(
        "^data:image/(png|svg\\+xml)[;,].*$",
        Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern VERSION_ETAG_PATTERN = Pattern.compile("^\"?v?(\\d+)\"?$");

    private final AuthorityGuard authorityGuard;
    private final RbacAuthorizationService rbacGuard;
    private final EditLogSnapshotService editLogSnapshotService;
    private final AuditChainService auditChainService;
    private final JdbcTemplate businessJdbcTemplate;
    private final TransactionTemplate businessTxTemplate;

    public CompanyPrintConfigService(
        AuthorityGuard authorityGuard,
        RbacAuthorizationService rbacGuard,
        EditLogSnapshotService editLogSnapshotService,
        AuditChainService auditChainService,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this.authorityGuard = authorityGuard;
        this.rbacGuard = rbacGuard;
        this.editLogSnapshotService = editLogSnapshotService;
        this.auditChainService = auditChainService;
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.businessTxTemplate = new TransactionTemplate(businessTransactionManager);
    }

    public PrintDtos.PrintConfigDto getPrintConfig(MoneyCraftPrincipal principal, UUID companyId) {
        rbacGuard.requireCompanyAccess(principal, companyId);
        return businessTxTemplate.execute(tx -> {
            assertCompanyExists(companyId);
            return queryStoredConfigOrDefault(companyId);
        });
    }

    public PrintDtos.PrintConfigDto loadEffectiveConfig(UUID companyId) {
        return businessTxTemplate.execute(tx -> queryStoredConfigOrDefault(companyId));
    }

    public PrintDtos.PrintConfigDto updatePrintConfig(
        MoneyCraftPrincipal actor,
        UUID companyId,
        String ifMatchHeader,
        PrintDtos.UpdatePrintConfigRequest request
    ) {
        authorityGuard.assertWritable();
        rbacGuard.requireCompanyRole(actor, companyId, Set.of(CompanyRole.COMPANY_ADMIN));

        if (request == null) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-PRINT-CONFIG-INVALID",
                "Missing Print Configuration Payload",
                "Request body is required to update company print configuration."
            );
        }

        long expectedVersion = parseExpectedVersion(ifMatchHeader, request.versionNo());

        return businessTxTemplate.execute(tx -> {
            // MCJ1-TXN-01 lock order: mc_company -> mc_company_print_config -> mc_audit_tail
            List<LockedCompanyRow> companies = businessJdbcTemplate.query(
                "SELECT id, next_alter_id FROM mc_company WHERE id = ? FOR UPDATE",
                (rs, rowNum) -> new LockedCompanyRow(
                    rs.getObject("id", UUID.class),
                    rs.getLong("next_alter_id")
                ),
                companyId
            );
            if (companies.isEmpty()) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-COMPANY-NOT-FOUND",
                    "Company Not Found",
                    "Company " + companyId + " does not exist."
                );
            }
            long nextAlterId = companies.getFirst().nextAlterId();

            List<PrintDtos.PrintConfigDto> existingRows = businessJdbcTemplate.query(
                selectConfigSql() + " FOR UPDATE",
                this::mapConfigRow,
                companyId
            );
            boolean alreadyPersisted = !existingRows.isEmpty();
            PrintDtos.PrintConfigDto before = alreadyPersisted ? existingRows.getFirst() : defaults(companyId);

            if (before.versionNo() != expectedVersion) {
                throw new MoneyCraftException(
                    HttpStatus.PRECONDITION_FAILED,
                    "MC-CONCURRENCY-STALE-VERSION",
                    "Stale Print Configuration Version (ETag Mismatch)",
                    "Expected print config version v" + expectedVersion
                        + " but current version is v" + before.versionNo() + ".",
                    Map.of(),
                    Map.of("currentVersionNo", before.versionNo(), "currentEtag", formatEtag(before.versionNo())),
                    formatEtag(before.versionNo())
                );
            }

            ValidatedPrintConfig validated = validateAndMerge(request, before);
            long nextVersion = before.versionNo() + 1L;

            businessJdbcTemplate.update(
                "UPDATE mc_company SET next_alter_id = ?, updated_at = clock_timestamp() WHERE id = ?",
                nextAlterId + 1L,
                companyId
            );

            businessJdbcTemplate.update(
                """
                INSERT INTO mc_company_print_config (
                    company_id, paper_size, orientation, default_copies,
                    invoice_title, purchase_order_title, accent_color_hex,
                    watermark_text, company_logo_data_uri, show_company_logo,
                    show_bank_details, show_hsn_summary, show_amount_in_words,
                    show_signed_qr, show_gstin_pan, show_narration,
                    bank_details_override, terms_and_conditions, declaration_text,
                    authorized_signatory_label, footer_note,
                    version_no, updated_by, created_at, updated_at
                ) VALUES (
                    ?, ?, ?, ?,
                    ?, ?, ?,
                    ?, ?, ?,
                    ?, ?, ?,
                    ?, ?, ?,
                    ?, ?, ?,
                    ?, ?,
                    ?, ?, clock_timestamp(), clock_timestamp()
                )
                ON CONFLICT (company_id) DO UPDATE
                   SET paper_size = EXCLUDED.paper_size,
                       orientation = EXCLUDED.orientation,
                       default_copies = EXCLUDED.default_copies,
                       invoice_title = EXCLUDED.invoice_title,
                       purchase_order_title = EXCLUDED.purchase_order_title,
                       accent_color_hex = EXCLUDED.accent_color_hex,
                       watermark_text = EXCLUDED.watermark_text,
                       company_logo_data_uri = EXCLUDED.company_logo_data_uri,
                       show_company_logo = EXCLUDED.show_company_logo,
                       show_bank_details = EXCLUDED.show_bank_details,
                       show_hsn_summary = EXCLUDED.show_hsn_summary,
                       show_amount_in_words = EXCLUDED.show_amount_in_words,
                       show_signed_qr = EXCLUDED.show_signed_qr,
                       show_gstin_pan = EXCLUDED.show_gstin_pan,
                       show_narration = EXCLUDED.show_narration,
                       bank_details_override = EXCLUDED.bank_details_override,
                       terms_and_conditions = EXCLUDED.terms_and_conditions,
                       declaration_text = EXCLUDED.declaration_text,
                       authorized_signatory_label = EXCLUDED.authorized_signatory_label,
                       footer_note = EXCLUDED.footer_note,
                       version_no = EXCLUDED.version_no,
                       updated_by = EXCLUDED.updated_by,
                       updated_at = clock_timestamp()
                """,
                companyId,
                validated.paperSize(),
                validated.orientation(),
                validated.defaultCopies(),
                validated.invoiceTitle(),
                validated.purchaseOrderTitle(),
                validated.accentColorHex(),
                validated.watermarkText(),
                validated.companyLogoDataUri(),
                validated.showCompanyLogo(),
                validated.showBankDetails(),
                validated.showHsnSummary(),
                validated.showAmountInWords(),
                validated.showSignedQr(),
                validated.showGstinPan(),
                validated.showNarration(),
                validated.bankDetailsOverride(),
                validated.termsAndConditions(),
                validated.declarationText(),
                validated.authorizedSignatoryLabel(),
                validated.footerNote(),
                nextVersion,
                actor.principalId()
            );

            PrintDtos.PrintConfigDto after = queryStoredConfigOrDefault(companyId);

            editLogSnapshotService.recordVersion(
                companyId,
                "COMPANY",
                companyId,
                1L,
                nextAlterId,
                nextVersion,
                "ALTER",
                actor.principalId(),
                actor.username(),
                "PRINT_CONFIG",
                null,
                redactLogoForAuditSnapshot(before),
                redactLogoForAuditSnapshot(after)
            );

            Map<String, Object> auditPayload = new LinkedHashMap<>();
            auditPayload.put("paperSize", after.paperSize());
            auditPayload.put("orientation", after.orientation());
            auditPayload.put("defaultCopies", after.defaultCopies());
            auditPayload.put("accentColorHex", after.accentColorHex());
            auditPayload.put("showCompanyLogo", after.showCompanyLogo());
            auditPayload.put("hasLogo", after.companyLogoDataUri() != null);
            auditPayload.put("logoBytes", after.companyLogoDataUri() != null
                ? after.companyLogoDataUri().getBytes(StandardCharsets.UTF_8).length : 0);
            auditPayload.put("versionNo", after.versionNo());

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "COMPANY_PRINT_CONFIG_UPDATE",
                "COMPANY",
                companyId.toString(),
                "SUCCESS",
                null,
                auditPayload
            );

            return after;
        });
    }

    public static PrintDtos.PrintConfigDto defaults(UUID companyId) {
        return new PrintDtos.PrintConfigDto(
            companyId,
            DEFAULT_PAPER_SIZE,
            DEFAULT_ORIENTATION,
            DEFAULT_COPIES,
            DEFAULT_INVOICE_TITLE,
            DEFAULT_PO_TITLE,
            DEFAULT_ACCENT_COLOR,
            null,
            null,
            false,
            true,
            true,
            true,
            true,
            true,
            true,
            null,
            null,
            DEFAULT_DECLARATION,
            DEFAULT_SIGNATORY,
            null,
            1L,
            null,
            null
        );
    }

    public static String formatEtag(long versionNo) {
        return "\"v" + versionNo + "\"";
    }

    public static long parseExpectedVersion(String ifMatchHeader, Long bodyVersionNo) {
        String raw = ifMatchHeader != null && !ifMatchHeader.isBlank()
            ? ifMatchHeader.trim()
            : (bodyVersionNo != null ? Long.toString(bodyVersionNo) : null);
        if (raw == null || raw.isBlank()) {
            throw new MoneyCraftException(
                HttpStatus.PRECONDITION_REQUIRED,
                "MC-PRECONDITION-REQUIRED",
                "If-Match Precondition Required",
                "PUT /print-config requires an If-Match header matching the latest ETag (e.g. \"v1\")."
            );
        }
        Matcher m = VERSION_ETAG_PATTERN.matcher(raw);
        if (!m.matches()) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-ETAG-MALFORMED",
                "Malformed If-Match ETag",
                "If-Match must follow grammar \"v<versionNo>\"."
            );
        }
        try {
            long v = Long.parseLong(m.group(1));
            if (v < 1L) {
                throw new MoneyCraftException(
                    HttpStatus.BAD_REQUEST,
                    "MC-ETAG-MALFORMED",
                    "Invalid ETag Version",
                    "ETag version must be >= 1."
                );
            }
            return v;
        } catch (NumberFormatException ex) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-ETAG-MALFORMED",
                "Invalid ETag Version",
                "ETag version exceeds numeric bounds."
            );
        }
    }

    public static ValidatedPrintConfig validateAndMerge(
        PrintDtos.UpdatePrintConfigRequest req,
        PrintDtos.PrintConfigDto current
    ) {
        String paperSize = req.paperSize() != null
            ? req.paperSize().trim().toUpperCase(Locale.ROOT)
            : current.paperSize();
        if (!ALLOWED_PAPER_SIZES.contains(paperSize)) {
            throw invalidConfig("paperSize must be one of " + ALLOWED_PAPER_SIZES + ".");
        }

        String orientation = req.orientation() != null
            ? req.orientation().trim().toUpperCase(Locale.ROOT)
            : current.orientation();
        if (!ALLOWED_ORIENTATIONS.contains(orientation)) {
            throw invalidConfig("orientation must be PORTRAIT or LANDSCAPE.");
        }

        int defaultCopies = req.defaultCopies() != null ? req.defaultCopies() : current.defaultCopies();
        if (defaultCopies < 1 || defaultCopies > 20) {
            throw invalidConfig("defaultCopies must be between 1 and 20.");
        }

        String invoiceTitle = req.invoiceTitle() != null ? req.invoiceTitle().trim() : current.invoiceTitle();
        if (invoiceTitle.isEmpty() || invoiceTitle.length() > 120) {
            throw invalidConfig("invoiceTitle must be 1..120 characters.");
        }

        String poTitle = req.purchaseOrderTitle() != null
            ? req.purchaseOrderTitle().trim()
            : current.purchaseOrderTitle();
        if (poTitle.isEmpty() || poTitle.length() > 120) {
            throw invalidConfig("purchaseOrderTitle must be 1..120 characters.");
        }

        String accentHex = req.accentColorHex() != null
            ? req.accentColorHex().trim().toUpperCase(Locale.ROOT)
            : current.accentColorHex();
        if (!HEX_COLOR_PATTERN.matcher(accentHex).matches()) {
            throw invalidConfig("accentColorHex must be a valid #RGB or #RRGGBB hex color.");
        }

        String watermark = mergeNullableOptionalString(req.watermarkText(), current.watermarkText());
        if (watermark != null && watermark.length() > 80) {
            throw invalidConfig("watermarkText cannot exceed 80 characters.");
        }

        String logoDataUri = mergeNullableOptionalString(req.companyLogoDataUri(), current.companyLogoDataUri());
        validateLogoDataUri(logoDataUri);

        boolean showLogo = req.showCompanyLogo() != null ? req.showCompanyLogo() : current.showCompanyLogo();
        boolean showBank = req.showBankDetails() != null ? req.showBankDetails() : current.showBankDetails();
        boolean showHsn = req.showHsnSummary() != null ? req.showHsnSummary() : current.showHsnSummary();
        boolean showWords = req.showAmountInWords() != null ? req.showAmountInWords() : current.showAmountInWords();
        boolean showQr = req.showSignedQr() != null ? req.showSignedQr() : current.showSignedQr();
        boolean showGstinPan = req.showGstinPan() != null ? req.showGstinPan() : current.showGstinPan();
        boolean showNarration = req.showNarration() != null ? req.showNarration() : current.showNarration();

        String bankOverride = mergeNullableOptionalString(req.bankDetailsOverride(), current.bankDetailsOverride());
        String terms = mergeNullableOptionalString(req.termsAndConditions(), current.termsAndConditions());
        String declaration = req.declarationText() != null
            ? req.declarationText().trim()
            : current.declarationText();
        if (declaration.isEmpty()) {
            declaration = DEFAULT_DECLARATION;
        }
        String signatory = req.authorizedSignatoryLabel() != null
            ? req.authorizedSignatoryLabel().trim()
            : current.authorizedSignatoryLabel();
        if (signatory.isEmpty() || signatory.length() > 120) {
            throw invalidConfig("authorizedSignatoryLabel must be 1..120 characters.");
        }
        String footerNote = mergeNullableOptionalString(req.footerNote(), current.footerNote());
        if (footerNote != null && footerNote.length() > 240) {
            throw invalidConfig("footerNote cannot exceed 240 characters.");
        }

        return new ValidatedPrintConfig(
            paperSize,
            orientation,
            defaultCopies,
            invoiceTitle,
            poTitle,
            accentHex,
            watermark,
            logoDataUri,
            showLogo,
            showBank,
            showHsn,
            showWords,
            showQr,
            showGstinPan,
            showNarration,
            bankOverride,
            terms,
            declaration,
            signatory,
            footerNote
        );
    }

    /**
     * Strictly enforces self-hosted air-gapped logo data-URI rules:
     * only {@code data:image/png} or {@code data:image/svg+xml}, max 1 MiB (1,048,576 UTF-8 bytes),
     * zero external URLs (http/https), and zero executable SVG script tags.
     */
    public static void validateLogoDataUri(String dataUri) {
        if (dataUri == null || dataUri.isBlank()) {
            return;
        }
        String trimmed = dataUri.trim();
        byte[] utf8 = trimmed.getBytes(StandardCharsets.UTF_8);
        if (utf8.length > MAX_LOGO_BYTES) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-PRINT-LOGO-INVALID",
                "Company Logo Exceeds 1 MiB Limit",
                "companyLogoDataUri cannot exceed 1048576 bytes (1 MiB)."
            );
        }
        if (!LOGO_DATA_URI_PATTERN.matcher(trimmed).matches()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-PRINT-LOGO-INVALID",
                "Invalid Company Logo Data URI",
                "companyLogoDataUri must be a local data:image/png or data:image/svg+xml data URI (external URLs are forbidden)."
            );
        }
        String lower = stripSafeSvgNamespaces(trimmed.toLowerCase(Locale.ROOT));
        if (lower.contains("http://") || lower.contains("https://") || lower.contains("javascript:")
            || lower.contains("<script") || lower.contains("onload=") || lower.contains("onerror=")
            || lower.contains("<foreignobject")) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-PRINT-LOGO-INVALID",
                "Unsafe Company Logo Content Rejected",
                "companyLogoDataUri cannot reference external URLs or embedded scripts."
            );
        }
        if (lower.startsWith("data:image/svg+xml;base64,")) {
            String b64 = trimmed.substring("data:image/svg+xml;base64,".length());
            try {
                String decoded = stripSafeSvgNamespaces(
                    new String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8).toLowerCase(Locale.ROOT)
                );
                if (decoded.contains("<script") || decoded.contains("javascript:")
                    || decoded.contains("onload=") || decoded.contains("onerror=")
                    || decoded.contains("<foreignobject")
                    || decoded.contains("http://") || decoded.contains("https://")) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-PRINT-LOGO-INVALID",
                        "Unsafe SVG Logo Content Rejected",
                        "Decoded SVG logo cannot contain scripts or external URLs."
                    );
                }
            } catch (IllegalArgumentException ex) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-PRINT-LOGO-INVALID",
                    "Malformed Base64 SVG Logo",
                    "companyLogoDataUri contains invalid Base64 data."
                );
            }
        }
    }

    private static String stripSafeSvgNamespaces(String lowerText) {
        return lowerText
            .replace("xmlns=\"http://www.w3.org/2000/svg\"", "")
            .replace("xmlns='http://www.w3.org/2000/svg'", "")
            .replace("xmlns:svg=\"http://www.w3.org/2000/svg\"", "")
            .replace("xmlns:svg='http://www.w3.org/2000/svg'", "");
    }

    private void assertCompanyExists(UUID companyId) {
        Integer count = businessJdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM mc_company WHERE id = ?",
            Integer.class,
            companyId
        );
        if (count == null || count == 0) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-COMPANY-NOT-FOUND",
                "Company Not Found",
                "Company " + companyId + " does not exist."
            );
        }
    }

    private PrintDtos.PrintConfigDto queryStoredConfigOrDefault(UUID companyId) {
        List<PrintDtos.PrintConfigDto> rows = businessJdbcTemplate.query(
            selectConfigSql(),
            this::mapConfigRow,
            companyId
        );
        return rows.isEmpty() ? defaults(companyId) : rows.getFirst();
    }

    private static String selectConfigSql() {
        return """
            SELECT company_id, paper_size, orientation, default_copies,
                   invoice_title, purchase_order_title, accent_color_hex,
                   watermark_text, company_logo_data_uri, show_company_logo,
                   show_bank_details, show_hsn_summary, show_amount_in_words,
                   show_signed_qr, show_gstin_pan, show_narration,
                   bank_details_override, terms_and_conditions, declaration_text,
                   authorized_signatory_label, footer_note,
                   version_no, updated_by, updated_at
              FROM mc_company_print_config
             WHERE company_id = ?
            """;
    }

    private PrintDtos.PrintConfigDto mapConfigRow(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new PrintDtos.PrintConfigDto(
            rs.getObject("company_id", UUID.class),
            rs.getString("paper_size"),
            rs.getString("orientation"),
            rs.getInt("default_copies"),
            rs.getString("invoice_title"),
            rs.getString("purchase_order_title"),
            rs.getString("accent_color_hex"),
            rs.getString("watermark_text"),
            rs.getString("company_logo_data_uri"),
            rs.getBoolean("show_company_logo"),
            rs.getBoolean("show_bank_details"),
            rs.getBoolean("show_hsn_summary"),
            rs.getBoolean("show_amount_in_words"),
            rs.getBoolean("show_signed_qr"),
            rs.getBoolean("show_gstin_pan"),
            rs.getBoolean("show_narration"),
            rs.getString("bank_details_override"),
            rs.getString("terms_and_conditions"),
            rs.getString("declaration_text"),
            rs.getString("authorized_signatory_label"),
            rs.getString("footer_note"),
            rs.getLong("version_no"),
            rs.getObject("updated_by", UUID.class),
            rs.getObject("updated_at", OffsetDateTime.class)
        );
    }

    private static Map<String, Object> redactLogoForAuditSnapshot(PrintDtos.PrintConfigDto dto) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("companyId", dto.companyId().toString());
        m.put("paperSize", dto.paperSize());
        m.put("orientation", dto.orientation());
        m.put("defaultCopies", dto.defaultCopies());
        m.put("invoiceTitle", dto.invoiceTitle());
        m.put("purchaseOrderTitle", dto.purchaseOrderTitle());
        m.put("accentColorHex", dto.accentColorHex());
        m.put("watermarkText", dto.watermarkText());
        m.put("showCompanyLogo", dto.showCompanyLogo());
        m.put("hasCompanyLogo", dto.companyLogoDataUri() != null);
        m.put("showBankDetails", dto.showBankDetails());
        m.put("showHsnSummary", dto.showHsnSummary());
        m.put("showAmountInWords", dto.showAmountInWords());
        m.put("showSignedQr", dto.showSignedQr());
        m.put("showGstinPan", dto.showGstinPan());
        m.put("showNarration", dto.showNarration());
        m.put("bankDetailsOverride", dto.bankDetailsOverride());
        m.put("termsAndConditions", dto.termsAndConditions());
        m.put("declarationText", dto.declarationText());
        m.put("authorizedSignatoryLabel", dto.authorizedSignatoryLabel());
        m.put("footerNote", dto.footerNote());
        m.put("versionNo", dto.versionNo());
        return m;
    }

    /**
     * Merges a nullable optional string field on {@code PUT /print-config}:
     * <ul>
     *   <li>{@code incoming == null} (omitted in partial PUT) &rarr; preserves {@code existing}.</li>
     *   <li>{@code incoming} non-null and blank ({@code ""}/whitespace) &rarr; explicitly clears to {@code null}.</li>
     *   <li>Otherwise &rarr; stores trimmed value.</li>
     * </ul>
     */
    private static String mergeNullableOptionalString(String incoming, String existing) {
        if (incoming == null) {
            return existing;
        }
        String trimmed = incoming.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static MoneyCraftException invalidConfig(String detail) {
        return new MoneyCraftException(
            HttpStatus.UNPROCESSABLE_ENTITY,
            "MC-PRINT-CONFIG-INVALID",
            "Invalid Print Configuration",
            detail
        );
    }

    private record LockedCompanyRow(UUID id, long nextAlterId) {
    }

    public record ValidatedPrintConfig(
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
        String footerNote
    ) {
    }
}
