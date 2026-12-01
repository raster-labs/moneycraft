SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '60s';

-- ============================================================================
-- MoneyCraft 2.0.0 — Wave 2 Master Parity Expand-and-Contract Migration
-- Stream: db/migration/V011__wave2_master_edit_log_numbering_and_gst_dates.sql
-- Scope:
--   1. Expand mc_edit_log_version.entity_type CHECK (GAP-W2-SRV-007)
--   2. Expand mc_voucher_type.numbering_method CHECK (GAP-W2-SRV-003)
--   3. Add mc_gst_registration.effective_to + date range CHECK (GAP-W2-SRV-008)
--   4. Add Expand-safe CRUD & MCA Edit Log sequence columns on mc_tds_nature,
--      mc_price_list, and mc_bom (GAP-W2-SRV-002, GAP-W2-SRV-007)
-- Pattern: Zero-Downtime Expand-and-Contract Additive Migration (DDL-001..006)
-- ============================================================================

-- 1. Expand MCA Edit Log Allowed Entity Types (GAP-W2-SRV-007)
-- Strict superset of V008 chk_mc_edit_log_entity_type while preserving
-- append-only triggers and mc_app_runtime privilege revocations.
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
            'TDS_NATURE'
        )
    ) NOT VALID;

ALTER TABLE mc_edit_log_version
    VALIDATE CONSTRAINT chk_mc_edit_log_entity_type;

-- 2. Expand Voucher Type Numbering Methods with AUTOMATIC_MANUAL_OVERRIDE (GAP-W2-SRV-003)
ALTER TABLE mc_voucher_type
    DROP CONSTRAINT IF EXISTS chk_mc_voucher_type_numbering;

ALTER TABLE mc_voucher_type
    ADD CONSTRAINT chk_mc_voucher_type_numbering CHECK (
        numbering_method IN (
            'AUTOMATIC_RETAIN_NUMBERS',
            'AUTOMATIC_RENUMBER',
            'AUTOMATIC_MANUAL_OVERRIDE',
            'MULTI_USER_AUTO',
            'MANUAL',
            'NONE'
        )
    ) NOT VALID;

ALTER TABLE mc_voucher_type
    VALIDATE CONSTRAINT chk_mc_voucher_type_numbering;

-- 3. Add Date-Bounded Surrender / Effective End Date on mc_gst_registration (GAP-W2-SRV-008)
ALTER TABLE mc_gst_registration
    ADD COLUMN IF NOT EXISTS effective_to date;

ALTER TABLE mc_gst_registration
    DROP CONSTRAINT IF EXISTS chk_mc_gst_registration_effective_dates;

ALTER TABLE mc_gst_registration
    ADD CONSTRAINT chk_mc_gst_registration_effective_dates CHECK (
        effective_to IS NULL OR effective_to >= effective_from
    ) NOT VALID;

ALTER TABLE mc_gst_registration
    VALIDATE CONSTRAINT chk_mc_gst_registration_effective_dates;

-- 4. Expand mc_tds_nature, mc_price_list, and mc_bom with Additive Metadata &
-- MCA Edit Log Sequence Columns (GAP-W2-SRV-002, GAP-W2-SRV-007)
-- Uses non-volatile defaults (constants / CURRENT_TIMESTAMP) for metadata-only
-- PG18 ADD COLUMN execution with zero table rewrite.
ALTER TABLE mc_tds_nature
    ADD COLUMN IF NOT EXISTS description varchar(255),
    ADD COLUMN IF NOT EXISTS master_seq_id bigint NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS alter_id bigint NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS created_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ADD COLUMN IF NOT EXISTS updated_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP;

ALTER TABLE mc_tds_nature
    DROP CONSTRAINT IF EXISTS chk_mc_tds_nature_seq;

ALTER TABLE mc_tds_nature
    ADD CONSTRAINT chk_mc_tds_nature_seq CHECK (
        master_seq_id >= 1 AND alter_id >= 1
    ) NOT VALID;

ALTER TABLE mc_tds_nature
    VALIDATE CONSTRAINT chk_mc_tds_nature_seq;

ALTER TABLE mc_tds_nature
    DROP CONSTRAINT IF EXISTS chk_mc_tds_nature_codes;

ALTER TABLE mc_tds_nature
    ADD CONSTRAINT chk_mc_tds_nature_codes CHECK (
        length(trim(section_code)) > 0
        AND length(trim(payment_code)) > 0
        AND length(trim(name)) > 0
    ) NOT VALID;

ALTER TABLE mc_tds_nature
    VALIDATE CONSTRAINT chk_mc_tds_nature_codes;

ALTER TABLE mc_price_list
    ADD COLUMN IF NOT EXISTS master_seq_id bigint NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS alter_id bigint NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS updated_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP;

ALTER TABLE mc_price_list
    DROP CONSTRAINT IF EXISTS chk_mc_price_list_seq;

ALTER TABLE mc_price_list
    ADD CONSTRAINT chk_mc_price_list_seq CHECK (
        master_seq_id >= 1 AND alter_id >= 1
    ) NOT VALID;

ALTER TABLE mc_price_list
    VALIDATE CONSTRAINT chk_mc_price_list_seq;

ALTER TABLE mc_bom
    ADD COLUMN IF NOT EXISTS master_seq_id bigint NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS alter_id bigint NOT NULL DEFAULT 1;

ALTER TABLE mc_bom
    DROP CONSTRAINT IF EXISTS chk_mc_bom_seq;

ALTER TABLE mc_bom
    ADD CONSTRAINT chk_mc_bom_seq CHECK (
        master_seq_id >= 1 AND alter_id >= 1
    ) NOT VALID;

ALTER TABLE mc_bom
    VALIDATE CONSTRAINT chk_mc_bom_seq;
