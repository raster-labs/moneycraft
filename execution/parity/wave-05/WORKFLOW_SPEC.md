# MoneyCraft Wave 5 — Clean-Room Workflow & Financial Statement Oracle Specification (`WORKFLOW_SPEC.md`)

**Wave**: Wave 5 — Financial Statements, Progressive Drill-Down, Analytical Reports & Print / PDF / Local Device Printing  
**Scope IDs**: `WF-RPT-001`..`WF-RPT-012`, `ORACLE-FIN-001`..`ORACLE-FIN-004`  
**Target Clients**: Spring Boot 4.1 Jakarta EE 11 API (`server/`), Angular 22 Signals Web (`ui/`), Java 25 Swing Desktop (`desktop/`)  
**Governance**: Clean-room specification derived strictly from authorized read-only manuals, live TallyPrime 1.1.7.2 ground-truth/synthetic oracles, and direct code inspection (`GEN-001`–`GEN-006`, `SEC-015`).

---

## 0. Authoritative Read-Only Evidence Sources
1. `argon_workspace/59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md` (§1–§4: Primary Statements, Account Books, Statements of Accounts, Exception Reports, Report Analytical Controls, Print/Export Top-Bar).
2. `argon_workspace/TALLY_PARITY_BENCHMARK.md` (§3–§5: Trial Balance, P&L, Balance Sheet, Bills Outstandings, Inventory Valuation benchmark figures).
3. `argon_workspace/KNOWLEDGE_BASE.md` (Golden Vector A `Unadjusted Forex Gain/Loss`, MCA Schedule III, Brand `v0.2.0` print & typography, air-gapped Playwright/PDFBox PDF pipeline).
4. `argon_workspace/windows_lab_oracles/100000/` (`summary_oracle.json`, `reports/{trial_balance,profit_and_loss,balance_sheet,cash_flow,ratio_analysis,bills_receivable,bills_payable}.json` — live TallyPrime 7.2 `ABC & Co` ground truth).
5. `argon_workspace/windows_lab_oracles/synthetic/synthetic_summary_oracle.json` (Golden Vector A multi-currency forex settlement `₹ 700.00 Cr`, Opening Stock `₹ 500.00`).
6. `argon_workspace/reference_manuals/markdown/05_banking_payroll_reporting_ai/{prepare-financial-statements.md,schedule-iii-for-division-i-faq.md,em-statistics-er8-tally.md}` & `02_core_accounting_and_ux/printing-faqs.md`.

---

## 1. Global Wave 5 Domain & Engineering Invariants
1. **Exact Fixed-Point Monetary Arithmetic (`MCJ1-DATA-01`)**:
   - Server uses `java.math.BigDecimal` exclusively (`RoundingMode.HALF_UP` only for ratios/percentages/display scaling; exact sums on all debit/credit totals).
   - Angular 22 Web computes all client-side visible-subtotal recalculations (e.g., after `Alt+R` row hide or comparative delta) via `ExactDecimal` (`bigint` scaled arithmetic) — **never** JS IEEE-754 `number` arithmetic (`Number(...)`, `parseFloat(...)`).
   - Swing Desktop computes all report subtotals, totals, and comparative deltas via `BigDecimal` — **never** `double`/`float`.
2. **Single Source of Truth (`/api/v1`) & Effective-Date Accounting Consistency**:
   - Every financial statement, account book, voucher register, ageing report, ratio, cash/funds flow, and statistics view MUST query live PostgreSQL 18 `mc_journal` + active `mc_entry` (`posting_batch_no = j.current_posting_batch_no`) filtered by `j.effective_date` (or `COALESCE(j.effective_date, j.voucher_date)`), respecting `j.status = 'POSTED'`, `j.is_optional` (when `includeOptional = true`), and `j.is_post_dated` (when `includePostDated = true`).
   - Account Books and Voucher Registers MUST match Trial Balance period totals to `₹ 0.00` variance for the same date window and basis flags.
3. **Trial Balance Gross-Split vs. Balance Sheet Net-Position Law**:
   - **Trial Balance**: Parent groups aggregate ledger closing balances by natural sign — ledgers with net Debit closing balance contribute to parent group `closingDebit`, and ledgers with net Credit closing balance contribute to parent group `closingCredit` (e.g., `Current Liabilities` shows BOTH `Dr 8,940.06` Input GST and `Cr 1,11,883.65` Output GST + Creditors on `ABC & Co`). Grand total `SUM(closingDebit) == SUM(closingCredit)` MUST hold unconditionally.
   - **Balance Sheet**: Net position per primary group (e.g., `Current Liabilities` nets to `₹ 1,02,943.59 Cr`; `Current Assets` nets `Sundry Debtors ₹ 2,09,895.00 Dr − Overdrawn Bank ₹ 26,796.00 Cr = ₹ 1,83,099.00 Dr`), with Net Profit carried to Liabilities (`Profit & Loss A/c`) and Net Loss carried to Assets, guaranteeing `Total Liabilities == Total Assets`.
4. **Integrated vs. Non-Integrated Inventory & Opening Balance Law**:
   - When `mc_company.integrate_accounts_with_inventory = true`:
     - Opening Stock = `SUM(mc_stock_item.opening_value)` (from stock batches/items) and MUST participate in BOTH Trial Balance (`Current Assets -> Stock-in-Hand` opening/closing as applicable) AND Balance Sheet `openingBalanceDifference` calculation so opening stock never causes a false `Difference in Opening Balances`!
     - Closing Stock = exact inventory valuation engine result as of `toDate` (FIFO/Weighted Avg/etc. per stock item), credited to Trading A/c and shown under `Current Assets -> Stock-in-Hand` on Balance Sheet.
   - When `mc_company.integrate_accounts_with_inventory = false`:
     - Opening Stock and Closing Stock come from ledgers under `Stock-in-Hand` (`mc_ledger.opening_balance` and manual closing stock entries); `Stock-in-Hand` group MUST NOT be suppressed on the Balance Sheet.
5. **Multi-Currency `Unadjusted Forex Gain/Loss` Law**:
   - When a foreign-currency bill (`AGST_REF`) settles at a different exchange rate than its booking rate, the foreign-currency balance on the party ledger clears to `0.00` while the INR base difference creates a **non-posted unrealized/unadjusted forex delta** until swept by a Forex Adjustment Journal Class:
     - **Receivable Settlement (`CR` party)**: `settledBase > bookedBase` → **Forex Gain (`CR`)**; `settledBase < bookedBase` → **Forex Loss (`DR`)**.
     - **Payable Settlement (`DR` party)**: `settledBase < bookedBase` → **Forex Gain (`CR`)**; `settledBase > bookedBase` → **Forex Loss (`DR`)**.
   - On BOTH **Trial Balance** and **Balance Sheet**, the party ledger's closing balance MUST be reported net of the unadjusted forex residual (so cleared `$0` debtor shows `₹ 0.00`), and the residual MUST surface explicitly as the **`Unadjusted Forex Gain/Loss`** line (`Credit` on Liabilities side / TB Credit for Gain; `Debit` on Assets side / TB Debit for Loss), preserving exact `SUM(DR) == SUM(CR)` and `Liabilities == Assets`.
