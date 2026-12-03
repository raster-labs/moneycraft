# MoneyCraft Wave 5 — Deep Parity Gap Audit Matrix (`PARITY_GAP_MATRIX.md`)

**Wave**: Wave 5 — Financial Statements, Progressive Drill-Down, Analytical Reports & Print / PDF / Local Device Printing  
**Audit Method**: Direct clean-room source code inspection of actual Spring Boot 4.1 handlers/services/PDF engine (`server/`), Angular 22 Signals components/services (`ui/`), Java 25 Swing panels/DTOs/device print adapters (`desktop/`), and OpenAPI contract (`moneycraft-v1.yaml`), benchmarked against `WORKFLOW_SPEC.md` (`WF-RPT-001`..`012`, `ORACLE-FIN-001`..`004`) and `SHORTCUT_SPEC.md` (`MENU-RPT-001`..`034`, `KEY-RPT-001`..`032`).  
**Date**: 2026-12-02

---

## 1. Executive Summary & Prioritized Gap Totals

| Owning Layer | Owner Agent(s) | `P0` (Critical / Blocker) | `P1` (High / Parity) | `P2` (Contract / Hygiene) | Total |
|---|---|---:|---:|---:|---:|
| **Server (`server/`)** | `mc-spring-backend-engineer` *(+ `mc-db-schema-architect`)* | 3 | 3 | 1 | **7** |
| **Angular 22 Web (`ui/`)** | `mc-angular-ux-engineer` | 3 | 2 | 0 | **5** |
| **Java 25 Swing (`desktop/`)** | `mc-swing-desktop-engineer` | 4 | 1 | 0 | **5** |
| **Wave 5 Total** | — | **10** | **6** | **1** | **17** |

### Top-Line Critical (`P0`) Findings at a Glance
1. **Accounting Oracle Drift (`server/`)**: `Unadjusted Forex Gain/Loss` has inverted Debit/Credit sign on Trial Balance and is completely absent from Balance Sheet (`GAP-W5-SRV-001`); Opening Stock on integrated inventory injects a bogus `Difference in Opening Balances` on Balance Sheet (`isBalanced = false`), while `group_id IS NULL` (`Profit & Loss A/c`) breaks group-wise TB sum vs. grand total (`GAP-W5-SRV-002`).
2. **Broken Print / PDF Pipeline Across ALL 3 Layers (`server/`, `ui/`, `desktop/`)**:
   - Server Day Book PDF total prints **only row 1** (`getFirst().totalDebit()`), zero persistent Print Configuration exists, Tax Invoice/PO/Schedule III PDFs omit statutory sections, only 7 report types are supported, and Playwright spawns a fresh Chromium process per request (`GAP-W5-SRV-003`).
   - Web Print Configuration is purely cosmetic/transient, `Ctrl+P` bypasses `report.output`, and Account Books/Exceptions/Statistics hardcode `'trial-balance'` PDF (`GAP-W5-WEB-002`).
   - Swing `PagePrintAdapter` and `RawDevicePrintCompiler` have **ZERO callers** in `desktop/src/main/java`; `executeDefaultPrintDispatch` writes a **16-byte dummy `"%PDF-1.4\n%%EOF\n"`**, and `executeDefaultPdfExportDispatch` hardcodes `"trial-balance"` and **discards the returned `byte[]`** (`GAP-W5-SWG-001`).
3. **Broken Progressive Drill-Down & Fake Analytical Controls (`ui/`, `desktop/`)**:
   - Web drops `groupId`/`ledgerId` across overlays, skips Ledger Monthly Summary, renders **`₹ 0.00`** in Balance Sheet comparative columns, toggles `detailedMode` on `Alt+C` in P&L and on `Shift+Enter` across BS/P&L/TB, and leaves totals stale after `Alt+R` (`GAP-W5-WEB-001`, `GAP-W5-WEB-003`).
   - Swing Balance Sheet renders only **2 summary rows**, P&L renders **3 hardcoded rows**, Schedule III / Cash Flow / Ratios / ALL Outstandings render **1 bogus `0.00` row**, Statistics prints literal `"Voucher Type"`/`"Master"` on every row (`GAP-W5-SWG-002`), Trial Balance has zero drill-down (`GAP-W5-SWG-003`), and EVERY interactive shortcut (`Alt+F1`, `Shift+Enter`, `Space`, `Alt+R/U/Ctrl+U`, `Ctrl+B`, `Ctrl+H`, `Alt+C/A/N/D`, `F4`–`F8`) is gated behind `isInventoryRouteActive()` (`GAP-W5-SWG-004`).

---

## 2. Master Wave 5 Parity Status Matrix

| Spec ID | Workflow / Oracle / Capability | Server (`server/`) | Web (`ui/`) | Swing (`desktop/`) | Linked Gap IDs |
|---|---|---|---|---|---|
| `WF-RPT-001` | Balance Sheet (`B`) T-Format/Vertical + Drill-Down | `PARTIAL` | `FAIL` | `FAIL` | `GAP-W5-SRV-001`, `002`, `005`; `WEB-001`, `003`; `SWG-002`, `004` |
| `WF-RPT-002` | Trading & P&L A/c (`P`) + `F7` % + Drill-Down | `PARTIAL` | `FAIL` | `FAIL` | `GAP-W5-SRV-002`, `005`; `WEB-001`, `003`; `SWG-002`, `004` |
| `WF-RPT-003` | Trial Balance (`D -> T`) Hierarchy/`F5` + Drill-Down | `PARTIAL` | `PARTIAL` | `FAIL` | `GAP-W5-SRV-001`, `002`, `005`; `WEB-001`, `003`; `SWG-003`, `004` |
| `WF-RPT-004` | Schedule III Div I (`D -> F`) + Notes + Excel | `PARTIAL` | `PARTIAL` | `FAIL` | `GAP-W5-SRV-003`, `004`, `005`; `WEB-005`; `SWG-002`, `004` |
| `WF-RPT-005` | Cash Flow & Funds Flow (`D -> C`) | `FAIL` *(no Funds Flow)* | `FAIL` | `FAIL` | `GAP-W5-SRV-004`, `005`; `WEB-004`; `SWG-002`, `004`, `005` |
| `WF-RPT-006` | Ratio Analysis (`R`) + Group Drill-Down | `PARTIAL` | `PARTIAL` | `FAIL` | `GAP-W5-SRV-005`; `WEB-004`; `SWG-002`, `004` |
| `WF-RPT-007` | Account Books (`D -> A`) + `F4`/`F6` Monthly/`F8` Columnar | `PARTIAL` | `PARTIAL` | `FAIL` | `GAP-W5-SRV-004`, `006`; `WEB-001`, `004`; `SWG-004`, `005` |
| `WF-RPT-008` | Outstandings, Ageing, Cost Centres (`D -> S`), Statistics | `FAIL` *(no Cost Centres)* | `FAIL` | `FAIL` | `GAP-W5-SRV-004`, `006`; `WEB-004`, `005`; `SWG-002`, `005` |
| `WF-RPT-009` | Exception Reports (`D -> X` / `Ctrl+J`) All 10 Types | `PASS` *(API)* | `PARTIAL` | `PARTIAL` | `GAP-W5-WEB-004`; `SWG-005` |
| `WF-RPT-010` | Analytical Controls (`Alt+F1`, `Shift+Enter`, `Alt+R/U`, `Alt+C/A/N/D`, `Ctrl+B`, `F4`–`F8`) | `PARTIAL` | `FAIL` | `FAIL` | `GAP-W5-SRV-004`, `005`; `WEB-003`; `SWG-003`, `004` |
| `WF-RPT-011` | Persistent Print Config, `report.output`, Brand `v0.2.0` PDF | `FAIL` | `FAIL` | `FAIL` | `GAP-W5-SRV-003`, `007`; `WEB-002`; `SWG-001` |
| `WF-RPT-012` | Swing Local Device Printing (`PagePrintAdapter`, `RawDevicePrintCompiler`, `PrintAttemptLedger`) | `N/A` | `N/A` | `FAIL` | `GAP-W5-SWG-001` |
| `ORACLE-FIN-001` | `ABC & Co` (`100000`) TB/P&L/BS/Ratios/Bills `₹ 0.00` | `PARTIAL` *(Ratios missing 4 metrics)* | `PARTIAL` | `FAIL` | `GAP-W5-SRV-005`; `SWG-002`, `003` |
| `ORACLE-FIN-002` | `MoneyCraft Parity Benchmark` `₹ 0.00` | `PARTIAL` | `PARTIAL` | `FAIL` | `GAP-W5-SRV-002`; `SWG-002`, `003` |
| `ORACLE-FIN-003` | Golden Vector A `Unadjusted Forex Gain/Loss ₹ 700.00 Cr` | `FAIL` | `FAIL` | `FAIL` | `GAP-W5-SRV-001`; `WEB-001`; `SWG-002`, `003` |
| `ORACLE-FIN-004` | Integrated Opening Stock & Non-Integrated `Stock-in-Hand` | `FAIL` | `FAIL` | `FAIL` | `GAP-W5-SRV-002` |

