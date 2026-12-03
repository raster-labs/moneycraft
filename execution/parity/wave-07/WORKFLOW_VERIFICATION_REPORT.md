# Wave 7 — Independent Full-App Verification, SQL-vs-DDL Audit & 3-Layer Wire-Contract Report (Round 0 -> Retry Round 1)

> **Verification Authority & Honesty Statement (`QUAL-005`, `GEN-001`–`GEN-006`, `SEC-015`)**:
> Executed independently by `mc-parity-workflow-verifier` on `/Users/pushparaj/projects/Money_Craft/moneycraft-target` (branch `feat/complete-workflow-parity`, base commit `18c380a87d33f1a2b434f59005ef758e0f08b81a`, Wave 7 Retry Round 1 working tree).
> Zero application source files, test files, migrations, or immutable evidence directories (`argon_workspace/Source/`, `argon_workspace/Archive/`) were modified by the verifier. Every check below is reported truthfully as **`PASS`**, **`FAIL`**, or **`NOT RUN`** with exact command outputs, exit codes, test counts, and exact `file:line` evidence.

---

## 1. Executive Verdict

| Gate / Audit Dimension | Round 0 Result | **Round 1 Result** | Evidence Summary |
|---|---|---|---|
| **Overall Wave 7 Offline Verification Verdict** | `FAIL` (`5` defects) | **`PASS`** *(`0` open defects)* | All **5/5** Round 0 defects (`2 P0`, `2 P1`, `1 P2`) genuinely fixed & regression-tested across Server, Web, and Swing; **`37 / 37` Wave 7 gaps PASS**; **`420 / 420` offline tests PASS** (`0` regressions) |
| **Static Hygiene, Flyway Expand-Only & Zero-Licensing** | `PASS` (`4/4`) | **`PASS` (`4/4`)** | `verify_manifest.py --self-test` (`7/7`), `verify_manifest.py` (`641` files, `0` stubs/H2/float issues), `verify_flyway_backward_compat.py` (`22` migrations, `0` violations), `check_zero_licensing.py` (`538` files, `0` violations) |
| **Clean-Room & Migration Immutability Boundaries** | `PASS` | **`PASS`** | `V001..V016` and `authority-migration/V001..V003` untouched (`0` diffs); only `V017`, `V018`, `authority-migration/V004` added; `argon_workspace/Source/` & `Archive/` strictly `dr-xr-xr-x@` read-only |
| **Offline Builds, Lint, Checkstyle & Test Suites** | `PASS` (`415 / 415`) | **`PASS` (`420 / 420`, `0` regressions)** | `reader` `9/9`, `desktop` `101/101` (`+7` vs W6), `server` offline unit/ArchUnit `142/142` (`+15` vs W6, `+2` in Round 1), `ui` Vitest `168/168` (`+13` vs W6, `+3` in Round 1) + ESLint `0/0` + prod build `PASS`, `qa` test-compile/Checkstyle `PASS` (`+35` vs Wave 6 `385`, `+273` vs Wave 0 `147`) |
| **Fresh WAR Build & Swing Purity Check** | `PASS` | **`PASS` (`WAR_CLEAN_OK`)** | Fresh `server/target/moneycraft.war` (`320M`, `1,313` entries); `jar tf ... \| grep -iE 'desktop\|swing\|javax/swing\|java/awt'` -> **`0` matches** |
| **Deep SQL-vs-DDL Static Cross-Check (All 6 Services)** | `FAIL` (`2 P0`) | **`PASS` (`0` issues)** | `DEFECT-W7-001` (`mc_company` `mailing_name`/`legal_name`) & `DEFECT-W7-002` (`mc_ledger.duty_head` + `'SGST_UTGST'`) closed; repo-wide grep `ZERO_MATCHES_OK`; automated checker **`TOTAL_SQL_DDL_ISSUES=0`** across all 6 services |
| **Deep 3-Layer Wire-Contract & RBAC Audit (Server ↔ Web ↔ Swing)** | `FAIL` (`2 P1`, `1 P2`) | **`PASS` (`0` open defects)** | `DEFECT-W7-003` [P1], `DEFECT-W7-004` [P1] (Web + Swing), & `DEFECT-W7-005` [P2] closed & covered by dedicated regression tests; `SUPER_ADMIN` RBAC, Write-Only Tink AEAD zeroing/zero-echo, `Idempotency-Key`, & air-gap SPI verified clean |
| **OpenAPI 3.1 Integrity & Closed Keyboard Registry Parity** | `PASS` | **`PASS`** | `moneycraft-v1.yaml`: valid YAML, `232` paths, `264` schemas, `815` `$ref`s, **`0` dangling `$ref`s**; `UiPreferencesService` (`81` contexts / `258` commands) 100% covers all Web & Swing Wave 7 contexts (`17`) and commands (`33`) with `0` unregistered IDs |
| **37-Gap Wave 7 Closure Audit (`W7-DB/SRV/WEB/SWG`)** | `FAIL` (`30/37`) | **`PASS` (`37 / 37 PASS`)** | `W7-DB-*` `4/4 PASS`; `W7-SRV-*` `12/12 PASS`; `W7-WEB-*` `10/10 PASS`; `W7-SWG-*` `11/11 PASS` |
| **Live Dual-PG18 Server ITs / Dual-WAR QA / Playwright E2E** | `NOT RUN` | **`NOT RUN`** *(Deferred to Wave 9)* | Docker daemon online (`Client=29.6.2`, `Server=29.5.2`); full runtime container/IT/Dual-WAR/Playwright E2E gates explicitly scheduled for Wave 9 (`QUAL-005`) |
| **Live Windows TallyPrime 7.2 Lab Oracle (`172.17.3.173:9000`)** | `NOT RUN` | **`NOT RUN`** *(Host Unreachable)* | `curl` exited `7` (`HTTP_CODE=000`, `0.059s`) — unreachable from current network (`QUAL-005`) |