6. **Brand Identity `v0.2.0` & Zero-CDN Air-Gapped Print/PDF Invariant**:
   - All PDFs embed locally bundled `Manrope 4.505` (`font-variant-numeric: tabular-nums lining-nums`, explicit font weights `400/500/600/700`, `U+20B9 ₹`, `U+2212 −`) for prose and monetary amounts, and `JetBrains Mono 2.304` (`font-feature-settings: "zero" 1, "calt" 0, "liga" 0`) for voucher numbers, GSTINs, HSN/SAC codes, IRNs, ACK numbers, and audit hashes. **`₹` MUST NEVER be rendered in `JetBrains Mono`**.
   - Zero external font CDNs, zero external image/network fetches during Chromium/PDFBox rendering.
   - Company Print Configuration MUST persist in PostgreSQL (`mc_*`) via `/api/v1/companies/{companyId}/print-config` so Web and Swing share identical branding, layout, and print options.
7. **Hardware Device Print Custody & Non-Repudiation (`desktop/device/`)**:
   - Every local desktop print job MUST stream the canonical server PDF (or compiled raw device payload), record an AES-GCM encrypted 7-state `PrintAttemptLedger` entry (`CREATED -> RENDERED -> DISPATCHING -> SUBMITTED | FAILED | OUTCOME_UNKNOWN -> RECONCILED`), dispatch through `PagePrintAdapter` (`PrinterJob`) or `RawDevicePrintCompiler` (ESC/POS / ESC/P / TSPL), prohibit silent automatic reprint on `OUTCOME_UNKNOWN`, and stamp explicit `DUPLICATE / REPRINT` watermark + reason on audited reprints.

---

## 2. Detailed Wave 5 Workflow Specifications (`WF-RPT-001`..`WF-RPT-012`)

### `WF-RPT-001` — Balance Sheet (`B`) & Progressive Financial Drill-Down
- **Entry Points**: Gateway `B` (`Balance Sheet`), `Alt+G` Go To → `Balance Sheet`, direct route `/app/reports/balance-sheet` (Web) / `REPORT:BALANCE_SHEET` (Swing).
- **Preconditions**: Active company selected; period `[fromDate, toDate]` defaults to company financial year.
- **Expected Presentation & Behaviour**:
  1. **Horizontal T-Format (Default)** & **Vertical Format (`Ctrl+H` / toggle)**:
     - Left (`Sources of Funds` / `Liabilities`): `Capital Account`, `Loans (Liability)`, `Current Liabilities`, `Suspense A/c` (if Cr), `Branch / Divisions` (if Cr), `Unadjusted Forex Gain/Loss` (if Cr), `Profit & Loss A/c` (Opening P&L + Current Period Net Profit − Transfers, if Cr), `Difference in Opening Balances` (only when non-zero and Cr).
     - Right (`Application of Funds` / `Assets`): `Fixed Assets`, `Investments`, `Current Assets` (including `Closing Stock` under `Stock-in-Hand`), `Misc. Expenses (Asset)`, `Suspense A/c` (if Dr), `Branch / Divisions` (if Dr), `Unadjusted Forex Gain/Loss` (if Dr), `Profit & Loss A/c` (if Net Loss Dr), `Difference in Opening Balances` (only when non-zero and Dr).
     - **Footer Invariant**: `Total Liabilities == Total Assets` with `isBalanced = true` (zero residual variance).
  2. **Detail Expansion**:
     - `Alt+F1`: Toggle Condensed (Primary Groups) vs. Detailed (Sub-Groups & Ledgers).
     - `Shift+Enter`: Explode/collapse ONLY the focused primary group row in-place without expanding sibling groups.
  3. **Progressive Drill-Down Chain**:
     - Highlight `Current Assets` → `Enter` → opens **Group Summary** scoped strictly to `Current Assets` (`groupId`) showing `Stock-in-Hand`, `Sundry Debtors`, `Cash-in-Hand`, `Bank Accounts`.
     - Highlight `Sundry Debtors` → `Enter` → opens **Group Summary** for `Sundry Debtors` showing party ledgers.
     - Highlight a Party Ledger → `Enter` → opens **Ledger Monthly Summary** (`April`..`March` Opening/Dr/Cr/Closing) → `Enter` on a Month → opens **Ledger Vouchers Register** for that month → `Enter` on a Voucher → opens **Voucher Alteration**.
     - Highlight `Profit & Loss A/c` → `Enter` → opens Profit & Loss A/c (`WF-RPT-002`).
     - Highlight `Closing Stock` / `Stock-in-Hand` → `Enter` → opens Stock Summary (`WF-INV-006`).
     - `Esc` at every level steps up exactly one level and restores the **exact previously highlighted row**.
  4. **Analytical Controls**: `F2`/`Alt+F2` period, `Ctrl+B` Basis of Values (`includeOptional`, `includePostDated`, `roundingScale`), `Alt+C`/`Alt+A`/`Alt+N`/`Alt+D` live server-backed comparative/quarterly columns, `Space`/`Ctrl+Space` row selection, `Alt+R`/`Alt+U`/`Ctrl+U` row hide/restore with exact `ExactDecimal`/`BigDecimal` subtotal recalculation, `Ctrl+P` (`report.output`), `Alt+E` export.

