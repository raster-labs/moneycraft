# Wave 6 — Statutory Compliance (GST Engine, GSTR-1/2B/3B/9, IMS, e-Invoice/e-Way Bill, TDS 26Q/FVU 1.2) & MCA Edit Log / `MC-AUDIT-2` Audit Chain: Clean-Room Workflow Specification

> **Clean-Room Provenance Notice (`GEN-001`–`GEN-006`, `SEC-015`)**: Authored strictly from authorized read-only documentation, skills, architecture specifications, and SHA-256 verified Windows Lab behavioral oracles. Zero modifications made to `Source/`, `Archive/`, `windows_lab_oracles/`, or application code. Zero license-key or proprietary activation mechanics replicated. All external statutory integrations (`NIC e-Invoice`, `e-Way Bill`, `GSTN IMS`, `GSTIN Lookup`) are governed by MoneyCraft's disabled-by-default **Outbound Connector SPI** with 100% offline JSON/Excel/FVU parity.

---

## 0. Authoritative Read-Only Evidence Sources

| Citation Key | Authoritative Artifact |
|---|---|
| `[skill:gst-rules]` | `.agents/plugins/moneycraft-erp/skills/moneycraft-gst-statutory-rules/SKILL.md` & `references/tally72-statutory-rules.md` |
| `[skill:acct-inv]` | `.agents/plugins/moneycraft-erp/skills/moneycraft-accounting-invariants/SKILL.md` |
| `[doc59]` | `argon_workspace/59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md` |
| `[benchmark]` | `argon_workspace/TALLY_PARITY_BENCHMARK.md` (§4.4 Statutory, GST & Edit Log Oracles) |
| `[kb]` | `argon_workspace/KNOWLEDGE_BASE.md` (§2.4, §5, §6.1–§6.6) |
| `[manual:gst-setup]` | `argon_workspace/reference_manuals/markdown/04_statutory_gst_and_audit/india-gst__gst-master-setup.md` |
| `[manual:gstr1]` | `argon_workspace/reference_manuals/markdown/04_statutory_gst_and_audit/india-gst__gstr-1.md` |
| `[manual:hsn]` | `argon_workspace/reference_manuals/markdown/04_statutory_gst_and_audit/hsn-sac-summary-b2b-b2c.md` |
| `[manual:gstr2b]` | `argon_workspace/reference_manuals/markdown/04_statutory_gst_and_audit/gstr-2b-reconciliation.md` |
| `[manual:ims]` | `argon_workspace/reference_manuals/markdown/04_statutory_gst_and_audit/manage-ims-inward-supplies.md` |
| `[manual:gstr3b]` | `argon_workspace/reference_manuals/markdown/04_statutory_gst_and_audit/india-gst__gstr-3b.md` |
| `[manual:gstr9]` | `argon_workspace/reference_manuals/markdown/04_statutory_gst_and_audit/export-upload-file-gtsr-9.md` |
| `[manual:einv]` | `argon_workspace/reference_manuals/markdown/04_statutory_gst_and_audit/gst-regular-sales__e-invoice-tallyprime.md` |
| `[manual:ewb]` | `argon_workspace/reference_manuals/markdown/04_statutory_gst_and_audit/gst-regular-sales__e-way-bill-tallyprime.md` |
| `[manual:tds]` | `argon_workspace/reference_manuals/markdown/04_statutory_gst_and_audit/taxation-compliance__india-tds.md` |
| `[manual:tcs]` | `argon_workspace/reference_manuals/markdown/04_statutory_gst_and_audit/taxation-compliance__india-tcs.md` |
| `[manual:editlog]` | `argon_workspace/reference_manuals/markdown/04_statutory_gst_and_audit/tracking-modifications.md` & `edit-log-in-tallyprime-faq.md` |
| `[manual:audit]` | `argon_workspace/reference_manuals/markdown/04_statutory_gst_and_audit/tally-prime__analysis-verification.md` |
| `[oracle:golden]` | `argon_workspace/windows_lab_oracles/parity_golden/parity_golden_summary.json` |
| `[oracle:100000]` | `argon_workspace/windows_lab_oracles/100000/summary_oracle.json` |
| `[oracle:synth]` | `argon_workspace/windows_lab_oracles/synthetic/synthetic_summary_oracle.json` & `synthetic/1800_diffs/storage_mutation_matrix.json` |

---

## 1. Global Wave 6 Domain & Engineering Invariants

1. **Exact Fixed-Point Statutory Arithmetic (`MCJ1-DATA-01`)**:
   - All taxable values, MRP values, GST rates, cess percentages, per-unit cess, IGST/CGST/SGST/Cess amounts, ITC reductions, TDS/TCS rates, and challan totals MUST use PostgreSQL `numeric` (`scale <= 6`), Java `BigDecimal` (scale checks via `RoundingMode.UNNECESSARY`, tax line rounding `HALF_UP` to company `currency_scale`), and Angular `ExactDecimal` (`bigint`). Zero `float`, `double`, or JS IEEE-754 `number` math.
2. **Air-Gapped & Disabled-by-Default Outbound Connector SPI (`GEN-003`)**:
   - Every external government capability (`EINVOICE_NIC`, `EWAYBILL_NIC`, `GSTN_IMS`, `GSTIN_LOOKUP`) MUST default to **disabled** (`egressAllowed = false`) and enforce explicit hostname egress allowlists (`einvoice1.gst.gov.in`, `api.ewaybillgst.gov.in`, `api.gst.gov.in`) + Tink-encrypted 30-day session custody (`mc_gov_integration_profile`).
   - Every statutory return and portal workflow MUST have a 100% air-gapped **offline JSON / Excel / Protean FVU** export and import path that operates with zero outbound calls.
3. **Multi-GSTIN & Fiscal Year Determinism**:
   - Every GST report (`GSTR-1`, `GSTR-2B`, `IMS`, `GSTR-3B`, `GSTR-9`, `e-Invoice`, `e-Way Bill`, `GST Uncertain Transactions`) MUST accept an explicit `gstRegistrationId` (UUID) filter (or consolidated company scope when omitted) and propagate the selected registration's 2-digit state code (`state_code`) into intra/inter-state POS computation and export headers.
   - Every annual/quarterly statutory endpoint (`GSTR-9`, `Form 26Q`, `Form 27EQ`, `Export FVU`) MUST bind to canonical `fiscalYearId` (UUID) from `mc_fiscal_year` (or resolve explicit FY label deterministically), NEVER silently dropping invalid query parameters or hardcoding `"2026-27"` / `"Q1"`.
4. **MCA Rule 3(1) Edit Log & `MC-AUDIT-2` Tamper-Evidence**:
   - `mc_edit_log_version` is strictly append-only (`REVOKE UPDATE, DELETE`) across **all 18 tracked types** (`VOUCHER` + 17 master entity types including `COMPANY`). Cancelled vouchers MUST retain `voucher_number` permanently for GSTR-1 Table 13 Document Summary continuity.
   - `mc_audit_event` (`MC-AUDIT-2` canonical SHA-256 hash chain) verification MUST fail closed into `QUARANTINED` mode on any tamper, gap, or hash mismatch, returning HTTP `503 MC-SYSTEM-QUARANTINED` on all mutating endpoints while permitting read-only forensic inspection by `INSTALLATION_OWNER` / `SECURITY_AUDITOR`.
5. **Dual-Client Parity (Web Angular 22 + Java 25 Swing Desktop)**:
   - Every statutory workbench, action, filter, export/import, Edit Log Explorer, and `MC-AUDIT-2` Quarantine/Verifier workflow MUST behave identically across Web (`ui/`) and Swing (`desktop/`), backed by the shared `/api/v1` REST API. Zero 1-row `0.00` placeholder stubs or hardcoded test IDs (`"IMS-INV-001"`).

---

## 2. Detailed Wave 6 Workflow Specifications (`WF-STAT-001`..`WF-STAT-014`)

### `WF-STAT-001`: Multi-GSTIN Setup, 6-Tier GST Rate/HSN Inheritance & `appropriate_for = 'GST'` Expense Apportionment
- **Evidence**: `[skill:gst-rules]`, `[manual:gst-setup]`, `[kb]` §6.1–§6.2, `[oracle:golden]`
- **Preconditions**: Authenticated user with `statutory.gst.write` / `master.write`; company GST enabled (`F11 -> gst_enabled = true`).
- **Navigation Entry**:
  - Gateway: `C` / `A` -> `S` (`Statutory Masters`) -> `G` (`GST Registration`), or `D -> O -> G`.
  - Global: `Alt+G` (`Go To`) -> `GST Registrations (Multi-GSTIN)`.
