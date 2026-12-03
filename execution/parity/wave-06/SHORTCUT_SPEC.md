# Wave 6 — Statutory Compliance (GST / IMS / e-Invoice / TDS / TCS) & MCA Edit Log / `MC-AUDIT-2`: Clean-Room Menu & Keyboard Shortcut Specification

> **Clean-Room & Browser Safety Governance**: Derived strictly from authorized documentation (`59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md`, `04_statutory_gst_and_audit/*.md`, `moneycraft-stack-and-ux-standards`, `moneycraft-gst-statutory-rules`) and audited against actual Web (`ui/`) and Swing (`desktop/`) implementations. Respects the Browser Shortcut Collision Matrix (`Ctrl+W`, `Ctrl+T`, `Ctrl+N`, `Ctrl+P`, `Alt+P`, `F5` safe guards) and deterministic 6-layer `Esc` unwind.

---

## 1. 3-Level Gateway, Top Omni-Bar & `Alt+G` Go To Menu Contracts (`MENU-STAT-001`..`MENU-STAT-038`)

### 1.1 Top Omni-Bar Statutory, Exchange, Export & Audit Menus

| Menu ID | Top Bar Trigger | Menu Entry & Mnemonic | Target Route / Action (Web `ui/`) | Target Route / Action (Swing `desktop/`) | Current Parity Status |
|---|---|---|---|---|---|
| `MENU-STAT-001` | `Alt+K` (`Company`) | `MCA Edit Log [Alt+Q]` | Opens Company-Wide Edit Log Explorer (`/app/statutory/edit-log`) or `COMPANY` Edit Log | `AUDIT:EDIT_LOG` (`MoneyCraftDesktopFrame.java:4666`) | **DRIFT** (Web missing from `Alt+K`; Swing opens single-voucher broken stub) |
| `MENU-STAT-002` | `Alt+Y` (`Data`) | `A: Audit Chain Verification` | `/app/admin?tab=audit` (`erp-shell.component.ts:161, 5153`) | `AUDIT:HASH_CHAIN` (`MoneyCraftDesktopFrame.java:4676` mislabeled under "Backup Company Data") | **PARTIAL** (Web ignores `?tab=audit`; Swing mislabels & shows `"OK"` on tamper) |
| `MENU-STAT-003` | `Alt+Y` (`Data`) | `Q: Quarantine Console` | `/app/admin?tab=quarantine` (`erp-shell.component.ts:162, 5156`) | Missing in Swing `Alt+Y` (`MoneyCraftDesktopFrame.java:4675-4692`) | **PARTIAL / MISSING** (Web ignores `?tab=quarantine`; Swing has zero Quarantine console) |
| `MENU-STAT-004` | `Alt+Z` (`Exchange`) | `E: e-Invoice & e-Way Bill Exchange` | `/app/statutory/einvoice` (`erp-shell.component.ts:168, 5166`) | Missing in Swing `Alt+Z` (`MoneyCraftDesktopFrame.java:4694-4702`) | **MISSING in Swing** |
| `MENU-STAT-005` | `Alt+Z` (`Exchange`) | `I: IMS Inward Invoice Sync` | `/app/statutory/ims` (`erp-shell.component.ts:169, 5169`) | Missing in Swing `Alt+Z` (`MoneyCraftDesktopFrame.java:4694-4702`) | **MISSING in Swing** |
| `MENU-STAT-006` | `Alt+Z` (`Exchange`) | `G: GSTIN / UIN Party Lookup (SPI)` | Trigger GSTIN lookup dialog (disabled-by-default SPI) | Trigger GSTIN lookup dialog (disabled-by-default SPI) | **MISSING** (Web & Swing) |
| `MENU-STAT-007` | `Alt+O` (`Import`) | `G: Import GSTR-2B / IMS JSON` | Opens `/app/statutory/ims` / `/app/statutory/gstr2b` JSON import modal | Missing in Swing `Alt+O` (`MoneyCraftDesktopFrame.java:4715-4742`) | **MISSING** (Web & Swing `Alt+O`) |
| `MENU-STAT-008` | `Alt+O` (`Import`) | `E: Import Offline NIC e-Invoice / EWB JSON` | Opens `/app/statutory/einvoice` offline import modal | Missing in Swing `Alt+O` | **MISSING** (Web & Swing) |
| `MENU-STAT-009` | `Alt+E` (`Export`) | `G: Export GST Returns (GSTR-1 / 3B / 9)` | `/app/statutory/gstr1` (`erp-shell.component.ts:5200`) | `STAT_REPORT:GSTR_1` (`MoneyCraftDesktopFrame.java:4758`) | **PARTIAL** (GSTR-3B export missing on server/Web/Swing; Swing discards bytes) |
| `MENU-STAT-010` | `Alt+E` (`Export`) | `T: Export TDS Protean FVU 1.2 (26Q / 27EQ)` | `/app/statutory/tds-26q` (`erp-shell.component.ts:187, 5202`) | Missing in Swing `Alt+E` (`MoneyCraftDesktopFrame.java:4744-4763`) | **MISSING in Swing** (27EQ missing everywhere) |
| `MENU-STAT-011` | `F1` (`Help`) | `T: Troubleshooting & Audit Chain` | `/app/admin?tab=audit` (`erp-shell.component.ts:203, 5136`) | Open Audit Chain / Health diagnostics | **PARTIAL** |

