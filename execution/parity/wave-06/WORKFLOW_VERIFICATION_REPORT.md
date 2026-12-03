# MoneyCraft Wave 6 Complete-Application Workflow, Wire-Contract & Zero-Regression Verification Report

- **Wave**: Wave 6 — Statutory Compliance (GST Engine, Tobacco MRP, Uncertain Resolution, GSTR-1/2B/3B/9, Rel 7.2 IMS, e-Invoice/e-Way Bill Registers, TDS 26Q / TCS 27EQ / ITNS 281 / Protean FVU 1.2) & MCA Edit Log / `MC-AUDIT-2` Forensic Quarantine (`WF-STAT-001..014`, `MENU-STAT-001..038`, `KEY-STAT-001..034`, `ORACLE-STAT-001..005`)
- **Verification Round**: **Retry Round 1 — FINAL** *(Supersedes Initial Round 0 `FAIL`)*
- **Date**: `2026-12-03`
- **Repository**: `/Users/pushparaj/projects/Money_Craft/moneycraft-target`
- **Branch / Base Commit**: `feat/complete-workflow-parity` @ `ff97d889c6e533067fa9bab27e918042f7acdb38` (Wave 6 + Retry Round 1 working tree)
- **JDK**: Homebrew OpenJDK 25 (`25.0.5.0.3`, `/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home`)
- **Verifier**: `mc-parity-workflow-verifier` (strictly read-only on production/test code; zero source or test files modified)

---

## 1. Executive Verdict

> **VERDICT: `PASS (OFFLINE FULL-APP, SQL DDL & CROSS-LAYER WIRE-CONTRACT PARITY — RETRY ROUND 1 COMPLETE)`**
>
> - **All 4 Round 0 Cross-Layer & PG18 Defects Resolved & Independently Verified (`DEFECT-W6-001`..`004` → `CLOSED / VERIFIED`)**:
>   1. **`DEFECT-W6-001` [P0 — PG18 SQL Crash & Empty Table 11B (`ATADJ`) in `getGstr1()` / `exportGstr1Json()` / `getGstr9()`]**: `GstReturnsAndImsService.java:3239-3259` (`loadGstr1AdvancesAdjusted`) now strictly uses canonical `V004` schema `ba.allocation_type = 'AGST_REF'` and `adv_ba.bill_name = ba.bill_name`, and excludes post-dated/unposted vouchers (`status = 'POSTED'`, `posting_nature = 'NORMAL'`, `is_post_dated = false`) on both outer `j` and inner `adv_j`. Full grep of `server/src/main/java/` confirms **`0` occurrences** of `bill_reference` or `'AGAINST_REF'`, and full SQL-vs-DDL cross-check across `102` business/authority tables confirms **`0` SQL column/table violations**. Proven by regression test in `Wave6StatutoryAndAuditParityUnitTest.java:941`.
>   2. **`DEFECT-W6-002` [P1 — 3-Layer `operation` Filter Enum Alignment on `GET /edit-log/explorer`]**: Server `TdsAndEditLogService.java:62-64, 2409-2426` (`VALID_EDIT_LOG_OPERATIONS` + `normalizeEditLogOperationFilter`), OpenAPI `moneycraft-v1.yaml` `/edit-log/explorer` `operation` enum, Web `edit-log-explorer.component.ts:27-35`, and Swing `ReportsWorkbenchPanel.java:628-630` now strictly align to the exact `V012` enum (`CREATE`, `ALTER`, `CANCEL`, `DELETE`, `APPROVE`, `REJECT`, `MIGRATE_IN`) with zero `"POST"` and zero `"UPDATE"` options offered in UI dropdowns (while server gracefully normalizes legacy `"UPDATE"` → `"ALTER"`). Proven across all 3 layers in `Wave6StatutoryAndAuditParityUnitTest.java:992`, `wave6-statutory-audit-parity.spec.ts:1574`, and `Wave6SwingStatutoryAndAuditParityTest.java:686-709`.
>   3. **`DEFECT-W6-003` [P1 — Statutory PDF Export `sections`/`tolerance`/`operation` & Web UUID/Explorer Guards]**: Server `PrintDtos.ReportPrintRequest` (`PrintDtos.java:119-125`), `PrintPdfController.java:131-174`, `DeterministicPdfPrintService.java:1116-1121, 1196-1199, 1384-1388, 2511-2532`, and OpenAPI `moneycraft-v1.yaml` now accept and wire `sections` (GSTR-9 `ALL_SECTIONS`/`HSN_ONLY`), `tolerance` (GSTR-2B validated non-negative `BigDecimal`), and `operation` (Edit Log Explorer). Web `gstr9-dashboard.component.ts:863-870` and `tds-26q-workbench.component.ts:1810-1816` guard `fiscalYearId` (and `gstRegistrationId`) with `isValidUuid(...)` before sending PDF payloads, and `edit-log-explorer.component.ts:749-756` omits `selected.entityId` on company-wide Explorer PDF exports. Proven across server & Web in `Wave6StatutoryAndAuditParityUnitTest.java:1021` and `wave6-statutory-audit-parity.spec.ts:1574`.
>   4. **`DEFECT-W6-004` [P2 — `mc_gstr2b_entry.itc_availability` Normalization & Table 8A Query]**: `GstReturnsAndImsService.java:3977` queries `itc_availability IN ('Y', 'AVAILABLE')` and `GstReturnsAndImsService.java:4520-4532` (`normalizeGstr2bItcAvailability`) maps `'N'`/`'NO'`/`'NOT_AVAILABLE'`/`'INELIGIBLE'` → `'N'` and `'Y'`/`'YES'`/`'AVAILABLE'`/blank → `'Y'`. Proven by regression test in `Wave6StatutoryAndAuditParityUnitTest.java:1197`.
> - **Offline Test Suite, Hygiene, Build, WAR Purity & Zero-Regression (`PASS`)**: **`385 / 385` offline automated tests PASS** (`9` reader + `94` desktop + `127` server offline unit + `155` Angular 22 Vitest across `21` files; **`+5`** vs Wave 6 Round 0 `380`, **`+42`** vs Wave 5 `343`, **`+80`** vs Wave 4 `305`, **`+113`** vs Wave 3 `272`, **`+158`** vs Wave 2 `227`, **`+195`** vs Wave 1 `190`, **`+238`** vs Wave 0 `147`; **`0` regressions**, **`0` Checkstyle violations** across `reader`, `desktop`, `server`, `qa`, **`0` ESLint errors/warnings**, fresh `moneycraft.war` `320M` / `1,244` entries with **`0`** `desktop|swing|javax/swing|java/awt` matches, all 4 static hygiene scripts `PASS`, `V001..V015` & `authority-migration/*` immutable, `argon_workspace/Source` & `Archive` untouched, `0` SQL DDL violations, `0` dangling OpenAPI `$ref`s, `0` unadmitted Wave 6 keyboard contexts/commands).
> - **Runtime / Live Oracle Suites (`QUAL-005`)**: Docker daemon is online (`Client=29.6.2`, `Server=29.5.2`); full Dual-PG18 Testcontainers Server ITs, QA Dual-WAR (Tomcat 11 / WildFly 42), and Playwright E2E are deferred to Wave 9 qualification and marked truthfully **`NOT RUN`** here. Windows TallyPrime 7.2 Live Lab (`http://172.17.3.173:9000`) remains unreachable (`curl` exit `7`) → **`NOT RUN`**.

