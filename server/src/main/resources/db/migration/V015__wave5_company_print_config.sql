SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '60s';

-- ============================================================================
-- MoneyCraft 2.0.0 — Wave 5 Persistent Company Print Configuration
-- Stream: db/migration/V015__wave5_company_print_config.sql
-- Scope:
--   1. Create tenant-isolated mc_company_print_config (1:1 per mc_company)
--      backing Alt+P -> Print Configuration across Web, Swing, and server-side
--      Playwright/PDFBox rendering (GAP-W5-SRV-003 / WF-RPT-011).
--   2. Enforce PostgreSQL 18 Row-Level Security (ENABLE + FORCE RLS) and
--      least-privilege mc_app_runtime grants (SELECT, INSERT, UPDATE only).
--   3. Note on MCA Edit Log: mc_edit_log_version.chk_mc_edit_log_entity_type
--      (V011) already admits 'COMPANY'; Print Configuration edits are audited
--      under entity_type = 'COMPANY' with zero mutation to append-only tables.
-- Pattern: Zero-Downtime Expand-and-Contract Additive Migration (DDL-001..006)
-- ============================================================================

CREATE TABLE IF NOT EXISTS mc_company_print_config (
    company_id uuid NOT NULL,
    paper_size varchar(24) NOT NULL DEFAULT 'A4',
    orientation varchar(16) NOT NULL DEFAULT 'PORTRAIT',
    default_copies integer NOT NULL DEFAULT 1,
    invoice_title varchar(120) NOT NULL DEFAULT 'TAX INVOICE',
    purchase_order_title varchar(120) NOT NULL DEFAULT 'PURCHASE ORDER',
    accent_color_hex varchar(16) NOT NULL DEFAULT '#006D68',
    watermark_text varchar(80),
    company_logo_data_uri text,
    show_company_logo boolean NOT NULL DEFAULT false,
    show_bank_details boolean NOT NULL DEFAULT true,
    show_hsn_summary boolean NOT NULL DEFAULT true,
    show_amount_in_words boolean NOT NULL DEFAULT true,
    show_signed_qr boolean NOT NULL DEFAULT true,
    show_gstin_pan boolean NOT NULL DEFAULT true,
    show_narration boolean NOT NULL DEFAULT true,
    bank_details_override text,
    terms_and_conditions text,
    declaration_text text NOT NULL DEFAULT 'We declare that this invoice shows the actual price of the goods/services described and that all particulars are true and correct.',
    authorized_signatory_label varchar(120) NOT NULL DEFAULT 'Authorised Signatory',
    footer_note varchar(240),
    version_no bigint NOT NULL DEFAULT 1,
    updated_by uuid,
    created_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_mc_company_print_config PRIMARY KEY (company_id),
    CONSTRAINT fk_mc_company_print_config_company FOREIGN KEY (company_id)
        REFERENCES mc_company (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_company_print_config_updated_by FOREIGN KEY (updated_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_mc_company_print_config_paper_size CHECK (
        paper_size IN ('A4', 'A5', 'LETTER', 'LEGAL', 'THERMAL_80MM', 'THERMAL_58MM')
    ),
    CONSTRAINT chk_mc_company_print_config_orientation CHECK (
        orientation IN ('PORTRAIT', 'LANDSCAPE')
    ),
    CONSTRAINT chk_mc_company_print_config_default_copies CHECK (
        default_copies >= 1 AND default_copies <= 20
    ),
    CONSTRAINT chk_mc_company_print_config_invoice_title CHECK (
        length(trim(invoice_title)) > 0
    ),
    CONSTRAINT chk_mc_company_print_config_po_title CHECK (
        length(trim(purchase_order_title)) > 0
    ),
    CONSTRAINT chk_mc_company_print_config_accent_color CHECK (
        accent_color_hex ~ '^#([0-9A-Fa-f]{3}|[0-9A-Fa-f]{6})$'
    ),
    CONSTRAINT chk_mc_company_print_config_logo_data_uri CHECK (
        company_logo_data_uri IS NULL
        OR (
            company_logo_data_uri ~* '^data:image/(png|svg\+xml)[;,]'
            AND octet_length(company_logo_data_uri) <= 1048576
        )
    ),
    CONSTRAINT chk_mc_company_print_config_signatory CHECK (
        length(trim(authorized_signatory_label)) > 0
    ),
    CONSTRAINT chk_mc_company_print_config_version_no CHECK (
        version_no >= 1
    )
);

ALTER TABLE mc_company_print_config ENABLE ROW LEVEL SECURITY;
ALTER TABLE mc_company_print_config FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS pol_mc_company_print_config_tenant_isolation ON mc_company_print_config;
CREATE POLICY pol_mc_company_print_config_tenant_isolation ON mc_company_print_config
    USING (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    );

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'mc_app_runtime') THEN
        GRANT SELECT, INSERT, UPDATE ON mc_company_print_config TO mc_app_runtime;
        REVOKE DELETE, TRUNCATE ON mc_company_print_config FROM mc_app_runtime;
    END IF;
END;
$$;
