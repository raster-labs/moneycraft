# MoneyCraft Wave 5 Complete-Application Workflow, Wire-Contract & Zero-Regression Verification Report

- **Wave**: Wave 5 — Financial Statements, Progressive Drill-Down, Analytical Reports, Cost Centres, Funds Flow & Print / PDF / Local Device Printing (`WF-RPT-001..012`, `MENU-RPT-001..034`, `KEY-RPT-001..032`, `ORACLE-FIN-001..004`)
- **Verification Round**: **Retry Round 1 — FINAL** *(Supersedes Initial Round 0 `FAIL`)*
- **Date**: 2026-12-03 *(Retry Round 1 verification executed 2026-12-02 / 2026-12-03)*
- **Repository**: `/Users/pushparaj/projects/Money_Craft/moneycraft-target`
- **Branch / Base Commit**: `feat/complete-workflow-parity` @ `5129ece600fca11c33d8fe4ac1d05bddd04ad65f` (Wave 5 + Retry Round 1 working tree)
- **JDK**: Homebrew OpenJDK 25 (`25.0.5.0.3`, `/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home`)
- **Verifier**: `mc-parity-workflow-verifier` (strictly read-only audit; zero production/test files modified)

---

## 1. Executive Verdict

> **VERDICT: `PASS (OFFLINE FULL-APP & CROSS-LAYER WIRE-CONTRACT PARITY — RETRY ROUND 1 COMPLETE)`**
>
> - **All 5 Round 0 Cross-Layer Wire Defects Resolved & Independently Verified (`DEFECT-W5-001`..`005` → `CLOSED / VERIFIED`)**:
>   1. **`DEFECT-W5-001` [P0 — Monetary Display Double-Scaling on `roundingScale` Across 5 Web Reports]**: `report-analytics.models.ts:77-97` introduces `isServerScaled()` and `scaleDisplayWire()`, honoring the echoed `roundingScale` returned by Spring Boot (leaving server-scaled wire strings untouched when `roundingScale` is not `'UNITS'`/`'ACTUAL'`, and applying client-local scaling only for client-only factors such as `'MILLIONS'` over `'UNITS'`/`'ACTUAL'`). Verified wired across all 5 affected components (`trial-balance.component.ts:1385-1412`, `balance-sheet.component.ts:1436-1443`, `profit-and-loss.component.ts:1801-1808`, `cash-flow-and-ratios.component.ts:1521-1534`, `cost-centres-report.component.ts:1126-1133`, including comparative columns). Proven by new Vitest regression test (`DEFECT-W5-001`) in `wave5-financial-reports-print-parity.spec.ts:1320` asserting server-scaled `"10.00"` under `LAKHS` renders as `₹ 10.00` (never `₹ 0.00`).
>   2. **`DEFECT-W5-002` [P1 — `PUT /print-config` Optional Field Clearing Across Server, Web & Swing]**: Server `CompanyPrintConfigService.java:398-428, 635-641` implements `mergeNullableOptionalString()` so explicit blank/empty `""` clears persisted optional columns (`watermarkText`, `companyLogoDataUri`, `bankDetailsOverride`, `termsAndConditions`, `declarationText`, `footerNote`) to SQL `NULL` while omitted `null` preserves existing DB values. Both Web (`erp-shell.component.ts:5673-5693`) and Swing (`MoneyCraftDesktopFrame.java:4496-4509`) transmit explicit `""` for cleared optional fields. Proven across all 3 layers by new regression tests in `Wave5PrintConfigPdfAndOpenApiUnitTest.java:117`, `wave5-financial-reports-print-parity.spec.ts:1621`, and `Wave5SwingFinancialReportsAndPrintParityTest.java:325`.
>   3. **`DEFECT-W5-003` [P1 — Canonical Frontend Drill-Down Routes in Ratio Analysis & Statistics]**: Server `FinancialStatementService.java:731-821` and `TallyLevel3ReportingService.java:207-230` now emit exclusively mounted canonical `/app/...` routes (`"/app/reports/stock-summary"`, `"/app/reports/bills-receivable"`, `"/app/reports/bills-payable"`, `"/app/inventory/stock-groups?tab=categories"`, `"/app/masters/cost-centres?tab=categories"`). Web `report-analytics.models.ts:108-145` (`parseReportDrillRoute`) splits `path` and `queryParams` cleanly for both `cash-flow-and-ratios.component.ts:987, 1638-1651` and `account-books-and-exceptions.component.ts:2616-2627`, and all 5 target paths are mounted in `erp-shell.component.ts`. Proven by regression tests in `Wave5FinancialReportingParityUnitTest.java:377, 757` and `wave5-financial-reports-print-parity.spec.ts:1718`.
>   4. **`DEFECT-W5-004` [P1 — `PrintConfig` `LEGAL` Paper, `1..20` Copies & `#RGB` Accent Hex Parity]**: Web (`reports.models.ts:43`, `reports.service.ts:379-399`, `erp-shell.component.ts:2712, 2734-2739, 5669-5672`) admits `'LEGAL'` paper and `1..20` copies; Swing (`MoneyCraftDesktopFrame.java:4474, 4485`) admits `1..20` copies and 3-hex `#RGB` accent colors (`^#([0-9A-Fa-f]{3}|[0-9A-Fa-f]{6})$`). Proven by regression tests in `wave5-financial-reports-print-parity.spec.ts:1621` and `Wave5SwingFinancialReportsAndPrintParityTest.java:301`.
>   5. **`DEFECT-W5-005` [P2 — Swing `INV_BOOK:PURCHASE_BILLS_PENDING` PDF Export `type=PURCHASE_ORDER`]**: `DesktopPrintCoordinator.java:778-783` now populates `body.put("type", "INV_BOOK:PURCHASE_BILLS_PENDING".equals(activeReportRoute) ? "PURCHASE_ORDER" : "SALES_ORDER")` whenever `"bills-pending".equals(slug)`, matching `DeterministicPdfPrintService.java:979`. Proven by regression test in `Wave5SwingFinancialReportsAndPrintParityTest.java:358`.
> - **Offline Test Suite, Hygiene, Build & Zero-Regression**: **`343 / 343` offline automated tests PASS** (`9` reader + `83` desktop + `108` server offline unit + `143` ui Vitest across `20` files; **`+5`** vs Wave 5 Round 0 `338`, **`+38`** vs Wave 4 `305`, **`+71`** vs Wave 3 `272`, **`+116`** vs Wave 2 `227`, **`+153`** vs Wave 1 `190`, **`+196`** vs Wave 0 `147`; **`0` regressions**, **`0` Checkstyle violations** across `reader`, `desktop`, `server`, `qa`, **`0` ESLint errors/warnings**, fresh `moneycraft.war` strictly desktop/Swing-pure with `0` matches, all 4 static hygiene/governance scripts `PASS`, `V001..V014` & `authority-migration/*` immutable, `argon_workspace/Source` & `Archive` read-only untouched, `0` unadmitted Wave 5 keyboard contexts/commands, `0` dummy `"%PDF-1.4\n%%EOF\n"` left in Swing).
> - **Runtime / Live Oracle Suites (`QUAL-005`)**: Live Dual-PG18 Server ITs, QA Dual-WAR, Playwright E2E, and Windows TallyPrime 7.2 Live Lab (`:9000`) remain truthfully marked **`NOT RUN`** in this scoped Retry Round 1 offline verification pass (Docker daemon came online after host restart at Retry Round 1 closeout, while live Docker/Playwright/Dual-WAR suites were not executed in this scoped pass; Windows Lab `:9000` remains unreachable, `curl` exit `7`).

