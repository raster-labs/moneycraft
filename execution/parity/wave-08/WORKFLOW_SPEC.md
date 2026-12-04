# MoneyCraft Wave 8 — Clean-Room Business Workflow & Behavioral Specification (`WORKFLOW_SPEC.md`)

- **Wave**: Wave 8 — Native `.1800` Migration, XML/`JSONEx`/Spreadsheet Data Exchange, Extensions/TDL Workbench & Admin/Operations Console (`Alt+K`, `Alt+Y`, `Alt+O`, `Alt+E`, `Alt+Z`)
- **Baseline**: MoneyCraft `1.1.0` (Dual-PG18, Spring Boot 4.1 WAR, Angular 22 Signals, Java 25 Swing, Standalone `reader/`)
- **Governance**: Clean-Room Behavioral Specification (`GEN-001`–`GEN-006`, `SEC-015`, `NAM-001`, `MCJ1-DATA-01`, `FND-DATA-070`, Zero Software-Key Licensing & Air-Gapped Default)
- **Authoritative Evidence Tags**:
  - `[observed]` — Directly verified in authorized official manuals (`argon_workspace/reference_manuals/`), live lab oracles (`argon_workspace/windows_lab_oracles/`), `Doc 59`, or audited MoneyCraft source code.
  - `[inferred]` — Architectural parity extension derived from MoneyCraft REA `v0.7.0` / EGM `v0.6.0` / Dual-PG18 invariants where the reference desktop product lacks a server-side equivalent (e.g., WebAuthn Passkeys, Scoped Service API Keys, `MC-AUDIT-2` Quarantine, Air-Gap-Safe Tink AEAD Backup).

---

## 1. Authoritative Evidence & Ground-Truth Oracles

### 1.1 Primary Reference Manuals (`argon_workspace/reference_manuals/`)
- `[manual:data-management__import-data.md]` — Import Data (XML, JSON, Excel, Mapping Templates, Sample Excel, Resolve Data Exceptions).
- `[manual:how-to-export-import-entire-data-masters-transactions-to-a-new-company.md]` — Full Masters & Transactions round-trip export/import.
- `[manual:import-data-using-any-excel-file.md]`, `[manual:exclude-rows-in-excel.md]`, `[manual:map-nett-amount-values.md]` — Custom Excel mapping templates, row exclusion, and Nett Amount mapping.
- `[manual:method-specific-integration__xml.md]`, `[manual:sample-xml.md]` — `<ENVELOPE>` XML schema & universal sign law.
- `[manual:tally-prime-integration-using-json-1.md]` — Release 7.0–7.2 native `JSONEx` (`version: 1`, `svExportFormat: JSONEx`, string-encoded Amount/Quantity/Rate/Date types).
- `[manual:data-management__backup-restore-data.md]` — Manual Backup, Backup Password encryption, Restore with overwrite protection, and Backup management.
- `[manual:tally-prime__security-management-in-tallyprime.md]` — Users, Security Levels, Password Policies, cut-off date / back-dated voucher restrictions, and access revocation.
- `[manual:edit-log-in-tallyprime-faq.md]`, `[manual:tracking-modifications.md]` — MCA Edit Log immutability (`MIGRATE_IN` / `CREATE` / `ALTER` / `CANCEL` / `DELETE`).
- `[manual:release-notes-tally-prime-developer-7.md]` — TDL static capabilities vs. MoneyCraft zero-TDL-runtime declarative migration target.
- `[doc59:59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md]` — Top Omni-Bar (`Alt+K`, `Alt+Y`, `Alt+Z`, `Alt+O`, `Alt+E`, `Alt+G`) & Gateway menus.

### 1.2 Live Lab Ground-Truth Oracle — `Company 100000` (`ABC & Co`) `[observed]`
Source: `[oracle:windows_lab_oracles/INDEX.md]`, `[oracle:windows_lab_oracles/100000/]`, `[oracle:execution/G1_BINARY_FORMAT_SPEC.md]`.

| Oracle Metric | Ground-Truth Exact Value (`BigDecimal`) | Tolerance |
| --- | ---: | ---: |
| Company Code & Name | `100000` — `ABC & Co` | Exact |
| Predefined + Active Account Groups | `28` | `0` |
| Active Ledgers | `24` | `0` |
| Posted Vouchers | `13` | `0` |
| Trial Balance Gross Total (Dr == Cr) | `₹ 3,65,376.00` | `₹ 0.00` |
| Trial Balance Net Closing Total (Dr == Cr) | `₹ 3,38,580.00` | `₹ 0.00` |
| Profit & Loss — Sales Accounts | `₹ 1,99,900.35` | `₹ 0.00` |
| Profit & Loss — Purchase Accounts | `₹ 1,19,744.65` | `₹ 0.00` |
| Profit & Loss — Net Profit | `₹ 80,155.41` | `₹ 0.00` |
| Balance Sheet Total (Liabilities == Assets) | `₹ 1,83,099.00` | `₹ 0.00` |
| Migration Reconciliation Variance (`|src - staged|` & `|src - committed|`) | `₹ 0.00` | `₹ 0.00` (Hard Commit Gate) |

---

## 2. Sub-Domain A — Standalone Clean-Room `.1800` Reader & Staged Migration (`WF-MIG-*`)

### 2.1 Standalone Reader Module Purity Contract (`moneycraft-target/reader/`) `[observed]`
- **Artifact**: `com.raster.moneycraft:moneycraft-reader` (`reader/pom.xml:21-33`).
- **Hard Purity Invariants**:
  1. **Zero Spring / Zero Servlet / Zero DB / Zero Network Dependencies**: `reader/pom.xml` MUST have zero compile/runtime dependencies outside JDK `java.base` + `java.xml`.
  2. **Zero Floating-Point Arithmetic (`MCJ1-DATA-01`)**: `SnapshotTrialBalanceCalculator` MUST use `java.math.BigDecimal` (`MathContext.DECIMAL128`) exclusively; `float`/`double` are forbidden.
  3. **Zero `.lic` / Activation Access (`SEC-015`)**: `Sector512PageReader` (`lines 39-42, 68-72`) and `CompanionXmlSnapshotParser` (`line 280`) MUST throw `SecurityException` / `IllegalArgumentException` if any requested path matches `*.lic`, `*lic*.tsf`, or activation artifacts.
  4. **Strict Read-Only Directory Access (`GEN-001`)**: Opens binary files (`Manager.1800`, `TranMgr.1800`, `CmpSave.1800`, `Company.1800`, `LinkMgr.1800`, `TSum.1800`) exclusively via `StandardOpenOption.READ`; never modifies timestamps or contents.
  5. **Purchase Return (Debit Note) Inventory Cost Layer Invariant (`W8-RDR-001`)**: Outward Purchase Return (`Debit Note`) movements MUST adjust the corresponding inward purchase lot/cost layer rather than consuming FIFO layers as an ordinary sale, while preserving `Company 100000` (`ABC & Co`) exact `₹ 0.00` reconciliation.
  6. **Per-Ledger Reconciliation Breakdown (`W8-RDR-002`)**: `ReconciliationSummary` MUST expose exact per-ledger source debit/credit balances (`Map<String, LedgerTrialRow>`) so staged migration persists a real `ledger_level_diff_json` instead of `'[]'`.

