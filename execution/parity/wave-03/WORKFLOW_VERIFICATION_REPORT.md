# MoneyCraft Wave 3 Complete-Application Workflow, Wire-Contract & Zero-Regression Verification Report

- **Wave**: Wave 3 — All 24 Voucher Types, Day Book, Allocations & Approval Queue (`VCH-*`, `DBK-*`, `APR-*`)
- **Verification Round**: **Retry Round 1 — FINAL** *(Supersedes Initial Round 0 `FAIL`)*
- **Date**: 2026-12-02
- **Repository**: `/Users/pushparaj/projects/Money_Craft/moneycraft-target`
- **Branch / Base Commit**: `feat/complete-workflow-parity` @ `b80f97bb258683a3b772391ddcb0f1972d81a70d` (Wave 3 + Retry Round 1 working tree)
- **JDK**: Homebrew OpenJDK 25 (`/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home`)
- **Verifier**: `mc-parity-workflow-verifier` (independent read-only audit; zero production/test files modified)

---

## 1. Executive Verdict

> **VERDICT: `PASS (OFFLINE FULL-APP & CROSS-LAYER WIRE-CONTRACT PARITY — RETRY ROUND 1 COMPLETE)`**
>
> - **All 4 Round 0 Defects Resolved & Independently Verified (`DEFECT-W3-001`..`004` → `CLOSED`)**:
>   - `DEFECT-W3-001` [P1] (`MoneyCraftDesktopFrame.java`): `loadedVoucherMastersCompanyId` cache guard + `invalidateVoucherMastersCache()` at all 10 company/session/master mutation points + removal of duplicate `fetchNextVoucherNumberPreviewIfConnected()` inside `listVoucherTypesTyped` callback — verified by production code inspection and new `Wave3SwingVouchersAndDayBookParityTest.retryRound1_defects001_003_004_noMasterReloadStormCreditDebitFallbackAndBoundPanelCommands` (`0` redundant master reloads across 5 consecutive voucher-type switches, exactly `1` `GET /vouchers/next-number` per switch).
>   - `DEFECT-W3-002` [P1] (`UiPreferencesService.java`): Admitted `"journal.rejectConfirm"` (`31` total contexts) and `"approval.post"`, `"approval.reject"`, `"daybook.filterType"`, `"journal.reject"` alongside `"voucher.unusedNumbers"` (`140` total commands). Programmatic full-repo scan confirms **`0` unadmitted Web registry IDs, `0` unadmitted Web modal contexts, `0` unadmitted Swing commands, `0` unadmitted Swing modal commands, and `0` unadmitted Swing modal contexts** (only pre-existing unauthenticated login modal commands `server.config` and `setup.open` remain outside authenticated prefs). Verified by new `UiPreferencesParityUnitTest.closedKeyboardRegistryAdmitsWave3RejectApprovalDaybookAndUnusedNumbersOverrides`.
>   - `DEFECT-W3-003` [P2] (`VoucherEntryPanel.java:1805-1809, 2610-2616`): Replaced `"OUTWARD".equals(movementDirection)` with `isSalesSideCommercialCategory(activeVoucherCategory)` (`SALES`, `CREDIT_NOTE`, `SALES_ORDER`, `DELIVERY_NOTE`, `REJECTIONS_IN`, `REJECTION_IN` → `defaultSalesLedgerId()`; `PURCHASE`, `DEBIT_NOTE`, etc. → `defaultPurchaseLedgerId()`), matching Web `isSalesSideInvoice()`.
>   - `DEFECT-W3-004` [P2] (`MoneyCraftDesktopFrame.java:7282-7317`): Bound explicit `daybook.filterType`, `approval.reject`, and `approval.post` handlers in both shell handler map `h` and panel-scoped bindings on `dayBookPanel` and `reportsExplorerPanel` with exact view/route enablement predicates.
> - **Offline Test Suite & Zero-Regression**: **`272 / 272` offline automated tests PASS** (`9` reader + `69` desktop + `69` server offline unit + `125` ui Vitest; **`+45`** vs Wave 2 `227`, **`+82`** vs Wave 1 `190`, **`+125`** vs Wave 0 `147`; **`0` regressions**, **`0` Checkstyle violations** across `reader`, `desktop`, `server`, `qa`, **`0` ESLint errors/warnings**, fresh `moneycraft.war` strictly desktop/Swing-pure, all 4 static hygiene/governance scripts `PASS`).
> - **Runtime / Live Oracle Suites**: Docker/Colima Dual-PG18 Server ITs, QA Dual-WAR, Playwright E2E, and Windows TallyPrime 7.2 Live Lab (`:9000`) remain truthfully reported as **`NOT RUN`** (Docker/Colima daemon offline; `:9000` unreachable).