- **Field-by-Field Keyboard Flow**:
  1. Create/Alter GST Registration: `registrationLabel`, 15-char `gstin` (validated via ISO-7064 Mod-36 checksum & 2-digit state code prefix `01`–`38`/`97`), `registrationType` (`REGULAR` / `COMPOSITION` / `SEZ` / `ISD` / `UIN` / `UNREGISTERED`), `gstr1Periodicity` (`MONTHLY` / `QUARTERLY`), `eInvoiceApplicable`, `eWayBillApplicable`, `eWayBillThreshold` (default `50000.00`), `lutBondNumber` & `lutValidFrom`/`lutValidTo`, `effectiveFrom`, `isDefault`. `Ctrl+A` saves with ETag & Edit Log `v(n+1)`.
  2. Configure GST Taxability/HSN/Rate slabs at any of the **6 inheritance tiers** (effective-dated `effective_from <= voucher_date` using nearest prior slab):
     - **Tier 1**: Voucher Line Override (rate/HSN overridden on invoice line — flags for Uncertain Transactions unless explicitly allowed/accepted).
     - **Tier 2**: Sales / Purchase / Expense Ledger (`mc_ledger` `hsn_sac_code`, `gst_rate_pct`, `cess_rate_pct`, `gst_taxability`).
     - **Tier 3**: Stock Item (`mc_stock_item` `hsn_sac_code`, `gst_rate_pct`, `cess_rate_pct`, `cess_per_unit`, `is_tobacco_mrp_item`, `mrp_per_unit`).
     - **Tier 4**: Stock Group (`mc_stock_group`).
     - **Tier 5**: Account Group (`mc_account_group`).
     - **Tier 6**: Company Default GST Registration (`mc_gst_registration` default slab).
  3. **Expense Apportionment (`appropriate_for = 'GST'`)**: On a Sales/Purchase voucher containing additional expense ledgers (e.g., Freight, Packing, Insurance) configured with `appropriate_for = 'GST'` (`BY_VALUE` or `BY_QUANTITY`), compute proportional addition into each stock line's `assessable_value` before multiplying by that line's resolved GST/Cess rate.
  4. **Intra vs Inter-State Split**: Compare active `gstRegistration.stateCode` vs resolved Place of Supply (`voucher.placeOfSupplyState` -> `partyLedger.stateCode` -> first 2 digits of `partyLedger.gstin`).
     - Same state (non-SEZ, non-Export): `CGST = tax / 2`, `SGST/UTGST = tax / 2`, `IGST = 0.00`.
     - Different state, SEZ, or Export with Payment: `IGST = tax`, `CGST = 0.00`, `SGST = 0.00`.
     - Export under LUT/Bond (`EXPWOP`): `IGST = CGST = SGST = 0.00` (Zero-Rated).
  5. Press `Ctrl+I` (`GST Tax Analysis`) inside Voucher Entry (Web & Swing) to inspect line-by-line Tier Source (`rateSourceLevel`), HSN/SAC, Assessable Value (including apportioned freight), CGST, SGST/UTGST, IGST, Cess (ad-valorem + per-unit), and Total Tax.
- **Validation & Negative Paths**:
  - Invalid GSTIN Mod-36 checksum or state-code mismatch rejects save with RFC 9457 `422` (`MC-GSTIN-INVALID`).
  - Effective date slabs overlap or gap -> falls through deterministically to next lower tier; missing HSN or rate on taxable supply flags Uncertain Transaction.
- **Expected Outputs & Oracles**: Exact `POST /api/v1/companies/{companyId}/gst/compute-preview` & persisted `mc_tax_allocation` rows matching `ORACLE-STAT-001` and `ORACLE-STAT-003` to `₹ 0.00`.

---

### `WF-STAT-002`: Reverse Charge Mechanism (RCM) & Rel 7.2 Tobacco / Pan Masala Deemed MRP Valuation
- **Evidence**: `[skill:gst-rules]` (§2, §4), `[kb]` §6.1, `[benchmark]` §4.4, `[oracle:golden]`
- **Preconditions**: Purchase/Journal voucher with `isReverseCharge = true` OR Sales/Purchase voucher with a Stock Item flagged `isTobaccoMrpItem = true` (`mrpPerUnit > 0`).
- **Navigation Entry**: Gateway -> `V` (`Vouchers`) -> `F8` (`Sales`) or `F9` (`Purchase`) -> `Ctrl+I` (`Tax Analysis`).
- **Field-by-Field Keyboard Flow**:
  1. **RCM Inward Supply (`F9` Purchase or `Alt+J` Stat Adjustment Journal)**:
     - Select RCM-applicable vendor/service ledger (e.g., GTA `5%`, Legal Services `18%`, Import of Services) or toggle `isReverseCharge = true`.
     - Party invoice ledger posts taxable expense without adding GST to supplier payable; engine computes RCM tax liability (`CGST+SGST` intra-state or `IGST` inter-state) in `mc_tax_allocation` with `is_reverse_charge = true`, flowing simultaneously to **GSTR-3B Table 3.1(d)** (RCM liability payable in cash) and **Table 4A(3)** (RCM ITC eligible, unless marked `isIneligibleItc = true` -> Table 4B).
     - `Alt+J` (`Stat Adjustment`) supports manual RCM liability/ITC increase or decrease journals tagged with statutory adjustment nature (`INCREASE_TAX_LIABILITY`, `INCREASE_ITC`, `REVERSAL_OF_ITC_RULE_42_43`, `INELIGIBLE_ITC_17_5`).
  2. **Tobacco / Pan Masala Deemed MRP Valuation (Rel 7.2 Mandatory Rule)**:
     - Select a Stock Item where `isTobaccoMrpItem = true` (HSN `2401`–`2404`, `21069020`). Default `declaredMrp` pre-populates from `stockItem.mrpPerUnit`; user may override `declaredMrp` per voucher line in both Web & Swing voucher grids.
     - Engine MUST compute Deemed Assessable Value using the exact CBIC / Rel 7.2 reverse-inclusive formula **including BOTH GST % and ad-valorem Cess %**:
       $$\text{GrossMRP} = \text{qty} \times \text{declaredMrp}$$
       $$\text{AssessableValue} = \text{ROUND\_HALF\_UP}\!\left(\frac{\text{GrossMRP} \times 100}{100 + R_{\text{GST}} + R_{\text{Cess\%}}},\; \text{scale}\right)$$
       $$\text{GST Tax} = \text{ROUND\_HALF\_UP}\!\left(\text{AssessableValue} \times \frac{R_{\text{GST}}}{100},\; \text{scale}\right), \quad \text{Cess} = \text{ROUND\_HALF\_UP}\!\left(\text{AssessableValue} \times \frac{R_{\text{Cess\%}}}{100} + \text{qty} \times C_{\text{per\_unit}},\; \text{scale}\right)$$
     - Note: Commercial transaction rate on the invoice line (e.g., wholesale discount rate `₹ 220/pack`) posts to Sales/Party GL, while GST & Cess are computed strictly on Deemed Assessable Value derived from `declaredMrp` (`₹ 280/pack`), matching `ORACLE-STAT-003`.
- **Validation & Negative Paths**:
  - Tobacco MRP item saved with `declaredMrp <= 0` or missing MRP -> hard `422` validation block (`MC-GST-MRP-REQUIRED`).
  - Client-side preview (`ExactDecimal` in Web, `BigDecimal` in Swing) MUST use the exact same `100 + R_GST + R_Cess%` divisor and `cess_per_unit` formula as the server.
- **Expected Outputs & Oracles**: Exact match to `ORACLE-STAT-003` (`SAL-TOB-MRP-01` & `PUR-RCM-01`) with `₹ 0.00` variance.

---

### `WF-STAT-003`: GST Uncertain Transactions (`Ctrl+J`) Detection, Inline Resolution (`Resolve`) & Conflict Acceptance
- **Evidence**: `[skill:gst-rules]` (§2.2), `[manual:gstr1]` ("Uncertain Transactions (Corrections needed)"), `[benchmark]` §4.4, `[oracle:100000]`
- **Preconditions**: Posted vouchers with GST defects or master-vs-voucher overrides in the selected return period.
- **Navigation Entry**:
  - Gateway: `D -> O -> U` (`Uncertain Transactions (GST)`), or inside GSTR-1 / GSTR-3B press `Ctrl+J` (`Uncertain Transactions`) or click the **Uncertain Transactions** KPI card.
- **Field-by-Field Keyboard Flow**:
  1. System automatically flags **all 7 statutory exception categories** and excludes unresolved vouchers from GSTR-1/3B filing tables (preventing silent portal rejection):
     - `MISSING_OR_INVALID_GSTIN`: B2B/CDNR party missing GSTIN or failing Mod-36 checksum / state-code prefix validation.
     - `MISSING_HSN_SAC`: Taxable line missing mandatory 4-digit (turnover ≤ ₹5Cr) or 6-digit (turnover > ₹5Cr) HSN/SAC code.
     - `VOUCHER_LINE_OVERRIDE`: Voucher line GST rate or HSN manually overridden relative to master hierarchy (Tier 1 override).
     - `TAX_COMPUTATION_MISMATCH`: Posted CGST/SGST/IGST/Cess ledger amount deviates from computed tax (e.g., 1-paisa asymmetric rounding `449.21` vs `449.22` in `ABC & Co` `100000`, or manual tax override).
     - `UNCLASSIFIED_DUTY_LEDGER_POSTING`: Tax posted to a `Duties & Taxes` ledger whose `tax_type = 'NONE'`/`'OTHERS'` or `tax_head = 'NONE'` (e.g., `ABC & Co` `CGST`/`SGST` with `tax_type = Others`).
     - `POS_MISMATCH`: Intra-state tax head posted on inter-state POS or vice versa.
     - `INCOMPLETE_EXPORT_OR_CDN_INFO`: Export voucher missing Port Code / Shipping Bill No / Date, or Credit/Debit Note missing Original Invoice No / Date / Reason.
  2. Highlight an uncertain row (`Up`/`Down`):
     - **Path A — Inline `Resolve` (`Enter` / `Alt+S`)**: Open inline Resolution drawer showing the specific defect fields (Party GSTIN, POS State Code, Line HSN/SAC, GST Rate %, Cess %, Duty Ledger Tax Head, Export Shipping Bill / CDN Original Invoice Ref). Submitting `POST /api/v1/companies/{companyId}/gst/uncertain-transactions/{voucherId}/resolve` updates the corrected statutory metadata (or recomputes `mc_tax_allocation` atomically from fixed master/voucher data), logs an MCA Edit Log version, clears `is_uncertain = false`, and moves the voucher into its proper GSTR-1/3B table immediately.
     - **Path B — `Accept As Is` (`Alt+A`)**: For intentional minor rounding differences (e.g., 1-paisa vendor invoice difference) or intentional Tier 1 overrides, `POST .../accept-conflict` records `conflict_accepted_by`, `conflict_accepted_at`, `conflict_accept_reason`, preserves the **actual posted taxable & tax amounts** (NEVER zeroing out `assessable_value` or tax fields!), clears `is_uncertain = false`, and includes the voucher in GSTR-1/3B.
     - **Path C — `Alter Voucher` (`Ctrl+Enter`)**: Opens the underlying voucher in Alteration mode (`VoucherGrid` / `VoucherEntryPanel`); saving recalculates `mc_tax_allocation` and re-evaluates uncertainty automatically.
