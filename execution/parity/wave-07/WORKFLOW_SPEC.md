# Wave 7 — Banking, Auto BRS, Cheque/Post-Dated Management, OCR Document Staging & `SUPER_ADMIN` Connected Portals Vault: Clean-Room Workflow Specification

> **Clean-Room Provenance Notice (`GEN-001`–`GEN-006`, `SEC-015`)**: Authored strictly from authorized read-only documentation, skills, architecture specifications, live behavioral oracles, and direct inspection of `moneycraft-target/` (`server/`, `ui/`, `desktop/`). Zero modifications made to `Source/`, `Archive/`, `windows_lab_oracles/`, or application source code. Zero license-key, TSS, Tally.NET, or proprietary activation mechanics replicated. All external statutory, OCR, and Connected Banking connectors remain **disabled by default** behind MoneyCraft's air-gapped **Outbound Connector SPI** with explicit HTTPS hostname allowlists and 100% offline fallback parity.

---

## 0. Authoritative Read-Only Evidence Sources

| Citation Key | Authoritative Artifact |
|---|---|
| `[skill:parity-loop]` | `.agents/plugins/moneycraft-erp/skills/moneycraft-workflow-parity-loop/SKILL.md` |
| `[skill:acct-inv]` | `.agents/plugins/moneycraft-erp/skills/moneycraft-accounting-invariants/SKILL.md` |
| `[skill:rea-egm]` | `.agents/plugins/moneycraft-erp/skills/moneycraft-rea-egm-governance/SKILL.md` |
| `[skill:ux-std]` | `.agents/plugins/moneycraft-erp/skills/moneycraft-stack-and-ux-standards/SKILL.md` |
| `[doc51]` | `argon_workspace/MoneyCraft_Development_Handoff_v1.1.0/51_GOVERNMENT_INTEGRATION_CONFIGURATION.md` |
| `[doc52]` | `argon_workspace/MoneyCraft_Development_Handoff_v1.1.0/52_SHARED_API_ADDITIONS.md` |
| `[gov-csv]` | `argon_workspace/MoneyCraft_Development_Handoff_v1.1.0/government_interface_inventory.csv` (`GOV-D01..GOV-D39`) |
| `[doc59]` | `argon_workspace/59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md` |
| `[onboarding]` | `argon_workspace/EXTERNAL_APIS_BANKING_AND_PUBLIC_PORTALS_ONBOARDING_GUIDE.md` (`UM-110-04`) |
| `[kb]` | `argon_workspace/KNOWLEDGE_BASE.md` (§2.5 Banking, Print & Docs-by-Ira; §8 `v1.1.0` Vault) |
| `[roadmap]` | `argon_workspace/IMPLEMENTATION_ROADMAP.md` (Phase 6 & Phase 8) |
| `[manual:bnk-util]` | `argon_workspace/reference_manuals/markdown/05_banking_payroll_reporting_ai/tally-prime__banking-utilities.md` |
| `[manual:brs]` | `argon_workspace/reference_manuals/markdown/05_banking_payroll_reporting_ai/banking-utilities__bank-recon.md` |
| `[manual:cheque]` | `argon_workspace/reference_manuals/markdown/05_banking_payroll_reporting_ai/banking-utilities__cheque-payments.md` |
| `[manual:epay]` | `argon_workspace/reference_manuals/markdown/05_banking_payroll_reporting_ai/banking-utilities__e-payments.md` |
| `[manual:con-bank]` | `argon_workspace/reference_manuals/markdown/05_banking_payroll_reporting_ai/banking-utilities__connected-banking-feature.md` |
| `[manual:pdf-stmt]` | `argon_workspace/reference_manuals/markdown/02_core_accounting_and_ux/import-pdf-bank-statement-faq.md` |
| `[oracle:100000]` | `argon_workspace/windows_lab_oracles/100000/summary_oracle.json` |

---

## 1. Global Wave 7 Domain, Arithmetic, Trust-Split & Clean-Room Invariants

1. **Exact Fixed-Point Monetary & Denomination Arithmetic (`MCJ1-DATA-01`)**:
   - Every bank balance, unpresented Dr/Cr amount, bank statement withdrawal/deposit/running balance, cheque amount, Cash Deposit Slip denomination subtotal, PDC projected balance, OCR taxable/tax/total amount, and Connected Banking payout amount MUST use PostgreSQL unconstrained `numeric` (`val = trunc(val, 6)`), Java `BigDecimal` (`RoundingMode.UNNECESSARY` on input scale checks), and Angular `ExactDecimal` (`bigint` scaled arithmetic).
   - Cash Deposit Slip note/coin counts (`2000`, `500`, `200`, `100`, `50`, `20`, `10`, `5`, `2`, `1`) MUST be non-negative exact integers (`int >= 0`) multiplied and summed via `BigDecimal` / `ExactDecimal` and reconciled strictly to `₹ 0.00` against the cash deposit voucher amount.
   - Zero `float`, `double`, or JS IEEE-754 `number` math anywhere in `server/`, `ui/`, or `desktop/`.
2. **Double-Entry, Post-Dated & Append-Only Audit Integrity**:
   - While `mc_journal.is_post_dated = true`, `fn_assert_journal_balanced()` (`V012:158-184`) enforces zero net GL impact (`0` `mc_entry` rows or compensated to `0.00`) and excludes PDCs from `vw_mc_open_bill_balances` and `vw_mc_gstr1_document_summary`.
   - Regularizing a Post-Dated Voucher (`is_post_dated: true -> false`) MUST atomically insert balanced `mc_entry` rows inside an `OPEN` period, satisfy `COUNT(*) >= 2` and `SUM(DR) == SUM(CR) > 0`, transition any linked `mc_cheque_leaf` from `'POST_DATED'` to `'ISSUED'`, and append an immutable `mc_edit_log_version` + `mc_audit_event` record.
   - Creating vouchers from unreconciled bank statement lines (single or consolidated multi-entry) MUST route through the shared `VoucherService` double-entry posting pipeline with `Idempotency-Key`, full bill-wise allocation (`AGST_REF` / `NEW_REF` / `ADVANCE` / `ON_ACCOUNT`), and atomic `mc_bank_allocation.bankers_date` stamping.
3. **Dual-PG18 Trust Split & Write-Only Secret Custody (`FND-DATA-070`, `[doc51]` §4, `[doc52]` §3)**:
   - Business DB (`mc_*`, `:55480`) stores ONLY company accounting books, BRS, cheque books/config, deposit slips, OCR staging, and connected banking staging metadata — protected by `ENABLE + FORCE ROW LEVEL SECURITY` (`app.current_company_id`) and composite `(company_id, id)` FKs.
   - Protected Authority DB (`ma_*`, `:55481`) exclusively holds `ma_super_admin_designation`, 5-minute single-use `ma_step_up_intent`, `ma_gov_integration_profile`, Tink `AES256-GCM` envelope-encrypted `ma_gov_credential_version`, `ma_gov_validation_job`, and append-only `ma_gov_audit_event`.
   - Stored secrets, tokens, private keys, and ciphertexts are **write-only**: NEVER returned by `GET`, `POST`, `PUT`, logs, exceptions, exports, or diagnostics to Web, Swing, or Mobile clients.
4. **Air-Gapped Default & Disabled-by-Default Outbound Connector SPI (`GEN-003`)**:
   - `moneycraft.connector.enabled` defaults to `false`. Every outbound capability (`GOV-D01..39`, `ICICI_CIB`, `HDFC_CBX`, `AXIS_CORP`, `SBI_CMP`, `AGGREGATOR_PAYOUT`, `OCR_ENGINE`) enforces strict HTTPS + explicit `egressHostnameAllowlist` (`EgressAllowlistValidator`).
   - Safe connection validation (`POST .../validations` returning `202 Accepted`) executes outside DB locks, performs zero statutory filing / IRN mutation / bank fund transfer, and when air-gapped (`enabled = false`) executes deterministic SANDBOX Tink envelope & schema self-check (`SUCCEEDED`) while blocking PRODUCTION live validation with `NOT_VALIDATED` (`MC-CONNECTOR-DISABLED`).
5. **Dual-Client Shared-Backend Parity (`ui/` + `desktop/`)**:
   - Both Angular 22 Web (`ui/`) and Java 25 Swing (`desktop/`) MUST call the shared Spring Boot 4.1 `/api/v1` backend for all Wave 7 Banking, OCR, Print/PDF, and `SUPER_ADMIN` Vault workflows. Zero 1-row `populateGenericReportJson` stubs, zero hardcoded test payloads (`"HDFC Bank"`, `"statement-apr.csv"`), and zero client-side accounting forks.

---

## 2. Database Schema Contract (Existing Tables + Required Expand-Only Migrations)