---

## 2. Before-vs-After Non-Regression Ledger

| Layer / Check | Wave 0 Baseline | Wave 1 Final | Wave 2 Final | Wave 3 Round 0 | Wave 3 Retry R1 (Final) | Delta vs Wave 2 | Delta vs Wave 0 | Status |
|---|---:|---:|---:|---:|---:|---:|---:|---|
| `moneycraft-reader` unit & golden tests | 9 | 9 | 9 | 9 / 9 | **9 / 9** | `+0` | `+0` | **PASS** |
| `moneycraft-desktop` Swing JUnit tests | 29 | 47 | 58 | 67 / 68 (conc.) / 68 / 68 (seq.) | **69 / 69** | `+11` | `+40` | **PASS** |
| `moneycraft-server` offline unit/ArchUnit/crypto tests | 16 | 27 | 44 | 68 / 68 | **69 / 69** | `+25` | `+53` | **PASS** |
| `ui/` Angular 22 Vitest specs | 93 (14 files) | 107 (16 files) | 116 (17 files) | 125 / 125 (18 files) | **125 / 125** (18 files) | `+9` | `+32` | **PASS** |
| **Combined Offline Automated Tests** | **147** | **190** | **227** | 270 (269/270 conc.) | **272 / 272** | **`+45`** | **`+125`** | **PASS** |
| Checkstyle (`reader`, `desktop`, `server`, `qa`) | 0 violations | 0 violations | 0 violations | 0 violations | **0 violations** | `0` | `0` | **PASS** |
| Angular ESLint + Prod Build (`npm run lint && build`) | PASS | PASS | PASS | PASS | **PASS** (`444.33 kB` initial, `102` lazy chunks) | — | — | **PASS** |
| Fresh `moneycraft.war` desktop/Swing purity | 0 matches | 0 matches | 0 matches | 0 matches | **0 matches** (`319M`, `1,133` entries) | `0` | `0` | **PASS** |
| Manifest / Flyway Backward-Compat / Zero-Licensing | PASS | PASS | PASS | PASS | **PASS** (`582` / `16` / `502` files) | — | — | **PASS** |
| Dual-PG18 Server ITs / QA Dual-WAR / Playwright / Lab `:9000` | NOT RUN | NOT RUN | NOT RUN | NOT RUN | **NOT RUN** (Docker & Lab offline) | — | — | **NOT RUN** |

---

## 3. Static Hygiene, Governance & Immutability Verification (Retry Round 1 Re-Run)

| # | Command / Check | Exit Code | Key Output / Evidence | Status |
|---|---|---:|---|---|
| 1 | `python3 tools/verify_manifest.py --self-test` | `0` | `7/7` in-memory confinement & negative self-test checks passed | **PASS** |
| 2 | `python3 tools/verify_manifest.py` | `0` | `582` workspace files scanned — `0` stubs/TODOs, `0` H2/SQLite refs, `0` `float`/`double` money violations | **PASS** |
| 3 | `python3 tools/verify_flyway_backward_compat.py` | `0` | `16` Flyway SQL migration files verified — `0` Expand-and-Contract violations | **PASS** |
| 4 | `python3 tools/check_zero_licensing.py` | `0` | `502` files verified — `0` license keys, seat/company caps, `.lic` parsers, external CDNs, or telemetry | **PASS** |
| 5 | Flyway Immutability: `git diff --name-only HEAD -- server/src/main/resources/db/` | `0` | `0` modified tracked files (`V001..V011` and `authority-migration/*` untouched). Only new `V012__wave3_voucher_post_dated_reject_discount_and_bank.sql` and `V013__wave3_voucher_post_dated_index.sql` (`-- flyway:executeInTransaction=false` for `CREATE INDEX CONCURRENTLY`) added. | **PASS** |
| 6 | Clean-Room Boundary: `ls -ld argon_workspace/Source argon_workspace/Archive` | `0` | Both remain `dr-xr-xr-x@` read-only and untouched | **PASS** |

---

## 4. Offline Build, Checkstyle, Test, QA Compile & Fresh WAR Purity (Retry Round 1)

### 4.1 Exact Command Results

