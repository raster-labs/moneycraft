# Wave 6 — Statutory Compliance (GST Engine, GSTR-1/2B/3B/9, IMS, e-Invoice/e-Way Bill, TDS 26Q/27EQ/FVU 1.2) & MCA Edit Log / `MC-AUDIT-2`: Deep Parity Gap Matrix

> **Audit Integrity Statement (`GEN-001`–`GEN-006`, `SEC-015`)**: Every gap below is derived strictly from reading real Spring Boot 4.1 controllers/services/Flyway SQL (`server/`), Angular 22 components/services/models (`ui/`), and Java 25 Swing panels/client (`desktop/`) against Wave 6 clean-room specifications (`WORKFLOW_SPEC.md`, `SHORTCUT_SPEC.md`). Zero files outside `moneycraft-target/execution/parity/wave-06/` were modified.

---

## 1. Executive Summary & Prioritized Gap Totals

| Owning Layer | Primary Owner Agent(s) | `P0` Critical | `P1` High | `P2` Medium | Total Gaps |
|---|---|---:|---:|---:|---:|
| **Layer A: Spring Boot 4.1 Server & PG18 Schema (`server/`)** | `mc-spring-backend-engineer`, `mc-db-schema-architect` | 12 | 3 | 1 | **16** |
| **Layer B: Angular 22 Signals Web (`ui/`)** | `mc-angular-ux-engineer` | 10 | 2 | 2 | **14** |
| **Layer C: Java 25 Swing Desktop (`desktop/`)** | `mc-swing-desktop-engineer` | 10 | 3 | 1 | **14** |
| **Wave 6 Grand Total** | — | **32** | **8** | **4** | **44** |

### Top Systemic Findings Requiring Immediate Wave 6 Remediation
1. **Every Swing Statutory & Audit Report Is a Broken 1-Row `0.00` Stub (`GAP-W6-SWG-001`..`010`)**: `ReportsWorkbenchPanel.populateGenericReportJson` discards all real server DTOs; `STAT_REPORT:EINVOICE`/`EWAY_BILL` silently load GSTR-1; IMS hardcodes fake `"IMS-INV-001"`; GSTR-9 & TDS hardcode `"2026-27"`/`"Q1"` with wrong query parameter `financialYear` (ignored by backend `fiscalYearId`) and crash Jackson parsing `.xlsx`/`.fvu` binary/text bytes as `JsonNode`; and **`AUDIT:HASH_CHAIN` prints `"OK"` even when `verified: false` (tampered audit chain)** while Swing has ZERO Quarantine banner or recovery UI!
2. **Real Statutory Calculation & Compliance Bugs on Server (`GAP-W6-SRV-001`..`014`)**: Tobacco Deemed MRP divisor omits ad-valorem `resolvedCess` (both server & Web!) and hardcodes `cess_per_unit = 0`; GSTR-1 lacks `AT`, `ATADJ`, Table 8 `Exempt/Nil`, real GSTN JSON schema, and natural numeric Table 13 sorting; **GSTR-2B Reconciliation is 100% missing**; GSTR-3B lacks Tables 3.2/5/6.1 & JSON export; GSTR-9 Table `8A` dumps all IMS ITC unfiltered into `igstAmount`; e-Invoice lacks 30-day & 24-hour window enforcement and register/offline-import endpoints; Protean FVU 1.2 fabricates fake TAN (`"XXXX01234F"`) & fake `"0000000"` challans; TDS engine skips single/annual thresholds & Sec 197 rates; Edit Log Explorer omits 14 of 17 master types & all deleted items; and `MC-AUDIT-2` lacks a read-only forensic event listing endpoint during Quarantine.
3. **Angular Web Statutory Workbenches Drop Data, Ignore Gateway Query Params & Hide Key Tables (`GAP-W6-WEB-001`..`012`)**: Five statutory/admin components completely ignore `?view=`/`?tab=` deep-links from Gateway `D -> O` and `D -> V`; GSTR-9 hides Tables 5, 7, 8, 9, 10–16, 18, and Variance; e-Invoice forces typing a raw UUID and swallows 404/422 errors into a hardcoded air-gapped string; IMS hijacks global `Alt+P` (`menu.print`) for Pending and hides the effective period picker on Pending; and Admin Console drops `failureDetail` and fails to propagate `verified: false` into the global Quarantine banner.

---

## 2. Master Wave 6 Parity Status Matrix

| Workflow ID | Capability Domain | Server (`server/`) | Web (`ui/`) | Swing (`desktop/`) | Overall Status |
|---|---|---|---|---|---|
| `WF-STAT-001` | Multi-GSTIN, 6-Tier Inheritance & Freight Apportionment | **PARTIAL** | **PARTIAL** | **PARTIAL** | **PARTIAL** |
| `WF-STAT-002` | RCM & Rel 7.2 Tobacco Deemed MRP Valuation | **BEHAVIOR_DRIFT** | **BEHAVIOR_DRIFT** | **PARTIAL** | **FAIL** |
| `WF-STAT-003` | GST Uncertain Transactions (`Ctrl+J`, Resolve, Accept) | **BEHAVIOR_DRIFT** | **PARTIAL** | **MISSING** | **FAIL** |
| `WF-STAT-004` | Form GSTR-1 (All 12 Sections, Phase III HSN, Table 13, GSTN JSON/PDF) | **PARTIAL** | **PARTIAL** | **FAIL** (1-row stub) | **FAIL** |
| `WF-STAT-005` | GSTR-2B Reconciliation Workbench (4-Status, Tolerance) | **MISSING** | **MISSING** | **MISSING** | **MISSING** |
| `WF-STAT-006` | Rel 7.2 IMS Workbench (`F6`–`F9`, Batch, Partial ITC, GSTIN Lookup, Export) | **PARTIAL** | **PARTIAL** | **FAIL** (hardcoded `IMS-INV-001`) | **FAIL** |
| `WF-STAT-007` | Form GSTR-3B (Tables 3.1/3.2/4/5/6.1, Rule 88A, JSON/PDF) | **PARTIAL** | **PARTIAL** | **FAIL** (1-row stub) | **FAIL** |
| `WF-STAT-008` | One-Click GSTR-9 Annual Return (Tables 4–18, Variance, Multi-GSTIN, `.xlsx`/`.json`) | **BEHAVIOR_DRIFT** | **PARTIAL** | **FAIL** (param + Jackson crash) | **FAIL** |
| `WF-STAT-009` | e-Invoice (IRP v1.1, 30-Day Window, 24h Cancel, Register, Offline Import) | **PARTIAL** | **FAIL** | **FAIL** (loads GSTR-1!) | **FAIL** |
| `WF-STAT-010` | e-Way Bill (Part-A/B Register, Cancel, Vehicle Update, Extend, Offline JSON) | **PARTIAL** | **FAIL** | **FAIL** (loads GSTR-1!) | **FAIL** |
| `WF-STAT-011` | TDS Engine (Thresholds, Sec 197, Sec 206AA) & Form 26Q Register | **BEHAVIOR_DRIFT** | **PARTIAL** | **FAIL** (stub + wrong param) | **FAIL** |
| `WF-STAT-012` | Challan ITNS 281 Mapping, Protean FVU 1.2 Validator/Export & TCS Form 27EQ | **BEHAVIOR_DRIFT** | **PARTIAL** | **FAIL** (Jackson crash) | **FAIL** |
| `WF-STAT-013` | MCA Rule 3(1) Edit Log Explorer (18 Types + Deleted) & Redline Diff (`F12`) | **PARTIAL** | **PARTIAL** | **FAIL** (wrong keys + `F12` bug) | **FAIL** |
| `WF-STAT-014` | `MC-AUDIT-2` Hash-Chain Verifier, Fail-Closed `QUARANTINE` & Forensic Inspection | **PARTIAL** | **PARTIAL** | **FAIL** (prints `"OK"` on tamper!) | **FAIL** |

---

## 3. Detailed Gap Ledger — Layer A: Spring Boot 4.1 Server & PG18 Schema (`server/`)

### `GAP-W6-SRV-001` — Tobacco Deemed MRP Formula Omits Ad-Valorem Cess % and Hardcodes `cess_per_unit = 0`
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflow**: `WF-STAT-002`, `ORACLE-STAT-003`
- **Evidence (`file:line`)**:
  - `server/src/main/java/com/raster/moneycraft/statutory/service/GstAndTdsComputationService.java:1439-1443` — computes `BigDecimal divisor = HUNDRED.add(resolvedRate);`, completely omitting `resolvedCess` (ad-valorem cess percentage).
  - `server/src/main/java/com/raster/moneycraft/statutory/service/GstAndTdsComputationService.java:901` — `cess_per_unit` contribution is hardcoded `BigDecimal.ZERO` instead of computing `qty * stockItem.cess_per_unit`.
- **Acceptance Criteria**:
  1. Compute Tobacco Deemed Assessable Value as `ROUND_HALF_UP(qty * declaredMrp * 100 / (100 + resolvedGstRatePct + resolvedCessRatePct), scale)`.
  2. Compute total Cess as `ROUND_HALF_UP(assessableValue * resolvedCessRatePct / 100, scale) + ROUND_HALF_UP(qty * cessPerUnit, scale)` for all items (both MRP and standard).
  3. Enforce `422 MC-GST-MRP-REQUIRED` if `isTobaccoMrpItem == true` and resolved `declaredMrp <= 0`.
- **Verification**: Real PG18 integration test asserting `ORACLE-STAT-003` both GST-only (`divisor=128 -> ₹ 2,187.50`) and GST+12% Cess+`₹ 5/pack` (`divisor=140 -> ₹ 2,000.00`, Cess `₹ 290.00`).

### `GAP-W6-SRV-002` — GST 6-Tier Override, Uncertain Detection Gaps, Missing Inline `/resolve` & Bogus `0.00` `acceptUncertainConflict`
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflow**: `WF-STAT-001`, `WF-STAT-003`, `ORACLE-STAT-002`
- **Evidence (`file:line`)**:
  - `server/src/main/java/com/raster/moneycraft/statutory/service/GstAndTdsComputationService.java:1230` — `buildStoredTaxableUnits` passes `null` for `lineRateOverride` on inventory lines.
  - `server/src/main/java/com/raster/moneycraft/statutory/service/GstAndTdsComputationService.java:751-869` — `persistGstAllocationsIfApplicable` never flags `VOUCHER_LINE_OVERRIDE` (Tier 1 override) and never validates GSTIN ISO-7064 Mod-36 checksum (checks blank only).
  - `server/src/main/java/com/raster/moneycraft/statutory/web/GstStatutoryController.java:158-183` — exposes only `/accept-conflict`; ZERO inline `/gst/uncertain-transactions/{voucherId}/resolve` endpoint.
  - `server/src/main/java/com/raster/moneycraft/statutory/service/GstAndTdsComputationService.java:605-743` — `acceptUncertainConflict` inserts a synthetic `0.00` `mc_tax_allocation` row for `UNCLASSIFIED_DUTY_LEDGER_POSTING` and returns `"0.00"` tax fields instead of preserving/recomputing real amounts.
