# MoneyCraft 1.0.0 / 1.1.0 — Wave 2 Clean-Room Menu & Keyboard Shortcut Specification (`SHORTCUT_SPEC.md`)

> **Wave**: Wave 2 — Accounting, Inventory & Statutory Masters Lifecycle, Chart of Accounts (`H`) & Inline Master Shortcuts
> **Authoritative Sources**: `59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md` (`DOC-59`), `TALLY_PARITY_BENCHMARK.md` (`DOC-TPB`), `45_INITIAL_BROWSER_ACTION_CONTRACT.md` (`DOC-45`), `MoneyCraft_Java_Swing_Client_v1.0.0/02_CLIENT_SPECIFICATION.md` + `keyboard_surface_matrix.csv` (`DOC-SWG-02`), `reference_manuals/markdown/02_core_accounting_and_ux/*`, `03_inventory_management/*`, `04_statutory_gst_and_audit/*`, and `windows_lab_oracles/synthetic/validation_errors/02_missing_ledger_error.xml` (`ORACLE-VAL-02`).

---

## 1. Wave 2 Master Lifecycle & Inline Shortcuts (`KEY-MST-001` – `KEY-MST-024`)

| Key ID | Command ID | Action | TallyPrime 7.2 Ref | Web (`ui/`) Primary | Web (`ui/`) Fallback | Swing (`desktop/`) Primary | Scope / Context | Guard / Collision & Behavior Rules |
|---|---|---|---|---|---|---|---|---|
| `KEY-MST-001` | `gateway.create` | Open Master Creation Menu (`Create`) | `C` (Gateway L1) | `C` | Arrow + `Enter` | `C` | Gateway L1 | Opens L2 `Accounting` / `Inventory` / `Statutory` / `Payroll` Create tree (`?mode=create` / `MASTER_CREATE:*`); NEVER opens Alter mode |
| `KEY-MST-002` | `gateway.alter` | Open Master Alteration Menu (`Alter`) | `A` (Gateway L1) | `A` | Arrow + `Enter` | `A` | Gateway L1 | Opens L2 `Accounting` / `Inventory` / `Statutory` / `Payroll` Alter tree (`?mode=alter` / `MASTER_ALTER:*`); pre-focuses searchable master list |
| `KEY-MST-003` | `gateway.coa` | Open Chart of Accounts (`Chart of Accounts`) | `H` (Gateway L1) | `H` | Arrow + `Enter` | `H` | Gateway L1 | Opens multi-master Chart of Accounts explorer (`WF-MST-014`) |
| `KEY-MST-004` | `master.inlineCreate` / `ledger.create` | Inline Secondary Master Creation | `Alt+C` | `Alt+C` | `+ Create` dropdown option | `Alt+C` (`Ctrl+Shift+N` fallback) | Any Master Combobox (Voucher, Master, Popover, BOM, Price List) | Captures typed seed text + calling cell handle; opens `SecondaryMasterModal` in `CREATE` mode (`MODAL` scope); supports nested `Alt+C`; on save binds new `(id, name)` into calling cell & restores focus |
| `KEY-MST-005` | `master.inlineAlter` / `voucher.inlineAlter` | Inline Secondary Master Alteration | `Ctrl+Enter` | `Ctrl+Enter` | Context button | `Ctrl+Enter` (`Ctrl+Shift+Enter` fallback) | Any Master Combobox with selected/highlighted master (or CoA row) | Hydrates master via live `GET`; opens `SecondaryMasterModal` in `ALTER` mode (`PUT` + `If-Match`); on save updates store, **refreshes calling cell label even when `id` is unchanged**, recomputes dependent GST/pricing, & restores focus |
| `KEY-MST-006` | `master.accept` / `screen.accept` | Accept & Persist Active Master or Secondary Modal | `Ctrl+A` | `Ctrl+A` | `Alt+Enter` | `Ctrl+A` (non-text) / `Cmd+S` (`macOS`) / `Ctrl+S` | Active Master Workbench OR Secondary Modal OR BOM Modal | **Strict Scope Priority**: `MODAL` (BOM / Secondary Modal) > `OVERLAY` (`Alt+G` embedded master) > `SCREEN` (base workbench). Never fires underlying screen when a modal/overlay is open! |
| `KEY-MST-007` | `master.delete` | Delete Selected Unused Non-System Master | `Alt+D` | `Alt+D` | Delete button (Alter mode) | `Alt+D` (`Ctrl+Alt+D` fallback) | Any Master Workbench (Alter mode) & CoA highlighted row | Disabled on predefined system masters (`isSystemGroup`, `isSystemLedger`, `isSystemType`, `isSystemGodown`, `isBaseCurrency`, `isPrimaryCategory`). Prompts confirmation `[Y/N]`; calls real `DELETE` endpoint; displays `409`/`422` ProblemDetail if referenced/protected |
| `KEY-MST-008` | `audit.editLog` | Open Immutable MCA Rule 3(1) Edit Log | `Alt+Q` | `Alt+Q` | Edit Log button | `Alt+Q` (`Ctrl+Alt+Q` fallback) | Any Master Workbench (Alter mode) & CoA highlighted row | Queries `/edit-log/{ENTITY_TYPE}/{entityId}/versions` using the **actual selected master's entity type and UUID** (NEVER hardcoded `"VOUCHER"`!). Defaults to `Show Altered Values Only = true` |
| `KEY-MST-009` | `editLog.toggleAlteredOnly` | Toggle Edit Log `Show Altered Values Only` vs `All Fields` | `F12` (inside Edit Log) | `F12` | Header toggle button | `F12` | Inside MCA Edit Log Modal (`MODAL` scope) | Defaults to `true` on every modal open (`REF-EL`); `F12` toggles between Altered Values Only and All Snapshot Fields without opening global F12 |
| `KEY-MST-010` | `coa.toggleDetailed` / `report.toggleDetailed` | Expand / Collapse Chart of Accounts Hierarchy | `Alt+F1` | `Alt+F1` | `Shift+F1` | `Alt+F1` (`Shift+F1` fallback) | Chart of Accounts (`H`) | Expands all Account Group branches + reveals Ledgers (Detailed) or collapses to Group summary (Condensed). Search filter MUST still match Ledgers in Condensed mode! |
| `KEY-MST-011` | `coa.otherMaster` | Switch CoA Master Type (`Other Master`) | `F10` | `F10` | CoA Master-Type switcher bar | `F10` | Chart of Accounts (`H`) | Switches CoA explorer across all 10 TallyPrime master views (`Groups & Ledgers`, `Voucher Types`, `Currencies`, `Cost Categories`, `Cost Centres`, `Stock Groups`, `Stock Categories`, `Stock Items`, `Units`, `Godowns`) |
| `KEY-MST-012` | `coa.multiMasters` | Multi-Master Bulk View / Operations | `Alt+H` | `Alt+H` | Multi-Masters button | `Alt+H` | Chart of Accounts (`H`) | Opens Multi-Master Create / Alter / Credit Limits view (`DOC-59 §2.3`) |
| `KEY-MST-013` | `master.fieldNext` | Advance to Next Master Form Field | `Enter` | `Enter` (`GridCellNavDirective`) | `Tab` | `Enter` / `Tab` | Master Form Inputs | Advances sequentially through visible fields; on final field opens Accept `[Y/N]` prompt (or saves). Inside strict combobox, validates against loaded list BEFORE advancing (`KEY-MST-016`) |
| `KEY-MST-014` | `master.fieldPrev` | Move to Previous Master Form Field | `Backspace` (empty) / `Shift+Tab` | `Shift+Tab` / `Backspace` (on empty UOM/field) | `ArrowUp` (list) | `Shift+Tab` | Master Form Inputs | Allows backing up to UOM `Type` (`Simple`/`Compound`) or previous field without losing input |
| `KEY-MST-015` | `master.listNavigate` | Navigate Master List / Combobox Options | `ArrowUp` / `ArrowDown` / `Home` / `End` | `ArrowUp` / `ArrowDown` / `Home` / `End` | Type-to-filter | `ArrowUp` / `ArrowDown` / `Home` / `End` | Master Workbench Lists, Hub Catalog, Combobox Dropdowns, CoA Tree | Smooth keyboard-only browsing across 28 groups, 24 voucher types, ledgers, stock items, UOMs, godowns, GSTINs, TDS natures |
| `KEY-MST-016` | `combobox.strictValidate` | Strict Combobox `Spelling Error` Guard | `Enter` / `Tab` / `Blur` on invalid text | `Enter` + `Tab` + `Blur` | — | `Enter` + `Tab` + `FocusLost` | Every Master Combobox (`TypeaheadSelectComponent` / Swing Strict Combobox) | **MANDATORY**: If typed text matches ZERO valid masters, MUST block navigation and show `Spelling Error` prompt with `Alt+C` Create / `Esc` Re-enter. NEVER silently clear/revert on `Tab`/`Blur` and NEVER accept free text! |
| `KEY-MST-017` | `master.newMode` | Switch Workbench from Alter to New / Create | `Alt+C` / `+ New` | `+ New` button / `?mode=create` | `Esc` -> Create | `Ctrl+N` (in workbench) / `+ New` button | Master Workbenches | Resets form cleanly to Create mode after checking `editor.dirty` if form has unsaved edits |
| `KEY-MST-018` | `master.refresh` | Refresh Master List from Server | `F5` | Refresh button / auto-store sync | — | `F5` (when `VIEW_MASTERS` active) | Master Workbenches | Re-fetches live server list off-EDT (Swing) / via store (Web) without injecting fake offline stub rows |
| `KEY-MST-019` | `master.configure` | Context Master Configuration (`F12`) | `F12` | `F12` | `Alt+Shift+F12` | `F12` | Master Creation / Alteration screens | Toggles optional master fields (e.g., Alias, Bill-Wise for non-trading accounts, Credit Limits, Bank Details, Alternate UOM, Batches, Std Rates, MRP, BOM, Mailing Details) persisted via `/f12-config` |
| `KEY-MST-020` | `master.showMore` | Expand / Collapse `Show More` Master Types | `Enter` on `Show More` | `Show More` toggle / keyboard row | — | `Show More` toggle in Gateway L2/L3 | Gateway `Create`/`Alter` & Masters Hub | Reveals secondary master types (`Rates of Exchange`, `Stock Category`, `Cost Centre Class`, `Budget`, `Scenario`, `Credit Limits`, `GST Classification`) |
| `KEY-MST-021` | `master.showInactive` | Show / Enable Inactive F11-Gated Masters | `Enter` on `Show Inactive` | `Show Inactive` toggle | — | `Show Inactive` toggle in Gateway L2/L3 | Gateway `Create`/`Alter` & Masters Hub | Shows disabled-feature masters (`Cost Centre`, `Price List`, `Inventory`, `GST`, `TDS`, `Payroll`) dimmed; selecting prompts `Enable <Feature> in F11? [Y/N]` |
| `KEY-MST-022` | `master.escape` | Escape Step-Back & Dirty-Draft Protection | `Esc` | `Escape` | — | `Escape` | Master Modals, BOM Modal, Edit Log, Master Workbenches | Follows 6-layer Esc priority: closes Help -> `Spelling Error` -> Edit Log -> BOM/Secondary Modal -> `Alt+G` overlay -> if Master Workbench form is dirty, triggers `editor.dirty` 3-way modal (`Save`/`Discard`/`Stay`) before leaving! |
| `KEY-MST-023` | `bom.openModal` | Open Set / Alter Components (BOM) Modal | `Y` on `Set components (BOM)` | `Set / Alter BOM` button | — | `Set / Alter BOM` button / `MASTER:BOM` | Stock Item Workbench | Opens BOM editor in `MODAL` scope; `Ctrl+A` saves BOM; `Esc` closes BOM modal ONLY |
| `KEY-MST-024` | `coa.treeExpandNode` | Expand / Collapse Single CoA Group Branch | `Shift+Enter` / `ArrowRight` / `ArrowLeft` | `Shift+Enter` / `ArrowRight` / `ArrowLeft` | Click caret | `Shift+Enter` / `ArrowRight` / `ArrowLeft` | Chart of Accounts (`H`) | Expands/collapses single highlighted Group branch without toggling entire tree |

