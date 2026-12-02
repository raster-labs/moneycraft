# MoneyCraft 1.0.0 / 1.1.0 — Wave 3 Clean-Room Workflow Specification (`WORKFLOW_SPEC.md`)

> **Wave**: Wave 3 — Complete 24-Voucher Engine, 3 Entry Modes, Conditional Sub-Allocations, Approval Queue & Day Book / Registers (`WF-VCH-*`)
> **Status**: Clean-Room Extracted Baseline Spec (Read-Only Evidence + Live Target Code Audit)
> **Authorized Evidence Consulted**:
> - [59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md) (`DOC-59`)
> - [TALLY_PARITY_BENCHMARK.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/TALLY_PARITY_BENCHMARK.md) (`TPB-001..006`)
> - [KNOWLEDGE_BASE.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/KNOWLEDGE_BASE.md)
> - [coa-and-voucher-types.md](file:///Users/pushparaj/projects/Money_Craft/.agents/plugins/moneycraft-erp/skills/moneycraft-accounting-invariants/references/coa-and-voucher-types.md)
> - [brand-and-keyboard-matrix.md](file:///Users/pushparaj/projects/Money_Craft/.agents/plugins/moneycraft-erp/skills/moneycraft-stack-and-ux-standards/references/brand-and-keyboard-matrix.md)
> - Live TallyPrime 1.1.7.2 Oracles: [07b_daybook_all_dates.json](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/windows_lab_oracles/100000/vouchers/07b_daybook_all_dates.json), [S5_cancel_v3_daybook.json](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/windows_lab_oracles/synthetic/1800_diffs/S5_cancel_v3_daybook.json), [01_unbalanced_voucher_error.xml](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/windows_lab_oracles/synthetic/validation_errors/01_unbalanced_voucher_error.xml), [02_missing_ledger_error.xml](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/windows_lab_oracles/synthetic/validation_errors/02_missing_ledger_error.xml)

---

## Global Wave 3 Invariants (Apply Across All `WF-VCH-*`)

1. **Exact Fixed-Point Arithmetic (`MCJ1-DATA-01`)**:
   - Server (`PostgreSQL 18` + `Java 25`): Unconstrained `numeric` with `CHECK (val >= 0 AND val < 1000000000000000000 AND val = trunc(val, 6))` and `BigDecimal` exclusively (`RoundingMode.UNNECESSARY` on input scale validation; `RoundingMode.HALF_UP` for commercial/tax/rate computations with explicit `Round Off` ledger lines). Zero `float`/`double`.
   - Web (`Angular 22`): Decimal wire strings (`"125000.50"`) with `bigint` `ExactDecimal` scaled math (`amount-cell.component.ts`), stripping Indian/international grouping commas (`"12,500.00"` -> `"12500.00"`), and supporting inline exact expressions (`=` or `Alt+C` evaluating `+`, `-`, `*`, `/`, `( )`).
   - Swing (`Java 25`): `BigDecimal` exclusively in every voucher cell, total, tax slab, rate back-calculation, and sub-allocation modal.
2. **Double-Entry & Append-Only Accounting Integrity**:
   - Every `POSTED` accounting voucher (`posting_nature = 'NORMAL'`) satisfies `COUNT(entries) >= 2` and `SUM(DR) == SUM(CR) > 0`, enforced by `DEFERRABLE INITIALLY DEFERRED` PostgreSQL trigger `trg_mc_journal_double_entry_balance` (`V002`).
   - `mc_entry`, `mc_audit_event` (hash-chained `MC-AUDIT-2`), and `mc_edit_log_version` (MCA Companies Accounts Amendment Rules Rule 3(1)) are strictly append-only.
   - `OPTIONAL`, `MEMORANDUM`, `REVERSING_JOURNAL`, `POST_DATED` (prior to maturity date), and `CANCELLED` vouchers produce **`₹ 0.00`** impact on `mc_entry`, General Ledger, Trial Balance, Balance Sheet, P&L, Stock Valuation, and GST Returns.
3. **Deterministic Lock Order, Concurrency & Idempotency**:
   - Lock order: `mc_company -> mc_voucher_type -> mc_number_series -> mc_ledger (ASC id) -> mc_stock_item (ASC id) -> mc_bill_ref (ASC id)`.
   - All mutating calls (`POST /vouchers`, `PUT /vouchers/{id}`, `POST /approve`, `POST /post`, `POST /reject`, `POST /cancel`, `DELETE /vouchers/{id}`) carry an RFC 8785 JCS `Idempotency-Key` (90-day replay receipt in `mc_idempotency_receipt`).
   - All alterations and state transitions (`PUT`, `approve`, `post`, `reject`, `cancel`, `delete`) carry optimistic-locking `If-Match: "<versionNo>"` returning `412 Precondition Failed` on stale version.
4. **Mouseless Keyboard-First Operation & Brand Typography (`v0.2.0`)**:
   - 100% keyboard-operable on both Web (`ui/`) and Swing (`desktop/`) with zero required mouse clicks.
   - Monetary amounts render in `Manrope 4.505` (`tabular-nums lining-nums`, `U+20B9 ₹`, `U+2212 −`); voucher numbers, GSTINs, HSN/SACs, IRNs, and batch numbers render in `JetBrains Mono 2.304` (`"zero" 1, "calt" 0, "liga" 0`; never render `₹` in `JetBrains Mono`).

---

## `WF-VCH-001` — Complete 24 Predefined Voucher Types, Custom Types & `F10` Other Vouchers Picker

- **Evidence**: `DOC-59 §2.4`, `TPB-002`, `coa-and-voucher-types.md`, `V002__coa_ledgers_and_voucher_core.sql:1464-1487`, `VoucherController.java`, `VoucherService.java`.
- **Entry Paths**:
  - Gateway of MoneyCraft -> `V` (Vouchers) -> defaults to last-used or `Payment` / `Sales` voucher type.
  - Direct function-key switching from Voucher Entry or Right Button Bar: `F4` Contra, `F5` Payment, `F6` Receipt, `F7` Journal, `F8` Sales, `F9` Purchase, `Alt+F5` Debit Note, `Alt+F6` Credit Note, `Alt+F7` Stock Journal, `Alt+F8` Delivery Note, `Alt+F9` Receipt Note, `Ctrl+F5` Rejections Out, `Ctrl+F6` Rejections In, `Ctrl+F7` Physical Stock, `Ctrl+F8` Sales Order, `Ctrl+F9` Purchase Order.
  - `F10` (**Other Vouchers**): opens a searchable modal listing **all 24 predefined voucher types plus all company custom voucher types** (grouped by Accounting, Inventory, Order, Non-Posting, Payroll), with `Show Inactive` toggle and real-time substring filter.
- **Canonical 24 Predefined Voucher Types Matrix**:

| # | Voucher Type | Base Category | Direct Shortcut | Default Entry Mode (`persisted_view`) | Allowed Entry Modes (`Ctrl+H`) | Default `posting_nature` | GL Impact (`mc_entry`) | Inventory / Sub-Ledger Impact |
|---|---|---|---|---|---|---|---|---|
| 1 | Contra | `CONTRA` | `F4` | `SINGLE_ENTRY` | `SINGLE_ENTRY`, `DOUBLE_ENTRY` | `NORMAL` | Yes (Cash/Bank only) | Bank Allocations |
| 2 | Payment | `PAYMENT` | `F5` | `SINGLE_ENTRY` | `SINGLE_ENTRY`, `DOUBLE_ENTRY` | `NORMAL` | Yes | Bill-Wise, Cost Centre, Bank Allocations |
| 3 | Receipt | `RECEIPT` | `F6` | `SINGLE_ENTRY` | `SINGLE_ENTRY`, `DOUBLE_ENTRY` | `NORMAL` | Yes | Bill-Wise, Cost Centre, Bank Allocations |
| 4 | Journal | `JOURNAL` | `F7` | `DOUBLE_ENTRY` (`AS_VOUCHER`) | `DOUBLE_ENTRY` (`AS_VOUCHER`) | `NORMAL` | Yes | Bill-Wise, Cost Centre, TDS/GST Adj |
| 5 | Sales | `SALES` | `F8` | `ITEM_INVOICE` | `ITEM_INVOICE`, `ACCOUNTING_INVOICE`, `AS_VOUCHER` | `NORMAL` | Yes | Outward Stock, Bill-Wise, Cost Centre, GST/e-Inv/EWB |
| 6 | Purchase | `PURCHASE` | `F9` | `ITEM_INVOICE` | `ITEM_INVOICE`, `ACCOUNTING_INVOICE`, `AS_VOUCHER` | `NORMAL` | Yes | Inward Stock, Bill-Wise, Cost Centre, GST/TDS |
| 7 | Debit Note | `DEBIT_NOTE` | `Alt+F5` | `ITEM_INVOICE` | `ITEM_INVOICE`, `ACCOUNTING_INVOICE`, `AS_VOUCHER` | `NORMAL` | Yes | **Outward** Stock (Purchase Return), Party Dr / Rev+Tax Cr, Bill-Wise, GST |
| 8 | Credit Note | `CREDIT_NOTE` | `Alt+F6` | `ITEM_INVOICE` | `ITEM_INVOICE`, `ACCOUNTING_INVOICE`, `AS_VOUCHER` | `NORMAL` | Yes | **Inward** Stock (Sales Return), Rev+Tax Dr / Party Cr, Bill-Wise, GST |
| 9 | Stock Journal | `STOCK_JOURNAL` | `Alt+F7` | `STOCK_JOURNAL` | `STOCK_JOURNAL`, `MANUFACTURING_JOURNAL` | `NORMAL` | No (`₹ 0.00`) | Source Consumption (Outward) + Destination Production (Inward) + BOM |
| 10 | Delivery Note | `DELIVERY_NOTE` | `Alt+F8` | `ITEM_INVOICE` | `ITEM_INVOICE`, `AS_VOUCHER` | `NORMAL` | No (tracking) | Outward Stock + Order Fulfillment (`tracking_number`) |
| 11 | Receipt Note | `RECEIPT_NOTE` | `Alt+F9` | `ITEM_INVOICE` | `ITEM_INVOICE`, `AS_VOUCHER` | `NORMAL` | No (tracking) | Inward Stock + Order Fulfillment (`tracking_number`) |
| 12 | Rejections Out | `REJECTION_OUT` | `Ctrl+F5` | `ITEM_INVOICE` | `ITEM_INVOICE` | `NORMAL` | No (tracking) | Outward Stock (Supplier Rejection) |
| 13 | Rejections In | `REJECTION_IN` | `Ctrl+F6` | `ITEM_INVOICE` | `ITEM_INVOICE` | `NORMAL` | No (tracking) | Inward Stock (Customer Rejection) |
| 14 | Physical Stock | `PHYSICAL_STOCK` | `Ctrl+F7` | `ITEM_INVOICE` | `ITEM_INVOICE` | `NORMAL` | No | Stock Qty Variance Adjustment (`PHYSICAL_COUNT`) |
| 15 | Sales Order | `SALES_ORDER` | `Ctrl+F8` | `ITEM_INVOICE` | `ITEM_INVOICE` | `NORMAL` | No | Open Sales Order Fulfillment (`mc_order_line_fulfillment`) |
| 16 | Purchase Order | `PURCHASE_ORDER` | `Ctrl+F9` | `ITEM_INVOICE` | `ITEM_INVOICE` | `NORMAL` | No | Open Purchase Order Fulfillment (`mc_order_line_fulfillment`) |
| 17 | Memorandum | `MEMORANDUM` | `F10` *(no colliding `Ctrl+F9`)* | `AS_VOUCHER` | `AS_VOUCHER` | `MEMORANDUM` | **No (`₹ 0.00`)** | Memorandum Register only |
| 18 | Reversing Journal | `REVERSING_JOURNAL` | `F10` | `AS_VOUCHER` | `AS_VOUCHER` | `REVERSING_JOURNAL` | **No (`₹ 0.00`)** | Scenario / Applicable-Upto Date Reporting only |
| 19 | Job Work Out Order | `JOB_WORK_OUT_ORDER` | `F10` | `ITEM_INVOICE` | `ITEM_INVOICE` | `NORMAL` | No | Open Job Work Out Order Fulfillment |
| 20 | Job Work In Order | `JOB_WORK_IN_ORDER` | `F10` | `ITEM_INVOICE` | `ITEM_INVOICE` | `NORMAL` | No | Open Job Work In Order Fulfillment |
| 21 | Material In | `MATERIAL_IN` | `F10` | `ITEM_INVOICE` | `ITEM_INVOICE` | `NORMAL` | No | Inward Job-Work Material Movement |
| 22 | Material Out | `MATERIAL_OUT` | `F10` | `ITEM_INVOICE` | `ITEM_INVOICE` | `NORMAL` | No | Outward Job-Work Material Movement |
| 23 | Attendance | `ATTENDANCE` | `F10` | `AS_VOUCHER` | `AS_VOUCHER` | `NORMAL` | No | Employee Attendance / Production Units |
| 24 | Payroll | `PAYROLL` | `F10` | `AS_VOUCHER` | `AS_VOUCHER` | `NORMAL` | Yes | Employee Salary / PF / ESI / PT / TDS Posting |

- **Behavior & Numbering Rules**:
  - Selecting a voucher type resolves the live company `mc_voucher_type.id` from `GET /api/v1/companies/{cid}/voucher-types`, resets entry mode to that type's `default_view`, resets `posting_nature` to that type's canonical nature, and previews next number via `GET /vouchers/next-number?voucherTypeId=...&voucherDate=...&companyGstinId=...`.
  - When `numbering_method` is `MANUAL` or `AUTOMATIC_MANUAL_OVERRIDE`, the Voucher Number field is editable; when `AUTOMATIC` or `AUTOMATIC_RETAIN_NUMBERS`, it auto-generates from `mc_number_series` (honoring `fiscal_year_id`, `gst_registration_id`, `prefix`, `suffix`, `min_width`, `prefill_with_zero`, and `restart_periodicity`).
  - Switching voucher types while a draft has unsaved changes (`editor.dirty`) prompts `[S] Save Draft / [D] Discard / [C] Cancel` before discarding.
- **API / Contract**: `GET /api/v1/companies/{cid}/voucher-types`, `GET /api/v1/companies/{cid}/vouchers/next-number`, `GET /api/v1/companies/{cid}/vouchers/unused-numbers`.

---

## `WF-VCH-002` — `F4` Contra, `F5` Payment & `F6` Receipt (`Single Entry` ↔ `Double Entry`)

- **Evidence**: `DOC-59 §2.4`, `TPB-002`, `VoucherService.java`, `voucher-grid.component.ts`.
- **Entry Modes (`Ctrl+H` / `Alt+H`)**:
  1. **Default — `SINGLE_ENTRY`**:
     - Header focus order: `Voucher Date` (`F2`) -> `Voucher Number` (if editable) -> `Account` (strict combobox filtered strictly to `Cash-in-Hand`, `Bank Accounts`, `Bank OD A/c`) -> displays **live computed Current Balance** (`Cur Bal: ₹ X Dr/Cr`, including opening balance + posted entries up to voucher date, NOT static opening balance).
     - Grid focus order (`Particulars` | `Amount`):
       - For `CONTRA`: Particulars restricted strictly to `Cash-in-Hand` / `Bank Accounts` / `Bank OD A/c` (transfer between own cash/bank ledgers; rejects non-cash/bank ledgers with `422`).
       - For `PAYMENT`: Header `Account` is **Credited (`CR`)** for the sum of Particulars; each Particulars row is **Debited (`DR`)**.
       - For `RECEIPT`: Header `Account` is **Debited (`DR`)** for the sum of Particulars; each Particulars row is **Credited (`CR`)**.
     - Each row displays live `Cur Bal` of the chosen ledger (and projects post-voucher balance).
     - Pressing `Enter` on an empty Particulars row exits the grid cleanly to `Narration` -> `Accept?` (`Yes`/`No` or `Post`/`Save Draft`/`Return`).
     - Triggering Sub-Allocations on row commit:
       - If Particulars ledger has `maintain_bill_by_bill = true` -> opens **Bill-Wise Details** (`WF-VCH-008`).
       - If Particulars ledger has `cost_centres_applicable = true` -> opens **Cost Centre Allocations** (`WF-VCH-010`).
       - If Header `Account` (or any Contra line) is a Bank ledger -> opens **Bank Allocations** (`WF-VCH-011`) before Narration/Accept.
  2. **Alternate — `DOUBLE_ENTRY`**:
     - Header focus order: `Voucher Date` -> `Voucher Number` (if editable).
     - Grid focus order: `Dr/Cr` (`By`/`To`) -> `Particulars` -> `Debit` / `Credit`.
     - Row 1 defaults to `CR` for `CONTRA`/`RECEIPT`, `DR` for `PAYMENT`; Row 2+ auto-flips side and pre-fills the exact `BigDecimal` running residual to balance `SUM(DR) == SUM(CR)`.
     - Must include at least one Cash/Bank ledger (`CONTRA`: ALL lines must be Cash/Bank).
- **Mode Switch Preservation (`Ctrl+H`)**:
  - Switching `SINGLE_ENTRY` ↔ `DOUBLE_ENTRY` converts existing lines losslessly where mathematically valid (retaining amounts, narrations, and sub-allocations) or prompts cleanly if ambiguous.
- **API / Contract**: `POST /api/v1/companies/{cid}/vouchers`, `PUT /api/v1/companies/{cid}/vouchers/{voucherId}`, `GET /api/v1/companies/{cid}/ledgers` (with live balance lookup).

---

## `WF-VCH-003` — `F7` Journal (`Double Entry` with Auto-Balancing Residual)

- **Evidence**: `DOC-59 §2.4`, `TPB-002`, `01_unbalanced_voucher_error.xml`.
- **Entry Mode**: `DOUBLE_ENTRY` (`AS_VOUCHER`).
- **Focus Order**: `Voucher Date` (`F2`) -> `Voucher Number` (if editable) -> Grid rows (`Dr/Cr` -> `Particulars` -> `Debit` or `Credit`) -> `Narration` -> `Accept?`.
- **Running Residual Auto-Fill**:
  - Row 1 defaults to `DR`. User enters Ledger + Debit amount `10,000.00`.
  - Pressing `Enter` spawns Row 2 defaulting to `CR` and pre-fills `Credit = 10,000.00` (exact `BigDecimal` residual = `|SUM(DR) - SUM(CR)|`).
  - If the user overrides Row 2 `Credit` to `6,000.00`, Row 3 spawns as `CR` pre-filled with `4,000.00`.
  - Once `SUM(DR) == SUM(CR) > 0`, pressing `Enter` on an empty Particulars row jumps straight to `Narration`.
- **Validation**:
  - Attempting to `POST` an unbalanced Journal (`SUM(DR) != SUM(CR)`) or single-line voucher returns `422` (`Voucher totals do not match` / `MC-ACC-UNBALANCED-VOUCHER`), matching Oracle `01_unbalanced_voucher_error.xml`.
  - Triggering Bill-Wise (`WF-VCH-008`) or Cost Centre (`WF-VCH-010`) popovers occurs on each applicable line amount commit.

---

## `WF-VCH-004` — `F8` Sales, `F9` Purchase, `Alt+F5` Debit Note & `Alt+F6` Credit Note (3 Modes & Full Commercial/GST Engine)

- **Evidence**: `DOC-59 §2.4`, `TPB-002`, `TPB-004`, `moneycraft-gst-statutory-rules/SKILL.md`, `GstAndTdsComputationService.java`, `InventoryVoucherBridgeService.java`.
- **Exact Entry Modes (`Ctrl+H` / `Alt+H`)**:
  1. **Default — `ITEM_INVOICE`**:
     - **Header Focus Order**:
       1. `Voucher Date` (`F2`) & `Voucher Number` (auto/manual).
       2. For `PURCHASE`, `DEBIT_NOTE` (supplier), `CREDIT_NOTE` (supplier): `Supplier Invoice No.` & `Supplier Invoice Date` (`supplierInvoiceNo`, `supplierInvoiceDate`) + `Original Invoice No./Date` & `Return Reason` for Notes.
       3. `Party A/c Name` (strict combobox with live Current Balance `Cur Bal` + `Alt+C` Create / `Ctrl+Enter` Alter) -> displays/allows editing **Party Details**: `Party GSTIN`, `Party State Code`, `Place of Supply State`, `Company GSTIN` (Multi-GSTIN), `Reverse Charge (RCM)`, `Export Type`, `Price Level`, and `Override Credit Limit` (authorized role).
       4. `Sales Ledger` / `Purchase Ledger` header (common accounting ledger, or per-item accounting ledger override).
     - **Item Grid Columns & Keyboard Rules**:
       - `Name of Item` (strict combobox; pressing `Enter` on an **empty** item name exits Item Grid directly to **Additional & Tax Ledgers** section)
       - `Quantity` (exact `BigDecimal` up to item's UOM decimal places; Indian comma stripping; `=`/`Alt+C` inline calculator)
       - `Rate` (auto-populated from selected `Price Level` via `GET /price-lists/lookup` or Stock Item standard rate; editable)
       - `per` (Base UOM — **auto-skipped on `Enter`** when `stockItem.alternateUomId IS NULL`; focusable only when dual/alternate UOM exists)
       - `Disc %` AND `Disc Amt` (**dual `% + Amount` item discount**, with `amount = (billedQty * rate) * (1 - discPct/100) - discAmt` rounded exact scale)
       - `Amount` (**two-way calculation**: editing `Qty`, `Rate`, or `Discount` computes `Amount`; editing `Amount` directly **back-calculates `Rate`** = `(Amount + DiscAmt) / (Qty * (1 - DiscPct/100))` using `BigDecimal`!)
       - If item has `isTobaccoMrpItem = true`: prompts/captures `Declared MRP` for Tobacco Deemed MRP GST valuation (`70%` / rule-pack abatement).
       - Committing `Quantity` / `Amount` opens **Godown & Batch/Expiry Allocation Popover** (`WF-VCH-009`) automatically whenever multiple godowns exist or `maintain_in_batches = true` (or on `Enter` in Godown/Batch column).
       - **Exact Stock Movement Direction**:
         - `SALES` & `DEBIT_NOTE` (Purchase Return): **`OUTWARD`** (reduces stock).
         - `PURCHASE` & `CREDIT_NOTE` (Sales Return): **`INWARD`** (increases stock).
     - **Additional & Tax Ledgers Section (Below Item Subtotal)**:
       - Columns: `Particulars` (Discount, Freight/Packing, CGST, SGST/UTGST, IGST, Cess, Round Off) | `Rate (%)` | `Amount`.
       - Adding a GST duty ledger (`CGST`, `SGST/UTGST`, `IGST`, `Cess`) automatically computes live slab-aggregated tax via `POST /gst/compute-preview` (respecting 6-tier GST rate inheritance, intra/inter-state POS, RCM, freight apportionment, Tobacco Deemed MRP).
       - Manually editing a GST duty ledger's `Amount` sets `is_gst_overridden = true` (visual warning badge; triggers Uncertain Transaction conflict guard unless accepted).
       - **Exact Double-Entry Sides (Server + Web + Swing MUST match)**:
         - `SALES`: Party `DR`, Revenue/Freight `CR`, Output Tax `CR`.
         - `PURCHASE`: Revenue/Purchase/Freight `DR`, Input Tax `DR`, Party `CR`.
         - `DEBIT_NOTE`: Party `DR`, Purchase Return / Supplementary Revenue `CR`, Tax `CR` (**always `CR`** for both Purchase Return to Creditor and Price-Increase Debit Note to Debtor!).
         - `CREDIT_NOTE`: Sales Return / Credit Adj `DR`, Tax `DR`, Party `CR` (**always `DR`** for Sales Return!).
     - **Footer**: `Total Qty`, `Subtotal`, `Total Tax`, `Grand Total (₹)`, `Narration`, `Accept?`.
     - Bill-Wise Details (`WF-VCH-008`) triggers on Party Ledger total (`Agst Ref` against open bills for Credit/Debit Notes, `New Ref` for Invoices); Cost Centre (`WF-VCH-010`) triggers on applicable income/expense ledgers.
  2. **Alternate — `ACCOUNTING_INVOICE`**:
     - Identical Header, Party/GST Details, Supplier Invoice No./Date, and Additional/Tax Ledgers section, but replaces the Item Grid with Service/Accounting Ledger lines (`Particulars` | `HSN/SAC` | `Rate (%)` | `Amount`) supporting GST on services, TDS deduction, and Cost Centres.
  3. **Alternate — `AS_VOUCHER`**:
     - Classic `Dr`/`Cr` double-entry voucher grid (`Dr/Cr` | `Particulars` | `Debit` | `Credit`) with optional inventory allocation popup on Sales/Purchase ledgers and full Party/GST metadata retention.
- **Large Voucher Grid Support**:
  - Vouchers with `> 50` rows MUST remain **fully editable** (including keyboard navigation, inline comboboxes, and exact `AmountCell` edits — never degrading into a read-only `<span>` virtual viewport!).
- **API / Contract**: `POST /gst/compute-preview`, `GET /price-lists/lookup`, `POST /vouchers`, `PUT /vouchers/{id}`.

---

## `WF-VCH-005` — `Alt+F7` Stock Journal / BOM Manufacturing Journal & `Ctrl+F7` Physical Stock

- **Evidence**: `DOC-59 §2.4`, `InventoryVoucherBridgeService.java:105-410`, `V005__inventory_and_supply_chain.sql`.
- **Entry Modes**:
  1. **`STOCK_JOURNAL` (Inter-Godown Transfer / Consumption-Production)**:
     - Dual-pane layout: **Source (Consumption — `OUTWARD`)** on left (`Name of Item`, `Godown`, `Batch`, `Qty`, `Rate`, `Amount`) and **Destination (Production — `INWARD`)** on right.
     - Zero GL (`mc_entry`) posting; updates FIFO/LIFO/Weighted Avg stock valuation layers atomically.
  2. **`MANUFACTURING_JOURNAL` (`Ctrl+H` from Stock Journal)**:
     - Header: `Name of Finished Product` + `BOM Name` (from `/boms`) + `Godown` + `Qty to Manufacture`.
     - Auto-explodes BOM components (`OUTWARD` raw material consumption at current valuation rate), Co-Products/By-Products/Scrap (`INWARD`), and `Additional Cost of Manufacturing` lines -> computes exact effective unit cost of finished goods.
  3. **`PHYSICAL_STOCK` (`Ctrl+F7`)**:
     - Captures physical count per `(Stock Item, Godown, Batch)` as of `voucher_date`; server computes book-vs-physical variance (`PHYSICAL_COUNT`) and records stock adjustment without GL entry.

---

## `WF-VCH-006` — O2C / P2P Order, Delivery/Receipt Tracking, Rejections & Job Work Vouchers

- **Evidence**: `DOC-59 §2.4`, `V002:1474-1484`, `InventoryVoucherBridgeService.java:410-570`.
- **Voucher Types**:
  - **Orders (`posting_nature = 'NORMAL'`, zero GL)**: `Sales Order` (`Ctrl+F8`), `Purchase Order` (`Ctrl+F9`), `Job Work Out Order` (`F10`), `Job Work In Order` (`F10`).
    - Must submit with **`posting_nature = 'NORMAL'`** (NEVER `'OPTIONAL'`) so `InventoryVoucherBridgeService` writes active rows into `mc_order_line_fulfillment`!
    - Captures `order_number`, `due_date`, item lines, quantities, rates, and godowns.
  - **Tracking & Fulfillment (`posting_nature = 'NORMAL'`, zero GL)**:
    - `Delivery Note` (`Alt+F8`, `OUTWARD`) links to open `Sales Order`s via `GET /inventory/orders/open?orderType=SALES_ORDER` and decrements `pending_qty`.
    - `Receipt Note` (`Alt+F9`, `INWARD`) links to open `Purchase Order`s via `GET /inventory/orders/open?orderType=PURCHASE_ORDER` and decrements `pending_qty`.
    - `Sales` (`F8`) / `Purchase` (`F9`) link against open Orders or Tracking Notes (`tracking_number`) to prevent double stock deduction/addition.
    - `Rejections Out` (`Ctrl+F5`, `OUTWARD`) & `Rejections In` (`Ctrl+F6`, `INWARD`) reverse tracked deliveries/receipts prior to invoicing.
    - `Material Out` (`F10`, `OUTWARD`) & `Material In` (`F10`, `INWARD`) track job-work stock movements against `Job Work Out Order` / `Job Work In Order`.

---

## `WF-VCH-007` — Non-Posting (`Memorandum`, `Reversing Journal`) & Payroll (`Attendance`, `Payroll`) Vouchers

- **Evidence**: `V002:705-710, 795-799, 1472-1486`, `VoucherService.java:2080-2100`.
- **Rules**:
  - `Memorandum` (`F10`, `posting_nature = 'MEMORANDUM'`) and `Reversing Journal` (`F10`, `posting_nature = 'REVERSING_JOURNAL'`, with `applicable_upto_date`):
    - Strictly `₹ 0.00` GL/TB/P&L/BS/GST impact (`mc_entry` = 0 rows).
    - Must succeed cleanly on companies with **`FOUR_EYES`** enabled (must NOT crash `chk_mc_journal_four_eyes`!).
  - `Attendance` (`F10`) & `Payroll` (`F10`): reachable from `F10` Other Vouchers picker on both Web and Swing, with `Payroll` supporting `Ctrl+Alt+F` Payroll Autofill and posting balanced salary/statutory entries.

---

## `WF-VCH-008` — Conditional Sub-Allocation Popover #1: Bill-Wise Details

- **Evidence**: `moneycraft-accounting-invariants/SKILL.md`, `V002:838-910`, `VoucherService.java:3075-3180`, `bill-wise-popover.component.ts`.
- **Trigger Condition**: Automatically opens on committing the amount of any ledger line where `ledger.maintainBillByBill == true` (Sundry Debtors, Sundry Creditors, or F12-enabled ledgers) on `POST`/`DRAFT` creation or alteration (and re-openable via `Enter` / inline badge on that row).
- **Fields & Focus Order (Per Allocation Row)**:
  1. `Type of Ref`: `Advance` (`ADVANCE`) | `Agst Ref` (`AGST_REF`) | `New Ref` (`NEW_REF`) | `On Account` (`ON_ACCOUNT`).
  2. `Name` (Bill Reference):
     - For `AGST_REF`: strict searchable picker populated live from `GET /api/v1/companies/{cid}/bills/open?ledgerId={id}` displaying `Bill Ref | Bill Date | Pending Amount | Dr/Cr | Overdue Days`; selecting a bill auto-fills min(residual, pendingAmount) and due date.
     - For `NEW_REF` / `ADVANCE`: defaults to current voucher number (editable).
     - For `ON_ACCOUNT`: blank/auto-skipped.
  3. `Due Date or Credit Days`: accepts integer days (e.g., `30` -> `voucherDate + 30d`) or explicit date (defaults from `ledger.defaultCreditDays`).
  4. `Amount` (exact `BigDecimal` / `ExactDecimal`) & `Dr/Cr` side (defaults to parent line side, permits contra-side adjustment).
- **Completion & Zero-Residual Invariant**:
  - Running residual = `parentLineAmount - SUM(signed allocations)`.
  - Next row auto-fills exact residual until residual equals `0.00`.
  - `Ctrl+A` / `Enter` on zero residual accepts and returns focus to the next voucher grid field; `Escape` cancels popover cleanly (Level 1) without losing the voucher draft.
  - Server enforces `SUM(bill_allocations) == line.amount` and `Agst Ref` non-negative pending balance guard (or warns/tracks excess).

---

## `WF-VCH-009` — Conditional Sub-Allocation Popover #2: Godown & Batch/Expiry Allocations

- **Evidence**: `V005:706-751`, `InventoryVoucherBridgeService.java:1067-1183`, `godown-batch-popover.component.ts`.
- **Trigger Condition**: Automatically opens on committing an Inventory Item row when `stockItem.maintainInBatches == true`, when multiple godowns exist, or when manually invoked to split across godowns/batches.
- **Fields & Focus Order (Per Allocation Row)**:
  1. `Godown` (strict picker from `/godowns`; defaults to `Main Location` or item default).
  2. `Batch / Lot No.`:
     - For `OUTWARD` movements (`Sales`, `Delivery Note`, `Debit Note`, `Rejections Out`, `Stock Journal Source`, `Material Out`): searchable live available-batch picker (`GET /inventory/batches/available?stockItemId=...&godownId=...&asOfDate=...`) showing `Batch No | Godown | Available Qty | Expiry Date`; clicking/selecting a batch applies to the **currently active/focused row** (NEVER hardcoded row `0`!).
     - For `INWARD` movements (`Purchase`, `Receipt Note`, `Credit Note`, `Stock Journal Dest`, `Material In`): allows selecting an existing batch OR typing `New Number` to create a batch.
     - When `stockItem.maintainInBatches == true`, blank batch name MUST be rejected (`422`) — NEVER silently substituted with `"Primary Batch"`.
  3. `Mfg Date` & `Expiry Date` (required when `stockItem.trackMfgDate` / `trackExpiryDate` is enabled; `expiryDate >= mfgDate`; warns on expired batch selection for outward supply).
  4. `Actual Qty` (and `Billed Qty` when separate actual/billed enabled), `Rate`, `Amount` (`Qty * Rate`).
- **Completion & Conservation Invariant**:
  - Both client and **server** (`InventoryVoucherBridgeService.prepareBatchLines`) MUST verify `SUM(batchAllocations.actualQty) == line.actualQty` (exact `BigDecimal`, `422` on mismatch — zero silent acceptance!).
  - Pressing `Escape` cancels the popover cleanly via the unified Shortcut Registry (`nav.escape`, Layer 1) without bubbling to the parent voucher's `editor.dirty` prompt.

---

## `WF-VCH-010` — Conditional Sub-Allocation Popover #3: Cost Centre Allocations

- **Evidence**: `V002:915-970`, `VoucherService.java:3240-3320`, `cost-allocation-popover.component.ts`.
- **Trigger Condition**: Automatically opens on committing any Revenue/Expense/Asset ledger line where `ledger.costCentresApplicable == true` and company has active Cost Centres.
- **Multi-Category Parallel Allocation Contract**:
  - TallyPrime supports **parallel Cost Categories** (e.g., `Primary Cost Category` = Department split 60%/40% **AND** `Branch Category` = Location split 50%/50% on the **same** ₹ 10,000 ledger line).
  - Fields per row: `Cost Category` (filtered to active categories; revenue/non-revenue rule honored) -> `Cost Centre` (filtered strictly to selected `Cost Category`) -> `Amount` (or `%` auto-converting to exact `BigDecimal` amount).
  - **Per-Category 100% Validation**: For **each** selected Cost Category present in the popover, `SUM(allocations in that category) == line.amount` (exact `BigDecimal`). Global sum across multiple categories MUST equal `N * line.amount` (NOT `1 * line.amount`!).
  - Residual auto-fills per category; `Ctrl+A` / `Enter` on zero residual commits and returns focus cleanly.

---

## `WF-VCH-011` — Conditional Sub-Allocation Popover #4: Bank Allocations

- **Evidence**: `V007:114-156`, `VoucherDtos.java:223-236`, `VoucherService.java:3184-3238`, `bank-allocation-popover.component.ts`.
- **Trigger Condition**: Automatically opens on committing any `Bank Accounts` / `Bank OD A/c` ledger line in `Contra`, `Payment`, or `Receipt` (Single Entry header bank OR Double Entry bank line).
- **Fields & Multi-Instrument Split**:
  - Supports **1..N instrument rows** (`+ Add Row` / `Ctrl+D` Delete Row) whose amounts sum to exact `bankLine.amount` (e.g., split payment via 2 cheques or cheque + NEFT).
  - Fields per row:
    1. `Transaction Type`: `Cheque` (`CHEQUE`), `e-Fund Transfer` (`E_FUND_TRANSFER` / `NEFT` / `RTGS` / `IMPS` / `UPI`), `Others` (`OTHERS` / `DD` / `CARD` / `ECS` / `ATM` / `CASH`).
    2. `Instrument No.` (cheque leaf / UTR / ref; persisted in `instrument_number` without overwriting `transfer_mode_ref`).
    3. `Instrument Date` (defaults to `voucherDate`).
    4. `Favouring Name` (defaults to counterparty ledger's `mailingName` / `name`).
    5. `Bank Name` (counterparty / drawn-on bank name — persisted in `mc_bank_allocation.bank_name` & returned in `BankAllocationDto.bankName`!).
    6. `Amount` (exact `BigDecimal` summing to parent bank line).
    7. `Transfer Mode / Remarks` (`transfer_mode_ref` / `remarks`, distinct from `instrument_number`).

---

## `WF-VCH-012` — Voucher Lifecycle Flags, Actions & Productivity Helpers

- **Evidence**: `DOC-59 §1.3, §2.4, §3.2, §4`, `VoucherController.java`, `VoucherService.java`, `S5_cancel_v3_daybook.json`.
- **Action Contracts**:
  1. **Accept / Save (`Ctrl+A` / `Ctrl+S`)**:
     - Flushes any active cell edit (`AmountCell`, combobox, grid input) before validating.
     - Opens safe `journal.postConfirm` modal (default focus on safe **`Return [R]`** per `DOC-59 §4` — NEVER auto-focus destructive `Post`) OR saves/posts directly per user confirmation (`[P]` Post / `[S]` Save Draft / `[R]` Return).
     - New voucher invokes `POST /api/v1/companies/{cid}/vouchers` with RFC 8785 JCS `Idempotency-Key`; alteration invokes `PUT /api/v1/companies/{cid}/vouchers/{id}` with `If-Match: "<versionNo>"` + `Idempotency-Key`.
  2. **Toggle Optional (`Ctrl+L`)**:
     - Toggles `posting_nature` between `'NORMAL'` and `'OPTIONAL'` with prominent **`OPTIONAL`** header badge.
     - Persists with `₹ 0.00` GL/TB/P&L/BS/Stock/GST impact; reversible to `NORMAL` on alter (`Ctrl+L` -> `Regular`).
  3. **Toggle Post-Dated (`Alt+T` Web / `Ctrl+T` & `Alt+T` Swing)**:
     - Toggles persisted boolean `is_post_dated` (`mc_journal.is_post_dated`) with prominent **`POST-DATED`** header badge.
     - Persisted end-to-end across `POST`/`PUT`/`GET`/`GET list` (`UpsertVoucherRequest.isPostDated`, `VoucherDetailDto.isPostDated`, `VoucherSummaryDto.isPostDated`).
     - Excluded from regular GL/TB/GSTR/Stock postings while `is_post_dated = true` (until explicitly marked Current or matured), and reportable in `Post-Dated Summary`.
     - Web shortcut badge displays `Alt+T` (single underline `_T_`), NEVER false `Ctrl+T` double underline.
  4. **More Details / Tax Analysis (`Ctrl+I` / `Alt+A` inside Tax Analysis)**:
     - Calls `POST /api/v1/companies/{cid}/gst/compute-preview` with the **full `UpsertVoucherRequest` payload** (both Web and Swing!).
     - Opens a modal displaying: `Supply Nature`, `Origin State -> Place of Supply`, line-by-line `HSN/SAC`, `Rate Source Level` (6-tier inheritance), `Commercial Value`, `Apportioned Freight`, `Deemed MRP` (if tobacco), `Assessable Value`, `CGST/SGST/IGST/Cess`, slab totals, and `[Apply Suggested Tax Lines]` action.
  5. **Autofill (`Ctrl+Alt+F`)**:
     - Context-aware autofill modal / action:
       - On GST Invoices/Notes: invokes live `POST /gst/compute-preview` and inserts/updates suggested CGST/SGST/IGST/Cess ledger lines (with exact debit/credit sides).
       - On Payment/Journal (Statutory Payment): supports GST/TDS statutory payment autofill.
       - On Payroll vouchers: supports Employee Payroll autofill.
  6. **Repeat Narration (`Ctrl+R` / `Alt+R` in narration)**:
     - Calls `GET /api/v1/companies/{cid}/vouchers/last-narration?voucherCategory={BASE_CATEGORY}` (passing canonical enum e.g. `"DEBIT_NOTE"`, NEVER display string `"Debit Note"`!) and populates narration without overwriting with dummy text if empty.
  7. **Delete Grid Row (`Ctrl+D`)**:
     - Deletes the **currently focused row** in whichever active grid has focus (Accounting grid, Item Invoice grid, Additional/Tax Ledger grid, or Sub-Allocation grid) — NEVER blindly deleting the last row or merely zeroing amounts!
  8. **Adjacent Voucher Navigation (`PageUp` / `PageDown`)**:
     - Checks `editor.dirty` **before** navigating; if unsaved changes exist, prompts `[S] Save Draft / [D] Discard / [C] Cancel`.
     - Calls `GET /api/v1/companies/{cid}/vouchers/adjacent?currentVoucherId=...&voucherCategory=...&direction=PREV|NEXT` and **fully hydrates** the returned `VoucherDetailDto` (date, number, type, mode, flags, party/GST metadata, all lines, all inventory lines, all 4 sub-allocations, `versionNo`/`ETag`).
  9. **MCA Edit Log (`Alt+Q` / `Ctrl+O`)**:
     - Opens MCA Edit Log modal/drawer for the active saved voucher (`GET /edit-log/VOUCHER/{voucherId}/versions`) defaulting to `Show Altered Values Only` (`changedOnly = true`), with redline diff across versions and `CANCELLED`/`DELETED` badges.
  10. **Cancel Voucher (`Alt+X`)**:
      - Requires explicit confirmation modal; calls `POST /api/v1/companies/{cid}/vouchers/{id}/cancel` with `If-Match` + `Idempotency-Key`.
      - Retains voucher number (`status = 'CANCELLED'`), sets total & GL/stock impact to `₹ 0.00`, preserves audit trail, and appends `CANCEL` MCA Edit Log version (matching Oracle `S5_cancel_v3_daybook.json`).
  11. **Delete Voucher (`Alt+D`)**:
      - On unsaved blank/draft: prompts discard/reset.
      - On saved voucher: requires confirmation modal; calls **`DELETE /api/v1/companies/{cid}/vouchers/{id}`** with `If-Match` + `Idempotency-Key`.
      - Server policy: allows deleting `DRAFT`, `OPTIONAL`, `MEMORANDUM`, and `REVERSING_JOURNAL` vouchers (zero `mc_entry` rows), appends `DELETE` MCA Edit Log version, and records/releases unused voucher number under `AUTOMATIC_RETAIN_NUMBERS`; blocks deleting `POSTED` vouchers with `409 Conflict` when `mca_edit_log_enforced = true` (guiding user to `Alt+X` Cancel instead).
  12. **Unused Voucher Numbers (`Ctrl+Alt+U`)**:
      - Calls `GET /api/v1/companies/{cid}/vouchers/unused-numbers?voucherTypeId=...` and renders human-readable unused numbers (`number`, `period`, `reason` — NEVER `"[object Object]"`!) allowing insertion/reuse on manual-override or retain-numbers series.

---

## `WF-VCH-013` — `FOUR_EYES` vs `SINGLE_STEP` Voucher Approval Queue

- **Evidence**: `V002:708-799`, `VoucherController.java:194-240`, `VoucherService.java:910-1210, 1714-1778, 2080-2130`, `approval-queue.component.ts`, `ReportsWorkbenchPanel.java:247-252, 432-449, 920-932`.
- **Canonical Server Lifecycle State Machine**:
  - `SINGLE_STEP` voucher type: `POST` action creates & posts directly (`status = 'POSTED'`); `SAVE_DRAFT` creates `status = 'DRAFT'` -> maker or accountant can `POST` directly (`POST /vouchers/{id}/post`).
  - `FOUR_EYES` voucher type (for `posting_nature = 'NORMAL'`):
    1. Maker submits (`SAVE_DRAFT` or `POST`) -> persisted as **`status = 'DRAFT'`** with `approval_policy = 'FOUR_EYES'` and `created_by = maker_user_id`.
    2. Distinct Checker (`current_user_id != created_by`, with `voucher.approve` permission) reviews in **Approval Queue**:
       - **Approve (`POST /vouchers/{id}/approve` with `postImmediately = false`)**: transitions `DRAFT -> APPROVED` (`approved_by = checker_user_id`, `approved_at = NOW()`). Appears in `Approved (Ready to Post)` tab/filter.
       - **Approve & Post (`POST /vouchers/{id}/approve` with `postImmediately = true`)**: atomically transitions `DRAFT -> POSTED` (`approved_by = checker_user_id`, `posted_by = checker_user_id`), generates `mc_entry` + stock + bill + tax allocations!
       - **Reject (`POST /vouchers/{id}/reject` with mandatory `reason`)**: transitions/flags voucher as rejected (`rejection_reason`, `rejected_by`, `rejected_at`) or returns to maker with `REJECT` MCA Edit Log & `MC-AUDIT-2` event so maker can amend and resubmit.
    3. Posting an `APPROVED` voucher (`POST /vouchers/{id}/post`): transitions `APPROVED -> POSTED`.
    4. **Segregation of Duties (SoD) Gate**: UI disables Approve/Reject for rows where `item.createdBy === currentUser.userId` with explicit `"Maker = You (Blocked)"` badge; Server strictly enforces `approved_by <> created_by` in both Java and PostgreSQL CHECK constraint `chk_mc_journal_four_eyes` (`403 MC-ACC-FOUR-EYES-VIOLATION`).
    5. **Non-Normal Vouchers under `FOUR_EYES`**: `OPTIONAL`, `MEMORANDUM`, and `REVERSING_JOURNAL` vouchers do NOT post to GL and must NOT violate `chk_mc_journal_four_eyes` when saved/activated.
- **Approval Queue UI Contract (Web & Swing)**:
  - Lists **individual vouchers** (NEVER collapsed into 1 summary row!) with columns: `Date`, `Vch Type & No.`, `Particulars / Narration`, `Policy` (`FOUR_EYES`/`SINGLE_STEP`), `Status` (`DRAFT` Pending Approval / `APPROVED` Ready to Post / `REJECTED`), `Maker`, `Amount (₹)`, and inline Actions.
  - Tabs/Filters: `All Unposted`, `Pending Approval` (`status = 'DRAFT' AND approvalPolicy = 'FOUR_EYES'`), `Approved — Ready to Post` (`status = 'APPROVED'`), `My Drafts` (`status = 'DRAFT' AND approvalPolicy = 'SINGLE_STEP'`).
  - Actions on highlighted row: `Enter` Open/Inspect in Voucher Entry, `Ctrl+A` Approve / Approve & Post (with Remarks + `Post Immediately` toggle), `Alt+R` / Reject button (with mandatory Rejection Reason), `Post` button for `APPROVED` or `SINGLE_STEP` `DRAFT` rows, `Alt+Q` Edit Log.
- **API / Contract**:
  - `GET /api/v1/companies/{cid}/vouchers` MUST include `createdBy`, `createdByName`, `approvedBy`, `postedBy`, `approvalPolicy`, `isPostDated`, `rejectionReason` on `VoucherSummaryDto`.
  - `POST /api/v1/companies/{cid}/vouchers/{id}/approve` (`{ postImmediately, remarks }`, `If-Match`, `Idempotency-Key`).
  - `POST /api/v1/companies/{cid}/vouchers/{id}/reject` (`{ reason }`, `If-Match`, `Idempotency-Key`).
  - `POST /api/v1/companies/{cid}/vouchers/{id}/post` (`If-Match`, `Idempotency-Key`).

---

## `WF-VCH-014` — Day Book (`K`) & Voucher Registers

- **Evidence**: `DOC-59 §2.5, §3.1`, `TPB-005`, `07b_daybook_all_dates.json`, `S5_cancel_v3_daybook.json`, `day-book.component.ts`, `MoneyCraftDesktopFrame.java:4101-4107, 5987-6065`, `ReportsWorkbenchPanel.java:645-654, 899-914`.
- **Entry Paths**:
  - Gateway -> `K` (**Day Book**), or `Alt+G` -> `Day Book`, or `D -> A -> [Sales/Purchase/Journal/Contra/Payment/Receipt/Debit Note/Credit Note] Register`.
- **Canonical Deterministic Sort Order**:
  - `(voucher_date ASC, voucher_type.name ASC, voucher_number ASC)` (tie-broken by `id ASC`) across both auto-numbered and manual-numbered vouchers.
- **Grid Columns & Totals**:
  - `Date` | `Particulars` (primary counterparty / ledger + optional expanded `lineBreakups` & `narration`) | `Vch Type` | `Vch No.` | `Status / Flags` (`POSTED`, `DRAFT`, `APPROVED`, `OPTIONAL`, `POST-DATED`, `CANCELLED`) | `Debit Amount (₹)` | `Credit Amount (₹)`.
  - **Sticky Footer Totals**: Sums **only visible, active normal vouchers** — strictly **EXCLUDES** hidden rows (`Alt+R`), `CANCELLED`, `OPTIONAL`, `MEMORANDUM`, `REVERSING_JOURNAL`, and unmatured `POST-DATED` vouchers (`₹ 0.00` impact rule).
- **Mandatory Interactive Register Operations (Web & Swing)**:
  1. **`Enter`**: Opens highlighted voucher in Voucher Entry (`Alter` mode, fully hydrated with `versionNo`/`ETag`).
  2. **`Alt+A` (Add Voucher)**: Opens blank Voucher Entry pre-seeded with the highlighted row's `voucherDate` and `voucherTypeId`.
  3. **`Alt+2` (Duplicate Voucher)**: Clones the highlighted voucher's complete payload (lines, inventory lines, sub-allocations, GST details, narration) into a **new unsaved draft** assigned the **next sequential voucher number** (`sourceVoucherId` cleared).
  4. **`Alt+I` (Insert Voucher)**: Opens blank Voucher Entry pre-seeded with highlighted row's `voucherDate`, `voucherTypeId`, and explicit `insertBeforeVoucherId` / insertion indicator (under `AUTOMATIC_RETAIN_NUMBERS` / manual series, allows slotting before the highlighted voucher).
  5. **`Alt+X` (Cancel Voucher)**: Opens confirmation modal; calls `POST /vouchers/{id}/cancel` with `If-Match` + `Idempotency-Key`; retains voucher number, sets amounts to `₹ 0.00`, marks `(Cancelled)`, updates totals, appends Edit Log.
  6. **`Alt+D` (Delete Voucher)**: Opens confirmation modal; calls `DELETE /vouchers/{id}` with `If-Match` + `Idempotency-Key` on eligible vouchers (`DRAFT`/`OPTIONAL`/`MEMORANDUM` or when MCA Edit Log permits); blocks `POSTED` deletion with clear `409` message guiding to `Alt+X` Cancel.
  7. **`Space` / `Ctrl+Space` (Select / Select All Rows)**: Toggles persistent visual row selection (checkbox + highlighted band + `"N selected"` counter). Batch actions (`Alt+R` Hide, Print, Delete/Cancel where applicable) operate on **all selected rows** when `selectedCount > 0`, falling back to the single focused row otherwise.
  8. **`Alt+R` (Remove / Hide Line), `Alt+U` (Restore Last Hidden Line), `Ctrl+U` (Restore All Hidden Lines)**: Purely in-memory view filter (ZERO DB mutation!); immediately hides focused/selected row(s) and recalculates visible footer totals; `Alt+U` restores LIFO; `Ctrl+U` restores all.
  9. **`Alt+F1` / `Alt+F5` (Detailed / Condensed Toggle)**: Toggles multi-line `lineBreakups` + `narration` visibility across the entire Day Book / Register.
  10. **`Shift+Enter` (Explode Single Row)**: Toggles inline `lineBreakups` + `narration` expansion for the **single focused row ONLY** (WITHOUT flipping global `detailedMode` on all other rows!).
  11. **Period & Filter Controls**: `F2` Change Date, `Alt+F2` Change Period, `F4` Filter by Voucher Type, `Ctrl+B` Basis of Values (Include Optional / Post-Dated / Cancelled / Status filter), `Alt+Q` / `Ctrl+O` Edit Log for the **highlighted** Day Book row.
  12. **Voucher Registers (`BOOK:*_REGISTER`)**: Must render individual monthly summary -> voucher register rows (drillable via `Enter` into Voucher Alter), NEVER collapsing the entire register into 1 static summary row.
