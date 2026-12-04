# Wave 8 Independent Full-Application Verification Report (`WORKFLOW_VERIFICATION_REPORT.md`)

**Wave**: Wave 8 — Native `.1800` Migration, Exchange/Spreadsheet, Extensions/TDL & Admin/RBAC/Data-Ops (`W8-DB-001..002`, `W8-RDR-001..002`, `W8-SRV-001..016`, `W8-WEB-001..007`, `W8-SWG-001..008`)  
**Verification Round**: **Round 1 (Final Independent Re-Verification after Step 8.4 Scoped Remediation)**  
**Verifier**: `mc-parity-workflow-verifier` (Independent — zero production/test source modifications)  
**Round 0 Timestamp**: `2026-12-04T14:05:00+05:30` (`FAIL` — 8 defects discovered: `4 P0`, `4 P1`, `0 P2`)  
**Round 1 Timestamp**: `2026-12-04T14:19:00+05:30` (**`PASS` (Offline Complete)** — `8 / 8` defects closed, `0` open defects, `0` regressions)  
**Workspace / Branch**: `/Users/pushparaj/projects/Money_Craft/moneycraft-target` (`feat/complete-workflow-parity`, base commit `7eb6bcb051ad2f5f954ef5d7790d8f10e667c0ac`)  
**JDK / Toolchain**: Homebrew OpenJDK `25.0.2` (`/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home`), Angular 22 / Vitest `5.1.0`, Python `3.15`

---

## 1. Executive Verdict

> **ROUND 1 VERDICT: `PASS` (Offline Complete — `35 / 35` Wave 8 Gaps `PASS`, `8 / 8` Round 0 Defects `CLOSED`, `460 / 460` Offline Tests `PASS`, `0` Regressions)**

- **All 8 Round 0 Defects (`DEFECT-W8-001` .. `DEFECT-W8-008`)**: Verified **`8 / 8 CLOSED`** across Server, Angular Web, and Java 25 Swing Desktop with zero residual invalid wire strings, zero Step-Up resource binding mismatches, and zero new SQL/wire regressions.
- **All Offline Build, Lint, Checkstyle, Purity, Hygiene & Unit/ArchUnit Gates**: **`PASS` (`460 / 460` offline tests, `0` regressions, `+2` new Round 1 regression guard tests vs. Round 0 `458`, `+40` vs. Wave 7 `420`, `+313` vs. Wave 0 `147`)**.
- **Static Clean-Room Hygiene, Flyway Backward Compatibility & Fresh WAR Purity**: **`4 / 4 PASS`**, `0` non-JDK compile/runtime dependencies in `reader/pom.xml`, `V001..V018` & `authority-migration/V001..V004` untouched, `argon_workspace/Source/` & `Archive/` read-only (`dr-xr-xr-x@`) & untouched, fresh `server/target/moneycraft.war` (`320M`, `1,368` entries) has **`0`** `desktop`/`swing`/`javax/swing`/`java/awt` classes (`WAR_CLEAN_OK`).
- **Deep SQL-vs-DDL Cross-Check**: **`PASS` (`0` defects)** across `111` DDL tables (`81` Business `V001..V019` + `30` Authority `V001..V005`) and `302` SQL queries across all 14 audited services.
- **OpenAPI, Closed Keyboard Registry, Falsy-Zero & `NAM-001` Audit**: **`PASS`** (`264` paths / `296` schemas / `897` `$ref`s / `0` dangling `$ref`s; `91` admitted contexts / `286` admitted commands synced 1:1 across Server ↔ Web ↔ Swing; `0` duplicate `Alt+K` mnemonics for `SUPER_ADMIN`; `0` falsy-zero `@if (...; as ...)` guards; `0` Wave 8 `NAM-001` brand leaks).
- **Truthful Live-Runtime Disclosure (`QUAL-005`)**: Live Dual-PG18 Testcontainers ITs, Dual-WAR Tomcat 11 / WildFly 42 QA, and Playwright live browser E2E remain **`NOT RUN`** in this offline Wave 8 verification gate (scheduled for Wave 9 full-stack live qualification). Windows TallyPrime 7.2 Live Lab (`http://172.17.3.173:9000`) was probed in Round 0 and is unreachable (`curl` exit `7`, `HTTP 000`) -> **`NOT RUN`**.