### `WF-RPT-002` — Trading & Profit & Loss A/c (`P`)
- **Entry Points**: Gateway `P` (`Profit & Loss A/c`), `Alt+G` Go To → `Profit & Loss A/c`, `/app/reports/profit-and-loss` (Web) / `REPORT:PROFIT_AND_LOSS` (Swing).
- **Expected Presentation & Behaviour**:
  1. **Two-Section Horizontal T-Format (Default)** & **Vertical Toggle (`Ctrl+H`)**:
     - **Trading Account**:
       - Debit: `Opening Stock`, `Purchase Accounts` (with real `groupId` & nested sub-groups), `Direct Expenses` (with `groupId`), `Gross Profit c/o` (if `Trading Credits > Trading Debits`).
       - Credit: `Sales Accounts` (with `groupId`), `Direct Incomes` (with `groupId`), `Closing Stock`, `Gross Loss c/o` (if `Trading Debits > Trading Credits`).
       - `Trading Debit Total == Trading Credit Total`.
     - **Profit & Loss Account**:
       - Debit: `Gross Loss b/f` (if any), `Indirect Expenses` (with `groupId`), `Nett Profit` (if `P&L Credits > P&L Debits`).
       - Credit: `Gross Profit b/f` (if any), `Indirect Incomes` (with `groupId`), `Nett Loss` (if `P&L Debits > P&L Credits`).
       - `P&L Debit Total == P&L Credit Total`.
  2. **`F7` Show Percentages**: Displays `% of Net Sales` alongside every Trading & P&L line (Gross Profit %, Direct Expenses %, Indirect Expenses %, Net Profit %).
  3. **Progressive Drill-Down**:
     - Every primary group (`Sales Accounts`, `Purchase Accounts`, `Direct Expenses`, `Direct Incomes`, `Indirect Expenses`, `Indirect Incomes`) carries its actual `mc_account_group.id` and hierarchical `children[]`, drilling into **Group Summary → Ledger Monthly → Ledger Vouchers → Voucher Alteration** on `Enter` and stepping back with cursor restore on `Esc`.
     - `Opening Stock` / `Closing Stock` drills into **Stock Summary** (`asOf = fromDate-1` or `toDate`).
  4. **Analytical Controls**: Full parity with `WF-RPT-010` (`Alt+F1`, `Shift+Enter` single-row explode, `Alt+C/A/N/D` live comparative periods — NOT toggling detailed mode!, `Ctrl+B` Basis of Values, `Alt+R/U/Ctrl+U` exact subtotal recalculation, `Space`/`Ctrl+Space`, `Ctrl+P`, `Alt+E`).

### `WF-RPT-003` — Trial Balance (`D -> T`)
- **Entry Points**: Gateway `D -> T`, `Alt+G` Go To → `Trial Balance`, `/app/reports/trial-balance` (Web) / `VIEW_TRIAL_BALANCE` (Swing).
- **Expected Presentation & Behaviour**:
  1. **Views**:
     - **Group-Wise Hierarchical (Default)**: Primary groups with recursive nested sub-groups (`depthLevel`, `groupId`, `parentGroupId`, `children[]`), plus `Profit & Loss A/c` opening balance (when non-zero, never dropped!), `Opening Stock` (when integrated inventory has opening stock), and `Unadjusted Forex Gain/Loss` (when multi-currency forex residual exists).
     - **`F5` Ledger-Wise Flat Toggle**: Flat list of all active ledgers with non-zero opening, transaction, or closing balances.
  2. **Columns**: Particulars | `Opening Balance (Dr / Cr)` (configurable via `F12`/`Ctrl+B`) | `Transactions (Dr / Cr)` (configurable) | `Closing Balance (Dr / Cr)`.
  3. **Mathematical Invariants**:
     - `totalOpeningDebit + openingDiffCr == totalOpeningCredit + openingDiffDr` (opening imbalance explicitly surfaced as `Diff. in Opening Balances`).
     - `totalPeriodDebit == totalPeriodCredit` (every posted double-entry voucher balances).
     - `totalClosingDebit == totalClosingCredit` (`isBalanced = true`, `differenceAmount = 0.00`).
     - Sum of depth-0 Group rows equals Grand Total (zero orphan `group_id IS NULL` omission!).
  4. **Progressive Drill-Down**:
     - `Enter` on ANY depth-0 or nested sub-group → scopes view to that `groupId` (**recursive lookup across entire tree**, not depth-0 only!), pushing cursor onto drill stack.
     - `Enter` on a Ledger → opens **Ledger Monthly Summary** → `Enter` on Month → **Ledger Vouchers** → `Enter` on Voucher → **Voucher Alteration**.
     - `Esc` pops drill stack and restores exact highlighted row.
  5. **Analytical Controls**: `Alt+F1` Detailed/Condensed, `Shift+Enter` single-row explode in-place, `F5` Ledger-wise/Group-wise, `Alt+C`/`Alt+A`/`Alt+N`/`Alt+D` live comparative period columns, `Ctrl+B` Basis of Values (`includeOptional`, `includePostDated`, `roundingScale`, `showOpening`, `showTransactions`), `Space`/`Ctrl+Space`, `Alt+R`/`Alt+U`/`Ctrl+U` with exact top-level deduplicated subtotal recalculation.