---

## 2. Non-Regression Cumulative Test Ledger (Wave 0 -> Wave 7 Round 1)

| Suite / Module | Wave 0 Baseline | Wave 6 Verified | Wave 7 Round 0 | **Wave 7 Round 1** | Delta vs Wave 6 | Delta vs Wave 0 | Regressions | Status |
|---|---:|---:|---:|---:|---:|---:|---:|---|
| `reader` (`moneycraft-reader` JUnit 5) | 9 | 9 | 9 | **9** | `0` | `0` | **0** | **`PASS`** |
| `desktop` (`moneycraft-desktop` Swing JUnit 5) | 22 | 94 | 101 | **101** | **`+7`** | `+79` | **0** | **`PASS`** |
| `server` (Offline Unit & ArchUnit JUnit 5) | 16 | 127 | 140 | **142** | **`+15`** | `+126` | **0** | **`PASS`** |
| `ui` (Angular 22 Vitest Specs) | 100 | 155 | 165 | **168** | **`+13`** | `+68` | **0** | **`PASS`** |
| **Total Offline Automated Tests** | **147** | **385** | **415** | **420** | **`+35`** | **`+273`** | **0** | **`PASS`** |
| `server` Dual-PG18 ITs (`*Test`, `*IT`) | — | NOT RUN | NOT RUN | **NOT RUN** | — | — | — | **`NOT RUN`** |
| `qa` Dual-WAR Tomcat 11 + WildFly 42 ITs | — | NOT RUN | NOT RUN | **NOT RUN** | — | — | — | **`NOT RUN`** |
| `ui` Playwright Live E2E (`npx playwright test`) | — | NOT RUN | NOT RUN | **NOT RUN** | — | — | — | **`NOT RUN`** |
| Windows TallyPrime 7.2 Live Lab (`:9000`) | — | NOT RUN | NOT RUN | **NOT RUN** | — | — | — | **`NOT RUN`** |

---

## 3. Round 0 -> Round 1 Defect Closure Ledger (`5 / 5 CLOSED`, `0` Open)