---

## 2. Before-vs-After Non-Regression Ledger (Wave 0 → Wave 6 Final)

| Layer / Check | Wave 0 Baseline | Wave 1 Final | Wave 2 Final | Wave 3 Final | Wave 4 Final | Wave 5 Final | Wave 6 Round 0 | Wave 6 Retry R1 (Final) | Delta vs Wave 5 | Delta vs Wave 0 | Status |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|
| `moneycraft-reader` unit & golden tests | 9 | 9 | 9 | 9 | 9 | 9 | 9 / 9 | **9 / 9** | `+0` | `+0` | **PASS** |
| `moneycraft-desktop` Swing JUnit tests | 29 | 47 | 58 | 69 | 77 | 83 | 94 / 94 | **94 / 94** | `+11` | `+65` | **PASS** |
| `moneycraft-server` offline unit/ArchUnit/crypto tests | 16 | 27 | 44 | 69 | 85 | 108 | 123 / 123 | **127 / 127** | `+19` | `+111` | **PASS** |
| `ui/` Angular 22 Vitest specs | 93 (15) | 107 (16) | 116 (17) | 125 (18) | 134 (19) | 143 (20) | 154 / 154 (21) | **155 / 155** (21 files) | `+12` | `+62` | **PASS** |
| **Combined Offline Automated Tests** | **147** | **190** | **227** | **272** | **305** | **343** | 380 / 380 | **385 / 385** | **`+42`** | **`+238`** | **PASS** |
| Checkstyle (`reader`, `desktop`, `server`, `qa`) | 0 viol. | 0 viol. | 0 viol. | 0 viol. | 0 viol. | 0 viol. | 0 viol. | **0 violations** | `0` | `0` | **PASS** |
| Angular ESLint + Prod Build (`npm run lint && build`) | PASS | PASS | PASS | PASS | PASS | PASS | PASS | **PASS** (`452.81 kB` / `112.39 kB`, `109` lazy) | — | — | **PASS** |
| Fresh `moneycraft.war` desktop/Swing/AWT purity | 0 matches | 0 matches | 0 matches | 0 matches | 0 matches | 0 matches | 0 matches | **0 matches** (`320M`, `1,244` entries) | `0` | `0` | **PASS** |
| Manifest / Flyway Compat / Zero-Licensing | PASS | PASS | PASS | PASS | PASS | PASS | PASS | **PASS** (`621` / `19` / `524` files) | — | — | **PASS** |
| Wave 6 SQL DDL & Cross-Layer Wire-Contract Audit | — | PASS | PASS | PASS (R1) | PASS (R1) | PASS (R1) | FAIL (1 P0, 2 P1, 1 P2) | **PASS (`0` open defects)** | — | — | **PASS** |
| Dual-PG18 Server ITs / QA Dual-WAR / Playwright / Lab `:9000` | NOT RUN | NOT RUN | NOT RUN | NOT RUN | NOT RUN | NOT RUN | NOT RUN | **NOT RUN** *(deferred to Wave 9; Lab `:9000` offline)* | — | — | **NOT RUN** |

