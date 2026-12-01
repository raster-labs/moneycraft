# MoneyCraft 1.0.0 / 1.1.0 — Wave 2 Clean-Room Workflow Specification (`WORKFLOW_SPEC.md`)

> **Wave**: Wave 2 — Accounting Masters, Inventory Masters, Statutory Masters, Chart of Accounts (`H`) & Inline Master Lifecycle Flows (`Alt+C`, `Ctrl+Enter`, `Alt+D`, `Alt+Q`, Strict `Spelling Error`)
> **Clean-Room Governance**: Extracted strictly from authorized MoneyCraft reference specifications (`KNOWLEDGE_BASE.md`, `59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md`, `TALLY_PARITY_BENCHMARK.md`, `reference_manuals/markdown/02_core_accounting_and_ux/*`, `03_inventory_management/*`, `04_statutory_gst_and_audit/*`), SHA-256 verified Windows TallyPrime 1.1.7.2 ground-truth oracles (`windows_lab_oracles/100000/masters/*`, `synthetic/ui_introspection/*`, `synthetic/validation_errors/02_missing_ledger_error.xml`), and audited read-only against live implementations under `moneycraft-target/{server,ui,desktop}/`. Zero `.exe` executions; zero `.lic` inspections; zero writes to read-only evidence or application/test source code.

---

## 1. Authorized Evidence Index

| Cite ID | Document / Oracle | Authoritative Scope |
|---|---|---|
| `DOC-KB` | `argon_workspace/KNOWLEDGE_BASE.md` | Synthesized REA `v0.7.0`, EGM `v0.6.0`, 28 Predefined Groups, 24 Predefined Voucher Types, Multi-GSTIN, 6-Tier GST Inheritance, Rel 7.2 Tobacco Deemed MRP, MCA Rule 3(1) Edit Log |
| `DOC-59` | `argon_workspace/59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md` | Gateway `C -> A/I/S`, `A -> A/I/S`, `H` (10 CoA Master Views), `Alt+C`, `Ctrl+Enter`, `Alt+D`, `Alt+Q`, `Alt+F1`, `F10`, `F12`, `Show More` / `Show Inactive` |
| `DOC-TPB` | `argon_workspace/TALLY_PARITY_BENCHMARK.md` | TallyPrime 7.2 Parity Pillars, Exact Fixed-Point Arithmetic (`BigDecimal` / `ExactDecimal`), Double-Entry & Master Integrity Rules |
| `REF-GRP` | `argon_workspace/reference_manuals/markdown/02_core_accounting_and_ux/ledgers-and-groups-in-tallyprime.md` + `set-up-party-ledger.md` | Account Group behaviour flags, 28 predefined groups, Ledger creation/alteration/deletion, Opening Balance, Bill-wise, Credit Period, Bank/GST/TDS setup |
| `REF-COA` | `argon_workspace/reference_manuals/markdown/02_core_accounting_and_ux/charts-of-accounts.md` | Chart of Accounts (`H`) hierarchical view, `Alt+F1` Detailed/Condensed, `F10: Other Master` multi-master switching, Multi-Masters |
| `REF-VT` | `argon_workspace/reference_manuals/markdown/02_core_accounting_and_ux/voucher-types-tally.md` | 24 predefined + custom Voucher Types, Automatic / Automatic (Manual Override) / Manual / Multi-user Auto / None numbering, Prefix/Suffix/Zero-Padding/Restart, Effective Dates, Narration |
| `REF-CC` | `argon_workspace/reference_manuals/markdown/02_core_accounting_and_ux/cost-categories.md` | Parallel Cost Categories (Revenue vs Non-Revenue flags, Primary Cost Category) & hierarchical Cost Centres |
| `REF-UOM` | `argon_workspace/reference_manuals/markdown/03_inventory_management/units-of-measurement.md` | Simple & Compound Units of Measure, GST UQC mapping, decimal places, immutability once transacted |
| `REF-ITEM` | `argon_workspace/reference_manuals/markdown/03_inventory_management/inventory__stock-item-management.md` | Stock Groups, Stock Categories, Stock Items, Alternate Units, 8 Costing / 4 Market Valuation methods, Batches/Mfg/Expiry, Multi-BOM, Opening Stock |
| `REF-GDN` | `argon_workspace/reference_manuals/markdown/03_inventory_management/inventory__godown-location.md` | Hierarchical Godowns/Locations, `Main Location` default protection, storage & third-party stock flags |
| `REF-PL` | `argon_workspace/reference_manuals/markdown/03_inventory_management/set-up-price-list.md` | Date-effective Price Levels & quantity-slab Price Lists (From / Less Than Qty, Rate, Discount %) |
| `REF-GST` | `argon_workspace/reference_manuals/markdown/04_statutory_gst_and_audit/india-gst__gst-master-setup.md` | Multi-GSTIN registrations (15-char Mod-36, 37 Indian states/UTs, Regular/Composition/ISD/SEZ, Periodicity, LUT/Bond, e-Invoice/EWB) |
| `REF-TDS` | `argon_workspace/reference_manuals/markdown/04_statutory_gst_and_audit/taxation-compliance__india-tds.md` | TDS Nature of Payment masters (194C/194J/194I/194H/194Q etc., PAN vs Sec 206AA 20% No-PAN, Single/Aggregate thresholds) |
| `REF-EL` | `argon_workspace/reference_manuals/markdown/04_statutory_gst_and_audit/edit-log-in-tallyprime-faq.md` | MCA Rule 3(1) Edit Log (`Alt+Q`), immutable version trail on Create/Alter/Delete, default `Show Altered Values Only` (`F12` toggle), version comparison |
| `ORACLE-MST` | `argon_workspace/windows_lab_oracles/synthetic/ui_introspection/{predefined_28_groups,predefined_24_voucher_types,predefined_currencies,predefined_godowns}.json` + `100000/masters/{06c_stock_items,06g_cost_categories,06h_cost_centres}.json` | Ground-truth live TallyPrime 1.1.7.2 predefined masters & golden master records |
| `ORACLE-VAL-02` | `argon_workspace/windows_lab_oracles/synthetic/validation_errors/02_missing_ledger_error.xml` | Ground-truth strict validation rejecting non-existent master references (`Spelling Error` / missing master rejection) |

---

## 2. Wave 2 Workflow Specifications (`WF-MST-001` – `WF-MST-018`)

---

### `WF-MST-001`: Accounting Masters — Account Groups Lifecycle (28 Predefined & Custom Hierarchy)
- **Evidence Citations**: `DOC-KB`, `REF-GRP`, `ORACLE-MST` (`predefined_28_groups.json`), `server/accounting/{web/AccountGroupController.java,service/AccountGroupService.java}`, `V002` (`mc_account_group`), `ui/features/masters/group-workbench.component.ts`, `desktop/ui/MastersWorkbenchPanel.java`
- **Trigger / Entry**:
  - Create: `Gateway -> C -> A -> G` (`/app/masters/groups?mode=create`; Swing `MASTER_CREATE:GROUP`)
  - Alter: `Gateway -> A -> A -> G` (`/app/masters/groups?mode=alter`; Swing `MASTER_ALTER:GROUP`)
  - Inline: `Alt+C` / `Ctrl+Enter` from Group `Under` or Ledger `Under` field
