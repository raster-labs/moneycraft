package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Strongly-typed Wave 8 wire contracts for Native {@code .1800} Migration, 7-Step Guided
 * Spreadsheet Importer, Canonical XML/{@code JSONEx}/Excel Exchange, Import Exceptions, Sync Rules,
 * Company Data Verification, Visual Extensions ({@code MC-EXTENSION-PACKAGE-1}), Pure-BigDecimal
 * FEEL/DMN Preview, Static {@code .tdl} Importer &amp; 5-Disposition Parity Matrix, and Read-Only
 * ODBC Projections ({@code W8-SWG-001}..{@code W8-SWG-004}).
 *
 * <p>All monetary amounts, rates, quantities, and variances are serialized exclusively as exact
 * fixed-point decimal strings (zero {@code float}/{@code double}).
 */
public final class Wave8MigrationExchangeDtos {

    private Wave8MigrationExchangeDtos() {
    }

    // =========================================================================
    // Sub-Domain A: Native .1800 Migration & 6-Metric Reconciliation Proof
    // =========================================================================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StageLegacy1800Request(
        String snapshotDirectoryPath,
        String companionXmlDirectoryPath,
        String label
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CancelImportJobRequest(
        String reason
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        public ImportStagingRecordDto {
            validationErrors = validationErrors == null ? List.of() : List.copyOf(validationErrors);
            payload = payload == null ? Map.of() : Map.copyOf(payload);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ImportStagingRecordsPageDto(
        UUID jobId,
        String entityTypeFilter,
        String statusFilter,
        int limit,
        int offset,
        long totalCount,
        List<ImportStagingRecordDto> records
    ) {
        public ImportStagingRecordsPageDto {
            records = records == null ? List.of() : List.copyOf(records);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        public UUID effectiveJobId() {
            return jobId != null ? jobId : id;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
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
        public ImportJobProofDto {
            ledgerLevelDiff = ledgerLevelDiff == null ? List.of() : List.copyOf(ledgerLevelDiff);
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
        }

        public UUID effectiveJobId() {
            return jobId != null ? jobId : id;
        }
    }

    // =========================================================================
    // Sub-Domain B1: 7-Step Guided Spreadsheet Importer
    // =========================================================================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LedgerColumnMappingDto(
        String sourceColumn,
        String ledgerName,
        UUID ledgerId,
        String side,
        String lineRole
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SpreadsheetMappingSpecDto(
        String targetType,
        String voucherAction,
        String defaultVoucherType,
        String voucherDateColumn,
        String voucherTypeColumn,
        String voucherNumberColumn,
        String referenceNumberColumn,
        String narrationColumn,
        String groupingKeyColumn,
        String partyLedgerNameColumn,
        String partyAmountColumn,
        String partySide,
        String debitLedgerColumn,
        String creditLedgerColumn,
        String amountColumn,
        List<LedgerColumnMappingDto> ledgerColumns,
        String ledgerNameColumn,
        String aliasCodeColumn,
        String groupNameColumn,
        String openingBalanceColumn,
        String openingSideColumn,
        String gstinColumn,
        String stateCodeColumn,
        String stateNameColumn,
        String billWiseColumn,
        String datePattern,
        String duplicateHandling
    ) {
        public SpreadsheetMappingSpecDto {
            ledgerColumns = ledgerColumns == null ? List.of() : List.copyOf(ledgerColumns);
        }

        public static SpreadsheetMappingSpecDto defaultForTarget(String targetType) {
            String t = targetType == null || targetType.isBlank() ? "LEDGER" : targetType.trim();
            return new SpreadsheetMappingSpecDto(
                t, "POST", "Journal",
                "Date", "VoucherType", "VoucherNumber", "RefNo", "Narration", "GroupKey",
                "PartyLedger", "PartyAmount", "DR",
                "DebitLedger", "CreditLedger", "Amount",
                List.of(),
                "LedgerName", "Alias", "GroupName", "OpeningBalance", "OpeningSide",
                "GSTIN", "StateCode", "StateName", "BillWise",
                "AUTO", "REJECT"
            );
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PrepareSpreadsheetBatchRequest(
        String fileName,
        String formatHint,
        String base64Content,
        String csvText,
        String sheetName,
        Integer headerRowIndex,
        String delimiter,
        Boolean cachedFormulaConsent,
        Boolean acknowledgeDuplicateRun,
        UUID templateId,
        SpreadsheetMappingSpecDto mapping
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RemapSpreadsheetBatchRequest(
        String sheetName,
        Integer headerRowIndex,
        String delimiter,
        Boolean cachedFormulaConsent,
        UUID templateId,
        SpreadsheetMappingSpecDto mapping
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ExecuteSpreadsheetBatchRequest(
        String action,
        Boolean allowValidUnitsOnly,
        Integer maxUnitsThisRun
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SaveSpreadsheetTemplateRequest(
        UUID templateId,
        String name,
        String targetType,
        String sheetName,
        Integer headerRowIndex,
        SpreadsheetMappingSpecDto mapping,
        String duplicateHandling
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SpreadsheetTemplateDto(
        UUID id,
        UUID companyId,
        String name,
        String targetType,
        String sheetName,
        int headerRowIndex,
        SpreadsheetMappingSpecDto mapping,
        String duplicateHandling,
        long versionNo,
        Instant createdAt
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CellValidationErrorDto(
        String code,
        String field,
        String sheetName,
        int rowNumber,
        int columnIndex,
        String cellRef,
        String columnHeader,
        String rawCellSnippet,
        String message
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SourceCoordinatesDto(
        String sheetName,
        List<Integer> rowNumbers,
        Map<String, String> cellRefs
    ) {
        public SourceCoordinatesDto {
            rowNumbers = rowNumbers == null ? List.of() : List.copyOf(rowNumbers);
            cellRefs = cellRefs == null ? Map.of() : Map.copyOf(cellRefs);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SpreadsheetUnitDto(
        UUID id,
        int unitSeq,
        String unitKey,
        String targetType,
        String validationStatus,
        String executionStatus,
        String unitDebit,
        String unitCredit,
        String unitIdempotencyKey,
        SourceCoordinatesDto sourceCoordinates,
        Map<String, Object> intendedSummary,
        List<CellValidationErrorDto> validationErrors,
        String executionErrorCode,
        String executionErrorMessage,
        UUID resultingEntityId,
        String resultingReference,
        Instant committedAt
    ) {
        public SpreadsheetUnitDto {
            intendedSummary = intendedSummary == null ? Map.of() : Map.copyOf(intendedSummary);
            validationErrors = validationErrors == null ? List.of() : List.copyOf(validationErrors);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SpreadsheetBatchDto(
        UUID id,
        UUID companyId,
        String sourceFileName,
        String sourceSha256Hex,
        String formatProfile,
        String targetType,
        String sheetName,
        List<String> availableSheets,
        List<String> detectedHeaders,
        int headerRowIndex,
        String dateSystem,
        boolean macroDetected,
        boolean formulaCellsDetected,
        boolean cachedFormulaPolicyAccepted,
        UUID templateId,
        Long templateVersion,
        int mappingRevision,
        SpreadsheetMappingSpecDto mapping,
        String status,
        UUID previousMatchingBatchId,
        int totalUnits,
        int validUnits,
        int invalidUnits,
        int committedUnits,
        int failedUnits,
        int skippedUnits,
        int uncertainUnits,
        String totalDebit,
        String totalCredit,
        List<String> diagnostics,
        long versionNo,
        Instant createdAt,
        Instant completedAt,
        List<SpreadsheetUnitDto> units
    ) {
        public SpreadsheetBatchDto {
            availableSheets = availableSheets == null ? List.of() : List.copyOf(availableSheets);
            detectedHeaders = detectedHeaders == null ? List.of() : List.copyOf(detectedHeaders);
            diagnostics = diagnostics == null ? List.of() : List.copyOf(diagnostics);
            units = units == null ? List.of() : List.copyOf(units);
        }
    }

    // =========================================================================
    // Sub-Domain B2: XML, JSONEx, Excel Exchange, Exceptions, Sync & Verify
    // =========================================================================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ExportDataRequest(
        String entityScope,
        LocalDate fromDate,
        LocalDate toDate,
        Boolean includeDependentMasters,
        UUID templateId,
        Boolean includeNarration,
        Boolean includeBillWise,
        Boolean includeInventory,
        String digitalSignatureSignerName
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ExportDataResultDto(
        String format,
        String fileName,
        String mimeType,
        String content,
        String xml,
        int recordCount,
        String sha256Hex
    ) {
        public String effectivePayload() {
            if (content != null && !content.isBlank()) {
                return content;
            }
            return xml != null ? xml : "";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record JsonExExportResponseDto(
        Map<String, Object> header,
        Map<String, Object> data,
        String format,
        String fileName,
        String mimeType,
        String content,
        int recordCount,
        String sha256Hex
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ImportDataRequest(
        String fileName,
        String content,
        String rawXml,
        String rawJson,
        String base64Content,
        String excelBase64,
        UUID templateId,
        String targetType,
        Boolean dryRun,
        String masterDuplicateRule,
        Boolean overwriteVoucherByGuid,
        String exceptionBehavior,
        Boolean cachedFormulaConsent
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ImportExceptionItemDto(
        String exceptionId,
        UUID jobId,
        String entityType,
        String identifier,
        String errorCode,
        String message,
        Map<String, Object> rawPayload,
        boolean resolved,
        UUID resolvedEntityId,
        Instant createdAt
    ) {
        public ImportExceptionItemDto {
            rawPayload = rawPayload == null ? Map.of() : Map.copyOf(rawPayload);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ResolveImportExceptionRequest(
        String voucherTypeName,
        LocalDate voucherDate,
        String debitLedgerName,
        String creditLedgerName,
        String amount,
        String narration
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ImportDataResultDto(
        UUID jobId,
        String format,
        String status,
        int groupsImported,
        int ledgersImported,
        int stockItemsImported,
        int vouchersImported,
        String totalDebit,
        String totalCredit,
        boolean isBalanced,
        String message,
        int mastersSkipped,
        int vouchersUpdated,
        int vouchersSkipped,
        int exceptionsRecorded,
        List<ImportExceptionItemDto> exceptions
    ) {
        public ImportDataResultDto {
            exceptions = exceptions == null ? List.of() : List.copyOf(exceptions);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SyncRuleRequest(
        String ruleName,
        String ruleType,
        String direction,
        UUID targetCompanyId,
        String targetCompanyGuid,
        String targetCompanyName,
        String serverUrl,
        String masterDuplicateRule,
        Boolean overwriteVoucherByGuid
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SyncRuleDto(
        UUID id,
        UUID companyId,
        String ruleName,
        String ruleType,
        String direction,
        UUID targetCompanyId,
        String targetCompanyGuid,
        String targetCompanyName,
        String serverUrl,
        String masterDuplicateRule,
        boolean overwriteVoucherByGuid,
        long lastSyncAlterId,
        boolean active,
        Instant createdAt
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SyncSessionResultDto(
        UUID sessionId,
        UUID ruleId,
        String ruleName,
        UUID sourceCompanyId,
        UUID targetCompanyId,
        String status,
        long previousAlterIdWatermark,
        long newAlterIdWatermark,
        int mastersSynced,
        int vouchersSynced,
        int exceptionsRecorded,
        String message,
        Instant completedAt
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DataVerificationCheckDto(
        String checkCode,
        String checkTitle,
        String status,
        int issueCount,
        String detail
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DataVerificationReportDto(
        UUID companyId,
        String companyName,
        String trialBalanceDifference,
        int unbalancedVoucherCount,
        int unitMismatchCount,
        int missingHsnOrGstinCount,
        int pendingImportExceptionCount,
        boolean readyForSplitOrSync,
        List<DataVerificationCheckDto> checks
    ) {
        public DataVerificationReportDto {
            checks = checks == null ? List.of() : List.copyOf(checks);
        }
    }

    // =========================================================================
    // Sub-Domain C: Extensions, FEEL/DMN Sandbox, Static .tdl & ODBC
    // =========================================================================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpsertCustomFieldDefRequest(
        String namespace,
        UUID fieldUuid,
        String ownerEntityType,
        String fieldCode,
        String label,
        String dataType,
        Integer decimalScale,
        List<String> enumOptions,
        String defaultValue,
        String protectionClass,
        String uiAnchor,
        Boolean requiredFlag
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpdateCustomFieldDefRequest(
        String label,
        Boolean requiredFlag,
        String defaultValue,
        String uiAnchor,
        List<String> enumOptions,
        Boolean active
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CustomFieldDefDto(
        UUID id,
        UUID companyId,
        UUID extensionPackageId,
        String namespace,
        UUID fieldUuid,
        String ownerEntityType,
        String fieldCode,
        String label,
        String dataType,
        Integer decimalScale,
        List<String> enumOptions,
        String defaultValue,
        String protectionClass,
        String uiAnchor,
        boolean requiredFlag,
        boolean active,
        long versionNo,
        Instant createdAt
    ) {
        public CustomFieldDefDto {
            enumOptions = enumOptions == null ? List.of() : List.copyOf(enumOptions);
        }

        public String resolvedIfMatchEtag() {
            return "\"v" + Math.max(1L, versionNo) + "\"";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FeelRuleSpecDto(
        String ruleCode,
        String label,
        String targetEntityType,
        String severity,
        String conditionExpression,
        String errorMessage,
        Integer orderNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DmnDecisionRuleRowDto(
        String ruleId,
        List<String> inputEntries,
        String outcome,
        String message
    ) {
        public DmnDecisionRuleRowDto {
            inputEntries = inputEntries == null ? List.of() : List.copyOf(inputEntries);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DmnDecisionTableDto(
        String tableCode,
        String label,
        String targetEntityType,
        String hitPolicy,
        List<String> inputExpressions,
        List<DmnDecisionRuleRowDto> rules
    ) {
        public DmnDecisionTableDto {
            inputExpressions = inputExpressions == null ? List.of() : List.copyOf(inputExpressions);
            rules = rules == null ? List.of() : List.copyOf(rules);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CreateExtensionPackageRequest(
        String namespace,
        UUID extensionUuid,
        String displayName,
        String schemaDialect,
        List<String> targetProfiles,
        List<UpsertCustomFieldDefRequest> customFields,
        List<Map<String, Object>> uiAnchors,
        List<FeelRuleSpecDto> feelRules,
        List<DmnDecisionTableDto> decisionTables,
        List<Map<String, Object>> reports,
        List<Map<String, Object>> printLayouts,
        List<Map<String, Object>> connectorRefs,
        String rawDefinitionJson
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ValidationDiagnosticDto(
        String severity,
        String code,
        String location,
        String message
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ExtensionPackageDto(
        UUID id,
        UUID companyId,
        String namespace,
        UUID extensionUuid,
        String displayName,
        int revisionNo,
        String schemaDialect,
        String definitionSha256Hex,
        String status,
        String bindingState,
        Map<String, Object> summary,
        List<ValidationDiagnosticDto> validationDiagnostics,
        long versionNo,
        UUID createdBy,
        Instant createdAt
    ) {
        public ExtensionPackageDto {
            summary = summary == null ? Map.of() : Map.copyOf(summary);
            validationDiagnostics = validationDiagnostics == null ? List.of() : List.copyOf(validationDiagnostics);
        }

        public String resolvedIfMatchEtag() {
            return "\"v" + Math.max(1L, versionNo) + "\"";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ExtensionBindingDto(
        UUID id,
        UUID companyId,
        String namespace,
        UUID extensionUuid,
        UUID extensionPackageId,
        int revisionNo,
        String displayName,
        String boundDefinitionSha256Hex,
        String state,
        UUID activatedBy,
        Instant activatedAt,
        UUID suspendedBy,
        Instant suspendedAt,
        long versionNo
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EvaluatePreviewRequest(
        String expression,
        DmnDecisionTableDto decisionTable,
        Map<String, Object> inputs
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EvaluatePreviewResponse(
        boolean valid,
        String resultType,
        String resultValue,
        List<String> matchedRuleIds,
        String outcome,
        List<String> messages,
        int astDepth,
        int stepsConsumed
    ) {
        public EvaluatePreviewResponse {
            matchedRuleIds = matchedRuleIds == null ? List.of() : List.copyOf(matchedRuleIds);
            messages = messages == null ? List.of() : List.copyOf(messages);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ImportTdlProjectRequest(
        String projectName,
        String fileName,
        String sourceVersionClaim,
        String tdlText,
        String base64Content,
        Map<String, String> includedFiles
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TdlConstructDto(
        int constructSeq,
        String constructType,
        String identifier,
        String sourceFile,
        int startLine,
        int endLine,
        String rawHeader,
        String disposition,
        String targetComponent,
        String mappedTargetCode,
        String permissionImplication,
        String explanation
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TdlParityMatrixRowDto(
        int rowNo,
        String sourceRef,
        String constructIdentifier,
        String requiredBehaviour,
        String targetComponent,
        String disposition,
        String plannedFixture,
        String expectedResult,
        String executionStatus
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TdlImportProjectDto(
        UUID id,
        UUID companyId,
        String projectName,
        String fileName,
        String sourceVersionClaim,
        String sourceSha256Hex,
        boolean hasCompiledTcpBlock,
        boolean hasNativeDllBlock,
        boolean hasUnresolvedIncludes,
        String status,
        UUID draftExtensionId,
        Map<String, Integer> summaryCounts,
        List<TdlConstructDto> constructs,
        List<TdlParityMatrixRowDto> parityMatrix,
        Instant createdAt
    ) {
        public TdlImportProjectDto {
            summaryCounts = summaryCounts == null ? Map.of() : Map.copyOf(summaryCounts);
            constructs = constructs == null ? List.of() : List.copyOf(constructs);
            parityMatrix = parityMatrix == null ? List.of() : List.copyOf(parityMatrix);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OdbcProjectionQueryRequest(
        String projection,
        LocalDate fromDate,
        LocalDate toDate,
        Boolean includeOptional,
        Integer limit,
        String rawSql
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OdbcProjectionColumnDto(
        String name,
        String dataType
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OdbcProjectionQueryResponse(
        String projection,
        Instant asOf,
        int rowCount,
        List<OdbcProjectionColumnDto> columns,
        List<Map<String, String>> rows
    ) {
        public OdbcProjectionQueryResponse {
            columns = columns == null ? List.of() : List.copyOf(columns);
            rows = rows == null ? List.of() : List.copyOf(rows);
        }
    }
}
