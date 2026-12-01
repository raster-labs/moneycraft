# MoneyCraft 1.0.0 / 1.1.0 — Wave 1 Clean-Room Menu & Keyboard Shortcut Specification (`SHORTCUT_SPEC.md`)

> **Wave**: Wave 1 — Shell, Top Omni-Bar, 3-Level Cascading Gateway, Global Shortcuts, Browser Collision Matrix, 6-Layer Escape Unwind, `KEY-001`/`KEY-002` Modal Action Letters & `F1` Contextual Help
> **Authoritative Sources**: `59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md` (`DOC-59`), `TALLY_PARITY_BENCHMARK.md` (`DOC-TPB`), `45_INITIAL_BROWSER_ACTION_CONTRACT.md` (`DOC-45`), `50_WEB_ACCESSIBILITY_PREFERENCES_AND_HELP.md` (`DOC-50`), `57_CONTEXTUAL_HELP_CONTENT.md` + `contextual_help_catalogue.json` (`DOC-57`), `MoneyCraft_Java_Swing_Client_v1.0.0/02_CLIENT_SPECIFICATION.md` + `keyboard_surface_matrix.csv` (`DOC-SWG-02`).

---

## 1. Global & Shell Keyboard Shortcuts (`KEY-SHL-001` – `KEY-SHL-032`)

