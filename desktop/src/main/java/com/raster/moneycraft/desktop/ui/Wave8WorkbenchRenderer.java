package com.raster.moneycraft.desktop.ui;

import com.raster.moneycraft.desktop.client.dto.Wave8AdminDataOpsDtos;
import com.raster.moneycraft.desktop.client.dto.Wave8MigrationExchangeDtos;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure-{@link BigDecimal} multi-row 6-column table renderer for ALL Wave 8 screens:
 * Native {@code .1800} Migration &amp; 6-Metric Proof, 7-Step Guided Spreadsheet Importer,
 * XML/{@code JSONEx}/Excel Exchange, Import Exceptions &amp; Sync Rules, Visual Extension &amp;
 * Static {@code .tdl} Workbench, Protected Authority Admin Console, Fiscal Years &amp; Period Locks,
 * and {@code Alt+Y} Company Data Operations ({@code W8-SWG-002}..{@code W8-SWG-005}).
 *
 * <p>Preserves exact 6-column headers required by {@code DesktopScreenByScreenWorkflowParityProofTest}
 * for {@code EXCHANGE:*}, {@code EXCHANGE:SPREADSHEET}, and {@code EXTENSION:*}, and never uses
 * {@code float} or {@code double} arithmetic.
 */
public final class Wave8WorkbenchRenderer {

    public static final String[] EXCHANGE_HEADERS = {
        "Batch / Snapshot / Template", "Format (.1800/.xlsx/XML)", "Stage / Created At",
        "Staged Rows / Dr (\u20B9)", "Committed Rows / Cr (\u20B9)", "6-Metric Proof / Status"
    };

    public static final String[] SPREADSHEET_HEADERS = {
        "Spreadsheet Batch ID", "File Name (.xlsx/.ods/.csv)", "Target Entity Type",
        "Valid / Total Rows", "Error Rows", "Batch State"
    };

    public static final String[] EXTENSION_HEADERS = {
        "Extension Package / TDL / SQL", "Hook / Binding / Query", "Sandbox Policy",
        "Execution Time (ms)", "Preview Input", "Evaluated Result / Rows"
    };

    public static final String[] ADMIN_HEADERS = {
        "Principal / Key / Factor", "Kind / Prefix / Issuer", "Status / State",
        "Roles / Scopes / Grants", "Security / Expiry", "Audit / Action Summary"
    };

    public static final String[] PERIOD_LOCK_HEADERS = {
        "Fiscal Year / Period", "Period Code", "Date Range",
        "Lock State", "Concurrency ETag", "Locked Reason / Audit"
    };

    public static final String[] DATA_OPS_HEADERS = {
        "Snapshot / Job / Check", "Mode / Format / Code", "Timestamp / Split Date",
        "Records / Opening Dr (\u20B9)", "Size / Opening Cr (\u20B9)", "SHA-256 / Variance / Status"
    };

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private Wave8WorkbenchRenderer() {
    }

    public enum RowKind {
        SECTION_HEADER,
        DATA,
        SUBTOTAL,
        TOTAL,
        ALERT
    }

    public record Wave8Row(
        String rowKey,
        RowKind kind,
        Object[] cells,
        UUID entityId,
        String secondaryRef,
        boolean alertHighlight,
        Wave8MigrationExchangeDtos.ImportJobSummaryDto migrationJobRef,
        Wave8MigrationExchangeDtos.SpreadsheetBatchDto spreadsheetBatchRef,
        Wave8MigrationExchangeDtos.SpreadsheetTemplateDto spreadsheetTemplateRef,
        Wave8MigrationExchangeDtos.ImportExceptionItemDto exceptionRef,
        Wave8MigrationExchangeDtos.SyncRuleDto syncRuleRef,
        Wave8MigrationExchangeDtos.CustomFieldDefDto customFieldRef,
        Wave8MigrationExchangeDtos.ExtensionPackageDto extensionPackageRef,
        Wave8MigrationExchangeDtos.TdlImportProjectDto tdlProjectRef,
        Wave8AdminDataOpsDtos.AdminPrincipalRecordDto principalRef,
        Wave8AdminDataOpsDtos.ServiceKeySummaryDto serviceKeyRef,
        Wave8AdminDataOpsDtos.PasskeySummaryDto passkeyRef,
        Wave8AdminDataOpsDtos.OidcIssuerDto oidcIssuerRef,
        Wave8AdminDataOpsDtos.OidcLinkDto oidcLinkRef,
        Wave8AdminDataOpsDtos.FiscalYearLockDto fiscalYearRef,
        Wave8AdminDataOpsDtos.AccountingPeriodDto periodRef,
        Wave8AdminDataOpsDtos.BackupSnapshotDto backupRef,
        Wave8AdminDataOpsDtos.SplitJobDto splitJobRef
    ) {
        public static Wave8Row section(String key, String c0, String c1, String c2) {
            return new Wave8Row(
                key, RowKind.SECTION_HEADER, new Object[]{c0, c1, c2, "", "", ""},
                null, null, false,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null
            );
        }

        public static Wave8Row info(String key, Object[] cells, boolean alert) {
            return new Wave8Row(
                key, alert ? RowKind.ALERT : RowKind.DATA, cells,
                null, null, alert,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null
            );
        }

        public static Wave8Row total(String key, Object[] cells, boolean alert) {
            return new Wave8Row(
                key, RowKind.TOTAL, cells,
                null, null, alert,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null
            );
        }
    }

    public record Wave8Table(
        String[] headers,
        List<Wave8Row> rows,
        String summaryText,
        String statusText
    ) {
    }

    // =========================================================================
    // 1. Native .1800 Migration Workbench (W8-SWG-002)
    // =========================================================================

