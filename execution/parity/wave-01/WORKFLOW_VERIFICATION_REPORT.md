# MoneyCraft 1.0.0 / 1.1.0 — Wave 1 Complete-Application Verification & Zero-Regression Audit (`WORKFLOW_VERIFICATION_REPORT.md`)

- **Initial Step 4 Verification**: `2026-12-01T13:07:00Z` (`2026-12-01 18:37 IST`)
- **Retry Round 1 Re-Verification**: `2026-12-01T13:19:00Z` (`2026-12-01 18:49 IST`)
- **Verifier Role**: Independent Step 4 Complete-Application Workflow, Shortcut & Oracle Verifier (`mc-parity-workflow-verifier`)
- **Repository**: `/Users/pushparaj/projects/Money_Craft/moneycraft-target`
- **Branch**: `feat/complete-workflow-parity`
- **Base HEAD Commit**: `61b4084794c42deb8c7360891aec6bbc242f0ea8` (`61b4084`) + Wave 1 & Retry Round 1 working-tree revisions
- **Baseline Reference**: [BASELINE_STATUS.md](file:///Users/pushparaj/projects/Money_Craft/moneycraft-target/execution/parity/BASELINE_STATUS.md)
- **Gap Matrix Reference**: [PARITY_GAP_MATRIX.md](file:///Users/pushparaj/projects/Money_Craft/moneycraft-target/execution/parity/wave-01/PARITY_GAP_MATRIX.md)
- **Toolchain**: Homebrew OpenJDK `25.0.5.0.3` (`/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home`), Apache Maven `3.10.0`, Node `v24.18.1` / npm `11.16.0`, Python `3.15.2`
- **Audit Mode**: Strictly read-only on production and test source code (`QUAL-005` truthful `PASS` / `FAIL` / `NOT RUN` reporting)

---

## 1. Executive Verdict (Post-Retry Round 1)

| Audit Dimension | Verdict | Exact Evidence Summary |
| --- | --- | --- |
| **Static Hygiene & Governance (4 gates + immutable boundaries)** | **PASS** | All 4 Python governance scripts exited `0`; `0` modifications to `server/src/main/resources/db/`; `argon_workspace/Source/` & `Archive/` strictly read-only (`0555`) |
| **Non-Docker Build, Checkstyle, Lint, Unit/Parity Tests & WAR Purity** | **PASS (0 Regressions)** | **190 / 190** offline tests passed (**`+43`** over Wave 0 baseline `147 / 147`); `0` Checkstyle violations across `reader`/`server`/`desktop`/`qa`; `0` ESLint errors/warnings; fresh `moneycraft.war` (`1,122` entries) has `0` desktop/Swing entries; `qa/` compiles cleanly |
| **Cross-Layer Contract Alignment (All 37 Wave 1 Gaps)** | **PASS (37 / 37 Aligned)** | Retry Round 1 resolved the sole P1 Swing-to-Server closed keyboard registry & override wire-contract drift (`0` non-admitted Swing/Web `contextId`s, `0` non-admitted `commandId`s, canonical `ADMITTED_SWING_CHORD_PATTERN` chords, non-null `keyboard` in `savePreferencesToAccountAsync()`) |
| **Docker / Dual-PG18 / Dual-WAR / Live Playwright E2E / Windows Lab `:9000`** | **NOT RUN (Environment Offline)** | `docker info` / `docker ps` exit `1` (`colima` socket missing); `http://172.17.3.173:9000` unreachable (`curl` exit `7`). All container/live suites truthfully marked `NOT RUN` |

> **Overall Wave 1 Gate Verdict (Offline Scope)**: **PASS — ZERO REGRESSIONS (`190 / 190` offline tests, `+43` over baseline, `37 / 37` Wave 1 gaps cross-layer aligned)**. Final container-backed qualification (`Dual-PG18`, `Tomcat 11` + `WildFly 42` Dual-WAR, Live Mouseless Playwright E2E, and Windows Lab `:9000` oracle live comparison) remains truthfully **`NOT RUN`** until Docker (`colima start`) and the Windows Lab VM are available.

---

## 2. Before-vs-After Non-Regression Ledger (vs. `BASELINE_STATUS.md`)

| Module / Gate | Wave 0 Baseline (`61b4084`) | Wave 1 Verified (Post-Retry R1) | Delta | Exit Code | Status |
| --- | --- | --- | --- | ---: | --- |
| `python3 tools/verify_manifest.py --self-test` | 7 / 7 PASS | **7 / 7 PASS** | `0` | `0` | **PASS** |
| `python3 tools/verify_manifest.py` | 533 files (0 violations) | **544 files (0 violations)** | `+11` files scanned, `0` violations | `0` | **PASS** |
| `python3 tools/verify_flyway_backward_compat.py` | 13 SQL files (0 violations) | **13 SQL files (0 violations)** | `0` | `0` | **PASS** |
| `python3 tools/check_zero_licensing.py` | 482 files (0 violations) | **490 files (0 violations)** | `+8` files scanned, `0` violations | `0` | **PASS** |
| Flyway DB Migrations Immutable (`git diff -- server/src/main/resources/db/`) | Clean | **0 modified / 0 untracked** | `0` | `0` | **PASS** |
| `argon_workspace/Source/` & `Archive/` Read-Only | Untouched (`0555`) | **Untouched (`dr-xr-xr-x@`, Nov 14)** | `0` | `0` | **PASS** |
| Maven `reader` (`mvn -B test checkstyle:check -pl reader,desktop`) | **9 / 9 PASS** (3 classes), 0 Checkstyle | **9 / 9 PASS** (3 classes), 0 Checkstyle | `0` (`>= 9` floor met) | `0` | **PASS** |
| Maven `desktop` (`mvn -B test checkstyle:check -pl reader,desktop`) | **29 / 29 PASS** (9 classes), 0 Checkstyle | **47 / 47 PASS** (10 classes), 0 Checkstyle | **`+18` tests** (`>= 29` floor exceeded) | `0` | **PASS** |
| Maven `server` test-compile & Checkstyle (`mvn -B test-compile checkstyle:check -pl server`) | 0 Checkstyle | **0 Checkstyle**, compiles cleanly | `0` regressions | `0` | **PASS** |
| Maven `server` Unit & ArchUnit (`-Dtest="ArchUnit...,*UnitTest"`) | **16 / 16 PASS** (3 classes) | **27 / 27 PASS** (7 classes) | **`+11` tests** (`>= 16` floor exceeded) | `0` | **PASS** |
| Fresh WAR Build (`mvn -B package -DskipTests -pl reader,server`) | Pre-existing (`1,120` entries) | **Rebuilt fresh WAR (`319M`, `1,122` entries)** | `+2` entries, 0 Checkstyle | `0` | **PASS** |
| Fresh WAR Purity (`com/raster/moneycraft/desktop\|javax/swing`) | 0 matches | **0 matches** (strict & broad `desktop\|swing`) | `0` leaks | `0` (`jar`) / `1` (`grep`) | **PASS** |
| Angular 22 `ui` — `npm run lint` | 0 errors / 0 warnings | **0 errors / 0 warnings** | `0` regressions | `0` | **PASS** |
| Angular 22 `ui` — `npm test -- --watch=false` | **93 / 93 PASS** (15 spec files) | **107 / 107 PASS** (16 spec files) | **`+14` tests** (`>= 93` floor exceeded) | `0` | **PASS** |
| Angular 22 `ui` — `npm run build` | PASS (`426.24 kB` / `107.41 kB`, 99 lazy chunks) | **PASS** (`443.22 kB` / `111.03 kB`, 100 lazy chunks, `4.411 s`) | Clean production build | `0` | **PASS** |
| Maven `qa` test-compile (`mvn -B test-compile -pl qa` & reactor) | NOT RUN | **PASS** (0 Checkstyle, 0 broken refs) | Verified clean | `0` | **PASS** |
| **Combined Offline Automated Tests** | **147 / 147 PASS** | **190 / 190 PASS** | **`+43` tests, `0` regressions** | `0` | **PASS** |
| Maven `server` Dual-PG18 Testcontainers ITs (13 classes / 62 tests) | ERROR (Docker offline) | **NOT RUN (Docker/colima daemon stopped)** | — | N/A | **NOT RUN** |
| Maven `qa` Dual-WAR (`-Ptomcat11,wildfly42`) & Fault-Proxy/ERP ITs | NOT RUN | **NOT RUN (Docker/colima daemon stopped)** | — | N/A | **NOT RUN** |
| Maven `qa` Live Mouseless Playwright E2E (2 classes) | NOT RUN | **NOT RUN (Docker/colima daemon stopped)** | — | N/A | **NOT RUN** |
| Live Windows TallyPrime 7.2 Lab (`http://172.17.3.173:9000`) | FAIL (unreachable) | **NOT RUN (Windows Lab unreachable, `curl` exit `7`)** | — | `7` | **NOT RUN** |

---

## 3. Static Hygiene & Governance Execution Log

Executed from `/Users/pushparaj/projects/Money_Craft/moneycraft-target` (re-verified in Retry Round 1):

1. **`python3 tools/verify_manifest.py --self-test`** — **PASS** (exit `0`)
   ```text
   [PASS] verify_manifest.py --self-test passed all 7 in-memory confinement checks (valid, traversal, duplicate, conflicting-action, wrong-hash, generated-output-as-source, root-symlinks).
   ```
2. **`python3 tools/verify_manifest.py`** — **PASS** (exit `0`)
   ```text
   [PASS] verify_manifest.py scanned 544 files — 0 stubs, 0 H2/SQLite refs, 0 float/double violations.
   ```
3. **`python3 tools/verify_flyway_backward_compat.py`** — **PASS** (exit `0`)
   ```text
   [PASS] verify_flyway_backward_compat.py verified 13 Flyway SQL migration file(s) — 0 Expand-and-Contract violations.
   ```
4. **`python3 tools/check_zero_licensing.py`** — **PASS** (exit `0`)
   ```text
   [PASS] AT-GEN-003 check_zero_licensing.py verified 490 files — 0 license keys, 0 seat/voucher caps, 0 .lic parsers, 0 external CDNs, 0 telemetry beacons.
   ```
5. **Immutable Evidence & Migration Guard Checks** — **PASS** (exit `0`)
   - `git diff --name-only HEAD -- server/src/main/resources/db/` -> empty (`0` modified files)
   - `git status --short -- server/src/main/resources/db/` -> empty (`0` untracked files)
   - `ls -ld /Users/pushparaj/projects/Money_Craft/argon_workspace/Source /Users/pushparaj/projects/Money_Craft/argon_workspace/Archive`:
     ```text
     dr-xr-xr-x@ 3 pushparaj  staff   96 Nov 14 13:07 argon_workspace/Archive
     dr-xr-xr-x@ 4 pushparaj  staff  128 Nov 14 13:03 argon_workspace/Source
     ```

---

## 4. Detailed Build, Checkstyle, Test & WAR Purity Results

### 4.1 Maven `reader` & `desktop` (`mvn -B test checkstyle:check -pl reader,desktop` — Re-Run in Retry Round 1)
- **Status**: **PASS** | **Exit Code**: `0` | **Reactor Time**: `25.172 s`
- **Combined Surefire Counts**: `Tests run: 56, Passed: 56, Failures: 0, Errors: 0, Skipped: 0`

#### `moneycraft-reader` (`9 / 9 PASS`, Checkstyle `0` violations)
| Test Class | Run | Pass | Fail | Error | Skip | Time |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `com.raster.moneycraft.reader.SectorAndShadowVerificationTest` | 4 | 4 | 0 | 0 | 0 | `0.071 s` |
| `com.raster.moneycraft.reader.Company100000AndParityGoldenReconciliationTest` | 4 | 4 | 0 | 0 | 0 | `0.110 s` |
| `com.raster.moneycraft.reader.ReaderArchitecturalPurityTest` | 1 | 1 | 0 | 0 | 0 | `0.011 s` |
| **Subtotal (`reader`)** | **9** | **9** | **0** | **0** | **0** | **`1.588 s`** |

#### `moneycraft-desktop` (`47 / 47 PASS`, Checkstyle `0` violations)
| Test Class | Run | Pass | Fail | Error | Skip | Time |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `com.raster.moneycraft.desktop.ui.Wave1SwingParityRevisionsTest` *(NEW + Retry R1)* | 18 | 18 | 0 | 0 | 0 | `4.669 s` |
| `com.raster.moneycraft.desktop.ui.Dev003AndKey002DesktopCaptureAndUiTest` | 2 | 2 | 0 | 0 | 0 | `0.135 s` |
| `com.raster.moneycraft.desktop.ui.Iter110PlatformMenusShortcutsAndPreferencesTest` | 5 | 5 | 0 | 0 | 0 | `0.076 s` |
| `com.raster.moneycraft.desktop.ui.WindowsVsSwingClientFullParityComparisonTest` | 5 | 5 | 0 | 0 | 0 | `2.176 s` |
| `com.raster.moneycraft.desktop.ui.DesktopScreenByScreenWorkflowParityProofTest` | 2 | 2 | 0 | 0 | 0 | `13.02 s` |
| `com.raster.moneycraft.desktop.security.Iter110TlsAndHostNativePkceTest` | 3 | 3 | 0 | 0 | 0 | `1.507 s` |
| `com.raster.moneycraft.desktop.auth.Swg002NativePkceAuthAndWarIsolationTest` | 3 | 3 | 0 | 0 | 0 | `0.292 s` |
| `com.raster.moneycraft.desktop.device.Dev002PrintAttemptLedgerRecoveryTest` | 3 | 3 | 0 | 0 | 0 | `0.016 s` |
| `com.raster.moneycraft.desktop.device.Dev001DualPrintEngineTest` | 3 | 3 | 0 | 0 | 0 | `0.009 s` |
| `com.raster.moneycraft.desktop.client.Swg001DesktopApiClientTest` | 3 | 3 | 0 | 0 | 0 | `0.020 s` |
| **Subtotal (`desktop`)** | **47** | **47** | **0** | **0** | **0** | **`22.582 s`** |

---

### 4.2 Maven `server` Compile, Checkstyle & Non-Docker Unit/ArchUnit Suite (`server/` Unchanged in Retry R1)
1. **`mvn -B test-compile checkstyle:check -pl server`**: **PASS** (exit `0`, `4.278 s`, `0` Checkstyle violations)
2. **`mvn -B test -pl server -Dtest="ArchUnitModuleBoundaryTest,JcsAndCryptoUnitTest,OutboundConnectorRegistryTest,*UnitTest"`**: **PASS** (exit `0`, `7.469 s`, `0` Checkstyle violations)

| Test Class | Run | Pass | Fail | Error | Skip | Time |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `com.raster.moneycraft.reporting.SmartFindCanonicalRoutesUnitTest` *(NEW)* | 2 | 2 | 0 | 0 | 0 | `0.631 s` |
| `com.raster.moneycraft.foundation.crypto.JcsAndCryptoUnitTest` | 5 | 5 | 0 | 0 | 0 | `0.476 s` |
| `com.raster.moneycraft.foundation.preferences.UiPreferencesParityUnitTest` *(NEW)* | 3 | 3 | 0 | 0 | 0 | `0.323 s` |
| `com.raster.moneycraft.foundation.auth.NativeOAuthContextPathUnitTest` *(NEW)* | 2 | 2 | 0 | 0 | 0 | `0.066 s` |
| `com.raster.moneycraft.foundation.company.CompanyProfileAndF12ParityUnitTest` *(NEW)* | 4 | 4 | 0 | 0 | 0 | `0.102 s` |
| `com.raster.moneycraft.architecture.ArchUnitModuleBoundaryTest` | 9 | 9 | 0 | 0 | 0 | `1.351 s` |
| `com.raster.moneycraft.ops.connector.OutboundConnectorRegistryTest` | 2 | 2 | 0 | 0 | 0 | `0.002 s` |
| **Subtotal (`server` non-Docker unit/Arch)** | **27** | **27** | **0** | **0** | **0** | **`7.469 s`** |

---

### 4.3 Fresh WAR Rebuild & Purity Verification
- **Build Command**: `mvn -B package -DskipTests -pl reader,server` — **PASS** (exit `0`, `9.846 s`, `0` Checkstyle violations; Spring Boot `4.1.2:repackage` built fresh `server/target/moneycraft.war`; `reader/` & `server/` unchanged during Retry Round 1)
- **WAR Artifact**: `server/target/moneycraft.war` (`319M`, `1,122` archive entries — up from `1,120` in baseline; archive timestamp reflects reproducible Maven `<project.build.outputTimestamp>`)
- **Strict Purity Check**: `jar tf server/target/moneycraft.war | grep -iE "com/raster/moneycraft/desktop|javax/swing"` -> **0 matches** (`grep` exit `1`) — **PASS**
- **Broad Purity Check**: `jar tf server/target/moneycraft.war | grep -iE "desktop|swing"` -> **0 matches** (`grep` exit `1`) — **PASS**

---

### 4.4 Angular 22 Web Verification (`ui/`, Unchanged in Retry R1)
Executed via `(cd ui && npm run lint && npm test -- --watch=false && npm run build)`:

1. **`npm run lint`** (`eslint src`): **PASS** (exit `0`, `0` errors / `0` warnings)
2. **`npm test -- --watch=false`** (`ng test --watch=false`, Vitest `v5.1.0`): **PASS** (exit `0`, `16 / 16` test files, **`107 / 107` tests passed**, `0` failed, `0` skipped, duration `1.77 s` after `4.894 s` bundle)
   | Spec File | Tests Passed |
   | --- | ---: |
   | `src/app/core/money/exact-decimal.spec.ts` | 6 |
   | `src/app/state/navigation-stack.store.spec.ts` | 2 |
   | `src/app/core/validation/gstin-validator.spec.ts` | 2 |
   | `src/app/core/keyboard/shortcut-command.registry.spec.ts` | 12 |
   | `src/app/shared/components/shared-components.spec.ts` | 4 |
   | `src/app/v110-preferences-help-gov.spec.ts` | 9 |
   | `src/app/features/statutory/statutory-and-edit-log.spec.ts` | 5 |
   | `src/app/features/masters/masters-and-coa.spec.ts` | 5 |
   | `src/app/features/reports/reports-banking-exchange-smartfind.spec.ts` | 8 |
   | `src/app/features/vouchers/voucher-grid-and-daybook.spec.ts` | 5 |
   | `src/app/features/inventory/inventory-and-stock-summary.spec.ts` | 5 |
   | `src/app/phase1-screens.spec.ts` | 4 |
   | `src/app/v1-vis-key-increment-x.spec.ts` | 8 |
   | `src/app/v110-workflows-menus-shortcuts.spec.ts` | 10 |
   | `src/app/v200-full-tally-parity.spec.ts` | 8 |
   | `src/app/wave1-parity-revisions.spec.ts` *(NEW)* | 14 |
   | **Total (`ui`)** | **107** |
3. **`npm run build`** (`ng build`): **PASS** (exit `0`, `4.411 s`, Initial total `443.22 kB` raw / `111.03 kB` transfer, `100` lazy chunks, output `ui/dist/moneycraft-ui`)

---

### 4.5 `qa/` Compilation Verification (Re-Run in Retry Round 1)
- **`mvn -B test-compile -pl qa`**: **PASS** (exit `0`, `4.660 s`, `0` Checkstyle violations, `0` broken test references)
- **Full Reactor Verification (`mvn -B test-compile -pl reader,server,desktop,qa`)**: **PASS** (exit `0`, `4.933 s`, `0` Checkstyle violations across all 4 Maven modules)

---

## 5. Runtime Environment Checks & Honest `NOT RUN` Ledger (`QUAL-005`)

### 5.1 Non-Mutating Host Probes
- **Docker / Colima Daemon**:
  - `docker info >/dev/null 2>&1` -> exit `1` (**STOPPED**)
  - `docker ps --format 'table {{.Names}}\t{{.Image}}\t{{.Status}}\t{{.Ports}}'` -> exit `1`:
    ```text
    failed to connect to the docker API at unix:///Users/pushparaj/.colima/default/docker.sock; check if the path is correct and if the daemon is running: dial unix /Users/pushparaj/.colima/default/docker.sock: connect: no such file or directory
    ```
  - `docker context ls`: active context `colima *` (`unix:///Users/pushparaj/.colima/default/docker.sock`)
- **Live Windows TallyPrime 7.2 Lab (`http://172.17.3.173:9000`)**:
  - `curl -sS --max-time 3 -o /dev/null -w "HTTP_CODE=%{http_code} TIME=%{time_total}s\n" http://172.17.3.173:9000` -> exit `7`:
    ```text
    curl: (7) Failed to connect to 172.17.3.173 port 9000 after 66 ms: Couldn't connect to server
    HTTP_CODE=000 TIME=0.066969s
    ```

### 5.2 Explicitly `NOT RUN` Suites
| Suite / Gate | Status | Reason |
| --- | --- | --- |
| `server` 13 Dual-PG18 Testcontainers IT classes (`62` tests) | **NOT RUN** | Docker/colima daemon stopped (`DualPostgres18TestcontainersSupport` requires live Docker socket) |
| `qa` Dual-WAR Servlet Container Qualification (`mvn -B verify -pl qa -Ptomcat11,wildfly42`) | **NOT RUN** | Docker/colima daemon stopped (`DualWarServletContainerQualificationIT`) |
| `qa` End-to-End & Fault-Proxy ITs (`CompleteErpWorkflowAndStatutoryIT`, `FaultProxyIdempotencyAndAuditInvariantIT`) | **NOT RUN** | Docker/colima daemon stopped |
| `qa` Live Mouseless Playwright E2E (`LivePlaywrightBrowserWorkflowE2ETest`, `LiveV110ShortcutsMenusAndWindowsParityE2ETest`) | **NOT RUN** | Docker/colima daemon stopped |
| Live Windows TallyPrime 7.2 `:9000` Parity Comparison | **NOT RUN** | Windows Lab `http://172.17.3.173:9000` unreachable (`curl` exit `7`) |

---

## 6. Independent Cross-Layer Contract Alignment Audit (All 37 Wave 1 Gaps)

Direct production-code inspection was performed across `server/`, `ui/`, `desktop/`, and [moneycraft-v1.yaml](file:///Users/pushparaj/projects/Money_Craft/moneycraft-target/server/src/main/resources/openapi/moneycraft-v1.yaml).

### 6.1 Retry Round 1 Resolution Audit (P1 Closed Keyboard Registry & Override Wire Contract)

The single P1 cross-layer drift found during initial Step 4 verification has been **independently verified RESOLVED** in production code:

1. **Zero Non-Admitted Swing `contextId`s**:
   - Direct AST/regex extraction across all 21 Swing modal contexts in [MoneyCraftDesktopFrame.java](file:///Users/pushparaj/projects/Money_Craft/moneycraft-target/desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java) (`commands.menu`, `company.configure`, `company.initial`, `company.pick`, `context.dateDialog`, `editor.dirty`, `error.recoverable`, `f11.companyFeatures`, `journal.approveConfirm`, `journal.postConfirm`, `keyboard.settings`, `ledger.create`, `ledger.lookup`, `message.details`, `nav.goTo`, `preferences.conflict`, `print.configure`, `report.filters`, `report.output`, `request.uncertain`, `search.smartFind`) confirms **`0` contexts outside** [UiPreferencesService.java](file:///Users/pushparaj/projects/Money_Craft/moneycraft-target/server/src/main/java/com/raster/moneycraft/foundation/preferences/UiPreferencesService.java) `ADMITTED_KEYBOARD_CONTEXTS` (previous `"f12.configure"`, `"nav.switchTo"`, and `"modal"` wire emissions eliminated; defensive legacy fallback `!"modal".equals(parts[0])` remaps any legacy `"modal"` entry via `canonicalContextForOverrideCommand(cmd)` at line `6202`).
2. **Zero Non-Admitted Swing `commandId`s**:
   - Direct extraction across all `ModalActionSpec` definitions in `MoneyCraftDesktopFrame.java` and all shell commands in [DesktopCommandRegistry.java](file:///Users/pushparaj/projects/Money_Craft/moneycraft-target/desktop/src/main/java/com/raster/moneycraft/desktop/keyboard/DesktopCommandRegistry.java) confirms **`0` command IDs outside** `UiPreferencesService.ADMITTED_KEYBOARD_COMMANDS` (`preferences.reloadLatest`, `preferences.reapplyMine`, `smartFind.toggleScope`, `screen.accept`, `print.configure`, `nav.switchTo`, etc. all aligned).
   - Web (`ui/`) likewise remains at **`0` mismatches** for both `contextId`s and `commandId`s.
3. **Canonical `ADMITTED_SWING_CHORD_PATTERN` Formatting**:
   - [DesktopPreferencesManager.java](file:///Users/pushparaj/projects/Money_Craft/moneycraft-target/desktop/src/main/java/com/raster/moneycraft/desktop/preferences/DesktopPreferencesManager.java) (`lines 54-56, 253-339`) implements `ADMITTED_SWING_CHORD_PATTERN` (`^(?:ctrl shift|alt shift|ctrl alt shift|ctrl alt) (?:[A-Z]|F(?:[1-9]|1[0-2]))$`), `formatCanonicalSwingChord(KeyStroke)` (normalizing JDK reversed order and stripping `"pressed"` while rejecting `Meta` and unqualified chords), `normalizeWireChordId(String)`, and `canonicalizeKeyboardWireValue(...)`.
   - `openKeyboardSettingsModal()` (`MoneyCraftDesktopFrame.java:4803-4893`) presents 10 explicit `<admittedContextId>::<admittedCommandId>` override targets, validates chords inline via `formatCanonicalSwingChord(...)`, and emits strictly canonical wire entries.
4. **Non-Null `keyboard` Account Sync (`PATCH /api/v1/me/ui-preferences`)**:
   - `MoneyCraftDesktopFrame.savePreferencesToAccountAsync()` (`lines 4079-4088`) now transmits `preferencesManager.effectiveKeyboardWireValue()` (canonicalized, non-null `KeyboardWireValue`) alongside `appearance` and `textScalePercent`.
5. **Automated Cross-Layer Regression Proof**:
   - `Wave1SwingParityRevisionsTest.retryRound1_canonicalKeyboardOverrideSerializationAccountSyncAndClosedServerRegistryAlignment` (`lines 1086-1268`) passed (`18 / 18` in `Wave1SwingParityRevisionsTest`), verifying chord normalization, unqualified chord rejection, live HTTP `PATCH` payload structure (zero `"pressed"` / zero `"modal"`), and all **22** live Swing modal openers against the exact server closed allowlists.

---

### 6.2 Final Verified Cross-Layer Gap Status Matrix (`37 / 37` Wave 1 Gaps)

| Gap ID | Layer | Unit / Static Proof | Cross-Layer Contract Audit | Notes |
| --- | --- | --- | --- | --- |
| `GAP-W1-SRV-001` | Server | **PASS** (`CompanyProfileAndF12ParityUnitTest`, 4 tests) | **PASS** | Full `mc_company` profile fields (`addressLines`, `stateName`, `pinCode`/`pincode`, `telephone`, `email`, `website`, `panMasked`/`pan`, `cin`, `tcsEnabled`, `payrollEnabled`, `features`), partial-PUT preservation, all 38+ official Indian GST state codes; live PG18 IT pending Docker |
| `GAP-W1-SRV-002` | Server | **PASS** (`UiPreferencesParityUnitTest`, 2 tests) | **PASS (Retry R1 Verified)** | Closed registry rejects unknown `profileId`/`contextId`/`commandId`/`chordId` & cross-syntax collisions; **100% aligned with both Web (`ui/`) and Swing (`desktop/`)** (`0` mismatches) |
| `GAP-W1-SRV-003` | Server | **PASS** (`UiPreferencesParityUnitTest`, 1 test) | **PASS** | 412 emits both canonical nested `current: { preferences, revision, subjectScope, etag }` and flat backward-compatible fields + `ETag` + `conflictingFields`; parsed directly by both Web & Swing without extra `GET`; OpenAPI `UiPreferencesConflictProblem` updated |
| `GAP-W1-SRV-004` | Server | **PASS** (`CompanyProfileAndF12ParityUnitTest`) | **PASS** | `PUT /f12-config` enforces `COMPANY_ADMIN`/`INSTALLATION_OWNER` RBAC (`403` for Viewer), returns `ETag` on `GET`/`PUT`, checks `If-Match` (`412` on stale); OpenAPI updated; live PG18 IT pending Docker |
| `GAP-W1-SRV-005` | Server | **PASS** (`SmartFindCanonicalRoutesUnitTest`, 2 tests) | **PASS** | All 6 entity types emit canonical `/app/...` routes (`/app/masters/ledgers`, `/app/masters/groups`, `/app/inventory/stock-items`, `/app/vouchers/{id}`, `/app/statutory/gst-registrations`); consumed cleanly by both Web & Swing |
| `GAP-W1-SRV-006` | Server | **PASS** (`NativeOAuthContextPathUnitTest`, 2 tests) | **PASS** | `NativeOAuthController` & `NativeOAuthPkceService` preserve non-root servlet `contextPath` (e.g. `/moneycraft`) on login redirect and OIDC discovery without double-prefixing or breaking loopback callbacks; aligned with Web & Swing |
| `GAP-W1-WEB-001` | Web | **PASS** (`wave1-parity-revisions.spec.ts`) | **PASS** | `AuthStore.logout()` & principal switch wipe `CompanyContextStore`, F12, `NavigationStackStore`, `SmartFindStore`, `EtagCache`, and `sessionStorage` |
| `GAP-W1-WEB-002` | Web | **PASS** (`wave1-parity-revisions.spec.ts`) | **PASS** | `Ctrl+G` (`Switch To`) & overlay Full View route through `editor.dirty` when draft is unsaved |
| `GAP-W1-WEB-003` | Web | **PASS** (`wave1-parity-revisions.spec.ts`) | **PASS** | `EditorDraftCoordinatorService` + `saveDraftFromDirtyDialog` await async HTTP confirmation before completing or aborting pending navigation |
| `GAP-W1-WEB-004` | Web | **PASS** (`wave1-parity-revisions.spec.ts`) | **PASS** | `Alt+G` captures originating element ID prior to modal focus and restores focus on `Esc`; SmartFind clean open leaves `navStack.depth === 0` and switches active company cleanly cross-tenant |
| `GAP-W1-WEB-005` | Web | **PASS** (`wave1-parity-revisions.spec.ts`) | **PASS** | Separate `authorizedCompanies` vs `openCompanyIds`; `Shut Company` enforces dirty guard, clears `sessionStorage['mc.activeCompanyId']`, and keeps company reopenable |
| `GAP-W1-WEB-006` | Web | **PASS** (`wave1-parity-revisions.spec.ts`) | **PASS** | `native-authorize.util.ts` validates root & `/moneycraft` targets, blocks open redirects/traversal, and persists `nativeAuthorize` through `OidcCallbackComponent` |
| `GAP-W1-WEB-007` | Web | **PASS** (`wave1-parity-revisions.spec.ts`) | **PASS** | Startup `Select Company` (`company.initial`) supports live search + Arrow/Enter selection and suppresses Gateway L1 mnemonics when no company is active |
| `GAP-W1-WEB-008` | Web | **PASS** (`wave1-parity-revisions.spec.ts`) | **PASS** | `request.uncertain` gates `Retry original` behind `Check status` and blocks `Esc` fallthrough over `Alt+G`; `commands.menu` searches 13 predicated commands with real `report.refresh`; F11/F12/Calculator register `KEY-001` contexts |
| `GAP-W1-WEB-009` | Web | **PASS** (`wave1-parity-revisions.spec.ts`) | **PASS** | `F1` dynamically resolves active modal/route to `HELP-110-001..025`; `Help -> Keyboard Shortcuts` opens unified `HELP-110-026` |
| `GAP-W1-WEB-010` | Web | **PASS** (`wave1-parity-revisions.spec.ts`) | **PASS** | Separates `F3` vs `Alt+F3`, `Alt+P` vs `Ctrl+P`, adds missing `Alt+Y/Z/O/E` items, and opens dedicated `print-config-modal` (distinct from F12) |
| `GAP-W1-WEB-011` | Web | **PASS** (`wave1-parity-revisions.spec.ts`) | **PASS** | Right rail shows `Alt+T`, bottom bar shows `Ctrl+Alt+F`, Calculator uses `Ctrl+Alt+N` (freeing `Alt+N` for `report.autoColumn`), and `0` same-scope collisions exist in `ShortcutCommandRegistry` |
| `GAP-W1-WEB-012` | Web | **PASS** (`wave1-parity-revisions.spec.ts`) | **PASS** | Full company fields + reactive `queryParamMap` + Post-Create F11 `Ctrl+A` routing + F11 inline error & e-Way threshold + `loadF12Config()` on company select + all 31 F12 controls + 412 `current` parsing |
| `GAP-W1-WEB-013` | Web | **PASS** (`wave1-parity-revisions.spec.ts`) | **PASS** | Complete 3-level Gateway with authentic Budget/Scenario (`ExactDecimal` variance) and Payroll routes; zero misdirected stubs |
| `GAP-W1-WEB-014` | Web | **PASS** (`wave1-parity-revisions.spec.ts`) | **PASS** | `GoToPalette` registers `nav.goTo`, `SmartFind` registers `search.smartFind`, and `LoginComponent` exposes pre-login `Commands` modal (`commands.menu`); all Web modal context & command IDs are 100% admitted by server |
| `GAP-W1-SWG-001` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`) | **PASS** | Frame-scoped `KeyEventDispatcher` routes physical `Escape`, `KEY-002` modal letters, `Ctrl+A`, and Gateway arrows/Enter/mnemonics while respecting `JTextField` focus |
| `GAP-W1-SWG-002` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`) | **PASS** | Interactive F11 modal hydrated from company profile with real checkboxes, GSTIN, e-Way threshold, live `If-Match`, profile preservation, and inline error display |
| `GAP-W1-SWG-003` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`) | **PASS** | Live `TableRowSorter` company filter, selected-row Open, full 38+ state Create & Alter views persisting only on server confirmation, and dirty-guarded `Shut Company` |
| `GAP-W1-SWG-004` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`) | **PASS** | Interactive `F2` Working Date and `Alt+F2` Period modals supporting ISO / `DD-MM-YYYY` / `DD-MMM-YYYY`, rejecting `to < from`, and refreshing active report |
| `GAP-W1-SWG-005` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`) | **PASS (Retry R1 Verified)** | 31-field `CompanyF12ConfigDto` matches Server/Web 1:1 with `ETag`/`If-Match` & `403` error display; modal context aligned to server-admitted `"company.configure"` |
| `GAP-W1-SWG-006` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`) | **PASS (Retry R1 Verified)** | Fuzzy `Alt+G` / `Ctrl+G` launcher (25+ destinations), depth-8 cap, originating `Component` focus capture & restore, `Ctrl+G` dirty guard; launcher modal context aligned to server-admitted `"nav.goTo"` |
| `GAP-W1-SWG-007` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`) | **PASS (Retry R1 Verified)** | Real `SmartFind` modal with `Alt+S` `ACTIVE`/`ALL_OPEN_COMPANIES` scope toggle, `results`/`items` + `title`/`name` parsing, canonical `/app/...` routing, and 13-row searchable `commands.menu`; all modal command IDs (`smartFind.toggleScope`, `screen.accept`, etc.) admitted by server |
| `GAP-W1-SWG-008` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`) | **PASS (Retry R1 Verified)** | `Alt+K/Y/Z/O/E/M/P` open real dropdowns containing full Doc 59 items, plus dedicated `print.configure` modal using server-admitted `print.configure` / `screen.accept` command IDs |
| `GAP-W1-SWG-009` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`) | **PASS** | Exact 6-layer `Escape` priority (Help -> Dropdown -> Modal -> `Alt+G` -> Gateway -> Dirty) with strict no-op on `request.uncertain` and `company.initial` (when no company open) |
| `GAP-W1-SWG-010` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`) | **PASS** | `PlatformSecretStoreCredentialVault` returns `null` when RAM access token is empty, `DesktopApiClient` rejects `REFRESH_REQUIRED_SENTINEL`, and relaunch/reopen rotates refresh token cleanly |
| `GAP-W1-SWG-011` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`) | **PASS** | `showInNativeWindow()` sets `DO_NOTHING_ON_CLOSE` with `WindowAdapter` calling `handleWindowCloseRequest()`, guarding dirty drafts, hiding on macOS with Dock reopen, and terminating on Windows/Linux |
| `GAP-W1-SWG-012` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`, 2 tests) | **PASS (Retry R1 Verified)** | System L&F installed before frame construction, OS dark detector wired, live Dark/Scale tree repaint, off-EDT `patchAccountPreferences`, Keyboard Settings emits strictly server-admitted `contextId`/`commandId` + canonical `ADMITTED_SWING_CHORD_PATTERN` chords, and `savePreferencesToAccountAsync()` syncs non-null `keyboard` payload |
| `GAP-W1-SWG-013` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`) | **PASS** | Fail-closed JWS (`MC-IDTOKEN-KEY-UNAVAILABLE`), macOS Keychain via `/usr/bin/security -i` stdin (no `-w` CLI arg), and `/moneycraft` context path preserved across `HostNativeIssuerFactory`, `EnrolledHostTrustManager`, and `DesktopApiClient.resolvePath` |
| `GAP-W1-SWG-014` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`) | **PASS** | Context-sensitive `F1` help resolution; `HELP-110-026` aligned with Web as `"Keyboard shortcuts and function bar reference"`; local devices moved to `HELP-110-027` |
| `GAP-W1-SWG-015` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`) | **PASS** | `0` shell `InputMap` chord collisions across `>= 35` bound commands; platform menu shortcut mask (`META_DOWN_MASK` / `CTRL_DOWN_MASK`) verified |
| `GAP-W1-SWG-016` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`) | **PASS** | Distinct `MASTER_CREATE:*` vs `MASTER_ALTER:*` leaf targets setting `MastersWorkbenchPanel.WorkbenchMode`, plus Gateway L1 `O: Statutory Reports` |
| `GAP-W1-SWG-017` | Swing | **PASS** (`Wave1SwingParityRevisionsTest`) | **PASS** | Full `CompanyDto` matches Server `CompanySummaryDto` (including `pinCode`/`pincode`, `panMasked`/`pan`, `features`), and `ApiProblemException` + `DesktopPreferencesManager` hydrate 412 conflict snapshot directly without extra `GET` |

---

## 7. Remaining Environment-Gated Verification Prerequisites

Once Docker/Colima (`colima start`) and the Windows TallyPrime 7.2 Lab VM (`http://172.17.3.173:9000`) are started, run the remaining container/live suites currently marked **`NOT RUN`**:

1. `mvn -B test -pl server` (all 20 classes / 89 tests including 13 Dual-PG18 Testcontainers classes)
2. `mvn -B verify -pl qa -Ptomcat11,wildfly42` (Dual-WAR Tomcat 11 + WildFly 42 qualification)
3. `mvn -B test -pl qa -Dtest="LiveV110ShortcutsMenusAndWindowsParityE2ETest,LivePlaywrightBrowserWorkflowE2ETest,CompleteErpWorkflowAndStatutoryIT,FaultProxyIdempotencyAndAuditInvariantIT"`
4. Live Windows TallyPrime 7.2 `:9000` parity verification when `http://172.17.3.173:9000` is reachable.