---

## 2. Before-vs-After Non-Regression Ledger

| Layer / Check | Wave 0 Baseline | Wave 1 Final | Wave 2 Final | Wave 3 Final | Wave 4 Final | Wave 5 Round 0 | Wave 5 Retry R1 (Final) | Delta vs Wave 4 | Delta vs Wave 0 | Status |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|
| `moneycraft-reader` unit & golden tests | 9 | 9 | 9 | 9 | 9 | 9 / 9 | **9 / 9** | `+0` | `+0` | **PASS** |
| `moneycraft-desktop` Swing JUnit tests | 29 | 47 | 58 | 69 | 77 | 82 / 82 | **83 / 83** | `+6` | `+54` | **PASS** |
| `moneycraft-server` offline unit/ArchUnit/crypto tests | 16 | 27 | 44 | 69 | 85 | 107 / 107 | **108 / 108** | `+23` | `+92` | **PASS** |
| `ui/` Angular 22 Vitest specs | 93 (15 files) | 107 (16 files) | 116 (17 files) | 125 (18 files) | 134 (19 files) | 140 / 140 (20 files) | **143 / 143** (20 files) | `+9` | `+50` | **PASS** |
| **Combined Offline Automated Tests** | **147** | **190** | **227** | **272** | **305** | 338 / 338 | **343 / 343** | **`+38`** | **`+196`** | **PASS** |
| Checkstyle (`reader`, `desktop`, `server`, `qa`) | 0 violations | 0 violations | 0 violations | 0 violations | 0 violations | 0 violations | **0 violations** | `0` | `0` | **PASS** |
| Angular ESLint + Prod Build (`npm run lint && build`) | PASS | PASS | PASS | PASS | PASS | PASS | **PASS** (`451.17 kB` initial / `112.21 kB` transfer, `104` lazy chunks) | — | — | **PASS** |
| Fresh `moneycraft.war` desktop/Swing purity | 0 matches | 0 matches | 0 matches | 0 matches | 0 matches | 0 matches | **0 matches** (`319M`, `1,199` entries) | `0` | `0` | **PASS** |
| Manifest / Flyway Backward-Compat / Zero-Licensing | PASS | PASS | PASS | PASS | PASS | PASS | **PASS** (`612` / `18` / `519` files) | — | — | **PASS** |
| Cross-Layer Wire-Contract Audit (`server/` ↔ `ui/` ↔ `desktop/` ↔ OpenAPI) | — | PASS | PASS | PASS (R1) | PASS (R1) | FAIL (`1` P0, `3` P1, `1` P2) | **PASS (`0` open defects)** | — | — | **PASS** |
| Dual-PG18 Server ITs / QA Dual-WAR / Playwright / Lab `:9000` | NOT RUN | NOT RUN | NOT RUN | NOT RUN | NOT RUN | NOT RUN | **NOT RUN** *(scoped offline pass; Lab `:9000` offline)* | — | — | **NOT RUN** |

---

## 3. Static Hygiene, Governance & Immutability Verification (Retry Round 1 Re-Run)

