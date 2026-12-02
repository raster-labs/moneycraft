# MoneyCraft 1.0.0 / 1.1.0 — Wave 4 Clean-Room Workflow & Oracle Specification (`WORKFLOW_SPEC.md`)

> **Wave**: Wave 4 — Inventory Supply Chain (O2C & P2P), BOM Manufacturing, Physical Stock, Inventory Books & Statements (`S`, `D -> I`, `D -> E`), and Stock Valuation Oracles (`WF-INV-*`, `ORACLE-INV-*`)
> **Status**: Clean-Room Extracted Baseline Spec (Read-Only Reference Evidence + Live Target Code Audit)
> **Authorized Evidence Consulted**:
> - [INDEX.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/windows_lab_oracles/INDEX.md) (Golden Vector B & 127 SHA-256 Live TallyPrime 1.1.7.2 Oracles)
> - [vector_b_before_backdate_stock_summary.json](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/windows_lab_oracles/synthetic/golden_vectors/vector_b_before_backdate_stock_summary.json) & [vector_b_after_backdate_stock_summary.json](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/windows_lab_oracles/synthetic/golden_vectors/vector_b_after_backdate_stock_summary.json)
> - [vector_b_before_backdate_pnl.xml](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/windows_lab_oracles/synthetic/golden_vectors/vector_b_before_backdate_pnl.xml) & [vector_b_after_backdate_pnl.xml](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/windows_lab_oracles/synthetic/golden_vectors/vector_b_after_backdate_pnl.xml)
> - [synthetic_summary_oracle.json](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/windows_lab_oracles/synthetic/synthetic_summary_oracle.json)
> - [59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md) (`DOC-59`)
> - [TALLY_PARITY_BENCHMARK.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/TALLY_PARITY_BENCHMARK.md) (`TPB-001..006`)
> - Reference Manuals (`03_inventory_management/` & `02_core_accounting_and_ux/`): [inventory__inventory-tally.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/reference_manuals/markdown/03_inventory_management/inventory__inventory-tally.md), [inventory__inventory-vouchers.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/reference_manuals/markdown/03_inventory_management/inventory__inventory-vouchers.md), [inventory__godown-location.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/reference_manuals/markdown/03_inventory_management/inventory__godown-location.md), [inventory__batches-in-tallyprime.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/reference_manuals/markdown/03_inventory_management/inventory__batches-in-tallyprime.md), [manufacturing.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/reference_manuals/markdown/03_inventory_management/manufacturing.md), [manufacturing-journal.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/reference_manuals/markdown/03_inventory_management/manufacturing-journal.md), [stock-valuation-methods-tallyprime.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/reference_manuals/markdown/03_inventory_management/stock-valuation-methods-tallyprime.md), [market-valuation-methods.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/reference_manuals/markdown/03_inventory_management/market-valuation-methods.md), [sales-order-outstandings.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/reference_manuals/markdown/02_core_accounting_and_ux/sales-order-outstandings.md), [sales-process-tally__sales-process-tally.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/reference_manuals/markdown/02_core_accounting_and_ux/sales-process-tally__sales-process-tally.md), [track-purchases.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/reference_manuals/markdown/02_core_accounting_and_ux/track-purchases.md)

---

## Global Wave 4 Invariants (Apply Across All `WF-INV-*` & `ORACLE-INV-*`)

1. **Exact Fixed-Point Monetary & Quantity Arithmetic (`MCJ1-DATA-01`)**:
   - **PostgreSQL 18**: Unconstrained `numeric` with `CHECK (val >= 0 AND val < 1000000000000000000 AND val = trunc(val, 6))` on quantities/rates/amounts; `unit_cost_high_prec` persisted up to `scale = 18`.
   - **Java 25 (`server/` & `desktop/`)**: `BigDecimal` exclusively with `MathContext.DECIMAL128` (`scale >= 10`) on all intermediate unit-cost averages, BOM scaling ratios, and layer proportional slices; round `HALF_UP` to `company.currency_scale` (`2` for INR) **only once** at final closing value (`11 * (2390 / 23) = ₹ 1,143.04`, never `11 * 103.91 = ₹ 1,143.01`). Zero `float`/`double`.
   - **Angular 22 (`ui/`)**: String-encoded wire decimals (`"1340.00"`) and `ExactDecimal` `bigint` scaled math; zero JS `number` arithmetic on qty/rate/value/GP%.
2. **Shared-Backend Single-Source-of-Truth**:
   - Both Angular 22 Web (`ui/`) and Java 25 Swing (`desktop/`) MUST consume the exact same `/api/v1/companies/{cid}/...` endpoints. Neither client may fork stock valuation, order fulfillment math, BOM cost explosion, or physical stock delta calculations locally.
3. **Chronological & Same-Day Valuation Ordering Law**:
   - All active stock valuation recomputations filter strictly on `j.status = 'POSTED' AND j.posting_nature = 'NORMAL' AND j.is_post_dated = false AND vt.moves_inventory = true` (unless `includeOptional = true` is explicitly requested via `Ctrl+B` Basis of Values).
   - Within the same `effective_date`, **Inward receipts/manufacturing/opening layers MUST be ordered before same-day Outward dispatches** (`CASE WHEN ia.movement_direction = 'INWARD' THEN 0 ELSE 1 END`) before tie-breaking on `post_seq`/`voucher_seq_no`/`line_no`, preventing artificial intra-day negative stock spikes.
4. **No Double-Counting on Tracking Notes**:
   - When a `DELIVERY_NOTE` (O2C) or `RECEIPT_NOTE` (P2P) moves physical stock under `tracking_no = T`, a subsequent `SALES` or `PURCHASE` invoice referencing the same `(stock_item_id, tracking_no = T)` MUST NOT move physical stock a second time, while **updating valuation cost** (for P2P `RECEIPT_NOTE -> PURCHASE`) to the final billed invoice amount (`₹ 0.00` variance).
5. **Godown Storage Integrity (`allow_storage_of_materials`)**:
   - Parent/organizational godowns configured with `allow_storage_of_materials = false` (`manual:inventory__godown-location.md`) MUST be rejected (`422 MC-INV-GODOWN-STORAGE-DISALLOWED`) on inventory movements and filtered out of voucher godown pickers across Web and Swing.
6. **Non-Posting & Cancellation Neutrality**:
   - `DRAFT`, `OPTIONAL`, `POST_DATED`, `MEMORANDUM`, `REVERSING_JOURNAL`, and `CANCELLED` vouchers MUST produce `0` stock quantity impact, `₹ 0.00` valuation impact, and `0` order-fulfillment mutation. Altering or cancelling a posted voucher dynamically reverses prior batch/order effects and rebuilds `mc_stock_cost_layer` atomically in the same PostgreSQL transaction.

---

## `WF-INV-001` — Order-to-Cash (O2C) End-to-End Linkage & Resolution

