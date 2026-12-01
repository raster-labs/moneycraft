# MoneyCraft Wave 0 Baseline Lock & Full-Application Health Audit

- **Captured At**: `2026-12-01T11:32:00Z` (`2026-12-01 17:02 IST`)
- **Repository**: `/Users/pushparaj/projects/Money_Craft/moneycraft-target`
- **Branch**: `feat/complete-workflow-parity`
- **HEAD Commit**: `61b4084794c42deb8c7360891aec6bbc242f0ea8` (`61b4084`)
- **Working Tree State Before Audit**: Clean (`git status --short` empty)
- **Audit Mode**: Strictly read-only on application source, test, and config files (`QUAL-005` honest reporting)

---

## 1. Executive Summary & Non-Regression Lock Table

| Gate / Module | Status | Exit Code | Exact Counts (Run / Pass / Fail / Error / Skip) | Notes |
| --- | --- | ---: | --- | --- |
| `verify_manifest.py --self-test` | **PASS** | `0` | 7 / 7 / 0 / 0 / 0 | All 7 in-memory confinement checks passed |
| `verify_manifest.py` | **PASS** | `0` | 533 files scanned (0 violations) | 0 stubs, 0 H2/SQLite refs, 0 `float`/`double` violations |
| `verify_flyway_backward_compat.py` | **PASS** | `0` | 13 SQL migrations verified (0 violations) | 0 Expand-and-Contract violations |
| `check_zero_licensing.py` | **PASS** | `0` | 482 files verified (0 violations) | 0 license keys, 0 caps, 0 `.lic` parsers, 0 external CDNs, 0 telemetry |
| Maven `reader` (`mvn -B test -pl reader,desktop`) | **PASS** | `0` | **9 / 9 / 0 / 0 / 0** (3 classes) | Checkstyle: 0 violations |
| Maven `desktop` (`mvn -B test -pl reader,desktop`) | **PASS** | `0` | **29 / 29 / 0 / 0 / 0** (9 classes) | Checkstyle: 0 violations; Swing parity suites passed |
| Maven `server` (`mvn -B test -pl server`) | **FAIL** | `1` | **78 / 16 / 0 / 62 / 0** (16 classes) | Checkstyle 0 violations; 3 pure unit/ArchUnit classes **PASS** (16/16); 13 Dual-PG18 Testcontainers classes **ERROR** (62/62) because Docker daemon is not running |
| Angular 22 `ui` — `npm run lint` | **PASS** | `0` | 0 errors / 0 warnings | `eslint src` clean |
| Angular 22 `ui` — `npm test -- --watch=false` | **PASS** | `0` | **93 / 93 / 0 / 0 / 0** (15 test files) | Vitest 5.1.0 via `ng test --watch=false` |
| Angular 22 `ui` — `npm run build` | **PASS** | `0` | Initial `426.24 kB` (`107.41 kB` transfer), 99 lazy chunks | Output: `ui/dist/moneycraft-ui` |
| Existing `server/target/moneycraft.war` Purity | **PASS** | `0` (`jar tf`) / `1` (`grep` 0 matches) | 1,120 WAR entries scanned, 0 matches | Existing WAR (`319M`, `Nov 14 05:30`) has 0 `com/raster/moneycraft/desktop` or `javax/swing` entries |
| Docker Daemon / Containers (`docker info`, `docker ps`) | **FAIL (OFFLINE)** | `1` | 0 reachable containers | `colima` context active, socket `/Users/pushparaj/.colima/default/docker.sock` missing |
| Live Windows TallyPrime Lab (`http://172.17.3.173:9000`) | **FAIL (UNREACHABLE)** | `7` | HTTP `000` (`0.067s`) | Connection refused / unable to connect within 3s timeout |
| `qa` Dual-WAR & Live Playwright E2E (`qa/`) | **NOT RUN** | N/A | 0 / 0 / 0 / 0 / 0 (5 IT/E2E classes) | Blocked on Docker daemon & live stack; outside Wave 0 read-only scope |