| # | Command / Check | Exit Code | Key Output / Evidence | Status |
|---|---|---:|---|---|
| 1 | `python3 tools/verify_manifest.py --self-test` | `0` | `7/7` in-memory confinement checks passed (`valid`, `traversal`, `duplicate`, `conflicting-action`, `wrong-hash`, `generated-output-as-source`, `root-symlinks`) | **PASS** |
| 2 | `python3 tools/verify_manifest.py` | `0` | `612` files scanned — `0` stubs/TODOs, `0` H2/SQLite refs, `0` `float`/`double` money violations | **PASS** |
| 3 | `python3 tools/verify_flyway_backward_compat.py` | `0` | `18` Flyway SQL migration files verified — `0` Expand-and-Contract violations | **PASS** |
| 4 | `python3 tools/check_zero_licensing.py` | `0` | `519` files verified — `0` license keys, seat/voucher caps, `.lic` parsers, external CDNs, or telemetry beacons | **PASS** |
| 5 | Flyway Immutability: `git diff --name-only HEAD -- server/src/main/resources/db/` | `0` | `0` modified tracked files (`V001..V014` and `authority-migration/*` untouched). Only new `V015__wave5_company_print_config.sql` added (`??`). | **PASS** |
| 6 | Clean-Room Boundary: `ls -ld argon_workspace/Source argon_workspace/Archive` | `0` | Both remain `dr-xr-xr-x@` read-only and untouched (`Nov 14 13:03` / `Nov 14 13:07`) | **PASS** |
| 7 | Wave 5 SQL Table/Column vs `V001..V015` DDL Static Cross-Check | `0` | `0` table or column mismatches across `CompanyPrintConfigService`, `DeterministicPdfPrintService`, `FinancialStatementService`, `TallyLevel3ReportingService` (including `mc_company_print_config`, `mc_cost_allocation`, `mc_einvoice_irn`, `mc_eway_bill`, `mc_tax_allocation`, `mc_bill_allocation`) | **PASS** |

---

## 4. Offline Build, Checkstyle, Test, QA Compile & Fresh WAR Purity (Retry Round 1)

### 4.1 Sequential Command Execution Results

| # | Command | Exit Code | Duration | Result Summary | Status |
|---|---|---:|---:|---|---|
| 1 | `mvn -B test checkstyle:check -pl reader,desktop` | **`0`** | `36.020 s` | `moneycraft-reader` **`9 / 9 PASS`** (`1.610 s`, `0` Checkstyle violations); `moneycraft-desktop` **`83 / 83 PASS`** (`33.394 s`, `0` Checkstyle violations; `+1` Retry R1 test in `Wave5SwingFinancialReportsAndPrintParityTest` = `6/6`) | **PASS** |
| 2 | `mvn -B test checkstyle:check -pl server -Dtest="ArchUnitModuleBoundaryTest,JcsAndCryptoUnitTest,OutboundConnectorRegistryTest,*UnitTest"` | **`0`** | `9.195 s` | `moneycraft-server` **`108 / 108 PASS`** (`0` failures, `0` errors, `0` skipped, `0` Checkstyle violations; `+1` Retry R1 test in `Wave5PrintConfigPdfAndOpenApiUnitTest` = `9/9`, plus `Wave5FinancialReportingParityUnitTest` `14/14`) | **PASS** |
| 3 | `mvn -B package -DskipTests -pl reader,server` + WAR purity grep | **`0`** (pkg) / **`1`** (grep = 0 matches) | `10.008 s` | Fresh Retry R1 `server/target/moneycraft.war` (`319M`, `1,199` archive entries); strict `grep -iE "com/raster/moneycraft/desktop\|javax/swing"` exited `1` (**`0` matches**); broad `grep -iE "desktop\|swing"` exited `1` (**`0` matches**) | **PASS** |
| 4 | `(cd ui && npm run lint && npm test -- --watch=false && npm run build)` | **`0`** | Lint + `5.332 s` bundle / `2.07 s` tests + `5.400 s` build | ESLint `0` errors / `0` warnings; Vitest **`20 / 20` spec files, `143 / 143 PASS`** (`+3` Retry R1 tests in `wave5-financial-reports-print-parity.spec.ts` = `9/9`); Prod build `451.17 kB` raw (`112.21 kB` transfer), `104` lazy chunks | **PASS** |
| 5 | `mvn -B test-compile checkstyle:check -pl qa` | **`0`** | `4.663 s` | Compiled cleanly; `0` Checkstyle violations | **PASS** |

### 4.2 Per-Class / Per-Spec Test Breakdown (`343 / 343` Offline Tests PASS)

- **`moneycraft-reader` (`9 / 9` — `0` regressions)**:
  - `SectorAndShadowVerificationTest`: 4/4 (`0.075 s`)
  - `Company100000AndParityGoldenReconciliationTest`: 4/4 (`0.120 s`)
  - `ReaderArchitecturalPurityTest`: 1/1 (`0.012 s`)
