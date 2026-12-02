# MoneyCraft 1.0.0 / 1.1.0 — Wave 4 Clean-Room Parity Gap Matrix (`PARITY_GAP_MATRIX.md`)

> **Wave**: Wave 4 — Inventory Supply Chain (O2C & P2P), BOM Manufacturing, Physical Stock, Inventory Books & Statements (`S`, `D -> I`, `D -> E`), and Stock Valuation Oracles (`WF-INV-*`, `KEY-INV-*`, `ORACLE-INV-*`)
> **Audit Methodology**: Direct read-only code audit of live Spring Boot 4.1 controllers, services, DTOs, Flyway SQL migrations (`V002`, `V005`, `V012`), OpenAPI (`moneycraft-v1.yaml`), Angular 22 components/services/models/routes/shortcut registry, and Java 25 Swing desktop panels/clients/DTOs/registries (NOT comments or mocked tests).
> **Status Taxonomy**: `PASS` | `PARTIAL` | `MISSING` | `BEHAVIOR_DRIFT` (`N/A` strictly where a layer has no ownership).

---

## 1. Executive Summary & Prioritized Gap Totals

| Owning Layer | Owner Sub-Agent | P0 (Blocker / Valuation Corruption / Broken Wire / Dead UX) | P1 (Contract / Parity Drift / Missing Report or Workflow) | P2 (Schema Docs / Secondary Hardening) | Total Gaps |
|---|---|---|---|---|---|
| **Server (`server/`)** | `mc-spring-backend-engineer` *(+ `mc-db-schema-architect` for Flyway)* | **3** | **5** | **1** | **9** |
| **Web (`ui/`)** | `mc-angular-ux-engineer` | **4** | **2** | **1** | **7** |
| **Swing Desktop (`desktop/`)** | `mc-swing-desktop-engineer` | **5** | **2** | **0** | **7** |
| **Wave 4 Total** | — | **12** | **9** | **2** | **23** |

> **Critical Systemic Findings**:
> 1. **Server (`server/`)**:
>    - **Physical Stock (`Ctrl+F7`) is fundamentally backwards (`GAP-W4-SRV-001`)**: `InventoryVoucherBridgeService` & `ValuationService` lump `PHYSICAL_STOCK` into `INWARD_DEFAULT_CATEGORIES`, unconditionally **adding** entered qty onto book stock (`100 + 85 = 185 NOS` instead of adjusting `-15` to `85 NOS`!), creating zero-cost inward layers that corrupt `AVG_COST`/`FIFO`, while `V005 chk_mc_inv_alloc_qty` forbids physical count `0`!
>    - **Mid-period negative stock corrupts FIFO/LIFO closing valuation (`GAP-W4-SRV-003`)**: `ValuationService.consumeOutwardFromLayers` silently discards unconsumed outward deficit when stock dips negative mid-period, leaving `SUM(layer.remainingQty) > closingQty` and overstating Closing Stock on Stock Summary, P&L, and Balance Sheet (e.g., `5` units valued as `15` units = `₹ 1,600.00` instead of `₹ 600.00`!). Plus same-day outward-before-inward ordering bug & `FIFO` identical to `FIFO_PERPETUAL`.
>    - **O2C / P2P Order & Tracking gaps (`GAP-W4-SRV-002`)**: ZERO Pre-Close Order (`Alt+W`) endpoint (columns `preclosed_qty`/`preclose_reason` never written anywhere), ZERO over-fulfillment guard, cross-category/cross-party order collision in `findMatchingOrderLines` (Purchase can mutate a Sales Order with same ref!), broken partial billing `NOT EXISTS` in `appendStandaloneUnbilledTrackingNotes`, missing `dueOnDate`, missing `Bills Pending` report, and missing `REJECTIONS_OUT` tracking-number layer matching.
>    - **Missing Valuation & Inventory Report capabilities (`GAP-W4-SRV-004..008`)**: `persisted_view` rejects `STOCK_JOURNAL`/`MANUFACTURING_JOURNAL`, `allow_storage_of_materials` never enforced, `ManufacturingPreviewResponse` drops itemized additional costs and doesn't validate `SUM(costAllocationPct) <= 100%`, missing `AVG_COST_MONTHLY` & Market Valuation / NRV (`LOWER_OF_COST_OR_NRV` / `MARK_TO_MARKET` / 4 Tally market methods), missing `F7` Gross Profit / `F6` Monthly Summary on Stock Summary, missing Stock Transfers Register, Physical Stock Register, Stock Category Summary, BOM Cost Estimation, Group/Party/Transfer Movement Analysis (currently HTTP 400 when `stockItemId` omitted), and incomplete 360° Stock Query (missing Pending Orders & Same-Category Alternatives).
> 2. **Web (`ui/`)**:
>    - **O2C/P2P Tracking & Order Linkage (`GAP-W4-WEB-001`)**: Zero `trackingNo`, `orderRefNo`, `dueOnDate`, or Debit Note `linkedInwardAllocationId` inputs; `OpenOrderLineDto` drops `trackingNo`/`status`/`orderAllocationId`; `importOpenOrderLine` drops `trackingNo`; Order Picker modal is mouse-only; zero `Alt+W` Pre-Close UI.
>    - **BOM Manufacturing (`GAP-W4-WEB-002`)**: `runManufacturingBomPreview` **completely drops all Co-Products / By-Products / Scrap** returned by the server, lacks Additional Manufacturing Cost overrides, and reloads back into Transfer mode.
>    - **Physical Stock (`GAP-W4-WEB-003`)**: Unconditionally posts `INWARD` raw qty on a commercial invoice grid with zero Book Stock / Variance preview.
>    - **Broken Gateway `D -> I` & `D -> E` Routes (`GAP-W4-WEB-004`)**: `/app/reports/movement-analysis` **404s back to Gateway**; `Stock Group Summary`, `Stock Categories`, and `BOM Cost Estimation` open Master CRUD screens; `DayBookComponent` ignores `?category=`; `StockSummaryComponent` ignores `?kind=` and `?view=reorder`.
>    - **Missing Stock Summary & Stock Query parity (`GAP-W4-WEB-005..006`)**: Missing `F4`–`F8`, `Alt+C`/`A`/`N`/`D`, `Alt+R`/`U`/`Ctrl+U`, `Space`/`Ctrl+Space`, `Alt+S`, `Alt+W`, `Ctrl+J`, 4-level Monthly drill-down, `Expiring Soon` batch bucket, keyboard nav on Godown/Batch/Orders tabs; Stock Query drops Standard Cost/Price, HSN/GST, dates/qtys, batch dates, entire `movements` table, pending orders & same-category alternatives, and `Alt+S` overlay drops `stockItemId`.
> 3. **Swing Desktop (`desktop/`)**:
>    - **Every Inventory Report in `ReportsWorkbenchPanel` is broken (`GAP-W4-SWG-001`)**: Stock Summary, Godown Summary, Batch Ageing, Stock Query, and all `INV_BOOK:*` / `INV_STMT:*` routes either collapse to **ONE bogus `0.00` row** (reading non-existent JSON keys `"widgetFifoClosingQty"`/`"widgetAvgClosingValue"`), fail with **HTTP 400** (`INV_BOOK:MOVEMENT_ANALYSIS` passes `stockItemId = null`), fail with **HTTP 422** (`INV_BOOK:SALES_ORDERS`/`PURCHASE_ORDERS` pass `"SALES"`/`"PURCHASE"` instead of `"SALES_ORDER"`/`"PURCHASE_ORDER"`), or fall through to the wrong endpoint!
>    - **Zero O2C/P2P Tracking & Zero BOM Preview in `VoucherEntryPanel` (`GAP-W4-SWG-002`, `GAP-W4-SWG-003`)**: `buildItemInvoiceLines` hardcodes `orderRefNo = null, trackingNo = null, linkedInwardAllocationId = null`; `buildManufacturingHeader` is a dead cosmetic bar that **NEVER calls `DesktopApiClient.previewManufacturingBom`** (zero callers in entire `desktop/` module!).
>    - **Physical Stock (`GAP-W4-SWG-004`)** sends raw qty as `INWARD` addition on commercial grid; **Report Shortcuts & Drill-Downs (`GAP-W4-SWG-005..007`)** have fake `comparativeColumnCount++` counters, no `F4`–`F8`/`Alt+F1`/`Alt+R`/`Alt+U`/`Ctrl+U`/`Alt+S`/`Alt+W`/`Ctrl+B` Valuation override, and wrong `Ctrl+Alt+C` binding for `report.addColumn`.

---