---

## 3. Static Hygiene, Governance & Immutability Verification (Retry Round 1 Re-Run)

| # | Command / Check | Exit Code | Exact Output / Evidence | Status |
|---|---|---:|---|---|
| 1 | `python3 tools/verify_manifest.py --self-test` | `0` | `7/7` in-memory confinement checks passed (`valid`, `traversal`, `duplicate`, `conflicting-action`, `wrong-hash`, `generated-output-as-source`, `root-symlinks`) | **PASS** |
| 2 | `python3 tools/verify_manifest.py` | `0` | `621` files scanned — `0` stubs/TODOs, `0` H2/SQLite refs, `0` `float`/`double` violations | **PASS** |
| 3 | `python3 tools/verify_flyway_backward_compat.py` | `0` | `19` Flyway SQL migration files verified — `0` Expand-and-Contract violations | **PASS** |
| 4 | `python3 tools/check_zero_licensing.py` | `0` | `524` files verified — `0` license keys, seat/voucher caps, `.lic` parsers, external CDNs, or telemetry beacons | **PASS** |
| 5 | Flyway Immutability: `git diff --name-only HEAD -- server/src/main/resources/db/` | `0` | `0` modified tracked files (`V001..V015` and `authority-migration/V001..V003` untouched). Only new `V016__wave6_statutory_gstr2b_ims_tan_and_audit.sql` added (`??`). | **PASS** |
| 6 | Clean-Room Boundary: `ls -ld argon_workspace/Source argon_workspace/Archive` | `0` | Both remain `dr-xr-xr-x@` read-only and untouched (`Nov 14 13:03` / `Nov 14 13:07`) | **PASS** |
| 7 | Wave 6 SQL Table/Column Static Cross-Check vs `V001..V016` + `authority-migration` | `0` | `102` tables parsed across all Business + Authority migrations — **`0` table or column violations**; **`0` matches** for `bill_reference` or `'AGAINST_REF'` in `server/src/main/java/` | **PASS** |

---

## 4. Offline Sequential Build, Checkstyle, Test, QA Compile & Fresh WAR Purity (Retry Round 1)

### 4.1 Sequential Command Execution Results

