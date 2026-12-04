# MoneyCraft Wave 8 — Keyboard Shortcut, Top Omni-Bar Menu & Modal Action Specification (`SHORTCUT_SPEC.md`)

- **Wave**: Wave 8 — Native `.1800` Migration, XML/`JSONEx`/Spreadsheet Data Exchange, Extensions/TDL Workbench & Admin/Operations Console (`Alt+K`, `Alt+Y`, `Alt+O`, `Alt+E`, `Alt+Z`)
- **Authoritative Contracts**: `[doc59:59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md]`, `[manual:keyboard-shortcuts-tally-prime.md]`, `moneycraft-stack-and-ux-standards`, `UiPreferencesService.java`, `shortcut-command.registry.ts`, `DesktopCommandRegistry.java`
- **Notation Grammar**:
  - `Plain` — Single unmodified key (`F2`, `F11`, `F12`, `Enter`, `Esc`)
  - `_Alt+X_` — Single-underline reference notation (`Alt+K`, `Alt+Y`, `Alt+Z`, `Alt+O`, `Alt+E`, `Alt+G`)
  - `=Ctrl+X=` — Double-underline reference notation (`Ctrl+A`, `Ctrl+P`, `Ctrl+S`)
  - `[X]` — Scoped modal action letter badge (Web & Swing `ModalActionSpec` single-letter mnemonic inside active modal)

---

## 1. Browser Shortcut Collision Matrix Compliance (Web `ui/` vs. Swing `desktop/`)

MoneyCraft Web (`Angular 22`) MUST NEVER override browser-reserved chords (`Ctrl+N`, `Ctrl+T`, `Ctrl+W`, `Ctrl+R`, `Ctrl+L`, `Ctrl+H`, `Ctrl+Shift+T`, `Ctrl+Tab`). On macOS Swing, `Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()` (`Cmd` / `Meta`) is accepted alongside `Ctrl` where safe; `Alt+K/Y/Z/O/E/G` remain universal across Windows, Linux, and macOS.

| Reference Chord | Browser-Safe? | Web (`ui/`) Binding | Swing (`desktop/`) Native Binding | Notes |
| --- | :---: | --- | --- | --- |
| `_Alt+K_` | YES | `Alt+K` (`KeyK` + `altKey`) | `alt K` (`VK_K` + `ALT_DOWN_MASK`) | Opens Top Omni-Bar **Company & Security** dropdown |
| `_Alt+Y_` | YES | `Alt+Y` (`KeyY` + `altKey`) | `alt Y` (`VK_Y` + `ALT_DOWN_MASK`) | Opens Top Omni-Bar **Data Operations** dropdown |
| `_Alt+Z_` | YES | `Alt+Z` (`KeyZ` + `altKey`) | `alt Z` (`VK_Z` + `ALT_DOWN_MASK`) | Opens Top Omni-Bar **Exchange & Sync** dropdown |
| `_Alt+O_` | YES | `Alt+O` (`KeyO` + `altKey`) | `alt O` (`VK_O` + `ALT_DOWN_MASK`) | Opens Top Omni-Bar **Import** dropdown (except panel-scoped BRS statement import) |
| `_Alt+E_` | YES | `Alt+E` (`KeyE` + `altKey`) | `alt E` (`VK_E` + `ALT_DOWN_MASK`) | Opens Top Omni-Bar **Export** dropdown |
| `_Alt+G_` | YES | `Alt+G` (`KeyG` + `altKey`) | `alt G` (`VK_G` + `ALT_DOWN_MASK`) | Opens **Go To** modal stack (`max depth 8`) |
| `=Ctrl+A=` | YES (in forms/modals) | `Ctrl+A` / `Alt+Shift+A` | `ctrl A` | Accept / Confirm active modal or form (never overrides text selection inside focused `<input>` unless non-empty text not highlighted) |
| `=Ctrl+P=` | Interceptable (`preventDefault`) | `Ctrl+P` (`Alt+P` fallback) | `ctrl P` / `alt P` | Opens Print / Export PDF modal for active Wave 8 slug |
| `Ctrl+N` (FORBIDDEN on Web) | **NO (New Window)** | **Use `Alt+Shift+N`** | `ctrl shift N` / `alt shift N` | Create Principal / New Mapping Template / New Extension Package |
| `Ctrl+W` (FORBIDDEN on Web) | **NO (Close Tab)** | **Use `Esc`** | `Esc` / `ctrl shift C` | Close modal / pop view |

