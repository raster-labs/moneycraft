# Wave 7 — Banking, Auto BRS, Cheque/Post-Dated, OCR Staging & `SUPER_ADMIN` Connected Portals Vault: Clean-Room Menu & Keyboard Shortcut Specification

> **Clean-Room & Browser Safety Governance**: Derived strictly from authorized specifications (`59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md`, `50_WEB_ACCESSIBILITY_PREFERENCES_AND_HELP.md`, `51_GOVERNMENT_INTEGRATION_CONFIGURATION.md`, `05_banking_payroll_reporting_ai/*.md`, `moneycraft-stack-and-ux-standards`) and audited directly against `server/` (`UiPreferencesService.java`), `ui/` (`gateway.component.ts`, `erp-shell.component.ts`, `go-to-palette.component.ts`, `shortcut-command.registry.ts`, `banking-brs-workbench.component.ts`, `government-integrations.component.ts`), and `desktop/` (`GatewayCascadeTree.java`, `MoneyCraftDesktopFrame.java`, `ReportsWorkbenchPanel.java`, `DesktopCommandRegistry.java`).

---

## 1. 3-Level Gateway (`N`), Top Omni-Bar & `Alt+G` Go To Menu Contracts (`MENU-W7-001`..`MENU-W7-026`)

### 1.1 Gateway of MoneyCraft — Utilities -> `BaNking` (`N`) 3-Level Cascade
> **Canonical Parity Rule (`Doc 59 §2.3` + `UM-110-01`)**: Both Angular 22 Web (`gateway.component.ts:478-495`) and Java 25 Swing (`GatewayCascadeTree.java:307-315`) MUST expose identical Level-2 & Level-3 mnemonics under `N` (`BaNking`).

| Menu ID | Gateway Cascade Path | Mnemonic & Label | Target Route (Web `ui/`) | Target Route (Swing `desktop/`) | Current Parity Status |
|---|---|---|---|---|---|
| `MENU-W7-001` | `N -> B` | `B`: **Bank Reconciliation (Auto / Manual BRS)** | `/app/banking/brs` | `BANKING:BRS` | **PARTIAL / FAIL** (Web lacks Potential Matches/Create Vch/F12/PDF; Swing sends `bankLedgerId=null` -> HTTP 400!) |
| `MENU-W7-002` | `N -> C` | `C`: **Cheque Register & Printing** *(Level-2 branch or tab hub)* | `/app/banking/cheque-books` (with sub-items `R` Register, `P` Printing) | `BANKING:CHEQUE_REGISTER` *(currently missing mnemonic `C` in Swing — mapped to `P` & `R`!)* | **DRIFT / FAIL** (Swing missing `N -> C` mnemonic; both missing 7-bucket register & geometry print) |
| `MENU-W7-003` | `N -> C -> R` *(alias `N -> R`)* | `R`: **Cheque Register (7 Status Buckets)** | `/app/banking/cheque-books?view=register` | `BANKING:CHEQUE_REGISTER` | **FAIL** (Web ignores `?view=register`; Swing uses broken stub) |
| `MENU-W7-004` | `N -> C -> P` | `P`: **Cheque Printing (Dimensions & A/c Payee PDF)** | `/app/banking/cheque-printing` (alias `/app/banking/cheque-books?view=printing`) | `BANKING:CHEQUE_PRINT` | **FAIL** (Zero geometry/PDF implementation in server, Web, or Swing) |
| `MENU-W7-005` | `N -> D` | `D`: **Deposit Slips (Cash & Cheque)** | `/app/banking/deposit-slips` (alias `/app/banking/cheque-books?view=deposit-slips`) | `BANKING:DEPOSIT_SLIP` | **FAIL** (Web ignores `?view=deposit-slips`; Swing calls broken BRS endpoint with `null` bank!) |
| `MENU-W7-006` | `N -> P` | `P`: **Post-Dated Summary (Projected Bank Balance)** | `/app/banking/post-dated-summary` *(currently routes to generic `/app/reports/exceptions?type=POST_DATED_VOUCHERS`!)* | `BANKING:POST_DATED` *(currently mis-keyed as `S` in Swing `GatewayCascadeTree.java:313`!)* | **DRIFT / FAIL** (Mnemonic drift `P` vs `S`; no projected balance or Regularize PDC workflow) |
| `MENU-W7-007` | `N -> O` | `O`: **OCR Document Staging Queue** | `/app/banking/ocr-queue` | `BANKING:OCR_STAGING` | **PARTIAL / FAIL** (Web lacks edit/duplicate/reject/draft choice; Swing calls `/statements/import` -> 422!) |
| `MENU-W7-008` | `N -> Y` | `Y`: **Payroll & Employees** *(existing preserved)* | `/app/banking/payroll` | `BANKING:PAYROLL` | **PRESERVE** (Non-regression baseline; ensure Swing exposes if payroll enabled) |

