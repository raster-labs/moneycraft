package com.raster.moneycraft.exchange.web;

import com.raster.moneycraft.exchange.dto.CompanyDataOpsDtos;
import com.raster.moneycraft.exchange.service.CompanyDataOpsService;
import com.raster.moneycraft.foundation.auth.StepUpAuthService;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.foundation.security.RbacAuthorizationService;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Alt+Y Company Data Operations REST Controller (WF-DAT-001..004 / W8-SRV-014):
 * Backup, Restore, Split Financial Year, and Non-Destructive Data Verification & Safe Repair.
 */
@RestController
@RequestMapping("/api/v1/companies/{companyId}/data")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class CompanyDataOpsController {

    private final CompanyDataOpsService dataOpsService;
    private final RbacAuthorizationService rbacGuard;

    public CompanyDataOpsController(
        CompanyDataOpsService dataOpsService,
        RbacAuthorizationService rbacGuard
    ) {
        this.dataOpsService = dataOpsService;
        this.rbacGuard = rbacGuard;
    }

    @PostMapping("/backups")
    public ResponseEntity<CompanyDataOpsDtos.BackupSnapshotDto> createCompanyBackup(
        @PathVariable("companyId") UUID companyId,
        @RequestBody(required = false) CompanyDataOpsDtos.CreateBackupRequest request
    ) {
        MoneyCraftPrincipal actor = rbacGuard.requireAuthenticatedPrincipal();
        CompanyDataOpsDtos.BackupSnapshotDto created = dataOpsService.createBackup(actor, companyId, request);
        return ResponseEntity.status(HttpStatus.CREATED)
            .header("X-MoneyCraft-SHA256", created.sha256Hex())
            .body(created);
    }

    @GetMapping("/backups")
    public List<CompanyDataOpsDtos.BackupSnapshotDto> listCompanyBackups(
        @PathVariable("companyId") UUID companyId
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        return dataOpsService.listBackups(principal, companyId);
    }

    @GetMapping("/backups/{backupId}/download")
    public ResponseEntity<byte[]> downloadCompanyBackup(
        @PathVariable("companyId") UUID companyId,
        @PathVariable("backupId") UUID backupId
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        CompanyDataOpsService.DownloadedBackup downloaded =
            dataOpsService.downloadBackup(principal, companyId, backupId);
        return ResponseEntity.ok()
            .header("X-MoneyCraft-SHA256", downloaded.sha256Hex())
            .header(
                HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(downloaded.fileName()).build().toString()
            )
            .contentType(MediaType.parseMediaType("application/zip"))
            .body(downloaded.content());
    }

    @PostMapping(
        path = "/restore",
        consumes = {MediaType.APPLICATION_JSON_VALUE, "application/*+json"}
    )
    public CompanyDataOpsDtos.RestoreCompanyResultDto restoreCompanyFromJson(
        @PathVariable("companyId") UUID companyId,
        @RequestHeader(value = "X-Step-Up-Proof", required = false) String stepUpProof,
        @RequestHeader(value = "X-MoneyCraft-StepUp-Token", required = false) String stepUpToken,
        @RequestHeader(value = "X-Step-Up-Intent", required = false) String stepUpIntent,
        @RequestBody CompanyDataOpsDtos.RestoreCompanyRequest request
    ) {
        MoneyCraftPrincipal actor = rbacGuard.requireAuthenticatedPrincipal();
        UUID stepUpId = StepUpAuthService.resolveStepUpIntentId(stepUpProof, stepUpToken, stepUpIntent);
        return dataOpsService.restoreCompany(actor, companyId, stepUpId, request, null);
    }

    @PostMapping(path = "/restore", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public CompanyDataOpsDtos.RestoreCompanyResultDto restoreCompanyFromMultipart(
        @PathVariable("companyId") UUID companyId,
        @RequestHeader(value = "X-Step-Up-Proof", required = false) String stepUpProof,
        @RequestHeader(value = "X-MoneyCraft-StepUp-Token", required = false) String stepUpToken,
        @RequestHeader(value = "X-Step-Up-Intent", required = false) String stepUpIntent,
        @RequestParam("file") MultipartFile file,
        @RequestParam(name = "mode", defaultValue = "NEW_COMPANY") String mode,
        @RequestParam(name = "targetCompanyCode", required = false) String targetCompanyCode,
        @RequestParam(name = "targetCompanyLegalName", required = false) String targetCompanyLegalName,
        @RequestParam(name = "decryptionPassword", required = false) String decryptionPassword,
        @RequestParam(name = "confirmOverwriteCode", required = false) String confirmOverwriteCode,
        @RequestParam(name = "expectedSha256Hex", required = false) String expectedSha256Hex
    ) {
        MoneyCraftPrincipal actor = rbacGuard.requireAuthenticatedPrincipal();
        UUID stepUpId = StepUpAuthService.resolveStepUpIntentId(stepUpProof, stepUpToken, stepUpIntent);
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-DATA-BACKUP-READ-FAILED",
                "Failed to Read Uploaded Backup Archive",
                "Could not read uploaded .mcbak.zip archive bytes."
            );
        }
        CompanyDataOpsDtos.RestoreCompanyRequest req = new CompanyDataOpsDtos.RestoreCompanyRequest(
            null,
            null,
            mode,
            targetCompanyCode,
            targetCompanyLegalName,
            decryptionPassword,
            confirmOverwriteCode,
            expectedSha256Hex
        );
        return dataOpsService.restoreCompany(actor, companyId, stepUpId, req, bytes);
    }

    @PostMapping("/split/preview")
    public CompanyDataOpsDtos.SplitJobDto previewCompanySplit(
        @PathVariable("companyId") UUID companyId,
        @RequestBody CompanyDataOpsDtos.SplitPreviewRequest request
    ) {
        MoneyCraftPrincipal actor = rbacGuard.requireAuthenticatedPrincipal();
        return dataOpsService.previewSplit(actor, companyId, request);
    }

    @PostMapping("/split")
    public ResponseEntity<CompanyDataOpsDtos.SplitJobDto> executeCompanySplit(
        @PathVariable("companyId") UUID companyId,
        @RequestHeader(value = "X-Step-Up-Proof", required = false) String stepUpProof,
        @RequestHeader(value = "X-MoneyCraft-StepUp-Token", required = false) String stepUpToken,
        @RequestHeader(value = "X-Step-Up-Intent", required = false) String stepUpIntent,
        @RequestBody CompanyDataOpsDtos.SplitExecuteRequest request
    ) {
        MoneyCraftPrincipal actor = rbacGuard.requireAuthenticatedPrincipal();
        UUID stepUpId = StepUpAuthService.resolveStepUpIntentId(stepUpProof, stepUpToken, stepUpIntent);
        CompanyDataOpsDtos.SplitJobDto executed = dataOpsService.executeSplit(actor, companyId, stepUpId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(executed);
    }

    @GetMapping("/splits")
    public List<CompanyDataOpsDtos.SplitJobDto> listCompanySplits(
        @PathVariable("companyId") UUID companyId
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        return dataOpsService.listSplitJobs(principal, companyId);
    }

    @PostMapping("/repair")
    public ResponseEntity<CompanyDataOpsDtos.DataRepairRunDto> runCompanyDataRepair(
        @PathVariable("companyId") UUID companyId,
        @RequestBody(required = false) CompanyDataOpsDtos.DataRepairRequest request
    ) {
        MoneyCraftPrincipal actor = rbacGuard.requireAuthenticatedPrincipal();
        CompanyDataOpsDtos.DataRepairRunDto result = dataOpsService.runDataRepair(actor, companyId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    @GetMapping("/repairs")
    public List<CompanyDataOpsDtos.DataRepairRunDto> listCompanyDataRepairs(
        @PathVariable("companyId") UUID companyId
    ) {
        MoneyCraftPrincipal principal = rbacGuard.requireAuthenticatedPrincipal();
        return dataOpsService.listRepairRuns(principal, companyId);
    }
}
