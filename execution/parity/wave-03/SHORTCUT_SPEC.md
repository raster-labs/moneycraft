# MoneyCraft 1.0.0 / 1.1.0 — Wave 3 Clean-Room Menu & Keyboard Shortcut Specification (`SHORTCUT_SPEC.md`)

> **Wave**: Wave 3 — 24-Voucher Engine, Entry Modes, Conditional Sub-Allocations, Approval Queue & Day Book / Registers (`KEY-VCH-*`, `MENU-VCH-*`)
> **Authoritative Precedence**: [59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md](file:///Users/pushparaj/projects/Money_Craft/argon_workspace/59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md) (`DOC-59`) + [brand-and-keyboard-matrix.md](file:///Users/pushparaj/projects/Money_Craft/.agents/plugins/moneycraft-erp/skills/moneycraft-stack-and-ux-standards/references/brand-and-keyboard-matrix.md)
> **Visual Underline Standard (`DOC-59 §1.1`)**:
> - Plain Key (e.g., `F8`, `K`): no underline
> - Single Underline `_X_`: `Alt + X` (e.g., `_T_` = `Alt+T`, `_Q_` = `Alt+Q`)
> - Double Underline `=X=`: `Ctrl + X` (e.g., `=H=` = `Ctrl+H`, `=L=` = `Ctrl+L`)
> - Bracketed `[X]`: Modal Action Letter (strictly suppressed while a text/numeric input is focused; active on non-input focus or via `Alt+X`).

---

## 1. Wave 3 Menu & Entry-Point Contracts (`MENU-VCH-*`)

| Menu ID | Menu Path / Hotkey | Target Surface | Web Route / Trigger | Swing Route / Trigger | Parity Rule |
|---|---|---|---|---|---|
| `MENU-VCH-001` | Gateway -> `V` | Voucher Entry Canvas | `/vouchers/new` (`VoucherGridComponent`) | `VIEW_VOUCHER_ENTRY` (`MoneyCraftDesktopFrame`) | Hydrates live `/voucher-types`, previews next voucher number, focuses Date/Account/Party per default mode. |
| `MENU-VCH-002` | Gateway -> `K` | Day Book | `/day-book` (`DayBookComponent`) | `VIEW_DAY_BOOK` (`MoneyCraftDesktopFrame`) | Loads live `GET /vouchers` sorted `(voucher_date ASC, voucher_type ASC, voucher_number ASC)` for active date/period. |
| `MENU-VCH-003` | `F10` (in Voucher Entry / Right Rail) | Other Vouchers Picker (All 24 + Custom) | `VoucherGridComponent` `F10` searchable modal | `MoneyCraftDesktopFrame` `F10` searchable modal | Lists all 24 predefined types + custom types grouped by category with `Show Inactive` toggle; `Enter` switches type. |
| `MENU-VCH-004` | Gateway -> `D -> X -> A` or `Alt+G -> Approval Queue` | Voucher Approval Queue (`FOUR_EYES` / Drafts) | `/vouchers/approval-queue` (`ApprovalQueueComponent`) | `VIEW_REPORTS_EXPLORER` (`EXCEPTION:APPROVAL_QUEUE`) | Lists individual `DRAFT` (Pending Approval / Single-Step) and `APPROVED` (Ready to Post) vouchers with SoD gating, Approve, Approve & Post, Reject, Post. |
| `MENU-VCH-005` | Gateway -> `D -> A -> [S/P/J/C/Y/R/D/E]` | Account Books / Voucher Registers (Sales, Purchase, Journal, Contra, Payment, Receipt, Debit Note, Credit Note Registers) | `/reports/registers/*` + `/day-book?voucherTypeId=...` | `VIEW_REPORTS_EXPLORER` (`BOOK:*_REGISTER`) | Renders monthly summary -> individual drillable voucher rows (`Enter` alters voucher; NEVER 1 summary row). |
| `MENU-VCH-006` | Gateway -> `D -> X -> [O/C/M/R/P]` | Exception Voucher Registers (Optional, Cancelled, Memorandum, Reversing Journal, Post-Dated Summary) | `/reports/exceptions/*` | `VIEW_REPORTS_EXPLORER` (`EXCEPTION:*`) | Lists individual matching vouchers; `Enter` drills into Voucher Entry; `Ctrl+L`/`Alt+T` regularizes where applicable. |

---

## 2. Master Keyboard Shortcut Matrix (`KEY-VCH-001` – `KEY-VCH-044`)

### 2A. Voucher Type Switching (`KEY-VCH-001` – `KEY-VCH-017`)

| Key ID | Command ID | Action | TallyPrime 7.2 Ref | Visual Spec | Web Primary / Fallback | Swing Primary / Fallback | Scope | Input Guard & Notes |
|---|---|---|---|---|---|---|---|---|
| `KEY-VCH-001` | `voucher.contra` | Contra Voucher | `F4` | `F4` | `F4` | `F4` | `VOUCHER_ENTRY` *(Right Rail)* | `preventDefault()`; prompts `editor.dirty` if unsaved; resets mode to `SINGLE_ENTRY`. *(In Day Book, `F4` filters by Voucher Type!)* |
| `KEY-VCH-002` | `voucher.payment` | Payment Voucher | `F5` | `F5` | `F5` | `F5` | `VOUCHER_ENTRY` | `preventDefault()` (blocks browser refresh!); resets mode to `SINGLE_ENTRY`. |
| `KEY-VCH-003` | `voucher.receipt` | Receipt Voucher | `F6` | `F6` | `F6` | `F6` | `VOUCHER_ENTRY` | `preventDefault()`; resets mode to `SINGLE_ENTRY`. |
| `KEY-VCH-004` | `voucher.journal` | Journal Voucher | `F7` | `F7` | `F7` | `F7` | `VOUCHER_ENTRY` | `preventDefault()`; sets mode to `DOUBLE_ENTRY` (`AS_VOUCHER`). |
| `KEY-VCH-005` | `voucher.sales` | Sales Voucher | `F8` | `F8` | `F8` | `F8` | `VOUCHER_ENTRY` | `preventDefault()`; defaults to `ITEM_INVOICE`. |
| `KEY-VCH-006` | `voucher.purchase` | Purchase Voucher | `F9` | `F9` | `F9` | `F9` | `VOUCHER_ENTRY` | `preventDefault()`; defaults to `ITEM_INVOICE`. |
| `KEY-VCH-007` | `voucher.other` | Other Vouchers Picker (All 24 + Custom) | `F10` | `F10` | `F10` | `F10` | `VOUCHER_ENTRY` | Opens searchable modal with all 24 predefined + custom voucher types (NEVER hardcodes `"Memorandum"`). |
| `KEY-VCH-008` | `voucher.debitNote` | Debit Note | `Alt+F5` | `_F5_` | `Alt+F5` | `Alt+F5` | `VOUCHER_ENTRY` | `OUTWARD` stock (Purchase Return); Party `DR`, Rev+Tax `CR`; defaults `ITEM_INVOICE`. |
| `KEY-VCH-009` | `voucher.creditNote` | Credit Note | `Alt+F6` | `_F6_` | `Alt+F6` | `Alt+F6` | `VOUCHER_ENTRY` | `INWARD` stock (Sales Return); Rev+Tax `DR`, Party `CR`; defaults `ITEM_INVOICE`. |
| `KEY-VCH-010` | `voucher.stockJournal` | Stock / Manufacturing Journal | `Alt+F7` | `_F7_` | `Alt+F7` | `Alt+F7` | `VOUCHER_ENTRY` | Defaults `STOCK_JOURNAL`; `Ctrl+H` switches to `MANUFACTURING_JOURNAL`. |
| `KEY-VCH-011` | `voucher.deliveryNote` | Delivery Note | `Alt+F8` | `_F8_` | `Alt+F8` | `Alt+F8` | `VOUCHER_ENTRY` | `OUTWARD` tracking; `posting_nature = 'NORMAL'`. |
| `KEY-VCH-012` | `voucher.receiptNote` | Receipt Note | `Alt+F9` | `_F9_` | `Alt+F9` | `Alt+F9` | `VOUCHER_ENTRY` | `INWARD` tracking; `posting_nature = 'NORMAL'`. |
| `KEY-VCH-013` | `voucher.rejectionsOut` | Rejections Out | `Ctrl+F5` | `=F5=` | `Ctrl+F5` / `Alt+Shift+5` | `Ctrl+F5` | `VOUCHER_ENTRY` | **No collision with `Alt+F6`!** `OUTWARD` stock rejection. |
| `KEY-VCH-014` | `voucher.rejectionsIn` | Rejections In | `Ctrl+F6` | `=F6=` | `Ctrl+F6` / `Alt+Shift+6` | `Ctrl+F6` | `VOUCHER_ENTRY` | `INWARD` stock rejection. |
| `KEY-VCH-015` | `voucher.physicalStock` | Physical Stock Verification | `Ctrl+F7` | `=F7=` | `Ctrl+F7` / `Alt+Shift+7` | `Ctrl+F7` | `VOUCHER_ENTRY` | Physical stock count variance. |
| `KEY-VCH-016` | `voucher.salesOrder` | Sales Order | `Ctrl+F8` | `=F8=` | `Ctrl+F8` / `Alt+Shift+8` | `Ctrl+F8` | `VOUCHER_ENTRY` | `posting_nature = 'NORMAL'` (writes `mc_order_line_fulfillment`). |
| `KEY-VCH-017` | `voucher.purchaseOrder` | Purchase Order | `Ctrl+F9` | `=F9=` | `Ctrl+F9` / `Alt+Shift+9` | `Ctrl+F9` | `VOUCHER_ENTRY` | `posting_nature = 'NORMAL'`; **NO duplicate `Ctrl+F9` on `Memorandum`** (`Memorandum` accessed via `F10`). |

### 2B. Voucher Entry Modes, Grid Productivity & Lifecycle Actions (`KEY-VCH-018` – `KEY-VCH-033`)

| Key ID | Command ID | Action | TallyPrime 7.2 Ref | Visual Spec | Web Primary / Fallback | Swing Primary / Fallback | Scope | Input Guard, Collision & Behavior |
|---|---|---|---|---|---|---|---|---|
| `KEY-VCH-018` | `voucher.changeMode` | Change Entry Mode (`Single`/`Double`, `Item`/`Accounting`/`As Voucher`, `Stock`/`Mfg`) | `Ctrl+H` | `=H=` | `Ctrl+H` / `Alt+H` *(Browser History collision!)* | `Ctrl+H` / `Alt+H` | `VOUCHER_ENTRY` | Opens Mode Picker / cycles ONLY modes valid for active voucher type & re-renders actual canvas. |
| `KEY-VCH-019` | `voucher.toggleOptional` | Toggle Optional (`NORMAL` ↔ `OPTIONAL`) | `Ctrl+L` | `=L=` | `Ctrl+L` / `Alt+L` *(Address bar fallback)* | `Ctrl+L` / `Alt+L` | `VOUCHER_ENTRY` | Displays prominent `OPTIONAL` badge; `₹ 0.00` GL/TB/GSTR impact. |
| `KEY-VCH-020` | `voucher.togglePostDated` | Toggle Post-Dated (`isPostDated`) | `Ctrl+T` | `_T_` (Web) / `=T=` (Swing) | **`Alt+T`** *(Browser New Tab `Ctrl+T` non-overridable!)* | `Ctrl+T` / `Alt+T` | `VOUCHER_ENTRY` | Web MUST display single underline `_T_` (`Alt+T`), NEVER `=T=` (`Ctrl+T`); persists `is_post_dated` on server. |
| `KEY-VCH-021` | `voucher.moreDetails` | More Details / GST Tax Analysis | `Ctrl+I` | `=I=` | `Ctrl+I` / `Alt+I` *(in Voucher)* | `Ctrl+I` | `VOUCHER_ENTRY` | Posts full `UpsertVoucherRequest` to `/gst/compute-preview` & opens Tax Analysis modal (Web & Swing). |
| `KEY-VCH-022` | `voucher.autofill` | Autofill (GST Tax / Statutory / Payroll) | `Ctrl+F` | `=Alt+F=` | **`Ctrl+Alt+F`** *(Browser Find `Ctrl+F` reserved for SmartFind!)* | `Ctrl+Alt+F` *(+ `Ctrl+F` in Voucher)* | `VOUCHER_ENTRY` | Invokes live `/gst/compute-preview` (or TDS/Payroll autofill) and applies suggested lines cleanly. |
| `KEY-VCH-023` | `voucher.repeatNarration` | Repeat Previous Narration | `Ctrl+R` / `Alt+R` | `=R=` | `Ctrl+R` / **`Alt+R`** *(in Narration; `Ctrl+R` blocked by Browser Reload fallback)* | `Ctrl+R` / `Alt+R` | `VOUCHER_ENTRY` | Calls `GET /vouchers/last-narration?voucherCategory={CANONICAL_ENUM}` (e.g. `DEBIT_NOTE`, never display string). |
| `KEY-VCH-024` | `voucher.deleteRow` | Delete Focused Grid Row | `Ctrl+D` | `=D=` | `Ctrl+D` *(preventDefault blocks bookmark)* | `Ctrl+D` | `VOUCHER_ENTRY`, `SUB_MODAL` | Deletes the **currently focused row** across Accounting, Item Invoice, Additional/Tax, or Sub-Allocation grids. |
| `KEY-VCH-025` | `voucher.prev` / `voucher.next` | Previous / Next Saved Voucher | `PageUp` / `PageDown` | `PgUp` / `PgDn` | `PageUp` / `PageDown` *(suppressed inside open dropdowns/popovers)* | `PageUp` / `PageDown` | `VOUCHER_ENTRY` | **MUST trigger `editor.dirty` guard** before navigating if dirty; calls `GET /vouchers/adjacent` and hydrates entire voucher. |
| `KEY-VCH-026` | `voucher.accept` (`screen.accept`) | Flush Edits & Accept / Post Voucher | `Ctrl+A` | `=A=` | `Ctrl+A` *(NO `Ctrl+Enter` collision with `inline.alterMaster`!)* | `Ctrl+A` | `VOUCHER_ENTRY`, `SUB_MODAL`, `APPROVAL_QUEUE` | Flushes active editor/AmountCell; opens `journal.postConfirm` (default focus `Return [R]`) or accepts active sub-modal; in Approval Queue opens Approve modal. |
| `KEY-VCH-027` | `journal.saveDraft` | Save Voucher as Draft | `Ctrl+S` | `=S=` | `Ctrl+S` *(preventDefault blocks browser save)* | `Ctrl+S` | `VOUCHER_ENTRY` | Calls `POST /vouchers` (new) or `PUT /vouchers/{id}` (alter) with `action = 'SAVE_DRAFT'`, `Idempotency-Key`, and `If-Match`. |
| `KEY-VCH-028` | `voucher.delete` | Delete Voucher | `Alt+D` | `_D_` | `Alt+D` | `Alt+D` | `VOUCHER_ENTRY`, `DAY_BOOK` | Opens confirmation modal -> executes real `DELETE /vouchers/{id}` (`If-Match` + `Idempotency-Key`); `409` on MCA-locked `POSTED` guides to `Alt+X`. |
| `KEY-VCH-029` | `voucher.cancel` | Cancel Voucher | `Alt+X` | `_X_` | `Alt+X` | `Alt+X` | `VOUCHER_ENTRY`, `DAY_BOOK` | Opens confirmation modal -> executes `POST /vouchers/{id}/cancel` (`If-Match` + `Idempotency-Key`); retains number, zeroes GL/stock, logs Edit Log. |
| `KEY-VCH-030` | `audit.editLog` | Open MCA Edit Log Viewer | `Alt+Q` / `Ctrl+O` | `_Q_` | `Alt+Q` / `Ctrl+O` | `Alt+Q` / **`Ctrl+O`** | `VOUCHER_ENTRY`, `DAY_BOOK`, `APPROVAL_QUEUE` | Opens Edit Log for active/highlighted voucher (`GET /edit-log/VOUCHER/{id}/versions`) defaulting to `Show Altered Values Only`. |
| `KEY-VCH-031` | `voucher.unusedNumbers` | View / Reuse Unused Voucher Numbers | `Ctrl+Alt+U` | `=U=` | `Ctrl+Alt+U` | `Ctrl+Alt+U` | `VOUCHER_ENTRY` | Calls `GET /vouchers/unused-numbers` and renders formatted number list (never `"[object Object]"`). |
| `KEY-VCH-032` | `inline.createMaster` / `inline.calc` | Inline Master Create (`Alt+C`) OR Inline Exact Calculator (`=` / `Alt+C` inside Amount/Qty/Rate) | `Alt+C` / `=` | `_C_` | `Alt+C` (in combobox -> Create Master; in `AmountCell` -> Calculator) / `=` | `Alt+C` / `=` | `VOUCHER_ENTRY`, `SUB_MODAL` | Context-dispatched: Master combobox opens Secondary Create Modal; Numeric `AmountCell` evaluates exact `BigDecimal`/`ExactDecimal` math. |
| `KEY-VCH-033` | `inline.alterMaster` | Inline Alter Selected Master | `Ctrl+Enter` | `=Enter=` | `Ctrl+Enter` *(exclusive — NEVER stolen by `screen.accept`!)* | `Ctrl+Enter` | `VOUCHER_ENTRY` *(Master Combobox)* | Hydrates selected Ledger / Stock Item / Godown / Cost Centre, alters via `PUT`, updates display label & recalculates GST. |
| `KEY-VCH-034` | `shell.calculator` | Open Commercial Calculator Drawer | `Ctrl+N` | `_N_` (Web) / `=N=` (Swing) | **`Alt+N`** / `Ctrl+Alt+N` *(Browser New Window `Ctrl+N` non-overridable!)* | `Ctrl+N` / **`Alt+N`** / `Ctrl+Alt+N` | `GLOBAL` | Both Web and Swing support `Alt+N` per `DOC-59 §1.3`. |

### 2C. Day Book (`K`), Voucher Registers & Approval Queue (`KEY-VCH-035` – `KEY-VCH-044`)

| Key ID | Command ID | Action | TallyPrime 7.2 Ref | Visual Spec | Web Primary / Fallback | Swing Primary / Fallback | Scope | Behavior & Guard |
|---|---|---|---|---|---|---|---|---|
| `KEY-VCH-035` | `daybook.alter` | Open Highlighted Voucher for Alter / Inspection | `Enter` | `Enter` | `Enter` | `Enter` | `DAY_BOOK`, `REGISTER`, `APPROVAL_QUEUE` | Opens highlighted row's `voucherId` in `VoucherEntry` hydrated via `GET /vouchers/{id}` (retaining Day Book return stack). |
| `KEY-VCH-036` | `daybook.add` | Add Voucher at Highlighted Date & Type | `Alt+A` | `_A_` | `Alt+A` | `Alt+A` | `DAY_BOOK`, `REGISTER` | Navigates to blank Voucher Entry pre-seeded with highlighted row's `voucherDate` and `voucherTypeId`. |
| `KEY-VCH-037` | `daybook.duplicate` | Duplicate Highlighted Voucher to Next Number | `Alt+2` | `_2_` | `Alt+2` | `Alt+2` | `DAY_BOOK`, `REGISTER` | Fetches highlighted `GET /vouchers/{id}`, clones full payload (lines, inventory, sub-allocations, GST) into new unsaved draft at next voucher number. |
| `KEY-VCH-038` | `daybook.insert` | Insert Voucher Before Highlighted Row | `Alt+I` | `_I_` | `Alt+I` | `Alt+I` | `DAY_BOOK`, `REGISTER` | Navigates to blank Voucher Entry pre-seeded with highlighted row's `voucherDate`, `voucherTypeId`, and `insertBeforeVoucherId` banner/slot. |
| `KEY-VCH-039` | `grid.selectRow` / `grid.selectAll` | Select / Toggle Highlighted Row & Select All | `Space` / `Ctrl+Space` | `Space` | `Space` / `Ctrl+Space` | `Space` / `Ctrl+Space` | `DAY_BOOK`, `REGISTER`, `APPROVAL_QUEUE` | Toggles visible checkbox/highlight on focused row (NEVER hardcoded row `0`!); `Ctrl+Space` toggles all visible rows. |
| `KEY-VCH-040` | `grid.removeLine` / `grid.restoreLine` / `grid.restoreAll` | Hide Focused/Selected Row(s) & Restore Hidden Row(s) | `Alt+R` / `Alt+U` / `Ctrl+U` | `_R_` / `_U_` / `=U=` | `Alt+R` / `Alt+U` / `Ctrl+U` *(preventDefault blocks view-source)* | `Alt+R` / `Alt+U` / `Ctrl+U` | `DAY_BOOK`, `REGISTER` | Pure view filter (zero DB mutation); `Alt+R` hides all `selectedRowIds` (or focused row if none selected) and recalculates visible footer totals; `Alt+U` LIFO restore; `Ctrl+U` restore all. |
| `KEY-VCH-041` | `report.toggleDetail` | Detailed / Condensed Toggle | `Alt+F1` / `Alt+F5` | `_F1_` | `Alt+F1` / `Alt+F5` | `Alt+F1` / `Alt+F5` | `DAY_BOOK`, `REGISTER` | Toggles `lineBreakups` + `narration` expansion across all rows. |
| `KEY-VCH-042` | `report.explodeRow` | Explode / Collapse Single Highlighted Row | `Shift+Enter` | `Shift+Enter` | `Shift+Enter` | `Shift+Enter` | `DAY_BOOK`, `REGISTER` | Toggles inline `lineBreakups` + `narration` for **ONLY the highlighted row** (does NOT flip global `detailedMode`). |
| `KEY-VCH-043` | `daybook.filterType` / `report.basisOfValues` / `voucher.changeDate` / `report.changePeriod` | Filter Voucher Type / Basis of Values / Change Date / Period | `F4` / `Ctrl+B` / `F2` / `Alt+F2` | `F4` / `=B=` / `F2` / `_F2_` | `F4` / `Ctrl+B` / `F2` / `Alt+F2` | `F4` / `Ctrl+B` / `F2` / `Alt+F2` | `DAY_BOOK`, `REGISTER` | Re-queries server `GET /vouchers` with `voucherTypeId`, `includeOptional`, `includeCancelled`, `fromDate`, `toDate`. |
| `KEY-VCH-044` | `approval.reject` / `approval.post` | Reject / Post Highlighted Voucher in Approval Queue | `Alt+R` *(Reject)* / `Alt+P` *(Post)* | `_R_` / `_P_` | `Alt+R` / `Alt+P` *(in `APPROVAL_QUEUE`)* | `Alt+R` / `Alt+P` *(in `APPROVAL_QUEUE`)* | `APPROVAL_QUEUE` | `Alt+R` opens mandatory-reason Reject modal (`POST /vouchers/{id}/reject`, blocked if Maker==CurrentUser); `Alt+P` posts `APPROVED` or `SINGLE_STEP` `DRAFT` voucher. |

---

## 3. Escape Stack Layers & Modal Action Letter Contracts (`KEY-001` / `KEY-002` / `DOC-59 §4`)

1. **6-Level `Escape` Precedence (Strictly LIFO — One Layer Per Keypress)**:
   - **Layer 1**: Close open inline combobox dropdown, `AmountCell` calculator preview, or active Sub-Allocation Popover (`Bill-Wise`, `Godown/Batch`, `Cost Centre`, `Bank Allocations`).
   - **Layer 2**: Close top modal (`F10` Other Vouchers, `Ctrl+I` Tax Analysis, `Ctrl+H` Mode Picker, `Alt+Q` Edit Log, `journal.postConfirm`, `journal.approveConfirm`, `journal.rejectConfirm`, `editor.dirty`).
   - **Layer 3**: Close `Alt+G` Go To / `Alt+F` SmartFind overlay.
   - **Layer 4**: Trigger `editor.dirty` confirmation if Voucher Entry has unsaved edits (`[S] Save Draft / [D] Discard / [C] Cancel`, default focus `Cancel [C]`).
   - **Layer 5**: Pop `Alt+G` view stack / return to Day Book or Gateway.
   - **Layer 6**: Quit Confirmation on Gateway (`[N] No` default focus).
2. **Safe Default Focus on Destructive / Finalization Modals (`DOC-59 §4`)**:
   - `journal.postConfirm`: Actions `[P] Post` / `[S] Save Draft` / `[R] Return` — **initial focus MUST land on safe `Return [R]`** (NEVER pre-focused on `Post`).
   - `voucher.cancelConfirm` (`Alt+X`) & `voucher.deleteConfirm` (`Alt+D`): **initial focus MUST land on safe `Cancel / No [N]`**.
   - `journal.approveConfirm` & `journal.rejectConfirm`: Modal Action Letters suppressed while Remarks/Reason `<textarea>`/`JTextArea` has focus; `Ctrl+A` submits safely when valid.