| Key ID | Command ID | Action | TallyPrime 7.2 Ref | Web (`ui/`) Primary | Web (`ui/`) Fallback | Swing (`desktop/`) Primary | Scope / Context | Guard / Collision Notes |
|---|---|---|---|---|---|---|---|---|
| `KEY-SHL-001` | `help.open` | Contextual Help (`HELP-110-001..026`) | `F1` | `F1` | `Shift+?` (non-input) | `F1` | Global (any screen/modal) | Must resolve active screen/modal/control help ID; NEVER hardcode single static entry (`DOC-50 §6`, `DOC-59 §3.1`) |
| `KEY-SHL-002` | `context.date` | Change Working Date | `F2` | `F2` | `Alt+2` (shell) | `F2` | Authenticated w/ Company | Opens `voucher.date` modal with editable date input |
| `KEY-SHL-003` | `context.period` | Change Reporting Period | `Alt+F2` | `Alt+F2` | `Ctrl+Shift+F2` | `Alt+F2` | Authenticated w/ Company | Opens `report.filters` / Period modal with editable From/To date inputs |
| `KEY-SHL-004` | `company.pick` | Change / Switch Open Company | `F3` | `F3` | — | `F3` | Authenticated w/ Company | Opens `company.pick` switcher; triggers `editor.dirty` if unsaved draft |
| `KEY-SHL-005` | `company.select` | Select Company (Full Hub) | `Alt+F3` | `Alt+F3` | — | `Alt+F3` | Authenticated | Distinct from `F3`: opens full `Select Company` hub (`Create`/`Alter`/`Migrate`/re-open shut companies) |
| `KEY-SHL-006` | `company.shut` | Shut Active Company | `Ctrl+F3` | `Ctrl+F3` | `Alt+Shift+F3` | `Ctrl+F3` | Authenticated w/ Company | Triggers `editor.dirty` first; removes from open-session list ONLY (retains in authorized catalog) |
| `KEY-SHL-007` | `company.features` | Company Features (`F11`) | `F11` | `F11` | `Alt+Shift+F11` | `F11` | Authenticated w/ Company | Opens `company.features` modal (`KEY-001`); Web prevents browser fullscreen (`DOC-59 §1.3`) |
| `KEY-SHL-008` | `company.configure` | Context Screen Configuration (`F12`) | `F12` | `F12` | `Alt+Shift+F12` | `F12` | Authenticated w/ Company | Opens context-sensitive `F12` modal backed by `/f12-config` (31 fields); NEVER redirects to Appearance settings; Web prevents DevTools (`DOC-59 §1.3`) |
| `KEY-SHL-009` | `nav.goTo` | Go To (Non-Destructive Depth-8 Stack) | `Alt+G` | `Alt+G` | `Ctrl+Shift+G` | `Alt+G` | Authenticated w/ Company | Captures originating focus BEFORE opening fuzzy palette; pushes up to depth 8; `<16ms` restore on `Esc` |
| `KEY-SHL-010` | `nav.switchTo` | Switch To (Destructive / Dirty-Guarded) | `Ctrl+G` | `Ctrl+G` | `Alt+Shift+G` | `Ctrl+G` | Authenticated w/ Company | Opens Switch To fuzzy palette; MUST check `editor.dirty` 3-way guard before navigating |
| `KEY-SHL-011` | `search.smartFind` | SmartFind Global Multi-Company Search | `Ctrl+F` (TallyPrime 7.2) | `Alt+F` | `Ctrl+F` (1st press opens; 2nd press passes to browser Find) | `Alt+F` / `Ctrl+F` | Authenticated w/ Company | Opens searchable SmartFind modal with `Alt+S` scope toggle (`CURRENT_COMPANY` / `ALL_OPEN_COMPANIES`) |
| `KEY-SHL-012` | `commands.menu` | Commands Palette (`commands.menu`) | — (`DOC-45 §2`) | `Ctrl+K` | `F10` (when not voucher) / Top Bar button | `Ctrl+K` (`Cmd+K` macOS) | Global (Login + Shell) | Opens searchable 13-row `commands.menu` modal (`DOC-45 §3`) |
| `KEY-SHL-013` | `screen.accept` | Accept / Save Screen or Active Modal | `Ctrl+A` | `Ctrl+A` | `Alt+Enter` (fallback) | `Ctrl+A` (non-text) / `Cmd+S` (`macOS`) | Active Form / Modal | Must route to topmost open modal FIRST (e.g., Post-Create `F11`), never underlying form; no duplicate registration collision in `DesktopCommandRegistry` |
| `KEY-SHL-014` | `editor.close` | Universal Escape Unwind (6 Layers) | `Esc` | `Escape` | — | `Escape` | Global (including inside modals!) | Strict 6-layer priority (§5); MUST work physically in live Swing even when `!modalStack.isEmpty()`; no-op inside `request.uncertain` |
| `KEY-SHL-015` | `app.quitOrBack` | Quit / Close Screen | `Ctrl+Q` | `Ctrl+Q` (non-macOS) / `Alt+Q` | `Escape` | `Ctrl+Q` (`Cmd+Q` via macOS QuitHandler) | Shell / Gateway | Guards against `editor.dirty` and `request.uncertain`; macOS `Cmd+Q` routed through `Desktop.setQuitHandler` (`DOC-SWG-02 §3`) |
| `KEY-SHL-016` | `shell.calculator` | Commercial Exact-Decimal Calculator | `Ctrl+N` | `Ctrl+Alt+N` / `Alt+Shift+C` | Right/Bottom bar button | `Ctrl+N` | Authenticated Shell | Must NOT collide with Browser New Window (`Ctrl+N` in Web) OR Report Auto-Column (`Alt+N` in Web/Swing)! |
| `KEY-SHL-017` | `menu.company` | Open Top Bar: Company (`K`) | `Alt+K` | `Alt+K` | — | `Alt+K` (`JMenu.doClick()`) | Authenticated Shell | Must visually open Company dropdown menu |
| `KEY-SHL-018` | `menu.data` | Open Top Bar: Data (`Y`) | `Alt+Y` | `Alt+Y` | — | `Alt+Y` (`JMenu.doClick()`) | Authenticated Shell | Must visually open Data dropdown menu |
| `KEY-SHL-019` | `menu.exchange` | Open Top Bar: Exchange (`Z`) | `Alt+Z` | `Alt+Z` | — | `Alt+Z` (`JMenu.doClick()`) | Authenticated Shell | Must visually open Exchange dropdown menu |
| `KEY-SHL-020` | `menu.import` | Open Top Bar: Import (`O`) | `Alt+O` | `Alt+O` | — | `Alt+O` (`JMenu.doClick()`) | Authenticated Shell | Must visually open Import dropdown menu |
| `KEY-SHL-021` | `menu.export` | Open Top Bar: Export (`E`) | `Alt+E` | `Alt+E` | — | `Alt+E` (`JMenu.doClick()`) | Authenticated Shell | Must visually open Export dropdown menu |
| `KEY-SHL-022` | `menu.share` | Open Top Bar: Share (`M`) | `Alt+M` | `Alt+M` | — | `Alt+M` (`JMenu.doClick()`) | Authenticated Shell | Must visually open Share dropdown menu |
| `KEY-SHL-023` | `menu.print` | Open Top Bar: Print (`P`) | `Alt+P` | `Alt+P` | — | `Alt+P` (`JMenu.doClick()`) | Authenticated Shell | Distinct from `Ctrl+P` (Direct Print Current Voucher/Report)! |
| `KEY-SHL-024` | `print.current` | Print Current Voucher / Report PDF | `Ctrl+P` | `Ctrl+P` | `Alt+P -> Current` | `Ctrl+P` (`Cmd+P` macOS) | Active Voucher / Report | Directly triggers PDF print preview/stream (must NOT just open `Alt+P` menu dropdown!) |
| `KEY-SHL-025` | `preferences.open` | Open Appearance & Accessibility Preferences | — (`DOC-50`) | `Ctrl+,` / `Alt+K -> Preferences` | — | `Cmd+,` (macOS `APP_PREFERENCES`) / `Ctrl+,` | Authenticated Shell | Opens Light/Dark/System + `75%..200%` + Keyboard preferences |
| `KEY-SHL-026` | `smartFind.toggleScope` | Toggle SmartFind Scope (Current / All Open) | — (`DOC-59 §3.4`) | `Alt+S` | Scope button | `Alt+S` | SmartFind Modal Open | Toggles `CURRENT_COMPANY` <-> `ALL_OPEN_COMPANIES` and re-queries |
| `KEY-SHL-027` | `voucher.togglePostDated` | Toggle Post-Dated Voucher (Shell Rail Display) | `Ctrl+T` | `Alt+T` (`Ctrl+Shift+T`) | Right-Rail button | `Ctrl+T` | Voucher Entry | Web MUST NOT advertise or rely on `Ctrl+T` (browser New Tab collision — `DOC-59 §1.3`) |
| `KEY-SHL-028` | `voucher.autofill` | Voucher Autofill (Shell Bar Display) | `Ctrl+F` (legacy) | `Ctrl+Alt+F` | Bottom-Bar button | `Ctrl+Alt+F` | Voucher Entry | Web MUST NOT advertise `Ctrl+F` (`=F=`) on Autofill button (`DOC-59 §1.3`) |
| `KEY-SHL-029` | `voucher.repeatNarration` | Repeat Previous Narration | `Ctrl+R` | `Ctrl+Shift+R` (`Ctrl+R` prevented) | — | `Ctrl+R` | Voucher Entry | Web fallback MUST NOT collide with `Alt+R` (`register.removeLine`) |
| `KEY-SHL-030` | `report.toggleDetailed` | Toggle Detailed / Condensed Report | `Alt+F1` | `Alt+F1` | `Shift+F1` | `Alt+F1` | Financial Reports | Fallback MUST NOT collide with `Alt+F5` (`voucher.debitNote`) OR `Ctrl+Shift+F1` (`help.open`) |
| `KEY-SHL-031` | `voucher.taxAnalysis` | GST Tax Analysis (`Alt+A` / `Alt+I`) | `Alt+A` / `Ctrl+O` | `Alt+I` / `Ctrl+I` | — | `Ctrl+I` | Voucher Entry | Fallback MUST NOT collide with `Ctrl+Alt+I` (`register.invertSelection`) |
| `KEY-SHL-032` | `platform.menuMask` | Platform-Native Command Accelerator Mask | Windows `Ctrl` | Web `Ctrl` / `Alt` | Browser-safe matrix | `Toolkit.getMenuShortcutKeyMaskEx()` (`Cmd` on macOS for system menus; Tally `Ctrl`/`Alt` preserved for ERP chords) | Swing Native | Per `DOC-SWG-02 §4 [SW-S05]`: Swing must not hardcode `ctrl` on OS platform menus (`About`, `Preferences`, `Quit`, `Print`) |

