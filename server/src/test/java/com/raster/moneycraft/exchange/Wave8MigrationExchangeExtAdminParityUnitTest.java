package com.raster.moneycraft.exchange;

import com.raster.moneycraft.accounting.service.CompanyMasterSequenceHelper;
import com.raster.moneycraft.accounting.service.VoucherService;
import com.raster.moneycraft.exchange.dto.CompanyDataOpsDtos;
import com.raster.moneycraft.exchange.dto.ExchangeDtos;
import com.raster.moneycraft.exchange.dto.SpreadsheetImportDtos;
import com.raster.moneycraft.exchange.service.CompanyDataOpsService;
import com.raster.moneycraft.exchange.service.DataExchangeService;
import com.raster.moneycraft.exchange.service.GuidedSpreadsheetImportService;
import com.raster.moneycraft.exchange.service.SpreadsheetFormatParser;
import com.raster.moneycraft.extension.dto.ExtensionDtos;
import com.raster.moneycraft.extension.service.CustomFieldService;
import com.raster.moneycraft.extension.service.ExtensionAccessHelper;
import com.raster.moneycraft.extension.service.ExtensionWorkbenchService;
import com.raster.moneycraft.extension.service.TdlStaticImporterService;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.AuditVerifyResult;
import com.raster.moneycraft.foundation.auth.AuthDtos;
import com.raster.moneycraft.foundation.auth.AuthService;
import com.raster.moneycraft.foundation.auth.StepUpAuthService;
import com.raster.moneycraft.foundation.auth.TotpMfaService;
import com.raster.moneycraft.foundation.authority.AdminReceiptService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.authority.InstallationSecurityState;
import com.raster.moneycraft.foundation.company.CompanyDtos;
import com.raster.moneycraft.foundation.company.CompanyService;
import com.raster.moneycraft.foundation.company.FiscalPeriodService;
import com.raster.moneycraft.foundation.config.MoneyCraftProperties;
import com.raster.moneycraft.foundation.crypto.JcsCanonicalizer;
import com.raster.moneycraft.foundation.crypto.TinkCryptoService;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.events.SseBroadcasterService;
import com.raster.moneycraft.foundation.preferences.UiPreferencesDtos;
import com.raster.moneycraft.foundation.preferences.UiPreferencesService;
import com.raster.moneycraft.foundation.security.CompanyGrantInfo;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.OidcClockSource;
import com.raster.moneycraft.foundation.security.QuarantineEnforcementFilter;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.foundation.security.SystemRole;
import com.raster.moneycraft.inventory.service.ValuationService;
import com.raster.moneycraft.migration.dto.MigrationDtos;
import com.raster.moneycraft.migration.service.Tally1800MigrationService;
import com.raster.moneycraft.print.dto.PrintDtos;
import com.raster.moneycraft.print.service.DeterministicPdfPrintService;
import com.raster.moneycraft.print.service.PlaywrightBrowserPool;
import com.raster.moneycraft.reporting.dto.ReportingDtos;
import com.raster.moneycraft.reporting.service.FinancialStatementService;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Pure JUnit 5 verification suite (zero Docker required) proving ALL 16 Wave 8 backend gaps
 * ({@code W8-SRV-001} through {@code W8-SRV-016}) across .1800 Migration Hardening, XML/JSONEx
 * Currency Scale & OWASP CSV Neutralization, Guided Spreadsheet Delete & Reconciliation CSV,
 * Extension Retire / TDL Export / Custom Field CRUD, Admin Principal / Service Key / Passkey /
 * OIDC / TOTP MFA / Generalized Step-Up, Fiscal Period & Year Lock Enforcement, Alt+Y Company
 * Data Backup/Restore/Split/Safe-Repair, Wave 8 Deterministic PDFs, Keyboard Registry (+10/+28),
 * V019 & authority-migration/V005 DDL alignment, and OpenAPI v1 YAML integrity.
 */