---

## 2. Six-Layer `Escape` Unwind Priority (Mandatory Across All Wave 8 Screens & Modals)

Every Wave 8 screen and modal MUST strictly honor the 6-layer `Escape` stack without skipping layers:

1. **Layer 1 — Contextual Help Overlay (`F1`)**: Closes active `F1` help drawer/overlay first.
2. **Layer 2 — Open Dropdown / Combobox / Top Omni-Bar Menu (`Alt+K/Y/Z/O/E`)**: Closes open menu or select dropdown without leaving the screen.
3. **Layer 3 — Top Active Modal Dialog (`modalStack.peek()`)**: Closes topmost Wave 8 modal (e.g., `migration.stage1800`, `data.backupRestore`, `admin.periodLocks`, `extension.tdlImport`, Step-Up Auth prompt), restoring focus to the exact originating control.
4. **Layer 4 — `Alt+G` Go To Navigation Stack**: Pops saved frame state (`SavedGoToFrameState`) and restores prior route + row selection + focus.
5. **Layer 5 — Gateway Level Unwind (`L3 -> L2 -> L1`)**: Returns up Gateway cascade levels.
6. **Layer 6 — Dirty-Form Guard (`editor.dirty`)**: If a Wave 8 wizard/editor (Spreadsheet Mapping, Extension Package, TDL Edit, Principal Create, Restore Form) has unsaved edits, opens `editor.dirty` confirmation modal (`[S] Save Draft` / `[D] Discard` / `[C] Stay`) rather than silently discarding work.

---

## 3. Canonical Top Omni-Bar Menus (Wave 8 Exact Parity Across Web & Swing)

### 3.1 `_Alt+K_` — Company & Security Menu (Fixing Duplicate `'G'` Collision `W8-WEB-006` & Swing Settings Misroute `W8-SWG-005`)

| Letter | Label | RBAC Guard | Web Route / Action | Swing Route / Action | Command ID |
| :---: | --- | --- | --- | --- | --- |
| `C` | Create Company | `authenticated` | `/app/companies?mode=create` | `VIEW_COMPANY_PICK` (Create) | `company.create` |
| `A` | Alter Company | `company.write` | `/app/companies?mode=alter` | `VIEW_COMPANY_PICK` (Alter) | `company.alter` |
| `G` | Change Company (`F3`) | `company.read` | `company.pick` modal | `openCompanyPickModal` | `company.change` |
| `S` | Select Company (`Alt+F3`) | `company.read` | `/app/companies?mode=select` | `VIEW_COMPANY_PICK` | `company.select` |
| `H` | Shut Company (`Ctrl+F3`) | `company.read` | `shutActiveCompany()` | `shutActiveCompany()` | `company.shut` |
| `F` | Features (`F11`) | `company.write` | `f11.companyFeatures` modal | `openF11Modal` | `company.features` |
| `P` | Fiscal Years & Period Locks | `company.admin \| auditor` | `/app/companies?mode=periods` | `ADMIN:PERIOD_LOCKS` | `admin.lockPeriod` |
| `U` | Users, Roles & Security Console | `company.admin \| owner` | `/app/admin?tab=users` | `ADMIN:CONSOLE` (Users tab) | `admin.openConsole` |
| `K` | Service API Keys, Passkeys & OIDC | `company.admin \| owner` | `/app/admin?tab=security` | `ADMIN:CONSOLE` (Security tab) | `admin.issueServiceKey` |
| `V` | Connected Portals & Banking Vault *(SUPER_ADMIN only)* | `SUPER_ADMIN` | `/app/admin/government-integrations` | `AUDIT:GOV_INTEGRATIONS` | `government.openVault` |