### 2.2 `WF-MIG-001` — Stage `.1800` Company Snapshot (Server Path or `.zip` Upload) `[observed]`
- **Preconditions**: Active company selected; operator holds `COMPANY_ADMIN` or `INSTALLATION_OWNER`; system NOT in `QUARANTINED` state.
- **Screen Path**:
  - Web: `Alt+O (Import) -> Native .1800 Migration` OR `Alt+G -> Native .1800 Migration` -> `/app/exchange/migration`.
  - Swing: `Alt+O -> Native .1800 Migration` OR `Alt+G -> Native .1800 Migration` -> `EXCHANGE:LEGACY_1800`.
- **Entry & Focus Flow**:
  1. Operator chooses staging source mode:
     - **Mode A (Multipart `.zip` Bundle Upload — `W8-SRV-004`)**: `POST /api/v1/companies/{companyId}/imports/legacy-1800/stage-upload` (headers: `Idempotency-Key`; multipart `.zip` containing `.1800` binary store + optional companion XML). Server enforces max archive size, zip-slip canonical path rejection, and `.lic` entry rejection, extracting into an ephemeral temp dir deleted in `finally`.
     - **Mode B (Allowlisted Server Path)**: `POST /api/v1/companies/{companyId}/imports/legacy-1800/stage` (`{ snapshotDirectoryPath, label }`). Server validates `snapshotDirectoryPath` resolves inside `moneycraft.migration.allowed-roots` with no symlink escape and zero `.lic` files.
  2. Server invokes standalone `TallySnapshotReader.read(path, ReaderOptions.strict())`:
     - Verifies Sector-0 512-byte magic header (`Tally` store signature) and `CmpSave.1800` shadow parity.
     - Computes deterministic SHA-256 over all read `.1800` files.
     - Parses Groups, Ledgers, UOMs, Godowns, Stock Groups, Stock Items, Voucher Types, and Vouchers into `mc_import_staging_record` (`V003`).
     - Runs `SnapshotTrialBalanceCalculator` and persists 6-metric proof + real per-ledger breakdown (`ledger_level_diff_json`) into `mc_import_reconciliation_proof`.
  3. Status transitions: `mc_import_job.status = 'PROOF_READY'` when `is_zero_variance == true` (variance `Dr == 0.00` AND `Cr == 0.00`), or `'STAGED'` with `is_zero_variance = false` and explicit per-ledger mismatch diagnostics when variance `!= 0.00`.
- **Side Effects**: Zero rows written to live `mc_account_group`, `mc_ledger`, `mc_stock_item`, or `mc_journal` until explicit commit; `MC-AUDIT-2` event `MIGRATION_STAGE_1800` appended.

### 2.3 `WF-MIG-002` — Inspect Staged Trial Balance, Entity/Voucher Previews & Reconciliation Proof `[observed]`
- **Preconditions**: Existing `mc_import_job` in `STAGED`, `PROOF_READY`, or `COMMITTED` state.
- **API Endpoints**:
  - `GET /api/v1/companies/{companyId}/imports` — list all migration jobs for company.
  - `GET /api/v1/companies/{companyId}/imports/{jobId}/proof` — 6-metric reconciliation proof (`sourceGroupCount`, `sourceLedgerCount`, `sourceVoucherCount`, `sourceTbDr`, `sourceTbCr`, `stagedTbDr`, `stagedTbCr`, `committedTbDr`, `committedTbCr`, `varianceDr`, `varianceCr`, `isZeroVariance`, `ledgerLevelDiff`, `sourceSha256Hex`).
  - `GET /api/v1/companies/{companyId}/imports/{jobId}/records?entityType=&status=&limit=100&offset=0` (`W8-SRV-003`) — inspect individual staged Groups, Ledgers, Stock Items, and Vouchers before commit.
- **UI Expectations (Web + Swing)**:
  - Displays 6-metric KPI cards with exact `₹` Indian tabular formatting (`Manrope 4.505`).
  - Highlights `ZERO VARIANCE VERIFIED (₹ 0.00)` (jade badge) vs. `COMMIT BLOCKED — VARIANCE ₹ X.XX` (crimson alert + per-ledger diff table).
  - Keyboard-navigable staged records filterable by `GROUP`, `LEDGER`, `UOM`, `GODOWN`, `STOCK_GROUP`, `STOCK_ITEM`, `VOUCHER`.

### 2.4 `WF-MIG-003` — Atomic Commit with Hard `₹ 0.00` Variance Gate & MCA Edit Log `MIGRATE_IN` `[observed]`
- **Preconditions**: `mc_import_job.status` in `('STAGED', 'PROOF_READY')`; operator holds `COMPANY_ADMIN` or `INSTALLATION_OWNER`; `Idempotency-Key` header provided.
- **API Endpoint**: `POST /api/v1/companies/{companyId}/imports/{jobId}/commit`
- **Hard Blocking Rules (`W8-SRV-001`)**:
  1. **Pre-Commit Gate**: If `mc_import_reconciliation_proof.is_zero_variance != true` OR `variance_dr != 0` OR `variance_cr != 0`, server MUST reject immediately with HTTP `422 Unprocessable Entity` (`errorCode: "MC-MIG-NONZERO-VARIANCE"`) without promoting a single row.
  2. **Atomic Promotion (Single ACID Transaction)**:
     - Promotes Groups -> Ledgers -> Inventory Masters (UOM, Godown, Stock Group, Stock Item) -> Voucher Types -> Vouchers + GL Entries + Bill/Cost/Bank/Inventory Allocations in deterministic lock order.
     - **Edit Log Parity (`W8-SRV-005`)**: EVERY promoted master (including UOM, Godown, Stock Group, Stock Item) AND every promoted voucher MUST record `mc_edit_log_version` with `version_no = 1`, `operation = 'MIGRATE_IN'`, and `source_import_job_id = jobId`.
  3. **Post-Commit Live Verification Gate (`W8-SRV-001`)**:
     - Computes live PostgreSQL Trial Balance (`SUM(DR)`, `SUM(CR)`) on the target company inside the same transaction before commit.
     - If `|liveDr - sourceDr| != 0.00` OR `|liveCr - sourceCr| != 0.00` OR `liveDr != liveCr`, server MUST throw `422 MC-MIG-POST-COMMIT-VARIANCE` forcing full PostgreSQL transaction rollback (never persisting `status = 'COMMITTED'` with `is_zero_variance = false`!).
  4. Marks `mc_import_job.status = 'COMMITTED'`, records `committed_at` / `committed_by`, updates `mc_import_reconciliation_proof`, and appends `MC-AUDIT-2` event `MIGRATION_COMMIT_1800`.