    public static Wave8Table renderLegacy1800Workbench(
        List<Wave8MigrationExchangeDtos.ImportJobSummaryDto> jobs,
        Wave8MigrationExchangeDtos.ImportJobProofDto activeProof,
        Wave8MigrationExchangeDtos.ImportStagingRecordsPageDto stagingPage,
        String activeEntityFilter
    ) {
        List<Wave8Row> rows = new ArrayList<>();
        rows.add(Wave8Row.section("SEC_JOBS", "NATIVE .1800 MIGRATION JOBS", "Read-Only Source / Zero .lic",
            (jobs == null ? 0 : jobs.size()) + " job(s)"));
        if (jobs == null || jobs.isEmpty()) {
            rows.add(Wave8Row.info("JOBS_EMPTY", new Object[]{
                "No .1800 migration jobs staged yet", ".1800 / .zip", "-", "0", "0", "Click Stage .1800 [Alt+Shift+S]"
            }, false));
        } else {
            for (Wave8MigrationExchangeDtos.ImportJobSummaryDto job : jobs) {
                UUID jid = job.effectiveJobId();
                BigDecimal variance = parseDec(job.varianceAmount());
                boolean blocked = !job.isZeroVariance() || variance.compareTo(BigDecimal.ZERO) != 0;
                String proofBadge = job.isZeroVariance()
                    ? "ZERO VARIANCE VERIFIED (\u20B9 0.00) | " + safe(job.status())
                    : "COMMIT BLOCKED — VARIANCE \u20B9 " + fmt(variance) + " | " + safe(job.status());
                rows.add(new Wave8Row(
                    "JOB:" + jid,
                    blocked && !"CANCELLED".equalsIgnoreCase(job.status()) ? RowKind.ALERT : RowKind.DATA,
                    new Object[]{
                        safe(job.sourceCompanyName()) + " [" + shortId(jid) + "]",
                        safe(job.jobType()),
                        job.createdAt() != null ? job.createdAt().toString() : "-",
                        safe(job.snapshotDirectoryPath()),
                        "\u20B9 " + fmt(variance),
                        proofBadge
                    },
                    jid, job.status(), blocked && !"CANCELLED".equalsIgnoreCase(job.status()),
                    job, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null
                ));
            }
        }

        String summary = "Native .1800 Migration | Read-Only Stage -> 6-Metric Proof -> Hard \u20B9 0.00 Commit Gate";
        if (activeProof != null) {
            BigDecimal varDr = parseDec(activeProof.varianceDebit());
            BigDecimal varCr = parseDec(activeProof.varianceCredit());
            BigDecimal varAmt = parseDec(activeProof.varianceAmount());
            boolean zeroVar = activeProof.isZeroVariance()
                && varDr.compareTo(BigDecimal.ZERO) == 0
                && varCr.compareTo(BigDecimal.ZERO) == 0;
            String gateText = zeroVar
                ? "ZERO VARIANCE VERIFIED (\u20B9 0.00)"
                : "COMMIT BLOCKED — VARIANCE \u20B9 " + fmt(varAmt);
            summary = "Job " + shortId(activeProof.effectiveJobId())
                + " | " + safe(activeProof.sourceCompanyName())
                + " | " + gateText
                + " | SHA-256: " + shortHash(activeProof.sourceSha256Hex() != null
                ? activeProof.sourceSha256Hex() : activeProof.proofSha256Hex());

            rows.add(Wave8Row.section("SEC_PROOF", "6-METRIC RECONCILIATION PROOF",
                safe(activeProof.sourceCompanyName()), gateText));
            rows.add(Wave8Row.info("PROOF_COUNTS", new Object[]{
                "Groups / Ledgers / Stock Items / Vouchers",
                "Sector0=" + activeProof.sector0Verified() + " CmpSave=" + activeProof.cmpSaveParityVerified(),
                "EditLog v" + Math.max(1, activeProof.editLogBaselineVersion()) + " (MIGRATE_IN)",
                activeProof.sourceGroupCount() + "G / " + activeProof.sourceLedgerCount() + "L / "
                    + activeProof.sourceStockItemCount() + "I / " + activeProof.sourceVoucherCount() + "V",
                activeProof.stagedGroupCount() + "G / " + activeProof.stagedLedgerCount() + "L / "
                    + activeProof.stagedStockItemCount() + "I / " + activeProof.stagedVoucherCount() + "V",
                safe(activeProof.status())
            }, false));
            rows.add(Wave8Row.info("PROOF_GROSS", new Object[]{
                "Gross Trial Balance (Dr / Cr)", "Source vs Staged", "Exact BigDecimal",
                "\u20B9 " + fmt(activeProof.sourceGrossDebit()) + " / \u20B9 " + fmt(activeProof.sourceGrossCredit()),
                "\u20B9 " + fmt(activeProof.stagedGrossDebit()) + " / \u20B9 " + fmt(activeProof.stagedGrossCredit()),
                "Var Dr \u20B9 " + fmt(varDr) + " | Cr \u20B9 " + fmt(varCr)
            }, !zeroVar));
            rows.add(Wave8Row.total("PROOF_NET", new Object[]{
                "Net TB / Closing Stock / Net Profit",
                "SHA " + shortHash(activeProof.proofSha256Hex()),
                "Commit Gate",
                "Net TB \u20B9 " + fmt(activeProof.sourceNetTrialBalance())
                    + " | Stock \u20B9 " + fmt(activeProof.sourceClosingStock()),
                "Net Profit \u20B9 " + fmt(activeProof.sourceNetProfit()),
                gateText
            }, !zeroVar));

            if (!activeProof.ledgerLevelDiff().isEmpty()) {
                rows.add(Wave8Row.section("SEC_DIFF", "PER-LEDGER TRIAL BALANCE DIFF",
                    activeProof.ledgerLevelDiff().size() + " ledger(s)", "Source vs Staged"));
                for (Wave8MigrationExchangeDtos.LedgerLevelDiffItemDto d : activeProof.ledgerLevelDiff()) {
                    rows.add(Wave8Row.info("DIFF:" + safe(d.ledgerName()), new Object[]{
                        safe(d.ledgerName()),
                        safe(d.groupName()),
                        "Src Dr/Cr",
                        "\u20B9 " + fmt(d.sourceClosingDebit()) + " / \u20B9 " + fmt(d.sourceClosingCredit()),
                        "\u20B9 " + fmt(d.stagedClosingDebit()) + " / \u20B9 " + fmt(d.stagedClosingCredit()),
                        d.zeroVariance() ? "MATCH (\u20B9 0.00)"
                            : "MISMATCH Dr \u20B9 " + fmt(d.varianceDebit()) + " Cr \u20B9 " + fmt(d.varianceCredit())
                    }, !d.zeroVariance()));
                }
            }
        }

        if (stagingPage != null) {
            rows.add(Wave8Row.section("SEC_STAGED", "STAGED RECORDS PREVIEW",
                "Filter: " + (activeEntityFilter == null ? "ALL" : activeEntityFilter),
                stagingPage.records().size() + " of " + stagingPage.totalCount() + " record(s)"));
            for (Wave8MigrationExchangeDtos.ImportStagingRecordDto rec : stagingPage.records()) {
                boolean err = !rec.validationErrors().isEmpty()
                    || "INVALID".equalsIgnoreCase(rec.validationStatus())
                    || "ERROR".equalsIgnoreCase(rec.validationStatus());
                rows.add(Wave8Row.info("REC:" + rec.id(), new Object[]{
                    safe(rec.sourceName()) + " (#" + rec.recordSeq() + ")",
                    safe(rec.entityType()) + " / " + safe(rec.sourceStoreName()),
                    rec.createdAt() != null ? rec.createdAt().toString() : "-",
                    "MasterID=" + (rec.sourceMasterId() != null ? rec.sourceMasterId() : "-"),
                    "AlterID=" + (rec.sourceAlterId() != null ? rec.sourceAlterId() : "-"),
                    safe(rec.validationStatus()) + (rec.validationErrors().isEmpty()
                        ? "" : " — " + String.join("; ", rec.validationErrors()))
                }, err));
            }
        }
        return new Wave8Table(EXCHANGE_HEADERS, List.copyOf(rows), summary,
            "Loaded .1800 Migration Workbench (" + (jobs == null ? 0 : jobs.size()) + " jobs)");
    }

    // =========================================================================
    // 2. 7-Step Guided Spreadsheet Importer & Templates (W8-SWG-003)
    // =========================================================================