---

## 2. Non-Regression Cumulative Offline Test Ledger

| Module / Suite | Wave 0 Baseline | Wave 7 Baseline | Wave 8 Round 0 | Wave 8 Round 1 | Delta vs. Wave 7 | Delta vs. Wave 0 | Status |
|---|---:|---:|---:|---:|---:|---:|---|
| `reader` (Pure-JDK 25 `.1800` / Oracle Unit Tests) | `9` | `9` | `13` | **`13`** | `+4` | `+4` | **`PASS` (`0` regressions)** |
| `server` (Offline Unit & ArchUnit Boundary Tests) | `10` | `142` | `161` | **`162`** | `+20` | `+152` | **`PASS` (`0` regressions)** |
| `desktop` (Java 25 Swing Keyboard, Parity & UI Tests) | `33` | `101` | `109` | **`109`** | `+8` | `+76` | **`PASS` (`0` regressions)** |
| `ui` (Angular 22 Vitest Specs — `23` spec files) | `95` | `168` | `175` | **`176`** | `+8` | `+81` | **`PASS` (`0` regressions)** |
| **TOTAL OFFLINE AUTOMATED TESTS** | **`147`** | **`420`** | **`458`** | **`460`** | **`+40`** | **`+313`** | **`PASS` (`460 / 460`, `0` regressions)** |
| Live Dual-PG18 ITs / Dual-WAR QA / Playwright E2E | `NOT RUN` | `NOT RUN` | `NOT RUN` | **`NOT RUN`** | — | — | **`NOT RUN`** (Offline gate; Wave 9) |
| Windows Live Lab (`http://172.17.3.173:9000`) | `NOT RUN` | `NOT RUN` | `NOT RUN` | **`NOT RUN`** | — | — | **`NOT RUN`** (`curl` exit `7` / `HTTP 000`) |

### Wave 8 Offline Test Breakdown (`+40` Net New Tests vs. Wave 7)
- `reader`: `Wave8ReaderUpgradeTest` (`4`), `SectorAndShadowVerificationTest` (`4`), `Company100000AndParityGoldenReconciliationTest` (`4`), `ReaderArchitecturalPurityTest` (`1`) = **`13 / 13 PASS`**.
- `server`: `Wave8MigrationExchangeExtAdminParityUnitTest` (`20`, incl. `+1` Round 1 quarantined Step-Up filter test) + all 18 prior offline suites (`142`) = **`162 / 162 PASS`**.
- `desktop`: `Wave8SwingMigrationExchangeExtAdminParityTest` (`8`, strengthened in Round 1 with wire-payload, `CompanyRole`, targetType, distinct Sync Rule GUID, Step-Up UUID, and `QUARANTINE_RECOVER` assertions) + all 16 prior Swing suites (`101`) = **`109 / 109 PASS`**.
- `ui`: `src/app/wave8-migration-exchange-ext-admin-parity.spec.ts` (`8`, incl. `+1` Round 1 `QUARANTINE_RECOVER` Step-Up header test) + all 22 prior Vitest spec files (`168`) = **`176 / 176 PASS`**.

---

## 3. Round 0 Defect Closure Verification (`8 / 8 CLOSED`)

