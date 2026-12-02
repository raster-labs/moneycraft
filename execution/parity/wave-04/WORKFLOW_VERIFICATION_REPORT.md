# MoneyCraft Wave 4 Complete-Application Workflow, Wire-Contract & Zero-Regression Verification Report

- **Wave**: Wave 4 — Inventory Supply Chain (O2C & P2P), BOM Manufacturing, Physical Stock, Inventory Books & Statements (`S`, `D -> I`, `D -> E`), and Stock Valuation Oracles (`WF-INV-001..009`, `KEY-INV-001..032`, `ORACLE-INV-001..004`)
- **Verification Round**: **Retry Round 1 — FINAL** *(Supersedes Initial Round 0 `FAIL`)*
- **Date**: 2026-12-02
- **Repository**: `/Users/pushparaj/projects/Money_Craft/moneycraft-target`
- **Branch / Base Commit**: `feat/complete-workflow-parity` @ `e7a604782c905428de0b4683174774140262c580` (Wave 4 + Retry Round 1 working tree)
- **JDK**: Homebrew OpenJDK 25 (`/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home`)
- **Verifier**: `mc-parity-workflow-verifier` (strictly read-only audit; zero production/test files modified)

---

## 1. Executive Verdict

> **VERDICT: `PASS (OFFLINE FULL-APP & CROSS-LAYER WIRE-CONTRACT PARITY — RETRY ROUND 1 COMPLETE)`**
>
> - **All 5 Round 0 Cross-Layer Wire Defects Resolved & Independently Verified (`DEFECT-W4-001`..`005` → `CLOSED`)**:
>   1. **`DEFECT-W4-001` [P0]** (`ValuationService.java:1063-1270`): `normalizeOrderStatusFilter` normalizes and implements all 5 canonical OpenAPI `statusFilter` values (`OPEN`/`OPEN_ONLY`, `ALL`, `OVERDUE`, `PRECLOSED`/`PRECLOSED_ONLY`, `FULFILLED`) with exact SQL predicates, post-filters, and `overdueOnly` forwarding to `appendStandaloneUnbilledTrackingNotes` — matching `TallyLevel3ReportingService.getStockQuery`, Swing `MoneyCraftDesktopFrame` / `ReportsWorkbenchPanel` / `ReportBasisOfValuesDialog`, Web `StockSummaryComponent`, and `moneycraft-v1.yaml`. Proven by new non-mocked `ValuationService` spy test in `Wave4InventoryParityUnitTest` calling `TallyLevel3ReportingService.getStockQuery` + all 5 status filters cleanly.
>   2. **`DEFECT-W4-002` [P0]** (`VoucherEntryPanel.java:2927-2959`): `buildPhysicalStockLines` now sends `physicalCount` in `actualQty`, `billedQty`, `physicalCountedQty`, AND `batchAllocations[0].actualQty`/`billedQty`, satisfying `InventoryVoucherBridgeService.preparePhysicalStockLine` (`SUM(batchAllocations[].actualQty) == physicalCountedQty`) for shortage (`100 -> 85`), surplus (`100 -> 115`), and zero count (`50 -> 0`). Proven by updated assertions in `Wave4SwingInventorySupplyChainParityTest.gap004_physicalStockDedicatedCanvasLiveVariancePreviewAndZeroCount`.
>   3. **`DEFECT-W4-003` [P1]** (`inventory.models.ts`, `stock-item-workbench.component.ts`, `secondary-master-modal.component.ts`, `MasterDtos.java`, `MastersWorkbenchPanel.java`, `SecondaryMasterModalPanel.java`): Both Web and Swing Stock Item DTOs, full master workbenches, and inline `Ctrl+Enter` modals expose and preserve `nrvUnitPrice`, `AVG_COST_MONTHLY`, and `LOWER_OF_COST_OR_NRV`/`MARK_TO_MARKET` (plus `ensureComboItem` guard in Swing) with zero silent wipe or method reset on alter. Proven by new regression tests in `wave4-inventory-supplychain-parity.spec.ts` and `Wave4SwingInventorySupplyChainParityTest.defect003_stockItemMasterAndSecondaryModalPreserveNrvUnitPriceAvgCostMonthlyAndMarketVal`.
>   4. **`DEFECT-W4-004` [P1]** (`voucher-grid.component.ts:8587-8616`): Extracts `problemCode` across `McProblemError`, `HttpErrorResponse`, and plain error shapes and matches exact server code `MC-INV-ORDER-OVERFULFILLED` (plus fallback substrings) to trigger `overFulfillmentPromptVisible` and resubmit with `allowOverFulfillment: true`. Proven by new `DEFECT-W4-004` test in `wave4-inventory-supplychain-parity.spec.ts`.
>   5. **`DEFECT-W4-005` [P2]** (`InventoryReportingService.java:331-560, 786-796, 930, 990-1000, 1066-1145`): `getBillsPending` populates `goodsPendingRows` via `loadGoodsPendingRows` (both tracked invoices billed ahead of delivery/receipt and order lines with `billed_qty > netDelivered`, deduplicated cleanly); `getInventoryRegisters` and `getStockCategorySummary` return non-null `effectiveToDate`; `getStockCategorySummary` evaluates real `marketRate`/`marketValue` via `valuationService.evaluateMarketUnitRate`. Proven by new `billsPendingGoodsPendingRowsNonNullEffectiveToDateAndCategorySummaryMarketValueWork` test in `Wave4InventoryParityUnitTest`.
> - **Offline Test Suite & Zero-Regression**: **`305 / 305` offline automated tests PASS** (`9` reader + `77` desktop + `85` server offline unit + `134` ui Vitest; **`+33`** vs Wave 3 `272`, **`+78`** vs Wave 2 `227`, **`+115`** vs Wave 1 `190`, **`+158`** vs Wave 0 `147`; **`0` regressions**, **`0` Checkstyle violations** across `reader`, `desktop`, `server`, `qa`, **`0` ESLint errors/warnings**, fresh `moneycraft.war` strictly desktop/Swing-pure, all 4 static hygiene/governance scripts `PASS`, `0` unadmitted keyboard commands/contexts).
> - **Runtime / Live Oracle Suites**: Docker/Colima Dual-PG18 Server ITs, QA Dual-WAR, Playwright E2E, and Windows TallyPrime 7.2 Live Lab (`:9000`) remain truthfully reported as **`NOT RUN`** (Docker/Colima daemon offline; `:9000` unreachable).