---

## 2. Browser Shortcut Collision Matrix (`DOC-59 §1.3`)

| Tally Chord | Browser Native Conflict | MoneyCraft Web (`ui/`) Required Resolution | MoneyCraft Swing (`desktop/`) Binding |
|---|---|---|---|
| `Ctrl+F` (SmartFind) | Browser Find-in-Page | **Primary `Alt+F`**; 1st `Ctrl+F` opens SmartFind, **2nd `Ctrl+F` while open passes through** to native browser Find | `Alt+F` and `Ctrl+F` (no browser conflict) |
| `Ctrl+F` (Autofill legacy) | SmartFind / Browser Find | **`Ctrl+Alt+F`**; Bottom bar badge MUST display `Ctrl+Alt+F` (NEVER `=F=`) | `Ctrl+Alt+F` |
| `Ctrl+T` (Post-Dated) | Browser New Tab (cannot intercept) | **`Alt+T`** / `Ctrl+Shift+T`; Right rail badge MUST display `Alt+T` (NEVER `=T=`) | `Ctrl+T` |
| `Ctrl+N` (Calculator) | Browser New Window (cannot intercept) | **`Ctrl+Alt+N`** (MUST NOT steal `Alt+N` from `report.autoColumn`!) | `Ctrl+N` |
| `Ctrl+W` (Close Tab) | Browser Close Tab (cannot intercept) | **`Escape`** / `Alt+W` | `Ctrl+W` / `Escape` |
| `Ctrl+R` (Repeat Narration) | Browser Reload | `preventDefault()` + **`Ctrl+Shift+R`** fallback (MUST NOT use `Alt+R` which is `register.removeLine`) | `Ctrl+R` |
| `Ctrl+P` (Print Current) | Browser Print Dialog | Intercept `Ctrl+P` to stream MoneyCraft PDF directly; `Alt+P` opens Print dropdown menu | `Ctrl+P` (`Cmd+P` macOS) |
| `F11` (Company Features) | Browser Fullscreen | `preventDefault()` on `F11` + `Alt+Shift+F11` fallback | `F11` |
| `F12` (Screen Configure) | Browser DevTools | `preventDefault()` on `F12` + `Alt+Shift+F12` fallback | `F12` |
| `Ctrl+Q` (Quit / Back) | macOS `Cmd+Q` / Linux quit | `Ctrl+Q` (non-macOS) + `Escape` | `Ctrl+Q` (`Cmd+Q` routed to `QuitHandler`) |