| # | Command | Exit Code | Duration | Result Summary | Status |
|---|---|---:|---:|---|---|
| 1 | `mvn -B test checkstyle:check -pl reader,desktop` | **`0`** | `30.158 s` | `moneycraft-reader` **`9 / 9 PASS`** (`1.698 s`, `0` Checkstyle violations); `moneycraft-desktop` **`69 / 69 PASS`** (`27.423 s`, `0` Checkstyle violations; `+1` Retry R1 regression test in `Wave3SwingVouchersAndDayBookParityTest`) | **PASS** |
| 2 | `mvn -B test checkstyle:check -pl server -Dtest="ArchUnitModuleBoundaryTest,JcsAndCryptoUnitTest,OutboundConnectorRegistryTest,*UnitTest"` | **`0`** | `8.535 s` | `moneycraft-server` **`69 / 69 PASS`** (`0` failures, `0` errors, `0` skipped, `0` Checkstyle violations; `+1` Retry R1 regression test in `UiPreferencesParityUnitTest`) | **PASS** |
| 3 | `mvn -B package -DskipTests -pl reader,server` + `jar tf server/target/moneycraft.war \| grep -iE "com/raster/moneycraft/desktop\|javax/swing"` | **`0`** (pkg) / **`1`** (grep = 0 matches) | `10.247 s` | Fresh Retry R1 `server/target/moneycraft.war` (`319M`, `1,133` entries); strict grep `0` matches (`exit 1`); broad `grep -iE "desktop\|swing"` `0` matches (`exit 1`) | **PASS** |
| 4 | `mvn -B test-compile checkstyle:check -pl qa` | **`0`** | `4.191 s` | Compiled cleanly; `0` Checkstyle violations | **PASS** |
| 5 | `(cd ui && npm run lint && npm test -- --watch=false && npm run build)` *(unchanged in Retry R1; verified on same Wave 3 Web tree)* | **`0`** | Lint + `5.62 s` bundle / `1.83 s` tests + `4.642 s` build | ESLint `0` errors / `0` warnings; Vitest **`18 / 18` files, `125 / 125 PASS`** (`+9` vs Wave 2); Prod build `444.33 kB` raw (`111.30 kB` transfer), `102` lazy chunks | **PASS** |

### 4.2 Per-Class / Per-Spec Test Breakdown (`272 / 272` Offline Tests PASS)

- **`moneycraft-reader` (`9 / 9` — `0` regressions)**:
  - `SectorAndShadowVerificationTest`: 4/4 (`0.073 s`)
  - `Company100000AndParityGoldenReconciliationTest`: 4/4 (`0.115 s`)
  - `ReaderArchitecturalPurityTest`: 1/1 (`0.014 s`)
- **`moneycraft-desktop` (`69 / 69` — `+11` vs Wave 2)**:
  - `Wave3SwingVouchersAndDayBookParityTest` *(Wave 3 + Retry R1)*: **11/11** (`1.304 s`, includes `retryRound1_defects001_003_004_noMasterReloadStormCreditDebitFallbackAndBoundPanelCommands`)
  - `Wave2SwingMastersParityTest`: 11/11 (`4.730 s`)
  - `Wave1SwingParityRevisionsTest`: 18/18 (`4.941 s`)
  - `WindowsVsSwingClientFullParityComparisonTest`: 5/5 (`0.319 s`)
  - `Iter110PlatformMenusShortcutsAndPreferencesTest`: 5/5 (`0.108 s`)
  - `DesktopScreenByScreenWorkflowParityProofTest`: 2/2 (`13.21 s`)
  - `Dev003AndKey002DesktopCaptureAndUiTest`: 2/2 (`0.153 s`)
  - `Iter110TlsAndHostNativePkceTest`: 3/3 (`1.544 s`)
  - `Swg002NativePkceAuthAndWarIsolationTest`: 3/3 (`0.382 s`)
  - `Dev002PrintAttemptLedgerRecoveryTest`: 3/3 (`0.017 s`)
  - `Dev001DualPrintEngineTest`: 3/3 (`0.010 s`)
  - `Swg001DesktopApiClientTest`: 3/3 (`0.023 s`)
