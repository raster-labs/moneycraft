package com.raster.moneycraft.statutory.service;

import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.error.GlobalProblemExceptionHandler;
import com.raster.moneycraft.foundation.security.CompanyGrantInfo;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.inventory.service.ValuationService;
import com.raster.moneycraft.reporting.dto.ReportingDtos;
import com.raster.moneycraft.reporting.service.FinancialStatementService;
import com.raster.moneycraft.reporting.service.TallyLevel3ReportingService;
import com.raster.moneycraft.reporting.web.FinancialReportingController;
import java.io.InputStream;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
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

/**
 * Pure JUnit 5 unit tests covering:
 * - GAP-W3-SRV-004 (GST tax side truth table: Sales=CR, Purchase=DR, Credit Note=DR, Debit Note=CR),
 * - GAP-W3-SRV-003 (Statutory post-dated deferral, FinancialReportingController includePostDated & basis,
 *                   TallyLevel3ReportingService POST_DATED_VOUCHERS / POST_DATED_SUMMARY exception report),
 * - OpenAPI v1 YAML synchronization for all Wave 3 paths, parameters, and schemas.
 */
class Wave3GstTaxSideAndOpenApiUnitTest {

    // =========================================================================
    // GAP-W3-SRV-004: Exact GST Tax Side Truth Table
    // =========================================================================

    @Test
    void determineTaxSideReturnsCanonicalSidesForAllFourGstVoucherCategories() {
        // Sales -> CR (Output GST payable increases on Credit)
        Assertions.assertThat(GstAndTdsComputationService.determineTaxSide("SALES")).isEqualTo("CR");
        // Purchase -> DR (Input Tax Credit increases on Debit)
        Assertions.assertThat(GstAndTdsComputationService.determineTaxSide("PURCHASE")).isEqualTo("DR");
        // Sales Return (Credit Note) -> DR (Reduces Output GST liability on Debit, opposite of Sales CR)
        Assertions.assertThat(GstAndTdsComputationService.determineTaxSide("CREDIT_NOTE")).isEqualTo("DR");
        // Purchase Return / Supplementary (Debit Note) -> CR (Reduces ITC / increases Output GST on Credit, opposite of Purchase DR)
        Assertions.assertThat(GstAndTdsComputationService.determineTaxSide("DEBIT_NOTE")).isEqualTo("CR");
    }

    // =========================================================================
    // GAP-W3-SRV-003: Statutory & Reporting Post-Dated Deferral + Exceptions
    // =========================================================================

    @Test
    void computeAndPersistJournalStatutorySkipsPostDatedJournals() {
        UUID companyId = UUID.randomUUID();
        UUID journalId = UUID.randomUUID();

        AuthorityGuard authorityGuard = Mockito.mock(AuthorityGuard.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        CompanyMasterSequenceHelper seqHelper = Mockito.mock(CompanyMasterSequenceHelper.class);
        StatRulePackAndGstMasterService rulePackSvc = Mockito.mock(StatRulePackAndGstMasterService.class);
        AuditChainService audit = Mockito.mock(AuditChainService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);

        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_journal j"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(journalId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(journalId);
            Mockito.when(rs.getObject("voucher_date", LocalDate.class)).thenReturn(LocalDate.of(2025, 6, 15));
            Mockito.when(rs.getObject("effective_date", LocalDate.class)).thenReturn(LocalDate.of(2025, 6, 15));
            Mockito.when(rs.getString("status")).thenReturn("POSTED");
            Mockito.when(rs.getString("posting_nature")).thenReturn("NORMAL");
            Mockito.when(rs.getBoolean("is_post_dated")).thenReturn(true);
            Mockito.when(rs.getObject("party_ledger_id", UUID.class)).thenReturn(null);
            Mockito.when(rs.getObject("accounting_ledger_id", UUID.class)).thenReturn(null);
            Mockito.when(rs.getString("place_of_supply_state")).thenReturn("33");
            Mockito.when(rs.getObject("company_gstin_id", UUID.class)).thenReturn(null);
            Mockito.when(rs.getString("party_gstin")).thenReturn(null);
            Mockito.when(rs.getString("party_state_code")).thenReturn("33");
            Mockito.when(rs.getBoolean("is_reverse_charge")).thenReturn(false);
            Mockito.when(rs.getString("export_type")).thenReturn(null);
            Mockito.when(rs.getObject("reversal_of_journal_id", UUID.class)).thenReturn(null);
            Mockito.when(rs.getString("base_category")).thenReturn("SALES");
            Mockito.when(rs.getShort("currency_scale")).thenReturn((short) 2);
            return List.of(mapper.mapRow(rs, 0));
        });