---

## 3. All 10 Top Omni-Bar Menus (`MENU-TOP-001` – `MENU-TOP-010`, `DOC-59 §2.2`)

| Menu ID | Shortcut | Top Bar Label | Required Dropdown Items & Sub-Shortcuts | Expected Action / Target |
|---|---|---|---|---|
| `MENU-TOP-001` | `Alt+K` | **K: Company** | `Create`, `Alter`, `Change [F3]`, `Select [Alt+F3]`, `Shut [Ctrl+F3]`, `Features [F11]`, `Security & Users`, `Government & Banking Integrations`, `Appearance & Preferences`, `Sign Out` | Distinct `Create` vs `Alter` vs `F3` switcher vs `Alt+F3` full hub; `Shut` checks `editor.dirty`; all items open real views/modals |
| `MENU-TOP-002` | `Alt+Y` | **Y: Data** | `Backup (PG18 Dual-Cluster)`, `Restore / PITR`, `Split Company Data (FY Rollover)`, `Audit Chain Verification`, `Quarantine Console`, `Fiscal Periods [Alt+F2]`, `Data Path & System Status` | Real Backup/Restore/Split/Audit/Quarantine/Fiscal Periods/Status views — ZERO misdirected jumps (e.g., Backup -> `.1800` Migration, Split -> Alter Company) and ZERO toast stubs |
| `MENU-TOP-003` | `Alt+Z` | **Z: Exchange** | `Sync & Outbound Queue`, `Government Portal Profiles`, `e-Invoice / e-Way Bill Queue`, `IMS Sync & Reconciliation`, `Bank Statement / BRS Sync`, `Data Synchronisation Config` | Real Statutory/Exchange/Portal Profiles/Queue screens |
| `MENU-TOP-004` | `Alt+G` | **G: Go To** | Opens fuzzy **Go To** modal (`mode=GO_TO`) + displays active stack depth badge (`1..8`) | Non-destructive depth-8 overlay stack (`WF-SHL-012`) |
| `MENU-TOP-005` | `Ctrl+G` | **Switch To** | Opens fuzzy **Switch To** modal (`mode=SWITCH_TO`) | Dirty-guarded workspace switch (`WF-SHL-013`) |
| `MENU-TOP-006` | `Alt+O` | **O: Import** | `Masters / Vouchers (XML)`, `JSONEx Snapshot`, `Excel / CSV Bulk Import`, `Bank Statements (CSV/MT940/PDF OCR)`, `Migrate Legacy .1800 Snapshot`, `TDL Extension Package` | Real Import / Migration / Banking / TDL views |
| `MENU-TOP-007` | `Alt+E` | **E: Export** | `Current Report (PDF / Excel .xlsx / CSV)`, `Masters / Vouchers (XML / JSONEx)`, `GSTR-1 JSON`, `GSTR-3B Summary`, `GSTR-9 One-Click Export`, `TDS FVU 1.2` | Real Export / Statutory JSON / FVU 1.2 actions |
| `MENU-TOP-008` | `Alt+M` | **M: Share** | `Email (SMTP Connector)`, `Download PDF`, `Export Statutory Bundle` | Real Share / PDF download / Statutory bundle action |
| `MENU-TOP-009` | `Alt+P` | **P: Print** | `Current Voucher / Report [Ctrl+P]`, `Multi-Voucher Batch Print`, `Cheque Printing`, `Print Configuration` | Dedicated Print Configuration modal (paper size, margins, copies, GST header/QR, bank details) — NOT generic F12! |
| `MENU-TOP-010` | `F1` | **F1: Help** | `Contextual Help [F1]`, `Keyboard Shortcut Reference`, `Tally Shortcut Migration Guide`, `About MoneyCraft` | `F1` opens context-matched `HELP-110-001..025`; Keyboard Shortcut Reference opens unified shortcut catalog |