---

## 2. Before-vs-After Non-Regression Ledger

| Layer / Check | Wave 0 Baseline | Wave 1 Final | Wave 2 Final | Wave 3 Final | Wave 4 Round 0 | Wave 4 Retry R1 (Final) | Delta vs Wave 3 | Delta vs Wave 0 | Status |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---|
| `moneycraft-reader` unit & golden tests | 9 | 9 | 9 | 9 | 9 / 9 | **9 / 9** | `+0` | `+0` | **PASS** |
| `moneycraft-desktop` Swing JUnit tests | 29 | 47 | 58 | 69 | 76 / 76 | **77 / 77** | `+8` | `+48` | **PASS** |
| `moneycraft-server` offline unit/ArchUnit/crypto tests | 16 | 27 | 44 | 69 | 83 / 83 | **85 / 85** | `+16` | `+69` | **PASS** |
| `ui/` Angular 22 Vitest specs | 93 (15 files) | 107 (16 files) | 116 (17 files) | 125 (18 files) | 132 / 132 (19 files) | **134 / 134** (19 files) | `+9` | `+41` | **PASS** |
| **Combined Offline Automated Tests** | **147** | **190** | **227** | **272** | 300 / 300 | **305 / 305** | **`+33`** | **`+158`** | **PASS** |
| Checkstyle (`reader`, `desktop`, `server`, `qa`) | 0 violations | 0 violations | 0 violations | 0 violations | 0 violations | **0 violations** | `0` | `0` | **PASS** |
| Angular ESLint + Prod Build (`npm run lint && build`) | PASS | PASS | PASS | PASS | PASS | **PASS** (`446.62 kB` initial, `101` lazy chunks) | — | — | **PASS** |
| Fresh `moneycraft.war` desktop/Swing purity | 0 matches | 0 matches | 0 matches | 0 matches | 0 matches | **0 matches** (`319M`, `1,169` entries) | `0` | `0` | **PASS** |
| Manifest / Flyway Backward-Compat / Zero-Licensing | PASS | PASS | PASS | PASS | PASS | **PASS** (`594` / `17` / `507` files) | — | — | **PASS** |
| Cross-Layer Wire-Contract Audit (`server/` ↔ `ui/` ↔ `desktop/` ↔ OpenAPI) | — | PASS | PASS | PASS (R1) | FAIL (2 P0, 2 P1, 1 P2) | **PASS (`0` open defects)** | — | — | **PASS** |
| Dual-PG18 Server ITs / QA Dual-WAR / Playwright / Lab `:9000` | NOT RUN | NOT RUN | NOT RUN | NOT RUN | NOT RUN | **NOT RUN** (Docker & Lab offline) | — | — | **NOT RUN** |

---

## 3. Static Hygiene, Governance & Immutability Verification (Retry Round 1 Re-Run)

| # | Command / Check | Exit Code | Key Output / Evidence | Status |
|---|---|---:|---|---|
| 1 | `python3 tools/verify_manifest.py --self-test` | `0` | `7/7` in-memory confinement & negative self-test checks passed | **PASS** |
| 2 | `python3 tools/verify_manifest.py` | `0` | `594` workspace files scanned — `0` stubs/TODOs, `0` H2/SQLite refs, `0` `float`/`double` money violations | **PASS** |
| 3 | `python3 tools/verify_flyway_backward_compat.py` | `0` | `17` Flyway SQL migration files verified — `0` Expand-and-Contract violations | **PASS** |
| 4 | `python3 tools/check_zero_licensing.py` | `0` | `507` files verified — `0` license keys, seat/company caps, `.lic` parsers, external CDNs, or telemetry | **PASS** |
| 5 | Flyway Immutability: `git diff --name-only HEAD -- server/src/main/resources/db/` | `0` | `0` modified tracked files (`V001..V013` and `authority-migration/*` untouched). Only new `V014__wave4_inventory_physical_stock_views_and_valuation.sql` added. | **PASS** |
| 6 | Clean-Room Boundary: `ls -ld argon_workspace/Source argon_workspace/Archive` | `0` | Both remain `dr-xr-xr-x@` read-only and untouched (`Nov 14 13:03` / `Nov 14 13:07`) | **PASS** |