### 1.2 Gateway 3-Level Statutory Masters (`C / A -> S`) & Statutory Reports (`D -> O`)

| Menu ID | Gateway Cascade Path | Mnemonic & Label | Web Route (`gateway.component.ts`) | Swing Route (`GatewayCascadeTree.java`) | Current Parity Status |
|---|---|---|---|---|---|
| `MENU-STAT-012` | `C / A -> S -> G` | `G`: GST Registrations (Multi-GSTIN) | `/app/statutory/gst-registrations` | `MASTER_CREATE/ALTER:GST_REGISTRATION` | **PASS** (CRUD parity; add TAN on Company) |
| `MENU-STAT-013` | `C / A -> S -> T` | `T`: TDS Nature of Payment | `/app/statutory/tds-natures` (`gateway.component.ts:250`) | `MASTER_CREATE/ALTER:TDS_NATURE` | **PASS** |
| `MENU-STAT-014` | `C / A -> S -> C` | `C`: TCS Nature of Goods | `/app/statutory/tds-natures?tab=tcs` (`gateway.component.ts:257`) | `MASTER_CREATE/ALTER:TDS_NATURE` (`isTcs=true`) | **PASS** |
| `MENU-STAT-015` | `D -> O -> 1` | `1`: GSTR-1 Outward Supplies | `/app/statutory/gstr1` (`gateway.component.ts:285`) | `STAT_REPORT:GSTR_1` (`GatewayCascadeTree.java:194`) | **PARTIAL** (Web missing tables; Swing 1-row stub) |
| `MENU-STAT-016` | `D -> O -> 2` | `2`: GSTR-2B Reconciliation | `/app/statutory/ims?view=gstr2b` (`gateway.component.ts:286`) | `STAT_REPORT:GSTR_2B` (`GatewayCascadeTree.java:195`) | **MISSING** (Web ignores `?view=gstr2b`; no server GSTR-2B API; Swing stub) |
| `MENU-STAT-017` | `D -> O -> 3` | `3`: GSTR-3B Monthly Summary | `/app/statutory/gstr3b` (`gateway.component.ts:287`) | `STAT_REPORT:GSTR_3B` (`GatewayCascadeTree.java:197`) | **PARTIAL** (Web drops 3.1b/c, 3.2, 5, 6.1, export; Swing 1-row stub) |
| `MENU-STAT-018` | `D -> O -> 9` | `9`: One-Click GSTR-9 Annual Return | `/app/statutory/gstr9` (`gateway.component.ts:288`) | `STAT_REPORT:GSTR_9` (`GatewayCascadeTree.java:198`) | **PARTIAL** (Web hides T5/7/8/9/10-16/18/Variance; Swing stub + wrong param) |
| `MENU-STAT-019` | `D -> O -> I` | `I`: IMS Inward Invoice Workbench | `/app/statutory/ims` (`gateway.component.ts:289`) | `STAT_REPORT:IMS` (`GatewayCascadeTree.java:196`) | **PARTIAL** (Web missing F6-F9 views/batch/export; Swing hardcoded `IMS-INV-001`) |
| `MENU-STAT-020` | `D -> O -> E` | `E`: e-Invoice & IRN Register | `/app/statutory/einvoice` (`gateway.component.ts:290`) | `STAT_REPORT:EINVOICE` (`GatewayCascadeTree.java:199`) | **FAIL** (Web no register table, raw UUID box; Swing loads GSTR-1!) |
| `MENU-STAT-021` | `D -> O -> W` | `W`: e-Way Bill Register | `/app/statutory/einvoice?view=eway-bill` (`gateway.component.ts:291`) | `STAT_REPORT:EWAY_BILL` (`GatewayCascadeTree.java:200`) | **FAIL** (Web ignores `?view=eway-bill`; Swing loads GSTR-1!) |
| `MENU-STAT-022` | `D -> O -> U` | `U`: Uncertain Transactions (GST) | `/app/statutory/gstr1?view=uncertain` (`gateway.component.ts:292`) | **MISSING** from `GatewayCascadeTree.java:194-202`! | **FAIL** (Web ignores `?view=uncertain`; Swing missing menu & view) |
| `MENU-STAT-023` | `D -> O -> H` | `H`: HSN / SAC Summary (Phase III) | `/app/statutory/gstr1?view=hsn` (`gateway.component.ts:293`) | **MISSING** from `GatewayCascadeTree.java:194-202`! | **FAIL** (Web ignores `?view=hsn`; Swing missing menu & view) |
| `MENU-STAT-024` | `D -> O -> T` | `T`/`Q`: Form 26Q Quarterly TDS | `/app/statutory/tds-26q` (`key: 'T'`, `gateway.component.ts:294`) | `STAT_REPORT:TDS_26Q` (`key: 'Q'`, `GatewayCascadeTree.java:201`) | **DRIFT** (Mnemonic mismatch `T` vs `Q`; Swing stub & hardcoded Q1/2026-27) |
| `MENU-STAT-025` | `D -> O -> C` | `C`: Challan Reconciliation (ITNS 281) | `/app/statutory/tds-26q?view=challan` (`gateway.component.ts:295`) | `STAT_REPORT:TDS_CHALLAN` (`GatewayCascadeTree.java:202`) | **FAIL** (Web ignores `?view=challan`; Swing calls Form 26Q stub) |
| `MENU-STAT-026` | `D -> O -> O` | `O`: TDS Outstandings / Deduction Register | `/app/statutory/tds-26q?view=outstandings` (`gateway.component.ts:296`) | **MISSING** from `GatewayCascadeTree.java:194-202`! | **FAIL** (Web ignores `?view=outstandings`; Swing missing) |
| `MENU-STAT-027` | `D -> O -> S` | `S`: TCS Reports (Form 27EQ) | `/app/statutory/tds-26q?view=tcs` (`gateway.component.ts:297`) | **MISSING** from `GatewayCascadeTree.java:194-202`! | **MISSING** (Zero TCS 27EQ API/UI/Swing) |
| `MENU-STAT-028` | `D -> O -> G` | `G`: GST Registrations (Multi-GSTIN) | `/app/statutory/gst-registrations` (`gateway.component.ts:298`) | **MISSING** from `D -> O` in `GatewayCascadeTree.java:194-202`! | **PARTIAL** (Missing in Swing `D -> O`) |