### 1.2 Top Omni-Bar Banking & `SUPER_ADMIN` Vault Menus
> **RBAC Visibility Invariant (`[doc51]` §4)**: Vault entries (`MENU-W7-009`, `MENU-W7-010`, `MENU-W7-018`, `MENU-W7-026`) MUST be **hidden completely** unless `principal.superAdmin === true` on BOTH Web and Swing (in addition to server-side `403 MC-SUPER-ADMIN-REQUIRED`).

| Menu ID | Top Bar Trigger | Menu Entry & Mnemonic | Web (`erp-shell.component.ts`) | Swing (`MoneyCraftDesktopFrame.java`) | Current Parity Status |
|---|---|---|---|---|---|
| `MENU-W7-009` | `Alt+K` (`Company`) | `G`: **Government & Banking Integrations (`SUPER_ADMIN`)** | Rendered ONLY when `authStore.isSuperAdmin()` (`line 3881`) -> `/app/admin/government-integrations` | **MISSING** from `Alt+K` (`lines 4803-4823`); `DesktopSessionCoordinator` never parses `superAdmin`! | **PASS (Web) / MISSING (Swing)** |
| `MENU-W7-010` | `Alt+Z` (`Exchange`) | `G`: **Government & Connected Banking Vault (`SUPER_ADMIN`)** | **RBAC LEAK** (`erp-shell.component.ts:171, 3880-3890`): `exchange.govProfiles` is shown to NON-`SUPER_ADMIN` users! Must filter out unless `isSuperAdmin()`! | **MISSING** from `Alt+Z` (`lines 4848-4865`) | **BEHAVIOR_DRIFT (Web) / MISSING (Swing)** |
| `MENU-W7-011` | `Alt+Z` (`Exchange`) | `B`: **Bank Reconciliation / Connected Statement Sync** | `/app/banking/brs` (`erp-shell.component.ts:175, 5240`) | **MISSING** from `Alt+Z` (`lines 4848-4865`) | **PASS (Web) / MISSING (Swing)** |
| `MENU-W7-012` | `Alt+O` (`Import`) | `B`: **Import Bank Statement (CSV / MT940 / CAMT.053 / Excel)** | Currently routes `import.bank` to `/app/banking/ocr-queue` (`erp-shell.component.ts:5256-5258`) instead of opening Bank Statement Import in BRS! | `MoneyCraftDesktopFrame.java:4904` activates `BANKING:BRS` (broken stub, doesn't open import modal) | **DRIFT (Web) / PARTIAL (Swing)** |
| `MENU-W7-013` | `Alt+O` (`Import`) | `O`: **Stage Document for OCR Review** | **MISSING** distinct `Alt+O` item (conflated into `import.bank`) | **MISSING** from `Alt+O` | **MISSING** |
| `MENU-W7-014` | `Alt+P` (`Print`) | `Q`: **Cheque Printing (A/c Payee PDF)** | `print.cheque` -> `/app/banking/cheque-printing` (`erp-shell.component.ts:203, 5276` currently routes to `/app/banking/cheque-books`) | **MISSING** from `Alt+P` (`lines 4956-4971`) | **PARTIAL (Web) / MISSING (Swing)** |
| `MENU-W7-015` | `Alt+P` (`Print`) | `C`: **Print Current Banking Report / Slip / Cheque (`Ctrl+P`)** | Dispatches `brs` / `cheque-print` / `deposit-slip` / `post-dated-summary` PDF | `DesktopPrintCoordinator.resolveReportPdfSlug` currently falls through to `trial-balance`! | **FAIL (Server + Web + Swing)** |
| `MENU-W7-016` | `Alt+E` (`Export`) | `C`: **Export Current Banking Statement / PDC PDF (`Ctrl+E`)** | Downloads verified PDF bytes for active Banking tab | `DesktopPrintCoordinator.resolveReportPdfSlug` currently falls through to `trial-balance`! | **FAIL (Server + Web + Swing)** |
| `MENU-W7-017` | `F1` (`Help`) | Context Help for Banking & Vault | Maps `/admin/government-integrations` -> `HELP-110-018`; `/banking/*` falls back to generic help | Needs `/banking/*` & `AUDIT:GOV_INTEGRATIONS` -> `HELP-110-018` context help mapping | **PARTIAL** |
| `MENU-W7-018` | `D -> V -> G` | `G`: **Government & Banking Vault (`SUPER_ADMIN`)** | Not in `D -> V` (kept in `Alt+K`/`Alt+Z` for `SUPER_ADMIN`) | `GatewayCascadeTree.java:293` exposes `AUDIT:GOV_INTEGRATIONS` to ALL users! Must hide unless `isSuperAdmin()`! | **RBAC LEAK (Swing)** |

### 1.3 `Alt+G` (`Go To`) Non-Destructive Overlay & `Ctrl+G` (`Switch To`) Entries

| Menu ID | `Alt+G` Title | Web Route & Overlay `@switch` (`erp-shell.component.ts`) | Swing Target (`MoneyCraftDesktopFrame.java:2765-2795`) | RBAC Gate | Current Parity Status |
|---|---|---|---|---|---|
| `MENU-W7-019` | `Bank Reconciliation (Auto / Manual BRS)` | `/app/banking/brs` (`overlay` present) | `BANKING:BRS` (present) | Authenticated | **PARTIAL** (overlay works, workbench gaps) |
| `MENU-W7-020` | `Cheque Register (7 Status Buckets)` | `/app/banking/cheque-books?view=register` | `BANKING:CHEQUE_REGISTER` (**MISSING** in Swing Go To!) | Authenticated | **PARTIAL / MISSING** |
| `MENU-W7-021` | `Cheque Printing (A/c Payee PDF)` | `/app/banking/cheque-printing` (**MISSING** in Go To & overlay!) | `BANKING:CHEQUE_PRINT` (**MISSING** in Swing Go To!) | Authenticated | **MISSING** |
| `MENU-W7-022` | `Deposit Slips (Cash & Cheque)` | `/app/banking/deposit-slips` (**MISSING** in Go To & overlay!) | `BANKING:DEPOSIT_SLIP` (**MISSING** in Swing Go To!) | Authenticated | **MISSING** |
| `MENU-W7-023` | `Post-Dated Summary (Projected Balance)` | `/app/banking/post-dated-summary` (**MISSING** in Go To & overlay!) | `BANKING:POST_DATED` (**MISSING** in Swing Go To!) | Authenticated | **MISSING** |
| `MENU-W7-024` | `OCR Document Staging Queue` | `/app/banking/ocr-queue` (present) | `BANKING:OCR_STAGING` (**MISSING** in Swing Go To!) | Authenticated | **PASS (Web) / MISSING (Swing)** |
| `MENU-W7-025` | `Bank Reconciliation Summary (All Banks)` | `/app/banking/brs?view=summary` (**MISSING**) | `BANKING:BRS_SUMMARY` (**MISSING**) | Authenticated | **MISSING** |
| `MENU-W7-026` | `Connected Portals & Banking Vault (SUPER_ADMIN)` | `/app/admin/government-integrations` (**MISSING** in Go To & overlay `@switch`!) | `AUDIT:GOV_INTEGRATIONS` (**MISSING** in Swing Go To!) | **`principal.superAdmin === true` ONLY** | **MISSING** |

---

## 2. Master Wave 7 Keyboard Shortcut Matrix (`KEY-BNK-001`..`KEY-BNK-024`, `KEY-OCR-001`..`KEY-OCR-005`, `KEY-VAULT-001`..`KEY-VAULT-008`)

### 2.1 Banking & Auto BRS Shortcuts (`KEY-BNK-001`..`KEY-BNK-024`)

| Key ID | Action | Command ID | Reference Keycap | Active Scope & Input Guard | Web Binding (`ui/`) | Swing Binding (`desktop/`) | Collision & Safety Rule |
|---|---|---|---|---|---|---|---|
| `KEY-BNK-001` | Switch Bank Ledger | `report.switchLedger` | `F4` (Plain) | BRS / Cheque / Deposit / PDC (`!isEditableTextElement` or button) | **`F4`** | **`F4`** | Opens Bank Ledger picker (`Bank Accounts` / `Bank OD A/c`). |
| `KEY-BNK-002` | Refresh Banking View | `report.refresh` | `F5` (Plain) | All Banking Tabs (`preventDefault()` blocks browser reload) | **`F5`** | **`F5`** | Reloads active BRS / Cheque / Deposit / PDC / OCR dataset from `/api/v1`. |
| `KEY-BNK-003` | Change Date Period | `context.changePeriod` | `_Alt+F2_` | All Banking Tabs | **`Alt+F2`** | **`Alt+F2`** | Updates `fromDate .. toDate` and reloads register/BRS/slips/PDCs. |
| `KEY-BNK-004` | Configure BRS / Cheque Dimensions | `banking.brsConfigure` / `banking.chequePrintConfig` | `F12` (Plain) | Context-sensitive on `N -> B` (BRS F12 options) & `N -> C -> P` (Cheque Geometry) | **`F12`** | **`F12`** | Screen-scoped `F12` overrides generic shell F12 while Banking tab active. |
| `KEY-BNK-005` | Import Bank Statement | `banking.importStatement` | `_Alt+O_` | `N -> B` (Auto BRS tab; `SCREEN` scope) | **`Alt+O`** (or `Alt+Shift+I` alias) | **`Alt+O`** (on BRS) / **`Ctrl+Alt+O`** | Opens `banking.statementImport` modal directly without leaving BRS. |
| `KEY-BNK-006` | Run Auto-BRS Match | `banking.autoMatch` | `_Alt+M_` | `N -> B` (Auto BRS tab; `SCREEN` scope) | **`Alt+M`** (`SCREEN` overrides global `Alt+M` Share) & **`Ctrl+Alt+M`** | **`Alt+M`** (panel-scoped on `BANKING:BRS`) & **`Ctrl+Alt+M`** | **FIX DRIFT**: Swing previously bound only `ctrl alt M` while labeling `[Alt+M]` and jumping off other screens! Keep `Alt+M` strictly scoped to `BANKING:BRS` so Top Bar `M: Share` works everywhere else. |
| `KEY-BNK-007` | Accept Probable BRS Match | `banking.brsAcceptMatch` | `_Alt+A_` | BRS -> `Probable` bucket (`!isEditableTextElement`) | **`Alt+A`** | **`Alt+A`** | Confirms highlighted `SUGGESTED` match (`POST /banking/brs/matches/{id}/accept`). |
| `KEY-BNK-008` | Reject Probable BRS Match | `banking.brsRejectMatch` | `_Alt+R_` | BRS -> `Probable` bucket (`!isEditableTextElement`) | **`Alt+R`** | **`Alt+R`** | Rejects highlighted `SUGGESTED` match (`POST /banking/brs/matches/{id}/reject`). |
| `KEY-BNK-009` | Unmatch Confirmed BRS Pair | `banking.brsUnmatch` | `_Alt+U_` | BRS -> `Exact` / `Reconciled` bucket (`!isEditableTextElement`) | **`Alt+U`** | **`Alt+U`** | Unlinks match & clears `bankers_date` (`DELETE /banking/brs/matches/{id}`). |
| `KEY-BNK-010` | Select / Select All Bank Lines or Cheques | `register.toggleSelectRow` / `register.selectAllRows` | `Space` / `=Ctrl+Space=` | BRS Unmatched Bank Lines, Cheque Print Queue, Cheque Deposit Slip (`!isEditableTextElement`) | **`Space`** / **`Ctrl+Space`** | **`Space`** / **`Ctrl+Space`** | Multi-select rows for consolidated voucher creation or batch cheque/slip printing. |
| `KEY-BNK-011` | Create Single Voucher from Bank Line | `banking.brsCreateVoucher` | `_Alt+C_` / `Enter` | BRS -> `Unmatched in Bank` (1 line focused) | **`Alt+C`** / **`Enter`** | **`Alt+C`** / **`Enter`** | Opens `banking.brsCreateVoucher` pre-seeded with highlighted bank line & bill-wise support. |
| `KEY-BNK-012` | Create Consolidated Multi-Entry Voucher from Bank Lines | `banking.brsConsolidateVoucher` | `_Alt+V_` | BRS -> `Unmatched in Bank` (1..N lines selected via `Space`) | **`Alt+V`** | **`Alt+V`** | Opens `banking.brsCreateVoucher` merging all selected same-direction lines into 1 voucher with multi-party + bill-wise allocations. |
| `KEY-BNK-013` | Print BRS / Cheque / Deposit Slip / PDC PDF | `report.print` (`banking.brsPrintStatement`, `banking.chequePrint`, `banking.depositSlipPrint`, `banking.pdcPrint`) | `=Ctrl+P=` | All Banking Tabs (`preventDefault()` blocks browser print) | **`Ctrl+P`** | **`Ctrl+P`** (`Cmd+P` macOS) | Opens `report.output` / dispatches exact Wave 7 PDF slug (`brs` / `cheque-print` / `deposit-slip` / `post-dated-summary`). |
| `KEY-BNK-014` | Export Banking Statement PDF | `report.export` | `=Ctrl+E=` / `_Alt+E_` | All Banking Tabs | **`Ctrl+E`** / **`Alt+E`** | **`Ctrl+E`** / **`Alt+E`** | Downloads deterministic PDF bytes directly to file. |
| `KEY-BNK-015` | Create Cheque Book Range | `banking.chequeBookCreate` | `_Alt+N_` | Cheque Register (`!isEditableTextElement`) | **`Alt+N`** (screen-scoped) / **`Alt+Shift+N`** | **`Alt+Shift+N`** / **`Ctrl+Shift+B`** | Preserves global `Alt+N` Calculator when outside Cheque Register (or use `Alt+Shift+N` universally safe!). |
| `KEY-BNK-016` | Mark Cheque Cancelled | `banking.chequeMarkCancelled` | `_Alt+X_` | Cheque Register (`AVAILABLE` / `BLANK` leaf focused) | **`Alt+X`** | **`Alt+X`** | Opens `banking.chequeStatus` modal (`CANCELLED` + mandatory reason). |
| `KEY-BNK-017` | Mark Cheque Blank | `banking.chequeMarkBlank` | `_Alt+B_` | Cheque Register (`AVAILABLE` leaf focused) | **`Alt+B`** | **`Alt+B`** | Opens `banking.chequeStatus` modal (`BLANK` + mandatory reason). |
| `KEY-BNK-018` | Open Cheque Printing View | `banking.chequePrint` | `F6` (Plain) | Cheque Register (`N -> C`) | **`F6`** | **`F6`** | Toggles between Cheque Register (`7 buckets`) and Cheque Printing (`Pending Print` + A/c Payee layout). |
| `KEY-BNK-019` | Switch Cash vs Cheque Deposit Slip | `banking.depositSlipCash` / `banking.depositSlipCheque` | `F6` / `F7` (Plain) | Deposit Slips (`N -> D`) | **`F6`** (Cheque Slip) / **`F7`** (Cash Slip) | **`F6`** (Cheque Slip) / **`F7`** (Cash Slip) | Toggles Cheque Deposit Slip vs Cash Deposit Slip denomination view. |
| `KEY-BNK-020` | Open Cash Denomination Grid | `banking.depositSlipSaveDenom` | `Enter` / `=Ctrl+A=` | Deposit Slips -> Cash Slip row / Denomination Editor | **`Enter`** (open) / **`Ctrl+A`** (save) | **`Enter`** (open) / **`Ctrl+A`** (save) | Persists exact `2000..1` integer counts once `Variance == ₹ 0.00`. |
| `KEY-BNK-021` | Regularize / Convert PDC to Normal Posted Voucher | `banking.pdcRegularize` | `_Alt+R_` | Post-Dated Summary (`N -> P`, PDC row focused) | **`Alt+R`** | **`Alt+R`** | Opens `banking.pdcRegularize` confirmation modal with effective posting date. |
| `KEY-BNK-022` | Alter Highlighted PDC Voucher | `report.drillDown` | `Enter` (Plain) | Post-Dated Summary (`N -> P`, PDC row focused) | **`Enter`** | **`Enter`** | Opens PDC in Voucher Alteration preserving `is_post_dated = true`. |
| `KEY-BNK-023` | Cancel Highlighted PDC Voucher | `banking.pdcCancel` | `_Alt+X_` | Post-Dated Summary (`N -> P`, PDC row focused) | **`Alt+X`** | **`Alt+X`** | Cancels PDC (`POST /vouchers/{id}/cancel`), updating Projected Bank Balance. |
| `KEY-BNK-024` | Toggle BRS Detailed / Remarks View | `report.toggleDetailed` | `_Alt+F1_` | Auto BRS / Deposit Slips / Post-Dated Summary | **`Alt+F1`** | **`Alt+F1`** | Expands narration, favouring name, bank name, and bill/UTR details inline. |

### 2.2 OCR Document Staging Shortcuts (`KEY-OCR-001`..`KEY-OCR-005`)

| Key ID | Action | Command ID | Reference Keycap | Active Scope & Input Guard | Web Binding (`ui/`) | Swing Binding (`desktop/`) | Collision & Safety Rule |
|---|---|---|---|---|---|---|---|
| `KEY-OCR-001` | Stage New Document (Offline / Structured) | `banking.ocrStageDocument` | `_Alt+A_` / `_Alt+O_` | OCR Queue (`N -> O`, `!isEditableTextElement`) | **`Alt+A`** / **`Alt+O`** | **`Alt+A`** / **`Alt+O`** | Opens `banking.ocrStaging` modal (offline-first; zero unapproved egress). |
| `KEY-OCR-002` | Review & Edit Extracted OCR Fields | `banking.ocrEditFields` | `Enter` / `_Alt+E_` | OCR Queue (row focused) | **`Enter`** | **`Enter`** | Opens `banking.ocrReview` editor (supplier, GSTIN, line items, HSN, GST split, duplicate warning). |
| `KEY-OCR-003` | Save OCR Field Overrides | `banking.ocrEditFields` | `=Ctrl+A=` | Inside `banking.ocrReview` modal | **`Ctrl+A`** | **`Ctrl+A`** | Saves `PUT /banking/ocr-staging/documents/{docId}` with exact `BigDecimal` check. |
| `KEY-OCR-004` | Approve & Convert OCR -> Draft/Posted Voucher | `banking.ocrConvertVoucher` | `_Alt+V_` / `=Ctrl+Shift+A=` | OCR Queue or `banking.ocrReview` | **`Alt+V`** / **`Ctrl+Shift+A`** | **`Alt+V`** / **`Ctrl+Shift+A`** | Triggers conversion carrying `ocr_document_id` + `Idempotency-Key` + `DRAFT`/`POSTED` mode. |
| `KEY-OCR-005` | Reject / Archive OCR Document | `banking.ocrRejectDocument` | `_Alt+X_` | OCR Queue (pending/in-review row focused) | **`Alt+X`** | **`Alt+X`** | Opens `banking.ocrReject` modal requiring mandatory reason. |

### 2.3 `SUPER_ADMIN` Connected Portals & Connected Banking Vault Shortcuts (`KEY-VAULT-001`..`KEY-VAULT-008`)

| Key ID | Action | Command ID | Reference Keycap | Active Scope & Input Guard | Web Binding (`ui/`) | Swing Binding (`desktop/`) | Collision & Safety Rule |
|---|---|---|---|---|---|---|---|
| `KEY-VAULT-001` | Open `SUPER_ADMIN` Vault (`Alt+K -> G` / `Alt+Z -> G`) | `government.openVault` | `_Alt+K_ -> G` | Shell (ONLY when `principal.superAdmin === true`) | **`Alt+K -> G`** / **`Alt+Z -> G`** | **`Alt+K -> G`** / **`Alt+Z -> G`** | Completely hidden & inert for non-`SUPER_ADMIN`. |
| `KEY-VAULT-002` | New Integration Profile Draft | `government.createProfile` | `_Alt+A_` | Vault (`PROFILES` tab, `!isEditableTextElement`) | **`Alt+A`** | **`Alt+A`** | Opens `government.profileEditor` (`[S/s]` Save Draft, `[C/c]` Cancel); requires Step-Up. |
| `KEY-VAULT-003` | Stage / Rotate Write-Only Tink Credentials | `government.stageCredentials` / `government.rotateCredentials` | `_Alt+S_` / `_Alt+R_` | Vault (selected profile, `!isEditableTextElement`) | **`Alt+S`** (Stage) / **`Alt+R`** (Rotate) | **`Alt+S`** (Stage) / **`Alt+R`** (Rotate) | Opens/focuses write-only slots & triggers `government.stepUp` modal; never bypasses step-up! |
| `KEY-VAULT-004` | Run Safe `202` Async Connection Probe | `government.validateConnection` | `_Alt+V_` | Vault (selected profile with staged credentials) | **`Alt+V`** | **`Alt+V`** | Prompts Step-Up (`VALIDATE`), dispatches `POST .../validations` -> `202` + status poll. |
| `KEY-VAULT-005` | Activate Validated Profile | `government.activateProfile` | `=Ctrl+Shift+A=` | Vault (selected `VALIDATED` profile) | **`Ctrl+Shift+A`** | **`Ctrl+Shift+A`** | Prompts Step-Up (`ACTIVATE`); never bypasses fresh 5-minute proof or `If-Match`. |
| `KEY-VAULT-006` | Disable / Revoke Profile | `government.disable` | `_Alt+X_` | Vault (selected non-disabled profile) | **`Alt+X`** | **`Alt+X`** | Opens `government.disableConfirm` (`[D/d]` Disable, `[C/c]` Cancel) -> Step-Up (`DISABLE`). |
| `KEY-VAULT-007` | Switch Profiles vs GOV-D01..39 Inventory Tab | `report.changeView` | `F6` / `F7` | Vault | **`F6`** (Profiles) / **`F7`** (Inventory) | **`F6`** (Profiles) / **`F7`** (Inventory) | Switches between Vault Profiles & 44-row GOV-D01..39 + Connected Banking Inventory. |
| `KEY-VAULT-008` | Connected Banking: Pull Statement / Stage Payout | `government.pullBankStatement` / `government.stagePayoutInstruction` | `F8` / `F9` | Vault (selected active `CONNECTED_BANKING` profile mapped to Bank Ledger) | **`F8`** (Pull Stmt) / **`F9`** (Stage Payout) | **`F8`** (Pull Stmt) / **`F9`** (Stage Payout) | Air-gap-safe: sandbox simulation or `503 MC-CONNECTOR-DISABLED` on production air-gap. |

---

## 3. Deterministic 6-Layer `Escape` Unwind & `KEY-001` / `KEY-002` Modal Action-Letter Contracts

All Wave 7 modals across Web (`ShortcutCommandRegistry.openModalContext`) and Swing (`MoneyCraftDesktopFrame.openModal`) MUST participate in the deterministic 6-layer `Esc` stack (1 layer per keypress) and enforce `KEY-001`/`KEY-002` case-insensitive action-letter pairs (suppressed inside text inputs, `<select>`, `JTextComponent`, `JPasswordField`, IME composition, and unframed barcode bursts):

1. **Layer 1**: Active Contextual Help Tooltip / Panel (`HELP-110-018..022`).
2. **Layer 2**: Open Combobox / Dropdown / Top Omni-Bar menu (`Bank Ledger` select, `Format` select, `Provider` select, `Alt+K/Z/O/P`).
3. **Layer 3**: Topmost Wave 7 Actionable Modal (restores focus to originating row/button; on `government.stepUp` and `government.credentialStage`, closing MUST immediately wipe transient password / secret buffers in memory!).
4. **Layer 4**: Active `Alt+G` (`Go To`) stacked overlay frame (pops 1 frame in `< 16 ms`).
5. **Layer 5**: Gateway `N` (`BaNking`) Level 3 -> Level 2 -> Level 1 breadcrumb.
6. **Layer 6**: Unsaved edit guard (`editor.dirty`: `Save draft [S] | Discard [D] | Stay [T]`).

### Canonical Wave 7 Modal `contextId` & Action-Letter Pairs

| Modal `contextId` | Declared Visible Actions & `[X/x]` Pairs | Initial Focus & `Esc` Rule |
|---|---|---|
| `banking.statementImport` | `Import [S/s]` (`banking.importStatement`), `Cancel [C/c]` (`editor.close`) | Format/File input; `Esc` = Cancel. |
| `banking.brsConfigure` | `Apply [A/a]` (`banking.brsConfigure`), `Cancel [C/c]` (`editor.close`) | `Include Reconciled` toggle; `Esc` = Cancel. |
| `banking.brsCreateVoucher` | `Post Voucher [S/s]` (`banking.brsCreateVoucher`), `Cancel [C/c]` (`editor.close`) | Counterparty Ledger input; `Esc` = Cancel (`Ctrl+A` submits when balanced). |
| `banking.chequeBookCreate` | `Save Book [S/s]` (`banking.chequeBookCreate`), `Cancel [C/c]` (`editor.close`) | Bank Ledger dropdown; `Esc` = Cancel. |
| `banking.chequeStatus` | `Confirm [S/s]` (`banking.chequeMarkCancelled` / `banking.chequeMarkBlank`), `Cancel [C/c]` (`editor.close`) | Mandatory Reason input; `Esc` = Cancel. |
| `banking.chequePrintConfig` | `Save Dimensions [S/s]` (`banking.chequePrintConfig`), `Print Preview [P/p]` (`banking.chequePrint`), `Cancel [C/c]` (`editor.close`) | Template preset dropdown; `Esc` = Cancel. |
| `banking.pdcRegularize` | `Regularize [R/r]` (`banking.pdcRegularize`), `Cancel [C/c]` (`editor.close`) | Effective Posting Date input (safe default Cancel on accidental click); `Esc` = Cancel. |
| `banking.ocrStaging` | `Stage [S/s]` (`banking.ocrStageDocument`), `Cancel [C/c]` (`editor.close`) | File/Supplier input; `Esc` = Cancel. |
| `banking.ocrReview` | `Save Overrides [S/s]` (`banking.ocrEditFields`), `Convert [V/v]` (`banking.ocrConvertVoucher`), `Close [C/c]` (`editor.close`) | Supplier Name input; `Esc` = Close. |
| `banking.ocrReject` | `Reject [R/r]` (`banking.ocrRejectDocument`), `Cancel [C/c]` (`editor.close`) | Reason input; `Esc` = Cancel. |
| `government.profileEditor` *(existing)* | `Save draft [S/s]` (`government.saveDraft`), `Cancel [C/c]` (`editor.close`) | Profile Name input; `Esc` = Cancel. |
| `government.stepUp` *(existing)* | `Verify & Continue [V/v]` (`stepUp.verify`), `Cancel [C/c]` (`editor.close`) | Password input (`char[]`/string wiped on submit OR `Esc`!). |
| `government.disableConfirm` *(existing)* | `Disable [D/d]` (`government.disable`), `Cancel [C/c]` (`editor.close`) | Reason Code select; `Esc` = Cancel. |
| `government.credentialStage` | `Stage / Rotate [S/s]` (`government.stageCredentials`), `Clear [L/l]` (`report.clearFilters`), `Cancel [C/c]` (`editor.close`) | First secret slot input (wiped on `Esc`!). |
| `government.bankLedgerLink` | `Link Ledger [S/s]` (`government.linkBankLedger`), `Cancel [C/c]` (`editor.close`) | Company Bank Ledger dropdown; `Esc` = Cancel. |

---

## 4. `UiPreferencesService` Closed Keyboard Registry Synchronization Checklist (`W7-SRV-011`)

Audited directly against `server/src/main/java/com/raster/moneycraft/foundation/preferences/UiPreferencesService.java:87-383`. Every new Wave 7 `contextId` and `commandId` MUST be registered in `UiPreferencesService`, Web `shortcut-command.registry.ts`, and Swing `DesktopCommandRegistry.java` so `PATCH /api/v1/me/ui-preferences` (`schemaVersion: 2`) admits user keyboard overrides without `400 MC-PREFERENCES-SCHEMA-INVALID`:

### 4.1 `ADMITTED_KEYBOARD_CONTEXTS` Audit
- **Already Admitted (`UiPreferencesService.java:126-128`)**: `government.disableConfirm`, `government.stepUp`, `government.profileEditor`.
- **17 New Wave 7 Contexts Required**:
  - `banking.brs`, `banking.statementImport`, `banking.brsConfigure`, `banking.brsCreateVoucher`, `banking.chequeRegister`, `banking.chequeBookCreate`, `banking.chequeStatus`, `banking.chequePrintConfig`, `banking.depositSlip`, `banking.postDated`, `banking.pdcRegularize`, `banking.ocrStaging`, `banking.ocrReview`, `banking.ocrReject`, `government.vault`, `government.credentialStage`, `government.bankLedgerLink`.

### 4.2 `ADMITTED_KEYBOARD_COMMANDS` Audit
- **Already Admitted (`UiPreferencesService.java:332-335`)**: `banking.autoMatch`, `government.disable`, `government.saveDraft`, `stepUp.verify`.
- **33 New Wave 7 Commands Required**:
  - Banking/BRS (8): `banking.importStatement`, `banking.brsConfigure`, `banking.brsAcceptMatch`, `banking.brsRejectMatch`, `banking.brsUnmatch`, `banking.brsCreateVoucher`, `banking.brsConsolidateVoucher`, `banking.brsPrintStatement`.
  - Cheque Register & Print (5): `banking.chequeBookCreate`, `banking.chequeMarkCancelled`, `banking.chequeMarkBlank`, `banking.chequePrint`, `banking.chequePrintConfig`.
  - Deposit Slips (4): `banking.depositSlipCash`, `banking.depositSlipCheque`, `banking.depositSlipSaveDenom`, `banking.depositSlipPrint`.
  - Post-Dated Summary (3): `banking.pdcRegularize`, `banking.pdcCancel`, `banking.pdcPrint`.
  - OCR Staging (4): `banking.ocrStageDocument`, `banking.ocrEditFields`, `banking.ocrConvertVoucher`, `banking.ocrRejectDocument`.
  - `SUPER_ADMIN` Vault & Connected Banking (9): `government.openVault`, `government.createProfile`, `government.stageCredentials`, `government.rotateCredentials`, `government.validateConnection`, `government.activateProfile`, `government.linkBankLedger`, `government.pullBankStatement`, `government.stagePayoutInstruction`.