- **Validation & Negative Paths**:
  - `Accept As Is` is blocked for hard GSTN portal-fatal defects (`INVALID_GSTIN_CHECKSUM` on B2B) unless user switches party to Unregistered/B2C or fixes the GSTIN via `Resolve`.
  - `Accept As Is` MUST NOT insert synthetic `0.00` tax allocation rows.
- **Expected Outputs & Oracles**: Exact resolution of `ORACLE-STAT-002` (`ABC & Co` unclassified duties & 1-paisa CGST/SGST variance).

---

### `WF-STAT-004`: Form GSTR-1 Complete Outward Supplies, Phase III HSN, Table 13 Document Summary & GSTN JSON/PDF Export
- **Evidence**: `[manual:gstr1]`, `[manual:hsn]`, `[skill:gst-rules]` (§5.1), `[benchmark]` §4.4, `[oracle:golden]`, `[oracle:synth]`
- **Preconditions**: Active company with GST enabled; optional `gstRegistrationId` & `fromDate..toDate` period selected (`Alt+F2`).
- **Navigation Entry**:
  - Gateway: `D -> O -> 1` (`GSTR-1 Outward Supplies`) or `D -> O -> H` (`HSN / SAC Summary` opening HSN tab directly).
  - Global: `Alt+G` -> `GSTR-1 Outward Supplies`, or Top Bar `Alt+E -> Export GST Returns`.
- **Field-by-Field Keyboard Flow**:
  1. **Header & Filter Controls**: Multi-GSTIN selector (`F3`/dropdown), Return Period (`Alt+F2`), Status KPI cards (`Total Vouchers`, `Included in Return`, `Uncertain Transactions [Ctrl+J]`, `Not Relevant`).
  2. **Complete 12-Section GSTR-1 Table Breakdown** (each section displays voucher count, taxable value, IGST, CGST, SGST/UTGST, Cess, Invoice Value; pressing `Enter` drills into invoice register, and `Enter` on an invoice drills directly to Alter Voucher!):
     - **Table 4 (`B2B`)**: Taxable supplies to registered recipients (Regular/SEZ/Deemed Export/RCM outward).
     - **Table 5 (`B2CL`)**: Inter-state taxable supplies to unregistered recipients with invoice value `> ₹ 2,50,000` (or active statutory rule-pack threshold).
     - **Table 7 (`B2CS`)**: Intra-state unregistered supplies + inter-state unregistered supplies `<= ₹ 2,50,000` aggregated by `(placeOfSupplyState, gstRatePct)` — **net of unregistered B2CS Credit/Debit Notes**.
     - **Table 9B (`CDNR`)**: Credit/Debit Notes issued to registered parties (includes `originalInvoiceNumber`, `originalInvoiceDate`, `noteType` `C`/`D`, `reasonCode`).
     - **Table 9B (`CDNUR`)**: Credit/Debit Notes to unregistered parties strictly for **B2CL** or **Export** supplies (NOT small B2CS notes!).
     - **Table 6A (`EXP`)**: Export invoices (`WPAY` / `WOPAY` LUT) including `portCode`, `shippingBillNumber`, `shippingBillDate`.
     - **Table 11A (`AT`)**: Tax liability on Advances Received (unadjusted Receipt vouchers with GST advance tax).
     - **Table 11B (`ATADJ`)**: Adjustment of Advances previously taxed (applied against Sales invoices in period).
     - **Table 8 (`EXEMPT`)**: Nil-Rated, Exempted, and Non-GST outward supplies bifurcated by `Intra-State B2B`, `Inter-State B2B`, `Intra-State B2C`, `Inter-State B2C` (MUST NOT leak into `B2B` or `B2CS`!).
     - **Table 12 (`HSN` Phase III Summary)**: Bifurcated into **`HSN_B2B`** and **`HSN_B2C`** tabs/tables grouped by `(hsnSacCode, uqc, gstRatePct)` with total quantity, taxable value, IGST, CGST, SGST, Cess, and 4/6-digit digit-length validation.
     - **Table 13 (`DOC_ISSUE` Document Summary)**: Grouped by `(voucherType, numberSeriesId)` with **natural numeric ordering** of `fromNumber`..`toNumber` (NEVER lexicographical string sort where `"10" < "2"`!), `totalIssued`, `cancelledCount` (retaining cancelled voucher numbers from `mc_journal` AND accounting for `mc_unused_voucher_number`), and `netIssued`.
  3. **Export (`Alt+E`) & Print (`Ctrl+P`)**:
     - `Alt+E` exports **official GSTN Offline Utility JSON schema** (`gstin`, `fp` `MMYYYY`, `b2b[{ctin, inv[{inum, idt, val, pos, rchrg, inv_typ, itms[{num, itm_det:{rt, txval, iamt, camt, samt, csamt}}]}]}]`, `b2cl`, `b2cs`, `cdnr`, `cdnur`, `exp`, `at`, `atadj`, `nil`, `hsn:{hsn_b2b, hsn_b2c}`, `doc_issue`) with real SHA-256 checksum metadata (NEVER hardcoded `"hash": "hash"`!).
     - `Ctrl+P` generates deterministic PDF summary via `DeterministicPdfPrintService` (`reportSlug = "gstr1"`).
- **Validation & Negative Paths**:
  - Export warns (with option to triage via `Ctrl+J`) if unresolved Uncertain Transactions > 0.
- **Expected Outputs & Oracles**: Exact numerical parity with `ORACLE-STAT-001` (`₹ 1,47,800` taxable / `₹ 20,064` tax) and `ORACLE-STAT-005` (Table 13 cancelled count = 1, `from = 1`, `to = 1`, `net = 0`).

---

### `WF-STAT-005`: GSTR-2B Reconciliation Workbench
- **Evidence**: `[manual:gstr2b]`, `[skill:gst-rules]` (§5.2), `[doc59]`
- **Preconditions**: Active company with GST enabled; Purchase / Debit Note / Credit Note vouchers posted in period; GSTR-2B JSON downloaded from GST Portal (offline-first).
- **Navigation Entry**:
  - Gateway: `D -> O -> 2` (`GSTR-2B Reconciliation`).
  - Global: `Alt+G` -> `GSTR-2B Reconciliation`.
- **Field-by-Field Keyboard Flow**:
  1. Select GSTIN registration, Return Period (`MMYYYY`), and Reconciliation Tolerance Threshold (`F12` / filter input, default `₹ 1.00`, configurable `₹ 0.00` to `₹ 100.00`).
  2. Press `Alt+O` (`Import GSTR-2B JSON`) to upload standard GSTN GSTR-2B JSON (`data.docdata.b2b`, `b2ba`, `cdnr`, `cdnra`, `isd`, `impg`, `impgsez`) — parses supplier GSTIN, invoice/note number, date, taxable value, IGST, CGST, SGST, Cess, ITC availability (`Y`/`N`), and reverse charge flag.
  3. Server auto-reconciles portal records against book purchases/notes in the return period into **4 explicit reconciliation buckets** (matching by normalized Supplier GSTIN + Invoice Number + Invoice Date/Value within tolerance):
     - **`MATCHED` (Reconciled)**: Exact or within tolerance threshold match between GSTR-2B and Books.
     - **`MISMATCHED`**: Same supplier GSTIN + invoice number (or potential match) with variance exceeding tolerance on Date, Taxable Value, IGST/CGST/SGST/Cess, RCM, or Doc Type — displays side-by-side Portal vs Books diff!
     - **`AVAILABLE_ONLY_IN_2B`**: Supplier filed in GSTR-2B, missing from MoneyCraft books (action: `Create Purchase Voucher` / `Mark Pending in IMS`).
     - **`AVAILABLE_ONLY_IN_BOOKS`**: Book purchase voucher not yet reflected in GSTR-2B (action: `Follow Up with Supplier` / `Defer ITC`).
  4. Support manual `Match` / `Unmatch` / `Update Recon Status` (`Alt+R` or `Alt+S`), `Enter` drill-down from any matched/mismatched/books-only row directly to the underlying Purchase/Credit Note voucher, and `Alt+E` / `Ctrl+P` reconciliation report export (JSON/CSV/PDF).
- **Validation & Negative Paths**:
  - Malformed GSTR-2B JSON or mismatched recipient GSTIN rejected with `422` (`MC-GSTR2B-GSTIN-MISMATCH`) explaining expected vs file GSTIN.
  - Duplicate import of same period/GSTIN idempotently upserts without duplicating portal rows.
- **Expected Outputs & Oracles**: Exact 4-status count & ITC totals matching `ORACLE-STAT-004`; zero `MISMATCHED` rows misclassified as `MATCHED`.

---

### `WF-STAT-006`: Rel 7.2 IMS Inward Supplies Workbench (Accept / Reject / Pending / Partial ITC Reduction / Remarks / Books View)
- **Evidence**: `[manual:ims]`, `[skill:gst-rules]` (§5.3), `[kb]` §6.3, `[doc59]`
- **Preconditions**: Active GST registration; IMS inward supplies imported via offline GSTN IMS JSON (`Alt+O`) or disabled-by-default Outbound Connector SPI (`Alt+Z`).
- **Navigation Entry**:
  - Gateway: `D -> O -> I` (`IMS Inward Invoice Workbench`), or Top Bar `Alt+Z -> IMS Inward Invoice Sync`.
  - Global: `Alt+G` -> `IMS Reconciliation Workbench`.