- **Preconditions**: Active company open; company seeded with all 28 predefined TallyPrime 7.2 groups (15 primary + 13 sub-groups, `is_system_group = true`); user holds `master.create`/`master.alter`/`master.delete` permission.
- **Exact Keyboard & Process Flow**:
  1. In **Create** mode, focus lands on `Name`; in **Alter** mode, operator picks an existing group from the filterable list (`ArrowUp/Down` + `Enter`) and form hydrates with optimistic concurrency `versionNo`/`ETag`.
  2. `Enter` advances sequentially across:
     - `Name` (required, case-insensitive unique per company; **read-only** when altering any of the 28 predefined system groups)
     - `Alias` (optional code badge)
     - `Under` (strict searchable combobox: `Primary` or parent Account Group; supports `Alt+C` inline group creation & `Ctrl+Enter` inline alter; **locked on predefined system groups**)
     - `Nature of Group` (`ASSETS`, `LIABILITIES`, `INCOME`, `EXPENSES` — editable only when `Under = Primary`; inherited automatically from parent otherwise; **locked on predefined system groups**)
     - `Does it affect gross profits?` (relevant for `INCOME` / `EXPENSES` primary groups; **locked on predefined system groups**)
     - `Group behaves like a sub-ledger` (`behavesLikeSubledger`)
     - `Nett Debit/Credit Balances for reporting` (`netDebitCreditForReporting`)
     - `Used for calculation (taxes & discounts)` (`usedForCalculation`)
     - `Method to allocate when used in purchase invoice` (`NOT_APPLICABLE`, `APPROPRIATE_BY_QTY`, `APPROPRIATE_BY_VALUE`)
     - Statutory / Schedule III defaults: `Schedule III Line Code`, `Default HSN/SAC`, `Default GST Rate %` (Tier-4 GST inheritance)
  3. Press `Ctrl+A` (or `Enter` on final field -> Accept `Y/Enter`) -> `POST /api/v1/companies/{cid}/account-groups` or `PUT /api/v1/companies/{cid}/account-groups/{groupId}` with `If-Match: "v{versionNo}"` and `Idempotency-Key`.
  4. Press `Alt+D` in Alter mode -> confirmation prompt -> `DELETE /api/v1/companies/{cid}/account-groups/{groupId}`.
  5. Press `Alt+Q` in Alter mode -> opens immutable MCA Edit Log (`ACCOUNT_GROUP`) showing redline diffs.
- **Validations & Negative Paths**:
  - **System Group Protection**: Renaming, re-parenting, changing `nature`/`affectsGrossProfit`, or deleting ANY of the 28 predefined system groups MUST fail with `422 Unprocessable Entity` (`MC-ACC-SYSTEM-GROUP-PROTECTED`).
  - **Hierarchy Cycle Guard**: Selecting self or any descendant as `parentGroupId` MUST fail with `422` (`MC-ACC-GROUP-CYCLE`).
  - **Reference Delete Guard**: Deleting a custom group that has child sub-groups or assigned ledgers MUST fail with `409 Conflict` (`MC-ACC-GROUP-IN-USE`).
  - **Duplicate Name**: Case-insensitive duplicate name within same company returns `409 Conflict` (`MC-ACC-GROUP-DUPLICATE`).
  - **Optimistic Concurrency**: Stale `If-Match` / `versionNo` returns `412 Precondition Failed` (`MC-CONCURRENCY-STALE-VERSION`).
- **Expected Output**: Group persisted with updated `master_seq_id`/`alter_id`/`version_no`, CoA tree refreshed, MCA Edit Log version appended (`CREATE`/`ALTER`/`DELETE`).

---

### `WF-MST-002`: Accounting Masters — Ledgers Lifecycle (Party, Bank, Cash, Tax, Revenue & Expense)
- **Evidence Citations**: `DOC-KB`, `REF-GRP`, `server/accounting/{web/LedgerController.java,service/LedgerService.java,dto/LedgerDtos.java}`, `V002` (`mc_ledger`), `ui/features/masters/ledger-workbench.component.ts`, `desktop/ui/MastersWorkbenchPanel.java`
- **Trigger / Entry**:
  - Create: `Gateway -> C -> A -> L` (`/app/masters/ledgers?mode=create`; Swing `MASTER_CREATE:LEDGER`)
  - Alter: `Gateway -> A -> A -> L` (`/app/masters/ledgers?mode=alter`; Swing `MASTER_ALTER:LEDGER`)
  - Inline: `Alt+C` / `Ctrl+Enter` from Voucher Entry or Master screens
- **Preconditions**: Active company open; 28 predefined groups + system ledgers `Cash` (`Cash-in-Hand`) and `Profit & Loss A/c` (`Primary`) exist.
- **Exact Keyboard & Process Flow**:
  1. Enter `Name` (unique per company; read-only for system `Cash` / `Profit & Loss A/c`) and optional `Alias`.
  2. Select `Under` Account Group via strict searchable combobox (`Alt+C` inline group creation; `Ctrl+Enter` inline group alter). Group lineage dynamically drives contextual sections:
     - **Party Groups (`Sundry Debtors`, `Sundry Creditors`)**: `Maintain balances bill-by-bill`, `Default credit period (days)`, `Check for credit days during voucher entry`, `Credit Limit (exact BigDecimal)`, `Mailing Name`, `Mailing Address`, `State / UT` (37 Indian states), `Pincode`, `GST Registration Type` (`REGULAR`, `COMPOSITION`, `UNREGISTERED`, `CONSUMER`, `SEZ`, `OVERSEAS`), `GSTIN / UIN` (15-char Mod-36 validated + state-code prefix match), `PAN` (10-char `[A-Z]{5}[0-9]{4}[A-Z]`), `MSME Registration Type` & `UDYAM No`, `Price Level`.
     - **Non-Party Accounts with F12 `billWiseForNonTradingAccounts = true`**: MUST allow enabling and persisting `maintainBalancesBillByBill = true`.
     - **Bank Groups (`Bank Accounts`, `Bank OCC A/c`, `Bank OD A/c`)**: `A/c Holder Name`, `Account Number` (encrypted via Tink SIV/GCM at rest; **updating unrelated fields MUST preserve existing stored account number when masked/unchanged!**), `IFSC Code`, `SWIFT Code`, `Bank Name`, `Branch`, `UPI ID`, `Enable Cheque Printing`.
     - **Duties & Taxes (`Duties & Taxes`)**: `Type of Duty/Tax` (`GST`, `TDS`, `TCS`, `OTHERS`), `Tax Head` (`CGST`, `SGST_UTGST`, `IGST`, `CESS`), `Percentage of Calculation`, `Rounding Method` & `Rounding Limit`.
     - **Revenue / Expense / Direct / Indirect Ledgers**: `Cost Centres are applicable`, `GST Applicability` (`APPLICABLE`/`NOT_APPLICABLE`/`UNDEFINED`), `Type of Supply` (`GOODS`/`SERVICES`/`CAPITAL_GOODS`), `HSN/SAC`, `GST Rate %`, `Cess Rate %`, `Is RCM Applicable`, `Is TDS Applicable`, `TDS Nature of Payment` (loaded live from `/tds/natures`), `Lower TDS Certificate No / Rate / Validity`, `Include in Assessable Value Calculation` (`appropriationBasis`).
     - **Multi-Currency Ledgers**: Optional `Currency` selector (defaults to company base currency; selectable from `/currencies` when multi-currency enabled).
  3. Enter `Opening Balance` (exact fixed-point string / `BigDecimal`, validated against company `currency_scale`, never float/double) + `Dr / Cr` side (defaulting to group nature convention: `DR` for Assets/Expenses, `CR` for Liabilities/Income). If bill-wise + non-zero opening balance, support opening bill-wise breakup.
  4. Accept via `Ctrl+A` -> `POST /ledgers` or `PUT /ledgers/{id}` with `If-Match`.
  5. Delete via `Alt+D` -> `DELETE /ledgers/{id}`. Edit Log via `Alt+Q` -> `/edit-log/LEDGER/{id}/versions`.
