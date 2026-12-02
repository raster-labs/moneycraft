# MoneyCraft 1.0.0 / 1.1.0 — Wave 3 Clean-Room Parity Gap Matrix (`PARITY_GAP_MATRIX.md`)

> **Wave**: Wave 3 — Complete 24-Voucher Engine, 3 Entry Modes, Conditional Sub-Allocations, Approval Queue & Day Book / Registers (`WF-VCH-*`, `KEY-VCH-*`)
> **Audit Methodology**: Direct read-only code audit of live Spring Boot 4.1 REST controllers, services, DTOs, Flyway SQL migrations, OpenAPI spec, Angular 22 components/services/models/shortcut registries, and Java 25 Swing desktop frames/panels/clients/DTOs/registries (NOT comments or mocked tests).
> **Status Taxonomy**: `PASS` | `PARTIAL` | `MISSING` | `BEHAVIOR_DRIFT` (`N/A` strictly where a layer has no ownership of a client-only surface).

---

## 1. Executive Summary & Prioritized Gap Totals

| Owning Layer | Owner Sub-Agent | P0 (Blocker / Data Corruption / Broken Wire / Dead UX) | P1 (Contract / Parity Drift / Missing Sub-Flow) | P2 (Secondary Hardening / Edge Sort) | Total Gaps |
|---|---|---|---|---|---|
| **Server (`server/`)** | `mc-spring-backend-engineer` *(+ `mc-db-schema-architect` for Flyway)* | **3** | **4** | **1** | **8** |
| **Web (`ui/`)** | `mc-angular-ux-engineer` | **4** | **5** | **0** | **9** |
| **Swing Desktop (`desktop/`)** | `mc-swing-desktop-engineer` | **7** | **3** | **0** | **10** |
| **Wave 3 Total** | — | **14** | **12** | **1** | **27** |

> **Critical Systemic Findings**:
> 1. **Server (`server/`)**: Has **zero `DELETE /vouchers/{id}` endpoint** (`Alt+D`), **zero persisted `is_post_dated` column/DTO/deferral** (`Alt+T`/`Ctrl+T`), **zero `POST /vouchers/{id}/reject` endpoint**, omits `createdBy`/`approvedBy`/`postedBy`/`approvalPolicy` from `VoucherSummaryDto` (breaking Maker-Checker Approval Queue display & SoD), crashes with a PostgreSQL 500 `chk_mc_journal_four_eyes` violation on `OPTIONAL`/`MEMORANDUM`/`REVERSING_JOURNAL` vouchers created on `FOUR_EYES` types, suggests **inverted `"DR"` tax lines on Purchase Return `DEBIT_NOTE`**, silently skips batch quantity reconciliation & `"Primary Batch"` enforcement, omits `JOB_WORK_OUT_ORDER`/`JOB_WORK_IN_ORDER` from inventory direction & fulfillment, wipes `accountingLedgerId` on inventory read, lacks `discountAmount` & counterparty `bankName`, and seeds duplicate `Ctrl+F9` on both `Memorandum` and `Purchase Order`.
> 2. **Web (`ui/`)**: **`ApprovalQueueComponent` is 100% broken against the live server** (queries non-existent `status='PENDING_APPROVAL'` -> 0 pending rows; never fetches `'APPROVED'`; `confirmApprove` omits `postImmediately: true` yet claims `"Approved & posted"` and drops the row; zero Reject flow), **reverses stock movement direction & GST tax sides on `Credit Note` and `Debit Note`** (Credit Note subtracts stock; Debit Note adds stock & inverts tax!), submits **Sales/Purchase/Job-Work Orders as `OPTIONAL`** (bypassing order fulfillment), renders `"[object Object]"` in `Ctrl+Alt+U`, never persists `isPostDated` (and displays false `Ctrl+T` badge), has zero `editor.dirty` guard on `PageUp`/`PageDown`, deletes the wrong row on `Ctrl+D`, fakes `Alt+D` locally, disables editing past 50 lines in `CdkVirtualScrollViewport`, breaks multi-category Cost Centres, lacks `Alt+D` and visual multi-select in Day Book, and leaks `OPTIONAL`/`MEMORANDUM` totals into Day Book footer.
> 3. **Swing Desktop (`desktop/`)**: Voucher Entry is a **disconnected 7-field toy form** that **NEVER calls `POST /vouchers` on new vouchers** (fakes `"Voucher accepted"` locally!), sends fabricated `UUID.nameUUIDFromBytes`, invalid `"REGULAR"` posting nature, hardcoded `"SAVE_DRAFT"`, and fake CR ledger UUID `00000000-0000-0000-0000-000000000002` on alter; has **zero Entry Mode canvas switching** (`VOUCHER_MODES` omits `SINGLE_ENTRY`/`DOUBLE_ENTRY`); hardcodes `F10` to `"Memorandum"`; has **ZERO of the 4 Conditional Sub-Allocation Popovers**; stubs `Ctrl+I`, `Ctrl+Alt+F`, `Ctrl+D`, `Ctrl+R`, `PageUp`/`PageDown`; discards the Day Book `JTable` reference (so `Alt+2`/`Alt+D`/`Alt+X`/`Space`/`Alt+R`/`Shift+Enter` mutate hardcoded fake rows or row 0 locally with zero server sync); and collapses BOTH the Approval Queue and all Voucher Registers into **one summary row** while approving a hardcoded fallback UUID `fb3a3957-f63e-4cd7-9b12-64eb27b7e1b5`!

---

## 2. Master Wave 3 Parity Audit Table