---

## 2. Canonical 3-Level Master Menu Hierarchy & Mnemonic Alignment (`MENU-MST-*`)

Per `DOC-59 §2.3`, **both Web (`gateway.component.ts` / `masters-hub.component.ts`) and Swing (`GatewayCascadeTree.java`) MUST align on mnemonics, mode propagation (`create` vs `alter`), and non-stubbed target routes**:

### 2.1 `C` (`Create`) & `A` (`Alter`) — Level 2 & Level 3 Master Tree

| Menu ID | Level 2 Category (`Key`) | Level 3 Master Item | Canonical Key | Web Route (`mode=create\|alter`) | Swing Route (`MASTER_CREATE\|ALTER:*` / `STATUTORY_CREATE\|ALTER:*`) | F11 Feature Gate |
|---|---|---|---|---|---|---|
| `MENU-MST-ACC-01` | Accounting Masters (`A`) | Group | `G` | `/app/masters/groups?mode={m}` | `MASTER_{M}:GROUP` | Always active |
| `MENU-MST-ACC-02` | Accounting Masters (`A`) | Ledger | `L` | `/app/masters/ledgers?mode={m}` | `MASTER_{M}:LEDGER` | Always active |
| `MENU-MST-ACC-03` | Accounting Masters (`A`) | Currency | `C` | `/app/masters/currencies?mode={m}` | `MASTER_{M}:CURRENCY` | Always active |
| `MENU-MST-ACC-04` | Accounting Masters (`A`) | Rates of Exchange *(Show More)* | `R` *(Swing currently drifted to `F`!)* | `/app/masters/currencies?mode={m}&tab=rates` | `MASTER_{M}:FOREX_RATES` | Always active |
| `MENU-MST-ACC-05` | Accounting Masters (`A`) | Cost Category | `Y` *(Swing currently drifted to `O`!)* | `/app/masters/cost-centres?mode={m}&tab=categories` | `MASTER_{M}:COST_CATEGORY` | `costCentresEnabled` |
| `MENU-MST-ACC-06` | Accounting Masters (`A`) | Cost Centre | `O` *(Swing currently drifted to `E`!)* | `/app/masters/cost-centres?mode={m}` | `MASTER_{M}:COST_CENTRE` | `costCentresEnabled` |
| `MENU-MST-ACC-07` | Accounting Masters (`A`) | Voucher Type | `V` | `/app/masters/voucher-types?mode={m}` | `MASTER_{M}:VOUCHER_TYPE` | Always active |
| `MENU-MST-ACC-08` | Accounting Masters (`A`) | Budget *(Show More)* | `B` | `/app/masters/budgets?mode={m}` | `MASTER_{M}:BUDGET` *(missing in Swing)* | Always active |
| `MENU-MST-ACC-09` | Accounting Masters (`A`) | Scenario *(Show More)* | `N` | `/app/masters/scenarios?mode={m}` | `MASTER_{M}:SCENARIO` *(missing in Swing)* | Always active |
| `MENU-MST-INV-01` | Inventory Masters (`I`) | Stock Group | `G` | `/app/inventory/stock-groups?mode={m}` | `MASTER_{M}:STOCK_GROUP` | `maintainInventory` |
| `MENU-MST-INV-02` | Inventory Masters (`I`) | Stock Category *(Show More)* | `C` | `/app/inventory/stock-groups?mode={m}&tab=categories` | `MASTER_{M}:STOCK_CATEGORY` | `maintainInventory` |
| `MENU-MST-INV-03` | Inventory Masters (`I`) | Stock Item (& BOM) | `I` | `/app/inventory/stock-items?mode={m}` | `MASTER_{M}:STOCK_ITEM` | `maintainInventory` |
| `MENU-MST-INV-04` | Inventory Masters (`I`) | Unit (UOM) | `U` | `/app/inventory/uoms?mode={m}` | `MASTER_{M}:UOM` | `maintainInventory` |
| `MENU-MST-INV-05` | Inventory Masters (`I`) | Godown / Location | `D` *(Swing currently drifted to `L`!)* | `/app/inventory/godowns?mode={m}` | `MASTER_{M}:GODOWN` | `maintainInventory` |
| `MENU-MST-INV-06` | Inventory Masters (`I`) | Price Levels / Price List | `P` / `L` | `/app/inventory/price-lists?mode={m}` | `MASTER_{M}:PRICE_LIST` | `multiplePriceLevelsEnabled` |
| `MENU-MST-INV-07` | Inventory Masters (`I`) | Bill of Materials (BOM) | `B` | Stock Item BOM modal / BOM tab | `MASTER_{M}:BOM` | `maintainInventory` |
| `MENU-MST-STA-01` | Statutory Masters (`S`) | GST Registrations (Multi-GSTIN) | `G` | `/app/statutory/gst-registrations?mode={m}` | `STATUTORY_{M}:GST_REGISTRATIONS` | `gstEnabled` |
| `MENU-MST-STA-02` | Statutory Masters (`S`) | TDS Nature of Payment | `T` | Dedicated TDS Nature CRUD view *(currently dumped to read-only 26Q!)* | `STATUTORY_{M}:TDS_NATURE` | `tdsEnabled` |
| `MENU-MST-STA-03` | Statutory Masters (`S`) | Company GST & F11 Details | `D` | `/app/companies?mode=features` | `STATUTORY_{M}:GST_DETAILS` (F11 modal) | Always active |
| `MENU-MST-STA-04` | Statutory Masters (`S`) | Company PAN / Profile | `P` | `/app/companies?mode=alter` | `STATUTORY_{M}:COMPANY_PAN_CIN` | Always active |