- **Validations & Negative Paths**:
  - **System Ledger Protection**: Renaming, re-grouping, or deleting system ledgers (`Cash`, `Profit & Loss A/c`) MUST fail with `422` (`MC-ACC-SYSTEM-LEDGER-PROTECTED`).
  - **Referenced Ledger Delete Guard**: Deleting a ledger referenced by any posted/draft/cancelled voucher entry, opening bill, or BOM cost rule MUST fail with `409 Conflict` (`MC-ACC-LEDGER-IN-USE`).
  - **Statutory Format Guards**: Invalid 15-char GSTIN Mod-36 checksum or state-code mismatch returns `422` (`MC-ACC-LEDGER-GSTIN-INVALID`); invalid PAN regex returns `422` (`MC-ACC-LEDGER-PAN-INVALID`); negative or excess-scale opening balance returns `422`.
  - **Encrypted Field Non-Destruction**: Altering a Bank ledger's name, branch, or opening balance without re-entering the masked `accountNumber` MUST preserve `bank_account_siv` and `bank_details_gcm` (NEVER overwrite with `NULL`!).
- **Expected Output**: Ledger persisted with exact `BigDecimal` opening balance, updated Trial Balance opening totals (and opening difference banner if `DR != CR`), full field round-trip on GET, and MCA Edit Log entry.

---

### `WF-MST-003`: Accounting Masters — Multi-Currency & Date-Effective Rates of Exchange
- **Evidence Citations**: `DOC-KB`, `DOC-59 §2.3`, `ORACLE-MST` (`predefined_currencies.json`), `server/accounting/{web/CurrencyForexController.java,service/CurrencyForexService.java,dto/CurrencyForexDtos.java}`, `V004` (`mc_currency`, `mc_forex_rate`), `ui/features/masters/currency-workbench.component.ts`, `desktop/ui/MastersWorkbenchPanel.java`
- **Trigger / Entry**:
  - Currency: `Gateway -> C/A -> A -> C` (`/app/masters/currencies?mode=create|alter`; Swing `MASTER_CREATE|ALTER:CURRENCY`)
  - Rates of Exchange: `Gateway -> C/A -> A -> R` (`/app/masters/currencies?mode=create|alter&tab=rates`; Swing `MASTER_CREATE|ALTER:FOREX_RATES`)
- **Preconditions**: Active company open with seeded base currency (e.g., `INR`, symbol `₹`, `is_base_currency = true`).
- **Exact Keyboard & Process Flow**:
  1. **Currency Master**: Enter `ISO Code` (3 uppercase letters, e.g., `USD`, `EUR`, `AED`), `Symbol` (`$`, `€`), `Formal Name`, `Decimal Places` (`0..4`), `Decimal Symbol` (`Paise`/`Cents`), `Show amounts in millions`, `Suffix symbol to amount`, `Add space between amount and symbol`. Accept with `Ctrl+A` -> `POST/PUT /currencies`.
  2. **Rates of Exchange Tab (`?tab=rates`)**: Select foreign currency via strict combobox (`Alt+C` creates new currency inline; base currency excluded), enter `Effective Date`, `Standard Rate` (`> 0`), `Selling Rate` (optional `> 0`), `Buying Rate` (optional `> 0`) in exact fixed-point decimals -> `POST /currencies/{currencyId}/rates` (upsert by `(currency_id, effective_date)`).
  3. **Delete (`Alt+D`)**: `DELETE /currencies/{currencyId}` (for unused non-base currency) or `DELETE /currencies/{currencyId}/rates/{rateId}` (for forex rate row).
  4. **Edit Log (`Alt+Q`)**: View MCA Edit Log versions for `CURRENCY`.
- **Validations & Negative Paths**:
  - Base currency (`is_base_currency = true`) ISO code & deletion MUST be rejected (`422 MC-ACC-BASE-CURRENCY-IMMUTABLE`).
  - Recording a forex rate against the company's base currency MUST be rejected (`422 MC-ACC-FOREX-BASE-CURRENCY`).
  - Zero or negative forex rates MUST be rejected (`422`).
  - Deleting a currency referenced by ledgers, price lists, or vouchers MUST be rejected (`409 Conflict`).
- **Expected Output**: Currency and date-effective forex rates persisted with exact `BigDecimal` precision and audited in `MC-AUDIT-2` + MCA Edit Log.

---

### `WF-MST-004`: Accounting Masters — Cost Categories & Hierarchical Cost Centres
- **Evidence Citations**: `DOC-KB`, `REF-CC`, `ORACLE-MST` (`06g_cost_categories.json`, `06h_cost_centres.json`), `server/accounting/{web/CostMasterController.java,service/CostCentreService.java,dto/CostMasterDtos.java}`, `V004` (`mc_cost_category`, `mc_cost_centre`), `ui/features/masters/cost-centre-workbench.component.ts`, `desktop/ui/MastersWorkbenchPanel.java`
- **Trigger / Entry**:
  - Cost Category: `Gateway -> C/A -> A -> Y` (`/app/masters/cost-centres?mode=create|alter&tab=categories`; Swing `MASTER_CREATE|ALTER:COST_CATEGORY`)
  - Cost Centre: `Gateway -> C/A -> A -> O` (`/app/masters/cost-centres?mode=create|alter`; Swing `MASTER_CREATE|ALTER:COST_CENTRE`)
- **Preconditions**: Active company with `costCentresEnabled = true` (if disabled, Gateway/Masters Hub prompts `Enable Cost Centres? Y/N` and updates F11 before opening). Seeded `Primary Cost Category` (`is_primary_category = true`).
- **Exact Keyboard & Process Flow**:
  1. **Cost Category**: Enter `Name`, `Allocate revenue items` (`allocateRevenueItems`), `Allocate non-revenue items` (`allocateNonRevenueItems`). Accept `Ctrl+A` -> `POST/PUT /cost-categories`. Delete `Alt+D` -> `DELETE /cost-categories/{id}`. Edit Log `Alt+Q`.
  2. **Cost Centre**: Select `Category` (from live `/cost-categories`), enter `Name`, `Alias`, select `Under` (`Primary` or parent Cost Centre **filtered strictly to the selected Category**, excluding self/descendants on alter; supports `Alt+C`/`Ctrl+Enter`). Accept `Ctrl+A` -> `POST/PUT /cost-centres`. Delete `Alt+D` -> `DELETE /cost-centres/{id}`. Edit Log `Alt+Q`.
- **Validations & Negative Paths**:
  - Parent Cost Centre in a DIFFERENT Cost Category MUST be filtered out in UI and rejected by server (`422 MC-ACC-COSTCENTRE-CAT-MISMATCH`).
  - Hierarchy cycle (self/descendant parent) rejected (`422 MC-ACC-COSTCENTRE-CYCLE`).
  - `Primary Cost Category` cannot be deleted or renamed to break system identity (`422`).
  - Deleting a Cost Category with child Cost Centres, or a Cost Centre with children or voucher cost allocations, rejected (`409 Conflict`).
- **Expected Output**: Parallel Cost Categories & hierarchical Cost Centres persisted and immediately selectable in Voucher Cost Allocation popovers (`Alt+C` / `Ctrl+Enter`).

---