---

## 4. Offline Build, Checkstyle, Test, QA Compile & Fresh WAR Purity (Retry Round 1)

### 4.1 Sequential Command Execution Results

| # | Command | Exit Code | Duration | Result Summary | Status |
|---|---|---:|---:|---|---|
| 1 | `mvn -B test checkstyle:check -pl reader,desktop` | **`0`** | `31.051 s` | `moneycraft-reader` **`9 / 9 PASS`** (`1.530 s`, `0` Checkstyle violations); `moneycraft-desktop` **`77 / 77 PASS`** (`28.500 s`, `0` Checkstyle violations; `+1` Retry R1 test in `Wave4SwingInventorySupplyChainParityTest` = `8/8`) | **PASS** |
| 2 | `mvn -B test checkstyle:check -pl server -Dtest="ArchUnitModuleBoundaryTest,JcsAndCryptoUnitTest,OutboundConnectorRegistryTest,*UnitTest"` | **`0`** | `8.414 s` | `moneycraft-server` **`85 / 85 PASS`** (`0` failures, `0` errors, `0` skipped, `0` Checkstyle violations; `+2` Retry R1 tests in `Wave4InventoryParityUnitTest` = `16/16`) | **PASS** |
| 3 | `mvn -B package -DskipTests -pl reader,server` + WAR purity grep | **`0`** (pkg) / **`1`** (grep = 0 matches) | `9.482 s` | Fresh Retry R1 `server/target/moneycraft.war` (`319M`, `1,169` archive entries); strict `grep -iE "com/raster/moneycraft/desktop\|javax/swing"` exited `1` (**`0` matches**); broad `grep -iE "desktop\|swing"` exited `1` (**`0` matches**) | **PASS** |
| 4 | `(cd ui && npm run lint && npm test -- --watch=false && npm run build)` | **`0`** | Lint + `6.130 s` bundle / `1.89 s` tests + `4.885 s` build | ESLint `0` errors / `0` warnings; Vitest **`19 / 19` spec files, `134 / 134 PASS`** (`+2` Retry R1 tests in `wave4-inventory-supplychain-parity.spec.ts` = `9/9`); Prod build `446.62 kB` raw (`111.61 kB` transfer), `101` lazy chunks | **PASS** |
| 5 | `mvn -B test-compile checkstyle:check -pl qa` | **`0`** | `4.133 s` | Compiled cleanly; `0` Checkstyle violations | **PASS** |

### 4.2 Per-Class / Per-Spec Test Breakdown (`305 / 305` Offline Tests PASS)

- **`moneycraft-reader` (`9 / 9` — `0` regressions)**:
  - `SectorAndShadowVerificationTest`: 4/4 (`0.072 s`)
  - `Company100000AndParityGoldenReconciliationTest`: 4/4 (`0.107 s`)
  - `ReaderArchitecturalPurityTest`: 1/1 (`0.012 s`)
- **`moneycraft-desktop` (`77 / 77` — `+8` vs Wave 3)**:
  - `Wave4SwingInventorySupplyChainParityTest` *(Wave 4 + Retry R1)*: **8/8** (`1.303 s`, includes `defect003_stockItemMasterAndSecondaryModalPreserveNrvUnitPriceAvgCostMonthlyAndMarketVal` & updated `gap004` `DEFECT-W4-002` batch-qty assertions)
  - `Wave3SwingVouchersAndDayBookParityTest`: 11/11 (`1.308 s`)
  - `Wave2SwingMastersParityTest`: 11/11 (`4.744 s`)
  - `Wave1SwingParityRevisionsTest`: 18/18 (`4.986 s`)
  - `WindowsVsSwingClientFullParityComparisonTest`: 5/5 (`0.253 s`)
  - `Iter110PlatformMenusShortcutsAndPreferencesTest`: 5/5 (`0.098 s`)
  - `DesktopScreenByScreenWorkflowParityProofTest`: 2/2 (`13.28 s`)
  - `Dev003AndKey002DesktopCaptureAndUiTest`: 2/2 (`0.150 s`)
  - `Iter110TlsAndHostNativePkceTest`: 3/3 (`1.505 s`)
  - `Swg002NativePkceAuthAndWarIsolationTest`: 3/3 (`0.156 s`)
  - `Dev002PrintAttemptLedgerRecoveryTest`: 3/3 (`0.014 s`)
  - `Dev001DualPrintEngineTest`: 3/3 (`0.009 s`)
  - `Swg001DesktopApiClientTest`: 3/3 (`0.017 s`)