### `WF-RPT-004` — MCA Schedule III Division I & Non-Corporate Entities (`D -> F`)
- **Entry Points**: Gateway `D -> F` (or dedicated `Schedule III` leaf distinct from `Funds Flow`), `Alt+G` → `Schedule III`, `/app/reports/schedule-iii` (Web) / `REPORT:SCHEDULE_III` (Swing).
- **Expected Presentation & Behaviour**:
  1. **Three Statutory Tabs / Sections**:
     - **Part I — Balance Sheet** (`EQUITY AND LIABILITIES`: Shareholders' Funds, Non-Current Liabilities, Current Liabilities; `ASSETS`: Non-Current Assets, Current Assets; Current Year & Previous Year columns; rounding scale selector `Units` / `Hundreds` / `Thousands` / `Lakhs` / `Crores`).
     - **Part II — Statement of Profit and Loss** (Complete Companies Act 2013 Div I structure: `I. Revenue from Operations`, `II. Other Income`, `III. Total Revenue (I+II)`, `IV. Expenses`: Cost of Materials Consumed / Purchases of Stock-in-Trade, Changes in Inventories, Employee Benefits Expense, Finance Costs, Depreciation & Amortisation, Other Expenses, `Total Expenses`, `V. Profit Before Tax (III-IV)`, `VI. Tax Expense`, `VII. Profit/(Loss) for the Period`, each referencing Note numbers!).
     - **Notes to Accounts** (Numbered statutory notes listing constituent groups/ledgers with `entityType`, `ledgerId`/`groupId`, Current Year, Previous Year).
  2. **Unmapped Ledger Validation**:
     - Backend returns `unmappedLedgers[]` for any ledger whose group lacks an explicit Schedule III mapping (instead of silently dumping into `Other Current Liabilities`/`Other Current Assets`).
     - UI surfaces a clear warning banner with count and keyboard-navigable drill-down to map/inspect unmapped ledgers.
  3. **Drill-Down & Export**:
     - Full keyboard navigation (`ArrowUp`/`ArrowDown`/`Enter`) across BS lines → corresponding Note → Ledger Monthly / Vouchers → Voucher Alteration, with `Esc` unwind.
     - `Alt+E` exports authentic multi-sheet **Schedule III Excel workbook (`.xlsx`)** (`Balance Sheet`, `Statement of P&L`, `Notes to Accounts`, `Unmapped Ledgers`) via `/api/v1/companies/{cid}/reports/schedule-iii/export-excel`.
     - `Ctrl+P` (`report.output`) generates complete Schedule III PDF containing **Balance Sheet + Statement of P&L + Notes to Accounts**.

### `WF-RPT-005` — Cash Flow & Funds Flow (`D -> C`)
- **Entry Points**: Gateway `D -> C` (`Cash Flow`) and `D -> F` (`Funds Flow`), `Alt+G` → `Cash Flow` / `Funds Flow`, `/app/reports/cash-flow` & `/app/reports/funds-flow` (Web), `REPORT:CASH_FLOW` & `REPORT:FUNDS_FLOW` (Swing).
- **Expected Presentation & Behaviour**:
  1. **Cash Flow Statement (AS-3 / Direct & Monthly Summary)**:
     - **Monthly Cash Flow Summary** (`April`..`March`: `Inflow`, `Outflow`, `Net Flow`) AND **Activity Classification** (`Operating`, `Investing`, `Financing`, Opening Cash & Cash Equivalents, Net Increase/(Decrease), Closing Cash & Cash Equivalents matching Cash + Bank ledgers).
     - `Enter` on a Month drills into Cash Flow Activity / Cash & Bank Vouchers for that month; `Enter` on an Activity Group (`groupId`) drills into Group Summary / Vouchers.
  2. **Funds Flow Statement**:
     - Dedicated endpoint `GET /api/v1/companies/{cid}/reports/funds-flow` computing:
       - **Monthly Working Capital & Funds Flow Summary** (`Opening Working Capital`, `Closing Working Capital`, `Working Capital Increase/Decrease`, `Sources of Funds`, `Application of Funds`, `Net Flow`).
       - **Statement of Sources & Applications of Funds**: Sources (Capital Infusion, Long-Term Borrowings, Sale of Fixed Assets/Investments, Funds from Operations) vs. Applications (Capital Drawings, Repayment of Long-Term Loans, Purchase of Fixed Assets/Investments, Net Increase in Working Capital).
       - **Working Capital Break-up**: Current Assets change vs. Current Liabilities change (`Net Working Capital = Current Assets − Current Liabilities`), with `Enter` drill-down into Current Assets / Current Liabilities groups.
  3. **Full Keyboard & Analytical Parity**: `ArrowUp`/`ArrowDown`, `Enter`/`Esc`, `F2`/`Alt+F2`, `Ctrl+B` (`includeOptional`, `includePostDated`, `roundingScale`), `Alt+F1`, `Alt+R/U/Ctrl+U`, `Ctrl+P` (`report.output` with real `cash-flow` / `funds-flow` PDF).

### `WF-RPT-006` — Ratio Analysis (`R`)
- **Entry Points**: Gateway `R` (`Ratio Analysis`), `Alt+G` → `Ratio Analysis`, `/app/reports/ratios` (Web) / `REPORT:RATIO_ANALYSIS` (Swing).
- **Expected Presentation & Behaviour**:
  1. **Two-Column Tally Layout**:
     - **Left (`Principal Groups`)**: `Working Capital (Current Assets − Current Liabilities)`, `Cash-in-Hand`, `Bank Accounts`, `Bank OD A/c`, `Sundry Debtors (Due till today)`, `Sundry Creditors (Due till today)`, `Sales Accounts`, `Purchase Accounts`, `Stock-in-Hand`, `Nett Profit`, `Wkg. Capital Turnover`, `Inventory Turnover`.
     - **Right (`Principal Ratios`)**: `Current Ratio (CA : CL)`, `Quick Ratio ((CA − Stock) : CL)`, `Debt/Equity Ratio (Loans : Capital + Reserves)`, `Gross Profit %`, `Nett Profit %`, `Operating Cost % ((Direct + Indirect Costs − Closing Stock + Opening Stock) / Sales)`, `Recv. Turnover in days`, `Return on Investment % (Net Profit / (Capital + Net Profit))`, `Return on Wkg. Capital % (Net Profit / Working Capital)`.
  2. **Constituent Group Drill-Down**:
     - Every row on Left carries its target `groupId` / `reportTarget` (`Current Assets`, `Current Liabilities`, `Cash-in-Hand`, `Bank Accounts`, `Sundry Debtors`, `Sundry Creditors`, `Sales Accounts`, `Purchase Accounts`, `Stock-in-Hand`, `Profit & Loss A/c`).
     - Keyboard `ArrowUp`/`ArrowDown` + `Enter` drills directly into that Group Summary / Stock Summary / Bills Outstandings / P&L, and `Esc` returns to exact Ratio row.
  3. **Basis & Output**: Supports `F2`/`Alt+F2`, `Ctrl+B` (`includeOptional`, `includePostDated`), `Ctrl+P` (`report.output` → dedicated `ratios` PDF).

### `WF-RPT-007` — Account Books (`D -> A`) & 8 Voucher Registers (`F6` Monthly → `F8` Columnar)
- **Entry Points**: Gateway `D -> A` sub-menu (12 leaves):
  - `C` Cash/Bank Book(s) (`CASH_BANK_SUMMARY`)
  - `L` Ledger Vouchers (`LEDGER_VOUCHERS`)
  - `G` Group Summary (`GROUP_SUMMARY`)
  - `V` Group Vouchers (`GROUP_VOUCHERS`)
  - `O` Contra Register (`CONTRA_REGISTER`), `P` Payment Register (`PAYMENT_REGISTER`), `R` Receipt Register (`RECEIPT_REGISTER`), `S` Sales Register (`SALES_REGISTER`), `U` Purchase Register (`PURCHASE_REGISTER`), `J` Journal Register (`JOURNAL_REGISTER`), `B` Debit Note Register (`DEBIT_NOTE_REGISTER`), `N` Credit Note Register (`CREDIT_NOTE_REGISTER`).
- **Expected Presentation & Behaviour**:
  1. **Cash/Bank Book(s)**: Displays `Cash-in-Hand` and `Bank Accounts`/`Bank OD A/c` groups hierarchically (without duplicating parent group amounts alongside child ledgers in totals!); `Enter` on a Cash/Bank ledger → **Ledger Monthly Summary** → **Ledger Vouchers** → **Voucher Alteration**.
  2. **Ledger Vouchers & `F4` Switch Ledger / Group**:
     - Accepts `?ledgerId=` / `?groupId=` route/overlay parameters seamlessly when drilled from BS/P&L/TB/Exceptions/Statistics.
     - Pressing **`F4`** opens a searchable keyboard-navigable Ledger/Group selector modal to switch ledger/group immediately without returning to Gateway.
     - Displays Opening Balance, chronological Vouchers (`effective_date`, Particulars, Voucher Type, Voucher No., Debit, Credit), Current Total, and Closing Balance matching TB to `₹ 0.00`.
  3. **8 Voucher Registers (`F6` Monthly Summary → Voucher Register → `F8` Columnar Register)**:
     - Opening any of the 8 registers defaults to **Monthly Summary** (`April`..`March` voucher count, Debit/Credit/Net Amount, Closing Balance) — OR switches between Monthly Summary and flat Voucher List via **`F6`**.
     - `Enter` on a Month drills into that month's **Voucher Register**.
     - Pressing **`F8` (Columnar Register)** in any Voucher Register switches to a multi-column ledger-breakdown table (`Date`, `Particulars`, `Vch Type`, `Vch No.`, `GSTIN/UIN`, `Gross Total`, plus **dynamic columns per distinct contra/tax/additional ledger** such as `Sales @ 18%`, `Output CGST`, `Output SGST`, `Output IGST`, `Rounded Off`) backed by server `columnar=true` on `/reports/account-books`, with exact column sums!
     - `Enter` on any voucher row opens **Voucher Alteration**, and `Esc` returns to the exact register row.

### `WF-RPT-008` — Statements of Accounts (`D -> S`: Outstandings, Ageing, Cost Centres, Statistics)
- **Entry Points**: Gateway `D -> S` sub-menu:
  - `R` Bills Receivable (`BILLS_RECEIVABLE`)
  - `P` Bills Payable (`BILLS_PAYABLE`)
  - `L` Ledger Outstandings (`LEDGER_OUTSTANDINGS`)
  - `G` Group Outstandings (`GROUP_OUTSTANDINGS`)
  - `A` Ageing Analysis (`AGEING`)
  - `C` Cost Centres (`COST_CENTRES`: Category Summary, Cost Centre Break-up, Ledger Break-up, Group Break-up)
  - `T` Statistics (`STATISTICS`)
- **Expected Presentation & Behaviour**:
  1. **Outstandings & Configurable Ageing (`R`, `P`, `L`, `G`, `A`)**:
     - Bills Receivable & Bills Payable compute exact open bills (`NEW_REF` − settled `AGST_REF` − `ON_ACCOUNT` line explicitly disclosed), showing Date, Ref No., Party Name, Opening Amount, Pending Amount, Due On, and Overdue Days.
     - **Ledger Outstandings** filters by selected party `ledgerId` (with `F4` switch party ledger); **Group Outstandings** aggregates pending bills across all ledgers under selected `groupId` (e.g., `Sundry Debtors` / `Sundry Creditors`) with drill-down into Ledger Outstandings.
     - **Configurable Ageing Analysis (`F6` Ageing Methods)**: Operator chooses ageing basis (`By Bill Date` vs. `By Due Date`) AND custom day buckets (default `0-30`, `31-60`, `61-90`, `>90`; customizable e.g. `0-15`, `16-45`, `46-90`, `>90`) sent via query params `ageingBy` and `buckets` to `/reports/ageing`.
     - `Enter` on any bill row drills into the originating voucher (or Bill Settlement History -> Voucher Alteration).
  2. **Cost Centres Reports (`D -> S -> C`)**:
     - Dedicated endpoint `GET /api/v1/companies/{cid}/reports/cost-centres?view=CATEGORY_SUMMARY|COST_CENTRE_BREAKUP|LEDGER_BREAKUP|GROUP_BREAKUP&costCategoryId=&costCentreId=&ledgerId=&groupId=&fromDate=&toDate=&includeOptional=&includePostDated=` querying `mc_cost_allocation` joined with active `mc_entry` and `mc_journal`.
     - **NEVER opens Master CRUD (`/app/masters/cost-centres`)!** Shows Cost Category -> Cost Centres (Debit, Credit, Closing Balance), with `Enter` drill-down (`Category Summary -> Cost Centre -> Ledger Break-up -> Vouchers -> Voucher Alteration`) and `F4` switch Cost Centre/Ledger/Group.
  3. **Statistics (`D -> S -> T`)**:
     - Left panel: All **24 Tally Voucher Types** with `Total`, `Posted`, `Optional`, `Cancelled`, and **`Post-Dated`** counts (never dropping post-dated vouchers!).
     - Right panel: All **11 Account & Inventory Master Types** (`Groups`, `Ledgers`, `Stock Groups`, `Stock Categories`, `Stock Items`, `Units`, `Godowns`, `Cost Categories`, `Cost Centres`, `Voucher Types`, `Currencies`) with exact counts.
     - **Full Keyboard Cursor & `Enter` Drill-Down**: `Enter` on any Voucher Type opens that type's Monthly Register (`Account Books` or `Inventory Registers`); `Enter` on any Master Type opens Chart of Accounts filtered to that master type; `Esc` restores exact row in Statistics.

### `WF-RPT-009` — Exception Reports (`D -> X` / `Ctrl+J`)
- **Entry Points**: Gateway `D -> X` sub-menu, `Ctrl+J` from any report, `/app/reports/exceptions` (Web) / `EXCEPTION:*` (Swing).
- **Complete 10-Report Coverage**:
  1. `NEGATIVE_STOCK` (Stock Items with closing qty `< 0` → `Enter` drills into **Stock Item Monthly Summary** for `entityId`).
  2. `NEGATIVE_LEDGERS` (Ledgers with abnormal sign relative to primary group nature → `Enter` drills into **Ledger Vouchers** for `entityId`).
  3. `OVERDUE_RECEIVABLES` (Pending receivable bills past `due_date` → `Enter` drills into **Originating Voucher / Bill Ledger Outstandings** using `voucherId` / `ledgerId`).
  4. `OVERDUE_PAYABLES` (Pending payable bills past `due_date` → `Enter` drills into **Originating Voucher / Bill Ledger Outstandings**).
  5. `OPTIONAL_VOUCHERS` (`is_optional = true` → `Enter` drills into **Voucher Alteration**; `Ctrl+L` converts to Regular).
  6. `CANCELLED_VOUCHERS` (`status = 'CANCELLED'` → `Enter` drills into **Voucher Detail / MCA Edit Log**).
  7. `POST_DATED_VOUCHERS` (`is_post_dated = true` — MUST be exposed in Web dropdown, Gateway `D -> X -> T`, and Swing GatewayCascadeTree! → `Enter` drills into **Voucher Alteration**).
  8. `MEMORANDUM_VOUCHERS` (`MEMORANDUM` category → `Enter` drills into **Voucher Alteration**).
  9. `REVERSING_JOURNALS` (`REVERSING_JOURNAL` category → `Enter` drills into **Voucher Alteration**).
  10. `APPROVAL_QUEUE` (Maker-Checker pending vouchers → `Alt+P` Post, `Alt+R` Reject, `Alt+Q`/`Ctrl+O` MCA Edit Log, `Enter` inspect).

### `WF-RPT-010` — Interactive Analytical Controls Across Web & Swing
Every financial report (`Balance Sheet`, `P&L`, `Trial Balance`, `Schedule III`, `Cash Flow`, `Funds Flow`, `Ratio Analysis`, `Account Books`, `Outstandings/Ageing`, `Cost Centres`, `Statistics`, `Exceptions`) MUST uniformly support:
1. **`Enter` / `Esc` Progressive Drill-Down with Cursor Memory**: Every push onto the drill-down stack saves `(route, params, selectedRowKey, scrollOffset)`; `Esc` pops and restores exact highlight without resetting to row 0.
2. **`Alt+F1` (Detailed / Condensed)**: Toggles full sub-group & ledger expansion across the entire report.
3. **`Shift+Enter` (Explode Focused Row In-Place)**: Expands or collapses **ONLY the single currently highlighted group/note/month row** in-place (preserving expanded state of sibling rows; NEVER toggling global `detailedMode`!).
4. **`Space` / `Ctrl+Space` (Row Selection)**: `Space` toggles selection on focused row and advances cursor; `Ctrl+Space` toggles select-all visible rows; footer/status bar shows count & exact `ExactDecimal`/`BigDecimal` sum of selected rows.
5. **`Alt+R` / `Alt+U` / `Ctrl+U` (Remove / Restore Rows with Exact Subtotal Recalculation)**:
   - `Alt+R` pushes currently selected rows (or focused row if none selected) onto a local LIFO hidden-batch stack (ZERO DB mutation) and **recomputes all visible group subtotals, side totals, and grand totals using `ExactDecimal`/`BigDecimal`** (deduplicating parent/child hierarchy in detailed mode so hidden children deduct from parent totals accurately).
   - `Alt+U` pops and restores the last hidden batch; `Ctrl+U` restores all hidden rows.
6. **`Alt+C` / `Alt+A` / `Alt+N` / `Alt+D` (Live Server-Backed Comparative & Auto Columns)**:
   - `Alt+C` opens **New Comparative Column modal** (Label, From Date, To Date, `includeOptional`, `includePostDated`, optional Variance/Variance % toggle) and executes a **real `/api/v1/companies/{cid}/reports/...` backend fetch** for that period, aligning rows by `groupId`/`ledgerId`/`rowKey` (NEVER rendering dummy `₹ 0.00` or incrementing an unused integer counter!).
   - `Alt+A` alters the last/selected comparative column parameters and re-fetches from server.
   - `Alt+N` opens **Auto Column picker** (`Monthly`, `Quarterly`, `Half-Yearly`, `Yearly`, `Previous FY`) and fetches live server columns for every generated sub-period.
   - `Alt+D` deletes the last comparative column cleanly.
7. **`Ctrl+B` (Basis of Values Modal)**:
   - Opens unified financial **Basis of Values** modal with: `Include Optional Vouchers`, `Include Post-Dated Vouchers`, `Scale Factor` (`UNITS` / `HUNDREDS` / `THOUSANDS` / `LAKHS` / `CRORES`), `Format` (`HORIZONTAL` / `VERTICAL` where applicable), `Show Opening Balances` / `Show Transactions` (TB), `Show Percentages` (P&L). Applying sends real query params to `/api/v1/...` and re-renders.
8. **`F4`–`F8` Report Pivots**:
   - `F4`: Switch Ledger / Group / Cost Centre / Voucher Type (context-sensitive picker; NEVER hijacked to Contra Voucher while inside a financial report!).
   - `F5`: Toggle Ledger-wise Flat vs. Group-wise Hierarchical (TB / Group Summary / Outstandings).
   - `F6`: Toggle Monthly Summary (Account Books / 8 Voucher Registers / Cash Flow) OR Ageing Methods (Outstandings/Ageing).
   - `F7`: Toggle Show Percentages / Profitability (P&L, Registers).
   - `F8`: Toggle Columnar Register (all 8 Voucher Registers).

### `WF-RPT-011` — Persistent Print Configuration (`Alt+P`), `report.output` (`Ctrl+P`) & Server PDF Pipeline
1. **Persistent Print Configuration (`GET/PUT /api/v1/companies/{companyId}/print-config`)**:
   - Stored in PostgreSQL Business DB (`mc_company_print_config` Flyway migration or dedicated JSONB/structured columns with optimistic concurrency `version_no` and MCA audit logging).
   - Fields:
     - Branding & Visuals: `companyLogoBase64` (validated PNG/SVG ≤ 512 KB, zero external URLs), `watermarkText` (e.g., `DRAFT`, `CONFIDENTIAL`, `COPY`, blank), `accentColor` (validated hex, default `#0F4C81` Brand Navy), `stripeView` (`boolean` alternating subtle row tint).
     - Paper & Output: `paperSize` (`A4` | `A5` | `LETTER` | `THERMAL_80MM` | `THERMAL_58MM`), `orientation` (`PORTRAIT` | `LANDSCAPE`), `copies` (`1..9`), `marginMm` (`top/right/bottom/left`).
     - Invoice / Voucher Toggles: `showCompanyLogo`, `showBankDetails` + `bankName`/`accountNumber`/`ifscCode`/`branchName`, `showHsnSummary`, `showQrCode` (e-Invoice Signed QR + optional UPI QR), `showAmountInWords`, `showBatchExpiry`, `showSerialNumbers`, `showJurisdiction` + `jurisdictionCity`, `declarationText`, `termsAndConditions`, `authorisedSignatoryLabel`, `poDeliveryTerms`, `poPaymentTerms` (Rel 7.2 customizable Purchase Order).
     - Financial Statement Toggles: `showOpeningBalances`, `showPercentages`, `showComparativeColumns`, `roundingScale`, `headerTitleOverride`.
   - Both Web (`Alt+P -> Print Configuration`) and Swing (`Alt+P -> Print Configuration`) load from and save to `GET/PUT /print-config`, displaying a live preview reflecting the active configuration.
2. **Unified `Ctrl+P` (`report.output`) Modal**:
   - Pressing `Ctrl+P` on **EVERY** financial report, register, and voucher opens the `report.output` modal (`KEY-001` single-letter actions: **`Print [P]`**, **`Export PDF [E]`**, **`Configure [C]`**, **`Close [Esc]`**).
   - **`Print [P]`**:
     - Web: Fetches canonical PDF blob from server using the active report type & filters (NEVER hardcoding `'trial-balance'`), opens a clean hidden `<iframe>` / preview dialog and invokes `window.print()` (NOT silent download!).
     - Swing: Streams canonical PDF bytes from server (`streamReportPdf(reportType, ...)` or `streamVoucherPdf(...)`) and dispatches to the real OS printer via `PagePrintAdapter` (`PrinterJob`) or raw ESC/POS / ESC/P / TSPL printer via `RawDevicePrintCompiler`, guarded by 7-state `PrintAttemptLedger` (`WF-RPT-012`)!
   - **`Export PDF [E]`**:
     - Web: Downloads canonical `.pdf` with meaningful filename (`MoneyCraft_<ReportName>_<From>_<To>.pdf`).
     - Swing: Writes the streamed PDF bytes to a user-selected/configured `.pdf` file via `JFileChooser` (or saves to export directory and optionally opens OS PDF viewer) — **NEVER discards `byte[]`!**
3. **Complete Server PDF Coverage & Brand `v0.2.0` Fidelity (`PrintPdfController`, `DeterministicPdfPrintService`)**:
   - Supported `reportType` slugs expanded to cover ALL Wave 5 reports:
     `trial-balance`, `profit-and-loss`, `balance-sheet`, `schedule-iii`, `day-book`, `bills-receivable`, `bills-payable`, `ageing`, `ledger-statement`, `account-book`, `cash-flow`, `funds-flow`, `ratios`, `statistics`, `exceptions`, `cost-centres`, `stock-summary`, `stock-query`.
   - **Tax Invoice PDF**: Seller GSTIN/State/Logo, Buyer & Consignee Name/Address/GSTIN/POS, Invoice No./Date/IRN/ACK No./ACK Date, local vector **e-Invoice Signed QR Code** (rendered locally from `mc_einvoice_record.signed_qr_code` — zero external API!), Itemized table (Sl., Description, HSN/SAC, Qty, Rate, Disc%, Taxable Value, CGST/SGST/IGST/Cess), **HSN/SAC Tax Summary table**, **Amount Chargeable in Words (Indian Rupees / Paise)**, **Company Bank Details**, **Declaration & Terms**, **Subject to `<Jurisdiction>`**, **Authorised Signatory** block.
   - **Purchase Order PDF (TallyPrime Rel 7.2 Customizable)**: Supplier details, Delivery Address, PO No./Date/Valid Till, Delivery Terms, Payment Terms, Itemized table with Due On date, Taxable/GST/Grand Total, Amount in Words, Terms & Signatory.
   - **Payment / Receipt / Journal / Contra / Debit Note / Credit Note Vouchers**: Authentic voucher layout with Party/Bank/Instrument No./Bill-Wise `AGST_REF` settlement breakdown, Amount in Words, Narration, Prepared By / Checked By / Authorised Signatory.
   - **Day Book PDF**: Sums **ALL** vouchers in the filtered date range (fixing the critical `getFirst().totalDebit()` bug!).
   - **Balance Sheet & P&L PDF**: Preserves true Horizontal T-format two-column layout (or Vertical layout when requested) with `Opening Stock`/`Closing Stock`, `Gross Profit`, `Net Profit`, `Unadjusted Forex`, `Opening Diff`, and exact balanced totals.
   - **Schedule III PDF**: Renders complete **Part I Balance Sheet + Part II Statement of P&L + Notes to Accounts + Unmapped Warning summary**.
   - **Playwright Browser Pool & PDFBox Fallback**:
     - Reuse a thread-safe warm Playwright `Browser` instance (creating lightweight `BrowserContext`/`Page` per render, bounded concurrency, clean `@PreDestroy` shutdown) rather than launching a fresh Chromium OS process per request.
     - PDFBox fallback embeds BOTH `Manrope-Regular.ttf` AND `Manrope-Bold.ttf` + `JetBrainsMono-Regular.ttf`, honors `paperSize`/`orientation`, computes exact `PDFont.getStringWidth(...)` right-alignment (replacing approximate character width heuristics), and NEVER renders `₹` in `JetBrains Mono`.

### `WF-RPT-012` — Swing Local Hardware Device Printing & Spooler Console (`desktop/device/`)
- **Entry Points**: `Ctrl+P -> Print [P]`, `Alt+P -> Local Device & Spooler Console`, `Ctrl+Shift+Q` (Reconcile Unknown Print), `Ctrl+Shift+M` (Audited Duplicate Reprint).
- **Expected Architecture & Behaviour**:
  1. **OS Printer & Raw Device Discovery**:
     - Local Device & Spooler Console enumerates real OS printers via `PrintServiceLookup.lookupPrintServices(null, null)` alongside configured Raw Device profiles (`ESC/POS 80mm Thermal`, `ESC/P Dot-Matrix`, `TSPL Barcode Label`), lets operator choose default target printer/profile, paper size, copies, and execute a real test print.
  2. **End-to-End Print Dispatch Pipeline (Zero Placeholder Bytes!)**:
     - Operator presses `Ctrl+P` → `Print [P]` on any Financial Report, Day Book, or Voucher.
     - Swing fetches real canonical PDF bytes via `DesktopApiClient.streamReportPdf(resolvedReportType, params)` or `streamVoucherPdf(companyId, voucherId)` (or builds raw payload via `RawDevicePrintCompiler` when targeting ESC/POS / ESC/P / TSPL).
     - `PrintAttemptLedger.createAttempt(...)` creates an encrypted ledger record (`CREATED` → `RENDERED` → `DISPATCHING`) hashed over the **real payload bytes**.
     - `PagePrintAdapter` renders PDF pages cleanly to `java.awt.print.PrinterJob` (via PDFBox `PDFPrintable`) and dispatches to the selected OS `PrintService` (or `RawDevicePrintCompiler` emits raw byte stream to configured device/spooler).
     - Ledger transitions truthfully to `SUBMITTED` (only after `PrinterJob.print()` / spooler handoff succeeds), `FAILED` (on deterministic failure), or `OUTCOME_UNKNOWN` (on timeout/spooler ambiguity).
  3. **Outcome Reconciliation (`Ctrl+Shift+Q`) & Audited Duplicate Reprint (`Ctrl+Shift+M`)**:
     - `OUTCOME_UNKNOWN` attempts block silent automatic reprint until operator reconciles them in Device Console (`Ctrl+Shift+Q` confirming whether physical paper emerged).
     - Audited Duplicate Reprint (`Ctrl+Shift+M` or button in Device Console) re-fetches/loads the **real document bytes** with `duplicateWatermark = true` (`DUPLICATE / REPRINT`), records an audited child attempt in `PrintAttemptLedger` with mandatory reason, and physically dispatches through `PagePrintAdapter` / `RawDevicePrintCompiler`.

---

## 3. Exact Quantitative Financial Statement Oracles (`ORACLE-FIN-001`..`ORACLE-FIN-004`)

All arithmetic assertions below MUST hold to **`₹ 0.00` variance** across `server/` REST responses, Web rendered screens, Swing rendered tables, and generated PDFs.

### `ORACLE-FIN-001` — Live TallyPrime 7.2 Ground Truth: `ABC & Co` (`argon_workspace/windows_lab_oracles/100000/`)
- **Source Files**: `100000/summary_oracle.json`, `100000/reports/{trial_balance,profit_and_loss,balance_sheet,cash_flow,ratio_analysis,bills_receivable,bills_payable}.json`.
- **Dataset**: 13 posted vouchers (`6 Sales`, `6 Purchase`, `1 Payment`), gross ledger turnover `Dr = Cr = ₹ 3,65,376.00`, FY `2025-04-01`..`2026-03-31`.
- **Trial Balance (`trial_balance.json`) — Exact Gross-Split Group Rows**:

| Primary Group | Closing Debit (₹) | Closing Credit (₹) | Composition Notes |
|---|---:|---:|---|
| Current Liabilities | `8,940.06` | `1,11,883.65` | Input GST ledgers Dr (`8,940.06`) vs Output GST Cr (`9,994.65`) + Sundry Creditors Cr (`1,01,889.00`) |
| Current Assets | `2,09,895.00` | `26,796.00` | Sundry Debtors Dr (`2,09,895.00`) vs Overdrawn Bank Cr (`26,796.00`) |
| Sales Accounts | `0.00` | `1,99,900.35` | Taxable sales revenue |
| Purchase Accounts | `1,19,744.65` | `0.00` | Taxable purchases |
| Indirect Expenses | `0.29` | `0.00` | Rounded Off |
| **Grand Total** | **`3,38,580.00`** | **`3,38,580.00`** | **`isBalanced = true`, Variance = `₹ 0.00`** |

- **Profit & Loss A/c (`profit_and_loss.json`)**:
  - Sales Accounts: `₹ 1,99,900.35` | Purchase Accounts: `₹ 1,19,744.65` → **Gross Profit c/o = `₹ 80,155.70`** (Trading Total = `₹ 1,99,900.35`).
  - Gross Profit b/f: `₹ 80,155.70` | Indirect Expenses: `₹ 0.29` → **Nett Profit = `₹ 80,155.41`** (P&L Total = `₹ 80,155.70`).
- **Balance Sheet (`balance_sheet.json`)**:
  - **Liabilities**: Current Liabilities `₹ 1,02,943.59` (`Duties & Taxes ₹ 1,054.59 Cr` + `Sundry Creditors ₹ 1,01,889.00 Cr`) + Profit & Loss A/c `₹ 80,155.41` = **`₹ 1,83,099.00`**.
  - **Assets**: Current Assets `₹ 1,83,099.00` (`Sundry Debtors ₹ 2,09,895.00 Dr` − `Bank Accounts ₹ 26,796.00 Cr`) = **`₹ 1,83,099.00`**.
- **Ratio Analysis (`ratio_analysis.json`)**:
  - Working Capital = `₹ 80,155.41 Dr` | Current Ratio = `1.78 : 1` | Quick Ratio = `1.78 : 1` | Debt/Equity = `0.00 : 1` | Gross Profit % = `40.10 %` | Nett Profit % = `40.10 %` | Operating Cost % = `59.90 %` | Wkg. Capital Turnover = `2.49` | Return on Investment % = `100.00 %` | Return on Wkg. Capital % = `100.00 %` | Recv. Turnover in days = `365.00 days` | Inventory Turnover = `0.00`.
- **Outstandings (`bills_receivable.json`, `bills_payable.json`)**:
  - Bills Receivable = **`₹ 2,09,895.00`** (6 open bills); Bills Payable = **`₹ 1,01,889.00`** (5 open bills).
- **Cash Flow (`cash_flow.json`)**:
  - April Outflow = `₹ 26,796.00`, Net Flow = `−₹ 26,796.00`, Closing Cash & Bank = `−₹ 26,796.00`.

### `ORACLE-FIN-002` — MoneyCraft Parity Benchmark Company (`argon_workspace/TALLY_PARITY_BENCHMARK.md §4`)
- **Trial Balance Grand Total**: `Dr = Cr = ₹ 7,60,448.00` (`isBalanced = true`).
- **Closing Stock Valuation (Integrated Inventory)**: `₹ 45,685.71` (`Pulse Oximeter Pro` FIFO `₹ 27,000.00` + `Digital Thermometer X1` Weighted Avg `₹ 18,685.71`).
- **Profit & Loss A/c**: Gross Profit = **`₹ 49,385.71`**, Net Profit = **`₹ 4,385.71`**.
- **Balance Sheet**: Liabilities = Assets = **`₹ 6,10,949.71`** (`isBalanced = true`).
- **Outstandings**: Bills Receivable = `₹ 67,864.00`; Bills Payable = `₹ 1,01,908.00`.

### `ORACLE-FIN-003` — Multi-Currency `Unadjusted Forex Gain/Loss` (`Golden Vector A`, `synthetic_summary_oracle.json:253-268, 456-471, 614-616`)
- **Scenario**: Export Sale to USD Debtor `$1,000.00 @ ₹ 84.50 = ₹ 84,500.00` (`NEW_REF`), settled by Receipt `$1,000.00 @ ₹ 85.20 = ₹ 85,200.00` (`AGST_REF`).
- **Expected Accounting & Financial Statements**:
  - Foreign-currency debtor ledger balance = `$0.00` / **`₹ 0.00`** (residual reclassified out of `Sundry Debtors`).
  - **`Unadjusted Forex Gain/Loss` = `₹ 700.00 Cr`** (`unadjustedForexCredit = 700.00`, `unadjustedForexDebit = 0.00`) displayed on BOTH **Trial Balance** (Credit column) AND **Balance Sheet** (Liabilities side).
  - Reverse symmetry check (Payable settlement): Import Purchase `$1,000.00 @ ₹ 84.50 = ₹ 84,500.00` settled by Payment `$1,000.00 @ ₹ 85.20 = ₹ 85,200.00` → **`Unadjusted Forex Gain/Loss = ₹ 700.00 Dr`** (Forex Loss on Assets side / TB Debit).
  - Both Trial Balance (`Dr == Cr`) and Balance Sheet (`Liabilities == Assets`) remain strictly balanced before and after Forex Adjustment Journal sweep.

### `ORACLE-FIN-004` — Opening Stock Integrated vs. Non-Integrated Inventory Balance Sheet Invariant
- **Case A (Integrated Inventory = `true`, Stock Item Opening Stock = `₹ 500.00`, Capital Opening Balance = `₹ 500.00 Cr`)**:
  - Trial Balance shows `Opening Stock = ₹ 500.00 Dr` under `Current Assets` and `Capital Account = ₹ 500.00 Cr` → `Dr = Cr = ₹ 500.00`, `openingBalanceDifference = ₹ 0.00`, `isBalanced = true`.
  - Balance Sheet shows `Capital Account = ₹ 500.00` (Liabilities) and `Current Assets (Stock-in-Hand) = ₹ 500.00` (Assets), `openingBalanceDifference = ₹ 0.00`, `isBalanced = true` (NO bogus `Difference in Opening Balances`!).
- **Case B (Non-Integrated Inventory = `false`, Manual `Stock-in-Hand` Ledger Closing = `₹ 25,000.00 Dr`, Zero `mc_stock_item` rows)**:
  - Trading A/c uses `Stock-in-Hand` ledger opening & closing values; Balance Sheet includes `Stock-in-Hand` (`₹ 25,000.00`) under `Current Assets`; `Total Liabilities == Total Assets` with `isBalanced = true`.