### `WF-MST-005`: Accounting Masters — Voucher Types (24 Predefined & Custom) & Numbering Series
- **Evidence Citations**: `DOC-KB`, `REF-VT`, `ORACLE-MST` (`predefined_24_voucher_types.json`), `server/accounting/{web/VoucherTypeController.java,service/VoucherTypeService.java,dto/VoucherTypeDtos.java}`, `V002` (`mc_voucher_type`, `mc_number_series`), `ui/features/masters/voucher-type-workbench.component.ts`, `desktop/ui/MastersWorkbenchPanel.java`
- **Trigger / Entry**:
  - Create: `Gateway -> C -> A -> V` (`/app/masters/voucher-types?mode=create`; Swing `MASTER_CREATE:VOUCHER_TYPE`)
  - Alter: `Gateway -> A -> A -> V` (`/app/masters/voucher-types?mode=alter`; Swing `MASTER_ALTER:VOUCHER_TYPE`)
- **Preconditions**: Active company seeded with all 24 predefined TallyPrime 7.2 voucher types (`Contra`, `Payment`, `Receipt`, `Journal`, `Sales`, `Purchase`, `Credit Note`, `Debit Note`, `Sales Order`, `Purchase Order`, `Delivery Note`, `Receipt Note`, `Rejections In`, `Rejections Out`, `Stock Journal`, `Physical Stock`, `Material In`, `Material Out`, `Job Work In Order`, `Job Work Out Order`, `Payroll`, `Attendance`, `Memorandum`, `Reversing Journal`).
- **Exact Keyboard & Process Flow**:
  1. In Create mode (`?mode=create`), form opens blank (NOT pre-selecting the first predefined type!). In Alter mode (`?mode=alter`), operator selects a voucher type to alter.
  2. Configure core attributes:
     - `Name` (read-only on predefined system types), `Abbreviation`, `Select Type of Voucher` (`parentVoucherTypeId` / `category`, locked on predefined types)
     - `Method of Voucher Numbering`: `AUTOMATIC`, `AUTOMATIC_MANUAL_OVERRIDE`, `MANUAL`, `MULTI_USER_AUTO`, `NONE`
     - `Numbering Behaviour / Advanced Number Series` (`mc_number_series`): `Starting Number`, `Width of Numerical Part` (`minWidth`), `Prefill with Zero`, `Prefix`, `Suffix`, `Restart Numbering Periodicity` (`YEARLY`, `MONTHLY`, `DAILY`, `NEVER`), optional `GST Registration (Multi-GSTIN)` binding
     - `Prevent Duplicates`, `Use Effective Dates for Vouchers` (`useEffectiveDates`), `Provide Narrations for Each Ledger in Voucher` (`allowNarrationPerLedger`), `Allow Zero-Valued Transactions`, `Make this Voucher Type Optional by Default`, `Print Voucher After Saving`, `Use as a Manufacturing Journal` (`isManufacturingJournal`), `Default Entry Mode` (`DOUBLE_ENTRY`, `SINGLE_ENTRY`, `ITEM_INVOICE`, `ACCOUNTING_INVOICE`, `AS_VOUCHER`), `Approval Policy` (`NONE`, `OPTIONAL`, `REQUIRED_4_EYES`).
  3. Accept `Ctrl+A` -> `POST/PUT /voucher-types` + `PUT /voucher-types/{id}/number-series`.
  4. Delete `Alt+D` -> `DELETE /voucher-types/{id}` (custom unused types only).
  5. Edit Log `Alt+Q` -> `/edit-log/VOUCHER_TYPE/{id}/versions`.
- **Validations & Negative Paths**:
  - Predefined 24 system voucher types MUST NOT be renamed, re-categorized, or deleted (`422 MC-ACC-SYSTEM-VOUCHER-TYPE-PROTECTED` + DB trigger `trg_mc_voucher_type_protect_system`).
  - Custom voucher type referenced by existing vouchers MUST NOT be deleted (`409 Conflict`).
  - `minWidth` out of range or `startingNumber < 1` rejected (`422`).
- **Expected Output**: Voucher type and its active `mc_number_series` persisted; `GET /vouchers/next-number` immediately reflects updated prefix/suffix/zero-padding/restart rules.

---

### `WF-MST-006`: Inventory Masters — Stock Groups & Parallel Stock Categories
- **Evidence Citations**: `DOC-KB`, `REF-ITEM`, `server/inventory/{web/InventoryMasterController.java,service/InventoryMasterService.java,dto/InventoryMasterDtos.java}`, `V005` (`mc_stock_group`, `mc_stock_category`), `ui/features/inventory/stock-group-workbench.component.ts`, `desktop/ui/MastersWorkbenchPanel.java`
- **Trigger / Entry**:
  - Stock Group: `Gateway -> C/A -> I -> G` (`/app/inventory/stock-groups?mode=create|alter`; Swing `MASTER_CREATE|ALTER:STOCK_GROUP`)
  - Stock Category: `Gateway -> C/A -> I -> C` (`/app/inventory/stock-groups?mode=create|alter&tab=categories`; Swing `MASTER_CREATE|ALTER:STOCK_CATEGORY`)
- **Preconditions**: Active company with `maintainInventory = true`.
- **Exact Keyboard & Process Flow**:
  1. **Stock Group**: Enter `Name`, `Alias`, `Under` (`Primary` or parent Stock Group — excluding self/descendants on alter), `Should quantities of items be added?`, inherited GST Tier-3 defaults (`HSN/SAC Code`, `GST Rate %`, `Cess Rate %`). Accept `Ctrl+A` -> `POST/PUT /stock-groups`.
  2. **Stock Category (`?tab=categories`)**: Enter `Name`, `Alias`, `Under` (`Primary` or parent Stock Category — excluding self/descendants on alter). Accept `Ctrl+A` -> `POST/PUT /stock-categories`.
  3. **Delete (`Alt+D`)**: `DELETE /stock-groups/{id}` or `DELETE /stock-categories/{id}`.
  4. **Edit Log (`Alt+Q`)**: `/edit-log/STOCK_GROUP/{id}/versions` or `/edit-log/STOCK_CATEGORY/{id}/versions`.
- **Validations & Negative Paths**:
  - Self-parent or ancestor-descendant cycle rejected (`422 MC-INV-STOCKGROUP-CYCLE` / `MC-INV-STOCKCATEGORY-CYCLE`).
  - Deleting a Stock Group or Stock Category with child groups/categories or assigned Stock Items rejected (`409 Conflict`).
- **Expected Output**: Stock Group/Category persisted with materialized `tree_path`; Stock Items under the Stock Group automatically inherit HSN/SAC & GST rate in Tier-3 GST computation.

---

### `WF-MST-007`: Inventory Masters — Units of Measure (Simple & Compound UOMs)
- **Evidence Citations**: `DOC-KB`, `REF-UOM`, `server/inventory/{web/InventoryMasterController.java,service/InventoryMasterService.java,dto/InventoryMasterDtos.java}`, `V005` (`mc_uom`), `ui/features/inventory/uom-workbench.component.ts`, `desktop/ui/MastersWorkbenchPanel.java`
- **Trigger / Entry**: `Gateway -> C/A -> I -> U` (`/app/inventory/uoms?mode=create|alter`; Swing `MASTER_CREATE|ALTER:UOM`)
- **Preconditions**: Active company with `maintainInventory = true`.
- **Exact Keyboard & Process Flow**:
  1. Select `Type`: `SIMPLE` or `COMPOUND` (`Backspace` / `Tab` back to Type field as in TallyPrime).
  2. **Simple UOM**: Enter `Symbol` (e.g., `Nos`, `Box`, `Kg`), `Formal Name` (`Numbers`, `Kilograms`), `Unit Quantity Code (UQC)` (GST HSN summary code, e.g., `NOS`, `KGS`, `PCS`, `BOX`), `Number of decimal places` (`0..6`).
  3. **Compound UOM**: Select `First Unit` (Simple UOM, e.g., `Box`), `Conversion of` (exact positive decimal, e.g., `12`), `Second Unit` (Simple UOM distinct from First Unit, e.g., `Nos`) -> auto-composes symbol `Box of 12 Nos`.
  4. Accept `Ctrl+A` -> `POST/PUT /uoms`. Delete `Alt+D` -> `DELETE /uoms/{id}`. Edit Log `Alt+Q` -> `/edit-log/UOM/{id}/versions`.