> **Collision Fix (`W8-WEB-006`)**: `company.govIntegrations` previously reused mnemonic `'G'`, colliding with `company.change` (`G`) whenever `isSuperAdmin === true` (`erp-shell.component.ts:3977`). Reassigned deterministically to `'V'` (**V**ault) on both Web and Swing.

### 3.2 `_Alt+Y_` — Data Operations Menu (Replacing Broken Routes `W8-WEB-006` & Fake Audit Stubs `W8-SWG-005`)

| Letter | Label | RBAC Guard | Web Route / Action | Swing Route / Action | Command ID |
| :---: | --- | --- | --- | --- | --- |
| `B` | Backup Company Data | `company.admin \| owner` | `/app/admin?tab=backup` | `DATA:BACKUP` / `openDataBackupModal` | `data.backup` |
| `R` | Restore Company Data | `company.admin \| owner` + Step-Up | `/app/admin?tab=restore` | `DATA:RESTORE` / `openDataRestoreModal` | `data.restore` |
| `S` | Split Financial Year | `company.admin \| owner` + Step-Up | `/app/admin?tab=split` | `DATA:SPLIT` / `openSplitFiscalYearModal` | `data.splitFiscalYear` |
| `V` | Verify Company Data | `company.admin \| auditor` | `/app/admin?tab=verify` | `DATA:VERIFY` / `runDataVerification` | `data.verifyCompany` |
| `D` | Repair / Rewrite Company Data | `company.admin \| owner` | `/app/admin?tab=repair` | `DATA:REPAIR` / `openDataRepairModal` | `data.repairCompany` |
| `L` | Fiscal Period Locks (`OPEN`/`SOFT_LOCKED`/`CLOSED`) | `company.admin \| auditor` | `/app/companies?mode=periods` | `ADMIN:PERIOD_LOCKS` | `admin.lockPeriod` |
| `Q` | `MC-AUDIT-2` Hash Chain & Quarantine | `admin.audit.read` | `/app/admin?tab=quarantine` | `AUDIT:HASH_CHAIN` | `audit.verifyChain` |

### 3.3 `_Alt+O_` — Import Menu

| Letter | Label | RBAC Guard | Web Route / Action | Swing Route / Action | Command ID |
| :---: | --- | --- | --- | --- | --- |
| `M` | Import Masters (`XML` / `JSONEx`) | `master.create` | `/app/exchange/import-export?mode=import&scope=MASTERS` | `EXCHANGE:XML_JSON` (Import Masters) | `exchange.importXmlJson` |
| `T` | Import Transactions (`XML` / `JSONEx`) | `voucher.create` | `/app/exchange/import-export?mode=import&scope=VOUCHERS` | `EXCHANGE:XML_JSON` (Import Vouchers) | `exchange.importXmlJson` |
| `S` | 7-Step Guided Spreadsheet Importer (`.xlsx`/`.ods`/`.csv`) | `voucher.create` | `/app/exchange/spreadsheet` | `EXCHANGE:SPREADSHEET` | `spreadsheet.prepare` |
| `N` | Native `.1800` Company Migration | `company.admin \| owner` | `/app/exchange/migration` | `EXCHANGE:LEGACY_1800` | `migration.stage1800` |
| `B` | Bank Statement (`CSV`/`MT940`/`CAMT.053`) | `banking.write` | `/app/banking/brs?modal=import` | `openBankStatementImportModal` | `banking.importStatement` |
| `G` | GST Portal JSON (`GSTR-2B` / `IMS` / Offline NIC) | `statutory.gst.write` | `/app/statutory/gstr-2b` | `STAT_REPORT:GSTR_2B` | `gst.importJson` |
| `L` | Static `.tdl` Importer & Parity Matrix *(added to Swing `W8-SWG-006`)* | `company.admin \| owner` | `/app/extensions?tab=TDL_IMPORTER` | `EXTENSION:TDL_IMPORTER` | `extension.importTdl` |
| `E` | Manage Mapping Templates | `master.create` | `/app/exchange/spreadsheet?step=templates` | `EXCHANGE:TEMPLATES` | `spreadsheet.saveTemplate` |