### Baseline Non-Regression Floor (Offline-Executable Gates)
Any revision wave MUST preserve or exceed every currently passing baseline count (0 regressions allowed):
- Static hygiene & governance gates: **4 / 4 PASS**
- `reader` unit tests: **9 / 9 PASS** (0 failures, 0 errors, 0 skipped)
- `desktop` Swing & parity unit tests: **29 / 29 PASS** (0 failures, 0 errors, 0 skipped)
- `server` non-Docker unit & ArchUnit tests: **16 / 16 PASS** (0 failures, 0 errors, 0 skipped) — and **78 / 78 PASS** once Docker/Colima is started for Dual-PG18 Testcontainers
- `ui` lint, Vitest, and production build: **lint PASS**, **93 / 93 tests PASS** across **15 / 15 spec files**, **build PASS**
- `server/target/moneycraft.war` purity: **0 desktop/Swing classes or JARs**

---

## 2. Static Hygiene & Governance Checks

Executed from `/Users/pushparaj/projects/Money_Craft/moneycraft-target`:

### 2.1 `python3 tools/verify_manifest.py --self-test`
- **Status**: `PASS`
- **Exit Code**: `0`
- **Output**:
  ```text
  [PASS] verify_manifest.py --self-test passed all 7 in-memory confinement checks (valid, traversal, duplicate, conflicting-action, wrong-hash, generated-output-as-source, root-symlinks).
  ```

### 2.2 `python3 tools/verify_manifest.py`
- **Status**: `PASS`
- **Exit Code**: `0`
- **Output**:
  ```text
  [PASS] verify_manifest.py scanned 533 files — 0 stubs, 0 H2/SQLite refs, 0 float/double violations.
  ```

### 2.3 `python3 tools/verify_flyway_backward_compat.py`
- **Status**: `PASS`
- **Exit Code**: `0`
- **Output**:
  ```text
  [PASS] verify_flyway_backward_compat.py verified 13 Flyway SQL migration file(s) — 0 Expand-and-Contract violations.
  ```

### 2.4 `python3 tools/check_zero_licensing.py`
- **Status**: `PASS`
- **Exit Code**: `0`
- **Output**:
  ```text
  [PASS] AT-GEN-003 check_zero_licensing.py verified 482 files — 0 license keys, 0 seat/voucher caps, 0 .lic parsers, 0 external CDNs, 0 telemetry beacons.
  ```

---

## 3. Baseline Module Builds & Unit/Integration Tests

> **Toolchain Note**: Default shell `PATH` has no `JAVA_HOME` configured (`/usr/bin/java` fails with `Unable to locate a Java Runtime`). Homebrew OpenJDK 25 (`25.0.5.0.3`) is installed at `/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home` and was explicitly exported for all Maven and `jar` commands below.
>
> - **Java**: OpenJDK `25.0.5.0.3` (Homebrew, aarch64)
> - **Maven**: Apache Maven `3.10.0`
> - **Node / npm**: `v24.18.1` / `11.16.0`
> - **Python**: `3.15.2`

### 3.1 Maven `reader` & `desktop` Unit Tests
- **Command**:
  ```bash
  export JAVA_HOME=/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home
  export PATH="$JAVA_HOME/bin:$PATH"
  mvn -B test -pl reader,desktop
  ```
- **Status**: `PASS`
- **Exit Code**: `0`
- **Combined Counts**: `Tests run: 38, Passed: 38, Failures: 0, Errors: 0, Skipped: 0` (Total reactor time: `20.843 s`)

#### Module `moneycraft-reader` (`9 / 9 PASS`, Checkstyle `0` violations)
| Test Class | Run | Pass | Fail | Error | Skip | Time |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `com.raster.moneycraft.reader.SectorAndShadowVerificationTest` | 4 | 4 | 0 | 0 | 0 | `0.081 s` |
| `com.raster.moneycraft.reader.Company100000AndParityGoldenReconciliationTest` | 4 | 4 | 0 | 0 | 0 | `0.126 s` |
| `com.raster.moneycraft.reader.ReaderArchitecturalPurityTest` | 1 | 1 | 0 | 0 | 0 | `0.018 s` |
| **Subtotal (`reader`)** | **9** | **9** | **0** | **0** | **0** | **`2.521 s`** |

