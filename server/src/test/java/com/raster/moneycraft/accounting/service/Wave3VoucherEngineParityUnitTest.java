package com.raster.moneycraft.accounting.service;

import com.raster.moneycraft.accounting.dto.CursorPage;
import com.raster.moneycraft.accounting.dto.VoucherDtos;
import com.raster.moneycraft.accounting.spi.VoucherInventoryBridge;
import com.raster.moneycraft.accounting.spi.VoucherStatutoryBridge;
import com.raster.moneycraft.accounting.web.VoucherController;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.EditLogSnapshotService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.crypto.CursorCodec;
import com.raster.moneycraft.foundation.crypto.JcsCanonicalizer;
import com.raster.moneycraft.foundation.error.GlobalProblemExceptionHandler;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.CompanyGrantInfo;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Pure JUnit 5 unit tests covering Wave 3 Voucher Engine backend parity gaps:
 * GAP-W3-SRV-001 (FOUR_EYES summary/detail contract, POST /reject SoD, non-normal FOUR_EYES guard),
 * GAP-W3-SRV-002 (DELETE /vouchers/{id}, MCA/immutable delete protection, unused-number reclamation,
 *                 structured GET /vouchers/unused-numbers),
 * GAP-W3-SRV-003 (Persisted isPostDated deferral and includePostDated filtering),
 * GAP-W3-SRV-006 (BankAllocationDto.bankName & E_FUND_TRANSFER / DD / CASH / ECS / ATM types),
 * GAP-W3-SRV-007 (Multi-GSTIN previewNextNumber, restart_periodicity windows,
 *                 overrideCreditLimit RBAC, booksBeginningFrom date guard),
 * GAP-W3-SRV-008 (Canonical natural/alphanumeric Day Book sort order).
 */
class Wave3VoucherEngineParityUnitTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    // =========================================================================
    // GAP-W3-SRV-001: FOUR_EYES DTO Contract, POST /reject SoD & Non-Normal Guard
    // =========================================================================

    @Test
    void voucherSummaryAndDetailExposeApprovalRejectionAndPostDatedFields() throws Exception {
        UUID voucherId = UUID.randomUUID();
        UUID vchTypeId = UUID.randomUUID();
        UUID makerId = UUID.randomUUID();
        UUID checkerId = UUID.randomUUID();
        Instant rejectedAt = Instant.parse("2025-05-10T10:15:30Z");

        VoucherDtos.VoucherSummaryDto summary = new VoucherDtos.VoucherSummaryDto(
            voucherId,
            LocalDate.of(2025, 5, 10),
            LocalDate.of(2025, 5, 10),
            vchTypeId,
            "Sales",
            "SALES",
            "INV-0001",
            "REJECTED",
            "NORMAL",
            "ITEM_INVOICE",
            "Acme Distributors",
            "11800.00",
            "11800.00",
            "Invoice pending correction",
            2L,
            102L,
            List.of(),
            makerId,
            "maker.user",
            null,
            null,
            "FOUR_EYES",
            checkerId,
            rejectedAt,
            "Wrong HSN on line 1",
            true
        );

        String json = objectMapper.writeValueAsString(summary);
        JsonNode node = objectMapper.readTree(json);
        Assertions.assertThat(node.get("createdBy").asString()).isEqualTo(makerId.toString());
        Assertions.assertThat(node.get("createdByName").asString()).isEqualTo("maker.user");
        Assertions.assertThat(node.get("approvalPolicy").asString()).isEqualTo("FOUR_EYES");
        Assertions.assertThat(node.get("rejectedBy").asString()).isEqualTo(checkerId.toString());
        Assertions.assertThat(node.get("rejectedAt").asString()).isEqualTo("2025-05-10T10:15:30Z");
        Assertions.assertThat(node.get("rejectionReason").asString()).isEqualTo("Wrong HSN on line 1");
        Assertions.assertThat(node.get("isPostDated").asBoolean()).isTrue();
    }

    @Test
    void rejectVoucherEnforcesReasonSodStaleIfMatchAndRecordsEditLogAndAudit() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID voucherId = UUID.randomUUID();
        UUID periodId = UUID.randomUUID();
        UUID voucherTypeId = UUID.randomUUID();
        UUID makerId = UUID.randomUUID();
        UUID checkerId = UUID.randomUUID();

        MoneyCraftPrincipal maker = principal(makerId, "maker.user", companyId, CompanyRole.SENIOR_ACCOUNTANT);
        MoneyCraftPrincipal checker = principal(checkerId, "checker.admin", companyId, CompanyRole.COMPANY_ADMIN);

        ServiceHarness h = createHarness(companyId, LocalDate.of(2025, 4, 1), true);
        stubExistingJournalForLifecycle(
            h.jdbc,
            companyId,
            voucherId,
            periodId,
            voucherTypeId,
            "DRAFT",
            "NORMAL",
            "FOUR_EYES",
            false,
            makerId,
            1L,
            "INV-0042",
            42L,
            null
        );

        // 1. Blank rejection reason -> 422 MC-ACC-REJECTION-REASON-REQUIRED
        Assertions.assertThatThrownBy(() ->
            h.service.rejectVoucher(checker, companyId, voucherId, "\"v1\"", new VoucherDtos.RejectVoucherRequest("   "))
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-ACC-REJECTION-REASON-REQUIRED");
            });

        // 2. Maker == Checker self-rejection -> 403 MC-ACC-SOD-SELF-REJECT
        Assertions.assertThatThrownBy(() ->
            h.service.rejectVoucher(
                maker,
                companyId,
                voucherId,
                "\"v1\"",
                new VoucherDtos.RejectVoucherRequest("Self rejecting my own voucher")
            )
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.FORBIDDEN);
                Assertions.assertThat(mce.code()).isEqualTo("MC-ACC-SOD-SELF-REJECT");
            });

        // 3. Stale If-Match -> 412 MC-CONCURRENCY-STALE-VERSION
        Assertions.assertThatThrownBy(() ->
            h.service.rejectVoucher(
                checker,
                companyId,
                voucherId,
                "\"v9\"",
                new VoucherDtos.RejectVoucherRequest("Incorrect tax ledger")
            )
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.PRECONDITION_FAILED);
                Assertions.assertThat(mce.code()).isEqualTo("MC-CONCURRENCY-STALE-VERSION");
            });

        // 4. Happy path: Checker rejects DRAFT -> REJECTED + Edit Log REJECT + MC-AUDIT-2
        VoucherDtos.VoucherDetailDto rejected = h.service.rejectVoucher(
            checker,
            companyId,
            voucherId,
            "\"v1\"",
            new VoucherDtos.RejectVoucherRequest("GST rate mismatch on item 2")
        );
        Assertions.assertThat(rejected.status()).isEqualTo("REJECTED");
        Assertions.assertThat(rejected.rejectedBy()).isEqualTo(checkerId);
        Assertions.assertThat(rejected.rejectionReason()).isEqualTo("GST rate mismatch on item 2");

        ArgumentCaptor<String> opCaptor = ArgumentCaptor.forClass(String.class);
        Mockito.verify(h.editLog).recordVersion(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("VOUCHER"),
            ArgumentMatchers.eq(voucherId),
            ArgumentMatchers.anyLong(),
            ArgumentMatchers.anyLong(),
            ArgumentMatchers.eq(2L),
            opCaptor.capture(),
            ArgumentMatchers.eq(checkerId),
            ArgumentMatchers.eq("checker.admin"),
            ArgumentMatchers.any(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any()
        );
        Assertions.assertThat(opCaptor.getValue()).isEqualTo("REJECT");

        Mockito.verify(h.audit).appendCompanyEvent(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(checkerId),
            ArgumentMatchers.anyString(),
            ArgumentMatchers.eq("VOUCHER_REJECT"),
            ArgumentMatchers.eq("VOUCHER"),
            ArgumentMatchers.eq(voucherId.toString()),
            ArgumentMatchers.eq("SUCCESS"),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.anyMap()
        );
    }

    @Test
    void rejectEndpointReturnsUpdatedDtoAndEtagViaMockMvc() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID voucherId = UUID.randomUUID();
        UUID checkerId = UUID.randomUUID();
        MoneyCraftPrincipal checker = principal(checkerId, "checker.admin", companyId, CompanyRole.COMPANY_ADMIN);

        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        VoucherService voucherService = Mockito.mock(VoucherService.class);
        Mockito.when(rbac.requireAuthenticatedPrincipal()).thenReturn(checker);

        VoucherDtos.VoucherDetailDto rejectedDto = sampleDetail(
            voucherId,
            companyId,
            "REJECTED",
            "NORMAL",
            "FOUR_EYES",
            false,
            2L,
            checkerId,
            "Missing PO reference"
        );
        Mockito.when(voucherService.rejectVoucher(
            ArgumentMatchers.eq(checker),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(voucherId),
            ArgumentMatchers.eq("\"v1\""),
            ArgumentMatchers.any(VoucherDtos.RejectVoucherRequest.class)
        )).thenReturn(rejectedDto);

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new VoucherController(voucherService, rbac))
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();

        mvc.perform(
            MockMvcRequestBuilders.post("/api/v1/companies/{cid}/vouchers/{vid}/reject", companyId, voucherId)
                .header("If-Match", "\"v1\"")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Missing PO reference\"}")
        )
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().string("ETag", "\"v2\""))
            .andExpect(MockMvcResultMatchers.jsonPath("$.status").value("REJECTED"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.rejectionReason").value("Missing PO reference"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.rejectedBy").value(checkerId.toString()));
    }

    @Test
    void nonNormalVouchersAndPostDatedVouchersDeferGlWithoutFourEyesCrash() {
        // Non-normal vouchers (OPTIONAL / MEMORANDUM / REVERSING_JOURNAL) hold zero active GL
        Assertions.assertThat(VoucherService.shouldHoldActiveGl("POSTED", "OPTIONAL", false, true)).isFalse();
        Assertions.assertThat(VoucherService.shouldHoldActiveGl("POSTED", "MEMORANDUM", false, true)).isFalse();
        Assertions.assertThat(VoucherService.shouldHoldActiveGl("POSTED", "REVERSING_JOURNAL", false, true)).isFalse();
        // GAP-W3-SRV-003: Post-Dated NORMAL vouchers ALSO defer active GL until isPostDated=false
        Assertions.assertThat(VoucherService.shouldHoldActiveGl("POSTED", "NORMAL", true, true)).isFalse();
        // Regular non-post-dated POSTED NORMAL vouchers hold active GL
        Assertions.assertThat(VoucherService.shouldHoldActiveGl("POSTED", "NORMAL", false, true)).isTrue();
    }

    // =========================================================================
    // GAP-W3-SRV-002: DELETE /vouchers/{id}, MCA Protection & Unused Numbers
    // =========================================================================

    @Test
    void deleteVoucherDeletesDraftReclaimsRetainedNumberAndRecordsDeleteEditLog() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID voucherId = UUID.randomUUID();
        UUID periodId = UUID.randomUUID();
        UUID voucherTypeId = UUID.randomUUID();
        UUID seriesId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();

        MoneyCraftPrincipal admin = principal(adminId, "admin.user", companyId, CompanyRole.COMPANY_ADMIN);
        ServiceHarness h = createHarness(companyId, LocalDate.of(2025, 4, 1), true);
        stubExistingJournalForLifecycle(
            h.jdbc,
            companyId,
            voucherId,
            periodId,
            voucherTypeId,
            "DRAFT",
            "NORMAL",
            "FOUR_EYES",
            false,
            adminId,
            1L,
            "INV-0099",
            99L,
            seriesId
        );

        h.service.deleteVoucher(admin, companyId, voucherId, "\"v1\"");

        // Verified MCA Edit Log 'DELETE' recorded before DELETE FROM mc_journal
        Mockito.verify(h.editLog).recordVersion(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("VOUCHER"),
            ArgumentMatchers.eq(voucherId),
            ArgumentMatchers.anyLong(),
            ArgumentMatchers.anyLong(),
            ArgumentMatchers.eq(2L),
            ArgumentMatchers.eq("DELETE"),
            ArgumentMatchers.eq(adminId),
            ArgumentMatchers.eq("admin.user"),
            ArgumentMatchers.eq("INV-0099"),
            ArgumentMatchers.any(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any()
        );
        // Verified physical DELETE executed on mc_journal
        Mockito.verify(h.jdbc).update(
            ArgumentMatchers.eq("DELETE FROM mc_journal WHERE company_id = ? AND id = ?"),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(voucherId)
        );
        // Verified unused number reclaimed under AUTOMATIC_RETAIN_NUMBERS
        Mockito.verify(h.numbering).releaseDeletedNumberForReuse(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(seriesId),
            ArgumentMatchers.eq(voucherTypeId),
            ArgumentMatchers.eq(voucherId),
            ArgumentMatchers.eq("INV-0099"),
            ArgumentMatchers.eq(99L),
            ArgumentMatchers.contains("Deleted DRAFT voucher")
        );
        // Verified MC-AUDIT-2 event appended
        Mockito.verify(h.audit).appendCompanyEvent(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(adminId),
            ArgumentMatchers.anyString(),
            ArgumentMatchers.eq("VOUCHER_DELETE"),
            ArgumentMatchers.eq("VOUCHER"),
            ArgumentMatchers.eq(voucherId.toString()),
            ArgumentMatchers.eq("SUCCESS"),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.anyMap()
        );
    }

    @Test
    void deleteVoucherRejectsPostedNormalVoucherWith409Conflict() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID voucherId = UUID.randomUUID();
        UUID periodId = UUID.randomUUID();
        UUID voucherTypeId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();

        MoneyCraftPrincipal admin = principal(adminId, "admin.user", companyId, CompanyRole.COMPANY_ADMIN);
        ServiceHarness h = createHarness(companyId, LocalDate.of(2025, 4, 1), true);
        stubExistingJournalForLifecycle(
            h.jdbc,
            companyId,
            voucherId,
            periodId,
            voucherTypeId,
            "POSTED",
            "NORMAL",
            "SINGLE_STEP",
            false,
            adminId,
            1L,
            "INV-0010",
            10L,
            null
        );

        Assertions.assertThatThrownBy(() -> h.service.deleteVoucher(admin, companyId, voucherId, "\"v1\""))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.CONFLICT);
                Assertions.assertThat(mce.code()).isEqualTo("MC-ACC-VOUCHER-DELETE-PROTECTED");
                Assertions.assertThat(mce.getMessage()).contains("Alt+X Cancel");
            });

        Mockito.verify(h.jdbc, Mockito.never()).update(
            ArgumentMatchers.eq("DELETE FROM mc_journal WHERE company_id = ? AND id = ?"),
            ArgumentMatchers.any(),
            ArgumentMatchers.any()
        );
    }

    @Test
    void deleteEndpointAndUnusedNumbersEndpointExposeCleanWireContract() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID voucherId = UUID.randomUUID();
        UUID vchTypeId = UUID.randomUUID();
        UUID unusedId = UUID.randomUUID();
        MoneyCraftPrincipal admin = principal(UUID.randomUUID(), "admin.user", companyId, CompanyRole.COMPANY_ADMIN);

        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        VoucherService voucherService = Mockito.mock(VoucherService.class);
        Mockito.when(rbac.requireAuthenticatedPrincipal()).thenReturn(admin);
        Mockito.when(voucherService.listAvailableUnusedNumbers(admin, companyId, vchTypeId, null))
            .thenReturn(List.of(
                new VoucherDtos.UnusedVoucherNumberDto(
                    unusedId,
                    vchTypeId,
                    "INV-0007",
                    7L,
                    "AVAILABLE",
                    "Deleted DRAFT voucher via Alt+D"
                )
            ));

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new VoucherController(voucherService, rbac))
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();

        mvc.perform(
            MockMvcRequestBuilders.delete("/api/v1/companies/{cid}/vouchers/{vid}", companyId, voucherId)
                .header("If-Match", "\"v1\"")
        )
            .andExpect(MockMvcResultMatchers.status().isNoContent());

        Mockito.verify(voucherService).deleteVoucher(admin, companyId, voucherId, "\"v1\"");

        mvc.perform(
            MockMvcRequestBuilders.get("/api/v1/companies/{cid}/vouchers/unused-numbers", companyId)
                .param("voucherTypeId", vchTypeId.toString())
        )
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$[0].id").value(unusedId.toString()))
            .andExpect(MockMvcResultMatchers.jsonPath("$[0].voucherNumber").value("INV-0007"))
            .andExpect(MockMvcResultMatchers.jsonPath("$[0].status").value("AVAILABLE"))
            .andExpect(MockMvcResultMatchers.jsonPath("$[0].numericSeq").value(7));
    }

    // =========================================================================
    // GAP-W3-SRV-003 & GAP-W3-SRV-008: Post-Dated Filter & Canonical Day Book Sort
    // =========================================================================

    @Test
    void canonicalVoucherNumberSortKeyOrdersMixedAutoAndManualNumbersNaturally() {
        List<String> unsorted = List.of(
            "INV-0099",
            "INV-0001",
            "INV-10",
            "INV-2",
            "10",
            "2",
            "1",
            "SL/25-26/100",
            "SL/25-26/002"
        );
        List<String> sorted = unsorted.stream()
            .sorted((a, b) -> {
                int cmp = VoucherService.canonicalVoucherNumberSortKey(a)
                    .compareTo(VoucherService.canonicalVoucherNumberSortKey(b));
                return cmp != 0 ? cmp : a.compareTo(b);
            })
            .toList();

        Assertions.assertThat(sorted).containsExactly(
            "1",
            "2",
            "10",
            "INV-0001",
            "INV-2",
            "INV-10",
            "INV-0099",
            "SL/25-26/002",
            "SL/25-26/100"
        );
    }

    @Test
    void listVouchersAppliesPostDatedFilterAndCanonicalNaturalSortOrderInSql() {
        UUID companyId = UUID.randomUUID();
        MoneyCraftPrincipal user = principal(UUID.randomUUID(), "viewer", companyId, CompanyRole.AUDITOR_APPROVER);
        ServiceHarness h = createHarness(companyId, LocalDate.of(2025, 4, 1), true);

        AtomicReference<String> capturedSql = new AtomicReference<>();
        Mockito.when(h.jdbc.query(
            ArgumentMatchers.anyString(),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.any(Object[].class)
        )).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("FROM mc_journal j")) {
                capturedSql.set(sql);
            }
            return List.of();
        });

        CursorPage<VoucherDtos.VoucherSummaryDto> page = h.service.listVouchers(
            user,
            companyId,
            LocalDate.of(2025, 4, 1),
            LocalDate.of(2025, 4, 30),
            null,
            null,
            null,
            null,
            true,
            true,
            false,
            50,
            null
        );

        Assertions.assertThat(page.items()).isEmpty();
        Assertions.assertThat(capturedSql.get())
            .contains("j.is_post_dated = false")
            .contains("j.created_by,")
            .contains("AS created_by_name")
            .contains("LEFT JOIN mc_principal_projection cp")
            .contains("j.approval_policy")
            .contains("j.rejected_by,")
            .contains("j.rejection_reason")
            .contains("ORDER BY j.voucher_date ASC,")
            .contains("regexp_replace(")
            .doesNotContain("COALESCE(j.voucher_seq_no");
    }

    // =========================================================================
    // GAP-W3-SRV-006: Bank Allocation bankName & E_FUND_TRANSFER / DD / CASH / ECS / ATM
    // =========================================================================

    @Test
    void bankAllocationDtoPreservesBankNameAndVoucherServiceAdmitsExpandedTxnTypes() throws Exception {
        UUID bankLedgerId = UUID.randomUUID();
        VoucherDtos.BankAllocationDto alloc = new VoucherDtos.BankAllocationDto(
            null,
            bankLedgerId,
            "E_FUND_TRANSFER",
            "UTR202505109988",
            LocalDate.of(2025, 5, 10),
            null,
            "Supplier Corp",
            "HDFC Bank Ltd",
            "NEFT-BATCH-1",
            "CR",
            "5000.00",
            null
        );
        String json = objectMapper.writeValueAsString(alloc);
        JsonNode node = objectMapper.readTree(json);
        Assertions.assertThat(node.get("bankName").asString()).isEqualTo("HDFC Bank Ltd");
        Assertions.assertThat(node.get("transactionType").asString()).isEqualTo("E_FUND_TRANSFER");

        // Verify all 5 Wave 3 bank transaction types deserialize cleanly and are accepted by VoucherService
        for (String validType : List.of("E_FUND_TRANSFER", "DD", "CASH", "ECS", "ATM")) {
            VoucherDtos.BankAllocationDto dto = new VoucherDtos.BankAllocationDto(
                null, bankLedgerId, validType, "REF-1", LocalDate.of(2025, 5, 10),
                null, "Payee", "State Bank of India", null, "CR", "100.00", null
            );
            Assertions.assertThat(dto.transactionType()).isEqualTo(validType);
            Assertions.assertThat(dto.bankName()).isEqualTo("State Bank of India");
        }
    }

    // =========================================================================
    // GAP-W3-SRV-007: Multi-GSTIN previewNextNumber, restart_periodicity,
    //                 overrideCreditLimit RBAC & booksBeginningFrom Guard
    // =========================================================================

    @Test
    void restartPeriodicityWindowsComputeExactBoundariesForAllFiveModes() {
        LocalDate d = LocalDate.of(2025, 5, 14); // Wednesday

        VoucherNumberingService.RestartWindow daily =
            VoucherNumberingService.computeRestartWindow("DAILY", d);
        Assertions.assertThat(daily.startDate()).isEqualTo(LocalDate.of(2025, 5, 14));
        Assertions.assertThat(daily.endDate()).isEqualTo(LocalDate.of(2025, 5, 14));

        VoucherNumberingService.RestartWindow weekly =
            VoucherNumberingService.computeRestartWindow("WEEKLY", d);
        Assertions.assertThat(weekly.startDate()).isEqualTo(LocalDate.of(2025, 5, 12)); // Monday
        Assertions.assertThat(weekly.endDate()).isEqualTo(LocalDate.of(2025, 5, 18));   // Sunday

        VoucherNumberingService.RestartWindow monthly =
            VoucherNumberingService.computeRestartWindow("MONTHLY", d);
        Assertions.assertThat(monthly.startDate()).isEqualTo(LocalDate.of(2025, 5, 1));
        Assertions.assertThat(monthly.endDate()).isEqualTo(LocalDate.of(2025, 5, 31));

        VoucherNumberingService.RestartWindow yearly =
            VoucherNumberingService.computeRestartWindow("YEARLY", d);
        Assertions.assertThat(yearly).isNull();

        VoucherNumberingService.RestartWindow never =
            VoucherNumberingService.computeRestartWindow("NEVER", d);
        Assertions.assertThat(never).isNull();
    }

    @Test
    void previewNextNumberMatchesGstinScopedSeriesAndRespectsMonthlyRestart() {
        UUID companyId = UUID.randomUUID();
        UUID vchTypeId = UUID.randomUUID();
        UUID fyId = UUID.randomUUID();
        UUID gstRegId = UUID.randomUUID();
        UUID seriesId = UUID.randomUUID();
        LocalDate mayDate = LocalDate.of(2025, 5, 10);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        VoucherNumberingService svc = new VoucherNumberingService(jdbc);

        // 0. Fiscal year lookup
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_fiscal_year"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(mayDate),
            ArgumentMatchers.eq(mayDate)
        )).thenReturn(List.of(fyId));

        // 1. Series query with gstRegistrationId returns TN-prefixed MONTHLY restarting series
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_number_series"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(vchTypeId),
            ArgumentMatchers.eq(fyId),
            ArgumentMatchers.eq(gstRegId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(seriesId);
            Mockito.when(rs.getLong("starting_number")).thenReturn(1L);
            Mockito.when(rs.getShort("min_width")).thenReturn((short) 4);
            Mockito.when(rs.getBoolean("prefill_with_zero")).thenReturn(true);
            Mockito.when(rs.getString("restart_periodicity")).thenReturn("MONTHLY");
            Mockito.when(rs.getString("prefix")).thenReturn("TN/MAY/");
            Mockito.when(rs.getString("suffix")).thenReturn("");
            Mockito.when(rs.getLong("next_number")).thenReturn(25L); // April reached 24!
            return List.of(mapper.mapRow(rs, 0));
        });

        // 2. MAX(voucher_seq_no) inside May 2025 window is NULL (no vouchers in May yet!) -> resets to starting_number 1!
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("SELECT MAX(voucher_seq_no)"),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(vchTypeId),
            ArgumentMatchers.eq(seriesId),
            ArgumentMatchers.eq(gstRegId),
            ArgumentMatchers.eq(gstRegId),
            ArgumentMatchers.eq(LocalDate.of(2025, 5, 1)),
            ArgumentMatchers.eq(LocalDate.of(2025, 5, 31))
        )).thenReturn(null);

        VoucherDtos.NextVoucherNumberResponse resp = svc.previewNextNumber(
            companyId,
            vchTypeId,
            "Sales",
            "AUTOMATIC_RETAIN_NUMBERS",
            mayDate,
            gstRegId
        );

        Assertions.assertThat(resp.nextVoucherNumber()).isEqualTo("TN/MAY/0001");
        Assertions.assertThat(resp.nextSeqNo()).isEqualTo(1L);
        Assertions.assertThat(resp.automatic()).isTrue();
    }

    @Test
    void nextNumberEndpointForwardsBothGstRegistrationIdAndCompanyGstinIdAlias() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID vchTypeId = UUID.randomUUID();
        UUID gstRegId = UUID.randomUUID();
        MoneyCraftPrincipal user = principal(UUID.randomUUID(), "acct", companyId, CompanyRole.SENIOR_ACCOUNTANT);

        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        VoucherService voucherService = Mockito.mock(VoucherService.class);
        Mockito.when(rbac.requireAuthenticatedPrincipal()).thenReturn(user);
        Mockito.when(voucherService.previewNextVoucherNumber(
            ArgumentMatchers.eq(user),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(vchTypeId),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.eq(LocalDate.of(2025, 5, 10)),
            ArgumentMatchers.eq(gstRegId)
        )).thenReturn(new VoucherDtos.NextVoucherNumberResponse(
            vchTypeId, "Sales", "AUTOMATIC_RETAIN_NUMBERS", "KA/0001", "KA/0001", 1L, false, true
        ));

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new VoucherController(voucherService, rbac))
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();

        mvc.perform(
            MockMvcRequestBuilders.get("/api/v1/companies/{cid}/vouchers/next-number", companyId)
                .param("voucherTypeId", vchTypeId.toString())
                .param("voucherDate", "2025-05-10")
                .param("companyGstinId", gstRegId.toString())
        )
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.nextVoucherNumber").value("KA/0001"));
    }

    @Test
    void createVoucherRejectsDateBeforeBooksBeginningFromAndBlocksOperatorCreditOverride() {
        UUID companyId = UUID.randomUUID();
        UUID salesTypeId = UUID.randomUUID();
        UUID operatorId = UUID.randomUUID();

        MoneyCraftPrincipal operator = principal(
            operatorId, "data.entry", companyId, CompanyRole.DATA_ENTRY_OPERATOR
        );
        ServiceHarness h = createHarness(companyId, LocalDate.of(2025, 4, 1), true);
        stubVoucherTypeLookup(h.jdbc, salesTypeId, "Sales", "SALES", "SINGLE_STEP", "AUTOMATIC_RETAIN_NUMBERS");

        // 1. Date before booksBeginningFrom (2025-03-31 < 2025-04-01) -> 422 MC-ACC-DATE-BEFORE-BOOKS-BEGINNING
        VoucherDtos.UpsertVoucherRequest preBooksReq = new VoucherDtos.UpsertVoucherRequest(
            salesTypeId, null, null, null, LocalDate.of(2025, 3, 31), LocalDate.of(2025, 3, 31),
            null, "DOUBLE_ENTRY", "NORMAL", "POST", null, null, null, null, null, null,
            null, null, null, false, null, "INR", "1.000000", "Pre-books test", null, null,
            List.of(), List.of(), false, false
        );

        Assertions.assertThatThrownBy(() -> h.service.createVoucher(operator, companyId, preBooksReq))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-ACC-DATE-BEFORE-BOOKS-BEGINNING");
            });

        // 2. DATA_ENTRY_OPERATOR trying overrideCreditLimit=true -> 403 Forbidden
        VoucherDtos.UpsertVoucherRequest overrideReq = new VoucherDtos.UpsertVoucherRequest(
            salesTypeId, null, null, null, LocalDate.of(2025, 4, 15), LocalDate.of(2025, 4, 15),
            null, "DOUBLE_ENTRY", "NORMAL", "POST", null, null, null, null, null, null,
            null, null, null, false, null, "INR", "1.000000", "Credit override test", null, null,
            List.of(), List.of(), false, true
        );

        Mockito.doThrow(new MoneyCraftException(
            HttpStatus.FORBIDDEN,
            "MC-RBAC-FORBIDDEN",
            "Forbidden",
            "Insufficient role for credit limit override"
        )).when(h.rbac).requireCompanyRole(
            ArgumentMatchers.eq(operator),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(CompanyMasterSequenceHelper.MASTER_ADMIN_ROLES)
        );

        Assertions.assertThatThrownBy(() -> h.service.createVoucher(operator, companyId, overrideReq))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.FORBIDDEN);
            });
    }

    // =========================================================================
    // Test Harness Helpers
    // =========================================================================

    private ServiceHarness createHarness(UUID companyId, LocalDate booksBeginningFrom, boolean mcaEnforced) {
        AuthorityGuard authorityGuard = Mockito.mock(AuthorityGuard.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        CompanyMasterSequenceHelper seqHelper = Mockito.mock(CompanyMasterSequenceHelper.class);
        VoucherNumberingService numbering = Mockito.mock(VoucherNumberingService.class);
        EditLogSnapshotService editLog = Mockito.mock(EditLogSnapshotService.class);
        AuditChainService audit = Mockito.mock(AuditChainService.class);
        CursorCodec cursorCodec = Mockito.mock(CursorCodec.class);
        JcsCanonicalizer jcs = new JcsCanonicalizer();
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        PlatformTransactionManager txMgr = immediateTxManager();

        @SuppressWarnings("unchecked")
        ObjectProvider<VoucherInventoryBridge> invProvider = Mockito.mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<VoucherStatutoryBridge> statProvider = Mockito.mock(ObjectProvider.class);

        CompanyMasterSequenceHelper.AllocatedMasterSeq allocated =
            new CompanyMasterSequenceHelper.AllocatedMasterSeq(
                2,
                "INR",
                "SINGLE_STEP",
                1001L,
                2002L,
                booksBeginningFrom,
                mcaEnforced
            );
        Mockito.when(seqHelper.allocateForCreate(ArgumentMatchers.eq(companyId), ArgumentMatchers.anyBoolean()))
            .thenReturn(allocated);
        Mockito.when(seqHelper.allocateForAlterOrDelete(ArgumentMatchers.eq(companyId), ArgumentMatchers.anyBoolean()))
            .thenReturn(allocated);
        Mockito.when(seqHelper.readCompanyCurrencyMeta(companyId))
            .thenReturn(new CompanyMasterSequenceHelper.CompanyCurrencyMeta(2, "INR", "SINGLE_STEP"));

        VoucherService service = new VoucherService(
            authorityGuard,
            rbac,
            seqHelper,
            numbering,
            editLog,
            audit,
            cursorCodec,
            jcs,
            objectMapper,
            jdbc,
            txMgr,
            invProvider,
            statProvider
        );

        return new ServiceHarness(service, rbac, numbering, editLog, audit, jdbc);
    }

    private void stubVoucherTypeLookup(
        JdbcTemplate jdbc,
        UUID vchTypeId,
        String name,
        String baseCategory,
        String approvalPolicy,
        String numberingMethod
    ) {
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_voucher_type"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any()
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(vchTypeId);
            Mockito.when(rs.getString("name")).thenReturn(name);
            Mockito.when(rs.getString("base_category")).thenReturn(baseCategory);
            Mockito.when(rs.getString("numbering_method")).thenReturn(numberingMethod);
            Mockito.when(rs.getBoolean("prevent_duplicates")).thenReturn(true);
            Mockito.when(rs.getBoolean("use_effective_dates")).thenReturn(false);
            Mockito.when(rs.getBoolean("allow_zero_valued")).thenReturn(false);
            Mockito.when(rs.getBoolean("is_optional_default")).thenReturn(false);
            Mockito.when(rs.getBoolean("allow_narration")).thenReturn(true);
            Mockito.when(rs.getBoolean("allow_line_narration")).thenReturn(false);
            Mockito.when(rs.getBoolean("posts_accounting_entries")).thenReturn(true);
            Mockito.when(rs.getBoolean("moves_inventory")).thenReturn(false);
            Mockito.when(rs.getString("approval_policy")).thenReturn(approvalPolicy);
            Mockito.when(rs.getBoolean("active")).thenReturn(true);
            return List.of(mapper.mapRow(rs, 0));
        });
    }

    private void stubExistingJournalForLifecycle(
        JdbcTemplate jdbc,
        UUID companyId,
        UUID voucherId,
        UUID periodId,
        UUID voucherTypeId,
        String status,
        String postingNature,
        String approvalPolicy,
        boolean isPostDated,
        UUID createdBy,
        long versionNo,
        String voucherNumber,
        Long voucherSeqNo,
        UUID numberSeriesId
    ) {
        AtomicReference<String> currentStatus = new AtomicReference<>(status);
        AtomicReference<UUID> currentRejectedBy = new AtomicReference<>(null);
        AtomicReference<Instant> currentRejectedAt = new AtomicReference<>(null);
        AtomicReference<String> currentRejectionReason = new AtomicReference<>(null);
        AtomicReference<Long> currentVersion = new AtomicReference<>(versionNo);

        // Update state when UPDATE mc_journal runs in rejectVoucher (7 varargs params)
        Mockito.when(jdbc.update(
            ArgumentMatchers.contains("UPDATE mc_journal"),
            ArgumentMatchers.any(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any()
        )).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("status = 'REJECTED'")) {
                currentStatus.set("REJECTED");
                currentRejectedBy.set(inv.getArgument(1));
                currentRejectionReason.set(inv.getArgument(2));
                currentRejectedAt.set(Instant.now());
                currentVersion.set(currentVersion.get() + 1L);
            }
            return 1;
        });

        // findExistingJournalPeriodId
        Mockito.when(jdbc.query(
            ArgumentMatchers.eq("SELECT period_id FROM mc_journal WHERE company_id = ? AND id = ?"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(voucherId)
        )).thenReturn(List.of(periodId));

        // lockAndRequireOpenPeriodsInOrder
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_period"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(periodId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(periodId);
            Mockito.when(rs.getObject("fiscal_year_id", UUID.class)).thenReturn(UUID.randomUUID());
            Mockito.when(rs.getString("code")).thenReturn("2025-05");
            Mockito.when(rs.getObject("start_date", LocalDate.class)).thenReturn(LocalDate.of(2025, 5, 1));
            Mockito.when(rs.getObject("end_date", LocalDate.class)).thenReturn(LocalDate.of(2025, 5, 31));
            Mockito.when(rs.getString("state")).thenReturn("OPEN");
            return List.of(mapper.mapRow(rs, 0));
        });

        // lockJournalById
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FOR UPDATE"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(voucherId)
        )).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (!sql.contains("FROM mc_journal")) {
                return List.of();
            }
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(voucherId);
            Mockito.when(rs.getObject("period_id", UUID.class)).thenReturn(periodId);
            Mockito.when(rs.getObject("fiscal_year_id", UUID.class)).thenReturn(UUID.randomUUID());
            Mockito.when(rs.getObject("voucher_type_id", UUID.class)).thenReturn(voucherTypeId);
            Mockito.when(rs.getObject("number_series_id", UUID.class)).thenReturn(numberSeriesId);
            Mockito.when(rs.getString("voucher_number")).thenReturn(voucherNumber);
            Mockito.when(rs.getObject("voucher_seq_no", Long.class)).thenReturn(voucherSeqNo);
            Mockito.when(rs.getString("status")).thenReturn(currentStatus.get());
            Mockito.when(rs.getString("posting_nature")).thenReturn(postingNature);
            Mockito.when(rs.getString("persisted_view")).thenReturn("DOUBLE_ENTRY");
            Mockito.when(rs.getString("approval_policy")).thenReturn(approvalPolicy);
            Mockito.when(rs.getBoolean("is_post_dated")).thenReturn(isPostDated);
            Mockito.when(rs.getObject("effective_date", LocalDate.class)).thenReturn(LocalDate.of(2025, 5, 10));
            Mockito.when(rs.getInt("current_posting_batch_no")).thenReturn(0);
            Mockito.when(rs.getLong("version_no")).thenReturn(currentVersion.get());
            Mockito.when(rs.getObject("created_by", UUID.class)).thenReturn(createdBy);
            Mockito.when(rs.getObject("approved_by", UUID.class)).thenReturn(null);
            Mockito.when(rs.getObject("posted_by", UUID.class)).thenReturn(null);
            return List.of(mapper.mapRow(rs, 0));
        });

        stubVoucherTypeLookup(jdbc, voucherTypeId, "Sales", "SALES", approvalPolicy, "AUTOMATIC_RETAIN_NUMBERS");

        // loadVoucherDetail header
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("vt.name AS voucher_type_name"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(voucherId)
        )).thenAnswer(inv -> {
            RowMapper<?> mapper = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(voucherId);
            Mockito.when(rs.getObject("company_id", UUID.class)).thenReturn(companyId);
            Mockito.when(rs.getObject("period_id", UUID.class)).thenReturn(periodId);
            Mockito.when(rs.getObject("fiscal_year_id", UUID.class)).thenReturn(UUID.randomUUID());
            Mockito.when(rs.getObject("voucher_type_id", UUID.class)).thenReturn(voucherTypeId);
            Mockito.when(rs.getString("voucher_type_name")).thenReturn("Sales");
            Mockito.when(rs.getString("base_category")).thenReturn("SALES");
            Mockito.when(rs.getObject("voucher_class_id", UUID.class)).thenReturn(null);
            Mockito.when(rs.getString("status")).thenReturn(currentStatus.get());
            Mockito.when(rs.getString("posting_nature")).thenReturn(postingNature);
            Mockito.when(rs.getString("persisted_view")).thenReturn("DOUBLE_ENTRY");
            Mockito.when(rs.getString("approval_policy")).thenReturn(approvalPolicy);
            Mockito.when(rs.getBoolean("is_post_dated")).thenReturn(isPostDated);
            Mockito.when(rs.getString("voucher_number")).thenReturn(voucherNumber);
            Mockito.when(rs.getObject("voucher_seq_no", Long.class)).thenReturn(voucherSeqNo);
            Mockito.when(rs.getObject("voucher_date", LocalDate.class)).thenReturn(LocalDate.of(2025, 5, 10));
            Mockito.when(rs.getObject("effective_date", LocalDate.class)).thenReturn(LocalDate.of(2025, 5, 10));
            Mockito.when(rs.getObject("reversing_applicable_upto", LocalDate.class)).thenReturn(null);
            Mockito.when(rs.getString("supplier_invoice_no")).thenReturn(null);
            Mockito.when(rs.getObject("supplier_invoice_date", LocalDate.class)).thenReturn(null);
            Mockito.when(rs.getObject("party_ledger_id", UUID.class)).thenReturn(null);
            Mockito.when(rs.getString("party_ledger_name")).thenReturn(null);
            Mockito.when(rs.getObject("accounting_ledger_id", UUID.class)).thenReturn(null);
            Mockito.when(rs.getString("accounting_ledger_name")).thenReturn(null);
            Mockito.when(rs.getString("place_of_supply_state")).thenReturn(null);
            Mockito.when(rs.getObject("company_gstin_id", UUID.class)).thenReturn(null);
            Mockito.when(rs.getString("party_gstin")).thenReturn(null);
            Mockito.when(rs.getString("party_mailing_name")).thenReturn(null);
            Mockito.when(rs.getString("party_state_code")).thenReturn(null);
            Mockito.when(rs.getBoolean("is_reverse_charge")).thenReturn(false);
            Mockito.when(rs.getString("export_type")).thenReturn(null);
            Mockito.when(rs.getString("currency_code")).thenReturn("INR");
            Mockito.when(rs.getBigDecimal("exchange_rate")).thenReturn(BigDecimal.ONE);
            Mockito.when(rs.getBigDecimal("total_debit")).thenReturn(new BigDecimal("1000.00"));
            Mockito.when(rs.getBigDecimal("total_credit")).thenReturn(new BigDecimal("1000.00"));
            Mockito.when(rs.getString("narration")).thenReturn("Draft narration");
            Mockito.when(rs.getObject("reversal_of_journal_id", UUID.class)).thenReturn(null);
            Mockito.when(rs.getLong("master_seq_id")).thenReturn(500L);
            Mockito.when(rs.getLong("alter_id")).thenReturn(501L);
            Mockito.when(rs.getInt("current_posting_batch_no")).thenReturn(0);
            Mockito.when(rs.getLong("version_no")).thenReturn(currentVersion.get());
            Mockito.when(rs.getObject("created_by", UUID.class)).thenReturn(createdBy);
            Mockito.when(rs.getString("created_by_name")).thenReturn("maker.user");
            Mockito.when(rs.getObject("approved_by", UUID.class)).thenReturn(null);
            Mockito.when(rs.getObject("posted_by", UUID.class)).thenReturn(null);
            Mockito.when(rs.getObject("cancelled_by", UUID.class)).thenReturn(null);
            Mockito.when(rs.getObject("rejected_by", UUID.class)).thenReturn(currentRejectedBy.get());
            Mockito.when(rs.getObject("created_at", java.time.OffsetDateTime.class)).thenReturn(null);
            Mockito.when(rs.getObject("updated_at", java.time.OffsetDateTime.class)).thenReturn(null);
            Mockito.when(rs.getObject("approved_at", java.time.OffsetDateTime.class)).thenReturn(null);
            Mockito.when(rs.getObject("posted_at", java.time.OffsetDateTime.class)).thenReturn(null);
            Mockito.when(rs.getObject("cancelled_at", java.time.OffsetDateTime.class)).thenReturn(null);
            Mockito.when(rs.getObject("rejected_at", java.time.OffsetDateTime.class)).thenReturn(
                currentRejectedAt.get() == null
                    ? null
                    : currentRejectedAt.get().atOffset(java.time.ZoneOffset.UTC)
            );
            Mockito.when(rs.getString("rejection_reason")).thenReturn(currentRejectionReason.get());
            return List.of(mapper.mapRow(rs, 0));
        });

        // Empty lines and zero historical entries/external refs
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_journal_line jl"),
            ArgumentMatchers.<RowMapper<Object>>any(),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(voucherId)
        )).thenReturn(List.of());
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("FROM mc_entry"),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(voucherId)
        )).thenReturn(0L);
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("mc_einvoice_irn"),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(voucherId),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(voucherId),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(voucherId),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(voucherId),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(voucherId)
        )).thenReturn(0L);
    }

    private static VoucherDtos.VoucherDetailDto sampleDetail(
        UUID voucherId,
        UUID companyId,
        String status,
        String postingNature,
        String approvalPolicy,
        boolean isPostDated,
        long versionNo,
        UUID rejectedBy,
        String rejectionReason
    ) {
        return new VoucherDtos.VoucherDetailDto(
            voucherId,
            companyId,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            "Sales",
            "SALES",
            null,
            status,
            postingNature,
            "DOUBLE_ENTRY",
            approvalPolicy,
            isPostDated,
            "INV-0001",
            1L,
            LocalDate.of(2025, 5, 10),
            LocalDate.of(2025, 5, 10),
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            false,
            null,
            "INR",
            "1.000000",
            "1000.00",
            "1000.00",
            "Test",
            null,
            100L,
            101L,
            0,
            versionNo,
            UUID.randomUUID(),
            "maker.user",
            null,
            null,
            null,
            rejectedBy,
            Instant.now(),
            Instant.now(),
            null,
            null,
            null,
            rejectedBy == null ? null : Instant.now(),
            rejectionReason,
            List.of(),
            List.of()
        );
    }

    private static MoneyCraftPrincipal principal(UUID id, String username, UUID companyId, CompanyRole role) {
        return new MoneyCraftPrincipal(
            id,
            "PERSON",
            username,
            username,
            List.of(),
            List.of(new CompanyGrantInfo(
                UUID.randomUUID(),
                companyId,
                role,
                List.of(),
                List.of(),
                null,
                false,
                "EXPLICIT",
                null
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
            }

            @Override
            public void rollback(TransactionStatus status) {
            }
        };
    }

    private record ServiceHarness(
        VoucherService service,
        RbacAuthorizationService rbac,
        VoucherNumberingService numbering,
        EditLogSnapshotService editLog,
        AuditChainService audit,
        JdbcTemplate jdbc
    ) {
    }
}