### 3.4 `_Alt+E_` — Export Menu (Fixing Misrouted `X` Spreadsheet Export `W8-WEB-006`)

| Letter | Label | RBAC Guard | Web Route / Action | Swing Route / Action | Command ID |
| :---: | --- | --- | --- | --- | --- |
| `C` | Export Current Report / Screen (`PDF` / `Excel`) | `export` | Active print/export modal | `openReportOutputModal` | `report.export` |
| `M` | Export Masters (`XML` / `JSONEx`) | `export` | `/app/exchange/import-export?mode=export&scope=MASTERS` | `EXCHANGE:XML_JSON` (Export Masters) | `exchange.exportXmlJson` |
| `T` | Export Transactions (`XML` / `JSONEx`) | `export` | `/app/exchange/import-export?mode=export&scope=VOUCHERS` | `EXCHANGE:XML_JSON` (Export Vouchers) | `exchange.exportXmlJson` |
| `X` | Export Spreadsheet (`.xlsx` / `CSV` / `HTML`) | `export` | `/app/exchange/import-export?mode=export&format=EXCEL` *(fixed from `SPREADSHEET_WIZARD`!)* | `EXCHANGE:XML_JSON` (Export Excel) | `exchange.exportXmlJson` |
| `R` | Export Statutory Return (`GSTR-1/3B/9`, `FVU 1.2`) | `export` | `/app/statutory/gstr-1` | `STAT_REPORT:GSTR_1` | `gst.exportJson` |

### 3.5 `_Alt+Z_` — Exchange & Synchronization Menu

| Letter | Label | RBAC Guard | Web Route / Action | Swing Route / Action | Command ID |
| :---: | --- | --- | --- | --- | --- |
| `V` | Connected Portals & Banking Vault *(SUPER_ADMIN only)* | `SUPER_ADMIN` | `/app/admin/government-integrations` | `AUDIT:GOV_INTEGRATIONS` | `government.openVault` |
| `S` | Synchronization Rules & Offline Sync Log | `company.admin` | `/app/exchange/audit?section=sync` | `EXCHANGE:SYNC_RULES` | `exchange.resolveException` |
| `X` | Import Exceptions Queue | `voucher.create` | `/app/exchange/audit?section=exceptions` | `EXCHANGE:EXCEPTIONS` | `exchange.resolveException` |
| `E` | Extension Workbench (`MC-EXTENSION-PACKAGE-1` / FEEL / DMN) | `company.admin` | `/app/extensions` | `EXTENSION:WORKBENCH` | `extension.createPackage` |
| `O` | Read-Only ODBC Projection Query | `report.read` | `/app/extensions?tab=LIFECYCLE_ODBC` | `EXTENSION:ODBC` | `extension.evaluateFeelDmn` |

---

## 4. `_Alt+G_` Go To Catalog Additions (Web `go-to-palette` + Swing `MoneyCraftDesktopFrame`)

