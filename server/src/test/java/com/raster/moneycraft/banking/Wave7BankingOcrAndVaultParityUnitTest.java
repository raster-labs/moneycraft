package com.raster.moneycraft.banking;

import com.raster.moneycraft.accounting.dto.VoucherDtos;
import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.accounting.service.VoucherService;
import com.raster.moneycraft.banking.dto.BankingDtos;
import com.raster.moneycraft.banking.service.BankStatementExcelParser;
import com.raster.moneycraft.banking.service.BankingAndBrsService;
import com.raster.moneycraft.banking.service.CashDepositDenominationCalculator;
import com.raster.moneycraft.banking.service.ChequePrintConfigPresets;
import com.raster.moneycraft.banking.service.OcrConfidenceAndGstHelper;
import com.raster.moneycraft.banking.service.Wave7BankingOperationsService;
import com.raster.moneycraft.banking.web.BankingController;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.company.CompanyDtos;
import com.raster.moneycraft.foundation.config.MoneyCraftProperties;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.crypto.TinkCryptoService;
import com.raster.moneycraft.foundation.error.GlobalProblemExceptionHandler;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.preferences.UiPreferencesDtos;
import com.raster.moneycraft.foundation.preferences.UiPreferencesService;
import com.raster.moneycraft.foundation.security.CompanyGrantInfo;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.foundation.security.SystemRole;
import com.raster.moneycraft.inventory.service.ValuationService;
import com.raster.moneycraft.ops.connector.EgressAllowlistValidator;
import com.raster.moneycraft.ops.connector.GovernmentIntegrationController;
import com.raster.moneycraft.ops.connector.GovernmentIntegrationDtos;
import com.raster.moneycraft.ops.connector.GovernmentIntegrationService;
import com.raster.moneycraft.ops.connector.OutboundConnectorAdapter;
import com.raster.moneycraft.ops.connector.OutboundConnectorRegistry;
import com.raster.moneycraft.ops.connector.StatutoryConnectorConfiguration;
import com.raster.moneycraft.print.dto.PrintDtos;
import com.raster.moneycraft.print.service.DeterministicPdfPrintService;
import com.raster.moneycraft.print.service.IndianAmountInWords;
import com.raster.moneycraft.print.service.PlaywrightBrowserPool;
import com.raster.moneycraft.reporting.service.FinancialStatementService;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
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
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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
import org.springframework.jdbc.core.RowMapper;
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
 * Pure JUnit 5 verification suite (zero Docker required) proving ALL 12 Wave 7 backend gaps
 * ({@code W7-SRV-001} through {@code W7-SRV-012}) across Banking Auto-BRS, Excel POI import,
 * Potential Matches, Consolidated Bank Voucher + Bill-Wise Allocations, 7-Bucket Cheque Register,
 * CTS-2010 Cheque Printing Config & A/c Payee PDF, Cash & Cheque Deposit Slips, Post-Dated Summary
 * & Regularize PDC, Wave 7 Banking PDFs, Connector-Gated OCR Staging, SUPER_ADMIN Connected Portals
 * & Banking Vault, Company F12 BANKING_BRS config, Wave 7 Keyboard Registry, and OpenAPI v1 YAML.
 */