---

## 4. Complete 3-Level Cascading Gateway Menu Tree (`DOC-59 §2.3`)

### Level 1 — Gateway of MoneyCraft (`MENU-L1-*`)

| Menu ID | Section | Display Label | Mnemonic | Target (Level 2 Submenu or Direct Leaf) |
|---|---|---|---|---|
| `MENU-L1-001` | MASTERS | **C**reate | `C` | Level 2: `List of Masters (Create Mode)` (`MENU-L2-CRT-*`) |
| `MENU-L1-002` | MASTERS | **A**lter | `A` | Level 2: `List of Masters (Alter Mode)` (`MENU-L2-ALT-*`) |
| `MENU-L1-003` | MASTERS | C**H**art of Accounts | `H` | Level 2: `Chart of Accounts` (`MENU-L2-COA-*`) |
| `MENU-L1-004` | TRANSACTIONS | **V**ouchers | `V` | Direct Leaf: Accounting / Inventory Voucher Entry (`F4`–`F10`) |
| `MENU-L1-005` | TRANSACTIONS | Day Boo**K** | `K` | Direct Leaf: Day Book |
| `MENU-L1-006` | TRANSACTIONS | Ba**N**king | `N` | Level 2: `Banking` (`MENU-L2-BNK-*`) |
| `MENU-L1-007` | UTILITIES | Smart**F**ind | `F` | Action: Opens `SmartFind` modal (`WF-SHL-014`) |
| `MENU-L1-008` | REPORTS | **B**alance Sheet | `B` | Direct Leaf: Balance Sheet |
| `MENU-L1-009` | REPORTS | **P**rofit & Loss A/c | `P` | Direct Leaf: Profit & Loss A/c |
| `MENU-L1-010` | REPORTS | **S**tock Summary | `S` | Direct Leaf: Stock Summary (F11: `maintainInventory`) |
| `MENU-L1-011` | REPORTS | **R**atio Analysis | `R` | Direct Leaf: Ratio Analysis |
| `MENU-L1-012` | REPORTS | **D**isplay More Reports | `D` | Level 2: `Display More Reports` (`MENU-L2-DMR-*`) |
| `MENU-L1-013` | REPORTS | Statut**O**ry Reports (Quick Entry) | `O` | Level 2/3: `Statutory Reports` (`MENU-L3-STAT-*`) |

### Level 2 & Level 3 Branches (`MENU-L2-*` -> `MENU-L3-*`)

