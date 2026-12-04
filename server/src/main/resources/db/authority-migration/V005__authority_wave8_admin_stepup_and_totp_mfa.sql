SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '60s';

-- ============================================================================
-- MoneyCraft 2.0.0 — Wave 8 Protected Authority Admin/Data-Ops Step-Up
-- Expansion & Optional Tink-Encrypted TOTP MFA Factors
-- Stream: db/authority-migration/V005__authority_wave8_admin_stepup_and_totp_mfa.sql
-- Scope:
--   W8-DB-002 (WF-ADM-003..004, WF-DAT-002..004):
--     1. Expand ma_step_up_intent:
--        - Guarantee nullable target_profile_id for non-gov admin/data-ops step-up
--        - Add nullable target_resource_ref varchar(160)
--        - Widen chk_ma_step_up_action & chk_ma_step_up_binding as strict
--          supersets (NOT VALID + VALIDATE CONSTRAINT) admitting Wave 8
--          admin/data-ops actions alongside all V003 gov-profile actions
--     2. Create ma_totp_factor storing Tink AEAD-encrypted TOTP seeds and
--        hashed recovery codes strictly inside Protected Authority DB.
-- Trust Boundary: All MFA secrets & recovery code hashes remain isolated inside
-- Protected Authority DB (FND-DATA-070).
-- Pattern: Zero-Downtime Expand-and-Contract Additive Migration (DDL-001..006)
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. Expand ma_step_up_intent for Admin & Data-Ops Step-Up Proofs
-- ----------------------------------------------------------------------------
ALTER TABLE ma_step_up_intent
    ALTER COLUMN target_profile_id DROP NOT NULL;

ALTER TABLE ma_step_up_intent
    ADD COLUMN IF NOT EXISTS target_resource_ref varchar(160);

ALTER TABLE ma_step_up_intent
    DROP CONSTRAINT IF EXISTS chk_ma_step_up_target_resource_ref;

ALTER TABLE ma_step_up_intent
    ADD CONSTRAINT chk_ma_step_up_target_resource_ref CHECK (
        target_resource_ref IS NULL OR length(trim(target_resource_ref)) > 0
    ) NOT VALID;

ALTER TABLE ma_step_up_intent
    VALIDATE CONSTRAINT chk_ma_step_up_target_resource_ref;

ALTER TABLE ma_step_up_intent
    DROP CONSTRAINT IF EXISTS chk_ma_step_up_action;

ALTER TABLE ma_step_up_intent
    ADD CONSTRAINT chk_ma_step_up_action CHECK (
        action IN (
            'CREATE',
            'UPDATE',
            'STAGE_CREDENTIAL',
            'ROTATE',
            'VALIDATE',
            'ACTIVATE',
            'DISABLE',
            'QUARANTINE_RECOVER',
            'SERVICE_KEY_ISSUE',
            'SERVICE_KEY_REVOKE',
            'PRINCIPAL_SUSPEND',
            'PRINCIPAL_PASSWORD_RESET',
            'DATA_RESTORE',
            'DATA_SPLIT',
            'TOTP_DISABLE'
        )
    ) NOT VALID;

ALTER TABLE ma_step_up_intent
    VALIDATE CONSTRAINT chk_ma_step_up_action;

ALTER TABLE ma_step_up_intent
    DROP CONSTRAINT IF EXISTS chk_ma_step_up_binding;

ALTER TABLE ma_step_up_intent
    ADD CONSTRAINT chk_ma_step_up_binding CHECK (
        (
            action = 'CREATE'
            AND target_profile_id IS NULL
            AND expected_revision IS NULL
        )
        OR (
            action IN (
                'UPDATE',
                'STAGE_CREDENTIAL',
                'ROTATE',
                'VALIDATE',
                'ACTIVATE',
                'DISABLE'
            )
            AND target_profile_id IS NOT NULL
            AND expected_revision IS NOT NULL
            AND expected_revision >= 1
        )
        OR (
            action IN (
                'QUARANTINE_RECOVER',
                'SERVICE_KEY_ISSUE',
                'SERVICE_KEY_REVOKE',
                'PRINCIPAL_SUSPEND',
                'PRINCIPAL_PASSWORD_RESET',
                'DATA_RESTORE',
                'DATA_SPLIT',
                'TOTP_DISABLE'
            )
            AND target_profile_id IS NULL
            AND (expected_revision IS NULL OR expected_revision >= 1)
        )
    ) NOT VALID;