- **Acceptance Criteria**:
  1. Detect all 7 uncertain categories (`MISSING_OR_INVALID_GSTIN` w/ Mod-36 checksum, `MISSING_HSN_SAC` w/ 4/6-digit check, `VOUCHER_LINE_OVERRIDE`, `TAX_COMPUTATION_MISMATCH`, `UNCLASSIFIED_DUTY_LEDGER_POSTING`, `POS_MISMATCH`, `INCOMPLETE_EXPORT_OR_CDN_INFO`).
  2. Add `POST /api/v1/companies/{companyId}/gst/uncertain-transactions/{voucherId}/resolve` accepting corrected GSTIN/POS/HSN/rate/duty-tax-head/export-or-CDN metadata, updating master/voucher cleanly with Edit Log version, atomically recomputing `mc_tax_allocation`, and returning non-zero recomputed amounts.
  3. Fix `acceptUncertainConflict` to preserve actual posted taxable & tax ledger amounts (never inserting `0.00` rows) and reject hard portal-fatal `INVALID_GSTIN_CHECKSUM` acceptance on B2B.
- **Verification**: Real PG18 test verifying `ORACLE-STAT-002` (`ABC & Co` unclassified duties resolved + 1-paisa asymmetric CGST `449.21` / SGST `449.22` preserved on accept).

### `GAP-W6-SRV-003` — GSTR-1 Missing `AT`/`ATADJ`/Table 8 `EXEMPT`, Incomplete `EXP`/`CDNR`/`CDNUR`, Broken Table 13 Sort & Non-GSTN JSON Export
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer`, `mc-db-schema-architect` | **Workflow**: `WF-STAT-004`, `ORACLE-STAT-001`, `ORACLE-STAT-005`
- **Evidence (`file:line`)**:
  - `server/src/main/java/com/raster/moneycraft/statutory/service/GstReturnsAndImsService.java:101-363` & `StatutoryDtos.java:316-338` — zero `at` (Table 11A), zero `atadj` (Table 11B), zero `exempt` (Table 8: `EXEMPT`/`NIL_RATED`/`NON_GST` rows leak into `b2b`/`b2cs` at `lines 245-301`).
  - `GstReturnsAndImsService.java:199-244` — `EXP` hardcodes `portCode = null, shippingBillNo = null, shippingBillDate = null` (`lines 237-239`); `CDNR`/`CDNUR` omit `reasonCode`, `originalInvoiceNumber`, `originalInvoiceDate`; unregistered B2CS credit notes misrouted into `cdnur` instead of netting into `b2cs`.
  - `GstReturnsAndImsService.java:1364-1380` — Table 13 Document Summary uses SQL `MIN(j.voucher_number)` / `MAX(j.voucher_number)` (lexicographical `"10" < "2"`!), omits `number_series_id` grouping, and ignores `mc_unused_voucher_number`.
  - `GstReturnsAndImsService.java:365-404` — `exportGstr1Json` emits MoneyCraft camelCase DTO fields and hardcodes `"hash": "hash"` instead of official GSTN schema (`ctin`, `inv[{inum, idt, val, pos, rchrg, itms[{num, itm_det:{rt, txval, iamt, camt, samt, csamt}}]}]`, `hsn:{hsn_b2b, hsn_b2c}`, `doc_issue`).
- **Acceptance Criteria**:
  1. Populate all 12 GSTR-1 sections (`b2b`, `b2cl`, `b2cs` net of B2CS notes, `cdnr`, `cdnur` B2CL/EXP only, `exp` with real port/shipping bill metadata, `at`, `atadj`, `exempt` Table 8, Phase III `hsnB2b`/`hsnB2c`, Table 13 `docSummary` with natural numeric range + `number_series_id` + cancelled & unused counts).
  2. Emit valid GSTN Offline Utility JSON schema on `POST /gst/gstr1/export` with real SHA-256 metadata header (zero hardcoded `"hash": "hash"`).
- **Verification**: Real PG18 test verifying `ORACLE-STAT-001`, `ORACLE-STAT-005`, natural numeric sort (`INV-2` < `INV-10`), and GSTN JSON schema assertions.

### `GAP-W6-SRV-004` — GSTR-2B Reconciliation Engine & Endpoints Completely Missing
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer`, `mc-db-schema-architect` | **Workflow**: `WF-STAT-005`, `ORACLE-STAT-004`
- **Evidence (`file:line`)**:
  - `server/src/main/java/com/raster/moneycraft/statutory/web/GstStatutoryController.java` (lines 1-445) — ZERO `/gst/gstr2b` endpoints.
  - `server/src/main/java/com/raster/moneycraft/statutory/service/GstReturnsAndImsService.java` (lines 1-2213) — ZERO GSTR-2B JSON import, tolerance engine, or 4-status matching logic.
- **Acceptance Criteria**:
  1. Add Flyway migration (Expand-and-Contract) for `mc_gstr2b_import_batch` / `mc_gstr2b_entry` (with `company_id` RLS, composite FK, portal vs matched `books_voucher_id`, recon status, variance columns, tolerance metadata).
  2. Implement `POST /api/v1/companies/{companyId}/gst/gstr2b/import-json` (parses standard GSTN GSTR-2B nested JSON `data.docdata.b2b|b2ba|cdnr|cdnra|isd|impg|impgsez`, validates recipient GSTIN), `GET /api/v1/companies/{companyId}/gst/gstr2b` (accepts `gstRegistrationId`, `returnPeriod`, `toleranceAmount`, returns 4 buckets `MATCHED`, `MISMATCHED`, `AVAILABLE_ONLY_IN_2B`, `AVAILABLE_ONLY_IN_BOOKS` + Portal vs Books diff), and `POST /api/v1/companies/{companyId}/gst/gstr2b/reconcile` (manual match/unmatch/status update).
- **Verification**: Real PG18 test executing `ORACLE-STAT-004` with `₹ 1.00` tolerance verifying all 4 buckets and voucher linkage.