### 2.1 Existing Tables Audited
- **Business DB (`V002`, `V007`, `V012`, `V013`, `V015`)**:
  - `mc_ledger` (`bank_account_holder`, `bank_ifsc_code`, `bank_name`, `bank_branch`, `bank_account_siv`, `bank_details_gcm`, `upi_id`)
  - `mc_journal` (`is_post_dated`, `status`, `posting_nature`, `effective_date`, `voucher_date`, `supplier_invoice_no`, `narration`)
  - `mc_cheque_book` (`id`, `company_id`, `bank_ledger_id`, `book_name`, `prefix`, `from_number`, `to_number`, `number_of_leaves`, `active`, `version_no`)
  - `mc_cheque_leaf` (`id`, `company_id`, `cheque_book_id`, `bank_ledger_id`, `cheque_number`, `leaf_seq`, `status`, `journal_id`, `payee_name`, `cheque_date`, `amount`, `remarks`, `version_no`)
  - `mc_bank_allocation` (`id`, `company_id`, `journal_id`, `journal_line_id`, `bank_ledger_id`, `transaction_type`, `instrument_no`, `instrument_date`, `bankers_date`, `favouring_name`, `bank_name`, `transfer_mode_ref`, `side`, `amount`, `reconciliation_status`, `version_no`)
  - `mc_bank_statement_import` (`id`, `company_id`, `bank_ledger_id`, `file_name`, `source_format`, `file_sha256`, `statement_from_date`, `statement_to_date`, `opening_balance`, `closing_balance`, `total_lines`, `matched_lines`, `imported_by`, `imported_at`)
  - `mc_bank_statement_line` (`id`, `company_id`, `statement_import_id`, `bank_ledger_id`, `line_no`, `txn_date`, `value_date`, `instrument_no`, `utr_reference`, `description`, `withdrawal_amount`, `deposit_amount`, `running_balance`, `match_status`)
  - `mc_brs_match` (`id`, `company_id`, `statement_line_id`, `bank_allocation_id`, `match_method`, `confidence_score`, `matched_amount`, `bankers_date`, `reconciled_by`, `reconciled_at`)
  - `mc_imported_doc_staging` (`id`, `company_id`, `source_file_name`, `content_type`, `file_sha256`, `encrypted_blob_gcm`, `ocr_provider`, `review_status`, `target_voucher_category`, `extracted_supplier_name`, `extracted_supplier_gstin`, `extracted_invoice_no`, `extracted_invoice_date`, `extracted_total_amount`, `extracted_tax_amount`, `extracted_text`, `extracted_payload_json`, `mapped_party_ledger_id`, `promoted_journal_id`, `reviewed_by`, `reviewed_at`, `version_no`)
- **Authority DB (`authority-migration/V003`)**:
  - `ma_super_admin_designation`, `ma_step_up_intent`, `ma_gov_integration_profile`, `ma_gov_credential_version`, `ma_gov_validation_job`, `ma_gov_audit_event`.

### 2.2 Required Expand-Only Migrations (`DDL-001`..`DDL-006` Compliant)
1. **Business DB `V017__wave7_banking_cheque_config_deposit_slips_and_ocr.sql`** (`SET LOCAL lock_timeout = '3s'`, `NOT VALID` + `VALIDATE CONSTRAINT`, `ENABLE + FORCE RLS`):
   - **New Table `mc_cheque_print_config`**: `(company_id, bank_ledger_id)` PK, `template_code` (`CTS_2010_STANDARD` | `HDFC_CTS_2010` | `ICICI_CTS_2010` | `SBI_CTS_2010` | `AXIS_CTS_2010` | `CUSTOM`), `width_mm` (default `203.00`), `height_mm` (default `93.00`), `cross_account_payee` (default `true`), `cross_text` (default `'A/C PAYEE ONLY'`), `print_company_name` (default `true`), `signatory_label` (default `'For Company — Authorised Signatory'`), `payee_x_mm`, `payee_y_mm`, `date_x_mm`, `date_y_mm`, `date_box_spacing_mm`, `amount_words_x_mm`, `amount_words_y_mm`, `amount_words_line2_y_mm`, `amount_figures_x_mm`, `amount_figures_y_mm`, `font_size_pt`, `version_no`, `updated_by`, `created_at`, `updated_at`.
   - **New Table `mc_cash_deposit_slip`**: `(company_id, id)` PK, composite FK `(company_id, journal_id) -> mc_journal`, `(company_id, bank_ledger_id) -> mc_ledger`, `deposit_date`, `bank_branch`, integer denomination columns `denom_2000`, `denom_500`, `denom_200`, `denom_100`, `denom_50`, `denom_20`, `denom_10`, `denom_5`, `denom_2`, `denom_1` (all `>= 0`), `total_amount numeric` with exact arithmetic `CHECK (total_amount = (denom_2000*2000 + denom_500*500 + denom_200*200 + denom_100*100 + denom_50*50 + denom_20*20 + denom_10*10 + denom_5*5 + denom_2*2 + denom_1*1))`, `remarks`, `version_no`, `updated_by`, `updated_at`.
   - **New Table `mc_connected_bank_payout_staging`**: `(company_id, id)` PK, `bank_ledger_id`, `gov_profile_id` (logical UUID ref to `ma_gov_integration_profile`), `provider_code` (`ICICI_CIB`|`HDFC_CBX`|`AXIS_CORP`|`SBI_CMP`|`AGGREGATOR_PAYOUT`), `operation_type` (`STATEMENT_PULL`|`PAYMENT_INSTRUCTION`|`BALANCE_INQUIRY`), `journal_id` (nullable composite FK), `beneficiary_name`, `beneficiary_account_masked`, `beneficiary_ifsc`, `transfer_mode`, `amount numeric`, `status` (`STAGED`|`SANDBOX_SIMULATED`|`SUBMITTED`|`SETTLED`|`FAILED`|`CANCELLED`), `external_reference`, `sanitised_note`, `created_by`, `created_at`, `updated_at`.
   - **Expand `mc_cheque_leaf`**: add `printed_at timestamptz(6)`, `printed_by uuid`, `cancel_reason varchar(255)`, `cancelled_at timestamptz(6)`, `cancelled_by uuid`; widen `chk_mc_cheque_leaf_status` superset to `('AVAILABLE','ISSUED','BLANK','CANCELLED','BLANK_CANCELLED','SPOILED','POST_DATED')`.
   - **Expand `mc_bank_statement_line`**: add `created_journal_id uuid` (composite FK to `mc_journal`), `ignored_reason varchar(255)`.
   - **Expand `mc_brs_match`**: add `match_state varchar(24) NOT NULL DEFAULT 'CONFIRMED'` (`CHECK IN ('SUGGESTED','CONFIRMED','REJECTED','UNMATCHED') NOT VALID`), `rejected_reason varchar(255)`, `updated_at timestamptz(6) NOT NULL DEFAULT clock_timestamp()`; widen `chk_mc_brs_match_method` superset to `('AUTO_EXACT','AUTO_INSTRUMENT_WINDOW','AUTO_PROBABLE','AUTO_AMOUNT_DATE','MANUAL','VOUCHER_CREATED')`.
   - **Expand `mc_imported_doc_staging`**: add `confidence_pct numeric NOT NULL DEFAULT 95.00`, `rejection_reason varchar(512)`, `duplicate_of_journal_id uuid`, `duplicate_of_doc_id uuid`, `extracted_line_items_json jsonb NOT NULL DEFAULT '[]'::jsonb`, `extracted_cgst_amount numeric NOT NULL DEFAULT 0`, `extracted_sgst_amount numeric NOT NULL DEFAULT 0`, `extracted_igst_amount numeric NOT NULL DEFAULT 0`, `extracted_cess_amount numeric NOT NULL DEFAULT 0`, `conversion_mode varchar(16) NOT NULL DEFAULT 'POSTED'`; widen `chk_mc_imported_doc_status` superset to `('EXTRACTED_PENDING_REVIEW','IN_REVIEW','APPROVED_CONVERTED','REJECTED','REJECTED_DUPLICATE','ARCHIVED','FAILED')`.
   - **Expand `mc_journal`**: add nullable `ocr_document_id uuid` with composite FK `(company_id, ocr_document_id) -> mc_imported_doc_staging (company_id, id)` (`NOT VALID` + `VALIDATE`).
2. **Business DB `V018__wave7_banking_concurrent_indexes.sql`** (`-- flyway:executeInTransaction=false` per `DDL-003`):
   - `CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_mc_bank_stmt_import_sha ON mc_bank_statement_import (company_id, bank_ledger_id, file_sha256);`
   - `CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_mc_journal_ocr_doc ON mc_journal (company_id, ocr_document_id) WHERE ocr_document_id IS NOT NULL;`
   - `CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_mc_imported_doc_dup_inv ON mc_imported_doc_staging (company_id, lower(extracted_invoice_no)) WHERE extracted_invoice_no IS NOT NULL;`
3. **Authority DB `authority-migration/V004__authority_wave7_connected_banking_ledger_mapping.sql`** (`SET LOCAL lock_timeout = '3s'`):
   - `ALTER TABLE ma_gov_integration_profile ADD COLUMN IF NOT EXISTS mapped_bank_ledger_id uuid, ADD COLUMN IF NOT EXISTS mapped_bank_ledger_name varchar(160);`

---

## 3. Detailed Wave 7 Workflow Specifications (`WF-BNK-001`..`WF-BNK-009`, `WF-OCR-001`..`WF-OCR-002`, `WF-VAULT-001`..`WF-VAULT-004`)

### Domain 1: Banking Menu (`N`) & Auto BRS (`N -> B`)

#### `WF-BNK-001`: Bank Ledger Selection, Manual Bank Reconciliation & `F12` Configure Options
- **Evidence**: `[manual:bnk-util]` (§Bank Reconciliation), `[manual:brs]` (§Reconcile Transactions Manually), `[doc59]` §2.3, `[kb]` §2.5 `[observed]`
- **Preconditions**: Active company with >= 1 ledger under `Bank Accounts` or `Bank OD A/c`; user has `voucher.read` (view) / `voucher.create` or `master.write` (reconcile).
- **Navigation Entry**:
  - Gateway: `N` (`BaNking`) -> `B` (`Bank Reconciliation (Auto/Manual BRS)`).
  - Global: `Alt+G` (`Go To`) -> `Bank Reconciliation (Auto/Manual BRS)`; Top Bar `Alt+Z` -> `B` (`Bank Reconciliation`).