## 2. Master Wave 4 Parity Audit Table

| ID | Category (WF/MENU/KEY/ORACLE) | Reference Behavior | Server (`server/`) | Web (`ui/`) | Swing (`desktop/`) | Overall Status | Sev | Owner Agent(s) | Verification Test |
|---|---|---|---|---|---|---|---|---|---|
| `WF-INV-001` | WF (O2C Linkage) | `SO -> DN -> Sales -> CN / Rej In`, Order/Tracking picker, partial billing, over-fulfill guard, `Alt+W` Pre-Close, Bills Pending | `BEHAVIOR_DRIFT` (`SRV-002`) | `MISSING` (`WEB-001`, `WEB-004`) | `MISSING` (`SWG-001`, `SWG-002`, `SWG-006`) | `MISSING` | **P0** | All 3 agents | `Wave4SupplyChainO2cP2pIT`, Web & Swing E2E |
| `WF-INV-002` | WF (P2P Linkage) | `PO -> RN -> Purchase -> DN / Rej Out`, GRN->Invoice re-valuation, Debit Note / Rej Out inward cost-layer reduction, `Alt+W` Pre-Close | `PARTIAL` (`SRV-002`, `SRV-003`) | `MISSING` (`WEB-001`) | `MISSING` (`SWG-001`, `SWG-002`) | `MISSING` | **P0** | All 3 agents | `Wave4SupplyChainO2cP2pIT`, Golden Vector B |
| `WF-INV-003` | WF (Stock Transfers) | `Alt+F7` Inter-godown Transfer, `allow_storage_of_materials` guard, transfer expenses, persisted `STOCK_JOURNAL` view | `PARTIAL` (`SRV-004`) | `PARTIAL` (`WEB-007`) | `PARTIAL` (`SWG-007`) | `PARTIAL` | **P1** | All 3 agents | `Wave4StockTransferAndBomIT`, Web & Swing specs |
| `WF-INV-004` | WF (BOM Manufacturing) | `Alt+F7 -> Ctrl+H` BOM explosion: raw materials, co-products/by-products/scrap (`<=100%`), additional expenses, exact effective unit rate | `PARTIAL` (`SRV-004`) | `BEHAVIOR_DRIFT` (`WEB-002`) | `MISSING` (`SWG-003`) | `BEHAVIOR_DRIFT` | **P0** | All 3 agents | `Wave4StockTransferAndBomIT`, Web & Swing specs |
| `WF-INV-005` | WF (Physical Stock) | `Ctrl+F7` Actual shelf count (`>=0`) -> automatic surplus/shortage variance delta (`count - bookQty`) & valuation integrity | `BEHAVIOR_DRIFT` (`SRV-001`) | `BEHAVIOR_DRIFT` (`WEB-003`) | `BEHAVIOR_DRIFT` (`SWG-004`) | `BEHAVIOR_DRIFT` | **P0** | All 3 agents + DB | `Wave4PhysicalStockVarianceIT`, Web & Swing specs |
| `WF-INV-006` / `KEY-INV-015..032` | WF / KEY (`S` Stock Summary) | 4-level drill-down (`Group -> Item -> Monthly -> Vouchers`), `Alt+F1`, `F4`–`F7` (Profit/GP%), `Ctrl+B`, `Alt+C/A/N/D`, `Alt+R/U/Ctrl+U`, `Alt+S` | `PARTIAL` (`SRV-006`) | `PARTIAL` (`WEB-005`) | `BEHAVIOR_DRIFT` (`SWG-001`, `SWG-005`, `SWG-007`) | `BEHAVIOR_DRIFT` | **P0** | All 3 agents | `Wave4InventoryReportsParityIT`, Playwright & Swing |
| `WF-INV-007` / `MENU-INV-002..010` | WF / MENU (`D -> I` Inventory Books) | Stock Item, Stock Group, Stock Transfers, Physical Stock, 4-mode Movement Analysis, Batch Ageing buckets, SO/PO Outstandings (`Alt+W`), Bills Pending | `MISSING` (`SRV-002`, `SRV-007`) | `BEHAVIOR_DRIFT` (`WEB-004`, `WEB-005`) | `BEHAVIOR_DRIFT` (`SWG-001`, `SWG-005`, `SWG-006`) | `BEHAVIOR_DRIFT` | **P0** | All 3 agents | `Wave4InventoryReportsParityIT`, Web & Swing specs |
| `WF-INV-008` / `MENU-INV-011..014` | WF / MENU (`D -> E` Inventory Statements) | Hierarchical Godown Summary, Stock Category Summary, full 360° Stock Query (incl. Pending Orders & Same-Category Alts), BOM Cost Estimation | `MISSING` (`SRV-007`, `SRV-008`) | `BEHAVIOR_DRIFT` (`WEB-004`, `WEB-006`) | `BEHAVIOR_DRIFT` (`SWG-001`, `SWG-006`) | `BEHAVIOR_DRIFT` | **P0** | All 3 agents | `Wave4InventoryReportsParityIT`, Web & Swing specs |
| `WF-INV-009` / `ORACLE-INV-001..004` | ORACLE (Valuation Laws & Golden Vector B) | Golden Vector B (`1340.00` FIFO / `1143.04` AVG), 9 costing methods (`AVG_COST_MONTHLY`, Annual `FIFO`), Market/NRV (`LOWER_OF_COST_OR_NRV`), mid-period negative stock offset | `BEHAVIOR_DRIFT` (`SRV-003`, `SRV-005`) | `PARTIAL` (`WEB-005`) | `BEHAVIOR_DRIFT` (`SWG-001`, `SWG-005`) | `BEHAVIOR_DRIFT` | **P0** | `mc-spring-backend-engineer` + DB + UI/Swing | `GoldenVectorBAndValuationOracleIT` (`₹ 0.00` diff) |

---

## 3. Detailed Evidence-Cited Gap Ledger (Partitioned by Owning Layer)

---

### Layer A — Server (`moneycraft-target/server/`) — Owner: `mc-spring-backend-engineer` *(+ `mc-db-schema-architect` for Flyway)*