- **Evidence**: `[manual:sales-process-tally__sales-process-tally.md] [observed]`, `[manual:sales-order-outstandings.md] [observed]`, `[doc59:§2.3,§3.2] [observed]`, `[server:V005:818-874, InventoryVoucherBridgeService.java:545-577, 1391-1575, ValuationService.java:646-851] [observed]`.
- **Preconditions**: Active company with `F11: Maintain Inventory = Yes`, `Enable Sales/Purchase Order Processing` (implicit when `maintainInventory = true`), customer ledger under `Sundry Debtors`, active stock item(s), and active storage godown(s).
- **Canonical O2C Document Chain**:
  `Sales Order (Ctrl+F8)` -> `Delivery Note (Alt+F8)` -> `Sales Invoice (F8)` -> `Credit Note (Alt+F6)` / `Rejections In (Ctrl+F6)`
- **Field-by-Field Keyboard Flow**:
  1. **Step 1 — Sales Order (`Ctrl+F8`, `SALES_ORDER`)**:
     - Header: `Date [F2]` -> `Voucher No.` -> `Party A/c Name` (`Sundry Debtors`) -> `Order No.` (defaults to voucher number, editable per header/line) -> `Sales Ledger`.
     - Line Grid: `Name of Item` -> `Due On` date (defaults to voucher date, editable per line -> persisted in `mc_order_line_fulfillment.due_on_date`) -> `Godown` -> `Quantity` -> `Rate` -> `per` (skipped if no alternate UOM) -> `Disc %` / `Disc Amt` -> `Amount`.
     - Post (`Ctrl+A`): Persists `posting_nature = 'NORMAL'`, `status = 'POSTED'`, `₹ 0.00` GL (`posts_accounting_entries = false`), `0` physical stock movement (`moves_inventory = false`), and inserts `OPEN` rows into `mc_order_line_fulfillment` with `ordered_qty = baseActualQty`, `due_on_date`.
  2. **Step 2 — Delivery Note (`Alt+F8`, `DELIVERY_NOTE`)**:
     - Header: `Date [F2]` -> `Party A/c Name` -> triggers/enables **Link Open Order** (`GET /orders/open?orderType=SALES_ORDER&partyLedgerId=...`) keyboard-navigable picker (`ArrowUp/Down`, `Space` multi-select, `Enter` apply).
     - Line Grid: Imports `stockItemId`, `orderRefNo`, pending qty, rate, discount; operator sets `Tracking No.` (defaults to Delivery Note voucher number or user-supplied challan ref) and Godown/Batch split (`OUTWARD`).
     - Post (`Ctrl+A`): Deducts physical stock from selected godown/batch, creates outward movement in valuation, increments `mc_order_line_fulfillment.delivered_received_qty` (scoped strictly to matching `company_id`, `party_ledger_id`, `SALES_ORDER` category, `stock_item_id`, `order_ref_no`), stores `tracking_no`, transitions status `OPEN -> PARTIAL` (or remains `PARTIAL` until billed!).
     - **Standalone Delivery Note (without prior Sales Order)**: Persists `tracking_no` on `mc_inventory_allocation`; appears under **Sales Bills Pending -> Goods Delivered but Bills Not Made** and in `GET /orders/open?orderType=SALES_ORDER` until 100% billed (handling partial billing accurately: e.g., 100 delivered − 40 invoiced − 10 rejected in = 50 still pending invoice!).
  3. **Step 3 — Sales Invoice (`F8`, `SALES`)**:
     - Header: `Date [F2]` -> `Party A/c Name` -> opens **Link Open Order / Pending Delivery Tracking** picker showing both open Sales Orders AND unbilled Delivery Notes (`tracking_no` + remaining unbilled qty).
     - Line Grid: Selecting a linked Delivery Note populates `orderRefNo`, `trackingNo`, remaining unbilled qty, rate, discount, and GST slabs.
     - Post (`Ctrl+A`): Posts balanced GL entries (`Party Dr`, `Sales Cr`, `CGST/SGST/IGST Cr`) + Bill-Wise `NEW_REF`; **skips duplicate physical stock deduction** for quantities already moved by linked `DELIVERY_NOTE` `tracking_no` (while deducting physical stock for any direct non-tracked or excess qty); increments `mc_order_line_fulfillment.billed_qty`; transitions order to `FULFILLED` once `netDelivered + preclosed >= ordered` AND `billed + preclosed >= ordered`.
  4. **Step 4 — Pre-Invoice Customer Rejection (`Ctrl+F6`, `REJECTIONS_IN`)**:
     - Links to `Party A/c Name` + `Tracking No.` (from `Delivery Note`) and optional `Order No.`.
     - Post (`Ctrl+A`): Moves stock `INWARD` back into godown/batch (zero GL), increments `mc_order_line_fulfillment.rejected_qty` (re-opening pending delivery quantity `ordered - (delivered - rejected) - preclosed`), and reduces pending unbilled quantity on standalone Delivery Notes!
  5. **Step 5 — Post-Invoice Sales Return (`Alt+F6`, `CREDIT_NOTE`)**:
     - Posts GL reversal (`Sales Cr->Dr`, `Tax Cr->Dr`, `Party Dr->Cr`) and moves returned stock `INWARD` (valued at current weighted cost without fabricating arbitrary revenue-rate cost layers). Only adjusts linked order `billed_qty` when explicitly linked to an `orderRefNo` requesting replacement.
  6. **Step 6 — Pre-Close Open Sales Order (`Alt+W`)**:
     - From **Sales Order Outstandings** (`D -> I -> O`), **Day Book**, or **Delivery Note**: user presses `Alt+W` (`Pre-Close Order`), enters `precloseQty` (default = remaining pending qty, `> 0` and `<= pendingQty`), mandatory `reason`, and `precloseDate`.
     - Server endpoint `POST /api/v1/companies/{cid}/orders/{orderAllocationId}/preclose` (`Idempotency-Key`, `If-Match` / transactional lock `FOR UPDATE`): increments `preclosed_qty`, stores `preclose_reason`, transitions `status = 'PRECLOSED'` when `netDelivered + preclosed >= ordered && billed + preclosed >= ordered` (or `preclosed >= pending`), and writes `MC-AUDIT-2` + MCA Edit Log event.
- **Validation & Negative Paths**:
  - **Over-Fulfillment Guard**: Delivering or billing more than remaining `pendingQty` on a linked `orderRefNo` returns `422 MC-INV-ORDER-OVER-FULFILLMENT` unless explicit `allowOverFulfillment = true` override is confirmed by the user.
  - **Cross-Category / Cross-Party Guard**: A `SALES` or `DELIVERY_NOTE` referencing `orderRefNo = "1"` MUST NEVER match or mutate a `PURCHASE_ORDER` `"1"` or a different party's order.
  - **Pre-Close Over-Quantity Guard**: `precloseQty <= 0` or `precloseQty > remainingPendingQty` returns `422 MC-INV-PRECLOSE-QTY-INVALID`; blank `reason` returns `422 MC-INV-PRECLOSE-REASON-REQUIRED`.