### `GAP-W6-SRV-005` — Rel 7.2 IMS Gaps: Schema Check, Nested JSON Import, Batch Actions, Books View, Offline Export & `GSTIN_LOOKUP` SPI Wiring
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer`, `mc-db-schema-architect` | **Workflow**: `WF-STAT-006`, `ORACLE-STAT-004`
- **Evidence (`file:line`)**:
  - `server/src/main/resources/db/migration/business/V006__statutory_gst_ims_einvoice_and_tds.sql:271-334` — `mc_ims_inward_invoice.doc_type` CHECK restricts values to `INVOICE`, `DEBIT_NOTE`, `CREDIT_NOTE`, `AMENDMENT`, unable to represent `B2BA`, `CDNRA`, `B2BDNA`, `B2BCN`, `IMPGA`, `IMPGSEZA`, `exclude_from_gstr3b`, `gstr2b_effective_period`, `gstr3b_effective_period`, `portal_igst/cgst/sgst/cess`.
  - `server/src/main/java/com/raster/moneycraft/statutory/service/GstReturnsAndImsService.java:410-775` — `importImsJson` rejects standard GSTN nested IMS/GSTR-2B JSON; zero `books-only` Books View endpoint; zero batch action endpoint; zero offline IMS JSON export endpoint; zero `GSTIN_LOOKUP` call even though `StatutoryConnectorConfiguration.java` already registers `GSTIN_LOOKUP` SPI!
- **Acceptance Criteria**:
  1. Expand `mc_ims_inward_invoice` (`ims_section` covering `B2B`/`B2BA`/`B2BCN`/`B2BDN`/`CDNRA`/`B2BDNA`/`IMPGA`/`IMPGSEZA`, per-head `portal_igst`/`cgst`/`sgst`/`cess`, `exclude_from_gstr3b`, `gstr2b_effective_period`, `gstr3b_effective_period`).
  2. Support both standard nested GSTN IMS JSON & flat format in `POST /gst/ims/import-json`.
  3. Add `GET /gst/ims/books-view` (`Available Only in Books`), `POST /gst/ims/actions/batch`, `POST /gst/ims/export-json` (GSTN IMS offline upload schema), and `POST /gst/gstin-lookup` wired to disabled-by-default `GSTIN_LOOKUP` SPI with local cache fallback and strict `503 MC-CONNECTOR-DISABLED` when air-gapped.
  4. Enforce GSTN rule preventing `PENDING` on original Credit Notes without eligible reduction/remarks rules and enforcing `0 <= reducedItcAmount <= portalItcAmount`.
- **Verification**: Real PG18 test verifying `ORACLE-STAT-004`, batch action idempotency, nested GSTN JSON round-trip, and zero outbound HTTP when `GSTIN_LOOKUP` disabled.

### `GAP-W6-SRV-006` — GSTR-3B Missing Tables 3.2, 5, 6.1 (Rule 88A Cross-Utilization) & Offline JSON Export Endpoint
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflow**: `WF-STAT-007`, `ORACLE-STAT-001`, `ORACLE-STAT-003`
- **Evidence (`file:line`)**:
  - `server/src/main/java/com/raster/moneycraft/statutory/service/GstReturnsAndImsService.java:781-873` — computes only Table 3.1 & partial Table 4; completely omits **Table 3.2** (Inter-state unregistered/composition/UIN by POS), **Table 5** (Exempt/Nil/Non-GST inward), and **Table 6.1** (Rule 88A ITC utilization vs Cash breakup).
  - `server/src/main/java/com/raster/moneycraft/statutory/web/GstStatutoryController.java:239-258` — ZERO `POST /gst/gstr3b/export` endpoint.
- **Acceptance Criteria**:
  1. Extend `Gstr3bReportDto` with `table32InterStateSupplies[]`, complete `table4` (`4A(1..5)`, `4B(1..2)`, `4C`, `4D`), `table5ExemptInward`, and `table61TaxPayment` enforcing CGST **Rule 88A** (IGST ITC exhausts IGST -> CGST/SGST; CGST ITC never offsets SGST; SGST ITC never offsets CGST; Table `3.1(d)` RCM paid strictly in Cash).
  2. Add `POST /api/v1/companies/{companyId}/gst/gstr3b/export` producing GSTN GSTR-3B offline JSON (`gstin`, `ret_period`, `sup_details`, `inter_sup`, `itc_elg`, `inward_sup`, `tx_pmt`).
- **Verification**: Real PG18 test asserting `ORACLE-STAT-001` (`₹ 156 Cr`), `ORACLE-STAT-003` (`₹ 200` RCM paid in Cash + `₹ 200` in `4A(3)`), and Rule 88A cross-head invariants.

### `GAP-W6-SRV-007` — One-Click GSTR-9 Defects: Multi-GSTIN Broken, Table `8A` Dumps Unfiltered ITC Into `igstAmount`, Missing Tables 10–16 & Variance Table
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflow**: `WF-STAT-008`, `ORACLE-STAT-001`
- **Evidence (`file:line`)**:
  - `server/src/main/java/com/raster/moneycraft/statutory/web/GstStatutoryController.java:260-303` — `getGstr9` & `exportGstr9` lack `gstRegistrationId` param (multi-GSTIN broken) and lack `sections` (`ALL_SECTIONS` vs `HSN_ONLY`).
  - `server/src/main/java/com/raster/moneycraft/statutory/service/GstReturnsAndImsService.java:879-1060` — `table4` `4N` omits `4G` RCM; `table6` omits `Inputs`/`Capital Goods`/`Input Services` split; missing Tables `10–16` and `booksVsGstr1VsGstr3bVariance`; **`table8` (`lines 960-987`) sums ALL `mc_ims_inward_invoice.portal_itc_amount` ignoring `gst_registration_id`, `REJECT`, and FY period, and dumps the entire sum into `igstAmount` (`lines 972, 982`)!**
- **Acceptance Criteria**:
  1. Add `gstRegistrationId` param to `GET /gst/gstr9` and `POST /gst/gstr9/export` plus `sections` (`ALL_SECTIONS` | `HSN_ONLY`).
  2. Fix `table4` (`4N` includes `4G`), `table6` (`Inputs`/`Capital Goods`/`Input Services`), and **`table8A`** (strictly filter by `company_id`, `gst_registration_id`, FY effective periods, `action_status != 'REJECT'`, breaking out exact `igst`, `cgst`, `sgst`, `cess`).
  3. Add Tables `10–16` and `booksVsGstr1VsGstr3bVariance` DTO section; include all tables in both `.xlsx` multi-sheet workbook and `.json` export.
- **Verification**: Real PG18 test verifying multi-GSTIN isolation, Table `8A` tax-head split & REJECT exclusion, and `₹ 0.00` variance on `ORACLE-STAT-001`.

### `GAP-W6-SRV-008` — e-Invoice Missing 30-Day Window, 24-Hour Cancel Guard, Register Endpoint, Offline NIC Import & Mandatory IRP v1.1 Fields
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflow**: `WF-STAT-009`
- **Evidence (`file:line`)**:
  - `server/src/main/java/com/raster/moneycraft/statutory/service/EInvoiceAndEWayBillService.java:102-255` — ZERO 30-day reporting window validation (`voucherDate` vs today).
  - `server/src/main/java/com/raster/moneycraft/statutory/service/EInvoiceAndEWayBillService.java:257-391` — reads `ack_timestamp` (`line 282/377`) but NEVER checks `> 24 hours` cancellation window!
  - `server/src/main/java/com/raster/moneycraft/statutory/service/EInvoiceAndEWayBillService.java:957-1035` — `buildNicEinvoiceSchemaMap` omits mandatory NIC IRP v1.1 fields (`Addr1`, `Loc`, `Pin`, `UnitPrice`, `TotAmt`, real `PrdDesc`).
  - `server/src/main/java/com/raster/moneycraft/statutory/web/GstStatutoryController.java:346-407` — ZERO `GET /gst/einvoice` register/queue endpoint and ZERO `POST /gst/einvoice/import-offline` endpoint.
- **Acceptance Criteria**:
  1. Enforce 30-day reporting window (`422 MC-EINVOICE-WINDOW-EXPIRED`) on `generateEInvoice` and 24-hour window (`422 MC-EINVOICE-CANCEL-WINDOW-EXPIRED`) on `cancelEInvoice`.
  2. Add `GET /api/v1/companies/{companyId}/gst/einvoice` (register listing all eligible posted vouchers with 30-day countdown/status, IRN, AckNo, QR metadata) and `POST /api/v1/companies/{companyId}/gst/einvoice/import-offline` (ingests NIC IRP signed JSON with IRN/AckNo/SignedQRCode).
  3. Complete NIC IRP v1.1 JSON payload (`Addr1`, `Loc`, `Pin`, `UnitPrice`, `TotAmt`, `PrdDesc`, `IsServc`, `TotItemVal`).
- **Verification**: Real PG18 test verifying 31-day voucher blocked (`422`), 25-hour cancel blocked (`422`), disabled-by-default SPI (`503 MC-CONNECTOR-DISABLED`), and offline NIC JSON round-trip.

### `GAP-W6-SRV-009` — e-Way Bill Missing Register, Cancel, Part-B Update, Extend Validity, Offline Import & Hardcoded Offline JSON Export
- **Severity**: `P1` | **Owner**: `mc-spring-backend-engineer` | **Workflow**: `WF-STAT-010`
- **Evidence (`file:line`)**:
  - `server/src/main/java/com/raster/moneycraft/statutory/service/EInvoiceAndEWayBillService.java:574-595` — `exportEWayBillOfflineJson` passes `req = null`, hardcoding `mode = "ROAD"` and `distanceKm = 50` instead of reading persisted Part-B details from `mc_eway_bill_record`.
  - `server/src/main/java/com/raster/moneycraft/statutory/web/GstStatutoryController.java:380-445` — ZERO `GET /gst/ewaybill`, `POST /gst/ewaybill/{id}/cancel`, `POST /gst/ewaybill/{id}/update-part-b`, `POST /gst/ewaybill/{id}/extend-validity`, or `POST /gst/ewaybill/import-offline`.
- **Acceptance Criteria**:
  1. Persist full Part-B metadata (`transport_mode`, `vehicle_type`, `vehicle_number`, `transporter_id`, `transporter_name`, `transport_doc_no`, `transport_doc_date`, `distance_km`) and serialize real saved values in `exportEWayBillOfflineJson`.
  2. Add `GET /gst/ewaybill`, `POST /gst/ewaybill/{voucherId}/cancel` (24h guard), `POST /gst/ewaybill/{voucherId}/update-part-b`, `POST /gst/ewaybill/{voucherId}/extend-validity` (8h window guard), and `POST /gst/ewaybill/import-offline`.
- **Verification**: Real PG18 test validating Part-B persistence -> offline export -> offline import -> Part-B update -> 24h cancel guard.

### `GAP-W6-SRV-010` — Protean FVU 1.2 Fabricates Fake TAN (`"XXXX01234F"`) & Synthetic `"0000000"` Challans; Missing Pre-Validation Endpoint
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer`, `mc-db-schema-architect` | **Workflow**: `WF-STAT-012`, `ORACLE-STAT-001`
- **Evidence (`file:line`)**:
  - `server/src/main/resources/db/migration/business/V001__business_foundation_and_audit.sql:109-155` — `mc_company` table has NO `tan` column!
  - `server/src/main/java/com/raster/moneycraft/statutory/service/TdsAndEditLogService.java:1689-1735` — `loadCompanyFvuHeader` fabricates synthetic TAN `deriveFourAlphaPrefix(legalName) + "01234F"`!
  - `server/src/main/java/com/raster/moneycraft/statutory/service/TdsAndEditLogService.java:1010-1038` — unlinked deductions silently generate a fake `"0000000"` BSR / `"00000"` serial challan instead of failing validation!
  - `server/src/main/java/com/raster/moneycraft/statutory/web/TdsStatutoryController.java:137-165` — ZERO `POST /tds/validate-fvu` endpoint and ZERO `.txt`/`.fvu` format selection.
- **Acceptance Criteria**:
  1. Add nullable `tan varchar(10)` (with regex `^[A-Z]{4}[0-9]{5}[A-Z]$`) to `mc_company` via Expand-and-Contract Flyway migration and expose on Company Create/Alter DTOs.
  2. Remove ALL fabricated TAN and `"0000000"` challan logic; reject export with RFC 9457 `422` (`MC-TDS-TAN-MISSING`, `MC-TDS-UNLINKED-DEDUCTIONS`, `MC-TDS-FVU-VALIDATION-FAILED`) listing every FVU violation.
  3. Add `POST /api/v1/companies/{companyId}/tds/validate-fvu` returning `{ valid, errors[], warnings[] }` and support `fileFormat = TXT | FVU` on `export-fvu`.
- **Verification**: Real PG18 test verifying missing TAN -> `422`, unmapped deduction -> `422`, valid TAN + mapped ITNS 281 challan -> valid FVU 1.2 file containing exact real TAN & BSR/Challan numbers.

### `GAP-W6-SRV-011` — TDS/TCS Computation Engine Ignores Thresholds, Sec 197 Lower Rate, Has Broken Sec 206AA & Inflated TCS Base
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflow**: `WF-STAT-011`, `WF-STAT-012`, `ORACLE-STAT-001`
- **Evidence (`file:line`)**:
  - `server/src/main/java/com/raster/moneycraft/statutory/service/GstAndTdsComputationService.java:937-1035` — `persistTdsDeductionsIfApplicable` ignores `single_bill_threshold` and cumulative FY `annual_aggregate_threshold`; ignores `lower_tds_rate_pct` (copies `lower_tds_cert_no` string only); Sec `206AA` branch (`computedRate == 0`) is unreachable when `tdsAmt > 0`; TCS branch computes base from `grossDrExpense` (debtor total inclusive of GST+TCS).
- **Acceptance Criteria**:
  1. Enforce both `single_bill_threshold` AND cumulative FY `(company_id, fiscal_year_id, party_ledger_id, tds_nature_id)` `annual_aggregate_threshold`.
  2. Apply Sec 197 `lower_tds_rate_pct` (including `0%`) when certificate active and valid on voucher date; enforce Sec `206AA` `MAX(rate, 20%)` whenever deductee PAN is blank or fails `[A-Z]{5}[0-9]{4}[A-Z]`.
  3. Compute TCS strictly on qualifying taxable sales consideration (excluding GST/TCS unless section explicitly specifies gross receipt) for `is_tcs = true` natures.
- **Verification**: Real PG18 tests covering below-threshold (`0.00`), cumulative crossing, Sec 197 (`2%` & `0%`), Sec 206AA (`20%` no-PAN), and TCS base accuracy.

### `GAP-W6-SRV-012` — Missing TDS Deduction Register, Challan Listing/Mapping Endpoints & TCS Form 27EQ Return/FVU
- **Severity**: `P1` | **Owner**: `mc-spring-backend-engineer` | **Workflow**: `WF-STAT-011`, `WF-STAT-012`
- **Evidence (`file:line`)**:
  - `server/src/main/java/com/raster/moneycraft/statutory/web/TdsStatutoryController.java:109-165` — exposes only `POST /challans`, `GET /form26q`, `POST /export-fvu`; missing `GET /tds/deductions`, `GET /tds/challans`, `POST /tds/challans/{challanId}/map`, and `GET /tds/form27eq` (+ `formType=27EQ` FVU export).