- **Field-by-Field Keyboard Flow**:
  1. **Multi-View Navigation Tabs (`F6`–`F9` in IMS Workbench)**:
     - **`F6` Default View**: Grouped by GSTN IMS section (`B2B`, `B2BA`, `B2BCN`, `B2BDN`, `CDNRA`, `B2BDNA`, `IMPGA`, `IMPGSEZA`) with voucher counts, taxable value, IGST/CGST/SGST/Cess, and action summary.
     - **`F7` Reconciliation View**: Side-by-side Portal vs Books status (`Matched`, `Mismatched`, `Only on Portal`, `Only in Books`) with voucher drill-down (`Enter`).
     - **`F8` Action View**: Grouped by IMS status (`NO_ACTION`, `ACCEPT`, `REJECT`, `PENDING`) showing pending-to-save vs saved-on-portal counts.
     - **`F9` Books View**: Lists posted book purchase/CDN invoices absent from IMS (`Available Only in Books`) so accountants can identify missing supplier filings immediately.
  2. **Row Selection & Batch Actions**:
     - `Space` toggles selection on highlighted row; `Ctrl+Space` selects/deselects all visible rows.
     - `F10` (`Set Action Status`) or dedicated buttons/shortcuts:
       - **`Accept`**: Marks invoice `ACCEPT`, optional `effectiveFilingPeriod` (`MMYYYY`) and **Rel 7.2 Direct ITC Reduction** (`reducedItcAmount` <= `portalItcAmount`, e.g., partial credit reversal for non-business/Rule 42/43 use) + mandatory/optional `remarks` (especially on `B2BA`, `CDNRA`, `B2BDNA`, Credit Notes).
       - **`Reject`**: Marks invoice `REJECT`, requires/records `remarks`, optional **`excludeFromGstr3b`** checkbox (prevents rejected invoice ITC from flowing into GSTR-3B Table 4).
       - **`Pending`**: Marks invoice `PENDING` (allowed for invoices & debit notes; **blocked by GSTN law for original Credit Notes reducing supplier liability unless ITC reduction/remarks rules apply**!), allows configuring **`effectiveFilingPeriod`** (e.g., shifting ITC to next month `GSTR-3B` without deleting record) and separate GSTR-2B vs GSTR-3B effective dates.
       - **`No Action` (Reset)**: Resets status to `NO_ACTION` (deemed accepted on filing).
     - `Alt+W` opens **Add / Edit Remarks** modal for the highlighted or batch-selected rows.
     - Batch action submits `POST /api/v1/companies/{companyId}/gst/ims/actions/batch` atomically with idempotency key and returns updated summary + live GSTR-3B ITC delta.
  3. **Fetch Party Name by GSTIN/UIN (`Shift+F9` / Action Button)**:
     - Calls `POST /api/v1/companies/{companyId}/gst/gstin-lookup` via disabled-by-default `GSTIN_LOOKUP` SPI (`StatutoryConnectorConfiguration`). When egress is disabled (air-gapped default), resolves from local `mc_ledger` / `mc_gst_registration` cache or returns structured `503 MC-CONNECTOR-DISABLED` instructing offline master entry without leaking unapproved network calls.
  4. **Offline IMS JSON Import (`Alt+O`) & Export (`Alt+E`)**:
     - Import accepts **both** standard nested GSTN IMS/GSTR-2B JSON (`b2b`, `b2ba`, `cdnr`, `cdnra`, `b2bdna`, `impga`, `impgseza`) AND flat MoneyCraft JSON array.
     - Export (`POST /api/v1/companies/{companyId}/gst/ims/export-json`) produces GSTN IMS Offline Utility upload JSON (`gstin`, `rtnprd`, `invdata` with `action: "A"|"R"|"P"`, `itc_red_amt`, `remarks`).
- **Validation & Negative Paths**:
  - `reducedItcAmount > portalItcAmount` or `< 0` -> `422 MC-IMS-INVALID-ITC-REDUCTION`.
  - Rejecting or setting Pending with empty remarks on `CDNRA`/`B2BA`/`B2BDNA` when remarks required -> `422` validation message.
  - Clicking/pressing `Alt+P` in IMS MUST NOT collide with global `menu.print` (`Alt+P`)! Use `F10` (`Set Action Status`) / scoped modal mnemonics (`A` Accept, `R` Reject, `P` Pending, `N` No Action).
- **Expected Outputs & Oracles**: Exact match to `ORACLE-STAT-004` (partial ITC reduction & `PENDING` period shift reflected live in GSTR-3B Table 4A(5)).

---

### `WF-STAT-007`: Form GSTR-3B Monthly Summary (Tables 3.1, 3.2, 4, 5, 6.1) & Offline JSON/PDF Export
- **Evidence**: `[manual:gstr3b]`, `[skill:gst-rules]` (§5.4), `[benchmark]` §4.4, `[oracle:golden]`
- **Preconditions**: Active GST registration and period (`fromDate..toDate` or `returnPeriod`).
- **Navigation Entry**: Gateway -> `D -> O -> 3` (`GSTR-3B Monthly Summary`), or `Alt+G` -> `GSTR-3B Monthly Return`.
- **Field-by-Field Keyboard Flow**:
  1. Select GSTIN registration (`F3`/dropdown) & Return Period (`Alt+F2`); banner displays Uncertain Transactions count (`Ctrl+J` opens GST Uncertain Transactions modal!).
  2. Auto-computed tables rendered in full with `Enter` drill-down to underlying vouchers:
     - **Table 3.1 (Outward & RCM Inward Supplies)**:
       - `3.1(a)` Outward taxable supplies (other than zero-rated, nil, exempted)
       - `3.1(b)` Outward taxable supplies (zero-rated / Exports & SEZ)
       - `3.1(c)` Other outward supplies (Nil-rated, exempted)
       - `3.1(d)` Inward supplies liable to Reverse Charge (`RCM`)
       - `3.1(e)` Non-GST outward supplies
     - **Table 3.2 (Inter-State Supplies to Unregistered, Composition & UIN Holders)**: Grouped by Place of Supply state code (`pos`), taxable value, IGST.
     - **Table 4 (Eligible ITC — Dynamically Reconciled with IMS & GSTR-2B)**:
       - `4A(1)` Import of Goods, `4A(2)` Import of Services, `4A(3)` Inward RCM (auto-fed from `is_reverse_charge = true` purchases), `4A(4)` Inward ISD, `4A(5)` All Other ITC (auto-adjusted for IMS `ACCEPT` minus `reducedItcAmount`, excluding `REJECT` & `PENDING` deferred to other periods!).
       - `4B(1)` ITC Reversed (Rules 38/42/43 & Sec 17(5)), `4B(2)` Others (including IMS partial ITC reductions).
       - `4C` Net ITC Available (`4A - 4B`).
       - `4D` Other Details (ITC reclaimed / Ineligible u/s 16(4)).
     - **Table 5 (Values of Exempt, Nil-Rated and Non-GST Inward Supplies)**: Composition/Exempt/Nil & Non-GST split by Inter-State vs Intra-State.
     - **Table 6.1 (Payment of Tax — CGST Rule 88A Cross-Utilization Order)**:
       - Auto-applies statutory **Rule 88A** set-off: (1) IGST ITC exhausts IGST liability first, then remaining IGST ITC offsets CGST/SGST in optimal order; (2) CGST ITC offsets CGST then IGST (NEVER SGST); (3) SGST ITC offsets SGST then IGST (NEVER CGST); (4) RCM liability (`3.1(d)`) is strictly **Paid in Cash** (never offset via ITC!).
       - Displays per-head columns: `Tax Payable`, `Paid through ITC (IGST / CGST / SGST / Cess)`, `Tax Paid in Cash`, `Interest / Late Fee`.
  3. **Export (`Alt+E`) & Print (`Ctrl+P`)**:
     - `POST /api/v1/companies/{companyId}/gst/gstr3b/export` generates GSTN GSTR-3B offline JSON (`gstin`, `ret_period`, `sup_details`, `inter_sup`, `itc_elg`, `inward_sup`, `tx_pmt`).
     - `Ctrl+P` renders GSTR-3B PDF (`reportSlug = "gstr3b"`).
- **Validation & Negative Paths**:
  - Cross-head illegal utilization (CGST ITC against SGST or SGST ITC against CGST, or ITC against RCM `3.1(d)`) MUST be strictly impossible.
- **Expected Outputs & Oracles**: Exact match to `ORACLE-STAT-001` (`3.1(a)` `₹ 20,064`, `4A(5)` `₹ 19,908`, Net Payable `₹ 156.00 Cr`).

---