- **Field-by-Field Keyboard Flow**:
  1. **Bank Ledger Summary / Selector (`F4`)**: Displays all company ledgers under `Bank Accounts` and `Bank OD A/c` (`GET /api/v1/companies/{companyId}/banking/brs/summary`) showing Books Balance, Unreconciled Count, Unmatched Bank Lines Count, and Expected Bank Balance. Selecting a ledger (`Enter` or Bank Ledger dropdown) loads `GET /api/v1/companies/{companyId}/banking/brs?bankLedgerId={id}&fromDate={from}&toDate={to}&asOfDate={asOf}&includeReconciled={bool}&showRemarks={bool}&showFavouringName={bool}`.
  2. **`F12` Configure BRS (`banking.brsConfigure`)**: Opens `banking.brsConfigure` modal controlling:
     - `includeReconciled` (default `false` — when `true`, includes reconciled allocations alongside unreconciled rows with editable Bank Date).
     - `fromDate` / `toDate` range filter (defaults to active company fiscal period; editable via `Alt+F2`).
     - `showRemarks` (shows voucher narration & reconciliation remarks).
     - `showFavouringName` (shows `mc_bank_allocation.favouring_name` & counterparty `bank_name`).
     - `dateToleranceDays` (default `5`, range `0..30`).
     - Persists defaults into `mc_company.f12_config['BANKING_BRS']`.
  3. **Manual Inline Bank Date Edit**:
     - Focus allocation row (`ArrowUp`/`ArrowDown`), press `Enter` or edit `Bank Date` cell (`YYYY-MM-DD`), press `Enter`/`Tab` or click `Set` -> sends `PUT /api/v1/companies/{companyId}/banking/brs/reconcile` with `{ bankAllocationId, bankersDate, statementLineId: null }`.
     - **Clear Bank Date (Unreconcile)**: Setting `bankersDate = null` with `clearBankDate: true` reverts `reconciliation_status` to `'UNRECONCILED'`, clears `bankers_date`, and removes any linked `mc_brs_match` (restoring `mc_bank_statement_line.match_status = 'UNMATCHED'`).
     - **Live Reconciliation Footer Recompute**: Immediately updates from server response:
       $$\text{Balance as per Bank (Computed)} = \text{Balance as per Company Books} - \text{Amounts Not Reflected in Bank (Dr)} + \text{Amounts Not Reflected in Bank (Cr)}$$
       $$\text{Difference} = \left|\text{Balance as per Bank (Computed)} - \text{Statement Closing Balance}\right|$$
       Displays jade badge `Reconciled (₹ 0.00 Diff)` when `Difference == 0.00`.
- **Validation & Negative Paths**:
  - `bankersDate` before `voucherDate` displays warning confirmation (permitted for instrument-dated entries, blocked only if malformed date).
  - Missing `bankLedgerId` returns `422 MC-BNK-LEDGER-REQUIRED` (never silently sends `null` from Swing!).
  - Post-Dated (`is_post_dated = true`) and `CANCELLED`/`OPTIONAL` vouchers are strictly excluded from active BRS rows.
- **Expected Outputs & Oracles**: Reconciling an unpresented payment (Cr) or deposit (Dr) updates `mc_bank_allocation.bankers_date`, increments `version_no`, appends `MC-AUDIT-2` event, and moves `amountsNotReflectedInBankDr/Cr` and `balanceAsPerBankComputed` to exact `₹ 0.00` variance.

#### `WF-BNK-002`: Auto BRS — Electronic Bank Statement Import (`Alt+O`) with Idempotent Deduplication (CSV / MT940 / CAMT.053 / Excel)
- **Evidence**: `[manual:brs]` (§Import Bank Statements to TallyPrime), `[manual:pdf-stmt]`, `[kb]` §2.5, `[roadmap]` Phase 6 `[observed]`
- **Preconditions**: Active Bank Ledger selected; user has `voucher.create` / `master.write`.
- **Navigation Entry**: Inside `N -> B` press `Alt+O` (`banking.importStatement`) or click `Import Statement`; or Top Bar `Alt+O` -> `Bank Statement Import`.
- **Field-by-Field Keyboard Flow**:
  1. Opens `banking.statementImport` modal (`[S/s]` Import, `[C/c]` Cancel, `Esc` close):
     - Select `sourceFormat`: `CSV`, `MT940`, `CAMT_053`, or `EXCEL` (`.xlsx` / `.xls` parsed via Apache POI on server from `base64Content` or uploaded file, never falling through to CSV!).
     - Choose file (Web `<input type="file">` / Swing `JFileChooser`) OR paste raw text (`rawContent`).
     - Optional override for `openingBalance`, `closingBalance`, `statementFromDate`, `statementToDate`.
  2. Press `Ctrl+A` / `[S]` -> `POST /api/v1/companies/{companyId}/banking/statements/import` with `Idempotency-Key`.
  3. **Idempotent Deduplication**: Server computes SHA-256 of canonical file bytes (`file_sha256`). If an identical `(company_id, bank_ledger_id, file_sha256)` import already exists, server returns `200 OK` (or `201` with `duplicateDetected: true`, `existingImportId`) WITHOUT duplicating any `mc_bank_statement_line` rows!
  4. **Exact `BigDecimal` Parsing & Running Balance Audit**: Every withdrawal, deposit, and running balance is parsed via exact `BigDecimal` (stripping `₹`, commas, `CR`/`DR` suffixes). Response includes `runningBalanceMismatchCount` warning if statement running balance does not tie out (`Opening + Deposits - Withdrawals != Closing`).
- **Validation & Negative Paths**:
  - Zero valid non-zero lines -> `422 MC-BNK-EMPTY-STATEMENT`.
  - Malformed XML/CAMT.053 (XXE disabled) or corrupt `.xlsx` -> `400 MC-BNK-STATEMENT-INVALID`.
  - Re-importing identical statement file -> zero duplicate `mc_bank_statement_line` rows created.
- **Expected Outputs & Oracles**: Persisted `mc_bank_statement_import` + `mc_bank_statement_line` (`match_status = 'UNMATCHED'`), exact `opening_balance`/`closing_balance`, `BANK_STATEMENT_IMPORT` audit event, and immediate refresh of BRS Potential Matches.

#### `WF-BNK-003`: Auto BRS Matching Engine, Potential Matches Summary & Accept / Reject / Unmatch
- **Evidence**: `[manual:brs]` (§Automatic Bank Reconciliation Flexibilities), `[manual:bnk-util]` (§Bank Reconciliation), `[kb]` §2.5 `[observed]`
- **Preconditions**: Unreconciled book allocations and imported `UNMATCHED` statement lines exist for selected Bank Ledger.
- **Navigation Entry**: Inside `N -> B` press `Alt+M` (Web) / `Ctrl+Alt+M` or screen-scoped `Alt+M` (Swing) (`banking.autoMatch`), or click `Auto-BRS Match`.
- **Field-by-Field Keyboard Flow**:
  1. **Matching Passes** (`POST /api/v1/companies/{companyId}/banking/brs/auto-match` accepting `{ bankLedgerId, statementImportId, dateToleranceDays, stageProbableAsSuggested }`):
     - **Pass 1 — Exact Match (`AUTO_EXACT`, confidence `100.00`)**: Same direction (`DR` book == `deposit` bank; `CR` book == `withdrawal` bank), exact `BigDecimal` amount match (`compareTo == 0`), AND normalized instrument number / UTR / transfer reference matches (`mc_bank_allocation.instrument_no`/`transfer_mode_ref` vs `mc_bank_statement_line.instrument_no`/`utr_reference`/`description`).
     - **Pass 2 — Probable Match (`AUTO_INSTRUMENT_WINDOW` / `AUTO_PROBABLE`, confidence `80.00–95.00`)**: Same direction, exact amount, within `±dateToleranceDays` (default `5`), boosted when favouring/party name token matches statement description.
     - **Backward-Compatibility Rule**: When `stageProbableAsSuggested` is `false`/omitted (legacy callers & existing tests), both passes auto-commit (`match_state = 'CONFIRMED'`); when `stageProbableAsSuggested = true` (interactive Wave 7 Potential Matches mode), Pass 1 auto-confirms `Exact` matches while Pass 2 creates `mc_brs_match` rows in `match_state = 'SUGGESTED'` (`mc_bank_statement_line.match_status = 'SUGGESTED'`) for human review!
  2. **Potential Matches Summary (`GET /api/v1/companies/{companyId}/banking/brs/potential-matches?bankLedgerId={id}&asOfDate={date}`)**:
     Displays 4 explicit TallyPrime-equivalent tabs/buckets with counts & exact totals:
     - **`Exact` (`CONFIRMED` `AUTO_EXACT` / `MANUAL` matches)**: Shows matched Book Voucher ↔ Bank Line pairs with **`Unmatch`** action (`DELETE /api/v1/companies/{companyId}/banking/brs/matches/{matchId}`).
     - **`Probable` (`SUGGESTED` matches)**: Shows candidate Book Voucher ↔ Bank Line pairs with confidence %, day delta, **`Accept`** (`POST /api/v1/companies/{companyId}/banking/brs/matches/{matchId}/accept`) and **`Reject`** (`POST /api/v1/companies/{companyId}/banking/brs/matches/{matchId}/reject`) actions.
     - **`Unmatched in Bank`**: Statement lines with `match_status = 'UNMATCHED'` available for manual pairing OR **Create Voucher from Bank Line** (`WF-BNK-004`).
     - **`Unmatched in Books`**: Book allocations with `bankers_date IS NULL` available for manual Bank Date entry or pairing.
- **Validation & Negative Paths**:
  - Accepting an already-consumed statement line or already-reconciled allocation -> `409 MC-BNK-MATCH-CONFLICT`.
  - Unmatching a confirmed match atomically clears `mc_bank_allocation.bankers_date = NULL`, sets `reconciliation_status = 'UNRECONCILED'`, sets `mc_bank_statement_line.match_status = 'UNMATCHED'`, updates `mc_brs_match.match_state = 'UNMATCHED'`, decrements `mc_bank_statement_import.matched_lines`, and logs `BRS_UNMATCH` audit event.
- **Expected Outputs & Oracles**: Exact 4-bucket counts and sums; zero double-matching of any statement line or bank allocation.

