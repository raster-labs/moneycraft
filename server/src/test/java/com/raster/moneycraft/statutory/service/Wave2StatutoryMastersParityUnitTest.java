package com.raster.moneycraft.statutory.service;

import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.EditLogSnapshotService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.crypto.TinkCryptoService;
import com.raster.moneycraft.foundation.error.GlobalProblemExceptionHandler;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.CompanyGrantInfo;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.statutory.dto.StatutoryDtos;
import com.raster.moneycraft.statutory.web.GstStatutoryController;
import com.raster.moneycraft.statutory.web.TdsStatutoryController;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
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
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.ObjectMapper;

/**
 * Pure JUnit 5 unit tests covering Wave 2 Statutory master backend gaps:
 * GAP-W2-SRV-002 (Full TDS Nature of Payment CRUD, If-Match/ETag, 409 in-use, BigDecimal validation, Edit Log),
 * GAP-W2-SRV-004 (DELETE /gst/registrations/{id} with default & reference guards),
 * GAP-W2-SRV-007 (MCA Edit Log entity-type allowlist covering all 17 types including Wave 2 masters),
 * GAP-W2-SRV-008 (Official 38+ Indian GST state names, effectiveTo validation, sole-default protection),
 * plus OpenAPI moneycraft-v1.yaml syntax and contract verification.
 */
class Wave2StatutoryMastersParityUnitTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    // =========================================================================
    // GAP-W2-SRV-002: Complete TDS Nature of Payment CRUD
    // =========================================================================

    @Test
    @SuppressWarnings("unchecked")
    void tdsNatureCrudValidatesRatesEnforcesIfMatchBlocksReferencedDeleteAndRecordsEditLog() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID natureId = UUID.randomUUID();
        MoneyCraftPrincipal admin = adminPrincipal(companyId);

        AuthorityGuard authorityGuard = Mockito.mock(AuthorityGuard.class);
        RbacAuthorizationService rbacGuard = Mockito.mock(RbacAuthorizationService.class);
        CompanyMasterSequenceHelper seqHelper = Mockito.mock(CompanyMasterSequenceHelper.class);
        StatRulePackAndGstMasterService gstMasterService = Mockito.mock(StatRulePackAndGstMasterService.class);
        TinkCryptoService tinkCrypto = Mockito.mock(TinkCryptoService.class);
        EditLogSnapshotService editLog = Mockito.mock(EditLogSnapshotService.class);
        AuditChainService auditChain = Mockito.mock(AuditChainService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);

        Mockito.when(seqHelper.allocateForCreate(companyId, false))
            .thenReturn(new CompanyMasterSequenceHelper.AllocatedMasterSeq(2, "INR", "SINGLE_STEP", 80L, 80L));
        Mockito.when(seqHelper.allocateForAlterOrDelete(companyId, false))
            .thenReturn(new CompanyMasterSequenceHelper.AllocatedMasterSeq(2, "INR", "SINGLE_STEP", 80L, 81L));

        TdsAndEditLogService service = new TdsAndEditLogService(
            authorityGuard, rbacGuard, seqHelper, gstMasterService, tinkCrypto,
            editLog, auditChain, objectMapper, jdbc, noopTxManager()
        );

        // 1. Validate JSON aliases noPanRatePct & rateOtherPct and reject negative BigDecimal threshold/rate
        StatutoryDtos.UpsertTdsNatureRequest aliasReq = objectMapper.readValue(
            """
            {
              "sectionCode": "194O",
              "paymentCode": "94O",
              "name": "E-Commerce Operator Payments",
              "rateIndividualHufPct": "1.00",
              "rateOtherPct": "1.00",
              "noPanRatePct": "5.00",
              "singleBillThreshold": "0.00",
              "annualAggregateThreshold": "500000.00"
            }
            """,
            StatutoryDtos.UpsertTdsNatureRequest.class
        );
        Assertions.assertThat(aliasReq.rateOtherDeducteePct()).isEqualTo("1.00");
        Assertions.assertThat(aliasReq.noPanHigherRatePct()).isEqualTo("5.00");

        StatutoryDtos.UpsertTdsNatureRequest negNoPanReq = new StatutoryDtos.UpsertTdsNatureRequest(
            "194O", "94O", "Invalid Rate", null, "1.00", "1.00", "-5.00",
            "0.00", "500000.00", false, LocalDate.of(2025, 4, 1), true, null
        );
        Assertions.assertThatThrownBy(() -> service.createTdsNature(admin, companyId, negNoPanReq))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
            });

        StatutoryDtos.UpsertTdsNatureRequest negThresholdReq = new StatutoryDtos.UpsertTdsNatureRequest(
            "194O", "94O", "Invalid Threshold", null, "1.00", "1.00", "5.00",
            "-100.00", "500000.00", false, LocalDate.of(2025, 4, 1), true, null
        );
        Assertions.assertThatThrownBy(() -> service.createTdsNature(admin, companyId, negThresholdReq))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
            });

        // 2. Create TDS Nature succeeds and records MCA Edit Log ("TDS_NATURE", "CREATE")
        StatutoryDtos.TdsNatureDto createdDto = new StatutoryDtos.TdsNatureDto(
            natureId, "194O", "94O", "E-Commerce Operator Payments", "E-Com Sec 194O",
            "0.00", "500000.00", "1.00", "1.00", "5.00", false,
            LocalDate.of(2025, 4, 1), true, 80L, 80L, 1L
        );
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("FROM mc_tds_nature"),
            ArgumentMatchers.eq(Integer.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(0);
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_tds_nature"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(createdDto));

        StatutoryDtos.TdsNatureDto created = service.createTdsNature(admin, companyId, aliasReq);
        Assertions.assertThat(created.sectionCode()).isEqualTo("194O");
        Assertions.assertThat(created.versionNo()).isEqualTo(1L);
        Mockito.verify(editLog).recordVersion(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("TDS_NATURE"),
            ArgumentMatchers.any(UUID.class),
            ArgumentMatchers.eq(80L),
            ArgumentMatchers.eq(80L),
            ArgumentMatchers.eq(1L),
            ArgumentMatchers.eq("CREATE"),
            ArgumentMatchers.eq(admin.principalId()),
            ArgumentMatchers.eq(admin.username()),
            ArgumentMatchers.eq("194O"),
            ArgumentMatchers.eq(LocalDate.of(2025, 4, 1)),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.eq(createdDto)
        );

        // 3. Update with stale If-Match throws 412 Precondition Failed
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FOR UPDATE"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(1L));
        Assertions.assertThatThrownBy(() ->
            service.updateTdsNature(admin, companyId, natureId, "\"v99\"", aliasReq)
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.PRECONDITION_FAILED);
            });

        // 4. Delete blocked with 409 MC-TDS-NATURE-IN-USE when referenced by ledgers or deductions
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("FROM mc_ledger"),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(1L);
        Assertions.assertThatThrownBy(() -> service.deleteTdsNature(admin, companyId, natureId))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.CONFLICT);
                Assertions.assertThat(mce.code()).isEqualTo("MC-TDS-NATURE-IN-USE");
            });

        // 5. Delete succeeds when unreferenced and records MCA Edit Log ("TDS_NATURE", "DELETE")
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.anyString(),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(0L);
        service.deleteTdsNature(admin, companyId, natureId);
        Mockito.verify(editLog).recordVersion(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("TDS_NATURE"),
            ArgumentMatchers.eq(natureId),
            ArgumentMatchers.eq(80L),
            ArgumentMatchers.eq(81L),
            ArgumentMatchers.eq(2L),
            ArgumentMatchers.eq("DELETE"),
            ArgumentMatchers.eq(admin.principalId()),
            ArgumentMatchers.eq(admin.username()),
            ArgumentMatchers.eq("194O"),
            ArgumentMatchers.eq(LocalDate.of(2025, 4, 1)),
            ArgumentMatchers.eq(createdDto),
            ArgumentMatchers.any()
        );

        // 6. TdsStatutoryController MockMvc routes for POST, GET /{id}, PUT /{id}, DELETE /{id}, ?includeInactive=true
        TdsAndEditLogService mockSvc = Mockito.mock(TdsAndEditLogService.class);
        Mockito.when(rbacGuard.requireAuthenticatedPrincipal()).thenReturn(admin);
        Mockito.when(mockSvc.listTdsNatures(admin, companyId, true)).thenReturn(List.of(createdDto));
        Mockito.when(mockSvc.createTdsNature(ArgumentMatchers.eq(admin), ArgumentMatchers.eq(companyId),
            ArgumentMatchers.any())).thenReturn(createdDto);
        Mockito.when(mockSvc.getTdsNature(admin, companyId, natureId)).thenReturn(createdDto);
        StatutoryDtos.TdsNatureDto updatedDto = new StatutoryDtos.TdsNatureDto(
            natureId, "194O", "94O", "E-Commerce Updated", "Updated",
            "0.00", "500000.00", "1.00", "1.00", "5.00", false,
            LocalDate.of(2025, 4, 1), true, 80L, 81L, 2L
        );
        Mockito.when(mockSvc.updateTdsNature(ArgumentMatchers.eq(admin), ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(natureId), ArgumentMatchers.eq("\"v1\""), ArgumentMatchers.any()))
            .thenReturn(updatedDto);

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new TdsStatutoryController(mockSvc, rbacGuard))
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/companies/" + companyId + "/tds/natures")
                .param("includeInactive", "true"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$[0].sectionCode").value("194O"));
        mvc.perform(MockMvcRequestBuilders.post("/api/v1/companies/" + companyId + "/tds/natures")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"sectionCode":"194O","paymentCode":"94O","name":"E-Commerce Operator Payments"}
                    """))
            .andExpect(MockMvcResultMatchers.status().isCreated())
            .andExpect(MockMvcResultMatchers.header().string("ETag", "\"v1\""));
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/companies/" + companyId + "/tds/natures/" + natureId))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().string("ETag", "\"v1\""));
        mvc.perform(MockMvcRequestBuilders.put("/api/v1/companies/" + companyId + "/tds/natures/" + natureId)
                .header("If-Match", "\"v1\"")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"sectionCode":"194O","paymentCode":"94O","name":"E-Commerce Updated"}
                    """))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().string("ETag", "\"v2\""));
        mvc.perform(MockMvcRequestBuilders.delete("/api/v1/companies/" + companyId + "/tds/natures/" + natureId))
            .andExpect(MockMvcResultMatchers.status().isNoContent());
    }

    // =========================================================================
    // GAP-W2-SRV-004 & GAP-W2-SRV-008: Multi-GSTIN Official State Names, effectiveTo,
    // Sole-Default Protection & DELETE
    // =========================================================================

    @Test
    @SuppressWarnings("unchecked")
    void gstRegistrationResolvesOfficialStateNameValidatesEffectiveToAndProtectsSoleDefault() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID regId = UUID.randomUUID();
        MoneyCraftPrincipal admin = adminPrincipal(companyId);

        AuthorityGuard authorityGuard = Mockito.mock(AuthorityGuard.class);
        RbacAuthorizationService rbacGuard = Mockito.mock(RbacAuthorizationService.class);
        CompanyMasterSequenceHelper seqHelper = Mockito.mock(CompanyMasterSequenceHelper.class);
        EditLogSnapshotService editLog = Mockito.mock(EditLogSnapshotService.class);
        AuditChainService auditChain = Mockito.mock(AuditChainService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);

        Mockito.when(seqHelper.allocateForCreate(ArgumentMatchers.eq(companyId), ArgumentMatchers.anyBoolean()))
            .thenReturn(new CompanyMasterSequenceHelper.AllocatedMasterSeq(2, "INR", "SINGLE_STEP", 90L, 90L));
        Mockito.when(seqHelper.allocateForAlterOrDelete(ArgumentMatchers.eq(companyId), ArgumentMatchers.anyBoolean()))
            .thenReturn(new CompanyMasterSequenceHelper.AllocatedMasterSeq(2, "INR", "SINGLE_STEP", 90L, 91L));

        StatRulePackAndGstMasterService service = new StatRulePackAndGstMasterService(
            authorityGuard, rbacGuard, seqHelper, editLog, auditChain, objectMapper, jdbc, noopTxManager()
        );

        String delhiPrefix = "07AABCN1234K1Z";
        String validDelhiGstin = delhiPrefix + ExactMoneyValidator.computeGstinMod36CheckChar(delhiPrefix);

        // 1. effectiveTo earlier than effectiveFrom -> 422 MC-STAT-GST-EFFECTIVE-DATES-INVALID
        StatutoryDtos.UpsertGstRegistrationRequest badDatesReq = new StatutoryDtos.UpsertGstRegistrationRequest(
            "Delhi HQ", "07", null, "REGULAR", validDelhiGstin,
            LocalDate.of(2025, 4, 1), LocalDate.of(2025, 3, 31),
            "MONTHLY", false, null, null, true, null, null, null, null, null, null, null, true, true, null
        );
        Assertions.assertThatThrownBy(() -> service.createGstRegistration(admin, companyId, badDatesReq))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-STAT-GST-EFFECTIVE-DATES-INVALID");
            });

        // 2. Creating Delhi GSTIN with omitted stateName persists "Delhi" (never "State 07") + effectiveTo
        StatutoryDtos.GstRegistrationDto createdDelhi = new StatutoryDtos.GstRegistrationDto(
            regId, companyId, "Delhi HQ", "07", "Delhi", "REGULAR", validDelhiGstin,
            LocalDate.of(2025, 4, 1), LocalDate.of(2026, 3, 31),
            "MONTHLY", "MONTHLY", false, false, null, null, null,
            true, true, null, null, null, null, null, null, null, null, null,
            true, true, true, 90L, 90L, 1L
        );
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("FROM mc_gst_registration"),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(0L);
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_gst_registration"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenAnswer(inv -> {
            String sql = inv.getArgument(0, String.class);
            if (sql.contains("SELECT version_no")) {
                return List.of(1L);
            }
            if (sql.contains("SELECT id FROM mc_gst_registration")) {
                return List.of(regId);
            }
            return List.of(createdDelhi);
        });

        StatutoryDtos.UpsertGstRegistrationRequest validReq = new StatutoryDtos.UpsertGstRegistrationRequest(
            "Delhi HQ", "07", null, "REGULAR", validDelhiGstin,
            LocalDate.of(2025, 4, 1), LocalDate.of(2026, 3, 31),
            "MONTHLY", false, null, null, true, null, null, null, null, null, null, null, true, true, null
        );
        StatutoryDtos.GstRegistrationDto saved = service.createGstRegistration(admin, companyId, validReq);
        Assertions.assertThat(saved.stateName()).isEqualTo("Delhi");
        Assertions.assertThat(saved.effectiveTo()).isEqualTo(LocalDate.of(2026, 3, 31));
        ArgumentCaptor<Object[]> insertArgs = ArgumentCaptor.forClass(Object[].class);
        Mockito.verify(jdbc).update(ArgumentMatchers.contains("INSERT INTO mc_gst_registration"), insertArgs.capture());
        Assertions.assertThat(Arrays.asList(insertArgs.getValue())).contains("Delhi", LocalDate.of(2026, 3, 31));
        Assertions.assertThat(Arrays.asList(insertArgs.getValue())).doesNotContain("State 07", "State-07");

        // 3. Unsetting isDefault=false on sole default registration -> 409 MC-STAT-GST-REG-SOLE-DEFAULT
        AtomicInteger countCalls = new AtomicInteger();
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("id <> ? AND is_default = true AND active = true"),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.any(Object[].class)
        )).thenAnswer(inv -> {
            countCalls.incrementAndGet();
            return 0L;
        });

        StatutoryDtos.UpsertGstRegistrationRequest unsetDefaultReq = new StatutoryDtos.UpsertGstRegistrationRequest(
            "Delhi HQ", "07", "Delhi", "REGULAR", validDelhiGstin,
            LocalDate.of(2025, 4, 1), LocalDate.of(2026, 3, 31),
            "MONTHLY", false, null, null, true, null, null, null, null, null, null, null, false, true, 1L
        );
        Assertions.assertThatThrownBy(() ->
            service.updateGstRegistration(admin, companyId, regId, "\"v1\"", unsetDefaultReq)
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.CONFLICT);
                Assertions.assertThat(mce.code()).isEqualTo("MC-STAT-GST-REG-SOLE-DEFAULT");
            });
        Assertions.assertThat(countCalls.get()).isGreaterThanOrEqualTo(1);

        // 4. Delete default GST registration -> 409 MC-STAT-GST-REG-DEFAULT-PROTECTED
        Assertions.assertThatThrownBy(() -> service.deleteGstRegistration(admin, companyId, regId))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.CONFLICT);
                Assertions.assertThat(mce.code()).isEqualTo("MC-STAT-GST-REG-DEFAULT-PROTECTED");
            });

        // 5. Non-default GST registration referenced by vouchers -> 409 MC-STAT-GST-REG-IN-USE
        StatutoryDtos.GstRegistrationDto secondaryReg = new StatutoryDtos.GstRegistrationDto(
            regId, companyId, "Bengaluru Branch", "29", "Karnataka", "REGULAR", validDelhiGstin,
            LocalDate.of(2025, 4, 1), null,
            "MONTHLY", "MONTHLY", false, false, null, null, null,
            true, true, null, null, null, null, null, null, null, null, null,
            false, false, true, 91L, 91L, 1L
        );
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_gst_registration"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenAnswer(inv -> {
            String sql = inv.getArgument(0, String.class);
            if (sql.contains("SELECT version_no")) {
                return List.of(1L);
            }
            if (sql.contains("SELECT id FROM mc_gst_registration")) {
                return List.of(regId);
            }
            return List.of(secondaryReg);
        });
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.eq("SELECT COUNT(*) FROM mc_gst_registration WHERE company_id = ?"),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.eq(companyId)
        )).thenReturn(2L);
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("FROM mc_journal"),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(2L);

        Assertions.assertThatThrownBy(() -> service.deleteGstRegistration(admin, companyId, regId))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.CONFLICT);
                Assertions.assertThat(mce.code()).isEqualTo("MC-STAT-GST-REG-IN-USE");
            });

        // 6. Unreferenced non-default GST registration deletes cleanly & records MCA Edit Log DELETE
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("FROM mc_journal"),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(0L);
        service.deleteGstRegistration(admin, companyId, regId);
        Mockito.verify(editLog).recordVersion(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("GST_REGISTRATION"),
            ArgumentMatchers.eq(regId),
            ArgumentMatchers.eq(91L),
            ArgumentMatchers.eq(91L),
            ArgumentMatchers.eq(2L),
            ArgumentMatchers.eq("DELETE"),
            ArgumentMatchers.eq(admin.principalId()),
            ArgumentMatchers.eq(admin.username()),
            ArgumentMatchers.any(),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.eq(secondaryReg),
            ArgumentMatchers.any()
        );

        // 7. GstStatutoryController MockMvc routes for DELETE /gst/registrations/{id} & ?includeInactive=true
        StatRulePackAndGstMasterService mockGstSvc = Mockito.mock(StatRulePackAndGstMasterService.class);
        Mockito.when(rbacGuard.requireAuthenticatedPrincipal()).thenReturn(admin);
        Mockito.when(mockGstSvc.listGstRegistrations(admin, companyId, true)).thenReturn(List.of(createdDelhi));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new GstStatutoryController(
                mockGstSvc,
                Mockito.mock(GstAndTdsComputationService.class),
                Mockito.mock(GstReturnsAndImsService.class),
                Mockito.mock(EInvoiceAndEWayBillService.class),
                rbacGuard
            )
        )
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/companies/" + companyId + "/gst/registrations")
                .param("includeInactive", "true"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$[0].stateName").value("Delhi"))
            .andExpect(MockMvcResultMatchers.jsonPath("$[0].effectiveTo").value("2026-03-31"));
        mvc.perform(MockMvcRequestBuilders.delete("/api/v1/companies/" + companyId + "/gst/registrations/" + regId))
            .andExpect(MockMvcResultMatchers.status().isNoContent());
    }

    // =========================================================================
    // GAP-W2-SRV-007: MCA Edit Log Entity Types Allowlist
    // =========================================================================

    @Test
    @SuppressWarnings("unchecked")
    void editLogAdmitsAll17EntityTypesIncludingWave2MastersAndRejectsUnknown() {
        UUID companyId = UUID.randomUUID();
        UUID entityId = UUID.randomUUID();
        MoneyCraftPrincipal admin = adminPrincipal(companyId);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_edit_log_version"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of());

        TdsAndEditLogService service = new TdsAndEditLogService(
            Mockito.mock(AuthorityGuard.class),
            Mockito.mock(RbacAuthorizationService.class),
            Mockito.mock(CompanyMasterSequenceHelper.class),
            Mockito.mock(StatRulePackAndGstMasterService.class),
            Mockito.mock(TinkCryptoService.class),
            Mockito.mock(EditLogSnapshotService.class),
            Mockito.mock(AuditChainService.class),
            objectMapper,
            jdbc,
            noopTxManager()
        );

        for (String entityType : List.of(
            "VOUCHER", "LEDGER", "ACCOUNT_GROUP", "STOCK_ITEM", "STOCK_GROUP",
            "STOCK_CATEGORY", "GODOWN", "UOM", "VOUCHER_TYPE", "COST_CENTRE",
            "GST_REGISTRATION", "COMPANY",
            "CURRENCY", "COST_CATEGORY", "PRICE_LIST", "BOM", "TDS_NATURE"
        )) {
            Assertions.assertThat(service.listEditLogVersions(admin, companyId, entityType, entityId))
                .isEmpty();
        }

        Assertions.assertThatThrownBy(() ->
            service.listEditLogVersions(admin, companyId, "UNKNOWN_ENTITY", entityId)
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-AUDIT-ENTITY-TYPE-INVALID");
            });
    }

    // =========================================================================
    // OpenAPI Specification Synchronization & YAML Validity Check
    // =========================================================================

    @Test
    @SuppressWarnings("unchecked")
    void openApiSpecParsesCleanlyAndDeclaresAllWave2EndpointsAndSchemas() throws Exception {
        LoaderOptions options = new LoaderOptions();
        options.setCodePointLimit(5 * 1024 * 1024);
        Yaml yaml = new Yaml(options);
        Map<String, Object> spec;
        try (InputStream is = getClass().getResourceAsStream("/openapi/moneycraft-v1.yaml")) {
            Assertions.assertThat(is).isNotNull();
            spec = yaml.load(is);
        }

        Map<String, Map<String, Object>> paths = (Map<String, Map<String, Object>>) spec.get("paths");
        Assertions.assertThat(paths).containsKeys(
            "/companies/{companyId}/tds/natures",
            "/companies/{companyId}/tds/natures/{natureId}",
            "/companies/{companyId}/voucher-types/{voucherTypeId}",
            "/companies/{companyId}/voucher-types/{voucherTypeId}/number-series",
            "/companies/{companyId}/currencies/{currencyId}",
            "/companies/{companyId}/currencies/{currencyId}/rates/{rateId}",
            "/companies/{companyId}/cost-categories/{categoryId}",
            "/companies/{companyId}/price-lists/{priceListId}",
            "/companies/{companyId}/boms/{bomId}",
            "/companies/{companyId}/gst/registrations/{registrationId}"
        );

        Assertions.assertThat(paths.get("/companies/{companyId}/tds/natures")).containsKeys("get", "post");
        Assertions.assertThat(paths.get("/companies/{companyId}/tds/natures/{natureId}"))
            .containsKeys("get", "put", "delete");
        Assertions.assertThat(paths.get("/companies/{companyId}/voucher-types/{voucherTypeId}"))
            .containsKeys("get", "put", "delete");
        Assertions.assertThat(paths.get("/companies/{companyId}/voucher-types/{voucherTypeId}/number-series"))
            .containsKeys("get", "put");
        Assertions.assertThat(paths.get("/companies/{companyId}/currencies/{currencyId}"))
            .containsKeys("get", "put", "delete");
        Assertions.assertThat(paths.get("/companies/{companyId}/currencies/{currencyId}/rates/{rateId}"))
            .containsKey("delete");
        Assertions.assertThat(paths.get("/companies/{companyId}/cost-categories/{categoryId}"))
            .containsKeys("get", "put", "delete");
        Assertions.assertThat(paths.get("/companies/{companyId}/price-lists/{priceListId}"))
            .containsKeys("get", "put", "delete");
        Assertions.assertThat(paths.get("/companies/{companyId}/boms/{bomId}"))
            .containsKeys("get", "put", "delete");
        Assertions.assertThat(paths.get("/companies/{companyId}/gst/registrations/{registrationId}"))
            .containsKeys("get", "put", "delete");

        Map<String, Object> components = (Map<String, Object>) spec.get("components");
        Map<String, Map<String, Object>> schemas = (Map<String, Map<String, Object>>) components.get("schemas");
        Assertions.assertThat(schemas).containsKeys(
            "LedgerResponse", "CreateOrUpdateLedgerRequest",
            "VoucherTypeResponse", "CreateOrUpdateVoucherTypeRequest",
            "NumberSeriesResponse", "UpsertNumberSeriesRequest",
            "TdsNatureDto", "UpsertTdsNatureRequest",
            "GstRegistrationDto", "UpsertGstRegistrationRequest",
            "PriceListDto", "BomDto"
        );
        Map<String, Object> ledgerProps = (Map<String, Object>) schemas.get("LedgerResponse").get("properties");
        Assertions.assertThat(ledgerProps).containsKeys(
            "mailingName", "mailingAddress", "appropriationBasis", "roundingMethod",
            "roundingLimit", "cessRatePct", "msmeRegistrationType",
            "lowerTdsApplicable", "lowerTdsCertificateNo", "lowerTdsRatePct", "lowerTdsValidTo"
        );
        Map<String, Object> gstProps = (Map<String, Object>) schemas.get("GstRegistrationDto").get("properties");
        Assertions.assertThat(gstProps).containsKey("effectiveTo");
    }

    // =========================================================================
    // Test Fixture Helpers
    // =========================================================================

    private static MoneyCraftPrincipal adminPrincipal(UUID companyId) {
        return new MoneyCraftPrincipal(
            UUID.randomUUID(),
            "PERSON",
            "admin1",
            "Admin User",
            List.of(),
            List.of(new CompanyGrantInfo(
                UUID.randomUUID(), companyId, CompanyRole.COMPANY_ADMIN,
                List.of(), List.of(), null, false, "EXPLICIT", null
            )),
            false,
            null,
            List.of(),
            List.of()
        );
    }

    private static PlatformTransactionManager noopTxManager() {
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