| Defect ID | Sev | Affected Gap(s) | Exact Fixed Location (`file:line`) | Round 0 Root Cause | Round 1 Verified Closure & Regression Test | Status |
|---|---|---|---|---|---|---|
| **`DEFECT-W7-001`** | `P0` | `W7-SRV-005`, `W7-SRV-010` | `server/src/main/java/com/raster/moneycraft/banking/service/Wave7BankingOperationsService.java:889-893` | Executed `SELECT name FROM mc_company WHERE id = ?` (column `name` does not exist on PG18; `V001` defines `legal_name`/`mailing_name`). | Fixed to `SELECT COALESCE(NULLIF(trim(mailing_name), ''), legal_name) FROM mc_company WHERE id = ?`. Repo-wide grep confirms `0` occurrences of `SELECT name FROM mc_company`. Regression test in `Wave7BankingOcrAndVaultParityUnitTest.java:1210-1295` captures SQL and asserts `mailing_name` + `legal_name`. | **`CLOSED`** |
| **`DEFECT-W7-002`** | `P0` | `W7-SRV-008` | `server/src/main/java/com/raster/moneycraft/banking/service/BankingAndBrsService.java:4126-4152` | Queried non-existent `l.gst_duty_head` (actual column is `l.duty_head`, `V002:220`) and passed `"SGST"` instead of canonical `'SGST_UTGST'` (`V002:297-299`). | Fixed to `upper(COALESCE(l.duty_head, '')) = ? OR upper(l.name) LIKE ?` with `String dutyHeadCode = "SGST".equals(normalizedToken) ? "SGST_UTGST" : normalizedToken;` and `"%" + normalizedToken + "%"` on `l.name`. Repo-wide grep confirms `0` occurrences of `gst_duty_head`. Regression test in `Wave7BankingOcrAndVaultParityUnitTest.java:1307-1367` captures SQL & bind args asserting `l.duty_head`, `"SGST_UTGST"`, and `"%SGST%"`. | **`CLOSED`** |
| **`DEFECT-W7-003`** | `P1` | `W7-WEB-003` (`WF-BNK-004`, `ORACLE-BNK-003`) | `ui/src/app/features/banking/brs-create-voucher-modal.component.ts:323-325` | `@if (billWiseRowIndex(); as bwIdx)` evaluated falsy when `billWiseRowIndex() === 0`, preventing `<mc-bill-wise-popover>` from rendering on Row `0`. | Fixed to `@if (billWiseRowIndex() !== null) { @let bwIdx = billWiseRowIndex()!; @if (rows()[bwIdx]; as targetRow) { ... } }`. Regression test in `wave7-banking-ocr-vault-parity.spec.ts:1685-1792` clicks `[data-testid="brs-vch-billwise-btn-0"]`, verifies `BillWisePopoverComponent` renders, commits `AGST_REF`, and asserts payload submission. | **`CLOSED`** |
| **`DEFECT-W7-004`** | `P1` | `W7-WEB-004`, `W7-SWG-005` (`WF-BNK-007`) | **Web**: `ui/src/app/features/banking/banking.service.ts:574-576`<br>**Swing**: `desktop/src/main/java/com/raster/moneycraft/desktop/client/DesktopApiClient.java:5554-5556` | Both Web and Swing dropped `printStatus` when `'ALL'` was passed, causing server (`Wave7BankingOperationsService.java:787-790`) to default omitted `printStatus` to `"PENDING"`. | Fixed in both Web (`if (query.printStatus) params = params.set('printStatus', query.printStatus);`) and Swing (`if (printStatus != null && !printStatus.isBlank()) params.put("printStatus", printStatus.trim());`). Regression tests in `wave7-banking-ocr-vault-parity.spec.ts:1794-1832` (`params.get('printStatus') === 'ALL'`) AND `Wave7SwingBankingOcrAndVaultParityTest.java:466-475` (`pendingPrintReq.query.contains("printStatus=ALL")`). | **`CLOSED`** |
| **`DEFECT-W7-005`** | `P2` | `W7-WEB-007` (`WF-OCR-002`) | `ui/src/app/features/banking/banking-brs-workbench.component.ts:3809-3819` | `approveAndConvertOcr()` mapped `CREDIT_NOTE` & `DEBIT_NOTE` to `voucherTypeName: 'Purchase'`, overriding server default mapping. | Fixed to map all 5 categories (`SALES -> 'Sales'`, `EXPENSE_PAYMENT -> 'Payment'`, `CREDIT_NOTE -> 'Credit Note'`, `DEBIT_NOTE -> 'Debit Note'`, default `'Purchase'`). Regression test in `wave7-banking-ocr-vault-parity.spec.ts:1834+` verifies `CREDIT_NOTE -> 'Credit Note'` and `DEBIT_NOTE -> 'Debit Note'` payloads. | **`CLOSED`** |

---

## 4. Retry Round 1 Command Execution Log (Sequential, Exact Outputs)

### 4.1 Static Hygiene, SQL-vs-DDL & Clean-Room Boundaries (`PASS`)