#### `WF-BNK-004`: Create Voucher from Unreconciled Bank Line (Single & Consolidated Multi-Entry with Bill-Wise Allocations)
- **Evidence**: `[manual:bnk-util]` (§Automate Accounting Using Bank Statements: *"Create single voucher · Create multiple vouchers · Merge multiple transactions to create a voucher with the consolidated amount"*), `[manual:brs]`, `[skill:acct-inv]` `[observed]`
- **Preconditions**: One or more `UNMATCHED` lines in `Unmatched in Bank` for the selected Bank Ledger; active period is `OPEN`.
- **Navigation Entry**: Highlight 1 line (`Enter` / `Alt+C` `banking.brsCreateVoucher`) OR multi-select 2..N lines via `Space` / `Ctrl+Space` and press `Alt+V` (`banking.brsConsolidateVoucher`) / click `Create Voucher from Bank Line(s)`.
- **Field-by-Field Keyboard Flow**:
  1. Opens `banking.brsCreateVoucher` modal displaying selected Bank Statement Line(s) and exact `BigDecimal` consolidated total (must all share same direction: all withdrawals -> default `Payment` or `Contra`, OR all deposits -> default `Receipt` or `Contra`; mixed withdrawal + deposit consolidated selection allowed only for `Contra`/`Journal` or rejected with clear validation error if ambiguous).
  2. Choose `voucherTypeName` (`Payment`, `Receipt`, `Contra`), `voucherDate` (defaults to latest selected line `valueDate`/`txnDate`), and `narration` (auto-concatenated from bank descriptions + UTRs).
  3. **Counterparty / Expense Allocations Grid (1..N rows)**:
     - Add 1 or more party/expense/income/cash ledgers (e.g., splitting a consolidated ₹ 50,000 bank withdrawal into `Vendor A ₹ 30,000` + `Vendor B ₹ 19,500` + `Bank Charges ₹ 500`, OR mapping 3 selected bank receipts totaling ₹ 75,000 to `Customer X`).
     - When a selected ledger has `maintain_balances_bill_by_bill = true`, open **Bill-Wise Allocation Sub-Modal** (`BillWiseAllocationDialog` / `BillAllocationPopover`) supporting **`AGST_REF`** (selecting open pending bills from `GET /ledgers/{id}/open-bills`), **`NEW_REF`**, **`ADVANCE`**, and **`ON_ACCOUNT`** summing strictly to that allocation row's exact `BigDecimal` amount.
     - Running sum of counterparty allocations MUST equal consolidated bank statement line total (`Diff == ₹ 0.00`).
  4. Press `Ctrl+A` / `[S]` (`Accept`) -> `POST /api/v1/companies/{companyId}/banking/brs/create-voucher` with `Idempotency-Key`:
     - Server posts the balanced double-entry voucher via `VoucherService`, creates `mc_bank_allocation` row(s) with **`bankers_date = statementLine.valueDate`** and **`reconciliation_status = 'AUTO_MATCHED'`** (automatic bank-date stamping!), inserts `mc_brs_match` (`match_method = 'VOUCHER_CREATED'`, `match_state = 'CONFIRMED'`), updates every selected `mc_bank_statement_line` to `match_status = 'VOUCHER_CREATED'` & `created_journal_id = journal.id`, refreshes `matched_lines`, and returns `{ voucherId, voucherNumber, stampedBankersDate, reconciledLineCount, brsSummary }`.
- **Validation & Negative Paths**:
  - Unbalanced counterparty sum != consolidated bank line sum -> `422 MC-BNK-VOUCHER-UNBALANCED`.
  - Any selected statement line already `RECONCILED` or `VOUCHER_CREATED` -> `409 MC-BNK-STMT-LINE-ALREADY-RECONCILED`.
  - Bill-wise ledger allocation mismatch -> `422 MC-ACC-BILLWISE-MISMATCH`.
  - Closed fiscal period -> `422 MC-ACC-PERIOD-NOT-OPEN`.
- **Expected Outputs & Oracles**: Posted voucher appears in Day Book, Ledger Vouchers, Open Bills (reduced by `AGST_REF`), and BRS `Exact`/Reconciled list with `bankers_date` pre-stamped; `Balance as per Bank (Computed)` ties out to `Statement Closing Balance` (`₹ 0.00` diff).

#### `WF-BNK-005`: Bank Reconciliation Summary & Reconciliation Statement PDF Print / Export (`Ctrl+P`, `Ctrl+E`)
- **Evidence**: `[manual:brs]` (§Bank Reconciliation Summary), `[doc59]` §3.3, `[skill:ux-std]` `[observed]`
- **Navigation Entry**: On `N -> B`, press `Ctrl+P` (`report.print`) or `Ctrl+E` (`report.export`) -> invokes `POST /api/v1/companies/{companyId}/reports/brs/pdf?bankLedgerId={id}&asOfDate={date}&includeReconciled={bool}`.
- **Expected Outputs & Oracles**: Deterministic Brand Identity `v0.2.0` PDF (`Manrope 4.505` `tabular-nums` on `₹` amounts, `JetBrains Mono 2.304` dotted zero on voucher/instrument/UTR numbers) displaying Company header, Bank Ledger details (Account/IFSC), Balance as per Company Books, itemized Unpresented Cheques/Payments (Cr), Uncredited Deposits/Receipts (Dr), Computed Bank Balance, Statement Closing Balance, and Variance (`₹ 0.00`). Swing dispatches through `DesktopPrintCoordinator.dispatchServerPdf` + `PrintAttemptLedger`.

---

### Domain 2: Cheque Register & Cheque Printing (`N -> C`)

#### `WF-BNK-006`: Cheque Book Range Configuration & 7-Bucket Cheque Register Drill-Down
- **Evidence**: `[manual:cheque]` (§Quick and One-time Set Up, §Easy Tracking of Cheques), `[doc59]` §2.3 `[observed]`
- **Preconditions**: Active Bank Ledger (`Bank Accounts` / `Bank OD A/c`).
- **Navigation Entry**:
  - Gateway: `N` (`BaNking`) -> `C` (`Cheque Register & Printing`) (or `N -> R` alias); `Alt+G` -> `Cheque Register`.
- **Field-by-Field Keyboard Flow**:
  1. **Configure Cheque Range (`Alt+N` / `banking.chequeBookCreate`)**: Opens `banking.chequeBookCreate` modal: select Bank Ledger (dropdown — NEVER raw UUID!), enter `bookName`, optional `prefix`, `fromNumber`, `toNumber` (auto-displays `numberOfCheques = toNumber - fromNumber + 1`, capped `<= 10,000`). `Ctrl+A` -> `POST /api/v1/companies/{companyId}/banking/cheque-books` (rejects overlapping ranges on same bank ledger with `409 MC-BNK-CHEQUE-RANGE-OVERLAP`).
  2. **Automatic Leaf Sync from Vouchers**: Whenever a `Payment` / `Contra` / `Receipt` voucher is posted with a `CHEQUE` bank allocation matching an existing leaf number on that `bank_ledger_id`, `VoucherService` automatically transitions `mc_cheque_leaf` to `'POST_DATED'` (if `is_post_dated = true`) or `'ISSUED'` (if normal posted), populating `journal_id`, `payee_name`, `cheque_date`, `amount`. Altering/cancelling the voucher updates or releases/cancels the leaf cleanly.
  3. **Cheque Register Summary & Drill-Down (`GET /api/v1/companies/{companyId}/banking/cheques/register?bankLedgerId={id}&status={bucket}&search={q}&fromNumber={n}&toNumber={m}&minAmount={a}&maxAmount={b}`)**:
     Computes and displays all **7 canonical TallyPrime status buckets** (per bank ledger and per cheque book):
     - **`AVAILABLE`**: Unused leaves in configured books (`status = 'AVAILABLE'`).
     - **`UNRECONCILED`**: Issued cheques (`status = 'ISSUED'`) whose `mc_bank_allocation.bankers_date IS NULL`.
     - **`RECONCILED`**: Issued cheques (`status = 'ISSUED'`) whose `mc_bank_allocation.bankers_date IS NOT NULL`.
     - **`BLANK`**: Leaves explicitly reserved as blank cheques (`status = 'BLANK'`).
     - **`CANCELLED`**: Leaves marked cancelled/spoiled (`status IN ('CANCELLED','BLANK_CANCELLED','SPOILED')`) or linked to `CANCELLED` vouchers.
     - **`POST_DATED`**: Leaves linked to `is_post_dated = true` vouchers (`status = 'POST_DATED'`).
     - **`OUT_OF_RANGE`**: Posted `CHEQUE` `mc_bank_allocation` rows whose `instrument_no` does NOT fall inside any active `mc_cheque_book` range for that bank ledger!
  4. **Search & Status Mutation (`Alt+X` Cancel / `Alt+B` Mark Blank)**:
     - Filter by instrument number, party/favouring name, amount range, or leaf range.
     - Highlight an `AVAILABLE` or `BLANK` leaf -> press `Alt+X` (`banking.chequeMarkCancelled`) or `Alt+B` (`banking.chequeMarkBlank`) -> opens `banking.chequeStatus` modal requiring mandatory `reason` (min 3 chars) -> `PUT /api/v1/companies/{companyId}/banking/cheques/leaves/{leafId}/status` -> updates status, records `cancel_reason`/`cancelled_at`/`cancelled_by`, appends `CHEQUE_LEAF_STATUS_CHANGE` `MC-AUDIT-2` event.
- **Validation & Negative Paths**:
  - Overlapping cheque range on same bank -> `409 MC-BNK-CHEQUE-RANGE-OVERLAP`.
  - Marking an already `ISSUED` & reconciled cheque as `AVAILABLE` or `BLANK` -> `409 MC-BNK-LEAF-ALREADY-ISSUED` (must alter/cancel voucher first).
  - Missing cancellation reason -> `422 MC-BNK-REASON-REQUIRED`.
- **Expected Outputs & Oracles**: Sum of in-range leaves across (`Available + Unreconciled + Reconciled + Blank + Cancelled + Post-Dated`) equals total `number_of_leaves` of all cheque books for that bank; `Out of Range` cleanly surfaces ad-hoc cheque numbers.

