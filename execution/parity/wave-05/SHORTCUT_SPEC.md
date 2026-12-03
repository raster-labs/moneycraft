# MoneyCraft Wave 5 — 3-Level Menu & Keyboard Shortcut Specification (`SHORTCUT_SPEC.md`)

**Wave**: Wave 5 — Financial Statements, Progressive Drill-Down, Analytical Reports & Print / PDF / Local Device Printing  
**Scope IDs**: `MENU-RPT-001`..`MENU-RPT-034`, `KEY-RPT-001`..`KEY-RPT-032`  
**Authoritative Reference**: `argon_workspace/59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md`, `moneycraft-stack-and-ux-standards`, `KEY-001` / `KEY-002` modal action-letter & `InputMap`/`ActionMap` governance.

---

## 1. 3-Level Gateway & Top-Bar Menu Contracts (`MENU-RPT-001`..`MENU-RPT-034`)

All Level 1–3 Gateway items MUST be reachable strictly mouselessly via sequential highlighted-letter mnemonics (or `ArrowUp`/`ArrowDown` + `Enter`, stepping back on `Esc`) and via `Alt+G` Go To fuzzy search on both Angular 22 Web (`ui/`) and Java 25 Swing (`desktop/`).

### 1.1 Primary Financial Statements & Analytical Reports
| Menu ID | 3-Level Tally Path & Mnemonics | Canonical Web Route (`ui/`) | Canonical Swing Route (`desktop/`) | Backing REST Endpoint (`/api/v1/companies/{cid}/...`) |
|---|---|---|---|---|
| `MENU-RPT-001` | `Gateway -> [B] Balance Sheet` | `/app/reports/balance-sheet` | `REPORT:BALANCE_SHEET` | `GET /reports/balance-sheet` |
| `MENU-RPT-002` | `Gateway -> [P] Profit & Loss A/c` | `/app/reports/profit-and-loss` | `REPORT:PROFIT_AND_LOSS` | `GET /reports/profit-and-loss` |
| `MENU-RPT-003` | `Gateway -> [R] Ratio Analysis` | `/app/reports/ratios` | `REPORT:RATIO_ANALYSIS` | `GET /reports/ratios` |
| `MENU-RPT-004` | `Gateway -> [D] Display More Reports -> [T] Trial Balance` | `/app/reports/trial-balance` | `VIEW_TRIAL_BALANCE` | `GET /reports/trial-balance` |
| `MENU-RPT-005` | `Gateway -> [D] Display More Reports -> [C] Cash Flow` | `/app/reports/cash-flow` | `REPORT:CASH_FLOW` | `GET /reports/cash-flow` |
| `MENU-RPT-006` | `Gateway -> [D] Display More Reports -> [F] Funds Flow` | `/app/reports/funds-flow` | `REPORT:FUNDS_FLOW` | `GET /reports/funds-flow` |
| `MENU-RPT-007` | `Gateway -> [D] Display More Reports -> [3] / [H] Schedule III (Div I / NCE)` | `/app/reports/schedule-iii` | `REPORT:SCHEDULE_III` | `GET /reports/schedule-iii` (+ `/schedule-iii/export-excel`) |

> **Disambiguation Rule (`MENU-RPT-006` vs `MENU-RPT-007`)**: `Funds Flow` and `MCA Schedule III` MUST be **distinct, first-class leaves** in both Web Gateway and Swing `GatewayCascadeTree` (never conflated into a single leaf routing only to Schedule III!). `Alt+G` Go To MUST list both `Funds Flow` and `Schedule III` independently.