| ID | Workflow / Shortcut Area | Reference Behavior | Server (`server/`) | Web (`ui/`) | Swing (`desktop/`) | Overall | Sev | Owner Agent(s) |
|---|---|---|---|---|---|---|---|---|
| `WF-VCH-001` / `KEY-VCH-001..017` | 24 Voucher Types & `F10` Picker | All 24 predefined + custom types via `F4..F10`, `Alt+F5..F9`, `Ctrl+F5..F9`; unique non-colliding shortcuts; live `/voucher-types` + number preview | `PARTIAL` (`SRV-007`) | `BEHAVIOR_DRIFT` (`WEB-003`) | `BEHAVIOR_DRIFT` (`SWG-003`, `SWG-010`) | `BEHAVIOR_DRIFT` | **P0** | `mc-swing-desktop-engineer`, `mc-angular-ux-engineer`, `mc-spring-backend-engineer` |
| `WF-VCH-002` / `KEY-VCH-018` | `F4`/`F5`/`F6` Contra/Payment/Receipt (`Single` ↔ `Double`) | Default `SINGLE_ENTRY` with live Cash/Bank `Cur Bal` ↔ `DOUBLE_ENTRY` via `Ctrl+H`/`Alt+H` | `PASS` | `PARTIAL` (`WEB-005`) | `MISSING` (`SWG-001`, `SWG-002`) | `MISSING` | **P0** | `mc-swing-desktop-engineer`, `mc-angular-ux-engineer` |
| `WF-VCH-003` | `F7` Journal (`Double Entry` Residual Auto-Fill) | Running `Dr`/`Cr` exact `BigDecimal` residual auto-fill on Row 2+; `422` on unbalanced post | `PASS` | `PASS` | `MISSING` (`SWG-001`, `SWG-002`) | `MISSING` | **P0** | `mc-swing-desktop-engineer` |
| `WF-VCH-004` / `KEY-VCH-018, 032` | `F8`/`F9`/`Alt+F5`/`Alt+F6` Sales/Purchase/DN/CN (3 Modes & GST) | `Item`/`Accounting`/`As Voucher`; exact stock direction & tax sides; `per` skip; qty×rate & rate back-calc; dual `% + Amt` discount; live GST slabs + `is_gst_overridden`; Price Lists; `>50` editable rows | `BEHAVIOR_DRIFT` (`SRV-004`, `SRV-005`, `SRV-007`) | `BEHAVIOR_DRIFT` (`WEB-002`, `WEB-003`, `WEB-005`) | `MISSING` (`SWG-001`, `SWG-002`) | `BEHAVIOR_DRIFT` | **P0** | `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` |
| `WF-VCH-005` / `KEY-VCH-010, 015` | `Alt+F7` Stock/Mfg Journal & `Ctrl+F7` Physical Stock | Source/Dest panes, BOM Manufacturing Journal (`Ctrl+H`), Physical Stock variance, zero GL | `PARTIAL` (`SRV-005`) | `PASS` | `MISSING` (`SWG-001`, `SWG-002`) | `MISSING` | **P0** | `mc-swing-desktop-engineer`, `mc-spring-backend-engineer` |
| `WF-VCH-006` / `KEY-VCH-011..017` | O2C/P2P Orders, Delivery/Receipt, Rejections, Job Work, Material In/Out | `posting_nature='NORMAL'` populating `mc_order_line_fulfillment`; Job Work directions & order tracking | `BEHAVIOR_DRIFT` (`SRV-005`) | `BEHAVIOR_DRIFT` (`WEB-003`) | `MISSING` (`SWG-001`, `SWG-003`) | `BEHAVIOR_DRIFT` | **P0** | `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` |
| `WF-VCH-007` | Non-Posting (`Memorandum`, `Reversing Journal`) & Payroll | `₹ 0.00` GL/TB/GST impact; works cleanly under `FOUR_EYES`; reachable via `F10` | `BEHAVIOR_DRIFT` (`SRV-001`) | `PASS` | `MISSING` (`SWG-003`) | `BEHAVIOR_DRIFT` | **P0** | `mc-spring-backend-engineer`, `mc-swing-desktop-engineer` |
| `WF-VCH-008` | Sub-Allocation #1: Bill-Wise Details | `Advance`/`Agst Ref` (live `/bills/open`)/`New Ref`/`On Account`, credit days, Dr/Cr, zero-residual | `PASS` | `PASS` | `MISSING` (`SWG-004`) | `MISSING` | **P0** | `mc-swing-desktop-engineer` |
| `WF-VCH-009` | Sub-Allocation #2: Godown & Batch/Expiry | Godown, Batch/Lot, Mfg/Expiry, live available batches, strict qty sum & mandatory batch name | `BEHAVIOR_DRIFT` (`SRV-005`) | `PARTIAL` (`WEB-007`) | `MISSING` (`SWG-004`) | `BEHAVIOR_DRIFT` | **P0** | `mc-swing-desktop-engineer`, `mc-spring-backend-engineer`, `mc-angular-ux-engineer` |
| `WF-VCH-010` | Sub-Allocation #3: Cost Centre Allocations | Multi-category parallel splits (`Cost Category` -> `Cost Centre`) equaling 100% per category | `PASS` | `BEHAVIOR_DRIFT` (`WEB-007`) | `MISSING` (`SWG-004`) | `BEHAVIOR_DRIFT` | **P0** | `mc-swing-desktop-engineer`, `mc-angular-ux-engineer` |
| `WF-VCH-011` | Sub-Allocation #4: Bank Allocations | Multi-row `Cheque`/`e-Fund Transfer`/`Others`, Instrument No./Date, Favouring, Bank Name | `PARTIAL` (`SRV-006`) | `PARTIAL` (`WEB-007`) | `MISSING` (`SWG-004`) | `MISSING` | **P0** | `mc-swing-desktop-engineer`, `mc-spring-backend-engineer`, `mc-angular-ux-engineer` |
| `WF-VCH-012` / `KEY-VCH-019..034` | Lifecycle Flags & Helpers (`Ctrl+A/L/I/R/D`, `Alt+T/D/X/Q`, `Ctrl+Alt+F/U`, `PgUp/PgDn`) | JCS/`If-Match`; persisted `is_post_dated`; real `DELETE /vouchers/{id}`; live `Ctrl+I` & `Ctrl+Alt+F`; dirty-guarded `PgUp/PgDn`; focused-row `Ctrl+D`; safe `Return [R]` focus | `MISSING` (`SRV-002`, `SRV-003`) | `BEHAVIOR_DRIFT` (`WEB-003`, `WEB-004`, `WEB-006`, `WEB-009`) | `BEHAVIOR_DRIFT` (`SWG-001`, `SWG-005`, `SWG-008`, `SWG-009`) | `BEHAVIOR_DRIFT` | **P0** | All 3 engineering agents |
| `WF-VCH-013` / `KEY-VCH-026, 044` | `FOUR_EYES` vs `SINGLE_STEP` Approval Queue | Individual `DRAFT`/`APPROVED` rows with `createdBy`/`approvalPolicy`, Maker!=Checker SoD, Approve, Approve & Post, Reject with reason, Post | `BEHAVIOR_DRIFT` (`SRV-001`) | `BEHAVIOR_DRIFT` (`WEB-001`) | `BEHAVIOR_DRIFT` (`SWG-007`, `SWG-008`, `SWG-009`) | `BEHAVIOR_DRIFT` | **P0** | All 3 engineering agents |
| `WF-VCH-014` / `KEY-VCH-035..043` | Day Book (`K`) & Voucher Registers | Canonical sort; `Enter` Alter, `Alt+A`, `Alt+2`, `Alt+I`, `Alt+X`, `Alt+D`, `Space`/`Ctrl+Space` multi-select, `Alt+R/U`/`Ctrl+U` subtotal recalc, `Alt+F1`, `Shift+Enter` single-row explode | `PARTIAL` (`SRV-002`, `SRV-008`) | `PARTIAL` (`WEB-001`, `WEB-008`) | `BEHAVIOR_DRIFT` (`SWG-006`, `SWG-007`, `SWG-008`) | `BEHAVIOR_DRIFT` | **P0** | `mc-swing-desktop-engineer`, `mc-angular-ux-engineer`, `mc-spring-backend-engineer` |

---

## 3. Detailed Evidence-Cited Gap Ledger (Partitioned by Owning Layer)

---

### Layer A — Server (`moneycraft-target/server/`) — Owner: `mc-spring-backend-engineer` *(+ `mc-db-schema-architect` for Flyway)*

#### `GAP-W3-SRV-001` [P0 | `BEHAVIOR_DRIFT` — Broken `FOUR_EYES` Approval Queue Contract, Missing Reject Endpoint & Non-Normal `FOUR_EYES` DB CHECK Crash]
- **Spec IDs**: `WF-VCH-007`, `WF-VCH-013`, `KEY-VCH-044`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/accounting/dto/VoucherDtos.java:429-447` (`VoucherSummaryDto` omits `createdBy`, `createdByName`, `approvedBy`, `postedBy`, `approvalPolicy`, and `rejectionReason`!)
  - `server/src/main/java/com/raster/moneycraft/accounting/web/VoucherController.java:194-265` (has `/approve`, `/post`, `/cancel`, ZERO `POST /vouchers/{voucherId}/reject` endpoint!)
  - `server/src/main/java/com/raster/moneycraft/accounting/service/VoucherService.java:2085-2090` (`if ("FOUR_EYES".equals(vt.approvalPolicy()) && "NORMAL".equals(postingNature))` falls through to `status = 'POSTED'` with `approved_by = NULL` for `OPTIONAL`/`MEMORANDUM`/`REVERSING_JOURNAL`!) vs `server/src/main/resources/db/migration/V002__coa_ledgers_and_voucher_core.sql:795-799` (`chk_mc_journal_four_eyes`: `approval_policy <> 'FOUR_EYES' OR status NOT IN ('APPROVED','POSTED') OR (approved_by IS NOT NULL AND approved_by <> created_by)`)
- **Root Cause & Real Impact**:
  1. `GET /vouchers` cannot convey who created a voucher (`createdBy`) or whether it is `FOUR_EYES` vs `SINGLE_STEP` (`approvalPolicy`), breaking Approval Queue tabs, Maker display, and client-side Segregation of Duties (`Maker = You (Blocked)`).
  2. Checkers have **no way to Reject** a `FOUR_EYES` voucher with mandatory rejection remarks and audit trail.
  3. Creating an `OPTIONAL`, `MEMORANDUM`, or `REVERSING_JOURNAL` voucher on a `FOUR_EYES`-configured voucher type with `action = 'POST'` crashes with an unhandled PostgreSQL 500 `chk_mc_journal_four_eyes` constraint violation!
- **Acceptance Criteria**:
  1. Extend `VoucherSummaryDto` (and `VoucherService.listVouchers` SELECT) with `createdBy`, `createdByName`, `approvedBy`, `postedBy`, `approvalPolicy`, `isPostDated`, and `rejectionReason`.
  2. Add `POST /api/v1/companies/{cid}/vouchers/{voucherId}/reject` (`RejectVoucherRequest { String reason }`, `If-Match`, `Idempotency-Key`), enforcing `checker != createdBy` (`403 MC-ACC-FOUR-EYES-VIOLATION`), persisting rejection metadata (Expand-and-Contract Flyway migration), and appending `REJECT` MCA Edit Log + `MC-AUDIT-2` event.
  3. Fix `VoucherService.java:2085-2090` and/or `chk_mc_journal_four_eyes` via Expand-and-Contract Flyway migration so `OPTIONAL`/`MEMORANDUM`/`REVERSING_JOURNAL` vouchers under `FOUR_EYES` succeed cleanly without 500 errors and maintain `₹ 0.00` GL impact.

#### `GAP-W3-SRV-002` [P0 | `MISSING` — Missing `DELETE /vouchers/{voucherId}` (`Alt+D`) Endpoint, MCA Delete Policy & Unused Number Reclamation]
- **Spec IDs**: `WF-VCH-012`, `WF-VCH-014`, `KEY-VCH-028`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/accounting/web/VoucherController.java:43-281` (zero `@DeleteMapping("/{voucherId}")`)
  - `server/src/main/resources/openapi/moneycraft-v1.yaml:2211` (`/vouchers/{voucherId}` defines only `get` and `put`, no `delete`)
- **Root Cause & Real Impact**:
  - Neither Web nor Swing can delete eligible `DRAFT`, `OPTIONAL`, `MEMORANDUM`, or `REVERSING_JOURNAL` vouchers via `Alt+D`. Users are forced either into fake client-side-only deletions or stuck with orphaned drafts permanently cluttering the Approval Queue and Day Book.
- **Acceptance Criteria**:
  1. Add `DELETE /api/v1/companies/{cid}/vouchers/{voucherId}` requiring `If-Match` + `Idempotency-Key` + `voucher.delete` permission.
  2. Allow deleting `DRAFT`, `OPTIONAL`, `MEMORANDUM`, `REVERSING_JOURNAL` vouchers (asserting zero `mc_entry` rows), removing/tombstoning sub-allocations, recording a `DELETE` version in `mc_edit_log_version` + `MC-AUDIT-2` event, and recording released voucher numbers in `mc_unused_voucher_number` when series uses `AUTOMATIC_RETAIN_NUMBERS`.
  3. Reject deleting `POSTED` vouchers when `mca_edit_log_enforced = true` with `409 Conflict` (`MC-ACC-VOUCHER-DELETE-BLOCKED-MCA`, instructing user to use `Alt+X` Cancel).

