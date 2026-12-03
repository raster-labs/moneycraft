package com.raster.moneycraft.print.service;

import com.raster.moneycraft.accounting.dto.VoucherDtos;
import com.raster.moneycraft.accounting.service.VoucherService;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.EditLogSnapshotService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.error.GlobalProblemExceptionHandler;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.preferences.UiPreferencesDtos;
import com.raster.moneycraft.foundation.preferences.UiPreferencesService;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.inventory.service.ValuationService;
import com.raster.moneycraft.print.dto.PrintDtos;
import com.raster.moneycraft.print.web.PrintPdfController;
import com.raster.moneycraft.reporting.dto.ReportingDtos;
import com.raster.moneycraft.reporting.service.FinancialStatementService;
import com.raster.moneycraft.reporting.service.TallyLevel3ReportingService;
import com.raster.moneycraft.reporting.web.FinancialReportingController;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.text.PDFTextStripper;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Pure JUnit 5 verification suite (zero Docker required) proving Wave 5 Print Configuration (V015),
 * Brand Identity v0.2.0 PDFBox 3 rendering, Day Book multi-row totals, Tax Invoice statutory fields,
 * Indian Amount in Words, local Signed QR SVG/Matrix, OpenAPI YAML validity, and Wave 5 Keyboard
 * Registry admission (GAP-W5-SRV-003, GAP-W5-SRV-007).
 */
class Wave5PrintConfigPdfAndOpenApiUnitTest {

    // Minimal valid 1x1 transparent PNG
    private static final String TINY_VALID_PNG_DATA_URI =
        "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=";