### 2.2 `H` (`Chart of Accounts`) — 10 Master Views (`MENU-MST-COA-*`, `DOC-59 §2.3`)

| Menu ID | Master Type View | Shortcut / `F10` Target | Expected Display & Actions |
|---|---|---|---|
| `MENU-MST-COA-01` | Groups & Ledgers (Default) | `H` (default) / `F10 -> Groups & Ledgers` | Collapsible 28+ group tree with nested Ledgers, `Alt+F1` Detailed/Condensed, exact Dr/Cr opening rollup, `Enter`/`Ctrl+Enter` Alter, `Alt+D` Delete, `Alt+Q` Edit Log |
| `MENU-MST-COA-02` | Voucher Types | `F10 -> Voucher Types` | 24 predefined + custom voucher types grouped by base type, numbering method, shortcut key |
| `MENU-MST-COA-03` | Currencies | `F10 -> Currencies` | Base & foreign currencies with ISO, symbol, decimal places & latest forex rate |
| `MENU-MST-COA-04` | Cost Categories | `F10 -> Cost Categories` | Primary & custom categories with revenue/non-revenue flags |
| `MENU-MST-COA-05` | Cost Centres | `F10 -> Cost Centres` | Hierarchical cost centres grouped under Cost Categories |
| `MENU-MST-COA-06` | Stock Groups | `F10 -> Stock Groups` | Hierarchical stock group tree with HSN/GST rate inheritance badges |
| `MENU-MST-COA-07` | Stock Categories | `F10 -> Stock Categories` | Parallel stock category hierarchy |
| `MENU-MST-COA-08` | Stock Items | `F10 -> Stock Items` | Stock items grouped by Stock Group with UOM, valuation method, HSN/GST & opening qty/value |
| `MENU-MST-COA-09` | Units (UOM) | `F10 -> Units` | Simple & Compound UOMs with GST UQC & conversion factor |
| `MENU-MST-COA-10` | Godowns / Locations | `F10 -> Godowns` | Hierarchical godowns rooted at `Main Location` |