- **Expected Outputs**:
  - `GET /orders/open` accurately reflects `orderedQty`, `deliveredReceivedQty`, `billedQty`, `rejectedQty`, `preclosedQty`, `pendingDeliverQty`, `pendingBillQty`, `pendingQty`, `trackingNo`, `dueDate`, `overdueDays`, `status`.
  - `GET /reports/bills-pending?side=SALES` lists (a) *Goods Delivered but Bills Not Made* (`DELIVERY_NOTE` net qty > `SALES` billed qty) and (b) *Bills Made but Goods Not Delivered* (`SALES` billed qty without `DELIVERY_NOTE` when goods pending).

---

## `WF-INV-002` — Procure-to-Pay (P2P) End-to-End Linkage & Inward Cost-Layer Reduction

- **Evidence**: `[manual:track-purchases.md] [observed]`, `[oracle:synthetic/golden_vectors/] [observed]`, `[doc59:§2.3,§3.2] [observed]`, `[server:InventoryVoucherBridgeService.java:454-465, 1577-1650, ValuationService.java:1459-1536, 1728-1775] [observed]`.
- **Preconditions**: Active company with `Maintain Inventory = Yes`, supplier ledger under `Sundry Creditors`, active stock item(s).
- **Canonical P2P Document Chain**:
  `Purchase Order (Ctrl+F9)` -> `Receipt Note (Alt+F9)` -> `Purchase Invoice (F9)` -> `Debit Note (Alt+F5)` / `Rejections Out (Ctrl+F5)`
- **Field-by-Field Keyboard Flow**:
  1. **Step 1 — Purchase Order (`Ctrl+F9`, `PURCHASE_ORDER`)**:
     - Header: `Date [F2]` -> `Party A/c Name` (`Sundry Creditors`) -> `Order No.` -> `Purchase Ledger`.
     - Line Grid: `Name of Item` -> `Due On` date -> `Godown` -> `Quantity` -> `Rate` -> `Disc %`/`Disc Amt` -> `Amount`.
     - Post (`Ctrl+A`): Inserts `OPEN` rows into `mc_order_line_fulfillment` (`PURCHASE_ORDER`), `₹ 0.00` GL, `0` physical stock.
  2. **Step 2 — Receipt Note / GRN (`Alt+F9`, `RECEIPT_NOTE`)**:
     - Link Open Purchase Order (`GET /orders/open?orderType=PURCHASE_ORDER&partyLedgerId=...`), assign `Tracking No.` (GRN / Challan Ref), allocate destination Godown & Batch (with Mfg/Expiry dates).
     - Post (`Ctrl+A`): Adds physical stock `INWARD` at provisional GRN rate, updates `delivered_received_qty` & `tracking_no` on linked `PURCHASE_ORDER`, appears in **Purchase Bills Pending -> Goods Received but Bills Not Received**.
  3. **Step 3 — Purchase Invoice (`F9`, `PURCHASE`)**:
     - Enter `Supplier Invoice No.` & `Date`, select `Party A/c Name`, link open `Purchase Order` or unbilled `Receipt Note` (`trackingNo`).
     - Post (`Ctrl+A`): Posts balanced GL (`Purchase Dr`, `Input CGST/SGST/IGST Dr`, `Party Cr`) + Bill-Wise `NEW_REF`; **does NOT double-count physical stock** already received on linked `RECEIPT_NOTE` `tracking_no`; **re-values that `RECEIPT_NOTE` inward cost layer to the exact final billed Purchase amount** (`ValuationService.buildEffectiveMovements`) proportionally across partial/multi-invoice billing!
  4. **Step 4 — Pre-Invoice Supplier Rejection (`Ctrl+F5`, `REJECTIONS_OUT`)**:
     - Links to `Party A/c Name` + `Tracking No.` (from `Receipt Note`) and optional `Order No.`.
     - Post (`Ctrl+A`): Moves stock `OUTWARD`, increments `mc_order_line_fulfillment.rejected_qty`, reduces unbilled `RECEIPT_NOTE` balance, and **reduces the matching `RECEIPT_NOTE` inward cost layer directly** (matching on `tracking_no` -> `linkedInwardAllocationId` -> `party + rate`).
  5. **Step 5 — Purchase Return Debit Note (`Alt+F5`, `DEBIT_NOTE`)**:
     - Header: `Party A/c Name` (`Sundry Creditors`), `Supplier Invoice No.` (original purchase bill reference) or explicit `linkedInwardAllocationId` picker from party's prior Purchase/Receipt Note inward allocations!
     - Line Grid: `Name of Item`, returned `Quantity`, original purchase `Rate`, `Amount`.
     - Post (`Ctrl+A`): Posts balanced GL (`Party Dr`, `Purchase Return Cr`, `Input CGST/SGST/IGST Cr` — reversing ITC), moves stock `OUTWARD`, and **directly reduces the linked inward cost layer** (`10 -> 8 @ 130.00`) in FIFO/LIFO/AVG_COST valuation rather than consuming oldest FIFO layers (`ORACLE-INV-001`!).
  6. **Step 6 — Pre-Close Open Purchase Order (`Alt+W`)**:
     - Same audited `POST /orders/{orderAllocationId}/preclose` workflow from Purchase Order Outstandings (`D -> I -> U`), Day Book, or Receipt Note.
- **Expected Outputs**:
  - `GET /reports/bills-pending?side=PURCHASE` lists (a) *Goods Received but Bills Not Received* and (b) *Bills Received but Goods Not Received*.
  - Golden Vector B Debit Note `-2 @ 130.00` reduces the `2025-05-02 10 @ 130.00` inward layer to `8 @ 130.00` identically on `FIFO` (`₹ 1,340.00`) and `AVG_COST` (`₹ 1,143.04`).

---

## `WF-INV-003` — Inter-Godown Stock Transfer (`Alt+F7`, `STOCK_JOURNAL`)

- **Evidence**: `[manual:inventory__inventory-vouchers.md:12-28] [observed]`, `[manual:inventory__godown-location.md:30-40] [observed]`, `[doc59:§3.2] [observed]`, `[server:InventoryVoucherBridgeService.java, ValuationService.java:1747-1784] [observed]`.
- **Preconditions**: Active company with `Maintain Inventory = Yes`, at least two storage-enabled godowns (`allow_storage_of_materials = true`).
- **Navigation Entry**: `V` -> `Alt+F7` (Stock Journal, default mode `STOCK_JOURNAL`).
- **Field-by-Field Keyboard Flow**:
  1. Header: `Date [F2]` -> `Voucher No.` -> Mode badge `STOCK_JOURNAL` (`Ctrl+H` toggles to `MANUFACTURING_JOURNAL`).
  2. **Left Pane — Source (Consumption — `OUTWARD`)**: `Name of Item` -> `Godown` (filtered strictly to `allow_storage_of_materials = true`) -> `Batch` (if batch-tracked; expired batches blocked unless overridden) -> `Qty` -> `Rate` (defaults to current valuation cost rate of item/godown) -> `Amount`.
  3. **Right Pane — Destination (Production — `INWARD`)**: `Name of Item` -> `Godown` (different storage godown) -> `Batch` -> `Qty` -> `Rate` -> `Amount`.
  4. Optional **Additional Transfer Expenses** (freight, loading, handling): added to Destination landed rate/value when incurred on transfer (`manual:inventory__inventory-vouchers.md:22-28`).
  5. Running Balance Footer: Displays `Source Total Qty & Value` vs `Destination Total Qty & Value` + `Variance` (highlighting if inter-godown same-item transfer quantities differ without explicit wastage/scrap narration).
  6. Accept (`Ctrl+A`): Persists `persisted_view = 'STOCK_JOURNAL'`, `posts_accounting_entries = false` (`₹ 0.00` GL), `moves_inventory = true`; deducts Source godown/batch closing qty, adds Destination godown/batch closing qty, and preserves company-level cost layers (while capitalizing any explicit transfer additional cost into destination godown cost!).