### 1.2 Account Books (`Gateway -> [D] Display More Reports -> [A] Account Books`)
| Menu ID | Level 3 Mnemonic & Label | Web Route (`ui/`) | Swing Route (`desktop/`) | Server `bookType` |
|---|---|---|---|---|
| `MENU-RPT-008` | `D -> A -> [C] Cash/Bank Book(s)` | `/app/reports/account-books?bookType=CASH_BANK_SUMMARY` | `BOOK:CASH_BANK_SUMMARY` | `CASH_BANK_SUMMARY` |
| `MENU-RPT-009` | `D -> A -> [L] Ledger Vouchers` | `/app/reports/account-books?bookType=LEDGER_VOUCHERS` | `BOOK:LEDGER_VOUCHERS` | `LEDGER_VOUCHERS` |
| `MENU-RPT-010` | `D -> A -> [G] Group Summary` | `/app/reports/account-books?bookType=GROUP_SUMMARY` | `BOOK:GROUP_SUMMARY` | `GROUP_SUMMARY` |
| `MENU-RPT-011` | `D -> A -> [V] Group Vouchers` | `/app/reports/account-books?bookType=GROUP_VOUCHERS` | `BOOK:GROUP_VOUCHERS` | `GROUP_VOUCHERS` |
| `MENU-RPT-012` | `D -> A -> [O] Contra Register` | `/app/reports/account-books?bookType=CONTRA_REGISTER` | `BOOK:CONTRA_REGISTER` | `CONTRA_REGISTER` |
| `MENU-RPT-013` | `D -> A -> [P] Payment Register` | `/app/reports/account-books?bookType=PAYMENT_REGISTER` | `BOOK:PAYMENT_REGISTER` | `PAYMENT_REGISTER` |
| `MENU-RPT-014` | `D -> A -> [R] Receipt Register` | `/app/reports/account-books?bookType=RECEIPT_REGISTER` | `BOOK:RECEIPT_REGISTER` | `RECEIPT_REGISTER` |
| `MENU-RPT-015` | `D -> A -> [S] Sales Register` | `/app/reports/account-books?bookType=SALES_REGISTER` | `BOOK:SALES_REGISTER` | `SALES_REGISTER` |
| `MENU-RPT-016` | `D -> A -> [U] Purchase Register` | `/app/reports/account-books?bookType=PURCHASE_REGISTER` | `BOOK:PURCHASE_REGISTER` | `PURCHASE_REGISTER` |
| `MENU-RPT-017` | `D -> A -> [J] Journal Register` | `/app/reports/account-books?bookType=JOURNAL_REGISTER` | `BOOK:JOURNAL_REGISTER` | `JOURNAL_REGISTER` |
| `MENU-RPT-018` | `D -> A -> [B] Debit Note Register` | `/app/reports/account-books?bookType=DEBIT_NOTE_REGISTER` | `BOOK:DEBIT_NOTE_REGISTER` | `DEBIT_NOTE_REGISTER` |
| `MENU-RPT-019` | `D -> A -> [N] Credit Note Register` | `/app/reports/account-books?bookType=CREDIT_NOTE_REGISTER` | `BOOK:CREDIT_NOTE_REGISTER` | `CREDIT_NOTE_REGISTER` |

### 1.3 Statements of Accounts (`Gateway -> [D] Display More Reports -> [S] Statements of Accounts`)
| Menu ID | Level 3 Mnemonic & Label | Web Route (`ui/`) | Swing Route (`desktop/`) | Backing REST Endpoint |
|---|---|---|---|---|
| `MENU-RPT-020` | `D -> S -> [R] Bills Receivable` | `/app/reports/bills-ageing?type=RECEIVABLES` | `STATEMENT:BILLS_RECEIVABLE` | `GET /reports/ageing?type=RECEIVABLES` |
| `MENU-RPT-021` | `D -> S -> [P] Bills Payable` | `/app/reports/bills-ageing?type=PAYABLES` | `STATEMENT:BILLS_PAYABLE` | `GET /reports/ageing?type=PAYABLES` |
| `MENU-RPT-022` | `D -> S -> [L] Ledger Outstandings` | `/app/reports/bills-ageing?view=LEDGER` | `STATEMENT:LEDGER_OUTSTANDINGS` | `GET /reports/ageing?ledgerId={id}` |
| `MENU-RPT-023` | `D -> S -> [G] Group Outstandings` | `/app/reports/bills-ageing?view=GROUP` | `STATEMENT:GROUP_OUTSTANDINGS` | `GET /reports/ageing?groupId={id}` |
| `MENU-RPT-024` | `D -> S -> [A] Ageing Analysis` | `/app/reports/bills-ageing?view=AGEING` | `STATEMENT:AGEING` | `GET /reports/ageing?ageingBy=&buckets=` |
| `MENU-RPT-025` | `D -> S -> [C] Cost Centres` *(Analytical Report — NOT Master CRUD!)* | `/app/reports/cost-centres` | `STATEMENT:COST_CENTRES` | `GET /reports/cost-centres?view=CATEGORY_SUMMARY` |
| `MENU-RPT-026` | `D -> S -> [T] Statistics` | `/app/reports/statistics` | `STATEMENT:STATISTICS` | `GET /reports/statistics` |