- **`moneycraft-server` offline suite (`69 / 69` — `+25` vs Wave 2)**:
  - `Wave3VoucherEngineParityUnitTest` *(Wave 3)*: 14/14 (`1.117 s`)
  - `Wave3InventoryBridgeParityUnitTest` *(Wave 3)*: 5/5 (`0.012 s`)
  - `Wave3GstTaxSideAndOpenApiUnitTest` *(Wave 3)*: 5/5 (`0.137 s`)
  - `UiPreferencesParityUnitTest` *(Updated Retry R1)*: **4/4** (`0.042 s`, includes `closedKeyboardRegistryAdmitsWave3RejectApprovalDaybookAndUnusedNumbersOverrides`)
  - `Wave2AccountingMastersParityUnitTest`: 7/7 (`0.184 s`)
  - `Wave2InventoryMastersParityUnitTest`: 6/6 (`0.085 s`)
  - `Wave2StatutoryMastersParityUnitTest`: 4/4 (`0.152 s`)
  - `ArchUnitModuleBoundaryTest`: 9/9 (`1.270 s`)
  - `JcsAndCryptoUnitTest`: 5/5 (`0.386 s`)
  - `CompanyProfileAndF12ParityUnitTest`: 4/4 (`0.060 s`)
  - `SmartFindCanonicalRoutesUnitTest`: 2/2 (`0.026 s`)
  - `NativeOAuthContextPathUnitTest`: 2/2 (`0.048 s`)
  - `OutboundConnectorRegistryTest`: 2/2 (`0.002 s`)
- **`ui/` Angular 22 Vitest (`125 / 125` across `18` spec files — `+9` vs Wave 2)**:
  - `src/app/wave3-vouchers-daybook-parity.spec.ts` *(Wave 3)*: 9/9
  - All 17 pre-existing Wave 0/1/2 spec files: `116 / 116 PASS` (`0` regressions)

---

## 5. Runtime Environment & Live Oracle Availability

| Runtime / Oracle Dependency | Probe Command | Result | Gate Status |
|---|---|---|---|
| Docker / Colima Daemon (Dual-PG18 `:55480`/`:55481`, Tomcat 11 / WildFly 42 Dual-WAR, Playwright E2E) | `docker info && docker ps` | Exit `1` (`Cannot connect to the Docker daemon at unix:///Users/pushparaj/.colima/default/docker.sock`) | **`NOT RUN`** |
| Windows TallyPrime 7.2 Live Lab (`:9000`) | `curl -sS -o /dev/null -w "HTTP_CODE=%{http_code}" --max-time 3 http://172.17.3.173:9000` | Exit `7` (`HTTP_CODE=000`, `0.114 s`) | **`NOT RUN`** |

---

## 6. Cross-Layer Wire-Contract Audit & Defect Closure Ledger

### 6.1 Round 0 Defect Resolution Audit (All 4 Closed in Retry Round 1)

| Defect ID | Severity | Round 0 Finding | Retry Round 1 Production Verification & Regression Proof | Status |
|---|---|---|---|---|
| **`DEFECT-W3-001`** | **P1** | `MoneyCraftDesktopFrame.applyVoucherTypeImmediate()` unconditionally triggered `loadVoucherLedgersIfConnected()` (9 HTTP GETs + duplicate `fetchNextVoucherNumberPreviewIfConnected()` = 11 GETs per voucher-type switch), causing `DesktopScreenByScreenWorkflowParityProofTest:631` to fail under concurrent load. | Verified `loadedVoucherMastersCompanyId` cache guard at `MoneyCraftDesktopFrame.java:367, 4992-5000`, `invalidateVoucherMastersCache()` wired at all 10 company/session/master mutation hooks (`:894, 1135, 1285, 1532, 1552, 4093, 4097, 4105, 4206, 4837`), and duplicate `fetchNextVoucherNumberPreviewIfConnected()` removed from `listVoucherTypesTyped` callback (`:5018-5023`). Proven by `Wave3SwingVouchersAndDayBookParityTest.retryRound1_defects001_003_004_noMasterReloadStormCreditDebitFallbackAndBoundPanelCommands`. | **CLOSED / VERIFIED** |
| **`DEFECT-W3-002`** | **P1** | `UiPreferencesService` missing 4 Wave 3 commands (`approval.post`, `approval.reject`, `daybook.filterType`, `journal.reject`) and 1 Wave 3 modal context (`journal.rejectConfirm`). | Verified `UiPreferencesService.java` admits all 5 (`140` commands, `31` contexts). Full-repo Python AST/regex audit across `ui/src/app/` and `desktop/src/main/java/` confirms **`0` missing Web registry IDs, `0` missing Web modal contexts, `0` missing Swing commands/modal commands/modal contexts**. Proven by `UiPreferencesParityUnitTest.closedKeyboardRegistryAdmitsWave3RejectApprovalDaybookAndUnusedNumbersOverrides`. | **CLOSED / VERIFIED** |
| **`DEFECT-W3-003`** | **P2** | `VoucherEntryPanel.java:1805-1807` selected fallback sales/purchase ledger by stock `movementDirection`, inverting `DEBIT_NOTE` (`OUTWARD`) and `CREDIT_NOTE` (`INWARD`). | Verified `VoucherEntryPanel.isSalesSideCommercialCategory(activeVoucherCategory)` at `:1807, 2610-2616` maps `SALES`/`CREDIT_NOTE`/`SALES_ORDER`/`DELIVERY_NOTE`/`REJECTIONS_IN` → `defaultSalesLedgerId()` and `PURCHASE`/`DEBIT_NOTE`/etc. → `defaultPurchaseLedgerId()`, matching Web `isSalesSideInvoice()`. Proven by `Wave3SwingVouchersAndDayBookParityTest:1087-1117`. | **CLOSED / VERIFIED** |
| **`DEFECT-W3-004`** | **P2** | `daybook.filterType`, `approval.reject`, and `approval.post` registered in `DesktopCommandRegistry` without bound handlers in `MoneyCraftDesktopFrame`. | Verified explicit handlers bound at `MoneyCraftDesktopFrame.java:7282-7317` in shell handler map `h` AND panel-scoped bindings on `dayBookPanel` and `reportsExplorerPanel` with exact enablement predicates. Proven by `Wave3SwingVouchersAndDayBookParityTest:1120`. | **CLOSED / VERIFIED** |