| Go To ID | Category | Display Label | Keywords | Web Route | Swing Route / Modal |
| --- | --- | --- | --- | --- | --- |
| `goto.migration.1800` | `Data Exchange` | `Native .1800 Company Migration` | `1800 migrate tally legacy proof` | `/app/exchange/migration` | `EXCHANGE:LEGACY_1800` |
| `goto.exchange.spreadsheet` | `Data Exchange` | `7-Step Guided Spreadsheet Importer` | `excel xlsx csv ods template map` | `/app/exchange/spreadsheet` | `EXCHANGE:SPREADSHEET` |
| `goto.exchange.xmlJson` | `Data Exchange` | `XML <ENVELOPE> & JSONEx Exchange` | `xml jsonex envelope export import` | `/app/exchange/import-export` | `EXCHANGE:XML_JSON` |
| `goto.exchange.exceptions` | `Data Exchange` | `Import Exceptions & Sync Rules` | `exception sync retry resolve` | `/app/exchange/audit` | `EXCHANGE:EXCEPTIONS` |
| `goto.extension.workbench` | `Extensions` | `Extensions & FEEL / DMN Workbench` | `custom field dmn feel package odbc` | `/app/extensions` | `EXTENSION:WORKBENCH` |
| `goto.extension.tdl` | `Extensions` | `Static .tdl Importer & Parity Matrix` | `tdl parity matrix static analyze` | `/app/extensions?tab=TDL_IMPORTER` | `EXTENSION:TDL_IMPORTER` |
| `goto.admin.users` | `Admin & Security` | `Users, Roles & Security Console` | `principal rbac grant user password` | `/app/admin?tab=users` | `ADMIN:CONSOLE` |
| `goto.admin.serviceKeys` | `Admin & Security` | `Service API Keys, Passkeys & OIDC` | `api key passkey webauthn oidc totp mfa` | `/app/admin?tab=security` | `ADMIN:SECURITY_KEYS` |
| `goto.admin.periodLocks` | `Admin & Security` | `Fiscal Years & Period Locks` | `lock period soft closed fy reopen` | `/app/companies?mode=periods` | `ADMIN:PERIOD_LOCKS` |
| `goto.data.backup` | `Data Operations` | `Company Backup & Restore` | `backup restore mcbak sha256` | `/app/admin?tab=backup` | `DATA:BACKUP` |
| `goto.data.split` | `Data Operations` | `Split Financial Year` | `split fy carry forward opening` | `/app/admin?tab=split` | `DATA:SPLIT` |
| `goto.data.verify` | `Data Operations` | `Verify & Repair Company Data` | `verify repair rewrite integrity audit` | `/app/admin?tab=verify` | `DATA:VERIFY` |

---

## 5. Wave 8 Screen & Modal Shortcut Registry (`KEY-W8-*`)

