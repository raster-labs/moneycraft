package com.raster.moneycraft.exchange.service;

import com.raster.moneycraft.exchange.dto.CompanyDataOpsDtos;
import com.raster.moneycraft.exchange.dto.ExchangeDtos;
import com.raster.moneycraft.foundation.audit.AuditChainService;
import com.raster.moneycraft.foundation.audit.AuditVerifyResult;
import com.raster.moneycraft.foundation.auth.StepUpAuthService;
import com.raster.moneycraft.foundation.authority.AuthorityGuard;
import com.raster.moneycraft.foundation.company.CompanyDtos;
import com.raster.moneycraft.foundation.company.CompanyService;
import com.raster.moneycraft.foundation.company.FiscalPeriodService;
import com.raster.moneycraft.foundation.crypto.ExactMoneyValidator;
import com.raster.moneycraft.foundation.crypto.JcsCanonicalizer;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.CompanyRole;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import com.raster.moneycraft.foundation.tenant.TenantContextHolder;
import com.raster.moneycraft.reporting.dto.ReportingDtos;
import com.raster.moneycraft.reporting.service.FinancialStatementService;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Alt+Y Company Data Operations service (WF-DAT-001..004 / W8-SRV-014):
 * air-gapped logical company Backup/Restore (.mcbak.zip + optional Argon2id/AES-256-GCM encryption),
 * Split Financial Year preview & execution with exact ₹ 0.00 carry-forward parity,
 * and non-destructive Data Verification & Safe Repair (zero mutation of append-only ledgers/audit).
 */
@Service
public class CompanyDataOpsService {

