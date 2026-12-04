SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '60s';

-- ============================================================================
-- MoneyCraft 2.0.0 — Wave 8 Data Operations: Company Logical Backup Snapshots,
-- Split Financial Year Jobs & Non-Destructive Data Verification / Repair Runs
-- Stream: db/migration/V019__wave8_data_ops_backup_split_and_migration.sql
-- Scope:
--   W8-DB-001 (WF-DAT-001..004):
--     1. mc_company_backup_snapshot — Air-gapped logical company ZIP/Tink AEAD
--        backup snapshots with deterministic SHA-256 digest & record counts.
--     2. mc_company_split_job — Financial year split preview/execution ledger
--        with exact MCJ1-DATA-01 fixed-point opening TB carry-forward &
--        ₹ 0.00 variance enforcement on COMPLETED splits.
--     3. mc_data_repair_run — Non-destructive company data verification & safe
--        rollup/sequence repair audit runs (zero mutation of append-only
--        mc_entry, mc_audit_event, or mc_edit_log_version).
-- Trust Boundary: Zero credentials, passkeys, TOTP seeds, or wrapped DEKs.
-- Pattern: Zero-Downtime Expand-and-Contract Additive Migration (DDL-001..006)
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. Company Logical Backup Snapshots (WF-DAT-001 / WF-DAT-002)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mc_company_backup_snapshot (
    id uuid NOT NULL,
    company_id uuid NOT NULL,
    label varchar(160) NOT NULL,
    format varchar(32) NOT NULL DEFAULT 'MONEYCRAFT_ZIP_V1',
    include_edit_log boolean NOT NULL DEFAULT true,
    encrypted boolean NOT NULL DEFAULT false,
    sha256_hex varchar(64),
    size_bytes bigint NOT NULL DEFAULT 0,
    record_counts_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    payload_zip bytea,
    status varchar(24) NOT NULL DEFAULT 'COMPLETED',
    created_by uuid,
    created_at timestamptz(6) NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT pk_mc_company_backup_snapshot PRIMARY KEY (company_id, id),
    CONSTRAINT uq_mc_company_backup_snapshot_id UNIQUE (id),
    CONSTRAINT fk_mc_company_backup_snapshot_company FOREIGN KEY (company_id)
        REFERENCES mc_company (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_company_backup_snapshot_created_by FOREIGN KEY (created_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_mc_company_backup_snapshot_label CHECK (length(trim(label)) > 0),
    CONSTRAINT chk_mc_company_backup_snapshot_format CHECK (
        format IN ('MONEYCRAFT_ZIP_V1')
    ),
    CONSTRAINT chk_mc_company_backup_snapshot_sha256 CHECK (
        sha256_hex IS NULL OR sha256_hex ~ '^[0-9a-fA-F]{64}$'
    ),
    CONSTRAINT chk_mc_company_backup_snapshot_size CHECK (size_bytes >= 0),
    CONSTRAINT chk_mc_company_backup_snapshot_counts_obj CHECK (
        jsonb_typeof(record_counts_json) = 'object'
    ),
    CONSTRAINT chk_mc_company_backup_snapshot_status CHECK (
        status IN ('COMPLETED', 'FAILED', 'RESTORED')
    ),
    CONSTRAINT chk_mc_company_backup_snapshot_sha_req CHECK (
        status = 'FAILED' OR sha256_hex IS NOT NULL
    ),
    CONSTRAINT chk_mc_company_backup_snapshot_payload_req CHECK (
        status <> 'COMPLETED' OR (payload_zip IS NOT NULL AND octet_length(payload_zip) > 0)
    )
);

CREATE INDEX IF NOT EXISTS idx_mc_company_backup_snapshot_company_created
    ON mc_company_backup_snapshot (company_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_mc_company_backup_snapshot_company_status
    ON mc_company_backup_snapshot (company_id, status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_mc_company_backup_snapshot_sha256
    ON mc_company_backup_snapshot (company_id, sha256_hex)
    WHERE sha256_hex IS NOT NULL;

ALTER TABLE mc_company_backup_snapshot ENABLE ROW LEVEL SECURITY;
ALTER TABLE mc_company_backup_snapshot FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS pol_mc_company_backup_snapshot_tenant_isolation ON mc_company_backup_snapshot;
CREATE POLICY pol_mc_company_backup_snapshot_tenant_isolation ON mc_company_backup_snapshot
    USING (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    );

-- ----------------------------------------------------------------------------
-- 2. Split Financial Year Jobs (WF-DAT-003)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mc_company_split_job (
    id uuid NOT NULL,
    company_id uuid NOT NULL,
    split_date date NOT NULL,
    period1_company_id uuid,
    period1_company_code varchar(24),
    period2_company_id uuid,
    period2_company_code varchar(24),
    carry_forward_ledger_count integer NOT NULL DEFAULT 0,
    carry_forward_bill_count integer NOT NULL DEFAULT 0,
    carry_forward_batch_count integer NOT NULL DEFAULT 0,
    opening_tb_dr numeric NOT NULL DEFAULT 0,
    opening_tb_cr numeric NOT NULL DEFAULT 0,
    variance_amount numeric NOT NULL DEFAULT 0,
    status varchar(24) NOT NULL DEFAULT 'PREVIEWED',
    summary_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    created_by uuid,
    created_at timestamptz(6) NOT NULL DEFAULT clock_timestamp(),
    completed_at timestamptz(6),
    CONSTRAINT pk_mc_company_split_job PRIMARY KEY (company_id, id),
    CONSTRAINT uq_mc_company_split_job_id UNIQUE (id),
    CONSTRAINT fk_mc_company_split_job_company FOREIGN KEY (company_id)
        REFERENCES mc_company (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_company_split_job_period1_company FOREIGN KEY (period1_company_id)
        REFERENCES mc_company (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_company_split_job_period2_company FOREIGN KEY (period2_company_id)
        REFERENCES mc_company (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_company_split_job_created_by FOREIGN KEY (created_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_mc_company_split_job_p1_code CHECK (
        period1_company_code IS NULL OR period1_company_code ~ '^[A-Za-z0-9_-]{1,24}$'
    ),
    CONSTRAINT chk_mc_company_split_job_p2_code CHECK (
        period2_company_code IS NULL OR period2_company_code ~ '^[A-Za-z0-9_-]{1,24}$'
    ),
    CONSTRAINT chk_mc_company_split_job_distinct_targets CHECK (
        period1_company_id IS NULL
        OR period2_company_id IS NULL
        OR period1_company_id <> period2_company_id
    ),
    CONSTRAINT chk_mc_company_split_job_counts CHECK (
        carry_forward_ledger_count >= 0
        AND carry_forward_bill_count >= 0
        AND carry_forward_batch_count >= 0
    ),
    CONSTRAINT chk_mc_company_split_job_opening_dr CHECK (
        opening_tb_dr >= 0
        AND opening_tb_dr < 1000000000000000000
        AND opening_tb_dr = trunc(opening_tb_dr, 6)
    ),
    CONSTRAINT chk_mc_company_split_job_opening_cr CHECK (
        opening_tb_cr >= 0
        AND opening_tb_cr < 1000000000000000000
        AND opening_tb_cr = trunc(opening_tb_cr, 6)
    ),
    CONSTRAINT chk_mc_company_split_job_variance CHECK (
        variance_amount >= 0
        AND variance_amount < 1000000000000000000
        AND variance_amount = trunc(variance_amount, 6)
        AND variance_amount = abs(opening_tb_dr - opening_tb_cr)
    ),
    CONSTRAINT chk_mc_company_split_job_status CHECK (
        status IN ('PREVIEWED', 'COMPLETED', 'FAILED')
    ),
    CONSTRAINT chk_mc_company_split_job_completed_zero_var CHECK (
        status <> 'COMPLETED' OR variance_amount = 0
    ),
    CONSTRAINT chk_mc_company_split_job_summary_obj CHECK (
        jsonb_typeof(summary_json) = 'object'
    )
);

CREATE INDEX IF NOT EXISTS idx_mc_company_split_job_company_created
    ON mc_company_split_job (company_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_mc_company_split_job_company_status
    ON mc_company_split_job (company_id, status, split_date DESC);

ALTER TABLE mc_company_split_job ENABLE ROW LEVEL SECURITY;
ALTER TABLE mc_company_split_job FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS pol_mc_company_split_job_tenant_isolation ON mc_company_split_job;
CREATE POLICY pol_mc_company_split_job_tenant_isolation ON mc_company_split_job
    USING (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    );

-- ----------------------------------------------------------------------------
-- 3. Non-Destructive Company Data Verification & Safe Repair Runs (WF-DAT-004)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mc_data_repair_run (
    id uuid NOT NULL,
    company_id uuid NOT NULL,
    mode varchar(24) NOT NULL DEFAULT 'VERIFY_ONLY',
    issues_found_count integer NOT NULL DEFAULT 0,
    issues_repaired_count integer NOT NULL DEFAULT 0,
    unfixable_count integer NOT NULL DEFAULT 0,
    status varchar(24) NOT NULL DEFAULT 'CLEAN',
    findings_json jsonb NOT NULL DEFAULT '[]'::jsonb,
    audit_chain_verified boolean NOT NULL DEFAULT false,
    created_by uuid,
    created_at timestamptz(6) NOT NULL DEFAULT clock_timestamp(),
    completed_at timestamptz(6),
    CONSTRAINT pk_mc_data_repair_run PRIMARY KEY (company_id, id),
    CONSTRAINT uq_mc_data_repair_run_id UNIQUE (id),
    CONSTRAINT fk_mc_data_repair_run_company FOREIGN KEY (company_id)
        REFERENCES mc_company (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_mc_data_repair_run_created_by FOREIGN KEY (created_by)
        REFERENCES mc_principal_projection (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_mc_data_repair_run_mode CHECK (
        mode IN ('VERIFY_ONLY', 'SAFE_REPAIR')
    ),
    CONSTRAINT chk_mc_data_repair_run_counts CHECK (
        issues_found_count >= 0
        AND issues_repaired_count >= 0
        AND unfixable_count >= 0
        AND issues_repaired_count <= issues_found_count
        AND unfixable_count <= issues_found_count
    ),
    CONSTRAINT chk_mc_data_repair_run_status CHECK (
        status IN ('CLEAN', 'REPAIRED', 'ISSUES_REMAINING', 'FAILED')
    ),
    CONSTRAINT chk_mc_data_repair_run_findings_arr CHECK (
        jsonb_typeof(findings_json) = 'array'
    )
);

CREATE INDEX IF NOT EXISTS idx_mc_data_repair_run_company_created
    ON mc_data_repair_run (company_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_mc_data_repair_run_company_status
    ON mc_data_repair_run (company_id, status, created_at DESC);

ALTER TABLE mc_data_repair_run ENABLE ROW LEVEL SECURITY;
ALTER TABLE mc_data_repair_run FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS pol_mc_data_repair_run_tenant_isolation ON mc_data_repair_run;
CREATE POLICY pol_mc_data_repair_run_tenant_isolation ON mc_data_repair_run
    USING (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.bypass_rls', true) = 'on'
        OR company_id = NULLIF(current_setting('app.current_company_id', true), '')::uuid
    );

-- ----------------------------------------------------------------------------
-- 4. Least-Privilege Runtime Role Grants for New Wave 8 Tenant Tables
-- ----------------------------------------------------------------------------
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'mc_app_runtime') THEN
        GRANT SELECT, INSERT, UPDATE ON mc_company_backup_snapshot TO mc_app_runtime;
        REVOKE DELETE, TRUNCATE ON mc_company_backup_snapshot FROM mc_app_runtime;

        GRANT SELECT, INSERT, UPDATE ON mc_company_split_job TO mc_app_runtime;
        REVOKE DELETE, TRUNCATE ON mc_company_split_job FROM mc_app_runtime;

        GRANT SELECT, INSERT, UPDATE ON mc_data_repair_run TO mc_app_runtime;
        REVOKE DELETE, TRUNCATE ON mc_data_repair_run FROM mc_app_runtime;
    END IF;
END;
$$;