- **Acceptance Criteria**:
  1. Add `GET /tds/deductions` (filterable by FY, quarter, section, deductee, paid/unpaid status), `GET /tds/challans` (with unallocated balance), and `POST /tds/challans/{challanId}/map` (validates `SUM(mapped) <= challan.tdsAmount`).
  2. Add `GET /tds/form27eq` (TCS quarterly return summary) and support `formType = 26Q | 27EQ` on `validate-fvu` and `export-fvu`.
- **Verification**: Real PG18 integration test mapping deductions to challans (blocking over-allocation) and generating Form 27EQ + FVU 1.2 output.

### `GAP-W6-SRV-013` — MCA Edit Log Explorer Queries Only 3 Live Tables (Drops 14 Master Types & All Deleted Records)
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflow**: `WF-STAT-013`, `ORACLE-STAT-005`
- **Evidence (`file:line`)**:
  - `server/src/main/java/com/raster/moneycraft/statutory/web/EditLogController.java:19-42` — exposes ONLY `GET /edit-log/{entityType}/{entityId}/versions`.
  - `server/src/main/java/com/raster/moneycraft/exchange/service/DataExchangeService.java:2969-3146` — `getEditLogSummary` (at `/exchange/edit-log-summary`) queries ONLY 3 live tables (`mc_journal`, `mc_ledger`, `mc_stock_item`), completely dropping 14 master entity types (`COMPANY`, `ACCOUNT_GROUP`, `VOUCHER_TYPE`, `COST_CATEGORY`, `COST_CENTRE`, `CURRENCY`, `STOCK_GROUP`, `STOCK_CATEGORY`, `UOM`, `GODOWN`, `PRICE_LIST`, `BOM`, `TDS_NATURE`, `GST_REGISTRATION`) AND hiding every `DELETE`d entity!
- **Acceptance Criteria**:
  1. Add `GET /api/v1/companies/{companyId}/edit-log/explorer` on `EditLogController` querying **`mc_edit_log_version` directly** across all 18 entity types (`VOUCHER` + 17 master types including `COMPANY`), retaining `DELETE`d and `CANCEL`led entities with latest version metadata, `versionCount`, `lastOperation`, `lastActor`, `lastTimestamp`, and entity display label extracted from `snapshot_json`.
  2. Support query filters `entityType`, `operation`, `actorPrincipalId`, `fromDate`, `toDate`, `search`, and pagination.
- **Verification**: Real PG18 test creating/altering/deleting a Godown, Stock Group, TDS Nature, Company, and Sales Voucher (`v1 -> v2 -> v3 CANCELLED`) and verifying all 5 appear in `/edit-log/explorer`.

### `GAP-W6-SRV-014` — Missing Read-Only Forensic `mc_audit_event` Inspection Endpoint Accessible During `QUARANTINE`
- **Severity**: `P0` | **Owner**: `mc-spring-backend-engineer` | **Workflow**: `WF-STAT-014`, `ORACLE-STAT-005`
- **Evidence (`file:line`)**:
  - `server/src/main/java/com/raster/moneycraft/foundation/auth/AdminController.java:126-168` — implements `/audit/verify`, `/quarantine/enter`, `/quarantine/recover`, but has ZERO `GET /api/v1/admin/audit/events` endpoint to inspect `mc_audit_event` rows forensically when a hash-chain break occurs.
  - `server/src/main/java/com/raster/moneycraft/foundation/security/QuarantineEnforcementFilter.java` — verify read-only `/api/v1/admin/audit/events` & `/api/v1/admin/audit/verify` remain permitted during Quarantine for `INSTALLATION_OWNER` / `SECURITY_AUDITOR`.
- **Acceptance Criteria**:
  1. Add `GET /api/v1/admin/audit/events` (`INSTALLATION_OWNER` / `SECURITY_AUDITOR`) returning paginated `mc_audit_event` records (`sequenceNo`, `eventTimestamp`, `companyId`, `actorPrincipalId`, `eventType`, `entityType`, `entityId`, `prevHash`, `eventHash`, `chainStatus`) with `aroundSequence` jump parameter.
  2. Include `failureSequenceNo`, `quarantined`, and `quarantineReason` on `GET /api/v1/admin/audit/verify` response, and verify `QuarantineEnforcementFilter` allows `GET /api/v1/admin/audit/**` while fail-closing all business writes with `503 MC-SYSTEM-QUARANTINED`.
- **Verification**: Real PG18 tamper test (`ORACLE-STAT-005`) proving `verify -> verified:false + quarantined:true`, business POST -> `503 MC-SYSTEM-QUARANTINED`, and `GET /admin/audit/events` -> `200` showing broken `sequenceNo`.

### `GAP-W6-SRV-015` — Statutory & Edit Log Report Slugs Missing from `DeterministicPdfPrintService`
- **Severity**: `P1` | **Owner**: `mc-spring-backend-engineer` | **Workflow**: `WF-STAT-004`, `WF-STAT-007`, `WF-STAT-012`, `WF-STAT-013`
- **Evidence (`file:line`)**:
  - `server/src/main/java/com/raster/moneycraft/print/service/DeterministicPdfPrintService.java:74-100` — `SUPPORTED_REPORTS` omits `gstr1`, `gstr2b`, `gstr3b`, `gstr9`, `tds-26q`, `tds-27eq`, and `edit-log`.
- **Acceptance Criteria**:
  1. Register deterministic PDF templates (`Manrope 4.505` + `JetBrains Mono 2.304`, Brand `v0.2.0`) for `gstr1`, `gstr2b`, `gstr3b`, `gstr9`, `tds-26q`, `tds-27eq`, and `edit-log` in `DeterministicPdfPrintService`.
- **Verification**: Backend test verifying valid `%PDF-` output with non-empty statutory headers/totals for every new slug.

### `GAP-W6-SRV-016` — OpenAPI Spec (`moneycraft-v1.yaml`) Out of Sync with Wave 6 Statutory & Audit Endpoints
- **Severity**: `P2` | **Owner**: `mc-spring-backend-engineer` | **Workflow**: All `WF-STAT-*`
- **Evidence (`file:line`)**:
  - `server/src/main/resources/openapi/moneycraft-v1.yaml` — missing `/exchange/edit-log-summary` and all newly required Wave 6 endpoints (GSTR-2B, Uncertain Resolve, IMS batch/export/books-view/gstin-lookup, GSTR-3B export, e-Invoice/EWB register/import/Part-B/extend/cancel, TDS deductions/challan-map/validate-fvu/27EQ, Edit Log Explorer, Admin Forensic Audit Events).
- **Acceptance Criteria**: Update `openapi/moneycraft-v1.yaml` with complete schemas & paths matching actual Spring controllers; keep zero schema drift.
- **Verification**: OpenAPI spec lint / contract test passes cleanly.

---

## 4. Detailed Gap Ledger — Layer B: Angular 22 Signals Web (`ui/`)

### `GAP-W6-WEB-001` — Gateway `D -> O` & `D -> V` Deep-Link Query Params Ignored & Edit Log Misrouted to Day Book
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflow**: `MENU-STAT-016..031`
- **Evidence (`file:line`)**:
  - `ui/src/app/shell/gateway.component.ts:285-299, 403` — routes to `?view=gstr2b`, `?view=eway-bill`, `?view=uncertain`, `?view=hsn`, `?view=challan`, `?view=outstandings`, `?view=tcs`, and routes `D -> V -> E` (`MCA Edit Log Explorer`) to `/app/daybook?view=edit-log`.
  - `gstr1-dashboard.component.ts`, `ims-workbench.component.ts`, `einvoice-workbench.component.ts`, `tds-26q-workbench.component.ts`, `admin-console.component.ts` — NONE of them read `ActivatedRoute.queryParamMap` for `?view=` or `?tab=audit|quarantine`!
- **Acceptance Criteria**:
  1. Wire reactive `ActivatedRoute.queryParamMap` handling in all 5 components (`gstr1`, `ims`, `einvoice`, `tds-26q`, `admin-console`) so every `D -> O` & `D -> V` mnemonic lands on the exact target sub-view/tab/modal immediately.
  2. Route `D -> V -> E` to dedicated `/app/statutory/edit-log` (`EditLogExplorerComponent`) instead of `/app/daybook`.
- **Verification**: Angular unit + Playwright test navigating every `D -> O -> *` and `D -> V -> *` cascade path and asserting active tab/view.

### `GAP-W6-WEB-002` — GSTR-1 Dashboard Missing `CDNUR`/`AT`/`ATADJ`/Table 8, Inline `Resolve`, Voucher Drill-Down & PDF Print
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflow**: `WF-STAT-003`, `WF-STAT-004`
- **Evidence (`file:line`)**:
  - `ui/src/app/features/statutory/gstr1-dashboard.component.ts:24, 476-569` — `Gstr1InvoiceTab` has only 5 tabs (omits `CDNUR`, `AT`, `ATADJ`, `Exempt/Nil/Non-GST`); Uncertain modal only offers `Accept Conflict` + `Alter Voucher` (zero inline `Resolve`); invoice table rows have zero click / `Enter` voucher drill-down; zero `Ctrl+P` / PDF export button.
  - `ui/src/app/features/statutory/statutory.models.ts:255-275` — drops `cdnur`, `at`, `atadj`, `exempt` fields from `Gstr1ReportDto`.
- **Acceptance Criteria**:
  1. Render all 12 GSTR-1 sections (`B2B`, `B2CL`, `B2CS`, `CDNR`, `CDNUR`, `EXP`, `AT`, `ATADJ`, `Exempt/Nil/Non-GST`, `HSN B2B / B2C`, `Table 13 Doc Summary`) with `Enter`/click voucher drill-down.
  2. Add Inline `Resolve` drawer inside Uncertain Transactions modal (`Alt+S`/`Enter`) calling `POST .../resolve` alongside `Accept As Is` (`Alt+A`) and `Alter Voucher` (`Ctrl+Enter`).
  3. Wire `Ctrl+P` / Print PDF button calling `gstr1` PDF endpoint.
- **Verification**: Playwright mouseless E2E covering `D -> O -> 1`, `Ctrl+J` -> `Resolve`, `Enter` voucher drill-down, `Alt+E` GSTN JSON, and `Ctrl+P` PDF.

### `GAP-W6-WEB-003` — GSTR-2B Reconciliation Workbench Completely Missing in Web UI
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflow**: `WF-STAT-005`, `ORACLE-STAT-004`
- **Evidence (`file:line`)**:
  - `ui/src/app/shell/gateway.component.ts:286` — points `D -> O -> 2` to `/app/statutory/ims?view=gstr2b`.
  - `ui/src/app/features/statutory/ims-workbench.component.ts` (full file) — zero GSTR-2B reconciliation view, zero GSTR-2B JSON import, zero 4-status matching buckets, zero tolerance input, zero Portal vs Books diff modal.