### 1.3 Gateway Analysis & Verification (`D -> V`) & `Alt+G` Go To Palette Coverage

| Menu ID | Path / Launcher | Mnemonic & Label | Web Route | Swing Route | Current Parity Status |
|---|---|---|---|---|---|
| `MENU-STAT-029` | `D -> V -> E` | `E`: MCA Edit Log Explorer (All 18 Types) | `/app/statutory/edit-log` (currently misrouted to `/app/daybook?view=edit-log` at `gateway.component.ts:403`!) | `AUDIT:EDIT_LOG` (`GatewayCascadeTree.java:266`) | **FAIL** (Web routes to Day Book; Swing reads wrong JSON fields on 1 voucher) |
| `MENU-STAT-030` | `D -> V -> H` | `H`: MC-AUDIT-2 Hash-Chain Verification | `/app/admin?tab=audit` (currently `A` -> `/app/admin` at `gateway.component.ts:407`) | `AUDIT:HASH_CHAIN` (`GatewayCascadeTree.java:267`) | **FAIL** (Mnemonic drift `A` vs `H`; Swing shows `"OK"` on tamper!) |
| `MENU-STAT-031` | `D -> V -> Q` | `Q`: Quarantine & Forensic Audit Events | `/app/admin?tab=quarantine` | `AUDIT:QUARANTINE` | **MISSING** (Missing in Gateway `D -> V` on both Web & Swing) |
| `MENU-STAT-032` | `Alt+G` (`Go To`) | `GSTR-2B Reconciliation` | `/app/statutory/gstr2b` (or `/app/statutory/ims?view=gstr2b` preserving params!) | `STAT_REPORT:GSTR_2B` | **MISSING** in `go-to-palette.component.ts:90-103` & `erp-shell.component.ts:1163-1210` |
| `MENU-STAT-033` | `Alt+G` (`Go To`) | `GST Uncertain Transactions` | `/app/statutory/gstr1?view=uncertain` | `STAT_REPORT:GST_UNCERTAIN` | **MISSING** in `go-to-palette.component.ts` & Swing Go To |
| `MENU-STAT-034` | `Alt+G` (`Go To`) | `HSN / SAC Phase III Summary` | `/app/statutory/gstr1?view=hsn` | `STAT_REPORT:HSN_SUMMARY` | **MISSING** in `go-to-palette.component.ts` & Swing Go To |
| `MENU-STAT-035` | `Alt+G` (`Go To`) | `TCS Form 27EQ Summary` | `/app/statutory/tds-26q?view=tcs` | `STAT_REPORT:TCS_27EQ` | **MISSING** in Web & Swing Go To |
| `MENU-STAT-036` | `Alt+G` (`Go To`) | `MCA Edit Log Explorer` | `/app/statutory/edit-log` | `AUDIT:EDIT_LOG` | **MISSING** in `go-to-palette.component.ts` & `erp-shell.component.ts` overlay switch |
| `MENU-STAT-037` | `Alt+G` (`Go To`) | `Administration, Audit Chain & Quarantine` | `/app/admin` (currently missing `@case ('/app/admin')` in `erp-shell.component.ts:1163-1210` — renders placeholder text!) | `AUDIT:HASH_CHAIN` | **FAIL** (Web `Alt+G` renders fallback text instead of `<mc-admin-console />`) |
| `MENU-STAT-038` | `Alt+F` / `Ctrl+F` (`SmartFind`) | Statutory report navigation (GSTR-1/2B/3B/9, IMS, e-Inv, TDS, Audit) | Routes to exact statutory route | `MoneyCraftDesktopFrame.java:8386-8388` routes ALL `STATUTORY` hits unconditionally to `STAT_REPORT:GSTR_1`! | **BEHAVIOR_DRIFT in Swing** |