| # | Command | Exit Code | Duration | Result Summary | Status |
|---|---|---:|---:|---|---|
| 1 | `mvn -B test checkstyle:check -pl reader,desktop` | **`0`** | `50.083 s` | `moneycraft-reader`: **`9 / 9 PASS`** (`1.561 s`, `0` Checkstyle violations); `moneycraft-desktop`: **`94 / 94 PASS`** (`47.424 s`, `0` Checkstyle violations; `Wave6SwingStatutoryAndAuditParityTest` `11/11` incl. `DEFECT-W6-002` V012 enum + `APPROVE` filter verification) | **PASS** |
| 2 | `mvn -B test checkstyle:check -pl server -Dtest="ArchUnitModuleBoundaryTest,JcsAndCryptoUnitTest,OutboundConnectorRegistryTest,*UnitTest"` | **`0`** | `9.990 s` | `moneycraft-server`: **`127 / 127 PASS`** (`0` failures, `0` errors, `0` skipped, `0` Checkstyle violations; `+4` Retry R1 regression tests in `Wave6StatutoryAndAuditParityUnitTest` = **`19/19`**) | **PASS** |
| 3 | `mvn -B package -DskipTests -pl server` + WAR purity grep | **`0`** (pkg) / **`1`** (grep = 0 matches) | `10.162 s` | Fresh Retry R1 `server/target/moneycraft.war` (`320M`, `1,244` archive entries); `jar tf server/target/moneycraft.war \| grep -iE 'desktop\|swing\|javax/swing\|java/awt'` exited `1` (**`0` matches**) | **PASS** |
| 4 | `mvn -B test-compile checkstyle:check -pl qa` | **`0`** | `4.615 s` | Compiled cleanly; `0` Checkstyle violations | **PASS** |
| 5 | `(cd ui && npm run lint && npm test -- --watch=false && npm run build)` | **`0`** | `7.282 s` bundle / `2.18 s` tests / `5.758 s` build | ESLint `0` errors / `0` warnings; Vitest **`21 / 21` spec files, `155 / 155 PASS`** (`+1` Retry R1 regression test in `wave6-statutory-audit-parity.spec.ts` = **`12/12`**); Prod build `452.81 kB` raw (`112.39 kB` transfer), `109` lazy chunks | **PASS** |

### 4.2 Per-Class / Per-Spec Test Breakdown (`385 / 385` Offline Tests PASS)

- **`moneycraft-reader` (`9 / 9` — `0` regressions)**:
  - `SectorAndShadowVerificationTest`: 4/4 (`0.084 s`)
  - `Company100000AndParityGoldenReconciliationTest`: 4/4 (`0.118 s`)
  - `ReaderArchitecturalPurityTest`: 1/1 (`0.013 s`)
- **`moneycraft-desktop` (`94 / 94` — `+11` vs Wave 5, `+65` vs Wave 0)**:
  - `Wave6SwingStatutoryAndAuditParityTest` *(Wave 6 + Retry R1)*: **11/11** (`15.58 s`, includes `DEFECT-W6-002` canonical V012 Edit Log operation dropdown + `APPROVE` filter verification)
  - `Wave5SwingFinancialReportsAndPrintParityTest`: 6/6 (`1.751 s`)
  - `Wave4SwingInventorySupplyChainParityTest`: 8/8 (`1.299 s`)
  - `Wave3SwingVouchersAndDayBookParityTest`: 11/11 (`1.315 s`)
  - `Wave2SwingMastersParityTest`: 11/11 (`4.762 s`)
  - `Wave1SwingParityRevisionsTest`: 18/18 (`4.299 s`)
  - `WindowsVsSwingClientFullParityComparisonTest`: 5/5 (`2.510 s`)
  - `Iter110PlatformMenusShortcutsAndPreferencesTest`: 5/5 (`0.119 s`)
  - `DesktopScreenByScreenWorkflowParityProofTest`: 2/2 (`13.15 s`)
  - `Dev003AndKey002DesktopCaptureAndUiTest`: 2/2 (`0.155 s`)
  - `Iter110TlsAndHostNativePkceTest`: 3/3 (`1.523 s`)
  - `Swg002NativePkceAuthAndWarIsolationTest`: 3/3 (`0.194 s`)
  - `Dev002PrintAttemptLedgerRecoveryTest`: 3/3 (`0.010 s`)
  - `Dev001DualPrintEngineTest`: 3/3 (`0.008 s`)
  - `Swg001DesktopApiClientTest`: 3/3 (`0.017 s`)
- **`moneycraft-server` offline suite (`127 / 127` — `+4` vs Round 0, `+19` vs Wave 5, `+111` vs Wave 0)**:
  - `Wave6StatutoryAndAuditParityUnitTest` *(Wave 6 + Retry R1)*: **19/19** (`0.196 s`, includes dedicated Retry R1 regression tests at lines `941`, `992`, `1021`, `1197` covering `DEFECT-W6-001`..`004`)
  - `Wave5FinancialReportingParityUnitTest`: 14/14
  - `Wave5PrintConfigPdfAndOpenApiUnitTest`: 9/9 (`0.368 s`)
  - `Wave4InventoryParityUnitTest`: 16/16 (`0.191 s`)
  - `Wave3VoucherEngineParityUnitTest`: 14/14
  - `Wave3InventoryBridgeParityUnitTest`: 5/5 (`0.008 s`)
  - `Wave3GstTaxSideAndOpenApiUnitTest`: 5/5 (`0.061 s`)
  - `Wave2AccountingMastersParityUnitTest`: 7/7
  - `Wave2InventoryMastersParityUnitTest`: 6/6 (`0.057 s`)
  - `Wave2StatutoryMastersParityUnitTest`: 4/4 (`0.171 s`)
  - `ArchUnitModuleBoundaryTest`: 9/9 (`1.389 s`)
  - `JcsAndCryptoUnitTest`: 5/5
  - `UiPreferencesParityUnitTest`: 4/4
  - `CompanyProfileAndF12ParityUnitTest`: 4/4
  - `SmartFindCanonicalRoutesUnitTest`: 2/2
  - `NativeOAuthContextPathUnitTest`: 2/2
  - `OutboundConnectorRegistryTest`: 2/2 (`0.002 s`)