- **Acceptance Criteria**:
  1. Implement dedicated `Gstr2bReconWorkbenchComponent` (`/app/statutory/gstr2b` + `?view=gstr2b` redirect/tab) with Multi-GSTIN selector, Return Period, Tolerance threshold (`₹ 1.00` default), `Alt+O` Import GSTR-2B JSON, 4 KPI/tab buckets (`Matched`, `Mismatched`, `Available Only in GSTR-2B`, `Available Only in Books`), Portal vs Books side-by-side diff, manual `Match`/`Unmatch` (`Alt+S`), `Enter` voucher drill-down, and `Alt+E`/`Ctrl+P` export.
- **Verification**: Playwright E2E importing GSTR-2B JSON (`ORACLE-STAT-004`) and verifying all 4 buckets and drill-down.

### `GAP-W6-WEB-004` — IMS Workbench Missing `F6`–`F9` Views, Batch `Ctrl+Space`/`F10`/`Alt+W`, Pending Period Picker, GSTIN Lookup, Export & Hijacks `Alt+P`
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflow**: `WF-STAT-006`, `KEY-STAT-015..024`
- **Evidence (`file:line`)**:
  - `ui/src/app/features/statutory/ims-workbench.component.ts:306` — hides `modalEffectivePeriod` whenever `modalAction !== 'ACCEPT'` (breaks Rel 7.2 `PENDING` period shift!).
  - `ui/src/app/features/statutory/ims-workbench.component.ts:813-820` — hijacks global `menu.print` (`Alt+P`) for IMS `Pending` action!
  - `ui/src/app/features/statutory/ims-workbench.component.ts` (full file) — lacks `F6`/`F7`/`F8`/`F9` views (`Default`/`Recon`/`Action`/`Books View`), lacks `B2BA`/`CDNRA`/`B2BDNA` section filter, lacks `Ctrl+Space` select-all, `F10` Set Action modal, `Alt+W` Remarks modal, `excludeFromGstr3b` checkbox, `Shift+F9` Fetch Party Name by GSTIN, offline IMS JSON export, GSTIN selector, and voucher drill-down (`booksVoucherId`).
- **Acceptance Criteria**:
  1. Remove `menu.print` (`Alt+P`) hijack immediately; bind `F10` (`Set Action Status` modal with `A`/`R`/`P`/`N`), `Alt+W` (`Add Remarks`), `Ctrl+Space` (`Select All`), `F6`–`F9` views (incl. `Books View`), and `Shift+F9` (`Fetch Party Name by GSTIN/UIN`).
  2. Show `effectiveFilingPeriod` & separate GSTR-2B/3B effective dates for both `ACCEPT` and `PENDING`; show `excludeFromGstr3b` on `REJECT`; wire atomic batch action (`POST /gst/ims/actions/batch`) and `Alt+E` offline IMS JSON export.
- **Verification**: Playwright mouseless E2E verifying `Alt+P` opens Print menu (no collision!), `F6`–`F9` views, `Ctrl+Space -> F10 -> Accept + Partial ITC Reduction`, `PENDING` period shift, and offline export.

### `GAP-W6-WEB-005` — GSTR-3B Dashboard Drops `3.1(b)`/`3.1(c)`/`4A(3)` RCM, Lacks Tables 3.2/5/6.1, JSON Export & `Ctrl+J`
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflow**: `WF-STAT-007`, `ORACLE-STAT-001`
- **Evidence (`file:line`)**:
  - `ui/src/app/features/statutory/statutory.service.ts:541-565` — `getGstr3b()` drops `outwardZeroRated`, `outwardNilExempt`, and `itcTable4aBreakdown` even though backend already returns them!
  - `ui/src/app/features/statutory/gstr3b-dashboard.component.ts` (full file) — omits `3.1(b)`, `3.1(c)`, `3.1(e)`, Table 3.2, `4A(3)` RCM vs `4A(5)` split, Table 5, Table 6.1 (Rule 88A ITC vs Cash breakup), `Alt+E` Export JSON button, `Ctrl+J` Uncertain Transactions modal, and `Ctrl+P` PDF print.
- **Acceptance Criteria**:
  1. Preserve and render complete Tables `3.1(a..e)`, `3.2`, `4A(1..5)`/`4B`/`4C`/`4D`, `5`, and `6.1` (IGST/CGST/SGST/Cess paid via ITC vs Cash).
  2. Wire `Alt+E` Export GSTR-3B JSON, `Ctrl+J` Uncertain Transactions modal, `Ctrl+P` PDF print, and `Enter` drill-down.
- **Verification**: Unit + Playwright test verifying `ORACLE-STAT-001` & `ORACLE-STAT-003` values rendered across all GSTR-3B tables and valid JSON download.

### `GAP-W6-WEB-006` — GSTR-9 Dashboard Hides Tables 5, 7, 8, 9, 10–16, 18 & Variance; Broken Free-Text FY Input
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflow**: `WF-STAT-008`, `ORACLE-STAT-001`
- **Evidence (`file:line`)**:
  - `ui/src/app/features/statutory/gstr9-dashboard.component.ts:101-208` — ONLY renders Table 4, Table 6, and Table 17! Completely hides Tables 5, 7, 8, 9, 10–16, 18, and Books vs GSTR-1 vs GSTR-3B Variance Table; has NO GSTIN selector and NO `ALL_SECTIONS` vs `HSN_ONLY` export option.
  - `ui/src/app/features/statutory/statutory.service.ts:570` — `isUuidWire()` silently drops the component's default free-text `"FY2025-26"` input!
- **Acceptance Criteria**:
  1. Replace free-text FY input with a real `mc_fiscal_year` dropdown passing canonical UUID `fiscalYearId` plus Multi-GSTIN dropdown.
  2. Render complete Parts II–VI (Tables 4–18) AND Books vs GSTR-1 vs GSTR-3B Variance Table.
  3. Add `ALL_SECTIONS` vs `HSN_ONLY` toggle on One-Click `.xlsx` and `.json` export buttons.
- **Verification**: Playwright test verifying all GSTR-9 tables render with real fiscal year UUID and `.xlsx`/`.json` downloads succeed.

### `GAP-W6-WEB-007` — e-Invoice & e-Way Bill Workbench Has No Register Table (Raw UUID Box), Missing Lifecycle Actions & Swallows Real Errors
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflow**: `WF-STAT-009`, `WF-STAT-010`
- **Evidence (`file:line`)**:
  - `ui/src/app/features/statutory/einvoice-workbench.component.ts:63` — requires pasting a raw `voucherId` UUID; zero invoice/consignment register table!
  - `ui/src/app/features/statutory/einvoice-workbench.component.ts:439-444, 488-493` — `catch` blocks swallow ALL backend errors (including `404`/`422` 30-day/24h window errors) with hardcoded `"connector is disabled in air-gapped mode"`.
  - Missing: 30-day window badge, signed QR code preview, offline NIC JSON import, Part-B transport doc no/date/vehicle-type/transporter-name inputs, e-Way Bill cancel / Part-B vehicle update / validity extension modals.
- **Acceptance Criteria**:
  1. Render tabbed **e-Invoice Register** (`GET /gst/einvoice`) and **e-Way Bill Register** (`GET /gst/ewaybill`, auto-selected on `?view=eway-bill`) with 30-day window badges, row selection, Signed QR preview, `Alt+O` Offline NIC Import, `Alt+E` Offline NIC Export, `Alt+X` Cancel (24h guard), and EWB Part-B Update (`Alt+B`) / Extend Validity (`Alt+V`).
  2. Display actual RFC 9457 `error.detail` / `error.code` verbatim (showing air-gapped offline fallback guidance ONLY on `503 MC-CONNECTOR-DISABLED`).
- **Verification**: Playwright E2E covering register selection, `422` 30-day/24h error display, `503` air-gapped fallback, and offline NIC JSON import -> QR display.

### `GAP-W6-WEB-008` — TDS 26Q Workbench Missing TCS Form 27EQ, Sec 197/206AA Column, Challan Mapping, FVU Validator & FY UUID Dropdown
- **Severity**: `P1` | **Owner**: `mc-angular-ux-engineer` | **Workflow**: `WF-STAT-011`, `WF-STAT-012`
- **Evidence (`file:line`)**:
  - `ui/src/app/features/statutory/tds-26q-workbench.component.ts:258-350` — ITNS 281 modal omits `surcharge`, `educationCess`, `interest`, `fee234e`, `minorHead`, and explicit `deductionIds[]` selection; Deductions table never renders `lowerCertNumber` or `206AA` badge and lacks voucher drill-down; zero TCS Form 27EQ tab; zero Protean FVU 1.2 pre-validation panel; free-text `fiscalYearId` input dropped by `isUuidWire`.
- **Acceptance Criteria**:
  1. Replace free-text FY with canonical `mc_fiscal_year` UUID dropdown; add tabs for `Form 26Q`, `Challan ITNS 281`, `TDS Outstandings`, and `TCS Form 27EQ` (honoring `?view=`).
  2. Render `Sec 197 Cert / 206AA` column and voucher drill-down (`Enter`); add deduction multi-select mapping + full ITNS 281 breakup fields; add `Validate FVU 1.2` (`Alt+V`) panel displaying exact server errors & `.txt`/`.fvu` export toggle.
- **Verification**: Playwright E2E verifying `ORACLE-STAT-001` (`194J` `₹ 4,500`), Challan mapping, FVU validation pass/fail, and TCS 27EQ tab.

### `GAP-W6-WEB-009` — Client-Side Tobacco Deemed MRP Preview in `VoucherGridComponent` Omits Cess %
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflow**: `WF-STAT-002`, `ORACLE-STAT-003`
- **Evidence (`file:line`)**:
  - `ui/src/app/features/vouchers/voucher-grid.component.ts:6103-6118` — computes `divisor = hundred.add(gstRateDec)` using `ExactDecimal`, omitting `cessRatePct` and `cessPerUnit`.
- **Acceptance Criteria**:
  1. Update `ExactDecimal` Tobacco Deemed MRP preview divisor to `100 + gstRatePct + cessRatePct` and add `qty * cessPerUnit` to Cess preview so Web preview matches server `compute-preview` to `₹ 0.00`.
- **Verification**: Vitest unit test asserting `ORACLE-STAT-003` both GST-only (`128`) and GST+12% Cess+`₹ 5/pack` (`140`).