#### `WF-BNK-007`: Cheque Printing Geometry Configuration & Live A/c Payee Cheque PDF / Swing Print Handoff (`N -> C -> P`)
- **Evidence**: `[manual:cheque]` (§Cheque Printing, §Quick and One-time Set Up), `[doc59]` §2.2 (`Alt+P -> Q: Cheque Printing`) `[observed]`
- **Preconditions**: Active Bank Ledger; >= 1 Payment/Contra cheque voucher or selected cheque leaf.
- **Navigation Entry**:
  - Gateway: `N -> C -> P` (or `Cheque Printing` sub-tab inside `N -> C`); Top Bar `Alt+P -> Q` (`Cheque Printing`); `Alt+G` -> `Cheque Printing`.
- **Field-by-Field Keyboard Flow**:
  1. **Configure Cheque Dimensions (`F12` / `banking.chequePrintConfig`)**:
     - Calls `GET /api/v1/companies/{companyId}/banking/cheques/print-config/{bankLedgerId}` (returns persisted `mc_cheque_print_config` or CTS-2010 Indian bank default).
     - Select Bank Template Preset (`CTS_2010_STANDARD`, `HDFC_CTS_2010`, `ICICI_CTS_2010`, `SBI_CTS_2010`, `AXIS_CTS_2010`, `CUSTOM`) which pre-populates exact millimetre geometry:
       - `widthMm` (`203.00` standard CTS-2010), `heightMm` (`93.00`), `crossAccountPayee` (`true`), `crossText` (`"A/C PAYEE ONLY"`), `printCompanyName`, `signatoryLabel`.
       - `payeeXMm` / `payeeYMm`, `dateXMm` / `dateYMm` / `dateBoxSpacingMm` (8 `DDMMYYYY` boxes), `amountWordsXMm` / `amountWordsYMm` / `amountWordsLine2YMm` (via `IndianAmountInWords` e.g. `"Rupees Twenty Five Thousand Only"`), `amountFiguresXMm` / `amountFiguresYMm` (`"25,000.00/-"`).
     - Save via `PUT /api/v1/companies/{companyId}/banking/cheques/print-config/{bankLedgerId}`.
  2. **Cheques Pending Printing Queue & Live A/c Payee PDF Print (`Ctrl+P` / `banking.chequePrint`)**:
     - Lists cheque vouchers (filterable by `Pending Print` vs `Already Printed` vs `All`, date range, and Bank Ledger).
     - Select one or more cheques -> press `Ctrl+P` -> invokes `POST /api/v1/companies/{companyId}/reports/cheque-print/pdf` (alias `POST /api/v1/companies/{companyId}/banking/cheques/print-pdf`) with `{ bankLedgerId, journalIds / leafIds, overrideConfig?, omitDate? }`.
     - Server renders exact millimetre-positioned PDF (`PDRectangle(widthMm * 72 / 25.4, heightMm * 72 / 25.4)`) with diagonal parallel **A/C PAYEE ONLY** crossing lines in top-left when `crossAccountPayee = true`, `DDMMYYYY` spaced digits, Indian Rupees in words (`IndianAmountInWords`), and formatted figures in `Manrope 4.505` `tabular-nums`, stamps `mc_cheque_leaf.printed_at` & `printed_by`, and appends `CHEQUE_PRINTED` audit event.
     - **Swing Desktop Native Print Handoff**: Dispatches PDF bytes through `DesktopPrintCoordinator.dispatchServerPdf` -> `PagePrintAdapter` -> OS Print Spooler with 7-state `PrintAttemptLedger` custody!
- **Validation & Negative Paths**:
  - Out-of-bounds dimensions (`widthMm <= 0` or `> 300`, coordinates outside `widthMm`/`heightMm`) -> `422 MC-BNK-CHEQUE-GEOMETRY-INVALID`.
  - Cancelled voucher cannot be printed as an active cheque -> `409 MC-BNK-CHEQUE-CANCELLED`.
- **Expected Outputs & Oracles**: Non-empty valid `%PDF-` bytes with exact custom cheque page dimensions (`~575 x 264 pt` for `203 x 93 mm`), containing payee name, Indian amount in words, formatted figures, and `A/C PAYEE ONLY` crossing when enabled.

---

### Domain 3: Deposit Slips (`N -> D`)

#### `WF-BNK-008`: Cash Deposit Slip (Exact Denomination Breakdown) & Cheque Deposit Slip + PDF Print
- **Evidence**: `[manual:bnk-util]` (§Deposit Slips for Payments Received as Cash/Cheque), `[manual:cheque]` (Related: How to Print Cash and Cheque Deposit Slips), `[doc59]` §2.3 `[observed]`
- **Preconditions**: Active Bank Ledger; posted `Contra` (Cash deposited into Bank) or `Receipt` (Cheque/DD/Cash received into Bank) vouchers in selected date range.
- **Navigation Entry**:
  - Gateway: `N` (`BaNking`) -> `D` (`Deposit Slips`); `Alt+G` -> `Deposit Slips (Cash & Cheque)`.
- **Field-by-Field Keyboard Flow**:
  1. Select **Bank Ledger** (`Bank Accounts` / `Bank OD`), **Date Range** (`Alt+F2`), and mode toggle: **`Cheque Deposit Slip`** vs **`Cash Deposit Slip`**.
  2. **Cheque Deposit Slip Mode** (`GET /api/v1/companies/{companyId}/banking/deposit-slips?type=CHEQUE&bankLedgerId={id}&fromDate={from}&toDate={to}`):
     - Lists all `DR` (inward) `CHEQUE` / `DD` bank allocations for that Bank Ledger in date range: Voucher Date, Voucher No, Party / Received From, Counterparty Bank & Branch (`mc_bank_allocation.bank_name`), Instrument No, Instrument Date, Exact `BigDecimal` Amount, Reconciliation Status, and Grand Total.
     - Multi-select rows (`Space` / `Ctrl+Space`) for batch deposit slip printing (`Ctrl+P`).
  3. **Cash Deposit Slip Mode** (`GET /api/v1/companies/{companyId}/banking/deposit-slips?type=CASH&bankLedgerId={id}&fromDate={from}&toDate={to}`):
     - Lists all `DR` cash-deposit vouchers (`Contra` Cash -> Bank or `Receipt` with `CASH` / `CASH_DEPOSIT` bank allocation).
     - Highlight a Cash Deposit row -> press `Enter` -> opens **Cash Denomination Breakdown Grid** (`2000`, `500`, `200`, `100`, `50`, `20`, `10`, `5`, `2`, `1` notes/coins):
       - User enters non-negative integer count per denomination; live client (`ExactDecimal`) & server (`BigDecimal`) computes `count * faceValue` and total sum.
       - Displays exact Variance (`Voucher Amount − Denomination Total`).
       - Press `Ctrl+A` / `[S]` (`banking.depositSlipSaveDenom`) -> `PUT /api/v1/companies/{companyId}/banking/deposit-slips/cash/{journalId}/denominations` -> persists to `mc_cash_deposit_slip` ONLY when `denominationTotal.compareTo(voucherCashAmount) == 0`!
  4. **Printable Deposit Slip PDF (`Ctrl+P` / `banking.depositSlipPrint`)**:
     - Invokes `POST /api/v1/companies/{companyId}/reports/deposit-slip/pdf` with `{ type: 'CASH' | 'CHEQUE', bankLedgerId, fromDate, toDate, journalIds }`.
     - Renders bank pay-in slip layout (Company Name, Bank Account No/IFSC/Branch, Deposit Date, itemized Cheque table OR Cash Denomination table with counts & subtotals, Total in figures & `IndianAmountInWords`, Depositor signature block). Swing dispatches via `DesktopPrintCoordinator`.
- **Validation & Negative Paths**:
  - Negative integer count on any denomination -> `422 MC-BNK-DENOM-NEGATIVE`.
  - Denomination total != cash deposit voucher amount -> `422 MC-BNK-DENOM-TOTAL-MISMATCH` (shows exact difference in `₹`).
- **Expected Outputs & Oracles**: Persisted `mc_cash_deposit_slip` satisfying DB exact arithmetic `CHECK`, deterministic PDF bytes containing denomination rows and exact grand total.

---

### Domain 4: Post-Dated Summary (`N -> P`)

#### `WF-BNK-009`: Post-Dated Summary (Current vs Projected Bank Balance) & Regularize / Convert PDC to Normal Posted Voucher
- **Evidence**: `[manual:bnk-util]` (§Cheque Payments — record and track post-dated cheques), `[manual:cheque]`, `[doc59]` §2.3, `V012` (`is_post_dated`) `[observed]`
- **Preconditions**: Active company with >= 0 vouchers where `mc_journal.is_post_dated = true` (marked via `Alt+T` Web / `Ctrl+T` Swing in Voucher Entry).
- **Navigation Entry**:
  - Gateway: `N` (`BaNking`) -> `P` (`Post-Dated Summary`); `Alt+G` -> `Post-Dated Summary (Projected Bank Balance)`.
