# Wave 7 — Banking, Auto BRS, Cheque/Post-Dated, OCR Staging & `SUPER_ADMIN` Connected Portals Vault: Parity Gap Matrix

> **Audit Integrity Statement (`GEN-001`–`GEN-006`, `SEC-015`)**: Every gap below is derived strictly from auditing actual Flyway SQL migrations (`server/src/main/resources/db/`), Spring Boot 4.1 controllers/services/DTOs (`server/`), Angular 22 components/services/routes (`ui/`), and Java 25 Swing panels/client/registries (`desktop/`) against Wave 7 clean-room specifications ([WORKFLOW_SPEC.md](file:///Users/pushparaj/projects/Money_Craft/moneycraft-target/execution/parity/wave-07/WORKFLOW_SPEC.md) and [SHORTCUT_SPEC.md](file:///Users/pushparaj/projects/Money_Craft/moneycraft-target/execution/parity/wave-07/SHORTCUT_SPEC.md)). Zero application source files were modified.

---

## 1. Executive Summary & Prioritized Gap Totals

| Owning Layer | Gap ID Prefix | Primary Owner Agent(s) | `P0` Critical | `P1` High | `P2` Medium | Total Gaps |
|---|---|---|---:|---:|---:|---:|
| **Layer A: Dual-PG18 Schema (Expand-Only DDL)** | `W7-DB-*` | `mc-db-schema-architect` | 3 | 1 | 0 | **4** |
| **Layer B: Spring Boot 4.1 Server (`server/`)** | `W7-SRV-*` | `mc-spring-backend-engineer` | 9 | 2 | 1 | **12** |
| **Layer C: Angular 22 Signals Web (`ui/`)** | `W7-WEB-*` | `mc-angular-ux-engineer` | 8 | 2 | 0 | **10** |
| **Layer D: Java 25 Swing Desktop (`desktop/`)** | `W7-SWG-*` | `mc-swing-desktop-engineer` | 9 | 2 | 0 | **11** |
| **Wave 7 Grand Total** | — | — | **29** | **7** | **1** | **37** |

### Migration Requirement Determination
- **Business DB (`moneycraft_business`, `:55480`)**: **YES** — Expand-only `V017__wave7_banking_cheque_config_deposit_slips_and_ocr.sql` + non-transactional concurrent index `V018__wave7_banking_concurrent_indexes.sql` (`-- flyway:executeInTransaction=false` per `DDL-003`).
- **Authority DB (`moneycraft_authority`, `:55481`)**: **YES** — Small Expand-only `authority-migration/V004__authority_wave7_connected_banking_ledger_mapping.sql` adding nullable `mapped_bank_ledger_id` & `mapped_bank_ledger_name` to `ma_gov_integration_profile`.

### Top Systemic Findings Discovered by Actual Code Audit
1. **Every Swing Banking & Vault Screen Fails on Live Backend (`W7-SWG-001`..`010`)**:
   - `ReportsWorkbenchPanel.java:5021-5029` calls `api.getBrsReport(companyId, null, from, to)` for `BANKING:BRS`, `DEPOSIT_SLIP`, `PAYMENT_ADVICE`, and `POST_DATED` — passing **`bankLedgerId = null`** into a required `@RequestParam UUID bankLedgerId` -> **HTTP 400 Bad Request**!
   - `ReportsWorkbenchPanel.java:4328-4332` hardcodes `Map.of("bankName", "HDFC Bank", "fromLeaf", 100001, "toLeaf", 100050)` (missing `bankLedgerId` & wrong field names) -> **HTTP 422**.
   - `ReportsWorkbenchPanel.java:4337-4345` (`BANKING:OCR_STAGING`) calls `api.importBankStatement` with `Map.of("sourceFile", "statement-apr.csv")` -> wrong endpoint & **HTTP 422**.
   - `DesktopSessionCoordinator.java:203-217` **never parses `superAdmin` from `/api/v1/auth/me`**; `GatewayCascadeTree.java:293` leaks `D -> V -> G` (`AUDIT:GOV_INTEGRATIONS`) to all users; `DesktopApiClient.java:5542-5558` lacks step-up & all vault mutation endpoints; and `DesktopPrintCoordinator.java:203-256` silently prints **Trial Balance** when pressing `Ctrl+P` on any Banking screen!
2. **Critical Server Domain Gaps Across Banking, Cheque Sync, Deposit Slips, PDC & OCR (`W7-SRV-001`..`010`)**:
   - `VoucherService.java` **never marks `mc_cheque_leaf` as `'ISSUED'` or `'POST_DATED'`** on voucher post/alter (only clears `journal_id` on delete at line `2067`!), leaving all cheque leaves stuck `'AVAILABLE'` forever.
   - `BankingAndBrsService.java:328-362` never checks `file_sha256` for duplicate statement imports; line `1639-1643` falls `"EXCEL"` through to `parseCsv`; `autoMatchBrs` has zero `Probable`/`SUGGESTED` staging or accept/reject/unmatch; zero `Create Voucher from Bank Line(s)` (single or consolidated multi-entry with bill-wise allocations); zero `Deposit Slips` or `Post-Dated Summary / Regularize PDC` endpoints; zero `Cheque Printing` dimensions or Banking PDF slugs in `DeterministicPdfPrintService.java`; and `mapOcrRow` (`line 2057`) **hardcodes `confidencePct = "98.50"`** with zero OCR edit, duplicate invoice detection, reject/archive, `DRAFT` conversion, or `ocr_document_id` provenance!
3. **Web Banking Tabs Ignore `?view=` Params, Mislabel OCR Conversion & Leak `Alt+Z` Vault Menu (`W7-WEB-001`..`010`)**:
   - `gateway.component.ts:488-491` routes `N -> R/D/A` to `/app/banking/cheque-books?view=*`, which `banking-brs-workbench.component.ts` completely ignores; `N -> P` routes to generic exceptions without projected bank balance or PDC regularization.
   - `banking-brs-workbench.component.ts:348-355` forces typing a raw Bank Ledger UUID to create a cheque book; `manualReconcile` (`lines 1260-1268`) leaves BRS footer totals stale; OCR button says `"Approve & Convert to Draft"` (`line 520`) while server hardcodes `"POST"` (`BankingAndBrsService.java:1122`).
   - `erp-shell.component.ts:171, 3880-3890` exposes `Alt+Z -> G` (`Government Portal Profiles`) to non-`SUPER_ADMIN` users (RBAC visibility leak); `government-integrations.component.ts:3302-3328` discards `stepUpResp.expiresAt` so there is **no 5-minute step-up countdown badge**, no Connected Banking bank-ledger mapping, and no Connector SPI allowlist status panel!

---

## 2. Master Wave 7 Parity Status Matrix (`WF-BNK-001`..`WF-VAULT-004`)

| ID | Category | Reference Behavior | Server Status | Web (`ui/`) Status | Swing (`desktop/`) Status | Overall Status | Severity | Owner Agent(s) | Verification Test |
|---|---|---|---|---|---|---|---|---|---|
| `WF-BNK-001` | `WF` | Bank Ledger Selection, Manual BRS, Clear Bank Date & `F12` Configure | **PARTIAL** (no `F12` filters, no clear date, no all-banks summary) | **PARTIAL** (stale footer after set; no F12/clear) | **FAIL** (passes `bankLedgerId=null` -> 400!) | **FAIL** | `P0` | `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | `Wave7BankingBrsAndVaultIT`, `wave7-banking-vault.spec.ts`, `Wave7SwingBankingAndVaultParityTest` |
| `WF-BNK-002` | `WF` | Auto BRS Import (`Alt+O`): CSV / MT940 / CAMT.053 / Excel + Idempotent Dedup | **PARTIAL** (no dedup; `EXCEL` falls to CSV) | **PARTIAL** (no `EXCEL` format, no file picker/dedup badge) | **FAIL** (no import dialog; broken stub) | **FAIL** | `P0` | `mc-db-schema-architect`, `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | `ORACLE-BNK-001` |
| `WF-BNK-003` | `WF` | Auto BRS Potential Matches (`Exact`/`Probable`/`Unmatched Bank`/`Unmatched Books`) + Accept/Reject/Unmatch | **PARTIAL** (auto-commits all; zero accept/reject/unmatch) | **MISSING** (no 4-bucket summary or unmatch/reject) | **FAIL** (missing `bankLedgerId` -> 422) | **FAIL** | `P0` | `mc-db-schema-architect`, `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | `ORACLE-BNK-002` |
| `WF-BNK-004` | `WF` | Create Single & Consolidated Multi-Entry Bank Voucher + Bill-Wise (`AGST_REF`/`NEW_REF`/`ADVANCE`/`ON_ACCOUNT`) + Bank-Date Stamp | **MISSING** | **MISSING** | **MISSING** | **MISSING** | `P0` | `mc-db-schema-architect`, `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | `ORACLE-BNK-003` |
| `WF-BNK-005` | `WF` | Bank Reconciliation Summary & Statement PDF (`Ctrl+P`, `Ctrl+E`) | **MISSING** (no `brs` PDF slug) | **MISSING** | **FAIL** (prints Trial Balance!) | **FAIL** | `P1` | `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | `Wave7BankingBrsAndVaultIT` |
| `WF-BNK-006` | `WF` | Cheque Book Range, Auto Leaf Sync, 7-Bucket Cheque Register, Search & Cancel/Blank + Reason | **PARTIAL** (no voucher leaf sync, no 7 buckets, no status mutate) | **PARTIAL** (raw UUID input; no buckets/search/cancel) | **FAIL** (hardcoded `"HDFC Bank"` -> 422) | **FAIL** | `P0` | `mc-db-schema-architect`, `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | `ORACLE-BNK-004` |
| `WF-BNK-007` | `WF` | Cheque Printing Dimensions Config (`N -> C -> P`), Presets & Live A/c Payee PDF + Swing Print Handoff | **MISSING** | **MISSING** | **MISSING** | **MISSING** | `P0` | `mc-db-schema-architect`, `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | `ORACLE-BNK-004` |
| `WF-BNK-008` | `WF` | Cash Deposit Slip (Exact `2000..1` Denomination Breakdown) & Cheque Deposit Slip + PDF | **MISSING** | **MISSING** (`?view=deposit-slips` ignored!) | **FAIL** (calls BRS with `null` bank!) | **MISSING** | `P0` | `mc-db-schema-architect`, `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | `ORACLE-BNK-005` |
| `WF-BNK-009` | `WF` | Post-Dated Summary (`N -> P`): Current vs Projected Bank Balance & Regularize PDC -> Normal Posted Voucher + PDF | **MISSING** | **MISSING** (routes to generic exceptions) | **FAIL** (mis-keyed `S`; calls BRS with `null`!) | **MISSING** | `P0` | `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | `ORACLE-BNK-006` |
| `WF-OCR-001` | `WF` | Offline-First & Connector-Gated OCR Staging, Confidence Badge, Edit/Override Fields & Duplicate Invoice Detection | **BEHAVIOR_DRIFT** (hardcoded `"98.50"`; no edit/dup/OCR SPI) | **PARTIAL** (no edit/dup/line items/air-gap badge) | **FAIL** (calls `/statements/import` -> 422!) | **FAIL** | `P0` | `mc-db-schema-architect`, `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | `ORACLE-OCR-001` |
| `WF-OCR-002` | `WF` | Convert OCR -> Draft/Posted Purchase/Payment Voucher (`ocr_document_id` + `Idempotency-Key`) OR Reject/Archive w/ Reason | **PARTIAL** (hardcodes `POST`, 2 lines only, no reject/archive/provenance) | **BEHAVIOR_DRIFT** (says "Draft" but posts; no reject) | **MISSING** (no client API or UI) | **FAIL** | `P0` | `mc-db-schema-architect`, `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | `ORACLE-OCR-001` |
| `WF-VAULT-001` | `WF` | Strict `SUPER_ADMIN` RBAC Isolation & 5-Min Step-Up Auth Proof (`X-Step-Up-Proof`) + Countdown Badge | **PARTIAL** (`X-Step-Up-Intent` only, no `X-Step-Up-Proof` alias) | **BEHAVIOR_DRIFT** (`Alt+Z` leaks menu; drops `expiresAt` countdown!) | **FAIL** (`superAdmin` never parsed; `D->V->G` leaks; zero step-up!) | **FAIL** | `P0` | `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | `ORACLE-VAULT-001` |
| `WF-VAULT-002` | `WF` | Write-Only Tink AEAD Secret Custody, Credential Rotation & Metadata Version History (`GOV-D01..39` + 5 Banks) | **PARTIAL** (core Tink works; no version history readback endpoint) | **PARTIAL** (good write-only form; no version history / audit detail) | **MISSING** (0 mutation APIs, throws away GET response!) | **PARTIAL** | `P0` | `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | `ORACLE-VAULT-001` |
| `WF-VAULT-003` | `WF` | Disabled-by-Default Outbound Connector SPI, Egress Allowlist Status & Safe `202` Async Probe | **PARTIAL** (`202` probe works; no SPI allowlist status endpoint) | **PARTIAL** (probe works; no SPI/allowlist posture banner) | **MISSING** | **PARTIAL** | `P1` | `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | `ORACLE-VAULT-001` |
| `WF-VAULT-004` | `WF` | Connected Banking Account-to-Bank-Ledger Mapping (`ICICI_CIB`, `HDFC_CBX`, `AXIS_CORP`, `SBI_CMP`, `AGGREGATOR_PAYOUT`) + Statement Pull / Payout Staging | **MISSING** | **MISSING** | **MISSING** | **MISSING** | `P1` | `mc-db-schema-architect`, `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | `ORACLE-VAULT-002` |
| `MENU-W7-001..026` & `KEY-BNK/OCR/VAULT` | `MENU/KEY` | 3-Level `N -> B/C/D/P/O`, `Alt+G`, `Alt+K/Z/O/P`, `UiPreferencesService` Registry & Collision-Safe Shortcuts | **PARTIAL** (missing 17 contexts & 33 commands in `UiPreferencesService`) | **PARTIAL** (borrowed `ledger.create`; `Alt+Z` leak; missing routes) | **FAIL** (wrong `N` mnemonics; `Alt+M` drift; missing `Alt+G` & `Alt+P`) | **FAIL** | `P1` | `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | `SHORTCUT_SPEC.md` §4 & Playwright/Swing shortcut tests |

---

## 3. Detailed Gap Ledger — Layer A: Dual-PG18 Schema Migrations (`W7-DB-*`)

### `W7-DB-001` — Business DB `V017`: New Tenant-Isolated Tables for Cheque Print Config, Cash Deposit Slips & Connected Banking Staging
- **Severity**: `P0` | **Owner**: `mc-db-schema-architect` | **Workflows**: `WF-BNK-007`, `WF-BNK-008`, `WF-VAULT-004`
- **Evidence**:
  - `server/src/main/resources/db/migration/V007__banking_brs_payroll_and_ocr_staging.sql:19-111` — contains `mc_cheque_book` & `mc_cheque_leaf` only; zero table for cheque geometry dimensions, cash deposit slip denominations, or connected banking staging.
  - `server/src/main/resources/db/migration/V015__wave5_company_print_config.sql:19-81` — stores company-level invoice/PO print config, not per-bank-ledger cheque mm coordinates.
- **Target Behavior & Acceptance Criteria**:
  1. Create `mc_cheque_print_config` (`PK(company_id, bank_ledger_id)`, composite FK to `mc_ledger(company_id, id)`, exact `numeric` mm dimension/coordinate checks `> 0`, `template_code` CHECK, `ENABLE + FORCE RLS`, `mc_app_runtime` `SELECT, INSERT, UPDATE`).
  2. Create `mc_cash_deposit_slip` (`PK(company_id, id)`, composite FKs to `mc_journal` & `mc_ledger`, non-negative integer `denom_2000..denom_1`, exact arithmetic `CHECK (total_amount = 2000*denom_2000 + ... + 1*denom_1)`, `ENABLE + FORCE RLS`).
  3. Create `mc_connected_bank_payout_staging` (`PK(company_id, id)`, composite FKs to `mc_ledger` & optional `mc_journal`, `provider_code`, `operation_type`, `amount` `MCJ1-DATA-01` check, `status` CHECK, `ENABLE + FORCE RLS`).
  4. Must pass `python3 tools/verify_flyway_backward_compat.py` with `0` violations.

### `W7-DB-002` — Business DB `V017`: Expand-Only `mc_cheque_leaf`, `mc_bank_statement_line` & `mc_brs_match` Lifecycle Columns
- **Severity**: `P0` | **Owner**: `mc-db-schema-architect` | **Workflows**: `WF-BNK-003`, `WF-BNK-004`, `WF-BNK-006`, `WF-BNK-007`
- **Evidence**:
  - `V007:88-90` — `chk_mc_cheque_leaf_status` allows only `('AVAILABLE','ISSUED','BLANK_CANCELLED','SPOILED','POST_DATED')` (omits `'BLANK'` & `'CANCELLED'` and lacks `printed_at`/`printed_by`/`cancel_reason`/`cancelled_at`/`cancelled_by`).
  - `V007:241-274` — `mc_bank_statement_line` lacks `created_journal_id` & `ignored_reason`.
  - `V007:297-328` — `mc_brs_match` lacks `match_state` (`SUGGESTED`/`CONFIRMED`/`REJECTED`/`UNMATCHED`), `rejected_reason`, and `'AUTO_PROBABLE'`/`'VOUCHER_CREATED'` in `chk_mc_brs_match_method`.
- **Target Behavior & Acceptance Criteria**:
  1. Using `SET LOCAL lock_timeout = '3s'` and `NOT VALID` + `VALIDATE CONSTRAINT` (`DDL-004`, `DDL-005`), add nullable columns and strict superset `CHECK` constraints preserving every existing `V007` enum value.
  2. Add composite tenant FK `fk_mc_bank_stmt_line_created_journal FOREIGN KEY (company_id, created_journal_id) REFERENCES mc_journal (company_id, id) NOT VALID` + `VALIDATE`.

### `W7-DB-003` — Business DB `V017` + `V018`: Expand-Only OCR Staging Enhancements, `mc_journal.ocr_document_id` Provenance & Concurrent Indexes
- **Severity**: `P0` | **Owner**: `mc-db-schema-architect` | **Workflows**: `WF-BNK-002`, `WF-OCR-001`, `WF-OCR-002`
- **Evidence**:
  - `V007:453-513` — `mc_imported_doc_staging` lacks `confidence_pct`, `rejection_reason`, `duplicate_of_journal_id`, `duplicate_of_doc_id`, `extracted_line_items_json`, per-head GST amounts, `conversion_mode`, and `'REJECTED'`/`'ARCHIVED'` statuses.
  - `V002` / `V012` — `mc_journal` has no `ocr_document_id` FK column.
- **Target Behavior & Acceptance Criteria**:
  1. In `V017`: add OCR columns & superset status `CHECK` (`'EXTRACTED_PENDING_REVIEW','IN_REVIEW','APPROVED_CONVERTED','REJECTED','REJECTED_DUPLICATE','ARCHIVED','FAILED'`), plus nullable `mc_journal.ocr_document_id` with composite FK to `mc_imported_doc_staging (company_id, id)` (`NOT VALID` + `VALIDATE`).
  2. In `V018__wave7_banking_concurrent_indexes.sql` (`-- flyway:executeInTransaction=false` per `DDL-003`): create `CONCURRENTLY` indexes `idx_mc_bank_stmt_import_sha`, `idx_mc_journal_ocr_doc`, and `idx_mc_imported_doc_dup_inv`.

### `W7-DB-004` — Authority DB `V004`: Connected Banking Bank-Ledger Mapping Columns on `ma_gov_integration_profile`
- **Severity**: `P1` | **Owner**: `mc-db-schema-architect` | **Workflows**: `WF-VAULT-002`, `WF-VAULT-004`
- **Evidence**:
  - `server/src/main/resources/db/authority-migration/V003__authority_v110_preferences_govconfig_and_native_auth.sql:112-191` — `ma_gov_integration_profile` binds `company_id` & `registration_ref` (`BANK_CORP_ID`) but has zero `mapped_bank_ledger_id` / `mapped_bank_ledger_name` column.
- **Target Behavior & Acceptance Criteria**:
  1. Add `authority-migration/V004__authority_wave7_connected_banking_ledger_mapping.sql` (`SET LOCAL lock_timeout = '3s'`) adding nullable `mapped_bank_ledger_id uuid` and `mapped_bank_ledger_name varchar(160)` to `ma_gov_integration_profile`.
  2. Pass `verify_flyway_backward_compat.py` across both migration streams.

---

## 4. Detailed Gap Ledger — Layer B: Spring Boot 4.1 Server (`W7-SRV-*`)

### `W7-SRV-001` — Auto-BRS Idempotent Statement Deduplication, True Excel (`.xlsx`/`.xls`) Parser, Clear Bank Date, All-Banks Summary & `F12` BRS Query Filters
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflows**: `WF-BNK-001`, `WF-BNK-002`, `ORACLE-BNK-001`
- **Evidence (`file:line`)**:
  - `server/src/main/java/com/raster/moneycraft/banking/service/BankingAndBrsService.java:328-362` — computes `file_sha256` and inserts unconditionally (duplicate lines on re-import!).
  - `BankingAndBrsService.java:1639-1643` — `"EXCEL"` falls into `default -> parseCsv(rawText, req)` instead of Apache POI workbook parsing!
  - `BankingController.java:73-81` & `BankingAndBrsService.java:1282` — `GET /banking/brs` lacks `fromDate`, `toDate`, `includeReconciled`, `showRemarks`, `showFavouringName`; always filters `bankers_date IS NULL OR bankers_date > asOfDate`.
  - `BankingAndBrsService.java:567-574` — `manualReconcileBrs` rejects `bankersDate == null` with 422 (impossible to clear bank date!).
- **Acceptance Criteria**:
  1. Check existing `(company_id, bank_ledger_id, file_sha256)` on `POST /banking/statements/import`; if duplicate, return existing import metadata with `duplicateDetected = true` and `0` newly inserted lines.
  2. Implement Apache POI `.xlsx`/`.xls` parsing (`base64Content` or raw CSV fallback) with exact `BigDecimal` amounts & running-balance mismatch count.
  3. Add `GET /banking/brs/summary` (all `Bank Accounts` & `Bank OD A/c` ledgers summary), extend `GET /banking/brs` with `fromDate`, `toDate`, `includeReconciled`, `showRemarks`, `showFavouringName`, and support `clearBankDate = true` in `PUT /banking/brs/reconcile`.
- **Verification**: Real PG18 test asserting `ORACLE-BNK-001` (CSV, MT940, CAMT.053, real POI `.xlsx` bytes, duplicate re-import = `0` extra rows, `includeReconciled=true`, and clear bank date).

### `W7-SRV-002` — Auto-BRS Potential Matches Engine (`Exact` / `Probable` / `Unmatched Bank` / `Unmatched Books`) & Accept / Reject / Unmatch Endpoints
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflows**: `WF-BNK-003`, `ORACLE-BNK-002`
- **Evidence (`file:line`)**:
  - `BankingAndBrsService.java:469-531` — auto-commits both Pass 1 and Pass 2 straight to `'RECONCILED'`/`'AUTO_MATCHED'`; zero `'SUGGESTED'` staging or `potential-matches` / `accept` / `reject` / `unmatch` endpoints in `BankingController.java`.
- **Acceptance Criteria**:
  1. Preserve existing default behavior of `POST /banking/brs/auto-match` (non-regression for `ReportingBankingMigrationExchangeAndPdfTest.java:1085-1105`) AND support `stageProbableAsSuggested = true` staging Pass 2 matches as `mc_brs_match.match_state = 'SUGGESTED'` & `mc_bank_statement_line.match_status = 'SUGGESTED'`.
  2. Add `GET /banking/brs/potential-matches`, `POST /banking/brs/matches/{matchId}/accept`, `POST /banking/brs/matches/{matchId}/reject`, and `DELETE /banking/brs/matches/{matchId}` (atomic unmatch restoring `bankers_date = NULL`, `reconciliation_status = 'UNRECONCILED'`, `match_status = 'UNMATCHED'`, and updating `matched_lines` + audit event).
- **Verification**: Real PG18 test verifying `ORACLE-BNK-002` + non-regression of `ReportingBankingMigrationExchangeAndPdfTest`.

### `W7-SRV-003` — Create Single & Consolidated Multi-Entry Voucher from Unreconciled Bank Line(s) with Bill-Wise Allocations & Bank-Date Stamping
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflows**: `WF-BNK-004`, `ORACLE-BNK-003`
- **Evidence (`file:line`)**:
  - `BankingController.java:1-164` & `BankingAndBrsService.java:1-2386` — ZERO endpoint or service method to create a single or consolidated voucher from bank statement line(s).
- **Acceptance Criteria**:
  1. Implement `POST /api/v1/companies/{companyId}/banking/brs/create-voucher` accepting `statementLineIds[]` (1..N `UNMATCHED` lines), `voucherTypeName` (`Payment`/`Receipt`/`Contra`), `voucherDate`, `narration`, and `allocations[]` (`ledgerId`, `amount`, optional `billAllocations[]` supporting `AGST_REF`/`NEW_REF`/`ADVANCE`/`ON_ACCOUNT`, optional `costAllocations[]`).
  2. Enforce exact `BigDecimal` sum equality (`SUM(allocations) == SUM(selected bank lines)`), lock selected `mc_bank_statement_line` rows `FOR UPDATE`, reject already-reconciled lines (`409`), post balanced voucher via `VoucherService` with `Idempotency-Key`, automatically stamp `mc_bank_allocation.bankers_date` & `reconciliation_status = 'AUTO_MATCHED'`, link all selected statement lines (`match_status = 'VOUCHER_CREATED'`, `created_journal_id`), and return updated `BrsSummaryDto`.
- **Verification**: Real PG18 test asserting `ORACLE-BNK-003` (2 bank lines merged into 1 Payment voucher with 2 `AGST_REF` bill settlements, open bills reduced to `0.00`, `bankers_date` stamped, BRS diff `₹ 0.00`).

### `W7-SRV-004` — Cheque Register 7-Bucket Engine, Automatic `mc_cheque_leaf` Voucher Sync, Search & Cancel/Blank Mutation
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflows**: `WF-BNK-006`, `ORACLE-BNK-004`
- **Evidence (`file:line`)**:
  - `VoucherService.java:2067, 3939-3963` — `VoucherService` inserts `mc_bank_allocation` but NEVER updates `mc_cheque_leaf` to `'ISSUED'`/`'POST_DATED'` on create/alter/post (only nulls `journal_id` on delete!).
  - `BankingController.java:36-61` — only `listChequeBooks`, `createChequeBook`, `listChequeLeaves`; zero overlap check, zero 7-bucket register, zero search, zero mark cancelled/blank endpoint.
- **Acceptance Criteria**:
  1. Reject overlapping cheque ranges on the same `bankLedgerId` (`409 MC-BNK-CHEQUE-RANGE-OVERLAP`) in `createChequeBook`.
  2. Hook `VoucherService` post/alter/cancel/delete to synchronize matching `mc_cheque_leaf` rows (`ISSUED`, `POST_DATED`, `CANCELLED`, or back to `AVAILABLE` on draft delete/cheque-number change).
  3. Add `GET /banking/cheques/register` computing exact counts & drill-down rows for all 7 buckets (`AVAILABLE`, `UNRECONCILED`, `RECONCILED`, `BLANK`, `CANCELLED`, `POST_DATED`, `OUT_OF_RANGE`) with `bankLedgerId`, `status`, `search`, `fromNumber`, `toNumber`, `minAmount`, `maxAmount` filters.
  4. Add `PUT /banking/cheques/leaves/{leafId}/status` supporting `CANCELLED`/`BLANK`/`SPOILED` with mandatory `reason` (`>= 3` chars), rejecting already-issued leaves (`409`), and recording `MC-AUDIT-2` event.
- **Verification**: Real PG18 test asserting `ORACLE-BNK-004` across all 7 buckets including `OUT_OF_RANGE`.

### `W7-SRV-005` — Cheque Printing Geometry Config, Bank Template Presets & Live A/c Payee Cheque PDF Endpoint
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflows**: `WF-BNK-007`, `ORACLE-BNK-004`
- **Evidence (`file:line`)**:
  - `BankingController.java` & `PrintPdfController.java` & `DeterministicPdfPrintService.java` — ZERO cheque printing config CRUD, bank presets, or A/c Payee cheque PDF rendering.
- **Acceptance Criteria**:
  1. Add `GET /banking/cheques/print-config/{bankLedgerId}` & `PUT /banking/cheques/print-config/{bankLedgerId}` backed by `mc_cheque_print_config` with CTS-2010 presets (`CTS_2010_STANDARD`, `HDFC_CTS_2010`, `ICICI_CTS_2010`, `SBI_CTS_2010`, `AXIS_CTS_2010`, `CUSTOM`) and strict mm bounds checks.
  2. Add `GET /banking/cheques/pending-print` & `POST /banking/cheques/print-pdf` (and `POST /reports/cheque-print/pdf`) generating exact mm-scaled PDF (`widthMm x heightMm`), diagonal parallel `A/C PAYEE ONLY` crossing when `crossAccountPayee = true`, `DDMMYYYY` date digits, `IndianAmountInWords`, formatted figures, stamping `printed_at`/`printed_by`, and logging `CHEQUE_PRINTED` audit event.
- **Verification**: Real PG18 + PDFBox byte inspection test verifying valid `%PDF-`, custom CTS-2010 page box dimensions, payee/amount-in-words text, and `printed_at` timestamp update.

### `W7-SRV-006` — Cash & Cheque Deposit Slips Service, Exact Denomination Persistence & Printable PDF
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflows**: `WF-BNK-008`, `ORACLE-BNK-005`
- **Evidence (`file:line`)**:
  - `BankingController.java` & `BankingAndBrsService.java` — ZERO Deposit Slip endpoints or denomination persistence anywhere in `server/`.
- **Acceptance Criteria**:
  1. Add `GET /banking/deposit-slips?type={CASH|CHEQUE}&bankLedgerId={id}&fromDate={from}&toDate={to}` returning itemized Cheque Deposit Slip rows (bank/branch/instrument/date/amount) or Cash Deposit Slip rows (with persisted `mc_cash_deposit_slip` denominations & reconciliation status).
  2. Add `PUT /banking/deposit-slips/cash/{journalId}/denominations` validating non-negative integer counts for `2000`/`500`/`200`/`100`/`50`/`20`/`10`/`5`/`2`/`1` via exact `BigDecimal` sum equal to voucher cash deposit total (`422 MC-BNK-DENOM-TOTAL-MISMATCH` on variance).
  3. Add `POST /reports/deposit-slip/pdf` generating printable Cash/Cheque Pay-In Slip PDF.
- **Verification**: Real PG18 test asserting `ORACLE-BNK-005` (exact match persists & produces PDF; mismatch returns `422`).

### `W7-SRV-007` — Post-Dated Summary (Current vs Projected Bank Balance) & Regularize / Convert PDC to Normal Posted Voucher
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflows**: `WF-BNK-009`, `ORACLE-BNK-006`
- **Evidence (`file:line`)**:
  - `BankingController.java` & `VoucherController.java` — ZERO `/banking/post-dated-summary` or `/banking/post-dated/{voucherId}/regularize` endpoints (PDCs exist in `mc_journal.is_post_dated` since `V012`, but can only be viewed in generic Exceptions report without projected balance or regularization!).
- **Acceptance Criteria**:
  1. Add `GET /banking/post-dated-summary?ledgerId={optional}&fromDate={from}&toDate={to}&status={ALL|DUE|FUTURE}` computing exact `currentBookBalance`, `pendingPdcDr`, `pendingPdcCr`, `projectedBalance = currentBookBalance + pendingPdcDr - pendingPdcCr`, and itemized PDC rows with running projected balance.
  2. Add `POST /banking/post-dated/{voucherId}/regularize` (with `Idempotency-Key` & `{ effectivePostingDate, narration? }`): verifies voucher is `is_post_dated = true` and `status = 'POSTED'` (not `CANCELLED`), validates target period `OPEN`, atomically flips `is_post_dated = false`, sets `effective_date`, inserts balanced `mc_entry` rows satisfying `fn_assert_journal_balanced()`, ensures `mc_bank_allocation`, transitions linked `mc_cheque_leaf` `POST_DATED -> ISSUED`, computes GST allocations if applicable, appends `mc_edit_log_version` (`ALTER`) + `PDC_REGULARIZED` audit event.
  3. Add `POST /reports/post-dated-summary/pdf`.
- **Verification**: Real PG18 test asserting `ORACLE-BNK-006` (Trial Balance before/after regularization, `mc_entry` double-entry balance, `mc_cheque_leaf` transition, and PDF bytes).

### `W7-SRV-008` — OCR Document Staging Complete Lifecycle: Connector-Gated `OCR_ENGINE` SPI, Real Confidence, Field Override, Duplicate Detection, Multi-Line Draft/Posted Conversion & Reject/Archive
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflows**: `WF-OCR-001`, `WF-OCR-002`, `ORACLE-OCR-001`
- **Evidence (`file:line`)**:
  - `BankingAndBrsService.java:2057` — hardcodes `"98.50"` for `confidencePct`!
  - `BankingAndBrsService.java:881-997` — never checks `OutboundConnectorRegistry` (no `OCR_ENGINE` bean in `StatutoryConnectorConfiguration.java`), zero duplicate invoice detection, zero `PUT /ocr-staging/documents/{docId}` edit endpoint, zero `POST .../reject` endpoint.
  - `BankingAndBrsService.java:1112-1159` — `approveAndConvertOcrDocument` hardcodes `"POST"` (`line 1122`, ignoring Draft choice!), creates only 2 flat `AS_VOUCHER` lines (dropping GST/HSN/line items), and never populates `mc_journal.ocr_document_id` or enforces `Idempotency-Key`.
- **Acceptance Criteria**:
  1. Register disabled-by-default `OCR_ENGINE` adapter in `StatutoryConnectorConfiguration.java`; return `503 MC-CONNECTOR-DISABLED` if `useExternalOcrConnector = true` while air-gapped.
  2. Persist & return real `confidencePct`, `lineItems[]` (HSN/tax), `cgst/sgst/igst/cess` breakdown, and automatic duplicate supplier invoice detection (`duplicateOfJournalId`, `duplicateOfDocId`).
  3. Add `PUT /banking/ocr-staging/documents/{docId}` (edit/override fields with exact `BigDecimal` & GSTIN check) and `POST /banking/ocr-staging/documents/{docId}/reject` (`REJECTED`/`REJECTED_DUPLICATE`/`ARCHIVED` + mandatory reason).
  4. Upgrade `POST /banking/ocr-staging/documents/{docId}/approve-convert` to honor `conversionMode` (`DRAFT` | `POSTED`), `Idempotency-Key`, multi-line GST duty ledgers, duplicate override guard (`409`), and bidirectional `mc_journal.ocr_document_id` provenance!
- **Verification**: Real PG18 test asserting `ORACLE-OCR-001`.

### `W7-SRV-009` — `SUPER_ADMIN` Vault Enhancements: `X-Step-Up-Proof` Alias, SPI Allowlist Status, Credential Version History, Connected Banking `bankLedgerId` Binding & Safe Statement Pull / Payout Staging
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflows**: `WF-VAULT-001`..`WF-VAULT-004`, `ORACLE-VAULT-001`, `ORACLE-VAULT-002`
- **Evidence (`file:line`)**:
  - `GovernmentIntegrationController.java:54, 85, 105, 125, 156, 176` — accepts `X-Step-Up-Intent` only (not `X-Step-Up-Proof` alias).
  - `GovernmentIntegrationService.java:69-87` — `ALLOWED_UPSERT_KEYS` omits `bankLedgerId`; zero endpoint exposing `OutboundConnectorRegistry` enabled posture / `egressHostnameAllowlist` or credential version history metadata; zero Connected Banking statement pull or payment instruction staging endpoints.
- **Acceptance Criteria**:
  1. Accept BOTH `X-Step-Up-Proof` and `X-Step-Up-Intent` headers (backward compatible with existing tests).
  2. Admit optional `bankLedgerId` in `ALLOWED_UPSERT_KEYS` strictly for `CONNECTED_BANKING` profiles, verifying `mc_ledger` belongs to `companyId` under `Bank Accounts`/`Bank OD A/c` (`422 MC-GOV-BANK-LEDGER-MISMATCH` otherwise) while retaining strict closed-schema `400 MC-GOV-UNKNOWN-FIELD` on any unknown key!
  3. Add `SUPER_ADMIN`-only `GET /api/v1/admin/outbound-connectors/status` (returns `connectorSpiEnabled`, `egressHostnameAllowlist`, registered descriptors) and `GET /api/v1/admin/government-integration-profiles/{profileId}/credential-versions` (non-secret metadata history only — zero secrets/ciphertexts!).
  4. Add air-gap-safe Connected Banking endpoints: `POST /api/v1/companies/{companyId}/banking/connected/{profileId}/pull-statement`, `POST /api/v1/companies/{companyId}/banking/connected/{profileId}/stage-payout`, and `GET /api/v1/companies/{companyId}/banking/connected/{profileId}/staging`.
- **Verification**: Real PG18 test asserting `ORACLE-VAULT-001`, `ORACLE-VAULT-002`, and non-regression of `V110PreferencesGovConfigAndNativePkceTest`.

### `W7-SRV-010` — Wave 7 Deterministic Banking PDF Slugs (`brs`, `cheque-print`, `deposit-slip`, `post-dated-summary`) in `PrintPdfController` & `DeterministicPdfPrintService`
- **Severity**: `P1` | **Owner**: `mc-spring-backend-engineer` | **Workflows**: `WF-BNK-005`, `WF-BNK-007`, `WF-BNK-008`, `WF-BNK-009`
- **Evidence (`file:line`)**:
  - `DeterministicPdfPrintService.java:482-1420` — handles Wave 5 & Wave 6 slugs only; zero `brs`, `cheque-print`, `deposit-slip`, or `post-dated-summary` cases.
- **Acceptance Criteria**:
  1. Add `brs`, `cheque-print`, `deposit-slip`, and `post-dated-summary` to `DeterministicPdfPrintService.printReportPdf` and extend `PrintPdfController` / `PrintDtos.ReportPrintRequest` with optional `bankLedgerId`, `includeReconciled`, `slipType`, `journalIds`, `omitDate`.
  2. Enforce Brand Identity `v0.2.0` typography (`Manrope 4.505` `tnum` on `₹` amounts, `JetBrains Mono 2.304` dotted zero on cheque/UTR/voucher codes).

### `W7-SRV-011` — Register All Wave 7 Keyboard Contexts (17) & Commands (33) in `UiPreferencesService`
- **Severity**: `P1` | **Owner**: `mc-spring-backend-engineer` | **Workflows**: `SHORTCUT_SPEC.md` §4
- **Evidence (`file:line`)**:
  - `server/src/main/java/com/raster/moneycraft/foundation/preferences/UiPreferencesService.java:87-383` — omits all 17 Wave 7 `banking.*` / `government.*` contexts and 33 commands listed in `SHORTCUT_SPEC.md` §4.
- **Acceptance Criteria**:
  1. Add all 17 contexts to `ADMITTED_KEYBOARD_CONTEXTS` and all 33 commands to `ADMITTED_KEYBOARD_COMMANDS`.
  2. Verify `PATCH /api/v1/me/ui-preferences` accepts valid Wave 7 overrides while still rejecting unknown contexts/commands with `400`.

### `W7-SRV-012` — Persist `BANKING_BRS` `F12` Configuration Section in `CompanyF12ConfigService`
- **Severity**: `P2` | **Owner**: `mc-spring-backend-engineer` | **Workflows**: `WF-BNK-001`
- **Evidence (`file:line`)**:
  - `V010__f11_f12_dynamic_feature_and_config_engine.sql:32` — `mc_company.f12_config` JSONB store exists, but `CompanyF12ConfigService` lacks typed defaults for `BANKING_BRS` (`includeReconciled`, `showRemarks`, `showFavouringName`, `defaultDateToleranceDays`, `autoStageProbableMatches`).
- **Acceptance Criteria**:
  1. Expose and persist `bankingBrs` section inside `GET/PUT /api/v1/companies/{companyId}/f12-config` with deterministic defaults (`includeReconciled=false`, `showRemarks=true`, `showFavouringName=true`, `defaultDateToleranceDays=5`, `autoStageProbableMatches=true`).

---

## 5. Detailed Gap Ledger — Layer C: Angular 22 Signals Web (`W7-WEB-*`)

### `W7-WEB-001` — Banking Routes, Tabs, `?view=` Query Param Deep-Links, Gateway `N` Tree & `Alt+G` Overlay Wiring
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflows**: `MENU-W7-001..008`, `MENU-W7-019..026`
- **Evidence (`file:line`)**:
  - `ui/src/app/features/banking/banking.models.ts:8` & `banking-brs-workbench.component.ts:56-93, 1109-1117` — only 4 tabs (`BRS`, `CHEQUE_BOOKS`, `OCR_QUEUE`, `PAYROLL`); completely ignores `?view=` query params!
  - `ui/src/app/shell/gateway.component.ts:485-494` — `N -> D` (`Deposit Slips`) and `N -> R` (`Cheque Register`) link to `/app/banking/cheque-books?view=*` (ignored!); `N -> P` links to `/app/reports/exceptions?type=POST_DATED_VOUCHERS`.
  - `ui/src/app/app.routes.ts:300-338`, `go-to-palette.component.ts:55-57`, `erp-shell.component.ts:1119-1140` — missing routes, Go To entries, and `Alt+G` overlay cases for `cheque-printing`, `deposit-slips`, `post-dated-summary`, and `admin/government-integrations`.
- **Acceptance Criteria**:
  1. Add `CHEQUE_PRINTING`, `DEPOSIT_SLIPS`, `POST_DATED` tabs & routes (`/app/banking/cheque-printing`, `/app/banking/deposit-slips`, `/app/banking/post-dated-summary`), plus honor `?view=register|printing|deposit-slips|summary` query params cleanly.
  2. Update `gateway.component.ts` `N` menu (`N -> B`, `N -> C` with `R` Register & `P` Printing, `N -> D`, `N -> P`, `N -> O`, `N -> Y`), `go-to-palette.component.ts`, and `erp-shell.component.ts` `Alt+G` overlay `@switch`!

### `W7-WEB-002` — Web Auto-BRS Workbench: Potential Matches 4-Bucket Summary, Accept/Reject/Unmatch, Excel Import w/ Dedup Badge, `F12` Configure, Live Balance Reload & PDF Print
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflows**: `WF-BNK-001`, `WF-BNK-002`, `WF-BNK-003`, `WF-BNK-005`
- **Evidence (`file:line`)**:
  - `banking-brs-workbench.component.ts:103-334, 651-730` — no `EXCEL` format or file upload, no duplicate warning, no 4-bucket Potential Matches (`Exact`/`Probable`/`Unmatched Bank`/`Unmatched Books`), no Accept/Reject/Unmatch buttons, no `F12` Configure modal, no Clear Bank Date, no BRS PDF print/export.
  - `banking-brs-workbench.component.ts:1260-1268` — `manualReconcile` filters local list without reloading server balances (stale BRS footer totals!).
- **Acceptance Criteria**:
  1. Add All-Banks BRS Summary toggle, Bank Ledger dropdown (`Bank Accounts`/`Bank OD`), `F12` Configure BRS modal, file-upload + paste statement import (`CSV`, `MT940`, `CAMT_053`, `EXCEL`) showing duplicate detection badge, 4-bucket Potential Matches UI with Accept (`Alt+A`), Reject (`Alt+R`), Unmatch (`Alt+U`), inline Clear Bank Date, live server summary update after manual reconcile, and `Ctrl+P` / `Ctrl+E` BRS PDF download.

### `W7-WEB-003` — Web Create Single & Consolidated Multi-Entry Bank Voucher Modal with Bill-Wise Allocations
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflows**: `WF-BNK-004`, `ORACLE-BNK-003`
- **Evidence (`file:line`)**:
  - `banking-brs-workbench.component.ts:253-295` — Unmatched Statement Lines table is strictly read-only with zero row selection checkboxes and zero voucher creation modal.
- **Acceptance Criteria**:
  1. Add `Space` / `Ctrl+Space` multi-selection checkboxes on `Unmatched in Bank` rows + `Create Voucher (Alt+C)` / `Consolidate Selected -> Voucher (Alt+V)` buttons.
  2. Build `banking.brsCreateVoucher` modal with multi-party/expense allocation rows, inline `BillAllocationPopoverComponent` (`AGST_REF`/`NEW_REF`/`ADVANCE`/`ON_ACCOUNT`), `ExactDecimal` running balance diff (`Diff == ₹ 0.00`), `Idempotency-Key`, and immediate BRS refresh showing stamped `bankers_date`.

### `W7-WEB-004` — Web Cheque Register (7 Buckets + Search + Cancel/Blank) & Cheque Printing Configurator + Live A/c Payee PDF
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflows**: `WF-BNK-006`, `WF-BNK-007`, `ORACLE-BNK-004`
- **Evidence (`file:line`)**:
  - `banking-brs-workbench.component.ts:346-356` — raw UUID text input (`cb-bank-id-input`) for Bank Ledger!
  - `banking-brs-workbench.component.ts:403-453` — shows only flat leaf chips (`AVAILABLE` etc.) with zero 7-bucket counts, zero search, zero Cancel/Blank action, zero Cheque Printing dimensions UI or PDF preview.
- **Acceptance Criteria**:
  1. Replace raw UUID input with Bank Ledger `<select>` dropdown + prefix & auto leaf-count display.
  2. Render all 7 Cheque Register bucket KPI cards (`Available`, `Unreconciled`, `Reconciled`, `Blank`, `Cancelled`, `Post-Dated`, `Out of Range`), search bar (instrument/party/amount/range), and `Mark Cancelled [Alt+X]` / `Mark Blank [Alt+B]` modal requiring mandatory reason.
  3. Build `Cheque Printing` panel with bank template presets, mm dimension inputs (`widthMm`, `heightMm`, `crossAccountPayee`, X/Y coords), live scaled A/c Payee visual preview, and `Print Cheque PDF [Ctrl+P]` invoking `/reports/cheque-print/pdf`.

### `W7-WEB-005` — Web Deposit Slips Workbench (`N -> D`): Cash Denomination Breakdown & Cheque Deposit Slip + PDF
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflows**: `WF-BNK-008`, `ORACLE-BNK-005`
- **Evidence (`file:line`)**:
  - `banking-brs-workbench.component.ts:1-1392` & `banking.service.ts:1-343` — ZERO Deposit Slips UI or API client methods.
- **Acceptance Criteria**:
  1. Build `DEPOSIT_SLIPS` tab with `Cheque Deposit Slip (F6)` and `Cash Deposit Slip (F7)` views, Bank Ledger + Date Range filters.
  2. In Cash Deposit Slip, render exact integer denomination table (`2000`, `500`, `200`, `100`, `50`, `20`, `10`, `5`, `2`, `1`) with live `ExactDecimal` subtotal & variance vs voucher cash total, Save (`Ctrl+A`), and `Print Deposit Slip PDF [Ctrl+P]`.

### `W7-WEB-006` — Web Post-Dated Summary Workbench (`N -> P`): Current vs Projected Balance & Regularize PDC
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflows**: `WF-BNK-009`, `ORACLE-BNK-006`
- **Evidence (`file:line`)**:
  - `gateway.component.ts:489` — points to generic Exception Reports without Current vs Projected Bank Balance or Regularize PDC action.
- **Acceptance Criteria**:
  1. Build `POST_DATED` tab displaying KPI strip (`Current Book Balance`, `Pending PDC Dr`, `Pending PDC Cr`, `Projected Bank Balance`), ledger/date/status filters, itemized PDC table, `Regularize to Normal Voucher [Alt+R]` modal (effective posting date + double-entry preview), `Alter [Enter]` link, `Cancel [Alt+X]`, and `Print PDF [Ctrl+P]`.

### `W7-WEB-007` — Web OCR Document Staging Overhaul: Air-Gap Badge, Field Editor/Line Items, Duplicate Warning, Real Confidence, Draft/Posted Choice & Reject/Archive
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflows**: `WF-OCR-001`, `WF-OCR-002`, `ORACLE-OCR-001`
- **Evidence (`file:line`)**:
  - `banking-brs-workbench.component.ts:459-533, 732-794, 1350-1391` — zero edit/override drawer, zero line items/HSN/GST split, zero duplicate invoice warning, zero Reject/Archive action, zero `Idempotency-Key`, and button text `"Approve & Convert to Draft"` (`line 520`) contradicts server `"POST"` (`BankingAndBrsService.java:1122`).
- **Acceptance Criteria**:
  1. Display offline/connector-gated OCR posture badge, color-coded real confidence badge, duplicate supplier invoice warning banner, full `banking.ocrReview` edit modal (vendor, GSTIN Mod-36 check, invoice no/date, line items, HSN, CGST/SGST/IGST/Cess via `ExactDecimal`), explicit `Draft` vs `Posted` conversion mode radio + `Idempotency-Key`, and `banking.ocrReject` modal with mandatory reason.

### `W7-WEB-008` — Web `SUPER_ADMIN` Vault RBAC Isolation Fix (`Alt+Z` Leak), 5-Minute Step-Up Countdown Badge, SPI Allowlist Banner & Audit Detail
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflows**: `WF-VAULT-001`..`WF-VAULT-003`, `ORACLE-VAULT-001`
- **Evidence (`file:line`)**:
  - `ui/src/app/shell/erp-shell.component.ts:171, 3880-3890` — `EXCHANGE` (`Alt+Z`) menu unconditionally shows `exchange.govProfiles` to non-`SUPER_ADMIN` users!
  - `ui/src/app/features/companies/government-integrations.component.ts:3302-3328` — discards `stepUpResp.expiresAt`; zero 5-minute step-up countdown badge!
  - `government-integrations.component.ts:154-159, 1732-1761, 3451-3460` — omits `detail` in audit table, lacks SPI/allowlist posture card & credential version history, and sends only `X-Step-Up-Intent` (should send `X-Step-Up-Proof` + `X-Step-Up-Intent`).
- **Acceptance Criteria**:
  1. Filter `exchange.govProfiles` out of `Alt+Z` menu unless `authStore.isSuperAdmin() === true`, and gate `Alt+G` Vault destination strictly on `isSuperAdmin()`.
  2. Render live 1-second **5-minute Step-Up Countdown Badge** (`04:59` -> `00:00 Expired`) whenever step-up is verified, plus `GET /admin/outbound-connectors/status` air-gap/egress-allowlist panel, credential version history metadata table, and audit `detail` column.
  3. Send both `X-Step-Up-Proof` and `X-Step-Up-Intent` headers.

### `W7-WEB-009` — Web Connected Banking Bank-Ledger Mapping & Air-Gap-Safe Statement Pull / Payment Instruction Staging UI
- **Severity**: `P1` | **Owner**: `mc-angular-ux-engineer` | **Workflows**: `WF-VAULT-004`, `ORACLE-VAULT-002`
- **Evidence (`file:line`)**:
  - `government-integrations.component.ts:1853-2050` — profile editor loads `companyGstRegistrations` for GSTIN profiles, but has zero Bank Ledger selector for `CONNECTED_BANKING` profiles (`ICICI_CIB`, `HDFC_CBX`, `AXIS_CORP`, `SBI_CMP`, `AGGREGATOR_PAYOUT`) and zero statement-pull/payout-staging controls.
- **Acceptance Criteria**:
  1. When `domainCategory === 'CONNECTED_BANKING'`, load company `Bank Accounts` / `Bank OD A/c` ledgers into a `Mapped Company Bank Ledger` dropdown (`bankLedgerId`).
  2. On active Connected Banking profiles, expose `Pull Bank Statement to Auto-BRS [F8]` and `Stage Payment Instruction [F9]` actions + staged instruction history table with masked beneficiary account numbers.

### `W7-WEB-010` — Web `ShortcutCommandRegistry` & Dedicated Wave 7 Modal `contextId` Migration + `Alt+O` / `Alt+P` Routing Fixes
- **Severity**: `P1` | **Owner**: `mc-angular-ux-engineer` | **Workflows**: `SHORTCUT_SPEC.md` §§1–4
- **Evidence (`file:line`)**:
  - `banking-brs-workbench.component.ts:1032-1081` — borrows `contextId: 'ledger.create'` & `commandId: 'ledger.save'` for statement import & OCR modals!
  - `shortcut-command.registry.ts:708-715` — registers only `banking.autoMatch`.
  - `erp-shell.component.ts:5256-5258, 5276-5278` — `Alt+O -> B` navigates to `/app/banking/ocr-queue` instead of Bank Statement Import; `Alt+P -> Q` navigates to `/app/banking/cheque-books` instead of Cheque Printing.
- **Acceptance Criteria**:
  1. Register all Wave 7 `banking.*` and `government.*` commands in `shortcut-command.registry.ts` matching `UiPreferencesService`.
  2. Migrate all Banking/OCR/Vault modals to dedicated `contextId`s (`banking.statementImport`, `banking.brsConfigure`, `banking.brsCreateVoucher`, `banking.chequeBookCreate`, `banking.chequeStatus`, `banking.chequePrintConfig`, `banking.pdcRegularize`, `banking.ocrStaging`, `banking.ocrReview`, `banking.ocrReject`, `government.credentialStage`, `government.bankLedgerLink`).
  3. Split `Alt+O` into distinct `Bank Statement Import` (`B`) and `OCR Document Staging` (`O`), and route `Alt+P -> Q` directly to Cheque Printing.

---

## 6. Detailed Gap Ledger — Layer D: Java 25 Swing Desktop (`W7-SWG-*`)

### `W7-SWG-001` — Swing `superAdmin` Session Hydration, Canonical `N -> B/C/D/P/O` Gateway Mnemonics, Top Bar & `Alt+G` RBAC Gating
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflows**: `MENU-W7-001..026`, `WF-VAULT-001`
- **Evidence (`file:line`)**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/DesktopSessionCoordinator.java:203-217` — extracts ONLY `principalId` & `displayName` from `/api/v1/auth/me`; NEVER reads `superAdmin`!
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/GatewayCascadeTree.java:293, 307-315` — leaks `D -> V -> G` (`AUDIT:GOV_INTEGRATIONS`) to all users; `N` Banking maps `P` to Cheque Printing and `S` to Post-Dated Summary (omitting `C` completely!).
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:2783-2786, 4803-4865, 4956-4971` — missing `SUPER_ADMIN` Vault from `Alt+K`, `Alt+Z`, and `Alt+G`; missing Cheque Register, Cheque Printing, Deposit Slips, Post-Dated Summary, and OCR Queue from `Alt+G`; missing Cheque Printing from `Alt+P`.
- **Acceptance Criteria**:
  1. Parse `superAdmin` boolean (and clear on `signOut()`) in `DesktopSessionCoordinator`.
  2. Align `GatewayCascadeTree.java` `N` Banking to `B` (Bank Reconciliation), `C` (Cheque Register & Printing branch -> `R` Register, `P` Printing), `D` (Deposit Slips), `P` (Post-Dated Summary), `O` (OCR Document Staging).
  3. Strictly hide `AUDIT:GOV_INTEGRATIONS` across `Alt+K -> G`, `Alt+Z -> G`, `D -> V -> G`, and `Alt+G` whenever `!coordinator.isSuperAdmin()`; add all Wave 7 Banking routes to `Alt+G` and Cheque Printing to `Alt+P`.

### `W7-SWG-002` — Swing `DesktopApiClient` Complete Typed Wave 7 Banking, OCR & `SUPER_ADMIN` Vault API Methods & DTOs
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflows**: `WF-BNK-001`..`WF-VAULT-004`
- **Evidence (`file:line`)**:
  - `DesktopApiClient.java:5073-5203, 5542-5558` — missing typed DTOs & endpoints for: BRS Summary, Potential Matches, Accept/Reject/Unmatch, Create Bank Voucher, Cheque Register/Status/Print-Config/Cheque-PDF, Deposit Slips/Denominations, Post-Dated Summary/Regularize, OCR Stage/Edit/Convert/Reject, `POST /auth/step-up/password`, `GET /admin/outbound-connectors/status`, Vault Profile Create/Update/Credential-Stage/Credential-Versions/Validate/Poll/Activate/Disable/Audit, and Connected Banking Statement Pull / Payout Staging!
- **Acceptance Criteria**:
  1. Add typed `BankingDtos.java` & `GovernmentVaultDtos.java` in `desktop/.../client/dto/` using exact `String` decimal fields (zero `double`/`float`).
  2. Implement every Wave 7 `DesktopApiClient` method off-EDT with JCS `Idempotency-Key`, `If-Match`, `X-Step-Up-Proof` + `X-Step-Up-Intent`, and `ContextEpochGuard` protection.

### `W7-SWG-003` — Replace Broken Swing `BANKING:BRS` Stub (HTTP 400 / 422) with Dedicated Auto-BRS Workbench Panel
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflows**: `WF-BNK-001`, `WF-BNK-002`, `WF-BNK-003`
- **Evidence (`file:line`)**:
  - `ReportsWorkbenchPanel.java:5021-5029` — calls `api.getBrsReport(companyId, null, from, to)` -> HTTP 400!
  - `ReportsWorkbenchPanel.java:4346-4357` — calls `api.autoMatchBrs` without `bankLedgerId` -> HTTP 422!
- **Acceptance Criteria**:
  1. Build dedicated Swing Auto-BRS view (or `BankingWorkbenchRenderer` + interactive toolbar/dialogs) with Bank Ledger `JComboBox` (loaded from `Bank Accounts` / `Bank OD A/c`), `F12` Configure BRS dialog, inline Bank Date edit & Clear Bank Date, `Alt+O` Statement Import dialog (CSV / MT940 / CAMT.053 / `.xlsx` via `JFileChooser` or paste with dedup badge), 4-bucket Potential Matches tabs (`Exact`, `Probable`, `Unmatched in Bank`, `Unmatched in Books`) with Accept/Reject/Unmatch buttons, and live Tally BRS reconciliation footer!

### `W7-SWG-004` — Swing Create Single & Consolidated Multi-Entry Voucher from Bank Line(s) Dialog with Bill-Wise Allocations
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflows**: `WF-BNK-004`, `ORACLE-BNK-003`
- **Evidence (`file:line`)**:
  - `ReportsWorkbenchPanel.java` — zero multi-select bank line support or voucher creation dialog.
- **Acceptance Criteria**:
  1. Add `Space` / `Ctrl+Space` row selection on `Unmatched in Bank` table + `Create Voucher [Alt+C]` / `Consolidate -> Voucher [Alt+V]` dialog (`banking.brsCreateVoucher`).
  2. Support multi-party/expense allocation rows reusing `BillWiseAllocationDialog` (`AGST_REF`/`NEW_REF`/`ADVANCE`/`ON_ACCOUNT`), exact `BigDecimal` balance verification, and immediate BRS reload showing stamped `bankers_date`.

### `W7-SWG-005` — Replace Broken Swing `BANKING:CHEQUE_REGISTER` & `BANKING:CHEQUE_PRINT` Stubs with 7-Bucket Register & A/c Payee Cheque Printer
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflows**: `WF-BNK-006`, `WF-BNK-007`, `ORACLE-BNK-004`
- **Evidence (`file:line`)**:
  - `ReportsWorkbenchPanel.java:4324-4336, 5003-5011` — hardcodes `Map.of("bankName", "HDFC Bank", "fromLeaf", 100001, "toLeaf", 100050)` -> HTTP 422; renders 1-row `populateGenericReportJson` dump.
- **Acceptance Criteria**:
  1. Build real `Create Cheque Book` dialog (Bank Ledger dropdown, book name, prefix, from/to number) + 7-bucket Cheque Register (`Available`, `Unreconciled`, `Reconciled`, `Blank`, `Cancelled`, `Post-Dated`, `Out of Range`) with search filters & `Cancel [Alt+X]` / `Blank [Alt+B]` dialog requiring reason.
  2. Build `Cheque Printing` (`BANKING:CHEQUE_PRINT`) view with `F12` Cheque Geometry Dimensions dialog (`widthMm`, `heightMm`, `crossAccountPayee`, X/Y coords, presets), pending-print selection, and `Ctrl+P` fetching server A/c Payee Cheque PDF bytes & dispatching through `DesktopPrintCoordinator.dispatchServerPdf` -> `PagePrintAdapter`!

### `W7-SWG-006` — Replace Broken Swing `BANKING:DEPOSIT_SLIP` Stub with Cash Denomination & Cheque Deposit Slip Workbench
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflows**: `WF-BNK-008`, `ORACLE-BNK-005`
- **Evidence (`file:line`)**:
  - `ReportsWorkbenchPanel.java:5021-5029` — falls into `route.startsWith("BANKING:")` calling `getBrsReport(..., null, ...)` -> HTTP 400!
- **Acceptance Criteria**:
  1. Build dedicated `BANKING:DEPOSIT_SLIP` view with `Cheque Deposit Slip [F6]` and `Cash Deposit Slip [F7]` modes, Bank Ledger & Date filters.
  2. Provide interactive Cash Denomination Breakdown dialog (`2000..1` integer counts, live `BigDecimal` subtotal vs voucher total variance, `Ctrl+A` save) and `Ctrl+P` Deposit Slip PDF + native Swing print handoff.

### `W7-SWG-007` — Replace Broken Swing `BANKING:POST_DATED` Stub with Post-Dated Summary & Regularize PDC Workbench
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflows**: `WF-BNK-009`, `ORACLE-BNK-006`
- **Evidence (`file:line`)**:
  - `ReportsWorkbenchPanel.java:5021-5029` — calls `getBrsReport(..., null, ...)` -> HTTP 400!
- **Acceptance Criteria**:
  1. Build dedicated `BANKING:POST_DATED` view showing `Current Book Balance`, `Pending PDC Dr/Cr`, `Projected Bank Balance`, ledger/date/status filters, itemized PDC table, `Regularize PDC [Alt+R]` confirmation dialog (`banking.pdcRegularize`), `Alter [Enter]` drill-down into `VoucherEntryPanel`, `Cancel [Alt+X]`, and `Ctrl+P` PDF export.

### `W7-SWG-008` — Replace Broken Swing `BANKING:OCR_STAGING` Stub (Wrong Endpoint!) with Offline-First OCR Staging & Review Workbench
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflows**: `WF-OCR-001`, `WF-OCR-002`, `ORACLE-OCR-001`
- **Evidence (`file:line`)**:
  - `ReportsWorkbenchPanel.java:4337-4345, 5012-5020` — clicking action calls `api.importBankStatement(companyId, Map.of("sourceFile", "statement-apr.csv"), ...)` (wrong endpoint & 422!), and table uses `populateGenericReportJson`.
- **Acceptance Criteria**:
  1. Render real OCR Staging queue table (File, Supplier & GSTIN, Invoice No/Date, Taxable/Tax/Total, Real Confidence %, Duplicate flag, Review Status) with offline air-gap indicator.
  2. Add `Stage Document [Alt+A]` dialog (`banking.ocrStaging`), `Review & Edit Fields [Enter]` dialog (`banking.ocrReview` with line items/HSN/GST split & `BigDecimal` validation), `Convert to Draft/Posted Voucher [Alt+V]` action, and `Reject/Archive [Alt+X]` dialog with mandatory reason.

### `W7-SWG-009` — Replace Broken Swing `AUDIT:GOV_INTEGRATIONS` Stub with Complete `SUPER_ADMIN` Connected Portals & Connected Banking Vault Panel
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflows**: `WF-VAULT-001`..`WF-VAULT-004`, `ORACLE-VAULT-001`, `ORACLE-VAULT-002`
- **Evidence (`file:line`)**:
  - `ReportsWorkbenchPanel.java:4315-4323, 4990-4998` — discards `listGovernmentIntegrationProfiles` result; zero step-up password modal, zero countdown badge, zero profile editor, zero write-only Tink credential staging/rotation, zero `202` async probe UI, zero Connected Banking ledger mapping!
- **Acceptance Criteria**:
  1. Enforce `coordinator.isSuperAdmin()` client-side guard (rendering explicit 403 denied banner if reached without designation, in addition to server 403).
  2. Build split `SUPER_ADMIN` Vault panel (`Profiles` + `44-row GOV-D01..39 & Connected Banking Inventory` tabs) with:
     - Live **5-Minute Step-Up Countdown Badge** (`javax.swing.Timer` ticking down `expiresAt`) + `government.stepUp` modal (`JPasswordField` whose `char[]` is `Arrays.fill(pw, '\0')` wiped in `finally`!).
     - Outbound Connector SPI air-gap status & egress allowlist panel.
     - Profile Create/Edit/Disable/Activate dialogs (including `Mapped Bank Ledger` dropdown for `CONNECTED_BANKING`), Write-Only Tink Credential Staging/Rotation dialog (`JPasswordField` zero readback + version history metadata), Safe `202` Async Probe trigger + status refresh, Connected Banking Statement Pull `[F8]` / Payment Instruction Staging `[F9]`, and Secret-Free Audit History table.

### `W7-SWG-010` — Swing `DesktopPrintCoordinator` Wave 7 Banking PDF Slugs & Native Print Handoff
- **Severity**: `P1` | **Owner**: `mc-swing-desktop-engineer` | **Workflows**: `WF-BNK-005`, `WF-BNK-007`, `WF-BNK-008`, `WF-BNK-009`
- **Evidence (`file:line`)**:
  - `DesktopPrintCoordinator.java:203-256` — `resolveReportPdfSlug` omits `BANKING:*` routes and falls through to `yield "trial-balance"`!
- **Acceptance Criteria**:
  1. Map `BANKING:BRS` -> `"brs"`, `BANKING:CHEQUE_PRINT` -> `"cheque-print"`, `BANKING:DEPOSIT_SLIP` -> `"deposit-slip"`, `BANKING:POST_DATED` -> `"post-dated-summary"` in `DesktopPrintCoordinator.resolveReportPdfSlug`, passing `bankLedgerId`, `asOfDate`, `slipType`, and `journalIds` into `printReportPdf`.
  2. Route Cheque & Deposit Slip prints through `PagePrintAdapter` + `PrintAttemptLedger` for full OS spooler & duplicate-reprint custody.

### `W7-SWG-011` — Swing `DesktopCommandRegistry` & `InputMap`/`ActionMap` Wave 7 Shortcut Parity & `Alt+M` Drift Fix
- **Severity**: `P1` | **Owner**: `mc-swing-desktop-engineer` | **Workflows**: `SHORTCUT_SPEC.md` §§2–4
- **Evidence (`file:line`)**:
  - `DesktopCommandRegistry.java:1234-1237` — binds `banking.autoMatch` to `ctrl alt M` while `ReportsWorkbenchPanel.java:4261` labels `[Alt+M]`, and `MoneyCraftDesktopFrame.java:10211-10216` runs `banking.autoMatch` globally instead of scoping to `BANKING:BRS`!
  - Zero Wave 7 Banking / OCR / Vault commands or modal contexts registered in `DesktopCommandRegistry`.
- **Acceptance Criteria**:
  1. Register all 33 new Wave 7 commands & 17 modal contexts in `DesktopCommandRegistry` in exact 1:1 parity with `UiPreferencesService`.
  2. Scope `Alt+M` (`banking.autoMatch`) to `BANKING:BRS` (keeping `Ctrl+Alt+M` alias and preserving global `Alt+M` Share menu on other screens), wire all `KEY-BNK-*`, `KEY-OCR-*`, and `KEY-VAULT-*` handlers, and verify deterministic 6-layer `Esc` unwind across every new Swing modal.

---

## 7. Non-Regression Baseline Protections for Wave 7 Execution

1. **Existing Auto-BRS & Vault Tests MUST Stay 100% Green**:
   - `ReportingBankingMigrationExchangeAndPdfTest.java` (`POST /banking/statements/import`, `POST /banking/brs/auto-match` expecting `matchedCount == 4`, `remainingUnreconciledCount == 0`, `GET /banking/brs`, Payroll & OCR).
   - `V110PreferencesGovConfigAndNativePkceTest.java` (all `SUPER_ADMIN` RBAC `403`, closed-schema `400 MC-GOV-UNKNOWN-FIELD`, step-up `X-Step-Up-Intent`, Tink write-only custody, `202` validation, activate, disable, and audit assertions).
   - `reports-banking-exchange-smartfind.spec.ts` & `v110-preferences-help-gov.spec.ts` (Angular Vitest suites).
   - `WindowsVsSwingClientFullParityComparisonTest` & `DesktopScreenByScreenWorkflowParityProofTest` (Swing suites).
2. **Hard Static Gates**:
   - `python3 tools/verify_manifest.py --self-test && python3 tools/verify_manifest.py` (zero `TODO`/`FIXME`/stubs).
   - `python3 tools/verify_flyway_backward_compat.py` (`V017`, `V018`, `authority/V004` strictly Expand-only).
   - `python3 tools/check_zero_licensing.py` & `WAR_CLEAN_OK` (zero Swing classes in `server/target/moneycraft.war`).