---

## 3. Detailed Gap Ledger — Layer A: Spring Boot 4.1 Server (`server/`)

### `GAP-W5-SRV-001` — `Unadjusted Forex Gain/Loss` Sign Inverted on TB, Conflates Receivable/Payable Sides, & Missing From Balance Sheet
- **Severity**: `P0` | **Category**: `BEHAVIOR_DRIFT` | **Owner Agent**: `mc-spring-backend-engineer`
- **Specs Violated**: `WF-RPT-001`, `WF-RPT-003`, `ORACLE-FIN-003`
- **Exact Code Evidence**:
  - `server/src/main/java/com/raster/moneycraft/server/accounting/service/VoucherService.java:3559-3561`: `computeForexDelta` computes `allocMoney.baseAmount().subtract(historicalProportionalBase)` unconditionally without distinguishing whether the settlement settles a Receivable (`CR` party — higher INR received = Gain `CR`) vs. a Payable (`DR` party — higher INR paid = Loss `DR`).
  - `server/src/main/java/com/raster/moneycraft/server/accounting/service/FinancialStatementService.java:151-153`: Places positive `unadjForex` (`+700.00` from Golden Vector A) into `unadjustedForexDebit` instead of `unadjustedForexCredit` (exact opposite of `synthetic_summary_oracle.json` `₹ 700.00 Cr`!). Furthermore, `getTrialBalance` (`lines 98-174`) never reclassifies the party ledger's closing forex residual out of `Sundry Debtors`/`Sundry Creditors` into a visible `Unadjusted Forex Gain/Loss` row.
  - `server/src/main/java/com/raster/moneycraft/server/accounting/service/FinancialStatementService.java:637-800` & `ReportingDtos.java:149-167`: `computeBalanceSheetInTx` NEVER calls `queryUnadjustedForexDelta`, and `BalanceSheetReportDto` lacks `unadjustedForexDebit`/`unadjustedForexCredit` or an `Unadjusted Forex Gain/Loss` statement line.
- **Acceptance Criteria**:
  1. Receivable settlement (`CR` party): `settledBase - historicalBase > 0` records Credit Gain; Payable settlement (`DR` party): `settledBase - historicalBase > 0` records Debit Loss (sign-normalized so positive = Gain Cr, negative = Loss Dr, or explicit `DR`/`CR` side stored/aggregated).
  2. On Golden Vector A (`$1,000 @ ₹ 84.50` Sale settled by `$1,000 @ ₹ 85.20` Receipt): foreign debtor balance clears to `₹ 0.00`, Trial Balance emits `Unadjusted Forex Gain/Loss` with `closingCredit = 700.00` (`unadjustedForexCredit = 700.00`, `unadjustedForexDebit = 0.00`), and Balance Sheet surfaces `Unadjusted Forex Gain/Loss = 700.00` on the Liabilities side (`isBalanced = true`).
  3. Reverse Payable case (`$1,000 @ ₹ 84.50` Purchase settled at `₹ 85.20` Payment) surfaces `Unadjusted Forex Gain/Loss = 700.00 Dr` on TB Debit and Balance Sheet Assets side (`isBalanced = true`).
- **Verification**: Real PG18 integration test asserting `ORACLE-FIN-003` (both Receivable Gain and Payable Loss) on `GET /reports/trial-balance` and `GET /reports/balance-sheet` to `₹ 0.00` variance.

### `GAP-W5-SRV-002` — Integrated Opening Stock & Non-Integrated `Stock-in-Hand` + Orphan `Profit & Loss A/c` Break TB & BS Equality
- **Severity**: `P0` | **Category**: `BEHAVIOR_DRIFT` | **Owner Agent**: `mc-spring-backend-engineer`
- **Specs Violated**: `WF-RPT-001`, `WF-RPT-002`, `WF-RPT-003`, `ORACLE-FIN-002`, `ORACLE-FIN-004`
- **Exact Code Evidence**:
  - `server/src/main/java/com/raster/moneycraft/server/accounting/service/FinancialStatementService.java:413, 748-782, 945-958`: `openDiffDrMinusCr` sums ONLY `mc_ledger` opening balances, whereas `cumPnl` deducts `openingStock` from `mc_stock_item.opening_value` (`line 413`). Whenever stock items carry opening stock (`ORACLE-FIN-004` Case A, e.g., `₹ 500.00` balanced by `₹ 500.00` Capital opening credit), Balance Sheet injects a false `Difference in Opening Balances = ₹ 500.00` and sets **`isBalanced = false`**! Simultaneously, `getTrialBalance` (`lines 98-174`) omits `Opening Stock` under `Current Assets`.
  - `server/src/main/java/com/raster/moneycraft/server/accounting/service/FinancialStatementService.java:106-149, 1860-1877`: `buildTrialBalanceGroupTree` skips ledgers where `group_id IS NULL` (such as the reserved `Profit & Loss A/c` opening balance ledger), while `ledgerRows` and `totalClosingDebit`/`totalClosingCredit` include them — causing Group-wise TB row sums to disagree with Grand Totals!
  - `server/src/main/java/com/raster/moneycraft/server/accounting/service/FinancialStatementService.java:401-439, 829-832`: Ignores `mc_company.integrate_accounts_with_inventory` (checking `stockItemCount > 0` instead), hardcodes `closingStock = ZERO` when `stockItemCount == 0`, and unconditionally skips `Stock-in-Hand` group on Balance Sheet (`line 830`), wiping out manual stock ledger values for non-integrated companies!
- **Acceptance Criteria**:
  1. Respect `mc_company.integrate_accounts_with_inventory`: when `true`, include `SUM(mc_stock_item.opening_value)` as `Opening Stock` Debit in both TB (`Current Assets -> Stock-in-Hand`) and Balance Sheet `openDiffDrMinusCr` reconciliation; when `false`, read Opening/Closing Stock from `Stock-in-Hand` ledgers and preserve `Stock-in-Hand` on Balance Sheet.
  2. Surface any `group_id IS NULL` `Profit & Loss A/c` opening balance as an explicit depth-0 `Profit & Loss A/c` row in `TrialBalanceReportDto.groupRows` so `SUM(depth-0 groupRows) == totalClosingDebit / totalClosingCredit`.
- **Verification**: PG18 integration tests covering `ORACLE-FIN-001`, `ORACLE-FIN-002`, and `ORACLE-FIN-004` (both Case A Integrated Opening Stock and Case B Non-Integrated `Stock-in-Hand` ledger).