- **`moneycraft-desktop` (`83 / 83` — `+1` vs Round 0, `+6` vs Wave 4)**:
  - `Wave5SwingFinancialReportsAndPrintParityTest` *(Wave 5 + Retry R1)*: **6/6** (`2.033 s`, includes `DEFECT-W5-002` clear-optional-fields `""`, `DEFECT-W5-004` `1..20` copies & `#RGB` accent hex, and `DEFECT-W5-005` `INV_BOOK:PURCHASE_BILLS_PENDING` `type=PURCHASE_ORDER`)
  - `Wave4SwingInventorySupplyChainParityTest`: 8/8 (`1.449 s`)
  - `Wave3SwingVouchersAndDayBookParityTest`: 11/11 (`1.453 s`)
  - `Wave2SwingMastersParityTest`: 11/11 (`5.172 s`)
  - `Wave1SwingParityRevisionsTest`: 18/18 (`5.270 s`)
  - `WindowsVsSwingClientFullParityComparisonTest`: 5/5 (`0.296 s`)
  - `Iter110PlatformMenusShortcutsAndPreferencesTest`: 5/5 (`0.115 s`)
  - `DesktopScreenByScreenWorkflowParityProofTest`: 2/2 (`14.89 s`)
  - `Dev003AndKey002DesktopCaptureAndUiTest`: 2/2 (`0.155 s`)
  - `Iter110TlsAndHostNativePkceTest`: 3/3 (`1.501 s`)
  - `Swg002NativePkceAuthAndWarIsolationTest`: 3/3 (`0.349 s`)
  - `Dev002PrintAttemptLedgerRecoveryTest`: 3/3 (`0.012 s`)
  - `Dev001DualPrintEngineTest`: 3/3 (`0.008 s`)
  - `Swg001DesktopApiClientTest`: 3/3 (`0.017 s`)
- **`moneycraft-server` offline suite (`108 / 108` — `+1` vs Round 0, `+23` vs Wave 4)**:
  - `Wave5FinancialReportingParityUnitTest` *(Wave 5 + Retry R1)*: **14/14** (`0.424 s`, includes `DEFECT-W5-003` canonical Ratio Analysis & Statistics routes assertions)
  - `Wave5PrintConfigPdfAndOpenApiUnitTest` *(Wave 5 + Retry R1)*: **9/9** (`0.369 s`, includes `printConfigValidateAndMergeClearsNullableOptionalFieldsOnBlankWhilePreservingOmittedFields` for `DEFECT-W5-002`)
  - `Wave4InventoryParityUnitTest`: 16/16 (`0.193 s`)
  - `Wave3VoucherEngineParityUnitTest`: 14/14 (`1.135 s`)
  - `Wave3InventoryBridgeParityUnitTest`: 5/5 (`0.010 s`)
  - `Wave3GstTaxSideAndOpenApiUnitTest`: 5/5 (`0.059 s`)
  - `Wave2AccountingMastersParityUnitTest`: 7/7 (`0.186 s`)
  - `Wave2InventoryMastersParityUnitTest`: 6/6 (`0.058 s`)
  - `Wave2StatutoryMastersParityUnitTest`: 4/4 (`0.149 s`)
  - `ArchUnitModuleBoundaryTest`: 9/9 (`1.322 s`)
  - `JcsAndCryptoUnitTest`: 5/5 (`0.363 s`)
  - `UiPreferencesParityUnitTest`: 4/4 (`0.046 s`)
  - `CompanyProfileAndF12ParityUnitTest`: 4/4 (`0.074 s`)
  - `SmartFindCanonicalRoutesUnitTest`: 2/2 (`0.027 s`)
  - `NativeOAuthContextPathUnitTest`: 2/2 (`0.054 s`)
  - `OutboundConnectorRegistryTest`: 2/2 (`0.002 s`)
- **`ui/` Angular 22 Vitest (`143 / 143` across `20` spec files — `+3` vs Round 0, `+9` vs Wave 4)**:
  - `src/app/wave5-financial-reports-print-parity.spec.ts` *(Wave 5 + Retry R1)*: **9/9** (`431 ms`, includes `DEFECT-W5-001` no-double-scaling across all 5 components, `DEFECT-W5-002` clear-optional-fields `""` + `DEFECT-W5-004` `LEGAL`/`1..20`, and `DEFECT-W5-003` `parseReportDrillRoute` canonical drill-down)
  - `src/app/wave4-inventory-supplychain-parity.spec.ts`: 9/9 (`477 ms`)
  - `src/app/wave3-vouchers-daybook-parity.spec.ts`: 9/9 (`254 ms`)
  - `src/app/wave2-masters-parity.spec.ts`: 9/9 (`403 ms`)
  - `src/app/wave1-parity-revisions.spec.ts`: 14/14 (`391 ms`)
  - All 15 pre-existing Wave 0 spec files: `93 / 93 PASS` (`v110-preferences-help-gov` 9, `shortcut-command.registry` 12, `shared-components` 4, `navigation-stack.store` 2, `exact-decimal` 6, `gstin-validator` 2, `statutory-and-edit-log` 5, `masters-and-coa` 5, `voucher-grid-and-daybook` 5, `inventory-and-stock-summary` 5, `phase1-screens` 4, `reports-banking-exchange-smartfind` 8, `v1-vis-key-increment-x` 8, `v200-full-tally-parity` 8, `v110-workflows-menus-shortcuts` 10; `0` regressions)

---

## 5. Runtime Environment & Live Oracle Availability (`QUAL-005` Honest Reporting)