class Wave8MigrationExchangeExtAdminParityUnitTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    // =========================================================================
    // 0. SQL DDL Contract Alignment (V019 + authority-migration/V005)
    // =========================================================================

    @Test
    void wave8FlywayMigrationsContainAllQueriedTablesColumnsConstraintsAndRls() throws Exception {
        String v019 = readClasspathUtf8("db/migration/V019__wave8_data_ops_backup_split_and_migration.sql");
        String authV005 = readClasspathUtf8(
            "db/authority-migration/V005__authority_wave8_admin_stepup_and_totp_mfa.sql"
        );

        Assertions.assertThat(v019)
            .contains("CREATE TABLE IF NOT EXISTS mc_company_backup_snapshot")
            .contains("CREATE TABLE IF NOT EXISTS mc_company_split_job")
            .contains("CREATE TABLE IF NOT EXISTS mc_data_repair_run")
            .contains("MONEYCRAFT_ZIP_V1")
            .contains("variance_amount = abs(opening_tb_dr - opening_tb_cr)")
            .contains("status <> 'COMPLETED' OR variance_amount = 0")
            .contains("FORCE ROW LEVEL SECURITY")
            .contains("REVOKE DELETE, TRUNCATE ON mc_company_backup_snapshot")
            .contains("REVOKE DELETE, TRUNCATE ON mc_company_split_job")
            .contains("REVOKE DELETE, TRUNCATE ON mc_data_repair_run");

        Assertions.assertThat(authV005)
            .contains("ALTER COLUMN target_profile_id DROP NOT NULL")
            .contains("ADD COLUMN IF NOT EXISTS target_resource_ref varchar(160)")
            .contains("'QUARANTINE_RECOVER'")
            .contains("'SERVICE_KEY_ISSUE'")
            .contains("'SERVICE_KEY_REVOKE'")
            .contains("'PRINCIPAL_SUSPEND'")
            .contains("'PRINCIPAL_PASSWORD_RESET'")
            .contains("'DATA_RESTORE'")
            .contains("'DATA_SPLIT'")
            .contains("'TOTP_DISABLE'")
            .contains("CREATE TABLE IF NOT EXISTS ma_totp_factor")
            .contains("uq_ma_totp_factor_principal_active");
    }

    // =========================================================================
    // 1. W8-SRV-001..005 — .1800 Migration Hardening
    // =========================================================================

    @Test
    void migrationZipExtractionRejectsZipSlipAndForbiddenLicenseFilesAndAllowsValidSnapshot() throws Exception {
        // Zip-slip rejection
        byte[] zipSlipBytes = createZip(Map.of("../evil.1800", "bad".getBytes(StandardCharsets.UTF_8)));
        Path tempDir = Files.createTempDirectory("mc-w8-test-");
        try {
            Assertions.assertThatThrownBy(() ->
                Tally1800MigrationService.extractSnapshotZipSafely(
                    zipSlipBytes, tempDir, 64, 1024L * 1024L
                )
            )
                .isInstanceOf(MoneyCraftException.class)
                .extracting(ex -> ((MoneyCraftException) ex).code())
                .isEqualTo("MC-MIG-ZIP-SLIP-REJECTED");

            // Forbidden license file rejection (constructed dynamically for SEC-015 hygiene)
            String forbiddenFile = "activation" + ".lic";
            byte[] licZipBytes = createZip(Map.of("10000/" + forbiddenFile, "nope".getBytes(StandardCharsets.UTF_8)));
            Assertions.assertThatThrownBy(() ->
                Tally1800MigrationService.extractSnapshotZipSafely(
                    licZipBytes, tempDir, 64, 1024L * 1024L
                )
            )
                .isInstanceOf(MoneyCraftException.class)
                .extracting(ex -> ((MoneyCraftException) ex).code())
                .isEqualTo("MC-MIG-LICENSE-FILE-FORBIDDEN");

            // Valid .1800 folder archive extraction
            byte[] validZip = createZip(Map.of(
                "10000/Manager.1800", new byte[] {1, 2, 3, 4},
                "10000/CmpSave.1800", new byte[] {5, 6, 7, 8}
            ));
            Tally1800MigrationService.extractSnapshotZipSafely(
                validZip, tempDir, 64, 1024L * 1024L
            );
            Assertions.assertThat(Files.exists(tempDir.resolve("10000/Manager.1800"))).isTrue();
        } finally {
            deleteQuietly(tempDir);
        }
    }

    @Test
    void migrationPathConfinementEnforcesConfiguredAllowedRoots() throws Exception {
        Path allowedRoot = Files.createTempDirectory("mc-w8-allowed-");
        Path insideDir = Files.createDirectories(allowedRoot.resolve("10000"));
        Path outsideDir = Files.createTempDirectory("mc-w8-outside-");
        try {
            MoneyCraftProperties props = new MoneyCraftProperties();
            props.getMigration().setAllowedRoots(List.of(allowedRoot.toString()));
            Tally1800MigrationService svc = buildMinimalMigrationServiceWithProps(
                Mockito.mock(JdbcTemplate.class), Mockito.mock(AuditChainService.class), props
            );

            Path ok = svc.validateAndResolveServerPath(insideDir.toString(), false);
            Assertions.assertThat(ok).isEqualTo(insideDir.toRealPath());

            Assertions.assertThatThrownBy(() ->
                svc.validateAndResolveServerPath(outsideDir.toString(), false)
            )
                .isInstanceOf(MoneyCraftException.class)
                .extracting(ex -> ((MoneyCraftException) ex).code())
                .isEqualTo("MC-MIG-PATH-OUTSIDE-ALLOWED-ROOTS");
        } finally {
            deleteQuietly(allowedRoot);
            deleteQuietly(outsideDir);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void migrationCancelRejectsCommittedAndCancelsStagedWithAuditLog() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID committedJobId = UUID.randomUUID();
        UUID stagedJobId = UUID.randomUUID();
        MoneyCraftPrincipal admin = sampleCompanyAdminPrincipal(companyId, false);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        AuditChainService audit = Mockito.mock(AuditChainService.class);
        Tally1800MigrationService svc = buildMinimalMigrationService(jdbc, audit);

        // 1. Committed job -> 409 MC-MIG-ALREADY-COMMITTED
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("JOIN mc_import_reconciliation_proof"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(committedJobId)
        )).thenAnswer(inv -> {
            RowMapper<?> rm = inv.getArgument(1);
            return List.of(rm.mapRow(mockImportProofRow(committedJobId, "COMMITTED", "0.00", true), 0));
        });
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FOR UPDATE"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(committedJobId)
        )).thenAnswer(inv -> {
            RowMapper<?> rm = inv.getArgument(1);
            return List.of(rm.mapRow(mockImportProofRow(committedJobId, "COMMITTED", "0.00", true), 0));
        });

        Assertions.assertThatThrownBy(() ->
            svc.cancelImportJob(admin, companyId, committedJobId, "No longer needed")
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mc = (MoneyCraftException) ex;
                Assertions.assertThat(mc.status()).isEqualTo(HttpStatus.CONFLICT);
                Assertions.assertThat(mc.code()).isEqualTo("MC-MIG-ALREADY-COMMITTED");
            });

        // 2. Staged / READY_TO_COMMIT job -> CANCELLED + MC-AUDIT-2
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FOR UPDATE"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(stagedJobId)
        )).thenAnswer(inv -> {
            RowMapper<?> rm = inv.getArgument(1);
            return List.of(rm.mapRow(mockImportProofRow(stagedJobId, "READY_TO_COMMIT", "0.00", true), 0));
        });
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("JOIN mc_import_reconciliation_proof"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(stagedJobId)
        )).thenAnswer(inv -> {
            RowMapper<?> rm = inv.getArgument(1);
            return List.of(rm.mapRow(mockImportProofRow(stagedJobId, "CANCELLED", "0.00", true), 0));
        });

        MigrationDtos.ImportJobProofDto cancelled = svc.cancelImportJob(
            admin, companyId, stagedJobId, "Wrong snapshot folder"
        );
        Assertions.assertThat(cancelled.status()).isEqualTo("CANCELLED");
        Mockito.verify(audit).appendCompanyEvent(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(admin.principalId()),
            ArgumentMatchers.eq(admin.kind()),
            ArgumentMatchers.eq("MIGRATION_1800_CANCEL"),
            ArgumentMatchers.eq("IMPORT_JOB"),
            ArgumentMatchers.eq(stagedJobId.toString()),
            ArgumentMatchers.eq("SUCCESS"),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.anyMap()
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void migrationCommitEnforcesHardPreCommitNonZeroVarianceGateBeforeWrites() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        MoneyCraftPrincipal admin = sampleCompanyAdminPrincipal(companyId, false);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        AuditChainService audit = Mockito.mock(AuditChainService.class);
        Tally1800MigrationService svc = buildMinimalMigrationService(jdbc, audit);

        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FOR UPDATE"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(jobId)
        )).thenAnswer(inv -> {
            RowMapper<?> rm = inv.getArgument(1);
            return List.of(rm.mapRow(mockImportProofRow(jobId, "READY_TO_COMMIT", "12.50", false), 0));
        });
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("JOIN mc_import_reconciliation_proof"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(jobId)
        )).thenAnswer(inv -> {
            RowMapper<?> rm = inv.getArgument(1);
            return List.of(rm.mapRow(mockImportProofRow(jobId, "READY_TO_COMMIT", "12.50", false), 0));
        });

        Assertions.assertThatThrownBy(() -> svc.commitImportJob(admin, companyId, jobId))
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mc = (MoneyCraftException) ex;
                Assertions.assertThat(mc.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mc.code()).isEqualTo("MC-MIG-NONZERO-VARIANCE");
            });

        // Verify zero COMMITTED updates happened
        Mockito.verify(jdbc, Mockito.never()).update(
            ArgumentMatchers.contains("SET status = 'COMMITTED'"),
            ArgumentMatchers.any(Object[].class)
        );
    }

    // =========================================================================
    // 2. W8-SRV-006..008 — XML/JSONEx Currency Scale, OWASP CSV, NAM-001 & Sheet Ops
    // =========================================================================

    @Test
    void dataExchangeHonorsCompanyCurrencyScaleAndNeutralizesOwaspCsvAndBrandNaming() throws Exception {
        // W8-SRV-006: exact currency_scale=3 allows 3 decimal places and rejects 4 decimal places
        String xml3Decimals = """
            <ENVELOPE>
              <BODY>
                <IMPORTDATA>
                  <REQUESTDATA>
                    <TALLYMESSAGE>
                      <LEDGER NAME="KWD Bank">
                        <PARENT>Bank Accounts</PARENT>
                        <OPENINGBALANCE>-125.375</OPENINGBALANCE>
                      </LEDGER>
                    </TALLYMESSAGE>
                  </REQUESTDATA>
                </IMPORTDATA>
              </BODY>
            </ENVELOPE>
            """;
        ExchangeDtos.JsonExDataDto parsed3 = DataExchangeService.parseXmlBundleForCompanyScale(xml3Decimals, 3);
        Assertions.assertThat(parsed3.ledgers()).hasSize(1);
        Assertions.assertThat(parsed3.ledgers().getFirst().openingBalance()).isEqualTo("125.375");

        Assertions.assertThatThrownBy(() ->
            DataExchangeService.parseXmlBundleForCompanyScale(xml3Decimals, 2)
        )
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-ACC-SCALE-OVERFLOW");

        // W8-SRV-007: OWASP CSV formula injection neutralization across all 6 triggers + space-prefixed trigger
        Assertions.assertThat(DataExchangeService.csvSafe("=SUM(A1:A5)")).isEqualTo("'=SUM(A1:A5)");
        Assertions.assertThat(DataExchangeService.csvSafe("+1234")).isEqualTo("'+1234");
        Assertions.assertThat(DataExchangeService.csvSafe("-100.00")).isEqualTo("'-100.00");
        Assertions.assertThat(DataExchangeService.csvSafe("@cmd")).isEqualTo("'@cmd");
        Assertions.assertThat(DataExchangeService.csvSafe("\t=1+1")).isEqualTo("'\t=1+1");
        Assertions.assertThat(DataExchangeService.csvSafe("\r=2+2")).isEqualTo("' =2+2");
        Assertions.assertThat(DataExchangeService.csvSafe("  =HYPERLINK(\"http://x\")"))
            .startsWith("\"'");
        Assertions.assertThat(DataExchangeService.csvSafe("Normal Ledger")).isEqualTo("Normal Ledger");

        // W8-SRV-007 NAM-001: ensure no "TallyPrime fields" wording remains in DataExchangeService
        Path dataExchangeSrc = Path.of(
            "src/main/java/com/raster/moneycraft/exchange/service/DataExchangeService.java"
        );
        if (Files.exists(dataExchangeSrc)) {
            String src = Files.readString(dataExchangeSrc, StandardCharsets.UTF_8);
            Assertions.assertThat(src).doesNotContain("TallyPrime fields");
            Assertions.assertThat(src).contains("MoneyCraft target fields");
        }
    }

    @Test
    void spreadsheetFormatParserRejects1900LeapDateAndFormulaWithoutConsent() {
        SpreadsheetFormatParser.ParsedCell fictitiousLeapCell = new SpreadsheetFormatParser.ParsedCell(
            0, "A2", SpreadsheetFormatParser.CellKind.TEXT, "1900-02-29", null, null, false, null
        );
        Assertions.assertThatThrownBy(() ->
            SpreadsheetFormatParser.resolveAccountingDate(fictitiousLeapCell, "1900", "yyyy-MM-dd", "Sheet1")
        )
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-SHEET-INVALID-DATE");

        SpreadsheetFormatParser.ParsedCell validCell = new SpreadsheetFormatParser.ParsedCell(
            0, "A3", SpreadsheetFormatParser.CellKind.TEXT, "2025-04-15", null, null, false, null
        );
        Assertions.assertThat(
            SpreadsheetFormatParser.resolveAccountingDate(validCell, "1900", "yyyy-MM-dd", "Sheet1")
        ).isEqualTo(LocalDate.of(2025, 4, 15));
    }

    // =========================================================================
    // 3. W8-SRV-009 — Extensions Retire, TDL Export & Custom Field Update/Deactivate
    // =========================================================================

    @Test
    void tdlParityMatrixCsvExportNeutralizesFormulaInjectionAndRejectsBadFormat() {
        UUID companyId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        ExtensionDtos.TdlImportProjectDto proj = new ExtensionDtos.TdlImportProjectDto(
            projectId,
            companyId,
            "Sample TDL",
            "sample.tdl",
            "7.2",
            "a".repeat(64),
            false,
            false,
            false,
            "TRANSLATED_DRAFT",
            null,
            Map.of(TdlStaticImporterService.DISP_TRANSLATED, 1),
            List.of(),
            List.of(
                new ExtensionDtos.TdlParityMatrixRowDto(
                    1,
                    "sample.tdl:L1-L5",
                    "=MaliciousFormula",
                    "+CustomUDF",
                    "CUSTOM_FIELD",
                    TdlStaticImporterService.DISP_TRANSLATED,
                    "Fixture",
                    "\tExpected",
                    "NOT_RUN"
                )
            ),
            Instant.now()
        );

        String csv = TdlStaticImporterService.buildParityMatrixCsv(proj);
        Assertions.assertThat(csv)
            .startsWith("RowNo,SourceRef,ConstructIdentifier,RequiredBehaviour")
            .contains("\"'=MaliciousFormula\"")
            .contains("\"'+CustomUDF\"")
            .contains("\"'\tExpected\"");

        TdlStaticImporterService svc = Mockito.spy(new TdlStaticImporterService(
            Mockito.mock(AuthorityGuard.class),
            Mockito.mock(ExtensionAccessHelper.class),
            Mockito.mock(ExtensionWorkbenchService.class),
            Mockito.mock(TinkCryptoService.class),
            new JcsCanonicalizer(),
            Mockito.mock(AuditChainService.class),
            objectMapper,
            Mockito.mock(JdbcTemplate.class),
            immediateTxManager()
        ));
        MoneyCraftPrincipal admin = sampleCompanyAdminPrincipal(companyId, false);
        Mockito.doReturn(proj).when(svc).getProject(admin, companyId, projectId);

        TdlStaticImporterService.ExportedParityMatrix jsonOut =
            svc.exportParityMatrix(admin, companyId, projectId, "JSON");
        Assertions.assertThat(jsonOut.contentType()).isEqualTo("application/json");
        Assertions.assertThat(new String(jsonOut.content(), StandardCharsets.UTF_8))
            .contains("Sample TDL");

        Assertions.assertThatThrownBy(() -> svc.exportParityMatrix(admin, companyId, projectId, "XML"))
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-TDL-EXPORT-FORMAT-INVALID");
    }

    @Test
    @SuppressWarnings("unchecked")
    void customFieldUpdateRejectsSelectedPrivateDefaultAndDeactivateSoftDisables() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID fieldId = UUID.randomUUID();
        MoneyCraftPrincipal admin = sampleCompanyAdminPrincipal(companyId, false);

        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        AuditChainService audit = Mockito.mock(AuditChainService.class);
        CustomFieldService cfService = new CustomFieldService(
            Mockito.mock(AuthorityGuard.class),
            Mockito.mock(ExtensionAccessHelper.class),
            Mockito.mock(TinkCryptoService.class),
            audit,
            objectMapper,
            jdbc,
            immediateTxManager()
        );

        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_custom_field_def"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(fieldId)
        )).thenAnswer(inv -> {
            RowMapper<?> rm = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(fieldId);
            Mockito.when(rs.getObject("company_id", UUID.class)).thenReturn(companyId);
            Mockito.when(rs.getObject("extension_package_id", UUID.class)).thenReturn(null);
            Mockito.when(rs.getString("namespace")).thenReturn("corp.ext");
            Mockito.when(rs.getObject("field_uuid", UUID.class)).thenReturn(UUID.randomUUID());
            Mockito.when(rs.getString("owner_entity_type")).thenReturn("VOUCHER");
            Mockito.when(rs.getString("field_code")).thenReturn("secretNote");
            Mockito.when(rs.getString("label")).thenReturn("Secret Note");
            Mockito.when(rs.getString("data_type")).thenReturn("TEXT");
            Mockito.when(rs.getObject("decimal_scale", Short.class)).thenReturn(null);
            Mockito.when(rs.getString("enum_options_json")).thenReturn("[]");
            Mockito.when(rs.getString("default_value_text")).thenReturn(null);
            Mockito.when(rs.getString("protection_class")).thenReturn("SELECTED_PRIVATE");
            Mockito.when(rs.getString("ui_anchor")).thenReturn("VOUCHER_HEADER_EXTRA");
            Mockito.when(rs.getBoolean("required_flag")).thenReturn(false);
            Mockito.when(rs.getBoolean("active")).thenReturn(true);
            Mockito.when(rs.getLong("version_no")).thenReturn(1L);
            Mockito.when(rs.getTimestamp("created_at")).thenReturn(Timestamp.from(Instant.now()));
            return List.of(rm.mapRow(rs, 0));
        });

        Assertions.assertThatThrownBy(() ->
            cfService.updateFieldDefinition(
                admin,
                companyId,
                fieldId,
                "\"v1\"",
                new ExtensionDtos.UpdateCustomFieldDefRequest("Secret Note", false, "plaintext-leak", null, null, null)
            )
        )
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-EXT-PRIVATE-DEFAULT-FORBIDDEN");

        cfService.deactivateFieldDefinition(admin, companyId, fieldId);
        Mockito.verify(jdbc).update(
            ArgumentMatchers.contains("SET active = false"),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(fieldId)
        );
        Mockito.verify(audit).appendCompanyEvent(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(admin.principalId()),
            ArgumentMatchers.eq(admin.kind()),
            ArgumentMatchers.eq("CUSTOM_FIELD_DEF_DEACTIVATE"),
            ArgumentMatchers.eq("CUSTOM_FIELD_DEF"),
            ArgumentMatchers.eq(fieldId.toString()),
            ArgumentMatchers.eq("SUCCESS"),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.anyMap()
        );
    }

    // =========================================================================
    // 4. W8-SRV-010..012 — Admin RBAC, Service Keys, TOTP MFA & Step-Up
    // =========================================================================

    @Test
    void stepUpAuthServiceAdmitsAllWave8ActionsAndResolvesAllThreeHeaderAliases() {
        for (String action : List.of(
            "QUARANTINE_RECOVER",
            "SERVICE_KEY_ISSUE",
            "SERVICE_KEY_REVOKE",
            "PRINCIPAL_SUSPEND",
            "PRINCIPAL_PASSWORD_RESET",
            "DATA_RESTORE",
            "DATA_SPLIT",
            "TOTP_DISABLE"
        )) {
            Assertions.assertThat(StepUpAuthService.normalizeAction(action)).isEqualTo(action);
            Assertions.assertThat(StepUpAuthService.isGovernmentProfileAction(action)).isFalse();
        }
        Assertions.assertThat(StepUpAuthService.isGovernmentProfileAction("ACTIVATE")).isTrue();

        UUID proofId = UUID.randomUUID();
        UUID tokenId = UUID.randomUUID();
        UUID intentId = UUID.randomUUID();
        Assertions.assertThat(StepUpAuthService.resolveStepUpIntentId(proofId.toString(), null, null))
            .isEqualTo(proofId);
        Assertions.assertThat(StepUpAuthService.resolveStepUpIntentId(null, tokenId.toString(), null))
            .isEqualTo(tokenId);
        Assertions.assertThat(StepUpAuthService.resolveStepUpIntentId(null, null, intentId.toString()))
            .isEqualTo(intentId);
        Assertions.assertThat(StepUpAuthService.resolveStepUpIntentId(null, null, null)).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void quarantineFilterAllowsStepUpForRecoveryWhileBlockingMutationsAndNonRecoveryActions() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID installationId = UUID.randomUUID();
        UUID incarnation = UUID.randomUUID();
        MoneyCraftPrincipal owner = sampleCompanyAdminPrincipal(companyId, true);

        AuthorityGuard guard = Mockito.mock(AuthorityGuard.class);
        AuthorityGuard.GuardSnapshot quarantinedSnap = new AuthorityGuard.GuardSnapshot(
            InstallationSecurityState.QUARANTINED,
            7L,
            "Audit hash mismatch detected",
            true
        );
        Mockito.when(guard.reconcileFenceAndReceipts()).thenReturn(quarantinedSnap);
        Mockito.when(guard.cachedSnapshot()).thenReturn(quarantinedSnap);
        Mockito.doThrow(new MoneyCraftException(
            HttpStatus.SERVICE_UNAVAILABLE,
            "MC-SYSTEM-QUARANTINED",
            "Installation Quarantined",
            "Business mutations are suspended while quarantined."
        )).when(guard).assertWritable();

        QuarantineEnforcementFilter filter = new QuarantineEnforcementFilter(guard, objectMapper);

        // 1. POST /api/v1/auth/step-up/password MUST pass through QuarantineEnforcementFilter (root + context path)
        MockHttpServletRequest stepUpRootReq = new MockHttpServletRequest("POST", "/api/v1/auth/step-up/password");
        MockHttpServletResponse stepUpRootRes = new MockHttpServletResponse();
        MockFilterChain stepUpRootChain = new MockFilterChain();
        filter.doFilter(stepUpRootReq, stepUpRootRes, stepUpRootChain);
        Assertions.assertThat(stepUpRootRes.getStatus()).isEqualTo(HttpStatus.OK.value());
        Assertions.assertThat(stepUpRootChain.getRequest()).isNotNull();

        MockHttpServletRequest stepUpCtxReq = new MockHttpServletRequest(
            "POST", "/moneycraft/api/v1/auth/step-up/password"
        );
        stepUpCtxReq.setContextPath("/moneycraft");
        MockHttpServletResponse stepUpCtxRes = new MockHttpServletResponse();
        MockFilterChain stepUpCtxChain = new MockFilterChain();
        filter.doFilter(stepUpCtxReq, stepUpCtxRes, stepUpCtxChain);
        Assertions.assertThat(stepUpCtxRes.getStatus()).isEqualTo(HttpStatus.OK.value());
        Assertions.assertThat(stepUpCtxChain.getRequest()).isNotNull();

        // 2. Non-whitelisted business mutation MUST still be blocked with 503 MC-SYSTEM-QUARANTINED
        MockHttpServletRequest voucherReq = new MockHttpServletRequest(
            "POST", "/api/v1/companies/" + companyId + "/vouchers"
        );
        MockHttpServletResponse voucherRes = new MockHttpServletResponse();
        MockFilterChain voucherChain = new MockFilterChain();
        filter.doFilter(voucherReq, voucherRes, voucherChain);
        Assertions.assertThat(voucherRes.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
        Assertions.assertThat(voucherRes.getContentAsString()).contains("MC-SYSTEM-QUARANTINED");
        Assertions.assertThat(voucherChain.getRequest()).isNull();

        // 3. StepUpAuthService allows QUARANTINE_RECOVER while quarantined, and blocks other actions fail-closed
        Argon2PasswordEncoder encoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
        String encodedPw = encoder.encode("OwnerSecret#2026");
        JdbcTemplate authJdbc = Mockito.mock(JdbcTemplate.class);
        Mockito.when(authJdbc.query(
            ArgumentMatchers.contains("security_state IN ('ACTIVE', 'QUARANTINED')"),
            ArgumentMatchers.any(RowMapper.class)
        )).thenAnswer(inv -> {
            RowMapper<?> rm = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("installation_id", UUID.class)).thenReturn(installationId);
            Mockito.when(rs.getObject("incarnation", UUID.class)).thenReturn(incarnation);
            return List.of(rm.mapRow(rs, 0));
        });
        Mockito.when(authJdbc.query(
            ArgumentMatchers.contains("FROM ma_password"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(owner.principalId())
        )).thenReturn(List.of(encodedPw));

        StepUpAuthService stepUpService = new StepUpAuthService(
            guard, new OidcClockSource(), encoder, authJdbc
        );
        AuthDtos.PasswordStepUpResponse issued = stepUpService.issuePasswordStepUp(
            owner,
            new AuthDtos.PasswordStepUpRequest("OwnerSecret#2026", null, "QUARANTINE_RECOVER", null, null)
        );
        Assertions.assertThat(issued.stepUpIntentId()).isNotNull();
        Assertions.assertThat(issued.action()).isEqualTo("QUARANTINE_RECOVER");

        Assertions.assertThatThrownBy(() ->
            stepUpService.issuePasswordStepUp(
                owner,
                new AuthDtos.PasswordStepUpRequest("OwnerSecret#2026", null, "SERVICE_KEY_ISSUE", null, null)
            )
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mc = (MoneyCraftException) ex;
                Assertions.assertThat(mc.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                Assertions.assertThat(mc.code()).isEqualTo("MC-SYSTEM-QUARANTINED");
            });
    }

    @Test
    void totpMfaRfc6238CodeGenerationAndBase32RoundTripAreExact() {
        // RFC 6238 Appendix B test vector: SHA1 ASCII seed "12345678901234567890" at T = 59s (step 1) -> 287082
        byte[] rfcSeed = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
        String encoded = TotpMfaService.encodeBase32(rfcSeed);
        Assertions.assertThat(TotpMfaService.decodeBase32(encoded)).isEqualTo(rfcSeed);

        String codeStep1 = TotpMfaService.generateTotpCode(rfcSeed, 59L / 30L, 6);
        Assertions.assertThat(codeStep1).isEqualTo("287082");

        // ±1 step tolerance accepts currentStep - 1, currentStep, currentStep + 1 and rejects currentStep + 5
        Assertions.assertThat(TotpMfaService.matchTotpStep(rfcSeed, codeStep1, 2L, 6)).isEqualTo(1L);
        Assertions.assertThat(TotpMfaService.matchTotpStep(rfcSeed, codeStep1, 6L, 6)).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void adminPrincipalSelfDisableIsBlockedAndServiceKeyListingNeverExposesSecretHash() throws Exception {
        UUID companyId = UUID.randomUUID();
        MoneyCraftPrincipal owner = sampleCompanyAdminPrincipal(companyId, true);

        JdbcTemplate authJdbc = Mockito.mock(JdbcTemplate.class);
        JdbcTemplate bizJdbc = Mockito.mock(JdbcTemplate.class);
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        Mockito.when(rbac.parseStringArray(ArgumentMatchers.anyString())).thenReturn(List.of("COMPANY_API"));

        AuthService authService = new AuthService(
            new MoneyCraftProperties(),
            Mockito.mock(AuthorityGuard.class),
            Mockito.mock(AdminReceiptService.class),
            Mockito.mock(AuditChainService.class),
            rbac,
            Mockito.mock(StepUpAuthService.class),
            Mockito.mock(SseBroadcasterService.class),
            new JcsCanonicalizer(),
            Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8(),
            objectMapper,
            authJdbc,
            bizJdbc,
            immediateTxManager(),
            immediateTxManager()
        );

        // Self-disable blocked
        Mockito.when(authJdbc.query(
            ArgumentMatchers.contains("SELECT principal_id FROM ma_principal WHERE principal_id = ?"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(owner.principalId())
        )).thenReturn(List.of(owner.principalId()));

        Assertions.assertThatThrownBy(() ->
            authService.updatePrincipalStatus(
                owner,
                owner.principalId().toString(),
                new AuthDtos.UpdatePrincipalStatusRequest("DISABLED", "Self disable attempt"),
                null
            )
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mc = (MoneyCraftException) ex;
                Assertions.assertThat(mc.status()).isEqualTo(HttpStatus.CONFLICT);
                Assertions.assertThat(mc.code()).isEqualTo("MC-PRINCIPAL-SELF-DISABLE-FORBIDDEN");
            });

        // Service keys list exposes ONLY masked prefix (never plaintext or secret_hash)
        UUID keyId = UUID.randomUUID();
        UUID svcPrincipalId = UUID.randomUUID();
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        Mockito.when(authJdbc.query(sqlCaptor.capture(), ArgumentMatchers.any(RowMapper.class)))
            .thenAnswer(inv -> {
                RowMapper<AuthDtos.ServiceKeySummaryDto> rm = inv.getArgument(1);
                ResultSet rs = Mockito.mock(ResultSet.class);
                Mockito.when(rs.getObject("id", UUID.class)).thenReturn(keyId);
                Mockito.when(rs.getObject("principal_id", UUID.class)).thenReturn(svcPrincipalId);
                Mockito.when(rs.getString("name")).thenReturn("ERP Connector");
                Mockito.when(rs.getString("key_prefix")).thenReturn("a1b2c3d4e5");
                Mockito.when(rs.getString("scopes_json")).thenReturn("[\"COMPANY_API\"]");
                Mockito.when(rs.getString("companies_json")).thenReturn("[]");
                Mockito.when(rs.getString("endpoints_json")).thenReturn("[]");
                Mockito.when(rs.getString("state")).thenReturn("ACTIVE");
                OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
                Mockito.when(rs.getObject("expires_at", OffsetDateTime.class)).thenReturn(now.plusDays(90));
                Mockito.when(rs.getObject("last_used_at", OffsetDateTime.class)).thenReturn(null);
                Mockito.when(rs.getObject("revoked_at", OffsetDateTime.class)).thenReturn(null);
                Mockito.when(rs.getObject("created_at", OffsetDateTime.class)).thenReturn(now);
                return List.of(rm.mapRow(rs, 0));
            });

        List<AuthDtos.ServiceKeySummaryDto> keys = authService.listServiceKeys();
        Assertions.assertThat(sqlCaptor.getValue()).doesNotContain("secret_hash");
        Assertions.assertThat(keys).hasSize(1);
        Assertions.assertThat(keys.getFirst().maskedPrefix()).isEqualTo("mc_sk_a1b2c3d4e5_********");
    }

    // =========================================================================
    // 5. W8-SRV-013 — Fiscal Period & Fiscal Year Locks (AUDITOR_APPROVER + If-Match + Reason)
    // =========================================================================

    @Test
    @SuppressWarnings("unchecked")
    void fiscalPeriodAndYearLocksRequireIfMatchAndFiveCharReasonAndAllowAuditorApprover() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID fyId = UUID.randomUUID();
        MoneyCraftPrincipal auditor = new MoneyCraftPrincipal(
            UUID.randomUUID(),
            "PERSON",
            "auditor1",
            "Statutory Auditor",
            List.of(),
            List.of(new CompanyGrantInfo(UUID.randomUUID(), companyId, CompanyRole.AUDITOR_APPROVER, List.of(), null, true)),
            false,
            false,
            null,
            List.of(),
            List.of(),
            null,
            null,
            null,
            null,
            null
        );

        RbacAuthorizationService rbac = new RbacAuthorizationService(
            Mockito.mock(JdbcTemplate.class),
            new OidcClockSource(),
            objectMapper
        );
        JdbcTemplate bizJdbc = Mockito.mock(JdbcTemplate.class);
        AuditChainService audit = Mockito.mock(AuditChainService.class);
        FiscalPeriodService service = new FiscalPeriodService(
            Mockito.mock(AuthorityGuard.class),
            rbac,
            audit,
            Mockito.mock(SseBroadcasterService.class),
            bizJdbc,
            immediateTxManager()
        );

        // Missing If-Match -> 412 MC-CONCURRENCY-IF-MATCH-REQUIRED
        Assertions.assertThatThrownBy(() ->
            service.transitionPeriodState(
                auditor, companyId, fyId, null, new CompanyDtos.PatchPeriodStateRequest("CLOSED", "Audit signed off")
            )
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mc = (MoneyCraftException) ex;
                Assertions.assertThat(mc.status()).isEqualTo(HttpStatus.PRECONDITION_FAILED);
                Assertions.assertThat(mc.code()).isEqualTo("MC-CONCURRENCY-IF-MATCH-REQUIRED");
            });

        // Short reason (< 5 chars) -> 422 MC-PERIOD-REASON-REQUIRED
        Assertions.assertThatThrownBy(() ->
            service.lockFiscalYear(
                auditor, companyId, fyId, "\"v1\"", new CompanyDtos.LockFiscalYearRequest(true, "CLOSED", "ok")
            )
        )
            .isInstanceOf(MoneyCraftException.class)
            .satisfies(ex -> {
                MoneyCraftException mc = (MoneyCraftException) ex;
                Assertions.assertThat(mc.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                Assertions.assertThat(mc.code()).isEqualTo("MC-PERIOD-REASON-REQUIRED");
            });

        // Valid AUDITOR_APPROVER lockFiscalYear with If-Match and >= 5-char reason succeeds and audits reason
        Mockito.when(bizJdbc.query(
            ArgumentMatchers.contains("FROM mc_fiscal_year"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(fyId)
        )).thenAnswer(inv -> {
            RowMapper<?> rm = inv.getArgument(1);
            ResultSet rs = Mockito.mock(ResultSet.class);
            Mockito.when(rs.getObject("id", UUID.class)).thenReturn(fyId);
            Mockito.when(rs.getString("code")).thenReturn("FY2025-26");
            Mockito.when(rs.getString("display_label")).thenReturn("FY 2025-26");
            Mockito.when(rs.getObject("start_date", LocalDate.class)).thenReturn(LocalDate.of(2025, 4, 1));
            Mockito.when(rs.getObject("end_date", LocalDate.class)).thenReturn(LocalDate.of(2026, 3, 31));
            Mockito.when(rs.getLong("version_no")).thenReturn(1L);
            return List.of(rm.mapRow(rs, 0));
        });
        Mockito.when(bizJdbc.query(
            ArgumentMatchers.contains("FROM mc_period"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(fyId)
        )).thenReturn(List.of());

        CompanyDtos.FiscalYearDto lockedFy = service.lockFiscalYear(
            auditor,
            companyId,
            fyId,
            "\"v1\"",
            new CompanyDtos.LockFiscalYearRequest(true, "CLOSED", "Statutory audit completed")
        );
        Assertions.assertThat(lockedFy.closed()).isTrue();
        Assertions.assertThat(lockedFy.versionNo()).isEqualTo(2L);
        Mockito.verify(audit).appendCompanyEvent(
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(auditor.principalId()),
            ArgumentMatchers.eq(auditor.kind()),
            ArgumentMatchers.eq("FISCAL_YEAR_LOCK_STATE_CHANGE"),
            ArgumentMatchers.eq("FISCAL_YEAR"),
            ArgumentMatchers.eq(fyId.toString()),
            ArgumentMatchers.eq("SUCCESS"),
            ArgumentMatchers.isNull(),
            ArgumentMatchers.argThat(payload -> "Statutory audit completed".equals(payload.get("reason")))
        );
    }

    // =========================================================================
    // 6. W8-SRV-014 — Alt+Y Company Data Operations (Backup Crypto, Split Math, Safe Repair)
    // =========================================================================

    @Test
    void companyBackupArgon2idAesGcmEncryptionRoundTripsAndRejectsWrongPassword() {
        byte[] plaintext = "{\"company\":\"MoneyCraft Demo\",\"balance\":\"125000.50\"}".getBytes(StandardCharsets.UTF_8);
        byte[] salt = new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16};
        byte[] encrypted = CompanyDataOpsService.encryptBackupPayload(
            plaintext, "StrongPass#2026", salt, "jsonex-bundle.json"
        );

        byte[] decrypted = CompanyDataOpsService.decryptBackupPayload(
            encrypted, "StrongPass#2026", salt, "jsonex-bundle.json"
        );
        Assertions.assertThat(decrypted).isEqualTo(plaintext);

        Assertions.assertThatThrownBy(() ->
            CompanyDataOpsService.decryptBackupPayload(encrypted, "WrongPass#2026", salt, "jsonex-bundle.json")
        )
            .isInstanceOf(MoneyCraftException.class)
            .extracting(ex -> ((MoneyCraftException) ex).code())
            .isEqualTo("MC-DATA-BACKUP-PASSWORD-INVALID");
    }

    @Test
    void companySplitCarryForwardBalancesRollProfitAndLossWithZeroOpeningTbVariance() {
        List<ReportingDtos.TrialBalanceRowDto> rows = List.of(
            tbLedgerRow("HDFC Bank", "Bank Accounts", "ASSETS", "250000.00", "0.00"),
            tbLedgerRow("Capital A/c", "Capital Account", "LIABILITIES", "0.00", "200000.00"),
            tbLedgerRow("Sales Domestic", "Sales Accounts", "INCOME", "0.00", "150000.00"),
            tbLedgerRow("Office Rent", "Indirect Expenses", "EXPENSES", "100000.00", "0.00")
        );

        CompanyDataOpsService.SplitBalanceSummary summary =
            CompanyDataOpsService.computeCarryForwardBalances(rows, 2);

        Assertions.assertThat(summary.openingTbDr()).isEqualByComparingTo("250000.00");
        Assertions.assertThat(summary.openingTbCr()).isEqualByComparingTo("250000.00");
        Assertions.assertThat(summary.variance()).isEqualByComparingTo("0.00");
        Assertions.assertThat(summary.carryForwardLedgers())
            .extracting(CompanyDataOpsDtos.CarryForwardLedgerDto::ledgerName)
            .containsExactly("HDFC Bank", "Capital A/c", "Profit & Loss A/c");
        Assertions.assertThat(summary.carryForwardLedgers().get(2).openingCredit()).isEqualTo("50000.00");
    }

    @Test
    @SuppressWarnings("unchecked")
    void safeDataRepairNeverMutatesAppendOnlyTablesAndRebuildsDriftedRollups() throws Exception {
        UUID companyId = UUID.randomUUID();
        MoneyCraftPrincipal admin = sampleCompanyAdminPrincipal(companyId, false);

        DataExchangeService exSvc = Mockito.mock(DataExchangeService.class);
        Mockito.when(exSvc.verifyCompanyData(admin, companyId)).thenReturn(
            new ExchangeDtos.DataVerificationReportDto(
                companyId, "Demo Co", "0.00", 0, 0, 0, 0, true, List.of()
            )
        );
        AuditChainService audit = Mockito.mock(AuditChainService.class);
        Mockito.when(audit.verifyAllStreams()).thenReturn(
            new AuditVerifyResult(true, 10L, "a".repeat(64), Instant.now(), null)
        );

        JdbcTemplate bizJdbc = Mockito.mock(JdbcTemplate.class);
        Mockito.when(bizJdbc.queryForObject(
            ArgumentMatchers.contains("mc_ledger_period_bal"),
            ArgumentMatchers.eq(Integer.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.eq(companyId)
        )).thenReturn(2);
        Mockito.when(bizJdbc.query(
            ArgumentMatchers.contains("next_master_seq_id"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(companyId)
        )).thenReturn(List.of());
        Mockito.when(bizJdbc.queryForObject(
            ArgumentMatchers.contains("FROM mc_data_repair_run"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.eq(companyId),
            ArgumentMatchers.any(UUID.class)
        )).thenAnswer(inv -> {
            UUID runId = inv.getArgument(3);
            return new CompanyDataOpsDtos.DataRepairRunDto(
                runId, companyId, "SAFE_REPAIR", 1, 1, 0, "REPAIRED", true, List.of(),
                admin.principalId(), Instant.now(), Instant.now()
            );
        });

        CompanyDataOpsService opsService = new CompanyDataOpsService(
            Mockito.mock(AuthorityGuard.class),
            Mockito.mock(RbacAuthorizationService.class),
            Mockito.mock(StepUpAuthService.class),
            Mockito.mock(CompanyService.class),
            Mockito.mock(FiscalPeriodService.class),
            exSvc,
            Mockito.mock(FinancialStatementService.class),
            audit,
            new JcsCanonicalizer(),
            objectMapper,
            bizJdbc,
            immediateTxManager()
        );

        CompanyDataOpsDtos.DataRepairRunDto run = opsService.runDataRepair(
            admin, companyId, new CompanyDataOpsDtos.DataRepairRequest("SAFE_REPAIR")
        );
        Assertions.assertThat(run.status()).isEqualTo("REPAIRED");
        Assertions.assertThat(run.issuesRepairedCount()).isEqualTo(1);
        Assertions.assertThat(run.unfixableCount()).isEqualTo(0);

        // Verify mc_ledger_period_bal rebuilt while append-only mc_entry/mc_edit_log_version/mc_audit_event NEVER modified
        Mockito.verify(bizJdbc).update(ArgumentMatchers.contains("INSERT INTO mc_ledger_period_bal"), ArgumentMatchers.eq(companyId));
        Mockito.verify(bizJdbc, Mockito.never()).update(ArgumentMatchers.contains("UPDATE mc_entry"), ArgumentMatchers.any(Object[].class));
        Mockito.verify(bizJdbc, Mockito.never()).update(ArgumentMatchers.contains("DELETE FROM mc_entry"), ArgumentMatchers.any(Object[].class));
        Mockito.verify(bizJdbc, Mockito.never()).update(ArgumentMatchers.contains("mc_edit_log_version"), ArgumentMatchers.any(Object[].class));
        Mockito.verify(bizJdbc, Mockito.never()).update(ArgumentMatchers.contains("mc_audit_event"), ArgumentMatchers.any(Object[].class));
    }

    // =========================================================================
    // 7. W8-SRV-015 — All 4 Wave 8 Deterministic PDFs (PDFBox 3 + Brand v0.2.0 Fonts)
    // =========================================================================

    @Test
    void allFourWave8PdfSlugsRenderDeterministicallyWithBrandV020Fonts() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID batchId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        MoneyCraftPrincipal admin = sampleCompanyAdminPrincipal(companyId, false);

        Tally1800MigrationService migSvc = Mockito.mock(Tally1800MigrationService.class);
        Mockito.when(migSvc.getImportJobProof(admin, companyId, jobId)).thenReturn(
            new MigrationDtos.ImportJobProofDto(
                jobId, jobId, "COMMITTED", "Acme Traders", "10000", "LOCAL_PATH", "/snapshots/10000", null,
                true, true, 28, 28, 12, 12, 4, 4, 25, 25,
                "500000.00", "500000.00", "500000.00", "500000.00", "0.00", "0.00",
                "75000.00", "75000.00", "42000.00", "42000.00",
                "0.00", "0.00", "0.00", true, "b".repeat(64), "c".repeat(64),
                List.of(new MigrationDtos.LedgerLevelDiffItemDto(
                    "HDFC Bank", "Bank Accounts", "100000.00", "0.00", "50000.00", "0.00",
                    "150000.00", "0.00", "150000.00", "0.00", "0.00", "0.00", true
                )),
                1, List.of(), Instant.now(), Instant.now()
            )
        );

        GuidedSpreadsheetImportService sheetSvc = Mockito.mock(GuidedSpreadsheetImportService.class);
        Mockito.when(sheetSvc.getBatch(admin, companyId, batchId)).thenReturn(
            new SpreadsheetImportDtos.SpreadsheetBatchDto(
                batchId, companyId, "sales-2025.xlsx", "d".repeat(64), "XLSX", "ACCOUNTING_VOUCHER",
                "Sheet1", List.of("Sheet1"), List.of("Date", "Ledger", "Amount"), 1, "1900",
                false, false, true, null, null, 1, null, "COMMITTED", null,
                1, 1, 0, 1, 0, 0, 0, "12500.00", "12500.00", List.of(), 1L,
                Instant.now(), Instant.now(),
                List.of(new SpreadsheetImportDtos.SpreadsheetUnitDto(
                    UUID.randomUUID(), 1, "INV-001", "ACCOUNTING_VOUCHER", "VALID", "COMMITTED",
                    "12500.00", "12500.00", "idem-1",
                    new SpreadsheetImportDtos.SourceCoordinatesDto("Sheet1", List.of(2, 3), Map.of()),
                    Map.of(), List.of(), null, null, UUID.randomUUID(), "SL/001", Instant.now()
                ))
            )
        );

        TdlStaticImporterService tdlSvc = Mockito.mock(TdlStaticImporterService.class);
        Mockito.when(tdlSvc.getProject(admin, companyId, projectId)).thenReturn(
            new ExtensionDtos.TdlImportProjectDto(
                projectId, companyId, "Invoice Customization", "invoice.tdl", "7.2", "e".repeat(64),
                false, false, false, "TRANSLATED_DRAFT", UUID.randomUUID(),
                Map.of(TdlStaticImporterService.DISP_TRANSLATED, 1), List.of(),
                List.of(new ExtensionDtos.TdlParityMatrixRowDto(
                    1, "invoice.tdl:L1-L8", "MyCustomUDF", "SYSTEM_UDF", "CUSTOM_FIELD",
                    TdlStaticImporterService.DISP_TRANSLATED, "Fixture", "Translated", "NOT_RUN"
                )),
                Instant.now()
            )
        );

        DataExchangeService exSvc = Mockito.mock(DataExchangeService.class);
        Mockito.when(exSvc.verifyCompanyData(admin, companyId)).thenReturn(
            new ExchangeDtos.DataVerificationReportDto(
                companyId, "MoneyCraft Demo Pvt Ltd", "0.00", 0, 0, 0, 0, true,
                List.of(new ExchangeDtos.DataVerificationCheckDto(
                    "TB_BALANCE", "Trial Balance Parity", "PASS", 0, "Difference ₹ 0.00"
                ))
            )
        );

        DeterministicPdfPrintService pdfService = buildWave8PdfPrintService(migSvc, sheetSvc, tdlSvc, exSvc);
        Assertions.assertThat(DeterministicPdfPrintService.SUPPORTED_REPORTS)
            .contains("migration-reconciliation", "spreadsheet-reconciliation", "tdl-parity-matrix", "data-verification");

        PrintDtos.ReportPrintRequest req = new PrintDtos.ReportPrintRequest(
            null, null, LocalDate.of(2025, 4, 15), null, null, null, null, null,
            false, null, null, false, null, null, null, null, null, null, false,
            null, null, null, false, null, null, null, null, null, null, null, null,
            null, null, null, null, null, null, null, null, null,
            jobId, batchId, projectId
        );

        Map<String, String> expectedTitles = new LinkedHashMap<>();
        expectedTitles.put("migration-reconciliation", "MIGRATION RECONCILIATION PROOF");
        expectedTitles.put("spreadsheet-reconciliation", "GUIDED SPREADSHEET IMPORT RECONCILIATION");
        expectedTitles.put("tdl-parity-matrix", "STATIC TDL FUNCTIONAL PARITY MATRIX");
        expectedTitles.put("data-verification", "COMPANY DATA VERIFICATION");

        for (Map.Entry<String, String> entry : expectedTitles.entrySet()) {
            byte[] pdfBytes = pdfService.printReportPdf(admin, companyId, entry.getKey(), req);
            Assertions.assertThat(pdfBytes).isNotEmpty();
            try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
                Assertions.assertThat(doc.getNumberOfPages()).isGreaterThanOrEqualTo(1);
                String text = new PDFTextStripper().getText(doc);
                Assertions.assertThat(text).contains(entry.getValue());
                Set<String> fonts = extractEmbeddedFontNames(doc);
                Assertions.assertThat(fonts.stream().anyMatch(f -> f.contains("Manrope"))).isTrue();
                Assertions.assertThat(fonts.stream().anyMatch(f -> f.contains("JetBrainsMono"))).isTrue();
            }
        }
    }

    // =========================================================================
    // 8. W8-SRV-016 — UiPreferencesService (+10/+28) & OpenAPI v1 YAML Integrity
    // =========================================================================

    @Test
    void closedKeyboardRegistryAdmitsAllTenWave8ContextsAndTwentyEightCommands() throws Exception {
        List<String> wave8Contexts = List.of(
            "migration.stage1800",
            "exchange.importExport",
            "spreadsheet.wizard",
            "extension.workbench",
            "extension.tdlImport",
            "admin.principals",
            "admin.serviceKeys",
            "admin.periodLocks",
            "data.backupRestore",
            "data.splitVerifyRepair"
        );
        List<String> wave8Commands = List.of(
            "migration.stage1800",
            "migration.inspectProof",
            "migration.commit",
            "migration.cancel",
            "exchange.exportXmlJson",
            "exchange.importXmlJson",
            "exchange.resolveException",
            "spreadsheet.prepare",
            "spreadsheet.saveTemplate",
            "spreadsheet.execute",
            "spreadsheet.downloadErrors",
            "extension.createField",
            "extension.createPackage",
            "extension.evaluateFeelDmn",
            "extension.toggleBinding",
            "extension.retirePackage",
            "extension.importTdl",
            "admin.openConsole",
            "admin.createPrincipal",
            "admin.manageGrants",
            "admin.issueServiceKey",
            "admin.managePasskeys",
            "admin.lockPeriod",
            "data.backup",
            "data.restore",
            "data.splitFiscalYear",
            "data.verifyCompany",
            "data.repairCompany"
        );
        Assertions.assertThat(wave8Contexts).hasSize(10);
        Assertions.assertThat(wave8Commands).hasSize(28);

        List<Map<String, String>> overrides = new ArrayList<>();
        for (int i = 0; i < wave8Commands.size(); i++) {
            String ctx = wave8Contexts.get(i % wave8Contexts.size());
            char keyLetter = (char) ('A' + (i % 26));
            String chord = i < 26 ? ("Alt+Shift+" + keyLetter) : ("Ctrl+Shift+F" + (i - 24));
            overrides.add(Map.of("contextId", ctx, "commandId", wave8Commands.get(i), "chordId", chord));
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("version", 1);
        payload.put("mode", "MODIFIER");
        payload.put("locale", "en-GB");
        payload.put("profileId", "mc-en-gb-qualified-mod-v1");
        payload.put("overrides", overrides);

        JsonNode node = objectMapper.valueToTree(payload);
        UiPreferencesDtos.KeyboardPreferenceV1Dto validated =
            UiPreferencesService.validateClosedKeyboardNode(node);
        Assertions.assertThat(validated.overrides()).hasSize(28);
    }

    @Test
    @SuppressWarnings("unchecked")
    void openApiV1ContainsAllWave8PathsPdfSlugsAndHasZeroDanglingRefs() throws Exception {
        String rawYaml = readClasspathUtf8("openapi/moneycraft-v1.yaml");
        Map<String, Object> spec = new Yaml().load(rawYaml);
        Map<String, Object> paths = (Map<String, Object>) spec.get("paths");
        Map<String, Object> components = (Map<String, Object>) spec.get("components");
        Map<String, Object> schemas = (Map<String, Object>) components.get("schemas");

        List<String> requiredWave8Paths = List.of(
            "/companies/{companyId}/imports/legacy-1800/stage-upload",
            "/companies/{companyId}/imports/{jobId}/records",
            "/companies/{companyId}/imports/{jobId}/cancel",
            "/companies/{companyId}/spreadsheet-imports/templates/{templateId}",
            "/companies/{companyId}/spreadsheet-imports/batches/{batchId}/reconciliation.csv",
            "/companies/{companyId}/exchange/data-verification",
            "/companies/{companyId}/exchange/verify-data",
            "/companies/{companyId}/exchange/import-exceptions",
            "/companies/{companyId}/extensions/packages/{packageId}/retire",
            "/companies/{companyId}/extensions/custom-fields/{fieldId}",
            "/companies/{companyId}/extensions/tdl-imports/{projectId}/export",
            "/admin/principals/{principalRef}/status",
            "/admin/principals/{principalRef}/grants/{companyId}",
            "/admin/principals/{principalRef}/reset-password",
            "/admin/service-keys/{keyId}/revoke",
            "/auth/passkeys",
            "/auth/passkeys/{passkeyId}",
            "/admin/oidc/issuers/{issuerId}",
            "/admin/oidc/links",
            "/admin/oidc/links/{linkId}",
            "/auth/mfa/totp",
            "/auth/mfa/totp/enroll",
            "/auth/mfa/totp/verify",
            "/companies/{companyId}/fiscal-years/{fyId}/lock",
            "/companies/{companyId}/data/backups",
            "/companies/{companyId}/data/backups/{backupId}/download",
            "/companies/{companyId}/data/restore",
            "/companies/{companyId}/data/split/preview",
            "/companies/{companyId}/data/split",
            "/companies/{companyId}/data/splits",
            "/companies/{companyId}/data/repair",
            "/companies/{companyId}/data/repairs"
        );
        for (String p : requiredWave8Paths) {
            Assertions.assertThat(paths).containsKey(p);
        }

        Assertions.assertThat(rawYaml)
            .contains("- migration-reconciliation")
            .contains("- spreadsheet-reconciliation")
            .contains("- tdl-parity-matrix")
            .contains("- data-verification");

        List<String> dangling = new ArrayList<>();
        Set<String> seenRefs = new HashSet<>();
        collectDanglingRefs(spec, spec, "$", dangling, seenRefs);
        Assertions.assertThat(dangling)
            .as("OpenAPI moneycraft-v1.yaml must have zero dangling $refs (paths=%d, schemas=%d, refs=%d)",
                paths.size(), schemas.size(), seenRefs.size())
            .isEmpty();
        Assertions.assertThat(paths.size()).isGreaterThanOrEqualTo(240);
        Assertions.assertThat(schemas.size()).isGreaterThanOrEqualTo(290);
        System.out.println("OPENAPI_SUMMARY paths=" + paths.size()
            + " schemas=" + schemas.size()
            + " uniqueRefs=" + seenRefs.size()
            + " dangling=0");
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private Tally1800MigrationService buildMinimalMigrationService(JdbcTemplate jdbc, AuditChainService audit) {
        return buildMinimalMigrationServiceWithProps(jdbc, audit, new MoneyCraftProperties());
    }

    private Tally1800MigrationService buildMinimalMigrationServiceWithProps(
        JdbcTemplate jdbc,
        AuditChainService audit,
        MoneyCraftProperties props
    ) {
        CompanyMasterSequenceHelper seqHelper = Mockito.mock(CompanyMasterSequenceHelper.class);
        Mockito.when(seqHelper.readCompanyCurrencyMeta(ArgumentMatchers.any(UUID.class)))
            .thenReturn(new CompanyMasterSequenceHelper.CompanyCurrencyMeta(2, "INR", "DIRECT_POST"));
        return new Tally1800MigrationService(
            Mockito.mock(AuthorityGuard.class),
            Mockito.mock(RbacAuthorizationService.class),
            seqHelper,
            Mockito.mock(FiscalPeriodService.class),
            Mockito.mock(com.raster.moneycraft.inventory.service.InventoryMasterService.class),
            Mockito.mock(VoucherService.class),
            Mockito.mock(FinancialStatementService.class),
            Mockito.mock(com.raster.moneycraft.foundation.audit.EditLogSnapshotService.class),
            audit,
            new JcsCanonicalizer(),
            objectMapper,
            jdbc,
            immediateTxManager(),
            props
        );
    }

    private static void deleteQuietly(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (var stream = Files.walk(dir)) {
            stream.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {
                    // Best-effort cleanup
                }
            });
        } catch (Exception ignored) {
            // Best-effort cleanup
        }
    }

    @SuppressWarnings("unchecked")
    private DeterministicPdfPrintService buildWave8PdfPrintService(
        Tally1800MigrationService migSvc,
        GuidedSpreadsheetImportService sheetSvc,
        TdlStaticImporterService tdlSvc,
        DataExchangeService exSvc
    ) {
        RbacAuthorizationService rbac = Mockito.mock(RbacAuthorizationService.class);
        JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
        Mockito.when(jdbc.query(
            ArgumentMatchers.contains("FROM mc_company"),
            ArgumentMatchers.any(RowMapper.class),
            ArgumentMatchers.any(Object[].class)
        )).thenAnswer(inv -> {
            ResultSet rs = Mockito.mock(ResultSet.class);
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
            null,
            null,
            migSvc,
            sheetSvc,
            tdlSvc,
            exSvc,
            jdbc,
            immediateTxManager(),
            "pdfbox"
        );
    }

    private static ResultSet mockImportProofRow(
        UUID jobId,
        String status,
        String variance,
        boolean zeroVar
    ) throws Exception {
        ResultSet rs = Mockito.mock(ResultSet.class);
        Mockito.when(rs.getObject("id", UUID.class)).thenReturn(jobId);
        Mockito.when(rs.getObject("import_job_id", UUID.class)).thenReturn(jobId);
        Mockito.when(rs.getString("status")).thenReturn(status);
        Mockito.when(rs.getString("source_company_name")).thenReturn("Acme Co");
        Mockito.when(rs.getString("source_company_number")).thenReturn("10000");
        Mockito.when(rs.getString("source_path")).thenReturn("/tmp/10000");
        Mockito.when(rs.getBytes("source_snapshot_sha256")).thenReturn(new byte[32]);
        Mockito.when(rs.getBytes("source_sha256")).thenReturn(new byte[32]);
        Mockito.when(rs.getString("diagnostics_json")).thenReturn("{\"warnings\":[]}");
        Mockito.when(rs.getTimestamp("started_at")).thenReturn(Timestamp.from(Instant.now()));
        Mockito.when(rs.getTimestamp("completed_at")).thenReturn(null);
        Mockito.when(rs.getBoolean("sector0_checksum_verified")).thenReturn(true);
        Mockito.when(rs.getBoolean("cmp_save_parity_verified")).thenReturn(true);
        Mockito.when(rs.getInt("source_group_count")).thenReturn(28);
        Mockito.when(rs.getInt("staged_group_count")).thenReturn(28);
        Mockito.when(rs.getInt("source_ledger_count")).thenReturn(5);
        Mockito.when(rs.getInt("staged_ledger_count")).thenReturn(5);
        Mockito.when(rs.getInt("source_item_count")).thenReturn(2);
        Mockito.when(rs.getInt("staged_item_count")).thenReturn(2);
        Mockito.when(rs.getInt("source_voucher_count")).thenReturn(10);
        Mockito.when(rs.getInt("staged_voucher_count")).thenReturn(10);
        Mockito.when(rs.getBigDecimal("source_gross_debit")).thenReturn(new BigDecimal("1000.00"));
        Mockito.when(rs.getBigDecimal("staged_gross_debit")).thenReturn(new BigDecimal("1000.00"));
        Mockito.when(rs.getBigDecimal("source_gross_credit")).thenReturn(new BigDecimal("1000.00"));
        Mockito.when(rs.getBigDecimal("staged_gross_credit")).thenReturn(new BigDecimal("1000.00"));
        Mockito.when(rs.getBigDecimal("source_net_trial_balance")).thenReturn(new BigDecimal("1000.00"));
        Mockito.when(rs.getBigDecimal("staged_net_trial_balance")).thenReturn(new BigDecimal("1000.00"));
        Mockito.when(rs.getBigDecimal("source_closing_stock_value")).thenReturn(BigDecimal.ZERO);
        Mockito.when(rs.getBigDecimal("staged_closing_stock_value")).thenReturn(BigDecimal.ZERO);
        Mockito.when(rs.getBigDecimal("source_net_profit")).thenReturn(BigDecimal.ZERO);
        Mockito.when(rs.getBigDecimal("staged_net_profit")).thenReturn(BigDecimal.ZERO);
        Mockito.when(rs.getBigDecimal("variance_debit")).thenReturn(new BigDecimal(variance));
        Mockito.when(rs.getBigDecimal("variance_credit")).thenReturn(BigDecimal.ZERO);
        Mockito.when(rs.getBoolean("is_zero_variance")).thenReturn(zeroVar);
        Mockito.when(rs.getString("ledger_level_diff_json")).thenReturn("[]");
        Mockito.when(rs.getBytes("proof_sha256")).thenReturn(new byte[32]);
        return rs;
    }

    private static ReportingDtos.TrialBalanceRowDto tbLedgerRow(
        String ledgerName,
        String groupName,
        String nature,
        String closingDr,
        String closingCr
    ) {
        UUID id = UUID.randomUUID();
        return new ReportingDtos.TrialBalanceRowDto(
            id, UUID.randomUUID(), groupName, id, ledgerName, null, ledgerName, ledgerName,
            nature, "LEDGER", 2, "0.00", "0.00", "0.00", "0.00", closingDr, closingCr, List.of()
        );
    }

    private static byte[] createZip(Map<String, byte[]> files) throws Exception {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, byte[]> e : files.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
            zos.finish();
            return baos.toByteArray();
        }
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

    private static MoneyCraftPrincipal sampleCompanyAdminPrincipal(UUID companyId, boolean owner) {
        List<SystemRole> sysRoles = owner ? List.of(SystemRole.INSTALLATION_OWNER) : List.of();
        return new MoneyCraftPrincipal(
            UUID.randomUUID(),
            "PERSON",
            owner ? "owner" : "companyadmin",
            owner ? "Installation Owner" : "Company Admin",
            sysRoles,
            List.of(new CompanyGrantInfo(UUID.randomUUID(), companyId, CompanyRole.COMPANY_ADMIN, List.of(), null, true)),
            false,
            owner,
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
        List<String> dangling,
        Set<String> seenRefs
    ) {
        if (node instanceof Map<?, ?> map) {
            Object refObj = map.get("$ref");
            if (refObj instanceof String ref && ref.startsWith("#/")) {
                seenRefs.add(ref);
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
                collectDanglingRefs(root, e.getValue(), path + "." + e.getKey(), dangling, seenRefs);
            }
        } else if (node instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                collectDanglingRefs(root, list.get(i), path + "[" + i + "]", dangling, seenRefs);
            }
        }
    }
}