### `WF-STAT-008`: Rel 7.2 One-Click GSTR-9 Annual Return (Tables 4–18, Variance Table & Excel/JSON Export)
- **Evidence**: `[manual:gstr9]`, `[skill:gst-rules]` (§5.5), `[kb]` §6.3
- **Preconditions**: Active company with GST enabled; valid `mc_fiscal_year` UUID (`fiscalYearId`) and optional `gstRegistrationId`.
- **Navigation Entry**: Gateway -> `D -> O -> 9` (`GSTR-9 Annual Return`), or `Alt+G` -> `GSTR-9 Annual Return (One-Click)`.
- **Field-by-Field Keyboard Flow**:
  1. Select **GSTIN Registration** dropdown (multi-GSTIN support) and **Financial Year** dropdown populated from `mc_fiscal_year` (passing canonical UUID `fiscalYearId` — NEVER free-text ignored by UUID parser!).
  2. Display **complete GSTR-9 Parts II–VI** (Tables 4 through 18) plus **Books vs GSTR-1 vs GSTR-3B Annual Variance Reconciliation Table**:
     - **Part II — Table 4**: Outward & RCM advances/supplies on which tax is payable (`4A` B2C, `4B` B2B, `4C` Zero-Rated WPAY, `4D` SEZ WPAY, `4E` Deemed Exports, `4F` Advances, **`4G` Inward RCM**, `4I`/`4J` Credit/Debit Notes, `4K`/`4L` Amendments, **`4N` Subtotal including `4G`**).
     - **Part II — Table 5**: Outward supplies on which tax is NOT payable (Exports WOPAY, Exempted, Nil-Rated, Non-GST, `5N` Total Turnover = `4N + 5M - 4G`).
     - **Part III — Table 6**: Details of ITC Availed (`6A` Auto-populated from GSTR-3B, `6B` Inward supplies split into **`Inputs` / `Capital Goods` / `Input Services`**, `6C`/`6D` RCM Unregistered/Registered, `6E` Import of Goods, `6F` Import of Services, `6G` ISD, `6H` Reclaimed, `6O` Total ITC).
     - **Part III — Table 7**: ITC Reversed & Ineligible ITC (`7A`–`7H` Rules 37/39/42/43, Sec 17(5), `7J` Net ITC = `6O - 7I`).
     - **Part III — Table 8**: Other ITC-Related Info — **`8A` ITC as per GSTR-2A/2B/IMS** filtered strictly by `(company_id, gst_registration_id, fiscal_year, action_status != 'REJECT')` with **exact tax-head breakup (`IGST`, `CGST`, `SGST`, `Cess`)** (NEVER dumping total portal ITC into `igstAmount`!), `8B` Sum of 6B+6H, `8C` Next-FY ITC, `8D` Difference (`8A - (8B+8C)`).
     - **Part IV — Table 9**: Tax Paid as declared in GSTR-3B (Tax Payable, Paid through Cash, Paid through ITC by head).
     - **Part V — Tables 10–14**: Previous FY transactions declared in Apr–Nov of Next FY (`10` Supplies/tax declared via amendments, `11` Reduced via amendments, `12` Reversal of ITC availed in prev FY, `13` ITC availed for prev FY, `14` Differential tax paid).
     - **Part VI — Tables 15–16**: Demands & Refunds (`15`), Composition / Deemed Supply / Approval Basis (`16`).
     - **Part VI — Table 17 (HSN Outward Summary)** & **Table 18 (HSN Inward Summary)**.
     - **Books vs GSTR-1 vs GSTR-3B Variance Table**: Side-by-side comparison of Annual Taxable Value, IGST, CGST, SGST, Cess across Books, GSTR-1, and GSTR-3B highlighting any non-zero difference (`₹ 0.00` expected when clean).
  3. **One-Click Export (`Alt+E`)**:
     - Choose Export Scope: **`ALL_SECTIONS`** (default Rel 7.2 full workbook/JSON) OR **`HSN_ONLY`** (Tables 17 & 18 only).
     - Choose Format: **`XLSX`** (official GSTN multi-sheet Excel utility format) or **`JSON`** (GSTN portal upload JSON).
     - Web triggers blob download; Swing opens native `JFileChooser` and writes raw binary `.xlsx` or `.json` bytes cleanly to disk (never passing binary `.xlsx` bytes to Jackson `JsonNode`!).
- **Validation & Negative Paths**:
  - Attempting export with unresolved annual Uncertain Transactions displays a non-blocking warning count with shortcut to `Ctrl+J`.
- **Expected Outputs & Oracles**: Exact annual parity with `ORACLE-STAT-001` (`Books == GSTR-1 == GSTR-3B == GSTR-9` variance `₹ 0.00`).

---

### `WF-STAT-009`: e-Invoice (IRP v1.1) Register, 30-Day Window, Signed QR, 24h Cancel & Offline NIC JSON Export/Import
- **Evidence**: `[manual:einv]`, `[skill:gst-rules]` (§5.6), `[kb]` §6.4
- **Preconditions**: Active GST registration with `eInvoiceApplicable = true`; B2B/SEZ/Export/CDNR Sales or Credit/Debit Note voucher posted.
- **Navigation Entry**: Gateway -> `D -> O -> E` (`e-Invoice & IRN Register`), Top Bar `Alt+Z -> e-Invoice & e-Way Bill Exchange`, or `Alt+G -> e-Invoice & e-Way Bill Exchange`.
- **Field-by-Field Keyboard Flow**:
  1. **e-Invoice Register / Queue Table (`GET /api/v1/companies/{companyId}/gst/einvoice`)**:
     - Automatically lists all eligible posted vouchers in the period with columns: `Voucher Date`, `Voucher No`, `Doc Type` (`INV`/`CRN`/`DBN`), `Party Name & GSTIN`, `Invoice Value (₹)`, **`30-Day Window Status`** (`Eligible — N days left` / `EXPIRED (> 30 days)`), `IRN Status` (`PENDING_GENERATION`, `GENERATED`, `CANCELLED`, `FAILED`, `EXPIRED_30_DAY`), `IRN` (64-char `JetBrains Mono`), `Ack No & Ack Date`.
     - Zero manual raw UUID typing required! User selects row(s) via arrow keys / `Space`.
  2. **30-Day Reporting Window Guard (Mandatory GSTN Rule)**:
     - Before generation, server computes `ChronoUnit.DAYS.between(voucherDate, LocalDate.now())` (configurable rule-pack threshold = `30` days). If `> 30` days, generation is rejected with `422 MC-EINVOICE-WINDOW-EXPIRED` and surfaced clearly in UI & Swing register!
  3. **Live Generate (`Alt+G` / Action Button — Disabled-by-Default SPI)**:
     - Builds complete **NIC IRP Schema v1.1** (`Version: "1.1"`, `TranDtls`, `DocDtls`, `SellerDtls` with `Gstin, LglNm, Addr1, Loc, Pin, Stcd`, `BuyerDtls` with `Gstin, LglNm, Pos, Addr1, Loc, Pin, Stcd`, `ItemList[]` with `SlNo, PrdDesc, IsServc, HsnCd, Qty, Unit, UnitPrice, TotAmt, AssAmt, GstRt, IgstAmt, CgstAmt, SgstAmt, CesRt, CesAmt, TotItemVal`, `ValDtls`).
     - If `EINVOICE_NIC` connector is disabled (air-gapped default), returns `503 MC-CONNECTOR-DISABLED` with direct one-click fallback to **Export Offline NIC JSON**; real `400`/`404`/`422` validation errors MUST display their actual RFC 9457 `detail` message (NEVER swallowed into a generic air-gapped toast!).
  4. **Offline NIC JSON Export (`Alt+E`) & Offline NIC Response Import (`Alt+O`)**:
     - Export downloads NIC IRP v1.1 batch JSON for upload to NIC GePP / IRP Offline Tool.
     - **Import (`POST /api/v1/companies/{companyId}/gst/einvoice/import-offline`)**: Ingests NIC IRP signed JSON response (`Irn`, `AckNo`, `AckDt`, `SignedInvoice`, `SignedQRCode`, `EwbNo`), validates voucher matching, persists `mc_einvoice_record` with `status = 'GENERATED'`, and renders **Signed QR Code preview** on the voucher invoice print!
  5. **24-Hour Cancellation Window Guard (`Alt+X` Cancel IRN)**:
     - Validates `Duration.between(ackTimestamp, Instant.now()) <= 24 hours`. If `> 24` hours, hard-blocks with `422 MC-EINVOICE-CANCEL-WINDOW-EXPIRED` (directing accountant to issue a GST Credit Note instead).
     - Requires valid NIC cancellation reason code (`1` Duplicate, `2` Data Entry Mistake, `3` Order Cancelled, `4` Others) and remarks.
- **Validation & Negative Paths**:
  - B2C unregistered invoices (without SEZ/Export) cannot generate IRN (`422 MC-EINVOICE-INELIGIBLE`).
  - Cancelled vouchers (`status = CANCELLED`) cannot generate IRN.
- **Expected Outputs & Oracles**: Strict 30-day window & 24h cancel enforcement, complete NIC IRP v1.1 JSON validation, zero outbound traffic when SPI disabled, deterministic IRN/QR persistence on offline import.

---

### `WF-STAT-010`: e-Way Bill (Part-A & Part-B) Register, Cancel, Vehicle Update, Validity Extension & Offline NIC JSON
- **Evidence**: `[manual:ewb]`, `[skill:gst-rules]` (§5.6)
- **Preconditions**: Active GST registration with `eWayBillApplicable = true`; consignment invoice value >= `eWayBillThreshold` (`₹ 50,000` default) or state threshold.
- **Navigation Entry**: Gateway -> `D -> O -> W` (`e-Way Bill Register`) or `e-Invoice / e-Way Bill` workbench -> `e-Way Bill` tab.
- **Field-by-Field Keyboard Flow**:
  1. **e-Way Bill Register (`GET /api/v1/companies/{companyId}/gst/ewaybill`)**:
     - Lists eligible consignment vouchers (and linked e-Invoices) with `Voucher No`, `Date`, `Party`, `Consignment Value (₹)`, `Transport Mode` (`ROAD`/`RAIL`/`AIR`/`SHIP`), `Vehicle No / Trans Doc No`, `Distance (km)`, `EWB No`, `Valid Upto`, `Status` (`PENDING`, `GENERATED`, `PART_B_UPDATED`, `EXTENDED`, `CANCELLED`).
  2. **Part-A & Part-B Capture Form**:
     - `transportMode` (`1` Road, `2` Rail, `3` Air, `4` Ship), `vehicleType` (`R` Regular / `O` ODC), `vehicleNumber` (regex validated for Road), `transporterId` (15-char GSTIN/Transin), `transporterName`, `transportDocNo`, `transportDocDate`, `distanceKm` (`>= 1` and `<= 4000`).
     - Persists Part-B fields on `mc_eway_bill_record` so both Live SPI Generate and **Offline NIC EWB JSON Export** serialize the user's real Part-B details (NEVER hardcoding `"ROAD"` and `50 km`!).
  3. **Lifecycle Operations**:
     - **Generate EWB** (live SPI if enabled, or **Export Offline NIC EWB JSON** + **Import NIC EWB Response JSON** for air-gapped operation).
     - **Update Part-B Vehicle (`POST /gst/ewaybill/{voucherId}/update-part-b`)**: Records new vehicle/transport doc, reason code (`1` Break Down, `2` Transshipment, `3` Others, `4` First Time), place of change, and updates `mc_eway_bill_record` + audit trail.
     - **Extend Validity (`POST /gst/ewaybill/{voucherId}/extend-validity`)**: Validates 8-hour window before/after expiry, requires reason code (`1` Natural Calamity, `2` Law & Order, `3` Transshipment, `4` Accident, `99` Others), remaining distance, and extends `validUpto`.
     - **Cancel EWB (`POST /gst/ewaybill/{voucherId}/cancel`)**: Enforces 24-hour cancellation window (and blocks if verified in transit) with reason code & remarks.