### 1.4 Exception Reports (`Gateway -> [D] Display More Reports -> [X] Exception Reports` / `Ctrl+J`)
| Menu ID | Level 3 Mnemonic & Label | Web Route (`ui/`) | Swing Route (`desktop/`) | Server `exceptionType` |
|---|---|---|---|---|
| `MENU-RPT-027` | `D -> X -> [S] Negative Stock` | `/app/reports/exceptions?type=NEGATIVE_STOCK` | `EXCEPTION:NEGATIVE_STOCK` | `NEGATIVE_STOCK` |
| `MENU-RPT-028` | `D -> X -> [L] Negative Ledgers` | `/app/reports/exceptions?type=NEGATIVE_LEDGERS` | `EXCEPTION:NEGATIVE_LEDGERS` | `NEGATIVE_LEDGERS` |
| `MENU-RPT-029` | `D -> X -> [R] Overdue Receivables` | `/app/reports/exceptions?type=OVERDUE_RECEIVABLES` | `EXCEPTION:OVERDUE_RECEIVABLES` | `OVERDUE_RECEIVABLES` |
| `MENU-RPT-030` | `D -> X -> [P] Overdue Payables` | `/app/reports/exceptions?type=OVERDUE_PAYABLES` | `EXCEPTION:OVERDUE_PAYABLES` | `OVERDUE_PAYABLES` |
| `MENU-RPT-031` | `D -> X -> [O] Optional / [C] Cancelled / [T] Post-Dated / [M] Memorandum / [J] Reversing Journals` | `/app/reports/exceptions?type={TYPE}` | `EXCEPTION:{TYPE}` *(incl. `EXCEPTION:POST_DATED_VOUCHERS`!)* | `OPTIONAL_VOUCHERS`, `CANCELLED_VOUCHERS`, `POST_DATED_VOUCHERS`, `MEMORANDUM_VOUCHERS`, `REVERSING_JOURNALS` |
| `MENU-RPT-032` | `D -> X -> [A] Voucher Approval Queue` | `/app/reports/exceptions?type=APPROVAL_QUEUE` | `EXCEPTION:APPROVAL_QUEUE` | `GET /vouchers?status=PENDING_APPROVAL` |

### 1.5 Top-Bar Print & Export Menus (`Alt+P` / `Alt+E`)
| Menu ID | Top-Bar Menu & Item | Web Action (`ui/`) | Swing Action (`desktop/`) |
|---|---|---|---|
| `MENU-RPT-033` | `Alt+P` Print → `Current [Ctrl+P]` / `Others (Multi-Voucher / Ledger)` / `Print Configuration` / *(Swing)* `Local Device & Spooler Console` | Opens `report.output` for active report/voucher, or persistent `Print Configuration` modal backed by `GET/PUT /print-config` | Opens `report.output` wired to real PDF + `PagePrintAdapter`/`RawDevicePrintCompiler`, persistent `Print Configuration`, or Local Device & Spooler Console |
| `MENU-RPT-034` | `Alt+E` Export → `Current PDF` / `Schedule III Excel (.xlsx)` / `XML / JSONEx` | Exports active report PDF (matching current screen, NEVER hardcoded `trial-balance`), or Schedule III `.xlsx` workbook | Saves streamed PDF via file chooser / opens viewer (NEVER discards bytes), or saves Schedule III `.xlsx` |

---

## 2. Master Wave 5 Keyboard Shortcut Matrix (`KEY-RPT-001`..`KEY-RPT-032`)

All shortcuts obey the Browser Shortcut Collision Matrix (Web) and `DesktopCommandRegistry` scoped `WHEN_ANCESTOR_OF_FOCUSED_COMPONENT` `InputMap`/`ActionMap` (Swing). **Critical Invariant**: Inside any financial report screen, report-scoped chords (`F4`–`F8`, `Alt+C/A/N/D`, `Alt+R/U`, `Ctrl+U`, `Ctrl+H`, `Ctrl+B`, `Space`, `Ctrl+Space`, `Shift+Enter`, `Enter`, `Esc`) MUST take precedence over Voucher Entry / Day Book shell fallbacks!