| Key ID | Scope / `contextId` | Action Label | Web Chord | Swing Chord | Modal Badge | `commandId` |
| --- | --- | --- | --- | --- | :---: | --- |
| `KEY-W8-001` | `migration.stage1800` | Stage `.1800` Snapshot / `.zip` | `Alt+Shift+S` | `alt shift S` | `[S]` | `migration.stage1800` |
| `KEY-W8-002` | `migration.stage1800` | Inspect Proof & Staged Records | `Enter` / `Alt+I` | `Enter` / `alt I` | `[I]` | `migration.inspectProof` |
| `KEY-W8-003` | `migration.stage1800` | Atomic Commit (Zero-Variance Gated) | `Ctrl+Shift+A` | `ctrl shift A` | `[A]` | `migration.commit` |
| `KEY-W8-004` | `migration.stage1800` | Cancel / Discard Staged Batch | `Alt+X` | `alt X` | `[X]` | `migration.cancel` |
| `KEY-W8-005` | `migration.stage1800` | Print Reconciliation Proof PDF | `Ctrl+P` | `ctrl P` | `[P]` | `report.print` |
| `KEY-W8-006` | `exchange.importExport` | Export Canonical XML / `JSONEx` / Excel | `Alt+E` | `alt E` | `[E]` | `exchange.exportXmlJson` |
| `KEY-W8-007` | `exchange.importExport` | Import Canonical XML / `JSONEx` / Excel | `Alt+O` | `alt O` | `[I]` | `exchange.importXmlJson` |
| `KEY-W8-008` | `exchange.importExport` | Resolve Import Exception / Run Sync | `Alt+R` | `alt R` | `[R]` | `exchange.resolveException` |
| `KEY-W8-009` | `spreadsheet.wizard` | Upload & Prepare Spreadsheet Batch | `Alt+Shift+U` | `alt shift U` | `[U]` | `spreadsheet.prepare` |
| `KEY-W8-010` | `spreadsheet.wizard` | Save / Manage Mapping Template | `Ctrl+Shift+S` | `ctrl shift S` | `[T]` | `spreadsheet.saveTemplate` |
| `KEY-W8-011` | `spreadsheet.wizard` | Execute / Resume Staged Batch | `Ctrl+Shift+E` | `ctrl shift E` | `[X]` | `spreadsheet.execute` |
| `KEY-W8-012` | `spreadsheet.wizard` | Download OWASP-Safe Errors / Recon CSV | `Alt+Shift+D` | `alt shift D` | `[D]` | `spreadsheet.downloadErrors` |
| `KEY-W8-013` | `extension.workbench` | Create / Edit Custom Field | `Alt+Shift+F` | `alt shift F` | `[F]` | `extension.createField` |
| `KEY-W8-014` | `extension.workbench` | Create / Upload Extension Package | `Alt+Shift+N` | `alt shift N` | `[N]` | `extension.createPackage` |
| `KEY-W8-015` | `extension.workbench` | Evaluate FEEL / DMN / ODBC Preview | `F5` / `Alt+V` | `F5` / `alt V` | `[V]` | `extension.evaluateFeelDmn` |
| `KEY-W8-016` | `extension.workbench` | Validate / Activate / Suspend Binding | `Ctrl+Shift+A` | `ctrl shift A` | `[A]` | `extension.toggleBinding` |
| `KEY-W8-017` | `extension.workbench` | Retire Extension Package | `Alt+X` | `alt X` | `[R]` | `extension.retirePackage` |
| `KEY-W8-018` | `extension.tdlImport` | Analyze Static `.tdl` & Export Matrix | `Alt+Shift+T` | `alt shift T` | `[T]` | `extension.importTdl` |
| `KEY-W8-019` | `admin.principals` | Open Users & Security Console | `Alt+K -> U` | `alt K -> U` | `[U]` | `admin.openConsole` |
| `KEY-W8-020` | `admin.principals` | Create Local Principal | `Alt+Shift+N` | `alt shift N` | `[N]` | `admin.createPrincipal` |
| `KEY-W8-021` | `admin.principals` | Manage Company Grants / Suspend / Unlock | `Alt+G` *(in-modal `[G]`)* | `alt shift G` | `[G]` | `admin.manageGrants` |
| `KEY-W8-022` | `admin.serviceKeys` | Issue / Revoke Scoped Service API Key | `Alt+Shift+K` | `alt shift K` | `[K]` | `admin.issueServiceKey` |
| `KEY-W8-023` | `admin.serviceKeys` | Enroll / Revoke Passkey or OIDC Link | `Alt+Shift+P` | `alt shift P` | `[P]` | `admin.managePasskeys` |
| `KEY-W8-024` | `admin.periodLocks` | Lock / Soft-Lock / Reopen Fiscal Period | `Alt+L` | `alt L` | `[L]` | `admin.lockPeriod` |
| `KEY-W8-025` | `data.backupRestore` | Create & Download Company Backup | `Alt+Y -> B` | `alt Y -> B` | `[B]` | `data.backup` |
| `KEY-W8-026` | `data.backupRestore` | Restore Company Backup (Step-Up) | `Alt+Y -> R` | `alt Y -> R` | `[R]` | `data.restore` |
| `KEY-W8-027` | `data.splitVerifyRepair` | Preview & Split Financial Year (Step-Up) | `Alt+Y -> S` | `alt Y -> S` | `[S]` | `data.splitFiscalYear` |
| `KEY-W8-028` | `data.splitVerifyRepair` | Verify Company Data & `MC-AUDIT-2` | `Alt+Y -> V` | `alt Y -> V` | `[V]` | `data.verifyCompany` |
| `KEY-W8-029` | `data.splitVerifyRepair` | Repair / Rewrite Company Data | `Alt+Y -> D` | `alt Y -> D` | `[D]` | `data.repairCompany` |