### 2.5 `WF-MIG-004` — Rollback / Discard Staged Batch `[inferred]`
- **Preconditions**: `mc_import_job.status` in `('STAGED', 'PROOF_READY', 'FAILED')` (already committed jobs CANNOT be cancelled; returns `409 Conflict MC-MIG-ALREADY-COMMITTED`).
- **API Endpoint (`W8-SRV-002`)**: `POST /api/v1/companies/{companyId}/imports/{jobId}/cancel` (headers: `Idempotency-Key`; optional `{ reason }`).
- **Side Effects**: Marks `mc_import_job.status = 'CANCELLED'`, purges/marks associated `mc_import_staging_record` rows as discarded, appends `MC-AUDIT-2` event `MIGRATION_CANCEL_1800`.

### 2.6 `WF-MIG-005` — Download Migration Reconciliation Proof Certificate (PDF & JSON) `[inferred]`
- **API Endpoint (`W8-SRV-015`)**:
  - `POST /api/v1/companies/{companyId}/reports/migration-reconciliation/pdf` (`{ jobId }`) — Brand v0.2.0 PDF Certificate with SHA-256 source digest, 6-metric table, per-ledger variance schedule, and `MC-AUDIT-2` sequence reference.
  - Client JSON export of `ImportJobProofDto` for external auditor sign-off.

---

## 3. Sub-Domain B — Tally XML `<ENVELOPE>`, Release 7.2 `JSONEx` & 7-Step Guided Spreadsheet Importer (`WF-EXG-*`)

### 3.1 Universal Sign Law & Security Invariants (`[manual:method-specific-integration__xml.md]`, `[manual:tally-prime-integration-using-json-1.md]`) `[observed]`
1. **Universal Sign Law (Mandatory on XML & `JSONEx`)**:
   - **Negative Amount (`< 0`, e.g., `"-15000.00"`) = Debit (`Dr`) / Inward** (`ISDEEMEDPOSITIVE = Yes`).
   - **Positive Amount (`> 0`, e.g., `"15000.00"`) = Credit (`Cr`) / Outward** (`ISDEEMEDPOSITIVE = No`).
   - For every voucher, `SUM(ALLLEDGERENTRIES.AMOUNT) == 0.00` (exact `BigDecimal` zero).
2. **XXE / Entity Expansion Hardening**:
   - XML parser MUST set `disallow-doctype-decl = true`, `external-general-entities = false`, `external-parameter-entities = false`, `load-external-dtd = false`, `FEATURE_SECURE_PROCESSING = true`.
   - Any `<!DOCTYPE>` or `<!ENTITY>` payload MUST be rejected with HTTP `400` / `422` (`MC-EXG-XXE-BLOCKED`).
   - Sanitize legacy `&#4;` control-character entity references (`&#4; Primary` -> `Primary`) prior to DOM parsing.
3. **Exact Scale Arithmetic (`MCJ1-DATA-01`, `W8-SRV-006`)**:
   - XML and `JSONEx` parsers MUST validate and preserve the active company's `currency_scale` (`0..6`), rejecting over-scale amounts rather than silently rounding with hardcoded `scale = 2` (`RoundingMode.HALF_UP`).
   - `JSONEx` (`version: 1`) MUST serialize all monetary, quantity, and tax-rate fields as exact JSON strings (never IEEE-754 JSON numbers).
4. **Spreadsheet Safety Invariants (`[manual:data-management__import-data.md]`, `SpreadsheetFormatParser.java`)**:
   - **Excel `1900-02-29` Leap-Year Bug Rejection**: Spreadsheet serial date `60` (which Lotus 1-2-3 / Excel maps to non-existent `1900-02-29`) or literal `"1900-02-29"` MUST be flagged as a blocking row error (`MC-SPR-INVALID-DATE-1900-LEAP`) during dry-run and rejected on commit.
   - **Formula Cell Consent Gate (`cachedFormulaConsent`)**: If any imported `.xlsx`/`.xls`/`.xlsm`/`.ods` cell contains a formula (`CellType.FORMULA`), server MUST surface `formulaCellCount > 0` in preview and BLOCK execution (`422 MC-SPR-FORMULA-CONSENT-REQUIRED`) unless the operator explicitly confirms `cachedFormulaConsent = true` (acknowledging cached values will be read without evaluating macros/formulas).
   - **OWASP CSV Formula-Injection Neutralization (`W8-SRV-007`)**: Every exported CSV/Excel error report or reconciliation report cell whose trimmed or raw value starts with `=`, `+`, `-`, `@`, `\t`, or `\r` MUST be prefixed with a single apostrophe (`'`) before writing.

### 3.2 `WF-EXG-001` — Export & Import Canonical XML `<ENVELOPE>` `[observed]`
- **Screen Path**: `Alt+E (Export)` / `Alt+O (Import)` -> `Masters` / `Transactions` (`XML`).
- **Endpoints**:
  - `POST /api/v1/companies/{companyId}/exports/xml` (`{ scope: "ALL"|"MASTERS"|"VOUCHERS", fromDate, toDate }`) -> returns UTF-8 `<ENVELOPE>` XML with `<HEADER>`, `<BODY><IMPORTDATA>`, strict `-Dr / +Cr` signs, and pure-ASCII comments.
  - `POST /api/v1/companies/{companyId}/imports/xml` (accepts `application/json` `{ xmlContent }` OR `application/xml` raw body; `Idempotency-Key`) -> XXE check -> GUID-idempotent upsert of Masters and balanced Vouchers -> records `MC-AUDIT-2` & MCA Edit Log v1 -> returns `{ createdMasters, alteredMasters, createdVouchers, skippedDuplicates, exceptionsCount }`.