- **`ui/` Angular 22 Vitest (`155 / 155` across `21` spec files — `+1` vs Round 0, `+12` vs Wave 5, `+62` vs Wave 0)**:
  - `src/app/wave6-statutory-audit-parity.spec.ts` *(Wave 6 + Retry R1)*: **12/12** (`452 ms`, includes `DEFECT-W6-002` + `DEFECT-W6-003` regression test at line `1574`)
  - `src/app/wave5-financial-reports-print-parity.spec.ts`: 9/9 (`465 ms`)
  - `src/app/wave4-inventory-supplychain-parity.spec.ts`: 9/9 (`562 ms`)
  - `src/app/wave3-vouchers-daybook-parity.spec.ts`: 9/9
  - `src/app/wave2-masters-parity.spec.ts`: 9/9 (`512 ms`)
  - `src/app/wave1-parity-revisions.spec.ts`: 14/14 (`447 ms`)
  - All 15 pre-existing Wave 0 spec files: `93 / 93 PASS` (`masters-and-coa` 5, `voucher-grid-and-daybook` 5, `inventory-and-stock-summary` 5, `shared-components` 4, `statutory-and-edit-log` 5, `shortcut-command.registry` 12, `gstin-validator` 2, `navigation-stack.store` 2, `reports-banking-exchange-smartfind` 8, `exact-decimal` 6, `v110-preferences-help-gov` 9, `phase1-screens` 4, `v1-vis-key-increment-x` 8, `v200-full-tally-parity` 8, `v110-workflows-menus-shortcuts` 10; `0` regressions)

---

## 5. Runtime Environment & Live Oracle Availability (`QUAL-005`)

| Runtime / Oracle Dependency | Probe Command | Exact Result | Gate Status |
|---|---|---|---|
| Docker / Colima Daemon (Dual-PG18 `:55480`/`:55481`, Tomcat 11 / WildFly 42 Dual-WAR, Playwright E2E) | `docker info >/dev/null 2>&1` & `docker version` | **ONLINE** (`Client=29.6.2`, `Server=29.5.2`; MoneyCraft containers Up/healthy). Full Dual-PG18 Testcontainers Server ITs, QA Dual-WAR, and Playwright E2E are deferred to Wave 9 qualification per verification plan. | **`NOT RUN`** |
| Windows TallyPrime 7.2 Live Lab (`http://172.17.3.173:9000`) | `curl -sS --max-time 3 -o /dev/null -w "LAB9000 HTTP_CODE=%{http_code} TIME=%{time_total}s\n" http://172.17.3.173:9000` | **OFFLINE / UNREACHABLE** (`curl` exit `7`, `HTTP_CODE=000`) | **`NOT RUN`** |

---

## 6. Cross-Layer Wire-Contract, OpenAPI & Keyboard Registry Audit

### 6.1 Round 0 Defect Closure Ledger (`4 / 4` Closed & Independently Verified)

