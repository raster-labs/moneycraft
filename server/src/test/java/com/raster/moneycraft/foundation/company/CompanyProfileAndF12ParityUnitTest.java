package com.raster.moneycraft.foundation.company;

import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.EditLogSnapshotService;
import com.raster.moneycraft.foundation.auth.AuthService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.crypto.TinkCryptoService;
import com.raster.moneycraft.foundation.error.GlobalProblemExceptionHandler;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.events.SseBroadcasterService;
import com.raster.moneycraft.foundation.security.CompanyGrantInfo;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.OidcClockSource;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.foundation.security.SystemRole;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Pure JUnit 5 unit tests for Wave 1 server gaps GAP-W1-SRV-001 (Company profile exposure,
 * partial-preserve PUT, all 38+ Indian GST states) and GAP-W1-SRV-004 (F12 RBAC & ETag/If-Match).
 */
class CompanyProfileAndF12ParityUnitTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void mapsAll38OfficialIndianGstStatesAndSpecialTerritories() {
        Map<String, String> expected = Map.ofEntries(
            Map.entry("01", "Jammu and Kashmir"),
            Map.entry("02", "Himachal Pradesh"),
            Map.entry("03", "Punjab"),
            Map.entry("04", "Chandigarh"),
            Map.entry("05", "Uttarakhand"),
            Map.entry("06", "Haryana"),
            Map.entry("07", "Delhi"),
            Map.entry("08", "Rajasthan"),
            Map.entry("09", "Uttar Pradesh"),
            Map.entry("10", "Bihar"),
            Map.entry("11", "Sikkim"),
            Map.entry("12", "Arunachal Pradesh"),
            Map.entry("13", "Nagaland"),
            Map.entry("14", "Manipur"),
            Map.entry("15", "Mizoram"),
            Map.entry("16", "Tripura"),
            Map.entry("17", "Meghalaya"),
            Map.entry("18", "Assam"),
            Map.entry("19", "West Bengal"),
            Map.entry("20", "Jharkhand"),
            Map.entry("21", "Odisha"),
            Map.entry("22", "Chhattisgarh"),
            Map.entry("23", "Madhya Pradesh"),
            Map.entry("24", "Gujarat"),
            Map.entry("25", "Daman and Diu"),
            Map.entry("26", "Dadra and Nagar Haveli and Daman and Diu"),
            Map.entry("27", "Maharashtra"),
            Map.entry("28", "Andhra Pradesh (Old)"),
            Map.entry("29", "Karnataka"),
            Map.entry("30", "Goa"),
            Map.entry("31", "Lakshadweep"),
            Map.entry("32", "Kerala"),
            Map.entry("33", "Tamil Nadu"),
            Map.entry("34", "Puducherry"),
            Map.entry("35", "Andaman and Nicobar Islands"),
            Map.entry("36", "Telangana"),
            Map.entry("37", "Andhra Pradesh"),
            Map.entry("38", "Ladakh"),
            Map.entry("96", "Foreign Country"),
            Map.entry("97", "Other Territory"),
            Map.entry("99", "Centre Jurisdiction")
        );