- **`moneycraft-server` offline suite (`85 / 85` — `+16` vs Wave 3)**:
  - `Wave4InventoryParityUnitTest` *(Wave 4 + Retry R1)*: **16/16** (`0.262 s`, includes non-mocked `StockQuery`/`listOpenOrders` all-5-status-filters test & `billsPendingGoodsPendingRowsNonNullEffectiveToDateAndCategorySummaryMarketValueWork`)
  - `Wave3VoucherEngineParityUnitTest`: 14/14 (`1.076 s`)
  - `Wave3InventoryBridgeParityUnitTest`: 5/5 (`0.009 s`)
  - `Wave3GstTaxSideAndOpenApiUnitTest`: 5/5 (`0.087 s`)
  - `Wave2AccountingMastersParityUnitTest`: 7/7 (`0.182 s`)
  - `Wave2InventoryMastersParityUnitTest`: 6/6 (`0.058 s`)
  - `Wave2StatutoryMastersParityUnitTest`: 4/4 (`0.144 s`)
  - `ArchUnitModuleBoundaryTest`: 9/9 (`1.246 s`)
  - `JcsAndCryptoUnitTest`: 5/5 (`0.380 s`)
  - `UiPreferencesParityUnitTest`: 4/4 (`0.045 s`)
  - `CompanyProfileAndF12ParityUnitTest`: 4/4 (`0.063 s`)
  - `SmartFindCanonicalRoutesUnitTest`: 2/2 (`0.025 s`)
  - `NativeOAuthContextPathUnitTest`: 2/2 (`0.055 s`)
  - `OutboundConnectorRegistryTest`: 2/2 (`0.002 s`)
- **`ui/` Angular 22 Vitest (`134 / 134` across `19` spec files — `+9` vs Wave 3)**:
  - `src/app/wave4-inventory-supplychain-parity.spec.ts` *(Wave 4 + Retry R1)*: **9/9** (`481 ms`, includes `DEFECT-W4-003` & `DEFECT-W4-004` specs)
  - `src/app/wave3-vouchers-daybook-parity.spec.ts`: 9/9
  - `src/app/wave2-masters-parity.spec.ts`: 9/9 (`427 ms`)
  - `src/app/wave1-parity-revisions.spec.ts`: 14/14 (`395 ms`)
  - All 15 pre-existing Wave 0 spec files: `93 / 93 PASS` (`0` regressions)

---

## 5. Runtime Environment & Live Oracle Availability (`QUAL-005` Honest Reporting)

| Runtime / Oracle Dependency | Probe Command | Exact Result | Gate Status |
|---|---|---|---|
| Docker / Colima Daemon (Dual-PG18 `:55480`/`:55481`, Tomcat 11 / WildFly 42 Dual-WAR, Playwright E2E) | `docker info >/dev/null 2>&1` | Exit `1` (Colima Docker socket missing) | **`NOT RUN`** |
| Windows TallyPrime 7.2 Live Lab (`:9000`) | `curl -sS --max-time 3 -o /dev/null -w "HTTP_CODE=%{http_code} TIME=%{time_total}s\n" http://172.17.3.173:9000` | Exit `7` (`HTTP_CODE=000 TIME=0.049043s`) | **`NOT RUN`** |

---

## 6. Cross-Layer Wire-Contract Audit & Defect Closure Ledger

### 6.1 Round 0 Defect Closure Audit (All 5 Closed in Retry Round 1)