- **UI (Web + Swing)**: File picker (`<input type="file" accept=".xml">` / `JFileChooser`) for import + one-click file download/save for export (never forcing raw XML paste into a textarea).

### 3.3 `WF-EXG-002` — Export & Import Release 7.2 `JSONEx` (`version: 1`) `[observed]`
- **Screen Path**: `Alt+E` / `Alt+O` -> `JSONEx (Release 7.2)`.
- **Endpoints**:
  - `POST /api/v1/companies/{companyId}/exports/jsonex` -> returns deterministic `JSONEx` envelope (`{ version: "1", svExportFormat: "JSONEx", companyName, tallymessage: [...] }`) with string-encoded `BigDecimal` amounts following `-Dr / +Cr` sign law.
  - `POST /api/v1/companies/{companyId}/imports/jsonex` -> validates envelope structure, exact string decimals, and balanced vouchers -> idempotent upsert -> returns structured import summary + exception records for any malformed rows.

### 3.4 `WF-EXG-003` — 7-Step Guided Spreadsheet Importer (`.xlsx`, `.xls`, `.xlsm`, `.ods`, `.csv`) `[observed]`
- **Screen Path**: `Alt+O -> Guided Spreadsheet Import` OR `Alt+G -> Guided Spreadsheet Import` -> Web `/app/exchange/spreadsheet` | Swing `EXCHANGE:SPREADSHEET`.
- **Exact 7-Step Wizard Flow**:
  1. **Step 1 — Upload & Target Entity Selection**: Operator uploads `.xlsx` / `.xls` / `.xlsm` / `.ods` / `.csv` (base64 or multipart) and picks target `entityType` (`LEDGER`, `STOCK_ITEM`, `ACCOUNTING_VOUCHER`, `ITEM_INVOICE_VOUCHER`, `GROUP`, `GODOWN`, `UOM`) and optional saved `templateId`. Calls `POST /api/v1/companies/{companyId}/spreadsheet-imports/prepare` (note: Swing bug `W8-SWG-001` currently calls nonexistent `/batches`!).
  2. **Step 2 — Sheet & Header Row Detection**: Server returns `availableSheets[]`, `selectedSheetName`, `headerRowIndex`, `detectedHeaders[]`, `formulaCellCount`, and auto-suggested column mapping. Operator can switch sheet or adjust header row index and re-preview via `PUT /spreadsheet-imports/batches/{batchId}/remap`.
  3. **Step 3 — Column Mapping & Reusable Templates**: Operator maps source headers to canonical MoneyCraft target fields (including fixed ledger columns, multi-row voucher grouping keys, or Nett Amount mapping). Operator can save/update (`POST /spreadsheet-imports/templates`) or delete (`DELETE /spreadsheet-imports/templates/{templateId}`, `W8-SRV-008`) templates in `mc_import_mapping_template`.
  4. **Step 4 — Dry-Run Validation Preview & Formula Consent Gate**: Displays row-level preview (`VALID`, `WARNING`, `ERROR`), highlighting `1900-02-29` date errors, unbalanced voucher totals, missing parent groups/ledgers, and GSTIN Mod-36 errors. If `formulaCellCount > 0`, displays prominent checkbox *"Use cached formula values (formulas/macros are never executed)"* (`cachedFormulaConsent = true`).
  5. **Step 5 — Commit Mode & Idempotent Execution**: Operator selects execution mode (`ATOMIC_ALL_OR_NOTHING` vs. `PARTIAL_VALID_ROWS`) and clicks **Execute Import** (`POST /spreadsheet-imports/batches/{batchId}/execute` with `Idempotency-Key`). On interrupted/partial batches, operator can fix/remap and invoke `POST /spreadsheet-imports/batches/{batchId}/resume`, or abort via `POST /spreadsheet-imports/batches/{batchId}/cancel`.
  6. **Step 6 — Error Row Inspection & OWASP-Safe Error CSV**: Operator downloads `GET /spreadsheet-imports/batches/{batchId}/errors.csv` (all cells neutralized against CSV formula injection `= + - @ \t \r`) to correct rejected rows and re-import.
  7. **Step 7 — Reconciliation Report Export**: Operator downloads `GET /spreadsheet-imports/batches/{batchId}/reconciliation.csv` (`W8-SRV-008`) or `POST /reports/spreadsheet-reconciliation/pdf` (`W8-SRV-015`) showing staged vs. committed vs. failed row counts, total Dr/Cr imported, and SHA-256 source file hash.

### 3.5 `WF-EXG-004` — Legacy Excel / ASCII / HTML Exports & Sample Excel Templates `[observed]`
- **Endpoints**:
  - `GET /api/v1/companies/{companyId}/exchange/sample-excel?scope=LEDGER|VOUCHER|STOCK_ITEM` — downloads ready-to-fill `.xlsx` template.
  - `POST /api/v1/companies/{companyId}/exports/excel` / `exports/ascii` / `exports/html` — multi-sheet `.xlsx` (Apache POI), OWASP-safe CSV/ASCII, or self-contained HTML export.
  - `POST /api/v1/companies/{companyId}/imports/excel` — MUST delegate through `SpreadsheetFormatParser` (`W8-SRV-006`) so `1900-02-29` date rejection, formula consent, and non-ISO Excel dates work consistently.

### 3.6 `WF-EXG-005` — Import Exceptions Queue & Branch Sync Rules (`Alt+Z`) `[observed]`
- **Screen Path**: `Alt+Z (Exchange) -> Import Exceptions / Branch Sync Rules`.
- **Endpoints**:
  - `GET /api/v1/companies/{companyId}/exchange/import-exceptions` -> lists unresolved import exceptions (`mc_import_exception`).
  - `POST /api/v1/companies/{companyId}/exchange/import-exceptions/{exceptionId}/resolve` (`{ action: "RETRY"|"IGNORE"|"MAP_MASTER", mappedId }`).
  - `GET/POST /api/v1/companies/{companyId}/exchange/sync-rules` & `POST /exchange/sync-rules/{ruleId}/execute` — deterministic client/server sync rule definition & offline-safe dry-run/sync log.

---

## 4. Sub-Domain C — Extensions & Static `.tdl` Migration Workbench (`WF-EXT-*`)