| Defect ID | Severity | Layer | Affected Gaps / Workflows | Round 0 Finding | Round 1 Closure Evidence (`file:line`) | Round 1 Status |
|---|---|---|---|---|---|---|
| **`DEFECT-W8-001`** | **P0** | Server | `W8-SRV-012`, `W8-SRV-014`, `WF-DAT-004`, `AT-W8-007` | `QuarantineEnforcementFilter` blocked `POST /api/v1/auth/step-up/password` with `503 MC-SYSTEM-QUARANTINED`, deadlocking Step-Up quarantine recovery | `QuarantineEnforcementFilter.java:94-101` now admits `POST /api/v1/auth/step-up/password` while keeping non-whitelisted mutations blocked with `503`; `StepUpAuthService.java:139-142` continues enforcing `authorityGuard.assertWritable()` for every action except `"QUARANTINE_RECOVER"`; covered by new server test (`162/162 PASS`). | **`CLOSED`** |
| **`DEFECT-W8-002`** | **P0** | Swing | `W8-SWG-001`, `W8-SWG-003`, `WF-EXG-003`, `AT-W8-004`, `AT-W8-008` | Swing sent `"EXECUTE"` / `"RESUME"` as `ExecuteSpreadsheetBatchRequest.action` -> `422 MC-SHEET-ACTION-INVALID` | `Wave8MigrationExchangeDialogs.java:596-604` transmits strictly `"POST"`, `"SAVE_DRAFT"`, or `"SUBMIT_FOR_APPROVAL"` (defaulting to `"POST"`); `DesktopApiClient.java:6637,6657` & `ReportsWorkbenchPanel.java:8047` send `"POST"`; `0` occurrences of `"EXECUTE"` / `"RESUME"` as `action` across `desktop/src/main`. | **`CLOSED`** |
| **`DEFECT-W8-003`** | **P0** | Swing | `W8-SWG-001`, `W8-SWG-005`, `WF-DAT-004`, `AT-W8-007` | Swing sent `"SAFE_REBUILD"` instead of `"SAFE_REPAIR"` to `POST /data/repair` -> `400 MC-DATA-REPAIR-MODE-INVALID` | `ReportsWorkbenchPanel.java:8491` & `DesktopApiClient.java:7657` now send `"SAFE_REPAIR"`; `0` occurrences of `"SAFE_REBUILD"` across `desktop/src/main`. | **`CLOSED`** |
| **`DEFECT-W8-004`** | **P0** | Swing | `W8-SWG-005`, `WF-ADM-001`, `WF-ADM-004`, `AT-W8-006` | Swing sent `target.username()` (`PRINCIPAL_SUSPEND` / `PRINCIPAL_PASSWORD_RESET`) and `"self"` (`TOTP_DISABLE`) -> `403 MC-STEP-UP-BINDING-MISMATCH` | `MoneyCraftDesktopFrame.java:9684-9687` & `:9725-9726` pass `target.id() != null ? target.id().toString() : null`; `:9961-9962` calls `resolveAuthenticatedPrincipalUuidOrNull()` (`:8911-8922`, valid UUID or `null`, never `"self"`). | **`CLOSED`** |
| **`DEFECT-W8-005`** | **P1** | Swing | `W8-SWG-005`, `WF-ADM-002`, `AT-W8-006` | Swing Grants dialog sent invalid `CompanyRole` enum names (`ACCOUNTANT`, `DATA_ENTRY`, `VIEWER`) & omitted `INVENTORY_CLERK` -> `400` | `Wave8AdminDataOpsDialogs.java:290-297` & `Wave8WorkbenchRenderer.java:704` now use all 6 canonical `CompanyRole` enum values (`COMPANY_ADMIN`, `AUDITOR_APPROVER`, `SENIOR_ACCOUNTANT`, `DATA_ENTRY_OPERATOR`, `INVENTORY_CLERK`, `READ_ONLY_VIEWER`). | **`CLOSED`** |
| **`DEFECT-W8-006`** | **P1** | Swing | `W8-SWG-003`, `WF-EXG-003`, `AT-W8-004` | Swing Spreadsheet `targetTypeCombo` listed 6 unsupported target types (incl. `"ACCOUNTING_VOUCHER"`) -> `422 MC-SHEET-TARGET-UNSUPPORTED` | `Wave8MigrationExchangeDialogs.java:217-225` restricts `targetTypeCombo` strictly to `["VOUCHERS", "LEDGERS"]` (matching Web & server `normalizeTargetType()` 1:1); `0` occurrences of `"ACCOUNTING_VOUCHER"` in `desktop/src/main`. | **`CLOSED`** |
| **`DEFECT-W8-007`** | **P1** | Swing | `W8-SWG-003`, `WF-EXG-005` | Swing `CreateSyncRulePanel` hardcoded `targetCompanyId = activeCompanyId` -> `422 MC-SYNC-SAME-COMPANY-GUID` | `Wave8MigrationExchangeDialogs.java:902-949` adds `targetCompanyGuidField`, enforces non-blank & distinct from `activeCompanyId` (`MC-SYNC-SELF-TARGET`), parses UUID when valid into `targetCompanyId`, and populates `targetCompanyGuid`. | **`CLOSED`** |
| **`DEFECT-W8-008`** | **P1** | Web & Swing | `W8-WEB-005`, `W8-SWG-005`, `WF-DAT-004`, `AT-W8-007` | Web & Swing Quarantine Recovery omitted `QUARANTINE_RECOVER` Step-Up proof -> `403 MC-STEP-UP-REQUIRED` under enforced Step-Up | Web `admin-console.component.ts:3941-3964` (`openStepUpModal` with `action: 'QUARANTINE_RECOVER'`, `targetProfileId: null`, `targetResourceRef: 'INSTALLATION'`) + `admin-data-ops.service.ts:55-80` (`X-Step-Up-Proof` & `X-MoneyCraft-StepUp-Token`) and Swing `MoneyCraftDesktopFrame.java:7403-7445` (`openWave8StepUpAndRun("QUARANTINE_RECOVER", "INSTALLATION", ...)` -> `recoverQuarantineWithStepUp`) + `DesktopApiClient.java:7476-7494` (`X-Step-Up-Proof`, `X-MoneyCraft-StepUp-Token`, `X-Step-Up-Intent`) both verified; covered by new Web Vitest spec (`176/176 PASS`) & Swing test (`109/109 PASS`). | **`CLOSED`** |