| # | Command | Exit Code | Key Output / Metrics | Status |
|---|---|---:|---|---|
| 1 | `grep -rnE "SELECT\s+name\s+FROM\s+mc_company\|gst_duty_head" server/src/main/java/` | `1` *(0 hits)* | `ZERO_MATCHES_OK` | **`PASS`** |
| 2 | Automated SQL-vs-DDL column checker across `Wave7BankingOperationsService`, `BankingAndBrsService`, `VoucherService`, `GovernmentIntegrationService`, `DeterministicPdfPrintService`, `CompanyService` vs `V001..V018` + `authority-migration/V001..V004` | `0` | **`TOTAL_SQL_DDL_ISSUES=0`** (`0` unknown tables/columns across all 6 services) | **`PASS`** |
| 3 | `python3 tools/verify_manifest.py --self-test` | `0` | `7/7` in-memory confinement checks passed | **`PASS`** |
| 4 | `python3 tools/verify_manifest.py` | `0` | `641` files scanned — `0` stubs, `0` H2/SQLite refs, `0` float/double violations | **`PASS`** |
| 5 | `python3 tools/verify_flyway_backward_compat.py` | `0` | `22` Flyway SQL migration files verified — `0` Expand-and-Contract violations | **`PASS`** |
| 6 | `python3 tools/check_zero_licensing.py` | `0` | `538` files verified — `0` license keys, `0` seat/voucher caps, `0` `.lic` parsers, `0` external CDNs, `0` telemetry beacons | **`PASS`** |
| 7 | `git diff --name-only HEAD -- server/src/main/resources/db/` & `git status --short -- server/src/main/resources/db/` | `0` | `0` modified historical migrations (`V001..V016`, `authority/V001..V003` untouched); only `V017`, `V018`, `authority-migration/V004` added | **`PASS`** |
| 8 | `ls -ld ../argon_workspace/Source ../argon_workspace/Archive` | `0` | Both `dr-xr-xr-x@` read-only and unmodified | **`PASS`** |

### 4.2 Sequential Offline Build, Checkstyle, Lint, Unit & WAR Purity Gates (`420 / 420 PASS`)

All Maven & `jar` commands executed sequentially with `JAVA_HOME=/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home` before starting Angular `npm` (zero Maven/npm overlap):

| # | Command | Exit Code | Duration | Exact Counts & Output | Status |
|---|---|---:|---:|---|---|
| 1 | `mvn -B test checkstyle:check -pl reader,desktop` | `0` | `51.222 s` | `moneycraft-reader`: **`9 / 9 PASS`** (`1.935 s`, `0` Checkstyle); `moneycraft-desktop`: **`101 / 101 PASS`** (`48.188 s`, `Wave7SwingBankingOcrAndVaultParityTest` `7/7` incl. `printStatus=ALL` assertion, `0` Checkstyle) | **`PASS`** |
| 2 | `mvn -B test checkstyle:check -pl server -Dtest="ArchUnitModuleBoundaryTest,JcsAndCryptoUnitTest,OutboundConnectorRegistryTest,*UnitTest"` | `0` | `10.535 s` | `moneycraft-server`: **`142 / 142 PASS`** (`Wave7BankingOcrAndVaultParityUnitTest` **`15 / 15`**, `+2` Round 1 SQL-vs-DDL regressions; `0` err, `0` fail, `0` skip, `0` Checkstyle) | **`PASS`** |
| 3 | `mvn -B test-compile -pl server` | `0` | `5.119 s` | Full server main + test sources compile cleanly (`0` Checkstyle) | **`PASS`** |
| 4 | `mvn -B package -DskipTests -pl server` + `jar tf server/target/moneycraft.war \| grep -iE 'desktop\|swing\|javax/swing\|java/awt'` | `0` / `1` | `10.190 s` | Fresh `server/target/moneycraft.war` (`320M`, `1,313` entries); **`0` matches** (`WAR_CLEAN_OK`) | **`PASS`** |
| 5 | `mvn -B test-compile checkstyle:check -pl qa` | `0` | `4.482 s` | `moneycraft-qa` compiled with `0` Checkstyle violations | **`PASS`** |
| 6 | `cd ui && npm run lint && npm test -- --watch=false && npm run build` | `0` | `Vitest 2.55s` (`bundle 8.040s`), `ng build 6.229s` | ESLint: `0` errors / `0` warnings; Vitest: **`22 / 22` files, `168 / 168 PASS`** (`wave7-banking-ocr-vault-parity.spec.ts` **`13 / 13`**, `+3` Round 1 regressions); Prod bundle: `461.28 kB` initial raw (`113.52 kB` transfer), `112` lazy chunks | **`PASS`** |