    private static final String TINY_VALID_SVG_DATA_URI =
        "data:image/svg+xml;base64,"
            + Base64.getEncoder().encodeToString(
                "<svg xmlns='http://www.w3.org/2000/svg' width='16' height='16'><rect width='16' height='16' fill='#006D68'/></svg>"
                    .getBytes(StandardCharsets.UTF_8)
            );

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void printConfigLogoValidatorAcceptsLocalPngSvgAndRejectsExternalUrlsOversizedAndScripts() {
        CompanyPrintConfigService.validateLogoDataUri(null);
        CompanyPrintConfigService.validateLogoDataUri("");
        CompanyPrintConfigService.validateLogoDataUri("   ");
        CompanyPrintConfigService.validateLogoDataUri(TINY_VALID_PNG_DATA_URI);
        CompanyPrintConfigService.validateLogoDataUri(TINY_VALID_SVG_DATA_URI);

        Assertions.assertThatThrownBy(() ->
            CompanyPrintConfigService.validateLogoDataUri("https://cdn.example.com/logo.png")
        ).isInstanceOf(MoneyCraftException.class)
            .extracting(e -> ((MoneyCraftException) e).code())
            .isEqualTo("MC-PRINT-LOGO-INVALID");

        Assertions.assertThatThrownBy(() ->
            CompanyPrintConfigService.validateLogoDataUri("data:image/jpeg;base64,/9j/4AAQSkZJRg==")
        ).isInstanceOf(MoneyCraftException.class)
            .extracting(e -> ((MoneyCraftException) e).code())
            .isEqualTo("MC-PRINT-LOGO-INVALID");

        String scriptSvg = "data:image/svg+xml;base64,"
            + Base64.getEncoder().encodeToString("<svg><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8));
        Assertions.assertThatThrownBy(() -> CompanyPrintConfigService.validateLogoDataUri(scriptSvg))
            .isInstanceOf(MoneyCraftException.class)
            .extracting(e -> ((MoneyCraftException) e).code())
            .isEqualTo("MC-PRINT-LOGO-INVALID");

        String oversizedPng = "data:image/png;base64," + "A".repeat(1_050_000);
        Assertions.assertThatThrownBy(() -> CompanyPrintConfigService.validateLogoDataUri(oversizedPng))
            .isInstanceOf(MoneyCraftException.class)
            .extracting(e -> ((MoneyCraftException) e).code())
            .isEqualTo("MC-PRINT-LOGO-INVALID");
    }

    @Test
    void printConfigValidateAndMergeClearsNullableOptionalFieldsOnBlankWhilePreservingOmittedFields() {
        UUID companyId = UUID.randomUUID();
        PrintDtos.PrintConfigDto saved = new PrintDtos.PrintConfigDto(
            companyId,
            "LEGAL",
            "LANDSCAPE",
            3,
            "GST TAX INVOICE",
            "OFFICIAL PO",
            "#0F7",
            "CONFIDENTIAL",
            TINY_VALID_PNG_DATA_URI,
            true,
            true,
            true,
            true,
            true,
            true,
            true,
            "HDFC Bank Chennai | IFSC: HDFC0000123",
            "Goods once sold cannot be returned.",
            "Certified true and correct.",
            "Managing Director",
            "Subject to Chennai Jurisdiction",
            2L,
            UUID.randomUUID(),
            OffsetDateTime.now()
        );

        // Partial PUT omitting (null) optional fields must preserve all 5 existing saved values
        PrintDtos.UpdatePrintConfigRequest partialUpdate = new PrintDtos.UpdatePrintConfigRequest(
            "A4", null, 20, null, null, null,
            null, null, null, null, null, null, null, null, null,
            null, null, null, null, null, null
        );
        CompanyPrintConfigService.ValidatedPrintConfig preserved =
            CompanyPrintConfigService.validateAndMerge(partialUpdate, saved);
        Assertions.assertThat(preserved.paperSize()).isEqualTo("A4");
        Assertions.assertThat(preserved.defaultCopies()).isEqualTo(20);
        Assertions.assertThat(preserved.watermarkText()).isEqualTo("CONFIDENTIAL");
        Assertions.assertThat(preserved.companyLogoDataUri()).isEqualTo(TINY_VALID_PNG_DATA_URI);
        Assertions.assertThat(preserved.bankDetailsOverride()).isEqualTo("HDFC Bank Chennai | IFSC: HDFC0000123");
        Assertions.assertThat(preserved.termsAndConditions()).isEqualTo("Goods once sold cannot be returned.");
        Assertions.assertThat(preserved.footerNote()).isEqualTo("Subject to Chennai Jurisdiction");

        // Sending empty / whitespace strings explicitly clears all 5 optional fields to null without failing validation
        PrintDtos.UpdatePrintConfigRequest clearOptionalFields = new PrintDtos.UpdatePrintConfigRequest(
            null, null, null, null, null, null,
            "", "   ", false, null, null, null, null, null, null,
            "", "  ", null, null, "", null
        );
        CompanyPrintConfigService.ValidatedPrintConfig cleared =
            CompanyPrintConfigService.validateAndMerge(clearOptionalFields, saved);
        Assertions.assertThat(cleared.paperSize()).isEqualTo("LEGAL");
        Assertions.assertThat(cleared.accentColorHex()).isEqualTo("#0F7");
        Assertions.assertThat(cleared.showCompanyLogo()).isFalse();
        Assertions.assertThat(cleared.watermarkText()).isNull();
        Assertions.assertThat(cleared.companyLogoDataUri()).isNull();
        Assertions.assertThat(cleared.bankDetailsOverride()).isNull();
        Assertions.assertThat(cleared.termsAndConditions()).isNull();
        Assertions.assertThat(cleared.footerNote()).isNull();
    }

    @Test
    void printConfigServiceEnforcesStaleVersion412AndRecordsEditLogAndAuditChainOnUpdate() {
        AuthorityGuard authGuard = Mockito.mock(AuthorityGuard.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        EditLogSnapshotService editLog = Mockito.mock(EditLogSnapshotService.class);
        AuditChainService auditChain = Mockito.mock(AuditChainService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        CompanyPrintConfigService svc = new CompanyPrintConfigService(
            authGuard, rbac, editLog, auditChain, jdbc, new NoOpTransactionManager()
        );

        UUID companyId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        MoneyCraftPrincipal actor = Mockito.mock(MoneyCraftPrincipal.class);
        Mockito.when(actor.principalId()).thenReturn(actorId);
        Mockito.when(actor.username()).thenReturn("admin");
        Mockito.when(actor.kind()).thenReturn("PERSON");

        // GET defaults when row not yet persisted
        Mockito.when(jdbc.queryForObject("SELECT COUNT(*) FROM mc_company WHERE id = ?", Integer.class, companyId))
            .thenReturn(1);
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_company_print_config"),
            ArgumentMatchers.<RowMapper<PrintDtos.PrintConfigDto>>any(),
            ArgumentMatchers.eq(companyId)
        )).thenReturn(List.of());

        PrintDtos.PrintConfigDto initial = svc.getPrintConfig(actor, companyId);
        Assertions.assertThat(initial.paperSize()).isEqualTo("A4");
        Assertions.assertThat(initial.accentColorHex()).isEqualTo("#006D68");
        Assertions.assertThat(initial.versionNo()).isEqualTo(1L);

        // Lock mc_company row
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("SELECT id, next_alter_id FROM mc_company"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId)
        )).thenAnswer(inv -> {
            RowMapper<?> rm = inv.getArgument(1);
            java.sql.ResultSet rs = Mockito.mock(java.sql.ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(companyId);
            Mockito.when(rs.getLong("next_alter_id")).thenReturn(10L);
            return List.of(rm.mapRow(rs, 0));
        });

        PrintDtos.UpdatePrintConfigRequest updateReq = new PrintDtos.UpdatePrintConfigRequest(
            "A5", "LANDSCAPE", 2, "GST TAX INVOICE", "OFFICIAL PO", "#1E40AF", "CONFIDENTIAL",
            TINY_VALID_PNG_DATA_URI, true, true, true, true, true, true, true,
            "HDFC Bank Chennai | IFSC: HDFC0000123", "Goods once sold cannot be returned.",
            "Certified true and correct.", "Managing Director", "Subject to Chennai Jurisdiction", null
        );

        // Stale If-Match "v9" against current v1 => 412 Precondition Failed!
        Assertions.assertThatThrownBy(() -> svc.updatePrintConfig(actor, companyId, "\"v9\"", updateReq))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.PRECONDITION_FAILED);
                Assertions.assertThat(mce.code()).isEqualTo("MC-CONCURRENCY-STALE-VERSION");
            });

        // Matching If-Match "v1" succeeds, persists v2, records COMPANY Edit Log & MC-AUDIT-2!
        PrintDtos.PrintConfigDto storedV2 = new PrintDtos.PrintConfigDto(
            companyId, "A5", "LANDSCAPE", 2, "GST TAX INVOICE", "OFFICIAL PO", "#1E40AF", "CONFIDENTIAL",
            TINY_VALID_PNG_DATA_URI, true, true, true, true, true, true, true,
            "HDFC Bank Chennai | IFSC: HDFC0000123", "Goods once sold cannot be returned.",
            "Certified true and correct.", "Managing Director", "Subject to Chennai Jurisdiction",
            2L, actorId, OffsetDateTime.now()
        );
        Mockito.when(jdbc.query(
            ArgumentMatchers.argThat(sql -> sql != null && sql.contains("mc_company_print_config") && sql.contains("FOR UPDATE")),
            ArgumentMatchers.<RowMapper<PrintDtos.PrintConfigDto>>any(),
            ArgumentMatchers.eq(companyId)
        )).thenReturn(List.of());
        Mockito.when(jdbc.query(
            ArgumentMatchers.argThat(sql -> sql != null && sql.contains("mc_company_print_config") && !sql.contains("FOR UPDATE")),
            ArgumentMatchers.<RowMapper<PrintDtos.PrintConfigDto>>any(),
            ArgumentMatchers.eq(companyId)
        )).thenReturn(List.of(storedV2));

        PrintDtos.PrintConfigDto updated = svc.updatePrintConfig(actor, companyId, "\"v1\"", updateReq);
        Assertions.assertThat(updated.versionNo()).isEqualTo(2L);
        Assertions.assertThat(updated.paperSize()).isEqualTo("A5");
        Assertions.assertThat(updated.orientation()).isEqualTo("LANDSCAPE");

        Mockito.verify(editLog).recordVersion(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("COMPANY"),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(1L),
            ArgumentMatchers.eq(10L),
            ArgumentMatchers.eq(2L),
            ArgumentMatchers.eq("ALTER"),
            ArgumentMatchers.eq(actorId),
            ArgumentMatchers.eq("admin"),
            ArgumentMatchers.eq("PRINT_CONFIG"),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any()
        );
        Mockito.verify(auditChain).appendCompanyEvent(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(actorId),
            ArgumentMatchers.eq("PERSON"),
            ArgumentMatchers.eq("COMPANY_PRINT_CONFIG_UPDATE"),
            ArgumentMatchers.eq("COMPANY"),
            ArgumentMatchers.eq(companyId.toString()),
            ArgumentMatchers.eq("SUCCESS"),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.anyMap()
        );
    }

    @Test
    void dayBookTotalSumsAllRowsViaBigDecimalAndAll23Wave5ReportSlugsSupported() {
        List<VoucherDtos.VoucherSummaryDto> rows = List.of(
            summaryRow("1000.50"),
            summaryRow("2500.75"),
            summaryRow("498.75")
        );
        Assertions.assertThat(DeterministicPdfPrintService.sumDayBookDebit(rows, 2))
            .isEqualTo("4000.00");
        Assertions.assertThat(DeterministicPdfPrintService.sumDayBookDebit(List.of(), 2))
            .isEqualTo("0.00");

        Assertions.assertThat(DeterministicPdfPrintService.SUPPORTED_REPORTS).contains(
            "trial-balance", "profit-and-loss", "balance-sheet", "schedule-iii",
            "cash-flow", "funds-flow", "ratios", "day-book", "ledger", "group-summary",
            "account-books", "bills-receivable", "bills-payable", "ageing",
            "cost-centres", "statistics", "exceptions", "stock-summary", "stock-query",
            "godown-summary", "batch-ageing", "movement-analysis", "bills-pending"
        );
    }

    @Test
    void indianAmountInWordsAndLocalQrSvgGeneratorWorkOfflineDeterministically() {
        Assertions.assertThat(IndianAmountInWords.toIndianRupees("114624.00"))
            .isEqualTo("INR One Lakh Fourteen Thousand Six Hundred Twenty-Four Only");
        Assertions.assertThat(IndianAmountInWords.toIndianRupees("12345678.50"))
            .isEqualTo("INR One Crore Twenty-Three Lakh Forty-Five Thousand Six Hundred Seventy-Eight and Fifty Paise Only");
        Assertions.assertThat(IndianAmountInWords.toIndianRupees("0.00"))
            .isEqualTo("INR Zero Only");

        String svg = LocalQrSvgGenerator.toInlineSvg("IRN-SAMPLE-PAYLOAD-0123456789", 84);
        Assertions.assertThat(svg).startsWith("<svg").endsWith("</svg>");
        String svgWithoutXmlns = svg.replace("xmlns=\"http://www.w3.org/2000/svg\"", "");
        Assertions.assertThat(svgWithoutXmlns).doesNotContain("http://").doesNotContain("https://");
        boolean[][] matrix = LocalQrSvgGenerator.buildMatrix("IRN-SAMPLE-PAYLOAD-0123456789");
        Assertions.assertThat(matrix.length).isEqualTo(29);
        Assertions.assertThat(matrix[0][0]).isTrue();
    }

    @Test
    void taxInvoicePdfHydratesPrintConfigHsnWordsQrFontsPaperSizeAndZeroLigatures() throws Exception {
        DeterministicPdfPrintService pdfService = new DeterministicPdfPrintService(
            Mockito.mock(RbacAuthorizationService.class),
            Mockito.mock(VoucherService.class),
            Mockito.mock(FinancialStatementService.class),
            Mockito.mock(TallyLevel3ReportingService.class),
            Mockito.mock(ValuationService.class),
            Mockito.mock(CompanyPrintConfigService.class),
            new PlaywrightBrowserPool(),
            Mockito.mock(JdbcTemplate.class),
            new NoOpTransactionManager(),
            "pdfbox"
        );

        UUID companyId = UUID.randomUUID();
        UUID voucherId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        PrintDtos.PrintConfigDto cfg = new PrintDtos.PrintConfigDto(
            companyId, "A5", "LANDSCAPE", 2, "CUSTOM GST TAX INVOICE", "OFFICIAL PO", "#1E40AF", "CONFIDENTIAL",
            TINY_VALID_PNG_DATA_URI, true, true, true, true, true, true, true,
            "HDFC Bank Chennai | IFSC: HDFC0000123", "Payment due within 30 days.",
            "We declare all particulars are true and correct.", "Director - Finance", "Subject to Chennai Jurisdiction",
            2L, null, null
        );

        VoucherDtos.VoucherDetailDto voucher = new VoucherDtos.VoucherDetailDto(
            voucherId, companyId, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
            "Sales", "SALES", null, "POSTED", "NORMAL", "ITEM_INVOICE", "SINGLE_STEP", false,
            "SAL-2025-001", 1L, LocalDate.of(2025, 5, 2), LocalDate.of(2025, 5, 2), null,
            "PO-99", LocalDate.of(2025, 5, 1), UUID.randomUUID(), "Salem Care Hospital",
            UUID.randomUUID(), "Sales - GST", "33", null, "33AABCS9012H1Z1",
            "Salem Care Hospital", "33", false, null, "INR", "1.00",
            "114624.00", "114624.00", "Medical equipment dispatch", null,
            1L, 1L, 1, 1L, null, "admin", null, null, null, null,
            null, null, null, null, null, null, null,
            List.of(
                new VoucherDtos.VoucherLineDetailDto(
                    UUID.randomUUID(), 1, "PARTY", UUID.randomUUID(), "Salem Care Hospital",
                    "DR", "114624.00", null, null, null, null, null, false, null, null,
                    List.of(), List.of(), List.of()
                ),
                new VoucherDtos.VoucherLineDetailDto(
                    UUID.randomUUID(), 2, "ITEM_ACCOUNTING", UUID.randomUUID(), "Sales - GST",
                    "CR", "100800.00", null, null, null, null, null, false, null, null,
                    List.of(), List.of(), List.of()
                ),
                new VoucherDtos.VoucherLineDetailDto(
                    UUID.randomUUID(), 3, "TAX", UUID.randomUUID(), "Output CGST",
                    "CR", "6912.00", null, null, null, null, null, false, null, null,
                    List.of(), List.of(), List.of()
                ),
                new VoucherDtos.VoucherLineDetailDto(
                    UUID.randomUUID(), 4, "TAX", UUID.randomUUID(), "Output SGST",
                    "CR", "6912.00", null, null, null, null, null, false, null, null,
                    List.of(), List.of(), List.of()
                )
            ),
            List.of(
                new VoucherDtos.VoucherInventoryLineDto(
                    UUID.randomUUID(), 1, UUID.randomUUID(), itemId, "Pulse Oximeter Pro", "OUTWARD",
                    UUID.randomUUID(), "NOS", "40", "40", "1800.00", "0.00", "0.00", "72000.00",
                    null, null, null, null, false, List.of()
                )
            )
        );

        DeterministicPdfPrintService.CompanyPrintHeader header = new DeterministicPdfPrintService.CompanyPrintHeader(
            "MCPARITY", "MoneyCraft Parity Benchmark", "33", "33AABCM1234F1Z2", "33AABCS9012H1Z1",
            "42 Anna Salai, Chennai", "AABCM****F", "10 Omalur Road, Salem", 2
        );
        DeterministicPdfPrintService.VoucherStatutoryPrintMeta statMeta =
            new DeterministicPdfPrintService.VoucherStatutoryPrintMeta(
                "a".repeat(64), "112510998877", "SIGNED-QR-JWS-PAYLOAD-TEST", "331009988776"
            );
        List<DeterministicPdfPrintService.HsnTaxSummaryRow> hsnRows = List.of(
            new DeterministicPdfPrintService.HsnTaxSummaryRow(
                "90189099", new BigDecimal("100800.00"), new BigDecimal("6912.00"),
                new BigDecimal("6912.00"), BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("13824.00")
            )
        );

        DeterministicPdfPrintService.PrintDocumentModel model = DeterministicPdfPrintService.buildVoucherDocumentModel(
            companyId, voucher, cfg, header, statMeta, Map.of(itemId, "90189099"), hsnRows,
            cfg.bankDetailsOverride(), new PrintDtos.VoucherPrintRequest(null, true, true, true, "ORIGINAL FOR RECIPIENT")
        );

        // Verify offline HTML contains local SVG QR, local PNG logo, accent color, and zero external URLs
        String html = pdfService.buildOfflineBrandHtml(model, "bWFucm9wZQ==", "bW9ubw==");
        Assertions.assertThat(html).contains("<svg").contains("data:image/png;base64,").contains("#1E40AF");
        String htmlWithoutXmlns = html.replace("xmlns=\"http://www.w3.org/2000/svg\"", "");
        Assertions.assertThat(htmlWithoutXmlns).doesNotContain("http://").doesNotContain("https://");

        // Render PDF via PDFBox 3 and verify fonts, glyphs, paper size (A5 Landscape), and statutory sections
        byte[] pdfBytes = pdfService.renderDocument(model);
        Assertions.assertThat(pdfBytes).isNotEmpty();

        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            Assertions.assertThat(doc.getNumberOfPages()).isGreaterThanOrEqualTo(1);
            PDPage firstPage = doc.getPage(0);
            // A5 Landscape: width (~595) > height (~420)
            Assertions.assertThat(firstPage.getMediaBox().getWidth())
                .isGreaterThan(firstPage.getMediaBox().getHeight());

            Set<String> embeddedFontNames = new HashSet<>();
            for (PDPage page : doc.getPages()) {
                PDResources res = page.getResources();
                for (COSName key : res.getFontNames()) {
                    PDFont font = res.getFont(key);
                    Assertions.assertThat(font.isEmbedded()).isTrue();
                    embeddedFontNames.add(font.getName());
                }
            }
            Assertions.assertThat(embeddedFontNames.stream().anyMatch(n -> n.contains("Manrope"))).isTrue();
            Assertions.assertThat(embeddedFontNames.stream().anyMatch(n -> n.contains("JetBrainsMono"))).isTrue();

            String text = new PDFTextStripper().getText(doc);
            Assertions.assertThat(text).contains("\u20B9");
            Assertions.assertThat(text).contains("CUSTOM GST TAX INVOICE");
            Assertions.assertThat(text).contains("[CONFIDENTIAL]");
            Assertions.assertThat(text).contains("90189099");
            Assertions.assertThat(text).contains("HSN/SAC TAX SUMMARY");
            Assertions.assertThat(text).contains("One Lakh Fourteen Thousand Six Hundred Twenty-Four Only");
            Assertions.assertThat(text).contains("HDFC Bank Chennai");
            Assertions.assertThat(text).contains("Payment due within 30 days.");
            Assertions.assertThat(text).contains("Director - Finance");

            for (int i = 0; i < text.length(); i++) {
                char ch = text.charAt(i);
                Assertions.assertThat(ch < '\uFB00' || ch > '\uFB06').isTrue();
            }
        }
    }

    // =========================================================================
    // GAP-W5-SRV-007: OpenAPI YAML Validation (SnakeYAML) & Wave 5 Keyboard Registry
    // =========================================================================

    @Test
    @SuppressWarnings("unchecked")
    void openApiYamlParsesCleanlyAndDeclaresAllWave5PathsEnumsAndSchemas() throws Exception {
        Yaml yaml = new Yaml();
        Map<String, Object> doc;
        try (InputStream in = new ClassPathResource("openapi/moneycraft-v1.yaml").getInputStream()) {
            doc = yaml.load(in);
        }
        Assertions.assertThat(doc).isNotNull();
        Map<String, Object> paths = (Map<String, Object>) doc.get("paths");
        Assertions.assertThat(paths).containsKeys(
            "/companies/{companyId}/print-config",
            "/companies/{companyId}/reports/funds-flow",
            "/companies/{companyId}/reports/cost-centres",
            "/companies/{companyId}/reports/schedule-iii/export-excel",
            "/companies/{companyId}/reports/{reportType}/pdf"
        );

        Map<String, Object> components = (Map<String, Object>) doc.get("components");
        Map<String, Object> schemas = (Map<String, Object>) components.get("schemas");
        Assertions.assertThat(schemas).containsKeys(
            "PrintConfigDto",
            "UpdatePrintConfigRequest",
            "VoucherPrintRequest",
            "ReportPrintRequest",
            "FundsFlowReportDto",
            "CostCentreReportDto",
            "AccountBookReportDto",
            "TrialBalanceReportDto",
            "ProfitAndLossReportDto",
            "BalanceSheetReportDto",
            "ScheduleIiiReportDto",
            "CashFlowReportDto",
            "RatioAnalysisReportDto",
            "BillsAgeingReportDto"
        );
    }

    @Test
    void closedKeyboardRegistryAdmitsAllWave5ReportPrintAndDeviceContextsAndCommands() throws Exception {
        JsonNode wave5Keyboard = objectMapper.readTree("""
            {
              "version": 1,
              "mode": "MODIFIER",
              "locale": "en-GB",
              "profileId": "mc-en-gb-qualified-mod-v1",
              "overrides": [
                { "contextId": "print.deviceConsole", "commandId": "print.reprint", "chordId": "Ctrl+Shift+M" },
                { "contextId": "print.deviceConsole", "commandId": "print.rawDevice", "chordId": "Alt+Shift+R" },
                { "contextId": "report.output", "commandId": "print.exportExcel", "chordId": "Alt+Shift+E" },
                { "contextId": "report.autoColumn", "commandId": "report.columnar", "chordId": "Alt+Shift+F8" },
                { "contextId": "report.basisOfValues", "commandId": "report.verticalToggle", "chordId": "Ctrl+Shift+H" },
                { "contextId": "ageing.buckets", "commandId": "report.ageingBuckets", "chordId": "Alt+Shift+F6" },
                { "contextId": "report.switchTarget", "commandId": "report.switchLedger", "chordId": "Alt+Shift+F4" },
                { "contextId": "report.filters", "commandId": "report.ledgerWise", "chordId": "Alt+Shift+F5" },
                { "contextId": "report.filters", "commandId": "report.showPercentages", "chordId": "Alt+Shift+F7" }
              ]
            }
            """);

        UiPreferencesDtos.KeyboardPreferenceV1Dto parsed =
            UiPreferencesService.validateClosedKeyboardNode(wave5Keyboard);
        Assertions.assertThat(parsed.overrides()).hasSize(9);
    }

    @Test
    void wave5RestControllersExposePrintConfigEtagFundsFlowCostCentresAndScheduleIiiExcel() throws Exception {
        UUID companyId = UUID.randomUUID();
        DeterministicPdfPrintService pdfSvc = Mockito.mock(DeterministicPdfPrintService.class);
        CompanyPrintConfigService cfgSvc = Mockito.mock(CompanyPrintConfigService.class);
        FinancialStatementService finSvc = Mockito.mock(FinancialStatementService.class);
        TallyLevel3ReportingService l3Svc = Mockito.mock(TallyLevel3ReportingService.class);

        PrintDtos.PrintConfigDto v1 = CompanyPrintConfigService.defaults(companyId);
        PrintDtos.PrintConfigDto v2 = new PrintDtos.PrintConfigDto(
            companyId, "A5", "LANDSCAPE", 2, "GST TAX INVOICE", "PO", "#1E40AF", null,
            null, true, true, true, true, true, true, true,
            null, null, null, "Authorised Signatory", null, 2L, null, OffsetDateTime.now()
        );
        Mockito.when(cfgSvc.getPrintConfig(ArgumentMatchers.nullable(MoneyCraftPrincipal.class), ArgumentMatchers.eq(companyId)))
            .thenReturn(v1);
        Mockito.when(cfgSvc.updatePrintConfig(
            ArgumentMatchers.nullable(MoneyCraftPrincipal.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("\"v1\""),
            ArgumentMatchers.any()
        )).thenReturn(v2);

        Mockito.when(finSvc.getFundsFlow(
            ArgumentMatchers.nullable(MoneyCraftPrincipal.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.any(),
            ArgumentMatchers.any(),
            ArgumentMatchers.eq(false),
            ArgumentMatchers.eq(false),
            ArgumentMatchers.eq("UNITS")
        )).thenReturn(new ReportingDtos.FundsFlowReportDto(
            LocalDate.of(2025, 4, 1), LocalDate.of(2026, 3, 31),
            false, false, "UNITS",
            "50000.00", "125000.00", "25000.00", "25000.00",
            "25000.00", "100000.00", "75000.00", "75000.00",
            "75000.00", "0.00", "0.00", true,
            List.of(), List.of(), List.of(), List.of()
        ));

        Mockito.when(l3Svc.getCostCentres(
            ArgumentMatchers.nullable(MoneyCraftPrincipal.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("CATEGORY_SUMMARY"),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any(),
            ArgumentMatchers.eq(false),
            ArgumentMatchers.eq(false),
            ArgumentMatchers.eq("UNITS")
        )).thenReturn(new ReportingDtos.CostCentreReportDto(
            "CATEGORY_SUMMARY", "Cost Category Summary",
            LocalDate.of(2025, 4, 1), LocalDate.of(2026, 3, 31),
            false, false, "UNITS",
            null, null, null, null,
            "20000.00", "0.00", "20000.00", "DR",
            List.of(), List.of()
        ));

        Mockito.when(finSvc.exportScheduleIiiExcel(
            ArgumentMatchers.nullable(MoneyCraftPrincipal.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.eq(LocalDate.of(2026, 3, 31)),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.eq("DIVISION_I"),
            ArgumentMatchers.eq("ACTUAL"),
            ArgumentMatchers.eq(false),
            ArgumentMatchers.eq(false)
        )).thenReturn(new byte[]{0x50, 0x4B, 0x03, 0x04});

        MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new PrintPdfController(pdfSvc, cfgSvc),
            new FinancialReportingController(finSvc, l3Svc)
        ).setControllerAdvice(new GlobalProblemExceptionHandler()).build();

        mvc.perform(MockMvcRequestBuilders.get("/api/v1/companies/{cid}/print-config", companyId))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().string(HttpHeaders.ETAG, "\"v1\""))
            .andExpect(MockMvcResultMatchers.jsonPath("$.paperSize").value("A4"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.accentColorHex").value("#006D68"));

        mvc.perform(MockMvcRequestBuilders.put("/api/v1/companies/{cid}/print-config", companyId)
            .header(HttpHeaders.IF_MATCH, "\"v1\"")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"paperSize\":\"A5\",\"orientation\":\"LANDSCAPE\",\"defaultCopies\":2}"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().string(HttpHeaders.ETAG, "\"v2\""))
            .andExpect(MockMvcResultMatchers.jsonPath("$.versionNo").value(2));

        mvc.perform(MockMvcRequestBuilders.get("/api/v1/companies/{cid}/reports/funds-flow", companyId))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.workingCapitalChange").value("75000.00"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.isBalanced").value(true));

        mvc.perform(MockMvcRequestBuilders.get("/api/v1/companies/{cid}/reports/cost-centres", companyId)
            .param("view", "CATEGORY_SUMMARY"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.view").value("CATEGORY_SUMMARY"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.totalDebit").value("20000.00"));

        mvc.perform(MockMvcRequestBuilders.get("/api/v1/companies/{cid}/reports/schedule-iii/export-excel", companyId)
            .param("asOfDate", "2026-03-31"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().string(
                HttpHeaders.CONTENT_TYPE,
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            ))
            .andExpect(MockMvcResultMatchers.header().string(
                HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"schedule-iii-2026-03-31.xlsx\""
            ));
    }

    private static VoucherDtos.VoucherSummaryDto summaryRow(String debit) {
        return new VoucherDtos.VoucherSummaryDto(
            UUID.randomUUID(), LocalDate.of(2025, 5, 1), LocalDate.of(2025, 5, 1),
            UUID.randomUUID(), "Sales", "SALES", "SAL-1", "POSTED", "NORMAL", "ITEM_INVOICE",
            "Customer", debit, debit, "Narration", 1L, 1L
        );
    }

    private static final class NoOpTransactionManager implements PlatformTransactionManager {
        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            // No-op for pure unit test
        }

        @Override
        public void rollback(TransactionStatus status) {
            // No-op for pure unit test
        }
    }
}