#### `GAP-W4-SRV-001` [P0 | `BEHAVIOR_DRIFT` — Physical Stock (`Ctrl+F7`) Treated as Unconditional `INWARD` Addition Instead of Actual Physical Count Balance, Blocks Count `0`, & Corrupts Valuation]
- **Spec IDs**: `WF-INV-005`, `ORACLE-INV-004`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/inventory/service/InventoryVoucherBridgeService.java:40-49` (`INWARD_DEFAULT_CATEGORIES` blindly includes `"PHYSICAL_STOCK"`!)
  - `server/src/main/java/com/raster/moneycraft/inventory/service/InventoryVoucherBridgeService.java:204-211, 537-542` (rejects `actualQty == 0` with `MC-INV-QTY-REQUIRED`; adds raw `bl.baseActualQty()` unconditionally onto `mc_stock_batch.closing_qty` without subtracting current book stock!)
  - `server/src/main/java/com/raster/moneycraft/inventory/service/ValuationService.java:1156-1166, 1264-1275, 1322-1356` (`evaluatePointValuation`, `evaluatePeriodicAverageCost`, `buildSimulatedLayers` have ZERO `PHYSICAL_STOCK` handling — treating entered physical count as a zero-rate `INWARD` purchase layer!)
  - `server/src/main/resources/db/migration/V005__inventory_godowns_batches_and_bom.sql:740-744` (`chk_mc_inv_alloc_qty`: `AND (actual_qty > 0 OR billed_qty > 0)` blocks recording zero physical count!)
- **Root Cause & Real Impact**:
  - Entering physical stock count `85 NOS` when book stock is `100 NOS` corrupts closing stock to **`185 NOS`** instead of **`85 NOS`** (shortage `-15 NOS`), adds a bogus `₹ 0.00` inward layer that slashes `AVG_COST`, and blocks recording `0 NOS` when stock is totally lost/scrapped!
- **Acceptance Criteria**:
  1. Expand-and-Contract Flyway migration (`V014`) adding nullable `physical_counted_qty numeric`, `book_qty_before numeric`, `variance_qty numeric` on `mc_inventory_allocation` (and updating `chk_mc_inv_alloc_qty` so `physical_counted_qty >= 0` is permitted with `actual_qty >= 0`).
  2. Add `POST /api/v1/companies/{cid}/vouchers/physical-stock-preview` returning exact `BigDecimal` `bookQtyBefore`, `physicalCountedQty`, `varianceQty`, `effectiveDirection`, `unitCost`, and `varianceValue` per `(stockItemId, godownId, batchName)` as of `asOfDate`.
  3. On `PHYSICAL_STOCK` posting in `InventoryVoucherBridgeService`: compute `bookQtyBefore` as of `effectiveDate` per `(stockItemId, godownId, batchName)`, compute `varianceQty = physicalCountedQty - bookQtyBefore`, persist `physical_counted_qty`, `book_qty_before`, `variance_qty`, set `movement_direction = varianceQty >= 0 ? 'INWARD' : 'OUTWARD'` and `actual_qty = abs(varianceQty)`, value surpluses at live item unit cost (never zero-cost distortion), and adjust `mc_stock_batch.closing_qty` by signed `varianceQty` so closing stock equals `physicalCountedQty` identically!
  4. In `ValuationService`: handle `PHYSICAL_STOCK` chronologically across all 9 costing methods (`ORACLE-INV-004`: book `100` -> count `85` -> closing `85`; back-dated purchase before count dynamically recomputes `varianceQty` so balance on count date resets to `85`; count `0` -> closing `0`).

#### `GAP-W4-SRV-002` [P0 | `MISSING` / `BEHAVIOR_DRIFT` — O2C/P2P Order & Tracking Engine Gaps: Zero Pre-Close Endpoint (`Alt+W`), Zero Over-Fulfillment Guard, Cross-Type Order Collision, Broken Partial Billing, Missing `dueOnDate`, & Missing Bills Pending Report]
- **Spec IDs**: `WF-INV-001`, `WF-INV-002`, `MENU-INV-008..010`, `KEY-INV-030`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/inventory/web/InventorySupplyChainController.java:39-109` (ZERO `POST /orders/{orderAllocationId}/preclose` endpoint; ZERO `GET /reports/bills-pending` endpoint; `GET /orders/open` lacks `status`/`includePreclosed`/`allOrders`/`stockGroupId`/`stockItemId`/`asOfDate` params!)
  - `server/src/main/java/com/raster/moneycraft/inventory/service/InventoryVoucherBridgeService.java:562, 1391-1518` (`due_on_date` hardcoded to `cmd.effectiveDate()`; `findMatchingOrderLines` queries ONLY `(company_id, stock_item_id, order_ref_no)` — ignoring `party_ledger_id` AND `order_journal`'s `base_category` (`SALES_ORDER` vs `PURCHASE_ORDER`), allowing cross-type/cross-party corruption; ZERO over-fulfillment check; `CREDIT_NOTE`/`DEBIT_NOTE` unconditionally subtract from both `billed` and `deliv`!)
  - `server/src/main/java/com/raster/moneycraft/accounting/dto/VoucherDtos.java:221-242` (`VoucherInventoryLineDto` omits `LocalDate dueOnDate` and `Boolean allowOverFulfillment`)
  - `server/src/main/java/com/raster/moneycraft/inventory/service/ValuationService.java:670-851` (`listOpenOrders` hardcodes `olf.status IN ('OPEN','PARTIAL')` with no `preclosedQty`/`precloseReason`/`overdueDays` in `OpenOrderLineDto`; `appendStandaloneUnbilledTrackingNotes:788-800` uses `NOT EXISTS (... ivt.base_category IN ('SALES','PURCHASE'))` which hides partially billed Delivery/Receipt Notes and ignores `REJECTIONS_IN`/`REJECTIONS_OUT`!)
  - `server/src/main/java/com/raster/moneycraft/inventory/service/ValuationService.java:1459-1516` (`applyPurchaseReturnToInwardLayer` never matches `trackingNo` for `REJECTIONS_OUT` against a `RECEIPT_NOTE`!)
- **Root Cause & Real Impact**:
  - Users cannot pre-close unfulfilled orders (`Alt+W`), can over-deliver/over-bill orders silently, can accidentally mutate a Sales Order when posting a Purchase against order ref `"1"`, lose tracking of remaining unbilled Delivery/Receipt Notes after a partial invoice, cannot view Sales/Purchase Bills Pending, and cannot track order overdue days because `due_on_date` always equals `order_date`.
- **Acceptance Criteria**:
  1. Add `POST /api/v1/companies/{cid}/orders/{orderAllocationId}/preclose` (`PrecloseOrderRequest { String precloseQty, String reason, LocalDate precloseDate }`, `Idempotency-Key`), validating `0 < precloseQty <= pendingQty` & non-blank `reason`, updating `preclosed_qty`, `preclose_reason`, and `status` (`PRECLOSED`/`PARTIAL`) under `FOR UPDATE`, and writing `MC-AUDIT-2` + MCA Edit Log.
  2. Scope `findMatchingOrderLines` strictly by matching order family (`SALES_ORDER` <-> `DELIVERY_NOTE`/`SALES`/`REJECTIONS_IN`/`CREDIT_NOTE`; `PURCHASE_ORDER` <-> `RECEIPT_NOTE`/`PURCHASE`/`REJECTIONS_OUT`/`DEBIT_NOTE`) + `party_ledger_id` when present, and reject over-fulfillment (`qty > pendingQty`) with `422 MC-INV-ORDER-OVER-FULFILLMENT` unless `allowOverFulfillment = true`.
  3. Add `LocalDate dueOnDate` & `Boolean allowOverFulfillment` to `VoucherInventoryLineDto` (persisting `due_on_date` on `mc_order_line_fulfillment` + `mc_inventory_allocation`) and expose `preclosedQty`, `precloseReason`, `overdueDays`, `pendingDeliverQty`, `pendingBillQty` on `OpenOrderLineDto` + `statusFilter` (`OPEN_ONLY` / `ALL` / `PRECLOSED_ONLY`) & `asOfDate` on `GET /orders/open`.
  4. Fix `appendStandaloneUnbilledTrackingNotes` to compute exact `netDelivered - totalBilled` (accounting for partial invoices AND `REJECTIONS_IN`/`REJECTIONS_OUT`) instead of boolean `NOT EXISTS`, and add `GET /api/v1/companies/{cid}/reports/bills-pending?side=SALES|PURCHASE&asOfDate=...` returning both *Goods Delivered/Received, Bills Pending* and *Bills Made/Received, Goods Pending*.
  5. Extend `applyPurchaseReturnToInwardLayer` to match `trackingNo` for `REJECTIONS_OUT` against `RECEIPT_NOTE` layers before rate/party fallback.

#### `GAP-W4-SRV-003` [P0 | `BEHAVIOR_DRIFT` — `ValuationService` Mid-Period Negative Stock Corrupts FIFO/LIFO Closing Value & Rate, Same-Day Outward-Before-Inward Ordering Bug, & `FIFO` Identical to `FIFO_PERPETUAL`]
- **Spec IDs**: `WF-INV-009`, `ORACLE-INV-001`, `ORACLE-INV-002`, `ORACLE-INV-003`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/inventory/service/ValuationService.java:1203-1222, 1322-1358, 1538-1564` (`consumeOutwardFromLayers` returns `void` and silently discards unfulfilled `rem` when `layers` are exhausted during mid-period negative stock! Subsequent inward purchases are NOT offset against the deficit -> `SUM(layer.remainingQty) > closingQty` -> `finalVal = highVal` vastly overstates Closing Stock Value and distorts `closingRate = finalVal / closingQty`!)
  - `server/src/main/java/com/raster/moneycraft/inventory/service/ValuationService.java:1969-1973, 2014-2018` (`ORDER BY j.effective_date ASC, COALESCE(j.post_seq, j.alter_id) ASC` processes same-day `OUTWARD` vouchers before same-day `INWARD` vouchers entered later in the day!)
  - `server/src/main/java/com/raster/moneycraft/inventory/service/ValuationService.java:1203, 1290-1358` (`"FIFO"` and `"FIFO_PERPETUAL"` execute the exact same branch without FY-boundary rollover for Annual `"FIFO"`!)
- **Root Cause & Real Impact**:
  - Any back-dated or out-of-sequence sale causing temporary mid-period negative stock permanently inflates Balance Sheet Assets and Trading Account Closing Stock (e.g., `ORACLE-INV-003`: `5` units valued at **`₹ 1,600.00`** instead of **`₹ 600.00`** — a **`₹ 1,000.00` financial misstatement!**).
  - Same-day purchase entered after a same-day sale triggers unnecessary negative stock / wrong FIFO layer consumption.
  - Annual `FIFO` fails to consolidate prior FY closing stock into a single FY-opening layer across multi-year books.
- **Acceptance Criteria**:
  1. Track `pendingShortageQty` inside `buildSimulatedLayers` and `simulateAnnualLifoLayers`: whenever outward consumption exceeds available positive layers, accumulate `pendingShortageQty += unfulfilledRem`; whenever a subsequent inward arrives, offset `offset = min(inwardQty, pendingShortageQty)` before creating remaining positive layer units so **`SUM(layer.remainingQty) == max(0, closingQty)` ALWAYS holds** (`ORACLE-INV-003` exact `₹ 600.00`!).
  2. Update `loadActiveMovementsForItem` & `loadAllActiveMovementsUpTo` ordering to process same-day non-return `INWARD` lines (`0`) before same-day `OUTWARD` / return lines (`1`) within each `j.effective_date` (keeping Debit Note after same-day Purchase so Golden Vector B `2025-05-02` Purchase `10@130` -> Debit Note `-2@130` stays exact `₹ 1,340.00` FIFO & `₹ 1,143.04` AVG!).
  3. Implement true FY-boundary rollover for Annual `"FIFO"` (carrying prior FY closing stock into a single FY-opening layer on `fyStart`) distinct from cross-FY `"FIFO_PERPETUAL"`, while keeping `ORACLE-INV-001` (`₹ 1,340.00` / `₹ 1,143.04`) and `ORACLE-INV-002` (`₹ 27,000.00` / `₹ 18,685.71`) at exact **`₹ 0.00`** variance!

#### `GAP-W4-SRV-004` [P1 | `BEHAVIOR_DRIFT` / `MISSING` — Stock Journal / BOM Manufacturing Persistence, Co-Product Allocation Validation, Itemized Additional Costs & Godown Storage Guard]
- **Spec IDs**: `WF-INV-003`, `WF-INV-004`, `ORACLE-INV-004`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/accounting/service/VoucherService.java:58-60, 2764-2780` & `server/src/main/resources/db/migration/V002__coa_ledgers_and_voucher_core.sql:789-791` (`VALID_PERSISTED_VIEWS` and `chk_mc_journal_persisted_view` ONLY accept `SINGLE_ENTRY, AS_VOUCHER, ACCOUNTING_INVOICE, ITEM_INVOICE` — rejecting `STOCK_JOURNAL` and `MANUFACTURING_JOURNAL`!)
  - `server/src/main/java/com/raster/moneycraft/inventory/service/InventoryVoucherBridgeService.java:1809-1824` (`assertGodownExists` checks `active = true` ONLY — never rejects `allow_storage_of_materials = false`!)
  - `server/src/main/java/com/raster/moneycraft/inventory/service/ValuationService.java:992-1069` (`previewManufacturing` never validates `SUM(coProduct/byProduct/scrap costAllocationPct) <= 100`, creating phantom excess stock value when >100%; `ManufacturingPreviewResponse` drops itemized additional cost lines!)
  - `server/src/main/java/com/raster/moneycraft/inventory/service/ValuationService.java:1777-1784` (`sameVoucherTransfer` discards transfer additional costs when destination transfer value exceeds source transfer value!)
- **Acceptance Criteria**:
  1. Expand-and-Contract Flyway migration (`V014`) extending `chk_mc_journal_persisted_view` to include `'STOCK_JOURNAL'` and `'MANUFACTURING_JOURNAL'`, and adding optional nullable `bom_id uuid` + `manufacturing_additional_costs jsonb` on `mc_journal` (exposed on `UpsertVoucherRequest` & `VoucherDetailDto`).
  2. Enforce `allow_storage_of_materials = true` in `InventoryVoucherBridgeService.assertGodownExists` (`422 MC-INV-GODOWN-STORAGE-DISALLOWED`).
  3. Validate `SUM(costAllocationPct) <= 100` in `previewManufacturing` & BOM upsert (`422 MC-INV-BOM-ALLOCATION-EXCEEDS-100`), and include itemized `List<ManufacturingAdditionalCostLineDto> additionalCostLines` on `ManufacturingPreviewResponse`.
  4. Preserve explicit inter-godown transfer additional cost delta (`destVal - sourceVal > 0`) in valuation layers rather than discarding it when `sameVoucherTransfer = true`.

#### `GAP-W4-SRV-005` [P1 | `MISSING` / `BEHAVIOR_DRIFT` — Missing `AVG_COST_MONTHLY` & Canonical Aliases, Unimplemented Market Valuation / NRV (`LOWER_OF_COST_OR_NRV` / `MARK_TO_MARKET`), & Zero-Valued Negative Stock]
- **Spec IDs**: `WF-INV-009`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/inventory/service/ValuationService.java:42-51, 1168-1225, 1850-1893, 2418-2435` (`VALID_COSTING_METHODS` omits `AVG_COST_MONTHLY`, rejects `LIFO`/`STANDARD_COST` aliases, and never selects or evaluates `market_valuation_method` / `standard_selling_price`; `LOWER_OF_COST_OR_NRV` and `MARK_TO_MARKET` do not exist; `closingQty < 0` zeroes `closingRate = 0.00` and `closingValue = 0.00`!)
  - `server/src/main/resources/db/migration/V005__inventory_godowns_batches_and_bom.sql:415-426` (`chk_mc_stock_item_costing` omits `'AVG_COST_MONTHLY'`)
- **Acceptance Criteria**:
  1. Expand `chk_mc_stock_item_costing` in `V014` to allow `'AVG_COST_MONTHLY'`, implement true month-by-month rolling weighted average (`AVG_COST_MONTHLY`) in `ValuationService`, and accept canonical override aliases `LIFO` -> `LIFO_ANNUAL`, `STANDARD_COST` -> `STD_COST`.
  2. Select `market_valuation_method` & `standard_selling_price` in `ItemValuationMeta`, implement all 4 Tally market price methods (`AVG_PRICE`, `LAST_SALE_PRICE`, `STD_PRICE`, `AT_ZERO_PRICE`), and support `LOWER_OF_COST_OR_NRV` (`min(costVal, nrvVal)`) and `MARK_TO_MARKET` (`nrvVal`) overrides on `GET /reports/stock-summary` + expose `marketRate`, `marketValue`, `isNegativeStock` on `StockSummaryItemDto`.
  3. On closing negative stock (`closingQty < 0`), compute indicative unit cost (last inward / avg / std cost) and surface accurate negative shortage valuation on `GET /reports/exceptions?type=NEGATIVE_STOCK` without inflating P&L / BS positive inventory assets.

#### `GAP-W4-SRV-006` [P1 | `MISSING` — `Stock Summary` Missing Gross Profit / COGS (`F7`), Stock Item Monthly Summary (`F6`), & `includeOptional` (`Ctrl+B`)]
- **Spec IDs**: `WF-INV-006`, `MENU-INV-001`, `MENU-INV-002`, `KEY-INV-019`, `KEY-INV-020`, `KEY-INV-022`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/inventory/web/InventorySupplyChainController.java:58-75` (`getStockSummary` lacks `includeOptional` / `showProfit` / `includeZero` params; NO `/reports/stock-item-monthly` endpoint!)
  - `server/src/main/java/com/raster/moneycraft/inventory/dto/SupplyChainReportDtos.java:102-147` (`StockSummaryItemDto` & `StockSummaryGroupNodeDto` omit `consumptionValue`, `grossProfit`, `grossProfitPct`)
- **Acceptance Criteria**:
  1. Extend `StockSummaryItemDto`, `StockSummaryGroupNodeDto`, and `StockSummaryReportDto` with exact `BigDecimal` `consumptionValue` (`Opening + Inward − Closing`), `grossProfit` (`OutwardSales − Consumption`), `grossProfitPct` (`GrossProfit / OutwardSales * 100`, scale 2), plus `includeOptional` & `includeZero` query parameters on `GET /reports/stock-summary`.
  2. Add `GET /api/v1/companies/{cid}/reports/stock-item-monthly?stockItemId=...&fromDate=...&toDate=...&valuationMethodOverride=...` returning 12 monthly buckets (`Apr..Mar`) with Opening, Inward Qty/Val, Outward Qty/Val, Closing Qty/Rate/Val, and voucher count for `F6` drill-down.

#### `GAP-W4-SRV-007` [P1 | `MISSING` — Missing Inventory Books & Statements Endpoints (`D -> I`, `D -> E`): Stock Transfers & Physical Stock Registers, Multi-Pivot Movement Analysis, Stock Category Summary, BOM Cost Estimation, Batch Ageing Buckets & Hierarchical Godown Rollups]
- **Spec IDs**: `WF-INV-007`, `WF-INV-008`, `MENU-INV-004..007`, `MENU-INV-011`, `MENU-INV-012`, `MENU-INV-014`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/inventory/web/InventorySupplyChainController.java:77-108` (`getMovementAnalysis` requires non-null `stockItemId` — HTTP 400 if omitted! No Stock Category Summary, no BOM Cost Estimation, no Inventory Registers endpoint!)
  - `server/src/main/java/com/raster/moneycraft/reporting/service/TallyLevel3ReportingService.java:49-58` (`REGISTER_BOOK_TO_CATEGORY` covers only 8 accounting registers; omits `STOCK_JOURNAL` / `PHYSICAL_STOCK`)
  - `server/src/main/java/com/raster/moneycraft/inventory/service/ValuationService.java:342-434, 578-644` (`getGodownSummary` returns flat closing-only rows without Opening/Inward/Outward or parent godown hierarchy; `getBatchAgeing` has no `expiryStatus` bucket `EXPIRED`/`EXPIRING_SOON`/`FRESH` summary counts)
- **Acceptance Criteria**:
  1. Add `GET /reports/inventory-registers?registerType=STOCK_TRANSFERS|PHYSICAL_STOCK&fromDate=...&toDate=...` returning monthly summaries + individual Stock Journal / Manufacturing Journal / Physical Stock vouchers (with Book Qty, Physical Count, Variance Qty/Value).
  2. Enhance `GET /reports/movement-analysis` so `stockItemId` is OPTIONAL (`groupBy=STOCK_GROUP|STOCK_ITEM|PARTY|TRANSFER`, optional `stockGroupId`, `partyLedgerId`) returning grouped inward/outward effective rates & drillable voucher rows (zero HTTP 400 when `stockItemId` omitted!).
  3. Add `GET /reports/stock-category-summary` (grouped by `mc_stock_category` with Opening/Inward/Outward/Closing Qty & Value) and `GET /reports/bom-cost-estimation?stockGroupId=...&asOfDate=...` (evaluating every active BOM's live raw material cost, additional costs, co-product/scrap credit, effective unit cost, standard selling price, and margin %).
  4. Enrich `BatchAgeingReportDto` with `expiryStatus` (`EXPIRED` / `EXPIRING_SOON` / `FRESH` / `NO_EXPIRY`), configurable `expiringWithinDays` (default `30`), and bucket counts; enrich `GodownSummaryReportDto` with parent hierarchy (`parentGodownId`, `depthLevel`), `openingQty`, `inwardQty`, `outwardQty`, `closingQty`, and godown totals.

#### `GAP-W4-SRV-008` [P1 | `PARTIAL` — 360° Stock Query (`GET /reports/stock-query`) Omits Pending Sales/Purchase Orders, Available-to-Promise, Same-Category Alternatives & `marketValuationMethod`]
- **Spec IDs**: `WF-INV-008`, `MENU-INV-013`, `KEY-INV-014`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/reporting/dto/ReportingDtos.java:499-539` & `server/src/main/java/com/raster/moneycraft/reporting/service/TallyLevel3ReportingService.java:1124-1280` (`StockQueryReportDto` omits `marketValuationMethod`, `pendingSalesOrders`, `pendingPurchaseOrders`, `pendingSalesOrderQty`, `pendingPurchaseOrderQty`, `availableToPromiseQty`, and `sameCategoryAlternatives`!)
- **Acceptance Criteria**:
  1. Extend `StockQueryReportDto` and `TallyLevel3ReportingService.getStockQuery` with `marketValuationMethod`, live `pendingSalesOrders` & `pendingPurchaseOrders` (queried from `mc_order_line_fulfillment`), `pendingSalesOrderQty`, `pendingPurchaseOrderQty`, `availableToPromiseQty` (`closingQty + pendingPurchaseOrderQty - pendingSalesOrderQty`), and `sameCategoryAlternatives` (sibling active items sharing `stock_category_id` with closing qty, closing rate, and standard selling price).

#### `GAP-W4-SRV-009` [P2 | `PARTIAL` — OpenAPI `moneycraft-v1.yaml` Schema Drift & Untyped `stock-query` Response]
- **Spec IDs**: `WF-INV-001..009`
- **Evidence Citations**:
  - `server/src/main/resources/openapi/moneycraft-v1.yaml:3192-3359, 5044-5076` (`/reports/stock-query` returns untyped `type: object`; missing Wave 4 endpoints & expanded DTO properties).
- **Acceptance Criteria**:
  - Document all new Wave 4 endpoints (`/orders/{orderAllocationId}/preclose`, `/vouchers/physical-stock-preview`, `/reports/stock-item-monthly`, `/reports/bills-pending`, `/reports/inventory-registers`, `/reports/stock-category-summary`, `/reports/bom-cost-estimation`) and strongly typed schemas for `StockQueryReportDto`, `StockSummaryReportDto`, `OpenOrderLineDto`, and `ManufacturingPreviewResponse`.

---

### Layer B — Web (`moneycraft-target/ui/`) — Owner: `mc-angular-ux-engineer`

#### `GAP-W4-WEB-001` [P0 | `MISSING` / `BEHAVIOR_DRIFT` — `VoucherGridComponent` Missing `Tracking No.` / `Order No.` / `Due On` / `linkedInwardAllocationId` UI, Dropped `trackingNo` on Order Import, & Mouse-Only Order Picker]
- **Spec IDs**: `WF-INV-001`, `WF-INV-002`, `KEY-INV-001..008`, `KEY-INV-012`
- **Evidence Citations**:
  - `ui/src/app/features/inventory/inventory.models.ts:67, 476-492` (`OrderVoucherKind` omits `JOB_WORK_OUT_ORDER`/`JOB_WORK_IN_ORDER`; `OpenOrderLineDto` omits `orderAllocationId`, `deliveredReceivedQty`, `billedQty`, `rejectedQty`, `preclosedQty`, `trackingNo`, `status`, `overdueDays`!)
  - `ui/src/app/features/vouchers/voucher-grid.component.ts:945-1035, 1727-1771, 5822-5878, 6187-6206` (Zero `Tracking No.`, `Order No.`, `Due On` date, or Debit Note `linkedInwardAllocationId` inputs; `importOpenOrderLine` sets `orderRefNo: ord.orderNo` while **never copying `trackingNo`**; `mapHookRowToInventoryLineDto` **never sends `linkedInwardAllocationId`**; Open Order modal `<li>` rows at `1752-1765` are mouse-click only with zero `ArrowUp`/`ArrowDown`/`Enter` keyboard nav!)
- **Root Cause & Real Impact**:
  - Users cannot link Delivery Notes/Receipt Notes to Sales/Purchase Invoices via `Tracking No.`, cannot set Order `Due On` dates, cannot link Debit Notes to specific Purchase inward bills, and cannot complete O2C/P2P order picking without a mouse!
- **Acceptance Criteria**:
  1. Sync `OpenOrderLineDto` & `OrderVoucherKind` with the full server DTO (`orderAllocationId`, `trackingNo`, `deliveredReceivedQty`, `billedQty`, `rejectedQty`, `preclosedQty`, `overdueDays`, `status`).
  2. Expose keyboard-navigable `Order No.`, `Tracking No.`, and `Due On` inputs on Item Invoice / Order / Delivery Note / Receipt Note / Rejections lines, plus a Debit Note inward-bill linker populating `linkedInwardAllocationId` in `mapHookRowToInventoryLineDto`.
  3. Upgrade Open Order / Pending Tracking modal (`Alt+Shift+O` + button) to full `ArrowUp`/`ArrowDown`/`Space`/`Enter`/`Esc` keyboard operation, copying both `orderRefNo` AND `trackingNo` cleanly (and displaying remaining unbilled/pending qty + optional `allowOverFulfillment` confirmation on `422 MC-INV-ORDER-OVER-FULFILLMENT`).

#### `GAP-W4-WEB-002` [P0 | `BEHAVIOR_DRIFT` — BOM Manufacturing Journal Drops Co-Products / By-Products / Scrap & Additional Costs and Loses Mode on Reload]
- **Spec IDs**: `WF-INV-004`, `KEY-INV-009`, `KEY-INV-010`, `KEY-INV-013`, `ORACLE-INV-004`
- **Evidence Citations**:
  - `ui/src/app/features/inventory/inventory.models.ts:439-470` (`ManufacturingPreviewRequest` omits `additionalCosts`; `ManufacturingPreviewResponse` omits `coProductsAndScrap`, `scrapDeductionTotal`, `additionalCostLines`!)
  - `ui/src/app/features/vouchers/voucher-grid.component.ts:699-800, 5732-5818, 7139-7150` (`runManufacturingBomPreview` populates `stockJournalDestRows` with **ONLY ONE finished-good row**, 100% discarding `resp.coProductsAndScrap`; zero UI for entering/editing Additional Manufacturing Expenses; reloading a saved Manufacturing Journal drops `bomManufacturingMode` because `persistedView = 'MANUFACTURING_JOURNAL'` is not sent/read!)
- **Acceptance Criteria**:
  1. Update `ManufacturingPreviewRequest` & `ManufacturingPreviewResponse` models with `additionalCosts`, `coProductsAndScrap`, `scrapDeductionTotal`, and `additionalCostLines`.
  2. Render **Co-Products / By-Products / Scrap (`% of Cost Allocation`)** rows inside the Manufacturing Journal Destination pane and an editable **Additional Cost of Manufacturing** table (Expense Ledger, Basis `%`/`Fixed`, Rate/Amount) that triggers live re-preview via `POST /vouchers/manufacturing-preview` and updates exact `Effective Cost` & `Effective Unit Rate`.
  3. Persist `persistedView: 'MANUFACTURING_JOURNAL'`, `bomId`, and `manufacturingAdditionalCosts` on save, and restore Manufacturing mode + BOM header on voucher alteration reload.

#### `GAP-W4-WEB-003` [P0 | `BEHAVIOR_DRIFT` — Physical Stock (`Ctrl+F7`) Submits Unconditional `INWARD` Qty on Commercial Grid With Zero Book-vs-Physical Variance Canvas]
- **Spec IDs**: `WF-INV-005`, `KEY-INV-011`, `ORACLE-INV-004`
- **Evidence Citations**:
  - `ui/src/app/features/vouchers/voucher-grid.component.ts:945-1080, 6243-6253` (`PHYSICAL_STOCK` renders commercial `Rate`/`Disc %`/`Disc Amt`/`Amount` columns and unconditionally maps rows as `movementDirection: 'INWARD'` with raw qty — zero live book stock fetch, zero surplus/shortage delta, cannot submit physical count `0`!)
- **Acceptance Criteria**:
  1. Render a dedicated **Physical Stock Verification** canvas when `activeCategory() === 'PHYSICAL_STOCK'`: columns `Stock Item` | `Godown` | `Batch / Lot` | `Book Stock (System)` *(read-only from `POST /vouchers/physical-stock-preview`)* | `Physical Count (Actual)` *(accepts `>= 0` including `0`)* | `Variance (+/- Surplus / Shortage)` | `Est. Variance Value (₹)`.
  2. Submit `physicalCountedQty` (allowing `0`) cleanly to the server and render saved Book / Physical / Variance fields on voucher alteration.

#### `GAP-W4-WEB-004` [P0 | `BEHAVIOR_DRIFT` / `MISSING` — Broken & Misrouted Gateway `D -> I` / `D -> E` Inventory Menu Links & Ignored Query Params]
- **Spec IDs**: `WF-INV-007`, `WF-INV-008`, `MENU-INV-002..014`
- **Evidence Citations**:
  - `ui/src/app/shell/gateway.component.ts:341-369` vs `ui/src/app/app.routes.ts:132-253`:
    - `D -> I -> M` & `D -> E -> M` point to `/app/reports/movement-analysis`, which **DOES NOT EXIST in `REPORTS_CHILD_ROUTES`** -> wildcard redirects back to Gateway!
    - `D -> I -> G` (`/app/inventory/stock-groups`), `D -> E -> C` (`/app/inventory/stock-groups?tab=categories`), `D -> E -> B` (`/app/inventory/stock-items`) open **Master CRUD workbenches**, NOT Inventory Reports!
    - `D -> I -> T` (`/app/daybook?category=STOCK_JOURNAL`) & `D -> I -> P` (`/app/daybook?category=PHYSICAL_STOCK`): `ui/src/app/features/vouchers/day-book.component.ts:1364-1375` **NEVER reads `?category=`**!
    - `D -> I -> O` (`/app/reports/open-orders?kind=SALES_ORDER`) & `D -> I -> U` (`/app/reports/open-orders?kind=PURCHASE_ORDER`): `ui/src/app/features/inventory/stock-summary.component.ts:1381-1398` **NEVER reads `?kind=`** (nor `?view=reorder` from `D -> E -> R`)!
    - Zero Gateway menu items or routes for **Sales Bills Pending** & **Purchase Bills Pending** (`MENU-INV-010`)!
- **Acceptance Criteria**:
  1. Register dedicated routes in `app.routes.ts` and `ErpShellComponent` (`Alt+G` overlay host) for `movement-analysis`, `inventory-registers` (`STOCK_TRANSFERS`, `PHYSICAL_STOCK`), `bills-pending`, `stock-category-summary`, and `bom-cost-estimation` (and make `DayBookComponent` honor `?category=` as well!).
  2. Point `D -> I -> G` (`Stock Group Summary`), `D -> E -> C` (`Stock Category Summary`), and `D -> E -> B` (`BOM Cost Estimation`) to real live Inventory Reports (never Master CRUD), and wire `StockSummaryComponent.ngOnInit` to read `?kind=SALES_ORDER|PURCHASE_ORDER`, `?tab=`, `?stockGroupId=`, and `?view=`.

#### `GAP-W4-WEB-005` [P1 | `MISSING` — `StockSummaryComponent` Missing `F4`–`F8`, `Alt+C`/`A`/`N`/`D`, `Alt+R`/`U`/`Ctrl+U`, `Space`, `Alt+S`, `Alt+W`, `Ctrl+J`, 4-Level Monthly Drill-Down, `Expiring Soon` Bucket & Multi-Tab Keyboard Nav]
- **Spec IDs**: `WF-INV-006`, `WF-INV-007`, `KEY-INV-014..032`
- **Evidence Citations**:
  - `ui/src/app/features/inventory/stock-summary.component.ts:114-211, 635-644, 751-800, 1399-1457, 1655-1749` (Only binds `Alt+F1`, `Ctrl+B`, `Alt+F2`, `Ctrl+P`, `Esc`, and `ArrowUp`/`ArrowDown`/`Enter` on `STOCK_SUMMARY`/`MOVEMENT_ANALYSIS` ONLY — zero keyboard nav on `GODOWN_SUMMARY`, `BATCH_AGEING`, `OPEN_ORDERS`! Zero `F4` Switch Group, `F5` Item-wise flat, `F6` Monthly Summary drill-down, `F7` Show Profit / GP %, `F8` All Orders, `Alt+C`/`Alt+A`/`Alt+N`/`Alt+D` Comparative/Auto Columns, `Alt+R`/`Alt+U`/`Ctrl+U` Line Hide/Restore with subtotal recalc, `Space`/`Ctrl+Space` multi-select, `Alt+S` Stock Query jump, `Alt+W` Pre-Close Order modal, `Ctrl+J` Exceptions jump; `BATCH_AGEING` has only `EXPIRED`/`Active` without `EXPIRING_SOON`/`FRESH` buckets; `Ctrl+B` modal lacks Market/NRV, Show Profit, Include Optional, Preclosed Orders Only, and `KEY-001` action-letter badges!)
- **Acceptance Criteria**:
  1. Implement the complete 4-level keyboard drill-down (`Stock Summary -> Stock Group -> Stock Item Monthly [F6] -> Voucher Register -> Voucher Alteration`, `Backspace`/`Esc` step-up preserving cursor).
  2. Bind and render `F4` (Switch Group/Item/Godown/Party), `F5` (Item-wise flat), `F6` (Monthly / Order Ageing), `F7` (Show Profit: COGS, GP, GP %), `F8` (All Orders vs Pending), `Alt+C`/`Alt+A`/`Alt+N`/`Alt+D` (live server-fetched Comparative & Auto Valuation/Period Columns), `Space`/`Ctrl+Space`, `Alt+R`/`Alt+U`/`Ctrl+U` (live `ExactDecimal` subtotal recalculation), `Alt+S` (Stock Query for highlighted item), `Alt+W` (Pre-Close Order modal with qty + reason calling `POST /orders/{id}/preclose`), `Ctrl+J` (Negative Stock Exceptions), and full `KEY-001` `Ctrl+B` Basis of Values modal.
  3. Enable full `ArrowUp`/`ArrowDown`/`Enter` keyboard navigation on ALL inventory report tabs and add `EXPIRED` / `EXPIRING_SOON` / `FRESH` filter badges & summary counts on Batch Ageing.

#### `GAP-W4-WEB-006` [P1 | `PARTIAL` / `BEHAVIOR_DRIFT` — 360° Stock Query Drops Half of Server Payload, `Alt+S` Overlay Drops Focused `stockItemId`, & Missing `F4` Item Switcher]
- **Spec IDs**: `WF-INV-008`, `MENU-INV-013`, `KEY-INV-014`, `KEY-INV-017`
- **Evidence Citations**:
  - `ui/src/app/features/reports/reports.models.ts:377-402`, `ui/src/app/features/reports/reports.service.ts:917-972`, `ui/src/app/features/reports/account-books-and-exceptions.component.ts:460-538` (Drops `standardCost`, `standardSellingPrice`, `hsnSacCode`, `gstRatePct`, `stockGroupName`, `stockCategoryName`, `marketValuationMethod`, `lastPurchaseDate`/`Qty`, `lastSalesDate`/`Qty`, batch `mfgDate`/`expiryDate`/`expired`, entire `movements` list, pending orders, and same-category alternatives!)
  - `ui/src/app/features/vouchers/voucher-grid.component.ts:4570-4576` & `ui/src/app/shell/erp-shell.component.ts:786-797` (`openStockQueryOverlay()` pushes `params: {}` instead of active row's `stockItemId`, and `ErpShellComponent` never forwards `frame.params['stockItemId']` to `AccountBooksAndExceptionsComponent`!)
- **Acceptance Criteria**:
  1. Map and render ALL 360° Stock Query sections in `AccountBooksAndExceptionsComponent`: Master/HSN/GST/Costing/Market Valuation/Standard Cost & Price card, Balance & Available-to-Promise KPIs, Last Purchase & Last Sale details (clickable/Enter-drillable to voucher), Godown & Batch table (with Mfg/Expiry/Status), Pending Sales & Purchase Orders table, Same-Category Alternatives table (`Enter` pivots Stock Query to selected alternative!), and Recent Movements table (`Enter` opens voucher).
  2. Forward active row's `stockItemId` via `Alt+S` from both `VoucherGridComponent` and `StockSummaryComponent` into `ErpShellComponent` overlay and `AccountBooksAndExceptionsComponent`, and bind `F4` inside Stock Query to switch Stock Item.

#### `GAP-W4-WEB-007` [P2 | `PARTIAL` — Non-Storage Parent Godowns Not Filtered Out in Voucher Godown Pickers]
- **Spec IDs**: `WF-INV-003`, `WF-INV-004`
- **Evidence Citations**:
  - `ui/src/app/features/vouchers/godown-batch-popover.component.ts` & `ui/src/app/features/vouchers/voucher-grid.component.ts:741` (Lists every godown from `inventoryStore.godowns()` including parent godowns with `allowStorageOfMaterials === false`).
- **Acceptance Criteria**:
  - Filter voucher godown selectors strictly to `g.allowStorageOfMaterials !== false` (displaying storage-eligible godowns only).

---

### Layer C — Swing Desktop (`moneycraft-target/desktop/`) — Owner: `mc-swing-desktop-engineer`

#### `GAP-W4-SWG-001` [P0 | `BEHAVIOR_DRIFT` — ALL Swing Inventory Reports Collapse to 1 Bogus `0.00` Row, `MOVEMENT_ANALYSIS` Always HTTP 400s, `SALES_ORDERS`/`PURCHASE_ORDERS` Always HTTP 422s, & 6 Routes Call Wrong Endpoints]
- **Spec IDs**: `WF-INV-006`, `WF-INV-007`, `WF-INV-008`, `MENU-INV-001..014`, `ORACLE-INV-001..002`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/ReportsWorkbenchPanel.java:1061-1097, 1166-1183, 1533-1547, 1588-1638`:
    - `REPORT:STOCK_SUMMARY` (`1089-1097`) calls `populateGenericReportJson` (`1588-1617`) on a JSON object `{groups, items, ...}` -> collapses ENTIRE Stock Summary to **1 bogus row** reading non-existent keys `"widgetFifoClosingQty"`/`"widgetAvgClosingValue"` -> **`0.00 | 0.00 | 0.00`**!
    - `INV_BOOK:MOVEMENT_ANALYSIS` (`1065`) calls `api.getMovementAnalysisReport(companyId, null, from, to)` -> **ALWAYS HTTP 400** (required `stockItemId` missing)!
    - `INV_BOOK:SALES_ORDERS` & `INV_BOOK:PURCHASE_ORDERS` (`1079-1084`) pass `"SALES"` / `"PURCHASE"` instead of `"SALES_ORDER"` / `"PURCHASE_ORDER"` -> **ALWAYS HTTP 422 `MC-INV-INVALID-ORDER-TYPE`**!
    - `INV_BOOK:ITEM_MONTHLY`, `INV_BOOK:GROUP_SUMMARY`, `INV_BOOK:STOCK_TRANSFERS`, `INV_BOOK:PHYSICAL_STOCK` (`1089`) ALL fall through to `getStockSummaryReport` -> collapsed 1 row!
    - `INV_STMT:CATEGORY_SUMMARY` & `INV_STMT:BOM_ESTIMATION` (`1175`) BOTH fall through to `getGodownSummaryReport` -> collapsed 1 row!
    - `INV_STMT:GODOWN_SUMMARY` (`1179`) & `INV_BOOK:BATCH_AGEING` (`1074`) pass JSON objects to `populateGenericReportJson` -> collapsed 1 row `0.00`!
    - `INV_STMT:STOCK_QUERY` (`1166-1174, 1533-1547`) calls `getStockQueryReport(companyId, null, ...)` (zero item selector!) and collapses the entire 360° report into **1 single row**, dropping `lastPurchase`, `lastSale`, `standardCost`, `standardSellingPrice`, `godownBatchBreakup`, `movements`, pending orders, and same-category items!
    - `seedOfflineDefaultsForRoute` (`1619-1638`) seeds hardcoded fake `Widget-FIFO 1340.00` / `Widget-AVG 1143.04` rows masking live load errors!
- **Acceptance Criteria**:
  1. Replace `populateGenericReportJson` fallback for ALL 14 inventory routes with dedicated, strongly typed multi-row renderers matching live server JSON contracts (Stock Summary groups + items + Grand Total footer, Stock Item Monthly 12-month grid, Stock Transfers Register, Physical Stock Register, 4-mode Movement Analysis, Batch Ageing with `EXPIRED`/`EXPIRING_SOON`/`FRESH` badges, Sales/Purchase Order Outstandings using canonical `"SALES_ORDER"`/`"PURCHASE_ORDER"`, Sales/Purchase Bills Pending, Hierarchical Godown Summary, Stock Category Summary, full multi-section 360° Stock Query with `F4` Stock Item selector, and BOM Cost Estimation).
  2. Remove fake hardcoded `Widget-FIFO`/`Widget-AVG` offline default rows when connected to a company, showing explicit empty state `"No matching records"` or truthful API error banners.
  3. Verify `REPORT:STOCK_SUMMARY` renders exact Golden Vector B rows (`Widget-FIFO: 11 NOS @ 121.82 = 1340.00`, `Widget-AVG: 11 NOS @ 103.91 = 1143.04`, `Electronics: 2483.04`) with **`₹ 0.00` variance**.

#### `GAP-W4-SWG-002` [P0 | `MISSING` — Swing `VoucherEntryPanel` Hardcodes `orderRefNo`/`trackingNo`/`linkedInwardAllocationId` to `null` & Has Zero Open Order / Tracking Picker]
- **Spec IDs**: `WF-INV-001`, `WF-INV-002`, `KEY-INV-012`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/VoucherEntryPanel.java:1080-1103, 1811-1832` (`buildItemInvoiceLines` hardcodes `orderRefNo = null`, `trackingNo = null`, `linkedInwardAllocationId = null`; `hydrateFromVoucher` drops all three on load; zero Open Order / Tracking picker button, modal, or `DesktopApiClient.listOpenOrders` call!)
- **Acceptance Criteria**:
  1. Add `Order No.`, `Tracking No.`, and `Due On` fields/columns on Item Invoice / Order / Delivery Note / Receipt Note / Rejections grids plus Debit Note inward-bill linkage (`linkedInwardAllocationId`), persisted in `buildItemInvoiceLines` and restored in `hydrateFromVoucher`.
  2. Wire a keyboard-first **Link Open Order / Pending Tracking (`Alt+Shift+O`)** modal calling `DesktopApiClient.listOpenOrders(companyId, canonicalOrderType, partyLedgerId)` with `ArrowUp`/`ArrowDown`/`Space`/`Enter`/`Esc`, copying `orderRefNo`, `trackingNo`, pending qty, rate, and discount onto the item grid.

#### `GAP-W4-SWG-003` [P0 | `MISSING` — Swing BOM Manufacturing Journal (`Alt+F7 -> Ctrl+H`) Is a Dead Cosmetic Header That NEVER Calls `previewManufacturingBom`]
- **Spec IDs**: `WF-INV-004`, `KEY-INV-009`, `KEY-INV-010`, `KEY-INV-013`, `ORACLE-INV-004`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/VoucherEntryPanel.java:438-444, 1055-1057, 2748-2759, 3116` (`buildManufacturingHeader` adds `finishedProductCombo`, `bomCombo`, `mfgQtyField` with **zero action listeners, zero Target Godown picker, zero "Expand BOM Preview" button, zero Co-Products/Scrap pane, zero Additional Costs pane, zero Effective Unit Rate summary**; `DesktopApiClient.previewManufacturingBom` has **ZERO callers** across the entire `desktop/` module; `toWirePersistedView` downgrades `MANUFACTURING_JOURNAL` -> `"ITEM_INVOICE"`, and `hydrateFromVoucher` resets to `MODE_STOCK_JOURNAL`!)
- **Acceptance Criteria**:
  1. Wire `finishedProductCombo`, `bomCombo`, `targetGodownCombo`, `mfgQtyField` (`Enter`), and `Expand BOM Preview [Alt+B]` button to live `DesktopApiClient.previewManufacturingBom(companyId, request)`.
  2. Auto-populate Source (`RAW_MATERIAL` `OUTWARD`), Destination (primary Finished Good `INWARD` + all `CO_PRODUCT`/`BY_PRODUCT`/`SCRAP` rows `INWARD`), editable **Additional Manufacturing Costs** table, and exact `BigDecimal` `Components Cost / Additional Cost / Scrap Deduction / Effective Total Cost / Effective Unit Rate` summary banner.
  3. Send `persistedView = "MANUFACTURING_JOURNAL"` (plus `bomId` & `manufacturingAdditionalCosts`) on save and restore full Manufacturing Journal state on `hydrateFromVoucher`.

#### `GAP-W4-SWG-004` [P0 | `BEHAVIOR_DRIFT` — Swing Physical Stock (`Ctrl+F7`) Renders Generic Commercial Invoice Grid & Submits Raw Qty as Unconditional `INWARD` Addition]
- **Spec IDs**: `WF-INV-005`, `KEY-INV-011`, `ORACLE-INV-004`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/VoucherEntryPanel.java:80-83, 873-875, 1782` (`INWARD_STOCK_CATEGORIES` includes `"PHYSICAL_STOCK"`; renders `CARD_ITEM` commercial invoice table with Rate/Disc/HSN/GST/Additional Tax Ledgers; zero live book stock preview, zero surplus/shortage variance, rejects `0` physical count!)
- **Acceptance Criteria**:
  1. Add a dedicated `CARD_PHYSICAL_STOCK` canvas in `VoucherEntryPanel` with columns `Stock Item` | `Godown` | `Batch / Lot` | `Book Stock (System)` | `Physical Count (Actual >= 0)` | `Variance (+/-)` | `Est. Variance Value (₹)` hydrated live via `POST /vouchers/physical-stock-preview`.
  2. Submit `physicalCountedQty` (allowing `0`) cleanly and render Book/Physical/Variance columns when altering a saved Physical Stock voucher.

#### `GAP-W4-SWG-005` [P0 | `MISSING` — Swing Stock Summary & Inventory Reports Lack Multi-Level Drill-Down, `F4`–`F8`, `Alt+F1`, Real `Alt+C`/`A`/`N`/`D`, `Alt+R`/`U`/`Ctrl+U`, `Space`, `Alt+S`, `Alt+W`, & Valuation `Ctrl+B` Modal]
- **Spec IDs**: `WF-INV-006`, `WF-INV-007`, `WF-INV-008`, `KEY-INV-014..032`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:6986-6989, 7171-7231` (`report.addColumn` and `report.autoColumn` only increment fake integer `comparativeColumnCount++` without modifying the table or calling the server!; `grid.selectRow`/`selectAll`/`removeLine`/`restoreLine`/`restoreAllLines` check `VIEW_DAY_BOOK` ONLY and are dead no-ops on `VIEW_REPORTS_EXPLORER`!; `report.basisOfValues` at `7226` opens plain Date Filter modal with zero Valuation Method / NRV / Profit / Optional / Preclosed controls!)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/ReportsWorkbenchPanel.java:177-185, 282-303` (`Enter` only handles `rowVoucherIds` — zero drill-down from Stock Group -> Stock Item -> Monthly Summary -> Voucher Register -> Voucher Alteration, zero `Backspace` step-up, zero `Alt+W` Pre-Close Order modal, zero `Alt+S` Stock Query jump!)
- **Acceptance Criteria**:
  1. Implement full 4-level keyboard drill-down stack in `ReportsWorkbenchPanel` (`Stock Summary -> Stock Group -> Stock Item Monthly [F6] -> Voucher Register -> Voucher Alteration`, `Backspace`/`Esc` step-up preserving cursor).
  2. Implement real `F4` (Switch Group/Item/Godown/Party), `F5` (Item-wise flat), `F6` (Monthly / Order Ageing), `F7` (Show Profit: COGS, GP, GP %), `F8` (All Orders), `Alt+F1` (Detailed/Condensed), `Alt+C`/`Alt+A`/`Alt+N`/`Alt+D` (real server-backed Comparative & Auto Valuation/Period Columns added dynamically to `JTable`!), `Space`/`Ctrl+Space` + `Alt+R`/`Alt+U`/`Ctrl+U` (live `BigDecimal` subtotal recalculation in `ReportsWorkbenchPanel`), `Alt+S` (jump to 360° Stock Query for highlighted item), `Alt+W` (Pre-Close Order modal calling `POST /orders/{id}/preclose`), and real `Ctrl+B` Basis of Values dialog (Valuation Override / NRV / Show Profit / Include Optional / Preclosed Only).

#### `GAP-W4-SWG-006` [P1 | `MISSING` — `DesktopApiClient` Missing Wave 4 Query Parameters & Inventory Supply-Chain Endpoints]
- **Spec IDs**: `WF-INV-001..009`, `MENU-INV-001..015`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/DesktopApiClient.java:2534-2546, 2793-2872` (`getStockSummaryReport` lacks `stockGroupId`, `valuationMethodOverride`, `includeOptional`, `includeZero`; `listOpenOrders` lacks `partyLedgerId`, `statusFilter`, `asOfDate`; `getBatchAgeingReport` lacks `stockItemId`, `expiringWithinDays`; ZERO client methods for `precloseOrder`, `previewPhysicalStock`, `getStockItemMonthly`, `getBillsPending`, `getInventoryRegister`, `getStockCategorySummary`, `getBomCostEstimation`!)
- **Acceptance Criteria**:
  - Add overloaded/extended methods in `DesktopApiClient` covering every Wave 4 endpoint and query parameter while preserving backward compatibility for all existing callers & Wave 1–3 tests.

#### `GAP-W4-SWG-007` [P1 | `BEHAVIOR_DRIFT` / `PARTIAL` — `DesktopCommandRegistry` Shortcut Drift (`Ctrl+Alt+C` vs `Alt+C`, Missing Wave 4 Report Commands) & `GodownBatchAllocationDialog` Storage Filter]
- **Spec IDs**: `KEY-INV-014..030`, `WF-INV-003`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/keyboard/DesktopCommandRegistry.java:1064-1133` (`report.addColumn` bound ONLY to `ctrl alt C`, missing canonical `alt C` in report scope; missing command registrations for `voucher.stockQuery` (`Alt+S`), `order.preclose` (`Alt+W`), `report.switchGroup` (`F4`), `report.toggleItemWise` (`F5`), `report.monthlySummary` (`F6`), `report.toggleProfit` (`F7`), `order.toggleAllOrders` (`F8`), `report.alterColumn` (`Alt+A`), `report.deleteColumn` (`Alt+D`)!)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/GodownBatchAllocationDialog.java:90-97` (Populates `godownIdByName` with all godowns without checking `g.allowStorageOfMaterials()`!)
- **Acceptance Criteria**:
  1. Register all missing Wave 4 report/inventory commands in `DesktopCommandRegistry` with canonical `DOC-59` keystrokes (including `Alt+C` in report scope alongside `Ctrl+Alt+C` alias, and `Alt+S` scoped safely so SmartFind's modal `Alt+S` scope toggle retains priority when SmartFind is open!).
  2. Filter `GodownBatchAllocationDialog` godown options strictly to `g.allowStorageOfMaterials()` (`true`).
