SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '60s';

-- ============================================================================
-- MoneyCraft 2.0.0 — Wave 6 Statutory Compliance (GSTR-2B Reconciliation,
-- Rel 7.2 IMS Schema Expansion, GSTR-1 Export/CDN Metadata, Company TAN,
-- e-Invoice/e-Way Bill Lifecycle Metadata & MCA Edit Log 18-Type Superset)
-- Stream: db/migration/V016__wave6_statutory_gstr2b_ims_tan_and_audit.sql
-- Scope:
--   1. GAP-W6-SRV-004: New tenant-isolated GSTR-2B reconciliation tables
--      (mc_gstr2b_import_batch, mc_gstr2b_entry) with composite tenant FKs,
--      MCJ1-DATA-01 exact fixed-point numeric checks, ENABLE + FORCE RLS,
--      and mc_app_runtime grants.
--   2. GAP-W6-SRV-005: Expand mc_ims_inward_invoice.doc_type CHECK superset
--      (B2B, B2BA, B2BCN, B2BDN, CDNR, CDNRA, B2BDNA, IMPG, IMPGA, IMPGSEZ,
--      IMPGSEZA) + Rel 7.2 metadata columns (ims_section, exclude_from_gstr3b,
--      effective_gstr2b_period, effective_gstr3b_period,
--      amendment_original_invoice_no, amendment_original_invoice_date),
--      mc_ims_action_log matching metadata, and mc_connector_session
--      GSTIN_LOOKUP superset.
--   3. GAP-W6-SRV-003 / GAP-W6-SRV-002: Preserve existing V002 mc_journal
--      export/shipping columns (export_type, shipping_bill_no,
--      shipping_bill_date, shipping_port_code), add nullable CDNR/CDNUR
--      reference metadata (original_invoice_no, original_invoice_date,
--      cdn_reason_code) on mc_journal, and add conflict_accepted_at on
--      mc_tax_allocation.
--   4. GAP-W6-SRV-010 / GAP-W6-SRV-011: Add nullable mc_company.tan (10-char
--      regex-validated TAN for Protean FVU 1.2) and nullable
--      mc_tds_deduction.deduction_reason_code (Sec 197 / 206AA FVU remark).
--   5. GAP-W6-SRV-008 / GAP-W6-SRV-009: Expand mc_einvoice_irn and
--      mc_eway_bill with missing offline-import tracking, cancellation actor,
--      EWB cancel_reason_code, Part-B update metadata, validity extension
--      counters/metadata, and widened status CHECK supersets (preserving all
--      V006 Part-B & cancel columns already present).
--   6. GAP-W6-SRV-013: Expand mc_edit_log_version.chk_mc_edit_log_entity_type
--      as strict superset adding 'EMPLOYEE' (all 18 entity types) while
--      preserving append-only triggers and privilege revocations.
-- Pattern: Zero-Downtime Expand-and-Contract Additive Migration (DDL-001..006)
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. GAP-W6-SRV-004: GSTR-2B Reconciliation Tables (New Tenant-Isolated Tables)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mc_gstr2b_import_batch (
    id uuid NOT NULL,
    company_id uuid NOT NULL,
    gst_registration_id uuid NOT NULL,
    return_period varchar(16) NOT NULL,
    imported_at timestamptz(6) NOT NULL DEFAULT clock_timestamp(),
    imported_by uuid,
    source_filename varchar(255),
    row_count integer NOT NULL DEFAULT 0,
    tolerance_amount numeric NOT NULL DEFAULT 1.00,
    created_at timestamptz(6) NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT pk_mc_gstr2b_import_batch PRIMARY KEY (company_id, id),
    CONSTRAINT uq_mc_gstr2b_import_batch_id UNIQUE (id),
    CONSTRAINT fk_mc_gstr2b_batch_company FOREIGN KEY (company_id)
        REFERENCES mc_company (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_gstr2b_batch_gst_reg FOREIGN KEY (company_id, gst_registration_id)
        REFERENCES mc_gst_registration (company_id, id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_gstr2b_batch_imported_by FOREIGN KEY (imported_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_mc_gstr2b_batch_return_period CHECK (length(trim(return_period)) > 0),
    CONSTRAINT chk_mc_gstr2b_batch_row_count CHECK (row_count >= 0),
    CONSTRAINT chk_mc_gstr2b_batch_tolerance CHECK (
        tolerance_amount >= 0
        AND tolerance_amount < 1000000000000000000
        AND tolerance_amount = trunc(tolerance_amount, 6)
    )
);

CREATE INDEX IF NOT EXISTS idx_mc_gstr2b_batch_reg_period
    ON mc_gstr2b_import_batch (company_id, gst_registration_id, return_period, imported_at DESC);

ALTER TABLE mc_gstr2b_import_batch ENABLE ROW LEVEL SECURITY;
ALTER TABLE mc_gstr2b_import_batch FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS pol_mc_gstr2b_import_batch_tenant_isolation ON mc_gstr2b_import_batch;
CREATE POLICY pol_mc_gstr2b_import_batch_tenant_isolation ON mc_gstr2b_import_batch
    USING (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    );

CREATE TABLE IF NOT EXISTS mc_gstr2b_entry (
    id uuid NOT NULL,
    company_id uuid NOT NULL,
    batch_id uuid NOT NULL,
    gst_registration_id uuid NOT NULL,
    return_period varchar(16) NOT NULL,
    supplier_gstin varchar(15) NOT NULL,
    supplier_name varchar(200),
    doc_type varchar(24) NOT NULL DEFAULT 'B2B',
    invoice_number varchar(64) NOT NULL,
    invoice_date date NOT NULL,
    place_of_supply varchar(4),
    reverse_charge boolean NOT NULL DEFAULT false,
    taxable_value numeric NOT NULL DEFAULT 0,
    igst_amount numeric NOT NULL DEFAULT 0,
    cgst_amount numeric NOT NULL DEFAULT 0,
    sgst_amount numeric NOT NULL DEFAULT 0,
    cess_amount numeric NOT NULL DEFAULT 0,
    itc_availability varchar(24) NOT NULL DEFAULT 'AVAILABLE',
    match_status varchar(32) NOT NULL DEFAULT 'AVAILABLE_ONLY_IN_2B',
    matched_journal_id uuid,
    mismatch_reason text,
    manual_override boolean NOT NULL DEFAULT false,
    reconciled_by uuid,
    reconciled_at timestamptz(6),
    version_no bigint NOT NULL DEFAULT 1,
    created_at timestamptz(6) NOT NULL DEFAULT clock_timestamp(),
    updated_at timestamptz(6) NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT pk_mc_gstr2b_entry PRIMARY KEY (company_id, id),
    CONSTRAINT uq_mc_gstr2b_entry_id UNIQUE (id),
    CONSTRAINT uq_mc_gstr2b_entry_portal_doc UNIQUE (
        company_id,
        gst_registration_id,
        return_period,
        supplier_gstin,
        doc_type,
        invoice_number,
        invoice_date
    ),
    CONSTRAINT fk_mc_gstr2b_entry_company FOREIGN KEY (company_id)
        REFERENCES mc_company (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_gstr2b_entry_batch FOREIGN KEY (company_id, batch_id)
        REFERENCES mc_gstr2b_import_batch (company_id, id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_gstr2b_entry_gst_reg FOREIGN KEY (company_id, gst_registration_id)
        REFERENCES mc_gst_registration (company_id, id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_gstr2b_entry_matched_journal FOREIGN KEY (company_id, matched_journal_id)
        REFERENCES mc_journal (company_id, id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_gstr2b_entry_reconciled_by FOREIGN KEY (reconciled_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_mc_gstr2b_entry_return_period CHECK (length(trim(return_period)) > 0),
    CONSTRAINT chk_mc_gstr2b_entry_supplier_gstin CHECK (length(trim(supplier_gstin)) > 0),
    CONSTRAINT chk_mc_gstr2b_entry_invoice_number CHECK (length(trim(invoice_number)) > 0),
    CONSTRAINT chk_mc_gstr2b_entry_doc_type CHECK (
        doc_type IN (
            'B2B',
            'B2BA',
            'B2BCN',
            'B2BDN',
            'CDNR',
            'CDNRA',
            'B2BDNA',
            'ISD',
            'ISDA',
            'IMPG',
            'IMPGA',
            'IMPGSEZ',
            'IMPGSEZA',
            'INVOICE',
            'DEBIT_NOTE',
            'CREDIT_NOTE',
            'AMENDMENT'
        )
    ),
    CONSTRAINT chk_mc_gstr2b_entry_itc_avail CHECK (
        itc_availability IN ('AVAILABLE', 'NOT_AVAILABLE', 'INELIGIBLE', 'Y', 'N')
    ),
    CONSTRAINT chk_mc_gstr2b_entry_match_status CHECK (
        match_status IN (
            'MATCHED',
            'MISMATCHED',
            'AVAILABLE_ONLY_IN_2B',
            'AVAILABLE_ONLY_IN_BOOKS'
        )
    ),
    CONSTRAINT chk_mc_gstr2b_entry_amounts CHECK (
        taxable_value >= 0 AND taxable_value < 1000000000000000000 AND taxable_value = trunc(taxable_value, 6)
        AND igst_amount >= 0 AND igst_amount < 1000000000000000000 AND igst_amount = trunc(igst_amount, 6)
        AND cgst_amount >= 0 AND cgst_amount < 1000000000000000000 AND cgst_amount = trunc(cgst_amount, 6)
        AND sgst_amount >= 0 AND sgst_amount < 1000000000000000000 AND sgst_amount = trunc(sgst_amount, 6)
        AND cess_amount >= 0 AND cess_amount < 1000000000000000000 AND cess_amount = trunc(cess_amount, 6)
    ),
    CONSTRAINT chk_mc_gstr2b_entry_version_no CHECK (version_no >= 1)
);

CREATE INDEX IF NOT EXISTS idx_mc_gstr2b_entry_reg_period_status
    ON mc_gstr2b_entry (company_id, gst_registration_id, return_period, match_status);

CREATE INDEX IF NOT EXISTS idx_mc_gstr2b_entry_batch
    ON mc_gstr2b_entry (company_id, batch_id);

CREATE INDEX IF NOT EXISTS idx_mc_gstr2b_entry_matched_journal
    ON mc_gstr2b_entry (company_id, matched_journal_id)
    WHERE matched_journal_id IS NOT NULL;

ALTER TABLE mc_gstr2b_entry ENABLE ROW LEVEL SECURITY;
ALTER TABLE mc_gstr2b_entry FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS pol_mc_gstr2b_entry_tenant_isolation ON mc_gstr2b_entry;
CREATE POLICY pol_mc_gstr2b_entry_tenant_isolation ON mc_gstr2b_entry
    USING (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    );

-- ----------------------------------------------------------------------------
-- 2. GAP-W6-SRV-005: Rel 7.2 IMS Schema Expansions (mc_ims_inward_invoice,
--    mc_ims_action_log & mc_connector_session)
-- ----------------------------------------------------------------------------
ALTER TABLE mc_ims_inward_invoice
    DROP CONSTRAINT IF EXISTS chk_mc_ims_inward_doc_type;

ALTER TABLE mc_ims_inward_invoice
    ADD CONSTRAINT chk_mc_ims_inward_doc_type CHECK (
        doc_type IN (
            'INVOICE',
            'DEBIT_NOTE',
            'CREDIT_NOTE',
            'AMENDMENT',
            'B2B',
            'B2BA',
            'B2BCN',
            'B2BDN',
            'CDNR',
            'CDNRA',
            'B2BDNA',
            'IMPG',
            'IMPGA',
            'IMPGSEZ',
            'IMPGSEZA'
        )
    ) NOT VALID;

ALTER TABLE mc_ims_inward_invoice
    VALIDATE CONSTRAINT chk_mc_ims_inward_doc_type;

ALTER TABLE mc_ims_inward_invoice
    ADD COLUMN IF NOT EXISTS ims_section varchar(16),
    ADD COLUMN IF NOT EXISTS exclude_from_gstr3b boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS effective_gstr2b_period varchar(16),
    ADD COLUMN IF NOT EXISTS effective_gstr3b_period varchar(16),
    ADD COLUMN IF NOT EXISTS amendment_original_invoice_no varchar(64),
    ADD COLUMN IF NOT EXISTS amendment_original_invoice_date date;

ALTER TABLE mc_ims_inward_invoice
    DROP CONSTRAINT IF EXISTS chk_mc_ims_inward_section;

ALTER TABLE mc_ims_inward_invoice
    ADD CONSTRAINT chk_mc_ims_inward_section CHECK (
        ims_section IS NULL
        OR ims_section IN (
            'B2B',
            'B2BA',
            'B2BCN',
            'B2BDN',
            'CDNR',
            'CDNRA',
            'B2BDNA',
            'IMPG',
            'IMPGA',
            'IMPGSEZ',
            'IMPGSEZA'
        )
    ) NOT VALID;

ALTER TABLE mc_ims_inward_invoice
    VALIDATE CONSTRAINT chk_mc_ims_inward_section;

ALTER TABLE mc_ims_action_log
    ADD COLUMN IF NOT EXISTS exclude_from_gstr3b boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS effective_gstr2b_period varchar(16),
    ADD COLUMN IF NOT EXISTS effective_gstr3b_period varchar(16);

ALTER TABLE mc_connector_session
    DROP CONSTRAINT IF EXISTS chk_mc_connector_session_type;

ALTER TABLE mc_connector_session
    ADD CONSTRAINT chk_mc_connector_session_type CHECK (
        connector_type IN (
            'EINVOICE_NIC',
            'EWAYBILL_NIC',
            'GSTN_IMS',
            'GSTIN_LOOKUP',
            'GSP_UNIFIED'
        )
    ) NOT VALID;

ALTER TABLE mc_connector_session
    VALIDATE CONSTRAINT chk_mc_connector_session_type;

-- ----------------------------------------------------------------------------
-- 3. GAP-W6-SRV-003 & GAP-W6-SRV-002: GSTR-1 Export/CDNR Metadata & Conflict
--    Acceptance Timestamp
--    Note: mc_journal ALREADY contains export_type, shipping_bill_no,
--    shipping_bill_date, and shipping_port_code from V002. Here we add the
--    missing nullable CDNR/CDNUR original invoice & reason fields on mc_journal
--    and conflict_accepted_at on mc_tax_allocation.
-- ----------------------------------------------------------------------------
ALTER TABLE mc_journal
    ADD COLUMN IF NOT EXISTS original_invoice_no varchar(64),
    ADD COLUMN IF NOT EXISTS original_invoice_date date,
    ADD COLUMN IF NOT EXISTS cdn_reason_code varchar(32);

ALTER TABLE mc_tax_allocation
    ADD COLUMN IF NOT EXISTS conflict_accepted_at timestamptz(6);

-- ----------------------------------------------------------------------------
-- 4. GAP-W6-SRV-010 & GAP-W6-SRV-011: Company TAN & TDS Deduction Reason Code
-- ----------------------------------------------------------------------------
ALTER TABLE mc_company
    ADD COLUMN IF NOT EXISTS tan varchar(10);

ALTER TABLE mc_company
    DROP CONSTRAINT IF EXISTS chk_mc_company_tan;

ALTER TABLE mc_company
    ADD CONSTRAINT chk_mc_company_tan CHECK (
        tan IS NULL OR tan ~ '^[A-Z]{4}[0-9]{5}[A-Z]$'
    ) NOT VALID;

ALTER TABLE mc_company
    VALIDATE CONSTRAINT chk_mc_company_tan;

ALTER TABLE mc_tds_deduction
    ADD COLUMN IF NOT EXISTS deduction_reason_code varchar(4);

ALTER TABLE mc_tds_deduction
    DROP CONSTRAINT IF EXISTS chk_mc_tds_deduction_reason_code;

ALTER TABLE mc_tds_deduction
    ADD CONSTRAINT chk_mc_tds_deduction_reason_code CHECK (
        deduction_reason_code IS NULL
        OR deduction_reason_code IN ('A', 'B', 'C', 'T', 'Y', 'S', 'Z')
    ) NOT VALID;

ALTER TABLE mc_tds_deduction
    VALIDATE CONSTRAINT chk_mc_tds_deduction_reason_code;

-- ----------------------------------------------------------------------------
-- 5. GAP-W6-SRV-008 & GAP-W6-SRV-009: e-Invoice & e-Way Bill Lifecycle Metadata
--    Note:
--      - mc_einvoice_irn (V006) already has cancel_reason_code, cancel_remarks,
--        cancelled_at. Here we add offline import tracking, ewb_no, cancelled_by,
--        and widen chk_mc_einvoice_status.
--      - mc_eway_bill (V006) already has transporter_id, transporter_name,
--        vehicle_no, vehicle_type, transport_mode, transport_doc_no,
--        transport_doc_date, distance_km, valid_upto, cancel_remarks,
--        cancelled_at. Here we add cancel_reason_code, cancelled_by,
--        extended_count + extension details, Part-B update tracking, offline
--        import tracking, and widen chk_mc_eway_bill_status.
-- ----------------------------------------------------------------------------
ALTER TABLE mc_einvoice_irn
    ADD COLUMN IF NOT EXISTS source_channel varchar(24) NOT NULL DEFAULT 'LIVE_SPI',
    ADD COLUMN IF NOT EXISTS offline_imported_at timestamptz(6),
    ADD COLUMN IF NOT EXISTS offline_imported_by uuid,
    ADD COLUMN IF NOT EXISTS offline_source_filename varchar(255),
    ADD COLUMN IF NOT EXISTS ewb_no varchar(20),
    ADD COLUMN IF NOT EXISTS cancelled_by uuid;

ALTER TABLE mc_einvoice_irn
    DROP CONSTRAINT IF EXISTS fk_mc_einvoice_offline_imported_by;

ALTER TABLE mc_einvoice_irn
    ADD CONSTRAINT fk_mc_einvoice_offline_imported_by FOREIGN KEY (offline_imported_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT NOT VALID;

ALTER TABLE mc_einvoice_irn
    VALIDATE CONSTRAINT fk_mc_einvoice_offline_imported_by;

ALTER TABLE mc_einvoice_irn
    DROP CONSTRAINT IF EXISTS fk_mc_einvoice_cancelled_by;

ALTER TABLE mc_einvoice_irn
    ADD CONSTRAINT fk_mc_einvoice_cancelled_by FOREIGN KEY (cancelled_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT NOT VALID;

ALTER TABLE mc_einvoice_irn
    VALIDATE CONSTRAINT fk_mc_einvoice_cancelled_by;

ALTER TABLE mc_einvoice_irn
    DROP CONSTRAINT IF EXISTS chk_mc_einvoice_source_channel;

ALTER TABLE mc_einvoice_irn
    ADD CONSTRAINT chk_mc_einvoice_source_channel CHECK (
        source_channel IN ('LIVE_SPI', 'OFFLINE_IMPORT', 'OFFLINE_EXPORT')
    ) NOT VALID;

ALTER TABLE mc_einvoice_irn
    VALIDATE CONSTRAINT chk_mc_einvoice_source_channel;

ALTER TABLE mc_einvoice_irn
    DROP CONSTRAINT IF EXISTS chk_mc_einvoice_status;

ALTER TABLE mc_einvoice_irn
    ADD CONSTRAINT chk_mc_einvoice_status CHECK (
        status IN ('GENERATED', 'CANCELLED', 'FAILED', 'OFFLINE_EXPORTED', 'OFFLINE_IMPORTED')
    ) NOT VALID;

ALTER TABLE mc_einvoice_irn
    VALIDATE CONSTRAINT chk_mc_einvoice_status;

ALTER TABLE mc_eway_bill
    ADD COLUMN IF NOT EXISTS cancel_reason_code varchar(8),
    ADD COLUMN IF NOT EXISTS cancelled_by uuid,
    ADD COLUMN IF NOT EXISTS extended_count integer NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS last_extended_at timestamptz(6),
    ADD COLUMN IF NOT EXISTS extend_reason_code varchar(8),
    ADD COLUMN IF NOT EXISTS extend_remarks varchar(255),
    ADD COLUMN IF NOT EXISTS remaining_distance_km integer,
    ADD COLUMN IF NOT EXISTS part_b_updated_at timestamptz(6),
    ADD COLUMN IF NOT EXISTS part_b_update_reason_code varchar(8),
    ADD COLUMN IF NOT EXISTS part_b_update_remarks varchar(255),
    ADD COLUMN IF NOT EXISTS part_b_from_place varchar(100),
    ADD COLUMN IF NOT EXISTS part_b_from_state varchar(4),
    ADD COLUMN IF NOT EXISTS source_channel varchar(24) NOT NULL DEFAULT 'LIVE_SPI',
    ADD COLUMN IF NOT EXISTS offline_imported_at timestamptz(6),
    ADD COLUMN IF NOT EXISTS offline_imported_by uuid,
    ADD COLUMN IF NOT EXISTS offline_source_filename varchar(255);

ALTER TABLE mc_eway_bill
    DROP CONSTRAINT IF EXISTS fk_mc_eway_bill_cancelled_by;

ALTER TABLE mc_eway_bill
    ADD CONSTRAINT fk_mc_eway_bill_cancelled_by FOREIGN KEY (cancelled_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT NOT VALID;

ALTER TABLE mc_eway_bill
    VALIDATE CONSTRAINT fk_mc_eway_bill_cancelled_by;

ALTER TABLE mc_eway_bill
    DROP CONSTRAINT IF EXISTS fk_mc_eway_bill_offline_imported_by;

ALTER TABLE mc_eway_bill
    ADD CONSTRAINT fk_mc_eway_bill_offline_imported_by FOREIGN KEY (offline_imported_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT NOT VALID;

ALTER TABLE mc_eway_bill
    VALIDATE CONSTRAINT fk_mc_eway_bill_offline_imported_by;

ALTER TABLE mc_eway_bill
    DROP CONSTRAINT IF EXISTS chk_mc_eway_bill_extended_count;

ALTER TABLE mc_eway_bill
    ADD CONSTRAINT chk_mc_eway_bill_extended_count CHECK (
        extended_count >= 0
    ) NOT VALID;

ALTER TABLE mc_eway_bill
    VALIDATE CONSTRAINT chk_mc_eway_bill_extended_count;

ALTER TABLE mc_eway_bill
    DROP CONSTRAINT IF EXISTS chk_mc_eway_bill_remaining_distance;

ALTER TABLE mc_eway_bill
    ADD CONSTRAINT chk_mc_eway_bill_remaining_distance CHECK (
        remaining_distance_km IS NULL
        OR remaining_distance_km BETWEEN 0 AND 4000
    ) NOT VALID;

ALTER TABLE mc_eway_bill
    VALIDATE CONSTRAINT chk_mc_eway_bill_remaining_distance;

ALTER TABLE mc_eway_bill
    DROP CONSTRAINT IF EXISTS chk_mc_eway_bill_source_channel;

ALTER TABLE mc_eway_bill
    ADD CONSTRAINT chk_mc_eway_bill_source_channel CHECK (
        source_channel IN ('LIVE_SPI', 'OFFLINE_IMPORT', 'OFFLINE_EXPORT')
    ) NOT VALID;

ALTER TABLE mc_eway_bill
    VALIDATE CONSTRAINT chk_mc_eway_bill_source_channel;

ALTER TABLE mc_eway_bill
    DROP CONSTRAINT IF EXISTS chk_mc_eway_bill_status;

ALTER TABLE mc_eway_bill
    ADD CONSTRAINT chk_mc_eway_bill_status CHECK (
        status IN (
            'PENDING',
            'GENERATED',
            'PART_A_ONLY',
            'PART_B_UPDATED',
            'EXTENDED',
            'CANCELLED',
            'FAILED',
            'OFFLINE_EXPORTED',
            'OFFLINE_IMPORTED'
        )
    ) NOT VALID;

ALTER TABLE mc_eway_bill
    VALIDATE CONSTRAINT chk_mc_eway_bill_status;

-- ----------------------------------------------------------------------------
-- 6. GAP-W6-SRV-013: Expand MCA Edit Log Allowed Entity Types to All 18 Types
--    Strict superset of V011 chk_mc_edit_log_entity_type adding 'EMPLOYEE'
--    while preserving append-only triggers and mc_app_runtime privilege guards.
-- ----------------------------------------------------------------------------
ALTER TABLE mc_edit_log_version
    DROP CONSTRAINT IF EXISTS chk_mc_edit_log_entity_type;

ALTER TABLE mc_edit_log_version
    ADD CONSTRAINT chk_mc_edit_log_entity_type CHECK (
        entity_type IN (
            'VOUCHER',
            'LEDGER',
            'ACCOUNT_GROUP',
            'STOCK_ITEM',
            'STOCK_GROUP',
            'STOCK_CATEGORY',
            'GODOWN',
            'UOM',
            'VOUCHER_TYPE',
            'COST_CENTRE',
            'GST_REGISTRATION',
            'COMPANY',
            'CURRENCY',
            'COST_CATEGORY',
            'PRICE_LIST',
            'BOM',
            'TDS_NATURE',
            'EMPLOYEE'
        )
    ) NOT VALID;

ALTER TABLE mc_edit_log_version
    VALIDATE CONSTRAINT chk_mc_edit_log_entity_type;

-- ----------------------------------------------------------------------------
-- 7. Least-Privilege Runtime Role Grants for New Wave 6 Tenant Tables
-- ----------------------------------------------------------------------------
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'mc_app_runtime') THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON mc_gstr2b_import_batch, mc_gstr2b_entry TO mc_app_runtime;
        REVOKE TRUNCATE ON mc_gstr2b_import_batch, mc_gstr2b_entry FROM mc_app_runtime;
    END IF;
END;
$$;