- **Validation & Negative Paths**:
  - Road mode without `vehicleNumber` AND without `transporterId` (Part-A only) -> `422`.
  - Cancel after 24h -> `422 MC-EWAYBILL-CANCEL-WINDOW-EXPIRED`.
- **Expected Outputs & Oracles**: Full Part-A + Part-B round-trip in offline NIC JSON export & import, zero unapproved egress.

---

### `WF-STAT-011`: TDS Deduction Engine (Thresholds, Sec 197, Sec 206AA) & Form 26Q / Deduction Register
- **Evidence**: `[manual:tds]`, `[skill:gst-rules]` (§6), `[benchmark]` §4.4, `[oracle:golden]`
- **Preconditions**: Company `tds_enabled = true`; `mc_company.tan` (10-char TAN `AAAA99999A`) configured; `mc_tds_nature` sections configured (`194C`, `194I`, `194J`, `194H`, `194Q`, etc.).
- **Navigation Entry**:
  - Masters: `C / A -> S -> T` (`TDS Nature of Payment`).
  - Reports: `D -> O -> T` (`Form 26Q Quarterly TDS`) and `D -> O -> O` (`TDS Outstandings / Deduction Register`).
- **Field-by-Field Keyboard Flow**:
  1. **Voucher Posting & Automated TDS Computation**:
     - When posting an Expense / Purchase / Journal voucher to a deductee ledger with `tds_applicable = true` and assigned `tds_nature_id`:
       - **Threshold Check**: Evaluate both `single_bill_threshold` AND cumulative FY aggregate per `(company_id, fiscal_year_id, party_ledger_id, tds_nature_id)` against `annual_aggregate_threshold` (`mc_tds_nature`). If neither threshold is crossed (and party has not opted out of threshold exemption), TDS deduction is `0.00` (non-deductible below threshold); once annual aggregate crosses threshold, cumulative FY taxable amount becomes liable!
       - **Rate Determination**:
         - If deductee has active **Section 197 Lower/Zero TDS Certificate** (`lower_tds_cert_no` valid on `voucher_date` and within certificate limit): apply `lower_tds_rate_pct` (including `0%` Zero-TDS), tag deduction with `cert_no` & `reason_code = 'A'`/`'B'`.
         - Else if deductee **PAN is missing or invalid** (fails `[A-Z]{5}[0-9]{4}[A-Z]`): enforce **Section 206AA** rate `MAX(section_rate, 20.00%)`, tag `reason_code = 'C'`.
         - Else apply standard section rate (`rate_with_pan_company_pct` vs `rate_with_pan_individual_pct` based on deductee type).
  2. **Form 26Q & Deduction Register (`GET /tds/form26q`, `GET /tds/deductions`)**:
     - Filter by **Financial Year** dropdown (UUID `fiscalYearId`), **Quarter** (`Q1`–`Q4`), optional Section/Deductee/Challan status (`ALL` / `UNPAID` / `PAID`).
     - Displays KPI summary (`Total Gross`, `Total TDS Deducted`, `Total Deposited`, `Unpaid Outstandings`), **Deductions table** showing Deductee Name, PAN, Section, Voucher No (`Enter` drills to Voucher!), Voucher Date, Gross Amount, Effective Rate %, **Sec 197 Cert No / 206AA Flag**, TDS Deducted, Linked Challan BSR/Serial, Status.
- **Validation & Negative Paths**:
  - Invalid PAN format automatically triggers Sec 206AA `20%` warning banner during voucher entry and flags `206AA` in Form 26Q.
- **Expected Outputs & Oracles**: Exact match to `ORACLE-STAT-001` (`194J` Professional Fees `₹ 45,000.00` gross -> `10%` -> `₹ 4,500.00` TDS deducted & payable).

---

### `WF-STAT-012`: Challan ITNS 281 Creation, Deduction Mapping, Protean FVU 1.2 Validation/Export & TCS Form 27EQ
- **Evidence**: `[manual:tds]`, `[manual:tcs]`, `[skill:gst-rules]` (§6)
- **Preconditions**: Posted TDS/TCS deductions in selected FY & Quarter; valid 10-char Company TAN stored on `mc_company.tan`.
- **Navigation Entry**:
  - Gateway: `D -> O -> C` (`Challan Reconciliation (ITNS 281)`), `D -> O -> T` (`Form 26Q`), `D -> O -> S` (`TCS Reports — Form 27EQ`).
- **Field-by-Field Keyboard Flow**:
  1. **Record Challan ITNS 281 (`POST /tds/challans`)**:
     - Capture `bsrCode` (strict 7 digits `^[0-9]{7}$`), `challanSerialNo` (strict 5 digits `^[0-9]{5}$`), `depositDate`, `sectionCode`, `minorHead` (`200` TDS Payable by Taxpayer / `400` TDS Regular Assessment), `tdsAmount`, `surchargeAmount`, `educationCessAmount`, `interestAmount`, `fee234eAmount`, `totalAmount` (auto-summed `ExactDecimal`), optional `paymentVoucherId`, and **selected unlinked `deductionIds[]`**.
  2. **Explicit Deduction-to-Challan Mapping (`GET /tds/challans`, `POST /tds/challans/{challanId}/map`)**:
     - Accountants can list all challans for the quarter, inspect unallocated balance (`challan.tdsAmount - SUM(mapped deductions)`), and map/remap unlinked deductions to a specific challan (blocking over-allocation where `SUM(mapped) > challan.tdsAmount`).
  3. **Protean FVU 1.2 Pre-Export Validation (`POST /tds/validate-fvu`) & Export (`POST /tds/export-fvu`)**:
     - Validates EVERY Protean FVU 1.2 rule **before** emitting `.txt` / `.fvu` caret-delimited file:
       - Real 10-char Company TAN on `mc_company.tan` (STRICTLY FORBIDDEN to fabricate synthetic `"XXXX01234F"` TAN!).
       - All deductions in the quarter MUST be mapped to a real ITNS 281 challan (STRICTLY FORBIDDEN to fabricate synthetic `"0000000"` BSR / `"00000"` serial challan!).
       - Valid 7-digit BSR, 5-digit challan serial, valid deductee PAN or `"PANNOTAVBL"` with 206AA `20%` rate & `C` remark, control totals (`BH` batch header == sum of `CD` challan details == sum of `DD` deductee details).
     - Returns structured validation report (`valid: boolean`, `errors[]`, `warnings[]`); export succeeds only when `errors[]` is empty (or returns RFC 9457 `422` listing every FVU violation) and supports `.txt` (Protean FVU input file) and `.fvu` download on both Web & Swing!
  4. **TCS Statutory Computation & Form 27EQ (`GET /tds/form27eq`, `POST /tds/export-fvu?formType=27EQ`)**:
     - Computes TCS on the **exact statutory taxable base** (sales consideration / specified goods u/s 206C, NOT double-counting debtor total inclusive of GST+TCS unless mandated by section rules!) for ledgers linked to `mc_tds_nature` where `is_tcs = true`.
     - Renders Form 27EQ quarterly summary (Collection Register, Challan ITNS 281 mapping, Protean FVU 1.2 27EQ export) via `D -> O -> S`.
- **Validation & Negative Paths**:
  - Missing `mc_company.tan` -> hard `422 MC-TDS-TAN-MISSING` prompting Company Alteration (`Alt+K -> Alter`).
  - Unmapped deductions -> hard `422 MC-TDS-UNLINKED-DEDUCTIONS` highlighting exact unmapped vouchers.
- **Expected Outputs & Oracles**: Valid Protean FVU 1.2 caret-delimited `FH^BH^CD^DD` file with real TAN, real BSR/Challan serials, and exact ₹ 0.00 control total match.

---

### `WF-STAT-013`: Immutable MCA Rule 3(1) Edit Log Explorer (`D -> V -> E`, `Alt+Q`, `Ctrl+O`) Across Vouchers & All 17 Master Types
- **Evidence**: `[manual:editlog]`, `[skill:acct-inv]` (§7), `[benchmark]` §4.4, `[oracle:golden]`, `[oracle:synth]`
- **Preconditions**: MCA Edit Log enabled (`mc_edit_log_version` populated automatically on every `CREATE`, `UPDATE`, `CANCEL`, `DELETE`, `APPROVE`, `REJECT`, `POST`).
- **Navigation Entry**:
  - Contextual Redline Modal: Press `Alt+Q` or `Ctrl+O` from **any** Voucher Entry, Day Book row, Approval Queue row, Master Hub/Workbench row (all 17 master types), or Company Hub (`COMPANY` entity).
  - Company-Wide Explorer: Gateway -> `D -> V -> E` (`MCA Edit Log Explorer`), Top Bar `Alt+K -> MCA Edit Log`, or `Alt+G -> MCA Edit Log Explorer`.