| Defect ID | Sev | Round 0 Finding | Retry Round 1 Production Verification & Regression Proof | Status |
|---|---|---|---|---|
| **`DEFECT-W4-001`** | **P0** | `ValuationService.listOpenOrders` rejected `OPEN`/`OVERDUE`/`PRECLOSED`/`FULFILLED` with `422`, breaking `TallyLevel3ReportingService.getStockQuery`, Swing Open Order Picker & Order Outstandings, Web 3 filters, and OpenAPI `moneycraft-v1.yaml`. | Verified `ValuationService.normalizeOrderStatusFilter` (`:1063-1081`) + SQL predicates (`:1151-1162`) + post-filters (`:1205-1215`) + `appendStandaloneUnbilledTrackingNotes(..., "OVERDUE".equals(statusFilter), ...)` (`:1259-1270`) accept and accurately execute `OPEN`/`OPEN_ONLY`, `ALL`, `OVERDUE`, `PRECLOSED`/`PRECLOSED_ONLY`, `FULFILLED`. Proven by non-mocked `ValuationService` spy test inside `Wave4InventoryParityUnitTest` (`:1550-1587`) invoking real `TallyLevel3ReportingService.getStockQuery`. | **CLOSED / VERIFIED** |
| **`DEFECT-W4-002`** | **P0** | Swing `VoucherEntryPanel.buildPhysicalStockLines` sent `absVariance` in `batchAllocations[0].actualQty` and `actualQty`, causing `422 MC-INV-BATCH-QTY-MISMATCH` against `InventoryVoucherBridgeService` (`SUM(batchAllocations[].actualQty) == physicalCountedQty`). | Verified `VoucherEntryPanel.java:2927-2959` passes `physicalCount` in `batchAllocations[0].actualQty`, `batchAllocations[0].billedQty`, line `actualQty`, line `billedQty`, and `physicalCountedQty`. Proven by `Wave4SwingInventorySupplyChainParityTest.gap004_physicalStockDedicatedCanvasLiveVariancePreviewAndZeroCount` (`:405-435`) across shortage (`85.000`), zero count (`0.000`), and surplus (`115.000`). | **CLOSED / VERIFIED** |
| **`DEFECT-W4-003`** | **P1** | Web & Swing Stock Item DTOs/forms omitted `nrvUnitPrice` (silently wiping `nrv_unit_price` to `NULL` on alter), Swing omitted `AVG_COST_MONTHLY` (silently resetting to `AVG_COST`), and both omitted `LOWER_OF_COST_OR_NRV`/`MARK_TO_MARKET` on Stock Item market valuation selectors. | Verified `nrvUnitPrice` across Web (`inventory.models.ts:319, 359`, `stock-item-workbench.component.ts:494-502, 2038, 2128`, `secondary-master-modal.component.ts:2120`) and Swing (`MasterDtos.java:487, 551-620`, `MastersWorkbenchPanel.java:358-365, 882, 2022-2031, 2688-2735`, `SecondaryMasterModalPanel.java:1000, 1346`), plus `AVG_COST_MONTHLY` & `LOWER_OF_COST_OR_NRV`/`MARK_TO_MARKET` options and `ensureComboItem` guard. Proven by new specs in `wave4-inventory-supplychain-parity.spec.ts:1545-1693` and `Wave4SwingInventorySupplyChainParityTest:794-857`. | **CLOSED / VERIFIED** |
| **`DEFECT-W4-004`** | **P1** | Web `voucher-grid.component.ts:8583` checked `MC-INV-ORDER-OVER-FULFILLMENT` / `over-fulfill` instead of server's exact `MC-INV-ORDER-OVERFULFILLED`. | Verified `voucher-grid.component.ts:8587-8616` extracts `problemCode` across `McProblemError`, `HttpErrorResponse`, and plain objects and checks `problemCode === 'MC-INV-ORDER-OVERFULFILLED'` (+ fallback substrings). Proven by new `DEFECT-W4-004` spec in `wave4-inventory-supplychain-parity.spec.ts:1698-1790`. | **CLOSED / VERIFIED** |
| **`DEFECT-W4-005`** | **P2** | `InventoryReportingService` hardcoded `goodsPendingRows = List.of()`, returned nullable `rawToDate` on `getInventoryRegisters` & `getStockCategorySummary`, and hardcoded `marketRate`/`marketValue = "0.00"` on `getStockCategorySummary`. | Verified `InventoryReportingService.loadGoodsPendingRows` (`:331-565`) queries tracked invoices billed ahead of delivery/receipt + order lines with `billed_qty > netDelivered` (deduplicated via `seenTrackingKeys`); `getInventoryRegisters` (`:786-796, 930`) & `getStockCategorySummary` (`:990-1000, 1136`) return non-null `effectiveToDate`; `getStockCategorySummary` (`:1066-1100`) evaluates live `marketRate`/`marketValue` via `valuationService.evaluateMarketUnitRate`. Proven by `Wave4InventoryParityUnitTest.billsPendingGoodsPendingRowsNonNullEffectiveToDateAndCategorySummaryMarketValueWork` (`:1595-1694`). | **CLOSED / VERIFIED** |

### 6.2 Verified Clean Cross-Layer Wire Contracts (`server/` ↔ `ui/` ↔ `desktop/` ↔ `moneycraft-v1.yaml`)