    public static Wave8Table renderSpreadsheetWorkbench(
        List<Wave8MigrationExchangeDtos.SpreadsheetBatchDto> batches,
        Wave8MigrationExchangeDtos.SpreadsheetBatchDto activeBatch,
        List<Wave8MigrationExchangeDtos.SpreadsheetTemplateDto> templates,
        boolean templatesView
    ) {
        if (templatesView) {
            List<Wave8Row> rows = new ArrayList<>();
            rows.add(Wave8Row.section("SEC_TMPL", "SAVED SPREADSHEET MAPPING TEMPLATES",
                "Reusable Column Specs", (templates == null ? 0 : templates.size()) + " template(s)"));
            if (templates == null || templates.isEmpty()) {
                rows.add(Wave8Row.info("TMPL_EMPTY", new Object[]{
                    "No saved spreadsheet templates", "LEDGER / VOUCHER", "-", "0", "0", "Save inside 7-Step Wizard"
                }, false));
            } else {
                for (Wave8MigrationExchangeDtos.SpreadsheetTemplateDto t : templates) {
                    rows.add(new Wave8Row(
                        "TMPL:" + t.id(), RowKind.DATA,
                        new Object[]{
                            safe(t.name()),
                            safe(t.targetType()) + " / Sheet: " + safe(t.sheetName()),
                            t.createdAt() != null ? t.createdAt().toString() : "-",
                            "Header Row #" + t.headerRowIndex(),
                            "v" + t.versionNo(),
                            "Dup: " + safe(t.duplicateHandling())
                        },
                        t.id(), t.name(), false,
                        null, null, t, null, null, null, null, null, null, null, null, null, null, null, null, null, null
                    ));
                }
            }
            return new Wave8Table(EXCHANGE_HEADERS, List.copyOf(rows),
                "Spreadsheet Mapping Templates (" + (templates == null ? 0 : templates.size()) + ")",
                "Loaded Spreadsheet Mapping Templates");
        }

        List<Wave8Row> rows = new ArrayList<>();
        rows.add(Wave8Row.section("SEC_BATCHES", "7-STEP GUIDED SPREADSHEET BATCHES",
            ".xlsx / .xls / .xlsm / .ods / .csv",
            (batches == null ? 0 : batches.size()) + " batch(es)"));
        if (batches == null || batches.isEmpty()) {
            rows.add(Wave8Row.info("BATCH_EMPTY", new Object[]{
                "-", "No spreadsheet batches staged yet", "LEDGER / VOUCHER", "0 / 0", "0", "Click 7-Step Wizard [Alt+Shift+U]"
            }, false));
        } else {
            for (Wave8MigrationExchangeDtos.SpreadsheetBatchDto b : batches) {
                boolean hasErrors = b.invalidUnits() > 0 || b.failedUnits() > 0
                    || (b.formulaCellsDetected() && !b.cachedFormulaPolicyAccepted());
                String stateLabel = safe(b.status())
                    + (b.formulaCellsDetected()
                        ? (b.cachedFormulaPolicyAccepted() ? " [Formula Consent OK]" : " [FORMULA CONSENT REQUIRED]")
                        : "");
                rows.add(new Wave8Row(
                    "BATCH:" + b.id(), hasErrors ? RowKind.ALERT : RowKind.DATA,
                    new Object[]{
                        shortId(b.id()),
                        safe(b.sourceFileName()) + " [" + safe(b.sheetName()) + "]",
                        safe(b.targetType()),
                        b.validUnits() + " / " + b.totalUnits() + " (Committed " + b.committedUnits() + ")",
                        String.valueOf(b.invalidUnits() + b.failedUnits()),
                        stateLabel
                    },
                    b.id(), b.status(), hasErrors,
                    null, b, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null
                ));
            }
        }

        String summary = "7-Step Spreadsheet Importer | 1900-02-29 Guard | Formula Consent Gate | OWASP CSV";
        if (activeBatch != null) {
            summary = "Batch " + shortId(activeBatch.id())
                + " (" + safe(activeBatch.sourceFileName()) + ") | Valid " + activeBatch.validUnits()
                + "/" + activeBatch.totalUnits() + " | Errors " + activeBatch.invalidUnits()
                + " | Dr \u20B9 " + fmt(activeBatch.totalDebit()) + " Cr \u20B9 " + fmt(activeBatch.totalCredit())
                + (activeBatch.formulaCellsDetected() ? " | Formula Cells Detected" : "");
            if (!activeBatch.units().isEmpty()) {
                rows.add(Wave8Row.section("SEC_UNITS", "DRY-RUN & EXECUTION UNITS",
                    "Sheets: " + String.join(", ", activeBatch.availableSheets()),
                    activeBatch.units().size() + " unit(s)"));
                for (Wave8MigrationExchangeDtos.SpreadsheetUnitDto u : activeBatch.units()) {
                    boolean bad = !u.validationErrors().isEmpty()
                        || "INVALID".equalsIgnoreCase(u.validationStatus())
                        || "FAILED".equalsIgnoreCase(u.executionStatus());
                    String errSummary = u.validationErrors().isEmpty()
                        ? safe(u.executionErrorMessage())
                        : u.validationErrors().stream()
                            .map(e -> e.code() + " (" + safe(e.cellRef()) + "): " + e.message())
                            .reduce((a, c) -> a + "; " + c).orElse("");
                    rows.add(Wave8Row.info("UNIT:" + u.id(), new Object[]{
                        "#" + u.unitSeq() + " " + safe(u.unitKey()),
                        safe(u.resultingReference()).isBlank() ? safe(u.targetType()) : safe(u.resultingReference()),
                        safe(u.validationStatus()) + " / " + safe(u.executionStatus()),
                        "\u20B9 " + fmt(u.unitDebit()) + " Dr / \u20B9 " + fmt(u.unitCredit()) + " Cr",
                        String.valueOf(u.validationErrors().size()),
                        errSummary.isBlank() ? "OK" : errSummary
                    }, bad));
                }
            }
        }
        return new Wave8Table(SPREADSHEET_HEADERS, List.copyOf(rows), summary,
            "Loaded 7-Step Guided Spreadsheet Workbench");
    }

    // =========================================================================
    // 3. XML / JSONEx / Excel Exchange, Import Exceptions & Sync Rules (W8-SWG-003)
    // =========================================================================