#### `GAP-W3-SRV-003` [P0 | `MISSING` — Missing Persisted `is_post_dated` (`Alt+T`/`Ctrl+T`) Schema Column, DTO Fields & Deferred GL/Return Exclusion]
- **Spec IDs**: `WF-VCH-012`, `WF-VCH-014`, `KEY-VCH-020`
- **Evidence Citations**:
  - `server/src/main/resources/db/migration/V002__coa_ledgers_and_voucher_core.sql:698-795` (`mc_journal` has no `is_post_dated` boolean column)
  - `server/src/main/java/com/raster/moneycraft/accounting/dto/VoucherDtos.java:17-46, 260-312, 429-447` (`UpsertVoucherRequest`, `VoucherDetailDto`, `VoucherSummaryDto` all omit `isPostDated`)
  - `server/src/main/java/com/raster/moneycraft/accounting/service/VoucherService.java:350-418, 2080-2135` (no post-dated persistence or GL/inventory/bill deferral)
- **Root Cause & Real Impact**:
  - Toggling `Alt+T`/`Ctrl+T` Post-Dated in Web or Swing is completely discarded on save — post-dated cheques/vouchers immediately hit General Ledger, Trial Balance, Stock Valuation, and GST Returns as regular vouchers, violating `TPB-002` and TallyPrime 7.2 accounting semantics!
- **Acceptance Criteria**:
  1. Expand-and-Contract Flyway migration adding `is_post_dated BOOLEAN NOT NULL DEFAULT false` on `mc_journal` (+ index for Post-Dated Summary).
  2. Expose `Boolean isPostDated` on `UpsertVoucherRequest`, `VoucherDetailDto`, and `VoucherSummaryDto`, plus `includePostDated` filter on `GET /vouchers` and `POST_DATED_VOUCHERS` exception report support.
  3. Enforce `₹ 0.00` GL (`mc_entry`), Stock Valuation, and GSTR impact while `is_post_dated = true`; toggling `is_post_dated` from `true -> false` on Alter materializes balanced `mc_entry` + sub-ledger rows cleanly.

#### `GAP-W3-SRV-004` [P1 | `BEHAVIOR_DRIFT` — Inverted GST Tax Side (`"DR"` Instead of `"CR"`) on Purchase Return `DEBIT_NOTE` in `GstAndTdsComputationService`]
- **Spec IDs**: `WF-VCH-004`, `WF-VCH-012`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/statutory/service/GstAndTdsComputationService.java:2614-2623` (`determineTaxSide`: returns `"CR"` for `DEBIT_NOTE` ONLY when `partyMeta.groupName()` equals `"sundry debtors"`, returning **`"DR"`** for all Purchase Return Debit Notes against Sundry Creditors!)
- **Root Cause & Real Impact**:
  - In Indian double-entry GST accounting, a Purchase Return **Debit Note** debits the Supplier (`Sundry Creditors Dr`) and **credits** Purchase Return + **Input CGST/SGST/IGST (`CR`)** (reversing Input Tax Credit). Returning `"DR"` causes `POST /gst/compute-preview` (`Ctrl+I` / `Ctrl+Alt+F`) to suggest tax lines on the **wrong side** (same side as Party `DR`), producing unbalanced vouchers or double-booked ITC!
- **Acceptance Criteria**:
  - Fix `determineTaxSide` so `DEBIT_NOTE` returns `"CR"` (consistent with Party `DR` -> Revenue/Purchase Return `CR` -> Tax `CR`), and `CREDIT_NOTE` returns `"DR"` (consistent with Party `CR` -> Sales Return `DR` -> Tax `DR`). Verify with PG18 integration test covering intra-state & inter-state Purchase Return Debit Note and Sales Return Credit Note previews and postings.

#### `GAP-W3-SRV-005` [P1 | `BEHAVIOR_DRIFT` — Silent Inventory/Batch/Order Integrity Bugs in `InventoryVoucherBridgeService`]
- **Spec IDs**: `WF-VCH-004`, `WF-VCH-005`, `WF-VCH-006`, `WF-VCH-009`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/inventory/service/InventoryVoucherBridgeService.java:1067-1182` (`prepareBatchLines` NEVER validates `SUM(batchAllocations.actualQty) == line.actualQty`, and `:1090, 1096, 1120` silently substitutes `"Primary Batch"` even when `stockItem.maintainInBatches == true`!)
  - `InventoryVoucherBridgeService.java:40-57, 414, 563, 1232` (`INWARD_DEFAULT_CATEGORIES`, `OUTWARD_DEFAULT_CATEGORIES`, and `isOrder` omit `JOB_WORK_OUT_ORDER` and `JOB_WORK_IN_ORDER`, throwing `MC-INV-DIRECTION-REQUIRED` and skipping `mc_order_line_fulfillment`)
  - `InventoryVoucherBridgeService.java:802` (`loadInventoryLines` hardcodes `null` for `accountingLedgerId`, never persisting/reading per-item accounting ledger!)
  - `VoucherDtos.java:153-185` & `V005__inventory_and_supply_chain.sql:706-751` (omits `discountAmount` for dual `% + Amount` item discount)
- **Root Cause & Real Impact**:
  1. Mismatched batch allocation splits silently corrupt stock valuation & batch ledgers; batch-tracked pharma/FMCG items silently lose batch identity into `"Primary Batch"`.
  2. Job Work Out/In Orders cannot post inventory lines or populate order fulfillment tracking.
  3. Altering a multi-rate Sales/Purchase invoice loses per-item `accountingLedgerId` assignments (`null` on GET).
  4. Invoices requiring fixed-rupee item discount (`Disc %` + `Disc Amt`) cannot persist `discountAmount`.
- **Acceptance Criteria**:
  1. Enforce `SUM(batchAllocations.actualQty) == line.actualQty` (`422 MC-INV-BATCH-QTY-MISMATCH`) and reject blank `batchName` when `maintain_in_batches = true` (`422 MC-INV-BATCH-REQUIRED`).
  2. Add `JOB_WORK_OUT_ORDER` (outward) and `JOB_WORK_IN_ORDER` (inward) to direction maps and order fulfillment tracking (`isOrder`).
  3. Persist and round-trip `accounting_ledger_id` and `discount_amount` on `mc_inventory_allocation` via Expand-and-Contract Flyway migration and `VoucherInventoryLineDto`.