---

## 4. Round 1 Sequential Command Execution Log (`QUAL-005` Truthful Evidence)

All commands executed sequentially (zero Maven/npm overlap) with Homebrew OpenJDK `25.0.2` exported:

| # | Gate / Command | Exit Code | Duration | Exact Outcome / Counts | Status |
|---|---|---:|---:|---|---|
| 1 | `python3 tools/verify_manifest.py --self-test` | `0` | `<1s` | `7 / 7` in-memory confinement checks passed | **`PASS`** |
| 2 | `python3 tools/verify_manifest.py` | `0` | `<1s` | `661` files scanned — `0` stubs/TODOs, `0` H2/SQLite, `0` float/double | **`PASS`** |
| 3 | `python3 tools/verify_flyway_backward_compat.py` | `0` | `<1s` | `24` Flyway SQL migrations (`V001..V019` + `authority V001..V005`) — `0` Expand-and-Contract violations | **`PASS`** |
| 4 | `python3 tools/check_zero_licensing.py` | `0` | `<1s` | `551` files — `0` license keys, `0` caps, `0` `.lic` parsers, `0` CDNs, `0` telemetry | **`PASS`** |
| 5 | Flyway immutability + `argon_workspace/{Source,Archive}` + `reader/pom.xml` | `0` | `<1s` | Only `V019` & `authority V005` added; `V001..V018` & `V001..V004` untouched (`0` diffs); `Source`/`Archive` `dr-xr-xr-x@`; `reader/pom.xml` zero non-JDK compile/runtime deps | **`PASS`** |
| 6 | `mvn -B test checkstyle:check -pl reader,desktop` | `0` | `01:04 min` | `reader`: **`13 / 13 PASS`** (`1.581 s`), `desktop`: **`109 / 109 PASS`** (`01:01 min`), `0` Checkstyle violations | **`PASS`** |
| 7 | `mvn -B test checkstyle:check -pl server -Dtest="ArchUnitModuleBoundaryTest,JcsAndCryptoUnitTest,OutboundConnectorRegistryTest,*UnitTest"` | `0` | `10.307 s` | `server`: **`162 / 162 PASS`**, `0` failures/errors/skips, `0` Checkstyle violations | **`PASS`** |
| 8 | `mvn -B test-compile -pl server` | `0` | `4.821 s` | All server main & IT sources compile cleanly (`0` errors, `0` Checkstyle) | **`PASS`** |
| 9 | `mvn -B package -DskipTests -pl server` + `jar tf server/target/moneycraft.war \| grep -iE 'desktop\|swing\|javax/swing\|java/awt'` | `0` | `10.373 s` | Fresh `server/target/moneycraft.war` (`320M`, `1,368` entries) -> **`0` Swing/Desktop/AWT matches (`WAR_CLEAN_OK`)** | **`PASS`** |
| 10 | `mvn -B test-compile checkstyle:check -pl qa` | `0` | `4.736 s` | `qa` test sources compile cleanly, `0` Checkstyle violations | **`PASS`** |
| 11 | `cd ui && npm run lint && npm test -- --watch=false && npm run build` | `0` | `~18 s` | `eslint`: `0` errors / `0` warnings; Vitest: **`23 / 23` files, `176 / 176 PASS`** (`2.47 s`, bundle `8.525 s`); `ng build`: `6.738 s`, `479.38 kB` raw / `115.99 kB` transfer, `113` lazy chunks | **`PASS`** |
| 12 | Live Dual-PG18 ITs / Dual-WAR QA / Playwright E2E + Windows Live Lab `:9000` | `—` / `7` | `—` | Live Dual-PG18 ITs / Dual-WAR QA / Playwright E2E deferred to Wave 9; Windows Live Lab `:9000` unreachable (`curl` exit `7`, `HTTP 000`) | **`NOT RUN`** |