- **Field-by-Field Keyboard Flow**:
  1. **Company-Wide Edit Log Explorer (`GET /api/v1/companies/{companyId}/edit-log/explorer`)**:
     - Queries **`mc_edit_log_version` directly** (NOT just live `mc_journal`/`mc_ledger`/`mc_stock_item` tables!) so that:
       - **All 18 entity types** are browsable & filterable (`VOUCHER`, `COMPANY`, `ACCOUNT_GROUP`, `LEDGER`, `VOUCHER_TYPE`, `COST_CATEGORY`, `COST_CENTRE`, `CURRENCY`, `STOCK_GROUP`, `STOCK_CATEGORY`, `STOCK_ITEM`, `UOM`, `GODOWN`, `PRICE_LIST`, `BOM`, `TDS_NATURE`, `GST_REGISTRATION`, `EMPLOYEE`).
       - **`DELETE`d masters/vouchers and `CANCEL`led vouchers** remain permanently visible with their last known label/voucher number and full historical versions!
     - Supports filters: `entityType`, `operation` (`CREATE`/`UPDATE`/`CANCEL`/`DELETE`/`APPROVE`/`REJECT`/`POST`), `actorPrincipalId`, `fromDate..toDate`, free-text search (`voucherNumber` / entity name), and pagination.
     - Pressing `Enter` on any explorer row opens the **Side-by-Side Redline Diff Modal** for that `(entityType, entityId)`.
  2. **Side-by-Side Redline Diff Modal (`Alt+Q` / `Ctrl+O`)**:
     - Left/Top Version Timeline lists every immutable version `v1`, `v2`, `v3`... with `versionNo`, `operation`, `actorPrincipalId`, `changeTimestamp`, and `CANCELLED (Number Retained)` badge when cancelled.
     - Supports selecting **any two versions** to compare (default: selected version `v(n)` vs immediate predecessor `v(n-1)`, plus optional baseline selector to diff e.g. `v1` vs `v3`).
     - **Default View = *Show Altered Values Only* (`true`)**:
       - Recursively flattens nested canonical JSON (`lines[0].amount`, `lines[0].ledgerName`, `inventoryLines[0].declaredMrp`, `billAllocations[0].amount`, etc.) in BOTH Web and Swing so nested voucher line edits are rendered cleanly field-by-field — never dumped as raw unreadable JSON strings!
       - Highlights removed/previous values in redline strikethrough (`Before`) and added/new values in green/amber highlight (`After`).
     - **Press `F12` inside the modal** (Web & Swing!) to toggle between *Show Altered Values Only* and *Show All Snapshot Fields* (`UNCHANGED` rows included). Notice: `F12` MUST bind to the actual `F12` key inside the Edit Log modal (NOT silently fall through to global Screen Configure or bind only to `Ctrl+Shift+F`!).
     - Press `Ctrl+P` / `Alt+E` to print/export PDF/JSON forensic edit trail for statutory auditors (`reportSlug = "edit-log"`).
- **Validation & Negative Paths**:
  - Direct SQL `UPDATE`/`DELETE` on `mc_edit_log_version` blocked by PostgreSQL role/trigger invariants (`MC-AUDIT-IMMUTABLE`).
  - Pressing `Esc` closes only the Edit Log modal (Layer 2) and returns focus to the exact originating Day Book / Master / Voucher row.
- **Expected Outputs & Oracles**: Exact match to `ORACLE-STAT-001` (`Journal #1` `v1 -> v2` `₹ 45,000 -> ₹ 45,500`) and `ORACLE-STAT-005` (`Sales #1` `v1: 2500 -> v2: 2750 -> v3: CANCELLED retaining voucher_number = 1`).

---

### `WF-STAT-014`: Cryptographic `MC-AUDIT-2` Hash-Chain Verification, Fail-Closed `QUARANTINE` & Forensic Inspection
- **Evidence**: `[skill:acct-inv]` (§7), `[skill:rea-egm]` (Dual-PG18 & Fail-Closed Authority), `[manual:audit]`
- **Preconditions**: Authenticated `INSTALLATION_OWNER` or `SECURITY_AUDITOR` (or any authenticated user viewing read-only status/banner when quarantined).
- **Navigation Entry**:
  - Gateway: `D -> V -> H` (`MC-AUDIT-2 Hash-Chain Verification`) or `D -> V -> A` (`Admin & Audit Console`), Top Bar `Alt+Y -> Audit Chain Verification` / `Quarantine Console`, or `Alt+G -> Audit Chain & Quarantine Console`.
- **Field-by-Field Keyboard Flow**:
  1. **Run Cryptographic Chain Verification (`GET /api/v1/admin/audit/verify`)**:
     - Walks every row in `mc_audit_event` ordered strictly by `sequence_no ASC`, recomputing `SHA-256(prev_hash || '|' || sequence_no || '|' || canonical_payload)` using RFC 8785 JCS canonicalization and checking zero sequence gaps (`sequence_no == expected`).
     - Returns `{ verified, verifiedCount, lastSequenceNo, lastHash, quarantined, quarantineReason, failureSequenceNo, failureDetail, verifiedAt }`.
  2. **Fail-Closed `QUARANTINE` Enforcement**:
     - On ANY tamper, deletion, hash mismatch, or sequence gap (`verified == false`), server (`AuthorityGuard`) immediately transitions the installation to **`QUARANTINED`** (`quarantined = true`, persisted reason citing exact broken `sequence_no` and hash mismatch).
     - `QuarantineEnforcementFilter` immediately rejects ALL mutating business API requests (`POST`/`PUT`/`PATCH`/`DELETE` on vouchers, masters, statutory mutations, etc.) with **HTTP `503 Service Unavailable`** and RFC 9457 error code **`MC-SYSTEM-QUARANTINED`**.
     - **Both Web (`ui/`) AND Swing (`desktop/`)** MUST:
       - Detect `verified === false` OR `systemStatus.quarantined === true` OR any `503 MC-SYSTEM-QUARANTINED` API response immediately.
       - Update global shell state (`companyContext.quarantined` on Web; persistent red alert quarantine banner on `MoneyCraftDesktopFrame` in Swing!) showing the exact `quarantineReason` and `failureDetail` — NEVER displaying `"OK"` on a failed chain!
       - Provide one-click navigation directly into the **Forensic Audit & Quarantine Console** (`?tab=audit` / `?tab=quarantine` honored on Web; dedicated Quarantine & Audit panel on Swing).
  3. **Read-Only Forensic Event Inspection (`GET /api/v1/admin/audit/events`)**:
     - Permitted **even while `QUARANTINED`** for `INSTALLATION_OWNER` and `SECURITY_AUDITOR`!
     - Lists paginated `mc_audit_event` rows (`sequenceNo`, `eventTimestamp`, `companyId`, `actorPrincipalId`, `eventType`, `entityType`, `entityId`, `prevHash`, `eventHash`, `chainStatus`: `VALID` / `BROKEN_LINK` / `HASH_MISMATCH`) with jump-to-broken-sequence (`failureSequenceNo`) and forensic JSON/PDF export.
  4. **Manual Quarantine (`POST /api/v1/admin/quarantine/enter`) & Controlled Recovery Ceremony (`POST /api/v1/admin/quarantine/recover`)**:
     - `INSTALLATION_OWNER` may manually enter Quarantine with mandatory incident `reason` (`>= 10` chars).
     - Recovery requires explicit `recoveryReason` + re-verification proof (`POST /admin/quarantine/recover`); refused if hash-chain tamper remains unresolved unless restored from verified PITR backup (`forceRecover` audit-logged to Authority DB).
- **Validation & Negative Paths**:
  - Non-owner/non-auditor calling `/admin/quarantine/enter` or `/admin/quarantine/recover` -> `403 Forbidden`.
  - Mutating voucher/master POST during Quarantine -> `503 MC-SYSTEM-QUARANTINED` (fail-closed, zero partial writes).
- **Expected Outputs & Oracles**: Exact match to `ORACLE-STAT-005` (`MC-AUDIT-2` tamper -> `verified: false`, fail-closed `503`, prominent alert + forensic sequence inspection on BOTH Web and Swing).

---

## 3. Exact Quantitative Statutory & Audit Oracles (`ORACLE-STAT-001`..`ORACLE-STAT-005`)

> **Oracle Integrity Note**: As verified in `argon_workspace/windows_lab_oracles/`, raw Tally HTTP exports `100000/reports/gstr1.json`, `gstr3b.json`, and `synthetic/exports/reports/tds_form_26q.json` contain Tally report-name-not-found placeholders (`"Could not find Report ..."`). The authoritative numerical ground truths below are pinned directly from the SHA-256 verified TallyPrime 1.1.7.2 oracle summaries (`parity_golden_summary.json`, `100000/summary_oracle.json`, `synthetic_summary_oracle.json`, `storage_mutation_matrix.json`) and `TALLY_PARITY_BENCHMARK.md` §4.4 / `KNOWLEDGE_BASE.md` §6.2–§6.5. Every calculation MUST match to **`₹ 0.00` variance**.