### `GAP-W6-WEB-010` — Missing Company-Wide MCA Edit Log Explorer Component, Company `Alt+Q` & Company `TAN` Field
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflow**: `WF-STAT-012`, `WF-STAT-013`
- **Evidence (`file:line`)**:
  - `ui/src/app/app.routes.ts:375-425` — zero `/app/statutory/edit-log` route/component.
  - `ui/src/app/features/companies/company-hub.component.ts` — missing `Alt+Q` / Edit Log button for `COMPANY` entity and missing `TAN` input on Company create/alter form.
- **Acceptance Criteria**:
  1. Build `EditLogExplorerComponent` (`/app/statutory/edit-log`) backed by `GET /edit-log/explorer` with filters across all 18 entity types + `DELETE`d/`CANCEL`led records; `Enter` opens `EditLogRedlineModalComponent` (with baseline version selector + `F12` Show Altered Only toggle + `Ctrl+P` PDF export).
  2. Add `Alt+Q` Edit Log trigger and validated 10-char `TAN` field to `CompanyHubComponent`.
- **Verification**: Playwright E2E verifying `D -> V -> E`, deleted master visibility, `v1 -> v2 -> v3` redline diff, `F12` toggle, and Company TAN persistence.

### `GAP-W6-WEB-011` — Admin Console Drops `failureDetail`, Does Not Propagate `verified: false` to Quarantine Banner & Lacks Forensic Event Viewer
- **Severity**: `P0` | **Owner**: `mc-angular-ux-engineer` | **Workflow**: `WF-STAT-014`, `ORACLE-STAT-005`
- **Evidence (`file:line`)**:
  - `ui/src/app/features/admin/admin-console.component.ts:28-33, 358-416, 765-777` — `AuditChainVerifyResponse` drops `failureDetail` & `failureSequenceNo`; `verifyAuditChain()` does not refresh `companyContext.quarantined()` when `verified === false`; zero forensic `mc_audit_event` table; ignores `?tab=audit|quarantine`.
- **Acceptance Criteria**:
  1. Bind `failureSequenceNo`, `failureDetail`, `quarantined`, and `quarantineReason` on `verifyAuditChain()` and immediately update `companyContext.setQuarantineState(...)` so the global top Quarantine banner activates instantaneously on tamper.
  2. Add Read-Only **Forensic `MC-AUDIT-2` Event Inspector** table (`GET /api/v1/admin/audit/events`) with jump-to-broken-sequence highlight (`HASH_MISMATCH`) and honor `?tab=audit|quarantine`.
- **Verification**: Playwright E2E asserting tamper verification activates global Quarantine banner, displays exact `failureDetail`, and renders forensic audit table.

### `GAP-W6-WEB-012` — `Alt+G` Go To Palette & Overlay Host Missing Statutory/Audit Routes & Drop Query Params
- **Severity**: `P1` | **Owner**: `mc-angular-ux-engineer` | **Workflow**: `MENU-STAT-032..037`
- **Evidence (`file:line`)**:
  - `ui/src/app/shared/components/go-to-palette/go-to-palette.component.ts:90-103` — omits `GSTR-2B Reconciliation`, `GST Uncertain Transactions`, `HSN / SAC Summary`, `TCS Form 27EQ`, and `MCA Edit Log Explorer`.
  - `ui/src/app/shell/erp-shell.component.ts:1163-1229` — overlay `@switch (frame.route)` lacks `@case ('/app/admin')`, `@case ('/app/statutory/gstr2b')`, `@case ('/app/statutory/edit-log')` (rendering generic placeholder text on `Alt+G -> Administration`!) and strips query params when rendering statutory overlays.
- **Acceptance Criteria**:
  1. Add all missing statutory/audit entries to `go-to-palette.component.ts`.
  2. Add overlay `@case` bindings in `erp-shell.component.ts` for `/app/admin`, `/app/statutory/gstr2b`, `/app/statutory/edit-log` and pass initial view/tab inputs from `frame.params`.
- **Verification**: Unit + Playwright test opening `Alt+G -> Administration` and `Alt+G -> GSTR-2B` / `MCA Edit Log Explorer` and pressing `Esc` to restore focus in `< 16 ms`.

### `GAP-W6-WEB-013` — Top Omni-Bar Missing `Alt+K -> MCA Edit Log`, `Alt+Z -> GSTIN Lookup` & `Alt+O -> Statutory JSON Imports`
- **Severity**: `P2` | **Owner**: `mc-angular-ux-engineer` | **Workflow**: `MENU-STAT-001`, `MENU-STAT-006..008`
- **Evidence (`file:line`)**:
  - `ui/src/app/shell/erp-shell.component.ts:150-205, 5130-5210` — missing `Alt+K -> MCA Edit Log`, `Alt+Z -> GSTIN / UIN Lookup`, `Alt+O -> Import GSTR-2B / IMS JSON`, and `Alt+O -> Import Offline NIC e-Invoice / EWB JSON`.
- **Acceptance Criteria**: Add the 4 menu entries to `erp-shell.component.ts` routing cleanly to their respective modals/screens.
- **Verification**: Shell menu unit test verifying every mnemonic & navigation action.

### `GAP-W6-WEB-014` — `StatutoryService` Missing Typed Methods for Wave 6 Expanded Endpoints
- **Severity**: `P2` | **Owner**: `mc-angular-ux-engineer` | **Workflow**: All `WF-STAT-*`
- **Evidence (`file:line`)**:
  - `ui/src/app/features/statutory/statutory.service.ts:1-938` — lacks client methods for Uncertain `resolve`, GSTR-2B (`import`/`get`/`reconcile`), IMS (`booksView`/`batchAction`/`exportJson`/`gstinLookup`), GSTR-3B `exportJson`, e-Invoice/EWB (`list`/`importOffline`/`cancelEwb`/`updatePartB`/`extendValidity`), TDS (`listDeductions`/`listChallans`/`mapChallan`/`validateFvu`/`getForm27eq`), Edit Log `explorer`, and Admin `listAuditEvents`.
- **Acceptance Criteria**: Add strongly typed methods (zero `any`, string decimal wire types via `ExactDecimal`) in `statutory.service.ts` and `statutory.models.ts`.
- **Verification**: Vitest HTTP mock unit suite covering 100% of new service methods.

---

## 5. Detailed Gap Ledger — Layer C: Java 25 Swing Desktop (`desktop/`)

### `GAP-W6-SWG-001` — ALL Swing Statutory & Audit Reports Are Broken 1-Row `0.00` Stubs (`populateGenericReportJson`)
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflow**: `WF-STAT-004`..`WF-STAT-014`
- **Evidence (`file:line`)**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/ReportsWorkbenchPanel.java:3449-3536, 3798-3827` — funnels ALL statutory & audit routes (`GSTR_1`, `GSTR_2B`, `IMS`, `GSTR_3B`, `GSTR_9`, `EINVOICE`, `EWAY_BILL`, `TDS_*`, `AUDIT:HASH_CHAIN`, `AUDIT:GOV_INTEGRATIONS`) into `populateGenericReportJson`, which looks for non-existent top-level `totalDebit`/`taxableValue`/`totalCredit`/`totalTax`/`closingValue`/`netAmount` keys and outputs **ONE ROW**: `[route, "OK", periodText, "0.00", "0.00", "0.00"]`!
- **Acceptance Criteria**:
  1. Replace `populateGenericReportJson` usage on ALL statutory & audit routes with dedicated typed renderers/panels (`StatutoryReportRenderer` + dedicated interactive Swing panels/toolbars matching Web parity for GSTR-1, GSTR-2B, IMS, GSTR-3B, GSTR-9, e-Invoice/EWB, TDS/TCS, Edit Log Explorer, and Audit Chain / Quarantine).
  2. Delete hardcoded fake offline seed rows for statutory/audit routes (`seedOfflineDefaultsForRoute` lines `3838-3844`) — show explicit empty/loading state instead of fabricated numbers.
- **Verification**: Swing component + live-server parity test asserting real multi-row server payloads render with `₹ 0.00` numerical parity against Web & `ORACLE-STAT-001..005`.

### `GAP-W6-SWG-002` — P0 Security Bug: Swing `AUDIT:HASH_CHAIN` Prints `"OK"` on Tampered Chain & Swing Has ZERO Quarantine UI
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflow**: `WF-STAT-014`, `ORACLE-STAT-005`
- **Evidence (`file:line`)**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/ReportsWorkbenchPanel.java:3515-3523, 3819` — checks `node.path("intact").asBoolean(false) ? "INTACT" : "OK"` whereas backend returns `verified: boolean`, `verifiedCount`, `lastHash`, `failureSequenceNo`, `failureDetail` — **ALWAYS printing `"OK"` even when `verified == false`!**
  - Full grep of `desktop/src/main/java/` confirms `SystemStatusDto.java:7` (`quarantineReason`) is the ONLY reference to quarantine in the entire Swing module — `MoneyCraftDesktopFrame.java` NEVER renders a Quarantine alert banner, NEVER handles `503 MC-SYSTEM-QUARANTINED`, and `DesktopApiClient.java` has ZERO `/admin/quarantine/enter`, `/admin/quarantine/recover`, or `/admin/audit/events` methods!
- **Acceptance Criteria**:
  1. Parse exact `AuditChainVerifyDto` (`verified`, `verifiedCount`, `lastSequenceNo`, `lastHash`, `quarantined`, `quarantineReason`, `failureSequenceNo`, `failureDetail`) and render unmistakable red **`TAMPERED / QUARANTINED`** status on `verified == false`!
  2. Add persistent top red **`SYSTEM QUARANTINED`** alert banner in `MoneyCraftDesktopFrame` triggered by startup `/system/status`, `/admin/audit/verify`, or ANY `503 MC-SYSTEM-QUARANTINED` response, with one-click jump to **Audit Chain & Forensic Events Console** (`AUDIT:HASH_CHAIN` / `AUDIT:QUARANTINE`).
  3. Implement Forensic `mc_audit_event` table (`GET /api/v1/admin/audit/events`) + `Enter Quarantine` / `Recover Quarantine` modals (for `INSTALLATION_OWNER`) in Swing.
- **Verification**: Swing integration test simulating `verified: false` & `503 MC-SYSTEM-QUARANTINED` verifying red banner activation, forensic table render, and zero `"OK"` false-positive!