#### `GAP-W3-SRV-006` [P1 | `PARTIAL` — Missing Counterparty `bankName` & `E_FUND_TRANSFER` Alias on `mc_bank_allocation` / `BankAllocationDto`]
- **Spec IDs**: `WF-VCH-011`
- **Evidence Citations**:
  - `server/src/main/resources/db/migration/V007__banking_exchange_extensions.sql:114-156` (`mc_bank_allocation` has no `bank_name` column)
  - `server/src/main/java/com/raster/moneycraft/accounting/dto/VoucherDtos.java:223-236` (`BankAllocationDto` lacks `bankName`)
  - `server/src/main/java/com/raster/moneycraft/accounting/service/VoucherService.java:79-83, 3184-3238` (`VALID_BANK_TXN_TYPES` omits TallyPrime's canonical `E_FUND_TRANSFER` value)
- **Root Cause & Real Impact**:
  - Receipt cheques/instruments cannot persist the drawn-on counterparty bank name required for Bank Deposit Slips and BRS matching, and clients sending canonical `"E_FUND_TRANSFER"` fail with `422`.
- **Acceptance Criteria**:
  - Add nullable `bank_name VARCHAR(120)` on `mc_bank_allocation` (Flyway migration), expose `bankName` on `BankAllocationDto`, persist/return it cleanly in `VoucherService`, and accept `E_FUND_TRANSFER` in `VALID_BANK_TXN_TYPES` (plus `CHEQUE`, `NEFT`, `RTGS`, `IMPS`, `UPI`, `DD`, `CARD`, `ECS`, `ATM`, `CASH`, `OTHERS`).

#### `GAP-W3-SRV-007` [P1 | `BEHAVIOR_DRIFT` — Voucher Numbering Seed Collision (`Ctrl+F9`), Multi-GSTIN Preview & Periodicity Ignored, Missing `overrideCreditLimit` & Books-Beginning Date Guard]
- **Spec IDs**: `WF-VCH-001`, `WF-VCH-004`, `WF-VCH-012`, `KEY-VCH-017`
- **Evidence Citations**:
  - `server/src/main/resources/db/migration/V002__coa_ledgers_and_voucher_core.sql:1472, 1475` (seeds **`shortcut_key = 'Ctrl+F9'`** on **BOTH** `Memorandum` AND `Purchase Order`!)
  - `server/src/main/java/com/raster/moneycraft/accounting/service/VoucherNumberingService.java:295-322` (`previewNextNumber` hardcodes `AND gst_registration_id IS NULL`, ignoring multi-GSTIN series; neither `previewNextNumber` nor `allocateNumber` applies `restart_periodicity` `MONTHLY`/`WEEKLY`/`DAILY`)
  - `server/src/main/java/com/raster/moneycraft/accounting/dto/VoucherDtos.java:17-46` & `VoucherService.java:222-240, 4290-4350` (`UpsertVoucherRequest` lacks `overrideCreditLimit`; `createVoucherInternal` does not explicitly guard `voucherDate < mc_company.books_beginning_from`)
- **Root Cause & Real Impact**:
  - Duplicate `Ctrl+F9` seed breaks deterministic shortcut dispatch; multi-GSTIN companies see wrong preview numbers; monthly/daily restarting series fail to reset counter; authorized users cannot override credit limits via the request flag; vouchers dated before `books_beginning_from` can slip through if a wide fiscal period exists.
- **Acceptance Criteria**:
  1. Flyway migration clearing duplicate `shortcut_key` on `Memorandum` (`NULL` / `F10` picker only; `Ctrl+F9` exclusively on `Purchase Order`).
  2. Accept optional `companyGstinId` in `GET /vouchers/next-number` & honor `gst_registration_id` + `restart_periodicity` (`YEARLY`/`MONTHLY`/`WEEKLY`/`DAILY`) in `VoucherNumberingService`.
  3. Add optional `Boolean overrideCreditLimit` on `UpsertVoucherRequest` (RBAC-gated to `voucher.overrideCreditLimit` / admin role) and enforce `voucherDate >= company.books_beginning_from` (`422 MC-ACC-DATE-BEFORE-BOOKS`).

#### `GAP-W3-SRV-008` [P2 | `PARTIAL` — Day Book Sort Divergence on Mixed Auto/Manual Voucher Numbers]
- **Spec IDs**: `WF-VCH-014`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/accounting/service/VoucherService.java:1746-1750` (`ORDER BY j.voucher_date ASC, vt.name ASC, COALESCE(j.voucher_seq_no, 2147483647) ASC, COALESCE(j.voucher_number, '') ASC, j.id ASC`)
- **Root Cause & Real Impact**:
  - On voucher types using `AUTOMATIC_MANUAL_OVERRIDE` or mixed imported/manual voucher numbers where `voucher_seq_no IS NULL`, manual voucher `"INV-0001"` sorts AFTER auto voucher `"INV-0099"` instead of deterministic `(voucher_date ASC, voucher_type.name ASC, voucher_number ASC)` matching `TPB-005` and Oracle `07b_daybook_all_dates.json`.
- **Acceptance Criteria**:
  - Normalize Day Book deterministic sort so zero-padded/manual numbers follow canonical `(voucher_date ASC, vt.name ASC, natural/alphanumeric voucher_number ASC, j.id ASC)` while preserving `1, 2, ..., 10` numeric ordering on unpadded auto sequences.

---

### Layer B — Web (`moneycraft-target/ui/`) — Owner: `mc-angular-ux-engineer`

#### `GAP-W3-WEB-001` [P0 | `BEHAVIOR_DRIFT` — `ApprovalQueueComponent` Completely Broken Against Live Server (`PENDING_APPROVAL` Wire Mismatch, Missing `APPROVED` Tab, False "Approved & Posted", Missing Reject)]
- **Spec IDs**: `WF-VCH-013`, `WF-VCH-014`, `KEY-VCH-026`, `KEY-VCH-044`
- **Evidence Citations**:
  - `ui/src/app/features/vouchers/approval-queue.component.ts:33, 70-72, 148, 167, 547, 557-558, 652, 722` (queries `status: 'PENDING_APPROVAL'` and gates `Approve (Ctrl+A)` + `isSelfMaker` SoD check strictly on `status === 'PENDING_APPROVAL'`, which **DOES NOT EXIST** in `V002` — server uses `'DRAFT'`, `'APPROVED'`, `'POSTED'`, `'CANCELLED'`!)
  - `ui/src/app/features/vouchers/approval-queue.component.ts:713-738` (`reloadQueue()` never fetches `status: 'APPROVED'`, so approved-but-unposted vouchers vanish from the queue!)
  - `ui/src/app/features/vouchers/approval-queue.component.ts:770-793` (`confirmApprove()` calls `voucherService.approveVoucher(cid, id, remarks, versionNo)` WITHOUT `postImmediately: true` -> server leaves voucher in `'APPROVED'`, yet UI sets banner `"Approved & posted ..."` and removes row from list!)
  - `ui/src/app/features/vouchers/approval-queue.component.ts:140-260` (ZERO Reject button, Reject modal, or rejection reason flow)
  - `ui/src/app/features/vouchers/day-book.component.ts:251` (`@else if (vch.status === 'PENDING_APPROVAL')` instead of `'APPROVED'`)
- **Root Cause & Real Impact**:
  - **Total functional failure of `FOUR_EYES` Approval Queue on Web**: Pending Approval tab is permanently empty (`0 rows`); `FOUR_EYES` drafts show up under `Drafts` with a `Post` button that immediately fails with `403 MC-ACC-FOUR-EYES-VIOLATION`; approving a voucher lies that it was posted while stranding it unposted and invisible; checkers cannot reject vouchers!
- **Acceptance Criteria**:
  1. Remove fictional `'PENDING_APPROVAL'` from `vouchers.models.ts`, `ApprovalQueueComponent`, and `DayBookComponent`; map server statuses `'DRAFT'` (`approvalPolicy === 'FOUR_EYES'` -> Pending Approval tab; `'SINGLE_STEP'` -> Drafts tab) and `'APPROVED'` (Approved — Ready to Post tab).
  2. Fetch `DRAFT` and `APPROVED` unposted vouchers in `reloadQueue()`, render `createdByName`, `approvalPolicy`, and `isSelfMaker(item)` (`item.createdBy === currentUserId`) SoD lock on `FOUR_EYES` drafts.
  3. Add `Post immediately` checkbox (default checked for one-step `Approve & Post`, or unchecked for `Approve Only` keeping row under `Approved` tab) in Approve modal; reflect actual returned `status` in banner.
  4. Add Reject button + `Alt+R` shortcut + mandatory-reason Reject modal calling `POST /vouchers/{id}/reject`.

#### `GAP-W3-WEB-002` [P0 | `BEHAVIOR_DRIFT` — Reversed Stock Movement Direction & Inverted GST Tax Sides on `CREDIT_NOTE` and `DEBIT_NOTE`]
- **Spec IDs**: `WF-VCH-004`, `WF-VCH-009`
- **Evidence Citations**:
  - `ui/src/app/features/vouchers/voucher-grid.component.ts:2834, 2842-2845` (`isOutwardInvoice()` includes `CREDIT_NOTE` and excludes `DEBIT_NOTE`, causing `activeBatchModalDirection()` and `buildInventoryLines()` (`:5538`) to emit **`movementDirection: 'OUTWARD'`** for `CREDIT_NOTE` [Sales Return] and **`'INWARD'`** for `DEBIT_NOTE` [Purchase Return] — completely backwards!)
  - `ui/src/app/features/vouchers/voucher-grid.component.ts:6633-6635` (`applySuggestedGstLines()` hardcodes `revSide = baseCat === 'PURCHASE' || baseCat === 'DEBIT_NOTE' ? 'DR' : 'CR'` — directly inverting GST tax sides on both `DEBIT_NOTE` [needs `'CR'`] and `CREDIT_NOTE` [needs `'DR'`], contradicting `invoicePartyAndRevenueSides()`!)
- **Root Cause & Real Impact**:
  - Every Sales Return (`Credit Note`) **deducts** stock instead of returning it to inventory, every Purchase Return (`Debit Note`) **adds** stock instead of dispatching it back, batch availability popups show the wrong direction, and clicking `Apply Suggested Tax Lines` in `Ctrl+I` Tax Analysis posts Debit/Credit Note GST on the **wrong Dr/Cr side**!
- **Acceptance Criteria**:
  1. Separate `isSalesSideInvoice` (`SALES`, `CREDIT_NOTE`) from `isOutwardStockMovement` (`SALES`, `DEBIT_NOTE`, `DELIVERY_NOTE`, `REJECTION_OUT`, `SALES_ORDER`, `MATERIAL_OUT`, `JOB_WORK_OUT_ORDER`), ensuring `CREDIT_NOTE` emits `INWARD` and `DEBIT_NOTE` emits `OUTWARD` for both `movementDirection` and `activeBatchModalDirection()`.
  2. Fix `applySuggestedGstLines()` to use `suggestedLine.side` from server preview (aligned with `GAP-W3-SRV-004`: `SALES`/`DEBIT_NOTE` -> `'CR'`, `PURCHASE`/`CREDIT_NOTE` -> `'DR'`).

#### `GAP-W3-WEB-003` [P0 | `BEHAVIOR_DRIFT` — Broken Order Book Posting Nature (`OPTIONAL`), Wrong Default Invoice View, Duplicate `Alt+F6` Shortcut & `"[object Object]"` Bug in Unused Numbers]
- **Spec IDs**: `WF-VCH-001`, `WF-VCH-004`, `WF-VCH-006`, `WF-VCH-012`, `KEY-VCH-013`, `KEY-VCH-031`
- **Evidence Citations**:
  - `ui/src/app/features/vouchers/vouchers.models.ts:418, 428, 438, 448` (`SALES_ORDER`, `PURCHASE_ORDER`, `JOB_WORK_OUT_ORDER`, `JOB_WORK_IN_ORDER` declare `defaultPostingNature: 'OPTIONAL'`, used at `voucher-grid.component.ts:3615`!)
  - `ui/src/app/features/vouchers/vouchers.models.ts:356, 366, 376, 386` (`SALES`, `PURCHASE`, `CREDIT_NOTE`, `DEBIT_NOTE` declare `defaultPersistedView: 'ACCOUNTING_INVOICE'` instead of `'ITEM_INVOICE'`)
  - `ui/src/app/features/vouchers/vouchers.models.ts:375, 485` (both `Credit Note` AND `Rejections Out` declare `shortcutKey: 'Alt+F6'`; `Rejections Out` must be `'Ctrl+F5'`)
  - `ui/src/app/features/vouchers/voucher.service.ts:436-467` (`listUnusedVoucherNumbers` maps server `UnusedVoucherNumberDto` JSON objects via `.map(String)`, rendering `"[object Object]"` in `Ctrl+Alt+U` modal!)
- **Root Cause & Real Impact**:
  1. Creating any Sales Order, Purchase Order, or Job Work Order sends `postingNature: 'OPTIONAL'`, causing `InventoryVoucherBridgeService` to skip `mc_order_line_fulfillment` — breaking the entire O2C/P2P Order-to-Delivery/Receipt lifecycle!
  2. Sales/Purchase/Debit/Credit Notes default to `ACCOUNTING_INVOICE` instead of TallyPrime's default `ITEM_INVOICE` whenever fallback specs apply.
  3. `Rejections Out` displays conflicting `Alt+F6` shortcut badge.
  4. `Ctrl+Alt+U` Unused Voucher Numbers modal displays literal `"[object Object]"` rows.
- **Acceptance Criteria**:
  1. Set `defaultPostingNature: 'NORMAL'` on all 4 Order specs (`SALES_ORDER`, `PURCHASE_ORDER`, `JOB_WORK_OUT_ORDER`, `JOB_WORK_IN_ORDER`).
  2. Set `defaultPersistedView: 'ITEM_INVOICE'` on `SALES`, `PURCHASE`, `DEBIT_NOTE`, `CREDIT_NOTE`, and fix `Rejections Out` `shortcutKey: 'Ctrl+F5'`.
  3. Type and parse `UnusedVoucherNumberDto` properly in `voucher.service.ts` (`item.voucherNumber` + metadata) so `Ctrl+Alt+U` renders exact unused voucher numbers cleanly.

#### `GAP-W3-WEB-004` [P0 | `BEHAVIOR_DRIFT` — Unpersisted `isPostDated` + False `Ctrl+T` Badge, Missing Dirty Guard on `PageUp`/`PageDown`, Wrong `Ctrl+D` Row Target & Fake Local-Only `Alt+D` Delete]
- **Spec IDs**: `WF-VCH-012`, `KEY-VCH-020`, `KEY-VCH-024`, `KEY-VCH-025`, `KEY-VCH-028`
- **Evidence Citations**:
  - `ui/src/app/features/vouchers/voucher-grid.component.ts:318, 2705, 3595-3654, 5680-5750` (`isPostDated` signal is NEVER included in `buildUpsertRequest()`, NEVER hydrated in `hydrateFromVoucherDetail()`, NEVER reset in `initializeBlankVoucher()`, and button at `:318` renders `<span class="mc-key-ctrl">T</span>` double-underline `Ctrl+T` even though Web binds `Alt+T`!)
  - `ui/src/app/features/vouchers/voucher-grid.component.ts:5821-5833` (`navigateAdjacentVoucher('PREV' | 'NEXT')` has ZERO dirty-draft guard — silently destroys unsaved edits!)
  - `ui/src/app/features/vouchers/voucher-grid.component.ts:5835-5843` (`deleteLastActiveGridRow()` deletes `lines.slice(0, -1)` — always the LAST row, ignoring focused row index and completely ignoring Item Invoice rows!)
  - `ui/src/app/features/vouchers/voucher-grid.component.ts:5845-5863` (`deleteOrClearVoucherDraft()` only resets local UI state — NEVER calls server `DELETE /vouchers/{id}` on saved Draft/Optional vouchers!)
- **Root Cause & Real Impact**:
  - Post-Dated status is silently lost on save; pressing `PageUp`/`PageDown` wipes unsaved invoice edits without warning; pressing `Ctrl+D` on Row 2 deletes Row 5 (or does nothing in Item Invoice); pressing `Alt+D` on a saved Draft tricks the user into thinking it was deleted while leaving it in PostgreSQL!
- **Acceptance Criteria**:
  1. Wire `isPostDated` end-to-end (reset, hydrate, serialize to `UpsertVoucherRequest.isPostDated`) and fix button `:318` to `<span class="mc-key-alt">T</span>` (`Alt+T`).
  2. Guard `navigateAdjacentVoucher` with `editor.dirty` confirmation modal (`[S] Save Draft / [D] Discard / [C] Cancel`) before loading adjacent voucher.
  3. Track focused grid + row index (`activeGridSection`, `activeRowIndex`) so `Ctrl+D` deletes the exact focused row across Accounting, Item Invoice, and Additional/Tax grids.
  4. Wire `Alt+D` on saved vouchers to open confirmation modal -> call `DELETE /vouchers/{id}` (`If-Match` + `Idempotency-Key`) -> surface `409` MCA policy guidance cleanly on `POSTED` vouchers.

#### `GAP-W3-WEB-005` [P1 | `PARTIAL` — Item Invoice & Commercial Entry Mode Parity Gaps (Live Current Balance, Rate Back-Calc, Dual Discount, Blank Item Exit, Live GST Auto-Calc, Dead Price Level, Read-Only Virtual Scroll)]
- **Spec IDs**: `WF-VCH-002`, `WF-VCH-004`
- **Evidence Citations**:
  - `ui/src/app/features/vouchers/voucher-grid.component.ts:511` (`SINGLE_ENTRY` `Cur Bal:` displays static `openingBalance`, NOT live current balance; Invoice Party header omits `Cur Bal`)
  - `voucher-grid.component.ts:4790-4796` (`onItemHookAmountOverride` never back-calculates `rate` from edited `amount` and `qty`)
  - `voucher-grid.component.ts:928-1065` (Item Grid has `Disc %` only — missing `Disc Amt` dual `% + Amount` discount; `Name of Item` combobox at `:942-951` lacks `[allowEmptyOnEnter]`/`(emptyConfirmed)` to exit cleanly on blank `Enter` to Additional/Tax Ledgers)
  - `voucher-grid.component.ts:4126-4140` (adding GST duty ledger in `ITEM_INVOICE` does not trigger live slab-aggregated tax computation from `/gst/compute-preview` when duty ledger lacks a single fixed `gstRatePct`)
  - `voucher-grid.component.ts:561-578, 4663-4716` (`selectedPriceLevel` signal is dead UI — `onStockItemSelected` never queries `/price-lists/lookup`)
  - `voucher-grid.component.ts:1084-1094` (`CdkVirtualScrollViewport` for `> 50` rows renders read-only `<span>` elements, making rows 51+ uneditable!)
  - `voucher-grid.component.ts:2851, 609-617` (`isManualNumbering` ignores `AUTOMATIC_MANUAL_OVERRIDE`; `overrideCreditLimit` is never sent in `UpsertVoucherRequest`)
- **Root Cause & Real Impact**:
  - Real-world commercial invoicing workflows (rate back-calculation, dual discount, mouseless blank-Enter exit to CGST/SGST auto-calculation, tiered price lists, >50-line bulk invoices, live cash/party balances) degrade or stall mid-entry.
- **Acceptance Criteria**:
  - Display live ledger Current Balance in `SINGLE_ENTRY` Account header and Invoice Party header; implement exact `ExactDecimal` rate back-calculation on `Amount` edit; add `Disc Amt` column + blank-Enter exit to Additional/Tax Ledgers; trigger live `/gst/compute-preview` auto-calc when adding CGST/SGST/IGST ledgers; query `/price-lists/lookup` on stock item/qty change when `selectedPriceLevel` is set; make `> 50`-line grid fully editable; enable voucher number input for `AUTOMATIC_MANUAL_OVERRIDE` and send `overrideCreditLimit`.

#### `GAP-W3-WEB-006` [P1 | `BEHAVIOR_DRIFT` — Client-Only `Ctrl+Alt+F` Autofill & Unsafe Default Focus in `journal.postConfirm`]
- **Spec IDs**: `WF-VCH-012`, `KEY-VCH-022`, `KEY-VCH-026`
- **Evidence Citations**:
  - `ui/src/app/features/vouchers/voucher-grid.component.ts:5878-5921` (`autofillVoucherLines()` only executes a simplistic client-side flat GST fallback — NEVER calls `POST /gst/compute-preview` for multi-slab/HSN/Tobacco MRP/RCM accuracy, and provides zero TDS/Payroll autofill)
  - `ui/src/app/features/vouchers/voucher-grid.component.ts:5323-5331` (`acceptPrompt` for `journal.postConfirm` sets initial focus to `Post/Yes` instead of safe **`Return [R]`** required by `DOC-59 §4`!)
- **Root Cause & Real Impact**:
  - Pressing `Ctrl+Alt+F` on multi-slab, RCM, or Tobacco MRP invoices inserts wrong tax amounts; pressing `Enter` accidentally in `journal.postConfirm` immediately posts a voucher to immutable GL instead of returning safely!
- **Acceptance Criteria**:
  1. Wire `Ctrl+Alt+F` on GST vouchers to call live `POST /gst/compute-preview` and apply exact slab-aggregated tax lines (+ provide Statutory TDS/Payroll autofill context selector on Payment/Journal/Payroll).
  2. Set initial focus of `journal.postConfirm` strictly to safe `Return [R]` button (`DOC-59 §4`), keeping `[P] Post` and `[S] Save Draft` reachable via explicit action letter or arrow/Tab + Enter.

#### `GAP-W3-WEB-007` [P1 | `PARTIAL` — Sub-Allocation Popover Defects Across Cost Centre, Bank Allocation & Godown/Batch Popovers]
- **Spec IDs**: `WF-VCH-009`, `WF-VCH-010`, `WF-VCH-011`
- **Evidence Citations**:
  - `ui/src/app/features/vouchers/cost-allocation-popover.component.ts:84-136, 328-347` (omits `Cost Category` selector column completely and validates global `SUM(allRows) == lineAmount` instead of **per-category 100%** — breaking parallel multi-category cost allocations!)
  - `ui/src/app/features/vouchers/bank-allocation-popover.component.ts:84-165, 552-564` (missing `Bank Name` field, missing `+ Add Row` / remove row controls for split instruments, and overwrites `transferModeRef` with `instrumentNo` on submit!)
  - `ui/src/app/features/vouchers/godown-batch-popover.component.ts:114, 569-578` (clicking any active batch chip hardcodes `pickAvailableBatch(0, b)` — always overwriting Row `0` instead of the currently focused row! Also omits `nav.escape` shortcut registration in `shortcutRegistry`)
- **Root Cause & Real Impact**:
  - Parallel cost categories (Department + Branch) cannot be entered; split cheque/NEFT payments and counterparty bank names cannot be recorded; selecting a second batch chip in Godown/Batch overwrites Row 0 and corrupts multi-batch splits!
- **Acceptance Criteria**:
  1. Add `Cost Category` column (filtering `Cost Centre` strictly to selected category) and enforce `SUM(rows per category) == lineAmount` in `CostAllocationPopoverComponent`.
  2. Add `Bank Name` input, multi-row `+ Add Instrument` / `Ctrl+D` Remove Row with zero-residual validation, and separate `instrumentNumber` vs `transferModeRef` in `BankAllocationPopoverComponent`.
  3. Track `activeRowIndex` in `GodownBatchPopoverComponent` so clicking any batch chip populates the focused row, and register `nav.escape` cleanly at Layer 1.

#### `GAP-W3-WEB-008` [P1 | `PARTIAL` — Day Book Register Defects (`Alt+D` Missing, Invisible Multi-Select Ignored by `Alt+R`, Global `Shift+Enter`, Non-Distinct `Alt+I`, `OPTIONAL`/`MEMORANDUM` Leaked Into Footer Totals)]
- **Spec IDs**: `WF-VCH-014`, `KEY-VCH-028`, `KEY-VCH-038..042`
- **Evidence Citations**:
  - `ui/src/app/features/vouchers/day-book.component.ts:218-290, 1255-1286` (zero `Alt+D` Delete voucher binding/button/modal)
  - `ui/src/app/features/vouchers/day-book.component.ts:976, 1402-1431, 1845-1853` (`selectedRowIds` toggled by `Space`/`Ctrl+Space` has ZERO visual highlight or checkbox in the table template, and `removeSelectedLine()` [`Alt+R`] ignores `selectedRowIds` — hiding only the single focused row!)
  - `ui/src/app/features/vouchers/day-book.component.ts:1318-1322` (`report.explodeRow` [`Shift+Enter`] flips global `detailedMode()` on ALL rows instead of toggling inline explosion for ONLY the highlighted row!)
  - `ui/src/app/features/vouchers/day-book.component.ts:1262, 1734-1770` (`Alt+I` Insert behaves identically to `Alt+A` Add with no `insertBeforeVoucherId` parameter or banner)
  - `ui/src/app/features/vouchers/day-book.component.ts:1040-1059` (`footerTotals` skips `CANCELLED` rows but **includes** `OPTIONAL`, `MEMORANDUM`, `REVERSING_JOURNAL`, and unmatured `POST_DATED` voucher amounts in Debit/Credit totals!)
- **Root Cause & Real Impact**:
  - Day Book footer totals overstate real accounting totals when Optional/Memo vouchers are displayed; multi-row `Space` selection is invisible and dead; `Shift+Enter` explodes the entire register instead of one row; eligible drafts cannot be deleted from Day Book via `Alt+D`.
- **Acceptance Criteria**:
  1. Wire `Alt+D` Delete confirmation + `DELETE /vouchers/{id}` in Day Book.
  2. Render visible checkbox/selection highlight + `"N selected"` pill for `selectedRowIds`, and have `Alt+R` hide ALL selected rows (falling back to focused row) while recalculating visible totals.
  3. Maintain `explodedRowIds = signal<ReadonlySet<string>>` so `Shift+Enter` expands/collapses ONLY the focused row independently of global `Alt+F1` `detailedMode`.
  4. Pass `insertBeforeVoucherId` on `Alt+I` and exclude `OPTIONAL`/`MEMORANDUM`/`REVERSING_JOURNAL`/`isPostDated` from `footerTotals`.

#### `GAP-W3-WEB-009` [P1 | `BEHAVIOR_DRIFT` — Web `ShortcutCommandRegistry` Drift vs `DOC-59` (`Ctrl+Enter` Collision, `Alt+R` Narration Alias, `Alt+N` Calculator)]
- **Spec IDs**: `KEY-VCH-023`, `KEY-VCH-026`, `KEY-VCH-033`, `KEY-VCH-034`
- **Evidence Citations**:
  - `ui/src/app/core/keyboard/shortcut-command.registry.ts:521-530` (`screen.accept` declares `alternateBindings: ['Ctrl+Enter']`, directly colliding with `inline.alterMaster` [`Ctrl+Enter`]!)
  - `ui/src/app/core/keyboard/shortcut-command.registry.ts:465-473` (`voucher.repeatNarration` binds `Ctrl+Shift+R` instead of `Alt+R` fallback specified in `DOC-59 §1.3`)
  - `ui/src/app/core/keyboard/shortcut-command.registry.ts:185-193` (`shell.calculator` binds `Ctrl+Alt+N` without `Alt+N` primary browser fallback per `DOC-59 §1.3`)
- **Root Cause & Real Impact**:
  - Pressing `Ctrl+Enter` on a selected Ledger/Stock Item in Voucher Entry risks firing `screen.accept` (posting the voucher!) instead of opening Inline Master Alter; `Alt+N` and `Alt+R` muscle memory from TallyPrime fail on Web.
- **Acceptance Criteria**:
  - Remove `'Ctrl+Enter'` from `screen.accept.alternateBindings` (keep `Ctrl+A` exclusive); add `Alt+R` (scoped to narration input) on `voucher.repeatNarration`; add `Alt+N` primary fallback on `shell.calculator`.

---

### Layer C — Swing Desktop (`moneycraft-target/desktop/`) — Owner: `mc-swing-desktop-engineer`

#### `GAP-W3-SWG-001` [P0 | `BEHAVIOR_DRIFT` — Toy 7-Field Voucher Panel, Missing `POST /vouchers` Create Path, Fabricated UUIDs / Wrong `"REGULAR"` Payload & Truncated Voucher DTOs]
- **Spec IDs**: `WF-VCH-001..007`, `WF-VCH-012`, `KEY-VCH-026`, `KEY-VCH-027`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:4043-4099, 6115-6122` (`buildVoucherEntryPanel()` has only 7 static fields — Voucher No., single Ledger Account, Debit, Credit, Narration, Barcode, Scale — and a disconnected `voucherLinesTableModel` seeded with fake rows that is NEVER read on save!)
  - `MoneyCraftDesktopFrame.java:2487-2553` (`submitVoucherSaveOrAccept()` ONLY calls `apiClient().updateVoucher(...)` when `sessionCoordinator.activeVoucherId().isPresent()` — **NEVER calls `createVoucher` (`POST /vouchers`) for new vouchers!** New vouchers fall through to `:2551-2553` and fake `"Voucher accepted"` / `"Draft saved"` with ZERO HTTP call!)
  - `MoneyCraftDesktopFrame.java:2497-2523` (on alter, sends fabricated `UUID.nameUUIDFromBytes(activeVoucherType...)` as `voucherTypeId` [404], invalid `"REGULAR"` instead of `"NORMAL"` as `postingNature` [422], hardcoded `"SAVE_DRAFT"` even on `voucher.accept` [`Ctrl+A`], hardcoded `versionNo = 1L`, and hardcoded fake CR ledger UUID `00000000-0000-0000-0000-000000000002` [422]!)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/dto/{UpsertVoucherCommand,VoucherLineCommand,VoucherDto,VoucherLineDto,VoucherSummaryDto}.java` (all 5 DTOs omit commercial, GST, inventory, sub-allocation, post-dated, and approval metadata fields)
- **Root Cause & Real Impact**:
  - **Swing Desktop cannot create or alter a single valid voucher against the real Spring Boot 4.1 server.** Every new voucher silently pretends to save locally with zero persistence; every alter crashes with 404/422!
- **Acceptance Criteria**:
  1. Expand Swing Voucher DTOs to full wire parity with `server/.../VoucherDtos.java` (header GST/Party/Supplier Invoice/`isPostDated`/`overrideCreditLimit`, `lines[]` with `ratePct`/`isGstOverridden`/`billAllocations`/`costAllocations`/`bankAllocations`, `inventoryLines[]` with `batchAllocations`/`discountAmount`/`accountingLedgerId`, `VoucherSummaryDto` with `createdBy`/`approvedBy`/`approvalPolicy`/`lineBreakups`).
  2. Replace the toy 7-field form with a real editable multi-row mouseless `VoucherEntryPanel` bound to live `/voucher-types`, `/ledgers`, `/stock-items`, `/godowns`, `/cost-centres`, and `/gst/registrations`.
  3. Wire `submitVoucherSaveOrAccept()` to call `POST /vouchers` (`createVoucher`) for new vouchers and `PUT /vouchers/{id}` (`updateVoucher` with real `versionNo`/`If-Match`) for alterations, sending real `voucherTypeId`, `"NORMAL"`/`"OPTIONAL"`/`"MEMORANDUM"`/`"REVERSING_JOURNAL"`, real `"POST"` vs `"SAVE_DRAFT"`, and real ledger lines + `Idempotency-Key`.

#### `GAP-W3-SWG-002` [P0 | `MISSING` — Zero Entry Mode Canvas Switching (`Ctrl+H`/`Alt+H`), Missing `SINGLE_ENTRY`/`DOUBLE_ENTRY`/`STOCK_JOURNAL` Modes & Missing Commercial Item Grid]
- **Spec IDs**: `WF-VCH-002`, `WF-VCH-003`, `WF-VCH-004`, `WF-VCH-005`, `KEY-VCH-018`, `KEY-VCH-032`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:168-170` (`VOUCHER_MODES = { "ITEM_INVOICE", "ACCOUNTING_INVOICE", "AS_VOUCHER" }` — omits `SINGLE_ENTRY`, `DOUBLE_ENTRY`, `STOCK_JOURNAL`, `MANUFACTURING_JOURNAL`!)
  - `MoneyCraftDesktopFrame.java:5765-5768` (`voucher.changeMode` ONLY rotates text label `activeVoucherModeLabel` — zero layout change!)
- **Root Cause & Real Impact**:
  - Swing has NO `Single Entry` (Cash/Bank Account header + live Current Balance + Particulars) for `F4`/`F5`/`F6`, NO `Double Entry` running residual auto-fill for `F7`, NO `Item Invoice` grid (`Name of Item`, `Qty`, `Rate`, auto-skipped `per`/UOM, dual `Disc % + Disc Amt`, two-way `Amount -> Rate` back-calc, `=`/`Alt+C` inline `BigDecimal` calculator, Additional & Tax Ledgers section with live GST slab calc & `is_gst_overridden`), NO `Accounting Invoice`, and NO `Stock/Manufacturing Journal` dual-pane canvas!
- **Acceptance Criteria**:
  - Implement mode-driven `CardLayout`/dynamic canvas switching for all valid modes per voucher category (`SINGLE_ENTRY` ↔ `DOUBLE_ENTRY` for `F4`–`F6`; `DOUBLE_ENTRY` with residual auto-fill for `F7`; `ITEM_INVOICE` ↔ `ACCOUNTING_INVOICE` ↔ `AS_VOUCHER` for `F8`/`F9`/`Alt+F5`/`Alt+F6`; `STOCK_JOURNAL` ↔ `MANUFACTURING_JOURNAL` for `Alt+F7`) with full keyboard focus order and `BigDecimal` math.

#### `GAP-W3-SWG-003` [P0 | `MISSING` — Missing `F10` Other Vouchers 24-Type Searchable Picker (`F10` Hardcodes `"Memorandum"`)]
- **Spec IDs**: `WF-VCH-001`, `WF-VCH-006`, `WF-VCH-007`, `KEY-VCH-007`, `MENU-VCH-003`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:3685, 5748-5754` (`voucher.other` [`F10`] executes `selectVoucherType("Memorandum")` directly!)
- **Root Cause & Real Impact**:
  - `Reversing Journal`, `Job Work Out Order`, `Job Work In Order`, `Material In`, `Material Out`, `Attendance`, `Payroll`, and every company **custom voucher type** are 100% unreachable in Swing!
- **Acceptance Criteria**:
  - Pressing `F10` in Voucher Entry (or clicking right-rail `F10: Other Vouchers`) opens a searchable modal populated from live `GET /voucher-types` (grouped by Accounting, Inventory, Order, Non-Posting, Payroll, with `Show Inactive` toggle) allowing mouseless selection of any of the 24 predefined or custom voucher types.

#### `GAP-W3-SWG-004` [P0 | `MISSING` — ALL 4 Conditional Sub-Allocation Popovers Completely Missing in Swing]
- **Spec IDs**: `WF-VCH-008`, `WF-VCH-009`, `WF-VCH-010`, `WF-VCH-011`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java` (zero Bill-Wise, Godown/Batch, Cost Centre, or Bank Allocation modal components anywhere in `desktop/src/main/java/`)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/DesktopApiClient.java:2453` (`listOpenBills` client method exists on `DesktopApiClient` but has **zero callers** in Swing UI!)
- **Root Cause & Real Impact**:
  - Swing users cannot perform Bill-Wise (`Advance`/`Agst Ref`/`New Ref`/`On Account`), Godown & Batch/Expiry (with mfg/expiry & live available stock), Multi-Category Cost Centre splits, or Bank Instrument allocations (`Cheque`/`e-Fund Transfer`/`Others`/Bank Name) — blocking real accounting, GST, inventory, and banking parity.
- **Acceptance Criteria**:
  - Implement all 4 mouseless Swing modal popovers (`BillWiseAllocationDialog`, `GodownBatchAllocationDialog`, `CostAllocationDialog`, `BankAllocationDialog`) triggered conditionally by ledger/stock-item flags with exact `BigDecimal` zero-residual / per-category 100% validation, Layer-1 `Escape`, `Ctrl+A` accept, and full payload serialization on `UpsertVoucherCommand`.

#### `GAP-W3-SWG-005` [P0 | `BEHAVIOR_DRIFT` — Broken/Stubbed Voucher Lifecycle Actions (`Ctrl+I`, `Ctrl+Alt+F`, `Ctrl+R`, `PageUp`/`PageDown`, `Ctrl+D`, `Ctrl+T`/`Alt+T`)]
- **Spec IDs**: `WF-VCH-012`, `KEY-VCH-019..025`
- **Evidence Citations**:
  - `MoneyCraftDesktopFrame.java:5777-5795` (`voucher.moreDetails` [`Ctrl+I`]: sends bogus `Map.of("taxableAmount", ...)` to `/gst/compute-preview` [server expects full `UpsertVoucherRequest`], swallows errors with `err -> {}`, and NEVER opens a Tax Analysis dialog!)
  - `MoneyCraftDesktopFrame.java:5796` (`voucher.autofill` [`Ctrl+Alt+F`]: 100% no-op setting status text `"Voucher Autofill [Ctrl+Alt+F] applied"`)
  - `MoneyCraftDesktopFrame.java:5851-5869` (`voucher.repeatNarration` [`Ctrl+R`]: overwrites field with hardcoded `"Previous voucher narration"` first and passes display string `activeVoucherType` [e.g. `"Debit Note"`] instead of canonical `voucherCategory` [`"DEBIT_NOTE"`]!)
  - `MoneyCraftDesktopFrame.java:5870-5921` (`voucher.prev`/`voucher.next` [`PageUp`/`PageDown`]: zero `editor.dirty` guard; fabricates `"VCH-0001"` locally; passes display name as `voucherCategory`; on HTTP response updates ONLY `voucherNumberField`, leaving date, type, lines, amounts, `activeVoucherId`, and `etag` stale!)
  - `MoneyCraftDesktopFrame.java:5922-5925` (`voucher.deleteLine` [`Ctrl+D`]: only sets `voucherDebitField` and `voucherCreditField` to `"0.00"` — never deletes a row!)
  - `MoneyCraftDesktopFrame.java:5769-5776` (`postDatedVoucherFlag` is never serialized or displayed; `optionalVoucherFlag` sends invalid `"REGULAR"` when false)
- **Root Cause & Real Impact**:
  - Every single productivity/statutory helper shortcut on the Swing voucher canvas either sends an invalid payload, destroys unsaved edits, displays fake placeholder strings, or does nothing.
- **Acceptance Criteria**:
  - `Ctrl+I` posts full `UpsertVoucherCommand` to `/gst/compute-preview` and opens a structured Tax Analysis dialog with `[Apply Suggested Tax Lines]`; `Ctrl+Alt+F` executes real GST/Statutory/Payroll autofill; `Ctrl+R` sends canonical `baseCategory` without fake fallback; `PageUp`/`PageDown` guards `editor.dirty` and hydrates the complete `VoucherDto` + `ETag`; `Ctrl+D` removes the focused grid row; `Ctrl+L` & `Ctrl+T`/`Alt+T` show persistent header badges and persist `postingNature` / `isPostDated`.

#### `GAP-W3-SWG-006` [P0 | `BEHAVIOR_DRIFT` — Broken Swing Day Book Panel (Discarded `JTable`, Fake Rows & Local-Only/Row-0 Stubbed Actions)]
- **Spec IDs**: `WF-VCH-014`, `KEY-VCH-028..030`, `KEY-VCH-035..043`
- **Evidence Citations**:
  - `MoneyCraftDesktopFrame.java:4101-4107, 6110-6113` (`buildDayBookPanel()` constructs an **unreferenced local `new JTable(dayBookTableModel)`** — impossible to read selected row or bind `Enter` drill-down — and seeds fake sample rows!)
  - `MoneyCraftDesktopFrame.java:5987, 5992` (`daybook.add` [`Alt+A`] & `daybook.insert` [`Alt+I`] only call `showView(VIEW_VOUCHER_ENTRY)` without seeding date, type, or insert target)
  - `MoneyCraftDesktopFrame.java:5988-5991` (`daybook.duplicate` [`Alt+2`] injects hardcoded fake row `{"2026-04-16", "Duplicated Entry", ..., "DUP-01", "1000.00", ...}`!)
  - `MoneyCraftDesktopFrame.java:5993-6004` (`daybook.delete` [`Alt+D`] blindly pops the LAST row from `dayBookTableModel` locally with ZERO server `DELETE` call!)
  - `MoneyCraftDesktopFrame.java:6005-6026` (`daybook.cancel` [`Alt+X`] unconditionally writes `"CANCELLED"` to row `0`, column `6` with no confirm dialog, calls server using stale `sessionCoordinator.activeVoucherId()` instead of highlighted row, omits `If-Match`, and swallows errors!)
  - `MoneyCraftDesktopFrame.java:6027-6047, 6058-6065, 6087-6097` (`Space` hardcodes row index `0` with no highlight; `Alt+R` pops last row with no subtotal recalc; `Shift+Enter` is a status-text no-op; `Alt+F1` never renders `lineBreakups`; `Alt+Q` uses stale `activeVoucherId` instead of highlighted Day Book row!)
- **Root Cause & Real Impact**:
  - Swing Day Book is completely non-functional for real accounting review, alteration, duplication, cancellation, deletion, multi-selection, hiding/restoring, or audit inspection.
- **Acceptance Criteria**:
  - Retain `dayBookTable` field backed by live `List<VoucherSummaryDto>` sorted `(voucherDate ASC, voucherTypeName ASC, voucherNumber ASC)` with sticky footer totals (excluding hidden/cancelled/optional/memo/post-dated rows), period/type/basis toolbar (`F2`/`Alt+F2`/`F4`/`Ctrl+B`), `Enter` Alter hydration, real `Alt+A`/`Alt+I`/`Alt+2` clone-to-draft/`Alt+X` confirm+cancel(`If-Match`)/`Alt+D` confirm+`DELETE`(`If-Match`), visible `Space`/`Ctrl+Space` multi-select powering `Alt+R`/`Alt+U`/`Ctrl+U` with live subtotal recalculation, `Alt+F1` Detailed `lineBreakups`, single-row `Shift+Enter` explode, and highlighted-row `Alt+Q` Edit Log.

#### `GAP-W3-SWG-007` [P0 | `BEHAVIOR_DRIFT` — Broken Swing Approval Queue & Voucher Registers (1-Row Collapse, Hardcoded Fallback UUID & Offline Fake Approve/Post)]
- **Spec IDs**: `WF-VCH-013`, `WF-VCH-014`, `MENU-VCH-004`, `MENU-VCH-005`, `KEY-VCH-044`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/ReportsWorkbenchPanel.java:920-932` (`populateExceptionReportForRoute()` completely discards `exc.rows()`, inserting **ONE summary row** `{exc.title(), exc.type(), from..to, totalDebit, totalCredit, totalAmount}` into the Approval Queue table!)
  - `ReportsWorkbenchPanel.java:432-449` (`executePrimaryDomainAction()` for `EXCEPTION:APPROVAL_QUEUE` ignores table selection, uses hardcoded fallback UUID `fb3a3957-f63e-4cd7-9b12-64eb27b7e1b5`, hardcoded `ifMatch = "\"1\""`, hardcoded `ApproveVoucherCommand(Boolean.FALSE, "Approved from Swing Queue")` — zero remarks dialog, zero `postImmediately` option, zero Reject action, zero Post action, zero SoD check!)
  - `ReportsWorkbenchPanel.java:899-914` (`populateAccountBook()` drops all individual register entries into **ONE summary row** across all Sales/Purchase/Journal/Contra/Payment/Receipt/DN/CN Registers!)
  - `MoneyCraftDesktopFrame.java:4089-4092, 4497-4546` (`openApproveConfirmationModal` hardcodes `postImmediately = false` & static remarks; offline buttons fake `"Approved"`/`"Posted"`)
- **Root Cause & Real Impact**:
  - Swing cannot review, approve, approve-and-post, reject, or post `FOUR_EYES` vouchers in the Approval Queue, nor drill into individual vouchers from any Voucher Register!
- **Acceptance Criteria**:
  1. Populate Swing Approval Queue from live `GET /vouchers` (`DRAFT` + `APPROVED` unposted rows) with tabs/filters (`Pending Approval`, `Approved — Ready to Post`, `Drafts`), Maker display + SoD lock, `Enter` inspect, `Ctrl+A` Approve/Approve & Post modal with remarks, `Alt+R` Reject modal with mandatory reason, and `Alt+P` Post action using the **selected row's real `id` and `ETag`**.
  2. Populate `BOOK:*_REGISTER` tables with real drillable monthly/voucher rows (`Enter` opens Voucher Alter).

#### `GAP-W3-SWG-008` [P1 | `PARTIAL` — Incomplete `DesktopApiClient` Voucher Surface (`listVouchers` Filters, `cancelVoucher` `If-Match`, Missing `delete`/`reject`/`unusedNumbers`)]
- **Spec IDs**: `WF-VCH-012`, `WF-VCH-013`, `WF-VCH-014`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/DesktopApiClient.java:366-393` (`listVouchers` only passes `fromDate`/`toDate`/`limit` — omits `voucherTypeId`, `voucherCategory`, `ledgerId`, `status`, `includeOptional`, `includeCancelled`, `includePostDated`, `cursor`)
  - `DesktopApiClient.java:755-776` (`cancelVoucher` omits mandatory `If-Match` header)
  - `DesktopApiClient.java:360-815` (missing `deleteVoucher`, `rejectVoucher`, and `listUnusedVoucherNumbers` methods; `previewNextNumber` omits `companyGstinId`)
- **Root Cause & Real Impact**:
  - Swing cannot filter Day Book by voucher type/status/basis (`F4`/`Ctrl+B`), cannot pass optimistic lock on Cancel (`412`/`428` risk), and lacks HTTP client methods for `Alt+D` Delete, Approval Reject, and `Ctrl+Alt+U` Unused Numbers.
- **Acceptance Criteria**:
  - Expand `listVouchers` query params, add `If-Match` header on `cancelVoucher`, add `deleteVoucher`, `rejectVoucher`, and `listUnusedVoucherNumbers`, and pass optional `companyGstinId` on `previewNextNumber`.

#### `GAP-W3-SWG-009` [P1 | `BEHAVIOR_DRIFT` — Swing `DesktopCommandRegistry` & Modal Parity Drift vs `DOC-59`]
- **Spec IDs**: `KEY-VCH-019`, `KEY-VCH-020`, `KEY-VCH-023`, `KEY-VCH-030`, `KEY-VCH-034`, `KEY-VCH-044`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/keyboard/DesktopCommandRegistry.java:1005-1010` (`audit.editLog` binds `Alt+Q` only — missing `Ctrl+O` alias per `DOC-59 §3.2`)
  - `DesktopCommandRegistry.java:770-776` (`shell.calculator` binds `Ctrl+N` / `Ctrl+Alt+N` — missing `Alt+N` fallback per `DOC-59 §1.3`)
  - `DesktopCommandRegistry.java:920-926` (`voucher.repeatNarration` omits `Alt+R` narration alias)
  - `DesktopCommandRegistry.java` (missing Approval Queue `approval.reject` [`Alt+R`] & `approval.post` [`Alt+P`], and Day Book `daybook.filterType` [`F4`] distinction)
- **Root Cause & Real Impact**:
  - Cross-client muscle memory (`Ctrl+O`, `Alt+N`, `Alt+R`, `F4` filter in Day Book) diverges between Web and Swing.
- **Acceptance Criteria**:
  - Register `Ctrl+O` alias on `audit.editLog`, `Alt+N` fallback on `shell.calculator`, `Alt+R` narration alias on `voucher.repeatNarration`, scoped `approval.reject`/`approval.post` commands, and Day Book `F4` Voucher Type filter dispatch.

#### `GAP-W3-SWG-010` [P1 | `PARTIAL` — Static `ALL_24_VOUCHER_TYPES` Without Live `/voucher-types` Hydration, Number Preview or Type-Default Reset]
- **Spec IDs**: `WF-VCH-001`, `WF-VCH-002`, `WF-VCH-004`, `KEY-VCH-001..017`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:160-166, 2894-2901` (`selectVoucherType(String)` only validates against static `ALL_24_VOUCHER_TYPES` list, sets a text label, and never resolves real server `mc_voucher_type.id`, `numberingMethod`, `approvalPolicy`, `defaultView`, or `GET /vouchers/next-number` — and never guards `editor.dirty`!)
- **Root Cause & Real Impact**:
  - Custom voucher types throw `IllegalArgumentException`, voucher numbering rules (`MANUAL`/`AUTOMATIC_MANUAL_OVERRIDE`) are ignored, entry mode never resets to the new type's default, and unsaved edits are silently discarded when pressing `F4`–`F9`.
- **Acceptance Criteria**:
  - Cache live `/voucher-types` on company activation (supporting all 24 predefined + custom types); guard `selectVoucherType` with `editor.dirty`; reset entry mode & `postingNature` to the selected type's canonical defaults; fetch `GET /vouchers/next-number` and toggle Voucher Number editability per `numberingMethod`.