- **Field-by-Field Keyboard Flow**:
  1. Loads `GET /api/v1/companies/{companyId}/banking/post-dated-summary?ledgerId={optional}&fromDate={from}&toDate={to}&status={ALL|DUE|FUTURE}`:
     - **Summary KPI Strip (per selected Bank/Cash ledger or across all Bank/Cash ledgers)**:
       - `Current Book Balance` (exact posted non-PDC balance as of `asOfDate`).
       - `Pending PDC Receipts (Dr)` (sum of `is_post_dated = true` DR lines on bank/cash ledger).
       - `Pending PDC Payments (Cr)` (sum of `is_post_dated = true` CR lines on bank/cash ledger).
       - **`Projected Bank Balance (including PDCs)`**:
         $$\text{Projected Balance} = \text{Current Book Balance} + \text{Pending PDC Dr} - \text{Pending PDC Cr}$$
     - **PDC Register Table**: Voucher Date (PDC Maturity Date), Voucher Type & No, Bank/Cash Ledger, Party Ledger, Instrument No / Cheque No, Dr Amount, Cr Amount, Running Projected Balance, Maturity Status (`DUE_TODAY`, `OVERDUE_FOR_REGULARIZATION`, `FUTURE`).
  2. **Regularize / Convert PDC to Normal Posted Voucher (`Alt+R` / `banking.pdcRegularize`)**:
     - Highlight a PDC row -> press `Alt+R` -> opens `banking.pdcRegularize` confirmation modal showing original PDC date, default `effectivePostingDate` (defaults to PDC `voucher_date` or current working date), Bank/Party summary, and double-entry impact preview.
     - Press `Ctrl+A` / `[R]` -> `POST /api/v1/companies/{companyId}/banking/post-dated/{voucherId}/regularize` with `Idempotency-Key` and `{ effectivePostingDate, narration? }`:
       - Validates target period for `effectivePostingDate` is `OPEN` and respects `FOUR_EYES` policy if applicable.
       - Atomically sets `is_post_dated = false`, updates `effective_date = effectivePostingDate`, inserts active balanced `mc_entry` rows (`posting_batch_no = current_posting_batch_no + 1`, `COUNT(*) >= 2`, `SUM(DR) == SUM(CR) > 0`), ensures `mc_bank_allocation` row exists as `'UNRECONCILED'` (now visible in BRS!), transitions any linked `mc_cheque_leaf` from `'POST_DATED'` to `'ISSUED'`, triggers statutory/GST recomputation if applicable, and appends immutable `mc_edit_log_version` (`ALTER`) + `PDC_REGULARIZED` `MC-AUDIT-2` event!
  3. **Alter (`Enter`) or Cancel (`Alt+X` / `banking.pdcCancel`) PDC**:
     - `Enter` opens the PDC in Voucher Alteration (`VoucherGridComponent` / `VoucherEntryPanel`) preserving `is_post_dated = true`.
     - `Alt+X` invokes `POST /vouchers/{voucherId}/cancel` (retaining voucher number, releasing/cancelling linked `mc_cheque_leaf`, removing from projected balance).
  4. **Print / Export PDF (`Ctrl+P` / `banking.pdcPrint`)**:
     - Invokes `POST /api/v1/companies/{companyId}/reports/post-dated-summary/pdf`.
- **Validation & Negative Paths**:
  - Regularizing a voucher that is NOT post-dated or already `CANCELLED` -> `409 MC-BNK-PDC-INVALID-STATE`.
  - Regularizing into a `LOCKED`/`CLOSED` fiscal period -> `422 MC-ACC-PERIOD-NOT-OPEN`.
  - Double-regularization with same `Idempotency-Key` returns cached idempotent receipt; different key returns `409`.
- **Expected Outputs & Oracles**: Before regularization: `Trial Balance` / `Current Book Balance` excludes PDC (`₹ 0.00` GL impact) while `Projected Bank Balance` includes it. Immediately after regularization: `Current Book Balance` equals former `Projected Bank Balance`, voucher appears in `Trial Balance`, `Day Book`, `Bills Pending`, and `BRS` unreconciled list!

---

### Domain 5: OCR Document Staging Workbench (`N -> O`)

#### `WF-OCR-001`: Offline-First & Connector-Gated OCR Document Staging, Field Review, Override & Duplicate Detection
- **Evidence**: `[manual:pdf-stmt]` (Docs by Ira review/exceptions), `[kb]` §2.5, `[roadmap]` Phase 6 (`mc_imported_doc_staging`), `[skill:rea-egm]` §2 `[observed]`
- **Preconditions**: Active company; user has `voucher.create` / `inventory.write`.
- **Navigation Entry**:
  - Gateway: `N` (`BaNking`) -> `O` (`OCR Document Staging`); Top Bar `Alt+O` -> `OCR Document Staging`; `Alt+G` -> `OCR Document Staging Queue`.
- **Field-by-Field Keyboard Flow**:
  1. **Air-Gap / Connector Posture Banner**:
     - Displays `OCR Mode: Offline Local Staging (Outbound OCR Connector Disabled)` by default (`moneycraft.connector.enabled = false`).
     - If user explicitly requests external OCR extraction (`useExternalOcrConnector = true`) while disabled, server fails closed with `503 MC-CONNECTOR-DISABLED` — **zero unapproved outbound HTTP calls**!
  2. **Stage New Document (`Alt+N` / `banking.ocrStageDocument`)**:
     - Opens `banking.ocrStaging` modal (`[S/s]` Stage, `[C/c]` Cancel): upload PDF/image file (encrypted at rest via Tink `AES256-GCM` into `mc_imported_doc_staging.encrypted_blob_gcm` with SHA-256 hash) OR paste structured OCR JSON / enter extracted invoice fields (`targetVoucherCategory`: `PURCHASE` | `EXPENSE_PAYMENT` | `SALES` | `CREDIT_NOTE` | `DEBIT_NOTE`, `supplierName`, `supplierGstin`, `invoiceNumber`, `invoiceDate`, `taxableAmount`, `cgstAmount`, `sgstAmount`, `igstAmount`, `cessAmount`, `totalAmount`, optional `lineItems[]` with `description`, `hsnSacCode`, `quantity`, `rate`, `taxableValue`, `gstRatePct`, and `confidencePct`).
     - Server validates `ExactMoneyValidator` exact scale (`RoundingMode.UNNECESSARY`), validates GSTIN Mod-36 checksum (warning flag if invalid), and executes **Duplicate Supplier Invoice Detection**:
       - Checks `mc_journal` (matching `company_id`, `lower(supplier_invoice_no)`, and `party_gstin` or `party_ledger_id` where `status <> 'CANCELLED'`) AND existing non-rejected `mc_imported_doc_staging` rows.
       - Populates `duplicateWarning`, `duplicateOfJournalId`, `duplicateOfDocId`, and real `confidencePct` (NEVER hardcoded `"98.50"`!).
  3. **Review & Edit / Override Extracted Fields (`Enter` / `Alt+E` / `banking.ocrEditFields`)**:
     - Opens `banking.ocrReview` split review drawer/modal showing:
       - File metadata & SHA-256 fingerprint, OCR provider (`LOCAL_MANUAL` / `LOCAL_JSON_STRUCTURED`), color-coded **Confidence Badge** (`>= 90%` jade, `75%–89.99%` amber, `< 75%` crimson), and **Duplicate Warning Banner** if matched!
       - Editable fields: Supplier Name, Supplier GSTIN, Mapped Party Ledger (typeahead dropdown), Counter Ledger (Purchase / Expense / Bank), Invoice No, Invoice Date, Line Items table (Description, HSN/SAC, Qty, Rate, Taxable Value, GST Rate %, CGST/SGST/IGST/Cess), live `ExactDecimal` check verifying `taxableAmount + cgst + sgst + igst + cess == totalAmount`.
     - Save overrides via `PUT /api/v1/companies/{companyId}/banking/ocr-staging/documents/{docId}` (optimistic concurrency via `versionNo`, transitions `review_status -> 'IN_REVIEW'`, re-runs duplicate invoice check!).
- **Validation & Negative Paths**:
  - `taxableAmount + taxAmount != totalAmount` (when both supplied) -> `422 MC-OCR-AMOUNT-MISMATCH`.
  - External OCR requested when SPI disabled -> `503 MC-CONNECTOR-DISABLED` (zero network socket opened).
  - Editing an already `APPROVED_CONVERTED` document -> `409 MC-OCR-ALREADY-CONVERTED`.
- **Expected Outputs & Oracles**: Persisted Tink-encrypted document blob + exact `BigDecimal` amounts + real confidence score + accurate duplicate invoice linkage.

#### `WF-OCR-002`: Convert Staged OCR Document to Draft/Posted Purchase or Payment Voucher OR Reject / Archive
- **Evidence**: `[kb]` §2.5, `V007` (`chk_mc_imported_doc_human_review_required`), `[skill:acct-inv]` `[observed]`
- **Preconditions**: Staged OCR document in `EXTRACTED_PENDING_REVIEW` or `IN_REVIEW`.
- **Navigation Entry**: Inside `N -> O` queue, highlight document -> press `Ctrl+A` / `Alt+V` (`banking.ocrConvertVoucher`) OR `Alt+X` (`banking.ocrRejectDocument`).
- **Field-by-Field Keyboard Flow**:
  1. **Convert to Draft or Posted Voucher (`POST /api/v1/companies/{companyId}/banking/ocr-staging/documents/{docId}/approve-convert` with `Idempotency-Key`)**:
     - User chooses `conversionMode`: **`DRAFT`** (creates `DRAFT` voucher ready for Maker-Checker review) OR **`POSTED`** (posts immediately into GL/GST respecting `FOUR_EYES` policy), `voucherTypeName` (`Purchase`, `Payment`, `Sales`, `Credit Note`, `Debit Note`), `partyLedgerId`, `expenseOrPurchaseLedgerId`, optional GST Duty Ledgers (`cgstLedgerId`, `sgstLedgerId`, `igstLedgerId`, `cessLedgerId`), `verifiedTotalAmount`, `voucherDate`, `narration`, and `allowDuplicateOverride` (required `true` if duplicate invoice was flagged!).
     - Server creates the voucher carrying **`mc_journal.ocr_document_id = docId`** provenance, full GST duty ledger lines when tax > 0, bill-wise `NEW_REF` (for Purchase/Sales) or `AGST_REF` (for Payment), updates `mc_imported_doc_staging` (`review_status = 'APPROVED_CONVERTED'`, `promoted_journal_id = voucher.id`, `reviewed_by = actor`, `reviewed_at = now()`), and writes `OCR_DOCUMENT_APPROVE_CONVERT` audit event.
  2. **Reject / Archive with Mandatory Reason (`POST /api/v1/companies/{companyId}/banking/ocr-staging/documents/{docId}/reject`)**:
     - Opens `banking.ocrReject` modal requiring `targetStatus` (`REJECTED`, `REJECTED_DUPLICATE`, or `ARCHIVED`) and mandatory `reason` (`>= 5` chars).
     - Updates `review_status`, `rejection_reason`, `reviewed_by`, `reviewed_at`, increments `version_no`, and logs `OCR_DOCUMENT_REJECT` audit event.
