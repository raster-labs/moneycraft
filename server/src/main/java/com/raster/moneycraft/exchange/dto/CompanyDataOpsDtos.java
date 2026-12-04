package com.raster.moneycraft.exchange.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Wave 8 Alt+Y Company Data Operations DTOs (WF-DAT-001..004 / W8-SRV-014):
 * Backup, Restore, Split Financial Year, and Non-Destructive Verify / Safe Repair.
 */
public final class CompanyDataOpsDtos {

    private CompanyDataOpsDtos() {
    }

    public record CreateBackupRequest(
        String label,
        Boolean includeEditLog,
        String encryptWithPassword
    ) {
    }

    public record BackupSnapshotDto(
        UUID id,
        UUID companyId,
        String label,
        String format,
        boolean includeEditLog,
        boolean encrypted,
        String sha256Hex,
        long sizeBytes,
        Map<String, Integer> recordCounts,
        String status,
        UUID createdBy,
        Instant createdAt
    ) {
    }

    public record RestoreCompanyRequest(
        UUID backupId,
        String backupZipBase64,
        String mode,
        String targetCompanyCode,
        String targetCompanyLegalName,
        String decryptionPassword,
        String confirmOverwriteCode,
        String expectedSha256Hex
    ) {
    }

    public record RestoreCompanyResultDto(
        UUID restoredCompanyId,
        String restoredCompanyCode,
        String mode,
        String verifiedSha256Hex,
        UUID safetyPreRestoreBackupId,
        int importedGroups,
        int importedLedgers,
        int importedStockItems,
        int importedVouchers,
        String trialBalanceDifference,
        boolean balanced,
        Instant restoredAt
    ) {
    }

    public record SplitPreviewRequest(
        LocalDate splitDate,
        String period1CompanyCode,
        String period2CompanyCode,
        String period1LegalName,
        String period2LegalName
    ) {
    }

    public record SplitExecuteRequest(
        LocalDate splitDate,
        String period1CompanyCode,
        String period2CompanyCode,
        String period1LegalName,
        String period2LegalName,
        UUID previewJobId
    ) {
    }

    public record CarryForwardLedgerDto(
        UUID sourceLedgerId,
        String ledgerName,
        String groupName,
        String nature,
        String openingDebit,
        String openingCredit
    ) {
    }

    public record SplitJobDto(
        UUID id,
        UUID companyId,
        LocalDate splitDate,
        UUID period1CompanyId,
        String period1CompanyCode,
        UUID period2CompanyId,
        String period2CompanyCode,
        int carryForwardLedgerCount,
        int carryForwardBillCount,
        int carryForwardBatchCount,
        String openingTbDr,
        String openingTbCr,
        String varianceAmount,
        String status,
        boolean preCheckPassed,
        List<CarryForwardLedgerDto> carryForwardLedgers,
        Map<String, Object> summary,
        UUID createdBy,
        Instant createdAt,
        Instant completedAt
    ) {
    }

    public record DataRepairRequest(
        String mode
    ) {
    }

    public record DataRepairFindingDto(
        String code,
        String severity,
        String category,
        String message,
        boolean repairable,
        boolean repaired
    ) {
    }

    public record DataRepairRunDto(
        UUID id,
        UUID companyId,
        String mode,
        int issuesFoundCount,
        int issuesRepairedCount,
        int unfixableCount,
        String status,
        boolean auditChainVerified,
        List<DataRepairFindingDto> findings,
        UUID createdBy,
        Instant createdAt,
        Instant completedAt
    ) {
    }
}