| Key ID | Semantic Command ID | Primary Chord | Web Collision Fallback | Scope / Precondition | Exact Domain Action Across Web & Swing |
|---|---|---|---|---|---|
| `KEY-RPT-001` | `gateway.balanceSheet` | `B` | — | Gateway Level 1 | Opens Balance Sheet (`WF-RPT-001`) |
| `KEY-RPT-002` | `gateway.profitLoss` | `P` | — | Gateway Level 1 | Opens Trading & Profit & Loss A/c (`WF-RPT-002`) |
| `KEY-RPT-003` | `gateway.ratioAnalysis` | `R` | — | Gateway Level 1 | Opens Ratio Analysis (`WF-RPT-006`) |
| `KEY-RPT-004` | `gateway.displayReports` | `D` | — | Gateway Level 1 | Expands Display More Reports (Level 2: `T`, `D`, `C`, `F`, `3`/`H`, `A`, `S`, `I`, `E`, `O`, `X`, `V`) |
| `KEY-RPT-005` | `report.cursorMove` | `ArrowUp` / `ArrowDown` / `Home` / `End` | — | Every financial report table (BS, P&L, TB, Sch III, Cash/Funds Flow, Ratios, Account Books, Outstandings, Cost Centres, Statistics, Exceptions) | Moves row cursor smoothly across rows/sides (Horizontal BS/P&L also supports `ArrowLeft`/`ArrowRight` between Left & Right panes) |
| `KEY-RPT-006` | `report.drillDown` | `Enter` | — | Focused row in any financial report | Progressive drill-down preserving exact row cursor on drill stack: `Statement -> Group Summary -> Ledger Monthly -> Register -> Voucher Alteration`; `Schedule III -> Note -> Ledger`; `Ratio/CashFlow -> Group`; `Statistics -> Register/CoA`; `Exception -> Entity` |
| `KEY-RPT-007` | `report.stepUp` | `Esc` *(or `Backspace`)* | — | Active drill stack depth `> 0` | Pops one drill-down level and restores **exact previously highlighted row & scroll position** |
| `KEY-RPT-008` | `report.toggleDetailed` | `Alt+F1` | `Alt+Shift+D` | All financial statements, Schedule III, Cash/Funds Flow, Account Books, Outstandings, Cost Centres | Toggles global Condensed vs. Detailed (all sub-groups & child ledgers expanded) |
| `KEY-RPT-009` | `report.explodeRow` | `Shift+Enter` | `Alt+Enter` | Focused group / note / month row in any financial report | Explodes or collapses **ONLY the single focused row in-place** (NEVER toggles global `detailedMode`!) |
| `KEY-RPT-010` | `grid.selectRow` | `Space` | `Alt+Space` | Any financial report table | Toggles selection highlight on focused row, advances cursor, displays exact `ExactDecimal`/`BigDecimal` sum of selected rows in footer |
| `KEY-RPT-011` | `grid.selectAll` | `Ctrl+Space` | `Ctrl+Shift+Space` | Any financial report table | Toggles select-all / deselect-all visible data rows |
| `KEY-RPT-012` | `grid.removeLine` | `Alt+R` | — | Any financial report table *(yields to Repeat Narration in Voucher Entry & Reject in Approval Queue)* | Temporarily hides selected rows (or focused row) in memory (LIFO batch stack, zero DB write) AND **recalculates visible group/side/grand subtotals via `ExactDecimal`/`BigDecimal`** |
| `KEY-RPT-013` | `grid.restoreLine` | `Alt+U` | `Alt+Shift+U` | Financial report with hidden batches | Restores most recently hidden batch and recalculates subtotals |
| `KEY-RPT-014` | `grid.restoreAllLines` | `Ctrl+U` | `Ctrl+Shift+U` *(Web: `Ctrl+U` opens View Source in browsers)* | Financial report with hidden batches | Restores all hidden rows and recalculates subtotals |
| `KEY-RPT-015` | `report.addColumn` | `Alt+C` | `Ctrl+Alt+C` | Any financial report *(yields to Inline Create inside form controls)* | Opens **New Comparative Column** modal (`report.addColumn`) and executes live backend fetch for chosen period/basis |
| `KEY-RPT-016` | `report.alterColumn` | `Alt+A` | `Ctrl+Alt+A` | Financial report with `>= 1` comparative columns | Opens **Alter Comparative Column** modal pre-filled with last/focused comparative column and re-fetches from server |
| `KEY-RPT-017` | `report.autoColumn` | `Alt+N` | `Alt+Shift+N` *(yields to Calculator outside reports)* | Any financial report | Opens **Auto Column** interval picker (`Monthly`, `Quarterly`, `Half-Yearly`, `Yearly`, `Previous FY`) and fetches live server data for each generated column |
| `KEY-RPT-018` | `report.deleteColumn` | `Alt+D` | `Ctrl+Alt+D` | Financial report with `>= 1` comparative columns *(yields to Delete Voucher in Day Book)* | Removes last/focused comparative column cleanly |
| `KEY-RPT-019` | `report.basisOfValues` | `Ctrl+B` | `Ctrl+Shift+B` | Every financial report | Opens **Basis of Values** modal (`Include Optional`, `Include Post-Dated`, `Rounding Scale`: Units/Hundreds/Thousands/Lakhs/Crores, `Format`, `Show Opening/Transactions/%`) |
| `KEY-RPT-020` | `report.changeView` | `Ctrl+H` | `Alt+H` | Balance Sheet, P&L, Schedule III, Cash/Funds Flow, Account Books *(yields to Voucher Change Mode inside Voucher Entry)* | Toggles **Horizontal T-Format ↔ Vertical Statement** (or Account Book view modes) |
| `KEY-RPT-021` | `report.switchLedgerOrGroup` | `F4` | `Alt+Shift+4` | Account Books (Ledger Vouchers, Group Summary, Group Vouchers), Outstandings (Ledger/Group), Cost Centres *(NEVER opens Contra Voucher while in report!)* | Opens searchable keyboard-navigable Ledger / Group / Cost Centre picker to switch report target immediately |
| `KEY-RPT-022` | `report.toggleLedgerWise` | `F5` | `Alt+Shift+5` | Trial Balance, Group Summary, Ledger/Group Outstandings *(yields to Payment Voucher outside reports)* | Toggles **Group-Wise Hierarchical ↔ Ledger-Wise Flat** view |
| `KEY-RPT-023` | `report.monthlyOrAgeing` | `F6` | `Alt+Shift+6` | All 8 Voucher Registers, Ledger Vouchers, Cash Flow, Bills Outstandings/Ageing *(yields to Receipt Voucher outside reports)* | Toggles **Monthly Summary ↔ Voucher Register** (Account Books) OR opens **Ageing Methods & Custom Buckets** dialog (Outstandings/Ageing) |
| `KEY-RPT-024` | `report.togglePercentages` | `F7` | `Alt+Shift+7` | Profit & Loss A/c, Sales/Purchase Registers *(yields to Journal Voucher outside reports)* | Toggles **Show Percentages (`% of Net Sales`)** / Gross Profit columns |
| `KEY-RPT-025` | `report.toggleColumnar` | `F8` | `Alt+Shift+8` | All 8 Voucher Registers (`Sales`, `Purchase`, `Payment`, `Receipt`, `Contra`, `Journal`, `Debit Note`, `Credit Note`) *(yields to Sales Voucher outside reports)* | Toggles **Columnar Register** (`columnar=true` server dynamic ledger columns) |
| `KEY-RPT-026` | `context.date` / `context.period` | `F2` / `Alt+F2` | `Alt+Shift+2` | Every financial report | `F2`: Change as-of / voucher date; `Alt+F2`: Change From–To period and re-query server |
| `KEY-RPT-027` | `report.periodStep` | `+` / `-` | `]` / `[` | Day Book, Monthly Summaries, Registers, Financial Statements | Steps active period forward (`+`) or backward (`-`) by 1 day/month/period |
| `KEY-RPT-028` | `report.exceptions` | `Ctrl+J` | `Ctrl+Shift+J` | Any screen | Opens **Exception Reports** selector / workbench (`WF-RPT-009`) |
| `KEY-RPT-029` | `report.output` | `Ctrl+P` | `Alt+Shift+P` | Every financial report, register, Day Book, and voucher | Opens unified **`report.output`** modal (`Print [P]` / `Export PDF [E]` / `Configure [C]` / `Close [Esc]`) — NEVER bypasses modal or hardcodes `trial-balance`! |
| `KEY-RPT-030` | `menu.print` | `Alt+P` | — | Any screen *(yields to Post in Approval Queue)* | Opens Top-Bar Print menu (`Current [Ctrl+P]`, `Others`, `Print Configuration`, Swing `Local Device & Spooler Console`) |
| `KEY-RPT-031` | `report.export` | `Alt+E` | `Alt+Shift+E` | Any financial report / Schedule III | Opens Export menu (`Current PDF`, `Schedule III Excel (.xlsx)` on Schedule III, `XML/JSONEx`) |
| `KEY-RPT-032` | `device.reconcilePrint` / `device.reprintDuplicate` | `Ctrl+Shift+Q` / `Ctrl+Shift+M` | — | Swing Desktop (`desktop/`) | `Ctrl+Shift+Q`: Operator reconciles `OUTCOME_UNKNOWN` print attempt; `Ctrl+Shift+M`: Creates & dispatches audited `DUPLICATE / REPRINT` job using real document bytes |