#### Module `moneycraft-desktop` (`29 / 29 PASS`, Checkstyle `0` violations)
| Test Class | Run | Pass | Fail | Error | Skip | Time |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `com.raster.moneycraft.desktop.ui.Dev003AndKey002DesktopCaptureAndUiTest` | 2 | 2 | 0 | 0 | 0 | `0.746 s` |
| `com.raster.moneycraft.desktop.ui.Iter110PlatformMenusShortcutsAndPreferencesTest` | 5 | 5 | 0 | 0 | 0 | `0.264 s` |
| `com.raster.moneycraft.desktop.ui.WindowsVsSwingClientFullParityComparisonTest` | 5 | 5 | 0 | 0 | 0 | `0.314 s` |
| `com.raster.moneycraft.desktop.ui.DesktopScreenByScreenWorkflowParityProofTest` | 2 | 2 | 0 | 0 | 0 | `12.82 s` |
| `com.raster.moneycraft.desktop.security.Iter110TlsAndHostNativePkceTest` | 3 | 3 | 0 | 0 | 0 | `2.353 s` |
| `com.raster.moneycraft.desktop.auth.Swg002NativePkceAuthAndWarIsolationTest` | 3 | 3 | 0 | 0 | 0 | `0.220 s` |
| `com.raster.moneycraft.desktop.device.Dev002PrintAttemptLedgerRecoveryTest` | 3 | 3 | 0 | 0 | 0 | `0.024 s` |
| `com.raster.moneycraft.desktop.device.Dev001DualPrintEngineTest` | 3 | 3 | 0 | 0 | 0 | `0.013 s` |
| `com.raster.moneycraft.desktop.client.Swg001DesktopApiClientTest` | 3 | 3 | 0 | 0 | 0 | `0.029 s` |
| **Subtotal (`desktop`)** | **29** | **29** | **0** | **0** | **0** | **`17.432 s`** |

---

### 3.2 Maven `server` Tests
- **Command**:
  ```bash
  export JAVA_HOME=/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home
  export PATH="$JAVA_HOME/bin:$PATH"
  mvn -B test -pl server
  ```
- **Status**: `FAIL` (Environment-blocked: Docker daemon / Testcontainers unavailable)
- **Exit Code**: `1`
- **Checkstyle & Compile**: Checkstyle `0` violations; `compile` & `testCompile` succeeded.
- **Surefire Counts**: `Tests run: 78, Passed: 16, Failures: 0, Errors: 62, Skipped: 0` (Total time: `8.957 s`)
- **Root Cause Analysis**: Docker is NOT running on this host (see Section 4). All **13** `DualPostgres18TestcontainersSupport`-backed integration test classes (`62` tests) failed immediately during static initialization / `ApplicationContext` startup with:
  ```text
  java.lang.IllegalStateException: Could not find a valid Docker environment. Please see logs and check configuration
  ```
  (cascading into `NoClassDefFoundError: Could not initialize class com.raster.moneycraft.foundation.DualPostgres18TestcontainersSupport` and Spring `ApplicationContext failure threshold (1) exceeded` on subsequent methods in the same class). All **3** pure unit / ArchUnit test classes (`16` tests) that do not require Docker passed `100%`.

#### Passed `server` Test Classes (`3` classes — `16 / 16 PASS`)
| Test Class | Run | Pass | Fail | Error | Skip | Time |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `com.raster.moneycraft.architecture.ArchUnitModuleBoundaryTest` | 9 | 9 | 0 | 0 | 0 | `1.522 s` |
| `com.raster.moneycraft.foundation.crypto.JcsAndCryptoUnitTest` | 5 | 5 | 0 | 0 | 0 | `0.508 s` |
| `com.raster.moneycraft.ops.connector.OutboundConnectorRegistryTest` | 2 | 2 | 0 | 0 | 0 | `0.003 s` |
| **Subtotal (No-Docker Unit/Arch)** | **16** | **16** | **0** | **0** | **0** | — |