- **Validation & Negative Paths**:
  - Duplicate supplier invoice detected & `allowDuplicateOverride != true` -> `409 MC-OCR-DUPLICATE-INVOICE`.
  - Missing `Idempotency-Key` on conversion (when header enforced) or replay with same key returns idempotent result without creating a second voucher!
  - Missing reject reason -> `422 MC-OCR-REJECT-REASON-REQUIRED`.
- **Expected Outputs & Oracles**: Exact provenance link `mc_journal.ocr_document_id == mc_imported_doc_staging.id` AND `mc_imported_doc_staging.promoted_journal_id == mc_journal.id`; balanced double-entry voucher matching `DRAFT` or `POSTED` mode requested.

---

### Domain 6: `SUPER_ADMIN` Connected Portals & Connected Banking Vault (`GOV-D01..39` + `ICICI_CIB`, `HDFC_CBX`, `AXIS_CORP`, `SBI_CMP`, `AGGREGATOR_PAYOUT`)

#### `WF-VAULT-001`: Strict `SUPER_ADMIN` RBAC Isolation & 5-Minute Step-Up Auth Proof with Countdown Badge
- **Evidence**: `[doc51]` §4, `[doc52]` §3, `[onboarding]` §5, `V110PreferencesGovConfigAndNativePkceTest.java` `[observed]`
- **Preconditions**: Explicit installation-level `SUPER_ADMIN` designation in `ma_super_admin_designation` (`state = 'ACTIVE'`) for an enabled `PERSON` principal.
- **Navigation Entry**:
  - **Visible ONLY when `principal.superAdmin === true`**:
    - Top Bar `Alt+K` (`Company`) -> `G` (`Government & Banking Integrations (SUPER_ADMIN)`).
    - Top Bar `Alt+Z` (`Exchange`) -> `G` (`Government & Connected Banking Vault (SUPER_ADMIN)`).
    - Global `Alt+G` (`Go To`) -> `Connected Portals & Banking Vault (SUPER_ADMIN)`.
  - **Non-`SUPER_ADMIN` Isolation**: `INSTALLATION_OWNER`, `COMPANY_ADMIN`, `ACCOUNTANT`, `VIEWER`, `SERVICE` API keys, and ordinary `security.admin` MUST NOT see any Vault menu item or `Alt+G` entry; direct navigation to `/app/admin/government-integrations` is blocked by `superAdminGuard`; every `/api/v1/admin/government-*` and `/api/v1/admin/outbound-connectors/status` endpoint returns **`403 MC-SUPER-ADMIN-REQUIRED`** and appends a `DENIED` row to `ma_gov_audit_event`.
- **Field-by-Field Keyboard Flow (5-Minute Step-Up Proof)**:
  1. Triggering any sensitive vault mutation (`CREATE`, `UPDATE`, `STAGE_CREDENTIAL`, `ROTATE`, `VALIDATE`, `ACTIVATE`, `DISABLE`) opens `government.stepUp` modal (`[V/v]` Verify & Continue, `[C/c]` Cancel) displaying target profile, action, and expected revision.
  2. Super Admin enters password (`type="password"` Web / `JPasswordField` Swing; wiped immediately after POST) -> `POST /api/v1/auth/step-up/password` with `{ password, targetProfileId, action, expectedRevision }`.
  3. Server verifies Argon2id hash, refreshes `ma_principal.last_authenticated_at`, mints single-use 5-minute `ma_step_up_intent` (`expiresAt = now + 5 min`), and returns `{ stepUpIntentId, expiresAt, action, targetProfileId, expectedRevision }`.
  4. **5-Minute Step-Up Countdown Badge (Web & Swing)**: UI displays an active live countdown pill (`Step-Up Verified: 04:59` ticking every second against `expiresAt`, turning warning under `01:00`, transitioning to `Step-Up Expired — Re-Verify Required` at `00:00`).
  5. Target mutation transmits `Idempotency-Key` (UUID), `If-Match` (`"gov:<profileId>:<revision>"`), AND step-up proof via **`X-Step-Up-Proof`** (and backward-compatible **`X-Step-Up-Intent`** / body `stepUpIntentId`).
- **Validation & Negative Paths**:
  - Wrong password -> `401 MC-STEP-UP-INVALID-CREDENTIALS` + `DENIED` audit event.
  - Replaying a consumed single-use intent -> `403 MC-STEP-UP-REPLAYED` (except exact same `Idempotency-Key` receipt replay per `[doc52]` §3!).
  - Expired (> 5 min) intent -> `403 MC-STEP-UP-EXPIRED`.
  - Mismatched action/profile/revision -> `403 MC-STEP-UP-BINDING-MISMATCH`.
- **Expected Outputs & Oracles**: Zero non-`SUPER_ADMIN` leakage in UI menus or HTTP responses (`403`); every step-up mint/deny/consume logged in immutable `ma_gov_audit_event`.

#### `WF-VAULT-002`: Profile Lifecycle, Write-Only Tink AEAD Secret Staging & Key Rotation (`GOV-D01..39` + 5 Connected Banks)
- **Evidence**: `[doc51]` §4.1–§4.3, `[doc52]` §3, `[gov-csv]`, `[onboarding]` §2–§3 `[observed]`
- **Preconditions**: Active `SUPER_ADMIN` session.
- **Field-by-Field Keyboard Flow**:
  1. **Browse Reconciled Inventory (44 Rows)**: Tab 2 loads `GET /api/v1/admin/government-interface-inventory` showing all 39 `GOV-D01..GOV-D39` statutory capabilities + 5 Connected Banking capabilities (`BANK-CB01..CB05`: `ICICI_CIB`, `HDFC_CBX`, `AXIS_CORP`, `SBI_CMP`, `AGGREGATOR_PAYOUT`), filterable by search & channel class.
  2. **Create / Edit Draft Profile (`POST / PUT /api/v1/admin/government-integration-profiles`)**:
     - Closed schema ONLY (unknown fields rejected `400 MC-GOV-UNKNOWN-FIELD`; arbitrary endpoint URLs rejected `400 MC-GOV-ARBITRARY-URL-FORBIDDEN`; cross-environment endpoint substitution rejected `400 MC-GOV-ENDPOINT-ENV-MISMATCH`).
     - Bind to `companyId`, `environment` (`SANDBOX` or `PRODUCTION`), `providerCode`, closed `endpointProfileId`, `registrationRef` (GSTIN verified against `mc_gst_registration` of `companyId`, PAN/TAN regex, or `CORPORATE_BANK_ID`), sorted `allowedOperationIds`, `consentEvidenceRef` (mandatory for `PRODUCTION`), optional `certificateFingerprintSha256`, and for `CONNECTED_BANKING` profiles optional **`bankLedgerId`** (`mapped_bank_ledger_id` verified against `mc_ledger` under `Bank Accounts`/`Bank OD A/c` of `companyId`).
     - Always creates in `DRAFT` (disabled) state. Updating metadata invalidates any prior validation (`last_validation_status = 'INVALIDATED'`).
  3. **Write-Only Tink AEAD Credential Staging & Rotation (`POST .../credential-versions`)**:
     - Displays only provider-admitted slot names (`slotKey`, `label`, `secretKind`, `maxLength`) with neutral metadata status badges (`Configured`, `Missing`, `Expired`, `Validation failed`) and key/credential revision number (`cred:v1`, `cred:v2`).
     - Super Admin enters replacement secrets (`autocomplete="new-password"` / `JPasswordField`); **Rotate Credentials** stages a new `ma_gov_credential_version` encrypted via Tink `GCM_PAYLOAD` with AAD binding `(installationId|profileId|environment|companyId|registrationRef|credentialRevision)`.
     - Transient inputs are wiped from memory immediately after TLS POST (`finally` block); API returns ONLY `{ credentialVersionId, profileId, credentialRevision, profileRevision, environmentNamespace, credentialSlots (status metadata only), etag }`.
     - **Version History Readback (`GET .../credential-versions`)**: Returns non-secret version rows (`credentialVersionId`, `credentialRevision`, `state`: `STAGED|ACTIVE|RETIRED|REVOKED|COMPROMISED`, `slotKeys`, `stagedAt`, `activatedAt`, `retiredAt`) — ZERO secrets or ciphertexts!
- **Validation & Negative Paths**:
  - Any secret plaintext or ciphertext appearing in any `GET`/`POST`/`PUT` response or audit log -> P0 security violation!
  - Cross-company GSTIN or bank ledger binding -> `422 MC-GOV-REGISTRATION-MISMATCH` / `MC-GOV-BANK-LEDGER-MISMATCH`.
  - Activating a `REVOKED` or `COMPROMISED` credential version -> `409 MC-GOV-CREDENTIAL-REVOKED`.