| Contract Area | Server (`server/` + `moneycraft-v1.yaml`) | Web (`ui/`) | Swing (`desktop/`) | Final Verdict |
|---|---|---|---|---|
| `POST /vouchers/physical-stock-preview` | Exact match (`InventorySupplyChainController:95`, `InventoryReportingService:62`) | Exact match (`inventory.service.ts:543`, `voucher-grid.component.ts:7007`) | Exact match (`DesktopApiClient:2630`, `MoneyCraftDesktopFrame:5740`) | **PASS** |
| `POST /vouchers` (`PHYSICAL_STOCK` save) | `InventoryVoucherBridgeService:1195-1360` (`SUM(batchAllocations[].actualQty) == physicalCountedQty`) | Exact match (`voucher-grid.component.ts:7773-7792`) | Exact match (`VoucherEntryPanel:2927-2959`; `DEFECT-W4-002` closed) | **PASS** |
| `POST /orders/{orderAllocationId}/preclose` (`If-Match`, `ETag`, `Idempotency-Key`) | Exact match (`OrderPrecloseService`, `IdempotencyFilter`, `ETag: "vN"`) | Exact match (`inventory.service.ts:608-625`, `If-Match: "vN"`, `idempotencyInterceptor`) | Exact match (`DesktopApiClient:2611-2628`, `MoneyCraftDesktopFrame:5639`, JCS `Idempotency-Key`) | **PASS** |
| `GET /orders/open` (`orderType`, `partyLedgerId`, `statusFilter`, `stockGroupId`, `stockItemId`, `asOfDate`) | Exact match (`ValuationService:1063-1270` supports `OPEN`/`OPEN_ONLY`, `ALL`, `OVERDUE`, `PRECLOSED`/`PRECLOSED_ONLY`, `FULFILLED`; `DEFECT-W4-001` closed) | Exact match (`inventory.service.ts:560`, `stock-summary.component.ts:3916`) | Exact match (`DesktopApiClient:2574`, `MoneyCraftDesktopFrame:5567`, `ReportsWorkbenchPanel:2120`) | **PASS** |
| `GET /reports/bills-pending` | Exact match (`rows` + `goodsPendingRows` populated via `loadGoodsPendingRows`; `DEFECT-W4-005` closed) | Exact match (`inventory.service.ts:627`) | Exact match (`DesktopApiClient:3152`, `InventoryReportRenderer:719`) | **PASS** |
| `GET /reports/stock-summary` | Exact match (`fromDate`, `toDate`, `stockGroupId`, `valuationMethodOverride`, `includeOptional`, `includeZero`, `showProfit`, `groupBy`; COGS/GP/GP%/NRV/Market) | Exact match (`inventory.service.ts:650`, `stock-summary.component.ts:3853`) | Exact match (`DesktopApiClient:2992`, `ReportsWorkbenchPanel:2150`, Golden Vector B verified) | **PASS** |
| `GET /reports/stock-item-monthly` | Exact match (`stockItemId`, `fromDate`, `toDate`, `godownId`, `valuationMethod`/`valuationMethodOverride`, `includeOptional`) | Exact match (`inventory.service.ts:691`) | Exact match (`DesktopApiClient:3031`) | **PASS** |
| `GET /reports/godown-summary` | Exact match (`godownId`, `fromDate`, `asOfDate`/`toDate`; hierarchical `godowns[]` + `rows[]`) | Exact match (`inventory.service.ts:719`) | Exact match (`DesktopApiClient:3065`) | **PASS** |
| `GET /reports/movement-analysis` | Exact match (`stockItemId` optional, `groupBy=ITEM\|STOCK_GROUP\|PARTY\|TRANSFER`, `stockGroupId`, `partyLedgerId`, `fromDate`, `toDate`) | Exact match (`inventory.service.ts:745`) | Exact match (`DesktopApiClient:3090`, `ReportsWorkbenchPanel:2031`) | **PASS** |
| `GET /reports/batch-ageing` | Exact match (`stockItemId`, `asOfDate`, `expiryThresholdDays`/`expiringWithinDays`; `EXPIRED`/`EXPIRING_SOON`/`FRESH`/`NO_EXPIRY`) | Exact match (`inventory.service.ts:772`) | Exact match (`DesktopApiClient:3127`, `ReportsWorkbenchPanel:2104`) | **PASS** |
| `GET /reports/inventory-registers` | Exact match (`type`/`registerType`, non-null `effectiveToDate`; `DEFECT-W4-005` closed) | Exact match (`inventory.service.ts:795`) | Exact match (`DesktopApiClient:3177`, `ReportsWorkbenchPanel:2095`) | **PASS** |
| `GET /reports/stock-category-summary` | Exact match (non-null `effectiveToDate`, live `marketRate`/`marketValue`; `DEFECT-W4-005` closed) | Exact match (`inventory.service.ts:812`) | Exact match (`DesktopApiClient:3202`, `ReportsWorkbenchPanel:2269`) | **PASS** |
| `GET /reports/bom-cost-estimation` | Exact match (`bomId`, `stockItemId`, `stockGroupId`, `quantity`, `asOfDate`) | Exact match (`inventory.service.ts:837`) | Exact match (`DesktopApiClient:3231`, `ReportsWorkbenchPanel:2281`) | **PASS** |
| `GET /reports/stock-query` | Exact match (`TallyLevel3ReportingService:1243-1248` passes `"OPEN"` now accepted by `ValuationService`; `DEFECT-W4-001` closed) | Exact match (`reports.service.ts:917-1122`, `Alt+S` `stockItemId` forwarding verified) | Exact match (`SupplyChainDtos.StockQuery360ReportDto`, `InventoryReportRenderer:1131`) | **PASS** |
| `POST /vouchers/manufacturing-preview` | Exact match (`finishedQty`/`manufacturedQty`, `godownId`/`targetGodownId`, `additionalCosts`, `coProductsAndScrap`, `additionalCostLines`) | Exact match (`inventory.service.ts:530`, `voucher-grid.component.ts:6732-6860`) | Exact match (`DesktopApiClient:2662`, `VoucherEntryPanel:1809-1922`, `MoneyCraftDesktopFrame:5706`) | **PASS** |
| `UpsertVoucherRequest` & `VoucherInventoryLineDto` Wave 4 Fields | Exact match (`bomId`, `manufacturingAdditionalCosts`, `persistedView`, `physicalCountedQty`, `dueOnDate`, `allowOverFulfillment`, `bookQtyBefore`, `varianceQty`) | Exact match (`vouchers.models.ts`; `MC-INV-ORDER-OVERFULFILLED` prompt closed via `DEFECT-W4-004`) | Exact match (`UpsertVoucherCommand`, `VoucherInventoryLineDto`; Physical Stock batch qty closed via `DEFECT-W4-002`) | **PASS** |
| `UpsertStockItemRequest` & `StockItemDto` (`costingMethod`, `marketValuationMethod`, `nrvUnitPrice`) | Exact match (`InventoryMasterDtos`, `InventoryMasterService`, `V014`, OpenAPI) | Exact match (`inventory.models.ts`, `stock-item-workbench.component.ts`, `secondary-master-modal.component.ts`; `DEFECT-W4-003` closed) | Exact match (`MasterDtos`, `MastersWorkbenchPanel`, `SecondaryMasterModalPanel`; `DEFECT-W4-003` closed) | **PASS** |
| Keyboard Allowlist Parity (`UiPreferencesService` ↔ Web ↔ Swing) | `37` contexts / `159` commands admitted (`UiPreferencesService.java`) | `0` unadmitted registry IDs (`84`) / modal contexts (`30`) | `0` unadmitted registry commands (`114`) / modal contexts (`24`) / modal commands (`31`); all 17 Wave 4 commands bound | **PASS** |