#### Exact Per-Class / Per-Module Breakdown (Wave 7 Round 1 = `420 / 420 PASS`)
- **`moneycraft-reader` (`9`)**: `SectorAndShadowVerificationTest` (4), `Company100000AndParityGoldenReconciliationTest` (4), `ReaderArchitecturalPurityTest` (1).
- **`moneycraft-desktop` (`101`)**: **`Wave7SwingBankingOcrAndVaultParityTest` (7)**, `Wave6SwingStatutoryAndAuditParityTest` (11), `Wave1SwingParityRevisionsTest` (18), `Wave4SwingInventorySupplyChainParityTest` (8), `Dev003AndKey002DesktopCaptureAndUiTest` (2), `Iter110PlatformMenusShortcutsAndPreferencesTest` (5), `WindowsVsSwingClientFullParityComparisonTest` (5), `DesktopScreenByScreenWorkflowParityProofTest` (2), `Wave2SwingMastersParityTest` (11), `Wave5SwingFinancialReportsAndPrintParityTest` (6), `Wave3SwingVouchersAndDayBookParityTest` (11), `Iter110TlsAndHostNativePkceTest` (3), `Swg002NativePkceAuthAndWarIsolationTest` (3), `Dev002PrintAttemptLedgerRecoveryTest` (3), `Dev001DualPrintEngineTest` (3), `Swg001DesktopApiClientTest` (3).
- **`moneycraft-server` offline unit/ArchUnit (`142`)**: **`Wave7BankingOcrAndVaultParityUnitTest` (15 — `+2` in Round 1)**, `Wave6StatutoryAndAuditParityUnitTest` (19), `Wave4InventoryParityUnitTest` (16), `Wave3VoucherEngineParityUnitTest` (14), `Wave5FinancialReportingParityUnitTest` (14), `ArchUnitModuleBoundaryTest` (9), `Wave5PrintConfigPdfAndOpenApiUnitTest` (9), `Wave2AccountingMastersParityUnitTest` (7), `Wave2InventoryMastersParityUnitTest` (6), `JcsAndCryptoUnitTest` (5), `Wave3InventoryBridgeParityUnitTest` (5), `Wave3GstTaxSideAndOpenApiUnitTest` (5), `UiPreferencesParityUnitTest` (4), `CompanyProfileAndF12ParityUnitTest` (4), `Wave2StatutoryMastersParityUnitTest` (4), `SmartFindCanonicalRoutesUnitTest` (2), `NativeOAuthContextPathUnitTest` (2), `OutboundConnectorRegistryTest` (2).
- **`ui` Angular 22 Vitest (`168` across `22` files)**: **`src/app/wave7-banking-ocr-vault-parity.spec.ts` (13 — `+3` in Round 1)** + all `21` prior spec files (`155` tests, `0` regressions).

### 4.3 Runtime Probes (`NOT RUN` — `QUAL-005` Honest Disclosure)
- **Docker Engine**: Online (`Client=29.6.2`, `Server=29.5.2`). Live Dual-PG18 Server ITs (`*Test`, `*IT`), Dual-WAR Tomcat 11 + WildFly 42 QA suite (`-pl qa`), and Playwright live E2E are **`NOT RUN`** during Wave 7 offline verification and remain scheduled for Wave 9 full-app runtime verification.
- **Windows TallyPrime 7.2 Live Lab (`http://172.17.3.173:9000`)**: **`NOT RUN`** (`curl` exit `7`, `HTTP_CODE=000`, `0.059357s` — unreachable from host).

---

## 5. Deep SQL-vs-DDL, 3-Layer Wire Contract, OpenAPI & Keyboard Registry Summary (`PASS`)

- **SQL-vs-DDL Static Audit**: **`0` issues** across all `107` tables (`V001..V018` + `authority-migration/V001..V004`) and all 6 services (`Wave7BankingOperationsService`, `BankingAndBrsService`, `VoucherService`, `GovernmentIntegrationService`, `DeterministicPdfPrintService`, `CompanyService`).
- **3-Layer Wire-Contract Audit (Server ↔ Web ↔ Swing)**: **`PASS`** across every Wave 7 endpoint, header (`Idempotency-Key`, `If-Match`, `X-Step-Up-Proof`, `X-Step-Up-Intent`), query param (`printStatus=ALL`, `statusBucket`, `type`, `includeReconciled`), JSON DTO field (`49` Banking + `14` Gov/Auth records), and enum (`CSV`, `MT940`, `CAMT_053`, `EXCEL`, `DRAFT`/`POSTED`, `CREDIT_NOTE`/`DEBIT_NOTE`, `NEFT`/`RTGS`/`IMPS`/`UPI`).
- **`SUPER_ADMIN` RBAC, Tink Write-Only Custody & Air-Gap SPI**: **`PASS`** across Server (`403 MC-SUPER-ADMIN-REQUIRED`, `0` secret echo, `503 MC-CONNECTOR-DISABLED` on disabled SPI), Web (`superAdminGuard`, `Alt+K`/`Alt+Z`/`Alt+G`/Gateway hidden when non-`SUPER_ADMIN`, 5-min step-up countdown), and Swing (`DesktopSessionCoordinator.isSuperAdmin()`, `GatewayCascadeTree`/`Alt+K`/`Alt+Z`/`Alt+G`/`ReportsWorkbenchPanel` hidden/blocked with `0` Vault API calls, `JPasswordField` `Arrays.fill('\0')` wipe in `finally` & `closeModal`, live `javax.swing.Timer` countdown).
- **OpenAPI (`moneycraft-v1.yaml`)**: Valid YAML, `232` paths, `264` schemas, `815` `$ref`s, **`0` dangling `$ref`s**.
- **Closed Keyboard Registry (`UiPreferencesService` ↔ Web ↔ Swing)**: `81` admitted `contextId`s (incl. all `17` Wave 7 contexts) & `258` admitted `commandId`s (incl. all `33` Wave 7 commands) — **`0` unregistered IDs** across Web (`126` commands) and Swing (`214` commands, `57` modal contexts).