| Branch ID | Parent Path | Submenu / Leaf Items (with Mnemonics & Modes) | Feature Gate / Special Rules |
|---|---|---|---|
| `MENU-L2-CRT` | `C: Create` | **Accounting**: `Group`, `Ledger`, `Currency`, `Budget`, `Scenario`, `Voucher Type`, `Cost Category`, `Cost Centre`; **Inventory**: `Stock Group`, `Stock Category`, `Stock Item`, `Unit`, `Godown`; **Statutory**: `GST Registration`, `GST Classification`, `TDS Nature of Payment`; **Payroll** (F11): `Employee Group`, `Employee`, `Pay Heads` | Must open each master specifically in **Create mode** (distinct from Alter!); `Show More` / `Show Inactive` toggles; inactive item prompts F11 enablement; NO misdirected stubs! |
| `MENU-L2-ALT` | `A: Alter` | Same master catalog as `C: Create` | Must open each master specifically in **Alter / List-to-Edit mode** (distinct from Create!) |
| `MENU-L2-COA` | `H: Chart of Accounts` | `Groups`, `Ledgers`, `Voucher Types`, `Currencies`, `Cost Categories`, `Cost Centres`, `Stock Groups`, `Stock Items`, `Units`, `Godowns` | Tree / Multi-Master view (`Alt+H` Multi-Masters where supported) |
| `MENU-L2-BNK` | `N: Banking` | `Cheque Printing (C)`, `Cheque Register (R)`, `Post-Dated Summary (P)`, `Deposit Slips (D)`, `Payment Advice (A)`, `Bank Reconciliation (B)` | All 6 banking sub-workflows reachable via `N -> <letter>` |
| `MENU-L2-DMR` | `D: Display More Reports` | `Trial Balance (T)`, `Day Book (D)`, `Cash Flow (C)`, `Funds Flow (F)`, `Account Books (A -> L3)`, `Statements of Accounts (S -> L3)`, `Inventory Books (I -> L3)`, `Statements of Inventory (E -> L3)`, `Statutory Reports (O -> L3)`, `Exception Reports (X -> L3)`, `Analysis & Verification (V -> L3)` | 11 Level-2 entries (`D -> T` = 2-keystroke Trial Balance!) |
| `MENU-L3-ABK` | `D -> A: Account Books` | `Cash/Bank Books (C)`, `Ledger (L)`, `Group Summary (G)`, `Group Vouchers (V)`, `Contra Register (N)`, `Payment Register (P)`, `Receipt Register (R)`, `Sales Register (S)`, `Purchase Register (U)`, `Journal Register (J)`, `Debit Note Register (D)`, `Credit Note Register (E)`, `Voucher Clarification` | `D -> A -> L` = 3-keystroke Ledger Vouchers |
| `MENU-L3-SOA` | `D -> S: Statements of Accounts` | `Outstandings (O)` -> `Receivables / Payables / Ledger / Group`, `Ageing Analysis (A)`, `Interest Calculations (I)`, `Cost Centres Summary (C)`, `Statistics (S)` | Bill-wise & Cost Centre F11 gated where applicable |
| `MENU-L3-IBK` | `D -> I: Inventory Books` | `Stock Item (I)`, `Godown Summary (G)`, `Stock Group Summary (S)`, `Stock Transfers (T)`, `Physical Stock Register (P)`, `Movement Analysis (M)`, `Batch / Expiry Ageing (B)`, `Sales Order Outstandings`, `Purchase Order Outstandings` | `maintainInventory` F11 gated |
| `MENU-L3-SOI` | `D -> E: Statements of Inventory` | `Godowns (G)`, `Stock Categories (C)`, `Stock Query (Q)`, `Reorder Status (R)`, `Movement Analysis (M)`, `Stock Ageing Analysis (A)`, `Cost Estimation (E)` | `maintainInventory` F11 gated |
| `MENU-L3-STAT` | `D -> O` or `O: Statutory Reports` | **GST**: `GSTR-1`, `GSTR-2B Reconciliation`, `GSTR-3B`, `GSTR-9 One-Click Export`, `IMS Reconciliation`, `e-Invoice Register`, `e-Way Bill Register`, `Uncertain Transactions`, `HSN/SAC Summary`; **TDS**: `Form 24Q / 26Q / 27Q`, `Challan ITNS 281`, `Outstandings`; **TCS**: `TCS Reports` | `gstEnabled` / `tdsEnabled` / `tcsEnabled` F11 gated |
| `MENU-L3-EXC` | `D -> X: Exception Reports` | `Negative Stock`, `Negative Ledgers`, `Overdue Receivables`, `Overdue Payables`, `Optional Vouchers`, `Memorandum Vouchers`, `Cancelled Vouchers`, `Post-Dated Vouchers`, `Reversing Journals` | Real `/reports/exceptions?type=...` queries |
| `MENU-L3-AVF` | `D -> V: Analysis & Verification` | `MCA Edit Log Explorer`, `Audit Hash-Chain Verification (MC-AUDIT-2)`, `Voucher Verification`, `Data Analysis` | Real audit & edit-log tools |

---

## 5. 6-Layer `Escape` Unwind Priority Table (`ESC-L1` – `ESC-L6`, `DOC-59 §3.1`)