- **Validations & Negative Paths**:
  - Duplicate UOM symbol within company rejected (`409`).
  - Compound UOM where `firstUomId == secondUomId`, non-simple constituents, or `conversionFactor <= 0` rejected (`422`).
  - **Transacted UOM Guard**: Altering `uomType`, `conversionFactor`, `firstUomId`, or `secondUomId` of a UOM referenced by transacted Stock Items (or deleting a UOM referenced by any Stock Item or Compound UOM) MUST fail (`409`/`422`).
- **Expected Output**: Simple or Compound UOM persisted; GST UQC code propagated to GSTR-1 Table 12 HSN Summary.

---

### `WF-MST-008`: Inventory Masters — Godowns / Locations Hierarchy
- **Evidence Citations**: `DOC-KB`, `REF-GDN`, `ORACLE-MST` (`predefined_godowns.json`), `server/inventory/{web/InventoryMasterController.java,service/InventoryMasterService.java}`, `V005` (`mc_godown`), `ui/features/inventory/godown-workbench.component.ts`, `desktop/ui/MastersWorkbenchPanel.java`
- **Trigger / Entry**: `Gateway -> C/A -> I -> D` (`/app/inventory/godowns?mode=create|alter`; Swing `MASTER_CREATE|ALTER:GODOWN`)
- **Preconditions**: Active company with `maintainInventory = true`; seeded default `Main Location` (`is_system_godown = true`).
- **Exact Keyboard & Process Flow**:
  1. Enter `Name` (**read-only** for `Main Location`), `Alias`, `Under` (`Primary` or parent Godown excluding self/descendants), `Address`.
  2. Set storage behaviour flags: `Allow storage of materials`, `Our stock with third party`, `Third party stock with us`.
  3. Accept `Ctrl+A` -> `POST/PUT /godowns`. Delete `Alt+D` -> `DELETE /godowns/{id}`. Edit Log `Alt+Q` -> `/edit-log/GODOWN/{id}/versions`.
- **Validations & Negative Paths**:
  - **Main Location Protection**: `Main Location` (`is_system_godown = true`) MUST NOT be renamed, deactivated (`active = false`), or deleted (`422 MC-INV-SYSTEM-GODOWN-PROTECTED`).
  - Self/descendant parent cycle rejected (`422 MC-INV-GODOWN-CYCLE`).
  - Deleting a Godown with child godowns, opening stock, or voucher inventory allocations rejected (`409 Conflict`).
- **Expected Output**: Hierarchical Godown persisted with materialized `tree_path`; selectable in Stock Item opening stock & Voucher Godown/Batch allocation popovers.

---

### `WF-MST-009`: Inventory Masters — Stock Items Lifecycle (Alternate UOM, 8 Valuation Methods, Tobacco Deemed MRP, Batches & Opening Stock)
- **Evidence Citations**: `DOC-KB`, `REF-ITEM`, `ORACLE-MST` (`06c_stock_items.json`), `server/inventory/{web/InventoryMasterController.java,service/InventoryMasterService.java,dto/InventoryMasterDtos.java}`, `V005` (`mc_stock_item`, `mc_stock_batch`), `ui/features/inventory/stock-item-workbench.component.ts`, `desktop/ui/MastersWorkbenchPanel.java`
- **Trigger / Entry**: `Gateway -> C/A -> I -> I` (`/app/inventory/stock-items?mode=create|alter`; Swing `MASTER_CREATE|ALTER:STOCK_ITEM`)
- **Preconditions**: Active company with `maintainInventory = true` and at least one UOM (or inline `Alt+C` creation).
- **Exact Keyboard & Process Flow**:
  1. **Identity**: `Name` (required, unique), `Alias`, `Part No.`, `Description`.
  2. **Classification & Units**:
     - `Under` Stock Group (`Alt+C`/`Ctrl+Enter`; auto-fills blank HSN & GST Rate from Stock Group)
     - `Category` Stock Category (`Alt+C`/`Ctrl+Enter`)
     - `Units` Base UOM (`Alt+C`/`Ctrl+Enter`; **immutable once any inventory voucher references this item**)
     - Optional `Alternate Units` (`Alt+C`/`Ctrl+Enter`) + exact conversion ratio `Where (Den) <AltUOM> = (Num) <BaseUOM>` (`> 0`).
  3. **Batches & Valuation**:
     - `Maintain in batches` -> conditionally unlocks `Track date of manufacturing` & `Use expiry dates`
     - `Costing Method` (all 8 TallyPrime methods: `AVG_COST`, `FIFO`, `FIFO_PERPETUAL`, `LIFO_ANNUAL`, `LIFO_PERPETUAL`, `LAST_PURCHASE_COST`, `STD_COST`, `AT_ZERO_COST`)
     - `Market Valuation Method` (`AVG_PRICE`, `LAST_SALE_PRICE`, `STD_PRICE`, `AT_ZERO_PRICE`)
     - `Std. Cost` & `Std. Selling Price` (exact fixed-point decimals).
  4. **Statutory GST & Rel 7.2 Tobacco Deemed MRP**:
     - `GST Applicability`, `Type of Supply` (`GOODS`/`SERVICES`/`CAPITAL_GOODS`), `HSN/SAC Code`, `GST Rate %`, `Cess Rate %`, `Cess / Unit`
     - `Tobacco / Retail Sale Price (MRP) Item` (`isTobaccoMrpItem`) -> conditionally unlocks mandatory `MRP / Unit (₹)` (`> 0`) for Rel 7.2 Deemed MRP valuation (`Assessable = MRP / (1 + GST%)`)
     - `Default Sales Ledger` & `Default Purchase Ledger` (`Alt+C`/`Ctrl+Enter`).
  5. **Opening Stock**: `Quantity`, `Rate` (auto-computes exact `Value = Quantity × Rate` via `ExactDecimal`/`BigDecimal`), editable `Value`, `Opening Godown` (`Alt+C`/`Ctrl+Enter`), plus `Opening Batch Name`, `Mfg. Date`, `Expiry Date` when `maintainInBatches = true`.
  6. **BOM**: `Set / Alter Components (BOM)` opens `WF-MST-010`.
  7. Accept `Ctrl+A` -> `POST/PUT /stock-items`. Delete `Alt+D` -> `DELETE /stock-items/{id}`. Edit Log `Alt+Q` -> `/edit-log/STOCK_ITEM/{id}/versions`.