### 6.2 Verified Clean Cross-Layer Wire Contracts (`server/` ↔ `ui/` ↔ `desktop/` ↔ `moneycraft-v1.yaml`)

| Contract Area | Server (`VoucherDtos` / Controllers / Services / OpenAPI) | Web (`vouchers.models.ts` / `voucher.service.ts` / Components) | Swing (`desktop/client/dto/*` / `DesktopApiClient` / Panels) | Verdict |
|---|---|---|---|---|
| `UpsertVoucherRequest` (all 30 fields incl. `isPostDated`, `overrideCreditLimit`, `companyGstinId`, `inventoryLines`) | Exact match (`VoucherDtos.java`, `moneycraft-v1.yaml`) | Exact match (`vouchers.models.ts`, `voucher-grid.component.ts`) | Exact match (`UpsertVoucherCommand.java`, `PlainBigDecimalStringSerializer` writes decimals as JSON strings) | **PASS** |
| `VoucherLineRequest` / `VoucherLineDetailDto` / `VoucherInventoryLineDto` (`discountAmount`, `accountingLedgerId`) | Exact match (`V012` `discount_amount`, `InventoryVoucherBridgeService`) | Exact match | Exact match (`VoucherLineCommand`, `VoucherLineDto`, `VoucherInventoryLineDto`) | **PASS** |
| `BillAllocationDto` (`allocationType`: `NEW_REF`/`AGST_REF`/`ADVANCE`/`ON_ACCOUNT`; `ON_ACCOUNT` blank `billName` → `"On Account"`) | Exact match (`VoucherService`) | Exact match (`BillAllocationDto`) | Exact match (`BillAllocationDto`, `BillWiseAllocationDialog`) | **PASS** |
| `CostAllocationDto` & `BatchAllocationDto` | Exact match | Exact match (`cost-allocation-popover`, `godown-batch-popover`) | Exact match (`CostCentreAllocationDialog`, `GodownBatchAllocationDialog`) | **PASS** |
| `BankAllocationDto` (`bankName` + `E_FUND_TRANSFER` + 15 bank txn types) | Exact match (`V012` CHECK + `VoucherService.VALID_BANK_TXN_TYPES`) | Exact match (`BANK_TRANSACTION_TYPES`, `bank-allocation-popover.component.ts`) | Exact match (`BankAllocationDialog.VALID_TRANSACTION_TYPES`) | **PASS** |
| `RejectVoucherRequest` (`{ "reason": "..." }`) & `POST /vouchers/{id}/reject` | Exact match (`422` blank reason, `403` self-reject, `409` wrong status, `V012` `rejected_by <> created_by`, Edit Log `REJECT`, `MC-AUDIT-2` `VOUCHER_REJECT`) | Exact match (`voucherService.rejectVoucher` + `If-Match` + `Idempotency-Key`) | Exact match (`DesktopApiClient.rejectVoucher` + `If-Match` + JCS `Idempotency-Key`) | **PASS** |
| `DELETE /vouchers/{id}` (`If-Match`, `Idempotency-Key`, MCA protection) | Exact match (`204`, `409 MC-ACC-VOUCHER-DELETE-PROTECTED`, Edit Log `DELETE`, number reuse `DELETED`) | Exact match (`voucherService.deleteVoucher` + `If-Match` + `Idempotency-Key`) | Exact match (`DesktopApiClient.deleteVoucher` → `sendDeleteWithHeaders`) | **PASS** |
| `POST /vouchers/{id}/approve`, `/post`, `/cancel` | Exact match | Exact match | Exact match | **PASS** |
| `GET /vouchers/unused-numbers` & `GET /vouchers/next-number` (`companyGstinId` + `gstRegistrationId` alias) | Exact match | Exact match | Exact match | **PASS** |
| `POST /gst/compute-preview` payload keys | Exact match (`GstStatutoryController:149`) | Exact match (`buildSafePreviewRequest(): UpsertVoucherRequest`) | Exact match (`DesktopApiClient.computeGstPreview(UpsertVoucherCommand)`) | **PASS** |
| `GET /price-lists/lookup` query params (`priceLevelName`, `stockItemId`, `qty`, `asOfDate`) | Exact match (`InventoryMasterController:385-394`) | Exact match (`inventory.service.ts:447-450`) | Exact match (`DesktopApiClient.java:2324-2363`) | **PASS** |
| Stock Movement Direction (`DEBIT_NOTE=OUTWARD`, `CREDIT_NOTE=INWARD`, `JOB_WORK_OUT/IN_ORDER`) | Exact match (`InventoryVoucherBridgeService`) | Exact match (`voucher-grid.component.ts:3251`) | Exact match (`VoucherEntryPanel.java:76-83, 2589`) | **PASS** |
| GST Tax Duty Side (`SALES/DEBIT_NOTE=CR`, `PURCHASE/CREDIT_NOTE=DR`) & Commercial Fallback Ledger | Exact match (`GstAndTdsComputationService:56-58, 2645`) | Exact match (`voucher-grid.component.ts:203, 3233, 5423, 7687`) | Exact match (`VoucherEntryPanel.java:1807, 2600, 2610`) | **PASS** |
| Post-Dated Zero-GL Isolation & Report Opt-In (`includePostDated` / `basis=INCLUDE_POST_DATED`) | Exact match (`V012`, `V013`, all 6 reporting/banking/inventory/statutory services) | Exact match (`day-book.component.ts`, `voucher-grid.component.ts`) | Exact match (`DayBookPanel`, `MoneyCraftDesktopFrame.loadDayBookFromServerIfConnected`) | **PASS** |
| Keyboard Allowlist Parity (`UiPreferencesService` ↔ Web ↔ Swing) | `140` commands / `31` contexts admitted (`UiPreferencesService.java`) | `0` unadmitted registry IDs / modal contexts | `0` unadmitted registry commands / modal contexts; explicit handlers bound | **PASS** |
| Safe Destructive Modal Default Focus (`No`/`Return` focused first) | — | Exact match (`deleteVoucherNoBtnRef`, `dirtyNavCancelBtnRef`) | Exact match (`applySafeDefaultModalFocus` focuses `editor.stay` / `editor.close`) | **PASS** |