---

## 5. Deep Audit Summaries (SQL-vs-DDL, Wire Contracts, OpenAPI, Keyboards & `NAM-001`)

### 5.1 Deep SQL-vs-DDL Audit (`PASS` — `0` Defects)
- Audited all `14` Wave 8 services (`302` SQL statements) against `111` parsed Flyway DDL tables (`81` Business `V001..V019` + `30` Authority `V001..V005`): zero unknown table/column names, zero missing `NOT NULL` columns, and 100% alignment with `CHECK` constraints, composite `(company_id, id)` FKs, and `V019` RLS policies.

### 5.2 3-Layer Wire Contract, OpenAPI, Closed Keyboard Registry & `NAM-001` Audit (`PASS` — `0` Open Defects)
- **Wire Contracts (`Server ↔ Web ↔ Swing`)**: All 8 Round 0 wire/filter defects (`DEFECT-W8-001` .. `DEFECT-W8-008`) verified closed in Round 1 with zero residual mismatches across Migration, Guided Spreadsheet, XML/JSONEx/Excel/Exceptions/Sync Rules, Extensions/Custom Fields/FEEL/DMN/TDL/ODBC, Admin Principals/Grants/Service Keys/Passkeys/OIDC/TOTP/Step-Up/Quarantine, Fiscal Period/FY Locks, and `Alt+Y` Backup/Restore/Split/Verify/Repair.
- **OpenAPI `moneycraft-v1.yaml`**: Valid YAML -> `264` paths, `296` schemas, `897` `$ref`s, **`0` dangling `$ref`s**, complete Wave 8 endpoint & PDF slug coverage.
- **Closed Keyboard Registry (`UiPreferencesService` ↔ Web ↔ Swing)**: Server `91` contexts / `286` commands synced 1:1 with Web (`154` commands, `0` unregistered) and Swing (`242` commands, `0` unregistered); all `12` `Alt+G` Go To entries and `5` `F1` help topics (`HELP-W8-001..005`) wired in both clients.
- **Top Omni-Bar Mnemonics (`Alt+K`)**: Zero duplicate mnemonics in Web (`company.govIntegrations` -> `'V'`) and Swing (Vault `[V]`, `[C][A][G][S][H][F][P][U][K]`).
- **Angular Falsy-Zero & `NAM-001`**: `0` falsy-zero `@if (...; as ...)` guards and `0` Wave 8 `NAM-001` proprietary brand leaks across modified/added main files.
- **Non-Blocking Hardening Note**: `CompanionXmlSnapshotParser.java:281,1080` and `Sector512PageReader.java:41` retain pre-existing `lower.contains("lic")` substring exclusion (stricter than `Tally1800MigrationService.java:2620-2623`); safe to tighten in a future cleanup if benign XML filenames containing `"lic"` (e.g. `policy.xml`) are needed.