| Defect ID | Sev | Owning Layer(s) | Verified Production Fix Evidence | Regression Test Evidence | Retry R1 Status |
|---|---|---|---|---|---|
| **`DEFECT-W6-001`** | **P0** | **Server (`server/`)** | `GstReturnsAndImsService.java:3239-3259`: uses `ba.allocation_type = 'AGST_REF'`, `adv_ba.bill_name = ba.bill_name`, and `status = 'POSTED'`, `posting_nature = 'NORMAL'`, `is_post_dated = false` on both outer `j` and inner `adv_j`. `0` remaining occurrences of `bill_reference` or `'AGAINST_REF'` in `server/src/main/java/`; `0` SQL DDL violations across `102` tables. | `Wave6StatutoryAndAuditParityUnitTest.java:941` | **CLOSED / VERIFIED** |
| **`DEFECT-W6-002`** | **P1** | **Server + Web + Swing** | Server `TdsAndEditLogService.java:62-64, 2409-2426` (`CREATE`, `ALTER`, `CANCEL`, `DELETE`, `APPROVE`, `REJECT`, `MIGRATE_IN` + legacy `"UPDATE"` → `"ALTER"`), OpenAPI `/edit-log/explorer` `operation` enum, Web `edit-log-explorer.component.ts:27-35`, Swing `ReportsWorkbenchPanel.java:628-630` strictly aligned to canonical `V012` enum (zero `"POST"`, zero `"UPDATE"` in UI dropdowns). | `Wave6StatutoryAndAuditParityUnitTest.java:992`, `wave6-statutory-audit-parity.spec.ts:1574`, `Wave6SwingStatutoryAndAuditParityTest.java:686-709` | **CLOSED / VERIFIED** |
| **`DEFECT-W6-003`** | **P1** | **Server + Web** | Server `PrintDtos.java:119-125`, `PrintPdfController.java:131-174`, `DeterministicPdfPrintService.java:1116-1121, 1196-1199, 1384-1388, 2511-2532`, OpenAPI `ReportPrintRequest` honor `sections`, `tolerance` (`BigDecimal`), and `operation`; Web `gstr9-dashboard.component.ts:863-870` & `tds-26q-workbench.component.ts:1810-1816` guard non-UUID `fiscalYearId` (`'FY2025-26'`); `edit-log-explorer.component.ts:749-756` omits `selected.entityId` on Explorer PDF exports. | `Wave6StatutoryAndAuditParityUnitTest.java:1021`, `wave6-statutory-audit-parity.spec.ts:1574` | **CLOSED / VERIFIED** |
| **`DEFECT-W6-004`** | **P2** | **Server (`server/`)** | `GstReturnsAndImsService.java:3977` matches `itc_availability IN ('Y', 'AVAILABLE')`; `GstReturnsAndImsService.java:4520-4532` (`normalizeGstr2bItcAvailability`) normalizes `'N'`/`'NO'`/`'NOT_AVAILABLE'`/`'INELIGIBLE'` → `'N'` and `'Y'`/`'YES'`/`'AVAILABLE'`/blank → `'Y'`. | `Wave6StatutoryAndAuditParityUnitTest.java:1197` | **CLOSED / VERIFIED** |

### 6.2 Verified Clean Cross-Layer Contracts, OpenAPI & Keyboard Allowlist Parity