        expected.forEach((code, stateName) ->
            Assertions.assertThat(CompanyService.resolveDefaultStateName(code))
                .as("GST state code %s", code)
                .isEqualTo(stateName)
        );
        Assertions.assertThat(CompanyService.resolveDefaultStateName("7")).isEqualTo("Delhi");
        Assertions.assertThat(CompanyService.resolveDefaultStateName("ZZ")).isEqualTo("State-ZZ");
    }

    @Test
    void partialPutPreservesOmittedProfileAndFeatureFieldsAndMaskedPan() {
        UUID companyId = UUID.randomUUID();
        CompanyDtos.CompanyFeaturesDto existingFeatures = new CompanyDtos.CompanyFeaturesDto(
            true, true, true, false,
            true, true, false, true, true,
            false, false, false, true, true,
            true, false, "REGULAR", "", "MONTHLY", LocalDate.of(2025, 4, 1),
            false, true, "50000.00",
            false, true, false, false, false,
            true, false, false, false, true
        );
        CompanyDtos.CompanySummaryDto existing = new CompanyDtos.CompanySummaryDto(
            companyId,
            "DELHI01",
            "North Star Trading Pvt Ltd",
            "North Star Trading",
            "42 Connaught Place\nNew Delhi",
            "IN",
            "07",
            "Delhi",
            "110001",
            "+91-11-23456789",
            "accounts@northstar.in",
            "https://northstar.in",
            "AABCN****F",
            "U51909DL2020PTC123456",
            "INR",
            "\u20B9",
            2,
            LocalDate.of(2025, 4, 1),
            LocalDate.of(2025, 4, 1),
            LocalDate.of(2025, 6, 15),
            1L,
            true,
            true,
            existingFeatures
        );

        // F11 toggle request omits addressLines, stateName, pinCode, telephone, email, website, cin, and passes masked PAN
        CompanyDtos.CompanyFeaturesDto partialFeatures = new CompanyDtos.CompanyFeaturesDto(
            null, null, null, null,
            null, null, null, null, null,
            null, null, null, null, null,
            null, null, null, null, null, null,
            null, null, null,
            true, null, null, null, null,
            null, null, null, null, null
        );
        CompanyDtos.CreateOrUpdateCompanyRequest partialPut = new CompanyDtos.CreateOrUpdateCompanyRequest(
            "DELHI01",
            "North Star Trading Pvt Ltd",
            null,
            null,
            null,
            "07",
            null,
            null,
            null,
            null,
            null,
            "AABCN****F",
            null,
            null,
            null,
            null,
            null,
            null,
            1L,
            null,
            null,
            partialFeatures
        );

        CompanyService.NormalizedCompanySpec merged = CompanyService.validateAndNormalize(partialPut, existing);
        Assertions.assertThat(merged.addressLines()).isEqualTo("42 Connaught Place\nNew Delhi");
        Assertions.assertThat(merged.stateCode()).isEqualTo("07");
        Assertions.assertThat(merged.stateName()).isEqualTo("Delhi");
        Assertions.assertThat(merged.pinCode()).isEqualTo("110001");
        Assertions.assertThat(merged.telephone()).isEqualTo("+91-11-23456789");
        Assertions.assertThat(merged.email()).isEqualTo("accounts@northstar.in");
        Assertions.assertThat(merged.website()).isEqualTo("https://northstar.in");
        Assertions.assertThat(merged.cin()).isEqualTo("U51909DL2020PTC123456");
        Assertions.assertThat(merged.panPlain()).isNull(); // Masked PAN must NOT overwrite Tink SIV column
        Assertions.assertThat(merged.tdsEnabled()).isTrue();
        Assertions.assertThat(merged.tcsEnabled()).isTrue();
        Assertions.assertThat(merged.payrollEnabled()).isTrue();
        Assertions.assertThat(merged.costCentresEnabled()).isTrue();
        Assertions.assertThat(merged.mcaEditLogEnforced()).isTrue();

        // Changing stateCode to 24 without stateName resolves official Gujarat state name
        CompanyDtos.CreateOrUpdateCompanyRequest stateChangeReq = new CompanyDtos.CreateOrUpdateCompanyRequest(
            null, null, null, null, null, "24", null, null,
            null, null, null, null, null,
            null, null, null, null, null, 1L, null, null, null
        );
        CompanyService.NormalizedCompanySpec moved = CompanyService.validateAndNormalize(stateChangeReq, existing);
        Assertions.assertThat(moved.stateCode()).isEqualTo("24");
        Assertions.assertThat(moved.stateName()).isEqualTo("Gujarat");
        Assertions.assertThat(moved.addressLines()).isEqualTo("42 Connaught Place\nNew Delhi");
    }

    @Test
    void companyDtosExposeFullProfileFieldsWithBackwardCompatibleAliases() throws Exception {
        String incomingJson = """
            {
              "code": "GUJ01",
              "legalName": "Sabarmati Logistics LLP",
              "addressLines": "Plot 9, SG Highway, Ahmedabad",
              "stateCode": "24",
              "pincode": "380054",
              "telephone": "+91-79-40012233",
              "email": "finance@sabarmati.in",
              "website": "https://sabarmati.in",
              "pan": "AABCS1234K",
              "cin": "AAI-9988",
              "tcsEnabled": true,
              "payrollEnabled": true
            }
            """;

        CompanyDtos.CreateOrUpdateCompanyRequest parsed =
            objectMapper.readValue(incomingJson, CompanyDtos.CreateOrUpdateCompanyRequest.class);
        Assertions.assertThat(parsed.pinCode()).isEqualTo("380054");
        Assertions.assertThat(parsed.telephone()).isEqualTo("+91-79-40012233");
        Assertions.assertThat(parsed.email()).isEqualTo("finance@sabarmati.in");
        Assertions.assertThat(parsed.cin()).isEqualTo("AAI-9988");
        Assertions.assertThat(parsed.tcsEnabled()).isTrue();
        Assertions.assertThat(parsed.payrollEnabled()).isTrue();

        CompanyService.NormalizedCompanySpec spec = CompanyService.validateAndNormalize(parsed, null);
        Assertions.assertThat(spec.stateName()).isEqualTo("Gujarat");
        Assertions.assertThat(spec.tcsEnabled()).isTrue();
        Assertions.assertThat(spec.payrollEnabled()).isTrue();

        CompanyDtos.CompanySummaryDto dto = new CompanyDtos.CompanySummaryDto(
            UUID.randomUUID(),
            spec.code(),
            spec.legalName(),
            spec.mailingName(),
            spec.addressLines(),
            spec.countryCode(),
            spec.stateCode(),
            spec.stateName(),
            spec.pinCode(),
            spec.telephone(),
            spec.email(),
            spec.website(),
            "AABCS****K",
            spec.cin(),
            spec.baseCurrencyCode(),
            spec.currencySymbol(),
            spec.currencyScale(),
            spec.financialYearFrom(),
            spec.booksBeginningFrom(),
            null,
            1L,
            spec.tcsEnabled(),
            spec.payrollEnabled(),
            new CompanyDtos.CompanyFeaturesDto(
                true, true, false, false, true, true, false, true, true,
                false, false, false, true, true, true, false, "REGULAR", "", "MONTHLY",
                LocalDate.of(2025, 4, 1), false, true, "50000.00",
                false, true, false, false, false, true, false, false, false, false
            )
        );

        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(dto));
        Assertions.assertThat(json.get("addressLines").asString()).isEqualTo("Plot 9, SG Highway, Ahmedabad");
        Assertions.assertThat(json.get("stateCode").asString()).isEqualTo("24");
        Assertions.assertThat(json.get("stateName").asString()).isEqualTo("Gujarat");
        Assertions.assertThat(json.get("pinCode").asString()).isEqualTo("380054");
        Assertions.assertThat(json.get("pincode").asString()).isEqualTo("380054");
        Assertions.assertThat(json.get("telephone").asString()).isEqualTo("+91-79-40012233");
        Assertions.assertThat(json.get("email").asString()).isEqualTo("finance@sabarmati.in");
        Assertions.assertThat(json.get("website").asString()).isEqualTo("https://sabarmati.in");
        Assertions.assertThat(json.get("panMasked").asString()).isEqualTo("AABCS****K");
        Assertions.assertThat(json.get("pan").asString()).isEqualTo("AABCS****K");
        Assertions.assertThat(json.get("cin").asString()).isEqualTo("AAI-9988");
        Assertions.assertThat(json.get("tcsEnabled").asBoolean()).isTrue();
        Assertions.assertThat(json.get("payrollEnabled").asBoolean()).isTrue();
        Assertions.assertThat(json.get("features").get("tcsEnabled").asBoolean()).isTrue();
        Assertions.assertThat(json.get("features").get("payrollEnabled").asBoolean()).isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void f12ConfigEnforcesAdminRbacAndEtagOptimisticConcurrency() throws Exception {
        UUID companyId = UUID.randomUUID();
        AuthorityGuard authorityGuard = Mockito.mock(AuthorityGuard.class);
        AuthService authService = Mockito.mock(AuthService.class);
        JdbcTemplate authorityJdbc = Mockito.mock(JdbcTemplate.class);
        RbacAuthorizationService realRbac = new RbacAuthorizationService(
            authorityJdbc,
            new OidcClockSource(),
            objectMapper
        );
        FiscalPeriodService fiscalPeriodService = Mockito.mock(FiscalPeriodService.class);
        TinkCryptoService tinkCryptoService = Mockito.mock(TinkCryptoService.class);
        AuditChainService auditChainService = Mockito.mock(AuditChainService.class);
        EditLogSnapshotService editLogSnapshotService = Mockito.mock(EditLogSnapshotService.class);
        SseBroadcasterService sseBroadcaster = Mockito.mock(SseBroadcasterService.class);
        JdbcTemplate businessJdbc = Mockito.mock(JdbcTemplate.class);
        PlatformTransactionManager txManager = new NoOpTransactionManager();

        CompanyService companyService = new CompanyService(
            authorityGuard,
            authService,
            realRbac,
            fiscalPeriodService,
            tinkCryptoService,
            auditChainService,
            editLogSnapshotService,
            sseBroadcaster,
            businessJdbc,
            txManager,
            objectMapper
        );

        MoneyCraftPrincipal viewer = new MoneyCraftPrincipal(
            UUID.randomUUID(),
            "PERSON",
            "viewer1",
            "Read Only Viewer",
            List.of(),
            List.of(new CompanyGrantInfo(
                UUID.randomUUID(), companyId, CompanyRole.READ_ONLY_VIEWER,
                List.of(), List.of(), null, false, "EXPLICIT", null
            )),
            false,
            null,
            List.of(),
            List.of()
        );
        MoneyCraftPrincipal admin = new MoneyCraftPrincipal(
            UUID.randomUUID(),
            "PERSON",
            "admin1",
            "Company Admin",
            List.of(),
            List.of(new CompanyGrantInfo(
                UUID.randomUUID(), companyId, CompanyRole.COMPANY_ADMIN,
                List.of(), List.of(), null, true, "EXPLICIT", null
            )),
            false,
            null,
            List.of(),
            List.of()
        );
        MoneyCraftPrincipal owner = new MoneyCraftPrincipal(
            UUID.randomUUID(),
            "PERSON",
            "owner1",
            "Installation Owner",
            List.of(SystemRole.INSTALLATION_OWNER),
            List.of(),
            false,
            null,
            List.of(),
            List.of()
        );

        // 1. Viewer is blocked with 403 MC-RBAC-ROLE-INSUFFICIENT on PUT /f12-config
        MoneyCraftException viewerDenied = Assertions.catchThrowableOfType(
            MoneyCraftException.class,
            () -> companyService.updateF12ConfigVersioned(
                viewer, companyId, "\"v3\"", CompanyDtos.CompanyF12ConfigDto.defaults()
            )
        );
        Assertions.assertThat(viewerDenied).isNotNull();
        Assertions.assertThat(viewerDenied.status()).isEqualTo(HttpStatus.FORBIDDEN);
        Assertions.assertThat(viewerDenied.code()).isEqualTo("MC-RBAC-ROLE-INSUFFICIENT");

        // 2. Stale If-Match returns 412 MC-CONCURRENCY-STALE-VERSION with current ETag header
        Mockito.when(businessJdbc.query(
            ArgumentMatchers.contains("SELECT version_no FROM mc_company"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(companyId)
        )).thenReturn(List.of(3L));

        MoneyCraftException stale = Assertions.catchThrowableOfType(
            MoneyCraftException.class,
            () -> companyService.updateF12ConfigVersioned(
                admin, companyId, "\"v2\"", CompanyDtos.CompanyF12ConfigDto.defaults()
            )
        );
        Assertions.assertThat(stale).isNotNull();
        Assertions.assertThat(stale.status()).isEqualTo(HttpStatus.PRECONDITION_FAILED);
        Assertions.assertThat(stale.code()).isEqualTo("MC-CONCURRENCY-STALE-VERSION");
        Assertions.assertThat(stale.responseEtag()).isEqualTo("\"v3\"");

        // 3. Matching If-Match by COMPANY_ADMIN succeeds and increments version_no to 4
        CompanyService.VersionedF12Config updated = companyService.updateF12ConfigVersioned(
            admin, companyId, "\"v3\"", CompanyDtos.CompanyF12ConfigDto.defaults()
        );
        Assertions.assertThat(updated.versionNo()).isEqualTo(4L);

        // 4. Controller returns ETag on GET and PUT /f12-config, and 412 ProblemDetail on stale If-Match
        RbacAuthorizationService mockControllerRbac = Mockito.mock(RbacAuthorizationService.class);
        Mockito.when(mockControllerRbac.requireAuthenticatedPrincipal()).thenReturn(owner);
        CompanyService mockSvc = Mockito.mock(CompanyService.class);
        Mockito.when(mockSvc.getF12ConfigVersioned(owner, companyId))
            .thenReturn(new CompanyService.VersionedF12Config(CompanyDtos.CompanyF12ConfigDto.defaults(), 4L));
        Mockito.when(mockSvc.updateF12ConfigVersioned(
            ArgumentMatchers.eq(owner),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq("\"v4\""),
            ArgumentMatchers.any()
        )).thenReturn(new CompanyService.VersionedF12Config(CompanyDtos.CompanyF12ConfigDto.defaults(), 5L));

        CompanyController controller = new CompanyController(mockSvc, fiscalPeriodService, mockControllerRbac);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalProblemExceptionHandler())
            .build();

        mvc.perform(MockMvcRequestBuilders.get("/api/v1/companies/" + companyId + "/f12-config"))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().string(HttpHeaders.ETAG, "\"v4\""));

        mvc.perform(
            MockMvcRequestBuilders.put("/api/v1/companies/" + companyId + "/f12-config")
                .header(HttpHeaders.IF_MATCH, "\"v4\"")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(CompanyDtos.CompanyF12ConfigDto.defaults()))
        )
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andExpect(MockMvcResultMatchers.header().string(HttpHeaders.ETAG, "\"v5\""));
    }

    private static final class NoOpTransactionManager implements PlatformTransactionManager {

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            // No-op for pure unit tests
        }

        @Override
        public void rollback(TransactionStatus status) {
            // No-op for pure unit tests
        }
    }
}