---

## 3. Deterministic 6-Layer `Escape` Stack & `KEY-001` Modal Action-Letter Contracts

### 3.1 6-Layer `Escape` Unwind Priority (Web & Swing Parity)
1. **Layer 1**: Close Contextual Help (`F1`) overlay and restore focus.
2. **Layer 2**: Close open top-bar dropdown (`Alt+P`/`Alt+E`), combo popup, or inline filter autocomplete.
3. **Layer 3**: Close topmost modal (`report.output`, `print.configure`, `report.basisOfValues`, `report.addColumn`, `ageing.buckets`, `report.filters`, `report.switchTarget`) and restore exact previous focus owner.
4. **Layer 4**: Pop **Report Progressive Drill-Down Stack** (`Voucher Alteration -> Register -> Ledger Monthly -> Group Summary -> Statement`) restoring the **exact previously highlighted row & scroll offset** — OR pop `Alt+G` Go To suspension stack.
5. **Layer 5**: Step back Gateway Cascade Menu (`Level 3 -> Level 2 -> Level 1`).
6. **Layer 6**: Return to Gateway (or dirty-voucher guard when in Voucher Alteration with unsaved edits).

### 3.2 Wave 5 Modal Action-Letter Contracts (`KEY-001` / `KEY-002`)
Every Wave 5 modal registers unique non-colliding single-letter triggers (suppressed while typing in text inputs or when unframed barcode wedge mode is active, with qualified modifier fallbacks in `MODIFIER` mode):