| Runtime / Oracle Dependency | Probe Command | Exact Result | Gate Status |
|---|---|---|---|
| Docker / Colima Daemon (Dual-PG18 `:55480`/`:55481`, Tomcat 11 / WildFly 42 Dual-WAR, Playwright E2E) | `docker info >/dev/null 2>&1` & `docker version` | Offline (`exit 1`) during Round 0; probed **ONLINE** (`Client=29.6.2`, `Server=29.5.2`) at Retry Round 1 closeout after host restart. Live Dual-PG18 ITs, Dual-WAR QA & Playwright E2E were **not executed** in this scoped Retry Round 1 offline re-verification pass. | **`NOT RUN`** |
| Windows TallyPrime 7.2 Live Lab (`:9000`) | `curl -sS --max-time 3 -o /dev/null -w "LAB9000 HTTP_CODE=%{http_code} TIME=%{time_total}s\n" http://172.17.3.173:9000` | Exit `7` (`Failed to connect to 172.17.3.173 port 9000`, `HTTP_CODE=000`, `TIME=1.002320s`) | **`NOT RUN`** |

---

## 6. Cross-Layer Wire-Contract & Keyboard Registry Audit (`server/` ↔ `ui/` ↔ `desktop/` ↔ `moneycraft-v1.yaml`)

### 6.1 Round 0 Defect Closure Ledger (`5 / 5` Defects Closed & Independently Verified)

| Defect ID | Sev | Owning Layer(s) | Verified Production Fix Evidence | Regression Test Evidence | Retry R1 Status |
|---|---|---|---|---|---|
| **`DEFECT-W5-001`** | **P0** | **Web (`ui/`)** | `report-analytics.models.ts:77-97` (`isServerScaled`, `scaleDisplayWire`) skips client division whenever `serverScale` is neither `'UNITS'` nor `'ACTUAL'`; wired in `trial-balance.component.ts:1385-1412`, `balance-sheet.component.ts:1436-1443`, `profit-and-loss.component.ts:1801-1808`, `cash-flow-and-ratios.component.ts:1521-1534`, `cost-centres-report.component.ts:1126-1133` (main + comparative columns). | `wave5-financial-reports-print-parity.spec.ts:1320` (`DEFECT-W5-001`: `"10.00"` under `LAKHS` renders `₹ 10.00`, never `₹ 0.00`) | **CLOSED / VERIFIED** |
| **`DEFECT-W5-002`** | **P1** | **Server + Web + Swing** | Server `CompanyPrintConfigService.java:398, 403, 414-415, 428, 635-641` (`mergeNullableOptionalString`: blank `""` clears to `NULL`, omitted `null` preserves existing); Web `erp-shell.component.ts:5673-5693` sends `.trim()` (`""` when cleared); Swing `MoneyCraftDesktopFrame.java:4496-4509` sends `trimmedOrEmpty(...)` (`""` when cleared). | `Wave5PrintConfigPdfAndOpenApiUnitTest.java:117`, `wave5-financial-reports-print-parity.spec.ts:1621`, `Wave5SwingFinancialReportsAndPrintParityTest.java:325` | **CLOSED / VERIFIED** |
| **`DEFECT-W5-003`** | **P1** | **Server + Web** | Server `FinancialStatementService.java:731-821` & `TallyLevel3ReportingService.java:207-230` emit only canonical mounted routes (`"/app/reports/stock-summary"`, `"/app/reports/bills-receivable"`, `"/app/reports/bills-payable"`, `"/app/inventory/stock-groups?tab=categories"`, `"/app/masters/cost-centres?tab=categories"`). Web `report-analytics.models.ts:108-145` (`parseReportDrillRoute`) splits `path` & `queryParams` for `cash-flow-and-ratios.component.ts:987, 1638-1651` & `account-books-and-exceptions.component.ts:2616-2627`. | `Wave5FinancialReportingParityUnitTest.java:377, 757`, `wave5-financial-reports-print-parity.spec.ts:1718` | **CLOSED / VERIFIED** |
| **`DEFECT-W5-004`** | **P1** | **Web + Swing** | Web `reports.models.ts:43`, `reports.service.ts:379-399`, `erp-shell.component.ts:2712, 2734-2739, 5669-5672` admit `'LEGAL'` paper & `1..20` copies; Swing `MoneyCraftDesktopFrame.java:4474, 4485` admits `1..20` copies & 3-hex `#RGB` accent colors (`^#([0-9A-Fa-f]{3}\|[0-9A-Fa-f]{6})$`). | `wave5-financial-reports-print-parity.spec.ts:1621`, `Wave5SwingFinancialReportsAndPrintParityTest.java:301` | **CLOSED / VERIFIED** |
| **`DEFECT-W5-005`** | **P2** | **Swing (`desktop/`)** | `DesktopPrintCoordinator.java:778-783` sets `body.put("type", "INV_BOOK:PURCHASE_BILLS_PENDING".equals(activeReportRoute) ? "PURCHASE_ORDER" : "SALES_ORDER")` when `"bills-pending".equals(slug)`, matching `DeterministicPdfPrintService.java:979`. | `Wave5SwingFinancialReportsAndPrintParityTest.java:358` | **CLOSED / VERIFIED** |

### 6.2 Verified Clean Cross-Layer Contracts & Keyboard Allowlist Parity