| Contract / Invariant | Server (`server/` + `moneycraft-v1.yaml`) | Web (`ui/`) | Swing (`desktop/`) | Retry R1 Verdict |
|---|---|---|---|---|
| Company `tan` (`^[A-Z]{4}[0-9]{5}[A-Z]$`) | `V016` `mc_company.tan`, `CompanyDtos`, `CompanyService` CRUD | `CompanySummary.tan`, `company-hub.component.ts` + `Alt+Q` | `CompanyDto.tan`, `CreateCompanyCommand.tan`, `MoneyCraftDesktopFrame` + `Alt+Q` | **PASS** |
| Rel 7.2 Tobacco Deemed MRP & `cess_per_unit` | `computeTobaccoDeemedMrpTaxable` (`divisor=100+gst+cess`), `computeTotalLineCess`, `422 MC-GST-MRP-REQUIRED` | `voucher-grid.component.ts:6158, 9215-9240` `ExactDecimal` divisor + `qty*cessPerUnit` | `VoucherEntryPanel.java:1399, 3162` editable `declaredMrp` + exact `BigDecimal` preview | **PASS** |
| Uncertain Transactions (`Ctrl+J`, `/resolve`, `/accept-conflict`) | 7 uncertain codes, Mod-36 GSTIN, `POST .../resolve`, non-zero `acceptUncertainConflict` | `gstr1-dashboard.component.ts` Inline Resolve + Accept + Alter | `ReportsWorkbenchPanel` + `StatutoryActionDialogs` + context-sensitive `Ctrl+J` | **PASS** |
| Form GSTR-1 (12 Sections, Phase III HSN, Table 13, GSTN JSON) | All 12 sections (`ATADJ` fixed `AGST_REF`/`bill_name`/`is_post_dated=false`), natural Table 13 sort, GSTN JSON | All 12 sections + voucher drill-down + GSTN JSON + PDF | Multi-section `StatutoryReportRenderer` + GSTIN picker + `JFileChooser` `.json` + PDF | **PASS** |
| GSTR-2B Reconciliation (`/import`, `/reconciliation`, `/{id}/match`) | `V016` RLS tables, nested GSTN JSON, `normalizeGstr2bItcAvailability`, tolerance, 4 buckets | `Gstr2bReconciliationComponent` (`/app/statutory/gstr2b`), 4 tabs, diff, manual match, PDF w/ `tolerance` | `STAT_REPORT:GSTR_2B` renderer + `Alt+O` import + manual match dialog | **PASS** |
| Rel 7.2 IMS (`/invoices`, `/books-view`, `/actions/batch`, `/export-json`, `/gstin-lookup`) | `V016` schema, nested JSON, batch, books-view, export, disabled-by-default `GSTIN_LOOKUP` SPI (`503`) | Zero `Alt+P` hijack; `F6`–`F9`, `F10`, `Alt+W`, `Ctrl+Space`, `Shift+F9`, `PENDING` period, `excludeFromGstr3b` | Zero `"IMS-INV-001"`; zero `Alt+M` collision; `F6`–`F9`, `F10`, `Alt+W`, `Shift+F9`, batch & export | **PASS** |
| Form GSTR-3B (Tables 3.1/3.2/4/5/6.1 Rule 88A + `/export`) | Tables 3.1(a..e), 3.2, 4A/B/C/D, 5, 6.1 Rule 88A (RCM 100% Cash) + `POST /gst/gstr3b/export` | Complete Tables 3.1–6.1 + JSON export + `Ctrl+J` + PDF | Structured `StatutoryReportRenderer` Tables 3.1–6.1 + `.json` save + PDF | **PASS** |
| One-Click GSTR-9 (`fiscalYearId`, `gstRegistrationId`, `sections`, `.xlsx`/`.json`) | Multi-GSTIN, `sections`, Tables 4–18 + Variance, Table 8A (`IN ('Y','AVAILABLE')`), `.xlsx`/`.json`, PDF `sections` | FY UUID dropdown, Multi-GSTIN, Tables 4–18 + Variance, UUID-guarded PDF w/ `sections` | `fiscalYearId` UUID, `sendMutationBytes` `.xlsx`/`.json`, Tables 4–18 + Variance, PDF w/ `sections` | **PASS** |
| e-Invoice & e-Way Bill Registers, Actions & Offline Import | 30d/24h/8h guards, IRP v1.1 fields, Part-B persistence, full register/cancel/part-b/extend/import endpoints | Tabbed registers, 30d badges, QR preview, real RFC 9457 error detail (`503` air-gapped fallback only on `MC-CONNECTOR-DISABLED`) | Real `/gst/einvoice` & `/gst/eway-bill` registers, full action dialogs, offline import/export | **PASS** |
| TDS 26Q / TCS 27EQ / ITNS 281 / Protean FVU 1.2 | Thresholds + Sec 197 + Sec 206AA + TCS taxable base; zero fake TAN/`0000000` challan; `/deductions`, `/challans`, `/map`, `/form-27eq`, `/validate-fvu`, binary `/export-fvu` | 4 tabs (`26Q`, `Challan`, `Outstandings`, `27EQ`), Sec 197/206AA badges, challan mapping, FVU validator, `.txt`/`.fvu`, UUID-guarded PDF | `fiscalYearId` UUID, `sendMutationBytes` `.fvu`/`.txt`, Challan create/map & FVU validate dialogs | **PASS** |
| MCA Edit Log 18-Entity Explorer & Redline (`Alt+Q`, `F12`) | Queries `mc_edit_log_version` across all 18 types; canonical `V012` `operation` filter + PDF `operation` | `EditLogExplorerComponent` (`/app/statutory/edit-log`), canonical `V012` filter, Explorer PDF without `entityId`, Redline `F12`/baseline | `AUDIT:EDIT_LOG` explorer (canonical `V012` filter, zero fake seed), `EditLogRedlinePanel` real `VK_F12`, recursive flatten, baseline picker | **PASS** |
| `MC-AUDIT-2` Verify (`verified`), Forensic `/events` & Quarantine Banner | `/admin/audit/verify` (`verified`, `failureSequenceNo`, `quarantined`, `quarantineReason`) + `/admin/audit/events` + `QuarantineEnforcementFilter` | `AdminConsoleComponent` binds `failureDetail`/`failureSequenceNo`, activates global Quarantine banner on tamper & `503`, renders Forensic Events table | Zero `"intact"`/`"OK"` false-positive; `AuditChainVerifyDto` (`verified`), persistent red `SYSTEM QUARANTINED` banner on startup/verify/`503`, Forensic table + Recovery modals | **PASS** |
| All 10 Statutory PDF Slugs (`gstr-1`..`edit-log`) | All 10 (+5 aliases) in `SUPPORTED_REPORTS` & OpenAPI (`35` total); `sections`, `tolerance`, `operation` honored | All 10 in `PrintableReportType` (`35` total); UUID & Explorer guards verified | All 10 in `DesktopPrintCoordinator.resolveReportPdfSlug` + `sections` honored | **PASS** |
| OpenAPI `moneycraft-v1.yaml` | Valid YAML (`210` paths, `214` schemas, `225` unique `$ref`s, **`0` dangling `$ref`s**; `ReportPrintRequest` & `/edit-log/explorer` updated) | — | — | **PASS** |
| Keyboard Allowlist (`UiPreferencesService` ↔ Web ↔ Swing) | `64` contexts / `225` commands admitted | `37/37` prod contexts admitted; `0` unadmitted Wave 6 commands (`2` pre-existing unauthenticated login-page palette items `server.config`/`setup.open`) | `40/40` prod contexts admitted; `181/181` prod commands admitted (`0` unadmitted) | **PASS** |