- **Validation & Negative Paths**:
  - Selecting a godown with `allow_storage_of_materials = false` returns `422 MC-INV-GODOWN-STORAGE-DISALLOWED`.
  - Posting with zero lines returns `422 MC-INV-LINES-REQUIRED`.
  - Re-opening a saved `STOCK_JOURNAL` voucher hydrates `persistedView = 'STOCK_JOURNAL'` cleanly into the two-pane Transfer canvas.

---

## `WF-INV-004` — Multi-BOM Manufacturing Journal (`Alt+F7 -> Ctrl+H`, `MANUFACTURING_JOURNAL`)

- **Evidence**: `[manual:manufacturing-journal.md] [observed]`, `[manual:manufacturing.md] [observed]`, `[doc59:§3.2] [observed]`, `[server:V005:616-703, ValuationService.java:853-1070] [observed]`.
- **Preconditions**: Finished Stock Item with one or more active BOMs (`mc_bom` + `mc_bom_component` with `RAW_MATERIAL`, optional `CO_PRODUCT`/`BY_PRODUCT`/`SCRAP`, optional `additional_cost_rules`).
- **Navigation Entry**: `V` -> `Alt+F7` (Stock Journal) -> `Ctrl+H` / `Alt+H` -> `Use for Manufacturing Journal` (`MANUFACTURING_JOURNAL`), OR selecting a custom Voucher Type configured with `Use as a Manufacturing Journal = Yes`.
- **Field-by-Field Keyboard Flow**:
  1. **Manufacturing Header**:
     - `Name of Product` (Finished Stock Item combobox, `Alt+C` inline create) -> auto-loads active BOMs for that item.
     - `Name of BoM` (dropdown of item's BOMs; optional — manual entry without BOM also supported).
     - `Target Godown` (storage-enabled godown for finished good receipt).
     - `Quantity to Manufacture` (exact decimal `> 0`; pressing `Enter` or clicking `Expand BOM Preview` invokes `POST /api/v1/companies/{cid}/vouchers/manufacturing-preview`).
  2. **Server Preview & Auto-Explosion (`POST /vouchers/manufacturing-preview`)**:
     - Scales every `RAW_MATERIAL` component by `comp.quantity * finishedQty / bom.unitOfManufacture` (scale 6 `HALF_UP`), valuing each component via its live `costing_method` (`FIFO`, `AVG_COST`, etc.) as of `voucherDate`.
     - Computes **Additional Manufacturing Costs** (wages, factory power, overheads) from request `additionalCosts` overrides or `bom.additional_cost_rules` (`PERCENTAGE` of component total cost, or `FIXED_AMOUNT` scaled by `finishedQty / unitOfManufacture`), returning **itemized additional cost lines** (`ledgerId`, `ledgerName`, `description`, `calculationBasis`, `rateOrAmount`, `computedAmount`) + `additionalCostTotal`.
     - Computes **Co-Products / By-Products / Scrap** (`CO_PRODUCT`, `BY_PRODUCT`, `SCRAP` components): validates `SUM(costAllocationPct) <= 100`, computes each output's scaled qty, allocated value `grossPool * costAllocationPct / 100`, and unit rate `allocatedValue / outQty`, summing `scrapDeductionTotal`.
     - Computes exact **Effective Primary Cost** `finishedTotalCost = grossPool - scrapDeductionTotal` and **Effective Unit Rate** `effectiveUnitRate = finishedTotalCost / finishedQty` (`BigDecimal`, `HALF_UP` to `currency_scale`).
  3. **Interactive Review & Override**:
     - **Left Pane (`Components / Consumption — OUTWARD`)**: Pre-populated from `resp.components`; operator can edit quantities, rates, godowns, or batch allocations (`Godown/Batch` modal), or add/remove rows.
     - **Right Pane (`Finished Good + Co-Products / By-Products / Scrap — INWARD`)**:
       - Primary Finished Good row (`finishedQty`, `effectiveUnitRate`, `finishedTotalCost`, target godown/batch).
       - Co-Product / By-Product / Scrap rows pre-populated from `resp.coProductsAndScrap` (`componentType`, `godownId`, `costAllocationPct`, `qty`, `rate`, `amount`) — editable by operator!
     - **Additional Cost of Manufacturing Section**: Editable list of Expense Ledger + Calculation Basis (`%` / `Fixed`) + Value -> live re-preview via `/vouchers/manufacturing-preview` updating `Effective Cost` and `Effective Rate of Primary Item`!
  4. **Accept (`Ctrl+A`)**:
     - Persists `persisted_view = 'MANUFACTURING_JOURNAL'` (and `bom_id` + `manufacturing_additional_costs` metadata on `mc_journal`), posts `OUTWARD` consumption lines + `INWARD` finished good + `INWARD` co-product/by-product/scrap lines, creates exact cost layers on the Finished Good and Co-Products/Scrap at their exact allocated production values!
     - Re-opening for Alteration restores `MANUFACTURING_JOURNAL` mode with BOM header, components, co-products/scrap, and additional costs intact.
- **Validation & Negative Paths**:
  - `SUM(coProduct/byProduct/scrap costAllocationPct) > 100` -> `422 MC-INV-BOM-ALLOCATION-EXCEEDS-100`.
  - `finishedQty <= 0` -> `422 MC-INV-QTY-REQUIRED`.
  - Inactive/missing BOM or component item -> `404`/`422`.

---

## `WF-INV-005` — Physical Stock Verification (`Ctrl+F7`, `PHYSICAL_STOCK`)

- **Evidence**: `[manual:inventory__inventory-vouchers.md:29-34] [observed]`, `[doc59:§3.2] [observed]`, `[server:V005:706-751, InventoryVoucherBridgeService.java:40-49, 537-542] [observed]`.
- **Preconditions**: Active company with `Maintain Inventory = Yes`, one or more stock items with existing book balances (including zero or negative book stock).
- **Navigation Entry**: `V` -> `Ctrl+F7` (`Physical Stock`) or `F10` -> `Physical Stock`.
- **Core Accounting & Inventory Law (CRITICAL)**:
  - In TallyPrime 7.2, the quantity entered on a **Physical Stock** voucher is the **ACTUAL PHYSICALLY COUNTED STOCK ON THE SHELF** as of `voucher_date` for that `(stock_item_id, godown_id, batch_name)` — **NEVER a raw additive inward delta!**
  - **Variance Computation**:
    - `bookQtyBefore` = computed book stock balance for `(stock_item_id, godown_id, batch_name)` immediately prior to this Physical Stock voucher on `voucher_date`.
    - `physicalCountedQty` = operator-entered actual shelf count (`>= 0`, **including `0`** when entire stock is lost/damaged!).
    - `varianceQty = physicalCountedQty - bookQtyBefore`:
      - If `varianceQty > 0` (**Surplus**): effective stock adjustment is **`INWARD`** of `varianceQty` valued at the item's current valuation unit cost (or `standardCost`/`openingRate` if book stock was 0, never distorting average cost with `₹ 0.00` unless item is `AT_ZERO_COST`).
      - If `varianceQty < 0` (**Shortage**): effective stock adjustment is **`OUTWARD`** of `abs(varianceQty)` consuming cost layers per item costing method (`FIFO`/`LIFO`/`AVG_COST`)!
      - If `varianceQty == 0` (**Verified / Exact Match**): `0` physical delta (recorded as audit verification marker in Physical Stock Register!).
  - **Chronological Back-Dated Stability**: If an earlier Purchase/Sale is later inserted/altered *before* the Physical Stock date, `ValuationService` recomputes `bookQtyBefore` dynamically at the Physical Stock date and resets closing balance on that date to `physicalCountedQty` (`variance = physicalCountedQty - recomputedBookQtyBefore`)!
- **Field-by-Field Keyboard Flow**:
  1. Header: `Date [F2]` -> `Voucher No.` -> Banner: *Physical Stock Verification — Enter Actual Counted Balance (Auto-Computes Surplus/Shortage)*.
  2. Grid Columns (NO commercial Rate/Discount/GST columns!):
     `Name of Item` | `Godown` | `Batch / Lot` | `Book Stock (System)` *(read-only, auto-fetched via live preview)* | `Physical Count (Actual)` *(editable, `>= 0`)* | `Variance (+/-)` *(computed: `+Surplus` jade / `−Shortage` danger / `0 Match` slate)* | `Est. Variance Value (₹)`.
  3. Server Preview Endpoint: `POST /api/v1/companies/{cid}/vouchers/physical-stock-preview` accepts `asOfDate` + list of `{ stockItemId, godownId, batchName, physicalCountedQty }` and returns exact `BigDecimal` `bookQtyBefore`, `varianceQty`, `effectiveDirection`, `unitCost`, `varianceValue`.
  4. Accept (`Ctrl+A`): Persists `mc_inventory_allocation` with `physical_counted_qty` (allowing `0`), computed `movement_direction` (`INWARD` if surplus else `OUTWARD`), `actual_qty = abs(varianceQty)`, `book_qty_before`, updates `mc_stock_batch.closing_qty` by signed `varianceQty` (so `closing_qty == physicalCountedQty`!), and rebuilds `mc_stock_cost_layer`.
- **Expected Outputs**:
  - Book stock of `100 NOS`, physical count entered `85 NOS` -> Variance **`-15 NOS` (Shortage)** -> Closing stock in Stock Summary, Godown Summary, Batch Ageing, and Stock Query becomes **`85 NOS`** (NOT `185 NOS`!).
  - Book stock of `50 NOS`, physical count entered `0 NOS` -> Variance **`-50 NOS` (100% Shortage)** -> Closing stock becomes **`0 NOS`**.
  - Visible in `D -> I -> P` (**Physical Stock Register**) showing Date, Vch No., Item, Godown/Batch, Book Qty, Physical Count, Variance Qty, and Variance Value.

---

## `WF-INV-006` — Stock Summary (`S`) Multi-Level Drill-Down, Profitability & Comparative Columns

- **Evidence**: `[doc59:§2.3,§3.3] [observed]`, `[manual:inventory__inventory-tally.md:21] [observed]`, `[manual:stock-valuation-methods-tallyprime.md:31-37] [observed]`, `[oracle:synthetic/golden_vectors/] [observed]`.
- **Navigation Entry**: Gateway -> `S` (`Stock Summary`) or `Alt+G` -> `Stock Summary`.
- **4-Level Progressive Drill-Down Chain (`Enter` drills down; `Esc` / `Backspace` steps up preserving cursor)**:
  1. **Level 1 — Stock Summary (Stock Groups & Primary Items)**: Shows Group rows (with `should_quantities_of_items_be_added` governing Group qty display) and items (`Alt+F1` expands all group children + Opening/Inward/Outward/Closing columns).
  2. **Level 2 — Stock Group Summary** (`Enter` on Group row, or `F4` Switch Group): Scopes Stock Summary to selected group subtree. (`F5` toggles flat **Item-wise** view ignoring group hierarchy!).
  3. **Level 3 — Stock Item Monthly Summary (`F6` or `Enter` on Stock Item)**: Displays 12 fiscal-year monthly buckets (`Apr`..`Mar`) showing `Opening`, `Inwards (Qty/Value)`, `Outwards (Qty/Value)`, and `Closing (Qty/Rate/Value)` for the selected item!
  4. **Level 4 — Stock Item Voucher Register (`Enter` on a Month row)** -> **Voucher Alteration (`Enter` on a Voucher row)**: Opens that exact voucher hydrated via `GET /vouchers/{id}` (`Esc` returns to Voucher Register -> Monthly -> Stock Summary).
- **Analytical Modes & Overlays**:
  - **`F7: Show Profit` (`showProfit = true`)**: Appends `Outward Sales Value`, `Consumption Cost (COGS)`, `Gross Profit (Sales − COGS)`, and `Gross Profit %` (`GP / Sales * 100`, exact `BigDecimal` scale 2) per item, per group, and grand total!
  - **`Ctrl+B: Basis of Values`**: Opens modal allowing dynamic analytical override of:
    1. `Stock Valuation Method` (`Default`, `AVG_COST`, `AVG_COST_MONTHLY`, `FIFO`, `FIFO_PERPETUAL`, `LIFO_ANNUAL`, `LIFO_PERPETUAL`, `LAST_PURCHASE_COST`, `STD_COST`, `AT_ZERO_COST`, `LOWER_OF_COST_OR_NRV`, `MARK_TO_MARKET`).
    2. `Include Optional Vouchers` (`Yes`/`No`).
    3. `Show Profit` (`Yes`/`No`).
    4. `Show Items with Zero Balance` (`Yes`/`No`).
  - **`Alt+C` / `Alt+A` / `Alt+N` / `Alt+D` (Comparative & Auto Columns)**:
    - `Alt+C` (**New Column**): Adds a side-by-side live server-fetched column for a chosen `(fromDate, toDate, valuationMethodOverride)` — e.g., comparing **FIFO** vs **Avg. Cost** vs **Lower of Cost or NRV** on the same screen (`manual:stock-valuation-methods-tallyprime.md:31-37`).
    - `Alt+N` (**Auto Column**): Generates comparative columns automatically by **Valuation Methods** (all costing methods side-by-side) or **Monthly / Quarterly** periods!
    - `Alt+A` (**Alter Column**) / `Alt+D` (**Delete Column**): Modifies or removes an added comparative column.
  - **`Space` / `Ctrl+Space` + `Alt+R` / `Alt+U` / `Ctrl+U` (Ad-Hoc Line Hide/Restore)**:
    - `Space` toggles selection highlight on focused row; `Ctrl+Space` toggles all visible rows.
    - `Alt+R` temporarily hides focused/selected row(s) and recalculates visible Group & Grand Total footers using exact `BigDecimal`/`ExactDecimal` math (zero DB mutation!).
    - `Alt+U` restores last hidden batch (LIFO); `Ctrl+U` restores all hidden rows.
  - **`Alt+S` (Jump to 360° Stock Query)**: Opens 360° Stock Query pre-targeted to the currently highlighted `stockItemId`!
  - **`Ctrl+J` (Exception Reports)**: Jumps directly to `Exception Reports -> Negative Stock`.

---

## `WF-INV-007` — Inventory Books (`D -> I`) Complete Suite

- **Evidence**: `[doc59:§2.3] [observed]`, `[manual:sales-order-outstandings.md] [observed]`, `[manual:track-purchases.md] [observed]`, `[manual:inventory__batches-in-tallyprime.md] [observed]`.
- **Navigation Entry**: Gateway -> `D` (`Display More Reports`) -> `I` (`Inventory Books`).
- **Required Level-3 Reports (All Live Server-Backed, Zero Single-Row Collapse, Full Keyboard Nav)**:
  1. **`D -> I -> S` — Stock Item Register**: Select Stock Item (`F4` switch item) -> Monthly Summary (`Apr..Mar`) -> Voucher Register (`Enter` opens Voucher Alteration).
  2. **`D -> I -> G` — Stock Group Summary**: Select Stock Group (`F4` switch group) -> opens Stock Summary scoped to that `stockGroupId` (NOT Stock Group master CRUD!).
  3. **`D -> I -> T` — Stock Transfers Register**: Dedicated `STOCK_JOURNAL` register (`GET /reports/inventory-registers?registerType=STOCK_TRANSFERS` or `account-books?bookType=STOCK_TRANSFERS_REGISTER`): Monthly Summary -> Individual Stock Journal & Manufacturing Journal vouchers (`Source Qty/Val`, `Dest Qty/Val`, `Mode: Transfer vs BOM Mfg`, `Enter` opens Voucher Alteration).
  4. **`D -> I -> P` — Physical Stock Register**: Dedicated `PHYSICAL_STOCK` register (`GET /reports/inventory-registers?registerType=PHYSICAL_STOCK`): Monthly Summary -> Individual Physical Stock vouchers showing `Book Qty`, `Physical Count`, `Surplus/Shortage Variance`, `Variance Value`, `Enter` opens Voucher Alteration.
  5. **`D -> I -> M` — Movement Analysis**: Supports 4 pivots (`F4` / tab switcher) via `GET /reports/movement-analysis`:
     - **Stock Group Movement Analysis** (`groupBy=STOCK_GROUP` — works WITHOUT requiring a single `stockItemId`!)
     - **Stock Item Movement Analysis** (`stockItemId=...` — Party-wise inward/outward effective rates & voucher drill-down)
     - **Party / Ledger Movement Analysis** (`partyLedgerId=...` — all items bought from / sold to a party with qty, effective rate, value)
     - **Transfer Analysis** (`groupBy=TRANSFER` — inter-godown inward/outward transfers)
  6. **`D -> I -> B` — Batch Ageing & Expiry**: Lists all active batches (`GET /reports/batch-ageing`) with `Mfg Date`, `Expiry Date`, `Days to Expiry`, explicit **Ageing Status Bucket** (`EXPIRED` `< 0 days`, `EXPIRING_SOON` `0..30 days` configurable threshold, `FRESH` `> 30 days`, `NO_EXPIRY`), bucket filter tabs + summary KPIs, `F4` filter by Stock Item, and `Enter` drill-down into Batch Vouchers!
  7. **`D -> I -> O` — Sales Order Outstandings** & **`D -> I -> U` — Purchase Order Outstandings**:
     - Honors `?kind=SALES_ORDER` / `?kind=PURCHASE_ORDER` (`orderType=SALES_ORDER` / `PURCHASE_ORDER`, NEVER `"SALES"`/`"PURCHASE"`!).
     - Columns: `Order Date`, `Order No.`, `Party`, `Stock Item`, `Due On`, `Overdue Days`, `Ordered Qty`, `Delivered/Recd Qty`, `Billed Qty`, `Rejected Qty`, `Pre-Closed Qty`, `Pending Qty`, `Rate`, `Pending Value`, `Status`.
     - Shortcuts: `F4` Filter Party/Stock Group, `F6` Age-Wise Analysis (`0-30`, `31-60`, `61-90`, `>90` by Order Date or Due Date), `F8` Toggle **All Orders** vs **Pending Only**, `Ctrl+B` **Show Pre-Closed Orders Only**, **`Alt+W` Pre-Close Highlighted Order** (with qty & reason modal), `Enter` drill into Order Voucher!
  8. **`D -> I -> R` / `D -> I -> E` — Sales Bills Pending & Purchase Bills Pending**:
     - `GET /reports/bills-pending?side=SALES|PURCHASE` showing two clear sections:
       - *Goods Delivered/Received, Bills Not Made/Received* (unbilled `Delivery Note` / `Receipt Note` tracking numbers with exact remaining unbilled qty after partial invoices and rejections).
       - *Bills Made/Received, Goods Not Delivered/Received* (invoiced qty awaiting physical tracking note dispatch/receipt).
     - `Enter` drills directly into the underlying Delivery Note / Receipt Note / Invoice voucher!

---

## `WF-INV-008` — Statements of Inventory (`D -> E`) Complete Suite

- **Evidence**: `[doc59:§2.3] [observed]`, `[manual:inventory__godown-location.md:63-73] [observed]`, `[manual:inventory__inventory-tally.md:21] [observed]`, `[manual:manufacturing-journal.md:36-38] [observed]`.
- **Navigation Entry**: Gateway -> `D` (`Display More Reports`) -> `E` (`Statements of Inventory`).
- **Required Level-3 Statements**:
  1. **`D -> E -> G` — Godown / Location Summary**:
     - Hierarchical godown rollups (`Main Location`, child warehouses, third-party godowns) showing Opening, Inward, Outward, Closing Qty, Rate, Value; `Alt+F1` detailed item breakdown per godown; `F4` switch godown; `Enter` drills into Godown -> Stock Item Monthly -> Godown Vouchers!
  2. **`D -> E -> C` — Stock Category Summary**:
     - Dedicated report (`GET /reports/stock-category-summary`), NOT Master CRUD! Groups stock items by `mc_stock_category` hierarchy with Opening/Inward/Outward/Closing Qty & Value, `Alt+F1` detailed items, `Enter` drills into Stock Item Monthly / Stock Query.
  3. **`D -> E -> Q` — 360° Stock Query (`GET /reports/stock-query`)**:
     - Single-screen 360° executive dashboard for any selected Stock Item (`F4` switch Stock Item; also directly reachable via **`Alt+S`** from Stock Summary and Voucher Entry pre-seeded with the focused item's `stockItemId`!):
       - **Master & Valuation Card**: Name, Alias, Part No., Stock Group, Stock Category, Base/Alt UOM, HSN/SAC, GST Rate %, Costing Method, Market Valuation Method, Standard Cost, Standard Selling Price.
       - **Balance & Availability Card**: Opening Qty/Rate/Val, Inward Qty/Val, Outward Qty/Val, Closing Qty/Rate/Val, **Pending Sales Orders Qty**, **Pending Purchase Orders Qty**, and **Available-to-Promise (`Closing + Pending PO − Pending SO`)**.
       - **Last Purchase & Last Sale Cards**: Date, Voucher No., Party Name, Quantity, Rate, Discount %, Value (`Enter` opens voucher).
       - **Godown & Batch Breakup Table**: Godown, Batch/Lot, Mfg Date, Expiry Date, Status (`EXPIRED`/`EXPIRING_SOON`/`FRESH`), Closing Qty, Rate, Closing Value.
       - **Pending Orders Table**: Open Sales Orders & Purchase Orders for this item (`Order No.`, `Type`, `Party`, `Due Date`, `Pending Qty`, `Rate`).
       - **Items of the Same Stock Category Table**: Alternative stock items sharing the same `stockCategoryId` with their Closing Qty, Closing Rate, and Standard Selling Price (`Enter` pivots Stock Query to that alternative item!).
       - **Recent Stock Movements Table**: Chronological vouchers (`Date`, `Particulars`, `Vch Type`, `Vch No.`, `Direction`, `Qty`, `Rate`, `Value`, `Enter` opens Voucher Alteration).
  4. **`D -> E -> B` — BOM Cost Estimation**:
     - Dedicated report (`GET /reports/bom-cost-estimation?stockGroupId=...&asOfDate=...`), NOT Stock Item master CRUD!
     - Lists every active BOM (filterable by Stock Group `F4`, configurable production batch qty), showing `Finished Item`, `BOM Name`, `Unit of Manufacture`, `Raw Material Component Cost` (using live FIFO/AVG/Std valuation), `Additional Manufacturing Expenses`, `Co-Product/Scrap Credit`, `Net Effective Total Cost`, `Effective Unit Cost`, `Standard Selling Price`, and `Estimated Margin %`! `Enter` expands full component & additional cost breakup!

---

## `WF-INV-009` — Stock Valuation Methods, Market Valuation (NRV) & Negative Stock Law

- **Evidence**: `[oracle:synthetic/golden_vectors/] [observed]`, `[manual:stock-valuation-methods-tallyprime.md] [observed]`, `[manual:market-valuation-methods.md] [observed]`, `[tpb:§2.4,§4.2] [observed]`, `[server:ValuationService.java] [observed]`.
- **Supported Costing Methods (All 9 Required)**:
  1. `AVG_COST` (Periodic / Annual Weighted Average — TallyPrime default *"Avg. Cost"*):
     - Net Inward Pool within FY = `Opening + Purchases/Receipts/Mfg − Purchase Returns (Debit Notes/Rejections Out)`.
     - High-precision unit cost = `poolValue / poolQty` (`MathContext.DECIMAL128`).
     - Final closing value = `round_HALF_UP(closingQty * highPrecUnitCost, currencyScale)` (single final rounding!).
  2. `AVG_COST_MONTHLY` (Monthly Weighted Average):
     - Recomputes weighted average at the close of each calendar month (`Closing_Month(m) = Opening_Month(m) + NetInward_Month(m)` carried forward into `Month(m+1)` opening pool).
  3. `FIFO` (Annual FIFO — TallyPrime *"FIFO"*):
     - Carries prior FY closing stock as a single annual opening layer on `fyStart`, layers current FY inwards chronologically (with Purchase Return Debit Notes reducing their matched inward layer), and consumes FY outwards FIFO.
  4. `FIFO_PERPETUAL` (Cross-FY Perpetual FIFO):
     - Preserves original purchase cost layers across fiscal year boundaries without collapsing at FY start.
  5. `LIFO_ANNUAL` (Annual LIFO; canonical alias `LIFO` accepted on query overrides):
     - Carries prior FY closing as opening layer on `fyStart`, sums net FY outward quantity, and consumes latest FY inward layers LIFO.
  6. `LIFO_PERPETUAL` (Perpetual LIFO):
     - Consumes latest available inward layer immediately on each outward transaction.
  7. `LAST_PURCHASE_COST`:
     - Values closing qty at the exact unit cost of the chronologically latest non-return, non-transfer inward purchase/receipt/manufacturing line up to `asOfDate`.
  8. `STD_COST` (canonical alias `STANDARD_COST` accepted on query overrides):
     - Values closing qty at `mc_stock_item.standard_cost` (fallback `opening_rate`).
  9. `AT_ZERO_COST`:
     - Values closing stock at `₹ 0.00` regardless of quantity.
- **Market Valuation & NRV Modes**:
  1. **4 Tally Market Valuation Methods (`mc_stock_item.market_valuation_method`)**:
     - `AVG_PRICE`: Cumulative average selling rate (`SUM(outward_sales_amount) / SUM(outward_sales_qty)`, `DECIMAL128`).
     - `LAST_SALE_PRICE`: Unit selling rate of the chronologically latest Sales/Delivery Note outward transaction up to `asOfDate`.
     - `STD_PRICE`: `mc_stock_item.standard_selling_price`.
     - `AT_ZERO_PRICE`: `0.00`.
     - Exposed on `StockQueryReportDto`, `StockSummaryItemDto` (`marketRate`, `marketValue`), and selling-rate suggestion in Sales vouchers when no Price List matches.
  2. **Accounting NRV Valuation Overrides (`Ctrl+B` Basis of Values)**:
     - `LOWER_OF_COST_OR_NRV` (Ind AS 2 / AS 2 statutory inventory valuation): For each stock item, `closingValue = min(costValuationValue, marketNrvValue)` (where `marketNrvValue` uses the item's `market_valuation_method` / `standard_selling_price`).
     - `MARK_TO_MARKET`: Values closing stock directly at `marketNrvValue`.
- **Mid-Period & Closing Negative Stock Law (CRITICAL)**:
  1. **Mid-Period Negative Stock (Deficit Carry-Forward)**:
     - If an outward movement exceeds currently available FIFO/LIFO layers (e.g., Sale `10` on Day 1 before Purchase `10 @ 100` on Day 2, followed by Purchase `5 @ 120` on Day 3 -> Closing Qty = `5`), the engine MUST track **`pendingShortageQty`** (`10`) and **offset subsequent inward layers against `pendingShortageQty`** before adding remaining units to closing layers!
     - Result: Day 2 Purchase `10 @ 100` clears the `10`-unit shortage (`0` remaining); Day 3 Purchase `5 @ 120` leaves exact closing layer `5 @ 120 = ₹ 600.00` (invariant: `SUM(layer.remainingQty) == max(0, closingQty)` ALWAYS holds!).
  2. **Closing Negative Stock Exception (`closingQty < 0`)**:
     - Closing qty remains exact negative decimal (e.g. `-5 NOS`), flagged with `isNegativeStock = true`, reported in `GET /reports/exceptions?type=NEGATIVE_STOCK` with exact negative qty and indicative unit rate (last inward / avg / std cost) + shortage value so auditors immediately see material stockouts; P&L / Balance Sheet closing stock never inflates assets with phantom positive layer residuals.

---

## `ORACLE-INV-001`..`ORACLE-INV-004` — Penny-Exact (`₹ 0.00` Variance) Verification Oracles

### `ORACLE-INV-001` — Golden Vector B: Back-Dated Purchase + Purchase Return Debit Note (`AT-INV-007`)
- **Source**: [INDEX.md §2B](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/windows_lab_oracles/INDEX.md#L59-L65), [vector_b_before_backdate_stock_summary.json](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/windows_lab_oracles/synthetic/golden_vectors/vector_b_before_backdate_stock_summary.json), [vector_b_after_backdate_stock_summary.json](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/windows_lab_oracles/synthetic/golden_vectors/vector_b_after_backdate_stock_summary.json).
- **Phase 1 (Before Back-Dated Insert)**:
  - Transactions: `2025-05-01` Purchase `10 NOS @ 100.00`, `2025-05-02` Purchase `10 NOS @ 130.00`, `2025-05-31` Sales `12 NOS @ 200.00`.
  - Exact Expected Stock Summary (`asOf 2025-05-31`):
    - `Widget-FIFO` (`FIFO`): Closing Qty **`8 NOS`**, Closing Rate **`130.00`**, Closing Value **`₹ 1,040.00`**.
    - `Widget-AVG` (`AVG_COST`): Closing Qty **`8 NOS`**, Closing Rate **`115.00`**, Closing Value **`₹ 920.00`**.
    - Group `Electronics` Total: **`₹ 1,960.00`**.
- **Phase 2 (After Inserting Back-Dated `2025-04-02` Purchase `5 NOS @ 70.00 = ₹ 350.00` + `2025-05-02` Purchase Return Debit Note `-2 NOS @ 130.00 = -₹ 260.00`)**:
  - Exact Expected Stock Summary (`asOf 2025-05-31`):
    - `Widget-FIFO` (`FIFO`): Closing Qty **`11 NOS`**, Closing Rate **`121.82`**, Closing Value **`₹ 1,340.00`** (Debit Note shrinks `10@130 -> 8@130`; Sale `12` re-consumes `5@70 + 7@100`; remaining = `3@100 + 8@130 = ₹ 1,340.00`).
    - `Widget-AVG` (`AVG_COST`): Closing Qty **`11 NOS`**, Closing Rate **`103.91`**, Closing Value **`₹ 1,143.04`** (exact unrounded intermediate avg `2390 / 23 = 103.91304347826...`; final `11 * 2390 / 23 = 1143.0434... -> ₹ 1,143.04`, NOT `11 * 103.91 = ₹ 1,143.01`!).
    - Group `Electronics` Total: **`₹ 2,483.04`**.
    - P&L Closing Stock (`vector_b_after_backdate_pnl.xml`): **`₹ 20,983.04`** (with `Manufacturing ₹ 8,000.00 + Pharmaceuticals ₹ 1,500.00 + Tobacco Goods ₹ 9,000.00 + Electronics ₹ 2,483.04`), Cost of Sales **`₹ 2,296.96`**.

### `ORACLE-INV-002` — Parity Benchmark High-Precision `Avg. Cost` & `FIFO` (`TALLY_PARITY_BENCHMARK.md §4.2`)
- **Source**: [TALLY_PARITY_BENCHMARK.md §4.2](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/TALLY_PARITY_BENCHMARK.md#L214-L231).
- `Pulse Oximeter Pro` (`FIFO`): Inward `50@1200 + 30@1350 = 80 NOS (1,00,500.00)`, Outward `40 + 20 = 60 NOS`, Closing **`20 NOS @ 1,350.00 = ₹ 27,000.00`**.
- `Digital Thermometer X1` (`AVG_COST`): Inward `100@300 + 40@340 = 140 NOS (43,600.00)`, Outward `60 + 20 = 80 NOS`, Closing **`60 NOS @ 311.43 = ₹ 18,685.71`** (`60 * 43600 / 140 = 18685.7142... -> ₹ 18,685.71`, never `60 * 311.43 = ₹ 18,685.80`!).
- Total Closing Stock across Stock Summary, P&L, and Balance Sheet: **`₹ 45,685.71`** (`₹ 0.00` variance).

### `ORACLE-INV-003` — Mid-Period Negative Stock Deficit Offset Oracle
- Day 1 (`2025-05-01`): Sale `10 NOS @ 200.00` (Opening `0` -> interim `-10 NOS`).
- Day 2 (`2025-05-02`): Purchase `10 NOS @ 100.00` (clears `-10` deficit -> interim `0 NOS`).
- Day 3 (`2025-05-03`): Purchase `5 NOS @ 120.00` (net closing `5 NOS`).
- Exact Expected (`FIFO` & `FIFO_PERPETUAL`): Closing Qty **`5 NOS`**, Closing Rate **`120.00`**, Closing Value **`₹ 600.00`** (NEVER `₹ 1,600.00`!).

### `ORACLE-INV-004` — Physical Stock Variance & BOM Landed Cost Oracle
- **Physical Stock**: Book balance `100 NOS @ ₹ 100.00 = ₹ 10,000.00`. Post `PHYSICAL_STOCK` counted qty **`85 NOS`** -> computed variance **`-15 NOS` (`OUTWARD`)** -> Closing Stock **`85 NOS @ ₹ 100.00 = ₹ 8,500.00`** (NEVER `185 NOS`!). Post subsequent `PHYSICAL_STOCK` counted qty **`0 NOS`** -> variance **`-85 NOS`** -> Closing Stock **`0 NOS = ₹ 0.00`**.
- **BOM Manufacturing**: BOM for `10` units Finished Good consumes Raw Steel `20 KG @ ₹ 80.00 = ₹ 1,600.00` + Additional Cost `Power 10% = ₹ 160.00` + `Wages Fixed ₹ 240.00` -> Gross Pool `₹ 2,000.00`. By-Product Scrap (`2 KG`, `costAllocationPct = 5%`) allocated **`₹ 100.00`** (`₹ 50.00/KG`). Net Primary Finished Good Cost = **`₹ 1,900.00`**, Effective Unit Rate = **`₹ 190.00/unit`** (`10 * 190.00 + 2 * 50.00 = ₹ 2,000.00` exact conservation of cost!).