---

## 6. Exact `UiPreferencesService` Registry Delta (1:1 Synchronized Across Server, Web & Swing)

All 3 registries (`UiPreferencesService.java`, `shortcut-command.registry.ts`, `DesktopCommandRegistry.java`) MUST add the exact following `+10` contexts and `+28` commands so `/api/v1/me/ui-preferences` validation accepts Wave 8 overrides without HTTP `400`:

### 6.1 `ADMITTED_KEYBOARD_CONTEXTS` Delta (`+10`)
```java
// Wave 8: Native .1800 Migration, Data Exchange, Spreadsheet, Extensions/TDL, Admin & Alt+Y Data Ops
"migration.stage1800",
"exchange.importExport",
"spreadsheet.wizard",
"extension.workbench",
"extension.tdlImport",
"admin.principals",
"admin.serviceKeys",
"admin.periodLocks",
"data.backupRestore",
"data.splitVerifyRepair"
```

### 6.2 `ADMITTED_KEYBOARD_COMMANDS` Delta (`+28`)
```java
// Wave 8: Migration (4)
"migration.stage1800",
"migration.inspectProof",
"migration.commit",
"migration.cancel",
// Wave 8: Exchange & Guided Spreadsheet (7)
"exchange.exportXmlJson",
"exchange.importXmlJson",
"exchange.resolveException",
"spreadsheet.prepare",
"spreadsheet.saveTemplate",
"spreadsheet.execute",
"spreadsheet.downloadErrors",
// Wave 8: Extensions & Static .tdl (6)
"extension.createField",
"extension.createPackage",
"extension.evaluateFeelDmn",
"extension.toggleBinding",
"extension.retirePackage",
"extension.importTdl",
// Wave 8: Admin, RBAC, Service Keys, Passkeys & Period Locks (6)
"admin.openConsole",
"admin.createPrincipal",
"admin.manageGrants",
"admin.issueServiceKey",
"admin.managePasskeys",
"admin.lockPeriod",
// Wave 8: Alt+Y Company Data Operations (5)
"data.backup",
"data.restore",
"data.splitFiscalYear",
"data.verifyCompany",
"data.repairCompany"
```

### 6.3 `F1` Contextual Help Coverage (`W8-WEB-007` & `W8-SWG-006`)
Add contextual `F1` help topics for:
- `/app/exchange/migration` (`EXCHANGE:LEGACY_1800`) — explains read-only `.1800` staging, `₹ 0.00` commit gate, `MIGRATE_IN` Edit Log, and reconciliation PDF.
- `/app/exchange/spreadsheet` (`EXCHANGE:SPREADSHEET`) — explains 7-step wizard, `1900-02-29` Excel leap-year rejection, `cachedFormulaConsent`, and OWASP CSV neutralization.
- `/app/exchange/import-export` & `/app/exchange/audit` (`EXCHANGE:XML_JSON`, `EXCHANGE:EXCEPTIONS`) — explains `-Dr / +Cr` universal sign law, XXE rejection, `JSONEx` string decimals, and import exception resolution.
- `/app/extensions` (`EXTENSION:WORKBENCH`, `EXTENSION:TDL_IMPORTER`) — explains `MC-EXTENSION-PACKAGE-1`, `SELECTED_PRIVATE` encryption, pure-`BigDecimal` FEEL/DMN, and the 5-disposition static `.tdl` matrix.
- `/app/admin` (`ADMIN:CONSOLE`, `DATA:BACKUP`, `DATA:SPLIT`) — explains Dual-PG18 Authority vs. Business separation, one-time Service API Key reveal, Step-Up Auth, Fiscal Period Locks, Backup/Restore, Split FY, and `MC-AUDIT-2` Quarantine.
