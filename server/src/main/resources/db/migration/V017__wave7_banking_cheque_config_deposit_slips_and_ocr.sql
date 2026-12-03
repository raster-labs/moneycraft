SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '60s';

-- ============================================================================
-- MoneyCraft 2.0.0 — Wave 7 Banking, Cheque Print Config, Cash Deposit Slips,
-- Connected Banking Staging, Auto-BRS Lifecycle & OCR Provenance Expansion
-- Stream: db/migration/V017__wave7_banking_cheque_config_deposit_slips_and_ocr.sql
-- Scope:
--   1. W7-DB-001: New tenant-isolated tables:
--      - mc_cheque_print_config (per bank ledger CTS-2010 mm geometry & crossing)
--      - mc_cash_deposit_slip (exact integer 2000..1 denomination breakdown +
--        optional coins_amount with exact arithmetic CHECK)
--      - mc_connected_bank_payout_staging (connected banking statement pull &
--        payment instruction staging metadata — zero credentials)
--   2. W7-DB-002: Expand-only lifecycle columns & strict superset CHECKs on:
--      - mc_cheque_leaf (printed/cancelled audit metadata + BLANK/CANCELLED)
--      - mc_bank_statement_line (created_journal_id composite FK + ignored_reason)
--      - mc_brs_match (match_state, rejected_reason, updated_at +
--        AUTO_PROBABLE / AUTO_AMOUNT_DATE / VOUCHER_CREATED superset)
--   3. W7-DB-003: Expand-only OCR review/duplicate/GST columns & superset
--      status CHECK on mc_imported_doc_staging + mc_journal.ocr_document_id
--      composite tenant FK provenance.
--      Note: Concurrent indexes on pre-existing tables live in dedicated
--      non-transactional V018__wave7_banking_concurrent_indexes.sql per DDL-003.
-- Pattern: Zero-Downtime Expand-and-Contract Additive Migration (DDL-001..006)
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. W7-DB-001: Per-Bank Cheque Printing Geometry Configuration (WF-BNK-007)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mc_cheque_print_config (
    company_id uuid NOT NULL,
    bank_ledger_id uuid NOT NULL,
    template_code varchar(32) NOT NULL DEFAULT 'CTS_2010_STANDARD',
    width_mm numeric NOT NULL DEFAULT 203.00,
    height_mm numeric NOT NULL DEFAULT 93.00,
    cross_account_payee boolean NOT NULL DEFAULT true,
    cross_text varchar(64) NOT NULL DEFAULT 'A/C PAYEE ONLY',
    print_company_name boolean NOT NULL DEFAULT true,
    signatory_label varchar(120) NOT NULL DEFAULT 'For Company — Authorised Signatory',
    payee_x_mm numeric NOT NULL DEFAULT 25.00,
    payee_y_mm numeric NOT NULL DEFAULT 23.00,
    date_x_mm numeric NOT NULL DEFAULT 154.00,
    date_y_mm numeric NOT NULL DEFAULT 10.00,
    date_box_spacing_mm numeric NOT NULL DEFAULT 5.20,
    amount_words_x_mm numeric NOT NULL DEFAULT 32.00,
    amount_words_y_mm numeric NOT NULL DEFAULT 34.00,
    amount_words_line2_y_mm numeric NOT NULL DEFAULT 43.00,
    amount_figures_x_mm numeric NOT NULL DEFAULT 155.00,
    amount_figures_y_mm numeric NOT NULL DEFAULT 42.00,
    font_size_pt numeric NOT NULL DEFAULT 10.00,
    version_no bigint NOT NULL DEFAULT 1,
    updated_by uuid,
    created_at timestamptz(6) NOT NULL DEFAULT clock_timestamp(),
    updated_at timestamptz(6) NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT pk_mc_cheque_print_config PRIMARY KEY (company_id, bank_ledger_id),
    CONSTRAINT fk_mc_cheque_print_cfg_company FOREIGN KEY (company_id)
        REFERENCES mc_company (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_cheque_print_cfg_bank FOREIGN KEY (company_id, bank_ledger_id)
        REFERENCES mc_ledger (company_id, id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_cheque_print_cfg_updated_by FOREIGN KEY (updated_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_mc_cheque_print_cfg_template CHECK (
        template_code IN (
            'CTS_2010_STANDARD',
            'HDFC_CTS_2010',
            'ICICI_CTS_2010',
            'SBI_CTS_2010',
            'AXIS_CTS_2010',
            'CUSTOM'
        )
    ),
    CONSTRAINT chk_mc_cheque_print_cfg_dimensions CHECK (
        width_mm > 0 AND width_mm <= 300 AND width_mm = trunc(width_mm, 6)
        AND height_mm > 0 AND height_mm <= 300 AND height_mm = trunc(height_mm, 6)
    ),
    CONSTRAINT chk_mc_cheque_print_cfg_coords CHECK (
        payee_x_mm >= 0 AND payee_x_mm < width_mm AND payee_x_mm = trunc(payee_x_mm, 6)
        AND payee_y_mm >= 0 AND payee_y_mm < height_mm AND payee_y_mm = trunc(payee_y_mm, 6)
        AND date_x_mm >= 0 AND date_x_mm < width_mm AND date_x_mm = trunc(date_x_mm, 6)
        AND date_y_mm >= 0 AND date_y_mm < height_mm AND date_y_mm = trunc(date_y_mm, 6)
        AND date_box_spacing_mm > 0 AND date_box_spacing_mm <= 30 AND date_box_spacing_mm = trunc(date_box_spacing_mm, 6)
        AND amount_words_x_mm >= 0 AND amount_words_x_mm < width_mm AND amount_words_x_mm = trunc(amount_words_x_mm, 6)
        AND amount_words_y_mm >= 0 AND amount_words_y_mm < height_mm AND amount_words_y_mm = trunc(amount_words_y_mm, 6)
        AND amount_words_line2_y_mm >= 0 AND amount_words_line2_y_mm < height_mm AND amount_words_line2_y_mm = trunc(amount_words_line2_y_mm, 6)
        AND amount_figures_x_mm >= 0 AND amount_figures_x_mm < width_mm AND amount_figures_x_mm = trunc(amount_figures_x_mm, 6)
        AND amount_figures_y_mm >= 0 AND amount_figures_y_mm < height_mm AND amount_figures_y_mm = trunc(amount_figures_y_mm, 6)
        AND font_size_pt >= 6 AND font_size_pt <= 24 AND font_size_pt = trunc(font_size_pt, 6)
    ),
    CONSTRAINT chk_mc_cheque_print_cfg_cross_text CHECK (length(trim(cross_text)) > 0),
    CONSTRAINT chk_mc_cheque_print_cfg_signatory CHECK (length(trim(signatory_label)) > 0),
    CONSTRAINT chk_mc_cheque_print_cfg_version_no CHECK (version_no >= 1)
);

ALTER TABLE mc_cheque_print_config ENABLE ROW LEVEL SECURITY;
ALTER TABLE mc_cheque_print_config FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS pol_mc_cheque_print_config_tenant_isolation ON mc_cheque_print_config;
CREATE POLICY pol_mc_cheque_print_config_tenant_isolation ON mc_cheque_print_config
    USING (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    );

-- ----------------------------------------------------------------------------
-- 2. W7-DB-001: Cash Deposit Slip with Exact Denomination Arithmetic (WF-BNK-008)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mc_cash_deposit_slip (
    id uuid NOT NULL,
    company_id uuid NOT NULL,
    journal_id uuid NOT NULL,
    bank_ledger_id uuid NOT NULL,
    deposit_date date NOT NULL,
    bank_branch varchar(160),
    denom_2000 integer NOT NULL DEFAULT 0,
    denom_500 integer NOT NULL DEFAULT 0,
    denom_200 integer NOT NULL DEFAULT 0,
    denom_100 integer NOT NULL DEFAULT 0,
    denom_50 integer NOT NULL DEFAULT 0,
    denom_20 integer NOT NULL DEFAULT 0,
    denom_10 integer NOT NULL DEFAULT 0,
    denom_5 integer NOT NULL DEFAULT 0,
    denom_2 integer NOT NULL DEFAULT 0,
    denom_1 integer NOT NULL DEFAULT 0,
    coins_amount numeric NOT NULL DEFAULT 0,
    total_amount numeric NOT NULL,
    remarks varchar(255),
    version_no bigint NOT NULL DEFAULT 1,
    updated_by uuid,
    created_at timestamptz(6) NOT NULL DEFAULT clock_timestamp(),
    updated_at timestamptz(6) NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT pk_mc_cash_deposit_slip PRIMARY KEY (company_id, id),
    CONSTRAINT uq_mc_cash_deposit_slip_id UNIQUE (id),
    CONSTRAINT uq_mc_cash_deposit_slip_journal UNIQUE (company_id, journal_id),
    CONSTRAINT fk_mc_cash_deposit_slip_company FOREIGN KEY (company_id)
        REFERENCES mc_company (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_cash_deposit_slip_journal FOREIGN KEY (company_id, journal_id)
        REFERENCES mc_journal (company_id, id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_cash_deposit_slip_bank FOREIGN KEY (company_id, bank_ledger_id)
        REFERENCES mc_ledger (company_id, id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_cash_deposit_slip_updated_by FOREIGN KEY (updated_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_mc_cash_deposit_slip_denoms CHECK (
        denom_2000 >= 0
        AND denom_500 >= 0
        AND denom_200 >= 0
        AND denom_100 >= 0
        AND denom_50 >= 0
        AND denom_20 >= 0
        AND denom_10 >= 0
        AND denom_5 >= 0
        AND denom_2 >= 0
        AND denom_1 >= 0
    ),
    CONSTRAINT chk_mc_cash_deposit_slip_coins_amount CHECK (
        coins_amount >= 0
        AND coins_amount < 1000000000000000000
        AND coins_amount = trunc(coins_amount, 6)
    ),
    CONSTRAINT chk_mc_cash_deposit_slip_total_amount CHECK (
        total_amount >= 0
        AND total_amount < 1000000000000000000
        AND total_amount = trunc(total_amount, 6)
        AND total_amount = (
            denom_2000::numeric * 2000
            + denom_500::numeric * 500
            + denom_200::numeric * 200
            + denom_100::numeric * 100
            + denom_50::numeric * 50
            + denom_20::numeric * 20
            + denom_10::numeric * 10
            + denom_5::numeric * 5
            + denom_2::numeric * 2
            + denom_1::numeric * 1
            + coins_amount
        )
    ),
    CONSTRAINT chk_mc_cash_deposit_slip_version_no CHECK (version_no >= 1)
);

CREATE INDEX IF NOT EXISTS idx_mc_cash_deposit_slip_bank_date
    ON mc_cash_deposit_slip (company_id, bank_ledger_id, deposit_date DESC);

ALTER TABLE mc_cash_deposit_slip ENABLE ROW LEVEL SECURITY;
ALTER TABLE mc_cash_deposit_slip FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS pol_mc_cash_deposit_slip_tenant_isolation ON mc_cash_deposit_slip;
CREATE POLICY pol_mc_cash_deposit_slip_tenant_isolation ON mc_cash_deposit_slip
    USING (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    );

-- ----------------------------------------------------------------------------
-- 3. W7-DB-001: Connected Banking Statement Pull & Payout Staging (WF-VAULT-004)
--    Zero credentials stored here (credentials live exclusively in Authority DB
--    ma_gov_credential_version; gov_profile_id is a logical cross-cluster UUID).
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mc_connected_bank_payout_staging (
    id uuid NOT NULL,
    company_id uuid NOT NULL,
    bank_ledger_id uuid NOT NULL,
    gov_profile_id uuid NOT NULL,
    provider_code varchar(32) NOT NULL,
    operation_type varchar(32) NOT NULL,
    journal_id uuid,
    beneficiary_name varchar(200),
    beneficiary_account_masked varchar(32),
    beneficiary_ifsc varchar(16),
    transfer_mode varchar(24),
    amount numeric NOT NULL DEFAULT 0,
    status varchar(24) NOT NULL DEFAULT 'STAGED',
    external_reference varchar(128),
    sanitised_note varchar(512),
    created_by uuid,
    created_at timestamptz(6) NOT NULL DEFAULT clock_timestamp(),
    updated_at timestamptz(6) NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT pk_mc_connected_bank_payout_staging PRIMARY KEY (company_id, id),
    CONSTRAINT uq_mc_connected_bank_payout_staging_id UNIQUE (id),
    CONSTRAINT fk_mc_conn_bank_staging_company FOREIGN KEY (company_id)
        REFERENCES mc_company (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_conn_bank_staging_bank FOREIGN KEY (company_id, bank_ledger_id)
        REFERENCES mc_ledger (company_id, id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_conn_bank_staging_journal FOREIGN KEY (company_id, journal_id)
        REFERENCES mc_journal (company_id, id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_conn_bank_staging_created_by FOREIGN KEY (created_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_mc_conn_bank_staging_provider CHECK (
        provider_code IN (
            'ICICI_CIB',
            'HDFC_CBX',
            'AXIS_CORP',
            'SBI_CMP',
            'AGGREGATOR_PAYOUT'
        )
    ),
    CONSTRAINT chk_mc_conn_bank_staging_op_type CHECK (
        operation_type IN (
            'STATEMENT_PULL',
            'PAYMENT_INSTRUCTION',
            'BALANCE_INQUIRY'
        )
    ),
    CONSTRAINT chk_mc_conn_bank_staging_transfer_mode CHECK (
        transfer_mode IS NULL
        OR transfer_mode IN ('NEFT', 'RTGS', 'IMPS', 'UPI', 'IFT', 'E_FUND_TRANSFER')
    ),
    CONSTRAINT chk_mc_conn_bank_staging_amount CHECK (
        amount >= 0
        AND amount < 1000000000000000000
        AND amount = trunc(amount, 6)
    ),
    CONSTRAINT chk_mc_conn_bank_staging_status CHECK (
        status IN (
            'STAGED',
            'SANDBOX_SIMULATED',
            'SUBMITTED',
            'SETTLED',
            'FAILED',
            'CANCELLED'
        )
    )
);

CREATE INDEX IF NOT EXISTS idx_mc_conn_bank_staging_profile
    ON mc_connected_bank_payout_staging (company_id, gov_profile_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_mc_conn_bank_staging_bank_status
    ON mc_connected_bank_payout_staging (company_id, bank_ledger_id, status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_mc_conn_bank_staging_journal
    ON mc_connected_bank_payout_staging (company_id, journal_id)
    WHERE journal_id IS NOT NULL;

ALTER TABLE mc_connected_bank_payout_staging ENABLE ROW LEVEL SECURITY;
ALTER TABLE mc_connected_bank_payout_staging FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS pol_mc_connected_bank_payout_staging_tenant_isolation ON mc_connected_bank_payout_staging;
CREATE POLICY pol_mc_connected_bank_payout_staging_tenant_isolation ON mc_connected_bank_payout_staging
    USING (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    );

-- ----------------------------------------------------------------------------
-- 4. W7-DB-002: Expand-Only mc_cheque_leaf, mc_bank_statement_line & mc_brs_match
-- ----------------------------------------------------------------------------
ALTER TABLE mc_cheque_leaf
    ADD COLUMN IF NOT EXISTS printed_at timestamptz(6),
    ADD COLUMN IF NOT EXISTS printed_by uuid,
    ADD COLUMN IF NOT EXISTS cancel_reason varchar(255),
    ADD COLUMN IF NOT EXISTS cancelled_at timestamptz(6),
    ADD COLUMN IF NOT EXISTS cancelled_by uuid;

ALTER TABLE mc_cheque_leaf
    DROP CONSTRAINT IF EXISTS fk_mc_cheque_leaf_printed_by;

ALTER TABLE mc_cheque_leaf
    ADD CONSTRAINT fk_mc_cheque_leaf_printed_by FOREIGN KEY (printed_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT NOT VALID;

ALTER TABLE mc_cheque_leaf
    VALIDATE CONSTRAINT fk_mc_cheque_leaf_printed_by;

ALTER TABLE mc_cheque_leaf
    DROP CONSTRAINT IF EXISTS fk_mc_cheque_leaf_cancelled_by;

ALTER TABLE mc_cheque_leaf
    ADD CONSTRAINT fk_mc_cheque_leaf_cancelled_by FOREIGN KEY (cancelled_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT NOT VALID;

ALTER TABLE mc_cheque_leaf
    VALIDATE CONSTRAINT fk_mc_cheque_leaf_cancelled_by;

ALTER TABLE mc_cheque_leaf
    DROP CONSTRAINT IF EXISTS chk_mc_cheque_leaf_status;

ALTER TABLE mc_cheque_leaf
    ADD CONSTRAINT chk_mc_cheque_leaf_status CHECK (
        status IN (
            'AVAILABLE',
            'ISSUED',
            'BLANK',
            'CANCELLED',
            'BLANK_CANCELLED',
            'SPOILED',
            'POST_DATED'
        )
    ) NOT VALID;

ALTER TABLE mc_cheque_leaf
    VALIDATE CONSTRAINT chk_mc_cheque_leaf_status;

ALTER TABLE mc_bank_statement_line
    ADD COLUMN IF NOT EXISTS created_journal_id uuid,
    ADD COLUMN IF NOT EXISTS ignored_reason varchar(255);

ALTER TABLE mc_bank_statement_line
    DROP CONSTRAINT IF EXISTS fk_mc_bank_stmt_line_created_journal;

ALTER TABLE mc_bank_statement_line
    ADD CONSTRAINT fk_mc_bank_stmt_line_created_journal FOREIGN KEY (company_id, created_journal_id)
        REFERENCES mc_journal (company_id, id) ON UPDATE RESTRICT ON DELETE RESTRICT NOT VALID;

ALTER TABLE mc_bank_statement_line
    VALIDATE CONSTRAINT fk_mc_bank_stmt_line_created_journal;

ALTER TABLE mc_brs_match
    ADD COLUMN IF NOT EXISTS match_state varchar(24) NOT NULL DEFAULT 'CONFIRMED',
    ADD COLUMN IF NOT EXISTS rejected_reason varchar(255),
    ADD COLUMN IF NOT EXISTS updated_at timestamptz(6) NOT NULL DEFAULT clock_timestamp();

ALTER TABLE mc_brs_match
    DROP CONSTRAINT IF EXISTS chk_mc_brs_match_state;

ALTER TABLE mc_brs_match
    ADD CONSTRAINT chk_mc_brs_match_state CHECK (
        match_state IN ('SUGGESTED', 'CONFIRMED', 'REJECTED', 'UNMATCHED')
    ) NOT VALID;

ALTER TABLE mc_brs_match
    VALIDATE CONSTRAINT chk_mc_brs_match_state;

ALTER TABLE mc_brs_match
    DROP CONSTRAINT IF EXISTS chk_mc_brs_match_method;

ALTER TABLE mc_brs_match
    ADD CONSTRAINT chk_mc_brs_match_method CHECK (
        match_method IN (
            'AUTO_EXACT',
            'AUTO_INSTRUMENT_WINDOW',
            'AUTO_PROBABLE',
            'AUTO_AMOUNT_DATE',
            'MANUAL',
            'VOUCHER_CREATED'
        )
    ) NOT VALID;

ALTER TABLE mc_brs_match
    VALIDATE CONSTRAINT chk_mc_brs_match_method;

-- ----------------------------------------------------------------------------
-- 5. W7-DB-003: Expand-Only OCR Staging Enhancements & mc_journal.ocr_document_id
-- ----------------------------------------------------------------------------
ALTER TABLE mc_imported_doc_staging
    ADD COLUMN IF NOT EXISTS confidence_pct numeric NOT NULL DEFAULT 95.00,
    ADD COLUMN IF NOT EXISTS rejection_reason varchar(512),
    ADD COLUMN IF NOT EXISTS duplicate_of_journal_id uuid,
    ADD COLUMN IF NOT EXISTS duplicate_of_doc_id uuid,
    ADD COLUMN IF NOT EXISTS extracted_line_items_json jsonb NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN IF NOT EXISTS extracted_cgst_amount numeric NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS extracted_sgst_amount numeric NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS extracted_igst_amount numeric NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS extracted_cess_amount numeric NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS conversion_mode varchar(16) NOT NULL DEFAULT 'POSTED';

ALTER TABLE mc_imported_doc_staging
    DROP CONSTRAINT IF EXISTS fk_mc_imported_doc_dup_journal;

ALTER TABLE mc_imported_doc_staging
    ADD CONSTRAINT fk_mc_imported_doc_dup_journal FOREIGN KEY (company_id, duplicate_of_journal_id)
        REFERENCES mc_journal (company_id, id) ON UPDATE RESTRICT ON DELETE RESTRICT NOT VALID;

ALTER TABLE mc_imported_doc_staging
    VALIDATE CONSTRAINT fk_mc_imported_doc_dup_journal;

ALTER TABLE mc_imported_doc_staging
    DROP CONSTRAINT IF EXISTS fk_mc_imported_doc_dup_doc;

ALTER TABLE mc_imported_doc_staging
    ADD CONSTRAINT fk_mc_imported_doc_dup_doc FOREIGN KEY (company_id, duplicate_of_doc_id)
        REFERENCES mc_imported_doc_staging (company_id, id) ON UPDATE RESTRICT ON DELETE RESTRICT NOT VALID;

ALTER TABLE mc_imported_doc_staging
    VALIDATE CONSTRAINT fk_mc_imported_doc_dup_doc;

ALTER TABLE mc_imported_doc_staging
    DROP CONSTRAINT IF EXISTS chk_mc_imported_doc_confidence;

ALTER TABLE mc_imported_doc_staging
    ADD CONSTRAINT chk_mc_imported_doc_confidence CHECK (
        confidence_pct >= 0
        AND confidence_pct <= 100
        AND confidence_pct = trunc(confidence_pct, 6)
    ) NOT VALID;

ALTER TABLE mc_imported_doc_staging
    VALIDATE CONSTRAINT chk_mc_imported_doc_confidence;

ALTER TABLE mc_imported_doc_staging
    DROP CONSTRAINT IF EXISTS chk_mc_imported_doc_line_items_array;

ALTER TABLE mc_imported_doc_staging
    ADD CONSTRAINT chk_mc_imported_doc_line_items_array CHECK (
        jsonb_typeof(extracted_line_items_json) = 'array'
    ) NOT VALID;

ALTER TABLE mc_imported_doc_staging
    VALIDATE CONSTRAINT chk_mc_imported_doc_line_items_array;

ALTER TABLE mc_imported_doc_staging
    DROP CONSTRAINT IF EXISTS chk_mc_imported_doc_gst_amounts;

ALTER TABLE mc_imported_doc_staging
    ADD CONSTRAINT chk_mc_imported_doc_gst_amounts CHECK (
        extracted_cgst_amount >= 0 AND extracted_cgst_amount < 1000000000000000000 AND extracted_cgst_amount = trunc(extracted_cgst_amount, 6)
        AND extracted_sgst_amount >= 0 AND extracted_sgst_amount < 1000000000000000000 AND extracted_sgst_amount = trunc(extracted_sgst_amount, 6)
        AND extracted_igst_amount >= 0 AND extracted_igst_amount < 1000000000000000000 AND extracted_igst_amount = trunc(extracted_igst_amount, 6)
        AND extracted_cess_amount >= 0 AND extracted_cess_amount < 1000000000000000000 AND extracted_cess_amount = trunc(extracted_cess_amount, 6)
    ) NOT VALID;

ALTER TABLE mc_imported_doc_staging
    VALIDATE CONSTRAINT chk_mc_imported_doc_gst_amounts;

ALTER TABLE mc_imported_doc_staging
    DROP CONSTRAINT IF EXISTS chk_mc_imported_doc_conversion_mode;

ALTER TABLE mc_imported_doc_staging
    ADD CONSTRAINT chk_mc_imported_doc_conversion_mode CHECK (
        conversion_mode IN ('DRAFT', 'POSTED')
    ) NOT VALID;

ALTER TABLE mc_imported_doc_staging
    VALIDATE CONSTRAINT chk_mc_imported_doc_conversion_mode;

ALTER TABLE mc_imported_doc_staging
    DROP CONSTRAINT IF EXISTS chk_mc_imported_doc_status;

ALTER TABLE mc_imported_doc_staging
    ADD CONSTRAINT chk_mc_imported_doc_status CHECK (
        review_status IN (
            'EXTRACTED_PENDING_REVIEW',
            'IN_REVIEW',
            'APPROVED_CONVERTED',
            'REJECTED',
            'REJECTED_DUPLICATE',
            'ARCHIVED',
            'FAILED'
        )
    ) NOT VALID;

ALTER TABLE mc_imported_doc_staging
    VALIDATE CONSTRAINT chk_mc_imported_doc_status;

ALTER TABLE mc_journal
    ADD COLUMN IF NOT EXISTS ocr_document_id uuid;

ALTER TABLE mc_journal
    DROP CONSTRAINT IF EXISTS fk_mc_journal_ocr_document;

ALTER TABLE mc_journal
    ADD CONSTRAINT fk_mc_journal_ocr_document FOREIGN KEY (company_id, ocr_document_id)
        REFERENCES mc_imported_doc_staging (company_id, id) ON UPDATE RESTRICT ON DELETE RESTRICT NOT VALID;

ALTER TABLE mc_journal
    VALIDATE CONSTRAINT fk_mc_journal_ocr_document;

-- ----------------------------------------------------------------------------
-- 6. Least-Privilege Runtime Role Grants for New Wave 7 Tenant Tables
-- ----------------------------------------------------------------------------
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'mc_app_runtime') THEN
        GRANT SELECT, INSERT, UPDATE ON mc_cheque_print_config TO mc_app_runtime;
        REVOKE DELETE, TRUNCATE ON mc_cheque_print_config FROM mc_app_runtime;

        GRANT SELECT, INSERT, UPDATE, DELETE ON mc_cash_deposit_slip TO mc_app_runtime;
        REVOKE TRUNCATE ON mc_cash_deposit_slip FROM mc_app_runtime;

        GRANT SELECT, INSERT, UPDATE ON mc_connected_bank_payout_staging TO mc_app_runtime;
        REVOKE DELETE, TRUNCATE ON mc_connected_bank_payout_staging FROM mc_app_runtime;
    END IF;
END;
$$;