    public static Wave8Table renderExchangeExceptionsAndSync(
        String route,
        List<Wave8MigrationExchangeDtos.ImportExceptionItemDto> exceptions,
        List<Wave8MigrationExchangeDtos.SyncRuleDto> syncRules,
        String lastExchangeSummary
    ) {
        List<Wave8Row> rows = new ArrayList<>();
        if ("EXCHANGE:EXCEPTIONS".equals(route) || !"EXCHANGE:SYNC_RULES".equals(route)) {
            rows.add(Wave8Row.section("SEC_EXC", "IMPORT EXCEPTIONS QUEUE",
                "XML / JSONEx / Excel", (exceptions == null ? 0 : exceptions.size()) + " exception(s)"));
            if (exceptions == null || exceptions.isEmpty()) {
                rows.add(Wave8Row.info("EXC_EMPTY", new Object[]{
                    "No pending import exceptions", "XML / JSONEx / Excel", "-", "0", "0", "CLEAN"
                }, false));
            } else {
                for (Wave8MigrationExchangeDtos.ImportExceptionItemDto ex : exceptions) {
                    rows.add(new Wave8Row(
                        "EXC:" + safe(ex.exceptionId()), ex.resolved() ? RowKind.DATA : RowKind.ALERT,
                        new Object[]{
                            safe(ex.identifier()) + " [" + safe(ex.exceptionId()) + "]",
                            safe(ex.entityType()) + " (" + safe(ex.errorCode()) + ")",
                            ex.createdAt() != null ? ex.createdAt().toString() : "-",
                            safe(ex.message()),
                            ex.resolvedEntityId() != null ? shortId(ex.resolvedEntityId()) : "-",
                            ex.resolved() ? "RESOLVED" : "PENDING — Resolve [Alt+R]"
                        },
                        ex.jobId(), ex.exceptionId(), !ex.resolved(),
                        null, null, null, ex, null, null, null, null, null, null, null, null, null, null, null, null, null
                    ));
                }
            }
        }
        if ("EXCHANGE:SYNC_RULES".equals(route) || !"EXCHANGE:EXCEPTIONS".equals(route)) {
            rows.add(Wave8Row.section("SEC_SYNC", "BRANCH SYNCHRONIZATION RULES",
                "Offline-Safe Deterministic Watermark", (syncRules == null ? 0 : syncRules.size()) + " rule(s)"));
            if (syncRules == null || syncRules.isEmpty()) {
                rows.add(Wave8Row.info("SYNC_EMPTY", new Object[]{
                    "No branch sync rules configured", "CLIENT / SERVER", "-", "0", "0", "Click + Sync Rule"
                }, false));
            } else {
                for (Wave8MigrationExchangeDtos.SyncRuleDto r : syncRules) {
                    rows.add(new Wave8Row(
                        "SYNC:" + r.id(), RowKind.DATA,
                        new Object[]{
                            safe(r.ruleName()),
                            safe(r.ruleType()) + " (" + safe(r.direction()) + ")",
                            r.createdAt() != null ? r.createdAt().toString() : "-",
                            safe(r.targetCompanyName()) + " @ " + safe(r.serverUrl()),
                            "AlterID " + r.lastSyncAlterId(),
                            r.active() ? "ACTIVE (" + safe(r.masterDuplicateRule()) + ")" : "INACTIVE"
                        },
                        r.id(), r.ruleName(), false,
                        null, null, null, null, r, null, null, null, null, null, null, null, null, null, null, null, null
                    ));
                }
            }
        }
        String summary = lastExchangeSummary != null && !lastExchangeSummary.isBlank()
            ? lastExchangeSummary
            : "XML <ENVELOPE> (-Dr / +Cr, XXE-Hardened) | JSONEx v1 | Excel | Exceptions & Sync";
        return new Wave8Table(EXCHANGE_HEADERS, List.copyOf(rows), summary,
            "Loaded Data Exchange (" + route + ")");
    }

    // =========================================================================
    // 4. Extensions, Custom Fields, Static .tdl & ODBC Workbench (W8-SWG-004)
    // =========================================================================