    public static final String BACKUP_FORMAT_V1 = "MONEYCRAFT_ZIP_V1";
    private static final int BACKUP_ARGON2_MEMORY_KIB = 65536;
    private static final int BACKUP_ARGON2_ITERATIONS = 3;
    private static final int BACKUP_ARGON2_PARALLELISM = 1;
    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final long MAX_RESTORE_ZIP_BYTES = 128L * 1024L * 1024L;
    private static final int MAX_RESTORE_ZIP_ENTRIES = 64;
    private static final Pattern COMPANY_CODE_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,24}$");
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final AuthorityGuard authorityGuard;
    private final RbacAuthorizationService rbacGuard;
    private final StepUpAuthService stepUpAuthService;
    private final CompanyService companyService;
    private final FiscalPeriodService fiscalPeriodService;
    private final DataExchangeService dataExchangeService;
    private final FinancialStatementService financialStatementService;
    private final AuditChainService auditChainService;
    private final JcsCanonicalizer jcsCanonicalizer;
    private final ObjectMapper objectMapper;
    private final JdbcTemplate businessJdbcTemplate;
    private final TransactionTemplate businessTxTemplate;
    private final TransactionTemplate repeatableReadBusinessTxTemplate;

    public CompanyDataOpsService(
        AuthorityGuard authorityGuard,
        RbacAuthorizationService rbacGuard,
        StepUpAuthService stepUpAuthService,
        CompanyService companyService,
        FiscalPeriodService fiscalPeriodService,
        DataExchangeService dataExchangeService,
        FinancialStatementService financialStatementService,
        AuditChainService auditChainService,
        JcsCanonicalizer jcsCanonicalizer,
        ObjectMapper objectMapper,
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate,
        @Qualifier("transactionManager") PlatformTransactionManager businessTransactionManager
    ) {
        this.authorityGuard = authorityGuard;
        this.rbacGuard = rbacGuard;
        this.stepUpAuthService = stepUpAuthService;
        this.companyService = companyService;
        this.fiscalPeriodService = fiscalPeriodService;
        this.dataExchangeService = dataExchangeService;
        this.financialStatementService = financialStatementService;
        this.auditChainService = auditChainService;
        this.jcsCanonicalizer = jcsCanonicalizer;
        this.objectMapper = objectMapper;
        this.businessJdbcTemplate = businessJdbcTemplate;
        this.businessTxTemplate = new TransactionTemplate(businessTransactionManager);
        this.repeatableReadBusinessTxTemplate = new TransactionTemplate(businessTransactionManager);
        this.repeatableReadBusinessTxTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
    }

    // =========================================================================
    // 1. Air-Gapped Logical Backup Snapshots (WF-DAT-001)
    // =========================================================================

    public CompanyDataOpsDtos.BackupSnapshotDto createBackup(
        MoneyCraftPrincipal actor,
        UUID companyId,
        CompanyDataOpsDtos.CreateBackupRequest request
    ) {
        authorityGuard.assertWritable();
        rbacGuard.requireCompanyRole(actor, companyId, Set.of(CompanyRole.COMPANY_ADMIN));

        boolean includeEditLog = request == null || request.includeEditLog() == null || request.includeEditLog();
        String encryptPassword = (request == null || request.encryptWithPassword() == null
            || request.encryptWithPassword().isEmpty())
            ? null
            : request.encryptWithPassword();
        if (encryptPassword != null && encryptPassword.length() < 8) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-DATA-BACKUP-PASSWORD-WEAK",
                "Backup Encryption Password Too Short",
                "encryptWithPassword must be at least 8 characters when backup encryption is enabled."
            );
        }

        CompanyDtos.CompanySummaryDto company = companyService.getCompany(actor, companyId);
        List<CompanyDtos.FiscalYearDto> fiscalYears = fiscalPeriodService.listFiscalYears(actor, companyId);
        String label = (request != null && request.label() != null && !request.label().isBlank())
            ? request.label().trim()
            : (company.code() + " Snapshot " + LocalDate.now());
        if (label.length() > 160) {
            label = label.substring(0, 160);
        }

        SnapshotCapture captured = repeatableReadBusinessTxTemplate.execute(tx -> {
            ExchangeDtos.JsonExExportResponseDto jsonEx = dataExchangeService.exportJsonEx(
                actor,
                companyId,
                new ExchangeDtos.ExportDataRequest("ALL", null, null, true, null)
            );
            List<Map<String, Object>> editLogRows = includeEditLog ? loadEditLogRows(companyId) : List.of();
            return new SnapshotCapture(jsonEx, editLogRows);
        });

        Map<String, Integer> recordCounts = new LinkedHashMap<>();
        ExchangeDtos.JsonExDataDto data = captured.jsonEx().data();
        recordCounts.put("groups", data.groups() == null ? 0 : data.groups().size());
        recordCounts.put("uoms", data.uoms() == null ? 0 : data.uoms().size());
        recordCounts.put("godowns", data.godowns() == null ? 0 : data.godowns().size());
        recordCounts.put("stockGroups", data.stockGroups() == null ? 0 : data.stockGroups().size());
        recordCounts.put("stockItems", data.stockItems() == null ? 0 : data.stockItems().size());
        recordCounts.put("ledgers", data.ledgers() == null ? 0 : data.ledgers().size());
        recordCounts.put("vouchers", data.vouchers() == null ? 0 : data.vouchers().size());
        recordCounts.put("fiscalYears", fiscalYears.size());
        recordCounts.put("editLogVersions", captured.editLogRows().size());

        boolean encrypted = encryptPassword != null;
        Instant now = Instant.now();
        byte[] zipBytes = buildBackupZipBytes(
            company,
            fiscalYears,
            captured.jsonEx().content(),
            captured.editLogRows(),
            recordCounts,
            includeEditLog,
            encryptPassword,
            now
        );
        String sha256Hex = JcsCanonicalizer.toHex(jcsCanonicalizer.sha256(zipBytes));

        UUID backupId = UUID.randomUUID();
        String finalLabel = label;
        return businessTxTemplate.execute(tx -> {
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_company_backup_snapshot (
                    id, company_id, label, format, include_edit_log, encrypted,
                    sha256_hex, size_bytes, record_counts_json, payload_zip,
                    status, created_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, 'COMPLETED', ?)
                """,
                backupId,
                companyId,
                finalLabel,
                BACKUP_FORMAT_V1,
                includeEditLog,
                encrypted,
                sha256Hex,
                (long) zipBytes.length,
                toJson(recordCounts),
                zipBytes,
                actor.principalId()
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "DATA_BACKUP_CREATED",
                "COMPANY_BACKUP",
                backupId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "label", finalLabel,
                    "format", BACKUP_FORMAT_V1,
                    "encrypted", encrypted,
                    "includeEditLog", includeEditLog,
                    "sizeBytes", zipBytes.length,
                    "sha256Hex", sha256Hex
                )
            );
            return loadBackupSummary(companyId, backupId);
        });
    }

    public List<CompanyDataOpsDtos.BackupSnapshotDto> listBackups(
        MoneyCraftPrincipal principal,
        UUID companyId
    ) {
        rbacGuard.requireCompanyRole(principal, companyId, Set.of(CompanyRole.COMPANY_ADMIN, CompanyRole.AUDITOR_APPROVER));
        return businessJdbcTemplate.query(
            """
            SELECT id, company_id, label, format, include_edit_log, encrypted,
                   sha256_hex, size_bytes, record_counts_json::text AS counts_json,
                   status, created_by, created_at
              FROM mc_company_backup_snapshot
             WHERE company_id = ?
             ORDER BY created_at DESC
            """,
            (rs, rowNum) -> mapBackupSummaryRow(rs),
            companyId
        );
    }

    public DownloadedBackup downloadBackup(
        MoneyCraftPrincipal principal,
        UUID companyId,
        UUID backupId
    ) {
        rbacGuard.requireCompanyRole(principal, companyId, Set.of(CompanyRole.COMPANY_ADMIN, CompanyRole.AUDITOR_APPROVER));
        List<BackupBinaryRow> rows = businessJdbcTemplate.query(
            """
            SELECT id, label, sha256_hex, payload_zip
              FROM mc_company_backup_snapshot
             WHERE company_id = ? AND id = ?
            """,
            (rs, rowNum) -> new BackupBinaryRow(
                rs.getObject("id", UUID.class),
                rs.getString("label"),
                rs.getString("sha256_hex"),
                rs.getBytes("payload_zip")
            ),
            companyId,
            backupId
        );
        if (rows.isEmpty() || rows.getFirst().payloadZip() == null) {
            throw new MoneyCraftException(
                HttpStatus.NOT_FOUND,
                "MC-DATA-BACKUP-NOT-FOUND",
                "Company Backup Snapshot Not Found",
                "Backup snapshot " + backupId + " was not found for company " + companyId + "."
            );
        }
        BackupBinaryRow row = rows.getFirst();
        String actualSha = JcsCanonicalizer.toHex(jcsCanonicalizer.sha256(row.payloadZip()));
        if (row.sha256Hex() != null && !row.sha256Hex().equalsIgnoreCase(actualSha)) {
            throw new MoneyCraftException(
                HttpStatus.CONFLICT,
                "MC-DATA-BACKUP-INTEGRITY-FAILED",
                "Backup Snapshot Checksum Mismatch",
                "Stored backup binary digest does not match recorded SHA-256."
            );
        }
        String safeFile = "moneycraft-backup-" + backupId + ".mcbak.zip";
        return new DownloadedBackup(row.payloadZip(), actualSha, safeFile);
    }

    // =========================================================================
    // 2. Company Restore with SHA-256, Optional Decryption & Step-Up (WF-DAT-002)
    // =========================================================================

    public CompanyDataOpsDtos.RestoreCompanyResultDto restoreCompany(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID stepUpIntentId,
        CompanyDataOpsDtos.RestoreCompanyRequest request,
        byte[] uploadedZipBytes
    ) {
        authorityGuard.assertWritable();
        rbacGuard.requireCompanyRole(actor, companyId, Set.of(CompanyRole.COMPANY_ADMIN));
        stepUpAuthService.verifyAndConsumeResourceStepUpIntent(
            stepUpIntentId,
            actor.principalId(),
            Set.of("DATA_RESTORE"),
            companyId.toString(),
            false
        );

        String mode = (request == null || request.mode() == null || request.mode().isBlank())
            ? "NEW_COMPANY"
            : request.mode().trim().toUpperCase(Locale.ROOT);
        if (!"NEW_COMPANY".equals(mode) && !"REPLACE_TARGET".equals(mode)) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-DATA-RESTORE-MODE-INVALID",
                "Invalid Restore Mode",
                "mode must be NEW_COMPANY or REPLACE_TARGET."
            );
        }

        byte[] zipBytes = resolveRestoreZipBytes(companyId, request, uploadedZipBytes);
        String actualSha = JcsCanonicalizer.toHex(jcsCanonicalizer.sha256(zipBytes));
        if (request != null && request.expectedSha256Hex() != null && !request.expectedSha256Hex().isBlank()
            && !request.expectedSha256Hex().trim().equalsIgnoreCase(actualSha)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-DATA-BACKUP-CHECKSUM-MISMATCH",
                "Backup Archive SHA-256 Mismatch",
                "Supplied expectedSha256Hex does not match actual backup archive SHA-256 (" + actualSha + ")."
            );
        }

        ExtractedBackupArchive archive = extractAndDecryptBackupZip(
            zipBytes,
            request == null ? null : request.decryptionPassword()
        );

        CompanyDtos.CompanySummaryDto sourceCompany = companyService.getCompany(actor, companyId);
        UUID safetyBackupId = null;
        UUID targetCompanyId;
        String targetCompanyCode;
        MoneyCraftPrincipal effectiveActor = actor;

        if ("REPLACE_TARGET".equals(mode)) {
            String requiredCode = "REPLACE-" + sourceCompany.code();
            String suppliedConfirm = request == null || request.confirmOverwriteCode() == null
                ? ""
                : request.confirmOverwriteCode().trim();
            if (!requiredCode.equals(suppliedConfirm)) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-DATA-OVERWRITE-CONFIRM-REQUIRED",
                    "Overwrite Confirmation Code Required",
                    "REPLACE_TARGET restore requires confirmOverwriteCode equal to '" + requiredCode + "'."
                );
            }
            CompanyDataOpsDtos.BackupSnapshotDto preBackup = createBackup(
                actor,
                companyId,
                new CompanyDataOpsDtos.CreateBackupRequest(
                    "Auto Pre-Restore Safety Snapshot " + LocalDate.now(),
                    true,
                    null
                )
            );
            safetyBackupId = preBackup.id();
            targetCompanyId = companyId;
            targetCompanyCode = sourceCompany.code();
        } else {
            String desiredCode = (request != null && request.targetCompanyCode() != null
                && !request.targetCompanyCode().isBlank())
                ? request.targetCompanyCode().trim().toUpperCase(Locale.ROOT)
                : generateUniqueCompanyCode(archive.companyMeta().code(), "RST");
            validateCompanyCode(desiredCode);
            String desiredLegalName = (request != null && request.targetCompanyLegalName() != null
                && !request.targetCompanyLegalName().isBlank())
                ? request.targetCompanyLegalName().trim()
                : (archive.companyMeta().legalName() + " (Restored)");

            CompanyDtos.CreateOrUpdateCompanyRequest createReq = buildCloneCompanyRequest(
                archive.companyMeta(),
                desiredCode,
                desiredLegalName,
                archive.companyMeta().financialYearFrom(),
                archive.companyMeta().booksBeginningFrom()
            );
            CompanyDtos.CompanySummaryDto created = companyService.createCompany(actor, createReq);
            targetCompanyId = created.id();
            targetCompanyCode = created.code();
            effectiveActor = rbacGuard.loadPrincipalProfile(actor.principalId());
        }

        MoneyCraftPrincipal importActor = effectiveActor;
        UUID finalTargetCompanyId = targetCompanyId;
        ExchangeDtos.ImportDataResultDto importResult = TenantContextHolder.callWithCompany(finalTargetCompanyId, () -> {
            ExchangeDtos.ImportDataRequest importReq = new ExchangeDtos.ImportDataRequest(
                "backup-restore-jsonex.json",
                null,
                null,
                archive.jsonExContent(),
                null,
                null,
                null,
                "ALL",
                false,
                null,
                null,
                "MODIFY",
                Boolean.TRUE,
                "RECORD",
                Boolean.TRUE
            );
            return dataExchangeService.importJsonEx(importActor, finalTargetCompanyId, importReq);
        });

        ReportingDtos.TrialBalanceReportDto postTb = TenantContextHolder.callWithCompany(finalTargetCompanyId, () ->
            financialStatementService.getTrialBalance(importActor, finalTargetCompanyId, null, null, false)
        );
        BigDecimal tbDiff = ExactMoneyValidator.parseAndValidateBoundedDecimal(
            postTb.differenceAmount(),
            6,
            BigDecimal.ZERO,
            new BigDecimal("999999999999999999"),
            true,
            "trialBalanceDifference"
        );
        if (tbDiff.compareTo(BigDecimal.ZERO) != 0 || !postTb.isBalanced()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-DATA-RESTORE-TB-UNBALANCED",
                "Restored Company Trial Balance Out of Balance",
                "Post-restore Trial Balance variance is " + postTb.differenceAmount() + " (expected 0.00)."
            );
        }

        UUID sourceBackupId = request == null ? null : request.backupId();
        UUID finalSafetyBackupId = safetyBackupId;
        businessTxTemplate.executeWithoutResult(tx -> {
            if (sourceBackupId != null) {
                businessJdbcTemplate.update(
                    "UPDATE mc_company_backup_snapshot SET status = 'RESTORED' WHERE company_id = ? AND id = ?",
                    companyId,
                    sourceBackupId
                );
            }
            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "DATA_RESTORE_EXECUTED",
                "COMPANY_RESTORE",
                finalTargetCompanyId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "mode", mode,
                    "restoredCompanyId", finalTargetCompanyId.toString(),
                    "restoredCompanyCode", targetCompanyCode,
                    "verifiedSha256Hex", actualSha,
                    "importedVouchers", importResult.vouchersImported(),
                    "trialBalanceDifference", postTb.differenceAmount()
                )
            );
        });

        return new CompanyDataOpsDtos.RestoreCompanyResultDto(
            targetCompanyId,
            targetCompanyCode,
            mode,
            actualSha,
            finalSafetyBackupId,
            importResult.groupsImported(),
            importResult.ledgersImported(),
            importResult.stockItemsImported(),
            importResult.vouchersImported(),
            postTb.differenceAmount(),
            postTb.isBalanced(),
            Instant.now()
        );
    }

    // =========================================================================
    // 3. Split Financial Year Preview & Execution (WF-DAT-003)
    // =========================================================================

    public CompanyDataOpsDtos.SplitJobDto previewSplit(
        MoneyCraftPrincipal actor,
        UUID companyId,
        CompanyDataOpsDtos.SplitPreviewRequest request
    ) {
        authorityGuard.assertWritable();
        rbacGuard.requireCompanyRole(actor, companyId, Set.of(CompanyRole.COMPANY_ADMIN));

        if (request == null || request.splitDate() == null) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-DATA-SPLIT-DATE-REQUIRED",
                "Split Date Required",
                "Specify splitDate for financial year split preview."
            );
        }

        CompanyDtos.CompanySummaryDto company = companyService.getCompany(actor, companyId);
        validateSplitDate(company, request.splitDate());

        String p1Code = normalizeSplitCompanyCode(request.period1CompanyCode(), company.code(), "P1");
        String p2Code = normalizeSplitCompanyCode(request.period2CompanyCode(), company.code(), "P2");
        if (p1Code.equalsIgnoreCase(p2Code)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-DATA-SPLIT-CODES-DUPLICATE",
                "Split Target Company Codes Must Differ",
                "period1CompanyCode and period2CompanyCode must be distinct."
            );
        }

        SplitComputation plan = computeSplitPlan(actor, company, request.splitDate());
        UUID jobId = UUID.randomUUID();
        Map<String, Object> summary = buildSplitSummaryMap(plan, p1Code, p2Code);

        return businessTxTemplate.execute(tx -> {
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_company_split_job (
                    id, company_id, split_date, period1_company_id, period1_company_code,
                    period2_company_id, period2_company_code,
                    carry_forward_ledger_count, carry_forward_bill_count, carry_forward_batch_count,
                    opening_tb_dr, opening_tb_cr, variance_amount,
                    status, summary_json, created_by
                ) VALUES (?, ?, ?, NULL, ?, NULL, ?, ?, ?, ?, ?, ?, ?, 'PREVIEWED', ?::jsonb, ?)
                """,
                jobId,
                companyId,
                request.splitDate(),
                p1Code,
                p2Code,
                plan.carryForwardLedgers().size(),
                plan.carryForwardBillCount(),
                plan.carryForwardBatchCount(),
                plan.openingTbDr(),
                plan.openingTbCr(),
                plan.variance(),
                toJson(summary),
                actor.principalId()
            );
            return loadSplitJobDto(companyId, jobId, plan.carryForwardLedgers());
        });
    }

    public CompanyDataOpsDtos.SplitJobDto executeSplit(
        MoneyCraftPrincipal actor,
        UUID companyId,
        UUID stepUpIntentId,
        CompanyDataOpsDtos.SplitExecuteRequest request
    ) {
        authorityGuard.assertWritable();
        rbacGuard.requireCompanyRole(actor, companyId, Set.of(CompanyRole.COMPANY_ADMIN));
        stepUpAuthService.verifyAndConsumeResourceStepUpIntent(
            stepUpIntentId,
            actor.principalId(),
            Set.of("DATA_SPLIT"),
            companyId.toString(),
            false
        );

        if (request == null || request.splitDate() == null) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-DATA-SPLIT-DATE-REQUIRED",
                "Split Date Required",
                "Specify splitDate to execute financial year split."
            );
        }

        CompanyDtos.CompanySummaryDto company = companyService.getCompany(actor, companyId);
        validateSplitDate(company, request.splitDate());

        String p1Code = normalizeSplitCompanyCode(request.period1CompanyCode(), company.code(), "P1");
        String p2Code = normalizeSplitCompanyCode(request.period2CompanyCode(), company.code(), "P2");
        if (p1Code.equalsIgnoreCase(p2Code)) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-DATA-SPLIT-CODES-DUPLICATE",
                "Split Target Company Codes Must Differ",
                "period1CompanyCode and period2CompanyCode must be distinct."
            );
        }

        SplitComputation plan = computeSplitPlan(actor, company, request.splitDate());
        if (!plan.preCheckPassed() || plan.variance().compareTo(BigDecimal.ZERO) != 0) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-DATA-SPLIT-PRECHECK-FAILED",
                "Pre-Split Data Verification Failed",
                "Company data must have ₹ 0.00 Trial Balance variance, zero unbalanced vouchers, and a verified "
                    + "MC-AUDIT-2 chain before splitting."
            );
        }

        LocalDate period1End = request.splitDate().minusDays(1);
        ExchangeDtos.JsonExExportResponseDto p1Export = dataExchangeService.exportJsonEx(
            actor,
            companyId,
            new ExchangeDtos.ExportDataRequest("ALL", company.financialYearFrom(), period1End, true, null)
        );
        ExchangeDtos.JsonExExportResponseDto p2Export = dataExchangeService.exportJsonEx(
            actor,
            companyId,
            new ExchangeDtos.ExportDataRequest("ALL", request.splitDate(), LocalDate.of(2099, 12, 31), true, null)
        );

        String p1LegalName = (request.period1LegalName() != null && !request.period1LegalName().isBlank())
            ? request.period1LegalName().trim()
            : (company.legalName() + " (Up to " + period1End + ")");
        String p2LegalName = (request.period2LegalName() != null && !request.period2LegalName().isBlank())
            ? request.period2LegalName().trim()
            : (company.legalName() + " (From " + request.splitDate() + ")");

        CompanyDtos.CompanySummaryDto p1Company = companyService.createCompany(
            actor,
            buildCloneCompanyRequest(
                company,
                p1Code,
                p1LegalName,
                company.financialYearFrom(),
                company.booksBeginningFrom()
            )
        );
        CompanyDtos.CompanySummaryDto p2Company = companyService.createCompany(
            actor,
            buildCloneCompanyRequest(
                company,
                p2Code,
                p2LegalName,
                request.splitDate(),
                request.splitDate()
            )
        );

        MoneyCraftPrincipal refreshedActor = rbacGuard.loadPrincipalProfile(actor.principalId());

        TenantContextHolder.runWithCompany(p1Company.id(), () -> {
            ExchangeDtos.ImportDataRequest p1Import = new ExchangeDtos.ImportDataRequest(
                "split-period1.json",
                null,
                null,
                p1Export.content(),
                null,
                null,
                null,
                "ALL",
                false,
                null,
                null,
                "MODIFY",
                Boolean.TRUE,
                "RECORD",
                Boolean.TRUE
            );
            dataExchangeService.importJsonEx(refreshedActor, p1Company.id(), p1Import);
        });

        ExchangeDtos.JsonExDataDto p2SeededData = buildPeriod2CarryForwardBundle(
            p2Export.data(),
            plan.carryForwardLedgers()
        );
        TenantContextHolder.runWithCompany(p2Company.id(), () -> {
            ExchangeDtos.ImportDataRequest p2Import = new ExchangeDtos.ImportDataRequest(
                "split-period2.json",
                null,
                null,
                null,
                null,
                null,
                null,
                "ALL",
                false,
                new ExchangeDtos.JsonExHeaderDto(1, "Import", "Data", "MoneyCraft Split Period 2"),
                p2SeededData,
                "MODIFY",
                Boolean.TRUE,
                "RECORD",
                Boolean.TRUE
            );
            dataExchangeService.importJsonEx(refreshedActor, p2Company.id(), p2Import);
        });

        ReportingDtos.TrialBalanceReportDto p2Tb = TenantContextHolder.callWithCompany(p2Company.id(), () ->
            financialStatementService.getTrialBalance(
                refreshedActor,
                p2Company.id(),
                request.splitDate(),
                request.splitDate(),
                false
            )
        );
        BigDecimal p2OpeningDr = ExactMoneyValidator.parseAndValidateBoundedDecimal(
            p2Tb.totalOpeningDebit(), 6, BigDecimal.ZERO, new BigDecimal("999999999999999999"), true, "openingTbDr"
        ).setScale(company.currencyScale(), RoundingMode.UNNECESSARY);
        BigDecimal p2OpeningCr = ExactMoneyValidator.parseAndValidateBoundedDecimal(
            p2Tb.totalOpeningCredit(), 6, BigDecimal.ZERO, new BigDecimal("999999999999999999"), true, "openingTbCr"
        ).setScale(company.currencyScale(), RoundingMode.UNNECESSARY);
        BigDecimal p2Variance = p2OpeningDr.subtract(p2OpeningCr).abs();
        if (p2Variance.compareTo(BigDecimal.ZERO) != 0) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-DATA-SPLIT-VARIANCE-NONZERO",
                "Post-Split Opening Trial Balance Variance Non-Zero",
                "Period 2 opening Trial Balance variance is " + p2Variance.toPlainString() + " (expected 0.00)."
            );
        }

        UUID jobId = UUID.randomUUID();
        Map<String, Object> summary = buildSplitSummaryMap(plan, p1Code, p2Code);
        summary.put("period1CompanyId", p1Company.id().toString());
        summary.put("period2CompanyId", p2Company.id().toString());
        summary.put("livePeriod2OpeningDr", p2OpeningDr.toPlainString());
        summary.put("livePeriod2OpeningCr", p2OpeningCr.toPlainString());

        return businessTxTemplate.execute(tx -> {
            businessJdbcTemplate.update(
                """
                INSERT INTO mc_company_split_job (
                    id, company_id, split_date, period1_company_id, period1_company_code,
                    period2_company_id, period2_company_code,
                    carry_forward_ledger_count, carry_forward_bill_count, carry_forward_batch_count,
                    opening_tb_dr, opening_tb_cr, variance_amount,
                    status, summary_json, created_by, completed_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 'COMPLETED', ?::jsonb, ?, clock_timestamp())
                """,
                jobId,
                companyId,
                request.splitDate(),
                p1Company.id(),
                p1Code,
                p2Company.id(),
                p2Code,
                plan.carryForwardLedgers().size(),
                plan.carryForwardBillCount(),
                plan.carryForwardBatchCount(),
                p2OpeningDr,
                p2OpeningCr,
                toJson(summary),
                actor.principalId()
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "DATA_SPLIT_EXECUTED",
                "COMPANY_SPLIT",
                jobId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "splitDate", request.splitDate().toString(),
                    "period1CompanyId", p1Company.id().toString(),
                    "period2CompanyId", p2Company.id().toString(),
                    "openingTbDr", p2OpeningDr.toPlainString(),
                    "openingTbCr", p2OpeningCr.toPlainString(),
                    "varianceAmount", "0.00"
                )
            );
            return loadSplitJobDto(companyId, jobId, plan.carryForwardLedgers());
        });
    }

    public List<CompanyDataOpsDtos.SplitJobDto> listSplitJobs(
        MoneyCraftPrincipal principal,
        UUID companyId
    ) {
        rbacGuard.requireCompanyRole(principal, companyId, Set.of(CompanyRole.COMPANY_ADMIN, CompanyRole.AUDITOR_APPROVER));
        return businessJdbcTemplate.query(
            """
            SELECT id, company_id, split_date, period1_company_id, period1_company_code,
                   period2_company_id, period2_company_code,
                   carry_forward_ledger_count, carry_forward_bill_count, carry_forward_batch_count,
                   opening_tb_dr, opening_tb_cr, variance_amount,
                   status, summary_json::text AS summary_json, created_by, created_at, completed_at
              FROM mc_company_split_job
             WHERE company_id = ?
             ORDER BY created_at DESC
            """,
            (rs, rowNum) -> mapSplitJobRow(rs, null),
            companyId
        );
    }

    // =========================================================================
    // 4. Non-Destructive Company Data Verification & Safe Repair (WF-DAT-004)
    // =========================================================================

    public CompanyDataOpsDtos.DataRepairRunDto runDataRepair(
        MoneyCraftPrincipal actor,
        UUID companyId,
        CompanyDataOpsDtos.DataRepairRequest request
    ) {
        String mode = (request == null || request.mode() == null || request.mode().isBlank())
            ? "VERIFY_ONLY"
            : request.mode().trim().toUpperCase(Locale.ROOT);
        if (!"VERIFY_ONLY".equals(mode) && !"SAFE_REPAIR".equals(mode)) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-DATA-REPAIR-MODE-INVALID",
                "Invalid Data Repair Mode",
                "mode must be VERIFY_ONLY or SAFE_REPAIR."
            );
        }
        authorityGuard.assertWritable();
        if ("SAFE_REPAIR".equals(mode)) {
            rbacGuard.requireCompanyRole(actor, companyId, Set.of(CompanyRole.COMPANY_ADMIN));
        } else {
            rbacGuard.requireCompanyRole(actor, companyId, Set.of(CompanyRole.COMPANY_ADMIN, CompanyRole.AUDITOR_APPROVER));
        }

        ExchangeDtos.DataVerificationReportDto verification = dataExchangeService.verifyCompanyData(actor, companyId);
        AuditVerifyResult auditResult = auditChainService.verifyAllStreams();
        boolean auditVerified = auditResult.verified();

        UUID runId = UUID.randomUUID();
        return businessTxTemplate.execute(tx -> {
            List<CompanyDataOpsDtos.DataRepairFindingDto> findings = new ArrayList<>();
            int repairedCount = 0;

            if (verification.unbalancedVoucherCount() > 0) {
                findings.add(new CompanyDataOpsDtos.DataRepairFindingDto(
                    "UNBALANCED_POSTED_VOUCHERS",
                    "ERROR",
                    "ACCOUNTING",
                    verification.unbalancedVoucherCount()
                        + " posted voucher(s) have DR <> CR; append-only entries require reversing vouchers.",
                    false,
                    false
                ));
            }
            BigDecimal tbDiff = new BigDecimal(verification.trialBalanceDifference());
            if (tbDiff.compareTo(BigDecimal.ZERO) != 0) {
                findings.add(new CompanyDataOpsDtos.DataRepairFindingDto(
                    "TRIAL_BALANCE_VARIANCE",
                    "ERROR",
                    "ACCOUNTING",
                    "Trial Balance has non-zero variance " + verification.trialBalanceDifference() + ".",
                    false,
                    false
                ));
            }
            if (verification.unitMismatchCount() > 0) {
                findings.add(new CompanyDataOpsDtos.DataRepairFindingDto(
                    "INVENTORY_UNIT_MISMATCH",
                    "WARNING",
                    "INVENTORY",
                    verification.unitMismatchCount() + " inventory allocation(s) reference mismatched stock UOMs.",
                    false,
                    false
                ));
            }
            if (verification.missingHsnOrGstinCount() > 0) {
                findings.add(new CompanyDataOpsDtos.DataRepairFindingDto(
                    "STATUTORY_HSN_GSTIN_MISSING",
                    "WARNING",
                    "STATUTORY",
                    verification.missingHsnOrGstinCount() + " master(s) are missing required HSN/SAC or GSTIN.",
                    false,
                    false
                ));
            }
            if (verification.pendingImportExceptionCount() > 0) {
                findings.add(new CompanyDataOpsDtos.DataRepairFindingDto(
                    "PENDING_IMPORT_EXCEPTIONS",
                    "WARNING",
                    "EXCHANGE",
                    verification.pendingImportExceptionCount() + " pending import exception(s) await resolution.",
                    false,
                    false
                ));
            }
            if (!auditVerified) {
                findings.add(new CompanyDataOpsDtos.DataRepairFindingDto(
                    "MC_AUDIT_2_CHAIN_MISMATCH",
                    "ERROR",
                    "AUDIT",
                    "MC-AUDIT-2 hash chain verification failed: " + auditResult.failureDetail(),
                    false,
                    false
                ));
            }

            // Repairable check 1: mc_ledger_period_bal rollup drift vs immutable mc_entry
            int driftedRollups = countDriftedPeriodRollups(companyId);
            if (driftedRollups > 0) {
                boolean repaired = false;
                if ("SAFE_REPAIR".equals(mode)) {
                    rebuildPeriodRollupsFromEntries(companyId);
                    repaired = true;
                    repairedCount++;
                }
                findings.add(new CompanyDataOpsDtos.DataRepairFindingDto(
                    "LEDGER_PERIOD_ROLLUP_DRIFT",
                    "WARNING",
                    "ROLLUP_CACHE",
                    driftedRollups + " mc_ledger_period_bal bucket(s) drifted from authoritative mc_entry totals.",
                    true,
                    repaired
                ));
            }

            // Repairable check 2: mc_company master/alter sequence watermark lag vs mc_edit_log_version
            SequenceWatermarkLag seqLag = detectSequenceWatermarkLag(companyId);
            if (seqLag.hasLag()) {
                boolean repaired = false;
                if ("SAFE_REPAIR".equals(mode)) {
                    advanceCompanySequenceWatermarks(companyId, seqLag);
                    repaired = true;
                    repairedCount++;
                }
                findings.add(new CompanyDataOpsDtos.DataRepairFindingDto(
                    "COMPANY_SEQUENCE_WATERMARK_LAG",
                    "WARNING",
                    "SEQUENCE",
                    "Company master/alter sequence watermark lagged behind committed mc_edit_log_version.",
                    true,
                    repaired
                ));
            }

            int foundCount = findings.size();
            int unfixableCount = (int) findings.stream().filter(f -> !f.repaired()).count();
            String status;
            if (foundCount == 0) {
                status = "CLEAN";
            } else if (unfixableCount == 0) {
                status = "REPAIRED";
            } else {
                status = "ISSUES_REMAINING";
            }

            businessJdbcTemplate.update(
                """
                INSERT INTO mc_data_repair_run (
                    id, company_id, mode, issues_found_count, issues_repaired_count,
                    unfixable_count, status, findings_json, audit_chain_verified,
                    created_by, completed_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, clock_timestamp())
                """,
                runId,
                companyId,
                mode,
                foundCount,
                repairedCount,
                unfixableCount,
                status,
                toJson(findings),
                auditVerified,
                actor.principalId()
            );

            auditChainService.appendCompanyEvent(
                companyId,
                actor.principalId(),
                actor.kind(),
                "DATA_REPAIR_RUN",
                "COMPANY_DATA_REPAIR",
                runId.toString(),
                "SUCCESS",
                null,
                Map.of(
                    "mode", mode,
                    "issuesFoundCount", foundCount,
                    "issuesRepairedCount", repairedCount,
                    "unfixableCount", unfixableCount,
                    "status", status,
                    "auditChainVerified", auditVerified
                )
            );
            return loadRepairRunDto(companyId, runId);
        });
    }

    public List<CompanyDataOpsDtos.DataRepairRunDto> listRepairRuns(
        MoneyCraftPrincipal principal,
        UUID companyId
    ) {
        rbacGuard.requireCompanyRole(principal, companyId, Set.of(CompanyRole.COMPANY_ADMIN, CompanyRole.AUDITOR_APPROVER));
        return businessJdbcTemplate.query(
            """
            SELECT id, company_id, mode, issues_found_count, issues_repaired_count,
                   unfixable_count, status, findings_json::text AS findings_json,
                   audit_chain_verified, created_by, created_at, completed_at
              FROM mc_data_repair_run
             WHERE company_id = ?
             ORDER BY created_at DESC
            """,
            (rs, rowNum) -> mapRepairRunRow(rs),
            companyId
        );
    }

    // =========================================================================
    // Static Cryptographic & Zip Utilities (Directly Unit-Testable)
    // =========================================================================

    public static byte[] encryptBackupPayload(byte[] plaintext, String password, byte[] salt, String entryName) {
        try {
            byte[] key = deriveArgon2idKey(password, salt);
            byte[] iv = new byte[GCM_IV_BYTES];
            SECURE_RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(("MC-BACKUP-V1|" + entryName).getBytes(StandardCharsets.UTF_8));
            byte[] cipherText = cipher.doFinal(plaintext);
            byte[] out = new byte[GCM_IV_BYTES + cipherText.length];
            System.arraycopy(iv, 0, out, 0, GCM_IV_BYTES);
            System.arraycopy(cipherText, 0, out, GCM_IV_BYTES, cipherText.length);
            return out;
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to encrypt backup archive entry", ex);
        }
    }

    public static byte[] decryptBackupPayload(byte[] ivPlusCiphertext, String password, byte[] salt, String entryName) {
        if (ivPlusCiphertext == null || ivPlusCiphertext.length <= GCM_IV_BYTES) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-DATA-BACKUP-CORRUPT",
                "Corrupt Encrypted Backup Entry",
                "Encrypted backup archive entry is truncated."
            );
        }
        if (password == null || password.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-DATA-BACKUP-PASSWORD-INVALID",
                "Backup Decryption Password Required",
                "This backup archive is encrypted; provide the decryptionPassword to restore."
            );
        }
        try {
            byte[] key = deriveArgon2idKey(password, salt);
            byte[] iv = new byte[GCM_IV_BYTES];
            System.arraycopy(ivPlusCiphertext, 0, iv, 0, GCM_IV_BYTES);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(("MC-BACKUP-V1|" + entryName).getBytes(StandardCharsets.UTF_8));
            return cipher.doFinal(ivPlusCiphertext, GCM_IV_BYTES, ivPlusCiphertext.length - GCM_IV_BYTES);
        } catch (GeneralSecurityException ex) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-DATA-BACKUP-PASSWORD-INVALID",
                "Invalid Backup Decryption Password",
                "Backup archive could not be decrypted with the supplied password."
            );
        }
    }

    public static byte[] deriveArgon2idKey(String password, byte[] salt) {
        Argon2Parameters params = new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withSalt(salt)
            .withMemoryAsKB(BACKUP_ARGON2_MEMORY_KIB)
            .withIterations(BACKUP_ARGON2_ITERATIONS)
            .withParallelism(BACKUP_ARGON2_PARALLELISM)
            .build();
        Argon2BytesGenerator generator = new Argon2BytesGenerator();
        generator.init(params);
        byte[] derived = new byte[32];
        generator.generateBytes(password.getBytes(StandardCharsets.UTF_8), derived);
        return derived;
    }

    public static SplitBalanceSummary computeCarryForwardBalances(
        List<ReportingDtos.TrialBalanceRowDto> ledgerRows,
        int currencyScale
    ) {
        List<CompanyDataOpsDtos.CarryForwardLedgerDto> carryForward = new ArrayList<>();
        BigDecimal totalOpeningDr = BigDecimal.ZERO.setScale(currencyScale, RoundingMode.UNNECESSARY);
        BigDecimal totalOpeningCr = BigDecimal.ZERO.setScale(currencyScale, RoundingMode.UNNECESSARY);
        BigDecimal pnlNetCredit = BigDecimal.ZERO.setScale(currencyScale, RoundingMode.UNNECESSARY);

        if (ledgerRows != null) {
            for (ReportingDtos.TrialBalanceRowDto row : ledgerRows) {
                BigDecimal closeDr = parseScaledOrZero(row.closingDebit(), currencyScale);
                BigDecimal closeCr = parseScaledOrZero(row.closingCredit(), currencyScale);
                if (closeDr.compareTo(BigDecimal.ZERO) == 0 && closeCr.compareTo(BigDecimal.ZERO) == 0) {
                    continue;
                }
                String nature = row.nature() == null ? "ASSETS" : row.nature().trim().toUpperCase(Locale.ROOT);
                if ("INCOME".equals(nature) || "EXPENSES".equals(nature)) {
                    pnlNetCredit = pnlNetCredit.add(closeCr).subtract(closeDr);
                } else {
                    carryForward.add(new CompanyDataOpsDtos.CarryForwardLedgerDto(
                        row.ledgerId(),
                        row.ledgerName() != null ? row.ledgerName() : row.name(),
                        row.groupName() != null ? row.groupName() : "Current Assets",
                        nature,
                        closeDr.toPlainString(),
                        closeCr.toPlainString()
                    ));
                    totalOpeningDr = totalOpeningDr.add(closeDr);
                    totalOpeningCr = totalOpeningCr.add(closeCr);
                }
            }
        }

        if (pnlNetCredit.compareTo(BigDecimal.ZERO) != 0) {
            BigDecimal pnlDr = pnlNetCredit.compareTo(BigDecimal.ZERO) < 0
                ? pnlNetCredit.abs().setScale(currencyScale, RoundingMode.UNNECESSARY)
                : BigDecimal.ZERO.setScale(currencyScale, RoundingMode.UNNECESSARY);
            BigDecimal pnlCr = pnlNetCredit.compareTo(BigDecimal.ZERO) > 0
                ? pnlNetCredit.setScale(currencyScale, RoundingMode.UNNECESSARY)
                : BigDecimal.ZERO.setScale(currencyScale, RoundingMode.UNNECESSARY);
            carryForward.add(new CompanyDataOpsDtos.CarryForwardLedgerDto(
                null,
                "Profit & Loss A/c",
                "Primary",
                "LIABILITIES",
                pnlDr.toPlainString(),
                pnlCr.toPlainString()
            ));
            totalOpeningDr = totalOpeningDr.add(pnlDr);
            totalOpeningCr = totalOpeningCr.add(pnlCr);
        }

        BigDecimal variance = totalOpeningDr.subtract(totalOpeningCr).abs();
        return new SplitBalanceSummary(List.copyOf(carryForward), totalOpeningDr, totalOpeningCr, variance);
    }

    // =========================================================================
    // Internal Helpers
    // =========================================================================

    private byte[] buildBackupZipBytes(
        CompanyDtos.CompanySummaryDto company,
        List<CompanyDtos.FiscalYearDto> fiscalYears,
        String jsonExContent,
        List<Map<String, Object>> editLogRows,
        Map<String, Integer> recordCounts,
        boolean includeEditLog,
        String encryptPassword,
        Instant createdAt
    ) {
        boolean encrypted = encryptPassword != null;
        byte[] salt = null;
        if (encrypted) {
            salt = new byte[16];
            SECURE_RANDOM.nextBytes(salt);
        }
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("format", BACKUP_FORMAT_V1);
        manifest.put("companyId", company.id().toString());
        manifest.put("companyCode", company.code());
        manifest.put("legalName", company.legalName());
        manifest.put("currencyScale", company.currencyScale());
        manifest.put("includeEditLog", includeEditLog);
        manifest.put("encrypted", encrypted);
        manifest.put("createdAt", createdAt.toString());
        manifest.put("recordCounts", recordCounts);

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            writeZipEntry(zos, "manifest.json", toJson(manifest).getBytes(StandardCharsets.UTF_8));
            writeZipEntry(zos, "company.json", toJson(company).getBytes(StandardCharsets.UTF_8));
            writeZipEntry(zos, "fiscal-years.json", toJson(fiscalYears).getBytes(StandardCharsets.UTF_8));
            if (encrypted) {
                Map<String, Object> encMeta = new LinkedHashMap<>();
                encMeta.put("kdf", "ARGON2ID");
                encMeta.put("memoryKib", BACKUP_ARGON2_MEMORY_KIB);
                encMeta.put("iterations", BACKUP_ARGON2_ITERATIONS);
                encMeta.put("parallelism", BACKUP_ARGON2_PARALLELISM);
                encMeta.put("cipher", "AES-256-GCM");
                encMeta.put("saltBase64", Base64.getEncoder().encodeToString(salt));
                writeZipEntry(zos, "encryption-meta.json", toJson(encMeta).getBytes(StandardCharsets.UTF_8));
                writeZipEntry(
                    zos,
                    "jsonex-bundle.enc",
                    encryptBackupPayload(
                        jsonExContent.getBytes(StandardCharsets.UTF_8),
                        encryptPassword,
                        salt,
                        "jsonex-bundle.json"
                    )
                );
                if (includeEditLog) {
                    writeZipEntry(
                        zos,
                        "edit-log.enc",
                        encryptBackupPayload(
                            toJson(editLogRows).getBytes(StandardCharsets.UTF_8),
                            encryptPassword,
                            salt,
                            "edit-log.json"
                        )
                    );
                }
            } else {
                writeZipEntry(zos, "jsonex-bundle.json", jsonExContent.getBytes(StandardCharsets.UTF_8));
                if (includeEditLog) {
                    writeZipEntry(zos, "edit-log.json", toJson(editLogRows).getBytes(StandardCharsets.UTF_8));
                }
            }
            zos.finish();
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to build company backup archive", ex);
        }
    }

    private static void writeZipEntry(ZipOutputStream zos, String name, byte[] bytes) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(0L);
        zos.putNextEntry(entry);
        zos.write(bytes);
        zos.closeEntry();
    }

    private byte[] resolveRestoreZipBytes(
        UUID companyId,
        CompanyDataOpsDtos.RestoreCompanyRequest request,
        byte[] uploadedZipBytes
    ) {
        if (uploadedZipBytes != null && uploadedZipBytes.length > 0) {
            if (uploadedZipBytes.length > MAX_RESTORE_ZIP_BYTES) {
                throw new MoneyCraftException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "MC-DATA-BACKUP-TOO-LARGE",
                    "Backup Archive Exceeds Maximum Size",
                    "Uploaded backup archive exceeds " + MAX_RESTORE_ZIP_BYTES + " bytes."
                );
            }
            return uploadedZipBytes;
        }
        if (request != null && request.backupZipBase64() != null && !request.backupZipBase64().isBlank()) {
            try {
                byte[] decoded = Base64.getMimeDecoder().decode(request.backupZipBase64().trim());
                if (decoded.length == 0 || decoded.length > MAX_RESTORE_ZIP_BYTES) {
                    throw new MoneyCraftException(
                        HttpStatus.BAD_REQUEST,
                        "MC-DATA-BACKUP-INVALID",
                        "Invalid Backup Archive Size",
                        "Decoded backup archive is empty or exceeds maximum allowed size."
                    );
                }
                return decoded;
            } catch (IllegalArgumentException ex) {
                throw new MoneyCraftException(
                    HttpStatus.BAD_REQUEST,
                    "MC-DATA-BACKUP-INVALID",
                    "Invalid Base64 Backup Archive",
                    "backupZipBase64 could not be decoded."
                );
            }
        }
        if (request != null && request.backupId() != null) {
            List<byte[]> stored = businessJdbcTemplate.query(
                "SELECT payload_zip FROM mc_company_backup_snapshot WHERE company_id = ? AND id = ?",
                (rs, rowNum) -> rs.getBytes("payload_zip"),
                companyId,
                request.backupId()
            );
            if (stored.isEmpty() || stored.getFirst() == null) {
                throw new MoneyCraftException(
                    HttpStatus.NOT_FOUND,
                    "MC-DATA-BACKUP-NOT-FOUND",
                    "Backup Snapshot Not Found",
                    "Backup snapshot " + request.backupId() + " was not found."
                );
            }
            return stored.getFirst();
        }
        throw new MoneyCraftException(
            HttpStatus.BAD_REQUEST,
            "MC-DATA-BACKUP-REQUIRED",
            "Backup Snapshot Source Required",
            "Provide backupId, backupZipBase64, or multipart file to restore."
        );
    }

    private ExtractedBackupArchive extractAndDecryptBackupZip(byte[] zipBytes, String decryptionPassword) {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        int count = 0;
        long totalBytes = 0L;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (name == null || name.isBlank() || name.contains("..")
                    || name.startsWith("/") || name.startsWith("\\")) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-DATA-BACKUP-ZIP-SLIP",
                        "Unsafe Path Inside Backup Archive",
                        "Backup archive contains disallowed path entry '" + name + "'."
                    );
                }
                if (name.toLowerCase(Locale.ROOT).endsWith(".lic")) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-DATA-BACKUP-FORBIDDEN-ENTRY",
                        "Forbidden File Inside Backup Archive",
                        "Backup archive contains a disallowed licensing artifact."
                    );
                }
                if (++count > MAX_RESTORE_ZIP_ENTRIES) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-DATA-BACKUP-TOO-MANY-ENTRIES",
                        "Backup Archive Entry Limit Exceeded",
                        "Backup archive exceeds maximum supported entry count."
                    );
                }
                if (!entry.isDirectory()) {
                    byte[] data = zis.readAllBytes();
                    totalBytes += data.length;
                    if (totalBytes > MAX_RESTORE_ZIP_BYTES * 2L) {
                        throw new MoneyCraftException(
                            HttpStatus.PAYLOAD_TOO_LARGE,
                            "MC-DATA-BACKUP-TOO-LARGE",
                            "Decompressed Backup Archive Too Large",
                            "Decompressed backup archive exceeds safety quota."
                        );
                    }
                    entries.put(name, data);
                }
                zis.closeEntry();
            }
        } catch (IOException ex) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-DATA-BACKUP-CORRUPT",
                "Invalid Backup ZIP Archive",
                "Backup bytes are not a valid ZIP archive: " + ex.getMessage()
            );
        }

        if (!entries.containsKey("manifest.json") || !entries.containsKey("company.json")) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-DATA-BACKUP-CORRUPT",
                "Incomplete Backup Archive",
                "Backup archive is missing manifest.json or company.json."
            );
        }

        try {
            JsonNode manifestNode = objectMapper.readTree(entries.get("manifest.json"));
            boolean encrypted = manifestNode.path("encrypted").asBoolean(false);
            CompanyDtos.CompanySummaryDto companyMeta = objectMapper.readValue(
                entries.get("company.json"),
                CompanyDtos.CompanySummaryDto.class
            );
            String jsonExContent;
            if (encrypted) {
                byte[] encMetaBytes = entries.get("encryption-meta.json");
                byte[] encBundle = entries.get("jsonex-bundle.enc");
                if (encMetaBytes == null || encBundle == null) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-DATA-BACKUP-CORRUPT",
                        "Corrupt Encrypted Backup Archive",
                        "Encrypted backup archive is missing encryption-meta.json or jsonex-bundle.enc."
                    );
                }
                JsonNode encMeta = objectMapper.readTree(encMetaBytes);
                byte[] salt = Base64.getDecoder().decode(encMeta.path("saltBase64").asString(""));
                byte[] decrypted = decryptBackupPayload(encBundle, decryptionPassword, salt, "jsonex-bundle.json");
                jsonExContent = new String(decrypted, StandardCharsets.UTF_8);
            } else {
                byte[] plainBundle = entries.get("jsonex-bundle.json");
                if (plainBundle == null) {
                    throw new MoneyCraftException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "MC-DATA-BACKUP-CORRUPT",
                        "Missing Backup Data Bundle",
                        "Backup archive is missing jsonex-bundle.json."
                    );
                }
                jsonExContent = new String(plainBundle, StandardCharsets.UTF_8);
            }
            return new ExtractedBackupArchive(companyMeta, jsonExContent);
        } catch (JacksonException ex) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-DATA-BACKUP-CORRUPT",
                "Corrupt Backup Metadata JSON",
                "Failed to parse backup metadata: " + ex.getMessage()
            );
        }
    }

    private SplitComputation computeSplitPlan(
        MoneyCraftPrincipal actor,
        CompanyDtos.CompanySummaryDto company,
        LocalDate splitDate
    ) {
        ExchangeDtos.DataVerificationReportDto verification = dataExchangeService.verifyCompanyData(actor, company.id());
        AuditVerifyResult audit = auditChainService.verifyAllStreams();
        boolean preCheckPassed = verification.unbalancedVoucherCount() == 0
            && new BigDecimal(verification.trialBalanceDifference()).compareTo(BigDecimal.ZERO) == 0
            && audit.verified();

        LocalDate period1End = splitDate.minusDays(1);
        ReportingDtos.TrialBalanceReportDto tbUpToSplit = financialStatementService.getTrialBalance(
            actor,
            company.id(),
            company.financialYearFrom(),
            period1End,
            false
        );

        SplitBalanceSummary balanceSummary = computeCarryForwardBalances(
            tbUpToSplit.ledgerRows(),
            company.currencyScale()
        );

        Integer openBills = businessJdbcTemplate.queryForObject(
            """
            SELECT COUNT(*) FROM (
                SELECT ledger_id, bill_name
                  FROM mc_bill_allocation
                 WHERE company_id = ?
                 GROUP BY ledger_id, bill_name
                HAVING SUM(CASE WHEN side = 'DR' THEN amount ELSE -amount END) <> 0
            ) open_bills
            """,
            Integer.class,
            company.id()
        );
        Integer openBatches = businessJdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM mc_stock_batch WHERE company_id = ? AND closing_qty <> 0",
            Integer.class,
            company.id()
        );

        return new SplitComputation(
            preCheckPassed,
            verification,
            audit.verified(),
            balanceSummary.carryForwardLedgers(),
            openBills == null ? 0 : openBills,
            openBatches == null ? 0 : openBatches,
            balanceSummary.openingTbDr(),
            balanceSummary.openingTbCr(),
            balanceSummary.variance()
        );
    }

    private static ExchangeDtos.JsonExDataDto buildPeriod2CarryForwardBundle(
        ExchangeDtos.JsonExDataDto basePeriod2Data,
        List<CompanyDataOpsDtos.CarryForwardLedgerDto> carryForwardLedgers
    ) {
        Map<String, CompanyDataOpsDtos.CarryForwardLedgerDto> carryByLowerName = new LinkedHashMap<>();
        for (CompanyDataOpsDtos.CarryForwardLedgerDto cf : carryForwardLedgers) {
            carryByLowerName.put(cf.ledgerName().toLowerCase(Locale.ROOT), cf);
        }

        List<ExchangeDtos.JsonExLedgerDto> adjustedLedgers = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        if (basePeriod2Data.ledgers() != null) {
            for (ExchangeDtos.JsonExLedgerDto led : basePeriod2Data.ledgers()) {
                String key = led.name().toLowerCase(Locale.ROOT);
                seen.add(key);
                CompanyDataOpsDtos.CarryForwardLedgerDto cf = carryByLowerName.get(key);
                BigDecimal openAmt = BigDecimal.ZERO;
                String openSide = "DR";
                if (cf != null) {
                    BigDecimal dr = new BigDecimal(cf.openingDebit());
                    BigDecimal cr = new BigDecimal(cf.openingCredit());
                    if (dr.compareTo(BigDecimal.ZERO) > 0) {
                        openAmt = dr;
                        openSide = "DR";
                    } else if (cr.compareTo(BigDecimal.ZERO) > 0) {
                        openAmt = cr;
                        openSide = "CR";
                    }
                }
                adjustedLedgers.add(new ExchangeDtos.JsonExLedgerDto(
                    led.guid(),
                    led.name(),
                    led.groupName(),
                    openAmt.toPlainString(),
                    openSide,
                    led.maintainBalancesBillByBill(),
                    led.gstin(),
                    led.stateName(),
                    led.taxType(),
                    led.dutyHead()
                ));
            }
        }
        for (CompanyDataOpsDtos.CarryForwardLedgerDto cf : carryForwardLedgers) {
            String key = cf.ledgerName().toLowerCase(Locale.ROOT);
            if (!seen.contains(key)) {
                BigDecimal dr = new BigDecimal(cf.openingDebit());
                BigDecimal cr = new BigDecimal(cf.openingCredit());
                BigDecimal openAmt = dr.compareTo(BigDecimal.ZERO) > 0 ? dr : cr;
                String openSide = dr.compareTo(BigDecimal.ZERO) > 0 ? "DR" : "CR";
                adjustedLedgers.add(new ExchangeDtos.JsonExLedgerDto(
                    null,
                    cf.ledgerName(),
                    cf.groupName(),
                    openAmt.toPlainString(),
                    openSide,
                    false,
                    null,
                    null,
                    null,
                    null
                ));
            }
        }

        return new ExchangeDtos.JsonExDataDto(
            basePeriod2Data.groups(),
            basePeriod2Data.uoms(),
            basePeriod2Data.godowns(),
            basePeriod2Data.stockGroups(),
            basePeriod2Data.stockItems(),
            List.copyOf(adjustedLedgers),
            basePeriod2Data.vouchers()
        );
    }

    private int countDriftedPeriodRollups(UUID companyId) {
        Integer drifted = businessJdbcTemplate.queryForObject(
            """
            WITH expected AS (
                SELECT e.period_id,
                       e.ledger_id,
                       COALESCE(SUM(CASE WHEN e.side = 'DR' THEN e.base_currency_amount ELSE 0 END), 0) AS dr_sum,
                       COALESCE(SUM(CASE WHEN e.side = 'CR' THEN e.base_currency_amount ELSE 0 END), 0) AS cr_sum,
                       COUNT(*) AS cnt
                  FROM mc_entry e
                  JOIN mc_journal j ON j.company_id = e.company_id AND j.id = e.journal_id
                 WHERE e.company_id = ? AND j.status = 'POSTED'
                 GROUP BY e.period_id, e.ledger_id
            ),
            actual AS (
                SELECT period_id, ledger_id, dr_total, cr_total, entry_count
                  FROM mc_ledger_period_bal
                 WHERE company_id = ?
            )
            SELECT COUNT(*)
              FROM expected ex
              FULL OUTER JOIN actual ac
                ON ac.period_id = ex.period_id AND ac.ledger_id = ex.ledger_id
             WHERE COALESCE(ex.dr_sum, 0) <> COALESCE(ac.dr_total, 0)
                OR COALESCE(ex.cr_sum, 0) <> COALESCE(ac.cr_total, 0)
                OR COALESCE(ex.cnt, 0) <> COALESCE(ac.entry_count, 0)
            """,
            Integer.class,
            companyId,
            companyId
        );
        return drifted == null ? 0 : drifted;
    }

    private void rebuildPeriodRollupsFromEntries(UUID companyId) {
        businessJdbcTemplate.update(
            """
            UPDATE mc_ledger_period_bal
               SET dr_total = 0,
                   cr_total = 0,
                   entry_count = 0,
                   updated_at = clock_timestamp()
             WHERE company_id = ?
            """,
            companyId
        );
        businessJdbcTemplate.update(
            """
            INSERT INTO mc_ledger_period_bal (company_id, period_id, ledger_id, dr_total, cr_total, entry_count)
            SELECT e.company_id,
                   e.period_id,
                   e.ledger_id,
                   COALESCE(SUM(CASE WHEN e.side = 'DR' THEN e.base_currency_amount ELSE 0 END), 0),
                   COALESCE(SUM(CASE WHEN e.side = 'CR' THEN e.base_currency_amount ELSE 0 END), 0),
                   COUNT(*)
              FROM mc_entry e
              JOIN mc_journal j ON j.company_id = e.company_id AND j.id = e.journal_id
             WHERE e.company_id = ? AND j.status = 'POSTED'
             GROUP BY e.company_id, e.period_id, e.ledger_id
            ON CONFLICT (company_id, period_id, ledger_id) DO UPDATE
               SET dr_total = EXCLUDED.dr_total,
                   cr_total = EXCLUDED.cr_total,
                   entry_count = EXCLUDED.entry_count,
                   updated_at = clock_timestamp()
            """,
            companyId
        );
    }

    private SequenceWatermarkLag detectSequenceWatermarkLag(UUID companyId) {
        List<SequenceWatermarkLag> rows = businessJdbcTemplate.query(
            """
            SELECT c.next_master_seq_id,
                   c.next_alter_id,
                   COALESCE((SELECT MAX(master_id) FROM mc_edit_log_version WHERE company_id = c.id), 0) AS max_m,
                   COALESCE((SELECT MAX(alter_id) FROM mc_edit_log_version WHERE company_id = c.id), 0) AS max_a
              FROM mc_company c
             WHERE c.id = ?
            """,
            (rs, rowNum) -> new SequenceWatermarkLag(
                rs.getLong("next_master_seq_id"),
                rs.getLong("next_alter_id"),
                rs.getLong("max_m"),
                rs.getLong("max_a")
            ),
            companyId
        );
        return rows.isEmpty() ? new SequenceWatermarkLag(1L, 1L, 0L, 0L) : rows.getFirst();
    }

    private void advanceCompanySequenceWatermarks(UUID companyId, SequenceWatermarkLag lag) {
        long nextMaster = Math.max(lag.nextMasterSeqId(), lag.maxEditMasterId() + 1L);
        long nextAlter = Math.max(lag.nextAlterId(), lag.maxEditAlterId() + 1L);
        businessJdbcTemplate.update(
            """
            UPDATE mc_company
               SET next_master_seq_id = ?,
                   next_alter_id = ?,
                   updated_at = clock_timestamp()
             WHERE id = ?
            """,
            nextMaster,
            nextAlter,
            companyId
        );
    }

    private List<Map<String, Object>> loadEditLogRows(UUID companyId) {
        return businessJdbcTemplate.query(
            """
            SELECT id, entity_type, entity_id, master_id, alter_id, version_no, operation,
                   actor_username, occurred_at, voucher_number_snapshot, voucher_date_snapshot,
                   canonical_snapshot::text AS snapshot_json, changed_fields::text AS changed_json
              FROM mc_edit_log_version
             WHERE company_id = ?
             ORDER BY occurred_at ASC, version_no ASC
            """,
            (rs, rowNum) -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", rs.getObject("id", UUID.class).toString());
                m.put("entityType", rs.getString("entity_type"));
                m.put("entityId", rs.getObject("entity_id", UUID.class).toString());
                m.put("masterId", rs.getLong("master_id"));
                m.put("alterId", rs.getLong("alter_id"));
                m.put("versionNo", rs.getLong("version_no"));
                m.put("operation", rs.getString("operation"));
                m.put("actorUsername", rs.getString("actor_username"));
                m.put("occurredAt", rs.getTimestamp("occurred_at").toInstant().toString());
                m.put("voucherNumberSnapshot", rs.getString("voucher_number_snapshot"));
                LocalDate vd = rs.getObject("voucher_date_snapshot", LocalDate.class);
                m.put("voucherDateSnapshot", vd == null ? null : vd.toString());
                m.put("canonicalSnapshot", rs.getString("snapshot_json"));
                m.put("changedFields", rs.getString("changed_json"));
                return m;
            },
            companyId
        );
    }

    private static CompanyDtos.CreateOrUpdateCompanyRequest buildCloneCompanyRequest(
        CompanyDtos.CompanySummaryDto base,
        String newCode,
        String newLegalName,
        LocalDate fyFrom,
        LocalDate booksFrom
    ) {
        return new CompanyDtos.CreateOrUpdateCompanyRequest(
            newCode,
            newLegalName,
            newLegalName,
            base.addressLines(),
            base.countryCode(),
            base.stateCode(),
            base.stateName(),
            base.pinCode(),
            base.telephone(),
            base.email(),
            base.website(),
            null,
            base.cin(),
            base.baseCurrencyCode(),
            base.currencySymbol(),
            base.currencyScale(),
            fyFrom,
            booksFrom,
            null,
            base.tcsEnabled(),
            base.payrollEnabled(),
            base.features(),
            base.tan()
        );
    }

    private static void validateSplitDate(CompanyDtos.CompanySummaryDto company, LocalDate splitDate) {
        if (company.financialYearFrom() != null && !splitDate.isAfter(company.financialYearFrom())) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-DATA-SPLIT-DATE-INVALID",
                "Split Date Must Be After Financial Year Start",
                "splitDate (" + splitDate + ") must be strictly after company financialYearFrom ("
                    + company.financialYearFrom() + ")."
            );
        }
    }

    private static String normalizeSplitCompanyCode(String requested, String baseCode, String suffix) {
        String code = (requested == null || requested.isBlank())
            ? generateUniqueCompanyCode(baseCode, suffix)
            : requested.trim().toUpperCase(Locale.ROOT);
        validateCompanyCode(code);
        return code;
    }

    private static String generateUniqueCompanyCode(String baseCode, String suffix) {
        String cleanBase = (baseCode == null ? "MC" : baseCode.replaceAll("[^A-Za-z0-9_-]", ""))
            .toUpperCase(Locale.ROOT);
        if (cleanBase.isEmpty()) {
            cleanBase = "MC";
        }
        String rand = Integer.toHexString(SECURE_RANDOM.nextInt(0xFFFF)).toUpperCase(Locale.ROOT);
        int maxBase = Math.max(1, 24 - suffix.length() - rand.length() - 2);
        if (cleanBase.length() > maxBase) {
            cleanBase = cleanBase.substring(0, maxBase);
        }
        return cleanBase + "_" + suffix + "_" + rand;
    }

    private static void validateCompanyCode(String code) {
        if (code == null || !COMPANY_CODE_PATTERN.matcher(code).matches()) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-COMPANY-CODE-INVALID",
                "Invalid Target Company Code",
                "Target company code '" + code + "' must match ^[A-Za-z0-9_-]{1,24}$."
            );
        }
    }

    private static BigDecimal parseScaledOrZero(String raw, int scale) {
        if (raw == null || raw.isBlank()) {
            return BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY);
        }
        return new BigDecimal(raw.trim()).setScale(scale, RoundingMode.UNNECESSARY);
    }

    private Map<String, Object> buildSplitSummaryMap(SplitComputation plan, String p1Code, String p2Code) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("preCheckPassed", plan.preCheckPassed());
        summary.put("auditChainVerified", plan.auditChainVerified());
        summary.put("unbalancedVoucherCount", plan.verification().unbalancedVoucherCount());
        summary.put("trialBalanceDifference", plan.verification().trialBalanceDifference());
        summary.put("period1CompanyCode", p1Code);
        summary.put("period2CompanyCode", p2Code);
        summary.put("carryForwardLedgerCount", plan.carryForwardLedgers().size());
        summary.put("carryForwardBillCount", plan.carryForwardBillCount());
        summary.put("carryForwardBatchCount", plan.carryForwardBatchCount());
        return summary;
    }

    private CompanyDataOpsDtos.BackupSnapshotDto loadBackupSummary(UUID companyId, UUID backupId) {
        return businessJdbcTemplate.queryForObject(
            """
            SELECT id, company_id, label, format, include_edit_log, encrypted,
                   sha256_hex, size_bytes, record_counts_json::text AS counts_json,
                   status, created_by, created_at
              FROM mc_company_backup_snapshot
             WHERE company_id = ? AND id = ?
            """,
            (rs, rowNum) -> mapBackupSummaryRow(rs),
            companyId,
            backupId
        );
    }

    private CompanyDataOpsDtos.BackupSnapshotDto mapBackupSummaryRow(ResultSet rs) throws SQLException {
        return new CompanyDataOpsDtos.BackupSnapshotDto(
            rs.getObject("id", UUID.class),
            rs.getObject("company_id", UUID.class),
            rs.getString("label"),
            rs.getString("format"),
            rs.getBoolean("include_edit_log"),
            rs.getBoolean("encrypted"),
            rs.getString("sha256_hex"),
            rs.getLong("size_bytes"),
            parseIntMap(rs.getString("counts_json")),
            rs.getString("status"),
            rs.getObject("created_by", UUID.class),
            rs.getTimestamp("created_at").toInstant()
        );
    }

    private CompanyDataOpsDtos.SplitJobDto loadSplitJobDto(
        UUID companyId,
        UUID jobId,
        List<CompanyDataOpsDtos.CarryForwardLedgerDto> carryForwardLedgers
    ) {
        return businessJdbcTemplate.queryForObject(
            """
            SELECT id, company_id, split_date, period1_company_id, period1_company_code,
                   period2_company_id, period2_company_code,
                   carry_forward_ledger_count, carry_forward_bill_count, carry_forward_batch_count,
                   opening_tb_dr, opening_tb_cr, variance_amount,
                   status, summary_json::text AS summary_json, created_by, created_at, completed_at
              FROM mc_company_split_job
             WHERE company_id = ? AND id = ?
            """,
            (rs, rowNum) -> mapSplitJobRow(rs, carryForwardLedgers),
            companyId,
            jobId
        );
    }

    private CompanyDataOpsDtos.SplitJobDto mapSplitJobRow(
        ResultSet rs,
        List<CompanyDataOpsDtos.CarryForwardLedgerDto> carryForwardLedgers
    ) throws SQLException {
        Map<String, Object> summary = parseObjectMap(rs.getString("summary_json"));
        boolean preCheck = Boolean.TRUE.equals(summary.get("preCheckPassed"));
        Timestamp completedTs = rs.getTimestamp("completed_at");
        return new CompanyDataOpsDtos.SplitJobDto(
            rs.getObject("id", UUID.class),
            rs.getObject("company_id", UUID.class),
            rs.getObject("split_date", LocalDate.class),
            rs.getObject("period1_company_id", UUID.class),
            rs.getString("period1_company_code"),
            rs.getObject("period2_company_id", UUID.class),
            rs.getString("period2_company_code"),
            rs.getInt("carry_forward_ledger_count"),
            rs.getInt("carry_forward_bill_count"),
            rs.getInt("carry_forward_batch_count"),
            rs.getBigDecimal("opening_tb_dr").toPlainString(),
            rs.getBigDecimal("opening_tb_cr").toPlainString(),
            rs.getBigDecimal("variance_amount").toPlainString(),
            rs.getString("status"),
            preCheck,
            carryForwardLedgers == null ? List.of() : carryForwardLedgers,
            summary,
            rs.getObject("created_by", UUID.class),
            rs.getTimestamp("created_at").toInstant(),
            completedTs == null ? null : completedTs.toInstant()
        );
    }

    private CompanyDataOpsDtos.DataRepairRunDto loadRepairRunDto(UUID companyId, UUID runId) {
        return businessJdbcTemplate.queryForObject(
            """
            SELECT id, company_id, mode, issues_found_count, issues_repaired_count,
                   unfixable_count, status, findings_json::text AS findings_json,
                   audit_chain_verified, created_by, created_at, completed_at
              FROM mc_data_repair_run
             WHERE company_id = ? AND id = ?
            """,
            (rs, rowNum) -> mapRepairRunRow(rs),
            companyId,
            runId
        );
    }

    private CompanyDataOpsDtos.DataRepairRunDto mapRepairRunRow(ResultSet rs) throws SQLException {
        Timestamp completedTs = rs.getTimestamp("completed_at");
        return new CompanyDataOpsDtos.DataRepairRunDto(
            rs.getObject("id", UUID.class),
            rs.getObject("company_id", UUID.class),
            rs.getString("mode"),
            rs.getInt("issues_found_count"),
            rs.getInt("issues_repaired_count"),
            rs.getInt("unfixable_count"),
            rs.getString("status"),
            rs.getBoolean("audit_chain_verified"),
            parseFindings(rs.getString("findings_json")),
            rs.getObject("created_by", UUID.class),
            rs.getTimestamp("created_at").toInstant(),
            completedTs == null ? null : completedTs.toInstant()
        );
    }

    private Map<String, Integer> parseIntMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Integer>>() { });
        } catch (JacksonException ignored) {
            return Map.of();
        }
    }

    private Map<String, Object> parseObjectMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() { });
        } catch (JacksonException ignored) {
            return Map.of();
        }
    }

    private List<CompanyDataOpsDtos.DataRepairFindingDto> parseFindings(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(
                json,
                new TypeReference<List<CompanyDataOpsDtos.DataRepairFindingDto>>() { }
            );
        } catch (JacksonException ignored) {
            return List.of();
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize Data Ops JSON", ex);
        }
    }

    public record DownloadedBackup(byte[] content, String sha256Hex, String fileName) {
    }

    public record SplitBalanceSummary(
        List<CompanyDataOpsDtos.CarryForwardLedgerDto> carryForwardLedgers,
        BigDecimal openingTbDr,
        BigDecimal openingTbCr,
        BigDecimal variance
    ) {
    }

    private record SnapshotCapture(
        ExchangeDtos.JsonExExportResponseDto jsonEx,
        List<Map<String, Object>> editLogRows
    ) {
    }

    private record ExtractedBackupArchive(
        CompanyDtos.CompanySummaryDto companyMeta,
        String jsonExContent
    ) {
    }

    private record BackupBinaryRow(
        UUID id,
        String label,
        String sha256Hex,
        byte[] payloadZip
    ) {
    }

    private record SplitComputation(
        boolean preCheckPassed,
        ExchangeDtos.DataVerificationReportDto verification,
        boolean auditChainVerified,
        List<CompanyDataOpsDtos.CarryForwardLedgerDto> carryForwardLedgers,
        int carryForwardBillCount,
        int carryForwardBatchCount,
        BigDecimal openingTbDr,
        BigDecimal openingTbCr,
        BigDecimal variance
    ) {
    }

    private record SequenceWatermarkLag(
        long nextMasterSeqId,
        long nextAlterId,
        long maxEditMasterId,
        long maxEditAlterId
    ) {
        boolean hasLag() {
            return nextMasterSeqId <= maxEditMasterId || nextAlterId <= maxEditAlterId;
        }
    }
}