class Wave7BankingOcrAndVaultParityUnitTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    // =========================================================================
    // 0. SQL DDL Contract Alignment (V017, V018, authority-migration/V004)
    // =========================================================================

    @Test
    void wave7FlywayMigrationsContainAllQueriedTablesColumnsConstraintsAndIndexes() throws Exception {
        String v017 = readClasspathUtf8("db/migration/V017__wave7_banking_cheque_config_deposit_slips_and_ocr.sql");
        String v018 = readClasspathUtf8("db/migration/V018__wave7_banking_concurrent_indexes.sql");
        String authV004 = readClasspathUtf8(
            "db/authority-migration/V004__authority_wave7_connected_banking_ledger_mapping.sql"
        );

        // V017 new tables, exact numeric checks & RLS
        Assertions.assertThat(v017)
            .contains("CREATE TABLE IF NOT EXISTS mc_cheque_print_config")
            .contains("CREATE TABLE IF NOT EXISTS mc_cash_deposit_slip")
            .contains("CREATE TABLE IF NOT EXISTS mc_connected_bank_payout_staging")
            .contains("coins_amount numeric NOT NULL DEFAULT 0")
            .contains("chk_mc_cash_deposit_slip_total_amount")
            .contains("ENABLE ROW LEVEL SECURITY")
            .contains("FORCE ROW LEVEL SECURITY")
            .contains("ADD COLUMN IF NOT EXISTS printed_at")
            .contains("ADD COLUMN IF NOT EXISTS cancel_reason")
            .contains("ADD COLUMN IF NOT EXISTS created_journal_id")
            .contains("ADD COLUMN IF NOT EXISTS match_state")
            .contains("ADD COLUMN IF NOT EXISTS rejected_reason")
            .contains("ADD COLUMN IF NOT EXISTS confidence_pct")
            .contains("ADD COLUMN IF NOT EXISTS duplicate_of_journal_id")
            .contains("ADD COLUMN IF NOT EXISTS duplicate_of_doc_id")
            .contains("ADD COLUMN IF NOT EXISTS extracted_line_items_json")
            .contains("ADD COLUMN IF NOT EXISTS extracted_cgst_amount")
            .contains("ADD COLUMN IF NOT EXISTS conversion_mode")
            .contains("ADD COLUMN IF NOT EXISTS ocr_document_id");

        // V018 concurrent indexes
        Assertions.assertThat(v018)
            .contains("flyway:executeInTransaction=false")
            .contains("CONCURRENTLY")
            .contains("idx_mc_bank_stmt_import_sha")
            .contains("idx_mc_journal_ocr_doc")
            .contains("idx_mc_imported_doc_dup_inv");

        // Authority V004 connected banking ledger mapping
        Assertions.assertThat(authV004)
            .contains("ALTER TABLE ma_gov_integration_profile")
            .contains("mapped_bank_ledger_id")
            .contains("mapped_bank_ledger_name");
    }

    // =========================================================================
    // W7-SRV-001: Real Apache POI .xlsx Parsing, Dedup HTTP 200 vs 201 & F12 BRS
    // =========================================================================

    @Test
    void excelStatementParserExtractsExactBigDecimalRowsAndDetectsRunningBalanceMismatch() throws Exception {
        byte[] xlsxBytes;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("HDFC Statement");
            Row title = sheet.createRow(0);
            title.createCell(0).setCellValue("HDFC BANK CORPORATE STATEMENT");

            Row header = sheet.createRow(1);
            header.createCell(0).setCellValue("Txn Date");
            header.createCell(1).setCellValue("Value Date");
            header.createCell(2).setCellValue("Narration");
            header.createCell(3).setCellValue("Chq / Ref No");
            header.createCell(4).setCellValue("Withdrawal Amt");
            header.createCell(5).setCellValue("Deposit Amt");
            header.createCell(6).setCellValue("Closing Balance");

            Row r1 = sheet.createRow(2);
            r1.createCell(0).setCellValue("15/04/2025");
            r1.createCell(1).setCellValue("15/04/2025");
            r1.createCell(2).setCellValue("NEFT-ACME TRADERS INV-101");
            r1.createCell(3).setCellValue("CHQ100001");
            r1.createCell(4).setCellValue("12,500.50");
            r1.createCell(5).setCellValue("");
            r1.createCell(6).setCellValue("87,499.50");

            Row r2 = sheet.createRow(3);
            r2.createCell(0).setCellValue("16/04/2025");
            r2.createCell(1).setCellValue("16/04/2025");
            r2.createCell(2).setCellValue("RTGS-CLIENT RECEIPT");
            r2.createCell(3).setCellValue("UTR20250416999");
            r2.createCell(4).setCellValue("");
            r2.createCell(5).setCellValue("50,000.00");
            r2.createCell(6).setCellValue("137,499.50");

            Row r3 = sheet.createRow(4);
            r3.createCell(0).setCellValue("17/04/2025");
            r3.createCell(1).setCellValue("17/04/2025");
            r3.createCell(2).setCellValue("BANK CHARGES");
            r3.createCell(3).setCellValue("CHG001");
            r3.createCell(4).setCellValue("118.00");
            r3.createCell(5).setCellValue("");
            // Intentionally off by 1.00 to verify running balance mismatch counter
            r3.createCell(6).setCellValue("137,382.50");

            wb.write(out);
            xlsxBytes = out.toByteArray();
        }

        Assertions.assertThat(BankStatementExcelParser.isExcelWorkbookBytes(xlsxBytes)).isTrue();
        List<BankStatementExcelParser.ParsedExcelRow> parsed = BankStatementExcelParser.parseWorkbook(xlsxBytes);

        Assertions.assertThat(parsed).hasSize(3);
        Assertions.assertThat(parsed.get(0).txnDate()).isEqualTo(LocalDate.of(2025, 4, 15));
        Assertions.assertThat(parsed.get(0).instrumentNo()).isEqualTo("CHQ100001");
        Assertions.assertThat(parsed.get(0).withdrawalAmount()).isEqualByComparingTo("12500.50");
        Assertions.assertThat(parsed.get(0).depositAmount()).isEqualByComparingTo("0.00");
        Assertions.assertThat(parsed.get(0).runningBalance()).isEqualByComparingTo("87499.50");

        Assertions.assertThat(parsed.get(1).depositAmount()).isEqualByComparingTo("50000.00");
        Assertions.assertThat(parsed.get(1).runningBalance()).isEqualByComparingTo("137499.50");

        // Verify running balance check catches the intentional 1.00 discrepancy on row 3
        BigDecimal running = new BigDecimal("100000.00");
        int mismatches = 0;
        for (BankStatementExcelParser.ParsedExcelRow row : parsed) {
            running = running.add(row.depositAmount()).subtract(row.withdrawalAmount());
            if (row.runningBalance() != null && row.runningBalance().compareTo(running) != 0) {
                mismatches++;
            }
        }
        Assertions.assertThat(mismatches).isEqualTo(1);
    }

    @Test
    void bankingControllerReturns200OnDuplicateStatementAndForwardsF12BrsFlags() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID bankId = UUID.randomUUID();
        UUID importId = UUID.randomUUID();

        BankingAndBrsService brsSvc = Mockito.mock(BankingAndBrsService.class);
        Wave7BankingOperationsService w7Svc = Mockito.mock(Wave7BankingOperationsService.class);
        DeterministicPdfPrintService pdfSvc = Mockito.mock(DeterministicPdfPrintService.class);

        BankingDtos.BankStatementImportResponse dupResp = new BankingDtos.BankStatementImportResponse(
            importId, importId, bankId, "stmt.xlsx", "EXCEL",
            LocalDate.of(2025, 4, 1), LocalDate.of(2025, 4, 30),
            "100000.00", "137381.50", 3, 0, 0, Instant.now(),
            true, importId, 0, "abcdef1234567890"
        );
        Mockito.when(brsSvc.importBankStatement(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.any()
        )).thenReturn(dupResp);

        BankingDtos.BrsSummaryDto brsDto = new BankingDtos.BrsSummaryDto(
            bankId, "HDFC Bank", LocalDate.of(2025, 4, 30),
            "100000.00", "0.00", "0.00", "100000.00", "100000.00",
            List.of(), List.of(), List.of(),
            LocalDate.of(2025, 4, 1), LocalDate.of(2025, 4, 30),
            "0.00", true, true, false, List.of(), List.of()
        );
        Mockito.when(brsSvc.getBrsSummary(
            ArgumentMatchers.any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(bankId),
            ArgumentMatchers.eq(LocalDate.of(2025, 4, 30)),
            ArgumentMatchers.eq(LocalDate.of(2025, 4, 1)),
            ArgumentMatchers.eq(LocalDate.of(2025, 4, 30)),
            ArgumentMatchers.eq(Boolean.TRUE),
            ArgumentMatchers.eq(Boolean.TRUE),
            ArgumentMatchers.eq(Boolean.TRUE),
            ArgumentMatchers.eq(Boolean.FALSE)
        )).thenReturn(brsDto);

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new BankingController(brsSvc, w7Svc, pdfSvc))
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();

        // Duplicate import -> HTTP 200 with duplicateDetected=true
        mvc.perform(MockMvcRequestBuilders.post("/api/v1/companies/{cid}/banking/statements/import", companyId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"bankLedgerId\":\"" + bankId + "\",\"sourceFormat\":\"EXCEL\"}"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.duplicateDetected").value(true))
            .andExpect(MockMvcResultMatchers.jsonPath("$.importedLinesCount").value(0));

        // F12 BRS flags + showFavouredBy alias
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/companies/{cid}/banking/brs", companyId)
                .param("bankLedgerId", bankId.toString())
                .param("asOfDate", "2025-04-30")
                .param("fromDate", "2025-04-01")
                .param("toDate", "2025-04-30")
                .param("includeReconciled", "true")
                .param("includeUnreconciled", "true")
                .param("showRemarks", "true")
                .param("showFavouredBy", "false"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.includeReconciled").value(true))
            .andExpect(MockMvcResultMatchers.jsonPath("$.showFavouringName").value(false));
    }

    // =========================================================================
    // W7-SRV-002: Auto-BRS Potential Matches Routes & Non-Regression Default
    // =========================================================================

    @Test
    void autoMatchDefaultPreservesLegacyBehaviorAndPotentialMatchEndpointsWireCleanly() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID bankId = UUID.randomUUID();
        UUID matchId = UUID.randomUUID();

        // Backward-compatible 4-arg constructor leaves stageProbableAsSuggested null (legacy auto-commit)
        BankingDtos.AutoMatchBrsRequest legacyReq = new BankingDtos.AutoMatchBrsRequest(bankId, null, 5, 5);
        Assertions.assertThat(legacyReq.stageProbableAsSuggested()).isNull();

        BankingAndBrsService brsSvc = Mockito.mock(BankingAndBrsService.class);
        BankingDtos.BrsPotentialMatchesSummaryDto pm = new BankingDtos.BrsPotentialMatchesSummaryDto(
            bankId, "HDFC Bank", LocalDate.of(2025, 4, 30),
            2, "25000.00", List.of(),
            1, "12500.50", List.of(),
            1, "118.00", "0.00", List.of(),
            0, "0.00", "0.00", List.of()
        );
        BankingDtos.BrsSummaryDto refreshed = new BankingDtos.BrsSummaryDto(
            bankId, "HDFC Bank", LocalDate.of(2025, 4, 30),
            "87500.00", "0.00", "0.00", "87500.00", "87500.00",
            List.of(), List.of(), List.of()
        );
        Mockito.when(brsSvc.getPotentialMatchesSummary(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.eq(bankId), ArgumentMatchers.any()
        )).thenReturn(pm);
        Mockito.when(brsSvc.acceptBrsMatch(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.eq(matchId)
        )).thenReturn(refreshed);
        Mockito.when(brsSvc.rejectBrsMatch(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.eq(matchId), ArgumentMatchers.any()
        )).thenReturn(refreshed);
        Mockito.when(brsSvc.unmatchBrsMatch(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.eq(matchId)
        )).thenReturn(refreshed);

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new BankingController(brsSvc, null, null))
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();

        mvc.perform(MockMvcRequestBuilders.get("/api/v1/companies/{cid}/banking/brs/potential-matches", companyId)
                .param("bankLedgerId", bankId.toString()))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.exactCount").value(2))
            .andExpect(MockMvcResultMatchers.jsonPath("$.probableCount").value(1))
            .andExpect(MockMvcResultMatchers.jsonPath("$.unmatchedBankCount").value(1));

        mvc.perform(MockMvcRequestBuilders.post("/api/v1/companies/{cid}/banking/brs/matches/{mid}/accept", companyId, matchId))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.balanceAsPerBankComputed").value("87500.00"));

        mvc.perform(MockMvcRequestBuilders.post("/api/v1/companies/{cid}/banking/brs/matches/{mid}/reject", companyId, matchId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Wrong party narration\"}"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        mvc.perform(MockMvcRequestBuilders.delete("/api/v1/companies/{cid}/banking/brs/matches/{mid}", companyId, matchId))
            .andExpect(MockMvcResultMatchers.status().isOk());
    }

    // =========================================================================
    // W7-SRV-003: Consolidated Multi-Entry Bank Voucher + Bill-Wise Guard
    // =========================================================================

    @Test
    void createVoucherFromBankLinesRejectsEmptySelectionAndAllocationMismatchAndWiresController201() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID bankId = UUID.randomUUID();
        UUID line1 = UUID.randomUUID();
        UUID line2 = UUID.randomUUID();
        UUID party1 = UUID.randomUUID();
        UUID voucherId = UUID.randomUUID();
        MoneyCraftPrincipal actor = sampleCompanyAdminPrincipal(companyId, false);

        AuthorityGuard authGuard = Mockito.mock(AuthorityGuard.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        AuditChainService audit = Mockito.mock(AuditChainService.class);
        TinkCryptoService tink = Mockito.mock(TinkCryptoService.class);
        CompanyMasterSequenceHelper seq = Mockito.mock(CompanyMasterSequenceHelper.class);
        VoucherService vchSvc = Mockito.mock(VoucherService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        PlatformTransactionManager txMgr = immediateTxManager();

        BankingAndBrsService service = new BankingAndBrsService(
            authGuard, rbac, seq, tink, vchSvc, audit, null, objectMapper, jdbc, txMgr
        );

        // Missing statement line selection -> 422
        Assertions.assertThatThrownBy(() -> service.createVoucherFromBankLines(
            actor,
            companyId,
            new BankingDtos.CreateVoucherFromBankLinesRequest(
                bankId, List.of(), null, "Payment", LocalDate.of(2025, 4, 20), "Test", List.of()
            )
        ))
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).status())
            .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);

        // Controller 201 wiring for consolidated multi-entry voucher with AGST_REF bill allocation
        BankingAndBrsService mockBrsSvc = Mockito.mock(BankingAndBrsService.class);
        BankingDtos.BrsSummaryDto afterSummary = new BankingDtos.BrsSummaryDto(
            bankId, "HDFC Bank", LocalDate.of(2025, 4, 20),
            "75000.00", "0.00", "0.00", "75000.00", "75000.00",
            List.of(), List.of(), List.of()
        );
        Mockito.when(mockBrsSvc.createVoucherFromBankLines(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.any()
        )).thenReturn(new BankingDtos.CreateVoucherFromBankLinesResponse(
            voucherId, "PAY-0042", "Payment", LocalDate.of(2025, 4, 20),
            LocalDate.of(2025, 4, 20), "25000.00", 2, "POSTED", afterSummary
        ));

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new BankingController(mockBrsSvc, null, null))
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();

        String body = """
            {
              "bankLedgerId": "%s",
              "statementLineIds": ["%s", "%s"],
              "voucherTypeName": "Payment",
              "voucherDate": "2025-04-20",
              "narration": "Consolidated supplier settlement",
              "allocations": [
                {
                  "ledgerId": "%s",
                  "amount": "25000.00",
                  "billAllocations": [
                    { "allocationType": "AGST_REF", "billName": "INV-2025-01", "amount": "15000.00" },
                    { "allocationType": "AGST_REF", "billName": "INV-2025-02", "amount": "10000.00" }
                  ]
                }
              ]
            }
            """.formatted(bankId, line1, line2, party1);

        mvc.perform(MockMvcRequestBuilders.post("/api/v1/companies/{cid}/banking/brs/create-voucher", companyId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(MockMvcResultMatchers.status().isCreated())
            .andExpect(MockMvcResultMatchers.jsonPath("$.reconciledLineCount").value(2))
            .andExpect(MockMvcResultMatchers.jsonPath("$.consolidatedAmount").value("25000.00"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.stampedBankersDate").value("2025-04-20"));
    }

    // =========================================================================
    // W7-SRV-004 & W7-SRV-005: 7-Bucket Cheque Register & Leaf Status Guards
    // =========================================================================

    @Test
    void chequeRegisterBucketClassificationAndLeafStatusMutationGuardsWorkExactly() {
        UUID companyId = UUID.randomUUID();
        UUID leafId = UUID.randomUUID();
        MoneyCraftPrincipal actor = sampleCompanyAdminPrincipal(companyId, false);

        // Verify all 6 in-range leaf status -> bucket classifications (+ OUT_OF_RANGE computed from unlinked allocs)
        Assertions.assertThat(callClassifyChequeBucket("AVAILABLE", null, null)).isEqualTo("AVAILABLE");
        Assertions.assertThat(callClassifyChequeBucket("ISSUED", null, "UNRECONCILED")).isEqualTo("UNRECONCILED");
        Assertions.assertThat(callClassifyChequeBucket("ISSUED", LocalDate.of(2025, 4, 21), "RECONCILED"))
            .isEqualTo("RECONCILED");
        Assertions.assertThat(callClassifyChequeBucket("BLANK", null, null)).isEqualTo("BLANK");
        Assertions.assertThat(callClassifyChequeBucket("CANCELLED", null, null)).isEqualTo("CANCELLED");
        Assertions.assertThat(callClassifyChequeBucket("BLANK_CANCELLED", null, null)).isEqualTo("CANCELLED");
        Assertions.assertThat(callClassifyChequeBucket("SPOILED", null, null)).isEqualTo("CANCELLED");
        Assertions.assertThat(callClassifyChequeBucket("POST_DATED", null, null)).isEqualTo("POST_DATED");

        AuthorityGuard authGuard = Mockito.mock(AuthorityGuard.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        AuditChainService audit = Mockito.mock(AuditChainService.class);
        CompanyMasterSequenceHelper seq = Mockito.mock(CompanyMasterSequenceHelper.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        PlatformTransactionManager txMgr = immediateTxManager();

        Wave7BankingOperationsService w7 = new Wave7BankingOperationsService(
            authGuard, rbac, audit, seq, null, null, null, null, jdbc, txMgr
        );

        // Blank / too-short reason -> 422 MC-BNK-REASON-REQUIRED
        Assertions.assertThatThrownBy(() -> w7.updateChequeLeafStatus(
            actor, companyId, leafId, new BankingDtos.UpdateChequeLeafStatusRequest("CANCELLED", null, "no")
        ))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-BNK-REASON-REQUIRED");
            });

        // Invalid status -> 422 MC-BNK-CHEQUE-STATUS-INVALID
        Assertions.assertThatThrownBy(() -> w7.updateChequeLeafStatus(
            actor, companyId, leafId, new BankingDtos.UpdateChequeLeafStatusRequest("RECONCILED", null, "Valid reason")
        ))
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-BNK-CHEQUE-STATUS-INVALID");
    }

    // =========================================================================
    // W7-SRV-006: CTS-2010 Cheque Print Geometry Validation & Live A/c Payee PDF
    // =========================================================================

    @Test
    void cts2010GeometryValidationAndLiveAcPayeeChequePdfPassExactDimensionsAndBrandFonts() throws Exception {
        // All 6 bank presets exist and validate
        List<BankingDtos.ChequePrintConfigDto> catalog = ChequePrintConfigPresets.listPresetCatalog();
        Assertions.assertThat(catalog)
            .extracting(BankingDtos.ChequePrintConfigDto::templateCode)
            .containsExactlyInAnyOrder(
                "CTS_2010_STANDARD", "HDFC_CTS_2010", "ICICI_CTS_2010",
                "SBI_CTS_2010", "AXIS_CTS_2010", "CUSTOM"
            );

        // Out-of-bounds widthMm (> 300) -> 422 MC-BNK-CHEQUE-GEOMETRY-INVALID
        Assertions.assertThatThrownBy(() -> ChequePrintConfigPresets.validateAndMerge(
            new BankingDtos.UpsertChequePrintConfigRequest(
                "CUSTOM", "350.00", "93.00", true, "A/C PAYEE ONLY", true, "Authorised Signatory",
                null, null, null, null, null, null, null, null, null, null, "10.00"
            ),
            null
        ))
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-BNK-CHEQUE-GEOMETRY-INVALID");

        // Payee coordinate outside cheque width -> 422 MC-BNK-CHEQUE-GEOMETRY-INVALID
        Assertions.assertThatThrownBy(() -> ChequePrintConfigPresets.validateAndMerge(
            new BankingDtos.UpsertChequePrintConfigRequest(
                "CUSTOM", "203.00", "93.00", true, "A/C PAYEE ONLY", true, "Authorised Signatory",
                "203.00", "23.00", null, null, null, null, null, null, null, null, "10.00"
            ),
            null
        ))
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-BNK-CHEQUE-GEOMETRY-INVALID");

        // Render live CTS-2010 A/c Payee Cheque PDF
        DeterministicPdfPrintService pdfSvc = buildMinimalPdfPrintService(null, null);
        ChequePrintConfigPresets.ValidatedChequeGeometry hdfcGeom =
            ChequePrintConfigPresets.defaultPreset("HDFC_CTS_2010");
        Wave7BankingOperationsService.ChequePrintItem item = new Wave7BankingOperationsService.ChequePrintItem(
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            "HDFC Bank Current A/c",
            "PAY-0088",
            "CHQ100025",
            "ACME TRADERS PVT LTD",
            LocalDate.of(2025, 5, 12),
            "125450.50",
            IndianAmountInWords.toIndianRupees("125450.50")
        );
        byte[] pdfBytes = pdfSvc.renderChequeBatchPdf(
            new Wave7BankingOperationsService.PreparedChequePrintBatch(
                "MoneyCraft Demo Pvt Ltd",
                item.bankLedgerId(),
                item.bankLedgerName(),
                hdfcGeom,
                false,
                List.of(item)
            )
        );

        Assertions.assertThat(new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            Assertions.assertThat(doc.getNumberOfPages()).isEqualTo(1);
            PDPage page = doc.getPage(0);
            PDRectangle box = page.getMediaBox();
            // 203 mm * 72 / 25.4 ~= 575.43 pt, 93 mm * 72 / 25.4 ~= 263.62 pt
            Assertions.assertThat(Math.round(box.getWidth())).isBetween(574, 577);
            Assertions.assertThat(Math.round(box.getHeight())).isBetween(262, 265);

            String text = new PDFTextStripper().getText(doc);
            Assertions.assertThat(text)
                .contains("A/C PAYEE ONLY")
                .contains("ACME TRADERS PVT LTD")
                .contains("One Lakh Twenty-Five Thousand Four Hundred Fifty")
                .contains("125450.50")
                .contains("CHQ:CHQ100025")
                .contains("TPL:HDFC_CTS_2010");
            // Zero Unicode ligature codepoints
            Assertions.assertThat(text.chars().noneMatch(c -> c >= 0xFB00 && c <= 0xFB06)).isTrue();

            Set<String> fonts = extractEmbeddedFontNames(doc);
            Assertions.assertThat(fonts.stream().anyMatch(f -> f.contains("Manrope"))).isTrue();
            Assertions.assertThat(fonts.stream().anyMatch(f -> f.contains("JetBrainsMono"))).isTrue();
        }

        // Verify omitDate=true omits DDMMYYYY digits
        byte[] undatedPdf = pdfSvc.renderChequeBatchPdf(
            new Wave7BankingOperationsService.PreparedChequePrintBatch(
                "MoneyCraft Demo Pvt Ltd", item.bankLedgerId(), item.bankLedgerName(), hdfcGeom, true, List.of(item)
            )
        );
        try (PDDocument doc = Loader.loadPDF(undatedPdf)) {
            String text = new PDFTextStripper().getText(doc);
            Assertions.assertThat(text).doesNotContain("12052025");
        }
    }

    // =========================================================================
    // W7-SRV-007: Cash Deposit Slip Exact Integer 2000..1 + Coins Arithmetic
    // =========================================================================

    @Test
    void cashDepositDenominationCalculatorEnforcesExactArithmeticAndRejectsVarianceOrNegatives() {
        // ORACLE-BNK-005 exact breakdown: 500x20 (10000) + 200x10 (2000) + 100x5 (500) + 50x5 (250) + 20x5 (100) + 10x2 (20) = 12870.00
        BankingDtos.UpsertCashDepositSlipRequest exactReq = new BankingDtos.UpsertCashDepositSlipRequest(
            UUID.randomUUID(), LocalDate.of(2025, 4, 25), "Anna Salai Branch",
            0, 20, 10, 5, 5, 5, 2, 0, 0, 0, "0.00", "Daily cash deposit"
        );
        CashDepositDenominationCalculator.ValidatedDenominations exact =
            CashDepositDenominationCalculator.validateAndSum(exactReq, 2);
        Assertions.assertThat(exact.totalAmount()).isEqualByComparingTo("12870.00");
        CashDepositDenominationCalculator.assertMatchesVoucherCashAmount(
            exact.totalAmount(), new BigDecimal("12870.00"), 2
        );

        // Coins arithmetic (500x1 + 2.50 coins = 502.50)
        BankingDtos.UpsertCashDepositSlipRequest withCoins = new BankingDtos.UpsertCashDepositSlipRequest(
            null, null, null, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, "2.50", null
        );
        Assertions.assertThat(CashDepositDenominationCalculator.validateAndSum(withCoins, 2).totalAmount())
            .isEqualByComparingTo("502.50");

        // Mismatch against voucher amount -> 422 MC-BNK-DENOM-TOTAL-MISMATCH
        Assertions.assertThatThrownBy(() -> CashDepositDenominationCalculator.assertMatchesVoucherCashAmount(
            exact.totalAmount(), new BigDecimal("12900.00"), 2
        ))
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-BNK-DENOM-TOTAL-MISMATCH");

        // Negative note count -> 422 MC-BNK-DENOM-NEGATIVE
        BankingDtos.UpsertCashDepositSlipRequest negReq = new BankingDtos.UpsertCashDepositSlipRequest(
            null, null, null, 0, -1, 0, 0, 0, 0, 0, 0, 0, 0, "0.00", null
        );
        Assertions.assertThatThrownBy(() -> CashDepositDenominationCalculator.validateAndSum(negReq, 2))
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-BNK-DENOM-NEGATIVE");
    }

    // =========================================================================
    // W7-SRV-008: Post-Dated Summary Maturity & Regularize PDC Delegation
    // =========================================================================

    @Test
    void postDatedMaturityClassificationAndRegularizePdcEndpointWorkCleanly() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID voucherId = UUID.randomUUID();
        MoneyCraftPrincipal actor = sampleCompanyAdminPrincipal(companyId, false);

        Assertions.assertThat(callClassifyPdcMaturity(LocalDate.of(2025, 4, 10), LocalDate.of(2025, 4, 15)))
            .isEqualTo("OVERDUE_FOR_REGULARIZATION");
        Assertions.assertThat(callClassifyPdcMaturity(LocalDate.of(2025, 4, 15), LocalDate.of(2025, 4, 15)))
            .isEqualTo("DUE_TODAY");
        Assertions.assertThat(callClassifyPdcMaturity(LocalDate.of(2025, 5, 1), LocalDate.of(2025, 4, 15)))
            .isEqualTo("FUTURE");
        Assertions.assertThat(callMatchesPdcFilter("OVERDUE_FOR_REGULARIZATION", "DUE")).isTrue();
        Assertions.assertThat(callMatchesPdcFilter("DUE_TODAY", "DUE")).isTrue();
        Assertions.assertThat(callMatchesPdcFilter("FUTURE", "DUE")).isFalse();

        VoucherService mockVoucherSvc = Mockito.mock(VoucherService.class);
        VoucherDtos.VoucherDetailDto regularizedDetail = new VoucherDtos.VoucherDetailDto(
            voucherId, companyId, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
            "Payment", "PAYMENT", null, "POSTED", "NORMAL", "ACCOUNTING_INVOICE", "NONE",
            false, "PAY-0099", 99L, LocalDate.of(2025, 5, 1), LocalDate.of(2025, 5, 1),
            null, null, null, null, null, null, null, null, null, null, null, null,
            false, null, "INR", "1", "45000.00", "45000.00", "Regularized PDC",
            null, 10L, 11L, 1, 2L, actor.principalId(), "admin",
            null, actor.principalId(), null, null,
            Instant.now(), Instant.now(), null, Instant.now(), null, null, null,
            List.of(), List.of(), null, List.of(), null
        );
        Mockito.when(mockVoucherSvc.regularizePostDatedVoucher(
            actor, companyId, voucherId, LocalDate.of(2025, 5, 1), "Regularized on maturity"
        )).thenReturn(new VoucherService.RegularizedPdcResult(regularizedDetail, 1));

        Wave7BankingOperationsService w7 = new Wave7BankingOperationsService(
            Mockito.mock(AuthorityGuard.class),
            Mockito.mock(RbacAuthorizationService.class),
            Mockito.mock(AuditChainService.class),
            Mockito.mock(CompanyMasterSequenceHelper.class),
            null,
            mockVoucherSvc,
            null,
            null,
            Mockito.mock(JdbcTemplate.class),
            immediateTxManager()
        );

        BankingDtos.RegularizePdcResponse resp = w7.regularizePostDatedVoucher(
            actor,
            companyId,
            voucherId,
            new BankingDtos.RegularizePdcRequest(LocalDate.of(2025, 5, 1), "Regularized on maturity")
        );
        Assertions.assertThat(resp.isPostDated()).isFalse();
        Assertions.assertThat(resp.status()).isEqualTo("POSTED");
        Assertions.assertThat(resp.updatedChequeLeafCount()).isEqualTo(1);
        Assertions.assertThat(resp.totalDebit()).isEqualTo("45000.00");
        Assertions.assertThat(resp.totalCredit()).isEqualTo("45000.00");
    }

    // =========================================================================
    // W7-SRV-009: Wave 7 Deterministic Banking PDF Slugs
    // =========================================================================

    @Test
    void allWave7BankingPdfSlugsAreRegisteredAndRenderValidBrandV020Pdfs() throws Exception {
        Assertions.assertThat(DeterministicPdfPrintService.SUPPORTED_REPORTS).contains(
            "brs", "bank-reconciliation", "cheque-register", "cheque-print",
            "deposit-slip", "cash-deposit-slip", "cheque-deposit-slip",
            "post-dated-summary", "ocr-staging"
        );

        UUID companyId = UUID.randomUUID();
        UUID bankId = UUID.randomUUID();
        MoneyCraftPrincipal principal = sampleCompanyAdminPrincipal(companyId, false);

        BankingAndBrsService brsSvc = Mockito.mock(BankingAndBrsService.class);
        Wave7BankingOperationsService w7Svc = Mockito.mock(Wave7BankingOperationsService.class);

        Mockito.when(brsSvc.getBrsSummary(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.eq(bankId),
            ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
            ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any()
        )).thenReturn(new BankingDtos.BrsSummaryDto(
            bankId, "HDFC Bank", LocalDate.of(2025, 4, 30),
            "250000.00", "10000.00", "5000.00", "245000.00", "245000.00",
            List.of(), List.of(), List.of()
        ));

        Mockito.when(w7Svc.getChequeRegister(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.any(),
            ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
            ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
            ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any()
        )).thenReturn(new BankingDtos.ChequeRegisterResponseDto(
            bankId, "HDFC Bank",
            new BankingDtos.ChequeRegisterBucketCountsDto(
                42, 3, 2, 1, 1, 1, 1, 50, "15000.00", "20000.00", "8000.00", "5000.00"
            ),
            List.of(),
            List.of()
        ));

        Mockito.when(w7Svc.listDepositSlips(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.eq("CASH"),
            ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any()
        )).thenReturn(new BankingDtos.DepositSlipListResponseDto(
            "CASH", bankId, "HDFC Bank", LocalDate.of(2025, 4, 1), LocalDate.of(2025, 4, 30),
            "12870.00", 1, List.of(),
            List.of(new BankingDtos.CashDepositSlipDto(
                UUID.randomUUID(), UUID.randomUUID(), "CNT-001", LocalDate.of(2025, 4, 25),
                bankId, "HDFC Bank", LocalDate.of(2025, 4, 25), "Anna Salai",
                "12870.00", 0, 20, 10, 5, 5, 5, 2, 0, 0, 0, "0.00", "12870.00", "0.00", true, "Cash", 1L
            ))
        ));

        Mockito.when(w7Svc.getPostDatedSummary(
            ArgumentMatchers.any(), ArgumentMatchers.eq(companyId), ArgumentMatchers.any(),
            ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any()
        )).thenReturn(new BankingDtos.PostDatedSummaryDto(
            bankId, "HDFC Bank", LocalDate.of(2025, 4, 30), null, null, "ALL",
            "250000.00", "30000.00", "15000.00", "265000.00", 2, List.of(), List.of()
        ));

        Mockito.when(brsSvc.listOcrDocuments(ArgumentMatchers.any(), ArgumentMatchers.eq(companyId)))
            .thenReturn(List.of(new BankingDtos.OcrStagedDocumentDto(
                UUID.randomUUID(), "inv-01.pdf", "application/pdf", "PURCHASE_INVOICE", "PURCHASE",
                "Apex Hardware", "33AABCM1234F1Z5", "APX/25-26/001", LocalDate.of(2025, 4, 20),
                "10000.00", "1800.00", "11800.00", "94.00", "EXTRACTED_PENDING_REVIEW",
                null, null, null, null, null, 1L
            )));

        DeterministicPdfPrintService pdfSvc = buildMinimalPdfPrintService(brsSvc, w7Svc);

        PrintDtos.ReportPrintRequest brsReq = new PrintDtos.ReportPrintRequest(
            LocalDate.of(2025, 4, 1), LocalDate.of(2025, 4, 30), LocalDate.of(2025, 4, 30),
            null, null, null, null, "UNITS", false, null, null, false, null, bankId,
            null, null, null, null, false, null, null, null, false, "A4", "PORTRAIT",
            null, null, null, null, null, null, null, null, null,
            bankId, true, "CASH", null, null, null
        );

        for (String slug : List.of("brs", "cheque-register", "cash-deposit-slip", "post-dated-summary", "ocr-staging")) {
            byte[] bytes = pdfSvc.printReportPdf(principal, companyId, slug, brsReq);
            Assertions.assertThat(new String(bytes, 0, 5, StandardCharsets.US_ASCII))
                .as("PDF header for " + slug)
                .isEqualTo("%PDF-");
            try (PDDocument doc = Loader.loadPDF(bytes)) {
                String text = new PDFTextStripper().getText(doc);
                Assertions.assertThat(text).isNotBlank();
                Set<String> fonts = extractEmbeddedFontNames(doc);
                Assertions.assertThat(fonts.stream().anyMatch(f -> f.contains("Manrope"))).isTrue();
                Assertions.assertThat(fonts.stream().anyMatch(f -> f.contains("JetBrainsMono"))).isTrue();
            }
        }
    }

    // =========================================================================
    // W7-SRV-010: OCR Connector SPI (Air-Gapped 503), Computed Confidence & Reject
    // =========================================================================

    @Test
    void ocrConnectorSpiBlockedWhenAirGappedAndConfidenceIsComputedNotHardcoded() {
        MoneyCraftProperties props = new MoneyCraftProperties();
        Assertions.assertThat(props.getConnector().isEnabled()).isFalse();

        EgressAllowlistValidator egressValidator = new EgressAllowlistValidator(props);
        StatutoryConnectorConfiguration cfg = new StatutoryConnectorConfiguration();
        OutboundConnectorAdapter ocrAdapter = cfg.ocrEngineConnectorAdapter(egressValidator);
        OutboundConnectorRegistry registry = new OutboundConnectorRegistry(
            props, egressValidator, List.of(ocrAdapter)
        );
        Assertions.assertThat(registry.listRegisteredDescriptors())
            .extracting(d -> d.connectorCode())
            .contains("OCR_ENGINE");

        UUID companyId = UUID.randomUUID();
        MoneyCraftPrincipal actor = sampleCompanyAdminPrincipal(companyId, false);

        BankingAndBrsService service = new BankingAndBrsService(
            Mockito.mock(AuthorityGuard.class),
            Mockito.mock(RbacAuthorizationService.class),
            Mockito.mock(CompanyMasterSequenceHelper.class),
            Mockito.mock(TinkCryptoService.class),
            Mockito.mock(VoucherService.class),
            Mockito.mock(AuditChainService.class),
            registry,
            objectMapper,
            Mockito.mock(JdbcTemplate.class),
            immediateTxManager()
        );

        // Requesting external OCR connector while air-gapped -> 503 MC-CONNECTOR-DISABLED
        BankingDtos.CreateOcrStagedDocRequest externalReq = new BankingDtos.CreateOcrStagedDocRequest(
            "invoice.pdf", "application/pdf", "PURCHASE_INVOICE", "PURCHASE",
            "Vendor", null, "INV-1", LocalDate.of(2025, 4, 20),
            "1000.00", "180.00", "1180.00", null, null, null, null,
            true, "OCR_ENGINE", "90.00", "90.00", "0.00", "0.00", null, List.of()
        );
        Assertions.assertThatThrownBy(() -> service.stageOcrDocument(actor, companyId, externalReq))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                Assertions.assertThat(mce.code()).isEqualTo("MC-CONNECTOR-DISABLED");
            });

        // Confidence is computed dynamically from fields/GSTIN/line items (never hardcoded 98.50!)
        String validGstin = "33AABCM1234F1Z" + ExactMoneyValidator.computeGstinMod36CheckChar("33AABCM1234F1Z");
        BigDecimal highConf = OcrConfidenceAndGstHelper.computeDeterministicConfidence(
            "Apex Supplies", validGstin, "INV-101", LocalDate.of(2025, 4, 20),
            new BigDecimal("11800.00"), new BigDecimal("1800.00"), new BigDecimal("10000.00"),
            List.of(new BankingDtos.OcrLineItemDto("Bolts", "7318", "10", "1000.00", "10000.00", "18.00", "1800.00")),
            null
        );
        BigDecimal lowConf = OcrConfidenceAndGstHelper.computeDeterministicConfidence(
            null, "BADGSTIN", null, null,
            new BigDecimal("11800.00"), BigDecimal.ZERO, new BigDecimal("11800.00"),
            List.of(), null
        );
        Assertions.assertThat(highConf).isGreaterThan(lowConf);
        Assertions.assertThat(highConf).isNotEqualByComparingTo("98.50");
        Assertions.assertThat(lowConf).isNotEqualByComparingTo("98.50");

        // Taxable + tax != total -> 422 MC-OCR-AMOUNT-MISMATCH
        Assertions.assertThatThrownBy(() -> OcrConfidenceAndGstHelper.validateAndResolveAmounts(
            "10000.00", "1800.00", "900.00", "900.00", "0.00", "0.00", "12000.00", 2
        ))
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-OCR-AMOUNT-MISMATCH");

        // Reject OCR with short reason -> 422 MC-OCR-REJECT-REASON-REQUIRED
        Assertions.assertThatThrownBy(() -> service.rejectOcrDocument(
            actor, companyId, UUID.randomUUID(), new BankingDtos.RejectOcrDocumentRequest("REJECTED", "bad")
        ))
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-OCR-REJECT-REASON-REQUIRED");
    }

    // =========================================================================
    // W7-SRV-011: SUPER_ADMIN Vault X-Step-Up-Proof, SPI Status, Zero-Secret History & Air-Gap Connected Banking
    // =========================================================================

    @Test
    void superAdminVaultAcceptsStepUpProofAliasExposesSpiStatusWithoutSecretsAndEnforcesAirGap() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID profileId = UUID.randomUUID();
        UUID bankLedgerId = UUID.randomUUID();
        UUID stepUpProof = UUID.randomUUID();

        GovernmentIntegrationService mockGovSvc = Mockito.mock(GovernmentIntegrationService.class);
        GovernmentIntegrationDtos.OutboundConnectorStatusResponse statusResp =
            new GovernmentIntegrationDtos.OutboundConnectorStatusResponse(
                false,
                "AIR_GAPPED_DISABLED_BY_DEFAULT",
                List.of(),
                List.of(
                    new GovernmentIntegrationDtos.OutboundConnectorStatusItemDto(
                        "OCR_ENGINE", "Document OCR Connector", "DOCUMENT_OCR",
                        List.of("ocr.moneycraft.local"), false
                    )
                )
            );
        Mockito.when(mockGovSvc.getOutboundConnectorsStatus()).thenReturn(statusResp);

        List<GovernmentIntegrationDtos.CredentialVersionHistoryDto> versions = List.of(
            new GovernmentIntegrationDtos.CredentialVersionHistoryDto(
                UUID.randomUUID(), profileId, "1", "SANDBOX", UUID.randomUUID(),
                "ACTIVE", List.of("client_id", "client_secret"), 2,
                "superadmin", OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC), null
            )
        );
        Mockito.when(mockGovSvc.listCredentialVersions(profileId)).thenReturn(versions);

        GovernmentIntegrationDtos.GovernmentIntegrationProfileDto createdProfile =
            new GovernmentIntegrationDtos.GovernmentIntegrationProfileDto(
                profileId, "HDFC-SBX-01", "HDFC Corporate Sandbox", "HDFC_CBX", "HDFC_CBX",
                "HDFC_CBX_SANDBOX_V1", "CONNECTED_BANKING", "SANDBOX", companyId, "BANK_CORP_ID",
                "CORP123456", List.of("BANK-STMT-PULL", "BANK-TRANSFER-PAYMENT"), "CONSENT-01",
                "DRAFT", "0", null, List.of(), null, null, null, null, null, "1",
                "\"gov:" + profileId + ":1\"", OffsetDateTime.now(ZoneOffset.UTC),
                bankLedgerId, "HDFC Bank"
            );
        Mockito.when(mockGovSvc.createProfile(
            ArgumentMatchers.anyString(),
            ArgumentMatchers.eq(stepUpProof.toString()),
            ArgumentMatchers.any(byte[].class)
        )).thenReturn(new GovernmentIntegrationService.ProfileMutationResult(
            createdProfile, createdProfile.etag(), false
        ));

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new GovernmentIntegrationController(mockGovSvc))
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();

        // 1. Outbound Connector SPI status endpoint
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/admin/outbound-connectors/status"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.connectorSpiEnabled").value(false))
            .andExpect(MockMvcResultMatchers.jsonPath("$.connectors[0].connectorCode").value("OCR_ENGINE"));

        // 2. Credential version history metadata (verify zero secret/ciphertext keys)
        String historyJson = mvc.perform(MockMvcRequestBuilders.get(
                "/api/v1/admin/government-integration-profiles/{pid}/credential-versions", profileId
            ))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$[0].credentialRevision").value("1"))
            .andExpect(MockMvcResultMatchers.jsonPath("$[0].slotCount").value(2))
            .andExpect(MockMvcResultMatchers.jsonPath("$[0].slotKeys[0]").value("client_id"))
            .andReturn().getResponse().getContentAsString();
        Assertions.assertThat(historyJson)
            .doesNotContain("secretEnvelopeGcm")
            .doesNotContain("ciphertext")
            .doesNotContain("plaintext");

        // 3. X-Step-Up-Proof header alias forwarded identically to createProfile
        mvc.perform(MockMvcRequestBuilders.post("/api/v1/admin/government-integration-profiles")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .header("X-Step-Up-Proof", stepUpProof.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"profileName\":\"HDFC Corporate Sandbox\"}"))
            .andExpect(MockMvcResultMatchers.status().isCreated())
            .andExpect(MockMvcResultMatchers.jsonPath("$.mappedBankLedgerId").value(bankLedgerId.toString()))
            .andExpect(MockMvcResultMatchers.jsonPath("$.mappedBankLedgerName").value("HDFC Bank"));

        // 4. Connected Banking air-gap guard: PRODUCTION statement pull & live payout -> 503 MC-CONNECTOR-DISABLED
        MoneyCraftProperties props = new MoneyCraftProperties();
        OutboundConnectorRegistry airGappedRegistry = new OutboundConnectorRegistry(
            props, new EgressAllowlistValidator(props), List.of()
        );
        GovernmentIntegrationService mockBindingSvc = Mockito.mock(GovernmentIntegrationService.class);
        GovernmentIntegrationDtos.ConnectedBankingProfileBinding prodBinding =
            new GovernmentIntegrationDtos.ConnectedBankingProfileBinding(
                profileId, "ICICI-PROD", "ICICI CIB Prod", "ICICI_CIB", "ICICI_CIB",
                "PRODUCTION", companyId, "CORP999", "ACTIVE", bankLedgerId, "ICICI Current A/c",
                List.of("BANK-STMT-PULL", "BANK-COMPOSITE-PAYOUT"), 3L, "https://apibankingone.icicibank.com/health"
            );
        Mockito.when(mockBindingSvc.requireActiveConnectedBankingProfile(
            ArgumentMatchers.eq(companyId), ArgumentMatchers.eq(profileId),
            ArgumentMatchers.anySet(), ArgumentMatchers.anyString()
        )).thenReturn(prodBinding);

        Wave7BankingOperationsService w7 = new Wave7BankingOperationsService(
            Mockito.mock(AuthorityGuard.class),
            Mockito.mock(RbacAuthorizationService.class),
            Mockito.mock(AuditChainService.class),
            Mockito.mock(CompanyMasterSequenceHelper.class),
            Mockito.mock(BankingAndBrsService.class),
            Mockito.mock(VoucherService.class),
            mockBindingSvc,
            airGappedRegistry,
            Mockito.mock(JdbcTemplate.class),
            immediateTxManager()
        );
        MoneyCraftPrincipal superAdmin = sampleCompanyAdminPrincipal(companyId, true);

        Assertions.assertThatThrownBy(() -> w7.pullConnectedBankStatement(
            superAdmin, companyId, profileId,
            new BankingDtos.ConnectedBankStatementPullRequest(LocalDate.of(2025, 4, 1), LocalDate.of(2025, 4, 10), null)
        ))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                Assertions.assertThat(mce.code()).isEqualTo("MC-CONNECTOR-DISABLED");
            });

        Assertions.assertThatThrownBy(() -> w7.stageConnectedBankPayout(
            superAdmin, companyId, profileId,
            new BankingDtos.StageConnectedBankPayoutRequest(
                null, "Acme Vendor", "123456789012", "HDFC0000240", "NEFT", "10000.00", "Live attempt", true
            )
        ))
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-CONNECTOR-DISABLED");

        Assertions.assertThat(callMaskAccountNumber("123456789012")).isEqualTo("XXXX9012");
    }

    // =========================================================================
    // W7-SRV-012: F12 BANKING_BRS, +17/+33 Keyboard Registry & OpenAPI v1 YAML
    // =========================================================================

    @Test
    void f12BankingBrsDefaultsKeyboardRegistryAllWave7IdsAndOpenApiYamlHasZeroDanglingRefs() throws Exception {
        // 1. Company F12 BANKING_BRS defaults
        CompanyDtos.BankingBrsF12ConfigDto defaults = CompanyDtos.BankingBrsF12ConfigDto.defaults();
        Assertions.assertThat(defaults.includeReconciled()).isFalse();
        Assertions.assertThat(defaults.showRemarks()).isTrue();
        Assertions.assertThat(defaults.showFavouringName()).isTrue();
        Assertions.assertThat(defaults.defaultDateToleranceDays()).isEqualTo(5);
        Assertions.assertThat(defaults.autoStageProbableMatches()).isTrue();

        // 2 & 3. All +17 Wave 7 keyboard contexts & all +33 Wave 7 keyboard commands from SHORTCUT_SPEC.md §4
        List<String> expectedWave7Contexts = List.of(
            "banking.brs",
            "banking.statementImport",
            "banking.brsConfigure",
            "banking.brsCreateVoucher",
            "banking.chequeRegister",
            "banking.chequeBookCreate",
            "banking.chequeStatus",
            "banking.chequePrintConfig",
            "banking.depositSlip",
            "banking.postDated",
            "banking.pdcRegularize",
            "banking.ocrStaging",
            "banking.ocrReview",
            "banking.ocrReject",
            "government.vault",
            "government.credentialStage",
            "government.bankLedgerLink"
        );
        List<String> expectedWave7Commands = List.of(
            "banking.importStatement",
            "banking.brsConfigure",
            "banking.brsAcceptMatch",
            "banking.brsRejectMatch",
            "banking.brsUnmatch",
            "banking.brsCreateVoucher",
            "banking.brsConsolidateVoucher",
            "banking.brsPrintStatement",
            "banking.chequeBookCreate",
            "banking.chequeMarkCancelled",
            "banking.chequeMarkBlank",
            "banking.chequePrint",
            "banking.chequePrintConfig",
            "banking.depositSlipCash",
            "banking.depositSlipCheque",
            "banking.depositSlipSaveDenom",
            "banking.depositSlipPrint",
            "banking.pdcRegularize",
            "banking.pdcCancel",
            "banking.pdcPrint",
            "banking.ocrStageDocument",
            "banking.ocrEditFields",
            "banking.ocrConvertVoucher",
            "banking.ocrRejectDocument",
            "government.openVault",
            "government.createProfile",
            "government.stageCredentials",
            "government.rotateCredentials",
            "government.validateConnection",
            "government.activateProfile",
            "government.linkBankLedger",
            "government.pullBankStatement",
            "government.stagePayoutInstruction"
        );
        Assertions.assertThat(expectedWave7Contexts).hasSize(17);
        Assertions.assertThat(expectedWave7Commands).hasSize(33);

        // Validate every single Wave 7 context and command through UiPreferencesService.validateClosedKeyboardNode
        for (int i = 0; i < expectedWave7Commands.size(); i++) {
            String ctx = expectedWave7Contexts.get(i % expectedWave7Contexts.size());
            String cmd = expectedWave7Commands.get(i);
            JsonNode validNode = objectMapper.readTree(
                """
                {
                  "version": 1,
                  "mode": "MODIFIER",
                  "locale": "en-GB",
                  "profileId": "mc-en-gb-qualified-mod-v1",
                  "overrides": [
                    { "contextId": "%s", "commandId": "%s", "chordId": "Alt+Shift+B" }
                  ]
                }
                """.formatted(ctx, cmd)
            );
            UiPreferencesDtos.KeyboardPreferenceV1Dto parsed =
                UiPreferencesService.validateClosedKeyboardNode(validNode);
            Assertions.assertThat(parsed.overrides()).hasSize(1);
            Assertions.assertThat(parsed.overrides().getFirst().contextId()).isEqualTo(ctx);
            Assertions.assertThat(parsed.overrides().getFirst().commandId()).isEqualTo(cmd);
        }

        // Unknown context / unknown command must still be rejected with 400
        JsonNode badCtx = objectMapper.readTree(
            """
            {
              "version": 1,
              "mode": "MODIFIER",
              "locale": "en-GB",
              "profileId": "mc-en-gb-qualified-mod-v1",
              "overrides": [
                { "contextId": "banking.nonExistentUnknownContext", "commandId": "banking.importStatement", "chordId": "Alt+Shift+B" }
              ]
            }
            """
        );
        Assertions.assertThatThrownBy(() -> UiPreferencesService.validateClosedKeyboardNode(badCtx))
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).status())
            .isEqualTo(HttpStatus.BAD_REQUEST);

        JsonNode badCmd = objectMapper.readTree(
            """
            {
              "version": 1,
              "mode": "MODIFIER",
              "locale": "en-GB",
              "profileId": "mc-en-gb-qualified-mod-v1",
              "overrides": [
                { "contextId": "banking.brs", "commandId": "banking.unknown.hackCommand", "chordId": "Alt+Shift+B" }
              ]
            }
            """
        );
        Assertions.assertThatThrownBy(() -> UiPreferencesService.validateClosedKeyboardNode(badCmd))
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).status())
            .isEqualTo(HttpStatus.BAD_REQUEST);

        // 4. OpenAPI moneycraft-v1.yaml SnakeYAML parse + Wave 7 paths + 0 dangling $ref
        try (InputStream in = new ClassPathResource("openapi/moneycraft-v1.yaml").getInputStream()) {
            Object loaded = new Yaml().load(in);
            Assertions.assertThat(loaded).isInstanceOf(Map.class);
            @SuppressWarnings("unchecked")
            Map<String, Object> doc = (Map<String, Object>) loaded;
            @SuppressWarnings("unchecked")
            Map<String, Object> paths = (Map<String, Object>) doc.get("paths");

            Assertions.assertThat(paths.keySet()).contains(
                "/admin/outbound-connectors/status",
                "/admin/government-integration-profiles/{profileId}/credential-versions",
                "/companies/{companyId}/banking/brs/summary",
                "/companies/{companyId}/banking/brs/potential-matches",
                "/companies/{companyId}/banking/brs/matches/{matchId}/accept",
                "/companies/{companyId}/banking/brs/matches/{matchId}/reject",
                "/companies/{companyId}/banking/brs/matches/{matchId}",
                "/companies/{companyId}/banking/brs/create-voucher",
                "/companies/{companyId}/banking/cheques/register",
                "/companies/{companyId}/banking/cheques/leaves/{leafId}/status",
                "/companies/{companyId}/banking/cheques/print-config/presets",
                "/companies/{companyId}/banking/cheques/print-config/{bankLedgerId}",
                "/companies/{companyId}/banking/cheques/pending-print",
                "/companies/{companyId}/banking/cheques/print-pdf",
                "/companies/{companyId}/banking/deposit-slips",
                "/companies/{companyId}/banking/deposit-slips/cash/{journalId}/denominations",
                "/companies/{companyId}/banking/post-dated-summary",
                "/companies/{companyId}/banking/post-dated/{voucherId}/regularize",
                "/companies/{companyId}/banking/ocr-staging/documents/{docId}",
                "/companies/{companyId}/banking/ocr-staging/documents/{docId}/reject",
                "/companies/{companyId}/banking/connected/{profileId}/pull-statement",
                "/companies/{companyId}/banking/connected/{profileId}/stage-payout",
                "/companies/{companyId}/banking/connected/{profileId}/staging"
            );

            List<String> danglingRefs = new ArrayList<>();
            collectDanglingRefs(doc, doc, "root", danglingRefs);
            Assertions.assertThat(danglingRefs).isEmpty();
        }
    }

    // =========================================================================
    // Retry Round 1 Regressions: DEFECT-W7-001 & DEFECT-W7-002 SQL-vs-DDL Parity
    // =========================================================================

    @Test
    @SuppressWarnings("unchecked")
    void chequePrintBatchQueriesCompanyMailingAndLegalNameNeverNonExistentNameColumn() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID bankLedgerId = UUID.randomUUID();
        UUID journalId = UUID.randomUUID();
        UUID leafId = UUID.randomUUID();
        MoneyCraftPrincipal actor = sampleCompanyAdminPrincipal(companyId, false);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("currency_scale"),
            ArgumentMatchers.eq(Integer.class),
            ArgumentMatchers.eq(companyId)
        )).thenReturn(2);
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("FROM mc_company"),
            ArgumentMatchers.eq(String.class),
            ArgumentMatchers.eq(companyId)
        )).thenReturn("Acme Trading Pvt Ltd");

        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_journal j"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenAnswer(inv -> {
            var rs = Mockito.mock(java.sql.ResultSet.class);
            Mockito.when(rs.getObject("journal_id", UUID.class)).thenReturn(journalId);
            Mockito.when(rs.getString("journal_status")).thenReturn("POSTED");
            Mockito.when(rs.getString("voucher_number")).thenReturn("PAY-0001");
            Mockito.when(rs.getObject("voucher_date", LocalDate.class)).thenReturn(LocalDate.of(2025, 4, 20));
            Mockito.when(rs.getObject("bank_ledger_id", UUID.class)).thenReturn(bankLedgerId);
            Mockito.when(rs.getString("bank_ledger_name")).thenReturn("HDFC Bank Current A/c");
            Mockito.when(rs.getObject("leaf_id", UUID.class)).thenReturn(leafId);
            Mockito.when(rs.getString("leaf_status")).thenReturn("ISSUED");
            Mockito.when(rs.getString("cheque_number")).thenReturn("100001");
            Mockito.when(rs.getObject("cheque_date", LocalDate.class)).thenReturn(LocalDate.of(2025, 4, 20));
            Mockito.when(rs.getString("payee_name")).thenReturn("Vendor Ltd");
            Mockito.when(rs.getBigDecimal("amount")).thenReturn(new BigDecimal("15000.00"));
            RowMapper<?> mapper = inv.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        });
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_cheque_print_config"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of());

        Wave7BankingOperationsService w7 = new Wave7BankingOperationsService(
            Mockito.mock(AuthorityGuard.class),
            Mockito.mock(RbacAuthorizationService.class),
            Mockito.mock(AuditChainService.class),
            Mockito.mock(CompanyMasterSequenceHelper.class),
            null,
            null,
            null,
            null,
            jdbc,
            immediateTxManager()
        );

        Wave7BankingOperationsService.PreparedChequePrintBatch batch = w7.prepareChequePrintBatchAndStamp(
            actor,
            companyId,
            new BankingDtos.ChequePrintPdfRequest(bankLedgerId, List.of(journalId), List.of(), false, false, null)
        );

        Assertions.assertThat(batch.companyName()).isEqualTo("Acme Trading Pvt Ltd");
        Assertions.assertThat(batch.items()).hasSize(1);

        ArgumentCaptor<String> companySqlCaptor = ArgumentCaptor.forClass(String.class);
        Mockito.verify(jdbc).queryForObject(
            companySqlCaptor.capture(),
            ArgumentMatchers.eq(String.class),
            ArgumentMatchers.eq(companyId)
        );
        String executedSql = companySqlCaptor.getValue();
        Assertions.assertThat(executedSql)
            .contains("mailing_name")
            .contains("legal_name")
            .contains("FROM mc_company")
            .doesNotContain("SELECT name FROM mc_company");
    }

    @Test
    @SuppressWarnings("unchecked")
    void ocrDutyLedgerResolutionQueriesDutyHeadColumnAndMapsSgstToSgstUtgst() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID sgstLedgerId = UUID.randomUUID();
        UUID cgstLedgerId = UUID.randomUUID();

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        Mockito.when(jdbc.query(
            ArgumentMatchers.anyString(),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("SGST_UTGST"),
            ArgumentMatchers.eq("%SGST%")
        )).thenReturn(List.of(sgstLedgerId));
        Mockito.when(jdbc.query(
            ArgumentMatchers.anyString(),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("CGST"),
            ArgumentMatchers.eq("%CGST%")
        )).thenReturn(List.of(cgstLedgerId));

        BankingAndBrsService service = new BankingAndBrsService(
            Mockito.mock(AuthorityGuard.class),
            Mockito.mock(RbacAuthorizationService.class),
            Mockito.mock(CompanyMasterSequenceHelper.class),
            Mockito.mock(TinkCryptoService.class),
            Mockito.mock(VoucherService.class),
            Mockito.mock(AuditChainService.class),
            null,
            objectMapper,
            jdbc,
            immediateTxManager()
        );

        var method = BankingAndBrsService.class.getDeclaredMethod(
            "resolveOptionalDutyLedger", UUID.class, UUID.class, String.class
        );
        method.setAccessible(true);

        UUID resolvedSgst = (UUID) method.invoke(service, companyId, null, "SGST");
        UUID resolvedCgst = (UUID) method.invoke(service, companyId, null, "CGST");
        Assertions.assertThat(resolvedSgst).isEqualTo(sgstLedgerId);
        Assertions.assertThat(resolvedCgst).isEqualTo(cgstLedgerId);

        ArgumentCaptor<String> sgstSqlCaptor = ArgumentCaptor.forClass(String.class);
        Mockito.verify(jdbc).query(
            sgstSqlCaptor.capture(),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("SGST_UTGST"),
            ArgumentMatchers.eq("%SGST%")
        );
        String sgstSql = sgstSqlCaptor.getValue();
        Assertions.assertThat(sgstSql)
            .contains("l.duty_head")
            .doesNotContain("gst_duty_head");

        ArgumentCaptor<String> cgstSqlCaptor = ArgumentCaptor.forClass(String.class);
        Mockito.verify(jdbc).query(
            cgstSqlCaptor.capture(),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("CGST"),
            ArgumentMatchers.eq("%CGST%")
        );
        Assertions.assertThat(cgstSqlCaptor.getValue())
            .contains("l.duty_head")
            .doesNotContain("gst_duty_head");
    }

    // =========================================================================
    // Test helpers
    // =========================================================================

    private static String callClassifyChequeBucket(String status, LocalDate bankersDate, String reconStatus) {
        try {
            var m = Wave7BankingOperationsService.class.getDeclaredMethod(
                "classifyChequeLeafBucket", String.class, LocalDate.class, String.class
            );
            m.setAccessible(true);
            return (String) m.invoke(null, status, bankersDate, reconStatus);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String callClassifyPdcMaturity(LocalDate effectiveDate, LocalDate asOfDate) {
        try {
            var m = Wave7BankingOperationsService.class.getDeclaredMethod(
                "classifyPdcMaturity", LocalDate.class, LocalDate.class
            );
            m.setAccessible(true);
            return (String) m.invoke(null, effectiveDate, asOfDate);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static boolean callMatchesPdcFilter(String maturity, String filter) {
        try {
            var m = Wave7BankingOperationsService.class.getDeclaredMethod(
                "matchesPdcStatusFilter", String.class, String.class
            );
            m.setAccessible(true);
            return (Boolean) m.invoke(null, maturity, filter);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String callMaskAccountNumber(String raw) {
        try {
            var m = Wave7BankingOperationsService.class.getDeclaredMethod("maskAccountNumber", String.class);
            m.setAccessible(true);
            return (String) m.invoke(null, raw);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @SuppressWarnings("unchecked")
    private DeterministicPdfPrintService buildMinimalPdfPrintService(
        BankingAndBrsService brsSvc,
        Wave7BankingOperationsService w7Svc
    ) {
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_company"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenAnswer(inv -> {
            // Return synthetic CompanyPrintHeader via reflection-free map mock on ResultSet
            var rs = Mockito.mock(java.sql.ResultSet.class);
            Mockito.when(rs.getString("code")).thenReturn("MCDEMO");
            Mockito.when(rs.getString("legal_name")).thenReturn("MoneyCraft Demo Pvt Ltd");
            Mockito.when(rs.getString("state_name")).thenReturn("Tamil Nadu");
            Mockito.when(rs.getString("address_lines")).thenReturn("100 Mount Road, Chennai");
            Mockito.when(rs.getString("pan_masked")).thenReturn("AABCM****F");
            Mockito.when(rs.getInt("currency_scale")).thenReturn(2);
            RowMapper<?> mapper = inv.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        });
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_company_gstin"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of("33AABCM1234F1Z5"));

        return new DeterministicPdfPrintService(
            rbac,
            Mockito.mock(VoucherService.class),
            Mockito.mock(FinancialStatementService.class),
            null,
            Mockito.mock(ValuationService.class),
            null,
            new PlaywrightBrowserPool(),
            null,
            null,
            null,
            brsSvc,
            w7Svc,
            jdbc,
            immediateTxManager(),
            "pdfbox"
        );
    }

    private static Set<String> extractEmbeddedFontNames(PDDocument doc) throws Exception {
        Set<String> names = new HashSet<>();
        for (PDPage page : doc.getPages()) {
            PDResources res = page.getResources();
            if (res == null) {
                continue;
            }
            for (COSName fontName : res.getFontNames()) {
                PDFont font = res.getFont(fontName);
                if (font != null && font.getName() != null) {
                    names.add(font.getName());
                }
            }
        }
        return names;
    }

    private static MoneyCraftPrincipal sampleCompanyAdminPrincipal(UUID companyId, boolean superAdmin) {
        List<SystemRole> sysRoles = superAdmin ? List.of(SystemRole.INSTALLATION_OWNER) : List.of();
        return new MoneyCraftPrincipal(
            UUID.randomUUID(),
            "PERSON",
            superAdmin ? "superadmin" : "companyadmin",
            superAdmin ? "Super Admin" : "Company Admin",
            sysRoles,
            List.of(
                new CompanyGrantInfo(UUID.randomUUID(), companyId, CompanyRole.COMPANY_ADMIN, List.of(), null, true)
            ),
            false,
            superAdmin,
            null,
            List.of(),
            List.of(),
            null,
            null,
            null,
            null,
            null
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
            }

            @Override
            public void rollback(TransactionStatus status) {
            }
        };
    }

    private static String readClasspathUtf8(String path) throws Exception {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @SuppressWarnings("unchecked")
    private static void collectDanglingRefs(
        Map<String, Object> root,
        Object node,
        String path,
        List<String> dangling
    ) {
        if (node instanceof Map<?, ?> map) {
            Object refObj = map.get("$ref");
            if (refObj instanceof String ref && ref.startsWith("#/")) {
                String[] parts = ref.substring(2).split("/");
                Object cur = root;
                for (String p : parts) {
                    if (cur instanceof Map<?, ?> m && m.containsKey(p)) {
                        cur = m.get(p);
                    } else {
                        dangling.add(path + " -> " + ref);
                        break;
                    }
                }
            }
            for (Map.Entry<?, ?> e : map.entrySet()) {
                collectDanglingRefs(root, e.getValue(), path + "." + e.getKey(), dangling);
            }
        } else if (node instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                collectDanglingRefs(root, list.get(i), path + "[" + i + "]", dangling);
            }
        }
    }
}