### 4.1 Security & Zero-Arbitrary-Code Invariants (`MC-EXTENSION-PACKAGE-1`) `[observed]`
1. **Zero Runtime TDL / Zero Arbitrary Code Execution**: `.tdl` files are NEVER executed at runtime. MoneyCraft performs strictly static lexical/structural analysis (`TdlStaticImporterService`).
2. **Pure-`BigDecimal` Bounded `DMN 1.6 / FEEL` Engine (`BoundedFeelRuleEvaluator`)**:
   - Evaluates expressions using `BigDecimal` exclusively (zero `float`/`double`, zero JavaScript/SpEL/Groovy/reflection).
   - Enforces strict deterministic resource caps: maximum AST depth (`<= 32`), maximum evaluation steps (`<= 500`), zero loops, zero I/O.
3. **Custom Field Protection Classes (`mc_custom_field_def`)**:
   - `STANDARD`: plaintext typed value (`TEXT`, `EXACT_DECIMAL`, `DATE`, `BOOLEAN`, `ENUM`) stored with `MC-AUDIT-2` lineage.
   - `SELECTED_PRIVATE`: Tink `AES256_GCM` encrypted at rest; masked/redacted on read for non-privileged roles.

### 4.2 `WF-EXT-001` — Custom Fields & Semantic Screen Anchors CRUD `[observed]`
- **Screen Path**: `Alt+G -> Extension Workbench` -> Tab 1 `Custom Fields & Anchors` (Web `/app/extensions` | Swing `EXTENSION:WORKBENCH`).
- **Endpoints**:
  - `GET /api/v1/companies/{companyId}/extensions/custom-fields`
  - `POST /api/v1/companies/{companyId}/extensions/custom-fields` (create with reverse-DNS `namespace`, `ownerEntityType` in `LEDGER|STOCK_ITEM|VOUCHER`, `fieldCode`, `dataType`, `protectionClass`, `uiAnchor`, `requiredFlag`).
  - `PUT /api/v1/companies/{companyId}/extensions/custom-fields/{fieldId}` & `DELETE /api/v1/companies/{companyId}/extensions/custom-fields/{fieldId}` (`W8-SRV-009`: update label/required/default or soft-deactivate `active = false`).
  - `GET/PUT /api/v1/companies/{companyId}/extensions/custom-field-values/{ownerEntityType}/{entityId}` — read/write entity custom field values with `SELECTED_PRIVATE` redaction enforcement.

### 4.3 `WF-EXT-002` — `MC-EXTENSION-PACKAGE-1` Lifecycle (Create -> Validate -> Activate -> Suspend -> Retire) `[observed]`
- **Endpoints**:
  - `GET /api/v1/companies/{companyId}/extensions/packages` & `GET /extensions/bindings`
  - `POST /api/v1/companies/{companyId}/extensions/packages` — upload/create JSON Schema 2020-12 declarative package (`customFields`, `uiAnchors`, `feelRules`, `decisionTables`, `reports`, `printLayouts`, `connectorRefs`) in `DRAFT` state with deterministic SHA-256 digest (`definition_sha256_hex`).
  - `POST /api/v1/companies/{companyId}/extensions/packages/{packageId}/validate` — validates schema dialect, FEEL syntax/bounds, DMN hit policies (`UNIQUE`, `FIRST`, `COLLECT`), and custom field collisions; transitions `DRAFT -> VALIDATED` (or returns structured `ValidationDiagnosticDto[]`).
  - `POST /api/v1/companies/{companyId}/extensions/packages/{packageId}/activate` — binds validated package revision explicitly to active company (`mc_extension_binding.state = 'ACTIVE'`), recording `activated_by`, `activated_at`, and `MC-AUDIT-2`.
  - `POST /api/v1/companies/{companyId}/extensions/packages/{packageId}/suspend` — suspends active company binding without deleting history.
  - `POST /api/v1/companies/{companyId}/extensions/packages/{packageId}/retire` (`W8-SRV-009`) — transitions `mc_extension_package.status = 'RETIRED'` (per `V009:259` immutability contract: packages are never hard-deleted; active bindings are auto-suspended on retirement).

### 4.4 `WF-EXT-003` — Pure-`BigDecimal` FEEL & DMN Decision Table Sandbox Preview `[observed]`
- **Endpoint**: `POST /api/v1/companies/{companyId}/extensions/evaluate-preview` (`{ expression?, decisionTable?, inputs }`).
- **Behavior**:
  - Evaluates either a standalone FEEL expression (e.g., `ROUND(amount * 0.18, 2)`) OR a full multi-row `DmnDecisionTableDto` (`UNIQUE` / `FIRST` / `COLLECT` hit policy).
  - Returns `{ valid, resultType, resultValue, matchedRuleIds, outcome, messages, astDepth, stepsConsumed }`.
  - Rejects unsafe constructs, division by zero, AST depth overflow, or step exhaustion deterministically without mutating database state.

### 4.5 `WF-EXT-004` — Static `.tdl` Importer & 5-Disposition Parity Matrix `[observed]`
- **Screen Path**: `Alt+O -> Import Static .tdl` OR `Extension Workbench -> Static .tdl Importer & Parity Matrix`.
- **Endpoints**:
  - `GET /api/v1/companies/{companyId}/extensions/tdl-imports`
  - `POST /api/v1/companies/{companyId}/extensions/tdl-imports` (`{ projectName, fileName, sourceVersionClaim, tdlText | base64Content, includedFiles }`).
  - `GET /api/v1/companies/{companyId}/extensions/tdl-imports/{projectId}/export?format=JSON|CSV` (`W8-SRV-009`).
  - `POST /api/v1/companies/{companyId}/reports/tdl-parity-matrix/pdf` (`{ projectId }`, `W8-SRV-015`).
- **Exact Server 5-Disposition Parity Matrix Enum (`extension.models.ts:13-18`, `TdlStaticImporterService`)**:
  1. `TRANSLATED_VERIFICATION_PENDING` — Automatically translated into a draft `MC-EXTENSION-PACKAGE-1` artifact (e.g., UDF -> `mc_custom_field_def`, formula -> FEEL rule, collection/report -> declarative projection) pending human verification.
  2. `REQUIRES_MAPPING` — Structurally recognized customization needing explicit operator anchor/field mapping.
  3. `UNSUPPORTED` — Imperative runtime hook, external DLL/COM call, or arbitrary UI event override that cannot run in MoneyCraft's sandbox; emits concrete alternative architecture guidance.
  4. `BLOCKED_DEPENDENCY` — References an unresolved `#include` file or missing base object definition.
  5. `NOT_APPLICABLE_WITH_EXPLANATION` — Already covered natively by built-in MoneyCraft capabilities (e.g., F11/F12 feature toggle, GST e-Invoice, MCA Edit Log, Multi-GSTIN) with explicit explanation.