---

## 6. Complete 35-Gap Wave 8 Verification Matrix (`35 / 35 PASS` Offline)

| Gap ID | Severity | Workflow / Spec | Round 0 | Round 1 | Verification Evidence |
|---|---|---|---|---|---|
| `W8-DB-001` | P0 | `WF-DAT-001..004` | `PASS` | **`PASS`** *(offline DDL)* | `V019` Expand-Only DDL, RLS, composite FKs & numeric checks verified; `verify_flyway_backward_compat.py` PASS; live PG18 migration `NOT RUN` (Wave 9) |
| `W8-DB-002` | P1 | `WF-ADM-003..004`, `WF-DAT-002..004` | `PASS` | **`PASS`** *(offline DDL)* | `authority-migration/V005` Expand-Only DDL (`ma_step_up_intent.target_resource_ref`, `ma_totp_factor`) verified; live PG18 migration `NOT RUN` (Wave 9) |
| `W8-RDR-001` | P1 | `WF-MIG-001` | `PASS` | **`PASS`** | Purchase Return FIFO cost-layer reversal verified; `reader` `13/13 PASS` incl. `Company 100000` exact `₹ 0.00` variance; zero non-JDK deps |
| `W8-RDR-002` | P2 | `WF-MIG-002` | `PASS` | **`PASS`** | `ReconciliationSummary.ledgerBalances()` & `<AUDITLIST>`/`<EDITLOG>` parsing verified in `Wave8ReaderUpgradeTest` (`4/4 PASS`) |
| `W8-SRV-001` | P0 | `WF-MIG-003`, `AT-W8-002` | `PASS` | **`PASS`** | Fail-closed pre-commit (`422 MC-MIG-NONZERO-VARIANCE`) & post-commit rollback (`422 MC-MIG-POST-COMMIT-VARIANCE`) verified |
| `W8-SRV-002` | P0 | `WF-MIG-004`, `AT-W8-002` | `PASS` | **`PASS`** | `POST /imports/{jobId}/cancel` + `409 MC-MIG-ALREADY-COMMITTED` + `MC-AUDIT-2` verified |
| `W8-SRV-003` | P1 | `WF-MIG-002`, `AT-W8-001` | `PASS` | **`PASS`** | `GET /imports/{jobId}/records` pagination/filtering + real `ledger_level_diff_json` persistence verified |
| `W8-SRV-004` | P1 | `WF-MIG-001`, `AT-W8-002` | `PASS` | **`PASS`** | Multipart `POST /imports/legacy-1800/stage-upload` (zip-slip, `.lic`, size limits, temp cleanup) + `allowed-roots` canonical path confinement verified |
| `W8-SRV-005` | P1 | `WF-MIG-003`, `AT-W8-001` | `PASS` | **`PASS`** | Inventory masters (UOM, Godown, Stock Group, Stock Item) & vouchers record `MIGRATE_IN` Edit Log v1 verified |
| `W8-SRV-006` | P1 | `WF-EXG-001`, `WF-EXG-004`, `AT-W8-003` | `PASS` | **`PASS`** | Company `currency_scale` exact validation on XML/JSONEx + legacy `/imports/excel` via `SpreadsheetFormatParser` (`1900-02-29` & `cachedFormulaConsent`) verified |
| `W8-SRV-007` | P2 | `WF-EXG-004`, `NAM-001` | `PASS` | **`PASS`** | `csvSafe()` neutralizes `=`, `+`, `-`, `@`, `\t`, `\r`; `"TallyPrime fields"` scrubbed |
| `W8-SRV-008` | P1 | `WF-EXG-003`, `AT-W8-004` | `PASS` | **`PASS`** | `DELETE /spreadsheet-imports/templates/{templateId}` & `GET /batches/{batchId}/reconciliation.csv` verified |
| `W8-SRV-009` | P0 | `WF-EXT-001..004`, `AT-W8-005` | `PASS` | **`PASS`** | Package `POST /retire`, `GET /tdl-imports/{id}/export?format=JSON\|CSV`, and `PUT`/`DELETE /custom-fields/{id}` verified |
| `W8-SRV-010` | P0 | `WF-ADM-001..002`, `AT-W8-006` | `PASS` | **`PASS`** | Principal `PATCH /status`, `GET`/`DELETE /grants`, `POST /reset-password`, session invalidation & `mc_principal_projection` sync verified |
| `W8-SRV-011` | P0 | `WF-ADM-003`, `AT-W8-006` | `PASS` | **`PASS`** | `GET /admin/service-keys` (masked only) & `POST /admin/service-keys/{keyId}/revoke` verified |
| `W8-SRV-012` | P1 | `WF-ADM-004`, `AT-W8-006` | `FAIL` | **`PASS`** | `DEFECT-W8-001` CLOSED (`QuarantineEnforcementFilter.java:96` admits `/api/v1/auth/step-up/password`; `StepUpAuthService` guards non-recovery actions); Passkeys, OIDC, TOTP & Step-Up verified (`162/162 PASS`) |
| `W8-SRV-013` | P0 | `WF-ADM-005`, `AT-W8-006` | `PASS` | **`PASS`** | `AUDITOR_APPROVER` permitted; `If-Match` (`412` on stale ETag) & mandatory `reason >= 5 chars` enforced on period & FY lock + `MC-AUDIT-2` logged |
| `W8-SRV-014` | P0 | `WF-DAT-001..004`, `AT-W8-007` | `FAIL` | **`PASS`** | `DEFECT-W8-001` CLOSED; Backup, Restore, Split FY, Safe Repair & `QUARANTINE_RECOVER` Step-Up unblocked and verified (`162/162 PASS`) |
| `W8-SRV-015` | P1 | `WF-MIG-005`, `WF-EXG-003`, `WF-EXT-004`, `WF-DAT-004` | `PASS` | **`PASS`** | All 4 Wave 8 deterministic Brand v0.2.0 PDF slugs (`migration-reconciliation`, `spreadsheet-reconciliation`, `tdl-parity-matrix`, `data-verification`) verified |
| `W8-SRV-016` | P2 | `SHORTCUT_SPEC §6`, OpenAPI | `PASS` | **`PASS`** | `UiPreferencesService` (`91` contexts / `286` commands) & `moneycraft-v1.yaml` (`264` paths, `296` schemas, `0` dangling `$ref`s) verified |
| `W8-WEB-001` | P0 | `WF-MIG-001..005` | `PASS` | **`PASS`** | Web `.1800` `.zip` upload, staged records inspector, per-ledger diff, non-zero commit block, Cancel, and PDF/JSON proof export verified |
| `W8-WEB-002` | P1 | `WF-EXG-003` | `PASS` | **`PASS`** | Web 7-step Spreadsheet stepper, sheet/header pickers, template CRUD/delete, `1900-02-29` & `cachedFormulaConsent`, Error & Reconciliation CSV/PDF verified |
| `W8-WEB-003` | P1 | `WF-EXG-001..002`, `NAM-001` | `PASS` | **`PASS`** | Web file pickers for `.xml`/`.json`/`.xlsx`, Data Verification Certificate PDF, and `NAM-001` scrub verified |
| `W8-WEB-004` | P1 | `WF-EXT-001..004` | `PASS` | **`PASS`** | Web Retire package, JSON package upload/download, TDL JSON/CSV/PDF export, Custom Field edit/deactivate, and multi-row DMN editor + preview verified |
| `W8-WEB-005` | P0 | `WF-ADM-001..004`, `NAM-001` | `FAIL` | **`PASS`** | `DEFECT-W8-008` CLOSED (`admin-console.component.ts:3941-3964` & `admin-data-ops.service.ts:55-80` wire `QUARANTINE_RECOVER` Step-Up + headers); Vitest `176/176 PASS` |
| `W8-WEB-006` | P0 | `WF-DAT-001..004`, `WF-ADM-005`, `SHORTCUT_SPEC §3` | `PASS` | **`PASS`** | Web `Alt+Y` Backup/Restore/Split/Verify/Repair tabs, `Alt+K` `[V]` mnemonic fix (`0` duplicates), `Alt+E -> X` routing, and Period/FY Locks (`If-Match` + reason + `412`) verified |
| `W8-WEB-007` | P1 | `SHORTCUT_SPEC §4..6` | `PASS` | **`PASS`** | Web `+10` contexts, `+28` commands, `12` `Alt+G` entries, and `5` `F1` help topics (`HELP-W8-001..005`) verified (`0` unregistered IDs) |
| `W8-SWG-001` | P0 | `WF-EXG-003`, All Wave 8 | `FAIL` | **`PASS`** | `DEFECT-W8-002` & `DEFECT-W8-003` CLOSED (`DesktopApiClient.java:6637,6657` `"POST"`, `:7657` `"SAFE_REPAIR"`); `/spreadsheet-imports/prepare` & all typed DTOs/headers verified |
| `W8-SWG-002` | P0 | `WF-MIG-001..005` | `PASS` | **`PASS`** | Swing `.1800` Migration Workbench (path/`.zip` stage, 6-metric + per-ledger proof, staged records, `₹ 0.00` commit gate, cancel, PDF print) verified |
| `W8-SWG-003` | P0 | `WF-EXG-001..005` | `FAIL` | **`PASS`** | `DEFECT-W8-002`, `DEFECT-W8-006` & `DEFECT-W8-007` CLOSED (`"POST"`/`"SAVE_DRAFT"`/`"SUBMIT_FOR_APPROVAL"`, `["VOUCHERS","LEDGERS"]`, distinct Target Company GUID/UUID on Sync Rules); Swing `109/109 PASS` |
| `W8-SWG-004` | P0 | `WF-EXT-001..005` | `PASS` | **`PASS`** | Swing Extension & Static `.tdl` Workbench (Custom Fields CRUD, Packages lifecycle + Retire, FEEL/DMN Sandbox, `.tdl` analyzer + JSON/CSV/PDF export, ODBC Projections) verified |
| `W8-SWG-005` | P0 | `WF-ADM-001..005`, `WF-DAT-001..004` | `FAIL` | **`PASS`** | `DEFECT-W8-003`, `DEFECT-W8-004`, `DEFECT-W8-005` & `DEFECT-W8-008` CLOSED (`"SAFE_REPAIR"`, UUID/`null` Step-Up refs, all 6 canonical `CompanyRole` enum names, `QUARANTINE_RECOVER` Step-Up -> `recoverQuarantineWithStepUp`); Swing `109/109 PASS` |
| `W8-SWG-006` | P1 | `SHORTCUT_SPEC §3..6` | `PASS` | **`PASS`** | `DesktopCommandRegistry` (`242` commands, `0` unregistered; all `+10` contexts & `+28` commands), `Alt+K/Y/Z/O/E/G` menus (`0` `Alt+K` mnemonic duplicates), and `5` `F1` help topics verified |
| `W8-SWG-007` | P1 | `WF-MIG-005`, `WF-EXG-003`, `WF-EXT-004`, `WF-DAT-004` | `PASS` | **`PASS`** | `DesktopPrintCoordinator.java:268-272` maps all 4 Wave 8 PDF slugs and `MoneyCraftDesktopFrame.java:14164-14174` attaches `jobId`/`batchId`/`projectId` |
| `W8-SWG-008` | P2 | `NAM-001` | `PASS` | **`PASS`** | Swing dialog title updated to `"Create Company — MoneyCraft Master Setup"` (`0` Wave 8 brand leaks) |

---

## 7. Sign-Off & Wave 9 Handoff

- **Wave 8 Offline Verification Gate**: **`PASS`** (`35 / 35` gaps verified offline, `8 / 8` Round 0 defects closed, `460 / 460` offline tests passing, `0` regressions, `0` open defects, `WAR_CLEAN_OK`).
- **Ready for Wave 9 Full-Stack Live Qualification**: Execute live Dual-PG18 Testcontainers ITs (incl. `V019` & `authority-migration/V005` Flyway apply), Dual-WAR Tomcat 11 / WildFly 42 QA (`CompleteErpWorkflowAndStatutoryIT`, `FaultProxyIdempotencyAndAuditInvariantIT`), and live Playwright mouseless E2E suites.