#### Errored `server` Test Classes (`13` classes — `62 / 62 ERROR`, all Docker/Testcontainers-blocked)
| Test Class | Run | Pass | Fail | Error | Skip | Root Cause |
| --- | ---: | ---: | ---: | ---: | ---: | --- |
| `com.raster.moneycraft.accounting.AccountingMastersAndCoaTest` | 5 | 0 | 0 | 5 | 0 | Docker/Testcontainers unavailable (`DualPostgres18TestcontainersSupport`) |
| `com.raster.moneycraft.accounting.VoucherConcurrencyAndIdempotencyTest` | 3 | 0 | 0 | 3 | 0 | Docker/Testcontainers unavailable (`DualPostgres18TestcontainersSupport`) |
| `com.raster.moneycraft.accounting.VoucherPostingAndInvariantsTest` | 5 | 0 | 0 | 5 | 0 | Docker/Testcontainers unavailable (`DualPostgres18TestcontainersSupport`) |
| `com.raster.moneycraft.extension.IncrementXExtensionTdlAndSpreadsheetTest` | 6 | 0 | 0 | 6 | 0 | Docker/Testcontainers unavailable (`DualPostgres18TestcontainersSupport`) |
| `com.raster.moneycraft.foundation.F11AndF12DynamicConfigEngineTest` | 4 | 0 | 0 | 4 | 0 | Docker/Testcontainers unavailable (`DualPostgres18TestcontainersSupport`) |
| `com.raster.moneycraft.foundation.FoundationSecurityAndTenantIsolationTest` | 1 | 0 | 0 | 1 | 0 | Docker/Testcontainers unavailable (`DualPostgres18TestcontainersSupport`) |
| `com.raster.moneycraft.foundation.OidcFederationLifecycleAndRestartTest` | 1 | 0 | 0 | 1 | 0 | Docker/Testcontainers unavailable (`DualPostgres18TestcontainersSupport`) |
| `com.raster.moneycraft.foundation.V110PreferencesGovConfigAndNativePkceTest` | 5 | 0 | 0 | 5 | 0 | Docker/Testcontainers unavailable (`DualPostgres18TestcontainersSupport`) |
| `com.raster.moneycraft.inventory.InventoryAndValuationIntegrationTest` | 7 | 0 | 0 | 7 | 0 | Docker/Testcontainers unavailable (`DualPostgres18TestcontainersSupport`) |
| `com.raster.moneycraft.reporting.ReportingBankingMigrationExchangeAndPdfTest` | 6 | 0 | 0 | 6 | 0 | Docker/Testcontainers unavailable (`DualPostgres18TestcontainersSupport`) |
| `com.raster.moneycraft.reporting.TallyLevel3ReportsAndShortcutApisTest` | 6 | 0 | 0 | 6 | 0 | Docker/Testcontainers unavailable (`DualPostgres18TestcontainersSupport`) |
| `com.raster.moneycraft.reporting.TallyPrimeGoldExchangeSecurityAndSyncTest` | 6 | 0 | 0 | 6 | 0 | Docker/Testcontainers unavailable (`DualPostgres18TestcontainersSupport`) |
| `com.raster.moneycraft.statutory.StatutoryGstImsTdsAndEditLogTest` | 7 | 0 | 0 | 7 | 0 | Docker/Testcontainers unavailable (`DualPostgres18TestcontainersSupport`) |
| **Subtotal (Dual-PG18 Integration)** | **62** | **0** | **0** | **62** | **0** | **All 62 blocked by missing Docker daemon** |

---

### 3.3 Angular 22 UI Lint, Vitest, and Production Build
- **Command**: `(cd ui && npm run lint && npm test -- --watch=false && npm run build)`
- **Combined Status**: `PASS` (exit `0` on all 3 sub-commands)

1. **`npm run lint`** (`eslint src`)
   - **Status**: `PASS`
   - **Exit Code**: `0`
   - **Output**: Clean (0 errors, 0 warnings)

2. **`npm test -- --watch=false`** (`ng test --watch=false`, Vitest `v5.1.0`)
   - **Status**: `PASS`
   - **Exit Code**: `0`
   - **Counts**: `Test Files: 15 passed (15)` | `Tests: 93 passed (93), 0 failed, 0 skipped` (Duration: `2.04 s` after `4.831 s` build)
   - **Per-File Breakdown**:
     | Spec File | Tests Passed |
     | --- | ---: |
     | `src/app/core/validation/gstin-validator.spec.ts` | 2 |
     | `src/app/state/navigation-stack.store.spec.ts` | 2 |
     | `src/app/core/money/exact-decimal.spec.ts` | 6 |
     | `src/app/core/keyboard/shortcut-command.registry.spec.ts` | 12 |
     | `src/app/shared/components/shared-components.spec.ts` | 4 |
     | `src/app/v110-preferences-help-gov.spec.ts` | 9 |
     | `src/app/features/masters/masters-and-coa.spec.ts` | 5 |
     | `src/app/features/reports/reports-banking-exchange-smartfind.spec.ts` | 8 |
     | `src/app/features/vouchers/voucher-grid-and-daybook.spec.ts` | 5 |
     | `src/app/features/statutory/statutory-and-edit-log.spec.ts` | 5 |
     | `src/app/phase1-screens.spec.ts` | 4 |
     | `src/app/features/inventory/inventory-and-stock-summary.spec.ts` | 5 |
     | `src/app/v200-full-tally-parity.spec.ts` | 8 |
     | `src/app/v1-vis-key-increment-x.spec.ts` | 8 |
     | `src/app/v110-workflows-menus-shortcuts.spec.ts` | 10 |
     | **Total (`ui`)** | **93** |