### `GAP-W6-SWG-003` — Swing GSTR-1 Missing Multi-Section Tabs, GST Uncertain Transactions (`Ctrl+J`), Multi-GSTIN, Drill-Down & File Save
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflow**: `WF-STAT-003`, `WF-STAT-004`, `KEY-STAT-003`
- **Evidence (`file:line`)**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:9038-9042` — `report.exceptions` (`Ctrl+J`) unconditionally routes to `EXCEPTION:NEGATIVE_STOCK` even when inside `STAT_REPORT:GSTR_1` / `GSTR_3B`!
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/DesktopApiClient.java:3864-3938` — `listGstUncertainTransactions` and `acceptGstConflict` are **dead unused code** (zero callers in `desktop/`); `getGstr1Report` lacks `gstRegistrationId` param; `ReportsWorkbenchPanel.java:2941-2952` discards `exportGstr1` bytes without saving to disk!
- **Acceptance Criteria**:
  1. Build full Swing GSTR-1 view with Multi-GSTIN dropdown, all 12 section tabs (`B2B`, `B2CL`, `B2CS`, `CDNR`, `CDNUR`, `EXP`, `AT`, `ATADJ`, `Exempt`, `HSN B2B/B2C`, `Table 13`), `Enter` voucher drill-down, `Alt+E` GSTN JSON save via `JFileChooser`, and `Ctrl+P` PDF export.
  2. Make `Ctrl+J` context-sensitive on GST returns (`STAT_REPORT:GSTR_1`, `GSTR_3B`, `GSTR_9`, `GST_UNCERTAIN`) opening Swing **GST Uncertain Transactions** panel/modal with Inline `Resolve` (`Alt+S`), `Accept As Is` (`Alt+A`), and `Alter Voucher` (`Ctrl+Enter`).
- **Verification**: Swing UI test verifying `ORACLE-STAT-001` GSTR-1 tables, `Ctrl+J` -> Resolve (`ORACLE-STAT-002`), and valid `.json` written to temp file.

### `GAP-W6-SWG-004` — Swing GSTR-2B Reconciliation Workbench Completely Missing
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflow**: `WF-STAT-005`, `ORACLE-STAT-004`
- **Evidence (`file:line`)**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/ReportsWorkbenchPanel.java:2695, 2953, 3477` — `STAT_REPORT:GSTR_2B` merely aliases to `listImsInvoices` 1-row stub!
- **Acceptance Criteria**:
  1. Implement Swing `STAT_REPORT:GSTR_2B` panel with Multi-GSTIN & Period selectors, Tolerance input, `Alt+O` Import GSTR-2B JSON (`JFileChooser`), 4-status tabs (`Matched`, `Mismatched`, `Only in 2B`, `Only in Books`), Portal vs Books diff dialog, manual `Match`/`Unmatch` (`Alt+S`), `Enter` voucher drill-down, and `Alt+E`/`Ctrl+P` export.
- **Verification**: Swing UI test importing `ORACLE-STAT-004` GSTR-2B JSON and asserting 4-status bucket counts & drill-down.

### `GAP-W6-SWG-005` — Swing IMS Hardcodes Fake `"IMS-INV-001"` with Broken Schema, Zero Filter Params & `Alt+M` Collision
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflow**: `WF-STAT-006`, `KEY-STAT-015..025`
- **Evidence (`file:line`)**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/ReportsWorkbenchPanel.java:2953-2965` — sends `Map.of("action", "ACCEPT", "invoiceIds", List.of("IMS-INV-001"), "remarks", ...)` which fails backend schema (`ImsActionRequest` expects `imsInvoiceId`, `actionStatus`, etc.) and hardcodes fake ID `"IMS-INV-001"`!
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/DesktopApiClient.java:3991-3995` — `listImsInvoices(companyId)` accepts ZERO filter params (`returnPeriod`, `gstRegistrationId`).
  - `ReportsWorkbenchPanel.java:2886` vs `MoneyCraftDesktopFrame.java:9043` — button advertises `[Alt+M]` but `Alt+M` (`banking.autoMatch`) jumps unconditionally to `BANKING:BRS`!
- **Acceptance Criteria**:
  1. Remove fake `"IMS-INV-001"` code and fix `Alt+M` collision (bind IMS views/actions to `F6` Default, `F7` Recon, `F8` Action, `F9` Books View, `Space`/`Ctrl+Space` multi-select, `F10` Set Action Status modal with `Accept`/Partial ITC Reduction/`Reject`+Exclude 3B/`Pending`+Effective Period/`No Action`, `Alt+W` Remarks, `Shift+F9` Fetch Party Name by GSTIN, `Alt+O` Import IMS JSON, `Alt+E` Export IMS JSON).
  2. Display real `ImsInvoiceDto` columns (`Section`, `Supplier GSTIN`, `Supplier Name`, `Invoice No`, `Date`, `Taxable`, `Eligible ITC`, `Reduced ITC`, `Action Status`, `Remarks`, `Recon Status`) with `Enter` voucher drill-down.
- **Verification**: Swing UI test executing `ORACLE-STAT-004` batch actions, partial ITC reduction, `PENDING` period shift, `Books View`, and offline JSON export.

### `GAP-W6-SWG-006` — Swing GSTR-3B 1-Row Stub Missing Tables 3.1/3.2/4/5/6.1, Multi-GSTIN, `Ctrl+J` & JSON Export
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflow**: `WF-STAT-007`, `ORACLE-STAT-001`
- **Evidence (`file:line`)**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/ReportsWorkbenchPanel.java:2701-2706, 3459-3467` — dumps `Gstr3bReportDto` into 1-row `populateGenericReportJson`; zero `Export GSTR-3B JSON` action (`domainActionButtonLabel` falls through to `"Refresh Statement [F5]"`!).
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/DesktopApiClient.java:3940-3959` — missing `gstRegistrationId`, `returnPeriod`, and `exportGstr3b`.
- **Acceptance Criteria**:
  1. Render structured multi-row Swing GSTR-3B tables (`3.1a..e`, `3.2`, `4A/4B/4C/4D`, `5`, `6.1` Rule 88A ITC vs Cash breakup) with Multi-GSTIN selector, `Ctrl+J` Uncertain Transactions modal, `Alt+E` Export JSON (`JFileChooser`), and `Ctrl+P` PDF.
- **Verification**: Swing UI test asserting `ORACLE-STAT-001` (`₹ 20,064` / `₹ 19,908` / `₹ 156 Cr`) and `ORACLE-STAT-003` RCM rows.

### `GAP-W6-SWG-007` — Swing GSTR-9 Hardcodes `"2026-27"`, Sends Wrong Param `financialYear`, & Crashes Jackson Parsing Binary `.xlsx` as `JsonNode`
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflow**: `WF-STAT-008`, `ORACLE-STAT-001`
- **Evidence (`file:line`)**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/ReportsWorkbenchPanel.java:2966-2974, 3468-3476` — hardcodes `"2026-27"` and passes `Map.of("financialYear", "2026-27")`.
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/DesktopApiClient.java:3961-3989` — sends `?financialYear=` (backend `GstStatutoryController.java:263` expects `fiscalYearId` UUID!), omits `gstRegistrationId`, and `exportGstr9` calls `sendMutationJson(..., JsonNode.class)` against binary `.xlsx` response (`XLSX_MEDIA_TYPE`) causing Jackson parse crash!
- **Acceptance Criteria**:
  1. Pass canonical `fiscalYearId` UUID (from FY dropdown) and `gstRegistrationId` (from GSTIN dropdown) on `getGstr9Report` and `exportGstr9`.
  2. Stream raw binary `byte[]` on `exportGstr9` supporting `format = XLSX | JSON` and `sections = ALL_SECTIONS | HSN_ONLY`, saving via `JFileChooser`.
  3. Render complete GSTR-9 Parts II–VI (Tables 4–18) + Books vs GSTR-1 vs GSTR-3B Variance Table in Swing.
- **Verification**: Swing integration test verifying `.xlsx` & `.json` exports save valid non-empty files without Jackson errors and display `₹ 0.00` variance on `ORACLE-STAT-001`.

### `GAP-W6-SWG-008` — Swing `EINVOICE` & `EWAY_BILL` Are Fake Aliases Calling `getGstr1Report` with ZERO e-Invoice/EWB API Methods
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflow**: `WF-STAT-009`, `WF-STAT-010`
- **Evidence (`file:line`)**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/ReportsWorkbenchPanel.java:3449-3458` — `"STAT_REPORT:EINVOICE"` and `"STAT_REPORT:EWAY_BILL"` literally call `api.getGstr1Report(companyId, from, to)`!
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/DesktopApiClient.java:3724-4163` — ZERO e-Invoice or e-Way Bill HTTP client methods!
- **Acceptance Criteria**:
  1. Implement complete Swing **e-Invoice Register** (`STAT_REPORT:EINVOICE`) and **e-Way Bill Register** (`STAT_REPORT:EWAY_BILL`) backed by `GET /gst/einvoice` and `GET /gst/ewaybill`.
  2. Wire 30-day window status column, Live Generate (`F8`/`Ctrl+Shift+E`, showing `503 MC-CONNECTOR-DISABLED` cleanly or exact `422` message), `Alt+X` Cancel (24h guard), `Alt+E` Offline NIC JSON Export (`JFileChooser`), `Alt+O` Offline NIC JSON Import, Signed QR preview dialog, and e-Way Bill Part-B Form / Update Part-B (`Alt+B`) / Extend Validity (`Alt+V`).
- **Verification**: Swing UI + API test verifying real e-Invoice/EWB registers, 30-day/24h error display, and offline NIC JSON round-trip.

### `GAP-W6-SWG-009` — Swing TDS 26Q / Challan ITNS 281 / TCS 27EQ Hardcodes `"2026-27"`/`"Q1"`, Wrong Param `financialYear`, & Crashes Jackson on `text/plain` FVU
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflow**: `WF-STAT-011`, `WF-STAT-012`, `ORACLE-STAT-001`
- **Evidence (`file:line`)**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/ReportsWorkbenchPanel.java:2975-2983, 3486-3494` — hardcodes `"2026-27"` & `"Q1"`, ignores `STAT_REPORT:TDS_CHALLAN` distinction, and discards FVU response.
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/DesktopApiClient.java:4111-4162` — `getForm26QReport` sends `?financialYear=` (backend expects `fiscalYearId` UUID); `exportTdsFvu` parses `text/plain` FVU response (`TdsStatutoryController.java:162`) as `JsonNode.class` causing guaranteed Jackson crash; `recordTdsChallan` is dead unused code!
- **Acceptance Criteria**:
  1. Fix `DesktopApiClient` to pass `fiscalYearId` UUID and return raw `byte[]` on `exportTdsFvu` (`TXT` / `FVU`, `26Q` / `27EQ`).
  2. Build interactive Swing TDS/TCS views (`TDS_26Q`, `TDS_CHALLAN`, `TDS_OUTSTANDINGS`, `TCS_27EQ`) with FY UUID dropdown, Quarter selector (`Q1`–`Q4`), Deductions table (with Sec 197/206AA column & `Enter` voucher drill-down), `Alt+C` Record/Map ITNS 281 Challan modal, `Alt+V` Protean FVU 1.2 Validator dialog, and `Alt+E` FVU file save (`JFileChooser`).
- **Verification**: Swing integration test verifying `ORACLE-STAT-001`, ITNS 281 creation/mapping, FVU validation errors & clean `.fvu`/`.txt` save.

### `GAP-W6-SWG-010` — Swing `AUDIT:EDIT_LOG` Explorer Reads Non-Existent JSON Keys, Seeds Fake Offline Data & Cannot Browse All 18 Types
- **Severity**: `P0` | **Owner**: `mc-swing-desktop-engineer` | **Workflow**: `WF-STAT-013`, `ORACLE-STAT-005`
- **Evidence (`file:line`)**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/ReportsWorkbenchPanel.java:3495-3514, 3772-3796` — `populateEditLogVersions` reads non-existent top-level fields (`amount`, `cancelled`, `voucherNumber`, `alterId`, `narration`) instead of `EditLogVersionDto` fields, outputting `"Vch #1 | 0.00 | 0.00 | Active"`; only loads a single `activeVoucherId` (cannot browse company-wide history across all 18 types or deleted records!).
  - `ReportsWorkbenchPanel.java:3838-3841` — seeds fake hardcoded `"Vch #1 | 2500.00 -> 2750.00 -> CANCELLED"` offline rows!
