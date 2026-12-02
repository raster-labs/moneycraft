# MoneyCraft 1.0.0 / 1.1.0 — Wave 4 Clean-Room Menu & Keyboard Shortcut Specification (`SHORTCUT_SPEC.md`)

> **Wave**: Wave 4 — Inventory Supply Chain (O2C & P2P), BOM Manufacturing, Physical Stock, Inventory Books & Statements (`MENU-INV-*`, `KEY-INV-*`)
> **Authoritative Precedence**: [59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md) (`DOC-59`), [keyboard-shortcuts-tally-prime.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/reference_manuals/markdown/02_core_accounting_and_ux/keyboard-shortcuts-tally-prime.md), [sales-order-outstandings.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/reference_manuals/markdown/02_core_accounting_and_ux/sales-order-outstandings.md), and [brand-and-keyboard-matrix.md](file:///Users/pushparaj/projects/Money_Craft/.agents/plugins/moneycraft-erp/skills/moneycraft-stack-and-ux-standards/references/brand-and-keyboard-matrix.md)
> **Visual Keycap Grammar (`DOC-59 §1.1`)**:
> - Plain Key (`F4`, `F5`, `F6`, `F7`, `Enter`, `Space`, `Esc`): no underline
> - Single Underline `_X_`: `Alt + X` (e.g., `_F1_` = `Alt+F1`, `_C_` = `Alt+C`, `_W_` = `Alt+W`, `_S_` = `Alt+S`)
> - Double Underline `=X=`: `Ctrl + X` (e.g., `=B=` = `Ctrl+B`, `=H=` = `Ctrl+H`, `=U=` = `Ctrl+U`, `=J=` = `Ctrl+J`)
> - Bracketed `[X]`: `KEY-001` / `KEY-002` Modal Action Letter (strictly suppressed while a text/numeric input, combobox, or IME is active).

---

## 1. Wave 4 Menu & 3-Level Gateway Navigation Contracts (`MENU-INV-001` – `MENU-INV-015`)

| Menu ID | Gateway / `Alt+G` Path | Hotkey Path | Target Report / Surface | Web Route (`ui/`) | Swing Route (`desktop/`) | Shared Server Endpoint (`/api/v1/companies/{cid}`) |
|---|---|---|---|---|---|---|
| `MENU-INV-001` | Gateway -> `Stock Summary` | `S` | Stock Summary (Group -> Item -> Monthly -> Vouchers) | `/app/reports/stock-summary` | `REPORT:STOCK_SUMMARY` | `GET /reports/stock-summary` |
| `MENU-INV-002` | Gateway -> `Display More Reports` -> `Inventory Books` -> `Stock Item` | `D` -> `I` -> `S` | Stock Item Register (Monthly Summary -> Vouchers) | `/app/reports/stock-summary?tab=item-register` | `INV_BOOK:ITEM_MONTHLY` | `GET /reports/stock-item-monthly` |
| `MENU-INV-003` | Gateway -> `Display More Reports` -> `Inventory Books` -> `Stock Group Summary` | `D` -> `I` -> `G` | Stock Group Summary Report *(NOT Master CRUD!)* | `/app/reports/stock-summary?view=group-summary` | `INV_BOOK:GROUP_SUMMARY` | `GET /reports/stock-summary?stockGroupId=...` |
| `MENU-INV-004` | Gateway -> `Display More Reports` -> `Inventory Books` -> `Stock Transfers` | `D` -> `I` -> `T` | Stock Transfers & Manufacturing Journal Register | `/app/reports/inventory-registers?type=STOCK_TRANSFERS` *(or filtered Day Book honoring `?category=STOCK_JOURNAL`)* | `INV_BOOK:STOCK_TRANSFERS` | `GET /reports/inventory-registers?registerType=STOCK_TRANSFERS` |
| `MENU-INV-005` | Gateway -> `Display More Reports` -> `Inventory Books` -> `Physical Stock Register` | `D` -> `I` -> `P` | Physical Stock Verification Register (Book vs Count vs Variance) | `/app/reports/inventory-registers?type=PHYSICAL_STOCK` *(or filtered Day Book honoring `?category=PHYSICAL_STOCK`)* | `INV_BOOK:PHYSICAL_STOCK` | `GET /reports/inventory-registers?registerType=PHYSICAL_STOCK` |
| `MENU-INV-006` | Gateway -> `Display More Reports` -> `Inventory Books` -> `Movement Analysis` | `D` -> `I` -> `M` | Movement Analysis (Stock Group / Stock Item / Party / Transfer) | `/app/reports/movement-analysis` *(MUST be routed in `app.routes.ts`!)* | `INV_BOOK:MOVEMENT_ANALYSIS` | `GET /reports/movement-analysis` *(supports `groupBy` when `stockItemId` omitted!)* |
| `MENU-INV-007` | Gateway -> `Display More Reports` -> `Inventory Books` -> `Batch Ageing & Expiry` | `D` -> `I` -> `B` | Batch Ageing & Expiry (`Expired` / `Expiring Soon` / `Fresh`) | `/app/reports/batch-ageing` | `INV_BOOK:BATCH_AGEING` | `GET /reports/batch-ageing` |
| `MENU-INV-008` | Gateway -> `Display More Reports` -> `Inventory Books` -> `Sales Order Outstandings` | `D` -> `I` -> `O` | Sales Order Outstandings (honoring `SALES_ORDER` filter + `Alt+W` Pre-Close) | `/app/reports/open-orders?kind=SALES_ORDER` *(MUST read `?kind=`!)* | `INV_BOOK:SALES_ORDERS` *(MUST send `orderType=SALES_ORDER`!)* | `GET /orders/open?orderType=SALES_ORDER` |
| `MENU-INV-009` | Gateway -> `Display More Reports` -> `Inventory Books` -> `Purchase Order Outstandings` | `D` -> `I` -> `U` | Purchase Order Outstandings (honoring `PURCHASE_ORDER` filter + `Alt+W` Pre-Close) | `/app/reports/open-orders?kind=PURCHASE_ORDER` *(MUST read `?kind=`!)* | `INV_BOOK:PURCHASE_ORDERS` *(MUST send `orderType=PURCHASE_ORDER`!)* | `GET /orders/open?orderType=PURCHASE_ORDER` |
| `MENU-INV-010` | Gateway -> `Display More Reports` -> `Inventory Books` -> `Sales / Purchase Bills Pending` | `D` -> `I` -> `R` / `E` | Sales Bills Pending & Purchase Bills Pending (Delivered-Not-Billed & Billed-Not-Delivered) | `/app/reports/bills-pending?side=SALES` / `PURCHASE` | `INV_BOOK:SALES_BILLS_PENDING` / `INV_BOOK:PURCHASE_BILLS_PENDING` | `GET /reports/bills-pending?side=SALES\|PURCHASE` |
| `MENU-INV-011` | Gateway -> `Display More Reports` -> `Statements of Inventory` -> `Godown Summary` | `D` -> `E` -> `G` | Hierarchical Godown / Location Summary + Drill-Down | `/app/reports/godown-summary` | `INV_STMT:GODOWN_SUMMARY` | `GET /reports/godown-summary` |
| `MENU-INV-012` | Gateway -> `Display More Reports` -> `Statements of Inventory` -> `Stock Category Summary` | `D` -> `E` -> `C` | Stock Category Summary Report *(NOT Master CRUD!)* | `/app/reports/stock-category-summary` | `INV_STMT:CATEGORY_SUMMARY` | `GET /reports/stock-category-summary` |
| `MENU-INV-013` | Gateway -> `Display More Reports` -> `Statements of Inventory` -> `Stock Query` | `D` -> `E` -> `Q` | 360° Stock Query (Val, Last Pur/Sale, Std Cost/Price, Godowns, Batches, Pending Orders, Same-Category Alternatives, Movements) | `/app/reports/stock-query` | `INV_STMT:STOCK_QUERY` | `GET /reports/stock-query?stockItemId=...` |
| `MENU-INV-014` | Gateway -> `Display More Reports` -> `Statements of Inventory` -> `BOM Cost Estimation` | `D` -> `E` -> `B` | BOM Cost Estimation Report *(NOT Stock Item Master CRUD!)* | `/app/reports/bom-cost-estimation` | `INV_STMT:BOM_ESTIMATION` | `GET /reports/bom-cost-estimation` |
| `MENU-INV-015` | Gateway -> `Display More Reports` -> `Exception Reports` -> `Negative Stock` | `D` -> `X` -> `S` *(or `Ctrl+J`)* | Negative Stock Exceptions (Negative Qty, Rate & Shortage Value) | `/app/reports/exceptions?type=NEGATIVE_STOCK` | `EXCEPTION:NEGATIVE_STOCK` | `GET /reports/exceptions?type=NEGATIVE_STOCK` |

---

## 2. Master Keyboard Shortcut Matrix (`KEY-INV-001` – `KEY-INV-032`)

### 2A. Inventory & Supply-Chain Voucher Entry Shortcuts (`KEY-INV-001` – `KEY-INV-014`)

| Key ID | Command ID | Action | Ref 7.2 Key | Visual Cap | Web Binding (`ui/`) | Swing Binding (`desktop/`) | Active Scope & Input Guard |
|---|---|---|---|---|---|---|---|
| `KEY-INV-001` | `voucher.salesOrder` | Open Sales Order (`SALES_ORDER`) | `Ctrl+F8` | `=F8=` | `Ctrl+F8` / `Alt+Shift+8` | `Ctrl+F8` | `VOUCHER_ENTRY`; `preventDefault()`; sets `posting_nature = 'NORMAL'`, enables `Order No.` & `Due On` fields. |
| `KEY-INV-002` | `voucher.purchaseOrder` | Open Purchase Order (`PURCHASE_ORDER`) | `Ctrl+F9` | `=F9=` | `Ctrl+F9` / `Alt+Shift+9` | `Ctrl+F9` | `VOUCHER_ENTRY`; `preventDefault()`; sets `posting_nature = 'NORMAL'`, enables `Order No.` & `Due On` fields. |
| `KEY-INV-003` | `voucher.deliveryNote` | Open Delivery Note (`DELIVERY_NOTE`) | `Alt+F8` | `_F8_` | `Alt+F8` | `Alt+F8` | `VOUCHER_ENTRY`; `OUTWARD` stock + `Order No.` picker + `Tracking No.` entry. |
| `KEY-INV-004` | `voucher.receiptNote` | Open Receipt Note (`RECEIPT_NOTE`) | `Alt+F9` | `_F9_` | `Alt+F9` | `Alt+F9` | `VOUCHER_ENTRY`; `INWARD` stock + `Order No.` picker + `Tracking No.` entry. |
| `KEY-INV-005` | `voucher.rejectionsOut` | Open Rejections Out (`REJECTIONS_OUT`) | `Ctrl+F5` | `=F5=` | `Ctrl+F5` / `Alt+Shift+5` | `Ctrl+F5` | `VOUCHER_ENTRY`; `OUTWARD` pre-invoice supplier rejection linked to `Tracking No.` / `Order No.`. |
| `KEY-INV-006` | `voucher.rejectionsIn` | Open Rejections In (`REJECTIONS_IN`) | `Ctrl+F6` | `=F6=` | `Ctrl+F6` / `Alt+Shift+6` | `Ctrl+F6` | `VOUCHER_ENTRY`; `INWARD` pre-invoice customer rejection linked to `Tracking No.` / `Order No.`. |
| `KEY-INV-007` | `voucher.debitNote` | Open Debit Note (`DEBIT_NOTE`) | `Alt+F5` | `_F5_` | `Alt+F5` | `Alt+F5` | `VOUCHER_ENTRY`; `OUTWARD` Purchase Return + inward bill cost-layer linkage (`linkedInwardAllocationId`). |
| `KEY-INV-008` | `voucher.creditNote` | Open Credit Note (`CREDIT_NOTE`) | `Alt+F6` | `_F6_` | `Alt+F6` | `Alt+F6` | `VOUCHER_ENTRY`; `INWARD` Sales Return. |
| `KEY-INV-009` | `voucher.stockJournal` | Open Stock / Manufacturing Journal (`STOCK_JOURNAL`) | `Alt+F7` | `_F7_` | `Alt+F7` | `Alt+F7` | `VOUCHER_ENTRY`; defaults to two-pane Transfer (`STOCK_JOURNAL`). |
| `KEY-INV-010` | `voucher.changeMode` | Toggle Stock Journal Transfer ↔ BOM Manufacturing Journal | `Ctrl+H` | `=H=` | `Ctrl+H` / `Alt+H` | `Ctrl+H` / `Alt+H` | `VOUCHER_ENTRY` (`STOCK_JOURNAL`); toggles `STOCK_JOURNAL` ↔ `MANUFACTURING_JOURNAL`, revealing BOM Header + Co-Products/Scrap + Additional Costs. |
| `KEY-INV-011` | `voucher.physicalStock` | Open Physical Stock Verification (`PHYSICAL_STOCK`) | `Ctrl+F7` | `=F7=` | `Ctrl+F7` / `Alt+Shift+7` | `Ctrl+F7` | `VOUCHER_ENTRY`; opens Book Stock vs Physical Count vs Surplus/Shortage Delta canvas (allows `0` physical count!). |
| `KEY-INV-012` | `voucher.linkOpenOrder` | Open Pending Order / Tracking Picker Modal | *(Action button + hotkey)* | `_L_` *(in Inv header)* | `Alt+Shift+O` *(+ header button)* | `Alt+Shift+O` *(+ header button)* | `VOUCHER_ENTRY` (`DELIVERY_NOTE`, `RECEIPT_NOTE`, `SALES`, `PURCHASE`, `REJECTIONS_*`, `DEBIT_NOTE`, `CREDIT_NOTE`); full `ArrowUp`/`ArrowDown`/`Space`/`Enter`/`Esc` keyboard modal. |
| `KEY-INV-013` | `voucher.expandBomPreview` | Trigger Live BOM Explosion & Landed Cost Preview | `Enter` *(in Mfg Qty)* / Button | `Enter` | `Enter` on `Qty to Manufacture` + `Alt+B` | `Enter` on `Qty to Manufacture` + `Alt+B` | `VOUCHER_ENTRY` (`MANUFACTURING_JOURNAL`); calls `POST /vouchers/manufacturing-preview` and populates Raw Materials (`OUTWARD`), Finished Good (`INWARD`), Co-Products/By-Products/Scrap (`INWARD`), and Additional Manufacturing Expenses. |
| `KEY-INV-014` | `voucher.stockQuery` | Open 360° Stock Query for Focused Stock Item | `Alt+S` | `_S_` | `Alt+S` | `Alt+S` | `VOUCHER_ENTRY` & `INVENTORY_REPORTS`; opens 360° Stock Query pre-targeted to focused row's `stockItemId` (non-destructive overlay in `Alt+G` stack!). |

### 2B. Stock Summary, Inventory Books & Statements Shortcuts (`KEY-INV-015` – `KEY-INV-032`)

| Key ID | Command ID | Action | Ref 7.2 Key | Visual Cap | Web Binding (`ui/`) | Swing Binding (`desktop/`) | Active Scope & Input Guard |
|---|---|---|---|---|---|---|---|
| `KEY-INV-015` | `report.toggleDetailed` | Toggle Detailed / Condensed View | `Alt+F1` / `Alt+F5` | `_F1_` | `Alt+F1` / `Shift+F1` | `Alt+F1` / `Alt+F5` | `INVENTORY_REPORTS` (Stock Summary, Godown Summary, Stock Category Summary, BOM Cost Estimation, Registers); expands Opening/Inward/Outward/Closing & child items/components. |
| `KEY-INV-016` | `report.changePeriod` | Change Report Period (`From` → `To` / `As Of`) | `Alt+F2` | `_F2_` | `Alt+F2` | `Alt+F2` | `INVENTORY_REPORTS`; opens `context.dateDialog` (`Apply [A/a]`, `Close [C/c]`). |
| `KEY-INV-017` | `report.switchGroup` | Switch Stock Group / Stock Item / Godown / Party Filter | `F4` | `F4` | `F4` | `F4` | `INVENTORY_REPORTS` (suppressed in inputs); Stock Summary -> Group picker; Stock Query / Movement / Item Register / Batch Ageing -> Stock Item picker; Godown Summary -> Godown picker; Order Outstandings -> Party/Group picker. |
| `KEY-INV-018` | `report.toggleItemWise` | Toggle Item-Wise Flat View ↔ Stock Group Hierarchy | `F5` | `F5` | `F5` *(with `preventDefault()`!)* | `F5` | `STOCK_SUMMARY`, `ORDER_OUTSTANDINGS` (suppressed in inputs); flattens or re-groups by Stock Group. |
| `KEY-INV-019` | `report.monthlySummary` | Open Stock Item Monthly Summary / Age-Wise Orders | `F6` | `F6` | `F6` | `F6` | `STOCK_SUMMARY` / `ITEM_REGISTER` -> Monthly (`Apr..Mar`) summary for focused item; `ORDER_OUTSTANDINGS` -> Age-Wise Ageing Analysis (`0-30`, `31-60`, `61-90`, `>90`). |
| `KEY-INV-020` | `report.toggleProfit` | Show / Hide Gross Profit (COGS, Gross Profit, GP %) | `F7` | `F7` | `F7` | `F7` | `STOCK_SUMMARY` / `STOCK_GROUP_SUMMARY`; appends Consumption Cost (COGS), Gross Profit, and Gross Profit % columns (`BigDecimal` scale 2). |
| `KEY-INV-021` | `order.toggleAllOrders` | Toggle All Orders vs Pending/Due Only | `F8` | `F8` | `F8` | `F8` | `ORDER_OUTSTANDINGS` (`Sales Order Outstandings` / `Purchase Order Outstandings`); switches between `OPEN/PARTIAL` and `ALL` (including `FULFILLED` & `PRECLOSED`). |
| `KEY-INV-022` | `report.basisOfValues` | Basis of Values (Valuation Override / NRV / Optional / Preclosed / Profit) | `Ctrl+B` | `=B=` | `Ctrl+B` | `Ctrl+B` | `INVENTORY_REPORTS`; opens `report.basisOfValues` modal with `Apply [A/a]`, `Reset [R/r]`, `Close [C/c]`. |
| `KEY-INV-023` | `report.addColumn` | New Comparative Column (Period / Valuation Method) | `Alt+C` | `_C_` | `Alt+C` | `Alt+C` *(and `Ctrl+Alt+C` alias — NEVER drop `Alt+C`!)* | `STOCK_SUMMARY`, `GODOWN_SUMMARY`, `STOCK_CATEGORY_SUMMARY`; appends real server-fetched comparative column (e.g., `FIFO` vs `AVG_COST` vs `LOWER_OF_COST_OR_NRV` or prior period). |
| `KEY-INV-024` | `report.alterColumn` | Alter Active Comparative Column | `Alt+A` | `_A_` | `Alt+A` | `Alt+A` | `STOCK_SUMMARY`, `GODOWN_SUMMARY`; edits period or valuation override of selected comparative column. |
| `KEY-INV-025` | `report.autoColumn` | Auto Column (Compare All Valuation Methods / Monthly / Quarterly) | `Alt+N` | `_N_` | `Alt+N` *(inside Report; global Calculator remains reachable via toolbar/shell)* | `Alt+N` | `STOCK_SUMMARY`, `GODOWN_SUMMARY`; generates multi-column comparison across Valuation Methods or Monthly/Quarterly periods using live server data. |
| `KEY-INV-026` | `report.deleteColumn` | Delete Added Comparative Column | `Alt+D` | `_D_` | `Alt+D` *(when comparative column > 0)* | `Alt+D` *(when comparative column > 0)* | `STOCK_SUMMARY`, `GODOWN_SUMMARY`; removes last/focused added comparative column. |
| `KEY-INV-027` | `grid.selectRow` / `grid.selectAll` | Select Focused Row / Select All Visible Rows | `Space` / `Ctrl+Space` | `Space` | `Space` / `Ctrl+Space` | `Space` / `Ctrl+Space` | All `INVENTORY_REPORTS` tables (suppressed in inputs); toggles visual row selection checkbox/highlight. |
| `KEY-INV-028` | `grid.removeLine` | Remove (Temporarily Hide) Selected / Focused Row & Recalc Totals | `Alt+R` | `_R_` | `Alt+R` | `Alt+R` | All `INVENTORY_REPORTS` tables (suppressed in inputs); pure session view filter (zero DB mutation), recomputes Group & Grand Totals with `ExactDecimal`/`BigDecimal`. |
| `KEY-INV-029` | `grid.restoreLine` / `grid.restoreAllLines` | Restore Last Hidden Line (LIFO) / Restore All Hidden Lines | `Alt+U` / `Ctrl+U` | `_U_` / `=U=` | `Alt+U` / `Ctrl+U` *(preventDefault blocks view-source)* | `Alt+U` / `Ctrl+U` | All `INVENTORY_REPORTS` tables; restores hidden rows and recalculates totals. |
| `KEY-INV-030` | `order.preclose` | Pre-Close Highlighted Open Order Line | `Alt+W` | `_W_` | `Alt+W` | `Alt+W` | `ORDER_OUTSTANDINGS` (and `DELIVERY_NOTE`/`RECEIPT_NOTE` open-order picker); opens Pre-Close modal (`precloseQty`, mandatory `reason`, `Pre-Close [P/p]`, `Close [C/c]`) calling `POST /orders/{orderAllocationId}/preclose`. |
| `KEY-INV-031` | `report.exceptions` | Jump to Exception Reports (`Negative Stock`) | `Ctrl+J` | `=J=` | `Ctrl+J` | `Ctrl+J` | `INVENTORY_REPORTS`; opens `Exception Reports -> Negative Stock`. |
| `KEY-INV-032` | `report.drillDown` / `report.stepUp` / `report.explodeRow` | Drill Down (`Enter`) / Step Up (`Backspace`/`Esc`) / Explode Single Row (`Shift+Enter`) | `Enter` / `Backspace` / `Shift+Enter` | `Enter` / `Shift+Enter` | `Enter` / `Backspace` / `Shift+Enter` | `Enter` / `Backspace` / `Shift+Enter` | All `INVENTORY_REPORTS` tables (`ArrowUp`/`ArrowDown` cursor mandatory on EVERY tab: Stock Summary, Group, Monthly, Movement, Godown, Category, Batch Ageing, Open Orders, Bills Pending, Stock Query, BOM Cost Estimation!). |

---

## 3. Escape Stack Layers & Modal Action Letters (`KEY-001` / `KEY-002`)

1. **Deterministic `Escape` Precedence (Exactly One Layer Per Press)**:
   - **Layer 1**: Close active Contextual Help (`F1`) tooltip/drawer.
   - **Layer 2**: Close open dropdown / inline `TypeaheadSelect` / `StrictMasterComboBox` popup.
   - **Layer 3**: Close topmost Inventory Modal (`order.preclose`, `report.basisOfValues`, `report.addColumn`, `context.dateDialog`, `report.output`, `openOrderLinker`, `godownBatchAllocation`).
   - **Layer 4**: Step up one drill-down level inside Inventory Reports (`Voucher Register -> Stock Item Monthly -> Stock Group -> Stock Summary`, preserving prior cursor row!) OR pop one frame of `Alt+G` stack (e.g., closing `Alt+S` Stock Query overlay back to exact voucher cell!).
   - **Layer 5**: Gateway cascade unwind (`Level 3 -> Level 2 -> Level 1`).
   - **Layer 6**: Dirty voucher guard (`editor.dirty`: `Save draft [S/s]`, `Discard [D/d]`, `Stay [T/t]`).
2. **Wave 4 Modal Action-Letter Contracts (`en-GB`, Case-Insensitive Pairs, Safe Initial Focus)**:
   - `report.basisOfValues` (`Ctrl+B`): `Apply [A/a]`, `Reset [R/r]`, `Close [C/c]` — initial focus on Valuation Method select; `Esc` = `Close`.
   - `report.addColumn` (`Alt+C` / `Alt+A`): `Add / Apply [A/a]`, `Close [C/c]` — initial focus on Period/Method input; `Esc` = `Close`.
   - `order.preclose` (`Alt+W`): `Pre-Close [P/p]`, `Close [C/c]` — initial focus on `Pre-Close Qty` input (safe destructive submit requires explicit `Reason`); `Esc` = `Close`.
   - `voucher.openOrderPicker`: `Apply Selected [A/a]`, `Close [C/c]` — initial focus on order list (`ArrowUp`/`ArrowDown` + `Space` toggle + `Enter` apply); `Esc` = `Close`.
   - `context.dateDialog` (`Alt+F2`): `Apply [A/a]`, `Close [C/c]`.
   - `report.output` (`Ctrl+P` / `Alt+P`): `Print [P/p]`, `Export PDF [E/e]`, `Close [C/c]` — initial focus on `Close`.