- **Validations & Negative Paths**:
  - **Transacted Base UOM Lock**: Changing `baseUomId` (or `alternateUomId` conversion) after inventory voucher movements exist MUST fail with `422` (`MC-INV-ITEM-UOM-LOCKED`).
  - **Tobacco Deemed MRP Guard**: `isTobaccoMrpItem = true` with missing, zero, or negative `mrpPerUnit` MUST fail with `422`.
  - **Batch Dates Guard**: `openingExpiryDate < openingMfgDate` rejected (`422`).
  - **Referenced Delete Guard**: Stock Item referenced by any voucher allocation, BOM component, or Price List tier MUST NOT be deleted (`409 Conflict`).
  - **Atomicity with Staged BOM**: If creating a Stock Item + staged BOM fails on the BOM step, UI MUST transition `editingId` to the created item (never leave `editingId = null` so a retry doesn't collide on duplicate Stock Item creation).
- **Expected Output**: Stock Item (and opening batch row when batched) persisted; valuation reports (`Stock Summary`, `Godown Summary`, `Batch Ageing`) immediately reflect opening qty/value.

---

### `WF-MST-010`: Inventory Masters — Multi-Component Bills of Materials (BOM)
- **Evidence Citations**: `DOC-KB`, `REF-ITEM`, `server/inventory/{web/InventoryMasterController.java,service/InventoryMasterService.java,dto/InventoryMasterDtos.java}`, `V005` (`mc_bom`, `mc_bom_component`), `ui/features/inventory/stock-item-workbench.component.ts`, `desktop/ui/MastersWorkbenchPanel.java`
- **Trigger / Entry**:
  - Web: `Set / Alter BOM` button inside `StockItemWorkbenchComponent`
  - Swing: `Gateway -> C/A -> I -> B` (`MASTER_CREATE|ALTER:BOM`) or inside Stock Item form
- **Preconditions**: Active company with `maintainInventory = true`; finished Stock Item & component Stock Items exist (or created inline via `Alt+C`).
- **Exact Keyboard & Process Flow**:
  1. Select existing BOM variant pill or `+ New BOM Variant`.
  2. Enter `Name of BOM` (unique per finished Stock Item) and `Unit of Manufacture` (`> 0` exact decimal).
  3. Add component rows: `Role` (`COMPONENT`, `CO_PRODUCT`, `BY_PRODUCT`, `SCRAP`), `Item` (strict combobox with `Alt+C`/`Ctrl+Enter`; self-recursion forbidden), `Godown`, `Quantity` (`> 0`), `Cost Allocation %` (for Co-Product/By-Product/Scrap).
  4. Optional `Additional Cost Rules` (Power, Direct Wages, Overheads): `Expense Ledger` (`Alt+C`/`Ctrl+Enter`), `Calculation Basis` (`PERCENTAGE` / `FIXED_AMOUNT`), `Rate or Amount`.
  5. Save via `Ctrl+A` (modal scope) -> `POST/PUT /boms`. Delete via `Alt+D` -> `DELETE /boms/{bomId}`. Edit Log `Alt+Q`.
- **Validations & Negative Paths**:
  - Finished item cannot reference itself as a component (direct or transitive BOM recursion rejected `422`).
  - At least 1 valid `COMPONENT` row with `quantity > 0` required.
  - Deleting a BOM referenced by posted Manufacturing Journals rejected (`409 Conflict`).
- **Expected Output**: BOM persisted and selectable in Manufacturing Journal (`Alt+F7`) + `/vouchers/manufacturing-preview`.

---

### `WF-MST-011`: Inventory Masters — Date-Effective Price Levels & Quantity-Slab Price Lists
- **Evidence Citations**: `DOC-KB`, `REF-PL`, `server/inventory/{web/InventoryMasterController.java,service/InventoryMasterService.java,dto/InventoryMasterDtos.java}`, `V005` (`mc_price_list`, `mc_price_list_tier`), `ui/features/inventory/price-list-workbench.component.ts`, `desktop/ui/MastersWorkbenchPanel.java`
- **Trigger / Entry**: `Gateway -> C/A -> I -> L/P` (`/app/inventory/price-lists?mode=create|alter`; Swing `MASTER_CREATE|ALTER:PRICE_LIST`)
- **Preconditions**: Active company with `maintainInventory = true` & `multiplePriceLevelsEnabled = true` (Gateway/Hub prompts F11 enablement if inactive).
- **Exact Keyboard & Process Flow**:
  1. Enter `Price Level Name` (e.g., `Wholesale`, `Dealer`, `Retail`), `Applicable From` date, and `Currency Code`.
  2. Add slab rows: `Stock Item` (`Alt+C`/`Ctrl+Enter`), `From Qty` (`>= 0`), `Less Than Qty` (blank = infinity, or `> From Qty`), `Rate` (exact fixed-point `>= 0`), `Discount %` (`0..100`).
  3. Accept `Ctrl+A` -> `POST/PUT /price-lists`.
  4. Delete `Alt+D` -> `DELETE /price-lists/{id}`. Edit Log `Alt+Q`.
  5. Verify live rate lookup via `GET /price-lists/lookup?priceLevelName=...&stockItemId=...&qty=...&asOfDate=...` (matching canonical server query param names across Web AND Swing!).
- **Validations & Negative Paths**:
  - `lessThanQty <= fromQty` or overlapping quantity slabs for the same `(priceLevel, effectiveFrom, stockItem)` rejected (`422`).
  - `discountPct < 0` or `> 100` rejected (`422`).
- **Expected Output**: Date-effective tiered Price List persisted; Sales Invoices for parties assigned that `Price Level` auto-populate exact rate & discount %.

---

### `WF-MST-012`: Statutory Masters — Multi-GSTIN Date-Effective Registrations
- **Evidence Citations**: `DOC-KB`, `REF-GST`, `server/statutory/{web/GstStatutoryController.java,service/StatRulePackAndGstMasterService.java,dto/StatutoryDtos.java}`, `V006` (`mc_gst_registration`), `ui/features/statutory/gst-registration-workbench.component.ts`, `desktop/ui/MastersWorkbenchPanel.java`
- **Trigger / Entry**: `Gateway -> C/A -> S -> G` (`/app/statutory/gst-registrations?mode=create|alter`; Swing `STATUTORY_CREATE|ALTER:GST_REGISTRATIONS`)
- **Preconditions**: Active company with `gstEnabled = true`.
- **Exact Keyboard & Process Flow**:
  1. Enter `Registration Name` (e.g., `Tamil Nadu Head Office`, `Karnataka Branch`), `State / UT` (37 Indian states/UTs — auto-synced with GSTIN prefix `01..38`), `GSTIN (15-char)` (Mod-36 checksum verified live + PAN extracted), `Registration Type` (`REGULAR`, `COMPOSITION`, `ISD`, `SEZ`), `GSTR-1 Periodicity` (`MONTHLY`, `QUARTERLY`), `Applicable From` (`effectiveFrom`), optional `Effective To` (`effectiveTo`).
  2. Configure Export & Portal Rules: `LUT / Bond No.`, `LUT Valid From / To`, `e-Invoice Applicable` + `e-Invoice Applicable From`, `e-Way Bill Applicable` + `e-Way Bill Threshold (₹)`, `Default HSN/SAC` & `Default GST Rate %` (Tier-6 Company Registration fallback), `Primary / Default Company GSTIN` (`isDefault`/`isPrimary`), `Active` status.
  3. Accept `Ctrl+A` -> `POST/PUT /gst/registrations` with `If-Match`.
  4. Delete `Alt+D` -> `DELETE /gst/registrations/{id}` (guarded against sole default & referenced vouchers/number-series/IMS).
  5. Edit Log `Alt+Q` -> `/edit-log/GST_REGISTRATION/{id}/versions`.
- **Validations & Negative Paths**:
  - Invalid 15-char GSTIN Mod-36 checksum or `gstin.substring(0,2) != stateCode` rejected (`422`).
  - Duplicate active GSTIN within same company rejected (`409`).
  - Unchecking `isDefault` on the sole default registration MUST be rejected (`422`) so a GST-enabled company never has zero default GSTINs.
  - `effectiveTo < effectiveFrom` rejected (`422`).
  - State names MUST resolve cleanly across all 37 Indian states/UTs (NEVER `"State-07"` / `"State 07"`).
  - Server RFC 9457 ProblemDetail error MUST be displayed verbatim in UI (never swallowed into a generic string).
- **Expected Output**: Multi-GSTIN registration persisted with full field round-trip (including `effectiveTo` and real state name), audited in MCA Edit Log, and selectable in GSTR-1/3B/IMS/Voucher screens.

---

### `WF-MST-013`: Statutory Masters — TDS Nature of Payment Lifecycle
- **Evidence Citations**: `DOC-KB`, `REF-TDS`, `server/statutory/{web/TdsStatutoryController.java,service/TdsAndEditLogService.java,dto/StatutoryDtos.java}`, `V006` (`mc_tds_nature`), `ui/features/statutory/tds-26q-workbench.component.ts`, `desktop/ui/MastersWorkbenchPanel.java`
- **Trigger / Entry**: `Gateway -> C/A -> S -> T` (dedicated TDS Nature of Payment route `/app/statutory/tds-natures?mode=create|alter` or editable section; Swing `STATUTORY_CREATE|ALTER:TDS_NATURE`)
- **Preconditions**: Active company with `tdsEnabled = true`; standard seeded sections (`194C`, `194J`, `194I`, `194H`, `194Q`, etc.) present.
- **Exact Keyboard & Process Flow**:
  1. Operator views existing TDS Nature of Payment masters and switches between Create (`+ New Nature`) and Alter (select row).
  2. Enter / alter:
     - `Section Code` (e.g., `194C`, `194J`, `194IA`, `194IB`, `194A`, `194Q`)
     - `Payment Code` (Protean FVU 1.2 code, e.g., `94C`, `94J`)
     - `Nature of Payment / Description` (e.g., `Fees for Professional Services`)
     - `Rate for Individuals / HUF (with PAN) %` (`rateIndividualHufPct`)
     - `Rate for Other Deductees / Company / Firm (with PAN) %` (`rateOtherDeducteePct`)
     - `Higher Rate without PAN (Sec 206AA) %` (`noPanHigherRatePct`, default `20.00%`, minimum `20%` or statutory override)
     - `Single Bill Exemption Threshold (₹)` (`singleBillThreshold`)
     - `Annual Aggregate Exemption Threshold (₹)` (`annualAggregateThreshold`)
     - `Effective From` / `Effective To` & `Active`.
  3. Accept `Ctrl+A` -> `POST /tds/natures` or `PUT /tds/natures/{id}` with `If-Match`.
  4. Delete `Alt+D` -> `DELETE /tds/natures/{id}` (guarded against referenced ledgers, deductions, or challans).
  5. Edit Log `Alt+Q` -> `/edit-log/TDS_NATURE/{id}/versions`.
- **Validations & Negative Paths**:
  - Duplicate `(companyId, sectionCode, paymentCode, effectiveFrom)` rejected (`409`).
  - Rates `< 0` or `> 100`, or thresholds `< 0`, rejected (`422`).
  - Deleting a TDS Nature referenced by any Ledger (`tds_section_code`), TDS deduction, or ITNS 281 challan rejected (`409 Conflict`).
  - Ledger Workbench, Secondary Master Modal, and TDS Challan Modal MUST dynamically populate their TDS Section dropdowns from live `GET /tds/natures` (never hardcoded 5-item arrays).
- **Expected Output**: Custom and updated TDS Nature of Payment masters persisted, immediately available for party/expense ledger assignment and live TDS deduction computation (including Sec 206AA 20% No-PAN enforcement).

---

### `WF-MST-014`: Chart of Accounts (`H`) — Multi-Master Hierarchical Explorer
- **Evidence Citations**: `DOC-59 §2.3`, `REF-COA`, `server/accounting/web/AccountGroupController.java` (`/chart-of-accounts/tree`), `ui/features/masters/coa-explorer.component.ts`, `desktop/ui/MastersWorkbenchPanel.java`
- **Trigger / Entry**: `Gateway -> H` (`/app/coa`; Swing `MASTER:COA_TREE` / `H -> ...`)
- **Preconditions**: Active company open.
- **Exact Keyboard & Process Flow**:
  1. **Multi-Master Selector (`H` / `F10: Other Master`)**: Operator selects any of the 10 TallyPrime CoA master types: `Groups & Ledgers` (default hierarchical tree), `Voucher Types`, `Currencies`, `Cost Categories`, `Cost Centres`, `Stock Groups`, `Stock Categories`, `Stock Items`, `Units`, `Godowns`.
  2. **Tree Navigation**: `ArrowUp` / `ArrowDown` moves row highlight; `ArrowRight` / `ArrowLeft` expands/collapses highlighted branch; **`Alt+F1`** toggles full Detailed (all groups + ledgers expanded) vs Condensed (primary/group summary collapsed) across BOTH Web & Swing.
  3. **Live Filter Search**: Typing in filter box matches Groups AND **Ledgers even when in Condensed mode** (auto-expanding matching parent branches so ledgers are never hidden from search!).
  4. **In-Place Master Actions**:
     - `Enter` or `Ctrl+Enter`: Opens highlighted master in Alter mode
     - `Alt+D`: Deletes highlighted unused non-system master (respecting all predefined/reference guards)
     - `Alt+Q`: Opens MCA Edit Log Redline modal for highlighted Group/Ledger/Master.
- **Expected Output**: Real-time hierarchical CoA with exact opening Dr/Cr rollup totals and opening difference check (`₹ 0.00` when balanced), full keyboard mastery, and zero dead shortcuts.

---

### `WF-MST-015`: Strict Combobox Selection & `Spelling Error` Blocking Validation
- **Evidence Citations**: `ORACLE-VAL-02` (`02_missing_ledger_error.xml`), `DOC-59 §1`, `ui/shared/components/typeahead-select/typeahead-select.component.ts`, `desktop/ui/{MoneyCraftDesktopFrame,MastersWorkbenchPanel}.java`
- **Trigger / Entry**: Any master-picker field across Vouchers (`Ledger`, `Party`, `Stock Item`, `Godown`, `Cost Centre`) and Master forms (`Under Group`, `Parent Stock Group`, `Base/Alt UOM`, `Opening Godown`, `Currency`, `Cost Category`, `Parent Cost Centre`, `Default Sales/Purchase Ledger`, `BOM Component`).
- **Exact Keyboard & Process Flow**:
  1. Operator types partial text -> dropdown filters live by Name, Alias, and Part No/Code; matching prefix/contains option is highlighted.
  2. **Valid Selection**:
     - Pressing `Enter` or `Tab` when an exact match or highlighted dropdown option exists selects that master and advances focus cleanly.
  3. **Invalid / Unmatched Text (`Spelling Error`)**:
     - If operator types unrecognized text (e.g., `"NonExistentLedgerXYZ"`, `"Cashh"`) with zero matching options and presses **`Enter`**, **`Tab`**, OR attempts to **`Blur` / leave the cell**, the component MUST **BLOCK progression**, keep focus trapped on the calling cell (or inside the blocking dialog), and raise TallyPrime's **`Spelling Error!`** prompt (`"The entry '<text>' does not exist in List of <Masters>. Press Alt+C to create it, or press Esc / Enter to re-enter."`).
     - The component MUST **NEVER** silently accept arbitrary free text, fabricate a fake UUID, or silently clear/revert the text and let the operator move to the next field without explicit feedback!
  4. Operator chooses `Alt+C` (launches `WF-MST-016` pre-seeded with the typed text) or `Esc`/`Enter` (returns focus to the cell with typed text highlighted for correction).
- **Expected Output**: 100% referential integrity at input time on BOTH Web (`TypeaheadSelectComponent`) and Swing (strict master combobox component).

---

### `WF-MST-016`: Inline Secondary Master Creation (`Alt+C`) with Calling-Cell Selection & Focus Return
- **Evidence Citations**: `DOC-59 §3`, `DOC-45 §3` (`ledger.create`), `ui/features/masters/{secondary-master-modal.service.ts,secondary-master-modal.component.ts}`, `desktop/ui/MoneyCraftDesktopFrame.java`
- **Trigger / Entry**: Press **`Alt+C`** while focused inside any master combobox on a Voucher or Master screen (or from the `Spelling Error` prompt).
- **Preconditions**: User has `master.create` permission.
- **Exact Keyboard & Process Flow**:
  1. Captures calling DOM/Swing input handle and current typed seed text (e.g., `"Courier Charges"`).
  2. Opens modal `"<Master Type> Creation (Secondary)"` (`LEDGER`, `ACCOUNT_GROUP`, `STOCK_ITEM`, `STOCK_GROUP`, `STOCK_CATEGORY`, `UOM`, `GODOWN`, `COST_CENTRE`, `COST_CATEGORY`, `CURRENCY`, `VOUCHER_TYPE`) with `Name` pre-populated from typed text and sensible contextual parent default (e.g., `Sundry Debtors` for Sales Party, `Bank Accounts` for Payment/Receipt header account).
  3. Supports **nested `Alt+C`** (e.g., Voucher -> `Alt+C` Stock Item -> `Alt+C` UOM -> save UOM -> returns to Stock Item modal with new UOM selected!).
  4. Operator completes required fields and presses `Ctrl+A` (or `S` when non-input in modal) -> calls real server `POST` endpoint (NEVER optimistic fake insert!).
  5. On `201 Created`: refreshes client master store, closes ONLY the secondary modal, selects the newly created master `(id, name)` into the originating calling cell, and restores keyboard focus cleanly back to the calling cell/next cell without losing ANY unsaved voucher/master draft state.
  6. On `Esc`: closes ONLY the secondary modal and returns focus to the calling cell with prior value intact.
- **Expected Output**: Newly persisted server master immediately bound in calling cell; zero lost parent draft; zero silent error swallowing.

---

### `WF-MST-017`: Inline Master Alteration (`Ctrl+Enter`) from Calling Screens
- **Evidence Citations**: `DOC-59 §3`, `REF-GRP`, `ui/shared/components/typeahead-select/typeahead-select.component.ts`, `ui/features/masters/secondary-master-modal.*`, `desktop/ui/MoneyCraftDesktopFrame.java`
- **Trigger / Entry**: Press **`Ctrl+Enter`** while focused on any master combobox cell that has a selected (or highlighted) master in Voucher Entry, Master Workbenches, Popovers, or Chart of Accounts.
- **Preconditions**: A valid existing master is selected or highlighted; user has `master.alter` permission.
- **Exact Keyboard & Process Flow**:
  1. Calling screen handles `alterRequested` (`Ctrl+Enter`) and opens `"<Master Type> Alteration (Secondary)"` modal hydrated via live `GET /api/v1/companies/{cid}/{resource}/{id}` (capturing current `versionNo`/`ETag`).
  2. Operator edits master fields (e.g., corrects Party GSTIN, adds Bill-Wise flag, renames Ledger, updates Stock Item HSN/GST Rate or Base UOM where permitted).
  3. Press `Ctrl+A` -> executes `PUT /api/v1/companies/{cid}/{resource}/{id}` with `If-Match: "v{versionNo}"`.
  4. On `200 OK`: updates the client master store in-place, closes the secondary alteration modal, **immediately refreshes the calling cell's visible label (even when `id` is unchanged!)** and dependent voucher computations (e.g., recomputes GST preview when Party GSTIN/State or Item HSN/Rate changed!), and restores keyboard focus to the calling cell.
  5. On `Esc`: closes modal without altering calling screen state.
- **Expected Output**: In-place master edit persisted on server; calling screen reflects renamed label and recalculated tax/inventory behaviour with zero draft loss.

---

### `WF-MST-018`: Master Deletion (`Alt+D`), Concurrency (`412`), Dirty Guard (`editor.dirty`) & MCA Edit Log (`Alt+Q`)
- **Evidence Citations**: `DOC-59 §3.1`, `DOC-45 §3` (`editor.dirty`), `REF-EL`, `server/statutory/web/EditLogController.java`, `ui/features/statutory/edit-log-redline-modal.component.ts`, `desktop/ui/MoneyCraftDesktopFrame.java`
- **Trigger / Entry**:
  - `Alt+D` on any Master Alter screen or CoA row
  - `Alt+Q` on any Master Alter screen or CoA row
  - `Esc` / `Ctrl+G` / `Ctrl+F3` when any Master Workbench form has unsaved edits
- **Exact Keyboard & Process Flow**:
  1. **Master Deletion (`Alt+D`)**:
     - Enabled only when altering an existing non-system master (`!isSystem`).
     - Prompts confirmation (`Delete '<Name>'? [Y/N]`).
     - On `Y`/`Enter`: executes real `DELETE /api/v1/companies/{cid}/{resource}/{id}`.
     - On `409 Conflict` (referenced in vouchers/children) or `422` (system master protected): displays server's RFC 9457 ProblemDetail reason clearly and keeps record intact.
     - On `204 No Content`: removes master from store/table, appends `DELETE` MCA Edit Log version on server, resets form to Create mode.
  2. **Dirty Guard (`editor.dirty`)**:
     - ANY field modification on ANY of the 12 Master Workbenches (Accounting, Inventory, Statutory) marks `hasUnsavedDraft = true`.
     - Pressing `Esc`, `Ctrl+G`, or `Ctrl+F3` while dirty opens the 3-way `editor.dirty` modal (`Save` / `Discard` / `Stay`) instead of silently dropping edits.
  3. **MCA Edit Log (`Alt+Q`)**:
     - Available across ALL master workbenches and CoA for all master entity types (`ACCOUNT_GROUP`, `LEDGER`, `CURRENCY`, `COST_CATEGORY`, `COST_CENTRE`, `VOUCHER_TYPE`, `STOCK_GROUP`, `STOCK_CATEGORY`, `STOCK_ITEM`, `UOM`, `GODOWN`, `PRICE_LIST`, `BOM`, `GST_REGISTRATION`, `TDS_NATURE`).
     - Calls `GET /api/v1/companies/{cid}/edit-log/{ENTITY_TYPE}/{entityId}/versions`.
     - Opens redline diff viewer defaulting to **`Show Altered Values Only = true`** (MCA Rule 3(1) default; `F12` toggles `Show All Fields`), displaying Version #, Operation (`CREATE`/`ALTER`/`DELETE`), Actor Username, Timestamp, `Master ID`, `Alter ID`, SHA-256 hash, and before/after field comparison across any two versions.
     - `Esc` closes the Edit Log modal and returns focus to the originating master screen.
- **Expected Output**: Zero accidental data loss on navigation, strict server-backed delete protection on system/referenced masters, and complete MCA Rule 3(1) audit traceability across every master lifecycle operation.