| Contract / Invariant | Server (`server/` + `moneycraft-v1.yaml`) | Web (`ui/`) | Swing (`desktop/`) | Retry R1 Verdict |
|---|---|---|---|---|
| `GET/PUT /print-config` (`If-Match` / `ETag` / `Idempotency-Key`) | `V015` RLS + `CompanyPrintConfigService` (`ETag: "vN"`, `412`/`422`, `mergeNullableOptionalString`, `LEGAL`, `1..20` copies, `#RGB`/`#RRGGBB`, MCA Edit Log, Audit Chain) | `ReportsService.getPrintConfig`/`updatePrintConfig` (`If-Match`, `Idempotency-Key`, `412` Reload Latest, explicit `""` clears, `LEGAL`, `1..20`) | `DesktopApiClient.getPrintConfig`/`updatePrintConfig` (`If-Match`, JCS `Idempotency-Key`, explicit `""` clears, `1..20`, `#RGB`/`#RRGGBB`) | **PASS** |
| `POST /reports/{reportType}/pdf` (all 25 slugs) | `25 / 25` slugs in `SUPPORTED_REPORTS` & OpenAPI; Day Book exact `sumDayBookDebit` fixed; pooled `PlaywrightBrowserPool`; Brand `v0.2.0` PDFBox bold/exact-width/local QR | `25 / 25` slugs in `PrintableReportType`; zero hardcoded `'trial-balance'`; all 8 report components route `Ctrl+P` through `<mc-report-output-modal>` | `DesktopPrintCoordinator.resolveReportPdfSlug` maps every Swing view/route (incl. `type=PURCHASE_ORDER` for `INV_BOOK:PURCHASE_BILLS_PENDING`, zero dummy `"%PDF-1.4\n%%EOF\n"`); `PagePrintAdapter` + `RawDevicePrintCompiler` + `PrintAttemptLedger` genuinely wired | **PASS** |
| `POST /vouchers/{id}/print-pdf` | Full Tax Invoice / PO / Payment / Receipt / Journal (HSN summary, INR amount in words, bank details, signed QR, declaration, signatory, `duplicateWatermark`) | `ReportsService.printVoucherPdf` + `idempotencyInterceptor` | `DesktopApiClient.streamVoucherPdf` + `PagePrintAdapter` + audited duplicate reprint | **PASS** |
| Unadjusted Forex Sign (`ORACLE-FIN-003`) & Integrated Stock / Orphan P&L (`ORACLE-FIN-004`) | `VoucherService.computeSettlementForexDelta` + `FinancialStatementService` penny-exact on Receivable Gain (`700 Cr`) & Payable Loss (`700 Dr`), TB + BS + Schedule III + Funds Flow; Opening Stock & `group_id IS NULL` fixed | Consumes `unadjustedForexDebit`/`Credit` on TB & BS; renders Forex & Opening Stock lines | `TrialBalanceReportDto` & `BalanceSheetReportDto` deserialize and render `unadjustedForexDebit`/`Credit` & `openingBalanceDifference` | **PASS** |
| `GET /reports/funds-flow` | Balanced `Sources == Applications + WC Change`, `groupId` drill metadata, OpenAPI aligned | Dedicated `/app/reports/funds-flow` route, Gateway `D -> F`, overlay, keyboard drill-down, `scaleDisplayWire()` safe | Dedicated `REPORT:FUNDS_FLOW` leaf (`D -> F`), `FinancialReportRenderer.renderFundsFlow` | **PASS** |
| `GET /reports/cost-centres` | `CATEGORY_SUMMARY`, `COST_CENTRE_BREAKUP`, `LEDGER_BREAKUP`, `GROUP_BREAKUP` joined with active `mc_entry` | Dedicated `/app/reports/cost-centres` + `CostCentresReportComponent` + Gateway `D -> S -> C`, `scaleDisplayWire()` safe | `STATEMENT:COST_CENTRES` wired to `getCostCentresTyped` + `FinancialReportRenderer.renderCostCentres` | **PASS** |
| `GET /reports/schedule-iii` & `/schedule-iii/export-excel` | Div I + NCE BS, complete Div I P&L, Notes with `entityType`/`ledgerId`/`groupId`, `unmappedLedgers[]`, 4-sheet Apache POI `.xlsx` | Keyboard nav, Unmapped Ledger banner, Note drill-down, `Alt+E` `.xlsx`, `Ctrl+U`, no double-scaling | Typed `ScheduleIiiReportDto`, `FinancialReportRenderer.renderScheduleIii`, `Alt+E` `.xlsx` saved to disk via `saveExportedFile` | **PASS** |
| `GET /reports/trial-balance`, `/profit-and-loss`, `/balance-sheet` | Full recursive hierarchy, real `groupId`s on P&L, `pctOfSales`, `includeOptional`/`includePostDated`/`basis`/`roundingScale` | Full 4-hop drill-down, live comparative columns, single-row `Shift+Enter`, `Space` + `Alt+R/U/Ctrl+U` `ExactDecimal` recalc, P&L `Ctrl+H`/`F7`, `scaleDisplayWire()` safe | Full `FinancialReportRenderer` TB/BS/P&L, `F4`–`F8`/`Ctrl+H`/`Shift+Enter`/`Alt+C/A/N/D`/`Alt+R/U/Ctrl+U`/`Ctrl+B` unlocked from `isInventoryRouteActive()` | **PASS** |
| `GET /reports/cash-flow` & `/ratios` | All 6 missing Tally 7.2 ratios + canonical mounted `items[].route` paths | Keyboard nav + all 6 ratios + `Ctrl+B`/`Ctrl+P`/`Alt+R/U` + `scaleDisplayWire()` + `parseReportDrillRoute()` | Typed `CashFlowReportDto` / `RatioAnalysisReportDto` + `FinancialReportRenderer` | **PASS** |
| `GET /reports/account-books` (`columnar=true`) | Aligned to `COALESCE(effective_date, voucher_date)` + active `mc_entry`; dynamic `columnHeaders`/`columnAmounts`/`columnTotals` | `F4` Switch Ledger/Group, `F6` Monthly Summary + Month drill-down, `F8` Columnar table, no double-scaling | `groupId`/`ledgerId` propagation, `F4` target dialog, `F6` Monthly, `F8` Columnar table | **PASS** |
| `GET /reports/ageing` (`ageingBy`, `buckets`, `ledgerId`, `groupId`, `onAccountRows`, `dynamicBucketTotals`) | Full custom intervals (`0,15,45,90` & range syntax), `BILL_DATE`/`DUE_DATE`, `ledgerId`/`groupId`, `onAccountRows`, `voucherId` | `F6` custom buckets modal, `F4` Ledger/Group Outstandings, `onAccountRows`, `dynamicBucketTotals`, no double-scaling | `AgeingBucketsDialog`, `ReportSwitchTargetDialog`, `FinancialReportRenderer.renderAgeing` | **PASS** |
| `GET /reports/statistics` (`postDatedCount`) & `/exceptions` (`POST_DATED_VOUCHERS`) | `postDatedCount` / `totalPostDatedVouchers`; `POST_DATED_VOUCHERS`; canonical mounted master routes (`?tab=categories`) | `POST_DATED_VOUCHERS` option + entity-aware Exception drill-down + `parseReportDrillRoute()` Statistics drill-down | Real `"name"`/`"postDatedCount"` keys rendered; `EXCEPTION:POST_DATED_VOUCHERS` in Gateway; entity-aware Exception & Statistics drill-down | **PASS** |
| Keyboard Allowlist (`UiPreferencesService` ↔ Web ↔ Swing) | `41` admitted contexts / `181` admitted commands | `0` unadmitted production contexts/commands (`87` registry cmds, `33` modal contexts) | `0` unadmitted production contexts/commands (`137` `DesktopCommandDefinition`s, `27` modal contexts, `35` modal/handler cmds) | **PASS** |
| OpenAPI `moneycraft-v1.yaml` | Valid YAML (`187` paths, `185` schemas); all 16 Wave 5 paths & 25 PDF slugs present with `0` Wave 5 dangling `$ref`s | — | — | **PASS** |