### 4.6 `WF-EXT-005` — Safe Read-Only ODBC Projection Query Runner `[observed]`
- **Endpoint**: `POST /api/v1/companies/{companyId}/extensions/odbc/query` (`{ projection: "TRIAL_BALANCE"|"LEDGERS"|"VOUCHER_REGISTER"|"STOCK_SUMMARY", columns, filters, limit }`).
- **Behavior**: Parameterized, company-RLS-scoped read-only projection query returning structured tabular rows with zero raw SQL injection surface.

---

## 5. Sub-Domain D — Admin, RBAC, Security, Passkeys, OIDC, API Keys, Fiscal Period Locks & `Alt+Y` Data Ops (`WF-ADM-*`, `WF-DAT-*`)

### 5.1 Dual-Cluster Trust Split Invariant (`FND-DATA-070`) `[observed]`
- **Protected Authority DB (`ma_*`, `:55481`)**: Owns `ma_principal`, `ma_grant`, `ma_service_key`, `ma_passkey`, `ma_totp_factor` (`V005`), `ma_oidc_issuer`, `ma_oidc_link`, `ma_super_admin_designation`, `ma_step_up_intent`, `ma_admin_receipt`, `SPRING_SESSION`.
- **Business DB (`mc_*`, `:55480`)**: Owns `mc_principal_projection` (display cache synced from Authority), `mc_fiscal_year`, `mc_fiscal_period`, `mc_company_backup_snapshot` (`V019`), `mc_company_split_job` (`V019`), `mc_data_repair_run` (`V019`), `mc_audit_event`, `mc_edit_log_version`.

### 5.2 `WF-ADM-001` — Principal Directory, User Creation, Status Transitions & Password Reset `[observed]`
- **Screen Path**: `Alt+K (Company) -> Users & Passwords` OR `Alt+G -> Users & Security Console` -> Web `/app/admin?tab=users` | Swing `ADMIN:CONSOLE`.
- **RBAC Precondition**: `INSTALLATION_OWNER` or `COMPANY_ADMIN` (only `INSTALLATION_OWNER` may designate/revoke `SUPER_ADMIN` or disable another admin).
- **Endpoints**:
  - `GET /api/v1/admin/principals` — lists `id`, `username`, `displayName`, `principalKind` (`PERSON`/`SERVICE`), `status` (`ENABLED`/`DISABLED`/`LOCKED`), `systemRole`, `superAdmin`, `lockedUntil`, `failedLoginCount`, `createdAt`, and active company grants.
  - `POST /api/v1/admin/principals` — creates local `PERSON` operator with Argon2id password verifier (`>= 12` chars policy).
  - `PATCH /api/v1/admin/principals/{principalRef}/status` (`W8-SRV-010`, requires Step-Up proof when suspending an admin) — transitions `ENABLED` / `DISABLED` / `LOCKED`, clears `locked_until` & `failed_login_count` on unlock, invalidates active `SPRING_SESSION` & native refresh tokens on disable, and syncs `mc_principal_projection`.
  - `POST /api/v1/admin/principals/{principalRef}/reset-password` (`W8-SRV-010`, requires Step-Up proof) — rotates Argon2id hash and revokes existing sessions.

### 5.3 `WF-ADM-002` — Company RBAC Role Grants & `SUPER_ADMIN` Designations `[observed]`
- **MoneyCraft Clean-Room Roles (Replacing Proprietary Presets — `NAM-001`)**:
  - `COMPANY_ADMIN` (Full Company Access), `ACCOUNTANT` (Accounting & Vouchers), `AUDITOR_APPROVER` (Checker / Period Lock / Statutory & Edit Log Audit), `DATA_ENTRY` (Create/Draft Vouchers), `VIEWER` (Read-Only Reports).
- **Endpoints**:
  - `GET /api/v1/admin/principals/{principalRef}/grants` (`W8-SRV-010`).
  - `POST /api/v1/admin/principals/{principalRef}/grants` (`{ companyId, roleName, backdatedCutoffDate?, maxBackdatedDays? }`) — assigns or updates active grant in `ma_grant`.
  - `DELETE /api/v1/admin/principals/{principalRef}/grants/{companyId}` (`W8-SRV-010`) — marks `ma_grant.state = 'REVOKED'`, records `MC-AUDIT-2`.
  - `PUT /api/v1/admin/super-admin-designations/{principalId}` & `DELETE /api/v1/admin/super-admin-designations/{principalId}` — explicit installation `SUPER_ADMIN` designation (required for Connected Portals & Banking Vault; revoking invalidates pending step-up intents).

### 5.4 `WF-ADM-003` — Scoped Service API Keys (Issue -> One-Time Plaintext Reveal -> List Masked -> Revoke) `[inferred]`
- **Endpoints**:
  - `POST /api/v1/admin/service-keys` (requires Step-Up proof `SERVICE_KEY_ISSUE` — `W8-SRV-012`) — body `{ label, scopes[], companyAllowlist[], endpointAllowlist[], expiresInDays }`. Stores Argon2id/SHA-256 verifier hash + short `key_prefix` in `ma_service_key`; returns `plaintextKey` **EXACTLY ONCE** in HTTP `201` response with copy-once warning.
  - `GET /api/v1/admin/service-keys` (`W8-SRV-011`) — lists masked `keyPrefix` (`mc_sk_live_****`), `label`, `scopes`, `companyAllowlist`, `endpointAllowlist`, `state` (`ACTIVE`/`REVOKED`/`EXPIRED`), `expiresAt`, `lastUsedAt`. Plaintext/hash NEVER returned.
  - `POST /api/v1/admin/service-keys/{keyId}/revoke` (`W8-SRV-011`, requires Step-Up proof `SERVICE_KEY_REVOKE`) — sets `ma_service_key.state = 'REVOKED'`, disables backing `SERVICE` principal, appends `ma_admin_receipt` & `MC-AUDIT-2`.

### 5.5 `WF-ADM-004` — WebAuthn Passkeys, Enterprise OIDC PKCE & TOTP MFA Management `[inferred]`
- **Passkeys (WebAuthn FIDO2)**:
  - Enroll: `POST /api/v1/auth/passkeys/register/options` -> browser/client WebAuthn ceremony -> `POST /api/v1/auth/passkeys/register/verify`.
  - Manage (`W8-SRV-012`): `GET /api/v1/auth/passkeys` (lists `id`, `label`, `aaguid`, `signCount`, `createdAt`, `lastUsedAt`, `state`) and `DELETE /api/v1/auth/passkeys/{passkeyId}` (revokes passkey in `ma_passkey`).