| Layer ID | Priority | Active Surface | Required Action on `Escape` | Must NOT Happen |
|---|---|---|---|---|
| `ESC-L1` | **1 (Highest)** | Contextual Help Panel / Popover (`HELP-A`) | Close Help overlay ONLY; restore focus to originating control/modal | Must NEVER close underlying modal, dropdown, `Alt+G` overlay, or dirty draft |
| `ESC-L2` | **2** | Open Top Omni-Bar Dropdown (`Alt+K/Y/Z/O/E/M/P`), Combobox, or Inline Autocomplete | Close dropdown/popup ONLY; restore focus to active screen | Must NEVER pop `Alt+G` stack or navigate away |
| `ESC-L3` | **3** | Active Modal Dialog (`F11`, `F12`, `F2`, `Alt+F2`, `Go To`/`Switch To` palette, `SmartFind`, `Keyboard Settings`, `commands.menu`, `editor.dirty`, `error.recoverable`, `company.pick`, `request.uncertain`, `company.initial`) | Close active modal **EXCEPT**:<br>• `request.uncertain`: **STRICT NO-OP** (must NOT close AND must NOT fall through to Layer 4!)<br>• `company.initial`: **NO-OP** while 0 company selected | Must NEVER be swallowed/blocked in Swing by `if (!modalStack.isEmpty()) return;`; must NEVER pop Layer 4 while `request.uncertain` is open |
| `ESC-L4` | **4** | Active `Alt+G` (`Go To`) Overlay Stack (`depth > 0`) | Pop topmost overlay frame; restore prior screen state, scroll offset, and originating input focus in `<16ms` | Must NEVER be polluted by phantom non-overlay SmartFind pushes |
| `ESC-L5` | **5** | 3-Level Gateway Submenu (`Level 3 -> Level 2 -> Level 1`) OR Child Master/Report Route | Step back one level (`L3 -> L2 -> L1`, or `/app/masters/ledgers` & `/masters/ledgers` -> parent Gateway level) | Must NOT fail on SmartFind root-relative routes (`/masters/...`) |
| `ESC-L6` | **6 (Lowest)** | Dirty Editor / Clean Workspace / Gateway Root | If `dirty === true`, open 3-way `editor.dirty` modal (`Save draft / Discard / Stay`); if clean workspace, return to Gateway L1; if Gateway L1, prompt Quit / Shut Company | Must NEVER silently discard unsaved voucher/master edits |

---

## 6. `KEY-001` & `KEY-002` Modal Action-Letter Contract (`DOC-45 §2–3`)

### 6.1 Core Execution Invariants
1. **Three User-Selectable Modes (`DOC-50 §3`)**:
   - `CHARACTER` (default): Single-letter action keys active inside modal dialogs when focus is NOT in a text/select/date/number input or IME composition.
   - `OFF`: Single-letter modal shortcuts disabled; `Tab`/`Enter`/`Escape` remain active.
   - `MODIFIER`: Requires `Alt+<letter>` to activate modal action letters.
2. **Anti-Accidental Activation (`heldAtOpen`)**: Any key physically held down at the instant the modal opens MUST be ignored until key-up (`heldAtOpenKeyCodes`).
3. **Input & IME Suppression**: When focus is inside `<input>`, `<textarea>`, `<select>`, `[contenteditable]` (Web) or `JTextComponent`, editable `JComboBox`, `JSpinner` (Swing), or during IME composition (`isComposing`), single-letter action keys MUST NOT trigger modal actions.
4. **Live Swing Runtime Wiring (`DOC-SWG-02 §4`)**: Physical AWT `KeyEvent`s in a live `JFrame` / modal overlay MUST be routed through a `KeyboardFocusManager` `KeyEventDispatcher` (or modal `RootPane` bindings) to `handleEscapeKey()` and `dispatchKeyToActiveModal(...)` — NEVER callable only via JUnit test helper methods!

### 6.2 Canonical 15 Modal Contexts & Action Letters (`DOC-45 §3`)

| Context ID | Modal Surface | Action Letters (`KEY-002`) | Escape (`ESC-L3`) Rule |
|---|---|---|---|
| `company.initial` | Startup `Select Company` | `o`/`O` Open selected, `c`/`C` Create company, `a`/`A` Alter, `m`/`M` Migrate `.1800` | Blocked (no company active) |
| `company.pick` | Quick Switch Company (`F3`) | `o`/`O` Open selected, `c`/`C` Close | Closes modal |
| `company.create` | Create Company Modal/Dialog | `s`/`S` Save / Create, `c`/`C` Cancel | Closes (with dirty check if edited) |
| `company.alter` | Alter Company Modal/Dialog | `s`/`S` Save changes, `c`/`C` Cancel | Closes (with dirty check if edited) |
| `company.features` | `F11: Company Features` (Global & Post-Create) | `a`/`A` Apply features (also `Ctrl+A`), `c`/`C` Close / Skip | Closes modal |
| `voucher.date` | Change Working Date (`F2`) | `a`/`A` Apply date, `c`/`C` Close | Closes modal |
| `report.filters` | Change Period / Report Filters (`Alt+F2`) | `a`/`A` Apply period/filters, `l`/`L` Clear/Reset, `c`/`C` Close | Closes modal |
| `ledger.inlineCreate` | Inline Ledger Creation (`Alt+C`) | `s`/`S` Save ledger, `c`/`C` Cancel | Closes modal, restores voucher cell |
| `editor.dirty` | Unsaved Draft 3-Way Guard | `s`/`S` Save draft (async confirmed!), `d`/`D` Discard, `t`/`T` Stay | Equivalent to `Stay` (`t`) |
| `request.uncertain` | Uncertain Financial Mutation Recovery | `c`/`C` Check status, `r`/`R` Retry original (**DISABLED until `Check status` completes!**), `k`/`K` Keep draft | **STRICT NO-OP** (never closes, never pops `Alt+G`!) |
| `error.recoverable` | Recoverable RFC 9457 Problem Dialog | `r`/`R` Retry (if retryable), `d`/`D` Copy details, `c`/`C` Close | Closes modal |
| `commands.menu` | Searchable Commands Palette (13 rows) | Search input focused by default; arrow + `Enter`; `c`/`C` Close when search unfocused | Closes modal |
| `keyboard.settings` | Keyboard & Action-Letter Settings | `a`/`A` Apply, `r`/`R` Reset defaults, `c`/`C` Close | Closes modal |
| `preferences.conflict` | 412 UI Preferences Conflict Dialog | `l`/`L` Reload latest, `o`/`O` Re-apply my changes, `c`/`C` Close | Closes modal |
| `message.details` | Diagnostic / Audit Detail Modal | `d`/`D` Copy details, `c`/`C` Close | Closes modal (NOTE: `Go To` and `SmartFind` must use distinct context IDs, NOT reuse `message.details`!) |