---

## 7. Complete 17-Gap Wave 5 Final Audit Matrix (`PARITY_GAP_MATRIX.md` — `17 / 17 PASS`)

| Gap ID | Summary | Verification Evidence | Final Status |
|---|---|---|---|
| `GAP-W5-SRV-001` | Unadjusted Forex directional sign (`CR` Receivable Gain / `DR` Payable Loss) on TB & BS | `VoucherService.java:3595-3603`, `FinancialStatementService.java:254-288, 1367-1397, 3552-3568`, `Wave5FinancialReportingParityUnitTest` | **PASS** |
| `GAP-W5-SRV-002` | Integrated Opening Stock, Non-Integrated `Stock-in-Hand`, orphan `Profit & Loss A/c` in TB group tree | `FinancialStatementService.java:169-252, 922-963, 1436-1476, 3679-3714`, `Wave5FinancialReportingParityUnitTest` | **PASS** |
| `GAP-W5-SRV-003` | `V015` `mc_company_print_config` (incl. `mergeNullableOptionalString` clear fix), Day Book total fix, 25 PDF slugs, full Tax Invoice/PO/Schedule III PDFs, pooled Playwright, PDFBox bold/exact-width | `V015`, `CompanyPrintConfigService`, `DeterministicPdfPrintService`, `PlaywrightBrowserPool`, `IndianAmountInWords`, `LocalQrSvgGenerator`, `Wave5PrintConfigPdfAndOpenApiUnitTest` (`9/9`) | **PASS** |
| `GAP-W5-SRV-004` | Funds Flow, Cost Centres, `F8` Columnar Register, Schedule III Apache POI `.xlsx` | `FinancialReportingController`, `FinancialStatementService`, `TallyLevel3ReportingService`, `ScheduleIiiExcelExporter`, `Wave5FinancialReportingParityUnitTest` | **PASS** |
| `GAP-W5-SRV-005` | P&L real `groupId`s + nested children + `pctOfSales`, 6 missing Ratios (canonical mounted routes), Schedule III unmapped warnings + Div I P&L, `roundingScale`/`includePostDated` | `FinancialStatementService`, `ReportingDtos`, `Wave5FinancialReportingParityUnitTest` (`14/14`) | **PASS** |
| `GAP-W5-SRV-006` | Account Books `effective_date`/`mc_entry`, configurable Ageing (`ageingBy`, `buckets`, `ledgerId`, `groupId`, `onAccountRows`), Statistics `postDatedCount` & canonical master routes | `TallyLevel3ReportingService`, `FinancialStatementService`, `Wave5FinancialReportingParityUnitTest` (`14/14`) | **PASS** |
| `GAP-W5-SRV-007` | OpenAPI `moneycraft-v1.yaml` Wave 5 endpoints, parameters, 25 PDF slugs & schemas | Valid YAML (`187` paths, `185` schemas, `25/25` PDF slugs, `0` Wave 5 dangling `$ref`s) | **PASS** |
| `GAP-W5-WEB-001` | Web 4-level progressive drill-down (`Statement -> Group -> Ledger Monthly -> Register -> Voucher -> Esc`) | `erp-shell.component.ts`, `trial-balance`, `balance-sheet`, `profit-and-loss`, `account-books-and-exceptions`, `wave5-financial-reports-print-parity.spec.ts` | **PASS** |
| `GAP-W5-WEB-002` | Web persistent `GET/PUT /print-config` (explicit `""` clears, `LEGAL` paper, `1..20` copies), `Ctrl+P` -> `<mc-report-output-modal>`, exact active PDF slugs across all reports | `erp-shell.component.ts`, `reports.models.ts`, `reports.service.ts`, all 8 report components, `wave5-financial-reports-print-parity.spec.ts` (`9/9`) | **PASS** |
| `GAP-W5-WEB-003` | Web live Comparative/Auto columns, single-row `Shift+Enter`, `Space` + `Alt+R/U/Ctrl+U` exact recalc, P&L `Ctrl+H`/`F7`, `Ctrl+B` Basis, `scaleDisplayWire()` no double-scaling | `report-analytics.models.ts`, `report-analytics-modals.component.ts`, `trial-balance`, `balance-sheet`, `profit-and-loss`, `wave5-financial-reports-print-parity.spec.ts` (`9/9`) | **PASS** |
| `GAP-W5-WEB-004` | Web Funds Flow, Cost Centres (`D -> S -> C`), Cash Flow/Ratios keyboard & canonical drill-down, Exceptions `POST_DATED_VOUCHERS`, Statistics canonical drill-down, Account Books `F4`/`F6`/`F8`, `scaleDisplayWire()` | `app.routes.ts`, `gateway.component.ts`, `cost-centres-report`, `cash-flow-and-ratios`, `account-books-and-exceptions`, `wave5-financial-reports-print-parity.spec.ts` (`9/9`) | **PASS** |
| `GAP-W5-WEB-005` | Web Schedule III keyboard nav + unmapped banner + Note drill-down + `Alt+E` Excel; Bills Ageing `F6` buckets + `F4` Ledger/Group Outstandings + On-Account | `schedule-iii.component.ts`, `bills-ageing.component.ts`, `wave5-financial-reports-print-parity.spec.ts` | **PASS** |
| `GAP-W5-SWG-001` | Swing `PagePrintAdapter`, `RawDevicePrintCompiler`, `PrintAttemptLedger`, real server PDF streaming (incl. `type=PURCHASE_ORDER`), file save, Device Console, persistent Print Config (explicit `""` clears, `1..20` copies, `#RGB`) | `DesktopPrintCoordinator.java`, `MoneyCraftDesktopFrame.java`, `Wave5SwingFinancialReportsAndPrintParityTest` (`6/6`) | **PASS** |
| `GAP-W5-SWG-002` | Swing full `FinancialReportRenderer` for BS, P&L, Schedule III, Cash/Funds Flow, Ratios, Ageing, Cost Centres, Statistics (`name`/`postDatedCount`) | `FinancialReportRenderer.java`, `FinancialReportDtos.java`, `ReportsWorkbenchPanel.java`, `Wave5SwingFinancialReportsAndPrintParityTest` | **PASS** |
| `GAP-W5-SWG-003` | Swing Trial Balance full hierarchy, Transactions, Forex, `F5`, `Enter`/`Esc` drill-down, real comparative columns, `Space`/`Alt+R/U/Ctrl+U`, `Ctrl+B` | `TrialBalanceReportDto.java`, `TrialBalanceRowDto.java`, `MoneyCraftDesktopFrame.java`, `Wave5SwingFinancialReportsAndPrintParityTest` | **PASS** |
| `GAP-W5-SWG-004` | Unlock all Swing report shortcuts (`Alt+F1`, `Shift+Enter`, `Space`, `Alt+R/U/Ctrl+U`, `Ctrl+B`, `Ctrl+H`, `Alt+C/A/N/D`, `F4`–`F8`) from `isInventoryRouteActive()` | `MoneyCraftDesktopFrame.java:8525-9184`, `ReportsWorkbenchPanel.java:619`, `Wave5SwingFinancialReportsAndPrintParityTest` | **PASS** |
| `GAP-W5-SWG-005` | Swing Account Books `F4`/`F6`/`F8`, Cost Centres, Outstandings/Ageing, Gateway `REPORT:FUNDS_FLOW` + `EXCEPTION:POST_DATED_VOUCHERS`, Exception/Statistics drill-down | `GatewayCascadeTree.java`, `ReportsWorkbenchPanel.java`, `AgeingBucketsDialog.java`, `ReportSwitchTargetDialog.java`, `Wave5SwingFinancialReportsAndPrintParityTest` | **PASS** |

---

## 8. Sign-Off Summary

Wave 5 Retry Round 1 closes **all 5 Round 0 cross-layer defects (`DEFECT-W5-001`..`005`)** across `server/`, `ui/`, and `desktop/` with **zero regressions** across all **`343 / 343` offline automated tests**, `0` Checkstyle violations, `0` ESLint errors/warnings, `0` desktop/Swing entries in the freshly packaged `moneycraft.war`, and `17 / 17` Wave 5 parity gaps verified **`PASS`**. Wave 5 is ready for commit/gate advancement on offline parity (with live Dual-PG18 Server ITs, QA Dual-WAR, Playwright E2E, and Windows TallyPrime 7.2 `:9000` oracle runs clearly recorded as `NOT RUN` pending full runtime integration sign-off).