| Modal Context ID | Modal Title | Action Letters & Semantics |
|---|---|---|
| `report.output` | Statement / Voucher Print & Output `[Ctrl+P]` | **`[P]` Print** (Web browser print preview / Swing real `PagePrintAdapter` or `RawDevicePrintCompiler`), **`[E]` Export PDF** (Web `.pdf` download / Swing save `.pdf` via chooser), **`[X]` Export Excel** *(enabled on Schedule III / Tabular Reports)*, **`[G]` Configure** (opens `print.configure`), **`[C]` / `Esc` Close** |
| `print.configure` | Print Configuration `[Alt+P -> Configuration]` | **`[A]` / `Ctrl+A` Save & Apply** (`PUT /api/v1/companies/{cid}/print-config`), **`[R]` Reset Defaults**, **`[V]` Preview Sample PDF**, **`[C]` / `Esc` Close** |
| `report.basisOfValues` | Basis of Values `[Ctrl+B]` | **`[A]` / `Ctrl+A` Apply** (re-queries server with `includeOptional`, `includePostDated`, `roundingScale`, `format`), **`[R]` Reset Defaults**, **`[C]` / `Esc` Close** |
| `report.addColumn` | New / Alter Comparative Column `[Alt+C / Alt+A]` | **`[A]` / `Ctrl+A` Add / Apply** (live server fetch), **`[C]` / `Esc` Close** |
| `report.autoColumn` | Auto Column Periodicity `[Alt+N]` | **`[M]` Monthly**, **`[Q]` Quarterly**, **`[H]` Half-Yearly**, **`[Y]` Yearly**, **`[P]` Previous FY**, **`[C]` / `Esc` Close** |
| `ageing.buckets` | Ageing Methods & Buckets `[F6]` | **`[A]` / `Ctrl+A` Apply** (`ageingBy = DUE_DATE | BILL_DATE`, custom comma-separated boundaries), **`[R]` Reset (`0,30,60,90`)**, **`[C]` / `Esc` Close** |