### `ORACLE-STAT-001` — `MoneyCraft Parity Benchmark` (GSTR-1, GSTR-3B, GSTR-9, TDS 26Q & MCA Edit Log)
- **Source**: `[oracle:golden]`, `[benchmark]` §4.4, `[kb]` §6.2
- **Company**: `MoneyCraft Parity Benchmark` (`33AABCM1234A1Z5`, Tamil Nadu `33`, FY `2025-26`)
- **Pinned Ground-Truth Assertions**:
  - **GSTR-1 Outward B2B** (2 B2B invoices: `SAL-INTRA-01` to Tamil Nadu `33` & `SAL-INTER-01` to Karnataka `29`):
    - Total Outward Taxable Value: **`₹ 1,47,800.00`**
    - Total Outward Tax: **`₹ 20,064.00`** (Intra-state CGST + SGST + Inter-state IGST per HSN slabs `90189099` and `90251190`)
    - Uncertain Transactions: **`0`**
  - **GSTR-3B Monthly Summary**:
    - Table `3.1(a)` Outward Taxable Supplies Tax: **`₹ 20,064.00`**
    - Table `4A(5)` Eligible Input Tax Credit (from inward B2B purchases): **`₹ 19,908.00`**
    - Table `6.1` Net Tax Payable after Rule 88A set-off: **`₹ 156.00`** (Cr payable)
  - **One-Click GSTR-9 Annual Return**:
    - `Books == GSTR-1 == GSTR-3B == GSTR-9` variance = **`₹ 0.00`** across Taxable Value, IGST, CGST, SGST, and Cess.
  - **TDS Form 26Q (Section `194J` — Professional Fees)**:
    - Voucher `Journal #1`: Gross Professional Fees **`₹ 45,000.00`** -> `10%` TDS **`₹ 4,500.00`** -> Net Payable to Consultant **`₹ 40,500.00`**.
    - After ITNS 281 Challan payment of `₹ 4,500.00` (real 7-digit BSR & 5-digit serial), `Unpaid TDS = ₹ 0.00` and Protean FVU 1.2 control totals balance to `₹ 0.00`.
  - **MCA Edit Log**:
    - `Journal #1` altered (`v1 -> v2`) records immutable redline diff with `Show Altered Values Only` enabled by default (`F12` toggles full snapshot).

### `ORACLE-STAT-002` — `ABC & Co` (`100000`) Uncertain Transactions & Asymmetric Tax Triage
- **Source**: `[oracle:100000]`, `[benchmark]` §4.4, `[kb]` §6.2
- **Company**: `ABC & Co` (`100000`, `2026-04-01 .. 2026-09-01`)
- **Pinned Ground-Truth Assertions**:
  - **Unclassified Duties & Taxes Detection**: `ABC & Co` ledgers `CGST` / `SGST` under `Duties & Taxes` carry `tax_type = Others/NONE`. Vouchers posting to those ledgers MUST be detected under **`UNCLASSIFIED_DUTY_LEDGER_POSTING`** in `GET /gst/uncertain-transactions` (NOT silently dropped!).
  - **1-Paisa Asymmetric CGST/SGST Variance**: Voucher posting `CGST = ₹ 449.21` vs `SGST = ₹ 449.22` (total `₹ 898.43`) MUST surface as **`TAX_COMPUTATION_MISMATCH`** (`0.01` delta).
  - **Resolution Proof**:
    - Calling `Resolve` (assigning `CGST`/`SGST` tax heads & recomputing) moves the voucher out of Uncertain into GSTR-1/3B with real non-zero taxable & tax amounts.
    - Calling `Accept As Is` on the 1-paisa variance preserves the exact posted `₹ 449.21` / `₹ 449.22` amounts (NEVER zeroing out `assessable_value = 0.00`!).

### `ORACLE-STAT-003` — Golden Vector A: Rel 7.2 Tobacco Deemed MRP, RCM & `appropriate_for = 'GST'` Freight Apportionment
- **Source**: `[skill:gst-rules]` (§2, §4), `[kb]` §6.1, `[benchmark]` §4.4
- **Pinned Ground-Truth Assertions**:
  1. **Tobacco Deemed MRP — GST Only (`SAL-TOB-MRP-01`)**:
     - Stock Item: Tobacco Pack (`isTobaccoMrpItem = true`, `declaredMrp = ₹ 280.00`, `qty = 10 PACK`, wholesale selling rate `₹ 220.00`, `R_GST = 28%`, `R_Cess = 0%`, intra-state):
     - `GrossMRP = 10 × 280.00 = ₹ 2,800.00`
     - `AssessableValue = ROUND_HALF_UP(2800.00 × 100 / 128, 2) = ₹ 2,187.50`
     - `CGST (14%) = ₹ 306.25`, `SGST (14%) = ₹ 306.25`, `Total Tax = ₹ 612.50` (`2,187.50 + 612.50 = 2,800.00` exact!).
  2. **Tobacco Deemed MRP — GST + Ad-Valorem Cess + Specific Cess per Unit (Mandatory Rel 7.2 Regression Check)**:
     - Same item with `R_GST = 28%`, `R_Cess = 12%`, `C_per_unit = ₹ 5.00/pack`:
     - `Divisor = 100 + 28 + 12 = 140` (NOT `128`!)
     - `AssessableValue = ROUND_HALF_UP(2800.00 × 100 / 140, 2) = ₹ 2,000.00`
     - `CGST (14%) = ₹ 280.00`, `SGST (14%) = ₹ 280.00`, `Ad-valorem Cess (12%) = ₹ 240.00`, `Per-Unit Cess (10 × 5.00) = ₹ 50.00`, `Total Cess = ₹ 290.00`.
  3. **Reverse Charge Mechanism (`PUR-RCM-01`)**:
     - GTA Transport Purchase `₹ 4,000.00` @ `5%` intra-state RCM (`isReverseCharge = true`):
     - `CGST = ₹ 100.00`, `SGST = ₹ 100.00`, Total RCM Tax = `₹ 200.00`.
     - Appears in **GSTR-3B Table 3.1(d) (`₹ 200.00`, strictly Cash in Table 6.1)** AND **Table 4A(3) (`₹ 200.00` Eligible RCM ITC)**.
  4. **Freight Apportionment (`appropriate_for = 'GST'`, `BY_VALUE`)**:
     - Line A `₹ 10,000` (18% GST) + Line B `₹ 5,000` (12% GST) + Freight `₹ 1,500` (`appropriate_for = 'GST'`, `BY_VALUE`):
     - Line A Assessable = `₹ 11,000` (`18%` tax = `₹ 1,980`), Line B Assessable = `₹ 5,500` (`12%` tax = `₹ 660`), Total Tax = `₹ 2,640.00`.

### `ORACLE-STAT-004` — Rel 7.2 IMS Partial ITC Reduction, Period Shift & GSTR-2B 4-Status Matching
- **Source**: `[manual:ims]`, `[manual:gstr2b]`, `[skill:gst-rules]` (§5.2–§5.3)
- **Pinned Ground-Truth Assertions**:
  - Import 4 portal invoices for period `042026` (total portal ITC `₹ 10,000.00`):
    - Inv #1 (`₹ 4,000.00` ITC): Exact match in Books -> `MATCHED` -> IMS `ACCEPT` with `reducedItcAmount = ₹ 500.00` (remarks `"Rule 42 non-business partial reversal"`) -> GSTR-3B Table 4A(5) = `₹ 4,000.00`, Table 4B(2) = `₹ 500.00`, Net ITC = **`₹ 3,500.00`**.
    - Inv #2 (`₹ 3,000.00` ITC): Amount differs by `₹ 25.00` (> `₹ 1.00` tolerance) -> `MISMATCHED` -> IMS `PENDING` shifted to `052026` -> `042026` GSTR-3B ITC contribution = **`₹ 0.00`**; `052026` GSTR-3B ITC contribution = **`₹ 3,000.00`** upon acceptance.
    - Inv #3 (`₹ 2,000.00` ITC): Not in Books -> `AVAILABLE_ONLY_IN_2B` -> IMS `REJECT` (`excludeFromGstr3b = true`, remarks `"Goods not received"`) -> GSTR-3B ITC contribution = **`₹ 0.00`** AND excluded from GSTR-9 Table 8A.
    - Inv #4 (`₹ 1,000.00` ITC): `NO_ACTION` (deemed accepted) -> GSTR-3B Table 4A(5) contribution = **`₹ 1,000.00`**.
    - Book Purchase #5 (`₹ 1,500.00` ITC): Posted in Books, absent from portal -> appears in GSTR-2B **`AVAILABLE_ONLY_IN_BOOKS`** AND IMS **`Books View` (`F9`)**.
  - Total `042026` Net Eligible IMS ITC in GSTR-3B Table 4C = **`₹ 4,500.00`** (`3,500 + 0 + 0 + 1,000`).

### `ORACLE-STAT-005` — `MoneyCraft Diff Lab` (`S3 -> S4 -> S5`) MCA Edit Log Continuity & `MC-AUDIT-2` Tamper -> Quarantine
- **Source**: `[oracle:synth]`, `[skill:acct-inv]` (§7)
- **Pinned Ground-Truth Assertions**:
  - **Voucher Edit & Cancel Continuity (`S3 -> S4 -> S5`)**:
    - `v1` (`CREATE`): Sales Voucher `#1`, Amount `₹ 2,500.00`.
    - `v2` (`UPDATE`): Altered Amount `₹ 2,750.00` (`diffSummary` shows `2500.00 -> 2750.00` and line-level field diff).
    - `v3` (`CANCEL`): Cancelled (`status = CANCELLED`, GL postings `0.00`, **`voucher_number = "1"` permanently retained**).
    - **GSTR-1 Table 13 Document Summary**: `Sales` series reports `from = 1`, `to = 1`, `totalIssued = 1`, `cancelled = 1`, `netIssued = 0`.
    - **Edit Log Explorer**: Shows all 3 versions AND retains deleted master snapshots (e.g., deleted Ledger / Stock Item / Godown across all 17 master types).
  - **`MC-AUDIT-2` Tamper -> Fail-Closed `QUARANTINE`**:
    - Mutating any column or `event_hash` of a single row in `mc_audit_event` (e.g., `sequence_no = K`) causes `GET /api/v1/admin/audit/verify` to return `verified: false`, `failureSequenceNo: K`, `quarantined: true`.
    - Subsequent `POST /api/v1/companies/{id}/vouchers` MUST fail with **`503 Service Unavailable`** (`MC-SYSTEM-QUARANTINED`).
    - `GET /api/v1/admin/audit/events` remains readable by `INSTALLATION_OWNER` / `SECURITY_AUDITOR` showing `sequence_no = K` flagged `HASH_MISMATCH`.
    - Both Angular Web and Java 25 Swing display a prominent red **SYSTEM QUARANTINED** alert banner citing `sequence_no = K` (NEVER `"OK"`!).