    public static Wave8Table renderExtensionWorkbench(
        String activeTab,
        List<Wave8MigrationExchangeDtos.ExtensionPackageDto> packages,
        List<Wave8MigrationExchangeDtos.CustomFieldDefDto> customFields,
        List<Wave8MigrationExchangeDtos.TdlImportProjectDto> tdlProjects,
        Wave8MigrationExchangeDtos.TdlImportProjectDto activeTdlProject,
        Wave8MigrationExchangeDtos.OdbcProjectionQueryResponse odbcResponse,
        Wave8MigrationExchangeDtos.EvaluatePreviewResponse lastEval
    ) {
        List<Wave8Row> rows = new ArrayList<>();
        if ("CUSTOM_FIELDS".equalsIgnoreCase(activeTab)) {
            rows.add(Wave8Row.section("SEC_CF", "CUSTOM FIELDS & SEMANTIC ANCHORS",
                "STANDARD & SELECTED_PRIVATE (Tink AEAD)",
                (customFields == null ? 0 : customFields.size()) + " field(s)"));
            if (customFields == null || customFields.isEmpty()) {
                rows.add(Wave8Row.info("CF_EMPTY", new Object[]{
                    "No custom fields defined", "LEDGER / STOCK_ITEM / VOUCHER", "STANDARD", "-", "-", "Click + Custom Field"
                }, false));
            } else {
                for (Wave8MigrationExchangeDtos.CustomFieldDefDto cf : customFields) {
                    boolean priv = "SELECTED_PRIVATE".equalsIgnoreCase(cf.protectionClass());
                    rows.add(new Wave8Row(
                        "CF:" + cf.id(), !cf.active() ? RowKind.ALERT : RowKind.DATA,
                        new Object[]{
                            safe(cf.label()) + " (" + safe(cf.fieldCode()) + ")",
                            safe(cf.ownerEntityType()) + " @ " + safe(cf.uiAnchor()),
                            safe(cf.protectionClass()) + (priv ? " [AEAD]" : ""),
                            safe(cf.dataType()),
                            "ns=" + safe(cf.namespace()) + (cf.requiredFlag() ? " [REQ]" : ""),
                            cf.active() ? "ACTIVE (v" + cf.versionNo() + ")" : "INACTIVE"
                        },
                        cf.id(), cf.fieldCode(), !cf.active(),
                        null, null, null, null, null, cf, null, null, null, null, null, null, null, null, null, null, null
                    ));
                }
            }
            return new Wave8Table(EXTENSION_HEADERS, List.copyOf(rows),
                "Custom Fields (" + (customFields == null ? 0 : customFields.size()) + ") | Tink AEAD SELECTED_PRIVATE",
                "Loaded Custom Fields");
        }

        if ("TDL_IMPORTER".equalsIgnoreCase(activeTab)) {
            rows.add(Wave8Row.section("SEC_TDL", "STATIC .TDL IMPORTER (ZERO RUNTIME EXECUTION)",
                "5-Disposition Functional Parity Matrix",
                (tdlProjects == null ? 0 : tdlProjects.size()) + " project(s)"));
            if (tdlProjects != null) {
                for (Wave8MigrationExchangeDtos.TdlImportProjectDto proj : tdlProjects) {
                    boolean warn = proj.hasCompiledTcpBlock() || proj.hasNativeDllBlock() || proj.hasUnresolvedIncludes();
                    rows.add(new Wave8Row(
                        "TDL:" + proj.id(), warn ? RowKind.ALERT : RowKind.DATA,
                        new Object[]{
                            safe(proj.projectName()) + " [" + safe(proj.fileName()) + "]",
                            "Constructs: " + proj.constructs().size() + " | Matrix: " + proj.parityMatrix().size(),
                            "STATIC_ONLY (SHA " + shortHash(proj.sourceSha256Hex()) + ")",
                            "v=" + safe(proj.sourceVersionClaim()),
                            formatCountsMap(proj.summaryCounts()),
                            safe(proj.status())
                        },
                        proj.id(), proj.projectName(), warn,
                        null, null, null, null, null, null, null, proj, null, null, null, null, null, null, null, null, null
                    ));
                }
            }
            if (activeTdlProject != null && !activeTdlProject.parityMatrix().isEmpty()) {
                rows.add(Wave8Row.section("SEC_MATRIX", "5-DISPOSITION PARITY MATRIX — " + safe(activeTdlProject.projectName()),
                    "Export JSON / CSV / PDF [Ctrl+P]", activeTdlProject.parityMatrix().size() + " row(s)"));
                for (Wave8MigrationExchangeDtos.TdlParityMatrixRowDto m : activeTdlProject.parityMatrix()) {
                    boolean bad = "UNSUPPORTED".equalsIgnoreCase(m.disposition())
                        || "BLOCKED_DEPENDENCY".equalsIgnoreCase(m.disposition());
                    rows.add(Wave8Row.info("MAT:" + m.rowNo(), new Object[]{
                        "#" + m.rowNo() + " " + safe(m.constructIdentifier()),
                        safe(m.targetComponent()),
                        safe(m.disposition()),
                        safe(m.sourceRef()),
                        safe(m.requiredBehaviour()),
                        safe(m.executionStatus())
                    }, bad));
                }
            }
            return new Wave8Table(EXTENSION_HEADERS, List.copyOf(rows),
                "Static .tdl Importer | 5 Dispositions: TRANSLATED_VERIFICATION_PENDING, REQUIRES_MAPPING, UNSUPPORTED, BLOCKED_DEPENDENCY, NOT_APPLICABLE_WITH_EXPLANATION",
                "Loaded Static .tdl Importer");
        }

        if ("ODBC".equalsIgnoreCase(activeTab)) {
            rows.add(Wave8Row.section("SEC_ODBC", "READ-ONLY ODBC PROJECTION QUERY RUNNER",
                "Company-RLS Parameterized Projections",
                odbcResponse == null ? "Select projection & run" : odbcResponse.rowCount() + " row(s)"));
            if (odbcResponse != null) {
                for (int i = 0; i < odbcResponse.rows().size(); i++) {
                    Map<String, String> row = odbcResponse.rows().get(i);
                    List<String> vals = new ArrayList<>(row.values());
                    rows.add(Wave8Row.info("ODBC:" + i, new Object[]{
                        vals.size() > 0 ? vals.get(0) : "-",
                        vals.size() > 1 ? vals.get(1) : "-",
                        odbcResponse.projection(),
                        vals.size() > 2 ? vals.get(2) : "-",
                        vals.size() > 3 ? vals.get(3) : "-",
                        vals.size() > 4 ? vals.get(4) : row.toString()
                    }, false));
                }
            }
            return new Wave8Table(EXTENSION_HEADERS, List.copyOf(rows),
                "Read-Only ODBC Projection Runner" + (odbcResponse != null
                    ? " | " + odbcResponse.projection() + " (" + odbcResponse.rowCount() + " rows)" : ""),
                "Loaded ODBC Projection Runner");
        }

        // Default tab: MC-EXTENSION-PACKAGE-1 Packages & FEEL/DMN Preview
        rows.add(Wave8Row.section("SEC_PKG", "MC-EXTENSION-PACKAGE-1 DECLARATIVE PACKAGES",
            "DRAFT -> VALIDATED -> ACTIVE / SUSPENDED -> RETIRED",
            (packages == null ? 0 : packages.size()) + " package(s)"));
        if (packages == null || packages.isEmpty()) {
            rows.add(Wave8Row.info("PKG_EMPTY", new Object[]{
                "No extension packages registered", "MC-EXTENSION-PACKAGE-1", "ZERO_RUNTIME_TDL", "-", "-", "Click + Package"
            }, false));
        } else {
            for (Wave8MigrationExchangeDtos.ExtensionPackageDto pkg : packages) {
                boolean retired = "RETIRED".equalsIgnoreCase(pkg.status());
                rows.add(new Wave8Row(
                    "PKG:" + pkg.id(), retired ? RowKind.ALERT : RowKind.DATA,
                    new Object[]{
                        safe(pkg.displayName()) + " [" + safe(pkg.namespace()) + "]",
                        "Rev " + pkg.revisionNo() + " | Binding: " + safe(pkg.bindingState()),
                        "Pure-BigDecimal FEEL/DMN",
                        "SHA " + shortHash(pkg.definitionSha256Hex()),
                        pkg.validationDiagnostics().size() + " diag(s)",
                        safe(pkg.status())
                    },
                    pkg.id(), pkg.status(), retired,
                    null, null, null, null, null, null, pkg, null, null, null, null, null, null, null, null, null, null
                ));
            }
        }
        if (lastEval != null) {
            rows.add(Wave8Row.total("LAST_EVAL", new Object[]{
                "Last FEEL / DMN Sandbox Preview",
                "Matched: " + String.join(", ", lastEval.matchedRuleIds()),
                "AST depth=" + lastEval.astDepth() + " steps=" + lastEval.stepsConsumed(),
                safe(lastEval.resultType()),
                safe(lastEval.outcome()),
                (lastEval.valid() ? "VALID: " : "INVALID: ") + safe(lastEval.resultValue())
            }, !lastEval.valid()));
        }
        return new Wave8Table(EXTENSION_HEADERS, List.copyOf(rows),
            "Visual Extension Workbench | Zero Arbitrary Code | Pure-BigDecimal FEEL/DMN Sandbox",
            "Loaded Extension Packages (" + (packages == null ? 0 : packages.size()) + ")");
    }

    // =========================================================================
    // 5. Admin Console: Principals, RBAC Grants, Service Keys, Passkeys/OIDC/TOTP (W8-SWG-005)
    // =========================================================================