---

## 3. Strict Combobox & Modal Keyboard Interaction Contract

| Trigger Event | Combobox State | Required Behavior (Web & Swing) | Forbidden Behavior |
|---|---|---|---|
| `Enter` | Dropdown open & exact/highlighted match exists | Select highlighted master, close dropdown, advance focus to next cell | Leaving `selectedId` stale |
| `Enter` | Typed text has ZERO matches in master list | **Block advancement**; display **`Spelling Error`** modal/prompt (`Alt+C` Create / `Esc` Re-enter); retain focus | Silently clearing text or accepting free text |
| `Tab` | Dropdown open & exact/highlighted match exists | Select matched master, close dropdown, move focus to next cell | Discarding match |
| `Tab` | Typed text has ZERO matches in master list | **`preventDefault()` — Block Tab advancement**; raise **`Spelling Error`** prompt; retain focus on calling cell | Calling `flushPendingSelection()` to silently revert/clear text (`GAP-W2-WEB-002`)! |
| `Blur` / `FocusLost` | Typed text has ZERO matches (and focus not moving to `Alt+C` / cancel button) | Flag inline `Spelling Error` blocking state and prevent form submit (`Ctrl+A` blocked with clear error); optionally refocus cell | Silently reverting/wiping user text without feedback (`GAP-W2-WEB-002`) |
| `Alt+C` | Inside any master combobox | Open `SecondaryMasterModal` in `CREATE` mode seeded with current text; on save select new `(id, name)` and restore focus | Creating ledger under fabricated UUID or writing to hidden `voucherLedgerField` (`GAP-W2-SWG-004`) |
| `Ctrl+Enter` | Master selected or highlighted in combobox | Open `SecondaryMasterModal` in `ALTER` mode hydrated from server; on save refresh displayed label (even if `id` unchanged!) & recompute dependent taxes | Emitting unobserved output event (`GAP-W2-WEB-001`) or opening a Lookup dialog instead of Alter (`GAP-W2-SWG-004`) |
| `Esc` | Inside Secondary / BOM / Edit Log Modal | Close ONLY topmost modal; restore focus & draft of calling screen | Popping `Alt+G` stack or losing parent voucher draft |
| `Ctrl+A` | Inside Secondary / BOM Modal OR `Alt+G` Embedded Master | Execute `MODAL` / `OVERLAY` accept handler ONLY | Triggering underlying `'SCREEN'` workbench save (`GAP-W2-WEB-008`) |
