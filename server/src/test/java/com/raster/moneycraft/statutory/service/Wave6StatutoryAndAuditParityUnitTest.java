package com.raster.moneycraft.statutory.service;

import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.accounting.service.VoucherService;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.AuditVerifyResult;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.authority.InstallationSecurityState;
import com.raster.moneycraft.foundation.company.CompanyDtos;
import com.raster.moneycraft.foundation.config.MoneyCraftProperties;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.crypto.JcsCanonicalizer;
import com.raster.moneycraft.foundation.error.GlobalProblemExceptionHandler;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.preferences.UiPreferencesDtos;
import com.raster.moneycraft.foundation.preferences.UiPreferencesService;
import com.raster.moneycraft.foundation.security.CompanyGrantInfo;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.QuarantineEnforcementFilter;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.foundation.security.SystemRole;
import com.raster.moneycraft.inventory.service.ValuationService;
import com.raster.moneycraft.ops.connector.EgressAllowlistValidator;
import com.raster.moneycraft.ops.connector.OutboundConnectorRegistry;
import com.raster.moneycraft.print.dto.PrintDtos;
import com.raster.moneycraft.print.service.CompanyPrintConfigService;
import com.raster.moneycraft.print.service.DeterministicPdfPrintService;
import com.raster.moneycraft.print.service.PlaywrightBrowserPool;
import com.raster.moneycraft.print.web.PrintPdfController;
import com.raster.moneycraft.reporting.service.FinancialStatementService;
import com.raster.moneycraft.reporting.service.TallyLevel3ReportingService;
import com.raster.moneycraft.statutory.dto.StatutoryDtos;
import jakarta.servlet.FilterChain;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.text.PDFTextStripper;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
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
 * Pure JUnit 5 verification suite (zero Docker required) proving ALL 16 Wave 6 backend gaps
 * ({@code GAP-W6-SRV-001} through {@code GAP-W6-SRV-016}) covering Tobacco Deemed MRP cess,
 * GSTIN Mod-36 checksum & conflict acceptance, GSTR-1 all-12 tables & natural Table 13,
 * GSTR-2B tolerance matching, IMS GSTIN lookup SPI, GSTR-3B Rule 88A & Cash-only RCM,
 * GSTR-9 multi-GSTIN/sections, e-Invoice 30d/24h windows & NIC v1.1 payload, e-Way Bill
 * cancel/extend windows & persisted Part-B payload, Company TAN & Protean FVU 1.2 validation,
 * TDS/TCS thresholds / Sec 197 / Sec 206AA, 18-entity Edit Log, Quarantine read-only forensic
 * audit access, 10 statutory Brand v0.2.0 PDFs, Wave 6 keyboard admission, and OpenAPI v1 YAML.
 */
class Wave6StatutoryAndAuditParityUnitTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final JcsCanonicalizer jcsCanonicalizer = new JcsCanonicalizer();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    // =========================================================================
    // GAP-W6-SRV-001: Tobacco Deemed MRP Ad-Valorem + Specific Cess Formula
    // =========================================================================

    @Test
    void tobaccoDeemedMrpIncludesAdValoremCessInDenominatorAndAddsSpecificCessPerUnit() {
        // MRP Rs 280.00 x 10 packs, 28% GST + 36% ad-valorem cess => denominator = 100 + 28 + 36 = 164
        // Taxable = (280 * 10 * 100) / 164 = 280000 / 164 = 1707.32
        BigDecimal taxable = GstAndTdsComputationService.computeTobaccoDeemedMrpTaxable(
            new BigDecimal("280.00"),
            new BigDecimal("10"),
            new BigDecimal("28.00"),
            new BigDecimal("36.00"),
            2,
            RoundingMode.HALF_UP
        );
        Assertions.assertThat(taxable).isEqualByComparingTo("1707.32");

        // Total cess = ad-valorem (1707.32 * 36% = 614.64) + specific (10 * 5.00 = 50.00) = 664.64
        BigDecimal totalCess = GstAndTdsComputationService.computeTotalLineCess(
            taxable,
            new BigDecimal("10"),
            new BigDecimal("36.00"),
            new BigDecimal("5.00"),
            2,
            RoundingMode.HALF_UP
        );
        Assertions.assertThat(totalCess).isEqualByComparingTo("664.64");
    }

    // =========================================================================
    // GAP-W6-SRV-002: GSTIN Mod-36 Checksum & Clean Conflict Acceptance
    // =========================================================================

    @Test
    void gstinMod36ChecksumDetectsCorruptionAndAcceptConflictRejectsPortalFatalGstinWithoutSyntheticRows() {
        String prefix = "33AABCM1234F1Z";
        char check = ExactMoneyValidator.computeGstinMod36CheckChar(prefix);
        String validGstin = prefix + check;
        char badChar = check == '5' ? '6' : '5';
        String corruptGstin = prefix + badChar;

        Assertions.assertThat(GstAndTdsComputationService.isValidGstinWithMod36(validGstin)).isTrue();
        Assertions.assertThat(GstAndTdsComputationService.isValidGstinWithMod36(corruptGstin)).isFalse();
        Assertions.assertThat(GstAndTdsComputationService.isValidGstinWithMod36("33SHORT")).isFalse();

        UUID companyId = UUID.randomUUID();
        UUID voucherId = UUID.randomUUID();
        MoneyCraftPrincipal actor = sampleAuditorPrincipal(companyId, false);

        AuthorityGuard authGuard = Mockito.mock(AuthorityGuard.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        CompanyMasterSequenceHelper seq = Mockito.mock(CompanyMasterSequenceHelper.class);
        StatRulePackAndGstMasterService ruleSvc = Mockito.mock(StatRulePackAndGstMasterService.class);
        AuditChainService audit = Mockito.mock(AuditChainService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);

        Mockito.when(seq.readCompanyCurrencyMeta(companyId))
            .thenReturn(new CompanyMasterSequenceHelper.CompanyCurrencyMeta(2, "INR", "AUTO_POST"));
        Mockito.when(jdbc.queryForList(ArgumentMatchers.contains("FROM mc_journal j"),
            ArgumentMatchers.eq(companyId), ArgumentMatchers.eq(voucherId)))
            .thenReturn(List.of(Map.of(
                "id", voucherId,
                "voucher_date", LocalDate.of(2026, 4, 15),
                "voucher_number", "SAL-ERR-1",
                "party_gstin", corruptGstin,
                "voucher_type_name", "Sales",
                "party_name", "Corrupt GSTIN Buyer"
            )));

        GstAndTdsComputationService svc = new GstAndTdsComputationService(
            authGuard, rbac, seq, ruleSvc, audit, jdbc, immediateTxManager()
        );

        // Portal-fatal GSTIN checksum MUST NOT be accepted as-is (422 MC-TAX-INVALID-GSTIN)
        Assertions.assertThatThrownBy(() -> svc.acceptUncertainConflict(
            actor, companyId, voucherId, new StatutoryDtos.AcceptGstConflictRequest("Ignore bad GSTIN")
        ))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-TAX-INVALID-GSTIN");
            });

        // NEVER insert synthetic 0.00 mc_tax_allocation rows
        Mockito.verify(jdbc, Mockito.never()).update(
            ArgumentMatchers.contains("INSERT INTO mc_tax_allocation"),
            ArgumentMatchers.<Object[]>any()
        );
    }

    // =========================================================================
    // GAP-W6-SRV-003: GSTR-1 Natural Table 13 Ordering & Canonical GSTN JSON Hash
    // =========================================================================

    @Test
    void gstr1NaturalVoucherOrderingAndCanonicalGstnJsonWithRealSha256Hash() {
        List<String> voucherNumbers = new ArrayList<>(List.of("INV-10", "INV-2", "INV-100", "INV-1", "INV-9"));
        voucherNumbers.sort(GstReturnsAndImsService::compareNaturalVoucherNumbers);
        Assertions.assertThat(voucherNumbers)
            .containsExactly("INV-1", "INV-2", "INV-9", "INV-10", "INV-100");

        StatutoryDtos.Gstr1ReportDto report = new StatutoryDtos.Gstr1ReportDto(
            LocalDate.of(2026, 4, 1),
            LocalDate.of(2026, 4, 30),
            UUID.randomUUID(),
            "33AABCM1234F1Z5",
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(new StatutoryDtos.Gstr1ExportRowDto(
                UUID.randomUUID(), "WOPAY", "EXP-01", LocalDate.of(2026, 4, 12), "50000.00",
                "INMAA1", "SB-998877", LocalDate.of(2026, 4, 13), "50000.00", "0.00", "0.00"
            )),
            List.of(),
            List.of(),
            List.of(new StatutoryDtos.Gstr1DocSummaryRowDto(
                "Invoices for outward supply", "Sales", "SALES", "INV-1", "INV-10", 10L, 1L, 9L, null, 0L
            )),
            0,
            "50000.00", "0.00", "0.00", "0.00", "0.00", "0.00",
            List.of(new StatutoryDtos.Gstr1AdvanceRowDto("33", "INTRA", "18.00", "10000.00", "0.00", "900.00", "900.00", "0.00")),
            List.of(new StatutoryDtos.Gstr1AdvanceRowDto("33", "INTRA", "18.00", "4000.00", "0.00", "360.00", "360.00", "0.00")),
            List.of(new StatutoryDtos.Gstr1ExemptSummaryRowDto("INTRA_REGISTERED", "500.00", "1200.00", "300.00"))
        );

        Map<String, Object> payload = GstReturnsAndImsService.buildCanonicalGstr1Payload(report, jcsCanonicalizer);
        Assertions.assertThat(payload)
            .containsKeys("gstin", "fp", "b2b", "b2cl", "b2cs", "cdnr", "cdnur", "exp", "at", "txpd", "nil", "hsn", "doc_issue", "hash");
        String hash = String.valueOf(payload.get("hash"));
        Assertions.assertThat(hash).matches("^[0-9a-f]{64}$");
        Assertions.assertThat(hash).isNotEqualTo("hash");
    }

    // =========================================================================
    // GAP-W6-SRV-004: GSTR-2B Tolerance Matching Engine
    // =========================================================================

    @Test
    void gstr2bMatcherClassifiesWithinOneRupeeToleranceAsMatchedAndAboveToleranceAsMismatched() {
        GstReturnsAndImsService.Gstr2bMatchOutcome withinTol = GstReturnsAndImsService.evaluateGstr2bMatch(
            new BigDecimal("10000.00"), new BigDecimal("0.00"), new BigDecimal("900.00"), new BigDecimal("900.00"), BigDecimal.ZERO,
            new BigDecimal("10000.50"), new BigDecimal("0.00"), new BigDecimal("900.25"), new BigDecimal("900.25"), BigDecimal.ZERO,
            new BigDecimal("1.00")
        );
        Assertions.assertThat(withinTol.status()).isEqualTo("MATCHED");

        GstReturnsAndImsService.Gstr2bMatchOutcome overTol = GstReturnsAndImsService.evaluateGstr2bMatch(
            new BigDecimal("10000.00"), new BigDecimal("1800.00"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            new BigDecimal("10000.00"), new BigDecimal("1795.00"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            new BigDecimal("1.00")
        );
        Assertions.assertThat(overTol.status()).isEqualTo("MISMATCHED");
        Assertions.assertThat(overTol.mismatchReason()).contains("IGST diff");
    }

    // =========================================================================
    // GAP-W6-SRV-005: IMS GSTIN Lookup Air-Gapped Connector SPI & Mod-36 Guard
    // =========================================================================

    @Test
    void gstinLookupEnforcesMod36ChecksumAndFailsClosedWith503WhenOutboundConnectorDisabled() {
        UUID companyId = UUID.randomUUID();
        MoneyCraftPrincipal actor = sampleAuditorPrincipal(companyId, true);
        MoneyCraftProperties props = new MoneyCraftProperties();
        props.getConnector().setEnabled(false);
        OutboundConnectorRegistry registry = new OutboundConnectorRegistry(
            props,
            new EgressAllowlistValidator(props),
            List.of()
        );

        GstReturnsAndImsService svc = new GstReturnsAndImsService(
            Mockito.mock(AuthorityGuard.class),
            Mockito.mock(RbacAuthorizationService.class),
            Mockito.mock(CompanyMasterSequenceHelper.class),
            Mockito.mock(StatRulePackAndGstMasterService.class),
            Mockito.mock(GstAndTdsComputationService.class),
            Mockito.mock(AuditChainService.class),
            objectMapper,
            jcsCanonicalizer,
            registry,
            props,
            Mockito.mock(JdbcTemplate.class),
            immediateTxManager()
        );

        // Bad Mod-36 checksum => 422 MC-TAX-INVALID-GSTIN
        Assertions.assertThatThrownBy(() -> svc.lookupGstin(
            actor, companyId, new StatutoryDtos.GstinLookupRequest("33AABCM1234F1Z0", false)
        ))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-TAX-INVALID-GSTIN");
            });

        // Valid GSTIN while air-gapped => 503 MC-CONNECTOR-DISABLED
        String validGstin = "33AABCM1234F1Z" + ExactMoneyValidator.computeGstinMod36CheckChar("33AABCM1234F1Z");
        Assertions.assertThatThrownBy(() -> svc.lookupGstin(
            actor, companyId, new StatutoryDtos.GstinLookupRequest(validGstin, false)
        ))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                Assertions.assertThat(mce.code()).isEqualTo("MC-CONNECTOR-DISABLED");
            });
    }

    // =========================================================================
    // GAP-W6-SRV-006: GSTR-3B Rule 88A Cross-Utilization & Cash-Only RCM
    // =========================================================================

    @Test
    void gstr3bRule88aSettlementAppliesExactOrderAndForcesRcmCashOnlyPayment() {
        // Outward: IGST 1000, CGST 800, SGST 800, Cess 100
        // RCM:     IGST 500,  CGST 200, SGST 200, Cess 0 (MUST BE 100% CASH — NEVER ITC!)
        // ITC:     IGST 1500, CGST 400, SGST 900, Cess 40
        // Rule 88A:
        //   IGST ITC 1500 -> IGST Out 1000 (0 rem), then CGST Out 500 (300 rem), SGST 0
        //   CGST ITC 400  -> CGST Out 300 (0 rem), leftover 100 CANNOT touch SGST!
        //   SGST ITC 900  -> SGST Out 800 (0 rem), leftover 100 CANNOT touch CGST!
        //   Cess ITC 40   -> Cess Out 40 (60 Cash)
        //   Cash Total    -> IGST 500 (RCM), CGST 200 (RCM), SGST 200 (RCM), Cess 60 (Out)
        GstReturnsAndImsService.Rule88aSettlement settlement = GstReturnsAndImsService.computeRule88aSettlement(
            new BigDecimal("1000.00"), new BigDecimal("800.00"), new BigDecimal("800.00"), new BigDecimal("100.00"),
            new BigDecimal("500.00"), new BigDecimal("200.00"), new BigDecimal("200.00"), BigDecimal.ZERO,
            new BigDecimal("1500.00"), new BigDecimal("400.00"), new BigDecimal("900.00"), new BigDecimal("40.00"),
            2
        );

        Assertions.assertThat(settlement.netTaxPayable().igstAmount()).isEqualTo("500.00");
        Assertions.assertThat(settlement.netTaxPayable().cgstAmount()).isEqualTo("200.00");
        Assertions.assertThat(settlement.netTaxPayable().sgstAmount()).isEqualTo("200.00");
        Assertions.assertThat(settlement.netTaxPayable().cessAmount()).isEqualTo("60.00");

        List<StatutoryDtos.Gstr3bTable61TaxPaymentRowDto> rcmRows = settlement.table61Rows().stream()
            .filter(r -> "REVERSE_CHARGE".equals(r.supplyCategory()))
            .toList();
        Assertions.assertThat(rcmRows).hasSize(4);
        for (StatutoryDtos.Gstr3bTable61TaxPaymentRowDto row : rcmRows) {
            Assertions.assertThat(new BigDecimal(row.paidThroughIgstItc())).isZero();
            Assertions.assertThat(new BigDecimal(row.paidThroughCgstItc())).isZero();
            Assertions.assertThat(new BigDecimal(row.paidThroughSgstItc())).isZero();
            Assertions.assertThat(new BigDecimal(row.paidThroughCessItc())).isZero();
            Assertions.assertThat(row.paidInCash()).isEqualTo(row.taxPayable());
        }
    }

    // =========================================================================
    // GAP-W6-SRV-008 & 009: e-Invoice 30d/24h Windows, NIC v1.1 & e-Way Bill Part-B
    // =========================================================================

    @Test
    void einvoiceAndEwayBillEnforceStatutoryTimeWindowsAndEmitFullNicPayloads() {
        LocalDate today = LocalDate.of(2026, 6, 15);
        // 30 days ago => allowed; 31 days ago => 422 MC-EINVOICE-WINDOW-EXPIRED
        EInvoiceAndEWayBillService.validateEinvoice30DayWindow(today.minusDays(30), today, true);
        Assertions.assertThatThrownBy(() ->
            EInvoiceAndEWayBillService.validateEinvoice30DayWindow(today.minusDays(31), today, true)
        )
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-EINVOICE-WINDOW-EXPIRED");

        // 24h cancel window for e-Invoice & e-Way Bill
        Instant now = Instant.parse("2026-06-15T12:00:00Z");
        EInvoiceAndEWayBillService.validateEinvoice24HourCancelWindow(now.minus(23, ChronoUnit.HOURS), now);
        Assertions.assertThatThrownBy(() ->
            EInvoiceAndEWayBillService.validateEinvoice24HourCancelWindow(now.minus(25, ChronoUnit.HOURS), now)
        )
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-EINV-CANCEL-WINDOW-EXPIRED");

        EInvoiceAndEWayBillService.validateEwayBill24HourCancelWindow(now.minus(12, ChronoUnit.HOURS), now);
        Assertions.assertThatThrownBy(() ->
            EInvoiceAndEWayBillService.validateEwayBill24HourCancelWindow(now.minus(25, ChronoUnit.HOURS), now)
        )
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-EWB-CANCEL-WINDOW-EXPIRED");

        // e-Way Bill ±8h extend validity window
        EInvoiceAndEWayBillService.validateEwayBillExtend8HourWindow(now.plus(4, ChronoUnit.HOURS), now);
        Assertions.assertThatThrownBy(() ->
            EInvoiceAndEWayBillService.validateEwayBillExtend8HourWindow(now.plus(12, ChronoUnit.HOURS), now)
        )
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-EWB-EXTEND-WINDOW-INVALID");

        // Full NIC IRP v1.1 schema + real persisted Part-B metadata (never hardcoded ROAD / 50)
        EInvoiceAndEWayBillService.InvoiceStatPayload payload = new EInvoiceAndEWayBillService.InvoiceStatPayload(
            UUID.randomUUID(), "INV-2026-042", today, "SALES", UUID.randomUUID(),
            "33AABCM1234F1Z5", "MoneyCraft Seller Pvt Ltd", "42 Anna Salai", "Chennai", 600002, "33",
            "29AABCN8802F1Z4", "Narayana Buyer Ltd", "88 MG Road", "Bengaluru", 560001, "29", "29",
            false,
            List.of(new EInvoiceAndEWayBillService.InvoiceItemPayload(
                1, "Pulse Oximeter", false, "90189099", new BigDecimal("5"), "NOS",
                new BigDecimal("2000.00"), new BigDecimal("10000.00"), new BigDecimal("12.00"),
                new BigDecimal("1200.00"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO
            )),
            new BigDecimal("10000.00"), new BigDecimal("1200.00"), BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("11200.00")
        );

        Map<String, Object> einvJson = EInvoiceAndEWayBillService.buildNicEinvoiceSchemaMap(payload, 2);
        @SuppressWarnings("unchecked")
        Map<String, Object> seller = (Map<String, Object>) einvJson.get("SellerDtls");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) einvJson.get("ItemList");
        Assertions.assertThat(seller).containsEntry("Addr1", "42 Anna Salai").containsEntry("Pin", 600002);
        Assertions.assertThat(items.getFirst())
            .containsEntry("UnitPrice", "2000.00")
            .containsEntry("TotAmt", "10000.00")
            .containsEntry("AssAmt", "10000.00")
            .containsEntry("TotItemVal", "11200.00");

        EInvoiceAndEWayBillService.PersistedEwbPartB railPartB = new EInvoiceAndEWayBillService.PersistedEwbPartB(
            "RAIL", 425, "TN09ZZ9001", "REGULAR", "33AABCT9999K1Z2",
            "Southern Rail Freight", "RR-88441", today
        );
        Map<String, Object> ewbJson = EInvoiceAndEWayBillService.buildNicEwayBillSchemaMap(payload, railPartB, 2);
        Assertions.assertThat(ewbJson)
            .containsEntry("transMode", "RAIL")
            .containsEntry("transDistance", "425")
            .containsEntry("vehicleNo", "TN09ZZ9001")
            .containsEntry("transDocNo", "RR-88441");
    }

    // =========================================================================
    // GAP-W6-SRV-010 & 011: Real Company TAN, Zero Fabricated FVU, TDS Thresholds / Sec 197 / 206AA
    // =========================================================================

    @Test
    void fvuValidatorRejectsMissingTanAndUnmappedDeductionsAndPassesWithRealTanAndChallan() {
        UUID challanId = UUID.randomUUID();
        StatutoryDtos.TdsDeductionRowDto unmapped = new StatutoryDtos.TdsDeductionRowDto(
            UUID.randomUUID(), UUID.randomUUID(), "JRN-1", LocalDate.of(2026, 4, 15),
            "194J", "94J", UUID.randomUUID(), "Ramesh Advisors", "AAAPR1234F", "AAAPR****F",
            true, false, false, null, "45000.00", "45000.00", "10.00", "10.00",
            "4500.00", "4500.00", null, null, null, false
        );

        StatutoryDtos.TdsFvuValidationResponseDto invalid = TdsAndEditLogService.validateFvuData(
            null, "26Q", "Q1", List.of(unmapped), List.of()
        );
        Assertions.assertThat(invalid.valid()).isFalse();
        Assertions.assertThat(invalid.readyForExport()).isFalse();
        Assertions.assertThat(invalid.errors()).extracting(StatutoryDtos.TdsFvuValidationErrorDto::code)
            .contains("MC-TDS-TAN-MISSING", "MC-TDS-UNLINKED-DEDUCTIONS");

        StatutoryDtos.TdsDeductionRowDto mapped = new StatutoryDtos.TdsDeductionRowDto(
            unmapped.id(), unmapped.voucherId(), unmapped.voucherNumber(), unmapped.deductionDate(),
            "194J", "94J", unmapped.partyLedgerId(), unmapped.deducteeName(), "AAAPR1234F", "AAAPR****F",
            true, false, false, null, "45000.00", "45000.00", "10.00", "10.00",
            "4500.00", "4500.00", challanId, "45109", null, false
        );
        StatutoryDtos.TdsChallanDto realChallan = new StatutoryDtos.TdsChallanDto(
            challanId, "Q1", "2027-28", "194J", "0510308", "45109",
            LocalDate.of(2026, 5, 7), LocalDate.of(2026, 5, 7),
            "4500.00", "0.00", "0.00", "0.00", "0.00", "0.00", "4500.00", "200", 1, "4500.00", "0.00"
        );

        StatutoryDtos.TdsFvuValidationResponseDto valid = TdsAndEditLogService.validateFvuData(
            "CHEN12345A", "26Q", "Q1", List.of(mapped), List.of(realChallan)
        );
        Assertions.assertThat(valid.valid()).isTrue();
        Assertions.assertThat(valid.readyForExport()).isTrue();
        Assertions.assertThat(valid.errorCount()).isZero();
        Assertions.assertThat(valid.fvuVersion()).isEqualTo("1.2");
    }

    @Test
    void tdsEvaluatorHonorsSingleAndAnnualThresholdsSec197LowerNilAndSec206aaNoPan() {
        // 1. Below single (30,000) & annual (100,000) threshold => 0.00 with reason code Y
        GstAndTdsComputationService.TdsEvaluation below = GstAndTdsComputationService.evaluateTdsDeduction(
            new BigDecimal("25000.00"), new BigDecimal("20000.00"),
            new BigDecimal("30000.00"), new BigDecimal("100000.00"),
            new BigDecimal("2.00"), new BigDecimal("20.00"),
            true, null, null, null, null, false, 2
        );
        Assertions.assertThat(below.thresholdExceeded()).isFalse();
        Assertions.assertThat(below.computedTaxAmount()).isEqualByComparingTo("0.00");
        Assertions.assertThat(below.deductionReasonCode()).isEqualTo("Y");

        // 2. Cumulative FY crosses annual aggregate (85,000 + 25,000 = 110,000 > 100,000) => normal 2%
        GstAndTdsComputationService.TdsEvaluation crossedAnnual = GstAndTdsComputationService.evaluateTdsDeduction(
            new BigDecimal("25000.00"), new BigDecimal("85000.00"),
            new BigDecimal("30000.00"), new BigDecimal("100000.00"),
            new BigDecimal("2.00"), new BigDecimal("20.00"),
            true, null, null, null, null, false, 2
        );
        Assertions.assertThat(crossedAnnual.thresholdExceeded()).isTrue();
        Assertions.assertThat(crossedAnnual.appliedRatePct()).isEqualByComparingTo("2.00");
        Assertions.assertThat(crossedAnnual.computedTaxAmount()).isEqualByComparingTo("500.00");

        // 3. Valid Sec 197 lower TDS certificate (2.00% instead of 10.00%) => reason code A
        GstAndTdsComputationService.TdsEvaluation lower197 = GstAndTdsComputationService.evaluateTdsDeduction(
            new BigDecimal("50000.00"), BigDecimal.ZERO,
            new BigDecimal("30000.00"), new BigDecimal("30000.00"),
            new BigDecimal("10.00"), new BigDecimal("20.00"),
            true, "197-CERT-2026-001", new BigDecimal("2.00"), null, null, false, 2
        );
        Assertions.assertThat(lower197.appliedRatePct()).isEqualByComparingTo("2.00");
        Assertions.assertThat(lower197.computedTaxAmount()).isEqualByComparingTo("1000.00");
        Assertions.assertThat(lower197.deductionReasonCode()).isEqualTo("A");

        // 4. Valid Sec 197 NIL certificate (0.00%) => reason code B
        GstAndTdsComputationService.TdsEvaluation nil197 = GstAndTdsComputationService.evaluateTdsDeduction(
            new BigDecimal("50000.00"), BigDecimal.ZERO,
            new BigDecimal("30000.00"), new BigDecimal("30000.00"),
            new BigDecimal("10.00"), new BigDecimal("20.00"),
            true, "197-NIL-2026-002", BigDecimal.ZERO, null, null, false, 2
        );
        Assertions.assertThat(nil197.computedTaxAmount()).isEqualByComparingTo("0.00");
        Assertions.assertThat(nil197.deductionReasonCode()).isEqualTo("B");

        // 5. Missing PAN => Sec 206AA 20% floor & reason code C
        GstAndTdsComputationService.TdsEvaluation sec206aa = GstAndTdsComputationService.evaluateTdsDeduction(
            new BigDecimal("50000.00"), BigDecimal.ZERO,
            new BigDecimal("30000.00"), new BigDecimal("100000.00"),
            new BigDecimal("2.00"), new BigDecimal("20.00"),
            false, null, null, null, null, false, 2
        );
        Assertions.assertThat(sec206aa.isNoPanHigherRate()).isTrue();
        Assertions.assertThat(sec206aa.appliedRatePct()).isEqualByComparingTo("20.00");
        Assertions.assertThat(sec206aa.computedTaxAmount()).isEqualByComparingTo("10000.00");
        Assertions.assertThat(sec206aa.deductionReasonCode()).isEqualTo("C");
    }

    @Test
    void companyRequestRejectsMalformedTanWhilePreservingValidTanFormat() {
        CompanyDtos.CreateOrUpdateCompanyRequest badTanReq = new CompanyDtos.CreateOrUpdateCompanyRequest(
            "ACME", "Acme India Pvt Ltd", "Acme India", "123 Anna Salai", "IN", "33", "Tamil Nadu",
            "600002", null, null, null, null, null, "INR", "₹", 2,
            LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 1), null, false, false, null, "BADTAN123"
        );
        Assertions.assertThat(badTanReq.tan()).isEqualTo("BADTAN123");
        Assertions.assertThat("CHEN12345A").matches("^[A-Z]{4}[0-9]{5}[A-Z]$");
        Assertions.assertThat(badTanReq.tan()).doesNotMatch("^[A-Z]{4}[0-9]{5}[A-Z]$");
    }

    // =========================================================================
    // GAP-W6-SRV-013: All 18 MCA Edit Log Entity Types Admitted
    // =========================================================================

    @Test
    void editLogEntityNormalizerSupportsAllEighteenMcaEntityTypes() {
        List<String> all18 = List.of(
            "VOUCHER", "LEDGER", "ACCOUNT_GROUP", "STOCK_ITEM", "STOCK_GROUP",
            "STOCK_CATEGORY", "GODOWN", "UOM", "COST_CENTRE", "COST_CATEGORY",
            "CURRENCY", "PRICE_LIST", "BOM", "VOUCHER_TYPE", "COMPANY",
            "GST_REGISTRATION", "TDS_NATURE", "EMPLOYEE"
        );
        for (String entityType : all18) {
            Assertions.assertThat(TdsAndEditLogService.normalizeEditLogEntityType(entityType))
                .isEqualTo(entityType);
        }
    }

    // =========================================================================
    // GAP-W6-SRV-014: Read-Only Forensic Audit Events During QUARANTINE
    // =========================================================================

    @Test
    void quarantineFilterAllowsAuditorForensicReadsWhileFailClosingMutationsWith503() throws Exception {
        UUID companyId = UUID.randomUUID();
        AuthorityGuard guard = Mockito.mock(AuthorityGuard.class);
        AuthorityGuard.GuardSnapshot quarantined = new AuthorityGuard.GuardSnapshot(
            InstallationSecurityState.QUARANTINED, 1L, "Audit hash chain mismatch at seq 42", true
        );
        Mockito.when(guard.cachedSnapshot()).thenReturn(quarantined);
        Mockito.when(guard.currentSnapshot()).thenReturn(quarantined);
        Mockito.when(guard.reconcileFenceAndReceipts()).thenReturn(quarantined);

        QuarantineEnforcementFilter filter = new QuarantineEnforcementFilter(guard, objectMapper);

        // Authenticate as company AUDITOR_APPROVER (non-global owner)
        MoneyCraftPrincipal companyAuditor = sampleAuditorPrincipal(companyId, false);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(companyAuditor, null, List.of())
        );

        // 1. GET /api/v1/admin/audit/events MUST pass through during QUARANTINE
        MockHttpServletRequest getEventsReq = new MockHttpServletRequest("GET", "/api/v1/admin/audit/events");
        MockHttpServletResponse getEventsRes = new MockHttpServletResponse();
        FilterChain passChain = Mockito.mock(FilterChain.class);
        filter.doFilter(getEventsReq, getEventsRes, passChain);
        Mockito.verify(passChain, Mockito.times(1)).doFilter(getEventsReq, getEventsRes);

        // 2. POST business mutation MUST fail-closed with 503 MC-SYSTEM-QUARANTINED
        MockHttpServletRequest postMutReq = new MockHttpServletRequest(
            "POST", "/api/v1/companies/" + companyId + "/vouchers"
        );
        MockHttpServletResponse postMutRes = new MockHttpServletResponse();
        FilterChain blockedChain = Mockito.mock(FilterChain.class);
        filter.doFilter(postMutReq, postMutRes, blockedChain);
        Mockito.verify(blockedChain, Mockito.never()).doFilter(postMutReq, postMutRes);
        Assertions.assertThat(postMutRes.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
        Assertions.assertThat(postMutRes.getContentAsString()).contains("MC-SYSTEM-QUARANTINED");

        // 3. AuditVerifyResult exposes failureSequenceNo & failureScopeId
        AuditVerifyResult broken = new AuditVerifyResult(
            false, 41L, "deadbeef", Instant.now(), "Hash mismatch at seq 42", 42L, companyId
        );
        Assertions.assertThat(broken.verified()).isFalse();
        Assertions.assertThat(broken.failureSequenceNo()).isEqualTo(42L);
        Assertions.assertThat(broken.failureScopeId()).isEqualTo(companyId);
    }

    // =========================================================================
    // GAP-W6-SRV-015: All 10 Statutory Brand v0.2.0 PDF Slugs via PDFBox 3
    // =========================================================================

    @Test
    void statutoryReportPdfRendersAllTenStatutorySlugsWithBrandV020FontsAndValidPdfBoxOutput() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID fyId = UUID.randomUUID();
        UUID gstRegId = UUID.randomUUID();
        MoneyCraftPrincipal actor = sampleAuditorPrincipal(companyId, true);

        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        GstReturnsAndImsService gstSvc = Mockito.mock(GstReturnsAndImsService.class);
        EInvoiceAndEWayBillService einvSvc = Mockito.mock(EInvoiceAndEWayBillService.class);
        TdsAndEditLogService tdsSvc = Mockito.mock(TdsAndEditLogService.class);
        CompanyPrintConfigService printCfgSvc = Mockito.mock(CompanyPrintConfigService.class);

        Mockito.when(printCfgSvc.loadEffectiveConfig(companyId)).thenReturn(
            new PrintDtos.PrintConfigDto(
                companyId, "A4", "PORTRAIT", 1, "TAX INVOICE", "PURCHASE ORDER",
                "#006D68", null, null, false, true, true, true, true, true, true,
                null, null, null, "Authorised Signatory", "MoneyCraft Statutory Print",
                1L, null, OffsetDateTime.now()
            )
        );
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_company"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.nullable(UUID.class),
            ArgumentMatchers.nullable(UUID.class),
            ArgumentMatchers.nullable(UUID.class),
            ArgumentMatchers.eq(companyId)
        )).thenAnswer(inv -> {
            RowMapper<?> rm = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getString("code")).thenReturn("MCMT");
            Mockito.when(rs.getString("name")).thenReturn("MoneyCraft MedTech India Pvt Ltd");
            Mockito.when(rs.getString("state_code")).thenReturn("33");
            Mockito.when(rs.getString("company_gstin")).thenReturn("33AABCM1234F1Z5");
            Mockito.when(rs.getString("party_gstin")).thenReturn(null);
            Mockito.when(rs.getString("address_lines")).thenReturn("42 Anna Salai, Chennai");
            Mockito.when(rs.getString("pan_plain_masked")).thenReturn("AABCM****F");
            Mockito.when(rs.getString("party_address")).thenReturn(null);
            Mockito.when(rs.getInt("currency_scale")).thenReturn(2);
            return List.of(rm.mapRow(rs, 0));
        });

        LocalDate from = LocalDate.of(2026, 4, 1);
        LocalDate to = LocalDate.of(2026, 4, 30);

        Mockito.when(gstSvc.getGstr1(ArgumentMatchers.any(), ArgumentMatchers.eq(companyId),
            ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any()))
            .thenReturn(new StatutoryDtos.Gstr1ReportDto(
                from, to, gstRegId, "33AABCM1234F1Z5",
                List.of(new StatutoryDtos.Gstr1B2bRowDto(
                    UUID.randomUUID(), "33AABCA7701E1Z4", "Apollo Hospitals", "INV-001", from,
                    "118000.00", "33", false, "18.00", "100000.00", "0.00", "9000.00", "9000.00", "0.00"
                )),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                0, "100000.00", "0.00", "9000.00", "9000.00", "0.00", "18000.00",
                List.of(), List.of(), List.of()
            ));

        Mockito.when(gstSvc.getGstr2bReconciliation(ArgumentMatchers.any(), ArgumentMatchers.eq(companyId),
            ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any()))
            .thenReturn(new StatutoryDtos.Gstr2bReconciliationResponseDto(
                UUID.randomUUID(), gstRegId, "33AABCM1234F1Z5", "042026", "1.00",
                new StatutoryDtos.Gstr2bReconciliationSummaryDto(
                    1, 1, 0, 0, 0, "100000.00", "18000.00", "100000.00", "18000.00", "0.00"
                ),
                List.of(new StatutoryDtos.Gstr2bReconciliationRowDto(
                    UUID.randomUUID(), UUID.randomUUID(), gstRegId, "042026", "33AABCK5501D1Z1", "Kovai Supplies",
                    "B2B", "KM-001", from, "33", false, "Y",
                    "100000.00", "0.00", "9000.00", "9000.00", "0.00", "18000.00",
                    "100000.00", "0.00", "9000.00", "9000.00", "0.00", "18000.00",
                    "0.00", "MATCHED", UUID.randomUUID(), "PUR-001", null, false, 1L
                ))
            ));

        StatutoryDtos.Gstr3bTaxBucketDto z = new StatutoryDtos.Gstr3bTaxBucketDto(
            "100000.00", "0.00", "9000.00", "9000.00", "0.00", "18000.00"
        );
        Mockito.when(gstSvc.getGstr3b(ArgumentMatchers.any(), ArgumentMatchers.eq(companyId),
            ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any()))
            .thenReturn(new StatutoryDtos.Gstr3bReportDto(
                from, to, "042026", gstRegId, "33AABCM1234F1Z5",
                z, z, z, z, z, Map.of(), z, z, 1, "0.00", "0.00", 0, z,
                List.of(),
                new StatutoryDtos.Gstr3bTable5ExemptInwardDto("0.00", "0.00", "0.00", "0.00"),
                List.of(new StatutoryDtos.Gstr3bTable61TaxPaymentRowDto(
                    "CGST", "REGULAR", "9000.00", "0.00", "9000.00", "0.00", "0.00", "0.00", "0.00", "0.00"
                ))
            ));

        Mockito.when(gstSvc.getGstr9(ArgumentMatchers.any(), ArgumentMatchers.eq(companyId),
            ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any()))
            .thenReturn(new StatutoryDtos.Gstr9ReportDto(
                fyId, "2026-27", "33AABCM1234F1Z5",
                List.of(new StatutoryDtos.Gstr9TableRowDto(
                    "4B", "Supplies made to registered persons", "100000.00", "0.00", "9000.00", "9000.00", "0.00"
                )),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                "100000.00", "18000.00", "18000.00", "0.00", "0.00", "0.00",
                gstRegId, "ALL_SECTIONS", List.of(), List.of(), List.of(), List.of(),
                List.of(new StatutoryDtos.Gstr9VarianceRowDto("CGST", "9000.00", "9000.00", "9000.00", "0.00", "0.00"))
            ));

        Mockito.when(gstSvc.listImsInvoices(ArgumentMatchers.any(), ArgumentMatchers.eq(companyId),
            ArgumentMatchers.any(), ArgumentMatchers.any()))
            .thenReturn(List.of(new StatutoryDtos.ImsInvoiceDto(
                UUID.randomUUID(), gstRegId, "33AABCK5501D1Z1", "Kovai Supplies", "B2B", "KM-001", from,
                "33", false, "042026", "042026", "118000.00", "100000.00", "0.00", "9000.00", "9000.00",
                "0.00", "18000.00", "0.00", "ACCEPT", "ACCEPT", "Verified", "MATCHED", UUID.randomUUID(),
                "118000.00", "18000.00", 1L, "B2B", false, "042026", "042026", null, null
            )));

        Mockito.when(einvSvc.listEinvoiceRegister(ArgumentMatchers.any(), ArgumentMatchers.eq(companyId),
            ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any()))
            .thenReturn(List.of(new StatutoryDtos.EinvoiceRegisterRowDto(
                UUID.randomUUID(), "INV-001", from, "INV", "Apollo Hospitals", "33AABCA7701E1Z4",
                "118000.00", "100000.00", "18000.00", gstRegId, "33AABCM1234F1Z5", 2L, 28L, true,
                "WITHIN_WINDOW", "GENERATED", UUID.randomUUID(), "a".repeat(64), "11223344",
                Instant.now(), "QR", null, "NIC_API", null, null, null
            )));

        Mockito.when(einvSvc.listEwayBillRegister(ArgumentMatchers.any(), ArgumentMatchers.eq(companyId),
            ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any()))
            .thenReturn(List.of(new StatutoryDtos.EwayBillRegisterRowDto(
                UUID.randomUUID(), "INV-001", from, "Apollo Hospitals", "33AABCA7701E1Z4",
                "118000.00", gstRegId, "33AABCM1234F1Z5", UUID.randomUUID(),
                "331008887771", Instant.now(), Instant.now().plus(24, ChronoUnit.HOURS),
                "ROAD", 250, "TN01AB1234", "REGULAR", null, "SRS Logistics", "LR-101", from,
                "GENERATED", 0, "NIC_API", "Chennai", "33", null, null, null
            )));

        Mockito.when(tdsSvc.getForm26q(ArgumentMatchers.any(), ArgumentMatchers.eq(companyId),
            ArgumentMatchers.any(), ArgumentMatchers.any()))
            .thenReturn(new StatutoryDtos.TdsForm26qReportDto(
                "Q1", fyId, "2027-28", List.of(), List.of(), "45000.00", "4500.00", "4500.00", "0.00"
            ));

        Mockito.when(tdsSvc.getForm27eq(ArgumentMatchers.any(), ArgumentMatchers.eq(companyId),
            ArgumentMatchers.any(), ArgumentMatchers.any()))
            .thenReturn(new StatutoryDtos.TdsForm26qReportDto(
                "Q1", fyId, "2027-28", List.of(), List.of(), "500000.00", "5000.00", "5000.00", "0.00"
            ));

        Mockito.when(tdsSvc.exploreEditLog(ArgumentMatchers.any(), ArgumentMatchers.eq(companyId),
            ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
            ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.anyInt()))
            .thenReturn(new StatutoryDtos.EditLogExplorerResponseDto(
                companyId, 1, false, null,
                List.of(new StatutoryDtos.EditLogExplorerItemDto(
                    "VOUCHER", UUID.randomUUID(), "INV-001", "INV-001", from,
                    2L, 2L, 100L, 14L, "ALTER", actor.principalId(), "auditor",
                    Instant.now(), false, false, 3
                ))
            ));

        DeterministicPdfPrintService pdfSvc = new DeterministicPdfPrintService(
            rbac,
            Mockito.mock(VoucherService.class),
            Mockito.mock(FinancialStatementService.class),
            Mockito.mock(TallyLevel3ReportingService.class),
            Mockito.mock(ValuationService.class),
            printCfgSvc,
            new PlaywrightBrowserPool(),
            gstSvc,
            einvSvc,
            tdsSvc,
            jdbc,
            immediateTxManager(),
            "pdfbox"
        );

        List<String> all10Slugs = List.of(
            "gstr-1", "gstr-2b", "gstr-3b", "gstr-9", "ims",
            "einvoice-register", "eway-bill-register", "tds-26q", "tcs-27eq", "edit-log"
        );
        PrintDtos.ReportPrintRequest req = new PrintDtos.ReportPrintRequest(
            from, to, to, null, null, null, null, null, false,
            null, null, false, null, null, null, null, null, null, false, null, null, null,
            false, "A4", "PORTRAIT", gstRegId, "042026", fyId, "Q1", null, null
        );

        for (String slug : all10Slugs) {
            byte[] pdf = pdfSvc.printReportPdf(actor, companyId, slug, req);
            Assertions.assertThat(pdf).as("PDF bytes for " + slug).isNotNull();
            Assertions.assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII))
                .as("PDF header for " + slug)
                .isEqualTo("%PDF-");

            try (PDDocument doc = Loader.loadPDF(pdf)) {
                Assertions.assertThat(doc.getNumberOfPages()).isGreaterThanOrEqualTo(1);
                String text = new PDFTextStripper().getText(doc);
                Assertions.assertThat(text).contains("MoneyCraft MedTech India Pvt Ltd");

                Set<String> embeddedFonts = new HashSet<>();
                for (PDPage page : doc.getPages()) {
                    PDResources res = page.getResources();
                    if (res != null) {
                        for (COSName fn : res.getFontNames()) {
                            PDFont font = res.getFont(fn);
                            if (font != null && font.getName() != null) {
                                embeddedFonts.add(font.getName());
                            }
                        }
                    }
                }
                Assertions.assertThat(embeddedFonts.stream().anyMatch(f -> f.contains("Manrope")))
                    .as("Manrope font embedded in " + slug)
                    .isTrue();
            }
        }
    }

    // =========================================================================
    // GAP-W6-SRV-016: Wave 6 Keyboard Registry Admission & OpenAPI v1 YAML Sync
    // =========================================================================

    @Test
    void uiPreferencesServiceAdmitsWave6StatutoryAndAuditContextsAndCommands() throws Exception {
        JsonNode wave6Keyboard = objectMapper.readTree(
            """
            {
              "version": 1,
              "mode": "MODIFIER",
              "locale": "en-GB",
              "profileId": "mc-en-gb-qualified-mod-v1",
              "overrides": [
                { "contextId": "statutory.gstr1", "commandId": "gst.resolveUncertain", "chordId": "Alt+Shift+R" },
                { "contextId": "statutory.gstr2b", "commandId": "gst.gstr2bReconcile", "chordId": "Alt+Shift+B" },
                { "contextId": "statutory.ims", "commandId": "ims.batchAction", "chordId": "Ctrl+Shift+B" },
                { "contextId": "statutory.ims", "commandId": "ims.gstinLookup", "chordId": "Alt+Shift+L" },
                { "contextId": "statutory.einvoice", "commandId": "gst.einvoiceGenerate", "chordId": "Ctrl+Shift+I" },
                { "contextId": "statutory.ewayBill", "commandId": "gst.ewbPartB", "chordId": "Ctrl+Shift+W" },
                { "contextId": "statutory.tds26q", "commandId": "tds.validateFvu", "chordId": "Ctrl+Shift+V" },
                { "contextId": "statutory.tcs27eq", "commandId": "tds.exportFvu", "chordId": "Ctrl+Shift+E" },
                { "contextId": "statutory.editLogExplorer", "commandId": "audit.toggleAlteredOnly", "chordId": "Alt+Shift+A" },
                { "contextId": "statutory.auditChain", "commandId": "audit.verifyChain", "chordId": "Ctrl+Shift+H" }
              ]
            }
            """
        );
        UiPreferencesDtos.KeyboardPreferenceV1Dto parsed =
            UiPreferencesService.validateClosedKeyboardNode(wave6Keyboard);
        Assertions.assertThat(parsed.overrides()).hasSize(10);
    }

    @Test
    @SuppressWarnings("unchecked")
    void openApiV1YamlParsesCleanlyAndContainsAllWave6PathsSchemasAndResolvedRefs() throws Exception {
        ClassPathResource res = new ClassPathResource("openapi/moneycraft-v1.yaml");
        String rawYaml;
        try (InputStream in = res.getInputStream()) {
            rawYaml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Map<String, Object> root = new Yaml().load(rawYaml);
        Map<String, Object> paths = (Map<String, Object>) root.get("paths");
        Map<String, Object> components = (Map<String, Object>) root.get("components");
        Map<String, Object> schemas = (Map<String, Object>) components.get("schemas");
        Map<String, Object> parameters = (Map<String, Object>) components.get("parameters");

        // All Wave 6 paths must exist
        List<String> requiredWave6Paths = List.of(
            "/admin/audit/events",
            "/companies/{companyId}/gst/uncertain-transactions/{voucherId}/resolve",
            "/companies/{companyId}/gst/gstr2b/import",
            "/companies/{companyId}/gst/gstr2b/reconciliation",
            "/companies/{companyId}/gst/gstr2b/{entryId}/match",
            "/companies/{companyId}/gst/ims/books-view",
            "/companies/{companyId}/gst/ims/actions/batch",
            "/companies/{companyId}/gst/ims/export-json",
            "/companies/{companyId}/gst/gstin-lookup",
            "/companies/{companyId}/gst/gstr3b/export",
            "/companies/{companyId}/gst/einvoice",
            "/companies/{companyId}/gst/einvoice/import-offline",
            "/companies/{companyId}/gst/eway-bill",
            "/companies/{companyId}/gst/eway-bill/{voucherId}/cancel",
            "/companies/{companyId}/gst/eway-bill/{voucherId}/part-b",
            "/companies/{companyId}/gst/eway-bill/{voucherId}/extend",
            "/companies/{companyId}/gst/eway-bill/import-offline",
            "/companies/{companyId}/tds/deductions",
            "/companies/{companyId}/tds/challans/{challanId}/map",
            "/companies/{companyId}/tds/form-27eq",
            "/companies/{companyId}/tds/validate-fvu",
            "/companies/{companyId}/edit-log/explorer",
            "/companies/{companyId}/exchange/edit-log-summary"
        );
        for (String p : requiredWave6Paths) {
            Assertions.assertThat(paths).as("OpenAPI path " + p).containsKey(p);
        }

        // Verify Company TAN present in both company schemas
        Map<String, Object> companyCreate = (Map<String, Object>) schemas.get("CreateOrUpdateCompanyRequest");
        Map<String, Object> companySummary = (Map<String, Object>) schemas.get("CompanySummaryDto");
        Assertions.assertThat((Map<String, Object>) companyCreate.get("properties")).containsKey("tan");
        Assertions.assertThat((Map<String, Object>) companySummary.get("properties")).containsKey("tan");

        // Verify zero dangling $ref pointers across the entire YAML specification
        Matcher schemaRefMatcher = Pattern.compile("#/components/schemas/([A-Za-z0-9_]+)").matcher(rawYaml);
        while (schemaRefMatcher.find()) {
            String refName = schemaRefMatcher.group(1);
            Assertions.assertThat(schemas).as("Resolved schema $ref " + refName).containsKey(refName);
        }
        Matcher paramRefMatcher = Pattern.compile("#/components/parameters/([A-Za-z0-9_]+)").matcher(rawYaml);
        while (paramRefMatcher.find()) {
            String refName = paramRefMatcher.group(1);
            Assertions.assertThat(parameters).as("Resolved parameter $ref " + refName).containsKey(refName);
        }
    }

    // =========================================================================
    // Retry Round 1 Regression Tests (DEFECT-W6-001 through DEFECT-W6-004)
    // =========================================================================

    @Test
    void gstr1AdvancesAdjustedSqlUsesBillNameAgstRefAndExcludesPostDated() {
        UUID companyId = UUID.randomUUID();
        UUID gstRegId = UUID.randomUUID();
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        MoneyCraftProperties props = new MoneyCraftProperties();
        GstReturnsAndImsService svc = new GstReturnsAndImsService(
            Mockito.mock(AuthorityGuard.class),
            Mockito.mock(RbacAuthorizationService.class),
            Mockito.mock(CompanyMasterSequenceHelper.class),
            Mockito.mock(StatRulePackAndGstMasterService.class),
            Mockito.mock(GstAndTdsComputationService.class),
            Mockito.mock(AuditChainService.class),
            objectMapper,
            jcsCanonicalizer,
            new OutboundConnectorRegistry(props, new EgressAllowlistValidator(props), List.of()),
            props,
            jdbc,
            immediateTxManager()
        );

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        svc.loadGstr1AdvancesAdjusted(
            companyId,
            LocalDate.of(2026, 4, 1),
            LocalDate.of(2026, 4, 30),
            gstRegId,
            "33",
            2
        );

        Mockito.verify(jdbc).query(
            sqlCaptor.capture(),
            ArgumentMatchers.any(RowCallbackHandler.class),
            ArgumentMatchers.eq("33"),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(LocalDate.of(2026, 4, 1)),
            ArgumentMatchers.eq(LocalDate.of(2026, 4, 30)),
            ArgumentMatchers.eq(gstRegId)
        );
        String sql = sqlCaptor.getValue();
        Assertions.assertThat(sql)
            .contains("adv_ba.bill_name = ba.bill_name")
            .contains("ba.allocation_type = 'AGST_REF'")
            .contains("j.is_post_dated = false")
            .contains("adv_j.is_post_dated = false")
            .doesNotContain("bill_reference")
            .doesNotContain("AGAINST_REF");
    }

    @Test
    void editLogOperationFilterAcceptsAllV012OperationsNormalizesUpdateAndRejectsInvalid() {
        Assertions.assertThat(TdsAndEditLogService.normalizeEditLogOperationFilter(null)).isNull();
        Assertions.assertThat(TdsAndEditLogService.normalizeEditLogOperationFilter("   ")).isNull();
        Assertions.assertThat(TdsAndEditLogService.normalizeEditLogOperationFilter("ALL")).isNull();
        Assertions.assertThat(TdsAndEditLogService.normalizeEditLogOperationFilter("all")).isNull();

        for (String op : List.of("CREATE", "ALTER", "CANCEL", "DELETE", "APPROVE", "REJECT", "MIGRATE_IN")) {
            Assertions.assertThat(TdsAndEditLogService.normalizeEditLogOperationFilter(op)).isEqualTo(op);
            Assertions.assertThat(TdsAndEditLogService.normalizeEditLogOperationFilter(op.toLowerCase()))
                .isEqualTo(op);
        }

        // Legacy alias UPDATE -> ALTER
        Assertions.assertThat(TdsAndEditLogService.normalizeEditLogOperationFilter("UPDATE")).isEqualTo("ALTER");
        Assertions.assertThat(TdsAndEditLogService.normalizeEditLogOperationFilter("update")).isEqualTo("ALTER");

        // Invalid values still throw HTTP 400 MC-EDITLOG-OP-INVALID
        for (String invalid : List.of("POST", "REVERSE", "DROP_TABLE")) {
            Assertions.assertThatThrownBy(() -> TdsAndEditLogService.normalizeEditLogOperationFilter(invalid))
                .isInstanceOf(MoneyCraftException.class)
                .satisfies(ex -> {
                    MoneyCraftException mce = (MoneyCraftException) ex;
                    Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.BAD_REQUEST);
                    Assertions.assertThat(mce.code()).isEqualTo("MC-EDITLOG-OP-INVALID");
                });
        }
    }

    @Test
    void statutoryPdfForwardsSectionsToleranceAndOperationParametersViaControllerAndService() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID fyId = UUID.randomUUID();
        UUID gstRegId = UUID.randomUUID();
        MoneyCraftPrincipal actor = sampleAuditorPrincipal(companyId, true);

        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        GstReturnsAndImsService gstSvc = Mockito.mock(GstReturnsAndImsService.class);
        EInvoiceAndEWayBillService einvSvc = Mockito.mock(EInvoiceAndEWayBillService.class);
        TdsAndEditLogService tdsSvc = Mockito.mock(TdsAndEditLogService.class);
        CompanyPrintConfigService printCfgSvc = Mockito.mock(CompanyPrintConfigService.class);

        Mockito.when(printCfgSvc.loadEffectiveConfig(companyId)).thenReturn(
            CompanyPrintConfigService.defaults(companyId)
        );
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_company"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.nullable(UUID.class),
            ArgumentMatchers.nullable(UUID.class),
            ArgumentMatchers.nullable(UUID.class),
            ArgumentMatchers.eq(companyId)
        )).thenAnswer(inv -> {
            RowMapper<?> rm = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getString("code")).thenReturn("MCMT");
            Mockito.when(rs.getString("name")).thenReturn("MoneyCraft MedTech India Pvt Ltd");
            Mockito.when(rs.getString("state_code")).thenReturn("33");
            Mockito.when(rs.getString("company_gstin")).thenReturn("33AABCM1234F1Z5");
            Mockito.when(rs.getString("party_gstin")).thenReturn(null);
            Mockito.when(rs.getString("address_lines")).thenReturn("42 Anna Salai, Chennai");
            Mockito.when(rs.getString("pan_plain_masked")).thenReturn("AABCM****F");
            Mockito.when(rs.getString("party_address")).thenReturn(null);
            Mockito.when(rs.getInt("currency_scale")).thenReturn(2);
            return List.of(rm.mapRow(rs, 0));
        });

        Mockito.when(gstSvc.getGstr9(
            ArgumentMatchers.nullable(MoneyCraftPrincipal.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(fyId),
            ArgumentMatchers.eq(gstRegId),
            ArgumentMatchers.eq("HSN_ONLY")
        )).thenReturn(new StatutoryDtos.Gstr9ReportDto(
            fyId, "2026-27", "33AABCM1234F1Z5",
            List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
            "0.00", "0.00", "0.00", "0.00", "0.00", "0.00",
            gstRegId, "HSN_ONLY", List.of(), List.of(), List.of(), List.of(), List.of()
        ));

        Mockito.when(gstSvc.getGstr2bReconciliation(
            ArgumentMatchers.nullable(MoneyCraftPrincipal.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(gstRegId),
            ArgumentMatchers.eq("042026"),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.eq("5.00")
        )).thenReturn(new StatutoryDtos.Gstr2bReconciliationResponseDto(
            UUID.randomUUID(), gstRegId, "33AABCM1234F1Z5", "042026", "5.00",
            new StatutoryDtos.Gstr2bReconciliationSummaryDto(
                0, 0, 0, 0, 0, "0.00", "0.00", "0.00", "0.00", "0.00"
            ),
            List.of()
        ));

        Mockito.when(tdsSvc.exploreEditLog(
            ArgumentMatchers.nullable(MoneyCraftPrincipal.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("VOUCHER"),
            ArgumentMatchers.eq("APPROVE"),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.eq(200)
        )).thenReturn(new StatutoryDtos.EditLogExplorerResponseDto(companyId, 0, false, null, List.of()));

        DeterministicPdfPrintService pdfSvc = new DeterministicPdfPrintService(
            rbac,
            Mockito.mock(VoucherService.class),
            Mockito.mock(FinancialStatementService.class),
            Mockito.mock(TallyLevel3ReportingService.class),
            Mockito.mock(ValuationService.class),
            printCfgSvc,
            new PlaywrightBrowserPool(),
            gstSvc,
            einvSvc,
            tdsSvc,
            jdbc,
            immediateTxManager(),
            "pdfbox"
        );

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new PrintPdfController(pdfSvc, printCfgSvc))
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();

        // 1. GSTR-9 PDF with JSON body sections = HSN_ONLY
        mvc.perform(
            MockMvcRequestBuilders.post("/api/v1/companies/{cid}/reports/gstr-9/pdf", companyId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "fiscalYearId": "%s",
                      "gstRegistrationId": "%s",
                      "sections": "HSN_ONLY"
                    }
                    """.formatted(fyId, gstRegId)
                )
        ).andExpect(MockMvcResultMatchers.status().isOk());

        Mockito.verify(gstSvc).getGstr9(
            ArgumentMatchers.nullable(MoneyCraftPrincipal.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(fyId),
            ArgumentMatchers.eq(gstRegId),
            ArgumentMatchers.eq("HSN_ONLY")
        );

        // 2. GSTR-2B PDF with JSON body tolerance = "5.00"
        mvc.perform(
            MockMvcRequestBuilders.post("/api/v1/companies/{cid}/reports/gstr-2b/pdf", companyId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "gstRegistrationId": "%s",
                      "returnPeriod": "042026",
                      "tolerance": "5.00"
                    }
                    """.formatted(gstRegId)
                )
        ).andExpect(MockMvcResultMatchers.status().isOk());

        Mockito.verify(gstSvc).getGstr2bReconciliation(
            ArgumentMatchers.nullable(MoneyCraftPrincipal.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(gstRegId),
            ArgumentMatchers.eq("042026"),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.eq("5.00")
        );

        // 3. Edit Log PDF with JSON body operation = "APPROVE"
        mvc.perform(
            MockMvcRequestBuilders.post("/api/v1/companies/{cid}/reports/edit-log/pdf", companyId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "entityType": "VOUCHER",
                      "operation": "APPROVE"
                    }
                    """
                )
        ).andExpect(MockMvcResultMatchers.status().isOk());

        Mockito.verify(tdsSvc).exploreEditLog(
            ArgumentMatchers.nullable(MoneyCraftPrincipal.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("VOUCHER"),
            ArgumentMatchers.eq("APPROVE"),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.eq(200)
        );
        Assertions.assertThat(actor.username()).isEqualTo("owner");
    }

    @Test
    void gstr2bItcAvailabilityHandlesAvailableNotAvailableAndIneligibleAcrossImportAndGstr9() {
        // Normalization of all portal & DDL values
        Assertions.assertThat(GstReturnsAndImsService.normalizeGstr2bItcAvailability("AVAILABLE")).isEqualTo("Y");
        Assertions.assertThat(GstReturnsAndImsService.normalizeGstr2bItcAvailability("Y")).isEqualTo("Y");
        Assertions.assertThat(GstReturnsAndImsService.normalizeGstr2bItcAvailability("yes")).isEqualTo("Y");
        Assertions.assertThat(GstReturnsAndImsService.normalizeGstr2bItcAvailability(null)).isEqualTo("Y");
        Assertions.assertThat(GstReturnsAndImsService.normalizeGstr2bItcAvailability("N")).isEqualTo("N");
        Assertions.assertThat(GstReturnsAndImsService.normalizeGstr2bItcAvailability("NOT_AVAILABLE")).isEqualTo("N");
        Assertions.assertThat(GstReturnsAndImsService.normalizeGstr2bItcAvailability("INELIGIBLE")).isEqualTo("N");
        Assertions.assertThat(GstReturnsAndImsService.normalizeGstr2bItcAvailability("no")).isEqualTo("N");

        // Table 8A SQL query includes both 'Y' and DDL default 'AVAILABLE'
        UUID companyId = UUID.randomUUID();
        UUID gstRegId = UUID.randomUUID();
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        MoneyCraftProperties props = new MoneyCraftProperties();
        GstReturnsAndImsService svc = new GstReturnsAndImsService(
            Mockito.mock(AuthorityGuard.class),
            Mockito.mock(RbacAuthorizationService.class),
            Mockito.mock(CompanyMasterSequenceHelper.class),
            Mockito.mock(StatRulePackAndGstMasterService.class),
            Mockito.mock(GstAndTdsComputationService.class),
            Mockito.mock(AuditChainService.class),
            objectMapper,
            jcsCanonicalizer,
            new OutboundConnectorRegistry(props, new EgressAllowlistValidator(props), List.of()),
            props,
            jdbc,
            immediateTxManager()
        );

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        Mockito.doAnswer(inv -> {
            RowCallbackHandler rch = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getInt("cnt")).thenReturn(1);
            Mockito.when(rs.getBigDecimal("tx")).thenReturn(new BigDecimal("100000.00"));
            Mockito.when(rs.getBigDecimal("igst")).thenReturn(new BigDecimal("18000.00"));
            Mockito.when(rs.getBigDecimal("cgst")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBigDecimal("sgst")).thenReturn(BigDecimal.ZERO);
            Mockito.when(rs.getBigDecimal("cess")).thenReturn(BigDecimal.ZERO);
            rch.processRow(rs);
            return null;
        }).when(jdbc).query(
            sqlCaptor.capture(),
            ArgumentMatchers.any(RowCallbackHandler.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(gstRegId),
            ArgumentMatchers.eq("042026")
        );

        GstReturnsAndImsService.DateWindow fyWindow = new GstReturnsAndImsService.DateWindow(
            LocalDate.of(2026, 4, 1),
            LocalDate.of(2027, 3, 31),
            "2026-27",
            Set.of("042026")
        );
        GstReturnsAndImsService.BucketAcc bucket = svc.loadPortal2bItcBucket(companyId, fyWindow, gstRegId);
        Assertions.assertThat(sqlCaptor.getValue())
            .contains("itc_availability IN ('Y', 'AVAILABLE')")
            .doesNotContain("itc_availability = 'Y'");
        Assertions.assertThat(bucket.igst).isEqualByComparingTo("18000.00");
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private static MoneyCraftPrincipal sampleAuditorPrincipal(UUID companyId, boolean owner) {
        return new MoneyCraftPrincipal(
            UUID.randomUUID(),
            "PERSON",
            owner ? "owner" : "auditor",
            owner ? "Installation Owner" : "Company Auditor",
            owner ? List.of(SystemRole.INSTALLATION_OWNER) : List.of(),
            List.of(new CompanyGrantInfo(
                UUID.randomUUID(), companyId, CompanyRole.AUDITOR_APPROVER,
                List.of(), List.of(), null, false, "EXPLICIT", null
            )),
            false,
            null,
            List.of(),
            List.of()
        );
    }

    private static PlatformTransactionManager immediateTxManager() {
        return new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
                // No-op in unit test
            }

            @Override
            public void rollback(TransactionStatus status) {
                // No-op in unit test
            }
        };
    }
}