---

## 7. Complete 44-Gap Wave 6 Final Audit Matrix (`PARITY_GAP_MATRIX.md` — `44 / 44 PASS`)

| Layer | Gap IDs | Passed / Total | Verification Evidence | Final Status |
|---|---|---:|---|---|
| **Layer A: Spring Boot 4.1 Server & PG18 Schema (`server/`)** | `GAP-W6-SRV-001`..`GAP-W6-SRV-016` | **16 / 16** | `V016`, `CompanyService`, `GstAndTdsComputationService`, `GstReturnsAndImsService` (`DEFECT-W6-001`, `004` fixed), `EInvoiceAndEWayBillService`, `TdsAndEditLogService` (`DEFECT-W6-002` fixed), `AuditChainService`, `AdminController`, `QuarantineEnforcementFilter`, `PrintDtos`/`PrintPdfController`/`DeterministicPdfPrintService` (`DEFECT-W6-003` fixed), `moneycraft-v1.yaml`, `Wave6StatutoryAndAuditParityUnitTest` (`19/19`) | **PASS** |
| **Layer B: Angular 22 Signals Web (`ui/`)** | `GAP-W6-WEB-001`..`GAP-W6-WEB-014` | **14 / 14** | `statutory.models.ts`, `statutory.service.ts`, `gstr1-dashboard`, `gstr2b-reconciliation`, `ims-workbench`, `gstr3b-dashboard`, `gstr9-dashboard` (`DEFECT-W6-003` fixed), `einvoice-workbench`, `tds-26q-workbench` (`DEFECT-W6-003` fixed), `voucher-grid`, `edit-log-explorer` (`DEFECT-W6-002`, `003` fixed), `edit-log-redline-modal`, `company-hub`, `admin-console`, `company-context.store`, `problem-details.interceptor`, `go-to-palette`, `erp-shell`, `gateway`, `wave6-statutory-audit-parity.spec.ts` (`12/12`) | **PASS** |
| **Layer C: Java 25 Swing Desktop (`desktop/`)** | `GAP-W6-SWG-001`..`GAP-W6-SWG-014` | **14 / 14** | `DesktopApiClient`, `StatutoryDtos`, `StatutoryReportRenderer`, `StatutoryActionDialogs`, `ReportsWorkbenchPanel` (`DEFECT-W6-002` fixed), `EditLogRedlinePanel`, `VoucherEntryPanel`, `GatewayCascadeTree`, `DesktopPrintCoordinator`, `MoneyCraftDesktopFrame`, `Wave6SwingStatutoryAndAuditParityTest` (`11/11`) | **PASS** |
| **Wave 6 Grand Total** | **All 44 Parity Gaps** | **44 / 44** | **`385 / 385` offline automated tests PASS (`0` regressions), `0` open defects** | **PASS** |

---

## 8. Sign-Off Summary

Wave 6 Retry Round 1 closes **all 4 Round 0 defects (`DEFECT-W6-001`..`004`)** across `server/`, `ui/`, `desktop/`, and `moneycraft-v1.yaml` with **zero regressions** across all **`385 / 385` offline automated tests** (`+42` vs Wave 5's `343`, `+238` vs Wave 0's `147`), `0` Checkstyle violations across all 4 Maven modules, `0` ESLint errors/warnings, `0` `desktop|swing|javax/swing|java/awt` entries in the freshly packaged `moneycraft.war`, `0` SQL DDL violations across `102` tables, `0` dangling OpenAPI `$ref`s, `0` unadmitted Wave 6 keyboard contexts/commands, and **`44 / 44` Wave 6 parity gaps verified `PASS`**. Wave 6 is ready for commit/gate advancement on offline parity (with live Dual-PG18 Server ITs, Dual-WAR Tomcat 11 / WildFly 42 QA, Playwright E2E, and Windows TallyPrime 7.2 `:9000` oracle runs clearly recorded as `NOT RUN` pending Wave 9 runtime qualification).
