package com.raster.moneycraft.accounting.service;

import com.raster.moneycraft.accounting.dto.AccountGroupDtos;
import com.raster.moneycraft.accounting.dto.CostMasterDtos;
import com.raster.moneycraft.accounting.dto.CurrencyForexDtos;
import com.raster.moneycraft.accounting.dto.CursorPage;
import com.raster.moneycraft.accounting.dto.LedgerDtos;
import com.raster.moneycraft.accounting.dto.VoucherTypeDtos;
import com.raster.moneycraft.accounting.spi.VoucherStatutoryBridge;
import com.raster.moneycraft.accounting.web.CostMasterController;
import com.raster.moneycraft.accounting.web.CurrencyForexController;
import com.raster.moneycraft.accounting.web.LedgerController;
import com.raster.moneycraft.accounting.web.VoucherTypeController;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.EditLogSnapshotService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.crypto.CursorCodec;
import com.raster.moneycraft.foundation.crypto.JcsCanonicalizer;
import com.raster.moneycraft.foundation.crypto.TinkCryptoService;
import com.raster.moneycraft.foundation.error.GlobalProblemExceptionHandler;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.CompanyGrantInfo;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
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
import tools.jackson.databind.ObjectMapper;

/**
 * Pure JUnit 5 unit tests covering Wave 2 Accounting master backend gaps:
 * GAP-W2-SRV-001 (Ledger bank preservation + all 11 persisted columns + official GST state names),
 * GAP-W2-SRV-003 (Voucher Type flags, AUTOMATIC_MANUAL_OVERRIDE, Number Series API, DELETE),
 * GAP-W2-SRV-004 (Currency/ForexRate/CostCategory DELETE + GET CostCategory + guards),
 * GAP-W2-SRV-005 (AccountGroup system-group protection + includeInactive),
 * GAP-W2-SRV-007 (MCA Edit Log for CURRENCY and COST_CATEGORY).
 */
class Wave2AccountingMastersParityUnitTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    // =========================================================================
    // GAP-W2-SRV-001: Ledger Bank Preservation, All 11 Persisted Columns, State Name
    // =========================================================================

    @Test
    void ledgerUpdatePreservesBankDetailsWhenOmittedOrMaskedAndSupportsExplicitClear() {
        UUID companyId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        LedgerDtos.BankDetailsDto existingBank = new LedgerDtos.BankDetailsDto(
            "Apex Traders Pvt Ltd",
            "50200012349012",
            "HDFC0001234",
            "HDFC Bank",
            "Connaught Place",
            "apex@hdfcbank"
        );
        LedgerDtos.LedgerResponse existing = sampleLedger(companyId, groupId, existingBank);

        // 1. Omitting bankDetails on PUT preserves existing bank metadata AND leaves GCM/SIV update params null
        LedgerDtos.CreateOrUpdateLedgerRequest omitBankReq = new LedgerDtos.CreateOrUpdateLedgerRequest(
            "Apex Traders Pvt Ltd",
            "APEX",
            groupId,
            "1500.00",
            "DR",
            "INR",
            true,
            30,
            false,
            null,
            false,
            false,
            "NONE",
            null,
            "NOT_APPLICABLE",
            null,
            null,
            null,
            null,
            "NONE",
            null,
            null,
            null,
            "REGULAR",
            "IN",
            "07",
            null,
            "110001",
            null,
            null,
            null,
            "AABCA****K",
            true,
            "194C",
            "COMPANY",
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            true,
            1L
        );

        LedgerService.NormalizedLedgerSpec omittedSpec = LedgerService.validateAndNormalize(
            omitBankReq,
            2,
            "INR",
            false,
            existing
        );
        Assertions.assertThat(omittedSpec.clearBankDetails()).isFalse();
        Assertions.assertThat(omittedSpec.bankDetails()).isEqualTo(existingBank);
        Assertions.assertThat(omittedSpec.bankDetailsForGcm()).isNull();
        Assertions.assertThat(omittedSpec.bankAccountNumberForSiv()).isNull();
        Assertions.assertThat(omittedSpec.panPlain()).isNull();
        // Official Indian GST state name resolved for code "07" -> "Delhi", never "State-07"
        Assertions.assertThat(omittedSpec.stateName()).isEqualTo("Delhi");
        // All 11 persisted columns preserved when omitted on PUT
        Assertions.assertThat(omittedSpec.mailingName()).isEqualTo("Apex Mailing");
        Assertions.assertThat(omittedSpec.mailingAddress()).isEqualTo("42 MG Road, New Delhi");
        Assertions.assertThat(omittedSpec.appropriationBasis()).isEqualTo("BY_VALUE");
        Assertions.assertThat(omittedSpec.roundingMethod()).isEqualTo("NORMAL_HALF_UP");
        Assertions.assertThat(omittedSpec.roundingLimit()).isEqualByComparingTo("1.00");
        Assertions.assertThat(omittedSpec.cessRatePct()).isEqualByComparingTo("12.00");
        Assertions.assertThat(omittedSpec.msmeRegistrationType()).isEqualTo("SMALL");
        Assertions.assertThat(omittedSpec.lowerTdsCertificateNo()).isEqualTo("CERT-197-001");
        Assertions.assertThat(omittedSpec.lowerTdsRatePct()).isEqualByComparingTo("1.50");
        Assertions.assertThat(omittedSpec.lowerTdsValidFrom()).isEqualTo(LocalDate.of(2025, 4, 1));
        Assertions.assertThat(omittedSpec.lowerTdsValidTo()).isEqualTo(LocalDate.of(2026, 3, 31));

        // 2. Sending masked account number "****9012" while updating bankName keeps plaintext acct & null SIV
        LedgerDtos.BankDetailsDto maskedEditBank = new LedgerDtos.BankDetailsDto(
            "Apex Traders Pvt Ltd",
            "****9012",
            "ICIC0000100",
            "ICICI Bank",
            "Nehru Place",
            "apex@icici"
        );
        LedgerDtos.CreateOrUpdateLedgerRequest maskedReq = new LedgerDtos.CreateOrUpdateLedgerRequest(
            "Apex Traders Pvt Ltd",
            null,
            groupId,
            "1500.00",
            "DR",
            "INR",
            true,
            30,
            false,
            null,
            false,
            false,
            "NONE",
            null,
            "NOT_APPLICABLE",
            null,
            null,
            null,
            null,
            "NONE",
            null,
            null,
            null,
            "REGULAR",
            "IN",
            "07",
            null,
            "110001",
            null,
            null,
            null,
            null,
            false,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            maskedEditBank,
            false,
            true,
            1L
        );
        LedgerService.NormalizedLedgerSpec maskedSpec = LedgerService.validateAndNormalize(
            maskedReq,
            2,
            "INR",
            false,
            existing
        );
        Assertions.assertThat(maskedSpec.bankDetails().accountNumber()).isEqualTo("50200012349012");
        Assertions.assertThat(maskedSpec.bankDetails().bankName()).isEqualTo("ICICI Bank");
        Assertions.assertThat(maskedSpec.bankDetailsForGcm().accountNumber()).isEqualTo("50200012349012");
        Assertions.assertThat(maskedSpec.bankAccountNumberForSiv()).isNull();

        // 3. Explicit new unmasked account number updates both GCM & SIV
        LedgerDtos.BankDetailsDto freshBank = new LedgerDtos.BankDetailsDto(
            "Apex Traders Pvt Ltd",
            "99887766554433",
            "SBIN0000123",
            "SBI",
            "Main Branch",
            "apex@sbi"
        );
        LedgerDtos.CreateOrUpdateLedgerRequest freshReq = new LedgerDtos.CreateOrUpdateLedgerRequest(
            "Apex Traders Pvt Ltd",
            null,
            groupId,
            "1500.00",
            "DR",
            "INR",
            true,
            30,
            false,
            null,
            false,
            false,
            "NONE",
            null,
            "NOT_APPLICABLE",
            null,
            null,
            null,
            null,
            "NONE",
            null,
            null,
            null,
            "REGULAR",
            "IN",
            "07",
            null,
            "110001",
            null,
            null,
            null,
            null,
            false,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            freshBank,
            false,
            true,
            1L
        );
        LedgerService.NormalizedLedgerSpec freshSpec = LedgerService.validateAndNormalize(
            freshReq,
            2,
            "INR",
            false,
            existing
        );
        Assertions.assertThat(freshSpec.bankAccountNumberForSiv()).isEqualTo("99887766554433");
        Assertions.assertThat(freshSpec.bankDetailsForGcm().accountNumber()).isEqualTo("99887766554433");

        // 4. Explicit clearBankDetails=true wipes bank metadata & instructs SQL CASE to NULL ciphertexts
        LedgerDtos.CreateOrUpdateLedgerRequest clearReq = new LedgerDtos.CreateOrUpdateLedgerRequest(
            "Apex Traders Pvt Ltd",
            null,
            groupId,
            "1500.00",
            "DR",
            "INR",
            true,
            30,
            false,
            null,
            false,
            false,
            "NONE",
            null,
            "NOT_APPLICABLE",
            null,
            null,
            null,
            null,
            "NONE",
            null,
            null,
            null,
            "REGULAR",
            "IN",
            "07",
            null,
            "110001",
            null,
            null,
            null,
            null,
            false,
            null,
            null,
            false,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            true,
            true,
            1L
        );
        LedgerService.NormalizedLedgerSpec clearedSpec = LedgerService.validateAndNormalize(
            clearReq,
            2,
            "INR",
            false,
            existing
        );
        Assertions.assertThat(clearedSpec.clearBankDetails()).isTrue();
        Assertions.assertThat(clearedSpec.bankDetails()).isNull();
        Assertions.assertThat(clearedSpec.bankDetailsForGcm()).isNull();
        Assertions.assertThat(clearedSpec.bankAccountNumberForSiv()).isNull();
        // lowerTdsApplicable=false explicitly clears lower TDS certificate fields
        Assertions.assertThat(clearedSpec.lowerTdsCertificateNo()).isNull();
        Assertions.assertThat(clearedSpec.lowerTdsRatePct()).isNull();
    }

    @Test
    void ledgerRejectsLowerTdsValidToBeforeValidFromAndAcceptsLowerTdsCertNoAlias() throws Exception {
        UUID groupId = UUID.randomUUID();
        String jsonWithAlias = """
            {
              "name": "Vendor Alias Test",
              "groupId": "%s",
              "lowerTdsApplicable": true,
              "lowerTdsCertNo": "CERT-ALIAS-197",
              "lowerTdsRatePct": "2.00",
              "lowerTdsValidFrom": "2025-06-01",
              "lowerTdsValidTo": "2025-05-01"
            }
            """.formatted(groupId);
        LedgerDtos.CreateOrUpdateLedgerRequest req = objectMapper.readValue(
            jsonWithAlias,
            LedgerDtos.CreateOrUpdateLedgerRequest.class
        );
        Assertions.assertThat(req.lowerTdsCertificateNo()).isEqualTo("CERT-ALIAS-197");

        Assertions.assertThatThrownBy(() ->
            LedgerService.validateAndNormalize(req, 2, "INR", false, null)
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-ACC-LOWER-TDS-DATES-INVALID");
            });
    }

    @Test
    @SuppressWarnings("unchecked")
    void ledgerUpdateExecutesCoalescePreservingBankCiphertextAndControllerSupportsIncludeInactive() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID ledgerId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        MoneyCraftPrincipal admin = adminPrincipal(companyId);

        AuthorityGuard authorityGuard = Mockito.mock(AuthorityGuard.class);
        RbacAuthorizationService rbacGuard = Mockito.mock(RbacAuthorizationService.class);
        CompanyMasterSequenceHelper seqHelper = Mockito.mock(CompanyMasterSequenceHelper.class);
        TinkCryptoService tinkCrypto = Mockito.mock(TinkCryptoService.class);
        CursorCodec cursorCodec = Mockito.mock(CursorCodec.class);
        JcsCanonicalizer jcs = Mockito.mock(JcsCanonicalizer.class);
        EditLogSnapshotService editLog = Mockito.mock(EditLogSnapshotService.class);
        AuditChainService auditChain = Mockito.mock(AuditChainService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        ObjectProvider<VoucherStatutoryBridge> bridgeProvider = Mockito.mock(ObjectProvider.class);

        Mockito.when(seqHelper.allocateForAlterOrDelete(companyId, true))
            .thenReturn(new CompanyMasterSequenceHelper.AllocatedMasterSeq(2, "INR", "SINGLE_STEP", 10L, 11L));

        LedgerDtos.BankDetailsDto existingBank = new LedgerDtos.BankDetailsDto(
            "Apex Traders",
            "50200012349012",
            "HDFC0001234",
            "HDFC Bank",
            "Delhi",
            "apex@hdfc"
        );
        LedgerDtos.LedgerResponse before = sampleLedger(companyId, groupId, existingBank);
        LedgerDtos.LedgerResponse after = new LedgerDtos.LedgerResponse(
            ledgerId, companyId, "Apex Traders Updated", before.aliasCode(), groupId, before.groupName(),
            before.nature(), before.openingBalance(), before.openingSide(), before.currencyCode(),
            before.maintainBalancesBillByBill(), before.defaultCreditPeriodDays(),
            before.checkCreditDaysDuringVoucher(), before.creditLimit(), before.inventoryValuesAffected(),
            before.costCentresApplicable(), before.taxType(), before.dutyHead(), before.gstApplicability(),
            before.gstSupplyType(), before.gstRatePct(), before.cessRatePct(), before.hsnSacCode(),
            before.appropriateFor(), before.appropriationBasis(), before.roundingMethod(), before.roundingLimit(),
            before.partyRegistrationType(), before.countryCode(), before.stateCode(), "Delhi", before.pincode(),
            before.mailingName(), before.mailingAddress(), before.gstin(), before.panMasked(),
            before.tdsApplicable(), before.tdsNatureCode(), before.tdsDeducteeType(),
            before.lowerTdsApplicable(), before.lowerTdsCertificateNo(), before.lowerTdsRatePct(),
            before.lowerTdsValidFrom(), before.lowerTdsValidTo(), before.msmeRegistrationType(),
            before.msmeUdyamNo(), existingBank, false, true, 10L, 11L, 2L
        );

        AtomicInteger ledgerReadCount = new AtomicInteger();
        Mockito.when(jdbc.query(
            ArgumentMatchers.anyString(),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenAnswer(inv -> {
            String sql = inv.getArgument(0, String.class);
            if (sql.contains("FOR UPDATE")) {
                return List.of(ledgerId);
            }
            return ledgerReadCount.getAndIncrement() == 0 ? List.of(before) : List.of(after);
        });
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.anyString(),
            ArgumentMatchers.eq(Integer.class),
            ArgumentMatchers.any(Object[].class)
        )).thenAnswer(inv -> {
            String sql = inv.getArgument(0, String.class);
            return sql.contains("mc_account_group") ? 1 : 0;
        });

        LedgerService service = new LedgerService(
            authorityGuard, rbacGuard, seqHelper, tinkCrypto, cursorCodec, jcs, editLog, auditChain,
            objectMapper, jdbc, noopTxManager(), bridgeProvider
        );

        LedgerDtos.CreateOrUpdateLedgerRequest req = new LedgerDtos.CreateOrUpdateLedgerRequest(
            "Apex Traders Updated",
            null, groupId, "1500.00", "DR", "INR", true, 30, false, null, false, false,
            "NONE", null, "NOT_APPLICABLE", null, null, null, null, "NONE", null, null, null,
            "REGULAR", "IN", "07", null, "110001", null, null, null, null, false, null, null,
            null, null, null, null, null, null, null, null, null, true, 1L
        );

        LedgerDtos.LedgerResponse updated = service.updateLedger(admin, companyId, ledgerId, "\"v1\"", req);
        Assertions.assertThat(updated.bankDetails()).isEqualTo(existingBank);
        // Never re-encrypts SIV or GCM when bankDetails omitted
        Mockito.verifyNoInteractions(tinkCrypto);
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        Mockito.verify(jdbc).update(sqlCaptor.capture(), ArgumentMatchers.any(Object[].class));
        Assertions.assertThat(sqlCaptor.getValue())
            .contains("bank_account_siv = CASE WHEN ? THEN NULL ELSE COALESCE(?, bank_account_siv) END")
            .contains("bank_details_gcm = CASE WHEN ? THEN NULL ELSE COALESCE(?, bank_details_gcm) END");

        // MockMvc check on LedgerController ?includeInactive=true
        LedgerService mockSvc = Mockito.mock(LedgerService.class);
        Mockito.when(rbacGuard.requireAuthenticatedPrincipal()).thenReturn(admin);
        Mockito.when(mockSvc.listLedgers(admin, companyId, null, null, null, null, null, true))
            .thenReturn(new CursorPage<>(List.of(after), null, false));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new LedgerController(mockSvc, rbacGuard))
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/companies/" + companyId + "/ledgers")
                .param("includeInactive", "true"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$.items[0].mailingName").value("Apex Mailing"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.items[0].lowerTdsCertificateNo").value("CERT-197-001"))
            .andExpect(MockMvcResultMatchers.jsonPath("$.items[0].msmeRegistrationType").value("SMALL"));
    }

    // =========================================================================
    // GAP-W2-SRV-003: Voucher Types, AUTOMATIC_MANUAL_OVERRIDE, Number Series & DELETE
    // =========================================================================

    @Test
    @SuppressWarnings("unchecked")
    void voucherTypeSupportsAutomaticManualOverrideNewFlagsDeleteGuardsAndNumberSeriesApi() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID vtId = UUID.randomUUID();
        UUID seriesId = UUID.randomUUID();
        MoneyCraftPrincipal admin = adminPrincipal(companyId);

        AuthorityGuard authorityGuard = Mockito.mock(AuthorityGuard.class);
        RbacAuthorizationService rbacGuard = Mockito.mock(RbacAuthorizationService.class);
        CompanyMasterSequenceHelper seqHelper = Mockito.mock(CompanyMasterSequenceHelper.class);
        EditLogSnapshotService editLog = Mockito.mock(EditLogSnapshotService.class);
        AuditChainService auditChain = Mockito.mock(AuditChainService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);

        Mockito.when(seqHelper.allocateForCreate(companyId, false))
            .thenReturn(new CompanyMasterSequenceHelper.AllocatedMasterSeq(2, "INR", "SINGLE_STEP", 25L, 25L));
        Mockito.when(seqHelper.allocateForAlterOrDelete(companyId, false))
            .thenReturn(new CompanyMasterSequenceHelper.AllocatedMasterSeq(2, "INR", "SINGLE_STEP", 25L, 26L));

        VoucherTypeDtos.VoucherTypeResponse customVt = new VoucherTypeDtos.VoucherTypeResponse(
            vtId, companyId, "Manufacturing Export Sales", "MES", null, "Sales",
            "SALES", true, true, "ITEM_INVOICE", "AUTOMATIC_MANUAL_OVERRIDE", "SINGLE_STEP",
            true, true, false, false, true, true, true, null, false, true, 25L, 25L, 1L
        );
        VoucherTypeDtos.VoucherTypeResponse systemVt = new VoucherTypeDtos.VoucherTypeResponse(
            vtId, companyId, "Sales", "Sale", null, null,
            "SALES", true, true, "ITEM_INVOICE", "AUTOMATIC_RETAIN_NUMBERS", "SINGLE_STEP",
            true, false, false, false, false, false, false, "F8", true, true, 1L, 1L, 1L
        );

        VoucherTypeService service = new VoucherTypeService(
            authorityGuard, rbacGuard, seqHelper, editLog, auditChain, jdbc, noopTxManager()
        );

        // 1. Create custom voucher type with AUTOMATIC_MANUAL_OVERRIDE and 3 new boolean flags
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("lower(name) = lower(?)"),
            ArgumentMatchers.eq(Integer.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(0);
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_voucher_type vt"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(customVt));

        VoucherTypeDtos.CreateOrUpdateVoucherTypeRequest createReq =
            new VoucherTypeDtos.CreateOrUpdateVoucherTypeRequest(
                "Manufacturing Export Sales", "MES", null, null, "SALES",
                true, true, "ITEM_INVOICE", "AUTOMATIC_MANUAL_OVERRIDE", "SINGLE_STEP",
                true, true, false, false, true, true, true, null, true, null
            );
        VoucherTypeDtos.VoucherTypeResponse created = service.createVoucherType(admin, companyId, createReq);
        Assertions.assertThat(created.numberingMethod()).isEqualTo("AUTOMATIC_MANUAL_OVERRIDE");
        Assertions.assertThat(created.useEffectiveDates()).isTrue();
        Assertions.assertThat(created.allowNarrationPerLedger()).isTrue();
        Assertions.assertThat(created.isManufacturingJournal()).isTrue();

        // 2. Delete system voucher type -> 409 MC-ACC-SYSTEM-VCHTYPE-PROTECTED
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FOR UPDATE"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(vtId));
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_voucher_type vt"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(systemVt));

        Assertions.assertThatThrownBy(() -> service.deleteVoucherType(admin, companyId, vtId))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.CONFLICT);
                Assertions.assertThat(mce.code()).isEqualTo("MC-ACC-SYSTEM-VCHTYPE-PROTECTED");
            });

        // 3. Delete custom voucher type referenced by posted/draft vouchers -> 409 MC-ACC-VOUCHER-TYPE-IN-USE
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_voucher_type vt"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(customVt));
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("FROM mc_journal"),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(3L);

        Assertions.assertThatThrownBy(() -> service.deleteVoucherType(admin, companyId, vtId))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.CONFLICT);
                Assertions.assertThat(mce.code()).isEqualTo("MC-ACC-VOUCHER-TYPE-IN-USE");
            });

        // 4. Delete unreferenced custom voucher type succeeds and records MCA Edit Log DELETE
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("FROM mc_journal"),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(0L);

        service.deleteVoucherType(admin, companyId, vtId);
        Mockito.verify(editLog).recordVersion(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("VOUCHER_TYPE"),
            ArgumentMatchers.eq(vtId),
            ArgumentMatchers.eq(25L),
            ArgumentMatchers.eq(26L),
            ArgumentMatchers.eq(2L),
            ArgumentMatchers.eq("DELETE"),
            ArgumentMatchers.eq(admin.principalId()),
            ArgumentMatchers.eq(admin.username()),
            ArgumentMatchers.eq("Manufacturing Export Sales"),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any()
        );

        // 5. MockMvc verification for GET/PUT /number-series and DELETE /voucher-types/{id}
        VoucherTypeService mockVtSvc = Mockito.mock(VoucherTypeService.class);
        Mockito.when(rbacGuard.requireAuthenticatedPrincipal()).thenReturn(admin);
        VoucherTypeDtos.NumberSeriesResponse seriesResp = new VoucherTypeDtos.NumberSeriesResponse(
            seriesId, companyId, vtId, null, null, "Default", "INV/25-26/", "",
            1L, 1L, 4, true, "YEARLY", "INV/25-26/0001", 1L
        );
        Mockito.when(mockVtSvc.listNumberSeries(admin, companyId, vtId, null, null))
            .thenReturn(List.of(seriesResp));
        Mockito.when(mockVtSvc.upsertNumberSeries(
            ArgumentMatchers.eq(admin),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(vtId),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.any(VoucherTypeDtos.UpsertNumberSeriesRequest.class)
        )).thenReturn(seriesResp);

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new VoucherTypeController(mockVtSvc, rbacGuard))
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();
        mvc.perform(MockMvcRequestBuilders.get(
                "/api/v1/companies/" + companyId + "/voucher-types/" + vtId + "/number-series"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$[0].previewExample").value("INV/25-26/0001"));
        mvc.perform(MockMvcRequestBuilders.put(
                "/api/v1/companies/" + companyId + "/voucher-types/" + vtId + "/number-series")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"prefix":"INV/25-26/","suffix":"","startingNumber":1,"minWidth":4,"prefillWithZero":true,"restartPeriodicity":"YEARLY"}
                    """))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().string("ETag", "\"v1\""))
            .andExpect(MockMvcResultMatchers.jsonPath("$.restartPeriodicity").value("YEARLY"));
        mvc.perform(MockMvcRequestBuilders.delete(
                "/api/v1/companies/" + companyId + "/voucher-types/" + vtId))
            .andExpect(MockMvcResultMatchers.status().isNoContent());
    }

    // =========================================================================
    // GAP-W2-SRV-004 & GAP-W2-SRV-007: Currency, ForexRate, CostCategory DELETE + Edit Log
    // =========================================================================

    @Test
    @SuppressWarnings("unchecked")
    void currencyAndForexRateDeleteGuardsAndMcaEditLog() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID currencyId = UUID.randomUUID();
        UUID rateId = UUID.randomUUID();
        MoneyCraftPrincipal admin = adminPrincipal(companyId);

        AuthorityGuard authorityGuard = Mockito.mock(AuthorityGuard.class);
        RbacAuthorizationService rbacGuard = Mockito.mock(RbacAuthorizationService.class);
        CompanyMasterSequenceHelper seqHelper = Mockito.mock(CompanyMasterSequenceHelper.class);
        EditLogSnapshotService editLog = Mockito.mock(EditLogSnapshotService.class);
        AuditChainService auditChain = Mockito.mock(AuditChainService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);

        Mockito.when(seqHelper.allocateForAlterOrDelete(companyId, false))
            .thenReturn(new CompanyMasterSequenceHelper.AllocatedMasterSeq(2, "INR", "SINGLE_STEP", 30L, 31L));

        CurrencyForexDtos.CurrencyResponse baseInr = new CurrencyForexDtos.CurrencyResponse(
            currencyId, companyId, "INR", "\u20B9", "Indian Rupee", 2, "Paise",
            false, false, true, true, true, 1L, 1L, 1L
        );
        CurrencyForexDtos.CurrencyResponse usd = new CurrencyForexDtos.CurrencyResponse(
            currencyId, companyId, "USD", "$", "US Dollar", 2, "Cents",
            false, false, true, false, true, 30L, 30L, 1L
        );

        CurrencyForexService service = new CurrencyForexService(
            authorityGuard, rbacGuard, seqHelper, editLog, auditChain, jdbc, noopTxManager()
        );

        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FOR UPDATE"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(currencyId));

        // 1. Base currency cannot be deleted -> 409 MC-ACC-BASE-CURRENCY-IMMUTABLE
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_currency c"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(baseInr));
        Assertions.assertThatThrownBy(() -> service.deleteCurrency(admin, companyId, currencyId))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.CONFLICT);
                Assertions.assertThat(mce.code()).isEqualTo("MC-ACC-BASE-CURRENCY-IMMUTABLE");
            });

        // 2. Referenced currency cannot be deleted -> 409 MC-ACC-CURRENCY-IN-USE
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_currency c"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(usd));
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("FROM mc_ledger"),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(1L);
        Assertions.assertThatThrownBy(() -> service.deleteCurrency(admin, companyId, currencyId))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.CONFLICT);
                Assertions.assertThat(mce.code()).isEqualTo("MC-ACC-CURRENCY-IN-USE");
            });

        // 3. Unreferenced custom currency deletes cleanly and records MCA Edit Log ("CURRENCY", "DELETE")
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.anyString(),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(0L);
        service.deleteCurrency(admin, companyId, currencyId);
        Mockito.verify(editLog).recordVersion(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("CURRENCY"),
            ArgumentMatchers.eq(currencyId),
            ArgumentMatchers.eq(30L),
            ArgumentMatchers.eq(31L),
            ArgumentMatchers.eq(2L),
            ArgumentMatchers.eq("DELETE"),
            ArgumentMatchers.eq(admin.principalId()),
            ArgumentMatchers.eq(admin.username()),
            ArgumentMatchers.eq("USD"),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any()
        );

        // 4. MockMvc routes for DELETE /currencies/{id}, DELETE /currencies/{id}/rates/{rateId}, ?includeInactive=true
        CurrencyForexService mockSvc = Mockito.mock(CurrencyForexService.class);
        Mockito.when(rbacGuard.requireAuthenticatedPrincipal()).thenReturn(admin);
        Mockito.when(mockSvc.listCurrencies(admin, companyId, true)).thenReturn(List.of(usd));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new CurrencyForexController(mockSvc, rbacGuard))
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/companies/" + companyId + "/currencies")
                .param("includeInactive", "true"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.jsonPath("$[0].isoCode").value("USD"));
        mvc.perform(MockMvcRequestBuilders.delete("/api/v1/companies/" + companyId + "/currencies/" + currencyId))
            .andExpect(MockMvcResultMatchers.status().isNoContent());
        mvc.perform(MockMvcRequestBuilders.delete(
                "/api/v1/companies/" + companyId + "/currencies/" + currencyId + "/rates/" + rateId))
            .andExpect(MockMvcResultMatchers.status().isNoContent());
    }

    @Test
    @SuppressWarnings("unchecked")
    void costCategoryGetDeletePrimaryProtectionAndMcaEditLog() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        MoneyCraftPrincipal admin = adminPrincipal(companyId);

        AuthorityGuard authorityGuard = Mockito.mock(AuthorityGuard.class);
        RbacAuthorizationService rbacGuard = Mockito.mock(RbacAuthorizationService.class);
        CompanyMasterSequenceHelper seqHelper = Mockito.mock(CompanyMasterSequenceHelper.class);
        EditLogSnapshotService editLog = Mockito.mock(EditLogSnapshotService.class);
        AuditChainService auditChain = Mockito.mock(AuditChainService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);

        Mockito.when(seqHelper.allocateForAlterOrDelete(companyId, false))
            .thenReturn(new CompanyMasterSequenceHelper.AllocatedMasterSeq(2, "INR", "SINGLE_STEP", 40L, 41L));

        CostMasterDtos.CostCategoryResponse primaryCat = new CostMasterDtos.CostCategoryResponse(
            categoryId, companyId, "Primary Cost Category", true, false, true, true, 1L, 1L, 1L
        );
        CostMasterDtos.CostCategoryResponse branchCat = new CostMasterDtos.CostCategoryResponse(
            categoryId, companyId, "Regional Branches", true, false, false, true, 40L, 40L, 1L
        );

        CostCentreService service = new CostCentreService(
            authorityGuard, rbacGuard, seqHelper, editLog, auditChain, jdbc, noopTxManager()
        );
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FOR UPDATE"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(categoryId));

        // 1. Primary Cost Category protected from delete -> 409 MC-ACC-PRIMARY-COST-CATEGORY-PROTECTED
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_cost_category cat"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(primaryCat));
        Assertions.assertThatThrownBy(() -> service.deleteCostCategory(admin, companyId, categoryId))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.CONFLICT);
                Assertions.assertThat(mce.code()).isEqualTo("MC-ACC-PRIMARY-COST-CATEGORY-PROTECTED");
            });

        // 2. Referenced Cost Category protected -> 409 MC-ACC-COST-CATEGORY-IN-USE
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_cost_category cat"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(branchCat));
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("FROM mc_cost_centre"),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(2L);
        Assertions.assertThatThrownBy(() -> service.deleteCostCategory(admin, companyId, categoryId))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.CONFLICT);
                Assertions.assertThat(mce.code()).isEqualTo("MC-ACC-COST-CATEGORY-IN-USE");
            });

        // 3. Unreferenced custom Cost Category deletes cleanly & records MCA Edit Log ("COST_CATEGORY", "DELETE")
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("FROM mc_cost_centre"),
            ArgumentMatchers.eq(Long.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(0L);
        service.deleteCostCategory(admin, companyId, categoryId);
        Mockito.verify(editLog).recordVersion(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("COST_CATEGORY"),
            ArgumentMatchers.eq(categoryId),
            ArgumentMatchers.eq(40L),
            ArgumentMatchers.eq(41L),
            ArgumentMatchers.eq(2L),
            ArgumentMatchers.eq("DELETE"),
            ArgumentMatchers.eq(admin.principalId()),
            ArgumentMatchers.eq(admin.username()),
            ArgumentMatchers.eq("Regional Branches"),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.any(),
            ArgumentMatchers.any()
        );

        // 4. MockMvc verification for GET /cost-categories/{id}, DELETE /cost-categories/{id}, ?includeInactive=true
        CostCentreService mockSvc = Mockito.mock(CostCentreService.class);
        Mockito.when(rbacGuard.requireAuthenticatedPrincipal()).thenReturn(admin);
        Mockito.when(mockSvc.getCostCategory(admin, companyId, categoryId)).thenReturn(branchCat);
        Mockito.when(mockSvc.listCostCategories(admin, companyId, true)).thenReturn(List.of(branchCat));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new CostMasterController(mockSvc, rbacGuard))
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/companies/" + companyId + "/cost-categories/" + categoryId))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().string("ETag", "\"v1\""))
            .andExpect(MockMvcResultMatchers.jsonPath("$.name").value("Regional Branches"));
        mvc.perform(MockMvcRequestBuilders.delete("/api/v1/companies/" + companyId + "/cost-categories/" + categoryId))
            .andExpect(MockMvcResultMatchers.status().isNoContent());
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/companies/" + companyId + "/cost-categories")
                .param("includeInactive", "true"))
            .andExpect(MockMvcResultMatchers.status().isOk());
    }

    // =========================================================================
    // GAP-W2-SRV-005: Predefined System Account Group Structural Protection
    // =========================================================================

    @Test
    @SuppressWarnings("unchecked")
    void accountGroupUpdateBlocksSystemGroupStructuralMutationButAllowsSafeMetadata() {
        UUID companyId = UUID.randomUUID();
        UUID sundryDebtorsId = UUID.randomUUID();
        UUID currentAssetsId = UUID.randomUUID();
        UUID differentParentId = UUID.randomUUID();
        MoneyCraftPrincipal admin = adminPrincipal(companyId);

        AuthorityGuard authorityGuard = Mockito.mock(AuthorityGuard.class);
        RbacAuthorizationService rbacGuard = Mockito.mock(RbacAuthorizationService.class);
        CompanyMasterSequenceHelper seqHelper = Mockito.mock(CompanyMasterSequenceHelper.class);
        CursorCodec cursorCodec = Mockito.mock(CursorCodec.class);
        JcsCanonicalizer jcs = Mockito.mock(JcsCanonicalizer.class);
        EditLogSnapshotService editLog = Mockito.mock(EditLogSnapshotService.class);
        AuditChainService auditChain = Mockito.mock(AuditChainService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);

        Mockito.when(seqHelper.allocateForAlterOrDelete(ArgumentMatchers.eq(companyId), ArgumentMatchers.anyBoolean()))
            .thenReturn(new CompanyMasterSequenceHelper.AllocatedMasterSeq(2, "INR", "SINGLE_STEP", 5L, 50L));

        AccountGroupDtos.AccountGroupResponse systemDebtors = new AccountGroupDtos.AccountGroupResponse(
            sundryDebtorsId, companyId, "Sundry Debtors", "SD", currentAssetsId, "Current Assets",
            "ASSETS", false, true, false, false, "NOT_APPLICABLE", null, null, null,
            2, true, 10, 5L, 5L, 1L
        );

        AccountGroupService service = new AccountGroupService(
            authorityGuard, rbacGuard, seqHelper, cursorCodec, jcs, editLog, auditChain, jdbc, noopTxManager()
        );

        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FOR UPDATE"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(sundryDebtorsId));
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_account_group g"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(List.of(systemDebtors));

        // 1. Re-parenting system group -> 422 MC-ACC-SYSTEM-GROUP-PROTECTED
        AccountGroupDtos.CreateOrUpdateAccountGroupRequest reparentReq =
            new AccountGroupDtos.CreateOrUpdateAccountGroupRequest(
                "Sundry Debtors", "SD", differentParentId, "ASSETS", false,
                true, false, false, "NOT_APPLICABLE", null, null, null, null, 1L
            );
        Assertions.assertThatThrownBy(() ->
            service.updateAccountGroup(admin, companyId, sundryDebtorsId, "\"v1\"", reparentReq)
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mce.code()).isEqualTo("MC-ACC-SYSTEM-GROUP-PROTECTED");
            });

        // 2. Changing nature on system group -> 422 MC-ACC-SYSTEM-GROUP-PROTECTED
        AccountGroupDtos.CreateOrUpdateAccountGroupRequest changeNatureReq =
            new AccountGroupDtos.CreateOrUpdateAccountGroupRequest(
                "Sundry Debtors", "SD", currentAssetsId, "LIABILITIES", false,
                true, false, false, "NOT_APPLICABLE", null, null, null, null, 1L
            );
        Assertions.assertThatThrownBy(() ->
            service.updateAccountGroup(admin, companyId, sundryDebtorsId, "\"v1\"", changeNatureReq)
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.code()).isEqualTo("MC-ACC-SYSTEM-GROUP-PROTECTED");
            });

        // 3. Changing affectsGrossProfit on system group -> 422 MC-ACC-SYSTEM-GROUP-PROTECTED
        AccountGroupDtos.CreateOrUpdateAccountGroupRequest changeGpReq =
            new AccountGroupDtos.CreateOrUpdateAccountGroupRequest(
                "Sundry Debtors", "SD", currentAssetsId, "ASSETS", true,
                true, false, false, "NOT_APPLICABLE", null, null, null, null, 1L
            );
        Assertions.assertThatThrownBy(() ->
            service.updateAccountGroup(admin, companyId, sundryDebtorsId, "\"v1\"", changeGpReq)
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mce = (MoneyCraftException) ex;
                Assertions.assertThat(mce.code()).isEqualTo("MC-ACC-SYSTEM-GROUP-PROTECTED");
            });

        // 4. Safe metadata edit (aliasCode + defaultGstRatePct) preserving structural fields succeeds
        Mockito.when(jdbc.queryForObject(
            ArgumentMatchers.contains("lower(name) = lower(?)"),
            ArgumentMatchers.eq(Integer.class),
            ArgumentMatchers.any(Object[].class)
        )).thenReturn(0);
        AccountGroupDtos.CreateOrUpdateAccountGroupRequest safeMetaReq =
            new AccountGroupDtos.CreateOrUpdateAccountGroupRequest(
                "Sundry Debtors", "AR-DEBTORS", currentAssetsId, "ASSETS", false,
                true, false, false, "NOT_APPLICABLE", null, "18.00", "998311", null, 1L
            );
        AccountGroupDtos.AccountGroupResponse updated = service.updateAccountGroup(
            admin, companyId, sundryDebtorsId, "\"v1\"", safeMetaReq
        );
        Assertions.assertThat(updated).isNotNull();
        Mockito.verify(jdbc).update(
            ArgumentMatchers.contains("UPDATE mc_account_group"),
            ArgumentMatchers.any(Object[].class)
        );
    }

    // =========================================================================
    // Test Fixture Helpers
    // =========================================================================

    private static LedgerDtos.LedgerResponse sampleLedger(
        UUID companyId,
        UUID groupId,
        LedgerDtos.BankDetailsDto bankDetails
    ) {
        return new LedgerDtos.LedgerResponse(
            UUID.randomUUID(),
            companyId,
            "Apex Traders Pvt Ltd",
            "APEX",
            groupId,
            "Sundry Creditors",
            "LIABILITIES",
            "1500.00",
            "CR",
            "INR",
            true,
            30,
            false,
            null,
            false,
            false,
            "NONE",
            null,
            "NOT_APPLICABLE",
            null,
            null,
            "12.00",
            null,
            "NONE",
            "BY_VALUE",
            "NORMAL_HALF_UP",
            "1.00",
            "REGULAR",
            "IN",
            "07",
            "Delhi",
            "110001",
            "Apex Mailing",
            "42 MG Road, New Delhi",
            null,
            "AABCA****K",
            true,
            "194C",
            "COMPANY",
            true,
            "CERT-197-001",
            "1.50",
            LocalDate.of(2025, 4, 1),
            LocalDate.of(2026, 3, 31),
            "SMALL",
            "UDYAM-DL-01-0001234",
            bankDetails,
            false,
            true,
            10L,
            10L,
            1L
        );
    }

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