---

## 2. Master Wave 6 Keyboard Shortcut Matrix (`KEY-STAT-001`..`KEY-STAT-034`)

| Key ID | Shortcut | Web Collision-Safe Guard | Scope & Focus Rule | Canonical Action | Web (`ui/`) Status | Swing (`desktop/`) Status |
|---|---|---|---|---|---|---|
| `KEY-STAT-001` | `Ctrl+I` | Safe (`allowInEditableInput: true`) | Voucher Entry (`Sales`, `Purchase`, `Credit/Debit Note`, `Journal`) | Open **GST Tax Analysis** (`POST /gst/compute-preview` showing 6-tier source, Tobacco MRP, Freight apportionment, CGST/SGST/IGST/Cess) | **PARTIAL** (Tobacco MRP local preview omits Cess %) | **PARTIAL** (`VoucherEntryPanel.java:3134` works for preview, lacks line-level `declaredMrp` override) |
| `KEY-STAT-002` | `Alt+J` | Safe (`voucher.statAdjustment`) | Voucher Entry (`F7 Journal`, `F5 Payment`) | Open **GST / TDS Stat Adjustment** dialog (RCM liability, ITC reversal Rule 42/43, Sec 17(5), Advance Receipt/Adj, TDS Challan payment) | **PARTIAL** | **PARTIAL** |
| `KEY-STAT-003` | `Ctrl+J` | Safe (`report.exceptions`, `allowInEditableInput: true`) | **Context-Sensitive**: Inside GSTR-1 / GSTR-3B / GSTR-9 -> **GST Uncertain Transactions** modal; elsewhere -> Exception Reports | Open GST Uncertain Transactions triage list (`Resolve`, `Accept As Is`, `Alter Voucher`) | **PARTIAL** (Works on GSTR-1 only; MISSING on GSTR-3B & GSTR-9!) | **FAIL** (`MoneyCraftDesktopFrame.java:9038` ALWAYS jumps to `EXCEPTION:NEGATIVE_STOCK`) |
| `KEY-STAT-004` | `Alt+Q` / `Ctrl+O` | Safe (`audit.editLog`, `allowInEditableInput: true`) | Voucher Entry, Day Book, Approval Queue, ALL 17 Master Workbenches, Company Hub, Edit Log Explorer | Open **MCA Edit Log Side-by-Side Redline Diff Modal** (`v1 -> v2 -> v3`) | **PARTIAL** (Missing in `company-hub.component.ts` for `COMPANY` entity) | **PARTIAL** (Works on Day Book/Voucher/Masters; `AUDIT:EDIT_LOG` table broken; `EditLogRedlinePanel` top-level keys only) |
| `KEY-STAT-005` | `F12` (in Edit Log Modal) | `MODAL` scope overrides global `F12` (`screen.configure`) | Active MCA Edit Log Redline Modal | Toggle **Show Altered Values Only** (default `true`) vs **Show All Snapshot Fields** (`false`) | **PASS** (`edit-log-redline-modal.component.ts` handles `F12`) | **FAIL** (`MoneyCraftDesktopFrame.java:6040-6041` labels `[F12]` but binds `KeyStroke("ctrl shift F")` — pressing `F12` opens global Screen Configure instead!) |
| `KEY-STAT-006` | `Alt+F2` (`Ctrl+Shift+F2`) | Safe (`context.changePeriod`) | All GST Returns (`GSTR-1/2B/3B/9`), IMS, e-Invoice, TDS, Edit Log Explorer | Change Return Period (`fromDate .. toDate`) and reload active statutory report | **PASS** | **PARTIAL** (GSTR-9 & TDS ignore period/FY and hardcode `"2026-27"` / `"Q1"`) |
| `KEY-STAT-007` | `F3` | Safe (`context.selectCompany` / GSTIN switcher) | Multi-GSTIN Returns (`GSTR-1`, `GSTR-2B`, `IMS`, `GSTR-3B`, `GSTR-9`, `e-Invoice`) | Switch Active GST Registration (or `Shift+F3` / GSTIN dropdown in screen header) | **PARTIAL** (Missing on GSTR-9, IMS, e-Invoice) | **MISSING** (Zero GSTIN registration selector on any Swing statutory report) |
| `KEY-STAT-008` | `F5` | Safe (blocked browser reload in ERP shell) | All Statutory Workbenches & Audit Chain Verifier | Refresh / Recompute active statutory return or re-run `MC-AUDIT-2` chain verification | **PASS** | **PARTIAL** (Re-runs 1-row stub) |
| `KEY-STAT-009` | `Alt+E` | Safe (`menu.export` / screen override) | `GSTR-1`, `GSTR-2B`, `IMS`, `GSTR-3B`, `GSTR-9`, `e-Invoice`, `e-Way Bill`, `TDS 26Q/27EQ` | Export offline GSTN JSON / GSTR-9 Excel / NIC IRP JSON / Protean FVU 1.2 `.txt`/`.fvu` | **PARTIAL** (Missing on GSTR-3B & IMS; GSTR-9 lacks All vs HSN-Only) | **FAIL** (Discards bytes; parses `.xlsx`/`.fvu` as `JsonNode` -> Jackson crash!) |
| `KEY-STAT-010` | `Alt+O` | Safe (`menu.import` / screen override) | `GSTR-2B`, `IMS`, `e-Invoice`, `e-Way Bill` | Open Offline JSON Import modal (GSTR-2B JSON, IMS JSON, NIC IRP/EWB response JSON) | **PARTIAL** (IMS flat-only; missing GSTR-2B & NIC offline import) | **MISSING** (Zero offline statutory JSON import UI in Swing) |
| `KEY-STAT-011` | `Ctrl+P` (or `Alt+P` top menu) | Browser `Ctrl+P` intercepted via `preventDefault()` -> `Print Preview Modal` | `GSTR-1`, `GSTR-2B`, `GSTR-3B`, `GSTR-9`, `TDS 26Q/27EQ`, `Edit Log Redline` | Open Print Preview / Export Deterministic PDF (`DeterministicPdfPrintService`) | **FAIL** (Zero statutory PDF slugs on server; missing `Ctrl+P` handler on statutory dashboards) | **FAIL** (Zero statutory PDF slugs on server) |
| `KEY-STAT-012` | `Enter` | `!isEditableTextElement` | GSTR-1 invoice rows, GSTR-2B/IMS matched rows, GSTR-3B summary rows, TDS 26Q deductions, Edit Log Explorer rows | Drill down to underlying Voucher Alteration (or Edit Log Redline Modal in Explorer) | **FAIL** (Zero voucher drill-down on GSTR-1, IMS, TDS 26Q rows!) | **FAIL** (1-row stub has no drillable voucher rows) |
| `KEY-STAT-013` | `Alt+S` / `Enter` | Safe (`SCREEN` scope in Uncertain modal) | GST Uncertain Transactions Modal / View | Open Inline **Resolve** form for highlighted uncertain voucher (fix GSTIN/HSN/rate/duty head & recompute) | **MISSING** (Only `Accept Conflict` & `Alter Voucher`) | **MISSING** (Zero Uncertain UI) |
| `KEY-STAT-014` | `Alt+A` | Safe (`!isEditableTextElement`) | GST Uncertain Transactions Modal | **Accept Conflict As Is** (preserves posted amounts, prompts reason) | **PARTIAL** (Server zeroes `assessable_value` on unclassified duty!) | **MISSING** |
| `KEY-STAT-015` | `F6` | Safe (`REPORT`/`SCREEN` scope in IMS) | IMS Workbench (`WF-STAT-006`) | Switch to **Default View** (grouped by `B2B`/`B2BA`/`B2BCN`/`B2BDN`/`CDNRA`/`B2BDNA`/`IMPGA`/`IMPGSEZA`) | **MISSING** | **MISSING** |
| `KEY-STAT-016` | `F7` | Safe (`REPORT`/`SCREEN` scope in IMS) | IMS Workbench (`WF-STAT-006`) | Switch to **Reconciliation View** (Portal vs Books status + variance) | **MISSING** | **MISSING** |
| `KEY-STAT-017` | `F8` | Safe (`REPORT`/`SCREEN` scope in IMS) | IMS Workbench (`WF-STAT-006`) | Switch to **Action View** (grouped by `NO_ACTION` / `ACCEPT` / `REJECT` / `PENDING`) | **MISSING** | **MISSING** |
| `KEY-STAT-018` | `F9` | Safe (`REPORT`/`SCREEN` scope in IMS) | IMS Workbench (`WF-STAT-006`) | Switch to **Books View** (`Available Only in Books` purchases missing from IMS) | **MISSING** | **MISSING** |
| `KEY-STAT-019` | `Shift+F9` | Safe (`SCREEN` scope in IMS / Master) | IMS Workbench & Party Ledger Master | **Fetch Party Name by GSTIN/UIN** via disabled-by-default `GSTIN_LOOKUP` Outbound Connector SPI | **MISSING** | **MISSING** |
| `KEY-STAT-020` | `Space` | `!isEditableTextElement` | IMS Workbench, GSTR-2B, e-Invoice Register, TDS Deductions | Toggle row checkbox selection for batch operations | **PARTIAL** (Only IMS single-row loop) | **MISSING** |
| `KEY-STAT-021` | `Ctrl+Space` | Safe (`register.selectAllRows`) | IMS Workbench, GSTR-2B, e-Invoice Register, TDS Deductions | Select / Deselect all visible rows | **MISSING** in IMS (`ims-workbench.component.ts` never binds `register.selectAllRows`) | **MISSING** |
| `KEY-STAT-022` | `F10` | Safe (`SCREEN` scope in IMS) | IMS Workbench (`WF-STAT-006`) | Open **Set Action Status** modal (`A` Accept + Partial ITC Reduction, `R` Reject + Exclude 3B, `P` Pending + Effective Period, `N` No Action) | **MISSING** | **MISSING** |
| `KEY-STAT-023` | `Alt+W` | Safe (`!isEditableTextElement`) | IMS Workbench (`WF-STAT-006`) | Open **Add / Edit Remarks** modal for selected invoice(s) (`B2BA`/`CDNRA`/`B2BDNA`) | **MISSING** | **MISSING** |
| `KEY-STAT-024` | `Alt+P` (Collision Prohibition!) | **COLLISION GUARD**: `Alt+P` is reserved globally for `menu.print` (`Top Bar P: Print`)! | IMS Workbench | **MUST NOT hijack `menu.print` (`Alt+P`)** for IMS `Pending`! Use `F10 -> P` or `Alt+Shift+P` | **BEHAVIOR_DRIFT** (`ims-workbench.component.ts:813-820` hijacks `menu.print` for Pending!) | **PASS** (not hijacked) |
| `KEY-STAT-025` | `Alt+M` (Collision Prohibition!) | Safe (`banking.autoMatch` vs IMS context) | Swing Reports Workbench | On `BANKING:BRS` -> Auto-Match BRS; on `STAT_REPORT:IMS` -> Open IMS Action modal (or drop misleading `[Alt+M]` button label!) | **N/A** | **BEHAVIOR_DRIFT** (`ReportsWorkbenchPanel.java:2886` advertises `[Alt+M]` but `MoneyCraftDesktopFrame.java:9043` jumps to `BANKING:BRS`!) |
| `KEY-STAT-026` | `Alt+S` / `Alt+R` | Safe (`!isEditableTextElement`) | GSTR-2B Reconciliation Workbench | `Alt+S`: Set Recon Status / Manual Match; `Alt+R`: Re-run Auto Reconciliation with Tolerance | **MISSING** | **MISSING** |
| `KEY-STAT-027` | `Alt+G` (scoped button, NEVER overrides global `Alt+G` Go To!) | **COLLISION GUARD**: Never bind `Alt+G` to "Generate IRN" — `Alt+G` is globally reserved for **Go To**! | e-Invoice / e-Way Bill Workbench | Use `Ctrl+Shift+E` / `F8` (`Generate IRN / EWB`) so global `Alt+G` Go To remains unbroken | **PASS** (no collision) | **PASS** (no collision) |
| `KEY-STAT-028` | `Alt+X` | Safe (`!isEditableTextElement`) | e-Invoice / e-Way Bill Register | Cancel IRN (within 24h) / Cancel e-Way Bill (within 24h) with NIC reason code modal | **MISSING** (No register selection) | **MISSING** |
| `KEY-STAT-029` | `Alt+B` | Safe (`!isEditableTextElement`) | e-Way Bill Register | Update Part-B Vehicle / Transport Details (`POST /gst/ewaybill/{id}/update-part-b`) | **MISSING** | **MISSING** |
| `KEY-STAT-030` | `Alt+V` | Safe (`!isEditableTextElement`) | e-Way Bill Register | Extend e-Way Bill Validity (`POST /gst/ewaybill/{id}/extend-validity`) | **MISSING** | **MISSING** |
| `KEY-STAT-031` | `Alt+C` / `F6` | Safe (`!isEditableTextElement`) | TDS Form 26Q / 27EQ Workbench | Open **Record Challan ITNS 281** modal & map selected deductions | **PARTIAL** (Button only; missing deduction mapping & shortcut) | **MISSING** |
| `KEY-STAT-032` | `Alt+V` / `F7` | Safe (`!isEditableTextElement`) | TDS Form 26Q / 27EQ Workbench | Run **Protean FVU 1.2 Pre-Export Validator** (`POST /tds/validate-fvu`) | **MISSING** | **MISSING** |
| `KEY-STAT-033` | `Alt+F5` / `F5` | Safe | Admin / `MC-AUDIT-2` Audit Chain Console | Execute live cryptographic **Verify `MC-AUDIT-2` Hash Chain** (`GET /api/v1/admin/audit/verify`) and refresh Quarantine state immediately | **PARTIAL** (Does not propagate `verified: false` to `companyContext.quarantined`) | **FAIL** (Prints `"OK"` even when `verified: false`!) |
| `KEY-STAT-034` | `Esc` | Global 6-Layer Unwind (`KEY-001`) | All Wave 6 Modals, Drawers, Overlays & Screens | Deterministic single-step unwind (see §3 below) | **PASS** (Core stack wired; verify new modals register `activeModalContext`) | **PARTIAL** (`openEditLogRedlineModal` registered; new statutory modals must register cleanly) |