- **Enterprise OIDC PKCE S256**:
  - `GET /api/v1/admin/oidc/issuers`, `POST /api/v1/admin/oidc/issuers`, `PATCH /api/v1/admin/oidc/issuers/{issuerId}` (enable/disable issuer — `W8-SRV-012`), `GET/POST/DELETE /api/v1/admin/oidc/links` (manage subject-to-principal links).
- **Optional TOTP MFA (`W8-DB-002`, `W8-SRV-012`)**:
  - `POST /api/v1/auth/mfa/totp/enroll` -> returns `otpauth://` URI + QR data + single-use recovery codes (stored Tink AEAD-encrypted in `ma_totp_factor`).
  - `POST /api/v1/auth/mfa/totp/verify` -> activates factor; `DELETE /api/v1/auth/mfa/totp` (requires password/step-up) -> revokes factor.

### 5.6 `WF-ADM-005` — Fiscal Year & Period Lock Management (`OPEN` / `SOFT_LOCKED` / `CLOSED`) `[observed]`
- **Screen Path**: `Alt+Y -> Fiscal Period Locks` OR `Alt+K -> Fiscal Years & Periods` -> Web `/app/companies?mode=periods` | Swing `ADMIN:PERIOD_LOCKS`.
- **RBAC (`W8-SRV-013`)**: Permitted for `COMPANY_ADMIN`, `AUDITOR_APPROVER`, and `INSTALLATION_OWNER` (`DATA_ENTRY`/`ACCOUNTANT`/`VIEWER` receive `403 Forbidden`).
- **Endpoints**:
  - `GET /api/v1/companies/{companyId}/fiscal-years` & `GET /api/v1/companies/{companyId}/periods` (returns `versionNo` & `ETag`).
  - `POST /api/v1/companies/{companyId}/fiscal-years` (create next FY with 12 monthly periods).
  - `PATCH /api/v1/companies/{companyId}/periods/{periodId}` (headers: **required `If-Match: "vN"`** + `Idempotency-Key`; body `{ state: "OPEN"|"SOFT_LOCKED"|"CLOSED", reason }` where non-blank `reason` >= 5 chars is mandatory on lock/reopen).
  - `POST /api/v1/companies/{companyId}/fiscal-years/{fyId}/lock` (headers: **required `If-Match`** + `Idempotency-Key`; body `{ closed, reason }`).
- **Blocking Effect on Voucher Entry**:
  - Posting/altering/cancelling any voucher with `voucherDate` inside a `SOFT_LOCKED` or `CLOSED` period MUST fail with HTTP `409 Conflict` / `422` (`errorCode: "MC-ACC-PERIOD-LOCKED"`, RFC 9457 ProblemDetail stating exact period code, lock state, and reason).
  - Every lock/reopen transition records `MC-AUDIT-2` event containing `{ periodCode, previousState, newState, reason, actorPrincipalId }`.

### 5.7 `WF-DAT-001` — `Alt+Y` Company Backup (Create, List, Checksum Verify, Download) `[observed]`
- **Reference**: `[manual:data-management__backup-restore-data.md]` (air-gapped clean-room equivalent — ZERO external cloud/TallyDrive lock-in; optional backup password uses local Argon2id + Tink AES256_GCM key derivation).
- **Screen Path**: `Alt+Y (Data) -> Backup [B]` -> Web `/app/admin?tab=backup` | Swing `DATA:BACKUP`.
- **Endpoints (`W8-SRV-014`, `W8-DB-001`)**:
  - `POST /api/v1/companies/{companyId}/data/backups` (headers: `Idempotency-Key`; body `{ label, format: "MONEYCRAFT_ZIP_V1", includeEditLog: true, encryptWithPassword?: string }`) -> exports consistent `REPEATABLE READ` logical snapshot of all company masters, vouchers, GL entries, allocations, statutory records, and Edit Log -> computes deterministic `sha256Hex` + record counts -> persists `mc_company_backup_snapshot` -> appends `MC-AUDIT-2` event `DATA_BACKUP_CREATED`.
  - `GET /api/v1/companies/{companyId}/data/backups` -> lists backup history (`id`, `label`, `sha256Hex`, `sizeBytes`, `encrypted`, `recordCounts`, `createdBy`, `createdAt`).
  - `GET /api/v1/companies/{companyId}/data/backups/{backupId}/download` -> streams signed/checksummed `.mcbak.zip` archive with `X-MoneyCraft-SHA256` header.

### 5.8 `WF-DAT-002` — `Alt+Y` Company Restore (Checksum Verify + Overwrite Guard + Step-Up) `[observed]`
- **Reference**: `[manual:data-management__backup-restore-data.md]` (Best Practices: Restore to new company by default; explicit Replace confirmation).
- **Screen Path**: `Alt+Y (Data) -> Restore [R]` -> Web `/app/admin?tab=restore` | Swing `DATA:RESTORE`.
- **Endpoint (`W8-SRV-014`)**: `POST /api/v1/companies/{companyId}/data/restore` (headers: `Idempotency-Key`, `X-MoneyCraft-StepUp-Token` for `DATA_RESTORE`; multipart or stored `backupId` + optional `backupPassword` + `mode: "NEW_COMPANY"|"REPLACE_TARGET"` + `confirmOverwriteCode`).
- **Validation & Side Effects**:
  1. Verifies archive SHA-256 digest & manifest schema version; decrypts payload if password-protected (fails `401/422 MC-DATA-BACKUP-PASSWORD-INVALID` on mismatch).
  2. In `NEW_COMPANY` mode, creates a new company UUID and restores all entities + Edit Log atomically with `₹ 0.00` Trial Balance check.
  3. In `REPLACE_TARGET` mode, requires fresh Step-Up proof and confirmation code, snapshots pre-restore backup automatically, restores atomically, verifies `SUM(DR) == SUM(CR)`, and appends `MC-AUDIT-2` event `DATA_RESTORE_EXECUTED`.