ALTER TABLE ma_step_up_intent
    VALIDATE CONSTRAINT chk_ma_step_up_binding;

-- ----------------------------------------------------------------------------
-- 2. Optional TOTP MFA Factors (Tink AEAD Ciphertext + Recovery Code Hashes)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS ma_totp_factor (
    id uuid NOT NULL,
    principal_id uuid NOT NULL,
    label varchar(120) NOT NULL DEFAULT 'Authenticator App',
    encrypted_secret bytea NOT NULL,
    key_id varchar(64) NOT NULL,
    issuer_name varchar(120) NOT NULL DEFAULT 'MoneyCraft',
    digits smallint NOT NULL DEFAULT 6,
    period_seconds smallint NOT NULL DEFAULT 30,
    state varchar(24) NOT NULL DEFAULT 'PENDING_VERIFICATION',
    recovery_codes_hashes_json jsonb NOT NULL DEFAULT '[]'::jsonb,
    last_verified_step bigint,
    enrolled_at timestamptz(6) NOT NULL DEFAULT clock_timestamp(),
    activated_at timestamptz(6),
    revoked_at timestamptz(6),
    revoked_by uuid,
    CONSTRAINT pk_ma_totp_factor PRIMARY KEY (id),
    CONSTRAINT fk_ma_totp_factor_principal FOREIGN KEY (principal_id)
        REFERENCES ma_principal (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_ma_totp_factor_revoked_by FOREIGN KEY (revoked_by)
        REFERENCES ma_principal (principal_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_ma_totp_factor_label CHECK (length(trim(label)) > 0),
    CONSTRAINT chk_ma_totp_factor_secret_len CHECK (
        octet_length(encrypted_secret) BETWEEN 1 AND 65536
    ),
    CONSTRAINT chk_ma_totp_factor_key_id CHECK (length(trim(key_id)) > 0),
    CONSTRAINT chk_ma_totp_factor_issuer_name CHECK (length(trim(issuer_name)) > 0),
    CONSTRAINT chk_ma_totp_factor_digits CHECK (digits IN (6, 8)),
    CONSTRAINT chk_ma_totp_factor_period_seconds CHECK (period_seconds BETWEEN 15 AND 120),
    CONSTRAINT chk_ma_totp_factor_state CHECK (
        state IN ('PENDING_VERIFICATION', 'ACTIVE', 'REVOKED')
    ),
    CONSTRAINT chk_ma_totp_factor_recovery_arr CHECK (
        jsonb_typeof(recovery_codes_hashes_json) = 'array'
    ),
    CONSTRAINT chk_ma_totp_factor_last_step CHECK (
        last_verified_step IS NULL OR last_verified_step >= 0
    ),
    CONSTRAINT chk_ma_totp_factor_state_ts CHECK (
        (state = 'PENDING_VERIFICATION' AND activated_at IS NULL AND revoked_at IS NULL)
        OR (state = 'ACTIVE' AND activated_at IS NOT NULL AND revoked_at IS NULL)
        OR (state = 'REVOKED' AND revoked_at IS NOT NULL)
    )
);

CREATE INDEX IF NOT EXISTS idx_ma_totp_factor_principal_state
    ON ma_totp_factor (principal_id, state);

CREATE UNIQUE INDEX IF NOT EXISTS uq_ma_totp_factor_principal_active
    ON ma_totp_factor (principal_id)
    WHERE state = 'ACTIVE';

-- ----------------------------------------------------------------------------
-- 3. Authority Runtime Role Grants (Matching V001 / V003 Conventions)
-- ----------------------------------------------------------------------------
DO $$
DECLARE
    v_role text;
BEGIN
    FOREACH v_role IN ARRAY ARRAY['mc_app_runtime', 'ma_app_runtime'] LOOP
        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = v_role) THEN
            EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON ma_totp_factor TO %I', v_role);
        END IF;
    END LOOP;
END;
$$;
