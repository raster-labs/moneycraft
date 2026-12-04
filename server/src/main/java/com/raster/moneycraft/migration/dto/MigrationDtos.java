package com.raster.moneycraft.migration.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Legacy .1800 company snapshot staging, reconciliation proof, and promotion wire contracts.
 * All monetary amounts and variances are serialized as exact fixed-point strings.
 */
public final class MigrationDtos {

    private MigrationDtos() {
    }

    public record StageLegacy1800Request(
        String snapshotDirectoryPath,
        String companionXmlDirectoryPath,
        String label
    ) {
        public StageLegacy1800Request(String snapshotDirectoryPath, String companionXmlDirectoryPath) {
            this(snapshotDirectoryPath, companionXmlDirectoryPath, null);
        }
    }

    public record StageTally1800Request(
        String snapshotDirectoryPath,
        String companionXmlDirectoryPath,
        String label
    ) {
        public StageTally1800Request(String snapshotDirectoryPath, String companionXmlDirectoryPath) {
            this(snapshotDirectoryPath, companionXmlDirectoryPath, null);
        }
    }

    public record CancelImportJobRequest(
        String reason
    ) {
    }

    public record LedgerLevelDiffItemDto(
        String ledgerName,
        String groupName,
        String openingDebit,
        String openingCredit,
        String periodDebit,
        String periodCredit,
        String sourceClosingDebit,
        String sourceClosingCredit,
        String stagedClosingDebit,
        String stagedClosingCredit,
        String varianceDebit,
        String varianceCredit,
        boolean zeroVariance
    ) {
    }

    public record ImportStagingRecordDto(
        UUID id,
        long recordSeq,
        String sourceStoreName,
        String entityType,
        Long sourceMasterId,
        Long sourceAlterId,
        String sourceGuid,
        String sourceName,
        String validationStatus,
        List<String> validationErrors,
        UUID promotedEntityId,
        Map<String, Object> payload,
        Instant createdAt
    ) {
    }

    public record ImportStagingRecordsPageDto(
        UUID jobId,
        String entityTypeFilter,
        String statusFilter,
        int limit,
        int offset,
        long totalCount,
        List<ImportStagingRecordDto> records
    ) {
    }

    public record ImportJobSummaryDto(
        UUID id,
        UUID jobId,
        String jobType,
        String status,
        String sourceCompanyName,
        String snapshotDirectoryPath,
        boolean isZeroVariance,
        String varianceAmount,
        String proofSha256Hex,
        Instant createdAt,
        Instant committedAt
    ) {
    }

    public record ImportJobProofDto(
        UUID id,
        UUID jobId,
        String status,
        String sourceCompanyName,
        String sourceCompanyNumber,
        String snapshotSourceType,
        String snapshotDirectoryPath,
        String companionXmlDirectoryPath,
        boolean sector0Verified,
        boolean cmpSaveParityVerified,
        int sourceGroupCount,
        int stagedGroupCount,
        int sourceLedgerCount,
        int stagedLedgerCount,
        int sourceStockItemCount,
        int stagedStockItemCount,
        int sourceVoucherCount,
        int stagedVoucherCount,
        String sourceGrossDebit,
        String stagedGrossDebit,
        String sourceGrossCredit,
        String stagedGrossCredit,
        String sourceNetTrialBalance,
        String stagedNetTrialBalance,
        String sourceClosingStock,
        String stagedClosingStock,
        String sourceNetProfit,
        String stagedNetProfit,
        String varianceDebit,
        String varianceCredit,
        String varianceAmount,
        boolean isZeroVariance,
        String proofSha256Hex,
        String sourceSha256Hex,
        List<LedgerLevelDiffItemDto> ledgerLevelDiff,
        int editLogBaselineVersion,
        List<String> warnings,
        Instant stagedAt,
        Instant committedAt
    ) {
        public ImportJobProofDto(
            UUID id,
            UUID jobId,
            String status,
            String sourceCompanyName,
            String sourceCompanyNumber,
            String snapshotSourceType,
            String snapshotDirectoryPath,
            String companionXmlDirectoryPath,
            boolean sector0Verified,
            boolean cmpSaveParityVerified,
            int sourceGroupCount,
            int stagedGroupCount,
            int sourceLedgerCount,
            int stagedLedgerCount,
            int sourceStockItemCount,
            int stagedStockItemCount,
            int sourceVoucherCount,
            int stagedVoucherCount,
            String sourceGrossDebit,
            String stagedGrossDebit,
            String sourceGrossCredit,
            String stagedGrossCredit,
            String sourceNetTrialBalance,
            String stagedNetTrialBalance,
            String sourceClosingStock,
            String stagedClosingStock,
            String sourceNetProfit,
            String stagedNetProfit,
            String varianceDebit,
            String varianceCredit,
            String varianceAmount,
            boolean isZeroVariance,
            String proofSha256Hex,
            int editLogBaselineVersion,
            List<String> warnings,
            Instant stagedAt,
            Instant committedAt
        ) {
            this(
                id,
                jobId,
                status,
                sourceCompanyName,
                sourceCompanyNumber,
                snapshotSourceType,
                snapshotDirectoryPath,
                companionXmlDirectoryPath,
                sector0Verified,
                cmpSaveParityVerified,
                sourceGroupCount,
                stagedGroupCount,
                sourceLedgerCount,
                stagedLedgerCount,
                sourceStockItemCount,
                stagedStockItemCount,
                sourceVoucherCount,
                stagedVoucherCount,
                sourceGrossDebit,
                stagedGrossDebit,
                sourceGrossCredit,
                stagedGrossCredit,
                sourceNetTrialBalance,
                stagedNetTrialBalance,
                sourceClosingStock,
                stagedClosingStock,
                sourceNetProfit,
                stagedNetProfit,
                varianceDebit,
                varianceCredit,
                varianceAmount,
                isZeroVariance,
                proofSha256Hex,
                proofSha256Hex,
                List.of(),
                editLogBaselineVersion,
                warnings,
                stagedAt,
                committedAt
            );
        }
    }
}