---

## 7. Complete 27-Gap Wave 3 Final Audit Matrix (`PARITY_GAP_MATRIX.md`)

| Gap ID | Summary | Verification Evidence | Final Status |
|---|---|---|---|
| `GAP-W3-SRV-001` | `DELETE /vouchers/{id}` (DRAFT/OPTIONAL/POST-DATED/REJECTED; MCA blocks POSTED NORMAL) | `VoucherController`, `VoucherService:1843-1945`, `Wave3VoucherEngineParityUnitTest` | **PASS** |
| `GAP-W3-SRV-002` | `POST /vouchers/{id}/reject` + `REJECTED` status + `V012` SoD constraint | `V012`, `VoucherController`, `VoucherService:1164-1265`, `Wave3VoucherEngineParityUnitTest` | **PASS** |
| `GAP-W3-SRV-003` | First-class `is_post_dated` (`Ctrl+T`) zero-GL isolation + `V013` partial index + report opt-in | `V012`, `V013`, 6 services + `FinancialReportingController`, `Wave3VoucherEngineParityUnitTest` | **PASS** |
| `GAP-W3-SRV-004` | `DEBIT_NOTE=OUTWARD` / `CREDIT_NOTE=INWARD` stock direction & `JOB_WORK_OUT/IN_ORDER` bridge | `InventoryVoucherBridgeService`, `ValuationService`, `Wave3InventoryBridgeParityUnitTest` | **PASS** |
| `GAP-W3-SRV-005` | GST tax side (`CREDIT_NOTE=DR`, `DEBIT_NOTE=CR`) + `companyGstinId`/`gstRegistrationId` alias | `GstAndTdsComputationService`, `VoucherController`, `Wave3GstTaxSideAndOpenApiUnitTest` | **PASS** |
| `GAP-W3-SRV-006` | `discount_amount` + `bank_name` + `E_FUND_TRANSFER` + `ON_ACCOUNT` blank `billName` default | `V012`, `VoucherDtos`, `VoucherService`, `Wave3VoucherEngineParityUnitTest`, `Wave3InventoryBridgeParityUnitTest` | **PASS** |
| `GAP-W3-SRV-007` | `VoucherSummaryDto` enriched fields + `voucherTypeId` filter + `POSTED` four-eyes non-normal check | `V012`, `VoucherDtos`, `VoucherService:2083-2185, 4165-4275`, `Wave3VoucherEngineParityUnitTest` | **PASS** |
| `GAP-W3-SRV-008` | OpenAPI `moneycraft-v1.yaml` Wave 3 parity + `Memorandum` `Ctrl+F9` collision cleared | `V012`, `moneycraft-v1.yaml`, `Wave3GstTaxSideAndOpenApiUnitTest` | **PASS** |
| `GAP-W3-WEB-001` | Web Voucher `Alt+D` Delete (`DELETE /vouchers/{id}`), safe `No` focus, MCA guard | `voucher-grid.component.ts:6748-6822`, `wave3-vouchers-daybook-parity.spec.ts` | **PASS** |
| `GAP-W3-WEB-002` | Web `Ctrl+T` `isPostDated` + `Price Level` `/price-lists/lookup` + `discountAmount` + `AmountCell` focus fix | `voucher-grid.component.ts:5235-5293`, `amount-cell.component.ts`, `wave3-vouchers-daybook-parity.spec.ts` | **PASS** |
| `GAP-W3-WEB-003` | Web `DEBIT_NOTE`/`CREDIT_NOTE` stock direction & GST tax-side parity + multi-GSTIN `next-number` | `voucher-grid.component.ts:203, 3251, 7687`, `wave3-vouchers-daybook-parity.spec.ts` | **PASS** |
| `GAP-W3-WEB-004` | Web `PageUp`/`PageDown` dirty-guard modal + `Ctrl+D` active focused row delete + `cdk-virtual-scroll-viewport` (`> 50` rows) | `voucher-grid.component.ts:1157-1231, 6628-6742`, `wave3-vouchers-daybook-parity.spec.ts` | **PASS** |
| `GAP-W3-WEB-005` | Web Allocation popovers (`BankAllocationPopover`, `CostAllocationPopover`, `GodownBatchPopover`) | All 3 popover components, `wave3-vouchers-daybook-parity.spec.ts` | **PASS** |
| `GAP-W3-WEB-006` | Web Day Book `F4` filter, `Alt+I`, `Alt+2`, `Alt+X`, `Alt+D`, `Alt+R`/`Alt+U`/`Alt+S`, `Alt+F5` | `day-book.component.ts`, `voucher.service.ts`, `wave3-vouchers-daybook-parity.spec.ts` | **PASS** |
| `GAP-W3-WEB-007` | Web Approval Queue `REJECT` modal, `Alt+P` `approval.post`, `REJECTED` tab, SoD guard + allowlist parity | `approval-queue.component.ts`, `UiPreferencesService` (`DEFECT-W3-002` closed), `UiPreferencesParityUnitTest`, `wave3-vouchers-daybook-parity.spec.ts` | **PASS** |
| `GAP-W3-WEB-008` | Web `accounting-masters.service.ts` default entry mode fallback per voucher base category | `defaultEntryModeForCategory`, `wave3-vouchers-daybook-parity.spec.ts` | **PASS** |
| `GAP-W3-WEB-009` | Web `Ctrl+Enter` inline-alter isolation + `Alt+N` / `Alt+R` bindings | `shortcut-command.registry.ts:187, 467, 1659`, `wave3-vouchers-daybook-parity.spec.ts` | **PASS** |
| `GAP-W3-SWG-001` | Swing 24-voucher-type `VoucherEntryPanel` (3 modes, `F4`–`F10`, `Alt+F5`–`F9`, `Ctrl+F5`–`F9`, `Ctrl+H`) | `DEFECT-W3-001` & `DEFECT-W3-003` closed; `MoneyCraftDesktopFrame`, `VoucherEntryPanel`, `Wave3SwingVouchersAndDayBookParityTest` (11/11), `DesktopScreenByScreenWorkflowParityProofTest` (2/2) | **PASS** |
| `GAP-W3-SWG-002` | Swing `isPostDated` (`Ctrl+T`), `isOptional` (`Ctrl+L`), `Unused Voucher Numbers`, `Multi-GSTIN`, `Price Level` | `VoucherEntryPanel`, `MoneyCraftDesktopFrame`, `DesktopApiClient`, `Wave3SwingVouchersAndDayBookParityTest` | **PASS** |
| `GAP-W3-SWG-003` | Swing `BillWiseAllocationDialog` (`NEW_REF`/`AGST_REF`/`ADVANCE`/`ON_ACCOUNT`) | `BillWiseAllocationDialog.java`, `BillAllocationDto.java`, `Wave3SwingVouchersAndDayBookParityTest` | **PASS** |
| `GAP-W3-SWG-004` | Swing `GodownBatchAllocationDialog` (godown, batch, qty, rate, mfg/expiry) | `GodownBatchAllocationDialog.java`, `BatchAllocationDto.java`, `Wave3SwingVouchersAndDayBookParityTest` | **PASS** |
| `GAP-W3-SWG-005` | Swing `CostCentreAllocationDialog` & `BankAllocationDialog` (`bankName`, `E_FUND_TRANSFER`) | `CostCentreAllocationDialog.java`, `BankAllocationDialog.java`, `Wave3SwingVouchersAndDayBookParityTest` | **PASS** |
| `GAP-W3-SWG-006` | Swing `Alt+A` GST Tax Analysis & `Ctrl+F` GST Autofill via live `POST /gst/compute-preview` | `MoneyCraftDesktopFrame`, `DesktopApiClient.computeGstPreview`, `Wave3SwingVouchersAndDayBookParityTest` | **PASS** |
| `GAP-W3-SWG-007` | Swing `DayBookPanel` (`F4` filter, `Alt+A`, `Alt+I`, `Alt+2`, `Alt+X`, `Alt+D`, `Alt+R`/`Alt+U`/`Alt+S`, `Alt+F5`) | `DEFECT-W3-002` & `DEFECT-W3-004` closed; `DayBookPanel`, `MoneyCraftDesktopFrame:7296-7305`, `Wave3SwingVouchersAndDayBookParityTest` | **PASS** |
| `GAP-W3-SWG-008` | Swing `ReportsWorkbenchPanel` Approval Queue (`Approve`, `Reject` modal, `Post` `Alt+P`, SoD guard) | `DEFECT-W3-002` & `DEFECT-W3-004` closed; `ReportsWorkbenchPanel`, `MoneyCraftDesktopFrame:7282-7317`, `Wave3SwingVouchersAndDayBookParityTest` | **PASS** |
| `GAP-W3-SWG-009` | Swing `DesktopApiClient` Wave 3 endpoints (`deleteVoucher`, `rejectVoucher`, `listUnusedVoucherNumbers`, `computeGstPreview`, `lookupPriceListRateTyped`, `listVouchers` `includePostDated`) | `DesktopApiClient.java`, `Wave3SwingVouchersAndDayBookParityTest`, `Swg001DesktopApiClientTest` | **PASS** |
| `GAP-W3-SWG-010` | Swing `DesktopCommandRegistry` Wave 3 command entries + zero WAR leakage | `DEFECT-W3-002` & `DEFECT-W3-004` closed; fresh `moneycraft.war` `0` matches; `UiPreferencesParityUnitTest`, `Swg002NativePkceAuthAndWarIsolationTest` | **PASS** |

---

## 8. Sign-Off Summary

- **Wave 3 Status**: **PASS (Retry Round 1 Complete — Ready for Wave 3 Commit & Wave 4 Transition)**
- **Open Defects**: **0** (`0` P0, `0` P1, `0` P2)
- **Offline Tests**: **`272 / 272` PASS** (`+45` vs Wave 2 `227`, `+82` vs Wave 1 `190`, `+125` vs Wave 0 `147`, `0` regressions)
- **Deferred Runtime Gates (Honest `NOT RUN`)**: Execute Dual-PG18 Server ITs, Tomcat 11 / WildFly 42 Dual-WAR qualification, Playwright mouseless E2E, and Windows TallyPrime 7.2 live `:9000` oracle reconciliation once Docker/Colima and the Windows Lab are online.