        GstAndTdsComputationService service = new GstAndTdsComputationService(
            authorityGuard,
            rbac,
            seqHelper,
            rulePackSvc,
            audit,
            jdbc,
            immediateTxManager()
        );

        service.computeAndPersistJournalStatutory(companyId, journalId);

        // Must return early before loading rule pack or inserting mc_tax_allocation
        Mockito.verify(rulePackSvc, Mockito.never()).loadActiveRulePack(ArgumentMatchers.any());
        Mockito.verify(jdbc, Mockito.never()).update(
            ArgumentMatchers.contains("INSERT INTO mc_tax_allocation"),
            ArgumentMatchers.<Object[]>any()
        );
    }

    @Test
    void financialReportingControllerForwardsIncludePostDatedAndBasisParameter() throws Exception {
        UUID companyId = UUID.randomUUID();
        FinancialStatementService stmtSvc = Mockito.mock(FinancialStatementService.class);
        TallyLevel3ReportingService l3Svc = Mockito.mock(TallyLevel3ReportingService.class);

        Mockito.when(stmtSvc.getTrialBalance(
            ArgumentMatchers.nullable(MoneyCraftPrincipal.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.nullable(LocalDate.class),
            ArgumentMatchers.nullable(LocalDate.class),
            ArgumentMatchers.eq(false),
            ArgumentMatchers.eq(true)
        )).thenReturn(new ReportingDtos.TrialBalanceReportDto(
            LocalDate.of(2025, 4, 1),
            LocalDate.of(2026, 3, 31),
            false,
            List.of(),
            List.of(),
            "0.00",
            "0.00",
            "0.00",
            "0.00",
            "0.00",
            "0.00",
            "0.00",
            "0.00",
            "0.00",
            true
        ));

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new FinancialReportingController(stmtSvc, l3Svc))
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();

        mvc.perform(
            MockMvcRequestBuilders.get("/api/v1/companies/{cid}/reports/trial-balance", companyId)
                .param("basis", "INCLUDE_POST_DATED")
        )
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.isBalanced").value(true));

        Mockito.verify(stmtSvc).getTrialBalance(
            ArgumentMatchers.nullable(MoneyCraftPrincipal.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.eq(false),
            ArgumentMatchers.eq(true)
        );
    }

    @Test
    void tallyLevel3ReportingServiceSupportsPostDatedVouchersExceptionReport() {
        UUID companyId = UUID.randomUUID();
        UUID voucherId = UUID.randomUUID();
        MoneyCraftPrincipal user = new MoneyCraftPrincipal(
            UUID.randomUUID(),
            "PERSON",
            "auditor",
            "Auditor User",
            List.of(),
            List.of(new CompanyGrantInfo(
                UUID.randomUUID(), companyId, CompanyRole.AUDITOR_APPROVER,
                List.of(), List.of(), null, false, "EXPLICIT", null
            )),
            false,
            null,
            List.of(),
            List.of()
        );

        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        FinancialStatementService finSvc = Mockito.mock(FinancialStatementService.class);
        ValuationService valSvc = Mockito.mock(ValuationService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);

        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_company"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getInt("currency_scale")).thenReturn(2);
            Mockito.when(rs.getString("base_currency_code")).thenReturn("INR");
            Mockito.when(rs.getObject("financial_year_from", LocalDate.class)).thenReturn(LocalDate.of(2025, 4, 1));
            Mockito.when(rs.getObject("books_beginning_from", LocalDate.class)).thenReturn(LocalDate.of(2025, 4, 1));
            return List.of(mapper.mapRow(rs, 0));
        });

        AtomicReference<String> capturedSql = new AtomicReference<>();
        Mockito.doAnswer(inv -> {
            capturedSql.set(inv.getArgument(0));
            RowCallbackHandler rch = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(voucherId);
            Mockito.when(rs.getObject("voucher_date", LocalDate.class)).thenReturn(LocalDate.of(2025, 7, 15));
            Mockito.when(rs.getObject("reversing_applicable_upto", LocalDate.class)).thenReturn(null);
            Mockito.when(rs.getString("voucher_number")).thenReturn("PMT-PD-01");
            Mockito.when(rs.getString("status")).thenReturn("POSTED");
            Mockito.when(rs.getString("posting_nature")).thenReturn("NORMAL");
            Mockito.when(rs.getBoolean("is_post_dated")).thenReturn(true);
            Mockito.when(rs.getBigDecimal("total_debit")).thenReturn(new BigDecimal("25000.00"));
            Mockito.when(rs.getBigDecimal("total_credit")).thenReturn(new BigDecimal("25000.00"));
            Mockito.when(rs.getString("narration")).thenReturn("Post-dated cheque");
            Mockito.when(rs.getString("vt_name")).thenReturn("Payment");
            Mockito.when(rs.getString("base_category")).thenReturn("PAYMENT");
            Mockito.when(rs.getString("particulars")).thenReturn("Vendor A");
            rch.processRow(rs);
            return null;
        }).when(jdbc).query(
            ArgumentMatchers.contains("FROM mc_journal j"),
            ArgumentMatchers.any(RowCallbackHandler.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.any(LocalDate.class),
            ArgumentMatchers.any(LocalDate.class)
        );

        TallyLevel3ReportingService l3 = new TallyLevel3ReportingService(
            rbac, finSvc, valSvc, jdbc, immediateTxManager()
        );

        ReportingDtos.ExceptionReportDto report = l3.getExceptions(
            user,
            companyId,
            "POST_DATED_VOUCHERS",
            LocalDate.of(2025, 4, 1),
            LocalDate.of(2026, 3, 31),
            LocalDate.of(2025, 7, 31)
        );

        Assertions.assertThat(capturedSql.get()).contains("j.is_post_dated = true");
        Assertions.assertThat(report.type()).isEqualTo("POST_DATED_VOUCHERS");
        Assertions.assertThat(report.rows()).hasSize(1);
        Assertions.assertThat(report.rows().getFirst().status()).isEqualTo("POST_DATED");
        Assertions.assertThat(report.rows().getFirst().debitAmount()).isEqualTo("25000.00");
    }

    // =========================================================================
    // OpenAPI v1 YAML Contract Synchronization Verification
    // =========================================================================

    @Test
    @SuppressWarnings("unchecked")
    void openApiSpecDocumentsAllWave3EndpointsParametersAndDtoFields() throws Exception {
        Map<String, Object> root;
        try (InputStream is = getClass().getResourceAsStream("/openapi/moneycraft-v1.yaml")) {
            Assertions.assertThat(is).isNotNull();
            root = new Yaml().load(is);
        }

        Map<String, Object> paths = (Map<String, Object>) root.get("paths");
        Assertions.assertThat(paths).containsKey("/companies/{companyId}/vouchers/{voucherId}/reject");

        Map<String, Object> voucherById = (Map<String, Object>) paths.get("/companies/{companyId}/vouchers/{voucherId}");
        Assertions.assertThat(voucherById).containsKey("delete");

        Map<String, Object> nextNumPath = (Map<String, Object>) paths.get("/companies/{companyId}/vouchers/next-number");
        Map<String, Object> nextNumGet = (Map<String, Object>) nextNumPath.get("get");
        List<Map<String, Object>> nextNumParams = (List<Map<String, Object>>) nextNumGet.get("parameters");
        Assertions.assertThat(nextNumParams.stream().map(p -> p.get("name")))
            .contains("gstRegistrationId", "companyGstinId");

        Map<String, Object> components = (Map<String, Object>) root.get("components");
        Map<String, Object> schemas = (Map<String, Object>) components.get("schemas");
        Assertions.assertThat(schemas).containsKey("RejectVoucherRequest");
        Assertions.assertThat(schemas).containsKey("UnusedVoucherNumberDto");

        Map<String, Object> summaryProps = (Map<String, Object>)
            ((Map<String, Object>) schemas.get("VoucherSummaryDto")).get("properties");
        Assertions.assertThat(summaryProps).containsKeys(
            "createdBy",
            "createdByName",
            "approvedBy",
            "postedBy",
            "approvalPolicy",
            "rejectedBy",
            "rejectedAt",
            "rejectionReason",
            "isPostDated"
        );

        Map<String, Object> detailProps = (Map<String, Object>)
            ((Map<String, Object>) schemas.get("VoucherDetailDto")).get("properties");
        Assertions.assertThat(detailProps).containsKeys(
            "isPostDated",
            "createdByName",
            "rejectedBy",
            "rejectedAt",
            "rejectionReason"
        );

        Map<String, Object> upsertProps = (Map<String, Object>)
            ((Map<String, Object>) schemas.get("UpsertVoucherRequest")).get("properties");
        Assertions.assertThat(upsertProps).containsKeys("isPostDated", "overrideCreditLimit");

        Map<String, Object> invLineProps = (Map<String, Object>)
            ((Map<String, Object>) schemas.get("VoucherInventoryLineDto")).get("properties");
        Assertions.assertThat(invLineProps).containsKeys("accountingLedgerId", "discountAmount");

        Map<String, Object> bankProps = (Map<String, Object>)
            ((Map<String, Object>) schemas.get("BankAllocationDto")).get("properties");
        Assertions.assertThat(bankProps).containsKey("bankName");
        List<String> txnEnum = (List<String>)
            ((Map<String, Object>) bankProps.get("transactionType")).get("enum");
        Assertions.assertThat(txnEnum).contains("E_FUND_TRANSFER", "DD", "CASH", "ECS", "ATM");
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
}