### 5.9 `WF-DAT-003` — `Alt+Y` Split Company Financial Year (`Split Data`) `[observed]`
- **Screen Path**: `Alt+Y (Data) -> Split Financial Year [S]` -> Web `/app/admin?tab=split` | Swing `DATA:SPLIT`.
- **Endpoint (`W8-SRV-014`, `W8-DB-001`)**:
  - `POST /api/v1/companies/{companyId}/data/split/preview` (`{ splitDate }`) -> runs `verifyCompanyData()` pre-split gate (blocks if unadjusted opening diffs, broken `MC-AUDIT-2` chain, or unbalanced vouchers exist) and previews exact closing balances as of `splitDate - 1` that will become opening balances on `splitDate`.
  - `POST /api/v1/companies/{companyId}/data/split` (headers: `Idempotency-Key`, `X-MoneyCraft-StepUp-Token` for `DATA_SPLIT`; body `{ splitDate, period1CompanyCode, period2CompanyCode }`) -> creates two clean company books (or child books): Period 1 (`< splitDate`) and Period 2 (`>= splitDate`) with exact closing-to-opening ledger balances, pending bill-wise allocations, and closing stock batches carried forward, asserts `₹ 0.00` opening Trial Balance variance, persists `mc_company_split_job`, and appends `MC-AUDIT-2`.

### 5.10 `WF-DAT-004` — `Alt+Y` Data Verification, Data Repair / Rewrite & `MC-AUDIT-2` Quarantine `[observed]`
- **Screen Path**: `Alt+Y (Data) -> Verify Data [V]` / `Repair Data [D]` / `Quarantine & Hash Chain` -> Web `/app/admin?tab=verify` & `/app/exchange/audit` | Swing `DATA:VERIFY` / `AUDIT:HASH_CHAIN`.
- **Endpoints**:
  - `POST /api/v1/companies/{companyId}/exchange/verify-data` — checks Trial Balance Dr == Cr, Opening Balance diff, negative cash/stock warnings, orphaned sub-ledger allocations, and `MC-AUDIT-2` hash-chain continuity.
  - `POST /api/v1/companies/{companyId}/data/repair` (`W8-SRV-014`, `W8-DB-001`) — safe non-destructive repair: recomputes cached rollups, repairs sequence high-water marks, flags unfixable anomalies without mutating append-only `mc_entry` / `mc_edit_log_version` / `mc_audit_event`, persists `mc_data_repair_run`.
  - `POST /api/v1/reports/data-verification/pdf` (`W8-SRV-015`) — downloadable verification certificate PDF.
  - `GET /api/v1/admin/audit/verify` — verifies global `MC-AUDIT-2` cryptographic SHA-256 hash chain; auto-enters fail-closed `QUARANTINED` state on mismatch.
  - `POST /api/v1/admin/quarantine/enter` & `POST /api/v1/admin/quarantine/recover` (requires `INSTALLATION_OWNER`, valid `ma_admin_receipt`, and Step-Up proof `QUARANTINE_RECOVER` — `W8-SRV-012`) — fail-closed read-only forensic quarantine (`QuarantineEnforcementFilter` returns `503 MC-SYS-QUARANTINED` on all mutating endpoints until authorized recovery).

---

## 6. Wave 8 Acceptance Tests (`AT-W8-*`)

| Test ID | Scope | Exact Verification Criteria (Real Dual-PG18, Zero Stubs) |
| --- | --- | --- |
| `AT-W8-001` | Reader + Migration | `reader/` compiles with zero non-JDK deps, zero `float`/`double`, rejects `.lic` files; staging `Company 100000` (`ABC & Co`) produces `28` groups, `24` ledgers, `13` vouchers, gross `₹ 3,65,376.00`, net TB `₹ 3,38,580.00`, Net Profit `₹ 80,155.41`, `₹ 0.00` variance, real `ledger_level_diff_json`, and commits with `MIGRATE_IN` Edit Log v1 across all accounting AND inventory masters. |
| `AT-W8-002` | Migration Safety | Tampering a staged `.1800` balance so variance `!= ₹ 0.00` causes `POST /commit` to return `422 MC-MIG-NONZERO-VARIANCE` with zero live rows written; `POST /cancel` transitions batch to `CANCELLED`; `POST /stage-upload` rejects zip-slip and `.lic` entries. |
| `AT-W8-003` | XML & `JSONEx` | Export -> Re-import round-trip of `Company 100000` in `<ENVELOPE>` XML and Rel 7.2 `JSONEx` preserves `-Dr / +Cr` sign law, company `currency_scale`, and `₹ 0.00` TB variance; `<!DOCTYPE>` XXE payload rejected (`400/422 MC-EXG-XXE-BLOCKED`). |
| `AT-W8-004` | 7-Step Spreadsheet | Upload `.xlsx`/`.csv` with formula cell and `1900-02-29` date -> `/prepare` detects sheets/headers, flags `1900-02-29` error and `formulaCellCount > 0`; execute without `cachedFormulaConsent=true` returns `422`; execute with consent commits valid rows; `errors.csv` & `reconciliation.csv` prefix `= + - @ \t` with `'`; template save + reuse + delete succeed. |
| `AT-W8-005` | Extensions & `.tdl` | Create Custom Field (`SELECTED_PRIVATE` encrypted & redacted for non-admin), create/validate/activate/suspend/retire `MC-EXTENSION-PACKAGE-1`, evaluate pure-`BigDecimal` FEEL expression + multi-row DMN table (`UNIQUE`/`FIRST`/`COLLECT`), analyze `.tdl` producing all 5 dispositions, export matrix JSON/CSV/PDF. |
| `AT-W8-006` | Admin, RBAC & Keys | Create principal -> assign/revoke grant -> suspend/unlock principal -> reset password -> issue scoped Service API Key (plaintext returned once; `GET /service-keys` returns masked prefix only; revoke blocks auth) -> list/revoke Passkey -> lock/reopen Fiscal Period with `If-Match` & mandatory reason (by `AUDITOR_APPROVER` and `COMPANY_ADMIN`) -> posting into locked period returns `409/422 MC-ACC-PERIOD-LOCKED`. |
| `AT-W8-007` | `Alt+Y` Data Ops | Create company backup -> verify SHA-256 download -> restore into new company (`₹ 0.00` TB variance) -> preview & execute Split Financial Year (`₹ 0.00` opening carry-forward variance) -> run Data Verification & Repair + `MC-AUDIT-2` verify + Quarantine enter/recover (with Step-Up). |
| `AT-W8-008` | Web + Swing Parity | Full Playwright mouseless E2E (`Alt+K/Y/Z/O/E/G`, zero browser shortcut collisions, zero `NAM-001` leaks) + Java 25 Swing headless/EDT parity tests covering `.1800` Migration, 7-Step Spreadsheet (`/prepare`), XML/`JSONEx`, Extensions/TDL, Admin/RBAC/ServiceKeys/PeriodLocks, `Alt+Y` Backup/Restore/Split/Verify, and Wave 8 PDF slugs (`DesktopPrintCoordinator`). |