    public static Wave8Table renderAdminConsole(
        String activeTab,
        List<Wave8AdminDataOpsDtos.AdminPrincipalRecordDto> principals,
        List<Wave8AdminDataOpsDtos.ServiceKeySummaryDto> serviceKeys,
        List<Wave8AdminDataOpsDtos.PasskeySummaryDto> passkeys,
        List<Wave8AdminDataOpsDtos.OidcIssuerDto> oidcIssuers,
        List<Wave8AdminDataOpsDtos.OidcLinkDto> oidcLinks,
        Wave8AdminDataOpsDtos.TotpStatusDto totpStatus
    ) {
        List<Wave8Row> rows = new ArrayList<>();
        if ("SERVICE_KEYS".equalsIgnoreCase(activeTab)) {
            rows.add(Wave8Row.section("SEC_KEYS", "SCOPED SERVICE API KEYS (MASKED — NEVER PLAINTEXT)",
                "Protected Authority DB (ma_service_key)",
                (serviceKeys == null ? 0 : serviceKeys.size()) + " key(s)"));
            if (serviceKeys == null || serviceKeys.isEmpty()) {
                rows.add(Wave8Row.info("KEYS_EMPTY", new Object[]{
                    "No service API keys issued", "mc_sk_****", "-", "-", "-", "Click + Issue Key (Step-Up)"
                }, false));
            } else {
                for (Wave8AdminDataOpsDtos.ServiceKeySummaryDto key : serviceKeys) {
                    boolean revoked = !"ACTIVE".equalsIgnoreCase(key.state());
                    rows.add(new Wave8Row(
                        "KEY:" + key.keyId(), revoked ? RowKind.ALERT : RowKind.DATA,
                        new Object[]{
                            safe(key.label()),
                            key.effectiveMaskedPrefix(),
                            safe(key.state()),
                            String.join(", ", key.scopes()),
                            key.expiresAt() != null ? "Exp " + key.expiresAt() : "No expiry",
                            "Companies=" + key.companyAllowlist().size() + " | Endpoints=" + key.endpointAllowlist().size()
                        },
                        key.keyId(), key.state(), revoked,
                        null, null, null, null, null, null, null, null, null, key, null, null, null, null, null, null, null
                    ));
                }
            }
            return new Wave8Table(ADMIN_HEADERS, List.copyOf(rows),
                "Service API Keys | Plaintext revealed ONCE on creation, strictly masked in directory",
                "Loaded Service API Keys (" + (serviceKeys == null ? 0 : serviceKeys.size()) + ")");
        }

        if ("PASSKEYS_OIDC_TOTP".equalsIgnoreCase(activeTab)) {
            rows.add(Wave8Row.section("SEC_TOTP", "TOTP MFA STATUS (TINK AEAD)", "ma_totp_factor",
                totpStatus != null && totpStatus.enrolled() ? "ENROLLED (" + safe(totpStatus.state()) + ")" : "NOT ENROLLED"));
            if (totpStatus != null) {
                rows.add(Wave8Row.info("TOTP_STATUS", new Object[]{
                    totpStatus.enrolled() ? safe(totpStatus.label()) : "TOTP Authenticator App",
                    "RFC 6238 TOTP",
                    totpStatus.enrolled() ? safe(totpStatus.state()) : "DISABLED",
                    "Recovery codes left: " + totpStatus.remainingRecoveryCodes(),
                    totpStatus.activatedAt() != null ? totpStatus.activatedAt().toString() : "-",
                    "Use TOTP Enroll / Verify / Disable button"
                }, false));
            }
            rows.add(Wave8Row.section("SEC_PK", "WEBAUTHN FIDO2 PASSKEYS", "ma_passkey",
                (passkeys == null ? 0 : passkeys.size()) + " passkey(s)"));
            if (passkeys != null) {
                for (Wave8AdminDataOpsDtos.PasskeySummaryDto pk : passkeys) {
                    boolean revoked = !"ACTIVE".equalsIgnoreCase(pk.state());
                    rows.add(new Wave8Row(
                        "PK:" + pk.id(), revoked ? RowKind.ALERT : RowKind.DATA,
                        new Object[]{
                            safe(pk.label()),
                            "AAGUID " + shortId(pk.aaguid()),
                            safe(pk.state()),
                            "SignCount=" + pk.signCount(),
                            pk.lastUsedAt() != null ? "Used " + pk.lastUsedAt() : "Never used",
                            revoked ? "REVOKED" : "Active — Revoke available"
                        },
                        pk.id(), pk.state(), revoked,
                        null, null, null, null, null, null, null, null, null, null, pk, null, null, null, null, null, null
                    ));
                }
            }
            rows.add(Wave8Row.section("SEC_OIDC_I", "ENTERPRISE OIDC PKCE ISSUERS", "ma_oidc_issuer",
                (oidcIssuers == null ? 0 : oidcIssuers.size()) + " issuer(s)"));
            if (oidcIssuers != null) {
                for (Wave8AdminDataOpsDtos.OidcIssuerDto iss : oidcIssuers) {
                    rows.add(new Wave8Row(
                        "ISS:" + iss.issuerId(), "DISABLED".equalsIgnoreCase(iss.state()) ? RowKind.ALERT : RowKind.DATA,
                        new Object[]{
                            safe(iss.displayName()) + " [" + safe(iss.registrationId()) + "]",
                            safe(iss.issuerUri()),
                            safe(iss.state()),
                            "clientId=" + safe(iss.clientId()),
                            iss.pkceRequired() ? "PKCE S256 REQUIRED" : "Standard",
                            "Toggle ENABLED / DISABLED"
                        },
                        iss.issuerId(), iss.state(), "DISABLED".equalsIgnoreCase(iss.state()),
                        null, null, null, null, null, null, null, null, null, null, null, iss, null, null, null, null, null
                    ));
                }
            }
            rows.add(Wave8Row.section("SEC_OIDC_L", "OIDC SUBJECT LINKS", "ma_oidc_link",
                (oidcLinks == null ? 0 : oidcLinks.size()) + " link(s)"));
            if (oidcLinks != null) {
                for (Wave8AdminDataOpsDtos.OidcLinkDto link : oidcLinks) {
                    rows.add(new Wave8Row(
                        "LINK:" + link.id(), RowKind.DATA,
                        new Object[]{
                            safe(link.username()),
                            safe(link.issuerRegistrationId()) + " / " + safe(link.subject()),
                            safe(link.state()),
                            safe(link.externalEmail()),
                            link.linkedAt() != null ? link.linkedAt().toString() : "-",
                            "Revoke OIDC Link"
                        },
                        link.id(), link.subject(), false,
                        null, null, null, null, null, null, null, null, null, null, null, null, link, null, null, null, null
                    ));
                }
            }
            return new Wave8Table(ADMIN_HEADERS, List.copyOf(rows),
                "Passkeys, Enterprise OIDC PKCE & TOTP MFA Management (Protected Authority DB)",
                "Loaded Passkeys / OIDC / TOTP");
        }

        // Default tab: Users & RBAC Grants
        rows.add(Wave8Row.section("SEC_USERS", "OPERATOR PRINCIPALS & COMPANY RBAC GRANTS",
            "Roles (COMPANY_ADMIN / AUDITOR_APPROVER / SENIOR_ACCOUNTANT / DATA_ENTRY_OPERATOR / INVENTORY_CLERK / READ_ONLY_VIEWER)",
            (principals == null ? 0 : principals.size()) + " principal(s)"));
        if (principals == null || principals.isEmpty()) {
            rows.add(Wave8Row.info("USERS_EMPTY", new Object[]{
                "No principals loaded", "PERSON", "-", "-", "-", "Click + Create Principal"
            }, false));
        } else {
            for (Wave8AdminDataOpsDtos.AdminPrincipalRecordDto p : principals) {
                String st = p.effectiveStatus();
                boolean alert = !"ENABLED".equalsIgnoreCase(st);
                String grantsStr = p.companyGrants().isEmpty()
                    ? String.join(", ", p.systemRoles())
                    : p.companyGrants().stream().map(Wave8AdminDataOpsDtos.CompanyGrantSummaryDto::roleCode)
                        .reduce((a, b) -> a + ", " + b).orElse("-");
                rows.add(new Wave8Row(
                    "USER:" + p.id(), alert ? RowKind.ALERT : RowKind.DATA,
                    new Object[]{
                        safe(p.displayName()) + " (" + safe(p.username()) + ")",
                        safe(p.principalKind()) + (p.superAdmin() ? " [SUPER_ADMIN]" : ""),
                        st,
                        grantsStr,
                        "Failed=" + p.failedLoginCount() + (p.lockedUntil() != null ? " LockedUntil " + p.lockedUntil() : ""),
                        p.companyGrants().size() + " company grant(s)"
                    },
                    p.id(), p.username(), alert,
                    null, null, null, null, null, null, null, null, p, null, null, null, null, null, null, null, null
                ));
            }
        }
        return new Wave8Table(ADMIN_HEADERS, List.copyOf(rows),
            "Users, Roles & Security Console | Dual-PG18 Protected Authority DB",
            "Loaded Principals (" + (principals == null ? 0 : principals.size()) + ")");
    }