---

## 7. Complete 23-Gap Wave 4 Final Audit Matrix (`PARITY_GAP_MATRIX.md`)

| Gap ID | Summary | Verification Evidence | Final Status |
|---|---|---|---|
| `GAP-W4-SRV-001` | Physical Stock (`Ctrl+F7`) actual count, count `0`, variance preview & valuation | `V014`, `InventoryReportingService:62`, `InventoryVoucherBridgeService:1195`, `ValuationService`, `Wave4InventoryParityUnitTest` | **PASS** |
| `GAP-W4-SRV-002` | O2C/P2P Order Pre-Close, scoping, over-fulfill guard, `dueOnDate`, `Bills Pending` (both sections), `REJECTIONS_OUT` | `DEFECT-W4-001` & `DEFECT-W4-005` closed; `OrderPrecloseService`, `ValuationService:1063-1270`, `InventoryReportingService:182-565`, `Wave4InventoryParityUnitTest` | **PASS** |
| `GAP-W4-SRV-003` | Mid-period negative stock `pendingShortageQty`, same-day INWARD-before-OUTWARD, Annual `FIFO` vs `FIFO_PERPETUAL`, Golden Vector B | `ValuationService:2335-2474`, `Wave4InventoryParityUnitTest` (`1340.00` FIFO / `1143.04` AVG exact `₹ 0.00` diff) | **PASS** |
| `GAP-W4-SRV-004` | `STOCK_JOURNAL`/`MANUFACTURING_JOURNAL` views, `bomId`, `manufacturingAdditionalCosts`, storage guard, `<=100%` BOM alloc, transfer cost delta | `V014`, `VoucherService`, `InventoryVoucherBridgeService:2221`, `ValuationService:1477-1620, 2415-2490` | **PASS** |
| `GAP-W4-SRV-005` | `AVG_COST_MONTHLY`, aliases, Market/NRV (`LOWER_OF_COST_OR_NRV`/`MARK_TO_MARKET`), negative closing stock costing | `V014`, `InventoryMasterService`, `ValuationService:1945-2250`, `Wave4InventoryParityUnitTest`; client forms closed via `DEFECT-W4-003` | **PASS** |
| `GAP-W4-SRV-006` | `Stock Summary` COGS / GP / GP %, `includeOptional`/`includeZero`, `stock-item-monthly` (`F6`) | `InventorySupplyChainController:132-184`, `ValuationService:347-465`, `InventoryReportingService:570-750` | **PASS** |
| `GAP-W4-SRV-007` | Inventory Registers, optional `stockItemId` Multi-Pivot Movement Analysis, Stock Category Summary, BOM Cost Estimation, Batch Ageing buckets, Hierarchical Godown | `DEFECT-W4-005` closed; `InventoryReportingService:770-1280`, `ValuationService`, `Wave4InventoryParityUnitTest` | **PASS** |
| `GAP-W4-SRV-008` | 360° Stock Query Pending Orders, ATP & Same-Category Alternatives | `DEFECT-W4-001` closed; `TallyLevel3ReportingService:1165-1360`, non-mocked `ValuationService` spy test in `Wave4InventoryParityUnitTest:1550-1587` | **PASS** |
| `GAP-W4-SRV-009` | OpenAPI `moneycraft-v1.yaml` Wave 4 paths & typed schemas | `DEFECT-W4-001` closed; all 14 paths & schemas verified (`0` dangling `$ref`s), `statusFilter` enum aligned | **PASS** |
| `GAP-W4-WEB-001` | Web O2C/P2P Tracking, Order No., Due On, Debit Note `linkedInwardAllocationId`, keyboard Open Order Picker, `Alt+W` Pre-Close | `DEFECT-W4-004` closed; `voucher-grid.component.ts:7050-7290, 8587-8616`, `wave4-inventory-supplychain-parity.spec.ts` | **PASS** |
| `GAP-W4-WEB-002` | Web BOM Manufacturing Co-Products/Scrap, Additional Costs, `MANUFACTURING_JOURNAL` reload | `voucher-grid.component.ts:6732-6860, 8041-8086`, `wave4-inventory-supplychain-parity.spec.ts` | **PASS** |
| `GAP-W4-WEB-003` | Web Physical Stock (`Ctrl+F7`) dedicated variance canvas & zero count | `voucher-grid.component.ts:1082, 6869-7048, 7742-7797`, `wave4-inventory-supplychain-parity.spec.ts` | **PASS** |
| `GAP-W4-WEB-004` | Web Gateway `D -> I` / `D -> E` routes, `app.routes.ts`, `ErpShellComponent` overlays, `DayBook` `?category=`, `StockSummary` query params | `gateway.component.ts:345-369`, `app.routes.ts:193-275`, `erp-shell.component.ts:642-780`, `day-book.component.ts:1375` | **PASS** |
| `GAP-W4-WEB-005` | Web Stock Summary `F4`–`F8`, `Alt+C/A/N/D`, `Alt+R/U/Ctrl+U`, `Space`, `Alt+S`, `Alt+W`, `Ctrl+J`, `Ctrl+B`, 4-level drill-down, Batch buckets | `DEFECT-W4-001` & `DEFECT-W4-003` closed; `stock-summary.component.ts`, `stock-item-workbench.component.ts`, `secondary-master-modal.component.ts`, `wave4-inventory-supplychain-parity.spec.ts` (9/9) | **PASS** |
| `GAP-W4-WEB-006` | Web 360° Stock Query full payload, `Alt+S` `stockItemId` forwarding, `F4` switcher | `DEFECT-W4-001` closed; `reports.service.ts:917-1122`, `account-books-and-exceptions.component.ts:226-780`, `erp-shell.component.ts:894` | **PASS** |
| `GAP-W4-WEB-007` | Web non-storage parent godown filter | `godown-batch-popover.component.ts:100, 509`, `voucher-grid.component.ts:756, 1157, 5038` | **PASS** |
| `GAP-W4-SWG-001` | Swing all 14 inventory report renderers & removal of bogus 1-row stubs | `DEFECT-W4-001` closed; `ReportsWorkbenchPanel.java:2026-2302`, `InventoryReportRenderer.java`, `Wave4SwingInventorySupplyChainParityTest` (8/8) | **PASS** |
| `GAP-W4-SWG-002` | Swing O2C/P2P Tracking/Order/DueOn/linkedInwardAllocationId & `Alt+Shift+O` Open Order Picker | `DEFECT-W4-001` closed; `VoucherEntryPanel.java:1396-1408, 1646-1696`, `OpenOrderPickerDialog.java`, `MoneyCraftDesktopFrame.java:5550-5616` | **PASS** |
| `GAP-W4-SWG-003` | Swing BOM Manufacturing live `previewManufacturingBomTyped`, Co-Products, Additional Costs, `MANUFACTURING_JOURNAL` | `VoucherEntryPanel.java:1809-1950, 2340-2399`, `MoneyCraftDesktopFrame:5689-5717`, `Wave4SwingInventorySupplyChainParityTest` | **PASS** |
| `GAP-W4-SWG-004` | Swing Physical Stock (`Ctrl+F7`) dedicated canvas & zero count | `DEFECT-W4-002` closed; `VoucherEntryPanel.java:2900-2961`, `Wave4SwingInventorySupplyChainParityTest:368-435` | **PASS** |
| `GAP-W4-SWG-005` | Swing 4-level drill-down, `F4`–`F8`, `Alt+F1`, `Alt+C/A/N/D`, `Alt+R/U/Ctrl+U`, `Space`, `Alt+S`, `Alt+W`, `Ctrl+B` Basis modal | `DEFECT-W4-001` & `DEFECT-W4-003` closed; `ReportsWorkbenchPanel`, `ReportBasisOfValuesDialog`, `MastersWorkbenchPanel`, `SecondaryMasterModalPanel`, `Wave4SwingInventorySupplyChainParityTest` | **PASS** |
| `GAP-W4-SWG-006` | Swing `DesktopApiClient` all Wave 4 typed endpoints & query params | `DesktopApiClient.java:2574-2676, 2992-3262`, `SupplyChainDtos.java`, `MasterDtos.java` (`nrvUnitPrice`), `Wave4SwingInventorySupplyChainParityTest` | **PASS** |
| `GAP-W4-SWG-007` | Swing `DesktopCommandRegistry` shortcuts (`Alt+C`, Wave 4 commands) & `GodownBatchAllocationDialog` storage filter | `DesktopCommandRegistry.java:91-104, 1077-1183`, `MoneyCraftDesktopFrame:7412-7435, 7783-7825`, `GodownBatchAllocationDialog:96, 367` (`0` unadmitted IDs) | **PASS** |

---

## 8. Sign-Off Summary

- **Wave 4 Status**: **PASS (Retry Round 1 Complete — Ready for Wave 4 Commit & Wave 5 Transition)**
- **Open Defects**: **0** (`0` P0, `0` P1, `0` P2; all 5 Round 0 defects `DEFECT-W4-001`..`005` independently closed & verified)
- **Offline Tests**: **`305 / 305` PASS** (`9` reader + `77` desktop + `85` server offline unit + `134` ui Vitest; **`+33`** vs Wave 3 `272`, **`+78`** vs Wave 2 `227`, **`+115`** vs Wave 1 `190`, **`+158`** vs Wave 0 `147`, **`0` regressions**)
- **Deferred Runtime Gates (Honest `NOT RUN`)**: Execute Dual-PG18 Server ITs, Tomcat 11 / WildFly 42 Dual-WAR qualification, Playwright mouseless E2E, and Windows TallyPrime 7.2 live `:9000` oracle reconciliation once Docker/Colima and the Windows Lab are online.
