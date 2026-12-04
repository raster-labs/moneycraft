package com.raster.moneycraft.migration.web;

import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.foundation.security.MoneyCraftPrincipal;
import com.raster.moneycraft.migration.dto.MigrationDtos;
import com.raster.moneycraft.migration.service.Tally1800MigrationService;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * REST endpoints for legacy .1800 company snapshot staging (allowlisted path or multipart .zip upload),
 * reconciliation proof inspection, staged records preview, atomic zero-variance promotion, and cancellation.
 */
@RestController
@RequestMapping("/api/v1/companies/{companyId}/imports")
public class MigrationController {

    private final Tally1800MigrationService migrationService;

    public MigrationController(Tally1800MigrationService migrationService) {
        this.migrationService = migrationService;
    }

    @GetMapping
    public ResponseEntity<List<MigrationDtos.ImportJobSummaryDto>> listImportJobs(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId
    ) {
        return ResponseEntity.ok(migrationService.listImportJobs(principal, companyId));
    }

    @PostMapping({"/legacy-1800/stage", "/tally-1800/stage"})
    public ResponseEntity<MigrationDtos.ImportJobProofDto> stageLegacy1800(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestBody MigrationDtos.StageTally1800Request request
    ) {
        MigrationDtos.ImportJobProofDto proof = migrationService.stageLegacy1800(principal, companyId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(proof);
    }

    @PostMapping(
        path = {"/legacy-1800/stage-upload", "/tally-1800/stage-upload"},
        consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<MigrationDtos.ImportJobProofDto> stageLegacy1800Upload(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @RequestParam("file") MultipartFile file,
        @RequestParam(name = "label", required = false) String label
    ) {
        if (file == null || file.isEmpty()) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-MIG-UPLOAD-EMPTY",
                "Snapshot Archive Required",
                "Upload a non-empty .zip archive containing legacy .1800 snapshot files."
            );
        }
        byte[] zipBytes;
        try {
            zipBytes = file.getBytes();
        } catch (IOException ex) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-MIG-UPLOAD-READ-FAILED",
                "Failed to Read Uploaded Snapshot Archive",
                "Could not read uploaded .zip snapshot archive bytes."
            );
        }
        String fileName = file.getOriginalFilename() == null ? "snapshot.zip" : file.getOriginalFilename();
        MigrationDtos.ImportJobProofDto proof = migrationService.stageLegacy1800ZipUpload(
            principal,
            companyId,
            fileName,
            zipBytes,
            label
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(proof);
    }

    @GetMapping("/{jobId}/proof")
    public ResponseEntity<MigrationDtos.ImportJobProofDto> getImportJobProof(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID jobId
    ) {
        return ResponseEntity.ok(migrationService.getImportJobProof(principal, companyId, jobId));
    }

    @GetMapping("/{jobId}/records")
    public ResponseEntity<MigrationDtos.ImportStagingRecordsPageDto> listStagingRecords(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID jobId,
        @RequestParam(name = "entityType", required = false) String entityType,
        @RequestParam(name = "status", required = false) String status,
        @RequestParam(name = "limit", defaultValue = "100") int limit,
        @RequestParam(name = "offset", defaultValue = "0") int offset
    ) {
        return ResponseEntity.ok(
            migrationService.listStagingRecords(principal, companyId, jobId, entityType, status, limit, offset)
        );
    }

    @PostMapping("/{jobId}/commit")
    public ResponseEntity<MigrationDtos.ImportJobProofDto> commitImportJob(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID jobId
    ) {
        return ResponseEntity.ok(migrationService.commitImportJob(principal, companyId, jobId));
    }

    @PostMapping("/{jobId}/cancel")
    public ResponseEntity<MigrationDtos.ImportJobProofDto> cancelImportJob(
        @AuthenticationPrincipal MoneyCraftPrincipal principal,
        @PathVariable UUID companyId,
        @PathVariable UUID jobId,
        @RequestBody(required = false) MigrationDtos.CancelImportJobRequest request
    ) {
        String reason = request == null ? null : request.reason();
        return ResponseEntity.ok(migrationService.cancelImportJob(principal, companyId, jobId, reason));
    }
}