    // =========================================================================
    // 6. Fiscal Years & Accounting Period Locks (W8-SWG-005)
    // =========================================================================

    public static Wave8Table renderPeriodLocks(
        List<Wave8AdminDataOpsDtos.FiscalYearLockDto> fiscalYears,
        List<Wave8AdminDataOpsDtos.AccountingPeriodDto> periods
    ) {
        List<Wave8Row> rows = new ArrayList<>();
        rows.add(Wave8Row.section("SEC_FY", "FISCAL YEARS (If-Match + Mandatory Reason >= 5 chars)",
            "COMPANY_ADMIN / AUDITOR_APPROVER / OWNER",
            (fiscalYears == null ? 0 : fiscalYears.size()) + " FY(s)"));
        if (fiscalYears != null) {
            for (Wave8AdminDataOpsDtos.FiscalYearLockDto fy : fiscalYears) {
                boolean locked = fy.closed() || "CLOSED".equalsIgnoreCase(fy.state());
                rows.add(new Wave8Row(
                    "FY:" + fy.effectiveId(), locked ? RowKind.ALERT : RowKind.DATA,
                    new Object[]{
                        safe(fy.displayLabel()) + " [" + safe(fy.code()) + "]",
                        safe(fy.periodCode()),
                        fy.startDate() + " .. " + fy.endDate(),
                        locked ? "CLOSED" : safe(fy.state()),
                        fy.resolvedIfMatchEtag(),
                        locked ? "FY Locked" : "FY Open — Lock FY available"
                    },
                    fy.effectiveId(), fy.code(), locked,
                    null, null, null, null, null, null, null, null, null, null, null, null, null, fy, null, null, null
                ));
            }
        }
        rows.add(Wave8Row.section("SEC_PER", "MONTHLY ACCOUNTING PERIODS",
            "OPEN / SOFT_LOCKED / CLOSED",
            (periods == null ? 0 : periods.size()) + " period(s)"));
        if (periods != null) {
            for (Wave8AdminDataOpsDtos.AccountingPeriodDto per : periods) {
                boolean locked = !"OPEN".equalsIgnoreCase(per.state());
                rows.add(new Wave8Row(
                    "PER:" + per.id(), locked ? RowKind.ALERT : RowKind.DATA,
                    new Object[]{
                        "Period #" + per.periodNo() + " — " + safe(per.name()),
                        per.effectiveCode(),
                        per.startDate() + " .. " + per.endDate(),
                        safe(per.state()),
                        per.resolvedIfMatchEtag(),
                        safe(per.lockedReason()).isBlank() ? "-" : safe(per.lockedReason())
                    },
                    per.id(), per.effectiveCode(), locked,
                    null, null, null, null, null, null, null, null, null, null, null, null, null, null, per, null, null
                ));
            }
        }
        return new Wave8Table(PERIOD_LOCK_HEADERS, List.copyOf(rows),
            "Fiscal Years & Period Locks | If-Match Optimistic Locking | Mandatory Reason >= 5 chars",
            "Loaded Fiscal Years & Period Locks");
    }

    // =========================================================================
    // 7. Alt+Y Company Data Operations (Backup / Restore / Split / Verify / Repair)
    // =========================================================================

    public static Wave8Table renderBackupAndRestore(
        List<Wave8AdminDataOpsDtos.BackupSnapshotDto> backups,
        Wave8AdminDataOpsDtos.RestoreCompanyResultDto lastRestore
    ) {
        List<Wave8Row> rows = new ArrayList<>();
        rows.add(Wave8Row.section("SEC_BAK", "COMPANY LOGICAL BACKUP SNAPSHOTS (.mcbak.zip)",
            "REPEATABLE READ + SHA-256 + Optional Tink AEAD",
            (backups == null ? 0 : backups.size()) + " backup(s)"));
        if (backups == null || backups.isEmpty()) {
            rows.add(Wave8Row.info("BAK_EMPTY", new Object[]{
                "No company backups created yet", "MONEYCRAFT_ZIP_V1", "-", "0", "0 B", "Click Create Backup [B]"
            }, false));
        } else {
            for (Wave8AdminDataOpsDtos.BackupSnapshotDto b : backups) {
                rows.add(new Wave8Row(
                    "BAK:" + b.id(), RowKind.DATA,
                    new Object[]{
                        safe(b.label()) + " [" + shortId(b.id()) + "]",
                        safe(b.format()) + (b.encrypted() ? " [ENCRYPTED]" : " [PLAIN]"),
                        b.createdAt() != null ? b.createdAt().toString() : "-",
                        formatCountsMap(b.recordCounts()),
                        b.sizeBytes() + " B",
                        "SHA " + shortHash(b.sha256Hex()) + " | " + safe(b.status())
                    },
                    b.id(), b.sha256Hex(), false,
                    null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, b, null
                ));
            }
        }
        if (lastRestore != null) {
            BigDecimal diff = parseDec(lastRestore.trialBalanceDifference());
            rows.add(Wave8Row.total("LAST_RESTORE", new Object[]{
                "Last Restore -> " + safe(lastRestore.restoredCompanyCode()),
                safe(lastRestore.mode()),
                lastRestore.restoredAt() != null ? lastRestore.restoredAt().toString() : "-",
                lastRestore.importedGroups() + "G / " + lastRestore.importedLedgers() + "L / "
                    + lastRestore.importedVouchers() + "V",
                "TB Diff \u20B9 " + fmt(diff),
                (lastRestore.balanced() ? "BALANCED (\u20B9 0.00)" : "UNBALANCED")
                    + " | SHA " + shortHash(lastRestore.verifiedSha256Hex())
            }, !lastRestore.balanced()));
        }
        return new Wave8Table(DATA_OPS_HEADERS, List.copyOf(rows),
            "Alt+Y Company Backup & Restore | Air-Gapped Local Tink AEAD | Step-Up Guarded Restore",
            "Loaded Company Backups (" + (backups == null ? 0 : backups.size()) + ")");
    }