---

## 6. Complete 37-Gap Wave 7 Closure Matrix (`37 / 37 PASS`)

| Gap ID | Sev | Layer | Summary | Round 0 | **Round 1** | Verification Evidence |
|---|---|---|---|---|---|---|
| `W7-DB-001` | `P0` | DB | Business `V017`: `mc_cheque_print_config`, `mc_cash_deposit_slip`, `mc_connected_bank_payout_staging` w/ RLS & exact `numeric` CHECKs | `PASS` | **`PASS`** | `V017`; `verify_flyway_backward_compat.py` `PASS` |
| `W7-DB-002` | `P0` | DB | Business `V017`: Expand-only `mc_cheque_leaf`, `mc_bank_statement_line`, `mc_brs_match` lifecycle columns & `NOT VALID`+`VALIDATE` | `PASS` | **`PASS`** | `V017`; `V007` untouched; `0` Flyway violations |
| `W7-DB-003` | `P0` | DB | Business `V017`+`V018`: OCR columns, `mc_journal.ocr_document_id` composite FK, non-transactional `CONCURRENTLY` indexes | `PASS` | **`PASS`** | `V017` & `V018` (`-- flyway:executeInTransaction=false`) |
| `W7-DB-004` | `P1` | DB | Authority `V004`: `mapped_bank_ledger_id` & `mapped_bank_ledger_name` on `ma_gov_integration_profile` | `PASS` | **`PASS`** | `authority-migration/V004`; `V001..V003` untouched |
| `W7-SRV-001` | `P0` | Server | Auto-BRS SHA-256 dedup, Apache POI `.xlsx`/`.xls` parser, Clear Bank Date, All-Banks summary & `F12` query filters | `PASS` | **`PASS`** | `BankingAndBrsService`, `Wave7BankingOcrAndVaultParityUnitTest` (`15/15`) |
| `W7-SRV-002` | `P0` | Server | Auto-BRS Potential Matches (`Exact`/`Probable`/`Unmatched Bank`/`Unmatched Books`) & Accept/Reject/Unmatch | `PASS` | **`PASS`** | `BankingAndBrsService`, `BankingController`; `0` SQL-vs-DDL issues |
| `W7-SRV-003` | `P0` | Server | Create Single & Consolidated Multi-Entry Voucher from Bank Line(s) w/ Bill-Wise Allocations & Bank-Date stamp | `PASS` | **`PASS`** | `BankingAndBrsService.createVoucherFromBankLines`; `0` SQL-vs-DDL issues |
| `W7-SRV-004` | `P0` | Server | 7-Bucket Cheque Register, automatic `mc_cheque_leaf` VoucherService sync, overlap check, search & Cancel/Blank | `PASS` | **`PASS`** | `Wave7BankingOperationsService`, `VoucherService`; `0` SQL-vs-DDL issues |
| `W7-SRV-005` | `P0` | Server | CTS-2010 Cheque Printing geometry config, bank presets, pending-print queue & live A/c Payee Cheque PDF | `FAIL` | **`PASS`** | **`DEFECT-W7-001` CLOSED**: `mc_company` query fixed to `COALESCE(NULLIF(trim(mailing_name), ''), legal_name)` + unit regression test |
| `W7-SRV-006` | `P0` | Server | Cash & Cheque Deposit Slips, exact `2000..1` denomination persistence & printable PDF | `PASS` | **`PASS`** | `Wave7BankingOperationsService`, `DeterministicPdfPrintService` |
| `W7-SRV-007` | `P0` | Server | Post-Dated Summary (Current vs Projected Bank Balance) & atomic Regularize PDC -> Normal Posted Voucher | `PASS` | **`PASS`** | `Wave7BankingOperationsService`, `VoucherService` |
| `W7-SRV-008` | `P0` | Server | OCR Staging: `OCR_ENGINE` SPI gate, real confidence, edit overrides, duplicate detection, Draft/Posted multi-line GST convert, reject/archive | `FAIL` | **`PASS`** | **`DEFECT-W7-002` CLOSED**: `l.duty_head` + `'SGST_UTGST'` mapping fixed + unit regression test |
| `W7-SRV-009` | `P0` | Server | `SUPER_ADMIN` Vault: `X-Step-Up-Proof` alias, SPI allowlist status, credential version history, Connected Banking `bankLedgerId` & safe pull/payout | `PASS` | **`PASS`** | `GovernmentIntegrationController`, `GovernmentIntegrationService`, `Wave7BankingOperationsService` |
| `W7-SRV-010` | `P1` | Server | Deterministic Banking PDF slugs (`brs`, `cheque-register`, `cheque-print`, `deposit-slip`, `post-dated-summary`, `ocr-staging`) | `FAIL` | **`PASS`** | **`DEFECT-W7-001` CLOSED**: all 6 Wave 7 slugs incl. `cheque-print` verified SQL-clean |
| `W7-SRV-011` | `P1` | Server | Register 17 Wave 7 keyboard contexts & 33 commands in `UiPreferencesService` | `PASS` | **`PASS`** | `81` contexts / `258` commands 1:1 with Web & Swing |
| `W7-SRV-012` | `P2` | Server | Persist `bankingBrs` F12 configuration section in `CompanyService` | `PASS` | **`PASS`** | `CompanyService.java`, `CompanyF12ConfigDto` |
| `W7-WEB-001` | `P0` | Web | Banking routes, 7 tabs, `?view=` query params, Gateway `N` tree & `Alt+G` overlay wiring | `PASS` | **`PASS`** | `app.routes.ts`, `gateway`, `go-to-palette`, `erp-shell`, `banking-brs-workbench` |
| `W7-WEB-002` | `P0` | Web | Web Auto-BRS Workbench: Potential Matches 4-bucket UI, Accept/Reject/Unmatch, Excel import w/ dedup, `F12` Configure, live reload & PDF | `PASS` | **`PASS`** | `banking-brs-workbench.component.ts`, Vitest `13/13` |
| `W7-WEB-003` | `P0` | Web | Web Create Single & Consolidated Multi-Entry Bank Voucher modal w/ Bill-Wise Allocations | `FAIL` | **`PASS`** | **`DEFECT-W7-003` CLOSED**: `@if (billWiseRowIndex() !== null)` fixed + Row `0` `AGST_REF` Vitest regression test |
| `W7-WEB-004` | `P0` | Web | Web 7-Bucket Cheque Register + search + Cancel/Blank & CTS-2010 Cheque Printing Configurator + Queue + PDF | `FAIL` | **`PASS`** | **`DEFECT-W7-004` CLOSED**: `banking.service.ts:574-576` emits `printStatus=ALL` + Vitest regression test |
| `W7-WEB-005` | `P0` | Web | Web Deposit Slips Workbench (`N -> D`): Cash Denomination Breakdown (`2000..1`) & Cheque Deposit Slip + PDF | `PASS` | **`PASS`** | `banking-deposit-slips.component.ts`, `banking.service.ts` |
| `W7-WEB-006` | `P0` | Web | Web Post-Dated Summary (`N -> P`): Current vs Projected Balance & Regularize PDC + PDF | `PASS` | **`PASS`** | `banking-post-dated-summary.component.ts`, `banking.service.ts` |
| `W7-WEB-007` | `P0` | Web | Web OCR Document Staging: Air-gap badge, field editor/line items, duplicate alert, real confidence, Draft/Posted choice & Reject/Archive | `FAIL` | **`PASS`** | **`DEFECT-W7-005` CLOSED**: `CREDIT_NOTE`/`DEBIT_NOTE` voucher-type mapping fixed + Vitest regression test |
| `W7-WEB-008` | `P0` | Web | Web `SUPER_ADMIN` Vault RBAC isolation (`Alt+Z` leak fixed), 5-min step-up countdown, SPI allowlist banner, credential versions & audit detail | `PASS` | **`PASS`** | `erp-shell`, `app.routes.ts`, `government-integrations.component.ts` |
| `W7-WEB-009` | `P1` | Web | Web Connected Banking Bank-Ledger mapping & air-gap-safe Statement Pull / Payout Staging UI | `PASS` | **`PASS`** | `government-integrations.component.ts`, `banking.service.ts` |
| `W7-WEB-010` | `P1` | Web | Web `ShortcutCommandRegistry` Wave 7 commands, dedicated modal `contextId`s & `Alt+O`/`Alt+P` routing fixes | `PASS` | **`PASS`** | `0` unregistered IDs vs `UiPreferencesService` |
| `W7-SWG-001` | `P0` | Swing | Swing `superAdmin` session hydration, canonical `N -> B/C/D/P/O` mnemonics, `Alt+K`/`Alt+Z`/`Alt+G` RBAC gating | `PASS` | **`PASS`** | `DesktopSessionCoordinator`, `GatewayCascadeTree`, `MoneyCraftDesktopFrame` |
| `W7-SWG-002` | `P0` | Swing | Swing `DesktopApiClient` typed Wave 7 Banking, OCR & `SUPER_ADMIN` Vault DTOs/methods | `PASS` | **`PASS`** | `49` Banking + `14` Gov/Auth DTOs field-matched 100% with Server |
| `W7-SWG-003` | `P0` | Swing | Swing Auto-BRS Workbench (`BANKING:BRS` & `BANKING:BRS_SUMMARY`), `F12` Configure, Statement Import & 4-bucket Potential Matches | `PASS` | **`PASS`** | `ReportsWorkbenchPanel`, `BankingActionDialogs`, `BankingReportRenderer` |
| `W7-SWG-004` | `P0` | Swing | Swing Create Single & Consolidated Multi-Entry Bank Voucher dialog w/ Bill-Wise Allocations | `PASS` | **`PASS`** | `BankingActionDialogs.CreateVoucherFromBankLinesPanel`, `MoneyCraftDesktopFrame` |
| `W7-SWG-005` | `P0` | Swing | Swing 7-Bucket Cheque Register & CTS-2010 Cheque Printing Queue + Dimensions + PDF handoff | `FAIL` | **`PASS`** | **`DEFECT-W7-004` CLOSED**: `DesktopApiClient.java:5554-5556` emits `printStatus=ALL` + Swing wire-query assertion (`Wave7SwingBankingOcrAndVaultParityTest:468`) |
| `W7-SWG-006` | `P0` | Swing | Swing Deposit Slips Workbench (`BANKING:DEPOSIT_SLIP`) w/ Cash `2000..1` Denomination dialog & PDF print | `PASS` | **`PASS`** | `ReportsWorkbenchPanel`, `BankingActionDialogs.CashDenominationPanel` |
| `W7-SWG-007` | `P0` | Swing | Swing Post-Dated Summary (`BANKING:POST_DATED`) w/ Current vs Projected Balance & Regularize PDC dialog | `PASS` | **`PASS`** | `ReportsWorkbenchPanel`, `BankingActionDialogs.RegularizePdcPanel` |
| `W7-SWG-008` | `P0` | Swing | Swing Offline-First OCR Staging (`BANKING:OCR_STAGING`), Review/Edit, Draft/Posted Convert & Reject dialogs | `PASS` | **`PASS`** | `ReportsWorkbenchPanel`, `BankingActionDialogs`, `BankingReportRenderer` |
| `W7-SWG-009` | `P0` | Swing | Swing `SUPER_ADMIN` Connected Portals & Banking Vault (`AUDIT:GOV_INTEGRATIONS`) w/ Step-Up wipe, countdown, Tink staging, `202` probe & Connected Banking ops | `PASS` | **`PASS`** | `GovernmentVaultDialog`, `ReportsWorkbenchPanel`, `MoneyCraftDesktopFrame` |
| `W7-SWG-010` | `P1` | Swing | Swing `DesktopPrintCoordinator` Wave 7 Banking PDF slugs (`0` Trial Balance fallbacks) & native `PagePrintAdapter` handoff | `PASS` | **`PASS`** | `DesktopPrintCoordinator.resolveReportPdfSlug`, `MoneyCraftDesktopFrame` |
| `W7-SWG-011` | `P1` | Swing | Swing `DesktopCommandRegistry` & `InputMap`/`ActionMap` 33 commands / 17 contexts + `Alt+M` scoping | `PASS` | **`PASS`** | `0` unregistered IDs vs `UiPreferencesService`; `Wave7SwingBankingOcrAndVaultParityTest` `7/7 PASS` |