3. **`npm run build`** (`ng build`)
   - **Status**: `PASS`
   - **Exit Code**: `0`
   - **Output**: Bundle generated in `4.404 s` to `ui/dist/moneycraft-ui` (`Initial total: 426.24 kB raw / 107.41 kB estimated transfer`, `99` lazy chunks).

---

## 4. Runtime Environment Readiness (Non-Mutating Checks)

### 4.1 Docker Daemon & MoneyCraft Containers
- **Command 1**: `docker info >/dev/null 2>&1`
  - **Status**: `FAIL` (Docker daemon NOT running)
  - **Exit Code**: `1`
- **Command 2**: `docker ps --format 'table {{.Names}}\t{{.Image}}\t{{.Status}}\t{{.Ports}}'`
  - **Status**: `FAIL`
  - **Exit Code**: `1`
  - **Exact Output**:
    ```text
    failed to connect to the docker API at unix:///Users/pushparaj/.colima/default/docker.sock; check if the path is correct and if the daemon is running: dial unix /Users/pushparaj/.colima/default/docker.sock: connect: no such file or directory
    ```
- **Socket Inspection (`docker context ls` + `ls`)**: Active context is `colima *` (`unix:///Users/pushparaj/.colima/default/docker.sock`). None of `/Users/pushparaj/.colima/default/docker.sock`, `/Users/pushparaj/.docker/run/docker.sock`, or `/var/run/docker.sock` currently exist. Zero MoneyCraft containers are running.

### 4.2 Live Windows TallyPrime Lab Connectivity (`http://172.17.3.173:9000`)
- **Command**: `curl -sS --max-time 3 -o /dev/null -w "HTTP_CODE=%{http_code} TIME=%{time_total}s\n" http://172.17.3.173:9000`
- **Status**: `FAIL` (Unreachable)
- **Exit Code**: `7`
- **Exact Output**:
  ```text
  curl: (7) Failed to connect to 172.17.3.173 port 9000 after 66 ms: Couldn't connect to server
  HTTP_CODE=000 TIME=0.066636s
  ```

### 4.3 `server/target/moneycraft.war` Existence & Purity Check
- **File Status**: **EXISTS** (`-rw-r--r-- 334552540 Nov 14 05:30 server/target/moneycraft.war`, `319M`, `1,120` archive entries; pre-existing artifact, not rebuilt during Wave 0).
- **Command**:
  ```bash
  export JAVA_HOME=/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home
  export PATH="$JAVA_HOME/bin:$PATH"
  jar tf server/target/moneycraft.war | grep -E "com/raster/moneycraft/desktop|javax/swing"
  ```
- **Status**: `PASS` (WAR Purity Clean)
- **Exit Codes**: `jar tf` exited `0` (1,120 entries listed); `grep` exited `1` (**0 matches**). An additional case-insensitive check (`jar tf server/target/moneycraft.war | grep -iE "desktop|swing"`) also returned **0 matches** across all classes and `WEB-INF/lib/` JARs.

---

## 5. Suites Explicitly `NOT RUN` in Wave 0 (`QUAL-005`)

The following verification suites were **NOT RUN** during Wave 0 (either outside Wave 0 read-only scope or blocked by Docker daemon / live stack unavailability) and MUST be executed during full verification once Docker (`colima start`) and the runtime stack are up:

- `qa` Dual-WAR qualification (`mvn -B verify -pl qa -Ptomcat11,wildfly42`) — **NOT RUN** (`DualWarServletContainerQualificationIT`)
- `qa` End-to-End & Fault-Proxy ITs (`CompleteErpWorkflowAndStatutoryIT`, `FaultProxyIdempotencyAndAuditInvariantIT`) — **NOT RUN**
- `qa` Live Mouseless Playwright E2E (`LivePlaywrightBrowserWorkflowE2ETest`, `LiveV110ShortcutsMenusAndWindowsParityE2ETest`) — **NOT RUN**
- `server` 13 Dual-PG18 Testcontainers classes (62 tests) — **ERRORED (Docker offline)**; require `colima start` (or valid Docker socket) to run cleanly against real PostgreSQL 18 containers.