    public static Wave8Table renderSplitFiscalYear(
        List<Wave8AdminDataOpsDtos.SplitJobDto> jobs,
        Wave8AdminDataOpsDtos.SplitJobDto activePreview
    ) {
        List<Wave8Row> rows = new ArrayList<>();
        rows.add(Wave8Row.section("SEC_SPLIT", "FINANCIAL YEAR SPLIT JOBS",
            "Pre-Split Integrity Gate + \u20B9 0.00 Opening Carry-Forward",
            (jobs == null ? 0 : jobs.size()) + " job(s)"));
        if (jobs != null) {
            for (Wave8AdminDataOpsDtos.SplitJobDto j : jobs) {
                BigDecimal varAmt = parseDec(j.varianceAmount());
                boolean bad = !j.preCheckPassed() || varAmt.compareTo(BigDecimal.ZERO) != 0;
                rows.add(new Wave8Row(
                    "SPLIT:" + j.id(), bad ? RowKind.ALERT : RowKind.DATA,
                    new Object[]{
                        safe(j.period1CompanyCode()) + " / " + safe(j.period2CompanyCode()),
                        "Split " + j.splitDate(),
                        j.createdAt() != null ? j.createdAt().toString() : "-",
                        "\u20B9 " + fmt(j.openingTbDr()) + " (" + j.carryForwardLedgerCount() + " ledgers)",
                        "\u20B9 " + fmt(j.openingTbCr()) + " (" + j.carryForwardBillCount() + " bills)",
                        safe(j.status()) + " | Var \u20B9 " + fmt(varAmt)
                    },
                    j.id(), j.status(), bad,
                    null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, j
                ));
            }
        }
        if (activePreview != null) {
            rows.add(Wave8Row.section("SEC_CF_LEDGERS", "SPLIT PREVIEW CARRY-FORWARD BALANCES (" + activePreview.splitDate() + ")",
                activePreview.preCheckPassed() ? "PRE-CHECK PASSED" : "PRE-CHECK BLOCKED",
                activePreview.carryForwardLedgers().size() + " ledger(s)"));
            for (Wave8AdminDataOpsDtos.CarryForwardLedgerDto cf : activePreview.carryForwardLedgers()) {
                rows.add(Wave8Row.info("CFL:" + cf.sourceLedgerId(), new Object[]{
                    safe(cf.ledgerName()),
                    safe(cf.groupName()) + " [" + safe(cf.nature()) + "]",
                    String.valueOf(activePreview.splitDate()),
                    "\u20B9 " + fmt(cf.openingDebit()),
                    "\u20B9 " + fmt(cf.openingCredit()),
                    "Carry-Forward Opening"
                }, false));
            }
        }
        return new Wave8Table(DATA_OPS_HEADERS, List.copyOf(rows),
            "Alt+Y Split Financial Year | Step-Up Guarded | Exact \u20B9 0.00 Opening Carry-Forward",
            "Loaded Split Financial Year Workbench");
    }

    public static Wave8Table renderVerifyAndRepair(
        Wave8MigrationExchangeDtos.DataVerificationReportDto verification,
        List<Wave8AdminDataOpsDtos.DataRepairRunDto> repairRuns
    ) {
        List<Wave8Row> rows = new ArrayList<>();
        if (verification != null) {
            BigDecimal tbDiff = parseDec(verification.trialBalanceDifference());
            rows.add(Wave8Row.section("SEC_VER", "COMPANY DATA VERIFICATION CERTIFICATE",
                safe(verification.companyName()),
                verification.readyForSplitOrSync() ? "READY FOR SPLIT / SYNC" : "ISSUES DETECTED"));
            for (Wave8MigrationExchangeDtos.DataVerificationCheckDto chk : verification.checks()) {
                boolean fail = !"PASS".equalsIgnoreCase(chk.status()) && !"OK".equalsIgnoreCase(chk.status());
                rows.add(Wave8Row.info("CHK:" + safe(chk.checkCode()), new Object[]{
                    safe(chk.checkTitle()),
                    safe(chk.checkCode()),
                    "Verification Check",
                    "Issues: " + chk.issueCount(),
                    safe(chk.detail()),
                    safe(chk.status())
                }, fail));
            }
            rows.add(Wave8Row.total("VER_TOT", new Object[]{
                "Overall Integrity Summary",
                "TB Diff \u20B9 " + fmt(tbDiff),
                "Unbalanced=" + verification.unbalancedVoucherCount(),
                "UnitMismatch=" + verification.unitMismatchCount(),
                "MissingGST/HSN=" + verification.missingHsnOrGstinCount()
                    + " | Exc=" + verification.pendingImportExceptionCount(),
                verification.readyForSplitOrSync() ? "VERIFIED PASS [Ctrl+P PDF]" : "ACTION REQUIRED"
            }, !verification.readyForSplitOrSync() || tbDiff.compareTo(BigDecimal.ZERO) != 0));
        }
        rows.add(Wave8Row.section("SEC_REP", "NON-DESTRUCTIVE DATA REPAIR / REWRITE RUNS",
            "Append-Only Ledger & Edit Log Preserved",
            (repairRuns == null ? 0 : repairRuns.size()) + " run(s)"));
        if (repairRuns != null) {
            for (Wave8AdminDataOpsDtos.DataRepairRunDto run : repairRuns) {
                boolean unfix = run.unfixableCount() > 0 || !run.auditChainVerified();
                rows.add(Wave8Row.info("REP:" + run.id(), new Object[]{
                    "Repair Run " + shortId(run.id()),
                    safe(run.mode()),
                    run.createdAt() != null ? run.createdAt().toString() : "-",
                    "Found " + run.issuesFoundCount() + " / Repaired " + run.issuesRepairedCount(),
                    "Unfixable " + run.unfixableCount(),
                    safe(run.status()) + " | Chain=" + (run.auditChainVerified() ? "OK" : "BROKEN")
                }, unfix));
                for (Wave8AdminDataOpsDtos.DataRepairFindingDto f : run.findings()) {
                    rows.add(Wave8Row.info("FND:" + safe(f.code()), new Object[]{
                        "  -> " + safe(f.message()),
                        safe(f.code()) + " [" + safe(f.category()) + "]",
                        safe(f.severity()),
                        f.repairable() ? "Repairable" : "Manual Review",
                        f.repaired() ? "Repaired" : "Open",
                        f.repaired() ? "FIXED" : "FLAGGED"
                    }, !f.repaired()));
                }
            }
        }
        return new Wave8Table(DATA_OPS_HEADERS, List.copyOf(rows),
            "Alt+Y Verify & Repair Company Data | Ctrl+P exports data-verification PDF Certificate",
            "Loaded Company Data Verification & Repair");
    }

    public static BigDecimal parseDec(String raw) {
        if (raw == null || raw.isBlank()) {
            return ZERO;
        }
        try {
            return new BigDecimal(raw.replace(",", "").replace("\u20B9", "").trim())
                .setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException ex) {
            return ZERO;
        }
    }

    public static String fmt(String raw) {
        return fmt(parseDec(raw));
    }

    public static String fmt(BigDecimal val) {
        return (val == null ? ZERO : val.setScale(2, RoundingMode.HALF_UP)).toPlainString();
    }

    private static String safe(String v) {
        return v == null ? "" : v;
    }

    private static String shortId(UUID id) {
        return id == null ? "-" : id.toString().substring(0, 8);
    }

    private static String shortHash(String hex) {
        if (hex == null || hex.isBlank()) {
            return "-";
        }
        return hex.length() <= 12 ? hex : hex.substring(0, 12) + "...";
    }

    private static String formatCountsMap(Map<String, Integer> counts) {
        if (counts == null || counts.isEmpty()) {
            return "-";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return sb.toString();
    }
}