---

## 3. Deterministic 6-Layer `Escape` Stack & `KEY-001` Modal Action-Letter Contracts

All Wave 6 dialogs (Uncertain Resolution Drawer, IMS Action/Remarks Modal, GSTR-2B Import/Tolerance Dialog, e-Invoice Cancel/Import Modal, e-Way Bill Part-B/Extend Modal, ITNS 281 Challan Modal, FVU Validation Modal, MCA Edit Log Redline Modal, Quarantine Recovery Modal) MUST participate in MoneyCraft's deterministic 6-layer `Esc` unwind stack:

1. **Layer 1 — Active Dropdown / Inline Combobox / Datepicker**: Closes popup only (e.g., GSTIN selector, FY selector, IMS section filter, NIC cancel reason select).
2. **Layer 2 — Topmost Modal Dialog / Drawer**: Closes the topmost Wave 6 modal (e.g., Edit Log Redline Modal, GST Uncertain Resolution Modal, IMS `F10` Action Modal, ITNS 281 Challan Modal) and restores focus to the exact originating row/cell (`activeElementId` / JTable row index).
3. **Layer 3 — Active `Alt+G` Go To Overlay Stack** (depth up to 8): Pops one non-destructive statutory overlay (e.g., popping GSTR-3B opened via `Alt+G` while inspecting GSTR-1) in `< 16 ms` without losing unsaved filter or draft state.
4. **Layer 4 — Unsaved Inline Filter / Drawer / Search Bar**: Clears active statutory filter input or closes secondary drawer.
5. **Layer 5 — Statutory Report / Workbench Screen**: Returns smoothly to parent Gateway menu (`D -> O` or `D -> V` or Gateway root) preserving last cursor selection.
6. **Layer 6 — Gateway Root**: Prompts Quit confirmation (`Y` / `N`) — NEVER exits abruptly or traps keyboard focus.

### Mandatory Wave 6 `KEY-001` Modal Action Contracts
- **Edit Log Redline Modal (`audit.editLog`)**: `F12` = Toggle *Show Altered Values Only* (default `true`, BOTH Web & Swing!), `Ctrl+P` = Print Forensic PDF, `Esc` = Close.
- **IMS Action Modal (`ims.setAction`)**: Single-letter modal fence (when focus is not inside remarks/amount input): `A` = Accept, `R` = Reject, `P` = Pending, `N` = No Action, `Ctrl+A` = Save Action, `Esc` = Cancel.
- **GST Uncertain Resolution Modal (`gst.uncertainResolve`)**: `Ctrl+A` = Save & Recompute, `Alt+A` = Accept Conflict As Is, `Ctrl+Enter` = Alter Voucher, `Esc` = Close.
- **Quarantine Recovery Modal (`admin.quarantineRecover`)**: Requires explicit typed incident recovery reason (`>= 10` chars); single-letter accidental dismissal disabled while text input focused (`isStrictInputOwnerElement`); `Ctrl+A` = Confirm Recovery, `Esc` = Cancel.