#### `WF-VAULT-003`: Outbound Connector SPI Posture, Egress Allowlist & Safe `202` Asynchronous Connection Probe + Activate / Disable
- **Evidence**: `[doc51]` §4.3–§4.4, `[doc52]` §3, `EgressAllowlistValidator.java`, `GovernmentIntegrationService.java:1390-1496` `[observed]`
- **Field-by-Field Keyboard Flow**:
  1. **Outbound Connector SPI & Egress Allowlist Visibility (`GET /api/v1/admin/outbound-connectors/status`, `SUPER_ADMIN` only)**:
     - Returns global `connectorSpiEnabled` (`false` by default in air-gapped posture), configured `egressHostnameAllowlist[]`, and registered connector descriptors (`EINVOICE_NIC`, `EINVOICE_IRP6`, `EWAYBILL_NIC`, `GSTIN_LOOKUP`, `GSTN_IMS`, `GSP_UNIFIED`, `ITD_ERI_TYPE2`, `PROTEAN_PAN_VERIFY`, `ICICI_CIB`, `HDFC_CBX`, `AXIS_CORP`, `SBI_CMP`, `AGGREGATOR_PAYOUT`, `OCR_ENGINE`) with their approved hostnames.
  2. **Safe `202 Accepted` Asynchronous Probe (`POST .../validations` -> `202` + `Location` -> `GET .../validations/{validationId}`)**:
     - Discloses exact read-only probe operation & side-effect note before execution (never files returns, never generates/cancels IRN/EWB, never initiates bank payment).
     - Commits durable `PENDING` `ma_gov_validation_job` inside short TX, executes probe **strictly outside DB locks**:
       - When `connectorSpiEnabled == false` (air-gapped default):
         - `SANDBOX` profile -> deterministic `SANDBOX_ENVELOPE_AND_SCHEMA_SELF_CHECK` (`SUCCEEDED`, HTTP 200 internal self-check, zero outbound sockets opened!).
         - `PRODUCTION` profile -> deterministic `AIRGAPPED_SPI_DISABLED` (`NOT_VALIDATED`, `MC-CONNECTOR-DISABLED`, zero outbound sockets opened!).
       - When `connectorSpiEnabled == true`: enforces HTTPS + `EgressAllowlistValidator`, performs safe GET health/auth probe, redacts any echoed secret tokens via `redactSecrets()`, and maps timeout to `UNCERTAIN` (`504`).
     - Re-verifies authority & revision before updating profile `status = 'VALIDATED'`.
  3. **Atomic Activate (`POST .../activate`) & Audited Disable (`POST .../disable`)**:
     - Activate requires fresh step-up, `If-Match`, `Idempotency-Key`, and a `SUCCEEDED` `validationId` matching the EXACT current `(profile.revision, profile.stagedCredentialRevision)`; atomically retires prior `ACTIVE` credential version and activates new version.
     - Disable requires `reasonCode` (`ROTATION_MAINTENANCE`, `CONSENT_REVOKED`, `SUSPECTED_COMPROMISE`, `PROVIDER_OUTAGE`, `DECOMMISSIONED`) + `reconciliationNote`; `CONSENT_REVOKED` and `SUSPECTED_COMPROMISE` immediately revoke/compromise credential versions preventing rollback!
  4. **Connectivity & Audit History (`GET .../audit`)**: Displays timestamp, actor, action, revision, outcome, reason code, **sanitised detail**, and correlation ID.

#### `WF-VAULT-004`: Connected Banking Account-to-Bank-Ledger Mapping, Air-Gap-Safe Statement Pull & Payment Instruction Staging
- **Evidence**: `[onboarding]` §3, `[manual:con-bank]`, `[manual:epay]`, `[doc51]` §4 `[observed]`
- **Preconditions**: Active `CONNECTED_BANKING` profile (`ICICI_CIB`, `HDFC_CBX`, `AXIS_CORP`, `SBI_CMP`, or `AGGREGATOR_PAYOUT`) mapped to a company Bank Account / Bank OD ledger (`mapped_bank_ledger_id`).
- **Field-by-Field Keyboard Flow**:
  1. **Map Connected Banking Profile to Company Bank Ledger**: In Vault profile editor (for any `CONNECTED_BANKING` provider), select target `Bank Accounts` / `Bank OD A/c` ledger of `companyId` (`mappedBankLedgerId`). Server validates ledger belongs to `companyId` and its group is `Bank Accounts` or `Bank OD A/c`.
  2. **Connected Statement Pull into Auto-BRS (`POST /api/v1/companies/{companyId}/banking/connected/{profileId}/pull-statement`)**:
     - Requires active profile with `BANK-STMT-PULL` in `allowedOperationIds` and mapped `bankLedgerId`.
     - If `connectorSpiEnabled == false` & `environment == 'PRODUCTION'` -> fails closed `503 MC-CONNECTOR-DISABLED` (zero outbound call).
     - If `environment == 'SANDBOX'` (deterministic sandbox/dry-run mode) OR live connector enabled -> ingests returned statement lines directly into `mc_bank_statement_import` / `mc_bank_statement_line` (reusing `WF-BNK-002` idempotent SHA-256 pipeline!) and records `mc_connected_bank_payout_staging` (`operation_type = 'STATEMENT_PULL'`) + `MC-AUDIT-2` event.
  3. **Stage Payment Instruction (`POST /api/v1/companies/{companyId}/banking/connected/{profileId}/stage-payout`)**:
     - Links a posted `Payment` voucher (`journalId`) for that `bankLedgerId` with beneficiary account/IFSC/mode (`NEFT`/`RTGS`/`IMPS`/`UPI`) into `mc_connected_bank_payout_staging` (`status = 'STAGED'` or `'SANDBOX_SIMULATED'` in sandbox — NEVER transmits live funds when air-gapped!).
     - Lists staged instructions via `GET /api/v1/companies/{companyId}/banking/connected/{profileId}/staging` with masked beneficiary account numbers (e.g. `XXXXXX5678`).
- **Validation & Negative Paths**:
  - Attempting statement pull or payout staging on a `DISABLED` / `DRAFT` profile or unpermitted operation -> `409 MC-GOV-PROFILE-NOT-ACTIVE` / `403 MC-GOV-OPERATION-NOT-PERMITTED`.
  - Cross-company `bankLedgerId` or non-bank ledger -> `422 MC-GOV-BANK-LEDGER-MISMATCH`.
  - Air-gapped `PRODUCTION` pull/dispatch -> `503 MC-CONNECTOR-DISABLED` (zero network traffic).

---

## 4. Wave 7 Verification Oracles (`ORACLE-BNK-001`..`ORACLE-VAULT-002`)

| Oracle ID | Verification Scenario | Exact Expected Mathematical / Security Assertion |
|---|---|---|
| `ORACLE-BNK-001` | Auto-BRS CSV + MT940 + CAMT.053 + Excel import & idempotent re-import | Re-importing identical statement SHA-256 adds `0` duplicate `mc_bank_statement_line` rows; `Balance as per Books - Unref Dr + Unref Cr == Computed Bank Balance` to `₹ 0.00`. |
| `ORACLE-BNK-002` | Potential Matches (`Exact` vs `Probable`) + Accept/Reject/Unmatch | Pass 1 matches exact instrument+amount (`100.00`); Pass 2 stages `SUGGESTED` probable match (`80–95`); Unmatch restores `bankers_date = NULL` & `match_status = 'UNMATCHED'` with zero residual diff. |
| `ORACLE-BNK-003` | Consolidated Multi-Entry Voucher Creation from 2 Unmatched Bank Lines + `AGST_REF` | 2 bank lines (`₹ 30,000.00` + `₹ 20,000.00` = `₹ 50,000.00`) create 1 balanced Payment voucher settling 2 open vendor bills via `AGST_REF`, stamping `bankers_date`, reducing open bills by `₹ 50,000.00`, and setting both statement lines `VOUCHER_CREATED`. |
| `ORACLE-BNK-004` | Cheque Book + Voucher Sync + 7-Bucket Register + A/c Payee Cheque PDF | 50-leaf book: 1 posted cheque (`UNRECONCILED`), 1 reconciled cheque (`RECONCILED`), 1 PDC (`POST_DATED`), 1 marked `BLANK`, 1 `CANCELLED`, 45 `AVAILABLE`, plus 1 ad-hoc cheque in `OUT_OF_RANGE`; Cheque PDF returns valid `%PDF-` with CTS-2010 `203 x 93 mm` page & `A/C PAYEE ONLY`. |
| `ORACLE-BNK-005` | Cash Deposit Slip Denomination Exact Reconciliation | `₹ 12,870.00` cash deposit: `20x500 + 10x200 + 8x100 + 1x50 + 1x20 = 12,870.00` succeeds (`₹ 0.00` diff) & generates PDF; `12,850.00` fails `422 MC-BNK-DENOM-TOTAL-MISMATCH`. |
| `ORACLE-BNK-006` | Post-Dated Summary & PDC Regularization | ₹ 40,000.00 PDC Payment shows `₹ 0.00` GL impact in Trial Balance while `Projected Bank Balance = Current Balance - 40,000.00`; after Regularize, `is_post_dated = false`, `mc_entry` posts `Dr Party / Cr Bank 40,000.00`, `mc_cheque_leaf` becomes `ISSUED`, and `Current Balance == former Projected Balance`. |
| `ORACLE-OCR-001` | Offline OCR Staging + Duplicate Detection + Edit + Draft/Posted Conversion + Reject | Staging duplicate supplier invoice flags `duplicateOfJournalId`; editing recalculates GST total; converting with `conversionMode=DRAFT` creates `DRAFT` voucher with `mc_journal.ocr_document_id = doc.id`; external OCR while SPI disabled returns `503 MC-CONNECTOR-DISABLED`. |
| `ORACLE-VAULT-001` | `SUPER_ADMIN` RBAC, 5-Min Step-Up (`X-Step-Up-Proof`), Write-Only Tink & `202` Safe Probe | Non-`SUPER_ADMIN` (`INSTALLATION_OWNER`, `COMPANY_ADMIN`, `ACCOUNTANT`) receives `403` on all vault endpoints and sees zero vault menus; `GET`/`PUT`/`audit` never leak secrets or ciphertexts; `SANDBOX` probe returns `202` + `VALIDATED` with zero outbound network calls; `PRODUCTION` air-gapped probe returns `NOT_VALIDATED` (`MC-CONNECTOR-DISABLED`). |
| `ORACLE-VAULT-002` | Connected Banking Bank-Ledger Mapping + Sandbox Statement Pull & Payout Staging | Mapping `ICICI_CIB` profile to `HDFC/ICICI Bank` ledger succeeds; cross-company/non-bank ledger fails `422`; sandbox statement pull populates `mc_bank_statement_line`; payout staging masks account no and never initiates real transfer when air-gapped. |