- **Acceptance Criteria**:
  1. Remove fake offline seed rows and back `AUDIT:EDIT_LOG` with `GET /api/v1/companies/{companyId}/edit-log/explorer`, adding Entity Type filter (All 18 types including `VOUCHER` & `COMPANY`), Operation filter (`CREATE`/`UPDATE`/`CANCEL`/`DELETE`), date range & search bar.
  2. Pressing `Enter` or `Alt+Q` on any Explorer row opens `openEditLogRedlineModal(entityType, entityId, label)` cleanly.
- **Verification**: Swing test verifying deleted master + cancelled voucher (`v1 -> v2 -> v3`) appear in `AUDIT:EDIT_LOG` and open redline diff on `Enter`.

### `GAP-W6-SWG-011` — Swing `EditLogRedlinePanel` Fails to Bind Real `F12` Key, Flattens Top-Level Keys Only & Lacks Baseline Version Picker
- **Severity**: `P1` | **Owner**: `mc-swing-desktop-engineer` | **Workflow**: `WF-STAT-013`, `KEY-STAT-005`
- **Evidence (`file:line`)**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:6040-6041` — modal action advertises `"Show Altered Only [F12]"` but binds `KeyStroke.getKeyStroke("ctrl shift F")`, so pressing `F12` does NOT toggle the modal (opens global Screen Configure instead!).
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/EditLogRedlinePanel.java:295-338` — `extractFlatMap` only iterates top-level keys of `snapshotJson` (nested `lines[]`/`inventoryLines[]` stringified raw) and compares `row` vs `row - 1` only.
- **Acceptance Criteria**:
  1. Bind real `KeyEvent.VK_F12` inside `EditLogRedlinePanel` / modal `InputMap` (`WHEN_IN_FOCUSED_WINDOW`) overriding global `F12` while Edit Log modal is topmost.
  2. Recursively flatten nested JSON maps/arrays (`lines[0].amount`, `inventoryLines[0].declaredMrp`, etc.) and add a baseline version combo (`Compare against: Previous | v1 | v2...`) plus `Ctrl+P` PDF export button.
- **Verification**: Swing headless keystroke test dispatching `VK_F12` inside Edit Log modal and verifying altered-only toggle + nested line-amount redline diff.

### `GAP-W6-SWG-012` — Swing `VoucherEntryPanel` Lacks Per-Line Editable `declaredMrp` & Company Form Lacks `TAN` Field
- **Severity**: `P1` | **Owner**: `mc-swing-desktop-engineer` | **Workflow**: `WF-STAT-002`, `WF-STAT-012`
- **Evidence (`file:line`)**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/VoucherEntryPanel.java:2560` — silently copies `item.isTobaccoMrpItem() ? item.mrpPerUnit() : null` with no editable per-line `Declared MRP` column/editor when invoice MRP differs from master default.
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java` (Company Create/Alter form) — lacks validated 10-char `TAN` field required for Protean FVU 1.2.
- **Acceptance Criteria**:
  1. Expose editable `Declared MRP (₹)` field/column on Tobacco MRP inventory lines in `VoucherEntryPanel`, sending overridden `declaredMrp` into `computeGstPreview` (`Ctrl+I`) and `UpsertVoucherCommand`.
  2. Add validated 10-char `TAN` input field to Swing Company Create/Alter panel and wire `Alt+Q` Edit Log action for `COMPANY`.
- **Verification**: Swing voucher test overriding `declaredMrp` on Tobacco item and asserting `Ctrl+I` Tax Analysis matches `ORACLE-STAT-003`.

### `GAP-W6-SWG-013` — Swing Gateway `D -> O`, Top Bar (`Alt+Y`/`Alt+Z`/`Alt+O`/`Alt+E`) & SmartFind Missing Statutory Routes & Mnemonic Drift
- **Severity**: `P1` | **Owner**: `mc-swing-desktop-engineer` | **Workflow**: `MENU-STAT-002..038`
- **Evidence (`file:line`)**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/GatewayCascadeTree.java:194-202` — `D -> O` omits `U: Uncertain Transactions (GST)`, `H: HSN / SAC Summary`, `O: TDS Outstandings`, `S: TCS Form 27EQ`, `G: GST Registrations`, and uses mnemonic `'Q'` for Form 26Q instead of Web's `'T'`!
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:4675-4763` — `Alt+Y` hides Audit Chain under `"Backup Company Data"` & omits Quarantine Console; `Alt+Z` omits e-Invoice & IMS; `Alt+O` omits GSTR-2B/IMS/NIC JSON imports; `Alt+E` omits TDS Protean FVU 1.2!
  - `MoneyCraftDesktopFrame.java:8386-8388` — `navigateToSmartFindHit` routes ALL `STATUTORY` hits unconditionally to `STAT_REPORT:GSTR_1`!
- **Acceptance Criteria**:
  1. Synchronize Swing `D -> O`, `D -> V`, Top Bar (`Alt+Y`, `Alt+Z`, `Alt+O`, `Alt+E`), and `Alt+G` Go To menu trees 1:1 with `SHORTCUT_SPEC.md` (`MENU-STAT-001..038`).
  2. Fix `navigateToSmartFindHit` to dispatch exact statutory routes (`gstr1`, `gstr2b`, `gstr3b`, `gstr9`, `ims`, `einvoice`, `ewaybill`, `tds`, `tcs`, `edit-log`, `audit`).
- **Verification**: Swing menu & SmartFind navigation test verifying every `MENU-STAT-*` entry activates its exact target route.

### `GAP-W6-SWG-014` — `DesktopApiClient` Missing Binary Download Helpers & Wave 6 Statutory/Audit Endpoints
- **Severity**: `P2` | **Owner**: `mc-swing-desktop-engineer` | **Workflow**: All `WF-STAT-*`
- **Evidence (`file:line`)**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/DesktopApiClient.java:3695-4163, 4558-4584` — missing binary `sendMutationBytes` helper (causing Jackson crashes on `.xlsx`/`.fvu`), missing `gstRegistrationId` on GSTR-1/3B/9/IMS methods, and missing client methods for Uncertain Resolve, GSTR-2B, IMS batch/export/books-view/GSTIN lookup, GSTR-3B export, e-Invoice/EWB full lifecycle, TDS deductions/challans/map/validate-fvu/27EQ, Edit Log Explorer, and Admin Quarantine/Forensic Audit Events.
- **Acceptance Criteria**: Add typed DTOs + `sendMutationBytes` + complete Wave 6 API client methods in `DesktopApiClient` using off-EDT `CompletableFuture` + `ContextEpochGuard`.
- **Verification**: Desktop HTTP client contract test (WireMock / MockHttpServer) covering binary `.xlsx`/`.fvu`/`.pdf` streaming and every Wave 6 endpoint.

---

## 6. Recommended Wave 6 Non-Regression Execution Sequence

1. **Step 1 — Schema & Core Server Engine (`mc-db-schema-architect` + `mc-spring-backend-engineer`)**:
   - Author backward-compatible Expand-and-Contract Flyway migration `V016__wave6_statutory_gstr2b_ims_tan_and_audit.sql` (`mc_company.tan`, `mc_gstr2b_import_batch` + `mc_gstr2b_entry` w/ RLS, `mc_ims_inward_invoice` section/per-head/exclude/effective-period expansions, `mc_eway_bill_record` Part-B columns, indexes on `mc_edit_log_version` & `mc_audit_event`).
   - Remediate `GAP-W6-SRV-001`..`016` in order: GST Engine/Tobacco MRP/Uncertain (`001`–`002`) -> GSTR-1/2B/IMS/3B/9 (`003`–`007`) -> e-Invoice/EWB (`008`–`009`) -> TDS/TCS/FVU (`010`–`012`) -> Edit Log Explorer + Forensic Audit Events + PDF Slugs + OpenAPI (`013`–`016`).
   - Run full Maven test suite against **real PostgreSQL 18** asserting `ORACLE-STAT-001..005` to `₹ 0.00` variance + zero regressions in Waves 1–5.
2. **Step 2 — Angular 22 Signals Web Parity (`mc-angular-ux-engineer`)**:
   - Remediate `GAP-W6-WEB-001`..`014` (starting with `statutory.models.ts`/`statutory.service.ts` + Tobacco MRP preview `009`, then GSTR-1/2B/IMS/3B/9/e-Invoice/TDS/TCS, then Edit Log Explorer + Quarantine/Forensic Admin Console + `Alt+G` Overlays & Top Bar).
   - Run Vitest + Playwright mouseless E2E covering all `WF-STAT-001..014` and `KEY-STAT-001..034`.
3. **Step 3 — Java 25 Swing Desktop Parity (`mc-swing-desktop-engineer`)**:
   - Remediate `GAP-W6-SWG-001`..`014` (starting with `DesktopApiClient` binary streaming & endpoints `014`, then Quarantine Banner + Forensic Audit Console `002`, then replacing every 1-row statutory/audit stub with full interactive Swing panels `001`, `003`–`010`, then `EditLogRedlinePanel` `F12`/deep-diff `011`, Voucher MRP/TAN `012`, and Gateway/Menu/SmartFind alignment `013`).
   - Run full Swing headless UI + live-API integration tests.
4. **Step 4 — Full-App Verification Gate (`mc-parity-workflow-verifier`)**:
   - Execute full-app verification across `server/`, `ui/`, and `desktop/` against real Dual-PG18 + `ORACLE-STAT-001..005` + `verify_manifest.py` zero-TODO gate, producing truthful `PASS`/`FAIL`/`NOT RUN` report in `moneycraft-target/execution/parity/wave-06/WORKFLOW_VERIFICATION_REPORT.md`.