### `GAP-W5-SRV-003` — Print/PDF Engine Critical Defects: Day Book Prints Row 1 Total Only, Zero Persistent Print Config, Incomplete Statutory PDFs, Only 7 Report Slugs, Unpooled Playwright
- **Severity**: `P0` | **Category**: `BEHAVIOR_DRIFT` / `MISSING` | **Owner Agent**: `mc-spring-backend-engineer` + `mc-db-schema-architect`
- **Specs Violated**: `WF-RPT-011`
- **Exact Code Evidence**:
  - `server/src/main/java/com/raster/moneycraft/server/print/service/DeterministicPdfPrintService.java:402-406`: Day Book PDF total prints **`page.items().getFirst().totalDebit()`** (first voucher's debit only!) instead of summing all vouchers in the period!
  - `server/src/main/java/com/raster/moneycraft/server/print/controller/PrintPdfController.java:1-96`, `PrintDtos.java:1-38`, `CompanyDtos.java:105-146`: **Zero** persistent Print Configuration endpoint (`GET/PUT /api/v1/companies/{companyId}/print-config`) and zero schema storage (`logo`, `watermark`, `accentColor`, `stripeView`, `paperSize`, `orientation`, `copies`, `showBankDetails`, `bankDetails`, `showHsnSummary`, `showQrCode`, `showAmountInWords`, `declaration`, `jurisdiction`, `termsAndConditions`, `authorisedSignatoryLabel`, `poDeliveryTerms`, `poPaymentTerms`).
  - `DeterministicPdfPrintService.java:71-79`: `SUPPORTED_REPORTS` only lists 7 slugs (`trial-balance`, `profit-and-loss`, `balance-sheet`, `schedule-iii`, `day-book`, `bills-receivable`, `bills-payable`) — missing `ledger-statement`, `account-book`, `ageing`, `cash-flow`, `funds-flow`, `ratios`, `statistics`, `exceptions`, `cost-centres`, `stock-summary`, `stock-query`!
  - `DeterministicPdfPrintService.java:111-207`: Tax Invoice / PO PDF omits Buyer/Consignee address, **HSN/SAC Tax Summary table**, **Amount in Words (INR)**, **Company Bank Details**, local vector **e-Invoice Signed QR Code** (`mc_einvoice_record.signed_qr_code` never queried), Declaration/Terms/Jurisdiction/Authorised Signatory, and Rel 7.2 Purchase Order customizable delivery/payment terms; Payment/Receipt/Journal vouchers omit bill-wise `AGST_REF` breakdown & instrument metadata.
  - `DeterministicPdfPrintService.java:295-372`: Schedule III PDF renders **ONLY Balance Sheet** (omitting Statement of P&L AND all Notes to Accounts!); Balance Sheet & P&L PDFs flatten T-format; Trial Balance PDF drops group hierarchy and opening/transaction columns.
  - `DeterministicPdfPrintService.java:659-692, 703-820`: `renderWithPlaywrightChromium` launches a new Chromium OS process per request (zero pooling); `renderWithPdfBoxVectorEngine` hardcodes A4 Portrait, single `Manrope-Regular.ttf` weight (no Bold), and approximate character-width right-alignment (`approxCharWidth`).
- **Acceptance Criteria**:
  1. Expand-and-Contract Flyway migration adding `mc_company_print_config` (RLS-enforced by `company_id`, optimistic `version_no`, MCA edit-log audited) + `GET`/`PUT /api/v1/companies/{companyId}/print-config`.
  2. Fix Day Book PDF total to sum exact `BigDecimal` across all filtered vouchers (never `getFirst()`!).
  3. Support all 18 report slugs in `PrintPdfController` applying persisted `CompanyPrintConfig` (with per-request overrides e.g. `duplicateWatermark = true` for Swing audited reprints).
  4. Render full statutory Tax Invoice (GST/HSN summary/local SVG Signed QR/Amount in Words/Bank/Declaration/Jurisdiction/Signatory), Rel 7.2 PO, Payment/Receipt/Journal vouchers, Horizontal T-format BS & P&L, hierarchical TB, and complete Schedule III (BS + Statement of P&L + Notes to Accounts) adhering strictly to Brand `v0.2.0` (`Manrope 4.505` `tnum` `₹`/`−`, `JetBrains Mono 2.304` dotted zero `calt=0`, never `₹` in `JetBrains Mono`, zero CDNs).
  5. Pool a warm Playwright Chromium `Browser` instance (per-request `BrowserContext`/`Page`) and upgrade PDFBox fallback to embed `Manrope-Bold.ttf`, honor `paperSize`/`orientation`, and use exact `PDFont.getStringWidth(...)` alignment.
- **Verification**: Automated PDFBox text/font-embedding assertions across all 18 report PDFs + Tax Invoice + PO + multi-voucher Day Book total equality check + `GET/PUT /print-config` round-trip persistence test.

### `GAP-W5-SRV-004` — Missing Backend Endpoints: Funds Flow (`D -> C`/`F`), Cost Centres Reports (`D -> S -> C`), `F8` Columnar Register, & Schedule III Excel Export (`Alt+E`)
- **Severity**: `P1` | **Category**: `MISSING` | **Owner Agent**: `mc-spring-backend-engineer`
- **Specs Violated**: `WF-RPT-004`, `WF-RPT-005`, `WF-RPT-007`, `WF-RPT-008`, `MENU-RPT-006`, `MENU-RPT-025`, `KEY-RPT-025`, `KEY-RPT-031`
- **Exact Code Evidence**:
  - `server/src/main/java/com/raster/moneycraft/server/accounting/controller/FinancialReportingController.java:1-197`: Zero `GET /reports/funds-flow` endpoint; zero `GET /reports/cost-centres` endpoint.
  - `server/src/main/java/com/raster/moneycraft/server/accounting/service/TallyLevel3ReportingService.java:668-824` & `ReportingDtos.java:435-455`: `getAccountBook` has zero `columnar` flag and returns no dynamic ledger breakdown columns (`F8` Columnar Register absent).
  - `server/src/main/java/com/raster/moneycraft/server/exchange/controller/ExchangeController.java:163-176` & `DataExchangeService.java:832-857`: `/exports/excel` only exports raw masters/vouchers — zero Schedule III Division I / NCE multi-sheet Excel export (`GET /reports/schedule-iii/export-excel`).
- **Acceptance Criteria**:
  1. Implement `GET /api/v1/companies/{cid}/reports/funds-flow` returning Monthly Working Capital & Funds Flow summary, Sources vs. Applications of Funds, and Current Assets/Liabilities Working Capital break-up with `groupId` drill-down metadata (`BigDecimal`).
  2. Implement `GET /api/v1/companies/{cid}/reports/cost-centres` supporting `view = CATEGORY_SUMMARY | COST_CENTRE_BREAKUP | LEDGER_BREAKUP | GROUP_BREAKUP`, filtering by `costCategoryId`/`costCentreId`/`ledgerId`/`groupId`, aggregating `mc_cost_allocation` joined with active `mc_entry` (`posting_batch_no = j.current_posting_batch_no`).
  3. Extend `GET /api/v1/companies/{cid}/reports/account-books` with `columnar=true` returning `columnHeaders[]` (distinct contra/tax/additional ledger columns) and per-voucher `columnAmounts` map plus exact `columnTotals` for all 8 voucher registers (`F8`).
  4. Implement `GET /api/v1/companies/{cid}/reports/schedule-iii/export-excel` producing a valid `.xlsx` workbook (`Balance Sheet`, `Statement of P&L`, `Notes to Accounts`, `Unmapped Ledgers`) using Apache POI.
- **Verification**: PG18 integration tests verifying Funds Flow equality (`Sources == Applications + Working Capital Change`), Cost Centre totals against posted allocations, Columnar Sales Register sums (`Gross == Taxable + CGST + SGST + RoundOff`), and Apache POI workbook verification of Schedule III Excel.

### `GAP-W5-SRV-005` — P&L Null Group IDs & Flattened Sub-Groups, Ratio Analysis Missing 6 Tally Metrics, Schedule III Missing Unmapped Warnings & Complete Div I P&L, Missing `roundingScale`/`includePostDated` Params
- **Severity**: `P1` | **Category**: `BEHAVIOR_DRIFT` / `MISSING` | **Owner Agent**: `mc-spring-backend-engineer`
- **Specs Violated**: `WF-RPT-001`, `WF-RPT-002`, `WF-RPT-003`, `WF-RPT-004`, `WF-RPT-005`, `WF-RPT-006`, `WF-RPT-010`, `ORACLE-FIN-001`
- **Exact Code Evidence**:
  - `FinancialStatementService.java:520-602`: P&L hardcodes `groupId = null` on all 6 top-level Trading/P&L groups (`Sales Accounts`, `Purchase Accounts`, `Direct Expenses`, `Direct Incomes`, `Indirect Expenses`, `Indirect Incomes`) and flattens nested sub-groups into flat ledger rows; `ProfitAndLossReportDto` lacks `format`, `roundingScale`, `includeOptional`, `includePostDated`, `pctOfSales`.
  - `FinancialStatementService.java:285-360` & `ReportingDtos.java:204-225`: `getRatioAnalysis` omits `bankOdAc`, `workingCapitalTurnover` (`ORACLE-FIN-001`: `2.49`), `operatingCostPct` (`59.90%`), `returnOnInvestmentPct` (`100.00%`), `debtorsDueTillToday`, `creditorsDueTillToday`, and constituent `groupId` metadata for drill-down.
  - `FinancialStatementService.java:881-1191`: `getScheduleIii` silently dumps unmapped groups (`lines 963-991`) with ZERO `unmappedLedgers[]` warnings; `statementOfProfitAndLoss` omits Companies Act Div I lines (`Total Revenue`, `Employee Benefits`, `Finance Costs`, `Depreciation`, `Total Expenses`, `PBT`, `Tax Expense`, Note numbers); Note items lack `entityType`/`ledgerId`/`groupId`.
  - `FinancialReportingController.java:43-132`: `roundingScale` missing on `/trial-balance`, `/profit-and-loss`, `/balance-sheet`; `includeOptional` & `includePostDated` missing on `/cash-flow`, `/ratios`, `/schedule-iii`, `/account-books`, `/ageing`; `CashFlowActivityRowDto` omits `groupId` for drill-down.
- **Acceptance Criteria**:
  1. Populate real `mc_account_group.id` (`groupId`) and recursive sub-group `children[]` on every P&L, Balance Sheet, Cash Flow, and Ratio Analysis row; include `pctOfSales` on P&L lines.
  2. Add all 6 missing TallyPrime 7.2 Ratio metrics and verify exact match to `ORACLE-FIN-001` (`Working Capital Turnover = 2.49`, `Operating Cost % = 59.90%`, `ROI % = 100.00%`, `Current Ratio = 1.78`, `Quick Ratio = 1.78`, `GP % = 40.10%`, `NP % = 40.10%`).
  3. Emit `unmappedLedgers[]` warnings, complete Companies Act Div I P&L structure with Note numbers, and `entityType`/`ledgerId`/`groupId` on every Schedule III Note item.
  4. Accept `includeOptional`, `includePostDated`, and `roundingScale` (`UNITS|HUNDREDS|THOUSANDS|LAKHS|CRORES`) uniformly across all financial reporting endpoints.
- **Verification**: Integration tests asserting `ORACLE-FIN-001` ratios, non-null P&L/CashFlow/Ratio `groupId`s, Schedule III unmapped warning surfacing, and `includePostDated`/`roundingScale` behavior.

### `GAP-W5-SRV-006` — Account Books Date/Table Drift vs. TB, Ageing Hardcoded Buckets & Missing Ledger/Group Outstandings, Statistics Drops Post-Dated Vouchers
- **Severity**: `P1` | **Category**: `BEHAVIOR_DRIFT` | **Owner Agent**: `mc-spring-backend-engineer`
- **Specs Violated**: `WF-RPT-007`, `WF-RPT-008`
- **Exact Code Evidence**:
  - `server/src/main/java/com/raster/moneycraft/server/accounting/service/TallyLevel3ReportingService.java:711-712, 1696, 1755-1756`: Queries `j.voucher_date` and `mc_journal_line` instead of `COALESCE(j.effective_date, j.voucher_date)` and active `mc_entry` (`posting_batch_no = j.current_posting_batch_no`) — creating potential drift vs. Trial Balance on effective-dated or amended vouchers! Additionally, `CASH_BANK_SUMMARY` (`lines 1089-1119`) emits parent groups and child ledgers flat at the same level.
  - `FinancialReportingController.java:134-142` & `FinancialStatementService.java:1434-1638`: Ageing buckets are hardcoded (`0-30`, `31-60`, `61-90`, `>90`) with no configurable `buckets` parameter, no `ageingBy` (`DUE_DATE` vs `BILL_DATE`), no `ledgerId` (Ledger Outstandings) or `groupId` (Group Outstandings) filtering, and ignores `ON_ACCOUNT` allocations.
  - `TallyLevel3ReportingService.java:123-135`: `getStatistics` filters out `is_post_dated = true` from all voucher counts, omitting `postDatedCount` from `StatisticsVoucherTypeRowDto`.
- **Acceptance Criteria**:
  1. Align `TallyLevel3ReportingService` Account Books queries to `COALESCE(j.effective_date, j.voucher_date)` and active `mc_entry`, and structure `CASH_BANK_SUMMARY` cleanly without double-counting parent groups and child ledgers.
  2. Extend `/reports/ageing` with `ageingBy=DUE_DATE|BILL_DATE`, `buckets=0,30,60,90` (custom boundaries), `ledgerId`, `groupId`, and explicit `onAccountBalance` disclosure + `voucherId` on every bill row for direct drill-down.
  3. Include `postDatedCount` on `StatisticsVoucherTypeRowDto` and include post-dated vouchers in total counts (matching TallyPrime `em-statistics-er8-tally.md`).
- **Verification**: Integration tests confirming Account Books == TB period totals on effective-dated/edited vouchers, custom ageing buckets (`0,15,45,90`) + `BILL_DATE` vs `DUE_DATE` + `ledgerId`/`groupId` scoping, and Statistics `postDatedCount`.

### `GAP-W5-SRV-007` — OpenAPI Specification (`moneycraft-v1.yaml`) Parity for Wave 5 Endpoints & Parameters
- **Severity**: `P2` | **Category**: `MISSING` | **Owner Agent**: `mc-spring-backend-engineer`
- **Specs Violated**: `WF-RPT-004`..`011`
- **Exact Code Evidence**: `server/src/main/resources/openapi/moneycraft-v1.yaml:4403-4605, 5191-5370` lacks paths/schemas for `/print-config`, `/reports/funds-flow`, `/reports/cost-centres`, `/reports/schedule-iii/export-excel`, `columnar` register output, `ageingBy`/`buckets`/`ledgerId`/`groupId`, `roundingScale`/`includePostDated`, and expanded `reportType` enum on `/reports/{reportType}/pdf`.
- **Acceptance Criteria**: Update `moneycraft-v1.yaml` with complete schemas, parameters, and RFC 9457 error responses for all Wave 5 endpoints and pass OpenAPI validation.

---

## 4. Detailed Gap Ledger — Layer B: Angular 22 Signals Web (`ui/`)

### `GAP-W5-WEB-001` — Broken Progressive Drill-Down Chain (`Statement -> Group -> Ledger Monthly -> Register -> Voucher -> Esc`) Across Web Reports
- **Severity**: `P0` | **Category**: `BEHAVIOR_DRIFT` / `MISSING` | **Owner Agent**: `mc-angular-ux-engineer`
- **Specs Violated**: `WF-RPT-001`, `WF-RPT-002`, `WF-RPT-003`, `WF-RPT-007`, `KEY-RPT-006`, `KEY-RPT-007`
- **Exact Code Evidence**:
  - `ui/src/app/layout/erp-shell.component.ts:790-795`: `<mc-trial-balance [embeddedOverlay]="true" />` drops `frame.params['groupId']`; `TrialBalanceComponent` defines neither an `initialGroupId` input nor query-param reader for `?groupId=` — so pressing `Enter` on ANY group in Balance Sheet (`balance-sheet.component.ts:922-926`) or P&L (`profit-and-loss.component.ts:1083-1087`) opens the unscoped root Trial Balance instead of that Group Summary!
  - `ui/src/app/features/reports/trial-balance.component.ts:685`: `r.groupRows.find(...)` searches **only depth-0 groups** — pressing `Enter` on nested sub-groups (e.g., `Current Assets -> Sundry Debtors`) fails to drill down!
  - `trial-balance.component.ts:937-941`, `balance-sheet.component.ts:914-920`, `profit-and-loss.component.ts:1075-1081`: Pressing `Enter` on a Ledger skips **Ledger Monthly Summary** and jumps straight to `/app/daybook`.
  - `erp-shell.component.ts:850-863` & `account-books-and-exceptions.component.ts:262-294, 1220-1244`: Overlay host drops `groupId`/`ledgerId` into `<mc-account-books-and-exceptions>`, component never reads `?ledgerId=` from route params, and Account Books Monthly Summary (`lines 262-294`) has ZERO click/`Enter` drill-down from Month → Vouchers!
- **Acceptance Criteria**:
  1. Wire `groupId`/`ledgerId`/`fromDate`/`toDate`/`bookType`/`viewMode` across BOTH URL query params AND `erp-shell` overlay frames (`Alt+G` / drill stack).
  2. Implement recursive tree lookup across arbitrary depth in `TrialBalanceComponent` so `Enter` drills smoothly through nested sub-groups (`Current Assets -> Sundry Debtors -> Party Ledger`).
  3. Pressing `Enter` on any Ledger opens **Ledger Monthly Summary** → `Enter` on Month opens **Ledger Vouchers Register** (for that month) → `Enter` on Voucher opens **Voucher Alteration**.
  4. `Esc` unwinds exactly one drill-down level at a time, restoring the **exact previously highlighted row & scroll position**.
- **Verification**: Playwright mouseless E2E test executing full 5-hop drill-down `Balance Sheet -> Current Assets -> Sundry Debtors -> Party Ledger Monthly -> April Vouchers -> Voucher Alteration -> Esc x5` verifying exact restored row focus at every hop.

### `GAP-W5-WEB-002` — Fake Transient Print Config, `Ctrl+P` Bypasses `report.output`, & Account Books/Exceptions/Statistics Print Downloads Trial Balance PDF
- **Severity**: `P0` | **Category**: `BEHAVIOR_DRIFT` / `MISSING` | **Owner Agent**: `mc-angular-ux-engineer`
- **Specs Violated**: `WF-RPT-011`, `MENU-RPT-033`, `MENU-RPT-034`, `KEY-RPT-029`, `KEY-RPT-030`
- **Exact Code Evidence**:
  - `ui/src/app/layout/erp-shell.component.ts:2443-2553, 5000-5007`: `applyPrintConfigModal()` only mutates local transient fields and shows a toast — zero `GET/PUT /api/v1/companies/{cid}/print-config` persistence, never sent to PDF generation, missing logo upload (Base64 PNG/SVG), watermark, accent color, bank details, HSN summary, declaration, jurisdiction, PO terms, and live preview.
  - `ui/src/app/features/reports/account-books-and-exceptions.component.ts:1453-1464`: `exportPdf()` hardcodes **`'trial-balance'`** for Account Books, Ledger Vouchers, all 8 Registers, Exceptions, Statistics, and Stock Query!
  - `trial-balance.component.ts:789-791`, `profit-and-loss.component.ts:935-937`, `balance-sheet.component.ts:766-768`, `schedule-iii.component.ts:609-611`, `bills-ageing.component.ts:378-380`: `Ctrl+P` (`print.current`) directly triggers file download bypassing `<mc-report-output-modal>` (`report.output`); and inside `<mc-report-output-modal>`, both `printRequested` (`[P]`) and `exportRequested` (`[E]`) just download the file instead of opening browser print preview for `[P]`.
  - `bills-ageing.component.ts` and `cash-flow-and-ratios.component.ts` omit `<mc-report-output-modal>` completely.
- **Acceptance Criteria**:
  1. Bind `Alt+P -> Print Configuration` modal to live `GET/PUT /api/v1/companies/{cid}/print-config` with full branding/layout/invoice/PO fields and live PDF preview (`[V]`).
  2. Route `Ctrl+P` across ALL 7 financial report components (plus Voucher Entry & Day Book) through `<mc-report-output-modal>` (`Print [P]` invokes browser PDF print preview via hidden `<iframe>` + `print()`, `Export PDF [E]` downloads `.pdf`, `Configure [G]` opens Print Configuration, `Close [C]`/`Esc` closes).
  3. Pass exact `reportType` slug (`account-book`, `ledger-statement`, `cash-flow`, `funds-flow`, `ratios`, `ageing`, `statistics`, `exceptions`, `cost-centres`, etc.) and active filters to `ReportsService.exportReportPdf` — zero hardcoded `'trial-balance'`!
- **Verification**: Playwright E2E verifying Print Config survives full page reload, `Ctrl+P` opens `report.output` on every financial report, and intercepted PDF requests match the active report slug (never `'trial-balance'` on Account Books/Exceptions/Statistics).

### `GAP-W5-WEB-003` — Fake Comparative/Auto Columns (`₹ 0.00`), Copy-Paste `Alt+C` Bug, Broken `Shift+Enter`, Missing `Space`/`Ctrl+Space`, Stale Totals After `Alt+R`, & Incomplete `Ctrl+B`
- **Severity**: `P0` | **Category**: `BEHAVIOR_DRIFT` / `MISSING` | **Owner Agent**: `mc-angular-ux-engineer`
- **Specs Violated**: `WF-RPT-001`, `WF-RPT-002`, `WF-RPT-003`, `WF-RPT-010`, `KEY-RPT-009`..`020`, `KEY-RPT-024`
- **Exact Code Evidence**:
  - `ui/src/app/features/reports/balance-sheet.component.ts:169-173, 757-759, 782-784`: `Alt+N`/`Alt+C` toggle boolean `autoColumnar` with ZERO backend API call → comparative column renders **`₹ 0.00` on every row**!
  - `ui/src/app/features/reports/profit-and-loss.component.ts:951-953`: `Alt+C` (`report.addColumn`) copy-paste bug toggles `detailedMode`! P&L also lacks `Alt+N`/`Alt+A`/`Alt+D`, lacks `Ctrl+H` Horizontal↔Vertical toggle, and lacks `F7` Show Percentages.
  - `ui/src/app/features/reports/trial-balance.component.ts:783-785, 805-807`: `Alt+C`/`Alt+N` only toggle Opening/Transaction columns (zero comparative period columns) and lack `Alt+A`/`Alt+D`.
  - `trial-balance.component.ts:802-804`, `profit-and-loss.component.ts:948-950`, `balance-sheet.component.ts:779-781`: `Shift+Enter` (`report.explodeRow`) toggles global `detailedMode` instead of exploding ONLY the focused row in-place!
  - `profit-and-loss.component.ts:210, 255, 308, 352`, `balance-sheet.component.ts:198, 254, 297, 335`, `schedule-iii.component.ts:217, 220`, `account-books-and-exceptions.component.ts:336, 339`: `Alt+R` hides rows visually **without recalculating visible subtotals/totals** (showing stale server grand totals!). Even `trial-balance.component.ts:743` miscalculates when hiding a child ledger row in detailed mode.
  - Zero `Space` / `Ctrl+Space` multi-row selection across all 7 financial report components.
  - `Ctrl+B` only flips `includeOptional` boolean on TB/P&L/BS; `ReportsService` never sends `includePostDated` or `roundingScale`.
- **Acceptance Criteria**:
  1. Build reusable Web `ReportComparativeService` + `ComparativeColumnModal` (`Alt+C`/`Alt+A`/`Alt+N`/`Alt+D`) fetching live server data for custom periods or auto-generated Monthly/Quarterly/Yearly columns across BS, P&L, TB, Schedule III, Cash/Funds Flow, and Account Books.
  2. Fix `Shift+Enter` across all hierarchical financial reports to maintain a `Set<string>` of individually exploded `rowKey`s in-place (independent of global `Alt+F1` `detailedMode`).
  3. Add `Space`/`Ctrl+Space` row selection and exact `ExactDecimal` (`bigint`) visible-subtotal recalculation on `Alt+R`/`Alt+U`/`Ctrl+U` across every financial report (properly handling parent/child hierarchy without double-deduction).
  4. Add unified `Ctrl+B` Basis of Values modal (`includeOptional`, `includePostDated`, `roundingScale`, `format`), plus `Ctrl+H` Vertical toggle and `F7` Show Percentages on P&L.
- **Verification**: Playwright E2E verifying live comparative column non-zero amounts on BS/P&L/TB, single-row `Shift+Enter` explosion leaving sibling groups collapsed, `Space` + `Alt+R` exact `ExactDecimal` subtotal reduction + `Alt+U`/`Ctrl+U` restoration, and `Ctrl+B` `roundingScale=LAKHS` + `includePostDated=true`.

### `GAP-W5-WEB-004` — Missing Funds Flow, `D -> S -> C` Cost Centres Routes to Master CRUD, Zero Keyboard/Drill-Down in Cash Flow & Ratios, Broken Exception/Statistics Drill-Down & Missing `F4`/`F6`/`F8` in Account Books
- **Severity**: `P1` | **Category**: `MISSING` / `BEHAVIOR_DRIFT` | **Owner Agent**: `mc-angular-ux-engineer`
- **Specs Violated**: `WF-RPT-005`..`009`, `MENU-RPT-006`, `MENU-RPT-025`, `MENU-RPT-031`, `KEY-RPT-005`, `006`, `021`, `023`, `025`
- **Exact Code Evidence**:
  - `ui/src/app/features/gateway/gateway.component.ts:336`: `Cost Centres Summary` routes to `/app/masters/cost-centres` (Master CRUD!) instead of a Cost Centres analytical report (`Category/Cost Centre/Ledger/Group Break-up`).
  - Zero `Funds Flow` route/view in `app.routes.ts`, `gateway.component.ts`, or `cash-flow-and-ratios.component.ts`.
  - `ui/src/app/features/reports/cash-flow-and-ratios.component.ts:1-466`: ZERO keyboard navigation (`ArrowUp`/`ArrowDown`/`Enter`), ZERO `ShortcutCommandRegistry` bindings (`F2`, `Alt+F2`, `Ctrl+P`, `Ctrl+B`, `Alt+R/U`), ZERO constituent group drill-down, missing 6 Tally 7.2 Ratio rows (`Bank OD`, `Operating Cost %`, `ROI %`, `Wkg. Capital Turnover`, `Debtors/Creditors Due Till Today`).
  - `ui/src/app/features/reports/account-books-and-exceptions.component.ts:57-70, 352-462, 1257` & `reports.service.ts:814-824`:
    - `POST_DATED_VOUCHERS` is missing from `EXCEPTION_TYPE_OPTIONS` (breaking Gateway `D -> X -> T`!).
    - Exceptions for `BILL` (`Overdue Receivables`/`Payables`), `LEDGER` (`Negative Ledgers`), and `STOCK_ITEM` (`Negative Stock`) fail to drill down because `resolvedVoucherId` is null for non-voucher entities!
    - Statistics (`lines 396-462`) has zero keyboard cursor and zero `Enter`/click drill-down into the 24 voucher registers or 11 master lists.
    - Account Books lacks `F4` switch ledger/group (`F4` only bound for `STOCK_QUERY` at `line 1257`), lacks `F6` Monthly Summary toggle + Month drill-down, and lacks `F8` Columnar Register table rendering.
- **Acceptance Criteria**:
  1. Add dedicated `/app/reports/funds-flow` and `/app/reports/cost-centres` routes + Gateway leaves (`D -> F` Funds Flow distinct from Schedule III; `D -> S -> C` Cost Centres analytical report, NOT Master CRUD!).
  2. Equip `CashFlowAndRatiosComponent` with full keyboard navigation (`ArrowUp/Down/Enter/Esc`), constituent group drill-down, all 6 additional ratios, and standard shortcuts (`F2`, `Alt+F2`, `Ctrl+B`, `Ctrl+P`, `Alt+R/U/Ctrl+U`).
  3. Add `POST_DATED_VOUCHERS` to Exceptions, implement entity-aware drill-down (`VOUCHER` → Alteration, `BILL` → Originating Voucher/Outstandings, `LEDGER` → Ledger Vouchers, `STOCK_ITEM` → Stock Item Monthly), add full Statistics keyboard drill-down (24 voucher types + 11 masters + `postDatedCount` column), and wire `F4` Switch Ledger/Group, `F6` Monthly Summary toggle + Month drill-down, and `F8` Columnar Register in Account Books.
- **Verification**: Playwright E2E covering `D -> S -> C` Cost Centres drill-down, Funds Flow, Ratio Analysis `Enter` → Group Summary, Statistics `Enter` → Sales Register → `F8` Columnar, and all 10 Exception types incl. `POST_DATED_VOUCHERS` & `OVERDUE_RECEIVABLES` drill-down.

### `GAP-W5-WEB-005` — Schedule III Missing Excel Export, Unmapped Warnings & Keyboard Navigation; Bills Outstandings/Ageing Missing Configurable Buckets & Ledger/Group Outstandings
- **Severity**: `P1` | **Category**: `MISSING` | **Owner Agent**: `mc-angular-ux-engineer`
- **Specs Violated**: `WF-RPT-004`, `WF-RPT-008`, `MENU-RPT-022`, `023`, `024`, `KEY-RPT-005`, `006`, `023`, `031`
- **Exact Code Evidence**:
  - `ui/src/app/features/reports/schedule-iii.component.ts:1-737`: Zero `@HostListener` keyboard navigation (`ArrowUp`/`ArrowDown`/`Enter`), zero `Alt+E` Schedule III Excel export, zero unmapped ledger warning banner, zero Note-item drill-down to Ledger Vouchers, zero `Ctrl+U` restore-all.
  - `ui/src/app/features/reports/bills-ageing.component.ts:1-468`: Hardcoded 4 ageing buckets (no `F6` custom intervals or Bill-Date vs. Due-Date toggle), no Ledger Outstandings (`?view=LEDGER` + `F4` ledger picker) or Group Outstandings (`?view=GROUP` + `F4` group picker) modes, ignores `?view=` query params, missing `Alt+R`/`Alt+U`/`Ctrl+U`/`Space`/`F2`/`Alt+F2` and `<mc-report-output-modal>`.
- **Acceptance Criteria**:
  1. Add keyboard cursor + `Enter` Note/Ledger drill-down, Unmapped Ledger warning banner, `Alt+E` Excel `.xlsx` download, complete Div I P&L section, and `Ctrl+U` to `ScheduleIiiComponent`.
  2. Add `F6` Ageing Methods & Custom Buckets modal (`ageingBy`, `buckets`), `LEDGER`/`GROUP` Outstandings views with `F4` picker, `ON_ACCOUNT` disclosure, bill→voucher `Enter` drill-down, and full analytical/output shortcuts to `BillsAgeingComponent`.
- **Verification**: Playwright E2E testing Schedule III keyboard drill-down + `Alt+E` `.xlsx` export, and Bills Ageing custom buckets (`0,15,45,90`) + Ledger/Group Outstandings switching via `F4`/`F6`.

---

## 5. Detailed Gap Ledger — Layer C: Java 25 Swing Desktop (`desktop/`)

### `GAP-W5-SWG-001` — `PagePrintAdapter` & `RawDevicePrintCompiler` Are 100% Disconnected Islands; Print Dispatches 16-Byte Dummy & PDF Export Hardcodes `"trial-balance"` & Discards Bytes
- **Severity**: `P0` | **Category**: `BEHAVIOR_DRIFT` / `MISSING` | **Owner Agent**: `mc-swing-desktop-engineer`
- **Specs Violated**: `WF-RPT-011`, `WF-RPT-012`, `MENU-RPT-033`, `MENU-RPT-034`, `KEY-RPT-029`..`032`
- **Exact Code Evidence**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/device/PagePrintAdapter.java:1-160` & `RawDevicePrintCompiler.java:1-160`: Repository-wide grep proves **ZERO callers** anywhere in `desktop/src/main/java` — both hardware device printing engines are completely unwired!
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:7933-7987`: `executeDefaultPrintDispatch()` constructs a **16-byte placeholder** `byte[] placeholderPdf = "%PDF-1.4\n%%EOF\n".getBytes(...)`, logs it as `SUBMITTED` in `PrintAttemptLedger` without calling `PagePrintAdapter`, `PrinterJob`, or `RawDevicePrintCompiler`, and never prints actual server PDF bytes!
  - `MoneyCraftDesktopFrame.java:7989-8024`: `executeDefaultPdfExportDispatch()` hardcodes **`"trial-balance"`** for EVERY non-voucher view AND **discards `byte[] bytes`** on callback (never saves to disk, never opens viewer, never prints)!
  - `MoneyCraftDesktopFrame.java:4579-4651` (`buildDeviceConsolePanel`) & `line 7534` (`device.reprintDuplicate`): Device Console has zero OS printer enumeration (`PrintServiceLookup.lookupPrintServices`), zero target printer/raw profile selector, zero test print, and `Audited Reprint` (`line 4640` & `line 7534`) passes dummy `"%PDF-1.4 DUPLICATE / REPRINT"` bytes instead of re-fetching and dispatching real document bytes!
  - `MoneyCraftDesktopFrame.java:3637-3695` (`openPrintConfigurationModal`): Transient Swing fields only — never calls `GET/PUT /api/v1/companies/{cid}/print-config` and misses branding/invoice/PO fields.
- **Acceptance Criteria**:
  1. Wire `DesktopApiClient.getPrintConfig` / `savePrintConfig` (`GET/PUT /print-config`) into `openPrintConfigurationModal` with full Wave 5 fields.
  2. Resolve exact active `reportType` slug & filter payload for the current Swing screen (`VIEW_TRIAL_BALANCE`, `VIEW_DAY_BOOK`, `VIEW_VOUCHER_ENTRY`, and every `ReportsWorkbenchPanel` route) — zero hardcoded `"trial-balance"`!
  3. Wire `executeDefaultPrintDispatch` to stream real canonical PDF bytes (or compile raw ESC/POS / ESC/P / TSPL payload via `RawDevicePrintCompiler`), record authentic `PrintAttemptLedger` lifecycle over the real bytes, and physically dispatch via `PagePrintAdapter` (`PrinterJob` + PDFBox `PDFPrintable`) or raw device output stream.
  4. Wire `executeDefaultPdfExportDispatch` to save the real PDF bytes via `JFileChooser` (or configured export path with confirmation banner & optional `Desktop.open()`).
  5. Upgrade Local Device & Spooler Console (`Alt+P -> Local Device & Spooler Console`) with live `PrintServiceLookup` OS printer picker, Raw Device profile manager, test print, real `OUTCOME_UNKNOWN` reconciliation (`Ctrl+Shift+Q`), and real-document Audited Duplicate Reprint (`Ctrl+Shift+M` with `duplicateWatermark = true`).
- **Verification**: JUnit 5 Swing tests with mock/virtual `PrintService` + live server proving: (a) `PagePrintAdapter` and `RawDevicePrintCompiler` are invoked with real `%PDF-` / ESC-POS bytes (`> 1000` bytes, never 16-byte dummy), (b) `PrintAttemptLedger` SHA-256 matches streamed PDF, (c) `Export PDF` writes non-empty valid PDF matching active report slug, (d) `Print Configuration` persists round-trip to server.

### `GAP-W5-SWG-002` — Swing Financial Statements Collapse to 1–3 Stub/Bogus Rows (`BS`, `P&L`, `Schedule III`, `Cash Flow`, `Ratios`, `Ageing`, `Statistics`)
- **Severity**: `P0` | **Category**: `BEHAVIOR_DRIFT` | **Owner Agent**: `mc-swing-desktop-engineer`
- **Specs Violated**: `WF-RPT-001`, `WF-RPT-002`, `WF-RPT-004`..`006`, `WF-RPT-008`, `ORACLE-FIN-001`..`003`
- **Exact Code Evidence**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/dto/BalanceSheetReportDto.java:6-14` & `ReportsWorkbenchPanel.java:2012, 2457-2475`: DTO omits `liabilityLines`, `assetLines`, `closingStockValue`, `profitAndLossBalance`, `openingBalanceDifference`, `unadjustedForexDebit/Credit`; `ReportsWorkbenchPanel` hardcodes `"VERTICAL", false` (`line 2012`) and renders ONLY **2 summary rows** (`Total Liabilities & Equity`, `Total Assets`)!
  - `ReportsWorkbenchPanel.java:2477-2498`: `populateProfitAndLoss` renders ONLY **3 hardcoded rows** (`Sales`, `Purchases`, `Net Profit`) — dropping Opening Stock, Closing Stock, Direct/Indirect Expenses & Incomes, Gross Profit, Net Loss, and all child ledgers!
  - `ReportsWorkbenchPanel.java:2180-2206, 2238-2247, 2738-2767`: **Schedule III**, **Cash Flow**, **Ratio Analysis**, and **ALL `STATEMENT:*` Outstandings/Ageing** routes call `populateGenericReportJson` which renders **EXACTLY ONE BOGUS `0.00 / 0.00 / 0.00` ROW**!
  - `ReportsWorkbenchPanel.java:2624-2650`: `populateStatistics` reads non-existent JSON keys `"voucherTypeName"` (server sends `"name"`) and `"masterType"` (server sends `"name"`), printing literal **`"Voucher Type"`** on all 24 rows and literal **`"Master"`** on all 11 rows!
- **Acceptance Criteria**:
  1. Upgrade Swing DTOs (`BalanceSheetReportDto`, `ProfitAndLossReportDto`, plus typed DTOs for Schedule III, Cash Flow, Funds Flow, Ratio Analysis, Ageing/Outstandings, Cost Centres, Statistics) to deserialize 100% of server response fields.
  2. Implement a dedicated `FinancialReportRenderer` in Swing (`desktop/ui/`) rendering:
     - **Balance Sheet**: Horizontal T-format two-pane table (default) + `Ctrl+H` Vertical toggle, full Liabilities & Assets hierarchy, `Profit & Loss A/c`, `Closing Stock`, `Unadjusted Forex Gain/Loss`, `Difference in Opening Balances`, and exact balanced totals.
     - **P&L**: Two-section Trading + P&L table (Horizontal + `Ctrl+H` Vertical) with Opening/Closing Stock, Direct/Indirect sections, Gross/Net Profit or Loss, and `F7` % column.
     - **Schedule III**: Tabbed/switchable Part I Balance Sheet, Part II Statement of P&L, Notes to Accounts, Unmapped Ledger banner, and `Alt+E` `.xlsx` export.
     - **Cash Flow & Funds Flow**: Full Monthly summary + Operating/Investing/Financing or Sources/Applications + Working Capital break-up.
     - **Ratio Analysis**: Full Principal Groups (left) + Principal Ratios (right) matching `ORACLE-FIN-001`.
     - **Bills Receivable/Payable & Ageing**: All pending bills with Party, Ref No., Opening, Pending, Due On, Overdue Days, and configurable Ageing bucket columns.
     - **Statistics**: Fix JSON keys (`"name"`, `"postDatedCount"`) displaying all 24 real Voucher Type names and 11 Master names with counts.
- **Verification**: Swing headless EDT integration tests against live server asserting exact row counts and `₹ 0.00` numerical parity with `ORACLE-FIN-001` (`ABC & Co`) across BS, P&L, Schedule III, Cash Flow, Ratios, Bills Receivable/Payable, and Statistics.

### `GAP-W5-SWG-003` — Swing Trial Balance (`VIEW_TRIAL_BALANCE`) Drops Hierarchy/Transactions/Forex, Has Zero Progressive Drill-Down, & Fake `comparativeColumnCount++`
- **Severity**: `P0` | **Category**: `BEHAVIOR_DRIFT` / `MISSING` | **Owner Agent**: `mc-swing-desktop-engineer`
- **Specs Violated**: `WF-RPT-003`, `WF-RPT-010`, `ORACLE-FIN-001`, `ORACLE-FIN-003`, `KEY-RPT-006`, `007`, `015`..`018`
- **Exact Code Evidence**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/dto/TrialBalanceRowDto.java` & `TrialBalanceReportDto.java:7-25`: Omit `rowType`, `groupId`, `ledgerId`, `parentGroupId`, `depthLevel`, `children`, `unadjustedForexDebit`, `unadjustedForexCredit`, `roundingScale`, `includePostDated`.
  - `MoneyCraftDesktopFrame.java:3120-3132, 4335-4360, 8041-8060`: `trialBalanceTableModel` omits `Transactions Dr/Cr` columns and Grand Total / `isBalanced` footer, hardcodes `includeOptional = false`, has ZERO `Enter` progressive drill-down, ZERO `Shift+Enter` single-row explode, ZERO `Esc` drill-stack unwind (`handleEscapeKey` lines `2928-2931` only checks `VIEW_REPORTS_EXPLORER`), and `comparativeColumnCount` (`lines 382, 857-864, 7408, 7686`) merely increments an unused integer!
- **Acceptance Criteria**:
  1. Expand `TrialBalanceRowDto` / `TrialBalanceReportDto` to full recursive hierarchy + `Unadjusted Forex` + Basis metadata.
  2. Render Opening (`Dr`/`Cr`), Transactions (`Dr`/`Cr`), Closing (`Dr`/`Cr`), indented Group hierarchy (`Alt+F1` / `Shift+Enter` in-place), `F5` Ledger-wise flat toggle, and exact Grand Total + `Balanced` badge footer.
  3. Wire full progressive `Enter`/`Esc` drill-down (`Group -> Sub-Group -> Ledger Monthly -> Ledger Vouchers -> Voucher Alteration`) restoring exact row selection, plus real server-backed Comparative/Auto columns (`Alt+C/A/N/D`), `Space`/`Ctrl+Space`, `Alt+R/U/Ctrl+U` exact `BigDecimal` subtotal recalc, and `Ctrl+B` Basis of Values.
- **Verification**: Swing JUnit 5 EDT test asserting `ABC & Co` TB `Dr = Cr = 3,38,580.00`, `F5` ledger-wise toggle, `Enter` drill-down through 4 levels + `Esc` cursor restore, and `Alt+C` real server comparative column.

### `GAP-W5-SWG-004` — All Interactive Report Shortcuts (`Alt+F1`, `Shift+Enter`, `Space`, `Alt+R/U/Ctrl+U`, `Ctrl+B`, `Ctrl+H`, `Alt+C/A/N/D`, `F4`–`F8`) Gated Behind `isInventoryRouteActive()` — Dead or Hijacked on Financial Reports
- **Severity**: `P0` | **Category**: `BEHAVIOR_DRIFT` / `MISSING` | **Owner Agent**: `mc-swing-desktop-engineer`
- **Specs Violated**: `WF-RPT-010`, `KEY-RPT-008`..`025`
- **Exact Code Evidence**:
  - `MoneyCraftDesktopFrame.java:7263-7273`: `Alt+F1` (`report.toggleDetailed`) checks `isInventoryRouteActive()` — ignored on TB, BS, P&L, Schedule III, Cash Flow, Account Books, Outstandings!
  - `MoneyCraftDesktopFrame.java:7314-7347`: `F4`, `F6`, `F7`, `F8` check `isInventoryRouteActive()` — pressing `F4`/`F6`/`F7`/`F8` inside Balance Sheet, P&L, Account Books, or Outstandings **abruptly switches the user into Contra / Receipt / Journal / Sales Voucher Entry!**
  - `MoneyCraftDesktopFrame.java:7366-7369`: `Ctrl+H` (`voucher.changeMode`) unconditionally cycles Voucher Entry mode — zero Horizontal↔Vertical toggle on Balance Sheet / P&L!
  - `MoneyCraftDesktopFrame.java:7405-7410, 7544-7558, 7682-7693`: `Alt+C`/`Alt+A`/`Alt+D`/`Alt+N` check `isInventoryRouteActive()` — falling through to fake `comparativeColumnCount++` / `+= 4` or Day Book Add/Delete on financial reports!
  - `MoneyCraftDesktopFrame.java:7625-7681`: `Space`, `Ctrl+Space`, `Alt+R`, `Alt+U`, `Ctrl+U`, and `Shift+Enter` ALL gate on `isInventoryRouteActive()` — `Shift+Enter` literally only updates status text (`line 7679`) without exploding ANY row!
  - `MoneyCraftDesktopFrame.java:7694-7700` & `ReportBasisOfValuesDialog.java:42-54`: `Ctrl+B` gates on `isInventoryRouteActive()`, falling through to plain date filter modal on financial reports; `ReportBasisOfValuesDialog` lacks `includePostDated`, `roundingScale`, `format`, `showOpening`, `showTransactions`, `showPercentages`.
  - `MoneyCraftDesktopFrame.java:7801-7814`: Every `reportPanelPredicates` entry enforces `&& reportsExplorerPanel.isInventoryRouteActive()`.
- **Acceptance Criteria**:
  1. Generalize `ReportsWorkbenchPanel` interactive report state (progressive drill-down stack with cursor restore, `explodedRowKeys` set for true single-row `Shift+Enter`, `Space`/`Ctrl+Space` selection, `Alt+R`/`Alt+U`/`Ctrl+U` with exact `BigDecimal` visible subtotal recalculation, live server-backed `Alt+C`/`Alt+A`/`Alt+N`/`Alt+D` comparative/auto columns, `Ctrl+B` financial Basis of Values, `Ctrl+H` Horizontal↔Vertical, and `F4`–`F8` financial pivots) to apply to **ALL financial report routes AND `VIEW_TRIAL_BALANCE`**, not just inventory routes!
  2. Update `MoneyCraftDesktopFrame` shortcut handlers and `reportPanelPredicates` so `F4`–`F8`, `Ctrl+H`, `Alt+C/A/N/D`, `Alt+R/U/Ctrl+U`, `Shift+Enter`, `Space`/`Ctrl+Space`, `Alt+F1`, and `Ctrl+B` route cleanly to financial reports without ever hijacking into Voucher Entry or incrementing dummy counters.
- **Verification**: Swing `DesktopCommandRegistry` + EDT test suite firing every shortcut (`KEY-RPT-005`..`031`) across BS, P&L, TB, Account Books, Outstandings, and Schedule III, asserting zero unintended Voucher Entry switches and authentic state/API transitions.

### `GAP-W5-SWG-005` — Swing Account Books Missing `F4`/`F6`/`F8` & Target Passing, Outstandings/Cost Centres Fall-Through, Gateway Missing `Funds Flow` & `POST_DATED_VOUCHERS`, Broken Exception/Statistics Drill-Down
- **Severity**: `P1` | **Category**: `MISSING` / `BEHAVIOR_DRIFT` | **Owner Agent**: `mc-swing-desktop-engineer`
- **Specs Violated**: `WF-RPT-005`, `WF-RPT-007`..`009`, `MENU-RPT-006`, `022`..`026`, `031`
- **Exact Code Evidence**:
  - `ReportsWorkbenchPanel.java:2207-2216, 2500-2560`: Always calls `getAccountBookReport(..., null, from, to)` (never passes `groupId`/`ledgerId`, no `F4` Ledger/Group picker, no `F6` Monthly Summary toggle + Month drill-down, no `F8` Columnar Register table; `CASH_BANK_SUMMARY` hides `summaryRows` if `voucherRows` non-empty).
  - `ReportsWorkbenchPanel.java:2238-2247`: `STATEMENT:LEDGER_OUTSTANDINGS`, `STATEMENT:GROUP_OUTSTANDINGS`, and `STATEMENT:COST_CENTRES` ALL fall into `getAgeingReport(companyId, "RECEIVABLES", to)` → `populateGenericReportJson` (`1` bogus `0.00` row!).
  - `GatewayCascadeTree.java:200, 243-253`: Conflates `Funds Flow / Schedule III` into a single leaf routing only to `REPORT:SCHEDULE_III`; omits `EXCEPTION:POST_DATED_VOUCHERS` from Exception Reports sub-menu!
  - `ReportsWorkbenchPanel.java:2579, 2624-2650`: `populateExceptionReportForRoute` sets `rowVoucherIds = null` for `BILL`, `LEDGER`, and `STOCK_ITEM` exceptions (breaking `Enter` drill-down on Overdue Bills, Negative Ledgers, Negative Stock), and Statistics has zero `Enter` drill-down into Voucher Registers or Chart of Accounts.
- **Acceptance Criteria**:
  1. Separate `REPORT:FUNDS_FLOW` (`F`) and `REPORT:SCHEDULE_III` (`3`/`H`) and add `EXCEPTION:POST_DATED_VOUCHERS` (`T`) in `GatewayCascadeTree` and `Go To` (`Alt+G`).
  2. Wire `STATEMENT:COST_CENTRES` to `/reports/cost-centres` (`Category -> Cost Centre -> Ledger -> Vouchers` drill-down) and `STATEMENT:LEDGER_OUTSTANDINGS` / `STATEMENT:GROUP_OUTSTANDINGS` / `STATEMENT:AGEING` to `/reports/ageing` with `F4` Ledger/Group picker and `F6` custom buckets dialog.
  3. Wire Account Books (`BOOK:*`) with `groupId`/`ledgerId` propagation, `F4` Switch Ledger/Group modal, `F6` Monthly Summary ↔ Voucher List toggle + Month drill-down, and `F8` Columnar Register rendering.
  4. Wire entity-aware `Enter` drill-down on ALL 10 Exception types (`VOUCHER`/`BILL`/`LEDGER`/`STOCK_ITEM`) and ALL 24 Voucher Types + 11 Masters in Statistics.
- **Verification**: Swing EDT tests validating Gateway navigation (`D -> F`, `D -> S -> C`, `D -> X -> T`), Account Books `F4`/`F6`/`F8`, Cost Centres drill-down, Statistics `Enter` → Register/CoA, and Non-Voucher Exception drill-down.

---

## 6. Recommended Wave 5 Non-Regression Execution Sequence
1. **Stage 1 — Server & Flyway (`mc-db-schema-architect` + `mc-spring-backend-engineer`)**:
   - Close `GAP-W5-SRV-001` (Unadjusted Forex sign & BS), `GAP-W5-SRV-002` (Opening Stock / Non-Integrated / P&L orphan row), `GAP-W5-SRV-003` (`mc_company_print_config` + Day Book total fix + 18 PDFs + pooled Playwright + Tax Invoice/PO/Schedule III PDFs), `GAP-W5-SRV-004` (Funds Flow, Cost Centres, Columnar Register, Schedule III Excel), `GAP-W5-SRV-005` (P&L `groupId`s, 6 Ratios, Schedule III warnings & Div I P&L, `roundingScale`/`includePostDated`), `GAP-W5-SRV-006` (Account Books `effective_date`/`mc_entry`, custom Ageing, Statistics `postDatedCount`), `GAP-W5-SRV-007` (OpenAPI).
   - Gate: `mvn -f server/pom.xml test` + Real PG18 oracle tests (`ORACLE-FIN-001..004` at `₹ 0.00` variance).
2. **Stage 2 — Web & Swing Parallel Execution (`mc-angular-ux-engineer` || `mc-swing-desktop-engineer`)**:
   - Web closes `GAP-W5-WEB-001`..`005` against the upgraded `/api/v1` endpoints.
   - Swing closes `GAP-W5-SWG-001`..`005` (wiring real `PagePrintAdapter`/`RawDevicePrintCompiler`, full `FinancialReportRenderer`, TB/BS/P&L/Schedule III/Cash&Funds Flow/Ratios/Ageing/Cost Centres/Statistics/Account Books, and unlocking all financial report shortcuts from `isInventoryRouteActive()`).
3. **Stage 3 — Full-App Wave 5 Verification & Non-Regression Gate (`mc-parity-workflow-verifier`)**:
   - Re-verify Waves 1–4 non-regression suites + full Wave 5 Playwright mouseless E2E + Swing EDT/device print verification + `ORACLE-FIN-001..004` `₹ 0.00` cross-client parity + `verify_manifest.py` zero-TODO gate.