### 6.3 Mandatory 13 `commands.menu` Rows (`DOC-45 §3`)

| # | Command ID | Label | Enablement Predicate |
|---|---|---|---|
| 1 | `company.open` | Open / Switch Company (`F3`) | Authenticated |
| 2 | `company.create` | Create Company | Authenticated + company-create grant |
| 3 | `company.alter` | Alter Active Company | Active company + `COMPANY_ADMIN` |
| 4 | `ledger.create` | Create Ledger | Active company + `master.create` |
| 5 | `journal.create` | Create Voucher (`V`) | Active company + `voucher.create` |
| 6 | `journal.saveDraft` | Save Voucher Draft | On voucher editor + `dirty` + `voucher.create` |
| 7 | `journal.approve` | Approve Voucher | Active voucher in `DRAFT`/`PENDING_APPROVAL` + `voucher.approve` |
| 8 | `journal.post` | Post Voucher | Active voucher ready to post + `voucher.post` |
| 9 | `report.open` | Open Report / Go To (`Alt+G`) | Active company + `report.read` |
| 10 | `report.refresh` | Refresh Active Report | On report screen (real reload, NEVER toast stub!) |
| 11 | `help.open` | Contextual Help (`F1`) | Always enabled |
| 12 | `preferences.open` | Appearance & Preferences | Always enabled |
| 13 | `session.logout` | Sign Out | Authenticated |

---

## 7. `F1` Contextual Help Catalogue Alignment (`HELP-110-001` – `HELP-110-026`, `DOC-57`)

- **Canonical `HELP-110-001..025`**: Defined identically in `argon_workspace/MoneyCraft_Development_Handoff_v1.1.0/contextual_help_catalogue.json` covering Appearance (`001`), Keyboard Settings (`002`), Company Selection (`003`), F11 Company Features (`004`), Ledger Masters (`005`), Stock Masters (`006`), Tax Masters (`007`), Voucher Entry (`008`), Day Book (`009`), Banking & BRS (`010`), Trial Balance (`011`), Balance Sheet (`012`), Profit & Loss (`013`), Account Books (`014`), Stock Summary (`015`), GST Returns (`016`), IMS Reconciliation (`017`), e-Invoice / e-Way Bill (`018`), TDS Returns (`019`), MCA Edit Log (`020`), Backup & Restore (`021`), Legacy `.1800` Migration (`022`), Security & Users (`023`), Government Connectors (`024`), Uncertain Request Recovery (`025`).
- **Cross-Client ID Collision Detected (`HELP-110-026`)**:
  - Web `ui/` (`contextual-help.service.ts:377-389`) defines `HELP-110-026` as **"Keyboard shortcuts and function bar reference"**.
  - Swing `desktop/` (`ContextualHelpCatalog.java:32-40`) defines `HELP-110-026` as **"Local printers, scales and barcode workflows"**.
  - **Resolution Standard**: Standardize `HELP-110-026` = **"Keyboard shortcuts and function bar reference"** across BOTH Web and Swing (so `F1 Help -> Keyboard Shortcut Reference` works identically on both clients), and assign Swing-only device workflows to **`HELP-110-027`**.
- **F1 Context-Resolution Rule**: Pressing `F1` MUST resolve the active route/modal/focused control to its matching `HELP-110-001..025` entry (falling back to `HELP-110-026` only on Gateway root or explicit `Keyboard Shortcut Reference` click).
